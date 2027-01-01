package com.sleepin.schedule.reminder

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.sleepin.schedule.MainActivity
import com.sleepin.schedule.R
import com.sleepin.schedule.data.local.AppDatabase
import com.sleepin.schedule.data.local.CourseEntity
import com.sleepin.schedule.data.local.ScheduleSettings
import com.sleepin.schedule.data.local.SettingsStore
import com.sleepin.schedule.data.local.TimeSlotEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

data class UpcomingReminder(
    val courseId: Long,
    val courseName: String,
    val room: String,
    val teacher: String,
    val startTimeText: String,
    val endTimeText: String,
    val startNode: Int,
    val endNode: Int,
    val triggerEpochMillis: Long,
    val startEpochMillis: Long,
    val endEpochMillis: Long
)

object ReminderScheduler {
    const val CHANNEL_ID = "course_reminder_v1"
    const val ACTION_COURSE_REMINDER = "com.sleepin.schedule.ACTION_COURSE_REMINDER"
    const val ACTION_DND_START = "com.sleepin.schedule.ACTION_DND_START"
    const val ACTION_DND_END = "com.sleepin.schedule.ACTION_DND_END"
    const val ACTION_DISMISS_REMINDER = "com.sleepin.schedule.ACTION_DISMISS_REMINDER"

    const val EXTRA_NOTIF_ID = "notif_id"
    const val EXTRA_COURSE_NAME = "course_name"
    const val EXTRA_ROOM = "room"
    const val EXTRA_TEACHER = "teacher"
    const val EXTRA_TIME_RANGE = "time_range"
    const val EXTRA_START_MILLIS = "start_millis"
    const val EXTRA_END_MILLIS = "end_millis"
    const val EXTRA_MINUTES_BEFORE = "minutes_before"

    private const val REQ_REMINDER = 41001
    private const val REQ_DND_START = 41002
    private const val REQ_DND_END = 41003
    private const val REQ_OPEN_APP = 41004
    private const val TEST_NOTIF_ID = 49999

    private const val DND_PREFS = "sleepin_dnd_state"
    private const val KEY_DND_ACTIVE = "dnd_active_by_app"
    private const val KEY_PREV_FILTER = "previous_filter"

    private val TIME_FMT = DateTimeFormatter.ofPattern("HH:mm")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.reminder_channel_name),
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = context.getString(R.string.reminder_channel_desc)
                    enableVibration(true)
                    setShowBadge(true)
                    lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun canScheduleExact(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            am.canScheduleExactAlarms()
        } else {
            true
        }
    }

    fun hasDndPermission(context: Context): Boolean {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        return nm.isNotificationPolicyAccessGranted
    }

    private val scheduleLock = Mutex()

    fun rescheduleAsync(context: Context) {
        val appContext = context.applicationContext
        scope.launch { rescheduleBlocking(appContext) }
    }

    suspend fun rescheduleBlocking(context: Context) {
        scheduleLock.withLock { rebuild(context.applicationContext) }
    }

    private suspend fun rebuild(context: Context) {
        val appContext = context.applicationContext
        ensureChannel(appContext)
        val settings = SettingsStore(appContext).settingsFlow.first()
        val am = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        cancelPendingAlarms(appContext, am)

        if (!settings.reminderEnabled) {
            restoreDndIfManaged(appContext)
            return
        }
        val db = AppDatabase.getInstance(appContext)
        val courses = db.scheduleDao().getAllCourses()
        val slots = ensureSlots(db.scheduleDao().getTimeSlots(), settings.dailyNodes)
        if (courses.isEmpty()) {
            restoreDndIfManaged(appContext)
            return
        }

        val nowMillis = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val upcoming = findUpcomingReminders(
            courses = courses,
            timeSlots = slots,
            settings = settings,
            nowMillis = nowMillis,
            zone = zone,
            nextOnly = true
        )

        val nextReminder = upcoming.firstOrNull { it.triggerEpochMillis > nowMillis }
        if (nextReminder != null) {
            // One alarm per instant. Do not drop courses sharing the same start time.
            val batch = upcoming.takeWhile { it.triggerEpochMillis <= nextReminder.triggerEpochMillis }
                .filter { it.triggerEpochMillis == nextReminder.triggerEpochMillis }
            val last = batch.maxBy { it.endEpochMillis }
            val names = batch.take(4).joinToString("、") { it.courseName.take(80) } +
                if (batch.size > 4) "等 ${batch.size} 门" else ""
            val intent = Intent(appContext, ReminderReceiver::class.java).apply {
                action = ACTION_COURSE_REMINDER
                putExtra(EXTRA_NOTIF_ID, computeNotificationId(nextReminder))
                putExtra(EXTRA_COURSE_NAME, names)
                putExtra(EXTRA_ROOM, batch.take(4).map { it.room.take(80) }.distinct().filter { it.isNotBlank() }.joinToString("、"))
                putExtra(EXTRA_TEACHER, if (batch.size == 1) nextReminder.teacher.take(100) else "")
                putExtra(EXTRA_TIME_RANGE, "${nextReminder.startTimeText}-${last.endTimeText}")
                putExtra(EXTRA_START_MILLIS, nextReminder.startEpochMillis)
                putExtra(EXTRA_END_MILLIS, last.endEpochMillis)
                putExtra(EXTRA_MINUTES_BEFORE, settings.reminderMinutesBefore)
            }
            val pi = PendingIntent.getBroadcast(
                appContext,
                REQ_REMINDER,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            scheduleAlarm(appContext, am, nextReminder.triggerEpochMillis, pi)
        }

        if (settings.reminderAutoDnd && hasDndPermission(appContext)) {
            val activeClass = findCurrentlyActiveClass(courses, slots, settings, nowMillis, zone)
            if (activeClass != null) {
                enableDndIfNeeded(appContext)
                scheduleSimpleAction(appContext, am, ACTION_DND_END, REQ_DND_END, activeClass.endEpochMillis)
            } else {
                restoreDndIfManaged(appContext)
                val nextStart = upcoming.firstOrNull { it.startEpochMillis > nowMillis }
                if (nextStart != null) {
                    scheduleSimpleAction(appContext, am, ACTION_DND_START, REQ_DND_START, nextStart.startEpochMillis)
                    scheduleSimpleAction(appContext, am, ACTION_DND_END, REQ_DND_END, nextStart.endEpochMillis)
                }
            }
        } else {
            restoreDndIfManaged(appContext)
        }
    }

    fun showReminderNotification(
        context: Context,
        notifId: Int,
        courseName: String,
        room: String,
        teacher: String,
        timeRange: String,
        startMillis: Long,
        endMillis: Long,
        minutesBefore: Int
    ) {
        if (!hasNotificationPermission(context)) return
        ensureChannel(context)

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val contentPi = PendingIntent.getActivity(
            context,
            REQ_OPEN_APP,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val dismissIntent = Intent(context, ReminderReceiver::class.java).apply {
            action = ACTION_DISMISS_REMINDER
            putExtra(EXTRA_NOTIF_ID, notifId)
        }
        val dismissPi = PendingIntent.getBroadcast(
            context,
            notifId,
            dismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = buildString {
            append(timeRange)
            if (room.isNotBlank()) {
                append(" · ")
                append(room.removePrefix("@"))
            }
        }
        val body = buildString {
            append(courseName.ifBlank { "即将上课" })
            if (teacher.isNotBlank()) {
                append("（")
                append(teacher)
                append("）")
            }
        }

        val now = System.currentTimeMillis()
        val timeoutMs = (endMillis - now).coerceAtLeast(60_000L)
        val useCountdown = startMillis > now

        val largeIcon = runCatching {
            BitmapFactory.decodeResource(context.resources, R.mipmap.ic_launcher)
        }.getOrNull()

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_reminder_notif)
            .setColor(0xFFE88D89.toInt())
            .setContentTitle(title)
            .setContentText(body)
            .setSubText("提前 $minutesBefore 分钟提醒")
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(contentPi)
            .setTimeoutAfter(timeoutMs)
            .addAction(0, "知道了", dismissPi)
        if (largeIcon != null) {
            builder.setLargeIcon(largeIcon)
        }

        if (useCountdown) {
            builder
                .setWhen(startMillis)
                .setShowWhen(true)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
        }

        try {
            nm.notify(notifId, builder.build())
        } catch (_: SecurityException) {
            // Permission revoked between check and notify.
        }
    }

    fun sendTestNotification(context: Context, minutesBefore: Int) {
        val now = System.currentTimeMillis()
        val fakeStart = now + 4 * 60_000L
        val fakeEnd = fakeStart + 90 * 60_000L
        val zone = ZoneId.systemDefault()
        val range = "${Instant.ofEpochMilli(fakeStart).atZone(zone).toLocalTime().format(TIME_FMT)}-${
            Instant.ofEpochMilli(fakeEnd).atZone(zone).toLocalTime().format(TIME_FMT)
        }"
        showReminderNotification(
            context = context,
            notifId = TEST_NOTIF_ID,
            courseName = "测试提醒 · 高等数学",
            room = "教学楼A-201",
            teacher = "张教授",
            timeRange = range,
            startMillis = fakeStart,
            endMillis = fakeEnd,
            minutesBefore = minutesBefore
        )
    }

    fun enableDndIfNeeded(context: Context) {
        if (!hasDndPermission(context)) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val prefs = context.getSharedPreferences(DND_PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_DND_ACTIVE, false)) return
        val current = nm.currentInterruptionFilter
        if (current != NotificationManager.INTERRUPTION_FILTER_ALL) return
        runCatching {
            nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
        }.onSuccess {
            prefs.edit().putBoolean(KEY_DND_ACTIVE, true).putInt(KEY_PREV_FILTER, current).apply()
        }
    }

    private fun restoreDndIfManaged(context: Context) {
        val prefs = context.getSharedPreferences(DND_PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_DND_ACTIVE, false) || !hasDndPermission(context)) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        // Never override a different mode chosen by the user during class.
        runCatching {
            if (nm.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_PRIORITY) {
                nm.setInterruptionFilter(prefs.getInt(KEY_PREV_FILTER, NotificationManager.INTERRUPTION_FILTER_ALL))
            }
        }.onSuccess { prefs.edit().clear().apply() }
    }

    internal fun findUpcomingReminders(
        courses: List<CourseEntity>,
        timeSlots: List<TimeSlotEntity>,
        settings: ScheduleSettings,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        lookAheadDays: Int = Int.MAX_VALUE,
        nextOnly: Boolean = false
    ): List<UpcomingReminder> {
        if (courses.isEmpty()) return emptyList()
        val startMonday = settings.semesterStartDate.with(DayOfWeek.MONDAY)
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val slotMap = timeSlots.associateBy { it.node }
        val result = mutableListOf<UpcomingReminder>()

        // Iterate scheduled weeks, not every calendar day. Handles future semesters
        // and long breaks without polling or allocating an alarm for each lecture.
        for (course in courses) {
            val startText = course.customStart ?: slotMap[course.startNode]?.startTime ?: continue
            val endText = course.customEnd ?: slotMap[course.endNode]?.endTime ?: continue
            val startTime = parseTimeSafe(startText) ?: continue
            val endTime = parseTimeSafe(endText) ?: continue
            if (!endTime.isAfter(startTime) || course.dayOfWeek !in 1..7) continue
            for (week in course.parsedWeeks()) {
                if (week !in 1..settings.totalWeeks) continue
                val date = startMonday.plusWeeks(week-1L).plusDays(course.dayOfWeek-1L)
                if (ChronoUnit.DAYS.between(today, date) !in 0L..lookAheadDays.toLong()) continue
                val startEpoch = ZonedDateTime.of(date, startTime, zone).toInstant().toEpochMilli()
                val endEpoch = ZonedDateTime.of(date, endTime, zone).toInstant().toEpochMilli()
                val triggerEpoch = startEpoch - settings.reminderMinutesBefore * 60_000L

                if (endEpoch <= nowMillis) continue
                result.add(
                    UpcomingReminder(
                        courseId = course.id,
                        courseName = course.courseName,
                        room = course.room,
                        teacher = course.teacher,
                        startTimeText = startTime.format(TIME_FMT),
                        endTimeText = endTime.format(TIME_FMT),
                        startNode = course.startNode,
                        endNode = course.endNode,
                        triggerEpochMillis = triggerEpoch,
                        startEpochMillis = startEpoch,
                        endEpochMillis = endEpoch
                    )
                )
                // Weeks are sorted. After the next trigger, later weeks of this course cannot win.
                if (nextOnly && triggerEpoch > nowMillis) break
            }
        }

        return result.sortedWith(compareBy({ it.triggerEpochMillis }, { it.startEpochMillis }, { it.courseId }))
    }

    internal fun findCurrentlyActiveClass(
        courses: List<CourseEntity>,
        timeSlots: List<TimeSlotEntity>,
        settings: ScheduleSettings,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault()
    ): UpcomingReminder? {
        return findUpcomingReminders(courses, timeSlots, settings, nowMillis, zone, lookAheadDays = 0)
            .filter { nowMillis in it.startEpochMillis until it.endEpochMillis }
            .maxByOrNull { it.endEpochMillis }
    }

    private fun scheduleAlarm(context: Context, am: AlarmManager, triggerAtMillis: Long, pi: PendingIntent) {
        if (canScheduleExact(context)) {
            try {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
                return
            } catch (_: SecurityException) {
                // Exact alarm access can change between checking and scheduling.
            }
        }
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
    }

    private fun scheduleSimpleAction(context: Context, am: AlarmManager, action: String, reqCode: Int, triggerAtMillis: Long) {
        val intent = Intent(context, ReminderReceiver::class.java).apply { this.action = action }
        val pi = PendingIntent.getBroadcast(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        scheduleAlarm(context, am, triggerAtMillis, pi)
    }

    private fun cancelPendingAlarms(context: Context, am: AlarmManager) {
        listOf(
            ACTION_COURSE_REMINDER to REQ_REMINDER,
            ACTION_DND_START to REQ_DND_START,
            ACTION_DND_END to REQ_DND_END
        ).forEach { (action, code) ->
            val intent = Intent(context, ReminderReceiver::class.java).apply { this.action = action }
            val pi = PendingIntent.getBroadcast(
                context,
                code,
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pi != null) {
                am.cancel(pi)
                pi.cancel()
            }
        }
    }

    private fun computeNotificationId(r: UpcomingReminder): Int {
        val hash = ((r.courseId * 31L) + (r.startEpochMillis / 60_000L)).toInt()
        return 42000 + (hash and 0x0FFF)
    }

    private fun parseTimeSafe(raw: String): LocalTime? =
        runCatching { LocalTime.parse(raw.trim(), TIME_FMT) }.getOrNull()

    private fun ensureSlots(existing: List<TimeSlotEntity>, targetNodes: Int): List<TimeSlotEntity> {
        val map = existing.associateBy { it.node }.toMutableMap()
        val defaults = AppDatabase.DEFAULT_TIME_SLOTS.associateBy { it.node }
        for (n in 1..targetNodes) {
            if (n !in map) {
                val def = defaults[n]
                if (def != null) {
                    map[n] = def
                } else {
                    val prev = map[n - 1]
                    val start = parseTimeSafe(prev?.endTime ?: "21:20")?.plusMinutes(10) ?: LocalTime.of(22, 0)
                    val end = start.plusMinutes(45)
                    map[n] = if (end > start) {
                        TimeSlotEntity(n, start.format(TIME_FMT), end.format(TIME_FMT))
                    } else {
                        TimeSlotEntity(n, "00:00", "00:45")
                    }
                }
            }
        }
        return (1..targetNodes).map { map.getValue(it) }
    }
}

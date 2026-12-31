package com.sleepin.schedule.widget

import android.content.Context
import com.sleepin.schedule.data.local.AppDatabase
import com.sleepin.schedule.data.local.CourseEntity
import com.sleepin.schedule.data.local.ScheduleSettings
import com.sleepin.schedule.data.local.SettingsStore
import com.sleepin.schedule.data.local.TimeSlotEntity
import kotlinx.coroutines.flow.first
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

data class WidgetSnapshot(
    val courses: List<CourseEntity>,
    val timeSlots: List<TimeSlotEntity>,
    val settings: ScheduleSettings,
    val today: LocalDate,
    val currentWeek: Int,
    val todayCourses: List<CourseEntity>
)

object WidgetDataHelper {
    private val TIME_FMT = DateTimeFormatter.ofPattern("HH:mm")

    suspend fun loadSnapshot(context: Context): WidgetSnapshot {
        val appContext = context.applicationContext
        val db = AppDatabase.getInstance(appContext)
        val settings = SettingsStore(appContext).settingsFlow.first()
        val allCourses = db.scheduleDao().getAllCourses()
        val storedSlots = db.scheduleDao().getTimeSlots()
        val today = LocalDate.now()

        val weekDiff = ChronoUnit.DAYS.between(settings.semesterStartDate.with(DayOfWeek.MONDAY), today)
        val rawWeek = if (weekDiff >= 0) (weekDiff / 7L).toInt() + 1 else 1
        val currentWeek = rawWeek.coerceIn(1, settings.totalWeeks)

        val slots = ensureSlots(storedSlots, settings.dailyNodes)
        val todayDow = today.dayOfWeek.value
        val todayCourses = allCourses
            .filter { it.dayOfWeek == todayDow && it.occursInWeek(currentWeek) }
            .sortedWith(compareBy({ it.startNode }, { it.endNode }, { it.id }))

        return WidgetSnapshot(
            courses = allCourses,
            timeSlots = slots,
            settings = settings,
            today = today,
            currentWeek = currentWeek,
            todayCourses = todayCourses
        )
    }

    fun slotTimeRange(course: CourseEntity, slots: List<TimeSlotEntity>): String {
        val s = course.customStart ?: slots.firstOrNull { it.node == course.startNode }?.startTime.orEmpty()
        val e = course.customEnd ?: slots.firstOrNull { it.node == course.endNode }?.endTime.orEmpty()
        return if (s.isNotBlank() && e.isNotBlank()) "$s-$e" else "第${course.startNode}-${course.endNode}节"
    }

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
                    val start = runCatching {
                        LocalTime.parse(prev?.endTime ?: "21:20", TIME_FMT).plusMinutes(10)
                    }.getOrDefault(LocalTime.of(22, 0))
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

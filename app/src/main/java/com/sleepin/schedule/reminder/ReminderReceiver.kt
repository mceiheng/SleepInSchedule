package com.sleepin.schedule.reminder

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val appContext = context.applicationContext

        if (action == ReminderScheduler.ACTION_DISMISS_REMINDER) {
            val notifId = intent.getIntExtra(ReminderScheduler.EXTRA_NOTIF_ID, -1)
            if (notifId >= 0) {
                val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.cancel(notifId)
            }
            return
        }

        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                when (action) {
                    ReminderScheduler.ACTION_COURSE_REMINDER -> {
                        val notifId = intent.getIntExtra(ReminderScheduler.EXTRA_NOTIF_ID, 42000)
                        val name = intent.getStringExtra(ReminderScheduler.EXTRA_COURSE_NAME).orEmpty()
                        val room = intent.getStringExtra(ReminderScheduler.EXTRA_ROOM).orEmpty()
                        val teacher = intent.getStringExtra(ReminderScheduler.EXTRA_TEACHER).orEmpty()
                        val range = intent.getStringExtra(ReminderScheduler.EXTRA_TIME_RANGE).orEmpty()
                        val startMillis = intent.getLongExtra(ReminderScheduler.EXTRA_START_MILLIS, 0L)
                        val endMillis = intent.getLongExtra(ReminderScheduler.EXTRA_END_MILLIS, 0L)
                        val mins = intent.getIntExtra(ReminderScheduler.EXTRA_MINUTES_BEFORE, 15)
                        if (endMillis > System.currentTimeMillis()) {
                            ReminderScheduler.showReminderNotification(
                                context = appContext,
                                notifId = notifId,
                                courseName = name,
                                room = room,
                                teacher = teacher,
                                timeRange = range,
                                startMillis = startMillis,
                                endMillis = endMillis,
                                minutesBefore = mins
                            )
                        }
                        ReminderScheduler.rescheduleBlocking(appContext)
                    }

                    // Re-read settings first. An obsolete alarm must never change DND.
                    ReminderScheduler.ACTION_DND_START,
                    ReminderScheduler.ACTION_DND_END,
                    "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED",
                    Intent.ACTION_BOOT_COMPLETED,
                    Intent.ACTION_MY_PACKAGE_REPLACED,
                    Intent.ACTION_TIME_CHANGED,
                    Intent.ACTION_TIMEZONE_CHANGED,
                    Intent.ACTION_DATE_CHANGED -> {
                        ReminderScheduler.rescheduleBlocking(appContext)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}

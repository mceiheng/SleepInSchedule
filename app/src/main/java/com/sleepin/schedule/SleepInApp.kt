package com.sleepin.schedule

import android.app.Application
import com.sleepin.schedule.data.ScheduleRepository
import com.sleepin.schedule.data.local.AppDatabase
import com.sleepin.schedule.data.local.SettingsStore
import com.sleepin.schedule.reminder.ReminderScheduler

class SleepInApp : Application() {
    val database: AppDatabase by lazy { AppDatabase.getInstance(this) }
    val settingsStore: SettingsStore by lazy { SettingsStore(this) }
    val repository: ScheduleRepository by lazy {
        ScheduleRepository(this, database.scheduleDao(), settingsStore)
    }

    override fun onCreate() {
        super.onCreate()
        ReminderScheduler.ensureChannel(this)
        ReminderScheduler.rescheduleAsync(this)
    }
}

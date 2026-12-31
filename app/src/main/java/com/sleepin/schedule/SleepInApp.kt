package com.sleepin.schedule

import android.app.Application
import com.sleepin.schedule.data.ScheduleRepository
import com.sleepin.schedule.data.local.AppDatabase
import com.sleepin.schedule.data.local.SettingsStore

class SleepInApp : Application() {
    val database: AppDatabase by lazy { AppDatabase.getInstance(this) }
    val settingsStore: SettingsStore by lazy { SettingsStore(this) }
    val repository: ScheduleRepository by lazy {
        ScheduleRepository(this, database.scheduleDao(), settingsStore)
    }
}

package com.sleepin.schedule.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

private val Context.dataStore by preferencesDataStore(name = "pure_schedule_settings")

data class ScheduleSettings(
    val semesterStartDate: LocalDate,
    val totalWeeks: Int = 20,
    val dailyNodes: Int = 11,
    val showSat: Boolean = true,
    val showSun: Boolean = true,
    val showNonCurrentWeek: Boolean = true,
    val showTeacher: Boolean = false,
    val showTimeInLeftAxis: Boolean = true,
    val showGridLines: Boolean = false,
    val itemHeightDp: Int = 66,
    val name:String = "未命名",
    val reminderEnabled: Boolean = false,
    val reminderMinutesBefore: Int = 15,
    val reminderAutoDnd: Boolean = false
) {
    fun weekOn(date:LocalDate):Int? {
        val first = semesterStartDate.with(DayOfWeek.MONDAY)
        val days = date.toEpochDay() - first.toEpochDay()
        return if (days in 0L until totalWeeks * 7L) (days/7).toInt()+1 else null
    }

    fun nearestWeek(date:LocalDate):Int = weekOn(date) ?: if(date < semesterStartDate) 1 else totalWeeks

    fun termLabel(date:LocalDate):String = weekOn(date)?.let { "第${it}周" }
        ?: if (date < semesterStartDate) "未开学" else "已结课"
}

class SettingsStore(private val context: Context) {
    private object Keys {
        val NAME = stringPreferencesKey("name")
        val SEMESTER_START = stringPreferencesKey("semester_start_date")
        val TOTAL_WEEKS = intPreferencesKey("total_weeks")
        val DAILY_NODES = intPreferencesKey("daily_nodes")
        val SHOW_SAT = booleanPreferencesKey("show_sat")
        val SHOW_SUN = booleanPreferencesKey("show_sun")
        val SHOW_NON_CURRENT = booleanPreferencesKey("show_non_current_week")
        val SHOW_TEACHER = booleanPreferencesKey("show_teacher")
        val SHOW_TIME_AXIS = booleanPreferencesKey("show_time_left_axis")
        val SHOW_GRID_LINES = booleanPreferencesKey("show_grid_lines")
        val ITEM_HEIGHT_DP = intPreferencesKey("item_height_dp")
        val REMINDER_ENABLED = booleanPreferencesKey("reminder_enabled")
        val REMINDER_MINUTES = intPreferencesKey("reminder_minutes_before")
        val REMINDER_AUTO_DND = booleanPreferencesKey("reminder_auto_dnd")
    }

    private fun defaultStartMonday(): LocalDate =
        LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    val settingsFlow: Flow<ScheduleSettings> = context.dataStore.data.map { prefs ->
        val rawDate = prefs[Keys.SEMESTER_START]
        val startDate = runCatching {
            if (rawDate.isNullOrBlank()) defaultStartMonday() else LocalDate.parse(rawDate)
        }.getOrElse { defaultStartMonday() }
        ScheduleSettings(
            semesterStartDate = startDate,
            name = prefs[Keys.NAME] ?: "未命名",
            totalWeeks = (prefs[Keys.TOTAL_WEEKS] ?: 20).coerceIn(1, 52),
            dailyNodes = (prefs[Keys.DAILY_NODES] ?: 11).coerceIn(4, 60),
            showSat = prefs[Keys.SHOW_SAT] ?: true,
            showSun = prefs[Keys.SHOW_SUN] ?: true,
            showNonCurrentWeek = prefs[Keys.SHOW_NON_CURRENT] ?: true,
            showTeacher = prefs[Keys.SHOW_TEACHER] ?: false,
            showTimeInLeftAxis = prefs[Keys.SHOW_TIME_AXIS] ?: true,
            showGridLines = prefs[Keys.SHOW_GRID_LINES] ?: false,
            itemHeightDp = (prefs[Keys.ITEM_HEIGHT_DP] ?: 66).coerceIn(44, 88),
            reminderEnabled = prefs[Keys.REMINDER_ENABLED] ?: false,
            reminderMinutesBefore = (prefs[Keys.REMINDER_MINUTES] ?: 15).coerceIn(1, 120),
            reminderAutoDnd = prefs[Keys.REMINDER_AUTO_DND] ?: false
        )
    }

    suspend fun initializeSemester() {
        context.dataStore.edit { if (it[Keys.SEMESTER_START] == null) it[Keys.SEMESTER_START] = defaultStartMonday().toString() }
    }

    suspend fun updateName(value:String) {
        context.dataStore.edit { it[Keys.NAME]=value.trim().ifBlank{"未命名"} }
    }

    suspend fun updateSemesterStartDate(date: LocalDate) {
        context.dataStore.edit { it[Keys.SEMESTER_START] = date.toString() }
    }

    suspend fun updateTotalWeeks(weeks: Int) {
        context.dataStore.edit { it[Keys.TOTAL_WEEKS] = weeks.coerceIn(1, 52) }
    }

    suspend fun updateDailyNodes(nodes: Int) {
        context.dataStore.edit { it[Keys.DAILY_NODES] = nodes.coerceIn(4, 60) }
    }

    suspend fun updateDisplayOptions(
        showSat: Boolean,
        showSun: Boolean,
        showNonCurrentWeek: Boolean,
        showTeacher: Boolean,
        showGridLines: Boolean,
        itemHeightDp: Int
    ) {
        context.dataStore.edit {
            it[Keys.SHOW_SAT] = showSat
            it[Keys.SHOW_SUN] = showSun
            it[Keys.SHOW_NON_CURRENT] = showNonCurrentWeek
            it[Keys.SHOW_TEACHER] = showTeacher
            it[Keys.SHOW_GRID_LINES] = showGridLines
            it[Keys.ITEM_HEIGHT_DP] = itemHeightDp.coerceIn(44, 88)
        }
    }

    suspend fun updateReminderSettings(
        enabled: Boolean,
        minutesBefore: Int,
        autoDnd: Boolean
    ) {
        context.dataStore.edit {
            it[Keys.REMINDER_ENABLED] = enabled
            it[Keys.REMINDER_MINUTES] = minutesBefore.coerceIn(1, 120)
            it[Keys.REMINDER_AUTO_DND] = autoDnd
        }
    }
}

package com.sleepin.schedule.data

import android.content.Context
import com.sleepin.schedule.data.local.CourseEntity
import com.sleepin.schedule.data.local.ScheduleDao
import com.sleepin.schedule.data.local.ScheduleSettings
import com.sleepin.schedule.data.local.SettingsStore
import com.sleepin.schedule.data.local.TimeSlotEntity
import com.sleepin.schedule.reminder.ReminderScheduler
import com.sleepin.schedule.widget.WidgetUpdater
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

class ScheduleRepository(
    private val context: Context,
    private val dao: ScheduleDao,
    private val settingsStore: SettingsStore
) {
    val coursesFlow: Flow<List<CourseEntity>> = dao.observeAllCourses()
    val timeSlotsFlow: Flow<List<TimeSlotEntity>> = dao.observeTimeSlots()
    val settingsFlow: Flow<ScheduleSettings> = settingsStore.settingsFlow

    private fun notifyWidgets() {
        ReminderScheduler.rescheduleAsync(context)
        WidgetUpdater.refreshAll(context)
    }

    suspend fun getAllCourses(): List<CourseEntity> = dao.getAllCourses()
    suspend fun getTimeSlots(): List<TimeSlotEntity> = dao.getTimeSlots()

    suspend fun addCourse(course: CourseEntity): Long = dao.insertCourse(course).also { notifyWidgets() }
    suspend fun updateCourse(course: CourseEntity) {
        dao.updateCourse(course)
        notifyWidgets()
    }
    suspend fun deleteCourse(id: Long) {
        dao.deleteCourseById(id)
        notifyWidgets()
    }
    suspend fun clearCourses() {
        dao.clearAllCourses()
        notifyWidgets()
    }

    suspend fun importCourses(courses: List<CourseEntity>, replaceExisting: Boolean) {
        if (replaceExisting) {
            dao.replaceAllCourses(courses)
        } else {
            dao.insertCourses(courses)
        }
        notifyWidgets()
    }

    suspend fun saveTimeSlots(slots: List<TimeSlotEntity>) {
        dao.replaceTimeSlots(slots)
        notifyWidgets()
    }

    suspend fun initializeSemester() = settingsStore.initializeSemester()
    suspend fun updateName(value: String) = settingsStore.updateName(value)
    suspend fun updateSemesterStartDate(date: LocalDate) {
        settingsStore.updateSemesterStartDate(date)
        notifyWidgets()
    }
    suspend fun updateTotalWeeks(weeks: Int) {
        settingsStore.updateTotalWeeks(weeks)
        notifyWidgets()
    }
    suspend fun updateDailyNodes(nodes: Int) {
        settingsStore.updateDailyNodes(nodes)
        notifyWidgets()
    }
    suspend fun updateDisplayOptions(
        showSat: Boolean,
        showSun: Boolean,
        showNonCurrentWeek: Boolean,
        showTeacher: Boolean,
        showGridLines: Boolean,
        itemHeightDp: Int
    ) {
        settingsStore.updateDisplayOptions(showSat, showSun, showNonCurrentWeek, showTeacher, showGridLines, itemHeightDp)
        notifyWidgets()
    }

    suspend fun updateReminderSettings(
        enabled: Boolean,
        minutesBefore: Int,
        autoDnd: Boolean
    ) {
        settingsStore.updateReminderSettings(enabled, minutesBefore, autoDnd)
        ReminderScheduler.rescheduleAsync(context)
    }
}

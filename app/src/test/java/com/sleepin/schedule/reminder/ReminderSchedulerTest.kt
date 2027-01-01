package com.sleepin.schedule.reminder

import com.sleepin.schedule.data.local.AppDatabase
import com.sleepin.schedule.data.local.CourseEntity
import com.sleepin.schedule.data.local.ScheduleSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class ReminderSchedulerTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val slots = AppDatabase.DEFAULT_TIME_SLOTS
    private val baseSettings = ScheduleSettings(
        semesterStartDate = LocalDate.of(2026, 9, 7), // Monday of week 1
        totalWeeks = 20,
        dailyNodes = 11,
        reminderEnabled = true,
        reminderMinutesBefore = 15,
        reminderAutoDnd = true
    )

    private fun millis(date: LocalDate, hour: Int, minute: Int): Long =
        ZonedDateTime.of(date, LocalTime.of(hour, minute), zone).toInstant().toEpochMilli()

    @Test
    fun picksNextUpcomingClassRespectingMinutesBefore() {
        val courses = listOf(
            CourseEntity(id = 1, courseName = "早八高数", dayOfWeek = 1, startNode = 1, endNode = 2, weeksText = "1-16", room = "A-201"),
            CourseEntity(id = 2, courseName = "上午英语", dayOfWeek = 1, startNode = 3, endNode = 4, weeksText = "1-16", room = "B-305")
        )
        val now = millis(LocalDate.of(2026, 9, 7), 7, 50) // 10 min before 08:00 (trigger 07:45 already passed)
        val upcoming = ReminderScheduler.findUpcomingReminders(courses, slots, baseSettings, now, zone)
        val nextTrigger = upcoming.firstOrNull { it.triggerEpochMillis > now + 1_000L }
        assertNotNull(nextTrigger)
        assertEquals("上午英语", nextTrigger!!.courseName)
        assertEquals(millis(LocalDate.of(2026, 9, 7), 9, 55), nextTrigger.triggerEpochMillis)
    }

    @Test
    fun respectsOddAndEvenWeekPatterns() {
        val courses = listOf(
            CourseEntity(id = 1, courseName = "单周实验", dayOfWeek = 2, startNode = 5, endNode = 6, weeksText = "1-15单"),
            CourseEntity(id = 2, courseName = "双周研讨", dayOfWeek = 2, startNode = 5, endNode = 6, weeksText = "2-16双")
        )
        // Monday of week 2: 2026-09-14
        val now = millis(LocalDate.of(2026, 9, 14), 8, 0)
        val upcoming = ReminderScheduler.findUpcomingReminders(courses, slots, baseSettings, now, zone)
        val first = upcoming.first()
        assertEquals("双周研讨", first.courseName)
        assertEquals(millis(LocalDate.of(2026, 9, 15), 13, 15), first.triggerEpochMillis)
    }

    @Test
    fun supportsCustomStartEndAndActiveClassDetection() {
        val courses = listOf(
            CourseEntity(
                id = 9,
                courseName = "马原",
                dayOfWeek = 4,
                startNode = 7,
                endNode = 8,
                weeksText = "1-16",
                customStart = "15:55",
                customEnd = "17:35"
            )
        )
        val during = millis(LocalDate.of(2026, 9, 10), 16, 10)
        val active = ReminderScheduler.findCurrentlyActiveClass(courses, slots, baseSettings, during, zone)
        assertNotNull(active)
        assertEquals("马原", active!!.courseName)
        assertEquals("15:55", active.startTimeText)
        assertEquals("17:35", active.endTimeText)

        val after = millis(LocalDate.of(2026, 9, 10), 17, 36)
        assertNull(ReminderScheduler.findCurrentlyActiveClass(courses, slots, baseSettings, after, zone))
    }

    @Test fun findsNextCourseAfterLongBreak() {
        val c=CourseEntity(courseName="实验",dayOfWeek=1,startNode=1,endNode=2,weeksText="7")
        val next=ReminderScheduler.findUpcomingReminders(listOf(c),slots,baseSettings,
            millis(LocalDate.of(2026,8,1),12,0),zone)
        assertEquals(1,next.size)
        assertEquals(millis(LocalDate.of(2026,10,19),7,45),next.first().triggerEpochMillis)
    }

    @Test fun retainNextTriggerEvenWhenClassIsAlreadyInProgress() {
        val c=CourseEntity(courseName="实验",dayOfWeek=1,startNode=1,endNode=2,weeksText="1-20")
        val items=ReminderScheduler.findUpcomingReminders(listOf(c),slots,baseSettings,
            millis(LocalDate.of(2026,9,7),8,5),zone,nextOnly=true)
        assertEquals(2,items.size)
        assertEquals(millis(LocalDate.of(2026,9,14),7,45),items.last().triggerEpochMillis)
    }
}

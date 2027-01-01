package com.sleepin.schedule.domain

import com.sleepin.schedule.data.local.AppDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class IcsScheduleCodecTest {

    private val defaultSlots = AppDatabase.DEFAULT_TIME_SLOTS.take(11)

    @Test
    fun parsesWeeklyRRuleWithExdateAndFoldedLine() {
        val ics = (
            "BEGIN:VCALENDAR\r\n" +
                "VERSION:2.0\r\n" +
                "X-WR-TIMEZONE:Asia/Shanghai\r\n" +
                "BEGIN:VEVENT\r\n" +
                "SUMMARY:高等数学\\,上\r\n" +
                "DTSTART;TZID=Asia/Shanghai:20260907T080000\r\n" +
                "DTEND;TZID=Asia/Shanghai:20260907T095000\r\n" +
                "RRULE:FREQ=WEEKLY;COUNT=4\r\n" +
                "EXDATE;TZID=Asia/Shanghai:20260921T080000\r\n" +
                "LOCATION:教学楼A-201\r\n" +
                "DESCRIPTION:授课教师：张教授\\n课前请预习\r\n" +
                " 第一章极限内容\r\n" +
                "END:VEVENT\r\n" +
                "END:VCALENDAR\r\n"
            ).toByteArray(Charsets.UTF_8)

        val cal = IcsScheduleCodec.parseBytes(ics)
        assertEquals(3, cal.occurrences.size)
        val (courses, _) = cal.buildCourses(LocalDate.of(2026, 9, 7), defaultSlots)
        assertEquals(1, courses.size)
        val c = courses[0]
        assertEquals("高等数学,上", c.courseName)
        assertEquals(1, c.dayOfWeek)
        assertEquals(1, c.startNode)
        assertEquals(2, c.endNode)
        assertEquals("教学楼A-201", c.room)
        assertEquals("张教授", c.teacher)
        assertEquals(setOf(1, 2, 4), c.parsedWeeks())
        assertTrue(c.note.contains("第一章极限内容"))
    }

    @Test
    fun mergesExpandedMultiWeekEventsIntoSingleCourse() {
        val ics = """
            BEGIN:VCALENDAR
            VERSION:2.0
            BEGIN:VEVENT
            SUMMARY:数据结构
            DTSTART;TZID=Asia/Shanghai:20260908T101000
            DTEND;TZID=Asia/Shanghai:20260908T120000
            LOCATION:信息楼C-108
            DESCRIPTION:老师:王教授
            END:VEVENT
            BEGIN:VEVENT
            SUMMARY:数据结构
            DTSTART;TZID=Asia/Shanghai:20260915T101000
            DTEND;TZID=Asia/Shanghai:20260915T120000
            LOCATION:信息楼C-108
            DESCRIPTION:老师:王教授
            END:VEVENT
            BEGIN:VEVENT
            SUMMARY:数据结构
            DTSTART;TZID=Asia/Shanghai:20260922T101000
            DTEND;TZID=Asia/Shanghai:20260922T120000
            LOCATION:信息楼C-108
            DESCRIPTION:老师:王教授
            END:VEVENT
            END:VCALENDAR
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val cal = IcsScheduleCodec.parseBytes(ics)
        val (courses, _) = cal.buildCourses(LocalDate.of(2026, 9, 7), defaultSlots)
        assertEquals(1, courses.size)
        val c = courses[0]
        assertEquals(2, c.dayOfWeek)
        assertEquals(3, c.startNode)
        assertEquals(4, c.endNode)
        assertEquals(setOf(1, 2, 3), c.parsedWeeks())
        assertEquals("王教授", c.teacher)
    }

    @Test
    fun supportsBiweeklyOddAndEvenRRule() {
        val ics = """
            BEGIN:VCALENDAR
            VERSION:2.0
            BEGIN:VEVENT
            SUMMARY:实验课单周
            DTSTART;TZID=Asia/Shanghai:20260908T133000
            DTEND;TZID=Asia/Shanghai:20260908T152000
            RRULE:FREQ=WEEKLY;INTERVAL=2;COUNT=3
            LOCATION:实验楼301
            END:VEVENT
            BEGIN:VEVENT
            SUMMARY:研讨课双周
            DTSTART;TZID=Asia/Shanghai:20260915T154000
            DTEND;TZID=Asia/Shanghai:20260915T173000
            RRULE:FREQ=WEEKLY;INTERVAL=2;UNTIL=20261013T235959Z
            LOCATION:教学楼B-202
            END:VEVENT
            END:VCALENDAR
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val cal = IcsScheduleCodec.parseBytes(ics)
        val (courses, _) = cal.buildCourses(LocalDate.of(2026, 9, 7), defaultSlots)
        assertEquals(2, courses.size)
        val odd = courses.first { it.courseName == "实验课单周" }
        val even = courses.first { it.courseName == "研讨课双周" }
        assertEquals(setOf(1, 3, 5), odd.parsedWeeks())
        assertEquals("1-5单", odd.weeksText)
        assertEquals(5, odd.startNode)
        assertEquals(6, odd.endNode)

        assertEquals(setOf(2, 4, 6), even.parsedWeeks())
        assertEquals("2-6双", even.weeksText)
        assertEquals(7, even.startNode)
        assertEquals(8, even.endNode)
    }

    @Test
    fun convertsUtcZToShanghaiAndSnapsWithin15Minutes() {
        // UTC 2026-09-09T00:05:00Z == Asia/Shanghai 2026-09-09 08:05 (within 15m of 08:00 node 1)
        // UTC 2026-09-09T02:55:00Z == Asia/Shanghai 2026-09-09 10:55 (within 15m of 11:00 node 3)
        val ics = """
            BEGIN:VCALENDAR
            VERSION:2.0
            BEGIN:VEVENT
            SUMMARY:三节连堂课
            DTSTART:20260909T000500Z
            DTEND:20260909T025500Z
            LOCATION:主楼501
            END:VEVENT
            END:VCALENDAR
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val cal = IcsScheduleCodec.parseBytes(ics, defaultZone = ZoneId.of("Asia/Shanghai"))
        assertEquals(LocalDate.of(2026, 9, 9), cal.occurrences[0].date)
        val (courses, _) = cal.buildCourses(LocalDate.of(2026, 9, 7), defaultSlots)
        assertEquals(1, courses.size)
        val c = courses[0]
        assertEquals(3, c.dayOfWeek)
        assertEquals(1, c.startNode)
        assertEquals(3, c.endNode)
        assertFalse(cal.shouldSuggestAlignStartDate(LocalDate.of(2026, 9, 7)))
        assertTrue(cal.shouldSuggestAlignStartDate(LocalDate.of(2026, 12, 28)))
    }

    @Test
    fun detectsUtf8BomAndIcsHeader() {
        val raw = "\uFEFFBEGIN:VCALENDAR\r\nVERSION:2.0\r\nBEGIN:VEVENT\r\nSUMMARY:英语\r\n" +
            "DTSTART:20260910T183000\r\nDTEND:20260910T202000\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n"
        val bytes = raw.toByteArray(Charsets.UTF_8)
        assertTrue(IcsScheduleCodec.isIcsContent(bytes, "renamed.dat"))
        val cal = IcsScheduleCodec.parseBytes(bytes)
        assertEquals("UTF-8 BOM", cal.detectedEncoding)
        val (courses, _) = cal.buildCourses(LocalDate.of(2026, 9, 7), defaultSlots)
        assertEquals(1, courses.size)
        assertEquals(9, courses[0].startNode)
        assertEquals(10, courses[0].endNode)
    }

    @Test fun separateRescheduledTimesAndIgnoreCancelledEvents() {
        val cal=IcsScheduleCodec.parseText("""
            BEGIN:VCALENDAR
            BEGIN:VEVENT
            SUMMARY:绘画
            DTSTART:20260907T080000
            DTEND:20260907T085000
            END:VEVENT
            BEGIN:VEVENT
            SUMMARY:绘画
            DTSTART:20260914T081000
            DTEND:20260914T090000
            END:VEVENT
            BEGIN:VEVENT
            SUMMARY:绘画
            STATUS:CANCELLED
            DTSTART:20260921T080000
            DTEND:20260921T085000
            END:VEVENT
            END:VCALENDAR
        """.trimIndent())
        val courses=cal.buildCourses(cal.earliestMonday,defaultSlots).first
        assertEquals(2,cal.occurrences.size)
        assertEquals(2,courses.size)
        assertEquals("08:10",courses.single{it.occursInWeek(2)}.customStart)
        assertEquals("09:00",courses.single{it.occursInWeek(2)}.customEnd)
    }

    @Test fun untilBeforeClassTimeStopsOnPreviousWeek() {
        val cal=IcsScheduleCodec.parseText("""
            BEGIN:VCALENDAR
            BEGIN:VEVENT
            SUMMARY:绘画
            DTSTART:20260907T080000
            DTEND:20260907T085000
            RRULE:FREQ=WEEKLY;UNTIL=20260921T075959
            END:VEVENT
            END:VCALENDAR
        """.trimIndent())
        assertEquals(2, cal.occurrences.size)
    }

    @Test fun exceptionDateUsesCalendarZone() {
        val cal=IcsScheduleCodec.parseText("""
            BEGIN:VCALENDAR
            BEGIN:VEVENT
            SUMMARY:绘画
            DTSTART:20260907T080000
            DTEND:20260907T085000
            RRULE:FREQ=WEEKLY;COUNT=2
            EXDATE;TZID=America/New_York:20260913T200000
            END:VEVENT
            END:VCALENDAR
        """.trimIndent())
        assertEquals(listOf(LocalDate.of(2026,9,7)),cal.occurrences.map{it.date})
    }
}

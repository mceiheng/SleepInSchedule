package com.sleepin.schedule.domain

import com.sleepin.schedule.data.local.CourseEntity
import com.sleepin.schedule.data.local.ScheduleSettings
import com.sleepin.schedule.ui.screens.buildPositionedCardsByDay
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class ScheduleRegressionTest {
    @Test fun semesterBoundariesUseMondayAndDoNotRepeatTheFinalWeek() {
        val term = ScheduleSettings(LocalDate.of(2026,9,9), totalWeeks=2)
        val start = LocalDate.of(2026,9,7)
        assertNull(term.weekOn(start.minusDays(1)))
        assertEquals(1,term.weekOn(start))
        assertEquals(2,term.weekOn(start.plusDays(13)))
        assertNull(term.weekOn(start.plusDays(14)))
        assertEquals(2,term.nearestWeek(start.plusDays(100)))
    }

    @Test fun anOffWeekBridgeCannotHideTwoCurrentClasses() {
        val a=CourseEntity(id=1,courseName="A",dayOfWeek=1,startNode=1,endNode=2,weeksText="1")
        val b=a.copy(id=2,courseName="B",startNode=3,endNode=4)
        val bridge=a.copy(id=3,startNode=2,endNode=3,weeksText="2")
        val cards=buildPositionedCardsByDay(listOf(bridge,b,a),1,true,11,listOf(1)).getValue(1)
        assertEquals(listOf(a,b),cards.map{it.primary})
        assertTrue(cards.all{bridge in it.allOverlapping})
    }

    @Test fun copyingAnEntityMustInvalidateParsedWeeks() {
        val a=CourseEntity(courseName="A",dayOfWeek=1,startNode=1,endNode=2,weeksText="1-15单")
        assertTrue(a.occursInWeek(3))
        assertFalse(a.copy(weeksText="2-16双").occursInWeek(3))
    }

    @Test fun gbkAndQuotedCommasRoundTrip() {
        val data="课程名称,星期,开始节数,结束节数,老师,地点,周数\n\"数学,上\",周三,1,2,,A,\"1,3,5\""
        val c=CsvScheduleCodec.decodeBytes(data.toByteArray(charset("GBK"))).courses.single()
        assertEquals("数学,上",c.courseName)
        assertEquals(setOf(1,3,5),c.parsedWeeks())
        assertEquals(3,c.dayOfWeek)
    }
}

package com.sleepin.schedule.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.sleepin.schedule.domain.WeekPatternParser

@Entity(tableName = "courses")
data class CourseEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val courseName: String,
    val dayOfWeek: Int,      // 1 = 周一 .. 7 = 周日
    val startNode: Int,      // 1-based inclusive
    val endNode: Int,        // 1-based inclusive, >= startNode
    val teacher: String = "",
    val room: String = "",
    val weeksText: String,   // e.g. "1-16", "1-15单", "1、3、5-8"
    val colorIndex: Int = 0, // index into CoursePalette
    val colorHex: String? = null,
    val note: String = "",
    val credit: Float = 0f,
    val customStart: String? = null,
    val customEnd: String? = null,
    val weekNotes: String? = null
) {
    val nodeStep: Int get() = (endNode - startNode + 1).coerceAtLeast(1)

    fun occursInWeek(week: Int): Boolean {
        val parsed = WeekPatternParser.parse(weeksText)
        return week in parsed
    }

    fun parsedWeeks(): Set<Int> = WeekPatternParser.parse(weeksText)
}

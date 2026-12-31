package com.sleepin.schedule.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "time_slots")
data class TimeSlotEntity(
    @PrimaryKey
    val node: Int,          // 1..N
    val startTime: String,  // "HH:mm"
    val endTime: String     // "HH:mm"
)

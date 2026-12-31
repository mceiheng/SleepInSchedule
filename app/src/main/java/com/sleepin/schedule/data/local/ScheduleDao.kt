package com.sleepin.schedule.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ScheduleDao {
    @Query("SELECT * FROM courses ORDER BY dayOfWeek ASC, startNode ASC, id ASC")
    fun observeAllCourses(): Flow<List<CourseEntity>>

    @Query("SELECT * FROM courses ORDER BY dayOfWeek ASC, startNode ASC, id ASC")
    suspend fun getAllCourses(): List<CourseEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCourse(course: CourseEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCourses(courses: List<CourseEntity>)

    @Update
    suspend fun updateCourse(course: CourseEntity)

    @Query("DELETE FROM courses WHERE id = :id")
    suspend fun deleteCourseById(id: Long)

    @Query("DELETE FROM courses")
    suspend fun clearAllCourses()

    @Transaction
    suspend fun replaceAllCourses(courses: List<CourseEntity>) {
        clearAllCourses()
        if (courses.isNotEmpty()) {
            insertCourses(courses)
        }
    }

    @Query("SELECT * FROM time_slots ORDER BY node ASC")
    fun observeTimeSlots(): Flow<List<TimeSlotEntity>>

    @Query("SELECT * FROM time_slots ORDER BY node ASC")
    suspend fun getTimeSlots(): List<TimeSlotEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTimeSlots(slots: List<TimeSlotEntity>)

    @Query("DELETE FROM time_slots")
    suspend fun clearTimeSlots()

    @Transaction
    suspend fun replaceTimeSlots(slots: List<TimeSlotEntity>) {
        clearTimeSlots()
        if (slots.isNotEmpty()) {
            upsertTimeSlots(slots)
        }
    }
}

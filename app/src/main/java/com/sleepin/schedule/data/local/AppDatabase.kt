package com.sleepin.schedule.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Database(
    entities = [CourseEntity::class, TimeSlotEntity::class],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun scheduleDao(): ScheduleDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        val DEFAULT_TIME_SLOTS: List<TimeSlotEntity> = listOf(
            TimeSlotEntity(1, "08:00", "08:50"),
            TimeSlotEntity(2, "09:00", "09:50"),
            TimeSlotEntity(3, "10:10", "11:00"),
            TimeSlotEntity(4, "11:10", "12:00"),
            TimeSlotEntity(5, "13:30", "14:20"),
            TimeSlotEntity(6, "14:30", "15:20"),
            TimeSlotEntity(7, "15:40", "16:30"),
            TimeSlotEntity(8, "16:40", "17:30"),
            TimeSlotEntity(9, "18:30", "19:20"),
            TimeSlotEntity(10, "19:30", "20:20"),
            TimeSlotEntity(11, "20:30", "21:20"),
            TimeSlotEntity(12, "21:30", "22:20")
        )

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: buildDatabase(context.applicationContext).also { INSTANCE = it }
            }
        }

        private fun buildDatabase(context: Context): AppDatabase {
            lateinit var db: AppDatabase
            db = Room.databaseBuilder(
                context,
                AppDatabase::class.java,
                "pure_schedule.db"
            )
                .addMigrations(object : androidx.room.migration.Migration(1, 2) {
                    override fun migrate(db: SupportSQLiteDatabase) {
                        db.execSQL("ALTER TABLE courses ADD COLUMN customStart TEXT")
                        db.execSQL("ALTER TABLE courses ADD COLUMN customEnd TEXT")
                        db.execSQL("ALTER TABLE courses ADD COLUMN weekNotes TEXT")
                    }
                })
                .addCallback(object : Callback() {
                    override fun onCreate(sqliteDb: SupportSQLiteDatabase) {
                        super.onCreate(sqliteDb)
                        CoroutineScope(Dispatchers.IO).launch {
                            db.scheduleDao().upsertTimeSlots(DEFAULT_TIME_SLOTS)
                        }
                    }
                })
                .build()
            return db
        }
    }
}

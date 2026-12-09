package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [PendingLectureEntity::class],
    version = 1,
    exportSchema = false
)
abstract class RafiqLocalDatabase : RoomDatabase() {
    abstract fun pendingLectureDao(): PendingLectureDao

    companion object {
        @Volatile
        private var instance: RafiqLocalDatabase? = null

        fun getInstance(context: Context): RafiqLocalDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    RafiqLocalDatabase::class.java,
                    "rafiq_offline_lectures.db"
                ).build().also { instance = it }
            }
        }
    }
}

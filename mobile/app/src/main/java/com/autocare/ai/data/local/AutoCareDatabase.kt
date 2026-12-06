package com.autocare.ai.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [DiagnosisHistoryEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class AutoCareDatabase : RoomDatabase() {

    abstract fun diagnosisHistoryDao(): DiagnosisHistoryDao

    companion object {
        @Volatile
        private var instance: AutoCareDatabase? = null

        fun getInstance(context: Context): AutoCareDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AutoCareDatabase::class.java,
                    "autocare_ai.db",
                ).build().also { db ->
                    instance = db
                }
            }
        }
    }
}

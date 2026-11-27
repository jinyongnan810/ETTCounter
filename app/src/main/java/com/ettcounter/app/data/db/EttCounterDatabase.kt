package com.ettcounter.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        IngestedFileEntity::class,
        PlaySessionEntity::class,
        MatchEntity::class,
        ShotEventEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class EttCounterDatabase : RoomDatabase() {
    abstract fun dao(): EttCounterDao

    companion object {
        @Volatile
        private var INSTANCE: EttCounterDatabase? = null

        fun getInstance(context: Context): EttCounterDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    EttCounterDatabase::class.java,
                    "ettcounter.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}

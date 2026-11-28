package com.ettcounter.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

// Room database definition holding ingested file watermarks, matches, and shots.
@Database(
    entities = [
        IngestedFileEntity::class,
        MatchEntity::class,
        ShotEventEntity::class,
        MatchPointEntity::class
    ],
    version = 3,
    exportSchema = true
)
abstract class EttCounterDatabase : RoomDatabase() {
    // Provides the DAO used for all database queries and writes.
    abstract fun dao(): EttCounterDao

    // Holds the singleton database instance.
    companion object {
        // Cached thread-safe singleton reference to the database.
        @Volatile
        private var INSTANCE: EttCounterDatabase? = null

        // Returns the singleton EttCounterDatabase, building it lazily if needed.
        fun getInstance(context: Context): EttCounterDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    EttCounterDatabase::class.java,
                    "ettcounter.db"
                )
                    .fallbackToDestructiveMigration()
                    .fallbackToDestructiveMigrationOnDowngrade()
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

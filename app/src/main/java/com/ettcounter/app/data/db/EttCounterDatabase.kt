package com.ettcounter.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        IngestedFileEntity::class,
        PlaySessionEntity::class,
        MatchEntity::class,
        ShotEventEntity::class
    ],
    version = 2,
    exportSchema = true
)
abstract class EttCounterDatabase : RoomDatabase() {
    abstract fun dao(): EttCounterDao

    companion object {
        @Volatile
        private var INSTANCE: EttCounterDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE shot_events RENAME COLUMN topRpm TO topRevPerSec")
                db.execSQL("ALTER TABLE shot_events RENAME COLUMN sideRpm TO sideRevPerSec")
                db.execSQL("ALTER TABLE shot_events RENAME COLUMN totalRpm TO totalRevPerSec")
                db.execSQL(
                    """
                    UPDATE shot_events
                    SET topRevPerSec = topRevPerSec / 60.0,
                        sideRevPerSec = sideRevPerSec / 60.0,
                        totalRevPerSec = totalRevPerSec / 60.0
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): EttCounterDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    EttCounterDatabase::class.java,
                    "ettcounter.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

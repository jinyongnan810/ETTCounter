package com.ettcounter.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

// Room database definition holding ingested file watermarks, sessions, matches, and shots.
@Database(
    entities = [
        IngestedFileEntity::class,
        PlaySessionEntity::class,
        MatchEntity::class,
        ShotEventEntity::class
    ],
    version = 4,
    exportSchema = true
)
abstract class EttCounterDatabase : RoomDatabase() {
    // Provides the DAO used for all database queries and writes.
    abstract fun dao(): EttCounterDao

    // Holds the singleton database instance and schema migrations.
    companion object {
        // Cached thread-safe singleton reference to the database.
        @Volatile
        private var INSTANCE: EttCounterDatabase? = null

        // Migration converting stored shot spin columns from RPM to revolutions per second.
        val MIGRATION_1_2 = object : Migration(1, 2) {
            // Renames RPM columns to rev/s and divides existing stored spin values by 60.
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

        // Migration clearing file watermarks so existing logs are re-parsed with fixed serve/match detection.
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DELETE FROM ingested_files")
            }
        }

        // Migration adding per-shot point win/loss tracking and clearing watermarks to backfill existing logs.
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE shot_events ADD COLUMN pointWon INTEGER DEFAULT NULL")
                db.execSQL("DELETE FROM ingested_files")
            }
        }

        // Returns the singleton EttCounterDatabase, building it lazily if needed.
        fun getInstance(context: Context): EttCounterDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    EttCounterDatabase::class.java,
                    "ettcounter.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

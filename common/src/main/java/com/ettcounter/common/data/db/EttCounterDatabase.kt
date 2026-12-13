package com.ettcounter.common.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

// Room database definition holding ingested file watermarks, daily free-practice summaries, and match summaries.
@Database(
    entities = [
        IngestedFileEntity::class,
        FreePracticeDayEntity::class,
        MatchEntity::class
    ],
    version = 9,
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

        // Migrates schema v7 to v8 by adding the match collection flag and its index.
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE matches ADD COLUMN isCollected INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_matches_isCollected` ON `matches` (`isCollected`)")
            }
        }

        // Migrates schema v8 to v9 by adding individual ball machine return counters.
        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE free_practice_days ADD COLUMN ballMachineCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE matches ADD COLUMN ballMachineCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE matches ADD COLUMN opp_ballMachineCount INTEGER NOT NULL DEFAULT 0")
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
                    .addMigrations(MIGRATION_7_8, MIGRATION_8_9)
                    .fallbackToDestructiveMigration()
                    .fallbackToDestructiveMigrationOnDowngrade()
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

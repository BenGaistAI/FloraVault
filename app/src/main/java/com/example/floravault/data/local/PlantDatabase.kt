package com.example.floravault.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

// Version history:
//   1 → original schema
//   2 → userId column added
//   3 → clean schema with userId; fallback destroys old DB
//   4 → log_entries table added (LogEntry entity)
//   5 → plant_groups table + groupId column on plants
@Database(
    entities = [Plant::class, LogEntry::class, PlantGroup::class],
    version = 5,
    exportSchema = false
)
abstract class PlantDatabase : RoomDatabase() {

    abstract fun plantDao(): PlantDao
    abstract fun logEntryDao(): LogEntryDao
    abstract fun plantGroupDao(): PlantGroupDao

    companion object {
        @Volatile
        private var INSTANCE: PlantDatabase? = null

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE plants ADD COLUMN groupId INTEGER")
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS plant_groups (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        name TEXT NOT NULL,
                        colorHex TEXT NOT NULL DEFAULT '#4CAF50',
                        userId TEXT NOT NULL DEFAULT '',
                        createdAt INTEGER NOT NULL DEFAULT 0
                    )"""
                )
            }
        }

        fun getInstance(context: Context): PlantDatabase =
            INSTANCE ?: synchronized(this) {
                Room.databaseBuilder(
                    context.applicationContext,
                    PlantDatabase::class.java,
                    "flora_vault_db"
                )
                    .addMigrations(MIGRATION_4_5)
                    .fallbackToDestructiveMigration()
                    .build().also { INSTANCE = it }
            }
    }
}

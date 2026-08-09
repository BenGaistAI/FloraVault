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
//   6 → reminder fields on plants + plant_groups
//   7 → nickname column on plants
//   8 → symbol column on plant_groups
//   9 → catalog_species + catalog_photos tables added (Plant Catalog feature)
//   10 → plants.geminiAdvice renamed to aiAdvice (AI provider is no longer named in the schema)
//   11 → supplies_cache table added (Plant Supplies Shopping Assistant feature)
@Database(
    entities = [Plant::class, LogEntry::class, PlantGroup::class, CatalogSpecies::class, CatalogPhoto::class, SuppliesCache::class],
    version = 11,
    exportSchema = false
)
abstract class PlantDatabase : RoomDatabase() {

    abstract fun plantDao(): PlantDao
    abstract fun logEntryDao(): LogEntryDao
    abstract fun plantGroupDao(): PlantGroupDao
    abstract fun catalogDao(): CatalogDao
    abstract fun suppliesCacheDao(): SuppliesCacheDao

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

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Plant reminder columns
                db.execSQL("ALTER TABLE plants ADD COLUMN reminderMode TEXT NOT NULL DEFAULT 'NONE'")
                db.execSQL("ALTER TABLE plants ADD COLUMN waterReminderTimeHour INTEGER NOT NULL DEFAULT 9")
                db.execSQL("ALTER TABLE plants ADD COLUMN waterReminderTimeMinute INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE plants ADD COLUMN waterReminderDays TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE plants ADD COLUMN fertilizeReminderTimeHour INTEGER NOT NULL DEFAULT 9")
                db.execSQL("ALTER TABLE plants ADD COLUMN fertilizeReminderTimeMinute INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE plants ADD COLUMN fertilizeReminderDays TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE plants ADD COLUMN snoozedUntil INTEGER NOT NULL DEFAULT 0")
                // PlantGroup reminder columns
                db.execSQL("ALTER TABLE plant_groups ADD COLUMN reminderMode TEXT NOT NULL DEFAULT 'NONE'")
                db.execSQL("ALTER TABLE plant_groups ADD COLUMN groupWateringIntervalDays INTEGER NOT NULL DEFAULT 7")
                db.execSQL("ALTER TABLE plant_groups ADD COLUMN groupWaterReminderTimeHour INTEGER NOT NULL DEFAULT 9")
                db.execSQL("ALTER TABLE plant_groups ADD COLUMN groupWaterReminderTimeMinute INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE plant_groups ADD COLUMN groupWaterReminderDays TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE plant_groups ADD COLUMN notificationsEnabled INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE plant_groups ADD COLUMN lastGroupWatered INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE plants ADD COLUMN nickname TEXT")
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE plant_groups ADD COLUMN symbol TEXT NOT NULL DEFAULT 'CIRCLE'")
            }
        }

        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS catalog_species (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        userId TEXT NOT NULL,
                        scientificName TEXT NOT NULL,
                        commonName TEXT NOT NULL,
                        familyName TEXT NOT NULL,
                        genusName TEXT NOT NULL,
                        profilePhotoUri TEXT NOT NULL,
                        dateFirstIdentified INTEGER NOT NULL,
                        locationLatitude REAL,
                        locationLongitude REAL,
                        locationName TEXT,
                        inGarden INTEGER NOT NULL DEFAULT 0,
                        photoCount INTEGER NOT NULL DEFAULT 0
                    )"""
                )
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS catalog_photos (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        speciesId INTEGER NOT NULL,
                        userId TEXT NOT NULL,
                        photoUri TEXT NOT NULL,
                        dateTaken INTEGER NOT NULL,
                        locationLatitude REAL,
                        locationLongitude REAL,
                        locationName TEXT,
                        isProfilePhoto INTEGER NOT NULL DEFAULT 0,
                        FOREIGN KEY(speciesId) REFERENCES catalog_species(id) ON DELETE CASCADE
                    )"""
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_catalog_photos_speciesId ON catalog_photos(speciesId)"
                )
            }
        }

        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE plants RENAME COLUMN geminiAdvice TO aiAdvice")
            }
        }

        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS supplies_cache (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        userId TEXT NOT NULL,
                        gardenHash TEXT NOT NULL,
                        suggestionsJson TEXT NOT NULL,
                        lastUpdated INTEGER NOT NULL
                    )"""
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_supplies_cache_userId ON supplies_cache(userId)"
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
                    .addMigrations(
                        MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9,
                        MIGRATION_9_10, MIGRATION_10_11
                    )
                    .fallbackToDestructiveMigration()
                    .build().also { INSTANCE = it }
            }
    }
}

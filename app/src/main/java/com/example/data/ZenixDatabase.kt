package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.model.AiMessageEntity
import com.example.model.BuildEntity
import com.example.model.ProjectEntity

@Database(
    entities = [ProjectEntity::class, BuildEntity::class, AiMessageEntity::class],
    version = 3,
    exportSchema = false
)
abstract class ZenixDatabase : RoomDatabase() {
    abstract fun projectDao(): ProjectDao
    abstract fun buildDao(): BuildDao
    abstract fun aiMessageDao(): AiMessageDao

    companion object {
        @Volatile
        private var INSTANCE: ZenixDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE projects ADD COLUMN splashEnabled INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE projects ADD COLUMN splashColorHex TEXT NOT NULL DEFAULT '#090F1D'")
                db.execSQL("ALTER TABLE projects ADD COLUMN splashDurationMs INTEGER NOT NULL DEFAULT 1200")
                db.execSQL("ALTER TABLE projects ADD COLUMN appThemeMode TEXT NOT NULL DEFAULT 'SYSTEM'")
                db.execSQL("ALTER TABLE projects ADD COLUMN permissionsCsv TEXT NOT NULL DEFAULT 'android.permission.INTERNET,android.permission.ACCESS_NETWORK_STATE'")
                db.execSQL("ALTER TABLE projects ADD COLUMN lastBackupAt INTEGER NOT NULL DEFAULT 0")

                db.execSQL("ALTER TABLE builds ADD COLUMN status TEXT NOT NULL DEFAULT 'SUCCESS'")
                db.execSQL("ALTER TABLE builds ADD COLUMN buildLogs TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE builds ADD COLUMN errorMessage TEXT")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS ai_messages (
                        id TEXT NOT NULL PRIMARY KEY,
                        projectId TEXT NOT NULL,
                        role TEXT NOT NULL,
                        text TEXT NOT NULL,
                        suggestedCode TEXT,
                        suggestedLang TEXT,
                        targetFile TEXT,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE projects ADD COLUMN iconConfigJson TEXT NOT NULL DEFAULT ''")
            }
        }

        fun getInstance(context: Context): ZenixDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    ZenixDatabase::class.java,
                    "zenix_web2apk.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

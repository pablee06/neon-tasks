package de.neontasks.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [Task::class, PendingMessage::class, ConversationMemory::class, AutomationRule::class, PendingDecision::class, ChatMessage::class, MemoryEntry::class, AiActionLog::class], version = 11, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun taskDao(): TaskDao
    abstract fun pendingMessageDao(): PendingMessageDao
    abstract fun conversationMemoryDao(): ConversationMemoryDao
    abstract fun automationRuleDao(): AutomationRuleDao
    abstract fun pendingDecisionDao(): PendingDecisionDao
    abstract fun chatMessageDao(): ChatMessageDao
    abstract fun memoryEntryDao(): MemoryEntryDao
    abstract fun aiActionLogDao(): AiActionLogDao

    companion object {
        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("CREATE TABLE IF NOT EXISTS memory_entries (id TEXT NOT NULL PRIMARY KEY, category TEXT NOT NULL, content TEXT NOT NULL, source TEXT NOT NULL, confidence REAL NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, active INTEGER NOT NULL, expiresAt INTEGER)")
                database.execSQL("CREATE INDEX IF NOT EXISTS index_memory_entries_category_active ON memory_entries(category, active)")
                database.execSQL("CREATE INDEX IF NOT EXISTS index_memory_entries_updatedAt ON memory_entries(updatedAt)")
                database.execSQL("CREATE TABLE IF NOT EXISTS ai_action_log (id TEXT NOT NULL PRIMARY KEY, actionType TEXT NOT NULL, payloadJson TEXT NOT NULL, status TEXT NOT NULL, source TEXT NOT NULL, idempotencyKey TEXT NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, result TEXT NOT NULL)")
                database.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_ai_action_log_idempotencyKey ON ai_action_log(idempotencyKey)")
                database.execSQL("CREATE INDEX IF NOT EXISTS index_ai_action_log_createdAt ON ai_action_log(createdAt)")
            }
        }

        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("CREATE TABLE IF NOT EXISTS chat_messages (id TEXT NOT NULL PRIMARY KEY, role TEXT NOT NULL, content TEXT NOT NULL, attachmentName TEXT NOT NULL, createdAt INTEGER NOT NULL)")
            }
        }

        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE pending_messages ADD COLUMN status TEXT NOT NULL DEFAULT 'QUEUED'")
                database.execSQL("ALTER TABLE pending_messages ADD COLUMN lastError TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("CREATE TABLE IF NOT EXISTS pending_decisions (id TEXT NOT NULL PRIMARY KEY, source TEXT NOT NULL, sender TEXT NOT NULL, message TEXT NOT NULL, candidateJson TEXT NOT NULL, createdAt INTEGER NOT NULL, status TEXT NOT NULL)")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("CREATE TABLE IF NOT EXISTS pending_messages (traceId TEXT NOT NULL PRIMARY KEY, source TEXT NOT NULL, sender TEXT NOT NULL, message TEXT NOT NULL, createdAt INTEGER NOT NULL, attempts INTEGER NOT NULL)")
            }
        }
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE tasks ADD COLUMN sourceHash TEXT")
                database.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_tasks_sourceHash ON tasks(sourceHash)")
            }
        }
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE tasks ADD COLUMN category TEXT NOT NULL DEFAULT 'Sonstiges'")
                database.execSQL("ALTER TABLE tasks ADD COLUMN estimatedDurationMinutes INTEGER")
                database.execSQL("ALTER TABLE tasks ADD COLUMN effort TEXT NOT NULL DEFAULT 'unbekannt'")
                database.execSQL("ALTER TABLE tasks ADD COLUMN location TEXT NOT NULL DEFAULT 'unbekannt'")
                database.execSQL("ALTER TABLE tasks ADD COLUMN doableFromHome INTEGER")
                database.execSQL("ALTER TABLE tasks ADD COLUMN energyLevel TEXT NOT NULL DEFAULT 'unbekannt'")
                database.execSQL("ALTER TABLE tasks ADD COLUMN analysisReason TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE tasks ADD COLUMN sender TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE tasks ADD COLUMN dependsOnTaskIds TEXT NOT NULL DEFAULT ''")
                database.execSQL("ALTER TABLE tasks ADD COLUMN lastReminderAt INTEGER NOT NULL DEFAULT 0")
                database.execSQL("ALTER TABLE tasks ADD COLUMN remindersEnabled INTEGER NOT NULL DEFAULT 1")
                database.execSQL("CREATE TABLE IF NOT EXISTS conversation_memory (source TEXT NOT NULL, sender TEXT NOT NULL, recentMessages TEXT NOT NULL, updatedAt INTEGER NOT NULL, PRIMARY KEY(source, sender))")
                database.execSQL("CREATE TABLE IF NOT EXISTS automation_rules (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, phrase TEXT NOT NULL, action TEXT NOT NULL, enabled INTEGER NOT NULL, createdAt INTEGER NOT NULL)")
            }
        }

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE tasks ADD COLUMN source TEXT NOT NULL DEFAULT ''")
                database.execSQL("ALTER TABLE tasks ADD COLUMN dueDate TEXT")
            }
        }

        @Volatile private var INSTANCE: AppDatabase? = null
        fun get(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "neon_tasks.db"
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11).build().also { INSTANCE = it }
            }
    }
}

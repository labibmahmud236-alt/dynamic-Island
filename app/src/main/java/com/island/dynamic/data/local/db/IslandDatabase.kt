package com.island.dynamic.data.local.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        NotificationHistoryEntity::class,
        AppRuleEntity::class,
        TodoProjectEntity::class,
        TodoTaskEntity::class,
        NoteEntity::class,
        ClipboardEntryEntity::class,
        HabitEntity::class,
        ChatHistoryEntity::class,
        AiUsageLogEntity::class,
        AgentEndpointEntity::class,
        ShelfEntryEntity::class
    ],
    version = 2,
    exportSchema = true
)
abstract class IslandDatabase : RoomDatabase() {
    abstract fun notificationHistoryDao(): NotificationHistoryDao
    abstract fun appRuleDao(): AppRuleDao
    abstract fun todoDao(): TodoDao
    abstract fun noteDao(): NoteDao
    abstract fun clipboardDao(): ClipboardDao
    abstract fun habitDao(): HabitDao
    abstract fun aiChatDao(): AiChatDao
    abstract fun agentDao(): AgentDao
    abstract fun shelfDao(): ShelfDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `todo_projects` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `createdAtMs` INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `todo_tasks` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `projectId` INTEGER NOT NULL, `title` TEXT NOT NULL, `completed` INTEGER NOT NULL, `createdAtMs` INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `quick_notes` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `body` TEXT NOT NULL, `pinned` INTEGER NOT NULL, `updatedAtMs` INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `clipboard_entries` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `contentType` TEXT NOT NULL, `textContent` TEXT NOT NULL, `imagePath` TEXT, `pinned` INTEGER NOT NULL, `sourcePackage` TEXT NOT NULL, `createdAtMs` INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `habits` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `streakCount` INTEGER NOT NULL, `completedDateIso` TEXT NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `ai_chat_history` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `role` TEXT NOT NULL, `content` TEXT NOT NULL, `providerId` TEXT NOT NULL, `model` TEXT NOT NULL, `timestampMs` INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `ai_usage_log` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `providerId` TEXT NOT NULL, `tokensUsed` INTEGER NOT NULL, `estimatedCostUsd` REAL NOT NULL, `timestampMs` INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `agent_endpoints` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `url` TEXT NOT NULL, `lastStatus` TEXT NOT NULL, `isHealthy` INTEGER, `lastLatencyMs` INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `shelf_items` (`id` TEXT NOT NULL, `label` TEXT NOT NULL, `isFile` INTEGER NOT NULL, `filePath` TEXT, `textContent` TEXT, `sizeBytes` INTEGER NOT NULL, `mimeType` TEXT NOT NULL, `addedAtMs` INTEGER NOT NULL, PRIMARY KEY(`id`))")
            }
        }
    }
}

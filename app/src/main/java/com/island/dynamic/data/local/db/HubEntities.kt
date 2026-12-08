package com.island.dynamic.data.local.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "todo_projects")
data class TodoProjectEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "todo_tasks")
data class TodoTaskEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val projectId: Long,
    val title: String,
    val completed: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "quick_notes")
data class NoteEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val title: String,
    val body: String,
    val pinned: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "clipboard_entries")
data class ClipboardEntryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val contentType: String,
    val textContent: String,
    val imagePath: String? = null,
    val pinned: Boolean = false,
    val sourcePackage: String = "",
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "habits")
data class HabitEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val title: String,
    val streakCount: Int = 0,
    val completedDateIso: String = ""
)

@Entity(tableName = "ai_chat_history")
data class ChatHistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val role: String,
    val content: String,
    val providerId: String,
    val model: String,
    val timestampMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "ai_usage_log")
data class AiUsageLogEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val providerId: String,
    val tokensUsed: Long,
    val estimatedCostUsd: Double,
    val timestampMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "agent_endpoints")
data class AgentEndpointEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    val url: String,
    val lastStatus: String = "Idle",
    val isHealthy: Boolean? = null,
    val lastLatencyMs: Long = 0L
)

@Entity(tableName = "shelf_items")
data class ShelfEntryEntity(
    @PrimaryKey
    val id: String,
    val label: String,
    val isFile: Boolean,
    val filePath: String? = null,
    val textContent: String? = null,
    val sizeBytes: Long = 0L,
    val mimeType: String = "application/octet-stream",
    val addedAtMs: Long = System.currentTimeMillis()
)

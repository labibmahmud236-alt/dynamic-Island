package com.island.dynamic.data.local.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "notification_history")
data class NotificationHistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val packageName: String,
    val appName: String,
    val title: String,
    val text: String,
    val senderName: String,
    val timestampMs: Long,
    val otpCode: String? = null
)

@Entity(tableName = "app_rules")
data class AppRuleEntity(
    @PrimaryKey
    val packageName: String,
    val appName: String,
    val enabledForIsland: Boolean = true,
    val isPriority: Boolean = false,
    val isSilent: Boolean = false,
    val isIgnored: Boolean = false,
    val hideContent: Boolean = false,
    val customAccentColorArgb: Long? = null
)

package com.island.dynamic.domain.model

data class AppRule(
    val packageName: String,
    val appName: String,
    val enabledForIsland: Boolean = true,
    val isPriority: Boolean = false,
    val isSilent: Boolean = false,
    val isIgnored: Boolean = false,
    val hideContent: Boolean = false,
    val customAccentColorArgb: Long? = null
)

data class NotificationHistoryItem(
    val id: Long = 0L,
    val packageName: String,
    val appName: String,
    val title: String,
    val text: String,
    val senderName: String,
    val timestampMs: Long,
    val otpCode: String? = null
)

data class InstalledAppInfo(
    val packageName: String,
    val appName: String,
    val isSystemApp: Boolean
)

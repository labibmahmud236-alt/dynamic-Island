package com.island.dynamic.domain.model

enum class IslandPresentationMode {
    IDLE,
    COMPACT_ACTIVITY,
    BANNER,
    EXPANDED_ACTIVITY,
    EXPANDED_QUICK_CONTROLS,
    NOTIFICATION_CENTER,
    EXPANDED_HUB
}

enum class SystemEventType {
    BLUETOOTH_CONNECTED,
    WIFI_CONNECTED,
    SCREEN_RECORDING,
    HOTSPOT,
    RINGER_MODE,
    VOLUME_CHANGE,
    DND_TOGGLE,
    AIRPLANE_MODE,
    FLASHLIGHT,
    ROTATION_LOCK,
    LOW_BATTERY,
    ALARM
}

sealed interface LiveActivityItem {
    val id: String
    val priority: Int

    data class CallActivity(
        override val id: String = "call_active",
        val callerName: String,
        val callerNumber: String,
        val isIncoming: Boolean,
        val isOngoing: Boolean,
        val startedAtMs: Long,
        val photoBytes: ByteArray? = null
    ) : LiveActivityItem {
        override val priority: Int = 100
    }

    data class MediaActivity(
        override val id: String = "media_active",
        val packageName: String,
        val appName: String,
        val title: String,
        val artist: String,
        val albumArtBytes: ByteArray? = null,
        val isPlaying: Boolean,
        val positionMs: Long,
        val durationMs: Long,
        val accentColorArgb: Long = 0xFF38BDF8,
        val shuffleEnabled: Boolean = false,
        val repeatMode: Int = 0, // 0=NONE, 1=ONE, 2=ALL
        val outputDeviceName: String = "Speaker",
        val volumeLevel: Int = 5,
        val maxVolume: Int = 15
    ) : LiveActivityItem {
        override val priority: Int = 70
    }

    data class ChargingActivity(
        override val id: String = "charging_active",
        val batteryPercent: Int,
        val isCharging: Boolean,
        val isFastCharging: Boolean,
        val wattageHint: String = "",
        val temperatureC: Float = 0f
    ) : LiveActivityItem {
        override val priority: Int = 60
    }

    data class TimerActivity(
        override val id: String,
        val title: String,
        val remainingMs: Long,
        val totalMs: Long,
        val isPaused: Boolean,
        val isStopwatch: Boolean = false,
        val elapsedMs: Long = 0L
    ) : LiveActivityItem {
        override val priority: Int = 75
    }

    data class NavigationActivity(
        override val id: String = "nav_active",
        val appName: String,
        val instruction: String,
        val distanceText: String,
        val etaText: String,
        val progressFraction: Float = 0f
    ) : LiveActivityItem {
        override val priority: Int = 80
    }

    data class RideDeliveryActivity(
        override val id: String = "ride_active",
        val appName: String,
        val statusTitle: String,
        val etaText: String,
        val stageLabel: String,
        val progressFraction: Float = 0.4f
    ) : LiveActivityItem {
        override val priority: Int = 78
    }

    data class SystemEventActivity(
        override val id: String,
        val eventType: SystemEventType,
        val title: String,
        val subtitle: String,
        val valuePercent: Int? = null,
        val isActive: Boolean = true,
        val timestampMs: Long = System.currentTimeMillis()
    ) : LiveActivityItem {
        override val priority: Int = 65
    }

    data class ExternalLiveActivity(
        override val id: String,
        val sourcePackage: String,
        val title: String,
        val subtitle: String,
        val progressFraction: Float = -1f,
        val badgeText: String = "",
        val accentColorArgb: Long = 0xFF5EEAD4,
        val expiresAtMs: Long = 0L,
        val pendingActionUri: String = ""
    ) : LiveActivityItem {
        override val priority: Int = 72
    }
}

data class IslandNotification(
    val key: String,
    val packageName: String,
    val appName: String,
    val title: String,
    val text: String,
    val senderName: String = "",
    val messageCount: Int = 1,
    val latestMessages: List<String> = emptyList(),
    val timestampMs: Long = System.currentTimeMillis(),
    val groupKey: String = packageName,
    val isOngoing: Boolean = false,
    val isMessaging: Boolean = false,
    val otpCode: String? = null,
    val hasReplyAction: Boolean = false,
    val accentColorArgb: Long? = null,
    val hideContent: Boolean = false,
    val appIconBytes: ByteArray? = null,
    val largeIconBytes: ByteArray? = null
)

data class PrivacyIndicatorState(
    val cameraActive: Boolean = false,
    val micActive: Boolean = false,
    val screenRecordingActive: Boolean = false
) {
    val anyActive: Boolean
        get() = cameraActive || micActive || screenRecordingActive
}

data class SimSignalInfo(
    val slotIndex: Int,
    val carrierName: String,
    val level: Int, // 0..4
    val networkTypeLabel: String // "5G", "LTE", "4G", "3G", ""
)

data class StatusBarUiState(
    val formattedTime: String = "12:00",
    val batteryPercent: Int = 100,
    val isCharging: Boolean = false,
    val isFastCharging: Boolean = false,
    val wifiConnected: Boolean = false,
    val wifiLevel: Int = 0, // 0..4
    val simSlots: List<SimSignalInfo> = emptyList(),
    val isFullscreenApp: Boolean = false,
    val isLandscape: Boolean = false,
    val isKeyboardOpen: Boolean = false,
    val isScreenOn: Boolean = true,
    val isDeviceLocked: Boolean = false,
    val autoDarkBackground: Boolean = true,
    val matchedBgColorArgb: Long = 0xFF000000,
    val downloadBytesPerSec: Long = 0L,
    val uploadBytesPerSec: Long = 0L
) {
    val shouldHideBar: Boolean
        get() = !isScreenOn || isFullscreenApp
}

data class CutoutGeometry(
    val hasCutout: Boolean = false,
    val centerXpx: Float = 0f,
    val topYpx: Float = 0f,
    val widthPx: Float = 0f,
    val heightPx: Float = 0f,
    val screenWidthPx: Int = 1080,
    val screenHeightPx: Int = 2400,
    val statusBarHeightPx: Int = 84,
    val density: Float = 3f,
    val rotation: Int = 0
)

data class QuickControlsState(
    val wifiEnabled: Boolean = false,
    val bluetoothEnabled: Boolean = false,
    val hotspotEnabled: Boolean = false,
    val flashlightOn: Boolean = false,
    val ringerMode: Int = 2, // AudioManager.RINGER_MODE_NORMAL
    val dndEnabled: Boolean = false,
    val autoRotateEnabled: Boolean = true,
    val airplaneModeOn: Boolean = false,
    val brightnessPercent: Int = 50,
    val mediaVolume: Int = 7,
    val maxMediaVolume: Int = 15,
    val batteryTempC: Float = 30f,
    val batteryPercent: Int = 100,
    val isCharging: Boolean = false
)

data class IslandUiState(
    val settings: IslandSettings = IslandSettings(),
    val isSettingsLoaded: Boolean = false,
    val presentationMode: IslandPresentationMode = IslandPresentationMode.IDLE,
    val activeBannerNotification: IslandNotification? = null,
    val primaryActivity: LiveActivityItem? = null,
    val secondaryActivity: LiveActivityItem? = null,
    val nowPlayingMedia: LiveActivityItem.MediaActivity? = null,
    val notifications: List<IslandNotification> = emptyList(),
    val privacyIndicator: PrivacyIndicatorState = PrivacyIndicatorState(),
    val statusBar: StatusBarUiState = StatusBarUiState(),
    val cutout: CutoutGeometry = CutoutGeometry(),
    val quickControls: QuickControlsState = QuickControlsState(),
    val isDndScheduleActive: Boolean = false,
    val isAccessibilityActive: Boolean = false,
    val isAboveStatusBarOverlay: Boolean = false,
    val isOverlayServiceRunning: Boolean = false,
    val replyInputTargetKey: String? = null,
    val activeHubTool: HubToolId = HubToolId.OVERVIEW,
    val activeHubActionNonce: Long = 0L,
    val hubOpenInSettings: Boolean = false,
    val isHubPinned: Boolean = false,
    val hubKeyboardRequested: Boolean = false,
    val isKeepAwakeActive: Boolean = false,
    val isMicMuted: Boolean = false,
    val pickedColorHex: String? = null
) {
    val allActivities: List<LiveActivityItem>
        get() = listOfNotNull(primaryActivity, secondaryActivity)
}

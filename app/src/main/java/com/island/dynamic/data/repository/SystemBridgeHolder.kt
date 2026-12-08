package com.island.dynamic.data.repository

import android.app.PendingIntent
import javax.inject.Inject
import javax.inject.Singleton

enum class MediaCommand {
    PLAY_PAUSE,
    NEXT,
    PREVIOUS,
    SEEK,
    SHUFFLE_TOGGLE,
    REPEAT_TOGGLE,
    OPEN_OUTPUT_SWITCHER
}

enum class CallCommand {
    ANSWER,
    DECLINE
}

enum class QuickToggleCommand {
    WIFI,
    BLUETOOTH,
    HOTSPOT,
    FLASHLIGHT,
    RINGER_CYCLE,
    DND_TOGGLE,
    AUTO_ROTATE,
    AIRPLANE_PANEL,
    BRIGHTNESS_PERCENT,
    MEDIA_VOLUME,
    KEEP_AWAKE,
    MIC_MUTE
}

/**
 * Decouples UI/Coordinator actions from Android framework services (AccessibilityService,
 * NotificationListenerService, MediaSessionManager, TelecomManager, CameraManager) without
 * creating Hilt circular dependencies or retaining Service contexts after unbind.
 */
@Singleton
class SystemBridgeHolder @Inject constructor() {

    @Volatile
    var lockScreenHandler: (() -> Boolean)? = null

    @Volatile
    var cancelNotificationHandler: ((String) -> Unit)? = null

    @Volatile
    var cancelAllNotificationsHandler: (() -> Unit)? = null

    @Volatile
    var mediaCommandHandler: ((MediaCommand, Long) -> Unit)? = null

    @Volatile
    var callCommandHandler: ((CallCommand) -> Unit)? = null

    @Volatile
    var activeCallAnswerIntent: PendingIntent? = null

    @Volatile
    var activeCallDeclineIntent: PendingIntent? = null

    @Volatile
    var activeCallIsCellular: Boolean = false

    @Volatile
    var quickToggleHandler: ((QuickToggleCommand, Int) -> Unit)? = null

    @Volatile
    var openAppTabHandler: ((String) -> Unit)? = null

    @Volatile
    var pickPixelColorHandler: ((onColorPicked: (String?) -> Unit) -> Unit)? = null
}

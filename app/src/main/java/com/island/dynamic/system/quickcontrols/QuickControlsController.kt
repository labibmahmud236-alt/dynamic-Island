package com.island.dynamic.system.quickcontrols

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import android.telecom.TelecomManager
import androidx.core.content.ContextCompat
import com.island.dynamic.core.logging.CrashLogger
import com.island.dynamic.data.repository.CallCommand
import com.island.dynamic.data.repository.IslandStateCoordinator
import com.island.dynamic.data.repository.QuickToggleCommand
import com.island.dynamic.data.repository.SystemBridgeHolder
import com.island.dynamic.domain.model.LiveActivityItem
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class QuickControlsController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val coordinator: IslandStateCoordinator,
    private val bridgeHolder: SystemBridgeHolder,
    private val crashLogger: CrashLogger
) {
    private val cameraManager by lazy { context.getSystemService(CameraManager::class.java) }
    private val audioManager by lazy { context.getSystemService(AudioManager::class.java) }
    private val notificationManager by lazy { context.getSystemService(NotificationManager::class.java) }
    private val telecomManager by lazy { context.getSystemService(TelecomManager::class.java) }
    private val powerManager by lazy { context.getSystemService(android.os.PowerManager::class.java) }
    private var keepAwakeLock: android.os.PowerManager.WakeLock? = null

    fun attach() {
        bridgeHolder.quickToggleHandler = { cmd, arg -> handleQuickToggle(cmd, arg) }
        bridgeHolder.callCommandHandler = { cmd -> handleCallCommand(cmd) }
    }

    fun detach() {
        bridgeHolder.quickToggleHandler = null
        bridgeHolder.callCommandHandler = null
        runCatching {
            if (keepAwakeLock?.isHeld == true) keepAwakeLock?.release()
        }
        keepAwakeLock = null
    }

    private fun handleQuickToggle(command: QuickToggleCommand, arg: Int) {
        when (command) {
            QuickToggleCommand.WIFI -> openSettingsPanelOrAction(
                panelAction = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Settings.Panel.ACTION_WIFI else null,
                fallbackAction = Settings.ACTION_WIFI_SETTINGS
            )

            QuickToggleCommand.BLUETOOTH -> {
                coordinator.collapseToCompactOrIdle()
                launchActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            }

            QuickToggleCommand.HOTSPOT -> openSettingsPanelOrAction(
                panelAction = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Settings.Panel.ACTION_INTERNET_CONNECTIVITY else null,
                fallbackAction = Settings.ACTION_WIRELESS_SETTINGS
            )

            QuickToggleCommand.AIRPLANE_PANEL -> {
                coordinator.collapseToCompactOrIdle()
                launchActivity(Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS))
            }

            QuickToggleCommand.FLASHLIGHT -> toggleFlashlight()

            QuickToggleCommand.RINGER_CYCLE -> cycleRingerMode()

            QuickToggleCommand.DND_TOGGLE -> toggleDnd()

            QuickToggleCommand.AUTO_ROTATE -> toggleAutoRotate()

            QuickToggleCommand.BRIGHTNESS_PERCENT -> setBrightnessPercent(arg)

            QuickToggleCommand.MEDIA_VOLUME -> setMediaVolume(arg)

            QuickToggleCommand.KEEP_AWAKE -> toggleKeepAwake()

            QuickToggleCommand.MIC_MUTE -> toggleMicMute()
        }
    }

    @Suppress("DEPRECATION")
    private fun toggleKeepAwake() {
        val next = !coordinator.uiState.value.isKeepAwakeActive
        runCatching {
            if (next) {
                val wl = keepAwakeLock ?: powerManager?.newWakeLock(
                    android.os.PowerManager.SCREEN_BRIGHT_WAKE_LOCK or android.os.PowerManager.ACQUIRE_CAUSES_WAKEUP,
                    "DynamicIsland:KeepAwake"
                )?.also { keepAwakeLock = it }
                if (wl != null && !wl.isHeld) {
                    wl.acquire(60 * 60 * 1000L) // 1 hour safety cap
                }
            } else {
                if (keepAwakeLock?.isHeld == true) keepAwakeLock?.release()
            }
            coordinator.setKeepAwakeActive(next)
        }.onFailure {
            crashLogger.logError("QuickControls", "KeepAwake toggle failed", it)
        }
    }

    private fun toggleMicMute() {
        val am = audioManager ?: return
        runCatching {
            val next = !am.isMicrophoneMute
            am.isMicrophoneMute = next
            coordinator.setMicMutedState(am.isMicrophoneMute)
        }.onFailure {
            crashLogger.logError("QuickControls", "MicMute toggle failed", it)
        }
    }

    private fun toggleFlashlight() {
        val cm = cameraManager ?: return
        runCatching {
            val backFlashCam = cm.cameraIdList.firstOrNull { id ->
                val chars = cm.getCameraCharacteristics(id)
                chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                    chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            } ?: cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return

            val next = !coordinator.uiState.value.quickControls.flashlightOn
            cm.setTorchMode(backFlashCam, next)
            coordinator.updateQuickControlsState { it.copy(flashlightOn = next) }
        }.onFailure {
            crashLogger.logError("QuickControls", "Flashlight toggle failed", it)
        }
    }

    private fun cycleRingerMode() {
        val am = audioManager ?: return
        val nm = notificationManager
        val next = when (am.ringerMode) {
            AudioManager.RINGER_MODE_NORMAL -> AudioManager.RINGER_MODE_VIBRATE
            AudioManager.RINGER_MODE_VIBRATE -> AudioManager.RINGER_MODE_SILENT
            else -> AudioManager.RINGER_MODE_NORMAL
        }
        if (next == AudioManager.RINGER_MODE_SILENT && nm?.isNotificationPolicyAccessGranted != true) {
            launchActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            return
        }
        runCatching {
            am.ringerMode = next
            coordinator.updateQuickControlsState { it.copy(ringerMode = next) }
        }.onFailure {
            crashLogger.logError("QuickControls", "Ringer cycle failed", it)
        }
    }

    private fun toggleDnd() {
        val nm = notificationManager ?: return
        if (!nm.isNotificationPolicyAccessGranted) {
            coordinator.collapseToCompactOrIdle()
            launchActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            return
        }
        val currentlyOn = nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
        val nextFilter = if (currentlyOn) {
            NotificationManager.INTERRUPTION_FILTER_ALL
        } else {
            NotificationManager.INTERRUPTION_FILTER_PRIORITY
        }
        runCatching {
            nm.setInterruptionFilter(nextFilter)
            coordinator.updateQuickControlsState { it.copy(dndEnabled = !currentlyOn) }
        }.onFailure {
            crashLogger.logError("QuickControls", "DND toggle failed", it)
        }
    }

    private fun toggleAutoRotate() {
        if (!Settings.System.canWrite(context)) {
            openWriteSettingsPermission()
            return
        }
        val current = Settings.System.getInt(
            context.contentResolver,
            Settings.System.ACCELEROMETER_ROTATION,
            1
        ) == 1
        val nextInt = if (current) 0 else 1
        runCatching {
            Settings.System.putInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, nextInt)
            coordinator.updateQuickControlsState { it.copy(autoRotateEnabled = !current) }
        }
    }

    private fun setBrightnessPercent(percent: Int) {
        if (!Settings.System.canWrite(context)) {
            openWriteSettingsPermission()
            return
        }
        val clamped = percent.coerceIn(1, 100)
        val raw = ((clamped / 100f) * 255f).toInt().coerceIn(5, 255)
        runCatching {
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
            Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, raw)
            coordinator.updateQuickControlsState { it.copy(brightnessPercent = clamped) }
        }
    }

    private fun setMediaVolume(percent: Int) {
        val am = audioManager ?: return
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val clampedPct = percent.coerceIn(0, 100)
        val target = ((clampedPct / 100f) * max).let { kotlin.math.round(it).toInt() }.coerceIn(0, max)
        runCatching {
            am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
            coordinator.updateQuickControlsState { it.copy(mediaVolume = target, maxMediaVolume = max) }
            coordinator.updateMediaVolume(target, max)
        }
    }

    private fun handleCallCommand(command: CallCommand) {
        val hasAnswerPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ANSWER_PHONE_CALLS
        ) == PackageManager.PERMISSION_GRANTED

        val hasActionIntents =
            bridgeHolder.activeCallAnswerIntent != null || bridgeHolder.activeCallDeclineIntent != null
        var handled = false

        if (hasAnswerPerm && (bridgeHolder.activeCallIsCellular || !hasActionIntents)) {
            val tm = telecomManager
            if (tm != null) {
                handled = runCatching {
                    when (command) {
                        CallCommand.ANSWER -> {
                            @Suppress("DEPRECATION")
                            tm.acceptRingingCall()
                            true
                        }
                        CallCommand.DECLINE -> {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                                @Suppress("DEPRECATION")
                                tm.endCall()
                            } else {
                                false
                            }
                        }
                    }
                }.onFailure {
                    crashLogger.logError("QuickControls", "Call command $command failed", it)
                }.getOrDefault(false)
            }
        }

        if (!handled) {
            val pendingIntent = when (command) {
                CallCommand.ANSWER -> bridgeHolder.activeCallAnswerIntent
                CallCommand.DECLINE -> bridgeHolder.activeCallDeclineIntent
            }
            if (pendingIntent != null) {
                runCatching {
                    val options = android.app.ActivityOptions.makeBasic()
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        options.setPendingIntentBackgroundActivityStartMode(
                            android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                        )
                    }
                    pendingIntent.send(context, 0, null, null, null, null, options.toBundle())
                    handled = true
                }.onFailure {
                    crashLogger.logError("QuickControls", "PendingIntent call command $command failed", it)
                }
            }
        }

        val currentCall = coordinator.uiState.value.primaryActivity as? LiveActivityItem.CallActivity
        if (handled && currentCall != null) {
            when (command) {
                CallCommand.ANSWER -> {
                    coordinator.upsertLiveActivity(
                        currentCall.copy(
                            isIncoming = false,
                            isOngoing = true,
                            startedAtMs = System.currentTimeMillis()
                        ),
                        autoExpandBanner = false
                    )
                    coordinator.collapseToCompactOrIdle()
                }
                CallCommand.DECLINE -> {
                    bridgeHolder.activeCallAnswerIntent = null
                    bridgeHolder.activeCallDeclineIntent = null
                    bridgeHolder.activeCallIsCellular = false
                    coordinator.removeLiveActivity(currentCall.id)
                }
            }
        }
    }

    private fun openSettingsPanelOrAction(panelAction: String?, fallbackAction: String) {
        coordinator.collapseToCompactOrIdle()
        val target = if (panelAction != null) Intent(panelAction) else Intent(fallbackAction)
        if (launchActivity(target)) return
        launchActivity(Intent(fallbackAction))
    }

    private fun openWriteSettingsPermission() {
        coordinator.collapseToCompactOrIdle()
        val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
            data = android.net.Uri.parse("package:${context.packageName}")
        }
        launchActivity(intent)
    }

    private fun launchActivity(intent: Intent): Boolean {
        return runCatching {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            coordinator.collapseToCompactOrIdle()
            true
        }.getOrDefault(false)
    }
}

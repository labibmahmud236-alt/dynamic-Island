package com.island.dynamic.ui.state

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.island.dynamic.core.logging.CrashLogger
import com.island.dynamic.data.repository.IslandStateCoordinator
import com.island.dynamic.data.repository.NotificationRepository
import com.island.dynamic.data.repository.SettingsRepository
import com.island.dynamic.domain.model.HubToolId
import com.island.dynamic.domain.model.IslandPresentationMode
import com.island.dynamic.domain.model.IslandSettings
import com.island.dynamic.domain.model.IslandUiState
import com.island.dynamic.domain.model.NotificationHistoryItem
import com.island.dynamic.overlay.IslandCallbacks
import com.island.dynamic.system.api.LiveActivityBroadcastReceiver
import com.island.dynamic.system.service.IslandForegroundService
import com.island.dynamic.system.statusbar.IconBlacklistManager
import com.island.dynamic.tools.hub.ToolHubManager
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AdvancedStatusBarInfo(
    val hasWriteSecureSettings: Boolean = false,
    val shizukuInstalled: Boolean = false,
    val shizukuRunning: Boolean = false,
    val adbCommand: String = "",
    val statusMessage: String? = null
)

@HiltViewModel
class MainViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val notificationRepository: NotificationRepository,
    private val coordinator: IslandStateCoordinator,
    private val iconBlacklistManager: IconBlacklistManager,
    private val crashLogger: CrashLogger,
    val toolHubManager: ToolHubManager
) : ViewModel() {

    val uiState: StateFlow<IslandUiState> = coordinator.uiState

    val notificationHistory: StateFlow<List<NotificationHistoryItem>> =
        notificationRepository.historyFlow.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000L),
            emptyList()
        )

    private val _permissionHealth = MutableStateFlow(PermissionHelper.checkHealth(context))
    val permissionHealth: StateFlow<PermissionHealth> = _permissionHealth.asStateFlow()

    private val _advancedBarInfo = MutableStateFlow(readAdvancedBarInfo())
    val advancedBarInfo: StateFlow<AdvancedStatusBarInfo> = _advancedBarInfo.asStateFlow()

    private val _crashLogs = MutableStateFlow(crashLogger.readLogs())
    val crashLogs: StateFlow<String> = _crashLogs.asStateFlow()

    private val _feedbackBanner = MutableStateFlow<String?>(null)
    val feedbackBanner: StateFlow<String?> = _feedbackBanner.asStateFlow()

    val previewCallbacks = IslandCallbacks(
        onTap = { coordinator.onTapIsland() },
        onLongPress = { coordinator.onLongPressIsland() },
        onDoubleTap = { coordinator.onDoubleTapIsland() },
        onSwipeDown = { coordinator.onSwipeDownIsland() },
        onSwipeUp = { coordinator.collapseToCompactOrIdle() },
        onSwipeHorizontal = { right -> coordinator.onSwipeHorizontalIsland(right) },
        onMediaCommand = { cmd, v -> coordinator.sendMediaCommand(cmd, v) },
        onCallCommand = { cmd -> coordinator.sendCallCommand(cmd) },
        onQuickToggle = { cmd, arg -> coordinator.sendQuickToggle(cmd, arg) },
        onStartTimer = { t, s -> coordinator.startTimer(t, s) },
        onStartStopwatch = { coordinator.startStopwatch() },
        onToggleTimerPause = { id -> coordinator.toggleTimerPause(id) },
        onStopTimer = { id -> coordinator.stopTimer(id) },
        onOpenNotification = { key -> coordinator.openNotification(key) },
        onDismissNotification = { key -> coordinator.dismissNotification(key) },
        onClearAllNotifications = { coordinator.clearAllNotifications() },
        onCopyOtp = { otp -> coordinator.copyOtp(otp) },
        onSetReplyTarget = { key -> coordinator.setReplyTargetKey(key) },
        onSendInlineReply = { key, msg -> coordinator.sendInlineReply(key, msg) },
        onLaunchApp = { pkg -> coordinator.launchAppPackage(pkg) },
        onSelectHubTool = { tool -> coordinator.selectHubTool(tool) },
        onToggleHubPin = { coordinator.toggleHubPin() },
        onOpenHubSettings = { /* handled inside MainActivity navigation */ }
    )

    fun refreshStatus() {
        _permissionHealth.value = PermissionHelper.checkHealth(context)
        _advancedBarInfo.value = readAdvancedBarInfo()
        _crashLogs.value = crashLogger.readLogs()
        if (uiState.value.settings.serviceEnabled &&
            IslandForegroundService.hasRequiredOverlayOrA11y(context)
        ) {
            IslandForegroundService.refresh(context)
        }
    }

    fun toggleServiceEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.update { it.copy(serviceEnabled = enabled) }
            if (enabled) {
                IslandForegroundService.start(context)
            } else {
                IslandForegroundService.stop(context)
            }
        }
    }

    fun toggleCustomStatusBar(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.update { it.copy(statusBarEnabled = enabled) }
            if (!enabled && uiState.value.settings.advancedIconBlacklistEnabled) {
                toggleAdvancedIconBlacklist(false)
            }
        }
    }

    fun isSetupCompletedSync(): Boolean = settingsRepository.isSetupCompletedSync()

    fun markOnboardingCompleted() {
        settingsRepository.markSetupCompletedSync()
        viewModelScope.launch {
            settingsRepository.update {
                it.copy(
                    onboardingCompleted = true,
                    hubSetupCompleted = true
                )
            }
            if (IslandForegroundService.hasRequiredOverlayOrA11y(context)) {
                IslandForegroundService.start(context)
            }
        }
    }

    fun updateSettings(transform: (IslandSettings) -> IslandSettings) {
        viewModelScope.launch {
            settingsRepository.update(transform)
        }
    }

    fun resetSettings() {
        viewModelScope.launch {
            settingsRepository.resetDefaults()
            _feedbackBanner.value = "Settings reset to defaults."
        }
    }

    suspend fun exportSettingsJson(): String = settingsRepository.exportJson()

    fun importSettingsJson(raw: String) {
        viewModelScope.launch {
            val res = settingsRepository.importJson(raw)
            _feedbackBanner.value = if (res.isSuccess) {
                "Settings imported successfully."
            } else {
                "Invalid JSON: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun clearFeedbackBanner() {
        _feedbackBanner.value = null
    }

    // --- Preview / Sandbox triggers ---
    fun setPreviewMode(mode: IslandPresentationMode) {
        when (mode) {
            IslandPresentationMode.IDLE -> coordinator.clearDemoItems()
            IslandPresentationMode.COMPACT_ACTIVITY -> {
                if (uiState.value.primaryActivity == null) coordinator.triggerFakeMusic()
                coordinator.collapseToCompactOrIdle()
            }
            IslandPresentationMode.EXPANDED_ACTIVITY -> {
                if (uiState.value.primaryActivity == null) coordinator.triggerFakeMusic()
                coordinator.onTapIsland()
            }
            IslandPresentationMode.EXPANDED_QUICK_CONTROLS -> coordinator.onSwipeDownIsland()
            IslandPresentationMode.NOTIFICATION_CENTER -> coordinator.openNotificationCenter()
            IslandPresentationMode.BANNER -> coordinator.triggerFakeNotification()
            IslandPresentationMode.EXPANDED_HUB -> coordinator.openExpandedHub()
        }
    }

    fun selectHubTool(tool: HubToolId) = coordinator.selectHubTool(tool)
    fun selectInAppHubTool(tool: HubToolId) = coordinator.selectInAppHubTool(tool)
    fun openExpandedHub(tool: HubToolId? = null) = coordinator.openExpandedHub(tool)
    fun toggleHubPin() = coordinator.toggleHubPin()

    fun triggerFakeNotification() = coordinator.triggerFakeNotification()
    fun triggerFakeOtp() = coordinator.triggerFakeOtp()
    fun triggerFakeMusic() = coordinator.triggerFakeMusic()
    fun triggerFakeCall() = coordinator.triggerFakeCall()
    fun triggerFakeCharging(batteryPercent: Int = 82) = coordinator.triggerFakeCharging(batteryPercent)
    fun triggerFakeNavigation() = coordinator.triggerFakeNavigation()
    fun triggerFakeRide() = coordinator.triggerFakeRide()
    fun clearDemoStates() = coordinator.clearDemoItems()

    fun clearHistory() {
        viewModelScope.launch {
            notificationRepository.clearHistory()
        }
    }

    fun copyText(label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, text))
        _feedbackBanner.value = "$label copied to clipboard."
    }

    // --- Advanced Icon Blacklist & Shizuku ---

    fun toggleAdvancedIconBlacklist(enable: Boolean) {
        viewModelScope.launch {
            val res = if (enable) {
                iconBlacklistManager.applyCleanIconBlacklist()
            } else {
                iconBlacklistManager.restoreOriginalIconBlacklist()
            }
            _advancedBarInfo.value = readAdvancedBarInfo(
                statusMsg = res.exceptionOrNull()?.message ?: if (enable) {
                    "System status icons hidden via icon_blacklist."
                } else {
                    "Original system status icons restored."
                }
            )
        }
    }

    fun grantViaShizuku() {
        viewModelScope.launch {
            val res = iconBlacklistManager.requestGrantViaShizuku()
            if (res.isSuccess) {
                iconBlacklistManager.applyCleanIconBlacklist()
                _advancedBarInfo.value = readAdvancedBarInfo("Granted via Shizuku and applied icon_blacklist.")
            } else {
                _advancedBarInfo.value = readAdvancedBarInfo(res.exceptionOrNull()?.message)
            }
        }
    }

    fun sendDemoExternalBroadcast() {
        val intent = Intent(LiveActivityBroadcastReceiver.ACTION_UPSERT_LIVE_ACTIVITY).apply {
            setPackage(context.packageName)
            putExtra(LiveActivityBroadcastReceiver.EXTRA_ID, "sample_build")
            putExtra(LiveActivityBroadcastReceiver.EXTRA_SOURCE_PACKAGE, context.packageName)
            putExtra(LiveActivityBroadcastReceiver.EXTRA_TITLE, "CI Pipeline #42")
            putExtra(LiveActivityBroadcastReceiver.EXTRA_SUBTITLE, "Compiling APK • 74%")
            putExtra(LiveActivityBroadcastReceiver.EXTRA_PROGRESS, 0.74f)
            putExtra(LiveActivityBroadcastReceiver.EXTRA_BADGE, "74%")
            putExtra(LiveActivityBroadcastReceiver.EXTRA_ACCENT_ARGB, 0xFF38BDF8L)
            putExtra(LiveActivityBroadcastReceiver.EXTRA_TTL_MS, 20_000L)
        }
        context.sendBroadcast(intent)
        _feedbackBanner.value = "Sent sample External Live Activity broadcast."
    }

    fun refreshCrashLogs() {
        _crashLogs.value = crashLogger.readLogs()
    }

    fun clearCrashLogs() {
        crashLogger.clearLogs()
        _crashLogs.value = crashLogger.readLogs()
    }

    private fun readAdvancedBarInfo(statusMsg: String? = null) = AdvancedStatusBarInfo(
        hasWriteSecureSettings = iconBlacklistManager.hasWriteSecureSettings(),
        shizukuInstalled = iconBlacklistManager.isShizukuInstalled(),
        shizukuRunning = iconBlacklistManager.isShizukuRunning(),
        adbCommand = iconBlacklistManager.adbGrantCommand(),
        statusMessage = statusMsg
    )
}

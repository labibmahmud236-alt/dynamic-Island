package com.island.dynamic.data.repository

import android.content.Context
import android.content.Intent
import com.island.dynamic.core.logging.CrashLogger
import com.island.dynamic.core.util.Formatters
import com.island.dynamic.domain.model.CutoutGeometry
import com.island.dynamic.domain.model.DoubleTapAction
import com.island.dynamic.domain.model.HubToolId
import com.island.dynamic.domain.model.IslandNotification
import com.island.dynamic.domain.model.IslandOpenBehavior
import com.island.dynamic.domain.model.IslandOpenDestination
import com.island.dynamic.domain.model.IslandPresentationMode
import com.island.dynamic.domain.model.IslandProfile
import com.island.dynamic.domain.model.IslandSettings
import com.island.dynamic.domain.model.IslandUiState
import com.island.dynamic.domain.model.LiveActivityItem
import com.island.dynamic.domain.model.PrivacyIndicatorState
import com.island.dynamic.domain.model.QuickControlsState
import com.island.dynamic.domain.model.StatusBarUiState
import com.island.dynamic.domain.model.SystemEventType
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class IslandStateCoordinator @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val notificationRepository: NotificationRepository,
    private val bridgeHolder: SystemBridgeHolder,
    private val crashLogger: CrashLogger
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _uiState = MutableStateFlow(IslandUiState())
    val uiState: StateFlow<IslandUiState> = _uiState.asStateFlow()

    private val activitiesMap = ConcurrentHashMap<String, LiveActivityItem>()
    private var activityRotationOffset = 0
    private var dismissedMediaSignature: String? = null

    private var bannerAutoCollapseJob: Job? = null
    private var transientEventCollapseJobs = ConcurrentHashMap<String, Job>()
    private var timerTickerJob: Job? = null

    init {
        scope.launch {
            settingsRepository.isLoadedFlow.collectLatest { loaded ->
                _uiState.update { it.copy(isSettingsLoaded = loaded) }
            }
        }
        scope.launch {
            settingsRepository.settingsFlow.collectLatest { settings ->
                _uiState.update { state ->
                    state.copy(
                        settings = settings,
                        isDndScheduleActive = evaluateDndSchedule(settings)
                    )
                }
            }
        }
        scope.launch {
            notificationRepository.activeNotifications.collectLatest { list ->
                _uiState.update { it.copy(notifications = list) }
            }
        }
    }

    fun setServiceRunningState(running: Boolean) {
        _uiState.update { it.copy(isOverlayServiceRunning = running) }
    }

    fun setAccessibilityActive(active: Boolean) {
        _uiState.update { it.copy(isAccessibilityActive = active) }
    }

    fun setOverlayAboveStatusBar(above: Boolean) {
        _uiState.update { it.copy(isAboveStatusBarOverlay = above) }
    }

    fun updateCutoutGeometry(cutout: CutoutGeometry) {
        _uiState.update { it.copy(cutout = cutout) }
    }

    fun updateStatusBarState(transform: (StatusBarUiState) -> StatusBarUiState) {
        _uiState.update { state ->
            val updatedBar = transform(state.statusBar)
            state.copy(
                statusBar = updatedBar,
                isDndScheduleActive = evaluateDndSchedule(state.settings)
            )
        }
    }

    fun updateQuickControlsState(transform: (QuickControlsState) -> QuickControlsState) {
        _uiState.update { it.copy(quickControls = transform(it.quickControls)) }
    }

    fun updatePrivacyIndicator(transform: (PrivacyIndicatorState) -> PrivacyIndicatorState) {
        _uiState.update { it.copy(privacyIndicator = transform(it.privacyIndicator)) }
    }

    fun upsertLiveActivity(item: LiveActivityItem, autoExpandBanner: Boolean = false) {
        if (item is LiveActivityItem.MediaActivity) {
            updateNowPlayingSnapshot(item)
        }
        activitiesMap[item.id] = item
        if (autoExpandBanner || item is LiveActivityItem.CallActivity) {
            activityRotationOffset = 0
        }
        recomputeActivities(preferredMode = if (autoExpandBanner) IslandPresentationMode.EXPANDED_ACTIVITY else null)
        ensureTimerTickerIfNeeded()
    }

    /**
     * Keeps the Now Playing tool tab populated when playback is paused, stopped, or switching
     * tracks (Next/Previous) WITHOUT letting paused/stopped icons linger on the collapsed pill.
     */
    fun updateNowPlayingSnapshot(media: LiveActivityItem.MediaActivity) {
        val (nextMedia, nextDismissed) = resolveNowPlayingUpdate(
            current = _uiState.value.nowPlayingMedia,
            incoming = media,
            dismissedSignature = dismissedMediaSignature
        )
        dismissedMediaSignature = nextDismissed
        _uiState.update { it.copy(nowPlayingMedia = nextMedia) }
    }

    /**
     * Marks any currently shown Now Playing track as paused instead of making it vanish
     * abruptly when a media player stops or resets its session during track change.
     */
    fun markNowPlayingPausedIfActive() {
        _uiState.update { st ->
            val cur = st.nowPlayingMedia ?: return@update st
            if (cur.isPlaying) st.copy(nowPlayingMedia = cur.copy(isPlaying = false)) else st
        }
    }

    /**
     * Explicitly dismisses the paused/stopped Now Playing card when the user taps the corner `×` button.
     */
    fun dismissNowPlayingMedia() {
        val cur = _uiState.value.nowPlayingMedia
            ?: (activitiesMap["media_active"] as? LiveActivityItem.MediaActivity)
        if (cur != null) {
            dismissedMediaSignature = mediaSignature(cur)
        }
        activitiesMap.remove("media_active")
        _uiState.update { it.copy(nowPlayingMedia = null) }
        recomputeActivities()
    }

    fun removeLiveActivity(id: String) {
        transientEventCollapseJobs.remove(id)?.cancel()
        activitiesMap.remove(id)
        recomputeActivities()
        ensureTimerTickerIfNeeded()
    }

    fun postTransientSystemEvent(
        type: SystemEventType,
        title: String,
        subtitle: String,
        valuePercent: Int? = null,
        durationMs: Long = 3200L
    ) {
        val state = _uiState.value
        if (!state.settings.serviceEnabled || state.isDndScheduleActive) return

        val id = "sys_${type.name}"
        val event = LiveActivityItem.SystemEventActivity(
            id = id,
            eventType = type,
            title = title,
            subtitle = subtitle,
            valuePercent = valuePercent
        )
        activitiesMap[id] = event
        recomputeActivities()

        transientEventCollapseJobs.remove(id)?.cancel()
        transientEventCollapseJobs[id] = scope.launch {
            delay(durationMs)
            activitiesMap.remove(id)
            recomputeActivities()
        }
    }

    fun onNotificationPosted(
        notification: IslandNotification,
        actionHandle: NotificationActionHandle?,
        isSilentRule: Boolean
    ) {
        scope.launch {
            val current = _uiState.value
            if (!current.settings.showSystemNotifsInIsland) {
                return@launch
            }
            notificationRepository.upsertNotification(notification, actionHandle, recordHistory = true)

            val dndActive = evaluateDndSchedule(current.settings)
            _uiState.update { it.copy(isDndScheduleActive = dndActive) }

            if (!current.settings.serviceEnabled || dndActive || isSilentRule || !current.settings.liveNoticesEnabled) {
                return@launch
            }

            // Don't interrupt an active incoming call or expanded quick controls / hub
            val mode = current.presentationMode
            val activePrimary = current.primaryActivity
            if (activePrimary is LiveActivityItem.CallActivity && activePrimary.isIncoming) {
                return@launch
            }
            if (mode == IslandPresentationMode.EXPANDED_QUICK_CONTROLS ||
                mode == IslandPresentationMode.NOTIFICATION_CENTER ||
                mode == IslandPresentationMode.EXPANDED_HUB
            ) {
                return@launch
            }

            val collapseSecs = current.settings.autoCollapseSeconds.coerceIn(2, 20)
            showNotificationBanner(notification, collapseSecs)
        }
    }

    fun onNotificationRemoved(key: String) {
        notificationRepository.removeNotification(key, cancelOnSystem = false)
        _uiState.update { state ->
            if (state.activeBannerNotification?.key == key) {
                val nextMode = if (state.primaryActivity != null) {
                    IslandPresentationMode.COMPACT_ACTIVITY
                } else {
                    IslandPresentationMode.IDLE
                }
                state.copy(
                    activeBannerNotification = null,
                    presentationMode = nextMode,
                    replyInputTargetKey = if (state.replyInputTargetKey == key) null else state.replyInputTargetKey
                )
            } else {
                state
            }
        }
    }

    private fun showNotificationBanner(notification: IslandNotification, collapseSeconds: Int) {
        bannerAutoCollapseJob?.cancel()
        _uiState.update {
            it.copy(
                activeBannerNotification = notification,
                presentationMode = IslandPresentationMode.BANNER
            )
        }
        val delayMs = collapseSeconds.coerceIn(2, 20) * 1000L
        bannerAutoCollapseJob = scope.launch {
            delay(delayMs)
            collapseToCompactOrIdle()
        }
    }

    // --- Gesture Handlers ---

    fun onTapIsland() {
        bannerAutoCollapseJob?.cancel()
        val state = _uiState.value
        val settings = state.settings
        when (state.presentationMode) {
            IslandPresentationMode.IDLE -> {
                // Single-tap on the idle Dynamic Island ALWAYS opens the Tool-Hub directly
                // so all tools are immediately accessible on every tap.
                val targetTool = when {
                    state.activeHubTool in settings.enabledToolsOrder -> state.activeHubTool
                    HubToolId.OVERVIEW in settings.enabledToolsOrder -> HubToolId.OVERVIEW
                    else -> settings.enabledToolsOrder.firstOrNull() ?: HubToolId.OVERVIEW
                }
                _uiState.update {
                    it.copy(
                        presentationMode = IslandPresentationMode.EXPANDED_HUB,
                        activeHubTool = targetTool,
                        hubOpenInSettings = false
                    )
                }
            }
            IslandPresentationMode.COMPACT_ACTIVITY -> {
                val primary = state.primaryActivity
                // Keep incoming/ongoing phone calls opening the call answer/hangup card immediately;
                // for all other states (charging, music, timers, system events), open the full Tool-Hub
                // whenever opensOn == HUB (default) or for recorder/converter activities!
                if (primary is LiveActivityItem.CallActivity) {
                    _uiState.update { it.copy(presentationMode = IslandPresentationMode.EXPANDED_ACTIVITY) }
                    return
                }
                val hubOverrideTool = when (primary) {
                    is LiveActivityItem.ExternalLiveActivity -> when (primary.id) {
                        "recorder_active" -> HubToolId.RECORDER
                        "converter_batch" -> HubToolId.FILES_CONVERTER
                        "song_finder_active" -> HubToolId.SONG_FINDER
                        else -> null
                    }
                    else -> null
                }
                if (hubOverrideTool != null || settings.opensOn == IslandOpenDestination.HUB) {
                    val relatedTool = if (settings.tapPartOpensTool) {
                        relatedToolForActivity(primary)?.takeIf { it in settings.enabledToolsOrder }
                    } else null
                    val chosenTool = hubOverrideTool
                        ?: relatedTool
                        ?: state.activeHubTool.takeIf { it in settings.enabledToolsOrder }
                        ?: HubToolId.OVERVIEW.takeIf { it in settings.enabledToolsOrder }
                        ?: settings.enabledToolsOrder.firstOrNull()
                        ?: HubToolId.OVERVIEW
                    _uiState.update {
                        it.copy(
                            presentationMode = IslandPresentationMode.EXPANDED_HUB,
                            activeHubTool = chosenTool,
                            hubOpenInSettings = false
                        )
                    }
                } else {
                    _uiState.update { it.copy(presentationMode = IslandPresentationMode.EXPANDED_ACTIVITY) }
                }
            }
            IslandPresentationMode.BANNER -> {
                val key = state.activeBannerNotification?.key
                if (key != null && notificationRepository.launchNotificationIntent(key)) {
                    collapseToCompactOrIdle()
                } else {
                    _uiState.update { it.copy(presentationMode = IslandPresentationMode.NOTIFICATION_CENTER) }
                }
            }
            IslandPresentationMode.EXPANDED_ACTIVITY,
            IslandPresentationMode.EXPANDED_QUICK_CONTROLS,
            IslandPresentationMode.NOTIFICATION_CENTER,
            IslandPresentationMode.EXPANDED_HUB -> {
                collapseToCompactOrIdle()
            }
        }
    }

    fun onLongPressIsland() {
        bannerAutoCollapseJob?.cancel()
        val state = _uiState.value
        if (state.settings.openGestureMode == IslandOpenBehavior.LONG_PRESS &&
            state.presentationMode != IslandPresentationMode.EXPANDED_HUB
        ) {
            openHub(relatedToolForActivity(state.primaryActivity))
            return
        }
        val next = when {
            state.presentationMode == IslandPresentationMode.EXPANDED_ACTIVITY ->
                IslandPresentationMode.EXPANDED_QUICK_CONTROLS
            state.primaryActivity != null ->
                IslandPresentationMode.EXPANDED_ACTIVITY
            else ->
                IslandPresentationMode.EXPANDED_QUICK_CONTROLS
        }
        _uiState.update { it.copy(presentationMode = next, replyInputTargetKey = null) }
    }

    fun onSwipeDownIsland() {
        bannerAutoCollapseJob?.cancel()
        val state = _uiState.value
        if (state.settings.openGestureMode == IslandOpenBehavior.SWIPE_DOWN ||
            state.presentationMode == IslandPresentationMode.EXPANDED_QUICK_CONTROLS
        ) {
            openHub(relatedToolForActivity(state.primaryActivity))
        } else {
            _uiState.update {
                it.copy(
                    presentationMode = IslandPresentationMode.EXPANDED_QUICK_CONTROLS,
                    replyInputTargetKey = null
                )
            }
        }
    }

    private fun relatedToolForActivity(item: LiveActivityItem?): HubToolId? = when (item) {
        is LiveActivityItem.MediaActivity -> HubToolId.NOW_PLAYING
        is LiveActivityItem.TimerActivity -> HubToolId.TIMER
        is LiveActivityItem.ExternalLiveActivity -> {
            when (item.id) {
                "converter_batch" -> HubToolId.FILES_CONVERTER
                "recorder_active" -> HubToolId.RECORDER
                "song_finder_active" -> HubToolId.SONG_FINDER
                else -> null
            }
        }
        else -> null
    }

    fun openHub(tool: HubToolId? = null, openSettings: Boolean = false) {
        bannerAutoCollapseJob?.cancel()
        _uiState.update { state ->
            val enabled = state.settings.enabledToolsOrder
            val chosen = when {
                tool != null && (enabled.contains(tool) || openSettings) -> tool
                enabled.contains(state.activeHubTool) -> state.activeHubTool
                else -> enabled.firstOrNull() ?: HubToolId.OVERVIEW
            }
            state.copy(
                presentationMode = IslandPresentationMode.EXPANDED_HUB,
                activeHubTool = chosen,
                hubOpenInSettings = openSettings,
                hubKeyboardRequested = false,
                activeBannerNotification = null,
                replyInputTargetKey = null
            )
        }
    }

    fun selectHubTool(tool: HubToolId) {
        _uiState.update {
            it.copy(
                presentationMode = IslandPresentationMode.EXPANDED_HUB,
                activeHubTool = tool,
                hubOpenInSettings = false,
                hubKeyboardRequested = false
            )
        }
    }

    /**
     * Switches the active Tool-Hub tab from inside the main app without forcing the
     * floating Dynamic Island overlay to expand on top of the app.
     */
    fun selectInAppHubTool(tool: HubToolId) {
        _uiState.update {
            it.copy(
                activeHubTool = tool,
                hubOpenInSettings = false,
                hubKeyboardRequested = false
            )
        }
    }

    fun setHubKeyboardRequested(requested: Boolean) {
        _uiState.update { if (it.hubKeyboardRequested == requested) it else it.copy(hubKeyboardRequested = requested) }
    }

    fun openExpandedHub(tool: HubToolId? = null) = openHub(tool)

    fun toggleHubPin() {
        _uiState.update { it.copy(isHubPinned = !it.isHubPinned) }
    }

    fun openHubSettingsInPanel() {
        _uiState.update {
            it.copy(
                presentationMode = IslandPresentationMode.EXPANDED_HUB,
                hubOpenInSettings = true
            )
        }
    }

    fun triggerHubToolAction() {
        _uiState.update { it.copy(activeHubActionNonce = it.activeHubActionNonce + 1L) }
    }

    fun setKeepAwakeActive(active: Boolean) {
        _uiState.update { it.copy(isKeepAwakeActive = active) }
    }

    fun setMicMutedState(muted: Boolean) {
        _uiState.update { it.copy(isMicMuted = muted) }
    }

    fun setPickedColorHex(hex: String?) {
        _uiState.update { it.copy(pickedColorHex = hex) }
    }

    fun updateMediaPosition(positionMs: Long) {
        val current = activitiesMap["media_active"] as? LiveActivityItem.MediaActivity
        if (current != null) {
            upsertLiveActivity(current.copy(positionMs = positionMs.coerceIn(0L, current.durationMs.coerceAtLeast(1L))))
        } else {
            _uiState.update { st ->
                val sticky = st.nowPlayingMedia ?: return@update st
                st.copy(nowPlayingMedia = sticky.copy(positionMs = positionMs.coerceIn(0L, sticky.durationMs.coerceAtLeast(1L))))
            }
        }
    }

    fun updateMediaVolume(level: Int, maxLevel: Int) {
        val current = activitiesMap["media_active"] as? LiveActivityItem.MediaActivity
        if (current != null) {
            upsertLiveActivity(current.copy(volumeLevel = level, maxVolume = maxLevel.coerceAtLeast(1)))
        } else {
            _uiState.update { st ->
                val sticky = st.nowPlayingMedia ?: return@update st
                st.copy(nowPlayingMedia = sticky.copy(volumeLevel = level, maxVolume = maxLevel.coerceAtLeast(1)))
            }
        }
    }

    fun onSwipeHorizontalIsland(isSwipeRight: Boolean) {
        bannerAutoCollapseJob?.cancel()
        val state = _uiState.value
        when (state.presentationMode) {
            IslandPresentationMode.BANNER -> {
                val key = state.activeBannerNotification?.key
                if (key != null) {
                    notificationRepository.removeNotification(key, cancelOnSystem = true)
                }
                collapseToCompactOrIdle()
            }
            IslandPresentationMode.COMPACT_ACTIVITY,
            IslandPresentationMode.EXPANDED_ACTIVITY -> {
                if (activitiesMap.size > 1) {
                    activityRotationOffset += if (isSwipeRight) 1 else -1
                    recomputeActivities()
                } else {
                    val primary = state.primaryActivity
                    if (primary is LiveActivityItem.SystemEventActivity ||
                        primary is LiveActivityItem.ExternalLiveActivity ||
                        primary is LiveActivityItem.TimerActivity
                    ) {
                        removeLiveActivity(primary.id)
                    } else {
                        collapseToCompactOrIdle()
                    }
                }
            }
            else -> collapseToCompactOrIdle()
        }
    }

    fun lockDeviceScreen() {
        val locked = bridgeHolder.lockScreenHandler?.invoke() ?: false
        if (!locked) {
            crashLogger.logInfo("Coordinator", "Screen lock requested but AccessibilityService inactive")
            postTransientSystemEvent(
                SystemEventType.ROTATION_LOCK,
                "Accessibility Needed",
                "Enable in Setup to Lock"
            )
        }
    }

    fun onDoubleTapIsland() {
        val settings = _uiState.value.settings
        when (settings.doubleTapAction) {
            DoubleTapAction.NONE -> Unit
            DoubleTapAction.LOCK_SCREEN -> lockDeviceScreen()
            DoubleTapAction.TOGGLE_FLASHLIGHT -> {
                bridgeHolder.quickToggleHandler?.invoke(QuickToggleCommand.FLASHLIGHT, 0)
            }
            DoubleTapAction.OPEN_CUSTOM_APP -> {
                val pkg = settings.doubleTapAppPackage
                if (pkg.isNotBlank()) {
                    launchAppPackage(pkg)
                }
            }
            DoubleTapAction.TOGGLE_MEDIA -> {
                bridgeHolder.mediaCommandHandler?.invoke(MediaCommand.PLAY_PAUSE, 0L)
            }
        }
    }

    fun collapseToCompactOrIdle() {
        bannerAutoCollapseJob?.cancel()
        // Never keep a paused/stopped music activity on the collapsed Dynamic Island pill
        val prunedPausedMedia = activitiesMap.entries.removeIf { (_, item) ->
            item is LiveActivityItem.MediaActivity && !item.isPlaying
        }
        val sorted = activitiesMap.values.sortedByDescending { it.priority }
        val rotated = if (sorted.size > 1) {
            val shift = ((activityRotationOffset % sorted.size) + sorted.size) % sorted.size
            sorted.drop(shift) + sorted.take(shift)
        } else {
            sorted
        }
        val nextPrimary = if (prunedPausedMedia) rotated.getOrNull(0) else null
        val nextSecondary = if (prunedPausedMedia) rotated.getOrNull(1) else null

        _uiState.update { state ->
            val effectivePrimary = if (prunedPausedMedia) nextPrimary else state.primaryActivity
            val effectiveSecondary = if (prunedPausedMedia) nextSecondary else state.secondaryActivity
            val target = if (effectivePrimary != null) {
                IslandPresentationMode.COMPACT_ACTIVITY
            } else {
                IslandPresentationMode.IDLE
            }
            state.copy(
                primaryActivity = effectivePrimary,
                secondaryActivity = effectiveSecondary,
                presentationMode = target,
                hubKeyboardRequested = false,
                activeBannerNotification = null,
                replyInputTargetKey = null
            )
        }
    }

    fun openNotificationCenter() {
        bannerAutoCollapseJob?.cancel()
        _uiState.update {
            it.copy(
                presentationMode = IslandPresentationMode.NOTIFICATION_CENTER,
                activeBannerNotification = null
            )
        }
    }

    fun setReplyTargetKey(key: String?) {
        bannerAutoCollapseJob?.cancel()
        _uiState.update { it.copy(replyInputTargetKey = key) }
    }

    fun sendInlineReply(key: String, text: String): Boolean {
        val ok = notificationRepository.sendInlineReply(key, text)
        if (ok) {
            _uiState.update { it.copy(replyInputTargetKey = null) }
            collapseToCompactOrIdle()
        }
        return ok
    }

    fun dismissNotification(key: String) {
        notificationRepository.removeNotification(key, cancelOnSystem = true)
        if (_uiState.value.activeBannerNotification?.key == key) {
            collapseToCompactOrIdle()
        }
    }

    fun clearAllNotifications() {
        notificationRepository.clearAllActive(cancelOnSystem = true)
        collapseToCompactOrIdle()
    }

    fun openNotification(key: String) {
        if (notificationRepository.launchNotificationIntent(key)) {
            collapseToCompactOrIdle()
        }
    }

    fun copyOtp(code: String): Boolean = notificationRepository.copyOtpToClipboard(code)

    fun launchAppPackage(packageName: String) {
        if (packageName.isBlank()) return
        runCatching {
            val intent = context.packageManager.getLaunchIntentForPackage(packageName)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (intent != null) {
                context.startActivity(intent)
                collapseToCompactOrIdle()
            }
        }.onFailure {
            crashLogger.logError("Coordinator", "Failed to launch app $packageName", it)
        }
    }

    // --- Media, Call, Quick Control Forwarding ---

    fun sendMediaCommand(command: MediaCommand, value: Long = 0L) {
        val handler = bridgeHolder.mediaCommandHandler
        if (handler != null) {
            handler.invoke(command, value)
        } else {
            // Fallback local update for demo Fake Music player
            val current = (activitiesMap["media_active"] as? LiveActivityItem.MediaActivity)
                ?: _uiState.value.nowPlayingMedia
                ?: return
            val updated = when (command) {
                MediaCommand.PLAY_PAUSE -> current.copy(isPlaying = !current.isPlaying)
                MediaCommand.NEXT -> current.copy(positionMs = 0L)
                MediaCommand.PREVIOUS -> current.copy(positionMs = 0L)
                MediaCommand.SEEK -> current.copy(positionMs = value.coerceIn(0L, current.durationMs))
                MediaCommand.SHUFFLE_TOGGLE -> current.copy(shuffleEnabled = !current.shuffleEnabled)
                MediaCommand.REPEAT_TOGGLE -> current.copy(repeatMode = (current.repeatMode + 1) % 3)
                MediaCommand.OPEN_OUTPUT_SWITCHER -> current
            }
            upsertLiveActivity(updated)
        }
    }

    fun sendCallCommand(command: CallCommand) {
        val handler = bridgeHolder.callCommandHandler
        if (handler != null) {
            handler.invoke(command)
        }
        // If fake demo call is present, reflect accept/decline immediately
        val call = activitiesMap["call_active"] as? LiveActivityItem.CallActivity ?: return
        if (command == CallCommand.DECLINE) {
            removeLiveActivity("call_active")
        } else if (command == CallCommand.ANSWER && call.isIncoming) {
            upsertLiveActivity(
                call.copy(isIncoming = false, isOngoing = true, startedAtMs = System.currentTimeMillis())
            )
        }
    }

    fun sendQuickToggle(command: QuickToggleCommand, arg: Int = 0) {
        bridgeHolder.quickToggleHandler?.invoke(command, arg)
    }

    // --- Timer & Stopwatch Live Activity ---

    fun startTimer(title: String, durationSeconds: Int) {
        val totalMs = (durationSeconds.coerceAtLeast(1)) * 1000L
        val timer = LiveActivityItem.TimerActivity(
            id = "timer_main",
            title = title,
            remainingMs = totalMs,
            totalMs = totalMs,
            isPaused = false,
            isStopwatch = false
        )
        upsertLiveActivity(timer)
    }

    fun startStopwatch() {
        val sw = LiveActivityItem.TimerActivity(
            id = "timer_main",
            title = "Stopwatch",
            remainingMs = 0L,
            totalMs = 0L,
            isPaused = false,
            isStopwatch = true,
            elapsedMs = 0L
        )
        upsertLiveActivity(sw)
    }

    fun toggleTimerPause(id: String = "timer_main") {
        val current = activitiesMap[id] as? LiveActivityItem.TimerActivity ?: return
        upsertLiveActivity(current.copy(isPaused = !current.isPaused))
    }

    fun stopTimer(id: String = "timer_main") {
        removeLiveActivity(id)
    }

    private fun ensureTimerTickerIfNeeded() {
        val hasActiveTimer = activitiesMap.values.any {
            it is LiveActivityItem.TimerActivity && !it.isPaused
        }
        if (!hasActiveTimer) {
            timerTickerJob?.cancel()
            timerTickerJob = null
            return
        }
        if (timerTickerJob?.isActive == true) return
        timerTickerJob = scope.launch {
            while (true) {
                delay(1000L)
                var anyRunning = false
                val snapshot = activitiesMap.values.filterIsInstance<LiveActivityItem.TimerActivity>()
                for (timer in snapshot) {
                    if (timer.isPaused) continue
                    anyRunning = true
                    if (timer.isStopwatch) {
                        activitiesMap[timer.id] = timer.copy(elapsedMs = timer.elapsedMs + 1000L)
                    } else {
                        val nextRem = (timer.remainingMs - 1000L).coerceAtLeast(0L)
                        if (nextRem == 0L) {
                            activitiesMap[timer.id] = timer.copy(remainingMs = 0L, isPaused = true)
                            playTimerFinishedAlarm()
                            postTransientSystemEvent(
                                type = SystemEventType.ALARM,
                                title = timer.title,
                                subtitle = "Timer finished"
                            )
                        } else {
                            activitiesMap[timer.id] = timer.copy(remainingMs = nextRem)
                        }
                    }
                }
                if (!anyRunning) break
                recomputeActivities()
            }
            timerTickerJob = null
        }
    }

    private fun playTimerFinishedAlarm() {
        runCatching {
            val uri = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_ALARM)
                ?: android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION)
            val ringtone = android.media.RingtoneManager.getRingtone(context, uri)
            ringtone?.play()
            scope.launch {
                delay(3200L)
                runCatching { if (ringtone?.isPlaying == true) ringtone.stop() }
            }
        }
        runCatching {
            val vib = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                context.getSystemService(android.os.VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(android.os.Vibrator::class.java)
            }
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                vib?.vibrate(android.os.VibrationEffect.createOneShot(500L, android.os.VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vib?.vibrate(500L)
            }
        }
    }

    // --- Test Island Sandbox Buttons ---

    fun triggerFakeNotification() {
        val notif = IslandNotification(
            key = "demo_msg_${System.currentTimeMillis()}",
            packageName = "com.whatsapp",
            appName = "WhatsApp",
            title = "Ayaan Rahman",
            senderName = "Ayaan Rahman",
            text = "Hey! Are we still meeting at 6 PM near Dhanmondi?",
            messageCount = 2,
            latestMessages = listOf("Bro you free?", "Hey! Are we still meeting at 6 PM near Dhanmondi?"),
            isMessaging = true,
            hasReplyAction = false,
            accentColorArgb = 0xFF25D366
        )
        onNotificationPosted(notif, null, isSilentRule = false)
    }

    fun triggerFakeOtp() {
        val notif = IslandNotification(
            key = "demo_otp_${System.currentTimeMillis()}",
            packageName = "com.google.android.apps.messaging",
            appName = "Messages",
            title = "bKash Verification",
            senderName = "bKash",
            text = "Your verification OTP is 849201. Never share this code with anyone.",
            otpCode = "849201",
            accentColorArgb = 0xFFE2136E
        )
        onNotificationPosted(notif, null, isSilentRule = false)
    }

    fun triggerFakeMusic() {
        upsertLiveActivity(
            LiveActivityItem.MediaActivity(
                packageName = "com.spotify.music",
                appName = "Spotify",
                title = "Midnight City (Demo)",
                artist = "M83 • Hurry Up, We're Dreaming",
                isPlaying = true,
                positionMs = 74_000L,
                durationMs = 243_000L,
                accentColorArgb = 0xFF1DB954,
                shuffleEnabled = false,
                repeatMode = 0,
                outputDeviceName = "AirPods Pro"
            )
        )
    }

    fun triggerFakeCall() {
        upsertLiveActivity(
            LiveActivityItem.CallActivity(
                callerName = "Nadia Karim",
                callerNumber = "+880 1711-000123",
                isIncoming = true,
                isOngoing = false,
                startedAtMs = System.currentTimeMillis()
            ),
            autoExpandBanner = true
        )
    }

    fun triggerFakeCharging(batteryPercent: Int = 82) {
        upsertLiveActivity(
            LiveActivityItem.ChargingActivity(
                batteryPercent = batteryPercent.coerceIn(1, 100),
                isCharging = true,
                isFastCharging = true,
                wattageHint = "67W Turbo",
                temperatureC = 34.2f
            ),
            autoExpandBanner = false
        )
    }

    fun triggerFakeNavigation() {
        upsertLiveActivity(
            LiveActivityItem.NavigationActivity(
                appName = "Google Maps",
                instruction = "Turn right onto Mirpur Rd",
                distanceText = "350 m",
                etaText = "12 min • 4.2 km",
                progressFraction = 0.62f
            )
        )
    }

    fun triggerFakeRide() {
        upsertLiveActivity(
            LiveActivityItem.RideDeliveryActivity(
                appName = "Uber",
                statusTitle = "Driver arriving in black Prius",
                etaText = "3 min",
                stageLabel = "DHA-GA-21-4490",
                progressFraction = 0.78f
            )
        )
    }

    fun clearDemoItems() {
        activitiesMap.keys
            .filter { it == "call_active" || it == "media_active" || it == "charging_active" || it == "nav_active" || it == "ride_active" || it.startsWith("demo_") || it.startsWith("timer_") }
            .forEach { activitiesMap.remove(it) }
        dismissedMediaSignature = null
        _uiState.update { it.copy(nowPlayingMedia = null) }
        _uiState.value.notifications
            .filter { it.key.startsWith("demo_") }
            .forEach { notificationRepository.removeNotification(it.key, cancelOnSystem = false) }
        recomputeActivities()
        collapseToCompactOrIdle()
    }

    private fun recomputeActivities(preferredMode: IslandPresentationMode? = null) {
        val now = System.currentTimeMillis()
        // Prune expired external live activities
        activitiesMap.entries.removeIf { (_, item) ->
            item is LiveActivityItem.ExternalLiveActivity && item.expiresAtMs > 0L && item.expiresAtMs < now
        }
        // Prune paused/stopped media whenever not actively viewing the Expanded Activity card
        // so stopped music never lingers on the compact Dynamic Island pill.
        val allowPausedMedia = preferredMode == IslandPresentationMode.EXPANDED_ACTIVITY ||
            _uiState.value.presentationMode == IslandPresentationMode.EXPANDED_ACTIVITY
        if (!allowPausedMedia) {
            activitiesMap.entries.removeIf { (_, item) ->
                item is LiveActivityItem.MediaActivity && !item.isPlaying
            }
        }

        val sorted = activitiesMap.values.sortedByDescending { it.priority }
        val rotated = if (sorted.size > 1) {
            val shift = ((activityRotationOffset % sorted.size) + sorted.size) % sorted.size
            sorted.drop(shift) + sorted.take(shift)
        } else {
            sorted
        }

        val primary = rotated.getOrNull(0)
        val secondary = rotated.getOrNull(1)

        _uiState.update { state ->
            val nextMode = when {
                preferredMode != null -> preferredMode
                state.presentationMode == IslandPresentationMode.EXPANDED_QUICK_CONTROLS ||
                    state.presentationMode == IslandPresentationMode.NOTIFICATION_CENTER ||
                    state.presentationMode == IslandPresentationMode.EXPANDED_HUB ||
                    state.presentationMode == IslandPresentationMode.BANNER -> state.presentationMode
                state.presentationMode == IslandPresentationMode.EXPANDED_ACTIVITY && primary == null ->
                    IslandPresentationMode.IDLE
                state.presentationMode == IslandPresentationMode.IDLE && primary != null ->
                    IslandPresentationMode.COMPACT_ACTIVITY
                state.presentationMode == IslandPresentationMode.COMPACT_ACTIVITY && primary == null ->
                    IslandPresentationMode.IDLE
                else -> state.presentationMode
            }
            state.copy(
                primaryActivity = primary,
                secondaryActivity = secondary,
                presentationMode = nextMode
            )
        }
    }

    private fun evaluateDndSchedule(settings: IslandSettings): Boolean {
        if (!settings.dndScheduleEnabled) return false
        val cal = Calendar.getInstance()
        val nowMins = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        return Formatters.isWithinDndSchedule(
            nowMinutesOfDay = nowMins,
            startHour = settings.dndStartHour,
            startMinute = settings.dndStartMinute,
            endHour = settings.dndEndHour,
            endMinute = settings.dndEndMinute
        )
    }

    companion object {
        fun mediaSignature(media: LiveActivityItem.MediaActivity): String =
            "${media.packageName}|${media.title.trim()}"

        /**
         * Pure state-transition rule for sticky `Now Playing` retention:
         * - Playing media always clears any prior `×` dismissal and appears immediately.
         * - Paused/stopped media stays visible in `Now Playing` (for resume or Next/Prev)
         *   UNLESS the user explicitly tapped `×` to dismiss that exact track.
         */
        fun resolveNowPlayingUpdate(
            current: LiveActivityItem.MediaActivity?,
            incoming: LiveActivityItem.MediaActivity,
            dismissedSignature: String?
        ): Pair<LiveActivityItem.MediaActivity?, String?> {
            val sig = mediaSignature(incoming)
            if (incoming.isPlaying) {
                return incoming to null
            }
            if (dismissedSignature != null && dismissedSignature == sig) {
                return current to dismissedSignature
            }
            return incoming to dismissedSignature
        }
    }
}

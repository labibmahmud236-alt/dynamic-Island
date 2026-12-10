package com.island.dynamic.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.island.dynamic.MainActivity
import com.island.dynamic.core.logging.CrashLogger
import com.island.dynamic.core.util.LocaleHelper
import com.island.dynamic.data.repository.IslandStateCoordinator
import com.island.dynamic.domain.model.IslandPresentationMode
import com.island.dynamic.domain.model.IslandScreenEdge
import com.island.dynamic.domain.model.IslandUiState
import com.island.dynamic.domain.model.LandscapeBehavior
import com.island.dynamic.system.cutout.CutoutDetector
import com.island.dynamic.tools.hub.ToolHubManager
import com.island.dynamic.ui.hub.LocalCrestPalette
import com.island.dynamic.ui.hub.LocalIsOverlaySurface
import com.island.dynamic.ui.hub.resolveCrestPalette
import com.island.dynamic.ui.hub.resolveGlassMetrics
import com.island.dynamic.ui.theme.DynamicIslandTheme
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Owns the single active pair of system overlay windows (Custom Status Bar + Dynamic Island).
 * Supports both TYPE_ACCESSIBILITY_OVERLAY (preferred, covers status bar and lock screen reliably)
 * and TYPE_APPLICATION_OVERLAY (fallback when AccessibilityService is not yet enabled).
 */
@Singleton
class OverlayWindowHost @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val coordinator: IslandStateCoordinator,
    private val cutoutDetector: CutoutDetector,
    private val crashLogger: CrashLogger,
    private val toolHubManager: ToolHubManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var windowManager: WindowManager? = null
    private var ownerToken: Any? = null
    private var currentWindowType: Int = -1

    private var statusBarLifecycle: OverlayLifecycleOwner? = null
    private var islandLifecycle: OverlayLifecycleOwner? = null

    private var statusBarView: ComposeView? = null
    private var islandRootContainer: IslandHostRootContainer? = null

    private var statusBarParams: WindowManager.LayoutParams? = null
    private var islandParams: WindowManager.LayoutParams? = null

    private var stateCollectorJob: Job? = null
    private var shrinkDelayJob: Job? = null
    private var lastAppliedSignature: String = ""
    private var wasExpanded: Boolean = false
    private var lastExpandedAtMs: Long = 0L

    private val callbacks = IslandCallbacks(
        onTap = { coordinator.onTapIsland() },
        onLongPress = { coordinator.onLongPressIsland() },
        onDoubleTap = { coordinator.onDoubleTapIsland() },
        onSwipeDown = { coordinator.onSwipeDownIsland() },
        onSwipeUp = { coordinator.collapseToCompactOrIdle() },
        onSwipeHorizontal = { right -> coordinator.onSwipeHorizontalIsland(right) },
        onMediaCommand = { cmd, v -> coordinator.sendMediaCommand(cmd, v) },
        onCallCommand = { cmd -> coordinator.sendCallCommand(cmd) },
        onQuickToggle = { cmd, arg -> coordinator.sendQuickToggle(cmd, arg) },
        onStartTimer = { title, sec -> coordinator.startTimer(title, sec) },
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
        onOpenHubSettings = {
            coordinator.collapseToCompactOrIdle()
            runCatching {
                appContext.startActivity(
                    Intent(appContext, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        putExtra("open_hub_settings", true)
                    }
                )
            }
        }
    )

    fun attach(hostContext: Context, windowType: Int, owner: Any) {
        if (ownerToken === owner && currentWindowType == windowType && islandRootContainer != null) {
            refreshCutout()
            return
        }

        // Accessibility overlay always takes precedence over fallback application overlay
        if (currentWindowType == WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY &&
            windowType != WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY &&
            islandRootContainer != null
        ) {
            return
        }

        val isAppOverlay = windowType == WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY ||
            windowType == @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
        if (isAppOverlay && !Settings.canDrawOverlays(hostContext)) {
            return
        }

        detachInternal()

        val wm = hostContext.getSystemService(WindowManager::class.java) ?: return
        windowManager = wm
        ownerToken = owner
        currentWindowType = windowType

        refreshCutout()
        val initialState = coordinator.uiState.value

        mountStatusBarWindow(hostContext, wm, windowType, initialState)
        mountIslandWindow(hostContext, wm, windowType, initialState)

        stateCollectorJob = scope.launch {
            coordinator.uiState.collectLatest { state ->
                syncWindowLayoutParams(state)
            }
        }

        coordinator.setServiceRunningState(true)
        crashLogger.logInfo("OverlayHost", "Attached overlay windows (type=$windowType)")
    }

    fun detachIfOwner(owner: Any) {
        if (ownerToken !== owner) return
        detachInternal()
    }

    fun refreshCutout() {
        coordinator.updateCutoutGeometry(cutoutDetector.detectCurrentGeometry())
    }

    fun isAttached(): Boolean = islandRootContainer != null

    private fun detachInternal() {
        stateCollectorJob?.cancel()
        stateCollectorJob = null
        shrinkDelayJob?.cancel()
        shrinkDelayJob = null

        val wm = windowManager
        statusBarView?.let { v ->
            runCatching { wm?.removeViewImmediate(v) }
        }
        islandRootContainer?.let { v ->
            runCatching { wm?.removeViewImmediate(v) }
        }

        statusBarLifecycle?.performDestroy()
        islandLifecycle?.performDestroy()

        statusBarView = null
        islandRootContainer = null
        statusBarLifecycle = null
        islandLifecycle = null
        statusBarParams = null
        islandParams = null
        windowManager = null
        ownerToken = null
        currentWindowType = -1
        lastAppliedSignature = ""
    }

    private fun mountStatusBarWindow(
        hostContext: Context,
        wm: WindowManager,
        windowType: Int,
        initialState: IslandUiState
    ) {
        val life = OverlayLifecycleOwner().apply { performCreate() }
        statusBarLifecycle = life

        val cutout = initialState.cutout
        val barH = cutout.statusBarHeightPx.coerceAtLeast((28f * cutout.density).toInt())

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            barH,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
            applyCutoutMode(this)
        }
        statusBarParams = params

        val cv = ComposeView(hostContext).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setViewTreeLifecycleOwner(life)
            setViewTreeViewModelStoreOwner(life)
            setViewTreeSavedStateRegistryOwner(life)
            setContent {
                val state by coordinator.uiState.collectAsState()
                val settings = state.settings
                val localized = remember(settings.appLanguage) {
                    LocaleHelper.localizedContext(appContext, settings.appLanguage)
                }
                val isWide = state.presentationMode != IslandPresentationMode.IDLE &&
                    state.presentationMode != IslandPresentationMode.COMPACT_ACTIVITY
                val density = state.cutout.density.coerceAtLeast(1f)
                val heightDp = (state.cutout.statusBarHeightPx / density).coerceAtLeast(28f).dp
                val (boxW, boxH, _) = computeTargetIslandBoxSize(state, isPreviewMode = false)
                val splitExtraDp = if (state.presentationMode == IslandPresentationMode.COMPACT_ACTIVITY &&
                    state.secondaryActivity != null
                ) boxH.value + 10f else 0f
                val totalWpx = ((boxW.value + splitExtraDp) * density)
                val screenWdp = state.cutout.screenWidthPx / density
                val islandLeftDp = CutoutDetector.computeClampedLeftX(
                    cutout = state.cutout,
                    islandWidthPx = totalWpx,
                    offsetXDp = settings.offsetXDp,
                    edgePaddingDp = 12f
                ) / density
                val islandRightDp = islandLeftDp + (totalWpx / density)

                val palette = remember(
                    settings.hubColorPreset,
                    settings.hubStyleMode,
                    settings.hubPureBlack,
                    settings.hubGlassGlossiness
                ) {
                    resolveCrestPalette(settings)
                }

                CompositionLocalProvider(
                    LocalContext provides localized,
                    LocalConfiguration provides localized.resources.configuration,
                    LocalCrestPalette provides palette
                ) {
                    DynamicIslandTheme(palette = palette) {
                        StatusBarOverlayContent(
                            statusBar = state.statusBar,
                            settings = settings,
                            barHeightDp = heightDp,
                            isIslandWide = isWide,
                            islandLeftDp = islandLeftDp,
                            islandRightDp = islandRightDp,
                            screenWidthDp = screenWdp
                        )
                    }
                }
            }
        }
        statusBarView = cv
        runCatching { wm.addView(cv, params) }
            .onFailure { crashLogger.logError("OverlayHost", "Failed to add status bar window", it) }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun mountIslandWindow(
        hostContext: Context,
        wm: WindowManager,
        windowType: Int,
        initialState: IslandUiState
    ) {
        val life = OverlayLifecycleOwner().apply { performCreate() }
        islandLifecycle = life

        val params = buildIslandLayoutParams(windowType, initialState)
        islandParams = params

        val composeView = ComposeView(hostContext).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setViewTreeLifecycleOwner(life)
            setViewTreeViewModelStoreOwner(life)
            setViewTreeSavedStateRegistryOwner(life)
            setContent {
                val state by coordinator.uiState.collectAsState()
                val localized = remember(state.settings.appLanguage) {
                    LocaleHelper.localizedContext(appContext, state.settings.appLanguage)
                }
                val palette = remember(
                    state.settings.hubColorPreset,
                    state.settings.hubStyleMode,
                    state.settings.hubPureBlack,
                    state.settings.hubGlassGlossiness
                ) {
                    resolveCrestPalette(state.settings)
                }
                CompositionLocalProvider(
                    LocalContext provides localized,
                    LocalConfiguration provides localized.resources.configuration,
                    LocalCrestPalette provides palette,
                    LocalIsOverlaySurface provides true
                ) {
                    DynamicIslandTheme(palette = palette) {
                        val isCollapsedMode = state.presentationMode == IslandPresentationMode.IDLE ||
                            state.presentationMode == IslandPresentationMode.COMPACT_ACTIVITY
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            DynamicIslandSurface(
                                uiState = state,
                                callbacks = callbacks,
                                isPreviewMode = false,
                                toolHubManager = toolHubManager,
                                expandTouchHitZone = isCollapsedMode
                            )
                        }
                    }
                }
            }
        }

        val container = IslandHostRootContainer(
            context = hostContext,
            onOutsideTouch = {
                // Ignore synthetic ACTION_OUTSIDE emitted immediately during expand flag/focus transition
                if (android.os.SystemClock.elapsedRealtime() - lastExpandedAtMs < 400L) {
                    return@IslandHostRootContainer
                }
                val st = coordinator.uiState.value
                val mode = st.presentationMode
                if (mode != IslandPresentationMode.IDLE &&
                    mode != IslandPresentationMode.COMPACT_ACTIVITY &&
                    !(mode == IslandPresentationMode.EXPANDED_HUB && st.isHubPinned)
                ) {
                    coordinator.collapseToCompactOrIdle()
                }
            }
        ).apply {
            // Root view attached to WindowManager MUST hold ViewTree owners for WindowRecomposer!
            setViewTreeLifecycleOwner(life)
            setViewTreeViewModelStoreOwner(life)
            setViewTreeSavedStateRegistryOwner(life)
            addView(
                composeView,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )
        }

        lastAppliedSignature = "${params.width}_${params.height}_${params.x}_${params.y}_${params.flags}_${params.gravity}"
        islandRootContainer = container
        runCatching { wm.addView(container, params) }
            .onFailure { crashLogger.logError("OverlayHost", "Failed to add island window", it) }
    }

    private fun syncWindowLayoutParams(state: IslandUiState) {
        val wm = windowManager ?: return
        val container = islandRootContainer ?: return
        val sbView = statusBarView
        val sbParams = statusBarParams
        val curParams = islandParams ?: return

        val hideInLandscape = state.statusBar.isLandscape &&
            state.settings.landscapeBehavior == LandscapeBehavior.HIDE
        val hideInFullscreen = state.settings.autoHideFullscreen &&
            state.statusBar.isFullscreenApp &&
            state.presentationMode == IslandPresentationMode.IDLE

        val shouldShow = state.settings.serviceEnabled &&
            !hideInLandscape &&
            !hideInFullscreen &&
            (state.statusBar.isScreenOn || state.settings.showOnAlwaysOnDisplay) &&
            (!state.statusBar.isDeviceLocked || state.settings.showOnLockScreen || state.settings.showOnAlwaysOnDisplay)

        container.visibility = if (shouldShow) View.VISIBLE else View.GONE

        if (sbView != null && sbParams != null && sbView.isAttachedToWindow) {
            val hideSbForFullscreen = state.settings.autoHideFullscreen && state.statusBar.isFullscreenApp
            val hideSbForLandscapeKbd = state.settings.autoHideLandscapeKeyboard &&
                state.statusBar.isLandscape && state.statusBar.isKeyboardOpen
            val hideSbOnLock = state.statusBar.isDeviceLocked && !state.settings.showOnLockScreen
            val showSbWin = state.settings.serviceEnabled &&
                state.settings.statusBarEnabled &&
                state.statusBar.isScreenOn &&
                !hideSbForFullscreen &&
                !hideSbForLandscapeKbd &&
                !hideSbOnLock
            val targetVis = if (showSbWin) View.VISIBLE else View.GONE
            if (sbView.visibility != targetVis) {
                sbView.visibility = targetVis
            }
            val newBarH = state.cutout.statusBarHeightPx.coerceAtLeast((28f * state.cutout.density).toInt())
            if (sbParams.height != newBarH) {
                sbParams.height = newBarH
                runCatching { wm.updateViewLayout(sbView, sbParams) }
            }
        }

        val isNowExpanded = state.presentationMode != IslandPresentationMode.IDLE &&
            state.presentationMode != IslandPresentationMode.COMPACT_ACTIVITY
        if (isNowExpanded && !wasExpanded) {
            lastExpandedAtMs = android.os.SystemClock.elapsedRealtime()
        }
        wasExpanded = isNowExpanded

        val target = buildIslandLayoutParams(currentWindowType, state)
        val blurSig = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) target.blurBehindRadius else 0
        val sig = "${target.width}_${target.height}_${target.x}_${target.y}_${target.flags}_${target.gravity}_$blurSig"
        if (sig == lastAppliedSignature || !container.isAttachedToWindow) return

        val isShrinking = target.width < curParams.width || target.height < curParams.height
        shrinkDelayJob?.cancel()
        if (isShrinking && target.flags == curParams.flags) {
            shrinkDelayJob = scope.launch {
                delay(320L)
                applyParamsUpdate(wm, container, curParams, target, sig)
            }
        } else {
            applyParamsUpdate(wm, container, curParams, target, sig)
        }
    }

    private fun applyParamsUpdate(
        wm: WindowManager,
        container: View,
        curParams: WindowManager.LayoutParams,
        target: WindowManager.LayoutParams,
        sig: String
    ) {
        curParams.width = target.width
        curParams.height = target.height
        curParams.x = target.x
        curParams.y = target.y
        curParams.gravity = target.gravity
        curParams.flags = target.flags
        curParams.softInputMode = target.softInputMode
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            curParams.blurBehindRadius = target.blurBehindRadius
        }
        lastAppliedSignature = sig
        runCatching { wm.updateViewLayout(container, curParams) }
    }

    private fun buildIslandLayoutParams(
        windowType: Int,
        state: IslandUiState
    ): WindowManager.LayoutParams {
        val density = state.cutout.density.coerceAtLeast(1f)
        val (boxW, boxH, _) = computeTargetIslandBoxSize(state, isPreviewMode = false)

        val splitExtraDp = if (state.presentationMode == IslandPresentationMode.COMPACT_ACTIVITY &&
            state.secondaryActivity != null
        ) {
            boxH.value + 10f
        } else {
            0f
        }

        val isExpanded = state.presentationMode != IslandPresentationMode.IDLE &&
            state.presentationMode != IslandPresentationMode.COMPACT_ACTIVITY
        val padPx = (24f * density).toInt()
        val topGlowPadPx = 0
        val contentWpx = ((boxW.value + splitExtraDp) * density).toInt()
        val contentHpx = (boxH.value * density).toInt()

        val edge = state.settings.islandScreenEdge
        val screenW = state.cutout.screenWidthPx.coerceAtLeast(contentWpx + padPx)
        val screenH = state.cutout.screenHeightPx.coerceAtLeast(contentHpx + padPx)

        val leftX = when (edge) {
            IslandScreenEdge.LEFT -> (8f * density).toInt()
            IslandScreenEdge.RIGHT -> (screenW - contentWpx - (8f * density).toInt()).coerceAtLeast(0)
            else -> CutoutDetector.computeClampedLeftX(
                cutout = state.cutout,
                islandWidthPx = contentWpx.toFloat(),
                offsetXDp = state.settings.offsetXDp,
                edgePaddingDp = 12f
            )
        }
        val topY = when (edge) {
            IslandScreenEdge.BOTTOM -> (screenH - (contentHpx + padPx) - (14f * density).toInt()).coerceAtLeast(0)
            IslandScreenEdge.LEFT, IslandScreenEdge.RIGHT -> ((screenH - (contentHpx + padPx)) / 2).coerceAtLeast(0)
            IslandScreenEdge.TOP -> (CutoutDetector.computeTopY(
                cutout = state.cutout,
                islandHeightPx = contentHpx.toFloat(),
                topMarginDp = state.settings.topMarginDp,
                offsetYDp = state.settings.offsetYDp
            ) - topGlowPadPx).coerceAtLeast(0)
        }

        // In collapsed states (IDLE / COMPACT_ACTIVITY), provide a generous invisible touch hit-zone
        // centered around the camera cutout that also extends 18dp below the status bar so thumb taps
        // reliably trigger even in fallback TYPE_APPLICATION_OVERLAY mode on HyperOS/MIUI/Android 12+.
        val winW = if (!isExpanded) {
            maxOf(contentWpx + (28f * density).toInt(), (124f * density).toInt())
                .coerceAtMost(screenW)
        } else {
            contentWpx + padPx
        }
        val winH = if (!isExpanded) {
            val minTouchBottomPx = if (edge == IslandScreenEdge.TOP) {
                state.cutout.statusBarHeightPx + (18f * density).toInt()
            } else {
                topY + contentHpx + (24f * density).toInt()
            }
            maxOf(
                contentHpx + (24f * density).toInt(),
                (minTouchBottomPx - topY).coerceAtLeast((58f * density).toInt())
            ).coerceAtMost((92f * density).toInt())
        } else {
            contentHpx + padPx + topGlowPadPx
        }

        val needsKeyboard = state.replyInputTargetKey != null ||
            state.presentationMode == IslandPresentationMode.EXPANDED_HUB

        var flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN

        if (!isExpanded) {
            flags = flags or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        }
        if (state.isKeepAwakeActive) {
            flags = flags or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        }
        if (!needsKeyboard) {
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        }
        if (isExpanded) {
            flags = flags or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
        }
        if (state.settings.showOnLockScreen) {
            @Suppress("DEPRECATION")
            flags = flags or WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
        }

        val useRealGlassBlur = state.presentationMode == IslandPresentationMode.EXPANDED_HUB &&
            state.settings.hubColorPreset.isGlassTheme &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        if (useRealGlassBlur) {
            flags = flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
        }

        val horizontalSlack = (winW - contentWpx).coerceAtLeast(0)
        return WindowManager.LayoutParams(
            winW,
            winH,
            windowType,
            flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (leftX - horizontalSlack / 2).coerceIn(0, (screenW - winW).coerceAtLeast(0))
            y = topY
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                blurBehindRadius = if (useRealGlassBlur) {
                    resolveGlassMetrics(state.settings.hubGlassGlossiness).overlayBlurRadiusPx
                } else {
                    0
                }
            }
            softInputMode = if (needsKeyboard) {
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN
            } else {
                WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED
            }
            applyCutoutMode(this)
        }
    }

    private fun applyCutoutMode(params: WindowManager.LayoutParams) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            params.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            params.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    private data class Quad<A, B, C, D>(
        val first: A,
        val second: B,
        val third: C,
        val fourth: D
    )

    private class IslandHostRootContainer(
        context: Context,
        private val onOutsideTouch: () -> Unit
    ) : FrameLayout(context) {
        override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
            if (ev?.action == MotionEvent.ACTION_OUTSIDE) {
                onOutsideTouch()
                return true
            }
            return super.dispatchTouchEvent(ev)
        }
    }
}

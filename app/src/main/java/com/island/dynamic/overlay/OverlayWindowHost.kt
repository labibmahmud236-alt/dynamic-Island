package com.island.dynamic.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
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
import com.island.dynamic.domain.model.CutoutGeometry
import com.island.dynamic.domain.model.DoubleTapAction
import com.island.dynamic.domain.model.HubToolId
import com.island.dynamic.domain.model.IslandPresentationMode
import com.island.dynamic.domain.model.IslandScreenEdge
import com.island.dynamic.domain.model.IslandUiState
import com.island.dynamic.domain.model.LandscapeBehavior
import com.island.dynamic.domain.model.LiveActivityItem
import com.island.dynamic.system.accessibility.IslandAccessibilityService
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
    private var hostContextRef: Context? = null
    private var ownerToken: Any? = null
    private var currentWindowType: Int = -1
    private var crossWindowBlurSupported: Boolean = true

    private var statusBarLifecycle: OverlayLifecycleOwner? = null
    private var islandLifecycle: OverlayLifecycleOwner? = null

    private var statusBarView: ComposeView? = null
    private var dismissScrimView: DismissScrimView? = null
    private var islandRootContainer: IslandHostRootContainer? = null

    private var statusBarParams: WindowManager.LayoutParams? = null
    private var dismissScrimParams: WindowManager.LayoutParams? = null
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
        val existingHealthy = islandRootContainer?.isAttachedToWindow == true &&
            islandRootContainer?.windowToken != null
        if (ownerToken === owner && currentWindowType == windowType && existingHealthy) {
            refreshCutout()
            return
        }

        val a11yLive = IslandAccessibilityService.activeInstance != null
        val serviceEnabled = coordinator.uiState.value.settings.serviceEnabled
        if (!shouldAttachOverlayWindow(serviceEnabled, windowType, a11yLive)) {
            if (isAttached() && currentWindowType != WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY) {
                detachInternal()
            }
            return
        }

        // Accessibility overlay always takes precedence over any other window type
        // (only while the Accessibility overlay view is genuinely attached and healthy!)
        if (currentWindowType == WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY &&
            windowType != WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY &&
            existingHealthy &&
            a11yLive
        ) {
            return
        }

        detachInternal()

        val wm = hostContext.getSystemService(WindowManager::class.java) ?: return
        windowManager = wm
        hostContextRef = hostContext
        ownerToken = owner
        currentWindowType = windowType

        refreshCutout()
        val initialState = coordinator.uiState.value

        if (initialState.settings.statusBarEnabled) {
            mountStatusBarWindow(hostContext, wm, windowType, initialState)
        }
        // Always mount the invisible click-absorbing scrim strictly BELOW islandRootContainer
        // (and ABOVE statusBarView) so toggling expand/collapse never restacks or flickers!
        mountDismissScrimWindow(hostContext, wm, windowType, initialState)
        val islandAdded = mountIslandWindow(hostContext, wm, windowType, initialState)
        if (!islandAdded) {
            detachInternal()
            crashLogger.logInfo("OverlayHost", "Initial addView failed (type=$windowType); scheduling self-heal")
            scope.launch {
                delay(400L)
                ensureHealthy(hostContext)
            }
            return
        }

        stateCollectorJob = scope.launch {
            coordinator.uiState.collectLatest { state ->
                syncWindowLayoutParams(state)
            }
        }

        coordinator.setServiceRunningState(true)
        coordinator.setOverlayAboveStatusBar(
            windowType == WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        )
        crashLogger.logInfo("OverlayHost", "Attached overlay windows (type=$windowType, aboveStatusBar=${windowType == WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY})")
    }

    fun detachIfOwner(owner: Any) {
        if (ownerToken !== owner) return
        detachInternal()
    }

    fun detachIfNotAccessibility() {
        if (IslandAccessibilityService.activeInstance == null ||
            currentWindowType != WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        ) {
            detachInternal()
        }
    }

    fun refreshCutout() {
        coordinator.updateCutoutGeometry(cutoutDetector.detectCurrentGeometry())
    }

    fun isAttached(): Boolean =
        islandRootContainer?.isAttachedToWindow == true && islandRootContainer?.windowToken != null

    /**
     * Self-healing watchdog: mounts or recovers `TYPE_ACCESSIBILITY_OVERLAY` whenever
     * AccessibilityService is live (guaranteeing exact camera-cutout alignment above the status bar).
     * When Accessibility is off or paused (e.g., after an APK update on MIUI/HyperOS), the floating
     * island stays cleanly hidden instead of dropping below the camera cutout.
     */
    fun ensureHealthy(fallbackContext: Context? = null) {
        if (!coordinator.uiState.value.settings.serviceEnabled) {
            if (isAttached()) detachInternal()
            return
        }
        val a11y = IslandAccessibilityService.activeInstance
        if (a11y != null) {
            if (currentWindowType != WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY || !isAttached()) {
                attach(
                    hostContext = a11y,
                    windowType = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    owner = a11y
                )
            }
            return
        }
        // Accessibility is off/paused: keep overlay hidden so it never drops below the camera cutout.
        if (isAttached() || currentWindowType != -1) {
            detachInternal()
        }
    }

    private fun detachInternal() {
        stateCollectorJob?.cancel()
        stateCollectorJob = null
        shrinkDelayJob?.cancel()
        shrinkDelayJob = null

        val wm = windowManager
        statusBarView?.let { v ->
            runCatching { wm?.removeViewImmediate(v) }
        }
        dismissScrimView?.let { v ->
            runCatching { wm?.removeViewImmediate(v) }
        }
        islandRootContainer?.let { v ->
            v.updateBackCallback(false)
            runCatching { wm?.removeViewImmediate(v) }
        }

        statusBarLifecycle?.performDestroy()
        islandLifecycle?.performDestroy()

        statusBarView = null
        dismissScrimView = null
        islandRootContainer = null
        statusBarLifecycle = null
        islandLifecycle = null
        statusBarParams = null
        dismissScrimParams = null
        islandParams = null
        windowManager = null
        hostContextRef = null
        ownerToken = null
        currentWindowType = -1
        lastAppliedSignature = ""
        coordinator.setOverlayAboveStatusBar(false)
    }

    private fun unmountStatusBarWindow() {
        val wm = windowManager
        statusBarView?.let { v ->
            runCatching { wm?.removeViewImmediate(v) }
        }
        statusBarLifecycle?.performDestroy()
        statusBarView = null
        statusBarLifecycle = null
        statusBarParams = null
    }

    /**
     * Ensures strict WindowManager Z-order:
     * `statusBarView` < `dismissScrimView` < `islandRootContainer`
     * whenever the optional custom status bar window is newly mounted on the same window type.
     */
    private fun restackIslandAboveStatusBar() {
        val wm = windowManager ?: return
        val scrim = dismissScrimView
        val scrimP = dismissScrimParams
        val container = islandRootContainer ?: return
        val params = islandParams ?: return
        if (!container.isAttachedToWindow) return
        runCatching {
            if (scrim != null && scrimP != null && scrim.isAttachedToWindow) {
                wm.removeViewImmediate(scrim)
                wm.addView(scrim, scrimP)
            }
            wm.removeViewImmediate(container)
            wm.addView(container, params)
        }.onFailure { err ->
            crashLogger.logError("OverlayHost", "Failed to restack island above overlay layers", err)
            scope.launch { ensureHealthy(hostContextRef) }
        }
    }

    private fun mountDismissScrimWindow(
        hostContext: Context,
        wm: WindowManager,
        windowType: Int,
        initialState: IslandUiState
    ) {
        val active = shouldUseDismissScrim(initialState)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            windowType,
            buildDismissScrimFlags(active),
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
            title = "DynamicIslandDismissScrim"
            applyCutoutMode(this)
        }
        dismissScrimParams = params

        val scrim = DismissScrimView(hostContext) {
            if (SystemClock.elapsedRealtime() - lastExpandedAtMs < 220L) {
                return@DismissScrimView
            }
            val st = coordinator.uiState.value
            if (shouldUseDismissScrim(st)) {
                coordinator.collapseToCompactOrIdle()
            }
        }.apply {
            visibility = if (active) View.VISIBLE else View.GONE
        }
        dismissScrimView = scrim
        runCatching { wm.addView(scrim, params) }
            .onFailure { crashLogger.logError("OverlayHost", "Failed to add dismiss scrim window", it) }
    }

    private fun buildDismissScrimFlags(active: Boolean): Int {
        var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        if (!active) {
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }
        return flags
    }

    private fun syncDismissScrim(wm: WindowManager, state: IslandUiState) {
        val scrim = dismissScrimView ?: return
        val scrimP = dismissScrimParams ?: return
        if (!scrim.isAttachedToWindow) return

        val active = shouldUseDismissScrim(state)
        val targetFlags = buildDismissScrimFlags(active)
        val targetVis = if (active) View.VISIBLE else View.GONE
        if (scrimP.flags != targetFlags) {
            scrimP.flags = targetFlags
            runCatching { wm.updateViewLayout(scrim, scrimP) }
        }
        if (scrim.visibility != targetVis) {
            scrim.visibility = targetVis
        }
        if (!active) {
            scrim.resetTouchState()
        }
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
            title = "DynamicIslandStatusBar"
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
                val splitExtraDp = if (shouldShowSecondaryBubble(state)) boxH.value + 10f else 0f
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
    ): Boolean {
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
            coordinator = coordinator,
            callbacks = callbacks,
            onBackPressed = {
                val st = coordinator.uiState.value
                if (shouldInterceptBackForOverlay(st)) {
                    coordinator.collapseToCompactOrIdle()
                }
            },
            onOutsideTouch = {
                // Fallback for pinned/non-scrim expanded windows (never triggers while dismissScrimView is active)
                if (SystemClock.elapsedRealtime() - lastExpandedAtMs < 400L) {
                    return@IslandHostRootContainer
                }
                val st = coordinator.uiState.value
                if (shouldUseDismissScrim(st)) {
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

        val initialBlur = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) params.blurBehindRadius else 0
        lastAppliedSignature = "${params.width}_${params.height}_${params.x}_${params.y}_${params.flags}_${params.gravity}_$initialBlur"
        islandRootContainer = container
        val added = runCatching {
            wm.addView(container, params)
            true
        }.getOrElse { err ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                (params.flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND) != 0
            ) {
                crossWindowBlurSupported = false
                params.flags = params.flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND.inv()
                params.blurBehindRadius = 0
                runCatching {
                    wm.addView(container, params)
                    true
                }.getOrElse { retryErr ->
                    crashLogger.logError("OverlayHost", "Failed to add island window", retryErr)
                    false
                }
            } else {
                crashLogger.logError("OverlayHost", "Failed to add island window", err)
                false
            }
        }
        return added
    }

    private fun syncWindowLayoutParams(state: IslandUiState) {
        val wm = windowManager ?: return
        val container = islandRootContainer ?: return
        val curParams = islandParams ?: return

        val hideInLandscape = state.statusBar.isLandscape &&
            state.settings.landscapeBehavior == LandscapeBehavior.HIDE
        val hideInFullscreen = shouldHideInFullscreen(state)

        val shouldShow = state.settings.serviceEnabled &&
            !hideInLandscape &&
            !hideInFullscreen &&
            (state.statusBar.isScreenOn || state.settings.showOnAlwaysOnDisplay) &&
            (!state.statusBar.isDeviceLocked || state.settings.showOnLockScreen || state.settings.showOnAlwaysOnDisplay)

        container.visibility = if (shouldShow) View.VISIBLE else View.GONE
        syncDismissScrim(wm, state)
        container.updateBackCallback(shouldShow && shouldInterceptBackForOverlay(state))

        // Only keep the optional Custom Status Bar window mounted when enabled, and guarantee
        // islandRootContainer is strictly stacked ABOVE it whenever it gets mounted.
        if (!state.settings.statusBarEnabled) {
            if (statusBarView != null) {
                unmountStatusBarWindow()
            }
        } else {
            val hostCtx = hostContextRef
            if (statusBarView == null && hostCtx != null && currentWindowType > 0) {
                mountStatusBarWindow(hostCtx, wm, currentWindowType, state)
                restackIslandAboveStatusBar()
            }
            val activeSbView = statusBarView
            val activeSbParams = statusBarParams
            if (activeSbView != null && activeSbParams != null && activeSbView.isAttachedToWindow) {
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
                if (activeSbView.visibility != targetVis) {
                    activeSbView.visibility = targetVis
                }
                val newBarH = state.cutout.statusBarHeightPx.coerceAtLeast((28f * state.cutout.density).toInt())
                if (activeSbParams.height != newBarH) {
                    activeSbParams.height = newBarH
                    runCatching { wm.updateViewLayout(activeSbView, activeSbParams) }
                }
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
        if (isShrinking) {
            // Keep the overlay window full-sized during the smooth spring collapse back to the
            // camera cutout (even when focus/blur flags toggle) so the closing morph is never clipped.
            // DismissScrimView is already deactivated immediately above so taps reach apps underneath.
            shrinkDelayJob = scope.launch {
                delay(240L)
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
        runCatching { wm.updateViewLayout(container, curParams) }
            .onSuccess {
                lastAppliedSignature = sig
            }
            .onFailure { err ->
                // Some OEM ROMs (MIUI/HyperOS) reject FLAG_BLUR_BEHIND on overlay windows during updateViewLayout;
                // strip FLAG_BLUR_BEHIND and retry immediately so the Expanded Hub ALWAYS resizes and opens!
                val hadBlurFlag = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    (curParams.flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND) != 0
                if (hadBlurFlag) {
                    crossWindowBlurSupported = false
                    curParams.flags = curParams.flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND.inv()
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        curParams.blurBehindRadius = 0
                    }
                    runCatching { wm.updateViewLayout(container, curParams) }
                        .onSuccess {
                            lastAppliedSignature = "${curParams.width}_${curParams.height}_${curParams.x}_${curParams.y}_${curParams.flags}_${curParams.gravity}_0"
                            return
                        }
                }
                crashLogger.logInfo("OverlayHost", "updateViewLayout failed (${err.message}); scheduling self-heal")
                lastAppliedSignature = ""
                scope.launch { ensureHealthy() }
            }
    }

    private fun buildIslandLayoutParams(
        windowType: Int,
        state: IslandUiState
    ): WindowManager.LayoutParams {
        val density = state.cutout.density.coerceAtLeast(1f)
        val (boxW, boxH, _) = computeTargetIslandBoxSize(state, isPreviewMode = false)

        val splitExtraDp = if (shouldShowSecondaryBubble(state)) {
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
        val isA11yOverlay = windowType == WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        // Anchor TOP-edge expanded cards/banners to the SAME topY as the collapsed pill so the
        // Dynamic Island's upper edge stays glued to the camera cutout while blossoming downward
        // (zero vertical jump on expand/collapse!).
        val anchorHpx = if (edge == IslandScreenEdge.TOP && isExpanded) {
            val anchorHdp = if (state.settings.matchCutoutSizeInIdle &&
                state.cutout.hasCutout && state.cutout.heightPx > 0f
            ) {
                (state.cutout.heightPx / density).coerceIn(24f, 52f)
            } else {
                state.settings.idleHeightDp
            }
            (anchorHdp * density).toInt()
        } else {
            contentHpx
        }
        val topY = computeOverlayTopY(
            cutout = state.cutout,
            edge = edge,
            isAccessibilityOverlay = isA11yOverlay,
            contentHpx = anchorHpx,
            padPx = padPx,
            topMarginDp = state.settings.topMarginDp,
            offsetYDp = state.settings.offsetYDp
        )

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
            val minTouchBottomPx = if (edge == IslandScreenEdge.TOP && isA11yOverlay) {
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

        // Keep Song & Gojol Finder non-focusable unless the user explicitly taps a text field,
        // so opening Song Finder over Facebook Reels / TikTok / YouTube never steals window focus
        // and never auto-pauses the playing video!
        val keepNonFocusableForSongFinder = state.presentationMode == IslandPresentationMode.EXPANDED_HUB &&
            state.activeHubTool == HubToolId.SONG_FINDER &&
            !state.hubKeyboardRequested
        val needsKeyboard = state.replyInputTargetKey != null ||
            (state.presentationMode == IslandPresentationMode.EXPANDED_HUB && !keepNonFocusableForSongFinder)
        val interceptBack = shouldInterceptBackForOverlay(state)
        val useDismissScrim = shouldUseDismissScrim(state)
        val needsFocus = needsKeyboard || interceptBack

        var flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN

        if (!isExpanded) {
            flags = flags or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        }
        if (state.isKeepAwakeActive) {
            flags = flags or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        }
        if (!needsFocus) {
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        }
        if (isExpanded && !useDismissScrim) {
            flags = flags or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
        }
        if (state.settings.showOnLockScreen) {
            @Suppress("DEPRECATION")
            flags = flags or WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
        }

        val systemBlurEnabled = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { windowManager?.isCrossWindowBlurEnabled == true }.getOrDefault(false)
        } else false
        val useRealGlassBlur = state.presentationMode == IslandPresentationMode.EXPANDED_HUB &&
            state.settings.hubColorPreset.isGlassTheme &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            crossWindowBlurSupported &&
            systemBlurEnabled
        if (useRealGlassBlur) {
            flags = flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
        }

        val horizontalSlack = (winW - contentWpx).coerceAtLeast(0)
        val useCenterHorizontalGravity = edge == IslandScreenEdge.TOP || edge == IslandScreenEdge.BOTTOM
        val resolvedGravity = if (useCenterHorizontalGravity) {
            (if (edge == IslandScreenEdge.BOTTOM) Gravity.BOTTOM else Gravity.TOP) or Gravity.CENTER_HORIZONTAL
        } else {
            Gravity.TOP or Gravity.START
        }
        val resolvedX = if (useCenterHorizontalGravity) {
            computeCenteredHorizontalOffsetPx(
                cutout = state.cutout,
                contentWidthPx = contentWpx,
                winWidthPx = winW,
                offsetXDp = state.settings.offsetXDp,
                edgePaddingDp = 12f
            )
        } else {
            (leftX - horizontalSlack / 2).coerceIn(0, (screenW - winW).coerceAtLeast(0))
        }
        val resolvedY = if (edge == IslandScreenEdge.BOTTOM) {
            (14f * density).toInt()
        } else {
            topY
        }
        return WindowManager.LayoutParams(
            winW,
            winH,
            windowType,
            flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = resolvedGravity
            x = resolvedX
            y = resolvedY
            title = "DynamicIslandOverlay"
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
            // Explicitly opt out of system status/navigation bar inset fitting on Android 11–15 so
            // TYPE_ACCESSIBILITY_OVERLAY floats seamlessly ABOVE the status bar without OS clipping.
            params.fitInsetsTypes = 0
            params.isFitInsetsIgnoringVisibility = true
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

    /**
     * Full-screen invisible touch-absorbing backdrop window stacked strictly BELOW the expanded
     * Dynamic Island. Consumes the entire `DOWN -> MOVE -> UP` sequence on outside taps so tapping
     * empty space closes ONLY the Dynamic Island and NEVER clicks apps/icons underneath.
     */
    private class DismissScrimView(
        context: Context,
        private val onDismissTap: () -> Unit
    ) : View(context) {
        private var pendingDismiss = false

        init {
            // Near-invisible 1/255 alpha prevents OEM WindowManager hit-test skipping while looking transparent.
            setBackgroundColor(0x01000000)
            isClickable = true
            isFocusable = false
            isFocusableInTouchMode = false
        }

        fun resetTouchState() {
            pendingDismiss = false
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent?): Boolean {
            if (event == null) return false
            return when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    pendingDismiss = true
                    true
                }
                MotionEvent.ACTION_MOVE -> true
                MotionEvent.ACTION_UP -> {
                    if (pendingDismiss) {
                        pendingDismiss = false
                        onDismissTap()
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    pendingDismiss = false
                    true
                }
                else -> true
            }
        }
    }

    /**
     * Native WindowManager root view with direct hardware MotionEvent gesture recognition for
     * collapsed island states (`IDLE` and `COMPACT_ACTIVITY`), plus Back-key / Predictive-Back
     * interception when expanded so pressing Back closes ONLY the Dynamic Island without navigating
     * back in the underlying app.
     */
    private class IslandHostRootContainer(
        context: Context,
        private val coordinator: IslandStateCoordinator,
        private val callbacks: IslandCallbacks,
        private val onBackPressed: () -> Unit,
        private val onOutsideTouch: () -> Unit
    ) : FrameLayout(context) {

        private val mainHandler = Handler(Looper.getMainLooper())
        private val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
        private val tapSlopPx = 26f * density
        private val swipeDownPx = 32f * density
        private val swipeHorizPx = 34f * density
        private val longPressTimeoutMs = 450L
        private val doubleTapWindowMs = 175L

        private var downX = 0f
        private var downY = 0f
        private var maxDist = 0f
        private var trackingDown = false
        private var longPressFired = false
        private var pendingSingleTap: Runnable? = null

        private var backCallbackRegistered = false
        private var backCallback: OnBackInvokedCallback? = null

        init {
            isFocusable = true
            isFocusableInTouchMode = true
        }

        fun updateBackCallback(shouldIntercept: Boolean) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
            val dispatcher = findOnBackInvokedDispatcher() ?: return
            if (shouldIntercept && !backCallbackRegistered) {
                val cb = backCallback ?: OnBackInvokedCallback {
                    onBackPressed()
                }.also { backCallback = it }
                runCatching {
                    dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_OVERLAY, cb)
                    backCallbackRegistered = true
                }
            } else if (!shouldIntercept && backCallbackRegistered) {
                val cb = backCallback
                if (cb != null) {
                    runCatching { dispatcher.unregisterOnBackInvokedCallback(cb) }
                }
                backCallbackRegistered = false
            }
        }

        override fun onDetachedFromWindow() {
            updateBackCallback(false)
            super.onDetachedFromWindow()
        }

        override fun dispatchKeyEvent(event: KeyEvent?): Boolean {
            if (event != null && event.keyCode == KeyEvent.KEYCODE_BACK) {
                val st = coordinator.uiState.value
                if (shouldInterceptBackForOverlay(st)) {
                    if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) {
                        onBackPressed()
                    }
                    return true
                }
            }
            return super.dispatchKeyEvent(event)
        }

        private val longPressRunnable = Runnable {
            if (!trackingDown || longPressFired || maxDist > tapSlopPx) return@Runnable
            val st = coordinator.uiState.value
            val mode = st.presentationMode
            if (mode == IslandPresentationMode.IDLE || mode == IslandPresentationMode.COMPACT_ACTIVITY) {
                longPressFired = true
                pendingSingleTap?.let { mainHandler.removeCallbacks(it) }
                pendingSingleTap = null
                triggerHaptic(context, st.settings, heavy = true)
                callbacks.onLongPress()
            }
        }

        override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
            if (ev == null) return false
            if (ev.action == MotionEvent.ACTION_OUTSIDE) {
                onOutsideTouch()
                return true
            }

            val st = coordinator.uiState.value
            val mode = st.presentationMode
            val isCollapsed = mode == IslandPresentationMode.IDLE ||
                mode == IslandPresentationMode.COMPACT_ACTIVITY

            if (!isCollapsed) {
                cancelTracking()
                return super.dispatchTouchEvent(ev)
            }

            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    mainHandler.removeCallbacks(longPressRunnable)
                    downX = ev.x
                    downY = ev.y
                    maxDist = 0f
                    trackingDown = true
                    longPressFired = false
                    mainHandler.postDelayed(longPressRunnable, longPressTimeoutMs)
                    return true
                }

                MotionEvent.ACTION_MOVE -> {
                    if (!trackingDown) return true
                    val d = kotlin.math.hypot((ev.x - downX).toDouble(), (ev.y - downY).toDouble()).toFloat()
                    if (d > maxDist) maxDist = d
                    if (maxDist > tapSlopPx) {
                        mainHandler.removeCallbacks(longPressRunnable)
                    }
                    return true
                }

                MotionEvent.ACTION_UP -> {
                    mainHandler.removeCallbacks(longPressRunnable)
                    if (!trackingDown) return true
                    trackingDown = false
                    if (longPressFired) {
                        longPressFired = false
                        return true
                    }

                    val dx = ev.x - downX
                    val dy = ev.y - downY
                    val absDx = kotlin.math.abs(dx)
                    val absDy = kotlin.math.abs(dy)
                    val settings = st.settings

                    when {
                        dy > swipeDownPx && dy > absDx * 1.12f -> {
                            pendingSingleTap?.let { mainHandler.removeCallbacks(it) }
                            pendingSingleTap = null
                            triggerHaptic(context, settings)
                            callbacks.onSwipeDown()
                        }
                        absDx > swipeHorizPx && absDx > absDy * 1.12f -> {
                            pendingSingleTap?.let { mainHandler.removeCallbacks(it) }
                            pendingSingleTap = null
                            triggerHaptic(context, settings)
                            callbacks.onSwipeHorizontal(dx > 0f)
                        }
                        else -> {
                            // If a secondary live-activity bubble is displayed on the right edge, tapping it cycles activities
                            if (shouldShowSecondaryBubble(st) &&
                                width > 0 &&
                                ev.x >= width - (44f * density)
                            ) {
                                pendingSingleTap?.let { mainHandler.removeCallbacks(it) }
                                pendingSingleTap = null
                                triggerHaptic(context, settings)
                                callbacks.onSwipeHorizontal(true)
                                return true
                            }

                            val existingTap = pendingSingleTap
                            if (existingTap != null) {
                                mainHandler.removeCallbacks(existingTap)
                                pendingSingleTap = null
                                triggerHaptic(context, settings)
                                callbacks.onDoubleTap()
                            } else if (settings.doubleTapAction == DoubleTapAction.NONE) {
                                triggerHaptic(context, settings)
                                callbacks.onTap()
                            } else {
                                val tapTask = Runnable {
                                    pendingSingleTap = null
                                    triggerHaptic(context, coordinator.uiState.value.settings)
                                    callbacks.onTap()
                                }
                                pendingSingleTap = tapTask
                                mainHandler.postDelayed(tapTask, doubleTapWindowMs)
                            }
                        }
                    }
                    return true
                }

                MotionEvent.ACTION_CANCEL -> {
                    mainHandler.removeCallbacks(longPressRunnable)
                    trackingDown = false
                    longPressFired = false
                    return true
                }
            }
            return true
        }

        private fun cancelTracking() {
            mainHandler.removeCallbacks(longPressRunnable)
            pendingSingleTap?.let { mainHandler.removeCallbacks(it) }
            pendingSingleTap = null
            trackingDown = false
            longPressFired = false
        }
    }
}

/**
 * Pure vertical positioning helper for the Dynamic Island overlay window.
 *
 * - In [isAccessibilityOverlay] mode (`TYPE_ACCESSIBILITY_OVERLAY`, WindowManager layer 31 >
 *   `TYPE_STATUS_BAR` layer 15), the island sits directly over the top camera cutout ABOVE the
 *   phone's status bar and receives all touches first.
 * - In fallback `TYPE_APPLICATION_OVERLAY` mode (layer 12 < `TYPE_STATUS_BAR` layer 15), Android
 *   draws the system status bar on top of `0..statusBarHeightPx` and intercepts all touches there.
 *   To prevent the Dynamic Island from ever being trapped underneath the Wi-Fi/clock/battery bar,
 *   TOP-edge fallback windows automatically shift cleanly below `statusBarHeightPx + 3dp` until
 *   Accessibility Service connects and upgrades to `TYPE_ACCESSIBILITY_OVERLAY`.
 */
internal fun computeCenteredHorizontalOffsetPx(
    cutout: CutoutGeometry,
    contentWidthPx: Int,
    winWidthPx: Int,
    offsetXDp: Float,
    edgePaddingDp: Float = 12f
): Int {
    val screenW = cutout.screenWidthPx.coerceAtLeast(winWidthPx)
    val clampedContentLeft = CutoutDetector.computeClampedLeftX(
        cutout = cutout,
        islandWidthPx = contentWidthPx.toFloat(),
        offsetXDp = offsetXDp,
        edgePaddingDp = edgePaddingDp
    )
    val contentCenterX = clampedContentLeft + contentWidthPx / 2f
    val maxOffset = ((screenW - winWidthPx) / 2).coerceAtLeast(0)
    return (contentCenterX - screenW / 2f).toInt().coerceIn(-maxOffset, maxOffset)
}

internal fun computeOverlayTopY(
    cutout: CutoutGeometry,
    edge: IslandScreenEdge,
    isAccessibilityOverlay: Boolean,
    contentHpx: Int,
    padPx: Int,
    topMarginDp: Float,
    offsetYDp: Float
): Int {
    val density = cutout.density.coerceAtLeast(1f)
    val screenH = cutout.screenHeightPx.coerceAtLeast(contentHpx + padPx)
    val baseTopY = when (edge) {
        IslandScreenEdge.BOTTOM -> (screenH - (contentHpx + padPx) - (14f * density).toInt()).coerceAtLeast(0)
        IslandScreenEdge.LEFT, IslandScreenEdge.RIGHT -> ((screenH - (contentHpx + padPx)) / 2).coerceAtLeast(0)
        IslandScreenEdge.TOP -> CutoutDetector.computeTopY(
            cutout = cutout,
            islandHeightPx = contentHpx.toFloat(),
            topMarginDp = topMarginDp,
            offsetYDp = offsetYDp
        ).coerceAtLeast(0)
    }
    if (edge == IslandScreenEdge.TOP && !isAccessibilityOverlay && cutout.statusBarHeightPx > 0) {
        val clearBelowStatusBar = cutout.statusBarHeightPx + (3f * density).toInt()
        val maxY = (screenH - contentHpx - (8f * density).toInt()).coerceAtLeast(0)
        return maxOf(baseTopY, clearBelowStatusBar).coerceAtMost(maxY)
    }
    return baseTopY
}

/**
 * Policy gate determining whether the floating Dynamic Island overlay should mount.
 *
 * The floating pill only mounts on `TYPE_ACCESSIBILITY_OVERLAY` when AccessibilityService is live,
 * so it NEVER drops below the camera cutout on fresh installs or after an APK update pauses
 * Accessibility on Android/MIUI/HyperOS.
 */
internal fun shouldAttachOverlayWindow(
    serviceEnabled: Boolean,
    windowType: Int,
    accessibilityActive: Boolean
): Boolean = serviceEnabled &&
    accessibilityActive &&
    windowType == WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY

/**
 * Hides idle pills, non-call compact pills, and non-call notification banners during fullscreen
 * video/game apps so movies and landscape videos are never obstructed. Incoming calls and
 * user-expanded panels remain visible.
 */
internal fun shouldHideInFullscreen(state: IslandUiState): Boolean {
    if (!state.settings.autoHideFullscreen || !state.statusBar.isFullscreenApp) return false
    return when (state.presentationMode) {
        IslandPresentationMode.IDLE -> true
        IslandPresentationMode.COMPACT_ACTIVITY ->
            state.primaryActivity !is LiveActivityItem.CallActivity
        IslandPresentationMode.BANNER ->
            state.primaryActivity !is LiveActivityItem.CallActivity
        else -> false
    }
}

/**
 * True when the expanded Dynamic Island should mount a full-screen invisible click-absorbing scrim
 * underneath it so outside taps close ONLY the island and never leak through to apps underneath.
 * Pinned Tool-Hub windows remain non-blocking so users can interact with background apps alongside them.
 */
internal fun shouldUseDismissScrim(state: IslandUiState): Boolean {
    if (!state.settings.serviceEnabled) return false
    return when (state.presentationMode) {
        IslandPresentationMode.EXPANDED_ACTIVITY,
        IslandPresentationMode.EXPANDED_QUICK_CONTROLS,
        IslandPresentationMode.NOTIFICATION_CENTER -> true
        IslandPresentationMode.EXPANDED_HUB -> !state.isHubPinned
        else -> false
    }
}

/**
 * True when the overlay window should take focus and intercept hardware Back / Android 13–15
 * predictive Back gestures so pressing Back closes ONLY the Dynamic Island without navigating back
 * in the underlying app. Song Finder (without active keyboard) stays non-focusable so Reels/TikTok/YouTube
 * audio does not auto-pause during recognition.
 */
internal fun shouldInterceptBackForOverlay(state: IslandUiState): Boolean {
    if (!state.settings.serviceEnabled) return false
    val isSongFinderNoKeyboard = state.presentationMode == IslandPresentationMode.EXPANDED_HUB &&
        state.activeHubTool == HubToolId.SONG_FINDER &&
        !state.hubKeyboardRequested
    return when (state.presentationMode) {
        IslandPresentationMode.EXPANDED_ACTIVITY,
        IslandPresentationMode.EXPANDED_QUICK_CONTROLS,
        IslandPresentationMode.NOTIFICATION_CENTER -> true
        IslandPresentationMode.EXPANDED_HUB -> !state.isHubPinned && !isSongFinderNoKeyboard
        else -> false
    }
}

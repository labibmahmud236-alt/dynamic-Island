package com.island.dynamic.system.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.view.Display
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import androidx.annotation.RequiresApi
import androidx.core.graphics.ColorUtils
import com.island.dynamic.core.logging.CrashLogger
import com.island.dynamic.data.repository.IslandStateCoordinator
import com.island.dynamic.data.repository.SystemBridgeHolder
import com.island.dynamic.domain.model.IslandPresentationMode
import com.island.dynamic.domain.model.StatusBarBgMode
import com.island.dynamic.overlay.OverlayWindowHost
import com.island.dynamic.system.cutout.CutoutDetector
import com.island.dynamic.system.service.IslandForegroundService
import com.island.dynamic.system.statusbar.StatusBarColorResolver
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Provides:
 * 1. TYPE_ACCESSIBILITY_OVERLAY window hosting (covers the top status bar & camera cutout cleanly,
 *    including lock screens on most OEMs where TYPE_APPLICATION_OVERLAY cannot cover status bars).
 * 2. Screenshot-free fullscreen app & landscape-IME detection via AccessibilityWindowInfo bounds.
 * 3. Double-tap Lock Screen global action (API 28+).
 */
@AndroidEntryPoint
class IslandAccessibilityService : AccessibilityService() {

    @Inject lateinit var overlayWindowHost: OverlayWindowHost
    @Inject lateinit var coordinator: IslandStateCoordinator
    @Inject lateinit var bridgeHolder: SystemBridgeHolder
    @Inject lateinit var cutoutDetector: CutoutDetector
    @Inject lateinit var colorResolver: StatusBarColorResolver
    @Inject lateinit var captureManager: com.island.dynamic.tools.capture.CaptureAndRecorderManager
    @Inject lateinit var crashLogger: CrashLogger

    private val rectBuffer = Rect()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var colorLookupJob: Job? = null
    private var pixelSampleJob: Job? = null
    private var statusWatchJob: Job? = null
    private var serviceEnableWatchJob: Job? = null
    private var lastHealthCheckMs: Long = 0L

    private var cachedScreenW: Int = 1080
    private var cachedScreenH: Int = 2400
    private var cachedStatusBarH: Int = 84
    private var lastWindowsEvalMs: Long = 0L
    private var lastScreenSampleMs: Long = 0L
    private var lastForegroundPkg: String? = null
    private var lastNightMask: Int = -1

    override fun onServiceConnected() {
        super.onServiceConnected()
        activeInstance = this
        refreshCachedGeometry()
        coordinator.setAccessibilityActive(true)
        bridgeHolder.lockScreenHandler = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
            } else {
                false
            }
        }
        captureManager.pendingAccessibilityScreenshotTrigger = { onSaved ->
            takeFullScreenshotToFile(onSaved)
        }
        bridgeHolder.pickPixelColorHandler = { onPicked ->
            pickScreenCenterColorHex(onPicked)
        }

        if (coordinator.uiState.value.settings.serviceEnabled) {
            overlayWindowHost.attach(
                hostContext = this,
                windowType = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                owner = this
            )
            IslandForegroundService.start(this)
            // Post-connect verification guarantees MIUI/HyperOS WindowManager stays on TYPE_ACCESSIBILITY_OVERLAY
            mainScope.launch {
                delay(450L)
                if (activeInstance === this@IslandAccessibilityService) {
                    overlayWindowHost.ensureHealthy(this@IslandAccessibilityService)
                }
            }
        }
        serviceEnableWatchJob?.cancel()
        serviceEnableWatchJob = mainScope.launch {
            coordinator.uiState
                .map { it.settings.serviceEnabled }
                .distinctUntilChanged()
                .collectLatest { enabled ->
                    if (enabled) {
                        overlayWindowHost.attach(
                            hostContext = this@IslandAccessibilityService,
                            windowType = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                            owner = this@IslandAccessibilityService
                        )
                    } else {
                        overlayWindowHost.detachIfOwner(this@IslandAccessibilityService)
                    }
                }
        }
        statusWatchJob?.cancel()
        statusWatchJob = serviceScope.launch {
            coordinator.uiState
                .map {
                    Triple(
                        it.statusBar.isScreenOn && !it.statusBar.isDeviceLocked,
                        it.settings.statusBarBgMode,
                        it.settings.advancedIconBlacklistEnabled
                    )
                }
                .distinctUntilChanged()
                .collectLatest { (unlockedScreenOn, bgMode, blacklist) ->
                    if (unlockedScreenOn && bgMode == StatusBarBgMode.AUTO && !blacklist) {
                        scheduleTopBarPixelSample(forceDelayMs = 220L)
                    }
                }
        }
        evaluateWindowStates()
        scheduleTopBarPixelSample(forceDelayMs = 260L)
        crashLogger.logInfo("A11yService", "AccessibilityService connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val eventPkg = event.packageName?.toString()
        val now = SystemClock.elapsedRealtime()
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                lastWindowsEvalMs = now
                if (now - lastHealthCheckMs >= 3500L) {
                    lastHealthCheckMs = now
                    overlayWindowHost.ensureHealthy(this)
                }
                evaluateWindowStates(eventPkg)
                scheduleTopBarPixelSample(forceDelayMs = 200L)
            }
            AccessibilityEvent.TYPE_WINDOWS_CHANGED -> {
                // Cooldown prevents 60fps window-change Binder IPC churn during scrolling/animations
                if (now - lastWindowsEvalMs >= 260L) {
                    lastWindowsEvalMs = now
                    evaluateWindowStates(eventPkg)
                }
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        refreshCachedGeometry()
        overlayWindowHost.refreshCutout()
        val isLandscape = newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE
        coordinator.updateStatusBarState { it.copy(isLandscape = isLandscape) }
        lastForegroundPkg = null // force status bar color re-resolve on day/night config change
        evaluateWindowStates()
    }

    private fun refreshCachedGeometry() {
        val g = cutoutDetector.detectCurrentGeometry()
        cachedScreenW = g.screenWidthPx
        cachedScreenH = g.screenHeightPx
        cachedStatusBarH = g.statusBarHeightPx
    }

    override fun onInterrupt() {
        // Required override; no action needed.
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        teardown()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        teardown()
        mainScope.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun teardown() {
        if (activeInstance === this) {
            activeInstance = null
        }
        colorLookupJob?.cancel()
        pixelSampleJob?.cancel()
        statusWatchJob?.cancel()
        serviceEnableWatchJob?.cancel()
        coordinator.setAccessibilityActive(false)
        bridgeHolder.lockScreenHandler = null
        bridgeHolder.pickPixelColorHandler = null
        captureManager.pendingAccessibilityScreenshotTrigger = null
        overlayWindowHost.detachIfOwner(this)
        // Re-attach fallback TYPE_APPLICATION_OVERLAY if foreground service is still enabled
        if (coordinator.uiState.value.settings.serviceEnabled) {
            IslandForegroundService.start(this)
        }
    }

    private fun evaluateWindowStates(foregroundPkg: String? = null) {
        val currentWindows = runCatching { windows }.getOrNull().orEmpty()
        val screenW = cachedScreenW
        val screenH = cachedScreenH
        val statusBarH = cachedStatusBarH
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

        var imeVisible = false
        var fullscreenDetected = false
        var topAppPackage = foregroundPkg
        var hasTopSystemStatusWindow = false

        for (win in currentWindows) {
            val wType = win.type
            if (wType == AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
                imeVisible = true
            } else if (wType == AccessibilityWindowInfo.TYPE_SYSTEM) {
                win.getBoundsInScreen(rectBuffer)
                if (rectBuffer.top <= 4 && rectBuffer.height() in 20..(statusBarH * 2)) {
                    hasTopSystemStatusWindow = true
                }
            }
        }

        for (win in currentWindows) {
            if (win.type == AccessibilityWindowInfo.TYPE_APPLICATION) {
                if (topAppPackage.isNullOrBlank()) {
                    topAppPackage = runCatching {
                        val root = win.root
                        val pkg = root?.packageName?.toString()
                        @Suppress("DEPRECATION")
                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) root?.recycle()
                        pkg
                    }.getOrNull()
                }
                win.getBoundsInScreen(rectBuffer)
                if (isFullscreenAppBounds(
                        top = rectBuffer.top,
                        width = rectBuffer.width(),
                        height = rectBuffer.height(),
                        screenW = screenW,
                        screenH = screenH,
                        statusBarH = statusBarH,
                        isLandscape = isLandscape,
                        hasTopSystemStatusWindow = hasTopSystemStatusWindow
                    )
                ) {
                    fullscreenDetected = true
                }
            }
        }

        val pkgLower = topAppPackage.orEmpty().lowercase()
        val isHomeOrOwnApp = pkgLower == packageName.lowercase() ||
            pkgLower.contains("launcher") ||
            pkgLower.contains("miui.home") ||
            pkgLower.contains("trebuchet") ||
            pkgLower.contains("quickstep") ||
            pkgLower.contains("lawnchair")
        if (isHomeOrOwnApp) {
            fullscreenDetected = false
        } else if (pkgLower.contains("camera") && isLandscape) {
            fullscreenDetected = true
        }

        coordinator.updateStatusBarState {
            if (it.isFullscreenApp == fullscreenDetected &&
                it.isLandscape == isLandscape &&
                it.isKeyboardOpen == imeVisible
            ) {
                it
            } else {
                it.copy(
                    isFullscreenApp = fullscreenDetected,
                    isLandscape = isLandscape,
                    isKeyboardOpen = imeVisible
                )
            }
        }

        val effectivePkg = topAppPackage?.takeIf {
            it != "com.android.systemui" && !it.contains("inputmethod") && !it.contains("keyboard")
        }
        val nightMask = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        if (effectivePkg != lastForegroundPkg || nightMask != lastNightMask) {
            lastForegroundPkg = effectivePkg
            lastNightMask = nightMask
            colorLookupJob?.cancel()
            colorLookupJob = serviceScope.launch {
                val appearance = colorResolver.resolveForPackage(effectivePkg)
                coordinator.updateStatusBarState {
                    if (it.autoDarkBackground == appearance.isDarkBackground &&
                        it.matchedBgColorArgb == appearance.bgColorArgb
                    ) {
                        it
                    } else {
                        it.copy(
                            autoDarkBackground = appearance.isDarkBackground,
                            matchedBgColorArgb = appearance.bgColorArgb
                        )
                    }
                }
                scheduleTopBarPixelSample(forceDelayMs = 180L)
            }
        }
    }

    private fun scheduleTopBarPixelSample(forceDelayMs: Long = 180L) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val uiState = coordinator.uiState.value
        val settings = uiState.settings
        if (!settings.serviceEnabled ||
            !settings.statusBarEnabled ||
            settings.statusBarBgMode != StatusBarBgMode.AUTO ||
            settings.advancedIconBlacklistEnabled ||
            !uiState.statusBar.isScreenOn ||
            uiState.statusBar.isDeviceLocked ||
            uiState.statusBar.isFullscreenApp
        ) {
            return
        }
        val mode = uiState.presentationMode
        if (mode != IslandPresentationMode.IDLE && mode != IslandPresentationMode.COMPACT_ACTIVITY) {
            return
        }
        pixelSampleJob?.cancel()
        pixelSampleJob = serviceScope.launch {
            val elapsed = SystemClock.elapsedRealtime() - lastScreenSampleMs
            val waitMs = maxOf(forceDelayMs, (1250L - elapsed).coerceAtLeast(0L))
            delay(waitMs)
            captureAndApplyTopBarColor()
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun captureAndApplyTopBarColor() {
        val uiState = coordinator.uiState.value
        if (!uiState.settings.serviceEnabled ||
            uiState.settings.statusBarBgMode != StatusBarBgMode.AUTO ||
            uiState.settings.advancedIconBlacklistEnabled ||
            !uiState.statusBar.isScreenOn ||
            uiState.statusBar.isDeviceLocked ||
            (uiState.presentationMode != IslandPresentationMode.IDLE &&
                uiState.presentationMode != IslandPresentationMode.COMPACT_ACTIVITY)
        ) {
            return
        }
        lastScreenSampleMs = SystemClock.elapsedRealtime()
        runCatching {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                mainExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        val hb = screenshot.hardwareBuffer
                        serviceScope.launch {
                            var hwBmp: Bitmap? = null
                            var swBmp: Bitmap? = null
                            try {
                                hwBmp = Bitmap.wrapHardwareBuffer(hb, screenshot.colorSpace)
                                swBmp = hwBmp?.copy(Bitmap.Config.ARGB_8888, false)
                                if (swBmp != null && swBmp.width >= 32 && swBmp.height > cachedStatusBarH + 20) {
                                    val sampled = extractTopEdgeColor(swBmp, cachedStatusBarH)
                                    val opaqueArgb = 0xFF000000L or (sampled.toLong() and 0x00FFFFFFL)
                                    val darkBg = ColorUtils.calculateLuminance(sampled) < 0.48
                                    coordinator.updateStatusBarState {
                                        if (it.matchedBgColorArgb == opaqueArgb && it.autoDarkBackground == darkBg) {
                                            it
                                        } else {
                                            it.copy(
                                                matchedBgColorArgb = opaqueArgb,
                                                autoDarkBackground = darkBg
                                            )
                                        }
                                    }
                                }
                            } catch (t: Throwable) {
                                crashLogger.logError("A11yColor", "Screenshot pixel extract failed", t)
                            } finally {
                                runCatching { swBmp?.recycle() }
                                runCatching { hwBmp?.recycle() }
                                runCatching { hb.close() }
                            }
                        }
                    }

                    override fun onFailure(errorCode: Int) {
                        // Secure windows / rate limit fallback keeps theme-resolved color
                    }
                }
            )
        }.onFailure {
            crashLogger.logError("A11yColor", "takeScreenshot invocation failed", it)
        }
    }

    private fun extractTopEdgeColor(bmp: Bitmap, statusBarH: Int): Int {
        val w = bmp.width
        val h = bmp.height
        val y1 = (statusBarH + 6).coerceIn(8, h - 1)
        val y2 = (statusBarH + 14).coerceIn(8, h - 1)
        val xs = intArrayOf(
            (w * 0.03f).toInt().coerceIn(2, w - 3),
            (w * 0.08f).toInt().coerceIn(2, w - 3),
            (w * 0.16f).toInt().coerceIn(2, w - 3),
            (w * 0.84f).toInt().coerceIn(2, w - 3),
            (w * 0.92f).toInt().coerceIn(2, w - 3),
            (w * 0.97f).toInt().coerceIn(2, w - 3)
        )
        val reds = IntArray(xs.size * 2)
        val greens = IntArray(xs.size * 2)
        val blues = IntArray(xs.size * 2)
        var idx = 0
        for (x in xs) {
            val c1 = bmp.getPixel(x, y1)
            reds[idx] = Color.red(c1)
            greens[idx] = Color.green(c1)
            blues[idx] = Color.blue(c1)
            idx++
            val c2 = bmp.getPixel(x, y2)
            reds[idx] = Color.red(c2)
            greens[idx] = Color.green(c2)
            blues[idx] = Color.blue(c2)
            idx++
        }
        reds.sort()
        greens.sort()
        blues.sort()
        val start = 3
        val end = 9
        var rSum = 0
        var gSum = 0
        var bSum = 0
        for (i in start until end) {
            rSum += reds[i]
            gSum += greens[i]
            bSum += blues[i]
        }
        val count = end - start
        return Color.rgb(rSum / count, gSum / count, bSum / count)
    }

    private fun takeFullScreenshotToFile(onSaved: (java.io.File?) -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            onSaved(null)
            return
        }
        runCatching {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                mainExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        val hb = screenshot.hardwareBuffer
                        serviceScope.launch {
                            var hwBmp: Bitmap? = null
                            var swBmp: Bitmap? = null
                            val outFile = java.io.File(captureManager.capturesDir(), "shot_${System.currentTimeMillis()}.png")
                            val saved = try {
                                hwBmp = Bitmap.wrapHardwareBuffer(hb, screenshot.colorSpace)
                                swBmp = hwBmp?.copy(Bitmap.Config.ARGB_8888, false)
                                if (swBmp != null) {
                                    java.io.FileOutputStream(outFile).use { fos ->
                                        swBmp.compress(Bitmap.CompressFormat.PNG, 100, fos)
                                    }
                                    outFile
                                } else null
                            } catch (t: Throwable) {
                                crashLogger.logError("CaptureShot", "Save failed", t)
                                null
                            } finally {
                                runCatching { swBmp?.recycle() }
                                runCatching { hwBmp?.recycle() }
                                runCatching { hb.close() }
                            }
                            mainExecutor.execute { onSaved(saved) }
                        }
                    }

                    override fun onFailure(errorCode: Int) {
                        onSaved(null)
                    }
                }
            )
        }.onFailure { onSaved(null) }
    }

    private fun pickScreenCenterColorHex(onPicked: (String?) -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            onPicked(null)
            return
        }
        runCatching {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                mainExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        val hb = screenshot.hardwareBuffer
                        serviceScope.launch {
                            var hwBmp: Bitmap? = null
                            var swBmp: Bitmap? = null
                            val hex = try {
                                hwBmp = Bitmap.wrapHardwareBuffer(hb, screenshot.colorSpace)
                                swBmp = hwBmp?.copy(Bitmap.Config.ARGB_8888, false)
                                if (swBmp != null) {
                                    val px = swBmp.getPixel(swBmp.width / 2, (swBmp.height * 0.55f).toInt())
                                    val h = String.format("#%06X", 0xFFFFFF and px)
                                    coordinator.setPickedColorHex(h)
                                    h
                                } else null
                            } catch (_: Throwable) {
                                null
                            } finally {
                                runCatching { swBmp?.recycle() }
                                runCatching { hwBmp?.recycle() }
                                runCatching { hb.close() }
                            }
                            mainExecutor.execute { onPicked(hex) }
                        }
                    }

                    override fun onFailure(errorCode: Int) {
                        onPicked(null)
                    }
                }
            )
        }.onFailure { onPicked(null) }
    }

    companion object {
        @Volatile
        var activeInstance: IslandAccessibilityService? = null

        /**
         * Pure helper deciding whether an application window represents fullscreen media/game playback.
         * In landscape, video players often exclude the rotated side camera-cutout safe inset
         * (up to ~16% of screen width), so we allow that horizontal margin while keeping strict
         * top-edge & vertical coverage checks.
         */
        internal fun isFullscreenAppBounds(
            top: Int,
            width: Int,
            height: Int,
            screenW: Int,
            screenH: Int,
            statusBarH: Int,
            isLandscape: Boolean,
            hasTopSystemStatusWindow: Boolean
        ): Boolean {
            if (hasTopSystemStatusWindow || screenW <= 0 || screenH <= 0) return false
            val coversTop = top <= 4
            val coversFullHeight = height >= (screenH - maxOf(statusBarH / 2, 12))
            val coversFullWidth = if (isLandscape) {
                width >= (screenW * 0.84f).toInt()
            } else {
                width >= (screenW - 12)
            }
            return coversTop && coversFullWidth && coversFullHeight
        }

        fun isRunning(): Boolean = activeInstance != null

        fun isEnabled(context: Context): Boolean {
            val expected = ComponentName(context, IslandAccessibilityService::class.java)
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ).orEmpty()
            return enabledServices.split(':').any { ComponentName.unflattenFromString(it) == expected }
        }
    }
}

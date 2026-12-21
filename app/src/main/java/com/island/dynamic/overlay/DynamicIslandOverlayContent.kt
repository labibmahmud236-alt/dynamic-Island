package com.island.dynamic.overlay

import android.content.Context
import android.graphics.BitmapFactory
import android.media.AudioManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AirplanemodeActive
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.ScreenLockRotation
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.island.dynamic.R
import com.island.dynamic.core.util.Formatters
import com.island.dynamic.data.repository.CallCommand
import com.island.dynamic.data.repository.MediaCommand
import com.island.dynamic.data.repository.QuickToggleCommand
import com.island.dynamic.domain.model.ChargingAnimationStyle
import com.island.dynamic.domain.model.ClosedIslandStyle
import com.island.dynamic.domain.model.DoubleTapAction
import com.island.dynamic.domain.model.HubToolId
import com.island.dynamic.domain.model.IslandNotification
import com.island.dynamic.domain.model.IslandPresentationMode
import com.island.dynamic.domain.model.IslandSettings
import com.island.dynamic.domain.model.IslandThemeStyle
import com.island.dynamic.domain.model.IslandUiState
import com.island.dynamic.domain.model.LandscapeBehavior
import com.island.dynamic.domain.model.LiveActivityItem
import com.island.dynamic.domain.model.PrivacyIndicatorState
import com.island.dynamic.domain.model.SystemEventType
import com.island.dynamic.tools.hub.ToolHubManager
import com.island.dynamic.ui.hub.ExpandedToolHubPanel

data class IslandCallbacks(
    val onTap: () -> Unit = {},
    val onLongPress: () -> Unit = {},
    val onDoubleTap: () -> Unit = {},
    val onSwipeDown: () -> Unit = {},
    val onSwipeUp: () -> Unit = {},
    val onSwipeHorizontal: (isRight: Boolean) -> Unit = {},
    val onMediaCommand: (MediaCommand, Long) -> Unit = { _, _ -> },
    val onCallCommand: (CallCommand) -> Unit = {},
    val onQuickToggle: (QuickToggleCommand, Int) -> Unit = { _, _ -> },
    val onStartTimer: (String, Int) -> Unit = { _, _ -> },
    val onStartStopwatch: () -> Unit = {},
    val onToggleTimerPause: (String) -> Unit = {},
    val onStopTimer: (String) -> Unit = {},
    val onOpenNotification: (String) -> Unit = {},
    val onDismissNotification: (String) -> Unit = {},
    val onClearAllNotifications: () -> Unit = {},
    val onCopyOtp: (String) -> Unit = {},
    val onSetReplyTarget: (String?) -> Unit = {},
    val onSendInlineReply: (String, String) -> Unit = { _, _ -> },
    val onLaunchApp: (String) -> Unit = {},
    val onSelectHubTool: (HubToolId) -> Unit = {},
    val onToggleHubPin: () -> Unit = {},
    val onOpenHubSettings: () -> Unit = {}
)

@Composable
fun DynamicIslandSurface(
    uiState: IslandUiState,
    callbacks: IslandCallbacks,
    isPreviewMode: Boolean = false,
    toolHubManager: ToolHubManager? = null,
    expandTouchHitZone: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val settings = uiState.settings
    val mode = uiState.presentationMode

    val hideInLandscape = !isPreviewMode &&
        uiState.statusBar.isLandscape &&
        settings.landscapeBehavior == LandscapeBehavior.HIDE
    val hideInFullscreen = !isPreviewMode &&
        settings.autoHideFullscreen &&
        uiState.statusBar.isFullscreenApp &&
        mode == IslandPresentationMode.IDLE

    if (hideInLandscape || hideInFullscreen) {
        return
    }

    val dynamicAccent = when {
        uiState.activeBannerNotification?.accentColorArgb != null ->
            uiState.activeBannerNotification.accentColorArgb
        uiState.primaryActivity is LiveActivityItem.MediaActivity ->
            uiState.primaryActivity.accentColorArgb
        uiState.primaryActivity is LiveActivityItem.ExternalLiveActivity ->
            uiState.primaryActivity.accentColorArgb
        else -> null
    }

    val baseVisuals = rememberResolvedIslandVisuals(settings = settings, dynamicAccentArgb = dynamicAccent)
    val hubPalette = remember(
        settings.hubColorPreset,
        settings.hubStyleMode,
        settings.hubPureBlack,
        settings.hubGlassGlossiness
    ) {
        com.island.dynamic.ui.hub.resolveCrestPalette(settings)
    }
    // Keep Hub visuals separate so the container smoothly morphs from the collapsed dark pill
    // into the selected App/Hub UI Theme during expansion instead of flashing bright cream on Frame 0!
    val hubExpandedVisuals = remember(baseVisuals, hubPalette, settings.themeStyle) {
        val preserveCustomBorder = settings.themeStyle == IslandThemeStyle.GRADIENT_STROKE ||
            settings.themeStyle == IslandThemeStyle.GLOW_NEON ||
            settings.themeStyle == IslandThemeStyle.BLACK_WHITE_STROKE
        val gm = hubPalette.glassMetrics
        val themedBorderBrush = when (hubPalette.surfaceStyle) {
            com.island.dynamic.domain.model.CrestSurfaceStyle.FROSTED_GLASS -> Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = gm.rimHighlightAlpha),
                    Color.White.copy(alpha = gm.rimHighlightAlpha * 0.25f),
                    Color(0xFFEADBC8).copy(alpha = gm.rimHighlightAlpha * 0.8f)
                )
            )
            com.island.dynamic.domain.model.CrestSurfaceStyle.LIQUID_GLASS -> Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = (gm.rimHighlightAlpha + 0.2f).coerceAtMost(0.98f)),
                    hubPalette.activePillBg.copy(alpha = 0.55f),
                    hubPalette.accentBlue.copy(alpha = 0.65f)
                )
            )
            com.island.dynamic.domain.model.CrestSurfaceStyle.WIREFRAME_MATTE -> Brush.linearGradient(
                listOf(hubPalette.border, hubPalette.border.copy(alpha = 0.78f))
            )
            com.island.dynamic.domain.model.CrestSurfaceStyle.CYBER_GLOW -> Brush.linearGradient(
                listOf(hubPalette.activePillBg.copy(alpha = 0.75f), hubPalette.border)
            )
            else -> Brush.linearGradient(
                listOf(hubPalette.border.copy(alpha = 0.9f), hubPalette.activePillBg.copy(alpha = 0.45f))
            )
        }
        baseVisuals.copy(
            containerBrush = if (hubPalette.isGlass) hubPalette.glassOverlayBrush() else hubPalette.ambientBackgroundBrush(),
            contentColor = hubPalette.textPrimary,
            secondaryTextColor = hubPalette.textSecondary,
            accentColor = hubPalette.activePillBg,
            borderBrush = if (preserveCustomBorder) baseVisuals.borderBrush else themedBorderBrush,
            borderWidth = if (preserveCustomBorder) baseVisuals.borderWidth else if (hubPalette.isGlass) 1.4.dp else 1.25.dp
        )
    }
    val visuals = if (mode == IslandPresentationMode.EXPANDED_HUB) hubExpandedVisuals else baseVisuals

    val (targetWidth, targetHeight, targetCorner) = computeTargetIslandBoxSize(
        uiState = uiState,
        isPreviewMode = isPreviewMode
    )

    val speed = settings.animationSpeed.coerceIn(0.4f, 2.2f)
    val stiffness = 480f * speed
    val damping = settings.springDampingRatio.coerceIn(0.60f, 0.92f)

    val animWidth by animateDpAsState(
        targetValue = targetWidth,
        animationSpec = spring(dampingRatio = damping, stiffness = stiffness),
        label = "island_w"
    )
    val animHeight by animateDpAsState(
        targetValue = targetHeight,
        animationSpec = spring(dampingRatio = damping, stiffness = stiffness),
        label = "island_h"
    )
    val animCorner by animateDpAsState(
        targetValue = targetCorner,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = stiffness),
        label = "island_corner"
    )
    val hubSurfaceAlpha by animateFloatAsState(
        targetValue = if (mode == IslandPresentationMode.EXPANDED_HUB) 1f else 0f,
        animationSpec = tween(
            durationMillis = (if (mode == IslandPresentationMode.EXPANDED_HUB) 180 else 110)
        ),
        label = "hub_surface_alpha"
    )

    val showSecondaryBubble = shouldShowSecondaryBubble(uiState)
    val activeChargingActivity = (uiState.primaryActivity as? LiveActivityItem.ChargingActivity)
        ?: (uiState.secondaryActivity as? LiveActivityItem.ChargingActivity)
    val isFullPillIridescentCharging = mode == IslandPresentationMode.COMPACT_ACTIVITY &&
        settings.chargingAnimationStyle.isFullPillStyle &&
        activeChargingActivity != null
    val avoidCenterCutout = isCenterCameraCutoutOverPill(
        cutout = uiState.cutout,
        settings = settings,
        isPreviewMode = isPreviewMode
    )

    val latestCallbacks by rememberUpdatedState(callbacks)
    val latestSettings by rememberUpdatedState(settings)
    val latestMode by rememberUpdatedState(mode)

    // Real floating overlay window handles IDLE & COMPACT_ACTIVITY natively inside IslandHostRootContainer
    // via raw Android MotionEvents so Compose recomposition / status-bar cancellations can NEVER block taps.
    // Keep Compose pointerInput active for in-app LivePreviewBanner sandbox and BANNER mode.
    val isGestureActiveMode = if (isPreviewMode) {
        mode == IslandPresentationMode.IDLE ||
            mode == IslandPresentationMode.COMPACT_ACTIVITY ||
            mode == IslandPresentationMode.BANNER
    } else {
        mode == IslandPresentationMode.BANNER
    }

    // Unified single-pass gesture handler (zero drag/tap conflict, forgiving top-bezel thumb slop,
    // instant single-tap when double-tap is disabled, clean 185ms double-tap disambiguation otherwise).
    val gestureMod = if (isGestureActiveMode) {
        Modifier.pointerInput(isPreviewMode, expandTouchHitZone) {
            val tapSlopPx = 24.dp.toPx()
            val swipeDownPx = 34.dp.toPx()
            val swipeHorizPx = 36.dp.toPx()
            val longPressMs = 460L
            val doubleTapWindowMs = 185L

            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (down.isConsumed) return@awaitEachGesture
                val pointerId = down.id
                val startPos = down.position
                val downTime = android.os.SystemClock.uptimeMillis()
                var lastPos = startPos
                var maxDist = 0f
                var longPressFired = false
                var consumedByChild = false

                while (true) {
                    val elapsed = android.os.SystemClock.uptimeMillis() - downTime
                    val event = if (!consumedByChild && maxDist <= tapSlopPx && elapsed < longPressMs) {
                        val remaining = (longPressMs - elapsed).coerceAtLeast(1L)
                        withTimeoutOrNull(remaining) {
                            awaitPointerEvent(PointerEventPass.Main)
                        }
                    } else {
                        awaitPointerEvent(PointerEventPass.Main)
                    }
                    if (event == null) {
                        if (!consumedByChild && maxDist <= tapSlopPx) {
                            longPressFired = true
                            triggerHaptic(context, latestSettings, heavy = true)
                            latestCallbacks.onLongPress()
                            // Drain until finger lifts
                            while (true) {
                                val next = awaitPointerEvent(PointerEventPass.Main)
                                next.changes.forEach { it.consume() }
                                if (next.changes.none { it.pressed }) break
                            }
                            break
                        }
                    } else {
                        val change = event.changes.firstOrNull { it.id == pointerId } ?: event.changes.firstOrNull()
                        if (change == null) break
                        if (change.isConsumed) consumedByChild = true
                        lastPos = change.position
                        val d = kotlin.math.hypot(
                            (lastPos.x - startPos.x).toDouble(),
                            (lastPos.y - startPos.y).toDouble()
                        ).toFloat()
                        if (d > maxDist) maxDist = d
                        if (!change.pressed) {
                            if (!consumedByChild) change.consume()
                            break
                        }
                    }
                }

                if (longPressFired || consumedByChild) return@awaitEachGesture

                val dx = lastPos.x - startPos.x
                val dy = lastPos.y - startPos.y
                val absDx = kotlin.math.abs(dx)
                val absDy = kotlin.math.abs(dy)

                when {
                    dy > swipeDownPx && dy > absDx * 1.15f -> {
                        triggerHaptic(context, latestSettings)
                        latestCallbacks.onSwipeDown()
                    }
                    absDx > swipeHorizPx && absDx > absDy * 1.15f -> {
                        triggerHaptic(context, latestSettings)
                        latestCallbacks.onSwipeHorizontal(dx > 0f)
                    }
                    else -> {
                        val wantsDoubleTap = latestSettings.doubleTapAction != DoubleTapAction.NONE &&
                            latestMode != IslandPresentationMode.BANNER
                        if (!wantsDoubleTap) {
                            triggerHaptic(context, latestSettings)
                            latestCallbacks.onTap()
                        } else {
                            val secondDown = withTimeoutOrNull(doubleTapWindowMs) {
                                awaitFirstDown(requireUnconsumed = false)
                            }
                            if (secondDown == null) {
                                triggerHaptic(context, latestSettings)
                                latestCallbacks.onTap()
                            } else {
                                // Drain second tap up
                                val secondId = secondDown.id
                                while (true) {
                                    val ev = awaitPointerEvent(PointerEventPass.Main)
                                    val ch = ev.changes.firstOrNull { it.id == secondId } ?: ev.changes.firstOrNull()
                                    if (ch == null || !ch.pressed) {
                                        ch?.consume()
                                        break
                                    }
                                }
                                triggerHaptic(context, latestSettings)
                                latestCallbacks.onDoubleTap()
                            }
                        }
                    }
                }
            }
        }
    } else {
        Modifier
    }

    val outerHitMod = if (expandTouchHitZone && isGestureActiveMode) {
        modifier.fillMaxSize().then(gestureMod)
    } else {
        modifier
    }

    Box(
        modifier = outerHitMod,
        contentAlignment = Alignment.TopCenter
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val pillCorner = animCorner.coerceAtLeast(0.dp)
            val pillShape = RoundedCornerShape(pillCorner)
            Box(
                modifier = Modifier
                    .size(width = animWidth.coerceAtLeast(1.dp), height = animHeight.coerceAtLeast(1.dp))
                    .then(
                        if (isFullPillIridescentCharging) {
                            Modifier.clip(pillShape)
                        } else {
                            // Always base-morph from the collapsed island shell and smoothly crossfade
                            // into the expanded Hub theme surface — eliminates the Frame-0 white/cream flash!
                            Modifier.islandVisualDecor(visuals = baseVisuals, cornerRadius = pillCorner)
                        }
                    )
                    .then(if (expandTouchHitZone) Modifier else gestureMod)
            ) {
            if (!isFullPillIridescentCharging && hubSurfaceAlpha > 0.01f) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .graphicsLayer { alpha = hubSurfaceAlpha }
                        .islandVisualDecor(visuals = hubExpandedVisuals, cornerRadius = pillCorner)
                )
            }
            if (isFullPillIridescentCharging && activeChargingActivity != null) {
                IridescentGlassChargingCapsule(
                    batteryPercent = activeChargingActivity.batteryPercent,
                    cornerRadius = pillCorner,
                    useBanglaNumerals = settings.useBanglaNumerals,
                    reducedMotion = settings.reducedMotion,
                    showCenterPercent = uiState.primaryActivity is LiveActivityItem.ChargingActivity && !avoidCenterCutout,
                    modifier = Modifier.fillMaxSize()
                )
            }
            AnimatedContent(
                targetState = mode,
                contentAlignment = Alignment.TopCenter,
                transitionSpec = {
                    (fadeIn(animationSpec = tween(durationMillis = 160, delayMillis = 40)) +
                        scaleIn(
                            initialScale = 0.90f,
                            transformOrigin = TransformOrigin(0.5f, 0f),
                            animationSpec = spring(dampingRatio = 0.85f, stiffness = 520f)
                        )) togetherWith
                        (fadeOut(animationSpec = tween(durationMillis = 90)) +
                            scaleOut(
                                targetScale = 0.94f,
                                transformOrigin = TransformOrigin(0.5f, 0f),
                                animationSpec = tween(durationMillis = 90)
                            ))
                },
                label = "island_mode_content"
            ) { currentMode ->
                when (currentMode) {
                    IslandPresentationMode.IDLE -> IdlePillContent(
                        privacy = uiState.privacyIndicator,
                        showPrivacyDot = settings.showPrivacyDots
                    )

                    IslandPresentationMode.COMPACT_ACTIVITY -> CompactActivityContent(
                        activity = uiState.primaryActivity,
                        privacy = uiState.privacyIndicator,
                        settings = settings,
                        visuals = visuals,
                        compactWidthDp = targetWidth.value,
                        compactHeightDp = targetHeight.value,
                        avoidCenterCutout = avoidCenterCutout
                    )

                    IslandPresentationMode.BANNER -> NotificationBannerContent(
                        notification = uiState.activeBannerNotification,
                        settings = settings,
                        visuals = visuals,
                        onCopyOtp = callbacks.onCopyOtp,
                        onReplyClick = { key ->
                            callbacks.onSetReplyTarget(key)
                            callbacks.onTap()
                        }
                    )

                    IslandPresentationMode.EXPANDED_ACTIVITY -> ExpandedActivityCard(
                        uiState = uiState,
                        visuals = visuals,
                        callbacks = callbacks
                    )

                    IslandPresentationMode.EXPANDED_QUICK_CONTROLS -> QuickControlsCard(
                        uiState = uiState,
                        visuals = visuals,
                        callbacks = callbacks
                    )

                    IslandPresentationMode.NOTIFICATION_CENTER -> NotificationCenterCard(
                        uiState = uiState,
                        visuals = visuals,
                        callbacks = callbacks
                    )

                    IslandPresentationMode.EXPANDED_HUB -> {
                        // Measure ExpandedToolHubPanel ONCE at its final target size inside the clipped
                        // morphing pill so spring expansion runs at silky 60/120fps with zero relayout freeze!
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(pillShape),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            val hubModifier = Modifier.requiredSize(
                                width = targetWidth.coerceAtLeast(280.dp),
                                height = targetHeight.coerceAtLeast(280.dp)
                            )
                            if (toolHubManager != null) {
                                Box(modifier = hubModifier) {
                                    ExpandedToolHubPanel(
                                        hub = toolHubManager,
                                        uiState = uiState,
                                        activeTool = uiState.activeHubTool,
                                        isPinned = uiState.isHubPinned,
                                        onSelectTool = callbacks.onSelectHubTool,
                                        onTogglePin = callbacks.onToggleHubPin,
                                        onOpenSettings = callbacks.onOpenHubSettings,
                                        onCollapse = callbacks.onSwipeUp
                                    )
                                }
                            } else {
                                Column(
                                    modifier = hubModifier
                                        .background(Color(0xFF0A0A0A))
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text("Tool-Hub Island Preview", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                    Spacer(Modifier.height(6.dp))
                                    Text("Active Tool: ${uiState.activeHubTool.displayTitle}", color = Color(0xFF9CA3AF), fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = showSecondaryBubble,
            enter = fadeIn() + scaleIn(initialScale = 0.5f),
            exit = fadeOut() + scaleOut(targetScale = 0.5f)
        ) {
            SecondaryBubblePill(
                activity = uiState.secondaryActivity,
                settings = settings,
                visuals = visuals,
                height = animHeight,
                onClick = {
                    triggerHaptic(context, settings)
                    callbacks.onSwipeHorizontal(true)
                }
            )
        }
        }
    }
}

fun computeTargetIslandBoxSize(
    uiState: IslandUiState,
    isPreviewMode: Boolean
): Triple<Dp, Dp, Dp> {
    val settings = uiState.settings
    val cutout = uiState.cutout
    val density = cutout.density.coerceAtLeast(1f)
    val screenMaxWidthDp = ((cutout.screenWidthPx / density) - 16f).coerceAtLeast(280f)
    val scaleFactor = if (!isPreviewMode &&
        uiState.statusBar.isLandscape &&
        settings.landscapeBehavior == LandscapeBehavior.SHRINK
    ) 0.85f else 1f

    val idleW = if (settings.matchCutoutSizeInIdle && cutout.hasCutout && cutout.widthPx > 0f) {
        (cutout.widthPx / density).coerceIn(32f, 220f)
    } else {
        settings.idleWidthDp
    }
    val idleH = if (settings.matchCutoutSizeInIdle && cutout.hasCutout && cutout.heightPx > 0f) {
        (cutout.heightPx / density).coerceIn(24f, 52f)
    } else {
        settings.idleHeightDp
    }

    return when (uiState.presentationMode) {
        IslandPresentationMode.IDLE -> when (settings.closedIslandStyle) {
            ClosedIslandStyle.LINE -> Triple(84.dp, 7.dp, 4.dp)
            ClosedIslandStyle.NOTCH -> Triple(
                (idleW * scaleFactor).dp,
                (idleH * scaleFactor).dp,
                14.dp
            )
            ClosedIslandStyle.CAPSULE -> Triple(
                (idleW * scaleFactor).dp,
                (idleH * scaleFactor).dp,
                (idleH / 2f).dp
            )
        }
        IslandPresentationMode.COMPACT_ACTIVITY -> {
            val screenWidthDp = (cutout.screenWidthPx / density).takeIf { it > 160f } ?: 360f
            // Reserve left clock and right network/SIM/Wi-Fi/battery zones so the compact pill never hides system status icons
            val safeCenterZoneMaxDp = (screenWidthDp - 224f).coerceIn(92f, 144f)
            val compactW = if (!settings.matchCutoutSizeInIdle) {
                // Honor the user's exact customized width — zero unwanted stretching over network icons!
                settings.idleWidthDp.coerceAtMost(screenMaxWidthDp)
            } else {
                // Auto-match camera cutout mode: stay sleek within the safe center zone
                val preferredCompact = settings.idleWidthDp.coerceIn(88f, safeCenterZoneMaxDp)
                maxOf(idleW, preferredCompact).coerceAtMost(screenMaxWidthDp)
            }
            val compactH = if (!settings.matchCutoutSizeInIdle) {
                settings.idleHeightDp
            } else {
                maxOf(idleH, 28f).coerceAtMost(44f)
            }
            val compactCorner = if (settings.closedIslandStyle == ClosedIslandStyle.NOTCH) {
                14f
            } else {
                compactH / 2f
            }
            Triple((compactW * scaleFactor).dp, (compactH * scaleFactor).dp, compactCorner.dp)
        }
        IslandPresentationMode.BANNER -> {
            // In portrait, span the full top width like iOS; in landscape, cap to a sleek top-center pill
            // so notifications never stretch end-to-end across a video player.
            val isLandscapeBanner = !isPreviewMode && uiState.statusBar.isLandscape
            if (isLandscapeBanner) {
                Triple(minOf(screenMaxWidthDp, 388f).dp, 68.dp, 34.dp)
            } else {
                Triple(screenMaxWidthDp.dp, 76.dp, 38.dp)
            }
        }
        IslandPresentationMode.EXPANDED_ACTIVITY -> {
            val isLandscapeExp = !isPreviewMode && uiState.statusBar.isLandscape
            val isCall = uiState.primaryActivity is LiveActivityItem.CallActivity
            val maxCardW = if (isLandscapeExp) minOf(screenMaxWidthDp, 420f) else screenMaxWidthDp
            val w = maxOf(settings.expandedWidthDp, maxCardW * 0.96f).coerceAtMost(maxCardW)
            val screenHdp = (cutout.screenHeightPx / density).takeIf { it > 100f } ?: 780f
            val h = when (uiState.primaryActivity) {
                is LiveActivityItem.MediaActivity -> maxOf(settings.expandedHeightDp, 238f)
                is LiveActivityItem.CallActivity -> 82f
                is LiveActivityItem.ChargingActivity -> 120f
                else -> settings.expandedHeightDp.coerceIn(136f, 240f)
            }.coerceAtMost((screenHdp - 32f).coerceAtLeast(82f))
            val corner = if (isCall) 41f else settings.cornerRadiusDp.coerceAtLeast(32f)
            Triple(if (isCall) maxCardW.dp else w.dp, h.dp, corner.dp)
        }
        IslandPresentationMode.EXPANDED_QUICK_CONTROLS -> {
            val isLandscapeExp = !isPreviewMode && uiState.statusBar.isLandscape
            val maxCardW = if (isLandscapeExp) minOf(screenMaxWidthDp, 420f) else screenMaxWidthDp
            val w = maxOf(settings.expandedWidthDp, maxCardW * 0.96f).coerceAtMost(maxCardW)
            val screenHdp = (cutout.screenHeightPx / density).takeIf { it > 100f } ?: 780f
            val h = 290f.coerceAtMost((screenHdp - 32f).coerceAtLeast(200f))
            Triple(w.dp, h.dp, settings.cornerRadiusDp.coerceAtLeast(32f).dp)
        }
        IslandPresentationMode.NOTIFICATION_CENTER -> {
            val isLandscapeExp = !isPreviewMode && uiState.statusBar.isLandscape
            val maxCardW = if (isLandscapeExp) minOf(screenMaxWidthDp, 420f) else screenMaxWidthDp
            val w = maxOf(settings.expandedWidthDp, maxCardW * 0.96f).coerceAtMost(maxCardW)
            val screenHdp = (cutout.screenHeightPx / density).takeIf { it > 100f } ?: 780f
            val count = uiState.notifications.size
            val h = when {
                count == 0 -> 132f
                count == 1 -> 186f
                else -> 324f
            }.coerceAtMost((screenHdp - 32f).coerceAtLeast(132f))
            Triple(w.dp, h.dp, settings.cornerRadiusDp.coerceAtLeast(32f).dp)
        }
        IslandPresentationMode.EXPANDED_HUB -> {
            val isLandscapeExp = !isPreviewMode && uiState.statusBar.isLandscape
            val maxCardW = if (isLandscapeExp) minOf(screenMaxWidthDp, 440f) else screenMaxWidthDp
            val w = maxOf(settings.expandedWidthDp, maxCardW * 0.96f).coerceAtMost(maxCardW)
            val screenHdp = (cutout.screenHeightPx / density).takeIf { it > 100f } ?: 780f
            val h = if (isPreviewMode) 360f else (screenHdp - if (isLandscapeExp) 40f else 96f).coerceIn(280f, 470f)
            Triple(w.dp, h.dp, 26.dp)
        }
    }
}

@Composable
private fun IdlePillContent(
    privacy: PrivacyIndicatorState,
    showPrivacyDot: Boolean
) {
    Box(modifier = Modifier.fillMaxSize()) {
        if (showPrivacyDot && privacy.anyActive) {
            val dotColor = when {
                privacy.screenRecordingActive -> Color(0xFFEF4444)
                privacy.cameraActive -> Color(0xFF22C55E)
                else -> Color(0xFFF97316)
            }
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 8.dp)
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
        }
    }
}

@Composable
private fun CompactActivityContent(
    activity: LiveActivityItem?,
    privacy: PrivacyIndicatorState,
    settings: IslandSettings,
    visuals: ResolvedIslandVisuals,
    compactWidthDp: Float = 112f,
    compactHeightDp: Float = 34f,
    avoidCenterCutout: Boolean = false
) {
    if (activity == null) {
        IdlePillContent(privacy, settings.showPrivacyDots)
        return
    }
    val showMidText = compactWidthDp >= 156f
    val showRightSlot = compactWidthDp >= 72f
    val hPad = when {
        compactWidthDp < 84f -> 5.dp
        compactWidthDp < 136f -> 7.dp
        else -> 11.dp
    }
    val thumbSize = (compactHeightDp - 8f).coerceIn(14f, 24f).dp
    val iconSize = (compactHeightDp - 14f).coerceIn(12f, 17f).dp
    val vizMaxHeight = (compactHeightDp - 12f).coerceIn(9f, 16f).dp
    val compactTextSize = (if (compactHeightDp < 30f) 10f else 11f) * settings.fontScale

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = hPad),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (showRightSlot) Arrangement.SpaceBetween else Arrangement.Center
    ) {
        when (activity) {
            is LiveActivityItem.MediaActivity -> {
                if (showMidText) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        BytesThumbnail(
                            bytes = activity.albumArtBytes,
                            fallbackIcon = Icons.Rounded.MusicNote,
                            tint = visuals.accentColor,
                            size = thumbSize,
                            corner = 6.dp
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = activity.title,
                            color = visuals.contentColor,
                            fontSize = compactTextSize.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    AudioVisualizerBars(
                        isPlaying = activity.isPlaying,
                        tint = visuals.accentColor,
                        barCount = 4,
                        maxHeight = vizMaxHeight
                    )
                } else {
                    // Sleek iPhone-style compact media pill: Album art left, camera cutout clear center, visualizer right
                    BytesThumbnail(
                        bytes = activity.albumArtBytes,
                        fallbackIcon = Icons.Rounded.MusicNote,
                        tint = visuals.accentColor,
                        size = thumbSize,
                        corner = 6.dp
                    )
                    if (showRightSlot) {
                        AudioVisualizerBars(
                            isPlaying = activity.isPlaying,
                            tint = visuals.accentColor,
                            barCount = if (compactWidthDp < 94f) 3 else 4,
                            maxHeight = vizMaxHeight
                        )
                    }
                }
            }

            is LiveActivityItem.CallActivity -> {
                var nowMs by remember(activity.startedAtMs) { mutableLongStateOf(System.currentTimeMillis()) }
                LaunchedEffect(activity.id, activity.isOngoing, activity.isIncoming) {
                    if (activity.isOngoing && !activity.isIncoming) {
                        while (true) {
                            kotlinx.coroutines.delay(1000L)
                            nowMs = System.currentTimeMillis()
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = if (showMidText) Modifier.weight(1f) else Modifier
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Call,
                        contentDescription = null,
                        tint = Color(0xFF22C55E),
                        modifier = Modifier.size(iconSize)
                    )
                    if (showMidText) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = activity.callerName,
                            color = visuals.contentColor,
                            fontSize = compactTextSize.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (showRightSlot) {
                    val label = if (activity.isIncoming) "Call" else Formatters.formatDuration(
                        (nowMs - activity.startedAtMs).coerceAtLeast(0L),
                        settings.useBanglaNumerals
                    )
                    Text(
                        text = label,
                        color = Color(0xFF4ADE80),
                        fontSize = compactTextSize.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }

            is LiveActivityItem.ChargingActivity -> {
                val style = settings.chargingAnimationStyle
                val accent = chargingStyleAccentColor(style, activity.isFastCharging)
                if (style.isFullPillStyle) {
                    // Full-pill Iridescent Glass Capsule: the liquid fills the entire Dynamic Island pill.
                    // When no physical center punch-hole blocks the center, the capsule draws centered % itself;
                    // when a hardware center camera cutout sits under the center, frame crisp snow-white bolt + % around it.
                    if (avoidCenterCutout) {
                        Icon(
                            imageVector = Icons.Rounded.Bolt,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(iconSize)
                        )
                        if (showRightSlot) {
                            Text(
                                text = Formatters.toBanglaNumeralsIfNeeded("${activity.batteryPercent}%", settings.useBanglaNumerals),
                                color = Color.White,
                                fontSize = (compactTextSize * 1.05f).sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                style = TextStyle(
                                    shadow = Shadow(
                                        color = Color(0xCC04060C),
                                        blurRadius = 6f
                                    )
                                )
                            )
                        }
                    }
                } else if (style != ChargingAnimationStyle.CLASSIC_BOLT) {
                    val orbSize = (compactHeightDp - 4f).coerceIn(22f, 34f).dp
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ChargingAnimationOrb(
                            style = style,
                            batteryPercent = activity.batteryPercent,
                            isFastCharging = activity.isFastCharging,
                            size = orbSize,
                            useBanglaNumerals = settings.useBanglaNumerals,
                            reducedMotion = settings.reducedMotion,
                            showPercentText = true
                        )
                        if (showMidText) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (activity.isFastCharging) stringResource(R.string.fast_charging_label)
                                else stringResource(R.string.charging_label),
                                color = visuals.contentColor,
                                fontSize = compactTextSize.sp,
                                maxLines = 1
                            )
                        }
                    }
                    if (showRightSlot) {
                        Icon(
                            imageVector = Icons.Rounded.Bolt,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(iconSize)
                        )
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Bolt,
                            contentDescription = null,
                            tint = if (activity.isFastCharging) Color(0xFF38BDF8) else Color(0xFF4ADE80),
                            modifier = Modifier.size(iconSize)
                        )
                        if (showMidText) {
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (activity.isFastCharging) stringResource(R.string.fast_charging_label)
                                else stringResource(R.string.charging_label),
                                color = visuals.contentColor,
                                fontSize = compactTextSize.sp,
                                maxLines = 1
                            )
                        }
                    }
                    if (showRightSlot) {
                        Text(
                            text = Formatters.toBanglaNumeralsIfNeeded("${activity.batteryPercent}%", settings.useBanglaNumerals),
                            color = Color(0xFF4ADE80),
                            fontSize = compactTextSize.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            }

            is LiveActivityItem.TimerActivity -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Timer,
                        contentDescription = null,
                        tint = Color(0xFFF59E0B),
                        modifier = Modifier.size(iconSize)
                    )
                    if (showMidText) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = activity.title,
                            color = visuals.contentColor,
                            fontSize = compactTextSize.sp,
                            maxLines = 1
                        )
                    }
                }
                if (showRightSlot) {
                    val ms = if (activity.isStopwatch) activity.elapsedMs else activity.remainingMs
                    Text(
                        text = Formatters.formatDuration(ms, settings.useBanglaNumerals),
                        color = Color(0xFFFBBF24),
                        fontSize = compactTextSize.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }

            is LiveActivityItem.NavigationActivity -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = if (showMidText) Modifier.weight(1f) else Modifier
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Navigation,
                        contentDescription = null,
                        tint = Color(0xFF38BDF8),
                        modifier = Modifier.size(iconSize)
                    )
                    if (showMidText) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = activity.instruction,
                            color = visuals.contentColor,
                            fontSize = compactTextSize.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (showRightSlot) {
                    Text(
                        text = activity.distanceText.ifBlank { activity.etaText },
                        color = Color(0xFF38BDF8),
                        fontSize = compactTextSize.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }

            is LiveActivityItem.RideDeliveryActivity -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = if (showMidText) Modifier.weight(1f) else Modifier
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LocalShipping,
                        contentDescription = null,
                        tint = Color(0xFFA78BFA),
                        modifier = Modifier.size(iconSize)
                    )
                    if (showMidText) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = activity.appName,
                            color = visuals.contentColor,
                            fontSize = compactTextSize.sp,
                            maxLines = 1
                        )
                    }
                }
                if (showRightSlot) {
                    Text(
                        text = activity.etaText,
                        color = Color(0xFFC4B5FD),
                        fontSize = compactTextSize.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }

            is LiveActivityItem.SystemEventActivity -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = if (showMidText) Modifier.weight(1f) else Modifier
                ) {
                    Icon(
                        imageVector = systemEventIcon(activity.eventType),
                        contentDescription = null,
                        tint = visuals.accentColor,
                        modifier = Modifier.size(iconSize)
                    )
                    if (showMidText) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = activity.title,
                            color = visuals.contentColor,
                            fontSize = compactTextSize.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (showRightSlot) {
                    Text(
                        text = activity.subtitle,
                        color = visuals.accentColor,
                        fontSize = compactTextSize.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            is LiveActivityItem.ExternalLiveActivity -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = if (showMidText) Modifier.weight(1f) else Modifier
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(Color(activity.accentColorArgb.toInt()))
                    )
                    if (showMidText) {
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = activity.title,
                            color = visuals.contentColor,
                            fontSize = compactTextSize.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (showRightSlot) {
                    Text(
                        text = activity.badgeText.ifBlank { activity.subtitle },
                        color = Color(activity.accentColorArgb.toInt()),
                        fontSize = compactTextSize.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun SecondaryBubblePill(
    activity: LiveActivityItem?,
    settings: IslandSettings,
    visuals: ResolvedIslandVisuals,
    height: Dp,
    onClick: () -> Unit
) {
    if (activity == null) return
    if (activity is LiveActivityItem.ChargingActivity &&
        settings.chargingAnimationStyle != ChargingAnimationStyle.CLASSIC_BOLT
    ) {
        Box(
            modifier = Modifier
                .size(height.coerceAtLeast(1.dp))
                .clip(CircleShape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            ChargingAnimationOrb(
                style = settings.chargingAnimationStyle,
                batteryPercent = activity.batteryPercent,
                isFastCharging = activity.isFastCharging,
                size = height.coerceAtLeast(1.dp),
                useBanglaNumerals = settings.useBanglaNumerals,
                reducedMotion = settings.reducedMotion,
                showPercentText = true
            )
        }
        return
    }
    val icon = when (activity) {
        is LiveActivityItem.MediaActivity -> Icons.Rounded.MusicNote
        is LiveActivityItem.CallActivity -> Icons.Rounded.Call
        is LiveActivityItem.ChargingActivity -> Icons.Rounded.Bolt
        is LiveActivityItem.TimerActivity -> Icons.Rounded.Timer
        is LiveActivityItem.NavigationActivity -> Icons.Rounded.Navigation
        is LiveActivityItem.RideDeliveryActivity -> Icons.Rounded.LocalShipping
        is LiveActivityItem.SystemEventActivity -> systemEventIcon(activity.eventType)
        is LiveActivityItem.ExternalLiveActivity -> Icons.Rounded.FiberManualRecord
    }
    Box(
        modifier = Modifier
            .size(height)
            .islandVisualDecor(visuals = visuals, cornerRadius = height / 2f)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = visuals.accentColor,
            modifier = Modifier.size(16.dp)
        )
    }
}

@Composable
private fun NotificationBannerContent(
    notification: IslandNotification?,
    settings: IslandSettings,
    visuals: ResolvedIslandVisuals,
    onCopyOtp: (String) -> Unit,
    onReplyClick: (String) -> Unit
) {
    if (notification == null) return
    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BytesThumbnail(
            bytes = notification.largeIconBytes ?: notification.appIconBytes,
            fallbackIcon = Icons.Rounded.Notifications,
            tint = visuals.accentColor,
            size = 44.dp,
            corner = 22.dp
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (notification.hideContent) notification.appName else notification.title,
                    color = visuals.contentColor,
                    fontSize = (13f * settings.fontScale).sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (notification.messageCount > 1) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "${notification.messageCount}",
                        color = visuals.accentColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(visuals.accentColor.copy(alpha = 0.16f))
                            .padding(horizontal = 6.dp, vertical = 1.dp)
                    )
                }
            }
            Text(
                text = if (notification.hideContent) "New notification • Tap to view" else notification.text,
                color = visuals.secondaryTextColor,
                fontSize = (11.5f * settings.fontScale).sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (!notification.hideContent && !notification.otpCode.isNullOrBlank()) {
            Spacer(Modifier.width(8.dp))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(visuals.accentColor.copy(alpha = 0.22f))
                    .clickable { onCopyOtp(notification.otpCode) }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = null,
                    tint = visuals.accentColor,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = notification.otpCode,
                    color = visuals.contentColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        } else if (notification.hasReplyAction) {
            Spacer(Modifier.width(6.dp))
            IconButton(
                onClick = { onReplyClick(notification.key) },
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Send,
                    contentDescription = null,
                    tint = visuals.accentColor,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun ExpandedActivityCard(
    uiState: IslandUiState,
    visuals: ResolvedIslandVisuals,
    callbacks: IslandCallbacks
) {
    val activity = uiState.primaryActivity ?: return
    val settings = uiState.settings
    if (activity is LiveActivityItem.CallActivity) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp),
            contentAlignment = Alignment.Center
        ) {
            ExpandedCallContent(
                call = activity,
                settings = settings,
                visuals = visuals,
                onCallCommand = callbacks.onCallCommand
            )
        }
        return
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        when (activity) {
            is LiveActivityItem.MediaActivity -> ExpandedMediaContent(
                media = activity,
                settings = settings,
                visuals = visuals,
                onMediaCommand = callbacks.onMediaCommand,
                onVolumeChange = { vol -> callbacks.onQuickToggle(QuickToggleCommand.MEDIA_VOLUME, vol) }
            )

            is LiveActivityItem.CallActivity -> Unit

            is LiveActivityItem.ChargingActivity -> ExpandedChargingContent(
                charging = activity,
                settings = settings,
                visuals = visuals
            )

            is LiveActivityItem.TimerActivity -> ExpandedTimerContent(
                timer = activity,
                settings = settings,
                visuals = visuals,
                onTogglePause = { callbacks.onToggleTimerPause(activity.id) },
                onStop = { callbacks.onStopTimer(activity.id) }
            )

            is LiveActivityItem.NavigationActivity -> ExpandedProgressContent(
                icon = Icons.Rounded.Navigation,
                title = activity.instruction,
                subtitle = "${activity.appName} • ${activity.etaText}",
                badge = activity.distanceText,
                progress = activity.progressFraction,
                accent = Color(0xFF38BDF8),
                visuals = visuals,
                settings = settings
            )

            is LiveActivityItem.RideDeliveryActivity -> ExpandedProgressContent(
                icon = Icons.Rounded.LocalShipping,
                title = activity.statusTitle,
                subtitle = "${activity.appName} • ${activity.stageLabel}",
                badge = activity.etaText,
                progress = activity.progressFraction,
                accent = Color(0xFFA78BFA),
                visuals = visuals,
                settings = settings
            )

            is LiveActivityItem.ExternalLiveActivity -> ExpandedProgressContent(
                icon = Icons.Rounded.FiberManualRecord,
                title = activity.title,
                subtitle = activity.subtitle,
                badge = activity.badgeText,
                progress = activity.progressFraction.takeIf { it >= 0f } ?: 0f,
                accent = Color(activity.accentColorArgb.toInt()),
                visuals = visuals,
                settings = settings
            )

            is LiveActivityItem.SystemEventActivity -> ExpandedProgressContent(
                icon = systemEventIcon(activity.eventType),
                title = activity.title,
                subtitle = activity.subtitle,
                badge = activity.valuePercent?.let { "$it%" }.orEmpty(),
                progress = (activity.valuePercent ?: 0) / 100f,
                accent = visuals.accentColor,
                visuals = visuals,
                settings = settings
            )
        }

        // Bottom collapse handle + quick jump to Tool-Hub
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Spacer(Modifier.width(42.dp))
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clickable { callbacks.onSwipeUp() }
                    .padding(vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .width(36.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(visuals.secondaryTextColor.copy(alpha = 0.45f))
                )
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(visuals.secondaryTextColor.copy(alpha = 0.16f))
                    .clickable { callbacks.onSelectHubTool(uiState.activeHubTool) }
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Icon(Icons.Rounded.Apps, null, tint = visuals.contentColor, modifier = Modifier.size(12.dp))
                Text("Hub", color = visuals.contentColor, fontSize = 10.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun ExpandedMediaContent(
    media: LiveActivityItem.MediaActivity,
    settings: IslandSettings,
    visuals: ResolvedIslandVisuals,
    onMediaCommand: (MediaCommand, Long) -> Unit,
    onVolumeChange: (Int) -> Unit
) {
    val accent = Color(media.accentColorArgb.toInt())
    var isScrubbing by remember(media.title) { mutableStateOf(false) }
    var scrubMs by remember(media.title) { mutableFloatStateOf(media.positionMs.toFloat()) }
    LaunchedEffect(media.positionMs, isScrubbing) {
        if (!isScrubbing) {
            scrubMs = media.positionMs.toFloat()
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            BytesThumbnail(
                bytes = media.albumArtBytes,
                fallbackIcon = Icons.Rounded.MusicNote,
                tint = accent,
                size = 50.dp,
                corner = 12.dp
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = media.title,
                    color = visuals.contentColor,
                    fontSize = (14f * settings.fontScale).sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = media.artist.ifBlank { media.appName },
                    color = visuals.secondaryTextColor,
                    fontSize = (12f * settings.fontScale).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            AudioVisualizerBars(isPlaying = media.isPlaying, tint = accent, maxHeight = 20.dp)
        }

        Spacer(Modifier.height(6.dp))
        val dur = media.durationMs.coerceAtLeast(1L)
        val displayPos = if (isScrubbing) scrubMs.toLong() else media.positionMs.coerceIn(0L, dur)
        Slider(
            value = displayPos.toFloat(),
            onValueChange = {
                isScrubbing = true
                scrubMs = it
            },
            onValueChangeFinished = {
                onMediaCommand(MediaCommand.SEEK, scrubMs.toLong())
                isScrubbing = false
            },
            valueRange = 0f..dur.toFloat(),
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = visuals.secondaryTextColor.copy(alpha = 0.25f)
            ),
            modifier = Modifier.height(24.dp)
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                text = Formatters.formatDuration(displayPos, settings.useBanglaNumerals),
                color = visuals.secondaryTextColor,
                fontSize = 10.sp
            )
            Text(
                text = Formatters.formatDuration(media.durationMs, settings.useBanglaNumerals),
                color = visuals.secondaryTextColor,
                fontSize = 10.sp
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(
                onClick = { onMediaCommand(MediaCommand.SHUFFLE_TOGGLE, 0L) },
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shuffle,
                    contentDescription = null,
                    tint = if (media.shuffleEnabled) accent else visuals.secondaryTextColor,
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(onClick = { onMediaCommand(MediaCommand.PREVIOUS, 0L) }) {
                Icon(
                    imageVector = Icons.Rounded.SkipPrevious,
                    contentDescription = null,
                    tint = visuals.contentColor,
                    modifier = Modifier.size(28.dp)
                )
            }
            IconButton(
                onClick = { onMediaCommand(MediaCommand.PLAY_PAUSE, 0L) },
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.24f))
            ) {
                Icon(
                    imageVector = if (media.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = visuals.contentColor,
                    modifier = Modifier.size(26.dp)
                )
            }
            IconButton(onClick = { onMediaCommand(MediaCommand.NEXT, 0L) }) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = null,
                    tint = visuals.contentColor,
                    modifier = Modifier.size(28.dp)
                )
            }
            IconButton(
                onClick = { onMediaCommand(MediaCommand.REPEAT_TOGGLE, 0L) },
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = if (media.repeatMode == 1) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                    contentDescription = null,
                    tint = if (media.repeatMode > 0) accent else visuals.secondaryTextColor,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        // Output device switcher + inline volume
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(visuals.secondaryTextColor.copy(alpha = 0.14f))
                    .clickable { onMediaCommand(MediaCommand.OPEN_OUTPUT_SWITCHER, 0L) }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Headphones,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = media.outputDeviceName,
                    color = visuals.contentColor,
                    fontSize = 10.sp,
                    maxLines = 1
                )
            }
            Spacer(Modifier.width(10.dp))
            Icon(
                imageVector = Icons.Rounded.VolumeUp,
                contentDescription = null,
                tint = visuals.secondaryTextColor,
                modifier = Modifier.size(14.dp)
            )
            var isVolDragging by remember(media.title) { mutableStateOf(false) }
            var volSlider by remember(media.title) { mutableFloatStateOf(media.volumeLevel.toFloat()) }
            LaunchedEffect(media.volumeLevel, isVolDragging) {
                if (!isVolDragging) volSlider = media.volumeLevel.toFloat()
            }
            Slider(
                value = volSlider.coerceIn(0f, media.maxVolume.coerceAtLeast(1).toFloat()),
                onValueChange = { v ->
                    isVolDragging = true
                    volSlider = v
                    onVolumeChange(v.toInt())
                },
                onValueChangeFinished = {
                    onVolumeChange(volSlider.toInt())
                    isVolDragging = false
                },
                valueRange = 0f..media.maxVolume.coerceAtLeast(1).toFloat(),
                colors = SliderDefaults.colors(
                    thumbColor = visuals.contentColor,
                    activeTrackColor = accent
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(22.dp)
            )
        }
    }
}

@Composable
private fun ExpandedCallContent(
    call: LiveActivityItem.CallActivity,
    settings: IslandSettings,
    visuals: ResolvedIslandVisuals,
    onCallCommand: (CallCommand) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            BytesThumbnail(
                bytes = call.photoBytes,
                fallbackIcon = Icons.Rounded.Call,
                tint = Color(0xFF22C55E),
                size = 48.dp,
                corner = 24.dp
            )
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    text = call.callerNumber.ifBlank {
                        if (call.isIncoming) "mobile" else "Ongoing Call"
                    },
                    color = visuals.secondaryTextColor,
                    fontSize = (11.5f * settings.fontScale).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = call.callerName,
                    color = visuals.contentColor,
                    fontSize = (15.5f * settings.fontScale).sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            IconButton(
                onClick = { onCallCommand(CallCommand.DECLINE) },
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFEF4444))
            ) {
                Icon(
                    imageVector = Icons.Rounded.CallEnd,
                    contentDescription = stringResource(R.string.decline_call),
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
            if (call.isIncoming) {
                IconButton(
                    onClick = { onCallCommand(CallCommand.ANSWER) },
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF22C55E))
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Call,
                        contentDescription = stringResource(R.string.answer_call),
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ExpandedChargingContent(
    charging: LiveActivityItem.ChargingActivity,
    settings: IslandSettings,
    visuals: ResolvedIslandVisuals
) {
    val style = settings.chargingAnimationStyle
    val accent = chargingStyleAccentColor(style, charging.isFastCharging)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (style.isFullPillStyle) {
                IridescentGlassChargingCapsule(
                    batteryPercent = charging.batteryPercent,
                    cornerRadius = 22.dp,
                    outerGlowPadding = 5.dp,
                    useBanglaNumerals = settings.useBanglaNumerals,
                    reducedMotion = settings.reducedMotion,
                    showCenterPercent = true,
                    modifier = Modifier.size(width = 122.dp, height = 52.dp)
                )
            } else if (style != ChargingAnimationStyle.CLASSIC_BOLT) {
                ChargingAnimationOrb(
                    style = style,
                    batteryPercent = charging.batteryPercent,
                    isFastCharging = charging.isFastCharging,
                    size = 62.dp,
                    useBanglaNumerals = settings.useBanglaNumerals,
                    reducedMotion = settings.reducedMotion,
                    showPercentText = true
                )
            } else {
                Box(contentAlignment = Alignment.Center) {
                    ChargingRingBadge(
                        batteryPercent = charging.batteryPercent,
                        isFastCharging = charging.isFastCharging,
                        size = 52.dp
                    )
                    Text(
                        text = Formatters.toBanglaNumeralsIfNeeded("${charging.batteryPercent}%", settings.useBanglaNumerals),
                        color = visuals.contentColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    text = if (charging.isFastCharging) stringResource(R.string.fast_charging_label)
                    else stringResource(R.string.charging_label),
                    color = visuals.contentColor,
                    fontSize = (15f * settings.fontScale).sp,
                    fontWeight = FontWeight.Bold
                )
                val details = listOfNotNull(
                    charging.wattageHint.takeIf { it.isNotBlank() },
                    "${charging.temperatureC}°C".takeIf { charging.temperatureC > 0f }
                ).joinToString(" • ")
                if (details.isNotBlank()) {
                    Text(
                        text = details,
                        color = visuals.secondaryTextColor,
                        fontSize = (12f * settings.fontScale).sp
                    )
                }
            }
        }
        Icon(
            imageVector = Icons.Rounded.Bolt,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(30.dp)
        )
    }
}

@Composable
private fun ExpandedTimerContent(
    timer: LiveActivityItem.TimerActivity,
    settings: IslandSettings,
    visuals: ResolvedIslandVisuals,
    onTogglePause: () -> Unit,
    onStop: () -> Unit
) {
    val ms = if (timer.isStopwatch) timer.elapsedMs else timer.remainingMs
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = timer.title,
                    color = visuals.secondaryTextColor,
                    fontSize = 12.sp
                )
                Text(
                    text = Formatters.formatDuration(ms, settings.useBanglaNumerals),
                    color = Color(0xFFFBBF24),
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconButton(
                    onClick = onTogglePause,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFF59E0B).copy(alpha = 0.25f))
                ) {
                    Icon(
                        imageVector = if (timer.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        contentDescription = null,
                        tint = Color(0xFFFBBF24)
                    )
                }
                IconButton(
                    onClick = onStop,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFEF4444).copy(alpha = 0.25f))
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = null,
                        tint = Color(0xFFF87171)
                    )
                }
            }
        }
        if (!timer.isStopwatch && timer.totalMs > 0L) {
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { (timer.remainingMs.toFloat() / timer.totalMs.toFloat()).coerceIn(0f, 1f) },
                color = Color(0xFFFBBF24),
                trackColor = visuals.secondaryTextColor.copy(alpha = 0.2f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(CircleShape)
            )
        }
    }
}

@Composable
private fun ExpandedProgressContent(
    icon: ImageVector,
    title: String,
    subtitle: String,
    badge: String,
    progress: Float,
    accent: Color,
    visuals: ResolvedIslandVisuals,
    settings: IslandSettings
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(imageVector = icon, contentDescription = null, tint = accent)
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = visuals.contentColor,
                    fontSize = (14f * settings.fontScale).sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    color = visuals.secondaryTextColor,
                    fontSize = (12f * settings.fontScale).sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (badge.isNotBlank()) {
                Text(
                    text = badge,
                    color = accent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        if (progress > 0f) {
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                color = accent,
                trackColor = visuals.secondaryTextColor.copy(alpha = 0.2f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape)
            )
        }
    }
}

@Composable
private fun QuickControlsCard(
    uiState: IslandUiState,
    visuals: ResolvedIslandVisuals,
    callbacks: IslandCallbacks
) {
    val qc = uiState.quickControls
    val settings = uiState.settings
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.quick_controls_title),
                color = visuals.contentColor,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "${qc.batteryPercent}% • ${qc.batteryTempC}°C",
                color = visuals.secondaryTextColor,
                fontSize = 11.sp
            )
        }

        // Row 1 of Quick Toggles
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            QuickTile(
                icon = Icons.Rounded.Wifi,
                label = "Wi-Fi",
                active = qc.wifiEnabled,
                visuals = visuals,
                onClick = { callbacks.onQuickToggle(QuickToggleCommand.WIFI, 0) }
            )
            QuickTile(
                icon = Icons.Rounded.Bluetooth,
                label = "BT",
                active = qc.bluetoothEnabled,
                visuals = visuals,
                onClick = { callbacks.onQuickToggle(QuickToggleCommand.BLUETOOTH, 0) }
            )
            QuickTile(
                icon = Icons.Rounded.WifiTethering,
                label = "Hotspot",
                active = qc.hotspotEnabled,
                visuals = visuals,
                onClick = { callbacks.onQuickToggle(QuickToggleCommand.HOTSPOT, 0) }
            )
            QuickTile(
                icon = Icons.Rounded.FlashlightOn,
                label = "Torch",
                active = qc.flashlightOn,
                visuals = visuals,
                onClick = { callbacks.onQuickToggle(QuickToggleCommand.FLASHLIGHT, 0) }
            )
        }

        // Row 2 of Quick Toggles
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            val ringerIcon = when (qc.ringerMode) {
                AudioManager.RINGER_MODE_SILENT -> Icons.Rounded.NotificationsOff
                AudioManager.RINGER_MODE_VIBRATE -> Icons.Rounded.Vibration
                else -> Icons.Rounded.Notifications
            }
            val ringerLabel = when (qc.ringerMode) {
                AudioManager.RINGER_MODE_SILENT -> "Silent"
                AudioManager.RINGER_MODE_VIBRATE -> "Vibrate"
                else -> "Ring"
            }
            QuickTile(
                icon = ringerIcon,
                label = ringerLabel,
                active = qc.ringerMode != AudioManager.RINGER_MODE_NORMAL,
                visuals = visuals,
                onClick = { callbacks.onQuickToggle(QuickToggleCommand.RINGER_CYCLE, 0) }
            )
            QuickTile(
                icon = Icons.Rounded.DoNotDisturbOn,
                label = "DND",
                active = qc.dndEnabled,
                visuals = visuals,
                onClick = { callbacks.onQuickToggle(QuickToggleCommand.DND_TOGGLE, 0) }
            )
            QuickTile(
                icon = if (qc.autoRotateEnabled) Icons.Rounded.ScreenRotation else Icons.Rounded.ScreenLockRotation,
                label = if (qc.autoRotateEnabled) "Rotate" else "Locked",
                active = qc.autoRotateEnabled,
                visuals = visuals,
                onClick = { callbacks.onQuickToggle(QuickToggleCommand.AUTO_ROTATE, 0) }
            )
            QuickTile(
                icon = Icons.Rounded.AirplanemodeActive,
                label = "Flight",
                active = qc.airplaneModeOn,
                visuals = visuals,
                onClick = { callbacks.onQuickToggle(QuickToggleCommand.AIRPLANE_PANEL, 0) }
            )
        }

        // Mini Timer + Stopwatch + App Shortcut row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            QuickChip("1m Timer", Icons.Rounded.Timer, visuals) {
                callbacks.onStartTimer("1m Timer", 60)
                callbacks.onSwipeUp()
            }
            QuickChip("5m Timer", Icons.Rounded.Timer, visuals) {
                callbacks.onStartTimer("5m Timer", 300)
                callbacks.onSwipeUp()
            }
            QuickChip("Stopwatch", Icons.Rounded.Alarm, visuals) {
                callbacks.onStartStopwatch()
                callbacks.onSwipeUp()
            }
            if (settings.quickShortcutPackage.isNotBlank()) {
                QuickChip("Shortcut", Icons.Rounded.Apps, visuals) {
                    callbacks.onLaunchApp(settings.quickShortcutPackage)
                }
            }
        }

        // Brightness & Volume sliders
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Icon(
                imageVector = Icons.Rounded.Brightness6,
                contentDescription = null,
                tint = visuals.accentColor,
                modifier = Modifier.size(16.dp)
            )
            Slider(
                value = qc.brightnessPercent.toFloat(),
                onValueChange = { callbacks.onQuickToggle(QuickToggleCommand.BRIGHTNESS_PERCENT, it.toInt()) },
                valueRange = 5f..100f,
                colors = SliderDefaults.colors(thumbColor = visuals.accentColor, activeTrackColor = visuals.accentColor),
                modifier = Modifier
                    .weight(1f)
                    .height(22.dp)
            )
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Rounded.VolumeUp,
                contentDescription = null,
                tint = visuals.accentColor,
                modifier = Modifier.size(16.dp)
            )
            Slider(
                value = qc.mediaVolume.toFloat(),
                onValueChange = { callbacks.onQuickToggle(QuickToggleCommand.MEDIA_VOLUME, it.toInt()) },
                valueRange = 0f..qc.maxMediaVolume.coerceAtLeast(1).toFloat(),
                colors = SliderDefaults.colors(thumbColor = visuals.accentColor, activeTrackColor = visuals.accentColor),
                modifier = Modifier
                    .weight(1f)
                    .height(22.dp)
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { callbacks.onSwipeUp() },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .width(36.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(visuals.secondaryTextColor.copy(alpha = 0.45f))
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NotificationCenterCard(
    uiState: IslandUiState,
    visuals: ResolvedIslandVisuals,
    callbacks: IslandCallbacks
) {
    val notifications = uiState.notifications
    val settings = uiState.settings
    val grouped = remember(notifications) {
        notifications.groupBy { it.appName }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${stringResource(R.string.notif_center_title)} (${notifications.size})",
                color = visuals.contentColor,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (notifications.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(visuals.secondaryTextColor.copy(alpha = 0.16f))
                            .clickable { callbacks.onClearAllNotifications() }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteSweep,
                            contentDescription = null,
                            tint = visuals.contentColor,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.clear_all),
                            color = visuals.contentColor,
                            fontSize = 11.sp
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                }
                IconButton(onClick = { callbacks.onSwipeUp() }, modifier = Modifier.size(28.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = null,
                        tint = visuals.secondaryTextColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        if (notifications.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.no_notifications),
                    color = visuals.secondaryTextColor,
                    fontSize = 12.sp
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 4.dp)
            ) {
                grouped.forEach { (appName, itemsList) ->
                    item(key = "hdr_$appName") {
                        Text(
                            text = appName,
                            color = visuals.accentColor,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(start = 4.dp)
                        )
                    }
                    items(itemsList, key = { it.key }) { item ->
                        val dismissState = rememberSwipeToDismissBoxState(
                            confirmValueChange = { value ->
                                if (value == SwipeToDismissBoxValue.StartToEnd ||
                                    value == SwipeToDismissBoxValue.EndToStart
                                ) {
                                    callbacks.onDismissNotification(item.key)
                                    true
                                } else {
                                    false
                                }
                            }
                        )
                        SwipeToDismissBox(
                            state = dismissState,
                            backgroundContent = {},
                            content = {
                                NotificationCenterRow(
                                    item = item,
                                    isReplying = uiState.replyInputTargetKey == item.key,
                                    settings = settings,
                                    visuals = visuals,
                                    onOpen = { callbacks.onOpenNotification(item.key) },
                                    onCopyOtp = callbacks.onCopyOtp,
                                    onStartReply = { callbacks.onSetReplyTarget(item.key) },
                                    onSendReply = { msg -> callbacks.onSendInlineReply(item.key, msg) },
                                    onCancelReply = { callbacks.onSetReplyTarget(null) }
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NotificationCenterRow(
    item: IslandNotification,
    isReplying: Boolean,
    settings: IslandSettings,
    visuals: ResolvedIslandVisuals,
    onOpen: () -> Unit,
    onCopyOtp: (String) -> Unit,
    onStartReply: () -> Unit,
    onSendReply: (String) -> Unit,
    onCancelReply: () -> Unit
) {
    var draft by remember(item.key) { mutableStateOf("") }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(visuals.secondaryTextColor.copy(alpha = 0.12f))
            .clickable(onClick = onOpen)
            .padding(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BytesThumbnail(
                bytes = item.largeIconBytes ?: item.appIconBytes,
                fallbackIcon = Icons.Rounded.Notifications,
                tint = visuals.accentColor,
                size = 30.dp,
                corner = 8.dp
            )
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (item.hideContent) item.appName else item.title,
                    color = visuals.contentColor,
                    fontSize = (12.5f * settings.fontScale).sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (item.hideContent) "Content hidden" else item.text,
                    color = visuals.secondaryTextColor,
                    fontSize = (11f * settings.fontScale).sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!item.hideContent && !item.otpCode.isNullOrBlank()) {
                Spacer(Modifier.width(6.dp))
                Text(
                    text = item.otpCode,
                    color = visuals.accentColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(visuals.accentColor.copy(alpha = 0.18f))
                        .clickable { onCopyOtp(item.otpCode) }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            } else if (item.hasReplyAction && !isReplying) {
                IconButton(onClick = onStartReply, modifier = Modifier.size(28.dp)) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = null,
                        tint = visuals.accentColor,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        if (isReplying) {
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                settings.quickReplyTemplates.forEach { tpl ->
                    Text(
                        text = tpl,
                        color = visuals.contentColor,
                        fontSize = 10.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(visuals.accentColor.copy(alpha = 0.2f))
                            .clickable { onSendReply(tpl) }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.Black.copy(alpha = 0.28f))
                        .padding(horizontal = 10.dp, vertical = 7.dp)
                ) {
                    if (draft.isEmpty()) {
                        Text(
                            text = stringResource(R.string.reply_hint),
                            color = visuals.secondaryTextColor,
                            fontSize = 12.sp
                        )
                    }
                    BasicTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        singleLine = true,
                        textStyle = TextStyle(color = visuals.contentColor, fontSize = 12.sp),
                        cursorBrush = SolidColor(visuals.accentColor),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                IconButton(onClick = { onSendReply(draft) }, modifier = Modifier.size(30.dp)) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = null,
                        tint = visuals.accentColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = onCancelReply, modifier = Modifier.size(28.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = null,
                        tint = visuals.secondaryTextColor,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickTile(
    icon: ImageVector,
    label: String,
    active: Boolean,
    visuals: ResolvedIslandVisuals,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(68.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (active) visuals.accentColor.copy(alpha = 0.24f)
                else visuals.secondaryTextColor.copy(alpha = 0.14f)
            )
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) visuals.accentColor else visuals.contentColor,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            color = visuals.contentColor,
            fontSize = 10.sp,
            maxLines = 1
        )
    }
}

@Composable
private fun QuickChip(
    label: String,
    icon: ImageVector,
    visuals: ResolvedIslandVisuals,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(visuals.secondaryTextColor.copy(alpha = 0.14f))
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = visuals.accentColor, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(4.dp))
        Text(label, color = visuals.contentColor, fontSize = 10.5.sp, maxLines = 1)
    }
}

@Composable
private fun BytesThumbnail(
    bytes: ByteArray?,
    fallbackIcon: ImageVector,
    tint: Color,
    size: Dp,
    corner: Dp
) {
    val bitmap = remember(bytes) {
        bytes?.let { runCatching { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }.getOrNull() }
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(corner))
        )
    } else {
        Box(
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(corner))
                .background(tint.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = fallbackIcon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(size * 0.56f)
            )
        }
    }
}

private fun systemEventIcon(type: SystemEventType): ImageVector = when (type) {
    SystemEventType.BLUETOOTH_CONNECTED -> Icons.Rounded.Bluetooth
    SystemEventType.WIFI_CONNECTED -> Icons.Rounded.Wifi
    SystemEventType.SCREEN_RECORDING -> Icons.Rounded.FiberManualRecord
    SystemEventType.HOTSPOT -> Icons.Rounded.WifiTethering
    SystemEventType.RINGER_MODE -> Icons.Rounded.Vibration
    SystemEventType.VOLUME_CHANGE -> Icons.Rounded.VolumeUp
    SystemEventType.DND_TOGGLE -> Icons.Rounded.DoNotDisturbOn
    SystemEventType.AIRPLANE_MODE -> Icons.Rounded.AirplanemodeActive
    SystemEventType.FLASHLIGHT -> Icons.Rounded.FlashlightOn
    SystemEventType.ROTATION_LOCK -> Icons.Rounded.ScreenLockRotation
    SystemEventType.LOW_BATTERY -> Icons.Rounded.BatteryChargingFull
    SystemEventType.ALARM -> Icons.Rounded.Alarm
}

internal fun triggerHaptic(context: Context, settings: IslandSettings, heavy: Boolean = false) {
    if (!settings.hapticEnabled) return
    val duration = if (heavy) 24L else 12L
    val amp = ((settings.hapticStrength.coerceIn(0.1f, 1f)) * 200f).toInt().coerceIn(20, 255)
    runCatching {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        } ?: return
        vibrator.vibrate(VibrationEffect.createOneShot(duration, amp))
    }
}

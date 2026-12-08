package com.island.dynamic.overlay

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.island.dynamic.core.util.Formatters
import com.island.dynamic.domain.model.IslandScreenEdge
import com.island.dynamic.domain.model.IslandSettings
import com.island.dynamic.domain.model.SimSignalInfo
import com.island.dynamic.domain.model.StatusBarBgMode
import com.island.dynamic.domain.model.StatusBarUiState

/**
 * Custom full-width status bar overlay displaying ONLY:
 * - Left: Current time (12h/24h)
 * - Right: 3 iOS-style items — SIM Signal bars, Wi-Fi icon, and Themed Battery indicator.
 *
 * When [isIslandWide] is true (e.g. incoming call, notification banner, or expanded island spanning
 * both corners), the left clock and right status icons smoothly minimize/fade away so the expanded
 * Dynamic Island cleanly takes both top corners.
 */
@Composable
fun StatusBarOverlayContent(
    statusBar: StatusBarUiState,
    settings: IslandSettings,
    barHeightDp: Dp,
    isIslandWide: Boolean = false,
    islandLeftDp: Float = -1f,
    islandRightDp: Float = -1f,
    screenWidthDp: Float = 0f,
    modifier: Modifier = Modifier
) {
    val hideForLandscapeKbd = settings.autoHideLandscapeKeyboard && statusBar.isLandscape && statusBar.isKeyboardOpen
    val hideForFullscreen = settings.autoHideFullscreen && statusBar.isFullscreenApp
    val hideOnLockScreen = statusBar.isDeviceLocked && !settings.showOnLockScreen
    val visible = settings.serviceEnabled &&
        settings.statusBarEnabled &&
        statusBar.isScreenOn &&
        !hideForFullscreen &&
        !hideForLandscapeKbd &&
        !hideOnLockScreen

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(180)),
        exit = fadeOut(tween(180)),
        modifier = modifier
    ) {
        val targetBgColor = when (settings.statusBarBgMode) {
            StatusBarBgMode.AUTO -> {
                if (settings.advancedIconBlacklistEnabled) {
                    Color.Transparent
                } else {
                    Color(statusBar.matchedBgColorArgb.toInt())
                }
            }
            StatusBarBgMode.TRANSPARENT -> Color.Transparent
            StatusBarBgMode.BLACK -> Color.Black
            StatusBarBgMode.WHITE -> Color.White
            StatusBarBgMode.CUSTOM -> Color(settings.statusBarCustomColorArgb.toInt())
        }

        val targetFgColor = when (settings.statusBarBgMode) {
            StatusBarBgMode.BLACK -> Color.White
            StatusBarBgMode.WHITE -> Color(0xFF0F172A)
            StatusBarBgMode.CUSTOM -> {
                if (targetBgColor.luminance() > 0.52f) Color(0xFF0F172A) else Color.White
            }
            StatusBarBgMode.TRANSPARENT, StatusBarBgMode.AUTO -> {
                if (statusBar.autoDarkBackground) Color.White else Color(0xFF0F172A)
            }
        }

        val bgColor by animateColorAsState(
            targetValue = targetBgColor,
            animationSpec = tween(durationMillis = 220),
            label = "sb_bg"
        )
        val fgColor by animateColorAsState(
            targetValue = targetFgColor,
            animationSpec = tween(durationMillis = 220),
            label = "sb_fg"
        )

        val checkOverlap = settings.islandScreenEdge == IslandScreenEdge.TOP &&
            islandLeftDp >= 0f && islandRightDp > islandLeftDp && screenWidthDp > 0f
        val hideClock = isIslandWide || (checkOverlap && islandLeftDp < 72f)
        val hideNetSpeed = isIslandWide || hideClock || (checkOverlap && islandLeftDp < 120f)
        val hideBattery = isIslandWide || (checkOverlap && islandRightDp > (screenWidthDp - 60f))
        val hideWifi = isIslandWide || hideBattery || (checkOverlap && islandRightDp > (screenWidthDp - 92f))
        val hideSim = isIslandWide || hideWifi || (checkOverlap && islandRightDp > (screenWidthDp - 140f))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(barHeightDp)
                .background(bgColor)
                .padding(horizontal = 18.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // LEFT SIDE: Time + live DL/UL speed slightly to its right (hides/minimizes automatically wherever island occupies)
            AnimatedVisibility(
                visible = !hideClock,
                enter = fadeIn(tween(200)) + scaleIn(initialScale = 0.72f, animationSpec = tween(200)),
                exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.72f, animationSpec = tween(150))
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = statusBar.formattedTime,
                        color = fgColor,
                        fontSize = (13.5f * settings.fontScale).sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                    AnimatedVisibility(
                        visible = settings.showNetworkSpeed && !hideNetSpeed,
                        enter = fadeIn(tween(160)),
                        exit = fadeOut(tween(130))
                    ) {
                        NetworkSpeedGroup(
                            downloadBps = statusBar.downloadBytesPerSec,
                            uploadBps = statusBar.uploadBytesPerSec,
                            useBanglaNumerals = settings.useBanglaNumerals,
                            fontScale = settings.fontScale,
                            fgColor = fgColor
                        )
                    }
                }
            }

            // RIGHT SIDE: 3 items (SIM signal, Wi-Fi, Battery) — collapses progressively if Dynamic Island covers any slot
            AnimatedVisibility(
                visible = !hideBattery,
                enter = fadeIn(tween(200)) + scaleIn(initialScale = 0.72f, animationSpec = tween(200)),
                exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.72f, animationSpec = tween(150))
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AnimatedVisibility(
                        visible = settings.showSimIcon && statusBar.simSlots.isNotEmpty() && !hideSim,
                        enter = fadeIn(tween(160)),
                        exit = fadeOut(tween(130))
                    ) {
                        DualSimSignalGroup(slots = statusBar.simSlots, color = fgColor)
                    }

                    AnimatedVisibility(
                        visible = settings.showWifiIcon && statusBar.wifiConnected && !hideWifi,
                        enter = fadeIn(tween(160)),
                        exit = fadeOut(tween(130))
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Wifi,
                            contentDescription = null,
                            tint = fgColor.copy(alpha = (0.48f + statusBar.wifiLevel * 0.13f).coerceIn(0.48f, 1f)),
                            modifier = Modifier.size(15.dp)
                        )
                    }

                    if (settings.showBatteryIcon || settings.showBatteryPercent) {
                        ThemedBatteryIndicator(
                            style = settings.batteryIconStyle,
                            batteryPercent = statusBar.batteryPercent,
                            isCharging = statusBar.isCharging,
                            isFastCharging = statusBar.isFastCharging,
                            showPercent = settings.showBatteryPercent,
                            showIcon = settings.showBatteryIcon,
                            useBanglaNumerals = settings.useBanglaNumerals,
                            fgColor = fgColor,
                            fontScale = settings.fontScale
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NetworkSpeedGroup(
    downloadBps: Long,
    uploadBps: Long,
    useBanglaNumerals: Boolean,
    fontScale: Float,
    fgColor: Color
) {
    val scale = fontScale.coerceIn(0.85f, 1.2f)
    val speedColor = fgColor.copy(alpha = if (downloadBps > 0L || uploadBps > 0L) 0.92f else 0.65f)
    Column(
        verticalArrangement = Arrangement.spacedBy(0.dp),
        horizontalAlignment = Alignment.Start
    ) {
        Text(
            text = "↓${Formatters.formatNetworkSpeed(downloadBps, useBanglaNumerals)}",
            color = speedColor,
            fontSize = (7.8f * scale).sp,
            lineHeight = (8.6f * scale).sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
        Text(
            text = "↑${Formatters.formatNetworkSpeed(uploadBps, useBanglaNumerals)}",
            color = speedColor,
            fontSize = (7.8f * scale).sp,
            lineHeight = (8.6f * scale).sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
private fun DualSimSignalGroup(
    slots: List<SimSignalInfo>,
    color: Color
) {
    Row(
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        slots.take(2).forEach { sim ->
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(1.5.dp)
            ) {
                for (bar in 1..4) {
                    val active = bar <= sim.level
                    Box(
                        modifier = Modifier
                            .width(2.3.dp)
                            .height((3.5f + bar * 2.1f).dp)
                            .clip(RoundedCornerShape(1.2.dp))
                            .background(if (active) color else color.copy(alpha = 0.25f))
                    )
                }
            }
        }
    }
}

package com.island.dynamic.ui.wizard

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.island.dynamic.domain.model.ClosedIslandStyle
import com.island.dynamic.domain.model.DelaySpeed
import com.island.dynamic.domain.model.HubToolId
import com.island.dynamic.domain.model.IslandOpenBehavior
import com.island.dynamic.domain.model.IslandOpenDestination
import com.island.dynamic.domain.model.IslandScreenEdge
import com.island.dynamic.domain.model.IslandSettings
import com.island.dynamic.domain.model.WizardPreset
import com.island.dynamic.tools.hub.ToolHubManager
import com.island.dynamic.ui.hub.CrestCard
import com.island.dynamic.ui.hub.CrestChip
import com.island.dynamic.ui.hub.CrestIosSwitch
import com.island.dynamic.ui.hub.CrestPrimaryButton
import com.island.dynamic.ui.hub.CrestTokens
import com.island.dynamic.ui.hub.hasRuntimePermission
import com.island.dynamic.ui.hub.toolIconFor
import com.island.dynamic.ui.state.PermissionHealth
import com.island.dynamic.ui.state.PermissionHelper
import kotlinx.coroutines.launch

/**
 * Crest-inspired 5-page First-Run Setup Wizard.
 * Preserves existing camera-cutout & telemetry-off defaults cleanly.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FirstRunWizardScreen(
    hub: ToolHubManager,
    settings: IslandSettings,
    permissionHealth: PermissionHealth,
    onRefreshPermissions: () -> Unit,
    onFinish: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var page by remember { mutableIntStateOf(0) } // 0..4

    val hasRegistry = LocalActivityResultRegistryOwner.current != null
    val runtimePermLauncher = if (hasRegistry) {
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            onRefreshPermissions()
        }
    } else null

    val updateSettings: ((IslandSettings) -> IslandSettings) -> Unit = { fn ->
        scope.launch { hub.settingsRepository.update(fn) }
    }

    val completeWizard = {
        scope.launch {
            hub.settingsRepository.update {
                it.copy(hubSetupCompleted = true, onboardingCompleted = true)
            }
            onFinish()
        }
        Unit
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CrestTokens.BgBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 14.dp)
    ) {
        // Header + Skip + Page Indicator Dots
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Crest Hub Setup (${page + 1}/5)",
                color = CrestTokens.TextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(5) { idx ->
                    Box(
                        modifier = Modifier
                            .size(width = if (idx == page) 18.dp else 7.dp, height = 7.dp)
                            .clip(CircleShape)
                            .background(if (idx == page) CrestTokens.ActivePillBg else CrestTokens.BorderDark)
                    )
                }
            }
            TextButton(onClick = completeWizard) {
                Text("Skip", color = CrestTokens.TextSecondary, fontSize = 12.5.sp)
            }
        }

        Spacer(Modifier.height(10.dp))

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            AnimatedContent(targetState = page, label = "wizard_page") { p ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    when (p) {
                        0 -> {
                            // Page 1: What should the island show? Presets + All Tools Chips
                            Text("What should the island show?", color = CrestTokens.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                            Text("Pick a preset or toggle any tool below. You can change all of it later in Settings.", color = CrestTokens.TextSecondary, fontSize = 13.sp)

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                WizardPreset.entries.forEach { preset ->
                                    CrestChip(
                                        label = preset.label,
                                        selected = settings.selectedPreset == preset,
                                        onClick = {
                                            updateSettings {
                                                it.copy(
                                                    selectedPreset = preset,
                                                    enabledToolsOrder = preset.toolsForPreset()
                                                )
                                            }
                                        }
                                    )
                                }
                            }

                            CrestCard {
                                Text("Enabled Tools (${settings.enabledToolsOrder.size}/${HubToolId.entries.size})", color = CrestTokens.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(8.dp))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    HubToolId.entries.forEach { tool ->
                                        val on = tool in settings.enabledToolsOrder
                                        CrestChip(
                                            label = tool.displayTitle,
                                            selected = on,
                                            leadingIcon = toolIconFor(tool),
                                            onClick = { hub.toggleToolEnabled(tool) }
                                        )
                                    }
                                }
                            }

                            Text(
                                "Privacy-first: zero telemetry by default. Anonymous stats are OFF.",
                                color = CrestTokens.TextMuted,
                                fontSize = 11.sp
                            )
                        }

                        1 -> {
                            // Page 2: Closed look & Screen edge + Live Preview
                            Text("Closed look & edge", color = CrestTokens.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                            Text("Choose how the idle island sits when collapsed.", color = CrestTokens.TextSecondary, fontSize = 13.sp)

                            // Live Mock Phone Frame Preview
                            CrestCard {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(140.dp)
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(CrestTokens.CardElevated)
                                        .border(2.dp, CrestTokens.BorderDark, RoundedCornerShape(18.dp))
                                        .padding(10.dp)
                                ) {
                                    val align = when (settings.islandScreenEdge) {
                                        IslandScreenEdge.TOP -> Alignment.TopCenter
                                        IslandScreenEdge.BOTTOM -> Alignment.BottomCenter
                                        IslandScreenEdge.LEFT -> Alignment.CenterStart
                                        IslandScreenEdge.RIGHT -> Alignment.CenterEnd
                                    }
                                    val (w, h, r) = when (settings.closedIslandStyle) {
                                        ClosedIslandStyle.NOTCH -> Triple(130.dp, 26.dp, 12.dp)
                                        ClosedIslandStyle.CAPSULE -> Triple(104.dp, 26.dp, 999.dp)
                                        ClosedIslandStyle.LINE -> Triple(84.dp, 6.dp, 999.dp)
                                    }
                                    Box(
                                        modifier = Modifier
                                            .align(align)
                                            .size(width = w, height = h)
                                            .clip(RoundedCornerShape(r))
                                            .background(Color.Black)
                                    )
                                    Text(
                                        "Live Preview • ${settings.closedIslandStyle.name} / ${settings.islandScreenEdge.name}",
                                        color = CrestTokens.TextSecondary,
                                        fontSize = 11.sp,
                                        modifier = Modifier.align(Alignment.Center)
                                    )
                                }
                            }

                            Text("Closed style", color = CrestTokens.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ClosedIslandStyle.entries.forEach { st ->
                                    CrestChip(
                                        label = st.name.lowercase().replaceFirstChar { it.uppercase() },
                                        selected = settings.closedIslandStyle == st,
                                        onClick = { updateSettings { it.copy(closedIslandStyle = st) } }
                                    )
                                }
                            }

                            Text("Screen edge", color = CrestTokens.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                IslandScreenEdge.entries.forEach { edge ->
                                    CrestChip(
                                        label = edge.name.lowercase().replaceFirstChar { it.uppercase() },
                                        selected = settings.islandScreenEdge == edge,
                                        onClick = { updateSettings { it.copy(islandScreenEdge = edge) } }
                                    )
                                }
                            }
                        }

                        2 -> {
                            // Page 3: Behavior
                            Text("Behavior", color = CrestTokens.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                            Text("Customize how you open and auto-collapse the island.", color = CrestTokens.TextSecondary, fontSize = 13.sp)

                            CrestCard {
                                Text("Open Hub / Panel with", color = CrestTokens.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(
                                        IslandOpenBehavior.TAP to "Tap",
                                        IslandOpenBehavior.LONG_PRESS to "Long-press",
                                        IslandOpenBehavior.SWIPE_DOWN to "Swipe-down"
                                    ).forEach { (beh, label) ->
                                        CrestChip(label, settings.openGestureMode == beh, onClick = {
                                            updateSettings { it.copy(openGestureMode = beh) }
                                        })
                                    }
                                }
                            }

                            CrestCard {
                                Text("Default open view", color = CrestTokens.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    CrestChip("Live Activity", settings.opensOn == IslandOpenDestination.LIVE_ACTIVITY, onClick = {
                                        updateSettings { it.copy(opensOn = IslandOpenDestination.LIVE_ACTIVITY) }
                                    })
                                    CrestChip("Tool Hub", settings.opensOn == IslandOpenDestination.HUB, onClick = {
                                        updateSettings { it.copy(opensOn = IslandOpenDestination.HUB) }
                                    })
                                }
                                Spacer(Modifier.height(10.dp))
                                Text("Close delay", color = CrestTokens.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    DelaySpeed.entries.forEach { d ->
                                        CrestChip("${d.name.lowercase().replaceFirstChar { it.uppercase() }} (${d.collapseSeconds}s)", settings.closeDelay == d, onClick = {
                                            updateSettings { it.copy(closeDelay = d, autoCollapseSeconds = d.collapseSeconds) }
                                        })
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("Tap on island part opens its related tool", color = CrestTokens.TextPrimary, fontSize = 12.5.sp, modifier = Modifier.weight(1f))
                                    CrestIosSwitch(settings.tapPartOpensTool, onCheckedChange = { on -> updateSettings { it.copy(tapPartOpensTool = on) } })
                                }
                            }
                        }

                        3 -> {
                            // Page 4: Notifications & Live Notices
                            Text("Notifications", color = CrestTokens.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                            Text("Control how incoming alerts appear in your island.", color = CrestTokens.TextSecondary, fontSize = 13.sp)

                            CrestCard {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Live notices", color = CrestTokens.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                                        Text("Show OTP, messages & alerts inside island", color = CrestTokens.TextSecondary, fontSize = 11.sp)
                                    }
                                    CrestIosSwitch(settings.liveNoticesEnabled, onCheckedChange = { on -> updateSettings { it.copy(liveNoticesEnabled = on) } })
                                }
                                Spacer(Modifier.height(12.dp))
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Show system notifications in island", color = CrestTokens.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                                        Text("Forward app notifications from StatusBar", color = CrestTokens.TextSecondary, fontSize = 11.sp)
                                    }
                                    CrestIosSwitch(settings.showSystemNotifsInIsland, onCheckedChange = { on -> updateSettings { it.copy(showSystemNotifsInIsland = on) } })
                                }
                                Spacer(Modifier.height(12.dp))
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Hide original heads-up banners", color = CrestTokens.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                                        Text("Avoid duplicate popup banners (needs Accessibility)", color = CrestTokens.TextSecondary, fontSize = 11.sp)
                                    }
                                    CrestIosSwitch(settings.hideSystemHeadsUp, onCheckedChange = { on -> updateSettings { it.copy(hideSystemHeadsUp = on) } })
                                }
                            }
                        }

                        else -> {
                            // Page 5: Permissions Checklist
                            Text("Permissions checklist", color = CrestTokens.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                            Text("Enable core permissions for the overlay bar, then grant optional ones when needed.", color = CrestTokens.TextSecondary, fontSize = 13.sp)

                            val rows: List<Triple<String, Boolean, () -> Unit>> = listOf(
                                Triple("Draw over other apps (Overlay)", permissionHealth.overlayGranted) { PermissionHelper.openOverlaySettings(context) },
                                Triple("Accessibility Service (Status Bar & Gestures)", permissionHealth.accessibilityGranted) { PermissionHelper.openAccessibilitySettings(context) },
                                Triple("Notification Access (Live Notices & Media)", permissionHealth.notificationListenerGranted) { PermissionHelper.openNotificationListenerSettings(context) },
                                Triple("Modify System Settings (Brightness slider)", permissionHealth.writeSettingsGranted) { PermissionHelper.openWriteSettings(context) },
                                Triple("Do Not Disturb Access (Focus toggle)", permissionHealth.dndAccessGranted) { PermissionHelper.openDndAccessSettings(context) },
                                Triple("Battery Optimization Ignored", permissionHealth.batteryOptimizationIgnored) { PermissionHelper.openBatteryOptimizationSettings(context) },
                                Triple("Screen Time (Usage Access - Optional)", hub.screenTimeRepo.hasUsageStatsPermission()) {
                                    runCatching { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                                    Unit
                                },
                                Triple("Microphone (Voice Recorder)", hasRuntimePermission(context, Manifest.permission.RECORD_AUDIO)) {
                                    runtimePermLauncher?.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
                                    Unit
                                },
                                Triple("Camera (Mirror Tool)", hasRuntimePermission(context, Manifest.permission.CAMERA)) {
                                    runtimePermLauncher?.launch(arrayOf(Manifest.permission.CAMERA))
                                    Unit
                                },
                                Triple("Calendar (Upcoming Events)", hasRuntimePermission(context, Manifest.permission.READ_CALENDAR)) {
                                    runtimePermLauncher?.launch(arrayOf(Manifest.permission.READ_CALENDAR))
                                    Unit
                                }
                            )

                            rows.forEach { (title, granted, action) ->
                                CrestCard(padding = PaddingValues(10.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Icon(
                                            if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                            null,
                                            tint = if (granted) CrestTokens.ToggleGreen else CrestTokens.TextMuted,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(title, color = CrestTokens.TextPrimary, fontSize = 12.sp, modifier = Modifier.weight(1f))
                                        CrestChip(if (granted) "Granted" else "Grant", granted, onClick = action)
                                    }
                                }
                            }
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !permissionHealth.postNotificationsGranted) {
                                CrestChip("Allow App Notifications", false, onClick = {
                                    runtimePermLauncher?.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                                })
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Bottom Navigation: Previous | Next / Done
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (page > 0) {
                CrestPrimaryButton(
                    text = "Previous",
                    containerColor = CrestTokens.CardElevated,
                    contentColor = CrestTokens.TextPrimary,
                    onClick = { page-- },
                    modifier = Modifier.weight(1f)
                )
            }
            CrestPrimaryButton(
                text = if (page < 4) "Next" else "Done",
                onClick = {
                    if (page < 4) page++ else completeWizard()
                },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

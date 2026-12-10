package com.island.dynamic.ui.screens

import android.content.Intent
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import com.island.dynamic.domain.model.AiEffortLevel
import com.island.dynamic.domain.model.AiProviderType
import com.island.dynamic.domain.model.AppLanguage
import com.island.dynamic.domain.model.ClosedIslandStyle
import com.island.dynamic.domain.model.CrestColorPreset
import com.island.dynamic.domain.model.CrestVisualStyle
import com.island.dynamic.domain.model.DelaySpeed
import com.island.dynamic.domain.model.HubDockStyle
import com.island.dynamic.domain.model.HubIconStyle
import com.island.dynamic.domain.model.HubToolId
import com.island.dynamic.domain.model.IslandOpenBehavior
import com.island.dynamic.domain.model.IslandOpenDestination
import com.island.dynamic.domain.model.IslandProfile
import com.island.dynamic.domain.model.IslandScreenEdge
import com.island.dynamic.domain.model.IslandSettings
import com.island.dynamic.tools.hub.ToolHubManager
import com.island.dynamic.ui.hub.ClassicThemeSwatchTile
import com.island.dynamic.ui.hub.CrestCard
import com.island.dynamic.ui.hub.CrestChip
import com.island.dynamic.ui.hub.CrestInputField
import com.island.dynamic.ui.hub.CrestIosSwitch
import com.island.dynamic.ui.hub.CrestPrimaryButton
import com.island.dynamic.ui.hub.CrestTokens
import com.island.dynamic.ui.hub.DesignerThemeKitCard
import com.island.dynamic.ui.hub.GlassGlossinessControlCard
import com.island.dynamic.ui.hub.HubDockStyleLivePlayground
import com.island.dynamic.ui.hub.LocalCrestPalette
import com.island.dynamic.ui.hub.resolveCrestPalette
import kotlinx.coroutines.launch

enum class SettingsSectionId(val label: String) {
    GENERAL("General"),
    APPEARANCE("Appearance"),
    TOOLS("Tools"),
    TIMER("Timer & Water"),
    AI("AI"),
    CONNECTIONS("Connections"),
    THEMES_PROFILES("Themes & Profiles"),
    NOTICES("Notices"),
    PLUGINS("Plugins"),
    BACKUP("Backup & Reset"),
    ABOUT("About & Report Bug")
}

/**
 * Adaptive Crest-style Settings Hub:
 * - Two-pane sidebar on tablets (>= 700dp)
 * - Clean horizontal section bar + scrollable detail panel on phones
 */
@Composable
fun SettingsHubScreen(
    hub: ToolHubManager,
    settings: IslandSettings,
    crashLogs: String,
    onRunSetupAgain: () -> Unit,
    onOpenLegacyCustomize: () -> Unit,
    onExportJsonCopy: () -> Unit,
    onImportJson: (String) -> Unit,
    onResetAll: () -> Unit,
    onClearCrashLogs: () -> Unit
) {
    var selectedSection by remember { mutableStateOf(SettingsSectionId.GENERAL) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(CrestTokens.BgBlack)
    ) {
        val isTablet = maxWidth >= 700.dp
        if (isTablet) {
            Row(modifier = Modifier.fillMaxSize().padding(14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Column(
                    modifier = Modifier
                        .width(210.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(18.dp))
                        .background(CrestTokens.CardDark)
                        .padding(8.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("Settings", color = CrestTokens.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(8.dp))
                    SettingsSectionId.entries.forEach { sec ->
                        val active = selectedSection == sec
                        Text(
                            text = sec.label,
                            color = if (active) CrestTokens.ActivePillFg else CrestTokens.TextSecondary,
                            fontSize = 13.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) CrestTokens.ActivePillBg else Color.Transparent)
                                .clickable { selectedSection = sec }
                                .padding(horizontal = 10.dp, vertical = 9.dp)
                        )
                    }
                }
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    SettingsSectionDetail(
                        section = selectedSection,
                        hub = hub,
                        settings = settings,
                        crashLogs = crashLogs,
                        onRunSetupAgain = onRunSetupAgain,
                        onOpenLegacyCustomize = onOpenLegacyCustomize,
                        onExportJsonCopy = onExportJsonCopy,
                        onImportJson = onImportJson,
                        onResetAll = onResetAll,
                        onClearCrashLogs = onClearCrashLogs
                    )
                }
            }
        } else {
            Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
                Text("Settings", color = CrestTokens.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SettingsSectionId.entries.forEach { sec ->
                        CrestChip(sec.label, selectedSection == sec, onClick = { selectedSection = sec })
                    }
                }
                Spacer(Modifier.height(10.dp))
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    SettingsSectionDetail(
                        section = selectedSection,
                        hub = hub,
                        settings = settings,
                        crashLogs = crashLogs,
                        onRunSetupAgain = onRunSetupAgain,
                        onOpenLegacyCustomize = onOpenLegacyCustomize,
                        onExportJsonCopy = onExportJsonCopy,
                        onImportJson = onImportJson,
                        onResetAll = onResetAll,
                        onClearCrashLogs = onClearCrashLogs
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionDetail(
    section: SettingsSectionId,
    hub: ToolHubManager,
    settings: IslandSettings,
    crashLogs: String,
    onRunSetupAgain: () -> Unit,
    onOpenLegacyCustomize: () -> Unit,
    onExportJsonCopy: () -> Unit,
    onImportJson: (String) -> Unit,
    onResetAll: () -> Unit,
    onClearCrashLogs: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val update: ((IslandSettings) -> IslandSettings) -> Unit = { fn ->
        scope.launch { hub.settingsRepository.update(fn) }
    }

    val hasRegistry = LocalActivityResultRegistryOwner.current != null
    val convFolderPicker = if (hasRegistry) {
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    )
                }
                update { it.copy(converterOutputFolderUri = uri.toString()) }
            }
        }
    } else null

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        when (section) {
            SettingsSectionId.GENERAL -> {
                CrestCard {
                    SettingSwitchRow("Start on device boot", settings.startOnBoot) { v -> update { it.copy(startOnBoot = v) } }
                    SettingSwitchRow("Haptic feedback", settings.hapticEnabled) { v -> update { it.copy(hapticEnabled = v) } }
                    SettingSwitchRow("Reduced motion animations", settings.reducedMotion) { v -> update { it.copy(reducedMotion = v) } }
                    SettingSwitchRow("Tap island part opens related tool", settings.tapPartOpensTool) { v -> update { it.copy(tapPartOpensTool = v) } }
                }
                CrestCard {
                    Text("Open gesture & destination", color = CrestTokens.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        IslandOpenBehavior.entries.forEach { g ->
                            CrestChip(g.name, settings.openGestureMode == g, onClick = { update { it.copy(openGestureMode = g) } })
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CrestChip("Opens: Live Activity", settings.opensOn == IslandOpenDestination.LIVE_ACTIVITY, onClick = { update { it.copy(opensOn = IslandOpenDestination.LIVE_ACTIVITY) } })
                        CrestChip("Opens: Tool Hub", settings.opensOn == IslandOpenDestination.HUB, onClick = { update { it.copy(opensOn = IslandOpenDestination.HUB) } })
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("Notification Banner Stay Duration (${settings.autoCollapseSeconds}s)", color = CrestTokens.TextSecondary, fontSize = 11.5.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        listOf(3, 5, 8, 10, 15).forEach { sec ->
                            CrestChip("${sec}s", settings.autoCollapseSeconds == sec, onClick = {
                                update { it.copy(autoCollapseSeconds = sec) }
                            })
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("Close delay preset", color = CrestTokens.TextSecondary, fontSize = 11.5.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        DelaySpeed.entries.forEach { d ->
                            CrestChip("${d.name} (${d.collapseSeconds}s)", settings.closeDelay == d, onClick = {
                                update { it.copy(closeDelay = d, autoCollapseSeconds = d.collapseSeconds) }
                            })
                        }
                    }
                }
                CrestCard {
                    Text("Language", color = CrestTokens.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AppLanguage.entries.forEach { l ->
                            CrestChip(l.name, settings.appLanguage == l, onClick = { update { it.copy(appLanguage = l) } })
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    CrestPrimaryButton("Run setup again (5-page wizard)", onClick = onRunSetupAgain, modifier = Modifier.fillMaxWidth())
                }
            }

            SettingsSectionId.APPEARANCE -> {
                val dockPalette = remember(settings.hubColorPreset, settings.hubStyleMode, settings.hubPureBlack, settings.hubGlassGlossiness) {
                    resolveCrestPalette(settings)
                }
                CrestCard {
                    Text(
                        "Hub Dock Bar (${HubDockStyle.entries.size}) & Icon Packs (${HubIconStyle.entries.size})",
                        color = CrestTokens.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "Mix & match any dock bar animation with any icon style for the Expanded Dynamic Island & Hub.",
                        color = CrestTokens.TextSecondary,
                        fontSize = 11.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    HubDockStyleLivePlayground(
                        style = settings.hubDockStyle,
                        iconStyle = settings.hubIconStyle,
                        palette = dockPalette
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("Dock Bar Style", color = CrestTokens.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(4.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        HubDockStyle.entries.forEach { dockStyle ->
                            CrestChip(
                                label = dockStyle.displayName,
                                selected = settings.hubDockStyle == dockStyle,
                                onClick = { update { it.copy(hubDockStyle = dockStyle) } }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("Icon Pack Style", color = CrestTokens.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(4.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        HubIconStyle.entries.forEach { iconPack ->
                            CrestChip(
                                label = iconPack.displayName,
                                selected = settings.hubIconStyle == iconPack,
                                onClick = { update { it.copy(hubIconStyle = iconPack) } }
                            )
                        }
                    }
                }
                CrestCard {
                    Text("Closed Island Style", color = CrestTokens.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ClosedIslandStyle.entries.forEach { st ->
                            CrestChip(st.name, settings.closedIslandStyle == st, onClick = { update { it.copy(closedIslandStyle = st) } })
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("Screen Edge", color = CrestTokens.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        IslandScreenEdge.entries.forEach { edge ->
                            CrestChip(edge.name, settings.islandScreenEdge == edge, onClick = { update { it.copy(islandScreenEdge = edge) } })
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("Fine Position (X: ${settings.offsetXDp.toInt()}dp, Y: ${settings.offsetYDp.toInt()}dp)", color = CrestTokens.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        CrestChip("▲ Up", false, onClick = { update { it.copy(offsetYDp = (it.offsetYDp - 1f).coerceIn(-48f, 64f)) } })
                        CrestChip("▼ Down", false, onClick = { update { it.copy(offsetYDp = (it.offsetYDp + 1f).coerceIn(-48f, 64f)) } })
                        CrestChip("◀ Left", false, onClick = { update { it.copy(offsetXDp = (it.offsetXDp - 1f).coerceIn(-120f, 120f)) } })
                        CrestChip("▶ Right", false, onClick = { update { it.copy(offsetXDp = (it.offsetXDp + 1f).coerceIn(-120f, 120f)) } })
                        CrestChip("Reset", false, onClick = { update { it.copy(offsetXDp = 0f, offsetYDp = 0f, topMarginDp = 6f) } })
                    }
                    Spacer(Modifier.height(10.dp))
                    CrestPrimaryButton("Open Cutout, Status Bar & 9 Themes Studio", onClick = onOpenLegacyCustomize, modifier = Modifier.fillMaxWidth())
                }
            }

            SettingsSectionId.TOOLS -> {
                CrestCard {
                    Text("File Converter Output Folder", color = CrestTokens.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (settings.converterOutputFolderUri.isBlank()) "Default: Documents/DynamicIslandConverted (beside/safe)" else settings.converterOutputFolderUri,
                        color = CrestTokens.TextSecondary, fontSize = 11.sp
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CrestChip("Pick Output Folder", false, onClick = { convFolderPicker?.launch(null) })
                        if (settings.converterOutputFolderUri.isNotBlank()) {
                            CrestChip("Reset Default", false, onClick = { update { it.copy(converterOutputFolderUri = "") } })
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    SettingSwitchRow("Ignore password manager clipboard", settings.ignorePasswordManagerClipboard) { v ->
                        update { it.copy(ignorePasswordManagerClipboard = v) }
                    }
                    SettingSwitchRow("Weather uses Celsius (°C)", settings.weatherUseCelsius) { v ->
                        update { it.copy(weatherUseCelsius = v) }
                    }
                }

                CrestCard {
                    Text("Enabled Tools & Tab Order", color = CrestTokens.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text("Use arrows to reorder bottom tab bar icons; toggle to enable/hide.", color = CrestTokens.TextSecondary, fontSize = 11.sp)
                    Spacer(Modifier.height(6.dp))
                    settings.enabledToolsOrder.forEachIndexed { idx, tool ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                            Text("${idx + 1}. ${tool.displayTitle}", color = CrestTokens.TextPrimary, fontSize = 12.5.sp, modifier = Modifier.weight(1f))
                            IconButton(onClick = { hub.moveToolOrder(idx, (idx - 1).coerceAtLeast(0)) }, modifier = Modifier.size(26.dp)) {
                                Icon(Icons.Rounded.ArrowUpward, null, tint = CrestTokens.TextSecondary, modifier = Modifier.size(15.dp))
                            }
                            IconButton(onClick = { hub.moveToolOrder(idx, (idx + 1).coerceAtMost(settings.enabledToolsOrder.lastIndex)) }, modifier = Modifier.size(26.dp)) {
                                Icon(Icons.Rounded.ArrowDownward, null, tint = CrestTokens.TextSecondary, modifier = Modifier.size(15.dp))
                            }
                            CrestIosSwitch(checked = true, onCheckedChange = { hub.toggleToolEnabled(tool) })
                        }
                    }
                    val disabled = HubToolId.entries.filterNot { it in settings.enabledToolsOrder }
                    if (disabled.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text("Disabled tools", color = CrestTokens.TextSecondary, fontSize = 11.5.sp)
                        disabled.forEach { tool ->
                            SettingSwitchRow(tool.displayTitle, false) { hub.toggleToolEnabled(tool) }
                        }
                    }
                }
            }

            SettingsSectionId.TIMER -> {
                var focusMin by remember(settings.pomodoroFocusMinutes) { mutableStateOf(settings.pomodoroFocusMinutes.toString()) }
                var breakMin by remember(settings.pomodoroBreakMinutes) { mutableStateOf(settings.pomodoroBreakMinutes.toString()) }
                var waterGoal by remember(settings.waterDailyGoalMl) { mutableStateOf(settings.waterDailyGoalMl.toString()) }
                CrestCard {
                    Text("Pomodoro & Hydration", color = CrestTokens.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    CrestInputField(focusMin, { focusMin = it.filter(Char::isDigit) }, "Focus minutes (25)")
                    Spacer(Modifier.height(6.dp))
                    CrestInputField(breakMin, { breakMin = it.filter(Char::isDigit) }, "Break minutes (5)")
                    Spacer(Modifier.height(6.dp))
                    CrestInputField(waterGoal, { waterGoal = it.filter(Char::isDigit) }, "Daily water goal ml (2400)")
                    Spacer(Modifier.height(8.dp))
                    CrestPrimaryButton("Save Durations", onClick = {
                        update {
                            it.copy(
                                pomodoroFocusMinutes = focusMin.toIntOrNull()?.coerceIn(1, 180) ?: 25,
                                pomodoroBreakMinutes = breakMin.toIntOrNull()?.coerceIn(1, 60) ?: 5,
                                waterDailyGoalMl = waterGoal.toIntOrNull()?.coerceIn(250, 8000) ?: 2400
                            )
                        }
                    })
                }
            }

            SettingsSectionId.AI -> {
                var selProvider by remember(settings.aiProvider) { mutableStateOf(settings.aiProvider) }
                var baseUrl by remember(settings.aiBaseUrl) { mutableStateOf(settings.aiBaseUrl) }
                var model by remember(settings.aiModel) { mutableStateOf(settings.aiModel) }
                var apiKey by remember(selProvider) { mutableStateOf(hub.keyStore.getAiApiKey(selProvider.name)) }
                var savedHint by remember { mutableStateOf(false) }

                CrestCard {
                    Text("AI Provider (Encrypted in Android Keystore)", color = CrestTokens.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AiProviderType.entries.forEach { p ->
                            CrestChip(p.displayName, selProvider == p, onClick = {
                                selProvider = p
                                baseUrl = p.defaultBaseUrl
                                model = p.defaultModel
                                savedHint = false
                            })
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    CrestInputField(baseUrl, { baseUrl = it }, "Base URL")
                    Spacer(Modifier.height(6.dp))
                    CrestInputField(model, { model = it }, "Model")
                    Spacer(Modifier.height(6.dp))
                    CrestInputField(apiKey, { apiKey = it }, "API Key")
                    Spacer(Modifier.height(8.dp))
                    Text("Reasoning / Effort hint", color = CrestTokens.TextSecondary, fontSize = 11.5.sp)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AiEffortLevel.entries.forEach { e ->
                            CrestChip(e.label, settings.aiEffort == e, onClick = { update { it.copy(aiEffort = e) } })
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    CrestPrimaryButton(if (savedHint) "Saved in Keystore ✓" else "Save AI Config", onClick = {
                        hub.saveAiSettings(selProvider, baseUrl, model, apiKey)
                        savedHint = true
                    }, modifier = Modifier.fillMaxWidth())
                }
            }

            SettingsSectionId.CONNECTIONS -> {
                var gh by remember(settings.portfolioGithubUsername) { mutableStateOf(settings.portfolioGithubUsername) }
                var lc by remember(settings.portfolioLeetCodeUsername) { mutableStateOf(settings.portfolioLeetCodeUsername) }
                var dc by remember(settings.portfolioDiscordLabel) { mutableStateOf(settings.portfolioDiscordLabel) }
                CrestCard {
                    SettingSwitchRow("Enable Portfolio (GitHub / LeetCode)", settings.portfolioEnabled) { v ->
                        update { it.copy(portfolioEnabled = v) }
                    }
                    Spacer(Modifier.height(6.dp))
                    CrestInputField(gh, { gh = it }, "GitHub username")
                    Spacer(Modifier.height(6.dp))
                    CrestInputField(lc, { lc = it }, "LeetCode username")
                    Spacer(Modifier.height(6.dp))
                    CrestInputField(dc, { dc = it }, "Discord handle")
                    Spacer(Modifier.height(8.dp))
                    CrestPrimaryButton("Save Portfolio Profiles", onClick = {
                        update { it.copy(portfolioGithubUsername = gh, portfolioLeetCodeUsername = lc, portfolioDiscordLabel = dc) }
                    })
                }
            }

            SettingsSectionId.THEMES_PROFILES -> {
                val palette = LocalCrestPalette.current
                CrestCard {
                    Text("Style", color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        CrestVisualStyle.entries.forEach { st ->
                            val active = settings.hubStyleMode == st
                            CrestCard(
                                containerColor = if (active) palette.tabActiveBg else palette.cardElevated,
                                borderColor = if (active) palette.activePillBg else palette.border,
                                padding = PaddingValues(10.dp),
                                modifier = Modifier.weight(1f).clickable { update { it.copy(hubStyleMode = st) } }
                            ) {
                                Text(st.label, color = palette.textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    if (st == CrestVisualStyle.CREST) "Crisp Crest slate geometry" else "Softer Material pill shapes",
                                    color = palette.textSecondary,
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    SettingSwitchRow("Pure black (AMOLED background on dark themes)", settings.hubPureBlack) { v ->
                        update { it.copy(hubPureBlack = v) }
                    }
                }

                if (settings.hubColorPreset.isGlassTheme) {
                    GlassGlossinessControlCard(
                        glossiness = settings.hubGlassGlossiness,
                        isLightGlass = settings.hubColorPreset.isLight,
                        onGlossinessChange = { g ->
                            update { it.copy(hubGlassGlossiness = g.coerceIn(0.60f, 0.90f)) }
                        }
                    )
                }

                CrestCard {
                    Text(
                        "Designer UI Kits (${settings.hubColorPreset.displayName})",
                        color = palette.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "Applies across the entire app & Floating Dynamic Island Hub",
                        color = palette.textSecondary,
                        fontSize = 10.5.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    CrestColorPreset.designerKits.chunked(2).forEach { rowPresets ->
                        Row(
                            Modifier.fillMaxWidth().padding(bottom = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowPresets.forEach { preset ->
                                DesignerThemeKitCard(
                                    preset = preset,
                                    selected = settings.hubColorPreset == preset,
                                    isMaterial = settings.hubStyleMode == CrestVisualStyle.MATERIAL,
                                    pureBlack = settings.hubPureBlack,
                                    glassGlossiness = settings.hubGlassGlossiness,
                                    onClick = { update { it.copy(hubColorPreset = preset) } },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (rowPresets.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Classic & Developer Palettes",
                        color = palette.textSecondary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(6.dp))
                    CrestColorPreset.classicPalettes.chunked(3).forEach { rowPresets ->
                        Row(
                            Modifier.fillMaxWidth().padding(bottom = 7.dp),
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            rowPresets.forEach { preset ->
                                ClassicThemeSwatchTile(
                                    preset = preset,
                                    selected = settings.hubColorPreset == preset,
                                    isMaterial = settings.hubStyleMode == CrestVisualStyle.MATERIAL,
                                    pureBlack = settings.hubPureBlack,
                                    onClick = { update { it.copy(hubColorPreset = preset) } },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            repeat(3 - rowPresets.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }

                CrestCard {
                    Text("Tool Hub Profiles", color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        IslandProfile.entries.forEach { prof ->
                            CrestChip(prof.displayName, settings.activeProfile == prof, onClick = { hub.applyProfile(prof) })
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    CrestPrimaryButton("Open Cutout, Status Bar & Pill Themes Studio", onClick = onOpenLegacyCustomize, modifier = Modifier.fillMaxWidth())
                }
            }

            SettingsSectionId.NOTICES -> {
                CrestCard {
                    SettingSwitchRow("Live notices inside island", settings.liveNoticesEnabled) { v -> update { it.copy(liveNoticesEnabled = v) } }
                    SettingSwitchRow("Show system notifications in island", settings.showSystemNotifsInIsland) { v -> update { it.copy(showSystemNotifsInIsland = v) } }
                    SettingSwitchRow("Hide original heads-up banners", settings.hideSystemHeadsUp) { v -> update { it.copy(hideSystemHeadsUp = v) } }
                    SettingSwitchRow("Hide notification body preview", settings.hideNotificationContent) { v -> update { it.copy(hideNotificationContent = v) } }
                    SettingSwitchRow("Privacy indicator dots (mic/cam)", settings.showPrivacyDots) { v -> update { it.copy(showPrivacyDots = v) } }
                }
            }

            SettingsSectionId.PLUGINS -> {
                CrestCard {
                    Text("Installed Web Mini-Apps & Intent Shortcuts (${settings.webPlugins.size})", color = CrestTokens.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    settings.webPlugins.forEach { p ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${p.name} • ${p.urlOrPackage}", color = CrestTokens.TextSecondary, fontSize = 11.5.sp, modifier = Modifier.weight(1f))
                            CrestChip("Remove", false, onClick = { hub.removeWebPlugin(p.id) })
                        }
                    }
                    if (settings.webPlugins.isEmpty()) {
                        Text("Open the Plugins tab inside the Hub to add WebView mini-apps or Android intent shortcuts.", color = CrestTokens.TextMuted, fontSize = 11.5.sp)
                    }
                }
            }

            SettingsSectionId.BACKUP -> {
                var importJsonText by remember { mutableStateOf("") }
                CrestCard {
                    Text("Settings Backup (JSON)", color = CrestTokens.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    CrestPrimaryButton("Copy Settings JSON Backup", onClick = onExportJsonCopy, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    CrestInputField(importJsonText, { importJsonText = it }, "Paste Settings JSON...", singleLine = false, minHeight = 72.dp)
                    Spacer(Modifier.height(6.dp))
                    CrestPrimaryButton("Restore From JSON", enabled = importJsonText.isNotBlank(), onClick = {
                        onImportJson(importJsonText)
                        importJsonText = ""
                    }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(10.dp))
                    CrestPrimaryButton("Reset All Settings to Defaults", containerColor = CrestTokens.AccentRed, contentColor = Color.White, onClick = onResetAll, modifier = Modifier.fillMaxWidth())
                }
            }

            SettingsSectionId.ABOUT -> {
                CrestCard {
                    Text("Dynamic Island • Crest Tool-Hub Edition", color = CrestTokens.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text("Privacy notice: zero background analytics or default telemetry.", color = CrestTokens.TextSecondary, fontSize = 11.5.sp)
                    Spacer(Modifier.height(8.dp))
                    SettingSwitchRow("Opt-in anonymous install counter (OFF by default)", settings.installCounterOptIn) { v ->
                        update { it.copy(installCounterOptIn = v) }
                    }
                }
                CrestCard {
                    Text("Diagnostic / Bug Report Logs", color = CrestTokens.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(crashLogs.ifBlank { "No errors logged." }.take(1200), color = CrestTokens.TextMuted, fontSize = 10.5.sp)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CrestChip("Copy Bug Report", false, onClick = { hub.copyPlainText("BugReport", crashLogs) })
                        CrestChip("Clear Logs", false, onClick = onClearCrashLogs)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    label: String,
    checked: Boolean,
    onToggle: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = CrestTokens.TextPrimary, fontSize = 12.5.sp, modifier = Modifier.weight(1f))
        CrestIosSwitch(checked = checked, onCheckedChange = onToggle)
    }
}

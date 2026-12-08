package com.island.dynamic.ui.hub

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.island.dynamic.domain.model.HubToolId
import com.island.dynamic.domain.model.IslandProfile
import com.island.dynamic.domain.model.IslandUiState
import com.island.dynamic.tools.hub.ToolHubManager
import com.island.dynamic.ui.hub.tools.AgentsToolTab
import com.island.dynamic.ui.hub.tools.AiUsageToolTab
import com.island.dynamic.ui.hub.tools.AskAiToolTab
import com.island.dynamic.ui.hub.tools.CalculatorToolTab
import com.island.dynamic.ui.hub.tools.CalendarToolTab
import com.island.dynamic.ui.hub.tools.CameraMirrorToolTab
import com.island.dynamic.ui.hub.tools.CaptureToolTab
import com.island.dynamic.ui.hub.tools.ClipboardToolTab
import com.island.dynamic.ui.hub.tools.CodeScratchpadToolTab
import com.island.dynamic.ui.hub.tools.ColorPickerToolTab
import com.island.dynamic.ui.hub.tools.FilesConverterTab
import com.island.dynamic.ui.hub.tools.HabitsToolTab
import com.island.dynamic.ui.hub.tools.HardwareToolTab
import com.island.dynamic.ui.hub.tools.LauncherToolTab
import com.island.dynamic.ui.hub.tools.NotesToolTab
import com.island.dynamic.ui.hub.tools.NoticesToolTab
import com.island.dynamic.ui.hub.tools.NowPlayingToolTab
import com.island.dynamic.ui.hub.tools.OnlineMusicTab
import com.island.dynamic.ui.hub.tools.OverviewToolTab
import com.island.dynamic.ui.hub.tools.PluginsToolTab
import com.island.dynamic.ui.hub.tools.PortfolioToolTab
import com.island.dynamic.ui.hub.tools.PrompterToolTab
import com.island.dynamic.ui.hub.tools.RecorderToolTab
import com.island.dynamic.ui.hub.tools.ScreenTimeToolTab
import com.island.dynamic.ui.hub.tools.ShelfToolTab
import com.island.dynamic.ui.hub.tools.TimerToolTab
import com.island.dynamic.ui.hub.tools.TodosToolTab
import com.island.dynamic.ui.hub.tools.TranslateToolTab
import com.island.dynamic.ui.hub.tools.VaultToolTab
import com.island.dynamic.ui.hub.tools.VideoDownloaderTab
import com.island.dynamic.ui.hub.tools.WallpapersToolTab
import com.island.dynamic.ui.hub.tools.WaterToolTab
import com.island.dynamic.ui.hub.tools.WeatherToolTab
import com.island.dynamic.ui.hub.tools.WorldClocksToolTab

/**
 * Full Crest-style Expanded Tool-Hub panel shared seamlessly between:
 *  1. Floating Overlay Island (`IslandPresentationMode.EXPANDED_HUB`)
 *  2. In-app "Hub" tab (`MainActivity`)
 */
@Composable
fun ExpandedToolHubPanel(
    hub: ToolHubManager,
    uiState: IslandUiState,
    activeTool: HubToolId,
    isPinned: Boolean = false,
    onSelectTool: (HubToolId) -> Unit,
    onTogglePin: () -> Unit = {},
    onOpenSettings: () -> Unit,
    onCollapse: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = remember(
        uiState.settings.hubColorPreset,
        uiState.settings.hubStyleMode,
        uiState.settings.hubPureBlack
    ) {
        resolveCrestPalette(uiState.settings)
    }

    val enabledTools = remember(uiState.settings.enabledToolsOrder) {
        uiState.settings.enabledToolsOrder.distinct().ifEmpty { listOf(HubToolId.OVERVIEW) }
    }
    val resolvedTool = remember(activeTool, enabledTools) {
        if (activeTool in enabledTools) activeTool else enabledTools.first()
    }
    var searchOpen by remember { mutableStateOf(false) }
    var profileMenuOpen by remember { mutableStateOf(false) }
    var globalQuery by remember { mutableStateOf("") }
    val tabBarScroll = rememberScrollState()

    LaunchedEffect(resolvedTool, enabledTools) {
        val idx = enabledTools.indexOf(resolvedTool).coerceAtLeast(0)
        // Auto-center scroll estimate so newly switched tab (e.g. via Overview/Search) stays visible
        val approxOffset = ((idx - 2).coerceAtLeast(0) * 44).coerceAtMost(tabBarScroll.maxValue)
        if (tabBarScroll.maxValue > 0) {
            runCatching { tabBarScroll.animateScrollTo(approxOffset) }
        }
    }

    CompositionLocalProvider(LocalCrestPalette provides palette) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(palette.bg)
                .padding(horizontal = 10.dp, vertical = 7.dp)
        ) {
            // Compact Top Strip: Live Profile badge + quick Search trigger (without stealing content height)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .clip(CrestTokens.PillShape)
                        .background(palette.card)
                        .border(1.dp, palette.border.copy(alpha = 0.5f), CrestTokens.PillShape)
                        .clickable { profileMenuOpen = !profileMenuOpen }
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(palette.toggleGreen)
                    )
                    Icon(Icons.Rounded.Tune, null, tint = palette.textSecondary, modifier = Modifier.size(11.dp))
                    Text(
                        text = uiState.settings.activeProfile.displayName,
                        color = palette.textSecondary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                IconButton(
                    onClick = { searchOpen = !searchOpen; if (!searchOpen) globalQuery = "" },
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(
                        if (searchOpen) Icons.Rounded.Close else Icons.Rounded.Search,
                        contentDescription = "Global Search",
                        tint = if (searchOpen) palette.accentBlue else palette.textSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            AnimatedVisibility(visible = profileMenuOpen) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    IslandProfile.entries.forEach { profile ->
                        val active = uiState.settings.activeProfile == profile
                        CrestChip(
                            label = profile.displayName,
                            selected = active,
                            onClick = {
                                hub.applyProfile(profile)
                                profileMenuOpen = false
                            }
                        )
                    }
                }
            }

            AnimatedVisibility(visible = searchOpen) {
                GlobalHubSearchSection(
                    hub = hub,
                    query = globalQuery,
                    onQueryChange = { globalQuery = it },
                    onPickTool = { t ->
                        onSelectTool(t)
                        searchOpen = false
                        globalQuery = ""
                    },
                    onLaunchApp = { pkg ->
                        hub.coordinator.launchAppPackage(pkg)
                        searchOpen = false
                        onCollapse()
                    }
                )
            }

            // Main Tool Content Area
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                val reduced = uiState.settings.reducedMotion
                AnimatedContent(
                    targetState = resolvedTool,
                    transitionSpec = {
                        if (reduced) {
                            fadeIn(tween(80)) togetherWith fadeOut(tween(80))
                        } else {
                            (fadeIn(tween(180)) + slideInHorizontally { it / 18 }) togetherWith
                                (fadeOut(tween(130)) + slideOutHorizontally { -it / 18 })
                        }
                    },
                    label = "crest_hub_tool_content"
                ) { tool ->
                    when (tool) {
                        HubToolId.OVERVIEW -> OverviewToolTab(hub, uiState, isPinned, onTogglePin, onSelectTool, onOpenSettings, onCollapse)
                        HubToolId.NOW_PLAYING -> NowPlayingToolTab(hub, uiState, isPinned, onTogglePin, onOpenSettings, onCollapse)
                        HubToolId.MUSIC_STREAMER -> OnlineMusicTab(hub, isPinned, onTogglePin, onSelectTool, onOpenSettings, onCollapse)
                        HubToolId.FILES_CONVERTER -> FilesConverterTab(hub, uiState.settings.converterOutputFolderUri, isPinned, onTogglePin, onOpenSettings, onCollapse)
                        HubToolId.VIDEO_DOWNLOADER -> VideoDownloaderTab(hub, isPinned, onTogglePin, onSelectTool, onOpenSettings, onCollapse)
                        HubToolId.TIMER -> TimerToolTab(hub, uiState, isPinned, onTogglePin, onOpenSettings, onCollapse)
                        HubToolId.TODOS -> TodosToolTab(hub, isPinned, onTogglePin, onOpenSettings, onCollapse)
                        HubToolId.NOTES -> NotesToolTab(hub, isPinned, onTogglePin, onSelectTool, onOpenSettings, onCollapse)
                        HubToolId.CLIPBOARD -> ClipboardToolTab(hub, isPinned, onTogglePin, onSelectTool, onOpenSettings, onCollapse)
                        HubToolId.SHELF -> ShelfToolTab(hub, isPinned, onTogglePin, onSelectTool, onOpenSettings, onCollapse)
                        HubToolId.ASK_AI -> AskAiToolTab(hub, uiState, isPinned, onTogglePin, onOpenSettings, onCollapse)
                        HubToolId.AI_USAGE -> AiUsageToolTab(hub, isPinned, onTogglePin, onOpenSettings, onCollapse)
                        HubToolId.WEATHER -> WeatherToolTab(hub, uiState, isPinned, onTogglePin, onOpenSettings, onCollapse)
                        HubToolId.LAUNCHER -> LauncherToolTab(hub, uiState, isPinned, onTogglePin, onOpenSettings, onCollapse)
                        HubToolId.CALENDAR -> CalendarToolTab(hub, uiState, isPinned, onTogglePin, onOpenSettings, onCollapse)
                        HubToolId.NOTICES -> NoticesToolTab(hub, uiState, isPinned, onTogglePin, onOpenSettings, onCollapse)
                        HubToolId.CAPTURE -> CaptureToolTab(hub, isPinned, onTogglePin, onOpenSettings, onCollapse)
                        HubToolId.RECORDER -> RecorderToolTab(hub, isPinned, onTogglePin, onOpenSettings, onCollapse)
                        HubToolId.AGENTS -> AgentsToolTab(hub, isPinned, onTogglePin, onOpenSettings, onCollapse)
                        HubToolId.SCREEN_TIME -> ScreenTimeToolTab(hub, isPinned, onTogglePin, onOpenSettings, onCollapse)
                        HubToolId.WALLPAPERS -> WallpapersToolTab(hub, uiState, isPinned, onTogglePin, onOpenSettings, onCollapse)
                        HubToolId.TRANSLATE -> TranslateToolTab(hub, isPinned, onTogglePin, onOpenSettings, onCollapse)
                        HubToolId.CALCULATOR -> CalculatorToolTab(hub, isPinned, onTogglePin, onOpenSettings, onCollapse)
                        HubToolId.COLOR_PICKER -> ColorPickerToolTab(hub, uiState, isPinned, onTogglePin, onOpenSettings, onCollapse)
                        HubToolId.WORLD_CLOCKS -> WorldClocksToolTab(hub, uiState, isPinned, onTogglePin, onOpenSettings, onCollapse)
                        HubToolId.HABITS -> HabitsToolTab(hub, isPinned, onTogglePin, onOpenSettings, onCollapse)
                        HubToolId.WATER -> WaterToolTab(hub, uiState, isPinned, onTogglePin, onOpenSettings, onCollapse)
                        HubToolId.CAMERA_MIRROR -> CameraMirrorToolTab(hub, isPinned, onTogglePin, onOpenSettings, onCollapse)
                        HubToolId.PROMPTER -> PrompterToolTab(hub, isPinned, onTogglePin, onOpenSettings, onCollapse)
                        HubToolId.VAULT -> VaultToolTab(hub, isPinned, onTogglePin, onOpenSettings, onCollapse)
                        HubToolId.CODE_SCRATCHPAD -> CodeScratchpadToolTab(hub, isPinned, onTogglePin, onOpenSettings, onCollapse)
                        HubToolId.HARDWARE -> HardwareToolTab(isPinned, onTogglePin, onOpenSettings, onCollapse)
                        HubToolId.PORTFOLIO -> PortfolioToolTab(hub, uiState, isPinned, onTogglePin, onOpenSettings, onCollapse)
                        HubToolId.PLUGINS -> PluginsToolTab(hub, uiState, isPinned, onTogglePin, onOpenSettings, onCollapse)
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            // Signature Crest Bottom Horizontal Tab Bar:
            // Inactive = icon only, Active = elevated pill (icon + label + 2dp warm underline), Gear always last
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.card)
                    .border(1.dp, palette.border.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 5.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(tabBarScroll),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    enabledTools.forEach { tool ->
                        val isSelected = tool == resolvedTool
                        Column(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isSelected) palette.tabActiveBg else Color.Transparent)
                                .clickable { onSelectTool(tool) }
                                .padding(horizontal = if (isSelected) 10.dp else 7.dp, vertical = 5.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = toolIconFor(tool),
                                    contentDescription = tool.displayTitle,
                                    tint = if (isSelected) palette.textPrimary else palette.textSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                                if (isSelected) {
                                    Text(
                                        text = tool.shortTabLabel,
                                        color = palette.textPrimary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                }
                            }
                            if (isSelected) {
                                Spacer(Modifier.height(2.dp))
                                Box(
                                    modifier = Modifier
                                        .width(18.dp)
                                        .height(2.dp)
                                        .clip(CrestTokens.PillShape)
                                        .background(palette.tabActiveIndicator)
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.width(4.dp))
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(18.dp)
                        .background(palette.border)
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onOpenSettings)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.Settings,
                        contentDescription = "Settings",
                        tint = palette.textSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun GlobalHubSearchSection(
    hub: ToolHubManager,
    query: String,
    onQueryChange: (String) -> Unit,
    onPickTool: (HubToolId) -> Unit,
    onLaunchApp: (String) -> Unit
) {
    val notes by hub.notesFlow.collectAsState(initial = emptyList())
    val tasks by hub.allTodosFlow.collectAsState(initial = emptyList())
    val clips by hub.clipboardManager.itemsFlow.collectAsState(initial = emptyList())
    val apps by hub.installedApps.collectAsState()

    Column(modifier = Modifier.padding(top = 4.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        CrestInputField(query, onQueryChange, "Search tools, notes, tasks, clipboard, apps...")
        if (query.isNotBlank()) {
            CrestCard(padding = PaddingValues(8.dp)) {
                Column(modifier = Modifier.height(130.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    HubToolId.entries.filter { it.displayTitle.contains(query, true) }.take(5).forEach { t ->
                        Text("Tool: ${t.displayTitle}", color = CrestTokens.AccentBlue, fontSize = 11.5.sp, modifier = Modifier.clickable { onPickTool(t) })
                    }
                    notes.filter { it.title.contains(query, true) || it.body.contains(query, true) }.take(4).forEach { n ->
                        Text("Note: ${n.title}", color = CrestTokens.TextPrimary, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.clickable { onPickTool(HubToolId.NOTES) })
                    }
                    tasks.filter { it.title.contains(query, true) }.take(4).forEach { tk ->
                        Text("Task: ${tk.title}", color = CrestTokens.TextPrimary, fontSize = 11.5.sp, maxLines = 1, modifier = Modifier.clickable { onPickTool(HubToolId.TODOS) })
                    }
                    clips.filter { it.textContent.contains(query, true) }.take(3).forEach { cl ->
                        Text("Clip: ${cl.textContent}", color = CrestTokens.TextSecondary, fontSize = 11.sp, maxLines = 1, modifier = Modifier.clickable { onPickTool(HubToolId.CLIPBOARD) })
                    }
                    apps.filter { it.appName.contains(query, true) }.take(4).forEach { ap ->
                        Text("App: ${ap.appName}", color = CrestTokens.ToggleGreen, fontSize = 11.5.sp, modifier = Modifier.clickable { onLaunchApp(ap.packageName) })
                    }
                }
            }
        }
    }
}

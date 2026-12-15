package com.island.dynamic.ui.hub.tools

import android.bluetooth.BluetoothManager
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.island.dynamic.R
import com.island.dynamic.data.repository.MediaCommand
import com.island.dynamic.data.repository.QuickToggleCommand
import com.island.dynamic.domain.model.HubOverlayAction
import com.island.dynamic.domain.model.HubToolId
import com.island.dynamic.domain.model.IslandUiState
import com.island.dynamic.domain.model.LiveActivityItem
import com.island.dynamic.domain.model.QuickNoteUi
import com.island.dynamic.tools.hub.ToolHubManager
import com.island.dynamic.ui.hub.CrestActionHeader
import com.island.dynamic.ui.hub.CrestCapsuleSlider
import com.island.dynamic.ui.hub.CrestCard
import com.island.dynamic.ui.hub.CrestChip
import com.island.dynamic.ui.hub.CrestInputField
import com.island.dynamic.ui.hub.CrestPrimaryButton
import com.island.dynamic.ui.hub.CrestTokens
import com.island.dynamic.ui.hub.LocalCrestPalette
import com.island.dynamic.ui.hub.formatByteCount
import com.island.dynamic.ui.hub.formatDurationShort
import com.island.dynamic.ui.hub.launchOverlayHubAction
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun OverviewToolTab(
    hub: ToolHubManager,
    uiState: IslandUiState,
    isPinned: Boolean,
    onTogglePin: () -> Unit,
    onNavigateTool: (HubToolId) -> Unit,
    onOpenSettings: () -> Unit,
    onCollapse: () -> Unit
) {
    val context = LocalContext.current
    val palette = LocalCrestPalette.current
    val weather by hub.weatherRepo.weatherState.collectAsState()
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        if (weather.tempC == null && !weather.isLoading) hub.weatherRepo.refreshWeather()
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(15_000L)
        }
    }
    val timeStr = remember(nowMs) { SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(nowMs)) }
    val dateStr = remember(nowMs) { SimpleDateFormat("EEEE d MMMM", Locale.getDefault()).format(Date(nowMs)) }
    val media = uiState.allActivities.filterIsInstance<LiveActivityItem.MediaActivity>().firstOrNull()
    var brightSlider by remember(uiState.quickControls.brightnessPercent) {
        mutableFloatStateOf(uiState.quickControls.brightnessPercent.toFloat())
    }
    var volSlider by remember(uiState.quickControls.mediaVolume, uiState.quickControls.maxMediaVolume) {
        mutableFloatStateOf(
            (uiState.quickControls.mediaVolume * 100f / uiState.quickControls.maxMediaVolume.coerceAtLeast(1)).coerceIn(0f, 100f)
        )
    }
    val btOn = remember(nowMs) {
        runCatching { context.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true }.getOrDefault(false)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        CrestActionHeader(
            title = "Overview",
            isPinned = isPinned,
            onRefresh = { hub.weatherRepo.refreshWeather() },
            onTogglePin = onTogglePin,
            onOpenSettings = onOpenSettings,
            onCollapse = onCollapse
        )

        // Hero Time + Date Left & Weather Right (`t_001.jpg` layout)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(timeStr, color = palette.textPrimary, fontSize = 27.sp, fontWeight = FontWeight.Bold, lineHeight = 29.sp)
                Text(dateStr, color = palette.textSecondary, fontSize = 11.sp)
            }
            Column(
                horizontalAlignment = Alignment.End,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onNavigateTool(HubToolId.WEATHER) }
                    .padding(4.dp)
            ) {
                val tempTxt = weather.tempC?.let {
                    if (uiState.settings.weatherUseCelsius) "${it.toInt()}°" else "${(it * 9 / 5 + 32).toInt()}°"
                } ?: "--°"
                Text(tempTxt, color = palette.textPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("${weather.cityName.substringBefore(',')} • ${weather.conditionText}", color = palette.textSecondary, fontSize = 10.5.sp, maxLines = 1)
            }
        }

        // Compact Media Row (`t_001.jpg`)
        CrestCard(padding = PaddingValues(horizontal = 10.dp, vertical = 7.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.cardElevated),
                    contentAlignment = Alignment.Center
                ) {
                    val art = remember(media?.albumArtBytes) {
                        media?.albumArtBytes?.let { runCatching { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }.getOrNull() }
                    }
                    if (art != null) Image(art, null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
                    else Icon(Icons.Rounded.MusicNote, null, tint = palette.textSecondary, modifier = Modifier.size(16.dp))
                }
                Column(modifier = Modifier.weight(1f).clickable { onNavigateTool(HubToolId.NOW_PLAYING) }) {
                    Text(
                        media?.title ?: "Nothing playing",
                        color = palette.textPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        media?.artist?.ifBlank { media.appName } ?: "Open music player",
                        color = palette.textSecondary,
                        fontSize = 10.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = { hub.coordinator.sendMediaCommand(MediaCommand.PREVIOUS) }, modifier = Modifier.size(26.dp)) {
                    Icon(Icons.Rounded.SkipPrevious, null, tint = palette.textSecondary, modifier = Modifier.size(16.dp))
                }
                IconButton(onClick = { hub.coordinator.sendMediaCommand(MediaCommand.PLAY_PAUSE) }, modifier = Modifier.size(28.dp)) {
                    Icon(if (media?.isPlaying == true) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, tint = palette.textPrimary, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = { hub.coordinator.sendMediaCommand(MediaCommand.NEXT) }, modifier = Modifier.size(26.dp)) {
                    Icon(Icons.Rounded.SkipNext, null, tint = palette.textSecondary, modifier = Modifier.size(16.dp))
                }
            }
        }

        // Side-by-side Focus & Keep awake pills (`t_001.jpg`)
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.fillMaxWidth()) {
            CrestCard(
                containerColor = if (uiState.quickControls.dndEnabled) {
                    if (palette.isLight) palette.activePillBg.copy(alpha = 0.16f) else Color(0xFF2D254E)
                } else palette.card,
                padding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                modifier = Modifier.weight(1f).clickable { hub.sendQuickToggle(QuickToggleCommand.DND_TOGGLE) }
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Icon(
                        Icons.Rounded.DoNotDisturbOn,
                        null,
                        tint = if (uiState.quickControls.dndEnabled) {
                            if (palette.isLight) palette.activePillBg else Color(0xFFA78BFA)
                        } else palette.textSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Column {
                        Text("Focus", color = palette.textPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                        Text(if (uiState.quickControls.dndEnabled) "On" else "Off", color = palette.textMuted, fontSize = 10.sp)
                    }
                }
            }
            CrestCard(
                containerColor = if (uiState.isKeepAwakeActive) {
                    if (palette.isLight) palette.toggleGreen.copy(alpha = 0.16f) else Color(0xFF143528)
                } else palette.card,
                padding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                modifier = Modifier.weight(1f).clickable { hub.sendQuickToggle(QuickToggleCommand.KEEP_AWAKE) }
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Icon(Icons.Rounded.Visibility, null, tint = if (uiState.isKeepAwakeActive) palette.toggleGreen else palette.textSecondary, modifier = Modifier.size(16.dp))
                    Column {
                        Text("Keep awake", color = palette.textPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                        Text(if (uiState.isKeepAwakeActive) "Active" else "Off", color = palette.textMuted, fontSize = 10.sp)
                    }
                }
            }
        }

        // Cream Capsule Volume & Brightness bars (`t_001.jpg`)
        CrestCapsuleSlider(
            valuePercent = volSlider,
            icon = Icons.Rounded.VolumeUp,
            readoutText = "${volSlider.toInt()}",
            onValueChange = {
                volSlider = it
                hub.sendQuickToggle(QuickToggleCommand.MEDIA_VOLUME, it.toInt())
            },
            onValueChangeFinished = { hub.sendQuickToggle(QuickToggleCommand.MEDIA_VOLUME, volSlider.toInt()) }
        )
        CrestCapsuleSlider(
            valuePercent = brightSlider,
            icon = Icons.Rounded.Brightness6,
            readoutText = "${brightSlider.toInt()}",
            onValueChange = { brightSlider = it },
            onValueChangeFinished = { hub.sendQuickToggle(QuickToggleCommand.BRIGHTNESS_PERCENT, brightSlider.toInt()) }
        )

        // Round quick-toggle icons bar (`t_001.jpg`)
        CrestCard(padding = PaddingValues(horizontal = 10.dp, vertical = 7.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    OverviewCircleToggle(Icons.Rounded.Wifi, "Wi-Fi", uiState.statusBar.wifiConnected, Color(0xFF2563EB)) {
                        hub.sendQuickToggle(QuickToggleCommand.WIFI)
                    }
                    OverviewCircleToggle(Icons.Rounded.Bluetooth, "Bluetooth", btOn, Color(0xFF3B82F6)) {
                        hub.sendQuickToggle(QuickToggleCommand.BLUETOOTH)
                    }
                    OverviewCircleToggle(Icons.Rounded.FlashlightOn, "Torch", uiState.quickControls.flashlightOn, Color(0xFFD97706)) {
                        hub.sendQuickToggle(QuickToggleCommand.FLASHLIGHT)
                    }
                    OverviewCircleToggle(Icons.Rounded.ScreenRotation, "Rotate", uiState.quickControls.autoRotateEnabled, palette.toggleGreen) {
                        hub.sendQuickToggle(QuickToggleCommand.AUTO_ROTATE)
                    }
                    OverviewCircleToggle(Icons.Rounded.MicOff, "Mic Mute", uiState.isMicMuted, palette.accentRed) {
                        hub.sendQuickToggle(QuickToggleCommand.MIC_MUTE)
                    }
                    OverviewCircleToggle(Icons.Rounded.WifiTethering, "Hotspot", false, Color(0xFF0EA5E9)) {
                        hub.sendQuickToggle(QuickToggleCommand.HOTSPOT)
                    }
                }
                IconButton(
                    onClick = {
                        onCollapse()
                        hub.coordinator.lockDeviceScreen()
                    },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(Icons.Rounded.Lock, "Lock Screen", tint = palette.textSecondary, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun OverviewCircleToggle(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    desc: String,
    active: Boolean,
    activeColor: Color,
    onClick: () -> Unit
) {
    val palette = LocalCrestPalette.current
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .background(if (active) activeColor else palette.cardElevated)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, desc, tint = if (active) Color.White else palette.textSecondary, modifier = Modifier.size(14.dp))
    }
}

@Composable
fun NowPlayingToolTab(
    hub: ToolHubManager,
    uiState: IslandUiState,
    isPinned: Boolean,
    onTogglePin: () -> Unit,
    onOpenSettings: () -> Unit,
    onCollapse: () -> Unit
) {
    val context = LocalContext.current
    val palette = LocalCrestPalette.current
    // Stay visible on Pause / Stop / Next via sticky `nowPlayingMedia` until the user taps the corner `×`!
    val media = uiState.allActivities.filterIsInstance<LiveActivityItem.MediaActivity>().firstOrNull()
        ?: uiState.nowPlayingMedia
    // 0 = Player (Now Playing controls), 1 = My Media (Phone & SD Card Audio + Video browser)
    var activePage by remember { mutableIntStateOf(0) }
    var mediaRefreshNonce by remember { mutableIntStateOf(0) }

    var seekPos by remember(media?.positionMs, media?.title) {
        mutableFloatStateOf((media?.positionMs ?: 0L).toFloat())
    }
    var volPct by remember(media?.volumeLevel, uiState.quickControls.mediaVolume, uiState.quickControls.maxMediaVolume) {
        val cur = media?.volumeLevel ?: uiState.quickControls.mediaVolume
        val max = (media?.maxVolume ?: uiState.quickControls.maxMediaVolume).coerceAtLeast(1)
        mutableFloatStateOf((cur * 100f / max).coerceIn(0f, 100f))
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CrestActionHeader(
            title = "Now Playing",
            subtitle = when {
                media == null -> "No active player"
                media.isPlaying -> media.outputDeviceName
                else -> "Paused • ${media.outputDeviceName}"
            },
            isPinned = isPinned,
            onRefresh = if (activePage == 1) {
                { mediaRefreshNonce += 1 }
            } else null,
            onTogglePin = onTogglePin,
            onOpenSettings = onOpenSettings,
            onCollapse = onCollapse
        )

        // 2-Page Switcher inside Now Playing: Player | My Media (Audio + Video)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(palette.card)
                .border(1.dp, palette.border.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            listOf(
                Triple(stringResource(R.string.now_playing_tab_player), Icons.Rounded.GraphicEq, 0),
                Triple(stringResource(R.string.now_playing_tab_device), Icons.Rounded.FolderOpen, 1)
            ).forEach { (label, icon, idx) ->
                val active = activePage == idx
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (active) palette.activePillBg else Color.Transparent)
                        .clickable { activePage = idx }
                        .padding(vertical = 6.dp, horizontal = 8.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = when {
                            active -> palette.activePillFg
                            idx == 0 && media?.isPlaying == true -> palette.toggleGreen
                            else -> palette.textSecondary
                        },
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = label,
                        color = if (active) palette.activePillFg else palette.textSecondary,
                        fontSize = 11.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            if (activePage == 1) {
                DeviceMediaBrowserSection(
                    hub = hub,
                    activeMedia = media,
                    refreshNonce = mediaRefreshNonce,
                    onJumpToPlayer = { activePage = 0 },
                    onCollapse = onCollapse
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (media == null) {
                        CrestCard {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Rounded.MusicNote, null, tint = palette.textMuted, modifier = Modifier.size(28.dp))
                                Text("Nothing playing right now", color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text("Play audio or video in any player to control playback here.", color = palette.textSecondary, fontSize = 11.sp)
                                Spacer(Modifier.height(4.dp))
                                CrestPrimaryButton(
                                    text = stringResource(R.string.now_playing_browse_device_btn),
                                    onClick = { activePage = 1 }
                                )
                            }
                        }
                    } else {
                        CrestCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(palette.cardElevated),
                                    contentAlignment = Alignment.Center
                                ) {
                                    val art = remember(media.albumArtBytes) {
                                        media.albumArtBytes?.let { runCatching { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }.getOrNull() }
                                    }
                                    if (art != null) Image(art, null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
                                    else Icon(Icons.Rounded.MusicNote, null, tint = palette.textPrimary, modifier = Modifier.size(24.dp))
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(media.title, color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(media.artist.ifBlank { media.appName }, color = palette.textSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(media.appName, color = palette.textMuted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (!media.isPlaying) {
                                            Text(
                                                text = "Paused",
                                                color = palette.accentAmber,
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(palette.accentAmber.copy(alpha = 0.14f))
                                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                }
                                // Corner `×` dismiss button — keeps paused/stopped tracks right here until user taps `×`!
                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (!media.isPlaying) palette.cardElevated else palette.cardElevated.copy(alpha = 0.6f)
                                        )
                                        .clickable {
                                            if (media.packageName == context.packageName) {
                                                com.island.dynamic.tools.music.getOnlineMusicManager(context).stopAndDismiss()
                                            }
                                            hub.coordinator.dismissNowPlayingMedia()
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Dismiss Now Playing",
                                        tint = if (!media.isPlaying) palette.textPrimary else palette.textMuted,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                            val dur = media.durationMs.coerceAtLeast(1000L).toFloat()
                            Spacer(Modifier.height(6.dp))
                            Slider(
                                value = seekPos.coerceIn(0f, dur),
                                onValueChange = { seekPos = it },
                                onValueChangeFinished = { hub.coordinator.sendMediaCommand(MediaCommand.SEEK, seekPos.toLong()) },
                                valueRange = 0f..dur,
                                colors = SliderDefaults.colors(thumbColor = palette.sliderFill, activeTrackColor = palette.sliderFill, inactiveTrackColor = palette.sliderTrack)
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(formatDurationShort(seekPos.toLong()), color = palette.textMuted, fontSize = 10.sp)
                                Text("-${formatDurationShort((media.durationMs - seekPos.toLong()).coerceAtLeast(0L))}", color = palette.textMuted, fontSize = 10.sp)
                            }
                            Spacer(Modifier.height(4.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(onClick = { hub.coordinator.sendMediaCommand(MediaCommand.SHUFFLE_TOGGLE) }) {
                                    Icon(Icons.Rounded.Shuffle, null, tint = if (media.shuffleEnabled) palette.toggleGreen else palette.textSecondary)
                                }
                                IconButton(onClick = { hub.coordinator.sendMediaCommand(MediaCommand.PREVIOUS) }) {
                                    Icon(Icons.Rounded.SkipPrevious, null, tint = palette.textPrimary, modifier = Modifier.size(26.dp))
                                }
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(palette.activePillBg)
                                        .clickable { hub.coordinator.sendMediaCommand(MediaCommand.PLAY_PAUSE) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        if (media.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        null,
                                        tint = palette.activePillFg,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                                IconButton(onClick = { hub.coordinator.sendMediaCommand(MediaCommand.NEXT) }) {
                                    Icon(Icons.Rounded.SkipNext, null, tint = palette.textPrimary, modifier = Modifier.size(26.dp))
                                }
                                IconButton(onClick = { hub.coordinator.sendMediaCommand(MediaCommand.REPEAT_TOGGLE) }) {
                                    Icon(Icons.Rounded.Repeat, null, tint = if (media.repeatMode > 0) palette.toggleGreen else palette.textSecondary)
                                }
                            }
                        }

                        CrestCapsuleSlider(
                            valuePercent = volPct,
                            icon = Icons.Rounded.VolumeUp,
                            readoutText = "${volPct.toInt()}",
                            onValueChange = {
                                volPct = it
                                hub.sendQuickToggle(QuickToggleCommand.MEDIA_VOLUME, it.toInt())
                            },
                            onValueChangeFinished = { hub.sendQuickToggle(QuickToggleCommand.MEDIA_VOLUME, volPct.toInt()) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun TimerToolTab(
    hub: ToolHubManager,
    uiState: IslandUiState,
    isPinned: Boolean,
    onTogglePin: () -> Unit,
    onOpenSettings: () -> Unit,
    onCollapse: () -> Unit
) {
    val palette = LocalCrestPalette.current
    var selectedMode by remember { mutableIntStateOf(0) } // 0=Focus, 1=Pause, 2=Stopwatch
    var customOpen by remember { mutableStateOf(false) }
    var titleInput by remember { mutableStateOf("Focus") }
    var minutesInput by remember { mutableStateOf(uiState.settings.pomodoroFocusMinutes.toString()) }
    val timers = uiState.allActivities.filterIsInstance<LiveActivityItem.TimerActivity>()
    val activeTimer = timers.firstOrNull()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CrestActionHeader(
            title = "Timer",
            subtitle = activeTimer?.title,
            isPinned = isPinned,
            onTogglePin = onTogglePin,
            onOpenSettings = onOpenSettings,
            onCollapse = onCollapse
        )

        // Matches Crest `t_008.jpg` Timer Card
        CrestCard(padding = PaddingValues(12.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .clip(CrestTokens.PillShape)
                        .background(palette.cardElevated)
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    listOf("Focus", "Break", "Watch").forEachIndexed { idx, lbl ->
                        val on = selectedMode == idx
                        Text(
                            lbl,
                            color = if (on) palette.activePillFg else palette.textSecondary,
                            fontSize = 11.sp,
                            fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier
                                .clip(CrestTokens.PillShape)
                                .background(if (on) palette.activePillBg else Color.Transparent)
                                .clickable {
                                    selectedMode = idx
                                    when (idx) {
                                        0 -> hub.coordinator.startTimer("Focus", uiState.settings.pomodoroFocusMinutes * 60)
                                        1 -> hub.coordinator.startTimer("Break", uiState.settings.pomodoroBreakMinutes * 60)
                                        2 -> hub.coordinator.startStopwatch()
                                    }
                                }
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    listOf(15, 25, 45).forEach { mins ->
                        CrestChip("${mins}m", false, onClick = {
                            selectedMode = 0
                            hub.coordinator.startTimer("$mins min Focus", mins * 60)
                        })
                    }
                    IconButton(onClick = { customOpen = !customOpen }, modifier = Modifier.size(24.dp)) {
                        Icon(Icons.Rounded.Edit, "Custom", tint = palette.textSecondary, modifier = Modifier.size(14.dp))
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            val ms = activeTimer?.let { if (it.isStopwatch) it.elapsedMs else it.remainingMs }
                ?: (uiState.settings.pomodoroFocusMinutes * 60_000L)
            val totalMs = activeTimer?.totalMs?.coerceAtLeast(1L) ?: (uiState.settings.pomodoroFocusMinutes * 60_000L)
            val prog = if (activeTimer == null || activeTimer.isStopwatch) 0f else (1f - ms.toFloat() / totalMs).coerceIn(0f, 1f)

            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    formatDurationShort(ms),
                    color = palette.accentAmber,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold
                )
                LinearProgressIndicator(
                    progress = { prog.coerceAtLeast(0.03f) },
                    modifier = Modifier.weight(1f).height(4.dp).clip(CrestTokens.PillShape),
                    color = palette.accentAmber,
                    trackColor = palette.sliderTrack
                )
                if (activeTimer != null) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(palette.cardElevated)
                            .clickable { hub.coordinator.stopTimer(activeTimer.id) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Refresh, "Reset", tint = palette.textSecondary, modifier = Modifier.size(16.dp))
                    }
                }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(palette.activePillBg)
                        .clickable {
                            if (activeTimer == null) {
                                hub.coordinator.startTimer("Focus", uiState.settings.pomodoroFocusMinutes * 60)
                            } else {
                                hub.coordinator.toggleTimerPause(activeTimer.id)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        if (activeTimer == null || activeTimer.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        null,
                        tint = palette.activePillFg,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (customOpen) {
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    CrestInputField(titleInput, { titleInput = it }, "Label", modifier = Modifier.weight(1f))
                    CrestInputField(minutesInput, { minutesInput = it.filter(Char::isDigit) }, "Min", modifier = Modifier.width(64.dp))
                    CrestPrimaryButton("Start", onClick = {
                        val m = minutesInput.toIntOrNull()?.coerceIn(1, 240) ?: 25
                        hub.coordinator.startTimer(titleInput.ifBlank { "$m min Timer" }, m * 60)
                        customOpen = false
                    })
                }
            }
        }

        if (timers.size > 1) {
            timers.drop(1).forEach { t ->
                CrestCard(padding = PaddingValues(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(t.title, color = palette.textPrimary, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        Text(formatDurationShort(if (t.isStopwatch) t.elapsedMs else t.remainingMs), color = palette.accentBlue, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        IconButton(onClick = { hub.coordinator.toggleTimerPause(t.id) }, modifier = Modifier.size(26.dp)) {
                            Icon(if (t.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, null, tint = palette.textPrimary, modifier = Modifier.size(15.dp))
                        }
                        IconButton(onClick = { hub.coordinator.stopTimer(t.id) }, modifier = Modifier.size(26.dp)) {
                            Icon(Icons.Rounded.Stop, null, tint = palette.accentRed, modifier = Modifier.size(15.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TodosToolTab(
    hub: ToolHubManager,
    isPinned: Boolean,
    onTogglePin: () -> Unit,
    onOpenSettings: () -> Unit,
    onCollapse: () -> Unit
) {
    val palette = LocalCrestPalette.current
    val projects by hub.todoProjectsFlow.collectAsState(initial = emptyList())
    val allTasks by hub.allTodosFlow.collectAsState(initial = emptyList())
    var selectedProjId by remember { mutableLongStateOf(0L) }
    val activeProj = projects.firstOrNull { it.id == selectedProjId } ?: projects.firstOrNull()
    var newTaskText by remember { mutableStateOf("") }
    var addingProj by remember { mutableStateOf(false) }
    var newProjText by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CrestActionHeader(
            title = "To-Dos",
            subtitle = activeProj?.let { "${it.name}: ${it.openCount} open" },
            isPinned = isPinned,
            onTogglePin = onTogglePin,
            onOpenSettings = onOpenSettings,
            onCollapse = onCollapse
        )

        // Two-pane Crest master-detail card (`00:48`)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Left: Projects sidebar
            CrestCard(
                modifier = Modifier.weight(0.38f),
                padding = PaddingValues(8.dp)
            ) {
                projects.forEach { proj ->
                    val active = proj.id == activeProj?.id
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (active) palette.cardElevated else Color.Transparent)
                            .clickable { selectedProjId = proj.id }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Text(proj.name, color = palette.textPrimary, fontSize = 11.5.sp, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            if (proj.openCount == 0) "Nothing open" else "${proj.openCount} open",
                            color = palette.textMuted,
                            fontSize = 9.5.sp
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                if (addingProj) {
                    CrestInputField(newProjText, { newProjText = it }, "Project")
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        CrestChip("Save", true, onClick = {
                            hub.addTodoProject(newProjText)
                            newProjText = ""
                            addingProj = false
                        })
                        CrestChip("×", false, onClick = { addingProj = false })
                    }
                } else {
                    Text(
                        "+ New project",
                        color = palette.textSecondary,
                        fontSize = 11.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { addingProj = true }
                            .padding(horizontal = 6.dp, vertical = 5.dp)
                    )
                }
            }

            // Right: Tasks pane
            Column(modifier = Modifier.weight(0.62f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    CrestInputField(newTaskText, { newTaskText = it }, "+ New task...", modifier = Modifier.weight(1f))
                    IconButton(
                        onClick = {
                            if (newTaskText.isNotBlank()) {
                                hub.addTodoTask(activeProj?.id ?: 0L, newTaskText)
                                newTaskText = ""
                            }
                        },
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(palette.activePillBg)
                    ) {
                        Icon(Icons.Rounded.Add, "Add Task", tint = palette.activePillFg, modifier = Modifier.size(16.dp))
                    }
                }

                val projTasks = allTasks.filter { activeProj == null || it.projectId == activeProj.id }
                if (projTasks.isEmpty()) {
                    CrestCard(padding = PaddingValues(14.dp)) {
                        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Nothing open", color = palette.textSecondary, fontSize = 12.sp)
                        }
                    }
                } else {
                    projTasks.forEach { task ->
                        CrestCard(padding = PaddingValues(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(
                                    if (task.completed) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                                    null,
                                    tint = if (task.completed) palette.toggleGreen else palette.textSecondary,
                                    modifier = Modifier.size(18.dp).clickable { hub.toggleTodo(task.id, !task.completed) }
                                )
                                Text(
                                    task.title,
                                    color = if (task.completed) palette.textMuted else palette.textPrimary,
                                    textDecoration = if (task.completed) TextDecoration.LineThrough else TextDecoration.None,
                                    fontSize = 12.sp,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = { hub.deleteTodo(task.id) }, modifier = Modifier.size(22.dp)) {
                                    Icon(Icons.Rounded.Delete, null, tint = palette.textMuted, modifier = Modifier.size(13.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun NotesToolTab(
    hub: ToolHubManager,
    isPinned: Boolean,
    onTogglePin: () -> Unit,
    onNavigateTool: (HubToolId) -> Unit,
    onOpenSettings: () -> Unit,
    onCollapse: () -> Unit
) {
    val palette = LocalCrestPalette.current
    val notes by hub.notesFlow.collectAsState(initial = emptyList())
    var editingNote by remember { mutableStateOf<QuickNoteUi?>(null) }
    var titleField by remember { mutableStateOf("") }
    var bodyField by remember { mutableStateOf("") }
    val wordCount = remember(bodyField) {
        if (bodyField.isBlank()) 0 else bodyField.trim().split(Regex("\\s+")).size
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CrestActionHeader(
            title = "Note",
            subtitle = "${notes.size} saved",
            isPinned = isPinned,
            onTogglePin = onTogglePin,
            onOpenSettings = onOpenSettings,
            onCollapse = onCollapse
        )

        if (notes.isNotEmpty()) {
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                CrestChip("+ New", editingNote == null, onClick = {
                    editingNote = null
                    titleField = ""
                    bodyField = ""
                })
                notes.take(8).forEach { n ->
                    CrestChip(
                        n.title.ifBlank { n.body.take(14) },
                        editingNote?.id == n.id,
                        onClick = {
                            editingNote = n
                            titleField = n.title
                            bodyField = n.body
                        }
                    )
                }
            }
        }

        // Clean full editor (`01:00`) with word count footer
        CrestCard(padding = PaddingValues(10.dp)) {
            CrestInputField(titleField, { titleField = it }, "Title (optional)")
            Spacer(Modifier.height(6.dp))
            CrestInputField(bodyField, { bodyField = it }, "Quick note...", singleLine = false, minHeight = 96.dp)
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("$wordCount ${if (wordCount == 1) "word" else "words"}", color = palette.textMuted, fontSize = 10.5.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (editingNote != null) {
                        IconButton(onClick = {
                            hub.deleteNote(editingNote!!.id)
                            editingNote = null
                            titleField = ""
                            bodyField = ""
                        }, modifier = Modifier.size(26.dp)) {
                            Icon(Icons.Rounded.Delete, "Delete", tint = palette.textMuted, modifier = Modifier.size(15.dp))
                        }
                        CrestChip("→ PDF", false, onClick = {
                            hub.exportNoteViaConverter(editingNote!!, "pdf")
                            onNavigateTool(HubToolId.FILES_CONVERTER)
                        })
                    }
                    IconButton(onClick = { hub.copyPlainText("Note", bodyField) }, modifier = Modifier.size(26.dp)) {
                        Icon(Icons.Rounded.ContentCopy, "Copy", tint = palette.textSecondary, modifier = Modifier.size(14.dp))
                    }
                    CrestPrimaryButton(
                        text = if (editingNote == null) "Save" else "Update",
                        enabled = bodyField.isNotBlank() || titleField.isNotBlank(),
                        onClick = {
                            hub.saveNote(editingNote?.id ?: 0L, titleField.ifBlank { bodyField.lines().firstOrNull()?.take(24) ?: "Note" }, bodyField, editingNote?.pinned ?: false)
                            if (editingNote == null) {
                                titleField = ""
                                bodyField = ""
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun ClipboardToolTab(
    hub: ToolHubManager,
    isPinned: Boolean,
    onTogglePin: () -> Unit,
    onNavigateTool: (HubToolId) -> Unit,
    onOpenSettings: () -> Unit,
    onCollapse: () -> Unit
) {
    val palette = LocalCrestPalette.current
    val items by hub.clipboardManager.itemsFlow.collectAsState(initial = emptyList())
    var filterTab by remember { mutableStateOf("ALL") } // ALL, TEXT, CODE, LINK, IMAGE
    var query by remember { mutableStateOf("") }
    var copiedFeedbackId by remember { mutableLongStateOf(-1L) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CrestActionHeader(
            title = "Clipboard",
            subtitle = "${items.size} items",
            isPinned = isPinned,
            onRefresh = { hub.clipboardManager.captureCurrentClipboard() },
            onTogglePin = onTogglePin,
            onOpenSettings = onOpenSettings,
            onCollapse = onCollapse,
            leadingExtra = {
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("ALL" to "All", "TEXT" to "Text", "CODE" to "Code", "LINK" to "Links", "IMAGE" to "Images").forEach { (key, label) ->
                        CrestChip(label, filterTab == key, onClick = { filterTab = key })
                    }
                }
                Spacer(Modifier.width(4.dp))
            }
        )

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            CrestInputField(query, { query = it }, "Filter clips...", modifier = Modifier.weight(1f))
            CrestChip("Paste Now", true, leadingIcon = Icons.Rounded.ContentPaste, onClick = {
                hub.clipboardManager.captureCurrentClipboard()
            })
            CrestChip("Clear", false, onClick = { hub.clipboardManager.clearUnpinned() })
        }

        val filtered = items.filter {
            (filterTab == "ALL" || it.contentType.equals(filterTab, true)) &&
                (query.isBlank() || it.textContent.contains(query, true))
        }
        if (filtered.isEmpty()) {
            CrestCard {
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("No clipboard entries match", color = palette.textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                    Text("Tap Paste Now or copy text while the Island Hub is open.", color = palette.textSecondary, fontSize = 11.sp)
                }
            }
        } else {
            // 2-column Crest Clipboard grid (`01:36`)
            filtered.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    pair.forEach { clip ->
                        val justCopied = copiedFeedbackId == clip.id
                        CrestCard(
                            padding = PaddingValues(9.dp),
                            borderColor = if (justCopied) palette.toggleGreen else palette.border,
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
                                    hub.clipboardManager.copyItemBack(clip)
                                    copiedFeedbackId = clip.id
                                }
                        ) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    when (clip.contentType) {
                                        "CODE" -> "</> Code"
                                        "LINK" -> "Link"
                                        "IMAGE" -> "Img"
                                        else -> "Aa"
                                    },
                                    color = palette.accentBlue,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Icon(
                                        Icons.Rounded.AutoAwesome,
                                        "Ask AI",
                                        tint = palette.textSecondary,
                                        modifier = Modifier.size(13.dp).clickable {
                                            hub.clipboardManager.copyItemBack(clip)
                                            onNavigateTool(HubToolId.ASK_AI)
                                        }
                                    )
                                    Icon(
                                        Icons.Rounded.PushPin,
                                        "Pin",
                                        tint = if (clip.pinned) palette.toggleGreen else palette.textMuted,
                                        modifier = Modifier.size(13.dp).clickable { hub.clipboardManager.togglePin(clip) }
                                    )
                                    Icon(
                                        Icons.Rounded.Close,
                                        "Delete",
                                        tint = palette.textMuted,
                                        modifier = Modifier.size(13.dp).clickable { hub.clipboardManager.deleteItem(clip.id) }
                                    )
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                if (justCopied) "Copied!" else clip.textContent,
                                color = if (justCopied) palette.toggleGreen else palette.textPrimary,
                                fontSize = 11.5.sp,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShelfToolTab(
    hub: ToolHubManager,
    isPinned: Boolean,
    onTogglePin: () -> Unit,
    onNavigateTool: (HubToolId) -> Unit,
    onOpenSettings: () -> Unit,
    onCollapse: () -> Unit
) {
    val context = LocalContext.current
    val palette = LocalCrestPalette.current
    val items by hub.shelfManager.itemsFlow.collectAsState(initial = emptyList())
    val lan by hub.shelfManager.lanState.collectAsState()
    var snippetText by remember { mutableStateOf("") }

    val hasRegistry = LocalActivityResultRegistryOwner.current != null
    val picker = if (hasRegistry) {
        rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isNotEmpty()) hub.shelfManager.addUris(uris)
        }
    } else null

    val totalBytes = items.sumOf { it.sizeBytes }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CrestActionHeader(
            title = "Shelf",
            subtitle = "${items.size} items • ${formatByteCount(totalBytes)}",
            isPinned = isPinned,
            onTogglePin = onTogglePin,
            onOpenSettings = onOpenSettings,
            onCollapse = onCollapse,
            leadingExtra = {
                CrestPrimaryButton(
                    text = if (lan.running) "Stop QR" else "Send to phone",
                    containerColor = palette.activePillBg,
                    contentColor = palette.activePillFg,
                    onClick = {
                        if (lan.running) hub.shelfManager.stopLanShareServer()
                        else hub.shelfManager.startLanShareServer(items)
                    }
                )
                Spacer(Modifier.width(4.dp))
            }
        )

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            CrestChip("Add File", true, leadingIcon = Icons.Rounded.Add, onClick = {
                if (picker != null) picker.launch(arrayOf("*/*"))
                else launchOverlayHubAction(context, HubToolId.SHELF, HubOverlayAction.PICK_SHELF_FILES, onCollapse)
            })
            CrestChip("Paste Clip", false, leadingIcon = Icons.Rounded.ContentPaste, onClick = {
                hub.shelfManager.pasteFromClipboard()
            })
            if (items.isNotEmpty()) {
                CrestChip("Convert All", false, leadingIcon = Icons.Rounded.SwapHoriz, onClick = {
                    val uris = items.mapNotNull { it.filePath?.let { p ->
                        val f = File(p)
                        if (f.exists()) runCatching { FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f) }.getOrNull() else null
                    } }
                    if (uris.isNotEmpty()) {
                        hub.conversionManager.addUris(uris)
                        onNavigateTool(HubToolId.FILES_CONVERTER)
                    }
                })
                CrestChip("Clear", false, onClick = { hub.shelfManager.clearAll() })
            }
        }

        if (lan.running) {
            CrestCard(borderColor = palette.toggleGreen.copy(alpha = 0.6f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    lan.qrBitmap?.let { bmp ->
                        Image(
                            bmp.asImageBitmap(),
                            contentDescription = "LAN QR Code",
                            modifier = Modifier.size(86.dp).clip(RoundedCornerShape(10.dp))
                        )
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Scan with your phone", color = palette.textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        Text("Phone and device must be on the same Wi-Fi.", color = palette.textSecondary, fontSize = 10.sp)
                        Text(lan.url, color = palette.accentBlue, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            CrestChip("Copy URL", false, leadingIcon = Icons.Rounded.ContentCopy, onClick = {
                                hub.copyPlainText("Shelf LAN URL", lan.url)
                            })
                            CrestChip("Stop", false, onClick = { hub.shelfManager.stopLanShareServer() })
                        }
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            CrestInputField(snippetText, { snippetText = it }, "Quick text snippet for Shelf...", modifier = Modifier.weight(1f))
            CrestPrimaryButton("Pin", enabled = snippetText.isNotBlank(), onClick = {
                hub.shelfManager.addTextItem(snippetText)
                snippetText = ""
            })
        }

        if (items.isEmpty()) {
            CrestCard {
                Column(
                    modifier = Modifier.fillMaxWidth().clickable {
                        if (picker != null) picker.launch(arrayOf("*/*"))
                        else launchOverlayHubAction(context, HubToolId.SHELF, HubOverlayAction.PICK_SHELF_FILES, onCollapse)
                    }.padding(vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Rounded.Inbox, null, tint = palette.textMuted, modifier = Modifier.size(26.dp))
                    Spacer(Modifier.height(5.dp))
                    Text("Pick or paste files here", color = palette.textSecondary, fontSize = 12.sp)
                }
            }
        } else {
            items.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    pair.forEach { item ->
                        CrestCard(padding = PaddingValues(10.dp), modifier = Modifier.weight(1f)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                                Icon(Icons.Rounded.Description, null, tint = palette.accentAmber, modifier = Modifier.size(20.dp))
                                Icon(
                                    Icons.Rounded.Close,
                                    "Remove",
                                    tint = palette.textMuted,
                                    modifier = Modifier.size(14.dp).clickable { hub.shelfManager.removeItem(item.id, item.filePath) }
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(item.label, color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(formatByteCount(item.sizeBytes), color = palette.textMuted, fontSize = 10.sp)
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                CrestChip("Convert", false, onClick = {
                                    val f = item.filePath?.let { File(it) }
                                    if (f != null && f.exists()) {
                                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
                                        hub.conversionManager.addUris(listOf(uri))
                                        onNavigateTool(HubToolId.FILES_CONVERTER)
                                    }
                                })
                            }
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

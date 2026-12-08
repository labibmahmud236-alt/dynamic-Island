package com.island.dynamic.ui.hub.tools

import android.content.Intent
import android.provider.MediaStore
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.island.dynamic.domain.model.HubOverlayAction
import com.island.dynamic.domain.model.HubToolId
import com.island.dynamic.tools.downloader.AudioFormatPreset
import com.island.dynamic.tools.downloader.DownloadMediaCategory
import com.island.dynamic.tools.downloader.DownloaderUrlUtils
import com.island.dynamic.tools.downloader.VideoQualityPreset
import com.island.dynamic.tools.downloader.getVideoDownloadManager
import com.island.dynamic.tools.hub.ToolHubManager
import com.island.dynamic.ui.hub.CrestActionHeader
import com.island.dynamic.ui.hub.CrestCard
import com.island.dynamic.ui.hub.CrestChip
import com.island.dynamic.ui.hub.CrestInputField
import com.island.dynamic.ui.hub.CrestIosSwitch
import com.island.dynamic.ui.hub.CrestPrimaryButton
import com.island.dynamic.ui.hub.LocalCrestPalette
import com.island.dynamic.ui.hub.formatByteCount
import com.island.dynamic.ui.hub.formatDurationShort
import com.island.dynamic.ui.hub.launchOverlayHubAction
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VideoDownloaderTab(
    hub: ToolHubManager,
    isPinned: Boolean,
    onTogglePin: () -> Unit,
    onNavigateTool: (HubToolId) -> Unit,
    onOpenSettings: () -> Unit,
    onCollapse: () -> Unit
) {
    val context = LocalContext.current
    val palette = LocalCrestPalette.current
    val dlManager = remember(context) { getVideoDownloadManager(context) }
    val state by dlManager.state.collectAsState()
    val prefillUrl by dlManager.prefillUrl.collectAsState()

    var subTab by remember { mutableIntStateOf(0) } // 0 = Download, 1 = History & Queue
    var urlInput by remember { mutableStateOf("") }
    var mediaCategory by remember { mutableStateOf(DownloadMediaCategory.VIDEO) }
    var videoQuality by remember { mutableStateOf(VideoQualityPreset.P1080) }
    var audioFormat by remember { mutableStateOf(AudioFormatPreset.MP3_BEST) }
    var isPlaylist by remember { mutableStateOf(false) }
    var useCookies by remember { mutableStateOf(false) }
    var historyFilter by remember { mutableIntStateOf(0) } // 0 = All, 1 = Videos, 2 = Audios

    LaunchedEffect(prefillUrl) {
        val pending = prefillUrl
        if (!pending.isNullOrBlank()) {
            urlInput = pending
            subTab = 0
            dlManager.consumePrefillUrl()
        }
    }

    val hasRegistry = LocalActivityResultRegistryOwner.current != null
    val cookiesPicker = if (hasRegistry) {
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                dlManager.importCookiesFromUri(uri)
                useCookies = true
            }
        }
    } else null

    val processingCount = (if (state.activeTask != null) 1 else 0) + state.queuedTasks.size

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CrestActionHeader(
            title = "Downloader",
            subtitle = if (state.engineVersion.isNotBlank()) "yt-dlp ${state.engineVersion}" else "Multi-site offline engine",
            isPinned = isPinned,
            onRefresh = {
                dlManager.clearPreview()
                if (urlInput.isNotBlank()) dlManager.inspectUrl(urlInput)
            },
            onTogglePin = onTogglePin,
            onOpenSettings = onOpenSettings,
            onCollapse = onCollapse,
            leadingExtra = {
                CrestChip(
                    label = if (state.isUpdatingEngine) "Updating..." else "Update Engine",
                    selected = false,
                    enabled = !state.isUpdatingEngine,
                    leadingIcon = Icons.Rounded.Refresh,
                    onClick = { dlManager.updateYtDlpEngine() }
                )
                Spacer(Modifier.width(4.dp))
            }
        )

        // Two clean inner tabs inside Downloader: Download | History
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(palette.card)
                .border(1.dp, palette.border.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf(
                "Download" to Icons.Rounded.Download,
                (if (processingCount > 0) "History ($processingCount active)" else "History (${state.historyItems.size})") to Icons.Rounded.History
            ).forEachIndexed { idx, (lbl, icon) ->
                val active = subTab == idx
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (active) palette.activePillBg else Color.Transparent)
                        .clickable { subTab = idx }
                        .padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        icon,
                        null,
                        tint = if (active) palette.activePillFg else palette.textSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        lbl,
                        color = if (active) palette.activePillFg else palette.textSecondary,
                        fontSize = 11.5.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }

        if (subTab == 0) {
            // ================= PAGE 1: LINK PASTE, CATEGORY, QUALITY & DOWNLOAD =================

            // Supported sites indicator
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                listOf("YouTube", "TikTok", "Instagram", "Facebook", "Pinterest", "X / 1000+").forEach { site ->
                    val detected = urlInput.isNotBlank() && DownloaderUrlUtils.detectPlatformLabel(urlInput).contains(site.substringBefore(' '), true)
                    CrestChip(site, detected, onClick = {})
                }
            }

            // Link Paste Card
            CrestCard(padding = PaddingValues(10.dp)) {
                Text("Media URL", color = palette.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(5.dp))
                CrestInputField(
                    value = urlInput,
                    onValueChange = { urlInput = it },
                    placeholder = "Paste YouTube, TikTok, IG, FB or Pinterest link...",
                    trailing = {
                        if (urlInput.isNotEmpty()) {
                            Icon(
                                Icons.Rounded.Close,
                                "Clear",
                                tint = palette.textMuted,
                                modifier = Modifier
                                    .size(16.dp)
                                    .clickable {
                                        urlInput = ""
                                        dlManager.clearPreview()
                                    }
                            )
                        }
                    }
                )
                Spacer(Modifier.height(7.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CrestChip(
                        label = "Paste Link",
                        selected = true,
                        leadingIcon = Icons.Rounded.ContentPaste,
                        onClick = {
                            val clip = hub.currentClipboardText()
                            if (clip.isNotBlank()) {
                                urlInput = DownloaderUrlUtils.extractFirstUrl(clip)
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                    CrestChip(
                        label = if (state.isFetchingPreview) "Checking..." else "Check Info",
                        selected = false,
                        enabled = urlInput.isNotBlank() && !state.isFetchingPreview,
                        leadingIcon = Icons.Rounded.Search,
                        onClick = { dlManager.inspectUrl(urlInput) },
                        modifier = Modifier.weight(1f)
                    )
                }

                // URL Preview or Error
                state.preview?.let { p ->
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.cardElevated)
                            .padding(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.CheckCircle, null, tint = palette.toggleGreen, modifier = Modifier.size(16.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(p.title, color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(
                                buildString {
                                    append(p.extractor)
                                    append(" • ")
                                    append(p.uploader)
                                    if (p.durationSec > 0L) {
                                        append(" • ")
                                        append(formatDurationShort(p.durationSec * 1000L))
                                    }
                                },
                                color = palette.textSecondary,
                                fontSize = 10.sp
                            )
                        }
                    }
                }
                state.previewError?.let { err ->
                    Spacer(Modifier.height(6.dp))
                    Text(err, color = palette.accentRed, fontSize = 11.sp)
                }
            }

            // Output Type Selector: Video vs Audio
            CrestCard(padding = PaddingValues(10.dp)) {
                Text("Format Category", color = palette.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    DownloadMediaCategory.entries.forEach { cat ->
                        val active = mediaCategory == cat
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(11.dp))
                                .background(if (active) palette.activePillBg else palette.cardElevated)
                                .border(
                                    1.dp,
                                    if (active) palette.activePillBg else palette.border.copy(alpha = 0.6f),
                                    RoundedCornerShape(11.dp)
                                )
                                .clickable { mediaCategory = cat }
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                if (cat == DownloadMediaCategory.VIDEO) Icons.Rounded.Videocam else Icons.Rounded.Audiotrack,
                                null,
                                tint = if (active) palette.activePillFg else palette.textSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                cat.label,
                                color = if (active) palette.activePillFg else palette.textPrimary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                if (mediaCategory == DownloadMediaCategory.VIDEO) {
                    Text("Video Quality (HD / Resolution)", color = palette.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        VideoQualityPreset.entries.forEach { q ->
                            CrestChip(
                                label = q.displayName,
                                selected = videoQuality == q,
                                onClick = { videoQuality = q }
                            )
                        }
                    }
                } else {
                    Text("Audio Category / Codec", color = palette.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AudioFormatPreset.entries.forEach { fmt ->
                            CrestChip(
                                label = fmt.displayName,
                                selected = audioFormat == fmt,
                                onClick = { audioFormat = fmt }
                            )
                        }
                    }
                }
            }

            // Playlist & Cookies options + Big Start Button
            CrestCard(padding = PaddingValues(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Rounded.QueueMusic, null, tint = palette.textSecondary, modifier = Modifier.size(15.dp))
                        Text("Download full playlist", color = palette.textPrimary, fontSize = 12.sp)
                    }
                    CrestIosSwitch(isPlaylist, onCheckedChange = { isPlaylist = it })
                }
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Use cookies.txt (private/IG/FB links)", color = palette.textPrimary, fontSize = 11.5.sp)
                        Text(
                            if (state.hasCookiesFile) "Cookies file loaded" else "No cookies imported",
                            color = palette.textMuted,
                            fontSize = 10.sp
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        CrestChip(if (state.hasCookiesFile) "Replace" else "Import", false, onClick = {
                            if (cookiesPicker != null) cookiesPicker.launch(arrayOf("text/*", "*/*"))
                            else launchOverlayHubAction(context, HubToolId.VIDEO_DOWNLOADER, HubOverlayAction.PICK_DOWNLOADER_COOKIES, onCollapse)
                        })
                        if (state.hasCookiesFile) {
                            CrestIosSwitch(useCookies, onCheckedChange = { useCookies = it })
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                CrestPrimaryButton(
                    text = if (mediaCategory == DownloadMediaCategory.VIDEO) {
                        "Download Video (${videoQuality.shortLabel})"
                    } else {
                        "Download Audio (${audioFormat.shortLabel})"
                    },
                    enabled = urlInput.isNotBlank(),
                    onClick = {
                        val res = dlManager.enqueueDownload(
                            rawUrl = urlInput,
                            category = mediaCategory,
                            videoQuality = videoQuality,
                            audioFormat = audioFormat,
                            isPlaylist = isPlaylist,
                            useCookies = useCookies
                        )
                        if (res.isSuccess) {
                            subTab = 1 // Jump smoothly to Queue & History so user watches live progress
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (!state.engineMessage.isNullOrBlank()) {
                Text(state.engineMessage!!, color = palette.toggleGreen, fontSize = 11.sp)
            }
        } else {
            // ================= PAGE 2: ACTIVE QUEUE & COMPLETED HISTORY =================

            // Active Download Card
            state.activeTask?.let { active ->
                CrestCard(borderColor = palette.activePillBg.copy(alpha = 0.65f), padding = PaddingValues(10.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(active.title, color = palette.textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${active.statusText} • ${active.qualityBadge}", color = palette.activePillBg, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        }
                        CrestChip("Cancel", false, onClick = { dlManager.cancelActive() })
                    }
                    Spacer(Modifier.height(6.dp))
                    if (active.progress >= 0f) {
                        LinearProgressIndicator(
                            progress = { (active.progress / 100f).coerceIn(0.02f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(4.dp)),
                            color = palette.activePillBg,
                            trackColor = palette.sliderTrack
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(4.dp)),
                            color = palette.activePillBg,
                            trackColor = palette.sliderTrack
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(active.detailLine, color = palette.textMuted, fontSize = 10.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }

            // Waiting Queue Items
            if (state.queuedTasks.isNotEmpty()) {
                Text("Waiting in queue (${state.queuedTasks.size})", color = palette.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                state.queuedTasks.forEach { q ->
                    CrestCard(padding = PaddingValues(9.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(q.title, color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("Queued • ${q.qualityBadge} • ${q.url}", color = palette.textMuted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(onClick = { dlManager.cancelQueued(q.id) }, modifier = Modifier.size(24.dp)) {
                                Icon(Icons.Rounded.Close, "Remove", tint = palette.textMuted, modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }
            }

            if (!state.engineMessage.isNullOrBlank()) {
                CrestCard(containerColor = palette.cardElevated, padding = PaddingValues(9.dp)) {
                    Text(state.engineMessage!!, color = palette.textPrimary, fontSize = 11.sp)
                }
            }

            // Saved History Filter Row
            val videoCount = state.historyItems.count { !it.isAudio }
            val audioCount = state.historyItems.count { it.isAudio }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CrestChip("All (${state.historyItems.size})", historyFilter == 0, onClick = { historyFilter = 0 })
                CrestChip("Videos ($videoCount)", historyFilter == 1, onClick = { historyFilter = 1 })
                CrestChip("Audios ($audioCount)", historyFilter == 2, onClick = { historyFilter = 2 })
                if (state.historyItems.isNotEmpty()) {
                    CrestChip("Clear", false, leadingIcon = Icons.Rounded.Delete, onClick = { dlManager.clearHistory() })
                }
            }

            val visibleHistory = state.historyItems.filter { item ->
                when (historyFilter) {
                    1 -> !item.isAudio
                    2 -> item.isAudio
                    else -> true
                }
            }

            if (visibleHistory.isEmpty() && state.activeTask == null && state.queuedTasks.isEmpty()) {
                CrestCard {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(Icons.Rounded.Download, null, tint = palette.textMuted, modifier = Modifier.size(26.dp))
                        Spacer(Modifier.height(6.dp))
                        Text("No downloads yet", color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Paste any YouTube, TikTok, Instagram, Facebook or Pinterest URL in the Download tab.",
                            color = palette.textSecondary,
                            fontSize = 11.sp
                        )
                        Spacer(Modifier.height(8.dp))
                        CrestPrimaryButton("Go to Download", onClick = { subTab = 0 })
                    }
                }
            } else {
                visibleHistory.forEach { item ->
                    val dateLabel = remember(item.createdAtMs) {
                        SimpleDateFormat("d MMM HH:mm", Locale.getDefault()).format(Date(item.createdAtMs))
                    }
                    CrestCard(padding = PaddingValues(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(palette.cardElevated),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    if (item.isAudio) Icons.Rounded.Audiotrack else Icons.Rounded.Videocam,
                                    null,
                                    tint = if (item.isAudio) palette.toggleGreen else palette.activePillBg,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.name, color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val meta = buildString {
                                    append(item.qualityLabel)
                                    if (item.sizeBytes > 0L) append(" • ${formatByteCount(item.sizeBytes)}")
                                    if (item.durationSec > 0L) append(" • ${formatDurationShort(item.durationSec * 1000L)}")
                                    append(" • $dateLabel")
                                }
                                Text(meta, color = palette.textSecondary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(onClick = {
                                if (dlManager.openHistoryItem(item)) onCollapse()
                            }, modifier = Modifier.size(26.dp)) {
                                Icon(Icons.Rounded.PlayArrow, "Play / Open", tint = palette.activePillBg, modifier = Modifier.size(17.dp))
                            }
                            IconButton(onClick = {
                                dlManager.sendToFileConverter(item)
                                onNavigateTool(HubToolId.FILES_CONVERTER)
                            }, modifier = Modifier.size(26.dp)) {
                                Icon(Icons.Rounded.SwapHoriz, "Convert", tint = palette.textSecondary, modifier = Modifier.size(15.dp))
                            }
                            IconButton(onClick = { dlManager.shareHistoryItem(item) }, modifier = Modifier.size(26.dp)) {
                                Icon(Icons.Rounded.Share, "Share", tint = palette.textSecondary, modifier = Modifier.size(14.dp))
                            }
                            IconButton(onClick = { dlManager.removeHistoryItem(item.id) }, modifier = Modifier.size(24.dp)) {
                                Icon(Icons.Rounded.Close, "Remove", tint = palette.textMuted, modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

package com.island.dynamic.ui.hub.tools

import android.content.Intent
import android.provider.MediaStore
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
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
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
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.island.dynamic.R
import com.island.dynamic.domain.model.HubOverlayAction
import com.island.dynamic.domain.model.HubToolId
import com.island.dynamic.tools.downloader.AudioFormatPreset
import com.island.dynamic.tools.downloader.DownloadMediaCategory
import com.island.dynamic.tools.downloader.DownloaderUrlUtils
import com.island.dynamic.tools.downloader.MediaStoreSaver
import com.island.dynamic.tools.downloader.PlaylistEntryItem
import com.island.dynamic.tools.downloader.PlaylistPreview
import com.island.dynamic.tools.downloader.VideoQualityPreset
import com.island.dynamic.tools.downloader.getVideoDownloadManager
import com.island.dynamic.tools.hub.ToolHubManager
import com.island.dynamic.tools.music.ArtworkCache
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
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
    var autoLoadedPlaylistUrl by remember { mutableStateOf("") }

    LaunchedEffect(prefillUrl) {
        val pending = prefillUrl
        if (!pending.isNullOrBlank()) {
            urlInput = pending
            subTab = 0
            dlManager.consumePrefillUrl()
            if (DownloaderUrlUtils.isPlaylistUrl(pending)) {
                autoLoadedPlaylistUrl = DownloaderUrlUtils.extractFirstUrl(pending)
                dlManager.loadPlaylistPreview(pending)
            }
        }
    }

    // Automatically load playlist items whenever a playlist URL is pasted (via button OR keyboard!)
    LaunchedEffect(urlInput) {
        val clean = DownloaderUrlUtils.extractFirstUrl(urlInput)
        if (clean.isBlank()) {
            autoLoadedPlaylistUrl = ""
        } else if (DownloaderUrlUtils.isPlaylistUrl(clean) && clean != autoLoadedPlaylistUrl) {
            kotlinx.coroutines.delay(350L)
            if (DownloaderUrlUtils.extractFirstUrl(urlInput) == clean) {
                autoLoadedPlaylistUrl = clean
                dlManager.loadPlaylistPreview(clean)
            }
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
            val looksLikePlaylist = remember(urlInput) { DownloaderUrlUtils.isPlaylistUrl(urlInput) }
            val activePlaylist = state.playlistPreview

            CrestCard(padding = PaddingValues(10.dp)) {
                Text("Media URL", color = palette.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(5.dp))
                CrestInputField(
                    value = urlInput,
                    onValueChange = { urlInput = it },
                    placeholder = "Paste YouTube video/playlist, TikTok, IG, FB or Pinterest link...",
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
                                val extracted = DownloaderUrlUtils.extractFirstUrl(clip)
                                urlInput = extracted
                                if (DownloaderUrlUtils.isPlaylistUrl(extracted)) {
                                    dlManager.loadPlaylistPreview(extracted)
                                }
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                    CrestChip(
                        label = when {
                            state.isLoadingPlaylist -> "Loading..."
                            state.isFetchingPreview -> "Checking..."
                            looksLikePlaylist -> stringResource(R.string.dl_load_playlist_btn)
                            else -> "Check Info"
                        },
                        selected = looksLikePlaylist && activePlaylist == null,
                        enabled = urlInput.isNotBlank() && !state.isFetchingPreview && !state.isLoadingPlaylist,
                        leadingIcon = if (looksLikePlaylist) Icons.Rounded.QueueMusic else Icons.Rounded.Search,
                        onClick = {
                            if (looksLikePlaylist) {
                                dlManager.loadPlaylistPreview(urlInput)
                            } else {
                                dlManager.inspectUrl(urlInput)
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                // Loading Playlist Spinner
                if (state.isLoadingPlaylist) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.cardElevated)
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = palette.activePillBg,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = stringResource(R.string.dl_loading_playlist),
                            color = palette.textPrimary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                // URL Preview (with real thumbnail!) or Error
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
                        DownloaderThumbnailBox(
                            cacheKey = "preview_${p.url.hashCode()}",
                            localThumbPath = "",
                            localMediaUri = "",
                            remoteThumbUrl = p.thumbnailUrl.ifBlank { DownloaderUrlUtils.deriveYoutubeThumbnailUrl(p.url) },
                            isAudio = mediaCategory == DownloadMediaCategory.AUDIO,
                            durationSec = p.durationSec,
                            width = 58.dp,
                            height = 42.dp
                        )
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
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                val errLine = state.playlistError ?: state.previewError
                if (!errLine.isNullOrBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(errLine, color = palette.accentRed, fontSize = 11.sp)
                }
            }

            // ================= INTERACTIVE PLAYLIST ITEM PICKER (THUMBNAILS + CHECKBOXES) =================
            if (activePlaylist != null) {
                PlaylistSelectionCard(
                    playlist = activePlaylist,
                    selectedIds = state.selectedPlaylistIds,
                    onToggleItem = { dlManager.togglePlaylistItem(it) },
                    onSelectAll = { dlManager.selectAllPlaylistItems() },
                    onDeselectAll = { dlManager.deselectAllPlaylistItems() },
                    onDismiss = { dlManager.clearPlaylistPreview() }
                )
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
                if (activePlaylist == null) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Rounded.QueueMusic, null, tint = palette.textSecondary, modifier = Modifier.size(15.dp))
                            Text("Download full playlist", color = palette.textPrimary, fontSize = 12.sp)
                        }
                        CrestIosSwitch(isPlaylist, onCheckedChange = { isPlaylist = it })
                    }
                    Spacer(Modifier.height(6.dp))
                }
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
                val selectedPlaylistCount = if (activePlaylist != null) {
                    activePlaylist.items.count { it.id in state.selectedPlaylistIds }
                } else 0
                val primaryBtnText = when {
                    activePlaylist != null && selectedPlaylistCount == 0 ->
                        stringResource(R.string.dl_playlist_select_one_hint)
                    activePlaylist != null && mediaCategory == DownloadMediaCategory.VIDEO ->
                        stringResource(R.string.dl_playlist_download_videos, selectedPlaylistCount, videoQuality.shortLabel)
                    activePlaylist != null ->
                        stringResource(R.string.dl_playlist_download_audios, selectedPlaylistCount, audioFormat.shortLabel)
                    mediaCategory == DownloadMediaCategory.VIDEO ->
                        "Download Video (${videoQuality.shortLabel})"
                    else ->
                        "Download Audio (${audioFormat.shortLabel})"
                }
                CrestPrimaryButton(
                    text = primaryBtnText,
                    enabled = if (activePlaylist != null) selectedPlaylistCount > 0 else urlInput.isNotBlank(),
                    onClick = {
                        if (activePlaylist != null) {
                            val res = dlManager.enqueueSelectedPlaylistItems(
                                category = mediaCategory,
                                videoQuality = videoQuality,
                                audioFormat = audioFormat,
                                useCookies = useCookies
                            )
                            if (res.isSuccess) {
                                dlManager.clearPlaylistPreview()
                                subTab = 1
                            }
                        } else {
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

            // Active Download Card (with real cover thumbnail!)
            state.activeTask?.let { active ->
                CrestCard(borderColor = palette.activePillBg.copy(alpha = 0.65f), padding = PaddingValues(10.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        DownloaderThumbnailBox(
                            cacheKey = "active_${active.id}",
                            localThumbPath = "",
                            localMediaUri = "",
                            remoteThumbUrl = active.thumbnailUrl.ifBlank { DownloaderUrlUtils.deriveYoutubeThumbnailUrl(active.url) },
                            isAudio = active.category == DownloadMediaCategory.AUDIO,
                            durationSec = 0L,
                            width = 52.dp,
                            height = 38.dp
                        )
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

            // Waiting Queue Items (with real thumbnails!)
            if (state.queuedTasks.isNotEmpty()) {
                Text("Waiting in queue (${state.queuedTasks.size})", color = palette.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                state.queuedTasks.forEach { q ->
                    CrestCard(padding = PaddingValues(9.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DownloaderThumbnailBox(
                                cacheKey = "queue_${q.id}",
                                localThumbPath = "",
                                localMediaUri = "",
                                remoteThumbUrl = q.thumbnailUrl.ifBlank { DownloaderUrlUtils.deriveYoutubeThumbnailUrl(q.url) },
                                isAudio = q.category == DownloadMediaCategory.AUDIO,
                                durationSec = 0L,
                                width = 46.dp,
                                height = 34.dp
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(q.title, color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("Queued • ${q.qualityBadge} • ${q.detailLine}", color = palette.textMuted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                    CrestCard(padding = PaddingValues(9.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DownloaderThumbnailBox(
                                cacheKey = "hist_${item.id}",
                                localThumbPath = item.localThumbPath,
                                localMediaUri = item.uri,
                                remoteThumbUrl = item.thumbnailUrl.ifBlank {
                                    DownloaderUrlUtils.deriveYoutubeThumbnailUrl(item.sourceUrl, item.name)
                                },
                                isAudio = item.isAudio,
                                durationSec = item.durationSec,
                                width = 62.dp,
                                height = 44.dp,
                                onClick = {
                                    if (dlManager.openHistoryItem(item)) onCollapse()
                                }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.name, color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                val meta = buildString {
                                    append(item.qualityLabel)
                                    if (item.sizeBytes > 0L) append(" • ${formatByteCount(item.sizeBytes)}")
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

/**
 * Interactive YouTube / Media Playlist Picker card inside Dynamic Island Downloader:
 * displays every video/song/gojol with its real thumbnail, title, duration, and a checkbox
 * (all checked by default so users can simply uncheck any items they don't want to download).
 */
@Composable
private fun PlaylistSelectionCard(
    playlist: PlaylistPreview,
    selectedIds: Set<String>,
    onToggleItem: (String) -> Unit,
    onSelectAll: () -> Unit,
    onDeselectAll: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalCrestPalette.current
    val totalCount = playlist.items.size
    val selectedCount = playlist.items.count { it.id in selectedIds }
    val allSelected = totalCount > 0 && selectedCount == totalCount

    CrestCard(
        borderColor = palette.activePillBg.copy(alpha = 0.55f),
        padding = PaddingValues(10.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            // Playlist Title + Dismiss
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.QueueMusic,
                    contentDescription = null,
                    tint = palette.activePillBg,
                    modifier = Modifier.size(16.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = playlist.title,
                        color = palette.textPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(R.string.dl_playlist_hint),
                        color = palette.textMuted,
                        fontSize = 10.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Close playlist",
                    tint = palette.textMuted,
                    modifier = Modifier
                        .size(18.dp)
                        .clickable(onClick = onDismiss)
                )
            }

            // Selection Count Badge + Select All / Deselect All
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.activePillBg.copy(alpha = 0.16f))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = stringResource(R.string.dl_playlist_selected_count, selectedCount, totalCount),
                        color = palette.activePillBg,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CrestChip(
                        label = if (allSelected) {
                            stringResource(R.string.dl_playlist_deselect_all)
                        } else {
                            stringResource(R.string.dl_playlist_select_all)
                        },
                        selected = allSelected,
                        onClick = { if (allSelected) onDeselectAll() else onSelectAll() }
                    )
                }
            }

            // Scrollable Checklist of Playlist Videos / Songs / Gojols with Real Thumbnails
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.cardElevated.copy(alpha = 0.55f))
                    .border(1.dp, palette.border.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                    .verticalScroll(rememberScrollState())
                    .padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                playlist.items.forEachIndexed { idx, entry ->
                    val checked = entry.id in selectedIds
                    PlaylistCheckableRow(
                        index = idx + 1,
                        entry = entry,
                        checked = checked,
                        onToggle = { onToggleItem(entry.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun PlaylistCheckableRow(
    index: Int,
    entry: PlaylistEntryItem,
    checked: Boolean,
    onToggle: () -> Unit
) {
    val palette = LocalCrestPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(9.dp))
            .background(if (checked) palette.card else palette.card.copy(alpha = 0.52f))
            .border(
                1.dp,
                if (checked) palette.activePillBg.copy(alpha = 0.40f) else palette.border.copy(alpha = 0.28f),
                RoundedCornerShape(9.dp)
            )
            .clickable(onClick = onToggle)
            .padding(horizontal = 7.dp, vertical = 6.dp)
            .alpha(if (checked) 1f else 0.54f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Icon(
            imageVector = if (checked) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
            contentDescription = null,
            tint = if (checked) palette.activePillBg else palette.textMuted,
            modifier = Modifier.size(19.dp)
        )
        DownloaderThumbnailBox(
            cacheKey = "pl_${entry.id}",
            localThumbPath = "",
            localMediaUri = "",
            remoteThumbUrl = entry.thumbnailUrl.ifBlank { DownloaderUrlUtils.deriveYoutubeThumbnailUrl(entry.url) },
            isAudio = false,
            durationSec = entry.durationSec,
            width = 52.dp,
            height = 36.dp
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = "$index. ${entry.title}",
                color = palette.textPrimary,
                fontSize = 11.5.sp,
                fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            val sub = listOf(entry.artist, entry.durationText)
                .filter { it.isNotBlank() && it != "0:00" }
                .joinToString(" • ")
            if (sub.isNotBlank()) {
                Text(
                    text = sub,
                    color = palette.textMuted,
                    fontSize = 9.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Snaptube / VidMate-style resilient thumbnail box that resolves cover art via a 4-tier cascade:
 * 1. Persistent local JPEG thumbnail (`localThumbPath` saved on download — 100% offline forever!)
 * 2. Local MediaStore video frame / embedded audio cover art (`localMediaUri` — lights up older items too!)
 * 3. Remote CDN thumbnail URL (`remoteThumbUrl`, e.g. YouTube `hqdefault.jpg` / yt-dlp thumbnail)
 * 4. Clean themed Audio/Video fallback icon while loading or if unavailable.
 */
@Composable
private fun DownloaderThumbnailBox(
    cacheKey: String,
    localThumbPath: String,
    localMediaUri: String,
    remoteThumbUrl: String,
    isAudio: Boolean,
    durationSec: Long,
    width: Dp,
    height: Dp,
    onClick: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val palette = LocalCrestPalette.current
    val effectiveKey = remember(cacheKey, localThumbPath, localMediaUri, remoteThumbUrl) {
        if (localThumbPath.isNotBlank()) "dlf:$localThumbPath"
        else if (localMediaUri.isNotBlank()) "dlu:$localMediaUri|$remoteThumbUrl"
        else if (remoteThumbUrl.isNotBlank()) remoteThumbUrl
        else cacheKey
    }

    val bmp by produceState<ImageBitmap?>(
        initialValue = ArtworkCache.peek(effectiveKey)?.asImageBitmap(),
        key1 = effectiveKey
    ) {
        val cached = ArtworkCache.peek(effectiveKey)
        if (cached != null) {
            value = cached.asImageBitmap()
            return@produceState
        }
        val loaded = withContext(Dispatchers.IO) {
            // Tier 1: Local saved JPEG thumbnail
            val fromFile = if (localThumbPath.isNotBlank()) {
                MediaStoreSaver.decodeScaledBitmapFile(File(localThumbPath), maxDimPx = 320)
            } else null
            if (fromFile != null) return@withContext fromFile

            // Tier 2: Real video frame / embedded ID3 cover art from saved MediaStore URI
            val fromUri = if (localMediaUri.isNotBlank()) {
                MediaStoreSaver.loadBitmapFromLocalMediaUri(context, localMediaUri, isAudio = isAudio, maxDimPx = 320)
            } else null
            if (fromUri != null) return@withContext fromUri

            // Tier 3: Remote thumbnail URL (YouTube / yt-dlp / playlist entry)
            if (remoteThumbUrl.isNotBlank()) {
                ArtworkCache.loadBitmap(remoteThumbUrl, maxSizePx = 320)
            } else null
        }
        if (loaded != null) {
            ArtworkCache.put(effectiveKey, loaded)
            value = loaded.asImageBitmap()
        } else {
            value = null
        }
    }

    val baseMod = Modifier
        .size(width = width, height = height)
        .clip(RoundedCornerShape(8.dp))
        .background(palette.cardElevated)
        .border(1.dp, palette.border.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
    val finalMod = if (onClick != null) baseMod.clickable(onClick = onClick) else baseMod

    Box(
        modifier = finalMod,
        contentAlignment = Alignment.Center
    ) {
        val img = bmp
        if (img != null) {
            Image(
                bitmap = img,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = if (isAudio) Icons.Rounded.Audiotrack else Icons.Rounded.Videocam,
                contentDescription = null,
                tint = if (isAudio) palette.toggleGreen else palette.activePillBg,
                modifier = Modifier.size(18.dp)
            )
        }

        // Subtle Snaptube-style corner badge (duration or Audio/Video indicator)
        val badgeText = when {
            durationSec > 0L -> formatDurationShort(durationSec * 1000L)
            isAudio -> "MP3"
            else -> ""
        }
        if (badgeText.isNotBlank()) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(2.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.Black.copy(alpha = 0.72f))
                    .padding(horizontal = 3.5.dp, vertical = 1.dp)
            ) {
                Text(
                    text = badgeText,
                    color = Color.White,
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
    }
}

package com.island.dynamic.ui.hub.tools

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SortByAlpha
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.island.dynamic.R
import com.island.dynamic.data.repository.MediaCommand
import com.island.dynamic.domain.model.HubOverlayAction
import com.island.dynamic.domain.model.HubToolId
import com.island.dynamic.domain.model.LiveActivityItem
import com.island.dynamic.tools.hub.ToolHubManager
import com.island.dynamic.tools.music.ArtworkCache
import com.island.dynamic.tools.music.DeviceMediaItem
import com.island.dynamic.tools.music.DeviceMediaSortOrder
import com.island.dynamic.tools.music.LocalDeviceMediaRepository
import com.island.dynamic.tools.music.getOnlineMusicManager
import com.island.dynamic.ui.hub.CrestCard
import com.island.dynamic.ui.hub.CrestPrimaryButton
import com.island.dynamic.ui.hub.LocalCrestPalette
import com.island.dynamic.ui.hub.formatByteCount
import com.island.dynamic.ui.hub.launchOverlayHubAction

@Composable
internal fun DeviceMediaBrowserSection(
    hub: ToolHubManager,
    activeMedia: LiveActivityItem.MediaActivity?,
    refreshNonce: Int,
    onJumpToPlayer: () -> Unit,
    onCollapse: () -> Unit
) {
    val context = LocalContext.current
    val palette = LocalCrestPalette.current
    val musicManager = remember(context) { getOnlineMusicManager(context) }
    val musicState by musicManager.state.collectAsState()

    // 0 = Audio files, 1 = Video files
    var mediaSubTab by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var sortOrder by remember { mutableStateOf(DeviceMediaSortOrder.NEWEST) }
    var permTrigger by remember { mutableIntStateOf(0) }

    val hasRegistry = LocalActivityResultRegistryOwner.current != null
    val permLauncher = if (hasRegistry) {
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            permTrigger += 1
        }
    } else null

    val hasAudioPerm = remember(permTrigger, refreshNonce) {
        LocalDeviceMediaRepository.hasAudioReadPermission(context)
    }
    val hasVideoPerm = remember(permTrigger, refreshNonce) {
        LocalDeviceMediaRepository.hasVideoReadPermission(context)
    }

    var audioItems by remember { mutableStateOf<List<DeviceMediaItem>>(emptyList()) }
    var videoItems by remember { mutableStateOf<List<DeviceMediaItem>>(emptyList()) }
    var isScanningAudio by remember { mutableStateOf(false) }
    var isScanningVideo by remember { mutableStateOf(false) }

    LaunchedEffect(hasAudioPerm, refreshNonce, permTrigger) {
        if (hasAudioPerm) {
            isScanningAudio = true
            audioItems = LocalDeviceMediaRepository.scanDeviceAudio(context)
            isScanningAudio = false
        } else {
            audioItems = emptyList()
        }
    }

    LaunchedEffect(hasVideoPerm, refreshNonce, permTrigger) {
        if (hasVideoPerm) {
            isScanningVideo = true
            videoItems = LocalDeviceMediaRepository.scanDeviceVideos(context)
            isScanningVideo = false
        } else {
            videoItems = emptyList()
        }
    }

    val filteredAudio = remember(audioItems, searchQuery, sortOrder) {
        LocalDeviceMediaRepository.filterAndSortItems(audioItems, searchQuery, sortOrder)
    }
    val filteredVideo = remember(videoItems, searchQuery, sortOrder) {
        LocalDeviceMediaRepository.filterAndSortItems(videoItems, searchQuery, sortOrder)
    }

    val activeHasPerm = if (mediaSubTab == 0) hasAudioPerm else hasVideoPerm
    val activeScanning = if (mediaSubTab == 0) isScanningAudio else isScanningVideo
    val activeItems = if (mediaSubTab == 0) filteredAudio else filteredVideo
    val activeRawCount = if (mediaSubTab == 0) audioItems.size else videoItems.size

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        // Sub-Tab Switcher inside My Media: Audio (N) | Video (M)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(11.dp))
                .background(palette.card)
                .border(1.dp, palette.border.copy(alpha = 0.5f), RoundedCornerShape(11.dp))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            listOf(
                Triple(stringResource(R.string.now_playing_subtab_audio, audioItems.size), Icons.Rounded.LibraryMusic, 0),
                Triple(stringResource(R.string.now_playing_subtab_video, videoItems.size), Icons.Rounded.VideoLibrary, 1)
            ).forEach { (label, icon, idx) ->
                val active = mediaSubTab == idx
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (active) palette.activePillBg else Color.Transparent)
                        .clickable { mediaSubTab = idx }
                        .padding(vertical = 6.dp, horizontal = 6.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = if (active) palette.activePillFg else palette.textSecondary,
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

        if (!activeHasPerm) {
            CrestCard(padding = PaddingValues(14.dp)) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        tint = palette.activePillBg,
                        modifier = Modifier.size(30.dp)
                    )
                    Text(
                        text = stringResource(R.string.now_playing_perm_title),
                        color = palette.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = stringResource(R.string.now_playing_perm_desc),
                        color = palette.textSecondary,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        textAlign = TextAlign.Center
                    )
                    CrestPrimaryButton(
                        text = stringResource(R.string.now_playing_perm_grant_btn),
                        onClick = {
                            if (permLauncher != null) {
                                permLauncher.launch(LocalDeviceMediaRepository.requiredMediaPermissions())
                            } else {
                                launchOverlayHubAction(
                                    context = context,
                                    tool = HubToolId.NOW_PLAYING,
                                    action = HubOverlayAction.REQUEST_MEDIA_STORAGE_PERMISSION,
                                    onCollapse = onCollapse
                                )
                            }
                        }
                    )
                }
            }
            Spacer(Modifier.weight(1f))
        } else {
            // Search & Sort row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.cardElevated)
                        .border(1.dp, palette.border.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 9.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Search, contentDescription = null, tint = palette.textMuted, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(6.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = stringResource(R.string.now_playing_search_hint),
                                color = palette.textMuted,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            textStyle = TextStyle(color = palette.textPrimary, fontSize = 12.sp),
                            cursorBrush = SolidColor(palette.activePillBg),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (searchQuery.isNotEmpty()) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Clear",
                            tint = palette.textMuted,
                            modifier = Modifier
                                .size(15.dp)
                                .clickable { searchQuery = "" }
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.card)
                        .border(1.dp, palette.border.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                        .clickable {
                            sortOrder = if (sortOrder == DeviceMediaSortOrder.NEWEST) {
                                DeviceMediaSortOrder.NAME_ASC
                            } else {
                                DeviceMediaSortOrder.NEWEST
                            }
                        }
                        .padding(horizontal = 8.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = if (sortOrder == DeviceMediaSortOrder.NEWEST) Icons.Rounded.Schedule else Icons.Rounded.SortByAlpha,
                        contentDescription = null,
                        tint = palette.activePillBg,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = if (sortOrder == DeviceMediaSortOrder.NEWEST) {
                            stringResource(R.string.now_playing_sort_newest)
                        } else {
                            stringResource(R.string.now_playing_sort_az)
                        },
                        color = palette.textPrimary,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }

            // Virtualized 60fps Media List (handles thousands of songs & videos on phone + SD card smoothly!)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when {
                    activeScanning && activeItems.isEmpty() -> {
                        CrestCard {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 14.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(
                                    color = palette.activePillBg,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (mediaSubTab == 0) {
                                        stringResource(R.string.now_playing_scanning_audio)
                                    } else {
                                        stringResource(R.string.now_playing_scanning_video)
                                    },
                                    color = palette.textSecondary,
                                    fontSize = 11.5.sp
                                )
                            }
                        }
                    }
                    activeItems.isEmpty() -> {
                        CrestCard {
                            Text(
                                text = when {
                                    activeRawCount > 0 && searchQuery.isNotBlank() -> stringResource(R.string.now_playing_empty_search)
                                    mediaSubTab == 0 -> stringResource(R.string.now_playing_empty_audio)
                                    else -> stringResource(R.string.now_playing_empty_video)
                                },
                                color = palette.textSecondary,
                                fontSize = 11.5.sp,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        }
                    }
                    else -> {
                        val queueTracks = remember(activeItems) { activeItems.map { it.toMusicTrack() } }
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            contentPadding = PaddingValues(bottom = 4.dp)
                        ) {
                            itemsIndexed(
                                items = activeItems,
                                key = { _, item -> item.contentUri }
                            ) { idx, item ->
                                val isCurrent = musicState.currentTrack?.videoId == item.trackId
                                val isPlaying = isCurrent && musicState.isPlaying
                                DeviceMediaRow(
                                    item = item,
                                    indexNumber = idx + 1,
                                    isCurrent = isCurrent,
                                    isPlaying = isPlaying,
                                    onPlayInIsland = {
                                        val selectedTrack = queueTracks.getOrNull(idx) ?: item.toMusicTrack()
                                        musicManager.playTrack(selectedTrack, queueTracks)
                                    },
                                    onWatchExternalVideo = if (item.isVideo) {
                                        {
                                            val opened = runCatching {
                                                val intent = Intent(Intent.ACTION_VIEW).apply {
                                                    setDataAndType(Uri.parse(item.contentUri), "video/*")
                                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                }
                                                context.startActivity(intent)
                                                true
                                            }.getOrDefault(false)
                                            if (opened) {
                                                onCollapse()
                                            } else {
                                                Toast.makeText(context, "No video player app available", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    } else null
                                )
                            }
                        }
                    }
                }
            }
        }

        // Compact Mini Now-Playing Bar so user can jump straight to Page 0 (timeline & volume) in 1 tap!
        if (activeMedia != null) {
            DeviceMiniNowPlayingBar(
                media = activeMedia,
                onOpenPlayer = onJumpToPlayer,
                onPlayPause = { hub.coordinator.sendMediaCommand(MediaCommand.PLAY_PAUSE) },
                onNext = { hub.coordinator.sendMediaCommand(MediaCommand.NEXT) }
            )
        }
    }
}

@Composable
private fun DeviceMediaThumbnail(
    item: DeviceMediaItem,
    isPlaying: Boolean
) {
    val context = LocalContext.current
    val palette = LocalCrestPalette.current
    val artBmp by produceState<ImageBitmap?>(
        initialValue = ArtworkCache.peek(item.artworkCacheKey)?.asImageBitmap(),
        key1 = item.contentUri
    ) {
        val loaded = LocalDeviceMediaRepository.loadThumbnailForItem(context, item)
        value = loaded?.asImageBitmap()
    }

    val boxModifier = if (item.isVideo) {
        Modifier
            .width(64.dp)
            .height(44.dp)
    } else {
        Modifier.size(46.dp)
    }

    Box(
        modifier = boxModifier
            .clip(RoundedCornerShape(9.dp))
            .background(palette.cardElevated)
            .border(
                width = if (isPlaying) 1.5.dp else 1.dp,
                color = if (isPlaying) palette.activePillBg else palette.border.copy(alpha = 0.5f),
                shape = RoundedCornerShape(9.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        if (artBmp != null) {
            Image(
                bitmap = artBmp!!,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = if (item.isVideo) Icons.Rounded.Videocam else Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = palette.textMuted,
                modifier = Modifier.size(20.dp)
            )
        }

        if (item.isVideo && item.durationText.isNotBlank()) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(2.5.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xCC0D1014))
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            ) {
                Text(
                    text = item.durationText,
                    color = Color.White,
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }

        if (isPlaying) {
            Box(
                modifier = Modifier
                    .align(if (item.isVideo) Alignment.TopStart else Alignment.BottomEnd)
                    .padding(3.dp)
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(palette.activePillBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = palette.activePillFg,
                    modifier = Modifier.size(11.dp)
                )
            }
        }
    }
}

@Composable
private fun DeviceMediaRow(
    item: DeviceMediaItem,
    indexNumber: Int,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onPlayInIsland: () -> Unit,
    onWatchExternalVideo: (() -> Unit)?
) {
    val palette = LocalCrestPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (isCurrent) palette.cardElevated else palette.card)
            .border(
                width = 1.dp,
                color = if (isCurrent) palette.activePillBg.copy(alpha = 0.8f) else palette.border.copy(alpha = 0.45f),
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onPlayInIsland)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "$indexNumber",
            color = if (isCurrent) palette.activePillBg else palette.textMuted,
            fontSize = 10.sp,
            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
            modifier = Modifier.width(20.dp)
        )
        DeviceMediaThumbnail(item = item, isPlaying = isPlaying)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = item.title,
                color = if (isCurrent) palette.activePillBg else palette.textPrimary,
                fontSize = 12.sp,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val cleanArtist = item.artist.trim()
                .takeUnless { it.isBlank() || it.equals("<unknown>", ignoreCase = true) || it.equals("unknown", ignoreCase = true) }
                .orEmpty()
            val metaLine = if (item.isVideo) {
                listOf(
                    item.folderName,
                    item.resolution,
                    if (item.sizeBytes > 0L) formatByteCount(item.sizeBytes) else ""
                ).filter { it.isNotBlank() }.joinToString(" • ")
            } else {
                listOf(
                    cleanArtist,
                    item.folderName,
                    item.durationText
                ).filter { it.isNotBlank() }.joinToString(" • ")
            }
            Text(
                text = metaLine.ifBlank { if (item.isVideo) stringResource(R.string.now_playing_video_audio_tag) else "Local Audio" },
                color = palette.textSecondary,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (onWatchExternalVideo != null) {
            IconButton(
                onClick = onWatchExternalVideo,
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.OpenInNew,
                    contentDescription = stringResource(R.string.now_playing_watch_video_cd),
                    tint = palette.textSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(if (isCurrent) palette.activePillBg else palette.cardElevated)
                .clickable(onClick = onPlayInIsland),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isPlaying) Icons.Rounded.GraphicEq else Icons.Rounded.PlayArrow,
                contentDescription = "Play",
                tint = if (isCurrent) palette.activePillFg else palette.textPrimary,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun DeviceMiniNowPlayingBar(
    media: LiveActivityItem.MediaActivity,
    onOpenPlayer: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit
) {
    val palette = LocalCrestPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(11.dp))
            .background(palette.cardElevated)
            .border(1.dp, palette.activePillBg.copy(alpha = 0.45f), RoundedCornerShape(11.dp))
            .clickable(onClick = onOpenPlayer)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(palette.card),
            contentAlignment = Alignment.Center
        ) {
            val art = remember(media.albumArtBytes) {
                media.albumArtBytes?.let { runCatching { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }.getOrNull() }
            }
            if (art != null) {
                Image(art, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = palette.textMuted, modifier = Modifier.size(16.dp))
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = media.title,
                color = palette.textPrimary,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = media.artist.ifBlank { media.appName },
                color = palette.textSecondary,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(palette.activePillBg)
                .clickable(onClick = onPlayPause),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (media.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = "Play or Pause",
                tint = palette.activePillFg,
                modifier = Modifier.size(16.dp)
            )
        }
        IconButton(onClick = onNext, modifier = Modifier.size(26.dp)) {
            Icon(Icons.Rounded.SkipNext, contentDescription = "Next", tint = palette.textPrimary, modifier = Modifier.size(18.dp))
        }
    }
}

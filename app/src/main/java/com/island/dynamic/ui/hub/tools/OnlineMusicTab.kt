package com.island.dynamic.ui.hub.tools

import android.content.ClipboardManager
import android.widget.Toast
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.island.dynamic.R
import com.island.dynamic.domain.model.HubToolId
import com.island.dynamic.tools.hub.ToolHubManager
import com.island.dynamic.tools.music.ArtworkCache
import com.island.dynamic.tools.music.MusicFormatUtils
import com.island.dynamic.tools.music.MusicPlayerUiState
import com.island.dynamic.tools.music.MusicPlaylistCard
import com.island.dynamic.tools.music.MusicQualityPref
import com.island.dynamic.tools.music.MusicRepeatMode
import com.island.dynamic.tools.music.MusicSearchFilter
import com.island.dynamic.tools.music.MusicTrack
import com.island.dynamic.tools.music.OnlineMusicManager
import com.island.dynamic.tools.music.SavedLinkPlaylist
import com.island.dynamic.tools.music.getOnlineMusicManager
import com.island.dynamic.ui.hub.CrestActionHeader
import com.island.dynamic.ui.hub.CrestCard
import com.island.dynamic.ui.hub.CrestChip
import com.island.dynamic.ui.hub.CrestIosSwitch
import com.island.dynamic.ui.hub.CrestPrimaryButton
import com.island.dynamic.ui.hub.CrestTokens
import com.island.dynamic.ui.hub.LocalCrestPalette

@Composable
private fun rememberTrackArtwork(url: String, sizePx: Int = 256): ImageBitmap? {
    val bmp by produceState<ImageBitmap?>(initialValue = ArtworkCache.peek(url)?.asImageBitmap(), url) {
        if (url.isBlank()) {
            value = null
        } else {
            val loaded = ArtworkCache.loadBitmap(url, maxSizePx = sizePx)
            value = loaded?.asImageBitmap()
        }
    }
    return bmp
}

@Composable
private fun TrackThumbnail(
    url: String,
    size: Dp,
    cornerRadius: Dp = 10.dp,
    isPlaying: Boolean = false
) {
    val palette = LocalCrestPalette.current
    val art = rememberTrackArtwork(url, sizePx = if (size >= 72.dp) 512 else 192)
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(cornerRadius))
            .background(palette.cardElevated)
            .border(
                width = if (isPlaying) 1.5.dp else 1.dp,
                color = if (isPlaying) palette.activePillBg else palette.border.copy(alpha = 0.45f),
                shape = RoundedCornerShape(cornerRadius)
            ),
        contentAlignment = Alignment.Center
    ) {
        if (art != null) {
            Image(
                bitmap = art,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = palette.textMuted,
                modifier = Modifier.size(size * 0.45f)
            )
        }
        if (isPlaying) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(3.dp)
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(palette.activePillBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = palette.activePillFg,
                    modifier = Modifier.size(11.dp)
                )
            }
        }
    }
}

/**
 * Visually distinguishes Saved Playlists / Mixes from Single Songs / Gojols:
 * - **Single track (`isPlaylist == false`):** Clean flat single thumbnail.
 * - **Playlist / Mix (`isPlaylist == true`):** YouTube-style stacked cover deck with 2 subtly
 *   narrower card slivers peeking behind the top edge, a soft stacked bottom edge, and a sleek
 *   translucent Mix / track-count badge so multi-track links are unmistakable at a glance.
 */
@Composable
private fun SavedLinkThumbnail(
    url: String,
    isPlaylist: Boolean,
    isMix: Boolean,
    trackCount: Int,
    size: Dp = 50.dp
) {
    val palette = LocalCrestPalette.current
    if (!isPlaylist) {
        Box(
            modifier = Modifier
                .width(size)
                .height(size + 6.dp),
            contentAlignment = Alignment.Center
        ) {
            TrackThumbnail(url = url, size = size, cornerRadius = 10.dp)
        }
        return
    }

    val art = rememberTrackArtwork(url, sizePx = 224)
    Box(
        modifier = Modifier
            .width(size)
            .height(size + 8.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        // Furthest back stacked card peeking cleanly behind the top edge
        Box(
            modifier = Modifier
                .width((size - 12.dp).coerceAtLeast(20.dp))
                .height(size - 4.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(palette.textSecondary.copy(alpha = 0.24f))
                .border(
                    width = 0.7.dp,
                    color = palette.border.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(8.dp)
                )
        )
        // Middle stacked card peeking cleanly between back card and main cover
        Box(
            modifier = Modifier
                .padding(top = 3.dp)
                .width((size - 6.dp).coerceAtLeast(24.dp))
                .height(size - 2.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(palette.textSecondary.copy(alpha = 0.42f))
                .border(
                    width = 0.8.dp,
                    color = palette.border.copy(alpha = 0.6f),
                    shape = RoundedCornerShape(9.dp)
                )
        )
        // Subtle stacked card lip peeking slightly beneath the front cover
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .width((size - 8.dp).coerceAtLeast(22.dp))
                .height(5.dp)
                .clip(RoundedCornerShape(bottomStart = 8.dp, bottomEnd = 8.dp))
                .background(palette.textSecondary.copy(alpha = 0.30f))
        )
        // Front primary cover card (elevated slightly above bottom lip)
        Box(
            modifier = Modifier
                .padding(top = 6.dp)
                .size(size)
                .clip(RoundedCornerShape(10.dp))
                .background(palette.cardElevated)
                .border(
                    width = 1.dp,
                    color = palette.border.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(10.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            if (art != null) {
                Image(
                    bitmap = art,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = if (isMix) Icons.Rounded.Radio else Icons.AutoMirrored.Rounded.QueueMusic,
                    contentDescription = null,
                    tint = palette.textMuted,
                    modifier = Modifier.size(size * 0.45f)
                )
            }
            // Translucent Mix / Playlist count badge (bottom-right corner)
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(3.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color(0xCC0D1014))
                    .padding(horizontal = 4.dp, vertical = 1.5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Icon(
                    imageVector = if (isMix) Icons.Rounded.Radio else Icons.AutoMirrored.Rounded.QueueMusic,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(9.dp)
                )
                val badgeText = when {
                    isMix -> stringResource(R.string.music_saved_badge_mix)
                    trackCount > 0 -> "$trackCount"
                    else -> ""
                }
                if (badgeText.isNotBlank()) {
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
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnlineMusicTab(
    hub: ToolHubManager,
    isPinned: Boolean,
    onTogglePin: () -> Unit,
    onNavigateTool: (HubToolId) -> Unit,
    onOpenSettings: () -> Unit,
    onCollapse: () -> Unit
) {
    val context = LocalContext.current
    val palette = LocalCrestPalette.current
    val musicManager = remember(context) { getOnlineMusicManager(context) }
    val state by musicManager.state.collectAsState()
    val prefillLinkUrl by musicManager.prefillLinkUrl.collectAsState()

    // 0 = Home, 1 = Search, 2 = Link, 3 = Saved, 4 = Player, 5 = Library
    var subTab by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        musicManager.ensureDiscoverLoaded()
    }

    LaunchedEffect(prefillLinkUrl) {
        val pending = prefillLinkUrl
        if (!pending.isNullOrBlank()) {
            subTab = 2
            musicManager.consumePrefillLinkUrl()
            musicManager.importLinkUrl(pending, autoPlay = true)
        }
    }

    val headerSubtitle = when {
        state.isResolvingStream -> "Connecting audio stream..."
        state.isBuffering -> "Buffering..."
        state.isPlaying && state.streamInfoLabel.isNotBlank() -> state.streamInfoLabel
        state.currentTrack != null -> state.currentTrack!!.title
        else -> "Stream Bangla, Hindi, Urdu, Gojol & Playlists"
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        CrestActionHeader(
            title = "Island Music",
            subtitle = headerSubtitle,
            isPinned = isPinned,
            onRefresh = {
                when (subTab) {
                    0 -> musicManager.refreshDiscover()
                    1 -> if (state.searchQuery.isNotBlank()) musicManager.performSearch()
                    2 -> if (state.linkInput.isNotBlank()) musicManager.importLinkUrl()
                    3 -> state.openedSavedLinkItem?.let { musicManager.openSavedVaultItem(it, autoPlay = false) }
                    4 -> state.currentTrack?.let { musicManager.playTrack(it, state.queue) }
                    else -> musicManager.ensureDiscoverLoaded()
                }
            },
            onTogglePin = onTogglePin,
            onOpenSettings = onOpenSettings,
            onCollapse = onCollapse,
            leadingExtra = {
                CrestChip(
                    label = if (state.autoRadioEnabled) "Radio" else "Radio Off",
                    selected = state.autoRadioEnabled,
                    leadingIcon = Icons.Rounded.Radio,
                    onClick = { musicManager.setAutoRadioEnabled(!state.autoRadioEnabled) }
                )
                Spacer(Modifier.width(4.dp))
            }
        )

        // 6-tab Crest segmented switcher: Home | Search | Link | Saved | Player | Library
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(palette.card)
                .border(1.dp, palette.border.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            listOf(
                Triple(stringResource(R.string.music_tab_home), Icons.Rounded.Explore, 0),
                Triple(stringResource(R.string.music_tab_search), Icons.Rounded.Search, 1),
                Triple(stringResource(R.string.music_tab_link), Icons.Rounded.Link, 2),
                Triple(stringResource(R.string.music_tab_saved), Icons.Rounded.Bookmarks, 3),
                Triple(
                    if (state.isPlaying) stringResource(R.string.music_tab_play) else stringResource(R.string.music_tab_player),
                    Icons.Rounded.GraphicEq,
                    4
                ),
                Triple(stringResource(R.string.music_tab_library), Icons.Rounded.LibraryMusic, 5)
            ).forEach { (label, icon, idx) ->
                val active = subTab == idx
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (active) palette.activePillBg else Color.Transparent)
                        .clickable { subTab = idx }
                        .padding(vertical = 4.dp, horizontal = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(1.5.dp)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = when {
                            active -> palette.activePillFg
                            idx == 4 && state.isPlaying -> palette.toggleGreen
                            idx == 3 && state.savedLinkPlaylists.isNotEmpty() -> palette.activePillBg
                            else -> palette.textSecondary
                        },
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = label,
                        color = if (active) palette.activePillFg else palette.textSecondary,
                        fontSize = 9.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Scrollable sub-tab body + floating 7-second Chrome-style Undo popup
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            when (subTab) {
                0 -> DiscoverSubTab(
                    state = state,
                    manager = musicManager,
                    onPlayTrack = { track, list ->
                        musicManager.playTrack(track, list)
                    },
                    onDownloadTrack = { track ->
                        musicManager.downloadTrackAsMp3(track)
                        Toast.makeText(context, "Downloading MP3: ${track.title}", Toast.LENGTH_SHORT).show()
                        onNavigateTool(HubToolId.VIDEO_DOWNLOADER)
                    }
                )

                1 -> SearchSubTab(
                    state = state,
                    manager = musicManager,
                    onPlayTrack = { track, list ->
                        musicManager.playTrack(track, list)
                    },
                    onOpenPlaylist = { pl ->
                        musicManager.openPlaylist(pl)
                        subTab = 0
                    },
                    onDownloadTrack = { track ->
                        musicManager.downloadTrackAsMp3(track)
                        Toast.makeText(context, "Downloading MP3: ${track.title}", Toast.LENGTH_SHORT).show()
                        onNavigateTool(HubToolId.VIDEO_DOWNLOADER)
                    }
                )

                2 -> LinkImportSubTab(
                    state = state,
                    manager = musicManager,
                    onPlayTrack = { track, list ->
                        musicManager.playTrack(track, list)
                    },
                    onOpenSavedTab = { subTab = 3 },
                    onDownloadTrack = { track ->
                        musicManager.downloadTrackAsMp3(track)
                        Toast.makeText(context, "Downloading MP3: ${track.title}", Toast.LENGTH_SHORT).show()
                        onNavigateTool(HubToolId.VIDEO_DOWNLOADER)
                    }
                )

                3 -> SavedLinksSubTab(
                    state = state,
                    manager = musicManager,
                    onPlayTrack = { track, list ->
                        musicManager.playTrack(track, list)
                    },
                    onDownloadTrack = { track ->
                        musicManager.downloadTrackAsMp3(track)
                        Toast.makeText(context, "Downloading MP3: ${track.title}", Toast.LENGTH_SHORT).show()
                        onNavigateTool(HubToolId.VIDEO_DOWNLOADER)
                    }
                )

                4 -> FullPlayerSubTab(
                    state = state,
                    manager = musicManager,
                    onJumpToSearch = { subTab = 1 },
                    onDownloadTrack = { track ->
                        musicManager.downloadTrackAsMp3(track)
                        Toast.makeText(context, "Downloading MP3: ${track.title}", Toast.LENGTH_SHORT).show()
                        onNavigateTool(HubToolId.VIDEO_DOWNLOADER)
                    }
                )

                else -> LibrarySubTab(
                    state = state,
                    manager = musicManager,
                    onPlayTrack = { track, list ->
                        musicManager.playTrack(track, list)
                    },
                    onDownloadTrack = { track ->
                        musicManager.downloadTrackAsMp3(track)
                        Toast.makeText(context, "Downloading MP3: ${track.title}", Toast.LENGTH_SHORT).show()
                        onNavigateTool(HubToolId.VIDEO_DOWNLOADER)
                    }
                )
            }

            // Floating 7-second Chrome-style Undo popup bar for Library & Saved Links deletions
            val undoSnap = state.pendingUndoDelete
            if (undoSnap != null) {
                val undoMsg = if (undoSnap.isBulkClear) {
                    stringResource(R.string.music_undo_cleared_recent, undoSnap.deletedCount)
                } else {
                    stringResource(R.string.music_undo_deleted_item, undoSnap.primaryTitle.ifBlank { "Track" })
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp, vertical = 4.dp)
                ) {
                    HubUndoDeleteBanner(
                        message = undoMsg,
                        nonce = state.undoBannerNonce,
                        durationMs = OnlineMusicManager.UNDO_BANNER_DURATION_MS,
                        onUndo = { musicManager.restorePendingUndoDelete() },
                        onDismiss = { musicManager.dismissPendingUndoDelete() }
                    )
                }
            }
        }

        // Persistent Mini-Player bar when browsing Home / Search / Link / Saved / Library
        val activeTrack = state.currentTrack
        if (activeTrack != null && subTab != 4) {
            MiniPlayerBar(
                track = activeTrack,
                state = state,
                onOpenPlayer = { subTab = 4 },
                onPrevious = { musicManager.skipPrevious() },
                onPlayPause = { musicManager.togglePlayPause() },
                onNext = { musicManager.skipNext() },
                onClose = { musicManager.stopAndDismiss() }
            )
        }
    }
}

@Composable
private fun DiscoverSubTab(
    state: MusicPlayerUiState,
    manager: OnlineMusicManager,
    onPlayTrack: (MusicTrack, List<MusicTrack>) -> Unit,
    onDownloadTrack: (MusicTrack) -> Unit
) {
    val context = LocalContext.current
    val palette = LocalCrestPalette.current
    var showAllQuickTracks by remember(state.activeCategoryId) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Opened Playlist view
        if (state.openedPlaylistTitle != null) {
            CrestCard(padding = PaddingValues(10.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IconButton(
                            onClick = { manager.closeOpenedPlaylist() },
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back",
                                tint = palette.textPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                state.openedPlaylistTitle,
                                color = palette.textPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                if (state.isLoadingPlaylist) "Loading playlist..." else "${state.openedPlaylistTracks.size} tracks ready to stream",
                                color = palette.textSecondary,
                                fontSize = 10.5.sp
                            )
                        }
                    }
                    if (state.openedPlaylistTracks.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CrestPrimaryButton(
                                text = "Play All",
                                onClick = { onPlayTrack(state.openedPlaylistTracks.first(), state.openedPlaylistTracks) },
                                modifier = Modifier.weight(1f)
                            )
                            CrestChip(
                                label = "Shuffle",
                                selected = false,
                                leadingIcon = Icons.Rounded.Shuffle,
                                onClick = { manager.playShuffled(state.openedPlaylistTracks) }
                            )
                            CrestChip(
                                label = "Save",
                                selected = false,
                                leadingIcon = Icons.Rounded.BookmarkAdd,
                                onClick = {
                                    manager.saveOpenedPlaylist()
                                    Toast.makeText(context, "Saved to Link Playlists", Toast.LENGTH_SHORT).show()
                                }
                            )
                        }
                    }
                }
            }

            if (state.isLoadingPlaylist) {
                LoadingPlaceholderCard("Loading all playlist tracks...")
            } else if (state.openedPlaylistTracks.isEmpty()) {
                EmptyPlaceholderCard("No playable tracks found in this playlist.")
            } else {
                state.openedPlaylistTracks.forEachIndexed { idx, track ->
                    MusicTrackRow(
                        track = track,
                        indexNumber = idx + 1,
                        isCurrent = state.currentTrack?.videoId == track.videoId,
                        isPlaying = state.currentTrack?.videoId == track.videoId && state.isPlaying,
                        isFavorite = manager.isFavorite(track.videoId),
                        onClick = { onPlayTrack(track, state.openedPlaylistTracks) },
                        onToggleFavorite = { manager.toggleFavorite(track) },
                        onAddQueue = { manager.addToQueueNext(track) },
                        onDownload = { onDownloadTrack(track) }
                    )
                }
            }
            return@Column
        }

        // 10 Rich Category Pills (Trending, Bangla, Gojol, Hindi, Urdu/Naat, Sufi, Romantic, Sad/Lo-Fi, Global, Stories)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            MusicFormatUtils.defaultCategories.forEach { cat ->
                CrestChip(
                    label = cat.label,
                    selected = state.activeCategoryId == cat.id,
                    onClick = { manager.loadDiscoverCategory(cat.id) }
                )
            }
        }

        if (state.isLoadingHome && state.quickTracks.isEmpty()) {
            LoadingPlaceholderCard("Loading Bangla, Hindi, Urdu, Gojol & playlists...")
        } else if (state.homeError != null && state.quickTracks.isEmpty() && state.homeShelves.isEmpty()) {
            CrestCard {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(state.homeError, color = palette.accentRed, fontSize = 11.5.sp)
                    CrestPrimaryButton(text = "Retry", onClick = { manager.refreshDiscover() })
                }
            }
        }

        // Category Serial Tracks List (top 12 visible + expandable to ALL 35-50+ tracks)
        val activeLabel = MusicFormatUtils.defaultCategories
            .firstOrNull { it.id == state.activeCategoryId }?.label ?: "Top Picks"
        if (state.quickTracks.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "$activeLabel (${state.quickTracks.size})",
                    color = palette.textPrimary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Shuffle",
                        color = palette.textSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { manager.playShuffled(state.quickTracks) }
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                    Text(
                        text = "Play All",
                        color = palette.activePillBg,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onPlayTrack(state.quickTracks.first(), state.quickTracks) }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            val visibleTracks = if (showAllQuickTracks) state.quickTracks else state.quickTracks.take(12)
            visibleTracks.forEachIndexed { idx, track ->
                MusicTrackRow(
                    track = track,
                    indexNumber = idx + 1,
                    isCurrent = state.currentTrack?.videoId == track.videoId,
                    isPlaying = state.currentTrack?.videoId == track.videoId && state.isPlaying,
                    isFavorite = manager.isFavorite(track.videoId),
                    onClick = { onPlayTrack(track, state.quickTracks) },
                    onToggleFavorite = { manager.toggleFavorite(track) },
                    onAddQueue = { manager.addToQueueNext(track) },
                    onDownload = { onDownloadTrack(track) }
                )
            }

            if (state.quickTracks.size > 12) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.card)
                        .border(1.dp, palette.border.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                        .clickable { showAllQuickTracks = !showAllQuickTracks }
                        .padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (showAllQuickTracks) "Show Less" else "Show All ${state.quickTracks.size} $activeLabel Tracks",
                        color = palette.activePillBg,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // Category-specific Playlists right below the serial tracks!
        if (state.categoryPlaylists.isNotEmpty()) {
            Text(
                text = "$activeLabel Playlists (${state.categoryPlaylists.size})",
                color = palette.textPrimary,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 6.dp)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                state.categoryPlaylists.take(20).forEach { pl ->
                    PlaylistCarouselCard(
                        playlist = pl,
                        onClick = { manager.openPlaylist(pl) }
                    )
                }
            }
        }

        // Curated Multi-Genre Playlist Shelves (Bangla, Gojol, Hindi/Bollywood, Urdu/Naat/Sufi/Global + YT Music Home)
        state.homeShelves.forEach { shelf ->
            if (shelf.playlists.isNotEmpty()) {
                Text(
                    text = shelf.title,
                    color = palette.textPrimary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 6.dp)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    shelf.playlists.take(20).forEach { pl ->
                        PlaylistCarouselCard(
                            playlist = pl,
                            onClick = { manager.openPlaylist(pl) }
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LinkImportSubTab(
    state: MusicPlayerUiState,
    manager: OnlineMusicManager,
    onPlayTrack: (MusicTrack, List<MusicTrack>) -> Unit,
    onOpenSavedTab: () -> Unit,
    onDownloadTrack: (MusicTrack) -> Unit
) {
    val context = LocalContext.current
    val palette = LocalCrestPalette.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CrestCard(padding = PaddingValues(11.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Stream Any Music Link or Playlist",
                        color = palette.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    if (state.savedLinkPlaylists.isNotEmpty()) {
                        CrestChip(
                            label = stringResource(R.string.music_saved_open_shortcut, state.savedLinkPlaylists.size),
                            selected = false,
                            leadingIcon = Icons.Rounded.Bookmarks,
                            onClick = onOpenSavedTab
                        )
                    }
                }
                Text(
                    text = "Paste a YouTube, YT Music, Spotify, Shadhin Music, or Apple Music link to listen directly as audio — no download needed.",
                    color = palette.textSecondary,
                    fontSize = 11.sp,
                    lineHeight = 15.sp
                )

                // URL Input + Clear
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(11.dp))
                        .background(palette.cardElevated)
                        .border(1.dp, palette.border.copy(alpha = 0.65f), RoundedCornerShape(11.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Link, contentDescription = null, tint = palette.textMuted, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (state.linkInput.isEmpty()) {
                            Text(
                                "Paste YouTube, Spotify, Shadhin Music link...",
                                color = palette.textMuted,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = state.linkInput,
                            onValueChange = { manager.updateLinkInput(it) },
                            singleLine = true,
                            textStyle = TextStyle(color = palette.textPrimary, fontSize = 12.sp),
                            cursorBrush = SolidColor(palette.activePillBg),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                            keyboardActions = KeyboardActions(onGo = { manager.importLinkUrl(autoPlay = false) }),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (state.linkInput.isNotEmpty()) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Clear",
                            tint = palette.textMuted,
                            modifier = Modifier
                                .size(16.dp)
                                .clickable { manager.updateLinkInput("") }
                        )
                    }
                }

                // Action buttons: Paste | Load Audio | Play Now
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CrestChip(
                        label = "Paste",
                        selected = false,
                        leadingIcon = Icons.Rounded.ContentPaste,
                        onClick = {
                            val cm = context.getSystemService(ClipboardManager::class.java)
                            val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty().trim()
                            if (clip.isNotBlank()) {
                                manager.updateLinkInput(clip)
                            } else {
                                Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                    CrestPrimaryButton(
                        text = if (state.isImportingLink) "Loading..." else "Load Audio",
                        enabled = state.linkInput.isNotBlank() && !state.isImportingLink,
                        onClick = { manager.importLinkUrl(autoPlay = false) },
                        modifier = Modifier.weight(1f)
                    )
                    CrestChip(
                        label = "Play",
                        selected = true,
                        enabled = state.linkInput.isNotBlank() && !state.isImportingLink,
                        leadingIcon = Icons.Rounded.PlayArrow,
                        onClick = { manager.importLinkUrl(autoPlay = true) }
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    listOf("YouTube", "YT Music", "Spotify", "Shadhin Music", "Apple Music").forEach { tag ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(palette.cardElevated)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(tag, color = palette.textMuted, fontSize = 9.5.sp)
                        }
                    }
                }
            }
        }

        if (state.isImportingLink) {
            LoadingPlaceholderCard("Extracting audio tracks from link...")
        }

        state.linkImportError?.let { err ->
            CrestCard {
                Text(err, color = palette.accentRed, fontSize = 11.5.sp)
            }
        }

        // Loaded Link / Playlist Results
        val imported = state.importedLinkResult
        if (imported != null) {
            CrestCard(padding = PaddingValues(10.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column {
                        Text(
                            text = imported.title,
                            color = palette.textPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = imported.subtitle,
                            color = palette.toggleGreen,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    if (imported.tracks.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CrestPrimaryButton(
                                text = "Play All",
                                onClick = {
                                    val start = imported.startVideoId?.let { id ->
                                        imported.tracks.firstOrNull { it.videoId == id }
                                    } ?: imported.tracks.first()
                                    onPlayTrack(start, imported.tracks)
                                },
                                modifier = Modifier.weight(1f)
                            )
                            CrestChip(
                                label = "Shuffle",
                                selected = false,
                                leadingIcon = Icons.Rounded.Shuffle,
                                onClick = { manager.playShuffled(imported.tracks) }
                            )
                            CrestChip(
                                label = "Save",
                                selected = false,
                                leadingIcon = Icons.Rounded.BookmarkAdd,
                                onClick = {
                                    manager.saveImportedPlaylist()
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.music_saved_toast_playlist),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            )
                        }
                    }
                }
            }

            imported.tracks.forEachIndexed { idx, track ->
                MusicTrackRow(
                    track = track,
                    indexNumber = idx + 1,
                    isCurrent = state.currentTrack?.videoId == track.videoId,
                    isPlaying = state.currentTrack?.videoId == track.videoId && state.isPlaying,
                    isFavorite = manager.isFavorite(track.videoId),
                    onClick = { onPlayTrack(track, imported.tracks) },
                    onToggleFavorite = { manager.toggleFavorite(track) },
                    onAddQueue = { manager.addToQueueNext(track) },
                    onDownload = { onDownloadTrack(track) }
                )
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SavedLinksSubTab(
    state: MusicPlayerUiState,
    manager: OnlineMusicManager,
    onPlayTrack: (MusicTrack, List<MusicTrack>) -> Unit,
    onDownloadTrack: (MusicTrack) -> Unit
) {
    val context = LocalContext.current
    val palette = LocalCrestPalette.current
    var revealedId by remember { mutableStateOf<String?>(null) }

    val openedItem = state.openedSavedLinkItem
    if (openedItem != null) {
        val isMix = openedItem.browseOrListId.removePrefix("VL").startsWith("RD") &&
            !openedItem.browseOrListId.removePrefix("VL").startsWith("RDCLAK")
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CrestCard(padding = PaddingValues(10.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IconButton(
                            onClick = { manager.closeOpenedSavedLink() },
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back",
                                tint = palette.textPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        SavedLinkThumbnail(
                            url = openedItem.thumbnailUrl,
                            isPlaylist = true,
                            isMix = isMix,
                            trackCount = state.openedSavedLinkTracks.size.takeIf { it > 0 } ?: openedItem.trackCount,
                            size = 44.dp
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = openedItem.title,
                                color = palette.textPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (state.isLoadingSavedLink) {
                                    stringResource(R.string.music_saved_loading_tracks)
                                } else {
                                    listOf(
                                        openedItem.platformLabel.ifBlank { "Playlist" },
                                        stringResource(R.string.music_saved_tracks_count, state.openedSavedLinkTracks.size)
                                    ).joinToString(" • ")
                                },
                                color = palette.textSecondary,
                                fontSize = 10.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (state.openedSavedLinkTracks.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CrestPrimaryButton(
                                text = "Play All",
                                onClick = {
                                    onPlayTrack(state.openedSavedLinkTracks.first(), state.openedSavedLinkTracks)
                                },
                                modifier = Modifier.weight(1f)
                            )
                            CrestChip(
                                label = "Shuffle",
                                selected = false,
                                leadingIcon = Icons.Rounded.Shuffle,
                                onClick = { manager.playShuffled(state.openedSavedLinkTracks) }
                            )
                        }
                    }
                }
            }

            if (state.isLoadingSavedLink) {
                LoadingPlaceholderCard(stringResource(R.string.music_saved_loading_tracks))
            } else if (state.openedSavedLinkError != null) {
                CrestCard {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(state.openedSavedLinkError, color = palette.accentRed, fontSize = 11.5.sp)
                        CrestPrimaryButton(
                            text = "Retry",
                            onClick = { manager.openSavedVaultItem(openedItem, autoPlay = false) }
                        )
                    }
                }
            } else if (state.openedSavedLinkTracks.isEmpty()) {
                EmptyPlaceholderCard(stringResource(R.string.music_saved_open_error_empty))
            } else {
                state.openedSavedLinkTracks.forEachIndexed { idx, track ->
                    MusicTrackRow(
                        track = track,
                        indexNumber = idx + 1,
                        isCurrent = state.currentTrack?.videoId == track.videoId,
                        isPlaying = state.currentTrack?.videoId == track.videoId && state.isPlaying,
                        isFavorite = manager.isFavorite(track.videoId),
                        onClick = { onPlayTrack(track, state.openedSavedLinkTracks) },
                        onToggleFavorite = { manager.toggleFavorite(track) },
                        onAddQueue = { manager.addToQueueNext(track) },
                        onDownload = { onDownloadTrack(track) }
                    )
                }
            }
            Spacer(Modifier.height(if (state.pendingUndoDelete != null) 56.dp else 4.dp))
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Save Any Song / Gojol / Playlist Link Card
        CrestCard(padding = PaddingValues(11.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.music_saved_vault_title),
                    color = palette.textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = stringResource(R.string.music_saved_vault_desc),
                    color = palette.textSecondary,
                    fontSize = 10.5.sp,
                    lineHeight = 14.5.sp
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(11.dp))
                        .background(palette.cardElevated)
                        .border(1.dp, palette.border.copy(alpha = 0.65f), RoundedCornerShape(11.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Bookmarks, contentDescription = null, tint = palette.textMuted, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (state.savedLinkInput.isEmpty()) {
                            Text(
                                text = stringResource(R.string.music_saved_input_hint),
                                color = palette.textMuted,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = state.savedLinkInput,
                            onValueChange = { manager.updateSavedLinkInput(it) },
                            singleLine = true,
                            textStyle = TextStyle(color = palette.textPrimary, fontSize = 12.sp),
                            cursorBrush = SolidColor(palette.activePillBg),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    manager.saveLinkToVault { saved ->
                                        val toastText = if (saved.isPlaylist) {
                                            context.getString(R.string.music_saved_toast_playlist)
                                        } else {
                                            context.getString(R.string.music_saved_toast_single)
                                        }
                                        Toast.makeText(context, toastText, Toast.LENGTH_SHORT).show()
                                    }
                                }
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (state.savedLinkInput.isNotEmpty()) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Clear",
                            tint = palette.textMuted,
                            modifier = Modifier
                                .size(16.dp)
                                .clickable { manager.updateSavedLinkInput("") }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CrestChip(
                        label = "Paste",
                        selected = false,
                        leadingIcon = Icons.Rounded.ContentPaste,
                        onClick = {
                            val cm = context.getSystemService(ClipboardManager::class.java)
                            val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty().trim()
                            if (clip.isNotBlank()) {
                                manager.updateSavedLinkInput(clip)
                            } else {
                                Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                    CrestPrimaryButton(
                        text = if (state.isSavingLink) {
                            stringResource(R.string.music_saved_saving_btn)
                        } else {
                            stringResource(R.string.music_saved_save_btn)
                        },
                        enabled = state.savedLinkInput.isNotBlank() && !state.isSavingLink,
                        onClick = {
                            manager.saveLinkToVault { saved ->
                                val toastText = if (saved.isPlaylist) {
                                    context.getString(R.string.music_saved_toast_playlist)
                                } else {
                                    context.getString(R.string.music_saved_toast_single)
                                }
                                Toast.makeText(context, toastText, Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    listOf("YouTube", "YT Music", "Spotify", "Apple Music", "Shadhin").forEach { tag ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(palette.cardElevated)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(tag, color = palette.textMuted, fontSize = 9.5.sp)
                        }
                    }
                }
            }
        }

        state.saveLinkError?.let { err ->
            CrestCard {
                Text(err, color = palette.accentRed, fontSize = 11.5.sp)
            }
        }

        // Saved Links Serial List Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(R.string.music_saved_list_header, state.savedLinkPlaylists.size),
                color = palette.textPrimary,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold
            )
            if (state.savedLinkPlaylists.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.song_finder_swipe_delete_hint),
                    color = palette.textMuted,
                    fontSize = 10.sp
                )
            }
        }

        if (state.savedLinkPlaylists.isEmpty()) {
            EmptyPlaceholderCard(stringResource(R.string.music_saved_empty))
        } else {
            state.savedLinkPlaylists.forEachIndexed { idx, saved ->
                val isMix = saved.isPlaylist &&
                    saved.browseOrListId.removePrefix("VL").startsWith("RD") &&
                    !saved.browseOrListId.removePrefix("VL").startsWith("RDCLAK")
                val isRowLoading = state.loadingSavedLinkId == saved.id

                HubSwipeToDeleteRow(
                    itemKey = "saved_${saved.id}",
                    isRevealed = revealedId == saved.id,
                    onRevealChanged = { open ->
                        revealedId = if (open) saved.id else if (revealedId == saved.id) null else revealedId
                    },
                    onDelete = {
                        if (revealedId == saved.id) revealedId = null
                        manager.deleteSavedLinkWithUndo(saved.id)
                    }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.card)
                            .border(1.dp, palette.border.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                            .clickable {
                                if (revealedId != null) {
                                    revealedId = null
                                } else {
                                    manager.openSavedVaultItem(saved, autoPlay = !saved.isPlaylist)
                                }
                            }
                            .padding(horizontal = 8.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "${idx + 1}",
                            color = palette.textMuted,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.width(18.dp)
                        )
                        SavedLinkThumbnail(
                            url = saved.thumbnailUrl,
                            isPlaylist = saved.isPlaylist,
                            isMix = isMix,
                            trackCount = saved.trackCount,
                            size = 50.dp
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = saved.title,
                                color = palette.textPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                val badgeLabel = when {
                                    isMix -> stringResource(R.string.music_saved_badge_mix)
                                    saved.isPlaylist -> stringResource(R.string.music_saved_badge_playlist)
                                    else -> stringResource(R.string.music_saved_badge_single)
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(
                                            if (saved.isPlaylist) {
                                                palette.activePillBg.copy(alpha = 0.16f)
                                            } else {
                                                palette.cardElevated
                                            }
                                        )
                                        .padding(horizontal = 5.dp, vertical = 1.dp)
                                ) {
                                    Text(
                                        text = badgeLabel,
                                        color = if (saved.isPlaylist) palette.activePillBg else palette.textSecondary,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                }
                                val subMeta = if (saved.isPlaylist) {
                                    listOf(
                                        if (saved.trackCount > 0) stringResource(R.string.music_saved_tracks_count, saved.trackCount) else "",
                                        saved.platformLabel
                                    ).filter { it.isNotBlank() }.joinToString(" • ")
                                } else {
                                    listOf(
                                        saved.artist,
                                        saved.durationText,
                                        saved.platformLabel
                                    ).filter { it.isNotBlank() }.joinToString(" • ")
                                }
                                Text(
                                    text = subMeta.ifBlank { "Tap to open" },
                                    color = palette.textSecondary,
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                            }
                        }

                        if (isRowLoading) {
                            CircularProgressIndicator(
                                color = palette.activePillBg,
                                strokeWidth = 2.dp,
                                modifier = Modifier
                                    .padding(horizontal = 4.dp)
                                    .size(18.dp)
                            )
                        } else if (saved.isPlaylist) {
                            IconButton(
                                onClick = { manager.openSavedVaultItem(saved, autoPlay = true) },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.PlayArrow,
                                    contentDescription = "Play Playlist",
                                    tint = palette.activePillBg,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Icon(
                                Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = palette.textMuted,
                                modifier = Modifier.size(16.dp)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(palette.activePillBg)
                                    .clickable { manager.openSavedVaultItem(saved, autoPlay = true) },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Rounded.PlayArrow,
                                    contentDescription = "Play Song",
                                    tint = palette.activePillFg,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(if (state.pendingUndoDelete != null) 56.dp else 4.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchSubTab(
    state: MusicPlayerUiState,
    manager: OnlineMusicManager,
    onPlayTrack: (MusicTrack, List<MusicTrack>) -> Unit,
    onOpenPlaylist: (MusicPlaylistCard) -> Unit,
    onDownloadTrack: (MusicTrack) -> Unit
) {
    val palette = LocalCrestPalette.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Search Input Row with IME Search action
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(11.dp))
                    .background(palette.cardElevated)
                    .border(1.dp, palette.border.copy(alpha = 0.65f), RoundedCornerShape(11.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Search, contentDescription = null, tint = palette.textMuted, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (state.searchQuery.isEmpty()) {
                        Text(
                            "Search songs, gojol, artists, stories...",
                            color = palette.textMuted,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = state.searchQuery,
                        onValueChange = { manager.updateSearchQuery(it) },
                        singleLine = true,
                        textStyle = TextStyle(color = palette.textPrimary, fontSize = 12.5.sp),
                        cursorBrush = SolidColor(palette.activePillBg),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { manager.performSearch() }),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (state.searchQuery.isNotEmpty()) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "Clear",
                        tint = palette.textMuted,
                        modifier = Modifier
                            .size(16.dp)
                            .clickable { manager.updateSearchQuery("") }
                    )
                }
            }
            CrestPrimaryButton(
                text = "Go",
                enabled = state.searchQuery.isNotBlank() && !state.isSearching,
                onClick = { manager.performSearch() }
            )
        }

        // Filter Chips: All | Songs | Videos | Playlists
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            MusicSearchFilter.entries.forEach { f ->
                CrestChip(
                    label = f.label,
                    selected = state.searchFilter == f,
                    onClick = { manager.setSearchFilter(f) }
                )
            }
        }

        // Live Autocomplete Suggestions
        if (state.suggestions.isNotEmpty()) {
            CrestCard(padding = PaddingValues(8.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    state.suggestions.forEach { sug ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { manager.performSearch(sug) }
                                .padding(horizontal = 6.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.Search, null, tint = palette.textMuted, modifier = Modifier.size(14.dp))
                            Text(
                                sug,
                                color = palette.textPrimary,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Starter & Recent Searches when no results yet
        if (state.searchTracks.isEmpty() && state.searchPlaylists.isEmpty() && !state.isSearching && state.searchError == null) {
            if (state.searchHistory.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Recent Searches", color = palette.textSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Clear",
                        color = palette.textMuted,
                        fontSize = 10.5.sp,
                        modifier = Modifier.clickable { manager.clearSearchHistory() }
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    state.searchHistory.take(8).forEach { term ->
                        CrestChip(
                            label = term,
                            selected = false,
                            leadingIcon = Icons.Rounded.History,
                            onClick = { manager.performSearch(term) }
                        )
                    }
                }
            }

            Text("Quick Explore", color = palette.textSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    "Bangla Gojol",
                    "Bangla Romantic Song",
                    "Kalarab Islamic Gojol",
                    "Arijit Singh",
                    "Urdu Naat Sharif",
                    "Atif Aslam Sufi",
                    "Shadhin Bangla Hits",
                    "Bangla Golpo Story",
                    "90s Hindi Classics",
                    "Top Global Hits"
                ).forEach { q ->
                    CrestChip(
                        label = q,
                        selected = false,
                        onClick = { manager.performSearch(q) }
                    )
                }
            }
        }

        if (state.isSearching) {
            LoadingPlaceholderCard("Searching YouTube Music & YouTube catalog...")
        }

        state.searchError?.let { err ->
            CrestCard {
                Text(err, color = palette.accentRed, fontSize = 11.5.sp)
            }
        }

        // Search Tracks (full merged YouTube Music + YouTube results)
        if (state.searchTracks.isNotEmpty()) {
            Text(
                "Tracks (${state.searchTracks.size})",
                color = palette.textPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
            state.searchTracks.forEachIndexed { idx, track ->
                MusicTrackRow(
                    track = track,
                    indexNumber = idx + 1,
                    isCurrent = state.currentTrack?.videoId == track.videoId,
                    isPlaying = state.currentTrack?.videoId == track.videoId && state.isPlaying,
                    isFavorite = manager.isFavorite(track.videoId),
                    onClick = { onPlayTrack(track, state.searchTracks) },
                    onToggleFavorite = { manager.toggleFavorite(track) },
                    onAddQueue = { manager.addToQueueNext(track) },
                    onDownload = { onDownloadTrack(track) }
                )
            }
        }

        // Search Playlists
        if (state.searchPlaylists.isNotEmpty()) {
            Text(
                "Playlists (${state.searchPlaylists.size})",
                color = palette.textPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 4.dp)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                state.searchPlaylists.take(10).forEach { pl ->
                    PlaylistCarouselCard(playlist = pl, onClick = { onOpenPlaylist(pl) })
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun FullPlayerSubTab(
    state: MusicPlayerUiState,
    manager: OnlineMusicManager,
    onJumpToSearch: () -> Unit,
    onDownloadTrack: (MusicTrack) -> Unit
) {
    val palette = LocalCrestPalette.current
    val track = state.currentTrack
    var playerLowerTab by remember { mutableIntStateOf(0) } // 0 = Up Next Queue, 1 = Lyrics

    if (track == null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.Center
        ) {
            CrestCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.MusicNote, null, tint = palette.activePillBg, modifier = Modifier.size(34.dp))
                    Text("No track playing yet", color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "Pick any song, gojol, or story from Discover or Search to stream instantly.",
                        color = palette.textSecondary,
                        fontSize = 11.5.sp
                    )
                    CrestPrimaryButton(text = "Search Songs & Gojol", onClick = onJumpToSearch)
                }
            }
        }
        return
    }

    var isDraggingSeek by remember(track.videoId) { mutableStateOf(false) }
    var dragSeekPos by remember(track.videoId) { mutableFloatStateOf(state.positionMs.toFloat()) }
    val effectivePos = if (isDraggingSeek) dragSeekPos else state.positionMs.toFloat()
    val effectiveDur = state.durationMs.coerceAtLeast(1_000L).toFloat()
    val isFav = manager.isFavorite(track.videoId)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Main Now Playing Card
        CrestCard(padding = PaddingValues(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TrackThumbnail(
                    url = track.thumbnailUrl,
                    size = 80.dp,
                    cornerRadius = 14.dp,
                    isPlaying = state.isPlaying
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = track.title,
                        color = palette.textPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = track.artist.ifBlank { "Online Music" },
                        color = palette.textSecondary,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (state.streamInfoLabel.isNotBlank() || state.queue.isNotEmpty()) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (state.queue.isNotEmpty() && state.currentIndex in state.queue.indices) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(palette.activePillBg.copy(alpha = 0.16f))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "#${state.currentIndex + 1}/${state.queue.size}",
                                        color = palette.activePillBg,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                            }
                            if (state.streamInfoLabel.isNotBlank()) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(palette.cardElevated)
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = state.streamInfoLabel,
                                        color = if (state.isPlaying) palette.toggleGreen else palette.textMuted,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!track.isLocalMedia) {
                            IconButton(
                                onClick = { manager.toggleFavorite(track) },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                    contentDescription = "Favorite",
                                    tint = if (isFav) palette.accentRed else palette.textSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(palette.cardElevated)
                                    .clickable { onDownloadTrack(track) }
                                    .padding(horizontal = 7.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Rounded.Download, null, tint = palette.activePillBg, modifier = Modifier.size(13.dp))
                                Text("Save MP3", color = palette.textPrimary, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(palette.activePillBg.copy(alpha = 0.16f))
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = if (track.isVideoAudioOnly) "Video → Audio" else "Local Audio",
                                    color = palette.activePillBg,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }

            if (state.playbackError != null) {
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(9.dp))
                        .background(palette.accentRed.copy(alpha = 0.14f))
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        state.playbackError,
                        color = palette.accentRed,
                        fontSize = 10.5.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "Retry",
                        color = palette.activePillBg,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { manager.playTrack(track, state.queue) }
                            .padding(horizontal = 6.dp, vertical = 3.dp)
                    )
                }
            }

            Spacer(Modifier.height(6.dp))
            Slider(
                value = effectivePos.coerceIn(0f, effectiveDur),
                onValueChange = {
                    isDraggingSeek = true
                    dragSeekPos = it
                },
                onValueChangeFinished = {
                    manager.seekTo(dragSeekPos.toLong())
                    isDraggingSeek = false
                },
                valueRange = 0f..effectiveDur,
                colors = SliderDefaults.colors(
                    thumbColor = palette.activePillBg,
                    activeTrackColor = palette.activePillBg,
                    inactiveTrackColor = palette.sliderTrack
                )
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(MusicFormatUtils.formatMs(effectivePos.toLong()), color = palette.textMuted, fontSize = 10.sp)
                Text(MusicFormatUtils.formatMs(state.durationMs), color = palette.textMuted, fontSize = 10.sp)
            }

            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { manager.toggleShuffle() }) {
                    Icon(
                        Icons.Rounded.Shuffle,
                        contentDescription = "Shuffle",
                        tint = if (state.shuffleEnabled) palette.toggleGreen else palette.textSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(onClick = { manager.skipPrevious() }) {
                    Icon(
                        Icons.Rounded.SkipPrevious,
                        contentDescription = "Previous",
                        tint = palette.textPrimary,
                        modifier = Modifier.size(28.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(palette.activePillBg)
                        .clickable { manager.togglePlayPause() },
                    contentAlignment = Alignment.Center
                ) {
                    if (state.isResolvingStream || state.isBuffering) {
                        CircularProgressIndicator(
                            color = palette.activePillFg,
                            strokeWidth = 2.4.dp,
                            modifier = Modifier.size(22.dp)
                        )
                    } else {
                        Icon(
                            if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = "Play or Pause",
                            tint = palette.activePillFg,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
                IconButton(onClick = { manager.skipNext() }) {
                    Icon(
                        Icons.Rounded.SkipNext,
                        contentDescription = "Next",
                        tint = palette.textPrimary,
                        modifier = Modifier.size(28.dp)
                    )
                }
                IconButton(onClick = { manager.cycleRepeatMode() }) {
                    Icon(
                        if (state.repeatMode == MusicRepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                        contentDescription = state.repeatMode.label,
                        tint = if (state.repeatMode != MusicRepeatMode.OFF) palette.toggleGreen else palette.textSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // Queue vs Synced Lyrics Switcher
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CrestChip(
                label = "Up Next (${state.queue.size})",
                selected = playerLowerTab == 0,
                leadingIcon = Icons.AutoMirrored.Rounded.QueueMusic,
                onClick = { playerLowerTab = 0 }
            )
            CrestChip(
                label = "Lyrics",
                selected = playerLowerTab == 1,
                leadingIcon = Icons.Rounded.Lyrics,
                onClick = { playerLowerTab = 1 }
            )
        }

        if (playerLowerTab == 0) {
            // Up Next Queue
            CrestCard(padding = PaddingValues(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Auto-Radio Queue", color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text("Automatically queue similar tracks", color = palette.textMuted, fontSize = 10.sp)
                    }
                    CrestIosSwitch(
                        checked = state.autoRadioEnabled,
                        onCheckedChange = { manager.setAutoRadioEnabled(it) }
                    )
                }
            }

            state.queue.forEachIndexed { idx, qTrack ->
                val isCurrent = idx == state.currentIndex
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isCurrent) palette.cardElevated else palette.card)
                        .border(
                            width = 1.dp,
                            color = if (isCurrent) palette.activePillBg.copy(alpha = 0.75f) else palette.border.copy(alpha = 0.4f),
                            shape = RoundedCornerShape(12.dp)
                        )
                        .clickable { manager.playFromQueueIndex(idx) }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "${idx + 1}",
                        color = if (isCurrent) palette.activePillBg else palette.textMuted,
                        fontSize = 11.sp,
                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier.width(20.dp)
                    )
                    TrackThumbnail(url = qTrack.thumbnailUrl, size = 38.dp, cornerRadius = 8.dp, isPlaying = isCurrent && state.isPlaying)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            qTrack.title,
                            color = if (isCurrent) palette.activePillBg else palette.textPrimary,
                            fontSize = 12.sp,
                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            listOf(qTrack.artist, qTrack.durationText).filter { it.isNotBlank() }.joinToString(" • "),
                            color = palette.textMuted,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (!isCurrent) {
                        IconButton(
                            onClick = { manager.removeFromQueue(qTrack.videoId) },
                            modifier = Modifier.size(26.dp)
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Remove", tint = palette.textMuted, modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }
        } else {
            // Live Synced Lyrics Card
            CrestCard(padding = PaddingValues(12.dp)) {
                when {
                    state.isLoadingLyrics -> {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircularProgressIndicator(color = palette.activePillBg, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                            Text("Searching synced lyrics...", color = palette.textSecondary, fontSize = 12.sp)
                        }
                    }
                    state.lyrics == null -> {
                        Text(
                            "No synced lyrics found for \"${track.title}\".",
                            color = palette.textSecondary,
                            fontSize = 11.5.sp
                        )
                    }
                    state.lyrics.synced.isNotEmpty() -> {
                        val activeIdx = MusicFormatUtils.activeLyricIndex(state.lyrics.synced, state.positionMs)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "Synced Lyrics (${state.lyrics.source}) • Tap any line to seek",
                                color = palette.textMuted,
                                fontSize = 10.sp
                            )
                            state.lyrics.synced.forEachIndexed { idx, line ->
                                val isActive = idx == activeIdx
                                Text(
                                    text = line.text,
                                    color = if (isActive) palette.activePillBg else palette.textSecondary.copy(alpha = if (idx < activeIdx) 0.55f else 0.85f),
                                    fontSize = if (isActive) 14.sp else 12.sp,
                                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (isActive) palette.cardElevated else Color.Transparent)
                                        .clickable { manager.seekTo(line.timeMs) }
                                        .padding(horizontal = 6.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                    else -> {
                        Text(
                            state.lyrics.plain,
                            color = palette.textPrimary,
                            fontSize = 12.sp,
                            lineHeight = 18.sp
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun LibrarySubTab(
    state: MusicPlayerUiState,
    manager: OnlineMusicManager,
    onPlayTrack: (MusicTrack, List<MusicTrack>) -> Unit,
    onDownloadTrack: (MusicTrack) -> Unit
) {
    val palette = LocalCrestPalette.current
    var revealedRowKey by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Streaming Quality & Playback Preferences
        CrestCard(padding = PaddingValues(10.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Streaming Audio Quality", color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MusicQualityPref.entries.forEach { q ->
                        CrestChip(
                            label = q.label,
                            selected = state.qualityPref == q,
                            onClick = { manager.setQualityPref(q) }
                        )
                    }
                }
            }
        }

        // Favorites Section (with Right-to-Left Swipe-to-Delete + Undo)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                "Favorites (${state.favorites.size})",
                color = palette.textPrimary,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold
            )
            if (state.favorites.isNotEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.song_finder_swipe_delete_hint),
                        color = palette.textMuted,
                        fontSize = 9.5.sp
                    )
                    Text(
                        "Play All",
                        color = palette.activePillBg,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable { onPlayTrack(state.favorites.first(), state.favorites) }
                    )
                }
            }
        }

        if (state.favorites.isEmpty()) {
            EmptyPlaceholderCard("Tap the heart icon on any song or gojol to save it here.")
        } else {
            state.favorites.forEachIndexed { idx, track ->
                val rowKey = "fav_${track.videoId}"
                HubSwipeToDeleteRow(
                    itemKey = rowKey,
                    isRevealed = revealedRowKey == rowKey,
                    onRevealChanged = { open ->
                        revealedRowKey = if (open) rowKey else if (revealedRowKey == rowKey) null else revealedRowKey
                    },
                    onDelete = {
                        if (revealedRowKey == rowKey) revealedRowKey = null
                        manager.deleteFavoriteWithUndo(track.videoId)
                    }
                ) {
                    MusicTrackRow(
                        track = track,
                        indexNumber = idx + 1,
                        isCurrent = state.currentTrack?.videoId == track.videoId,
                        isPlaying = state.currentTrack?.videoId == track.videoId && state.isPlaying,
                        isFavorite = true,
                        onClick = {
                            if (revealedRowKey != null) revealedRowKey = null
                            else onPlayTrack(track, state.favorites)
                        },
                        onToggleFavorite = { manager.deleteFavoriteWithUndo(track.videoId) },
                        onAddQueue = { manager.addToQueueNext(track) },
                        onDownload = { onDownloadTrack(track) }
                    )
                }
            }
        }

        // Recently Played Section (with Right-to-Left Swipe-to-Delete + 7s Undo)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                "Recently Played (${state.recentlyPlayed.size})",
                color = palette.textPrimary,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold
            )
            if (state.recentlyPlayed.isNotEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.song_finder_swipe_delete_hint),
                        color = palette.textMuted,
                        fontSize = 9.5.sp
                    )
                    Text(
                        "Clear",
                        color = palette.textMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.clickable {
                            revealedRowKey = null
                            manager.clearRecentHistory()
                        }
                    )
                }
            }
        }

        if (state.recentlyPlayed.isEmpty()) {
            EmptyPlaceholderCard("Songs, gojol, and audio stories you play will appear here.")
        } else {
            state.recentlyPlayed.forEachIndexed { idx, track ->
                val rowKey = "recent_${track.videoId}"
                HubSwipeToDeleteRow(
                    itemKey = rowKey,
                    isRevealed = revealedRowKey == rowKey,
                    onRevealChanged = { open ->
                        revealedRowKey = if (open) rowKey else if (revealedRowKey == rowKey) null else revealedRowKey
                    },
                    onDelete = {
                        if (revealedRowKey == rowKey) revealedRowKey = null
                        manager.deleteRecentlyPlayedWithUndo(track.videoId)
                    }
                ) {
                    MusicTrackRow(
                        track = track,
                        indexNumber = idx + 1,
                        isCurrent = state.currentTrack?.videoId == track.videoId,
                        isPlaying = state.currentTrack?.videoId == track.videoId && state.isPlaying,
                        isFavorite = manager.isFavorite(track.videoId),
                        onClick = {
                            if (revealedRowKey != null) revealedRowKey = null
                            else onPlayTrack(track, state.recentlyPlayed)
                        },
                        onToggleFavorite = { manager.toggleFavorite(track) },
                        onAddQueue = { manager.addToQueueNext(track) },
                        onDownload = { onDownloadTrack(track) }
                    )
                }
            }
        }
        Spacer(Modifier.height(if (state.pendingUndoDelete != null) 56.dp else 4.dp))
    }
}

@Composable
private fun MusicTrackRow(
    track: MusicTrack,
    indexNumber: Int? = null,
    isCurrent: Boolean,
    isPlaying: Boolean,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onAddQueue: () -> Unit,
    onDownload: () -> Unit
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
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (indexNumber != null) {
            Text(
                text = "$indexNumber",
                color = if (isCurrent) palette.activePillBg else palette.textMuted,
                fontSize = 10.5.sp,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                modifier = Modifier.width(18.dp)
            )
        }
        TrackThumbnail(
            url = track.thumbnailUrl,
            size = 44.dp,
            cornerRadius = 9.dp,
            isPlaying = isPlaying
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = track.title,
                color = if (isCurrent) palette.activePillBg else palette.textPrimary,
                fontSize = 12.sp,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val meta = listOf(track.artist, track.durationText).filter { it.isNotBlank() }.joinToString(" • ")
            Text(
                text = meta.ifBlank { track.sourceLabel },
                color = palette.textSecondary,
                fontSize = 10.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = onToggleFavorite, modifier = Modifier.size(28.dp)) {
            Icon(
                if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                contentDescription = "Favorite",
                tint = if (isFavorite) palette.accentRed else palette.textMuted,
                modifier = Modifier.size(16.dp)
            )
        }
        IconButton(onClick = onAddQueue, modifier = Modifier.size(28.dp)) {
            Icon(
                Icons.AutoMirrored.Rounded.PlaylistAdd,
                contentDescription = "Play Next",
                tint = palette.textSecondary,
                modifier = Modifier.size(17.dp)
            )
        }
        IconButton(onClick = onDownload, modifier = Modifier.size(28.dp)) {
            Icon(
                Icons.Rounded.Download,
                contentDescription = "Save MP3",
                tint = palette.textSecondary,
                modifier = Modifier.size(15.dp)
            )
        }
    }
}

@Composable
private fun PlaylistCarouselCard(
    playlist: MusicPlaylistCard,
    onClick: () -> Unit
) {
    val palette = LocalCrestPalette.current
    Column(
        modifier = Modifier
            .width(126.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(palette.card)
            .border(1.dp, palette.border.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        TrackThumbnail(url = playlist.thumbnailUrl, size = 110.dp, cornerRadius = 10.dp)
        Text(
            text = playlist.title,
            color = palette.textPrimary,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (playlist.subtitle.isNotBlank()) {
            Text(
                text = playlist.subtitle,
                color = palette.textMuted,
                fontSize = 9.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MiniPlayerBar(
    track: MusicTrack,
    state: MusicPlayerUiState,
    onOpenPlayer: () -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit
) {
    val palette = LocalCrestPalette.current
    val progress = if (state.durationMs > 0L) {
        (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(palette.cardElevated)
            .border(1.dp, palette.activePillBg.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
            .clickable(onClick = onOpenPlayer)
    ) {
        if (state.isResolvingStream || state.isBuffering) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = palette.activePillBg,
                trackColor = palette.sliderTrack
            )
        } else {
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = palette.activePillBg,
                trackColor = palette.sliderTrack
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TrackThumbnail(url = track.thumbnailUrl, size = 36.dp, cornerRadius = 8.dp, isPlaying = state.isPlaying)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    track.title,
                    color = palette.textPrimary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    state.playbackError ?: track.artist.ifBlank { state.streamInfoLabel },
                    color = if (state.playbackError != null) palette.accentRed else palette.textSecondary,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onPrevious, modifier = Modifier.size(26.dp)) {
                Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", tint = palette.textPrimary, modifier = Modifier.size(18.dp))
            }
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(palette.activePillBg)
                    .clickable(onClick = onPlayPause),
                contentAlignment = Alignment.Center
            ) {
                if (state.isResolvingStream || state.isBuffering) {
                    CircularProgressIndicator(color = palette.activePillFg, strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
                } else {
                    Icon(
                        if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = "Play/Pause",
                        tint = palette.activePillFg,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
            IconButton(onClick = onNext, modifier = Modifier.size(26.dp)) {
                Icon(Icons.Rounded.SkipNext, contentDescription = "Next", tint = palette.textPrimary, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onClose, modifier = Modifier.size(24.dp)) {
                Icon(Icons.Rounded.Close, contentDescription = "Stop", tint = palette.textMuted, modifier = Modifier.size(15.dp))
            }
        }
    }
}

@Composable
private fun LoadingPlaceholderCard(message: String) {
    val palette = LocalCrestPalette.current
    CrestCard {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircularProgressIndicator(color = palette.activePillBg, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(message, color = palette.textSecondary, fontSize = 11.5.sp)
        }
    }
}

@Composable
private fun EmptyPlaceholderCard(message: String) {
    val palette = LocalCrestPalette.current
    CrestCard {
        Text(
            text = message,
            color = palette.textSecondary,
            fontSize = 11.5.sp,
            modifier = Modifier.padding(vertical = 6.dp)
        )
    }
}

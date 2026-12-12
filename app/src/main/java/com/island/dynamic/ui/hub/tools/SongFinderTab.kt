package com.island.dynamic.ui.hub.tools

import android.Manifest
import android.widget.Toast
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.island.dynamic.R
import com.island.dynamic.domain.model.HubOverlayAction
import com.island.dynamic.domain.model.HubToolId
import com.island.dynamic.tools.hub.ToolHubManager
import com.island.dynamic.tools.music.ArtworkCache
import com.island.dynamic.tools.music.MusicFormatUtils
import com.island.dynamic.tools.music.MusicTrack
import com.island.dynamic.tools.music.RecognizedSongItem
import com.island.dynamic.tools.music.SongFinderPhase
import com.island.dynamic.tools.music.getOnlineMusicManager
import com.island.dynamic.tools.music.getSongRecognizerManager
import com.island.dynamic.ui.hub.CrestActionHeader
import com.island.dynamic.ui.hub.CrestCard
import com.island.dynamic.ui.hub.CrestTokens
import com.island.dynamic.ui.hub.LocalCrestPalette
import com.island.dynamic.ui.hub.hasRuntimePermission
import com.island.dynamic.ui.hub.launchOverlayHubAction

/**
 * Shazam-style Ambient Song & Gojol Recognizer inside the Dynamic Island Tool-Hub.
 *
 * Tap the central pulsing sonar orb to listen to any nearby song or Bangla Gojol via the phone's
 * microphone, identify it with zero API keys, and immediately Play Online or Download (MP3 / Video).
 */
@Composable
fun SongFinderTab(
    hub: ToolHubManager,
    isPinned: Boolean,
    onTogglePin: () -> Unit,
    onSelectTool: (HubToolId) -> Unit,
    onOpenSettings: () -> Unit,
    onCollapse: () -> Unit
) {
    val context = LocalContext.current
    val palette = LocalCrestPalette.current
    val recognizer = remember(context) { getSongRecognizerManager(context) }
    val musicManager = remember(context) { getOnlineMusicManager(context) }

    val state by recognizer.state.collectAsState()
    val musicState by musicManager.state.collectAsState()
    var lyricsQuery by remember { mutableStateOf("") }

    val hasRegistry = LocalActivityResultRegistryOwner.current != null
    val micPermLauncher = if (hasRegistry) {
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) recognizer.startListening()
        }
    } else null

    LaunchedEffect(state.actionMessage) {
        val msg = state.actionMessage
        if (!msg.isNullOrBlank()) {
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            recognizer.clearActionMessage()
        }
    }

    val isListening = state.phase == SongFinderPhase.LISTENING
    val isMatching = state.phase == SongFinderPhase.MATCHING
    val isActive = isListening || isMatching

    val onTapCenterOrb: () -> Unit = {
        if (isActive) {
            recognizer.stopListening()
        } else if (hasRuntimePermission(context, Manifest.permission.RECORD_AUDIO)) {
            recognizer.startListening()
        } else if (micPermLauncher != null) {
            micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            launchOverlayHubAction(
                context = context,
                tool = HubToolId.SONG_FINDER,
                action = HubOverlayAction.REQUEST_MIC_PERMISSION,
                onCollapse = onCollapse
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CrestActionHeader(
            title = stringResource(R.string.song_finder_title),
            subtitle = when {
                isListening -> stringResource(R.string.song_finder_listening_badge, state.elapsedSec)
                isMatching -> stringResource(R.string.song_finder_matching_badge)
                state.history.isNotEmpty() -> "${state.history.size} ${stringResource(R.string.song_finder_found_count)}"
                else -> stringResource(R.string.song_finder_subtitle_idle)
            },
            isPinned = isPinned,
            onRefresh = null,
            onTogglePin = onTogglePin,
            onOpenSettings = onOpenSettings,
            onCollapse = onCollapse
        )

        // Hero Tap-to-Listen Sonar Orb Card
        CrestCard(padding = PaddingValues(vertical = 14.dp, horizontal = 12.dp)) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ListeningSonarOrb(
                    isListening = isListening,
                    isMatching = isMatching,
                    micLevel = state.micLevel,
                    accent = palette.activePillBg,
                    accentText = palette.activePillFg,
                    accentBlue = palette.accentBlue,
                    onClick = onTapCenterOrb
                )

                Text(
                    text = when {
                        isListening -> state.statusText.ifBlank { stringResource(R.string.song_finder_listening_hint) }
                        isMatching -> stringResource(R.string.song_finder_matching_hint)
                        else -> stringResource(R.string.song_finder_tap_to_identify)
                    },
                    color = CrestTokens.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center
                )

                Text(
                    text = if (isActive) {
                        stringResource(R.string.song_finder_tap_to_stop)
                    } else {
                        stringResource(R.string.song_finder_desc_hint)
                    },
                    color = CrestTokens.TextMuted,
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center
                )
            }
        }

        // Error / Not-Found Banner
        if (!state.errorText.isNullOrBlank()) {
            CrestCard(padding = PaddingValues(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Mic,
                        contentDescription = null,
                        tint = palette.accentAmber,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = state.errorText.orEmpty(),
                        color = CrestTokens.TextSecondary,
                        fontSize = 11.5.sp,
                        lineHeight = 15.5.sp,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Detected Song / Gojol Result Card
        val result = state.currentResult
        AnimatedVisibility(visible = result != null) {
            if (result != null) {
                val isThisTrackCurrent = result.youtubeVideoId.isNotBlank() &&
                    musicState.currentTrack?.videoId == result.youtubeVideoId
                val isThisTrackPlaying = isThisTrackCurrent && musicState.isPlaying

                RecognizedResultCard(
                    item = result,
                    isResolvingYoutube = state.isResolvingYoutube,
                    isCurrentlyPlaying = isThisTrackPlaying,
                    onPlayToggle = {
                        if (isThisTrackCurrent) {
                            musicManager.togglePlayPause()
                        } else {
                            recognizer.playRecognizedItem(result)
                        }
                    },
                    onOpenPlayer = {
                        if (!isThisTrackCurrent) {
                            recognizer.playRecognizedItem(result)
                        }
                        onSelectTool(HubToolId.MUSIC_STREAMER)
                    },
                    onDownloadMp3 = { recognizer.downloadAsMp3(result) },
                    onDownloadVideo = {
                        if (recognizer.prepareVideoDownload(result)) {
                            onSelectTool(HubToolId.VIDEO_DOWNLOADER)
                        } else {
                            Toast.makeText(context, "Resolving video link...", Toast.LENGTH_SHORT).show()
                        }
                    }
                )
            }
        }

        // Alternate Playable Versions (great for Gojol / cover / live versions)
        if (state.alternateTracks.isNotEmpty()) {
            CrestCard(padding = PaddingValues(10.dp)) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = stringResource(R.string.song_finder_other_versions),
                        color = CrestTokens.TextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    state.alternateTracks.take(4).forEach { track ->
                        val isPlayingThis = musicState.currentTrack?.videoId == track.videoId && musicState.isPlaying
                        CompactTrackRow(
                            title = track.title,
                            subtitle = listOf(track.artist, MusicFormatUtils.formatMs(track.durationMs))
                                .filter { it.isNotBlank() && it != "0:00" }
                                .joinToString(" • "),
                            coverUrl = track.thumbnailUrl,
                            isPlaying = isPlayingThis,
                            onPlay = {
                                if (musicState.currentTrack?.videoId == track.videoId) {
                                    musicManager.togglePlayPause()
                                } else {
                                    recognizer.playMusicTrack(track)
                                }
                            },
                            onDownloadMp3 = { recognizer.downloadTrackAsMp3(track) }
                        )
                    }
                }
            }
        }

        // Fallback Bangla / English Lyrics & Gojol Line Quick Search
        CrestCard(padding = PaddingValues(10.dp)) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(R.string.song_finder_lyrics_title),
                    color = CrestTokens.TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(CrestTokens.CardElevated)
                        .border(1.dp, CrestTokens.BorderDark, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = CrestTokens.TextMuted,
                        modifier = Modifier.size(16.dp)
                    )
                    Box(modifier = Modifier.weight(1f)) {
                        if (lyricsQuery.isEmpty()) {
                            Text(
                                text = stringResource(R.string.song_finder_lyrics_placeholder),
                                color = CrestTokens.TextMuted,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = lyricsQuery,
                            onValueChange = { lyricsQuery = it },
                            singleLine = true,
                            textStyle = TextStyle(color = CrestTokens.TextPrimary, fontSize = 12.sp),
                            cursorBrush = SolidColor(palette.activePillBg),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = { recognizer.searchByHeardLine(lyricsQuery) }
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (lyricsQuery.isNotEmpty()) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = null,
                            tint = CrestTokens.TextMuted,
                            modifier = Modifier
                                .size(16.dp)
                                .clickable { lyricsQuery = "" }
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(palette.activePillBg)
                            .clickable(enabled = !state.isSearchingLyrics && lyricsQuery.isNotBlank()) {
                                recognizer.searchByHeardLine(lyricsQuery)
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (state.isSearchingLyrics) {
                            CircularProgressIndicator(
                                strokeWidth = 1.8.dp,
                                color = palette.activePillFg,
                                modifier = Modifier.size(13.dp)
                            )
                        } else {
                            Text(
                                text = stringResource(R.string.song_finder_search_btn),
                                color = palette.activePillFg,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // Recent Detected History
        if (state.history.isNotEmpty()) {
            CrestCard(padding = PaddingValues(10.dp)) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.History,
                                contentDescription = null,
                                tint = CrestTokens.TextMuted,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = stringResource(R.string.song_finder_recent_title),
                                color = CrestTokens.TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { recognizer.clearHistory() }
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteSweep,
                                contentDescription = null,
                                tint = CrestTokens.TextMuted,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = stringResource(R.string.song_finder_clear),
                                color = CrestTokens.TextMuted,
                                fontSize = 10.5.sp
                            )
                        }
                    }

                    state.history.take(8).forEach { item ->
                        val isPlayingThis = item.youtubeVideoId.isNotBlank() &&
                            musicState.currentTrack?.videoId == item.youtubeVideoId &&
                            musicState.isPlaying
                        CompactTrackRow(
                            title = item.title,
                            subtitle = item.artist.ifBlank { item.album },
                            coverUrl = item.bestCoverUrl,
                            isPlaying = isPlayingThis,
                            onRowClick = { recognizer.selectHistoryItem(item) },
                            onPlay = {
                                if (item.youtubeVideoId.isNotBlank() &&
                                    musicState.currentTrack?.videoId == item.youtubeVideoId
                                ) {
                                    musicManager.togglePlayPause()
                                } else {
                                    recognizer.playRecognizedItem(item)
                                }
                            },
                            onDownloadMp3 = { recognizer.downloadAsMp3(item) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ListeningSonarOrb(
    isListening: Boolean,
    isMatching: Boolean,
    micLevel: Float,
    accent: Color,
    accentText: Color,
    accentBlue: Color,
    onClick: () -> Unit
) {
    val isActive = isListening || isMatching
    val infinite = rememberInfiniteTransition(label = "sonar_orb")
    val wave1 by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1550, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave1"
    )
    val wave2 by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1550, delayMillis = 720, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave2"
    )
    val levelScale by animateFloatAsState(
        targetValue = if (isListening) (1f + micLevel * 0.14f) else 1f,
        animationSpec = tween(durationMillis = 90),
        label = "mic_scale"
    )

    Box(
        modifier = Modifier.size(134.dp),
        contentAlignment = Alignment.Center
    ) {
        if (isActive) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val maxR = size.minDimension / 2f
                val baseR = maxR * 0.56f
                val r1 = baseR + (maxR - baseR) * wave1
                val r2 = baseR + (maxR - baseR) * wave2
                drawCircle(
                    color = accent.copy(alpha = (1f - wave1) * (0.45f + micLevel * 0.25f)),
                    radius = r1,
                    style = Stroke(width = 3.dp.toPx())
                )
                drawCircle(
                    color = accentBlue.copy(alpha = (1f - wave2) * 0.40f),
                    radius = r2,
                    style = Stroke(width = 2.5.dp.toPx())
                )
            }
        } else {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawCircle(
                    color = accent.copy(alpha = 0.14f),
                    radius = size.minDimension * 0.43f,
                    style = Stroke(width = 1.5.dp.toPx())
                )
            }
        }

        Box(
            modifier = Modifier
                .size(84.dp)
                .scale(levelScale)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        colors = if (isActive) listOf(accent, accentBlue) else listOf(accent, accent.copy(alpha = 0.82f))
                    )
                )
                .border(2.dp, Color.White.copy(alpha = 0.28f), CircleShape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            if (isMatching) {
                CircularProgressIndicator(
                    strokeWidth = 3.dp,
                    color = accentText,
                    modifier = Modifier.size(30.dp)
                )
            } else {
                Icon(
                    imageVector = if (isListening) Icons.Rounded.Stop else Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = accentText,
                    modifier = Modifier.size(36.dp)
                )
            }
        }
    }
}

@Composable
private fun RecognizedResultCard(
    item: RecognizedSongItem,
    isResolvingYoutube: Boolean,
    isCurrentlyPlaying: Boolean,
    onPlayToggle: () -> Unit,
    onOpenPlayer: () -> Unit,
    onDownloadMp3: () -> Unit,
    onDownloadVideo: () -> Unit
) {
    val palette = LocalCrestPalette.current
    CrestCard(padding = PaddingValues(11.dp)) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SongArtThumb(url = item.bestCoverUrl, size = 58.dp, radius = 12.dp)
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = item.title,
                        color = CrestTokens.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (item.artist.isNotBlank()) {
                        Text(
                            text = item.artist,
                            color = CrestTokens.TextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    val meta = listOf(item.album, item.releaseYear, item.genre)
                        .filter { it.isNotBlank() }
                        .joinToString(" • ")
                    if (meta.isNotBlank()) {
                        Text(
                            text = meta,
                            color = CrestTokens.TextMuted,
                            fontSize = 10.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (isResolvingYoutube) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        color = palette.activePillBg,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = stringResource(R.string.song_finder_fetching_stream),
                        color = CrestTokens.TextMuted,
                        fontSize = 11.sp
                    )
                }
            }

            // Instant 1-Tap Actions: Play Online, Download MP3, Download Video
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Primary Play / Pause Online button
                Row(
                    modifier = Modifier
                        .weight(1.25f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.activePillBg)
                        .clickable(enabled = !isResolvingYoutube, onClick = onPlayToggle)
                        .padding(vertical = 8.dp, horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = if (isCurrentlyPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = palette.activePillFg,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (isCurrentlyPlaying) {
                            stringResource(R.string.song_finder_pause_btn)
                        } else {
                            stringResource(R.string.song_finder_play_btn)
                        },
                        color = palette.activePillFg,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }

                // Download MP3 button
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(CrestTokens.CardElevated)
                        .border(1.dp, CrestTokens.BorderDark, RoundedCornerShape(10.dp))
                        .clickable(enabled = !isResolvingYoutube, onClick = onDownloadMp3)
                        .padding(vertical = 8.dp, horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = null,
                        tint = CrestTokens.TextPrimary,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.song_finder_mp3_btn),
                        color = CrestTokens.TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }

                // Download Video button
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(CrestTokens.CardElevated)
                        .border(1.dp, CrestTokens.BorderDark, RoundedCornerShape(10.dp))
                        .clickable(
                            enabled = !isResolvingYoutube && item.youtubeVideoId.isNotBlank(),
                            onClick = onDownloadVideo
                        )
                        .padding(vertical = 8.dp, horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VideoLibrary,
                        contentDescription = null,
                        tint = CrestTokens.TextPrimary,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.song_finder_video_btn),
                        color = CrestTokens.TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }

            // Open in full Island Music Player
            if (item.youtubeVideoId.isNotBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(9.dp))
                        .background(palette.activePillBg.copy(alpha = 0.14f))
                        .clickable(onClick = onOpenPlayer)
                        .padding(vertical = 6.dp, horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Headphones,
                        contentDescription = null,
                        tint = palette.activePillBg,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = stringResource(R.string.song_finder_open_music_player),
                        color = palette.activePillBg,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactTrackRow(
    title: String,
    subtitle: String,
    coverUrl: String,
    isPlaying: Boolean,
    onRowClick: (() -> Unit)? = null,
    onPlay: () -> Unit,
    onDownloadMp3: () -> Unit
) {
    val palette = LocalCrestPalette.current
    val baseModifier = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(10.dp))
        .background(CrestTokens.CardElevated.copy(alpha = 0.72f))
    val rowModifier = if (onRowClick != null) {
        baseModifier.clickable(onClick = onRowClick)
    } else {
        baseModifier
    }
    Row(
        modifier = rowModifier.padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SongArtThumb(url = coverUrl, size = 36.dp, radius = 8.dp)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = CrestTokens.TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    color = CrestTokens.TextMuted,
                    fontSize = 10.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(palette.activePillBg)
                .clickable(onClick = onPlay),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = palette.activePillFg,
                modifier = Modifier.size(16.dp)
            )
        }
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(CrestTokens.CardDark)
                .border(1.dp, CrestTokens.BorderDark, CircleShape)
                .clickable(onClick = onDownloadMp3),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Download,
                contentDescription = null,
                tint = CrestTokens.TextPrimary,
                modifier = Modifier.size(15.dp)
            )
        }
    }
}

@Composable
private fun SongArtThumb(
    url: String,
    size: Dp,
    radius: Dp
) {
    val bmp by produceState<ImageBitmap?>(initialValue = ArtworkCache.peek(url)?.asImageBitmap(), key1 = url) {
        if (url.isNotBlank()) {
            value = ArtworkCache.loadBitmap(url, maxSizePx = 256)?.asImageBitmap()
        } else {
            value = null
        }
    }
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(radius))
            .background(CrestTokens.CardElevated)
            .border(1.dp, CrestTokens.BorderDark, RoundedCornerShape(radius)),
        contentAlignment = Alignment.Center
    ) {
        val loaded = bmp
        if (loaded != null) {
            Image(
                bitmap = loaded,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = CrestTokens.TextMuted,
                modifier = Modifier.size(size * 0.45f)
            )
        }
    }
}

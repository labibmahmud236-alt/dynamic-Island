package com.island.dynamic.ui.hub.tools

import android.Manifest
import android.app.Activity
import android.media.projection.MediaProjectionManager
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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
import com.island.dynamic.tools.music.RecognizedSongItem
import com.island.dynamic.tools.music.SongCaptureSource
import com.island.dynamic.tools.music.SongFinderPhase
import com.island.dynamic.tools.music.getOnlineMusicManager
import com.island.dynamic.tools.music.getSongRecognizerManager
import com.island.dynamic.ui.hub.CrestActionHeader
import com.island.dynamic.ui.hub.CrestCard
import com.island.dynamic.ui.hub.CrestTokens
import com.island.dynamic.ui.hub.LocalCrestPalette
import com.island.dynamic.ui.hub.LocalIsOverlaySurface
import com.island.dynamic.ui.hub.hasRuntimePermission
import com.island.dynamic.ui.hub.launchOverlayHubAction
import kotlinx.coroutines.delay

/**
 * Dual-Engine Ambient Song & Gojol Finder inside the Dynamic Island Tool-Hub.
 *
 * - Tap the center sonar orb ONCE: listens automatically and AUTO-STOPS the instant a song or
 *   gojol is detected, bringing the result card right to the very top with 1-tap Play Online,
 *   MP3 Download, and Video Download buttons.
 * - Also includes a 1-tap Bangla Gojol Voice Lyrics Match engine (`SpeechRecognizer` `bn-BD`)
 *   for local Bangla Gojols not in global fingerprint catalogs.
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
    val isOverlay = LocalIsOverlaySurface.current
    val recognizer = remember(context) { getSongRecognizerManager(context) }
    val musicManager = remember(context) { getOnlineMusicManager(context) }

    val state by recognizer.state.collectAsState()
    val musicState by musicManager.state.collectAsState()
    val hubUiState by hub.coordinator.uiState.collectAsState()
    val scrollState = rememberScrollState()
    var lyricsQuery by remember { mutableStateOf("") }
    var pendingPermAction by remember { mutableStateOf(0) } // 0=none, 1=mic, 2=voice, 3=phoneInternal
    var pendingLyricsFocus by remember { mutableStateOf(false) }
    val lyricsFocusRequester = remember { FocusRequester() }
    val internalSupported = remember { recognizer.isInternalAudioSupported() }

    val hasRegistry = LocalActivityResultRegistryOwner.current != null
    val internalAudioProjLauncher = if (hasRegistry) {
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
            val data = res.data
            if (res.resultCode == Activity.RESULT_OK && data != null) {
                recognizer.startInternalAudioCapture(res.resultCode, data)
            }
        }
    } else null

    val triggerInternalAudioCapture: () -> Unit = {
        hub.coordinator.setHubKeyboardRequested(false)
        if (internalAudioProjLauncher != null) {
            val mpm = context.getSystemService(MediaProjectionManager::class.java)
            mpm?.createScreenCaptureIntent()?.let { internalAudioProjLauncher.launch(it) }
        } else {
            launchOverlayHubAction(
                context = context,
                tool = HubToolId.SONG_FINDER,
                action = HubOverlayAction.START_SONG_INTERNAL_AUDIO,
                onCollapse = onCollapse
            )
        }
    }

    val micPermLauncher = if (hasRegistry) {
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            val next = pendingPermAction
            pendingPermAction = 0
            if (granted) {
                when (next) {
                    2 -> recognizer.startVoiceLyricsRecognition("bn-BD")
                    3 -> triggerInternalAudioCapture()
                    else -> recognizer.startListening()
                }
            }
        }
    } else null

    LaunchedEffect(pendingLyricsFocus, hubUiState.hubKeyboardRequested) {
        if (pendingLyricsFocus && hubUiState.hubKeyboardRequested) {
            delay(90L)
            runCatching { lyricsFocusRequester.requestFocus() }
            pendingLyricsFocus = false
        }
    }

    LaunchedEffect(state.actionMessage) {
        val msg = state.actionMessage
        if (!msg.isNullOrBlank()) {
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            recognizer.clearActionMessage()
        }
    }

    // Automatically scroll to the very top whenever a song/gojol is freshly detected!
    LaunchedEffect(state.currentResult?.id, state.phase) {
        if (state.phase == SongFinderPhase.FOUND && state.currentResult != null) {
            scrollState.animateScrollTo(0)
        }
    }

    val isAcousticListening = state.phase == SongFinderPhase.LISTENING
    val isVoiceListening = state.phase == SongFinderPhase.VOICE_LISTENING
    val isMatching = state.phase == SongFinderPhase.MATCHING
    val isActive = isAcousticListening || isVoiceListening || isMatching
    val showResultFrontAndCenter = !isActive && state.phase == SongFinderPhase.FOUND && state.currentResult != null

    val ensureMicAndRun: (Int, () -> Unit) -> Unit = { actionCode, action ->
        hub.coordinator.setHubKeyboardRequested(false)
        if (hasRuntimePermission(context, Manifest.permission.RECORD_AUDIO)) {
            action()
        } else if (micPermLauncher != null) {
            pendingPermAction = actionCode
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

    val onStartAcousticListen: () -> Unit = {
        if (!isActive) {
            if (state.captureSource == SongCaptureSource.PHONE_INTERNAL_AUDIO && internalSupported) {
                ensureMicAndRun(3) { triggerInternalAudioCapture() }
            } else {
                ensureMicAndRun(1) { recognizer.startListening() }
            }
        }
    }

    val onStartPhoneAudioListen: () -> Unit = {
        if (!isActive && internalSupported) {
            recognizer.setCaptureSource(SongCaptureSource.PHONE_INTERNAL_AUDIO)
            ensureMicAndRun(3) { triggerInternalAudioCapture() }
        }
    }

    val onStartVoiceGojolMatch: () -> Unit = {
        if (!isActive) {
            ensureMicAndRun(2) { recognizer.startVoiceLyricsRecognition("bn-BD") }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(scrollState),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CrestActionHeader(
            title = stringResource(R.string.song_finder_title),
            subtitle = when {
                isAcousticListening -> stringResource(R.string.song_finder_listening_badge, state.elapsedSec)
                isVoiceListening -> stringResource(R.string.song_finder_voice_badge)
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

        // 1. FRONT & CENTER DETECTED RESULT (shown right at the very top when found — ZERO scrolling!)
        val result = state.currentResult
        if (showResultFrontAndCenter && result != null) {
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
                        Toast.makeText(context, "Resolving video link…", Toast.LENGTH_SHORT).show()
                    }
                }
            )

            // Compact "Listen Again", "Phone Audio", & "Bangla Gojol Voice" controls right below the detected track
            if (internalSupported) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(CrestTokens.CardDark)
                        .border(1.dp, CrestTokens.BorderDark, RoundedCornerShape(10.dp))
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val isPhoneMode = state.captureSource == SongCaptureSource.PHONE_INTERNAL_AUDIO
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (!isPhoneMode) palette.activePillBg else Color.Transparent)
                            .clickable { recognizer.setCaptureSource(SongCaptureSource.MIC_AND_SPEAKER) }
                            .padding(vertical = 5.dp, horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Mic,
                            contentDescription = null,
                            tint = if (!isPhoneMode) palette.activePillFg else CrestTokens.TextSecondary,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.song_finder_source_mic),
                            color = if (!isPhoneMode) palette.activePillFg else CrestTokens.TextSecondary,
                            fontSize = 10.5.sp,
                            fontWeight = if (!isPhoneMode) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isPhoneMode) palette.activePillBg else Color.Transparent)
                            .clickable { recognizer.setCaptureSource(SongCaptureSource.PHONE_INTERNAL_AUDIO) }
                            .padding(vertical = 5.dp, horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhoneAndroid,
                            contentDescription = null,
                            tint = if (isPhoneMode) palette.activePillFg else CrestTokens.TextSecondary,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.song_finder_source_phone),
                            color = if (isPhoneMode) palette.activePillFg else CrestTokens.TextSecondary,
                            fontSize = 10.5.sp,
                            fontWeight = if (isPhoneMode) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(11.dp))
                        .background(palette.activePillBg)
                        .clickable(onClick = onStartAcousticListen)
                        .padding(vertical = 8.dp, horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = palette.activePillFg,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = stringResource(R.string.song_finder_listen_again),
                        color = palette.activePillFg,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(11.dp))
                        .background(CrestTokens.CardDark)
                        .border(1.dp, CrestTokens.BorderDark, RoundedCornerShape(11.dp))
                        .clickable(onClick = onStartVoiceGojolMatch)
                        .padding(vertical = 8.dp, horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RecordVoiceOver,
                        contentDescription = null,
                        tint = palette.activePillBg,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = stringResource(R.string.song_finder_voice_gojol_btn),
                        color = CrestTokens.TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        } else {
            // 2. HERO TAP-TO-LISTEN SONAR ORB CARD (Auto-stops automatically once matched!)
            CrestCard(padding = PaddingValues(vertical = 12.dp, horizontal = 12.dp)) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    ListeningSonarOrb(
                        isListening = isAcousticListening || isVoiceListening,
                        isVoiceMode = isVoiceListening,
                        isMatching = isMatching,
                        micLevel = state.micLevel,
                        accent = palette.activePillBg,
                        accentText = palette.activePillFg,
                        accentBlue = palette.accentBlue,
                        onClick = {
                            if (!isActive) onStartAcousticListen()
                        }
                    )

                    Text(
                        text = when {
                            isVoiceListening -> stringResource(R.string.song_finder_voice_listening_hint)
                            isAcousticListening && state.isUsingInternalAudio -> stringResource(R.string.song_finder_phone_listening)
                            isAcousticListening -> stringResource(R.string.song_finder_auto_stop_listening)
                            isMatching -> stringResource(R.string.song_finder_matching_hint)
                            else -> stringResource(R.string.song_finder_tap_to_identify)
                        },
                        color = CrestTokens.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center
                    )

                    if (isVoiceListening && state.heardVoicePreview.isNotBlank()) {
                        Text(
                            text = "“${state.heardVoicePreview}”",
                            color = palette.activePillBg,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (isActive) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(99.dp))
                                .background(CrestTokens.CardElevated)
                                .border(1.dp, CrestTokens.BorderDark, RoundedCornerShape(99.dp))
                                .clickable { recognizer.stopListening() }
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = null,
                                tint = CrestTokens.TextMuted,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = stringResource(R.string.song_finder_cancel_btn),
                                color = CrestTokens.TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    } else {
                        if (internalSupported) {
                            // 2-mode capture source switcher: Speaker/Nearby vs Direct Phone Audio (Facebook/TikTok/YouTube/Headphones)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(CrestTokens.CardElevated)
                                    .border(1.dp, CrestTokens.BorderDark, RoundedCornerShape(11.dp))
                                    .padding(3.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                val isPhoneMode = state.captureSource == SongCaptureSource.PHONE_INTERNAL_AUDIO
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (!isPhoneMode) palette.activePillBg else Color.Transparent)
                                        .clickable { recognizer.setCaptureSource(SongCaptureSource.MIC_AND_SPEAKER) }
                                        .padding(vertical = 6.dp, horizontal = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Mic,
                                        contentDescription = null,
                                        tint = if (!isPhoneMode) palette.activePillFg else CrestTokens.TextSecondary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = stringResource(R.string.song_finder_source_mic),
                                        color = if (!isPhoneMode) palette.activePillFg else CrestTokens.TextSecondary,
                                        fontSize = 10.5.sp,
                                        fontWeight = if (!isPhoneMode) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (isPhoneMode) palette.activePillBg else Color.Transparent)
                                        .clickable { recognizer.setCaptureSource(SongCaptureSource.PHONE_INTERNAL_AUDIO) }
                                        .padding(vertical = 6.dp, horizontal = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PhoneAndroid,
                                        contentDescription = null,
                                        tint = if (isPhoneMode) palette.activePillFg else CrestTokens.TextSecondary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = stringResource(R.string.song_finder_source_phone),
                                        color = if (isPhoneMode) palette.activePillFg else CrestTokens.TextSecondary,
                                        fontSize = 10.5.sp,
                                        fontWeight = if (isPhoneMode) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        Text(
                            text = if (state.captureSource == SongCaptureSource.PHONE_INTERNAL_AUDIO && internalSupported) {
                                stringResource(R.string.song_finder_desc_phone_hint)
                            } else {
                                stringResource(R.string.song_finder_desc_hint)
                            },
                            color = CrestTokens.TextMuted,
                            fontSize = 11.sp,
                            textAlign = TextAlign.Center
                        )

                        // Quick 1-tap Bangla Gojol Voice Match button for local Bangla Gojols!
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.activePillBg.copy(alpha = 0.14f))
                                .border(1.dp, palette.activePillBg.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                                .clickable(onClick = onStartVoiceGojolMatch)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.RecordVoiceOver,
                                contentDescription = null,
                                tint = palette.activePillBg,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = stringResource(R.string.song_finder_voice_gojol_full_btn),
                                color = palette.activePillBg,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        // Error / Not-Found Banner with 1-tap Retry & Bangla Gojol Voice fallback
        if (!state.errorText.isNullOrBlank() && !isActive) {
            CrestCard(padding = PaddingValues(10.dp)) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(9.dp))
                                .background(CrestTokens.CardElevated)
                                .clickable(onClick = onStartAcousticListen)
                                .padding(vertical = 6.dp, horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                tint = CrestTokens.TextPrimary,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.song_finder_retry_btn),
                                color = CrestTokens.TextPrimary,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (internalSupported && state.captureSource != SongCaptureSource.PHONE_INTERNAL_AUDIO) {
                            Row(
                                modifier = Modifier
                                    .weight(1.1f)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(palette.accentBlue.copy(alpha = 0.18f))
                                    .border(1.dp, palette.accentBlue.copy(alpha = 0.4f), RoundedCornerShape(9.dp))
                                    .clickable(onClick = onStartPhoneAudioListen)
                                    .padding(vertical = 6.dp, horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PhoneAndroid,
                                    contentDescription = null,
                                    tint = palette.accentBlue,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = stringResource(R.string.song_finder_source_phone),
                                    color = palette.accentBlue,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Row(
                            modifier = Modifier
                                .weight(1.15f)
                                .clip(RoundedCornerShape(9.dp))
                                .background(palette.activePillBg)
                                .clickable(onClick = onStartVoiceGojolMatch)
                                .padding(vertical = 6.dp, horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.RecordVoiceOver,
                                contentDescription = null,
                                tint = palette.activePillFg,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.song_finder_voice_gojol_btn),
                                color = palette.activePillFg,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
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
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clickable(enabled = isOverlay && !hubUiState.hubKeyboardRequested) {
                                pendingLyricsFocus = true
                                hub.coordinator.setHubKeyboardRequested(true)
                            }
                    ) {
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
                            enabled = !isOverlay || hubUiState.hubKeyboardRequested,
                            singleLine = true,
                            textStyle = TextStyle(color = CrestTokens.TextPrimary, fontSize = 12.sp),
                            cursorBrush = SolidColor(palette.activePillBg),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = {
                                    hub.coordinator.setHubKeyboardRequested(false)
                                    recognizer.searchByHeardLine(lyricsQuery)
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(lyricsFocusRequester)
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
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Mic,
                            contentDescription = null,
                            tint = palette.activePillBg,
                            modifier = Modifier
                                .size(17.dp)
                                .clickable(onClick = onStartVoiceGojolMatch)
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
    isVoiceMode: Boolean,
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
            animation = tween(durationMillis = 1450, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave1"
    )
    val wave2 by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1450, delayMillis = 680, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave2"
    )
    val levelScale by animateFloatAsState(
        targetValue = if (isListening) (1f + micLevel * 0.16f) else 1f,
        animationSpec = tween(durationMillis = 85),
        label = "mic_scale"
    )

    Box(
        modifier = Modifier.size(126.dp),
        contentAlignment = Alignment.Center
    ) {
        if (isActive) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val maxR = size.minDimension / 2f
                val baseR = maxR * 0.56f
                val r1 = baseR + (maxR - baseR) * wave1
                val r2 = baseR + (maxR - baseR) * wave2
                drawCircle(
                    color = accent.copy(alpha = (1f - wave1) * (0.48f + micLevel * 0.28f)),
                    radius = r1,
                    style = Stroke(width = 3.dp.toPx())
                )
                drawCircle(
                    color = accentBlue.copy(alpha = (1f - wave2) * 0.44f),
                    radius = r2,
                    style = Stroke(width = 2.5.dp.toPx())
                )
            }
        } else {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawCircle(
                    color = accent.copy(alpha = 0.16f),
                    radius = size.minDimension * 0.43f,
                    style = Stroke(width = 1.5.dp.toPx())
                )
            }
        }

        Box(
            modifier = Modifier
                .size(80.dp)
                .scale(levelScale)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        colors = if (isActive) listOf(accent, accentBlue) else listOf(accent, accent.copy(alpha = 0.84f))
                    )
                )
                .border(2.dp, Color.White.copy(alpha = 0.30f), CircleShape)
                .clickable(enabled = !isActive, onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            if (isMatching) {
                CircularProgressIndicator(
                    strokeWidth = 3.dp,
                    color = accentText,
                    modifier = Modifier.size(28.dp)
                )
            } else {
                Icon(
                    imageVector = if (isVoiceMode) Icons.Rounded.RecordVoiceOver else Icons.Rounded.GraphicEq,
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
    CrestCard(padding = PaddingValues(12.dp)) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            // Match Confirmed Badge
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = palette.toggleGreen,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = if (item.matchedByLyrics) {
                        stringResource(R.string.song_finder_match_lyrics_badge)
                    } else {
                        stringResource(R.string.song_finder_match_detected_badge)
                    },
                    color = palette.toggleGreen,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SongArtThumb(url = item.bestCoverUrl, size = 62.dp, radius = 12.dp)
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = item.title,
                        color = CrestTokens.TextPrimary,
                        fontSize = 14.5.sp,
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

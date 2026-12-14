package com.island.dynamic.ui.hub.tools

import android.Manifest
import android.app.Activity
import android.media.projection.MediaProjectionManager
import android.widget.Toast
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.island.dynamic.R
import com.island.dynamic.domain.model.HubOverlayAction
import com.island.dynamic.domain.model.HubToolId
import com.island.dynamic.tools.hub.ToolHubManager
import com.island.dynamic.tools.music.ArtworkCache
import com.island.dynamic.tools.music.DeletedHistorySnapshot
import com.island.dynamic.tools.music.MusicFormatUtils
import com.island.dynamic.tools.music.RecognizedSongItem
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
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 2-Page Song & Gojol Finder inside the Dynamic Island Tool-Hub:
 *
 * - **Page 0 (`Detect`):** Single unified Tap-to-Listen sonar orb that automatically hears BOTH
 *   phone audio (Facebook, TikTok, YouTube, headphones) and nearby external speakers — plus
 *   one-tap **Voice Words** (`bn-BD` Bangla Gojol & songs) and **Hum / Tune** (YIN pitch-contour
 *   + DTW + Musipedia + optional Gemini multimodal hum recognition) and lyrics quick-search.
 * - **Page 1 (`Results`):** Dedicated results & history screen. Automatically opens the instant
 *   a new song or gojol is detected, presenting the matched track front-and-center with 1-tap
 *   Play Online, MP3 Download, Video Download, Other Versions, and saved detection history.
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

    val detectScrollState = rememberScrollState()
    val resultsScrollState = rememberScrollState()
    val uiScope = rememberCoroutineScope()
    val isFreshRecentMatch = state.phase == SongFinderPhase.FOUND &&
        state.currentResult != null &&
        (System.currentTimeMillis() - (state.currentResult?.detectedAtMs ?: 0L)) in 0L..12_000L
    var activePage by rememberSaveable { mutableIntStateOf(if (isFreshRecentMatch) 1 else 0) } // 0 = Detect, 1 = Results
    var lastNavigatedNonce by rememberSaveable { mutableLongStateOf(state.lastDetectionNonce) }
    var revealedHistoryId by remember { mutableStateOf<String?>(null) }
    var undoSnapshot by remember { mutableStateOf<DeletedHistorySnapshot?>(null) }
    var undoNonce by remember { mutableLongStateOf(0L) }
    var lyricsQuery by remember { mutableStateOf("") }
    var pendingPermAction by remember { mutableIntStateOf(0) } // 0=none, 1=autoAcoustic, 2=voice, 3=phoneInternal, 4=humTune
    var pendingLyricsFocus by remember { mutableStateOf(false) }
    val lyricsFocusRequester = remember { FocusRequester() }
    val internalSupported = remember { recognizer.isInternalAudioSupported() }

    val hasRegistry = LocalActivityResultRegistryOwner.current != null
    val internalAudioProjLauncher = if (hasRegistry) {
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
            val data = res.data
            if (res.resultCode == Activity.RESULT_OK && data != null) {
                recognizer.startInternalAudioCapture(res.resultCode, data)
            } else {
                // If user cancels system capture prompt, seamlessly fall back to speaker mic
                recognizer.startListening()
            }
        }
    } else null

    val triggerInternalAudioCapture: () -> Unit = {
        hub.coordinator.setHubKeyboardRequested(false)
        if (internalAudioProjLauncher != null) {
            val mpm = context.getSystemService(MediaProjectionManager::class.java)
            mpm?.createScreenCaptureIntent()?.let { internalAudioProjLauncher.launch(it) }
                ?: recognizer.startListening()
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
                    4 -> recognizer.startHumMelodyRecognition()
                    else -> {
                        if (recognizer.shouldPreferInternalAudioAuto()) {
                            triggerInternalAudioCapture()
                        } else {
                            recognizer.startListening()
                        }
                    }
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

    // Automatically jump to Page 1 (Results) the instant a NEW song/gojol/tune is detected!
    LaunchedEffect(state.lastDetectionNonce, state.phase, state.currentResult?.id) {
        if (state.lastDetectionNonce > lastNavigatedNonce &&
            state.phase == SongFinderPhase.FOUND &&
            state.currentResult != null
        ) {
            lastNavigatedNonce = state.lastDetectionNonce
            activePage = 1
            resultsScrollState.animateScrollTo(0)
        }
    }

    val isAcousticListening = state.phase == SongFinderPhase.LISTENING
    val isVoiceListening = state.phase == SongFinderPhase.VOICE_LISTENING
    val isHumListening = state.phase == SongFinderPhase.HUM_LISTENING
    val isMatching = state.phase == SongFinderPhase.MATCHING
    val isActive = isAcousticListening || isVoiceListening || isHumListening || isMatching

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

    // Single unified auto-detect action: hears BOTH phone playback & external speakers automatically!
    val onStartUnifiedDetect: () -> Unit = {
        if (!isActive) {
            activePage = 0
            ensureMicAndRun(1) {
                if (recognizer.shouldPreferInternalAudioAuto()) {
                    triggerInternalAudioCapture()
                } else {
                    recognizer.startListening()
                }
            }
        }
    }

    val onStartDirectPhoneFallback: () -> Unit = {
        if (!isActive && internalSupported) {
            activePage = 0
            ensureMicAndRun(3) { triggerInternalAudioCapture() }
        }
    }

    val onStartVoiceGojolMatch: () -> Unit = {
        if (!isActive) {
            activePage = 0
            ensureMicAndRun(2) { recognizer.startVoiceLyricsRecognition("bn-BD") }
        }
    }

    val onStartHumTuneMatch: () -> Unit = {
        if (!isActive) {
            activePage = 0
            ensureMicAndRun(4) { recognizer.startHumMelodyRecognition() }
        }
    }

    val triggerDeleteHistoryItem: (String) -> Unit = { itemId ->
        if (revealedHistoryId == itemId) revealedHistoryId = null
        recognizer.deleteHistoryItem(itemId)?.let { snap ->
            undoSnapshot = snap
            undoNonce += 1L
        }
    }

    val triggerClearHistoryWithUndo: () -> Unit = {
        revealedHistoryId = null
        recognizer.clearHistoryWithUndo()?.let { snap ->
            undoSnapshot = snap
            undoNonce += 1L
        }
    }

    // Auto-dismiss Chrome-style Undo popup after 7 seconds
    LaunchedEffect(undoNonce) {
        if (undoSnapshot != null) {
            delay(UNDO_BANNER_DURATION_MS)
            undoSnapshot = null
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
        CrestActionHeader(
            title = stringResource(R.string.song_finder_title),
            subtitle = when {
                isAcousticListening -> stringResource(R.string.song_finder_listening_badge, state.elapsedSec)
                isVoiceListening -> stringResource(R.string.song_finder_voice_badge)
                isHumListening -> stringResource(R.string.song_finder_hum_badge)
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

        // 2-Page Switcher: [ Detect ]  |  [ Results (N) ]
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(CrestTokens.CardDark)
                .border(1.dp, CrestTokens.BorderDark, RoundedCornerShape(12.dp))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val detectSelected = activePage == 0
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (detectSelected) palette.activePillBg else Color.Transparent)
                    .clickable { activePage = 0 }
                    .padding(vertical = 6.dp, horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = if (detectSelected) palette.activePillFg else CrestTokens.TextSecondary,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = stringResource(R.string.song_finder_tab_detect),
                    color = if (detectSelected) palette.activePillFg else CrestTokens.TextSecondary,
                    fontSize = 11.5.sp,
                    fontWeight = if (detectSelected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1
                )
            }

            val resultsSelected = activePage == 1
            val resultsCount = state.history.size
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (resultsSelected) palette.activePillBg else Color.Transparent)
                    .clickable { activePage = 1 }
                    .padding(vertical = 6.dp, horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.History,
                    contentDescription = null,
                    tint = if (resultsSelected) palette.activePillFg else CrestTokens.TextSecondary,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = if (resultsCount > 0) {
                        "${stringResource(R.string.song_finder_tab_results)} ($resultsCount)"
                    } else {
                        stringResource(R.string.song_finder_tab_results)
                    },
                    color = if (resultsSelected) palette.activePillFg else CrestTokens.TextSecondary,
                    fontSize = 11.5.sp,
                    fontWeight = if (resultsSelected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (activePage == 0) {
            // ================= PAGE 0: CLEAN DEDICATED DETECT STUDIO =================
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(detectScrollState),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CrestCard(padding = PaddingValues(vertical = 14.dp, horizontal = 12.dp)) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ListeningSonarOrb(
                            isListening = isAcousticListening || isVoiceListening || isHumListening,
                            isVoiceMode = isVoiceListening,
                            isHumMode = isHumListening,
                            isMatching = isMatching,
                            micLevel = state.micLevel,
                            accent = palette.activePillBg,
                            accentText = palette.activePillFg,
                            accentBlue = palette.accentBlue,
                            onClick = {
                                if (!isActive) onStartUnifiedDetect()
                            }
                        )

                        Text(
                            text = when {
                                isHumListening -> stringResource(R.string.song_finder_hum_listening_hint)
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

                        // Live animated pitch ribbon + current musical note while humming a tune!
                        if (isHumListening) {
                            HumPitchRibbon(
                                pitchPoints = state.humPitchHistory,
                                currentNote = state.currentMusicalNote,
                                accent = palette.activePillBg,
                                accentBlue = palette.accentBlue
                            )
                        }

                        if (isActive) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (isHumListening && state.elapsedSec >= 3) {
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(99.dp))
                                            .background(palette.activePillBg)
                                            .clickable { recognizer.finishHumEarly() }
                                            .padding(horizontal = 12.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Search,
                                            contentDescription = null,
                                            tint = palette.activePillFg,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = stringResource(R.string.song_finder_hum_match_now_btn),
                                            color = palette.activePillFg,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(99.dp))
                                        .background(CrestTokens.CardElevated)
                                        .border(1.dp, CrestTokens.BorderDark, RoundedCornerShape(99.dp))
                                        .clickable { recognizer.stopListening() }
                                        .padding(horizontal = 12.dp, vertical = 5.dp),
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
                            }
                        } else {
                            Text(
                                text = stringResource(R.string.song_finder_desc_hint),
                                color = CrestTokens.TextMuted,
                                fontSize = 11.sp,
                                textAlign = TextAlign.Center
                            )

                            Spacer(Modifier.height(2.dp))

                            Text(
                                text = stringResource(R.string.song_finder_voice_or_tune_label),
                                color = CrestTokens.TextSecondary,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Medium,
                                textAlign = TextAlign.Center
                            )

                            // Dual Voice Words + Hum / Tune Match buttons for Bangla Gojols & Songs!
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(palette.activePillBg.copy(alpha = 0.14f))
                                        .border(1.dp, palette.activePillBg.copy(alpha = 0.36f), RoundedCornerShape(10.dp))
                                        .clickable(onClick = onStartVoiceGojolMatch)
                                        .padding(horizontal = 8.dp, vertical = 7.dp),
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
                                        text = stringResource(R.string.song_finder_voice_gojol_full_btn),
                                        color = palette.activePillBg,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(palette.accentBlue.copy(alpha = 0.15f))
                                        .border(1.dp, palette.accentBlue.copy(alpha = 0.38f), RoundedCornerShape(10.dp))
                                        .clickable(onClick = onStartHumTuneMatch)
                                        .padding(horizontal = 8.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.MusicNote,
                                        contentDescription = null,
                                        tint = palette.accentBlue,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = stringResource(R.string.song_finder_hum_tune_btn),
                                        color = palette.accentBlue,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                // Error / Not-Found Banner with 1-tap Retry, Hum/Tune & Voice fallback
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
                                        .clickable(onClick = onStartUnifiedDetect)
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
                                if (state.offerPhoneDirectFallback && internalSupported) {
                                    Row(
                                        modifier = Modifier
                                            .weight(1.1f)
                                            .clip(RoundedCornerShape(9.dp))
                                            .background(palette.accentBlue.copy(alpha = 0.18f))
                                            .border(1.dp, palette.accentBlue.copy(alpha = 0.4f), RoundedCornerShape(9.dp))
                                            .clickable(onClick = onStartDirectPhoneFallback)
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
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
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

                // Compact Bangla / English Lyrics & Gojol Line Quick Search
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
                                        hub.coordinator.setHubKeyboardRequested(false)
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
            }
        } else {
            // ================= PAGE 1: DETECTED RESULTS & SAVED HISTORY =================
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(resultsScrollState),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val activeResult = state.currentResult ?: state.history.firstOrNull()
                if (activeResult != null) {
                    val isThisTrackCurrent = activeResult.youtubeVideoId.isNotBlank() &&
                        musicState.currentTrack?.videoId == activeResult.youtubeVideoId
                    val isThisTrackPlaying = isThisTrackCurrent && musicState.isPlaying
                    val isThisTrackLoading = (state.resolvingPlayItemId == activeResult.id) ||
                        (isThisTrackCurrent && !musicState.isPlaying && (musicState.isBuffering || musicState.isResolvingStream))

                    RecognizedResultCard(
                        item = activeResult,
                        isResolvingYoutube = state.isResolvingYoutube && state.currentResult?.id == activeResult.id,
                        isCurrentlyPlaying = isThisTrackPlaying,
                        isCurrentlyLoading = isThisTrackLoading,
                        onPlayOrStop = {
                            when {
                                isThisTrackPlaying -> musicManager.pause()
                                isThisTrackLoading -> musicManager.stopAndDismiss()
                                isThisTrackCurrent && musicState.playbackError == null -> musicManager.play()
                                else -> recognizer.playRecognizedItem(activeResult)
                            }
                        },
                        onOpenPlayer = {
                            if (!isThisTrackCurrent) {
                                recognizer.playRecognizedItem(activeResult)
                            }
                            onSelectTool(HubToolId.MUSIC_STREAMER)
                        },
                        onDownloadMp3 = { recognizer.downloadAsMp3(activeResult) },
                        onDownloadVideo = {
                            if (recognizer.prepareVideoDownload(activeResult)) {
                                onSelectTool(HubToolId.VIDEO_DOWNLOADER)
                            } else {
                                Toast.makeText(context, "Resolving video link…", Toast.LENGTH_SHORT).show()
                            }
                        }
                    )

                    // 1-Tap Return to Detect Page button
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(11.dp))
                            .background(palette.activePillBg.copy(alpha = 0.14f))
                            .border(1.dp, palette.activePillBg.copy(alpha = 0.35f), RoundedCornerShape(11.dp))
                            .clickable { activePage = 0 }
                            .padding(vertical = 8.dp, horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            tint = palette.activePillBg,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = stringResource(R.string.song_finder_listen_again),
                            color = palette.activePillBg,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    // Alternate Playable Versions (great for Gojol / cover / live versions)
                    if (state.alternateTracks.isNotEmpty() && state.currentResult?.id == activeResult.id) {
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
                                    val isCurAlt = musicState.currentTrack?.videoId == track.videoId
                                    val isPlayingThis = isCurAlt && musicState.isPlaying
                                    val isLoadingThis = isCurAlt && !musicState.isPlaying &&
                                        (musicState.isBuffering || musicState.isResolvingStream)
                                    CompactTrackRow(
                                        title = track.title,
                                        subtitle = listOf(track.artist, MusicFormatUtils.formatMs(track.durationMs))
                                            .filter { it.isNotBlank() && it != "0:00" }
                                            .joinToString(" • "),
                                        coverUrl = track.thumbnailUrl,
                                        isPlaying = isPlayingThis,
                                        isLoading = isLoadingThis,
                                        onPlay = {
                                            when {
                                                isPlayingThis -> musicManager.pause()
                                                isLoadingThis -> musicManager.stopAndDismiss()
                                                isCurAlt && musicState.playbackError == null -> musicManager.play()
                                                else -> recognizer.playMusicTrack(track)
                                            }
                                        },
                                        onDownloadMp3 = { recognizer.downloadTrackAsMp3(track) }
                                    )
                                }
                            }
                        }
                    }
                } else {
                    // Clean Empty State when no songs/gojols have been detected yet
                    CrestCard(padding = PaddingValues(vertical = 22.dp, horizontal = 16.dp)) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(CircleShape)
                                    .background(palette.activePillBg.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MusicNote,
                                    contentDescription = null,
                                    tint = palette.activePillBg,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                            Text(
                                text = stringResource(R.string.song_finder_empty_results_title),
                                color = CrestTokens.TextPrimary,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = stringResource(R.string.song_finder_empty_results_desc),
                                color = CrestTokens.TextMuted,
                                fontSize = 11.5.sp,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(2.dp))
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(palette.activePillBg)
                                    .clickable { activePage = 0 }
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.GraphicEq,
                                    contentDescription = null,
                                    tint = palette.activePillFg,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = stringResource(R.string.song_finder_go_to_detect),
                                    color = palette.activePillFg,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                // Full Saved Detection History (supports right-to-left Swipe-to-Delete + Undo!)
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
                                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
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
                                    Text(
                                        text = stringResource(R.string.song_finder_swipe_delete_hint),
                                        color = CrestTokens.TextMuted,
                                        fontSize = 9.5.sp
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable(onClick = triggerClearHistoryWithUndo)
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

                            state.history.forEach { item ->
                                key(item.id) {
                                    val isCurItem = item.youtubeVideoId.isNotBlank() &&
                                        musicState.currentTrack?.videoId == item.youtubeVideoId
                                    val isPlayingThis = isCurItem && musicState.isPlaying
                                    val isLoadingThis = (state.resolvingPlayItemId == item.id) ||
                                        (isCurItem && !musicState.isPlaying && (musicState.isBuffering || musicState.isResolvingStream))
                                    val isRevealed = revealedHistoryId == item.id

                                    SwipeToDeleteHistoryItem(
                                        itemId = item.id,
                                        isRevealed = isRevealed,
                                        onRevealChanged = { open ->
                                            revealedHistoryId = if (open) {
                                                item.id
                                            } else if (revealedHistoryId == item.id) {
                                                null
                                            } else {
                                                revealedHistoryId
                                            }
                                        },
                                        onDelete = { triggerDeleteHistoryItem(item.id) }
                                    ) {
                                        CompactTrackRow(
                                            title = item.title,
                                            subtitle = item.artist.ifBlank { item.album },
                                            coverUrl = item.bestCoverUrl,
                                            isPlaying = isPlayingThis,
                                            isLoading = isLoadingThis,
                                            onRowClick = {
                                                if (isRevealed) {
                                                    revealedHistoryId = null
                                                } else {
                                                    revealedHistoryId = null
                                                    recognizer.selectHistoryItem(item)
                                                    uiScope.launch { resultsScrollState.animateScrollTo(0) }
                                                }
                                            },
                                            onPlay = {
                                                revealedHistoryId = null
                                                when {
                                                    isPlayingThis -> musicManager.pause()
                                                    isLoadingThis -> musicManager.stopAndDismiss()
                                                    isCurItem && musicState.playbackError == null -> musicManager.play()
                                                    else -> recognizer.playRecognizedItem(item)
                                                }
                                            },
                                            onDownloadMp3 = {
                                                revealedHistoryId = null
                                                recognizer.downloadAsMp3(item)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (undoSnapshot != null) {
                    Spacer(Modifier.height(54.dp))
                }
            }
        }
        }

        // Chrome-style Floating Undo Popup Bar anchored cleanly at the bottom of the Hub
        AnimatedVisibility(
            visible = undoSnapshot != null,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(tween(180)),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(tween(180)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(bottom = 4.dp)
        ) {
            undoSnapshot?.let { snap ->
                UndoDeleteBanner(
                    snapshot = snap,
                    nonce = undoNonce,
                    durationMs = UNDO_BANNER_DURATION_MS,
                    onUndo = {
                        recognizer.restoreDeletedHistory(snap)
                        undoSnapshot = null
                    },
                    onDismiss = { undoSnapshot = null }
                )
            }
        }
    }
}

private const val UNDO_BANNER_DURATION_MS = 7_000L

@Composable
private fun HumPitchRibbon(
    pitchPoints: List<Float>,
    currentNote: String,
    accent: Color,
    accentBlue: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(CrestTokens.CardElevated)
            .border(1.dp, CrestTokens.BorderDark, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(7.dp))
                .background(accentBlue.copy(alpha = 0.18f))
                .padding(horizontal = 7.dp, vertical = 3.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (currentNote.isNotBlank()) "♪ $currentNote" else "♪ …",
                color = accentBlue,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(26.dp)
        ) {
            if (size.width < 8f || size.height < 6f) return@Canvas
            val slots = 28
            val gap = 2.dp.toPx()
            val barW = ((size.width - gap * (slots - 1)) / slots).coerceAtLeast(2f)
            val data = if (pitchPoints.size > slots) pitchPoints.takeLast(slots) else pitchPoints
            val offsetStart = slots - data.size
            for (i in 0 until slots) {
                val v = if (i >= offsetStart) data[i - offsetStart] else 0f
                val hFrac = if (v > 0.01f) v.coerceIn(0.18f, 1f) else 0.10f
                val barH = (size.height * hFrac).coerceAtLeast(2f)
                val x = i * (barW + gap)
                val y = (size.height - barH) / 2f
                drawRoundRect(
                    color = if (v > 0.01f) accentBlue else accent.copy(alpha = 0.22f),
                    topLeft = Offset(x, y),
                    size = Size(barW, barH),
                    cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                )
            }
        }
    }
}

@Composable
private fun ListeningSonarOrb(
    isListening: Boolean,
    isVoiceMode: Boolean,
    isHumMode: Boolean,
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
                if (size.minDimension < 8f) return@Canvas
                val maxR = size.minDimension / 2f
                val baseR = maxR * 0.56f
                val r1 = baseR + (maxR - baseR) * wave1
                val r2 = baseR + (maxR - baseR) * wave2
                val primaryRing = if (isHumMode) accentBlue else accent
                drawCircle(
                    color = primaryRing.copy(alpha = ((1f - wave1) * (0.48f + micLevel * 0.28f)).coerceIn(0f, 1f)),
                    radius = r1,
                    style = Stroke(width = 3.dp.toPx())
                )
                drawCircle(
                    color = accentBlue.copy(alpha = ((1f - wave2) * 0.44f).coerceIn(0f, 1f)),
                    radius = r2,
                    style = Stroke(width = 2.5.dp.toPx())
                )
            }
        } else {
            Canvas(modifier = Modifier.fillMaxSize()) {
                if (size.minDimension < 8f) return@Canvas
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
                        colors = when {
                            isHumMode -> listOf(accentBlue, accent)
                            isActive -> listOf(accent, accentBlue)
                            else -> listOf(accent, accent.copy(alpha = 0.84f))
                        }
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
                    imageVector = when {
                        isHumMode -> Icons.Rounded.MusicNote
                        isVoiceMode -> Icons.Rounded.RecordVoiceOver
                        else -> Icons.Rounded.GraphicEq
                    },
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
    isCurrentlyLoading: Boolean,
    onPlayOrStop: () -> Unit,
    onOpenPlayer: () -> Unit,
    onDownloadMp3: () -> Unit,
    onDownloadVideo: () -> Unit
) {
    val palette = LocalCrestPalette.current
    val stopAccent = Color(0xFFDC2626)
    CrestCard(padding = PaddingValues(12.dp)) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            // Match Confirmed Badge + Live Playing Indicator
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = palette.toggleGreen,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = when {
                            item.matchedByHum -> stringResource(R.string.song_finder_match_hum_badge)
                            item.matchedByLyrics -> stringResource(R.string.song_finder_match_lyrics_badge)
                            else -> stringResource(R.string.song_finder_match_detected_badge)
                        },
                        color = palette.toggleGreen,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (isCurrentlyPlaying) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.toggleGreen.copy(alpha = 0.16f))
                            .border(1.dp, palette.toggleGreen.copy(alpha = 0.42f), RoundedCornerShape(999.dp))
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            tint = palette.toggleGreen,
                            modifier = Modifier.size(11.dp)
                        )
                        Text(
                            text = stringResource(R.string.song_finder_playing_now),
                            color = palette.toggleGreen,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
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

            // Instant 1-Tap Actions: Play / Starting / Stop, Download MP3, Download Video
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val playBtnBg = when {
                    isCurrentlyPlaying -> stopAccent
                    else -> palette.activePillBg
                }
                val playBtnFg = when {
                    isCurrentlyPlaying -> Color.White
                    else -> palette.activePillFg
                }
                Row(
                    modifier = Modifier
                        .weight(1.3f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(playBtnBg)
                        .clickable(enabled = !isResolvingYoutube, onClick = onPlayOrStop)
                        .padding(vertical = 8.dp, horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    if (isCurrentlyLoading) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = playBtnFg,
                            modifier = Modifier.size(14.dp)
                        )
                    } else {
                        Icon(
                            imageVector = if (isCurrentlyPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = playBtnFg,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = when {
                            isCurrentlyLoading -> stringResource(R.string.song_finder_starting_btn)
                            isCurrentlyPlaying -> stringResource(R.string.song_finder_stop_btn)
                            else -> stringResource(R.string.song_finder_play_btn)
                        },
                        color = playBtnFg,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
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

/**
 * Phone-dialer style two-stage Right-to-Left swipe container for Saved History items:
 * - **Gentle swipe left:** Snaps open to reveal a crisp crimson **Delete** button right beside the item.
 * - **Deep / fast swipe left (>50% width):** Gives tactile haptic feedback and deletes the item immediately.
 */
@Composable
private fun SwipeToDeleteHistoryItem(
    itemId: String,
    isRevealed: Boolean,
    onRevealChanged: (Boolean) -> Unit,
    onDelete: () -> Unit,
    content: @Composable () -> Unit
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val revealWidthPx = remember(density) { with(density) { 86.dp.toPx() } }
    val offsetX = remember(itemId) { Animatable(0f) }
    var rowWidthPx by remember(itemId) { mutableFloatStateOf(0f) }
    var crossedDeepThreshold by remember(itemId) { mutableStateOf(false) }
    var lastDragDelta by remember(itemId) { mutableFloatStateOf(0f) }

    LaunchedEffect(isRevealed) {
        val target = if (isRevealed) -revealWidthPx else 0f
        if (kotlin.math.abs(offsetX.value - target) > 1f) {
            offsetX.animateTo(
                targetValue = target,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        }
    }

    val swipedPx = (-offsetX.value).coerceAtLeast(0f)
    val deepThresholdPx = (rowWidthPx * 0.50f).coerceAtLeast(revealWidthPx * 1.65f)
    val inDeepZone = rowWidthPx > 0f && swipedPx >= deepThresholdPx

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .onSizeChanged { rowWidthPx = it.width.toFloat().coerceAtLeast(1f) }
    ) {
        // Revealed Red Delete Tray (drawn ONLY while sliding left so zero red bleed at rest!)
        if (swipedPx > 1f) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(if (inDeepZone) Color(0xFFEF4444) else Color(0xFFDC2626))
                    .clickable {
                        scope.launch {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            val exitTarget = -rowWidthPx.coerceAtLeast(revealWidthPx)
                            offsetX.animateTo(exitTarget, tween(150))
                            onDelete()
                        }
                    }
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(if (inDeepZone) 18.dp else 16.dp)
                    )
                    Text(
                        text = stringResource(R.string.song_finder_delete_btn),
                        color = Color.White,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }

        // Foreground sliding row (vertical scrolling passes cleanly through!)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(offsetX.value.roundToInt(), 0) }
                .pointerInput(itemId, rowWidthPx) {
                    detectHorizontalDragGestures(
                        onDragStart = {
                            crossedDeepThreshold = false
                            lastDragDelta = 0f
                        },
                        onHorizontalDrag = { _, dragAmount ->
                            lastDragDelta = dragAmount
                            val maxDrag = rowWidthPx.coerceAtLeast(revealWidthPx * 2f)
                            val next = (offsetX.value + dragAmount).coerceIn(-maxDrag, 0f)
                            scope.launch { offsetX.snapTo(next) }
                            val nowDeep = (-next) >= deepThresholdPx
                            if (nowDeep && !crossedDeepThreshold) {
                                crossedDeepThreshold = true
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            } else if (!nowDeep && crossedDeepThreshold) {
                                crossedDeepThreshold = false
                            }
                        },
                        onDragCancel = {
                            scope.launch {
                                val target = if (isRevealed) -revealWidthPx else 0f
                                offsetX.animateTo(target, spring(stiffness = Spring.StiffnessMediumLow))
                            }
                        },
                        onDragEnd = {
                            val finalSwiped = -offsetX.value
                            val shouldDeleteNow = finalSwiped >= deepThresholdPx ||
                                (finalSwiped >= revealWidthPx * 1.32f && lastDragDelta < -18f)
                            val shouldRevealButton = finalSwiped >= revealWidthPx * 0.42f
                            scope.launch {
                                when {
                                    shouldDeleteNow -> {
                                        if (!crossedDeepThreshold) {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        }
                                        val exitTarget = -rowWidthPx.coerceAtLeast(revealWidthPx * 2f)
                                        offsetX.animateTo(exitTarget, tween(160))
                                        onDelete()
                                    }
                                    shouldRevealButton -> {
                                        onRevealChanged(true)
                                        offsetX.animateTo(
                                            -revealWidthPx,
                                            spring(
                                                dampingRatio = Spring.DampingRatioNoBouncy,
                                                stiffness = Spring.StiffnessMediumLow
                                            )
                                        )
                                    }
                                    else -> {
                                        onRevealChanged(false)
                                        offsetX.animateTo(
                                            0f,
                                            spring(
                                                dampingRatio = Spring.DampingRatioNoBouncy,
                                                stiffness = Spring.StiffnessMediumLow
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    )
                }
        ) {
            content()
        }
    }
}

/**
 * Chrome-style floating Undo popup bar displayed for 7 seconds at the bottom of the Dynamic Island Hub
 * whenever any saved song or gojol is deleted, with an animated countdown strip.
 */
@Composable
private fun UndoDeleteBanner(
    snapshot: DeletedHistorySnapshot,
    nonce: Long,
    durationMs: Long,
    onUndo: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalCrestPalette.current
    val progress = remember(nonce) { Animatable(1f) }
    LaunchedEffect(nonce) {
        progress.snapTo(1f)
        progress.animateTo(
            targetValue = 0f,
            animationSpec = tween(durationMillis = durationMs.toInt(), easing = LinearEasing)
        )
    }

    val message = if (snapshot.isBulkClear) {
        stringResource(R.string.song_finder_cleared_all, snapshot.deletedCount)
    } else {
        stringResource(R.string.song_finder_deleted_item, snapshot.primaryTitle.ifBlank { "Track" })
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xF21A1D21))
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 11.dp, end = 8.dp, top = 8.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Delete,
                contentDescription = null,
                tint = Color(0xFFF87171),
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = message,
                color = Color.White,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(palette.activePillBg)
                    .clickable(onClick = onUndo)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Undo,
                    contentDescription = null,
                    tint = palette.activePillFg,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = stringResource(R.string.song_finder_undo_btn),
                    color = palette.activePillFg,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.60f),
                modifier = Modifier
                    .size(16.dp)
                    .clickable(onClick = onDismiss)
            )
        }
        // Smooth 7-second countdown bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.5.dp)
                .background(Color.White.copy(alpha = 0.10f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress.value.coerceIn(0f, 1f))
                    .height(2.5.dp)
                    .background(palette.activePillBg)
            )
        }
    }
}

@Composable
private fun CompactTrackRow(
    title: String,
    subtitle: String,
    coverUrl: String,
    isPlaying: Boolean,
    isLoading: Boolean = false,
    onRowClick: (() -> Unit)? = null,
    onPlay: () -> Unit,
    onDownloadMp3: () -> Unit
) {
    val palette = LocalCrestPalette.current
    val stopAccent = Color(0xFFDC2626)
    val baseModifier = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(10.dp))
        .background(CrestTokens.CardElevated)
        .then(
            if (isPlaying) {
                Modifier.border(1.dp, palette.toggleGreen.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
            } else {
                Modifier
            }
        )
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
                color = if (isPlaying) palette.toggleGreen else CrestTokens.TextPrimary,
                fontSize = 12.sp,
                fontWeight = if (isPlaying) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val statusSub = when {
                isLoading -> stringResource(R.string.song_finder_starting_btn)
                isPlaying -> stringResource(R.string.song_finder_playing_now)
                else -> subtitle
            }
            if (statusSub.isNotBlank()) {
                Text(
                    text = statusSub,
                    color = when {
                        isPlaying -> palette.toggleGreen
                        isLoading -> palette.activePillBg
                        else -> CrestTokens.TextMuted
                    },
                    fontSize = 10.5.sp,
                    fontWeight = if (isPlaying || isLoading) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(if (isPlaying) stopAccent else palette.activePillBg)
                .clickable(onClick = onPlay),
            contentAlignment = Alignment.Center
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    color = palette.activePillFg,
                    modifier = Modifier.size(14.dp)
                )
            } else {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = if (isPlaying) Color.White else palette.activePillFg,
                    modifier = Modifier.size(16.dp)
                )
            }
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

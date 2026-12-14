package com.island.dynamic.tools.music

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.island.dynamic.MainActivity
import com.island.dynamic.R
import com.island.dynamic.core.logging.CrashLogger
import com.island.dynamic.data.local.security.SecureKeyStore
import com.island.dynamic.data.repository.IslandStateCoordinator
import com.island.dynamic.domain.model.HubToolId
import com.island.dynamic.domain.model.IslandPresentationMode
import com.island.dynamic.domain.model.LiveActivityItem
import com.island.dynamic.domain.model.SystemEventType
import com.island.dynamic.tools.capture.ScreenCaptureService
import com.island.dynamic.tools.downloader.VideoDownloadManager
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.sqrt

@EntryPoint
@InstallIn(SingletonComponent::class)
interface SongRecognizerEntryPoint {
    fun songRecognizerManager(): SongRecognizerManager
}

fun getSongRecognizerManager(context: Context): SongRecognizerManager =
    EntryPointAccessors.fromApplication(
        context.applicationContext,
        SongRecognizerEntryPoint::class.java
    ).songRecognizerManager()

@Serializable
data class RecognizedSongItem(
    val id: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val coverUrl: String = "",
    val shazamUrl: String = "",
    val genre: String = "",
    val releaseYear: String = "",
    val youtubeVideoId: String = "",
    val youtubeTitle: String = "",
    val youtubeDurationMs: Long = 0L,
    val youtubeThumbUrl: String = "",
    val detectedAtMs: Long = System.currentTimeMillis(),
    val matchedByLyrics: Boolean = false,
    val matchedByHum: Boolean = false
) {
    val bestCoverUrl: String
        get() = coverUrl.ifBlank { youtubeThumbUrl }

    val youtubeWatchUrl: String
        get() = if (youtubeVideoId.isNotBlank()) "https://www.youtube.com/watch?v=$youtubeVideoId" else ""

    fun toPlayableMusicTrack(): MusicTrack? {
        if (youtubeVideoId.isBlank()) return null
        return MusicTrack(
            videoId = youtubeVideoId,
            title = title.ifBlank { youtubeTitle },
            artist = artist.ifBlank { "Detected Track" },
            album = album,
            durationMs = youtubeDurationMs,
            thumbnailUrl = bestCoverUrl
        )
    }
}

enum class SongCaptureSource {
    MIC_AND_SPEAKER,
    PHONE_INTERNAL_AUDIO
}

enum class SongFinderPhase {
    IDLE,
    LISTENING,
    VOICE_LISTENING,
    HUM_LISTENING,
    MATCHING,
    FOUND,
    NOT_FOUND,
    ERROR
}

data class DeletedHistorySnapshot(
    val entries: List<Pair<Int, RecognizedSongItem>>,
    val previousCurrentResult: RecognizedSongItem?,
    val isBulkClear: Boolean = false
) {
    val primaryTitle: String
        get() = entries.firstOrNull()?.second?.title.orEmpty()
    val deletedCount: Int
        get() = entries.size
}

data class SongFinderUiState(
    val phase: SongFinderPhase = SongFinderPhase.IDLE,
    val captureSource: SongCaptureSource = SongCaptureSource.MIC_AND_SPEAKER,
    val isUsingInternalAudio: Boolean = false,
    val micLevel: Float = 0f,
    val elapsedSec: Int = 0,
    val maxSec: Int = SongRecognizerManager.MAX_LISTEN_SECONDS,
    val heardVoicePreview: String = "",
    val currentMusicalNote: String = "",
    val humPitchHistory: List<Float> = emptyList(),
    val humCapturedNotesCount: Int = 0,
    val statusText: String = "",
    val errorText: String? = null,
    val offerPhoneDirectFallback: Boolean = false,
    val lastDetectionNonce: Long = 0L,
    val currentResult: RecognizedSongItem? = null,
    val alternateTracks: List<MusicTrack> = emptyList(),
    val isResolvingYoutube: Boolean = false,
    val resolvingPlayItemId: String? = null,
    val isSearchingLyrics: Boolean = false,
    val lyricsResults: List<MusicTrack> = emptyList(),
    val history: List<RecognizedSongItem> = emptyList(),
    val actionMessage: String? = null
)

/**
 * Dual-engine Song & Gojol Recognizer supporting BOTH same-phone playback (Facebook, TikTok,
 * YouTube, Instagram, headphones) AND external nearby speakers, integrated directly with
 * [OnlineMusicManager] (1-tap streaming) and [VideoDownloadManager] (1-tap MP3 / Video download):
 *
 * 1. **Acoustic Fingerprint Engine (Shazam Discovery v5):** Pure-Kotlin 16 kHz FFT landmark
 *    fingerprinter with DC-offset removal, adaptive gain normalization, non-AEC speaker capture
 *    (`CAMCORDER` → `UNPROCESSED` → `MIC`), native Android 10+ `AudioPlaybackCapture` for direct
 *    internal phone audio (Facebook/TikTok/YouTube/headphones) with automatic speaker-mic fallback,
 *    and a **30-second progressive sliding-window scan** (`2.8s` to `30s`) that **auto-stops the
 *    instant a track is detected** (never waiting for 30s) and sends an **English notification**
 *    only if unmatched after 30 seconds.
 * 2. **Bangla / English Voice & Gojol Lyrics Engine:** Uses Android's native `SpeechRecognizer`
 *    (`bn-BD`) to hear sung/recited lines from local Bangla Gojols not present in global catalogs.
 */
@Singleton
class SongRecognizerManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val coordinator: IslandStateCoordinator,
    private val onlineMusicManager: OnlineMusicManager,
    private val videoDownloadManager: VideoDownloadManager,
    private val secureKeyStore: SecureKeyStore,
    private val crashLogger: CrashLogger,
    private val json: Json
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val historyFile = File(context.filesDir, "song_finder_history.json")
    private val audioManager by lazy { context.getSystemService(AudioManager::class.java) }

    private val _state = MutableStateFlow(SongFinderUiState())
    val state: StateFlow<SongFinderUiState> = _state.asStateFlow()

    private var listenJob: Job? = null
    private var lyricsJob: Job? = null
    private var speechRecognizer: SpeechRecognizer? = null

    @Volatile
    private var humFinishRequested: Boolean = false

    init {
        loadHistory()
    }

    fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    fun isInternalAudioSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    fun isPhoneMusicActive(): Boolean = runCatching { audioManager?.isMusicActive == true }.getOrDefault(false)

    /**
     * Automatically prefers direct Android 10+ `AudioPlaybackCapture` when the phone is actively
     * playing media through headphones / earbuds / Bluetooth (where the speaker mic cannot hear it).
     * Otherwise starts non-AEC speaker+ambient capture instantaneously with zero system popup!
     */
    fun shouldPreferInternalAudioAuto(): Boolean {
        if (!isInternalAudioSupported() || !isPhoneMusicActive()) return false
        val outputs = runCatching {
            audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.map { it.type }?.toIntArray()
        }.getOrNull() ?: return false
        return isHeadphoneAudioRoute(outputs)
    }

    fun isVoiceRecognitionAvailable(): Boolean =
        runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false)

    fun setCaptureSource(source: SongCaptureSource) {
        val resolved = if (source == SongCaptureSource.PHONE_INTERNAL_AUDIO && !isInternalAudioSupported()) {
            SongCaptureSource.MIC_AND_SPEAKER
        } else {
            source
        }
        _state.update { it.copy(captureSource = resolved) }
    }

    fun toggleListening() {
        val phase = _state.value.phase
        if (phase == SongFinderPhase.LISTENING ||
            phase == SongFinderPhase.VOICE_LISTENING ||
            phase == SongFinderPhase.HUM_LISTENING ||
            phase == SongFinderPhase.MATCHING
        ) {
            stopListening()
        } else {
            startListening()
        }
    }

    fun finishHumEarly() {
        if (_state.value.phase == SongFinderPhase.HUM_LISTENING) {
            humFinishRequested = true
        }
    }

    fun stopListening() {
        humFinishRequested = false
        listenJob?.cancel()
        listenJob = null
        teardownSpeechRecognizer()
        clearListeningLiveActivity()
        stopAudioCaptureService()
        _state.update { st ->
            if (st.phase == SongFinderPhase.LISTENING ||
                st.phase == SongFinderPhase.VOICE_LISTENING ||
                st.phase == SongFinderPhase.HUM_LISTENING ||
                st.phase == SongFinderPhase.MATCHING
            ) {
                st.copy(
                    phase = if (st.currentResult != null) SongFinderPhase.FOUND else SongFinderPhase.IDLE,
                    isUsingInternalAudio = false,
                    micLevel = 0f,
                    elapsedSec = 0,
                    heardVoicePreview = "",
                    currentMusicalNote = "",
                    humPitchHistory = emptyList(),
                    humCapturedNotesCount = 0,
                    statusText = ""
                )
            } else st
        }
    }

    fun dismissCurrentResultToIdle() {
        _state.update {
            it.copy(
                phase = SongFinderPhase.IDLE,
                currentResult = null,
                alternateTracks = emptyList(),
                errorText = null
            )
        }
    }

    fun clearActionMessage() {
        _state.update { it.copy(actionMessage = null) }
    }

    fun clearHistory() {
        _state.update { it.copy(history = emptyList()) }
        persistHistoryAsync()
    }

    /**
     * Deletes a single saved detection from history and returns a [DeletedHistorySnapshot]
     * so the UI can show a Chrome-style Undo banner that restores the item to its exact position.
     */
    fun deleteHistoryItem(itemId: String): DeletedHistorySnapshot? {
        val current = _state.value
        val idx = current.history.indexOfFirst { it.id == itemId }
        if (idx < 0) return null
        val removed = current.history[idx]
        val updatedHistory = removeHistoryItemFromList(current.history, itemId).first
        val updatedCurrentResult = if (current.currentResult?.id == itemId) {
            updatedHistory.firstOrNull()
        } else {
            current.currentResult
        }
        val updatedPhase = if (updatedCurrentResult == null && current.phase == SongFinderPhase.FOUND) {
            SongFinderPhase.IDLE
        } else {
            current.phase
        }
        _state.update {
            it.copy(
                history = updatedHistory,
                currentResult = updatedCurrentResult,
                alternateTracks = if (it.currentResult?.id == itemId) emptyList() else it.alternateTracks,
                phase = updatedPhase
            )
        }
        persistHistoryAsync()
        return DeletedHistorySnapshot(
            entries = listOf(idx to removed),
            previousCurrentResult = current.currentResult,
            isBulkClear = false
        )
    }

    /**
     * Clears the entire saved detection history and returns an undoable snapshot.
     */
    fun clearHistoryWithUndo(): DeletedHistorySnapshot? {
        val current = _state.value
        if (current.history.isEmpty()) return null
        val snapshot = DeletedHistorySnapshot(
            entries = current.history.mapIndexed { idx, item -> idx to item },
            previousCurrentResult = current.currentResult,
            isBulkClear = true
        )
        _state.update {
            it.copy(
                history = emptyList(),
                currentResult = null,
                alternateTracks = emptyList(),
                phase = if (it.phase == SongFinderPhase.FOUND) SongFinderPhase.IDLE else it.phase
            )
        }
        persistHistoryAsync()
        return snapshot
    }

    /**
     * Restores previously deleted history item(s) right back into their original index positions.
     */
    fun restoreDeletedHistory(snapshot: DeletedHistorySnapshot) {
        if (snapshot.entries.isEmpty()) return
        _state.update { st ->
            val restoredList = restoreHistoryItemsToList(st.history, snapshot.entries).take(30)
            val restoredCurrent = snapshot.previousCurrentResult ?: st.currentResult ?: restoredList.firstOrNull()
            st.copy(
                history = restoredList,
                currentResult = restoredCurrent,
                phase = if (restoredCurrent != null && st.phase == SongFinderPhase.IDLE) {
                    SongFinderPhase.FOUND
                } else {
                    st.phase
                }
            )
        }
        persistHistoryAsync()
    }

    /**
     * Starts Android 10+ direct internal phone audio capture (Facebook, TikTok, YouTube, Instagram,
     * headphones, etc.) via [ScreenCaptureService] + `AudioPlaybackCaptureConfiguration`.
     */
    fun startInternalAudioCapture(resultCode: Int, data: Intent) {
        if (!isInternalAudioSupported()) {
            startListening()
            return
        }
        if (!hasMicPermission()) {
            _state.update {
                it.copy(
                    phase = SongFinderPhase.ERROR,
                    errorText = "Microphone permission is required to capture phone audio."
                )
            }
            return
        }

        if (onlineMusicManager.state.value.isPlaying) {
            onlineMusicManager.togglePlayPause()
        }
        coordinator.setHubKeyboardRequested(false)
        teardownSpeechRecognizer()
        listenJob?.cancel()
        listenJob = null

        _state.update {
            it.copy(
                phase = SongFinderPhase.LISTENING,
                captureSource = SongCaptureSource.PHONE_INTERNAL_AUDIO,
                isUsingInternalAudio = true,
                micLevel = 0f,
                elapsedSec = 0,
                maxSec = MAX_LISTEN_SECONDS,
                heardVoicePreview = "",
                statusText = "Listening to phone audio… auto-stops when detected",
                errorText = null,
                actionMessage = null
            )
        }
        publishListeningLiveActivity(elapsedSec = 0, internalAudio = true)

        val intent = Intent(context, ScreenCaptureService::class.java).apply {
            action = ScreenCaptureService.ACTION_START_INTERNAL_AUDIO_LISTEN
            putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, resultCode)
            putExtra(ScreenCaptureService.EXTRA_DATA_INTENT, data)
        }
        runCatching {
            ContextCompat.startForegroundService(context, intent)
        }.onFailure { err ->
            crashLogger.logError("SongFinder", "Failed to start internal audio service", err)
            onInternalAudioProjectionFailed("Could not start internal audio capture. Switched to speaker mic.")
        }
    }

    internal fun onInternalAudioProjectionReady(projection: MediaProjection) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            startListening()
            return
        }
        startCaptureLoop(internalProjection = projection)
    }

    internal fun onInternalAudioProjectionFailed(reason: String) {
        clearListeningLiveActivity()
        stopAudioCaptureService()
        _state.update {
            it.copy(
                phase = SongFinderPhase.ERROR,
                isUsingInternalAudio = false,
                micLevel = 0f,
                elapsedSec = 0,
                statusText = "",
                errorText = reason
            )
        }
    }

    internal fun onInternalAudioProjectionStoppedExternally() {
        if (_state.value.isUsingInternalAudio && _state.value.phase == SongFinderPhase.LISTENING) {
            stopListening()
        }
    }

    @SuppressLint("MissingPermission")
    fun startListening() {
        if (!hasMicPermission()) {
            _state.update {
                it.copy(
                    phase = SongFinderPhase.ERROR,
                    errorText = "Microphone permission is required to listen for songs or gojols."
                )
            }
            return
        }

        // Pause our own music player if playing so capture hears the target audio cleanly
        if (onlineMusicManager.state.value.isPlaying) {
            onlineMusicManager.togglePlayPause()
        }
        coordinator.setHubKeyboardRequested(false)
        teardownSpeechRecognizer()
        listenJob?.cancel()

        // Start short-lived microphone FGS so Android 11–15 / MIUI / HyperOS never silences
        // overlay microphone capture while Facebook / TikTok / YouTube is in the foreground!
        startMicForegroundKeepAlive()

        _state.update {
            it.copy(
                phase = SongFinderPhase.LISTENING,
                captureSource = SongCaptureSource.MIC_AND_SPEAKER,
                isUsingInternalAudio = false,
                micLevel = 0f,
                elapsedSec = 0,
                maxSec = MAX_LISTEN_SECONDS,
                heardVoicePreview = "",
                statusText = "Listening… auto-stops when detected",
                errorText = null,
                actionMessage = null
            )
        }
        publishListeningLiveActivity(elapsedSec = 0, internalAudio = false)
        startCaptureLoop(internalProjection = null)
    }

    @SuppressLint("MissingPermission")
    private fun startCaptureLoop(internalProjection: MediaProjection?) {
        listenJob?.cancel()
        val maxSeconds = MAX_LISTEN_SECONDS

        listenJob = scope.launch {
            val sampleRate = ShazamSignatureGenerator.SAMPLE_RATE_HZ
            val maxSamples = sampleRate * maxSeconds
            val recorded = ShortArray(maxSamples)
            var totalSamples = 0
            var overallPeakAbs = 0

            val minBufBytes = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4096)

            // Non-AEC priority order so same-phone speaker playback (Facebook, TikTok, YouTube)
            // is NEVER cancelled by hardware acoustic echo cancellation!
            val preferredMicSources = buildNonAecMicSources()
            var micSourceIdx = -1
            var usingInternalNow = false
            var recorder: AudioRecord? = null

            if (internalProjection != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val internalRec = openInternalPlaybackCapture(internalProjection, sampleRate, minBufBytes * 2)
                if (internalRec != null && internalRec.state == AudioRecord.STATE_INITIALIZED) {
                    recorder = internalRec
                    usingInternalNow = true
                } else {
                    runCatching { internalRec?.release() }
                }
            }

            if (recorder == null) {
                while (micSourceIdx + 1 < preferredMicSources.size) {
                    micSourceIdx++
                    val cand = openAudioRecordSource(preferredMicSources[micSourceIdx], sampleRate, minBufBytes * 2)
                    if (cand != null && cand.state == AudioRecord.STATE_INITIALIZED) {
                        recorder = cand
                        usingInternalNow = false
                        break
                    }
                    runCatching { cand?.release() }
                }
            }

            if (recorder == null || recorder.state != AudioRecord.STATE_INITIALIZED) {
                runCatching { recorder?.release() }
                clearListeningLiveActivity()
                stopAudioCaptureService()
                _state.update {
                    it.copy(
                        phase = SongFinderPhase.ERROR,
                        isUsingInternalAudio = false,
                        micLevel = 0f,
                        elapsedSec = 0,
                        errorText = "Unable to open audio capture. Check if another app is using the microphone."
                    )
                }
                return@launch
            }

            var matched: RecognizedSongItem? = null
            var lastNetworkError: String? = null
            val passSampleCheckpoints = IntArray(PASS_CHECKPOINT_SECONDS.size) { i ->
                (sampleRate * PASS_CHECKPOINT_SECONDS[i]).toInt()
            }
            var nextPassIdx = 0
            val deviceUuid = UUID.randomUUID().toString().uppercase(Locale.US)
            var samplesOnCurrentSource = 0
            var peakOnCurrentSource = 0
            var lastPublishedSec = -1

            try {
                recorder.startRecording()
                val chunk = ShortArray(1024)
                var inFlightCheck: kotlinx.coroutines.Deferred<Result<RecognizedSongItem?>>? = null

                while (isActive && totalSamples < maxSamples && matched == null) {
                    val activeRecorder = recorder ?: break
                    val read = activeRecorder.read(chunk, 0, chunk.size)
                    if (read > 0) {
                        val copyLen = minOf(read, maxSamples - totalSamples)
                        System.arraycopy(chunk, 0, recorded, totalSamples, copyLen)
                        totalSamples += copyLen
                        samplesOnCurrentSource += copyLen

                        // Measure chunk peak & RMS for live sonar rings + silence guard
                        var sumSq = 0.0
                        var chunkPeak = 0
                        for (i in 0 until copyLen) {
                            val s = chunk[i].toInt()
                            val a = kotlin.math.abs(s)
                            if (a > chunkPeak) chunkPeak = a
                            val v = s.toDouble() / 32768.0
                            sumSq += v * v
                        }
                        if (chunkPeak > overallPeakAbs) overallPeakAbs = chunkPeak
                        if (chunkPeak > peakOnCurrentSource) peakOnCurrentSource = chunkPeak

                        // Live hybrid guard:
                        // 1. If Phone Internal Audio reads digital zeros after 1.8s (app opted out via
                        //    allowAudioPlaybackCapture="false" or audio is playing from an external speaker),
                        //    seamlessly switch to non-AEC speaker mic without interrupting the 30s scan!
                        // 2. If a mic AudioSource yields digital zeros after 0.7s on an OEM ROM, hot-swap
                        //    to the next source in our non-AEC fallback chain.
                        val silenceWindowSamples = if (usingInternalNow) (sampleRate * 1.8f).toInt() else (sampleRate * 0.7f).toInt()
                        if (samplesOnCurrentSource >= silenceWindowSamples &&
                            peakOnCurrentSource < 16 &&
                            micSourceIdx + 1 < preferredMicSources.size
                        ) {
                            var swapped = false
                            while (micSourceIdx + 1 < preferredMicSources.size) {
                                micSourceIdx++
                                val alt = openAudioRecordSource(preferredMicSources[micSourceIdx], sampleRate, minBufBytes * 2)
                                if (alt != null && alt.state == AudioRecord.STATE_INITIALIZED) {
                                    runCatching { recorder?.stop() }
                                    runCatching { recorder?.release() }
                                    recorder = alt
                                    alt.startRecording()
                                    val switchedFromInternal = usingInternalNow
                                    usingInternalNow = false
                                    samplesOnCurrentSource = 0
                                    peakOnCurrentSource = 0
                                    if (switchedFromInternal) {
                                        // Reset silent prefix from opted-out app so fingerprint starts fresh
                                        totalSamples = 0
                                        nextPassIdx = 0
                                        _state.update {
                                            it.copy(
                                                isUsingInternalAudio = false,
                                                statusText = "Switched to speaker mic… auto-stops when found"
                                            )
                                        }
                                    }
                                    swapped = true
                                    break
                                } else {
                                    runCatching { alt?.release() }
                                }
                            }
                            if (swapped) continue
                        }

                        val rms = sqrt(sumSq / copyLen.coerceAtLeast(1)).toFloat()
                        val normalizedLevel = (rms * 6.5f).coerceIn(0f, 1f)
                        val sec = (totalSamples / sampleRate).coerceAtMost(maxSeconds)

                        if (sec != lastPublishedSec) {
                            lastPublishedSec = sec
                            publishListeningLiveActivity(elapsedSec = sec, internalAudio = usingInternalNow)
                        }

                        _state.update {
                            it.copy(
                                isUsingInternalAudio = usingInternalNow,
                                micLevel = it.micLevel * 0.4f + normalizedLevel * 0.6f,
                                elapsedSec = sec,
                                statusText = when {
                                    usingInternalNow && sec < 4 -> "Listening to phone audio… auto-stops when found"
                                    usingInternalNow -> "Matching phone audio…"
                                    sec < 4 -> "Listening closely… auto-stops when found"
                                    sec < 12 -> "Matching melody & beat…"
                                    else -> "Deep-matching song & gojol…"
                                }
                            )
                        }

                        // Collect completed async pass immediately — AUTO-STOP the instant a match lands!
                        val activeDeferred = inFlightCheck
                        if (activeDeferred != null && activeDeferred.isCompleted) {
                            val res = activeDeferred.await()
                            inFlightCheck = null
                            if (res.isSuccess) {
                                val hit = res.getOrNull()
                                if (hit != null) {
                                    matched = hit
                                    break
                                }
                            } else {
                                lastNetworkError = res.exceptionOrNull()?.message
                            }
                        }

                        // Launch progressive sliding-window passes with FRESH tag UUID per request
                        if (nextPassIdx < passSampleCheckpoints.size &&
                            totalSamples >= passSampleCheckpoints[nextPassIdx] &&
                            inFlightCheck == null
                        ) {
                            val passIndex = nextPassIdx
                            nextPassIdx++
                            val range = computePassWindowRange(passIndex, totalSamples, sampleRate)
                            if (range.last > range.first) {
                                val snapshot = recorded.copyOfRange(range.first, range.last + 1)
                                inFlightCheck = async(Dispatchers.IO) {
                                    recognizeSnapshot(snapshot, deviceUuid, passIndex)
                                }
                            }
                        }
                    } else if (read < 0) {
                        break
                    }
                }

                // Auto-stop audio capture IMMEDIATELY as soon as matched or 30s window finishes!
                runCatching { recorder?.stop() }

                if (matched == null) {
                    _state.update {
                        it.copy(
                            phase = SongFinderPhase.MATCHING,
                            micLevel = 0f,
                            statusText = "Finishing match…"
                        )
                    }
                    val activeDeferred = inFlightCheck
                    if (activeDeferred != null) {
                        val res = activeDeferred.await()
                        if (res.isSuccess) matched = res.getOrNull()
                        else lastNetworkError = res.exceptionOrNull()?.message
                    }
                    if (matched == null && totalSamples >= sampleRate * 3 && overallPeakAbs >= 40) {
                        val finalRange = computePassWindowRange(99, totalSamples, sampleRate)
                        if (finalRange.last > finalRange.first) {
                            val snapshot = recorded.copyOfRange(finalRange.first, finalRange.last + 1)
                            val finalRes = recognizeSnapshot(snapshot, deviceUuid, 99)
                            if (finalRes.isSuccess) matched = finalRes.getOrNull()
                            else lastNetworkError = finalRes.exceptionOrNull()?.message
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                crashLogger.logError("SongFinder", "Recording/recognition failed", t)
                lastNetworkError = t.message ?: "Recognition error"
            } finally {
                runCatching { recorder?.stop() }
                runCatching { recorder?.release() }
                clearListeningLiveActivity()
                stopAudioCaptureService()
            }

            if (!isActive) return@launch

            if (matched != null) {
                val baseHit = matched!!
                triggerMatchHaptic()
                _state.update {
                    it.copy(
                        phase = SongFinderPhase.FOUND,
                        isUsingInternalAudio = false,
                        micLevel = 0f,
                        elapsedSec = 0,
                        statusText = "Match found!",
                        currentResult = baseHit,
                        alternateTracks = emptyList(),
                        isResolvingYoutube = true,
                        errorText = null,
                        offerPhoneDirectFallback = false,
                        lastDetectionNonce = it.lastDetectionNonce + 1L
                    )
                }
                // If user minimized back to Facebook / TikTok while listening, pop open the result
                // automatically AND send a clean English notification!
                val hubState = coordinator.uiState.value
                val viewingSongFinder = hubState.presentationMode == IslandPresentationMode.EXPANDED_HUB &&
                    hubState.activeHubTool == HubToolId.SONG_FINDER
                if (!viewingSongFinder) {
                    mainScope.launch {
                        coordinator.openHub(HubToolId.SONG_FINDER)
                    }
                    postSongFinderNotification(
                        title = "Song Detected",
                        message = listOf(baseHit.title, baseHit.artist)
                            .filter { it.isNotBlank() }
                            .joinToString(" — ")
                            .ifBlank { "Tap to play or download" }
                    )
                }
                resolvePlayableYouTubeMatches(baseHit)
            } else {
                val silenceDetected = overallPeakAbs < 40
                val phonePlayingNow = isPhoneMusicActive()
                val offerPhoneFallback = internalProjection == null && isInternalAudioSupported() && (silenceDetected || phonePlayingNow)
                val notifTitle = when {
                    silenceDetected -> "No Audio Detected"
                    lastNetworkError != null -> "Recognition Failed"
                    else -> "Song Not Detected"
                }
                val errMsg = when {
                    silenceDetected && phonePlayingNow ->
                        "Could not hear the phone's audio clearly. Increase speaker volume or tap Direct Phone Audio below."
                    silenceDetected ->
                        "No audio was detected within 30 seconds. Increase volume or move closer to the sound."
                    lastNetworkError != null ->
                        "Song recognition failed due to a network error ($lastNetworkError). Check your internet connection and try again."
                    else ->
                        "Could not detect the playing song or gojol within 30 seconds. Try Voice or Hum/Tune Match below."
                }
                _state.update {
                    it.copy(
                        phase = if (lastNetworkError != null || silenceDetected) SongFinderPhase.ERROR else SongFinderPhase.NOT_FOUND,
                        isUsingInternalAudio = false,
                        micLevel = 0f,
                        elapsedSec = 0,
                        statusText = "",
                        errorText = errMsg,
                        offerPhoneDirectFallback = offerPhoneFallback
                    )
                }
                postSongFinderNotification(
                    title = notifTitle,
                    message = errMsg
                )
                if (coordinator.uiState.value.presentationMode != IslandPresentationMode.EXPANDED_HUB) {
                    mainScope.launch {
                        coordinator.postTransientSystemEvent(
                            type = SystemEventType.ALARM,
                            title = notifTitle,
                            subtitle = "Could not detect within 30s",
                            durationMs = 4500L
                        )
                    }
                }
            }
        }
    }

    /**
     * Built-in Bengali & English vocal/lyrics auto-recognizer for local Bangla Gojols & nasheeds
     * that may not exist in international acoustic fingerprint databases.
     * Listens via Android's native [SpeechRecognizer], auto-stops on phrase completion, and
     * immediately fetches playable & downloadable YouTube Music matches!
     */
    fun startVoiceLyricsRecognition(languageTag: String = "bn-BD") {
        if (!hasMicPermission()) {
            _state.update {
                it.copy(
                    phase = SongFinderPhase.ERROR,
                    errorText = "Microphone permission is required for Bangla Gojol voice matching."
                )
            }
            return
        }
        if (!isVoiceRecognitionAvailable()) {
            _state.update {
                it.copy(
                    phase = SongFinderPhase.ERROR,
                    errorText = "Voice speech recognition is unavailable on this device. Type any heard line in the search box below."
                )
            }
            return
        }

        if (onlineMusicManager.state.value.isPlaying) {
            onlineMusicManager.togglePlayPause()
        }

        listenJob?.cancel()
        listenJob = null
        teardownSpeechRecognizer()

        _state.update {
            it.copy(
                phase = SongFinderPhase.VOICE_LISTENING,
                micLevel = 0f,
                elapsedSec = 0,
                heardVoicePreview = "",
                currentMusicalNote = "",
                humPitchHistory = emptyList(),
                humCapturedNotesCount = 0,
                statusText = "Listening to Bangla Gojol / Song vocals…",
                errorText = null,
                offerPhoneDirectFallback = false,
                actionMessage = null
            )
        }

        mainScope.launch {
            runCatching {
                val sr = SpeechRecognizer.createSpeechRecognizer(context)
                speechRecognizer = sr
                sr.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        _state.update { it.copy(statusText = "Hearing Gojol / Song words… auto-stops automatically") }
                    }

                    override fun onBeginningOfSpeech() {}

                    override fun onRmsChanged(rmsdB: Float) {
                        val norm = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                        _state.update { it.copy(micLevel = it.micLevel * 0.45f + norm * 0.55f) }
                    }

                    override fun onBufferReceived(buffer: ByteArray?) {}

                    override fun onEndOfSpeech() {
                        _state.update {
                            it.copy(
                                phase = SongFinderPhase.MATCHING,
                                micLevel = 0f,
                                statusText = "Finding matching Gojol / Song…"
                            )
                        }
                    }

                    override fun onError(error: Int) {
                        teardownSpeechRecognizer()
                        val preview = _state.value.heardVoicePreview.trim()
                        if (preview.length >= 3) {
                            searchByHeardLine(preview)
                            return
                        }
                        val msg = when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                                "Could not catch clear vocal words. Hold closer to the Gojol/Song speaker or type a line below."
                            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                                "Network error during voice recognition. Check your internet connection."
                            else -> "Voice listener stopped (code $error). Try again or type a line below."
                        }
                        _state.update {
                            it.copy(
                                phase = SongFinderPhase.NOT_FOUND,
                                micLevel = 0f,
                                statusText = "",
                                errorText = msg
                            )
                        }
                    }

                    override fun onResults(results: Bundle?) {
                        val heard = results
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            ?.trim()
                            .orEmpty()
                        teardownSpeechRecognizer()
                        if (heard.isNotBlank()) {
                            triggerMatchHaptic()
                            _state.update { it.copy(heardVoicePreview = heard) }
                            searchByHeardLine(heard)
                        } else {
                            _state.update {
                                it.copy(
                                    phase = SongFinderPhase.NOT_FOUND,
                                    micLevel = 0f,
                                    errorText = "No lyrics caught. Hold closer to the speaker or type a line below."
                                )
                            }
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        val partial = partialResults
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            ?.trim()
                            .orEmpty()
                        if (partial.isNotBlank()) {
                            _state.update { it.copy(heardVoicePreview = partial) }
                        }
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, languageTag)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                }
                sr.startListening(intent)
            }.onFailure { err ->
                teardownSpeechRecognizer()
                crashLogger.logError("SongFinderVoice", "SpeechRecognizer failed", err)
                _state.update {
                    it.copy(
                        phase = SongFinderPhase.ERROR,
                        micLevel = 0f,
                        errorText = "Unable to start voice lyrics match: ${err.message}"
                    )
                }
            }
        }
    }

    private fun teardownSpeechRecognizer() {
        val sr = speechRecognizer ?: return
        speechRecognizer = null
        mainScope.launch {
            runCatching { sr.stopListening() }
            runCatching { sr.cancel() }
            runCatching { sr.destroy() }
        }
    }

    /**
     * Built-in Hum / Whistle / Tune ("সুর") Recognition Engine!
     *
     * Captures up to 10 seconds of humming/singing at 16 kHz, tracks live musical pitch (YIN F0)
     * for real-time visual feedback, extracts a key-invariant semitone-interval melody contour
     * + Parsons Code, and runs a 4-layer match pipeline:
     *  1. Gemini 2.0 Flash Multimodal Audio Hum ID (when user has configured a Gemini key in Ask AI)
     *  2. Shazam Discovery v5 acoustic pass (in case real music or strong vocals match directly)
     *  3. On-Device Key-Invariant DTW Melody Matcher (curated Bangla Gojol, Nasheed & iconic songs)
     *  4. Live Musipedia Parsons-Code Melody Contour Search
     */
    @SuppressLint("MissingPermission")
    fun startHumMelodyRecognition() {
        if (!hasMicPermission()) {
            _state.update {
                it.copy(
                    phase = SongFinderPhase.ERROR,
                    errorText = "Microphone permission is required to detect hummed tunes."
                )
            }
            return
        }
        if (onlineMusicManager.state.value.isPlaying) {
            onlineMusicManager.togglePlayPause()
        }
        coordinator.setHubKeyboardRequested(false)
        teardownSpeechRecognizer()
        listenJob?.cancel()
        humFinishRequested = false
        startMicForegroundKeepAlive()

        val maxHumSeconds = 10
        _state.update {
            it.copy(
                phase = SongFinderPhase.HUM_LISTENING,
                isUsingInternalAudio = false,
                micLevel = 0f,
                elapsedSec = 0,
                maxSec = maxHumSeconds,
                heardVoicePreview = "",
                currentMusicalNote = "",
                humPitchHistory = emptyList(),
                humCapturedNotesCount = 0,
                statusText = "Hum, whistle, or sing the tune…",
                errorText = null,
                offerPhoneDirectFallback = false,
                actionMessage = null
            )
        }

        listenJob = scope.launch {
            val sampleRate = HumMelodyMatcher.SAMPLE_RATE_HZ
            val maxSamples = sampleRate * maxHumSeconds
            val recorded = ShortArray(maxSamples)
            var totalSamples = 0
            var overallPeak = 0

            val minBufBytes = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4096)

            val micSources = intArrayOf(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                MediaRecorder.AudioSource.MIC,
                MediaRecorder.AudioSource.CAMCORDER
            )
            var recorder: AudioRecord? = null
            for (src in micSources) {
                val cand = openAudioRecordSource(src, sampleRate, minBufBytes * 2)
                if (cand != null && cand.state == AudioRecord.STATE_INITIALIZED) {
                    recorder = cand
                    break
                }
                runCatching { cand?.release() }
            }

            if (recorder == null) {
                stopAudioCaptureService()
                _state.update {
                    it.copy(
                        phase = SongFinderPhase.ERROR,
                        micLevel = 0f,
                        errorText = "Unable to open microphone for tune detection."
                    )
                }
                return@launch
            }

            val livePitchPoints = ArrayDeque<Float>(36)
            var distinctPitchChanges = 0
            var lastLiveMidi = -1
            var silentTrailingSamples = 0

            try {
                recorder.startRecording()
                val chunk = ShortArray(800) // 50ms at 16 kHz
                while (isActive && totalSamples < maxSamples && !humFinishRequested) {
                    val read = recorder.read(chunk, 0, chunk.size)
                    if (read <= 0) break
                    val copyLen = minOf(read, maxSamples - totalSamples)
                    System.arraycopy(chunk, 0, recorded, totalSamples, copyLen)
                    totalSamples += copyLen

                    var sumSq = 0.0
                    var chunkPeak = 0
                    for (i in 0 until copyLen) {
                        val a = kotlin.math.abs(chunk[i].toInt())
                        if (a > chunkPeak) chunkPeak = a
                        val v = chunk[i].toDouble() / 32768.0
                        sumSq += v * v
                    }
                    if (chunkPeak > overallPeak) overallPeak = chunkPeak
                    val rms = sqrt(sumSq / copyLen.coerceAtLeast(1)).toFloat()
                    val level = (rms * 7.5f).coerceIn(0f, 1f)

                    val pitch = if (copyLen >= 512) {
                        HumMelodyMatcher.estimatePitchYin(chunk, 0, copyLen, sampleRate)
                    } else null

                    if (pitch != null && pitch.confidence >= 0.65f) {
                        silentTrailingSamples = 0
                        if (pitch.midiNote != lastLiveMidi) {
                            distinctPitchChanges++
                            lastLiveMidi = pitch.midiNote
                        }
                        if (livePitchPoints.size >= 32) livePitchPoints.removeFirst()
                        livePitchPoints.addLast(pitch.normalizedLevel)
                    } else {
                        silentTrailingSamples += copyLen
                        if (livePitchPoints.size >= 32) livePitchPoints.removeFirst()
                        livePitchPoints.addLast(0f)
                    }

                    val sec = (totalSamples / sampleRate).coerceAtMost(maxHumSeconds)
                    _state.update {
                        it.copy(
                            micLevel = it.micLevel * 0.35f + level * 0.65f,
                            elapsedSec = sec,
                            currentMusicalNote = pitch?.noteName ?: it.currentMusicalNote,
                            humPitchHistory = livePitchPoints.toList(),
                            humCapturedNotesCount = distinctPitchChanges,
                            statusText = if (distinctPitchChanges >= 4) {
                                "Hearing tune (${pitch?.noteName ?: "♪"})…"
                            } else {
                                "Hum, whistle, or sing the tune…"
                            }
                        )
                    }

                    // Auto-finish smoothly if user hummed >= 4.5s with rich notes and then paused for 1.3s
                    if (totalSamples >= (sampleRate * 4.5f).toInt() &&
                        distinctPitchChanges >= 7 &&
                        silentTrailingSamples >= (sampleRate * 1.3f).toInt()
                    ) {
                        break
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                crashLogger.logError("SongFinderHum", "Hum capture error", t)
            } finally {
                runCatching { recorder.stop() }
                runCatching { recorder.release() }
                stopAudioCaptureService()
            }

            if (!isActive) return@launch

            if (totalSamples < sampleRate * 2 || overallPeak < 120) {
                _state.update {
                    it.copy(
                        phase = SongFinderPhase.NOT_FOUND,
                        micLevel = 0f,
                        elapsedSec = 0,
                        currentMusicalNote = "",
                        humPitchHistory = emptyList(),
                        statusText = "",
                        errorText = "Too quiet to capture a tune. Hum or sing a little louder closer to the microphone."
                    )
                }
                return@launch
            }

            _state.update {
                it.copy(
                    phase = SongFinderPhase.MATCHING,
                    micLevel = 0f,
                    statusText = "Analyzing hummed melody & contour…"
                )
            }

            val pcm = recorded.copyOf(totalSamples)
            val contour = HumMelodyMatcher.extractMelodyContour(pcm, sampleRate)
            val geminiKey = runCatching { secureKeyStore.getAiApiKey("GEMINI") }.getOrDefault("")
            val deviceUuid = UUID.randomUUID().toString().uppercase(Locale.US)

            // Run multi-engine hum & melody matching in parallel where network is needed
            val geminiDeferred = if (geminiKey.isNotBlank()) {
                async(Dispatchers.IO) { HumMelodyMatcher.identifyHumWithGemini(pcm, geminiKey, contour) }
            } else null
            val shazamDeferred = async(Dispatchers.IO) {
                recognizeSnapshot(pcm, deviceUuid, 77).getOrNull()
            }
            val curatedHit = HumMelodyMatcher.matchCuratedMelody(contour)
            val musipediaDeferred = if (curatedHit == null && contour.parsonsCode.length >= 7) {
                async(Dispatchers.IO) { HumMelodyMatcher.queryMusipediaByParsons(contour.parsonsCode) }
            } else null

            val shazamHit = shazamDeferred.await()
            val geminiHit = geminiDeferred?.await()
            val musipediaHit = musipediaDeferred?.await()

            if (!isActive) return@launch

            // Priority: exact Shazam match > Gemini multimodal audio hum > Curated DTW > Musipedia contour
            if (shazamHit != null) {
                val item = shazamHit.copy(matchedByHum = true)
                triggerMatchHaptic()
                _state.update {
                    it.copy(
                        phase = SongFinderPhase.FOUND,
                        currentResult = item,
                        alternateTracks = emptyList(),
                        isResolvingYoutube = true,
                        currentMusicalNote = "",
                        humPitchHistory = emptyList(),
                        statusText = "Tune matched!",
                        errorText = null,
                        lastDetectionNonce = it.lastDetectionNonce + 1L
                    )
                }
                resolvePlayableYouTubeMatches(item)
                return@launch
            }

            val bestMelody = geminiHit ?: curatedHit ?: musipediaHit
            if (bestMelody != null) {
                val res = YtMusicClient.search(bestMelody.searchQuery, MusicSearchFilter.ALL)
                val tracks = res.getOrNull()?.tracks.orEmpty().take(8)
                val top = tracks.firstOrNull()
                val item = RecognizedSongItem(
                    id = "hum_${top?.videoId ?: bestMelody.title.hashCode()}",
                    title = top?.title ?: bestMelody.title,
                    artist = top?.artist?.ifBlank { bestMelody.artist } ?: bestMelody.artist.ifBlank { bestMelody.source },
                    album = top?.album.orEmpty(),
                    coverUrl = top?.thumbnailUrl.orEmpty(),
                    youtubeVideoId = top?.videoId.orEmpty(),
                    youtubeTitle = top?.title.orEmpty(),
                    youtubeDurationMs = top?.durationMs ?: 0L,
                    youtubeThumbUrl = top?.thumbnailUrl.orEmpty(),
                    matchedByHum = true
                )
                addHistoryItem(item)
                if (item.youtubeVideoId.isNotBlank()) {
                    onlineMusicManager.prewarmTrackStream(item.youtubeVideoId)
                }
                triggerMatchHaptic()
                _state.update {
                    it.copy(
                        phase = SongFinderPhase.FOUND,
                        currentResult = item,
                        alternateTracks = tracks.drop(1).take(5),
                        isResolvingYoutube = false,
                        currentMusicalNote = "",
                        humPitchHistory = emptyList(),
                        statusText = "Tune matched!",
                        errorText = null,
                        lastDetectionNonce = it.lastDetectionNonce + 1L
                    )
                }
                return@launch
            }

            val notesPreview = contour.noteNames.take(8).joinToString(" → ")
            val tip = if (geminiKey.isBlank()) {
                "Tip: Hum a clear 6–8 sec melody, try Voice Words for Bangla Gojol lines, or add a free Gemini API key in Ask AI for full AI Hum-to-Search."
            } else {
                "Could not identify this hummed melody yet. Try humming a clearer chorus or speak a few words using Voice Match."
            }
            val msg = if (notesPreview.isNotBlank()) {
                "Heard tune ($notesPreview) but no exact catalog match. $tip"
            } else {
                "Could not detect a clear melody. $tip"
            }
            _state.update {
                it.copy(
                    phase = SongFinderPhase.NOT_FOUND,
                    micLevel = 0f,
                    elapsedSec = 0,
                    currentMusicalNote = "",
                    humPitchHistory = emptyList(),
                    statusText = "",
                    errorText = msg
                )
            }
        }
    }

    /**
     * Fallback search by heard lyrics / song or gojol line (supports Bangla & English)
     * directly against YouTube Music so even rare local Bangla Gojols can be played & downloaded!
     */
    fun searchByHeardLine(query: String) {
        val clean = query.trim()
        if (clean.isBlank()) return
        lyricsJob?.cancel()
        _state.update {
            it.copy(
                isSearchingLyrics = true,
                phase = SongFinderPhase.MATCHING,
                statusText = "Searching \"$clean\"…",
                errorText = null,
                actionMessage = null
            )
        }
        lyricsJob = scope.launch {
            val res = YtMusicClient.search(clean, MusicSearchFilter.ALL)
            if (res.isSuccess) {
                val tracks = res.getOrThrow().tracks.take(8)
                if (tracks.isNotEmpty()) {
                    val top = tracks.first()
                    val item = RecognizedSongItem(
                        id = "yt_${top.videoId}",
                        title = top.title,
                        artist = top.artist,
                        album = top.album,
                        coverUrl = top.thumbnailUrl,
                        youtubeVideoId = top.videoId,
                        youtubeTitle = top.title,
                        youtubeDurationMs = top.durationMs,
                        youtubeThumbUrl = top.thumbnailUrl,
                        matchedByLyrics = true
                    )
                    addHistoryItem(item)
                    if (item.youtubeVideoId.isNotBlank()) {
                        onlineMusicManager.prewarmTrackStream(item.youtubeVideoId)
                    }
                    _state.update {
                        it.copy(
                            phase = SongFinderPhase.FOUND,
                            currentResult = item,
                            alternateTracks = tracks.drop(1).take(5),
                            lyricsResults = tracks,
                            isSearchingLyrics = false,
                            isResolvingYoutube = false,
                            statusText = "Match found!",
                            errorText = null,
                            offerPhoneDirectFallback = false,
                            lastDetectionNonce = it.lastDetectionNonce + 1L
                        )
                    }
                } else {
                    _state.update {
                        it.copy(
                            phase = SongFinderPhase.NOT_FOUND,
                            isSearchingLyrics = false,
                            lyricsResults = emptyList(),
                            errorText = "No matching song or gojol found for \"$clean\"."
                        )
                    }
                }
            } else {
                _state.update {
                    it.copy(
                        phase = SongFinderPhase.ERROR,
                        isSearchingLyrics = false,
                        errorText = res.exceptionOrNull()?.message ?: "Search failed. Check internet connection."
                    )
                }
            }
        }
    }

    fun selectHistoryItem(item: RecognizedSongItem) {
        _state.update {
            it.copy(
                phase = SongFinderPhase.FOUND,
                currentResult = item,
                errorText = null,
                actionMessage = null
            )
        }
        if (item.youtubeVideoId.isBlank()) {
            scope.launch { resolvePlayableYouTubeMatches(item) }
        } else {
            onlineMusicManager.prewarmTrackStream(item.youtubeVideoId)
        }
    }

    fun playRecognizedItem(item: RecognizedSongItem) {
        val track = item.toPlayableMusicTrack()
        if (track != null) {
            _state.update { it.copy(resolvingPlayItemId = null) }
            onlineMusicManager.playTrack(track)
        } else {
            _state.update { it.copy(resolvingPlayItemId = item.id) }
            scope.launch {
                try {
                    val enriched = resolvePlayableYouTubeMatches(item)
                    val ready = enriched.toPlayableMusicTrack()
                    if (ready != null) {
                        onlineMusicManager.playTrack(ready)
                    } else {
                        _state.update { it.copy(actionMessage = "Could not locate playable stream on YouTube Music.") }
                    }
                } finally {
                    _state.update { st ->
                        if (st.resolvingPlayItemId == item.id) st.copy(resolvingPlayItemId = null) else st
                    }
                }
            }
        }
    }

    fun playMusicTrack(track: MusicTrack) {
        _state.update { it.copy(resolvingPlayItemId = null) }
        onlineMusicManager.playTrack(track)
    }

    fun downloadAsMp3(item: RecognizedSongItem) {
        val track = item.toPlayableMusicTrack()
        if (track != null) {
            onlineMusicManager.downloadTrackAsMp3(track)
            _state.update { it.copy(actionMessage = "MP3 download queued: ${track.title}") }
        } else {
            scope.launch {
                val enriched = resolvePlayableYouTubeMatches(item)
                val ready = enriched.toPlayableMusicTrack()
                if (ready != null) {
                    onlineMusicManager.downloadTrackAsMp3(ready)
                    _state.update { it.copy(actionMessage = "MP3 download queued: ${ready.title}") }
                } else {
                    _state.update { it.copy(actionMessage = "No downloadable link found yet.") }
                }
            }
        }
    }

    fun downloadTrackAsMp3(track: MusicTrack) {
        onlineMusicManager.downloadTrackAsMp3(track)
        _state.update { it.copy(actionMessage = "MP3 download queued: ${track.title}") }
    }

    fun prepareVideoDownload(item: RecognizedSongItem): Boolean {
        val url = item.youtubeWatchUrl
        if (url.isBlank()) return false
        videoDownloadManager.setPrefillUrl(url)
        return true
    }

    fun prepareVideoDownload(track: MusicTrack): Boolean {
        val url = "https://www.youtube.com/watch?v=${track.videoId}"
        videoDownloadManager.setPrefillUrl(url)
        return true
    }

    private suspend fun resolvePlayableYouTubeMatches(base: RecognizedSongItem): RecognizedSongItem {
        val query = listOf(base.title, base.artist)
            .filter { it.isNotBlank() }
            .joinToString(" ")
        if (query.isBlank()) {
            _state.update { it.copy(isResolvingYoutube = false) }
            return base
        }

        val songsRes = YtMusicClient.search(query, MusicSearchFilter.SONGS)
        var tracks = songsRes.getOrNull()?.tracks.orEmpty()
        if (tracks.isEmpty()) {
            tracks = YtMusicClient.search(query, MusicSearchFilter.ALL).getOrNull()?.tracks.orEmpty()
        }

        val top = tracks.firstOrNull()
        val enriched = if (top != null) {
            base.copy(
                youtubeVideoId = top.videoId,
                youtubeTitle = top.title,
                youtubeDurationMs = top.durationMs,
                youtubeThumbUrl = top.thumbnailUrl
            )
        } else {
            base
        }
        addHistoryItem(enriched)
        if (enriched.youtubeVideoId.isNotBlank()) {
            onlineMusicManager.prewarmTrackStream(enriched.youtubeVideoId)
        }
        _state.update { st ->
            st.copy(
                currentResult = if (st.currentResult?.id == base.id) enriched else st.currentResult,
                alternateTracks = tracks.drop(1).take(4),
                isResolvingYoutube = false
            )
        }
        return enriched
    }

    private fun recognizeSnapshot(
        pcm16k: ShortArray,
        deviceUuid: String,
        passIndex: Int
    ): Result<RecognizedSongItem?> = runCatching {
        val sig = ShazamSignatureGenerator.generateFromPcm16k(
            samples = pcm16k,
            applyNormalization = true
        )
        if (sig.totalPeaks < 6) return@runCatching null

        // Fresh tag UUID per pass so Shazam's discovery v5 endpoint evaluates each window cleanly
        val tagUuid = UUID.randomUUID().toString()
        val uri = sig.encodeToDataUri()
        val nowMs = System.currentTimeMillis()
        val endpoint = "https://amp.shazam.com/discovery/v5/en/US/android/-/tag/$deviceUuid/$tagUuid" +
            "?sync=true&webv3=true&sampling=true&connected=&shazamapiversion=v3&sharehub=true&video=v3"

        val payload = JSONObject().apply {
            put(
                "geolocation",
                JSONObject().apply {
                    put("altitude", 300.0)
                    put("latitude", 23.8103)
                    put("longitude", 90.4125)
                }
            )
            put(
                "signature",
                JSONObject().apply {
                    put("samplems", sig.sampleDurationMs.coerceAtLeast(1000))
                    put("timestamp", nowMs)
                    put("uri", uri)
                }
            )
            put("timestamp", nowMs)
            put("timezone", TimeZone.getDefault().id.ifBlank { "Asia/Dhaka" })
        }.toString()

        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 9_000
            readTimeout = 10_000
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty(
                "User-Agent",
                "Dalvik/2.1.0 (Linux; U; Android 14; Pixel 8 Build/AP1A.240405.002)"
            )
            setRequestProperty("Content-Language", "en_US")
        }

        val responseText = try {
            conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                throw IllegalStateException("Recognition server HTTP $code (pass $passIndex)")
            }
            body
        } finally {
            conn.disconnect()
        }

        parseShazamDiscoveryResponse(responseText)
    }

    private fun buildNonAecMicSources(): IntArray =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            intArrayOf(
                MediaRecorder.AudioSource.CAMCORDER,
                MediaRecorder.AudioSource.UNPROCESSED,
                MediaRecorder.AudioSource.MIC,
                MediaRecorder.AudioSource.VOICE_RECOGNITION
            )
        } else {
            intArrayOf(
                MediaRecorder.AudioSource.CAMCORDER,
                MediaRecorder.AudioSource.MIC,
                MediaRecorder.AudioSource.VOICE_RECOGNITION
            )
        }

    @RequiresApi(Build.VERSION_CODES.Q)
    @SuppressLint("MissingPermission")
    private fun openInternalPlaybackCapture(
        projection: MediaProjection,
        sampleRate: Int,
        bufferBytes: Int
    ): AudioRecord? {
        return runCatching {
            val captureConfig = AudioPlaybackCaptureConfiguration.Builder(projection)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_GAME)
                .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                .build()
            val format = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(sampleRate)
                .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                .build()
            AudioRecord.Builder()
                .setAudioFormat(format)
                .setBufferSizeInBytes(bufferBytes)
                .setAudioPlaybackCaptureConfig(captureConfig)
                .build()
        }.onFailure { err ->
            crashLogger.logError("SongFinder", "AudioPlaybackCapture init failed", err)
        }.getOrNull()
    }

    private fun startMicForegroundKeepAlive() {
        runCatching {
            val intent = Intent(context, ScreenCaptureService::class.java).apply {
                action = ScreenCaptureService.ACTION_START_MIC_LISTEN
            }
            ContextCompat.startForegroundService(context, intent)
        }
    }

    private fun stopAudioCaptureService() {
        runCatching {
            val intent = Intent(context, ScreenCaptureService::class.java).apply {
                action = ScreenCaptureService.ACTION_STOP_SONG_LISTEN
            }
            context.startService(intent)
        }
    }

    private fun publishListeningLiveActivity(elapsedSec: Int, internalAudio: Boolean) {
        mainScope.launch {
            coordinator.upsertLiveActivity(
                LiveActivityItem.ExternalLiveActivity(
                    id = "song_finder_active",
                    sourcePackage = context.packageName,
                    title = if (internalAudio) "Listening (Phone Audio)" else "Listening for Song…",
                    subtitle = "Auto-stops when detected",
                    badgeText = "${elapsedSec}s",
                    accentColorArgb = 0xFFF59E0B
                )
            )
        }
    }

    private fun clearListeningLiveActivity() {
        mainScope.launch {
            coordinator.removeLiveActivity("song_finder_active")
        }
    }

    @SuppressLint("MissingPermission")
    private fun postSongFinderNotification(title: String, message: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        runCatching {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                nm.getNotificationChannel(NOTIF_CHANNEL_ID) == null
            ) {
                val channel = NotificationChannel(
                    NOTIF_CHANNEL_ID,
                    "Song & Gojol Finder Alerts",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Alerts when a song or gojol is detected or times out after 30 seconds"
                }
                nm.createNotificationChannel(channel)
            }
            val openIntent = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra("open_hub_tool", HubToolId.SONG_FINDER.name)
            }
            val pi = PendingIntent.getActivity(
                context,
                NOTIF_ID,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notif = NotificationCompat.Builder(context, NOTIF_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_island_notification)
                .setContentTitle(title)
                .setContentText(message)
                .setStyle(NotificationCompat.BigTextStyle().bigText(message))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build()
            nm.notify(NOTIF_ID, notif)
        }.onFailure { err ->
            crashLogger.logInfo("SongFinder", "Notification skipped: ${err.message}")
        }
    }

    @SuppressLint("MissingPermission")
    private fun openAudioRecordSource(source: Int, sampleRate: Int, bufferBytes: Int): AudioRecord? {
        return runCatching {
            AudioRecord(
                source,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferBytes
            )
        }.getOrNull()
    }

    private fun triggerMatchHaptic() {
        runCatching {
            val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Vibrator::class.java)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vib?.vibrate(
                    VibrationEffect.createWaveform(longArrayOf(0, 35, 55, 55), intArrayOf(0, 160, 0, 220), -1)
                )
            } else {
                @Suppress("DEPRECATION")
                vib?.vibrate(60L)
            }
        }
    }

    private fun addHistoryItem(item: RecognizedSongItem) {
        _state.update { st ->
            val filtered = st.history.filterNot {
                it.id == item.id ||
                    (it.title.equals(item.title, ignoreCase = true) &&
                        it.artist.equals(item.artist, ignoreCase = true))
            }
            st.copy(history = (listOf(item) + filtered).take(30))
        }
        persistHistoryAsync()
    }

    private fun loadHistory() {
        scope.launch {
            if (!historyFile.isFile) return@launch
            runCatching {
                val decoded = json.decodeFromString<List<RecognizedSongItem>>(historyFile.readText())
                _state.update { it.copy(history = decoded.take(30)) }
            }
        }
    }

    private fun persistHistoryAsync() {
        val list = _state.value.history.take(30)
        scope.launch {
            runCatching {
                historyFile.writeText(json.encodeToString(list))
            }
        }
    }

    companion object {
        const val MAX_LISTEN_SECONDS = 30
        private const val NOTIF_CHANNEL_ID = "song_finder_alerts"
        private const val NOTIF_ID = 2145

        val PASS_CHECKPOINT_SECONDS: FloatArray = floatArrayOf(
            2.8f, 5.2f, 8.2f, 11.5f, 15.2f, 19.2f, 23.5f, 27.8f
        )

        /**
         * Pure helper removing a history item by [itemId] and returning `(updatedList, index to removedItem)`.
         */
        internal fun removeHistoryItemFromList(
            history: List<RecognizedSongItem>,
            itemId: String
        ): Pair<List<RecognizedSongItem>, Pair<Int, RecognizedSongItem>?> {
            val idx = history.indexOfFirst { it.id == itemId }
            if (idx < 0) return history to null
            val removed = history[idx]
            val mutable = history.toMutableList()
            mutable.removeAt(idx)
            return mutable to (idx to removed)
        }

        /**
         * Pure helper restoring deleted `(originalIndex, item)` pairs back into their exact positions
         * without creating duplicate IDs.
         */
        internal fun restoreHistoryItemsToList(
            current: List<RecognizedSongItem>,
            deletedEntries: List<Pair<Int, RecognizedSongItem>>
        ): List<RecognizedSongItem> {
            val mutable = current.toMutableList()
            deletedEntries
                .sortedBy { it.first }
                .forEach { (origIdx, item) ->
                    mutable.removeAll { it.id == item.id }
                    val insertAt = origIdx.coerceIn(0, mutable.size)
                    mutable.add(insertAt, item)
                }
            return mutable
        }

        /**
         * Returns true when any active output audio device routes media privately into headphones /
         * Bluetooth earbuds (meaning speaker mic cannot hear phone playback and Android 10+
         * AudioPlaybackCapture should engage automatically).
         */
        fun isHeadphoneAudioRoute(outputDeviceTypes: IntArray): Boolean {
            return outputDeviceTypes.any { type ->
                type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                    type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    type == AudioDeviceInfo.TYPE_HEARING_AID ||
                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        (type == AudioDeviceInfo.TYPE_BLE_HEADSET || type == AudioDeviceInfo.TYPE_BLE_SPEAKER))
            }
        }

        /**
         * Computes the optimal `startSample until totalSamples` slice for each progressive recognition
         * pass across the 30-second window. Keeps each Shazam signature inside Shazam's sweet spot
         * (2.8–11.5s) so fast songs match in ~3s while tracks starting later in a Facebook/TikTok
         * reel still match cleanly on sliding windows.
         */
        fun computePassWindowRange(
            passIndex: Int,
            totalSamples: Int,
            sampleRate: Int = ShazamSignatureGenerator.SAMPLE_RATE_HZ
        ): IntRange {
            val safeTotal = totalSamples.coerceAtLeast(0)
            if (safeTotal == 0) return IntRange.EMPTY
            val start = when (passIndex) {
                0 -> 0
                1 -> 0
                2 -> (sampleRate * 2.2f).toInt()
                3 -> 0
                4 -> (safeTotal - sampleRate * 8).coerceAtLeast(0)
                5 -> (safeTotal - (sampleRate * 8.5f).toInt()).coerceAtLeast(0)
                6 -> (safeTotal - sampleRate * 9).coerceAtLeast(0)
                7 -> (safeTotal - (sampleRate * 9.5f).toInt()).coerceAtLeast(0)
                else -> (safeTotal - sampleRate * 10).coerceAtLeast(0)
            }.coerceIn(0, safeTotal - 1)
            return start until safeTotal
        }

        /**
         * Parses a Shazam Discovery v5 JSON response into a [RecognizedSongItem], or `null` when
         * no match was returned.
         */
        fun parseShazamDiscoveryResponse(rawJson: String): RecognizedSongItem? {
            if (rawJson.isBlank()) return null
            val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
            val track = root.optJSONObject("track") ?: return null
            val title = track.optString("title").trim()
            if (title.isBlank()) return null

            val artist = track.optString("subtitle").trim()
            val key = track.optString("key").trim().ifBlank {
                "${title.lowercase(Locale.US)}_${artist.lowercase(Locale.US)}"
            }
            val images = track.optJSONObject("images")
            val cover = images?.optString("coverarthq")?.takeIf { it.isNotBlank() }
                ?: images?.optString("coverart")?.takeIf { it.isNotBlank() }
                ?: images?.optString("background").orEmpty()
            val shazamUrl = track.optString("url").trim()
            val genre = track.optJSONObject("genres")?.optString("primary").orEmpty()

            var album = ""
            var year = ""
            val sections = track.optJSONArray("sections")
            if (sections != null) {
                for (i in 0 until sections.length()) {
                    val sec = sections.optJSONObject(i) ?: continue
                    val meta = sec.optJSONArray("metadata") ?: continue
                    for (m in 0 until meta.length()) {
                        val row = meta.optJSONObject(m) ?: continue
                        val k = row.optString("title")
                        val v = row.optString("text").trim()
                        if (k.equals("Album", ignoreCase = true) && album.isBlank()) album = v
                        if (k.equals("Released", ignoreCase = true) && year.isBlank()) year = v
                    }
                }
            }

            return RecognizedSongItem(
                id = "shz_$key",
                title = title,
                artist = artist,
                album = album,
                coverUrl = cover,
                shazamUrl = shazamUrl,
                genre = genre,
                releaseYear = year
            )
        }
    }
}

package com.island.dynamic.tools.music

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import com.island.dynamic.core.logging.CrashLogger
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
import kotlinx.coroutines.withContext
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
    val matchedByLyrics: Boolean = false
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

enum class SongFinderPhase {
    IDLE,
    LISTENING,
    MATCHING,
    FOUND,
    NOT_FOUND,
    ERROR
}

data class SongFinderUiState(
    val phase: SongFinderPhase = SongFinderPhase.IDLE,
    val micLevel: Float = 0f,
    val elapsedSec: Int = 0,
    val statusText: String = "",
    val errorText: String? = null,
    val currentResult: RecognizedSongItem? = null,
    val alternateTracks: List<MusicTrack> = emptyList(),
    val isResolvingYoutube: Boolean = false,
    val isSearchingLyrics: Boolean = false,
    val lyricsResults: List<MusicTrack> = emptyList(),
    val history: List<RecognizedSongItem> = emptyList(),
    val actionMessage: String? = null
)

/**
 * Shazam-style ambient Song & Gojol Recognizer integrated directly with [OnlineMusicManager]
 * (1-tap online streaming playback) and [VideoDownloadManager] (1-tap MP3 / Video download).
 */
@Singleton
class SongRecognizerManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val onlineMusicManager: OnlineMusicManager,
    private val videoDownloadManager: VideoDownloadManager,
    private val crashLogger: CrashLogger,
    private val json: Json
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val historyFile = File(context.filesDir, "song_finder_history.json")

    private val _state = MutableStateFlow(SongFinderUiState())
    val state: StateFlow<SongFinderUiState> = _state.asStateFlow()

    private var listenJob: Job? = null
    private var lyricsJob: Job? = null

    init {
        loadHistory()
    }

    fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    fun toggleListening() {
        val phase = _state.value.phase
        if (phase == SongFinderPhase.LISTENING || phase == SongFinderPhase.MATCHING) {
            stopListening()
        } else {
            startListening()
        }
    }

    fun stopListening() {
        listenJob?.cancel()
        listenJob = null
        _state.update { st ->
            if (st.phase == SongFinderPhase.LISTENING || st.phase == SongFinderPhase.MATCHING) {
                st.copy(
                    phase = if (st.currentResult != null) SongFinderPhase.FOUND else SongFinderPhase.IDLE,
                    micLevel = 0f,
                    elapsedSec = 0,
                    statusText = ""
                )
            } else st
        }
    }

    fun clearActionMessage() {
        _state.update { it.copy(actionMessage = null) }
    }

    fun clearHistory() {
        _state.update { it.copy(history = emptyList()) }
        persistHistoryAsync()
    }

    @SuppressLint("MissingPermission")
    fun startListening() {
        if (!hasMicPermission()) {
            _state.update {
                it.copy(
                    phase = SongFinderPhase.ERROR,
                    errorText = "Microphone permission is required to listen for nearby songs or gojols."
                )
            }
            return
        }

        // Pause our own music player if playing so the mic hears ambient audio cleanly
        if (onlineMusicManager.state.value.isPlaying) {
            onlineMusicManager.togglePlayPause()
        }

        listenJob?.cancel()
        _state.update {
            it.copy(
                phase = SongFinderPhase.LISTENING,
                micLevel = 0f,
                elapsedSec = 0,
                statusText = "Listening to nearby audio...",
                errorText = null,
                actionMessage = null
            )
        }

        listenJob = scope.launch {
            val sampleRate = ShazamSignatureGenerator.SAMPLE_RATE_HZ
            val maxSeconds = 12
            val maxSamples = sampleRate * maxSeconds
            val recorded = ShortArray(maxSamples)
            var totalSamples = 0

            val minBufBytes = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4096)

            val recorder = createBestAudioRecord(sampleRate, minBufBytes * 2)
            if (recorder == null || recorder.state != AudioRecord.STATE_INITIALIZED) {
                runCatching { recorder?.release() }
                _state.update {
                    it.copy(
                        phase = SongFinderPhase.ERROR,
                        micLevel = 0f,
                        errorText = "Unable to open microphone. Check if another app is using it."
                    )
                }
                return@launch
            }

            var matched: RecognizedSongItem? = null
            var lastNetworkError: String? = null
            val passCheckpointsSec = intArrayOf(4, 7, 11)
            var nextPassIdx = 0
            val deviceUuid1 = UUID.randomUUID().toString().uppercase(Locale.US)
            val deviceUuid2 = UUID.randomUUID().toString()

            try {
                recorder.startRecording()
                val chunk = ShortArray(1024)
                var inFlightCheck: kotlinx.coroutines.Deferred<Result<RecognizedSongItem?>>? = null

                while (isActive && totalSamples < maxSamples && matched == null) {
                    val read = recorder.read(chunk, 0, chunk.size)
                    if (read > 0) {
                        val copyLen = minOf(read, maxSamples - totalSamples)
                        System.arraycopy(chunk, 0, recorded, totalSamples, copyLen)
                        totalSamples += copyLen

                        // Real-time RMS level (0..1) for live sonar visualizer
                        var sumSq = 0.0
                        for (i in 0 until copyLen) {
                            val v = chunk[i].toDouble() / 32768.0
                            sumSq += v * v
                        }
                        val rms = sqrt(sumSq / copyLen.coerceAtLeast(1)).toFloat()
                        val normalized = (rms * 5.2f).coerceIn(0f, 1f)
                        val sec = (totalSamples / sampleRate).coerceAtMost(maxSeconds)

                        _state.update {
                            it.copy(
                                micLevel = it.micLevel * 0.45f + normalized * 0.55f,
                                elapsedSec = sec,
                                statusText = when {
                                    sec < 3 -> "Listening closely..."
                                    sec < 7 -> "Analyzing melody & beat..."
                                    else -> "Deep-matching audio fingerprint..."
                                }
                            )
                        }

                        // Collect completed async pass if ready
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

                        // Trigger progressive fingerprint match passes at 4s, 7s, 11s
                        if (nextPassIdx < passCheckpointsSec.size &&
                            sec >= passCheckpointsSec[nextPassIdx] &&
                            inFlightCheck == null
                        ) {
                            val passIndex = nextPassIdx
                            nextPassIdx++
                            val windowLen = minOf(totalSamples, sampleRate * 5)
                            val windowStart = (totalSamples - windowLen).coerceAtLeast(0)
                            val snapshot = recorded.copyOfRange(windowStart, windowStart + windowLen)
                            inFlightCheck = async(Dispatchers.IO) {
                                recognizeSnapshot(snapshot, deviceUuid1, deviceUuid2, passIndex)
                            }
                        }
                    } else if (read < 0) {
                        break
                    }
                }

                // Stop mic immediately once done or matched
                runCatching { recorder.stop() }

                // Wait for any in-flight check or run one final pass if none ran
                if (matched == null) {
                    _state.update {
                        it.copy(
                            phase = SongFinderPhase.MATCHING,
                            micLevel = 0f,
                            statusText = "Matching song & gojol..."
                        )
                    }
                    val activeDeferred = inFlightCheck
                    if (activeDeferred != null) {
                        val res = activeDeferred.await()
                        if (res.isSuccess) matched = res.getOrNull()
                        else lastNetworkError = res.exceptionOrNull()?.message
                    }
                    if (matched == null && totalSamples >= sampleRate * 3) {
                        val windowLen = minOf(totalSamples, sampleRate * 6)
                        val windowStart = (totalSamples - windowLen).coerceAtLeast(0)
                        val snapshot = recorded.copyOfRange(windowStart, windowStart + windowLen)
                        val finalRes = recognizeSnapshot(snapshot, deviceUuid1, deviceUuid2, 99)
                        if (finalRes.isSuccess) matched = finalRes.getOrNull()
                        else lastNetworkError = finalRes.exceptionOrNull()?.message
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                crashLogger.logError("SongFinder", "Recording/recognition failed", t)
                lastNetworkError = t.message ?: "Recognition error"
            } finally {
                runCatching { recorder.stop() }
                runCatching { recorder.release() }
            }

            if (!isActive) return@launch

            if (matched != null) {
                val baseHit = matched!!
                _state.update {
                    it.copy(
                        phase = SongFinderPhase.FOUND,
                        micLevel = 0f,
                        statusText = "Match found!",
                        currentResult = baseHit,
                        alternateTracks = emptyList(),
                        isResolvingYoutube = true,
                        errorText = null
                    )
                }
                resolvePlayableYouTubeMatches(baseHit)
            } else {
                val errMsg = lastNetworkError
                _state.update {
                    it.copy(
                        phase = if (errMsg != null) SongFinderPhase.ERROR else SongFinderPhase.NOT_FOUND,
                        micLevel = 0f,
                        statusText = "",
                        errorText = errMsg
                            ?: "No exact acoustic match found. Move closer to the speaker or search by lyrics below (works great for local Bangla Gojols!)."
                    )
                }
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
        _state.update { it.copy(isSearchingLyrics = true, errorText = null, actionMessage = null) }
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
                    _state.update {
                        it.copy(
                            phase = SongFinderPhase.FOUND,
                            currentResult = item,
                            alternateTracks = tracks.drop(1).take(5),
                            lyricsResults = tracks,
                            isSearchingLyrics = false,
                            isResolvingYoutube = false
                        )
                    }
                } else {
                    _state.update {
                        it.copy(
                            isSearchingLyrics = false,
                            lyricsResults = emptyList(),
                            errorText = "No matching song or gojol found for \"$clean\"."
                        )
                    }
                }
            } else {
                _state.update {
                    it.copy(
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
        }
    }

    fun playRecognizedItem(item: RecognizedSongItem) {
        val track = item.toPlayableMusicTrack()
        if (track != null) {
            onlineMusicManager.playTrack(track)
            _state.update { it.copy(actionMessage = "Playing: ${track.title}") }
        } else {
            scope.launch {
                val enriched = resolvePlayableYouTubeMatches(item)
                val ready = enriched.toPlayableMusicTrack()
                if (ready != null) {
                    onlineMusicManager.playTrack(ready)
                    _state.update { it.copy(actionMessage = "Playing: ${ready.title}") }
                } else {
                    _state.update { it.copy(actionMessage = "Could not locate playable stream on YouTube Music.") }
                }
            }
        }
    }

    fun playMusicTrack(track: MusicTrack) {
        onlineMusicManager.playTrack(track)
        _state.update { it.copy(actionMessage = "Playing: ${track.title}") }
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
        uuid1: String,
        uuid2: String,
        passIndex: Int
    ): Result<RecognizedSongItem?> = runCatching {
        val sig = ShazamSignatureGenerator.generateFromPcm16k(pcm16k)
        if (sig.totalPeaks < 8) return@runCatching null

        val uri = sig.encodeToDataUri()
        val nowMs = System.currentTimeMillis()
        val endpoint = "https://amp.shazam.com/discovery/v5/en/US/android/-/tag/$uuid1/$uuid2" +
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
            connectTimeout = 10_000
            readTimeout = 12_000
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

    @SuppressLint("MissingPermission")
    private fun createBestAudioRecord(sampleRate: Int, bufferBytes: Int): AudioRecord? {
        val sources = intArrayOf(
            MediaRecorder.AudioSource.MIC,
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.DEFAULT
        )
        for (src in sources) {
            val rec = runCatching {
                AudioRecord(
                    src,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferBytes
                )
            }.getOrNull()
            if (rec != null && rec.state == AudioRecord.STATE_INITIALIZED) {
                return rec
            }
            runCatching { rec?.release() }
        }
        return null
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

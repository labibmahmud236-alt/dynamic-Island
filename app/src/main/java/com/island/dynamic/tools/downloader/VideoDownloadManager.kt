package com.island.dynamic.tools.downloader

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.island.dynamic.core.logging.CrashLogger
import com.island.dynamic.data.repository.IslandStateCoordinator
import com.island.dynamic.domain.model.LiveActivityItem
import com.island.dynamic.tools.converter.ConversionManager
import com.island.dynamic.tools.music.MusicFormatUtils
import com.island.dynamic.tools.music.YtMusicClient
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@EntryPoint
@InstallIn(SingletonComponent::class)
interface VideoDownloadEntryPoint {
    fun videoDownloadManager(): VideoDownloadManager
}

fun getVideoDownloadManager(context: Context): VideoDownloadManager =
    EntryPointAccessors.fromApplication(
        context.applicationContext,
        VideoDownloadEntryPoint::class.java
    ).videoDownloadManager()

@Singleton
class VideoDownloadManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val coordinator: IslandStateCoordinator,
    private val conversionManager: ConversionManager,
    private val crashLogger: CrashLogger,
    private val json: Json
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queueLock = Any()
    private val pendingQueue = ArrayDeque<DownloadTaskUi>()
    private var playlistLoadJob: Job? = null

    private val historyFile = File(context.filesDir, "downloader_history.json")
    private val cookiesFile = File(context.filesDir, "downloader_cookies.txt")

    private val _state = MutableStateFlow(
        DownloaderUiState(
            engineReady = YoutubeDlEngineHolder.isReady,
            engineVersion = YoutubeDlEngineHolder.version,
            hasCookiesFile = cookiesFile.isFile && cookiesFile.length() > 0L
        )
    )
    val state: StateFlow<DownloaderUiState> = _state.asStateFlow()

    private val _prefillUrl = MutableStateFlow<String?>(null)
    val prefillUrl: StateFlow<String?> = _prefillUrl.asStateFlow()

    fun setPrefillUrl(url: String) {
        val clean = DownloaderUrlUtils.extractFirstUrl(url)
        if (clean.isNotBlank()) _prefillUrl.value = clean
    }

    fun consumePrefillUrl() {
        _prefillUrl.value = null
    }

    init {
        loadPersistedHistory()
    }

    fun getCookiesFilePath(): String? =
        cookiesFile.takeIf { it.isFile && it.length() > 0L }?.absolutePath

    fun inspectUrl(rawUrl: String) {
        val cleanUrl = DownloaderUrlUtils.extractFirstUrl(rawUrl)
        if (!DownloaderUrlUtils.isValidHttpUrl(cleanUrl)) {
            _state.update { it.copy(previewError = "Enter a valid http(s) media link") }
            return
        }
        if (DownloaderUrlUtils.isPlaylistUrl(cleanUrl)) {
            loadPlaylistPreview(cleanUrl)
            return
        }
        _state.update { it.copy(isFetchingPreview = true, previewError = null, playlistPreview = null, playlistError = null) }
        scope.launch {
            val res = YoutubeDlEngineHolder.fetchPreview(context, cleanUrl)
            if (res.isSuccess) {
                val p = res.getOrThrow()
                _state.update {
                    it.copy(
                        engineReady = YoutubeDlEngineHolder.isReady,
                        engineVersion = YoutubeDlEngineHolder.version,
                        isFetchingPreview = false,
                        preview = p,
                        previewError = null
                    )
                }
            } else {
                _state.update {
                    it.copy(
                        isFetchingPreview = false,
                        previewError = YoutubeDlEngineHolder.readableError(res.exceptionOrNull())
                    )
                }
            }
        }
    }

    /**
     * Loads all items in a YouTube / YouTube Music playlist (including auto-Mix `RD...` playlists!)
     * with thumbnails, titles, and durations so the user can check/uncheck specific songs or videos
     * and download them as Audio or Video.
     */
    fun loadPlaylistPreview(rawUrl: String) {
        val cleanUrl = DownloaderUrlUtils.extractFirstUrl(rawUrl)
        if (!DownloaderUrlUtils.isValidHttpUrl(cleanUrl)) {
            _state.update { it.copy(playlistError = "Paste a valid playlist link first") }
            return
        }
        playlistLoadJob?.cancel()
        _state.update {
            it.copy(
                isLoadingPlaylist = true,
                playlistError = null,
                previewError = null
            )
        }
        playlistLoadJob = scope.launch {
            val ytListId = DownloaderUrlUtils.extractYoutubePlaylistId(cleanUrl)
            val ytSeedVideoId = DownloaderUrlUtils.extractYoutubeVideoId(cleanUrl)

            val loaded: Result<PlaylistPreview> = if (!ytListId.isNullOrBlank()) {
                val preferWeb = !cleanUrl.contains("music.youtube.com", ignoreCase = true)
                val fastRes = YtMusicClient.getPlaylistDetails(
                    browseIdOrListId = ytListId,
                    seedVideoId = ytSeedVideoId,
                    preferYoutubeWeb = preferWeb
                )
                if (fastRes.isSuccess && fastRes.getOrThrow().tracks.isNotEmpty()) {
                    val details = fastRes.getOrThrow()
                    val entries = details.tracks.map { tr ->
                        val watchUrl = "https://www.youtube.com/watch?v=${tr.videoId}"
                        val thumb = tr.thumbnailUrl.ifBlank {
                            MusicFormatUtils.upgradeThumbnailUrl("", tr.videoId)
                        }
                        PlaylistEntryItem(
                            id = tr.videoId,
                            url = watchUrl,
                            title = tr.title,
                            artist = tr.artist,
                            durationSec = (tr.durationMs / 1000L).coerceAtLeast(0L),
                            durationText = tr.durationText.ifBlank {
                                if (tr.durationMs > 0L) MusicFormatUtils.formatMs(tr.durationMs) else ""
                            },
                            thumbnailUrl = thumb
                        )
                    }
                    Result.success(
                        PlaylistPreview(
                            sourceUrl = cleanUrl,
                            title = details.title.ifBlank { "YouTube Playlist" },
                            items = entries
                        )
                    )
                } else {
                    YoutubeDlEngineHolder.fetchPlaylistPreview(context, cleanUrl)
                }
            } else {
                YoutubeDlEngineHolder.fetchPlaylistPreview(context, cleanUrl)
            }

            loaded.onSuccess { preview ->
                val allIds = preview.items.mapTo(LinkedHashSet()) { it.id }
                _state.update {
                    it.copy(
                        isLoadingPlaylist = false,
                        playlistPreview = preview,
                        selectedPlaylistIds = allIds,
                        playlistError = null,
                        preview = null,
                        previewError = null
                    )
                }
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        isLoadingPlaylist = false,
                        playlistError = YoutubeDlEngineHolder.readableError(err)
                    )
                }
            }
        }
    }

    fun togglePlaylistItem(itemId: String) {
        _state.update { st ->
            val next = st.selectedPlaylistIds.toMutableSet()
            if (!next.add(itemId)) next.remove(itemId)
            st.copy(selectedPlaylistIds = next)
        }
    }

    fun selectAllPlaylistItems() {
        _state.update { st ->
            val all = st.playlistPreview?.items?.mapTo(LinkedHashSet()) { it.id } ?: emptySet()
            st.copy(selectedPlaylistIds = all)
        }
    }

    fun deselectAllPlaylistItems() {
        _state.update { it.copy(selectedPlaylistIds = emptySet()) }
    }

    fun clearPlaylistPreview() {
        playlistLoadJob?.cancel()
        _state.update {
            it.copy(
                playlistPreview = null,
                selectedPlaylistIds = emptySet(),
                isLoadingPlaylist = false,
                playlistError = null
            )
        }
    }

    /**
     * Enqueues ONLY the user-checked items from the active [PlaylistPreview] individually so each
     * song/gojol/video downloads with its own title, thumbnail, progress bar, and chosen Audio/Video preset.
     */
    fun enqueueSelectedPlaylistItems(
        category: DownloadMediaCategory,
        videoQuality: VideoQualityPreset,
        audioFormat: AudioFormatPreset,
        useCookies: Boolean
    ): Result<Int> {
        val st = _state.value
        val preview = st.playlistPreview
            ?: return Result.failure(IllegalStateException("No playlist loaded"))
        val selected = DownloaderUrlUtils.filterSelectedEntries(preview.items, st.selectedPlaylistIds)
        if (selected.isEmpty()) {
            return Result.failure(IllegalArgumentException("Select at least one item to download"))
        }
        val allowCookies = useCookies && cookiesFile.isFile
        val tasks = selected.map { entry ->
            DownloadTaskUi(
                id = UUID.randomUUID().toString(),
                url = entry.url,
                title = entry.title,
                category = category,
                videoQuality = videoQuality,
                audioFormat = audioFormat,
                isPlaylist = false,
                useCookies = allowCookies,
                thumbnailUrl = entry.thumbnailUrl.ifBlank { DownloaderUrlUtils.deriveYoutubeThumbnailUrl(entry.url) },
                preparing = false,
                isRunning = false,
                progress = -1f,
                statusText = "Queued",
                detailLine = entry.artist.ifBlank { entry.url }
            )
        }
        synchronized(queueLock) {
            tasks.forEach { pendingQueue.addLast(it) }
            syncQueueSnapshotLocked()
        }
        _state.update {
            it.copy(
                previewError = null,
                playlistError = null,
                engineMessage = "Queued ${tasks.size} selected item(s) from \"${preview.title}\""
            )
        }
        VideoDownloadService.enqueueStart(context)
        return Result.success(tasks.size)
    }

    fun clearPreview() {
        _state.update {
            it.copy(
                preview = null,
                previewError = null,
                playlistPreview = null,
                selectedPlaylistIds = emptySet(),
                isLoadingPlaylist = false,
                playlistError = null
            )
        }
    }

    fun enqueueDownload(
        rawUrl: String,
        category: DownloadMediaCategory,
        videoQuality: VideoQualityPreset,
        audioFormat: AudioFormatPreset,
        isPlaylist: Boolean,
        useCookies: Boolean,
        titleOverride: String? = null,
        thumbnailUrlOverride: String? = null
    ): Result<DownloadTaskUi> {
        val cleanUrl = DownloaderUrlUtils.extractFirstUrl(rawUrl)
        if (!DownloaderUrlUtils.isValidHttpUrl(cleanUrl)) {
            val err = IllegalArgumentException("Paste a valid YouTube, TikTok, Instagram, Facebook, or Pinterest URL.")
            _state.update { it.copy(previewError = err.message) }
            return Result.failure(err)
        }

        val currentPreview = _state.value.preview
        val initialTitle = titleOverride?.takeIf { it.isNotBlank() }
            ?: if (currentPreview != null && currentPreview.url == cleanUrl) {
                currentPreview.title
            } else {
                "${DownloaderUrlUtils.detectPlatformLabel(cleanUrl)} Media"
            }
        val initialThumb = thumbnailUrlOverride?.takeIf { it.isNotBlank() }
            ?: if (currentPreview != null && currentPreview.url == cleanUrl && currentPreview.thumbnailUrl.isNotBlank()) {
                currentPreview.thumbnailUrl
            } else {
                DownloaderUrlUtils.deriveYoutubeThumbnailUrl(cleanUrl)
            }

        val task = DownloadTaskUi(
            id = UUID.randomUUID().toString(),
            url = cleanUrl,
            title = initialTitle,
            category = category,
            videoQuality = videoQuality,
            audioFormat = audioFormat,
            isPlaylist = isPlaylist,
            useCookies = useCookies && cookiesFile.isFile,
            thumbnailUrl = initialThumb,
            preparing = false,
            isRunning = false,
            progress = -1f,
            statusText = "Queued",
            detailLine = cleanUrl
        )

        synchronized(queueLock) {
            pendingQueue.addLast(task)
            syncQueueSnapshotLocked()
        }
        _state.update { it.copy(previewError = null, engineMessage = null) }
        VideoDownloadService.enqueueStart(context)
        return Result.success(task)
    }

    fun cancelActive() {
        VideoDownloadService.cancelActive(context)
    }

    fun cancelQueued(taskId: String) {
        synchronized(queueLock) {
            pendingQueue.removeAll { it.id == taskId }
            syncQueueSnapshotLocked()
        }
    }

    fun updateYtDlpEngine() {
        if (_state.value.isUpdatingEngine) return
        _state.update { it.copy(isUpdatingEngine = true, engineMessage = "Checking for yt-dlp update...") }
        VideoDownloadService.requestEngineUpdate(context)
    }

    fun importCookiesFromUri(uri: Uri) {
        scope.launch {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { ins ->
                    FileOutputStream(cookiesFile).use { out -> ins.copyTo(out) }
                } ?: error("Cannot read selected cookies file")
                _state.update {
                    it.copy(
                        hasCookiesFile = cookiesFile.isFile && cookiesFile.length() > 0L,
                        engineMessage = "Cookies file imported"
                    )
                }
            }.onFailure { t ->
                _state.update { it.copy(engineMessage = "Cookies failed: ${t.message}") }
            }
        }
    }

    fun clearCookies() {
        runCatching { cookiesFile.delete() }
        _state.update { it.copy(hasCookiesFile = false, engineMessage = "Cookies cleared") }
    }

    fun openHistoryItem(item: DownloadedMediaItem): Boolean {
        val uri = runCatching { Uri.parse(item.uri) }.getOrNull() ?: return false
        val mime = MediaStoreSaver.mimeOf(item.name)
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(viewIntent)
            true
        }.onFailure {
            crashLogger.logError("Downloader", "open failed for ${item.name}", it)
        }.getOrDefault(false)
    }

    fun shareHistoryItem(item: DownloadedMediaItem): Boolean {
        val uri = runCatching { Uri.parse(item.uri) }.getOrNull() ?: return false
        val mime = MediaStoreSaver.mimeOf(item.name)
        val share = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return runCatching {
            context.startActivity(Intent.createChooser(share, item.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(false)
    }

    fun sendToFileConverter(item: DownloadedMediaItem) {
        val uri = runCatching { Uri.parse(item.uri) }.getOrNull() ?: return
        conversionManager.addUris(listOf(uri))
    }

    fun removeHistoryItem(id: String) {
        _state.update { s ->
            s.historyItems.firstOrNull { it.id == id }?.localThumbPath?.takeIf { it.isNotBlank() }?.let { p ->
                scope.launch { runCatching { File(p).delete() } }
            }
            val updated = s.historyItems.filterNot { it.id == id }
            persistHistoryAsync(updated)
            s.copy(historyItems = updated)
        }
    }

    fun clearHistory() {
        _state.update { s ->
            val oldThumbs = s.historyItems.mapNotNull { it.localThumbPath.takeIf(String::isNotBlank) }
            if (oldThumbs.isNotEmpty()) {
                scope.launch { oldThumbs.forEach { p -> runCatching { File(p).delete() } } }
            }
            persistHistoryAsync(emptyList())
            s.copy(historyItems = emptyList())
        }
    }

    // --- Service Callbacks ---

    internal fun pollNextQueuedTask(): DownloadTaskUi? = synchronized(queueLock) {
        val next = if (pendingQueue.isEmpty()) null else pendingQueue.removeFirst()
        syncQueueSnapshotLocked()
        next
    }

    internal fun updateActiveTaskState(task: DownloadTaskUi?) {
        _state.update {
            it.copy(
                engineReady = YoutubeDlEngineHolder.isReady,
                engineVersion = YoutubeDlEngineHolder.version,
                activeTask = task
            )
        }
        if (task == null) {
            coordinator.removeLiveActivity("video_download_active")
        } else {
            val pctBadge = when {
                task.preparing -> "INIT"
                task.progress >= 0f -> "${task.progress.toInt()}%"
                else -> "DL"
            }
            coordinator.upsertLiveActivity(
                LiveActivityItem.ExternalLiveActivity(
                    id = "video_download_active",
                    sourcePackage = context.packageName,
                    title = task.title,
                    subtitle = "${task.statusText} • ${task.qualityBadge}",
                    badgeText = pctBadge,
                    accentColorArgb = 0xFFEDE0C4
                )
            )
        }
    }

    internal fun recordSavedItems(sourceTask: DownloadTaskUi, saved: List<SavedMediaResult>) {
        if (saved.isEmpty()) return
        val newEntries = saved.map { res ->
            val derivedThumb = DownloaderUrlUtils.deriveYoutubeThumbnailUrl(sourceTask.url, res.displayName)
            val bestThumbUrl = if (saved.size == 1 && sourceTask.thumbnailUrl.isNotBlank()) {
                sourceTask.thumbnailUrl
            } else {
                derivedThumb.ifBlank { sourceTask.thumbnailUrl }
            }
            DownloadedMediaItem(
                id = UUID.randomUUID().toString(),
                name = res.displayName,
                uri = res.uriString,
                isAudio = res.isAudio,
                sourceUrl = sourceTask.url,
                qualityLabel = sourceTask.qualityBadge,
                sizeBytes = res.sizeBytes,
                durationSec = res.durationSec,
                createdAtMs = System.currentTimeMillis(),
                thumbnailUrl = bestThumbUrl,
                localThumbPath = res.localThumbPath
            )
        }
        _state.update { s ->
            val merged = (newEntries + s.historyItems).take(120)
            persistHistoryAsync(merged)
            s.copy(
                historyItems = merged,
                engineMessage = "Saved ${newEntries.size} file(s) to ${if (newEntries.first().isAudio) "Music" else "Movies"}/DynamicIsland"
            )
        }
    }

    internal fun onDownloadFinishedWithMessage(msg: String?) {
        _state.update { s ->
            s.copy(
                engineReady = YoutubeDlEngineHolder.isReady,
                engineVersion = YoutubeDlEngineHolder.version,
                activeTask = null,
                engineMessage = msg
            )
        }
        coordinator.removeLiveActivity("video_download_active")
    }

    internal fun onEngineUpdateCompleted(msg: String) {
        _state.update {
            it.copy(
                engineReady = YoutubeDlEngineHolder.isReady,
                engineVersion = YoutubeDlEngineHolder.version,
                isUpdatingEngine = false,
                engineMessage = msg
            )
        }
    }

    private fun syncQueueSnapshotLocked() {
        val snap = pendingQueue.toList()
        _state.update { it.copy(queuedTasks = snap) }
    }

    private fun loadPersistedHistory() {
        scope.launch {
            if (!historyFile.exists()) return@launch
            val items = runCatching {
                json.decodeFromString<List<DownloadedMediaItem>>(historyFile.readText(Charsets.UTF_8))
            }.getOrDefault(emptyList())
            _state.update { it.copy(historyItems = items) }
        }
    }

    private fun persistHistoryAsync(items: List<DownloadedMediaItem>) {
        val snapshot = items.toList()
        scope.launch {
            runCatching {
                historyFile.writeText(json.encodeToString(snapshot), Charsets.UTF_8)
            }
        }
    }
}

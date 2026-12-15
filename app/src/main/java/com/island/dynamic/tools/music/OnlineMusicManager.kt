package com.island.dynamic.tools.music

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.AudioManager
import androidx.core.content.ContextCompat
import androidx.palette.graphics.Palette
import com.island.dynamic.core.logging.CrashLogger
import com.island.dynamic.core.util.Formatters
import com.island.dynamic.data.repository.IslandStateCoordinator
import com.island.dynamic.domain.model.LiveActivityItem
import com.island.dynamic.tools.downloader.AudioFormatPreset
import com.island.dynamic.tools.downloader.DownloadMediaCategory
import com.island.dynamic.tools.downloader.VideoDownloadManager
import com.island.dynamic.tools.downloader.VideoQualityPreset
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@EntryPoint
@InstallIn(SingletonComponent::class)
interface OnlineMusicEntryPoint {
    fun onlineMusicManager(): OnlineMusicManager
}

fun getOnlineMusicManager(context: Context): OnlineMusicManager =
    EntryPointAccessors.fromApplication(
        context.applicationContext,
        OnlineMusicEntryPoint::class.java
    ).onlineMusicManager()

interface MusicPlaybackHost {
    fun playTrack(track: MusicTrack, startPositionMs: Long = 0L)
    fun togglePlayPause()
    fun play()
    fun pause()
    fun seekTo(positionMs: Long)
    fun stopPlayback()
}

@Singleton
class OnlineMusicManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val coordinator: IslandStateCoordinator,
    private val downloadManager: VideoDownloadManager,
    private val crashLogger: CrashLogger,
    private val json: Json
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val libraryFile = File(context.filesDir, "online_music_library.json")
    private val audioManager by lazy { context.getSystemService(AudioManager::class.java) }

    private val _state = MutableStateFlow(MusicPlayerUiState())
    val state: StateFlow<MusicPlayerUiState> = _state.asStateFlow()

    private val _prefillLinkUrl = MutableStateFlow<String?>(null)
    val prefillLinkUrl: StateFlow<String?> = _prefillLinkUrl.asStateFlow()

    @Volatile
    private var playbackHost: MusicPlaybackHost? = null

    @Volatile
    private var pendingTrackToPlay: MusicTrack? = null

    private var suggestionJob: Job? = null
    private var searchJob: Job? = null
    private var homeJob: Job? = null
    private var linkJob: Job? = null
    private var saveLinkJob: Job? = null
    private var openSavedLinkJob: Job? = null
    private var undoDismissJob: Job? = null
    private var radioJob: Job? = null
    private var lyricsJob: Job? = null

    fun setPrefillLinkUrl(url: String) {
        val clean = MusicUrlParser.extractFirstUrl(url)
        if (clean.isNotBlank()) _prefillLinkUrl.value = clean
    }

    fun consumePrefillLinkUrl() {
        _prefillLinkUrl.value = null
    }

    private var cachedArtVideoId: String = ""
    private var cachedArtBytes: ByteArray? = null
    private var cachedAccentArgb: Long = 0xFFEDE0C4
    private var serialQueueBackup: List<MusicTrack> = emptyList()

    init {
        loadPersistedLibrary()
        // Silently pre-warm YouTube visitorData so the very first track tap starts ~400ms faster
        scope.launch { runCatching { YtMusicClient.getVisitorData() } }
    }

    /**
     * Silently pre-resolves a track's direct/HLS audio stream URL into [YtMusicClient]'s in-memory
     * cache so tapping Play (e.g. right after Song & Gojol Finder detects a match) starts instantly.
     */
    fun prewarmTrackStream(videoId: String) {
        if (videoId.isBlank() || videoId.startsWith("pending:") || videoId.startsWith("local:")) return
        val quality = _state.value.qualityPref
        scope.launch {
            runCatching {
                YtMusicClient.resolveAudioStream(
                    context = context,
                    videoId = videoId,
                    qualityPref = quality,
                    forceRefresh = false
                )
            }
        }
    }

    fun isSessionActive(): Boolean = _state.value.currentTrack != null

    fun attachPlaybackHost(host: MusicPlaybackHost) {
        playbackHost = host
        val pending = pendingTrackToPlay
        if (pending != null) {
            pendingTrackToPlay = null
            host.playTrack(pending)
        }
    }

    fun detachPlaybackHost(host: MusicPlaybackHost) {
        if (playbackHost === host) {
            playbackHost = null
        }
    }

    fun ensureDiscoverLoaded() {
        val cur = _state.value
        if (cur.isLoadingHome || cur.quickTracks.isNotEmpty() || cur.homeShelves.isNotEmpty()) return
        loadDiscoverCategory(cur.activeCategoryId, alsoRefreshShelves = true)
    }

    fun refreshDiscover() {
        loadDiscoverCategory(_state.value.activeCategoryId, alsoRefreshShelves = true)
    }

    fun loadDiscoverCategory(categoryId: String, alsoRefreshShelves: Boolean = false) {
        val preset = MusicFormatUtils.defaultCategories.firstOrNull { it.id == categoryId }
            ?: MusicFormatUtils.defaultCategories.first()
        _state.update {
            it.copy(
                activeCategoryId = preset.id,
                isLoadingHome = true,
                homeError = null,
                openedPlaylistTitle = null,
                openedPlaylistBrowseId = null,
                openedPlaylistTracks = emptyList()
            )
        }
        homeJob?.cancel()
        homeJob = scope.launch {
            val tracksJob = async { YtMusicClient.searchCombined(preset.query, preset.filter) }
            val catPlJob = async { YtMusicClient.search(preset.playlistQuery, MusicSearchFilter.PLAYLISTS) }
            val shelvesJob = if (alsoRefreshShelves || _state.value.homeShelves.isEmpty()) {
                async { YtMusicClient.getCuratedDiscoverShelves() }
            } else null

            val quickRes = tracksJob.await()
            val catPlRes = catPlJob.await()
            val shelvesRes = shelvesJob?.await()

            val tracks = quickRes.getOrNull()?.tracks.orEmpty()
            val catPlaylists = (catPlRes.getOrNull()?.playlists.orEmpty() + quickRes.getOrNull()?.playlists.orEmpty())
                .distinctBy { it.browseId }
            val shelves = shelvesRes?.getOrNull() ?: _state.value.homeShelves
            val err = if (tracks.isEmpty() && catPlaylists.isEmpty() && shelves.isEmpty()) {
                quickRes.exceptionOrNull()?.message ?: shelvesRes?.exceptionOrNull()?.message
                    ?: "Check internet connection and tap refresh"
            } else null

            _state.update {
                it.copy(
                    quickTracks = if (tracks.isNotEmpty()) tracks else it.quickTracks,
                    categoryPlaylists = catPlaylists,
                    homeShelves = shelves,
                    isLoadingHome = false,
                    homeError = err
                )
            }
        }
    }

    fun openPlaylist(playlist: MusicPlaylistCard) {
        _state.update {
            it.copy(
                openedPlaylistTitle = playlist.title,
                openedPlaylistBrowseId = playlist.browseId,
                openedPlaylistTracks = emptyList(),
                isLoadingPlaylist = true
            )
        }
        scope.launch {
            val res = YtMusicClient.getPlaylistDetails(playlist.browseId)
            res.onSuccess { details ->
                _state.update {
                    it.copy(
                        openedPlaylistTitle = details.title.ifBlank { playlist.title },
                        openedPlaylistTracks = details.tracks,
                        isLoadingPlaylist = false
                    )
                }
            }.onFailure {
                _state.update { it.copy(isLoadingPlaylist = false) }
            }
        }
    }

    fun saveOpenedPlaylist() {
        val st = _state.value
        val title = st.openedPlaylistTitle ?: return
        val browseId = st.openedPlaylistBrowseId ?: return
        val listId = browseId.removePrefix("VL")
        val url = "https://music.youtube.com/playlist?list=$listId"
        val thumb = st.openedPlaylistTracks.firstOrNull()?.thumbnailUrl.orEmpty()
        upsertSavedPlaylist(
            SavedLinkPlaylist(
                id = browseId,
                title = title,
                sourceUrl = url,
                browseOrListId = browseId,
                thumbnailUrl = thumb,
                trackCount = st.openedPlaylistTracks.size,
                isPlaylist = true,
                platformLabel = "YT Music"
            )
        )
    }

    fun closeOpenedPlaylist() {
        _state.update {
            it.copy(
                openedPlaylistTitle = null,
                openedPlaylistBrowseId = null,
                openedPlaylistTracks = emptyList(),
                isLoadingPlaylist = false
            )
        }
    }

    fun updateLinkInput(input: String) {
        _state.update { it.copy(linkInput = input, linkImportError = null) }
    }

    fun importLinkUrl(rawUrl: String = _state.value.linkInput, autoPlay: Boolean = false) {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) {
            _state.update { it.copy(linkImportError = "Paste a YouTube playlist, song, gojol, or music link first") }
            return
        }
        linkJob?.cancel()
        _state.update {
            it.copy(
                linkInput = trimmed,
                isImportingLink = true,
                importedLinkResult = null,
                linkImportError = null
            )
        }
        linkJob = scope.launch {
            val res = YtMusicClient.resolveFromSharedLink(trimmed)
            res.onSuccess { imported ->
                _state.update {
                    it.copy(
                        isImportingLink = false,
                        importedLinkResult = imported,
                        linkImportError = null
                    )
                }
                if (autoPlay && imported.tracks.isNotEmpty()) {
                    val startTrack = imported.startVideoId?.let { sid ->
                        imported.tracks.firstOrNull { it.videoId == sid }
                    } ?: imported.tracks.first()
                    playTrack(startTrack, imported.tracks)
                }
            }.onFailure { err ->
                crashLogger.logError("OnlineMusic", "Link import failed: ${err.message}", err)
                _state.update {
                    it.copy(
                        isImportingLink = false,
                        linkImportError = err.message ?: "Could not load audio from this link"
                    )
                }
            }
        }
    }

    fun saveImportedPlaylist() {
        val imported = _state.value.importedLinkResult ?: return
        upsertSavedPlaylist(buildSavedLinkEntry(imported))
    }

    fun updateSavedLinkInput(input: String) {
        _state.update { it.copy(savedLinkInput = input, saveLinkError = null) }
    }

    /**
     * Resolves any pasted single song/gojol OR playlist/mix link (YouTube, YT Music, Spotify,
     * Apple Music, Shadhin Music, etc.) and saves it permanently into the Saved Links Vault
     * with its real cover thumbnail, title, and Playlist-vs-Single classification.
     */
    fun saveLinkToVault(
        rawUrl: String = _state.value.savedLinkInput,
        onSaved: ((SavedLinkPlaylist) -> Unit)? = null
    ) {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) {
            _state.update { it.copy(saveLinkError = "Paste a song, gojol, or playlist link first") }
            return
        }
        saveLinkJob?.cancel()
        _state.update {
            it.copy(
                savedLinkInput = trimmed,
                isSavingLink = true,
                saveLinkError = null
            )
        }
        saveLinkJob = scope.launch {
            val res = YtMusicClient.resolveFromSharedLink(trimmed)
            res.onSuccess { imported ->
                val entry = buildSavedLinkEntry(imported)
                upsertSavedPlaylist(entry)
                _state.update {
                    it.copy(
                        savedLinkInput = "",
                        isSavingLink = false,
                        saveLinkError = null
                    )
                }
                if (onSaved != null) {
                    mainScope.launch { onSaved(entry) }
                }
            }.onFailure { err ->
                crashLogger.logError("OnlineMusic", "Save link to vault failed: ${err.message}", err)
                _state.update {
                    it.copy(
                        isSavingLink = false,
                        saveLinkError = err.message ?: "Could not read details from this link"
                    )
                }
            }
        }
    }

    /**
     * Opens a saved vault item directly:
     * - **Playlist / Mix (`isPlaylist == true`):** Opens its full track list inline inside the Saved tab
     *   (or starts playing immediately if [autoPlay] is true).
     * - **Single Song / Gojol (`isPlaylist == false`):** Resolves and plays that exact track immediately!
     */
    fun openSavedVaultItem(saved: SavedLinkPlaylist, autoPlay: Boolean = false) {
        openSavedLinkJob?.cancel()
        if (!saved.isPlaylist) {
            _state.update {
                it.copy(
                    loadingSavedLinkId = saved.id,
                    saveLinkError = null
                )
            }
            openSavedLinkJob = scope.launch {
                val res = YtMusicClient.resolveFromSharedLink(saved.sourceUrl)
                res.onSuccess { imported ->
                    val targetTrack = imported.startVideoId?.let { sid ->
                        imported.tracks.firstOrNull { it.videoId == sid }
                    } ?: imported.tracks.firstOrNull()
                    if (targetTrack != null) {
                        val refreshed = saved.copy(
                            title = targetTrack.title.ifBlank { saved.title },
                            thumbnailUrl = targetTrack.thumbnailUrl.ifBlank { saved.thumbnailUrl },
                            artist = targetTrack.artist.ifBlank { saved.artist },
                            durationText = targetTrack.durationText.ifBlank { saved.durationText },
                            trackCount = 1
                        )
                        updateExistingSavedMetadata(refreshed)
                        playTrack(targetTrack, listOf(targetTrack))
                    }
                    _state.update { it.copy(loadingSavedLinkId = null) }
                }.onFailure { err ->
                    crashLogger.logError("OnlineMusic", "Open saved single track failed: ${err.message}", err)
                    _state.update {
                        it.copy(
                            loadingSavedLinkId = null,
                            saveLinkError = err.message ?: "Could not load this song link"
                        )
                    }
                }
            }
            return
        }

        _state.update {
            it.copy(
                openedSavedLinkItem = saved,
                openedSavedLinkTracks = emptyList(),
                isLoadingSavedLink = true,
                openedSavedLinkError = null
            )
        }
        openSavedLinkJob = scope.launch {
            val res = YtMusicClient.resolveFromSharedLink(saved.sourceUrl)
            res.onSuccess { imported ->
                val leadThumb = imported.tracks.firstOrNull()?.thumbnailUrl.orEmpty()
                val refreshed = saved.copy(
                    title = imported.title.ifBlank { saved.title },
                    thumbnailUrl = leadThumb.ifBlank { saved.thumbnailUrl },
                    trackCount = imported.tracks.size.coerceAtLeast(saved.trackCount)
                )
                updateExistingSavedMetadata(refreshed)
                _state.update {
                    it.copy(
                        openedSavedLinkItem = refreshed,
                        openedSavedLinkTracks = imported.tracks,
                        isLoadingSavedLink = false,
                        openedSavedLinkError = null
                    )
                }
                if (autoPlay && imported.tracks.isNotEmpty()) {
                    val startTrack = imported.startVideoId?.let { sid ->
                        imported.tracks.firstOrNull { it.videoId == sid }
                    } ?: imported.tracks.first()
                    playTrack(startTrack, imported.tracks)
                }
            }.onFailure { err ->
                crashLogger.logError("OnlineMusic", "Open saved playlist failed: ${err.message}", err)
                _state.update {
                    it.copy(
                        isLoadingSavedLink = false,
                        openedSavedLinkError = err.message ?: "Could not load tracks from this playlist"
                    )
                }
            }
        }
    }

    fun closeOpenedSavedLink() {
        openSavedLinkJob?.cancel()
        _state.update {
            it.copy(
                openedSavedLinkItem = null,
                openedSavedLinkTracks = emptyList(),
                isLoadingSavedLink = false,
                openedSavedLinkError = null
            )
        }
    }

    fun openSavedPlaylist(saved: SavedLinkPlaylist, autoPlay: Boolean = false) {
        importLinkUrl(saved.sourceUrl, autoPlay = autoPlay)
    }

    fun removeSavedPlaylist(id: String) {
        deleteSavedLinkWithUndo(id)
    }

    fun deleteSavedLinkWithUndo(id: String) {
        val current = _state.value.savedLinkPlaylists
        val (remaining, removed) = removeSavedLinkAtId(current, id)
        if (removed == null) return
        _state.update { st ->
            st.copy(
                savedLinkPlaylists = remaining,
                openedSavedLinkItem = if (st.openedSavedLinkItem?.id == id) null else st.openedSavedLinkItem,
                openedSavedLinkTracks = if (st.openedSavedLinkItem?.id == id) emptyList() else st.openedSavedLinkTracks
            )
        }
        persistLibraryAsync()
        showUndoBanner(
            MusicDeletedUndoSnapshot(
                scope = MusicUndoScope.SAVED_LINKS,
                deletedSavedLinks = listOf(removed),
                isBulkClear = false
            )
        )
    }

    private fun updateExistingSavedMetadata(updatedEntry: SavedLinkPlaylist) {
        _state.update { st ->
            val idx = st.savedLinkPlaylists.indexOfFirst { it.id == updatedEntry.id }
            if (idx < 0) return@update st
            val mutable = st.savedLinkPlaylists.toMutableList()
            mutable[idx] = updatedEntry
            st.copy(savedLinkPlaylists = mutable)
        }
        persistLibraryAsync()
    }

    private fun upsertSavedPlaylist(entry: SavedLinkPlaylist) {
        _state.update { st ->
            val updated = listOf(entry) + st.savedLinkPlaylists
                .filterNot { it.id == entry.id || it.sourceUrl.equals(entry.sourceUrl, ignoreCase = true) }
                .take(99)
            st.copy(savedLinkPlaylists = updated)
        }
        persistLibraryAsync()
    }

    fun playShuffled(tracks: List<MusicTrack>) {
        val serial = tracks.distinctBy { it.videoId }
        if (serial.isEmpty()) return
        serialQueueBackup = serial
        val shuffled = serial.shuffled()
        startPlaybackInternal(
            queue = shuffled,
            index = 0,
            fetchAutoRadio = shuffled.size <= 1,
            shuffleEnabledOverride = true
        )
    }

    fun updateSearchQuery(query: String) {
        _state.update { it.copy(searchQuery = query) }
        suggestionJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            _state.update { it.copy(suggestions = emptyList()) }
            return
        }
        suggestionJob = scope.launch {
            delay(240L)
            val sug = YtMusicClient.getSearchSuggestions(trimmed)
            if (_state.value.searchQuery.trim() == trimmed) {
                _state.update { it.copy(suggestions = sug) }
            }
        }
    }

    fun setSearchFilter(filter: MusicSearchFilter) {
        _state.update { it.copy(searchFilter = filter) }
        if (_state.value.searchQuery.isNotBlank()) {
            performSearch(_state.value.searchQuery, filter)
        }
    }

    fun performSearch(rawQuery: String = _state.value.searchQuery, filter: MusicSearchFilter = _state.value.searchFilter) {
        val q = rawQuery.trim()
        if (q.isBlank()) return
        suggestionJob?.cancel()
        searchJob?.cancel()

        recordSearchHistory(q)
        _state.update {
            it.copy(
                searchQuery = q,
                searchFilter = filter,
                suggestions = emptyList(),
                isSearching = true,
                searchError = null
            )
        }
        searchJob = scope.launch {
            val res = YtMusicClient.searchCombined(q, filter)
            res.onSuccess { data ->
                _state.update {
                    it.copy(
                        searchTracks = data.tracks,
                        searchPlaylists = data.playlists,
                        isSearching = false,
                        searchError = if (data.tracks.isEmpty() && data.playlists.isEmpty()) "No matching songs or audio found" else null
                    )
                }
            }.onFailure { err ->
                crashLogger.logError("OnlineMusic", "Search failed: ${err.message}", err)
                _state.update {
                    it.copy(
                        isSearching = false,
                        searchError = "Search failed: ${err.message ?: "Check internet"}"
                    )
                }
            }
        }
    }

    fun clearSearchHistory() {
        _state.update { it.copy(searchHistory = emptyList()) }
        persistLibraryAsync()
    }

    fun playTrack(track: MusicTrack, contextQueue: List<MusicTrack> = emptyList()) {
        val (queue, idx) = MusicQueueNavigator.buildSerialQueue(
            track = track,
            contextQueue = contextQueue,
            existingQueue = _state.value.queue
        )
        serialQueueBackup = queue
        startPlaybackInternal(
            queue = queue,
            index = idx,
            fetchAutoRadio = contextQueue.size <= 1,
            shuffleEnabledOverride = false
        )
    }

    fun playFromQueueIndex(index: Int) {
        val queue = _state.value.queue
        if (index !in queue.indices) return
        startPlaybackInternal(queue, index, fetchAutoRadio = false)
    }

    fun addToQueueNext(track: MusicTrack) {
        _state.update { st ->
            val list = st.queue.toMutableList()
            list.removeAll { it.videoId == track.videoId }
            val insertAt = if (st.currentIndex in list.indices) (st.currentIndex + 1).coerceAtMost(list.size) else list.size
            list.add(insertAt, track)
            if (serialQueueBackup.none { it.videoId == track.videoId }) {
                serialQueueBackup = serialQueueBackup + track
            }
            st.copy(queue = list)
        }
    }

    fun removeFromQueue(videoId: String) {
        _state.update { st ->
            val currentId = st.currentTrack?.videoId
            if (videoId == currentId) return@update st
            val updated = st.queue.filterNot { it.videoId == videoId }
            val newIdx = updated.indexOfFirst { it.videoId == currentId }
            serialQueueBackup = serialQueueBackup.filterNot { it.videoId == videoId }
            st.copy(queue = updated, currentIndex = newIdx)
        }
    }

    private fun startPlaybackInternal(
        queue: List<MusicTrack>,
        index: Int,
        fetchAutoRadio: Boolean,
        shuffleEnabledOverride: Boolean? = null
    ) {
        val track = queue.getOrNull(index) ?: return
        if (!track.isLocalMedia) {
            recordRecentlyPlayed(track)
        }
        val loadingLabel = when {
            track.isVideoAudioOnly -> "Video → Audio • Local"
            track.isLocalMedia -> "Local Audio • Device"
            else -> "Loading stream..."
        }
        _state.update {
            it.copy(
                queue = queue,
                currentIndex = index,
                currentTrack = track,
                shuffleEnabled = shuffleEnabledOverride ?: it.shuffleEnabled,
                isResolvingStream = !track.isLocalMedia,
                isBuffering = true,
                isPlaying = false,
                positionMs = 0L,
                durationMs = track.durationMs,
                bufferedPositionMs = 0L,
                playbackError = null,
                streamInfoLabel = loadingLabel,
                lyrics = null,
                isLoadingLyrics = false
            )
        }
        if (!track.isLocalMedia) {
            loadLyricsForTrack(track)
        } else {
            lyricsJob?.cancel()
            radioJob?.cancel()
        }
        publishIslandActivityIfNoExternal(track = track, isPlaying = false, posMs = 0L, durMs = track.durationMs)

        val host = playbackHost
        if (host != null) {
            mainScope.launch { host.playTrack(track) }
        } else {
            pendingTrackToPlay = track
            startPlaybackService()
        }

        if (!track.isLocalMedia && fetchAutoRadio && _state.value.autoRadioEnabled) {
            replenishAutoRadio(track.videoId)
        }

        // Proactively warm-resolve the next track (both pending external tracks & stream URL) so Next is instant
        val nextTrack = queue.getOrNull(index + 1)
        if (nextTrack != null && !nextTrack.isLocalMedia) {
            scope.launch {
                runCatching {
                    val readyNext = if (nextTrack.isPendingResolve) {
                        val resolved = YtMusicClient.resolvePlayableTrack(nextTrack)
                        if (!resolved.isPendingResolve) {
                            onPendingTrackResolved(nextTrack.videoId, resolved)
                        }
                        resolved
                    } else {
                        nextTrack
                    }
                    if (!readyNext.isPendingResolve) {
                        YtMusicClient.resolveAudioStream(
                            context = context,
                            videoId = readyNext.videoId,
                            qualityPref = _state.value.qualityPref,
                            forceRefresh = false
                        )
                    }
                }
            }
        }
    }

    /**
     * Called immediately when a local audio or video-as-audio file is launched headlessly
     * via Android's "Open with → Dynamic Island" chooser.
     */
    internal fun onLocalMediaPlaybackStarted(track: MusicTrack, artwork: Bitmap? = null) {
        pendingTrackToPlay = null
        radioJob?.cancel()
        lyricsJob?.cancel()
        serialQueueBackup = listOf(track)
        applyLocalArtworkCache(track.videoId, artwork)

        val label = if (track.isVideoAudioOnly) "Video → Audio • Dynamic Island" else "Local Audio • Dynamic Island"
        _state.update {
            it.copy(
                queue = listOf(track),
                currentIndex = 0,
                currentTrack = track,
                shuffleEnabled = false,
                isResolvingStream = false,
                isBuffering = true,
                isPlaying = false,
                positionMs = 0L,
                durationMs = track.durationMs,
                bufferedPositionMs = 0L,
                playbackError = null,
                streamInfoLabel = label,
                lyrics = null,
                isLoadingLyrics = false
            )
        }
        publishIslandActivityIfNoExternal(track = track, isPlaying = false, posMs = 0L, durMs = track.durationMs)
    }

    /**
     * Enriches the active local audio/video track once ID3 tags, video thumbnail frame,
     * or ExoPlayer audio codec details finish loading asynchronously.
     */
    internal fun onLocalTrackMetadataUpdated(
        track: MusicTrack,
        artwork: Bitmap? = null,
        formatLabel: String? = null
    ) {
        if (artwork != null) {
            applyLocalArtworkCache(track.videoId, artwork)
        }
        serialQueueBackup = serialQueueBackup.map { if (it.videoId == track.videoId) track else it }
        _state.update { st ->
            if (st.currentTrack?.videoId != track.videoId) return@update st
            val mergedDur = track.durationMs.coerceAtLeast(st.durationMs)
            st.copy(
                currentTrack = track.copy(durationMs = mergedDur),
                queue = st.queue.map { if (it.videoId == track.videoId) track.copy(durationMs = mergedDur) else it },
                durationMs = mergedDur,
                streamInfoLabel = formatLabel?.takeIf { it.isNotBlank() } ?: st.streamInfoLabel
            )
        }
        val st = _state.value
        val cur = st.currentTrack
        if (cur != null && cur.videoId == track.videoId) {
            publishIslandActivityIfNoExternal(cur, st.isPlaying, st.positionMs, st.durationMs)
        }
    }

    private fun applyLocalArtworkCache(trackId: String, artwork: Bitmap?) {
        if (artwork == null) {
            if (cachedArtVideoId != trackId) {
                cachedArtVideoId = trackId
                cachedArtBytes = null
                cachedAccentArgb = 0xFFEDE0C4
            }
            return
        }
        cachedArtVideoId = trackId
        cachedArtBytes = Formatters.bitmapToCompressedBytes(artwork, maxDimensionPx = 192)
        val paletteRgb = runCatching {
            val p = Palette.from(artwork).generate()
            p.getVibrantColor(p.getMutedColor(0xFFEDE0C4.toInt()))
        }.getOrDefault(0xFFEDE0C4.toInt())
        cachedAccentArgb = (0xFF000000L or (paletteRgb.toLong() and 0x00FFFFFFL))
    }

    internal fun onPendingTrackResolved(pendingVideoId: String, resolved: MusicTrack) {
        if (pendingVideoId == resolved.videoId) return
        serialQueueBackup = serialQueueBackup.map { if (it.videoId == pendingVideoId) resolved else it }
        _state.update { st ->
            val updatedQueue = st.queue.map { if (it.videoId == pendingVideoId) resolved else it }
            val updatedCurrent = if (st.currentTrack?.videoId == pendingVideoId) resolved else st.currentTrack
            val updatedImport = st.importedLinkResult?.let { imp ->
                imp.copy(
                    tracks = imp.tracks.map { if (it.videoId == pendingVideoId) resolved else it },
                    startVideoId = if (imp.startVideoId == pendingVideoId) resolved.videoId else imp.startVideoId
                )
            }
            val updatedOpenedSaved = st.openedSavedLinkTracks.map { if (it.videoId == pendingVideoId) resolved else it }
            st.copy(
                queue = updatedQueue,
                currentTrack = updatedCurrent,
                importedLinkResult = updatedImport,
                openedSavedLinkTracks = updatedOpenedSaved
            )
        }
        if (_state.value.currentTrack?.videoId == resolved.videoId) {
            loadLyricsForTrack(resolved)
        }
    }

    private fun startPlaybackService() {
        val intent = Intent(context, OnlineMusicPlaybackService::class.java).apply {
            action = OnlineMusicPlaybackService.ACTION_START
        }
        runCatching {
            ContextCompat.startForegroundService(context, intent)
        }.onFailure { err ->
            crashLogger.logError("OnlineMusic", "startForegroundService failed: ${err.message}", err)
            runCatching { context.startService(intent) }
        }
    }

    private fun replenishAutoRadio(seedVideoId: String) {
        radioJob?.cancel()
        radioJob = scope.launch {
            YtMusicClient.getRadioQueue(seedVideoId).onSuccess { radioTracks ->
                if (radioTracks.isEmpty()) return@onSuccess
                _state.update { st ->
                    val existingIds = st.queue.mapTo(HashSet()) { it.videoId }
                    val extras = radioTracks.filter { it.videoId !in existingIds }.take(25)
                    if (extras.isEmpty()) {
                        st
                    } else {
                        val backupIds = serialQueueBackup.mapTo(HashSet()) { it.videoId }
                        serialQueueBackup = serialQueueBackup + extras.filter { it.videoId !in backupIds }
                        st.copy(queue = st.queue + extras)
                    }
                }
            }
        }
    }

    private fun loadLyricsForTrack(track: MusicTrack) {
        lyricsJob?.cancel()
        _state.update { it.copy(isLoadingLyrics = true, lyrics = null) }
        lyricsJob = scope.launch {
            val payload = YtMusicClient.fetchLyrics(track.title, track.artist, track.durationMs)
            if (_state.value.currentTrack?.videoId == track.videoId) {
                _state.update { it.copy(lyrics = payload, isLoadingLyrics = false) }
            }
        }
    }

    fun togglePlayPause() {
        val host = playbackHost
        val cur = _state.value.currentTrack
        if (host != null) {
            mainScope.launch { host.togglePlayPause() }
        } else if (cur != null) {
            pendingTrackToPlay = cur
            startPlaybackService()
        }
    }

    fun play() {
        val host = playbackHost
        val cur = _state.value.currentTrack
        if (host != null) {
            mainScope.launch { host.play() }
        } else if (cur != null) {
            pendingTrackToPlay = cur
            startPlaybackService()
        }
    }

    fun pause() {
        playbackHost?.let { host ->
            mainScope.launch { host.pause() }
        }
    }

    fun seekTo(positionMs: Long) {
        val clamped = positionMs.coerceAtLeast(0L)
        _state.update { it.copy(positionMs = clamped) }
        playbackHost?.let { host ->
            mainScope.launch { host.seekTo(clamped) }
        }
    }

    fun skipNext(autoAdvanced: Boolean = false) {
        val st = _state.value
        val queue = st.queue
        if (queue.isEmpty()) return

        val nextIdx = MusicQueueNavigator.computeNextIndex(
            currentIndex = st.currentIndex,
            queueSize = queue.size,
            repeatMode = st.repeatMode,
            autoAdvanced = autoAdvanced
        )

        if (nextIdx in queue.indices) {
            // Keep exact playlist/queue serial order without injecting random radio tracks mid-playlist!
            startPlaybackInternal(queue, nextIdx, fetchAutoRadio = false)
        } else if (st.autoRadioEnabled && st.currentTrack != null && !st.currentTrack.isLocalMedia) {
            // Fetch more radio songs, append strictly at the end, and advance sequentially
            val seed = st.currentTrack.videoId
            scope.launch {
                val radio = YtMusicClient.getRadioQueue(seed).getOrDefault(emptyList())
                val existingIds = _state.value.queue.mapTo(HashSet()) { it.videoId }
                val fresh = radio.filter { it.videoId !in existingIds }
                if (fresh.isNotEmpty()) {
                    val curQueue = _state.value.queue
                    val updated = curQueue + fresh
                    val backupIds = serialQueueBackup.mapTo(HashSet()) { it.videoId }
                    serialQueueBackup = serialQueueBackup + fresh.filter { it.videoId !in backupIds }
                    startPlaybackInternal(updated, curQueue.size, fetchAutoRadio = false)
                }
            }
        } else if (autoAdvanced && st.currentTrack?.isLocalMedia == true) {
            // Local audio/video reached the end with Repeat Off — cleanly reset & clear collapsed pill
            _state.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    isResolvingStream = false,
                    positionMs = 0L
                )
            }
            removeOwnIslandActivityIfOwned()
            coordinator.markNowPlayingPausedIfActive()
        }
    }

    fun skipPrevious() {
        val st = _state.value
        val queue = st.queue
        if (queue.isEmpty()) return
        val prevIdx = MusicQueueNavigator.computePreviousIndex(
            currentIndex = st.currentIndex,
            queueSize = queue.size,
            repeatMode = st.repeatMode
        )
        if (prevIdx == st.currentIndex) {
            seekTo(0L)
            return
        }
        if (prevIdx in queue.indices) {
            startPlaybackInternal(queue, prevIdx, fetchAutoRadio = false)
        }
    }

    fun stopAndDismiss() {
        pendingTrackToPlay = null
        playbackHost?.let { host ->
            mainScope.launch { host.stopPlayback() }
        }
        _state.update {
            it.copy(
                isPlaying = false,
                isBuffering = false,
                isResolvingStream = false,
                positionMs = 0L,
                playbackError = null
            )
        }
        removeOwnIslandActivityIfOwned()
    }

    fun toggleShuffle() {
        _state.update { st ->
            val enabling = !st.shuffleEnabled
            if (enabling) {
                if (serialQueueBackup.isEmpty() || !st.shuffleEnabled) {
                    serialQueueBackup = st.queue
                }
                val (shuffledQueue, newIdx) = MusicQueueNavigator.buildShuffledQueueKeepingCurrent(
                    queue = st.queue,
                    currentIndex = st.currentIndex
                )
                st.copy(
                    shuffleEnabled = true,
                    queue = shuffledQueue,
                    currentIndex = newIdx
                )
            } else {
                val (restoredQueue, newIdx) = MusicQueueNavigator.restoreSerialQueue(
                    serialBackup = serialQueueBackup,
                    activeQueue = st.queue,
                    currentVideoId = st.currentTrack?.videoId
                )
                st.copy(
                    shuffleEnabled = false,
                    queue = restoredQueue,
                    currentIndex = newIdx
                )
            }
        }
        val st = _state.value
        st.currentTrack?.let { tr ->
            publishIslandActivityIfNoExternal(tr, st.isPlaying, st.positionMs, st.durationMs)
        }
    }

    fun cycleRepeatMode() {
        _state.update { it.copy(repeatMode = it.repeatMode.next()) }
        val st = _state.value
        st.currentTrack?.let { tr ->
            publishIslandActivityIfNoExternal(tr, st.isPlaying, st.positionMs, st.durationMs)
        }
    }

    fun setAutoRadioEnabled(enabled: Boolean) {
        _state.update { it.copy(autoRadioEnabled = enabled) }
        persistLibraryAsync()
    }

    fun setQualityPref(pref: MusicQualityPref) {
        _state.update { it.copy(qualityPref = pref) }
        persistLibraryAsync()
    }

    fun toggleFavorite(track: MusicTrack) {
        _state.update { st ->
            val exists = st.favorites.any { it.videoId == track.videoId }
            val updated = if (exists) {
                st.favorites.filterNot { it.videoId == track.videoId }
            } else {
                listOf(track) + st.favorites.take(199)
            }
            st.copy(favorites = updated)
        }
        persistLibraryAsync()
    }

    fun isFavorite(videoId: String): Boolean = _state.value.favorites.any { it.videoId == videoId }

    fun deleteFavoriteWithUndo(videoId: String) {
        val current = _state.value.favorites
        val (remaining, removed) = removeTrackAtVideoId(current, videoId)
        if (removed == null) return
        _state.update { it.copy(favorites = remaining) }
        persistLibraryAsync()
        showUndoBanner(
            MusicDeletedUndoSnapshot(
                scope = MusicUndoScope.FAVORITES,
                deletedTracks = listOf(removed),
                isBulkClear = false
            )
        )
    }

    fun deleteRecentlyPlayedWithUndo(videoId: String) {
        val current = _state.value.recentlyPlayed
        val (remaining, removed) = removeTrackAtVideoId(current, videoId)
        if (removed == null) return
        _state.update { it.copy(recentlyPlayed = remaining) }
        persistLibraryAsync()
        showUndoBanner(
            MusicDeletedUndoSnapshot(
                scope = MusicUndoScope.RECENTLY_PLAYED,
                deletedTracks = listOf(removed),
                isBulkClear = false
            )
        )
    }

    fun clearRecentHistory() {
        val current = _state.value.recentlyPlayed
        if (current.isEmpty()) return
        val indexed = current.mapIndexed { idx, track -> idx to track }
        _state.update { it.copy(recentlyPlayed = emptyList()) }
        persistLibraryAsync()
        showUndoBanner(
            MusicDeletedUndoSnapshot(
                scope = MusicUndoScope.RECENTLY_PLAYED,
                deletedTracks = indexed,
                isBulkClear = true
            )
        )
    }

    fun restorePendingUndoDelete() {
        val snap = _state.value.pendingUndoDelete ?: return
        undoDismissJob?.cancel()
        _state.update { st ->
            when (snap.scope) {
                MusicUndoScope.RECENTLY_PLAYED -> st.copy(
                    recentlyPlayed = restoreIndexedTracks(st.recentlyPlayed, snap.deletedTracks, maxCap = 50),
                    pendingUndoDelete = null
                )
                MusicUndoScope.FAVORITES -> st.copy(
                    favorites = restoreIndexedTracks(st.favorites, snap.deletedTracks, maxCap = 200),
                    pendingUndoDelete = null
                )
                MusicUndoScope.SAVED_LINKS -> st.copy(
                    savedLinkPlaylists = restoreIndexedSavedLinks(st.savedLinkPlaylists, snap.deletedSavedLinks, maxCap = 100),
                    pendingUndoDelete = null
                )
            }
        }
        persistLibraryAsync()
    }

    fun dismissPendingUndoDelete() {
        undoDismissJob?.cancel()
        _state.update { it.copy(pendingUndoDelete = null) }
    }

    private fun showUndoBanner(snapshot: MusicDeletedUndoSnapshot) {
        undoDismissJob?.cancel()
        val nonce = System.nanoTime()
        _state.update { it.copy(pendingUndoDelete = snapshot, undoBannerNonce = nonce) }
        undoDismissJob = scope.launch {
            delay(UNDO_BANNER_DURATION_MS)
            _state.update { st ->
                if (st.undoBannerNonce == nonce) st.copy(pendingUndoDelete = null) else st
            }
        }
    }

    fun downloadTrackAsMp3(track: MusicTrack) {
        if (track.isLocalMedia) return
        if (track.isPendingResolve) {
            scope.launch {
                val resolved = runCatching { YtMusicClient.resolvePlayableTrack(track) }.getOrNull()
                if (resolved != null && !resolved.isPendingResolve) {
                    onPendingTrackResolved(track.videoId, resolved)
                    enqueueMp3Download(resolved)
                }
            }
            return
        }
        enqueueMp3Download(track)
    }

    private fun enqueueMp3Download(track: MusicTrack) {
        val url = "https://www.youtube.com/watch?v=${track.videoId}"
        downloadManager.enqueueDownload(
            rawUrl = url,
            category = DownloadMediaCategory.AUDIO,
            videoQuality = VideoQualityPreset.P720,
            audioFormat = AudioFormatPreset.MP3_BEST,
            isPlaylist = false,
            useCookies = false,
            titleOverride = track.title,
            thumbnailUrlOverride = track.thumbnailUrl.ifBlank {
                MusicFormatUtils.upgradeThumbnailUrl("", track.videoId)
            }
        )
    }

    // ---- Callbacks invoked by OnlineMusicPlaybackService ----

    internal fun onServiceStreamResolved(track: MusicTrack, resolution: StreamResolution) {
        val codec = when {
            resolution.mimeType.contains("webm", true) -> "OPUS"
            resolution.mimeType.contains("mp4", true) -> "AAC"
            resolution.mimeType.contains("mpegURL", true) -> "HLS"
            else -> "AUDIO"
        }
        val effectiveDur = resolution.durationMs.takeIf { it > 0L } ?: track.durationMs
        _state.update { st ->
            if (st.currentTrack?.videoId != track.videoId) return@update st
            st.copy(
                isResolvingStream = false,
                durationMs = effectiveDur.coerceAtLeast(st.durationMs),
                streamInfoLabel = "${resolution.bitrateKbps} kbps • $codec • ${resolution.clientUsed}",
                playbackError = null
            )
        }
    }

    internal fun onServicePlaybackState(
        isPlaying: Boolean,
        isBuffering: Boolean,
        positionMs: Long,
        durationMs: Long,
        bufferedPositionMs: Long
    ) {
        val track = _state.value.currentTrack
        val effectiveDur = if (durationMs > 0L) durationMs else _state.value.durationMs
        _state.update {
            it.copy(
                isPlaying = isPlaying,
                isBuffering = isBuffering,
                isResolvingStream = if (isPlaying) false else it.isResolvingStream,
                positionMs = positionMs.coerceAtLeast(0L),
                durationMs = effectiveDur,
                bufferedPositionMs = bufferedPositionMs.coerceAtLeast(0L),
                playbackError = if (isPlaying) null else it.playbackError
            )
        }
        if (track != null) {
            publishIslandActivityIfNoExternal(track, isPlaying, positionMs, effectiveDur)
        }
    }

    internal fun onServiceError(message: String) {
        crashLogger.logError("OnlineMusic", message)
        _state.update {
            it.copy(
                isPlaying = false,
                isBuffering = false,
                isResolvingStream = false,
                playbackError = message
            )
        }
        removeOwnIslandActivityIfOwned()
        coordinator.markNowPlayingPausedIfActive()
    }

    internal fun onServiceTrackEnded() {
        skipNext(autoAdvanced = true)
    }

    internal fun onServiceStopped() {
        _state.update {
            it.copy(
                isPlaying = false,
                isBuffering = false,
                isResolvingStream = false
            )
        }
        removeOwnIslandActivityIfOwned()
        coordinator.markNowPlayingPausedIfActive()
    }

    /**
     * Updates the Dynamic Island MediaActivity ONLY when no external player (Spotify/YouTube/MX Player)
     * owns it. When NotificationListener IS enabled, MediaSessionMonitor ALSO tracks our real MediaSession
     * and smoothly switches back to any external player as soon as the user plays one.
     */
    private fun publishIslandActivityIfNoExternal(
        track: MusicTrack,
        isPlaying: Boolean,
        posMs: Long,
        durMs: Long
    ) {
        val currentMedia = coordinator.uiState.value.allActivities
            .filterIsInstance<LiveActivityItem.MediaActivity>()
            .firstOrNull()
        if (!isPlaying && currentMedia != null && currentMedia.packageName != context.packageName && currentMedia.isPlaying) {
            return
        }

        val maxVol = audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15
        val curVol = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 7
        val st = _state.value
        val isTransitioning = st.isBuffering || st.isResolvingStream
        val appLabel = when {
            track.isVideoAudioOnly -> "Video Audio"
            track.isLocalMedia -> "Local Audio"
            else -> "Island Music"
        }
        val fallbackArtist = when {
            track.isVideoAudioOnly -> "Video → Audio"
            track.isLocalMedia -> "Device Audio"
            else -> "Online Music"
        }

        if (cachedArtVideoId != track.videoId && track.thumbnailUrl.isNotBlank()) {
            ArtworkCache.peek(track.thumbnailUrl)?.let { cachedBmp ->
                cachedArtVideoId = track.videoId
                cachedArtBytes = Formatters.bitmapToCompressedBytes(cachedBmp, maxDimensionPx = 192)
            }
        }

        val activitySnapshot = LiveActivityItem.MediaActivity(
            packageName = context.packageName,
            appName = appLabel,
            title = track.title,
            artist = track.artist.ifBlank { fallbackArtist },
            albumArtBytes = if (cachedArtVideoId == track.videoId) cachedArtBytes else null,
            isPlaying = isPlaying,
            positionMs = posMs.coerceAtLeast(0L),
            durationMs = durMs.coerceAtLeast(1L),
            accentColorArgb = cachedAccentArgb,
            shuffleEnabled = st.shuffleEnabled,
            repeatMode = st.repeatMode.ordinal,
            outputDeviceName = appLabel,
            volumeLevel = curVol,
            maxVolume = maxVol
        )

        // Always keep Now Playing tab populated (so Pause / Stop / Next never blanks out the screen!)
        coordinator.updateNowPlayingSnapshot(activitySnapshot)

        // Only keep the collapsed Dynamic Island music pill visible while playing or switching tracks
        // (or temporarily while the expanded media card is actively open).
        val inExpandedPlayer = coordinator.uiState.value.presentationMode ==
            com.island.dynamic.domain.model.IslandPresentationMode.EXPANDED_ACTIVITY
        if (!isPlaying && !isTransitioning && !inExpandedPlayer) {
            removeOwnIslandActivityIfOwned()
            return
        }

        if (cachedArtVideoId != track.videoId && track.thumbnailUrl.isNotBlank() && !track.isLocalMedia) {
            cachedArtVideoId = track.videoId
            cachedArtBytes = null
            scope.launch {
                val bmp: Bitmap? = ArtworkCache.loadBitmap(track.thumbnailUrl, maxSizePx = 256)
                if (bmp != null && _state.value.currentTrack?.videoId == track.videoId) {
                    cachedArtBytes = Formatters.bitmapToCompressedBytes(bmp, maxDimensionPx = 192)
                    val curSt = _state.value
                    val updatedArtActivity = LiveActivityItem.MediaActivity(
                        packageName = context.packageName,
                        appName = appLabel,
                        title = track.title,
                        artist = track.artist.ifBlank { fallbackArtist },
                        albumArtBytes = cachedArtBytes,
                        isPlaying = curSt.isPlaying,
                        positionMs = curSt.positionMs,
                        durationMs = curSt.durationMs.coerceAtLeast(1L),
                        accentColorArgb = cachedAccentArgb,
                        shuffleEnabled = curSt.shuffleEnabled,
                        repeatMode = curSt.repeatMode.ordinal,
                        outputDeviceName = appLabel,
                        volumeLevel = curVol,
                        maxVolume = maxVol
                    )
                    coordinator.updateNowPlayingSnapshot(updatedArtActivity)
                    val stillExpanded = coordinator.uiState.value.presentationMode ==
                        com.island.dynamic.domain.model.IslandPresentationMode.EXPANDED_ACTIVITY
                    val stillTransitioning = curSt.isBuffering || curSt.isResolvingStream
                    if (!curSt.isPlaying && !stillTransitioning && !stillExpanded) {
                        removeOwnIslandActivityIfOwned()
                        return@launch
                    }
                    coordinator.upsertLiveActivity(updatedArtActivity)
                }
            }
        }

        coordinator.upsertLiveActivity(activitySnapshot)
    }

    private fun removeOwnIslandActivityIfOwned() {
        val currentMedia = coordinator.uiState.value.allActivities
            .filterIsInstance<LiveActivityItem.MediaActivity>()
            .firstOrNull()
        if (currentMedia?.packageName == context.packageName) {
            coordinator.removeLiveActivity("media_active")
        }
    }

    private fun recordRecentlyPlayed(track: MusicTrack) {
        _state.update { st ->
            val updated = listOf(track) + st.recentlyPlayed.filterNot { it.videoId == track.videoId }.take(49)
            st.copy(recentlyPlayed = updated)
        }
        persistLibraryAsync()
    }

    private fun recordSearchHistory(query: String) {
        _state.update { st ->
            val updated = listOf(query) + st.searchHistory.filterNot { it.equals(query, ignoreCase = true) }.take(14)
            st.copy(searchHistory = updated)
        }
        persistLibraryAsync()
    }

    private fun loadPersistedLibrary() {
        scope.launch {
            if (!libraryFile.isFile) return@launch
            val saved = runCatching {
                json.decodeFromString<PersistedMusicLibrary>(libraryFile.readText())
            }.getOrNull() ?: return@launch
            _state.update {
                it.copy(
                    favorites = saved.favorites,
                    recentlyPlayed = saved.recentlyPlayed,
                    searchHistory = saved.searchHistory,
                    savedLinkPlaylists = saved.savedLinkPlaylists,
                    qualityPref = saved.qualityPref,
                    autoRadioEnabled = saved.autoRadioEnabled
                )
            }
        }
    }

    private fun persistLibraryAsync() {
        val snap = _state.value
        val payload = PersistedMusicLibrary(
            favorites = snap.favorites,
            recentlyPlayed = snap.recentlyPlayed,
            searchHistory = snap.searchHistory,
            savedLinkPlaylists = snap.savedLinkPlaylists,
            qualityPref = snap.qualityPref,
            autoRadioEnabled = snap.autoRadioEnabled
        )
        scope.launch {
            runCatching { libraryFile.writeText(json.encodeToString(payload)) }
        }
    }

    companion object {
        const val UNDO_BANNER_DURATION_MS = 7_000L

        internal fun buildSavedLinkEntry(imported: MusicLinkImportResult): SavedLinkPlaylist {
            val url = imported.sourceUrl.trim()
            val platform = MusicUrlParser.detectPlatformLabel(url)
            val spotifyEntity = MusicUrlParser.extractSpotifyEntity(url)
            val isPlaylist = when {
                MusicUrlParser.extractYoutubePlaylistId(url) != null -> true
                spotifyEntity != null -> spotifyEntity.first in setOf("playlist", "album", "artist", "show")
                MusicUrlParser.isLikelyPlaylistLink(url) -> true
                !MusicUrlParser.isYoutubeUrl(url) && imported.playlistId != null && imported.tracks.size > 1 -> true
                else -> false
            }
            val leadTrack = imported.startVideoId?.let { sid ->
                imported.tracks.firstOrNull { it.videoId == sid }
            } ?: imported.tracks.firstOrNull()
            val thumb = leadTrack?.thumbnailUrl.orEmpty()
                .ifBlank { imported.tracks.firstOrNull { it.thumbnailUrl.isNotBlank() }?.thumbnailUrl.orEmpty() }
            val id = when {
                isPlaylist && !imported.playlistId.isNullOrBlank() -> imported.playlistId
                !isPlaylist && !leadTrack?.videoId.isNullOrBlank() -> "single:${leadTrack!!.videoId}"
                else -> "link:${url.lowercase().hashCode().toUInt()}"
            }
            return SavedLinkPlaylist(
                id = id,
                title = (if (!isPlaylist && !leadTrack?.title.isNullOrBlank()) leadTrack!!.title else imported.title)
                    .ifBlank { "Saved $platform Link" },
                sourceUrl = url,
                browseOrListId = if (isPlaylist) imported.playlistId.orEmpty() else "",
                thumbnailUrl = thumb,
                trackCount = if (isPlaylist) imported.tracks.size else 1,
                isPlaylist = isPlaylist,
                artist = if (!isPlaylist) leadTrack?.artist.orEmpty() else "",
                platformLabel = platform,
                durationText = if (!isPlaylist) leadTrack?.durationText.orEmpty() else ""
            )
        }

        internal fun removeTrackAtVideoId(
            items: List<MusicTrack>,
            videoId: String
        ): Pair<List<MusicTrack>, Pair<Int, MusicTrack>?> {
            val idx = items.indexOfFirst { it.videoId == videoId }
            if (idx < 0) return items to null
            val removed = items[idx]
            val remaining = items.toMutableList().apply { removeAt(idx) }
            return remaining to (idx to removed)
        }

        internal fun restoreIndexedTracks(
            current: List<MusicTrack>,
            deleted: List<Pair<Int, MusicTrack>>,
            maxCap: Int = 100
        ): List<MusicTrack> {
            val out = current.toMutableList()
            deleted.sortedBy { it.first }.forEach { (origIdx, item) ->
                out.removeAll { it.videoId == item.videoId }
                out.add(origIdx.coerceIn(0, out.size), item)
            }
            return out.take(maxCap)
        }

        internal fun removeSavedLinkAtId(
            items: List<SavedLinkPlaylist>,
            id: String
        ): Pair<List<SavedLinkPlaylist>, Pair<Int, SavedLinkPlaylist>?> {
            val idx = items.indexOfFirst { it.id == id }
            if (idx < 0) return items to null
            val removed = items[idx]
            val remaining = items.toMutableList().apply { removeAt(idx) }
            return remaining to (idx to removed)
        }

        internal fun restoreIndexedSavedLinks(
            current: List<SavedLinkPlaylist>,
            deleted: List<Pair<Int, SavedLinkPlaylist>>,
            maxCap: Int = 100
        ): List<SavedLinkPlaylist> {
            val out = current.toMutableList()
            deleted.sortedBy { it.first }.forEach { (origIdx, item) ->
                out.removeAll { it.id == item.id }
                out.add(origIdx.coerceIn(0, out.size), item)
            }
            return out.take(maxCap)
        }
    }
}

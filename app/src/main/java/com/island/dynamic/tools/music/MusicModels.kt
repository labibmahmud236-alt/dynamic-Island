package com.island.dynamic.tools.music

import kotlinx.serialization.Serializable

enum class MusicSearchFilter(val label: String, val ytMusicParams: String?) {
    ALL("All", null),
    SONGS("Songs", "EgWKAQIIAWoKEAkQBRAKEAMQBA%3D%3D"),
    VIDEOS("Videos", "EgWKAQIQAWoKEAkQBRAKEAMQBA%3D%3D"),
    PLAYLISTS("Playlists", "EgeKAQQoAEABagoQAxAEEAoQCRAF")
}

@Serializable
enum class MusicQualityPref(val label: String, val maxBitrateKbps: Int) {
    AUTO_HIGH("High (Best)", 320),
    MEDIUM("Balanced (128k)", 135),
    DATA_SAVER("Data Saver (64k)", 72)
}

@Serializable
enum class MusicRepeatMode(val label: String) {
    OFF("Repeat Off"),
    ALL("Repeat All"),
    ONE("Repeat One");

    fun next(): MusicRepeatMode = when (this) {
        OFF -> ALL
        ALL -> ONE
        ONE -> OFF
    }
}

@Serializable
data class MusicTrack(
    val videoId: String,
    val title: String,
    val artist: String = "",
    val album: String = "",
    val durationText: String = "",
    val durationMs: Long = 0L,
    val thumbnailUrl: String = "",
    val sourceLabel: String = "Music",
    val resolveQuery: String = "",
    val localUri: String = "",
    val isVideoAudioOnly: Boolean = false
) {
    val isPendingResolve: Boolean
        get() = videoId.startsWith("pending:")

    val isLocalMedia: Boolean
        get() = localUri.isNotBlank() || videoId.startsWith("local:")
}

data class MusicPlaylistCard(
    val browseId: String,
    val title: String,
    val subtitle: String = "",
    val thumbnailUrl: String = ""
)

data class MusicShelf(
    val title: String,
    val tracks: List<MusicTrack> = emptyList(),
    val playlists: List<MusicPlaylistCard> = emptyList()
)

@Serializable
data class SavedLinkPlaylist(
    val id: String,
    val title: String,
    val sourceUrl: String,
    val browseOrListId: String = "",
    val thumbnailUrl: String = "",
    val trackCount: Int = 0,
    val savedAtMs: Long = System.currentTimeMillis(),
    val isPlaylist: Boolean = true,
    val artist: String = "",
    val platformLabel: String = "",
    val durationText: String = ""
)

enum class MusicUndoScope {
    RECENTLY_PLAYED,
    FAVORITES,
    SAVED_LINKS
}

data class MusicDeletedUndoSnapshot(
    val scope: MusicUndoScope,
    val deletedTracks: List<Pair<Int, MusicTrack>> = emptyList(),
    val deletedSavedLinks: List<Pair<Int, SavedLinkPlaylist>> = emptyList(),
    val isBulkClear: Boolean = false
) {
    val deletedCount: Int
        get() = if (scope == MusicUndoScope.SAVED_LINKS) deletedSavedLinks.size else deletedTracks.size

    val primaryTitle: String
        get() = when (scope) {
            MusicUndoScope.SAVED_LINKS -> deletedSavedLinks.firstOrNull()?.second?.title.orEmpty()
            else -> deletedTracks.firstOrNull()?.second?.title.orEmpty()
        }
}

data class MusicLinkImportResult(
    val title: String,
    val subtitle: String,
    val sourceUrl: String,
    val playlistId: String? = null,
    val tracks: List<MusicTrack> = emptyList(),
    val startVideoId: String? = null
)

data class LyricLine(
    val timeMs: Long,
    val text: String
)

data class LyricsPayload(
    val synced: List<LyricLine> = emptyList(),
    val plain: String = "",
    val source: String = "LRCLIB"
)

data class StreamResolution(
    val videoId: String,
    val audioUrl: String,
    val mimeType: String,
    val bitrateKbps: Int,
    val userAgent: String,
    val clientUsed: String,
    val durationMs: Long,
    val expiresAtMs: Long,
    val contentLength: Long = -1L,
    val isHls: Boolean = false
)

@Serializable
data class PersistedMusicLibrary(
    val favorites: List<MusicTrack> = emptyList(),
    val recentlyPlayed: List<MusicTrack> = emptyList(),
    val searchHistory: List<String> = emptyList(),
    val savedLinkPlaylists: List<SavedLinkPlaylist> = emptyList(),
    val qualityPref: MusicQualityPref = MusicQualityPref.AUTO_HIGH,
    val autoRadioEnabled: Boolean = true
)

data class MusicCategoryPreset(
    val id: String,
    val label: String,
    val query: String,
    val playlistQuery: String,
    val filter: MusicSearchFilter = MusicSearchFilter.SONGS
)

data class MusicPlayerUiState(
    // Playback
    val currentTrack: MusicTrack? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isResolvingStream: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val playbackError: String? = null,
    val streamInfoLabel: String = "",
    val shuffleEnabled: Boolean = false,
    val repeatMode: MusicRepeatMode = MusicRepeatMode.OFF,
    val autoRadioEnabled: Boolean = true,
    val qualityPref: MusicQualityPref = MusicQualityPref.AUTO_HIGH,
    // Queue
    val queue: List<MusicTrack> = emptyList(),
    val currentIndex: Int = -1,
    // Discover / Home
    val activeCategoryId: String = "trending",
    val quickTracks: List<MusicTrack> = emptyList(),
    val categoryPlaylists: List<MusicPlaylistCard> = emptyList(),
    val homeShelves: List<MusicShelf> = emptyList(),
    val isLoadingHome: Boolean = false,
    val homeError: String? = null,
    // Search
    val searchQuery: String = "",
    val searchFilter: MusicSearchFilter = MusicSearchFilter.ALL,
    val suggestions: List<String> = emptyList(),
    val searchTracks: List<MusicTrack> = emptyList(),
    val searchPlaylists: List<MusicPlaylistCard> = emptyList(),
    val isSearching: Boolean = false,
    val searchError: String? = null,
    // Opened playlist viewer
    val openedPlaylistTitle: String? = null,
    val openedPlaylistBrowseId: String? = null,
    val openedPlaylistTracks: List<MusicTrack> = emptyList(),
    val isLoadingPlaylist: Boolean = false,
    // Link / YouTube Playlist Import page
    val linkInput: String = "",
    val isImportingLink: Boolean = false,
    val linkImportError: String? = null,
    val importedLinkResult: MusicLinkImportResult? = null,
    val savedLinkPlaylists: List<SavedLinkPlaylist> = emptyList(),
    // Dedicated Saved Links Vault page (single songs/gojols + playlists/mixes)
    val savedLinkInput: String = "",
    val isSavingLink: Boolean = false,
    val saveLinkError: String? = null,
    val openedSavedLinkItem: SavedLinkPlaylist? = null,
    val openedSavedLinkTracks: List<MusicTrack> = emptyList(),
    val isLoadingSavedLink: Boolean = false,
    val openedSavedLinkError: String? = null,
    val loadingSavedLinkId: String? = null,
    // Library
    val favorites: List<MusicTrack> = emptyList(),
    val recentlyPlayed: List<MusicTrack> = emptyList(),
    val searchHistory: List<String> = emptyList(),
    // 7-second Chrome-style Undo popup state (Library & Saved Links)
    val pendingUndoDelete: MusicDeletedUndoSnapshot? = null,
    val undoBannerNonce: Long = 0L,
    // Lyrics
    val lyrics: LyricsPayload? = null,
    val isLoadingLyrics: Boolean = false
)

object MusicUrlParser {
    private val URL_REGEX = Regex("""https?://[^\s"'<>]+""", RegexOption.IGNORE_CASE)
    private val VIDEO_ID_PATTERNS = listOf(
        Regex("""[?&]v=([A-Za-z0-9_-]{11})"""),
        Regex("""youtu\.be/([A-Za-z0-9_-]{11})"""),
        Regex("""youtube\.com/shorts/([A-Za-z0-9_-]{11})"""),
        Regex("""youtube\.com/embed/([A-Za-z0-9_-]{11})"""),
        Regex("""youtube\.com/live/([A-Za-z0-9_-]{11})""")
    )
    private val LIST_ID_REGEX = Regex("""[?&]list=([A-Za-z0-9_-]+)""")
    private val SPOTIFY_ENTITY_REGEX = Regex(
        """open\.spotify\.com/(?:intl-[a-z]{2}(?:-[a-z]{2})?/)?(?:embed/)?(track|album|playlist|artist|episode|show)/([A-Za-z0-9]+)""",
        RegexOption.IGNORE_CASE
    )

    private val KNOWN_BARE_MUSIC_HOSTS = listOf(
        "youtube.com",
        "youtu.be",
        "spotify.com",
        "spotify.link",
        "spoti.fi",
        "shadhinmusic.com",
        "shadhin.co",
        "music.apple.com",
        "soundcloud.com",
        "jiosaavn.com",
        "gaana.com",
        "wynk.in",
        "deezer.com",
        "tidal.com"
    )

    fun extractFirstUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val found = URL_REGEX.find(trimmed)?.value?.trimEnd('.', ',', ')', ']', ';')
        if (!found.isNullOrBlank()) return found
        if (KNOWN_BARE_MUSIC_HOSTS.any { trimmed.contains(it, ignoreCase = true) }) {
            return if (trimmed.startsWith("http", true)) trimmed else "https://$trimmed"
        }
        return trimmed
    }

    fun extractYoutubeVideoId(url: String): String? {
        for (pattern in VIDEO_ID_PATTERNS) {
            val match = pattern.find(url)
            if (match != null) return match.groupValues[1]
        }
        return null
    }

    fun extractYoutubePlaylistId(url: String): String? =
        LIST_ID_REGEX.find(url)?.groupValues?.getOrNull(1)?.takeIf { it.length >= 6 }

    fun extractSpotifyEntity(url: String): Pair<String, String>? {
        val m = SPOTIFY_ENTITY_REGEX.find(url) ?: return null
        val type = m.groupValues[1].lowercase()
        val id = m.groupValues[2]
        return if (id.length >= 10) type to id else null
    }

    fun isYoutubeUrl(url: String): Boolean {
        val lower = url.lowercase()
        return "youtube.com" in lower || "youtu.be" in lower
    }

    fun isSpotifyUrl(url: String): Boolean {
        val lower = url.lowercase()
        return "spotify.com" in lower || "spotify.link" in lower || "spoti.fi" in lower || "spotify.app.link" in lower
    }

    fun isShadhinMusicUrl(url: String): Boolean {
        val lower = url.lowercase()
        return "shadhinmusic.com" in lower || "shadhin.co" in lower
    }

    fun isAppleMusicUrl(url: String): Boolean {
        val lower = url.lowercase()
        return "music.apple.com" in lower || "itunes.apple.com" in lower
    }

    fun isSpotifyOrAppleMusicUrl(url: String): Boolean =
        isSpotifyUrl(url) || isAppleMusicUrl(url)

    fun isSupportedMusicLink(url: String): Boolean {
        val lower = url.lowercase()
        return isYoutubeUrl(lower) ||
            isSpotifyUrl(lower) ||
            isShadhinMusicUrl(lower) ||
            isAppleMusicUrl(lower) ||
            "soundcloud.com" in lower ||
            "jiosaavn.com" in lower ||
            "saavn.com" in lower ||
            "gaana.com" in lower ||
            "wynk.in" in lower ||
            "deezer.com" in lower ||
            "tidal.com" in lower ||
            "audiomack.com" in lower ||
            "music.amazon." in lower
    }

    fun detectPlatformLabel(url: String): String {
        val lower = url.lowercase()
        return when {
            "music.youtube.com" in lower -> "YT Music"
            isYoutubeUrl(lower) -> "YouTube"
            isSpotifyUrl(lower) -> "Spotify"
            isShadhinMusicUrl(lower) -> "Shadhin"
            isAppleMusicUrl(lower) -> "Apple Music"
            "soundcloud.com" in lower -> "SoundCloud"
            "jiosaavn.com" in lower || "saavn.com" in lower -> "JioSaavn"
            "gaana.com" in lower -> "Gaana"
            "deezer.com" in lower -> "Deezer"
            else -> "Music"
        }
    }

    fun isLikelyPlaylistLink(url: String): Boolean {
        val lower = url.lowercase()
        if (extractYoutubePlaylistId(url) != null) return true
        val spotify = extractSpotifyEntity(url)
        if (spotify != null && spotify.first in setOf("playlist", "album", "artist", "show")) return true
        if (isShadhinMusicUrl(url) && ("/details/p/" in lower || "/details/r/" in lower)) return true
        if (isAppleMusicUrl(url) && ("/playlist/" in lower || "/album/" in lower)) return true
        if ("/sets/" in lower || "/playlist" in lower || "/album/" in lower) return true
        return false
    }
}

object MusicFormatUtils {
    val defaultCategories: List<MusicCategoryPreset> = listOf(
        MusicCategoryPreset("trending", "Trending", "trending bangla hindi top songs 2026", "top bangla hindi trending hits playlist", MusicSearchFilter.ALL),
        MusicCategoryPreset("bangla", "Bangla Songs", "popular bangla romantic songs hit", "bangla romantic hit songs playlist", MusicSearchFilter.ALL),
        MusicCategoryPreset("gojol", "Bangla Gojol", "popular bangla islamic gojol kalarab", "bangla islamic gojol nasheed playlist", MusicSearchFilter.ALL),
        MusicCategoryPreset("hindi", "Hindi Hits", "arijit singh atif aslam bollywood hits", "bollywood hindi top hits playlist", MusicSearchFilter.SONGS),
        MusicCategoryPreset("urdu", "Urdu & Naat", "best urdu naat sharif hamd islamic", "urdu naat sharif islamic playlist", MusicSearchFilter.ALL),
        MusicCategoryPreset("sufi", "Sufi & Ghazal", "sufi qawwali ghazal coke studio", "sufi qawwali ghazal playlist", MusicSearchFilter.ALL),
        MusicCategoryPreset("romantic", "Romantic", "bangla hindi best romantic love songs", "bangla hindi romantic love playlist", MusicSearchFilter.SONGS),
        MusicCategoryPreset("sad_lofi", "Sad & Lo-Fi", "bangla hindi sad lofi slow reverb songs", "bangla hindi sad lofi playlist", MusicSearchFilter.ALL),
        MusicCategoryPreset("english", "Global Top", "top 50 global spotify apple music hits", "top 50 global spotify hits playlist", MusicSearchFilter.SONGS),
        MusicCategoryPreset("stories", "Golpo & Story", "bangla golpo kahini audio story podcast", "bangla golpo audio story playlist", MusicSearchFilter.VIDEOS)
    )

    private val DURATION_REGEX = Regex("""^(?:(\d+):)?(\d{1,2}):(\d{2})$""")
    private val LRC_LINE_REGEX = Regex("""\[(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?](.*)""")

    fun parseDurationToMs(text: String): Long {
        val clean = text.trim()
        val m = DURATION_REGEX.matchEntire(clean) ?: return 0L
        val h = m.groupValues[1].toLongOrNull() ?: 0L
        val min = m.groupValues[2].toLongOrNull() ?: 0L
        val sec = m.groupValues[3].toLongOrNull() ?: 0L
        return ((h * 3600L) + (min * 60L) + sec) * 1000L
    }

    fun formatMs(ms: Long): String {
        val totalSec = (ms.coerceAtLeast(0L) / 1000L)
        val hours = totalSec / 3600L
        val minutes = (totalSec % 3600L) / 60L
        val seconds = totalSec % 60L
        return if (hours > 0L) {
            "%d:%02d:%02d".format(hours, minutes, seconds)
        } else {
            "%d:%02d".format(minutes, seconds)
        }
    }

    fun upgradeThumbnailUrl(rawUrl: String, videoId: String = ""): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            return if (videoId.isNotBlank()) "https://i.ytimg.com/vi/$videoId/hqdefault.jpg" else ""
        }
        return when {
            "googleusercontent.com" in trimmed -> {
                trimmed.replace(Regex("=w\\d+-h\\d+[^\\s]*"), "=w544-h544-l90-rj")
            }
            trimmed.startsWith("//") -> "https:$trimmed"
            else -> trimmed
        }
    }

    fun parseLrcLyrics(rawLrc: String): List<LyricLine> {
        if (rawLrc.isBlank()) return emptyList()
        val out = ArrayList<LyricLine>()
        rawLrc.lineSequence().forEach { line ->
            val trimmed = line.trim()
            val matches = LRC_LINE_REGEX.findAll(trimmed).toList()
            if (matches.isNotEmpty()) {
                val lyricText = matches.last().groupValues[4].trim()
                if (lyricText.isNotEmpty()) {
                    matches.forEach { m ->
                        val min = m.groupValues[1].toLongOrNull() ?: 0L
                        val sec = m.groupValues[2].toLongOrNull() ?: 0L
                        val fracRaw = m.groupValues[3]
                        val millis = when (fracRaw.length) {
                            0 -> 0L
                            1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                            2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                            else -> fracRaw.take(3).toLongOrNull() ?: 0L
                        }
                        out.add(LyricLine(timeMs = (min * 60_000L) + (sec * 1_000L) + millis, text = lyricText))
                    }
                }
            }
        }
        return out.sortedBy { it.timeMs }
    }

    fun activeLyricIndex(lines: List<LyricLine>, positionMs: Long): Int {
        if (lines.isEmpty()) return -1
        var idx = -1
        for (i in lines.indices) {
            if (lines[i].timeMs <= positionMs + 350L) {
                idx = i
            } else {
                break
            }
        }
        return idx
    }
}

/**
 * Pure deterministic queue & serial-order navigator for Island Music.
 * Guarantees strict sequential progression (1 -> 2 -> 3 -> ... and 3 -> 2 -> 1)
 * without random index jumps when Next / Previous are pressed.
 */
object MusicQueueNavigator {
    fun buildSerialQueue(
        track: MusicTrack,
        contextQueue: List<MusicTrack>,
        existingQueue: List<MusicTrack>
    ): Pair<List<MusicTrack>, Int> {
        val queue = if (contextQueue.isNotEmpty()) {
            val deduped = contextQueue.distinctBy { it.videoId }
            if (deduped.any { it.videoId == track.videoId }) {
                deduped
            } else {
                listOf(track) + deduped
            }
        } else {
            val dedupedExisting = existingQueue.distinctBy { it.videoId }
            if (dedupedExisting.any { it.videoId == track.videoId }) {
                dedupedExisting
            } else {
                listOf(track) + dedupedExisting.take(40)
            }
        }
        val idx = queue.indexOfFirst { it.videoId == track.videoId }.coerceAtLeast(0)
        return queue to idx
    }

    fun computeNextIndex(
        currentIndex: Int,
        queueSize: Int,
        repeatMode: MusicRepeatMode,
        autoAdvanced: Boolean = false
    ): Int {
        if (queueSize <= 0) return -1
        if (autoAdvanced && repeatMode == MusicRepeatMode.ONE && currentIndex in 0 until queueSize) {
            return currentIndex
        }
        return when {
            currentIndex + 1 < queueSize -> currentIndex + 1
            repeatMode == MusicRepeatMode.ALL -> 0
            else -> -1
        }
    }

    fun computePreviousIndex(
        currentIndex: Int,
        queueSize: Int,
        repeatMode: MusicRepeatMode
    ): Int {
        if (queueSize <= 0) return -1
        return when {
            currentIndex > 0 -> currentIndex - 1
            repeatMode == MusicRepeatMode.ALL -> queueSize - 1
            else -> 0
        }
    }

    fun buildShuffledQueueKeepingCurrent(
        queue: List<MusicTrack>,
        currentIndex: Int,
        random: kotlin.random.Random = kotlin.random.Random.Default
    ): Pair<List<MusicTrack>, Int> {
        if (queue.size <= 1) return queue to currentIndex.coerceIn(0, (queue.size - 1).coerceAtLeast(0))
        val safeIdx = currentIndex.coerceIn(0, queue.lastIndex)
        val current = queue[safeIdx]
        val rest = queue.filterIndexed { index, _ -> index != safeIdx }.shuffled(random)
        return (listOf(current) + rest) to 0
    }

    fun restoreSerialQueue(
        serialBackup: List<MusicTrack>,
        activeQueue: List<MusicTrack>,
        currentVideoId: String?
    ): Pair<List<MusicTrack>, Int> {
        val base = serialBackup.ifEmpty { activeQueue }.distinctBy { it.videoId }
        val baseIds = base.mapTo(HashSet()) { it.videoId }
        val extras = activeQueue.filter { it.videoId !in baseIds }
        val restored = (base + extras).distinctBy { it.videoId }
        val idx = if (currentVideoId != null) {
            restored.indexOfFirst { it.videoId == currentVideoId }.coerceAtLeast(0)
        } else 0
        return restored to idx
    }
}

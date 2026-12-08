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
    val sourceLabel: String = "Music"
)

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
    val contentLength: Long = -1L
)

@Serializable
data class PersistedMusicLibrary(
    val favorites: List<MusicTrack> = emptyList(),
    val recentlyPlayed: List<MusicTrack> = emptyList(),
    val searchHistory: List<String> = emptyList(),
    val qualityPref: MusicQualityPref = MusicQualityPref.AUTO_HIGH,
    val autoRadioEnabled: Boolean = true
)

data class MusicCategoryPreset(
    val id: String,
    val label: String,
    val query: String,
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
    val openedPlaylistTracks: List<MusicTrack> = emptyList(),
    val isLoadingPlaylist: Boolean = false,
    // Library
    val favorites: List<MusicTrack> = emptyList(),
    val recentlyPlayed: List<MusicTrack> = emptyList(),
    val searchHistory: List<String> = emptyList(),
    // Lyrics
    val lyrics: LyricsPayload? = null,
    val isLoadingLyrics: Boolean = false
)

object MusicFormatUtils {
    val defaultCategories: List<MusicCategoryPreset> = listOf(
        MusicCategoryPreset("trending", "Trending", "trending bangla hindi english songs 2026", MusicSearchFilter.SONGS),
        MusicCategoryPreset("bangla", "Bangla Songs", "popular bangla romantic song", MusicSearchFilter.SONGS),
        MusicCategoryPreset("gojol", "Bangla Gojol", "bangla islamic gojol nasheed", MusicSearchFilter.ALL),
        MusicCategoryPreset("hindi", "Hindi Hits", "arijit singh bollywood romantic songs", MusicSearchFilter.SONGS),
        MusicCategoryPreset("english", "English Top", "top global pop hits spotify", MusicSearchFilter.SONGS),
        MusicCategoryPreset("stories", "Golpo & Podcast", "bangla golpo kahini audio story", MusicSearchFilter.VIDEOS)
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

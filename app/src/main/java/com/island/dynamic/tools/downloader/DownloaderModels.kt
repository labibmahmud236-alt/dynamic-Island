package com.island.dynamic.tools.downloader

import kotlinx.serialization.Serializable

@Serializable
enum class DownloadMediaCategory(val label: String) {
    VIDEO("Video"),
    AUDIO("Audio")
}

@Serializable
enum class VideoQualityPreset(
    val displayName: String,
    val shortLabel: String,
    val formatSelector: String
) {
    BEST("Best (4K / Max)", "Best", "bv*+ba/b"),
    P1080("1080p Full HD", "1080p", "bv*[height<=1080]+ba/b[height<=1080]/b"),
    P720("720p HD", "720p", "bv*[height<=720]+ba/b[height<=720]/b"),
    P480("480p SD", "480p", "bv*[height<=480]+ba/b[height<=480]/b"),
    P360("360p Compact", "360p", "bv*[height<=360]+ba/b[height<=360]/b")
}

@Serializable
enum class AudioFormatPreset(
    val displayName: String,
    val shortLabel: String,
    val ytDlpCodec: String,
    val qualityArg: String
) {
    MP3_BEST("MP3 • Best (VBR)", "MP3 VBR", "mp3", "0"),
    MP3_320("MP3 • 320 kbps", "MP3 320k", "mp3", "320K"),
    M4A_AAC("M4A / AAC High", "M4A", "m4a", "0"),
    OPUS("OPUS • High", "OPUS", "opus", "0"),
    WAV("WAV • Lossless", "WAV", "wav", "0")
}

data class DownloadTaskUi(
    val id: String,
    val url: String,
    val title: String,
    val category: DownloadMediaCategory,
    val videoQuality: VideoQualityPreset,
    val audioFormat: AudioFormatPreset,
    val isPlaylist: Boolean,
    val useCookies: Boolean,
    val thumbnailUrl: String = "",
    val preparing: Boolean = false,
    val isRunning: Boolean = false,
    val progress: Float = -1f, // 0..100, <0 = indeterminate
    val statusText: String = "Queued",
    val detailLine: String = "Waiting in queue...",
    val qualityBadge: String = if (category == DownloadMediaCategory.AUDIO) audioFormat.shortLabel else videoQuality.shortLabel
)

@Serializable
data class DownloadedMediaItem(
    val id: String,
    val name: String,
    val uri: String,
    val isAudio: Boolean,
    val sourceUrl: String,
    val qualityLabel: String,
    val sizeBytes: Long = 0L,
    val durationSec: Long = 0L,
    val createdAtMs: Long = System.currentTimeMillis(),
    val thumbnailUrl: String = "",
    val localThumbPath: String = ""
)

data class VideoUrlPreview(
    val url: String,
    val title: String,
    val uploader: String,
    val durationSec: Long,
    val extractor: String,
    val thumbnailUrl: String = ""
)

data class PlaylistEntryItem(
    val id: String,
    val url: String,
    val title: String,
    val artist: String = "",
    val durationSec: Long = 0L,
    val durationText: String = "",
    val thumbnailUrl: String = ""
)

data class PlaylistPreview(
    val sourceUrl: String,
    val title: String,
    val items: List<PlaylistEntryItem>
)

data class DownloaderUiState(
    val engineReady: Boolean = false,
    val engineVersion: String = "",
    val isUpdatingEngine: Boolean = false,
    val engineMessage: String? = null,
    val activeTask: DownloadTaskUi? = null,
    val queuedTasks: List<DownloadTaskUi> = emptyList(),
    val historyItems: List<DownloadedMediaItem> = emptyList(),
    val hasCookiesFile: Boolean = false,
    val preview: VideoUrlPreview? = null,
    val isFetchingPreview: Boolean = false,
    val previewError: String? = null,
    val playlistPreview: PlaylistPreview? = null,
    val selectedPlaylistIds: Set<String> = emptySet(),
    val isLoadingPlaylist: Boolean = false,
    val playlistError: String? = null
)

object DownloaderUrlUtils {
    private val URL_REGEX = Regex("https?://[^\\s\"'<>]+", RegexOption.IGNORE_CASE)
    private val YT_VIDEO_PATTERNS = listOf(
        Regex("""[?&]v=([A-Za-z0-9_-]{11})"""),
        Regex("""youtu\.be/([A-Za-z0-9_-]{11})"""),
        Regex("""youtube\.com/shorts/([A-Za-z0-9_-]{11})"""),
        Regex("""youtube\.com/embed/([A-Za-z0-9_-]{11})"""),
        Regex("""youtube\.com/live/([A-Za-z0-9_-]{11})""")
    )
    private val YT_LIST_REGEX = Regex("""[?&]list=([A-Za-z0-9_-]+)""")
    private val FILENAME_YT_ID_REGEX = Regex("""\[([A-Za-z0-9_-]{11})\]""")

    fun extractFirstUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val match = URL_REGEX.find(trimmed)?.value?.trimEnd('.', ',', ')', ']', ';')
        if (!match.isNullOrBlank()) return match
        if (trimmed.startsWith("www.", ignoreCase = true) ||
            listOf("youtube.com", "youtu.be", "tiktok.com", "instagram.com", "facebook.com", "fb.watch", "pin.it", "pinterest.com", "x.com", "twitter.com")
                .any { trimmed.contains(it, ignoreCase = true) }
        ) {
            return "https://$trimmed"
        }
        return trimmed
    }

    fun isValidHttpUrl(url: String): Boolean {
        val lower = url.trim().lowercase()
        return lower.startsWith("http://") || lower.startsWith("https://")
    }

    fun extractYoutubeVideoId(url: String): String? {
        for (pattern in YT_VIDEO_PATTERNS) {
            val match = pattern.find(url)
            if (match != null) return match.groupValues[1]
        }
        return null
    }

    fun extractYoutubePlaylistId(url: String): String? =
        YT_LIST_REGEX.find(url)?.groupValues?.getOrNull(1)?.takeIf { it.length >= 6 }

    fun extractYoutubeIdFromFileName(fileName: String): String? =
        FILENAME_YT_ID_REGEX.find(fileName)?.groupValues?.getOrNull(1)

    fun deriveYoutubeThumbnailUrl(sourceUrl: String, fileName: String = ""): String {
        val id = extractYoutubeVideoId(sourceUrl)
            ?: extractYoutubeIdFromFileName(fileName)
            ?: return ""
        return "https://i.ytimg.com/vi/$id/hqdefault.jpg"
    }

    fun isPlaylistUrl(url: String): Boolean {
        val clean = extractFirstUrl(url).lowercase()
        if (clean.isBlank()) return false
        if (extractYoutubePlaylistId(clean) != null) return true
        return "/playlist" in clean || "start_radio=1" in clean || "/sets/" in clean
    }

    fun filterSelectedEntries(
        items: List<PlaylistEntryItem>,
        selectedIds: Set<String>
    ): List<PlaylistEntryItem> = items.filter { it.id in selectedIds }

    fun detectPlatformLabel(url: String): String {
        val u = url.lowercase()
        return when {
            "youtube.com" in u || "youtu.be" in u -> "YouTube"
            "tiktok.com" in u -> "TikTok"
            "instagram.com" in u -> "Instagram"
            "facebook.com" in u || "fb.watch" in u -> "Facebook"
            "pinterest." in u || "pin.it" in u -> "Pinterest"
            "twitter.com" in u || "x.com" in u -> "X / Twitter"
            "reddit.com" in u -> "Reddit"
            "vimeo.com" in u -> "Vimeo"
            "soundcloud.com" in u -> "SoundCloud"
            "spotify.com" in u || "spotify.link" in u || "spoti.fi" in u -> "Spotify"
            "shadhinmusic.com" in u || "shadhin.co" in u -> "Shadhin Music"
            "music.apple.com" in u -> "Apple Music"
            else -> "Web Media"
        }
    }
}

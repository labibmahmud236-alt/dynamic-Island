package com.island.dynamic.tools.downloader

import android.content.Context
import android.util.Log
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest

data class YtDlpAudioResult(
    val url: String,
    val mimeType: String,
    val bitrateKbps: Int,
    val userAgent: String,
    val durationMs: Long
)

/**
 * Owns embedded Python + yt-dlp + FFmpeg + QuickJS initialization from packaged AARs/raw resources.
 */
object YoutubeDlEngineHolder {

    @Volatile
    private var isYtDlpCoreReady: Boolean = false

    @Volatile
    var isReady: Boolean = false
        private set

    @Volatile
    var version: String = ""
        private set

    @Volatile
    var lastError: String? = null
        private set

    @Synchronized
    fun ensureYtDlpOnlyInitialized(context: Context): Boolean {
        if (isYtDlpCoreReady) return true
        val app = context.applicationContext
        return try {
            val t0 = System.currentTimeMillis()
            val ytdl = YoutubeDL.getInstance()
            ytdl.init(app)
            isYtDlpCoreReady = true
            lastError = null
            version = runCatching { ytdl.version(app).orEmpty() }.getOrDefault("")
            Log.i("IslandDownloader", "yt-dlp core initialized in ${System.currentTimeMillis() - t0}ms (v$version)")
            true
        } catch (t: Throwable) {
            lastError = readableError(t)
            Log.e("IslandDownloader", "yt-dlp core init failed", t)
            false
        }
    }

    @Synchronized
    fun ensureInitialized(context: Context): Boolean {
        if (isReady) return true
        val app = context.applicationContext
        return try {
            val t0 = System.currentTimeMillis()
            if (!isYtDlpCoreReady) {
                val ytdl = YoutubeDL.getInstance()
                ytdl.init(app)
                isYtDlpCoreReady = true
                version = runCatching { ytdl.version(app).orEmpty() }.getOrDefault("")
            }
            FFmpeg.getInstance().init(app)
            isReady = true
            lastError = null
            Log.i("IslandDownloader", "yt-dlp + FFmpeg initialized in ${System.currentTimeMillis() - t0}ms (v$version)")
            true
        } catch (t: Throwable) {
            lastError = readableError(t)
            Log.e("IslandDownloader", "yt-dlp engine init failed", t)
            false
        }
    }

    @Synchronized
    fun updateEngine(context: Context): Result<String> = runCatching {
        val app = context.applicationContext
        if (!ensureInitialized(app)) {
            throw IllegalStateException(lastError ?: "Engine initialization failed")
        }
        val status = YoutubeDL.getInstance().updateYoutubeDL(app, YoutubeDL.UpdateChannel._STABLE)
        version = runCatching { YoutubeDL.getInstance().version(app).orEmpty() }.getOrDefault(version)
        "Updated ($status) • v$version"
    }

    fun fetchPreview(context: Context, url: String): Result<VideoUrlPreview> = runCatching {
        val app = context.applicationContext
        if (!ensureYtDlpOnlyInitialized(app)) {
            throw IllegalStateException(lastError ?: "Engine initialization failed")
        }
        val req = YoutubeDLRequest(url).apply {
            addOption("--no-playlist")
            addOption("--no-warnings")
            addOption("--no-check-certificates")
        }
        val info = YoutubeDL.getInstance().getInfo(req)
        val thumb = info.thumbnail?.takeIf { it.isNotBlank() }
            ?: DownloaderUrlUtils.deriveYoutubeThumbnailUrl(url)
        VideoUrlPreview(
            url = url,
            title = info.title?.takeIf { it.isNotBlank() } ?: "Media Video",
            uploader = info.uploader?.takeIf { it.isNotBlank() } ?: DownloaderUrlUtils.detectPlatformLabel(url),
            durationSec = info.duration.toLong().coerceAtLeast(0L),
            extractor = info.extractorKey?.takeIf { it.isNotBlank() } ?: DownloaderUrlUtils.detectPlatformLabel(url),
            thumbnailUrl = thumb
        )
    }

    /**
     * Fallback flat-playlist metadata loader via yt-dlp (`--flat-playlist -J`) for non-YouTube
     * playlists or playlists not directly reachable via InnerTube.
     */
    fun fetchPlaylistPreview(context: Context, url: String): Result<PlaylistPreview> = runCatching {
        val app = context.applicationContext
        if (!ensureYtDlpOnlyInitialized(app)) {
            throw IllegalStateException(lastError ?: "Engine initialization failed")
        }
        val req = YoutubeDLRequest(url).apply {
            addOption("--flat-playlist")
            addOption("--dump-single-json")
            addOption("--no-warnings")
            addOption("--no-check-certificates")
            addOption("--playlist-end", 150)
        }
        val resp = YoutubeDL.getInstance().execute(req)
        if (resp.exitCode != 0 || resp.out.isNullOrBlank()) {
            throw IllegalStateException(resp.err?.takeLast(240)?.ifBlank { "Unable to read playlist" } ?: "Unable to read playlist")
        }
        val root = org.json.JSONObject(resp.out)
        val playlistTitle = root.optString("title").trim().ifBlank {
            "${DownloaderUrlUtils.detectPlatformLabel(url)} Playlist"
        }
        val entriesArr = root.optJSONArray("entries")
        val items = ArrayList<PlaylistEntryItem>()
        if (entriesArr != null) {
            for (i in 0 until entriesArr.length()) {
                val e = entriesArr.optJSONObject(i) ?: continue
                val vidId = e.optString("id").trim()
                val rawUrl = e.optString("url").trim().ifBlank { e.optString("webpage_url").trim() }
                val entryUrl = when {
                    rawUrl.startsWith("http", ignoreCase = true) -> rawUrl
                    vidId.length == 11 -> "https://www.youtube.com/watch?v=$vidId"
                    else -> continue
                }
                val title = e.optString("title").trim()
                if (title.isBlank() || title.equals("[Deleted video]", true) || title.equals("[Private video]", true)) {
                    continue
                }
                val uploader = e.optString("uploader").trim()
                    .ifBlank { e.optString("channel").trim() }
                val durSec = e.optDouble("duration", 0.0).toLong().coerceAtLeast(0L)
                val thumbs = e.optJSONArray("thumbnails")
                val bestThumb = e.optString("thumbnail").trim()
                    .ifBlank {
                        if (thumbs != null && thumbs.length() > 0) {
                            thumbs.optJSONObject(thumbs.length() - 1)?.optString("url")?.trim().orEmpty()
                        } else ""
                    }
                    .ifBlank { DownloaderUrlUtils.deriveYoutubeThumbnailUrl(entryUrl) }
                val keyId = vidId.ifBlank { "pl_${i}_${entryUrl.hashCode()}" }
                items.add(
                    PlaylistEntryItem(
                        id = keyId,
                        url = entryUrl,
                        title = title,
                        artist = uploader,
                        durationSec = durSec,
                        durationText = if (durSec > 0L) com.island.dynamic.tools.music.MusicFormatUtils.formatMs(durSec * 1000L) else "",
                        thumbnailUrl = bestThumb
                    )
                )
            }
        }
        if (items.isEmpty()) {
            throw IllegalStateException("No downloadable items found in this playlist")
        }
        PlaylistPreview(
            sourceUrl = url,
            title = playlistTitle,
            items = items
        )
    }

    /**
     * Tier-3 bulletproof fallback audio stream extractor powered by embedded yt-dlp + QuickJS.
     */
    fun resolveAudioStream(context: Context, videoId: String): Result<YtDlpAudioResult> = runCatching {
        val app = context.applicationContext
        if (!ensureYtDlpOnlyInitialized(app)) {
            throw IllegalStateException(lastError ?: "yt-dlp engine init failed")
        }
        val request = YoutubeDLRequest("https://www.youtube.com/watch?v=$videoId").apply {
            addOption("-f", "bestaudio[ext=m4a]/bestaudio/best")
            addOption("--no-playlist")
            addOption("--no-warnings")
            addOption("--no-check-certificates")
        }
        val info = YoutubeDL.getInstance().getInfo(request)
        val audioFormats = info.formats.orEmpty()
            .filter { fmt ->
                !fmt.url.isNullOrBlank() &&
                    (fmt.vcodec.isNullOrBlank() || fmt.vcodec.equals("none", ignoreCase = true)) &&
                    !fmt.acodec.equals("none", ignoreCase = true)
            }
            .sortedByDescending { it.abr.coerceAtLeast(it.tbr) }

        val chosen = audioFormats.firstOrNull()
        val directUrl = chosen?.url?.takeIf { it.isNotBlank() }
            ?: info.url?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("No playable audio URL returned by yt-dlp")
        val ext = (chosen?.ext ?: info.ext ?: "m4a").lowercase()
        val mime = when (ext) {
            "webm", "opus" -> "audio/webm"
            "mp3" -> "audio/mpeg"
            else -> "audio/mp4"
        }
        val ua = info.httpHeaders?.entries
            ?.firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }
            ?.value
            ?: "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"
        val bitrate = (chosen?.abr ?: chosen?.tbr ?: 128).coerceAtLeast(64)
        YtDlpAudioResult(
            url = directUrl,
            mimeType = mime,
            bitrateKbps = bitrate,
            userAgent = ua,
            durationMs = info.duration.toLong().coerceAtLeast(0L) * 1000L
        )
    }

    fun readableError(t: Throwable?): String {
        if (t == null) return "Unknown error"
        val msg = t.message?.trim()
        return if (msg.isNullOrEmpty()) t.javaClass.simpleName else msg
    }
}

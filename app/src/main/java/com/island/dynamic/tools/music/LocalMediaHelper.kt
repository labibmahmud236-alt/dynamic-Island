package com.island.dynamic.tools.music

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.Locale

data class LocalMediaInspection(
    val track: MusicTrack,
    val artwork: Bitmap?
)

/**
 * Pure metadata, MIME/extension classification, and MediaMetadataRetriever extraction
 * for local device Audio & Video-as-Audio playback inside Dynamic Island.
 */
object LocalMediaHelper {

    private val VIDEO_EXTENSIONS = setOf(
        "mp4", "mkv", "webm", "3gp", "3gpp", "mov", "avi", "m4v",
        "flv", "ts", "m2ts", "mts", "mpeg", "mpg", "wmv", "vob", "ogv"
    )

    private val AUDIO_EXTENSIONS = setOf(
        "mp3", "m4a", "aac", "ogg", "oga", "opus", "flac", "wav",
        "amr", "awb", "wma", "aiff", "aif", "alac", "mid", "midi",
        "mka", "weba", "caf", "ac3", "eac3"
    )

    fun extractExtension(nameOrPath: String?): String {
        val raw = nameOrPath?.trim().orEmpty()
        if (raw.isEmpty()) return ""
        val clean = raw.substringBefore('?').substringBefore('#')
        val lastSeg = clean.substringAfterLast('/')
        val dot = lastSeg.lastIndexOf('.')
        if (dot <= 0 || dot >= lastSeg.lastIndex) return ""
        return lastSeg.substring(dot + 1).lowercase(Locale.US)
    }

    fun isVideoMedia(mimeType: String?, fileNameOrUri: String?): Boolean {
        val mime = mimeType?.trim()?.lowercase(Locale.US).orEmpty()
        if (mime.startsWith("video/")) return true
        if (mime.startsWith("audio/")) return false
        return extractExtension(fileNameOrUri) in VIDEO_EXTENSIONS
    }

    fun isAudioMedia(mimeType: String?, fileNameOrUri: String?): Boolean {
        val mime = mimeType?.trim()?.lowercase(Locale.US).orEmpty()
        if (mime.startsWith("audio/") ||
            mime == "application/ogg" ||
            mime == "application/x-ogg" ||
            mime == "application/itunes"
        ) {
            return true
        }
        if (mime.startsWith("video/")) return false
        return extractExtension(fileNameOrUri) in AUDIO_EXTENSIONS
    }

    fun cleanDisplayTitle(rawName: String?, fallback: String = "Local Audio"): String {
        val raw = rawName?.trim().orEmpty()
        if (raw.isEmpty()) return fallback
        val decoded = runCatching {
            if ('%' in raw) URLDecoder.decode(raw, "UTF-8") else raw
        }.getOrDefault(raw)
        val fileName = decoded.substringBefore('?').substringBefore('#').substringAfterLast('/')
        val withoutExt = fileName.lastIndexOf('.').let { idx ->
            if (idx > 0 && fileName.length - idx <= 6) fileName.substring(0, idx) else fileName
        }
        val polished = withoutExt
            .replace('_', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
        return polished.ifBlank { fallback }
    }

    fun buildLocalTrackId(uriString: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(uriString.toByteArray(Charsets.UTF_8))
        val hex = digest.take(8).joinToString("") { "%02x".format(it) }
        return "local:$hex"
    }

    fun buildLocalArtworkKey(trackId: String): String = "local_art:$trackId"

    fun buildInitialLocalTrack(
        uriString: String,
        displayName: String?,
        mimeType: String?
    ): MusicTrack {
        val videoMode = isVideoMedia(mimeType, displayName ?: uriString)
        val trackId = buildLocalTrackId(uriString)
        val fallbackTitle = if (videoMode) "Video Audio" else "Local Audio"
        val title = cleanDisplayTitle(displayName ?: uriString, fallback = fallbackTitle)
        return MusicTrack(
            videoId = trackId,
            title = title,
            artist = if (videoMode) "Video Audio • Dynamic Island" else "Local Audio • Dynamic Island",
            album = if (videoMode) "Video Audio" else "Device Audio",
            durationText = "",
            durationMs = 0L,
            thumbnailUrl = "",
            sourceLabel = if (videoMode) "Video → Audio" else "Local Audio",
            localUri = uriString,
            isVideoAudioOnly = videoMode
        )
    }

    suspend fun inspectLocalMedia(
        context: Context,
        uri: Uri,
        intentMimeType: String?
    ): LocalMediaInspection = withContext(Dispatchers.IO) {
        val resolvedMime = intentMimeType?.takeIf { it.isNotBlank() && it != "*/*" }
            ?: runCatching { context.contentResolver.getType(uri) }.getOrNull()
        val displayName = queryDisplayName(context, uri)
        val initial = buildInitialLocalTrack(
            uriString = uri.toString(),
            displayName = displayName,
            mimeType = resolvedMime
        )

        var title = initial.title
        var artist = initial.artist
        var album = initial.album
        var durationMs = 0L
        var isVideo = initial.isVideoAudioOnly
        var artwork: Bitmap? = null

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)

            val hasVideo = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)
            if (hasVideo.equals("yes", ignoreCase = true) || hasVideo == "1") {
                isVideo = true
            }

            val metaTitle = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.trim()
            if (!metaTitle.isNullOrBlank()) {
                title = metaTitle
            }

            val metaArtist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)?.trim()
                    ?.takeIf { it.isNotBlank() }
            artist = when {
                metaArtist != null && isVideo -> "$metaArtist • Video Audio"
                metaArtist != null -> metaArtist
                isVideo -> "Video Audio • Dynamic Island"
                else -> "Local Audio • Dynamic Island"
            }

            val metaAlbum = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.trim()
            if (!metaAlbum.isNullOrBlank()) {
                album = metaAlbum
            } else {
                album = if (isVideo) "Video Audio" else "Device Audio"
            }

            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?.coerceAtLeast(0L)
                ?: 0L

            // 1. Embedded album art (MP3/M4A/FLAC/MP4 cover art)
            val embedded = runCatching { retriever.embeddedPicture }.getOrNull()
            if (embedded != null && embedded.isNotEmpty()) {
                artwork = decodeScaledBitmap(embedded, maxSizePx = 512)
            }

            // 2. For video files without embedded cover art, extract a crisp preview frame for Dynamic Island
            if (artwork == null && isVideo) {
                val frameUs = if (durationMs > 3_000L) 1_000_000L else 0L
                artwork = runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                        retriever.getScaledFrameAtTime(
                            frameUs,
                            MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                            320,
                            320
                        )
                    } else {
                        @Suppress("DEPRECATION")
                        retriever.getFrameAtTime(frameUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    }
                }.getOrNull()
            }
        } catch (_: Throwable) {
            // Keep safe filename-derived metadata when an exotic container/provider refuses MediaMetadataRetriever
        } finally {
            runCatching { retriever.release() }
        }

        val artKey = if (artwork != null) {
            buildLocalArtworkKey(initial.videoId).also { key ->
                ArtworkCache.put(key, artwork)
            }
        } else {
            ""
        }

        val richTrack = initial.copy(
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            durationText = if (durationMs > 0L) MusicFormatUtils.formatMs(durationMs) else "",
            thumbnailUrl = artKey,
            sourceLabel = if (isVideo) "Video → Audio" else "Local Audio",
            isVideoAudioOnly = isVideo
        )
        LocalMediaInspection(track = richTrack, artwork = artwork)
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        if (uri.scheme == "content") {
            runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val col = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (col >= 0) {
                            val name = cursor.getString(col)
                            if (!name.isNullOrBlank()) return name
                        }
                    }
                }
            }
        }
        return uri.lastPathSegment
    }

    private fun decodeScaledBitmap(bytes: ByteArray, maxSizePx: Int): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
        while (maxDim > 0 && (maxDim / sample) > maxSizePx * 2) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }.getOrNull()
}

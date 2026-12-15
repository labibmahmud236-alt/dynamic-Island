package com.island.dynamic.tools.music

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

enum class DeviceMediaSortOrder {
    NEWEST,
    NAME_ASC
}

data class DeviceMediaItem(
    val mediaStoreId: Long,
    val contentUri: String,
    val title: String,
    val artist: String = "",
    val album: String = "",
    val folderName: String = "",
    val durationMs: Long = 0L,
    val sizeBytes: Long = 0L,
    val dateAddedSec: Long = 0L,
    val isVideo: Boolean = false,
    val albumId: Long = -1L,
    val resolution: String = ""
) {
    val trackId: String
        get() = LocalMediaHelper.buildLocalTrackId(contentUri)

    val artworkCacheKey: String
        get() = LocalMediaHelper.buildLocalArtworkKey(trackId)

    val durationText: String
        get() = if (durationMs > 0L) MusicFormatUtils.formatMs(durationMs) else ""

    fun toMusicTrack(): MusicTrack {
        val cleanArtist = artist.trim()
            .takeUnless { it.isBlank() || it.equals("<unknown>", ignoreCase = true) || it.equals("unknown", ignoreCase = true) }
            .orEmpty()
        val displayArtist = when {
            isVideo && cleanArtist.isNotBlank() -> "$cleanArtist • Video Audio"
            isVideo && folderName.isNotBlank() -> "$folderName • Video Audio"
            isVideo -> "Video Audio • Device"
            cleanArtist.isNotBlank() -> cleanArtist
            folderName.isNotBlank() -> folderName
            else -> "Device Audio"
        }
        val cleanAlbum = album.trim()
            .takeUnless { it.isBlank() || it.equals("<unknown>", ignoreCase = true) }
            ?: if (isVideo) "Device Videos" else "Device Audio"
        return MusicTrack(
            videoId = trackId,
            title = title,
            artist = displayArtist,
            album = cleanAlbum,
            durationText = durationText,
            durationMs = durationMs,
            thumbnailUrl = artworkCacheKey,
            sourceLabel = if (isVideo) "Video → Audio" else "Local Audio",
            localUri = contentUri,
            isVideoAudioOnly = isVideo
        )
    }
}

/**
 * Fast MediaStore scanner & thumbnail loader for all device Audio and Video files across both
 * internal phone storage and external SD / memory cards (`EXTERNAL_CONTENT_URI`).
 */
object LocalDeviceMediaRepository {

    fun requiredMediaPermissions(sdkInt: Int = Build.VERSION.SDK_INT): Array<String> =
        if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(
                Manifest.permission.READ_MEDIA_AUDIO,
                Manifest.permission.READ_MEDIA_VIDEO
            )
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }

    fun hasAudioReadPermission(context: Context): Boolean {
        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        return ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
    }

    fun hasVideoReadPermission(context: Context): Boolean {
        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_VIDEO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        return ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
    }

    suspend fun scanDeviceAudio(context: Context): List<DeviceMediaItem> = withContext(Dispatchers.IO) {
        if (!hasAudioReadPermission(context)) return@withContext emptyList()
        val results = ArrayList<DeviceMediaItem>(128)
        val projection = buildList {
            add(MediaStore.Audio.Media._ID)
            add(MediaStore.Audio.Media.TITLE)
            add(MediaStore.Audio.Media.DISPLAY_NAME)
            add(MediaStore.Audio.Media.ARTIST)
            add(MediaStore.Audio.Media.ALBUM)
            add(MediaStore.Audio.Media.ALBUM_ID)
            add(MediaStore.Audio.Media.DURATION)
            add(MediaStore.Audio.Media.SIZE)
            add(MediaStore.Audio.Media.DATE_ADDED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME)
                add(MediaStore.Audio.Media.RELATIVE_PATH)
            } else {
                @Suppress("DEPRECATION")
                add(MediaStore.Audio.Media.DATA)
            }
        }.toTypedArray()

        runCatching {
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                "${MediaStore.Audio.Media.DATE_ADDED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndex(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE)
                val nameCol = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
                val artistCol = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM)
                val albumIdCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID)
                val durCol = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION)
                val sizeCol = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE)
                val dateCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED)
                val bucketCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME)
                } else -1
                val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
                } else -1
                @Suppress("DEPRECATION")
                val dataCol = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                } else -1

                while (cursor.moveToNext()) {
                    if (idCol < 0) continue
                    val id = cursor.getLong(idCol)
                    val durationMs = if (durCol >= 0) cursor.getLong(durCol).coerceAtLeast(0L) else 0L
                    val sizeBytes = if (sizeCol >= 0) cursor.getLong(sizeCol).coerceAtLeast(0L) else 0L
                    val displayName = if (nameCol >= 0) cursor.getString(nameCol).orEmpty() else ""
                    val rawTitle = if (titleCol >= 0) cursor.getString(titleCol).orEmpty() else ""
                    val folder = resolveFolderName(
                        bucket = if (bucketCol >= 0) cursor.getString(bucketCol) else null,
                        relPath = if (relPathCol >= 0) cursor.getString(relPathCol) else null,
                        dataPath = if (dataCol >= 0) cursor.getString(dataCol) else null
                    )
                    if (!isUsableAudioEntry(durationMs = durationMs, sizeBytes = sizeBytes, folderName = folder)) {
                        continue
                    }
                    val cleanTitle = rawTitle.trim()
                        .takeIf { it.isNotBlank() && !it.equals("<unknown>", ignoreCase = true) }
                        ?: LocalMediaHelper.cleanDisplayTitle(displayName, fallback = "Audio #$id")
                    val artist = if (artistCol >= 0) cursor.getString(artistCol).orEmpty() else ""
                    val album = if (albumCol >= 0) cursor.getString(albumCol).orEmpty() else ""
                    val albumId = if (albumIdCol >= 0) cursor.getLong(albumIdCol) else -1L
                    val dateAdded = if (dateCol >= 0) cursor.getLong(dateCol) else 0L
                    val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id).toString()

                    results.add(
                        DeviceMediaItem(
                            mediaStoreId = id,
                            contentUri = uri,
                            title = cleanTitle,
                            artist = artist,
                            album = album,
                            folderName = folder,
                            durationMs = durationMs,
                            sizeBytes = sizeBytes,
                            dateAddedSec = dateAdded,
                            isVideo = false,
                            albumId = albumId
                        )
                    )
                }
            }
        }
        results
    }

    suspend fun scanDeviceVideos(context: Context): List<DeviceMediaItem> = withContext(Dispatchers.IO) {
        if (!hasVideoReadPermission(context)) return@withContext emptyList()
        val results = ArrayList<DeviceMediaItem>(128)
        val projection = buildList {
            add(MediaStore.Video.Media._ID)
            add(MediaStore.Video.Media.TITLE)
            add(MediaStore.Video.Media.DISPLAY_NAME)
            add(MediaStore.Video.Media.ARTIST)
            add(MediaStore.Video.Media.DURATION)
            add(MediaStore.Video.Media.SIZE)
            add(MediaStore.Video.Media.DATE_ADDED)
            add(MediaStore.Video.Media.WIDTH)
            add(MediaStore.Video.Media.HEIGHT)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
                add(MediaStore.Video.Media.RELATIVE_PATH)
            } else {
                @Suppress("DEPRECATION")
                add(MediaStore.Video.Media.DATA)
            }
        }.toTypedArray()

        runCatching {
            context.contentResolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                "${MediaStore.Video.Media.DATE_ADDED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndex(MediaStore.Video.Media._ID)
                val titleCol = cursor.getColumnIndex(MediaStore.Video.Media.TITLE)
                val nameCol = cursor.getColumnIndex(MediaStore.Video.Media.DISPLAY_NAME)
                val artistCol = cursor.getColumnIndex(MediaStore.Video.Media.ARTIST)
                val durCol = cursor.getColumnIndex(MediaStore.Video.Media.DURATION)
                val sizeCol = cursor.getColumnIndex(MediaStore.Video.Media.SIZE)
                val dateCol = cursor.getColumnIndex(MediaStore.Video.Media.DATE_ADDED)
                val widthCol = cursor.getColumnIndex(MediaStore.Video.Media.WIDTH)
                val heightCol = cursor.getColumnIndex(MediaStore.Video.Media.HEIGHT)
                val bucketCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
                } else -1
                val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Video.Media.RELATIVE_PATH)
                } else -1
                @Suppress("DEPRECATION")
                val dataCol = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Video.Media.DATA)
                } else -1

                while (cursor.moveToNext()) {
                    if (idCol < 0) continue
                    val id = cursor.getLong(idCol)
                    val durationMs = if (durCol >= 0) cursor.getLong(durCol).coerceAtLeast(0L) else 0L
                    val sizeBytes = if (sizeCol >= 0) cursor.getLong(sizeCol).coerceAtLeast(0L) else 0L
                    if (sizeBytes <= 0L && durationMs <= 0L) continue
                    val displayName = if (nameCol >= 0) cursor.getString(nameCol).orEmpty() else ""
                    val rawTitle = if (titleCol >= 0) cursor.getString(titleCol).orEmpty() else ""
                    val cleanTitle = rawTitle.trim()
                        .takeIf { it.isNotBlank() && !it.equals("<unknown>", ignoreCase = true) }
                        ?: LocalMediaHelper.cleanDisplayTitle(displayName, fallback = "Video #$id")
                    val artist = if (artistCol >= 0) cursor.getString(artistCol).orEmpty() else ""
                    val dateAdded = if (dateCol >= 0) cursor.getLong(dateCol) else 0L
                    val width = if (widthCol >= 0) cursor.getInt(widthCol) else 0
                    val height = if (heightCol >= 0) cursor.getInt(heightCol) else 0
                    val folder = resolveFolderName(
                        bucket = if (bucketCol >= 0) cursor.getString(bucketCol) else null,
                        relPath = if (relPathCol >= 0) cursor.getString(relPathCol) else null,
                        dataPath = if (dataCol >= 0) cursor.getString(dataCol) else null
                    )
                    val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id).toString()

                    results.add(
                        DeviceMediaItem(
                            mediaStoreId = id,
                            contentUri = uri,
                            title = cleanTitle,
                            artist = artist,
                            folderName = folder,
                            durationMs = durationMs,
                            sizeBytes = sizeBytes,
                            dateAddedSec = dateAdded,
                            isVideo = true,
                            resolution = formatResolutionLabel(width, height)
                        )
                    )
                }
            }
        }
        results
    }

    suspend fun loadThumbnailForItem(context: Context, item: DeviceMediaItem): Bitmap? {
        val key = item.artworkCacheKey
        ArtworkCache.peek(key)?.let { return it }
        return loadLocalThumbnailBitmap(
            context = context,
            uri = Uri.parse(item.contentUri),
            isVideo = item.isVideo,
            mediaStoreId = item.mediaStoreId,
            albumId = item.albumId,
            cacheKey = key
        )
    }

    suspend fun loadLocalThumbnailBitmap(
        context: Context,
        uri: Uri,
        isVideo: Boolean,
        mediaStoreId: Long = -1L,
        albumId: Long = -1L,
        cacheKey: String = ""
    ): Bitmap? = withContext(Dispatchers.IO) {
        if (cacheKey.isNotBlank()) {
            ArtworkCache.peek(cacheKey)?.let { return@withContext it }
        }
        var bmp: Bitmap? = null

        // 1. Fast OS-cached MediaStore thumbnail (API 29+ — handles both Video frames & Audio cover art!)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            bmp = runCatching {
                val target = if (isVideo) Size(240, 180) else Size(192, 192)
                context.contentResolver.loadThumbnail(uri, target, null)
            }.getOrNull()
        }

        // 2. API 26–28 Video MediaStore micro-thumbnail fallback
        if (bmp == null && isVideo && mediaStoreId > 0L && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            @Suppress("DEPRECATION")
            bmp = runCatching {
                MediaStore.Video.Thumbnails.getThumbnail(
                    context.contentResolver,
                    mediaStoreId,
                    MediaStore.Video.Thumbnails.MINI_KIND,
                    BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }
                )
            }.getOrNull()
        }

        // 3. Legacy Audio album art URI fallback (API 26–28)
        if (bmp == null && !isVideo && albumId > 0L) {
            bmp = runCatching {
                val artUri = ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), albumId)
                context.contentResolver.openInputStream(artUri)?.use { ins ->
                    decodeScaledStream(ins.readBytes(), maxSizePx = 192)
                }
            }.getOrNull()
        }

        // 4. Direct MediaMetadataRetriever fallback (embedded ID3 art or crisp video frame)
        if (bmp == null) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                val embedded = runCatching { retriever.embeddedPicture }.getOrNull()
                if (embedded != null && embedded.isNotEmpty()) {
                    bmp = decodeScaledStream(embedded, maxSizePx = 224)
                }
                if (bmp == null && isVideo) {
                    bmp = runCatching {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                            retriever.getScaledFrameAtTime(
                                1_000_000L,
                                MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                                240,
                                180
                            )
                        } else {
                            @Suppress("DEPRECATION")
                            retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        }
                    }.getOrNull()
                }
            } catch (_: Throwable) {
                // Ignore corrupt / protected media files cleanly
            } finally {
                runCatching { retriever.release() }
            }
        }

        if (bmp != null && cacheKey.isNotBlank()) {
            ArtworkCache.put(cacheKey, bmp)
        }
        bmp
    }

    internal fun isUsableAudioEntry(
        durationMs: Long,
        sizeBytes: Long,
        folderName: String
    ): Boolean {
        if (durationMs < 1_000L && sizeBytes < 16_384L) return false
        val lowerFolder = folderName.trim().lowercase(Locale.US)
        if (lowerFolder in setOf("notifications", "ringtones", "alarms", "ui") && durationMs in 1L..5_999L) {
            return false
        }
        return true
    }

    internal fun resolveFolderName(
        bucket: String?,
        relPath: String?,
        dataPath: String?
    ): String {
        val cleanBucket = bucket?.trim().orEmpty()
        if (cleanBucket.isNotBlank()) return cleanBucket
        val fromRel = extractFolderFromPath(relPath)
        if (fromRel.isNotBlank()) return fromRel
        return extractFolderFromPath(dataPath)
    }

    internal fun extractFolderFromPath(path: String?): String {
        val raw = path?.trim().orEmpty().replace('\\', '/')
        if (raw.isBlank()) return ""
        val trimmed = raw.trimEnd('/')
        val parts = trimmed.split('/').filter { it.isNotBlank() }
        if (parts.isEmpty()) return ""
        // If path ends with a file name (has extension), return parent folder; otherwise return last folder
        val last = parts.last()
        return if ('.' in last && parts.size >= 2) {
            parts[parts.lastIndex - 1]
        } else {
            last
        }
    }

    internal fun formatResolutionLabel(width: Int, height: Int): String {
        val shortEdge = minOf(width, height)
        val longEdge = maxOf(width, height)
        if (shortEdge <= 0 || longEdge <= 0) return ""
        return when {
            shortEdge >= 2100 -> "4K"
            shortEdge >= 1400 -> "2K"
            shortEdge >= 1000 -> "1080p"
            shortEdge >= 700 -> "720p"
            shortEdge >= 460 -> "480p"
            shortEdge >= 340 -> "360p"
            else -> "${shortEdge}p"
        }
    }

    internal fun filterAndSortItems(
        items: List<DeviceMediaItem>,
        query: String,
        sortOrder: DeviceMediaSortOrder
    ): List<DeviceMediaItem> {
        val q = query.trim()
        val filtered = if (q.isBlank()) {
            items
        } else {
            items.filter { item ->
                item.title.contains(q, ignoreCase = true) ||
                    item.artist.contains(q, ignoreCase = true) ||
                    item.folderName.contains(q, ignoreCase = true) ||
                    item.album.contains(q, ignoreCase = true)
            }
        }
        return when (sortOrder) {
            DeviceMediaSortOrder.NEWEST -> filtered.sortedByDescending { it.dateAddedSec }
            DeviceMediaSortOrder.NAME_ASC -> filtered.sortedBy { it.title.lowercase(Locale.ROOT) }
        }
    }

    private fun decodeScaledStream(bytes: ByteArray, maxSizePx: Int): Bitmap? = runCatching {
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

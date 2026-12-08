package com.island.dynamic.tools.downloader

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileInputStream
import java.io.IOException

data class SavedMediaResult(
    val displayName: String,
    val uriString: String,
    val sizeBytes: Long,
    val isAudio: Boolean,
    val durationSec: Long
)

object MediaStoreSaver {

    fun saveToPublicMediaStore(context: Context, source: File): SavedMediaResult {
        val name = source.name
        val mime = mimeOf(name)
        val audio = mime.startsWith("audio/")
        val durationSec = extractDurationSec(source)
        val sizeBytes = source.length()
        val resolver = context.contentResolver
        val collection = if (audio) {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }

        val uniqueDisplayName = uniqueName(resolver, collection, name)
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, uniqueDisplayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.DATE_ADDED, System.currentTimeMillis() / 1000L)
            if (Build.VERSION.SDK_INT >= 29) {
                val baseDir = if (audio) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_MOVIES
                put(MediaStore.MediaColumns.RELATIVE_PATH, "$baseDir/DynamicIsland")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            } else {
                @Suppress("DEPRECATION")
                val folder = File(
                    Environment.getExternalStoragePublicDirectory(
                        if (audio) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_MOVIES
                    ),
                    "DynamicIsland"
                )
                if (!folder.exists() && !folder.mkdirs()) {
                    throw IOException("Cannot create folder: $folder")
                }
                @Suppress("DEPRECATION")
                put(MediaStore.MediaColumns.DATA, File(folder, uniqueDisplayName).absolutePath)
            }
        }

        val uri: Uri = resolver.insert(collection, values)
            ?: throw IOException("Failed to insert MediaStore entry")

        var copied = false
        try {
            FileInputStream(source).use { ins ->
                resolver.openOutputStream(uri)?.use { out ->
                    val buf = ByteArray(128 * 1024)
                    while (true) {
                        val read = ins.read(buf)
                        if (read <= 0) break
                        out.write(buf, 0, read)
                    }
                    out.flush()
                    copied = true
                } ?: throw IOException("Failed opening output stream")
            }
        } finally {
            if (!copied) {
                runCatching { resolver.delete(uri, null, null) }
            }
        }

        if (Build.VERSION.SDK_INT >= 29) {
            val done = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            resolver.update(uri, done, null, null)
        }

        val shownName = values.getAsString(MediaStore.MediaColumns.DISPLAY_NAME) ?: uniqueDisplayName
        return SavedMediaResult(
            displayName = shownName,
            uriString = uri.toString(),
            sizeBytes = sizeBytes,
            isAudio = audio,
            durationSec = durationSec
        )
    }

    private fun extractDurationSec(file: File): Long = runCatching {
        val mmr = MediaMetadataRetriever()
        try {
            mmr.setDataSource(file.absolutePath)
            val ms = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            (ms / 1000L).coerceAtLeast(0L)
        } finally {
            mmr.release()
        }
    }.getOrDefault(0L)

    private fun uniqueName(resolver: ContentResolver, collection: Uri, name: String): String {
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var candidate = name
        for (i in 1 until 50) {
            if (!exists(resolver, collection, candidate)) return candidate
            candidate = "$base ($i)$ext"
        }
        return candidate
    }

    private fun exists(resolver: ContentResolver, collection: Uri, name: String): Boolean {
        return runCatching {
            resolver.query(
                collection,
                arrayOf(MediaStore.MediaColumns._ID),
                "${MediaStore.MediaColumns.DISPLAY_NAME}=?",
                arrayOf(name),
                null
            )?.use { c -> c.count > 0 } ?: false
        }.getOrDefault(false)
    }

    fun mimeOf(name: String): String {
        val lower = name.lowercase()
        return when {
            lower.endsWith(".mp3") -> "audio/mpeg"
            lower.endsWith(".m4a") -> "audio/mp4"
            lower.endsWith(".aac") -> "audio/aac"
            lower.endsWith(".opus") || lower.endsWith(".ogg") || lower.endsWith(".oga") -> "audio/ogg"
            lower.endsWith(".wav") -> "audio/wav"
            lower.endsWith(".flac") -> "audio/flac"
            lower.endsWith(".webm") -> "video/webm"
            lower.endsWith(".mkv") -> "video/x-matroska"
            lower.endsWith(".mov") -> "video/quicktime"
            lower.endsWith(".avi") -> "video/x-msvideo"
            lower.endsWith(".3gp") -> "video/3gpp"
            else -> "video/mp4"
        }
    }
}

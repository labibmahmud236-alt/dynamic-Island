package com.island.dynamic.tools.music

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/**
 * Lightweight in-memory thumbnail & album art LRU cache for smooth Compose rendering
 * and Android MediaSession / Dynamic Island artwork publishing without external image deps.
 */
object ArtworkCache {
    private val cache = object : LruCache<String, Bitmap>(6 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun peek(url: String): Bitmap? = if (url.isBlank()) null else cache.get(url)

    fun put(key: String, bitmap: Bitmap) {
        val clean = key.trim()
        if (clean.isNotBlank()) {
            cache.put(clean, bitmap)
        }
    }

    suspend fun loadBitmap(url: String, maxSizePx: Int = 512): Bitmap? {
        val clean = url.trim()
        if (clean.isBlank()) return null
        cache.get(clean)?.let { return it }
        if (!clean.startsWith("http://", ignoreCase = true) && !clean.startsWith("https://", ignoreCase = true)) {
            return null
        }
        return withContext(Dispatchers.IO) {
            cache.get(clean)?.let { return@withContext it }
            runCatching {
                val conn = (URL(clean).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8_000
                    readTimeout = 10_000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
                }
                val bytes = try {
                    if (conn.responseCode in 200..299) conn.inputStream.use { it.readBytes() } else null
                } finally {
                    conn.disconnect()
                }
                if (bytes == null || bytes.isEmpty()) return@runCatching null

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
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.also { bmp ->
                    cache.put(clean, bmp)
                }
            }.getOrNull()
        }
    }
}

package com.island.dynamic.tools.music

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Bounded 512 KB HTTP Range chunked DataSource for YouTube / GoogleVideo audio streams.
 *
 * GoogleVideo aggressively throttles unbounded single-connection GET requests (~34 KB/s)
 * and rejects unbounded requests on some clients with HTTP 403, whereas bounded 512 KB
 * HTTP Range chunks stream continuously at full CDN speed (>2 MB/s) with instant seeking.
 */
@OptIn(UnstableApi::class)
class ChunkedRangeHttpDataSource(
    private val userAgent: String,
    private val knownContentLength: Long = C.LENGTH_UNSET.toLong(),
    private val chunkSizeBytes: Long = DEFAULT_CHUNK_SIZE
) : BaseDataSource(/* isNetwork = */ true) {

    class Factory(
        private val userAgent: String,
        private val knownContentLength: Long = C.LENGTH_UNSET.toLong(),
        private val chunkSizeBytes: Long = DEFAULT_CHUNK_SIZE
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource = ChunkedRangeHttpDataSource(
            userAgent = userAgent,
            knownContentLength = knownContentLength,
            chunkSizeBytes = chunkSizeBytes
        )
    }

    private var activeDataSpec: DataSpec? = null
    private var currentUri: Uri? = null
    private var connection: HttpURLConnection? = null
    private var inputStream: InputStream? = null

    private var currentPosition: Long = 0L
    private var totalLength: Long = C.LENGTH_UNSET.toLong()
    private var bytesRemainingToDeliver: Long = C.LENGTH_UNSET.toLong()
    private var serverIgnoredRange: Boolean = false
    private var opened: Boolean = false

    override fun open(dataSpec: DataSpec): Long {
        activeDataSpec = dataSpec
        currentUri = dataSpec.uri
        currentPosition = dataSpec.position.coerceAtLeast(0L)
        totalLength = if (knownContentLength > 0L) knownContentLength else C.LENGTH_UNSET.toLong()
        bytesRemainingToDeliver = dataSpec.length
        serverIgnoredRange = false

        transferInitializing(dataSpec)
        openNextChunk(dataSpec)

        bytesRemainingToDeliver = when {
            dataSpec.length != C.LENGTH_UNSET.toLong() -> dataSpec.length
            totalLength > 0L -> (totalLength - currentPosition).coerceAtLeast(0L)
            else -> C.LENGTH_UNSET.toLong()
        }
        opened = true
        transferStarted(dataSpec)
        return bytesRemainingToDeliver
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemainingToDeliver == 0L) return C.RESULT_END_OF_INPUT
        if (totalLength > 0L && currentPosition >= totalLength) return C.RESULT_END_OF_INPUT

        val spec = activeDataSpec ?: return C.RESULT_END_OF_INPUT

        while (true) {
            val stream = inputStream
            if (stream == null) {
                if (serverIgnoredRange) return C.RESULT_END_OF_INPUT
                if (totalLength > 0L && currentPosition >= totalLength) return C.RESULT_END_OF_INPUT
                openNextChunk(spec)
                if (inputStream == null) return C.RESULT_END_OF_INPUT
                continue
            }

            val maxRead = if (bytesRemainingToDeliver != C.LENGTH_UNSET.toLong()) {
                minOf(length.toLong(), bytesRemainingToDeliver).toInt()
            } else {
                length
            }
            if (maxRead <= 0) return C.RESULT_END_OF_INPUT

            val read = try {
                stream.read(buffer, offset, maxRead)
            } catch (e: IOException) {
                closeCurrentChunk()
                throw HttpDataSource.HttpDataSourceException.createForIOException(
                    e,
                    spec,
                    HttpDataSource.HttpDataSourceException.TYPE_READ
                )
            }

            if (read == -1) {
                closeCurrentChunk()
                if (serverIgnoredRange) return C.RESULT_END_OF_INPUT
                if (totalLength > 0L && currentPosition >= totalLength) return C.RESULT_END_OF_INPUT
                if (bytesRemainingToDeliver == 0L) return C.RESULT_END_OF_INPUT
                // Seamlessly advance to next 512 KB chunk
                continue
            }

            currentPosition += read
            if (bytesRemainingToDeliver != C.LENGTH_UNSET.toLong()) {
                bytesRemainingToDeliver = (bytesRemainingToDeliver - read).coerceAtLeast(0L)
            }
            bytesTransferred(read)
            return read
        }
    }

    override fun getUri(): Uri? = currentUri

    override fun close() {
        closeCurrentChunk()
        if (opened) {
            opened = false
            transferEnded()
        }
        activeDataSpec = null
        currentUri = null
    }

    private fun openNextChunk(dataSpec: DataSpec) {
        closeCurrentChunk()
        if (totalLength > 0L && currentPosition >= totalLength) return

        val baseChunk = if (currentPosition == 0L) minOf(INITIAL_CHUNK_SIZE, chunkSizeBytes) else chunkSizeBytes
        val desiredSpan = if (bytesRemainingToDeliver != C.LENGTH_UNSET.toLong()) {
            minOf(baseChunk, bytesRemainingToDeliver)
        } else {
            baseChunk
        }
        val chunkEnd = if (totalLength > 0L) {
            minOf(currentPosition + desiredSpan - 1L, totalLength - 1L)
        } else {
            currentPosition + desiredSpan - 1L
        }
        if (chunkEnd < currentPosition) return

        val urlString = dataSpec.uri.toString()
        val conn = try {
            (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 20_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", userAgent)
                setRequestProperty("Accept-Encoding", "identity")
                setRequestProperty("Range", "bytes=$currentPosition-$chunkEnd")
            }
        } catch (e: IOException) {
            throw HttpDataSource.HttpDataSourceException.createForIOException(
                e,
                dataSpec,
                HttpDataSource.HttpDataSourceException.TYPE_OPEN
            )
        }

        val responseCode = try {
            conn.responseCode
        } catch (e: IOException) {
            conn.disconnect()
            throw HttpDataSource.HttpDataSourceException.createForIOException(
                e,
                dataSpec,
                HttpDataSource.HttpDataSourceException.TYPE_OPEN
            )
        }

        if (responseCode == 416) {
            // Reached end of media
            conn.disconnect()
            totalLength = currentPosition
            return
        }

        if (responseCode != 200 && responseCode != 206) {
            val responseMsg = conn.responseMessage
            val headers = conn.headerFields.orEmpty()
            conn.disconnect()
            throw HttpDataSource.InvalidResponseCodeException(
                responseCode,
                responseMsg,
                null,
                headers,
                dataSpec,
                ByteArray(0)
            )
        }

        // Parse total file size from Content-Range ("bytes start-end/TOTAL") or Content-Length
        val contentRange = conn.getHeaderField("Content-Range")
        val parsedTotal = parseTotalFromContentRange(contentRange)
        if (parsedTotal > 0L) {
            totalLength = parsedTotal
        } else if (responseCode == 200) {
            serverIgnoredRange = true
            val cl = conn.contentLengthLong
            if (cl > 0L) {
                totalLength = cl
            }
        }

        connection = conn
        inputStream = try {
            val stream = conn.inputStream
            if (serverIgnoredRange && currentPosition > 0L) {
                skipFully(stream, currentPosition)
            }
            stream
        } catch (e: IOException) {
            closeCurrentChunk()
            throw HttpDataSource.HttpDataSourceException.createForIOException(
                e,
                dataSpec,
                HttpDataSource.HttpDataSourceException.TYPE_OPEN
            )
        }
    }

    private fun closeCurrentChunk() {
        runCatching { inputStream?.close() }
        inputStream = null
        runCatching { connection?.disconnect() }
        connection = null
    }

    private fun skipFully(stream: InputStream, bytesToSkip: Long) {
        var remaining = bytesToSkip
        val scratch = ByteArray(4096)
        while (remaining > 0L) {
            val skipped = stream.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
            } else {
                val read = stream.read(scratch, 0, minOf(scratch.size.toLong(), remaining).toInt())
                if (read == -1) break
                remaining -= read
            }
        }
    }

    companion object {
        const val INITIAL_CHUNK_SIZE: Long = 192L * 1024L
        const val DEFAULT_CHUNK_SIZE: Long = 512L * 1024L

        internal fun parseTotalFromContentRange(header: String?): Long {
            if (header.isNullOrBlank()) return -1L
            val slash = header.lastIndexOf('/')
            if (slash < 0 || slash + 1 >= header.length) return -1L
            return header.substring(slash + 1).trim().toLongOrNull() ?: -1L
        }
    }
}

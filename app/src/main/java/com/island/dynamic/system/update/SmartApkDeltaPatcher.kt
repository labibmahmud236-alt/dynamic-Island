package com.island.dynamic.system.update

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.security.MessageDigest
import java.util.Locale

data class DeltaEntrySpec(
    val name: String,
    val dataOffset: Long,
    val dataLen: Long,
    val sha256: String
)

data class ApkDeltaManifest(
    val totalSize: Long,
    val apkSha256: String,
    val entries: List<DeltaEntrySpec>
)

data class DeltaPrepPlan(
    val totalApkBytes: Long,
    val reusedLocalBytes: Long,
    val networkFetchBytes: Long,
    val networkChunks: List<LongRange>,
    val expectedApkSha256: String
)

/**
 * Cryptographically verified On-Device Smart Delta APK Reconstructor.
 *
 * Reuses all unchanged native libraries, fonts, assets, and resources (~85–90% of the APK) directly
 * from the already-installed local APK (`context.applicationInfo.sourceDir`) at flash-storage speed,
 * and downloads ONLY the changed code/resources/signature ranges (~6–10 MB) over HTTP Range requests.
 *
 * The reconstructed file is verified against the full-file SHA-256 of the official signed APK so
 * Android's V2/V3 APK signature check and in-place PackageInstaller update succeed 100% natively.
 */
object SmartApkDeltaPatcher {

    internal const val MIN_REUSE_ENTRY_BYTES = 16L * 1024L // 16 KB
    private const val COALESCE_GAP_BYTES = 32L * 1024L     // Merge tiny <=32 KB gaps into single HTTP range
    private const val MAX_RANGE_CHUNK_BYTES = 1024L * 1024L // 1 MB max per parallel Range worker

    private const val EOCD_SIG = 0x06054b50
    private const val CD_SIG = 0x02014b50
    private const val LFH_SIG = 0x04034b50

    internal data class ZipPayloadSlice(
        val name: String,
        val dataOffset: Long,
        val dataLen: Long
    )

    fun parseManifestJson(rawJson: String): ApkDeltaManifest? = runCatching {
        val obj = JSONObject(rawJson)
        val totalSize = obj.optLong("totalSize", 0L)
        val apkSha256 = obj.optString("apkSha256").trim().lowercase(Locale.US)
        if (totalSize <= 0L || apkSha256.length != 64) return null

        val arr = obj.optJSONArray("entries") ?: JSONArray()
        val list = ArrayList<DeltaEntrySpec>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val name = item.optString("name")
            val off = item.optLong("dataOffset", -1L)
            val len = item.optLong("dataLen", -1L)
            val sha = item.optString("sha256").trim().lowercase(Locale.US)
            if (name.isNotBlank() && off >= 0L && len > 0L && off + len <= totalSize && sha.length == 64) {
                list.add(DeltaEntrySpec(name = name, dataOffset = off, dataLen = len, sha256 = sha))
            }
        }
        ApkDeltaManifest(totalSize = totalSize, apkSha256 = apkSha256, entries = list)
    }.getOrNull()

    fun generateDeltaManifestJson(apkFile: File, minEntryBytes: Long = MIN_REUSE_ENTRY_BYTES): String {
        val totalSize = apkFile.length()
        val fullSha = sha256OfSlice(apkFile, 0L, totalSize)
        val slices = indexZipPayloadSlices(apkFile, minEntryBytes)

        val entriesArr = JSONArray()
        slices.values
            .sortedBy { it.dataOffset }
            .forEach { s ->
                val entrySha = sha256OfSlice(apkFile, s.dataOffset, s.dataLen)
                entriesArr.put(
                    JSONObject().apply {
                        put("name", s.name)
                        put("dataOffset", s.dataOffset)
                        put("dataLen", s.dataLen)
                        put("sha256", entrySha)
                    }
                )
            }

        return JSONObject().apply {
            put("formatVersion", 1)
            put("totalSize", totalSize)
            put("apkSha256", fullSha)
            put("entries", entriesArr)
        }.toString()
    }

    /**
     * Pre-populates [partFile] with all matching unchanged ZIP payloads copied straight from
     * [installedApkFile] and returns the exact list of uncovered HTTP Range chunks to download.
     */
    fun prepareLocalSeedAndMissingRanges(
        installedApkFile: File,
        manifest: ApkDeltaManifest,
        partFile: File,
        isCancelled: () -> Boolean = { false }
    ): DeltaPrepPlan {
        if (!installedApkFile.isFile || installedApkFile.length() <= 0L) {
            throw IOException("Installed base APK unavailable for delta seeding")
        }

        val installedSlices = indexZipPayloadSlices(installedApkFile, minEntryBytes = 4096L)
        val coveredRanges = ArrayList<LongRange>()
        var reusedBytes = 0L

        RandomAccessFile(installedApkFile, "r").use { srcRaf ->
            RandomAccessFile(partFile, "rw").use { dstRaf ->
                dstRaf.setLength(manifest.totalSize)
                val srcChan = srcRaf.channel
                val dstChan = dstRaf.channel
                val buf = ByteArray(128 * 1024)

                // Sort target entries by offset and skip overlaps cleanly
                var lastCoveredEnd = -1L
                for (target in manifest.entries.sortedBy { it.dataOffset }) {
                    if (isCancelled()) throw IOException("Cancelled")
                    if (target.dataOffset <= lastCoveredEnd) continue
                    val local = installedSlices[target.name] ?: continue
                    if (local.dataLen != target.dataLen) continue
                    if (local.dataOffset + local.dataLen > installedApkFile.length()) continue

                    val localSha = sha256OfChannelSlice(srcChan, local.dataOffset, local.dataLen, buf)
                    if (!localSha.equals(target.sha256, ignoreCase = true)) continue

                    copyChannelSlice(
                        src = srcChan,
                        srcOffset = local.dataOffset,
                        dst = dstChan,
                        dstOffset = target.dataOffset,
                        length = target.dataLen,
                        buf = buf
                    )
                    val endInclusive = target.dataOffset + target.dataLen - 1L
                    coveredRanges.add(target.dataOffset..endInclusive)
                    lastCoveredEnd = endInclusive
                    reusedBytes += target.dataLen
                }
                dstChan.force(false)
            }
        }

        val rawUncovered = computeUncoveredIntervals(manifest.totalSize, coveredRanges)
        val coalesced = coalesceAndChunkIntervals(
            intervals = rawUncovered,
            maxGapBytes = COALESCE_GAP_BYTES,
            maxChunkBytes = MAX_RANGE_CHUNK_BYTES
        )
        val networkBytes = coalesced.sumOf { (it.last - it.first + 1L) }

        return DeltaPrepPlan(
            totalApkBytes = manifest.totalSize,
            reusedLocalBytes = (manifest.totalSize - networkBytes).coerceAtLeast(0L),
            networkFetchBytes = networkBytes,
            networkChunks = coalesced,
            expectedApkSha256 = manifest.apkSha256
        )
    }

    fun verifyFullFileSha256(file: File, expectedSha256: String): Boolean {
        if (!file.isFile) return false
        val actual = sha256OfSlice(file, 0L, file.length())
        return actual.equals(expectedSha256.trim(), ignoreCase = true)
    }

    internal fun computeUncoveredIntervals(
        totalSize: Long,
        sortedCovered: List<LongRange>
    ): List<LongRange> {
        if (totalSize <= 0L) return emptyList()
        val uncovered = ArrayList<LongRange>()
        var cursor = 0L
        for (cov in sortedCovered.sortedBy { it.first }) {
            if (cov.first > cursor) {
                uncovered.add(cursor..(cov.first - 1L))
            }
            if (cov.last + 1L > cursor) {
                cursor = cov.last + 1L
            }
        }
        if (cursor < totalSize) {
            uncovered.add(cursor..(totalSize - 1L))
        }
        return uncovered
    }

    internal fun coalesceAndChunkIntervals(
        intervals: List<LongRange>,
        maxGapBytes: Long = COALESCE_GAP_BYTES,
        maxChunkBytes: Long = MAX_RANGE_CHUNK_BYTES
    ): List<LongRange> {
        if (intervals.isEmpty()) return emptyList()
        val sorted = intervals.sortedBy { it.first }
        val merged = ArrayList<LongRange>()
        var curStart = sorted[0].first
        var curEnd = sorted[0].last
        for (i in 1 until sorted.size) {
            val next = sorted[i]
            val gap = next.first - curEnd - 1L
            if (gap <= maxGapBytes) {
                curEnd = maxOf(curEnd, next.last)
            } else {
                merged.add(curStart..curEnd)
                curStart = next.first
                curEnd = next.last
            }
        }
        merged.add(curStart..curEnd)

        val chunked = ArrayList<LongRange>()
        val step = maxChunkBytes.coerceAtLeast(64L * 1024L)
        for (range in merged) {
            var s = range.first
            while (s <= range.last) {
                val e = minOf(s + step - 1L, range.last)
                chunked.add(s..e)
                s = e + 1L
            }
        }
        return chunked
    }

    internal fun indexZipPayloadSlices(
        zipFile: File,
        minEntryBytes: Long = MIN_REUSE_ENTRY_BYTES
    ): Map<String, ZipPayloadSlice> {
        val result = HashMap<String, ZipPayloadSlice>()
        RandomAccessFile(zipFile, "r").use { raf ->
            val fileLen = raf.length()
            if (fileLen < 22L) return emptyMap()

            val searchLen = minOf(fileLen, 65_558L).toInt()
            val tailStart = fileLen - searchLen
            val tailBuf = ByteArray(searchLen)
            raf.seek(tailStart)
            raf.readFully(tailBuf)

            var eocdPos = -1
            for (i in searchLen - 22 downTo 0) {
                val sig = readLeInt(tailBuf, i)
                if (sig == EOCD_SIG) {
                    eocdPos = i
                    break
                }
            }
            if (eocdPos < 0) return emptyMap()

            val totalEntries = readLeUShort(tailBuf, eocdPos + 10)
            val cdSize = readLeUInt(tailBuf, eocdPos + 12)
            val cdOffset = readLeUInt(tailBuf, eocdPos + 16)
            if (cdOffset < 0L || cdSize <= 0L || cdOffset + cdSize > fileLen || cdSize > 32L * 1024L * 1024L) {
                return emptyMap()
            }

            val cdBytes = ByteArray(cdSize.toInt())
            raf.seek(cdOffset)
            raf.readFully(cdBytes)

            val lfhBuf = ByteArray(30)
            var ptr = 0
            for (entryIdx in 0 until totalEntries) {
                if (ptr + 46 > cdBytes.size) break
                if (readLeInt(cdBytes, ptr) != CD_SIG) break

                val compSize = readLeUInt(cdBytes, ptr + 20)
                val nameLen = readLeUShort(cdBytes, ptr + 28)
                val extraLen = readLeUShort(cdBytes, ptr + 30)
                val commentLen = readLeUShort(cdBytes, ptr + 32)
                val lfhOffset = readLeUInt(cdBytes, ptr + 42)

                if (ptr + 46 + nameLen > cdBytes.size) break
                val name = String(cdBytes, ptr + 46, nameLen, Charsets.UTF_8)
                ptr += 46 + nameLen + extraLen + commentLen

                if (compSize < minEntryBytes) continue
                if (lfhOffset < 0L || lfhOffset + 30L > fileLen) continue

                raf.seek(lfhOffset)
                raf.readFully(lfhBuf)
                if (readLeInt(lfhBuf, 0) != LFH_SIG) continue
                val lfhNameLen = readLeUShort(lfhBuf, 26)
                val lfhExtraLen = readLeUShort(lfhBuf, 28)
                val dataOffset = lfhOffset + 30L + lfhNameLen + lfhExtraLen
                if (dataOffset >= 0L && dataOffset + compSize <= fileLen) {
                    result[name] = ZipPayloadSlice(
                        name = name,
                        dataOffset = dataOffset,
                        dataLen = compSize
                    )
                }
            }
        }
        return result
    }

    internal fun sha256OfSlice(file: File, offset: Long, length: Long): String {
        RandomAccessFile(file, "r").use { raf ->
            return sha256OfChannelSlice(raf.channel, offset, length, ByteArray(128 * 1024))
        }
    }

    private fun sha256OfChannelSlice(
        channel: FileChannel,
        offset: Long,
        length: Long,
        buf: ByteArray
    ): String {
        val md = MessageDigest.getInstance("SHA-256")
        var rem = length
        var pos = offset
        while (rem > 0L) {
            val toRead = minOf(buf.size.toLong(), rem).toInt()
            val bb = ByteBuffer.wrap(buf, 0, toRead)
            var got = 0
            while (bb.hasRemaining()) {
                val r = channel.read(bb, pos + got)
                if (r <= 0) throw IOException("Unexpected EOF hashing slice")
                got += r
            }
            md.update(buf, 0, got)
            pos += got
            rem -= got
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun copyChannelSlice(
        src: FileChannel,
        srcOffset: Long,
        dst: FileChannel,
        dstOffset: Long,
        length: Long,
        buf: ByteArray
    ) {
        var rem = length
        var sPos = srcOffset
        var dPos = dstOffset
        while (rem > 0L) {
            val chunk = minOf(buf.size.toLong(), rem).toInt()
            val rBuf = ByteBuffer.wrap(buf, 0, chunk)
            var readTotal = 0
            while (rBuf.hasRemaining()) {
                val r = src.read(rBuf, sPos + readTotal)
                if (r <= 0) throw IOException("Unexpected EOF reading installed APK")
                readTotal += r
            }
            val wBuf = ByteBuffer.wrap(buf, 0, readTotal)
            while (wBuf.hasRemaining()) {
                val w = dst.write(wBuf, dPos)
                if (w <= 0) throw IOException("Disk write stalled seeding delta")
                dPos += w
            }
            sPos += readTotal
            rem -= readTotal
        }
    }

    private fun readLeInt(buf: ByteArray, off: Int): Int =
        ByteBuffer.wrap(buf, off, 4).order(ByteOrder.LITTLE_ENDIAN).int

    private fun readLeUInt(buf: ByteArray, off: Int): Long =
        readLeInt(buf, off).toLong() and 0xFFFFFFFFL

    private fun readLeUShort(buf: ByteArray, off: Int): Int =
        ByteBuffer.wrap(buf, off, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xFFFF
}

package com.island.dynamic.tools.converter

import android.media.ExifInterface
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.EncryptionMethod
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import kotlin.math.max

data class FileChecksumResult(
    val md5: String,
    val sha1: String,
    val sha256: String,
    val byteSize: Long
)

data class FileDiffResult(
    val identical: Boolean,
    val totalLinesA: Int,
    val totalLinesB: Int,
    val addedLines: Int,
    val removedLines: Int,
    val previewLines: List<String>
)

data class PhotoDateEntry(
    val fileName: String,
    val exifDateTime: String?,
    val suggestedPrefix: String
)

/**
 * Pure utilities + Zip4j/ExifInterface helpers backing the Converter "Actions" sub-tab:
 * - ZIP, Unzip, Password-protected ZIP
 * - MD5 / SHA-1 / SHA-256 Checksums
 * - Text/File diff comparison
 * - CSV / TSV / DOCX / MD table extraction to copyable text
 * - EXIF photo date extraction & non-destructive batch rename
 */
object FileActionsToolkit {

    fun zipFiles(files: List<File>, outZip: File, password: String? = null) {
        if (outZip.exists()) outZip.delete()
        val zip = if (!password.isNullOrEmpty()) {
            ZipFile(outZip, password.toCharArray())
        } else {
            ZipFile(outZip)
        }
        zip.use { zf ->
            val params = ZipParameters().apply {
                if (!password.isNullOrEmpty()) {
                    isEncryptFiles = true
                    encryptionMethod = EncryptionMethod.AES
                }
            }
            files.forEach { file ->
                if (file.isDirectory) zf.addFolder(file, params) else zf.addFile(file, params)
            }
        }
    }

    fun unzipArchive(zipFile: File, destDir: File, password: String? = null) {
        destDir.mkdirs()
        val zf = if (!password.isNullOrEmpty()) {
            ZipFile(zipFile, password.toCharArray())
        } else {
            ZipFile(zipFile)
        }
        zf.use { it.extractAll(destDir.absolutePath) }
    }

    fun computeChecksums(input: InputStream): FileChecksumResult {
        val md5 = MessageDigest.getInstance("MD5")
        val sha1 = MessageDigest.getInstance("SHA-1")
        val sha256 = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(16384)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            total += n
            md5.update(buf, 0, n)
            sha1.update(buf, 0, n)
            sha256.update(buf, 0, n)
        }
        return FileChecksumResult(
            md5 = md5.digest().toHex(),
            sha1 = sha1.digest().toHex(),
            sha256 = sha256.digest().toHex(),
            byteSize = total
        )
    }

    fun compareTextOrBytes(bytesA: ByteArray, bytesB: ByteArray): FileDiffResult {
        if (bytesA.contentEquals(bytesB)) {
            val lines = DocumentCodecs.decodeUtfText(bytesA).lines().size
            return FileDiffResult(
                identical = true,
                totalLinesA = lines,
                totalLinesB = lines,
                addedLines = 0,
                removedLines = 0,
                previewLines = listOf("Files are byte-for-byte identical (${bytesA.size} bytes).")
            )
        }
        val linesA = DocumentCodecs.decodeUtfText(bytesA).replace("\r\n", "\n").lines()
        val linesB = DocumentCodecs.decodeUtfText(bytesB).replace("\r\n", "\n").lines()
        val maxLen = max(linesA.size, linesB.size)
        val preview = mutableListOf<String>()
        var added = 0
        var removed = 0
        for (i in 0 until maxLen) {
            val a = linesA.getOrNull(i)
            val b = linesB.getOrNull(i)
            if (a != b) {
                if (a != null) {
                    removed++
                    if (preview.size < 40) preview.add("- L${i + 1}: $a")
                }
                if (b != null) {
                    added++
                    if (preview.size < 40) preview.add("+ L${i + 1}: $b")
                }
            }
        }
        return FileDiffResult(
            identical = false,
            totalLinesA = linesA.size,
            totalLinesB = linesB.size,
            addedLines = added,
            removedLines = removed,
            previewLines = preview
        )
    }

    fun extractCopyableTable(fileName: String, bytes: ByteArray): String {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        if (ext == "docx") {
            val doc = DocumentCodecs.readDocx(bytes, fileName)
            val tables = doc.blocks.filterIsInstance<DocumentBlock.TableBlock>()
            if (tables.isNotEmpty()) {
                return tables.joinToString("\n\n") { tbl ->
                    tbl.rows.joinToString("\n") { it.joinToString("\t") }
                }
            }
            return doc.plainTextSummary()
        }
        val text = DocumentCodecs.decodeUtfText(bytes).trim()
        val lines = text.lines()
        // Format CSV or Markdown table cleanly as tab-separated spreadsheet-pasteable text
        return lines.mapNotNull { line ->
            val t = line.trim()
            if (t.isEmpty() || t.matches(Regex("""^\|?[\s:\-|]+\|?$"""))) return@mapNotNull null
            when {
                t.startsWith("|") && t.endsWith("|") ->
                    t.removePrefix("|").removeSuffix("|").split('|').joinToString("\t") { it.trim() }
                t.contains(',') && !t.contains('\t') ->
                    parseCsvRow(t).joinToString("\t")
                else -> t
            }
        }.joinToString("\n")
    }

    private fun parseCsvRow(line: String): List<String> {
        val cells = mutableListOf<String>()
        val cur = StringBuilder()
        var inQuotes = false
        for (ch in line) {
            when {
                ch == '"' -> inQuotes = !inQuotes
                ch == ',' && !inQuotes -> {
                    cells.add(cur.toString().trim())
                    cur.clear()
                }
                else -> cur.append(ch)
            }
        }
        cells.add(cur.toString().trim())
        return cells
    }

    fun readPhotoExifDate(fileName: String, input: InputStream, fallbackMs: Long): PhotoDateEntry {
        val rawDate = runCatching {
            val exif = ExifInterface(input)
            exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                ?: exif.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED)
                ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
        }.getOrNull()

        val prefix = if (!rawDate.isNullOrBlank()) {
            // Standard EXIF format: "2026:12:04 14:32:21" -> "2026-12-04_143221"
            rawDate.trim().replaceFirst(':', '-').replaceFirst(':', '-')
                .replace(' ', '_').replace(":", "")
        } else {
            val sdf = java.text.SimpleDateFormat("yyyy-MM-dd_HHmmss", java.util.Locale.US)
            sdf.format(java.util.Date(fallbackMs))
        }
        return PhotoDateEntry(
            fileName = fileName,
            exifDateTime = rawDate,
            suggestedPrefix = prefix
        )
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
}

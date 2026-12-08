package com.island.dynamic.tools.converter

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.app.NotificationCompat
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.island.dynamic.R
import com.island.dynamic.core.logging.CrashLogger
import com.island.dynamic.data.repository.IslandStateCoordinator
import com.island.dynamic.data.repository.SettingsRepository
import com.island.dynamic.domain.model.ConversionFileTask
import com.island.dynamic.domain.model.ConversionStatus
import com.island.dynamic.domain.model.LiveActivityItem
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class ConversionOptions(
    val imageQuality: Int = 88,
    val imageMaxWidthPx: Int = 0, // 0 = original dimensions
    val audioBitrateKbps: Int = 192,
    val videoTargetHeightPx: Int = 0, // 0 = preserve
    val videoTrimStartMs: Long = 0L,
    val videoTrimEndMs: Long = 0L,
    val enableOcrOnPdfAndImages: Boolean = true,
    val preferDevanagariOcr: Boolean = false
)

data class ConverterUiState(
    val tasks: List<ConversionFileTask> = emptyList(),
    val options: ConversionOptions = ConversionOptions(),
    val recentFiles: List<ConversionFileTask> = emptyList(),
    val isBatchRunning: Boolean = false,
    val actionStatusMessage: String? = null,
    val checksumResult: FileChecksumResult? = null,
    val diffResult: FileDiffResult? = null,
    val photoDates: List<PhotoDateEntry> = emptyList(),
    val activeWorkId: String? = null
)

@Singleton
class ConversionManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val coordinator: IslandStateCoordinator,
    private val crashLogger: CrashLogger
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(ConverterUiState())
    val state: StateFlow<ConverterUiState> = _state.asStateFlow()

    fun addUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        scope.launch {
            val newTasks = uris.mapNotNull { uri ->
                runCatching {
                    runCatching {
                        context.contentResolver.takePersistableUriPermission(
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION
                        )
                    }
                    val (name, size) = queryDisplayNameAndSize(uri)
                    val mime = context.contentResolver.getType(uri)
                    val fmt = ConversionFormat.detect(name, mime)
                    // Copy incoming shared/content URI into staging cache so delayed WorkManager always keeps read access
                    val staged = copyUriToStagingCache(uri, name)
                    ConversionFileTask(
                        id = UUID.randomUUID().toString(),
                        sourceUri = Uri.fromFile(staged).toString(),
                        fileName = name,
                        fileSizeBytes = if (size > 0L) size else staged.length(),
                        inputFormatId = fmt?.id ?: "unknown"
                    )
                }.onFailure {
                    crashLogger.logError("Converter", "Failed to add URI $uri", it)
                }.getOrNull()
            }
            if (newTasks.isNotEmpty()) {
                _state.update { cur ->
                    val existing = cur.tasks.filterNot { old ->
                        newTasks.any { it.fileName == old.fileName && it.fileSizeBytes == old.fileSizeBytes && old.status == ConversionStatus.WAITING }
                    }
                    val merged = existing + newTasks
                    val recents = (newTasks + cur.recentFiles).distinctBy { it.fileName + it.fileSizeBytes }.take(12)
                    cur.copy(tasks = merged, recentFiles = recents, actionStatusMessage = null)
                }
            }
        }
    }

    fun addTextSnippet(title: String, content: String, ext: String = "txt"): ConversionFileTask {
        val safeBase = title.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "note" }
        val file = File(ensureStagingDir(), "${safeBase}_${System.currentTimeMillis()}.$ext")
        file.writeText(content, Charsets.UTF_8)
        val task = ConversionFileTask(
            id = UUID.randomUUID().toString(),
            sourceUri = Uri.fromFile(file).toString(),
            fileName = file.name,
            fileSizeBytes = file.length(),
            inputFormatId = ConversionFormat.detect(file.name)?.id ?: "txt"
        )
        _state.update { cur -> cur.copy(tasks = cur.tasks + task) }
        return task
    }

    fun addFromClipboard() {
        val cm = context.getSystemService(ClipboardManager::class.java) ?: return
        val clip = cm.primaryClip ?: return
        val item = clip.getItemAt(0) ?: return
        val uri = item.uri
        if (uri != null) {
            addUris(listOf(uri))
            return
        }
        val text = item.coerceToText(context)?.toString().orEmpty()
        if (text.isNotBlank()) {
            addTextSnippet("clipboard_${System.currentTimeMillis() % 10000}", text, "txt")
        } else {
            _state.update { it.copy(actionStatusMessage = "Clipboard has no text or file URI.") }
        }
    }

    fun setTaskTargetFormat(taskId: String, formatId: String) {
        _state.update { cur ->
            cur.copy(
                tasks = cur.tasks.map { t ->
                    if (t.id == taskId) t.copy(targetFormatId = formatId, status = ConversionStatus.WAITING, errorMessage = null)
                    else t
                }
            )
        }
    }

    fun setTargetFormatForAllWaiting(formatId: String) {
        _state.update { cur ->
            cur.copy(
                tasks = cur.tasks.map { t ->
                    val inputFmt = ConversionFormat.fromId(t.inputFormatId)
                    val targetFmt = ConversionFormat.fromId(formatId)
                    if (targetFmt != null && targetFmt in ConversionFormat.validTargetFormats(inputFmt)) {
                        t.copy(targetFormatId = formatId, status = ConversionStatus.WAITING, errorMessage = null)
                    } else {
                        t
                    }
                }
            )
        }
    }

    fun updateOptions(transform: (ConversionOptions) -> ConversionOptions) {
        _state.update { it.copy(options = transform(it.options)) }
    }

    fun removeTask(taskId: String) {
        _state.update { it.copy(tasks = it.tasks.filterNot { t -> t.id == taskId }) }
    }

    fun clearFinished() {
        _state.update { cur ->
            cur.copy(tasks = cur.tasks.filter { it.status == ConversionStatus.WAITING || it.status == ConversionStatus.WORKING })
        }
    }

    fun startBatchConversion() {
        val ready = _state.value.tasks.filter { it.targetFormatId != null && it.status != ConversionStatus.WORKING }
        if (ready.isEmpty()) return

        val req = OneTimeWorkRequestBuilder<ConversionWorker>()
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
        _state.update {
            it.copy(
                isBatchRunning = true,
                activeWorkId = req.id.toString(),
                actionStatusMessage = null
            )
        }
        WorkManager.getInstance(context).enqueue(req)
    }

    fun cancelBatch() {
        val workId = _state.value.activeWorkId?.let { runCatching { UUID.fromString(it) }.getOrNull() }
        if (workId != null) {
            WorkManager.getInstance(context).cancelWorkById(workId)
        }
        _state.update { cur ->
            cur.copy(
                isBatchRunning = false,
                activeWorkId = null,
                tasks = cur.tasks.map { t ->
                    if (t.status == ConversionStatus.WORKING || t.status == ConversionStatus.WAITING) {
                        t.copy(status = ConversionStatus.CANCELLED)
                    } else {
                        t
                    }
                }
            )
        }
        coordinator.removeLiveActivity("converter_batch")
    }

    internal suspend fun executeBatchQueue(onProgressUpdate: suspend (done: Int, total: Int, title: String) -> Unit) {
        val snapshot = _state.value.tasks.filter {
            it.targetFormatId != null && (it.status == ConversionStatus.WAITING || it.status == ConversionStatus.ERROR)
        }
        if (snapshot.isEmpty()) {
            _state.update { it.copy(isBatchRunning = false) }
            return
        }
        val total = snapshot.size
        var completed = 0

        for (task in snapshot) {
            if (!_state.value.isBatchRunning) break
            updateTask(task.id) { it.copy(status = ConversionStatus.WORKING, progress = 0.2f, errorMessage = null) }
            coordinator.upsertLiveActivity(
                LiveActivityItem.ExternalLiveActivity(
                    id = "converter_batch",
                    sourcePackage = context.packageName,
                    title = "Converting ${task.fileName}",
                    subtitle = "${completed + 1}/$total → ${task.targetFormatId?.uppercase()}",
                    progressFraction = (completed.toFloat() / total).coerceIn(0.05f, 0.99f),
                    badgeText = "${completed}/$total",
                    accentColorArgb = 0xFF22C55E
                )
            )
            onProgressUpdate(completed, total, task.fileName)

            val res = runCatching { convertSingleTask(task, _state.value.options) }
            completed++
            if (res.isSuccess) {
                val (outUri, displayPath) = res.getOrThrow()
                updateTask(task.id) {
                    it.copy(
                        status = ConversionStatus.DONE,
                        progress = 1f,
                        outputUri = outUri.toString(),
                        outputDisplayPath = displayPath,
                        errorMessage = null
                    )
                }
            } else {
                val err = res.exceptionOrNull()?.message ?: "Conversion failed"
                crashLogger.logError("Converter", "Task failed for ${task.fileName}", res.exceptionOrNull())
                updateTask(task.id) {
                    it.copy(
                        status = ConversionStatus.ERROR,
                        progress = 0f,
                        errorMessage = err
                    )
                }
            }
        }

        _state.update { it.copy(isBatchRunning = false, activeWorkId = null) }
        coordinator.upsertLiveActivity(
            LiveActivityItem.ExternalLiveActivity(
                id = "converter_batch",
                sourcePackage = context.packageName,
                title = "Files Converted",
                subtitle = "$completed/$total complete",
                progressFraction = 1f,
                badgeText = "Done",
                accentColorArgb = 0xFF22C55E,
                expiresAtMs = System.currentTimeMillis() + 6_000L
            )
        )
    }

    private fun updateTask(id: String, transform: (ConversionFileTask) -> ConversionFileTask) {
        _state.update { cur ->
            cur.copy(tasks = cur.tasks.map { if (it.id == id) transform(it) else it })
        }
    }

    private suspend fun convertSingleTask(
        task: ConversionFileTask,
        opts: ConversionOptions
    ): Pair<Uri, String> = withContext(Dispatchers.IO) {
        val inFile = resolveLocalFile(Uri.parse(task.sourceUri))
        val inFmt = ConversionFormat.fromId(task.inputFormatId)
            ?: throw IllegalArgumentException("Unrecognized input format: ${task.fileName}")
        val outFmt = ConversionFormat.fromId(task.targetFormatId)
            ?: throw IllegalArgumentException("Select a target output format first")

        val baseTitle = task.fileName.substringBeforeLast('.')
        // PDF -> PNG/JPG exports multi-page ZIP bundle
        val actualExt = if (inFmt == ConversionFormat.PDF &&
            (outFmt == ConversionFormat.PNG || outFmt == ConversionFormat.JPG)
        ) {
            "zip"
        } else {
            outFmt.ext
        }
        val actualMime = if (actualExt == "zip") "application/zip" else outFmt.mimeType
        val tempOut = File(ensureStagingDir(), "out_${UUID.randomUUID()}.$actualExt")

        try {
            when {
                inFmt.category == ConversionCategory.DOCUMENT && outFmt.category == ConversionCategory.DOCUMENT -> {
                    val doc = when (inFmt) {
                        ConversionFormat.TXT -> DocumentCodecs.readTxt(inFile.readBytes(), baseTitle)
                        ConversionFormat.MD -> DocumentCodecs.readMarkdown(inFile.readBytes(), baseTitle)
                        ConversionFormat.HTML -> DocumentCodecs.readHtml(inFile.readBytes(), baseTitle)
                        ConversionFormat.DOCX -> DocumentCodecs.readDocx(inFile.readBytes(), baseTitle)
                        ConversionFormat.ODT -> DocumentCodecs.readOdt(inFile.readBytes(), baseTitle)
                        ConversionFormat.RTF -> DocumentCodecs.readRtf(inFile.readBytes(), baseTitle)
                        ConversionFormat.EPUB -> DocumentCodecs.readEpub(inFile.readBytes(), baseTitle)
                        ConversionFormat.DOC -> DocumentCodecs.readDocBestEffort(inFile.readBytes(), baseTitle)
                        ConversionFormat.PDF -> PdfAndOcrEngine.readPdfToStructured(
                            context, inFile, baseTitle, enableOcrFallback = opts.enableOcrOnPdfAndImages
                        ).first
                        else -> throw IllegalArgumentException("Unsupported input: $inFmt")
                    }
                    FileOutputStream(tempOut).use { fos ->
                        when (outFmt) {
                            ConversionFormat.TXT -> DocumentCodecs.writeTxt(doc, fos)
                            ConversionFormat.MD -> DocumentCodecs.writeMarkdown(doc, fos)
                            ConversionFormat.HTML -> DocumentCodecs.writeHtml(doc, fos)
                            ConversionFormat.DOCX -> DocumentCodecs.writeDocx(doc, fos)
                            ConversionFormat.DOC -> DocumentCodecs.writeRtf(doc, fos) // Word-openable rich .doc fallback
                            ConversionFormat.ODT -> DocumentCodecs.writeOdt(doc, fos)
                            ConversionFormat.RTF -> DocumentCodecs.writeRtf(doc, fos)
                            ConversionFormat.EPUB -> DocumentCodecs.writeEpub(doc, fos)
                            ConversionFormat.PDF -> PdfAndOcrEngine.writeStructuredPdf(context, doc, fos)
                            else -> throw IllegalArgumentException("Unsupported target: $outFmt")
                        }
                    }
                }
                inFmt == ConversionFormat.PDF && (outFmt == ConversionFormat.PNG || outFmt == ConversionFormat.JPG) -> {
                    FileOutputStream(tempOut).use { fos ->
                        PdfAndOcrEngine.pdfToImagesZip(inFile, outFmt, opts.imageQuality, fos)
                    }
                }
                inFmt.category == ConversionCategory.IMAGE && outFmt == ConversionFormat.PDF -> {
                    FileOutputStream(tempOut).use { fos ->
                        PdfAndOcrEngine.imagesToPdf(listOf(inFile), fos)
                    }
                }
                inFmt.category == ConversionCategory.IMAGE && outFmt.category == ConversionCategory.IMAGE -> {
                    convertImageFile(inFile, outFmt, tempOut, opts)
                }
                inFmt.category == ConversionCategory.IMAGE && outFmt == ConversionFormat.TXT -> {
                    val bmp = PdfAndOcrEngine.decodeBoundedBitmap(inFile, maxDim = 2200)
                        ?: throw IllegalArgumentException("Failed to decode image for OCR")
                    val text = try {
                        PdfAndOcrEngine.recognizeTextFromBitmap(bmp, preferDevanagari = opts.preferDevanagariOcr)
                    } finally {
                        bmp.recycle()
                    }
                    tempOut.writeText(text, Charsets.UTF_8)
                }
                inFmt.category == ConversionCategory.IMAGE && outFmt == ConversionFormat.DOCX -> {
                    val bmp = PdfAndOcrEngine.decodeBoundedBitmap(inFile, maxDim = 2200)
                        ?: throw IllegalArgumentException("Failed to decode image for OCR")
                    val text = try {
                        PdfAndOcrEngine.recognizeTextFromBitmap(bmp, preferDevanagari = opts.preferDevanagariOcr)
                    } finally {
                        bmp.recycle()
                    }
                    val doc = DocumentCodecs.parsePlainTextHeuristic(text, baseTitle)
                    FileOutputStream(tempOut).use { DocumentCodecs.writeDocx(doc, it) }
                }
                inFmt.category == ConversionCategory.AUDIO && outFmt.category == ConversionCategory.AUDIO -> {
                    MediaConverter.convertAudio(inFile, outFmt, tempOut, opts.audioBitrateKbps)
                }
                inFmt.category == ConversionCategory.VIDEO -> {
                    MediaConverter.convertVideo(
                        context = context,
                        inputFile = inFile,
                        targetFormat = outFmt,
                        outputFile = tempOut,
                        audioBitrateKbps = opts.audioBitrateKbps,
                        targetHeightPx = opts.videoTargetHeightPx.takeIf { it > 0 },
                        trimStartMs = opts.videoTrimStartMs,
                        trimEndMs = opts.videoTrimEndMs
                    )
                }
                else -> throw IllegalArgumentException("Conversion ${inFmt.label} → ${outFmt.label} is not supported")
            }

            saveOutputFileNonDestructive(baseTitle, actualExt, actualMime, tempOut)
        } finally {
            tempOut.delete()
        }
    }

    private fun convertImageFile(
        inFile: File,
        outFmt: ConversionFormat,
        outFile: File,
        opts: ConversionOptions
    ) {
        val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching {
                val src = ImageDecoder.createSource(inFile)
                ImageDecoder.decodeBitmap(src) { decoder, _, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
            }.getOrNull()
        } else {
            null
        } ?: PdfAndOcrEngine.decodeBoundedBitmap(inFile, maxDim = 3000)
            ?: throw IllegalArgumentException("Cannot decode image: ${inFile.name}")

        val resized = if (opts.imageMaxWidthPx in 64 until raw.width) {
            val aspect = raw.height.toFloat() / raw.width.coerceAtLeast(1)
            val targetH = (opts.imageMaxWidthPx * aspect).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(raw, opts.imageMaxWidthPx, targetH, true).also {
                if (it !== raw) raw.recycle()
            }
        } else {
            raw
        }

        try {
            FileOutputStream(outFile).use { fos ->
                when (outFmt) {
                    ConversionFormat.PNG -> resized.compress(Bitmap.CompressFormat.PNG, 100, fos)
                    ConversionFormat.JPG -> resized.compress(Bitmap.CompressFormat.JPEG, opts.imageQuality.coerceIn(10, 100), fos)
                    ConversionFormat.WEBP -> {
                        @Suppress("DEPRECATION")
                        val fmt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            Bitmap.CompressFormat.WEBP_LOSSY
                        } else {
                            Bitmap.CompressFormat.WEBP
                        }
                        resized.compress(fmt, opts.imageQuality.coerceIn(10, 100), fos)
                    }
                    ConversionFormat.BMP -> {
                        val pixels = IntArray(resized.width * resized.height)
                        resized.getPixels(pixels, 0, resized.width, 0, 0, resized.width, resized.height)
                        BmpAndGifCodecs.writeBmp(resized.width, resized.height, pixels, fos)
                    }
                    ConversionFormat.GIF -> {
                        val pixels = IntArray(resized.width * resized.height)
                        resized.getPixels(pixels, 0, resized.width, 0, 0, resized.width, resized.height)
                        BmpAndGifCodecs.writeGif(resized.width, resized.height, listOf(pixels), out = fos)
                    }
                    else -> throw IllegalArgumentException("Cannot encode target image format ${outFmt.label}")
                }
            }
        } finally {
            resized.recycle()
        }
    }

    // --- Tidy/Edit PDF & Actions Public Helpers ---

    fun runTidyAction(actionName: String, block: suspend () -> Pair<Uri, String>) {
        scope.launch {
            _state.update { it.copy(isBatchRunning = true, actionStatusMessage = "$actionName...") }
            runCatching { block() }.onSuccess { (_, path) ->
                _state.update { it.copy(isBatchRunning = false, actionStatusMessage = "Saved: $path") }
            }.onFailure { t ->
                crashLogger.logError("ConverterTidy", "$actionName failed", t)
                _state.update { it.copy(isBatchRunning = false, actionStatusMessage = "Error: ${t.message}") }
            }
        }
    }

    suspend fun mergeSelectedPdfs(): Pair<Uri, String> = withContext(Dispatchers.IO) {
        val pdfFiles = _state.value.tasks
            .filter { it.inputFormatId == "pdf" }
            .map { resolveLocalFile(Uri.parse(it.sourceUri)) }
        require(pdfFiles.size >= 2) { "Add at least 2 PDF files to merge" }
        val tmp = File(ensureStagingDir(), "merged_${System.nanoTime()}.pdf")
        try {
            PdfAndOcrEngine.mergePdfs(context, pdfFiles, tmp)
            saveOutputFileNonDestructive(pdfFiles.first().nameWithoutExtension + "_merged", "pdf", "application/pdf", tmp)
        } finally {
            tmp.delete()
        }
    }

    suspend fun mergeSelectedImagesToPdf(): Pair<Uri, String> = withContext(Dispatchers.IO) {
        val imgFiles = _state.value.tasks
            .filter { ConversionFormat.fromId(it.inputFormatId)?.category == ConversionCategory.IMAGE }
            .map { resolveLocalFile(Uri.parse(it.sourceUri)) }
        require(imgFiles.isNotEmpty()) { "Add at least 1 image" }
        val tmp = File(ensureStagingDir(), "images_${System.nanoTime()}.pdf")
        try {
            FileOutputStream(tmp).use { PdfAndOcrEngine.imagesToPdf(imgFiles, it) }
            saveOutputFileNonDestructive("images_bundle", "pdf", "application/pdf", tmp)
        } finally {
            tmp.delete()
        }
    }

    suspend fun splitFirstPdf(rangeSpec: String): Pair<Uri, String> = withContext(Dispatchers.IO) {
        val first = _state.value.tasks.firstOrNull { it.inputFormatId == "pdf" }
            ?: throw IllegalArgumentException("Select a PDF file first")
        val inFile = resolveLocalFile(Uri.parse(first.sourceUri))
        val tmp = File(ensureStagingDir(), "split_${System.nanoTime()}.pdf")
        try {
            PdfAndOcrEngine.splitPdf(context, inFile, rangeSpec, tmp)
            saveOutputFileNonDestructive(first.fileName.substringBeforeLast('.') + "_split", "pdf", "application/pdf", tmp)
        } finally {
            tmp.delete()
        }
    }

    suspend fun rotateOrCompressOrStripOrLockPdf(
        mode: String,
        rotateDeg: Int = 90,
        qualityPct: Int = 70,
        password: String = ""
    ): Pair<Uri, String> = withContext(Dispatchers.IO) {
        val first = _state.value.tasks.firstOrNull { it.inputFormatId == "pdf" }
            ?: throw IllegalArgumentException("Select a PDF file first")
        val inFile = resolveLocalFile(Uri.parse(first.sourceUri))
        val base = first.fileName.substringBeforeLast('.')
        val tmp = File(ensureStagingDir(), "tidy_${System.nanoTime()}.${if (mode == "extract_images") "zip" else "pdf"}")
        try {
            when (mode) {
                "rotate" -> {
                    PdfAndOcrEngine.rotateAndReorderPdf(context, inFile, null, rotateDeg, tmp)
                    saveOutputFileNonDestructive("${base}_rotated", "pdf", "application/pdf", tmp)
                }
                "compress" -> {
                    PdfAndOcrEngine.compressPdf(inFile, qualityPct, tmp)
                    saveOutputFileNonDestructive("${base}_compressed", "pdf", "application/pdf", tmp)
                }
                "extract_images" -> {
                    val count = PdfAndOcrEngine.extractImagesFromPdfToZip(context, inFile, tmp)
                    if (count == 0) throw IllegalStateException("No embedded raster images found inside PDF")
                    saveOutputFileNonDestructive("${base}_images", "zip", "application/zip", tmp)
                }
                "strip" -> {
                    PdfAndOcrEngine.stripPdfMetadata(context, inFile, tmp)
                    saveOutputFileNonDestructive("${base}_clean", "pdf", "application/pdf", tmp)
                }
                "lock" -> {
                    PdfAndOcrEngine.protectPdfPassword(context, inFile, password, tmp)
                    saveOutputFileNonDestructive("${base}_protected", "pdf", "application/pdf", tmp)
                }
                "unlock" -> {
                    PdfAndOcrEngine.removePdfPassword(context, inFile, password, tmp)
                    saveOutputFileNonDestructive("${base}_unlocked", "pdf", "application/pdf", tmp)
                }
                "searchable_ocr" -> {
                    PdfAndOcrEngine.makeSearchablePdfFromImagesOrPdf(context, inFile, isPdf = true, outPdfFile = tmp)
                    saveOutputFileNonDestructive("${base}_searchable", "pdf", "application/pdf", tmp)
                }
                else -> throw IllegalArgumentException("Unknown PDF tool: $mode")
            }
        } finally {
            tmp.delete()
        }
    }

    suspend fun zipAllTasks(password: String?): Pair<Uri, String> = withContext(Dispatchers.IO) {
        val files = _state.value.tasks.map { resolveLocalFile(Uri.parse(it.sourceUri)) }
        require(files.isNotEmpty()) { "Add files to archive first" }
        val tmp = File(ensureStagingDir(), "archive_${System.nanoTime()}.zip")
        try {
            FileActionsToolkit.zipFiles(files, tmp, password?.takeIf { it.isNotBlank() })
            saveOutputFileNonDestructive(files.first().nameWithoutExtension, "zip", "application/zip", tmp)
        } finally {
            tmp.delete()
        }
    }

    suspend fun unzipFirstTask(password: String?): String = withContext(Dispatchers.IO) {
        val first = _state.value.tasks.firstOrNull() ?: throw IllegalArgumentException("Add a ZIP archive first")
        val inFile = resolveLocalFile(Uri.parse(first.sourceUri))
        val tempDir = File(ensureStagingDir(), "unzip_${System.nanoTime()}")
        try {
            FileActionsToolkit.unzipArchive(inFile, tempDir, password?.takeIf { it.isNotBlank() })
            val extracted = tempDir.walkTopDown().filter { it.isFile }.toList()
            var savedCount = 0
            for (f in extracted) {
                val fmt = ConversionFormat.detect(f.name)
                saveOutputFileNonDestructive(
                    f.nameWithoutExtension,
                    f.extension.ifBlank { "bin" },
                    fmt?.mimeType ?: "application/octet-stream",
                    f,
                    useConvertedSuffix = false
                )
                savedCount++
            }
            "Extracted $savedCount files cleanly"
        } finally {
            tempDir.deleteRecursively()
        }
    }

    fun computeChecksumFirstTask() {
        scope.launch {
            val first = _state.value.tasks.firstOrNull() ?: return@launch
            runCatching {
                val inFile = resolveLocalFile(Uri.parse(first.sourceUri))
                FileInputStream(inFile).use { FileActionsToolkit.computeChecksums(it) }
            }.onSuccess { res ->
                _state.update { it.copy(checksumResult = res, actionStatusMessage = "Checksums computed for ${first.fileName}") }
            }.onFailure { t ->
                _state.update { it.copy(actionStatusMessage = "Checksum error: ${t.message}") }
            }
        }
    }

    fun compareFirstTwoTasks() {
        scope.launch {
            val list = _state.value.tasks
            if (list.size < 2) {
                _state.update { it.copy(actionStatusMessage = "Add at least 2 files to compare.") }
                return@launch
            }
            runCatching {
                val f1 = resolveLocalFile(Uri.parse(list[0].sourceUri)).readBytes()
                val f2 = resolveLocalFile(Uri.parse(list[1].sourceUri)).readBytes()
                FileActionsToolkit.compareTextOrBytes(f1, f2)
            }.onSuccess { res ->
                _state.update { it.copy(diffResult = res, actionStatusMessage = "Compared ${list[0].fileName} vs ${list[1].fileName}") }
            }.onFailure { t ->
                _state.update { it.copy(actionStatusMessage = "Compare error: ${t.message}") }
            }
        }
    }

    fun copyFirstTaskAsTable() {
        scope.launch {
            val first = _state.value.tasks.firstOrNull() ?: return@launch
            runCatching {
                val bytes = resolveLocalFile(Uri.parse(first.sourceUri)).readBytes()
                val formatted = FileActionsToolkit.extractCopyableTable(first.fileName, bytes)
                val cm = context.getSystemService(ClipboardManager::class.java)
                cm?.setPrimaryClip(ClipData.newPlainText("Table", formatted))
                formatted
            }.onSuccess {
                _state.update { it.copy(actionStatusMessage = "Table text copied to clipboard.") }
            }.onFailure { t ->
                _state.update { it.copy(actionStatusMessage = "Table copy failed: ${t.message}") }
            }
        }
    }

    fun readPhotoDatesAndRename(batchCreateCopies: Boolean) {
        scope.launch {
            val images = _state.value.tasks.filter {
                ConversionFormat.fromId(it.inputFormatId)?.category == ConversionCategory.IMAGE
            }
            if (images.isEmpty()) {
                _state.update { it.copy(actionStatusMessage = "Add image files to read EXIF dates.") }
                return@launch
            }
            val dates = mutableListOf<PhotoDateEntry>()
            var copied = 0
            for (t in images) {
                val f = resolveLocalFile(Uri.parse(t.sourceUri))
                val entry = FileInputStream(f).use {
                    FileActionsToolkit.readPhotoExifDate(t.fileName, it, f.lastModified())
                }
                dates.add(entry)
                if (batchCreateCopies) {
                    val base = t.fileName.substringBeforeLast('.')
                    val ext = t.fileName.substringAfterLast('.', "jpg")
                    val mime = ConversionFormat.fromId(t.inputFormatId)?.mimeType ?: "image/jpeg"
                    saveOutputFileNonDestructive(
                        baseName = "${entry.suggestedPrefix}_$base",
                        ext = ext,
                        mimeType = mime,
                        tempFile = f,
                        useConvertedSuffix = false
                    )
                    copied++
                }
            }
            val msg = if (batchCreateCopies) "Saved $copied EXIF date-prefixed copies" else "Read ${dates.size} photo dates"
            _state.update { it.copy(photoDates = dates, actionStatusMessage = msg) }
        }
    }

    fun openOutput(uriString: String) {
        runCatching {
            val uri = Uri.parse(uriString)
            val mime = context.contentResolver.getType(uri) ?: "*/*"
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
        }.onFailure {
            _state.update { s -> s.copy(actionStatusMessage = "No viewer app found for this file.") }
        }
    }

    fun shareOutput(uriString: String, title: String) {
        runCatching {
            val uri = Uri.parse(uriString)
            val mime = context.contentResolver.getType(uri) ?: "*/*"
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, "Share $title").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        }
    }

    // --- File Saving & Naming (`name.converted.ext` auto-increment, never overwrite originals!) ---

    suspend fun saveOutputFileNonDestructive(
        baseName: String,
        ext: String,
        mimeType: String,
        tempFile: File,
        useConvertedSuffix: Boolean = true
    ): Pair<Uri, String> {
        val folderUriStr = settingsRepository.getCurrent().converterOutputFolderUri
        val baseWithSuffix = if (useConvertedSuffix) "$baseName.converted" else baseName

        if (folderUriStr.isNotBlank()) {
            val treeUri = runCatching { Uri.parse(folderUriStr) }.getOrNull()
            val tree = treeUri?.let { DocumentFile.fromTreeUri(context, it) }
            if (tree != null && tree.canWrite()) {
                var idx = 1
                var candidate = "$baseWithSuffix.$ext"
                while (tree.findFile(candidate) != null) {
                    idx++
                    candidate = "$baseWithSuffix ($idx).$ext"
                }
                val created = tree.createFile(mimeType, candidate)
                if (created != null) {
                    context.contentResolver.openOutputStream(created.uri)?.use { out ->
                        tempFile.inputStream().use { it.copyTo(out) }
                    }
                    return created.uri to "Selected Folder/$candidate"
                }
            }
        }

        // Public Documents/DynamicIslandConverted folder via MediaStore (API 29+) or File (API 26-28)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val relPath = "${Environment.DIRECTORY_DOCUMENTS}/DynamicIslandConverted"
            var candidate = "$baseWithSuffix.$ext"
            var idx = 1
            // Check existing MediaStore entries to auto-increment cleanly
            while (mediaStoreFileExists(relPath, candidate)) {
                idx++
                candidate = "$baseWithSuffix ($idx).$ext"
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, candidate)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
            }
            val uri = context.contentResolver.insert(MediaStore.Files.getContentUri("external"), values)
            if (uri != null) {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    tempFile.inputStream().use { it.copyTo(out) }
                }
                return uri to "Documents/DynamicIslandConverted/$candidate"
            }
        }

        val fallbackDir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS), "DynamicIslandConverted").apply {
            mkdirs()
        }
        var idx = 1
        var outFile = File(fallbackDir, "$baseWithSuffix.$ext")
        while (outFile.exists()) {
            idx++
            outFile = File(fallbackDir, "$baseWithSuffix ($idx).$ext")
        }
        tempFile.copyTo(outFile, overwrite = false)
        val fpUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
        return fpUri to outFile.name
    }

    private fun mediaStoreFileExists(relPath: String, displayName: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val projection = arrayOf(MediaStore.MediaColumns._ID)
        val sel = "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND ${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?"
        return runCatching {
            context.contentResolver.query(
                MediaStore.Files.getContentUri("external"),
                projection,
                sel,
                arrayOf(displayName, "$relPath%"),
                null
            )?.use { it.moveToFirst() } ?: false
        }.getOrDefault(false)
    }

    private fun ensureStagingDir(): File =
        File(context.filesDir, "converter_staging").apply { mkdirs() }

    private fun resolveLocalFile(uri: Uri): File {
        if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
            val f = File(uri.path!!)
            if (f.exists()) return f
        }
        val (name, _) = queryDisplayNameAndSize(uri)
        return copyUriToStagingCache(uri, name)
    }

    private fun copyUriToStagingCache(uri: Uri, displayName: String): File {
        val safeName = displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val dest = File(ensureStagingDir(), "${System.nanoTime()}_$safeName")
        context.contentResolver.openInputStream(uri)?.use { ins ->
            FileOutputStream(dest).use { out -> ins.copyTo(out) }
        } ?: throw IllegalStateException("Cannot read selected file: $displayName")
        return dest
    }

    private fun queryDisplayNameAndSize(uri: Uri): Pair<String, Long> {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "file_${System.currentTimeMillis()}"
        var size = 0L
        runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { name = it }
                    if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
                }
            }
        }
        return name to size
    }
}

@HiltWorker
class ConversionWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val conversionManager: ConversionManager
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        createChannel()
        setForeground(buildForegroundInfo(0, 1, "Preparing batch..."))
        conversionManager.executeBatchQueue { done, total, title ->
            runCatching { setForeground(buildForegroundInfo(done, total, title)) }
        }
        return Result.success()
    }

    override suspend fun getForegroundInfo(): ForegroundInfo {
        return buildForegroundInfo(0, 1, "Converting files...")
    }

    private fun buildForegroundInfo(done: Int, total: Int, title: String): ForegroundInfo {
        val notif = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_island_notification)
            .setContentTitle("Dynamic Island Converter ($done/$total)")
            .setContentText(title)
            .setProgress(total.coerceAtLeast(1), done, false)
            .setOngoing(true)
            .setSilent(true)
            .build()

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                NOTIF_ID,
                notif,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            ForegroundInfo(NOTIF_ID, notif)
        }
    }

    private fun createChannel() {
        val nm = applicationContext.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "File Conversion", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    companion object {
        private const val CHANNEL_ID = "island_file_converter"
        private const val NOTIF_ID = 2044
    }
}

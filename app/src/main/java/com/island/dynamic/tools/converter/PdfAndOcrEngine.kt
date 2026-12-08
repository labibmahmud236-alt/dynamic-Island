package com.island.dynamic.tools.converter

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDDocumentInformation
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.min

/**
 * Full on-device PDF & OCR toolkit:
 * - Writes crisp multi-page PDFs with Android's HarfBuzz engine + bundled NotoSansBengali font
 *   so Bangla conjuncts never render as boxes.
 * - Reads, splits, merges, rotates/reorders, compresses, extracts images, strips metadata,
 *   encrypts/decrypts PDFs with PdfBox-Android + PdfRenderer.
 * - Runs ML Kit on-device OCR (Latin + Devanagari) on images & scanned PDFs to TXT / DOCX / Searchable PDF.
 */
object PdfAndOcrEngine {

    private val pdfBoxInitialized = AtomicBoolean(false)

    fun ensurePdfBoxInit(context: Context) {
        if (pdfBoxInitialized.compareAndSet(false, true)) {
            PDFBoxResourceLoader.init(context.applicationContext)
        }
    }

    fun loadBengaliTypeface(context: Context): Typeface {
        return runCatching {
            Typeface.createFromAsset(context.assets, "fonts/NotoSansBengali.ttf")
        }.getOrDefault(Typeface.SANS_SERIF)
    }

    // --- StructuredDocument -> Vector PDF (Bangla conjunct-safe via Android PdfDocument + StaticLayout) ---

    fun writeStructuredPdf(
        context: Context,
        doc: StructuredDocument,
        out: OutputStream
    ) {
        val pageWidth = 595
        val pageHeight = 842
        val margin = 44f
        val usableWidth = (pageWidth - margin * 2).toInt()
        val typeface = loadBengaliTypeface(context)

        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 11.5f
            this.typeface = typeface
        }
        val boldPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 11.5f
            this.typeface = Typeface.create(typeface, Typeface.BOLD)
        }
        val codePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(30, 41, 59)
            textSize = 9.5f
            this.typeface = Typeface.MONOSPACE
        }
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(203, 213, 225)
            strokeWidth = 0.8f
        }
        val bgPaint = Paint().apply {
            color = Color.rgb(241, 245, 249)
        }

        val pdf = PdfDocument()
        var pageNum = 1
        var page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
        var canvas = page.canvas
        canvas.drawColor(Color.WHITE)
        var curY = margin

        fun newPage() {
            pdf.finishPage(page)
            pageNum++
            page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
            canvas = page.canvas
            canvas.drawColor(Color.WHITE)
            curY = margin
        }

        fun drawLayoutBlock(text: String, paint: TextPaint, leftOffset: Float = 0f, extraAfter: Float = 8f, boxBg: Boolean = false) {
            val width = (usableWidth - leftOffset).toInt().coerceAtLeast(100)
            val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(2.5f, 1.15f)
                .build()
            if (curY + layout.height > pageHeight - margin) {
                newPage()
            }
            if (boxBg) {
                canvas.drawRoundRect(
                    margin + leftOffset - 6f,
                    curY - 4f,
                    pageWidth - margin + 6f,
                    curY + layout.height + 6f,
                    6f,
                    6f,
                    bgPaint
                )
            }
            canvas.save()
            canvas.translate(margin + leftOffset, curY)
            layout.draw(canvas)
            canvas.restore()
            curY += layout.height + extraAfter
        }

        try {
            if (doc.blocks.isEmpty()) {
                drawLayoutBlock(" ", bodyPaint)
            }
            for (block in doc.blocks) {
                when (block) {
                    is DocumentBlock.Heading -> {
                        val size = when (block.level) {
                            1 -> 19f
                            2 -> 15.5f
                            else -> 13.5f
                        }
                        val hPaint = TextPaint(boldPaint).apply { textSize = size }
                        drawLayoutBlock(block.text, hPaint, extraAfter = 10f)
                    }
                    is DocumentBlock.Paragraph -> {
                        drawLayoutBlock(block.text, bodyPaint, extraAfter = 8f)
                    }
                    is DocumentBlock.BulletItem -> {
                        val pfx = block.orderedIndex?.let { "$it. " } ?: "•  "
                        drawLayoutBlock(pfx + block.text, bodyPaint, leftOffset = 14f, extraAfter = 5f)
                    }
                    is DocumentBlock.CodeBlock -> {
                        drawLayoutBlock(block.text, codePaint, leftOffset = 6f, extraAfter = 10f, boxBg = true)
                    }
                    is DocumentBlock.TableBlock -> {
                        if (block.rows.isNotEmpty()) {
                            val cols = block.rows.maxOf { it.size }.coerceAtLeast(1)
                            val colW = usableWidth.toFloat() / cols
                            for ((rowIdx, row) in block.rows.withIndex()) {
                                val cellPaint = if (rowIdx == 0) boldPaint else bodyPaint
                                val cellLayouts = (0 until cols).map { c ->
                                    val cellTxt = row.getOrElse(c) { "" }.ifEmpty { " " }
                                    StaticLayout.Builder.obtain(
                                        cellTxt,
                                        0,
                                        cellTxt.length,
                                        cellPaint,
                                        (colW - 10f).toInt().coerceAtLeast(40)
                                    ).build()
                                }
                                val rowH = (cellLayouts.maxOfOrNull { it.height } ?: 16) + 10f
                                if (curY + rowH > pageHeight - margin) newPage()
                                if (rowIdx == 0) {
                                    canvas.drawRect(margin, curY, pageWidth - margin, curY + rowH, bgPaint)
                                }
                                for (c in 0 until cols) {
                                    val x = margin + c * colW
                                    canvas.drawRect(x, curY, x + colW, curY + rowH, linePaint.apply { style = Paint.Style.STROKE })
                                    canvas.save()
                                    canvas.translate(x + 5f, curY + 5f)
                                    cellLayouts[c].draw(canvas)
                                    canvas.restore()
                                }
                                curY += rowH
                            }
                            curY += 10f
                        }
                    }
                }
            }
            pdf.finishPage(page)
            pdf.writeTo(out)
        } finally {
            pdf.close()
        }
    }

    // --- Read PDF text (with automatic ML Kit OCR fallback when scanned / empty text) ---

    suspend fun readPdfToStructured(
        context: Context,
        pdfFile: File,
        title: String,
        enableOcrFallback: Boolean = true
    ): Pair<StructuredDocument, Boolean> {
        ensurePdfBoxInit(context)
        val rawText = PDDocument.load(pdfFile).use { doc ->
            val stripper = PDFTextStripper().apply { sortByPosition = true }
            stripper.getText(doc).orEmpty()
        }
        val cleaned = rawText.trim()
        if (cleaned.length >= 20 || !enableOcrFallback) {
            return DocumentCodecs.parsePlainTextHeuristic(cleaned, title) to false
        }
        // Scanned / image-only PDF fallback using PdfRenderer + ML Kit OCR
        val ocrText = runOcrOnPdf(pdfFile, preferDevanagari = false)
        val finalDoc = DocumentCodecs.parsePlainTextHeuristic(ocrText.ifBlank { "(No text detected in scanned PDF)" }, title)
        return finalDoc to true
    }

    // --- Images -> Single Multi-page PDF ---

    fun imagesToPdf(
        imageFiles: List<File>,
        out: OutputStream
    ) {
        val pdf = PdfDocument()
        try {
            val pageW = 595
            val pageH = 842
            val margin = 24f
            imageFiles.forEachIndexed { idx, imgFile ->
                val bmp = decodeBoundedBitmap(imgFile, maxDim = 2200) ?: return@forEachIndexed
                try {
                    val info = PdfDocument.PageInfo.Builder(pageW, pageH, idx + 1).create()
                    val page = pdf.startPage(info)
                    val canvas = page.canvas
                    canvas.drawColor(Color.WHITE)
                    val availW = pageW - margin * 2f
                    val availH = pageH - margin * 2f
                    val scale = min(availW / bmp.width.coerceAtLeast(1), availH / bmp.height.coerceAtLeast(1))
                    val drawW = bmp.width * scale
                    val drawH = bmp.height * scale
                    val left = (pageW - drawW) / 2f
                    val top = (pageH - drawH) / 2f
                    val matrix = Matrix().apply {
                        postScale(scale, scale)
                        postTranslate(left, top)
                    }
                    canvas.drawBitmap(bmp, matrix, Paint(Paint.FILTER_BITMAP_FLAG))
                    pdf.finishPage(page)
                } finally {
                    bmp.recycle()
                }
            }
            pdf.writeTo(out)
        } finally {
            pdf.close()
        }
    }

    // --- PDF -> PNG/JPG pages inside a ZIP archive ---

    fun pdfToImagesZip(
        pdfFile: File,
        targetFormat: ConversionFormat, // PNG or JPG
        qualityPercent: Int,
        outZip: OutputStream
    ) {
        val compressFmt = if (targetFormat == ConversionFormat.PNG) {
            Bitmap.CompressFormat.PNG
        } else {
            Bitmap.CompressFormat.JPEG
        }
        val ext = targetFormat.ext
        val baseName = pdfFile.nameWithoutExtension
        ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                ZipOutputStream(outZip).use { zos ->
                    for (i in 0 until renderer.pageCount) {
                        renderer.openPage(i).use { page ->
                            val scale = 2.0f
                            val w = (page.width * scale).toInt().coerceIn(200, 2600)
                            val h = (page.height * scale).toInt().coerceIn(200, 3600)
                            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            try {
                                bmp.eraseColor(Color.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                val buf = ByteArrayOutputStream()
                                bmp.compress(compressFmt, qualityPercent.coerceIn(25, 100), buf)
                                zos.putNextEntry(ZipEntry("${baseName}_page_${i + 1}.$ext"))
                                zos.write(buf.toByteArray())
                                zos.closeEntry()
                            } finally {
                                bmp.recycle()
                            }
                        }
                    }
                }
            }
        }
    }

    // --- Tidy / Edit PDF Actions ---

    fun mergePdfs(context: Context, files: List<File>, outFile: File) {
        ensurePdfBoxInit(context)
        val merger = PDFMergerUtility()
        files.forEach { merger.addSource(it) }
        merger.destinationFileName = outFile.absolutePath
        @Suppress("DEPRECATION")
        merger.mergeDocuments(null)
    }

    fun splitPdf(context: Context, pdfFile: File, rangeSpec: String, outFile: File) {
        ensurePdfBoxInit(context)
        PDDocument.load(pdfFile).use { src ->
            val total = src.numberOfPages
            val indices = parsePageRanges(rangeSpec, total)
            if (indices.isEmpty()) throw IllegalArgumentException("No valid pages selected (PDF has $total pages)")
            PDDocument().use { dst ->
                indices.forEach { idx0 ->
                    dst.addPage(src.getPage(idx0))
                }
                dst.save(outFile)
            }
        }
    }

    fun rotateAndReorderPdf(
        context: Context,
        pdfFile: File,
        pageOrder1Based: List<Int>?,
        rotateAllDegrees: Int,
        outFile: File
    ) {
        ensurePdfBoxInit(context)
        PDDocument.load(pdfFile).use { src ->
            val total = src.numberOfPages
            val order = if (!pageOrder1Based.isNullOrEmpty()) {
                pageOrder1Based.filter { it in 1..total }.map { it - 1 }
            } else {
                (0 until total).toList()
            }
            PDDocument().use { dst ->
                for (idx in order) {
                    val page = src.getPage(idx)
                    if (rotateAllDegrees % 360 != 0) {
                        page.rotation = (page.rotation + rotateAllDegrees) % 360
                    }
                    dst.addPage(page)
                }
                dst.save(outFile)
            }
        }
    }

    fun compressPdf(pdfFile: File, qualityPercent: Int, outFile: File) {
        val pdf = PdfDocument()
        try {
            ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    val scale = (qualityPercent / 100f).coerceIn(0.45f, 1.0f) * 1.35f
                    for (i in 0 until renderer.pageCount) {
                        renderer.openPage(i).use { page ->
                            val renderW = (page.width * scale).toInt().coerceIn(320, 1600)
                            val renderH = (page.height * scale).toInt().coerceIn(320, 2400)
                            val rawBmp = Bitmap.createBitmap(renderW, renderH, Bitmap.Config.ARGB_8888)
                            var compressedBmp: Bitmap? = null
                            try {
                                rawBmp.eraseColor(Color.WHITE)
                                page.render(rawBmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                val jpgBuf = ByteArrayOutputStream()
                                rawBmp.compress(Bitmap.CompressFormat.JPEG, qualityPercent.coerceIn(25, 92), jpgBuf)
                                compressedBmp = BitmapFactory.decodeByteArray(jpgBuf.toByteArray(), 0, jpgBuf.size())
                                val drawTarget = compressedBmp ?: rawBmp
                                val pdfPage = pdf.startPage(PdfDocument.PageInfo.Builder(page.width, page.height, i + 1).create())
                                val m = Matrix().apply {
                                    postScale(page.width.toFloat() / drawTarget.width, page.height.toFloat() / drawTarget.height)
                                }
                                pdfPage.canvas.drawBitmap(drawTarget, m, Paint(Paint.FILTER_BITMAP_FLAG))
                                pdf.finishPage(pdfPage)
                            } finally {
                                rawBmp.recycle()
                                compressedBmp?.recycle()
                            }
                        }
                    }
                }
            }
            FileOutputStream(outFile).use { pdf.writeTo(it) }
        } finally {
            pdf.close()
        }
    }

    fun extractImagesFromPdfToZip(context: Context, pdfFile: File, outZipFile: File): Int {
        ensurePdfBoxInit(context)
        var count = 0
        PDDocument.load(pdfFile).use { doc ->
            ZipOutputStream(FileOutputStream(outZipFile)).use { zos ->
                for ((pIdx, page) in doc.pages.withIndex()) {
                    val res = page.resources ?: continue
                    for (name in res.xObjectNames) {
                        val xObj = runCatching { res.getXObject(name) }.getOrNull()
                        if (xObj is PDImageXObject) {
                            val bmp = runCatching { xObj.image }.getOrNull() ?: continue
                            try {
                                count++
                                val buf = ByteArrayOutputStream()
                                bmp.compress(Bitmap.CompressFormat.PNG, 95, buf)
                                zos.putNextEntry(ZipEntry("page_${pIdx + 1}_img_${count}.png"))
                                zos.write(buf.toByteArray())
                                zos.closeEntry()
                            } finally {
                                bmp.recycle()
                            }
                        }
                    }
                }
            }
        }
        return count
    }

    fun stripPdfMetadata(context: Context, pdfFile: File, outFile: File) {
        ensurePdfBoxInit(context)
        PDDocument.load(pdfFile).use { doc ->
            doc.documentInformation = PDDocumentInformation()
            doc.documentCatalog.metadata = null
            doc.save(outFile)
        }
    }

    fun protectPdfPassword(context: Context, pdfFile: File, password: String, outFile: File) {
        ensurePdfBoxInit(context)
        require(password.isNotEmpty()) { "Password cannot be empty" }
        PDDocument.load(pdfFile).use { doc ->
            val ap = AccessPermission()
            val policy = StandardProtectionPolicy(password, password, ap).apply {
                encryptionKeyLength = 128
                permissions = ap
            }
            doc.protect(policy)
            doc.save(outFile)
        }
    }

    fun removePdfPassword(context: Context, pdfFile: File, password: String, outFile: File) {
        ensurePdfBoxInit(context)
        PDDocument.load(pdfFile, password).use { doc ->
            doc.isAllSecurityToBeRemoved = true
            doc.save(outFile)
        }
    }

    // --- OCR (ML Kit Text Recognition: Latin & Devanagari) ---

    suspend fun recognizeTextFromBitmap(bitmap: Bitmap, preferDevanagari: Boolean = false): String {
        val recognizer = if (preferDevanagari) {
            TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
        } else {
            TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        }
        val image = InputImage.fromBitmap(bitmap, 0)
        return suspendCancellableCoroutine { cont ->
            recognizer.process(image)
                .addOnSuccessListener { result ->
                    recognizer.close()
                    if (cont.isActive) cont.resume(result.text.orEmpty())
                }
                .addOnFailureListener { e ->
                    recognizer.close()
                    if (cont.isActive) cont.resumeWithException(e)
                }
        }
    }

    suspend fun recognizeBlocksFromBitmap(bitmap: Bitmap): com.google.mlkit.vision.text.Text {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val image = InputImage.fromBitmap(bitmap, 0)
        return suspendCancellableCoroutine { cont ->
            recognizer.process(image)
                .addOnSuccessListener { result ->
                    recognizer.close()
                    if (cont.isActive) cont.resume(result)
                }
                .addOnFailureListener { e ->
                    recognizer.close()
                    if (cont.isActive) cont.resumeWithException(e)
                }
        }
    }

    suspend fun runOcrOnPdf(pdfFile: File, preferDevanagari: Boolean): String {
        val allText = StringBuilder()
        ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                for (i in 0 until renderer.pageCount) {
                    var pageText = ""
                    renderer.openPage(i).use { page ->
                        val w = (page.width * 2).coerceIn(600, 2000)
                        val h = (page.height * 2).coerceIn(800, 2800)
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        try {
                            bmp.eraseColor(Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            pageText = recognizeTextFromBitmap(bmp, preferDevanagari)
                        } finally {
                            bmp.recycle()
                        }
                    }
                    if (pageText.isNotBlank()) {
                        if (allText.isNotEmpty()) allText.append("\n\n")
                        allText.append(pageText.trim())
                    }
                }
            }
        }
        return allText.toString()
    }

    suspend fun makeSearchablePdfFromImagesOrPdf(
        context: Context,
        inputFile: File,
        isPdf: Boolean,
        outPdfFile: File
    ) {
        val pdf = PdfDocument()
        try {
            val transparentPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.TRANSPARENT
                typeface = loadBengaliTypeface(context)
            }
            if (isPdf) {
                ParcelFileDescriptor.open(inputFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        for (i in 0 until renderer.pageCount) {
                            renderer.openPage(i).use { page ->
                                val w = (page.width * 2).coerceIn(600, 1800)
                                val h = (page.height * 2).coerceIn(800, 2600)
                                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                try {
                                    bmp.eraseColor(Color.WHITE)
                                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                    val ocr = recognizeBlocksFromBitmap(bmp)
                                    val outPage = pdf.startPage(PdfDocument.PageInfo.Builder(w, h, i + 1).create())
                                    outPage.canvas.drawBitmap(bmp, 0f, 0f, null)
                                    ocr.textBlocks.forEach { block ->
                                        val rect = block.boundingBox
                                        if (rect != null) {
                                            transparentPaint.textSize = (rect.height() * 0.45f).coerceIn(10f, 48f)
                                            outPage.canvas.drawText(block.text, rect.left.toFloat(), rect.bottom.toFloat(), transparentPaint)
                                        }
                                    }
                                    pdf.finishPage(outPage)
                                } finally {
                                    bmp.recycle()
                                }
                            }
                        }
                    }
                }
            } else {
                val bmp = decodeBoundedBitmap(inputFile, maxDim = 2000)
                    ?: throw IllegalArgumentException("Could not decode image for OCR")
                try {
                    val ocr = recognizeBlocksFromBitmap(bmp)
                    val outPage = pdf.startPage(PdfDocument.PageInfo.Builder(bmp.width, bmp.height, 1).create())
                    outPage.canvas.drawBitmap(bmp, 0f, 0f, null)
                    ocr.textBlocks.forEach { block ->
                        val rect = block.boundingBox
                        if (rect != null) {
                            transparentPaint.textSize = (rect.height() * 0.45f).coerceIn(10f, 48f)
                            outPage.canvas.drawText(block.text, rect.left.toFloat(), rect.bottom.toFloat(), transparentPaint)
                        }
                    }
                    pdf.finishPage(outPage)
                } finally {
                    bmp.recycle()
                }
            }
            FileOutputStream(outPdfFile).use { pdf.writeTo(it) }
        } finally {
            pdf.close()
        }
    }

    fun parsePageRanges(spec: String, totalPages: Int): List<Int> {
        if (totalPages <= 0) return emptyList()
        val trimmed = spec.trim()
        if (trimmed.isEmpty()) return (0 until totalPages).toList()
        val result = linkedSetOf<Int>()
        for (part in trimmed.split(',')) {
            val p = part.trim()
            if (p.isEmpty()) continue
            if (p.contains('-')) {
                val start = p.substringBefore('-').trim().toIntOrNull()?.coerceIn(1, totalPages) ?: continue
                val end = p.substringAfter('-').trim().toIntOrNull()?.coerceIn(1, totalPages) ?: continue
                if (start <= end) {
                    for (n in start..end) result.add(n - 1)
                } else {
                    for (n in start downTo end) result.add(n - 1)
                }
            } else {
                val single = p.toIntOrNull() ?: continue
                if (single in 1..totalPages) result.add(single - 1)
            }
        }
        return result.toList()
    }

    fun decodeBoundedBitmap(file: File, maxDim: Int = 2400): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, opts)
        var inSample = 1
        while (opts.outWidth / inSample > maxDim || opts.outHeight / inSample > maxDim) {
            inSample *= 2
        }
        val decOpts = BitmapFactory.Options().apply { inSampleSize = inSample }
        return BitmapFactory.decodeFile(file.absolutePath, decOpts)
    }
}

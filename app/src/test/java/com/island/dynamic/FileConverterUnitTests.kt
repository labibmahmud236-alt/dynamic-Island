package com.island.dynamic

import com.island.dynamic.domain.model.ClosedIslandStyle
import com.island.dynamic.domain.model.HubToolId
import com.island.dynamic.domain.model.IslandSettings
import com.island.dynamic.domain.model.WizardPreset
import com.island.dynamic.tools.converter.BmpAndGifCodecs
import com.island.dynamic.tools.converter.ConversionFormat
import com.island.dynamic.tools.converter.DocumentBlock
import com.island.dynamic.tools.converter.DocumentCodecs
import com.island.dynamic.tools.converter.FileActionsToolkit
import com.island.dynamic.tools.converter.StructuredDocument
import com.island.dynamic.tools.hub.SmallToolsEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

class FileConverterUnitTests {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `format detection and valid target matrix cover documents, images, audio, and video`() {
        assertEquals(ConversionFormat.PDF, ConversionFormat.detect("report_final.PDF"))
        assertEquals(ConversionFormat.DOCX, ConversionFormat.detect("notes.docx"))
        assertEquals(ConversionFormat.WEBP, ConversionFormat.detect("photo.webp"))
        assertEquals(ConversionFormat.MP3, ConversionFormat.detect("clip.mp3"))
        assertEquals(ConversionFormat.MP4, ConversionFormat.detect("screen.mp4"))

        val pdfTargets = ConversionFormat.validTargetFormats(ConversionFormat.PDF)
        assertTrue(ConversionFormat.DOCX in pdfTargets)
        assertTrue(ConversionFormat.TXT in pdfTargets)
        assertTrue(ConversionFormat.PNG in pdfTargets)
        assertTrue(ConversionFormat.JPG in pdfTargets)
        assertFalse(ConversionFormat.MP3 in pdfTargets)

        val imgTargets = ConversionFormat.validTargetFormats(ConversionFormat.PNG)
        assertFalse(ConversionFormat.PNG in imgTargets)
        assertTrue(ConversionFormat.JPG in imgTargets)
        assertTrue(ConversionFormat.WEBP in imgTargets)
        assertTrue(ConversionFormat.BMP in imgTargets)
        assertTrue(ConversionFormat.GIF in imgTargets)
        assertTrue(ConversionFormat.PDF in imgTargets)
    }

    @Test
    fun `bangla unicode txt markdown html and rtf round trips preserve script accurately`() {
        val banglaSample = """
            # ডাইনামিক আইল্যান্ড নোট
            
            বাংলাদেশের প্রাকৃতিক সৌন্দর্য ও প্রযুক্তি উন্নয়ন।
            - প্রথম পয়েন্ট
            - দ্বিতীয় পয়েন্ট
        """.trimIndent()

        val mdDoc = DocumentCodecs.readMarkdown(banglaSample.toByteArray(Charsets.UTF_8), "BanglaNote")
        assertTrue(mdDoc.blocks.any { it is DocumentBlock.Heading && it.text.contains("ডাইনামিক") })
        assertTrue(mdDoc.blocks.any { it is DocumentBlock.Paragraph && it.text.contains("বাংলাদেশের") })

        // Export to HTML and re-parse via Jsoup
        val htmlOut = ByteArrayOutputStream()
        DocumentCodecs.writeHtml(mdDoc, htmlOut)
        val htmlDoc = DocumentCodecs.readHtml(htmlOut.toByteArray(), "BanglaNote")
        assertTrue(htmlDoc.plainTextSummary().contains("ডাইনামিক আইল্যান্ড নোট"))
        assertTrue(htmlDoc.plainTextSummary().contains("বাংলাদেশের প্রাকৃতিক সৌন্দর্য"))

        // Export to RTF (\uN? Unicode escapes) and verify escape presence
        val rtfOut = ByteArrayOutputStream()
        DocumentCodecs.writeRtf(mdDoc, rtfOut)
        val rtfStr = rtfOut.toString("US-ASCII")
        assertTrue(rtfStr.startsWith("{\\rtf1"))
        assertTrue(rtfStr.contains("\\u2465")) // Unicode escape for 'ড'

        // Export to Markdown & TXT
        val txtOut = ByteArrayOutputStream()
        DocumentCodecs.writeTxt(htmlDoc, txtOut)
        assertTrue(txtOut.toString("UTF-8").contains("প্রথম পয়েন্ট"))
    }

    @Test
    fun `docx odt and epub writers emit valid structured zip containers`() {
        val doc = StructuredDocument(
            title = "Crest Spec",
            blocks = listOf(
                DocumentBlock.Heading(1, "Overview"),
                DocumentBlock.Paragraph("আমার সোনার বাংলা"),
                DocumentBlock.TableBlock(listOf(listOf("ColA", "ColB"), listOf("1", "2")))
            )
        )

        val docxBytes = ByteArrayOutputStream().also { DocumentCodecs.writeDocx(doc, it) }.toByteArray()
        val docxEntries = readZipEntryNames(docxBytes)
        assertTrue("word/document.xml" in docxEntries)
        assertTrue("[Content_Types].xml" in docxEntries)

        val odtBytes = ByteArrayOutputStream().also { DocumentCodecs.writeOdt(doc, it) }.toByteArray()
        val odtEntries = readZipEntryNames(odtBytes)
        assertTrue("content.xml" in odtEntries)
        assertTrue("mimetype" in odtEntries)

        val epubBytes = ByteArrayOutputStream().also { DocumentCodecs.writeEpub(doc, it) }.toByteArray()
        val epubEntries = readZipEntryNames(epubBytes)
        assertTrue("mimetype" in epubEntries)
        assertTrue("OEBPS/content.opf" in epubEntries)
        assertTrue("OEBPS/chapter1.xhtml" in epubEntries)
    }

    @Test
    fun `pure kotlin bmp and gif89a encoders write valid headers and pixels`() {
        val w = 8
        val h = 6
        val pixels = IntArray(w * h) { idx -> if (idx % 2 == 0) 0xFF38BDF8.toInt() else 0xFF22C55E.toInt() }

        val bmpOut = ByteArrayOutputStream()
        BmpAndGifCodecs.writeBmp(w, h, pixels, bmpOut)
        val bmpBytes = bmpOut.toByteArray()
        assertEquals('B'.code.toByte(), bmpBytes[0])
        assertEquals('M'.code.toByte(), bmpBytes[1])
        assertTrue(bmpBytes.size >= 54 + w * h * 3)

        val gifOut = ByteArrayOutputStream()
        BmpAndGifCodecs.writeGif(w, h, listOf(pixels, pixels), delayMs = 80, out = gifOut)
        val gifBytes = gifOut.toByteArray()
        val sig = String(gifBytes, 0, 6, Charsets.US_ASCII)
        assertEquals("GIF89a", sig)
        assertEquals(0x3B.toByte(), gifBytes.last())
    }

    @Test
    fun `file actions toolkit handles zip checksums diff and csv markdown tables`() {
        val f1 = tempFolder.newFile("alpha.txt").apply { writeText("line1\nline2\n") }
        val f2 = tempFolder.newFile("beta.txt").apply { writeText("line1\nline2_changed\nline3\n") }

        val checksum = FileActionsToolkit.computeChecksums(ByteArrayInputStream("abc".toByteArray()))
        assertEquals("900150983cd24fb0d6963f7d28e17f72", checksum.md5)
        assertEquals("a9993e364706816aba3e25717850c26c9cd0d89d", checksum.sha1)
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", checksum.sha256)

        val diff = FileActionsToolkit.compareTextOrBytes(f1.readBytes(), f2.readBytes())
        assertFalse(diff.identical)
        assertTrue(diff.addedLines > 0)

        val zipOut = tempFolder.newFile("bundle.zip")
        FileActionsToolkit.zipFiles(listOf(f1, f2), zipOut, password = "secret")
        val unpackDir = tempFolder.newFolder("unpacked")
        FileActionsToolkit.unzipArchive(zipOut, unpackDir, password = "secret")
        assertTrue(unpackDir.resolve("alpha.txt").readText().contains("line1"))

        val mdTable = "| Name | Score |\n| --- | --- |\n| Ayesha | 99 |"
        val tsv = FileActionsToolkit.extractCopyableTable("table.md", mdTable.toByteArray())
        assertEquals("Name\tScore\nAyesha\t99", tsv)
    }

    @Test
    fun `calculator evaluator and unit converter return exact results`() {
        assertEquals(26.0, SmallToolsEngine.evaluateExpression("2 + 3 * (4 + 4)"), 1e-6)
        assertEquals(16.0, SmallToolsEngine.evaluateExpression("2 ^ 4"), 1e-6)
        assertEquals(
            100.0,
            SmallToolsEngine.convertUnit(212.0, SmallToolsEngine.UnitCategory.TEMP, "°F", "°C"),
            1e-5
        )
        assertEquals(
            1.609344,
            SmallToolsEngine.convertUnit(1.0, SmallToolsEngine.UnitCategory.LENGTH, "mi", "km"),
            1e-5
        )
    }

    @Test
    fun `privacy and preset defaults disable telemetry and portfolio opt-ins`() {
        val defaults = IslandSettings()
        assertFalse(defaults.installCounterOptIn)
        assertFalse(defaults.portfolioEnabled)
        assertEquals(ClosedIslandStyle.CAPSULE, defaults.closedIslandStyle)
        assertTrue(HubToolId.FILES_CONVERTER in defaults.enabledToolsOrder)
        assertTrue(HubToolId.ASK_AI in WizardPreset.AI.toolsForPreset())
        assertTrue(HubToolId.NOW_PLAYING in WizardPreset.MUSIC.toolsForPreset())
    }

    private fun readZipEntryNames(bytes: ByteArray): Set<String> {
        val names = mutableSetOf<String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            while (true) {
                val e = zis.nextEntry ?: break
                names.add(e.name)
            }
        }
        return names
    }
}

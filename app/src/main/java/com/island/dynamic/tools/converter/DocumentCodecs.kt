package com.island.dynamic.tools.converter

import org.commonmark.ext.gfm.tables.TableBlock as CmTableBlock
import org.commonmark.ext.gfm.tables.TableCell
import org.commonmark.ext.gfm.tables.TableRow
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.node.AbstractVisitor
import org.commonmark.node.BulletList
import org.commonmark.node.Code
import org.commonmark.node.FencedCodeBlock
import org.commonmark.node.HardLineBreak
import org.commonmark.node.Heading
import org.commonmark.node.IndentedCodeBlock
import org.commonmark.node.ListItem
import org.commonmark.node.OrderedList
import org.commonmark.node.Paragraph
import org.commonmark.node.SoftLineBreak
import org.commonmark.node.Text
import org.commonmark.parser.Parser
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.StringReader
import java.nio.charset.Charset
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Pure Kotlin + lightweight Open-Source codecs for structured Unicode/Bangla document conversions:
 * TXT <-> MD <-> HTML <-> DOCX <-> ODT <-> RTF <-> EPUB (+ legacy DOC best-effort).
 */
object DocumentCodecs {

    private val mdExtensions = listOf(TablesExtension.create())
    private val mdParser: Parser = Parser.builder().extensions(mdExtensions).build()

    // --- READERS ---

    fun decodeUtfText(bytes: ByteArray): String {
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        }
        return String(bytes, Charsets.UTF_8)
    }

    fun readTxt(bytes: ByteArray, title: String): StructuredDocument {
        val raw = decodeUtfText(bytes).replace("\r\n", "\n").replace("\r", "\n")
        return parsePlainTextHeuristic(raw, title)
    }

    fun parsePlainTextHeuristic(raw: String, title: String): StructuredDocument {
        val blocks = mutableListOf<DocumentBlock>()
        val paraBuf = StringBuilder()
        fun flushPara() {
            val t = paraBuf.toString().trim()
            if (t.isNotEmpty()) blocks.add(DocumentBlock.Paragraph(t))
            paraBuf.clear()
        }
        for (line in raw.lines()) {
            val trimmed = line.trim()
            when {
                trimmed.isEmpty() -> flushPara()
                trimmed.startsWith("# ") -> {
                    flushPara()
                    blocks.add(DocumentBlock.Heading(1, trimmed.removePrefix("# ").trim()))
                }
                trimmed.startsWith("## ") -> {
                    flushPara()
                    blocks.add(DocumentBlock.Heading(2, trimmed.removePrefix("## ").trim()))
                }
                trimmed.startsWith("### ") -> {
                    flushPara()
                    blocks.add(DocumentBlock.Heading(3, trimmed.removePrefix("### ").trim()))
                }
                trimmed.startsWith("• ") || trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                    flushPara()
                    blocks.add(DocumentBlock.BulletItem(trimmed.drop(2).trim()))
                }
                Regex("""^\d+[.)]\s+.+""").matches(trimmed) -> {
                    flushPara()
                    val num = trimmed.substringBefore('.').substringBefore(')').toIntOrNull() ?: 1
                    val content = trimmed.replaceFirst(Regex("""^\d+[.)]\s+"""), "").trim()
                    blocks.add(DocumentBlock.BulletItem(content, orderedIndex = num))
                }
                else -> {
                    if (paraBuf.isNotEmpty()) paraBuf.append(' ')
                    paraBuf.append(trimmed)
                }
            }
        }
        flushPara()
        return StructuredDocument(title = title, blocks = blocks)
    }

    fun readMarkdown(bytes: ByteArray, title: String): StructuredDocument {
        val text = decodeUtfText(bytes)
        val root = mdParser.parse(text)
        val blocks = mutableListOf<DocumentBlock>()

        fun extractInline(node: org.commonmark.node.Node): String {
            val sb = StringBuilder()
            node.accept(object : AbstractVisitor() {
                override fun visit(text: Text) { sb.append(text.literal) }
                override fun visit(code: Code) { sb.append(code.literal) }
                override fun visit(softLineBreak: SoftLineBreak) { sb.append(' ') }
                override fun visit(hardLineBreak: HardLineBreak) { sb.append('\n') }
            })
            return sb.toString().trim()
        }

        var child = root.firstChild
        while (child != null) {
            when (child) {
                is Heading -> {
                    val t = extractInline(child)
                    if (t.isNotEmpty()) blocks.add(DocumentBlock.Heading(child.level.coerceIn(1, 6), t))
                }
                is Paragraph -> {
                    val t = extractInline(child)
                    if (t.isNotEmpty()) blocks.add(DocumentBlock.Paragraph(t))
                }
                is BulletList -> {
                    var li = child.firstChild
                    while (li != null) {
                        if (li is ListItem) {
                            val t = extractInline(li)
                            if (t.isNotEmpty()) blocks.add(DocumentBlock.BulletItem(t, orderedIndex = null))
                        }
                        li = li.next
                    }
                }
                is OrderedList -> {
                    var idx = child.markerStartNumber ?: 1
                    var li = child.firstChild
                    while (li != null) {
                        if (li is ListItem) {
                            val t = extractInline(li)
                            if (t.isNotEmpty()) blocks.add(DocumentBlock.BulletItem(t, orderedIndex = idx++))
                        }
                        li = li.next
                    }
                }
                is FencedCodeBlock -> blocks.add(DocumentBlock.CodeBlock(child.literal.trimEnd()))
                is IndentedCodeBlock -> blocks.add(DocumentBlock.CodeBlock(child.literal.trimEnd()))
                is CmTableBlock -> {
                    val rows = mutableListOf<List<String>>()
                    child.accept(object : AbstractVisitor() {
                        override fun visit(customNode: org.commonmark.node.CustomNode) {
                            if (customNode is TableRow) {
                                val cells = mutableListOf<String>()
                                var cell = customNode.firstChild
                                while (cell != null) {
                                    if (cell is TableCell) {
                                        cells.add(extractInline(cell))
                                    }
                                    cell = cell.next
                                }
                                if (cells.isNotEmpty()) rows.add(cells)
                            } else {
                                visitChildren(customNode)
                            }
                        }
                    })
                    if (rows.isNotEmpty()) blocks.add(DocumentBlock.TableBlock(rows))
                }
            }
            child = child.next
        }
        return StructuredDocument(title = title, blocks = blocks)
    }

    fun readHtml(bytes: ByteArray, title: String): StructuredDocument {
        val htmlStr = decodeUtfText(bytes)
        val doc = Jsoup.parse(htmlStr)
        val docTitle = doc.title().takeIf { it.isNotBlank() } ?: title
        val blocks = mutableListOf<DocumentBlock>()

        fun walkElement(el: Element) {
            val tag = el.tagName().lowercase()
            when {
                tag in listOf("h1", "h2", "h3", "h4", "h5", "h6") -> {
                    val level = tag.drop(1).toIntOrNull() ?: 1
                    val txt = el.text().trim()
                    if (txt.isNotEmpty()) blocks.add(DocumentBlock.Heading(level, txt))
                }
                tag == "p" -> {
                    val txt = el.text().trim()
                    if (txt.isNotEmpty()) blocks.add(DocumentBlock.Paragraph(txt))
                }
                tag == "ul" -> {
                    el.children().filter { it.tagName().equals("li", true) }.forEach { li ->
                        val txt = li.text().trim()
                        if (txt.isNotEmpty()) blocks.add(DocumentBlock.BulletItem(txt))
                    }
                }
                tag == "ol" -> {
                    el.children().filter { it.tagName().equals("li", true) }.forEachIndexed { i, li ->
                        val txt = li.text().trim()
                        if (txt.isNotEmpty()) blocks.add(DocumentBlock.BulletItem(txt, orderedIndex = i + 1))
                    }
                }
                tag == "pre" -> {
                    val code = el.text().trimEnd()
                    if (code.isNotEmpty()) blocks.add(DocumentBlock.CodeBlock(code))
                }
                tag == "table" -> {
                    val rows = el.select("tr").mapNotNull { tr ->
                        val cells = tr.select("th,td").map { it.text().trim() }
                        cells.takeIf { it.isNotEmpty() }
                    }
                    if (rows.isNotEmpty()) blocks.add(DocumentBlock.TableBlock(rows))
                }
                tag == "blockquote" -> {
                    val txt = el.text().trim()
                    if (txt.isNotEmpty()) blocks.add(DocumentBlock.Paragraph(txt))
                }
                else -> {
                    if (el.children().isEmpty()) {
                        val txt = el.ownText().trim()
                        if (txt.isNotEmpty()) blocks.add(DocumentBlock.Paragraph(txt))
                    } else {
                        el.children().forEach { walkElement(it) }
                    }
                }
            }
        }
        doc.body()?.children()?.forEach { walkElement(it) }
        if (blocks.isEmpty()) {
            val fallback = doc.body()?.text()?.trim().orEmpty()
            if (fallback.isNotEmpty()) blocks.add(DocumentBlock.Paragraph(fallback))
        }
        return StructuredDocument(title = docTitle, blocks = blocks)
    }

    fun readDocx(bytes: ByteArray, title: String): StructuredDocument {
        var documentXml: String? = null
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (entry.name == "word/document.xml") {
                    documentXml = decodeUtfText(zis.readBytes())
                    break
                }
                entry = zis.nextEntry
            }
        }
        val xml = documentXml ?: throw IllegalArgumentException("Invalid DOCX: missing word/document.xml")
        return parseWordDocumentXml(xml, title)
    }

    private fun parseWordDocumentXml(xml: String, title: String): StructuredDocument {
        val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }
        val parser = factory.newPullParser()
        parser.setInput(StringReader(xml))

        val blocks = mutableListOf<DocumentBlock>()
        var inTable = false
        var currentRows = mutableListOf<MutableList<String>>()
        var currentRow: MutableList<String>? = null
        var currentCellBuf: StringBuilder? = null

        var inParagraph = false
        val paraBuf = StringBuilder()
        var paraStyle = ""
        var isList = false
        var inTextTag = false

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            val tag = parser.name?.substringAfter(':') ?: ""
            when (event) {
                XmlPullParser.START_TAG -> when (tag) {
                    "tbl" -> {
                        inTable = true
                        currentRows = mutableListOf()
                    }
                    "tr" -> if (inTable) currentRow = mutableListOf()
                    "tc" -> if (inTable) currentCellBuf = StringBuilder()
                    "p" -> {
                        inParagraph = true
                        paraBuf.clear()
                        paraStyle = ""
                        isList = false
                    }
                    "pStyle" -> {
                        if (inParagraph) {
                            paraStyle = parser.getAttributeValue(null, "w:val")
                                ?: parser.getAttributeValue(null, "val")
                                ?: ""
                        }
                    }
                    "numPr" -> if (inParagraph) isList = true
                    "t" -> inTextTag = true
                    "br", "cr" -> {
                        if (inTable && currentCellBuf != null) currentCellBuf.append(' ')
                        else if (inParagraph) paraBuf.append('\n')
                    }
                    "tab" -> {
                        if (inParagraph) paraBuf.append('\t')
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inTextTag && parser.text != null) {
                        if (inTable && currentCellBuf != null) {
                            currentCellBuf.append(parser.text)
                        } else if (inParagraph) {
                            paraBuf.append(parser.text)
                        }
                    }
                }
                XmlPullParser.END_TAG -> when (tag) {
                    "t" -> inTextTag = false
                    "p" -> {
                        if (inTable && currentCellBuf != null) {
                            val cellTxt = paraBuf.toString().trim()
                            if (cellTxt.isNotEmpty()) {
                                if (currentCellBuf.isNotEmpty()) currentCellBuf.append(' ')
                                currentCellBuf.append(cellTxt)
                            }
                        } else if (inParagraph) {
                            val txt = paraBuf.toString().trim()
                            if (txt.isNotEmpty()) {
                                val styleLower = paraStyle.lowercase()
                                when {
                                    styleLower == "title" || styleLower == "heading1" || styleLower == "1" ->
                                        blocks.add(DocumentBlock.Heading(1, txt))
                                    styleLower.startsWith("heading") -> {
                                        val lvl = styleLower.removePrefix("heading").toIntOrNull()?.coerceIn(1, 6) ?: 2
                                        blocks.add(DocumentBlock.Heading(lvl, txt))
                                    }
                                    isList -> blocks.add(DocumentBlock.BulletItem(txt))
                                    else -> blocks.add(DocumentBlock.Paragraph(txt))
                                }
                            }
                        }
                        inParagraph = false
                    }
                    "tc" -> {
                        if (inTable && currentRow != null && currentCellBuf != null) {
                            currentRow.add(currentCellBuf.toString().trim())
                            currentCellBuf = null
                        }
                    }
                    "tr" -> {
                        if (inTable && currentRow != null && currentRow.isNotEmpty()) {
                            currentRows.add(currentRow)
                            currentRow = null
                        }
                    }
                    "tbl" -> {
                        if (currentRows.isNotEmpty()) {
                            blocks.add(DocumentBlock.TableBlock(currentRows.map { it.toList() }))
                        }
                        inTable = false
                    }
                }
            }
            event = parser.next()
        }
        return StructuredDocument(title = title, blocks = blocks)
    }

    fun readOdt(bytes: ByteArray, title: String): StructuredDocument {
        var contentXml: String? = null
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (entry.name == "content.xml") {
                    contentXml = decodeUtfText(zis.readBytes())
                    break
                }
                entry = zis.nextEntry
            }
        }
        val xml = contentXml ?: throw IllegalArgumentException("Invalid ODT: missing content.xml")
        val doc = Jsoup.parse(xml, "", org.jsoup.parser.Parser.xmlParser())
        val blocks = mutableListOf<DocumentBlock>()
        val body = doc.selectFirst("office|text, text") ?: doc
        for (el in body.children()) {
            val name = el.tagName().substringAfter(':')
            when (name) {
                "h" -> {
                    val lvl = el.attr("text:outline-level").toIntOrNull()?.coerceIn(1, 6) ?: 1
                    val txt = el.text().trim()
                    if (txt.isNotEmpty()) blocks.add(DocumentBlock.Heading(lvl, txt))
                }
                "p" -> {
                    val txt = el.text().trim()
                    if (txt.isNotEmpty()) blocks.add(DocumentBlock.Paragraph(txt))
                }
                "list" -> {
                    el.select("list-item, text\\:list-item").forEach { li ->
                        val txt = li.text().trim()
                        if (txt.isNotEmpty()) blocks.add(DocumentBlock.BulletItem(txt))
                    }
                }
                "table" -> {
                    val rows = el.select("table-row, table\\:table-row").mapNotNull { row ->
                        val cells = row.select("table-cell, table\\:table-cell").map { it.text().trim() }
                        cells.takeIf { it.isNotEmpty() }
                    }
                    if (rows.isNotEmpty()) blocks.add(DocumentBlock.TableBlock(rows))
                }
            }
        }
        return StructuredDocument(title = title, blocks = blocks)
    }

    fun readRtf(bytes: ByteArray, title: String): StructuredDocument {
        val raw = String(bytes, Charsets.ISO_8859_1)
        val out = StringBuilder()
        data class RtfState(var uc: Int = 1, var skipGroup: Boolean = false)
        val stack = ArrayDeque<RtfState>()
        var state = RtfState()
        val skipDestinations = setOf(
            "fonttbl", "colortbl", "stylesheet", "info", "pict", "object",
            "header", "footer", "headerl", "headerr", "headerf", "footerl",
            "footerr", "footerf", "fldinst", "listtable", "listoverridetable"
        )

        var i = 0
        val n = raw.length
        var skipChars = 0
        while (i < n) {
            val ch = raw[i]
            when (ch) {
                '{' -> {
                    stack.addLast(state.copy())
                    i++
                }
                '}' -> {
                    state = if (stack.isNotEmpty()) stack.removeLast() else RtfState()
                    skipChars = 0
                    i++
                }
                '\\' -> {
                    i++
                    if (i >= n) break
                    val next = raw[i]
                    when (next) {
                        '\\', '{', '}' -> {
                            if (!state.skipGroup && skipChars == 0) out.append(next) else if (skipChars > 0) skipChars--
                            i++
                        }
                        '\'' -> {
                            i++
                            val hex = if (i + 2 <= n) raw.substring(i, i + 2) else ""
                            val byteVal = hex.toIntOrNull(16)
                            if (byteVal != null && !state.skipGroup) {
                                if (skipChars > 0) skipChars-- else out.append(byteVal.toChar())
                                i += 2
                            }
                        }
                        '~' -> { if (!state.skipGroup) out.append(' '); i++ }
                        '-', '_' -> { if (!state.skipGroup) out.append('-'); i++ }
                        '*' -> { state.skipGroup = true; i++ }
                        '\r', '\n' -> { if (!state.skipGroup) out.append('\n'); i++ }
                        else -> {
                            val wordStart = i
                            while (i < n && raw[i].isLetter()) i++
                            val word = raw.substring(wordStart, i)
                            val paramStart = i
                            if (i < n && (raw[i] == '-' || raw[i].isDigit())) {
                                if (raw[i] == '-') i++
                                while (i < n && raw[i].isDigit()) i++
                            }
                            val paramStr = raw.substring(paramStart, i)
                            if (i < n && raw[i] == ' ') i++
                            val param = paramStr.toIntOrNull()

                            if (word in skipDestinations) {
                                state.skipGroup = true
                            } else if (!state.skipGroup) {
                                when (word) {
                                    "uc" -> state.uc = (param ?: 1).coerceAtLeast(0)
                                    "u" -> {
                                        if (param != null) {
                                            val code = if (param < 0) param + 65536 else param
                                            out.append(code.toChar())
                                            skipChars = state.uc
                                        }
                                    }
                                    "par", "line" -> out.append("\n\n")
                                    "tab" -> out.append('\t')
                                    "emdash" -> out.append('—')
                                    "endash" -> out.append('–')
                                    "lquote" -> out.append('‘')
                                    "rquote" -> out.append('’')
                                    "ldblquote" -> out.append('“')
                                    "rdblquote" -> out.append('”')
                                }
                            }
                        }
                    }
                }
                '\r', '\n' -> i++
                else -> {
                    if (!state.skipGroup) {
                        if (skipChars > 0) skipChars-- else out.append(ch)
                    }
                    i++
                }
            }
        }
        return parsePlainTextHeuristic(out.toString(), title)
    }

    fun readEpub(bytes: ByteArray, title: String): StructuredDocument {
        val entries = LinkedHashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var e = zis.nextEntry
            while (e != null) {
                if (!e.isDirectory) {
                    entries[e.name] = zis.readBytes()
                }
                e = zis.nextEntry
            }
        }
        val containerXml = entries["META-INF/container.xml"]?.let { decodeUtfText(it) }
            ?: throw IllegalArgumentException("Invalid EPUB: missing container.xml")
        val containerDoc = Jsoup.parse(containerXml, "", org.jsoup.parser.Parser.xmlParser())
        val opfPath = containerDoc.selectFirst("rootfile")?.attr("full-path")
            ?: entries.keys.firstOrNull { it.endsWith(".opf", true) }
            ?: throw IllegalArgumentException("Invalid EPUB: missing OPF manifest")

        val opfDir = opfPath.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }
        val opfXml = entries[opfPath]?.let { decodeUtfText(it) }
            ?: throw IllegalArgumentException("Invalid EPUB: unreadable $opfPath")
        val opfDoc = Jsoup.parse(opfXml, "", org.jsoup.parser.Parser.xmlParser())
        val epubTitle = opfDoc.selectFirst("dc\\:title, title")?.text()?.trim()?.takeIf { it.isNotBlank() } ?: title

        val manifestById = mutableMapOf<String, String>()
        opfDoc.select("manifest > item").forEach { item ->
            val id = item.attr("id")
            val href = item.attr("href")
            if (id.isNotBlank() && href.isNotBlank()) {
                manifestById[id] = href
            }
        }
        val chapterPaths = opfDoc.select("spine > itemref").mapNotNull { ref ->
            manifestById[ref.attr("idref")]?.let { opfDir + it }
        }.ifEmpty {
            entries.keys.filter { it.endsWith(".xhtml", true) || it.endsWith(".html", true) }
        }

        val allBlocks = mutableListOf<DocumentBlock>()
        for (chapPath in chapterPaths) {
            val chapBytes = entries[chapPath] ?: entries.entries.firstOrNull {
                it.key.equals(chapPath, ignoreCase = true)
            }?.value ?: continue
            val chapDoc = readHtml(chapBytes, epubTitle)
            allBlocks.addAll(chapDoc.blocks)
        }
        return StructuredDocument(title = epubTitle, blocks = allBlocks)
    }

    fun readDocBestEffort(bytes: ByteArray, title: String): StructuredDocument {
        val head = bytes.take(64).toByteArray().toString(Charsets.ISO_8859_1)
        if (head.trimStart().startsWith("{\\rtf")) return readRtf(bytes, title)
        if (head.trimStart().startsWith("PK")) return readDocx(bytes, title)
        if (head.trimStart().startsWith("<html", true) || head.trimStart().startsWith("<!doctype", true)) {
            return readHtml(bytes, title)
        }
        // Scan readable UTF-16LE and ASCII text runs inside legacy binary .doc as honest best-effort
        val sb = StringBuilder()
        var currentRun = StringBuilder()
        var i = 0
        while (i + 1 < bytes.size) {
            val code = ((bytes[i + 1].toInt() and 0xFF) shl 8) or (bytes[i].toInt() and 0xFF)
            val ch = code.toChar()
            if (ch == '\r' || ch == '\n' || ch == '\t' || (code in 0x0020..0x007E) || (code in 0x0980..0x09FF)) {
                currentRun.append(if (ch == '\r') '\n' else ch)
                i += 2
            } else {
                if (currentRun.length >= 6) {
                    sb.append(currentRun).append('\n')
                }
                currentRun.clear()
                i += 2
            }
        }
        if (currentRun.length >= 6) sb.append(currentRun)
        val extracted = sb.toString().trim()
        if (extracted.isBlank()) {
            throw IllegalArgumentException("Legacy binary .doc contains no readable text (encrypted or unsupported)")
        }
        return parsePlainTextHeuristic(extracted, title)
    }

    // --- WRITERS ---

    fun writeTxt(doc: StructuredDocument, out: OutputStream) {
        out.write(doc.plainTextSummary().toByteArray(Charsets.UTF_8))
    }

    fun writeMarkdown(doc: StructuredDocument, out: OutputStream) {
        val sb = StringBuilder()
        for (block in doc.blocks) {
            when (block) {
                is DocumentBlock.Heading -> sb.append("#".repeat(block.level.coerceIn(1, 6))).append(' ').append(block.text).append("\n\n")
                is DocumentBlock.Paragraph -> sb.append(block.text).append("\n\n")
                is DocumentBlock.BulletItem -> {
                    val pfx = block.orderedIndex?.let { "$it. " } ?: "- "
                    sb.append(pfx).append(block.text).append('\n')
                }
                is DocumentBlock.CodeBlock -> sb.append("```\n").append(block.text).append("\n```\n\n")
                is DocumentBlock.TableBlock -> {
                    if (block.rows.isNotEmpty()) {
                        val cols = block.rows.maxOf { it.size }.coerceAtLeast(1)
                        val hdr = block.rows.first()
                        sb.append("| ").append((0 until cols).joinToString(" | ") { hdr.getOrElse(it) { "" } }).append(" |\n")
                        sb.append("| ").append((0 until cols).joinToString(" | ") { "---" }).append(" |\n")
                        block.rows.drop(1).forEach { r ->
                            sb.append("| ").append((0 until cols).joinToString(" | ") { r.getOrElse(it) { "" } }).append(" |\n")
                        }
                        sb.append('\n')
                    }
                }
            }
        }
        out.write(sb.toString().trimEnd().toByteArray(Charsets.UTF_8))
    }

    fun buildHtmlString(doc: StructuredDocument, isXhtml: Boolean = false): String {
        val sb = StringBuilder()
        if (isXhtml) {
            sb.append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
            sb.append("<html xmlns=\"http://www.w3.org/1999/xhtml\">\n<head><title>")
        } else {
            sb.append("<!DOCTYPE html>\n<html lang=\"bn\">\n<head><meta charset=\"utf-8\"/><title>")
        }
        sb.append(escXml(doc.title)).append("</title>")
        sb.append("<style>body{font-family:'Noto Sans Bengali','Noto Sans',sans-serif;line-height:1.6;max-width:760px;margin:24px auto;padding:0 16px;color:#111;}pre{background:#f3f4f6;padding:12px;border-radius:8px;overflow:auto;}table{border-collapse:collapse;width:100%;margin:12px 0;}td,th{border:1px solid #cbd5e1;padding:6px 10px;text-align:left;}</style>")
        sb.append("</head>\n<body>\n")
        var i = 0
        while (i < doc.blocks.size) {
            when (val b = doc.blocks[i]) {
                is DocumentBlock.Heading -> sb.append("<h${b.level.coerceIn(1, 6)}>").append(escXml(b.text)).append("</h${b.level.coerceIn(1, 6)}>\n")
                is DocumentBlock.Paragraph -> sb.append("<p>").append(escXml(b.text)).append("</p>\n")
                is DocumentBlock.CodeBlock -> sb.append("<pre><code>").append(escXml(b.text)).append("</code></pre>\n")
                is DocumentBlock.BulletItem -> {
                    val ordered = b.orderedIndex != null
                    sb.append(if (ordered) "<ol>\n" else "<ul>\n")
                    while (i < doc.blocks.size && doc.blocks[i] is DocumentBlock.BulletItem) {
                        val item = doc.blocks[i] as DocumentBlock.BulletItem
                        if ((item.orderedIndex != null) != ordered) break
                        sb.append("<li>").append(escXml(item.text)).append("</li>\n")
                        i++
                    }
                    sb.append(if (ordered) "</ol>\n" else "</ul>\n")
                    continue
                }
                is DocumentBlock.TableBlock -> {
                    sb.append("<table>\n")
                    b.rows.forEachIndexed { rowIdx, row ->
                        sb.append("<tr>")
                        val cellTag = if (rowIdx == 0) "th" else "td"
                        row.forEach { c -> sb.append("<$cellTag>").append(escXml(c)).append("</$cellTag>") }
                        sb.append("</tr>\n")
                    }
                    sb.append("</table>\n")
                }
            }
            i++
        }
        sb.append("</body>\n</html>")
        return sb.toString()
    }

    fun writeHtml(doc: StructuredDocument, out: OutputStream) {
        out.write(buildHtmlString(doc, isXhtml = false).toByteArray(Charsets.UTF_8))
    }

    fun writeRtf(doc: StructuredDocument, out: OutputStream) {
        val sb = StringBuilder()
        sb.append("{\\rtf1\\ansi\\ansicpg65001\\deff0{\\fonttbl{\\f0\\fswiss\\fcharset0 Noto Sans Bengali;}}\n")
        sb.append("\\viewkind4\\uc1\\pard\\f0\\fs24\n")
        fun appendEscapedRtf(text: String) {
            for (ch in text) {
                when (ch) {
                    '\\' -> sb.append("\\\\")
                    '{' -> sb.append("\\{")
                    '}' -> sb.append("\\}")
                    '\n' -> sb.append("\\line ")
                    '\t' -> sb.append("\\tab ")
                    else -> {
                        val code = ch.code
                        if (code in 32..126) {
                            sb.append(ch)
                        } else {
                            val signed = code.toShort().toInt()
                            sb.append("\\u").append(signed).append('?')
                        }
                    }
                }
            }
        }
        for (block in doc.blocks) {
            when (block) {
                is DocumentBlock.Heading -> {
                    val fs = when (block.level) {
                        1 -> 36
                        2 -> 30
                        else -> 26
                    }
                    sb.append("\\pard\\b\\fs").append(fs).append(' ')
                    appendEscapedRtf(block.text)
                    sb.append("\\b0\\fs24\\par\n")
                }
                is DocumentBlock.Paragraph -> {
                    sb.append("\\pard ")
                    appendEscapedRtf(block.text)
                    sb.append("\\par\n")
                }
                is DocumentBlock.BulletItem -> {
                    val pfx = block.orderedIndex?.let { "$it. " } ?: "\\bullet  "
                    sb.append("\\pard\\li360 ").append(if (block.orderedIndex != null) "" else "\\bullet  ")
                    if (block.orderedIndex != null) appendEscapedRtf(pfx)
                    appendEscapedRtf(block.text)
                    sb.append("\\par\n")
                }
                is DocumentBlock.CodeBlock -> {
                    sb.append("\\pard\\li360\\fs20 ")
                    appendEscapedRtf(block.text)
                    sb.append("\\fs24\\par\n")
                }
                is DocumentBlock.TableBlock -> {
                    block.rows.forEach { row ->
                        sb.append("\\pard ")
                        appendEscapedRtf(row.joinToString(" | "))
                        sb.append("\\par\n")
                    }
                }
            }
        }
        sb.append("}")
        out.write(sb.toString().toByteArray(Charsets.US_ASCII))
    }

    fun writeDocx(doc: StructuredDocument, out: OutputStream) {
        val bodyXml = StringBuilder()
        bodyXml.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        bodyXml.append("""<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>""")
        for (block in doc.blocks) {
            when (block) {
                is DocumentBlock.Heading -> {
                    val style = "Heading${block.level.coerceIn(1, 3)}"
                    bodyXml.append("<w:p><w:pPr><w:pStyle w:val=\"$style\"/></w:pPr><w:r><w:t xml:space=\"preserve\">")
                        .append(escXml(block.text)).append("</w:t></w:r></w:p>")
                }
                is DocumentBlock.Paragraph -> {
                    bodyXml.append("<w:p><w:r><w:t xml:space=\"preserve\">")
                        .append(escXml(block.text)).append("</w:t></w:r></w:p>")
                }
                is DocumentBlock.BulletItem -> {
                    val prefix = block.orderedIndex?.let { "$it. " } ?: "• "
                    bodyXml.append("<w:p><w:pPr><w:ind w:left=\"360\"/></w:pPr><w:r><w:t xml:space=\"preserve\">")
                        .append(escXml(prefix + block.text)).append("</w:t></w:r></w:p>")
                }
                is DocumentBlock.CodeBlock -> {
                    block.text.lines().forEach { line ->
                        bodyXml.append("<w:p><w:pPr><w:ind w:left=\"360\"/></w:pPr><w:r><w:rPr><w:rFonts w:ascii=\"Courier New\" w:hAnsi=\"Courier New\"/></w:rPr><w:t xml:space=\"preserve\">")
                            .append(escXml(line)).append("</w:t></w:r></w:p>")
                    }
                }
                is DocumentBlock.TableBlock -> {
                    bodyXml.append("<w:tbl><w:tblPr><w:tblBorders>")
                        .append("<w:top w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"auto\"/>")
                        .append("<w:bottom w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"auto\"/>")
                        .append("<w:insideH w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"auto\"/>")
                        .append("<w:insideV w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"auto\"/>")
                        .append("</w:tblBorders></w:tblPr>")
                    block.rows.forEach { row ->
                        bodyXml.append("<w:tr>")
                        row.forEach { cell ->
                            bodyXml.append("<w:tc><w:p><w:r><w:t xml:space=\"preserve\">")
                                .append(escXml(cell)).append("</w:t></w:r></w:p></w:tc>")
                        }
                        bodyXml.append("</w:tr>")
                    }
                    bodyXml.append("</w:tbl>")
                }
            }
        }
        bodyXml.append("<w:sectPr/></w:body></w:document>")

        val contentTypes = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
  <Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>
</Types>"""

        val rootRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""

        val docRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"/>"""

        val stylesXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:docDefaults><w:rPrDefault><w:rPr>
    <w:rFonts w:ascii="Noto Sans Bengali" w:hAnsi="Noto Sans Bengali" w:cs="Noto Sans Bengali"/>
    <w:sz w:val="22"/><w:szCs w:val="22"/>
  </w:rPr></w:rPrDefault></w:docDefaults>
  <w:style w:type="paragraph" w:default="1" w:styleId="Normal"><w:name w:val="Normal"/></w:style>
  <w:style w:type="paragraph" w:styleId="Heading1"><w:name w:val="heading 1"/><w:rPr><w:b/><w:sz w:val="36"/></w:rPr></w:style>
  <w:style w:type="paragraph" w:styleId="Heading2"><w:name w:val="heading 2"/><w:rPr><w:b/><w:sz w:val="30"/></w:rPr></w:style>
  <w:style w:type="paragraph" w:styleId="Heading3"><w:name w:val="heading 3"/><w:rPr><w:b/><w:sz w:val="26"/></w:rPr></w:style>
</w:styles>"""

        ZipOutputStream(out).use { zos ->
            putZipUtf8(zos, "[Content_Types].xml", contentTypes)
            putZipUtf8(zos, "_rels/.rels", rootRels)
            putZipUtf8(zos, "word/_rels/document.xml.rels", docRels)
            putZipUtf8(zos, "word/styles.xml", stylesXml)
            putZipUtf8(zos, "word/document.xml", bodyXml.toString())
        }
    }

    fun writeOdt(doc: StructuredDocument, out: OutputStream) {
        val mimetype = "application/vnd.oasis.opendocument.text"
        val manifest = """<?xml version="1.0" encoding="UTF-8"?>
<manifest:manifest xmlns:manifest="urn:oasis:names:tc:opendocument:xmlns:manifest:1.0" manifest:version="1.2">
  <manifest:file-entry manifest:full-path="/" manifest:version="1.2" manifest:media-type="$mimetype"/>
  <manifest:file-entry manifest:full-path="content.xml" manifest:media-type="text/xml"/>
</manifest:manifest>"""

        val content = StringBuilder()
        content.append("""<?xml version="1.0" encoding="UTF-8"?>""")
        content.append("""<office:document-content xmlns:office="urn:oasis:names:tc:opendocument:xmlns:office:1.0" xmlns:text="urn:oasis:names:tc:opendocument:xmlns:text:1.0" xmlns:table="urn:oasis:names:tc:opendocument:xmlns:table:1.0" office:version="1.2"><office:body><office:text>""")
        for (block in doc.blocks) {
            when (block) {
                is DocumentBlock.Heading -> content.append("""<text:h text:outline-level="${block.level.coerceIn(1, 6)}">${escXml(block.text)}</text:h>""")
                is DocumentBlock.Paragraph -> content.append("<text:p>${escXml(block.text)}</text:p>")
                is DocumentBlock.BulletItem -> content.append("<text:list><text:list-item><text:p>${escXml(block.text)}</text:p></text:list-item></text:list>")
                is DocumentBlock.CodeBlock -> content.append("<text:p>${escXml(block.text)}</text:p>")
                is DocumentBlock.TableBlock -> {
                    content.append("<table:table>")
                    block.rows.forEach { row ->
                        content.append("<table:table-row>")
                        row.forEach { c ->
                            content.append("""<table:table-cell office:value-type="string"><text:p>${escXml(c)}</text:p></table:table-cell>""")
                        }
                        content.append("</table:table-row>")
                    }
                    content.append("</table:table>")
                }
            }
        }
        content.append("</office:text></office:body></office:document-content>")

        ZipOutputStream(out).use { zos ->
            putZipStored(zos, "mimetype", mimetype.toByteArray(Charsets.US_ASCII))
            putZipUtf8(zos, "META-INF/manifest.xml", manifest)
            putZipUtf8(zos, "content.xml", content.toString())
        }
    }

    fun writeEpub(doc: StructuredDocument, out: OutputStream) {
        val mimetype = "application/epub+zip"
        val container = """<?xml version="1.0" encoding="UTF-8"?>
<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
  <rootfiles>
    <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
  </rootfiles>
</container>"""

        val opf = """<?xml version="1.0" encoding="UTF-8"?>
<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="uid">
  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
    <dc:identifier id="uid">urn:uuid:${java.util.UUID.randomUUID()}</dc:identifier>
    <dc:title>${escXml(doc.title)}</dc:title>
    <dc:language>bn</dc:language>
  </metadata>
  <manifest>
    <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
    <item id="chap1" href="chapter1.xhtml" media-type="application/xhtml+xml"/>
  </manifest>
  <spine>
    <itemref idref="chap1"/>
  </spine>
</package>"""

        val nav = """<?xml version="1.0" encoding="UTF-8"?>
<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
<head><title>${escXml(doc.title)}</title></head>
<body><nav epub:type="toc"><h1>${escXml(doc.title)}</h1><ol><li><a href="chapter1.xhtml">${escXml(doc.title)}</a></li></ol></nav></body>
</html>"""

        val chapterXhtml = buildHtmlString(doc, isXhtml = true)

        ZipOutputStream(out).use { zos ->
            putZipStored(zos, "mimetype", mimetype.toByteArray(Charsets.US_ASCII))
            putZipUtf8(zos, "META-INF/container.xml", container)
            putZipUtf8(zos, "OEBPS/content.opf", opf)
            putZipUtf8(zos, "OEBPS/nav.xhtml", nav)
            putZipUtf8(zos, "OEBPS/chapter1.xhtml", chapterXhtml)
        }
    }

    private fun putZipUtf8(zos: ZipOutputStream, name: String, text: String) {
        zos.putNextEntry(ZipEntry(name))
        zos.write(text.toByteArray(Charsets.UTF_8))
        zos.closeEntry()
    }

    private fun putZipStored(zos: ZipOutputStream, name: String, data: ByteArray) {
        val crc = CRC32().apply { update(data) }.value
        val entry = ZipEntry(name).apply {
            method = ZipEntry.STORED
            size = data.size.toLong()
            compressedSize = data.size.toLong()
            this.crc = crc
        }
        zos.putNextEntry(entry)
        zos.write(data)
        zos.closeEntry()
    }

    private fun escXml(s: String): String {
        val sb = StringBuilder(s.length + 8)
        for (ch in s) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                else -> {
                    val c = ch.code
                    if (c == 0x09 || c == 0x0A || c == 0x0D || c >= 0x20) sb.append(ch)
                }
            }
        }
        return sb.toString()
    }
}

package com.island.dynamic.tools.converter

enum class ConversionCategory {
    DOCUMENT,
    IMAGE,
    AUDIO,
    VIDEO
}

enum class ConversionFormat(
    val id: String,
    val ext: String,
    val mimeType: String,
    val category: ConversionCategory,
    val label: String
) {
    // Documents
    TXT("txt", "txt", "text/plain", ConversionCategory.DOCUMENT, "TXT"),
    PDF("pdf", "pdf", "application/pdf", ConversionCategory.DOCUMENT, "PDF"),
    DOCX("docx", "docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", ConversionCategory.DOCUMENT, "DOCX"),
    DOC("doc", "doc", "application/msword", ConversionCategory.DOCUMENT, "DOC"),
    MD("md", "md", "text/markdown", ConversionCategory.DOCUMENT, "MD"),
    HTML("html", "html", "text/html", ConversionCategory.DOCUMENT, "HTML"),
    RTF("rtf", "rtf", "application/rtf", ConversionCategory.DOCUMENT, "RTF"),
    ODT("odt", "odt", "application/vnd.oasis.opendocument.text", ConversionCategory.DOCUMENT, "ODT"),
    EPUB("epub", "epub", "application/epub+zip", ConversionCategory.DOCUMENT, "EPUB"),

    // Images
    PNG("png", "png", "image/png", ConversionCategory.IMAGE, "PNG"),
    JPG("jpg", "jpg", "image/jpeg", ConversionCategory.IMAGE, "JPG"),
    WEBP("webp", "webp", "image/webp", ConversionCategory.IMAGE, "WEBP"),
    HEIC("heic", "heic", "image/heic", ConversionCategory.IMAGE, "HEIC"),
    BMP("bmp", "bmp", "image/bmp", ConversionCategory.IMAGE, "BMP"),
    GIF("gif", "gif", "image/gif", ConversionCategory.IMAGE, "GIF"),

    // Audio
    MP3("mp3", "mp3", "audio/mpeg", ConversionCategory.AUDIO, "MP3"),
    WAV("wav", "wav", "audio/wav", ConversionCategory.AUDIO, "WAV"),
    AAC("aac", "aac", "audio/aac", ConversionCategory.AUDIO, "AAC"),
    M4A("m4a", "m4a", "audio/mp4", ConversionCategory.AUDIO, "M4A"),
    OGG("ogg", "ogg", "audio/ogg", ConversionCategory.AUDIO, "OGG"),
    FLAC("flac", "flac", "audio/flac", ConversionCategory.AUDIO, "FLAC"),

    // Video
    MP4("mp4", "mp4", "video/mp4", ConversionCategory.VIDEO, "MP4"),
    MKV("mkv", "mkv", "video/x-matroska", ConversionCategory.VIDEO, "MKV"),
    WEBM("webm", "webm", "video/webm", ConversionCategory.VIDEO, "WEBM");

    companion object {
        fun fromId(id: String?): ConversionFormat? =
            entries.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) }

        fun detect(fileName: String, mimeType: String? = null): ConversionFormat? {
            val ext = fileName.substringAfterLast('.', "").lowercase().trim()
            val byExt = when (ext) {
                "txt", "log", "csv", "tsv" -> TXT
                "pdf" -> PDF
                "docx" -> DOCX
                "doc" -> DOC
                "md", "markdown" -> MD
                "html", "htm" -> HTML
                "rtf" -> RTF
                "odt" -> ODT
                "epub" -> EPUB
                "png" -> PNG
                "jpg", "jpeg" -> JPG
                "webp" -> WEBP
                "heic", "heif" -> HEIC
                "bmp" -> BMP
                "gif" -> GIF
                "mp3" -> MP3
                "wav" -> WAV
                "aac" -> AAC
                "m4a" -> M4A
                "ogg", "opus" -> OGG
                "flac" -> FLAC
                "mp4", "m4v", "mov", "3gp" -> MP4
                "mkv" -> MKV
                "webm" -> WEBM
                else -> null
            }
            if (byExt != null) return byExt
            val mime = mimeType?.lowercase().orEmpty()
            return when {
                mime.contains("pdf") -> PDF
                mime.contains("wordprocessingml") -> DOCX
                mime.contains("msword") -> DOC
                mime.contains("markdown") -> MD
                mime.contains("html") -> HTML
                mime.contains("rtf") -> RTF
                mime.contains("opendocument.text") -> ODT
                mime.contains("epub") -> EPUB
                mime.startsWith("text/") -> TXT
                mime == "image/png" -> PNG
                mime == "image/jpeg" -> JPG
                mime == "image/webp" -> WEBP
                mime == "image/heic" || mime == "image/heif" -> HEIC
                mime.contains("bmp") -> BMP
                mime == "image/gif" -> GIF
                mime == "audio/mpeg" -> MP3
                mime.contains("wav") -> WAV
                mime.contains("aac") -> AAC
                mime == "audio/mp4" -> M4A
                mime.contains("ogg") -> OGG
                mime.contains("flac") -> FLAC
                mime == "video/mp4" -> MP4
                mime.contains("matroska") -> MKV
                mime == "video/webm" -> WEBM
                else -> null
            }
        }

        fun validTargetFormats(input: ConversionFormat?): List<ConversionFormat> {
            if (input == null) return emptyList()
            return when (input) {
                TXT -> listOf(PDF, DOCX, MD, HTML, RTF, ODT, EPUB)
                PDF -> listOf(TXT, DOCX, DOC, RTF, ODT, HTML, MD, PNG, JPG)
                DOCX -> listOf(PDF, TXT, HTML, MD, ODT, EPUB, RTF, DOC)
                DOC -> listOf(TXT, PDF, DOCX, HTML, MD, RTF)
                MD -> listOf(PDF, DOCX, HTML, TXT, RTF, ODT, EPUB)
                HTML -> listOf(PDF, DOCX, TXT, MD, EPUB)
                RTF -> listOf(TXT, PDF, DOCX, HTML, MD, ODT)
                ODT -> listOf(TXT, PDF, DOCX, HTML, MD, RTF)
                EPUB -> listOf(PDF, TXT, DOCX, HTML, MD)

                PNG, JPG, WEBP, BMP, GIF, HEIC -> listOf(PNG, JPG, WEBP, BMP, GIF, PDF).filter { it != input }

                MP3, WAV, AAC, M4A, OGG, FLAC -> listOf(MP3, WAV, AAC, M4A, OGG, FLAC).filter { it != input }

                MP4, MKV, WEBM -> listOf(MP4, WEBM, GIF, M4A, MP3, WAV, AAC).filter { it != input }
            }
        }
    }
}

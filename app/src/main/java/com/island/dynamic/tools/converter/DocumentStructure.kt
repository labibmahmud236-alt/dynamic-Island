package com.island.dynamic.tools.converter

sealed interface DocumentBlock {
    data class Heading(val level: Int, val text: String) : DocumentBlock
    data class Paragraph(val text: String) : DocumentBlock
    data class BulletItem(val text: String, val orderedIndex: Int? = null) : DocumentBlock
    data class CodeBlock(val text: String) : DocumentBlock
    data class TableBlock(val rows: List<List<String>>) : DocumentBlock
}

data class StructuredDocument(
    val title: String,
    val blocks: List<DocumentBlock>
) {
    fun plainTextSummary(): String = blocks.joinToString("\n\n") { block ->
        when (block) {
            is DocumentBlock.Heading -> block.text
            is DocumentBlock.Paragraph -> block.text
            is DocumentBlock.BulletItem -> {
                val prefix = block.orderedIndex?.let { "$it. " } ?: "• "
                "$prefix${block.text}"
            }
            is DocumentBlock.CodeBlock -> block.text
            is DocumentBlock.TableBlock -> block.rows.joinToString("\n") { it.joinToString("\t") }
        }
    }
}

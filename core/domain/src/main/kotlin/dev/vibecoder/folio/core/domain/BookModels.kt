package dev.vibecoder.folio.core.domain

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class BookFormat {
    FB2,
    FB3,
}

@Serializable
data class AuthorInfo(
    val firstName: String = "",
    val middleName: String = "",
    val lastName: String = "",
    val nickname: String = "",
) {
    val fullName: String
        get() {
            val parts = listOf(firstName.trim(), middleName.trim(), lastName.trim())
                .filter { it.isNotEmpty() }
            return if (parts.isNotEmpty()) parts.joinToString(" ") else nickname.trim()
        }

    val sortKey: String
        get() = lastName.trim().ifEmpty { fullName }
}

@Serializable
data class BookMetadata(
    val documentId: String? = null,
    val format: BookFormat,
    val title: String,
    val subtitle: String? = null,
    val authors: List<AuthorInfo> = emptyList(),
    val translators: List<AuthorInfo> = emptyList(),
    val seriesName: String? = null,
    val seriesNumber: Int? = null,
    val genres: List<String> = emptyList(),
    val keywords: List<String> = emptyList(),
    val annotation: String = "",
    val lang: String = "en",
    val srcLang: String? = null,
    val publishYear: String? = null,
    val publisher: String? = null,
    val city: String? = null,
    val isbn: String? = null,
    val hasCover: Boolean = false,
    val coverAssetId: String? = null,
) {
    val authorNames: List<String>
        get() = authors.map { it.fullName }.filter { it.isNotEmpty() }

    val displayAuthors: String
        get() = authorNames.joinToString(", ")
}

@Serializable
enum class SpanStyleType {
    BOLD,
    ITALIC,
    STRIKETHROUGH,
    UNDERLINE,
    CODE,
    SUBSCRIPT,
    SUPERSCRIPT,
    FOOTNOTE_REF,
    LINK,
}

@Serializable
data class InlineSpan(
    val start: Int,
    val end: Int,
    val type: SpanStyleType,
    val targetId: String? = null,
)

@Serializable
data class StyledText(
    val text: String,
    val spans: List<InlineSpan> = emptyList(),
) {
    fun slice(startOffset: Int, endOffset: Int): StyledText {
        val safeStart = startOffset.coerceIn(0, text.length)
        val safeEnd = endOffset.coerceIn(safeStart, text.length)
        val sub = text.substring(safeStart, safeEnd)
        if (spans.isEmpty() || safeStart == safeEnd) return StyledText(sub)
        val slicedSpans = spans.mapNotNull { span ->
            val s = maxOf(span.start, safeStart) - safeStart
            val e = minOf(span.end, safeEnd) - safeStart
            if (e > s) span.copy(start = s, end = e) else null
        }
        return StyledText(sub, slicedSpans)
    }
}

@Serializable
data class TableCell(
    val content: StyledText,
    val isHeader: Boolean = false,
)

@Serializable
data class TableRow(
    val cells: List<TableCell>,
)

@Serializable
data class PoemStanza(
    val verses: List<StyledText>,
)

@Serializable
sealed interface BlockNode {
    val plainText: String

    @Serializable
    @SerialName("section_title")
    data class SectionTitleBlock(
        val sectionId: String? = null,
        val depth: Int = 0,
        val content: StyledText,
        val pageBreakBefore: Boolean = false,
        val pageBreakAfter: Boolean = false,
    ) : BlockNode {
        override val plainText: String get() = content.text
    }

    @Serializable
    @SerialName("subtitle")
    data class SubtitleBlock(
        val content: StyledText,
        val inCite: Boolean = false,
    ) : BlockNode {
        override val plainText: String get() = content.text
    }

    @Serializable
    @SerialName("paragraph")
    data class ParagraphBlock(
        val content: StyledText,
        val indentFirstLine: Boolean = true,
        val isCodeBlockLine: Boolean = false,
        val isBulletItem: Boolean = false,
    ) : BlockNode {
        override val plainText: String get() = content.text
    }

    @Serializable
    @SerialName("epigraph")
    data class EpigraphBlock(
        val paragraphs: List<StyledText>,
        val author: StyledText? = null,
    ) : BlockNode {
        override val plainText: String
            get() = buildList {
                paragraphs.forEach { if (it.text.isNotEmpty()) add(it.text) }
                author?.takeIf { it.text.isNotEmpty() }?.let { add(it.text) }
            }.joinToString("\n")
    }

    @Serializable
    @SerialName("poem")
    data class PoemBlock(
        val title: StyledText? = null,
        val stanzas: List<PoemStanza>,
        val author: StyledText? = null,
    ) : BlockNode {
        override val plainText: String
            get() = buildList {
                title?.takeIf { it.text.isNotEmpty() }?.let { add(it.text) }
                stanzas.forEach { stanza ->
                    val stanzaText = stanza.verses.joinToString("\n") { it.text }
                    if (stanzaText.isNotEmpty()) add(stanzaText)
                }
                author?.takeIf { it.text.isNotEmpty() }?.let { add(it.text) }
            }.joinToString("\n\n")
    }

    @Serializable
    @SerialName("quote")
    data class QuoteBlock(
        val paragraphs: List<StyledText>,
        val author: StyledText? = null,
    ) : BlockNode {
        override val plainText: String
            get() = buildList {
                paragraphs.forEach { if (it.text.isNotEmpty()) add(it.text) }
                author?.takeIf { it.text.isNotEmpty() }?.let { add(it.text) }
            }.joinToString("\n")
    }

    @Serializable
    @SerialName("list")
    data class ListBlock(
        val ordered: Boolean,
        val items: List<StyledText>,
    ) : BlockNode {
        override val plainText: String
            get() = items.mapIndexed { index, item ->
                val prefix = if (ordered) "${index + 1}. " else "• "
                "$prefix${item.text}"
            }.joinToString("\n")
    }

    @Serializable
    @SerialName("table")
    data class TableBlock(
        val rows: List<TableRow>,
    ) : BlockNode {
        override val plainText: String
            get() = rows.joinToString("\n") { row ->
                row.cells.joinToString(" | ") { it.content.text }
            }
    }

    @Serializable
    @SerialName("image")
    data class ImageBlock(
        val imageId: String,
        val caption: String? = null,
    ) : BlockNode {
        override val plainText: String get() = caption.orEmpty()
    }

    @Serializable
    @SerialName("empty_line")
    data object EmptyLineBlock : BlockNode {
        override val plainText: String get() = ""
    }
}

@Serializable
data class TocEntry(
    val id: String? = null,
    val title: String,
    val depth: Int,
    val locator: BookLocator,
)

@Serializable
data class FootnoteBody(
    val id: String,
    val title: String? = null,
    val blocks: List<BlockNode>,
) {
    val plainText: String
        get() = blocks.map { it.plainText }.filter { it.isNotBlank() }.joinToString("\n")
}

@Serializable
data class BookBody(
    val name: String? = null,
    val blocks: List<BlockNode>,
)

@Serializable
data class BookDocument(
    val metadata: BookMetadata,
    val bodies: List<BookBody>,
    val toc: List<TocEntry>,
    val footnotes: Map<String, FootnoteBody> = emptyMap(),
    val extractedAssets: Map<String, String> = emptyMap(),
) {
    val primaryBody: BookBody
        get() = bodies.firstOrNull() ?: BookBody(name = null, blocks = emptyList())

    val totalChars: Int
        get() = primaryBody.blocks.sumOf { it.plainText.length }
}

sealed interface BookParseError {
    val message: String

    data class CorruptOrIncompleteBook(override val message: String) : BookParseError
    data class UnsupportedContainer(override val message: String) : BookParseError
    data class IoFailure(override val message: String) : BookParseError
}

sealed interface BookParseResult {
    data class Success(val document: BookDocument) : BookParseResult
    data class Error(val error: BookParseError) : BookParseResult
}

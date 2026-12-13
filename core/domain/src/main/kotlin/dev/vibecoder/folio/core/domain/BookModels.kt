package dev.vibecoder.folio.core.domain

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class BookFormat {
    FB2,
    EPUB,
}

@Serializable
enum class BlockTextAlignment {
    DEFAULT,
    LEFT,
    CENTER,
    RIGHT,
    JUSTIFY,
}

@Serializable
data class PublisherFontFace(
    val family: String,
    val assetId: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
)

@Serializable
data class BlockTypographyOverride(
    val fontFamily: String? = null,
    val textAlign: BlockTextAlignment = BlockTextAlignment.DEFAULT,
    val fontScale: Float? = null,
    val lineHeightMultiplier: Float? = null,
    val firstLineIndentEm: Float? = null,
    val topMarginEm: Float? = null,
    val bottomMarginEm: Float? = null,
)

@Serializable
data class PublisherBookStyle(
    val defaultBodyFontFamily: String? = null,
    val defaultHeadingFontFamily: String? = null,
    val defaultLineHeightMultiplier: Float? = null,
    val defaultFirstLineIndentEm: Float? = null,
    val defaultTextAlign: BlockTextAlignment = BlockTextAlignment.DEFAULT,
    val fontFaces: List<PublisherFontFace> = emptyList(),
) {
    val hasCustomTypography: Boolean
        get() = defaultBodyFontFamily != null ||
            defaultHeadingFontFamily != null ||
            defaultLineHeightMultiplier != null ||
            defaultFirstLineIndentEm != null ||
            defaultTextAlign != BlockTextAlignment.DEFAULT ||
            fontFaces.isNotEmpty()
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
    CODE_KEYWORD,
    CODE_STRING,
    CODE_TYPE,
    CODE_COMMENT,
    SUBSCRIPT,
    SUPERSCRIPT,
    FOOTNOTE_REF,
    LINK,
    INTERNAL_LINK,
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
    val pageBreakBefore: Boolean
        get() = false

    @Serializable
    @SerialName("section_title")
    data class SectionTitleBlock(
        val sectionId: String? = null,
        val depth: Int = 0,
        val content: StyledText,
        override val pageBreakBefore: Boolean = false,
        val pageBreakAfter: Boolean = false,
        val publisherStyle: BlockTypographyOverride? = null,
    ) : BlockNode {
        override val plainText: String get() = content.text
    }

    @Serializable
    @SerialName("subtitle")
    data class SubtitleBlock(
        val content: StyledText,
        val inCite: Boolean = false,
        override val pageBreakBefore: Boolean = false,
        val publisherStyle: BlockTypographyOverride? = null,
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
        val startsNewCodeBlock: Boolean = false,
        override val pageBreakBefore: Boolean = false,
        val publisherStyle: BlockTypographyOverride? = null,
    ) : BlockNode {
        override val plainText: String get() = content.text
    }

    @Serializable
    @SerialName("epigraph")
    data class EpigraphBlock(
        val paragraphs: List<StyledText>,
        val author: StyledText? = null,
        override val pageBreakBefore: Boolean = false,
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
        override val pageBreakBefore: Boolean = false,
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
        override val pageBreakBefore: Boolean = false,
        val publisherStyle: BlockTypographyOverride? = null,
    ) : BlockNode {
        override val plainText: String
            get() = buildList {
                paragraphs.forEach { if (it.text.isNotEmpty()) add(it.text) }
                author?.takeIf { it.text.isNotEmpty() }?.let { add(it.text) }
            }.joinToString("\n")
    }

    @Serializable
    @SerialName("callout")
    data class CalloutBlock(
        val kicker: StyledText? = null,
        val paragraphs: List<StyledText>,
        override val pageBreakBefore: Boolean = false,
        val publisherStyle: BlockTypographyOverride? = null,
    ) : BlockNode {
        override val plainText: String
            get() = buildList {
                kicker?.takeIf { it.text.isNotEmpty() }?.let { add(it.text) }
                paragraphs.forEach { if (it.text.isNotEmpty()) add(it.text) }
            }.joinToString("\n")
    }

    @Serializable
    @SerialName("formula")
    data class FormulaBlock(
        val paragraphs: List<StyledText>,
        override val pageBreakBefore: Boolean = false,
        val publisherStyle: BlockTypographyOverride? = null,
    ) : BlockNode {
        override val plainText: String
            get() = paragraphs.filter { it.text.isNotEmpty() }.joinToString("\n") { it.text }
    }

    @Serializable
    @SerialName("list")
    data class ListBlock(
        val ordered: Boolean,
        val items: List<StyledText>,
        override val pageBreakBefore: Boolean = false,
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
        override val pageBreakBefore: Boolean = false,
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
        override val pageBreakBefore: Boolean = false,
    ) : BlockNode {
        override val plainText: String get() = caption.orEmpty()
    }

    @Serializable
    @SerialName("empty_line")
    data object EmptyLineBlock : BlockNode {
        override val plainText: String get() = ""
    }
}

/**
 * Returns true when the block at [blockIndex] is an [BlockNode.ImageBlock] that should occupy
 * a dedicated full-height page/column rather than an inline diagram slot: either it references
 * the book's [coverAssetId], or it is isolated by page breaks on both sides.
 */
fun isStandalonePageImageBlock(
    blocks: List<BlockNode>,
    blockIndex: Int,
    coverAssetId: String?,
): Boolean {
    val block = blocks.getOrNull(blockIndex) as? BlockNode.ImageBlock ?: return false
    if (!coverAssetId.isNullOrBlank() && block.imageId.equals(coverAssetId, ignoreCase = true)) {
        return true
    }
    val prevForcesBreakAfter =
        (blocks.getOrNull(blockIndex - 1) as? BlockNode.SectionTitleBlock)?.pageBreakAfter == true
    val isolatedBefore = blockIndex == 0 || block.pageBreakBefore || prevForcesBreakAfter
    val isolatedAfter = blockIndex == blocks.lastIndex || blocks[blockIndex + 1].pageBreakBefore
    return isolatedBefore && isolatedAfter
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

private val PURE_NUMERIC_FOOTNOTE_ID_REGEX =
    Regex("""^(?:footnote|endnote|rearnote|note|fn|en|n)?[-_]?(\d+)$""", RegexOption.IGNORE_CASE)
private val PREFIXED_FOOTNOTE_MARKER_REGEX =
    Regex("""^(?:note|footnote|fn|сноска|прим\.?)\s*№?\s*(\d+)$""", RegexOption.IGNORE_CASE)
private val ALPHANUM_SHORT_MARKER_REGEX =
    Regex("""^\d+[a-zа-яё]$""", RegexOption.IGNORE_CASE)
private val FOOTNOTE_SYMBOL_CHARS = setOf('*', '†', '‡', '§', '‖', '¶')
private val BRACKETED_BODY_MARKER_REGEX =
    Regex("""^\s*(?:\[\s*([0-9]{1,4}|[*†‡§‖¶]{1,4}|[a-zA-Zа-яА-ЯёЁ])\s*]|\(\s*([0-9]{1,4}|[*†‡§‖¶]{1,4})\s*\))(?:\s|$|[.:;—–-])""")
private val DOTTED_NUMERIC_BODY_MARKER_REGEX =
    Regex("""^\s*([0-9]{1,3})[.)]\s+\S""")
private val SYMBOL_BODY_MARKER_REGEX =
    Regex("""^\s*([*†‡§‖¶]{1,4})\s+\S""")
private val SUPERSCRIPT_BODY_MARKER_REGEX =
    Regex("""^\s*([⁰¹²³⁴⁵⁶⁷⁸⁹]{1,4})\s+\S""")

private fun convertSuperscriptDigits(input: String): String {
    var changed = false
    val sb = StringBuilder(input.length)
    for (ch in input) {
        val mapped = when (ch) {
            '⁰' -> '0'
            '¹' -> '1'
            '²' -> '2'
            '³' -> '3'
            '⁴' -> '4'
            '⁵' -> '5'
            '⁶' -> '6'
            '⁷' -> '7'
            '⁸' -> '8'
            '⁹' -> '9'
            else -> null
        }
        if (mapped != null) {
            changed = true
            sb.append(mapped)
        } else {
            sb.append(ch)
        }
    }
    return if (changed) sb.toString() else input
}

fun extractPureNumericFootnoteId(rawId: String): String? {
    val trimmed = rawId.trim()
    if (trimmed.isEmpty()) return null
    val digits = PURE_NUMERIC_FOOTNOTE_ID_REGEX.matchEntire(trimmed)?.groupValues?.get(1) ?: return null
    return digits.trimStart('0').ifEmpty { "0" }
}

fun normalizeFootnoteRefMarker(rawLabel: String?): String? {
    if (rawLabel.isNullOrBlank()) return null
    val converted = convertSuperscriptDigits(rawLabel.trim())
    val stripped = converted
        .trim('[', ']', '(', ')', '{', '}', '⟨', '⟩', ' ')
        .trimEnd('.', ')')
        .trim()
    if (stripped.isEmpty() || stripped.length > 16) return null
    if (stripped.all(Char::isDigit)) {
        return stripped.trimStart('0').ifEmpty { "0" }
    }
    if (stripped.length <= 4 && stripped.all { it in FOOTNOTE_SYMBOL_CHARS }) {
        return stripped
    }
    PREFIXED_FOOTNOTE_MARKER_REGEX.matchEntire(stripped)?.groupValues?.get(1)?.let { digits ->
        return digits.trimStart('0').ifEmpty { "0" }
    }
    if ((stripped.length == 1 && stripped[0].isLetter()) || ALPHANUM_SHORT_MARKER_REGEX.matches(stripped)) {
        return stripped
    }
    return null
}

fun extractLeadingFootnoteBodyMarker(bodyText: String?): String? {
    if (bodyText.isNullOrBlank()) return null
    BRACKETED_BODY_MARKER_REGEX.find(bodyText)?.let { m ->
        val raw = m.groupValues[1].ifEmpty { m.groupValues[2] }
        return if (raw.all(Char::isDigit)) raw.trimStart('0').ifEmpty { "0" } else raw
    }
    DOTTED_NUMERIC_BODY_MARKER_REGEX.find(bodyText)?.groupValues?.get(1)?.let { digits ->
        return digits.trimStart('0').ifEmpty { "0" }
    }
    SYMBOL_BODY_MARKER_REGEX.find(bodyText)?.groupValues?.get(1)?.let { sym ->
        return sym
    }
    SUPERSCRIPT_BODY_MARKER_REGEX.find(bodyText)?.groupValues?.get(1)?.let { sup ->
        return convertSuperscriptDigits(sup).trimStart('0').ifEmpty { "0" }
    }
    return null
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
    val publisherStyle: PublisherBookStyle? = null,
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
    data class DrmProtectedBook(override val message: String) : BookParseError
    data class IoFailure(override val message: String) : BookParseError
}

sealed interface BookParseResult {
    data class Success(val document: BookDocument) : BookParseResult
    data class Error(val error: BookParseError) : BookParseResult
}

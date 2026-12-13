package dev.vibecoder.folio.core.parser

import dev.vibecoder.folio.core.domain.AuthorInfo
import dev.vibecoder.folio.core.domain.BlockNode
import dev.vibecoder.folio.core.domain.BookBody
import dev.vibecoder.folio.core.domain.BookDocument
import dev.vibecoder.folio.core.domain.BookFormat
import dev.vibecoder.folio.core.domain.BookLocator
import dev.vibecoder.folio.core.domain.BookMetadata
import dev.vibecoder.folio.core.domain.BookParseError
import dev.vibecoder.folio.core.domain.BookParseResult
import dev.vibecoder.folio.core.domain.CalloutMetrics
import dev.vibecoder.folio.core.domain.EpigraphMetrics
import dev.vibecoder.folio.core.domain.FootnoteBody
import dev.vibecoder.folio.core.domain.InlineSpan
import dev.vibecoder.folio.core.domain.PoemStanza
import dev.vibecoder.folio.core.domain.SpanStyleType
import dev.vibecoder.folio.core.domain.StyledText
import dev.vibecoder.folio.core.domain.TableCell
import dev.vibecoder.folio.core.domain.TableRow
import dev.vibecoder.folio.core.domain.TocEntry
import java.io.ByteArrayInputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.util.Base64
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

fun interface AssetSink {
    fun openAssetOutput(assetId: String, contentType: String?): Pair<String, OutputStream>?
}

object DiscardAssetSink : AssetSink {
    override fun openAssetOutput(assetId: String, contentType: String?): Pair<String, OutputStream> {
        // Discards bytes after Base64 decoding verification when no disk directory is supplied
        return "mem://$assetId" to object : OutputStream() {
            override fun write(b: Int) = Unit
            override fun write(b: ByteArray, off: Int, len: Int) = Unit
        }
    }
}

class Fb2Parser(
    private val xmlFactory: XmlPullParserFactory = createLenientFactory(),
) {

    fun parse(rawBytes: ByteArray, assetSink: AssetSink = DiscardAssetSink): BookParseResult {
        if (rawBytes.size < 16) {
            return BookParseResult.Error(BookParseError.CorruptOrIncompleteBook("FB2 stream is too short"))
        }

        return try {
            val header = WildCharsetDetector.detect(rawBytes)
            val bais = ByteArrayInputStream(rawBytes, header.bomSkipBytes, rawBytes.size - header.bomSkipBytes)
            val reader = XmlEntitySanitizerReader(InputStreamReader(bais, header.charset))

            val parser = xmlFactory.newPullParser()
            parser.setInput(reader)

            parseXml(parser, assetSink)
        } catch (t: Throwable) {
            BookParseResult.Error(
                BookParseError.CorruptOrIncompleteBook("Malformed or truncated FB2 XML: ${t.message}"),
            )
        }
    }

    private fun parseXml(parser: XmlPullParser, assetSink: AssetSink): BookParseResult {
        var sawFictionBookRoot = false
        var closedFictionBookRoot = false

        var docId: String? = null
        var bookTitle = ""
        val authors = mutableListOf<AuthorInfo>()
        val translators = mutableListOf<AuthorInfo>()
        var seriesName: String? = null
        var seriesNumber: Int? = null
        val genres = mutableListOf<String>()
        val keywords = mutableListOf<String>()
        var annotation = ""
        var lang = "en"
        var srcLang: String? = null
        var dateYear: String? = null
        var publishYear: String? = null
        var publisher: String? = null
        var city: String? = null
        var isbn: String? = null
        var coverHrefId: String? = null

        val primaryBlocks = mutableListOf<BlockNode>()
        val tocEntries = mutableListOf<TocEntry>()
        val footnotes = linkedMapOf<String, FootnoteBody>()
        val extractedAssets = linkedMapOf<String, String>()
        var bodyCount = 0

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                when (parser.localTag()) {
                    "FictionBook" -> sawFictionBookRoot = true
                    "description" -> {
                        parseDescription(
                            parser = parser,
                            onTitle = { bookTitle = it },
                            onAuthor = { authors += it },
                            onTranslator = { translators += it },
                            onSeries = { name, num ->
                                seriesName = name
                                seriesNumber = num
                            },
                            onGenre = { if (it.isNotBlank()) genres += it },
                            onKeywords = { kw ->
                                kw.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }.forEach { keywords += it }
                            },
                            onAnnotation = { annotation = it },
                            onLang = { if (it.isNotBlank()) lang = it.trim().lowercase() },
                            onSrcLang = { if (it.isNotBlank()) srcLang = it.trim().lowercase() },
                            onDate = { dateYear = it },
                            onPublishInfo = { pub, c, yr, code ->
                                if (!pub.isNullOrBlank()) publisher = pub
                                if (!c.isNullOrBlank()) city = c
                                if (!yr.isNullOrBlank()) publishYear = yr
                                if (!code.isNullOrBlank()) isbn = code
                            },
                            onDocId = { docId = it },
                            onCoverId = { coverHrefId = it.removePrefix("#") },
                        )
                    }
                    "body" -> {
                        val bodyName = parser.getAttributeValue(null, "name")?.trim()?.lowercase()
                        val isNotesBody = bodyName == "notes" || bodyName == "comments" || bodyCount > 0 && bodyName != null
                        if (!isNotesBody && bodyCount == 0) {
                            bodyCount++
                            parsePrimaryBody(parser, primaryBlocks, tocEntries)
                        } else {
                            bodyCount++
                            parseNotesBody(parser, footnotes)
                        }
                    }
                    "binary" -> {
                        val binId = parser.getAttributeValue(null, "id")?.trim()?.removePrefix("#").orEmpty()
                        val contentType = parser.getAttributeValue(null, "content-type")
                        val storedPath = streamDecodeBinaryElement(parser, binId, contentType, assetSink)
                        if (binId.isNotEmpty() && storedPath != null) {
                            extractedAssets[binId] = storedPath
                        }
                    }
                }
            } else if (event == XmlPullParser.END_TAG && parser.localTag() == "FictionBook") {
                closedFictionBookRoot = true
            }
            event = parser.next()
        }

        if (!sawFictionBookRoot || !closedFictionBookRoot || (bookTitle.isBlank() && primaryBlocks.isEmpty())) {
            return BookParseResult.Error(
                BookParseError.CorruptOrIncompleteBook("Incomplete FB2 document: root tag not closed or empty"),
            )
        }

        val resolvedCoverId = when {
            coverHrefId != null && extractedAssets.containsKey(coverHrefId) -> coverHrefId
            coverHrefId != null -> extractedAssets.keys.firstOrNull { it.equals(coverHrefId, ignoreCase = true) }
            else -> null
        }

        val metadata = BookMetadata(
            documentId = docId,
            format = BookFormat.FB2,
            title = bookTitle.ifBlank { "Untitled" },
            authors = authors,
            translators = translators,
            seriesName = seriesName,
            seriesNumber = seriesNumber,
            genres = genres.distinct(),
            keywords = keywords.distinct(),
            annotation = annotation.trim(),
            lang = lang,
            srcLang = srcLang,
            publishYear = publishYear ?: dateYear,
            publisher = publisher,
            city = city,
            isbn = isbn,
            hasCover = resolvedCoverId != null,
            coverAssetId = resolvedCoverId,
        )

        return BookParseResult.Success(
            BookDocument(
                metadata = metadata,
                bodies = listOf(BookBody(name = null, blocks = primaryBlocks)),
                toc = tocEntries,
                footnotes = footnotes,
                extractedAssets = extractedAssets,
            ),
        )
    }

    private fun parseDescription(
        parser: XmlPullParser,
        onTitle: (String) -> Unit,
        onAuthor: (AuthorInfo) -> Unit,
        onTranslator: (AuthorInfo) -> Unit,
        onSeries: (String?, Int?) -> Unit,
        onGenre: (String) -> Unit,
        onKeywords: (String) -> Unit,
        onAnnotation: (String) -> Unit,
        onLang: (String) -> Unit,
        onSrcLang: (String) -> Unit,
        onDate: (String) -> Unit,
        onPublishInfo: (String?, String?, String?, String?) -> Unit,
        onDocId: (String) -> Unit,
        onCoverId: (String) -> Unit,
    ) {
        val startDepth = parser.depth
        var section = ""
        while (true) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) throw IllegalStateException("Truncated <description>")
            if (ev == XmlPullParser.END_TAG && parser.depth == startDepth && parser.localTag() == "description") {
                break
            }
            if (ev == XmlPullParser.START_TAG) {
                val tag = parser.localTag()
                when {
                    parser.depth == startDepth + 1 -> section = tag
                    section == "title-info" -> when (tag) {
                        "book-title" -> onTitle(readSimpleText(parser).normalizeSpaces())
                        "author" -> parsePerson(parser)?.let(onAuthor)
                        "translator" -> parsePerson(parser)?.let(onTranslator)
                        "genre" -> onGenre(readSimpleText(parser).trim())
                        "keywords" -> onKeywords(readSimpleText(parser))
                        "annotation" -> onAnnotation(readAnnotationText(parser))
                        "lang" -> onLang(readSimpleText(parser))
                        "src-lang" -> onSrcLang(readSimpleText(parser))
                        "date" -> {
                            val attrVal = parser.getAttributeValue(null, "value")
                            val bodyVal = readSimpleText(parser).trim()
                            val yr = extractYear(bodyVal) ?: extractYear(attrVal.orEmpty())
                            if (yr != null) onDate(yr)
                        }
                        "coverpage" -> {
                            parseCoverpage(parser)?.let(onCoverId)
                        }
                        "sequence" -> {
                            val name = parser.getAttributeValue(null, "name")?.trim()?.takeIf { it.isNotEmpty() }
                            val num = parser.getAttributeValue(null, "number")?.trim()?.toIntOrNull()
                            if (name != null) onSeries(name, num)
                        }
                    }
                    section == "publish-info" -> when (tag) {
                        "publisher" -> onPublishInfo(readSimpleText(parser).normalizeSpaces(), null, null, null)
                        "city" -> onPublishInfo(null, readSimpleText(parser).normalizeSpaces(), null, null)
                        "year" -> onPublishInfo(null, null, readSimpleText(parser).trim(), null)
                        "isbn" -> onPublishInfo(null, null, null, readSimpleText(parser).trim())
                    }
                    section == "document-info" && tag == "id" -> {
                        val idVal = readSimpleText(parser).trim()
                        if (idVal.isNotEmpty()) onDocId(idVal)
                    }
                }
            }
        }
    }

    private fun parsePerson(parser: XmlPullParser): AuthorInfo? {
        val startDepth = parser.depth
        val endName = parser.localTag()
        var first = ""
        var middle = ""
        var last = ""
        var nick = ""
        while (true) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) throw IllegalStateException("Truncated <$endName>")
            if (ev == XmlPullParser.END_TAG && parser.depth == startDepth && parser.localTag() == endName) break
            if (ev == XmlPullParser.START_TAG) {
                when (parser.localTag()) {
                    "first-name" -> first = readSimpleText(parser).normalizeSpaces()
                    "middle-name" -> middle = readSimpleText(parser).normalizeSpaces()
                    "last-name" -> last = readSimpleText(parser).normalizeSpaces()
                    "nickname" -> nick = readSimpleText(parser).normalizeSpaces()
                }
            }
        }
        val info = AuthorInfo(first, middle, last, nick)
        return info.takeIf { it.fullName.isNotEmpty() }
    }

    private fun parseCoverpage(parser: XmlPullParser): String? {
        val startDepth = parser.depth
        var href: String? = null
        while (true) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) throw IllegalStateException("Truncated <coverpage>")
            if (ev == XmlPullParser.END_TAG && parser.depth == startDepth && parser.localTag() == "coverpage") break
            if (ev == XmlPullParser.START_TAG && parser.localTag() == "image") {
                href = parser.findHrefAttribute()
            }
        }
        return href
    }

    private fun readAnnotationText(parser: XmlPullParser): String {
        val startDepth = parser.depth
        val paragraphs = mutableListOf<String>()
        while (true) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) throw IllegalStateException("Truncated <annotation>")
            if (ev == XmlPullParser.END_TAG && parser.depth == startDepth && parser.localTag() == "annotation") break
            if (ev == XmlPullParser.START_TAG && parser.localTag() == "p") {
                val pText = parseInlineStyledText(parser, "p").text.trim()
                if (pText.isNotEmpty()) paragraphs += pText
            }
        }
        return paragraphs.joinToString("\n\n")
    }

    private fun parsePrimaryBody(
        parser: XmlPullParser,
        blocks: MutableList<BlockNode>,
        toc: MutableList<TocEntry>,
    ) {
        val bodyDepth = parser.depth
        while (true) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) throw IllegalStateException("Truncated <body>")
            if (ev == XmlPullParser.END_TAG && parser.depth == bodyDepth && parser.localTag() == "body") break
            if (ev == XmlPullParser.START_TAG) {
                when (parser.localTag()) {
                    "title" -> {
                        val titleStyled = parseTitleElement(parser)
                        if (titleStyled.text.isNotBlank()) {
                            blocks += BlockNode.SectionTitleBlock(
                                sectionId = "__book_title__",
                                depth = 0,
                                content = titleStyled,
                                pageBreakBefore = true,
                                pageBreakAfter = true,
                            )
                        }
                    }
                    "epigraph" -> parseEpigraph(parser)?.let { blocks += it }
                    "cite" -> parseCiteIntoBlocks(parser, sectionDepth = 0, blocks = blocks, toc = toc, collectToc = true)
                    "image" -> parseImageTag(parser)?.let { blocks += it }
                    "section" -> parseSection(parser, sectionDepth = 0, blocks = blocks, toc = toc, collectToc = true)
                    "p" -> {
                        val styled = parseInlineStyledText(parser, "p")
                        if (styled.text.isNotEmpty()) blocks += buildParagraphBlock(styled)
                    }
                }
            }
        }
        enrichFb2CodeRunsInPlace(blocks)
    }

    private fun parseSection(
        parser: XmlPullParser,
        sectionDepth: Int,
        blocks: MutableList<BlockNode>,
        toc: MutableList<TocEntry>?,
        collectToc: Boolean,
    ) {
        val startDepth = parser.depth
        val sectionId = parser.getAttributeValue(null, "id")?.trim()?.takeIf { it.isNotEmpty() }

        while (true) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) throw IllegalStateException("Truncated <section>")
            if (ev == XmlPullParser.END_TAG && parser.depth == startDepth && parser.localTag() == "section") break
            if (ev == XmlPullParser.START_TAG) {
                when (parser.localTag()) {
                    "title" -> {
                        val titleStyled = parseTitleElement(parser)
                        if (titleStyled.text.isNotBlank()) {
                            val blockIdx = blocks.size
                            blocks += BlockNode.SectionTitleBlock(
                                sectionId = sectionId,
                                depth = sectionDepth,
                                content = titleStyled,
                                pageBreakBefore = collectToc,
                                pageBreakAfter = false,
                            )
                            if (collectToc && toc != null) {
                                toc += TocEntry(
                                    id = sectionId,
                                    title = titleStyled.text.replace('\n', ' ').normalizeSpaces(),
                                    depth = sectionDepth,
                                    locator = BookLocator(bodyIndex = 0, blockIndex = blockIdx, charOffset = 0),
                                )
                            }
                        }
                    }
                    "subtitle" -> {
                        val styled = parseInlineStyledText(parser, "subtitle")
                        if (styled.text.isNotBlank()) {
                            blocks += BlockNode.SubtitleBlock(styled)
                        }
                    }
                    "p" -> {
                        val styled = parseInlineStyledText(parser, "p")
                        if (styled.text.isNotEmpty()) {
                            blocks += buildParagraphBlock(styled)
                        }
                    }
                    "epigraph" -> {
                        parseEpigraph(parser)?.let { blocks += it }
                    }
                    "annotation" -> {
                        parseCiteIntoBlocks(
                            parser = parser,
                            sectionDepth = sectionDepth,
                            blocks = blocks,
                            toc = null,
                            collectToc = false,
                        )
                    }
                    "poem" -> {
                        parsePoem(parser)?.let { blocks += it }
                    }
                    "cite" -> {
                        parseCiteIntoBlocks(
                            parser = parser,
                            sectionDepth = sectionDepth,
                            blocks = blocks,
                            toc = toc,
                            collectToc = collectToc,
                        )
                    }
                    "table" -> {
                        parseTable(parser)?.let { blocks += it }
                    }
                    "image" -> {
                        parseImageTag(parser)?.let { blocks += it }
                    }
                    "empty-line" -> {
                        skipCurrentTag(parser)
                        blocks += BlockNode.EmptyLineBlock
                    }
                    "section" -> {
                        parseSection(
                            parser = parser,
                            sectionDepth = sectionDepth + 1,
                            blocks = blocks,
                            toc = toc,
                            collectToc = collectToc,
                        )
                    }
                }
            }
        }
    }

    private fun parseNotesBody(parser: XmlPullParser, footnotes: MutableMap<String, FootnoteBody>) {
        val bodyDepth = parser.depth
        while (true) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) throw IllegalStateException("Truncated notes <body>")
            if (ev == XmlPullParser.END_TAG && parser.depth == bodyDepth && parser.localTag() == "body") break
            if (ev == XmlPullParser.START_TAG && parser.localTag() == "section") {
                val noteId = parser.getAttributeValue(null, "id")?.trim()?.removePrefix("#").orEmpty()
                val noteBlocks = mutableListOf<BlockNode>()
                parseSection(parser, sectionDepth = 0, blocks = noteBlocks, toc = null, collectToc = false)
                if (noteId.isNotEmpty()) {
                    enrichFb2CodeRunsInPlace(noteBlocks)
                    val titleBlock = noteBlocks.firstOrNull() as? BlockNode.SectionTitleBlock
                    val contentBlocks = if (titleBlock != null) noteBlocks.drop(1) else noteBlocks
                    footnotes[noteId] = FootnoteBody(
                        id = noteId,
                        title = titleBlock?.plainText,
                        blocks = contentBlocks,
                    )
                }
            }
        }
    }

    private fun parseTitleElement(parser: XmlPullParser): StyledText {
        val startDepth = parser.depth
        val endTag = parser.localTag()
        val lines = mutableListOf<StyledText>()
        while (true) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) throw IllegalStateException("Truncated <$endTag>")
            if (ev == XmlPullParser.END_TAG && parser.depth == startDepth && parser.localTag() == endTag) break
            if (ev == XmlPullParser.START_TAG && (parser.localTag() == "p" || parser.localTag() == "v")) {
                val p = parseInlineStyledText(parser, parser.localTag())
                if (p.text.isNotBlank()) lines += p
            }
        }
        return joinStyledLines(lines, "\n")
    }

    private fun parseEpigraph(parser: XmlPullParser): BlockNode.EpigraphBlock? {
        val startDepth = parser.depth
        val paragraphs = mutableListOf<StyledText>()
        var author: StyledText? = null
        while (true) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) throw IllegalStateException("Truncated <epigraph>")
            if (ev == XmlPullParser.END_TAG && parser.depth == startDepth && parser.localTag() == "epigraph") break
            if (ev == XmlPullParser.START_TAG) {
                when (parser.localTag()) {
                    "p" -> {
                        val p = parseInlineStyledText(parser, "p")
                        if (p.text.isNotBlank()) paragraphs += p
                    }
                    "poem" -> {
                        parsePoem(parser)?.let { poem ->
                            paragraphs += StyledText(poem.plainText)
                        }
                    }
                    "cite" -> {
                        parseCite(parser)?.let { cite ->
                            paragraphs.addAll(cite.paragraphs)
                        }
                    }
                    "text-author" -> author = EpigraphMetrics.normalizeAuthor(parseInlineStyledText(parser, "text-author"))
                }
            }
        }
        return if (paragraphs.isNotEmpty() || author != null) {
            BlockNode.EpigraphBlock(paragraphs, author)
        } else {
            null
        }
    }

    private fun parsePoem(parser: XmlPullParser): BlockNode.PoemBlock? {
        val startDepth = parser.depth
        var title: StyledText? = null
        val stanzas = mutableListOf<PoemStanza>()
        var author: StyledText? = null
        while (true) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) throw IllegalStateException("Truncated <poem>")
            if (ev == XmlPullParser.END_TAG && parser.depth == startDepth && parser.localTag() == "poem") break
            if (ev == XmlPullParser.START_TAG) {
                when (parser.localTag()) {
                    "title" -> title = parseTitleElement(parser)
                    "stanza" -> {
                        val verses = mutableListOf<StyledText>()
                        val stanzaDepth = parser.depth
                        while (true) {
                            val sev = parser.next()
                            if (sev == XmlPullParser.END_DOCUMENT) throw IllegalStateException("Truncated <stanza>")
                            if (sev == XmlPullParser.END_TAG && parser.depth == stanzaDepth && parser.localTag() == "stanza") break
                            if (sev == XmlPullParser.START_TAG && (parser.localTag() == "v" || parser.localTag() == "p")) {
                                verses += parseInlineStyledText(parser, parser.localTag())
                            }
                        }
                        if (verses.isNotEmpty()) stanzas += PoemStanza(verses)
                    }
                    "v" -> {
                        val v = parseInlineStyledText(parser, "v")
                        stanzas += PoemStanza(listOf(v))
                    }
                    "text-author" -> author = parseInlineStyledText(parser, "text-author")
                }
            }
        }
        return if (stanzas.isNotEmpty()) BlockNode.PoemBlock(title, stanzas, author) else null
    }

    private fun parseCiteIntoBlocks(
        parser: XmlPullParser,
        sectionDepth: Int,
        blocks: MutableList<BlockNode>,
        toc: MutableList<TocEntry>?,
        collectToc: Boolean,
    ) {
        val startDepth = parser.depth
        val endTag = parser.localTag()
        val citeId = if (endTag == "cite") parser.getAttributeValue(null, "id")?.trim().orEmpty() else ""

        if (citeId.startsWith("callout_", ignoreCase = true)) {
            parseFb2CalloutCite(parser, startDepth, endTag)?.let { blocks += it }
            return
        }
        if (citeId.startsWith("formula_", ignoreCase = true)) {
            parseFb2FormulaCite(parser, startDepth, endTag)?.let { blocks += it }
            return
        }

        val pendingParas = mutableListOf<StyledText>()
        var author: StyledText? = null

        fun flushQuoteParas() {
            if (pendingParas.isNotEmpty() || author != null) {
                blocks += BlockNode.QuoteBlock(pendingParas.toList(), author)
                pendingParas.clear()
                author = null
            }
        }

        while (true) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) throw IllegalStateException("Truncated <$endTag>")
            if (ev == XmlPullParser.END_TAG && parser.depth == startDepth && parser.localTag() == endTag) break
            if (ev == XmlPullParser.START_TAG) {
                when (parser.localTag()) {
                    "subtitle" -> {
                        flushQuoteParas()
                        val sub = parseInlineStyledText(parser, "subtitle")
                        if (sub.text.isNotBlank()) {
                            val blkIdx = blocks.size
                            blocks += BlockNode.SubtitleBlock(content = sub, inCite = true)
                            if (collectToc && toc != null) {
                                toc += TocEntry(
                                    id = null,
                                    title = sub.text.replace('\n', ' ').normalizeSpaces(),
                                    depth = (sectionDepth + 1).coerceAtLeast(1),
                                    locator = BookLocator(bodyIndex = 0, blockIndex = blkIdx, charOffset = 0),
                                )
                            }
                        }
                    }
                    "p" -> {
                        val p = parseInlineStyledText(parser, "p")
                        if (p.text.isNotBlank()) pendingParas += p
                    }
                    "text-author" -> author = parseInlineStyledText(parser, "text-author")
                }
            }
        }
        flushQuoteParas()
    }

    private fun parseFb2CalloutCite(
        parser: XmlPullParser,
        startDepth: Int,
        endTag: String,
    ): BlockNode.CalloutBlock? {
        var explicitSubtitle: StyledText? = null
        val paragraphs = mutableListOf<StyledText>()
        while (true) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) throw IllegalStateException("Truncated <$endTag>")
            if (ev == XmlPullParser.END_TAG && parser.depth == startDepth && parser.localTag() == endTag) break
            if (ev == XmlPullParser.START_TAG) {
                when (parser.localTag()) {
                    "subtitle" -> {
                        val sub = parseInlineStyledText(parser, "subtitle")
                        if (sub.text.isNotBlank()) {
                            if (explicitSubtitle == null && paragraphs.isEmpty()) {
                                explicitSubtitle = sub
                            } else {
                                paragraphs += sub
                            }
                        }
                    }
                    "p", "text-author" -> {
                        val p = parseInlineStyledText(parser, parser.localTag())
                        if (p.text.isNotBlank()) paragraphs += p
                    }
                }
            }
        }
        val (kicker, bodyParas) = if (explicitSubtitle != null) {
            CalloutMetrics.uppercaseKicker(explicitSubtitle) to paragraphs.toList()
        } else {
            CalloutMetrics.splitFbParagraphsIntoKickerAndBody(paragraphs)
        }
        return if (kicker != null || bodyParas.isNotEmpty()) {
            BlockNode.CalloutBlock(kicker = kicker, paragraphs = bodyParas)
        } else {
            null
        }
    }

    private fun parseFb2FormulaCite(
        parser: XmlPullParser,
        startDepth: Int,
        endTag: String,
    ): BlockNode.FormulaBlock? {
        val paragraphs = mutableListOf<StyledText>()
        while (true) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) throw IllegalStateException("Truncated <$endTag>")
            if (ev == XmlPullParser.END_TAG && parser.depth == startDepth && parser.localTag() == endTag) break
            if (ev == XmlPullParser.START_TAG) {
                when (parser.localTag()) {
                    "p", "subtitle", "text-author" -> {
                        val p = parseInlineStyledText(parser, parser.localTag())
                        if (p.text.isNotBlank()) paragraphs += p
                    }
                }
            }
        }
        return if (paragraphs.isNotEmpty()) BlockNode.FormulaBlock(paragraphs = paragraphs) else null
    }

    private fun parseCite(parser: XmlPullParser): BlockNode.QuoteBlock? {
        val startDepth = parser.depth
        val endTag = parser.localTag()
        val paragraphs = mutableListOf<StyledText>()
        var author: StyledText? = null
        while (true) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) throw IllegalStateException("Truncated <$endTag>")
            if (ev == XmlPullParser.END_TAG && parser.depth == startDepth && parser.localTag() == endTag) break
            if (ev == XmlPullParser.START_TAG) {
                when (parser.localTag()) {
                    "p", "subtitle" -> {
                        val p = parseInlineStyledText(parser, parser.localTag())
                        if (p.text.isNotBlank()) paragraphs += p
                    }
                    "text-author" -> author = parseInlineStyledText(parser, "text-author")
                }
            }
        }
        return if (paragraphs.isNotEmpty()) BlockNode.QuoteBlock(paragraphs, author) else null
    }

    private fun parseTable(parser: XmlPullParser): BlockNode.TableBlock? {
        val startDepth = parser.depth
        val rows = mutableListOf<TableRow>()
        while (true) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) throw IllegalStateException("Truncated <table>")
            if (ev == XmlPullParser.END_TAG && parser.depth == startDepth && parser.localTag() == "table") break
            if (ev == XmlPullParser.START_TAG && parser.localTag() == "tr") {
                val trDepth = parser.depth
                val cells = mutableListOf<TableCell>()
                while (true) {
                    val cev = parser.next()
                    if (cev == XmlPullParser.END_DOCUMENT) throw IllegalStateException("Truncated <tr>")
                    if (cev == XmlPullParser.END_TAG && parser.depth == trDepth && parser.localTag() == "tr") break
                    if (cev == XmlPullParser.START_TAG && (parser.localTag() == "th" || parser.localTag() == "td")) {
                        val isHeader = parser.localTag() == "th"
                        val content = parseInlineStyledText(parser, parser.localTag())
                        cells += TableCell(content, isHeader)
                    }
                }
                if (cells.isNotEmpty()) rows += TableRow(cells)
            }
        }
        return if (rows.isNotEmpty()) BlockNode.TableBlock(rows) else null
    }

    private fun parseImageTag(parser: XmlPullParser): BlockNode.ImageBlock? {
        val href = parser.findHrefAttribute()?.removePrefix("#")?.trim()
        val caption = parser.getAttributeValue(null, "title")?.trim()?.takeIf { it.isNotEmpty() }
            ?: parser.getAttributeValue(null, "alt")?.trim()?.takeIf { it.isNotEmpty() }
        skipCurrentTag(parser)
        return if (!href.isNullOrEmpty()) BlockNode.ImageBlock(href, caption) else null
    }

    private fun streamDecodeBinaryElement(
        parser: XmlPullParser,
        assetId: String,
        contentType: String?,
        assetSink: AssetSink,
    ): String? {
        val startDepth = parser.depth
        val sinkPair = if (assetId.isNotEmpty()) assetSink.openAssetOutput(assetId, contentType) else null
        val targetOut = sinkPair?.second
        val decoder = Base64.getMimeDecoder()
        val quartet = ByteArray(4096)
        var qLen = 0
        val holder = IntArray(2)

        fun flushQuartets(final: Boolean) {
            if (qLen == 0) return
            val usable = if (final) qLen else (qLen / 4) * 4
            if (usable > 0 && targetOut != null) {
                val decoded = decoder.decode(quartet.copyOfRange(0, usable))
                targetOut.write(decoded)
            }
            val rem = qLen - usable
            if (rem > 0) {
                System.arraycopy(quartet, usable, quartet, 0, rem)
            }
            qLen = rem
        }

        try {
            while (true) {
                val ev = parser.next()
                if (ev == XmlPullParser.END_DOCUMENT) throw IllegalStateException("Truncated <binary>")
                if (ev == XmlPullParser.END_TAG && parser.depth == startDepth && parser.localTag() == "binary") break
                if (ev == XmlPullParser.TEXT) {
                    val chars = parser.getTextCharacters(holder)
                    val start = holder[0]
                    val len = holder[1]
                    for (i in start until start + len) {
                        val c = chars[i]
                        if (c.code <= 32) continue
                        quartet[qLen++] = c.code.toByte()
                        if (qLen == quartet.size) {
                            flushQuartets(final = false)
                        }
                    }
                }
            }
            flushQuartets(final = true)
            targetOut?.flush()
            return sinkPair?.first
        } finally {
            runCatching { targetOut?.close() }
        }
    }

    companion object {
        fun createLenientFactory(): XmlPullParserFactory {
            return XmlPullParserFactory.newInstance().apply {
                isNamespaceAware = true
            }
        }
    }
}

internal data class ActiveSpan(
    val type: SpanStyleType,
    val start: Int,
    val depth: Int,
    val targetId: String? = null,
)

internal fun parseInlineStyledText(
    parser: XmlPullParser,
    endLocalTag: String,
    inlineImageCollector: ((String) -> Unit)? = null,
): StyledText {
    val startDepth = parser.depth
    val sb = StringBuilder()
    val openSpans = ArrayDeque<ActiveSpan>()
    val completedSpans = mutableListOf<InlineSpan>()

    while (true) {
        val ev = parser.next()
        if (ev == XmlPullParser.END_DOCUMENT) throw IllegalStateException("Truncated <$endLocalTag>")
        if (ev == XmlPullParser.END_TAG && parser.depth == startDepth && parser.localTag() == endLocalTag) break
        when (ev) {
            XmlPullParser.TEXT -> {
                val raw = parser.text.orEmpty()
                appendCollapsedInlineText(sb, raw, preserveWhitespace = openSpans.any { it.type == SpanStyleType.CODE })
            }
            XmlPullParser.START_TAG -> {
                val tag = parser.localTag().lowercase()
                when (tag) {
                    "strong", "b" -> openSpans.addLast(ActiveSpan(SpanStyleType.BOLD, sb.length, parser.depth))
                    "emphasis", "i", "em" -> openSpans.addLast(ActiveSpan(SpanStyleType.ITALIC, sb.length, parser.depth))
                    "strikethrough", "s", "del" -> openSpans.addLast(ActiveSpan(SpanStyleType.STRIKETHROUGH, sb.length, parser.depth))
                    "u" -> openSpans.addLast(ActiveSpan(SpanStyleType.UNDERLINE, sb.length, parser.depth))
                    "code", "tt" -> openSpans.addLast(ActiveSpan(SpanStyleType.CODE, sb.length, parser.depth))
                    "sub" -> openSpans.addLast(ActiveSpan(SpanStyleType.SUBSCRIPT, sb.length, parser.depth))
                    "sup" -> openSpans.addLast(ActiveSpan(SpanStyleType.SUPERSCRIPT, sb.length, parser.depth))
                    "a", "note" -> {
                        val href = (parser.findHrefAttribute() ?: parser.getAttributeValue(null, "href"))?.trim()
                        val linkType = parser.getAttributeValue(null, "type")?.lowercase()
                        val isNote = tag == "note" || linkType == "note" || (href != null && href.startsWith("#"))
                        val cleanTarget = href?.removePrefix("#")?.trim()
                        val spanType = if (isNote) SpanStyleType.FOOTNOTE_REF else SpanStyleType.LINK
                        openSpans.addLast(ActiveSpan(spanType, sb.length, parser.depth, cleanTarget))
                    }
                    "img", "image" -> {
                        val src = parser.getAttributeValue(null, "src") ?: parser.findHrefAttribute()?.removePrefix("#")
                        if (!src.isNullOrBlank()) inlineImageCollector?.invoke(src.trim())
                    }
                    "br" -> sb.append('\n')
                }
            }
            XmlPullParser.END_TAG -> {
                val closingDepth = parser.depth
                while (openSpans.isNotEmpty() && openSpans.last().depth >= closingDepth) {
                    val active = openSpans.removeLast()
                    if (sb.length > active.start) {
                        completedSpans += InlineSpan(active.start, sb.length, active.type, active.targetId)
                    } else if (active.type == SpanStyleType.FOOTNOTE_REF && !active.targetId.isNullOrEmpty()) {
                        val fallbackLabel = "[*]"
                        val s = sb.length
                        sb.append(fallbackLabel)
                        completedSpans += InlineSpan(s, sb.length, active.type, active.targetId)
                    }
                }
            }
        }
    }

    return trimStyledText(sb.toString(), completedSpans)
}

private fun appendCollapsedInlineText(sb: StringBuilder, chunk: String, preserveWhitespace: Boolean) {
    if (preserveWhitespace) {
        sb.append(chunk)
        return
    }
    for (ch in chunk) {
        if (ch == '\r' || ch == '\n' || ch == '\t' || ch == ' ') {
            if (sb.isNotEmpty() && sb[sb.length - 1] != ' ' && sb[sb.length - 1] != '\n') {
                sb.append(' ')
            }
        } else {
            sb.append(ch)
        }
    }
}

private fun trimStyledText(raw: String, spans: List<InlineSpan>): StyledText {
    var leading = 0
    while (leading < raw.length && raw[leading] == ' ') leading++
    var trailing = raw.length
    while (trailing > leading && raw[trailing - 1] == ' ') trailing--
    if (leading == 0 && trailing == raw.length) return StyledText(raw, spans)
    val trimmed = raw.substring(leading, trailing)
    val shifted = spans.mapNotNull { span ->
        val s = (span.start - leading).coerceIn(0, trimmed.length)
        val e = (span.end - leading).coerceIn(s, trimmed.length)
        if (e > s) span.copy(start = s, end = e) else null
    }
    return StyledText(trimmed, shifted)
}

internal fun joinStyledLines(lines: List<StyledText>, separator: String): StyledText {
    if (lines.isEmpty()) return StyledText("")
    if (lines.size == 1) return lines[0]
    val sb = StringBuilder()
    val spans = mutableListOf<InlineSpan>()
    lines.forEachIndexed { idx, item ->
        if (idx > 0) sb.append(separator)
        val offset = sb.length
        sb.append(item.text)
        item.spans.forEach { sp ->
            spans += sp.copy(start = sp.start + offset, end = sp.end + offset)
        }
    }
    return StyledText(sb.toString(), spans)
}

internal fun readSimpleText(parser: XmlPullParser): String {
    val startDepth = parser.depth
    val endTag = parser.localTag()
    val sb = StringBuilder()
    while (true) {
        val ev = parser.next()
        if (ev == XmlPullParser.END_DOCUMENT) throw IllegalStateException("Truncated <$endTag>")
        if (ev == XmlPullParser.END_TAG && parser.depth == startDepth && parser.localTag() == endTag) break
        if (ev == XmlPullParser.TEXT) {
            sb.append(parser.text.orEmpty())
        }
    }
    return sb.toString()
}

internal fun skipCurrentTag(parser: XmlPullParser) {
    val startDepth = parser.depth
    val endTag = parser.localTag()
    while (true) {
        val ev = parser.next()
        if (ev == XmlPullParser.END_DOCUMENT) throw IllegalStateException("Truncated <$endTag>")
        if (ev == XmlPullParser.END_TAG && parser.depth == startDepth && parser.localTag() == endTag) break
    }
}

internal fun XmlPullParser.localTag(): String {
    val n = name ?: return ""
    val colon = n.indexOf(':')
    return if (colon >= 0) n.substring(colon + 1) else n
}

internal fun XmlPullParser.findHrefAttribute(): String? {
    for (i in 0 until attributeCount) {
        val attrName = getAttributeName(i) ?: continue
        val local = attrName.substringAfter(':')
        if (local.equals("href", ignoreCase = true)) {
            return getAttributeValue(i)
        }
    }
    return null
}

internal fun buildParagraphBlock(styled: StyledText): BlockNode.ParagraphBlock {
    val txt = styled.text
    val isPureBlankOrNbsp = txt.all { it == '\u00A0' || it == ' ' }
    val entireParagraphIsCode = isPureBlankOrNbsp ||
        styled.spans.any { it.type == SpanStyleType.CODE && it.start == 0 && it.end >= txt.length }
    val firstNonSpace = txt.firstOrNull { !it.isWhitespace() && it != '\u00A0' }
    val isBullet = !entireParagraphIsCode && (firstNonSpace == '•' || firstNonSpace == '▪' || firstNonSpace == '◦' || firstNonSpace == '—')
    return BlockNode.ParagraphBlock(
        content = styled,
        indentFirstLine = !entireParagraphIsCode,
        isCodeBlockLine = entireParagraphIsCode,
        isBulletItem = isBullet,
    )
}

internal fun enrichFb2CodeRunsInPlace(blocks: MutableList<BlockNode>) {
    var i = 0
    while (i < blocks.size) {
        val first = blocks[i]
        if (first is BlockNode.ParagraphBlock && first.isCodeBlockLine) {
            var j = i + 1
            while (j < blocks.size) {
                val nxt = blocks[j]
                if (nxt is BlockNode.ParagraphBlock && nxt.isCodeBlockLine) {
                    j++
                } else {
                    break
                }
            }
            val runBlocks = (i until j).map { blocks[it] as BlockNode.ParagraphBlock }
            val hasRealCodeContent = runBlocks.any { blk ->
                blk.content.text.any { ch -> ch != '\u00A0' && !ch.isWhitespace() }
            }
            if (!hasRealCodeContent) {
                // Pure <p>&#160;</p> spacer paragraph in fiction FB2: render as clean EmptyLineBlock, never an empty code card
                for (k in i until j) {
                    blocks[k] = BlockNode.EmptyLineBlock
                }
            } else {
                val enrichedLines = CodeSyntaxHighlighter.enrichFb2CodeRun(runBlocks.map { it.content })
                for (offset in runBlocks.indices) {
                    blocks[i + offset] = runBlocks[offset].copy(
                        content = enrichedLines[offset],
                        startsNewCodeBlock = offset == 0,
                    )
                }
            }
            i = j
        } else {
            i++
        }
    }
}

internal fun String.normalizeSpaces(): String = trim().replace(Regex("\\s+"), " ")

internal fun extractYear(raw: String): String? {
    val m = Regex("(1[5-9]\\d{2}|20\\d{2})").find(raw)
    return m?.value
}

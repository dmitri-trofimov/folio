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
import dev.vibecoder.folio.core.domain.PoemStanza
import dev.vibecoder.folio.core.domain.StyledText
import dev.vibecoder.folio.core.domain.TableCell
import dev.vibecoder.folio.core.domain.TableRow
import dev.vibecoder.folio.core.domain.TocEntry
import java.io.ByteArrayInputStream
import java.io.InputStreamReader
import java.util.zip.ZipInputStream
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

class Fb3Parser(
    private val xmlFactory: XmlPullParserFactory = Fb2Parser.createLenientFactory(),
) {

    private data class OpcRel(
        val id: String,
        val type: String,
        val target: String,
    )

    fun parse(zipBytes: ByteArray, assetSink: AssetSink = DiscardAssetSink): BookParseResult {
        return try {
            val entries = readZipEntries(zipBytes)
            if (!entries.containsKey("[Content_Types].xml") && !entries.containsKey("_rels/.rels")) {
                return BookParseResult.Error(BookParseError.UnsupportedContainer("Not an OPC FB3 package"))
            }

            val rootRels = entries["_rels/.rels"]?.let { parseRelationships(it) }.orEmpty()
            val descRel = rootRels.firstOrNull {
                it.type.endsWith("/Book", ignoreCase = true) ||
                    it.target.endsWith("description.xml", ignoreCase = true)
            }
            val descPath = descRel?.let { OpcPathNormalizer.resolve("", it.target) }
                ?: entries.keys.firstOrNull { it.endsWith("description.xml", ignoreCase = true) }
                ?: return BookParseResult.Error(BookParseError.CorruptOrIncompleteBook("Missing FB3 description.xml"))

            val thumbRel = rootRels.firstOrNull {
                it.type.contains("thumbnail", ignoreCase = true) || it.type.contains("cover", ignoreCase = true)
            }
            val thumbPath = thumbRel?.let { OpcPathNormalizer.resolve("", it.target) }

            val descBytes = entries[descPath]
                ?: return BookParseResult.Error(BookParseError.CorruptOrIncompleteBook("Missing entry $descPath"))

            val descRelsPath = OpcPathNormalizer.relsPathForPart(descPath)
            val descRels = entries[descRelsPath]?.let { parseRelationships(it) }.orEmpty()
            val bodyRel = descRels.firstOrNull {
                it.type.endsWith("/body", ignoreCase = true) || it.target.endsWith("body.xml", ignoreCase = true)
            }
            val bodyPath = bodyRel?.let { OpcPathNormalizer.resolve(descPath, it.target) }
                ?: entries.keys.firstOrNull { it.endsWith("body.xml", ignoreCase = true) }
                ?: return BookParseResult.Error(BookParseError.CorruptOrIncompleteBook("Missing FB3 body.xml"))

            val bodyBytes = entries[bodyPath]
                ?: return BookParseResult.Error(BookParseError.CorruptOrIncompleteBook("Missing entry $bodyPath"))

            val bodyRelsPath = OpcPathNormalizer.relsPathForPart(bodyPath)
            val bodyRels = entries[bodyRelsPath]?.let { parseRelationships(it) }.orEmpty()
            val rIdToZipPath = bodyRels.associate { rel ->
                rel.id to OpcPathNormalizer.resolve(bodyPath, rel.target)
            }

            val extractedAssets = linkedMapOf<String, String>()
            var coverAssetId: String? = null

            if (thumbPath != null && entries.containsKey(thumbPath)) {
                val id = "cover_" + thumbPath.substringAfterLast('/')
                saveZipAsset(id, entries.getValue(thumbPath), assetSink)?.let { saved ->
                    extractedAssets[id] = saved
                    coverAssetId = id
                }
            }

            for ((rId, targetZipPath) in rIdToZipPath) {
                val imgBytes = entries[targetZipPath] ?: continue
                saveZipAsset(rId, imgBytes, assetSink)?.let { saved ->
                    extractedAssets[rId] = saved
                }
            }

            val baseMeta = parseFb3Description(descBytes, hasCover = coverAssetId != null, coverAssetId = coverAssetId)
            val blocks = mutableListOf<BlockNode>()
            val toc = mutableListOf<TocEntry>()
            val footnotes = linkedMapOf<String, FootnoteBody>()

            parseFb3Body(bodyBytes, blocks, toc, footnotes)

            if (baseMeta.title.isBlank() && blocks.isEmpty()) {
                return BookParseResult.Error(BookParseError.CorruptOrIncompleteBook("Empty FB3 book"))
            }

            BookParseResult.Success(
                BookDocument(
                    metadata = baseMeta,
                    bodies = listOf(BookBody(name = null, blocks = blocks)),
                    toc = toc,
                    footnotes = footnotes,
                    extractedAssets = extractedAssets,
                ),
            )
        } catch (t: Throwable) {
            BookParseResult.Error(
                BookParseError.CorruptOrIncompleteBook("Failed to parse FB3 OPC container: ${t.message}"),
            )
        }
    }

    private fun readZipEntries(zipBytes: ByteArray): Map<String, ByteArray> {
        val result = linkedMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                if (!entry.isDirectory) {
                    val normName = OpcPathNormalizer.normalizePosix(entry.name.removePrefix("/"))
                    result[normName] = zis.readBytes()
                }
                zis.closeEntry()
            }
        }
        return result
    }

    private fun saveZipAsset(assetId: String, bytes: ByteArray, assetSink: AssetSink): String? {
        val ext = assetId.substringAfterLast('.', missingDelimiterValue = "png").lowercase()
        val mime = when (ext) {
            "jpg", "jpeg" -> "image/jpeg"
            "webp" -> "image/webp"
            else -> "image/png"
        }
        val pair = assetSink.openAssetOutput(assetId, mime) ?: return null
        pair.second.use { it.write(bytes) }
        return pair.first
    }

    private fun parseRelationships(xmlBytes: ByteArray): List<OpcRel> {
        val parser = newParser(xmlBytes)
        val rels = mutableListOf<OpcRel>()
        var ev = parser.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG && parser.localTag().equals("Relationship", ignoreCase = true)) {
                val id = parser.getAttributeValue(null, "Id").orEmpty()
                val type = parser.getAttributeValue(null, "Type").orEmpty()
                val target = parser.getAttributeValue(null, "Target").orEmpty()
                if (id.isNotEmpty() && target.isNotEmpty()) {
                    rels += OpcRel(id, type, target)
                }
            }
            ev = parser.next()
        }
        return rels
    }

    private fun parseFb3Description(
        xmlBytes: ByteArray,
        hasCover: Boolean,
        coverAssetId: String?,
    ): BookMetadata {
        val parser = newParser(xmlBytes)
        var docId: String? = null
        var mainTitle = ""
        var subTitle: String? = null
        val authors = mutableListOf<AuthorInfo>()
        val translators = mutableListOf<AuthorInfo>()
        val genres = mutableListOf<String>()
        var seriesName: String? = null
        var seriesNumber: Int? = null
        var lang = "en"
        var year: String? = null
        var annotation = ""
        var publisher: String? = null
        var isbn: String? = null

        var rootDepth = -1
        var ev = parser.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG) {
                val tag = parser.localTag()
                when {
                    tag == "fb3-description" -> {
                        rootDepth = parser.depth
                        docId = parser.getAttributeValue(null, "id")?.trim()?.takeIf { it.isNotEmpty() }
                    }
                    parser.depth == rootDepth + 1 && tag == "title" -> {
                        val (m, s) = parseFb3TitleBlock(parser)
                        if (m.isNotBlank()) mainTitle = m
                        if (!s.isNullOrBlank()) subTitle = s
                    }
                    tag == "fb3-relations" -> {
                        parseFb3Relations(parser, authors, translators)
                    }
                    tag == "fb3-classification" -> {
                        val clsDepth = parser.depth
                        while (true) {
                            val cev = parser.next()
                            if (cev == XmlPullParser.END_DOCUMENT) break
                            if (cev == XmlPullParser.END_TAG && parser.depth == clsDepth && parser.localTag() == "fb3-classification") break
                            if (cev == XmlPullParser.START_TAG && parser.localTag() == "subject") {
                                val g = readSimpleText(parser).trim()
                                if (g.isNotEmpty()) genres += g
                            }
                        }
                    }
                    tag == "sequence" -> {
                        val name = (parser.getAttributeValue(null, "title") ?: parser.getAttributeValue(null, "name"))
                            ?.trim()
                            ?.takeIf { it.isNotEmpty() }
                        val num = parser.getAttributeValue(null, "number")?.trim()?.toIntOrNull()
                        if (name != null) {
                            seriesName = name
                            seriesNumber = num
                        }
                    }
                    parser.depth == rootDepth + 1 && tag == "lang" -> {
                        val l = readSimpleText(parser).trim().lowercase()
                        if (l.isNotEmpty()) lang = l
                    }
                    tag == "written" -> {
                        val dateAttr = parser.getAttributeValue(null, "date").orEmpty()
                        val bodyText = readSimpleText(parser).trim()
                        year = extractYear(bodyText) ?: extractYear(dateAttr) ?: year
                    }
                    tag == "annotation" -> {
                        val annDepth = parser.depth
                        val paras = mutableListOf<String>()
                        while (true) {
                            val aev = parser.next()
                            if (aev == XmlPullParser.END_DOCUMENT) break
                            if (aev == XmlPullParser.END_TAG && parser.depth == annDepth && parser.localTag() == "annotation") break
                            if (aev == XmlPullParser.START_TAG && parser.localTag() == "p") {
                                val p = parseInlineStyledText(parser, "p").text.trim()
                                if (p.isNotEmpty()) paras += p
                            }
                        }
                        annotation = paras.joinToString("\n\n")
                    }
                    tag == "publisher" -> publisher = readSimpleText(parser).normalizeSpaces().takeIf { it.isNotEmpty() }
                    tag == "isbn" -> isbn = readSimpleText(parser).trim().takeIf { it.isNotEmpty() }
                }
            }
            ev = parser.next()
        }

        return BookMetadata(
            documentId = docId,
            format = BookFormat.FB3,
            title = mainTitle.ifBlank { "Untitled" },
            subtitle = subTitle,
            authors = authors,
            translators = translators,
            seriesName = seriesName,
            seriesNumber = seriesNumber,
            genres = genres.distinct(),
            annotation = annotation,
            lang = lang,
            publishYear = year,
            publisher = publisher,
            isbn = isbn,
            hasCover = hasCover,
            coverAssetId = coverAssetId,
        )
    }

    private fun parseFb3TitleBlock(parser: XmlPullParser): Pair<String, String?> {
        val startDepth = parser.depth
        var main = ""
        var sub: String? = null
        while (true) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) break
            if (ev == XmlPullParser.END_TAG && parser.depth == startDepth && parser.localTag() == "title") break
            if (ev == XmlPullParser.START_TAG) {
                when (parser.localTag()) {
                    "main" -> main = readSimpleText(parser).normalizeSpaces()
                    "sub" -> sub = readSimpleText(parser).normalizeSpaces()
                }
            }
        }
        return main to sub
    }

    private fun parseFb3Relations(
        parser: XmlPullParser,
        authors: MutableList<AuthorInfo>,
        translators: MutableList<AuthorInfo>,
    ) {
        val startDepth = parser.depth
        while (true) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) break
            if (ev == XmlPullParser.END_TAG && parser.depth == startDepth && parser.localTag() == "fb3-relations") break
            if (ev == XmlPullParser.START_TAG && parser.localTag() == "subject") {
                val linkRole = parser.getAttributeValue(null, "link")?.trim()?.lowercase().orEmpty()
                val subjDepth = parser.depth
                var first = ""
                var middle = ""
                var last = ""
                var fallbackMain = ""
                while (true) {
                    val sev = parser.next()
                    if (sev == XmlPullParser.END_DOCUMENT) break
                    if (sev == XmlPullParser.END_TAG && parser.depth == subjDepth && parser.localTag() == "subject") break
                    if (sev == XmlPullParser.START_TAG) {
                        when (parser.localTag()) {
                            "first-name" -> first = readSimpleText(parser).normalizeSpaces()
                            "middle-name" -> middle = readSimpleText(parser).normalizeSpaces()
                            "last-name" -> last = readSimpleText(parser).normalizeSpaces()
                            "title" -> fallbackMain = parseFb3TitleBlock(parser).first
                        }
                    }
                }
                val info = if (first.isNotEmpty() || last.isNotEmpty()) {
                    AuthorInfo(first, middle, last)
                } else {
                    AuthorInfo(nickname = fallbackMain)
                }
                if (info.fullName.isNotEmpty()) {
                    when {
                        linkRole.contains("translator") -> translators += info
                        linkRole.contains("author") || linkRole.isEmpty() -> authors += info
                    }
                }
            }
        }
    }

    private fun parseFb3Body(
        xmlBytes: ByteArray,
        blocks: MutableList<BlockNode>,
        toc: MutableList<TocEntry>,
        footnotes: MutableMap<String, FootnoteBody>,
    ) {
        val parser = newParser(xmlBytes)
        var ev = parser.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG && parser.localTag() == "fb3-body") {
                parseFb3Container(parser, "fb3-body", sectionDepth = -1, sectionId = null, blocks = blocks, toc = toc, footnotes = footnotes, collectToc = true)
            }
            ev = parser.next()
        }
    }

    private fun parseFb3Container(
        parser: XmlPullParser,
        endTag: String,
        sectionDepth: Int,
        sectionId: String?,
        blocks: MutableList<BlockNode>,
        toc: MutableList<TocEntry>?,
        footnotes: MutableMap<String, FootnoteBody>,
        collectToc: Boolean,
    ) {
        val startDepth = parser.depth
        var firstParaAfterHeading = true
        while (true) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) throw IllegalStateException("Truncated <$endTag>")
            if (ev == XmlPullParser.END_TAG && parser.depth == startDepth && parser.localTag() == endTag) break
            if (ev == XmlPullParser.START_TAG) {
                when (parser.localTag()) {
                    "section" -> {
                        val childId = parser.getAttributeValue(null, "id")?.trim()?.takeIf { it.isNotEmpty() }
                        parseFb3Container(
                            parser = parser,
                            endTag = "section",
                            sectionDepth = sectionDepth + 1,
                            sectionId = childId,
                            blocks = blocks,
                            toc = toc,
                            footnotes = footnotes,
                            collectToc = collectToc,
                        )
                        firstParaAfterHeading = true
                    }
                    "notebody" -> {
                        val noteId = parser.getAttributeValue(null, "id")?.trim()?.removePrefix("#").orEmpty()
                        val noteBlocks = mutableListOf<BlockNode>()
                        parseFb3Container(
                            parser = parser,
                            endTag = "notebody",
                            sectionDepth = 0,
                            sectionId = noteId,
                            blocks = noteBlocks,
                            toc = null,
                            footnotes = footnotes,
                            collectToc = false,
                        )
                        if (noteId.isNotEmpty()) {
                            val titleBlk = noteBlocks.firstOrNull() as? BlockNode.SectionTitleBlock
                            val rest = if (titleBlk != null) noteBlocks.drop(1) else noteBlocks
                            footnotes[noteId] = FootnoteBody(noteId, titleBlk?.plainText, rest)
                        }
                    }
                    "title" -> {
                        val styled = parseFb3HeadingText(parser)
                        if (styled.text.isNotBlank()) {
                            val effectiveDepth = sectionDepth.coerceAtLeast(0)
                            val blkIndex = blocks.size
                            blocks += BlockNode.SectionTitleBlock(
                                sectionId = sectionId,
                                depth = effectiveDepth,
                                content = styled,
                                pageBreakBefore = collectToc && sectionDepth >= 0,
                                pageBreakAfter = sectionDepth < 0,
                            )
                            if (collectToc && toc != null && sectionDepth >= 0) {
                                toc += TocEntry(
                                    id = sectionId,
                                    title = styled.text.replace('\n', ' ').normalizeSpaces(),
                                    depth = effectiveDepth,
                                    locator = BookLocator(0, blkIndex, 0),
                                )
                            }
                            firstParaAfterHeading = true
                        }
                    }
                    "subtitle" -> {
                        val styled = parseInlineStyledText(parser, "subtitle")
                        if (styled.text.isNotBlank()) {
                            blocks += BlockNode.SubtitleBlock(styled)
                            firstParaAfterHeading = true
                        }
                    }
                    "p" -> {
                        val inlineImages = mutableListOf<String>()
                        val styled = parseInlineStyledText(parser, "p") { inlineImages += it }
                        if (styled.text.isNotEmpty()) {
                            blocks += buildParagraphBlock(styled)
                            firstParaAfterHeading = false
                        }
                        for (imgId in inlineImages) {
                            blocks += BlockNode.ImageBlock(imgId, caption = null)
                        }
                    }
                    "img" -> {
                        val src = parser.getAttributeValue(null, "src")?.trim()
                        val alt = parser.getAttributeValue(null, "alt")?.trim()
                        skipCurrentTag(parser)
                        if (!src.isNullOrEmpty()) blocks += BlockNode.ImageBlock(src, alt)
                    }
                    "epigraph" -> {
                        val paras = parseFb3ParagraphGroup(parser, "epigraph")
                        val normalizedAuthor = paras.second?.let(EpigraphMetrics::normalizeAuthor)
                        if (paras.first.isNotEmpty() || normalizedAuthor?.text?.isNotBlank() == true) {
                            blocks += BlockNode.EpigraphBlock(paras.first, normalizedAuthor)
                        }
                    }
                    "blockquote", "cite" -> {
                        val tag = parser.localTag()
                        val blockId = parser.getAttributeValue(null, "id")?.trim().orEmpty()
                        val paras = parseFb3ParagraphGroup(parser, tag)
                        when {
                            blockId.startsWith("callout_", ignoreCase = true) -> {
                                val combined = buildList {
                                    addAll(paras.first)
                                    paras.second?.takeIf { it.text.isNotBlank() }?.let { add(it) }
                                }
                                val (kicker, bodyParas) = CalloutMetrics.splitFbParagraphsIntoKickerAndBody(combined)
                                if (kicker != null || bodyParas.isNotEmpty()) {
                                    blocks += BlockNode.CalloutBlock(kicker = kicker, paragraphs = bodyParas)
                                }
                            }
                            blockId.startsWith("formula_", ignoreCase = true) -> {
                                val combined = buildList {
                                    addAll(paras.first)
                                    paras.second?.takeIf { it.text.isNotBlank() }?.let { add(it) }
                                }
                                if (combined.isNotEmpty()) {
                                    blocks += BlockNode.FormulaBlock(paragraphs = combined)
                                }
                            }
                            else -> {
                                if (paras.first.isNotEmpty()) {
                                    blocks += BlockNode.QuoteBlock(paras.first, paras.second)
                                }
                            }
                        }
                        firstParaAfterHeading = true
                    }
                    "ul", "ol" -> {
                        val ordered = parser.localTag() == "ol"
                        val items = parseFb3List(parser, parser.localTag())
                        if (items.isNotEmpty()) blocks += BlockNode.ListBlock(ordered, items)
                        firstParaAfterHeading = true
                    }
                    "poem" -> {
                        parseFb3Poem(parser)?.let { blocks += it }
                        firstParaAfterHeading = true
                    }
                    "table" -> {
                        parseFb3Table(parser)?.let { blocks += it }
                        firstParaAfterHeading = true
                    }
                    "br" -> {
                        skipCurrentTag(parser)
                        blocks += BlockNode.EmptyLineBlock
                    }
                }
            }
        }
    }

    private fun parseFb3HeadingText(parser: XmlPullParser): StyledText {
        val startDepth = parser.depth
        val lines = mutableListOf<StyledText>()
        while (true) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) break
            if (ev == XmlPullParser.END_TAG && parser.depth == startDepth && parser.localTag() == "title") break
            if (ev == XmlPullParser.START_TAG && parser.localTag() == "p") {
                val p = parseInlineStyledText(parser, "p")
                if (p.text.isNotBlank()) lines += p
            }
        }
        return joinStyledLines(lines, "\n")
    }

    private fun parseFb3ParagraphGroup(parser: XmlPullParser, endTag: String): Pair<List<StyledText>, StyledText?> {
        val startDepth = parser.depth
        val paras = mutableListOf<StyledText>()
        var author: StyledText? = null
        while (true) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) break
            if (ev == XmlPullParser.END_TAG && parser.depth == startDepth && parser.localTag() == endTag) break
            if (ev == XmlPullParser.START_TAG) {
                when (parser.localTag()) {
                    "p" -> {
                        val p = parseInlineStyledText(parser, "p")
                        if (p.text.isNotBlank()) paras += p
                    }
                    "subscription", "text-author" -> {
                        author = parseInlineStyledText(parser, parser.localTag())
                    }
                }
            }
        }
        return paras to author
    }

    private fun parseFb3List(parser: XmlPullParser, listTag: String): List<StyledText> {
        val startDepth = parser.depth
        val items = mutableListOf<StyledText>()
        while (true) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) break
            if (ev == XmlPullParser.END_TAG && parser.depth == startDepth && parser.localTag() == listTag) break
            if (ev == XmlPullParser.START_TAG && parser.localTag() == "li") {
                val item = parseInlineStyledText(parser, "li")
                if (item.text.isNotBlank()) items += item
            }
        }
        return items
    }

    private fun parseFb3Poem(parser: XmlPullParser): BlockNode.PoemBlock? {
        val startDepth = parser.depth
        val stanzas = mutableListOf<PoemStanza>()
        while (true) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) break
            if (ev == XmlPullParser.END_TAG && parser.depth == startDepth && parser.localTag() == "poem") break
            if (ev == XmlPullParser.START_TAG && parser.localTag() == "stanza") {
                val stDepth = parser.depth
                val verses = mutableListOf<StyledText>()
                while (true) {
                    val sev = parser.next()
                    if (sev == XmlPullParser.END_DOCUMENT) break
                    if (sev == XmlPullParser.END_TAG && parser.depth == stDepth && parser.localTag() == "stanza") break
                    if (sev == XmlPullParser.START_TAG && (parser.localTag() == "v" || parser.localTag() == "p")) {
                        verses += parseInlineStyledText(parser, parser.localTag())
                    }
                }
                if (verses.isNotEmpty()) stanzas += PoemStanza(verses)
            }
        }
        return if (stanzas.isNotEmpty()) BlockNode.PoemBlock(stanzas = stanzas) else null
    }

    private fun parseFb3Table(parser: XmlPullParser): BlockNode.TableBlock? {
        val startDepth = parser.depth
        val rows = mutableListOf<TableRow>()
        while (true) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) break
            if (ev == XmlPullParser.END_TAG && parser.depth == startDepth && parser.localTag() == "table") break
            if (ev == XmlPullParser.START_TAG && parser.localTag() == "tr") {
                val trDepth = parser.depth
                val cells = mutableListOf<TableCell>()
                while (true) {
                    val cev = parser.next()
                    if (cev == XmlPullParser.END_DOCUMENT) break
                    if (cev == XmlPullParser.END_TAG && parser.depth == trDepth && parser.localTag() == "tr") break
                    if (cev == XmlPullParser.START_TAG && (parser.localTag() == "th" || parser.localTag() == "td")) {
                        val isHdr = parser.localTag() == "th"
                        cells += TableCell(parseInlineStyledText(parser, parser.localTag()), isHdr)
                    }
                }
                if (cells.isNotEmpty()) rows += TableRow(cells)
            }
        }
        return if (rows.isNotEmpty()) BlockNode.TableBlock(rows) else null
    }

    private fun newParser(xmlBytes: ByteArray): XmlPullParser {
        val header = WildCharsetDetector.detect(xmlBytes)
        val bais = ByteArrayInputStream(xmlBytes, header.bomSkipBytes, xmlBytes.size - header.bomSkipBytes)
        val reader = XmlEntitySanitizerReader(InputStreamReader(bais, header.charset))
        return xmlFactory.newPullParser().apply {
            setInput(reader)
        }
    }
}

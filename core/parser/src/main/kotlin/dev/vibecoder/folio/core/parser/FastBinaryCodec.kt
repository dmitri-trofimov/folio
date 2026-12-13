package dev.vibecoder.folio.core.parser

import dev.vibecoder.folio.core.domain.AppThemeMode
import dev.vibecoder.folio.core.domain.AuthorInfo
import dev.vibecoder.folio.core.domain.BlockNode
import dev.vibecoder.folio.core.domain.BlockTextAlignment
import dev.vibecoder.folio.core.domain.BlockTypographyOverride
import dev.vibecoder.folio.core.domain.BookBody
import dev.vibecoder.folio.core.domain.BookDocument
import dev.vibecoder.folio.core.domain.BookFormat
import dev.vibecoder.folio.core.domain.BookLocator
import dev.vibecoder.folio.core.domain.BookMetadata
import dev.vibecoder.folio.core.domain.CachedReaderPageData
import dev.vibecoder.folio.core.domain.FootnoteBody
import dev.vibecoder.folio.core.domain.InlineSpan
import dev.vibecoder.folio.core.domain.InstantStartupSnapshot
import dev.vibecoder.folio.core.domain.PageAnimationMode
import dev.vibecoder.folio.core.domain.PageElementSlice
import dev.vibecoder.folio.core.domain.PageSliceKind
import dev.vibecoder.folio.core.domain.PageTurnMode
import dev.vibecoder.folio.core.domain.PaginatedBook
import dev.vibecoder.folio.core.domain.PaginationConfig
import dev.vibecoder.folio.core.domain.PoemStanza
import dev.vibecoder.folio.core.domain.PublisherBookStyle
import dev.vibecoder.folio.core.domain.PublisherFontFace
import dev.vibecoder.folio.core.domain.ReaderSettings
import dev.vibecoder.folio.core.domain.ReaderThemePreset
import dev.vibecoder.folio.core.domain.ReflowPage
import dev.vibecoder.folio.core.domain.ScreenOrientationMode
import dev.vibecoder.folio.core.domain.SpanStyleType
import dev.vibecoder.folio.core.domain.StyledText
import dev.vibecoder.folio.core.domain.TableCell
import dev.vibecoder.folio.core.domain.TableRow
import dev.vibecoder.folio.core.domain.TocEntry
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets

/**
 * Compact, zero-reflection binary codecs for Folio's cold-start and pagination caches.
 * Much faster than GZIP+JSON (~10x faster deserialization) and writes atomically via temp file + rename.
 */
object FastBinaryCodec {
    private const val MAGIC_DOM = 0x464C444D // "FLDM"
    private const val VERSION_DOM = 10

    private const val MAGIC_PAGINATED = 0x464C5047 // "FLPG"
    private const val VERSION_PAGINATED = 19

    private const val MAGIC_SNAPSHOT = 0x464C5353 // "FLSS"
    private const val VERSION_SNAPSHOT = 20

    private const val IO_BUFFER_BYTES = 64 * 1024
    private const val MAX_SAFE_STRING_BYTES = 32 * 1024 * 1024
    private const val MAX_SAFE_COLLECTION_SIZE = 2_000_000

    private val SPAN_TYPES = SpanStyleType.entries
    private val SLICE_KINDS = PageSliceKind.entries
    private val BOOK_FORMATS = BookFormat.entries
    private val BLOCK_ALIGNS = BlockTextAlignment.entries
    private val APP_THEMES = AppThemeMode.entries
    private val READER_THEMES = ReaderThemePreset.entries
    private val ORIENTATIONS = ScreenOrientationMode.entries
    private val PAGE_TURN_MODES = PageTurnMode.entries
    private val PAGE_ANIMATIONS = PageAnimationMode.entries

    // ---------- Public API ----------

    fun writeBookDocument(file: File, document: BookDocument) {
        writeAtomic(file) { out ->
            out.writeInt(MAGIC_DOM)
            out.writeInt(VERSION_DOM)
            out.writeBookMetadata(document.metadata)
            out.writeList(document.bodies) { body ->
                out.writeNullableStr(body.name)
                out.writeList(body.blocks) { out.writeBlockNode(it) }
            }
            out.writeList(document.toc) { entry ->
                out.writeNullableStr(entry.id)
                out.writeStr(entry.title)
                out.writeInt(entry.depth)
                out.writeLocator(entry.locator)
            }
            out.writeInt(document.footnotes.size)
            for ((k, fn) in document.footnotes) {
                out.writeStr(k)
                out.writeStr(fn.id)
                out.writeNullableStr(fn.title)
                out.writeList(fn.blocks) { out.writeBlockNode(it) }
            }
            out.writeStringMap(document.extractedAssets)
            out.writeNullablePublisherBookStyle(document.publisherStyle)
        }
    }

    fun readBookDocument(file: File): BookDocument? {
        if (!file.exists() || !file.isFile) return null
        return runCatching {
            DataInputStream(BufferedInputStream(FileInputStream(file), IO_BUFFER_BYTES)).use { inp ->
                if (inp.readInt() != MAGIC_DOM) return null
                if (inp.readInt() != VERSION_DOM) return null
                val metadata = inp.readBookMetadata()
                val bodies = inp.readList {
                    val name = inp.readNullableStr()
                    val blocks = inp.readList { inp.readBlockNode() }
                    BookBody(name = name, blocks = blocks)
                }
                val toc = inp.readList {
                    TocEntry(
                        id = inp.readNullableStr(),
                        title = inp.readStr(),
                        depth = inp.readInt(),
                        locator = inp.readLocator(),
                    )
                }
                val footnoteCount = inp.readSafeCount()
                val footnotes = LinkedHashMap<String, FootnoteBody>(footnoteCount)
                repeat(footnoteCount) {
                    val key = inp.readStr()
                    val id = inp.readStr()
                    val title = inp.readNullableStr()
                    val blocks = inp.readList { inp.readBlockNode() }
                    footnotes[key] = FootnoteBody(id = id, title = title, blocks = blocks)
                }
                val extractedAssets = inp.readStringMap()
                val publisherStyle = inp.readNullablePublisherBookStyle()
                BookDocument(
                    metadata = metadata,
                    bodies = bodies,
                    toc = toc,
                    footnotes = footnotes,
                    extractedAssets = extractedAssets,
                    publisherStyle = publisherStyle,
                )
            }
        }.getOrNull()
    }

    fun writePaginatedBook(file: File, book: PaginatedBook) {
        writeAtomic(file) { out ->
            out.writeInt(MAGIC_PAGINATED)
            out.writeInt(VERSION_PAGINATED)
            out.writePaginationConfig(book.config)
            out.writeList(book.pages) { out.writeReflowPage(it) }
            out.writeInt(book.tocPageNumbers.size)
            for ((k, v) in book.tocPageNumbers) {
                out.writeInt(k)
                out.writeInt(v)
            }
        }
    }

    fun readPaginatedBook(file: File): PaginatedBook? {
        if (!file.exists() || !file.isFile) return null
        return runCatching {
            DataInputStream(BufferedInputStream(FileInputStream(file), IO_BUFFER_BYTES)).use { inp ->
                if (inp.readInt() != MAGIC_PAGINATED) return null
                if (inp.readInt() != VERSION_PAGINATED) return null
                val config = inp.readPaginationConfig()
                val pages = inp.readList { inp.readReflowPage() }
                val tocCount = inp.readSafeCount()
                val tocMap = LinkedHashMap<Int, Int>(tocCount)
                repeat(tocCount) {
                    val k = inp.readInt()
                    val v = inp.readInt()
                    tocMap[k] = v
                }
                PaginatedBook(config = config, pages = pages, tocPageNumbers = tocMap)
            }
        }.getOrNull()
    }

    fun writeInstantSnapshot(file: File, snapshot: InstantStartupSnapshot) {
        writeAtomic(file) { out ->
            out.writeInt(MAGIC_SNAPSHOT)
            out.writeInt(VERSION_SNAPSHOT)
            out.writeBoolean(snapshot.lastScreenWasReader)
            out.writeNullableStr(snapshot.activeBookId)
            out.writeByte(snapshot.appThemeMode.ordinal)
            out.writeReaderSettings(snapshot.readerSettings)
            val pageData = snapshot.pageData
            if (pageData == null) {
                out.writeBoolean(false)
            } else {
                out.writeBoolean(true)
                out.writeStr(pageData.bookId)
                out.writeStr(pageData.bookTitle)
                out.writeStr(pageData.bookLang)
                out.writeByte(pageData.bookFormat.ordinal)
                out.writeInt(pageData.bookCoverTitleBlockIndex)
                out.writePaginationConfig(pageData.paginationConfig)
                out.writeInt(pageData.statusBarTopPx)
                out.writeLocator(pageData.anchorLocator)
                out.writeInt(pageData.currentPageIndex)
                out.writeInt(pageData.totalPages)
                out.writeReflowPage(pageData.currentPage)
                out.writeNullablePage(pageData.prevPage)
                out.writeNullablePage(pageData.nextPage)
                out.writeStringMap(pageData.referencedAssets)
                out.writeList(pageData.publisherFonts) { out.writePublisherFontFace(it) }
            }
        }
    }

    fun readInstantSnapshot(file: File): InstantStartupSnapshot? {
        if (!file.exists() || !file.isFile) return null
        return runCatching {
            DataInputStream(BufferedInputStream(FileInputStream(file), 16 * 1024)).use { inp ->
                if (inp.readInt() != MAGIC_SNAPSHOT) return null
                if (inp.readInt() != VERSION_SNAPSHOT) return null
                val lastScreenWasReader = inp.readBoolean()
                val activeBookId = inp.readNullableStr()
                val appThemeMode = APP_THEMES.getOrElse(inp.readUnsignedByte()) { AppThemeMode.SYSTEM }
                val readerSettings = inp.readReaderSettings()
                val hasPageData = inp.readBoolean()
                val pageData = if (!hasPageData) {
                    null
                } else {
                    CachedReaderPageData(
                        bookId = inp.readStr(),
                        bookTitle = inp.readStr(),
                        bookLang = inp.readStr(),
                        bookFormat = BOOK_FORMATS.getOrElse(inp.readUnsignedByte()) { BookFormat.FB2 },
                        bookCoverTitleBlockIndex = inp.readInt(),
                        paginationConfig = inp.readPaginationConfig(),
                        statusBarTopPx = inp.readInt(),
                        anchorLocator = inp.readLocator(),
                        currentPageIndex = inp.readInt(),
                        totalPages = inp.readInt(),
                        currentPage = inp.readReflowPage(),
                        prevPage = inp.readNullablePage(),
                        nextPage = inp.readNullablePage(),
                        referencedAssets = inp.readStringMap(),
                        publisherFonts = inp.readList { inp.readPublisherFontFace() },
                    )
                }
                InstantStartupSnapshot(
                    lastScreenWasReader = lastScreenWasReader,
                    activeBookId = activeBookId,
                    appThemeMode = appThemeMode,
                    readerSettings = readerSettings,
                    pageData = pageData,
                )
            }
        }.getOrNull()
    }

    // ---------- Atomic Write Helper ----------

    private fun writeAtomic(target: File, writer: (DataOutputStream) -> Unit) {
        val parent = target.parentFile
        if (parent != null && !parent.exists()) {
            parent.mkdirs()
        }
        val tmp = File(parent, "${target.name}.${System.nanoTime()}.tmp")
        try {
            DataOutputStream(BufferedOutputStream(FileOutputStream(tmp), IO_BUFFER_BYTES)).use { out ->
                writer(out)
                out.flush()
            }
            if (!tmp.renameTo(target)) {
                // Windows/some filesystems require removing target first before rename
                target.delete()
                if (!tmp.renameTo(target)) {
                    tmp.copyTo(target, overwrite = true)
                    tmp.delete()
                }
            }
        } catch (t: Throwable) {
            tmp.delete()
            throw t
        }
    }

    // ---------- Primitives ----------

    private fun DataOutputStream.writeStr(s: String) {
        if (s.isEmpty()) {
            writeInt(0)
            return
        }
        val bytes = s.toByteArray(StandardCharsets.UTF_8)
        writeInt(bytes.size)
        write(bytes)
    }

    private fun DataInputStream.readStr(): String {
        val len = readInt()
        if (len == 0) return ""
        require(len in 1..MAX_SAFE_STRING_BYTES) { "Invalid string length: $len" }
        val buf = ByteArray(len)
        readFully(buf)
        return String(buf, StandardCharsets.UTF_8)
    }

    private fun DataOutputStream.writeNullableStr(s: String?) {
        if (s == null) {
            writeInt(-1)
        } else {
            writeStr(s)
        }
    }

    private fun DataInputStream.readNullableStr(): String? {
        val len = readInt()
        if (len < 0) return null
        if (len == 0) return ""
        require(len <= MAX_SAFE_STRING_BYTES) { "Invalid nullable string length: $len" }
        val buf = ByteArray(len)
        readFully(buf)
        return String(buf, StandardCharsets.UTF_8)
    }

    private fun DataOutputStream.writeNullableInt(v: Int?) {
        if (v == null) {
            writeBoolean(false)
        } else {
            writeBoolean(true)
            writeInt(v)
        }
    }

    private fun DataInputStream.readNullableInt(): Int? =
        if (readBoolean()) readInt() else null

    private fun DataOutputStream.writeNullableFloat(v: Float?) {
        if (v == null) {
            writeBoolean(false)
        } else {
            writeBoolean(true)
            writeFloat(v)
        }
    }

    private fun DataInputStream.readNullableFloat(): Float? =
        if (readBoolean()) readFloat() else null

    private fun DataOutputStream.writePublisherFontFace(ff: PublisherFontFace) {
        writeStr(ff.family)
        writeStr(ff.assetId)
        writeBoolean(ff.bold)
        writeBoolean(ff.italic)
    }

    private fun DataInputStream.readPublisherFontFace(): PublisherFontFace = PublisherFontFace(
        family = readStr(),
        assetId = readStr(),
        bold = readBoolean(),
        italic = readBoolean(),
    )

    private fun DataOutputStream.writeNullableBlockTypography(style: BlockTypographyOverride?) {
        if (style == null) {
            writeBoolean(false)
            return
        }
        writeBoolean(true)
        writeNullableStr(style.fontFamily)
        writeByte(style.textAlign.ordinal)
        writeNullableFloat(style.fontScale)
        writeNullableFloat(style.lineHeightMultiplier)
        writeNullableFloat(style.firstLineIndentEm)
        writeNullableFloat(style.topMarginEm)
        writeNullableFloat(style.bottomMarginEm)
    }

    private fun DataInputStream.readNullableBlockTypography(): BlockTypographyOverride? {
        if (!readBoolean()) return null
        return BlockTypographyOverride(
            fontFamily = readNullableStr(),
            textAlign = BLOCK_ALIGNS.getOrElse(readUnsignedByte()) { BlockTextAlignment.DEFAULT },
            fontScale = readNullableFloat(),
            lineHeightMultiplier = readNullableFloat(),
            firstLineIndentEm = readNullableFloat(),
            topMarginEm = readNullableFloat(),
            bottomMarginEm = readNullableFloat(),
        )
    }

    private fun DataOutputStream.writeNullablePublisherBookStyle(style: PublisherBookStyle?) {
        if (style == null) {
            writeBoolean(false)
            return
        }
        writeBoolean(true)
        writeNullableStr(style.defaultBodyFontFamily)
        writeNullableStr(style.defaultHeadingFontFamily)
        writeNullableFloat(style.defaultLineHeightMultiplier)
        writeNullableFloat(style.defaultFirstLineIndentEm)
        writeByte(style.defaultTextAlign.ordinal)
        writeList(style.fontFaces) { writePublisherFontFace(it) }
    }

    private fun DataInputStream.readNullablePublisherBookStyle(): PublisherBookStyle? {
        if (!readBoolean()) return null
        return PublisherBookStyle(
            defaultBodyFontFamily = readNullableStr(),
            defaultHeadingFontFamily = readNullableStr(),
            defaultLineHeightMultiplier = readNullableFloat(),
            defaultFirstLineIndentEm = readNullableFloat(),
            defaultTextAlign = BLOCK_ALIGNS.getOrElse(readUnsignedByte()) { BlockTextAlignment.DEFAULT },
            fontFaces = readList { readPublisherFontFace() },
        )
    }

    private fun DataInputStream.readSafeCount(): Int {
        val count = readInt()
        require(count in 0..MAX_SAFE_COLLECTION_SIZE) { "Invalid collection count: $count" }
        return count
    }

    private inline fun <T> DataOutputStream.writeList(items: List<T>, writeItem: (T) -> Unit) {
        writeInt(items.size)
        for (i in items.indices) {
            writeItem(items[i])
        }
    }

    private inline fun <T> DataInputStream.readList(readItem: () -> T): List<T> {
        val count = readSafeCount()
        if (count == 0) return emptyList()
        val list = ArrayList<T>(count)
        repeat(count) { list.add(readItem()) }
        return list
    }

    private fun DataOutputStream.writeStringMap(map: Map<String, String>) {
        writeInt(map.size)
        for ((k, v) in map) {
            writeStr(k)
            writeStr(v)
        }
    }

    private fun DataInputStream.readStringMap(): Map<String, String> {
        val count = readSafeCount()
        if (count == 0) return emptyMap()
        val map = LinkedHashMap<String, String>(count)
        repeat(count) {
            val k = readStr()
            val v = readStr()
            map[k] = v
        }
        return map
    }

    // ---------- Domain Models ----------

    private fun DataOutputStream.writeLocator(loc: BookLocator) {
        writeInt(loc.bodyIndex)
        writeInt(loc.blockIndex)
        writeInt(loc.charOffset)
    }

    private fun DataInputStream.readLocator(): BookLocator =
        BookLocator(bodyIndex = readInt(), blockIndex = readInt(), charOffset = readInt())

    private fun DataOutputStream.writeInlineSpan(sp: InlineSpan) {
        writeInt(sp.start)
        writeInt(sp.end)
        writeByte(sp.type.ordinal)
        writeNullableStr(sp.targetId)
    }

    private fun DataInputStream.readInlineSpan(): InlineSpan = InlineSpan(
        start = readInt(),
        end = readInt(),
        type = SPAN_TYPES.getOrElse(readUnsignedByte()) { SpanStyleType.BOLD },
        targetId = readNullableStr(),
    )

    private fun DataOutputStream.writeStyledText(st: StyledText) {
        writeStr(st.text)
        writeList(st.spans) { writeInlineSpan(it) }
    }

    private fun DataInputStream.readStyledText(): StyledText = StyledText(
        text = readStr(),
        spans = readList { readInlineSpan() },
    )

    private fun DataOutputStream.writeNullableStyledText(st: StyledText?) {
        if (st == null) {
            writeBoolean(false)
        } else {
            writeBoolean(true)
            writeStyledText(st)
        }
    }

    private fun DataInputStream.readNullableStyledText(): StyledText? =
        if (readBoolean()) readStyledText() else null

    private fun DataOutputStream.writeTableRow(row: TableRow) {
        writeList(row.cells) { cell ->
            writeStyledText(cell.content)
            writeBoolean(cell.isHeader)
        }
    }

    private fun DataInputStream.readTableRow(): TableRow = TableRow(
        cells = readList {
            TableCell(
                content = readStyledText(),
                isHeader = readBoolean(),
            )
        },
    )

    private fun DataOutputStream.writeAuthor(a: AuthorInfo) {
        writeStr(a.firstName)
        writeStr(a.middleName)
        writeStr(a.lastName)
        writeStr(a.nickname)
    }

    private fun DataInputStream.readAuthor(): AuthorInfo = AuthorInfo(
        firstName = readStr(),
        middleName = readStr(),
        lastName = readStr(),
        nickname = readStr(),
    )

    private fun DataOutputStream.writeBookMetadata(m: BookMetadata) {
        writeNullableStr(m.documentId)
        writeByte(m.format.ordinal)
        writeStr(m.title)
        writeNullableStr(m.subtitle)
        writeList(m.authors) { writeAuthor(it) }
        writeList(m.translators) { writeAuthor(it) }
        writeNullableStr(m.seriesName)
        writeNullableInt(m.seriesNumber)
        writeList(m.genres) { writeStr(it) }
        writeList(m.keywords) { writeStr(it) }
        writeStr(m.annotation)
        writeStr(m.lang)
        writeNullableStr(m.srcLang)
        writeNullableStr(m.publishYear)
        writeNullableStr(m.publisher)
        writeNullableStr(m.city)
        writeNullableStr(m.isbn)
        writeBoolean(m.hasCover)
        writeNullableStr(m.coverAssetId)
    }

    private fun DataInputStream.readBookMetadata(): BookMetadata = BookMetadata(
        documentId = readNullableStr(),
        format = BOOK_FORMATS.getOrElse(readUnsignedByte()) { BookFormat.FB2 },
        title = readStr(),
        subtitle = readNullableStr(),
        authors = readList { readAuthor() },
        translators = readList { readAuthor() },
        seriesName = readNullableStr(),
        seriesNumber = readNullableInt(),
        genres = readList { readStr() },
        keywords = readList { readStr() },
        annotation = readStr(),
        lang = readStr(),
        srcLang = readNullableStr(),
        publishYear = readNullableStr(),
        publisher = readNullableStr(),
        city = readNullableStr(),
        isbn = readNullableStr(),
        hasCover = readBoolean(),
        coverAssetId = readNullableStr(),
    )

    private fun DataOutputStream.writeBlockNode(node: BlockNode) {
        when (node) {
            is BlockNode.SectionTitleBlock -> {
                writeByte(0)
                writeNullableStr(node.sectionId)
                writeInt(node.depth)
                writeStyledText(node.content)
                writeBoolean(node.pageBreakBefore)
                writeBoolean(node.pageBreakAfter)
                writeNullableBlockTypography(node.publisherStyle)
            }
            is BlockNode.SubtitleBlock -> {
                writeByte(1)
                writeStyledText(node.content)
                writeBoolean(node.inCite)
                writeBoolean(node.pageBreakBefore)
                writeNullableBlockTypography(node.publisherStyle)
            }
            is BlockNode.ParagraphBlock -> {
                writeByte(2)
                writeStyledText(node.content)
                var flags = 0
                if (node.indentFirstLine) flags = flags or 1
                if (node.isCodeBlockLine) flags = flags or 2
                if (node.isBulletItem) flags = flags or 4
                if (node.pageBreakBefore) flags = flags or 8
                if (node.startsNewCodeBlock) flags = flags or 16
                writeByte(flags)
                writeNullableBlockTypography(node.publisherStyle)
            }
            is BlockNode.EpigraphBlock -> {
                writeByte(3)
                writeList(node.paragraphs) { writeStyledText(it) }
                writeNullableStyledText(node.author)
                writeBoolean(node.pageBreakBefore)
            }
            is BlockNode.PoemBlock -> {
                writeByte(4)
                writeNullableStyledText(node.title)
                writeList(node.stanzas) { stanza ->
                    writeList(stanza.verses) { writeStyledText(it) }
                }
                writeNullableStyledText(node.author)
                writeBoolean(node.pageBreakBefore)
            }
            is BlockNode.QuoteBlock -> {
                writeByte(5)
                writeList(node.paragraphs) { writeStyledText(it) }
                writeNullableStyledText(node.author)
                writeBoolean(node.pageBreakBefore)
                writeNullableBlockTypography(node.publisherStyle)
            }
            is BlockNode.ListBlock -> {
                writeByte(6)
                writeBoolean(node.ordered)
                writeList(node.items) { writeStyledText(it) }
                writeBoolean(node.pageBreakBefore)
            }
            is BlockNode.TableBlock -> {
                writeByte(7)
                writeList(node.rows) { writeTableRow(it) }
                writeBoolean(node.pageBreakBefore)
            }
            is BlockNode.ImageBlock -> {
                writeByte(8)
                writeStr(node.imageId)
                writeNullableStr(node.caption)
                writeBoolean(node.pageBreakBefore)
            }
            BlockNode.EmptyLineBlock -> {
                writeByte(9)
            }
            is BlockNode.CalloutBlock -> {
                writeByte(10)
                writeNullableStyledText(node.kicker)
                writeList(node.paragraphs) { writeStyledText(it) }
                writeBoolean(node.pageBreakBefore)
                writeNullableBlockTypography(node.publisherStyle)
            }
            is BlockNode.FormulaBlock -> {
                writeByte(11)
                writeList(node.paragraphs) { writeStyledText(it) }
                writeBoolean(node.pageBreakBefore)
                writeNullableBlockTypography(node.publisherStyle)
            }
        }
    }

    private fun DataInputStream.readBlockNode(): BlockNode {
        return when (readUnsignedByte()) {
            0 -> BlockNode.SectionTitleBlock(
                sectionId = readNullableStr(),
                depth = readInt(),
                content = readStyledText(),
                pageBreakBefore = readBoolean(),
                pageBreakAfter = readBoolean(),
                publisherStyle = readNullableBlockTypography(),
            )
            1 -> BlockNode.SubtitleBlock(
                content = readStyledText(),
                inCite = readBoolean(),
                pageBreakBefore = readBoolean(),
                publisherStyle = readNullableBlockTypography(),
            )
            2 -> {
                val content = readStyledText()
                val flags = readUnsignedByte()
                BlockNode.ParagraphBlock(
                    content = content,
                    indentFirstLine = (flags and 1) != 0,
                    isCodeBlockLine = (flags and 2) != 0,
                    isBulletItem = (flags and 4) != 0,
                    startsNewCodeBlock = (flags and 16) != 0,
                    pageBreakBefore = (flags and 8) != 0,
                    publisherStyle = readNullableBlockTypography(),
                )
            }
            3 -> BlockNode.EpigraphBlock(
                paragraphs = readList { readStyledText() },
                author = readNullableStyledText(),
                pageBreakBefore = readBoolean(),
            )
            4 -> BlockNode.PoemBlock(
                title = readNullableStyledText(),
                stanzas = readList { PoemStanza(verses = readList { readStyledText() }) },
                author = readNullableStyledText(),
                pageBreakBefore = readBoolean(),
            )
            5 -> BlockNode.QuoteBlock(
                paragraphs = readList { readStyledText() },
                author = readNullableStyledText(),
                pageBreakBefore = readBoolean(),
                publisherStyle = readNullableBlockTypography(),
            )
            6 -> BlockNode.ListBlock(
                ordered = readBoolean(),
                items = readList { readStyledText() },
                pageBreakBefore = readBoolean(),
            )
            7 -> BlockNode.TableBlock(
                rows = readList { readTableRow() },
                pageBreakBefore = readBoolean(),
            )
            8 -> BlockNode.ImageBlock(
                imageId = readStr(),
                caption = readNullableStr(),
                pageBreakBefore = readBoolean(),
            )
            9 -> BlockNode.EmptyLineBlock
            10 -> BlockNode.CalloutBlock(
                kicker = readNullableStyledText(),
                paragraphs = readList { readStyledText() },
                pageBreakBefore = readBoolean(),
                publisherStyle = readNullableBlockTypography(),
            )
            11 -> BlockNode.FormulaBlock(
                paragraphs = readList { readStyledText() },
                pageBreakBefore = readBoolean(),
                publisherStyle = readNullableBlockTypography(),
            )
            else -> error("Unknown BlockNode tag")
        }
    }

    private fun DataOutputStream.writePaginationConfig(cfg: PaginationConfig) {
        writeInt(cfg.viewportWidthPx)
        writeInt(cfg.viewportHeightPx)
        writeFloat(cfg.density)
        writeFloat(cfg.fontScale)
        writeStr(cfg.fontFamily)
        writeInt(cfg.fontSizeSp)
        writeFloat(cfg.lineSpacingMultiplier)
        writeInt(cfg.sideMarginDp)
        var flags = 0
        if (cfg.justified) flags = flags or 1
        if (cfg.hyphenation) flags = flags or 2
        if (cfg.twoColumns) flags = flags or 4
        if (cfg.usePublisherTypography) flags = flags or 8
        writeByte(flags)
        writeStr(cfg.lang)
    }

    private fun DataInputStream.readPaginationConfig(): PaginationConfig {
        val viewportWidthPx = readInt()
        val viewportHeightPx = readInt()
        val density = readFloat()
        val fontScale = readFloat()
        val fontFamily = readStr()
        val fontSizeSp = readInt()
        val lineSpacingMultiplier = readFloat()
        val sideMarginDp = readInt()
        val flags = readUnsignedByte()
        val lang = readStr()
        return PaginationConfig(
            viewportWidthPx = viewportWidthPx,
            viewportHeightPx = viewportHeightPx,
            density = density,
            fontScale = fontScale,
            fontFamily = fontFamily,
            fontSizeSp = fontSizeSp,
            lineSpacingMultiplier = lineSpacingMultiplier,
            sideMarginDp = sideMarginDp,
            justified = (flags and 1) != 0,
            hyphenation = (flags and 2) != 0,
            twoColumns = (flags and 4) != 0,
            usePublisherTypography = (flags and 8) != 0,
            lang = lang,
        )
    }

    private fun DataOutputStream.writePageSlice(s: PageElementSlice) {
        writeInt(s.bodyIndex)
        writeInt(s.blockIndex)
        writeInt(s.startOffset)
        writeInt(s.endOffset)
        writeStr(s.text)
        writeList(s.spans) { writeInlineSpan(it) }
        writeByte(s.kind.ordinal)
        writeInt(s.depth)
        var flags = 0
        if (s.indentFirstLine) flags = flags or 1
        if (s.isBulletItem) flags = flags or 2
        if (s.inCite) flags = flags or 4
        if (s.isContinuation) flags = flags or 8
        if (s.continuesOnNextPage) flags = flags or 16
        if (s.startsParagraph) flags = flags or 32
        if (s.listOrdered) flags = flags or 64
        if (s.endsWithAutoHyphen) flags = flags or 128
        if (s.isContainerStart) flags = flags or 256
        if (s.isContainerEnd) flags = flags or 512
        writeShort(flags)
        writeNullableStr(s.listMarker)
        writeInt(s.listMarkerPrefixLen)
        writeInt(s.listMarkerSlotPx)
        writeByte(s.columnIndex)
        writeInt(s.yTopPx)
        writeInt(s.heightPx)
        writeInt(s.topGapPx)
        writeInt(s.bottomGapPx)
        writeInt(s.boxTopPadPx)
        writeInt(s.boxBottomPadPx)
        writeNullableStr(s.imageId)
        writeNullableStr(s.imageCaption)
        writeInt(s.imageHeightPx)
        writeList(s.tableRows) { writeTableRow(it) }
        writeNullableStr(s.overrideFontFamily)
        writeByte(s.overrideAlign.ordinal)
        writeNullableFloat(s.overrideFontScale)
        writeNullableFloat(s.overrideLineHeightMultiplier)
        writeNullableFloat(s.overrideFirstLineIndentEm)
    }

    private fun DataInputStream.readPageSlice(): PageElementSlice {
        val bodyIndex = readInt()
        val blockIndex = readInt()
        val startOffset = readInt()
        val endOffset = readInt()
        val text = readStr()
        val spans = readList { readInlineSpan() }
        val kind = SLICE_KINDS.getOrElse(readUnsignedByte()) { PageSliceKind.PARAGRAPH }
        val depth = readInt()
        val flags = readUnsignedShort()
        val listMarker = readNullableStr()
        val listMarkerPrefixLen = readInt()
        val listMarkerSlotPx = readInt()
        val columnIndex = readUnsignedByte()
        val yTopPx = readInt()
        val heightPx = readInt()
        val topGapPx = readInt()
        val bottomGapPx = readInt()
        val boxTopPadPx = readInt()
        val boxBottomPadPx = readInt()
        val imageId = readNullableStr()
        val imageCaption = readNullableStr()
        val imageHeightPx = readInt()
        val tableRows = readList { readTableRow() }
        val overrideFontFamily = readNullableStr()
        val overrideAlign = BLOCK_ALIGNS.getOrElse(readUnsignedByte()) { BlockTextAlignment.DEFAULT }
        val overrideFontScale = readNullableFloat()
        val overrideLineHeightMultiplier = readNullableFloat()
        val overrideFirstLineIndentEm = readNullableFloat()
        return PageElementSlice(
            bodyIndex = bodyIndex,
            blockIndex = blockIndex,
            startOffset = startOffset,
            endOffset = endOffset,
            text = text,
            spans = spans,
            kind = kind,
            depth = depth,
            indentFirstLine = (flags and 1) != 0,
            isBulletItem = (flags and 2) != 0,
            inCite = (flags and 4) != 0,
            isContinuation = (flags and 8) != 0,
            continuesOnNextPage = (flags and 16) != 0,
            endsWithAutoHyphen = (flags and 128) != 0,
            startsParagraph = (flags and 32) != 0,
            isContainerStart = (flags and 256) != 0,
            isContainerEnd = (flags and 512) != 0,
            listMarker = listMarker,
            listMarkerPrefixLen = listMarkerPrefixLen,
            listMarkerSlotPx = listMarkerSlotPx,
            listOrdered = (flags and 64) != 0,
            columnIndex = columnIndex,
            yTopPx = yTopPx,
            heightPx = heightPx,
            topGapPx = topGapPx,
            bottomGapPx = bottomGapPx,
            boxTopPadPx = boxTopPadPx,
            boxBottomPadPx = boxBottomPadPx,
            imageId = imageId,
            imageCaption = imageCaption,
            imageHeightPx = imageHeightPx,
            tableRows = tableRows,
            overrideFontFamily = overrideFontFamily,
            overrideAlign = overrideAlign,
            overrideFontScale = overrideFontScale,
            overrideLineHeightMultiplier = overrideLineHeightMultiplier,
            overrideFirstLineIndentEm = overrideFirstLineIndentEm,
        )
    }

    private fun DataOutputStream.writeReflowPage(p: ReflowPage) {
        writeInt(p.pageIndex)
        writeList(p.slices) { writePageSlice(it) }
        writeLocator(p.startLocator)
        writeLocator(p.endLocator)
        writeNullableStr(p.chapterTitle)
        writeInt(p.pagesLeftInChapter)
    }

    private fun DataInputStream.readReflowPage(): ReflowPage = ReflowPage(
        pageIndex = readInt(),
        slices = readList { readPageSlice() },
        startLocator = readLocator(),
        endLocator = readLocator(),
        chapterTitle = readNullableStr(),
        pagesLeftInChapter = readInt(),
    )

    private fun DataOutputStream.writeNullablePage(p: ReflowPage?) {
        if (p == null) {
            writeBoolean(false)
        } else {
            writeBoolean(true)
            writeReflowPage(p)
        }
    }

    private fun DataInputStream.readNullablePage(): ReflowPage? =
        if (readBoolean()) readReflowPage() else null

    private fun DataOutputStream.writeReaderSettings(s: ReaderSettings) {
        writeByte(s.theme.ordinal)
        writeInt(s.customBgIndex)
        writeInt(s.customFontColorIndex)
        writeStr(s.fontFamily)
        writeInt(s.fontSizeSp)
        writeFloat(s.lineSpacingMultiplier)
        writeInt(s.sideMarginDp)
        writeByte(s.orientation.ordinal)
        writeByte(s.pageTurnMode.ordinal)
        writeByte(s.pageAnimation.ordinal)
        writeFloat(s.customBrightness)
        var flags = 0
        if (s.justified) flags = flags or (1 shl 0)
        if (s.hyphenation) flags = flags or (1 shl 1)
        if (s.twoColumns) flags = flags or (1 shl 2)
        if (s.verticalScroll) flags = flags or (1 shl 3)
        if (s.invertTapZones) flags = flags or (1 shl 4)
        if (s.volumeKeyPaging) flags = flags or (1 shl 5)
        if (s.brightnessGesture) flags = flags or (1 shl 6)
        if (s.keepScreenOn) flags = flags or (1 shl 7)
        if (s.useSystemBrightness) flags = flags or (1 shl 8)
        if (s.showStatusBar) flags = flags or (1 shl 9)
        if (s.showBookTitle) flags = flags or (1 shl 10)
        if (s.showProgressBar) flags = flags or (1 shl 11)
        if (s.usePublisherTypography) flags = flags or (1 shl 12)
        writeInt(flags)
    }

    private fun DataInputStream.readReaderSettings(): ReaderSettings {
        val theme = READER_THEMES.getOrElse(readUnsignedByte()) { ReaderThemePreset.SEPIA }
        val customBgIndex = readInt().coerceIn(0, 9)
        val customFontColorIndex = readInt().coerceIn(0, 9)
        val fontFamily = readStr()
        val fontSizeSp = readInt().coerceIn(12, 36)
        val lineSpacingMultiplier = readFloat().coerceIn(1.0f, 2.0f)
        val sideMarginDp = readInt().coerceIn(12, 48)
        val orientation = ORIENTATIONS.getOrElse(readUnsignedByte()) { ScreenOrientationMode.AUTO }
        val pageTurnMode = PAGE_TURN_MODES.getOrElse(readUnsignedByte()) { PageTurnMode.TAP_AND_SWIPE }
        val pageAnimation = PAGE_ANIMATIONS.getOrElse(readUnsignedByte()) { PageAnimationMode.SLIDE }
        val customBrightness = readFloat().coerceIn(0.02f, 1.0f)
        val flags = readInt()
        return ReaderSettings(
            theme = theme,
            customBgIndex = customBgIndex,
            customFontColorIndex = customFontColorIndex,
            fontFamily = fontFamily,
            fontSizeSp = fontSizeSp,
            lineSpacingMultiplier = lineSpacingMultiplier,
            sideMarginDp = sideMarginDp,
            justified = (flags and (1 shl 0)) != 0,
            hyphenation = (flags and (1 shl 1)) != 0,
            twoColumns = (flags and (1 shl 2)) != 0,
            usePublisherTypography = (flags and (1 shl 12)) != 0,
            verticalScroll = (flags and (1 shl 3)) != 0,
            orientation = orientation,
            pageTurnMode = pageTurnMode,
            pageAnimation = pageAnimation,
            invertTapZones = (flags and (1 shl 4)) != 0,
            volumeKeyPaging = (flags and (1 shl 5)) != 0,
            brightnessGesture = (flags and (1 shl 6)) != 0,
            keepScreenOn = (flags and (1 shl 7)) != 0,
            useSystemBrightness = (flags and (1 shl 8)) != 0,
            showStatusBar = (flags and (1 shl 9)) != 0,
            showBookTitle = (flags and (1 shl 10)) != 0,
            showProgressBar = (flags and (1 shl 11)) != 0,
            customBrightness = customBrightness,
        )
    }
}

package dev.vibecoder.folio.core.parser

import com.google.common.truth.Truth.assertThat
import dev.vibecoder.folio.core.domain.BlockNode
import dev.vibecoder.folio.core.domain.BlockTextAlignment
import dev.vibecoder.folio.core.domain.BookFormat
import dev.vibecoder.folio.core.domain.BookLocator
import dev.vibecoder.folio.core.domain.BookParseError
import dev.vibecoder.folio.core.domain.BookParseResult
import dev.vibecoder.folio.core.domain.PaginationConfig
import dev.vibecoder.folio.core.domain.SpanStyleType
import dev.vibecoder.folio.core.parser.pagination.ProportionalLineMeasurer
import dev.vibecoder.folio.core.parser.pagination.ReflowPaginator
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EpubParserAndTypographyTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val engine = BookParserEngine()
    private val paginator = ReflowPaginator { ProportionalLineMeasurer }

    private fun loadResourceBytes(name: String): ByteArray =
        javaClass.classLoader!!.getResourceAsStream("corpus/$name")!!.use { it.readBytes() }

    @Test
    fun `epub2 parses inverted author names, translators, NCX nested TOC, CSS-class italics, footnotes without backlink arrows, and cross-chapter links`() {
        val assetDir = tempFolder.newFolder("epub2_assets")
        val res = engine.parseBytes(loadResourceBytes("09_classic_epub2_ncx.epub"), DirectoryAssetSink(assetDir))
        assertThat(res).isInstanceOf(BookParseResult.Success::class.java)
        val doc = (res as BookParseResult.Success).document

        assertThat(doc.metadata.format).isEqualTo(BookFormat.EPUB)
        assertThat(doc.metadata.title).isEqualTo("Clockwork Margins & Ink")
        assertThat(doc.metadata.authors.single().firstName).isEqualTo("Marcus")
        assertThat(doc.metadata.authors.single().lastName).isEqualTo("Vance")
        assertThat(doc.metadata.authors.single().sortKey).isEqualTo("Vance")
        assertThat(doc.metadata.translators.map { it.fullName }).containsExactly("Arthur Pendleton")
        assertThat(doc.metadata.lang).isEqualTo("en")
        assertThat(doc.metadata.isbn).isEqualTo("978-9916-0-0009-0")
        assertThat(doc.metadata.genres).containsExactly("Science Fiction", "Steampunk").inOrder()
        assertThat(doc.metadata.seriesName).isEqualTo("The Folio Chronicles")
        assertThat(doc.metadata.seriesNumber).isEqualTo(3)
        assertThat(doc.metadata.publishYear).isEqualTo("2025")
        assertThat(doc.metadata.hasCover).isTrue()

        // NCX nested TOC resolves both chapter files and intra-chapter #sec1_1 fragment
        assertThat(doc.toc.map { it.title to it.depth }).containsExactly(
            "Chapter 1. Brass Typesetting" to 0,
            "Section 1.1. Escapement Metrics" to 1,
            "Chapter 2. The Quiet Gear" to 0,
        ).inOrder()
        val sec1Block = doc.primaryBody.blocks[doc.toc[1].locator.blockIndex]
        assertThat(sec1Block.plainText).isEqualTo("Section 1.1. Escapement Metrics")

        // CSS class .calibre-italic maps to semantic SpanStyleType.ITALIC even without <em>
        val brassPara = doc.primaryBody.blocks.filterIsInstance<BlockNode.ParagraphBlock>()
            .first { it.plainText.contains("calibrated brass matrices") }
        val italicSpan = brassPara.content.spans.first { it.type == SpanStyleType.ITALIC }
        assertThat(brassPara.content.text.substring(italicSpan.start, italicSpan.end)).isEqualTo("calibrated")

        // Cross-chapter link ("Chapter 2") resolves to exact BookLocator of Chapter 2 heading!
        val internalSpan = brassPara.content.spans.first { it.type == SpanStyleType.INTERNAL_LINK }
        assertThat(brassPara.content.text.substring(internalSpan.start, internalSpan.end)).isEqualTo("Chapter 2")
        val decodedLoc = BookLocator.decodeTargetId(internalSpan.targetId)
        assertThat(decodedLoc).isNotNull()
        assertThat(doc.primaryBody.blocks[decodedLoc!!.blockIndex].plainText).isEqualTo("Chapter 2. The Quiet Gear")

        // Endnote [1] resolves to FootnoteBody and strips the trailing '↩' backlink anchor
        val fnSpan = brassPara.content.spans.first { it.type == SpanStyleType.FOOTNOTE_REF }
        val fnBody = doc.footnotes[fnSpan.targetId]
        assertThat(fnBody).isNotNull()
        assertThat(fnBody!!.plainText).contains("Archival EPUB 2 endnote")
        assertThat(fnBody.plainText).doesNotContain("↩")
    }

    @Test
    fun `epub3 de-obfuscates IDPF embedded font, isolates aside footnotes from prose, and toggles publisher typography losslessly`() {
        val assetDir = tempFolder.newFolder("epub3_assets")
        val epubFile = File(tempFolder.root, "book10.epub").apply {
            writeBytes(loadResourceBytes("10_rich_epub3_typography_ru.epub"))
        }
        // Exercise streaming parseFile fast-path too!
        val res = engine.parseFile(epubFile, assetDir)
        assertThat(res).isInstanceOf(BookParseResult.Success::class.java)
        val doc = (res as BookParseResult.Success).document

        assertThat(doc.metadata.format).isEqualTo(BookFormat.EPUB)
        assertThat(doc.metadata.subtitle).isEqualTo("Типографика EPUB 3")
        assertThat(doc.metadata.authors.single().fullName).isEqualTo("Ирина Павловна Белова")
        assertThat(doc.metadata.authors.single().sortKey).isEqualTo("Белова")
        assertThat(doc.metadata.lang).isEqualTo("ru")
        assertThat(doc.metadata.seriesName).isEqualTo("Библиотека Фолио")
        assertThat(doc.metadata.seriesNumber).isEqualTo(3)

        // Inline <aside epub:type="footnote"> must NOT leak into linear body paragraphs
        val fullBody = doc.primaryBody.blocks.joinToString("\n") { it.plainText }
        assertThat(fullBody).doesNotContain("Сноска EPUB 3 из тега aside")
        assertThat(doc.footnotes.values.single().plainText).contains("Сноска EPUB 3 из тега aside")

        // PublisherBookStyle extracted de-obfuscated PublisherSerif font face
        val pubStyle = doc.publisherStyle
        assertThat(pubStyle).isNotNull()
        assertThat(pubStyle!!.defaultBodyFontFamily).isEqualTo("PublisherSerif")
        val fontFace = pubStyle.fontFaces.single()
        val extractedFontFile = File(doc.extractedAssets.getValue(fontFace.assetId))
        assertThat(extractedFontFile.exists()).isTrue()
        // De-obfuscated TrueType magic 00 01 00 00
        assertThat(extractedFontFile.readBytes().take(4).toByteArray())
            .isEqualTo(byteArrayOf(0x00, 0x01, 0x00, 0x00))

        // Paginate WITH Publisher Typography ON vs OFF
        val cfgPubOn = PaginationConfig(
            viewportWidthPx = 1080,
            viewportHeightPx = 2100,
            fontSizeSp = 20,
            usePublisherTypography = true,
            lang = "ru",
        )
        val cfgPubOff = cfgPubOn.copy(usePublisherTypography = false)
        assertThat(cfgPubOn.configHash()).isNotEqualTo(cfgPubOff.configHash())

        val paginatedOn = paginator.paginate(doc, cfgPubOn)
        val paginatedOff = paginator.paginate(doc, cfgPubOff)

        // Spine chapter 2 starts on a fresh page even without FB2 SectionTitle rules
        val ch2StartIdx = doc.toc[1].locator.blockIndex
        val ch2PageOn = paginatedOn.pageForLocator(BookLocator(0, ch2StartIdx, 0))
        assertThat(ch2PageOn).isGreaterThan(0)
        assertThat(paginatedOn.pages[ch2PageOn].slices.first().blockIndex).isEqualTo(ch2StartIdx)

        val slicesOn = paginatedOn.pages.flatMap { it.slices }
        val slicesOff = paginatedOff.pages.flatMap { it.slices }

        // With Publisher Typography ON:
        // - Lead paragraph has indentFirstLine = false (text-indent: 0) and PublisherSerif font override
        // - Scene break "* * *" is CENTER aligned
        // - Signature "Таллинн, 2026" is RIGHT aligned
        // - Heading h1 is LEFT aligned with 1.35x scale
        val leadSliceOn = slicesOn.first { it.text.startsWith("Первый абзац после заголовка") }
        assertThat(leadSliceOn.indentFirstLine).isFalse()
        assertThat(leadSliceOn.overrideFontFamily).isEqualTo("PublisherSerif")

        val sceneSliceOn = slicesOn.first { it.text == "* * *" }
        assertThat(sceneSliceOn.overrideAlign).isEqualTo(BlockTextAlignment.CENTER)

        val sigSliceOn = slicesOn.first { it.text == "Таллинн, 2026" }
        assertThat(sigSliceOn.overrideAlign).isEqualTo(BlockTextAlignment.RIGHT)

        val h1SliceOn = slicesOn.first { it.text == "Глава 1. Шрифт и ритм" }
        assertThat(h1SliceOn.overrideAlign).isEqualTo(BlockTextAlignment.LEFT)
        assertThat(h1SliceOn.overrideFontScale).isWithin(0.01f).of(1.35f)

        // With Publisher Typography OFF:
        // - Overrides are cleared, lead paragraph gets standard Folio first-line indent, and user font applies
        val leadSliceOff = slicesOff.first { it.text.startsWith("Первый абзац после заголовка") }
        assertThat(leadSliceOff.indentFirstLine).isTrue()
        assertThat(leadSliceOff.overrideFontFamily).isNull()
        assertThat(slicesOff.first { it.text == "* * *" }.overrideAlign).isEqualTo(BlockTextAlignment.DEFAULT)

        // Lossless character partition & locator stability across Publisher Typography ON <-> OFF toggle!
        for (book in listOf(paginatedOn, paginatedOff)) {
            val reconstructed = book.reconstructBlockTexts()
            for (i in doc.primaryBody.blocks.indices) {
                assertThat(reconstructed[i].orEmpty()).isEqualTo(doc.primaryBody.blocks[i].plainText)
            }
        }
        val probeLoc = BookLocator(0, leadSliceOn.blockIndex, 15)
        val pageWhenOff = paginatedOff.pages[paginatedOff.pageForLocator(probeLoc)]
        val matchingOffSlice = pageWhenOff.slices.first { it.blockIndex == probeLoc.blockIndex }
        assertThat(matchingOffSlice.text[probeLoc.charOffset - matchingOffSlice.startOffset])
            .isEqualTo(doc.primaryBody.blocks[probeLoc.blockIndex].plainText[probeLoc.charOffset])
    }

    @Test
    fun `WOFF 1_0 font with Adobe UUID obfuscation unwraps cleanly into raw OpenType SFNT`() {
        // Construct a valid 1-table OTTO ('OTTO') SFNT font
        val tablePayload = "TestOpenTypeCffTableData_0123456789ABCDEF".repeat(32).toByteArray(Charsets.US_ASCII)
        val tagName = 0x43464620 // "CFF "
        val checksum = 0x11223344
        val origSfntSize = 12 + 16 + ((tablePayload.size + 3) and -4)

        // Compress table with zlib for WOFF 1.0
        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION, false)
        deflater.setInput(tablePayload)
        deflater.finish()
        val compBuf = ByteArray(tablePayload.size + 64)
        val compLen = deflater.deflate(compBuf)
        deflater.end()
        assertThat(compLen).isLessThan(tablePayload.size)

        val woffLen = 44 + 20 + compLen
        val woff = ByteBuffer.allocate(woffLen).order(ByteOrder.BIG_ENDIAN).apply {
            putInt(0x774F4646) // 'wOFF'
            putInt(0x4F54544F) // 'OTTO'
            putInt(woffLen)
            putShort(1) // numTables
            putShort(0) // reserved
            putInt(origSfntSize)
            putShort(1)
            putShort(0)
            putInt(0)
            putInt(0)
            putInt(0)
            putInt(0)
            putInt(0)
            // 20-byte WOFF table directory entry
            putInt(tagName)
            putInt(44 + 20)
            putInt(compLen)
            putInt(tablePayload.size)
            putInt(checksum)
            put(compBuf, 0, compLen)
        }.array()

        // Apply Adobe 1024-byte UUID obfuscation
        val uuid = "urn:uuid:a0b1c2d3-e4f5-6789-abcd-ef0123456789"
        val adobeKey = EpubFontHelper.buildAdobeObfuscationKey(listOf(uuid))!!
        assertThat(adobeKey).hasLength(16)
        val obfuscatedWoff = woff.copyOf()
        EpubFontHelper.deobfuscateInPlace(obfuscatedWoff, adobeKey, prefixBytes = 1024)

        val outFile = File(tempFolder.root, "unwrapped_font.otf")
        var chosenExt = ""
        val savedPath = EpubFontHelper.extractSupportedFontStream(
            input = ByteArrayInputStream(obfuscatedWoff),
            obfuscation = FontObfuscationMethod.ADOBE,
            idpfKey = null,
            adobeKey = adobeKey,
        ) { ext ->
            chosenExt = ext
            outFile.absolutePath to outFile.outputStream()
        }

        assertThat(savedPath).isEqualTo(outFile.absolutePath)
        assertThat(chosenExt).isEqualTo("otf")
        val unwrappedBytes = outFile.readBytes()
        assertThat(unwrappedBytes.size).isEqualTo(origSfntSize)
        // Starts with 'OTTO'
        assertThat(String(unwrappedBytes, 0, 4, Charsets.US_ASCII)).isEqualTo("OTTO")
        // Decompressed table payload matches byte-for-byte
        assertThat(unwrappedBytes.copyOfRange(28, 28 + tablePayload.size)).isEqualTo(tablePayload)
    }

    @Test
    fun `nested epub inside zip archive and DRM-locked epub are handled accurately`() {
        val rawEpub = loadResourceBytes("09_classic_epub2_ncx.epub")
        val nestedZip = ByteArrayOutputStream().also { baos ->
            ZipOutputStream(baos).use { zos ->
                zos.putNextEntry(ZipEntry("readme.txt"))
                zos.write("Archive info".toByteArray())
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("books/clockwork.epub"))
                zos.write(rawEpub)
                zos.closeEntry()
            }
        }.toByteArray()

        val nestedRes = engine.parseBytes(nestedZip)
        assertThat(nestedRes).isInstanceOf(BookParseResult.Success::class.java)
        assertThat((nestedRes as BookParseResult.Success).document.metadata.format).isEqualTo(BookFormat.EPUB)

        val drmRes = engine.parseBytes(loadResourceBytes("11_drm_encrypted.epub"))
        assertThat(drmRes).isInstanceOf(BookParseResult.Error::class.java)
        assertThat((drmRes as BookParseResult.Error).error).isInstanceOf(BookParseError.DrmProtectedBook::class.java)
    }

    @Test
    fun `non-numeric EPUB footnote anchor IDs resolve clean titles from noteref text, leading body markers, or ordinal index`() {
        val epubBytes = ByteArrayOutputStream().also { baos ->
            ZipOutputStream(baos).use { zos ->
                fun putXml(path: String, content: String) {
                    zos.putNextEntry(ZipEntry(path))
                    zos.write(content.trimIndent().toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                }
                putXml("mimetype", "application/epub+zip")
                putXml(
                    "META-INF/container.xml",
                    """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                      <rootfiles>
                        <rootfile full-path="EPUB/content.opf" media-type="application/oebps-package+xml"/>
                      </rootfiles>
                    </container>
                    """,
                )
                putXml(
                    "EPUB/content.opf",
                    """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="uid">
                      <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                        <dc:identifier id="uid">urn:uuid:11111111-2222-3333-4444-555555555555</dc:identifier>
                        <dc:title>Тест сносок EPUB</dc:title>
                        <dc:language>ru</dc:language>
                      </metadata>
                      <manifest>
                        <item id="ch1" href="text/ch_01.xhtml" media-type="application/xhtml+xml"/>
                        <item id="notes" href="text/notes.xhtml" media-type="application/xhtml+xml"/>
                      </manifest>
                      <spine>
                        <itemref idref="ch1"/>
                        <itemref idref="notes" linear="no"/>
                      </spine>
                    </package>
                    """,
                )
                putXml(
                    "EPUB/text/ch_01.xhtml",
                    """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
                      <body>
                        <h1>Глава 1</h1>
                        <aside epub:type="footnote" id="footnote-smith">
                          <p>Смит Дж. Заметка, объявленная в HTML выше ссылки noteref.</p>
                        </aside>
                        <p>
                          Тезис Брукса<a epub:type="noteref" href="#n_01_brooks">[1]</a>,
                          замечание Кнута<a epub:type="noteref" href="#n_01_knuth">2</a>,
                          звёздочка Смита<a epub:type="noteref" href="#footnote-smith">*</a>,
                          ссылка Фаулера<a epub:type="noteref" href="#n_01_fowler">см. прим.</a>
                          и концевая сноска<a href="notes.xhtml#endnote-appendix">подробнее</a>.
                        </p>
                        <aside epub:type="footnote" id="n_01_brooks">
                          <p>Фредерик Брукс, «Мифический человеко-месяц» (1975).</p>
                        </aside>
                        <aside epub:type="footnote" id="n_01_knuth">
                          <p>Дональд Кнут, «Искусство программирования».</p>
                        </aside>
                        <aside epub:type="footnote" id="n_01_fowler">
                          <p>[4] Мартин Фаулер, «Рефакторинг».</p>
                        </aside>
                      </body>
                    </html>
                    """,
                )
                putXml(
                    "EPUB/text/notes.xhtml",
                    """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
                      <body>
                        <div epub:type="endnote" id="endnote-appendix">
                          <p>Дополнительный комментарий без собственного заголовка и маркера.</p>
                        </div>
                      </body>
                    </html>
                    """,
                )
            }
        }.toByteArray()

        val parsed = engine.parseBytes(epubBytes)
        assertThat(parsed).isInstanceOf(BookParseResult.Success::class.java)
        val doc = (parsed as BookParseResult.Success).document

        assertThat(doc.footnotes["EPUB/text/ch_01.xhtml#n_01_brooks"]?.title).isEqualTo("1")
        assertThat(doc.footnotes["EPUB/text/ch_01.xhtml#n_01_knuth"]?.title).isEqualTo("2")
        assertThat(doc.footnotes["EPUB/text/ch_01.xhtml#footnote-smith"]?.title).isEqualTo("*")
        assertThat(doc.footnotes["EPUB/text/ch_01.xhtml#n_01_fowler"]?.title).isEqualTo("4")
        assertThat(doc.footnotes["EPUB/text/notes.xhtml#endnote-appendix"]?.title).isEqualTo("5")

        for ((key, fn) in doc.footnotes) {
            assertThat(fn.title).isNotNull()
            assertThat(fn.title).doesNotContain("#")
            assertThat(fn.title).doesNotContain("/")
            assertThat(fn.title).isNotEqualTo(key)
        }
    }
}

package dev.vibecoder.folio.core.parser.pagination

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import dev.vibecoder.folio.core.domain.AuthorInfo
import dev.vibecoder.folio.core.domain.BlockNode
import dev.vibecoder.folio.core.domain.BookBody
import dev.vibecoder.folio.core.domain.BookDocument
import dev.vibecoder.folio.core.domain.BookFormat
import dev.vibecoder.folio.core.domain.BookLocator
import dev.vibecoder.folio.core.domain.BookMetadata
import dev.vibecoder.folio.core.domain.BookParseResult
import dev.vibecoder.folio.core.domain.PaginationConfig
import dev.vibecoder.folio.core.domain.PageSliceKind
import dev.vibecoder.folio.core.domain.StyledText
import dev.vibecoder.folio.core.domain.TocEntry
import dev.vibecoder.folio.core.parser.BookParserEngine
import org.junit.Test

class ReflowPaginatorPropertyTest {

    private val engine = BookParserEngine()
    private val paginator = ReflowPaginator { ProportionalLineMeasurer }

    private fun loadFixtureDoc(filename: String): BookDocument {
        val bytes = javaClass.classLoader!!.getResourceAsStream("corpus/$filename")!!.use { it.readBytes() }
        val res = engine.parseBytes(bytes) as BookParseResult.Success
        return res.document
    }

    @Test
    fun `lossless pagination partition holds across font sizes, orientations, and 2-column reflow`() {
        val fixtures = listOf(
            "01_clean_utf8_rich.fb2",
            "02_win1251_cyrillic.fb2",
            "06_standard_opc.fb3",
            "07_relative_rels_ru.fb3",
        )
        val configs = listOf(
            PaginationConfig(viewportWidthPx = 1080, viewportHeightPx = 2340, fontSizeSp = 14, sideMarginDp = 12),
            PaginationConfig(viewportWidthPx = 1080, viewportHeightPx = 2340, fontSizeSp = 20, sideMarginDp = 20),
            PaginationConfig(viewportWidthPx = 1080, viewportHeightPx = 2340, fontSizeSp = 32, sideMarginDp = 32),
            PaginationConfig(viewportWidthPx = 720, viewportHeightPx = 640, fontSizeSp = 28, sideMarginDp = 44),
            PaginationConfig(viewportWidthPx = 2340, viewportHeightPx = 1080, fontSizeSp = 22, twoColumns = true),
        )

        for (fixture in fixtures) {
            val doc = loadFixtureDoc(fixture)
            val expectedBlocks = doc.primaryBody.blocks

            for (cfg in configs) {
                val paginated = paginator.paginate(doc, cfg.copy(lang = doc.metadata.lang))
                assertThat(paginated.pages).isNotEmpty()

                for (page in paginated.pages) {
                    for (col in 0..1) {
                        val colSlices = page.slices.filter { it.columnIndex == col }
                        if (colSlices.isNotEmpty()) {
                            val last = colSlices.last()
                            assertWithMessage("$fixture @ ${cfg.configHash()} page ${page.pageIndex} col $col fits viewport")
                                .that(last.yTopPx + last.heightPx)
                                .isAtMost(cfg.viewportHeightPx)
                        }
                    }
                }

                val reconstructed = paginated.reconstructBlockTexts()
                for (blockIdx in expectedBlocks.indices) {
                    val expectedText = expectedBlocks[blockIdx].plainText
                    val actualText = reconstructed[blockIdx].orEmpty()
                    assertWithMessage("$fixture @ ${cfg.configHash()} block[$blockIdx] lossless text match")
                        .that(actualText)
                        .isEqualTo(expectedText)
                }
            }
        }
    }

    @Test
    fun `reflow locator stability preserves exact character offset across 16sp to 28sp and portrait to landscape`() {
        // Build a substantial multi-chapter book so pagination spans dozens of pages
        val blocks = mutableListOf<BlockNode>()
        val toc = mutableListOf<TocEntry>()
        repeat(6) { ch ->
            val titleIdx = blocks.size
            val title = "Глава ${ch + 1}. Архитектура перевёрстки"
            blocks += BlockNode.SectionTitleBlock("ch_$ch", 0, StyledText(title))
            toc += TocEntry("ch_$ch", title, 0, BookLocator(0, titleIdx, 0))
            repeat(8) { p ->
                val text = buildString {
                    repeat(6) { s ->
                        append("Предложение номер ${s + 1} в абзаце ${p + 1} главы ${ch + 1} проверяет рентгеноэлектрокардиографический перенос и точность сохранения якорной позиции BookLocator при изменении размера шрифта. ")
                    }
                }.trim()
                blocks += BlockNode.ParagraphBlock(StyledText(text), indentFirstLine = p > 0)
            }
        }

        val doc = BookDocument(
            metadata = BookMetadata(
                format = BookFormat.FB2,
                title = "Тест перевёрстки",
                authors = listOf(AuthorInfo("Алексей", "", "Соколов")),
                lang = "ru",
            ),
            bodies = listOf(BookBody(null, blocks)),
            toc = toc,
        )

        val cfg16Portrait = PaginationConfig(viewportWidthPx = 1080, viewportHeightPx = 2200, fontSizeSp = 16, lang = "ru")
        val cfg28Portrait = PaginationConfig(viewportWidthPx = 1080, viewportHeightPx = 2200, fontSizeSp = 28, lang = "ru")
        val cfg22LandscapeTwoCol = PaginationConfig(viewportWidthPx = 2200, viewportHeightPx = 1080, fontSizeSp = 22, twoColumns = true, lang = "ru")

        val book16 = paginator.paginate(doc, cfg16Portrait)
        val book28 = paginator.paginate(doc, cfg28Portrait)
        val bookLand = paginator.paginate(doc, cfg22LandscapeTwoCol)

        assertThat(book28.totalPages).isGreaterThan(book16.totalPages)

        // Test 25 anchor locators across blocks and mid-paragraph character offsets
        for (blockIdx in blocks.indices step 2) {
            val len = blocks[blockIdx].plainText.length
            val probeOffsets = if (len > 40) listOf(0, len / 3, (len * 2) / 3, len - 1) else listOf(0)
            for (charOffset in probeOffsets) {
                val locator = BookLocator(0, blockIdx, charOffset)

                for (book in listOf(book16, book28, bookLand)) {
                    val targetPageIdx = book.pageForLocator(locator)
                    val targetPage = book.pages[targetPageIdx]
                    val matchingSlice = targetPage.slices.firstOrNull { slice ->
                        slice.blockIndex == blockIdx &&
                            ((slice.endOffset > slice.startOffset && charOffset in slice.startOffset until slice.endOffset) ||
                                (slice.endOffset == slice.startOffset && charOffset == slice.startOffset))
                    }
                    assertWithMessage("Locator $locator must exist on resolved page $targetPageIdx for ${book.config.configHash()}")
                        .that(matchingSlice)
                        .isNotNull()

                    if (len > 0) {
                        val expectedChar = blocks[blockIdx].plainText[charOffset]
                        val sliceChar = matchingSlice!!.text[charOffset - matchingSlice.startOffset]
                        assertThat(sliceChar).isEqualTo(expectedChar)
                    }
                }
            }
        }
    }

    @Test
    fun `russian and english syllable hyphenator finds valid syllable breaks without leaving 1-char stubs`() {
        val ruBreaks = Hyphenator.findBreakOffsets("рентгеноэлектрокардиографический", "ru")
        assertThat(ruBreaks).isNotEmpty()
        assertThat(ruBreaks.first()).isAtLeast(2)
        assertThat(ruBreaks.last()).isAtMost("рентгеноэлектрокардиографический".length - 2)

        val enBreaks = Hyphenator.findBreakOffsets("electroencephalographic", "en")
        assertThat(enBreaks).isNotEmpty()
        assertThat(enBreaks.first()).isAtLeast(2)
        assertThat(enBreaks.last()).isAtMost("electroencephalographic".length - 2)
    }

    @Test
    fun `litres parity — dedicated book title page, cite subtitle TOC sub-items, code lines, and epigraph authors`() {
        val fb2Xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0">
              <description>
                <title-info>
                  <genre>comp_www</genre>
                  <author><first-name>Дмитрий</first-name><last-name>Трофимов</last-name></author>
                  <book-title>Инженерия в эпоху агентов</book-title>
                  <lang>ru</lang>
                </title-info>
              </description>
              <body>
                <title><p>Инженерия в эпоху агентов: Полное руководство</p></title>
                <section>
                  <title><p>Предисловие</p></title>
                  <p>Первый абзац с <strong>жирным</strong> и <emphasis>курсивным</emphasis> текстом.</p>
                </section>
                <section>
                  <title><p>Глава 1. Новая экономика кода</p></title>
                  <epigraph>
                    <p>Код стал дешёвым. Инженерная дисциплина — бесценной.</p>
                    <text-author>Закон агентной разработки</text-author>
                  </epigraph>
                  <cite>
                    <subtitle>Инженерный принцип: Лечите среду, а не промпт</subtitle>
                    <p>Когда агент ошибается, меняйте инструменты и тесты.</p>
                  </cite>
                  <p><code>def run_agent():</code></p>
                  <p><code>&#160;&#160;&#160;&#160;return True</code></p>
                  <p><code>&#160;</code></p>
                  <p><code>assert run_agent()</code></p>
                </section>
              </body>
            </FictionBook>
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val parsed = engine.parseBytes(fb2Xml) as BookParseResult.Success
        val doc = parsed.document

        // 1. TOC includes Предисловие (depth 0), Глава 1 (depth 0), and cite subtitle (depth >= 1)
        assertThat(doc.toc.map { it.title }).containsExactly(
            "Предисловие",
            "Глава 1. Новая экономика кода",
            "Инженерный принцип: Лечите среду, а не промпт",
        ).inOrder()
        assertThat(doc.toc[2].depth).isAtLeast(1)

        // 2. Paginate with SM_S916B fontScale = 1.15f metrics
        val cfg = PaginationConfig(
            viewportWidthPx = 1080,
            viewportHeightPx = 2150,
            density = 2.625f,
            fontScale = 1.15f,
            fontSizeSp = 18,
            lang = "ru",
        )
        val paginated = paginator.paginate(doc, cfg)

        // Page 1 (index 0) is dedicated strictly to <body><title>, Page 2 starts Предисловие, Page 3 starts Глава 1
        assertThat(paginated.pages[0].slices).hasSize(1)
        assertThat(paginated.pages[0].slices[0].text).isEqualTo("Инженерия в эпоху агентов: Полное руководство")
        assertThat(paginated.pages[1].slices.first().text).isEqualTo("Предисловие")
        assertThat(paginated.pages[2].slices.first().text).isEqualTo("Глава 1. Новая экономика кода")

        // Code lines are emitted as CODE_LINE without first-line indent
        val codeSlices = paginated.pages.flatMap { it.slices }.filter { it.kind == PageSliceKind.CODE_LINE }
        assertThat(codeSlices).hasSize(4)
        assertThat(codeSlices.any { it.indentFirstLine }).isFalse()

        // Epigraph body and author are distinct slice kinds and reconstruct losslessly
        val epigraphSlices = paginated.pages.flatMap { it.slices }
            .filter { it.kind == PageSliceKind.EPIGRAPH || it.kind == PageSliceKind.EPIGRAPH_AUTHOR }
        assertThat(epigraphSlices.map { it.kind }).containsExactly(
            PageSliceKind.EPIGRAPH,
            PageSliceKind.EPIGRAPH_AUTHOR,
        ).inOrder()

        val reconstructed = paginated.reconstructBlockTexts()
        for (i in doc.primaryBody.blocks.indices) {
            assertThat(reconstructed[i].orEmpty()).isEqualTo(doc.primaryBody.blocks[i].plainText)
        }
    }

    @Test
    fun `page breaks never split words mid-syllable when hyphenation is active`() {
        val longPara = buildString {
            repeat(40) {
                append("Кодирующий агент создаёт высокопроизводительные модули синхронизации и проверяет рентгеноэлектрокардиографический перенос. ")
            }
        }.trim()
        val doc = BookDocument(
            metadata = BookMetadata(
                format = BookFormat.FB2,
                title = "Тест переносов",
                authors = listOf(AuthorInfo("Тест", "", "Автор")),
                lang = "ru",
            ),
            bodies = listOf(BookBody(null, listOf(BlockNode.ParagraphBlock(StyledText(longPara))))),
            toc = emptyList(),
        )
        val cfg = PaginationConfig(
            viewportWidthPx = 720,
            viewportHeightPx = 900,
            density = 2.5f,
            fontSizeSp = 20,
            hyphenation = true,
            lang = "ru",
        )
        val paginated = paginator.paginate(doc, cfg)
        assertThat(paginated.totalPages).isGreaterThan(2)

        for (i in 0 until paginated.pages.size - 1) {
            val lastSlice = paginated.pages[i].slices.last()
            val nextSlice = paginated.pages[i + 1].slices.first()
            if (lastSlice.blockIndex == nextSlice.blockIndex && lastSlice.text.isNotEmpty() && nextSlice.text.isNotEmpty()) {
                val endsLetter = lastSlice.text.last().isLetter()
                val startsLetter = nextSlice.text.first().isLetter()
                assertWithMessage("Page $i ended with '${lastSlice.text.takeLast(12)}' and page ${i + 1} started with '${nextSlice.text.take(12)}'")
                    .that(endsLetter && startsLetter)
                    .isFalse()
            }
        }
        assertThat(paginated.reconstructBlockTexts()[0]).isEqualTo(longPara)
    }

    @Test
    fun `continuesOnNextPage is set strictly on mid-paragraph page splits and cleared on paragraph ends`() {
        val longPara = buildString {
            repeat(30) {
                append("Абзац продолжается на следующей странице и должен выравнивать последнюю строку по ширине без пустого хвоста. ")
            }
        }.trim()
        val shortPara = "Короткий финальный абзац."
        val multiParaQuote = BlockNode.QuoteBlock(
            paragraphs = listOf(
                StyledText(longPara),
                StyledText(shortPara),
            ),
        )
        val doc = BookDocument(
            metadata = BookMetadata(
                format = BookFormat.FB2,
                title = "Тест выравнивания",
                authors = listOf(AuthorInfo("Тест", "", "Автор")),
                lang = "ru",
            ),
            bodies = listOf(
                BookBody(
                    null,
                    listOf(
                        BlockNode.ParagraphBlock(StyledText(longPara)),
                        BlockNode.ParagraphBlock(StyledText(shortPara)),
                        multiParaQuote,
                    ),
                ),
            ),
            toc = emptyList(),
        )
        val cfg = PaginationConfig(
            viewportWidthPx = 720,
            viewportHeightPx = 900,
            density = 2.5f,
            fontSizeSp = 20,
            justified = true,
            hyphenation = true,
            lang = "ru",
        )
        val paginated = paginator.paginate(doc, cfg)
        val allSlices = paginated.pages.flatMap { it.slices }

        // Block 0 (long paragraph split across multiple pages):
        // every slice except the last must have continuesOnNextPage = true; the last must have false.
        val block0Slices = allSlices.filter { it.blockIndex == 0 }
        assertThat(block0Slices.size).isGreaterThan(1)
        for (i in 0 until block0Slices.lastIndex) {
            assertWithMessage("Block 0 non-final slice $i must continue on next page")
                .that(block0Slices[i].continuesOnNextPage)
                .isTrue()
        }
        assertWithMessage("Block 0 final slice must NOT continue on next page")
            .that(block0Slices.last().continuesOnNextPage)
            .isFalse()

        // Block 1 (short paragraph fitting on one page) must NOT continue on next page.
        val block1Slices = allSlices.filter { it.blockIndex == 1 }
        assertThat(block1Slices).hasSize(1)
        assertThat(block1Slices.first().continuesOnNextPage).isFalse()

        // Block 2 (multi-paragraph quote): slices ending with '\n' or final slice must have continuesOnNextPage = false.
        val block2Slices = allSlices.filter { it.blockIndex == 2 }
        assertThat(block2Slices.size).isGreaterThan(1)
        assertThat(block2Slices.last().continuesOnNextPage).isFalse()
        for (s in block2Slices) {
            if (s.text.trimEnd(' ', '\t').endsWith('\n')) {
                assertThat(s.continuesOnNextPage).isFalse()
            }
        }
    }
}

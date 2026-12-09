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
import dev.vibecoder.folio.core.domain.EpigraphMetrics
import dev.vibecoder.folio.core.domain.InlineSpan
import dev.vibecoder.folio.core.domain.PageSliceKind
import dev.vibecoder.folio.core.domain.PaginationConfig
import dev.vibecoder.folio.core.domain.SpanStyleType
import dev.vibecoder.folio.core.domain.StyledText
import dev.vibecoder.folio.core.domain.TocEntry
import dev.vibecoder.folio.core.parser.BookParserEngine
import dev.vibecoder.folio.core.parser.InBookSearchEngine
import kotlin.math.roundToInt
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
            "09_classic_epub2_ncx.epub",
            "10_rich_epub3_typography_ru.epub",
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
                            (
                                (slice.endOffset > slice.startOffset && charOffset in slice.startOffset until slice.endOffset) ||
                                    (slice.endOffset == slice.startOffset && charOffset == slice.startOffset)
                                )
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
    fun `page breaks never leave naked hyphen-less half-words and roll back cleanly when unjustified`() {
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
        val cfgJustified = PaginationConfig(
            viewportWidthPx = 720,
            viewportHeightPx = 900,
            density = 2.5f,
            fontSizeSp = 20,
            justified = true,
            hyphenation = true,
            lang = "ru",
        )
        val paginatedJustified = paginator.paginate(doc, cfgJustified)
        assertThat(paginatedJustified.totalPages).isGreaterThan(2)

        for (i in 0 until paginatedJustified.pages.size - 1) {
            val lastSlice = paginatedJustified.pages[i].slices.last()
            val nextSlice = paginatedJustified.pages[i + 1].slices.first()
            if (lastSlice.blockIndex == nextSlice.blockIndex && lastSlice.text.isNotEmpty() && nextSlice.text.isNotEmpty()) {
                val endsLetter = lastSlice.text.last().isLetter()
                val startsLetter = nextSlice.text.first().isLetter()
                if (endsLetter && startsLetter) {
                    assertWithMessage("Mid-word split at page $i must carry endsWithAutoHyphen = true")
                        .that(lastSlice.endsWithAutoHyphen)
                        .isTrue()
                }
            }
        }
        assertThat(paginatedJustified.reconstructBlockTexts()[0]).isEqualTo(longPara)

        // When justified = false, mid-word splits across pages are always rolled back (no space-stretch penalty)
        val paginatedRagged = paginator.paginate(doc, cfgJustified.copy(justified = false))
        for (i in 0 until paginatedRagged.pages.size - 1) {
            val lastSlice = paginatedRagged.pages[i].slices.last()
            val nextSlice = paginatedRagged.pages[i + 1].slices.first()
            if (lastSlice.blockIndex == nextSlice.blockIndex && lastSlice.text.isNotEmpty() && nextSlice.text.isNotEmpty()) {
                assertThat(lastSlice.endsWithAutoHyphen).isFalse()
            }
        }
        assertThat(paginatedRagged.reconstructBlockTexts()[0]).isEqualTo(longPara)
    }

    @Test
    fun `adaptive cross-page hyphenation keeps hyphen only when rollback would create wide gaps`() {
        // Greedy hyphenating test measurer (fixed char width = 0.54 * fontSizePx) matching FolioTextLayoutEngine behavior
        val greedyHyphenMeasurer = object : BlockLineMeasurer {
            override fun measureTextLines(
                text: String,
                widthPx: Int,
                fontSizePx: Float,
                lineSpacingMultiplier: Float,
                bold: Boolean,
                italic: Boolean,
                monospace: Boolean,
                centered: Boolean,
                justified: Boolean,
                hyphenation: Boolean,
                firstLineIndentPx: Int,
                lang: String,
                explicitLineHeightPx: Int?,
                fontSizeSp: Float?,
                firstLineIndentSp: Float,
                justifyLastLine: Boolean,
                spans: List<InlineSpan>,
                alignEnd: Boolean,
                fontFamilyOverride: String?,
                letterSpacingEm: Float,
            ): List<MeasuredLine> {
                val lineH = (explicitLineHeightPx ?: (fontSizePx * lineSpacingMultiplier).toInt()).coerceAtLeast(12)
                val charW = fontSizePx * 0.54f
                val out = mutableListOf<MeasuredLine>()
                var cursor = 0
                var firstLine = true
                while (cursor < text.length) {
                    val avail = (widthPx - if (firstLine) firstLineIndentPx else 0).toFloat()
                    val maxChars = (avail / charW).toInt().coerceAtLeast(4)
                    if (cursor + maxChars >= text.length) {
                        out += MeasuredLine(cursor, text.length, lineH, hasAutoHyphen = false)
                        break
                    }
                    val limit = cursor + maxChars
                    // Try greedy hyphenation inside the overflowing word
                    var wStart = limit
                    while (wStart > cursor && text[wStart - 1].isLetter()) wStart--
                    var wEnd = limit
                    while (wEnd < text.length && text[wEnd].isLetter()) wEnd++
                    var broke = false
                    if (hyphenation && wEnd - wStart >= 4 && limit > wStart && limit < wEnd) {
                        val breaks = Hyphenator.findBreakOffsets(text.substring(wStart, wEnd), lang)
                        val best = breaks.lastOrNull { wStart + it + 1 <= limit && wStart + it > cursor }
                        if (best != null) {
                            val split = wStart + best
                            out += MeasuredLine(cursor, split, lineH, hasAutoHyphen = true)
                            cursor = split
                            firstLine = false
                            broke = true
                        }
                    }
                    if (!broke) {
                        var spacePos = limit
                        while (spacePos > cursor && text[spacePos - 1] != ' ') spacePos--
                        val endPos = if (spacePos > cursor) spacePos else limit
                        out += MeasuredLine(cursor, endPos, lineH, hasAutoHyphen = false)
                        cursor = endPos
                        firstLine = false
                    }
                }
                return out
            }

            override fun wouldRollbackExceedComfortableSpace(
                text: String,
                spans: List<InlineSpan>,
                leadingFixedSpaceIndices: Set<Int>,
                lineStart: Int,
                lineVisibleEnd: Int,
                targetWidthPx: Float,
                fontSizePx: Float,
                bold: Boolean,
                italic: Boolean,
                monospace: Boolean,
                lang: String,
                fontFamilyOverride: String?,
            ): Boolean = ProportionalLineMeasurer.wouldRollbackExceedComfortableSpace(
                text, spans, leadingFixedSpaceIndices, lineStart, lineVisibleEnd, targetWidthPx, fontSizePx, bold, italic, monospace, lang,
            )
        }

        val adaptivePaginator = ReflowPaginator { greedyHyphenMeasurer }

        // Scenario A: Loose 1st line ("Голая языковая модель — вероят-" -> rolling back leaves 3 spaces >> 0.70em)
        val looseText = "Голая языковая модель — вероятностный генератор без памяти о прошлых сессиях и договорённостях вашей команды."
        val looseDoc = BookDocument(
            metadata = BookMetadata(format = BookFormat.FB2, title = "Loose", lang = "ru"),
            bodies = listOf(BookBody(null, listOf(BlockNode.ParagraphBlock(StyledText(looseText), indentFirstLine = true)))),
            toc = emptyList(),
        )
        // Height allows exactly 1 line per page; width fits ~31 chars after indent -> "Голая языковая модель — вероят-"
        val looseCfg = PaginationConfig(
            viewportWidthPx = 1080,
            viewportHeightPx = 120,
            density = 2.5f,
            fontSizeSp = 20,
            sideMarginDp = 20,
            justified = true,
            hyphenation = true,
            lang = "ru",
        )
        val loosePaginated = adaptivePaginator.paginate(looseDoc, looseCfg)
        val page0Slice = loosePaginated.pages[0].slices.single()
        val page1Slice = loosePaginated.pages[1].slices.single()
        assertWithMessage("Loose page-end line should keep hyphenated prefix instead of huge space gaps")
            .that(page0Slice.endsWithAutoHyphen)
            .isTrue()
        assertThat(page0Slice.continuesOnNextPage).isTrue()
        assertThat(page0Slice.text).endsWith("вероятно")
        assertThat(page1Slice.text).startsWith("стный")
        assertThat(loosePaginated.reconstructBlockTexts()[0]).isEqualTo(looseText)

        // Same scenario when justified = false -> must roll back cleanly (no cross-page hyphen in ragged-right)
        val raggedPaginated = adaptivePaginator.paginate(looseDoc, looseCfg.copy(justified = false))
        assertThat(raggedPaginated.pages[0].slices.single().endsWithAutoHyphen).isFalse()
        assertThat(raggedPaginated.pages[1].slices.single().text).startsWith("вероятностный")
        assertThat(raggedPaginated.reconstructBlockTexts()[0]).isEqualTo(looseText)

        // Scenario B: Dense line with 8 spaces and short 2-letter prefix ("по-") -> rollback spaces stay ~0.56em (<= 0.70em) -> roll back!
        val denseText = "Он и ты, мы все тут да вот мы посмотрим на результат проверки переноса."
        val denseDoc = BookDocument(
            metadata = BookMetadata(format = BookFormat.FB2, title = "Dense", lang = "ru"),
            bodies = listOf(BookBody(null, listOf(BlockNode.ParagraphBlock(StyledText(denseText), indentFirstLine = false)))),
            toc = emptyList(),
        )
        val denseCfg = PaginationConfig(
            viewportWidthPx = 1000,
            viewportHeightPx = 120,
            density = 2.5f,
            fontSizeSp = 20,
            sideMarginDp = 20,
            justified = true,
            hyphenation = true,
            lang = "ru",
        )
        val densePaginated = adaptivePaginator.paginate(denseDoc, denseCfg)
        val densePage0 = densePaginated.pages[0].slices.single()
        val densePage1 = densePaginated.pages[1].slices.single()
        assertWithMessage("Dense page-end line should roll back short prefix cleanly (spaces remain <= 0.70em)")
            .that(densePage0.endsWithAutoHyphen)
            .isFalse()
        assertThat(densePage1.text).startsWith("посмотрим")
        assertThat(densePaginated.reconstructBlockTexts()[0]).isEqualTo(denseText)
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

    @Test
    fun `native ListBlock uses hanging indent slices, preserves lossless text and locators, and never wraps em-dash to line start`() {
        val longItem = buildString {
            append("Чистые адаптеры с твёрдым контрактом\u00A0— парсеры, сериализаторы, клиенты API. ")
            repeat(24) {
                append("Параллельные архитектурные эксперименты — запуск агентов в разных ветках без искажения пробелов. ")
            }
        }.trim()
        val unordered = BlockNode.ListBlock(
            ordered = false,
            items = listOf(
                StyledText(
                    "Чистые адаптеры с твёрдым контрактом\u00A0— парсеры и клиенты.",
                    listOf(InlineSpan(0, 36, SpanStyleType.BOLD)),
                ),
                StyledText(longItem),
            ),
        )
        val ordered = BlockNode.ListBlock(
            ordered = true,
            items = (1..12).map { n ->
                StyledText("Пункт номер $n — проверка фиксированного висячего отступа нумерованного списка.")
            },
        )
        val doc = BookDocument(
            metadata = BookMetadata(
                format = BookFormat.FB3,
                title = "Тест списков и тире",
                authors = listOf(AuthorInfo("Тест", "", "Автор")),
                lang = "ru",
            ),
            bodies = listOf(BookBody(null, listOf(unordered, ordered))),
            toc = emptyList(),
        )
        val cfg = PaginationConfig(
            viewportWidthPx = 720,
            viewportHeightPx = 820,
            density = 2.5f,
            fontSizeSp = 20,
            justified = true,
            hyphenation = true,
            lang = "ru",
        )
        val paginated = paginator.paginate(doc, cfg)
        val allSlices = paginated.pages.flatMap { it.slices }

        // Lossless text reconstruction holds for both unordered and ordered ListBlocks
        val reconstructed = paginated.reconstructBlockTexts()
        assertThat(reconstructed[0]).isEqualTo(unordered.plainText)
        assertThat(reconstructed[1]).isEqualTo(ordered.plainText)

        // Unordered list slices carry bullet marker on first slice of each item and empty marker on continuation slices
        val unorderedSlices = allSlices.filter { it.blockIndex == 0 }
        assertThat(unorderedSlices.size).isGreaterThan(2)
        assertThat(unorderedSlices.all { it.kind == PageSliceKind.LIST && it.listMarkerSlotPx > 0 && !it.listOrdered }).isTrue()
        assertThat(unorderedSlices.first().listMarker).isEqualTo("•")
        assertThat(unorderedSlices.first().listMarkerPrefixLen).isEqualTo(2)
        assertThat(unorderedSlices.any { it.listMarker == "" && it.listMarkerPrefixLen == 0 }).isTrue()

        // Ordered list slices carry "1.".."12." markers and wider slot for 2-digit numbers
        val orderedSlices = allSlices.filter { it.blockIndex == 1 }
        assertThat(orderedSlices.all { it.listOrdered && it.listMarkerSlotPx > unorderedSlices.first().listMarkerSlotPx }).isTrue()
        assertThat(orderedSlices.mapNotNull { it.listMarker?.takeIf { m -> m.isNotEmpty() } })
            .containsExactly("1.", "2.", "3.", "4.", "5.", "6.", "7.", "8.", "9.", "10.", "11.", "12.")
            .inOrder()

        // No wrapped continuation slice starts with an orphaned em-dash
        for (slice in allSlices) {
            if (slice.isContinuation && slice.text.isNotEmpty()) {
                assertThat(slice.text.trimStart()).doesNotMatch("^—.*")
            }
        }

        // In-book search matches plain spaces against NBSP around em-dash and lands on exact charOffset
        val hits = InBookSearchEngine.search(doc, "контрактом — парсеры")
        assertThat(hits).isNotEmpty()
        val firstHit = hits.first()
        assertThat(firstHit.locator.blockIndex).isEqualTo(0)
        assertThat(unordered.plainText.substring(firstHit.locator.charOffset, firstHit.locator.charOffset + 10))
            .isEqualTo("контрактом")
    }

    @Test
    fun `list block has wider external breathing room than internal item gaps without doubling next to empty lines`() {
        val doc = BookDocument(
            metadata = BookMetadata(
                format = BookFormat.FB3,
                title = "Отбивки списков",
                lang = "ru",
            ),
            bodies = listOf(
                BookBody(
                    null,
                    listOf(
                        BlockNode.ParagraphBlock(StyledText("Вводный абзац перед списком:")),
                        BlockNode.ListBlock(
                            ordered = false,
                            items = listOf(
                                StyledText("Первый пункт списка."),
                                StyledText("Второй пункт списка."),
                                StyledText("Третий пункт списка."),
                            ),
                        ),
                        BlockNode.ParagraphBlock(StyledText("Продолжение текста после списка.")),
                        BlockNode.EmptyLineBlock,
                        BlockNode.ListBlock(
                            ordered = false,
                            items = listOf(StyledText("Список сразу после пустой строки.")),
                        ),
                        BlockNode.EmptyLineBlock,
                    ),
                ),
            ),
            toc = emptyList(),
        )
        val cfg = PaginationConfig(
            viewportWidthPx = 800,
            viewportHeightPx = 1600,
            density = 2.5f,
            fontSizeSp = 20,
            lang = "ru",
        )
        val slices = paginator.paginate(doc, cfg).pages.single().slices
        val introSlice = slices.first { it.blockIndex == 0 }
        val firstListSlices = slices.filter { it.blockIndex == 1 }
        val afterSlice = slices.first { it.blockIndex == 2 }
        val spacedListSlice = slices.single { it.blockIndex == 4 }

        assertThat(firstListSlices).hasSize(3)
        val gapBeforeList = firstListSlices.first().yTopPx - (introSlice.yTopPx + introSlice.heightPx)
        val gapBetweenItems = firstListSlices[1].yTopPx - (firstListSlices[0].yTopPx + firstListSlices[0].heightPx)
        val gapAfterList = afterSlice.yTopPx - (firstListSlices.last().yTopPx + firstListSlices.last().heightPx)

        // External breathing room (~0.55 line height before, ~0.65 line height after) clearly exceeds item gap (~0.30 line height)
        assertThat(gapBetweenItems).isGreaterThan(introSlice.bottomGapPx)
        assertThat(gapBeforeList).isGreaterThan((gapBetweenItems * 1.5f).toInt())
        assertThat(gapAfterList).isGreaterThan(gapBeforeList)
        assertThat(gapAfterList).isAtLeast(gapBetweenItems * 2)

        // Adjacent to EmptyLineBlock: no extra top gap, bottom gap falls back to proseGapPx
        assertThat(spacedListSlice.topGapPx).isEqualTo(0)
        assertThat(spacedListSlice.bottomGapPx).isEqualTo(introSlice.bottomGapPx)
    }

    @Test
    fun `image block uses intrinsic aspect ratio and caption height, quote uses flush-left callout box, and subtitle stays with next paragraph`() {
        val quoteTitle = StyledText(
            "Инженерный принцип: лечите среду, а не промпт",
            listOf(InlineSpan(0, 44, SpanStyleType.BOLD)),
        )
        val quoteBody = StyledText(
            "Если агент допустил системный промах, не ограничивайтесь ручной правкой диффа или гневной репликой в текущем чате — завтра новая сессия повторит ту же ошибку. Конвертируйте каждый инцидент в элемент обвязки: более строгий тип, кастомное правило линтера с понятным текстом ошибки, тест или правило в документации модуля.",
        )
        val doc = BookDocument(
            metadata = BookMetadata(
                format = BookFormat.FB3,
                title = "Инженерия в эпоху агентов",
                lang = "ru",
            ),
            bodies = listOf(
                BookBody(
                    null,
                    listOf(
                        BlockNode.ParagraphBlock(StyledText("Разницу лучше всего видно на обычной продакшен-задаче — добавлении обработчика вебхука отмены подписки:")),
                        BlockNode.ImageBlock(
                            imageId = "rImg1",
                            caption = "Одна задача — два контура: работа модели без обвязки и в контуре Guides + Sensors",
                        ),
                        BlockNode.QuoteBlock(paragraphs = listOf(quoteTitle, quoteBody)),
                        BlockNode.SubtitleBlock(StyledText("Цена исчезновения «полезного трения»")),
                        BlockNode.ParagraphBlock(StyledText("Проектируя обвязку, важно понимать не только техническую, но и командную цену исчезновения ручного труда.")),
                    ),
                ),
            ),
            toc = emptyList(),
            extractedAssets = mapOf("rImg1" to "/fake/ch01_harness_vs_bare.png"),
        )
        val imageAwarePaginator = ReflowPaginator(
            imageDimensionResolver = { path -> if (path.endsWith(".png")) 1400 to 920 else null },
        ) { ProportionalLineMeasurer }

        val cfg = PaginationConfig(
            viewportWidthPx = 1080,
            viewportHeightPx = 2150,
            density = 2.625f,
            fontScale = 1.0f,
            fontSizeSp = 20,
            lineSpacingMultiplier = 1.35f,
            sideMarginDp = 14,
            lang = "ru",
        )
        val paginated = imageAwarePaginator.paginate(doc, cfg)

        // 1. Image block computes fitted natural height (~662px for 1400x920 at 1006px width) + caption height, not blindly 44% (~930px)
        val imgSlice = paginated.pages.first().slices.first { it.kind == PageSliceKind.IMAGE }
        assertThat(imgSlice.imageHeightPx).isIn(640..690)
        assertThat(imgSlice.heightPx).isGreaterThan(imgSlice.imageHeightPx)
        assertThat(imgSlice.heightPx).isLessThan(860)

        // 2. Entire QuoteBlock (both title & body) fits cleanly on page 0 with callout box padding and zero first-line indent
        val quoteSlices = paginated.pages.flatMap { it.slices }.filter { it.kind == PageSliceKind.QUOTE }
        assertThat(quoteSlices).hasSize(2)
        assertThat(quoteSlices.all { !it.indentFirstLine && it.inCite }).isTrue()
        assertThat(quoteSlices.first().boxTopPadPx).isGreaterThan(0)
        assertThat(quoteSlices.last().boxBottomPadPx).isGreaterThan(0)
        assertThat(paginated.pages[0].slices.count { it.kind == PageSliceKind.QUOTE }).isEqualTo(2)

        // 3. Lossless reconstruction of every block including multi-paragraph QuoteBlock
        val reconstructed = paginated.reconstructBlockTexts()
        for (i in doc.primaryBody.blocks.indices) {
            assertThat(reconstructed[i].orEmpty()).isEqualTo(doc.primaryBody.blocks[i].plainText)
        }

        // 4. Subtitle never sits orphaned at the bottom of a page without its following paragraph
        for (page in paginated.pages) {
            assertWithMessage("Page ${page.pageIndex} must not end with an orphaned SUBTITLE")
                .that(page.slices.lastOrNull()?.kind)
                .isNotEqualTo(PageSliceKind.SUBTITLE)
        }
    }

    @Test
    fun `epigraph body and author measure with classic book typography parity, right-aligned author, and exact footnote offsets`() {
        data class MeasureCall(
            val text: String,
            val widthPx: Int,
            val fontSizeSp: Float?,
            val bold: Boolean,
            val italic: Boolean,
            val centered: Boolean,
            val alignEnd: Boolean,
            val justified: Boolean,
            val hyphenation: Boolean,
            val firstLineIndentPx: Int,
            val spans: List<InlineSpan>,
        )

        val calls = mutableListOf<MeasureCall>()
        val recordingMeasurer = object : BlockLineMeasurer {
            override fun measureTextLines(
                text: String,
                widthPx: Int,
                fontSizePx: Float,
                lineSpacingMultiplier: Float,
                bold: Boolean,
                italic: Boolean,
                monospace: Boolean,
                centered: Boolean,
                justified: Boolean,
                hyphenation: Boolean,
                firstLineIndentPx: Int,
                lang: String,
                explicitLineHeightPx: Int?,
                fontSizeSp: Float?,
                firstLineIndentSp: Float,
                justifyLastLine: Boolean,
                spans: List<InlineSpan>,
                alignEnd: Boolean,
                fontFamilyOverride: String?,
                letterSpacingEm: Float,
            ): List<MeasuredLine> {
                calls += MeasureCall(
                    text = text,
                    widthPx = widthPx,
                    fontSizeSp = fontSizeSp,
                    bold = bold,
                    italic = italic,
                    centered = centered,
                    alignEnd = alignEnd,
                    justified = justified,
                    hyphenation = hyphenation,
                    firstLineIndentPx = firstLineIndentPx,
                    spans = spans,
                )
                return ProportionalLineMeasurer.measureTextLines(
                    text, widthPx, fontSizePx, lineSpacingMultiplier, bold, italic, monospace, centered, justified, hyphenation, firstLineIndentPx, lang, explicitLineHeightPx, fontSizeSp, firstLineIndentSp, justifyLastLine, spans, alignEnd, fontFamilyOverride, letterSpacingEm,
                )
            }
        }

        val fb2Xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0" xmlns:l="http://www.w3.org/1999/xlink">
              <description>
                <title-info>
                  <author><first-name>Тест</first-name><last-name>Автор</last-name></author>
                  <book-title>Эпиграфы</book-title>
                  <lang>ru</lang>
                </title-info>
              </description>
              <body>
                <section>
                  <title><p>Глава 1</p></title>
                  <epigraph>
                    <p>Код стал дешёвым. Инженерная дисциплина — бесценной.</p>
                    <text-author>Автор (1978)<a l:href="#n4" type="note">[4]</a></text-author>
                  </epigraph>
                  <p>Первый абзац после эпиграфа.</p>
                  <epigraph>
                    <p>Эпиграф без подписи автора.</p>
                  </epigraph>
                  <p>Абзац после второго эпиграфа.</p>
                </section>
              </body>
              <body name="notes">
                <section id="n4"><title><p>4</p></title><p>Примечание 4.</p></section>
              </body>
            </FictionBook>
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val doc = (engine.parseBytes(fb2Xml) as BookParseResult.Success).document
        val cfg = PaginationConfig(
            viewportWidthPx = 1080,
            viewportHeightPx = 2200,
            density = 2.625f,
            fontScale = 1.0f,
            fontSizeSp = 20,
            sideMarginDp = 20,
            justified = true,
            hyphenation = true,
            lang = "ru",
        )
        val recordingPaginator = ReflowPaginator { recordingMeasurer }
        val paginated = recordingPaginator.paginate(doc, cfg)

        val sideMarginPx = (cfg.sideMarginDp * cfg.density).roundToInt()
        val expectedColumnWidth = cfg.viewportWidthPx - sideMarginPx * 2
        val expectedEpigraphWidth = expectedColumnWidth - EpigraphMetrics.horizontalInsetPx(cfg.density)
        val baseFontPx = cfg.fontSizeSp * cfg.density * cfg.fontScale

        val epigraphCall = calls.first { it.text.startsWith("Код стал дешёвым") }
        assertThat(epigraphCall.widthPx).isEqualTo(expectedEpigraphWidth)
        assertThat(epigraphCall.fontSizeSp).isWithin(0.001f).of(cfg.fontSizeSp * EpigraphMetrics.BODY_FONT_SIZE_SCALE)
        assertThat(epigraphCall.bold).isFalse()
        assertThat(epigraphCall.italic).isTrue()
        assertThat(epigraphCall.centered).isFalse()
        assertThat(epigraphCall.alignEnd).isFalse()
        assertThat(epigraphCall.justified).isFalse()
        assertThat(epigraphCall.hyphenation).isTrue()
        assertThat(epigraphCall.firstLineIndentPx).isEqualTo(0)

        val authorCall = calls.first { it.text.startsWith("—\u00A0Автор (1978)") }
        assertThat(authorCall.widthPx).isEqualTo(expectedEpigraphWidth)
        assertThat(authorCall.fontSizeSp).isWithin(0.001f).of(cfg.fontSizeSp * EpigraphMetrics.AUTHOR_FONT_SIZE_SCALE)
        assertThat(authorCall.bold).isFalse()
        assertThat(authorCall.italic).isFalse()
        assertThat(authorCall.centered).isFalse()
        assertThat(authorCall.alignEnd).isTrue()
        assertThat(authorCall.justified).isFalse()
        assertThat(authorCall.hyphenation).isFalse()
        assertThat(authorCall.firstLineIndentPx).isEqualTo(0)
        val authorCallNoteSpan = authorCall.spans.single { it.type == SpanStyleType.FOOTNOTE_REF }
        assertThat(authorCall.text.substring(authorCallNoteSpan.start, authorCallNoteSpan.end)).isEqualTo("[4]")

        // Verify emitted slice properties, vertical gaps, and shifted spans after leading '\n'
        val allSlices = paginated.pages.flatMap { it.slices }
        val epigraphSlice = allSlices.first { it.kind == PageSliceKind.EPIGRAPH }
        val authorSlice = allSlices.first { it.kind == PageSliceKind.EPIGRAPH_AUTHOR }
        val authorlessEpigraphSlice = allSlices.last { it.kind == PageSliceKind.EPIGRAPH }

        assertThat(epigraphSlice.indentFirstLine).isFalse()
        assertThat(epigraphSlice.topGapPx).isEqualTo((baseFontPx * EpigraphMetrics.TOP_GAP_EM).roundToInt())
        assertThat(epigraphSlice.bottomGapPx).isEqualTo((baseFontPx * EpigraphMetrics.GAP_BEFORE_AUTHOR_EM).roundToInt())

        assertThat(authorSlice.indentFirstLine).isFalse()
        assertThat(authorSlice.text).isEqualTo("\n—\u00A0Автор (1978)[4]")
        assertThat(authorSlice.bottomGapPx).isEqualTo((baseFontPx * EpigraphMetrics.BOTTOM_GAP_EM).roundToInt())
        val sliceNoteSpan = authorSlice.spans.single { it.type == SpanStyleType.FOOTNOTE_REF }
        assertThat(authorSlice.text.substring(sliceNoteSpan.start, sliceNoteSpan.end)).isEqualTo("[4]")
        // Simulate ReaderScreen leadingTrimChars = 1
        val renderedAuthorText = authorSlice.text.substring(1)
        assertThat(renderedAuthorText.substring(sliceNoteSpan.start - 1, sliceNoteSpan.end - 1)).isEqualTo("[4]")

        assertThat(authorlessEpigraphSlice.bottomGapPx).isEqualTo((baseFontPx * EpigraphMetrics.BOTTOM_GAP_EM).roundToInt())

        // Lossless reconstruction & BookLocator accuracy inside EPIGRAPH_AUTHOR
        val reconstructed = paginated.reconstructBlockTexts()
        for (i in doc.primaryBody.blocks.indices) {
            assertThat(reconstructed[i].orEmpty()).isEqualTo(doc.primaryBody.blocks[i].plainText)
        }
        val epigraphBlockIdx = doc.primaryBody.blocks.indexOfFirst { it is BlockNode.EpigraphBlock }
        val noteCharInBlock = doc.primaryBody.blocks[epigraphBlockIdx].plainText.indexOf("[4]")
        val noteLocator = BookLocator(0, epigraphBlockIdx, noteCharInBlock)
        val resolvedPage = paginated.pages[paginated.pageForLocator(noteLocator)]
        val hitSlice = resolvedPage.slices.single {
            it.blockIndex == epigraphBlockIdx && noteCharInBlock in it.startOffset until it.endOffset
        }
        assertThat(hitSlice.kind).isEqualTo(PageSliceKind.EPIGRAPH_AUTHOR)
        assertThat(hitSlice.text.substring(noteCharInBlock - hitSlice.startOffset, noteCharInBlock - hitSlice.startOffset + 3))
            .isEqualTo("[4]")
    }
}

package dev.vibecoder.folio.core.parser

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import dev.vibecoder.folio.core.domain.BlockNode
import dev.vibecoder.folio.core.domain.BookBody
import dev.vibecoder.folio.core.domain.BookDocument
import dev.vibecoder.folio.core.domain.BookFormat
import dev.vibecoder.folio.core.domain.BookLocator
import dev.vibecoder.folio.core.domain.BookMetadata
import dev.vibecoder.folio.core.domain.BookParseResult
import dev.vibecoder.folio.core.domain.CalloutMetrics
import dev.vibecoder.folio.core.domain.FormulaMetrics
import dev.vibecoder.folio.core.domain.InlineSpan
import dev.vibecoder.folio.core.domain.PageSliceKind
import dev.vibecoder.folio.core.domain.PaginationConfig
import dev.vibecoder.folio.core.domain.SpanStyleType
import dev.vibecoder.folio.core.domain.StyledText
import dev.vibecoder.folio.core.parser.pagination.BlockLineMeasurer
import dev.vibecoder.folio.core.parser.pagination.MeasuredLine
import dev.vibecoder.folio.core.parser.pagination.ProportionalLineMeasurer
import dev.vibecoder.folio.core.parser.pagination.ReflowPaginator
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.roundToInt
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CalloutAndFormulaParserAndPaginationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val engine = BookParserEngine()
    private val paginator = ReflowPaginator { ProportionalLineMeasurer }

    private fun buildZip(entries: Map<String, String>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            for ((path, content) in entries) {
                zos.putNextEntry(ZipEntry(path))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    @Test
    fun `fb2 parses callout and formula cites with inline formatting and footnotes while preserving literary quotes`() {
        val fb2Xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0" xmlns:l="http://www.w3.org/1999/xlink">
              <description>
                <title-info>
                  <genre>comp_db</genre>
                  <author><first-name>Дмитрий</first-name><last-name>Трофимов</last-name></author>
                  <book-title>Инженерия в эпоху агентов</book-title>
                  <lang>ru</lang>
                </title-info>
              </description>
              <body>
                <section id="ch1">
                  <title><p>Глава 1. Среда и обвязка</p></title>
                  <cite id="callout_01_1">
                    <p>ИНЖЕНЕРНЫЙ ПРИНЦИП</p>
                    <p><strong>Лечите среду, а не промпт.</strong> Если агент допустил промах в <code>verify</code><a l:href="#n1" type="note">[1]</a>, обновите линтер.</p>
                  </cite>
                  <cite id="CALLOUT_01_2">
                    <p>Первая строка врезки без рубрики заканчивается точкой.</p>
                    <p>Второй абзац тела врезки без надзаголовка.</p>
                  </cite>
                  <cite id="formula_01_1">
                    <p><strong>Агент</strong> = Модель + Обвязка <emphasis>(Harness)</emphasis></p>
                    <p><strong>Обвязка</strong> = Направляющие + Сенсоры</p>
                  </cite>
                  <cite>
                    <p>Мы строим компьютеры так же, как строим города — со временем и без плана.</p>
                    <text-author>Эллен Ульман</text-author>
                  </cite>
                </section>
              </body>
              <body name="notes">
                <section id="n1">
                  <title><p>1</p></title>
                  <p>Автоматический проверочный контур проекта.</p>
                </section>
              </body>
            </FictionBook>
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val parsed = engine.parseBytes(fb2Xml) as BookParseResult.Success
        val doc = parsed.document
        val blocks = doc.primaryBody.blocks

        // 0: SectionTitleBlock, 1: CalloutBlock (with kicker), 2: CalloutBlock (no kicker), 3: FormulaBlock, 4: QuoteBlock
        assertThat(blocks).hasSize(5)

        val calloutWithKicker = blocks[1] as BlockNode.CalloutBlock
        assertThat(calloutWithKicker.kicker?.text).isEqualTo("ИНЖЕНЕРНЫЙ ПРИНЦИП")
        assertThat(calloutWithKicker.paragraphs).hasSize(1)
        val bodyPara = calloutWithKicker.paragraphs.single()
        assertThat(bodyPara.spans.map { it.type }).containsAtLeast(
            SpanStyleType.BOLD,
            SpanStyleType.CODE,
            SpanStyleType.FOOTNOTE_REF,
        )
        val noteSpan = bodyPara.spans.first { it.type == SpanStyleType.FOOTNOTE_REF }
        assertThat(noteSpan.targetId).isEqualTo("n1")
        assertThat(doc.footnotes["n1"]?.plainText).contains("Автоматический проверочный контур")

        val calloutWithoutKicker = blocks[2] as BlockNode.CalloutBlock
        assertThat(calloutWithoutKicker.kicker).isNull()
        assertThat(calloutWithoutKicker.paragraphs).hasSize(2)

        val formula = blocks[3] as BlockNode.FormulaBlock
        assertThat(formula.paragraphs).hasSize(2)
        assertThat(formula.paragraphs[0].text).isEqualTo("Агент = Модель + Обвязка (Harness)")
        assertThat(formula.paragraphs[0].spans.map { it.type }).containsExactly(SpanStyleType.BOLD, SpanStyleType.ITALIC)
        assertThat(formula.paragraphs[1].text).isEqualTo("Обвязка = Направляющие + Сенсоры")

        val literaryQuote = blocks[4] as BlockNode.QuoteBlock
        assertThat(literaryQuote.paragraphs.single().text).contains("Мы строим компьютеры")
        assertThat(literaryQuote.author?.text).isEqualTo("Эллен Ульман")
    }

    @Test
    fun `fb3 parses blockquote callout and formula ids while keeping standard literary blockquotes intact`() {
        val fb3Bytes = buildZip(
            mapOf(
                "[Content_Types].xml" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                      <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                      <Default Extension="xml" ContentType="application/xml"/>
                    </Types>
                """.trimIndent(),
                "_rels/.rels" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rId1" Type="http://www.fictionbook.org/FictionBook3/relationships/Book" Target="fb3/description.xml"/>
                    </Relationships>
                """.trimIndent(),
                "fb3/description.xml" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <fb3-description xmlns="http://www.fictionbook.org/FictionBook3/description" id="fb3-callout-test">
                      <title><main>Инженерия агентов FB3</main></title>
                      <fb3-relations>
                        <subject link="author"><first-name>Дмитрий</first-name><last-name>Трофимов</last-name></subject>
                      </fb3-relations>
                      <lang>ru</lang>
                    </fb3-description>
                """.trimIndent(),
                "fb3/_rels/description.xml.rels" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rBody" Type="http://www.fictionbook.org/FictionBook3/relationships/body" Target="body.xml"/>
                    </Relationships>
                """.trimIndent(),
                "fb3/body.xml" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <fb3-body xmlns="http://www.fictionbook.org/FictionBook3/body">
                      <section id="s1">
                        <title><p>Глава 1</p></title>
                        <blockquote id="callout_01_1">
                          <p>Инженерный принцип</p>
                          <p><strong>Лечите среду, а не промпт.</strong> Проверяйте инварианты в <code>./gradlew verify</code><note href="#fn1">[1]</note>.</p>
                        </blockquote>
                        <blockquote id="formula_01_1">
                          <p><strong>Агент</strong> = Модель + Обвязка <em>(Harness)</em></p>
                          <p><strong>Обвязка</strong> = Направляющие + Сенсоры</p>
                        </blockquote>
                        <blockquote>
                          <p>Сложность — это всё, что затрудняет понимание структуры системы.</p>
                          <subscription>Джон Оустерхаут</subscription>
                        </blockquote>
                        <notebody id="fn1">
                          <p>Сборка и тесты Фолио.</p>
                        </notebody>
                      </section>
                    </fb3-body>
                """.trimIndent(),
            ),
        )

        val parsed = engine.parseBytes(fb3Bytes) as BookParseResult.Success
        val doc = parsed.document
        val blocks = doc.primaryBody.blocks

        assertThat(blocks).hasSize(4)
        val callout = blocks[1] as BlockNode.CalloutBlock
        // Lowercase/mixed-case kicker in FB3 is automatically uppercased
        assertThat(callout.kicker?.text).isEqualTo("ИНЖЕНЕРНЫЙ ПРИНЦИП")
        assertThat(callout.paragraphs.single().spans.map { it.type }).containsAtLeast(
            SpanStyleType.BOLD,
            SpanStyleType.CODE,
            SpanStyleType.FOOTNOTE_REF,
        )
        assertThat(doc.footnotes["fn1"]?.plainText).contains("Сборка и тесты Фолио")

        val formula = blocks[2] as BlockNode.FormulaBlock
        assertThat(formula.paragraphs).hasSize(2)
        assertThat(formula.paragraphs[0].text).isEqualTo("Агент = Модель + Обвязка (Harness)")

        val quote = blocks[3] as BlockNode.QuoteBlock
        assertThat(quote.author?.text).isEqualTo("Джон Оустерхаут")
    }

    @Test
    fun `epub3 parses aside and div callouts with optional kicker, third-party callout classes, formulas, and aside footnote isolation`() {
        val epubBytes = buildZip(
            mapOf(
                "mimetype" to "application/epub+zip",
                "META-INF/container.xml" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                      <rootfiles>
                        <rootfile full-path="EPUB/content.opf" media-type="application/oebps-package+xml"/>
                      </rootfiles>
                    </container>
                """.trimIndent(),
                "EPUB/content.opf" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="uid">
                      <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                        <dc:identifier id="uid">urn:uuid:11111111-2222-3333-4444-555555555555</dc:identifier>
                        <dc:title>EPUB 3 Callouts &amp; Formulas</dc:title>
                        <dc:language>ru</dc:language>
                      </metadata>
                      <manifest>
                        <item id="ch1" href="ch1.xhtml" media-type="application/xhtml+xml"/>
                      </manifest>
                      <spine>
                        <itemref idref="ch1"/>
                      </spine>
                    </package>
                """.trimIndent(),
                "EPUB/ch1.xhtml" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
                      <body>
                        <h1>Глава 1. Формула агента</h1>
                        <div class="formula">
                          <p><strong>Агент</strong> = Модель + Обвязка <em>(Harness)</em></p>
                          <p><strong>Обвязка</strong> = Направляющие + Сенсоры</p>
                        </div>
                        <aside class="callout">
                          <p class="callout-kicker">Инженерный принцип</p>
                          <p><strong>Лечите среду, а не промпт.</strong> Если агент допустил системный промах<sup><a epub:type="noteref" href="#fn1">[1]</a></sup>, добавьте правило в <code>verify</code>.</p>
                        </aside>
                        <div class="callout">
                          <p>Короткий первый абзац без точки</p>
                          <p>В EPUB без класса callout-kicker первый абзац остаётся телом врезки.</p>
                        </div>
                        <aside class="box principle-callout">
                          <p class="callout-kicker">Architecture Rule</p>
                          <p>Keep boundaries explicit.</p>
                        </aside>
                        <blockquote>
                          <p>Обычная литературная цитата в EPUB.</p>
                          <footer>Автор цитаты</footer>
                        </blockquote>
                        <aside id="fn1" epub:type="footnote">
                          <p>Сноска внутри врезки-принципа EPUB 3.</p>
                        </aside>
                      </body>
                    </html>
                """.trimIndent(),
            ),
        )

        val parsed = engine.parseBytes(epubBytes) as BookParseResult.Success
        val doc = parsed.document
        val blocks = doc.primaryBody.blocks

        // h1, formula, callout with kicker, div.callout without kicker, third-party aside.principle-callout, literary blockquote
        // (<aside epub:type="footnote"> must be isolated into doc.footnotes!)
        assertThat(blocks).hasSize(6)

        val formula = blocks[1] as BlockNode.FormulaBlock
        assertThat(formula.paragraphs.map { it.text }).containsExactly(
            "Агент = Модель + Обвязка (Harness)",
            "Обвязка = Направляющие + Сенсоры",
        ).inOrder()

        val mainCallout = blocks[2] as BlockNode.CalloutBlock
        assertThat(mainCallout.kicker?.text).isEqualTo("ИНЖЕНЕРНЫЙ ПРИНЦИП")
        assertThat(mainCallout.paragraphs).hasSize(1)
        val mainBody = mainCallout.paragraphs.single()
        assertThat(mainBody.spans.map { it.type }).containsAtLeast(
            SpanStyleType.BOLD,
            SpanStyleType.CODE,
            SpanStyleType.FOOTNOTE_REF,
        )
        val fnTarget = mainBody.spans.first { it.type == SpanStyleType.FOOTNOTE_REF }.targetId
        assertThat(doc.footnotes[fnTarget]?.plainText).contains("Сноска внутри врезки-принципа EPUB 3.")

        val kickerlessCallout = blocks[3] as BlockNode.CalloutBlock
        assertThat(kickerlessCallout.kicker).isNull()
        assertThat(kickerlessCallout.paragraphs).hasSize(2)

        val thirdPartyCallout = blocks[4] as BlockNode.CalloutBlock
        assertThat(thirdPartyCallout.kicker?.text).isEqualTo("ARCHITECTURE RULE")
        assertThat(thirdPartyCallout.paragraphs.single().text).isEqualTo("Keep boundaries explicit.")

        val quote = blocks[5] as BlockNode.QuoteBlock
        assertThat(quote.author?.text).isEqualTo("Автор цитаты")

        // Verify FastBinaryCodec DOM + PaginatedBook round-trip with CalloutBlock & FormulaBlock
        val domFile = File(tempFolder.root, "callout_formula.dom.bin")
        FastBinaryCodec.writeBookDocument(domFile, doc)
        assertThat(FastBinaryCodec.readBookDocument(domFile)).isEqualTo(doc)

        val cfg = PaginationConfig(viewportWidthPx = 1080, viewportHeightPx = 2150, fontSizeSp = 22, lang = "ru")
        val paginated = paginator.paginate(doc, cfg)
        val pagFile = File(tempFolder.root, "callout_formula.pag.bin")
        FastBinaryCodec.writePaginatedBook(pagFile, paginated)
        assertThat(FastBinaryCodec.readPaginatedBook(pagFile)).isEqualTo(paginated)
    }

    @Test
    fun `paginator enforces exact callout and formula widths, font scales, letterSpacing, non-justified formulas, and 11sp kicker floor`() {
        data class RecordedMeasure(
            val text: String,
            val widthPx: Int,
            val fontSizeSp: Float?,
            val bold: Boolean,
            val justified: Boolean,
            val hyphenation: Boolean,
            val firstLineIndentPx: Int,
            val fontFamilyOverride: String?,
            val letterSpacingEm: Float,
        )

        val recorded = mutableListOf<RecordedMeasure>()
        val spyMeasurer = object : BlockLineMeasurer {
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
                recorded += RecordedMeasure(
                    text = text,
                    widthPx = widthPx,
                    fontSizeSp = fontSizeSp,
                    bold = bold,
                    justified = justified,
                    hyphenation = hyphenation,
                    firstLineIndentPx = firstLineIndentPx,
                    fontFamilyOverride = fontFamilyOverride,
                    letterSpacingEm = letterSpacingEm,
                )
                return ProportionalLineMeasurer.measureTextLines(
                    text = text,
                    widthPx = widthPx,
                    fontSizePx = fontSizePx,
                    lineSpacingMultiplier = lineSpacingMultiplier,
                    bold = bold,
                    italic = italic,
                    monospace = monospace,
                    centered = centered,
                    justified = justified,
                    hyphenation = hyphenation,
                    firstLineIndentPx = firstLineIndentPx,
                    lang = lang,
                    explicitLineHeightPx = explicitLineHeightPx,
                    fontSizeSp = fontSizeSp,
                    firstLineIndentSp = firstLineIndentSp,
                    justifyLastLine = justifyLastLine,
                    spans = spans,
                    alignEnd = alignEnd,
                    fontFamilyOverride = fontFamilyOverride,
                    letterSpacingEm = letterSpacingEm,
                )
            }
        }

        val doc = BookDocument(
            metadata = BookMetadata(format = BookFormat.EPUB, title = "Metrics Audit", lang = "ru"),
            bodies = listOf(
                BookBody(
                    name = null,
                    blocks = listOf(
                        BlockNode.CalloutBlock(
                            kicker = StyledText("ИНЖЕНЕРНЫЙ ПРИНЦИП"),
                            paragraphs = listOf(StyledText("Лечите среду, а не промпт.")),
                        ),
                        BlockNode.FormulaBlock(
                            paragraphs = listOf(StyledText("Агент = Модель + Обвязка")),
                        ),
                    ),
                ),
            ),
            toc = emptyList(),
        )

        val spyPaginator = ReflowPaginator { spyMeasurer }
        val cfg12 = PaginationConfig(
            viewportWidthPx = 1080,
            viewportHeightPx = 2150,
            density = 2.625f,
            fontSizeSp = 12,
            sideMarginDp = 20,
            justified = true,
            hyphenation = true,
            lang = "ru",
        )
        spyPaginator.paginate(doc, cfg12)

        val sideMarginPx = (cfg12.sideMarginDp * cfg12.density).roundToInt()
        val columnWidthPx = cfg12.viewportWidthPx - sideMarginPx * 2
        val expectedCalloutWidthPx = columnWidthPx - CalloutMetrics.horizontalInsetPx(cfg12.density)
        val expectedFormulaWidthPx = columnWidthPx - FormulaMetrics.horizontalInsetPx(cfg12.density)

        val kickerCall = recorded.last { it.text == "ИНЖЕНЕРНЫЙ ПРИНЦИП" }
        assertThat(kickerCall.widthPx).isEqualTo(expectedCalloutWidthPx)
        // At 12sp, 12 * 0.75 = 9sp -> clamped to 11sp floor!
        assertThat(kickerCall.fontSizeSp).isWithin(0.001f).of(11f)
        assertThat(kickerCall.bold).isTrue()
        assertThat(kickerCall.justified).isFalse()
        assertThat(kickerCall.firstLineIndentPx).isEqualTo(0)
        assertThat(kickerCall.fontFamilyOverride).isEqualTo("System Sans")
        assertThat(kickerCall.letterSpacingEm).isWithin(0.0001f).of(0.07f)

        val bodyCall = recorded.last { it.text == "Лечите среду, а не промпт." }
        assertThat(bodyCall.widthPx).isEqualTo(expectedCalloutWidthPx)
        assertThat(bodyCall.fontSizeSp).isWithin(0.001f).of(12f * 0.94f)
        assertThat(bodyCall.firstLineIndentPx).isEqualTo(0)
        assertThat(bodyCall.justified).isTrue()

        val formulaCall = recorded.last { it.text == "Агент = Модель + Обвязка" }
        assertThat(formulaCall.widthPx).isEqualTo(expectedFormulaWidthPx)
        assertThat(formulaCall.fontSizeSp).isWithin(0.001f).of(12f * 1.04f)
        assertThat(formulaCall.firstLineIndentPx).isEqualTo(0)
        // Formula MUST NEVER justify even when config.justified == true!
        assertThat(formulaCall.justified).isFalse()
        assertThat(formulaCall.hyphenation).isFalse()
    }

    @Test
    fun `paginator never leaves orphaned callout kicker, zeroes bottom pad on torn callouts, keeps short formulas together, and fits large 22-26sp sizes`() {
        val longCalloutBody1 = buildString {
            repeat(10) {
                append("Лечите среду, а не промпт: каждый системный промах агента превращайте в автоматическую проверку обвязки, правило линтера или модульный тест. ")
            }
        }.trim()
        val longCalloutBody2 = "Второй абзац врезки проверяет корректный перенос многоабзацной карточки между соседними страницами без потери символов."

        for (fontSizeSp in listOf(20, 22, 24, 26)) {
            // Sweep filler paragraphs (1..18 lines) so CalloutBlock and FormulaBlock hit every vertical boundary near page bottom
            for (fillerParas in 1..14) {
                val blocks = buildList {
                    repeat(fillerParas) { idx ->
                        add(
                            BlockNode.ParagraphBlock(
                                StyledText("Вводный абзац номер ${idx + 1} заполняет верхнюю часть страницы перед технической врезкой и выключной формулой."),
                            ),
                        )
                    }
                    add(
                        BlockNode.CalloutBlock(
                            kicker = StyledText("ИНЖЕНЕРНЫЙ ПРИНЦИП"),
                            paragraphs = listOf(StyledText("Короткая однострочная врезка.")),
                        ),
                    )
                    add(
                        BlockNode.FormulaBlock(
                            paragraphs = listOf(
                                StyledText("Агент = Модель + Обвязка (Harness)"),
                                StyledText("Обвязка = Направляющие + Сенсоры"),
                            ),
                        ),
                    )
                    add(
                        BlockNode.CalloutBlock(
                            kicker = StyledText("АРХИТЕКТУРНОЕ ПРАВИЛО КОНТУРА ПРОВЕРКИ"),
                            paragraphs = listOf(StyledText(longCalloutBody1), StyledText(longCalloutBody2)),
                        ),
                    )
                }

                val doc = BookDocument(
                    metadata = BookMetadata(format = BookFormat.EPUB, title = "Pagination Sweep", lang = "ru"),
                    bodies = listOf(BookBody(null, blocks)),
                    toc = emptyList(),
                )
                val cfg = PaginationConfig(
                    viewportWidthPx = 1080,
                    viewportHeightPx = 1850,
                    density = 2.625f,
                    fontScale = 1.05f,
                    fontSizeSp = fontSizeSp,
                    sideMarginDp = 20,
                    justified = true,
                    hyphenation = true,
                    lang = "ru",
                )
                val bottomSafetyPx = (14f * cfg.density).roundToInt()
                val columnHeightPx = cfg.viewportHeightPx - bottomSafetyPx

                val paginated = paginator.paginate(doc, cfg)

                // 1. Every page fits strictly within columnHeightPx (zero bottom-line clipping at 20..26sp!)
                for (page in paginated.pages) {
                    val last = page.slices.last()
                    assertWithMessage("fontSize=${fontSizeSp}sp filler=$fillerParas page=${page.pageIndex} height overflow")
                        .that(last.yTopPx + last.heightPx)
                        .isAtMost(columnHeightPx)

                    // 2. CALLOUT_KICKER must NEVER sit orphaned at the bottom of a page without CALLOUT_BODY right after it!
                    for ((sIdx, slice) in page.slices.withIndex()) {
                        if (slice.kind == PageSliceKind.CALLOUT_KICKER) {
                            assertWithMessage("Orphaned CALLOUT_KICKER at end of page ${page.pageIndex} (fontSize=${fontSizeSp}sp, filler=$fillerParas)")
                                .that(sIdx < page.slices.lastIndex && page.slices[sIdx + 1].kind == PageSliceKind.CALLOUT_BODY && page.slices[sIdx + 1].blockIndex == slice.blockIndex)
                                .isTrue()
                        }
                    }
                }

                // 3. Short 2-line FormulaBlock (< 35% viewport height) must never split across two pages
                val formulaBlockIdx = fillerParas + 1
                val pagesContainingFormula = paginated.pages.filter { p ->
                    p.slices.any { it.blockIndex == formulaBlockIdx }
                }
                assertWithMessage("2-line FormulaBlock should stay intact on 1 page at ${fontSizeSp}sp (filler=$fillerParas)")
                    .that(pagesContainingFormula)
                    .hasSize(1)

                // 4. Long torn CalloutBlock: torn page-bottom slice must have boxBottomPadPx == 0 and isContainerEnd == false;
                //    final slice on next page must have isContainerEnd == true and boxBottomPadPx == padBottomPx
                val longCalloutIdx = fillerParas + 2
                val pagesWithLongCallout = paginated.pages.filter { p ->
                    p.slices.any { it.blockIndex == longCalloutIdx }
                }
                if (pagesWithLongCallout.size >= 2) {
                    val firstPageCalloutSlices = pagesWithLongCallout.first().slices.filter { it.blockIndex == longCalloutIdx }
                    assertThat(firstPageCalloutSlices.first().isContainerStart).isTrue()
                    assertThat(firstPageCalloutSlices.last().isContainerEnd).isFalse()
                    assertThat(firstPageCalloutSlices.last().boxBottomPadPx).isEqualTo(0)

                    val lastPageCalloutSlices = pagesWithLongCallout.last().slices.filter { it.blockIndex == longCalloutIdx }
                    assertThat(lastPageCalloutSlices.first().isContainerStart).isFalse()
                    assertThat(lastPageCalloutSlices.last().isContainerEnd).isTrue()
                    assertThat(lastPageCalloutSlices.last().boxBottomPadPx)
                        .isEqualTo(CalloutMetrics.padBottomPx(cfg.density))
                }

                // 5. Lossless text partition & mid-callout BookLocator stability
                val reconstructed = paginated.reconstructBlockTexts()
                for (bIdx in blocks.indices) {
                    assertThat(reconstructed[bIdx].orEmpty()).isEqualTo(blocks[bIdx].plainText)
                }
                val probeOffset = blocks[longCalloutIdx].plainText.length / 2
                val probeLoc = BookLocator(0, longCalloutIdx, probeOffset)
                val resolvedPage = paginated.pages[paginated.pageForLocator(probeLoc)]
                val hitSlice = resolvedPage.slices.first {
                    it.blockIndex == longCalloutIdx && probeOffset in it.startOffset until it.endOffset
                }
                assertThat(hitSlice.text[probeOffset - hitSlice.startOffset])
                    .isEqualTo(blocks[longCalloutIdx].plainText[probeOffset])
            }
        }
    }
}

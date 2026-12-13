package dev.vibecoder.folio.core.parser

import com.google.common.truth.Truth.assertThat
import dev.vibecoder.folio.core.domain.BlockNode
import dev.vibecoder.folio.core.domain.BookParseResult
import dev.vibecoder.folio.core.domain.PageSliceKind
import dev.vibecoder.folio.core.domain.PaginationConfig
import dev.vibecoder.folio.core.domain.SpanStyleType
import dev.vibecoder.folio.core.parser.pagination.ProportionalLineMeasurer
import dev.vibecoder.folio.core.parser.pagination.ReflowPaginator
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CodeBlockParserAndPaginationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val engine = BookParserEngine()
    private val paginator = ReflowPaginator { ProportionalLineMeasurer }

    private fun buildEpubBytes(chapterXhtml: String): ByteArray {
        val entries = linkedMapOf(
            "mimetype" to "application/epub+zip",
            "META-INF/container.xml" to """
                <?xml version="1.0" encoding="UTF-8"?>
                <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                  <rootfiles>
                    <rootfile full-path="EPUB/package.opf" media-type="application/oebps-package+xml"/>
                  </rootfiles>
                </container>
            """.trimIndent(),
            "EPUB/package.opf" to """
                <?xml version="1.0" encoding="UTF-8"?>
                <package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="uid">
                  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:identifier id="uid">urn:uuid:11111111-2222-3333-4444-555555555555</dc:identifier>
                    <dc:title>Code Test</dc:title>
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
            "EPUB/ch1.xhtml" to chapterXhtml,
        )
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
    fun `epub preserves preformatted 4-tone token spans and leaves plain text blocks uncolored`() {
        val xhtml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <html xmlns="http://www.w3.org/1999/xhtml">
              <body>
                <section>
                  <h1>Глава 2</h1>
                  <pre class="code-block"><code class="language-ts"><span class="tok-cmt">// Таймаут</span>
            <span class="tok-kw">async</span> <span class="tok-kw">function</span> send(url: <span class="tok-typ">URL</span>) {
              <span class="tok-kw">const</span> method = <span class="tok-str">"POST"</span>;
              <span class="tok-kw">return</span> method;
            }</code></pre>
                  <pre class="code-block"><code class="language-text">Prompt instruction if agent is in retry loop</code></pre>
                </section>
              </body>
            </html>
        """.trimIndent()

        val parsed = engine.parseBytes(buildEpubBytes(xhtml)) as BookParseResult.Success
        val doc = parsed.document
        val codeBlocks = doc.primaryBody.blocks.filterIsInstance<BlockNode.ParagraphBlock>().filter { it.isCodeBlockLine }

        assertThat(codeBlocks).hasSize(6)
        assertThat(codeBlocks[0].startsNewCodeBlock).isTrue()
        assertThat(codeBlocks[1].startsNewCodeBlock).isFalse()
        assertThat(codeBlocks[5].startsNewCodeBlock).isTrue()

        assertThat(codeBlocks[0].content.spans.map { it.type }).containsExactly(SpanStyleType.CODE_COMMENT)
        assertThat(codeBlocks[1].content.spans.map { it.type }).containsExactly(
            SpanStyleType.CODE_KEYWORD,
            SpanStyleType.CODE_KEYWORD,
            SpanStyleType.CODE_TYPE,
        )
        assertThat(codeBlocks[2].content.text).startsWith("\u00A0\u00A0const method")
        val strSpan = codeBlocks[2].content.spans.first { it.type == SpanStyleType.CODE_STRING }
        assertThat(codeBlocks[2].content.text.substring(strSpan.start, strSpan.end)).isEqualTo("\"POST\"")

        // Plain `language-text` block must not color English words like `if` or `in`
        assertThat(codeBlocks[5].content.spans).isEmpty()
    }

    @Test
    fun `fb2 enriches code runs into 4-tone spans and collapses isolated nbsp paragraphs to EmptyLineBlock`() {
        val fb2Xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0">
              <description>
                <title-info>
                  <genre>comp_programming</genre>
                  <author><first-name>Иван</first-name><last-name>Инженеров</last-name></author>
                  <book-title>Тест FB2</book-title>
                  <lang>ru</lang>
                </title-info>
              </description>
              <body>
                <section id="s1">
                  <title><p>Глава 2</p></title>
                  <p>Обычный абзац до разделителя сцены.</p>
                  <p>&#160;</p>
                  <p>Обычный абзац перед листингом:</p>
                  <empty-line/>
                  <p><code><emphasis># Классификация сбоев</emphasis></code></p>
                  <p><code><strong>async</strong> <strong>def</strong> fetch_ids(org_id: str) -&gt; list[SubId]:</code></p>
                  <p><code>&#160;&#160;&#160;&#160;url = f"/v1/{org_id}"</code></p>
                  <p><code>&#160;&#160;&#160;&#160;<strong>return</strong> []</code></p>
                  <empty-line/>
                </section>
              </body>
            </FictionBook>
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val parsed = engine.parseBytes(fb2Xml) as BookParseResult.Success
        val blocks = parsed.document.primaryBody.blocks

        // Isolated <p>&#160;</p> between prose paragraphs becomes EmptyLineBlock (never an empty code card)
        assertThat(blocks[2]).isEqualTo(BlockNode.EmptyLineBlock)

        val codeParas = blocks.filterIsInstance<BlockNode.ParagraphBlock>().filter { it.isCodeBlockLine }
        assertThat(codeParas).hasSize(4)
        assertThat(codeParas[0].startsNewCodeBlock).isTrue()
        assertThat(codeParas[1].startsNewCodeBlock).isFalse()

        assertThat(codeParas[0].content.spans.any { it.type == SpanStyleType.CODE_COMMENT }).isTrue()
        val defSpans = codeParas[1].content.spans.map { it.type }
        assertThat(defSpans).containsAtLeast(SpanStyleType.CODE_KEYWORD, SpanStyleType.CODE_TYPE)
        val urlSpans = codeParas[2].content.spans.filter { it.type == SpanStyleType.CODE_STRING }
        assertThat(urlSpans).hasSize(1)
        assertThat(codeParas[2].content.text.substring(urlSpans[0].start, urlSpans[0].end)).isEqualTo("f\"/v1/{org_id}\"")
    }

    @Test
    fun `paginator splits tall code card cleanly across pages and round-trips through FastBinaryCodec`() {
        val linesHtml = (1..14).joinToString("\n") { idx ->
            """  <span class="tok-kw">const</span> line$idx = <span class="tok-str">"val_$idx"</span>;"""
        }
        val xhtml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <html xmlns="http://www.w3.org/1999/xhtml">
              <body>
                <section>
                  <p>Вводный абзац.</p>
                  <pre class="code-block"><code class="language-ts">$linesHtml</code></pre>
                  <p>Завершающий абзац.</p>
                </section>
              </body>
            </html>
        """.trimIndent()

        val doc = (engine.parseBytes(buildEpubBytes(xhtml)) as BookParseResult.Success).document
        val config = PaginationConfig(
            viewportWidthPx = 540,
            viewportHeightPx = 260,
            density = 2f,
            fontSizeSp = 18,
        )
        val paginated = paginator.paginate(doc, config)
        val codePages = paginated.pages.filter { p -> p.slices.any { it.kind == PageSliceKind.CODE_LINE } }
        assertThat(codePages.size).isAtLeast(2)

        val firstPageCodeSlices = codePages.first().slices.filter { it.kind == PageSliceKind.CODE_LINE }
        val secondPageCodeSlices = codePages[1].slices.filter { it.kind == PageSliceKind.CODE_LINE }
        val lastPageCodeSlices = codePages.last().slices.filter { it.kind == PageSliceKind.CODE_LINE }

        assertThat(firstPageCodeSlices.first().isContainerStart).isTrue()
        assertThat(firstPageCodeSlices.last().isContainerEnd).isFalse()
        assertThat(secondPageCodeSlices.first().isContainerStart).isFalse()
        assertThat(lastPageCodeSlices.last().isContainerEnd).isTrue()

        // Lossless character preservation across all paginated code slices
        val expectedCodeText = doc.primaryBody.blocks
            .filterIsInstance<BlockNode.ParagraphBlock>()
            .filter { it.isCodeBlockLine }
            .joinToString("\n") { it.content.text }
        val actualCodeText = paginated.pages
            .flatMap { it.slices }
            .filter { it.kind == PageSliceKind.CODE_LINE }
            .groupBy { it.blockIndex }
            .toSortedMap()
            .values
            .joinToString("\n") { slices -> slices.joinToString("") { it.text } }
        assertThat(actualCodeText).isEqualTo(expectedCodeText)

        // Binary cache round-trip
        val domFile = tempFolder.newFile("dom.bin")
        FastBinaryCodec.writeBookDocument(domFile, doc)
        val restoredDoc = FastBinaryCodec.readBookDocument(domFile)
        assertThat(restoredDoc).isEqualTo(doc)

        val pagFile = tempFolder.newFile("pag.bin")
        FastBinaryCodec.writePaginatedBook(pagFile, paginated)
        val restoredPag = FastBinaryCodec.readPaginatedBook(pagFile)
        assertThat(restoredPag).isEqualTo(paginated)
    }

    @Test
    fun `48-column code lines fit without wrapping on phone viewport with 1_15x OS font scale`() {
        val line48 = "    resp = await client.get(url, timeout=5000.0)" // exact 48 chars
        assertThat(line48.length).isEqualTo(48)
        val xhtml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <html xmlns="http://www.w3.org/1999/xhtml">
              <body>
                <section>
                  <pre class="code-block"><code class="language-python">$line48</code></pre>
                </section>
              </body>
            </html>
        """.trimIndent()

        val doc = (engine.parseBytes(buildEpubBytes(xhtml)) as BookParseResult.Success).document
        val phoneConfig = PaginationConfig(
            viewportWidthPx = 1080,
            viewportHeightPx = 2200,
            density = 2.625f,
            fontScale = 1.15f,
            fontSizeSp = 20,
            sideMarginDp = 20,
        )
        val paginated = paginator.paginate(doc, phoneConfig)
        val codeSlices = paginated.pages.flatMap { it.slices }.filter { it.kind == PageSliceKind.CODE_LINE }
        assertThat(codeSlices).hasSize(1)
        assertThat(codeSlices.single().text.length).isEqualTo(48)
    }
}

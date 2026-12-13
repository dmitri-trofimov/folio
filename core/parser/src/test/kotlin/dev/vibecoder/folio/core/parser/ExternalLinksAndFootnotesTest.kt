package dev.vibecoder.folio.core.parser

import com.google.common.truth.Truth.assertThat
import dev.vibecoder.folio.core.domain.BlockNode
import dev.vibecoder.folio.core.domain.BookParseError
import dev.vibecoder.folio.core.domain.BookParseResult
import dev.vibecoder.folio.core.domain.SpanStyleType
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Test

class ExternalLinksAndFootnotesTest {

    private val engine = BookParserEngine()

    @Test
    fun `fb2 parses external links and inline formatting in paragraphs and footnotes without distorting URLs`() {
        val urlBody = "https://example.org/docs/guide?lang=ru&amp;ref=1#intro"
        val expectedBodyUrl = "https://example.org/docs/guide?lang=ru&ref=1#intro"
        val urlNote1 = "https://openai.com/research/agents?v=2#sec-1"
        val urlNote2 = "http://martinfowler.com/articles/exploring-gen-ai.html"

        val fb2Xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0" xmlns:l="http://www.w3.org/1999/xlink">
              <description>
                <title-info>
                  <author><first-name>Test</first-name><last-name>Author</last-name></author>
                  <book-title>FB2 Links Test</book-title>
                  <lang>ru</lang>
                </title-info>
              </description>
              <body>
                <section>
                  <title><p>Глава 1</p></title>
                  <p>Читайте <a l:href="$urlBody">руководство</a> и сноску<a l:href="#n1" type="note">[1]</a>.</p>
                </section>
              </body>
              <body name="notes">
                <section id="n1">
                  <title><p>1</p></title>
                  <p><strong>Источник:</strong> <emphasis>подробнее</emphasis> на <a l:href="$urlNote1">сайте OpenAI</a> и в <code>notes</code> на <a l:href="$urlNote2">блоге Фаулера</a>.</p>
                  <p>Второй абзац сноски с <sup>надстрочным</sup> и <sub>подстрочным</sub> текстом.</p>
                </section>
              </body>
            </FictionBook>
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val tempDir = Files.createTempDirectory("folio_fb2_links_test").toFile()
        try {
            val result = engine.parseBytes(fb2Xml, DirectoryAssetSink(tempDir))
            assertThat(result).isInstanceOf(BookParseResult.Success::class.java)
            val doc = (result as BookParseResult.Success).document

            // Check paragraph in primary body
            val bodyParagraph = doc.primaryBody.blocks
                .filterIsInstance<BlockNode.ParagraphBlock>()
                .first()
            val bodyLinkSpan = bodyParagraph.content.spans.first { it.type == SpanStyleType.LINK }
            assertThat(bodyParagraph.content.text.substring(bodyLinkSpan.start, bodyLinkSpan.end))
                .isEqualTo("руководство")
            assertThat(bodyLinkSpan.targetId).isEqualTo(expectedBodyUrl)

            val noteRefSpan = bodyParagraph.content.spans.first { it.type == SpanStyleType.FOOTNOTE_REF }
            assertThat(noteRefSpan.targetId).isEqualTo("n1")

            // Check footnote body preserves StyledText, InlineSpans, and both external URLs
            val note = doc.footnotes["n1"]
            assertThat(note).isNotNull()
            assertThat(note!!.title).isEqualTo("1")
            val noteParagraphs = note.blocks.filterIsInstance<BlockNode.ParagraphBlock>()
            assertThat(noteParagraphs).hasSize(2)

            val firstPara = noteParagraphs[0].content
            val noteLinks = firstPara.spans.filter { it.type == SpanStyleType.LINK }
            assertThat(noteLinks).hasSize(2)
            assertThat(firstPara.text.substring(noteLinks[0].start, noteLinks[0].end)).isEqualTo("сайте OpenAI")
            assertThat(noteLinks[0].targetId).isEqualTo(urlNote1)
            assertThat(firstPara.text.substring(noteLinks[1].start, noteLinks[1].end)).isEqualTo("блоге Фаулера")
            assertThat(noteLinks[1].targetId).isEqualTo(urlNote2)

            assertThat(firstPara.spans.map { it.type }).containsAtLeast(
                SpanStyleType.BOLD,
                SpanStyleType.ITALIC,
                SpanStyleType.CODE,
                SpanStyleType.LINK,
            )

            val secondPara = noteParagraphs[1].content
            assertThat(secondPara.spans.map { it.type }).containsAtLeast(
                SpanStyleType.SUPERSCRIPT,
                SpanStyleType.SUBSCRIPT,
            )

            // Verify lossless DomBinaryCache round-trip
            val cacheFile = File(tempDir, "fb2_links_cache.bin")
            DomBinaryCache.write(cacheFile, doc)
            val restored = DomBinaryCache.read(cacheFile)
            assertThat(restored).isEqualTo(doc)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `fb2 epigraph authors add em-dash prefix without duplicating and preserve exact footnote span offsets`() {
        val fb2Xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0" xmlns:l="http://www.w3.org/1999/xlink">
              <description>
                <title-info>
                  <author><first-name>Test</first-name><last-name>Author</last-name></author>
                  <book-title>Epigraph Test</book-title>
                  <lang>ru</lang>
                </title-info>
              </description>
              <body>
                <section>
                  <title><p>Глава 1</p></title>
                  <epigraph>
                    <p>Первый эпиграф без тире у автора.</p>
                    <text-author>Автор (1978)<a l:href="#n4" type="note">[4]</a></text-author>
                  </epigraph>
                  <epigraph>
                    <p>Второй эпиграф уже с тире.</p>
                    <text-author>— Имя Автора<a l:href="#n4" type="note">[4]</a></text-author>
                  </epigraph>
                  <cite>
                    <p>Обычная врезка цитаты.</p>
                    <text-author>Подпись врезки</text-author>
                  </cite>
                </section>
              </body>
              <body name="notes">
                <section id="n4">
                  <title><p>4</p></title>
                  <p>Текст четвёртой сноски.</p>
                </section>
              </body>
            </FictionBook>
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val fb2Doc = (engine.parseBytes(fb2Xml) as BookParseResult.Success).document
        val fb2Epigraphs = fb2Doc.primaryBody.blocks.filterIsInstance<BlockNode.EpigraphBlock>()
        assertThat(fb2Epigraphs).hasSize(2)

        val fb2Author1 = fb2Epigraphs[0].author!!
        assertThat(fb2Author1.text).isEqualTo("—\u00A0Автор (1978)[4]")
        val fb2Note1 = fb2Author1.spans.single { it.type == SpanStyleType.FOOTNOTE_REF }
        assertThat(fb2Author1.text.substring(fb2Note1.start, fb2Note1.end)).isEqualTo("[4]")
        assertThat(fb2Note1.targetId).isEqualTo("n4")

        val fb2Author2 = fb2Epigraphs[1].author!!
        assertThat(fb2Author2.text).isEqualTo("— Имя Автора[4]")
        val fb2Note2 = fb2Author2.spans.single { it.type == SpanStyleType.FOOTNOTE_REF }
        assertThat(fb2Author2.text.substring(fb2Note2.start, fb2Note2.end)).isEqualTo("[4]")
        assertThat(fb2Note2.targetId).isEqualTo("n4")

        // QuoteBlock author is NOT auto-prefixed
        val fb2Quote = fb2Doc.primaryBody.blocks.filterIsInstance<BlockNode.QuoteBlock>().single()
        assertThat(fb2Quote.author!!.text).isEqualTo("Подпись врезки")
    }

    @Test
    fun `unsupported OPC FB3 container returns UnsupportedContainer error`() {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            fun addEntry(name: String, content: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            addEntry(
                "[Content_Types].xml",
                """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"/>""",
            )
            addEntry(
                "_rels/.rels",
                """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://www.fictionbook.org/FictionBook3/relationships/Book" Target="fb3/description.xml"/></Relationships>""",
            )
            addEntry("fb3/description.xml", "<fb3-description/>")
            addEntry("fb3/body.xml", "<fb3-body/>")
        }

        val result = engine.parseBytes(baos.toByteArray())
        assertThat(result).isInstanceOf(BookParseResult.Error::class.java)
        val error = (result as BookParseResult.Error).error
        assertThat(error).isInstanceOf(BookParseError.UnsupportedContainer::class.java)
    }
}

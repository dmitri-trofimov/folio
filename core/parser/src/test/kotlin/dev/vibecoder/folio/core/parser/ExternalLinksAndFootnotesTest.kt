package dev.vibecoder.folio.core.parser

import com.google.common.truth.Truth.assertThat
import dev.vibecoder.folio.core.domain.BlockNode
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
    fun `fb3 parses external links and inline formatting in paragraphs and notebody without distorting URLs`() {
        val urlBody = "https://anthropic.com/engineering/building-effective-agents?utm_source=book#patterns"
        val urlNote1 = "https://simonwillison.net/2025/Feb/2/agentic-engineering/?a=1&amp;b=2"
        val expectedUrlNote1 = "https://simonwillison.net/2025/Feb/2/agentic-engineering/?a=1&b=2"
        val urlNote2 = "https://tidyfirst.substack.com/p/augmented-coding-beyond-the-vibes"

        val bodyXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <fb3-body xmlns="http://www.fictionbook.org/FictionBook3/body">
              <notes>
                <notebody id="n1">
                  <title><p>1</p></title>
                  <p>См. <em>статью</em> <a href="$urlNote1">Саймона Уиллисона</a> и <strong>заметку</strong> <a href="$urlNote2">Кента Бека</a> (<code>TDD</code>).</p>
                  <p>Дополнительный абзац примечания.</p>
                </notebody>
              </notes>
              <section id="ch1">
                <title><p>Глава 1</p></title>
                <epigraph>
                  <p>Эпиграф со сноской<note href="n1">[1]</note>.</p>
                </epigraph>
                <p>В основном тексте есть <a href="$urlBody">внешняя ссылка</a>.</p>
              </section>
            </fb3-body>
        """.trimIndent()

        val fb3Bytes = buildMinimalFb3Zip(bodyXml)
        val tempDir = Files.createTempDirectory("folio_fb3_links_test").toFile()
        try {
            val result = engine.parseBytes(fb3Bytes, DirectoryAssetSink(tempDir))
            assertThat(result).isInstanceOf(BookParseResult.Success::class.java)
            val doc = (result as BookParseResult.Success).document

            // Check paragraph link in primary body
            val bodyParagraph = doc.primaryBody.blocks
                .filterIsInstance<BlockNode.ParagraphBlock>()
                .first()
            val bodyLink = bodyParagraph.content.spans.first { it.type == SpanStyleType.LINK }
            assertThat(bodyParagraph.content.text.substring(bodyLink.start, bodyLink.end))
                .isEqualTo("внешняя ссылка")
            assertThat(bodyLink.targetId).isEqualTo(urlBody)

            // Check epigraph footnote ref
            val epigraph = doc.primaryBody.blocks.filterIsInstance<BlockNode.EpigraphBlock>().first()
            val noteRef = epigraph.paragraphs.first().spans.first { it.type == SpanStyleType.FOOTNOTE_REF }
            assertThat(noteRef.targetId).isEqualTo("n1")

            // Check notebody preserves StyledText, inline formatting, and both full URLs
            val note = doc.footnotes["n1"]
            assertThat(note).isNotNull()
            assertThat(note!!.title).isEqualTo("1")
            val noteParagraphs = note.blocks.filterIsInstance<BlockNode.ParagraphBlock>()
            assertThat(noteParagraphs).hasSize(2)

            val firstPara = noteParagraphs[0].content
            val noteLinks = firstPara.spans.filter { it.type == SpanStyleType.LINK }
            assertThat(noteLinks).hasSize(2)
            assertThat(firstPara.text.substring(noteLinks[0].start, noteLinks[0].end))
                .isEqualTo("Саймона Уиллисона")
            assertThat(noteLinks[0].targetId).isEqualTo(expectedUrlNote1)
            assertThat(firstPara.text.substring(noteLinks[1].start, noteLinks[1].end))
                .isEqualTo("Кента Бека")
            assertThat(noteLinks[1].targetId).isEqualTo(urlNote2)

            assertThat(firstPara.spans.map { it.type }).containsAtLeast(
                SpanStyleType.ITALIC,
                SpanStyleType.BOLD,
                SpanStyleType.CODE,
                SpanStyleType.LINK,
            )

            // Verify lossless DomBinaryCache round-trip
            val cacheFile = File(tempDir, "fb3_links_cache.bin")
            DomBinaryCache.write(cacheFile, doc)
            val restored = DomBinaryCache.read(cacheFile)
            assertThat(restored).isEqualTo(doc)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `fb2 and fb3 epigraph authors add em-dash prefix without duplicating and preserve exact footnote span offsets`() {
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

        // FB3 <subscription> inside <epigraph>
        val fb3BodyXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <fb3-body xmlns="http://www.fictionbook.org/FictionBook3/body">
              <notes>
                <notebody id="n4">
                  <title><p>4</p></title>
                  <p>Сноска FB3.</p>
                </notebody>
              </notes>
              <section id="ch1">
                <title><p>Глава 1</p></title>
                <epigraph>
                  <p>Цитата эпиграфа в FB3.</p>
                  <subscription>Автор (1978)<note href="#n4">[4]</note></subscription>
                </epigraph>
                <epigraph>
                  <p>Второй эпиграф FB3.</p>
                  <subscription>— Уже с тире</subscription>
                </epigraph>
                <blockquote>
                  <p>Врезка FB3.</p>
                  <subscription>Автор врезки</subscription>
                </blockquote>
              </section>
            </fb3-body>
        """.trimIndent()

        val fb3Doc = (engine.parseBytes(buildMinimalFb3Zip(fb3BodyXml)) as BookParseResult.Success).document
        val fb3Epigraphs = fb3Doc.primaryBody.blocks.filterIsInstance<BlockNode.EpigraphBlock>()
        assertThat(fb3Epigraphs).hasSize(2)

        val fb3Author1 = fb3Epigraphs[0].author!!
        assertThat(fb3Author1.text).isEqualTo("—\u00A0Автор (1978)[4]")
        val fb3Note1 = fb3Author1.spans.single { it.type == SpanStyleType.FOOTNOTE_REF }
        assertThat(fb3Author1.text.substring(fb3Note1.start, fb3Note1.end)).isEqualTo("[4]")
        assertThat(fb3Note1.targetId).isEqualTo("n4")

        val fb3Author2 = fb3Epigraphs[1].author!!
        assertThat(fb3Author2.text).isEqualTo("— Уже с тире")

        val fb3Quote = fb3Doc.primaryBody.blocks.filterIsInstance<BlockNode.QuoteBlock>().single()
        assertThat(fb3Quote.author!!.text).isEqualTo("Автор врезки")
    }

    private fun buildMinimalFb3Zip(bodyXml: String): ByteArray {
        val contentTypes = """
            <?xml version="1.0" encoding="UTF-8"?>
            <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
              <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
              <Default Extension="xml" ContentType="application/xml"/>
              <Override PartName="/fb3/description.xml" ContentType="application/fb3-description+xml"/>
              <Override PartName="/fb3/body.xml" ContentType="application/fb3-body+xml"/>
            </Types>
        """.trimIndent()

        val rootRels = """
            <?xml version="1.0" encoding="UTF-8"?>
            <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
              <Relationship Id="rId1" Type="http://www.fictionbook.org/FictionBook3/relationships/Book" Target="fb3/description.xml"/>
              <Relationship Id="rId2" Type="http://www.fictionbook.org/FictionBook3/relationships/Body" Target="fb3/body.xml"/>
            </Relationships>
        """.trimIndent()

        val descriptionXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <fb3-description xmlns="http://www.fictionbook.org/FictionBook3/description" id="test-fb3-links">
              <title><main>FB3 Links Test</main></title>
              <fb3-relations>
                <subject link="author"><first-name>Test</first-name><last-name>Author</last-name></subject>
              </fb3-relations>
              <lang>ru</lang>
            </fb3-description>
        """.trimIndent()

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            fun addEntry(name: String, content: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            addEntry("[Content_Types].xml", contentTypes)
            addEntry("_rels/.rels", rootRels)
            addEntry("fb3/description.xml", descriptionXml)
            addEntry("fb3/body.xml", bodyXml)
        }
        return baos.toByteArray()
    }
}

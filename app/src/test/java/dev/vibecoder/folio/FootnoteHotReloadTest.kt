package dev.vibecoder.folio

import com.google.common.truth.Truth.assertThat
import dev.vibecoder.folio.core.domain.BlockNode
import dev.vibecoder.folio.core.domain.BookBody
import dev.vibecoder.folio.core.domain.BookDocument
import dev.vibecoder.folio.core.domain.BookFormat
import dev.vibecoder.folio.core.domain.BookMetadata
import dev.vibecoder.folio.core.domain.FootnoteBody
import dev.vibecoder.folio.core.domain.StyledText
import dev.vibecoder.folio.ui.screens.reader.resolveActiveFootnote
import dev.vibecoder.folio.ui.screens.reader.resolveFootnoteSheetLabel
import org.junit.Test

class FootnoteHotReloadTest {

    @Test
    fun `resolveActiveFootnote tracks latest document revision and closes if removed`() {
        val docV1 = BookDocument(
            metadata = BookMetadata(format = BookFormat.EPUB, title = "Book", lang = "ru"),
            bodies = listOf(BookBody(blocks = listOf(BlockNode.ParagraphBlock(StyledText("Unchanged page text"))))),
            footnotes = mapOf(
                "fn1" to FootnoteBody(
                    id = "fn1",
                    title = "1",
                    blocks = listOf(BlockNode.ParagraphBlock(StyledText("Old footnote body"))),
                ),
            ),
            toc = emptyList(),
        )
        val docV2 = docV1.copy(
            footnotes = mapOf(
                "fn1" to FootnoteBody(
                    id = "fn1",
                    title = "1",
                    blocks = listOf(BlockNode.ParagraphBlock(StyledText("New footnote body after reload"))),
                ),
            ),
        )
        val docV3 = docV1.copy(footnotes = emptyMap())

        assertThat(resolveActiveFootnote(docV1, "fn1")?.plainText).isEqualTo("Old footnote body")
        assertThat(resolveActiveFootnote(docV2, "fn1")?.plainText).isEqualTo("New footnote body after reload")
        assertThat(resolveActiveFootnote(docV3, "fn1")).isNull()
        assertThat(resolveActiveFootnote(docV2, null)).isNull()
        assertThat(resolveActiveFootnote(null, "fn1")).isNull()
    }

    @Test
    fun `resolveFootnoteSheetLabel never leaks raw zipPath#anchorId when title is null`() {
        val withExplicitTitle = FootnoteBody(
            id = "EPUB/text/ch_01.xhtml#n_01_brooks",
            title = "1",
            blocks = listOf(BlockNode.ParagraphBlock(StyledText("Brooks, 1975."))),
        )
        assertThat(resolveFootnoteSheetLabel(withExplicitTitle)).isEqualTo("1")

        val withLeadingBodyMarker = FootnoteBody(
            id = "EPUB/text/ch_01.xhtml#n_01_brooks",
            title = null,
            blocks = listOf(BlockNode.ParagraphBlock(StyledText("[3] Brooks, 1975."))),
        )
        assertThat(resolveFootnoteSheetLabel(withLeadingBodyMarker)).isEqualTo("3")

        val withNumericTailId = FootnoteBody(
            id = "EPUB/text/notes.xhtml#fn_12",
            title = null,
            blocks = listOf(BlockNode.ParagraphBlock(StyledText("Plain footnote body."))),
        )
        assertThat(resolveFootnoteSheetLabel(withNumericTailId)).isEqualTo("12")

        val withSlugTailId = FootnoteBody(
            id = "EPUB/text/ch_01.xhtml#footnote-smith",
            title = null,
            blocks = listOf(BlockNode.ParagraphBlock(StyledText("Plain footnote body without marker."))),
        )
        assertThat(resolveFootnoteSheetLabel(withSlugTailId)).isNull()
    }
}

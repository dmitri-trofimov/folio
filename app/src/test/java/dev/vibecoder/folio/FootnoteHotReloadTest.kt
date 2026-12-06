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
import org.junit.Test

class FootnoteHotReloadTest {

    @Test
    fun `resolveActiveFootnote tracks latest document revision and closes if removed`() {
        val docV1 = BookDocument(
            metadata = BookMetadata(format = BookFormat.FB3, title = "Book", lang = "ru"),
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
}

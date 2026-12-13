package dev.vibecoder.folio.core.data

import com.google.common.truth.Truth.assertThat
import dev.vibecoder.folio.core.data.db.BookEntity
import dev.vibecoder.folio.core.data.repo.BookImportManager
import dev.vibecoder.folio.core.data.repo.SourceFileMeta
import dev.vibecoder.folio.core.domain.AuthorInfo
import dev.vibecoder.folio.core.domain.BlockNode
import dev.vibecoder.folio.core.domain.BookBody
import dev.vibecoder.folio.core.domain.BookDocument
import dev.vibecoder.folio.core.domain.BookFormat
import dev.vibecoder.folio.core.domain.BookMetadata
import dev.vibecoder.folio.core.domain.FootnoteBody
import dev.vibecoder.folio.core.domain.StyledText
import java.io.File
import org.junit.Test

class BookRevisionAndReloadTest {

    @Test
    fun `in-place reload bumps contentRevision and preserves user state`() {
        val existing = BookEntity(
            id = "book-1",
            sha256 = "old-sha",
            format = BookFormat.FB2.name,
            title = "Old Title",
            subtitle = null,
            annotation = "",
            lang = "ru",
            publishYear = "2026",
            publisher = null,
            city = null,
            translatorsCsv = "",
            isbn = null,
            seriesId = null,
            seriesName = null,
            seriesNumber = null,
            genresCsv = "",
            keywordsCsv = "",
            filePath = "/tmp/old.fb2",
            originalFileName = "book.fb2",
            fileSizeBytes = 100L,
            coverPath = null,
            totalChars = 500,
            estimatedPages = 1,
            importedAt = 1_000L,
            lastReadAt = 2_000L,
            isFinished = false,
            isPostponed = true,
            isArchived = false,
            sourceUri = "file:///sdcard/Books/book.fb2",
            sourceLastModified = 10_000L,
            sourceSize = 100L,
            contentRevision = 3,
        )

        val updatedDoc = BookDocument(
            metadata = BookMetadata(
                format = BookFormat.FB2,
                title = "Updated Title",
                authors = listOf(AuthorInfo("Dmitri", "", "Trofimov")),
                lang = "ru",
            ),
            bodies = listOf(
                BookBody(
                    name = null,
                    blocks = listOf(
                        BlockNode.ParagraphBlock(StyledText("Body text".repeat(400))),
                    ),
                ),
            ),
            footnotes = mapOf(
                "fn1" to FootnoteBody(
                    id = "fn1",
                    title = "1",
                    blocks = listOf(BlockNode.ParagraphBlock(StyledText("Updated footnote text"))),
                ),
            ),
            toc = emptyList(),
        )

        val storedFile = File.createTempFile("folio-reload-test", ".fb2").apply {
            writeBytes(ByteArray(256))
            deleteOnExit()
        }

        val updated = BookImportManager.buildUpdatedBookEntityForInPlaceReload(
            existing = existing,
            newSha256 = "new-sha",
            storedFile = storedFile,
            originalFileName = "book.fb2",
            coverPath = "/tmp/cover.webp",
            document = updatedDoc,
            seriesId = null,
            sourceMeta = SourceFileMeta(
                uriString = "file:///sdcard/Books/book.fb2",
                lastModified = 20_000L,
                size = 256L,
            ),
        )

        assertThat(updated.contentRevision).isEqualTo(4)
        assertThat(updated.sha256).isEqualTo("new-sha")
        assertThat(updated.title).isEqualTo("Updated Title")
        assertThat(updated.sourceLastModified).isEqualTo(20_000L)
        assertThat(updated.sourceSize).isEqualTo(256L)
        assertThat(updated.importedAt).isEqualTo(1_000L)
        assertThat(updated.lastReadAt).isEqualTo(2_000L)
        assertThat(updated.isPostponed).isTrue()
        assertThat(updated.isFinished).isFalse()
        assertThat(updated.isArchived).isFalse()
    }

    @Test
    fun `isSupportedBookFileName accepts FB2 and EPUB variants and rejects FB3`() {
        assertThat(BookImportManager.isSupportedBookFileName("book.fb2")).isTrue()
        assertThat(BookImportManager.isSupportedBookFileName("book.fb2.zip")).isTrue()
        assertThat(BookImportManager.isSupportedBookFileName("book.fbz")).isTrue()
        assertThat(BookImportManager.isSupportedBookFileName("book.epub")).isTrue()
        assertThat(BookImportManager.isSupportedBookFileName("book.epub.zip")).isTrue()
        assertThat(BookImportManager.isSupportedBookFileName("book.fb3")).isFalse()
        assertThat(BookImportManager.isSupportedBookFileName("BOOK.FB3")).isFalse()
    }
}

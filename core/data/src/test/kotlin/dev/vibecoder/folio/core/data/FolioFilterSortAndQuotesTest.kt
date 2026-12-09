package dev.vibecoder.folio.core.data

import com.google.common.truth.Truth.assertThat
import dev.vibecoder.folio.core.data.repo.FolioRepository
import dev.vibecoder.folio.core.data.repo.QuotesExporter
import dev.vibecoder.folio.core.domain.BookFormat
import dev.vibecoder.folio.core.domain.BookFormatFilter
import dev.vibecoder.folio.core.domain.BookLocator
import dev.vibecoder.folio.core.domain.FilterState
import dev.vibecoder.folio.core.domain.LibraryBook
import dev.vibecoder.folio.core.domain.QuoteNoteItem
import dev.vibecoder.folio.core.domain.ReadingProgressFilter
import dev.vibecoder.folio.core.domain.SortOption
import org.junit.Test

class FolioFilterSortAndQuotesTest {

    @Test
    fun `filterAndSort filters by format, progress, language, genre and sorts by series order`() {
        val b1 = LibraryBook(
            id = "1",
            sha256 = "h1",
            format = BookFormat.FB2,
            title = "Second Volume",
            authors = listOf("Elena Morozova"),
            lang = "en",
            seriesName = "Chronicles",
            seriesNumber = 2,
            genres = listOf("sf_cyberpunk"),
            filePath = "/tmp/1.fb2",
            progressRatio = 0.42f,
            lastReadAt = 200L,
        )
        val b2 = LibraryBook(
            id = "2",
            sha256 = "h2",
            format = BookFormat.FB3,
            title = "First Volume",
            authors = listOf("Elena Morozova"),
            lang = "en",
            seriesName = "Chronicles",
            seriesNumber = 1,
            genres = listOf("sf_cyberpunk"),
            filePath = "/tmp/2.fb3",
            progressRatio = 0f,
            lastReadAt = 0L,
        )
        val b3 = LibraryBook(
            id = "3",
            sha256 = "h3",
            format = BookFormat.FB2,
            title = "Русская классика",
            authors = listOf("Алексей Соколов"),
            lang = "ru",
            genres = listOf("prose_classic"),
            filePath = "/tmp/3.fb2",
            isFinished = true,
            progressRatio = 1f,
            lastReadAt = 300L,
        )

        val b4 = LibraryBook(
            id = "4",
            sha256 = "h4",
            format = BookFormat.EPUB,
            title = "Third Volume EPUB",
            authors = listOf("Elena Morozova"),
            lang = "en",
            seriesName = "Chronicles",
            seriesNumber = 3,
            genres = listOf("sf_cyberpunk"),
            filePath = "/tmp/4.epub",
            progressRatio = 0.15f,
            lastReadAt = 250L,
        )

        val seriesSorted = FolioRepository.filterAndSort(
            listOf(b1, b2, b3, b4),
            FilterState(language = "en"),
            SortOption.SERIES_ORDER,
        )
        assertThat(seriesSorted.map { it.id }).containsExactly("2", "1", "4").inOrder()

        val epubOnly = FolioRepository.filterAndSort(
            listOf(b1, b2, b3, b4),
            FilterState(format = BookFormatFilter.EPUB),
            SortOption.RECENTLY_READ,
        )
        assertThat(epubOnly.map { it.id }).containsExactly("4")

        val finishedOnly = FolioRepository.filterAndSort(
            listOf(b1, b2, b3, b4),
            FilterState(format = BookFormatFilter.FB2, progress = ReadingProgressFilter.FINISHED),
            SortOption.RECENTLY_READ,
        )
        assertThat(finishedOnly.map { it.id }).containsExactly("3")
    }

    @Test
    fun `quotes exporter formats clean markdown and plain text with notes`() {
        val quote = QuoteNoteItem(
            id = "q1",
            bookId = "b1",
            bookTitle = "Architects of Silent Paper",
            bookAuthor = "Elena Morozova",
            chapterTitle = "Chapter 1",
            selectedText = "Paper remembers even when the network forgets.",
            noteText = "Core offline philosophy",
            startLocator = BookLocator(0, 2, 0),
            endLocator = BookLocator(0, 2, 46),
        )
        val md = QuotesExporter.toMarkdown("Architects of Silent Paper", listOf(quote))
        assertThat(md).contains("# Architects of Silent Paper")
        assertThat(md).contains("> Paper remembers even when the network forgets.")
        assertThat(md).contains("**Note:** Core offline philosophy")

        val txt = QuotesExporter.toPlainText("Architects of Silent Paper", listOf(quote))
        assertThat(txt).contains("«Paper remembers even when the network forgets.»")
    }
}

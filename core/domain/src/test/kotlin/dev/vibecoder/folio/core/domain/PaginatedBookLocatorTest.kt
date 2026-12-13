package dev.vibecoder.folio.core.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PaginatedBookLocatorTest {

    @Test
    fun `binary search pageForLocator matches every block split, gap, and boundary`() {
        val config = PaginationConfig(viewportWidthPx = 1080, viewportHeightPx = 1920)
        val pages = listOf(
            ReflowPage(
                pageIndex = 0,
                slices = listOf(
                    PageElementSlice(blockIndex = 1, startOffset = 0, endOffset = 50, text = "a".repeat(50), kind = PageSliceKind.PARAGRAPH),
                    PageElementSlice(blockIndex = 2, startOffset = 0, endOffset = 40, text = "b".repeat(40), kind = PageSliceKind.PARAGRAPH),
                ),
                startLocator = BookLocator(0, 1, 0),
                endLocator = BookLocator(0, 2, 40),
            ),
            ReflowPage(
                pageIndex = 1,
                slices = listOf(
                    PageElementSlice(blockIndex = 2, startOffset = 40, endOffset = 90, text = "b".repeat(50), kind = PageSliceKind.PARAGRAPH),
                    PageElementSlice(blockIndex = 4, startOffset = 0, endOffset = 30, text = "c".repeat(30), kind = PageSliceKind.PARAGRAPH),
                ),
                startLocator = BookLocator(0, 2, 40),
                endLocator = BookLocator(0, 4, 30),
            ),
            ReflowPage(
                pageIndex = 2,
                slices = listOf(
                    PageElementSlice(blockIndex = 5, startOffset = 0, endOffset = 0, text = "", kind = PageSliceKind.IMAGE, imageId = "img1"),
                    PageElementSlice(blockIndex = 6, startOffset = 0, endOffset = 20, text = "d".repeat(20), kind = PageSliceKind.PARAGRAPH),
                ),
                startLocator = BookLocator(0, 5, 0),
                endLocator = BookLocator(0, 6, 20),
            ),
        )
        val book = PaginatedBook(config = config, pages = pages)

        // Before first block falls back to page 0
        assertThat(book.pageForLocator(BookLocator(0, 0, 0))).isEqualTo(0)
        // Split paragraph across pages 0 and 1
        assertThat(book.pageForLocator(BookLocator(0, 2, 0))).isEqualTo(0)
        assertThat(book.pageForLocator(BookLocator(0, 2, 39))).isEqualTo(0)
        assertThat(book.pageForLocator(BookLocator(0, 2, 40))).isEqualTo(1)
        assertThat(book.pageForLocator(BookLocator(0, 2, 89))).isEqualTo(1)
        // Missing skipped block 3 between block 2 and block 4 resolves to page 1
        assertThat(book.pageForLocator(BookLocator(0, 3, 0))).isEqualTo(1)
        // Zero-length image slice on page 2
        assertThat(book.pageForLocator(BookLocator(0, 5, 0))).isEqualTo(2)
        // Past last block resolves to last page
        assertThat(book.pageForLocator(BookLocator(0, 99, 0))).isEqualTo(2)
    }

    @Test
    fun `pageForLocator handles synthetic pages with default start locators via fallback`() {
        val config = PaginationConfig(viewportWidthPx = 1080, viewportHeightPx = 1920)
        val pages = listOf(
            ReflowPage(
                pageIndex = 0,
                slices = listOf(
                    PageElementSlice(blockIndex = 0, startOffset = 0, endOffset = 10, text = "0123456789", kind = PageSliceKind.PARAGRAPH),
                ),
                startLocator = BookLocator(),
                endLocator = BookLocator(),
            ),
            ReflowPage(
                pageIndex = 1,
                slices = listOf(
                    PageElementSlice(blockIndex = 1, startOffset = 0, endOffset = 10, text = "abcdefghij", kind = PageSliceKind.PARAGRAPH),
                ),
                startLocator = BookLocator(),
                endLocator = BookLocator(),
            ),
            ReflowPage(
                pageIndex = 2,
                slices = listOf(
                    PageElementSlice(blockIndex = 2, startOffset = 0, endOffset = 10, text = "klmnopqrst", kind = PageSliceKind.PARAGRAPH),
                ),
                startLocator = BookLocator(),
                endLocator = BookLocator(),
            ),
        )
        val book = PaginatedBook(config = config, pages = pages)

        assertThat(book.pageForLocator(BookLocator(0, 0, 5))).isEqualTo(0)
        assertThat(book.pageForLocator(BookLocator(0, 1, 5))).isEqualTo(1)
        assertThat(book.pageForLocator(BookLocator(0, 2, 5))).isEqualTo(2)
    }
}

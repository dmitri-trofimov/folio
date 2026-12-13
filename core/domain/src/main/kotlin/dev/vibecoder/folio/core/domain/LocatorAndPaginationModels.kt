package dev.vibecoder.folio.core.domain

import kotlinx.serialization.Serializable

@Serializable
data class BookLocator(
    val bodyIndex: Int = 0,
    val blockIndex: Int = 0,
    val charOffset: Int = 0,
) : Comparable<BookLocator> {
    override fun compareTo(other: BookLocator): Int {
        if (bodyIndex != other.bodyIndex) return bodyIndex.compareTo(other.bodyIndex)
        if (blockIndex != other.blockIndex) return blockIndex.compareTo(other.blockIndex)
        return charOffset.compareTo(other.charOffset)
    }

    fun encodeTargetId(): String = "$bodyIndex:$blockIndex:$charOffset"

    companion object {
        fun decodeTargetId(raw: String?): BookLocator? {
            if (raw.isNullOrBlank()) return null
            val parts = raw.trim().split(':')
            if (parts.size != 3) return null
            val body = parts[0].toIntOrNull() ?: return null
            val block = parts[1].toIntOrNull() ?: return null
            val off = parts[2].toIntOrNull() ?: return null
            if (body < 0 || block < 0 || off < 0) return null
            return BookLocator(body, block, off)
        }
    }
}

@Serializable
data class BookSelectionRange(
    val start: BookLocator,
    val end: BookLocator,
    val selectedText: String,
)

@Serializable
data class PaginationConfig(
    val viewportWidthPx: Int,
    val viewportHeightPx: Int,
    val density: Float = 2.625f,
    val fontScale: Float = 1.0f,
    val fontFamily: String = "PT Serif",
    val fontSizeSp: Int = 20,
    val lineSpacingMultiplier: Float = 1.3f,
    val sideMarginDp: Int = 20,
    val justified: Boolean = true,
    val hyphenation: Boolean = true,
    val twoColumns: Boolean = false,
    val usePublisherTypography: Boolean = true,
    val lang: String = "en",
) {
    fun configHash(): String = buildString {
        append("v5|")
        append(viewportWidthPx).append('x').append(viewportHeightPx)
        append('@').append((density * 100).toInt())
        append('s').append((fontScale * 100).toInt())
        append('|').append(fontFamily)
        append('|').append(fontSizeSp)
        append('|').append((lineSpacingMultiplier * 100).toInt())
        append('|').append(sideMarginDp)
        append('|').append(if (justified) 1 else 0)
        append('|').append(if (hyphenation) 1 else 0)
        append('|').append(if (twoColumns) 2 else 1)
        append('|').append(if (usePublisherTypography) 1 else 0)
        append('|').append(lang.lowercase())
    }
}

@Serializable
enum class PageSliceKind {
    SECTION_TITLE,
    SUBTITLE,
    PARAGRAPH,
    CODE_LINE,
    EPIGRAPH,
    EPIGRAPH_AUTHOR,
    POEM,
    QUOTE,
    CALLOUT_KICKER,
    CALLOUT_BODY,
    FORMULA,
    LIST,
    TABLE,
    IMAGE,
    EMPTY_LINE,
}

@Serializable
data class PageElementSlice(
    val bodyIndex: Int = 0,
    val blockIndex: Int,
    val startOffset: Int,
    val endOffset: Int,
    val text: String,
    val spans: List<InlineSpan> = emptyList(),
    val kind: PageSliceKind,
    val depth: Int = 0,
    val indentFirstLine: Boolean = false,
    val isBulletItem: Boolean = false,
    val inCite: Boolean = false,
    val isContinuation: Boolean = false,
    val continuesOnNextPage: Boolean = false,
    val endsWithAutoHyphen: Boolean = false,
    val startsParagraph: Boolean = !isContinuation,
    val isContainerStart: Boolean = true,
    val isContainerEnd: Boolean = true,
    val listMarker: String? = null,
    val listMarkerPrefixLen: Int = 0,
    val listMarkerSlotPx: Int = 0,
    val listOrdered: Boolean = false,
    val columnIndex: Int = 0,
    val yTopPx: Int = 0,
    val heightPx: Int = 0,
    val topGapPx: Int = 0,
    val bottomGapPx: Int = 0,
    val boxTopPadPx: Int = 0,
    val boxBottomPadPx: Int = 0,
    val imageId: String? = null,
    val imageCaption: String? = null,
    val imageHeightPx: Int = 0,
    val tableRows: List<TableRow> = emptyList(),
    val overrideFontFamily: String? = null,
    val overrideAlign: BlockTextAlignment = BlockTextAlignment.DEFAULT,
    val overrideFontScale: Float? = null,
    val overrideLineHeightMultiplier: Float? = null,
    val overrideFirstLineIndentEm: Float? = null,
)

@Serializable
data class ReflowPage(
    val pageIndex: Int,
    val slices: List<PageElementSlice>,
    val startLocator: BookLocator,
    val endLocator: BookLocator,
    val chapterTitle: String? = null,
    val pagesLeftInChapter: Int = 0,
) {
    fun joinedText(): String = slices.joinToString("") { it.text }
}

@Serializable
data class PaginatedBook(
    val config: PaginationConfig,
    val pages: List<ReflowPage>,
    val tocPageNumbers: Map<Int, Int> = emptyMap(),
) {
    val totalPages: Int get() = pages.size.coerceAtLeast(1)

    fun pageForLocator(locator: BookLocator): Int {
        if (pages.isEmpty()) return 0

        fun pageContainsLocator(page: ReflowPage): Boolean {
            for (i in page.slices.indices) {
                val slice = page.slices[i]
                if (slice.bodyIndex == locator.bodyIndex && slice.blockIndex == locator.blockIndex) {
                    val sliceLen = slice.endOffset - slice.startOffset
                    if (sliceLen == 0 && locator.charOffset == slice.startOffset) {
                        return true
                    }
                    if (locator.charOffset >= slice.startOffset && locator.charOffset < slice.endOffset) {
                        return true
                    }
                }
            }
            return false
        }

        // Fast O(log P) binary search for monotonic ReflowPaginator pages
        var lo = 0
        var hi = pages.lastIndex
        var cand = 0
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (pages[mid].startLocator <= locator) {
                cand = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }

        if (pageContainsLocator(pages[cand])) return pages[cand].pageIndex
        if (cand > 0 && pageContainsLocator(pages[cand - 1])) return pages[cand - 1].pageIndex
        if (cand + 1 < pages.size && pageContainsLocator(pages[cand + 1])) return pages[cand + 1].pageIndex

        // If surrounding pages are strictly monotonic and bounded around `locator`, no other page can match
        val prevStrictlyBefore = cand == 0 || (
            pages[cand - 1].startLocator < pages[cand].startLocator &&
                pages[cand - 1].endLocator < locator
            )
        val nextStrictlyAfter = cand + 1 >= pages.size || pages[cand + 1].startLocator > locator
        if (prevStrictlyBefore && nextStrictlyAfter && pages[cand].startLocator <= locator) {
            return pages[cand].pageIndex
        }

        // Safe linear fallback for synthetic/non-monotonic page lists
        for (page in pages) {
            if (pageContainsLocator(page)) return page.pageIndex
        }
        var best = 0
        for (page in pages) {
            if (page.startLocator <= locator) {
                best = page.pageIndex
            } else {
                break
            }
        }
        return best
    }

    fun reconstructBlockTexts(): Map<Int, String> {
        val builders = linkedMapOf<Int, StringBuilder>()
        for (page in pages) {
            for (slice in page.slices) {
                builders.getOrPut(slice.blockIndex) { StringBuilder() }.append(slice.text)
            }
        }
        return builders.mapValues { it.value.toString() }
    }
}

@Serializable
data class CachedReaderPageData(
    val bookId: String,
    val bookTitle: String,
    val bookLang: String = "en",
    val bookFormat: BookFormat = BookFormat.FB2,
    val bookCoverTitleBlockIndex: Int = -1,
    val paginationConfig: PaginationConfig,
    val statusBarTopPx: Int = 0,
    val anchorLocator: BookLocator = BookLocator(),
    val currentPageIndex: Int = 0,
    val totalPages: Int = 1,
    val currentPage: ReflowPage,
    val prevPage: ReflowPage? = null,
    val nextPage: ReflowPage? = null,
    val referencedAssets: Map<String, String> = emptyMap(),
    val publisherFonts: List<PublisherFontFace> = emptyList(),
)

@Serializable
data class InstantStartupSnapshot(
    val lastScreenWasReader: Boolean = false,
    val activeBookId: String? = null,
    val appThemeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val readerSettings: ReaderSettings = ReaderSettings(),
    val pageData: CachedReaderPageData? = null,
)

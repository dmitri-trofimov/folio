package dev.vibecoder.folio.core.parser.pagination

import com.google.common.truth.Truth.assertThat
import dev.vibecoder.folio.core.domain.BlockNode
import dev.vibecoder.folio.core.domain.BookBody
import dev.vibecoder.folio.core.domain.BookDocument
import dev.vibecoder.folio.core.domain.BookFormat
import dev.vibecoder.folio.core.domain.BookMetadata
import dev.vibecoder.folio.core.domain.PageSliceKind
import dev.vibecoder.folio.core.domain.PaginationConfig
import dev.vibecoder.folio.core.domain.StyledText
import kotlin.math.ceil
import kotlin.math.roundToInt
import org.junit.Test

class ReflowPaginatorTest {

    private val cfg = PaginationConfig(
        viewportWidthPx = 1080,
        viewportHeightPx = 2150,
        density = 2.625f,
        fontScale = 1.0f,
        fontSizeSp = 20,
        sideMarginDp = 20,
        lang = "ru",
    )

    @Test
    fun `standalone EPUB cover on page 1 expands to ~90-94 percent of viewport instead of 320dp cap`() {
        val doc = BookDocument(
            metadata = BookMetadata(
                format = BookFormat.EPUB,
                title = "Инженерия в эпоху агентов",
                lang = "ru",
                hasCover = true,
                coverAssetId = "epub_cover_0",
            ),
            bodies = listOf(
                BookBody(
                    name = null,
                    blocks = listOf(
                        BlockNode.ImageBlock(
                            imageId = "epub_cover_0",
                            caption = null,
                            pageBreakBefore = false,
                        ),
                        BlockNode.SectionTitleBlock(
                            sectionId = "ch1",
                            depth = 0,
                            content = StyledText("Глава 1. Новая экономика кода"),
                            pageBreakBefore = true,
                        ),
                        BlockNode.ParagraphBlock(
                            content = StyledText("Первый абзац первой главы начинается со второй страницы."),
                        ),
                    ),
                ),
            ),
            toc = emptyList(),
            extractedAssets = mapOf("epub_cover_0" to "/fake/cover_tall.png"),
        )

        val paginator = ReflowPaginator(
            imageDimensionResolver = { path ->
                if (path.endsWith("cover_tall.png")) 1000 to 2150 else null
            },
        ) { ProportionalLineMeasurer }

        val paginated = paginator.paginate(doc, cfg)

        // Page 1 (index 0) contains strictly the standalone cover slice with zero vertical gaps
        assertThat(paginated.pages.size).isAtLeast(2)
        val coverPage = paginated.pages[0]
        assertThat(coverPage.slices).hasSize(1)
        val coverSlice = coverPage.slices.single()
        assertThat(coverSlice.kind).isEqualTo(PageSliceKind.IMAGE)
        assertThat(coverSlice.topGapPx).isEqualTo(0)
        assertThat(coverSlice.bottomGapPx).isEqualTo(0)
        assertThat(coverSlice.yTopPx).isEqualTo(0)

        val oldInlineCapPx = (320f * cfg.density).roundToInt() // 840px
        val bottomSafetyPx = (14f * cfg.density).roundToInt()
        val columnHeightPx = cfg.viewportHeightPx - bottomSafetyPx
        val expectedStandaloneCapPx = (columnHeightPx * 0.94f).roundToInt()

        assertThat(coverSlice.imageHeightPx).isGreaterThan(oldInlineCapPx)
        assertThat(coverSlice.imageHeightPx).isEqualTo(expectedStandaloneCapPx)
        val viewportRatio = coverSlice.imageHeightPx.toFloat() / cfg.viewportHeightPx.toFloat()
        assertThat(viewportRatio).isAtLeast(0.90f)
        assertThat(viewportRatio).isAtMost(0.94f)

        // Chapter 1 starts cleanly on Page 2 (index 1)
        assertThat(paginated.pages[1].slices.first().text).isEqualTo("Глава 1. Новая экономика кода")
    }

    @Test
    fun `standard 2x3 portrait cover and page-break-isolated mid-book plate preserve proportions without 320dp cap`() {
        val doc = BookDocument(
            metadata = BookMetadata(
                format = BookFormat.EPUB,
                title = "Книга с иллюстрациями-вклейками",
                lang = "ru",
                hasCover = true,
                coverAssetId = "cover_2x3",
            ),
            bodies = listOf(
                BookBody(
                    name = null,
                    blocks = listOf(
                        BlockNode.ParagraphBlock(StyledText("Фронтисписный текст перед обложкой.")),
                        BlockNode.ImageBlock(imageId = "cover_2x3"),
                        BlockNode.ParagraphBlock(StyledText("Текст главы сразу после обложки без явного pageBreakBefore.")),
                        BlockNode.ImageBlock(imageId = "plate_map", pageBreakBefore = true),
                        BlockNode.ParagraphBlock(
                            content = StyledText("Следующая глава после полностраничной карты."),
                            pageBreakBefore = true,
                        ),
                    ),
                ),
            ),
            toc = emptyList(),
            extractedAssets = mapOf(
                "cover_2x3" to "/fake/cover_1200x1800.jpg",
                "plate_map" to "/fake/plate_1080x2200.png",
            ),
        )

        val paginator = ReflowPaginator(
            imageDimensionResolver = { path ->
                when {
                    path.endsWith("cover_1200x1800.jpg") -> 1200 to 1800
                    path.endsWith("plate_1080x2200.png") -> 1080 to 2200
                    else -> null
                }
            },
        ) { ProportionalLineMeasurer }

        val paginated = paginator.paginate(doc, cfg)
        val sideMarginPx = (cfg.sideMarginDp * cfg.density).roundToInt()
        val columnWidthPx = cfg.viewportWidthPx - sideMarginPx * 2
        val expected2x3HeightPx = ceil(columnWidthPx * 1800f / 1200f).roundToInt()

        // Block 0 text is on page 0; coverAssetId block 1 advances to dedicated page 1; block 2 text lands on page 2;
        // page-break-isolated plate block 3 lands on dedicated page 3; block 4 text lands on page 4.
        assertThat(paginated.pages).hasSize(5)
        val coverSlice = paginated.pages[1].slices.single()
        assertThat(coverSlice.imageId).isEqualTo("cover_2x3")
        assertThat(coverSlice.imageHeightPx).isEqualTo(expected2x3HeightPx)
        assertThat(coverSlice.imageHeightPx).isGreaterThan((320f * cfg.density).roundToInt())

        val plateSlice = paginated.pages[3].slices.single()
        assertThat(plateSlice.imageId).isEqualTo("plate_map")
        assertThat(plateSlice.topGapPx).isEqualTo(0)
        assertThat(plateSlice.bottomGapPx).isEqualTo(0)
        val plateRatio = plateSlice.imageHeightPx.toFloat() / cfg.viewportHeightPx.toFloat()
        assertThat(plateRatio).isAtLeast(0.90f)
        assertThat(plateRatio).isAtMost(0.94f)
    }

    @Test
    fun `inline diagram inside chapter between paragraphs retains min(44 percent columnHeight, 320dp) cap`() {
        val doc = BookDocument(
            metadata = BookMetadata(
                format = BookFormat.EPUB,
                title = "Глава со строчной схемой",
                lang = "ru",
                hasCover = true,
                coverAssetId = "epub_cover_0",
            ),
            bodies = listOf(
                BookBody(
                    name = null,
                    blocks = listOf(
                        BlockNode.SectionTitleBlock(
                            sectionId = "ch1",
                            depth = 0,
                            content = StyledText("Глава 1"),
                            pageBreakBefore = true,
                        ),
                        BlockNode.ParagraphBlock(StyledText("Вводный абзац перед строчной архитектурной схемой.")),
                        BlockNode.ImageBlock(
                            imageId = "inline_diagram_1",
                            caption = "Рис. 1. Контур обратной связи агента",
                            pageBreakBefore = false,
                        ),
                        BlockNode.ParagraphBlock(StyledText("Продолжение текста сразу под схемой на той же странице.")),
                    ),
                ),
            ),
            toc = emptyList(),
            extractedAssets = mapOf("inline_diagram_1" to "/fake/tall_inline_diagram.png"),
        )

        val paginator = ReflowPaginator(
            imageDimensionResolver = { path ->
                // Tall portrait diagram that would exceed 320dp if uncapped
                if (path.endsWith("tall_inline_diagram.png")) 1000 to 1800 else null
            },
        ) { ProportionalLineMeasurer }

        val paginated = paginator.paginate(doc, cfg)
        val firstPageSlices = paginated.pages.first().slices

        // Inline diagram shares page 0 with surrounding heading and paragraphs
        assertThat(firstPageSlices.map { it.kind }).containsExactly(
            PageSliceKind.SECTION_TITLE,
            PageSliceKind.PARAGRAPH,
            PageSliceKind.IMAGE,
            PageSliceKind.PARAGRAPH,
        ).inOrder()

        val bottomSafetyPx = (14f * cfg.density).roundToInt()
        val columnHeightPx = cfg.viewportHeightPx - bottomSafetyPx
        val expectedInlineCapPx = minOf(
            (columnHeightPx * 0.44f).roundToInt(),
            (320f * cfg.density).roundToInt(),
        )

        val diagramSlice = firstPageSlices.single { it.kind == PageSliceKind.IMAGE }
        assertThat(diagramSlice.imageHeightPx).isEqualTo(expectedInlineCapPx)
        assertThat(diagramSlice.bottomGapPx).isGreaterThan(0)

        // Verify 44% columnHeightPx cap also governs when columnHeightPx * 0.44f < 320dp (e.g. compact landscape)
        val compactLandscapeCfg = cfg.copy(viewportWidthPx = 1920, viewportHeightPx = 1080)
        val compactBottomSafetyPx = (14f * compactLandscapeCfg.density).roundToInt()
        val compactColumnHeightPx = compactLandscapeCfg.viewportHeightPx - compactBottomSafetyPx
        val expectedCompactCapPx = minOf(
            (compactColumnHeightPx * 0.44f).roundToInt(),
            (320f * compactLandscapeCfg.density).roundToInt(),
        )
        assertThat(expectedCompactCapPx).isLessThan((320f * compactLandscapeCfg.density).roundToInt())

        val compactPaginated = paginator.paginate(doc, compactLandscapeCfg)
        val compactDiagramSlice = compactPaginated.pages.flatMap { it.slices }.single { it.kind == PageSliceKind.IMAGE }
        assertThat(compactDiagramSlice.imageHeightPx).isEqualTo(expectedCompactCapPx)
    }
}

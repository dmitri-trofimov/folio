package dev.vibecoder.folio.core.parser

import com.google.common.truth.Truth.assertThat
import dev.vibecoder.folio.core.domain.AppThemeMode
import dev.vibecoder.folio.core.domain.BookDocument
import dev.vibecoder.folio.core.domain.BookParseResult
import dev.vibecoder.folio.core.domain.CachedReaderPageData
import dev.vibecoder.folio.core.domain.InstantStartupSnapshot
import dev.vibecoder.folio.core.domain.PageAnimationMode
import dev.vibecoder.folio.core.domain.PageTurnMode
import dev.vibecoder.folio.core.domain.PaginationConfig
import dev.vibecoder.folio.core.domain.ReaderSettings
import dev.vibecoder.folio.core.domain.ReaderThemePreset
import dev.vibecoder.folio.core.domain.ScreenOrientationMode
import dev.vibecoder.folio.core.parser.pagination.ProportionalLineMeasurer
import dev.vibecoder.folio.core.parser.pagination.ReflowPaginator
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.zip.GZIPOutputStream
import kotlinx.serialization.json.Json
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FastBinaryCodecTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val engine = BookParserEngine()
    private val paginator = ReflowPaginator { ProportionalLineMeasurer }

    private fun loadFixture(name: String): BookDocument {
        val bytes = javaClass.classLoader!!.getResourceAsStream("corpus/$name")!!.use { it.readBytes() }
        return (engine.parseBytes(bytes) as BookParseResult.Success).document
    }

    @Test
    fun `book document binary round-trip is lossless across rich FB2, FB3, and EPUB fixtures`() {
        for (fixture in listOf(
            "01_clean_utf8_rich.fb2",
            "02_win1251_cyrillic.fb2",
            "06_standard_opc.fb3",
            "07_relative_rels_ru.fb3",
            "09_classic_epub2_ncx.epub",
            "10_rich_epub3_typography_ru.epub",
        )) {
            val original = loadFixture(fixture)
            val file = File(tempFolder.root, "$fixture.dom.bin")

            FastBinaryCodec.writeBookDocument(file, original)
            val restored = FastBinaryCodec.readBookDocument(file)

            assertThat(restored).isEqualTo(original)
        }
    }

    @Test
    fun `paginated book binary round-trip is lossless including EPUB publisher typography overrides`() {
        val doc = loadFixture("10_rich_epub3_typography_ru.epub")
        val cfg = PaginationConfig(
            viewportWidthPx = 1080,
            viewportHeightPx = 2180,
            density = 3.0f,
            fontScale = 1.15f,
            fontFamily = "Merriweather",
            fontSizeSp = 22,
            lineSpacingMultiplier = 1.4f,
            sideMarginDp = 24,
            justified = true,
            hyphenation = true,
            twoColumns = false,
            usePublisherTypography = true,
            lang = doc.metadata.lang,
        )
        val original = paginator.paginate(doc, cfg).let { book ->
            val updatedPages = book.pages.mapIndexed { idx, p ->
                if (idx == 0 && p.slices.isNotEmpty()) {
                    p.copy(
                        slices = listOf(
                            p.slices.first().copy(
                                endsWithAutoHyphen = true,
                                boxTopPadPx = 21,
                                boxBottomPadPx = 16,
                                imageHeightPx = 662,
                            ),
                        ) + p.slices.drop(1),
                    )
                } else {
                    p
                }
            }
            book.copy(pages = updatedPages)
        }
        val file = File(tempFolder.root, "paginated.pbin")

        FastBinaryCodec.writePaginatedBook(file, original)
        val restored = FastBinaryCodec.readPaginatedBook(file)

        assertThat(restored).isEqualTo(original)
        val firstRestored = restored!!.pages.first().slices.first()
        assertThat(firstRestored.endsWithAutoHyphen).isTrue()
        assertThat(firstRestored.boxTopPadPx).isEqualTo(21)
        assertThat(firstRestored.boxBottomPadPx).isEqualTo(16)
        assertThat(firstRestored.imageHeightPx).isEqualTo(662)
    }

    @Test
    fun `instant startup snapshot binary round-trip preserves all settings and neighbor pages`() {
        val doc = loadFixture("10_rich_epub3_typography_ru.epub")
        val cfg = PaginationConfig(
            viewportWidthPx = 1080,
            viewportHeightPx = 2200,
            fontSizeSp = 20,
            usePublisherTypography = false,
            lang = "ru",
        )
        val paginated = paginator.paginate(doc, cfg)
        val pageIdx = (paginated.pages.size / 2).coerceIn(0, paginated.pages.lastIndex)

        val snapshot = InstantStartupSnapshot(
            lastScreenWasReader = true,
            activeBookId = "book-uuid-123",
            appThemeMode = AppThemeMode.DARK,
            readerSettings = ReaderSettings(
                theme = ReaderThemePreset.CUSTOM,
                customBgIndex = 3,
                customFontColorIndex = 2,
                fontFamily = "EB Garamond",
                fontSizeSp = 24,
                lineSpacingMultiplier = 1.45f,
                sideMarginDp = 28,
                justified = false,
                hyphenation = true,
                twoColumns = true,
                usePublisherTypography = false,
                verticalScroll = false,
                orientation = ScreenOrientationMode.PORTRAIT,
                pageTurnMode = PageTurnMode.TAP_ONLY,
                pageAnimation = PageAnimationMode.CURL,
                invertTapZones = true,
                volumeKeyPaging = false,
                brightnessGesture = true,
                keepScreenOn = true,
                useSystemBrightness = false,
                customBrightness = 0.42f,
                showStatusBar = false,
                showBookTitle = true,
                showProgressBar = false,
            ),
            pageData = CachedReaderPageData(
                bookId = "book-uuid-123",
                bookTitle = doc.metadata.title,
                bookLang = doc.metadata.lang,
                bookCoverTitleBlockIndex = 0,
                paginationConfig = cfg,
                statusBarTopPx = 96,
                anchorLocator = paginated.pages[pageIdx].startLocator,
                currentPageIndex = pageIdx,
                totalPages = paginated.totalPages,
                currentPage = paginated.pages[pageIdx],
                prevPage = paginated.pages.getOrNull(pageIdx - 1),
                nextPage = paginated.pages.getOrNull(pageIdx + 1),
                referencedAssets = mapOf("cover.png" to "/data/user/0/dev.vibecoder.folio/files/books/1/images/cover.png"),
            ),
        )

        val file = File(tempFolder.root, "snapshot.sbin")
        FastBinaryCodec.writeInstantSnapshot(file, snapshot)
        val restored = FastBinaryCodec.readInstantSnapshot(file)

        assertThat(restored).isEqualTo(snapshot)
    }

    @Test
    fun `DomBinaryCache transparently reads legacy GZIP JSON cache and upgrades it to fast binary`() {
        val original = loadFixture("02_win1251_cyrillic.fb2")
        val file = File(tempFolder.root, "v3_legacy.bin")
        val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = false
        }
        val payload = json.encodeToString(BookDocument.serializer(), original)
        GZIPOutputStream(file.outputStream().buffered()).bufferedWriter(StandardCharsets.UTF_8).use {
            it.write(payload)
        }

        val restored = DomBinaryCache.read(file)
        assertThat(restored).isEqualTo(original)

        // File should now be upgraded to fast binary and readable directly by FastBinaryCodec
        val upgraded = FastBinaryCodec.readBookDocument(file)
        assertThat(upgraded).isEqualTo(original)
    }

    @Test
    fun `corrupt or truncated cache files return null without throwing`() {
        val badFile = File(tempFolder.root, "corrupt.bin")
        badFile.writeBytes(byteArrayOf(0x46, 0x4C, 0x50, 0x47, 0x00, 0x00, 0x00, 0x01, 0x7F))

        assertThat(FastBinaryCodec.readPaginatedBook(badFile)).isNull()
        assertThat(FastBinaryCodec.readBookDocument(badFile)).isNull()
        assertThat(FastBinaryCodec.readInstantSnapshot(badFile)).isNull()
    }
}

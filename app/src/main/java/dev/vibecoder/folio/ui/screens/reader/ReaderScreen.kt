package dev.vibecoder.folio.ui.screens.reader

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.graphics.Typeface
import android.os.Build
import android.provider.Settings
import android.view.KeyEvent
import android.view.ViewTreeObserver
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.vibecoder.folio.R
import dev.vibecoder.folio.core.domain.AuthorInfo
import dev.vibecoder.folio.core.domain.BlockNode
import dev.vibecoder.folio.core.domain.BlockTextAlignment
import dev.vibecoder.folio.core.domain.BookBody
import dev.vibecoder.folio.core.domain.BookDocument
import dev.vibecoder.folio.core.domain.BookFormat
import dev.vibecoder.folio.core.domain.BookLocator
import dev.vibecoder.folio.core.domain.BookMetadata
import dev.vibecoder.folio.core.domain.BookmarkItem
import dev.vibecoder.folio.core.domain.CachedReaderPageData
import dev.vibecoder.folio.core.domain.CalloutMetrics
import dev.vibecoder.folio.core.domain.CodeBlockMetrics
import dev.vibecoder.folio.core.domain.CodeSyntaxPaletteArgb
import dev.vibecoder.folio.core.domain.DashSpacePair
import dev.vibecoder.folio.core.domain.EpigraphMetrics
import dev.vibecoder.folio.core.domain.FootnoteBody
import dev.vibecoder.folio.core.domain.FormulaMetrics
import dev.vibecoder.folio.core.domain.InlineSpan
import dev.vibecoder.folio.core.domain.ListHangingMetrics
import dev.vibecoder.folio.core.domain.PageAnimationMode
import dev.vibecoder.folio.core.domain.PageElementSlice
import dev.vibecoder.folio.core.domain.PageSliceKind
import dev.vibecoder.folio.core.domain.PageTurnMode
import dev.vibecoder.folio.core.domain.PaginatedBook
import dev.vibecoder.folio.core.domain.PaginationConfig
import dev.vibecoder.folio.core.domain.QuoteCalloutMetrics
import dev.vibecoder.folio.core.domain.QuoteNoteItem
import dev.vibecoder.folio.core.domain.ReaderSettings
import dev.vibecoder.folio.core.domain.ReaderTypography
import dev.vibecoder.folio.core.domain.ReflowPage
import dev.vibecoder.folio.core.domain.ScreenOrientationMode
import dev.vibecoder.folio.core.domain.SpanStyleType
import dev.vibecoder.folio.core.domain.StyledText
import dev.vibecoder.folio.core.domain.TocEntry
import dev.vibecoder.folio.core.domain.isStandalonePageImageBlock
import dev.vibecoder.folio.core.parser.InBookSearchEngine
import dev.vibecoder.folio.core.parser.pagination.FolioRenderedTextLayout
import dev.vibecoder.folio.core.parser.pagination.FolioTextLayoutEngine
import dev.vibecoder.folio.core.parser.pagination.HighlightRange
import dev.vibecoder.folio.core.parser.pagination.ReflowPaginator
import dev.vibecoder.folio.core.parser.pagination.SmartAndroidLineMeasurer
import dev.vibecoder.folio.ui.components.OfflineBitmapCache
import dev.vibecoder.folio.ui.components.rememberOfflineBitmap
import dev.vibecoder.folio.ui.navigation.ReaderListsTab
import dev.vibecoder.folio.ui.theme.FolioAppTheme
import dev.vibecoder.folio.ui.theme.FolioTheme
import dev.vibecoder.folio.ui.theme.ReaderFontRegistry
import dev.vibecoder.folio.ui.theme.ReaderPalette
import dev.vibecoder.folio.ui.theme.ReaderPalettes
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield

private data class SelectionRequest(
    val blockIndex: Int,
    val fullBlockText: String,
    val initialStart: Int,
    val initialEnd: Int,
    val existingQuote: QuoteNoteItem? = null,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ReaderScreen(
    bookId: String,
    document: BookDocument?,
    contentRevision: Int = 0,
    instantPageData: CachedReaderPageData? = null,
    initialLocator: BookLocator,
    initialListsTab: ReaderListsTab?,
    settings: ReaderSettings,
    isEinkMode: Boolean,
    bookmarks: List<BookmarkItem>,
    quotes: List<QuoteNoteItem>,
    fontRegistry: ReaderFontRegistry?,
    getPaginatedInMemory: (configHash: String) -> PaginatedBook? = { null },
    loadCachedPagination: suspend (configHash: String) -> PaginatedBook? = { null },
    saveCachedPagination: (PaginatedBook) -> Unit = {},
    onSaveInstantSnapshot: (CachedReaderPageData) -> Unit = {},
    onBack: () -> Unit,
    onSavePosition: (locator: BookLocator, progress: Float, currentPage: Int, totalPages: Int, chapterTitle: String?) -> Unit,
    onLogSession: (startedAt: Long, durationSec: Long, charsRead: Int) -> Unit,
    onUpdateSettings: ((ReaderSettings) -> ReaderSettings) -> Unit,
    onResetSettings: () -> Unit,
    onImportCustomFont: () -> Unit,
    onToggleBookmark: (existingId: String?, defaultTitle: String, chapterTitle: String?, snippet: String, locator: BookLocator, progress: Float) -> Unit,
    onRenameBookmark: (BookmarkItem, String) -> Unit,
    onDeleteBookmark: (BookmarkItem) -> Unit,
    onAddQuote: (chapterTitle: String?, selectedText: String, noteText: String?, colorHex: Long, startLoc: BookLocator, endLoc: BookLocator, progress: Float) -> Unit,
    onUpdateQuote: (quoteId: String, noteText: String?, colorHex: Long) -> Unit,
    onDeleteQuote: (QuoteNoteItem) -> Unit,
    onExportQuotes: (markdown: Boolean) -> Unit,
) {
    val palette = ReaderPalettes.resolve(settings, isEink = isEinkMode)
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }

    val latestAnchorLocatorRef = remember(bookId) { arrayOf(initialLocator) }
    var verticalAnchorLocator by remember(bookId) { mutableStateOf(initialLocator) }
    var anchorSyncToken by remember(bookId) { mutableIntStateOf(0) }
    var hasUserNavigated by remember(bookId) { mutableStateOf(false) }
    LaunchedEffect(bookId, initialLocator) {
        if (!hasUserNavigated && initialLocator != latestAnchorLocatorRef[0]) {
            latestAnchorLocatorRef[0] = initialLocator
            verticalAnchorLocator = initialLocator
            anchorSyncToken++
        }
    }
    var showChrome by remember { mutableStateOf(false) }
    var showQuickSettings by remember { mutableStateOf(false) }
    var chromeResetGeneration by remember { mutableIntStateOf(0) }
    var immersiveReapplyTrigger by remember { mutableIntStateOf(0) }
    var showFullSettings by remember { mutableStateOf(false) }
    var openListsTab by remember(initialListsTab) { mutableStateOf(initialListsTab) }
    var showInBookSearch by remember { mutableStateOf(false) }
    var inBookSearchQuery by remember { mutableStateOf("") }
    var activeFootnoteId by remember(bookId) { mutableStateOf<String?>(null) }
    val activeFootnote = resolveActiveFootnote(document, activeFootnoteId)
    LaunchedEffect(document, activeFootnoteId) {
        if (document != null && activeFootnoteId != null && document.footnotes[activeFootnoteId] == null) {
            activeFootnoteId = null
        }
    }
    var activeZoomImage by remember { mutableStateOf<Pair<String, String?>?>(null) }
    var selectionRequest by remember { mutableStateOf<SelectionRequest?>(null) }
    var scrubOriginPageOneBased by remember { mutableStateOf<Int?>(null) }
    var showBrightnessHud by remember { mutableStateOf(false) }
    var liveDragBrightness by remember { mutableStateOf<Float?>(null) }
    var hudBrightness by remember { mutableFloatStateOf(settings.customBrightness) }

    val anyOverlayVisible = showChrome ||
        showQuickSettings ||
        showFullSettings ||
        openListsTab != null ||
        showInBookSearch ||
        activeFootnote != null ||
        selectionRequest != null ||
        activeZoomImage != null

    val appColors = FolioTheme.colors
    val effectiveDarkBars = if (showFullSettings) appColors.isDark else palette.isDarkCanvas

    // Apply window brightness independently so dragging brightness never retriggers orientation/insets
    LaunchedEffect(settings.useSystemBrightness, settings.customBrightness, liveDragBrightness) {
        val activity = context as? Activity ?: return@LaunchedEffect
        val lp = activity.window.attributes
        val target = liveDragBrightness ?: if (settings.useSystemBrightness) -1f else settings.customBrightness.coerceIn(0.02f, 1f)
        if (lp.screenBrightness != target) {
            lp.screenBrightness = target
            activity.window.attributes = lp
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            val current = ReaderChromeLifecycleState(
                showChrome = showChrome,
                showQuickSettings = showQuickSettings,
                chromeResetGeneration = chromeResetGeneration,
                immersiveReapplyTrigger = immersiveReapplyTrigger,
            )
            val updated = applyReaderLifecycleEvent(current, event)
            if (updated != current) {
                showChrome = updated.showChrome
                showQuickSettings = updated.showQuickSettings
                chromeResetGeneration = updated.chromeResetGeneration
                immersiveReapplyTrigger = updated.immersiveReapplyTrigger
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    DisposableEffect(view) {
        val listener = ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
            if (hasFocus) {
                immersiveReapplyTrigger++
            }
        }
        view.viewTreeObserver.addOnWindowFocusChangeListener(listener)
        onDispose {
            if (view.viewTreeObserver.isAlive) {
                view.viewTreeObserver.removeOnWindowFocusChangeListener(listener)
            }
        }
    }

    // Apply orientation independently so resuming or refocusing never re-requests orientation
    LaunchedEffect(settings.orientation) {
        val activity = context as? Activity ?: return@LaunchedEffect
        val targetOrientation = when (settings.orientation) {
            ScreenOrientationMode.AUTO -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            ScreenOrientationMode.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            ScreenOrientationMode.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
        if (activity.requestedOrientation != targetOrientation) {
            activity.requestedOrientation = targetOrientation
        }
    }

    // Apply status bar and immersive navigation bar while Reader is active, re-asserting on resume/focus
    LaunchedEffect(
        settings.showStatusBar,
        effectiveDarkBars,
        showFullSettings,
        anyOverlayVisible,
        immersiveReapplyTrigger,
    ) {
        val activity = context as? Activity ?: return@LaunchedEffect

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            @Suppress("DEPRECATION")
            activity.window.isStatusBarContrastEnforced = false
        }
        activity.window.isNavigationBarContrastEnforced = false

        val controller = WindowCompat.getInsetsController(activity.window, view)
        controller.isAppearanceLightStatusBars = !effectiveDarkBars
        controller.isAppearanceLightNavigationBars = !effectiveDarkBars
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (settings.showStatusBar || showFullSettings) {
            controller.show(WindowInsetsCompat.Type.statusBars())
        } else {
            controller.hide(WindowInsetsCompat.Type.statusBars())
        }
        if (anyOverlayVisible) {
            controller.show(WindowInsetsCompat.Type.navigationBars())
        } else {
            controller.hide(WindowInsetsCompat.Type.navigationBars())
        }
    }

    DisposableEffect(Unit) {
        val activity = context as? Activity
        val prevOrientation = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        onDispose {
            if (activity != null) {
                activity.requestedOrientation = prevOrientation
                val lp = activity.window.attributes
                lp.screenBrightness = -1f
                activity.window.attributes = lp
                WindowCompat.getInsetsController(activity.window, view).show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    // Session time tracker
    val sessionStartMs = remember(bookId) { System.currentTimeMillis() }
    DisposableEffect(bookId) {
        onDispose {
            val elapsedSec = ((System.currentTimeMillis() - sessionStartMs) / 1000L).coerceAtLeast(0L)
            onLogSession(sessionStartMs, elapsedSec, 0)
        }
    }

    LaunchedEffect(showBrightnessHud, liveDragBrightness, hudBrightness) {
        if (showBrightnessHud && liveDragBrightness == null) {
            delay(850)
            showBrightnessHud = false
        }
    }

    BackHandler {
        when {
            activeZoomImage != null -> activeZoomImage = null
            activeFootnote != null -> activeFootnoteId = null
            selectionRequest != null -> selectionRequest = null
            showFullSettings -> showFullSettings = false
            openListsTab != null -> openListsTab = null
            showInBookSearch -> showInBookSearch = false
            showQuickSettings -> showQuickSettings = false
            showChrome -> showChrome = false
            else -> onBack()
        }
    }

    val effectiveFormat = document?.metadata?.format ?: instantPageData?.bookFormat ?: BookFormat.FB2
    val activePublisherFonts = remember(document, instantPageData, settings.usePublisherTypography) {
        if (!settings.usePublisherTypography) {
            emptyList()
        } else {
            document?.publisherStyle?.fontFaces ?: instantPageData?.publisherFonts.orEmpty()
        }
    }
    val activeAssets = document?.extractedAssets ?: instantPageData?.referencedAssets.orEmpty()
    val defaultPublisherBodyFont = if (settings.usePublisherTypography) {
        document?.publisherStyle?.defaultBodyFontFamily
    } else {
        null
    }
    val composeBookFontFamily = remember(
        bookId,
        contentRevision,
        settings.fontFamily,
        defaultPublisherBodyFont,
        activePublisherFonts,
        activeAssets,
        fontRegistry,
    ) {
        fontRegistry?.resolveBookScopedComposeFontFamily(
            bookId = bookId,
            contentRevision = contentRevision,
            requestedFamily = defaultPublisherBodyFont,
            fallbackFamily = settings.fontFamily,
            publisherFonts = activePublisherFonts,
            extractedAssets = activeAssets,
        ) ?: FontFamily.Serif
    }
    val typefaceResolver: ((String, Boolean, Boolean) -> Typeface?)? = remember(
        bookId,
        contentRevision,
        settings.fontFamily,
        activePublisherFonts,
        activeAssets,
        fontRegistry,
    ) {
        fontRegistry?.createBookScopedTypefaceResolver(
            bookId = bookId,
            contentRevision = contentRevision,
            fallbackFamily = settings.fontFamily,
            publisherFonts = activePublisherFonts,
            extractedAssets = activeAssets,
        )
    }
    val availableFonts = remember(fontRegistry, settings.fontFamily) {
        fontRegistry?.availableFontFamilies() ?: dev.vibecoder.folio.core.domain.FolioCustomSwatches.bundledFontFamilies
    }
    val effectiveLang = document?.metadata?.lang ?: instantPageData?.bookLang ?: "en"
    val bookCoverTitleBlockIndex = remember(document, instantPageData) {
        document?.primaryBody?.blocks?.indexOfFirst {
            it is BlockNode.SectionTitleBlock && it.sectionId == "__book_title__"
        } ?: instantPageData?.bookCoverTitleBlockIndex ?: -1
    }

    val quotesByBlock = remember(quotes) { quotes.groupBy { it.startLocator.blockIndex } }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.pageBackground),
    ) {
        val outerWidthPx = with(density) { maxWidth.roundToPx() }.coerceAtLeast(320)
        val outerHeightPx = with(density) { maxHeight.roundToPx() }.coerceAtLeast(480)
        val rawStatusBarTopPx = WindowInsets.statusBars.getTop(density)
        var stickyStatusBarTopPx by remember(bookId) {
            val initial = when {
                rawStatusBarTopPx > 0 -> rawStatusBarTopPx
                instantPageData != null && instantPageData.statusBarTopPx > 0 -> instantPageData.statusBarTopPx
                else -> resolveFallbackStatusBarHeightPx(view)
            }
            mutableIntStateOf(initial)
        }
        if (rawStatusBarTopPx > 0 && rawStatusBarTopPx != stickyStatusBarTopPx) {
            stickyStatusBarTopPx = rawStatusBarTopPx
        }
        val statusBarTopPx = if (settings.showStatusBar) stickyStatusBarTopPx else 0
        val headerHeightPx = with(density) { (if (settings.showBookTitle) 26.dp else 8.dp).roundToPx() }
        val verticalPadPx = with(density) { 8.dp.roundToPx() }
        val footerHeightPx = if (settings.showProgressBar) with(density) { 2.dp.roundToPx() } else 0
        val innerViewportHeightPx = (outerHeightPx - statusBarTopPx - headerHeightPx - verticalPadPx - footerHeightPx).coerceAtLeast(320)

        val paginationConfig = remember(
            outerWidthPx,
            innerViewportHeightPx,
            density.density,
            density.fontScale,
            settings.fontFamily,
            settings.fontSizeSp,
            settings.lineSpacingMultiplier,
            settings.sideMarginDp,
            settings.justified,
            settings.hyphenation,
            settings.twoColumns,
            settings.usePublisherTypography,
            effectiveLang,
        ) {
            PaginationConfig(
                viewportWidthPx = outerWidthPx,
                viewportHeightPx = innerViewportHeightPx,
                density = density.density,
                fontScale = density.fontScale,
                fontFamily = settings.fontFamily,
                fontSizeSp = settings.fontSizeSp,
                lineSpacingMultiplier = settings.lineSpacingMultiplier,
                sideMarginDp = settings.sideMarginDp,
                justified = settings.justified,
                hyphenation = settings.hyphenation,
                twoColumns = settings.twoColumns && maxWidth >= 520.dp,
                usePublisherTypography = settings.usePublisherTypography,
                lang = effectiveLang,
            )
        }
        val configHash = remember(paginationConfig) { paginationConfig.configHash() }

        var paginatedBook by remember(bookId) {
            mutableStateOf<PaginatedBook?>(getPaginatedInMemory(configHash))
        }
        var paginatedRevision by remember(bookId) {
            mutableIntStateOf(if (paginatedBook != null) contentRevision else -1)
        }

        // Fast path: load cached pagination from memory or binary disk cache even while BookDocument finishes loading
        LaunchedEffect(bookId, configHash, contentRevision) {
            if (paginatedBook?.config?.configHash() == configHash && paginatedRevision == contentRevision) return@LaunchedEffect
            val cached = getPaginatedInMemory(configHash) ?: loadCachedPagination(configHash)
            if (cached != null) {
                paginatedBook = cached
                paginatedRevision = contentRevision
            }
        }

        // Full reflow fallback on cache miss (first open, changed typography/viewport, or hot-reloaded contentRevision)
        LaunchedEffect(document, configHash, contentRevision, typefaceResolver) {
            val doc = document ?: return@LaunchedEffect
            if (paginatedBook?.config?.configHash() == configHash && paginatedRevision == contentRevision) return@LaunchedEffect
            val cached = getPaginatedInMemory(configHash) ?: loadCachedPagination(configHash)
            if (cached != null) {
                paginatedBook = cached
                paginatedRevision = contentRevision
                return@LaunchedEffect
            }
            val computed = withContext(Dispatchers.Default) {
                val paginator = ReflowPaginator(
                    spToPx = { sp -> with(density) { sp.sp.toPx() } },
                    dashSpacePairResolver = { DashSpacePair.NBSP_AND_SPACE },
                ) { cfg ->
                    SmartAndroidLineMeasurer(
                        typefaceResolver = typefaceResolver,
                        fontFamily = cfg.fontFamily,
                    )
                }
                paginator.paginate(doc, paginationConfig)
            }
            saveCachedPagination(computed)
            paginatedBook = computed
            paginatedRevision = contentRevision
        }

        val activePaginated = paginatedBook
        if (document == null || activePaginated == null) {
            if (instantPageData != null) {
                var instantOffset by remember(bookId) { mutableIntStateOf(0) }
                val displayedPage = when (instantOffset) {
                    -1 -> instantPageData.prevPage ?: instantPageData.currentPage
                    1 -> instantPageData.nextPage ?: instantPageData.currentPage
                    else -> instantPageData.currentPage
                }
                val displayedIndex = (instantPageData.currentPageIndex + instantOffset)
                    .coerceIn(0, (instantPageData.totalPages - 1).coerceAtLeast(0))
                val displayedProgress = if (instantPageData.totalPages <= 1) {
                    1f
                } else {
                    (displayedIndex + 1).toFloat() / instantPageData.totalPages.toFloat()
                }

                fun turnInstantPage(delta: Int) {
                    val target = (instantOffset + delta).coerceIn(-1, 1)
                    val candidate = when (target) {
                        -1 -> instantPageData.prevPage
                        1 -> instantPageData.nextPage
                        else -> instantPageData.currentPage
                    } ?: return
                    instantOffset = target
                    hasUserNavigated = true
                    latestAnchorLocatorRef[0] = candidate.startLocator
                    verticalAnchorLocator = candidate.startLocator
                }

                Column(modifier = Modifier.fillMaxSize()) {
                    if (statusBarTopPx > 0) {
                        Spacer(Modifier.height(with(density) { statusBarTopPx.toDp() }))
                    }
                    if (settings.showBookTitle) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(26.dp)
                                .pointerInput(showChrome, showQuickSettings) {
                                    detectTapGestures {
                                        if (showQuickSettings) {
                                            showQuickSettings = false
                                        } else {
                                            showChrome = !showChrome
                                        }
                                    }
                                }
                                .padding(horizontal = settings.sideMarginDp.dp),
                        ) {
                            Text(
                                text = instantPageData.bookTitle,
                                fontSize = 12.sp,
                                color = palette.runningHeader,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = stringResource(R.string.reader_pages_left_chapter, displayedPage.pagesLeftInChapter),
                                fontSize = 12.sp,
                                color = palette.runningHeader,
                            )
                        }
                    } else {
                        Spacer(Modifier.height(8.dp))
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                            .pointerInput(settings.pageTurnMode, settings.invertTapZones, showChrome, showQuickSettings) {
                                detectTapGestures { pos ->
                                    handleCanvasZoneTap(
                                        tapX = pos.x,
                                        width = size.width.toFloat(),
                                        settings = settings,
                                        showChrome = showChrome,
                                        showQuickSettings = showQuickSettings,
                                        onDismissQuickSettings = { showQuickSettings = false },
                                        onToggleChrome = { showChrome = !showChrome },
                                        onNextPage = { turnInstantPage(+1) },
                                        onPrevPage = { turnInstantPage(-1) },
                                    )
                                }
                            }
                            .padding(horizontal = settings.sideMarginDp.dp, vertical = 4.dp),
                    ) {
                        PaginatedPageColumns(
                            page = displayedPage,
                            twoColumns = instantPageData.paginationConfig.twoColumns,
                            extractedAssets = instantPageData.referencedAssets,
                            bookLang = instantPageData.bookLang,
                            bookCoverTitleBlockIndex = instantPageData.bookCoverTitleBlockIndex,
                            palette = palette,
                            settings = settings,
                            bookFontFamily = composeBookFontFamily,
                            typefaceResolver = typefaceResolver,
                            quotesByBlock = quotesByBlock,
                            onTapFootnote = {},
                            onTapInternalLink = {},
                            onTapImage = { path, cap -> activeZoomImage = path to cap },
                            onZoneTap = { globalX, boxW ->
                                handleCanvasZoneTap(
                                    tapX = globalX,
                                    width = boxW,
                                    settings = settings,
                                    showChrome = showChrome,
                                    showQuickSettings = showQuickSettings,
                                    onDismissQuickSettings = { showQuickSettings = false },
                                    onToggleChrome = { showChrome = !showChrome },
                                    onNextPage = { turnInstantPage(+1) },
                                    onPrevPage = { turnInstantPage(-1) },
                                )
                            },
                            onLongPressSlice = { _, _ -> },
                        )
                    }

                    if (settings.showProgressBar) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp)
                                .background(palette.divider),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(displayedProgress.coerceIn(0.01f, 1f))
                                    .fillMaxHeight()
                                    .background(palette.runningHeader),
                            )
                        }
                    }
                }
            } else {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    CircularProgressIndicator(color = palette.brandOrange)
                }
            }
            return@BoxWithConstraints
        }

        val totalPages = activePaginated.totalPages
        val initialPageIdx = remember(activePaginated) {
            activePaginated.pageForLocator(latestAnchorLocatorRef[0]).coerceIn(0, totalPages - 1)
        }
        val pagerState = rememberPagerState(
            initialPage = initialPageIdx,
            pageCount = { totalPages },
        )
        val scrollListState = rememberLazyListState()
        var syncedPaginated by remember(bookId) { mutableStateOf<PaginatedBook?>(null) }
        val pendingTargetPageRef = remember(bookId) { intArrayOf(-1) }
        val tapAnimationJobRef = remember(bookId) { arrayOfNulls<Job>(1) }

        // Keep reflowed page anchored to latest locator whenever paginationConfig or initialLocator updates!
        LaunchedEffect(activePaginated, anchorSyncToken, settings.verticalScroll) {
            val anchor = latestAnchorLocatorRef[0]
            val targetIdx = activePaginated.pageForLocator(anchor).coerceIn(0, totalPages - 1)
            if (!settings.verticalScroll && pagerState.currentPage != targetIdx && !pagerState.isScrollInProgress) {
                pagerState.scrollToPage(targetIdx)
            } else if (settings.verticalScroll) {
                val targetBlock = anchor.blockIndex.coerceIn(0, (document.primaryBody.blocks.size - 1).coerceAtLeast(0))
                if (scrollListState.firstVisibleItemIndex != targetBlock && !scrollListState.isScrollInProgress) {
                    scrollListState.scrollToItem(targetBlock)
                }
            }
            syncedPaginated = activePaginated
        }

        // Persist reading position & instant startup page snapshot whenever page settles
        LaunchedEffect(pagerState, activePaginated, syncedPaginated, settings.verticalScroll, stickyStatusBarTopPx) {
            if (syncedPaginated !== activePaginated) return@LaunchedEffect
            fun publishSnapshot(pageIdx: Int, locator: BookLocator) {
                val page = activePaginated.pages.getOrNull(pageIdx) ?: return
                val prevP = activePaginated.pages.getOrNull(pageIdx - 1)
                val nextP = activePaginated.pages.getOrNull(pageIdx + 1)
                val pubFonts = document.publisherStyle?.fontFaces.orEmpty()
                val neededAssetIds = buildSet {
                    for (p in listOfNotNull(prevP, page, nextP)) {
                        for (s in p.slices) {
                            if (s.kind == PageSliceKind.IMAGE && s.imageId != null) add(s.imageId!!)
                        }
                    }
                    for (ff in pubFonts) {
                        add(ff.assetId)
                    }
                }
                val refAssets = buildMap {
                    for (id in neededAssetIds) {
                        val resolved = document.extractedAssets[id]
                            ?: document.extractedAssets.entries.firstOrNull { it.key.equals(id, true) }?.value
                        if (resolved != null) put(id, resolved)
                    }
                }
                onSaveInstantSnapshot(
                    CachedReaderPageData(
                        bookId = bookId,
                        bookTitle = document.metadata.title,
                        bookLang = document.metadata.lang,
                        bookFormat = document.metadata.format,
                        bookCoverTitleBlockIndex = bookCoverTitleBlockIndex,
                        paginationConfig = activePaginated.config,
                        statusBarTopPx = stickyStatusBarTopPx,
                        anchorLocator = locator,
                        currentPageIndex = pageIdx,
                        totalPages = totalPages,
                        currentPage = page,
                        prevPage = prevP,
                        nextPage = nextP,
                        referencedAssets = refAssets,
                        publisherFonts = pubFonts,
                    ),
                )
            }

            if (!settings.verticalScroll) {
                snapshotFlow { pagerState.settledPage }
                    .distinctUntilChanged()
                    .collect { pageIdx ->
                        val page = activePaginated.pages.getOrNull(pageIdx) ?: return@collect
                        if (pageIdx != initialPageIdx) {
                            hasUserNavigated = true
                        }
                        latestAnchorLocatorRef[0] = page.startLocator
                        val progress = if (totalPages <= 1) 1f else (pageIdx + 1).toFloat() / totalPages.toFloat()
                        onSavePosition(page.startLocator, progress, pageIdx + 1, totalPages, page.chapterTitle)
                        publishSnapshot(pageIdx, page.startLocator)
                    }
            } else {
                snapshotFlow { scrollListState.firstVisibleItemIndex }
                    .distinctUntilChanged()
                    .collect { blkIdx ->
                        val loc = BookLocator(0, blkIdx, 0)
                        latestAnchorLocatorRef[0] = loc
                        verticalAnchorLocator = loc
                        val pageIdx = activePaginated.pageForLocator(loc).coerceIn(0, totalPages - 1)
                        val progress = if (totalPages <= 1) 1f else (pageIdx + 1).toFloat() / totalPages.toFloat()
                        val ch = activePaginated.pages.getOrNull(pageIdx)?.chapterTitle
                        onSavePosition(loc, progress, pageIdx + 1, totalPages, ch)
                        publishSnapshot(pageIdx, loc)
                    }
            }
        }

        // Background pre-warming of adjacent pages' two-pass StaticLayouts & illustrations so page turns
        // hit the thread-safe LRU cache in <0.1ms with zero UI-thread layout jank.
        val sideMarginPx = with(density) { settings.sideMarginDp.dp.roundToPx() }
        val prewarmContentWidthPx = (outerWidthPx - sideMarginPx * 2).coerceAtLeast(64)
        val prewarmColumnWidthPx = if (paginationConfig.twoColumns) {
            val gutterPx = with(density) { 32.dp.roundToPx() }
            ((prewarmContentWidthPx - gutterPx) / 2).coerceAtLeast(64)
        } else {
            prewarmContentWidthPx
        }
        LaunchedEffect(
            pagerState,
            activePaginated,
            settings,
            palette,
            typefaceResolver,
            quotesByBlock,
            prewarmColumnWidthPx,
            bookCoverTitleBlockIndex,
            document.metadata.lang,
            document.extractedAssets,
        ) {
            if (settings.verticalScroll) return@LaunchedEffect
            snapshotFlow { pagerState.currentPage }
                .distinctUntilChanged()
                .collectLatest { pageIdx ->
                    withContext(Dispatchers.Default) {
                        val neighborIndices = intArrayOf(pageIdx + 1, pageIdx + 2, pageIdx - 1, pageIdx - 2)
                        for (idx in neighborIndices) {
                            val neighborPage = activePaginated.pages.getOrNull(idx) ?: continue
                            prewarmPageLayoutsAndImages(
                                page = neighborPage,
                                columnWidthPx = prewarmColumnWidthPx,
                                density = density,
                                extractedAssets = document.extractedAssets,
                                bookLang = document.metadata.lang,
                                bookCoverTitleBlockIndex = bookCoverTitleBlockIndex,
                                palette = palette,
                                settings = settings,
                                typefaceResolver = typefaceResolver,
                                quotesByBlock = quotesByBlock,
                            )
                        }
                    }
                }
        }

        fun resolveCurrentPageIndex(): Int = if (settings.verticalScroll) {
            activePaginated.pageForLocator(verticalAnchorLocator).coerceIn(0, totalPages - 1)
        } else {
            pagerState.currentPage.coerceIn(0, totalPages - 1)
        }

        val useInstantPaging = isEinkMode || settings.pageAnimation == PageAnimationMode.NONE

        fun turnPage(delta: Int) {
            val pending = pendingTargetPageRef[0]
            val basePage = if (pagerState.isScrollInProgress && pending >= 0) {
                pending
            } else {
                pagerState.targetPage
            }
            val nextIdx = (basePage + delta).coerceIn(0, totalPages - 1)
            if (nextIdx == pagerState.currentPage && !pagerState.isScrollInProgress) return
            hasUserNavigated = true
            pendingTargetPageRef[0] = nextIdx
            tapAnimationJobRef[0]?.cancel()
            tapAnimationJobRef[0] = scope.launch {
                try {
                    if (useInstantPaging) {
                        pagerState.scrollToPage(nextIdx)
                    } else {
                        pagerState.animateScrollToPage(
                            page = nextIdx,
                            animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                        )
                    }
                } finally {
                    if (pendingTargetPageRef[0] == nextIdx) {
                        pendingTargetPageRef[0] = -1
                    }
                }
            }
        }

        fun jumpToLocator(loc: BookLocator, recordOriginForReturn: Boolean = false) {
            val curIdx = resolveCurrentPageIndex()
            val targetPage = activePaginated.pageForLocator(loc).coerceIn(0, totalPages - 1)
            if (recordOriginForReturn && targetPage != curIdx) {
                scrubOriginPageOneBased = curIdx + 1
            }
            hasUserNavigated = true
            latestAnchorLocatorRef[0] = loc
            if (settings.verticalScroll) {
                verticalAnchorLocator = loc
            }
            pendingTargetPageRef[0] = -1
            tapAnimationJobRef[0]?.cancel()
            scope.launch {
                if (settings.verticalScroll) {
                    scrollListState.scrollToItem(loc.blockIndex.coerceIn(0, (document.primaryBody.blocks.size - 1).coerceAtLeast(0)))
                } else {
                    pagerState.scrollToPage(targetPage)
                }
            }
        }

        LaunchedEffect(Unit) {
            runCatching { focusRequester.requestFocus() }
        }

        // Root Reader Box with Hardware Volume Key interception & Left-Edge Brightness Gesture
        Box(
            modifier = Modifier
                .fillMaxSize()
                .focusRequester(focusRequester)
                .focusTarget()
                .onPreviewKeyEvent { event ->
                    if (!settings.volumeKeyPaging || settings.verticalScroll) return@onPreviewKeyEvent false
                    val native = event.nativeKeyEvent
                    when (native.keyCode) {
                        KeyEvent.KEYCODE_VOLUME_DOWN -> {
                            if (native.action == KeyEvent.ACTION_DOWN) turnPage(+1)
                            true
                        }
                        KeyEvent.KEYCODE_VOLUME_UP -> {
                            if (native.action == KeyEvent.ACTION_DOWN) turnPage(-1)
                            true
                        }
                        else -> false
                    }
                },
        ) {
            // Main Paginated or Vertical-Scroll Reading Canvas (immersive full height)
            Column(
                modifier = Modifier.fillMaxSize(),
            ) {
                if (statusBarTopPx > 0) {
                    Spacer(Modifier.height(with(density) { statusBarTopPx.toDp() }))
                }
                // Running Header ("Название книги" left | "Еще N стр." right)
                if (settings.showBookTitle) {
                    ReaderRunningHeader(
                        bookTitle = document.metadata.title,
                        pagesLeftProvider = {
                            activePaginated.pages[resolveCurrentPageIndex()].pagesLeftInChapter
                        },
                        palette = palette,
                        sideMarginDp = settings.sideMarginDp,
                        onTapHeader = {
                            if (showQuickSettings) {
                                showQuickSettings = false
                            } else {
                                showChrome = !showChrome
                            }
                        },
                    )
                } else {
                    Spacer(Modifier.height(8.dp))
                }

                // Page Body Area (with parent-level Initial-pass left-edge 56dp vertical brightness gesture
                // so taps and horizontal page swipes pass through seamlessly!)
                val latestSettings by rememberUpdatedState(settings)
                val latestAnyOverlay by rememberUpdatedState(anyOverlayVisible)
                val latestOnUpdateSettings by rememberUpdatedState(onUpdateSettings)
                val edgeStripWidthPx = with(density) { 56.dp.toPx() }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown(
                                    requireUnconsumed = false,
                                    pass = PointerEventPass.Initial,
                                )
                                if (!latestSettings.brightnessGesture || latestAnyOverlay || down.position.x > edgeStripWidthPx) {
                                    return@awaitEachGesture
                                }

                                val touchSlop = viewConfiguration.touchSlop
                                val startPos = down.position
                                var lockedVertical = false
                                var currentBrightness = if (latestSettings.useSystemBrightness) {
                                    readCurrentSystemBrightness(context, latestSettings.customBrightness)
                                } else {
                                    latestSettings.customBrightness.coerceIn(0.02f, 1f)
                                }
                                var lastY = startPos.y

                                while (true) {
                                    val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) {
                                        if (lockedVertical) {
                                            change.consume()
                                        }
                                        break
                                    }

                                    val pos = change.position
                                    if (!lockedVertical) {
                                        val absDx = kotlin.math.abs(pos.x - startPos.x)
                                        val absDy = kotlin.math.abs(pos.y - startPos.y)
                                        if (absDx > touchSlop && absDx > absDy * 1.15f) {
                                            // Horizontal page swipe — bail out so HorizontalPager handles it
                                            return@awaitEachGesture
                                        }
                                        if (absDy > touchSlop && absDy >= absDx) {
                                            lockedVertical = true
                                            lastY = pos.y
                                            liveDragBrightness = currentBrightness
                                            hudBrightness = currentBrightness
                                            showBrightnessHud = true
                                            change.consume()
                                        }
                                    } else {
                                        val deltaY = pos.y - lastY
                                        lastY = pos.y
                                        change.consume()
                                        if (deltaY != 0f) {
                                            val travelPx = (size.height * 0.58f).coerceAtLeast(300f)
                                            currentBrightness = (currentBrightness - deltaY / travelPx).coerceIn(0.02f, 1f)
                                            liveDragBrightness = currentBrightness
                                            hudBrightness = currentBrightness
                                            showBrightnessHud = true
                                            (context as? Activity)?.window?.let { win ->
                                                val lp = win.attributes
                                                lp.screenBrightness = currentBrightness
                                                win.attributes = lp
                                            }
                                        }
                                    }
                                }

                                if (lockedVertical) {
                                    val finalBrightness = currentBrightness
                                    liveDragBrightness = null
                                    latestOnUpdateSettings {
                                        it.copy(useSystemBrightness = false, customBrightness = finalBrightness)
                                    }
                                }
                            }
                        },
                ) {
                    if (settings.verticalScroll) {
                        val scrollContentWidthDp =
                            (with(density) { outerWidthPx.toDp() } - (settings.sideMarginDp * 2).dp).coerceAtLeast(120.dp)
                        val standaloneScrollMaxHeightDp =
                            with(density) { (innerViewportHeightPx * 0.90f).toDp() }.coerceAtLeast(320.dp)
                        val inlineScrollMaxHeightDp = minOf(
                            with(density) { (innerViewportHeightPx * 0.44f).toDp() },
                            320.dp,
                        ).coerceAtLeast(72.dp)
                        LazyColumn(
                            state = scrollListState,
                            contentPadding = PaddingValues(
                                horizontal = settings.sideMarginDp.dp,
                                vertical = 8.dp,
                            ),
                            verticalArrangement = Arrangement.spacedBy(0.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(showChrome, showQuickSettings) {
                                    detectTapGestures(
                                        onTap = {
                                            if (showQuickSettings) {
                                                showQuickSettings = false
                                            } else {
                                                showChrome = !showChrome
                                            }
                                        },
                                    )
                                },
                        ) {
                            itemsIndexed(document.primaryBody.blocks) { blkIdx, blk ->
                                val nextScrollBlk = document.primaryBody.blocks.getOrNull(blkIdx + 1)
                                val joinsNextCodeLineInScroll = blk is BlockNode.ParagraphBlock &&
                                    blk.isCodeBlockLine &&
                                    (nextScrollBlk as? BlockNode.ParagraphBlock)?.let {
                                        it.isCodeBlockLine && !it.startsNewCodeBlock
                                    } == true
                                val scrollItemBottomGap = if (joinsNextCodeLineInScroll) 0.dp else 10.dp
                                Box(modifier = Modifier.fillMaxWidth().padding(bottom = scrollItemBottomGap)) {
                                    if (blk is BlockNode.ListBlock) {
                                        val baseFontPx = with(density) { settings.fontSizeSp.sp.toPx() }
                                        val markerSlotPx = ListHangingMetrics.computeMarkerSlotPx(
                                            ordered = blk.ordered,
                                            itemCount = blk.items.size,
                                            baseFontPx = baseFontPx,
                                        )
                                        val listLineHeightPx = ceil(baseFontPx * settings.lineSpacingMultiplier).roundToInt()
                                        val itemGapPx = (listLineHeightPx * 0.30f).roundToInt().coerceAtLeast((baseFontPx * 0.32f).roundToInt())
                                        val scrollSpacingPx = with(density) { 10.dp.toPx() }.roundToInt()
                                        val prevBlk = document.primaryBody.blocks.getOrNull(blkIdx - 1)
                                        val nextBlk = document.primaryBody.blocks.getOrNull(blkIdx + 1)
                                        val listTopExtraPx = when (prevBlk) {
                                            null,
                                            is BlockNode.EmptyLineBlock,
                                            is BlockNode.SectionTitleBlock,
                                            is BlockNode.SubtitleBlock,
                                            is BlockNode.ListBlock,
                                            is BlockNode.EpigraphBlock,
                                            is BlockNode.QuoteBlock,
                                            is BlockNode.CalloutBlock,
                                            is BlockNode.FormulaBlock,
                                            -> 0
                                            else -> ((listLineHeightPx * 0.55f).roundToInt() - scrollSpacingPx)
                                                .coerceAtLeast((baseFontPx * 0.25f).roundToInt())
                                        }
                                        val listBottomExtraPx = when (nextBlk) {
                                            null,
                                            is BlockNode.EmptyLineBlock,
                                            is BlockNode.SectionTitleBlock,
                                            is BlockNode.SubtitleBlock,
                                            -> 0
                                            else -> ((listLineHeightPx * 0.65f).roundToInt() - scrollSpacingPx)
                                                .coerceAtLeast((baseFontPx * 0.35f).roundToInt())
                                        }
                                        val listSlices = remember(blkIdx, blk, markerSlotPx, itemGapPx, listTopExtraPx, listBottomExtraPx) {
                                            var running = 0
                                            blk.items.mapIndexed { itemIdx, item ->
                                                val marker = if (blk.ordered) "${itemIdx + 1}." else "•"
                                                val rawPrefix = (if (itemIdx > 0) "\n" else "") + "$marker "
                                                val prefixLen = rawPrefix.length
                                                val fullText = rawPrefix + item.text
                                                val shiftedSpans = item.spans.map { sp ->
                                                    sp.copy(start = sp.start + prefixLen, end = sp.end + prefixLen)
                                                }
                                                val slice = PageElementSlice(
                                                    blockIndex = blkIdx,
                                                    startOffset = running,
                                                    endOffset = running + fullText.length,
                                                    text = fullText,
                                                    spans = shiftedSpans,
                                                    kind = PageSliceKind.LIST,
                                                    startsParagraph = true,
                                                    listMarker = marker,
                                                    listMarkerPrefixLen = prefixLen,
                                                    listMarkerSlotPx = markerSlotPx,
                                                    listOrdered = blk.ordered,
                                                    topGapPx = if (itemIdx == 0) listTopExtraPx else 0,
                                                    bottomGapPx = if (itemIdx == blk.items.lastIndex) listBottomExtraPx else itemGapPx,
                                                )
                                                running += fullText.length
                                                slice
                                            }
                                        }
                                        val blockQuotes = quotesByBlock[blkIdx].orEmpty()
                                        Column(modifier = Modifier.fillMaxWidth()) {
                                            listSlices.forEach { itemSlice ->
                                                RenderPageSliceItem(
                                                    slice = itemSlice,
                                                    extractedAssets = document.extractedAssets,
                                                    bookLang = document.metadata.lang,
                                                    bookCoverTitleBlockIndex = bookCoverTitleBlockIndex,
                                                    palette = palette,
                                                    settings = settings,
                                                    bookFontFamily = composeBookFontFamily,
                                                    typefaceResolver = typefaceResolver,
                                                    quotesForBlock = blockQuotes,
                                                    onTapFootnote = { noteId ->
                                                        if (document.footnotes.containsKey(noteId)) {
                                                            activeFootnoteId = noteId
                                                        }
                                                    },
                                                    onTapInternalLink = { targetLoc ->
                                                        jumpToLocator(targetLoc, recordOriginForReturn = true)
                                                    },
                                                    onTapImage = { path, cap -> activeZoomImage = path to cap },
                                                    onTapNonLink = {
                                                        if (showQuickSettings) showQuickSettings = false else showChrome = !showChrome
                                                    },
                                                    onLongPressSlice = { localOffset ->
                                                        val full = blk.plainText
                                                        if (full.isNotBlank()) {
                                                            val absOff = (itemSlice.startOffset + localOffset).coerceIn(0, full.length - 1)
                                                            val (ws, we) = expandWordOrSentenceBounds(full, absOff)
                                                            selectionRequest = SelectionRequest(blkIdx, full, ws, we)
                                                        }
                                                    },
                                                )
                                            }
                                        }
                                    } else if (blk is BlockNode.EpigraphBlock) {
                                        val baseFontPx = with(density) { settings.fontSizeSp.sp.toPx() }
                                        val epigraphSlices = remember(blkIdx, blk, baseFontPx) {
                                            val slicesOut = mutableListOf<PageElementSlice>()
                                            val bodySb = StringBuilder()
                                            val bodySpans = mutableListOf<InlineSpan>()
                                            blk.paragraphs.filter { it.text.isNotEmpty() }.forEachIndexed { idx, para ->
                                                if (idx > 0) bodySb.append('\n')
                                                val off = bodySb.length
                                                bodySb.append(para.text)
                                                para.spans.forEach { sp ->
                                                    bodySpans += sp.copy(start = sp.start + off, end = sp.end + off)
                                                }
                                            }
                                            val bodyText = bodySb.toString()
                                            val authorStyled = blk.author?.takeIf { it.text.isNotEmpty() }
                                            val topGapPx = (baseFontPx * EpigraphMetrics.TOP_GAP_EM).roundToInt()
                                            val bottomGapPx = (baseFontPx * EpigraphMetrics.BOTTOM_GAP_EM).roundToInt()
                                            if (bodyText.isNotEmpty()) {
                                                slicesOut += PageElementSlice(
                                                    blockIndex = blkIdx,
                                                    startOffset = 0,
                                                    endOffset = bodyText.length,
                                                    text = bodyText,
                                                    spans = bodySpans,
                                                    kind = PageSliceKind.EPIGRAPH,
                                                    indentFirstLine = false,
                                                    topGapPx = topGapPx,
                                                    bottomGapPx = if (authorStyled != null) {
                                                        (baseFontPx * EpigraphMetrics.GAP_BEFORE_AUTHOR_EM).roundToInt()
                                                    } else {
                                                        bottomGapPx
                                                    },
                                                )
                                            }
                                            if (authorStyled != null) {
                                                val hasLeadingNewline = bodyText.isNotEmpty()
                                                val authorText = if (hasLeadingNewline) "\n" + authorStyled.text else authorStyled.text
                                                val authorSpans = if (hasLeadingNewline) {
                                                    authorStyled.spans.map { it.copy(start = it.start + 1, end = it.end + 1) }
                                                } else {
                                                    authorStyled.spans
                                                }
                                                val baseOff = if (hasLeadingNewline) bodyText.length else 0
                                                slicesOut += PageElementSlice(
                                                    blockIndex = blkIdx,
                                                    startOffset = baseOff,
                                                    endOffset = baseOff + authorText.length,
                                                    text = authorText,
                                                    spans = authorSpans,
                                                    kind = PageSliceKind.EPIGRAPH_AUTHOR,
                                                    indentFirstLine = false,
                                                    topGapPx = if (bodyText.isEmpty()) topGapPx else 0,
                                                    bottomGapPx = bottomGapPx,
                                                )
                                            }
                                            slicesOut
                                        }
                                        val blockQuotes = quotesByBlock[blkIdx].orEmpty()
                                        Column(modifier = Modifier.fillMaxWidth()) {
                                            epigraphSlices.forEach { epSlice ->
                                                RenderPageSliceItem(
                                                    slice = epSlice,
                                                    extractedAssets = document.extractedAssets,
                                                    bookLang = document.metadata.lang,
                                                    bookCoverTitleBlockIndex = bookCoverTitleBlockIndex,
                                                    palette = palette,
                                                    settings = settings,
                                                    bookFontFamily = composeBookFontFamily,
                                                    typefaceResolver = typefaceResolver,
                                                    quotesForBlock = blockQuotes,
                                                    onTapFootnote = { noteId ->
                                                        if (document.footnotes.containsKey(noteId)) {
                                                            activeFootnoteId = noteId
                                                        }
                                                    },
                                                    onTapInternalLink = { targetLoc ->
                                                        jumpToLocator(targetLoc, recordOriginForReturn = true)
                                                    },
                                                    onTapImage = { path, cap -> activeZoomImage = path to cap },
                                                    onTapNonLink = {
                                                        if (showQuickSettings) showQuickSettings = false else showChrome = !showChrome
                                                    },
                                                    onLongPressSlice = { localOffset ->
                                                        val full = blk.plainText
                                                        if (full.isNotBlank()) {
                                                            val absOff = (epSlice.startOffset + localOffset).coerceIn(0, full.length - 1)
                                                            val (ws, we) = expandWordOrSentenceBounds(full, absOff)
                                                            selectionRequest = SelectionRequest(blkIdx, full, ws, we)
                                                        }
                                                    },
                                                )
                                            }
                                        }
                                    } else if (blk is BlockNode.CalloutBlock) {
                                        val pubBook = if (settings.usePublisherTypography) document.publisherStyle else null
                                        val bodyFontPx = with(density) { (settings.fontSizeSp * CalloutMetrics.BODY_FONT_SCALE).sp.toPx() }
                                        val effBodyMult = (if (pubBook != null) blk.publisherStyle?.lineHeightMultiplier ?: pubBook.defaultLineHeightMultiplier else null)
                                            ?: settings.lineSpacingMultiplier
                                        val bodyLineH = ceil(bodyFontPx * effBodyMult).roundToInt().coerceAtLeast(12)
                                        val bodyParaGapPx = (bodyLineH * 0.26f).roundToInt().coerceAtLeast((4f * density.density).roundToInt())
                                        val padTopPx = CalloutMetrics.padTopPx(density.density)
                                        val padBottomPx = CalloutMetrics.padBottomPx(density.density)
                                        val kickerGapPx = CalloutMetrics.kickerBottomGapPx(density.density)
                                        val bodyOverrideFont = if (pubBook != null) blk.publisherStyle?.fontFamily ?: pubBook.defaultBodyFontFamily else null

                                        val calloutSlices = remember(
                                            blkIdx,
                                            blk,
                                            bodyParaGapPx,
                                            padTopPx,
                                            padBottomPx,
                                            kickerGapPx,
                                            bodyOverrideFont,
                                            pubBook,
                                        ) {
                                            val out = mutableListOf<PageElementSlice>()
                                            val kickerStyled = blk.kicker?.takeIf { it.text.isNotEmpty() }
                                            val bodyParas = blk.paragraphs.filter { it.text.isNotEmpty() }
                                            var running = 0
                                            if (kickerStyled != null) {
                                                out += PageElementSlice(
                                                    blockIndex = blkIdx,
                                                    startOffset = 0,
                                                    endOffset = kickerStyled.text.length,
                                                    text = kickerStyled.text,
                                                    spans = kickerStyled.spans,
                                                    kind = PageSliceKind.CALLOUT_KICKER,
                                                    isContainerStart = true,
                                                    isContainerEnd = bodyParas.isEmpty(),
                                                    boxTopPadPx = padTopPx,
                                                    boxBottomPadPx = if (bodyParas.isEmpty()) padBottomPx else kickerGapPx,
                                                    overrideFontFamily = CalloutMetrics.KICKER_FONT_FAMILY,
                                                    overrideAlign = BlockTextAlignment.LEFT,
                                                )
                                                running += kickerStyled.text.length
                                            }
                                            bodyParas.forEachIndexed { pIdx, para ->
                                                val hasLeadingNl = kickerStyled != null || pIdx > 0
                                                val fullText = if (hasLeadingNl) "\n" + para.text else para.text
                                                val shifted = if (hasLeadingNl) {
                                                    para.spans.map { it.copy(start = it.start + 1, end = it.end + 1) }
                                                } else {
                                                    para.spans
                                                }
                                                val isVeryFirst = kickerStyled == null && pIdx == 0
                                                val isVeryLast = pIdx == bodyParas.lastIndex
                                                out += PageElementSlice(
                                                    blockIndex = blkIdx,
                                                    startOffset = running,
                                                    endOffset = running + fullText.length,
                                                    text = fullText,
                                                    spans = shifted,
                                                    kind = PageSliceKind.CALLOUT_BODY,
                                                    isContainerStart = isVeryFirst,
                                                    isContainerEnd = isVeryLast,
                                                    boxTopPadPx = if (isVeryFirst) padTopPx else 0,
                                                    boxBottomPadPx = if (isVeryLast) padBottomPx else bodyParaGapPx,
                                                    overrideFontFamily = bodyOverrideFont,
                                                    overrideLineHeightMultiplier = if (pubBook != null) {
                                                        blk.publisherStyle?.lineHeightMultiplier ?: pubBook.defaultLineHeightMultiplier
                                                    } else {
                                                        null
                                                    },
                                                )
                                                running += fullText.length
                                            }
                                            out
                                        }
                                        if (calloutSlices.isNotEmpty()) {
                                            RenderCalloutCardGroup(
                                                slices = calloutSlices,
                                                bookLang = document.metadata.lang,
                                                palette = palette,
                                                settings = settings,
                                                typefaceResolver = typefaceResolver,
                                                quotesForBlock = quotesByBlock[blkIdx].orEmpty(),
                                                onTapFootnote = { noteId ->
                                                    if (document.footnotes.containsKey(noteId)) {
                                                        activeFootnoteId = noteId
                                                    }
                                                },
                                                onTapInternalLink = { targetLoc ->
                                                    jumpToLocator(targetLoc, recordOriginForReturn = true)
                                                },
                                                onTapNonLink = {
                                                    if (showQuickSettings) showQuickSettings = false else showChrome = !showChrome
                                                },
                                                onLongPressSlice = { slice, localOffset ->
                                                    val full = blk.plainText
                                                    if (full.isNotBlank()) {
                                                        val absOff = (slice.startOffset + localOffset).coerceIn(0, full.length - 1)
                                                        val (ws, we) = expandWordOrSentenceBounds(full, absOff)
                                                        selectionRequest = SelectionRequest(blkIdx, full, ws, we)
                                                    }
                                                },
                                            )
                                        }
                                    } else if (blk is BlockNode.FormulaBlock) {
                                        val pubBook = if (settings.usePublisherTypography) document.publisherStyle else null
                                        val formulaFontPx = with(density) { (settings.fontSizeSp * FormulaMetrics.FONT_SIZE_SCALE).sp.toPx() }
                                        val rawMult = (if (pubBook != null) blk.publisherStyle?.lineHeightMultiplier ?: pubBook.defaultLineHeightMultiplier else null)
                                            ?: settings.lineSpacingMultiplier
                                        val effFormulaMult = FormulaMetrics.effectiveLineSpacing(rawMult)
                                        val formulaLineH = ceil(formulaFontPx * effFormulaMult).roundToInt().coerceAtLeast(12)
                                        val formulaParaGapPx = (formulaLineH * 0.22f).roundToInt().coerceAtLeast((4f * density.density).roundToInt())
                                        val padTopPx = FormulaMetrics.padTopPx(density.density)
                                        val padBottomPx = FormulaMetrics.padBottomPx(density.density)
                                        val formulaOverrideFont = if (pubBook != null) blk.publisherStyle?.fontFamily ?: pubBook.defaultBodyFontFamily else null

                                        val formulaSlices = remember(
                                            blkIdx,
                                            blk,
                                            formulaParaGapPx,
                                            padTopPx,
                                            padBottomPx,
                                            formulaOverrideFont,
                                            effFormulaMult,
                                        ) {
                                            val out = mutableListOf<PageElementSlice>()
                                            val paras = blk.paragraphs.filter { it.text.isNotEmpty() }
                                            var running = 0
                                            paras.forEachIndexed { pIdx, para ->
                                                val hasLeadingNl = pIdx > 0
                                                val fullText = if (hasLeadingNl) "\n" + para.text else para.text
                                                val shifted = if (hasLeadingNl) {
                                                    para.spans.map { it.copy(start = it.start + 1, end = it.end + 1) }
                                                } else {
                                                    para.spans
                                                }
                                                out += PageElementSlice(
                                                    blockIndex = blkIdx,
                                                    startOffset = running,
                                                    endOffset = running + fullText.length,
                                                    text = fullText,
                                                    spans = shifted,
                                                    kind = PageSliceKind.FORMULA,
                                                    isContainerStart = pIdx == 0,
                                                    isContainerEnd = pIdx == paras.lastIndex,
                                                    boxTopPadPx = if (pIdx == 0) padTopPx else 0,
                                                    boxBottomPadPx = if (pIdx == paras.lastIndex) padBottomPx else formulaParaGapPx,
                                                    overrideFontFamily = formulaOverrideFont,
                                                    overrideAlign = BlockTextAlignment.LEFT,
                                                    overrideLineHeightMultiplier = effFormulaMult,
                                                )
                                                running += fullText.length
                                            }
                                            out
                                        }
                                        if (formulaSlices.isNotEmpty()) {
                                            RenderFormulaBlockGroup(
                                                slices = formulaSlices,
                                                bookLang = document.metadata.lang,
                                                palette = palette,
                                                settings = settings,
                                                typefaceResolver = typefaceResolver,
                                                quotesForBlock = quotesByBlock[blkIdx].orEmpty(),
                                                onTapFootnote = { noteId ->
                                                    if (document.footnotes.containsKey(noteId)) {
                                                        activeFootnoteId = noteId
                                                    }
                                                },
                                                onTapInternalLink = { targetLoc ->
                                                    jumpToLocator(targetLoc, recordOriginForReturn = true)
                                                },
                                                onTapNonLink = {
                                                    if (showQuickSettings) showQuickSettings = false else showChrome = !showChrome
                                                },
                                                onLongPressSlice = { slice, localOffset ->
                                                    val full = blk.plainText
                                                    if (full.isNotBlank()) {
                                                        val absOff = (slice.startOffset + localOffset).coerceIn(0, full.length - 1)
                                                        val (ws, we) = expandWordOrSentenceBounds(full, absOff)
                                                        selectionRequest = SelectionRequest(blkIdx, full, ws, we)
                                                    }
                                                },
                                            )
                                        }
                                    } else {
                                        val pubBook = if (settings.usePublisherTypography) document.publisherStyle else null
                                        val isStandaloneScrollImage = remember(
                                            blkIdx,
                                            blk,
                                            document.primaryBody.blocks,
                                            document.metadata.coverAssetId,
                                        ) {
                                            isStandalonePageImageBlock(
                                                blocks = document.primaryBody.blocks,
                                                blockIndex = blkIdx,
                                                coverAssetId = document.metadata.coverAssetId,
                                            )
                                        }
                                        val pseudoSlice = remember(blkIdx, blk, pubBook) {
                                            when (blk) {
                                                is BlockNode.ImageBlock -> PageElementSlice(
                                                    blockIndex = blkIdx,
                                                    startOffset = 0,
                                                    endOffset = blk.plainText.length,
                                                    text = blk.plainText,
                                                    kind = PageSliceKind.IMAGE,
                                                    imageId = blk.imageId,
                                                    imageCaption = blk.caption,
                                                )
                                                is BlockNode.TableBlock -> PageElementSlice(
                                                    blockIndex = blkIdx,
                                                    startOffset = 0,
                                                    endOffset = blk.plainText.length,
                                                    text = blk.plainText,
                                                    kind = PageSliceKind.TABLE,
                                                    tableRows = blk.rows,
                                                )
                                                is BlockNode.EmptyLineBlock -> PageElementSlice(
                                                    blockIndex = blkIdx,
                                                    startOffset = 0,
                                                    endOffset = 0,
                                                    text = "",
                                                    kind = PageSliceKind.EMPTY_LINE,
                                                )
                                                is BlockNode.SectionTitleBlock -> {
                                                    val ps = if (pubBook != null) blk.publisherStyle else null
                                                    PageElementSlice(
                                                        blockIndex = blkIdx,
                                                        startOffset = 0,
                                                        endOffset = blk.plainText.length,
                                                        text = blk.content.text,
                                                        spans = blk.content.spans,
                                                        kind = PageSliceKind.SECTION_TITLE,
                                                        depth = blk.depth,
                                                        overrideFontFamily = if (pubBook != null) {
                                                            ps?.fontFamily ?: pubBook.defaultHeadingFontFamily ?: pubBook.defaultBodyFontFamily
                                                        } else {
                                                            null
                                                        },
                                                        overrideAlign = ps?.textAlign ?: BlockTextAlignment.DEFAULT,
                                                        overrideFontScale = ps?.fontScale,
                                                        overrideLineHeightMultiplier = if (pubBook != null) {
                                                            ps?.lineHeightMultiplier ?: pubBook.defaultLineHeightMultiplier
                                                        } else {
                                                            null
                                                        },
                                                    )
                                                }
                                                is BlockNode.SubtitleBlock -> {
                                                    val ps = if (pubBook != null) blk.publisherStyle else null
                                                    PageElementSlice(
                                                        blockIndex = blkIdx,
                                                        startOffset = 0,
                                                        endOffset = blk.plainText.length,
                                                        text = blk.content.text,
                                                        spans = blk.content.spans,
                                                        kind = PageSliceKind.SUBTITLE,
                                                        inCite = blk.inCite,
                                                        boxTopPadPx = if (blk.inCite) QuoteCalloutMetrics.innerPadVPx(density.density) else 0,
                                                        boxBottomPadPx = if (blk.inCite) QuoteCalloutMetrics.innerPadVPx(density.density) else 0,
                                                        overrideFontFamily = if (pubBook != null) {
                                                            ps?.fontFamily ?: pubBook.defaultHeadingFontFamily ?: pubBook.defaultBodyFontFamily
                                                        } else {
                                                            null
                                                        },
                                                        overrideAlign = ps?.textAlign ?: BlockTextAlignment.DEFAULT,
                                                        overrideFontScale = ps?.fontScale,
                                                        overrideLineHeightMultiplier = if (pubBook != null) {
                                                            ps?.lineHeightMultiplier ?: pubBook.defaultLineHeightMultiplier
                                                        } else {
                                                            null
                                                        },
                                                    )
                                                }
                                                is BlockNode.ParagraphBlock -> {
                                                    val ps = if (pubBook != null && !blk.isCodeBlockLine) blk.publisherStyle else null
                                                    val effAlign = if (pubBook != null && !blk.isCodeBlockLine) {
                                                        ps?.textAlign?.takeIf { it != BlockTextAlignment.DEFAULT } ?: pubBook.defaultTextAlign
                                                    } else {
                                                        BlockTextAlignment.DEFAULT
                                                    }
                                                    val prevPara = document.primaryBody.blocks.getOrNull(blkIdx - 1) as? BlockNode.ParagraphBlock
                                                    val nextPara = document.primaryBody.blocks.getOrNull(blkIdx + 1) as? BlockNode.ParagraphBlock
                                                    val isCodeFirstInScroll = blk.isCodeBlockLine && (blk.startsNewCodeBlock || prevPara?.isCodeBlockLine != true)
                                                    val isCodeLastInScroll = blk.isCodeBlockLine && (nextPara == null || !nextPara.isCodeBlockLine || nextPara.startsNewCodeBlock)
                                                    val scrollBaseFontPx = with(density) { settings.fontSizeSp.sp.toPx() }
                                                    val scrollCodeInnerW = (
                                                        with(density) { scrollContentWidthDp.toPx() }.roundToInt() -
                                                            CodeBlockMetrics.horizontalInsetPx(density.density)
                                                        ).coerceAtLeast(80)
                                                    val scrollCodeScale = CodeBlockMetrics.resolveEffectiveFontScale(scrollBaseFontPx, scrollCodeInnerW)
                                                    val scrollCodeLineMult = CodeBlockMetrics.resolveEffectiveLineSpacing(settings.lineSpacingMultiplier)
                                                    val codeInterGapPx = if (blk.isCodeBlockLine && !isCodeLastInScroll) {
                                                        (scrollBaseFontPx * scrollCodeScale * 0.05f).roundToInt().coerceAtLeast(1)
                                                    } else {
                                                        0
                                                    }
                                                    PageElementSlice(
                                                        blockIndex = blkIdx,
                                                        startOffset = 0,
                                                        endOffset = blk.content.text.length,
                                                        text = blk.content.text,
                                                        spans = blk.content.spans,
                                                        kind = if (blk.isCodeBlockLine) PageSliceKind.CODE_LINE else PageSliceKind.PARAGRAPH,
                                                        indentFirstLine = blk.indentFirstLine,
                                                        isBulletItem = blk.isBulletItem,
                                                        isContainerStart = if (blk.isCodeBlockLine) isCodeFirstInScroll else true,
                                                        isContainerEnd = if (blk.isCodeBlockLine) isCodeLastInScroll else true,
                                                        boxTopPadPx = if (blk.isCodeBlockLine && isCodeFirstInScroll) CodeBlockMetrics.padTopPx(density.density) else 0,
                                                        boxBottomPadPx = if (blk.isCodeBlockLine) {
                                                            if (isCodeLastInScroll) CodeBlockMetrics.padBottomPx(density.density) else codeInterGapPx
                                                        } else {
                                                            0
                                                        },
                                                        overrideFontFamily = if (pubBook != null && !blk.isCodeBlockLine) {
                                                            ps?.fontFamily ?: pubBook.defaultBodyFontFamily
                                                        } else {
                                                            null
                                                        },
                                                        overrideAlign = effAlign,
                                                        overrideFontScale = if (blk.isCodeBlockLine) scrollCodeScale else ps?.fontScale,
                                                        overrideLineHeightMultiplier = if (blk.isCodeBlockLine) {
                                                            scrollCodeLineMult
                                                        } else if (pubBook != null) {
                                                            ps?.lineHeightMultiplier ?: pubBook.defaultLineHeightMultiplier
                                                        } else {
                                                            null
                                                        },
                                                        overrideFirstLineIndentEm = if (pubBook != null && !blk.isCodeBlockLine) {
                                                            ps?.firstLineIndentEm ?: pubBook.defaultFirstLineIndentEm
                                                        } else {
                                                            null
                                                        },
                                                    )
                                                }
                                                is BlockNode.EpigraphBlock -> PageElementSlice(
                                                    blockIndex = blkIdx,
                                                    startOffset = 0,
                                                    endOffset = blk.plainText.length,
                                                    text = blk.plainText,
                                                    kind = PageSliceKind.EPIGRAPH,
                                                    indentFirstLine = true,
                                                    overrideFontFamily = pubBook?.defaultBodyFontFamily,
                                                    overrideLineHeightMultiplier = pubBook?.defaultLineHeightMultiplier,
                                                )
                                                is BlockNode.PoemBlock -> PageElementSlice(
                                                    blockIndex = blkIdx,
                                                    startOffset = 0,
                                                    endOffset = blk.plainText.length,
                                                    text = blk.plainText,
                                                    kind = PageSliceKind.POEM,
                                                    overrideFontFamily = pubBook?.defaultBodyFontFamily,
                                                )
                                                else -> PageElementSlice(
                                                    blockIndex = blkIdx,
                                                    startOffset = 0,
                                                    endOffset = blk.plainText.length,
                                                    text = blk.plainText,
                                                    kind = PageSliceKind.QUOTE,
                                                    indentFirstLine = false,
                                                    inCite = true,
                                                    boxTopPadPx = QuoteCalloutMetrics.innerPadVPx(density.density),
                                                    boxBottomPadPx = QuoteCalloutMetrics.innerPadVPx(density.density),
                                                    overrideFontFamily = pubBook?.defaultBodyFontFamily,
                                                    overrideLineHeightMultiplier = pubBook?.defaultLineHeightMultiplier,
                                                )
                                            }
                                        }
                                        RenderPageSliceItem(
                                            slice = pseudoSlice,
                                            extractedAssets = document.extractedAssets,
                                            bookLang = document.metadata.lang,
                                            bookCoverTitleBlockIndex = bookCoverTitleBlockIndex,
                                            palette = palette,
                                            settings = settings,
                                            bookFontFamily = composeBookFontFamily,
                                            typefaceResolver = typefaceResolver,
                                            quotesForBlock = quotes.filter { it.startLocator.blockIndex == blkIdx },
                                            scrollContentWidthDp = scrollContentWidthDp,
                                            scrollImageMaxHeightDp = if (isStandaloneScrollImage) {
                                                standaloneScrollMaxHeightDp
                                            } else {
                                                inlineScrollMaxHeightDp
                                            },
                                            onTapFootnote = { noteId ->
                                                if (document.footnotes.containsKey(noteId)) {
                                                    activeFootnoteId = noteId
                                                }
                                            },
                                            onTapInternalLink = { targetLoc ->
                                                jumpToLocator(targetLoc, recordOriginForReturn = true)
                                            },
                                            onTapImage = { path, cap -> activeZoomImage = path to cap },
                                            onTapNonLink = {
                                                if (showQuickSettings) showQuickSettings = false else showChrome = !showChrome
                                            },
                                            onLongPressSlice = { localOffset ->
                                                val full = blk.plainText
                                                if (full.isNotBlank()) {
                                                    val (ws, we) = expandWordOrSentenceBounds(full, localOffset)
                                                    selectionRequest = SelectionRequest(blkIdx, full, ws, we)
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        val latestShowChrome by rememberUpdatedState(showChrome)
                        val latestShowQuickSettings by rememberUpdatedState(showQuickSettings)
                        val latestTurnPage by rememberUpdatedState(::turnPage)
                        val latestJumpToLocator by rememberUpdatedState(::jumpToLocator)
                        val latestDocument by rememberUpdatedState(document)

                        val stableOnTapFootnote = remember {
                            { noteId: String ->
                                if (latestDocument.footnotes.containsKey(noteId)) {
                                    activeFootnoteId = noteId
                                }
                            }
                        }
                        val stableOnTapInternalLink = remember {
                            { targetLoc: BookLocator ->
                                latestJumpToLocator(targetLoc, true)
                            }
                        }
                        val stableOnTapImage = remember {
                            { path: String, cap: String? ->
                                activeZoomImage = path to cap
                            }
                        }
                        val stableOnZoneTap = remember {
                            { globalX: Float, boxW: Float ->
                                handleCanvasZoneTap(
                                    tapX = globalX,
                                    width = boxW,
                                    settings = latestSettings,
                                    showChrome = latestShowChrome,
                                    showQuickSettings = latestShowQuickSettings,
                                    onDismissQuickSettings = { showQuickSettings = false },
                                    onToggleChrome = { showChrome = !showChrome },
                                    onNextPage = { latestTurnPage(+1) },
                                    onPrevPage = { latestTurnPage(-1) },
                                )
                            }
                        }
                        val stableOnLongPressSlice = remember {
                            { slice: PageElementSlice, localCharInSlice: Int ->
                                val full = latestDocument.primaryBody.blocks.getOrNull(slice.blockIndex)?.plainText.orEmpty()
                                if (full.isNotBlank()) {
                                    val absChar = (slice.startOffset + localCharInSlice).coerceIn(0, full.length - 1)
                                    val (ws, we) = expandWordOrSentenceBounds(full, absChar)
                                    selectionRequest = SelectionRequest(slice.blockIndex, full, ws, we)
                                }
                            }
                        }

                        HorizontalPager(
                            state = pagerState,
                            beyondViewportPageCount = 1,
                            userScrollEnabled = settings.pageTurnMode != PageTurnMode.TAP_ONLY,
                            modifier = Modifier.fillMaxSize(),
                        ) { pageIdx ->
                            val page = activePaginated.pages[pageIdx]

                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .then(
                                        if (!isEinkMode && settings.pageAnimation == PageAnimationMode.CURL) {
                                            Modifier.graphicsLayer {
                                                val pageOffset =
                                                    (pagerState.currentPage - pageIdx) + pagerState.currentPageOffsetFraction
                                                val clamped = pageOffset.coerceIn(-1f, 1f)
                                                transformOrigin = TransformOrigin(0f, 0.5f)
                                                cameraDistance = 16f * density.density
                                                rotationY = -clamped * 28f
                                                alpha = (1f - abs(clamped) * 0.25f).coerceIn(0.4f, 1f)
                                            }
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .pointerInput(Unit) {
                                        detectTapGestures { pos ->
                                            stableOnZoneTap(pos.x, size.width.toFloat())
                                        }
                                    }
                                    .padding(horizontal = settings.sideMarginDp.dp, vertical = 4.dp),
                            ) {
                                PaginatedPageColumns(
                                    page = page,
                                    twoColumns = paginationConfig.twoColumns,
                                    extractedAssets = document.extractedAssets,
                                    bookLang = document.metadata.lang,
                                    bookCoverTitleBlockIndex = bookCoverTitleBlockIndex,
                                    palette = palette,
                                    settings = settings,
                                    bookFontFamily = composeBookFontFamily,
                                    typefaceResolver = typefaceResolver,
                                    quotesByBlock = quotesByBlock,
                                    onTapFootnote = stableOnTapFootnote,
                                    onTapInternalLink = stableOnTapInternalLink,
                                    onTapImage = stableOnTapImage,
                                    onZoneTap = stableOnZoneTap,
                                    onLongPressSlice = stableOnLongPressSlice,
                                )
                            }
                        }
                    }
                }

                // Bottom 2dp Micro-Progress Bar ("Показывать прогресс чтения")
                if (settings.showProgressBar) {
                    ReaderBottomProgressBar(
                        progressProvider = {
                            if (totalPages <= 1) {
                                1f
                            } else {
                                (resolveCurrentPageIndex() + 1).toFloat() / totalPages.toFloat()
                            }
                        },
                        palette = palette,
                    )
                }
            }

            // Floating Brightness Gesture Pill HUD
            AnimatedVisibility(
                visible = showBrightnessHud,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.Center),
            ) {
                val displayBrightness = (liveDragBrightness ?: hudBrightness).coerceIn(0.02f, 1f)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(28.dp))
                        .background(palette.overlayChromeSurface.copy(alpha = 0.96f))
                        .border(1.dp, palette.divider, RoundedCornerShape(28.dp))
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                ) {
                    Icon(
                        Icons.Filled.WbSunny,
                        contentDescription = null,
                        tint = palette.brandOrange,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Box(
                        modifier = Modifier
                            .width(108.dp)
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(palette.switchUncheckedTrack),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(displayBrightness)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(3.dp))
                                .background(palette.brandOrange),
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.brightness_percent, (displayBrightness * 100).roundToInt()),
                        fontWeight = FontWeight.Bold,
                        color = palette.overlayPrimaryText,
                    )
                }
            }

            key(chromeResetGeneration) {
                // Top Overlay Toolbar
                AnimatedVisibility(
                    visible = showChrome || showQuickSettings,
                    enter = slideInVertically { -it } + fadeIn(),
                    exit = slideOutVertically { -it } + fadeOut(),
                    modifier = Modifier.align(Alignment.TopCenter),
                ) {
                    val toolbarPageIndex = resolveCurrentPageIndex()
                    val toolbarPage = activePaginated.pages[toolbarPageIndex]
                    val toolbarProgress = if (totalPages <= 1) 1f else (toolbarPageIndex + 1).toFloat() / totalPages.toFloat()
                    val bookmarkOnToolbarPage = remember(bookmarks, toolbarPageIndex, activePaginated) {
                        bookmarks.firstOrNull { activePaginated.pageForLocator(it.locator) == toolbarPageIndex }
                    }
                    val defaultBmTitle = stringResource(R.string.bookmark_default_title, toolbarPageIndex + 1)
                    ReaderTopToolbar(
                        palette = palette,
                        isQuickSettingsOpen = showQuickSettings,
                        hasBookmarkOnPage = bookmarkOnToolbarPage != null,
                        onBack = onBack,
                        onOpenSearch = {
                            showChrome = false
                            showQuickSettings = false
                            showInBookSearch = true
                        },
                        onToggleQuickSettings = {
                            showQuickSettings = !showQuickSettings
                        },
                        onOpenLists = {
                            showChrome = false
                            showQuickSettings = false
                            openListsTab = ReaderListsTab.TOC
                        },
                        onToggleBookmark = {
                            val snippet = toolbarPage.slices.firstOrNull { it.text.isNotBlank() }
                                ?.text?.take(120).orEmpty()
                            onToggleBookmark(
                                bookmarkOnToolbarPage?.id,
                                defaultBmTitle,
                                toolbarPage.chapterTitle,
                                snippet,
                                toolbarPage.startLocator,
                                toolbarProgress,
                            )
                        },
                    )
                }

                // Bottom Scrubber Sheet (visible when Chrome is open and Quick Settings is closed)
                AnimatedVisibility(
                    visible = showChrome && !showQuickSettings,
                    enter = slideInVertically { it } + fadeIn(),
                    exit = slideOutVertically { it } + fadeOut(),
                    modifier = Modifier.align(Alignment.BottomCenter),
                ) {
                    val scrubberPageIndex = resolveCurrentPageIndex()
                    val scrubberPage = activePaginated.pages[scrubberPageIndex]
                    ReaderBottomScrubber(
                        palette = palette,
                        bookTitle = document.metadata.title,
                        chapterTitle = scrubberPage.chapterTitle ?: document.metadata.title,
                        currentPageOneBased = scrubberPageIndex + 1,
                        totalPages = totalPages,
                        pagesLeftInChapter = scrubberPage.pagesLeftInChapter,
                        returnToPageOneBased = scrubOriginPageOneBased,
                        onScrubToPage = { targetOneBased ->
                            if (scrubOriginPageOneBased == null) {
                                scrubOriginPageOneBased = scrubberPageIndex + 1
                            }
                            val idx = (targetOneBased - 1).coerceIn(0, totalPages - 1)
                            val loc = activePaginated.pages[idx].startLocator
                            jumpToLocator(loc)
                        },
                        onReturnToOriginPage = {
                            val origin = scrubOriginPageOneBased ?: return@ReaderBottomScrubber
                            scrubOriginPageOneBased = null
                            val idx = (origin - 1).coerceIn(0, totalPages - 1)
                            jumpToLocator(activePaginated.pages[idx].startLocator)
                        },
                    )
                }

                // Compact Quick Settings Panel (matches ref_06_reader_settings.png)
                AnimatedVisibility(
                    visible = showQuickSettings,
                    enter = slideInVertically { it } + fadeIn(),
                    exit = slideOutVertically { it } + fadeOut(),
                    modifier = Modifier.align(Alignment.BottomCenter),
                ) {
                    ReaderQuickSettingsPanel(
                        palette = palette,
                        settings = settings,
                        availableFonts = availableFonts,
                        showPublisherTypographyToggle = effectiveFormat == BookFormat.EPUB,
                        resolveFontFamily = fontRegistry?.let { reg -> reg::resolveComposeFontFamily },
                        onUpdateSettings = onUpdateSettings,
                        onOpenFullSettings = {
                            showQuickSettings = false
                            showChrome = false
                            showFullSettings = true
                        },
                    )
                }
            }

            // Full Reader Settings Screen
            if (showFullSettings) {
                FullReaderSettingsOverlay(
                    palette = palette,
                    settings = settings,
                    availableFonts = availableFonts,
                    resolveFontFamily = fontRegistry?.let { reg -> reg::resolveComposeFontFamily },
                    onUpdateSettings = onUpdateSettings,
                    onImportCustomFont = onImportCustomFont,
                    onResetSettings = onResetSettings,
                    onClose = { showFullSettings = false },
                )
            }

            // 3-Tab TOC | BOOKMARKS | QUOTES Full-Screen Overlay
            openListsTab?.let { tab ->
                val listsPageIndex = resolveCurrentPageIndex()
                val bookTitleTocLabel = remember(document) {
                    (document.primaryBody.blocks.firstOrNull() as? BlockNode.SectionTitleBlock)
                        ?.takeIf { it.sectionId == "__book_title__" }
                        ?.plainText
                }
                val activeTocIdx = remember(document.toc, listsPageIndex, activePaginated) {
                    var best = -1
                    document.toc.forEachIndexed { idx, _ ->
                        val startP = (activePaginated.tocPageNumbers[idx] ?: 1) - 1
                        if (startP <= listsPageIndex) best = idx
                    }
                    best
                }

                TocBookmarksQuotesOverlay(
                    palette = palette,
                    initialTab = tab,
                    toc = document.toc,
                    tocPageNumbers = activePaginated.tocPageNumbers,
                    activeChapterIndex = activeTocIdx,
                    bookTitleFirstPageEntry = bookTitleTocLabel,
                    currentPageOneBased = listsPageIndex + 1,
                    bookmarks = bookmarks,
                    quotes = quotes,
                    pageForLocator = { activePaginated.pageForLocator(it) },
                    onJumpToLocator = { jumpToLocator(it) },
                    onRenameBookmark = onRenameBookmark,
                    onDeleteBookmark = onDeleteBookmark,
                    onEditQuote = { q ->
                        val full = document.primaryBody.blocks.getOrNull(q.startLocator.blockIndex)?.plainText ?: q.selectedText
                        selectionRequest = SelectionRequest(
                            blockIndex = q.startLocator.blockIndex,
                            fullBlockText = full,
                            initialStart = q.startLocator.charOffset.coerceIn(0, (full.length - 1).coerceAtLeast(0)),
                            initialEnd = q.endLocator.charOffset.coerceIn(1, full.length.coerceAtLeast(1)),
                            existingQuote = q,
                        )
                    },
                    onDeleteQuote = onDeleteQuote,
                    onExportQuotes = onExportQuotes,
                    onClose = { openListsTab = null },
                )
            }

            // In-Book Full-Text Search Overlay
            if (showInBookSearch) {
                val hits = remember(document, inBookSearchQuery) {
                    InBookSearchEngine.search(document, inBookSearchQuery)
                }
                InBookSearchOverlay(
                    palette = palette,
                    query = inBookSearchQuery,
                    onQueryChange = { inBookSearchQuery = it },
                    hits = hits,
                    pageForLocator = { activePaginated.pageForLocator(it) },
                    onSelectHit = { jumpToLocator(it.locator) },
                    onClose = { showInBookSearch = false },
                )
            }

            // Inline Footnote Bottom Sheet
            activeFootnote?.let { fn ->
                FootnoteBottomSheet(
                    palette = palette,
                    footnote = fn,
                    onDismiss = { activeFootnoteId = null },
                    onOpenNestedFootnote = { nextNoteId ->
                        if (document.footnotes.containsKey(nextNoteId)) {
                            activeFootnoteId = nextNoteId
                        }
                    },
                    onJumpInternalLocator = { targetLoc ->
                        activeFootnoteId = null
                        jumpToLocator(targetLoc, recordOriginForReturn = true)
                    },
                )
            }

            // Selection & Highlight / Note / Dictionary Sheet
            selectionRequest?.let { req ->
                TextSelectionHighlightSheet(
                    palette = palette,
                    fullBlockText = req.fullBlockText,
                    initialStartOffset = req.initialStart,
                    initialEndOffset = req.initialEnd,
                    existingNote = req.existingQuote?.noteText,
                    initialColorHex = req.existingQuote?.colorHex ?: dev.vibecoder.folio.core.domain.FolioCustomSwatches.quoteHighlights.first(),
                    onSaveHighlight = { sOff, eOff, selText, hex, note ->
                        val existing = req.existingQuote
                        if (existing != null) {
                            onUpdateQuote(existing.id, note, hex)
                        } else {
                            val selPageIndex = resolveCurrentPageIndex()
                            val selPage = activePaginated.pages[selPageIndex]
                            val selProgress = if (totalPages <= 1) 1f else (selPageIndex + 1).toFloat() / totalPages.toFloat()
                            onAddQuote(
                                selPage.chapterTitle,
                                selText,
                                note,
                                hex,
                                BookLocator(0, req.blockIndex, sOff),
                                BookLocator(0, req.blockIndex, eOff),
                                selProgress,
                            )
                        }
                    },
                    onDismiss = { selectionRequest = null },
                )
            }

            // Full-Screen Zoomable Image Viewer
            activeZoomImage?.let { (path, caption) ->
                ZoomableImageOverlay(
                    palette = palette,
                    imagePath = path,
                    caption = caption,
                    onClose = { activeZoomImage = null },
                )
            }
        }
    }
}

private fun resolveFallbackStatusBarHeightPx(view: android.view.View): Int {
    return ViewCompat.getRootWindowInsets(view)
        ?.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.statusBars())
        ?.top ?: 0
}

private fun readCurrentSystemBrightness(context: Context, fallback: Float): Float {
    val activity = context as? Activity
    val winB = activity?.window?.attributes?.screenBrightness ?: -1f
    if (winB in 0.02f..1f) return winB
    return runCatching {
        val raw = Settings.System.getInt(
            context.contentResolver,
            Settings.System.SCREEN_BRIGHTNESS,
            (fallback * 255f).roundToInt(),
        )
        val normalized = if (raw > 255) raw / 4095f else raw / 255f
        normalized.coerceIn(0.02f, 1f)
    }.getOrElse { fallback.coerceIn(0.02f, 1f) }
}

internal enum class CanvasTapAction {
    DISMISS_QUICK_SETTINGS,
    TOGGLE_CHROME,
    NEXT_PAGE,
    PREV_PAGE,
}

internal fun resolveCanvasTapAction(
    tapX: Float,
    width: Float,
    pageTurnMode: PageTurnMode,
    invertTapZones: Boolean,
    showChrome: Boolean,
    showQuickSettings: Boolean,
): CanvasTapAction {
    if (showQuickSettings) return CanvasTapAction.DISMISS_QUICK_SETTINGS
    if (width <= 0f) return CanvasTapAction.TOGGLE_CHROME
    val nx = (tapX / width).coerceIn(0f, 1f)
    val inCenterStrip = nx in 0.30f..0.70f
    if (inCenterStrip || showChrome || pageTurnMode == PageTurnMode.SWIPE_ONLY) {
        return CanvasTapAction.TOGGLE_CHROME
    }
    val isLeftStrip = nx < 0.30f
    val goForward = if (invertTapZones) isLeftStrip else !isLeftStrip
    return if (goForward) CanvasTapAction.NEXT_PAGE else CanvasTapAction.PREV_PAGE
}

private fun handleCanvasZoneTap(
    tapX: Float,
    width: Float,
    settings: ReaderSettings,
    showChrome: Boolean,
    showQuickSettings: Boolean,
    onDismissQuickSettings: () -> Unit,
    onToggleChrome: () -> Unit,
    onNextPage: () -> Unit,
    onPrevPage: () -> Unit,
) {
    when (
        resolveCanvasTapAction(
            tapX = tapX,
            width = width,
            pageTurnMode = settings.pageTurnMode,
            invertTapZones = settings.invertTapZones,
            showChrome = showChrome,
            showQuickSettings = showQuickSettings,
        )
    ) {
        CanvasTapAction.DISMISS_QUICK_SETTINGS -> onDismissQuickSettings()
        CanvasTapAction.TOGGLE_CHROME -> onToggleChrome()
        CanvasTapAction.NEXT_PAGE -> onNextPage()
        CanvasTapAction.PREV_PAGE -> onPrevPage()
    }
}

@Composable
private fun ReaderRunningHeader(
    bookTitle: String,
    pagesLeftProvider: () -> Int,
    palette: ReaderPalette,
    sideMarginDp: Int,
    onTapHeader: () -> Unit,
) {
    val latestOnTapHeader by rememberUpdatedState(onTapHeader)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(26.dp)
            .pointerInput(Unit) {
                detectTapGestures { latestOnTapHeader() }
            }
            .padding(horizontal = sideMarginDp.dp),
    ) {
        Text(
            text = bookTitle,
            fontSize = 12.sp,
            color = palette.runningHeader,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(12.dp))
        ReaderPagesLeftLabel(
            pagesLeftProvider = pagesLeftProvider,
            color = palette.runningHeader,
        )
    }
}

@Composable
private fun ReaderPagesLeftLabel(
    pagesLeftProvider: () -> Int,
    color: Color,
) {
    Text(
        text = stringResource(R.string.reader_pages_left_chapter, pagesLeftProvider()),
        fontSize = 12.sp,
        color = color,
    )
}

@Composable
private fun ReaderBottomProgressBar(
    progressProvider: () -> Float,
    palette: ReaderPalette,
) {
    val trackColor = palette.divider
    val fillColor = palette.runningHeader
    Spacer(
        modifier = Modifier
            .fillMaxWidth()
            .height(2.dp)
            .drawBehind {
                drawRect(color = trackColor)
                val fraction = progressProvider().coerceIn(0.01f, 1f)
                drawRect(
                    color = fillColor,
                    size = androidx.compose.ui.geometry.Size(size.width * fraction, size.height),
                )
            },
    )
}

@Composable
private fun PaginatedPageColumns(
    page: ReflowPage,
    twoColumns: Boolean,
    extractedAssets: Map<String, String>,
    bookLang: String,
    bookCoverTitleBlockIndex: Int,
    palette: ReaderPalette,
    settings: ReaderSettings,
    bookFontFamily: FontFamily,
    typefaceResolver: ((String, Boolean, Boolean) -> Typeface?)?,
    quotesByBlock: Map<Int, List<QuoteNoteItem>>,
    onTapFootnote: (String) -> Unit,
    onTapInternalLink: (BookLocator) -> Unit,
    onTapImage: (String, String?) -> Unit,
    onZoneTap: (Float, Float) -> Unit,
    onLongPressSlice: (PageElementSlice, Int) -> Unit,
) {
    val containerCoordsRef = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val latestOnZoneTap by rememberUpdatedState(onZoneTap)
    val handleTapNonLink = remember {
        { rootPos: androidx.compose.ui.geometry.Offset ->
            val coords = containerCoordsRef[0]
            if (coords != null && coords.isAttached) {
                val originX = coords.positionInRoot().x
                val width = coords.size.width.toFloat()
                latestOnZoneTap(rootPos.x - originX, width)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onPlaced { containerCoordsRef[0] = it },
    ) {
        if (twoColumns) {
            val col0 = remember(page) { page.slices.filter { it.columnIndex == 0 } }
            val col1 = remember(page) { page.slices.filter { it.columnIndex == 1 } }
            val col0StandaloneImage = isSingleStandaloneImageColumn(col0)
            val col1StandaloneImage = isSingleStandaloneImageColumn(col1)
            Row(modifier = Modifier.fillMaxSize()) {
                Column(
                    verticalArrangement = if (col0StandaloneImage) Arrangement.Center else Arrangement.Top,
                    horizontalAlignment = if (col0StandaloneImage) Alignment.CenterHorizontally else Alignment.Start,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                ) {
                    RenderColumnSliceList(
                        slices = col0,
                        extractedAssets = extractedAssets,
                        bookLang = bookLang,
                        bookCoverTitleBlockIndex = bookCoverTitleBlockIndex,
                        palette = palette,
                        settings = settings,
                        bookFontFamily = bookFontFamily,
                        typefaceResolver = typefaceResolver,
                        quotesByBlock = quotesByBlock,
                        onTapFootnote = onTapFootnote,
                        onTapInternalLink = onTapInternalLink,
                        onTapImage = onTapImage,
                        onTapNonLink = handleTapNonLink,
                        onLongPressSlice = onLongPressSlice,
                    )
                }
                Spacer(Modifier.width(32.dp))
                Column(
                    verticalArrangement = if (col1StandaloneImage) Arrangement.Center else Arrangement.Top,
                    horizontalAlignment = if (col1StandaloneImage) Alignment.CenterHorizontally else Alignment.Start,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                ) {
                    RenderColumnSliceList(
                        slices = col1,
                        extractedAssets = extractedAssets,
                        bookLang = bookLang,
                        bookCoverTitleBlockIndex = bookCoverTitleBlockIndex,
                        palette = palette,
                        settings = settings,
                        bookFontFamily = bookFontFamily,
                        typefaceResolver = typefaceResolver,
                        quotesByBlock = quotesByBlock,
                        onTapFootnote = onTapFootnote,
                        onTapInternalLink = onTapInternalLink,
                        onTapImage = onTapImage,
                        onTapNonLink = handleTapNonLink,
                        onLongPressSlice = onLongPressSlice,
                    )
                }
            }
        } else {
            val singleStandaloneImage = isSingleStandaloneImageColumn(page.slices)
            Column(
                verticalArrangement = if (singleStandaloneImage) Arrangement.Center else Arrangement.Top,
                horizontalAlignment = if (singleStandaloneImage) Alignment.CenterHorizontally else Alignment.Start,
                modifier = Modifier.fillMaxSize(),
            ) {
                RenderColumnSliceList(
                    slices = page.slices,
                    extractedAssets = extractedAssets,
                    bookLang = bookLang,
                    bookCoverTitleBlockIndex = bookCoverTitleBlockIndex,
                    palette = palette,
                    settings = settings,
                    bookFontFamily = bookFontFamily,
                    typefaceResolver = typefaceResolver,
                    quotesByBlock = quotesByBlock,
                    onTapFootnote = onTapFootnote,
                    onTapInternalLink = onTapInternalLink,
                    onTapImage = onTapImage,
                    onTapNonLink = handleTapNonLink,
                    onLongPressSlice = onLongPressSlice,
                )
            }
        }
    }
}

@Composable
private fun RenderColumnSliceList(
    slices: List<PageElementSlice>,
    extractedAssets: Map<String, String>,
    bookLang: String,
    bookCoverTitleBlockIndex: Int,
    palette: ReaderPalette,
    settings: ReaderSettings,
    bookFontFamily: FontFamily,
    typefaceResolver: ((String, Boolean, Boolean) -> Typeface?)?,
    quotesByBlock: Map<Int, List<QuoteNoteItem>>,
    onTapFootnote: (String) -> Unit,
    onTapInternalLink: (BookLocator) -> Unit,
    onTapImage: (String, String?) -> Unit,
    onTapNonLink: (androidx.compose.ui.geometry.Offset) -> Unit,
    onLongPressSlice: (PageElementSlice, Int) -> Unit,
) {
    var i = 0
    while (i < slices.size) {
        val current = slices[i]
        if (current.kind == PageSliceKind.CALLOUT_KICKER || current.kind == PageSliceKind.CALLOUT_BODY) {
            var j = i + 1
            while (
                j < slices.size &&
                slices[j].blockIndex == current.blockIndex &&
                (slices[j].kind == PageSliceKind.CALLOUT_KICKER || slices[j].kind == PageSliceKind.CALLOUT_BODY)
            ) {
                j++
            }
            val group = slices.subList(i, j)
            RenderCalloutCardGroup(
                slices = group,
                bookLang = bookLang,
                palette = palette,
                settings = settings,
                typefaceResolver = typefaceResolver,
                quotesForBlock = quotesByBlock[current.blockIndex].orEmpty(),
                onTapFootnote = onTapFootnote,
                onTapInternalLink = onTapInternalLink,
                onTapNonLink = onTapNonLink,
                onLongPressSlice = onLongPressSlice,
            )
            i = j
        } else if (current.kind == PageSliceKind.FORMULA) {
            var j = i + 1
            while (
                j < slices.size &&
                slices[j].blockIndex == current.blockIndex &&
                slices[j].kind == PageSliceKind.FORMULA
            ) {
                j++
            }
            val group = slices.subList(i, j)
            RenderFormulaBlockGroup(
                slices = group,
                bookLang = bookLang,
                palette = palette,
                settings = settings,
                typefaceResolver = typefaceResolver,
                quotesForBlock = quotesByBlock[current.blockIndex].orEmpty(),
                onTapFootnote = onTapFootnote,
                onTapInternalLink = onTapInternalLink,
                onTapNonLink = onTapNonLink,
                onLongPressSlice = onLongPressSlice,
            )
            i = j
        } else if (current.kind == PageSliceKind.CODE_LINE) {
            var j = i + 1
            while (
                j < slices.size &&
                slices[j].kind == PageSliceKind.CODE_LINE &&
                !(slices[j].isContainerStart && slices[j].blockIndex != slices[j - 1].blockIndex)
            ) {
                j++
            }
            val group = slices.subList(i, j)
            RenderCodeCardGroup(
                slices = group,
                bookLang = bookLang,
                palette = palette,
                settings = settings,
                typefaceResolver = typefaceResolver,
                quotesByBlock = quotesByBlock,
                onTapFootnote = onTapFootnote,
                onTapInternalLink = onTapInternalLink,
                onTapNonLink = onTapNonLink,
                onLongPressSlice = onLongPressSlice,
            )
            i = j
        } else {
            RenderPageSliceItem(
                slice = current,
                extractedAssets = extractedAssets,
                bookLang = bookLang,
                bookCoverTitleBlockIndex = bookCoverTitleBlockIndex,
                palette = palette,
                settings = settings,
                bookFontFamily = bookFontFamily,
                typefaceResolver = typefaceResolver,
                quotesForBlock = quotesByBlock[current.blockIndex].orEmpty(),
                onTapFootnote = onTapFootnote,
                onTapInternalLink = onTapInternalLink,
                onTapImage = onTapImage,
                onTapNonLink = onTapNonLink,
                onLongPressSlice = { ch -> onLongPressSlice(current, ch) },
            )
            i++
        }
    }
}

@Composable
private fun RenderCodeCardGroup(
    slices: List<PageElementSlice>,
    bookLang: String,
    palette: ReaderPalette,
    settings: ReaderSettings,
    typefaceResolver: ((String, Boolean, Boolean) -> Typeface?)?,
    quotesByBlock: Map<Int, List<QuoteNoteItem>>,
    onTapFootnote: (String) -> Unit,
    onTapInternalLink: (BookLocator) -> Unit,
    onTapNonLink: (androidx.compose.ui.geometry.Offset) -> Unit,
    onLongPressSlice: (PageElementSlice, Int) -> Unit,
) {
    if (slices.isEmpty()) return
    val density = LocalDensity.current
    val outerTopDp = with(density) { slices.first().topGapPx.toDp() }
    val outerBottomDp = with(density) { slices.last().bottomGapPx.toDp() }
    val topEndRadius = if (slices.first().isContainerStart) CodeBlockMetrics.CORNER_RADIUS_DP.dp else 0.dp
    val bottomEndRadius = if (slices.last().isContainerEnd) CodeBlockMetrics.CORNER_RADIUS_DP.dp else 0.dp
    val cardShape = RoundedCornerShape(
        topStart = 0.dp,
        bottomStart = 0.dp,
        topEnd = topEndRadius,
        bottomEnd = bottomEndRadius,
    )
    val barWidthPx = with(density) { CodeBlockMetrics.BAR_WIDTH_DP.dp.toPx() }
    val barColor = palette.codeCardBar
    val bgColor = palette.codeCardBackground
    val borderColor = palette.codeCardBorder

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = outerTopDp, bottom = outerBottomDp)
            .clip(cardShape)
            .background(bgColor)
            .then(
                if (borderColor != null) {
                    Modifier.border(1.dp, borderColor, cardShape)
                } else {
                    Modifier
                },
            )
            .drawBehind {
                drawRect(
                    color = barColor,
                    topLeft = androidx.compose.ui.geometry.Offset.Zero,
                    size = androidx.compose.ui.geometry.Size(barWidthPx, size.height),
                )
            }
            .padding(
                start = CodeBlockMetrics.CONTENT_START_FROM_CARD_LEFT_DP.dp,
                end = CodeBlockMetrics.CONTENT_END_DP.dp,
            ),
    ) {
        slices.forEachIndexed { idx, slice ->
            val innerTopDp = with(density) {
                ((if (idx == 0) 0 else slice.topGapPx) + slice.boxTopPadPx).toDp()
            }
            val innerBottomDp = with(density) {
                (slice.boxBottomPadPx + (if (idx == slices.lastIndex) 0 else slice.bottomGapPx)).toDp()
            }
            if (slice.text.all { it == '\u00A0' || it == ' ' }) {
                val blankH = if (slice.heightPx > 0) {
                    with(density) { slice.heightPx.toDp() }
                } else {
                    (settings.fontSizeSp * 0.55f).dp
                }
                Spacer(Modifier.height(innerTopDp + blankH + innerBottomDp))
            } else {
                RenderCodeLineSliceInsideCard(
                    slice = slice,
                    innerTopDp = innerTopDp,
                    innerBottomDp = innerBottomDp,
                    bookLang = bookLang,
                    palette = palette,
                    settings = settings,
                    typefaceResolver = typefaceResolver,
                    quotesForBlock = quotesByBlock[slice.blockIndex].orEmpty(),
                    onTapFootnote = onTapFootnote,
                    onTapInternalLink = onTapInternalLink,
                    onTapNonLink = onTapNonLink,
                    onLongPressSlice = { charOff -> onLongPressSlice(slice, charOff) },
                )
            }
        }
    }
}

@Composable
private fun RenderCodeLineSliceInsideCard(
    slice: PageElementSlice,
    innerTopDp: androidx.compose.ui.unit.Dp,
    innerBottomDp: androidx.compose.ui.unit.Dp,
    bookLang: String,
    palette: ReaderPalette,
    settings: ReaderSettings,
    typefaceResolver: ((String, Boolean, Boolean) -> Typeface?)?,
    quotesForBlock: List<QuoteNoteItem>,
    onTapFootnote: (String) -> Unit,
    onTapInternalLink: (BookLocator) -> Unit,
    onTapNonLink: (androidx.compose.ui.geometry.Offset) -> Unit,
    onLongPressSlice: (Int) -> Unit,
) {
    val density = LocalDensity.current
    val fontScale = slice.overrideFontScale?.coerceIn(0.45f, 1.80f) ?: CodeBlockMetrics.FONT_SIZE_SCALE
    val effectiveLineMult = slice.overrideLineHeightMultiplier?.coerceIn(1.0f, 2.2f)
        ?: CodeBlockMetrics.resolveEffectiveLineSpacing(settings.lineSpacingMultiplier)
    val effectiveFontSp = (settings.fontSizeSp * fontScale).sp
    val lineHeightSp = (settings.fontSizeSp * fontScale * effectiveLineMult).sp
    val fontSizePx = with(density) { effectiveFontSp.toPx() }
    val lineHeightPx = ceil(with(density) { lineHeightSp.toPx() }).toInt().coerceAtLeast(12)

    val highlightRanges = remember(slice, palette.isDarkCanvas, quotesForBlock) {
        val len = slice.text.length
        val highlightAlpha = if (palette.isDarkCanvas) 0.40f else 0.32f
        quotesForBlock.mapNotNull { q ->
            val relStart = (q.startLocator.charOffset - slice.startOffset).coerceIn(0, len)
            val relEnd = (q.endLocator.charOffset - slice.startOffset).coerceIn(relStart, len)
            if (relEnd > relStart) {
                HighlightRange(
                    start = relStart,
                    end = relEnd,
                    colorArgb = Color(q.colorHex).copy(alpha = highlightAlpha).toArgb(),
                )
            } else {
                null
            }
        }
    }

    val renderedLayoutRef = remember { arrayOfNulls<FolioRenderedTextLayout>(1) }
    val textCoordsRef = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val uriHandler = LocalUriHandler.current
    val latestOnTapFootnote by rememberUpdatedState(onTapFootnote)
    val latestOnTapInternalLink by rememberUpdatedState(onTapInternalLink)
    val latestOnTapNonLink by rememberUpdatedState(onTapNonLink)
    val latestOnLongPressSlice by rememberUpdatedState(onLongPressSlice)

    val interactiveModifier = Modifier
        .onPlaced { textCoordsRef[0] = it }
        .pointerInput(slice.text, slice.spans, slice) {
            detectTapGestures(
                onTap = { tapPos ->
                    val layout = renderedLayoutRef[0]
                    if (layout != null) {
                        val offset = layout.getOffsetForPosition(tapPos.x, tapPos.y)
                        val hitNote = slice.spans.firstOrNull { sp ->
                            sp.type == SpanStyleType.FOOTNOTE_REF &&
                                !sp.targetId.isNullOrBlank() &&
                                offset >= (sp.start - 3) &&
                                offset <= (sp.end + 3)
                        }
                        if (hitNote != null) {
                            latestOnTapFootnote(hitNote.targetId!!)
                            return@detectTapGestures
                        }
                        if (layout.isWithinLineBounds(tapPos.x, tapPos.y)) {
                            val hitInternal = slice.spans.firstOrNull { sp ->
                                sp.type == SpanStyleType.INTERNAL_LINK &&
                                    offset >= sp.start &&
                                    offset <= sp.end
                            }
                            val targetLocator = BookLocator.decodeTargetId(hitInternal?.targetId)
                            if (targetLocator != null) {
                                latestOnTapInternalLink(targetLocator)
                                return@detectTapGestures
                            }
                            val hitLink = slice.spans.firstOrNull { sp ->
                                sp.type == SpanStyleType.LINK &&
                                    offset >= sp.start &&
                                    offset <= sp.end
                            }
                            val url = hitLink?.targetId.normalizeExternalHttpUrl()
                            if (url != null) {
                                runCatching { uriHandler.openUri(url) }
                                return@detectTapGestures
                            }
                        }
                    }
                    val origin = textCoordsRef[0]?.takeIf { it.isAttached }?.positionInRoot()
                        ?: androidx.compose.ui.geometry.Offset.Zero
                    latestOnTapNonLink(origin + tapPos)
                },
                onLongPress = { longPos ->
                    val clampedLocal = (renderedLayoutRef[0]?.getOffsetForPosition(longPos.x, longPos.y) ?: 0)
                        .coerceIn(0, (slice.text.length - 1).coerceAtLeast(0))
                    latestOnLongPressSlice(clampedLocal)
                },
            )
        }

    FolioRichText(
        rawText = slice.text,
        spans = slice.spans,
        highlights = highlightRanges,
        fontFamilyName = CodeBlockMetrics.MONOSPACE_FONT_FAMILY,
        fontSizePx = fontSizePx,
        lineHeightPx = lineHeightPx,
        bold = false,
        italic = false,
        monospace = true,
        centered = false,
        justified = false,
        hyphenation = false,
        firstLineIndentPx = 0,
        startsParagraph = slice.startsParagraph,
        justifyLastLine = false,
        endsWithAutoHyphen = false,
        bookLang = bookLang,
        textColorArgb = palette.bodyText.toArgb(),
        linkColorArgb = palette.linkAccent.toArgb(),
        typefaceResolver = typefaceResolver,
        codePalette = palette.codeSyntaxArgb,
        onLayoutBuilt = { renderedLayoutRef[0] = it },
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = innerTopDp, bottom = innerBottomDp)
            .then(interactiveModifier),
    )
}

@Composable
private fun RenderCalloutCardGroup(
    slices: List<PageElementSlice>,
    bookLang: String,
    palette: ReaderPalette,
    settings: ReaderSettings,
    typefaceResolver: ((String, Boolean, Boolean) -> Typeface?)?,
    quotesForBlock: List<QuoteNoteItem>,
    onTapFootnote: (String) -> Unit,
    onTapInternalLink: (BookLocator) -> Unit,
    onTapNonLink: (androidx.compose.ui.geometry.Offset) -> Unit,
    onLongPressSlice: (PageElementSlice, Int) -> Unit,
) {
    if (slices.isEmpty()) return
    val density = LocalDensity.current
    val outerTopDp = with(density) { slices.first().topGapPx.toDp() }
    val outerBottomDp = with(density) { slices.last().bottomGapPx.toDp() }
    val topEndRadius = if (slices.first().isContainerStart) CalloutMetrics.CORNER_RADIUS_DP.dp else 0.dp
    val bottomEndRadius = if (slices.last().isContainerEnd) CalloutMetrics.CORNER_RADIUS_DP.dp else 0.dp
    val cardShape = RoundedCornerShape(
        topStart = 0.dp,
        bottomStart = 0.dp,
        topEnd = topEndRadius,
        bottomEnd = bottomEndRadius,
    )
    val barWidthPx = with(density) { CalloutMetrics.BAR_WIDTH_DP.dp.toPx() }
    val accentColor = palette.calloutAccent
    val bgColor = palette.calloutBackground

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = outerTopDp, bottom = outerBottomDp)
            .clip(cardShape)
            .background(bgColor)
            .drawBehind {
                drawRect(
                    color = accentColor,
                    topLeft = androidx.compose.ui.geometry.Offset.Zero,
                    size = androidx.compose.ui.geometry.Size(barWidthPx, size.height),
                )
            }
            .padding(
                start = CalloutMetrics.CONTENT_START_FROM_CARD_LEFT_DP.dp,
                end = CalloutMetrics.CONTENT_END_DP.dp,
            ),
    ) {
        slices.forEach { slice ->
            RenderEditorialContainerChildSlice(
                slice = slice,
                bookLang = bookLang,
                palette = palette,
                settings = settings,
                typefaceResolver = typefaceResolver,
                quotesForBlock = quotesForBlock,
                onTapFootnote = onTapFootnote,
                onTapInternalLink = onTapInternalLink,
                onTapNonLink = onTapNonLink,
                onLongPressSlice = { charOff -> onLongPressSlice(slice, charOff) },
            )
        }
    }
}

@Composable
private fun RenderFormulaBlockGroup(
    slices: List<PageElementSlice>,
    bookLang: String,
    palette: ReaderPalette,
    settings: ReaderSettings,
    typefaceResolver: ((String, Boolean, Boolean) -> Typeface?)?,
    quotesForBlock: List<QuoteNoteItem>,
    onTapFootnote: (String) -> Unit,
    onTapInternalLink: (BookLocator) -> Unit,
    onTapNonLink: (androidx.compose.ui.geometry.Offset) -> Unit,
    onLongPressSlice: (PageElementSlice, Int) -> Unit,
) {
    if (slices.isEmpty()) return
    val density = LocalDensity.current
    val outerTopDp = with(density) { slices.first().topGapPx.toDp() }
    val outerBottomDp = with(density) { slices.last().bottomGapPx.toDp() }
    val barStartX = FormulaMetrics.outerStartPx(density.density).toFloat()
    val barWidthPx = with(density) { FormulaMetrics.BAR_WIDTH_DP.dp.toPx() }
    val accentColor = palette.calloutAccent

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = outerTopDp, bottom = outerBottomDp)
            .drawBehind {
                drawRect(
                    color = accentColor,
                    topLeft = androidx.compose.ui.geometry.Offset(barStartX, 0f),
                    size = androidx.compose.ui.geometry.Size(barWidthPx, size.height),
                )
            }
            .padding(
                start = FormulaMetrics.CONTENT_START_FROM_COLUMN_LEFT_DP.dp,
                end = FormulaMetrics.CONTENT_END_DP.dp,
            ),
    ) {
        slices.forEach { slice ->
            RenderEditorialContainerChildSlice(
                slice = slice,
                bookLang = bookLang,
                palette = palette,
                settings = settings,
                typefaceResolver = typefaceResolver,
                quotesForBlock = quotesForBlock,
                onTapFootnote = onTapFootnote,
                onTapInternalLink = onTapInternalLink,
                onTapNonLink = onTapNonLink,
                onLongPressSlice = { charOff -> onLongPressSlice(slice, charOff) },
            )
        }
    }
}

@Composable
private fun RenderEditorialContainerChildSlice(
    slice: PageElementSlice,
    bookLang: String,
    palette: ReaderPalette,
    settings: ReaderSettings,
    typefaceResolver: ((String, Boolean, Boolean) -> Typeface?)?,
    quotesForBlock: List<QuoteNoteItem>,
    onTapFootnote: (String) -> Unit,
    onTapInternalLink: (BookLocator) -> Unit,
    onTapNonLink: (androidx.compose.ui.geometry.Offset) -> Unit,
    onLongPressSlice: (Int) -> Unit,
) {
    if (slice.text.isEmpty()) return
    val density = LocalDensity.current
    val leadingTrimChars = if (
        (slice.kind == PageSliceKind.CALLOUT_BODY || slice.kind == PageSliceKind.FORMULA) &&
        slice.text.startsWith("\n")
    ) {
        1
    } else {
        0
    }
    val rawSliceText = remember(slice, leadingTrimChars) {
        if (leadingTrimChars > 0) slice.text.substring(leadingTrimChars) else slice.text
    }
    if (rawSliceText.isEmpty()) return

    val shiftedSpans = remember(slice, leadingTrimChars) {
        val len = rawSliceText.length
        if (leadingTrimChars > 0 && slice.spans.isNotEmpty()) {
            slice.spans.mapNotNull { sp ->
                val s = (sp.start - leadingTrimChars).coerceIn(0, len)
                val e = (sp.end - leadingTrimChars).coerceIn(s, len)
                if (e > s) sp.copy(start = s, end = e) else null
            }
        } else {
            slice.spans
        }
    }
    val highlightRanges = remember(slice, palette.isDarkCanvas, quotesForBlock, leadingTrimChars) {
        val len = rawSliceText.length
        val highlightAlpha = if (palette.isDarkCanvas) 0.40f else 0.32f
        quotesForBlock.mapNotNull { q ->
            val relStart = (q.startLocator.charOffset - slice.startOffset - leadingTrimChars).coerceIn(0, len)
            val relEnd = (q.endLocator.charOffset - slice.startOffset - leadingTrimChars).coerceIn(relStart, len)
            if (relEnd > relStart) {
                HighlightRange(
                    start = relStart,
                    end = relEnd,
                    colorArgb = Color(q.colorHex).copy(alpha = highlightAlpha).toArgb(),
                )
            } else {
                null
            }
        }
    }

    val isKicker = slice.kind == PageSliceKind.CALLOUT_KICKER
    val isFormula = slice.kind == PageSliceKind.FORMULA

    val effectiveFontSpVal = when {
        isKicker -> CalloutMetrics.kickerFontSizeSp(settings.fontSizeSp)
        isFormula -> settings.fontSizeSp * FormulaMetrics.FONT_SIZE_SCALE
        else -> settings.fontSizeSp * CalloutMetrics.BODY_FONT_SCALE
    }
    val effectiveLineMult = when {
        isKicker -> CalloutMetrics.KICKER_LINE_HEIGHT_MULT
        isFormula -> {
            val rawMult = slice.overrideLineHeightMultiplier?.coerceIn(1.0f, 2.2f) ?: settings.lineSpacingMultiplier
            FormulaMetrics.effectiveLineSpacing(rawMult)
        }
        else -> slice.overrideLineHeightMultiplier?.coerceIn(1.0f, 2.2f) ?: settings.lineSpacingMultiplier
    }
    val effectiveFontFamilyName = when {
        isKicker -> CalloutMetrics.KICKER_FONT_FAMILY
        else -> slice.overrideFontFamily ?: settings.fontFamily
    }
    val fontSizePx = with(density) { effectiveFontSpVal.sp.toPx() }
    val lineHeightPx = ceil(with(density) { (effectiveFontSpVal * effectiveLineMult).sp.toPx() })
        .roundToInt()
        .coerceAtLeast(12)
    val shouldJustify = !isKicker && !isFormula && settings.justified
    val allowHyphenation = !isKicker && !isFormula && settings.hyphenation
    val justifyLastLine = shouldJustify &&
        slice.continuesOnNextPage &&
        rawSliceText.isNotBlank() &&
        !rawSliceText.trimEnd(' ', '\t').endsWith('\n')
    val letterSpacingEm = if (isKicker) CalloutMetrics.KICKER_LETTER_SPACING_EM else 0f
    val textColorArgb = if (isKicker) palette.calloutAccent.toArgb() else palette.bodyText.toArgb()
    val linkColorArgb = if (isKicker) palette.calloutAccent.toArgb() else palette.linkAccent.toArgb()

    val boxTopPadDp = with(density) { slice.boxTopPadPx.toDp() }
    val boxBottomPadDp = with(density) { slice.boxBottomPadPx.toDp() }

    val renderedLayoutRef = remember { arrayOfNulls<FolioRenderedTextLayout>(1) }
    val textCoordsRef = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val uriHandler = LocalUriHandler.current

    val latestOnTapFootnote by rememberUpdatedState(onTapFootnote)
    val latestOnTapInternalLink by rememberUpdatedState(onTapInternalLink)
    val latestOnTapNonLink by rememberUpdatedState(onTapNonLink)
    val latestOnLongPressSlice by rememberUpdatedState(onLongPressSlice)

    val interactiveModifier = Modifier
        .onPlaced { textCoordsRef[0] = it }
        .pointerInput(rawSliceText, shiftedSpans, slice, leadingTrimChars) {
            detectTapGestures(
                onTap = { tapPos ->
                    val layout = renderedLayoutRef[0]
                    if (layout != null) {
                        val offset = layout.getOffsetForPosition(tapPos.x, tapPos.y)
                        val hitNote = shiftedSpans.firstOrNull { sp ->
                            sp.type == SpanStyleType.FOOTNOTE_REF &&
                                !sp.targetId.isNullOrBlank() &&
                                offset >= (sp.start - 3) &&
                                offset <= (sp.end + 3)
                        }
                        if (hitNote != null) {
                            latestOnTapFootnote(hitNote.targetId!!)
                            return@detectTapGestures
                        }
                        if (layout.isWithinLineBounds(tapPos.x, tapPos.y)) {
                            val hitInternal = shiftedSpans.firstOrNull { sp ->
                                sp.type == SpanStyleType.INTERNAL_LINK &&
                                    offset >= sp.start &&
                                    offset <= sp.end
                            }
                            val targetLocator = BookLocator.decodeTargetId(hitInternal?.targetId)
                            if (targetLocator != null) {
                                latestOnTapInternalLink(targetLocator)
                                return@detectTapGestures
                            }
                            val hitLink = shiftedSpans.firstOrNull { sp ->
                                sp.type == SpanStyleType.LINK &&
                                    offset >= sp.start &&
                                    offset <= sp.end
                            }
                            val url = hitLink?.targetId.normalizeExternalHttpUrl()
                            if (url != null) {
                                runCatching { uriHandler.openUri(url) }
                                return@detectTapGestures
                            }
                        }
                    }
                    val origin = textCoordsRef[0]?.takeIf { it.isAttached }?.positionInRoot()
                        ?: androidx.compose.ui.geometry.Offset.Zero
                    latestOnTapNonLink(origin + tapPos)
                },
                onLongPress = { longPos ->
                    val clampedLocal = (renderedLayoutRef[0]?.getOffsetForPosition(longPos.x, longPos.y) ?: 0)
                        .coerceIn(0, (rawSliceText.length - 1).coerceAtLeast(0))
                    val charOff = clampedLocal + leadingTrimChars
                    latestOnLongPressSlice(charOff)
                },
            )
        }

    FolioRichText(
        rawText = rawSliceText,
        spans = shiftedSpans,
        highlights = highlightRanges,
        fontFamilyName = effectiveFontFamilyName,
        fontSizePx = fontSizePx,
        lineHeightPx = lineHeightPx,
        bold = isKicker,
        italic = false,
        monospace = false,
        centered = false,
        alignEnd = false,
        justified = shouldJustify,
        hyphenation = allowHyphenation,
        firstLineIndentPx = 0,
        startsParagraph = slice.startsParagraph,
        justifyLastLine = justifyLastLine,
        endsWithAutoHyphen = slice.endsWithAutoHyphen,
        bookLang = bookLang,
        textColorArgb = textColorArgb,
        linkColorArgb = linkColorArgb,
        typefaceResolver = typefaceResolver,
        onLayoutBuilt = { renderedLayoutRef[0] = it },
        letterSpacingEm = letterSpacingEm,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = boxTopPadDp, bottom = boxBottomPadDp)
            .then(interactiveModifier),
    )
}

private fun isSingleStandaloneImageColumn(slices: List<PageElementSlice>): Boolean {
    var imageCount = 0
    for (s in slices) {
        when {
            s.kind == PageSliceKind.IMAGE -> imageCount++
            s.kind == PageSliceKind.EMPTY_LINE && s.heightPx == 0 -> Unit
            else -> return false
        }
    }
    return imageCount == 1
}

private fun isCiteCalloutSlice(slice: PageElementSlice): Boolean =
    slice.kind == PageSliceKind.QUOTE || (slice.kind == PageSliceKind.SUBTITLE && slice.inCite)

@Composable
private fun RenderPageSliceItem(
    slice: PageElementSlice,
    extractedAssets: Map<String, String>,
    bookLang: String,
    bookCoverTitleBlockIndex: Int,
    palette: ReaderPalette,
    settings: ReaderSettings,
    bookFontFamily: FontFamily,
    typefaceResolver: ((String, Boolean, Boolean) -> Typeface?)?,
    quotesForBlock: List<QuoteNoteItem>,
    onTapFootnote: (String) -> Unit,
    onTapInternalLink: (BookLocator) -> Unit,
    onTapImage: (String, String?) -> Unit,
    onTapNonLink: (androidx.compose.ui.geometry.Offset) -> Unit,
    onLongPressSlice: (Int) -> Unit,
    scrollContentWidthDp: Dp = 0.dp,
    scrollImageMaxHeightDp: Dp = 320.dp,
) {
    val density = LocalDensity.current
    val topGapDp = with(density) { slice.topGapPx.toDp() }
    val bottomGapDp = with(density) { slice.bottomGapPx.toDp() }

    when (slice.kind) {
        PageSliceKind.EMPTY_LINE -> {
            if (slice.heightPx > 0) {
                Spacer(Modifier.height(with(density) { slice.heightPx.toDp() }))
            }
        }

        PageSliceKind.IMAGE -> {
            val path = slice.imageId?.let { id ->
                extractedAssets[id]
                    ?: extractedAssets.entries.firstOrNull { it.key.equals(id, true) }?.value
            }
            val bmp = rememberOfflineBitmap(path)
            if (bmp != null && path != null) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onTapImage(path, slice.imageCaption) }
                        .padding(top = topGapDp, bottom = bottomGapDp),
                ) {
                    val imgModifier = if (slice.imageHeightPx > 0) {
                        Modifier
                            .fillMaxWidth()
                            .height(with(density) { slice.imageHeightPx.toDp() })
                    } else if (bmp.width > 0 && bmp.height > 0 && scrollContentWidthDp > 0.dp) {
                        val naturalFittedDp = scrollContentWidthDp * (bmp.height.toFloat() / bmp.width.toFloat())
                        val resolvedHeightDp =
                            naturalFittedDp.coerceIn(72.dp, scrollImageMaxHeightDp.coerceAtLeast(72.dp))
                        Modifier
                            .fillMaxWidth()
                            .height(resolvedHeightDp)
                    } else {
                        val ratio = if (bmp.width > 0 && bmp.height > 0) {
                            (bmp.width.toFloat() / bmp.height.toFloat()).coerceIn(0.4f, 4.0f)
                        } else {
                            1.5f
                        }
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 72.dp, max = scrollImageMaxHeightDp.coerceAtLeast(72.dp))
                            .aspectRatio(ratio)
                    }
                    Image(
                        bitmap = bmp,
                        contentDescription = slice.imageCaption,
                        contentScale = ContentScale.Fit,
                        modifier = imgModifier,
                    )
                    if (!slice.imageCaption.isNullOrBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = slice.imageCaption!!,
                            fontFamily = bookFontFamily,
                            fontSize = (settings.fontSizeSp * 0.8f).sp,
                            lineHeight = (settings.fontSizeSp * 0.8f * 1.25f).sp,
                            fontStyle = FontStyle.Italic,
                            color = palette.runningHeader,
                            textAlign = TextAlign.Center,
                            style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
                        )
                    }
                }
            } else if (slice.heightPx > 0) {
                Spacer(
                    Modifier.height(
                        with(density) { (slice.topGapPx + slice.heightPx + slice.bottomGapPx).toDp() },
                    ),
                )
            }
        }

        PageSliceKind.TABLE -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = topGapDp, bottom = bottomGapDp)
                    .border(1.dp, palette.divider, RoundedCornerShape(6.dp)),
            ) {
                slice.tableRows.forEachIndexed { rIdx, row ->
                    if (rIdx > 0) HorizontalDivider(color = palette.divider)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (rIdx == 0) palette.activeTocRowFill.copy(alpha = 0.5f) else Color.Transparent)
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                    ) {
                        row.cells.forEach { cell ->
                            Text(
                                text = cell.content.text,
                                fontSize = (settings.fontSizeSp * 0.85f).sp,
                                fontWeight = if (cell.isHeader) FontWeight.Bold else FontWeight.Normal,
                                color = palette.bodyText,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 4.dp),
                            )
                        }
                    }
                }
            }
        }

        else -> {
            if (slice.kind == PageSliceKind.CODE_LINE) {
                RenderCodeCardGroup(
                    slices = listOf(slice),
                    bookLang = bookLang,
                    palette = palette,
                    settings = settings,
                    typefaceResolver = typefaceResolver,
                    quotesByBlock = if (quotesForBlock.isEmpty()) emptyMap() else mapOf(slice.blockIndex to quotesForBlock),
                    onTapFootnote = onTapFootnote,
                    onTapInternalLink = onTapInternalLink,
                    onTapNonLink = onTapNonLink,
                    onLongPressSlice = { _, off -> onLongPressSlice(off) },
                )
                return
            }
            if (slice.text.isEmpty()) return

            // Blank NBSP-only code spacer line: render clean vertical spacer (no tick mark or box!)
            if (slice.kind == PageSliceKind.CODE_LINE && slice.text.all { it == '\u00A0' || it == ' ' }) {
                val spacerH = if (slice.heightPx > 0) {
                    with(density) { slice.heightPx.toDp() }
                } else {
                    (settings.fontSizeSp * 0.55f).dp
                }
                Spacer(Modifier.height(spacerH))
                return
            }

            val useHangingListSlot = slice.kind == PageSliceKind.LIST &&
                slice.listMarker != null &&
                slice.listMarkerSlotPx > 0
            val leadingTrimChars = when {
                useHangingListSlot && slice.listMarkerPrefixLen > 0 ->
                    slice.listMarkerPrefixLen.coerceAtMost(slice.text.length)
                (slice.kind == PageSliceKind.EPIGRAPH_AUTHOR || slice.kind == PageSliceKind.QUOTE) &&
                    slice.text.startsWith("\n") -> 1
                else -> 0
            }

            val rawSliceText = remember(slice, leadingTrimChars) {
                if (leadingTrimChars > 0) slice.text.substring(leadingTrimChars) else slice.text
            }
            val shiftedSpans = remember(slice, leadingTrimChars) {
                val len = rawSliceText.length
                if (leadingTrimChars > 0 && slice.spans.isNotEmpty()) {
                    slice.spans.mapNotNull { sp ->
                        val s = (sp.start - leadingTrimChars).coerceIn(0, len)
                        val e = (sp.end - leadingTrimChars).coerceIn(s, len)
                        if (e > s) sp.copy(start = s, end = e) else null
                    }
                } else {
                    slice.spans
                }
            }
            val highlightRanges = remember(slice, palette.isDarkCanvas, quotesForBlock, leadingTrimChars) {
                val len = rawSliceText.length
                val highlightAlpha = if (palette.isDarkCanvas) 0.40f else 0.32f
                quotesForBlock.mapNotNull { q ->
                    val relStart = (q.startLocator.charOffset - slice.startOffset - leadingTrimChars).coerceIn(0, len)
                    val relEnd = (q.endLocator.charOffset - slice.startOffset - leadingTrimChars).coerceIn(relStart, len)
                    if (relEnd > relStart) {
                        HighlightRange(
                            start = relStart,
                            end = relEnd,
                            colorArgb = Color(q.colorHex).copy(alpha = highlightAlpha).toArgb(),
                        )
                    } else {
                        null
                    }
                }
            }

            val isBookCoverTitle = slice.kind == PageSliceKind.SECTION_TITLE &&
                bookCoverTitleBlockIndex >= 0 &&
                slice.blockIndex == bookCoverTitleBlockIndex
            val isCiteCallout = isCiteCalloutSlice(slice)
            val isHeading = slice.kind == PageSliceKind.SECTION_TITLE || slice.kind == PageSliceKind.SUBTITLE
            val defaultCenteredHeading = slice.kind == PageSliceKind.SECTION_TITLE ||
                (slice.kind == PageSliceKind.SUBTITLE && !slice.inCite)
            val isCodeLine = slice.kind == PageSliceKind.CODE_LINE
            val isPoem = slice.kind == PageSliceKind.POEM
            val isEpigraph = slice.kind == PageSliceKind.EPIGRAPH
            val isEpigraphAuthor = slice.kind == PageSliceKind.EPIGRAPH_AUTHOR

            val isCentered = when {
                isCodeLine || isPoem || isEpigraph || isEpigraphAuthor || isCiteCallout || useHangingListSlot -> false
                isHeading -> when (slice.overrideAlign) {
                    BlockTextAlignment.LEFT, BlockTextAlignment.RIGHT, BlockTextAlignment.JUSTIFY -> false
                    BlockTextAlignment.CENTER, BlockTextAlignment.DEFAULT -> defaultCenteredHeading
                }
                else -> slice.overrideAlign == BlockTextAlignment.CENTER
            }
            val isAlignEnd = isEpigraphAuthor ||
                (!isCodeLine && !isPoem && !isEpigraph && !isCiteCallout && !useHangingListSlot && slice.overrideAlign == BlockTextAlignment.RIGHT)

            val defaultScale = when (slice.kind) {
                PageSliceKind.SECTION_TITLE -> when {
                    isBookCoverTitle -> 1.18f
                    slice.depth == 0 -> 1.08f
                    else -> 1.04f
                }
                PageSliceKind.SUBTITLE -> if (slice.inCite) QuoteCalloutMetrics.SUBTITLE_FONT_SIZE_SCALE else 1.02f
                PageSliceKind.QUOTE -> QuoteCalloutMetrics.FONT_SIZE_SCALE
                PageSliceKind.CODE_LINE -> CodeBlockMetrics.FONT_SIZE_SCALE
                PageSliceKind.EPIGRAPH -> EpigraphMetrics.BODY_FONT_SIZE_SCALE
                PageSliceKind.EPIGRAPH_AUTHOR -> EpigraphMetrics.AUTHOR_FONT_SIZE_SCALE
                PageSliceKind.POEM -> 0.96f
                else -> 1f
            }
            val fontScale = slice.overrideFontScale?.coerceIn(0.70f, 1.80f) ?: defaultScale
            val effectiveLineMult = slice.overrideLineHeightMultiplier?.coerceIn(1.0f, 2.2f) ?: settings.lineSpacingMultiplier
            val effectiveFontFamilyName = slice.overrideFontFamily ?: settings.fontFamily
            val effectiveFontSp = (settings.fontSizeSp * fontScale).sp
            val lineHeightSp = (settings.fontSizeSp * fontScale * effectiveLineMult).sp
            val fontSizePx = with(density) { effectiveFontSp.toPx() }
            val lineHeightPx = ceil(with(density) { lineHeightSp.toPx() }).toInt().coerceAtLeast(12)

            val shouldJustify = when (slice.overrideAlign) {
                BlockTextAlignment.JUSTIFY -> !isHeading && !isCodeLine && !isPoem && !isEpigraph && !isEpigraphAuthor
                BlockTextAlignment.LEFT, BlockTextAlignment.CENTER, BlockTextAlignment.RIGHT -> false
                BlockTextAlignment.DEFAULT -> settings.justified && (
                    slice.kind == PageSliceKind.PARAGRAPH ||
                        slice.kind == PageSliceKind.QUOTE ||
                        slice.kind == PageSliceKind.LIST
                    )
            }

            val firstLineIndentSp = when {
                useHangingListSlot || isCiteCallout || isEpigraph || isEpigraphAuthor || isCentered || isAlignEnd -> 0f
                !slice.indentFirstLine || isHeading || isCodeLine || isPoem -> 0f
                slice.overrideFirstLineIndentEm != null -> settings.fontSizeSp * slice.overrideFirstLineIndentEm!!.coerceIn(0f, 3.5f)
                slice.isBulletItem -> settings.fontSizeSp * 0.65f
                else -> settings.fontSizeSp * 1.25f
            }
            val firstLineIndentPx = if (firstLineIndentSp > 0f) {
                with(density) { firstLineIndentSp.sp.toPx() }.roundToInt()
            } else {
                0
            }

            val startPadding = when (slice.kind) {
                PageSliceKind.EPIGRAPH, PageSliceKind.EPIGRAPH_AUTHOR -> EpigraphMetrics.START_INSET_DP.dp
                PageSliceKind.POEM -> 24.dp
                PageSliceKind.QUOTE -> QuoteCalloutMetrics.CONTENT_START_DP.dp
                PageSliceKind.SUBTITLE -> if (slice.inCite) QuoteCalloutMetrics.CONTENT_START_DP.dp else 0.dp
                PageSliceKind.CODE_LINE -> 8.dp
                PageSliceKind.LIST -> ListHangingMetrics.LIST_OUTER_START_DP.dp
                else -> 0.dp
            }
            val endPadding = when (slice.kind) {
                PageSliceKind.EPIGRAPH, PageSliceKind.EPIGRAPH_AUTHOR -> EpigraphMetrics.END_INSET_DP.dp
                PageSliceKind.QUOTE -> QuoteCalloutMetrics.CONTENT_END_DP.dp
                PageSliceKind.SUBTITLE -> if (slice.inCite) QuoteCalloutMetrics.CONTENT_END_DP.dp else 0.dp
                else -> 0.dp
            }
            val boxTopPadDp = with(density) { slice.boxTopPadPx.toDp() }
            val boxBottomPadDp = with(density) { slice.boxBottomPadPx.toDp() }

            val renderedLayoutRef = remember { arrayOfNulls<FolioRenderedTextLayout>(1) }
            val textCoordsRef = remember { arrayOfNulls<LayoutCoordinates>(1) }
            val uriHandler = LocalUriHandler.current

            val latestOnTapFootnote by rememberUpdatedState(onTapFootnote)
            val latestOnTapInternalLink by rememberUpdatedState(onTapInternalLink)
            val latestOnTapNonLink by rememberUpdatedState(onTapNonLink)
            val latestOnLongPressSlice by rememberUpdatedState(onLongPressSlice)

            val interactiveModifier = Modifier
                .onPlaced { textCoordsRef[0] = it }
                .pointerInput(rawSliceText, shiftedSpans, slice, leadingTrimChars) {
                    detectTapGestures(
                        onTap = { tapPos ->
                            val layout = renderedLayoutRef[0]
                            if (layout != null) {
                                val offset = layout.getOffsetForPosition(tapPos.x, tapPos.y)
                                val hitNote = shiftedSpans.firstOrNull { sp ->
                                    sp.type == SpanStyleType.FOOTNOTE_REF &&
                                        !sp.targetId.isNullOrBlank() &&
                                        offset >= (sp.start - 3) &&
                                        offset <= (sp.end + 3)
                                }
                                if (hitNote != null) {
                                    latestOnTapFootnote(hitNote.targetId!!)
                                    return@detectTapGestures
                                }
                                if (layout.isWithinLineBounds(tapPos.x, tapPos.y)) {
                                    val hitInternal = shiftedSpans.firstOrNull { sp ->
                                        sp.type == SpanStyleType.INTERNAL_LINK &&
                                            offset >= sp.start &&
                                            offset <= sp.end
                                    }
                                    val targetLocator = BookLocator.decodeTargetId(hitInternal?.targetId)
                                    if (targetLocator != null) {
                                        latestOnTapInternalLink(targetLocator)
                                        return@detectTapGestures
                                    }
                                    val hitLink = shiftedSpans.firstOrNull { sp ->
                                        sp.type == SpanStyleType.LINK &&
                                            offset >= sp.start &&
                                            offset <= sp.end
                                    }
                                    val url = hitLink?.targetId.normalizeExternalHttpUrl()
                                    if (url != null) {
                                        runCatching { uriHandler.openUri(url) }
                                        return@detectTapGestures
                                    }
                                }
                            }
                            val origin = textCoordsRef[0]?.takeIf { it.isAttached }?.positionInRoot()
                                ?: androidx.compose.ui.geometry.Offset.Zero
                            latestOnTapNonLink(origin + tapPos)
                        },
                        onLongPress = { longPos ->
                            val clampedLocal = (renderedLayoutRef[0]?.getOffsetForPosition(longPos.x, longPos.y) ?: 0)
                                .coerceIn(0, (rawSliceText.length - 1).coerceAtLeast(0))
                            val charOff = clampedLocal + leadingTrimChars
                            latestOnLongPressSlice(charOff)
                        },
                    )
                }

            val justifyLastLine = shouldJustify &&
                slice.continuesOnNextPage &&
                rawSliceText.isNotBlank() &&
                !rawSliceText.trimEnd(' ', '\t').endsWith('\n')

            val textColorArgb = if (isEpigraphAuthor) {
                palette.bodyText.copy(alpha = EpigraphMetrics.AUTHOR_TEXT_ALPHA).toArgb()
            } else {
                palette.bodyText.toArgb()
            }
            val linkColorArgb = palette.linkAccent.toArgb()
            val allowHyphenation = settings.hyphenation && !isHeading && !isCodeLine && !isPoem && !isEpigraphAuthor && !isCentered && !isAlignEnd

            if (useHangingListSlot) {
                val markerSlotDp = with(density) { slice.listMarkerSlotPx.toDp() }
                val orderedEndGapDp = with(density) {
                    ListHangingMetrics.orderedMarkerEndGapPx(fontSizePx).toDp()
                }
                val markerTextStyle = TextStyle(
                    fontFamily = bookFontFamily,
                    fontSize = effectiveFontSp,
                    lineHeight = lineHeightSp,
                    fontWeight = FontWeight.Normal,
                    fontStyle = FontStyle.Normal,
                    color = palette.bodyText,
                    textAlign = TextAlign.Start,
                    textIndent = TextIndent.None,
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                )
                Row(
                    verticalAlignment = Alignment.Top,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = startPadding,
                            end = endPadding,
                            top = topGapDp,
                            bottom = bottomGapDp,
                        ),
                ) {
                    Box(
                        contentAlignment = if (slice.listOrdered) Alignment.TopEnd else Alignment.TopStart,
                        modifier = Modifier
                            .width(markerSlotDp)
                            .then(
                                if (slice.listOrdered) Modifier.padding(end = orderedEndGapDp) else Modifier,
                            ),
                    ) {
                        val marker = slice.listMarker
                        if (!marker.isNullOrEmpty()) {
                            Text(
                                text = marker,
                                style = markerTextStyle,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                    FolioRichText(
                        rawText = rawSliceText,
                        spans = shiftedSpans,
                        highlights = highlightRanges,
                        fontFamilyName = effectiveFontFamilyName,
                        fontSizePx = fontSizePx,
                        lineHeightPx = lineHeightPx,
                        bold = isHeading,
                        italic = isPoem,
                        monospace = isCodeLine,
                        centered = isCentered,
                        justified = shouldJustify,
                        hyphenation = allowHyphenation,
                        firstLineIndentPx = 0,
                        startsParagraph = slice.startsParagraph,
                        justifyLastLine = justifyLastLine,
                        endsWithAutoHyphen = slice.endsWithAutoHyphen,
                        bookLang = bookLang,
                        textColorArgb = textColorArgb,
                        linkColorArgb = linkColorArgb,
                        typefaceResolver = typefaceResolver,
                        onLayoutBuilt = { renderedLayoutRef[0] = it },
                        modifier = Modifier
                            .weight(1f)
                            .then(interactiveModifier),
                    )
                }
            } else if (isCiteCallout) {
                val quoteAccentBar = palette.overlayIconTint.copy(alpha = if (palette.isDarkCanvas) 0.52f else 0.55f)
                val barWidthPx = with(density) { QuoteCalloutMetrics.BAR_WIDTH_DP.dp.toPx() }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = topGapDp, bottom = bottomGapDp)
                        .drawBehind {
                            drawRect(
                                color = quoteAccentBar,
                                topLeft = androidx.compose.ui.geometry.Offset.Zero,
                                size = androidx.compose.ui.geometry.Size(barWidthPx, size.height),
                            )
                        }
                        .padding(
                            start = startPadding,
                            end = endPadding,
                            top = boxTopPadDp,
                            bottom = boxBottomPadDp,
                        ),
                ) {
                    FolioRichText(
                        rawText = rawSliceText,
                        spans = shiftedSpans,
                        highlights = highlightRanges,
                        fontFamilyName = effectiveFontFamilyName,
                        fontSizePx = fontSizePx,
                        lineHeightPx = lineHeightPx,
                        bold = isHeading,
                        italic = true,
                        monospace = false,
                        centered = false,
                        justified = shouldJustify,
                        hyphenation = allowHyphenation,
                        firstLineIndentPx = 0,
                        startsParagraph = slice.startsParagraph,
                        justifyLastLine = justifyLastLine,
                        endsWithAutoHyphen = slice.endsWithAutoHyphen,
                        bookLang = bookLang,
                        textColorArgb = textColorArgb,
                        linkColorArgb = linkColorArgb,
                        typefaceResolver = typefaceResolver,
                        onLayoutBuilt = { renderedLayoutRef[0] = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(interactiveModifier),
                    )
                }
            } else {
                FolioRichText(
                    rawText = rawSliceText,
                    spans = shiftedSpans,
                    highlights = highlightRanges,
                    fontFamilyName = effectiveFontFamilyName,
                    fontSizePx = fontSizePx,
                    lineHeightPx = lineHeightPx,
                    bold = isHeading,
                    italic = isPoem || isEpigraph,
                    monospace = isCodeLine,
                    centered = isCentered,
                    alignEnd = isAlignEnd,
                    justified = shouldJustify,
                    hyphenation = allowHyphenation,
                    firstLineIndentPx = firstLineIndentPx,
                    startsParagraph = slice.startsParagraph,
                    justifyLastLine = justifyLastLine,
                    endsWithAutoHyphen = slice.endsWithAutoHyphen,
                    bookLang = bookLang,
                    textColorArgb = textColorArgb,
                    linkColorArgb = linkColorArgb,
                    typefaceResolver = typefaceResolver,
                    onLayoutBuilt = { renderedLayoutRef[0] = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = startPadding,
                            end = endPadding,
                            top = topGapDp,
                            bottom = bottomGapDp,
                        )
                        .then(interactiveModifier),
                )
            }
        }
    }
}

/**
 * Custom two-pass text renderer backed by [FolioTextLayoutEngine]:
 * - Uses the exact same Pass 1 `StaticLayout` (`BREAK_STRATEGY_SIMPLE`, `HYPHENATION_FREQUENCY_FULL`,
 *   full `InlineSpan` metrics) as `ReflowPaginator` for 100% pixel-exact pagination parity.
 * - Applies Pass 2 per-line custom justification (`LineJustificationPlanner`) so interior dashes
 *   stretch symmetrically with word spaces, markers stay locked, continuation lines justify cleanly,
 *   and rare 2-word lines close cleanly with capped micro-tracking.
 */
@Composable
private fun FolioRichText(
    rawText: String,
    spans: List<InlineSpan>,
    highlights: List<HighlightRange>,
    fontFamilyName: String,
    fontSizePx: Float,
    lineHeightPx: Int,
    bold: Boolean,
    italic: Boolean,
    monospace: Boolean,
    centered: Boolean,
    justified: Boolean,
    hyphenation: Boolean,
    firstLineIndentPx: Int,
    startsParagraph: Boolean,
    justifyLastLine: Boolean,
    endsWithAutoHyphen: Boolean,
    bookLang: String,
    textColorArgb: Int,
    linkColorArgb: Int,
    typefaceResolver: ((String, Boolean, Boolean) -> Typeface?)?,
    onLayoutBuilt: (FolioRenderedTextLayout) -> Unit,
    modifier: Modifier = Modifier,
    alignEnd: Boolean = false,
    letterSpacingEm: Float = 0f,
    codePalette: CodeSyntaxPaletteArgb? = null,
) {
    val latestOnLayoutBuilt by rememberUpdatedState(onLayoutBuilt)
    val layoutRef = remember { arrayOfNulls<FolioRenderedTextLayout>(1) }
    val semanticText = remember(rawText, spans, monospace, startsParagraph) {
        AnnotatedString(
            ReaderTypography.normalizeForDisplay(
                text = rawText,
                spans = spans,
                isMonospaceBlock = monospace,
                normalizeLeadingMarkerAtStart = startsParagraph,
            ),
        )
    }

    val measurePolicy = remember(
        rawText,
        spans,
        highlights,
        fontFamilyName,
        fontSizePx,
        lineHeightPx,
        bold,
        italic,
        monospace,
        centered,
        alignEnd,
        justified,
        hyphenation,
        firstLineIndentPx,
        startsParagraph,
        justifyLastLine,
        endsWithAutoHyphen,
        bookLang,
        textColorArgb,
        linkColorArgb,
        typefaceResolver,
        letterSpacingEm,
        codePalette,
    ) {
        var cachedWidth = -1
        var cachedLayout: FolioRenderedTextLayout? = null
        MeasurePolicy { _, constraints ->
            val maxWidthPx = constraints.maxWidth.coerceAtLeast(64)
            val rendered = if (cachedLayout != null && cachedWidth == maxWidthPx) {
                cachedLayout!!
            } else {
                FolioTextLayoutEngine.getOrBuildRenderedLayout(
                    rawText = rawText,
                    spans = spans,
                    widthPx = maxWidthPx,
                    fontFamily = fontFamilyName,
                    fontSizePx = fontSizePx,
                    lineHeightPx = lineHeightPx,
                    bold = bold,
                    italic = italic,
                    monospace = monospace,
                    centered = centered,
                    justified = justified,
                    hyphenation = hyphenation,
                    firstLineIndentPx = firstLineIndentPx,
                    startsParagraph = startsParagraph,
                    justifyLastLine = justifyLastLine,
                    endsWithAutoHyphen = endsWithAutoHyphen,
                    lang = bookLang,
                    textColorArgb = textColorArgb,
                    linkColorArgb = linkColorArgb,
                    highlights = highlights,
                    typefaceResolver = typefaceResolver,
                    alignEnd = alignEnd,
                    letterSpacingEm = letterSpacingEm,
                    codePalette = codePalette,
                ).also {
                    cachedWidth = maxWidthPx
                    cachedLayout = it
                }
            }
            layoutRef[0] = rendered
            latestOnLayoutBuilt(rendered)
            layout(width = maxWidthPx, height = rendered.heightPx) {}
        }
    }

    Layout(
        measurePolicy = measurePolicy,
        modifier = modifier
            .semantics { text = semanticText }
            .clipToBounds()
            .drawBehind {
                // Reference color/highlights/codePalette so theme or quote changes always invalidate draw
                if (textColorArgb == 0 && highlights.isEmpty() && codePalette == null) return@drawBehind
                val rendered = layoutRef[0] ?: return@drawBehind
                rendered.draw(drawContext.canvas.nativeCanvas)
            },
    )
}

private suspend fun prewarmPageLayoutsAndImages(
    page: ReflowPage,
    columnWidthPx: Int,
    density: androidx.compose.ui.unit.Density,
    extractedAssets: Map<String, String>,
    bookLang: String,
    bookCoverTitleBlockIndex: Int,
    palette: ReaderPalette,
    settings: ReaderSettings,
    typefaceResolver: ((String, Boolean, Boolean) -> Typeface?)?,
    quotesByBlock: Map<Int, List<QuoteNoteItem>>,
) {
    val codeStartPadPx = with(density) { CodeBlockMetrics.CONTENT_START_FROM_CARD_LEFT_DP.dp.roundToPx() }
    val codeEndPadPx = with(density) { CodeBlockMetrics.CONTENT_END_DP.dp.roundToPx() }
    val calloutStartPadPx = with(density) { CalloutMetrics.CONTENT_START_FROM_CARD_LEFT_DP.dp.roundToPx() }
    val calloutEndPadPx = with(density) { CalloutMetrics.CONTENT_END_DP.dp.roundToPx() }
    val formulaStartPadPx = with(density) { FormulaMetrics.CONTENT_START_FROM_COLUMN_LEFT_DP.dp.roundToPx() }
    val formulaEndPadPx = with(density) { FormulaMetrics.CONTENT_END_DP.dp.roundToPx() }
    val highlightAlpha = if (palette.isDarkCanvas) 0.40f else 0.32f

    for (slice in page.slices) {
        yield()
        when (slice.kind) {
            PageSliceKind.EMPTY_LINE, PageSliceKind.TABLE -> continue
            PageSliceKind.IMAGE -> {
                val path = slice.imageId?.let { id ->
                    extractedAssets[id]
                        ?: extractedAssets.entries.firstOrNull { it.key.equals(id, true) }?.value
                }
                if (path != null && OfflineBitmapCache.getCached(path) == null) {
                    OfflineBitmapCache.load(path)
                }
            }
            PageSliceKind.CODE_LINE -> {
                if (slice.text.isEmpty() || slice.text.all { it == '\u00A0' || it == ' ' }) continue
                val fontScale = slice.overrideFontScale?.coerceIn(0.45f, 1.80f) ?: CodeBlockMetrics.FONT_SIZE_SCALE
                val effectiveLineMult = slice.overrideLineHeightMultiplier?.coerceIn(1.0f, 2.2f)
                    ?: CodeBlockMetrics.resolveEffectiveLineSpacing(settings.lineSpacingMultiplier)
                val fontSizePx = with(density) { (settings.fontSizeSp * fontScale).sp.toPx() }
                val lineHeightPx = ceil(with(density) { (settings.fontSizeSp * fontScale * effectiveLineMult).sp.toPx() })
                    .toInt()
                    .coerceAtLeast(12)
                val blockQuotes = quotesByBlock[slice.blockIndex].orEmpty()
                val highlights = buildSliceHighlightRanges(slice, 0, slice.text.length, highlightAlpha, blockQuotes)
                val widthPx = (columnWidthPx - codeStartPadPx - codeEndPadPx).coerceAtLeast(64)
                FolioTextLayoutEngine.getOrBuildRenderedLayout(
                    rawText = slice.text,
                    spans = slice.spans,
                    widthPx = widthPx,
                    fontFamily = CodeBlockMetrics.MONOSPACE_FONT_FAMILY,
                    fontSizePx = fontSizePx,
                    lineHeightPx = lineHeightPx,
                    bold = false,
                    italic = false,
                    monospace = true,
                    centered = false,
                    justified = false,
                    hyphenation = false,
                    firstLineIndentPx = 0,
                    startsParagraph = slice.startsParagraph,
                    justifyLastLine = false,
                    endsWithAutoHyphen = false,
                    lang = bookLang,
                    textColorArgb = palette.bodyText.toArgb(),
                    linkColorArgb = palette.linkAccent.toArgb(),
                    highlights = highlights,
                    typefaceResolver = typefaceResolver,
                    codePalette = palette.codeSyntaxArgb,
                )
            }
            PageSliceKind.CALLOUT_KICKER, PageSliceKind.CALLOUT_BODY, PageSliceKind.FORMULA -> {
                if (slice.text.isEmpty()) continue
                val leadingTrimChars = if (
                    (slice.kind == PageSliceKind.CALLOUT_BODY || slice.kind == PageSliceKind.FORMULA) &&
                    slice.text.startsWith("\n")
                ) {
                    1
                } else {
                    0
                }
                val rawSliceText = if (leadingTrimChars > 0) slice.text.substring(leadingTrimChars) else slice.text
                if (rawSliceText.isEmpty()) continue
                val shiftedSpans = shiftSliceSpans(slice.spans, leadingTrimChars, rawSliceText.length)
                val blockQuotes = quotesByBlock[slice.blockIndex].orEmpty()
                val highlights = buildSliceHighlightRanges(slice, leadingTrimChars, rawSliceText.length, highlightAlpha, blockQuotes)
                val isKicker = slice.kind == PageSliceKind.CALLOUT_KICKER
                val isFormula = slice.kind == PageSliceKind.FORMULA
                val effectiveFontSpVal = when {
                    isKicker -> CalloutMetrics.kickerFontSizeSp(settings.fontSizeSp)
                    isFormula -> settings.fontSizeSp * FormulaMetrics.FONT_SIZE_SCALE
                    else -> settings.fontSizeSp * CalloutMetrics.BODY_FONT_SCALE
                }
                val effectiveLineMult = when {
                    isKicker -> CalloutMetrics.KICKER_LINE_HEIGHT_MULT
                    isFormula -> {
                        val rawMult = slice.overrideLineHeightMultiplier?.coerceIn(1.0f, 2.2f) ?: settings.lineSpacingMultiplier
                        FormulaMetrics.effectiveLineSpacing(rawMult)
                    }
                    else -> slice.overrideLineHeightMultiplier?.coerceIn(1.0f, 2.2f) ?: settings.lineSpacingMultiplier
                }
                val effectiveFontFamilyName = if (isKicker) CalloutMetrics.KICKER_FONT_FAMILY else slice.overrideFontFamily ?: settings.fontFamily
                val fontSizePx = with(density) { effectiveFontSpVal.sp.toPx() }
                val lineHeightPx = ceil(with(density) { (effectiveFontSpVal * effectiveLineMult).sp.toPx() })
                    .roundToInt()
                    .coerceAtLeast(12)
                val shouldJustify = !isKicker && !isFormula && settings.justified
                val allowHyphenation = !isKicker && !isFormula && settings.hyphenation
                val justifyLastLine = shouldJustify &&
                    slice.continuesOnNextPage &&
                    rawSliceText.isNotBlank() &&
                    !rawSliceText.trimEnd(' ', '\t').endsWith('\n')
                val letterSpacingEm = if (isKicker) CalloutMetrics.KICKER_LETTER_SPACING_EM else 0f
                val textColorArgb = if (isKicker) palette.calloutAccent.toArgb() else palette.bodyText.toArgb()
                val linkColorArgb = if (isKicker) palette.calloutAccent.toArgb() else palette.linkAccent.toArgb()
                val widthPx = if (isFormula) {
                    (columnWidthPx - formulaStartPadPx - formulaEndPadPx).coerceAtLeast(64)
                } else {
                    (columnWidthPx - calloutStartPadPx - calloutEndPadPx).coerceAtLeast(64)
                }
                FolioTextLayoutEngine.getOrBuildRenderedLayout(
                    rawText = rawSliceText,
                    spans = shiftedSpans,
                    widthPx = widthPx,
                    fontFamily = effectiveFontFamilyName,
                    fontSizePx = fontSizePx,
                    lineHeightPx = lineHeightPx,
                    bold = isKicker,
                    italic = false,
                    monospace = false,
                    centered = false,
                    alignEnd = false,
                    justified = shouldJustify,
                    hyphenation = allowHyphenation,
                    firstLineIndentPx = 0,
                    startsParagraph = slice.startsParagraph,
                    justifyLastLine = justifyLastLine,
                    endsWithAutoHyphen = slice.endsWithAutoHyphen,
                    lang = bookLang,
                    textColorArgb = textColorArgb,
                    linkColorArgb = linkColorArgb,
                    highlights = highlights,
                    typefaceResolver = typefaceResolver,
                    letterSpacingEm = letterSpacingEm,
                )
            }
            else -> {
                if (slice.text.isEmpty()) continue
                val useHangingListSlot = slice.kind == PageSliceKind.LIST &&
                    slice.listMarker != null &&
                    slice.listMarkerSlotPx > 0
                val leadingTrimChars = when {
                    useHangingListSlot && slice.listMarkerPrefixLen > 0 ->
                        slice.listMarkerPrefixLen.coerceAtMost(slice.text.length)
                    (slice.kind == PageSliceKind.EPIGRAPH_AUTHOR || slice.kind == PageSliceKind.QUOTE) &&
                        slice.text.startsWith("\n") -> 1
                    else -> 0
                }
                val rawSliceText = if (leadingTrimChars > 0) slice.text.substring(leadingTrimChars) else slice.text
                if (rawSliceText.isEmpty()) continue
                val shiftedSpans = shiftSliceSpans(slice.spans, leadingTrimChars, rawSliceText.length)
                val blockQuotes = quotesByBlock[slice.blockIndex].orEmpty()
                val highlights = buildSliceHighlightRanges(slice, leadingTrimChars, rawSliceText.length, highlightAlpha, blockQuotes)

                val isBookCoverTitle = slice.kind == PageSliceKind.SECTION_TITLE &&
                    bookCoverTitleBlockIndex >= 0 &&
                    slice.blockIndex == bookCoverTitleBlockIndex
                val isCiteCallout = isCiteCalloutSlice(slice)
                val isHeading = slice.kind == PageSliceKind.SECTION_TITLE || slice.kind == PageSliceKind.SUBTITLE
                val defaultCenteredHeading = slice.kind == PageSliceKind.SECTION_TITLE ||
                    (slice.kind == PageSliceKind.SUBTITLE && !slice.inCite)
                val isPoem = slice.kind == PageSliceKind.POEM
                val isEpigraph = slice.kind == PageSliceKind.EPIGRAPH
                val isEpigraphAuthor = slice.kind == PageSliceKind.EPIGRAPH_AUTHOR

                val isCentered = when {
                    isPoem || isEpigraph || isEpigraphAuthor || isCiteCallout || useHangingListSlot -> false
                    isHeading -> when (slice.overrideAlign) {
                        BlockTextAlignment.LEFT, BlockTextAlignment.RIGHT, BlockTextAlignment.JUSTIFY -> false
                        BlockTextAlignment.CENTER, BlockTextAlignment.DEFAULT -> defaultCenteredHeading
                    }
                    else -> slice.overrideAlign == BlockTextAlignment.CENTER
                }
                val isAlignEnd = isEpigraphAuthor ||
                    (!isPoem && !isEpigraph && !isCiteCallout && !useHangingListSlot && slice.overrideAlign == BlockTextAlignment.RIGHT)

                val defaultScale = when (slice.kind) {
                    PageSliceKind.SECTION_TITLE -> when {
                        isBookCoverTitle -> 1.18f
                        slice.depth == 0 -> 1.08f
                        else -> 1.04f
                    }
                    PageSliceKind.SUBTITLE -> if (slice.inCite) QuoteCalloutMetrics.SUBTITLE_FONT_SIZE_SCALE else 1.02f
                    PageSliceKind.QUOTE -> QuoteCalloutMetrics.FONT_SIZE_SCALE
                    PageSliceKind.EPIGRAPH -> EpigraphMetrics.BODY_FONT_SIZE_SCALE
                    PageSliceKind.EPIGRAPH_AUTHOR -> EpigraphMetrics.AUTHOR_FONT_SIZE_SCALE
                    PageSliceKind.POEM -> 0.96f
                    else -> 1f
                }
                val fontScale = slice.overrideFontScale?.coerceIn(0.70f, 1.80f) ?: defaultScale
                val effectiveLineMult = slice.overrideLineHeightMultiplier?.coerceIn(1.0f, 2.2f) ?: settings.lineSpacingMultiplier
                val effectiveFontFamilyName = slice.overrideFontFamily ?: settings.fontFamily
                val fontSizePx = with(density) { (settings.fontSizeSp * fontScale).sp.toPx() }
                val lineHeightPx = ceil(with(density) { (settings.fontSizeSp * fontScale * effectiveLineMult).sp.toPx() })
                    .toInt()
                    .coerceAtLeast(12)

                val shouldJustify = when (slice.overrideAlign) {
                    BlockTextAlignment.JUSTIFY -> !isHeading && !isPoem && !isEpigraph && !isEpigraphAuthor
                    BlockTextAlignment.LEFT, BlockTextAlignment.CENTER, BlockTextAlignment.RIGHT -> false
                    BlockTextAlignment.DEFAULT -> settings.justified && (
                        slice.kind == PageSliceKind.PARAGRAPH ||
                            slice.kind == PageSliceKind.QUOTE ||
                            slice.kind == PageSliceKind.LIST
                        )
                }

                val firstLineIndentSp = when {
                    useHangingListSlot || isCiteCallout || isEpigraph || isEpigraphAuthor || isCentered || isAlignEnd -> 0f
                    !slice.indentFirstLine || isHeading || isPoem -> 0f
                    slice.overrideFirstLineIndentEm != null -> settings.fontSizeSp * slice.overrideFirstLineIndentEm!!.coerceIn(0f, 3.5f)
                    slice.isBulletItem -> settings.fontSizeSp * 0.65f
                    else -> settings.fontSizeSp * 1.25f
                }
                val firstLineIndentPx = if (firstLineIndentSp > 0f) {
                    with(density) { firstLineIndentSp.sp.toPx() }.roundToInt()
                } else {
                    0
                }

                val startPadding = when (slice.kind) {
                    PageSliceKind.EPIGRAPH, PageSliceKind.EPIGRAPH_AUTHOR -> EpigraphMetrics.START_INSET_DP.dp
                    PageSliceKind.POEM -> 24.dp
                    PageSliceKind.QUOTE -> QuoteCalloutMetrics.CONTENT_START_DP.dp
                    PageSliceKind.SUBTITLE -> if (slice.inCite) QuoteCalloutMetrics.CONTENT_START_DP.dp else 0.dp
                    PageSliceKind.LIST -> ListHangingMetrics.LIST_OUTER_START_DP.dp
                    else -> 0.dp
                }
                val endPadding = when (slice.kind) {
                    PageSliceKind.EPIGRAPH, PageSliceKind.EPIGRAPH_AUTHOR -> EpigraphMetrics.END_INSET_DP.dp
                    PageSliceKind.QUOTE -> QuoteCalloutMetrics.CONTENT_END_DP.dp
                    PageSliceKind.SUBTITLE -> if (slice.inCite) QuoteCalloutMetrics.CONTENT_END_DP.dp else 0.dp
                    else -> 0.dp
                }
                val startPadPx = with(density) { startPadding.roundToPx() }
                val endPadPx = with(density) { endPadding.roundToPx() }
                val markerPx = if (useHangingListSlot) slice.listMarkerSlotPx else 0
                val widthPx = (columnWidthPx - startPadPx - endPadPx - markerPx).coerceAtLeast(64)

                val justifyLastLine = shouldJustify &&
                    slice.continuesOnNextPage &&
                    rawSliceText.isNotBlank() &&
                    !rawSliceText.trimEnd(' ', '\t').endsWith('\n')
                val textColorArgb = if (isEpigraphAuthor) {
                    palette.bodyText.copy(alpha = EpigraphMetrics.AUTHOR_TEXT_ALPHA).toArgb()
                } else {
                    palette.bodyText.toArgb()
                }
                val linkColorArgb = palette.linkAccent.toArgb()
                val allowHyphenation = settings.hyphenation && !isHeading && !isPoem && !isEpigraphAuthor && !isCentered && !isAlignEnd

                FolioTextLayoutEngine.getOrBuildRenderedLayout(
                    rawText = rawSliceText,
                    spans = shiftedSpans,
                    widthPx = widthPx,
                    fontFamily = effectiveFontFamilyName,
                    fontSizePx = fontSizePx,
                    lineHeightPx = lineHeightPx,
                    bold = isHeading,
                    italic = if (isCiteCallout) true else (isPoem || isEpigraph),
                    monospace = false,
                    centered = if (isCiteCallout || useHangingListSlot) false else isCentered,
                    alignEnd = if (isCiteCallout || useHangingListSlot) false else isAlignEnd,
                    justified = shouldJustify,
                    hyphenation = allowHyphenation,
                    firstLineIndentPx = if (isCiteCallout || useHangingListSlot) 0 else firstLineIndentPx,
                    startsParagraph = slice.startsParagraph,
                    justifyLastLine = justifyLastLine,
                    endsWithAutoHyphen = slice.endsWithAutoHyphen,
                    lang = bookLang,
                    textColorArgb = textColorArgb,
                    linkColorArgb = linkColorArgb,
                    highlights = highlights,
                    typefaceResolver = typefaceResolver,
                )
            }
        }
    }
}

private fun shiftSliceSpans(
    spans: List<InlineSpan>,
    leadingTrimChars: Int,
    targetLen: Int,
): List<InlineSpan> {
    if (leadingTrimChars <= 0 || spans.isEmpty()) return spans
    return spans.mapNotNull { sp ->
        val s = (sp.start - leadingTrimChars).coerceIn(0, targetLen)
        val e = (sp.end - leadingTrimChars).coerceIn(s, targetLen)
        if (e > s) sp.copy(start = s, end = e) else null
    }
}

private fun buildSliceHighlightRanges(
    slice: PageElementSlice,
    leadingTrimChars: Int,
    textLen: Int,
    highlightAlpha: Float,
    quotesForBlock: List<QuoteNoteItem>,
): List<HighlightRange> {
    if (quotesForBlock.isEmpty()) return emptyList()
    return quotesForBlock.mapNotNull { q ->
        val relStart = (q.startLocator.charOffset - slice.startOffset - leadingTrimChars).coerceIn(0, textLen)
        val relEnd = (q.endLocator.charOffset - slice.startOffset - leadingTrimChars).coerceIn(relStart, textLen)
        if (relEnd > relStart) {
            HighlightRange(
                start = relStart,
                end = relEnd,
                colorArgb = Color(q.colorHex).copy(alpha = highlightAlpha).toArgb(),
            )
        } else {
            null
        }
    }
}

private fun expandWordOrSentenceBounds(text: String, offset: Int): Pair<Int, Int> {
    if (text.isEmpty()) return 0 to 0
    val safe = offset.coerceIn(0, text.length - 1)
    // Select surrounding sentence so user gets a meaningful quote immediately and can refine handles
    val sentenceBreaks = setOf('.', '!', '?', '\n')
    var start = safe
    while (start > 0 && text[start - 1] !in sentenceBreaks) start--
    while (start < safe && text[start].isWhitespace()) start++

    var end = safe
    while (end < text.length && text[end] !in sentenceBreaks) end++
    if (end < text.length && text[end] in sentenceBreaks && text[end] != '\n') end++

    return if (end > start) start to end else 0 to text.length
}

internal fun resolveActiveFootnote(
    document: BookDocument?,
    footnoteId: String?,
): FootnoteBody? = footnoteId?.let { document?.footnotes?.get(it) }

internal data class ReaderChromeLifecycleState(
    val showChrome: Boolean,
    val showQuickSettings: Boolean,
    val chromeResetGeneration: Int = 0,
    val immersiveReapplyTrigger: Int = 0,
)

internal fun applyReaderLifecycleEvent(
    state: ReaderChromeLifecycleState,
    event: Lifecycle.Event,
): ReaderChromeLifecycleState = when (event) {
    Lifecycle.Event.ON_STOP -> {
        if (state.showChrome || state.showQuickSettings) {
            state.copy(
                showChrome = false,
                showQuickSettings = false,
                chromeResetGeneration = state.chromeResetGeneration + 1,
            )
        } else {
            state
        }
    }

    Lifecycle.Event.ON_RESUME -> {
        state.copy(immersiveReapplyTrigger = state.immersiveReapplyTrigger + 1)
    }

    else -> state
}

@Preview(name = "Reader Sepia RU", showBackground = true, widthDp = 390, heightDp = 844, locale = "ru")
@Preview(name = "Reader Dark EN", showBackground = true, widthDp = 390, heightDp = 844, locale = "en")
@Composable
private fun ReaderScreenPreview() {
    val sampleDoc = BookDocument(
        metadata = BookMetadata(
            format = BookFormat.FB2,
            title = "Инженерия в эпоху агентов: Полное руководство",
            authors = listOf(AuthorInfo("Дмитрий", "", "Трофимов")),
            lang = "ru",
        ),
        bodies = listOf(
            BookBody(
                name = null,
                blocks = listOf(
                    BlockNode.SectionTitleBlock("ch1", 0, StyledText("4. Дополненная разработка (Augmented Coding)")),
                    BlockNode.ParagraphBlock(
                        StyledText("В ответ на вайб-кодинг Кент Бек сформулировал концепцию дополненной разработки (Augmented Coding). Здесь инженер работает в плотном диалоге с ИИ, но бескомпромиссно удерживает планку качества архитектуры, модульности и цикла TDD."),
                        indentFirstLine = true,
                    ),
                    BlockNode.FormulaBlock(
                        paragraphs = listOf(
                            StyledText("Агент = Модель + Обвязка (Harness)", listOf(InlineSpan(0, 5, SpanStyleType.BOLD), InlineSpan(25, 34, SpanStyleType.ITALIC))),
                            StyledText("Обвязка = Направляющие + Сенсоры", listOf(InlineSpan(0, 7, SpanStyleType.BOLD))),
                        ),
                    ),
                    BlockNode.CalloutBlock(
                        kicker = StyledText("ИНЖЕНЕРНЫЙ ПРИНЦИП"),
                        paragraphs = listOf(
                            StyledText(
                                "Лечите среду, а не промпт. Если агент допустил системный промах, конвертируйте инцидент в правило линтера, тип или тест.",
                                listOf(InlineSpan(0, 26, SpanStyleType.BOLD)),
                            ),
                        ),
                    ),
                ),
            ),
        ),
        toc = listOf(TocEntry("ch1", "4. Дополненная разработка", 0, BookLocator(0, 0, 0))),
    )
    FolioAppTheme {
        ReaderScreen(
            bookId = "1",
            document = sampleDoc,
            initialLocator = BookLocator(),
            initialListsTab = null,
            settings = ReaderSettings(),
            isEinkMode = false,
            bookmarks = emptyList(),
            quotes = emptyList(),
            fontRegistry = null,
            onBack = {},
            onSavePosition = { _, _, _, _, _ -> },
            onLogSession = { _, _, _ -> },
            onUpdateSettings = {},
            onResetSettings = {},
            onImportCustomFont = {},
            onToggleBookmark = { _, _, _, _, _, _ -> },
            onRenameBookmark = { _, _ -> },
            onDeleteBookmark = {},
            onAddQuote = { _, _, _, _, _, _, _ -> },
            onUpdateQuote = { _, _, _ -> },
            onDeleteQuote = {},
            onExportQuotes = {},
        )
    }
}

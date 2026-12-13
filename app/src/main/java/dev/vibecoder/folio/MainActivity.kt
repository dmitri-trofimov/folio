package dev.vibecoder.folio

import android.app.Activity
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.vibecoder.folio.core.domain.AppLanguage
import dev.vibecoder.folio.core.domain.AppThemeMode
import dev.vibecoder.folio.core.domain.BookDocument
import dev.vibecoder.folio.core.domain.BookLocator
import dev.vibecoder.folio.core.domain.LibraryBook
import dev.vibecoder.folio.core.domain.SortOption
import dev.vibecoder.folio.ui.FolioViewModel
import dev.vibecoder.folio.ui.UiMessageEvent
import dev.vibecoder.folio.ui.components.AssignBookToShelvesDialog
import dev.vibecoder.folio.ui.components.BookOptionsBottomSheet
import dev.vibecoder.folio.ui.components.FolioBottomNavBar
import dev.vibecoder.folio.ui.components.OfflineBitmapCache
import dev.vibecoder.folio.ui.components.PersistentMiniReaderStrip
import dev.vibecoder.folio.ui.components.ReadingGoalBottomSheet
import dev.vibecoder.folio.ui.navigation.FolioScreen
import dev.vibecoder.folio.ui.navigation.ReaderListsTab
import dev.vibecoder.folio.ui.navigation.RootTab
import dev.vibecoder.folio.ui.navigation.SectionKind
import dev.vibecoder.folio.ui.screens.AllQuotesHubScreen
import dev.vibecoder.folio.ui.screens.AuthorsDirectoryScreen
import dev.vibecoder.folio.ui.screens.BookCardScreen
import dev.vibecoder.folio.ui.screens.MyBooksScreen
import dev.vibecoder.folio.ui.screens.ProfileScreen
import dev.vibecoder.folio.ui.screens.SearchScreen
import dev.vibecoder.folio.ui.screens.SectionBookListScreen
import dev.vibecoder.folio.ui.screens.SeriesDirectoryScreen
import dev.vibecoder.folio.ui.screens.reader.ReaderScreen
import dev.vibecoder.folio.ui.theme.FolioAppTheme
import dev.vibecoder.folio.ui.theme.FolioTheme
import dev.vibecoder.folio.ui.theme.ReaderPalettes
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

class MainActivity : AppCompatActivity() {

    private var folioViewModelRef: FolioViewModel? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        val isSystemNight =
            (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val transparentBarStyle = if (isSystemNight) {
            SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
        }
        enableEdgeToEdge(
            statusBarStyle = transparentBarStyle,
            navigationBarStyle = transparentBarStyle,
        )
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            @Suppress("DEPRECATION")
            window.isStatusBarContrastEnforced = false
        }
        window.isNavigationBarContrastEnforced = false
        super.onCreate(savedInstanceState)

        val appContainer = (application as FolioApplication).container
        val launchUriOnCreate = intent?.data
        val snap = appContainer.initialSnapshot
        if (launchUriOnCreate == null && snap?.lastScreenWasReader == true) {
            val isEink = snap.appThemeMode == AppThemeMode.EINK
            val resolvedBg = ReaderPalettes.resolve(
                settings = snap.readerSettings,
                isEink = isEink,
                systemDark = isSystemNight,
            ).pageBackground.toArgb()
            window.setBackgroundDrawable(resolvedBg.toDrawable())
        }

        setContent {
            val vm: FolioViewModel = viewModel(
                factory = FolioViewModel.factory(
                    container = appContainer,
                    hasLaunchDeepLink = launchUriOnCreate != null,
                ),
            )
            folioViewModelRef = vm

            LaunchedEffect(Unit) {
                val launchUri = intent?.data
                vm.restoreInitialDestinationIfNeeded(hasLaunchDeepLink = launchUri != null)
                if (launchUri != null) {
                    vm.handleDeepLinkUri(launchUri)
                }
                val persisted = appContainer.preferences.state.first()
                if (persisted.appLanguage == AppLanguage.SYSTEM && AppCompatDelegate.getApplicationLocales().isEmpty) {
                    val preferred = FolioViewModel.resolveSystemPreferredLocaleList()
                    if (!preferred.isEmpty) {
                        AppCompatDelegate.setApplicationLocales(preferred)
                    }
                }
            }

            val prefs by vm.preferencesState.collectAsStateWithLifecycle()
            val startupReady by vm.startupReady.collectAsStateWithLifecycle()

            LaunchedEffect(prefs.readerSettings.keepScreenOn) {
                if (prefs.readerSettings.keepScreenOn) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }

            FolioAppTheme(themeMode = prefs.appThemeMode) {
                if (startupReady) {
                    FolioAppRoot(vm = vm)
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(FolioTheme.colors.backgroundPrimary),
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.data?.let { uri ->
            folioViewModelRef?.handleDeepLinkUri(uri)
        }
    }
}

@Composable
fun FolioAppRoot(vm: FolioViewModel) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val backStack by vm.backStack.collectAsStateWithLifecycle()

    val fontPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { fontUri ->
        if (fontUri != null) {
            vm.importCustomFont(fontUri)
        }
    }

    // Toast feedback for imports, bookmarks & hot-reload/cache actions
    LaunchedEffect(vm, resources) {
        vm.uiEvents.collect { event ->
            val msg = when (event) {
                is UiMessageEvent.ImportedBooks -> resources.getQuantityString(R.plurals.toast_imported_count, event.count, event.count)
                is UiMessageEvent.ImportFailed -> resources.getString(R.string.toast_import_failed, event.fileName)
                UiMessageEvent.BookmarkAdded -> resources.getString(R.string.toast_bookmark_added)
                UiMessageEvent.BookmarkRemoved -> resources.getString(R.string.toast_bookmark_removed)
                UiMessageEvent.CacheCleared -> resources.getString(R.string.toast_cache_cleared)
                is UiMessageEvent.BookReloaded -> resources.getQuantityString(R.plurals.toast_book_reloaded, event.count, event.count)
            }
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
    }

    val currentScreen = backStack.lastOrNull() ?: FolioScreen.HomeTabs

    BackHandler(enabled = backStack.size > 1) {
        vm.popBack()
    }

    // Full-screen Reader bypasses all library DB subscriptions, bottom navigation, and mini-reader strip
    // so cold-starting straight into the Reader runs zero library SQL queries!
    if (currentScreen is FolioScreen.Reader) {
        ActiveReaderHost(
            vm = vm,
            bookId = currentScreen.bookId,
            initialListsTab = currentScreen.initialListsTab,
            onImportCustomFont = { fontPickerLauncher.launch(arrayOf("*/*")) },
        )
        return
    }

    FolioLibraryShell(
        vm = vm,
        currentScreen = currentScreen,
        onImportCustomFont = { fontPickerLauncher.launch(arrayOf("*/*")) },
    )
}

@Composable
private fun FolioLibraryShell(
    vm: FolioViewModel,
    currentScreen: FolioScreen,
    onImportCustomFont: () -> Unit,
) {
    val context = LocalContext.current
    val colors = FolioTheme.colors
    val view = LocalView.current

    val prefs by vm.preferencesState.collectAsStateWithLifecycle()
    val selectedTab by vm.selectedTab.collectAsStateWithLifecycle()

    val allBooks by vm.allBooks.collectAsStateWithLifecycle()
    val nonArchivedBooks by vm.activeNonArchivedBooks.collectAsStateWithLifecycle()
    val readingNowBooks by vm.readingNowBooks.collectAsStateWithLifecycle()
    val postponedBooks by vm.postponedBooks.collectAsStateWithLifecycle()
    val finishedBooks by vm.finishedBooks.collectAsStateWithLifecycle()
    val archivedBooks by vm.archivedBooks.collectAsStateWithLifecycle()
    val seriesSummaries by vm.seriesSummaries.collectAsStateWithLifecycle()
    val authorSummaries by vm.authorSummaries.collectAsStateWithLifecycle()
    val shelves by vm.shelves.collectAsStateWithLifecycle()
    val shelfBookMap by vm.shelfBookMap.collectAsStateWithLifecycle()
    val allQuotes by vm.allQuotes.collectAsStateWithLifecycle()
    val watchedFolders by vm.watchedFolders.collectAsStateWithLifecycle()
    val miniReaderBook by vm.miniReaderBook.collectAsStateWithLifecycle()
    val finishedThisYear by vm.finishedThisYearCount.collectAsStateWithLifecycle()
    val todayMinutes by vm.todayMinutesRead.collectAsStateWithLifecycle()

    val searchQuery by vm.searchQuery.collectAsStateWithLifecycle()
    val searchedBooks by vm.searchedBooks.collectAsStateWithLifecycle()
    val searchedQuotes by vm.searchedQuotes.collectAsStateWithLifecycle()

    var activeOptionsBook by remember { mutableStateOf<LibraryBook?>(null) }
    var assignShelfBook by remember { mutableStateOf<LibraryBook?>(null) }
    var showGoalSheet by remember { mutableStateOf(false) }

    val bookPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) {
            vm.importDocumentUris(uris)
        }
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri ->
        if (treeUri != null) {
            vm.addWatchedFolder(context, treeUri)
        }
    }

    fun launchBookPicker() {
        bookPickerLauncher.launch(arrayOf("*/*"))
    }

    val isBookCardScreen = currentScreen is FolioScreen.BookCard

    // Keep system bars transparent (no OS contrast scrim) with icon polarity matching the active app theme
    LaunchedEffect(colors.isDark, isBookCardScreen) {
        val activity = context as? Activity ?: return@LaunchedEffect
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            @Suppress("DEPRECATION")
            activity.window.isStatusBarContrastEnforced = false
        }
        activity.window.isNavigationBarContrastEnforced = false
        val controller = WindowCompat.getInsetsController(activity.window, view)
        controller.isAppearanceLightStatusBars = !colors.isDark && !isBookCardScreen
        controller.isAppearanceLightNavigationBars = !colors.isDark
    }

    // Global Dialogs & Bottom Sheets
    activeOptionsBook?.let { targetBook ->
        BookOptionsBottomSheet(
            book = targetBook,
            onDismiss = { activeOptionsBook = null },
            onAboutBook = { vm.openBookCard(targetBook.id) },
            onToggleFinished = { vm.toggleFinishedOrReset(targetBook) },
            onTogglePostponed = { vm.togglePostponed(targetBook) },
            onAddToShelf = { assignShelfBook = targetBook },
            onOpenToc = { vm.openReader(targetBook.id, ReaderListsTab.TOC) },
            onToggleArchive = { vm.toggleArchived(targetBook) },
            onShareFile = { vm.shareBookFile(context, targetBook) },
            onDeleteBook = { vm.deleteBook(targetBook.id) },
        )
    }

    assignShelfBook?.let { targetBook ->
        AssignBookToShelvesDialog(
            book = targetBook,
            shelves = shelves,
            shelfBookMap = shelfBookMap,
            onToggleShelf = { shelfId, assigned -> vm.setBookInShelf(shelfId, targetBook.id, assigned) },
            onCreateShelf = { name -> vm.createShelf(name) },
            onDismiss = { assignShelfBook = null },
        )
    }

    if (showGoalSheet) {
        ReadingGoalBottomSheet(
            config = prefs.readingGoal,
            finishedThisYear = finishedThisYear,
            todayMinutes = todayMinutes,
            onSave = { vm.updateReadingGoal(it) },
            onDismiss = { showGoalSheet = false },
        )
    }

    // Global Shell: Screen Content + Persistent Mini-Reader Strip + 4-Tab Bottom Navigation
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.backgroundPrimary),
    ) {
        Box(modifier = Modifier.weight(1f)) {
            when (currentScreen) {
                FolioScreen.HomeTabs -> {
                    when (selectedTab) {
                        RootTab.MY_BOOKS -> {
                            MyBooksScreen(
                                allNonArchivedCount = nonArchivedBooks.size,
                                readingNowBooks = readingNowBooks,
                                postponedCount = postponedBooks.size,
                                seriesCount = seriesSummaries.size,
                                authorsCount = authorSummaries.size,
                                finishedCount = finishedBooks.size,
                                archivedCount = archivedBooks.size,
                                customShelves = shelves,
                                readingGoal = prefs.readingGoal,
                                finishedThisYear = finishedThisYear,
                                onQuickSearch = { vm.selectRootTab(RootTab.SEARCH) {} },
                                onImportBooks = ::launchBookPicker,
                                onOpenGoalSheet = { showGoalSheet = true },
                                onOpenSection = { kind, id, title ->
                                    vm.navigateTo(FolioScreen.SectionList(kind, id, title))
                                },
                                onOpenSeriesDirectory = { vm.navigateTo(FolioScreen.SeriesDirectory) },
                                onOpenAuthorsDirectory = { vm.navigateTo(FolioScreen.AuthorsDirectory) },
                                onOpenBookCard = { vm.openBookCard(it.id) },
                                onOpenBookOptions = { activeOptionsBook = it },
                                onCreateShelf = { vm.createShelf(it) },
                                onRenameShelf = { shelf, newName -> vm.renameShelf(shelf.id, newName) },
                                onDeleteShelf = { vm.deleteShelf(it.id) },
                            )
                        }

                        RootTab.SEARCH -> {
                            val allGenres = remember(nonArchivedBooks) {
                                nonArchivedBooks.flatMap { it.genres }.distinct().sorted()
                            }
                            SearchScreen(
                                query = searchQuery,
                                onQueryChange = vm::updateSearchQuery,
                                matchedBooks = searchedBooks,
                                matchedQuotes = searchedQuotes,
                                allGenres = allGenres,
                                onOpenBookCard = { vm.openBookCard(it.id) },
                                onReadBook = { vm.openReader(it.id) },
                                onOpenBookOptions = { activeOptionsBook = it },
                                onOpenQuoteInReader = { q -> vm.openReader(q.bookId, ReaderListsTab.QUOTES) },
                                onSelectGenre = { genre ->
                                    vm.navigateTo(FolioScreen.SectionList(SectionKind.GENRE_BOOKS, genre, genre))
                                },
                            )
                        }

                        RootTab.PROFILE -> {
                            ProfileScreen(
                                totalBooksCount = nonArchivedBooks.size,
                                finishedBooksCount = finishedBooks.size,
                                totalQuotesCount = allQuotes.size,
                                readingGoal = prefs.readingGoal,
                                finishedThisYear = finishedThisYear,
                                todayMinutes = todayMinutes,
                                watchedFolders = watchedFolders,
                                currentLanguage = prefs.appLanguage,
                                currentThemeMode = prefs.appThemeMode,
                                onOpenGoalSheet = { showGoalSheet = true },
                                onOpenAllQuotes = { vm.navigateTo(FolioScreen.AllQuotesHub) },
                                onExportAllQuotes = { vm.shareQuotesExport(context, null, allQuotes, markdown = true) },
                                onAddWatchedFolder = { folderPickerLauncher.launch(null) },
                                onRescanFolders = vm::rescanWatchedFolders,
                                onRemoveFolder = vm::removeWatchedFolder,
                                onImportBooks = ::launchBookPicker,
                                onImportCustomFont = onImportCustomFont,
                                onSelectLanguage = vm::setAppLanguage,
                                onSelectThemeMode = vm::setAppThemeMode,
                            )
                        }

                        RootTab.READER -> Unit
                    }
                }

                is FolioScreen.SectionList -> {
                    val (sectionTitle, booksForSection, defaultSort) = when (currentScreen.kind) {
                        SectionKind.ALL_BOOKS -> Triple(
                            stringResource(R.string.shelf_all_books),
                            nonArchivedBooks,
                            SortOption.RECENTLY_READ,
                        )
                        SectionKind.READING_NOW -> Triple(
                            stringResource(R.string.reading_now_title),
                            readingNowBooks,
                            SortOption.RECENTLY_READ,
                        )
                        SectionKind.POSTPONED -> Triple(
                            stringResource(R.string.saved_for_later),
                            postponedBooks,
                            SortOption.RECENTLY_ADDED,
                        )
                        SectionKind.FINISHED -> Triple(
                            stringResource(R.string.shelf_finished),
                            finishedBooks,
                            SortOption.RECENTLY_READ,
                        )
                        SectionKind.ARCHIVE -> Triple(
                            stringResource(R.string.shelf_archive),
                            archivedBooks,
                            SortOption.RECENTLY_ADDED,
                        )
                        SectionKind.CUSTOM_SHELF -> {
                            val ids = shelfBookMap[currentScreen.targetId].orEmpty()
                            Triple(
                                currentScreen.customTitle ?: stringResource(R.string.my_shelves_title),
                                nonArchivedBooks.filter { it.id in ids },
                                SortOption.RECENTLY_ADDED,
                            )
                        }
                        SectionKind.SERIES_BOOKS -> Triple(
                            currentScreen.customTitle ?: stringResource(R.string.shelf_series),
                            nonArchivedBooks.filter { it.seriesName.equals(currentScreen.targetId, ignoreCase = true) },
                            SortOption.SERIES_ORDER,
                        )
                        SectionKind.AUTHOR_BOOKS -> Triple(
                            currentScreen.customTitle ?: stringResource(R.string.shelf_authors),
                            nonArchivedBooks.filter { b -> b.authors.any { it.equals(currentScreen.targetId, ignoreCase = true) } },
                            SortOption.TITLE_ASC,
                        )
                        SectionKind.GENRE_BOOKS -> Triple(
                            currentScreen.customTitle.orEmpty(),
                            nonArchivedBooks.filter { b -> b.genres.any { it.equals(currentScreen.targetId, ignoreCase = true) } },
                            SortOption.RECENTLY_READ,
                        )
                    }

                    SectionBookListScreen(
                        title = sectionTitle,
                        sourceBooks = booksForSection,
                        defaultSort = defaultSort,
                        onBack = { vm.popBack() },
                        onOpenBookCard = { vm.openBookCard(it.id) },
                        onReadBook = { vm.openReader(it.id) },
                        onOpenBookOptions = { activeOptionsBook = it },
                        onImportBooks = ::launchBookPicker,
                    )
                }

                FolioScreen.SeriesDirectory -> {
                    SeriesDirectoryScreen(
                        series = seriesSummaries,
                        onBack = { vm.popBack() },
                        onSelectSeries = { s ->
                            vm.navigateTo(FolioScreen.SectionList(SectionKind.SERIES_BOOKS, s.name, s.name))
                        },
                    )
                }

                FolioScreen.AuthorsDirectory -> {
                    AuthorsDirectoryScreen(
                        authors = authorSummaries,
                        onBack = { vm.popBack() },
                        onSelectAuthor = { a ->
                            vm.navigateTo(FolioScreen.SectionList(SectionKind.AUTHOR_BOOKS, a.fullName, a.fullName))
                        },
                    )
                }

                FolioScreen.AllQuotesHub -> {
                    AllQuotesHubScreen(
                        quotes = allQuotes,
                        onBack = { vm.popBack() },
                        onOpenQuote = { q -> vm.openReader(q.bookId, ReaderListsTab.QUOTES) },
                        onExportMarkdown = { vm.shareQuotesExport(context, null, allQuotes, markdown = true) },
                    )
                }

                is FolioScreen.BookCard -> {
                    val bookFlow = remember(vm, currentScreen.bookId) { vm.observeBook(currentScreen.bookId) }
                    val observedBook by bookFlow.collectAsStateWithLifecycle(
                        initialValue = allBooks.firstOrNull { it.id == currentScreen.bookId },
                    )
                    val book = observedBook
                    if (book != null) {
                        val bookQuotesFlow = remember(vm, book.id, book.title, book.displayAuthors) {
                            vm.observeQuotes(book.id, book.title, book.displayAuthors)
                        }
                        val bookQuotes by bookQuotesFlow.collectAsStateWithLifecycle(initialValue = emptyList())

                        BookCardScreen(
                            book = book,
                            quotes = bookQuotes,
                            onBack = { vm.popBack() },
                            onReadBook = { vm.openReader(book.id) },
                            onTogglePostponed = { vm.togglePostponed(book) },
                            onOpenOptions = { activeOptionsBook = book },
                            onOpenBookmarks = { vm.openReader(book.id, ReaderListsTab.BOOKMARKS) },
                            onOpenQuotes = { vm.openReader(book.id, ReaderListsTab.QUOTES) },
                            onClickAuthor = { authorName ->
                                vm.navigateTo(FolioScreen.SectionList(SectionKind.AUTHOR_BOOKS, authorName, authorName))
                            },
                            onClickSeries = { seriesName ->
                                vm.navigateTo(FolioScreen.SectionList(SectionKind.SERIES_BOOKS, seriesName, seriesName))
                            },
                            onClickGenre = { genre ->
                                vm.navigateTo(FolioScreen.SectionList(SectionKind.GENRE_BOOKS, genre, genre))
                            },
                        )
                    }
                }

                is FolioScreen.Reader -> Unit
            }
        }

        // Persistent Mini-Reader Strip above Bottom Navigation whenever an active book exists!
        miniReaderBook?.let { activeBook ->
            PersistentMiniReaderStrip(
                book = activeBook,
                onOpenBookCard = { vm.openBookCard(activeBook.id) },
                onContinueReading = { vm.openReader(activeBook.id) },
            )
        }

        FolioBottomNavBar(
            selectedTab = selectedTab,
            onSelectTab = { tab ->
                vm.selectRootTab(tab, onEmptyReaderRequestImport = ::launchBookPicker)
            },
        )
    }
}

@Composable
private fun ActiveReaderHost(
    vm: FolioViewModel,
    bookId: String,
    initialListsTab: ReaderListsTab?,
    onImportCustomFont: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val prefs by vm.preferencesState.collectAsStateWithLifecycle()
    val colors = FolioTheme.colors

    val instantPageData = remember(bookId) { vm.getInstantPageData(bookId) }
    var loadedDoc by remember(bookId) { mutableStateOf<BookDocument?>(vm.getBookDocumentInMemory(bookId)) }
    var loadedDocRevision by remember(bookId) { mutableIntStateOf(0) }
    var lastObservedRevision by remember(bookId) { mutableStateOf<Int?>(null) }
    var initialLocator by remember(bookId) { mutableStateOf(instantPageData?.anchorLocator ?: BookLocator()) }
    var isReady by remember(bookId) { mutableStateOf(loadedDoc != null || instantPageData != null) }

    val contentRevisionFlow = remember(vm, bookId) { vm.observeBookContentRevision(bookId) }
    val observedContentRevision by contentRevisionFlow.collectAsStateWithLifecycle(initialValue = null)
    val bookmarksFlow = remember(vm, bookId) { vm.observeBookmarks(bookId) }
    val bookmarks by bookmarksFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val quoteBookTitle = loadedDoc?.metadata?.title ?: instantPageData?.bookTitle.orEmpty()
    val quoteBookAuthor = loadedDoc?.metadata?.displayAuthors.orEmpty()
    val quotesFlow = remember(vm, bookId, quoteBookTitle, quoteBookAuthor) {
        vm.observeQuotes(bookId, quoteBookTitle, quoteBookAuthor)
    }
    val quotes by quotesFlow.collectAsStateWithLifecycle(initialValue = emptyList())

    LaunchedEffect(bookId) {
        coroutineScope {
            val posDeferred = async { vm.getReadingPosition(bookId) }
            val docDeferred = async { loadedDoc ?: vm.loadBookDocument(bookId) }
            val pos = posDeferred.await()
            if (pos != null) {
                initialLocator = pos.locator
            }
            loadedDoc = docDeferred.await()
            isReady = true
        }
    }

    // Live hot-reload when content_revision bumps (from source file update or ADB cache reset/reload)
    LaunchedEffect(bookId, observedContentRevision) {
        val rev = observedContentRevision ?: return@LaunchedEffect
        val prev = lastObservedRevision
        lastObservedRevision = rev
        if (prev == null) {
            if (loadedDocRevision == 0) {
                loadedDocRevision = rev
            }
            return@LaunchedEffect
        }
        if (rev != prev) {
            OfflineBitmapCache.evictBook(bookId)
            val freshDoc = vm.loadBookDocument(bookId)
            if (freshDoc != null) {
                loadedDoc = freshDoc
                loadedDocRevision = rev
                isReady = true
            }
        }
    }

    // Lightweight source-file change detection while Reader is actively visible (0% load in background)
    LaunchedEffect(bookId, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            vm.checkBookSourceUpdate(bookId, allowWatchedFolderLink = true)
            while (true) {
                delay(2000L)
                vm.checkBookSourceUpdate(bookId, allowWatchedFolderLink = false)
            }
        }
    }

    if (!isReady) {
        val loadingBg = ReaderPalettes.resolve(prefs.readerSettings, isEink = colors.isEink).pageBackground
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(loadingBg),
        )
        return
    }

    ReaderScreen(
        bookId = bookId,
        document = loadedDoc,
        contentRevision = loadedDocRevision,
        instantPageData = instantPageData,
        initialLocator = initialLocator,
        initialListsTab = initialListsTab,
        settings = prefs.readerSettings,
        isEinkMode = colors.isEink,
        bookmarks = bookmarks,
        quotes = quotes,
        fontRegistry = vm.container.fontRegistry,
        getPaginatedInMemory = { cfgHash -> vm.getPaginatedInMemory(bookId, cfgHash) },
        loadCachedPagination = { cfgHash -> vm.loadCachedPagination(bookId, cfgHash) },
        saveCachedPagination = { paginated -> vm.saveCachedPagination(bookId, paginated) },
        onSaveInstantSnapshot = { pageData -> vm.saveInstantPageSnapshot(bookId, pageData) },
        onBack = { vm.popBack() },
        onSavePosition = { loc, prog, curP, totP, ch ->
            vm.saveReadingPosition(bookId, loc, prog, curP, totP, ch)
        },
        onLogSession = { startedAt, secs, chars ->
            vm.logReadingSession(bookId, startedAt, secs, chars)
        },
        onUpdateSettings = vm::updateReaderSettings,
        onResetSettings = vm::resetReaderSettings,
        onImportCustomFont = onImportCustomFont,
        onToggleBookmark = { existingId, title, ch, snippet, loc, prog ->
            vm.toggleBookmarkOnPage(bookId, existingId, title, ch, snippet, loc, prog)
        },
        onRenameBookmark = { bm, newTitle -> vm.renameBookmark(bm.id, newTitle) },
        onDeleteBookmark = { bm -> vm.deleteBookmark(bm.id) },
        onAddQuote = { ch, selText, note, hex, sLoc, eLoc, prog ->
            vm.addQuote(bookId, ch, selText, note, hex, sLoc, eLoc, prog)
        },
        onUpdateQuote = { id, note, hex -> vm.updateQuote(id, note, hex) },
        onDeleteQuote = { q -> vm.deleteQuote(q.id) },
        onExportQuotes = { md ->
            vm.shareQuotesExport(context, loadedDoc?.metadata?.title, quotes, markdown = md)
        },
    )
}

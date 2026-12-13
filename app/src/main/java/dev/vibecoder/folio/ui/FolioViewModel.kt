package dev.vibecoder.folio.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.FileProvider
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import dev.vibecoder.folio.AppContainer
import dev.vibecoder.folio.core.data.prefs.AppPreferencesState
import dev.vibecoder.folio.core.data.repo.QuotesExporter
import dev.vibecoder.folio.core.domain.AppLanguage
import dev.vibecoder.folio.core.domain.AppThemeMode
import dev.vibecoder.folio.core.domain.AuthorSummary
import dev.vibecoder.folio.core.domain.BookDocument
import dev.vibecoder.folio.core.domain.BookLocator
import dev.vibecoder.folio.core.domain.BookmarkItem
import dev.vibecoder.folio.core.domain.CachedReaderPageData
import dev.vibecoder.folio.core.domain.ImportOutcome
import dev.vibecoder.folio.core.domain.LibraryBook
import dev.vibecoder.folio.core.domain.PaginatedBook
import dev.vibecoder.folio.core.domain.QuoteNoteItem
import dev.vibecoder.folio.core.domain.ReaderSettings
import dev.vibecoder.folio.core.domain.ReadingGoalConfig
import dev.vibecoder.folio.core.domain.ReadingPosition
import dev.vibecoder.folio.core.domain.ReadingSessionItem
import dev.vibecoder.folio.core.domain.SeriesSummary
import dev.vibecoder.folio.core.domain.ShelfItem
import dev.vibecoder.folio.core.domain.WatchedFolderItem
import dev.vibecoder.folio.core.parser.pagination.FolioTextLayoutEngine
import dev.vibecoder.folio.ui.components.OfflineBitmapCache
import dev.vibecoder.folio.ui.navigation.FolioScreen
import dev.vibecoder.folio.ui.navigation.ReaderListsTab
import dev.vibecoder.folio.ui.navigation.RootTab
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface UiMessageEvent {
    data class ImportedBooks(val count: Int) : UiMessageEvent
    data class ImportFailed(val fileName: String) : UiMessageEvent
    data object BookmarkAdded : UiMessageEvent
    data object BookmarkRemoved : UiMessageEvent
    data object CacheCleared : UiMessageEvent
    data class BookReloaded(val count: Int) : UiMessageEvent
}

class FolioViewModel(
    val container: AppContainer,
    hasLaunchDeepLink: Boolean = false,
) : ViewModel() {

    private val repo = container.repository
    private val prefs = container.preferences
    private val startupCache = container.startupCache
    private val bootSnapshot = startupCache.latestSnapshot ?: container.initialSnapshot

    private val initialPrefsState: AppPreferencesState = if (bootSnapshot != null) {
        AppPreferencesState(
            appThemeMode = bootSnapshot.appThemeMode,
            activeBookId = bootSnapshot.activeBookId,
            lastScreenWasReader = bootSnapshot.lastScreenWasReader,
            readerSettings = bootSnapshot.readerSettings,
        )
    } else {
        AppPreferencesState()
    }

    private val bootReaderBookId: String? = if (!hasLaunchDeepLink && bootSnapshot?.lastScreenWasReader == true) {
        (bootSnapshot.activeBookId ?: bootSnapshot.pageData?.bookId)?.takeIf { it.isNotBlank() }
    } else {
        null
    }

    private val _selectedTab = MutableStateFlow(RootTab.MY_BOOKS)
    val selectedTab: StateFlow<RootTab> = _selectedTab.asStateFlow()

    private val _backStack = MutableStateFlow<List<FolioScreen>>(
        if (bootReaderBookId != null) {
            listOf(FolioScreen.HomeTabs, FolioScreen.Reader(bootReaderBookId))
        } else {
            listOf(FolioScreen.HomeTabs)
        },
    )
    val backStack: StateFlow<List<FolioScreen>> = _backStack.asStateFlow()

    private var startupRestored = false
    private val _startupReady = MutableStateFlow(hasLaunchDeepLink || bootSnapshot != null)
    val startupReady: StateFlow<Boolean> = _startupReady.asStateFlow()

    fun restoreInitialDestinationIfNeeded(hasLaunchDeepLink: Boolean) {
        if (startupRestored) return
        startupRestored = true
        if (hasLaunchDeepLink) {
            _startupReady.value = true
            return
        }
        viewModelScope.launch {
            runCatching {
                if (bootReaderBookId != null) {
                    // Already rendered Frame 1 from instant snapshot; verify in background that book still exists
                    val exists = repo.isBookActiveAndUnarchived(bootReaderBookId)
                    if (!exists) {
                        prefs.setLastScreenWasReader(false)
                        startupCache.invalidateBook(bootReaderBookId)
                        if (_backStack.value.lastOrNull() == FolioScreen.Reader(bootReaderBookId)) {
                            _backStack.value = listOf(FolioScreen.HomeTabs)
                        }
                    }
                    return@runCatching
                }

                val persisted = prefs.state.first()
                val activeId = persisted.activeBookId
                if (persisted.lastScreenWasReader && !activeId.isNullOrBlank()) {
                    val exists = repo.isBookActiveAndUnarchived(activeId)
                    if (exists && _backStack.value == listOf(FolioScreen.HomeTabs)) {
                        repo.prefetchBookDocument(activeId)
                        _backStack.value = listOf(FolioScreen.HomeTabs, FolioScreen.Reader(activeId))
                    } else if (!exists) {
                        prefs.setLastScreenWasReader(false)
                        startupCache.updateNavigationStateAsync(lastScreenWasReader = false)
                    }
                } else if (bootSnapshot == null) {
                    startupCache.updateNavigationStateAsync(
                        lastScreenWasReader = false,
                        activeBookId = activeId,
                    )
                }
            }
            _startupReady.value = true
        }
    }

    private val _uiEvents = MutableSharedFlow<UiMessageEvent>(extraBufferCapacity = 8)
    val uiEvents = _uiEvents.asSharedFlow()

    val preferencesState: StateFlow<AppPreferencesState> = prefs.state.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        initialPrefsState,
    )

    val allBooks: StateFlow<List<LibraryBook>> = repo.allBooks.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList(),
    )

    val activeNonArchivedBooks: StateFlow<List<LibraryBook>> = repo.activeBooksNonArchived.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList(),
    )

    val readingNowBooks: StateFlow<List<LibraryBook>> = repo.readingNowBooks.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList(),
    )

    val postponedBooks: StateFlow<List<LibraryBook>> = repo.postponedBooks.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList(),
    )

    val finishedBooks: StateFlow<List<LibraryBook>> = repo.finishedBooks.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList(),
    )

    val archivedBooks: StateFlow<List<LibraryBook>> = repo.archivedBooks.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList(),
    )

    val seriesSummaries: StateFlow<List<SeriesSummary>> = repo.seriesSummaries.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList(),
    )

    val authorSummaries: StateFlow<List<AuthorSummary>> = repo.authorSummaries.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList(),
    )

    val shelves: StateFlow<List<ShelfItem>> = repo.shelves.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList(),
    )

    val shelfBookMap: StateFlow<Map<String, Set<String>>> = repo.shelfBookMap.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyMap(),
    )

    val allQuotes: StateFlow<List<QuoteNoteItem>> = repo.allQuotes.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList(),
    )

    val readingSessions: StateFlow<List<ReadingSessionItem>> = repo.readingSessions.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList(),
    )

    val watchedFolders: StateFlow<List<WatchedFolderItem>> = repo.watchedFolders.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList(),
    )

    /**
     * Persistent Mini-Reader book: prefers explicit `activeBookId` if still in library,
     * otherwise most recently read book (`lastReadAt > 0`), or first book in library once opened.
     */
    val miniReaderBook: StateFlow<LibraryBook?> = combine(
        allBooks,
        preferencesState,
    ) { books, pref ->
        val nonArchived = books.filter { !it.isArchived }
        pref.activeBookId?.let { id -> nonArchived.firstOrNull { it.id == id } }
            ?: nonArchived.filter { it.lastReadAt > 0L }.maxByOrNull { it.lastReadAt }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    // Global Search state
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    @OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
    val searchedBooks: StateFlow<List<LibraryBook>> = combine(
        _searchQuery.debounce(120),
        activeNonArchivedBooks,
    ) { q, books -> q to books }
        .flatMapLatest { (q, books) ->
            flow {
                if (q.isBlank()) emit(emptyList()) else emit(repo.searchBooks(q, books))
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val searchedQuotes: StateFlow<List<QuoteNoteItem>> = combine(
        _searchQuery,
        allQuotes,
    ) { q, quotes ->
        val needle = q.trim()
        if (needle.isEmpty()) {
            emptyList()
        } else {
            quotes.filter {
                it.selectedText.contains(needle, ignoreCase = true) ||
                    (it.noteText?.contains(needle, ignoreCase = true) == true) ||
                    it.bookTitle.contains(needle, ignoreCase = true)
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Goal metrics
    val finishedThisYearCount: StateFlow<Int> = finishedBooks.combine(allBooks) { finished, _ ->
        val currentYear = LocalDate.now().year
        finished.count { book ->
            val ts = book.lastReadAt.takeIf { it > 0L } ?: book.importedAt
            Instant.ofEpochMilli(ts).atZone(ZoneId.systemDefault()).year == currentYear
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val todayMinutesRead: StateFlow<Int> = readingSessions.combine(preferencesState) { sessions, _ ->
        val today = LocalDate.now().toString()
        val secs = sessions.filter { it.dateLocal == today }.sumOf { it.durationSeconds }
        (secs / 60L).toInt()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    // Navigation operations
    fun selectRootTab(tab: RootTab, onEmptyReaderRequestImport: () -> Unit) {
        if (tab == RootTab.READER) {
            val target = miniReaderBook.value ?: activeNonArchivedBooks.value.firstOrNull()
            if (target != null) {
                openReader(target.id)
            } else {
                onEmptyReaderRequestImport()
            }
            return
        }
        _selectedTab.value = tab
        _backStack.value = listOf(FolioScreen.HomeTabs)
        startupCache.updateNavigationStateAsync(lastScreenWasReader = false)
        viewModelScope.launch {
            prefs.setLastScreenWasReader(false)
        }
    }

    fun navigateTo(screen: FolioScreen) {
        _backStack.value = _backStack.value + screen
    }

    fun popBack(): Boolean {
        val current = _backStack.value
        if (current.size <= 1) return false
        val nextStack = current.dropLast(1)
        _backStack.value = nextStack
        if (current.lastOrNull() is FolioScreen.Reader && nextStack.lastOrNull() !is FolioScreen.Reader) {
            startupCache.updateNavigationStateAsync(lastScreenWasReader = false)
            viewModelScope.launch {
                prefs.setLastScreenWasReader(false)
            }
        }
        return true
    }

    fun openBookCard(bookId: String) {
        navigateTo(FolioScreen.BookCard(bookId))
    }

    fun openReader(bookId: String, initialListsTab: ReaderListsTab? = null) {
        repo.prefetchBookDocument(bookId)
        startupCache.updateNavigationStateAsync(lastScreenWasReader = true, activeBookId = bookId)
        viewModelScope.launch {
            prefs.setActiveBookId(bookId)
            prefs.setLastScreenWasReader(true)
        }
        val currentTop = _backStack.value.lastOrNull()
        if (currentTop is FolioScreen.Reader && currentTop.bookId == bookId) {
            if (currentTop.initialListsTab != initialListsTab) {
                _backStack.value = _backStack.value.dropLast(1) + FolioScreen.Reader(bookId, initialListsTab)
            }
            return
        }
        navigateTo(FolioScreen.Reader(bookId, initialListsTab))
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    // Book & File Import operations
    fun importDocumentUris(uris: List<Uri>, openFirstWhenSingle: Boolean = false) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            var importedCount = 0
            var updatedCount = 0
            var firstImportedBookId: String? = null
            for (uri in uris) {
                when (val outcome = repo.importManager.importFromUri(uri)) {
                    is ImportOutcome.Imported -> {
                        if (outcome.updatedInPlace) {
                            repo.evictTransientBookCaches(outcome.bookId)
                            OfflineBitmapCache.evictBook(outcome.bookId)
                            updatedCount++
                        } else {
                            importedCount++
                        }
                        if (firstImportedBookId == null) firstImportedBookId = outcome.bookId
                    }
                    is ImportOutcome.Failed -> {
                        _uiEvents.tryEmit(UiMessageEvent.ImportFailed(outcome.fileName))
                    }
                }
            }
            if (importedCount > 0 || updatedCount > 0) {
                if (preferencesState.value.activeBookId == null && firstImportedBookId != null) {
                    prefs.setActiveBookId(firstImportedBookId)
                }
                if (importedCount > 0) {
                    _uiEvents.tryEmit(UiMessageEvent.ImportedBooks(importedCount))
                } else if (updatedCount > 0) {
                    _uiEvents.tryEmit(UiMessageEvent.BookReloaded(updatedCount))
                }
                if (openFirstWhenSingle && uris.size == 1 && firstImportedBookId != null) {
                    openReader(firstImportedBookId)
                }
            }
        }
    }

    fun importLocalDirectoryForSeed(dirPath: String) {
        viewModelScope.launch {
            val dir = File(dirPath)
            val outcomes = repo.importManager.scanDirectoryFiles(dir)
            val imported = outcomes.filterIsInstance<ImportOutcome.Imported>()
            if (imported.isNotEmpty()) {
                prefs.setActiveBookId(imported.first().bookId)
                _uiEvents.tryEmit(UiMessageEvent.ImportedBooks(imported.size))
            }
        }
    }

    fun handleDeepLinkUri(uri: Uri) {
        if (uri.scheme == "folio") {
            viewModelScope.launch {
                val booksSnapshot = allBooks.value.ifEmpty { repo.allBooks.first() }
                when (uri.host) {
                    "tab" -> when (uri.lastPathSegment) {
                        "my_books" -> {
                            _selectedTab.value = RootTab.MY_BOOKS
                            _backStack.value = listOf(FolioScreen.HomeTabs)
                        }
                        "search" -> {
                            _selectedTab.value = RootTab.SEARCH
                            _backStack.value = listOf(FolioScreen.HomeTabs)
                        }
                        "profile" -> {
                            _selectedTab.value = RootTab.PROFILE
                            _backStack.value = listOf(FolioScreen.HomeTabs)
                        }
                        "reader" -> {
                            val b = miniReaderBook.value ?: booksSnapshot.firstOrNull { !it.isArchived }
                            if (b != null) openReader(b.id)
                        }
                    }
                    "section" -> {
                        _backStack.value = listOf(
                            FolioScreen.HomeTabs,
                            FolioScreen.SectionList(dev.vibecoder.folio.ui.navigation.SectionKind.ALL_BOOKS),
                        )
                    }
                    "seed" -> {
                        val defaultDir = java.io.File(
                            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                            "FolioTestBooks",
                        ).absolutePath
                        val path = uri.getQueryParameter("dir") ?: defaultDir
                        importLocalDirectoryForSeed(path)
                    }
                    "book" -> {
                        val bookId = uri.lastPathSegment ?: booksSnapshot.firstOrNull()?.id
                        if (bookId != null) openBookCard(bookId)
                    }
                    "reader" -> {
                        val bookId = uri.getQueryParameter("id")
                            ?: miniReaderBook.value?.id
                            ?: booksSnapshot.firstOrNull()?.id
                        val tabParam = uri.getQueryParameter("tab")
                        val listTab = when (tabParam?.lowercase()) {
                            "toc" -> ReaderListsTab.TOC
                            "bookmarks" -> ReaderListsTab.BOOKMARKS
                            "quotes" -> ReaderListsTab.QUOTES
                            else -> null
                        }
                        if (bookId != null) openReader(bookId, listTab)
                    }
                    "clear-cache" -> {
                        val bookId = uri.getQueryParameter("id")?.takeIf { it.isNotBlank() }
                        clearCache(bookId = bookId, showToast = true)
                    }
                    "reload" -> {
                        val bookId = uri.getQueryParameter("id")?.takeIf { it.isNotBlank() }
                        val fileName = uri.getQueryParameter("file")?.takeIf { it.isNotBlank() }
                        val path = uri.getQueryParameter("path")?.takeIf { it.isNotBlank() }
                        reloadFromSources(bookId = bookId, fileName = fileName, path = path, showToast = true)
                    }
                }
            }
        } else if (uri.scheme == "content" || uri.scheme == "file") {
            importDocumentUris(listOf(uri), openFirstWhenSingle = true)
        }
    }

    fun checkBookSourceUpdate(bookId: String, allowWatchedFolderLink: Boolean = false) {
        viewModelScope.launch {
            val reloaded = repo.refreshBookFromSource(
                bookId = bookId,
                allowWatchedFolderLink = allowWatchedFolderLink,
            )
            if (reloaded) {
                OfflineBitmapCache.evictBook(bookId)
            }
        }
    }

    fun clearCache(bookId: String? = null, showToast: Boolean = true) {
        viewModelScope.launch {
            FolioTextLayoutEngine.clearRenderedLayoutCache()
            if (!bookId.isNullOrBlank()) {
                OfflineBitmapCache.evictBook(bookId)
                repo.clearBookCache(bookId, bumpRevision = true)
            } else {
                OfflineBitmapCache.clear()
                repo.clearAllCaches(bumpRevisions = true)
            }
            if (showToast) {
                _uiEvents.tryEmit(UiMessageEvent.CacheCleared)
            }
        }
    }

    fun reloadFromSources(
        bookId: String? = null,
        fileName: String? = null,
        path: String? = null,
        showToast: Boolean = true,
    ) {
        viewModelScope.launch {
            var reloadedCount = 0
            var newlyImportedCount = 0
            when {
                !path.isNullOrBlank() -> {
                    val file = File(path)
                    if (file.isDirectory) {
                        val outcomes = repo.importManager.scanDirectoryFiles(file)
                        for (outcome in outcomes.filterIsInstance<ImportOutcome.Imported>()) {
                            if (outcome.updatedInPlace) {
                                repo.evictTransientBookCaches(outcome.bookId)
                                OfflineBitmapCache.evictBook(outcome.bookId)
                                reloadedCount++
                            } else if (!outcome.alreadyExisted) {
                                newlyImportedCount++
                            }
                        }
                    } else if (file.isFile) {
                        when (val outcome = repo.importManager.importFromFile(file)) {
                            is ImportOutcome.Imported -> {
                                if (outcome.updatedInPlace) {
                                    repo.evictTransientBookCaches(outcome.bookId)
                                    OfflineBitmapCache.evictBook(outcome.bookId)
                                    reloadedCount++
                                } else if (!outcome.alreadyExisted) {
                                    newlyImportedCount++
                                }
                            }
                            is ImportOutcome.Failed -> Unit
                        }
                    }
                }
                !bookId.isNullOrBlank() -> {
                    if (repo.refreshBookFromSource(bookId, allowWatchedFolderLink = true)) {
                        OfflineBitmapCache.evictBook(bookId)
                        reloadedCount++
                    }
                }
                !fileName.isNullOrBlank() -> {
                    val matchingIds = repo.findBooksByFileName(fileName)
                    for (id in matchingIds) {
                        if (repo.refreshBookFromSource(id, allowWatchedFolderLink = true)) {
                            OfflineBitmapCache.evictBook(id)
                            reloadedCount++
                        }
                    }
                    if (matchingIds.isEmpty()) {
                        val summary = repo.rescanWatchedFoldersAndRefresh()
                        summary.updatedBookIds.forEach { OfflineBitmapCache.evictBook(it) }
                        reloadedCount += summary.updatedBookIds.size
                        newlyImportedCount += summary.newlyImported
                    }
                }
                else -> {
                    val summary = repo.rescanWatchedFoldersAndRefresh()
                    summary.updatedBookIds.forEach { OfflineBitmapCache.evictBook(it) }
                    reloadedCount += summary.updatedBookIds.size
                    newlyImportedCount += summary.newlyImported
                    val activeId = (_backStack.value.lastOrNull() as? FolioScreen.Reader)?.bookId
                        ?: preferencesState.value.activeBookId
                    if (!activeId.isNullOrBlank() && activeId !in summary.updatedBookIds) {
                        if (repo.refreshBookFromSource(activeId, allowWatchedFolderLink = true)) {
                            OfflineBitmapCache.evictBook(activeId)
                            reloadedCount++
                        }
                    }
                }
            }
            if (showToast) {
                if (reloadedCount > 0) {
                    _uiEvents.tryEmit(UiMessageEvent.BookReloaded(reloadedCount))
                } else if (newlyImportedCount > 0) {
                    _uiEvents.tryEmit(UiMessageEvent.ImportedBooks(newlyImportedCount))
                }
            }
        }
    }

    fun addWatchedFolder(context: Context, treeUri: Uri) {
        viewModelScope.launch {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            val summary = repo.importManager.addAndScanWatchedFolder(treeUri)
            summary.updatedBookIds.forEach { id ->
                repo.evictTransientBookCaches(id)
                OfflineBitmapCache.evictBook(id)
            }
            if (summary.newlyImported > 0) {
                _uiEvents.tryEmit(UiMessageEvent.ImportedBooks(summary.newlyImported))
            } else if (summary.updatedBookIds.isNotEmpty()) {
                _uiEvents.tryEmit(UiMessageEvent.BookReloaded(summary.updatedBookIds.size))
            }
        }
    }

    fun rescanWatchedFolders() {
        viewModelScope.launch {
            val summary = repo.rescanWatchedFoldersAndRefresh()
            summary.updatedBookIds.forEach { OfflineBitmapCache.evictBook(it) }
            if (summary.newlyImported > 0) {
                _uiEvents.tryEmit(UiMessageEvent.ImportedBooks(summary.newlyImported))
            } else if (summary.updatedBookIds.isNotEmpty()) {
                _uiEvents.tryEmit(UiMessageEvent.BookReloaded(summary.updatedBookIds.size))
            }
        }
    }

    fun removeWatchedFolder(folderId: String) {
        viewModelScope.launch { repo.removeWatchedFolder(folderId) }
    }

    // Book & Shelf actions
    fun observeBook(bookId: String): Flow<LibraryBook?> = repo.observeBook(bookId)
    fun observeBookContentRevision(bookId: String): Flow<Int?> = repo.observeBookContentRevision(bookId)
    fun observeBookmarks(bookId: String): Flow<List<BookmarkItem>> = repo.observeBookmarksForBook(bookId)
    fun observeQuotes(bookId: String, title: String, author: String): Flow<List<QuoteNoteItem>> =
        repo.observeQuotesForBook(bookId, title, author)

    fun getBookDocumentInMemory(bookId: String): BookDocument? = repo.getBookDocumentInMemory(bookId)
    suspend fun loadBookDocument(bookId: String): BookDocument? = repo.loadBookDocument(bookId)
    suspend fun getReadingPosition(bookId: String): ReadingPosition? = repo.getReadingPosition(bookId)

    fun getInstantPageData(bookId: String): CachedReaderPageData? =
        startupCache.latestSnapshot?.pageData?.takeIf { it.bookId == bookId }

    fun saveInstantPageSnapshot(bookId: String, pageData: CachedReaderPageData) {
        val pref = preferencesState.value
        startupCache.savePageSnapshotAsync(
            bookId = bookId,
            appThemeMode = pref.appThemeMode,
            readerSettings = pref.readerSettings,
            pageData = pageData,
            lastScreenWasReader = _backStack.value.lastOrNull() is FolioScreen.Reader,
        )
    }

    fun getPaginatedInMemory(bookId: String, configHash: String): PaginatedBook? =
        startupCache.getPaginatedInMemory(bookId, configHash)

    suspend fun loadCachedPagination(bookId: String, configHash: String): PaginatedBook? =
        startupCache.getOrLoadPaginated(bookId, configHash)

    fun saveCachedPagination(bookId: String, paginated: PaginatedBook) {
        startupCache.putPaginated(bookId, paginated)
    }

    fun saveReadingPosition(
        bookId: String,
        locator: BookLocator,
        progressRatio: Float,
        currentPage: Int,
        totalPages: Int,
        chapterTitle: String?,
    ) {
        viewModelScope.launch {
            repo.saveReadingPosition(bookId, locator, progressRatio, currentPage, totalPages, chapterTitle)
        }
    }

    fun logReadingSession(bookId: String, startedAt: Long, durationSeconds: Long, charsRead: Int) {
        viewModelScope.launch {
            repo.logReadingSession(bookId, startedAt, durationSeconds, charsRead)
        }
    }

    fun togglePostponed(book: LibraryBook) {
        viewModelScope.launch { repo.togglePostponed(book.id, !book.isPostponed) }
    }

    fun toggleArchived(book: LibraryBook) {
        viewModelScope.launch { repo.toggleArchived(book.id, !book.isArchived) }
    }

    fun toggleFinishedOrReset(book: LibraryBook) {
        viewModelScope.launch { repo.markFinishedOrReset(book.id, !book.isFinished) }
    }

    fun deleteBook(bookId: String) {
        viewModelScope.launch {
            repo.deleteBook(bookId)
            val current = _backStack.value.lastOrNull()
            if ((current is FolioScreen.BookCard && current.bookId == bookId) ||
                (current is FolioScreen.Reader && current.bookId == bookId)
            ) {
                popBack()
            }
        }
    }

    fun createShelf(name: String) {
        viewModelScope.launch {
            repo.createShelf(name, shelves.value.size)
        }
    }

    fun renameShelf(shelfId: String, newName: String) {
        viewModelScope.launch { repo.renameShelf(shelfId, newName) }
    }

    fun deleteShelf(shelfId: String) {
        viewModelScope.launch { repo.deleteShelf(shelfId) }
    }

    fun setBookInShelf(shelfId: String, bookId: String, assigned: Boolean) {
        viewModelScope.launch { repo.setBookInShelf(shelfId, bookId, assigned) }
    }

    fun toggleBookmarkOnPage(
        bookId: String,
        existingBookmarkId: String?,
        defaultTitle: String,
        chapterTitle: String?,
        snippet: String,
        locator: BookLocator,
        progressRatio: Float,
    ) {
        viewModelScope.launch {
            if (existingBookmarkId != null) {
                repo.deleteBookmark(existingBookmarkId)
                _uiEvents.tryEmit(UiMessageEvent.BookmarkRemoved)
            } else {
                repo.addBookmark(bookId, defaultTitle, chapterTitle, snippet, locator, progressRatio)
                _uiEvents.tryEmit(UiMessageEvent.BookmarkAdded)
            }
        }
    }

    fun renameBookmark(bookmarkId: String, newTitle: String) {
        viewModelScope.launch { repo.renameBookmark(bookmarkId, newTitle) }
    }

    fun deleteBookmark(bookmarkId: String) {
        viewModelScope.launch { repo.deleteBookmark(bookmarkId) }
    }

    fun addQuote(
        bookId: String,
        chapterTitle: String?,
        selectedText: String,
        noteText: String?,
        colorHex: Long,
        startLocator: BookLocator,
        endLocator: BookLocator,
        progressRatio: Float,
    ) {
        viewModelScope.launch {
            repo.addQuote(bookId, chapterTitle, selectedText, noteText, colorHex, startLocator, endLocator, progressRatio)
        }
    }

    fun updateQuote(quoteId: String, noteText: String?, colorHex: Long) {
        viewModelScope.launch { repo.updateQuote(quoteId, noteText, colorHex) }
    }

    fun deleteQuote(quoteId: String) {
        viewModelScope.launch { repo.deleteQuote(quoteId) }
    }

    // Settings & Localization
    fun setAppLanguage(language: AppLanguage) {
        viewModelScope.launch {
            prefs.setAppLanguage(language)
            val localeList = if (language == AppLanguage.SYSTEM) {
                resolveSystemPreferredLocaleList()
            } else {
                LocaleListCompat.forLanguageTags(language.localeTag)
            }
            AppCompatDelegate.setApplicationLocales(localeList)
        }
    }

    fun setAppThemeMode(mode: AppThemeMode) {
        startupCache.updateThemeModeAsync(mode)
        viewModelScope.launch { prefs.setAppThemeMode(mode) }
    }

    fun updateReaderSettings(transform: (ReaderSettings) -> ReaderSettings) {
        viewModelScope.launch {
            val updated = prefs.updateReaderSettings(transform)
            startupCache.updateReaderSettingsAsync(updated)
        }
    }

    fun resetReaderSettings() {
        viewModelScope.launch {
            val updated = prefs.resetReaderSettings()
            startupCache.updateReaderSettingsAsync(updated)
        }
    }

    fun updateReadingGoal(config: ReadingGoalConfig) {
        viewModelScope.launch { prefs.updateReadingGoal(config) }
    }

    fun importCustomFont(uri: Uri) {
        viewModelScope.launch {
            val importedName = container.fontRegistry.importCustomFont(uri)
            if (importedName != null) {
                FolioTextLayoutEngine.clearRenderedLayoutCache()
                val updated = prefs.updateReaderSettings { it.copy(fontFamily = importedName) }
                startupCache.updateReaderSettingsAsync(updated)
            }
        }
    }

    // Share & Export helpers
    fun shareBookFile(context: Context, book: LibraryBook) {
        runCatching {
            val file = File(book.filePath)
            if (!file.exists()) return
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file,
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/octet-stream"
                putExtra(Intent.EXTRA_STREAM, contentUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, book.title))
        }
    }

    fun shareQuotesExport(context: Context, bookTitle: String?, quotes: List<QuoteNoteItem>, markdown: Boolean) {
        if (quotes.isEmpty()) return
        runCatching {
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val ext = if (markdown) "md" else "txt"
            val outFile = File(exportDir, "folio_quotes.$ext")
            val content = if (markdown) {
                QuotesExporter.toMarkdown(bookTitle, quotes)
            } else {
                QuotesExporter.toPlainText(bookTitle, quotes)
            }
            outFile.writeText(content, Charsets.UTF_8)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = if (markdown) "text/markdown" else "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, content)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, outFile.name))
        }
    }

    companion object {
        /**
         * On bilingual Android setups where Russian is configured alongside an English primary OS locale
         * (e.g. `[en_EE, ru_EE]`), honor Russian in `SYSTEM` mode so Folio matches LitRes out of the box
         * while still respecting explicit `AppLanguage.EN` / `AppLanguage.RU` overrides.
         */
        fun resolveSystemPreferredLocaleList(): LocaleListCompat {
            return runCatching {
                val sysLocales = android.content.res.Resources.getSystem().configuration.locales
                if (!sysLocales.isEmpty) {
                    val firstLang = sysLocales[0]?.language.orEmpty()
                    if (!firstLang.startsWith("ru", ignoreCase = true)) {
                        for (i in 1 until sysLocales.size()) {
                            if (sysLocales[i]?.language?.startsWith("ru", ignoreCase = true) == true) {
                                return@runCatching LocaleListCompat.forLanguageTags("ru")
                            }
                        }
                    }
                }
                LocaleListCompat.getEmptyLocaleList()
            }.getOrElse { LocaleListCompat.getEmptyLocaleList() }
        }

        fun factory(container: AppContainer, hasLaunchDeepLink: Boolean = false): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return FolioViewModel(container, hasLaunchDeepLink) as T
                }
            }
    }
}

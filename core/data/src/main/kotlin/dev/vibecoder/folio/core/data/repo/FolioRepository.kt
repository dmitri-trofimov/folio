package dev.vibecoder.folio.core.data.repo

import androidx.room.withTransaction
import dev.vibecoder.folio.core.data.db.BookEntity
import dev.vibecoder.folio.core.data.db.BookWithRelations
import dev.vibecoder.folio.core.data.db.BookmarkEntity
import dev.vibecoder.folio.core.data.db.FolioDatabase
import dev.vibecoder.folio.core.data.db.QuoteNoteEntity
import dev.vibecoder.folio.core.data.db.ReadingPositionEntity
import dev.vibecoder.folio.core.data.db.ReadingSessionEntity
import dev.vibecoder.folio.core.data.db.ShelfBookCrossRef
import dev.vibecoder.folio.core.data.db.ShelfEntity
import dev.vibecoder.folio.core.domain.AuthorSummary
import dev.vibecoder.folio.core.domain.BookDocument
import dev.vibecoder.folio.core.domain.BookFormat
import dev.vibecoder.folio.core.domain.BookFormatFilter
import dev.vibecoder.folio.core.domain.BookLocator
import dev.vibecoder.folio.core.domain.BookParseResult
import dev.vibecoder.folio.core.domain.BookmarkItem
import dev.vibecoder.folio.core.domain.FilterState
import dev.vibecoder.folio.core.domain.LibraryBook
import dev.vibecoder.folio.core.domain.QuoteNoteItem
import dev.vibecoder.folio.core.domain.ReadingPosition
import dev.vibecoder.folio.core.domain.ReadingProgressFilter
import dev.vibecoder.folio.core.domain.ReadingSessionItem
import dev.vibecoder.folio.core.domain.SeriesSummary
import dev.vibecoder.folio.core.domain.ShelfItem
import dev.vibecoder.folio.core.domain.SortOption
import dev.vibecoder.folio.core.domain.WatchedFolderItem
import dev.vibecoder.folio.core.parser.BookParserEngine
import dev.vibecoder.folio.core.parser.DomBinaryCache
import java.io.File
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class FolioRepository(
    private val database: FolioDatabase,
    val importManager: BookImportManager,
    private val parserEngine: BookParserEngine = BookParserEngine(),
    val startupCache: ReaderStartupCacheStore? = null,
) {
    private val dao = database.folioDao()
    private val preloadScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val docCacheLock = Any()
    private val docMemoryCache = object : LinkedHashMap<String, BookDocument>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, BookDocument>?): Boolean =
            size > 2
    }
    private val inFlightDocLoads = HashMap<String, Deferred<BookDocument?>>()

    init {
        importManager.onBeforeBookUpdated = { bookId ->
            evictTransientBookCaches(bookId)
        }
    }

    val allBooks: Flow<List<LibraryBook>> = dao.observeAllBooksWithRelations().map { rows ->
        rows.map { it.toDomain() }
    }

    val activeBooksNonArchived: Flow<List<LibraryBook>> = allBooks.map { list ->
        list.filter { !it.isArchived }
    }

    val readingNowBooks: Flow<List<LibraryBook>> = activeBooksNonArchived.map { list ->
        list.filter { (it.lastReadAt > 0L || it.progressRatio > 0f) && !it.isFinished }
            .sortedByDescending { it.lastReadAt.coerceAtLeast(it.importedAt) }
    }

    val postponedBooks: Flow<List<LibraryBook>> = activeBooksNonArchived.map { list ->
        list.filter { it.isPostponed }
    }

    val finishedBooks: Flow<List<LibraryBook>> = activeBooksNonArchived.map { list ->
        list.filter { it.isFinished }
    }

    val archivedBooks: Flow<List<LibraryBook>> = allBooks.map { list ->
        list.filter { it.isArchived }
    }

    val seriesSummaries: Flow<List<SeriesSummary>> = activeBooksNonArchived.map { books ->
        books.filter { !it.seriesName.isNullOrBlank() }
            .groupBy { it.seriesName!! }
            .map { (name, group) ->
                val sorted = group.sortedBy { it.seriesNumber ?: Int.MAX_VALUE }
                SeriesSummary(
                    id = sorted.first().seriesId ?: name,
                    name = name,
                    bookCount = group.size,
                    sampleCoverPath = sorted.firstNotNullOfOrNull { it.coverPath },
                )
            }
            .sortedBy { it.name.lowercase() }
    }

    val authorSummaries: Flow<List<AuthorSummary>> = combine(
        dao.observeAllAuthors(),
        dao.observeAllBookAuthorRefs(),
        activeBooksNonArchived,
    ) { authors, refs, visibleBooks ->
        val visibleIds = visibleBooks.map { it.id }.toSet()
        val countsByAuthor = refs.filter { it.bookId in visibleIds }.groupingBy { it.authorId }.eachCount()
        authors.mapNotNull { author ->
            val count = countsByAuthor[author.id] ?: 0
            if (count > 0) {
                AuthorSummary(
                    id = author.id,
                    fullName = author.fullName,
                    sortKey = author.sortKey,
                    bookCount = count,
                )
            } else {
                null
            }
        }
    }

    val shelves: Flow<List<ShelfItem>> = combine(
        dao.observeShelves(),
        dao.observeAllShelfBookRefs(),
    ) { shelves, refs ->
        val counts = refs.groupingBy { it.shelfId }.eachCount()
        shelves.map { shelf ->
            ShelfItem(
                id = shelf.id,
                name = shelf.name,
                sortOrder = shelf.sortOrder,
                bookCount = counts[shelf.id] ?: 0,
                createdAt = shelf.createdAt,
            )
        }
    }

    val shelfBookMap: Flow<Map<String, Set<String>>> = dao.observeAllShelfBookRefs().map { refs ->
        refs.groupBy({ it.shelfId }, { it.bookId }).mapValues { it.value.toSet() }
    }

    val allQuotes: Flow<List<QuoteNoteItem>> = combine(
        dao.observeAllQuotes(),
        allBooks,
    ) { quotes, books ->
        val booksById = books.associateBy { it.id }
        quotes.map { q ->
            val b = booksById[q.bookId]
            q.toDomain(bookTitle = b?.title.orEmpty(), bookAuthor = b?.displayAuthors.orEmpty())
        }
    }

    val readingSessions: Flow<List<ReadingSessionItem>> = dao.observeReadingSessions().map { list ->
        list.map {
            ReadingSessionItem(
                id = it.id,
                bookId = it.bookId,
                startedAt = it.startedAt,
                durationSeconds = it.durationSeconds,
                charsRead = it.charsRead,
                dateLocal = it.dateLocal,
            )
        }
    }

    val watchedFolders: Flow<List<WatchedFolderItem>> = dao.observeWatchedFolders().map { list ->
        list.map {
            WatchedFolderItem(
                id = it.id,
                treeUri = it.treeUri,
                displayName = it.displayName,
                lastScannedAt = it.lastScannedAt,
                bookCount = it.bookCount,
            )
        }
    }

    fun observeBook(bookId: String): Flow<LibraryBook?> =
        dao.observeBookById(bookId).map { it?.toDomain() }

    fun observeBookContentRevision(bookId: String): Flow<Int?> =
        dao.observeBookContentRevision(bookId).distinctUntilChanged()

    fun observeBookmarksForBook(bookId: String): Flow<List<BookmarkItem>> =
        dao.observeBookmarksForBook(bookId).map { list -> list.map { it.toDomain() } }

    fun observeQuotesForBook(bookId: String, bookTitle: String = "", bookAuthor: String = ""): Flow<List<QuoteNoteItem>> =
        dao.observeQuotesForBook(bookId).map { list -> list.map { it.toDomain(bookTitle, bookAuthor) } }

    suspend fun searchBooks(query: String, snapshot: List<LibraryBook>): List<LibraryBook> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext emptyList()
        val ftsIds = database.searchBookIdsFts(trimmed)
        if (ftsIds.isNotEmpty()) {
            val byId = snapshot.associateBy { it.id }
            return@withContext ftsIds.mapNotNull { byId[it] }
        }
        snapshot.filter { b ->
            b.title.contains(trimmed, ignoreCase = true) ||
                b.displayAuthors.contains(trimmed, ignoreCase = true) ||
                (b.seriesName?.contains(trimmed, ignoreCase = true) == true) ||
                b.annotation.contains(trimmed, ignoreCase = true)
        }
    }

    fun getBookDocumentInMemory(bookId: String): BookDocument? = synchronized(docCacheLock) {
        docMemoryCache[bookId]
    }

    fun prefetchBookDocument(bookId: String) {
        synchronized(docCacheLock) {
            if (docMemoryCache.containsKey(bookId) || inFlightDocLoads.containsKey(bookId)) return
            inFlightDocLoads[bookId] = preloadScope.async { loadBookDocumentInternal(bookId) }
        }
    }

    suspend fun loadBookDocument(bookId: String): BookDocument? {
        val deferred = synchronized(docCacheLock) {
            docMemoryCache[bookId]?.let { return it }
            inFlightDocLoads[bookId] ?: preloadScope.async { loadBookDocumentInternal(bookId) }
                .also { inFlightDocLoads[bookId] = it }
        }
        return deferred.await()
    }

    private suspend fun loadBookDocumentInternal(bookId: String): BookDocument? = withContext(Dispatchers.IO) {
        try {
            val cacheFile = importManager.domCacheFile(bookId)
            val cached = DomBinaryCache.read(cacheFile)
            if (cached != null) {
                synchronized(docCacheLock) { docMemoryCache[bookId] = cached }
                return@withContext cached
            }

            val rel = dao.getBookById(bookId) ?: return@withContext null
            val bookFile = File(rel.book.filePath)
            if (!bookFile.exists()) return@withContext null

            val parsed = parserEngine.parseFile(bookFile, importManager.bookImagesDir(bookId))
            if (parsed is BookParseResult.Success) {
                DomBinaryCache.write(cacheFile, parsed.document)
                synchronized(docCacheLock) { docMemoryCache[bookId] = parsed.document }
                parsed.document
            } else {
                null
            }
        } finally {
            synchronized(docCacheLock) { inFlightDocLoads.remove(bookId) }
        }
    }

    suspend fun isBookActiveAndUnarchived(bookId: String): Boolean = withContext(Dispatchers.IO) {
        dao.countActiveBookById(bookId) > 0
    }

    suspend fun getReadingPosition(bookId: String): ReadingPosition? = withContext(Dispatchers.IO) {
        dao.getReadingPosition(bookId)?.let {
            ReadingPosition(
                bookId = it.bookId,
                locator = BookLocator(it.bodyIndex, it.blockIndex, it.charOffset),
                progressRatio = it.progressRatio,
                currentPage = it.currentPage,
                totalPages = it.totalPages,
                chapterTitle = it.chapterTitle,
                updatedAt = it.updatedAt,
            )
        }
    }

    suspend fun saveReadingPosition(
        bookId: String,
        locator: BookLocator,
        progressRatio: Float,
        currentPage: Int,
        totalPages: Int,
        chapterTitle: String?,
    ) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        database.withTransaction {
            dao.upsertReadingPosition(
                ReadingPositionEntity(
                    bookId = bookId,
                    bodyIndex = locator.bodyIndex,
                    blockIndex = locator.blockIndex,
                    charOffset = locator.charOffset,
                    progressRatio = progressRatio.coerceIn(0f, 1f),
                    currentPage = currentPage.coerceAtLeast(1),
                    totalPages = totalPages.coerceAtLeast(1),
                    chapterTitle = chapterTitle,
                    updatedAt = now,
                ),
            )
            dao.touchLastReadAt(bookId, now)
            if (progressRatio >= 0.995f) {
                dao.setBookFinished(bookId, true)
            }
        }
    }

    suspend fun togglePostponed(bookId: String, postponed: Boolean) = withContext(Dispatchers.IO) {
        dao.setBookPostponed(bookId, postponed)
    }

    suspend fun toggleArchived(bookId: String, archived: Boolean) = withContext(Dispatchers.IO) {
        dao.setBookArchived(bookId, archived)
        if (archived) {
            startupCache?.invalidateBook(bookId)
        }
    }

    suspend fun markFinishedOrReset(bookId: String, finished: Boolean) = withContext(Dispatchers.IO) {
        dao.setBookFinished(bookId, finished)
        if (!finished) {
            startupCache?.clearPageDataForBookAsync(bookId)
            val pos = dao.getReadingPosition(bookId)
            if (pos != null) {
                dao.upsertReadingPosition(
                    pos.copy(
                        bodyIndex = 0,
                        blockIndex = 0,
                        charOffset = 0,
                        progressRatio = 0f,
                        currentPage = 1,
                        updatedAt = System.currentTimeMillis(),
                    ),
                )
            }
        }
    }

    suspend fun deleteBook(bookId: String) = withContext(Dispatchers.IO) {
        synchronized(docCacheLock) {
            docMemoryCache.remove(bookId)
            inFlightDocLoads.remove(bookId)?.cancel()
        }
        startupCache?.invalidateBook(bookId)
        val rel = dao.getBookById(bookId)
        dao.deleteBookById(bookId)
        database.deleteFtsEntry(bookId)
        importManager.domCacheFile(bookId).delete()
        rel?.book?.coverPath?.let { File(it).delete() }
        File(importManager.booksStorageRoot(), bookId).deleteRecursively()
    }

    /**
     * Evicts RAM document cache + pagination/snapshot caches after [bookId] was re-parsed in-place
     * (keeping the freshly written DOM binary cache intact).
     */
    suspend fun evictTransientBookCaches(bookId: String) = withContext(Dispatchers.IO) {
        synchronized(docCacheLock) {
            docMemoryCache.remove(bookId)
            inFlightDocLoads.remove(bookId)?.cancel()
        }
        startupCache?.clearBookCachesSync(bookId, preserveNavigationState = true)
    }

    /**
     * Clears ALL caches for a single book (RAM DOM, disk DOM, pagination RAM+disk, instant snapshot)
     * and bumps content_revision so an open ReaderScreen immediately re-parses and re-paginates.
     */
    suspend fun clearBookCache(bookId: String, bumpRevision: Boolean = true) = withContext(Dispatchers.IO) {
        synchronized(docCacheLock) {
            docMemoryCache.remove(bookId)
            inFlightDocLoads.remove(bookId)?.cancel()
        }
        runCatching { importManager.domCacheFile(bookId).delete() }
        startupCache?.clearBookCachesSync(bookId, preserveNavigationState = true)
        if (bumpRevision) {
            dao.incrementContentRevision(bookId)
        }
    }

    /**
     * Clears ALL caches across Folio (RAM DOM, disk parsed_dom, pagination RAM+disk, instant snapshot)
     * without touching books, reading positions, bookmarks, quotes, shelves, or preferences.
     */
    suspend fun clearAllCaches(bumpRevisions: Boolean = true) = withContext(Dispatchers.IO) {
        synchronized(docCacheLock) {
            docMemoryCache.clear()
            inFlightDocLoads.values.forEach { it.cancel() }
            inFlightDocLoads.clear()
        }
        runCatching {
            importManager.domCacheRoot().listFiles()?.forEach { it.delete() }
        }
        startupCache?.clearAllCaches()
        if (bumpRevisions) {
            dao.incrementAllContentRevisions()
        }
    }

    /**
     * Fast-checks whether [bookId]'s source file changed on disk/SAF.
     * If changed, reloads in-place, evicts stale pagination/RAM caches, and returns true.
     */
    suspend fun refreshBookFromSource(
        bookId: String,
        allowWatchedFolderLink: Boolean = false,
    ): Boolean = withContext(Dispatchers.IO) {
        val reloaded = importManager.checkAndReloadBookIfChanged(
            bookId = bookId,
            allowWatchedFolderLink = allowWatchedFolderLink,
        )
        if (reloaded) {
            evictTransientBookCaches(bookId)
        }
        reloaded
    }

    suspend fun rescanWatchedFoldersAndRefresh(): WatchedFolderScanSummary = withContext(Dispatchers.IO) {
        val summary = importManager.rescanAllWatchedFolders()
        for (bookId in summary.updatedBookIds) {
            evictTransientBookCaches(bookId)
        }
        summary
    }

    suspend fun findBooksByFileName(fileName: String): List<String> = withContext(Dispatchers.IO) {
        dao.getBooksByOriginalFileName(fileName).map { it.id }
    }

    suspend fun addBookmark(
        bookId: String,
        title: String,
        chapterTitle: String?,
        snippet: String,
        locator: BookLocator,
        progressRatio: Float,
    ): String = withContext(Dispatchers.IO) {
        val id = UUID.randomUUID().toString()
        dao.upsertBookmark(
            BookmarkEntity(
                id = id,
                bookId = bookId,
                title = title,
                chapterTitle = chapterTitle,
                snippet = snippet,
                bodyIndex = locator.bodyIndex,
                blockIndex = locator.blockIndex,
                charOffset = locator.charOffset,
                progressRatio = progressRatio,
                createdAt = System.currentTimeMillis(),
            ),
        )
        id
    }

    suspend fun renameBookmark(bookmarkId: String, newTitle: String) = withContext(Dispatchers.IO) {
        dao.renameBookmark(bookmarkId, newTitle.trim())
    }

    suspend fun deleteBookmark(bookmarkId: String) = withContext(Dispatchers.IO) {
        dao.deleteBookmark(bookmarkId)
    }

    suspend fun addQuote(
        bookId: String,
        chapterTitle: String?,
        selectedText: String,
        noteText: String?,
        colorHex: Long,
        startLocator: BookLocator,
        endLocator: BookLocator,
        progressRatio: Float,
    ): String = withContext(Dispatchers.IO) {
        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        dao.upsertQuote(
            QuoteNoteEntity(
                id = id,
                bookId = bookId,
                chapterTitle = chapterTitle,
                selectedText = selectedText,
                noteText = noteText?.trim()?.takeIf { it.isNotEmpty() },
                colorHex = colorLongToHex(colorHex),
                startBody = startLocator.bodyIndex,
                startBlock = startLocator.blockIndex,
                startOffset = startLocator.charOffset,
                endBody = endLocator.bodyIndex,
                endBlock = endLocator.blockIndex,
                endOffset = endLocator.charOffset,
                progressRatio = progressRatio,
                createdAt = now,
                updatedAt = now,
            ),
        )
        id
    }

    suspend fun updateQuote(quoteId: String, noteText: String?, colorHex: Long) = withContext(Dispatchers.IO) {
        dao.updateQuoteNoteAndColor(
            quoteId = quoteId,
            noteText = noteText?.trim()?.takeIf { it.isNotEmpty() },
            colorHex = colorLongToHex(colorHex),
            updatedAt = System.currentTimeMillis(),
        )
    }

    suspend fun deleteQuote(quoteId: String) = withContext(Dispatchers.IO) {
        dao.deleteQuote(quoteId)
    }

    suspend fun createShelf(name: String, sortOrder: Int = 0) = withContext(Dispatchers.IO) {
        val clean = name.trim()
        if (clean.isEmpty()) return@withContext
        dao.upsertShelf(
            ShelfEntity(
                id = UUID.randomUUID().toString(),
                name = clean,
                sortOrder = sortOrder,
                createdAt = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun renameShelf(shelfId: String, newName: String) = withContext(Dispatchers.IO) {
        val clean = newName.trim()
        if (clean.isNotEmpty()) dao.renameShelf(shelfId, clean)
    }

    suspend fun deleteShelf(shelfId: String) = withContext(Dispatchers.IO) {
        dao.deleteShelf(shelfId)
    }

    suspend fun setBookInShelf(shelfId: String, bookId: String, assigned: Boolean) = withContext(Dispatchers.IO) {
        if (assigned) {
            dao.addBookToShelf(ShelfBookCrossRef(shelfId, bookId, System.currentTimeMillis()))
        } else {
            dao.removeBookFromShelf(shelfId, bookId)
        }
    }

    suspend fun logReadingSession(bookId: String, startedAt: Long, durationSeconds: Long, charsRead: Int) =
        withContext(Dispatchers.IO) {
            if (durationSeconds < 3L) return@withContext
            dao.insertReadingSession(
                ReadingSessionEntity(
                    id = UUID.randomUUID().toString(),
                    bookId = bookId,
                    startedAt = startedAt,
                    durationSeconds = durationSeconds,
                    charsRead = charsRead.coerceAtLeast(0),
                    dateLocal = LocalDate.now().toString(),
                ),
            )
        }

    suspend fun removeWatchedFolder(folderId: String) = withContext(Dispatchers.IO) {
        dao.deleteWatchedFolder(folderId)
    }

    companion object {
        fun filterAndSort(
            books: List<LibraryBook>,
            filter: FilterState,
            sort: SortOption,
        ): List<LibraryBook> {
            val filtered = books.filter { book ->
                val formatOk = when (filter.format) {
                    BookFormatFilter.ALL -> true
                    BookFormatFilter.FB2 -> book.format == BookFormat.FB2
                    BookFormatFilter.EPUB -> book.format == BookFormat.EPUB
                }
                val progressOk = when (filter.progress) {
                    ReadingProgressFilter.ALL -> true
                    ReadingProgressFilter.NOT_STARTED -> book.progressRatio <= 0.001f && !book.isFinished && book.lastReadAt == 0L
                    ReadingProgressFilter.IN_PROGRESS -> (book.progressRatio > 0.001f || book.lastReadAt > 0L) && !book.isFinished
                    ReadingProgressFilter.FINISHED -> book.isFinished
                }
                val langOk = filter.language == null || book.lang.equals(filter.language, ignoreCase = true)
                val genreOk = filter.genre == null || book.genres.any { it.equals(filter.genre, ignoreCase = true) }
                formatOk && progressOk && langOk && genreOk
            }

            return when (sort) {
                SortOption.RECENTLY_READ -> filtered.sortedWith(
                    compareByDescending<LibraryBook> { it.lastReadAt }
                        .thenByDescending { it.importedAt },
                )
                SortOption.RECENTLY_ADDED -> filtered.sortedByDescending { it.importedAt }
                SortOption.TITLE_ASC -> filtered.sortedBy { it.title.lowercase() }
                SortOption.AUTHOR_ASC -> filtered.sortedBy {
                    it.authors.firstOrNull()?.substringAfterLast(' ')?.lowercase() ?: it.title.lowercase()
                }
                SortOption.SERIES_ORDER -> filtered.sortedWith(
                    compareBy<LibraryBook>({ it.seriesName == null }, { it.seriesName?.lowercase() ?: "" }, { it.seriesNumber ?: Int.MAX_VALUE }, { it.title.lowercase() }),
                )
                SortOption.PUBLISH_YEAR_DESC -> filtered.sortedWith(
                    compareByDescending<LibraryBook> { it.publishYear?.toIntOrNull() ?: 0 }
                        .thenBy { it.title.lowercase() },
                )
            }
        }

        private fun colorLongToHex(c: Long): String = String.format("#%06X", (c and 0xFFFFFFL))

        private fun hexToColorLong(hex: String): Long {
            val clean = hex.trim().removePrefix("#")
            val rgb = clean.toLongOrNull(16) ?: 0xEECC04L
            return 0xFF000000L or (rgb and 0xFFFFFFL)
        }

        private fun BookWithRelations.toDomain(): LibraryBook {
            val b: BookEntity = book
            return LibraryBook(
                id = b.id,
                sha256 = b.sha256,
                format = when {
                    b.format.equals("EPUB", ignoreCase = true) -> BookFormat.EPUB
                    else -> BookFormat.FB2
                },
                title = b.title,
                subtitle = b.subtitle,
                authors = authors.map { it.fullName },
                translators = b.translatorsCsv.split(',').map { it.trim() }.filter { it.isNotEmpty() },
                annotation = b.annotation,
                lang = b.lang,
                publishYear = b.publishYear,
                publisher = b.publisher,
                city = b.city,
                isbn = b.isbn,
                seriesId = b.seriesId,
                seriesName = b.seriesName,
                seriesNumber = b.seriesNumber,
                genres = b.genresCsv.split(',').map { it.trim() }.filter { it.isNotEmpty() },
                keywords = b.keywordsCsv.split(',').map { it.trim() }.filter { it.isNotEmpty() },
                filePath = b.filePath,
                originalFileName = b.originalFileName,
                fileSizeBytes = b.fileSizeBytes,
                coverPath = b.coverPath,
                totalChars = b.totalChars,
                estimatedPages = b.estimatedPages,
                isPostponed = b.isPostponed,
                isArchived = b.isArchived,
                isFinished = b.isFinished,
                importedAt = b.importedAt,
                lastReadAt = b.lastReadAt,
                progressRatio = position?.progressRatio ?: 0f,
                currentPage = position?.currentPage ?: 1,
                totalPages = position?.totalPages ?: b.estimatedPages.coerceAtLeast(1),
                currentChapterTitle = position?.chapterTitle,
                bookmarkCount = bookmarks.size,
                quoteCount = quotes.size,
                sourceUri = b.sourceUri,
                contentRevision = b.contentRevision,
            )
        }

        private fun BookmarkEntity.toDomain(): BookmarkItem = BookmarkItem(
            id = id,
            bookId = bookId,
            title = title,
            chapterTitle = chapterTitle,
            snippet = snippet,
            locator = BookLocator(bodyIndex, blockIndex, charOffset),
            progressRatio = progressRatio,
            createdAt = createdAt,
        )

        private fun QuoteNoteEntity.toDomain(bookTitle: String, bookAuthor: String): QuoteNoteItem = QuoteNoteItem(
            id = id,
            bookId = bookId,
            bookTitle = bookTitle,
            bookAuthor = bookAuthor,
            chapterTitle = chapterTitle,
            selectedText = selectedText,
            noteText = noteText,
            colorHex = hexToColorLong(colorHex),
            startLocator = BookLocator(startBody, startBlock, startOffset),
            endLocator = BookLocator(endBody, endBlock, endOffset),
            progressRatio = progressRatio,
            createdAt = createdAt,
            updatedAt = updatedAt,
        )
    }
}

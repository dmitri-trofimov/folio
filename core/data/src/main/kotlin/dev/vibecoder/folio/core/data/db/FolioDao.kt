package dev.vibecoder.folio.core.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Transaction
import androidx.room.Update
import androidx.sqlite.db.SupportSQLiteQuery
import kotlinx.coroutines.flow.Flow

@Dao
interface FolioDao {
    @Transaction
    @Query("SELECT * FROM books ORDER BY CASE WHEN last_read_at > 0 THEN last_read_at ELSE imported_at END DESC")
    fun observeAllBooksWithRelations(): Flow<List<BookWithRelations>>

    @Transaction
    @Query("SELECT * FROM books WHERE id = :bookId LIMIT 1")
    fun observeBookById(bookId: String): Flow<BookWithRelations?>

    @Query("SELECT content_revision FROM books WHERE id = :bookId LIMIT 1")
    fun observeBookContentRevision(bookId: String): Flow<Int?>

    @Transaction
    @Query("SELECT * FROM books WHERE id = :bookId LIMIT 1")
    suspend fun getBookById(bookId: String): BookWithRelations?

    @Query("SELECT COUNT(*) FROM books WHERE id = :bookId AND is_archived = 0")
    suspend fun countActiveBookById(bookId: String): Int

    @Query("SELECT * FROM books WHERE sha256 = :sha256 LIMIT 1")
    suspend fun getBookBySha256(sha256: String): BookEntity?

    @Query("SELECT * FROM books WHERE source_uri = :sourceUri LIMIT 1")
    suspend fun getBookBySourceUri(sourceUri: String): BookEntity?

    @Query("SELECT * FROM books WHERE original_file_name = :fileName")
    suspend fun getBooksByOriginalFileName(fileName: String): List<BookEntity>

    @Query("SELECT * FROM books")
    suspend fun getAllBookEntities(): List<BookEntity>

    @Query("UPDATE books SET source_uri = :sourceUri, source_last_modified = :lastModified, source_size = :size WHERE id = :bookId")
    suspend fun updateBookSourceMetadata(bookId: String, sourceUri: String, lastModified: Long, size: Long)

    @Query("UPDATE books SET content_revision = content_revision + 1 WHERE id = :bookId")
    suspend fun incrementContentRevision(bookId: String)

    @Query("UPDATE books SET content_revision = content_revision + 1")
    suspend fun incrementAllContentRevisions()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBook(book: BookEntity)

    @Update
    suspend fun updateBook(book: BookEntity)

    @Query("DELETE FROM books WHERE id = :bookId")
    suspend fun deleteBookById(bookId: String)

    @Query("UPDATE books SET is_postponed = :postponed WHERE id = :bookId")
    suspend fun setBookPostponed(bookId: String, postponed: Boolean)

    @Query("UPDATE books SET is_archived = :archived WHERE id = :bookId")
    suspend fun setBookArchived(bookId: String, archived: Boolean)

    @Query("UPDATE books SET is_finished = :finished WHERE id = :bookId")
    suspend fun setBookFinished(bookId: String, finished: Boolean)

    @Query("UPDATE books SET last_read_at = :timestamp WHERE id = :bookId")
    suspend fun touchLastReadAt(bookId: String, timestamp: Long)

    // Series & Authors
    @Query("SELECT * FROM series WHERE name = :name LIMIT 1")
    suspend fun getSeriesByName(name: String): SeriesEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSeries(series: SeriesEntity)

    @Query("SELECT * FROM authors WHERE full_name = :fullName LIMIT 1")
    suspend fun getAuthorByFullName(fullName: String): AuthorEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAuthor(author: AuthorEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBookAuthorRefs(refs: List<BookAuthorCrossRef>)

    @Query("DELETE FROM book_authors WHERE book_id = :bookId")
    suspend fun deleteBookAuthorRefs(bookId: String)

    @Query("SELECT * FROM authors ORDER BY sort_key COLLATE NOCASE ASC")
    fun observeAllAuthors(): Flow<List<AuthorEntity>>

    @Query("SELECT * FROM book_authors")
    fun observeAllBookAuthorRefs(): Flow<List<BookAuthorCrossRef>>

    // Reading position
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReadingPosition(position: ReadingPositionEntity)

    @Query("SELECT * FROM reading_positions WHERE book_id = :bookId LIMIT 1")
    suspend fun getReadingPosition(bookId: String): ReadingPositionEntity?

    @Query("DELETE FROM reading_positions WHERE book_id = :bookId")
    suspend fun deleteReadingPosition(bookId: String)

    // Bookmarks
    @Query("SELECT * FROM bookmarks WHERE book_id = :bookId ORDER BY body_index ASC, block_index ASC, char_offset ASC")
    fun observeBookmarksForBook(bookId: String): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks ORDER BY created_at DESC")
    fun observeAllBookmarks(): Flow<List<BookmarkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBookmark(bookmark: BookmarkEntity)

    @Query("UPDATE bookmarks SET title = :title WHERE id = :bookmarkId")
    suspend fun renameBookmark(bookmarkId: String, title: String)

    @Query("DELETE FROM bookmarks WHERE id = :bookmarkId")
    suspend fun deleteBookmark(bookmarkId: String)

    // Quotes & Notes
    @Query("SELECT * FROM quotes_notes WHERE book_id = :bookId ORDER BY start_body ASC, start_block ASC, start_offset ASC")
    fun observeQuotesForBook(bookId: String): Flow<List<QuoteNoteEntity>>

    @Query("SELECT * FROM quotes_notes ORDER BY created_at DESC")
    fun observeAllQuotes(): Flow<List<QuoteNoteEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertQuote(quote: QuoteNoteEntity)

    @Query("UPDATE quotes_notes SET note_text = :noteText, color_hex = :colorHex, updated_at = :updatedAt WHERE id = :quoteId")
    suspend fun updateQuoteNoteAndColor(quoteId: String, noteText: String?, colorHex: String, updatedAt: Long)

    @Query("DELETE FROM quotes_notes WHERE id = :quoteId")
    suspend fun deleteQuote(quoteId: String)

    // Shelves
    @Query("SELECT * FROM shelves ORDER BY sort_order ASC, created_at ASC")
    fun observeShelves(): Flow<List<ShelfEntity>>

    @Query("SELECT * FROM shelf_books")
    fun observeAllShelfBookRefs(): Flow<List<ShelfBookCrossRef>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertShelf(shelf: ShelfEntity)

    @Query("UPDATE shelves SET name = :newName WHERE id = :shelfId")
    suspend fun renameShelf(shelfId: String, newName: String)

    @Query("DELETE FROM shelves WHERE id = :shelfId")
    suspend fun deleteShelf(shelfId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addBookToShelf(ref: ShelfBookCrossRef)

    @Query("DELETE FROM shelf_books WHERE shelf_id = :shelfId AND book_id = :bookId")
    suspend fun removeBookFromShelf(shelfId: String, bookId: String)

    // Reading sessions
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReadingSession(session: ReadingSessionEntity)

    @Query("SELECT * FROM reading_sessions ORDER BY started_at DESC")
    fun observeReadingSessions(): Flow<List<ReadingSessionEntity>>

    // Watched folders
    @Query("SELECT * FROM watched_folders ORDER BY display_name ASC")
    fun observeWatchedFolders(): Flow<List<WatchedFolderEntity>>

    @Query("SELECT * FROM watched_folders")
    suspend fun getAllWatchedFolders(): List<WatchedFolderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWatchedFolder(folder: WatchedFolderEntity)

    @Query("DELETE FROM watched_folders WHERE id = :folderId")
    suspend fun deleteWatchedFolder(folderId: String)

    // Raw query for FTS5 books_fts lookup
    @RawQuery
    suspend fun queryBookIdsRaw(query: SupportSQLiteQuery): List<String>
}

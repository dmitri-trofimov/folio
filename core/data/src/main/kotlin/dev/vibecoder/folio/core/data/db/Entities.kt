package dev.vibecoder.folio.core.data.db

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Junction
import androidx.room.PrimaryKey
import androidx.room.Relation

@Entity(
    tableName = "series",
    indices = [Index(value = ["name"], unique = true)],
)
data class SeriesEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "name") val name: String,
)

@Entity(
    tableName = "books",
    foreignKeys = [
        ForeignKey(
            entity = SeriesEntity::class,
            parentColumns = ["id"],
            childColumns = ["series_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["sha256"], unique = true),
        Index(value = ["series_id"]),
        Index(value = ["last_read_at"]),
        Index(value = ["imported_at"]),
        Index(value = ["source_uri"]),
    ],
)
data class BookEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "sha256") val sha256: String,
    @ColumnInfo(name = "format") val format: String,
    @ColumnInfo(name = "title") val title: String,
    @ColumnInfo(name = "subtitle") val subtitle: String? = null,
    @ColumnInfo(name = "annotation") val annotation: String = "",
    @ColumnInfo(name = "lang") val lang: String = "en",
    @ColumnInfo(name = "publish_year") val publishYear: String? = null,
    @ColumnInfo(name = "publisher") val publisher: String? = null,
    @ColumnInfo(name = "city") val city: String? = null,
    @ColumnInfo(name = "translators_csv") val translatorsCsv: String = "",
    @ColumnInfo(name = "isbn") val isbn: String? = null,
    @ColumnInfo(name = "series_id") val seriesId: String? = null,
    @ColumnInfo(name = "series_name") val seriesName: String? = null,
    @ColumnInfo(name = "series_number") val seriesNumber: Int? = null,
    @ColumnInfo(name = "genres_csv") val genresCsv: String = "",
    @ColumnInfo(name = "keywords_csv") val keywordsCsv: String = "",
    @ColumnInfo(name = "file_path") val filePath: String,
    @ColumnInfo(name = "original_file_name") val originalFileName: String = "",
    @ColumnInfo(name = "file_size_bytes") val fileSizeBytes: Long = 0L,
    @ColumnInfo(name = "cover_path") val coverPath: String? = null,
    @ColumnInfo(name = "total_chars") val totalChars: Int = 0,
    @ColumnInfo(name = "estimated_pages") val estimatedPages: Int = 1,
    @ColumnInfo(name = "is_postponed") val isPostponed: Boolean = false,
    @ColumnInfo(name = "is_archived") val isArchived: Boolean = false,
    @ColumnInfo(name = "is_finished") val isFinished: Boolean = false,
    @ColumnInfo(name = "imported_at") val importedAt: Long = 0L,
    @ColumnInfo(name = "last_read_at") val lastReadAt: Long = 0L,
    @ColumnInfo(name = "source_uri") val sourceUri: String? = null,
    @ColumnInfo(name = "source_last_modified") val sourceLastModified: Long = 0L,
    @ColumnInfo(name = "source_size") val sourceSize: Long = 0L,
    @ColumnInfo(name = "content_revision") val contentRevision: Int = 1,
)

@Entity(
    tableName = "authors",
    indices = [Index(value = ["full_name"], unique = true)],
)
data class AuthorEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "full_name") val fullName: String,
    @ColumnInfo(name = "sort_key") val sortKey: String,
)

@Entity(
    tableName = "book_authors",
    primaryKeys = ["book_id", "author_id"],
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["book_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = AuthorEntity::class,
            parentColumns = ["id"],
            childColumns = ["author_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["author_id"])],
)
data class BookAuthorCrossRef(
    @ColumnInfo(name = "book_id") val bookId: String,
    @ColumnInfo(name = "author_id") val authorId: String,
    @ColumnInfo(name = "author_order") val authorOrder: Int = 0,
)

@Entity(
    tableName = "reading_positions",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["book_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class ReadingPositionEntity(
    @PrimaryKey @ColumnInfo(name = "book_id") val bookId: String,
    @ColumnInfo(name = "body_index") val bodyIndex: Int = 0,
    @ColumnInfo(name = "block_index") val blockIndex: Int = 0,
    @ColumnInfo(name = "char_offset") val charOffset: Int = 0,
    @ColumnInfo(name = "progress_ratio") val progressRatio: Float = 0f,
    @ColumnInfo(name = "current_page") val currentPage: Int = 1,
    @ColumnInfo(name = "total_pages") val totalPages: Int = 1,
    @ColumnInfo(name = "chapter_title") val chapterTitle: String? = null,
    @ColumnInfo(name = "updated_at") val updatedAt: Long = 0L,
)

@Entity(
    tableName = "bookmarks",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["book_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["book_id"])],
)
data class BookmarkEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "book_id") val bookId: String,
    @ColumnInfo(name = "title") val title: String,
    @ColumnInfo(name = "chapter_title") val chapterTitle: String? = null,
    @ColumnInfo(name = "snippet") val snippet: String = "",
    @ColumnInfo(name = "body_index") val bodyIndex: Int = 0,
    @ColumnInfo(name = "block_index") val blockIndex: Int = 0,
    @ColumnInfo(name = "char_offset") val charOffset: Int = 0,
    @ColumnInfo(name = "progress_ratio") val progressRatio: Float = 0f,
    @ColumnInfo(name = "created_at") val createdAt: Long = 0L,
)

@Entity(
    tableName = "quotes_notes",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["book_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["book_id"])],
)
data class QuoteNoteEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "book_id") val bookId: String,
    @ColumnInfo(name = "chapter_title") val chapterTitle: String? = null,
    @ColumnInfo(name = "selected_text") val selectedText: String,
    @ColumnInfo(name = "note_text") val noteText: String? = null,
    @ColumnInfo(name = "color_hex") val colorHex: String = "#EECC04",
    @ColumnInfo(name = "start_body") val startBody: Int = 0,
    @ColumnInfo(name = "start_block") val startBlock: Int = 0,
    @ColumnInfo(name = "start_offset") val startOffset: Int = 0,
    @ColumnInfo(name = "end_body") val endBody: Int = 0,
    @ColumnInfo(name = "end_block") val endBlock: Int = 0,
    @ColumnInfo(name = "end_offset") val endOffset: Int = 0,
    @ColumnInfo(name = "progress_ratio") val progressRatio: Float = 0f,
    @ColumnInfo(name = "created_at") val createdAt: Long = 0L,
    @ColumnInfo(name = "updated_at") val updatedAt: Long = 0L,
)

@Entity(
    tableName = "shelves",
    indices = [Index(value = ["name"], unique = true)],
)
data class ShelfEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0,
    @ColumnInfo(name = "created_at") val createdAt: Long = 0L,
)

@Entity(
    tableName = "shelf_books",
    primaryKeys = ["shelf_id", "book_id"],
    foreignKeys = [
        ForeignKey(
            entity = ShelfEntity::class,
            parentColumns = ["id"],
            childColumns = ["shelf_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["book_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["book_id"])],
)
data class ShelfBookCrossRef(
    @ColumnInfo(name = "shelf_id") val shelfId: String,
    @ColumnInfo(name = "book_id") val bookId: String,
    @ColumnInfo(name = "added_at") val addedAt: Long = 0L,
)

@Entity(
    tableName = "reading_sessions",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["book_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["book_id"]), Index(value = ["date_local"])],
)
data class ReadingSessionEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "book_id") val bookId: String,
    @ColumnInfo(name = "started_at") val startedAt: Long,
    @ColumnInfo(name = "duration_seconds") val durationSeconds: Long,
    @ColumnInfo(name = "chars_read") val charsRead: Int,
    @ColumnInfo(name = "date_local") val dateLocal: String,
)

@Entity(
    tableName = "watched_folders",
    indices = [Index(value = ["tree_uri"], unique = true)],
)
data class WatchedFolderEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "tree_uri") val treeUri: String,
    @ColumnInfo(name = "display_name") val displayName: String,
    @ColumnInfo(name = "last_scanned_at") val lastScannedAt: Long = 0L,
    @ColumnInfo(name = "book_count") val bookCount: Int = 0,
)

data class BookWithRelations(
    @Embedded val book: BookEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "id",
        associateBy = Junction(
            value = BookAuthorCrossRef::class,
            parentColumn = "book_id",
            entityColumn = "author_id",
        ),
    )
    val authors: List<AuthorEntity>,
    @Relation(
        parentColumn = "id",
        entityColumn = "book_id",
    )
    val position: ReadingPositionEntity?,
    @Relation(
        parentColumn = "id",
        entityColumn = "book_id",
    )
    val bookmarks: List<BookmarkEntity>,
    @Relation(
        parentColumn = "id",
        entityColumn = "book_id",
    )
    val quotes: List<QuoteNoteEntity>,
)

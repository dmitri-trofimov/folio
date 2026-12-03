package dev.vibecoder.folio.core.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        SeriesEntity::class,
        BookEntity::class,
        AuthorEntity::class,
        BookAuthorCrossRef::class,
        ReadingPositionEntity::class,
        BookmarkEntity::class,
        QuoteNoteEntity::class,
        ShelfEntity::class,
        ShelfBookCrossRef::class,
        ReadingSessionEntity::class,
        WatchedFolderEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class FolioDatabase : RoomDatabase() {
    abstract fun folioDao(): FolioDao

    fun upsertFtsEntry(
        bookId: String,
        title: String,
        authors: String,
        series: String,
        annotation: String,
        genres: String,
    ) {
        runCatching {
            val db = openHelper.writableDatabase
            ensureFtsTable(db)
            db.execSQL("DELETE FROM books_fts WHERE book_id = ?", arrayOf<Any>(bookId))
            db.execSQL(
                "INSERT INTO books_fts(book_id, title, authors, series, annotation, genres) VALUES (?, ?, ?, ?, ?, ?)",
                arrayOf<Any>(bookId, title, authors, series, annotation, genres),
            )
        }
    }

    fun deleteFtsEntry(bookId: String) {
        runCatching {
            val db = openHelper.writableDatabase
            ensureFtsTable(db)
            db.execSQL("DELETE FROM books_fts WHERE book_id = ?", arrayOf<Any>(bookId))
        }
    }

    suspend fun searchBookIdsFts(rawQuery: String): List<String> {
        val tokens = rawQuery
            .trim()
            .split(Regex("\\s+"))
            .map { it.replace(Regex("[^\\p{L}\\p{N}]"), "").trim() }
            .filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return emptyList()

        val ftsMatch = tokens.joinToString(" ") { "$it*" }
        return try {
            ensureFtsTable(openHelper.writableDatabase)
            folioDao().queryBookIdsRaw(
                SimpleSQLiteQuery(
                    "SELECT book_id FROM books_fts WHERE books_fts MATCH ? LIMIT 100",
                    arrayOf<Any>(ftsMatch),
                ),
            )
        } catch (_: Throwable) {
            val likePattern = "%${tokens.first()}%"
            folioDao().queryBookIdsRaw(
                SimpleSQLiteQuery(
                    "SELECT id FROM books WHERE title LIKE ? OR annotation LIKE ? OR series_name LIKE ? LIMIT 100",
                    arrayOf<Any>(likePattern, likePattern, likePattern),
                ),
            )
        }
    }

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE books ADD COLUMN source_uri TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE books ADD COLUMN source_last_modified INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE books ADD COLUMN source_size INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE books ADD COLUMN content_revision INTEGER NOT NULL DEFAULT 1")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_books_source_uri ON books(source_uri)")
            }
        }

        private fun ensureFtsTable(db: SupportSQLiteDatabase) {
            try {
                db.execSQL(
                    """
                    CREATE VIRTUAL TABLE IF NOT EXISTS books_fts USING fts5(
                        book_id UNINDEXED,
                        title,
                        authors,
                        series,
                        annotation,
                        genres,
                        tokenize = 'unicode61'
                    )
                    """.trimIndent(),
                )
            } catch (_: Throwable) {
                db.execSQL(
                    """
                    CREATE VIRTUAL TABLE IF NOT EXISTS books_fts USING fts4(
                        book_id,
                        title,
                        authors,
                        series,
                        annotation,
                        genres,
                        notindexed=book_id,
                        tokenize=unicode61
                    )
                    """.trimIndent(),
                )
            }
        }

        fun build(context: Context): FolioDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                FolioDatabase::class.java,
                "folio_library.db",
            )
                .addCallback(
                    object : Callback() {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            super.onCreate(db)
                            ensureFtsTable(db)
                        }

                        override fun onOpen(db: SupportSQLiteDatabase) {
                            super.onOpen(db)
                            ensureFtsTable(db)
                        }
                    },
                )
                .addMigrations(MIGRATION_1_2)
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
        }
    }
}

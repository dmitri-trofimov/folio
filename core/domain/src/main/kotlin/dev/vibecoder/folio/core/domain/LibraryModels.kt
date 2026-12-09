package dev.vibecoder.folio.core.domain

import kotlinx.serialization.Serializable

@Serializable
data class LibraryBook(
    val id: String,
    val sha256: String,
    val format: BookFormat,
    val title: String,
    val subtitle: String? = null,
    val authors: List<String> = emptyList(),
    val translators: List<String> = emptyList(),
    val annotation: String = "",
    val lang: String = "en",
    val publishYear: String? = null,
    val publisher: String? = null,
    val city: String? = null,
    val isbn: String? = null,
    val seriesId: String? = null,
    val seriesName: String? = null,
    val seriesNumber: Int? = null,
    val genres: List<String> = emptyList(),
    val keywords: List<String> = emptyList(),
    val filePath: String,
    val originalFileName: String = "",
    val fileSizeBytes: Long = 0L,
    val coverPath: String? = null,
    val totalChars: Int = 0,
    val estimatedPages: Int = 1,
    val isPostponed: Boolean = false,
    val isArchived: Boolean = false,
    val isFinished: Boolean = false,
    val importedAt: Long = 0L,
    val lastReadAt: Long = 0L,
    val progressRatio: Float = 0f,
    val currentPage: Int = 1,
    val totalPages: Int = 1,
    val currentChapterTitle: String? = null,
    val bookmarkCount: Int = 0,
    val quoteCount: Int = 0,
    val sourceUri: String? = null,
    val contentRevision: Int = 1,
) {
    val displayAuthors: String
        get() = authors.joinToString(", ")

    val hasStartedReading: Boolean
        get() = lastReadAt > 0L || progressRatio > 0f

    val progressPercent: Int
        get() = when {
            isFinished -> 100
            hasStartedReading -> kotlin.math.round(progressRatio * 100f).toInt().coerceIn(1, 99)
            else -> 0
        }
}

@Serializable
data class ReadingPosition(
    val bookId: String,
    val locator: BookLocator = BookLocator(),
    val progressRatio: Float = 0f,
    val currentPage: Int = 1,
    val totalPages: Int = 1,
    val chapterTitle: String? = null,
    val updatedAt: Long = 0L,
)

@Serializable
data class BookmarkItem(
    val id: String,
    val bookId: String,
    val title: String,
    val chapterTitle: String? = null,
    val snippet: String = "",
    val locator: BookLocator,
    val progressRatio: Float = 0f,
    val createdAt: Long = 0L,
)

@Serializable
data class QuoteNoteItem(
    val id: String,
    val bookId: String,
    val bookTitle: String = "",
    val bookAuthor: String = "",
    val chapterTitle: String? = null,
    val selectedText: String,
    val noteText: String? = null,
    val colorHex: Long = 0xFFEECC04L,
    val startLocator: BookLocator,
    val endLocator: BookLocator,
    val progressRatio: Float = 0f,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
)

@Serializable
data class ShelfItem(
    val id: String,
    val name: String,
    val sortOrder: Int = 0,
    val bookCount: Int = 0,
    val createdAt: Long = 0L,
)

@Serializable
data class SeriesSummary(
    val id: String,
    val name: String,
    val bookCount: Int,
    val sampleCoverPath: String? = null,
)

@Serializable
data class AuthorSummary(
    val id: String,
    val fullName: String,
    val sortKey: String,
    val bookCount: Int,
)

@Serializable
data class ReadingSessionItem(
    val id: String,
    val bookId: String,
    val startedAt: Long,
    val durationSeconds: Long,
    val charsRead: Int,
    val dateLocal: String,
)

@Serializable
data class WatchedFolderItem(
    val id: String,
    val treeUri: String,
    val displayName: String,
    val lastScannedAt: Long = 0L,
    val bookCount: Int = 0,
)

enum class SortOption {
    RECENTLY_READ,
    RECENTLY_ADDED,
    TITLE_ASC,
    AUTHOR_ASC,
    SERIES_ORDER,
    PUBLISH_YEAR_DESC,
}

enum class BookFormatFilter {
    ALL,
    FB2,
    FB3,
    EPUB,
}

enum class ReadingProgressFilter {
    ALL,
    NOT_STARTED,
    IN_PROGRESS,
    FINISHED,
}

data class FilterState(
    val format: BookFormatFilter = BookFormatFilter.ALL,
    val progress: ReadingProgressFilter = ReadingProgressFilter.ALL,
    val language: String? = null,
    val genre: String? = null,
) {
    val isActive: Boolean
        get() = format != BookFormatFilter.ALL ||
            progress != ReadingProgressFilter.ALL ||
            language != null ||
            genre != null
}

sealed interface ImportOutcome {
    data class Imported(
        val bookId: String,
        val title: String,
        val alreadyExisted: Boolean = false,
        val updatedInPlace: Boolean = false,
    ) : ImportOutcome
    data class Failed(val fileName: String, val reason: String) : ImportOutcome
}

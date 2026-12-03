package dev.vibecoder.folio.ui.navigation

enum class RootTab {
    MY_BOOKS,
    SEARCH,
    READER,
    PROFILE,
}

enum class SectionKind {
    ALL_BOOKS,
    READING_NOW,
    POSTPONED,
    FINISHED,
    ARCHIVE,
    CUSTOM_SHELF,
    SERIES_BOOKS,
    AUTHOR_BOOKS,
    GENRE_BOOKS,
}

enum class ReaderListsTab {
    TOC,
    BOOKMARKS,
    QUOTES,
}

sealed interface FolioScreen {
    data object HomeTabs : FolioScreen

    data class SectionList(
        val kind: SectionKind,
        val targetId: String? = null,
        val customTitle: String? = null,
    ) : FolioScreen

    data object SeriesDirectory : FolioScreen
    data object AuthorsDirectory : FolioScreen
    data object AllQuotesHub : FolioScreen

    data class BookCard(val bookId: String) : FolioScreen

    data class Reader(
        val bookId: String,
        val initialListsTab: ReaderListsTab? = null,
    ) : FolioScreen
}

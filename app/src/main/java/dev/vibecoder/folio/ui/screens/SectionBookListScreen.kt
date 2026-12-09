package dev.vibecoder.folio.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.Subject
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PersonOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.vibecoder.folio.R
import dev.vibecoder.folio.core.data.repo.FolioRepository
import dev.vibecoder.folio.core.domain.AuthorSummary
import dev.vibecoder.folio.core.domain.BookFormat
import dev.vibecoder.folio.core.domain.BookFormatFilter
import dev.vibecoder.folio.core.domain.Fb2GenreDictionary
import dev.vibecoder.folio.core.domain.FilterState
import dev.vibecoder.folio.core.domain.LibraryBook
import dev.vibecoder.folio.core.domain.ReadingProgressFilter
import dev.vibecoder.folio.core.domain.SeriesSummary
import dev.vibecoder.folio.core.domain.SortOption
import dev.vibecoder.folio.ui.components.BookCoverImage
import dev.vibecoder.folio.ui.components.FolioModalBottomSheet
import dev.vibecoder.folio.ui.theme.FolioAppTheme
import dev.vibecoder.folio.ui.theme.FolioTheme

@Composable
fun SectionBookListScreen(
    title: String,
    sourceBooks: List<LibraryBook>,
    onBack: () -> Unit,
    onOpenBookCard: (LibraryBook) -> Unit,
    onReadBook: (LibraryBook) -> Unit,
    onOpenBookOptions: (LibraryBook) -> Unit,
    onImportBooks: () -> Unit,
    modifier: Modifier = Modifier,
    defaultSort: SortOption = SortOption.RECENTLY_READ,
) {
    val colors = FolioTheme.colors
    var gridMode by rememberSaveable { mutableStateOf(false) }
    var sortOption by rememberSaveable { mutableStateOf(defaultSort) }
    var filterState by remember { mutableStateOf(FilterState()) }
    var showSortSheet by remember { mutableStateOf(false) }
    var showFilterSheet by remember { mutableStateOf(false) }

    val displayedBooks = remember(sourceBooks, filterState, sortOption) {
        FolioRepository.filterAndSort(sourceBooks, filterState, sortOption)
    }

    val availableLangs = remember(sourceBooks) {
        sourceBooks.map { it.lang.lowercase() }.filter { it.isNotBlank() }.distinct().sorted()
    }
    val availableGenres = remember(sourceBooks) {
        sourceBooks.flatMap { it.genres }.filter { it.isNotBlank() }.distinct().sorted()
    }

    if (showSortSheet) {
        SortOptionsBottomSheet(
            selected = sortOption,
            onSelect = {
                sortOption = it
                showSortSheet = false
            },
            onDismiss = { showSortSheet = false },
        )
    }

    if (showFilterSheet) {
        FilterOptionsBottomSheet(
            current = filterState,
            availableLanguages = availableLangs,
            availableGenres = availableGenres,
            onApply = {
                filterState = it
                showFilterSheet = false
            },
            onReset = {
                filterState = FilterState()
                showFilterSheet = false
            },
            onDismiss = { showFilterSheet = false },
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.backgroundPrimary)
            .statusBarsPadding(),
    ) {
        // Top App Bar
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 4.dp),
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    tint = colors.contentPrimary,
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = colors.contentPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { gridMode = !gridMode }, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = if (gridMode) Icons.AutoMirrored.Filled.ViewList else Icons.Filled.GridView,
                    contentDescription = stringResource(R.string.cd_toggle_view),
                    tint = colors.contentPrimary,
                )
            }
            IconButton(onClick = { showSortSheet = true }, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Sort,
                    contentDescription = stringResource(R.string.cd_sort),
                    tint = colors.contentPrimary,
                )
            }
            Box {
                IconButton(onClick = { showFilterSheet = true }, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = Icons.Filled.FilterList,
                        contentDescription = stringResource(R.string.cd_filter),
                        tint = if (filterState.isActive) colors.brandAccent else colors.contentPrimary,
                    )
                }
                if (filterState.isActive) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 10.dp, end = 10.dp)
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(colors.brandAccent),
                    )
                }
            }
        }

        HorizontalDivider(color = colors.borderOutline)

        Box(modifier = Modifier.weight(1f)) {
            if (displayedBooks.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                ) {
                    Text(
                        text = stringResource(R.string.empty_section_books),
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.contentSecondary,
                    )
                }
            } else if (gridMode) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(displayedBooks, key = { it.id }) { book ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenBookCard(book) },
                        ) {
                            BookCoverImage(
                                coverPath = book.coverPath,
                                title = book.title,
                                author = book.displayAuthors,
                                cornerRadius = 8.dp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(152.dp),
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = book.title,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.contentPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = book.displayAuthors,
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.contentSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(top = 8.dp, bottom = 84.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(displayedBooks, key = { it.id }) { book ->
                        LitResBookListItem(
                            book = book,
                            onOpenCard = { onOpenBookCard(book) },
                            onRead = { onReadBook(book) },
                            onOptions = { onOpenBookOptions(book) },
                        )
                    }
                }
            }

            // Pinned bottom royal-indigo "Add Books" ("Добавить книги" / "Загрузить") CTA
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .height(52.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.actionPrimary)
                    .clickable(onClick = onImportBooks),
            ) {
                Text(
                    text = stringResource(R.string.add_books_cta),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                )
            }
        }
    }
}

@Composable
fun LitResBookListItem(
    book: LibraryBook,
    onOpenCard: () -> Unit,
    onRead: () -> Unit,
    onOptions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = FolioTheme.colors
    Row(
        verticalAlignment = Alignment.Top,
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenCard)
            .padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
    ) {
        BookCoverImage(
            coverPath = book.coverPath,
            title = book.title,
            author = book.displayAuthors,
            cornerRadius = 8.dp,
            modifier = Modifier.size(width = 88.dp, height = 132.dp),
        )

        Spacer(Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = book.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = colors.contentPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = book.displayAuthors.ifBlank { stringResource(R.string.unknown_author) },
                style = MaterialTheme.typography.bodyMedium,
                color = colors.contentSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            Spacer(Modifier.height(6.dp))

            // Format & metadata chips row (matches ref_02_imported_list.png lavender pill)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.chipSubtle)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Subject,
                        contentDescription = null,
                        tint = colors.contentSecondary,
                        modifier = Modifier.size(13.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = book.format.name,
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.contentSecondary,
                    )
                }

                book.seriesNumber?.let { seqNum ->
                    Text(
                        text = stringResource(R.string.series_tag_number, seqNum),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.actionPrimary,
                    )
                }

                if (book.fileSizeBytes > 0L) {
                    val sizeText = if (book.fileSizeBytes >= 1_048_576L) {
                        stringResource(R.string.file_size_mb, book.fileSizeBytes / 1_048_576f)
                    } else {
                        stringResource(R.string.file_size_kb, (book.fileSizeBytes / 1024L).coerceAtLeast(1L).toInt())
                    }
                    Text(
                        text = sizeText,
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.contentTertiary,
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            Text(
                text = if (book.isFinished) {
                    stringResource(R.string.status_finished)
                } else {
                    stringResource(R.string.progress_read_percent, book.progressPercent)
                },
                style = MaterialTheme.typography.bodySmall,
                color = colors.contentSecondary,
            )
            Spacer(Modifier.height(4.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(colors.progressTrack),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(if (book.hasStartedReading || book.isFinished) book.progressRatio.coerceIn(0.02f, 1f) else 0f)
                        .fillMaxHeight()
                        .background(colors.contentPrimary),
                )
            }

            Spacer(Modifier.height(10.dp))

            // Primary row CTA ("Читать" / "Read") with 48dp touch height
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier
                    .height(48.dp)
                    .clickable(onClick = onRead),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .height(38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.actionSecondaryFill)
                        .padding(horizontal = 24.dp),
                ) {
                    Text(
                        text = stringResource(R.string.action_read),
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.actionPrimary,
                    )
                }
            }
        }

        IconButton(
            onClick = onOptions,
            modifier = Modifier.size(48.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.MoreHoriz,
                contentDescription = stringResource(R.string.cd_more_options),
                tint = colors.contentSecondary,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SortOptionsBottomSheet(
    selected: SortOption,
    onSelect: (SortOption) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = FolioTheme.colors
    val options = listOf(
        SortOption.RECENTLY_READ to R.string.sort_recently_read,
        SortOption.RECENTLY_ADDED to R.string.sort_recently_added,
        SortOption.TITLE_ASC to R.string.sort_title_asc,
        SortOption.AUTHOR_ASC to R.string.sort_author_asc,
        SortOption.SERIES_ORDER to R.string.sort_series_order,
        SortOption.PUBLISH_YEAR_DESC to R.string.sort_year_desc,
    )

    FolioModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.backgroundSurface,
        isDarkSurface = colors.isDark,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
        ) {
            Text(
                text = stringResource(R.string.sort_sheet_title),
                style = MaterialTheme.typography.titleLarge,
                color = colors.contentPrimary,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
            )
            options.forEach { (opt, labelRes) ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .clickable { onSelect(opt) }
                        .padding(horizontal = 16.dp),
                ) {
                    RadioButton(
                        selected = opt == selected,
                        onClick = { onSelect(opt) },
                        colors = RadioButtonDefaults.colors(selectedColor = colors.brandAccent),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(labelRes),
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.contentPrimary,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun FilterOptionsBottomSheet(
    current: FilterState,
    availableLanguages: List<String>,
    availableGenres: List<String>,
    onApply: (FilterState) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = FolioTheme.colors
    val isRu = LocalConfiguration.current.locales[0]?.language?.startsWith("ru", true) == true
    var draft by remember(current) { mutableStateOf(current) }

    FolioModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.backgroundSurface,
        isDarkSurface = colors.isDark,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.filter_sheet_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.contentPrimary,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onReset) {
                    Text(text = stringResource(R.string.action_reset), color = colors.brandAccent)
                }
            }

            Text(text = stringResource(R.string.filter_format_label), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    BookFormatFilter.ALL to stringResource(R.string.filter_all),
                    BookFormatFilter.FB2 to "FB2",
                    BookFormatFilter.FB3 to "FB3",
                    BookFormatFilter.EPUB to "EPUB",
                ).forEach { (fmt, label) ->
                    FilterChip(
                        selected = draft.format == fmt,
                        onClick = { draft = draft.copy(format = fmt) },
                        label = { Text(text = label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = colors.actionSecondaryFill,
                            selectedLabelColor = colors.actionPrimary,
                        ),
                    )
                }
            }

            Text(text = stringResource(R.string.filter_progress_label), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    ReadingProgressFilter.ALL to R.string.filter_all,
                    ReadingProgressFilter.NOT_STARTED to R.string.filter_not_started,
                    ReadingProgressFilter.IN_PROGRESS to R.string.filter_in_progress,
                    ReadingProgressFilter.FINISHED to R.string.filter_finished,
                ).forEach { (prog, resId) ->
                    FilterChip(
                        selected = draft.progress == prog,
                        onClick = { draft = draft.copy(progress = prog) },
                        label = { Text(text = stringResource(resId)) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = colors.actionSecondaryFill,
                            selectedLabelColor = colors.actionPrimary,
                        ),
                    )
                }
            }

            if (availableLanguages.isNotEmpty()) {
                Text(text = stringResource(R.string.filter_language_label), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    availableLanguages.forEach { lang ->
                        FilterChip(
                            selected = draft.language == lang,
                            onClick = { draft = draft.copy(language = if (draft.language == lang) null else lang) },
                            label = { Text(text = lang.uppercase()) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colors.actionSecondaryFill,
                                selectedLabelColor = colors.actionPrimary,
                            ),
                        )
                    }
                }
            }

            if (availableGenres.isNotEmpty()) {
                Text(text = stringResource(R.string.filter_genre_label), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    availableGenres.take(10).forEach { genre ->
                        FilterChip(
                            selected = draft.genre == genre,
                            onClick = { draft = draft.copy(genre = if (draft.genre == genre) null else genre) },
                            label = { Text(text = Fb2GenreDictionary.displayLabel(genre, isRu)) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colors.actionSecondaryFill,
                                selectedLabelColor = colors.actionPrimary,
                            ),
                        )
                    }
                }
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.actionPrimary)
                    .clickable { onApply(draft) },
            ) {
                Text(
                    text = stringResource(R.string.action_apply),
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                )
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
fun SeriesDirectoryScreen(
    series: List<SeriesSummary>,
    onBack: () -> Unit,
    onSelectSeries: (SeriesSummary) -> Unit,
) {
    val colors = FolioTheme.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.backgroundPrimary)
            .statusBarsPadding(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 4.dp),
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
            }
            Text(
                text = stringResource(R.string.shelf_series),
                style = MaterialTheme.typography.titleLarge,
                color = colors.contentPrimary,
            )
        }
        HorizontalDivider(color = colors.borderOutline)
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(series, key = { it.name }) { item ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectSeries(item) }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    BookCoverImage(
                        coverPath = item.sampleCoverPath,
                        title = item.name,
                        author = "",
                        cornerRadius = 6.dp,
                        compact = true,
                        modifier = Modifier.size(width = 40.dp, height = 56.dp),
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.contentPrimary,
                        )
                        Text(
                            text = pluralStringResource(R.plurals.books_count, item.bookCount, item.bookCount),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.contentSecondary,
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = colors.contentSecondary,
                    )
                }
                HorizontalDivider(color = colors.borderOutline)
            }
        }
    }
}

@Composable
fun AuthorsDirectoryScreen(
    authors: List<AuthorSummary>,
    onBack: () -> Unit,
    onSelectAuthor: (AuthorSummary) -> Unit,
) {
    val colors = FolioTheme.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.backgroundPrimary)
            .statusBarsPadding(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 4.dp),
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
            }
            Text(
                text = stringResource(R.string.shelf_authors),
                style = MaterialTheme.typography.titleLarge,
                color = colors.contentPrimary,
            )
        }
        HorizontalDivider(color = colors.borderOutline)
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(authors, key = { it.id }) { author ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(60.dp)
                        .clickable { onSelectAuthor(author) }
                        .padding(horizontal = 16.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(colors.surfaceMutedCircle),
                    ) {
                        Icon(Icons.Filled.PersonOutline, contentDescription = null, tint = colors.contentPrimary)
                    }
                    Spacer(Modifier.width(14.dp))
                    Text(
                        text = author.fullName,
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.contentPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = author.bookCount.toString(),
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.actionPrimary,
                    )
                }
                HorizontalDivider(color = colors.borderOutline)
            }
        }
    }
}

@Preview(name = "SectionList RU", showBackground = true, widthDp = 390, heightDp = 844, locale = "ru")
@Preview(name = "SectionList EN", showBackground = true, widthDp = 390, heightDp = 844, locale = "en")
@Composable
private fun SectionBookListScreenPreview() {
    FolioAppTheme {
        SectionBookListScreen(
            title = "All Books",
            sourceBooks = listOf(
                LibraryBook(
                    id = "1",
                    sha256 = "h1",
                    format = BookFormat.FB2,
                    title = "Инженерия в эпоху агентов: Полное руководство",
                    authors = listOf("Дмитрий Трофимов"),
                    seriesName = "Библиотека Фолио",
                    seriesNumber = 1,
                    fileSizeBytes = 1_450_000L,
                    filePath = "/tmp/1.fb2",
                    progressRatio = 0.03f,
                ),
            ),
            onBack = {},
            onOpenBookCard = {},
            onReadBook = {},
            onOpenBookOptions = {},
            onImportBooks = {},
        )
    }
}

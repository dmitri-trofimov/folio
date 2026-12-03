package dev.vibecoder.folio.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FontDownload
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.vibecoder.folio.R
import dev.vibecoder.folio.core.domain.AppLanguage
import dev.vibecoder.folio.core.domain.AppThemeMode
import dev.vibecoder.folio.core.domain.BookLocator
import dev.vibecoder.folio.core.domain.Fb2GenreDictionary
import dev.vibecoder.folio.core.domain.LibraryBook
import dev.vibecoder.folio.core.domain.QuoteNoteItem
import dev.vibecoder.folio.core.domain.ReadingGoalConfig
import dev.vibecoder.folio.core.domain.WatchedFolderItem
import dev.vibecoder.folio.ui.theme.FolioAppTheme
import dev.vibecoder.folio.ui.theme.FolioTheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    query: String,
    onQueryChange: (String) -> Unit,
    matchedBooks: List<LibraryBook>,
    matchedQuotes: List<QuoteNoteItem>,
    allGenres: List<String>,
    onOpenBookCard: (LibraryBook) -> Unit,
    onReadBook: (LibraryBook) -> Unit,
    onOpenBookOptions: (LibraryBook) -> Unit,
    onOpenQuoteInReader: (QuoteNoteItem) -> Unit,
    onSelectGenre: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = FolioTheme.colors
    val isRu = LocalConfiguration.current.locales[0]?.language?.startsWith("ru", true) == true
    var activeSegment by rememberSaveable { mutableIntStateOf(0) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.backgroundPrimary)
            .statusBarsPadding(),
    ) {
        Text(
            text = stringResource(R.string.search_title),
            style = MaterialTheme.typography.headlineLarge,
            color = colors.contentPrimary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )

        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = {
                Text(
                    text = stringResource(R.string.search_placeholder),
                    color = colors.contentTertiary,
                )
            },
            leadingIcon = {
                Icon(Icons.Filled.Search, contentDescription = null, tint = colors.contentSecondary)
            },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Filled.Clear, contentDescription = stringResource(R.string.action_close))
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = colors.actionPrimary,
                unfocusedBorderColor = colors.borderOutline,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        )

        Spacer(Modifier.height(12.dp))

        if (query.isBlank()) {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                item {
                    Text(
                        text = stringResource(R.string.search_empty_prompt),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.contentSecondary,
                    )
                }
                if (allGenres.isNotEmpty()) {
                    item {
                        Text(
                            text = stringResource(R.string.search_browse_genres),
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.contentPrimary,
                        )
                    }
                    item {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            allGenres.forEach { g ->
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .heightIn(min = 42.dp)
                                        .clip(RoundedCornerShape(21.dp))
                                        .background(colors.chipSubtle)
                                        .clickable { onSelectGenre(g) }
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                ) {
                                    Text(
                                        text = Fb2GenreDictionary.displayLabel(g, isRu),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = colors.actionPrimary,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // Segmented tabs: Books (N) | Quotes (M)
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(horizontal = 16.dp),
            ) {
                FilterChip(
                    selected = activeSegment == 0,
                    onClick = { activeSegment = 0 },
                    label = { Text(text = stringResource(R.string.search_tab_books, matchedBooks.size)) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = colors.actionSecondaryFill,
                        selectedLabelColor = colors.actionPrimary,
                    ),
                )
                FilterChip(
                    selected = activeSegment == 1,
                    onClick = { activeSegment = 1 },
                    label = { Text(text = stringResource(R.string.search_tab_quotes, matchedQuotes.size)) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = colors.actionSecondaryFill,
                        selectedLabelColor = colors.actionPrimary,
                    ),
                )
            }

            if (activeSegment == 0) {
                if (matchedBooks.isEmpty()) {
                    EmptySearchMessage(query)
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(bottom = 24.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(matchedBooks, key = { it.id }) { book ->
                            LitResBookListItem(
                                book = book,
                                onOpenCard = { onOpenBookCard(book) },
                                onRead = { onReadBook(book) },
                                onOptions = { onOpenBookOptions(book) },
                            )
                        }
                    }
                }
            } else {
                if (matchedQuotes.isEmpty()) {
                    EmptySearchMessage(query)
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(matchedQuotes, key = { it.id }) { quote ->
                            QuoteCardItem(
                                quote = quote,
                                onClick = { onOpenQuoteInReader(quote) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptySearchMessage(query: String) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
    ) {
        Text(
            text = stringResource(R.string.search_no_results, query),
            style = MaterialTheme.typography.bodyLarge,
            color = FolioTheme.colors.contentSecondary,
        )
    }
}

@Composable
fun QuoteCardItem(
    quote: QuoteNoteItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = FolioTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .border(1.dp, colors.borderOutline, RoundedCornerShape(14.dp))
            .background(colors.backgroundSurface)
            .clickable(onClick = onClick)
            .padding(14.dp),
    ) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(52.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color(quote.colorHex)),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            if (quote.bookTitle.isNotBlank()) {
                Text(
                    text = quote.bookTitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.actionPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
            }
            Text(
                text = quote.selectedText,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.contentPrimary,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
            if (!quote.noteText.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = quote.noteText!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.contentSecondary,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(
    totalBooksCount: Int,
    finishedBooksCount: Int,
    totalQuotesCount: Int,
    readingGoal: ReadingGoalConfig,
    finishedThisYear: Int,
    todayMinutes: Int,
    watchedFolders: List<WatchedFolderItem>,
    currentLanguage: AppLanguage,
    currentThemeMode: AppThemeMode,
    onOpenGoalSheet: () -> Unit,
    onOpenAllQuotes: () -> Unit,
    onExportAllQuotes: () -> Unit,
    onAddWatchedFolder: () -> Unit,
    onRescanFolders: () -> Unit,
    onRemoveFolder: (String) -> Unit,
    onImportBooks: () -> Unit,
    onImportCustomFont: () -> Unit,
    onSelectLanguage: (AppLanguage) -> Unit,
    onSelectThemeMode: (AppThemeMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = FolioTheme.colors

    LazyColumn(
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier
            .fillMaxSize()
            .background(colors.backgroundPrimary)
            .statusBarsPadding(),
    ) {
        item {
            Text(
                text = stringResource(R.string.profile_title),
                style = MaterialTheme.typography.headlineLarge,
                color = colors.contentPrimary,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
            )
        }

        // Stats + Goal Hero Card
        item {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .border(1.dp, colors.borderOutline, RoundedCornerShape(20.dp))
                    .background(colors.backgroundSurface)
                    .padding(16.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    ProfileStatItem(totalBooksCount.toString(), stringResource(R.string.profile_stats_books), Modifier.weight(1f))
                    ProfileStatItem(finishedBooksCount.toString(), stringResource(R.string.profile_stats_finished), Modifier.weight(1f))
                    ProfileStatItem(totalQuotesCount.toString(), stringResource(R.string.profile_stats_quotes), Modifier.weight(1f))
                }

                HorizontalDivider(color = colors.borderOutline)

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable(onClick = onOpenGoalSheet),
                ) {
                    Icon(Icons.Filled.Flag, contentDescription = null, tint = colors.goalBadgeTeal)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.goal_year_progress, finishedThisYear, readingGoal.annualBookTarget),
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.contentPrimary,
                        )
                        Text(
                            text = stringResource(R.string.goal_today_progress, todayMinutes, readingGoal.dailyMinutesTarget),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.contentSecondary,
                        )
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = colors.actionPrimary)
                }
            }
        }

        // Quotes & Quick Actions Card
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .border(1.dp, colors.borderOutline, RoundedCornerShape(18.dp))
                    .background(colors.backgroundSurface),
            ) {
                ProfileActionRow(
                    icon = Icons.Filled.FormatQuote,
                    label = stringResource(R.string.profile_all_quotes_row),
                    trailing = totalQuotesCount.toString(),
                    onClick = onOpenAllQuotes,
                )
                HorizontalDivider(color = colors.borderOutline)
                ProfileActionRow(
                    icon = Icons.Filled.Share,
                    label = stringResource(R.string.profile_export_quotes_md),
                    onClick = onExportAllQuotes,
                )
                HorizontalDivider(color = colors.borderOutline)
                ProfileActionRow(
                    icon = Icons.Filled.FileOpen,
                    label = stringResource(R.string.profile_import_books_row),
                    onClick = onImportBooks,
                )
                HorizontalDivider(color = colors.borderOutline)
                ProfileActionRow(
                    icon = Icons.Filled.FontDownload,
                    label = stringResource(R.string.profile_custom_fonts_row),
                    onClick = onImportCustomFont,
                )
            }
        }

        // Watched Library Folders Section
        item {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .border(1.dp, colors.borderOutline, RoundedCornerShape(18.dp))
                    .background(colors.backgroundSurface)
                    .padding(16.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.profile_watched_folders_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.contentPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    if (watchedFolders.isNotEmpty()) {
                        IconButton(onClick = onRescanFolders, modifier = Modifier.size(48.dp)) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = stringResource(R.string.profile_rescan_folders),
                                tint = colors.actionPrimary,
                            )
                        }
                    }
                    IconButton(onClick = onAddWatchedFolder, modifier = Modifier.size(48.dp)) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = stringResource(R.string.profile_add_watched_folder),
                            tint = colors.actionPrimary,
                        )
                    }
                }

                if (watchedFolders.isEmpty()) {
                    Text(
                        text = stringResource(R.string.profile_no_watched_folders),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.contentSecondary,
                    )
                } else {
                    watchedFolders.forEach { folder ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Filled.FolderOpen, contentDescription = null, tint = colors.actionPrimary)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = folder.displayName,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.contentPrimary,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = { onRemoveFolder(folder.id) },
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DeleteOutline,
                                    contentDescription = stringResource(R.string.action_delete),
                                    tint = colors.errorDanger,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Appearance & Localization Switcher
        item {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .border(1.dp, colors.borderOutline, RoundedCornerShape(18.dp))
                    .background(colors.backgroundSurface)
                    .padding(16.dp),
            ) {
                Text(
                    text = stringResource(R.string.profile_appearance_language_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.contentPrimary,
                )

                Text(
                    text = stringResource(R.string.profile_language_label),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.contentSecondary,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        AppLanguage.SYSTEM to R.string.lang_system,
                        AppLanguage.EN to R.string.lang_english,
                        AppLanguage.RU to R.string.lang_russian,
                    ).forEach { (lang, resId) ->
                        FilterChip(
                            selected = currentLanguage == lang,
                            onClick = { onSelectLanguage(lang) },
                            label = { Text(text = stringResource(resId)) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colors.brandAccentContainer,
                                selectedLabelColor = colors.brandAccent,
                            ),
                            modifier = Modifier.heightIn(min = 44.dp),
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.profile_theme_label),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.contentSecondary,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        AppThemeMode.SYSTEM to R.string.app_theme_system,
                        AppThemeMode.LIGHT to R.string.app_theme_light,
                        AppThemeMode.DARK to R.string.app_theme_dark,
                        AppThemeMode.EINK to R.string.app_theme_eink,
                    ).forEach { (mode, resId) ->
                        FilterChip(
                            selected = currentThemeMode == mode,
                            onClick = { onSelectThemeMode(mode) },
                            label = { Text(text = stringResource(resId)) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colors.actionSecondaryFill,
                                selectedLabelColor = colors.actionPrimary,
                            ),
                            modifier = Modifier.heightIn(min = 44.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileStatItem(value: String, label: String, modifier: Modifier = Modifier) {
    val colors = FolioTheme.colors
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier,
    ) {
        Text(
            text = value,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = colors.actionPrimary,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = colors.contentSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ProfileActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    trailing: String? = null,
    onClick: () -> Unit,
) {
    val colors = FolioTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
    ) {
        Icon(icon, contentDescription = null, tint = colors.actionPrimary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = colors.contentPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.actionPrimary,
            )
            Spacer(Modifier.width(6.dp))
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = colors.contentSecondary)
    }
}

@Composable
fun AllQuotesHubScreen(
    quotes: List<QuoteNoteItem>,
    onBack: () -> Unit,
    onOpenQuote: (QuoteNoteItem) -> Unit,
    onExportMarkdown: () -> Unit,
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
                text = stringResource(R.string.profile_all_quotes_row),
                style = MaterialTheme.typography.titleLarge,
                color = colors.contentPrimary,
                modifier = Modifier.weight(1f),
            )
            if (quotes.isNotEmpty()) {
                IconButton(onClick = onExportMarkdown, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = Icons.Filled.Share,
                        contentDescription = stringResource(R.string.export_all_quotes),
                        tint = colors.actionPrimary,
                    )
                }
            }
        }
        HorizontalDivider(color = colors.borderOutline)

        if (quotes.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
            ) {
                Text(
                    text = stringResource(R.string.empty_quotes),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.contentSecondary,
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(quotes, key = { it.id }) { q ->
                    QuoteCardItem(quote = q, onClick = { onOpenQuote(q) })
                }
            }
        }
    }
}

@Preview(name = "Profile RU", showBackground = true, widthDp = 390, heightDp = 844, locale = "ru")
@Preview(name = "Profile EN", showBackground = true, widthDp = 390, heightDp = 844, locale = "en")
@Composable
private fun ProfileScreenPreview() {
    FolioAppTheme {
        ProfileScreen(
            totalBooksCount = 14,
            finishedBooksCount = 4,
            totalQuotesCount = 9,
            readingGoal = ReadingGoalConfig(12, 30, true),
            finishedThisYear = 4,
            todayMinutes = 22,
            watchedFolders = listOf(WatchedFolderItem("f1", "content://books", "Download/Books", 0L, 14)),
            currentLanguage = AppLanguage.SYSTEM,
            currentThemeMode = AppThemeMode.SYSTEM,
            onOpenGoalSheet = {},
            onOpenAllQuotes = {},
            onExportAllQuotes = {},
            onAddWatchedFolder = {},
            onRescanFolders = {},
            onRemoveFolder = {},
            onImportBooks = {},
            onImportCustomFont = {},
            onSelectLanguage = {},
            onSelectThemeMode = {},
        )
    }
}

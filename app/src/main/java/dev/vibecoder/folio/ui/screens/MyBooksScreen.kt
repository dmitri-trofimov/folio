package dev.vibecoder.folio.ui.screens

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircleOutline
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PeopleOutline
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.vibecoder.folio.R
import dev.vibecoder.folio.core.domain.AppThemeMode
import dev.vibecoder.folio.core.domain.BookFormat
import dev.vibecoder.folio.core.domain.LibraryBook
import dev.vibecoder.folio.core.domain.ReadingGoalConfig
import dev.vibecoder.folio.core.domain.ShelfItem
import dev.vibecoder.folio.ui.components.BookCoverImage
import dev.vibecoder.folio.ui.navigation.SectionKind
import dev.vibecoder.folio.ui.theme.FolioAppTheme
import dev.vibecoder.folio.ui.theme.FolioTheme

@Composable
fun MyBooksScreen(
    allNonArchivedCount: Int,
    readingNowBooks: List<LibraryBook>,
    postponedCount: Int,
    seriesCount: Int,
    authorsCount: Int,
    finishedCount: Int,
    archivedCount: Int,
    customShelves: List<ShelfItem>,
    readingGoal: ReadingGoalConfig,
    finishedThisYear: Int,
    onQuickSearch: () -> Unit,
    onImportBooks: () -> Unit,
    onOpenGoalSheet: () -> Unit,
    onOpenSection: (SectionKind, String?, String?) -> Unit,
    onOpenSeriesDirectory: () -> Unit,
    onOpenAuthorsDirectory: () -> Unit,
    onOpenBookCard: (LibraryBook) -> Unit,
    onOpenBookOptions: (LibraryBook) -> Unit,
    onCreateShelf: (String) -> Unit,
    onRenameShelf: (ShelfItem, String) -> Unit,
    onDeleteShelf: (ShelfItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = FolioTheme.colors
    var showCreateShelfDialog by remember { mutableStateOf(false) }
    var shelfBeingEdited by remember { mutableStateOf<ShelfItem?>(null) }

    if (showCreateShelfDialog) {
        ShelfNameDialog(
            title = stringResource(R.string.dialog_create_shelf_title),
            initialValue = "",
            onConfirm = {
                onCreateShelf(it)
                showCreateShelfDialog = false
            },
            onDismiss = { showCreateShelfDialog = false },
        )
    }

    shelfBeingEdited?.let { targetShelf ->
        ShelfEditDialog(
            shelf = targetShelf,
            onRename = { newName ->
                onRenameShelf(targetShelf, newName)
                shelfBeingEdited = null
            },
            onDelete = {
                onDeleteShelf(targetShelf)
                shelfBeingEdited = null
            },
            onDismiss = { shelfBeingEdited = null },
        )
    }

    LazyColumn(
        contentPadding = PaddingValues(bottom = 28.dp),
        modifier = modifier
            .fillMaxSize()
            .background(colors.backgroundPrimary)
            .statusBarsPadding(),
    ) {
        // 1. Top App Bar ("Мои книги" 28sp Bold + Search + Import)
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 10.dp),
            ) {
                Text(
                    text = stringResource(R.string.my_books_title),
                    style = MaterialTheme.typography.headlineLarge,
                    color = colors.contentPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = onQuickSearch,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = stringResource(R.string.cd_quick_search),
                        tint = colors.contentSecondary,
                        modifier = Modifier.size(26.dp),
                    )
                }
                IconButton(
                    onClick = onImportBooks,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = stringResource(R.string.cd_quick_import),
                        tint = colors.actionPrimary,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
        }

        // 2. Reading Goal Pill Card ("Поставить цель чтения")
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .height(52.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .border(1.dp, colors.borderOutline, RoundedCornerShape(26.dp))
                    .background(colors.backgroundSurface)
                    .clickable(onClick = onOpenGoalSheet)
                    .padding(horizontal = 14.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(colors.goalBadgeTeal),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Flag,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    text = if (readingGoal.isEnabled) {
                        pluralStringResource(
                            R.plurals.reading_goal_progress,
                            readingGoal.annualBookTarget,
                            finishedThisYear,
                            readingGoal.annualBookTarget,
                        )
                    } else {
                        stringResource(R.string.reading_goal_set)
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.contentPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = colors.actionPrimary,
                    modifier = Modifier.size(22.dp),
                )
            }
        }

        // 3. "Читаю сейчас" (Reading Now) Hero Gradient Container OR Empty State Welcome Card
        if (readingNowBooks.isNotEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .then(
                            if (colors.isEink) {
                                Modifier
                                    .background(colors.backgroundSurface)
                                    .border(1.dp, colors.borderOutline, RoundedCornerShape(20.dp))
                            } else {
                                Modifier.background(
                                    Brush.verticalGradient(
                                        listOf(colors.heroGradientStart, colors.heroGradientEnd),
                                    ),
                                )
                            },
                        )
                        .padding(vertical = 16.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable { onOpenSection(SectionKind.READING_NOW, null, null) }
                            .padding(horizontal = 16.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.reading_now_title),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.contentPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = readingNowBooks.size.toString(),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.actionPrimary,
                        )
                    }

                    Spacer(Modifier.height(10.dp))

                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(readingNowBooks, key = { it.id }) { book ->
                            ReadingNowCarouselItem(
                                book = book,
                                onOpenBook = { onOpenBookCard(book) },
                                onOpenOptions = { onOpenBookOptions(book) },
                            )
                        }
                    }
                }
            }
        } else if (allNonArchivedCount == 0) {
            item {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(
                            Brush.verticalGradient(
                                listOf(colors.heroGradientStart, colors.heroGradientEnd),
                            ),
                        )
                        .padding(horizontal = 20.dp, vertical = 24.dp),
                ) {
                    Text(
                        text = stringResource(R.string.empty_library_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.contentPrimary,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.empty_library_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.contentSecondary,
                    )
                }
            }
        }

        // 4. Outlined Quick Status Card: "Отложено" (Saved for Later)
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .height(64.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .border(1.dp, colors.borderOutline, RoundedCornerShape(18.dp))
                    .background(colors.backgroundSurface)
                    .clickable { onOpenSection(SectionKind.POSTPONED, null, null) }
                    .padding(horizontal = 14.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(colors.surfaceMutedCircle),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Favorite,
                        contentDescription = null,
                        tint = colors.brandAccent,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.saved_for_later),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = colors.contentPrimary,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = postponedCount.toString(),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = colors.actionPrimary,
                )
            }
        }

        // 5. "Мои полки" (My Shelves & Smart Collections)
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 12.dp, top = 18.dp, bottom = 6.dp),
            ) {
                Text(
                    text = stringResource(R.string.my_shelves_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.contentPrimary,
                    modifier = Modifier.weight(1f),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .height(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { showCreateShelfDialog = true }
                        .padding(horizontal = 8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = null,
                        tint = colors.actionPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.create_shelf_action),
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.actionPrimary,
                    )
                }
            }
        }

        item {
            ShelfRowItem(
                icon = Icons.AutoMirrored.Outlined.LibraryBooks,
                title = stringResource(R.string.shelf_all_books),
                count = allNonArchivedCount,
                onClick = { onOpenSection(SectionKind.ALL_BOOKS, null, null) },
            )
        }
        item {
            ShelfRowItem(
                icon = Icons.Filled.CollectionsBookmark,
                title = stringResource(R.string.shelf_series),
                count = seriesCount,
                onClick = onOpenSeriesDirectory,
            )
        }
        item {
            ShelfRowItem(
                icon = Icons.Filled.PeopleOutline,
                title = stringResource(R.string.shelf_authors),
                count = authorsCount,
                onClick = onOpenAuthorsDirectory,
            )
        }
        item {
            ShelfRowItem(
                icon = Icons.Filled.CheckCircleOutline,
                title = stringResource(R.string.shelf_finished),
                count = finishedCount,
                onClick = { onOpenSection(SectionKind.FINISHED, null, null) },
            )
        }
        item {
            ShelfRowItem(
                icon = Icons.Filled.Archive,
                title = stringResource(R.string.shelf_archive),
                count = archivedCount,
                onClick = { onOpenSection(SectionKind.ARCHIVE, null, null) },
            )
        }

        items(customShelves, key = { it.id }) { shelf ->
            ShelfRowItem(
                icon = Icons.Filled.BookmarkBorder,
                title = shelf.name,
                count = shelf.bookCount,
                onClick = { onOpenSection(SectionKind.CUSTOM_SHELF, shelf.id, shelf.name) },
                onEditClick = { shelfBeingEdited = shelf },
            )
        }

        // 6. Prominent Primary Import CTA ("Добавить книги")
        item {
            Spacer(Modifier.height(16.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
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
private fun ReadingNowCarouselItem(
    book: LibraryBook,
    onOpenBook: () -> Unit,
    onOpenOptions: () -> Unit,
) {
    val colors = FolioTheme.colors
    Column(
        modifier = Modifier
            .width(104.dp)
            .clickable(onClick = onOpenBook),
    ) {
        Box(
            modifier = Modifier
                .size(width = 104.dp, height = 156.dp)
                .shadow(3.dp, RoundedCornerShape(8.dp)),
        ) {
            BookCoverImage(
                coverPath = book.coverPath,
                title = book.title,
                author = book.displayAuthors,
                cornerRadius = 8.dp,
                modifier = Modifier.fillMaxSize(),
            )
            // 48dp touch area at top-right containing the 28dp translucent dark circle
            Box(
                contentAlignment = Alignment.TopEnd,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(48.dp)
                    .clickable(onClick = onOpenOptions)
                    .padding(6.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color(0x99000000)),
                ) {
                    Icon(
                        imageVector = Icons.Filled.MoreHoriz,
                        contentDescription = stringResource(R.string.cd_more_options),
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(colors.progressTrack),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(book.progressRatio.coerceIn(0.03f, 1f))
                    .fillMaxHeight()
                    .background(colors.contentPrimary),
            )
        }

        Spacer(Modifier.height(5.dp))

        Text(
            text = stringResource(R.string.progress_percent_short, book.progressPercent.coerceAtLeast(1)),
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = colors.contentPrimary,
        )
    }
}

@Composable
private fun ShelfRowItem(
    icon: ImageVector,
    title: String,
    count: Int,
    onClick: () -> Unit,
    onEditClick: (() -> Unit)? = null,
) {
    val colors = FolioTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(58.dp)
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = if (onEditClick != null) 4.dp else 16.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(colors.surfaceMutedCircle),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.contentPrimary,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.width(14.dp))
        Text(
            text = title,
            fontSize = 17.sp,
            fontWeight = FontWeight.Medium,
            color = colors.contentPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = count.toString(),
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
            color = colors.actionPrimary,
        )
        if (onEditClick != null) {
            IconButton(
                onClick = onEditClick,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Edit,
                    contentDescription = stringResource(R.string.action_rename),
                    tint = colors.contentSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun ShelfNameDialog(
    title: String,
    initialValue: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initialValue) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                placeholder = { Text(text = stringResource(R.string.shelf_name_placeholder)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { if (name.isNotBlank()) onConfirm(name) }) {
                Text(text = stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
private fun ShelfEditDialog(
    shelf: ShelfItem,
    onRename: (String) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = FolioTheme.colors
    var name by remember(shelf) { mutableStateOf(shelf.name) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.dialog_rename_shelf_title)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { if (name.isNotBlank()) onRename(name) }) {
                Text(text = stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onDelete) {
                    Text(text = stringResource(R.string.action_delete), color = colors.errorDanger)
                }
                TextButton(onClick = onDismiss) {
                    Text(text = stringResource(R.string.action_cancel))
                }
            }
        },
    )
}

@Preview(name = "MyBooks EN Light", showBackground = true, widthDp = 390, heightDp = 844, locale = "en")
@Preview(name = "MyBooks RU Light", showBackground = true, widthDp = 390, heightDp = 844, locale = "ru")
@Preview(name = "MyBooks RU Dark", showBackground = true, widthDp = 390, heightDp = 844, locale = "ru", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MyBooksScreenPreview() {
    val sampleBooks = listOf(
        LibraryBook(
            id = "1",
            sha256 = "a",
            format = BookFormat.FB2,
            title = "Architects of Silent Paper",
            authors = listOf("Elena Morozova"),
            filePath = "/tmp/a.fb2",
            progressRatio = 0.14f,
            lastReadAt = 100L,
        ),
        LibraryBook(
            id = "2",
            sha256 = "b",
            format = BookFormat.EPUB,
            title = "Тишина бумажного переплета",
            authors = listOf("Алексей Соколов"),
            filePath = "/tmp/b.epub",
            progressRatio = 0.42f,
            lastReadAt = 90L,
        ),
    )
    FolioAppTheme(themeMode = AppThemeMode.SYSTEM) {
        MyBooksScreen(
            allNonArchivedCount = 12,
            readingNowBooks = sampleBooks,
            postponedCount = 4,
            seriesCount = 2,
            authorsCount = 7,
            finishedCount = 3,
            archivedCount = 1,
            customShelves = listOf(ShelfItem("s1", "Sci-Fi", 0, 5)),
            readingGoal = ReadingGoalConfig(annualBookTarget = 12, dailyMinutesTarget = 30, isEnabled = false),
            finishedThisYear = 3,
            onQuickSearch = {},
            onImportBooks = {},
            onOpenGoalSheet = {},
            onOpenSection = { _, _, _ -> },
            onOpenSeriesDirectory = {},
            onOpenAuthorsDirectory = {},
            onOpenBookCard = {},
            onOpenBookOptions = {},
            onCreateShelf = {},
            onRenameShelf = { _, _ -> },
            onDeleteShelf = {},
        )
    }
}

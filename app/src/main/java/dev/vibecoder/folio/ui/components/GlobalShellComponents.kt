package dev.vibecoder.folio.ui.components

import android.os.Build
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.CheckCircleOutline
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import dev.vibecoder.folio.R
import dev.vibecoder.folio.core.domain.LibraryBook
import dev.vibecoder.folio.core.domain.ReadingGoalConfig
import dev.vibecoder.folio.core.domain.ShelfItem
import dev.vibecoder.folio.ui.navigation.RootTab
import dev.vibecoder.folio.ui.theme.FolioTheme
import kotlin.math.roundToInt

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PersistentMiniReaderStrip(
    book: LibraryBook,
    onOpenBookCard: () -> Unit,
    onContinueReading: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = FolioTheme.colors
    val progress = book.progressRatio.coerceIn(0.02f, 1f)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.backgroundSurface),
    ) {
        // 2dp full-width progress bar across top edge
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(colors.progressTrack),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress)
                    .fillMaxHeight()
                    .background(colors.contentPrimary),
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenBookCard)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            BookCoverImage(
                coverPath = book.coverPath,
                title = book.title,
                author = book.displayAuthors,
                cornerRadius = 4.dp,
                compact = true,
                modifier = Modifier.size(width = 36.dp, height = 50.dp),
            )

            Spacer(Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.contentPrimary,
                    maxLines = 1,
                    modifier = Modifier.basicMarquee(),
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = book.displayAuthors.ifBlank { stringResource(R.string.unknown_author) },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.contentSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.width(12.dp))

            // 48dp minimum touch target wrapping the 36dp visual pill
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .height(48.dp)
                    .widthIn(min = 76.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .clickable(onClick = onContinueReading),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .height(36.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(colors.actionSecondaryFill)
                        .padding(horizontal = 18.dp),
                ) {
                    Text(
                        text = stringResource(R.string.action_read),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.contentPrimary,
                    )
                }
            }
        }
    }
}

@Composable
fun FolioBottomNavBar(
    selectedTab: RootTab,
    onSelectTab: (RootTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = FolioTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.backgroundSurface)
            .navigationBarsPadding(),
    ) {
        HorizontalDivider(thickness = 0.5.dp, color = colors.borderOutline)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp),
        ) {
            BottomNavItem(
                label = stringResource(R.string.nav_my_books),
                icon = if (selectedTab == RootTab.MY_BOOKS) Icons.AutoMirrored.Filled.MenuBook else Icons.AutoMirrored.Outlined.MenuBook,
                selected = selectedTab == RootTab.MY_BOOKS,
                onClick = { onSelectTab(RootTab.MY_BOOKS) },
                modifier = Modifier.weight(1f),
            )
            BottomNavItem(
                label = stringResource(R.string.nav_search),
                icon = Icons.Filled.Search,
                selected = selectedTab == RootTab.SEARCH,
                onClick = { onSelectTab(RootTab.SEARCH) },
                modifier = Modifier.weight(1f),
            )
            BottomNavItem(
                label = stringResource(R.string.nav_reader),
                icon = if (selectedTab == RootTab.READER) Icons.Filled.PlayArrow else Icons.Outlined.PlayArrow,
                selected = selectedTab == RootTab.READER,
                onClick = { onSelectTab(RootTab.READER) },
                modifier = Modifier.weight(1f),
            )
            BottomNavItem(
                label = stringResource(R.string.nav_profile),
                icon = if (selectedTab == RootTab.PROFILE) Icons.Filled.Person else Icons.Filled.PersonOutline,
                selected = selectedTab == RootTab.PROFILE,
                onClick = { onSelectTab(RootTab.PROFILE) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun BottomNavItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = FolioTheme.colors
    val tint = if (selected) colors.brandAccent else colors.contentSecondary
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .fillMaxHeight()
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolioModalBottomSheet(
    onDismissRequest: () -> Unit,
    containerColor: Color,
    isDarkSurface: Boolean,
    skipPartiallyExpanded: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = skipPartiallyExpanded,
    )
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        containerColor = containerColor,
        contentWindowInsets = { BottomSheetDefaults.modalWindowInsets },
        properties = ModalBottomSheetProperties(
            isAppearanceLightStatusBars = !isDarkSurface,
            isAppearanceLightNavigationBars = !isDarkSurface,
        ),
    ) {
        val view = LocalView.current
        SideEffect {
            val dialogWindow = (view.parent as? DialogWindowProvider)?.window
            if (dialogWindow != null) {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                    @Suppress("DEPRECATION")
                    dialogWindow.isStatusBarContrastEnforced = false
                }
                dialogWindow.isNavigationBarContrastEnforced = false
                @Suppress("DEPRECATION")
                dialogWindow.navigationBarColor = android.graphics.Color.TRANSPARENT
                WindowCompat.getInsetsController(dialogWindow, view).isAppearanceLightNavigationBars = !isDarkSurface
            }
        }
        content()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookOptionsBottomSheet(
    book: LibraryBook,
    onDismiss: () -> Unit,
    onAboutBook: () -> Unit,
    onToggleFinished: () -> Unit,
    onTogglePostponed: () -> Unit,
    onAddToShelf: () -> Unit,
    onOpenToc: () -> Unit,
    onToggleArchive: () -> Unit,
    onShareFile: () -> Unit,
    onDeleteBook: () -> Unit,
) {
    val colors = FolioTheme.colors
    var showDeleteConfirm by remember { mutableStateOf(false) }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(text = stringResource(R.string.confirm_delete_book_title)) },
            text = { Text(text = stringResource(R.string.confirm_delete_book_body, book.title)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteBook()
                        onDismiss()
                    },
                ) {
                    Text(text = stringResource(R.string.action_delete), color = colors.errorDanger)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(text = stringResource(R.string.action_cancel))
                }
            },
        )
    }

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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
            ) {
                BookCoverImage(
                    coverPath = book.coverPath,
                    title = book.title,
                    author = book.displayAuthors,
                    cornerRadius = 6.dp,
                    compact = true,
                    modifier = Modifier.size(width = 44.dp, height = 64.dp),
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = book.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.contentPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = book.displayAuthors.ifBlank { stringResource(R.string.unknown_author) },
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.contentSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            HorizontalDivider(color = colors.borderOutline)

            OptionSheetRow(Icons.Filled.Info, stringResource(R.string.opt_about_book)) {
                onDismiss()
                onAboutBook()
            }
            OptionSheetRow(
                Icons.Filled.CheckCircleOutline,
                stringResource(if (book.isFinished) R.string.opt_reset_progress else R.string.opt_mark_finished),
            ) {
                onDismiss()
                onToggleFinished()
            }
            OptionSheetRow(
                if (book.isPostponed) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                stringResource(if (book.isPostponed) R.string.opt_remove_from_saved else R.string.opt_save_for_later),
                iconTint = if (book.isPostponed) colors.brandAccent else colors.contentPrimary,
            ) {
                onDismiss()
                onTogglePostponed()
            }
            OptionSheetRow(Icons.Filled.FolderSpecial, stringResource(R.string.opt_add_to_shelf)) {
                onDismiss()
                onAddToShelf()
            }
            OptionSheetRow(Icons.AutoMirrored.Filled.FormatListBulleted, stringResource(R.string.opt_open_toc)) {
                onDismiss()
                onOpenToc()
            }
            OptionSheetRow(
                Icons.Filled.Archive,
                stringResource(if (book.isArchived) R.string.opt_restore_from_archive else R.string.opt_move_to_archive),
            ) {
                onDismiss()
                onToggleArchive()
            }
            OptionSheetRow(Icons.Filled.Share, stringResource(R.string.opt_share_file)) {
                onDismiss()
                onShareFile()
            }
            OptionSheetRow(
                Icons.Filled.DeleteOutline,
                stringResource(R.string.opt_delete_book),
                iconTint = colors.errorDanger,
                textColor = colors.errorDanger,
            ) {
                showDeleteConfirm = true
            }
        }
    }
}

@Composable
private fun OptionSheetRow(
    icon: ImageVector,
    label: String,
    iconTint: Color = FolioTheme.colors.contentPrimary,
    textColor: Color = FolioTheme.colors.contentPrimary,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp),
    ) {
        Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun AssignBookToShelvesDialog(
    book: LibraryBook,
    shelves: List<ShelfItem>,
    shelfBookMap: Map<String, Set<String>>,
    onToggleShelf: (shelfId: String, assigned: Boolean) -> Unit,
    onCreateShelf: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = FolioTheme.colors
    var newShelfName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.assign_shelves_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (shelves.isEmpty()) {
                    Text(
                        text = stringResource(R.string.no_custom_shelves_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.contentSecondary,
                    )
                } else {
                    shelves.forEach { shelf ->
                        val assigned = shelfBookMap[shelf.id]?.contains(book.id) == true
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .clickable { onToggleShelf(shelf.id, !assigned) },
                        ) {
                            Checkbox(
                                checked = assigned,
                                onCheckedChange = { onToggleShelf(shelf.id, it) },
                                colors = CheckboxDefaults.colors(checkedColor = colors.brandAccent),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = shelf.name,
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.contentPrimary,
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = newShelfName,
                    onValueChange = { newShelfName = it },
                    placeholder = { Text(text = stringResource(R.string.shelf_name_placeholder)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (newShelfName.isNotBlank()) {
                        onCreateShelf(newShelfName)
                    }
                    onDismiss()
                },
            ) {
                Text(text = stringResource(R.string.action_save), color = colors.actionPrimary)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.action_close))
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReadingGoalBottomSheet(
    config: ReadingGoalConfig,
    finishedThisYear: Int,
    todayMinutes: Int,
    onSave: (ReadingGoalConfig) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = FolioTheme.colors
    var enabled by remember(config) { mutableStateOf(config.isEnabled) }
    var annualBooks by remember(config) { mutableFloatStateOf(config.annualBookTarget.toFloat()) }
    var dailyMinutes by remember(config) { mutableFloatStateOf(config.dailyMinutesTarget.toFloat()) }

    FolioModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.backgroundSurface,
        isDarkSurface = colors.isDark,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
        ) {
            Text(
                text = stringResource(R.string.goal_sheet_title),
                style = MaterialTheme.typography.titleLarge,
                color = colors.contentPrimary,
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.goal_enable_label),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.contentPrimary,
                    modifier = Modifier.weight(1f),
                )
                FolioSwitch(
                    checked = enabled,
                    onCheckedChange = { enabled = it },
                )
            }

            Column {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        text = stringResource(R.string.goal_annual_books_label),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.contentSecondary,
                    )
                    Text(
                        text = annualBooks.roundToInt().toString(),
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.actionPrimary,
                    )
                }
                Slider(
                    value = annualBooks,
                    onValueChange = { annualBooks = it },
                    valueRange = 1f..100f,
                    colors = SliderDefaults.colors(
                        thumbColor = colors.brandAccent,
                        activeTrackColor = colors.brandAccent,
                    ),
                )
                val targetBooks = annualBooks.roundToInt()
                Text(
                    text = pluralStringResource(
                        R.plurals.goal_year_progress,
                        targetBooks,
                        finishedThisYear,
                        targetBooks,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.contentSecondary,
                )
            }

            Column {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        text = stringResource(R.string.goal_daily_minutes_label),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.contentSecondary,
                    )
                    Text(
                        text = dailyMinutes.roundToInt().toString(),
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.actionPrimary,
                    )
                }
                Slider(
                    value = dailyMinutes,
                    onValueChange = { dailyMinutes = it },
                    valueRange = 5f..180f,
                    colors = SliderDefaults.colors(
                        thumbColor = colors.brandAccent,
                        activeTrackColor = colors.brandAccent,
                    ),
                )
                Text(
                    text = stringResource(R.string.goal_today_progress, todayMinutes, dailyMinutes.roundToInt()),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.contentSecondary,
                )
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.actionPrimary)
                    .clickable {
                        onSave(
                            ReadingGoalConfig(
                                annualBookTarget = annualBooks.roundToInt(),
                                dailyMinutesTarget = dailyMinutes.roundToInt(),
                                isEnabled = enabled,
                            ),
                        )
                        onDismiss()
                    },
            ) {
                Text(
                    text = stringResource(R.string.action_save),
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                )
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

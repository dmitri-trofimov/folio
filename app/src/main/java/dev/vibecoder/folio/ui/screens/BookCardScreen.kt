package dev.vibecoder.folio.ui.screens

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.vibecoder.folio.R
import dev.vibecoder.folio.core.domain.AppThemeMode
import dev.vibecoder.folio.core.domain.BookFormat
import dev.vibecoder.folio.core.domain.Fb2GenreDictionary
import dev.vibecoder.folio.core.domain.LibraryBook
import dev.vibecoder.folio.core.domain.QuoteNoteItem
import dev.vibecoder.folio.ui.components.BlurredBookBackdrop
import dev.vibecoder.folio.ui.components.BookCoverImage
import dev.vibecoder.folio.ui.theme.FolioAppTheme
import dev.vibecoder.folio.ui.theme.FolioTheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BookCardScreen(
    book: LibraryBook,
    quotes: List<QuoteNoteItem>,
    onBack: () -> Unit,
    onReadBook: () -> Unit,
    onTogglePostponed: () -> Unit,
    onOpenOptions: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenQuotes: () -> Unit,
    onClickAuthor: (String) -> Unit,
    onClickSeries: (String) -> Unit,
    onClickGenre: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = FolioTheme.colors
    val isRu = LocalConfiguration.current.locales[0]?.language?.startsWith("ru", true) == true
    var annotationExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.backgroundSurface)
            .verticalScroll(rememberScrollState()),
    ) {
        // 1. Dynamic Blurred Backdrop Header (matches ref_03_book_card.png "ГОЛЕМ XIV")
        Box(modifier = Modifier.fillMaxWidth()) {
            BlurredBookBackdrop(
                coverPath = book.coverPath,
                title = book.title,
                modifier = Modifier
                    .matchParentSize(),
            )

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(bottom = 44.dp),
            ) {
                // Top floating circular controls (48dp touch targets)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    FloatingBackdropCircleButton(
                        onClick = onBack,
                        contentDescription = stringResource(R.string.cd_back),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    Spacer(Modifier.weight(1f))

                    FloatingBackdropCircleButton(
                        onClick = onOpenOptions,
                        contentDescription = stringResource(R.string.cd_more_options),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MoreHoriz,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    Spacer(Modifier.width(4.dp))

                    FloatingBackdropCircleButton(
                        onClick = onTogglePostponed,
                        contentDescription = stringResource(R.string.saved_for_later),
                    ) {
                        Icon(
                            imageVector = if (book.isPostponed) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                            contentDescription = null,
                            tint = if (book.isPostponed) colors.brandAccent else Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                Spacer(Modifier.height(6.dp))

                // Centered crisp 168x252dp book cover
                BookCoverImage(
                    coverPath = book.coverPath,
                    title = book.title,
                    author = book.displayAuthors,
                    cornerRadius = 8.dp,
                    modifier = Modifier
                        .size(width = 168.dp, height = 252.dp)
                        .shadow(12.dp, RoundedCornerShape(8.dp)),
                )

                Spacer(Modifier.height(16.dp))

                val primaryAuthor = book.authors.firstOrNull()
                Text(
                    text = book.displayAuthors.ifBlank { stringResource(R.string.unknown_author) },
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White.copy(alpha = 0.92f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .heightIn(min = 32.dp)
                        .padding(horizontal = 24.dp)
                        .then(
                            if (primaryAuthor != null) {
                                Modifier.clickable { onClickAuthor(primaryAuthor) }
                            } else {
                                Modifier
                            },
                        ),
                )

                Spacer(Modifier.height(4.dp))

                Text(
                    text = book.title,
                    fontSize = 22.sp,
                    lineHeight = 28.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    maxLines = 6,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
            }
        }

        // 2. Overlapping Rounded White/Surface Sheet + Straddling Format Pill
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset(y = (-24).dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                    .background(colors.backgroundSurface)
                    .padding(top = 34.dp, start = 20.dp, end = 20.dp, bottom = 24.dp),
            ) {
                // Primary Action CTA ("Начать читать" / "Продолжить чтение • 14%")
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.actionPrimary)
                        .clickable(onClick = onReadBook),
                ) {
                    Text(
                        text = if (book.hasStartedReading && !book.isFinished) {
                            stringResource(R.string.book_card_continue_reading, book.progressPercent)
                        } else {
                            stringResource(R.string.book_card_start_reading)
                        },
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                    )
                }

                Spacer(Modifier.height(20.dp))

                // 3-Column Local Metrics Row (Read % | Bookmarks | Quotes)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (book.isFinished) Icons.Filled.CheckCircle else Icons.Filled.Star,
                                contentDescription = null,
                                tint = if (book.isFinished) colors.goalSuccessGreen else colors.brandAccent,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.progress_percent_short, book.progressPercent),
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (book.isFinished) colors.goalSuccessGreen else colors.brandAccent,
                            )
                        }
                        Text(
                            text = stringResource(R.string.metric_read_label),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.contentSecondary,
                        )
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onOpenBookmarks),
                    ) {
                        Text(
                            text = book.bookmarkCount.toString(),
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.contentPrimary,
                        )
                        Text(
                            text = stringResource(R.string.metric_bookmarks_label),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.contentSecondary,
                        )
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onOpenQuotes),
                    ) {
                        Text(
                            text = book.quoteCount.toString(),
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.contentPrimary,
                        )
                        Text(
                            text = stringResource(R.string.metric_quotes_label),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.contentSecondary,
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))

                // Dot-separated metadata line (~403 p. • 2025 • EN • 1.8 MB)
                val pagesLabel = stringResource(R.string.book_meta_pages_approx, book.totalPages.coerceAtLeast(book.estimatedPages))
                val yearLabel = book.publishYear?.let { stringResource(R.string.book_meta_year, it) }
                val sizeLabel = if (book.fileSizeBytes >= 1_048_576L) {
                    stringResource(R.string.file_size_mb, book.fileSizeBytes / 1_048_576f)
                } else if (book.fileSizeBytes > 0L) {
                    stringResource(R.string.file_size_kb, (book.fileSizeBytes / 1024L).coerceAtLeast(1L).toInt())
                } else {
                    null
                }
                val dotMeta = listOfNotNull(
                    pagesLabel,
                    yearLabel,
                    book.lang.uppercase().takeIf { it.isNotBlank() },
                    sizeLabel,
                ).joinToString("  •  ")

                Text(
                    text = dotMeta,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.contentSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )

                // Clickable Series Row (if <sequence> present)
                if (!book.seriesName.isNullOrBlank()) {
                    Spacer(Modifier.height(14.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onClickSeries(book.seriesName!!) }
                            .padding(horizontal = 8.dp),
                    ) {
                        BookCoverImage(
                            coverPath = book.coverPath,
                            title = book.seriesName!!,
                            author = "",
                            cornerRadius = 4.dp,
                            compact = true,
                            modifier = Modifier.size(width = 24.dp, height = 34.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.book_series_prefix),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.contentSecondary,
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = if (book.seriesNumber != null) {
                                stringResource(R.string.book_series_with_num, book.seriesName!!, book.seriesNumber!!)
                            } else {
                                book.seriesName!!
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = colors.actionPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                // Annotation ("О книге")
                if (book.annotation.isNotBlank()) {
                    Spacer(Modifier.height(20.dp))
                    Text(
                        text = stringResource(R.string.book_about_heading),
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.contentPrimary,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = book.annotation,
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.contentPrimary,
                        maxLines = if (annotationExpanded) Int.MAX_VALUE else 6,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (book.annotation.length > 240) {
                        Box(
                            contentAlignment = Alignment.CenterStart,
                            modifier = Modifier
                                .height(48.dp)
                                .clickable { annotationExpanded = !annotationExpanded },
                        ) {
                            Text(
                                text = stringResource(
                                    if (annotationExpanded) R.string.book_read_less else R.string.book_read_more,
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.actionPrimary,
                            )
                        }
                    }
                }

                //Saved Quotes Preview
                if (quotes.isNotEmpty()) {
                    Spacer(Modifier.height(20.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.FormatQuote,
                            contentDescription = null,
                            tint = colors.brandAccent,
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.book_saved_quotes_heading),
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.contentPrimary,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    quotes.take(3).forEach { q ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.chipSubtle)
                                .clickable(onClick = onOpenQuotes)
                                .padding(12.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(4.dp)
                                    .height(44.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(Color(q.colorHex)),
                            )
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = q.selectedText,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.contentPrimary,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (!q.noteText.isNullOrBlank()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = q.noteText!!,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.contentSecondary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }

                // Detailed Bibliographic Table ("Информация")
                Spacer(Modifier.height(22.dp))
                HorizontalDivider(color = colors.borderOutline)
                Spacer(Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.book_info_heading),
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.contentPrimary,
                )
                Spacer(Modifier.height(10.dp))

                if (book.genres.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(bottom = 12.dp),
                    ) {
                        book.genres.forEach { rawGenre ->
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .heightIn(min = 40.dp)
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(colors.chipSubtle)
                                    .clickable { onClickGenre(rawGenre) }
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    text = Fb2GenreDictionary.displayLabel(rawGenre, isRu),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.actionPrimary,
                                )
                            }
                        }
                    }
                }

                if (book.translators.isNotEmpty()) {
                    InfoMetaRow(stringResource(R.string.book_info_translator), book.translators.joinToString(", "))
                }
                if (!book.publisher.isNullOrBlank()) {
                    InfoMetaRow(stringResource(R.string.book_info_publisher), book.publisher!!)
                }
                if (!book.city.isNullOrBlank()) {
                    InfoMetaRow(stringResource(R.string.book_info_city), book.city!!)
                }
                if (!book.isbn.isNullOrBlank()) {
                    InfoMetaRow(stringResource(R.string.book_info_isbn), book.isbn!!)
                }
                if (book.originalFileName.isNotBlank()) {
                    InfoMetaRow(stringResource(R.string.book_info_file), book.originalFileName)
                }
            }

            // Floating Format Pill straddling the top border of the sheet!
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = (-20).dp)
                    .height(40.dp)
                    .shadow(3.dp, RoundedCornerShape(20.dp))
                    .clip(RoundedCornerShape(20.dp))
                    .background(colors.backgroundSurface)
                    .border(1.dp, colors.borderOutline, RoundedCornerShape(20.dp))
                    .padding(horizontal = 24.dp),
            ) {
                Text(
                    text = book.format.name,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.contentPrimary,
                )
            }
        }
    }
}

@Composable
private fun FloatingBackdropCircleButton(
    onClick: () -> Unit,
    contentDescription: String,
    content: @Composable () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(48.dp)
            .clickable(onClick = onClick),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(Color(0x4D000000)),
        ) {
            content()
        }
    }
}

@Composable
private fun InfoMetaRow(label: String, value: String) {
    val colors = FolioTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.contentSecondary,
            modifier = Modifier.width(116.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.contentPrimary,
            modifier = Modifier.weight(1f),
        )
    }
}

@Preview(name = "BookCard EN", showBackground = true, widthDp = 390, heightDp = 844, locale = "en")
@Preview(name = "BookCard RU", showBackground = true, widthDp = 390, heightDp = 844, locale = "ru")
@Preview(name = "BookCard Dark", showBackground = true, widthDp = 390, heightDp = 844, locale = "ru", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun BookCardScreenPreview() {
    FolioAppTheme(themeMode = AppThemeMode.SYSTEM) {
        BookCardScreen(
            book = LibraryBook(
                id = "1",
                sha256 = "h1",
                format = BookFormat.FB2,
                title = "ГОЛЕМ XIV",
                authors = listOf("Станислав Лем"),
                seriesName = "Эксклюзивная классика",
                seriesNumber = 14,
                publishYear = "1981",
                lang = "ru",
                fileSizeBytes = 1_850_000L,
                estimatedPages = 171,
                totalPages = 171,
                progressRatio = 0.14f,
                bookmarkCount = 3,
                quoteCount = 12,
                genres = listOf("sf_philosophy", "sf_classic"),
                annotation = "ГОЛЕМ XIV, искусственный интеллект новейшего поколения, читает лекции узкому кругу специалистов о будущем разума и эволюции.",
                publisher = "АСТ",
                originalFileName = "golem_xiv.fb2",
                filePath = "/tmp/golem.fb2",
            ),
            quotes = emptyList(),
            onBack = {},
            onReadBook = {},
            onTogglePostponed = {},
            onOpenOptions = {},
            onOpenBookmarks = {},
            onOpenQuotes = {},
            onClickAuthor = {},
            onClickSeries = {},
            onClickGenre = {},
        )
    }
}

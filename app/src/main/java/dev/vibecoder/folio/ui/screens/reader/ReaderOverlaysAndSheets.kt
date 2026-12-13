package dev.vibecoder.folio.ui.screens.reader

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FontDownload
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.StayCurrentLandscape
import androidx.compose.material.icons.filled.StayCurrentPortrait
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.vibecoder.folio.R
import dev.vibecoder.folio.core.domain.AppThemeMode
import dev.vibecoder.folio.core.domain.BlockNode
import dev.vibecoder.folio.core.domain.BookLocator
import dev.vibecoder.folio.core.domain.BookmarkItem
import dev.vibecoder.folio.core.domain.FolioCustomSwatches
import dev.vibecoder.folio.core.domain.FootnoteBody
import dev.vibecoder.folio.core.domain.PageAnimationMode
import dev.vibecoder.folio.core.domain.PageTurnMode
import dev.vibecoder.folio.core.domain.QuoteNoteItem
import dev.vibecoder.folio.core.domain.ReaderSettings
import dev.vibecoder.folio.core.domain.ReaderThemePreset
import dev.vibecoder.folio.core.domain.ReaderTypography
import dev.vibecoder.folio.core.domain.ScreenOrientationMode
import dev.vibecoder.folio.core.domain.SideMarginPreset
import dev.vibecoder.folio.core.domain.SpanStyleType
import dev.vibecoder.folio.core.domain.StyledText
import dev.vibecoder.folio.core.domain.TocEntry
import dev.vibecoder.folio.core.domain.extractLeadingFootnoteBodyMarker
import dev.vibecoder.folio.core.domain.extractPureNumericFootnoteId
import dev.vibecoder.folio.core.parser.InBookSearchHit
import dev.vibecoder.folio.ui.components.ExpressiveCardSegment
import dev.vibecoder.folio.ui.components.ExpressiveConnectedButtonGroup
import dev.vibecoder.folio.ui.components.ExpressiveConnectedOption
import dev.vibecoder.folio.ui.components.ExpressiveFontPickerSegment
import dev.vibecoder.folio.ui.components.ExpressiveSectionHeader
import dev.vibecoder.folio.ui.components.ExpressiveSettingsGroup
import dev.vibecoder.folio.ui.components.ExpressiveStepperSegment
import dev.vibecoder.folio.ui.components.ExpressiveSwitchSegment
import dev.vibecoder.folio.ui.components.ExpressiveThemeCardGrid
import dev.vibecoder.folio.ui.components.ExpressiveThemeCardOption
import dev.vibecoder.folio.ui.components.FolioModalBottomSheet
import dev.vibecoder.folio.ui.components.rememberOfflineBitmap
import dev.vibecoder.folio.ui.navigation.ReaderListsTab
import dev.vibecoder.folio.ui.theme.FolioAppTheme
import dev.vibecoder.folio.ui.theme.FolioTheme
import dev.vibecoder.folio.ui.theme.ReaderPalette
import dev.vibecoder.folio.ui.theme.ReaderPalettes
import kotlin.math.roundToInt

@Composable
fun ReaderTopToolbar(
    palette: ReaderPalette,
    isQuickSettingsOpen: Boolean,
    hasBookmarkOnPage: Boolean,
    onBack: () -> Unit,
    onOpenSearch: () -> Unit,
    onToggleQuickSettings: () -> Unit,
    onOpenLists: () -> Unit,
    onToggleBookmark: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(3.dp)
            .background(palette.overlayChromeSurface)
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
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    tint = palette.overlayIconTint,
                )
            }

            Spacer(Modifier.weight(1f))

            IconButton(onClick = onOpenSearch, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = stringResource(R.string.cd_reader_search),
                    tint = palette.overlayIconTint,
                )
            }
            IconButton(onClick = onToggleQuickSettings, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = Icons.Filled.Settings,
                    contentDescription = stringResource(R.string.cd_reader_settings),
                    tint = if (isQuickSettingsOpen) palette.brandOrange else palette.overlayIconTint,
                )
            }
            IconButton(onClick = onOpenLists, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.FormatListBulleted,
                    contentDescription = stringResource(R.string.cd_reader_lists),
                    tint = palette.overlayIconTint,
                )
            }
            IconButton(onClick = onToggleBookmark, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = if (hasBookmarkOnPage) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                    contentDescription = stringResource(R.string.cd_reader_bookmark),
                    tint = if (hasBookmarkOnPage) palette.brandOrange else palette.overlayIconTint,
                )
            }
        }
        HorizontalDivider(color = palette.divider)
    }
}

@Composable
fun ReaderBottomScrubber(
    palette: ReaderPalette,
    bookTitle: String,
    chapterTitle: String,
    currentPageOneBased: Int,
    totalPages: Int,
    pagesLeftInChapter: Int,
    returnToPageOneBased: Int?,
    onScrubToPage: (Int) -> Unit,
    onReturnToOriginPage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.fillMaxWidth(),
    ) {
        if (returnToPageOneBased != null && returnToPageOneBased != currentPageOneBased) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .padding(bottom = 10.dp)
                    .height(40.dp)
                    .shadow(4.dp, RoundedCornerShape(20.dp))
                    .clip(RoundedCornerShape(20.dp))
                    .background(palette.overlayChromeSurface)
                    .border(1.dp, palette.brandOrange, RoundedCornerShape(20.dp))
                    .clickable(onClick = onReturnToOriginPage)
                    .padding(horizontal = 18.dp),
            ) {
                Text(
                    text = stringResource(R.string.reader_return_to_page, returnToPageOneBased),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.brandOrange,
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.overlayChromeSurface)
                .navigationBarsPadding(),
        ) {
            HorizontalDivider(color = palette.divider)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = bookTitle,
                        fontSize = 14.sp,
                        color = palette.overlayPrimaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = stringResource(R.string.reader_page_of_total, currentPageOneBased, totalPages),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.overlayPrimaryText,
                    )
                }

                Spacer(Modifier.height(4.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = chapterTitle,
                        fontSize = 13.sp,
                        color = palette.runningHeader,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = stringResource(R.string.reader_pages_left_chapter, pagesLeftInChapter),
                        fontSize = 13.sp,
                        color = palette.runningHeader,
                    )
                }

                if (totalPages > 1) {
                    Spacer(Modifier.height(4.dp))
                    LitResThinSlider(
                        value = currentPageOneBased.toFloat(),
                        onValueChange = { onScrubToPage(it.roundToInt().coerceIn(1, totalPages)) },
                        valueRange = 1f..totalPages.toFloat(),
                        activeColor = palette.overlayIconTint,
                        inactiveColor = palette.divider,
                        thumbColor = palette.overlayIconTint,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun LitResThinSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    activeColor: Color,
    inactiveColor: Color,
    thumbColor: Color,
    modifier: Modifier = Modifier,
) {
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
    val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(44.dp)
            .pointerInput(valueRange, onValueChange) {
                detectTapGestures { pos ->
                    val padPx = 8.dp.toPx()
                    val usable = (size.width - padPx * 2f).coerceAtLeast(1f)
                    val f = ((pos.x - padPx) / usable).coerceIn(0f, 1f)
                    onValueChange(valueRange.start + f * span)
                }
            }
            .pointerInput(valueRange, onValueChange) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    val padPx = 8.dp.toPx()
                    val usable = (size.width - padPx * 2f).coerceAtLeast(1f)
                    val f = ((change.position.x - padPx) / usable).coerceIn(0f, 1f)
                    onValueChange(valueRange.start + f * span)
                }
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val padPx = 8.dp.toPx()
            val usable = (size.width - padPx * 2f).coerceAtLeast(1f)
            val cy = size.height / 2f
            val thumbX = padPx + fraction * usable
            val trackStroke = 2.dp.toPx()
            val thumbRadius = 7.dp.toPx()

            drawLine(
                color = inactiveColor,
                start = Offset(padPx, cy),
                end = Offset(size.width - padPx, cy),
                strokeWidth = trackStroke,
                cap = androidx.compose.ui.graphics.StrokeCap.Round,
            )
            if (thumbX > padPx) {
                drawLine(
                    color = activeColor,
                    start = Offset(padPx, cy),
                    end = Offset(thumbX, cy),
                    strokeWidth = trackStroke,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round,
                )
            }
            drawCircle(
                color = thumbColor,
                radius = thumbRadius,
                center = Offset(thumbX, cy),
            )
        }
    }
}

/**
 * 1:1 LitRes Compact Quick Settings Bottom Panel (matches ref_06_reader_settings.png).
 */
@Composable
fun ReaderQuickSettingsPanel(
    palette: ReaderPalette,
    settings: ReaderSettings,
    availableFonts: List<String>,
    onUpdateSettings: ((ReaderSettings) -> ReaderSettings) -> Unit,
    onOpenFullSettings: () -> Unit,
    modifier: Modifier = Modifier,
    showPublisherTypographyToggle: Boolean = false,
    resolveFontFamily: ((String) -> FontFamily)? = null,
) {
    var fontDropdownOpen by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(8.dp)
            .background(palette.overlayChromeSurface)
            .navigationBarsPadding(),
    ) {
        HorizontalDivider(color = palette.divider)

        // Row 1: #FF5500 sun icon + thin LitRes circular-thumb brightness slider
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.WbSunny,
                contentDescription = null,
                tint = palette.brandOrange,
                modifier = Modifier.size(24.dp),
            )
            Spacer(Modifier.width(14.dp))
            LitResThinSlider(
                value = settings.customBrightness,
                onValueChange = { value ->
                    onUpdateSettings {
                        it.copy(useSystemBrightness = false, customBrightness = value.coerceIn(0.02f, 1f))
                    }
                },
                valueRange = 0.02f..1f,
                activeColor = palette.overlayIconTint,
                inactiveColor = palette.divider,
                thumbColor = palette.overlayIconTint,
                modifier = Modifier.weight(1f),
            )
        }

        HorizontalDivider(color = palette.divider)

        // Row 2: Use system brightness + #FF5500 switch
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .clickable { onUpdateSettings { it.copy(useSystemBrightness = !it.useSystemBrightness) } }
                .padding(horizontal = 16.dp),
        ) {
            Text(
                text = stringResource(R.string.settings_use_system_brightness),
                fontSize = 15.sp,
                color = palette.overlayPrimaryText,
                modifier = Modifier.weight(1f),
            )
            ReaderSwitch(
                checked = settings.useSystemBrightness,
                onCheckedChange = { checked -> onUpdateSettings { it.copy(useSystemBrightness = checked) } },
                palette = palette,
            )
        }

        HorizontalDivider(color = palette.divider)

        // Row 3: 3 equal-width theme buttons (White / Sepia / Black) with #FF5500 1.5dp border + check
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            QuickThemePresetButton(
                label = stringResource(R.string.theme_white),
                bg = Color(0xFFFFFFFF),
                fg = Color(0xFF000000),
                selected = settings.theme == ReaderThemePreset.LIGHT,
                accent = palette.brandOrange,
                onClick = { onUpdateSettings { it.copy(theme = ReaderThemePreset.LIGHT) } },
                modifier = Modifier.weight(1f),
            )
            QuickThemePresetButton(
                label = stringResource(R.string.theme_sepia),
                bg = Color(0xFFF9F2E2),
                fg = Color(0xFF54381E),
                selected = settings.theme == ReaderThemePreset.SEPIA,
                accent = palette.brandOrange,
                onClick = { onUpdateSettings { it.copy(theme = ReaderThemePreset.SEPIA) } },
                modifier = Modifier.weight(1f),
            )
            QuickThemePresetButton(
                label = stringResource(R.string.theme_black),
                bg = Color(0xFF000000),
                fg = Color(0xFFFFFFFF),
                selected = settings.theme == ReaderThemePreset.DARK,
                accent = palette.brandOrange,
                onClick = { onUpdateSettings { it.copy(theme = ReaderThemePreset.DARK) } },
                modifier = Modifier.weight(1f),
            )
        }

        HorizontalDivider(color = palette.divider)

        // Row 4: Font size + numeric value + [-] / [+] steppers
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp)
                .padding(horizontal = 16.dp),
        ) {
            Text(
                text = stringResource(R.string.settings_font_size),
                fontSize = 15.sp,
                color = palette.overlayPrimaryText,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = settings.fontSizeSp.toString(),
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = palette.overlayPrimaryText,
                modifier = Modifier.padding(end = 12.dp),
            )
            StepperButton(
                icon = Icons.Filled.Remove,
                contentDesc = stringResource(R.string.cd_decrease),
                fill = palette.stepperFill,
                tint = palette.overlayPrimaryText,
                onClick = { onUpdateSettings { it.copy(fontSizeSp = (it.fontSizeSp - 1).coerceAtLeast(12)) } },
            )
            Spacer(Modifier.width(8.dp))
            StepperButton(
                icon = Icons.Filled.Add,
                contentDesc = stringResource(R.string.cd_increase),
                fill = palette.stepperFill,
                tint = palette.overlayPrimaryText,
                onClick = { onUpdateSettings { it.copy(fontSizeSp = (it.fontSizeSp + 1).coerceAtMost(36)) } },
            )
        }

        HorizontalDivider(color = palette.divider)

        // Row 5: Font family selector
        Box(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .clickable { fontDropdownOpen = true }
                    .padding(horizontal = 16.dp),
            ) {
                Text(
                    text = stringResource(R.string.settings_font_family),
                    fontSize = 15.sp,
                    color = palette.overlayPrimaryText,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = settings.fontFamily,
                    fontFamily = resolveFontFamily?.invoke(settings.fontFamily),
                    fontSize = 15.sp,
                    color = palette.overlayPrimaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 220.dp),
                )
                Spacer(Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = null,
                    tint = palette.overlayIconTint,
                    modifier = Modifier.size(20.dp),
                )
            }

            DropdownMenu(
                expanded = fontDropdownOpen,
                onDismissRequest = { fontDropdownOpen = false },
                modifier = Modifier
                    .heightIn(max = 360.dp)
                    .background(palette.overlayChromeSurface),
            ) {
                availableFonts.forEach { family ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = family,
                                fontFamily = resolveFontFamily?.invoke(family),
                                color = if (family == settings.fontFamily) palette.brandOrange else palette.overlayPrimaryText,
                                fontWeight = if (family == settings.fontFamily) FontWeight.Bold else FontWeight.Normal,
                            )
                        },
                        onClick = {
                            onUpdateSettings { it.copy(fontFamily = family) }
                            fontDropdownOpen = false
                        },
                    )
                }
            }
        }

        HorizontalDivider(color = palette.divider)

        if (showPublisherTypographyToggle) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .clickable { onUpdateSettings { it.copy(usePublisherTypography = !it.usePublisherTypography) } }
                    .padding(horizontal = 16.dp),
            ) {
                Text(
                    text = stringResource(R.string.settings_publisher_typography),
                    fontSize = 15.sp,
                    color = palette.overlayPrimaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                ReaderSwitch(
                    checked = settings.usePublisherTypography,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(usePublisherTypography = checked) } },
                    palette = palette,
                )
            }

            HorizontalDivider(color = palette.divider)
        }

        // Row 6: Vertical scroll toggle
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .clickable { onUpdateSettings { it.copy(verticalScroll = !it.verticalScroll) } }
                .padding(horizontal = 16.dp),
        ) {
            Text(
                text = stringResource(R.string.settings_vertical_scroll),
                fontSize = 15.sp,
                color = palette.overlayPrimaryText,
                modifier = Modifier.weight(1f),
            )
            ReaderSwitch(
                checked = settings.verticalScroll,
                onCheckedChange = { checked -> onUpdateSettings { it.copy(verticalScroll = checked) } },
                palette = palette,
            )
        }

        HorizontalDivider(color = palette.divider)

        // Row 7: Centered #FF5500 "All settings" ("Все настройки") link
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .clickable(onClick = onOpenFullSettings),
        ) {
            Text(
                text = stringResource(R.string.settings_all_settings),
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.brandOrange,
            )
        }
    }
}

@Composable
private fun ReaderSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    palette: ReaderPalette,
    modifier: Modifier = Modifier,
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        thumbContent = if (checked) {
            {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    modifier = Modifier.size(SwitchDefaults.IconSize),
                )
            }
        } else {
            null
        },
        colors = SwitchDefaults.colors(
            checkedThumbColor = Color.White,
            checkedTrackColor = palette.brandOrange,
            checkedIconColor = palette.brandOrange,
            checkedBorderColor = Color.Transparent,
            uncheckedThumbColor = palette.switchUncheckedThumb,
            uncheckedTrackColor = palette.switchUncheckedTrack,
            uncheckedBorderColor = palette.switchUncheckedBorder,
        ),
    )
}

@Composable
private fun QuickThemePresetButton(
    label: String,
    bg: Color,
    fg: Color,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(6.dp)
    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .height(48.dp)
            .clip(shape)
            .background(bg)
            .border(
                width = if (selected) 1.5.dp else 0.8.dp,
                color = if (selected) accent else Color(0x33000000),
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
    ) {
        if (selected) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(4.dp))
        }
        Text(
            text = label,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun StepperButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDesc: String,
    fill: Color,
    tint: Color,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(width = 64.dp, height = 48.dp)
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(6.dp))
                .background(fill),
        ) {
            Icon(icon, contentDescription = contentDesc, tint = tint, modifier = Modifier.size(20.dp))
        }
    }
}

/**
 * Full Reader Settings Screen ("Все настройки") styled in Material 3 Expressive
 * (app Light/Dark/E-Ink tonal hierarchy) with a live miniature book-page preview card
 * that renders the active ReaderPalette (including Sepia) and typography in real time.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FullReaderSettingsOverlay(
    palette: ReaderPalette,
    settings: ReaderSettings,
    availableFonts: List<String>,
    onUpdateSettings: ((ReaderSettings) -> ReaderSettings) -> Unit,
    onImportCustomFont: () -> Unit,
    onResetSettings: () -> Unit,
    onClose: () -> Unit,
    resolveFontFamily: ((String) -> FontFamily)? = null,
) {
    val colors = FolioTheme.colors
    var showResetConfirm by remember { mutableStateOf(false) }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            containerColor = colors.expressiveCardContainer,
            titleContentColor = colors.contentPrimary,
            textContentColor = colors.contentSecondary,
            title = { Text(text = stringResource(R.string.confirm_reset_settings_title)) },
            text = { Text(text = stringResource(R.string.confirm_reset_settings_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onResetSettings()
                        showResetConfirm = false
                    },
                ) {
                    Text(
                        text = stringResource(R.string.action_reset),
                        color = colors.errorDanger,
                        fontWeight = FontWeight.Bold,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) {
                    Text(
                        text = stringResource(R.string.action_cancel),
                        color = colors.contentPrimary,
                    )
                }
            },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.expressiveSettingsCanvas)
            .pointerInput(Unit) { detectTapGestures { } }
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        // M3 Expressive Top Bar
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .padding(horizontal = 8.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(48.dp)
                    .padding(4.dp)
                    .clip(CircleShape)
                    .then(
                        if (colors.isEink) {
                            Modifier.border(1.dp, colors.borderOutline, CircleShape)
                        } else {
                            Modifier
                        },
                    )
                    .background(colors.expressiveCardContainer)
                    .clickable(onClick = onClose),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    tint = colors.contentPrimary,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.full_settings_title),
                fontSize = 22.sp,
                lineHeight = 28.sp,
                fontWeight = FontWeight.Bold,
                color = colors.contentPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isTwoPaneLandscape = maxWidth >= 640.dp
            val pinPreviewTop = !isTwoPaneLandscape && maxHeight >= 580.dp

            if (isTwoPaneLandscape) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .weight(0.42f)
                            .padding(top = 4.dp, bottom = 16.dp),
                    ) {
                        ReaderLivePreviewCard(
                            palette = palette,
                            settings = settings,
                            resolveFontFamily = resolveFontFamily,
                        )
                    }
                    FullReaderSettingsScrollContent(
                        palette = palette,
                        settings = settings,
                        availableFonts = availableFonts,
                        resolveFontFamily = resolveFontFamily,
                        includeInlinePreview = false,
                        onUpdateSettings = onUpdateSettings,
                        onImportCustomFont = onImportCustomFont,
                        onRequestReset = { showResetConfirm = true },
                        modifier = Modifier.weight(0.58f),
                    )
                }
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    if (pinPreviewTop) {
                        ReaderLivePreviewCard(
                            palette = palette,
                            settings = settings,
                            resolveFontFamily = resolveFontFamily,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 8.dp),
                        )
                    }
                    FullReaderSettingsScrollContent(
                        palette = palette,
                        settings = settings,
                        availableFonts = availableFonts,
                        resolveFontFamily = resolveFontFamily,
                        includeInlinePreview = !pinPreviewTop,
                        onUpdateSettings = onUpdateSettings,
                        onImportCustomFont = onImportCustomFont,
                        onRequestReset = { showResetConfirm = true },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/**
 * Hero M3 Expressive container (28dp CornerExtraLarge outer, 12dp padding -> 16dp CornerLarge optical nested page)
 * rendering the actual reader page background (e.g. Sepia #F9F2E2), running header, justified/hyphenated sample
 * text, 2-column mode, and bottom micro-progress bar live.
 */
@Composable
private fun ReaderLivePreviewCard(
    palette: ReaderPalette,
    settings: ReaderSettings,
    resolveFontFamily: ((String) -> FontFamily)?,
    modifier: Modifier = Modifier,
) {
    val colors = FolioTheme.colors
    val outerShape = RoundedCornerShape(28.dp)
    val innerPageShape = RoundedCornerShape(16.dp)
    val formattedSpacing = "${(settings.lineSpacingMultiplier * 10).roundToInt() / 10f}"
    val bookFont = resolveFontFamily?.invoke(settings.fontFamily) ?: FontFamily.Serif
    val sampleText = stringResource(R.string.settings_preview_sample_text)
    val previewFontSp = settings.fontSizeSp.coerceIn(12, 26)
    val previewLineHeightSp = (previewFontSp * settings.lineSpacingMultiplier).sp
    val previewHorizPad = (settings.sideMarginDp * 0.55f).coerceIn(6f, 26f).dp

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(outerShape)
            .border(
                width = 1.dp,
                color = if (colors.isEink) colors.borderOutline else colors.borderOutline.copy(alpha = 0.65f),
                shape = outerShape,
            )
            .background(colors.expressiveCardContainer)
            .padding(12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
        ) {
            Text(
                text = stringResource(R.string.settings_preview_label),
                fontSize = 12.sp,
                lineHeight = 16.sp,
                letterSpacing = 0.4.sp,
                fontWeight = FontWeight.Bold,
                color = colors.contentSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(colors.expressiveControlFill)
                    .padding(horizontal = 10.dp, vertical = 3.dp),
            ) {
                Text(
                    text = "${settings.fontFamily} • " + stringResource(
                        R.string.settings_preview_meta,
                        settings.fontSizeSp,
                        formattedSpacing,
                    ),
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.contentPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        // Nested live book page surface (uses active ReaderPalette: Sepia / Light / Grey / Dark / Custom)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(innerPageShape)
                .border(1.dp, palette.divider, innerPageShape)
                .background(palette.pageBackground),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = previewHorizPad,
                        end = previewHorizPad,
                        top = 10.dp,
                        bottom = 10.dp,
                    ),
            ) {
                AnimatedVisibility(visible = settings.showBookTitle) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.settings_preview_book_title),
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                            color = palette.runningHeader,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.reader_pages_left_chapter, 4),
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                            color = palette.runningHeader,
                        )
                    }
                }

                val sampleStyle = TextStyle(
                    fontFamily = bookFont,
                    fontSize = previewFontSp.sp,
                    lineHeight = previewLineHeightSp,
                    color = palette.bodyText,
                    textAlign = if (settings.justified) TextAlign.Justify else TextAlign.Start,
                    textIndent = TextIndent(firstLine = (previewFontSp * 0.85f).sp),
                    hyphens = if (settings.hyphenation) Hyphens.Auto else Hyphens.None,
                    lineBreak = LineBreak.Paragraph,
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                )

                if (settings.twoColumns) {
                    val splitAt = sampleText.indexOf(' ', sampleText.length / 2).takeIf { it > 0 } ?: (sampleText.length / 2)
                    val colLeft = sampleText.substring(0, splitAt).trim()
                    val colRight = sampleText.substring(splitAt).trim()
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = colLeft,
                            style = sampleStyle,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = colRight,
                            style = sampleStyle.copy(textIndent = TextIndent.None),
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                } else {
                    Text(
                        text = sampleText,
                        style = sampleStyle,
                        maxLines = if (previewFontSp >= 22) 3 else 4,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            if (settings.showProgressBar) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .background(palette.divider),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.42f)
                            .fillMaxHeight()
                            .background(palette.runningHeader),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FullReaderSettingsScrollContent(
    palette: ReaderPalette,
    settings: ReaderSettings,
    availableFonts: List<String>,
    resolveFontFamily: ((String) -> FontFamily)?,
    includeInlinePreview: Boolean,
    onUpdateSettings: ((ReaderSettings) -> ReaderSettings) -> Unit,
    onImportCustomFont: () -> Unit,
    onRequestReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = FolioTheme.colors
    var showFontSheet by remember { mutableStateOf(false) }

    if (showFontSheet) {
        ReaderFontPickerBottomSheet(
            availableFonts = availableFonts,
            selectedFont = settings.fontFamily,
            resolveFontFamily = resolveFontFamily,
            onSelectFont = { family ->
                onUpdateSettings { it.copy(fontFamily = family) }
                showFontSheet = false
            },
            onImportCustomFont = {
                showFontSheet = false
                onImportCustomFont()
            },
            onDismiss = { showFontSheet = false },
        )
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
    ) {
        if (includeInlinePreview) {
            ReaderLivePreviewCard(
                palette = palette,
                settings = settings,
                resolveFontFamily = resolveFontFamily,
            )
        }

        // Section 1: Colors & Brightness + 10x10 Custom Swatches
        ExpressiveSectionHeader(stringResource(R.string.settings_section_colors))
        val colorSegmentCount = if (settings.theme == ReaderThemePreset.CUSTOM) 4 else 3
        ExpressiveSettingsGroup {
            // Segment 0: Screen brightness slider
            ExpressiveCardSegment(index = 0, count = colorSegmentCount) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.WbSunny,
                            contentDescription = null,
                            tint = if (colors.isEink) colors.actionPrimary else colors.brandAccent,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.settings_brightness_label),
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.contentPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = stringResource(
                                R.string.brightness_percent,
                                (settings.customBrightness * 100).roundToInt(),
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (settings.useSystemBrightness) colors.contentTertiary else colors.actionPrimary,
                        )
                    }
                    Slider(
                        value = settings.customBrightness,
                        onValueChange = { value ->
                            onUpdateSettings {
                                it.copy(useSystemBrightness = false, customBrightness = value.coerceIn(0.02f, 1f))
                            }
                        },
                        valueRange = 0.02f..1f,
                        colors = SliderDefaults.colors(
                            thumbColor = if (colors.isEink) colors.actionPrimary else colors.brandAccent,
                            activeTrackColor = if (colors.isEink) colors.actionPrimary else colors.brandAccent,
                            inactiveTrackColor = colors.expressiveControlFill,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            // Segment 1: Use system brightness toggle
            ExpressiveSwitchSegment(
                index = 1,
                count = colorSegmentCount,
                label = stringResource(R.string.settings_use_system_brightness),
                checked = settings.useSystemBrightness,
                onCheckedChange = { checked -> onUpdateSettings { it.copy(useSystemBrightness = checked) } },
            )

            // Segment 2: Page color theme 3x2 visual paper-card grid
            ExpressiveCardSegment(index = 2, count = colorSegmentCount) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                ) {
                    Text(
                        text = stringResource(R.string.settings_theme_label),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = colors.contentSecondary,
                    )
                    val customBg = Color(FolioCustomSwatches.backgrounds.getOrElse(settings.customBgIndex) { 0xFFF0EAD9L })
                    val customFg = Color(FolioCustomSwatches.fontColors.getOrElse(settings.customFontColorIndex) { 0xFF000000L })
                    ExpressiveThemeCardGrid(
                        options = listOf(
                            ExpressiveThemeCardOption(
                                value = ReaderThemePreset.SYSTEM,
                                label = stringResource(R.string.app_theme_system_short),
                                paperBackground = colors.expressiveControlFill,
                                paperForeground = colors.contentPrimary,
                                badgeIcon = Icons.Filled.BrightnessAuto,
                            ),
                            ExpressiveThemeCardOption(
                                value = ReaderThemePreset.LIGHT,
                                label = stringResource(R.string.theme_white),
                                paperBackground = Color(0xFFFFFFFF),
                                paperForeground = Color(0xFF13192E),
                            ),
                            ExpressiveThemeCardOption(
                                value = ReaderThemePreset.SEPIA,
                                label = stringResource(R.string.theme_sepia),
                                paperBackground = Color(0xFFF9F2E2),
                                paperForeground = Color(0xFF54381E),
                            ),
                            ExpressiveThemeCardOption(
                                value = ReaderThemePreset.GREY,
                                label = stringResource(R.string.theme_grey),
                                paperBackground = Color(0xFF4A4A4C),
                                paperForeground = Color(0xFFECECEC),
                            ),
                            ExpressiveThemeCardOption(
                                value = ReaderThemePreset.DARK,
                                label = stringResource(R.string.theme_black),
                                paperBackground = Color(0xFF000000),
                                paperForeground = Color(0xFFE2E4EA),
                            ),
                            ExpressiveThemeCardOption(
                                value = ReaderThemePreset.CUSTOM,
                                label = stringResource(R.string.theme_custom_short),
                                paperBackground = customBg,
                                paperForeground = customFg,
                                badgeIcon = Icons.Filled.Palette,
                            ),
                        ),
                        selectedValue = settings.theme,
                        specimenText = stringResource(R.string.font_picker_badge_aa),
                        onSelect = { preset -> onUpdateSettings { it.copy(theme = preset) } },
                    )
                }
            }

            // Optional Segment 3: Custom 10x10 Swatches
            if (settings.theme == ReaderThemePreset.CUSTOM) {
                ExpressiveCardSegment(index = 3, count = colorSegmentCount) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.settings_custom_bg_label),
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.contentSecondary,
                        )
                        SwatchRow10(
                            swatches = FolioCustomSwatches.backgrounds,
                            selectedIndex = settings.customBgIndex,
                            accent = if (colors.isEink) colors.actionPrimary else colors.brandAccent,
                            isEink = colors.isEink,
                            onSelect = { idx -> onUpdateSettings { it.copy(customBgIndex = idx) } },
                        )

                        Spacer(Modifier.height(2.dp))

                        Text(
                            text = stringResource(R.string.settings_custom_fg_label),
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.contentSecondary,
                        )
                        SwatchRow10(
                            swatches = FolioCustomSwatches.fontColors,
                            selectedIndex = settings.customFontColorIndex,
                            accent = if (colors.isEink) colors.actionPrimary else colors.brandAccent,
                            isEink = colors.isEink,
                            onSelect = { idx -> onUpdateSettings { it.copy(customFontColorIndex = idx) } },
                        )
                    }
                }
            }
        }

        // Section 2: Text & Layout (8 segments — font import lives right inside the Font Picker sheet too)
        ExpressiveSectionHeader(stringResource(R.string.settings_section_text))
        val textSegmentCount = 8
        ExpressiveSettingsGroup {
            // Segment 0: Expressive Font Picker row -> opens Modal Bottom Sheet with live font specimens
            ExpressiveFontPickerSegment(
                index = 0,
                count = textSegmentCount,
                label = stringResource(R.string.settings_font_family),
                selectedFontName = settings.fontFamily,
                selectedFontFamily = resolveFontFamily?.invoke(settings.fontFamily),
                specimenBadge = stringResource(R.string.font_picker_badge_aa),
                onClick = { showFontSheet = true },
            )

            // Segment 1: Font size 12..36 sp
            ExpressiveStepperSegment(
                index = 1,
                count = textSegmentCount,
                label = stringResource(R.string.settings_font_size),
                valueText = settings.fontSizeSp.toString(),
                decreaseContentDesc = stringResource(R.string.cd_decrease),
                increaseContentDesc = stringResource(R.string.cd_increase),
                onDecrease = {
                    onUpdateSettings { it.copy(fontSizeSp = (it.fontSizeSp - 1).coerceAtLeast(12)) }
                },
                onIncrease = {
                    onUpdateSettings { it.copy(fontSizeSp = (it.fontSizeSp + 1).coerceAtMost(36)) }
                },
            )

            // Segment 2: Line spacing 1.0x .. 2.0x
            ExpressiveStepperSegment(
                index = 2,
                count = textSegmentCount,
                label = stringResource(R.string.settings_line_spacing),
                valueText = "${(settings.lineSpacingMultiplier * 10).roundToInt() / 10f}×",
                decreaseContentDesc = stringResource(R.string.cd_decrease),
                increaseContentDesc = stringResource(R.string.cd_increase),
                onDecrease = {
                    onUpdateSettings {
                        val next = ((it.lineSpacingMultiplier * 10).roundToInt() - 1).coerceAtLeast(10) / 10f
                        it.copy(lineSpacingMultiplier = next)
                    }
                },
                onIncrease = {
                    onUpdateSettings {
                        val next = ((it.lineSpacingMultiplier * 10).roundToInt() + 1).coerceAtMost(20) / 10f
                        it.copy(lineSpacingMultiplier = next)
                    }
                },
            )

            // Segment 3: Side margins — M3 Expressive Connected Button Group
            ExpressiveCardSegment(index = 3, count = textSegmentCount) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                ) {
                    Text(
                        text = stringResource(R.string.settings_side_margins),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = colors.contentSecondary,
                    )
                    ExpressiveConnectedButtonGroup(
                        options = listOf(
                            ExpressiveConnectedOption(SideMarginPreset.NARROW, stringResource(R.string.margin_narrow)),
                            ExpressiveConnectedOption(SideMarginPreset.STANDARD, stringResource(R.string.margin_standard)),
                            ExpressiveConnectedOption(SideMarginPreset.WIDE, stringResource(R.string.margin_wide)),
                            ExpressiveConnectedOption(SideMarginPreset.EXTRA_WIDE, stringResource(R.string.margin_extra_wide)),
                        ),
                        selectedValue = SideMarginPreset.fromDp(settings.sideMarginDp),
                        onSelect = { mPreset -> onUpdateSettings { it.copy(sideMarginDp = mPreset.dp) } },
                    )
                }
            }

            // Segments 4..6: Layout switches
            ExpressiveSwitchSegment(
                index = 4,
                count = textSegmentCount,
                label = stringResource(R.string.settings_justified),
                checked = settings.justified,
                onCheckedChange = { v -> onUpdateSettings { it.copy(justified = v) } },
            )
            ExpressiveSwitchSegment(
                index = 5,
                count = textSegmentCount,
                label = stringResource(R.string.settings_hyphenation),
                checked = settings.hyphenation,
                onCheckedChange = { v -> onUpdateSettings { it.copy(hyphenation = v) } },
            )
            ExpressiveSwitchSegment(
                index = 6,
                count = textSegmentCount,
                label = stringResource(R.string.settings_two_columns),
                checked = settings.twoColumns,
                onCheckedChange = { v -> onUpdateSettings { it.copy(twoColumns = v) } },
            )
            ExpressiveSwitchSegment(
                index = 7,
                count = textSegmentCount,
                label = stringResource(R.string.settings_publisher_typography),
                checked = settings.usePublisherTypography,
                onCheckedChange = { v -> onUpdateSettings { it.copy(usePublisherTypography = v) } },
            )
        }

        // Section 3: Reading Controls (8 segments)
        ExpressiveSectionHeader(stringResource(R.string.settings_section_controls))
        val controlsSegmentCount = 8
        ExpressiveSettingsGroup {
            ExpressiveCardSegment(index = 0, count = controlsSegmentCount) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                ) {
                    Text(
                        text = stringResource(R.string.settings_orientation),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = colors.contentSecondary,
                    )
                    ExpressiveConnectedButtonGroup(
                        options = listOf(
                            ExpressiveConnectedOption(
                                ScreenOrientationMode.AUTO,
                                stringResource(R.string.orientation_auto_short),
                                Icons.Filled.ScreenRotation,
                            ),
                            ExpressiveConnectedOption(
                                ScreenOrientationMode.PORTRAIT,
                                stringResource(R.string.orientation_portrait_short),
                                Icons.Filled.StayCurrentPortrait,
                            ),
                            ExpressiveConnectedOption(
                                ScreenOrientationMode.LANDSCAPE,
                                stringResource(R.string.orientation_landscape_short),
                                Icons.Filled.StayCurrentLandscape,
                            ),
                        ),
                        selectedValue = settings.orientation,
                        onSelect = { mode -> onUpdateSettings { it.copy(orientation = mode) } },
                    )
                }
            }

            ExpressiveSwitchSegment(
                index = 1,
                count = controlsSegmentCount,
                label = stringResource(R.string.settings_vertical_scroll),
                checked = settings.verticalScroll,
                onCheckedChange = { v -> onUpdateSettings { it.copy(verticalScroll = v) } },
            )

            ExpressiveCardSegment(index = 2, count = controlsSegmentCount) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                ) {
                    Text(
                        text = stringResource(R.string.settings_page_turn_mode),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = colors.contentSecondary,
                    )
                    ExpressiveConnectedButtonGroup(
                        options = listOf(
                            ExpressiveConnectedOption(
                                PageTurnMode.TAP_AND_SWIPE,
                                stringResource(R.string.turn_tap_and_swipe_short),
                            ),
                            ExpressiveConnectedOption(
                                PageTurnMode.TAP_ONLY,
                                stringResource(R.string.turn_tap_only_short),
                            ),
                            ExpressiveConnectedOption(
                                PageTurnMode.SWIPE_ONLY,
                                stringResource(R.string.turn_swipe_only_short),
                            ),
                        ),
                        selectedValue = settings.pageTurnMode,
                        onSelect = { mode -> onUpdateSettings { it.copy(pageTurnMode = mode) } },
                    )
                }
            }

            ExpressiveCardSegment(index = 3, count = controlsSegmentCount) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                ) {
                    Text(
                        text = stringResource(R.string.settings_page_animation),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = colors.contentSecondary,
                    )
                    ExpressiveConnectedButtonGroup(
                        options = listOf(
                            ExpressiveConnectedOption(
                                PageAnimationMode.SLIDE,
                                stringResource(R.string.anim_slide),
                                Icons.Filled.SwapHoriz,
                            ),
                            ExpressiveConnectedOption(
                                PageAnimationMode.CURL,
                                stringResource(R.string.anim_curl),
                                Icons.Filled.AutoStories,
                            ),
                            ExpressiveConnectedOption(
                                PageAnimationMode.NONE,
                                stringResource(R.string.anim_none_short),
                                Icons.Filled.Block,
                            ),
                        ),
                        selectedValue = settings.pageAnimation,
                        onSelect = { anim -> onUpdateSettings { it.copy(pageAnimation = anim) } },
                    )
                }
            }

            ExpressiveSwitchSegment(
                index = 4,
                count = controlsSegmentCount,
                label = stringResource(R.string.settings_invert_tap_zones),
                checked = settings.invertTapZones,
                onCheckedChange = { v -> onUpdateSettings { it.copy(invertTapZones = v) } },
            )
            ExpressiveSwitchSegment(
                index = 5,
                count = controlsSegmentCount,
                label = stringResource(R.string.settings_volume_keys),
                checked = settings.volumeKeyPaging,
                onCheckedChange = { v -> onUpdateSettings { it.copy(volumeKeyPaging = v) } },
            )
            ExpressiveSwitchSegment(
                index = 6,
                count = controlsSegmentCount,
                label = stringResource(R.string.settings_brightness_gesture),
                checked = settings.brightnessGesture,
                onCheckedChange = { v -> onUpdateSettings { it.copy(brightnessGesture = v) } },
            )
            ExpressiveSwitchSegment(
                index = 7,
                count = controlsSegmentCount,
                label = stringResource(R.string.settings_keep_screen_on),
                checked = settings.keepScreenOn,
                onCheckedChange = { v -> onUpdateSettings { it.copy(keepScreenOn = v) } },
            )
        }

        // Section 4: Show on Page (3 segments)
        ExpressiveSectionHeader(stringResource(R.string.settings_section_page_chrome))
        ExpressiveSettingsGroup {
            ExpressiveSwitchSegment(
                index = 0,
                count = 3,
                label = stringResource(R.string.settings_show_status_bar),
                checked = settings.showStatusBar,
                onCheckedChange = { v -> onUpdateSettings { it.copy(showStatusBar = v) } },
            )
            ExpressiveSwitchSegment(
                index = 1,
                count = 3,
                label = stringResource(R.string.settings_show_book_title),
                checked = settings.showBookTitle,
                onCheckedChange = { v -> onUpdateSettings { it.copy(showBookTitle = v) } },
            )
            ExpressiveSwitchSegment(
                index = 2,
                count = 3,
                label = stringResource(R.string.settings_show_progress_bar),
                checked = settings.showProgressBar,
                onCheckedChange = { v -> onUpdateSettings { it.copy(showProgressBar = v) } },
            )
        }

        // Expressive Reset Pill Button
        Spacer(Modifier.height(4.dp))
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .heightIn(min = 48.dp)
                .clip(CircleShape)
                .then(
                    if (colors.isEink) {
                        Modifier.border(1.dp, colors.borderOutline, CircleShape)
                    } else {
                        Modifier
                    },
                )
                .background(colors.expressiveCardContainer)
                .clickable(onClick = onRequestReset)
                .padding(horizontal = 22.dp, vertical = 10.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Refresh,
                contentDescription = null,
                tint = colors.errorDanger,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.settings_reset_all),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = colors.errorDanger,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReaderFontPickerBottomSheet(
    availableFonts: List<String>,
    selectedFont: String,
    resolveFontFamily: ((String) -> FontFamily)?,
    onSelectFont: (String) -> Unit,
    onImportCustomFont: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = FolioTheme.colors
    val sampleLine = stringResource(R.string.font_picker_sample)
    val accent = if (colors.isEink) colors.actionPrimary else colors.brandAccent

    FolioModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.expressiveSettingsCanvas,
        isDarkSurface = colors.isDark,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 580.dp)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
            ) {
                Text(
                    text = stringResource(R.string.settings_font_family),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = colors.contentPrimary,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(colors.expressiveControlFill)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = availableFonts.size.toString(),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.contentSecondary,
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(if (colors.isEink) 8.dp else 2.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
            ) {
                itemsIndexed(availableFonts, key = { _, name -> name }) { idx, family ->
                    val isSelected = family == selectedFont
                    val ff = resolveFontFamily?.invoke(family)
                    ExpressiveCardSegment(
                        index = idx,
                        count = availableFonts.size,
                        onClick = { onSelectFont(family) },
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    if (isSelected && !colors.isEink) {
                                        colors.actionSecondaryFill.copy(alpha = if (colors.isDark) 0.55f else 0.7f)
                                    } else {
                                        Color.Transparent
                                    },
                                )
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = family,
                                    fontFamily = ff,
                                    fontSize = 16.sp,
                                    lineHeight = 22.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSelected) accent else colors.contentPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = sampleLine,
                                    fontFamily = ff,
                                    fontSize = 14.sp,
                                    lineHeight = 19.sp,
                                    color = colors.contentSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(24.dp),
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .border(1.5.dp, colors.controlOutline, CircleShape),
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clip(CircleShape)
                    .then(
                        if (colors.isEink) {
                            Modifier.border(1.dp, colors.borderOutline, CircleShape)
                        } else {
                            Modifier
                        },
                    )
                    .background(colors.actionSecondaryFill)
                    .clickable(onClick = onImportCustomFont)
                    .padding(horizontal = 18.dp, vertical = 12.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.FontDownload,
                    contentDescription = null,
                    tint = if (colors.isDark) colors.contentPrimary else colors.actionPrimary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.profile_custom_fonts_row),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (colors.isDark) colors.contentPrimary else colors.actionPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SwatchRow10(
    swatches: List<Long>,
    selectedIndex: Int,
    accent: Color,
    isEink: Boolean = false,
    onSelect: (Int) -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        swatches.forEachIndexed { idx, hex ->
            val selected = idx == selectedIndex
            val swatchColor = Color(hex)
            val cornerRadius by animateDpAsState(
                targetValue = if (selected) 12.dp else 24.dp,
                animationSpec = if (isEink) snap<androidx.compose.ui.unit.Dp>() else spring(dampingRatio = 0.6f, stiffness = 800f),
                label = "swatchShapeMorph",
            )
            val shape = RoundedCornerShape(cornerRadius)
            val lum = swatchColor.red * 0.299f + swatchColor.green * 0.587f + swatchColor.blue * 0.114f
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(48.dp)
                    .padding(2.dp)
                    .clip(shape)
                    .background(swatchColor)
                    .border(
                        width = if (selected) 2.5.dp else 1.dp,
                        color = if (selected) accent else Color(0x55888888),
                        shape = shape,
                    )
                    .clickable { onSelect(idx) },
            ) {
                if (selected) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        tint = if (lum > 0.55f) Color(0xFF13192E) else Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

/**
 * 1:1 LitRes 3-Tab Full-Screen Sheet: ОГЛАВЛЕНИЕ | ЗАКЛАДКИ | ЦИТАТЫ (matches ref_07_reader_toc.png).
 */
@Composable
fun TocBookmarksQuotesOverlay(
    palette: ReaderPalette,
    initialTab: ReaderListsTab,
    toc: List<TocEntry>,
    tocPageNumbers: Map<Int, Int>,
    activeChapterIndex: Int,
    bookmarks: List<BookmarkItem>,
    quotes: List<QuoteNoteItem>,
    pageForLocator: (BookLocator) -> Int,
    onJumpToLocator: (BookLocator) -> Unit,
    onRenameBookmark: (BookmarkItem, String) -> Unit,
    onDeleteBookmark: (BookmarkItem) -> Unit,
    onEditQuote: (QuoteNoteItem) -> Unit,
    onDeleteQuote: (QuoteNoteItem) -> Unit,
    onExportQuotes: (markdown: Boolean) -> Unit,
    onClose: () -> Unit,
    bookTitleFirstPageEntry: String? = null,
    currentPageOneBased: Int = 1,
) {
    var activeTab by remember(initialTab) { mutableStateOf(initialTab) }
    var bookmarkBeingRenamed by remember { mutableStateOf<BookmarkItem?>(null) }

    bookmarkBeingRenamed?.let { bm ->
        var draftTitle by remember(bm) { mutableStateOf(bm.title) }
        AlertDialog(
            onDismissRequest = { bookmarkBeingRenamed = null },
            title = { Text(text = stringResource(R.string.action_rename)) },
            text = {
                OutlinedTextField(
                    value = draftTitle,
                    onValueChange = { draftTitle = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (draftTitle.isNotBlank()) onRenameBookmark(bm, draftTitle)
                        bookmarkBeingRenamed = null
                    },
                ) {
                    Text(text = stringResource(R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { bookmarkBeingRenamed = null }) {
                    Text(text = stringResource(R.string.action_cancel))
                }
            },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.overlayChromeSurface)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        // Top Tab Header Bar with 2.5dp #FF5500 active underline + [X] close button
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .padding(start = 12.dp, end = 4.dp),
        ) {
            listOf(
                ReaderListsTab.TOC to R.string.tab_toc,
                ReaderListsTab.BOOKMARKS to R.string.tab_bookmarks,
                ReaderListsTab.QUOTES to R.string.tab_quotes,
            ).forEach { (tab, labelRes) ->
                val selected = activeTab == tab
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .width(IntrinsicSize.Max)
                        .fillMaxHeight()
                        .clickable { activeTab = tab }
                        .padding(horizontal = 10.dp),
                ) {
                    Text(
                        text = stringResource(labelRes),
                        fontSize = 14.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) palette.bodyText else palette.overlayPrimaryText,
                    )
                    if (selected) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(2.5.dp)
                                .background(palette.brandOrange),
                        )
                    }
                }
            }

            Spacer(Modifier.weight(1f))

            IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = stringResource(R.string.action_close),
                    tint = palette.overlayIconTint,
                )
            }
        }

        HorizontalDivider(color = palette.divider)

        when (activeTab) {
            ReaderListsTab.TOC -> {
                if (toc.isEmpty() && bookTitleFirstPageEntry == null) {
                    EmptyReaderListMessage(stringResource(R.string.empty_toc), palette)
                } else {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        if (!bookTitleFirstPageEntry.isNullOrBlank()) {
                            item(key = "__book_title_row__") {
                                val isTitleActive = activeChapterIndex < 0 || currentPageOneBased == 1
                                Row(
                                    verticalAlignment = Alignment.Top,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(if (isTitleActive) palette.activeTocRowFill else palette.pageBackground.copy(alpha = 0.45f))
                                        .clickable {
                                            onJumpToLocator(BookLocator(0, 0, 0))
                                            onClose()
                                        }
                                        .padding(horizontal = 16.dp, vertical = 16.dp),
                                ) {
                                    Text(
                                        text = bookTitleFirstPageEntry,
                                        fontSize = 16.sp,
                                        lineHeight = 22.sp,
                                        color = if (isTitleActive) palette.brandOrange else palette.bodyText,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Text(
                                        text = 1.toString(),
                                        fontSize = 16.sp,
                                        color = if (isTitleActive) palette.brandOrange else palette.runningHeader,
                                    )
                                }
                                HorizontalDivider(color = palette.divider)
                            }
                        }
                        itemsIndexed(toc) { index, entry ->
                            val isActive = index == activeChapterIndex && (bookTitleFirstPageEntry == null || currentPageOneBased > 1)
                            val pageNum = tocPageNumbers[index] ?: 1
                            Row(
                                verticalAlignment = Alignment.Top,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(if (isActive) palette.activeTocRowFill else palette.pageBackground.copy(alpha = 0.45f))
                                    .clickable {
                                        onJumpToLocator(entry.locator)
                                        onClose()
                                    }
                                    .padding(
                                        start = (16 + entry.depth.coerceIn(0, 4) * 16).dp,
                                        end = 16.dp,
                                        top = 16.dp,
                                        bottom = 16.dp,
                                    ),
                            ) {
                                Text(
                                    text = entry.title,
                                    fontSize = 16.sp,
                                    lineHeight = 22.sp,
                                    color = if (isActive) palette.brandOrange else palette.bodyText,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    text = pageNum.toString(),
                                    fontSize = 16.sp,
                                    color = if (isActive) palette.brandOrange else palette.runningHeader,
                                )
                            }
                            HorizontalDivider(color = palette.divider)
                        }
                    }
                }
            }

            ReaderListsTab.BOOKMARKS -> {
                if (bookmarks.isEmpty()) {
                    EmptyReaderListMessage(stringResource(R.string.empty_bookmarks), palette)
                } else {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(bookmarks, key = { it.id }) { bm ->
                            val pageOneBased = pageForLocator(bm.locator) + 1
                            Row(
                                verticalAlignment = Alignment.Top,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onJumpToLocator(bm.locator)
                                        onClose()
                                    }
                                    .padding(start = 16.dp, end = 4.dp, top = 14.dp, bottom = 14.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Bookmark,
                                    contentDescription = null,
                                    tint = palette.brandOrange,
                                    modifier = Modifier.padding(top = 2.dp).size(20.dp),
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = bm.title,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.bodyText,
                                    )
                                    if (!bm.chapterTitle.isNullOrBlank()) {
                                        Text(
                                            text = bm.chapterTitle!!,
                                            fontSize = 12.sp,
                                            color = palette.runningHeader,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (bm.snippet.isNotBlank()) {
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = bm.snippet,
                                            fontSize = 14.sp,
                                            color = palette.overlayPrimaryText,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                Text(
                                    text = pageOneBased.toString(),
                                    fontSize = 14.sp,
                                    color = palette.runningHeader,
                                    modifier = Modifier.padding(top = 2.dp, end = 4.dp),
                                )
                                IconButton(onClick = { bookmarkBeingRenamed = bm }, modifier = Modifier.size(48.dp)) {
                                    Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.action_rename), tint = palette.overlayIconTint, modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { onDeleteBookmark(bm) }, modifier = Modifier.size(48.dp)) {
                                    Icon(Icons.Filled.DeleteOutline, contentDescription = stringResource(R.string.action_delete), tint = palette.overlayIconTint, modifier = Modifier.size(18.dp))
                                }
                            }
                            HorizontalDivider(color = palette.divider)
                        }
                    }
                }
            }

            ReaderListsTab.QUOTES -> {
                if (quotes.isEmpty()) {
                    EmptyReaderListMessage(stringResource(R.string.empty_quotes), palette)
                } else {
                    Column(modifier = Modifier.fillMaxSize()) {
                        val grouped = remember(quotes) { quotes.groupBy { it.chapterTitle.orEmpty() } }
                        LazyColumn(
                            contentPadding = PaddingValues(bottom = 16.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            grouped.forEach { (chapter, chapterQuotes) ->
                                if (chapter.isNotBlank()) {
                                    item {
                                        Text(
                                            text = chapter,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = palette.runningHeader,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .background(palette.activeTocRowFill.copy(alpha = 0.5f))
                                                .padding(horizontal = 16.dp, vertical = 8.dp),
                                        )
                                    }
                                }
                                items(chapterQuotes, key = { it.id }) { q ->
                                    val pageOneBased = pageForLocator(q.startLocator) + 1
                                    Row(
                                        verticalAlignment = Alignment.Top,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                onJumpToLocator(q.startLocator)
                                                onClose()
                                            }
                                            .padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(4.dp)
                                                .height(52.dp)
                                                .clip(RoundedCornerShape(2.dp))
                                                .background(Color(q.colorHex)),
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = q.selectedText,
                                                fontSize = 15.sp,
                                                lineHeight = 21.sp,
                                                color = palette.bodyText,
                                            )
                                            if (!q.noteText.isNullOrBlank()) {
                                                Spacer(Modifier.height(6.dp))
                                                Text(
                                                    text = q.noteText!!,
                                                    fontSize = 13.sp,
                                                    color = palette.brandOrange,
                                                )
                                            }
                                            Spacer(Modifier.height(4.dp))
                                            Text(
                                                text = stringResource(R.string.bookmark_default_title, pageOneBased),
                                                fontSize = 12.sp,
                                                color = palette.runningHeader,
                                            )
                                        }
                                        IconButton(onClick = { onEditQuote(q) }, modifier = Modifier.size(48.dp)) {
                                            Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.action_edit_note), tint = palette.overlayIconTint, modifier = Modifier.size(18.dp))
                                        }
                                        IconButton(onClick = { onDeleteQuote(q) }, modifier = Modifier.size(48.dp)) {
                                            Icon(Icons.Filled.DeleteOutline, contentDescription = stringResource(R.string.action_delete), tint = palette.overlayIconTint, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                    HorizontalDivider(color = palette.divider)
                                }
                            }
                        }

                        // Export All Quotes footer
                        HorizontalDivider(color = palette.divider)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(palette.brandOrange)
                                    .clickable { onExportQuotes(true) },
                            ) {
                                Text(
                                    text = stringResource(R.string.export_format_markdown),
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                )
                            }
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .border(1.dp, palette.brandOrange, RoundedCornerShape(12.dp))
                                    .clickable { onExportQuotes(false) },
                            ) {
                                Text(
                                    text = stringResource(R.string.export_format_txt),
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.brandOrange,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyReaderListMessage(message: String, palette: ReaderPalette) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
    ) {
        Text(
            text = message,
            fontSize = 15.sp,
            textAlign = TextAlign.Center,
            color = palette.runningHeader,
        )
    }
}

/**
 * Selection & Highlight / Note / Copy / Share / Offline Dictionary (ACTION_PROCESS_TEXT) Bottom Sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TextSelectionHighlightSheet(
    palette: ReaderPalette,
    fullBlockText: String,
    initialStartOffset: Int,
    initialEndOffset: Int,
    existingNote: String? = null,
    initialColorHex: Long = FolioCustomSwatches.quoteHighlights.first(),
    onSaveHighlight: (startOffset: Int, endOffset: Int, selectedText: String, colorHex: Long, note: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val maxLen = fullBlockText.length.coerceAtLeast(1)
    var rangeStart by remember(fullBlockText, initialStartOffset) {
        mutableIntStateOf(initialStartOffset.coerceIn(0, maxLen - 1))
    }
    var rangeEnd by remember(fullBlockText, initialEndOffset) {
        mutableIntStateOf(initialEndOffset.coerceIn((rangeStart + 1).coerceAtMost(maxLen), maxLen))
    }
    var selectedColor by remember { mutableLongStateOf(initialColorHex) }
    var noteDraft by remember { mutableStateOf(existingNote.orEmpty()) }
    var showNoteField by remember { mutableStateOf(!existingNote.isNullOrBlank()) }

    val selectedSubstring = remember(fullBlockText, rangeStart, rangeEnd) {
        if (fullBlockText.isEmpty()) "" else fullBlockText.substring(rangeStart, rangeEnd).trim()
    }

    FolioModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.overlayChromeSurface,
        isDarkSurface = palette.isDarkCanvas,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
        ) {
            Text(
                text = stringResource(R.string.selection_sheet_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = palette.overlayPrimaryText,
            )

            // Selected quote preview with live highlight swatch color
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(selectedColor).copy(alpha = 0.25f))
                    .padding(12.dp),
            ) {
                Text(
                    text = selectedSubstring,
                    fontSize = 15.sp,
                    lineHeight = 21.sp,
                    color = palette.bodyText,
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Draggable teardrop handle range refinement sliders when block has multiple words
            if (fullBlockText.length > 16) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Slider(
                        value = rangeStart.toFloat(),
                        onValueChange = { v ->
                            val nextS = v.roundToInt().coerceIn(0, (rangeEnd - 1).coerceAtLeast(0))
                            rangeStart = nextS
                        },
                        valueRange = 0f..(maxLen - 1).toFloat(),
                        colors = SliderDefaults.colors(thumbColor = palette.brandOrange, activeTrackColor = palette.brandOrange),
                        modifier = Modifier.weight(1f),
                    )
                    Slider(
                        value = rangeEnd.toFloat(),
                        onValueChange = { v ->
                            val nextE = v.roundToInt().coerceIn((rangeStart + 1).coerceAtMost(maxLen), maxLen)
                            rangeEnd = nextE
                        },
                        valueRange = 1f..maxLen.toFloat(),
                        colors = SliderDefaults.colors(thumbColor = palette.brandOrange, activeTrackColor = palette.brandOrange),
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // 5 LitRes Highlight Color Dots (tap dot saves immediately if note field isn't open!)
            Row(
                horizontalArrangement = Arrangement.SpaceEvenly,
                modifier = Modifier.fillMaxWidth(),
            ) {
                FolioCustomSwatches.quoteHighlights.forEach { hex ->
                    val isPicked = selectedColor == hex
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable {
                                selectedColor = hex
                                if (!showNoteField && selectedSubstring.isNotEmpty()) {
                                    onSaveHighlight(rangeStart, rangeEnd, selectedSubstring, hex, null)
                                    onDismiss()
                                }
                            },
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color(hex))
                                .border(
                                    width = if (isPicked) 2.5.dp else 1.dp,
                                    color = if (isPicked) palette.bodyText else Color.Transparent,
                                    shape = CircleShape,
                                ),
                        ) {
                            if (isPicked) {
                                Icon(Icons.Filled.Check, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }

            if (showNoteField) {
                OutlinedTextField(
                    value = noteDraft,
                    onValueChange = { noteDraft = it },
                    placeholder = { Text(text = stringResource(R.string.note_placeholder)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            // Action row: Note | Copy | Share | Dictionary (ACTION_PROCESS_TEXT)
            Row(
                horizontalArrangement = Arrangement.SpaceEvenly,
                modifier = Modifier.fillMaxWidth(),
            ) {
                SelectionActionButton(
                    icon = Icons.Filled.Edit,
                    label = stringResource(R.string.action_add_note),
                    palette = palette,
                    onClick = { showNoteField = !showNoteField },
                )
                SelectionActionButton(
                    icon = Icons.Filled.ContentCopy,
                    label = stringResource(R.string.action_copy),
                    palette = palette,
                    onClick = {
                        copyTextToClipboard(context, selectedSubstring)
                        onDismiss()
                    },
                )
                SelectionActionButton(
                    icon = Icons.Filled.Share,
                    label = stringResource(R.string.action_share),
                    palette = palette,
                    onClick = {
                        sharePlainText(context, selectedSubstring)
                        onDismiss()
                    },
                )
                SelectionActionButton(
                    icon = Icons.Filled.Translate,
                    label = stringResource(R.string.action_dictionary),
                    palette = palette,
                    onClick = {
                        launchProcessTextDictionary(context, selectedSubstring)
                        onDismiss()
                    },
                )
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.brandOrange)
                    .clickable {
                        if (selectedSubstring.isNotEmpty()) {
                            onSaveHighlight(rangeStart, rangeEnd, selectedSubstring, selectedColor, noteDraft)
                        }
                        onDismiss()
                    },
            ) {
                Text(
                    text = stringResource(R.string.action_save),
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                )
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun SelectionActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    palette: ReaderPalette,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Icon(icon, contentDescription = label, tint = palette.overlayPrimaryText, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(4.dp))
        Text(text = label, fontSize = 11.sp, color = palette.overlayPrimaryText, maxLines = 1)
    }
}

private fun copyTextToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText("Folio", ReaderTypography.normalizeSpacesToAscii(text)))
}

private fun sharePlainText(context: Context, text: String) {
    runCatching {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, ReaderTypography.normalizeSpacesToAscii(text))
        }
        context.startActivity(Intent.createChooser(intent, null))
    }
}

private fun launchProcessTextDictionary(context: Context, text: String) {
    val cleanText = ReaderTypography.normalizeSpacesToAscii(text)
    runCatching {
        val processIntent = Intent(Intent.ACTION_PROCESS_TEXT).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_PROCESS_TEXT, cleanText)
            putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
        }
        if (processIntent.resolveActivity(context.packageManager) != null) {
            context.startActivity(Intent.createChooser(processIntent, null))
        } else {
            sharePlainText(context, text)
        }
    }
}

internal fun String?.normalizeExternalHttpUrl(): String? {
    val trimmed = this?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val lower = trimmed.lowercase()
    val schemeLen = when {
        lower.startsWith("https://") -> 8
        lower.startsWith("http://") -> 7
        lower.startsWith("mailto:") -> 7
        else -> return null
    }
    return if (trimmed.length > schemeLen) trimmed else null
}

private fun extractFootnoteParagraphs(blocks: List<BlockNode>): List<StyledText> {
    val result = mutableListOf<StyledText>()
    for (block in blocks) {
        when (block) {
            is BlockNode.ParagraphBlock -> if (block.content.text.isNotBlank()) result += block.content
            is BlockNode.SectionTitleBlock -> if (block.content.text.isNotBlank()) result += block.content
            is BlockNode.SubtitleBlock -> if (block.content.text.isNotBlank()) result += block.content
            is BlockNode.EpigraphBlock -> {
                block.paragraphs.filterTo(result) { it.text.isNotBlank() }
                block.author?.takeIf { it.text.isNotBlank() }?.let { result += it }
            }
            is BlockNode.QuoteBlock -> {
                block.paragraphs.filterTo(result) { it.text.isNotBlank() }
                block.author?.takeIf { it.text.isNotBlank() }?.let { result += it }
            }
            is BlockNode.CalloutBlock -> {
                block.kicker?.takeIf { it.text.isNotBlank() }?.let { result += it }
                block.paragraphs.filterTo(result) { it.text.isNotBlank() }
            }
            is BlockNode.FormulaBlock -> {
                block.paragraphs.filterTo(result) { it.text.isNotBlank() }
            }
            is BlockNode.PoemBlock -> {
                block.title?.takeIf { it.text.isNotBlank() }?.let { result += it }
                block.stanzas.forEach { stanza ->
                    stanza.verses.filterTo(result) { it.text.isNotBlank() }
                }
                block.author?.takeIf { it.text.isNotBlank() }?.let { result += it }
            }
            is BlockNode.ListBlock -> {
                block.items.forEachIndexed { idx, item ->
                    if (item.text.isNotBlank()) {
                        val prefix = if (block.ordered) "${idx + 1}. " else "• "
                        val shiftedSpans = item.spans.map { sp ->
                            sp.copy(start = sp.start + prefix.length, end = sp.end + prefix.length)
                        }
                        result += StyledText(prefix + item.text, shiftedSpans)
                    }
                }
            }
            is BlockNode.TableBlock -> {
                block.rows.forEach { row ->
                    val sb = StringBuilder()
                    val spans = mutableListOf<dev.vibecoder.folio.core.domain.InlineSpan>()
                    row.cells.forEachIndexed { cIdx, cell ->
                        if (cIdx > 0) sb.append(" | ")
                        val offset = sb.length
                        sb.append(cell.content.text)
                        cell.content.spans.forEach { sp ->
                            spans += sp.copy(start = sp.start + offset, end = sp.end + offset)
                        }
                    }
                    if (sb.isNotBlank()) result += StyledText(sb.toString(), spans)
                }
            }
            is BlockNode.ImageBlock -> {
                block.caption?.takeIf { it.isNotBlank() }?.let { result += StyledText(it) }
            }
            BlockNode.EmptyLineBlock -> Unit
        }
    }
    return result
}

private fun buildFootnoteAnnotatedString(
    styled: StyledText,
    palette: ReaderPalette,
    onOpenUrl: (String) -> Unit,
    onOpenNestedFootnote: (String) -> Unit = {},
    onJumpInternalLocator: (BookLocator) -> Unit = {},
): AnnotatedString = buildAnnotatedString {
    val normalized = ReaderTypography.normalizeForDisplay(
        text = styled.text,
        spans = styled.spans,
        isMonospaceBlock = false,
    )
    append(normalized)
    val len = normalized.length
    for (sp in styled.spans) {
        val s = sp.start.coerceIn(0, len)
        val e = sp.end.coerceIn(s, len)
        if (e <= s) continue
        when (sp.type) {
            SpanStyleType.BOLD -> addStyle(SpanStyle(fontWeight = FontWeight.Bold), s, e)
            SpanStyleType.ITALIC -> addStyle(SpanStyle(fontStyle = FontStyle.Italic), s, e)
            SpanStyleType.STRIKETHROUGH -> addStyle(SpanStyle(textDecoration = TextDecoration.LineThrough), s, e)
            SpanStyleType.UNDERLINE -> addStyle(SpanStyle(textDecoration = TextDecoration.Underline), s, e)
            SpanStyleType.CODE -> addStyle(
                SpanStyle(
                    fontFamily = FontFamily.Monospace,
                    background = palette.divider.copy(alpha = 0.45f),
                ),
                s,
                e,
            )
            SpanStyleType.CODE_KEYWORD -> addStyle(
                SpanStyle(color = palette.codeKeyword, fontWeight = FontWeight.SemiBold),
                s,
                e,
            )
            SpanStyleType.CODE_STRING -> addStyle(
                SpanStyle(color = palette.codeString),
                s,
                e,
            )
            SpanStyleType.CODE_TYPE -> addStyle(
                SpanStyle(color = palette.codeType),
                s,
                e,
            )
            SpanStyleType.CODE_COMMENT -> addStyle(
                SpanStyle(color = palette.codeComment, fontStyle = FontStyle.Italic),
                s,
                e,
            )
            SpanStyleType.SUBSCRIPT -> addStyle(
                SpanStyle(baselineShift = BaselineShift.Subscript, fontSize = 12.sp),
                s,
                e,
            )
            SpanStyleType.SUPERSCRIPT -> addStyle(
                SpanStyle(baselineShift = BaselineShift.Superscript, fontSize = 12.sp),
                s,
                e,
            )
            SpanStyleType.FOOTNOTE_REF -> {
                val noteTarget = sp.targetId?.takeIf { it.isNotBlank() }
                val noteStyle = SpanStyle(
                    color = palette.linkAccent,
                    fontWeight = FontWeight.SemiBold,
                    baselineShift = BaselineShift.Superscript,
                    fontSize = 13.sp,
                )
                if (noteTarget != null) {
                    addLink(
                        clickable = LinkAnnotation.Clickable(
                            tag = "fn:$noteTarget",
                            styles = TextLinkStyles(style = noteStyle),
                            linkInteractionListener = { onOpenNestedFootnote(noteTarget) },
                        ),
                        start = s,
                        end = e,
                    )
                } else {
                    addStyle(noteStyle, s, e)
                }
            }
            SpanStyleType.INTERNAL_LINK -> {
                val loc = BookLocator.decodeTargetId(sp.targetId)
                val linkStyle = SpanStyle(
                    color = palette.linkAccent,
                    textDecoration = TextDecoration.Underline,
                )
                if (loc != null) {
                    addLink(
                        clickable = LinkAnnotation.Clickable(
                            tag = "loc:${sp.targetId}",
                            styles = TextLinkStyles(style = linkStyle),
                            linkInteractionListener = { onJumpInternalLocator(loc) },
                        ),
                        start = s,
                        end = e,
                    )
                } else {
                    addStyle(linkStyle, s, e)
                }
            }
            SpanStyleType.LINK -> {
                val url = sp.targetId.normalizeExternalHttpUrl()
                if (url != null) {
                    addLink(
                        url = LinkAnnotation.Url(
                            url = url,
                            styles = TextLinkStyles(
                                style = SpanStyle(
                                    color = palette.linkAccent,
                                    textDecoration = TextDecoration.Underline,
                                ),
                            ),
                            linkInteractionListener = { onOpenUrl(url) },
                        ),
                        start = s,
                        end = e,
                    )
                } else {
                    addStyle(
                        SpanStyle(
                            color = palette.linkAccent,
                            textDecoration = TextDecoration.Underline,
                        ),
                        s,
                        e,
                    )
                }
            }
        }
    }
}

/**
 * Inline Footnote Bottom Sheet (tap [1] without leaving reading position).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FootnoteBottomSheet(
    palette: ReaderPalette,
    footnote: FootnoteBody,
    onDismiss: () -> Unit,
    onOpenNestedFootnote: (String) -> Unit = {},
    onJumpInternalLocator: (BookLocator) -> Unit = {},
) {
    val uriHandler = LocalUriHandler.current
    val paragraphs = remember(footnote) {
        val extracted = extractFootnoteParagraphs(footnote.blocks)
        if (extracted.isNotEmpty()) {
            extracted
        } else {
            footnote.plainText.takeIf { it.isNotBlank() }?.let { listOf(StyledText(it)) }.orEmpty()
        }
    }
    val openExternalUrl: (String) -> Unit = remember(uriHandler) {
        { url -> runCatching { uriHandler.openUri(url) } }
    }

    val headerLabel = remember(footnote) { resolveFootnoteSheetLabel(footnote) }

    FolioModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.overlayChromeSurface,
        isDarkSurface = palette.isDarkCanvas,
        skipPartiallyExpanded = true,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
        ) {
            Text(
                text = if (headerLabel != null) {
                    stringResource(R.string.footnote_sheet_title, headerLabel)
                } else {
                    stringResource(R.string.footnote_sheet_title_generic)
                },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = palette.brandOrange,
            )
            Spacer(Modifier.height(10.dp))
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
            ) {
                paragraphs.forEach { para ->
                    val annotated = remember(para, palette, openExternalUrl, onOpenNestedFootnote, onJumpInternalLocator) {
                        buildFootnoteAnnotatedString(
                            styled = para,
                            palette = palette,
                            onOpenUrl = openExternalUrl,
                            onOpenNestedFootnote = onOpenNestedFootnote,
                            onJumpInternalLocator = onJumpInternalLocator,
                        )
                    }
                    Text(
                        text = annotated,
                        fontSize = 16.sp,
                        lineHeight = 24.sp,
                        color = palette.bodyText,
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

internal fun resolveFootnoteSheetLabel(footnote: FootnoteBody): String? {
    val explicit = footnote.title?.trim()?.takeIf { it.isNotEmpty() && '/' !in it && '#' !in it }
    if (explicit != null) return explicit
    extractLeadingFootnoteBodyMarker(footnote.plainText)?.let { return it }
    val tailId = footnote.id.substringAfterLast('#').substringAfterLast('/')
    return extractPureNumericFootnoteId(tailId)
}

/**
 * In-Book Full-Text Search Overlay with highlighted context snippets.
 */
@Composable
fun InBookSearchOverlay(
    palette: ReaderPalette,
    query: String,
    onQueryChange: (String) -> Unit,
    hits: List<InBookSearchHit>,
    pageForLocator: (BookLocator) -> Int,
    onSelectHit: (InBookSearchHit) -> Unit,
    onClose: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.overlayChromeSurface)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 8.dp),
        ) {
            IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back), tint = palette.overlayPrimaryText)
            }
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = { Text(text = stringResource(R.string.in_book_search_hint)) },
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp),
            )
        }

        if (query.length >= 2) {
            Text(
                text = pluralStringResource(R.plurals.search_hits_count, hits.size, hits.size),
                fontSize = 13.sp,
                color = palette.runningHeader,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        HorizontalDivider(color = palette.divider)

        LazyColumn(modifier = Modifier.fillMaxSize()) {
            itemsIndexed(hits) { _, hit ->
                val pageNum = pageForLocator(hit.locator) + 1
                val highlighted: AnnotatedString = remember(hit) {
                    buildAnnotatedString {
                        append(hit.snippet)
                        if (hit.matchEndInSnippet > hit.matchStartInSnippet && hit.matchEndInSnippet <= hit.snippet.length) {
                            addStyle(
                                SpanStyle(
                                    background = Color(0x55FF5500),
                                    fontWeight = FontWeight.Bold,
                                ),
                                hit.matchStartInSnippet,
                                hit.matchEndInSnippet,
                            )
                        }
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onSelectHit(hit)
                            onClose()
                        }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = hit.chapterTitle.orEmpty(),
                            fontSize = 12.sp,
                            color = palette.runningHeader,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = pageNum.toString(),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.brandOrange,
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = highlighted,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        color = palette.bodyText,
                    )
                }
                HorizontalDivider(color = palette.divider)
            }
        }
    }
}

/**
 * Full-Screen Pinch-to-Zoom & Double-Tap Book Illustration Viewer (1x..5x).
 */
@Composable
fun ZoomableImageOverlay(
    palette: ReaderPalette,
    imagePath: String,
    caption: String?,
    onClose: () -> Unit,
) {
    val bitmap = rememberOfflineBitmap(imagePath)
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.pageBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = {
                        if (scale > 1.2f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.5f
                        }
                    },
                )
            }
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val nextScale = (scale * zoom).coerceIn(1f, 5f)
                    scale = nextScale
                    offset = if (nextScale <= 1.02f) Offset.Zero else offset + pan
                }
            },
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = caption,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    },
            )
        }

        IconButton(
            onClick = onClose,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
                .size(48.dp),
        ) {
            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_close), tint = palette.bodyText)
        }

        if (!caption.isNullOrBlank()) {
            Text(
                text = caption,
                fontSize = 13.sp,
                color = palette.overlayPrimaryText,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(palette.overlayChromeSurface.copy(alpha = 0.88f))
                    .padding(12.dp),
            )
        }
    }
}

@Preview(name = "QuickSettings RU Sepia", showBackground = true, widthDp = 390, locale = "ru")
@Preview(name = "QuickSettings EN Light", showBackground = true, widthDp = 390, locale = "en")
@Composable
private fun QuickSettingsPreview() {
    FolioAppTheme {
        ReaderQuickSettingsPanel(
            palette = ReaderPalettes.Sepia,
            settings = ReaderSettings(),
            availableFonts = FolioCustomSwatches.bundledFontFamilies,
            onUpdateSettings = {},
            onOpenFullSettings = {},
        )
    }
}

@Preview(name = "TOC Sheet RU Sepia", showBackground = true, widthDp = 390, heightDp = 760, locale = "ru")
@Composable
private fun TocOverlayPreview() {
    FolioAppTheme {
        TocBookmarksQuotesOverlay(
            palette = ReaderPalettes.Sepia,
            initialTab = ReaderListsTab.TOC,
            toc = listOf(
                TocEntry("c1", "Глава 1. Новая экономика кода и эволюция режимов работы", 0, BookLocator(0, 0, 0)),
                TocEntry("c2", "Инженерный принцип: Лечите среду, а не промпт", 1, BookLocator(0, 5, 0)),
                TocEntry("c3", "Глава 2. Когнитивный долг и архитектура", 0, BookLocator(0, 12, 0)),
            ),
            tocPageNumbers = mapOf(0 to 8, 1 to 19, 2 to 23),
            activeChapterIndex = 0,
            bookmarks = emptyList(),
            quotes = emptyList(),
            pageForLocator = { 0 },
            onJumpToLocator = {},
            onRenameBookmark = { _, _ -> },
            onDeleteBookmark = {},
            onEditQuote = {},
            onDeleteQuote = {},
            onExportQuotes = {},
            onClose = {},
        )
    }
}

@Preview(name = "FullReaderSettings Light RU (Sepia Page)", showBackground = true, widthDp = 390, heightDp = 844, locale = "ru")
@Composable
private fun FullReaderSettingsLightPreview() {
    FolioAppTheme(themeMode = AppThemeMode.LIGHT) {
        FullReaderSettingsOverlay(
            palette = ReaderPalettes.Sepia,
            settings = ReaderSettings(),
            availableFonts = FolioCustomSwatches.bundledFontFamilies.take(6),
            onUpdateSettings = {},
            onImportCustomFont = {},
            onResetSettings = {},
            onClose = {},
        )
    }
}

@Preview(name = "FullReaderSettings Dark EN (Sepia Page)", showBackground = true, widthDp = 390, heightDp = 844, locale = "en")
@Composable
private fun FullReaderSettingsDarkPreview() {
    FolioAppTheme(themeMode = AppThemeMode.DARK) {
        FullReaderSettingsOverlay(
            palette = ReaderPalettes.Sepia,
            settings = ReaderSettings(),
            availableFonts = FolioCustomSwatches.bundledFontFamilies.take(6),
            onUpdateSettings = {},
            onImportCustomFont = {},
            onResetSettings = {},
            onClose = {},
        )
    }
}

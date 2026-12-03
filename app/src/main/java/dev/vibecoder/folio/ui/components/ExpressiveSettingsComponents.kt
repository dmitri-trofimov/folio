package dev.vibecoder.folio.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.vibecoder.folio.ui.theme.FolioTheme

/**
 * M3 Expressive segmented group shape:
 * Outer group corners use CornerLargeIncreased (20dp); adjacent inner edges use CornerExtraSmall (4dp).
 */
fun expressiveSegmentShape(index: Int, count: Int, isEink: Boolean = false): Shape {
    if (isEink || count <= 1) return RoundedCornerShape(20.dp)
    return when (index) {
        0 -> RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 4.dp, bottomEnd = 4.dp)
        count - 1 -> RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp, bottomStart = 20.dp, bottomEnd = 20.dp)
        else -> RoundedCornerShape(4.dp)
    }
}

/**
 * M3 Expressive Title Small Emphasized (14sp / 20sp / 0.1sp tracking, Bold) section header.
 */
@Composable
fun ExpressiveSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
) {
    val colors = FolioTheme.colors
    Text(
        text = title,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp,
        fontWeight = FontWeight.Bold,
        color = if (colors.isDark) colors.contentSecondary else colors.actionPrimary,
        modifier = modifier.padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 2.dp),
    )
}

/**
 * Vertical container holding segmented M3 Expressive group cards separated by a 2dp tonal gap.
 */
@Composable
fun ExpressiveSettingsGroup(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = FolioTheme.colors
    Column(
        verticalArrangement = Arrangement.spacedBy(if (colors.isEink) 8.dp else 2.dp),
        modifier = modifier.fillMaxWidth(),
        content = content,
    )
}

/**
 * Individual tonal card segment within an [ExpressiveSettingsGroup].
 */
@Composable
fun ExpressiveCardSegment(
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = FolioTheme.colors
    val shape = expressiveSegmentShape(index = index, count = count, isEink = colors.isEink)
    val borderMod = if (colors.isEink) {
        Modifier.border(1.dp, colors.borderOutline, shape)
    } else {
        Modifier
    }
    val clickMod = if (onClick != null) {
        Modifier.clickable(onClick = onClick)
    } else {
        Modifier
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .then(borderMod)
            .background(colors.expressiveCardContainer)
            .then(clickMod),
        content = content,
    )
}

/**
 * M3 Expressive morphing option pill:
 * Unselected uses CornerMedium (12dp) on tonal control fill; selected morphs via M3 Fast Spatial spring
 * (damping = 0.6, stiffness = 800) into a full pill (24dp) while colors transition via M3 Default Effects
 * spring (damping = 1.0, stiffness = 1600 — zero color overshoot).
 */
@Composable
fun ExpressiveOptionPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    swatchColor: Color? = null,
    swatchBorderColor: Color? = null,
    fontFamily: FontFamily? = null,
    useBrandOrangeAccent: Boolean = false,
) {
    val colors = FolioTheme.colors

    val spatialSpec: AnimationSpec<Dp> = if (colors.isEink) {
        snap()
    } else {
        spring(dampingRatio = 0.6f, stiffness = 800f)
    }
    val effectsSpec: AnimationSpec<Color> = if (colors.isEink) {
        snap()
    } else {
        spring(dampingRatio = 1.0f, stiffness = 1600f)
    }

    val cornerRadius by animateDpAsState(
        targetValue = if (selected) 24.dp else 12.dp,
        animationSpec = spatialSpec,
        label = "pillCornerMorph",
    )

    val targetContainer = when {
        !selected -> colors.expressiveControlFill
        colors.isEink -> colors.actionPrimary
        useBrandOrangeAccent && colors.isDark -> Color(0xFF5C2206)
        useBrandOrangeAccent -> colors.brandAccentContainer
        colors.isDark -> colors.actionPrimary
        else -> colors.actionSecondaryFill
    }

    val targetContent = when {
        !selected -> colors.contentPrimary
        colors.isEink -> Color.White
        useBrandOrangeAccent && colors.isDark -> Color(0xFFFFDACE)
        useBrandOrangeAccent -> colors.brandAccentPressed
        colors.isDark -> Color.White
        else -> colors.actionPrimary
    }

    val containerColor by animateColorAsState(
        targetValue = targetContainer,
        animationSpec = effectsSpec,
        label = "pillContainerColor",
    )
    val contentColor by animateColorAsState(
        targetValue = targetContent,
        animationSpec = effectsSpec,
        label = "pillContentColor",
    )

    val shape = RoundedCornerShape(cornerRadius)
    val borderMod = when {
        colors.isEink -> Modifier.border(1.dp, colors.borderOutline, shape)
        selected && useBrandOrangeAccent && !colors.isDark -> Modifier.border(1.dp, colors.brandAccent, shape)
        else -> Modifier
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .then(borderMod)
            .background(containerColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        if (swatchColor != null) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(swatchColor)
                    .border(
                        width = 1.dp,
                        color = swatchBorderColor ?: colors.borderOutline,
                        shape = CircleShape,
                    ),
            ) {
                if (selected) {
                    val dotLum = (swatchColor.red * 0.299f + swatchColor.green * 0.587f + swatchColor.blue * 0.114f)
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        tint = if (dotLum > 0.55f) Color(0xFF13192E) else Color.White,
                        modifier = Modifier.size(12.dp),
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
        } else if (selected) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
        }

        Text(
            text = label,
            fontFamily = fontFamily,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            letterSpacing = 0.1.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun FolioSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = FolioTheme.colors
    val activeTrack = if (colors.isEink) colors.actionPrimary else colors.brandAccent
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
            checkedTrackColor = activeTrack,
            checkedIconColor = activeTrack,
            checkedBorderColor = Color.Transparent,
            uncheckedThumbColor = if (colors.isEink) colors.contentPrimary else colors.contentSecondary,
            uncheckedTrackColor = if (colors.isEink) Color.White else colors.expressiveControlFill,
            uncheckedBorderColor = colors.controlOutline,
        ),
    )
}

/**
 * M3 Expressive toggle switch row inside a segmented card item.
 */
@Composable
fun ExpressiveSwitchSegment(
    index: Int,
    count: Int,
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
) {
    val colors = FolioTheme.colors
    ExpressiveCardSegment(
        index = index,
        count = count,
        onClick = { onCheckedChange(!checked) },
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 58.dp)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            if (leadingIcon != null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.expressiveControlFill),
                ) {
                    Icon(
                        imageVector = leadingIcon,
                        contentDescription = null,
                        tint = colors.actionPrimary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.contentPrimary,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp),
            )
            FolioSwitch(
                checked = checked,
                onCheckedChange = null,
            )
        }
    }
}

/**
 * M3 Expressive numeric stepper row with 48dp accessible touch targets and emphasized value pill.
 */
@Composable
fun ExpressiveStepperSegment(
    index: Int,
    count: Int,
    label: String,
    valueText: String,
    decreaseContentDesc: String,
    increaseContentDesc: String,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = FolioTheme.colors
    ExpressiveCardSegment(
        index = index,
        count = count,
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 60.dp)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.contentPrimary,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
            )

            ExpressiveStepIconButton(
                icon = Icons.Filled.Remove,
                contentDesc = decreaseContentDesc,
                onClick = onDecrease,
            )

            Text(
                text = valueText,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 1,
                color = if (colors.isDark) colors.contentPrimary else colors.actionPrimary,
                modifier = Modifier
                    .widthIn(min = 56.dp)
                    .padding(horizontal = 4.dp),
            )

            ExpressiveStepIconButton(
                icon = Icons.Filled.Add,
                contentDesc = increaseContentDesc,
                onClick = onIncrease,
            )
        }
    }
}

@Composable
private fun ExpressiveStepIconButton(
    icon: ImageVector,
    contentDesc: String,
    onClick: () -> Unit,
) {
    val colors = FolioTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(width = 52.dp, height = 48.dp)
            .clip(shape)
            .then(if (colors.isEink) Modifier.border(1.dp, colors.borderOutline, shape) else Modifier)
            .background(colors.expressiveControlFill)
            .clickable(onClick = onClick),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDesc,
            tint = colors.contentPrimary,
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * Option item for an M3 Expressive [ExpressiveConnectedButtonGroup].
 */
data class ExpressiveConnectedOption<T>(
    val value: T,
    val label: String,
    val icon: ImageVector? = null,
)

/**
 * M3 Expressive Connected Button Group (replaces deprecated M3 SegmentedButton):
 * - Full-width single-line row with 2dp inner gaps (exact M3 Connected Button Group spec).
 * - Unselected outer ends are fully rounded (24dp) and inner corners are 8dp.
 * - Selected segment morphs all corners into a full pill (24dp) via M3 Fast Spatial spring
 *   (damping = 0.6, stiffness = 800) while container/content colors animate via M3 Default Effects
 *   spring (damping = 1.0, stiffness = 1600 — zero overshoot).
 */
@Composable
fun <T> ExpressiveConnectedButtonGroup(
    options: List<ExpressiveConnectedOption<T>>,
    selectedValue: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    useBrandOrangeAccent: Boolean = false,
) {
    val colors = FolioTheme.colors
    val spatialSpec: AnimationSpec<Dp> = if (colors.isEink) {
        snap()
    } else {
        spring(dampingRatio = 0.6f, stiffness = 800f)
    }
    val effectsSpec: AnimationSpec<Color> = if (colors.isEink) {
        snap()
    } else {
        spring(dampingRatio = 1.0f, stiffness = 1600f)
    }

    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        options.forEachIndexed { idx, opt ->
            val selected = opt.value == selectedValue
            val isFirst = idx == 0
            val isLast = idx == options.lastIndex

            val startRadius by animateDpAsState(
                targetValue = if (selected || isFirst) 24.dp else 8.dp,
                animationSpec = spatialSpec,
                label = "connectedStartRadius_$idx",
            )
            val endRadius by animateDpAsState(
                targetValue = if (selected || isLast) 24.dp else 8.dp,
                animationSpec = spatialSpec,
                label = "connectedEndRadius_$idx",
            )

            val targetContainer = when {
                !selected -> colors.expressiveControlFill
                colors.isEink -> colors.actionPrimary
                useBrandOrangeAccent -> colors.brandAccent
                else -> colors.actionPrimary
            }
            val targetContent = when {
                !selected -> colors.contentPrimary
                else -> Color.White
            }

            val containerColor by animateColorAsState(
                targetValue = targetContainer,
                animationSpec = effectsSpec,
                label = "connectedContainer_$idx",
            )
            val contentColor by animateColorAsState(
                targetValue = targetContent,
                animationSpec = effectsSpec,
                label = "connectedContent_$idx",
            )

            val shape = RoundedCornerShape(
                topStart = startRadius,
                bottomStart = startRadius,
                topEnd = endRadius,
                bottomEnd = endRadius,
            )
            val borderMod = if (colors.isEink) {
                Modifier.border(1.dp, colors.borderOutline, shape)
            } else {
                Modifier
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(shape)
                    .then(borderMod)
                    .background(containerColor)
                    .clickable { onSelect(opt.value) }
                    .padding(horizontal = 6.dp, vertical = 8.dp),
            ) {
                if (opt.icon != null) {
                    Icon(
                        imageVector = opt.icon,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    text = opt.label,
                    fontSize = if (options.size >= 4) 12.sp else 13.sp,
                    lineHeight = 16.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Option item for a 3-column M3 Expressive visual paper-theme card grid.
 */
data class ExpressiveThemeCardOption<T>(
    val value: T,
    val label: String,
    val paperBackground: Color,
    val paperForeground: Color,
    val badgeIcon: ImageVector? = null,
)

/**
 * M3 Expressive 3-column visual paper-card selector for reader color themes:
 * Shows each theme's real paper color & text contrast ("Аа" specimen) and morphs corner radius
 * via M3 Fast Spatial spring (14dp -> 22dp) with a crisp accent ring + check badge when selected.
 */
@Composable
fun <T> ExpressiveThemeCardGrid(
    options: List<ExpressiveThemeCardOption<T>>,
    selectedValue: T,
    specimenText: String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = FolioTheme.colors
    val spatialSpec: AnimationSpec<Dp> = if (colors.isEink) {
        snap()
    } else {
        spring(dampingRatio = 0.6f, stiffness = 800f)
    }
    val accent = if (colors.isEink) colors.actionPrimary else colors.brandAccent

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        options.chunked(3).forEach { rowItems ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                rowItems.forEach { opt ->
                    val selected = opt.value == selectedValue
                    val cornerRadius by animateDpAsState(
                        targetValue = if (selected) 22.dp else 14.dp,
                        animationSpec = spatialSpec,
                        label = "themeCardCorner_${opt.label}",
                    )
                    val shape = RoundedCornerShape(cornerRadius)
                    val borderColor = if (selected) accent else colors.borderOutline
                    val borderWidth = if (selected) 2.dp else 1.dp

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(74.dp)
                            .clip(shape)
                            .background(opt.paperBackground)
                            .border(borderWidth, borderColor, shape)
                            .clickable { onSelect(opt.value) }
                            .padding(horizontal = 6.dp, vertical = 8.dp),
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.Center),
                        ) {
                            if (opt.badgeIcon != null) {
                                Icon(
                                    imageVector = opt.badgeIcon,
                                    contentDescription = null,
                                    tint = opt.paperForeground,
                                    modifier = Modifier.size(22.dp),
                                )
                            } else {
                                Text(
                                    text = specimenText,
                                    fontSize = 20.sp,
                                    lineHeight = 24.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = opt.paperForeground,
                                    maxLines = 1,
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = opt.label,
                                fontSize = 12.sp,
                                lineHeight = 14.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = opt.paperForeground.copy(alpha = if (selected) 1f else 0.82f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        if (selected) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .background(accent),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(12.dp),
                                )
                            }
                        }
                    }
                }
                repeat(3 - rowItems.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

/**
 * M3 Expressive picker row for long option lists (e.g. 13+ reader font families) that opens a
 * dedicated Modal Bottom Sheet instead of wrapping dozens of chips into ragged rows.
 */
@Composable
fun ExpressiveFontPickerSegment(
    index: Int,
    count: Int,
    label: String,
    selectedFontName: String,
    selectedFontFamily: FontFamily?,
    specimenBadge: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = FolioTheme.colors
    ExpressiveCardSegment(
        index = index,
        count = count,
        onClick = onClick,
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 66.dp)
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.expressiveControlFill),
            ) {
                Text(
                    text = specimenBadge,
                    fontFamily = selectedFontFamily,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.actionPrimary,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.contentSecondary,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = selectedFontName,
                    fontFamily = selectedFontFamily,
                    fontSize = 17.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.contentPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(colors.expressiveControlFill),
            ) {
                Icon(
                    imageVector = Icons.Filled.ChevronRight,
                    contentDescription = null,
                    tint = colors.contentSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

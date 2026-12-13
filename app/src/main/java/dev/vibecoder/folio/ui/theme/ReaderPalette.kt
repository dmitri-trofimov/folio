package dev.vibecoder.folio.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import dev.vibecoder.folio.core.domain.CodeSyntaxPaletteArgb
import dev.vibecoder.folio.core.domain.FolioCustomSwatches
import dev.vibecoder.folio.core.domain.ReaderSettings
import dev.vibecoder.folio.core.domain.ReaderThemePreset

@Immutable
data class ReaderPalette(
    val preset: ReaderThemePreset,
    val pageBackground: Color,
    val bodyText: Color,
    val runningHeader: Color,
    val overlayChromeSurface: Color,
    val overlayIconTint: Color,
    val overlayPrimaryText: Color,
    val activeTocRowFill: Color,
    val divider: Color,
    val stepperFill: Color,
    val switchUncheckedTrack: Color,
    val switchUncheckedBorder: Color,
    val switchUncheckedThumb: Color,
    val brandOrange: Color = Color(0xFFFF5500),
    val linkAccent: Color = Color(0xFF3D3DC7),
    val calloutAccent: Color = Color(0xFF24577A),
    val calloutBackground: Color = Color(0xFF24577A).copy(alpha = 0.065f),
    val codeCardBackground: Color = Color(0xFFF6F8FA),
    val codeCardBar: Color = Color(0xFF24577A).copy(alpha = 0.48f),
    val codeCardBorder: Color? = null,
    val codeKeyword: Color = Color(0xFF1E5079),
    val codeString: Color = Color(0xFFA04121),
    val codeType: Color = Color(0xFF1F6860),
    val codeComment: Color = Color(0xFF6A737D),
    val isDarkCanvas: Boolean,
) {
    val codeSyntaxArgb: CodeSyntaxPaletteArgb
        get() = CodeSyntaxPaletteArgb(
            keywordArgb = codeKeyword.toArgb(),
            stringArgb = codeString.toArgb(),
            typeArgb = codeType.toArgb(),
            commentArgb = codeComment.toArgb(),
        )
}

object ReaderPalettes {
    val Light = ReaderPalette(
        preset = ReaderThemePreset.LIGHT,
        pageBackground = Color(0xFFFFFFFF),
        bodyText = Color(0xFF000000),
        runningHeader = Color(0xFF9D9C9F),
        overlayChromeSurface = Color(0xFFFFFFFF),
        overlayIconTint = Color(0xFF626262),
        overlayPrimaryText = Color(0xFF13192E),
        activeTocRowFill = Color(0xFFF4F4FC),
        divider = Color(0xFFDDDDDD),
        stepperFill = Color(0xFFEEEEEE),
        switchUncheckedTrack = Color(0xFFE6E6EA),
        switchUncheckedBorder = Color(0xFF626262),
        switchUncheckedThumb = Color(0xFF626262),
        linkAccent = Color(0xFF262FAB),
        calloutAccent = Color(0xFF24577A),
        calloutBackground = Color(0xFF24577A).copy(alpha = 0.065f),
        codeCardBackground = Color(0xFFF6F8FA),
        codeCardBar = Color(0xFF24577A).copy(alpha = 0.45f),
        codeKeyword = Color(0xFF1E5079),
        codeString = Color(0xFFA04121),
        codeType = Color(0xFF1F6860),
        codeComment = Color(0xFF6A737D),
        isDarkCanvas = false,
    )

    val Sepia = ReaderPalette(
        preset = ReaderThemePreset.SEPIA,
        pageBackground = Color(0xFFF9F2E2),
        bodyText = Color(0xFF000000),
        runningHeader = Color(0xFF767579),
        overlayChromeSurface = Color(0xFFF1ECD8),
        overlayIconTint = Color(0xFF927F68),
        overlayPrimaryText = Color(0xFF54381E),
        activeTocRowFill = Color(0xFFE4DEC2),
        divider = Color(0xFFE9DFCE),
        stepperFill = Color(0xFFDED8C5),
        switchUncheckedTrack = Color(0xFFDDD5BF),
        switchUncheckedBorder = Color(0xFF76634D),
        switchUncheckedThumb = Color(0xFF76634D),
        linkAccent = Color(0xFF9E3D00),
        calloutAccent = Color(0xFF8C3F23),
        calloutBackground = Color(0xFF8C3F23).copy(alpha = 0.07f),
        codeCardBackground = Color(0xFFF1E8D4),
        codeCardBar = Color(0xFF76634D).copy(alpha = 0.55f),
        codeKeyword = Color(0xFF1F4E70),
        codeString = Color(0xFF9A3B1E),
        codeType = Color(0xFF27635D),
        codeComment = Color(0xFF756A5C),
        isDarkCanvas = false,
    )

    val Grey = ReaderPalette(
        preset = ReaderThemePreset.GREY,
        pageBackground = Color(0xFF4A4A4C),
        bodyText = Color(0xFFECECEC),
        runningHeader = Color(0xFFB1B0B3),
        overlayChromeSurface = Color(0xFF3B393F),
        overlayIconTint = Color(0xFFECECEC),
        overlayPrimaryText = Color(0xFFECECEC),
        activeTocRowFill = Color(0xFF595959),
        divider = Color(0xFF5A595B),
        stepperFill = Color(0xFF525057),
        switchUncheckedTrack = Color(0xFF4E4C53),
        switchUncheckedBorder = Color(0xFFB8B5BE),
        switchUncheckedThumb = Color(0xFFB8B5BE),
        linkAccent = Color(0xFFFF884C),
        calloutAccent = Color(0xFF6CB0E0),
        calloutBackground = Color(0xFF6CB0E0).copy(alpha = 0.085f),
        codeCardBackground = Color(0xFF3E3E41),
        codeCardBar = Color(0xFFB8B5BE).copy(alpha = 0.42f),
        codeKeyword = Color(0xFF84C2F0),
        codeString = Color(0xFFE9A486),
        codeType = Color(0xFF8AD1C2),
        codeComment = Color(0xFFA8A8AE),
        isDarkCanvas = true,
    )

    val Dark = ReaderPalette(
        preset = ReaderThemePreset.DARK,
        pageBackground = Color(0xFF000000),
        bodyText = Color(0xFFC4C4C6),
        runningHeader = Color(0xFF767579),
        overlayChromeSurface = Color(0xFF1A1A1A),
        overlayIconTint = Color(0xFF9D9C9F),
        overlayPrimaryText = Color(0xFFE2E4EA),
        activeTocRowFill = Color(0xFF242325),
        divider = Color(0xFF242325),
        stepperFill = Color(0xFF2C2C2E),
        switchUncheckedTrack = Color(0xFF2C2C2E),
        switchUncheckedBorder = Color(0xFF8E8E93),
        switchUncheckedThumb = Color(0xFFB5B5BA),
        linkAccent = Color(0xFFFF884C),
        calloutAccent = Color(0xFF6CB0E0),
        calloutBackground = Color(0xFF6CB0E0).copy(alpha = 0.085f),
        codeCardBackground = Color(0xFF101317),
        codeCardBar = Color(0xFF8E8E93).copy(alpha = 0.40f),
        codeKeyword = Color(0xFF79B8E8),
        codeString = Color(0xFFDF9677),
        codeType = Color(0xFF7EC4B6),
        codeComment = Color(0xFF7B808B),
        isDarkCanvas = true,
    )

    @Composable
    fun resolve(settings: ReaderSettings, isEink: Boolean = false): ReaderPalette =
        resolve(settings = settings, isEink = isEink, systemDark = isSystemInDarkTheme())

    fun resolve(settings: ReaderSettings, isEink: Boolean, systemDark: Boolean): ReaderPalette {
        if (isEink) {
            return Light.copy(
                brandOrange = Color(0xFF0B0B0B),
                calloutAccent = Color(0xFF0B0B0B),
                calloutBackground = Color(0xFF0B0B0B).copy(alpha = 0.06f),
                codeCardBackground = Color(0xFF0B0B0B).copy(alpha = 0.045f),
                codeCardBar = Color(0xFF0B0B0B),
                codeCardBorder = Color(0xFF0B0B0B),
                codeKeyword = Color(0xFF0B0B0B),
                codeString = Color(0xFF0B0B0B),
                codeType = Color(0xFF0B0B0B),
                codeComment = Color(0xFF424242),
                divider = Color(0xFF0B0B0B),
                activeTocRowFill = Color(0xFFDEDEDE),
                switchUncheckedTrack = Color(0xFFFFFFFF),
                switchUncheckedBorder = Color(0xFF0B0B0B),
                switchUncheckedThumb = Color(0xFF0B0B0B),
            )
        }
        return when (settings.theme) {
            ReaderThemePreset.LIGHT -> Light
            ReaderThemePreset.SEPIA -> Sepia
            ReaderThemePreset.GREY -> Grey
            ReaderThemePreset.DARK -> Dark
            ReaderThemePreset.SYSTEM -> if (systemDark) Dark else Sepia
            ReaderThemePreset.CUSTOM -> {
                val bgHex = FolioCustomSwatches.backgrounds.getOrElse(settings.customBgIndex) { 0xFFF0EAD9L }
                val fgHex = FolioCustomSwatches.fontColors.getOrElse(settings.customFontColorIndex) { 0xFF000000L }
                val bgColor = Color(bgHex)
                val fgColor = Color(fgHex)
                val darkBg = bgColor.luminance() < 0.35f
                val warmSepiaBg = !darkBg && (bgColor.red - bgColor.blue > 0.04f)
                val (customCalloutAccent, customCalloutBg) = when {
                    darkBg -> Color(0xFF6CB0E0) to Color(0xFF6CB0E0).copy(alpha = 0.085f)
                    warmSepiaBg -> Color(0xFF8C3F23) to Color(0xFF8C3F23).copy(alpha = 0.07f)
                    else -> Color(0xFF24577A) to Color(0xFF24577A).copy(alpha = 0.065f)
                }
                val base = if (darkBg) Dark else Sepia
                base.copy(
                    preset = ReaderThemePreset.CUSTOM,
                    pageBackground = bgColor,
                    bodyText = fgColor,
                    runningHeader = fgColor.copy(alpha = 0.56f),
                    calloutAccent = customCalloutAccent,
                    calloutBackground = customCalloutBg,
                    codeCardBackground = if (darkBg) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.048f),
                    codeCardBar = fgColor.copy(alpha = 0.36f),
                    isDarkCanvas = darkBg,
                )
            }
        }
    }
}

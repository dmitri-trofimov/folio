package dev.vibecoder.folio.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import dev.vibecoder.folio.R
import dev.vibecoder.folio.core.domain.AppThemeMode

@Immutable
data class FolioColorTokens(
    val isDark: Boolean,
    val isEink: Boolean,
    val brandAccent: Color,
    val brandAccentPressed: Color,
    val brandAccentContainer: Color,
    val actionPrimary: Color,
    val actionSecondaryFill: Color,
    val chipSubtle: Color,
    val backgroundPrimary: Color,
    val backgroundSurface: Color,
    val expressiveSettingsCanvas: Color,
    val expressiveCardContainer: Color,
    val expressiveControlFill: Color,
    val surfaceMutedCircle: Color,
    val heroGradientStart: Color,
    val heroGradientEnd: Color,
    val contentPrimary: Color,
    val contentSecondary: Color,
    val contentTertiary: Color,
    val borderOutline: Color,
    val controlOutline: Color,
    val progressTrack: Color,
    val errorDanger: Color,
    val goalBadgeTeal: Color,
    val goalSuccessGreen: Color,
)

val FolioLightTokens = FolioColorTokens(
    isDark = false,
    isEink = false,
    brandAccent = Color(0xFFFF5500),
    brandAccentPressed = Color(0xFFCD2D00),
    brandAccentContainer = Color(0xFFFFEDE3),
    actionPrimary = Color(0xFF262FAB),
    actionSecondaryFill = Color(0xFFEAEAF9),
    chipSubtle = Color(0xFFF4F4FC),
    backgroundPrimary = Color(0xFFFFFFFF),
    backgroundSurface = Color(0xFFFFFFFF),
    expressiveSettingsCanvas = Color(0xFFF3F4F9),
    expressiveCardContainer = Color(0xFFFFFFFF),
    expressiveControlFill = Color(0xFFECEEF6),
    surfaceMutedCircle = Color(0xFFF4F4F5),
    heroGradientStart = Color(0xFFECECFF),
    heroGradientEnd = Color(0xFFF4F5F7),
    contentPrimary = Color(0xFF13192E),
    contentSecondary = Color(0xFF5A617C),
    contentTertiary = Color(0xFF868CA2),
    borderOutline = Color(0xFFE2E4EA),
    controlOutline = Color(0xFF747B94),
    progressTrack = Color(0xFFE9EBF0),
    errorDanger = Color(0xFFF10030),
    goalBadgeTeal = Color(0xFF159E8A),
    goalSuccessGreen = Color(0xFF018E42),
)

val FolioDarkTokens = FolioColorTokens(
    isDark = true,
    isEink = false,
    brandAccent = Color(0xFFFF5500),
    brandAccentPressed = Color(0xFFFF884C),
    brandAccentContainer = Color(0xFF350000),
    actionPrimary = Color(0xFF3D3DC7),
    actionSecondaryFill = Color(0xFF2F3655),
    chipSubtle = Color(0xFF1E2542),
    backgroundPrimary = Color(0xFF010B28),
    backgroundSurface = Color(0xFF13192E),
    expressiveSettingsCanvas = Color(0xFF070E24),
    expressiveCardContainer = Color(0xFF131C38),
    expressiveControlFill = Color(0xFF1E294D),
    surfaceMutedCircle = Color(0xFF1D2646),
    heroGradientStart = Color(0xFF181E40),
    heroGradientEnd = Color(0xFF0C1324),
    contentPrimary = Color(0xFFE2E4EA),
    contentSecondary = Color(0xFF9DA2B5),
    contentTertiary = Color(0xFF70778F),
    borderOutline = Color(0xFF2F3655),
    controlOutline = Color(0xFF7E86A3),
    progressTrack = Color(0xFF2F3655),
    errorDanger = Color(0xFFFF6666),
    goalBadgeTeal = Color(0xFF10CC9A),
    goalSuccessGreen = Color(0xFF10CC9A),
)

val FolioEinkTokens = FolioColorTokens(
    isDark = false,
    isEink = true,
    brandAccent = Color(0xFF0B0B0B),
    brandAccentPressed = Color(0xFF2D2D2D),
    brandAccentContainer = Color(0xFFDEDEDE),
    actionPrimary = Color(0xFF0B0B0B),
    actionSecondaryFill = Color(0xFFDEDEDE),
    chipSubtle = Color(0xFFDEDEDE),
    backgroundPrimary = Color(0xFFFFFFFF),
    backgroundSurface = Color(0xFFFFFFFF),
    expressiveSettingsCanvas = Color(0xFFFFFFFF),
    expressiveCardContainer = Color(0xFFFFFFFF),
    expressiveControlFill = Color(0xFFDEDEDE),
    surfaceMutedCircle = Color(0xFFDEDEDE),
    heroGradientStart = Color(0xFFFFFFFF),
    heroGradientEnd = Color(0xFFFFFFFF),
    contentPrimary = Color(0xFF0B0B0B),
    contentSecondary = Color(0xFF2D2D2D),
    contentTertiary = Color(0xFF595959),
    borderOutline = Color(0xFF0B0B0B),
    controlOutline = Color(0xFF0B0B0B),
    progressTrack = Color(0xFFC5C5C5),
    errorDanger = Color(0xFF0B0B0B),
    goalBadgeTeal = Color(0xFF2D2D2D),
    goalSuccessGreen = Color(0xFF0B0B0B),
)

@OptIn(ExperimentalTextApi::class)
val GolosTextFamily = FontFamily(
    Font(
        resId = R.font.golos_text,
        weight = FontWeight.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(400)),
    ),
    Font(
        resId = R.font.golos_text,
        weight = FontWeight.Medium,
        variationSettings = FontVariation.Settings(FontVariation.weight(500)),
    ),
    Font(
        resId = R.font.golos_text,
        weight = FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(600)),
    ),
    Font(
        resId = R.font.golos_text,
        weight = FontWeight.Bold,
        variationSettings = FontVariation.Settings(FontVariation.weight(700)),
    ),
)

val FolioTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = GolosTextFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.01).em,
    ),
    headlineMedium = TextStyle(
        fontFamily = GolosTextFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = GolosTextFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = GolosTextFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = GolosTextFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 19.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = GolosTextFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = GolosTextFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = GolosTextFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = GolosTextFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 18.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = GolosTextFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = GolosTextFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
    ),
)

val LocalFolioColors = staticCompositionLocalOf { FolioLightTokens }

object FolioTheme {
    val colors: FolioColorTokens
        @Composable get() = LocalFolioColors.current
}

private fun FolioColorTokens.toMaterialScheme(): ColorScheme {
    return if (isDark) {
        darkColorScheme(
            primary = actionPrimary,
            onPrimary = Color.White,
            primaryContainer = actionSecondaryFill,
            onPrimaryContainer = contentPrimary,
            secondary = brandAccent,
            onSecondary = Color.White,
            secondaryContainer = brandAccentContainer,
            onSecondaryContainer = brandAccent,
            tertiary = goalBadgeTeal,
            background = backgroundPrimary,
            onBackground = contentPrimary,
            surface = backgroundSurface,
            onSurface = contentPrimary,
            surfaceVariant = chipSubtle,
            onSurfaceVariant = contentSecondary,
            surfaceContainerLowest = expressiveSettingsCanvas,
            surfaceContainerLow = expressiveCardContainer,
            surfaceContainer = backgroundSurface,
            surfaceContainerHigh = expressiveControlFill,
            surfaceContainerHighest = surfaceMutedCircle,
            outline = controlOutline,
            outlineVariant = borderOutline,
            error = errorDanger,
        )
    } else {
        lightColorScheme(
            primary = actionPrimary,
            onPrimary = Color.White,
            primaryContainer = actionSecondaryFill,
            onPrimaryContainer = contentPrimary,
            secondary = brandAccent,
            onSecondary = Color.White,
            secondaryContainer = brandAccentContainer,
            onSecondaryContainer = brandAccent,
            tertiary = goalBadgeTeal,
            background = backgroundPrimary,
            onBackground = contentPrimary,
            surface = backgroundSurface,
            onSurface = contentPrimary,
            surfaceVariant = chipSubtle,
            onSurfaceVariant = contentSecondary,
            surfaceContainerLowest = expressiveCardContainer,
            surfaceContainerLow = backgroundSurface,
            surfaceContainer = expressiveSettingsCanvas,
            surfaceContainerHigh = expressiveControlFill,
            surfaceContainerHighest = surfaceMutedCircle,
            outline = controlOutline,
            outlineVariant = borderOutline,
            error = errorDanger,
        )
    }
}

@Composable
fun FolioAppTheme(
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val sysDark = isSystemInDarkTheme()
    val tokens = when (themeMode) {
        AppThemeMode.LIGHT -> FolioLightTokens
        AppThemeMode.DARK -> FolioDarkTokens
        AppThemeMode.EINK -> FolioEinkTokens
        AppThemeMode.SYSTEM -> if (sysDark) FolioDarkTokens else FolioLightTokens
    }

    CompositionLocalProvider(LocalFolioColors provides tokens) {
        MaterialTheme(
            colorScheme = tokens.toMaterialScheme(),
            typography = FolioTypography,
            content = content,
        )
    }
}

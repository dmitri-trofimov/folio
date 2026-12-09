package dev.vibecoder.folio.core.domain

import kotlinx.serialization.Serializable

@Serializable
enum class AppThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
    EINK,
}

@Serializable
enum class AppLanguage(val localeTag: String) {
    SYSTEM(""),
    EN("en"),
    RU("ru"),
}

@Serializable
enum class ReaderThemePreset {
    SYSTEM,
    LIGHT,
    SEPIA,
    GREY,
    DARK,
    CUSTOM,
}

@Serializable
enum class SideMarginPreset(val dp: Int) {
    NARROW(12),
    STANDARD(20),
    WIDE(32),
    EXTRA_WIDE(44),
    ;

    companion object {
        fun fromDp(dp: Int): SideMarginPreset = entries.minByOrNull { kotlin.math.abs(it.dp - dp) } ?: STANDARD
    }
}

@Serializable
enum class PageTurnMode {
    TAP_AND_SWIPE,
    TAP_ONLY,
    SWIPE_ONLY,
}

@Serializable
enum class PageAnimationMode {
    SLIDE,
    CURL,
    NONE,
}

@Serializable
enum class ScreenOrientationMode {
    AUTO,
    PORTRAIT,
    LANDSCAPE,
}

@Serializable
data class ReaderSettings(
    val theme: ReaderThemePreset = ReaderThemePreset.SEPIA,
    val customBgIndex: Int = 5,
    val customFontColorIndex: Int = 9,
    val fontFamily: String = "PT Serif",
    val fontSizeSp: Int = 20,
    val lineSpacingMultiplier: Float = 1.3f,
    val sideMarginDp: Int = 20,
    val justified: Boolean = true,
    val hyphenation: Boolean = true,
    val twoColumns: Boolean = false,
    val usePublisherTypography: Boolean = true,
    val verticalScroll: Boolean = false,
    val orientation: ScreenOrientationMode = ScreenOrientationMode.AUTO,
    val pageTurnMode: PageTurnMode = PageTurnMode.TAP_AND_SWIPE,
    val pageAnimation: PageAnimationMode = PageAnimationMode.SLIDE,
    val invertTapZones: Boolean = false,
    val volumeKeyPaging: Boolean = true,
    val brightnessGesture: Boolean = true,
    val keepScreenOn: Boolean = false,
    val useSystemBrightness: Boolean = true,
    val customBrightness: Float = 0.65f,
    val showStatusBar: Boolean = true,
    val showBookTitle: Boolean = true,
    val showProgressBar: Boolean = true,
)

@Serializable
data class ReadingGoalConfig(
    val annualBookTarget: Int = 12,
    val dailyMinutesTarget: Int = 30,
    val isEnabled: Boolean = false,
)

object FolioCustomSwatches {
    val backgrounds: List<Long> = listOf(
        0xFFFFFFFFL, 0xFFE6ECEDL, 0xFFAFB7BCL, 0xFF487B62L, 0xFF232323L,
        0xFFF0EAD9L, 0xFFD2DEFCL, 0xFF69797BL, 0xFF182D3FL, 0xFF000000L,
    )

    val fontColors: List<Long> = listOf(
        0xFFFFFFFFL, 0xFFE6D1C3L, 0xFFC7D6A3L, 0xFF51616DL, 0xFF442F54L,
        0xFFF2E79AL, 0xFFBFBFBFL, 0xFF5E4038L, 0xFF0B3D5AL, 0xFF000000L,
    )

    val quoteHighlights: List<Long> = listOf(
        0xFFEECC04L, // Yellow
        0xFFFF9900L, // Peach
        0xFF04BE5AL, // Green
        0xFF0085FFL, // Blue
        0xFF8F00FFL, // Purple
    )

    val placeholderCoverColors: List<Long> = listOf(
        0xFF4D82AFL,
        0xFF63BE65L,
        0xFFED8D92L,
        0xFF79466AL,
        0xFFF8DD7DL,
    )

    val bundledFontFamilies: List<String> = listOf(
        "PT Serif",
        "PT Sans",
        "Fira Sans",
        "FiraGO",
        "Source Sans 3",
        "Noto Sans",
        "Open Sans",
        "Atkinson Hyperlegible Next",
        "Roboto",
        "Merriweather",
        "EB Garamond",
        "System Sans",
        "System Serif",
    )
}

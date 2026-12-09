package dev.vibecoder.folio.core.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.vibecoder.folio.core.domain.AppLanguage
import dev.vibecoder.folio.core.domain.AppThemeMode
import dev.vibecoder.folio.core.domain.PageAnimationMode
import dev.vibecoder.folio.core.domain.PageTurnMode
import dev.vibecoder.folio.core.domain.ReaderSettings
import dev.vibecoder.folio.core.domain.ReaderThemePreset
import dev.vibecoder.folio.core.domain.ReadingGoalConfig
import dev.vibecoder.folio.core.domain.ScreenOrientationMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.folioDataStore: DataStore<Preferences> by preferencesDataStore(name = "folio_preferences")

data class AppPreferencesState(
    val appThemeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val appLanguage: AppLanguage = AppLanguage.SYSTEM,
    val activeBookId: String? = null,
    val lastScreenWasReader: Boolean = false,
    val readerSettings: ReaderSettings = ReaderSettings(),
    val readingGoal: ReadingGoalConfig = ReadingGoalConfig(),
)

class FolioPreferencesRepository(private val context: Context) {

    private object Keys {
        val APP_THEME_MODE = stringPreferencesKey("app_theme_mode")
        val APP_LANGUAGE = stringPreferencesKey("app_language")
        val ACTIVE_BOOK_ID = stringPreferencesKey("active_book_id")
        val LAST_SCREEN_WAS_READER = booleanPreferencesKey("last_screen_was_reader")

        val READER_THEME = stringPreferencesKey("reader_theme")
        val CUSTOM_BG_INDEX = intPreferencesKey("custom_bg_index")
        val CUSTOM_FONT_COLOR_INDEX = intPreferencesKey("custom_font_color_index")
        val FONT_FAMILY = stringPreferencesKey("font_family")
        val FONT_SIZE_SP = intPreferencesKey("font_size_sp")
        val LINE_SPACING = floatPreferencesKey("line_spacing")
        val SIDE_MARGIN_DP = intPreferencesKey("side_margin_dp")
        val JUSTIFIED = booleanPreferencesKey("justified")
        val HYPHENATION = booleanPreferencesKey("hyphenation")
        val TWO_COLUMNS = booleanPreferencesKey("two_columns")
        val USE_PUBLISHER_TYPOGRAPHY = booleanPreferencesKey("use_publisher_typography")
        val VERTICAL_SCROLL = booleanPreferencesKey("vertical_scroll")
        val ORIENTATION = stringPreferencesKey("orientation")
        val PAGE_TURN_MODE = stringPreferencesKey("page_turn_mode")
        val PAGE_ANIMATION = stringPreferencesKey("page_animation")
        val INVERT_TAP_ZONES = booleanPreferencesKey("invert_tap_zones")
        val VOLUME_KEY_PAGING = booleanPreferencesKey("volume_key_paging")
        val BRIGHTNESS_GESTURE = booleanPreferencesKey("brightness_gesture")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val USE_SYSTEM_BRIGHTNESS = booleanPreferencesKey("use_system_brightness")
        val CUSTOM_BRIGHTNESS = floatPreferencesKey("custom_brightness")
        val SHOW_STATUS_BAR = booleanPreferencesKey("show_status_bar")
        val SHOW_BOOK_TITLE = booleanPreferencesKey("show_book_title")
        val SHOW_PROGRESS_BAR = booleanPreferencesKey("show_progress_bar")

        val GOAL_ENABLED = booleanPreferencesKey("goal_enabled")
        val GOAL_ANNUAL_BOOKS = intPreferencesKey("goal_annual_books")
        val GOAL_DAILY_MINUTES = intPreferencesKey("goal_daily_minutes")
    }

    val state: Flow<AppPreferencesState> = context.folioDataStore.data.map { prefs ->
        AppPreferencesState(
            appThemeMode = enumOrDefault(prefs[Keys.APP_THEME_MODE], AppThemeMode.SYSTEM),
            appLanguage = enumOrDefault(prefs[Keys.APP_LANGUAGE], AppLanguage.SYSTEM),
            activeBookId = prefs[Keys.ACTIVE_BOOK_ID],
            lastScreenWasReader = prefs[Keys.LAST_SCREEN_WAS_READER] ?: false,
            readerSettings = ReaderSettings(
                theme = enumOrDefault(prefs[Keys.READER_THEME], ReaderThemePreset.SEPIA),
                customBgIndex = (prefs[Keys.CUSTOM_BG_INDEX] ?: 5).coerceIn(0, 9),
                customFontColorIndex = (prefs[Keys.CUSTOM_FONT_COLOR_INDEX] ?: 9).coerceIn(0, 9),
                fontFamily = prefs[Keys.FONT_FAMILY] ?: "PT Serif",
                fontSizeSp = (prefs[Keys.FONT_SIZE_SP] ?: 20).coerceIn(12, 36),
                lineSpacingMultiplier = (prefs[Keys.LINE_SPACING] ?: 1.3f).coerceIn(1.0f, 2.0f),
                sideMarginDp = (prefs[Keys.SIDE_MARGIN_DP] ?: 20).coerceIn(12, 48),
                justified = prefs[Keys.JUSTIFIED] ?: true,
                hyphenation = prefs[Keys.HYPHENATION] ?: true,
                twoColumns = prefs[Keys.TWO_COLUMNS] ?: false,
                usePublisherTypography = prefs[Keys.USE_PUBLISHER_TYPOGRAPHY] ?: true,
                verticalScroll = prefs[Keys.VERTICAL_SCROLL] ?: false,
                orientation = enumOrDefault(prefs[Keys.ORIENTATION], ScreenOrientationMode.AUTO),
                pageTurnMode = enumOrDefault(prefs[Keys.PAGE_TURN_MODE], PageTurnMode.TAP_AND_SWIPE),
                pageAnimation = enumOrDefault(prefs[Keys.PAGE_ANIMATION], PageAnimationMode.SLIDE),
                invertTapZones = prefs[Keys.INVERT_TAP_ZONES] ?: false,
                volumeKeyPaging = prefs[Keys.VOLUME_KEY_PAGING] ?: true,
                brightnessGesture = prefs[Keys.BRIGHTNESS_GESTURE] ?: true,
                keepScreenOn = prefs[Keys.KEEP_SCREEN_ON] ?: false,
                useSystemBrightness = prefs[Keys.USE_SYSTEM_BRIGHTNESS] ?: true,
                customBrightness = (prefs[Keys.CUSTOM_BRIGHTNESS] ?: 0.65f).coerceIn(0.02f, 1.0f),
                showStatusBar = prefs[Keys.SHOW_STATUS_BAR] ?: true,
                showBookTitle = prefs[Keys.SHOW_BOOK_TITLE] ?: true,
                showProgressBar = prefs[Keys.SHOW_PROGRESS_BAR] ?: true,
            ),
            readingGoal = ReadingGoalConfig(
                annualBookTarget = (prefs[Keys.GOAL_ANNUAL_BOOKS] ?: 12).coerceIn(1, 365),
                dailyMinutesTarget = (prefs[Keys.GOAL_DAILY_MINUTES] ?: 30).coerceIn(5, 480),
                isEnabled = prefs[Keys.GOAL_ENABLED] ?: false,
            ),
        )
    }

    suspend fun setAppThemeMode(mode: AppThemeMode) {
        context.folioDataStore.edit { it[Keys.APP_THEME_MODE] = mode.name }
    }

    suspend fun setAppLanguage(language: AppLanguage) {
        context.folioDataStore.edit { it[Keys.APP_LANGUAGE] = language.name }
    }

    suspend fun setActiveBookId(bookId: String?) {
        context.folioDataStore.edit { prefs ->
            if (bookId == null) prefs.remove(Keys.ACTIVE_BOOK_ID) else prefs[Keys.ACTIVE_BOOK_ID] = bookId
        }
    }

    suspend fun setLastScreenWasReader(inReader: Boolean) {
        context.folioDataStore.edit { prefs ->
            prefs[Keys.LAST_SCREEN_WAS_READER] = inReader
        }
    }

    suspend fun updateReaderSettings(transform: (ReaderSettings) -> ReaderSettings): ReaderSettings {
        var updated = ReaderSettings()
        context.folioDataStore.edit { prefs ->
            val current = ReaderSettings(
                theme = enumOrDefault(prefs[Keys.READER_THEME], ReaderThemePreset.SEPIA),
                customBgIndex = (prefs[Keys.CUSTOM_BG_INDEX] ?: 5).coerceIn(0, 9),
                customFontColorIndex = (prefs[Keys.CUSTOM_FONT_COLOR_INDEX] ?: 9).coerceIn(0, 9),
                fontFamily = prefs[Keys.FONT_FAMILY] ?: "PT Serif",
                fontSizeSp = (prefs[Keys.FONT_SIZE_SP] ?: 20).coerceIn(12, 36),
                lineSpacingMultiplier = (prefs[Keys.LINE_SPACING] ?: 1.3f).coerceIn(1.0f, 2.0f),
                sideMarginDp = (prefs[Keys.SIDE_MARGIN_DP] ?: 20).coerceIn(12, 48),
                justified = prefs[Keys.JUSTIFIED] ?: true,
                hyphenation = prefs[Keys.HYPHENATION] ?: true,
                twoColumns = prefs[Keys.TWO_COLUMNS] ?: false,
                usePublisherTypography = prefs[Keys.USE_PUBLISHER_TYPOGRAPHY] ?: true,
                verticalScroll = prefs[Keys.VERTICAL_SCROLL] ?: false,
                orientation = enumOrDefault(prefs[Keys.ORIENTATION], ScreenOrientationMode.AUTO),
                pageTurnMode = enumOrDefault(prefs[Keys.PAGE_TURN_MODE], PageTurnMode.TAP_AND_SWIPE),
                pageAnimation = enumOrDefault(prefs[Keys.PAGE_ANIMATION], PageAnimationMode.SLIDE),
                invertTapZones = prefs[Keys.INVERT_TAP_ZONES] ?: false,
                volumeKeyPaging = prefs[Keys.VOLUME_KEY_PAGING] ?: true,
                brightnessGesture = prefs[Keys.BRIGHTNESS_GESTURE] ?: true,
                keepScreenOn = prefs[Keys.KEEP_SCREEN_ON] ?: false,
                useSystemBrightness = prefs[Keys.USE_SYSTEM_BRIGHTNESS] ?: true,
                customBrightness = (prefs[Keys.CUSTOM_BRIGHTNESS] ?: 0.65f).coerceIn(0.02f, 1.0f),
                showStatusBar = prefs[Keys.SHOW_STATUS_BAR] ?: true,
                showBookTitle = prefs[Keys.SHOW_BOOK_TITLE] ?: true,
                showProgressBar = prefs[Keys.SHOW_PROGRESS_BAR] ?: true,
            )
            val next = transform(current)
            updated = next
            prefs[Keys.READER_THEME] = next.theme.name
            prefs[Keys.CUSTOM_BG_INDEX] = next.customBgIndex.coerceIn(0, 9)
            prefs[Keys.CUSTOM_FONT_COLOR_INDEX] = next.customFontColorIndex.coerceIn(0, 9)
            prefs[Keys.FONT_FAMILY] = next.fontFamily
            prefs[Keys.FONT_SIZE_SP] = next.fontSizeSp.coerceIn(12, 36)
            prefs[Keys.LINE_SPACING] = next.lineSpacingMultiplier.coerceIn(1.0f, 2.0f)
            prefs[Keys.SIDE_MARGIN_DP] = next.sideMarginDp.coerceIn(12, 48)
            prefs[Keys.JUSTIFIED] = next.justified
            prefs[Keys.HYPHENATION] = next.hyphenation
            prefs[Keys.TWO_COLUMNS] = next.twoColumns
            prefs[Keys.USE_PUBLISHER_TYPOGRAPHY] = next.usePublisherTypography
            prefs[Keys.VERTICAL_SCROLL] = next.verticalScroll
            prefs[Keys.ORIENTATION] = next.orientation.name
            prefs[Keys.PAGE_TURN_MODE] = next.pageTurnMode.name
            prefs[Keys.PAGE_ANIMATION] = next.pageAnimation.name
            prefs[Keys.INVERT_TAP_ZONES] = next.invertTapZones
            prefs[Keys.VOLUME_KEY_PAGING] = next.volumeKeyPaging
            prefs[Keys.BRIGHTNESS_GESTURE] = next.brightnessGesture
            prefs[Keys.KEEP_SCREEN_ON] = next.keepScreenOn
            prefs[Keys.USE_SYSTEM_BRIGHTNESS] = next.useSystemBrightness
            prefs[Keys.CUSTOM_BRIGHTNESS] = next.customBrightness.coerceIn(0.02f, 1.0f)
            prefs[Keys.SHOW_STATUS_BAR] = next.showStatusBar
            prefs[Keys.SHOW_BOOK_TITLE] = next.showBookTitle
            prefs[Keys.SHOW_PROGRESS_BAR] = next.showProgressBar
        }
        return updated
    }

    suspend fun resetReaderSettings(): ReaderSettings =
        updateReaderSettings { ReaderSettings() }

    suspend fun updateReadingGoal(config: ReadingGoalConfig) {
        context.folioDataStore.edit { prefs ->
            prefs[Keys.GOAL_ENABLED] = config.isEnabled
            prefs[Keys.GOAL_ANNUAL_BOOKS] = config.annualBookTarget.coerceIn(1, 365)
            prefs[Keys.GOAL_DAILY_MINUTES] = config.dailyMinutesTarget.coerceIn(5, 480)
        }
    }

    private inline fun <reified E : Enum<E>> enumOrDefault(raw: String?, default: E): E {
        if (raw.isNullOrBlank()) return default
        return enumValues<E>().firstOrNull { it.name == raw } ?: default
    }
}

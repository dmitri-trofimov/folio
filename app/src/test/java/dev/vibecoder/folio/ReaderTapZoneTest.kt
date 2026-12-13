package dev.vibecoder.folio

import com.google.common.truth.Truth.assertThat
import dev.vibecoder.folio.core.domain.PageTurnMode
import dev.vibecoder.folio.ui.screens.reader.CanvasTapAction
import dev.vibecoder.folio.ui.screens.reader.resolveCanvasTapAction
import org.junit.Test

class ReaderTapZoneTest {

    @Test
    fun `horizontal center strip toggles chrome regardless of vertical position or invert setting`() {
        val width = 1000f
        for (tapX in listOf(300f, 400f, 500f, 600f, 700f)) {
            for (invert in listOf(false, true)) {
                val action = resolveCanvasTapAction(
                    tapX = tapX,
                    width = width,
                    pageTurnMode = PageTurnMode.TAP_AND_SWIPE,
                    invertTapZones = invert,
                    showChrome = false,
                    showQuickSettings = false,
                )
                assertThat(action).isEqualTo(CanvasTapAction.TOGGLE_CHROME)
            }
        }
    }

    @Test
    fun `left and right strips turn pages symmetrically and respect invertTapZones`() {
        val width = 1000f

        assertThat(
            resolveCanvasTapAction(
                tapX = 299f,
                width = width,
                pageTurnMode = PageTurnMode.TAP_AND_SWIPE,
                invertTapZones = false,
                showChrome = false,
                showQuickSettings = false,
            ),
        ).isEqualTo(CanvasTapAction.PREV_PAGE)

        assertThat(
            resolveCanvasTapAction(
                tapX = 701f,
                width = width,
                pageTurnMode = PageTurnMode.TAP_AND_SWIPE,
                invertTapZones = false,
                showChrome = false,
                showQuickSettings = false,
            ),
        ).isEqualTo(CanvasTapAction.NEXT_PAGE)

        assertThat(
            resolveCanvasTapAction(
                tapX = 299f,
                width = width,
                pageTurnMode = PageTurnMode.TAP_ONLY,
                invertTapZones = true,
                showChrome = false,
                showQuickSettings = false,
            ),
        ).isEqualTo(CanvasTapAction.NEXT_PAGE)

        assertThat(
            resolveCanvasTapAction(
                tapX = 701f,
                width = width,
                pageTurnMode = PageTurnMode.TAP_ONLY,
                invertTapZones = true,
                showChrome = false,
                showQuickSettings = false,
            ),
        ).isEqualTo(CanvasTapAction.PREV_PAGE)
    }

    @Test
    fun `overlay state swipe-only mode and zero width never trigger page turns`() {
        val width = 1000f

        assertThat(
            resolveCanvasTapAction(
                tapX = 950f,
                width = width,
                pageTurnMode = PageTurnMode.TAP_AND_SWIPE,
                invertTapZones = false,
                showChrome = true,
                showQuickSettings = true,
            ),
        ).isEqualTo(CanvasTapAction.DISMISS_QUICK_SETTINGS)

        assertThat(
            resolveCanvasTapAction(
                tapX = 950f,
                width = width,
                pageTurnMode = PageTurnMode.TAP_AND_SWIPE,
                invertTapZones = false,
                showChrome = true,
                showQuickSettings = false,
            ),
        ).isEqualTo(CanvasTapAction.TOGGLE_CHROME)

        assertThat(
            resolveCanvasTapAction(
                tapX = 950f,
                width = width,
                pageTurnMode = PageTurnMode.SWIPE_ONLY,
                invertTapZones = false,
                showChrome = false,
                showQuickSettings = false,
            ),
        ).isEqualTo(CanvasTapAction.TOGGLE_CHROME)

        assertThat(
            resolveCanvasTapAction(
                tapX = 0f,
                width = 0f,
                pageTurnMode = PageTurnMode.TAP_AND_SWIPE,
                invertTapZones = false,
                showChrome = false,
                showQuickSettings = false,
            ),
        ).isEqualTo(CanvasTapAction.TOGGLE_CHROME)
    }
}

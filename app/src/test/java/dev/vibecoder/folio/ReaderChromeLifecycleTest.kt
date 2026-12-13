package dev.vibecoder.folio

import androidx.lifecycle.Lifecycle
import com.google.common.truth.Truth.assertThat
import dev.vibecoder.folio.ui.screens.reader.ReaderChromeLifecycleState
import dev.vibecoder.folio.ui.screens.reader.applyReaderLifecycleEvent
import org.junit.Test

class ReaderChromeLifecycleTest {

    @Test
    fun `leaving app dismisses reader chrome and quick settings immediately and resume reapplies immersive mode`() {
        val openChrome = ReaderChromeLifecycleState(
            showChrome = true,
            showQuickSettings = false,
            chromeResetGeneration = 0,
            immersiveReapplyTrigger = 0,
        )

        val paused = applyReaderLifecycleEvent(openChrome, Lifecycle.Event.ON_PAUSE)
        assertThat(paused).isEqualTo(openChrome)

        val stopped = applyReaderLifecycleEvent(paused, Lifecycle.Event.ON_STOP)
        assertThat(stopped.showChrome).isFalse()
        assertThat(stopped.showQuickSettings).isFalse()
        assertThat(stopped.chromeResetGeneration).isEqualTo(1)
        assertThat(stopped.immersiveReapplyTrigger).isEqualTo(0)

        val started = applyReaderLifecycleEvent(stopped, Lifecycle.Event.ON_START)
        assertThat(started).isEqualTo(stopped)

        val resumed = applyReaderLifecycleEvent(started, Lifecycle.Event.ON_RESUME)
        assertThat(resumed.showChrome).isFalse()
        assertThat(resumed.showQuickSettings).isFalse()
        assertThat(resumed.chromeResetGeneration).isEqualTo(1)
        assertThat(resumed.immersiveReapplyTrigger).isEqualTo(1)
    }

    @Test
    fun `leaving app with quick settings open dismisses quick settings and bumps reset generation`() {
        val openQuickSettings = ReaderChromeLifecycleState(
            showChrome = false,
            showQuickSettings = true,
            chromeResetGeneration = 2,
            immersiveReapplyTrigger = 3,
        )

        val stopped = applyReaderLifecycleEvent(openQuickSettings, Lifecycle.Event.ON_STOP)
        assertThat(stopped.showChrome).isFalse()
        assertThat(stopped.showQuickSettings).isFalse()
        assertThat(stopped.chromeResetGeneration).isEqualTo(3)
        assertThat(stopped.immersiveReapplyTrigger).isEqualTo(3)
    }

    @Test
    fun `leaving app while already full screen is a no-op and resume still reapplies immersive bars`() {
        val fullScreen = ReaderChromeLifecycleState(
            showChrome = false,
            showQuickSettings = false,
            chromeResetGeneration = 0,
            immersiveReapplyTrigger = 0,
        )

        val stopped = applyReaderLifecycleEvent(fullScreen, Lifecycle.Event.ON_STOP)
        assertThat(stopped).isEqualTo(fullScreen)

        val resumed = applyReaderLifecycleEvent(stopped, Lifecycle.Event.ON_RESUME)
        assertThat(resumed.chromeResetGeneration).isEqualTo(0)
        assertThat(resumed.immersiveReapplyTrigger).isEqualTo(1)
    }
}

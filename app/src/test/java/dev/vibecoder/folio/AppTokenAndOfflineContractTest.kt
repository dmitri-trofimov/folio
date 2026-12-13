package dev.vibecoder.folio

import androidx.compose.ui.graphics.Color
import com.google.common.truth.Truth.assertThat
import dev.vibecoder.folio.core.domain.FolioCustomSwatches
import dev.vibecoder.folio.core.domain.ReaderSettings
import dev.vibecoder.folio.core.domain.ReaderThemePreset
import dev.vibecoder.folio.ui.theme.FolioDarkTokens
import dev.vibecoder.folio.ui.theme.FolioEinkTokens
import dev.vibecoder.folio.ui.theme.FolioLightTokens
import dev.vibecoder.folio.ui.theme.ReaderPalettes
import java.io.File
import org.junit.Test

class AppTokenAndOfflineContractTest {

    @Test
    fun `litres parity brand and reader tokens match specification`() {
        assertThat(FolioLightTokens.brandAccent).isEqualTo(Color(0xFFFF5500))
        assertThat(FolioLightTokens.actionPrimary).isEqualTo(Color(0xFF262FAB))
        assertThat(FolioDarkTokens.actionPrimary).isEqualTo(Color(0xFF3D3DC7))
        assertThat(FolioLightTokens.actionSecondaryFill).isEqualTo(Color(0xFFEAEAF9))
        assertThat(FolioLightTokens.expressiveSettingsCanvas).isEqualTo(Color(0xFFF3F4F9))
        assertThat(FolioLightTokens.expressiveCardContainer).isEqualTo(Color(0xFFFFFFFF))
        assertThat(FolioDarkTokens.expressiveSettingsCanvas).isEqualTo(Color(0xFF070E24))
        assertThat(FolioDarkTokens.expressiveCardContainer).isEqualTo(Color(0xFF131C38))
        assertThat(FolioEinkTokens.isEink).isTrue()

        assertThat(ReaderPalettes.Sepia.pageBackground).isEqualTo(Color(0xFFF9F2E2))
        assertThat(ReaderPalettes.Sepia.overlayChromeSurface).isEqualTo(Color(0xFFF1ECD8))
        assertThat(ReaderPalettes.Sepia.activeTocRowFill).isEqualTo(Color(0xFFE4DEC2))
        assertThat(ReaderPalettes.Dark.pageBackground).isEqualTo(Color(0xFF000000))
        assertThat(ReaderPalettes.Dark.bodyText).isEqualTo(Color(0xFFC4C4C6))

        // O'Reilly callout & formula theme accent tokens
        assertThat(ReaderPalettes.Light.calloutAccent).isEqualTo(Color(0xFF24577A))
        assertThat(ReaderPalettes.Light.calloutBackground).isEqualTo(Color(0xFF24577A).copy(alpha = 0.065f))
        assertThat(ReaderPalettes.Sepia.calloutAccent).isEqualTo(Color(0xFF8C3F23))
        assertThat(ReaderPalettes.Sepia.calloutBackground).isEqualTo(Color(0xFF8C3F23).copy(alpha = 0.07f))
        assertThat(ReaderPalettes.Dark.calloutAccent).isEqualTo(Color(0xFF6CB0E0))
        assertThat(ReaderPalettes.Dark.calloutBackground).isEqualTo(Color(0xFF6CB0E0).copy(alpha = 0.085f))
        assertThat(ReaderPalettes.Grey.calloutAccent).isEqualTo(Color(0xFF6CB0E0))

        // Custom swatches select light-neutral, warm-sepia, or dark callout accent by background luminance/warmth
        val customWhite = ReaderPalettes.resolve(
            ReaderSettings(theme = ReaderThemePreset.CUSTOM, customBgIndex = 0),
            isEink = false,
            systemDark = false,
        )
        assertThat(customWhite.calloutAccent).isEqualTo(Color(0xFF24577A))
        val customWarm = ReaderPalettes.resolve(
            ReaderSettings(theme = ReaderThemePreset.CUSTOM, customBgIndex = 5),
            isEink = false,
            systemDark = false,
        )
        assertThat(customWarm.calloutAccent).isEqualTo(Color(0xFF8C3F23))
        val customDark = ReaderPalettes.resolve(
            ReaderSettings(theme = ReaderThemePreset.CUSTOM, customBgIndex = 9),
            isEink = false,
            systemDark = false,
        )
        assertThat(customDark.calloutAccent).isEqualTo(Color(0xFF6CB0E0))

        assertThat(FolioCustomSwatches.backgrounds).hasSize(10)
        assertThat(FolioCustomSwatches.fontColors).hasSize(10)
        assertThat(FolioCustomSwatches.quoteHighlights).hasSize(5)
    }

    @Test
    fun `all bundled book fonts are registered and backed by valid ttf assets`() {
        assertThat(FolioCustomSwatches.bundledFontFamilies).containsAtLeast(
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

        val assetsDir = listOf(
            File("src/main/assets/fonts"),
            File("app/src/main/assets/fonts"),
        ).firstOrNull { it.isDirectory }
        assertThat(assetsDir).isNotNull()

        val staticQuads = listOf("pt_serif", "pt_sans", "fira_sans", "firago", "jetbrains_mono_nl")
        val variablePairs = listOf(
            "source_sans_3",
            "noto_sans",
            "open_sans",
            "atkinson_hyperlegible_next",
            "roboto",
            "merriweather",
            "eb_garamond",
        )

        val expectedFiles = buildList {
            for (prefix in staticQuads) {
                add("${prefix}_regular.ttf")
                add("${prefix}_italic.ttf")
                add("${prefix}_bold.ttf")
                add("${prefix}_bold_italic.ttf")
            }
            for (prefix in variablePairs) {
                add("${prefix}_regular.ttf")
                add("${prefix}_italic.ttf")
            }
        }

        for (fileName in expectedFiles) {
            val file = File(assetsDir!!, fileName)
            assertThat(file.exists()).isTrue()
            assertThat(file.length()).isGreaterThan(10_000L)
            val magic = file.inputStream().use { input ->
                val buf = ByteArray(4)
                input.read(buf)
                buf.toList()
            }
            // TrueType 0x00010000 or OpenType 'OTTO'
            assertThat(magic).isIn(
                listOf(
                    listOf<Byte>(0x00, 0x01, 0x00, 0x00),
                    listOf<Byte>(0x4F, 0x54, 0x54, 0x4F),
                ),
            )
        }
    }
}

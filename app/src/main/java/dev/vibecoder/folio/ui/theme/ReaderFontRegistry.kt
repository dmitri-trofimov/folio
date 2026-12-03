package dev.vibecoder.folio.ui.theme

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import dev.vibecoder.folio.core.domain.FolioCustomSwatches
import java.io.File
import java.util.concurrent.ConcurrentHashMap

class ReaderFontRegistry(private val context: Context) {

    private val typefaceCache = ConcurrentHashMap<String, Typeface>()
    private val composeFontCache = ConcurrentHashMap<String, FontFamily>()
    private val customFontsDir = File(context.filesDir, "fonts").apply { mkdirs() }

    fun availableFontFamilies(): List<String> {
        val custom = customFontsDir.listFiles()
            ?.filter { it.isFile && (it.name.endsWith(".ttf", true) || it.name.endsWith(".otf", true)) }
            ?.map { it.nameWithoutExtension }
            ?.sorted()
            .orEmpty()
        return FolioCustomSwatches.bundledFontFamilies + custom
    }

    fun importCustomFont(uri: Uri): String? {
        return runCatching {
            val rawName = queryDisplayName(uri) ?: uri.lastPathSegment ?: "CustomFont.ttf"
            val ext = if (rawName.endsWith(".otf", true)) "otf" else "ttf"
            val baseName = rawName.substringBeforeLast('.').replace(Regex("[^a-zA-Z0-9 _\\-А-Яа-яЁё]"), "").trim()
                .ifBlank { "CustomFont" }
            val dst = File(customFontsDir, "$baseName.$ext")
            context.contentResolver.openInputStream(uri)?.use { input ->
                dst.outputStream().use { output -> input.copyTo(output) }
            }
            // Validate Android can parse the font file
            val tf = Typeface.createFromFile(dst)
            if (tf == Typeface.DEFAULT) {
                dst.delete()
                null
            } else {
                typefaceCache.clear()
                composeFontCache.clear()
                baseName
            }
        }.getOrNull()
    }

    fun resolveAndroidTypeface(family: String, bold: Boolean = false, italic: Boolean = false): Typeface {
        val key = "$family|$bold|$italic"
        typefaceCache[key]?.let { return it }

        val resolved = runCatching {
            when (family) {
                "System Sans" -> Typeface.create(Typeface.SANS_SERIF, styleFlag(bold, italic))
                "System Serif" -> Typeface.create(Typeface.SERIF, styleFlag(bold, italic))
                "PT Sans" -> loadStaticAssetQuad("pt_sans", bold, italic)
                "PT Serif" -> loadStaticAssetQuad("pt_serif", bold, italic)
                "Fira Sans" -> loadStaticAssetQuad("fira_sans", bold, italic)
                "FiraGO" -> loadStaticAssetQuad("firago", bold, italic)
                "Source Sans 3" -> loadVariableAssetPair("source_sans_3", bold, italic)
                "Noto Sans" -> loadVariableAssetPair("noto_sans", bold, italic)
                "Atkinson Hyperlegible Next" -> loadVariableAssetPair("atkinson_hyperlegible_next", bold, italic)
                "Roboto" -> loadVariableAssetPair("roboto", bold, italic)
                "Open Sans" -> loadVariableAssetPair("open_sans", bold, italic)
                "Merriweather" -> loadVariableAssetPair("merriweather", bold, italic)
                "EB Garamond" -> loadVariableAssetPair("eb_garamond", bold, italic)
                else -> {
                    val customFile = customFontsDir.listFiles()?.firstOrNull {
                        it.nameWithoutExtension.equals(family, ignoreCase = true)
                    }
                    if (customFile != null && customFile.exists()) {
                        Typeface.create(Typeface.createFromFile(customFile), styleFlag(bold, italic))
                    } else {
                        loadStaticAssetQuad("pt_serif", bold, italic)
                    }
                }
            }
        }.getOrElse {
            Typeface.create(Typeface.SERIF, styleFlag(bold, italic))
        }

        typefaceCache[key] = resolved
        return resolved
    }

    fun resolveComposeFontFamily(family: String): FontFamily {
        composeFontCache[family]?.let { return it }

        val built = runCatching {
            when (family) {
                "System Sans" -> FontFamily.SansSerif
                "System Serif" -> FontFamily.Serif
                "PT Sans" -> buildStaticComposeQuad("pt_sans")
                "PT Serif" -> buildStaticComposeQuad("pt_serif")
                "Fira Sans" -> buildStaticComposeQuad("fira_sans")
                "FiraGO" -> buildStaticComposeQuad("firago")
                "Source Sans 3" -> buildVariableComposeQuad("source_sans_3")
                "Noto Sans" -> buildVariableComposeQuad("noto_sans")
                "Atkinson Hyperlegible Next" -> buildVariableComposeQuad("atkinson_hyperlegible_next")
                "Roboto" -> buildVariableComposeQuad("roboto")
                "Open Sans" -> buildVariableComposeQuad("open_sans")
                "Merriweather" -> buildVariableComposeQuad("merriweather")
                "EB Garamond" -> buildVariableComposeQuad("eb_garamond")
                else -> {
                    val customFile = customFontsDir.listFiles()?.firstOrNull {
                        it.nameWithoutExtension.equals(family, ignoreCase = true)
                    }
                    if (customFile != null && customFile.exists()) {
                        FontFamily(
                            Font(file = customFile, weight = FontWeight.Normal, style = FontStyle.Normal),
                            Font(file = customFile, weight = FontWeight.Bold, style = FontStyle.Normal),
                        )
                    } else {
                        buildStaticComposeQuad("pt_serif")
                    }
                }
            }
        }.getOrElse {
            FontFamily.Serif
        }

        composeFontCache[family] = built
        return built
    }

    private fun buildStaticComposeQuad(prefix: String): FontFamily = FontFamily(
        Font(path = "fonts/${prefix}_regular.ttf", assetManager = context.assets, weight = FontWeight.Normal, style = FontStyle.Normal),
        Font(path = "fonts/${prefix}_italic.ttf", assetManager = context.assets, weight = FontWeight.Normal, style = FontStyle.Italic),
        Font(path = "fonts/${prefix}_bold.ttf", assetManager = context.assets, weight = FontWeight.SemiBold, style = FontStyle.Normal),
        Font(path = "fonts/${prefix}_bold.ttf", assetManager = context.assets, weight = FontWeight.Bold, style = FontStyle.Normal),
        Font(path = "fonts/${prefix}_bold_italic.ttf", assetManager = context.assets, weight = FontWeight.Bold, style = FontStyle.Italic),
    )

    @OptIn(ExperimentalTextApi::class)
    private fun buildVariableComposeQuad(prefix: String): FontFamily = FontFamily(
        Font(
            path = "fonts/${prefix}_regular.ttf",
            assetManager = context.assets,
            weight = FontWeight.Normal,
            style = FontStyle.Normal,
            variationSettings = FontVariation.Settings(FontVariation.weight(400)),
        ),
        Font(
            path = "fonts/${prefix}_italic.ttf",
            assetManager = context.assets,
            weight = FontWeight.Normal,
            style = FontStyle.Italic,
            variationSettings = FontVariation.Settings(FontVariation.weight(400)),
        ),
        Font(
            path = "fonts/${prefix}_regular.ttf",
            assetManager = context.assets,
            weight = FontWeight.SemiBold,
            style = FontStyle.Normal,
            variationSettings = FontVariation.Settings(FontVariation.weight(600)),
        ),
        Font(
            path = "fonts/${prefix}_regular.ttf",
            assetManager = context.assets,
            weight = FontWeight.Bold,
            style = FontStyle.Normal,
            variationSettings = FontVariation.Settings(FontVariation.weight(700)),
        ),
        Font(
            path = "fonts/${prefix}_italic.ttf",
            assetManager = context.assets,
            weight = FontWeight.Bold,
            style = FontStyle.Italic,
            variationSettings = FontVariation.Settings(FontVariation.weight(700)),
        ),
    )

    private fun loadStaticAssetQuad(prefix: String, bold: Boolean, italic: Boolean): Typeface {
        val suffix = when {
            bold && italic -> "bold_italic"
            bold -> "bold"
            italic -> "italic"
            else -> "regular"
        }
        return Typeface.createFromAsset(context.assets, "fonts/${prefix}_${suffix}.ttf")
    }

    private fun loadVariableAssetPair(prefix: String, bold: Boolean, italic: Boolean): Typeface {
        val file = if (italic) "fonts/${prefix}_italic.ttf" else "fonts/${prefix}_regular.ttf"
        val weight = if (bold) 700 else 400
        return Typeface.Builder(context.assets, file)
            .setFontVariationSettings("'wght' $weight")
            .setWeight(weight)
            .setItalic(italic)
            .build()
            ?: Typeface.create(Typeface.createFromAsset(context.assets, file), styleFlag(bold, italic))
    }

    private fun styleFlag(bold: Boolean, italic: Boolean): Int = when {
        bold && italic -> Typeface.BOLD_ITALIC
        bold -> Typeface.BOLD
        italic -> Typeface.ITALIC
        else -> Typeface.NORMAL
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
    }
}

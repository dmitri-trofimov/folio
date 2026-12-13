package dev.vibecoder.folio.ui.theme

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import dev.vibecoder.folio.core.domain.DashSpacePair
import dev.vibecoder.folio.core.domain.FolioCustomSwatches
import dev.vibecoder.folio.core.domain.PublisherFontFace
import java.io.File
import java.util.concurrent.ConcurrentHashMap

class ReaderFontRegistry(private val context: Context) {

    private val typefaceCache = ConcurrentHashMap<String, Typeface>()
    private val bookTypefaceCache = ConcurrentHashMap<String, Typeface>()
    private val composeFontCache = ConcurrentHashMap<String, FontFamily>()
    private val bookComposeFontCache = ConcurrentHashMap<String, FontFamily>()
    private val dashSpaceCache = ConcurrentHashMap<String, DashSpacePair>()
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
                dashSpaceCache.clear()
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
                "JetBrains Mono NL", "JetBrains Mono" -> loadStaticAssetQuad("jetbrains_mono_nl", bold, italic)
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
                "JetBrains Mono NL", "JetBrains Mono" -> buildStaticComposeQuad("jetbrains_mono_nl")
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

    /**
     * Builds a book-scoped Android [Typeface] resolver that prioritizes embedded EPUB `@font-face`
     * assets for [bookId] while seamlessly falling back to [fallbackFamily] (or global Folio fonts).
     */
    fun createBookScopedTypefaceResolver(
        bookId: String,
        contentRevision: Int,
        fallbackFamily: String,
        publisherFonts: List<PublisherFontFace>,
        extractedAssets: Map<String, String>,
    ): (family: String, bold: Boolean, italic: Boolean) -> Typeface {
        if (publisherFonts.isEmpty()) {
            return { family, bold, italic -> resolveAndroidTypeface(family, bold, italic) }
        }
        val byFamilyLower = publisherFonts.groupBy { it.family.lowercase() }
        return resolver@{ requestedFamily, bold, italic ->
            val faces = byFamilyLower[requestedFamily.lowercase()]
                ?: return@resolver resolveAndroidTypeface(requestedFamily, bold, italic)

            val bestFace = faces.firstOrNull { it.bold == bold && it.italic == italic }
                ?: faces.firstOrNull { it.italic == italic }
                ?: faces.firstOrNull { it.bold == bold }
                ?: faces.first()

            val assetPath = extractedAssets[bestFace.assetId]
                ?: extractedAssets.entries.firstOrNull { it.key.equals(bestFace.assetId, ignoreCase = true) }?.value

            if (assetPath.isNullOrBlank()) {
                return@resolver resolveAndroidTypeface(fallbackFamily, bold, italic)
            }

            val cacheKey = "$bookId@$contentRevision|$assetPath|$bold|$italic"
            bookTypefaceCache[cacheKey]?.let { return@resolver it }

            val loaded = runCatching {
                val file = File(assetPath)
                if (!file.exists() || !file.isFile || file.length() < 32L) return@runCatching null
                val rawTf = Typeface.createFromFile(file)
                if (rawTf == null || rawTf == Typeface.DEFAULT) {
                    null
                } else {
                    val needSynthBold = bold && !bestFace.bold
                    val needSynthItalic = italic && !bestFace.italic
                    if (needSynthBold || needSynthItalic) {
                        Typeface.create(rawTf, styleFlag(needSynthBold, needSynthItalic))
                    } else {
                        rawTf
                    }
                }
            }.getOrNull() ?: resolveAndroidTypeface(fallbackFamily, bold, italic)

            bookTypefaceCache[cacheKey] = loaded
            loaded
        }
    }

    fun resolveBookScopedComposeFontFamily(
        bookId: String,
        contentRevision: Int,
        requestedFamily: String?,
        fallbackFamily: String,
        publisherFonts: List<PublisherFontFace>,
        extractedAssets: Map<String, String>,
    ): FontFamily {
        if (requestedFamily.isNullOrBlank() || publisherFonts.isEmpty()) {
            return resolveComposeFontFamily(fallbackFamily)
        }
        val faces = publisherFonts.filter { it.family.equals(requestedFamily, ignoreCase = true) }
        if (faces.isEmpty()) {
            return resolveComposeFontFamily(requestedFamily)
        }
        val cacheKey = "$bookId@$contentRevision|${requestedFamily.lowercase()}"
        bookComposeFontCache[cacheKey]?.let { return it }

        val built = runCatching {
            val fontEntries = faces.mapNotNull { face ->
                val path = extractedAssets[face.assetId]
                    ?: extractedAssets.entries.firstOrNull { it.key.equals(face.assetId, ignoreCase = true) }?.value
                    ?: return@mapNotNull null
                val file = File(path)
                if (!file.exists() || !file.isFile) return@mapNotNull null
                Font(
                    file = file,
                    weight = if (face.bold) FontWeight.Bold else FontWeight.Normal,
                    style = if (face.italic) FontStyle.Italic else FontStyle.Normal,
                )
            }
            if (fontEntries.isNotEmpty()) FontFamily(fontEntries) else null
        }.getOrNull() ?: resolveComposeFontFamily(fallbackFamily)

        bookComposeFontCache[cacheKey] = built
        return built
    }

    /**
     * Verifies via [Paint.hasGlyph] and [Paint.measureText] that [DashSpacePair.NARROW]
     * (`U+202F` + `U+2009`) is supported, non-tofu, and visually symmetric for [family].
     * Falls back to `U+00A0` + `U+2005` (or `U+00A0` + `U+2004`) if a font renders the narrow
     * spaces missing or noticeably asymmetric.
     */
    fun resolveDashSpacePair(family: String): DashSpacePair {
        dashSpaceCache[family]?.let { return it }
        val resolved = runCatching {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = resolveAndroidTypeface(family, bold = false, italic = false)
                textSize = 100f
            }
            selectBestDashSpacePair(family, paint)
        }.getOrElse { DashSpacePair.NARROW }
        dashSpaceCache[family] = resolved
        return resolved
    }

    private fun selectBestDashSpacePair(family: String, paint: Paint): DashSpacePair {
        val candidates = listOf(
            DashSpacePair.NARROW,
            DashSpacePair.FALLBACK_FOUR_PER_EM,
            DashSpacePair.FALLBACK_THREE_PER_EM,
        )
        // Measure at 100px: legitimate narrow/quarter/third spaces are well under 0.48em (48px),
        // whereas tofu/notdef boxes are ~0.50em–0.85em.
        val maxValidWidthPx = 48f
        val idealSymmetryRatio = 1.35f

        var bestValid: Pair<DashSpacePair, Float>? = null
        val diagnostics = StringBuilder()

        for (pair in candidates) {
            val lStr = pair.left.toString()
            val rStr = pair.right.toString()
            val hasL = paint.hasGlyph(lStr)
            val hasR = paint.hasGlyph(rStr)
            val wL = paint.measureText(lStr)
            val wR = paint.measureText(rStr)
            val valid = hasL && hasR && wL > 0.5f && wR > 0.5f && wL <= maxValidWidthPx && wR <= maxValidWidthPx
            val ratio = if (wL > 0f && wR > 0f) maxOf(wL, wR) / minOf(wL, wR) else Float.POSITIVE_INFINITY
            if (diagnostics.isNotEmpty()) diagnostics.append(" | ")
            diagnostics.append(
                "U+%04X/U+%04X(glyph=%b/%b,w=%.1f/%.1f,r=%.2f)".format(
                    pair.left.code, pair.right.code, hasL, hasR, wL, wR, ratio,
                ),
            )
            if (valid) {
                if (ratio <= idealSymmetryRatio) {
                    Log.d("FolioTypography", "Dash spaces [$family] -> U+%04X/U+%04X ($diagnostics)".format(pair.left.code, pair.right.code))
                    return pair
                }
                if (bestValid == null || ratio < bestValid.second) {
                    bestValid = pair to ratio
                }
            }
        }
        val chosen = bestValid?.first ?: DashSpacePair.NARROW
        Log.d("FolioTypography", "Dash spaces [$family] -> fallback U+%04X/U+%04X ($diagnostics)".format(chosen.left.code, chosen.right.code))
        return chosen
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
        return Typeface.createFromAsset(context.assets, "fonts/${prefix}_$suffix.ttf")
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

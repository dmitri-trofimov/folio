package dev.vibecoder.folio.core.parser.pagination

import android.graphics.Typeface
import android.text.TextPaint
import dev.vibecoder.folio.core.domain.BlockNode
import dev.vibecoder.folio.core.domain.BlockTextAlignment
import dev.vibecoder.folio.core.domain.BookDocument
import dev.vibecoder.folio.core.domain.BookLocator
import dev.vibecoder.folio.core.domain.CalloutMetrics
import dev.vibecoder.folio.core.domain.CodeBlockMetrics
import dev.vibecoder.folio.core.domain.DashSpacePair
import dev.vibecoder.folio.core.domain.EpigraphMetrics
import dev.vibecoder.folio.core.domain.FormulaMetrics
import dev.vibecoder.folio.core.domain.InlineSpan
import dev.vibecoder.folio.core.domain.LineJustificationPlanner
import dev.vibecoder.folio.core.domain.ListHangingMetrics
import dev.vibecoder.folio.core.domain.PageElementSlice
import dev.vibecoder.folio.core.domain.PageSliceKind
import dev.vibecoder.folio.core.domain.PaginatedBook
import dev.vibecoder.folio.core.domain.PaginationConfig
import dev.vibecoder.folio.core.domain.PublisherBookStyle
import dev.vibecoder.folio.core.domain.QuoteCalloutMetrics
import dev.vibecoder.folio.core.domain.ReaderTypography
import dev.vibecoder.folio.core.domain.ReflowPage
import dev.vibecoder.folio.core.domain.SpanStyleType
import dev.vibecoder.folio.core.domain.StyledText
import dev.vibecoder.folio.core.domain.isStandalonePageImageBlock
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToInt

data class MeasuredLine(
    val startOffset: Int,
    val endOffset: Int,
    val heightPx: Int,
    val hasAutoHyphen: Boolean = false,
)

interface BlockLineMeasurer {
    fun measureTextLines(
        text: String,
        widthPx: Int,
        fontSizePx: Float,
        lineSpacingMultiplier: Float,
        bold: Boolean,
        italic: Boolean,
        monospace: Boolean,
        centered: Boolean,
        justified: Boolean,
        hyphenation: Boolean,
        firstLineIndentPx: Int,
        lang: String,
        explicitLineHeightPx: Int? = null,
        fontSizeSp: Float? = null,
        firstLineIndentSp: Float = 0f,
        justifyLastLine: Boolean = false,
        spans: List<InlineSpan> = emptyList(),
        alignEnd: Boolean = false,
        fontFamilyOverride: String? = null,
        letterSpacingEm: Float = 0f,
    ): List<MeasuredLine>

    /**
     * Checks whether rolling a hyphenated word off the bottom of a justified page would
     * stretch the remaining spaces on `[lineStart, lineVisibleEnd)` beyond
     * [LineJustificationPlanner.MAX_COMFORTABLE_ROLLBACK_SPACE_EM].
     */
    fun wouldRollbackExceedComfortableSpace(
        text: String,
        spans: List<InlineSpan>,
        leadingFixedSpaceIndices: Set<Int>,
        lineStart: Int,
        lineVisibleEnd: Int,
        targetWidthPx: Float,
        fontSizePx: Float,
        bold: Boolean,
        italic: Boolean,
        monospace: Boolean,
        lang: String,
        fontFamilyOverride: String? = null,
    ): Boolean = false
}

/**
 * Pure Kotlin deterministic line-breaker used in JVM unit tests (and as fallback when native StaticLayout is stubbed).
 * Guarantees exact half-open character partitions `[0, c1), [c1, c2), ..., [ck, text.length)`.
 */
object ProportionalLineMeasurer : BlockLineMeasurer {
    override fun measureTextLines(
        text: String,
        widthPx: Int,
        fontSizePx: Float,
        lineSpacingMultiplier: Float,
        bold: Boolean,
        italic: Boolean,
        monospace: Boolean,
        centered: Boolean,
        justified: Boolean,
        hyphenation: Boolean,
        firstLineIndentPx: Int,
        lang: String,
        explicitLineHeightPx: Int?,
        fontSizeSp: Float?,
        firstLineIndentSp: Float,
        justifyLastLine: Boolean,
        spans: List<InlineSpan>,
        alignEnd: Boolean,
        fontFamilyOverride: String?,
        letterSpacingEm: Float,
    ): List<MeasuredLine> {
        val lineHeightPx = (explicitLineHeightPx ?: ceil(fontSizePx * lineSpacingMultiplier * 1.08f).roundToInt()).coerceAtLeast(12)
        if (text.isEmpty()) {
            return listOf(MeasuredLine(0, 0, lineHeightPx))
        }

        val charWidthFactor = when {
            monospace -> 0.61f
            bold -> 0.59f
            else -> 0.54f
        } + letterSpacingEm.coerceAtLeast(0f)
        val avgCharPx = (fontSizePx * charWidthFactor).coerceAtLeast(4f)
        val safeWidthPx = widthPx.coerceAtLeast((fontSizePx * 4).roundToInt())

        val lines = mutableListOf<MeasuredLine>()
        var cursor = 0
        var isFirstLineOfPara = true

        while (cursor < text.length) {
            val availPx = (safeWidthPx - if (isFirstLineOfPara) firstLineIndentPx else 0)
                .coerceAtLeast((fontSizePx * 2).roundToInt())
            val maxChars = (availPx / avgCharPx).toInt().coerceAtLeast(1)

            val nlIdx = text.indexOf('\n', cursor)
            if (nlIdx in cursor..(cursor + maxChars)) {
                val nextEnd = (nlIdx + 1).coerceAtMost(text.length)
                lines += MeasuredLine(cursor, nextEnd, lineHeightPx)
                cursor = nextEnd
                isFirstLineOfPara = true
                continue
            }

            if (cursor + maxChars >= text.length) {
                lines += MeasuredLine(cursor, text.length, lineHeightPx)
                cursor = text.length
                break
            }

            val windowEnd = cursor + maxChars
            var breakAt = -1
            var brokeWithHyphen = false

            for (idx in windowEnd downTo (cursor + 1)) {
                val ch = text[idx - 1]
                if (isBreakableSpace(ch) || ch == '-') {
                    breakAt = idx
                    break
                }
            }

            if (breakAt == -1 && hyphenation && !monospace) {
                var wordStart = windowEnd
                while (wordStart > cursor && text[wordStart - 1].isLetter()) wordStart--
                var wordEnd = windowEnd
                while (wordEnd < text.length && text[wordEnd].isLetter()) wordEnd++
                if (wordEnd - wordStart >= 5) {
                    val word = text.substring(wordStart, wordEnd)
                    val breaks = Hyphenator.findBreakOffsets(word, lang)
                    val bestSyllable = breaks.lastOrNull { wordStart + it <= windowEnd && wordStart + it > cursor }
                    if (bestSyllable != null) {
                        breakAt = wordStart + bestSyllable
                        brokeWithHyphen = true
                    }
                }
            }

            if (breakAt <= cursor) {
                breakAt = windowEnd.coerceAtMost(text.length)
            }

            while (breakAt < text.length && isBreakableSpace(text[breakAt])) {
                breakAt++
            }

            lines += MeasuredLine(cursor, breakAt, lineHeightPx, hasAutoHyphen = brokeWithHyphen)
            cursor = breakAt
            isFirstLineOfPara = false
        }

        return lines
    }

    override fun wouldRollbackExceedComfortableSpace(
        text: String,
        spans: List<InlineSpan>,
        leadingFixedSpaceIndices: Set<Int>,
        lineStart: Int,
        lineVisibleEnd: Int,
        targetWidthPx: Float,
        fontSizePx: Float,
        bold: Boolean,
        italic: Boolean,
        monospace: Boolean,
        lang: String,
        fontFamilyOverride: String?,
    ): Boolean {
        if (lineVisibleEnd <= lineStart || targetWidthPx <= 0f || fontSizePx <= 0f) return false
        val charWidthFactor = when {
            monospace -> 0.61f
            bold -> 0.59f
            else -> 0.54f
        }
        val avgCharPx = (fontSizePx * charWidthFactor).coerceAtLeast(4f)
        val naturalWidthPx = (lineVisibleEnd - lineStart) * avgCharPx
        val baseSpaceWidthPx = (fontSizePx * 0.27f).coerceAtLeast(1f)
        val codeSpans = if (spans.isEmpty()) emptyList() else spans.filter { it.type == SpanStyleType.CODE && it.end > it.start }
        return LineJustificationPlanner.exceedsComfortableRollbackThreshold(
            text = text,
            lineStart = lineStart,
            lineVisibleEnd = lineVisibleEnd,
            codeSpans = codeSpans,
            leadingFixedSpaceIndices = leadingFixedSpaceIndices,
            naturalWidthPx = naturalWidthPx,
            targetWidthPx = targetWidthPx,
            baseSpaceWidthPx = baseSpaceWidthPx,
            fontSizePx = fontSizePx,
        )
    }

    private fun isBreakableSpace(ch: Char): Boolean =
        ch == ' ' || ch == '\t' || ch == '\u2009' || ch == '\u2005' || ch == '\u2004'
}

/**
 * Hardware-backed Android StaticLayout line measurer that delegates to ProportionalLineMeasurer
 * automatically when running inside uninstrumented JVM unit tests.
 */
class SmartAndroidLineMeasurer(
    private val typefaceResolver: ((family: String, bold: Boolean, italic: Boolean) -> Typeface?)? = null,
    private val fontFamily: String = "PT Serif",
) : BlockLineMeasurer {

    private data class PaintKey(
        val family: String,
        val fontSizeBits: Int,
        val bold: Boolean,
        val italic: Boolean,
        val monospace: Boolean,
        val lang: String,
    )

    private val paintCache = HashMap<PaintKey, TextPaint>(16)
    private var androidLayoutAvailable: Boolean? = null

    private fun obtainPaint(
        effectiveFamily: String,
        fontSizePx: Float,
        bold: Boolean,
        italic: Boolean,
        monospace: Boolean,
        lang: String,
    ): TextPaint {
        val normLang = lang.ifBlank { "en" }
        val key = PaintKey(effectiveFamily, fontSizePx.toBits(), bold, italic, monospace, normLang)
        paintCache[key]?.let { return it }

        val style = when {
            bold && italic -> Typeface.BOLD_ITALIC
            bold -> Typeface.BOLD
            italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        val created = TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            textSize = fontSizePx
            textLocale = Locale.forLanguageTag(normLang)
            typeface = if (monospace) {
                typefaceResolver?.invoke(CodeBlockMetrics.MONOSPACE_FONT_FAMILY, bold, italic)
                    ?: Typeface.create(Typeface.MONOSPACE, style)
            } else {
                typefaceResolver?.invoke(effectiveFamily, bold, italic)
                    ?: Typeface.create(
                        if (
                            effectiveFamily.contains("Sans", ignoreCase = true) ||
                            effectiveFamily.equals("Roboto", ignoreCase = true) ||
                            effectiveFamily.equals("FiraGO", ignoreCase = true) ||
                            effectiveFamily.contains("Atkinson", ignoreCase = true)
                        ) {
                            Typeface.SANS_SERIF
                        } else {
                            Typeface.SERIF
                        },
                        style,
                    )
            }
        }
        paintCache[key] = created
        return created
    }

    override fun measureTextLines(
        text: String,
        widthPx: Int,
        fontSizePx: Float,
        lineSpacingMultiplier: Float,
        bold: Boolean,
        italic: Boolean,
        monospace: Boolean,
        centered: Boolean,
        justified: Boolean,
        hyphenation: Boolean,
        firstLineIndentPx: Int,
        lang: String,
        explicitLineHeightPx: Int?,
        fontSizeSp: Float?,
        firstLineIndentSp: Float,
        justifyLastLine: Boolean,
        spans: List<InlineSpan>,
        alignEnd: Boolean,
        fontFamilyOverride: String?,
        letterSpacingEm: Float,
    ): List<MeasuredLine> {
        val effectiveFamily = fontFamilyOverride ?: fontFamily
        val composeLineH = (explicitLineHeightPx ?: ceil(fontSizePx * lineSpacingMultiplier).roundToInt()).coerceAtLeast(12)
        if (text.isEmpty()) {
            return listOf(MeasuredLine(0, 0, composeLineH))
        }
        fun fallbackMeasure(): List<MeasuredLine> = ProportionalLineMeasurer.measureTextLines(
            text = text,
            widthPx = widthPx,
            fontSizePx = fontSizePx,
            lineSpacingMultiplier = lineSpacingMultiplier,
            bold = bold,
            italic = italic,
            monospace = monospace,
            centered = centered,
            justified = justified,
            hyphenation = hyphenation,
            firstLineIndentPx = firstLineIndentPx,
            lang = lang,
            explicitLineHeightPx = explicitLineHeightPx,
            fontSizeSp = fontSizeSp,
            firstLineIndentSp = firstLineIndentSp,
            justifyLastLine = justifyLastLine,
            spans = spans,
            alignEnd = alignEnd,
            fontFamilyOverride = effectiveFamily,
            letterSpacingEm = letterSpacingEm,
        )
        if (androidLayoutAvailable == false) {
            return fallbackMeasure()
        }
        return try {
            val probePaint = obtainPaint(effectiveFamily, fontSizePx, bold, italic, monospace, lang)
            val avail = androidLayoutAvailable ?: (probePaint.measureText("M") > 0f).also { androidLayoutAvailable = it }
            if (!avail) {
                return fallbackMeasure()
            }

            // Share the exact same Pass 1 StaticLayout builder (greedy soft-hyphen bilingual RU+EN,
            // BREAK_STRATEGY_SIMPLE, real InlineSpan metrics) used by FolioRichText renderer!
            val pass1 = FolioTextLayoutEngine.computePass1Lines(
                prepared = dev.vibecoder.folio.core.domain.PreparedLayoutText(text),
                spans = spans,
                widthPx = widthPx,
                fontFamily = effectiveFamily,
                fontSizePx = fontSizePx,
                bold = bold,
                italic = italic,
                monospace = monospace,
                centered = centered,
                hyphenation = hyphenation,
                firstLineIndentPx = firstLineIndentPx,
                lang = lang,
                typefaceResolver = typefaceResolver,
                alignEnd = alignEnd,
                letterSpacingEm = letterSpacingEm,
            )

            if (pass1.lines.isEmpty()) {
                return fallbackMeasure()
            }

            val measured = ArrayList<MeasuredLine>(pass1.lines.size)
            for (line in pass1.lines) {
                if (line.endOffset > line.startOffset) {
                    measured += MeasuredLine(line.startOffset, line.endOffset, composeLineH, hasAutoHyphen = line.hasAutoHyphen)
                }
            }
            if (measured.isEmpty()) {
                fallbackMeasure()
            } else {
                measured
            }
        } catch (_: Throwable) {
            fallbackMeasure()
        }
    }

    override fun wouldRollbackExceedComfortableSpace(
        text: String,
        spans: List<InlineSpan>,
        leadingFixedSpaceIndices: Set<Int>,
        lineStart: Int,
        lineVisibleEnd: Int,
        targetWidthPx: Float,
        fontSizePx: Float,
        bold: Boolean,
        italic: Boolean,
        monospace: Boolean,
        lang: String,
        fontFamilyOverride: String?,
    ): Boolean {
        val effectiveFamily = fontFamilyOverride ?: fontFamily
        if (androidLayoutAvailable == false) {
            return ProportionalLineMeasurer.wouldRollbackExceedComfortableSpace(
                text, spans, leadingFixedSpaceIndices, lineStart, lineVisibleEnd, targetWidthPx, fontSizePx, bold, italic, monospace, lang,
            )
        }
        return try {
            val probePaint = obtainPaint(effectiveFamily, fontSizePx, bold, italic, monospace, lang)
            val avail = androidLayoutAvailable ?: (probePaint.measureText("M") > 0f).also { androidLayoutAvailable = it }
            if (!avail) {
                ProportionalLineMeasurer.wouldRollbackExceedComfortableSpace(
                    text, spans, leadingFixedSpaceIndices, lineStart, lineVisibleEnd, targetWidthPx, fontSizePx, bold, italic, monospace, lang,
                )
            } else {
                FolioTextLayoutEngine.wouldRollbackExceedComfortableSpace(
                    text = text,
                    spans = spans,
                    leadingFixedSpaceIndices = leadingFixedSpaceIndices,
                    lineStart = lineStart,
                    lineVisibleEnd = lineVisibleEnd,
                    targetWidthPx = targetWidthPx,
                    fontFamily = effectiveFamily,
                    fontSizePx = fontSizePx,
                    bold = bold,
                    italic = italic,
                    monospace = monospace,
                    lang = lang,
                    typefaceResolver = typefaceResolver,
                )
            }
        } catch (_: Throwable) {
            ProportionalLineMeasurer.wouldRollbackExceedComfortableSpace(
                text, spans, leadingFixedSpaceIndices, lineStart, lineVisibleEnd, targetWidthPx, fontSizePx, bold, italic, monospace, lang,
            )
        }
    }
}

class ReflowPaginator(
    private val spToPx: ((Float) -> Float)? = null,
    private val dashSpacePairResolver: (String) -> DashSpacePair = { DashSpacePair.NBSP_AND_SPACE },
    private val imageDimensionResolver: (String) -> Pair<Int, Int>? = ImageDimensionReader::readDimensions,
    private val measurerFactory: (PaginationConfig) -> BlockLineMeasurer = { cfg ->
        SmartAndroidLineMeasurer(fontFamily = cfg.fontFamily)
    },
) {

    fun paginate(document: BookDocument, config: PaginationConfig): PaginatedBook {
        val blocks = document.primaryBody.blocks
        val density = config.density.coerceAtLeast(1f)
        val fontScale = config.fontScale.coerceAtLeast(0.75f)
        val linearSpToPx = density * fontScale
        val resolveSpPx: (Float) -> Float = { sp ->
            spToPx?.invoke(sp) ?: (sp * linearSpToPx)
        }

        val sideMarginPx = (config.sideMarginDp * density).roundToInt()
        val baseFontPx = resolveSpPx(config.fontSizeSp.toFloat())
        val bottomSafetyPx = (14f * density).roundToInt()
        val gutterPx = (32f * density).roundToInt()

        val columnCount = if (config.twoColumns) 2 else 1
        val totalContentWidth = (config.viewportWidthPx - sideMarginPx * 2).coerceAtLeast(120)
        val columnWidthPx = if (columnCount == 2) {
            ((totalContentWidth - gutterPx) / 2).coerceAtLeast(100)
        } else {
            totalContentWidth
        }
        // viewportHeightPx passed from ReaderScreen is the inner body viewport height; keep crisp bottom margin
        val columnHeightPx = (config.viewportHeightPx - bottomSafetyPx).coerceAtLeast(120)

        val proseGapPx = (baseFontPx * 0.28f).roundToInt().coerceAtLeast(4)
        val firstLineIndentPx = resolveSpPx(config.fontSizeSp * 1.25f).roundToInt()
        val bulletFirstLineIndentPx = resolveSpPx(config.fontSizeSp * 0.65f).roundToInt()
        val citeHorizontalInsetPx = QuoteCalloutMetrics.horizontalInsetPx(density)
        val quoteInnerPadVPx = QuoteCalloutMetrics.innerPadVPx(density)
        val quoteContPadVPx = QuoteCalloutMetrics.contPadVPx(density)
        val calloutHorizontalInsetPx = CalloutMetrics.horizontalInsetPx(density)
        val calloutPadTopPx = CalloutMetrics.padTopPx(density)
        val calloutPadBottomPx = CalloutMetrics.padBottomPx(density)
        val calloutPadContTopPx = CalloutMetrics.padContTopPx(density)
        val calloutKickerBottomGapPx = CalloutMetrics.kickerBottomGapPx(density)
        val calloutOuterAirPx = CalloutMetrics.outerVerticalAirPx(density)
        val formulaHorizontalInsetPx = FormulaMetrics.horizontalInsetPx(density)
        val formulaPadTopPx = FormulaMetrics.padTopPx(density)
        val formulaPadBottomPx = FormulaMetrics.padBottomPx(density)
        val formulaOuterAirPx = FormulaMetrics.outerVerticalAirPx(density)
        val epigraphHorizontalInsetPx = EpigraphMetrics.horizontalInsetPx(density)
        val codeLeftInsetPx = CodeBlockMetrics.horizontalInsetPx(density)
        val codeInnerWidthPx = (columnWidthPx - codeLeftInsetPx).coerceAtLeast(80)
        val effectiveCodeScale = CodeBlockMetrics.resolveEffectiveFontScale(baseFontPx, codeInnerWidthPx)
        val effectiveCodeLineMult = CodeBlockMetrics.resolveEffectiveLineSpacing(config.lineSpacingMultiplier)
        val codeGapPx = (baseFontPx * effectiveCodeScale * 0.05f).roundToInt().coerceAtLeast(1)
        val codePadTopPx = CodeBlockMetrics.padTopPx(density)
        val codePadBottomPx = CodeBlockMetrics.padBottomPx(density)
        val codePadContTopPx = CodeBlockMetrics.padContTopPx(density)
        val codePadContBottomPx = CodeBlockMetrics.padContBottomPx(density)
        val codeOuterAirPx = CodeBlockMetrics.outerVerticalAirPx(density)
        val listOuterStartPx = ListHangingMetrics.outerStartPx(density)
        val baseLineHeightPx = ceil(resolveSpPx(config.fontSizeSp * config.lineSpacingMultiplier)).roundToInt().coerceAtLeast(12)
        val dashSpaces = dashSpacePairResolver(config.fontFamily)

        val measurer = measurerFactory(config)
        val pubBook = if (config.usePublisherTypography) document.publisherStyle else null
        val pubBodyFont = pubBook?.defaultBodyFontFamily
        val pubLineHeightMult = pubBook?.defaultLineHeightMultiplier
        val rawPages = mutableListOf<MutableList<PageElementSlice>>()
        var currentSlices = mutableListOf<PageElementSlice>()
        var currentCol = 0
        var yCursor = 0

        fun advanceFullPage() {
            if (currentSlices.isNotEmpty()) {
                rawPages += currentSlices
                currentSlices = mutableListOf()
            }
            currentCol = 0
            yCursor = 0
        }

        fun advanceColumnOrPage() {
            if (currentCol + 1 < columnCount) {
                currentCol += 1
                yCursor = 0
            } else {
                advanceFullPage()
            }
        }

        for (blockIdx in blocks.indices) {
            val block = blocks[blockIdx]
            if (block.pageBreakBefore && currentSlices.isNotEmpty()) {
                if (currentSlices.any { it.kind != PageSliceKind.EMPTY_LINE }) {
                    advanceFullPage()
                } else {
                    yCursor = 0
                }
            }
            when (block) {
                is BlockNode.EmptyLineBlock -> {
                    val emptyH = (baseFontPx * 0.60f).roundToInt().coerceAtLeast(6)
                    if (yCursor > 0 && yCursor + emptyH > columnHeightPx) {
                        advanceColumnOrPage()
                    }
                    // Even if empty line starts at top of page, record zero-height slice to keep lossless block map
                    val actualH = if (yCursor == 0) 0 else emptyH
                    currentSlices += PageElementSlice(
                        bodyIndex = 0,
                        blockIndex = blockIdx,
                        startOffset = 0,
                        endOffset = 0,
                        text = "",
                        kind = PageSliceKind.EMPTY_LINE,
                        columnIndex = currentCol,
                        yTopPx = yCursor,
                        heightPx = actualH,
                    )
                    yCursor += actualH
                }

                is BlockNode.ImageBlock -> {
                    val isStandalonePageImage = isStandalonePageImageBlock(
                        blocks = blocks,
                        blockIndex = blockIdx,
                        coverAssetId = document.metadata.coverAssetId,
                    )
                    if (isStandalonePageImage && yCursor > 0) {
                        advanceColumnOrPage()
                    }

                    val captionText = block.plainText
                    val imagePath = document.extractedAssets[block.imageId]
                        ?: document.extractedAssets.entries.firstOrNull { it.key.equals(block.imageId, true) }?.value
                    val dims = imagePath?.let { imageDimensionResolver(it) }?.takeIf { it.first > 0 && it.second > 0 }

                    val minImgH = (72f * density).roundToInt().coerceAtMost(columnHeightPx)
                    val maxImgCapPx = if (isStandalonePageImage) {
                        (columnHeightPx * 0.94f).roundToInt().coerceAtLeast(minImgH)
                    } else {
                        minOf(
                            (columnHeightPx * 0.44f).roundToInt(),
                            (320f * density).roundToInt(),
                        ).coerceAtLeast(minImgH)
                    }

                    val captionSpacerPx = if (captionText.isNotBlank()) (4f * density).roundToInt() else 0
                    val captionHeightPx = if (captionText.isNotBlank()) {
                        val capSp = config.fontSizeSp * 0.8f
                        val capLineH = ceil(resolveSpPx(capSp * 1.25f)).roundToInt().coerceAtLeast(12)
                        val capLines = measurer.measureTextLines(
                            text = captionText,
                            widthPx = columnWidthPx,
                            fontSizePx = resolveSpPx(capSp),
                            lineSpacingMultiplier = 1.25f,
                            bold = false,
                            italic = true,
                            monospace = false,
                            centered = true,
                            justified = false,
                            hyphenation = false,
                            firstLineIndentPx = 0,
                            lang = config.lang,
                            explicitLineHeightPx = capLineH,
                            fontSizeSp = capSp,
                        )
                        capLines.sumOf { it.heightPx }
                    } else {
                        0
                    }

                    val captionTotalPx = captionSpacerPx + captionHeightPx
                    val maxImgBoxForColumn = (columnHeightPx - captionTotalPx).coerceAtLeast(minImgH)
                    val maxCap = minOf(maxImgCapPx, maxImgBoxForColumn)
                    val rawImgBoxH = if (dims != null) {
                        val (natW, natH) = dims
                        ceil(columnWidthPx.toFloat() * natH.toFloat() / natW.toFloat()).roundToInt()
                    } else if (isStandalonePageImage) {
                        maxCap
                    } else {
                        minOf((columnHeightPx * 0.34f).roundToInt(), (260f * density).roundToInt())
                    }
                    val imgBoxH = rawImgBoxH.coerceIn(minImgH, maxCap)
                    val totalImgSliceH = (imgBoxH + captionTotalPx).coerceAtMost(columnHeightPx)

                    if (isStandalonePageImage) {
                        currentSlices += PageElementSlice(
                            bodyIndex = 0,
                            blockIndex = blockIdx,
                            startOffset = 0,
                            endOffset = captionText.length,
                            text = captionText,
                            kind = PageSliceKind.IMAGE,
                            columnIndex = currentCol,
                            yTopPx = 0,
                            heightPx = totalImgSliceH,
                            topGapPx = 0,
                            bottomGapPx = 0,
                            imageId = block.imageId,
                            imageCaption = block.caption,
                            imageHeightPx = imgBoxH,
                        )
                        yCursor = totalImgSliceH
                        advanceColumnOrPage()
                    } else {
                        val imgTopGapCandidate = (baseFontPx * 0.18f).roundToInt()
                        val effectiveTopGap = if (yCursor > 0) imgTopGapCandidate else 0
                        if (yCursor > 0 && yCursor + effectiveTopGap + totalImgSliceH > columnHeightPx) {
                            advanceColumnOrPage()
                        }
                        val topGapOnPage = if (yCursor > 0) imgTopGapCandidate else 0
                        val bottomGapPx = (baseFontPx * 0.35f).roundToInt().coerceAtLeast(proseGapPx)
                        currentSlices += PageElementSlice(
                            bodyIndex = 0,
                            blockIndex = blockIdx,
                            startOffset = 0,
                            endOffset = captionText.length,
                            text = captionText,
                            kind = PageSliceKind.IMAGE,
                            columnIndex = currentCol,
                            yTopPx = yCursor + topGapOnPage,
                            heightPx = totalImgSliceH,
                            topGapPx = topGapOnPage,
                            bottomGapPx = bottomGapPx,
                            imageId = block.imageId,
                            imageCaption = block.caption,
                            imageHeightPx = imgBoxH,
                        )
                        yCursor += topGapOnPage + totalImgSliceH + bottomGapPx
                    }
                }

                is BlockNode.TableBlock -> {
                    val fullText = block.plainText
                    val rowHeight = ceil(baseFontPx * 1.55f).roundToInt()
                    val totalTableH = (block.rows.size * rowHeight + proseGapPx * 2).coerceAtMost(columnHeightPx)
                    if (yCursor > 0 && yCursor + totalTableH > columnHeightPx) {
                        advanceColumnOrPage()
                    }
                    currentSlices += PageElementSlice(
                        bodyIndex = 0,
                        blockIndex = blockIdx,
                        startOffset = 0,
                        endOffset = fullText.length,
                        text = fullText,
                        kind = PageSliceKind.TABLE,
                        columnIndex = currentCol,
                        yTopPx = yCursor,
                        heightPx = totalTableH,
                        bottomGapPx = proseGapPx,
                        tableRows = block.rows,
                    )
                    yCursor += totalTableH + proseGapPx
                }

                is BlockNode.EpigraphBlock -> {
                    val bodyStyled = flattenStyledParagraphs(block.paragraphs, author = null)
                    val authorStyled = block.author?.takeIf { it.text.isNotEmpty() }
                    val epigraphWidthPx = (columnWidthPx - epigraphHorizontalInsetPx).coerceAtLeast(80)
                    val epigraphTopGapPx = (baseFontPx * EpigraphMetrics.TOP_GAP_EM).roundToInt()
                    val epigraphBottomGapPx = (baseFontPx * EpigraphMetrics.BOTTOM_GAP_EM).roundToInt()

                    if (bodyStyled.text.isNotEmpty()) {
                        val epigraphSp = config.fontSizeSp * EpigraphMetrics.BODY_FONT_SIZE_SCALE
                        val effLineMult = pubLineHeightMult ?: config.lineSpacingMultiplier
                        emitStyledSlices(
                            blockIdx = blockIdx,
                            baseOffsetInBlock = 0,
                            fullStyled = bodyStyled,
                            kind = PageSliceKind.EPIGRAPH,
                            widthPx = epigraphWidthPx,
                            fontSizePx = resolveSpPx(epigraphSp),
                            fontSizeSp = epigraphSp,
                            explicitLineHeightPx = ceil(resolveSpPx(epigraphSp * effLineMult)).roundToInt(),
                            bold = false,
                            italic = true,
                            monospace = false,
                            centered = false,
                            alignEnd = false,
                            justified = false,
                            hyphenation = config.hyphenation,
                            firstLineIndentPx = 0,
                            firstLineIndentSp = 0f,
                            topGapFirstSlicePx = epigraphTopGapPx,
                            bottomGapLastSlicePx = if (authorStyled != null) {
                                (baseFontPx * EpigraphMetrics.GAP_BEFORE_AUTHOR_EM).roundToInt()
                            } else {
                                epigraphBottomGapPx
                            },
                            overrideFontFamily = pubBodyFont,
                            overrideLineHeightMultiplier = pubLineHeightMult,
                            dashSpaces = dashSpaces,
                            config = config,
                            measurer = measurer,
                            columnHeightPx = columnHeightPx,
                            getCursor = { currentCol to yCursor },
                            setCursor = { yCursor = it },
                            advance = ::advanceColumnOrPage,
                            appendSlice = { currentSlices += it },
                        )
                    }

                    if (authorStyled != null) {
                        val hasLeadingNewline = bodyStyled.text.isNotEmpty()
                        val authorRaw = if (hasLeadingNewline) {
                            val shifted = authorStyled.spans.map { it.copy(start = it.start + 1, end = it.end + 1) }
                            StyledText("\n" + authorStyled.text, shifted)
                        } else {
                            authorStyled
                        }
                        val baseOff = if (hasLeadingNewline) bodyStyled.text.length else 0
                        val authorSp = config.fontSizeSp * EpigraphMetrics.AUTHOR_FONT_SIZE_SCALE
                        val effLineMult = pubLineHeightMult ?: config.lineSpacingMultiplier
                        emitStyledSlices(
                            blockIdx = blockIdx,
                            baseOffsetInBlock = baseOff,
                            fullStyled = authorRaw,
                            kind = PageSliceKind.EPIGRAPH_AUTHOR,
                            widthPx = epigraphWidthPx,
                            fontSizePx = resolveSpPx(authorSp),
                            fontSizeSp = authorSp,
                            explicitLineHeightPx = ceil(resolveSpPx(authorSp * effLineMult)).roundToInt(),
                            bold = false,
                            italic = false,
                            monospace = false,
                            centered = false,
                            alignEnd = true,
                            justified = false,
                            hyphenation = false,
                            firstLineIndentPx = 0,
                            firstLineIndentSp = 0f,
                            topGapFirstSlicePx = if (bodyStyled.text.isEmpty()) epigraphTopGapPx else 0,
                            bottomGapLastSlicePx = epigraphBottomGapPx,
                            leadingSkipChars = if (hasLeadingNewline) 1 else 0,
                            overrideFontFamily = pubBodyFont,
                            overrideLineHeightMultiplier = pubLineHeightMult,
                            dashSpaces = dashSpaces,
                            config = config,
                            measurer = measurer,
                            columnHeightPx = columnHeightPx,
                            getCursor = { currentCol to yCursor },
                            setCursor = { yCursor = it },
                            advance = ::advanceColumnOrPage,
                            appendSlice = { currentSlices += it },
                        )
                    }
                }

                is BlockNode.ListBlock -> {
                    val markerSlotPx = ListHangingMetrics.computeMarkerSlotPx(
                        ordered = block.ordered,
                        itemCount = block.items.size,
                        baseFontPx = baseFontPx,
                    )
                    val itemBodyWidthPx = (columnWidthPx - listOuterStartPx - markerSlotPx).coerceAtLeast(80)
                    val listSp = config.fontSizeSp.toFloat()
                    val effListLineMult = pubLineHeightMult ?: config.lineSpacingMultiplier
                    val listLineHeightPx = ceil(resolveSpPx(listSp * effListLineMult)).roundToInt()
                    val itemGapPx = (listLineHeightPx * 0.30f).roundToInt().coerceAtLeast((baseFontPx * 0.32f).roundToInt())
                    val prevBlock = blocks.getOrNull(blockIdx - 1)
                    val nextBlock = blocks.getOrNull(blockIdx + 1)
                    val listTopGapPx = when (prevBlock) {
                        is BlockNode.EmptyLineBlock,
                        is BlockNode.SectionTitleBlock,
                        is BlockNode.SubtitleBlock,
                        is BlockNode.ListBlock,
                        is BlockNode.EpigraphBlock,
                        is BlockNode.QuoteBlock,
                        is BlockNode.CalloutBlock,
                        is BlockNode.FormulaBlock,
                        -> 0
                        else -> ((listLineHeightPx * 0.55f).roundToInt() - proseGapPx)
                            .coerceAtLeast((baseFontPx * 0.32f).roundToInt())
                    }
                    val listBottomGapPx = when (nextBlock) {
                        is BlockNode.EmptyLineBlock,
                        is BlockNode.SectionTitleBlock,
                        is BlockNode.SubtitleBlock,
                        -> proseGapPx
                        else -> (listLineHeightPx * 0.65f).roundToInt()
                            .coerceAtLeast((baseFontPx * 0.65f).roundToInt())
                    }
                    var runningOffset = 0

                    block.items.forEachIndexed { itemIdx, item ->
                        val markerLabel = if (block.ordered) "${itemIdx + 1}." else "•"
                        val rawPrefix = (if (itemIdx > 0) "\n" else "") + "$markerLabel "
                        val prefixLen = rawPrefix.length
                        val shiftedSpans = if (item.spans.isEmpty()) {
                            emptyList()
                        } else {
                            item.spans.map { it.copy(start = it.start + prefixLen, end = it.end + prefixLen) }
                        }
                        val fullItemStyled = StyledText(rawPrefix + item.text, shiftedSpans)

                        emitStyledSlices(
                            blockIdx = blockIdx,
                            baseOffsetInBlock = runningOffset,
                            fullStyled = fullItemStyled,
                            kind = PageSliceKind.LIST,
                            widthPx = itemBodyWidthPx,
                            fontSizePx = baseFontPx,
                            fontSizeSp = listSp,
                            explicitLineHeightPx = listLineHeightPx,
                            bold = false,
                            italic = false,
                            monospace = false,
                            centered = false,
                            justified = config.justified,
                            hyphenation = config.hyphenation,
                            firstLineIndentPx = 0,
                            firstLineIndentSp = 0f,
                            topGapFirstSlicePx = if (itemIdx == 0) listTopGapPx else 0,
                            bottomGapLastSlicePx = if (itemIdx == block.items.lastIndex) listBottomGapPx else itemGapPx,
                            leadingSkipChars = prefixLen,
                            listMarker = markerLabel,
                            listMarkerSlotPx = markerSlotPx,
                            listOrdered = block.ordered,
                            overrideFontFamily = pubBodyFont,
                            overrideLineHeightMultiplier = pubLineHeightMult,
                            dashSpaces = dashSpaces,
                            config = config,
                            measurer = measurer,
                            columnHeightPx = columnHeightPx,
                            getCursor = { currentCol to yCursor },
                            setCursor = { yCursor = it },
                            advance = ::advanceColumnOrPage,
                            appendSlice = { currentSlices += it },
                        )
                        runningOffset += fullItemStyled.text.length
                    }
                }

                is BlockNode.QuoteBlock -> {
                    val quoteParas = buildList {
                        block.paragraphs.forEach { if (it.text.isNotEmpty()) add(it to false) }
                        block.author?.takeIf { it.text.isNotEmpty() }?.let { add(it to true) }
                    }
                    if (quoteParas.isEmpty()) continue
                    val prevBlock = blocks.getOrNull(blockIdx - 1)
                    val nextBlock = blocks.getOrNull(blockIdx + 1)
                    val precededByCiteSubtitle = prevBlock is BlockNode.SubtitleBlock && prevBlock.inCite
                    val quoteOverrideFont = if (pubBook != null) block.publisherStyle?.fontFamily ?: pubBodyFont else null
                    val quoteOverrideLineMult = if (pubBook != null) block.publisherStyle?.lineHeightMultiplier ?: pubLineHeightMult else null
                    val effQuoteLineMult = quoteOverrideLineMult ?: config.lineSpacingMultiplier
                    val quoteSp = config.fontSizeSp * QuoteCalloutMetrics.FONT_SIZE_SCALE
                    val quoteFontPx = resolveSpPx(quoteSp)
                    val quoteLineHeightPx = ceil(resolveSpPx(quoteSp * effQuoteLineMult)).roundToInt().coerceAtLeast(12)
                    val quoteWidthPx = (columnWidthPx - citeHorizontalInsetPx).coerceAtLeast(80)
                    val quoteParaGapPx = (quoteLineHeightPx * 0.28f).roundToInt().coerceAtLeast(proseGapPx)
                    val quoteOuterTopGapPx = when {
                        precededByCiteSubtitle -> 0
                        prevBlock is BlockNode.EmptyLineBlock ||
                            prevBlock is BlockNode.SectionTitleBlock ||
                            prevBlock is BlockNode.SubtitleBlock -> (baseFontPx * 0.15f).roundToInt()
                        else -> (baseFontPx * 0.35f).roundToInt()
                    }
                    val quoteOuterBottomGapPx = when (nextBlock) {
                        is BlockNode.EmptyLineBlock -> proseGapPx
                        else -> (baseFontPx * 0.45f).roundToInt()
                    }

                    // Keep a leading short callout title paragraph with at least one line of the following paragraph
                    if (yCursor > 0 && !precededByCiteSubtitle && quoteParas.size > 1) {
                        val firstPara = quoteParas[0].first
                        val preparedFirst = ReaderTypography.prepareForLayout(
                            text = firstPara.text,
                            spans = firstPara.spans,
                            isMonospaceBlock = false,
                            dashSpaces = dashSpaces,
                            normalizeLeadingMarkerAtStart = true,
                        )
                        val firstParaLines = measurer.measureTextLines(
                            text = preparedFirst.text,
                            widthPx = quoteWidthPx,
                            fontSizePx = quoteFontPx,
                            lineSpacingMultiplier = config.lineSpacingMultiplier,
                            bold = false,
                            italic = true,
                            monospace = false,
                            centered = false,
                            justified = config.justified,
                            hyphenation = config.hyphenation,
                            firstLineIndentPx = 0,
                            lang = config.lang,
                            explicitLineHeightPx = quoteLineHeightPx,
                            fontSizeSp = quoteSp,
                            spans = firstPara.spans,
                            fontFamilyOverride = quoteOverrideFont,
                        )
                        if (firstParaLines.size <= 3) {
                            val minNeeded = quoteOuterTopGapPx +
                                quoteInnerPadVPx +
                                firstParaLines.sumOf { it.heightPx } +
                                quoteParaGapPx +
                                quoteLineHeightPx +
                                quoteContPadVPx
                            if (yCursor + minNeeded > columnHeightPx) {
                                advanceColumnOrPage()
                            }
                        }
                    }

                    var runningOffset = 0
                    quoteParas.forEachIndexed { pIdx, (paraStyled, isAuthor) ->
                        val hasLeadingNewline = pIdx > 0
                        val rawStyled = if (hasLeadingNewline) {
                            val shifted = paraStyled.spans.map { it.copy(start = it.start + 1, end = it.end + 1) }
                            StyledText("\n" + paraStyled.text, shifted)
                        } else {
                            paraStyled
                        }
                        val effectiveStyled = if (isAuthor) {
                            val authorStart = if (hasLeadingNewline) 1 else 0
                            val extraItalic = InlineSpan(authorStart, rawStyled.text.length, SpanStyleType.ITALIC)
                            rawStyled.copy(spans = rawStyled.spans + extraItalic)
                        } else {
                            rawStyled
                        }
                        val isFirstPara = pIdx == 0
                        val isLastPara = pIdx == quoteParas.lastIndex
                        val firstSliceBoxTop = when {
                            isFirstPara && precededByCiteSubtitle && yCursor > 0 -> 0
                            isFirstPara -> quoteInnerPadVPx
                            else -> 0
                        }
                        emitStyledSlices(
                            blockIdx = blockIdx,
                            baseOffsetInBlock = runningOffset,
                            fullStyled = effectiveStyled,
                            kind = PageSliceKind.QUOTE,
                            widthPx = quoteWidthPx,
                            fontSizePx = quoteFontPx,
                            fontSizeSp = quoteSp,
                            explicitLineHeightPx = quoteLineHeightPx,
                            bold = false,
                            italic = true,
                            monospace = false,
                            centered = false,
                            justified = config.justified && !isAuthor,
                            hyphenation = config.hyphenation,
                            firstLineIndentPx = 0,
                            firstLineIndentSp = 0f,
                            topGapFirstSlicePx = if (isFirstPara) quoteOuterTopGapPx else 0,
                            bottomGapLastSlicePx = if (isLastPara) quoteOuterBottomGapPx else 0,
                            boxTopPadFirstSlicePx = firstSliceBoxTop,
                            boxTopPadContinuationPx = quoteContPadVPx,
                            boxBottomPadLastSlicePx = if (isLastPara) quoteInnerPadVPx else quoteParaGapPx,
                            boxBottomPadContinuationPx = quoteContPadVPx,
                            inCite = true,
                            leadingSkipChars = if (hasLeadingNewline) 1 else 0,
                            overrideFontFamily = quoteOverrideFont,
                            overrideLineHeightMultiplier = quoteOverrideLineMult,
                            dashSpaces = dashSpaces,
                            config = config,
                            measurer = measurer,
                            columnHeightPx = columnHeightPx,
                            getCursor = { currentCol to yCursor },
                            setCursor = { yCursor = it },
                            advance = ::advanceColumnOrPage,
                            appendSlice = { currentSlices += it },
                        )
                        runningOffset += rawStyled.text.length
                    }
                }

                is BlockNode.CalloutBlock -> {
                    val kickerStyled = block.kicker?.takeIf { it.text.isNotEmpty() }
                    val bodyParas = block.paragraphs.filter { it.text.isNotEmpty() }
                    if (kickerStyled == null && bodyParas.isEmpty()) continue

                    val prevBlock = blocks.getOrNull(blockIdx - 1)
                    val nextBlock = blocks.getOrNull(blockIdx + 1)
                    val calloutWidthPx = (columnWidthPx - calloutHorizontalInsetPx).coerceAtLeast(80)

                    val kickerSp = CalloutMetrics.kickerFontSizeSp(config.fontSizeSp)
                    val kickerFontPx = resolveSpPx(kickerSp)
                    val kickerLineHeightPx = ceil(resolveSpPx(kickerSp * CalloutMetrics.KICKER_LINE_HEIGHT_MULT))
                        .roundToInt()
                        .coerceAtLeast(12)

                    val bodyOverrideFont = if (pubBook != null) block.publisherStyle?.fontFamily ?: pubBodyFont else null
                    val bodyOverrideLineMult = if (pubBook != null) block.publisherStyle?.lineHeightMultiplier ?: pubLineHeightMult else null
                    val effBodyLineMult = bodyOverrideLineMult ?: config.lineSpacingMultiplier
                    val bodySp = config.fontSizeSp * CalloutMetrics.BODY_FONT_SCALE
                    val bodyFontPx = resolveSpPx(bodySp)
                    val bodyLineHeightPx = ceil(resolveSpPx(bodySp * effBodyLineMult)).roundToInt().coerceAtLeast(12)
                    val bodyParaGapPx = (bodyLineHeightPx * 0.26f).roundToInt().coerceAtLeast((4f * density).roundToInt())

                    val prevBottomGapOnCol = currentSlices.lastOrNull()?.takeIf { it.columnIndex == currentCol }?.bottomGapPx ?: 0
                    val calloutOuterTopGapPx = when (prevBlock) {
                        is BlockNode.EmptyLineBlock -> 0
                        else -> (calloutOuterAirPx - prevBottomGapOnCol).coerceAtLeast(0)
                    }
                    val calloutOuterBottomGapPx = when (nextBlock) {
                        is BlockNode.EmptyLineBlock -> 0
                        else -> calloutOuterAirPx
                    }

                    // Keep-with-next: never leave the kicker orphaned at the bottom of a page without >= 1 body line
                    if (yCursor > 0 && kickerStyled != null && bodyParas.isNotEmpty()) {
                        val preparedKicker = ReaderTypography.prepareForLayout(
                            text = kickerStyled.text,
                            spans = kickerStyled.spans,
                            isMonospaceBlock = false,
                            dashSpaces = dashSpaces,
                            normalizeLeadingMarkerAtStart = true,
                        )
                        val kickerLines = measurer.measureTextLines(
                            text = preparedKicker.text,
                            widthPx = calloutWidthPx,
                            fontSizePx = kickerFontPx,
                            lineSpacingMultiplier = CalloutMetrics.KICKER_LINE_HEIGHT_MULT,
                            bold = true,
                            italic = false,
                            monospace = false,
                            centered = false,
                            justified = false,
                            hyphenation = false,
                            firstLineIndentPx = 0,
                            lang = config.lang,
                            explicitLineHeightPx = kickerLineHeightPx,
                            fontSizeSp = kickerSp,
                            spans = kickerStyled.spans,
                            fontFamilyOverride = CalloutMetrics.KICKER_FONT_FAMILY,
                            letterSpacingEm = CalloutMetrics.KICKER_LETTER_SPACING_EM,
                        )
                        val firstBody = bodyParas.first()
                        val preparedFirstBody = ReaderTypography.prepareForLayout(
                            text = firstBody.text,
                            spans = firstBody.spans,
                            isMonospaceBlock = false,
                            dashSpaces = dashSpaces,
                            normalizeLeadingMarkerAtStart = true,
                        )
                        val firstBodyLines = measurer.measureTextLines(
                            text = preparedFirstBody.text,
                            widthPx = calloutWidthPx,
                            fontSizePx = bodyFontPx,
                            lineSpacingMultiplier = effBodyLineMult,
                            bold = false,
                            italic = false,
                            monospace = false,
                            centered = false,
                            justified = config.justified,
                            hyphenation = config.hyphenation,
                            firstLineIndentPx = 0,
                            lang = config.lang,
                            explicitLineHeightPx = bodyLineHeightPx,
                            fontSizeSp = bodySp,
                            spans = firstBody.spans,
                            fontFamilyOverride = bodyOverrideFont,
                        )
                        val firstLineMinBottomPad = if (firstBodyLines.size <= 1) {
                            if (bodyParas.size == 1) calloutPadBottomPx else bodyParaGapPx
                        } else {
                            0
                        }
                        val minNeeded = calloutOuterTopGapPx +
                            calloutPadTopPx +
                            kickerLines.sumOf { it.heightPx } +
                            calloutKickerBottomGapPx +
                            (firstBodyLines.firstOrNull()?.heightPx ?: bodyLineHeightPx) +
                            firstLineMinBottomPad
                        if (yCursor + minNeeded > columnHeightPx) {
                            advanceColumnOrPage()
                        }
                    }

                    val emittedRefs = ArrayList<Pair<MutableList<PageElementSlice>, Int>>(bodyParas.size + 2)
                    fun recordCalloutSlice(slice: PageElementSlice) {
                        currentSlices += slice
                        emittedRefs += currentSlices to currentSlices.lastIndex
                    }

                    var runningOffset = 0
                    if (kickerStyled != null) {
                        emitStyledSlices(
                            blockIdx = blockIdx,
                            baseOffsetInBlock = 0,
                            fullStyled = kickerStyled,
                            kind = PageSliceKind.CALLOUT_KICKER,
                            widthPx = calloutWidthPx,
                            fontSizePx = kickerFontPx,
                            fontSizeSp = kickerSp,
                            explicitLineHeightPx = kickerLineHeightPx,
                            bold = true,
                            italic = false,
                            monospace = false,
                            centered = false,
                            justified = false,
                            hyphenation = false,
                            firstLineIndentPx = 0,
                            firstLineIndentSp = 0f,
                            topGapFirstSlicePx = calloutOuterTopGapPx,
                            bottomGapLastSlicePx = if (bodyParas.isEmpty()) calloutOuterBottomGapPx else 0,
                            boxTopPadFirstSlicePx = calloutPadTopPx,
                            boxTopPadContinuationPx = calloutPadContTopPx,
                            boxBottomPadLastSlicePx = if (bodyParas.isEmpty()) calloutPadBottomPx else calloutKickerBottomGapPx,
                            boxBottomPadContinuationPx = 0,
                            overrideFontFamily = CalloutMetrics.KICKER_FONT_FAMILY,
                            overrideAlign = BlockTextAlignment.LEFT,
                            letterSpacingEm = CalloutMetrics.KICKER_LETTER_SPACING_EM,
                            dashSpaces = dashSpaces,
                            config = config,
                            measurer = measurer,
                            columnHeightPx = columnHeightPx,
                            getCursor = { currentCol to yCursor },
                            setCursor = { yCursor = it },
                            advance = ::advanceColumnOrPage,
                            appendSlice = ::recordCalloutSlice,
                        )
                        runningOffset += kickerStyled.text.length
                    }

                    bodyParas.forEachIndexed { pIdx, paraStyled ->
                        val hasLeadingNewline = kickerStyled != null || pIdx > 0
                        val rawStyled = if (hasLeadingNewline) {
                            val shifted = paraStyled.spans.map { it.copy(start = it.start + 1, end = it.end + 1) }
                            StyledText("\n" + paraStyled.text, shifted)
                        } else {
                            paraStyled
                        }
                        val isVeryFirst = kickerStyled == null && pIdx == 0
                        val isVeryLast = pIdx == bodyParas.lastIndex
                        emitStyledSlices(
                            blockIdx = blockIdx,
                            baseOffsetInBlock = runningOffset,
                            fullStyled = rawStyled,
                            kind = PageSliceKind.CALLOUT_BODY,
                            widthPx = calloutWidthPx,
                            fontSizePx = bodyFontPx,
                            fontSizeSp = bodySp,
                            explicitLineHeightPx = bodyLineHeightPx,
                            bold = false,
                            italic = false,
                            monospace = false,
                            centered = false,
                            justified = config.justified,
                            hyphenation = config.hyphenation,
                            firstLineIndentPx = 0,
                            firstLineIndentSp = 0f,
                            topGapFirstSlicePx = if (isVeryFirst) calloutOuterTopGapPx else 0,
                            bottomGapLastSlicePx = if (isVeryLast) calloutOuterBottomGapPx else 0,
                            boxTopPadFirstSlicePx = if (isVeryFirst) calloutPadTopPx else 0,
                            boxTopPadContinuationPx = calloutPadContTopPx,
                            boxBottomPadLastSlicePx = if (isVeryLast) calloutPadBottomPx else bodyParaGapPx,
                            boxBottomPadContinuationPx = 0,
                            leadingSkipChars = if (hasLeadingNewline) 1 else 0,
                            overrideFontFamily = bodyOverrideFont,
                            overrideLineHeightMultiplier = bodyOverrideLineMult,
                            dashSpaces = dashSpaces,
                            config = config,
                            measurer = measurer,
                            columnHeightPx = columnHeightPx,
                            getCursor = { currentCol to yCursor },
                            setCursor = { yCursor = it },
                            advance = ::advanceColumnOrPage,
                            appendSlice = ::recordCalloutSlice,
                        )
                        runningOffset += rawStyled.text.length
                    }

                    for (i in emittedRefs.indices) {
                        val (pageList, idxInPage) = emittedRefs[i]
                        val s = pageList[idxInPage]
                        val isFirstOfContainer = i == 0
                        val isLastOfContainer = i == emittedRefs.lastIndex
                        val tornAtBottomOfColumn = if (!isLastOfContainer) {
                            val (nextPageList, nextIdx) = emittedRefs[i + 1]
                            nextPageList !== pageList || nextPageList[nextIdx].columnIndex != s.columnIndex
                        } else {
                            false
                        }
                        val stripBottomPad = tornAtBottomOfColumn && s.boxBottomPadPx > 0
                        pageList[idxInPage] = s.copy(
                            isContainerStart = isFirstOfContainer,
                            isContainerEnd = isLastOfContainer,
                            boxBottomPadPx = if (stripBottomPad) 0 else s.boxBottomPadPx,
                            heightPx = if (stripBottomPad) (s.heightPx - s.boxBottomPadPx).coerceAtLeast(1) else s.heightPx,
                        )
                    }
                }

                is BlockNode.FormulaBlock -> {
                    val formulaParas = block.paragraphs.filter { it.text.isNotEmpty() }
                    if (formulaParas.isEmpty()) continue

                    val prevBlock = blocks.getOrNull(blockIdx - 1)
                    val nextBlock = blocks.getOrNull(blockIdx + 1)
                    val formulaWidthPx = (columnWidthPx - formulaHorizontalInsetPx).coerceAtLeast(80)
                    val formulaOverrideFont = if (pubBook != null) block.publisherStyle?.fontFamily ?: pubBodyFont else null
                    val rawLineMult = (if (pubBook != null) block.publisherStyle?.lineHeightMultiplier ?: pubLineHeightMult else null)
                        ?: config.lineSpacingMultiplier
                    val effFormulaLineMult = FormulaMetrics.effectiveLineSpacing(rawLineMult)
                    val formulaSp = config.fontSizeSp * FormulaMetrics.FONT_SIZE_SCALE
                    val formulaFontPx = resolveSpPx(formulaSp)
                    val formulaLineHeightPx = ceil(resolveSpPx(formulaSp * effFormulaLineMult)).roundToInt().coerceAtLeast(12)
                    val formulaParaGapPx = (formulaLineHeightPx * 0.22f).roundToInt().coerceAtLeast((4f * density).roundToInt())

                    val prevBottomGapOnCol = currentSlices.lastOrNull()?.takeIf { it.columnIndex == currentCol }?.bottomGapPx ?: 0
                    val formulaOuterTopGapPx = when (prevBlock) {
                        is BlockNode.EmptyLineBlock -> 0
                        else -> (formulaOuterAirPx - prevBottomGapOnCol).coerceAtLeast(0)
                    }
                    val formulaOuterBottomGapPx = when (nextBlock) {
                        is BlockNode.EmptyLineBlock -> 0
                        else -> formulaOuterAirPx
                    }

                    // Keep the entire formula intact on one page whenever its height is < 35% of screen height
                    if (yCursor > 0) {
                        var totalLinesHeight = 0
                        for (para in formulaParas) {
                            val prepared = ReaderTypography.prepareForLayout(
                                text = para.text,
                                spans = para.spans,
                                isMonospaceBlock = false,
                                dashSpaces = dashSpaces,
                                normalizeLeadingMarkerAtStart = true,
                            )
                            val pLines = measurer.measureTextLines(
                                text = prepared.text,
                                widthPx = formulaWidthPx,
                                fontSizePx = formulaFontPx,
                                lineSpacingMultiplier = effFormulaLineMult,
                                bold = false,
                                italic = false,
                                monospace = false,
                                centered = false,
                                justified = false,
                                hyphenation = false,
                                firstLineIndentPx = 0,
                                lang = config.lang,
                                explicitLineHeightPx = formulaLineHeightPx,
                                fontSizeSp = formulaSp,
                                spans = para.spans,
                                fontFamilyOverride = formulaOverrideFont,
                            )
                            totalLinesHeight += pLines.sumOf { it.heightPx }
                        }
                        val totalFormulaBoxHeight = formulaPadTopPx +
                            totalLinesHeight +
                            (formulaParas.size - 1).coerceAtLeast(0) * formulaParaGapPx +
                            formulaPadBottomPx
                        val keepTogetherMaxPx = (config.viewportHeightPx * FormulaMetrics.KEEP_TOGETHER_MAX_HEIGHT_RATIO).roundToInt()
                        if (
                            totalFormulaBoxHeight <= keepTogetherMaxPx &&
                            totalFormulaBoxHeight <= columnHeightPx &&
                            yCursor + formulaOuterTopGapPx + totalFormulaBoxHeight > columnHeightPx
                        ) {
                            advanceColumnOrPage()
                        }
                    }

                    val emittedRefs = ArrayList<Pair<MutableList<PageElementSlice>, Int>>(formulaParas.size + 1)
                    fun recordFormulaSlice(slice: PageElementSlice) {
                        currentSlices += slice
                        emittedRefs += currentSlices to currentSlices.lastIndex
                    }

                    var runningOffset = 0
                    formulaParas.forEachIndexed { pIdx, paraStyled ->
                        val hasLeadingNewline = pIdx > 0
                        val rawStyled = if (hasLeadingNewline) {
                            val shifted = paraStyled.spans.map { it.copy(start = it.start + 1, end = it.end + 1) }
                            StyledText("\n" + paraStyled.text, shifted)
                        } else {
                            paraStyled
                        }
                        val isFirstPara = pIdx == 0
                        val isLastPara = pIdx == formulaParas.lastIndex
                        emitStyledSlices(
                            blockIdx = blockIdx,
                            baseOffsetInBlock = runningOffset,
                            fullStyled = rawStyled,
                            kind = PageSliceKind.FORMULA,
                            widthPx = formulaWidthPx,
                            fontSizePx = formulaFontPx,
                            fontSizeSp = formulaSp,
                            explicitLineHeightPx = formulaLineHeightPx,
                            bold = false,
                            italic = false,
                            monospace = false,
                            centered = false,
                            justified = false,
                            hyphenation = false,
                            firstLineIndentPx = 0,
                            firstLineIndentSp = 0f,
                            topGapFirstSlicePx = if (isFirstPara) formulaOuterTopGapPx else 0,
                            bottomGapLastSlicePx = if (isLastPara) formulaOuterBottomGapPx else 0,
                            boxTopPadFirstSlicePx = if (isFirstPara) formulaPadTopPx else 0,
                            boxTopPadContinuationPx = formulaPadTopPx,
                            boxBottomPadLastSlicePx = if (isLastPara) formulaPadBottomPx else formulaParaGapPx,
                            boxBottomPadContinuationPx = formulaPadBottomPx,
                            leadingSkipChars = if (hasLeadingNewline) 1 else 0,
                            overrideFontFamily = formulaOverrideFont,
                            overrideAlign = BlockTextAlignment.LEFT,
                            overrideLineHeightMultiplier = effFormulaLineMult,
                            dashSpaces = dashSpaces,
                            config = config,
                            measurer = measurer,
                            columnHeightPx = columnHeightPx,
                            getCursor = { currentCol to yCursor },
                            setCursor = { yCursor = it },
                            advance = ::advanceColumnOrPage,
                            appendSlice = ::recordFormulaSlice,
                        )
                        runningOffset += rawStyled.text.length
                    }

                    for (i in emittedRefs.indices) {
                        val (pageList, idxInPage) = emittedRefs[i]
                        val s = pageList[idxInPage]
                        pageList[idxInPage] = s.copy(
                            isContainerStart = i == 0,
                            isContainerEnd = i == emittedRefs.lastIndex,
                        )
                    }
                }

                else -> {
                    val prevBlock = blocks.getOrNull(blockIdx - 1)
                    val nextBlock = blocks.getOrNull(blockIdx + 1)
                    val isCodePara = block is BlockNode.ParagraphBlock && block.isCodeBlockLine
                    val prevContinuesCodeRun = isCodePara &&
                        !(block as BlockNode.ParagraphBlock).startsNewCodeBlock &&
                        (prevBlock as? BlockNode.ParagraphBlock)?.isCodeBlockLine == true
                    val nextContinuesCodeRun = isCodePara &&
                        (nextBlock as? BlockNode.ParagraphBlock)?.let { it.isCodeBlockLine && !it.startsNewCodeBlock } == true
                    val isCodeRunFirst = isCodePara && !prevContinuesCodeRun
                    val isCodeRunLast = isCodePara && !nextContinuesCodeRun

                    val citeSubtitleFollowedByQuote = block is BlockNode.SubtitleBlock &&
                        block.inCite &&
                        nextBlock is BlockNode.QuoteBlock
                    val spec = describeTextualBlock(
                        block = block,
                        config = config,
                        resolveSpPx = resolveSpPx,
                        pubBook = pubBook,
                        baseFontPx = baseFontPx,
                        firstLineIndentPx = firstLineIndentPx,
                        bulletIndentPx = bulletFirstLineIndentPx,
                        citeHorizontalInsetPx = citeHorizontalInsetPx,
                        codeLeftInsetPx = codeLeftInsetPx,
                        codeFontScale = effectiveCodeScale,
                        codeLineSpacingMult = effectiveCodeLineMult,
                        proseGapPx = proseGapPx,
                        codeGapPx = codeGapPx,
                        columnHeightPx = columnHeightPx,
                        atTopOfPage = yCursor == 0,
                        citeSubtitleFollowedByQuote = citeSubtitleFollowedByQuote,
                    )

                    val effectiveTopGapPx = if (isCodePara) {
                        if (isCodeRunFirst && prevBlock !is BlockNode.EmptyLineBlock) codeOuterAirPx else 0
                    } else {
                        spec.topGapPx
                    }
                    val effectiveBottomGapPx = if (isCodePara) {
                        if (isCodeRunLast) {
                            if (nextBlock !is BlockNode.EmptyLineBlock) codeOuterAirPx else 0
                        } else {
                            codeGapPx
                        }
                    } else {
                        spec.bottomGapPx
                    }

                    val boxTopFirstPx = when {
                        isCodePara -> if (isCodeRunFirst) codePadTopPx else 0
                        block is BlockNode.SubtitleBlock && block.inCite -> quoteInnerPadVPx
                        else -> 0
                    }
                    val boxTopContPx = when {
                        isCodePara -> codePadContTopPx
                        block is BlockNode.SubtitleBlock && block.inCite -> quoteContPadVPx
                        else -> 0
                    }
                    val boxBottomLastPx = when {
                        isCodePara -> if (isCodeRunLast) codePadBottomPx else 0
                        citeSubtitleFollowedByQuote -> (baseLineHeightPx * 0.28f).roundToInt().coerceAtLeast(proseGapPx)
                        block is BlockNode.SubtitleBlock && block.inCite -> quoteInnerPadVPx
                        else -> 0
                    }
                    val boxBottomContPx = when {
                        isCodePara -> codePadContBottomPx
                        block is BlockNode.SubtitleBlock && block.inCite -> quoteContPadVPx
                        else -> 0
                    }
                    val effLineMult = spec.overrideLineHeightMultiplier ?: config.lineSpacingMultiplier

                    // Keep-with-next for headings (SubtitleBlock and non-page-break SectionTitleBlock):
                    // never leave a heading orphaned at the very bottom of a page without at least 1 line of content below it.
                    if (
                        yCursor > 0 &&
                        (block is BlockNode.SubtitleBlock || (block is BlockNode.SectionTitleBlock && !block.pageBreakAfter)) &&
                        nextBlock != null &&
                        nextBlock !is BlockNode.EmptyLineBlock
                    ) {
                        val headingSp = config.fontSizeSp * spec.fontSizeScale
                        val headingLineH = ceil(resolveSpPx(headingSp * effLineMult)).roundToInt().coerceAtLeast(12)
                        val headingWidthPx = (columnWidthPx - spec.extraHorizontalInsetPx).coerceAtLeast(80)
                        val preparedHeading = ReaderTypography.prepareForLayout(
                            text = spec.styledText.text,
                            spans = spec.styledText.spans,
                            isMonospaceBlock = spec.monospace,
                            dashSpaces = dashSpaces,
                            normalizeLeadingMarkerAtStart = true,
                        )
                        val headingLines = measurer.measureTextLines(
                            text = preparedHeading.text,
                            widthPx = headingWidthPx,
                            fontSizePx = resolveSpPx(headingSp),
                            lineSpacingMultiplier = effLineMult,
                            bold = spec.bold,
                            italic = spec.italic,
                            monospace = spec.monospace,
                            centered = spec.centered,
                            justified = false,
                            hyphenation = false,
                            firstLineIndentPx = 0,
                            lang = config.lang,
                            explicitLineHeightPx = headingLineH,
                            fontSizeSp = headingSp,
                            spans = spec.styledText.spans,
                            alignEnd = spec.alignEnd,
                            fontFamilyOverride = spec.overrideFontFamily,
                        )
                        val followerMinH = when {
                            citeSubtitleFollowedByQuote ->
                                ceil(resolveSpPx(config.fontSizeSp * QuoteCalloutMetrics.FONT_SIZE_SCALE * effLineMult)).roundToInt() + quoteContPadVPx
                            nextBlock is BlockNode.CalloutBlock -> {
                                val kH = if (nextBlock.kicker?.text?.isNotEmpty() == true) {
                                    val kSp = CalloutMetrics.kickerFontSizeSp(config.fontSizeSp)
                                    ceil(resolveSpPx(kSp * CalloutMetrics.KICKER_LINE_HEIGHT_MULT)).roundToInt() + calloutKickerBottomGapPx
                                } else {
                                    0
                                }
                                calloutPadTopPx + kH + ceil(resolveSpPx(config.fontSizeSp * CalloutMetrics.BODY_FONT_SCALE * effLineMult)).roundToInt()
                            }
                            nextBlock is BlockNode.FormulaBlock -> {
                                val fSp = config.fontSizeSp * FormulaMetrics.FONT_SIZE_SCALE
                                val fLineH = ceil(resolveSpPx(fSp * FormulaMetrics.effectiveLineSpacing(effLineMult))).roundToInt()
                                formulaPadTopPx + nextBlock.paragraphs.size.coerceIn(1, 3) * fLineH + formulaPadBottomPx
                            }
                            else -> baseLineHeightPx
                        }
                        val neededForHeadingAndFollower = spec.topGapPx +
                            boxTopFirstPx +
                            headingLines.sumOf { it.heightPx } +
                            boxBottomLastPx +
                            spec.bottomGapPx +
                            followerMinH
                        if (yCursor + neededForHeadingAndFollower > columnHeightPx) {
                            advanceColumnOrPage()
                        }
                    }

                    // Blank NBSP-only code spacer line: preserve exact text while rendering compact spacer height inside card
                    if (spec.kind == PageSliceKind.CODE_LINE && spec.styledText.text.all { it == '\u00A0' || it == ' ' }) {
                        val blankCodeH = (baseFontPx * effectiveCodeScale * 0.65f).roundToInt().coerceAtLeast(6)
                        val tentativeBoxTop = if (yCursor == 0 && boxTopFirstPx == 0) boxTopContPx else boxTopFirstPx
                        if (yCursor > 0 && yCursor + effectiveTopGapPx + tentativeBoxTop + blankCodeH + boxBottomLastPx > columnHeightPx) {
                            advanceColumnOrPage()
                        }
                        val actualTopGap = if (yCursor > 0) effectiveTopGapPx else 0
                        val actualBoxTop = if (yCursor == 0 && boxTopFirstPx == 0) boxTopContPx else boxTopFirstPx
                        currentSlices += PageElementSlice(
                            bodyIndex = 0,
                            blockIndex = blockIdx,
                            startOffset = 0,
                            endOffset = spec.styledText.text.length,
                            text = spec.styledText.text,
                            spans = spec.styledText.spans,
                            kind = PageSliceKind.CODE_LINE,
                            columnIndex = currentCol,
                            yTopPx = yCursor,
                            heightPx = blankCodeH,
                            topGapPx = actualTopGap,
                            bottomGapPx = effectiveBottomGapPx,
                            boxTopPadPx = actualBoxTop,
                            boxBottomPadPx = boxBottomLastPx,
                        )
                        yCursor += actualTopGap + actualBoxTop + blankCodeH + boxBottomLastPx + effectiveBottomGapPx
                    } else {
                        val blockSp = config.fontSizeSp * spec.fontSizeScale
                        val blockIndentSp = when {
                            spec.firstLineIndentPx <= 0 -> 0f
                            spec.overrideFirstLineIndentEm != null -> config.fontSizeSp * spec.overrideFirstLineIndentEm
                            spec.kind == PageSliceKind.QUOTE || spec.isBulletItem -> config.fontSizeSp * 0.65f
                            else -> config.fontSizeSp * 1.25f
                        }
                        val effectiveJustify = when (spec.overrideAlign) {
                            BlockTextAlignment.JUSTIFY -> true
                            BlockTextAlignment.LEFT, BlockTextAlignment.CENTER, BlockTextAlignment.RIGHT -> false
                            BlockTextAlignment.DEFAULT -> config.justified && spec.allowJustify
                        }
                        emitStyledSlices(
                            blockIdx = blockIdx,
                            baseOffsetInBlock = 0,
                            fullStyled = spec.styledText,
                            kind = spec.kind,
                            widthPx = (columnWidthPx - spec.extraHorizontalInsetPx).coerceAtLeast(80),
                            fontSizePx = resolveSpPx(blockSp),
                            fontSizeSp = blockSp,
                            explicitLineHeightPx = ceil(resolveSpPx(blockSp * effLineMult)).roundToInt(),
                            bold = spec.bold,
                            italic = spec.italic,
                            monospace = spec.monospace,
                            centered = spec.centered,
                            alignEnd = spec.alignEnd,
                            justified = effectiveJustify,
                            hyphenation = config.hyphenation && spec.allowHyphenation,
                            firstLineIndentPx = spec.firstLineIndentPx,
                            firstLineIndentSp = blockIndentSp,
                            topGapFirstSlicePx = effectiveTopGapPx,
                            bottomGapLastSlicePx = effectiveBottomGapPx,
                            boxTopPadFirstSlicePx = boxTopFirstPx,
                            boxTopPadContinuationPx = boxTopContPx,
                            boxBottomPadLastSlicePx = boxBottomLastPx,
                            boxBottomPadContinuationPx = boxBottomContPx,
                            depth = spec.depth,
                            isBulletItem = spec.isBulletItem,
                            inCite = spec.inCite,
                            overrideFontFamily = spec.overrideFontFamily,
                            overrideAlign = spec.overrideAlign,
                            overrideFontScale = spec.overrideFontScale,
                            overrideLineHeightMultiplier = spec.overrideLineHeightMultiplier,
                            overrideFirstLineIndentEm = spec.overrideFirstLineIndentEm,
                            dashSpaces = dashSpaces,
                            config = config,
                            measurer = measurer,
                            columnHeightPx = columnHeightPx,
                            getCursor = { currentCol to yCursor },
                            setCursor = { yCursor = it },
                            advance = ::advanceColumnOrPage,
                            appendSlice = { currentSlices += it },
                        )
                    }

                    if (block is BlockNode.SectionTitleBlock && block.pageBreakAfter) {
                        advanceFullPage()
                    }
                }
            }
        }

        if (currentSlices.isNotEmpty() || rawPages.isEmpty()) {
            rawPages += currentSlices
        }

        // Mark code-card container boundaries (`isContainerStart` / `isContainerEnd`) so multi-line
        // listings group into a single `0/5dp` card per column and square off cleanly across page tears.
        for (pageSlices in rawPages) {
            var idx = 0
            while (idx < pageSlices.size) {
                val first = pageSlices[idx]
                if (first.kind != PageSliceKind.CODE_LINE) {
                    idx++
                    continue
                }
                var end = idx + 1
                while (end < pageSlices.size) {
                    val cand = pageSlices[end]
                    if (cand.kind != PageSliceKind.CODE_LINE || cand.columnIndex != first.columnIndex) break
                    val candBlk = blocks.getOrNull(cand.blockIndex) as? BlockNode.ParagraphBlock
                    val startsSeparateListing = candBlk != null &&
                        cand.blockIndex != pageSlices[end - 1].blockIndex &&
                        candBlk.startsNewCodeBlock &&
                        !cand.isContinuation
                    if (startsSeparateListing) break
                    end++
                }

                val firstBlk = blocks.getOrNull(first.blockIndex) as? BlockNode.ParagraphBlock
                val prevBlk = blocks.getOrNull(first.blockIndex - 1) as? BlockNode.ParagraphBlock
                val isFirstOfRun = !first.isContinuation &&
                    (firstBlk?.startsNewCodeBlock == true || prevBlk?.isCodeBlockLine != true)

                val last = pageSlices[end - 1]
                val nextBlk = blocks.getOrNull(last.blockIndex + 1) as? BlockNode.ParagraphBlock
                val nextContinuesRun = nextBlk != null && nextBlk.isCodeBlockLine && !nextBlk.startsNewCodeBlock
                val isLastOfRun = !last.continuesOnNextPage && !nextContinuesRun

                for (k in idx until end) {
                    val cur = pageSlices[k]
                    val startFlag = k == idx && isFirstOfRun
                    val endFlag = k == end - 1 && isLastOfRun
                    pageSlices[k] = cur.copy(
                        isContainerStart = startFlag,
                        isContainerEnd = endFlag,
                        bottomGapPx = if (k == end - 1 && !isLastOfRun) 0 else cur.bottomGapPx,
                    )
                }
                idx = end
            }
        }

        val prelimPages = rawPages.mapIndexed { pageIdx, slices ->
            val firstSlice = slices.firstOrNull()
            val lastSlice = slices.lastOrNull()
            val startLoc = if (firstSlice != null) {
                BookLocator(firstSlice.bodyIndex, firstSlice.blockIndex, firstSlice.startOffset)
            } else {
                BookLocator(0, 0, 0)
            }
            val endLoc = if (lastSlice != null) {
                BookLocator(lastSlice.bodyIndex, lastSlice.blockIndex, (lastSlice.endOffset - 1).coerceAtLeast(lastSlice.startOffset))
            } else {
                startLoc
            }
            ReflowPage(
                pageIndex = pageIdx,
                slices = slices,
                startLocator = startLoc,
                endLocator = endLoc,
            )
        }

        val tempBook = PaginatedBook(config = config, pages = prelimPages)
        val tocPageMap = linkedMapOf<Int, Int>()
        document.toc.forEachIndexed { tocIdx, entry ->
            tocPageMap[tocIdx] = tempBook.pageForLocator(entry.locator)
        }

        val sortedTocStarts = document.toc.mapIndexed { idx, entry ->
            (tocPageMap[idx] ?: 0) to entry.title
        }.sortedBy { it.first }

        val enrichedPages = prelimPages.map { page ->
            var activeChapter: String? = null
            var nextChapterPage = prelimPages.size
            for (i in sortedTocStarts.indices) {
                val (startP, title) = sortedTocStarts[i]
                if (startP <= page.pageIndex) {
                    activeChapter = title
                    nextChapterPage = if (i + 1 < sortedTocStarts.size) {
                        sortedTocStarts[i + 1].first.coerceAtLeast(page.pageIndex + 1)
                    } else {
                        prelimPages.size
                    }
                } else if (activeChapter == null) {
                    // Before first TOC entry (e.g. dedicated title page)
                    nextChapterPage = startP.coerceAtLeast(page.pageIndex + 1)
                    break
                }
            }
            val pagesLeft = (nextChapterPage - page.pageIndex).coerceAtLeast(1)
            page.copy(
                chapterTitle = activeChapter ?: document.metadata.title,
                pagesLeftInChapter = pagesLeft,
            )
        }

        val oneBasedTocPages = tocPageMap.mapValues { (it.value + 1).coerceAtLeast(1) }

        return PaginatedBook(
            config = config,
            pages = enrichedPages,
            tocPageNumbers = oneBasedTocPages,
        )
    }

    private fun emitStyledSlices(
        blockIdx: Int,
        baseOffsetInBlock: Int,
        fullStyled: StyledText,
        kind: PageSliceKind,
        widthPx: Int,
        fontSizePx: Float,
        fontSizeSp: Float,
        explicitLineHeightPx: Int,
        bold: Boolean,
        italic: Boolean,
        monospace: Boolean,
        centered: Boolean,
        alignEnd: Boolean = false,
        justified: Boolean,
        hyphenation: Boolean,
        firstLineIndentPx: Int,
        firstLineIndentSp: Float,
        topGapFirstSlicePx: Int,
        bottomGapLastSlicePx: Int,
        boxTopPadFirstSlicePx: Int = 0,
        boxTopPadContinuationPx: Int = 0,
        boxBottomPadLastSlicePx: Int = 0,
        boxBottomPadContinuationPx: Int = 0,
        depth: Int = 0,
        isBulletItem: Boolean = false,
        inCite: Boolean = false,
        leadingSkipChars: Int = 0,
        listMarker: String? = null,
        listMarkerSlotPx: Int = 0,
        listOrdered: Boolean = false,
        overrideFontFamily: String? = null,
        overrideAlign: BlockTextAlignment = BlockTextAlignment.DEFAULT,
        overrideFontScale: Float? = null,
        overrideLineHeightMultiplier: Float? = null,
        overrideFirstLineIndentEm: Float? = null,
        letterSpacingEm: Float = 0f,
        dashSpaces: DashSpacePair = DashSpacePair.NBSP_AND_SPACE,
        config: PaginationConfig,
        measurer: BlockLineMeasurer,
        columnHeightPx: Int,
        getCursor: () -> Pair<Int, Int>,
        setCursor: (Int) -> Unit,
        advance: () -> Unit,
        appendSlice: (PageElementSlice) -> Unit,
    ) {
        val leadingShift = leadingSkipChars.coerceIn(0, fullStyled.text.length)
        val rawMeasureTarget = if (leadingShift > 0) {
            fullStyled.text.substring(leadingShift)
        } else {
            fullStyled.text
        }
        val shiftedSpansForMeasure = if (leadingShift > 0 && fullStyled.spans.isNotEmpty()) {
            fullStyled.spans.mapNotNull { sp ->
                val s = (sp.start - leadingShift).coerceIn(0, rawMeasureTarget.length)
                val e = (sp.end - leadingShift).coerceIn(s, rawMeasureTarget.length)
                if (e > s) sp.copy(start = s, end = e) else null
            }
        } else {
            fullStyled.spans
        }
        val preparedMeasureTarget = ReaderTypography.prepareForLayout(
            text = rawMeasureTarget,
            spans = shiftedSpansForMeasure,
            isMonospaceBlock = monospace,
            dashSpaces = dashSpaces,
            normalizeLeadingMarkerAtStart = true,
        )
        val normalizedMeasureTarget = preparedMeasureTarget.text
        val fullNormalized = if (leadingShift > 0) {
            fullStyled.text.substring(0, leadingShift) + normalizedMeasureTarget
        } else {
            normalizedMeasureTarget
        }
        val fullLeadingFixedSpaceIndices = if (leadingShift > 0 && preparedMeasureTarget.leadingFixedSpaceIndices.isNotEmpty()) {
            preparedMeasureTarget.leadingFixedSpaceIndices.mapTo(HashSet(preparedMeasureTarget.leadingFixedSpaceIndices.size)) {
                it + leadingShift
            }
        } else {
            preparedMeasureTarget.leadingFixedSpaceIndices
        }

        val effLineSpacingMult = overrideLineHeightMultiplier ?: config.lineSpacingMultiplier
        val rawLines = measurer.measureTextLines(
            text = normalizedMeasureTarget,
            widthPx = widthPx,
            fontSizePx = fontSizePx,
            lineSpacingMultiplier = effLineSpacingMult,
            bold = bold,
            italic = italic,
            monospace = monospace,
            centered = centered,
            justified = justified,
            hyphenation = hyphenation,
            firstLineIndentPx = firstLineIndentPx,
            lang = config.lang,
            explicitLineHeightPx = explicitLineHeightPx,
            fontSizeSp = fontSizeSp,
            firstLineIndentSp = firstLineIndentSp,
            spans = shiftedSpansForMeasure,
            alignEnd = alignEnd,
            fontFamilyOverride = overrideFontFamily,
            letterSpacingEm = letterSpacingEm,
        )

        val lines = if (leadingShift > 0 && rawLines.isNotEmpty()) {
            rawLines.mapIndexed { idx, ln ->
                MeasuredLine(
                    startOffset = if (idx == 0) 0 else ln.startOffset + leadingShift,
                    endOffset = ln.endOffset + leadingShift,
                    heightPx = ln.heightPx,
                    hasAutoHyphen = ln.hasAutoHyphen,
                )
            }
        } else {
            rawLines
        }

        var currentLines = lines
        var lineIdx = 0
        var isFirstSliceOfBlock = true
        while (lineIdx < currentLines.size) {
            var (col, yCur) = getCursor()
            val effectiveTopGap = if (isFirstSliceOfBlock && yCur > 0) {
                topGapFirstSlicePx
            } else if (isFirstSliceOfBlock && kind == PageSliceKind.SECTION_TITLE && topGapFirstSlicePx > 0) {
                topGapFirstSlicePx
            } else {
                0
            }
            val firstLine = currentLines[lineIdx]
            val initialBoxTop = if (isFirstSliceOfBlock) {
                if (yCur == 0 && boxTopPadFirstSlicePx == 0 && boxTopPadContinuationPx > 0) {
                    boxTopPadContinuationPx
                } else {
                    boxTopPadFirstSlicePx
                }
            } else {
                boxTopPadContinuationPx
            }
            val initialMinBoxBottom = if (lineIdx == currentLines.lastIndex) {
                boxBottomPadLastSlicePx
            } else {
                boxBottomPadContinuationPx
            }

            if (yCur > 0 && yCur + effectiveTopGap + initialBoxTop + firstLine.heightPx + initialMinBoxBottom > columnHeightPx) {
                advance()
                val nextCur = getCursor()
                col = nextCur.first
                yCur = nextCur.second
            }

            val topGapOnThisPage = if (isFirstSliceOfBlock && (yCur > 0 || (kind == PageSliceKind.SECTION_TITLE && topGapFirstSlicePx > 0))) {
                topGapFirstSlicePx
            } else {
                0
            }
            val boxTopPadOnThisPage = when {
                !isFirstSliceOfBlock -> boxTopPadContinuationPx
                yCur == 0 && boxTopPadFirstSlicePx == 0 && boxTopPadContinuationPx > 0 -> boxTopPadContinuationPx
                else -> boxTopPadFirstSlicePx
            }

            val sliceStartLine = lineIdx
            var sliceTextHeight = 0
            while (lineIdx < currentLines.size) {
                val ln = currentLines[lineIdx]
                val reservedBottom = if (lineIdx == currentLines.lastIndex) {
                    boxBottomPadLastSlicePx
                } else {
                    boxBottomPadContinuationPx
                }
                if (sliceTextHeight > 0 && yCur + topGapOnThisPage + boxTopPadOnThisPage + sliceTextHeight + ln.heightPx + reservedBottom > columnHeightPx) {
                    break
                }
                sliceTextHeight += ln.heightPx
                lineIdx++
                if (yCur + topGapOnThisPage + boxTopPadOnThisPage + sliceTextHeight + reservedBottom >= columnHeightPx) break
            }

            val isLastSliceOfBlock = lineIdx >= currentLines.size
            val boxBottomPadOnThisPage = if (isLastSliceOfBlock) {
                boxBottomPadLastSlicePx
            } else {
                boxBottomPadContinuationPx
            }
            val localStart = currentLines[sliceStartLine].startOffset
            val contentStart = if (isFirstSliceOfBlock) maxOf(localStart, leadingShift) else localStart
            var localEnd = currentLines[lineIdx - 1].endOffset
            var rolledBackMidWord = false
            var sliceEndsWithAutoHyphen = false

            fun rollBackMidWord(candidateEnd: Int): Pair<Int, Boolean> {
                if (candidateEnd > contentStart && candidateEnd < fullStyled.text.length) {
                    val prevCh = fullStyled.text[candidateEnd - 1]
                    val nextCh = fullStyled.text[candidateEnd]
                    if (prevCh.isLetter() && nextCh.isLetter()) {
                        var wordStart = candidateEnd - 1
                        while (wordStart > contentStart && fullStyled.text[wordStart - 1].isLetter()) {
                            wordStart--
                        }
                        while (wordStart > contentStart && fullStyled.text[wordStart - 1] in "«\"([„“'") {
                            wordStart--
                        }
                        val hasPrefixContent = wordStart > contentStart &&
                            fullStyled.text.substring(contentStart, wordStart).any { !it.isWhitespace() }
                        if (hasPrefixContent) {
                            return wordStart to true
                        }
                    }
                }
                return candidateEnd to false
            }

            /**
             * Adaptive cross-page hyphenation policy (Milchin rule + gap guard):
             * - By default, rolls back mid-word breaks at page turns so words stay intact across turns.
             * - Exception: when text is justified with hyphenation enabled and rolling back the word
             *   would stretch inter-word spaces past [LineJustificationPlanner.MAX_COMFORTABLE_ROLLBACK_SPACE_EM]
             *   (creating visibly wide gaps), keeps the hyphen break and marks `endsWithAutoHyphen = true`.
             */
            fun resolvePageBreakEnd(lastLineIndex: Int): Triple<Int, Boolean, Boolean> {
                val lastLine = currentLines[lastLineIndex]
                val candidateEnd = lastLine.endOffset
                val (rolledEnd, canRollBack) = rollBackMidWord(candidateEnd)
                if (!canRollBack) {
                    return Triple(candidateEnd, false, lastLine.hasAutoHyphen)
                }
                if (justified && hyphenation && !monospace && !centered && !alignEnd && lastLine.hasAutoHyphen) {
                    val lastLineStart = maxOf(lastLine.startOffset, contentStart)
                    var rolledVisEnd = rolledEnd
                    while (
                        rolledVisEnd > lastLineStart &&
                        (fullNormalized[rolledVisEnd - 1] == ' ' || fullNormalized[rolledVisEnd - 1] == '\t')
                    ) {
                        rolledVisEnd--
                    }
                    if (rolledVisEnd > lastLineStart) {
                        val lineHasFirstIndent = firstLineIndentPx > 0 &&
                            (lastLineStart == leadingShift || (lastLineStart > leadingShift && fullNormalized[lastLineStart - 1] == '\n'))
                        val lineTargetW = (widthPx - if (lineHasFirstIndent) firstLineIndentPx else 0)
                            .coerceAtLeast(16)
                            .toFloat()
                        val exceedsComfort = measurer.wouldRollbackExceedComfortableSpace(
                            text = fullNormalized,
                            spans = fullStyled.spans,
                            leadingFixedSpaceIndices = fullLeadingFixedSpaceIndices,
                            lineStart = lastLineStart,
                            lineVisibleEnd = rolledVisEnd,
                            targetWidthPx = lineTargetW,
                            fontSizePx = fontSizePx,
                            bold = bold,
                            italic = italic,
                            monospace = monospace,
                            lang = config.lang,
                            fontFamilyOverride = overrideFontFamily,
                        )
                        if (exceedsComfort) {
                            return Triple(candidateEnd, false, true)
                        }
                    }
                }
                return Triple(rolledEnd, true, false)
            }

            if (!isLastSliceOfBlock) {
                val (adjustedEnd, didRollBack, keepHyphen) = resolvePageBreakEnd(lineIdx - 1)
                localEnd = adjustedEnd
                rolledBackMidWord = didRollBack
                sliceEndsWithAutoHyphen = keepHyphen
            }

            // Verify the actual standalone slice fits the remaining column height!
            // Guards against Knuth-Plass (LineBreak.Paragraph) re-balancing a truncated slice into +1 extra line
            // when rendered standalone on screen (including when its final line is justified for continuation).
            if (!isLastSliceOfBlock && lineIdx - sliceStartLine > 1) {
                val maxSliceHeight = (columnHeightPx - yCur - topGapOnThisPage - boxTopPadOnThisPage - boxBottomPadOnThisPage).coerceAtLeast(1)
                while (lineIdx > sliceStartLine) {
                    val candidateText = fullNormalized.substring(contentStart, localEnd)
                    val candidateSpans = sliceSpansRelative(fullStyled.spans, contentStart, localEnd)
                    val candidateJustifyLastLine = justified &&
                        candidateText.isNotBlank() &&
                        !candidateText.trimEnd(' ', '\t').endsWith('\n')
                    val verifiedLines = measurer.measureTextLines(
                        text = candidateText,
                        widthPx = widthPx,
                        fontSizePx = fontSizePx,
                        lineSpacingMultiplier = effLineSpacingMult,
                        bold = bold,
                        italic = italic,
                        monospace = monospace,
                        centered = centered,
                        justified = justified,
                        hyphenation = hyphenation,
                        firstLineIndentPx = if (isFirstSliceOfBlock) firstLineIndentPx else 0,
                        lang = config.lang,
                        explicitLineHeightPx = explicitLineHeightPx,
                        fontSizeSp = fontSizeSp,
                        firstLineIndentSp = if (isFirstSliceOfBlock) firstLineIndentSp else 0f,
                        justifyLastLine = candidateJustifyLastLine,
                        spans = candidateSpans,
                        alignEnd = alignEnd,
                        fontFamilyOverride = overrideFontFamily,
                        letterSpacingEm = letterSpacingEm,
                    )
                    val verifiedHeight = verifiedLines.sumOf { it.heightPx }
                    if (verifiedHeight <= maxSliceHeight) {
                        sliceTextHeight = verifiedHeight
                        break
                    }
                    if (lineIdx - sliceStartLine == 1) {
                        sliceTextHeight = verifiedHeight.coerceAtMost(maxSliceHeight)
                        break
                    }
                    lineIdx--
                    val (adjustedEnd, didRollBack, keepHyphen) = resolvePageBreakEnd(lineIdx - 1)
                    localEnd = adjustedEnd
                    rolledBackMidWord = didRollBack || true
                    sliceEndsWithAutoHyphen = keepHyphen
                }
            }

            val totalSliceHeight = (boxTopPadOnThisPage + sliceTextHeight + boxBottomPadOnThisPage)
                .coerceAtMost((columnHeightPx - yCur - topGapOnThisPage).coerceAtLeast(1))
            val bottomGap = if (isLastSliceOfBlock) bottomGapLastSlicePx else 0
            val subStyled = fullStyled.slice(localStart, localEnd)
            val bodyTextForContCheck = if (isFirstSliceOfBlock && leadingShift > 0) {
                subStyled.text.substring(leadingShift.coerceAtMost(subStyled.text.length))
            } else {
                subStyled.text
            }
            val continuesOnNextPage = !isLastSliceOfBlock &&
                bodyTextForContCheck.isNotBlank() &&
                !bodyTextForContCheck.trimEnd(' ', '\t').endsWith('\n')
            val startsParagraph = if (isFirstSliceOfBlock) {
                true
            } else {
                localStart > leadingShift && fullStyled.text[localStart - 1] == '\n'
            }
            val sliceListMarker = when {
                listMarker == null -> null
                isFirstSliceOfBlock -> listMarker
                else -> ""
            }
            val sliceListPrefixLen = if (listMarker != null && isFirstSliceOfBlock) leadingShift else 0

            appendSlice(
                PageElementSlice(
                    bodyIndex = 0,
                    blockIndex = blockIdx,
                    startOffset = baseOffsetInBlock + localStart,
                    endOffset = baseOffsetInBlock + localEnd,
                    text = subStyled.text,
                    spans = subStyled.spans,
                    kind = kind,
                    depth = depth,
                    indentFirstLine = firstLineIndentPx > 0 && isFirstSliceOfBlock,
                    isBulletItem = isBulletItem,
                    inCite = inCite,
                    isContinuation = !isFirstSliceOfBlock,
                    continuesOnNextPage = continuesOnNextPage,
                    endsWithAutoHyphen = sliceEndsWithAutoHyphen,
                    startsParagraph = startsParagraph,
                    listMarker = sliceListMarker,
                    listMarkerPrefixLen = sliceListPrefixLen,
                    listMarkerSlotPx = if (listMarker != null) listMarkerSlotPx else 0,
                    listOrdered = listOrdered,
                    columnIndex = col,
                    yTopPx = yCur + topGapOnThisPage,
                    heightPx = totalSliceHeight,
                    topGapPx = topGapOnThisPage,
                    bottomGapPx = bottomGap,
                    boxTopPadPx = boxTopPadOnThisPage,
                    boxBottomPadPx = boxBottomPadOnThisPage,
                    overrideFontFamily = overrideFontFamily,
                    overrideAlign = overrideAlign,
                    overrideFontScale = overrideFontScale,
                    overrideLineHeightMultiplier = overrideLineHeightMultiplier,
                    overrideFirstLineIndentEm = overrideFirstLineIndentEm,
                ),
            )

            isFirstSliceOfBlock = false
            setCursor(yCur + topGapOnThisPage + totalSliceHeight + bottomGap)
            if (!isLastSliceOfBlock) {
                advance()
                if (rolledBackMidWord) {
                    val remainingText = fullNormalized.substring(localEnd)
                    val remainingSpans = sliceSpansRelative(fullStyled.spans, localEnd, fullStyled.text.length)
                    val remeasured = measurer.measureTextLines(
                        text = remainingText,
                        widthPx = widthPx,
                        fontSizePx = fontSizePx,
                        lineSpacingMultiplier = effLineSpacingMult,
                        bold = bold,
                        italic = italic,
                        monospace = monospace,
                        centered = centered,
                        justified = justified,
                        hyphenation = hyphenation,
                        firstLineIndentPx = 0,
                        lang = config.lang,
                        explicitLineHeightPx = explicitLineHeightPx,
                        fontSizeSp = fontSizeSp,
                        firstLineIndentSp = 0f,
                        spans = remainingSpans,
                        alignEnd = alignEnd,
                        fontFamilyOverride = overrideFontFamily,
                        letterSpacingEm = letterSpacingEm,
                    )
                    currentLines = remeasured.map { ln ->
                        MeasuredLine(
                            startOffset = ln.startOffset + localEnd,
                            endOffset = ln.endOffset + localEnd,
                            heightPx = ln.heightPx,
                            hasAutoHyphen = ln.hasAutoHyphen,
                        )
                    }
                    lineIdx = 0
                }
            }
        }
    }

    private data class TextBlockSpec(
        val styledText: StyledText,
        val kind: PageSliceKind,
        val fontSizeScale: Float,
        val bold: Boolean,
        val italic: Boolean,
        val monospace: Boolean = false,
        val centered: Boolean = false,
        val alignEnd: Boolean = false,
        val firstLineIndentPx: Int = 0,
        val allowJustify: Boolean = false,
        val allowHyphenation: Boolean = false,
        val extraHorizontalInsetPx: Int = 0,
        val topGapPx: Int = 0,
        val bottomGapPx: Int = 0,
        val depth: Int = 0,
        val isBulletItem: Boolean = false,
        val inCite: Boolean = false,
        val overrideFontFamily: String? = null,
        val overrideAlign: BlockTextAlignment = BlockTextAlignment.DEFAULT,
        val overrideFontScale: Float? = null,
        val overrideLineHeightMultiplier: Float? = null,
        val overrideFirstLineIndentEm: Float? = null,
    )

    private fun describeTextualBlock(
        block: BlockNode,
        config: PaginationConfig,
        resolveSpPx: (Float) -> Float,
        pubBook: PublisherBookStyle?,
        baseFontPx: Float,
        firstLineIndentPx: Int,
        bulletIndentPx: Int,
        citeHorizontalInsetPx: Int,
        codeLeftInsetPx: Int,
        codeFontScale: Float,
        codeLineSpacingMult: Float,
        proseGapPx: Int,
        codeGapPx: Int,
        columnHeightPx: Int,
        atTopOfPage: Boolean,
        citeSubtitleFollowedByQuote: Boolean = false,
    ): TextBlockSpec = when (block) {
        is BlockNode.SectionTitleBlock -> {
            val isBookCoverTitle = block.sectionId == "__book_title__"
            val pub = if (pubBook != null) block.publisherStyle else null
            val defaultScale = when {
                isBookCoverTitle -> 1.18f
                block.depth == 0 -> 1.08f
                else -> 1.04f
            }
            val ovScale = pub?.fontScale?.coerceIn(0.70f, 1.80f)
            val effAlign = pub?.textAlign ?: BlockTextAlignment.DEFAULT
            val isCentered = when (effAlign) {
                BlockTextAlignment.LEFT, BlockTextAlignment.RIGHT, BlockTextAlignment.JUSTIFY -> false
                BlockTextAlignment.CENTER, BlockTextAlignment.DEFAULT -> true
            }
            val isAlignEnd = effAlign == BlockTextAlignment.RIGHT
            val ovFont = if (pubBook != null) {
                pub?.fontFamily ?: pubBook.defaultHeadingFontFamily ?: pubBook.defaultBodyFontFamily
            } else {
                null
            }
            val ovLineH = if (pubBook != null) {
                (pub?.lineHeightMultiplier ?: pubBook.defaultLineHeightMultiplier)?.coerceIn(1.0f, 2.2f)
            } else {
                null
            }
            val defaultTopGap = when {
                isBookCoverTitle -> (columnHeightPx * 0.04f).roundToInt()
                !atTopOfPage -> (baseFontPx * 0.75f).roundToInt()
                else -> (baseFontPx * 0.25f).roundToInt()
            }
            val effTopGap = pub?.topMarginEm?.let { (baseFontPx * it.coerceIn(0f, 4f)).roundToInt() } ?: defaultTopGap
            val effBottomGap = pub?.bottomMarginEm?.let {
                maxOf((baseFontPx * 0.25f).roundToInt(), (baseFontPx * it.coerceIn(0f, 4f)).roundToInt())
            } ?: (baseFontPx * 0.65f).roundToInt()

            TextBlockSpec(
                styledText = block.content,
                kind = PageSliceKind.SECTION_TITLE,
                fontSizeScale = ovScale ?: defaultScale,
                bold = true,
                italic = false,
                centered = isCentered,
                alignEnd = isAlignEnd,
                firstLineIndentPx = 0,
                allowJustify = false,
                allowHyphenation = false,
                topGapPx = effTopGap,
                bottomGapPx = effBottomGap,
                depth = block.depth,
                overrideFontFamily = ovFont,
                overrideAlign = effAlign,
                overrideFontScale = ovScale,
                overrideLineHeightMultiplier = ovLineH,
            )
        }

        is BlockNode.SubtitleBlock -> {
            val pub = if (pubBook != null) block.publisherStyle else null
            val defaultScale = if (block.inCite) QuoteCalloutMetrics.SUBTITLE_FONT_SIZE_SCALE else 1.02f
            val ovScale = pub?.fontScale?.coerceIn(0.70f, 1.80f)
            val effAlign = pub?.textAlign ?: BlockTextAlignment.DEFAULT
            val isCentered = when (effAlign) {
                BlockTextAlignment.LEFT, BlockTextAlignment.RIGHT, BlockTextAlignment.JUSTIFY -> false
                BlockTextAlignment.CENTER -> true
                BlockTextAlignment.DEFAULT -> !block.inCite
            }
            val isAlignEnd = effAlign == BlockTextAlignment.RIGHT
            val ovFont = if (pubBook != null) {
                pub?.fontFamily ?: pubBook.defaultHeadingFontFamily ?: pubBook.defaultBodyFontFamily
            } else {
                null
            }
            val ovLineH = if (pubBook != null) {
                (pub?.lineHeightMultiplier ?: pubBook.defaultLineHeightMultiplier)?.coerceIn(1.0f, 2.2f)
            } else {
                null
            }
            TextBlockSpec(
                styledText = block.content,
                kind = PageSliceKind.SUBTITLE,
                fontSizeScale = ovScale ?: defaultScale,
                bold = true,
                italic = block.inCite,
                centered = isCentered,
                alignEnd = isAlignEnd,
                firstLineIndentPx = 0,
                allowJustify = false,
                allowHyphenation = false,
                extraHorizontalInsetPx = if (block.inCite) citeHorizontalInsetPx else 0,
                topGapPx = if (block.inCite) (baseFontPx * 0.35f).roundToInt() else (baseFontPx * 0.55f).roundToInt(),
                bottomGapPx = if (citeSubtitleFollowedByQuote) 0 else (baseFontPx * 0.45f).roundToInt(),
                inCite = block.inCite,
                overrideFontFamily = ovFont,
                overrideAlign = effAlign,
                overrideFontScale = ovScale,
                overrideLineHeightMultiplier = ovLineH,
            )
        }

        is BlockNode.ParagraphBlock -> {
            if (block.isCodeBlockLine) {
                TextBlockSpec(
                    styledText = block.content,
                    kind = PageSliceKind.CODE_LINE,
                    fontSizeScale = codeFontScale,
                    bold = false,
                    italic = false,
                    monospace = true,
                    centered = false,
                    firstLineIndentPx = 0,
                    allowJustify = false,
                    allowHyphenation = false,
                    extraHorizontalInsetPx = codeLeftInsetPx,
                    topGapPx = 0,
                    bottomGapPx = codeGapPx,
                    overrideFontScale = codeFontScale,
                    overrideLineHeightMultiplier = codeLineSpacingMult,
                )
            } else {
                val pub = if (pubBook != null) block.publisherStyle else null
                val effAlign = if (pubBook != null) {
                    pub?.textAlign?.takeIf { it != BlockTextAlignment.DEFAULT } ?: pubBook.defaultTextAlign
                } else {
                    BlockTextAlignment.DEFAULT
                }
                val isCentered = effAlign == BlockTextAlignment.CENTER
                val isAlignEnd = effAlign == BlockTextAlignment.RIGHT
                val ovFont = if (pubBook != null) pub?.fontFamily ?: pubBook.defaultBodyFontFamily else null
                val ovScale = pub?.fontScale?.coerceIn(0.70f, 1.80f)
                val ovLineH = if (pubBook != null) {
                    (pub?.lineHeightMultiplier ?: pubBook.defaultLineHeightMultiplier)?.coerceIn(1.0f, 2.2f)
                } else {
                    null
                }
                val ovIndentEm = if (pubBook != null && !isCentered && !isAlignEnd) {
                    (pub?.firstLineIndentEm ?: pubBook.defaultFirstLineIndentEm)?.coerceIn(0f, 3.5f)
                } else {
                    null
                }
                val resolvedIndentPx = when {
                    isCentered || isAlignEnd || !block.indentFirstLine -> 0
                    ovIndentEm != null -> resolveSpPx(config.fontSizeSp * ovIndentEm).roundToInt()
                    block.isBulletItem -> bulletIndentPx
                    else -> firstLineIndentPx
                }
                val effTopGap = pub?.topMarginEm?.takeIf { it > 0.05f }?.let {
                    (baseFontPx * it.coerceIn(0f, 4f)).roundToInt()
                } ?: 0
                val effBottomGap = pub?.bottomMarginEm?.let {
                    maxOf(proseGapPx, (baseFontPx * it.coerceIn(0f, 4f)).roundToInt())
                } ?: proseGapPx

                TextBlockSpec(
                    styledText = block.content,
                    kind = PageSliceKind.PARAGRAPH,
                    fontSizeScale = ovScale ?: 1.0f,
                    bold = false,
                    italic = false,
                    centered = isCentered,
                    alignEnd = isAlignEnd,
                    firstLineIndentPx = resolvedIndentPx,
                    allowJustify = !isCentered && !isAlignEnd && effAlign != BlockTextAlignment.LEFT,
                    allowHyphenation = !isCentered && !isAlignEnd,
                    topGapPx = effTopGap,
                    bottomGapPx = effBottomGap,
                    isBulletItem = block.isBulletItem,
                    overrideFontFamily = ovFont,
                    overrideAlign = effAlign,
                    overrideFontScale = ovScale,
                    overrideLineHeightMultiplier = ovLineH,
                    overrideFirstLineIndentEm = ovIndentEm,
                )
            }
        }

        is BlockNode.PoemBlock -> TextBlockSpec(
            styledText = StyledText(block.plainText),
            kind = PageSliceKind.POEM,
            fontSizeScale = 0.96f,
            bold = false,
            italic = true,
            centered = false,
            firstLineIndentPx = 0,
            allowJustify = false,
            allowHyphenation = false,
            extraHorizontalInsetPx = (firstLineIndentPx * 1.4f).roundToInt(),
            topGapPx = (baseFontPx * 0.35f).roundToInt(),
            bottomGapPx = (baseFontPx * 0.45f).roundToInt(),
        )

        is BlockNode.QuoteBlock -> TextBlockSpec(
            styledText = flattenStyledParagraphs(block.paragraphs, block.author),
            kind = PageSliceKind.QUOTE,
            fontSizeScale = QuoteCalloutMetrics.FONT_SIZE_SCALE,
            bold = false,
            italic = true,
            centered = false,
            firstLineIndentPx = 0,
            allowJustify = true,
            allowHyphenation = true,
            extraHorizontalInsetPx = citeHorizontalInsetPx,
            topGapPx = (baseFontPx * 0.35f).roundToInt(),
            bottomGapPx = (baseFontPx * 0.45f).roundToInt(),
            inCite = true,
        )

        else -> TextBlockSpec(
            styledText = StyledText(block.plainText),
            kind = PageSliceKind.PARAGRAPH,
            fontSizeScale = 1.0f,
            bold = false,
            italic = false,
            bottomGapPx = proseGapPx,
        )
    }

    private fun flattenStyledParagraphs(paras: List<StyledText>, author: StyledText?): StyledText {
        val all = buildList {
            paras.forEach { if (it.text.isNotEmpty()) add(it) }
            author?.takeIf { it.text.isNotEmpty() }?.let { add(it) }
        }
        val sb = StringBuilder()
        val spans = mutableListOf<InlineSpan>()
        all.forEachIndexed { index, item ->
            if (index > 0) sb.append('\n')
            val offset = sb.length
            sb.append(item.text)
            item.spans.forEach { spans += it.copy(start = it.start + offset, end = it.end + offset) }
        }
        return StyledText(sb.toString(), spans)
    }

    private fun sliceSpansRelative(
        spans: List<InlineSpan>,
        startOffset: Int,
        endOffset: Int,
    ): List<InlineSpan> {
        if (spans.isEmpty() || endOffset <= startOffset) return emptyList()
        val len = endOffset - startOffset
        val out = ArrayList<InlineSpan>(spans.size)
        for (i in spans.indices) {
            val sp = spans[i]
            val s = (sp.start - startOffset).coerceIn(0, len)
            val e = (sp.end - startOffset).coerceIn(s, len)
            if (e > s) out += sp.copy(start = s, end = e)
        }
        return out
    }
}

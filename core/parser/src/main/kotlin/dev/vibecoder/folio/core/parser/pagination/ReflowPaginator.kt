package dev.vibecoder.folio.core.parser.pagination

import android.graphics.Typeface
import android.graphics.text.LineBreaker
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import dev.vibecoder.folio.core.domain.BlockNode
import dev.vibecoder.folio.core.domain.BookDocument
import dev.vibecoder.folio.core.domain.BookLocator
import dev.vibecoder.folio.core.domain.DashSpacePair
import dev.vibecoder.folio.core.domain.EpigraphMetrics
import dev.vibecoder.folio.core.domain.InlineSpan
import dev.vibecoder.folio.core.domain.LineJustificationPlanner
import dev.vibecoder.folio.core.domain.ListHangingMetrics
import dev.vibecoder.folio.core.domain.PageElementSlice
import dev.vibecoder.folio.core.domain.PageSliceKind
import dev.vibecoder.folio.core.domain.PaginatedBook
import dev.vibecoder.folio.core.domain.PaginationConfig
import dev.vibecoder.folio.core.domain.QuoteCalloutMetrics
import dev.vibecoder.folio.core.domain.ReaderTypography
import dev.vibecoder.folio.core.domain.ReflowPage
import dev.vibecoder.folio.core.domain.SpanStyleType
import dev.vibecoder.folio.core.domain.StyledText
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
    ): List<MeasuredLine> {
        val lineHeightPx = (explicitLineHeightPx ?: ceil(fontSizePx * lineSpacingMultiplier * 1.08f).roundToInt()).coerceAtLeast(12)
        if (text.isEmpty()) {
            return listOf(MeasuredLine(0, 0, lineHeightPx))
        }

        val charWidthFactor = when {
            monospace -> 0.61f
            bold -> 0.59f
            else -> 0.54f
        }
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
        val fontSizeBits: Int,
        val bold: Boolean,
        val italic: Boolean,
        val monospace: Boolean,
        val lang: String,
    )

    private val paintCache = HashMap<PaintKey, TextPaint>(16)
    private var androidLayoutAvailable: Boolean? = null

    private fun obtainPaint(
        fontSizePx: Float,
        bold: Boolean,
        italic: Boolean,
        monospace: Boolean,
        lang: String,
    ): TextPaint {
        val normLang = lang.ifBlank { "en" }
        val key = PaintKey(fontSizePx.toBits(), bold, italic, monospace, normLang)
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
                Typeface.create(Typeface.MONOSPACE, style)
            } else {
                typefaceResolver?.invoke(fontFamily, bold, italic)
                    ?: Typeface.create(
                        if (
                            fontFamily.contains("Sans", ignoreCase = true) ||
                            fontFamily.equals("Roboto", ignoreCase = true) ||
                            fontFamily.equals("FiraGO", ignoreCase = true) ||
                            fontFamily.contains("Atkinson", ignoreCase = true)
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
    ): List<MeasuredLine> {
        val composeLineH = (explicitLineHeightPx ?: ceil(fontSizePx * lineSpacingMultiplier).roundToInt()).coerceAtLeast(12)
        if (text.isEmpty()) {
            return listOf(MeasuredLine(0, 0, composeLineH))
        }
        if (androidLayoutAvailable == false) {
            return ProportionalLineMeasurer.measureTextLines(
                text, widthPx, fontSizePx, lineSpacingMultiplier, bold, italic, monospace, centered, justified, hyphenation, firstLineIndentPx, lang, explicitLineHeightPx,
            )
        }
        return try {
            val probePaint = obtainPaint(fontSizePx, bold, italic, monospace, lang)
            val avail = androidLayoutAvailable ?: (probePaint.measureText("M") > 0f).also { androidLayoutAvailable = it }
            if (!avail) {
                return ProportionalLineMeasurer.measureTextLines(
                    text, widthPx, fontSizePx, lineSpacingMultiplier, bold, italic, monospace, centered, justified, hyphenation, firstLineIndentPx, lang, explicitLineHeightPx,
                )
            }

            // Share the exact same Pass 1 StaticLayout builder (greedy soft-hyphen bilingual RU+EN,
            // BREAK_STRATEGY_SIMPLE, real InlineSpan metrics) used by FolioRichText renderer!
            val pass1 = FolioTextLayoutEngine.computePass1Lines(
                prepared = dev.vibecoder.folio.core.domain.PreparedLayoutText(text),
                spans = spans,
                widthPx = widthPx,
                fontFamily = fontFamily,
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
            )

            if (pass1.lines.isEmpty()) {
                return ProportionalLineMeasurer.measureTextLines(
                    text, widthPx, fontSizePx, lineSpacingMultiplier, bold, italic, monospace, centered, justified, hyphenation, firstLineIndentPx, lang, explicitLineHeightPx,
                )
            }

            val measured = ArrayList<MeasuredLine>(pass1.lines.size)
            for (line in pass1.lines) {
                if (line.endOffset > line.startOffset) {
                    measured += MeasuredLine(line.startOffset, line.endOffset, composeLineH, hasAutoHyphen = line.hasAutoHyphen)
                }
            }
            if (measured.isEmpty()) {
                ProportionalLineMeasurer.measureTextLines(
                    text, widthPx, fontSizePx, lineSpacingMultiplier, bold, italic, monospace, centered, justified, hyphenation, firstLineIndentPx, lang, explicitLineHeightPx,
                )
            } else {
                measured
            }
        } catch (_: Throwable) {
            ProportionalLineMeasurer.measureTextLines(
                text, widthPx, fontSizePx, lineSpacingMultiplier, bold, italic, monospace, centered, justified, hyphenation, firstLineIndentPx, lang, explicitLineHeightPx,
            )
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
    ): Boolean {
        if (androidLayoutAvailable == false) {
            return ProportionalLineMeasurer.wouldRollbackExceedComfortableSpace(
                text, spans, leadingFixedSpaceIndices, lineStart, lineVisibleEnd, targetWidthPx, fontSizePx, bold, italic, monospace, lang,
            )
        }
        return try {
            val probePaint = obtainPaint(fontSizePx, bold, italic, monospace, lang)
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
                    fontFamily = fontFamily,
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
        val codeGapPx = (baseFontPx * 0.08f).roundToInt().coerceAtLeast(2)
        val firstLineIndentPx = resolveSpPx(config.fontSizeSp * 1.25f).roundToInt()
        val bulletFirstLineIndentPx = resolveSpPx(config.fontSizeSp * 0.65f).roundToInt()
        val citeHorizontalInsetPx = QuoteCalloutMetrics.horizontalInsetPx(density)
        val quoteInnerPadVPx = QuoteCalloutMetrics.innerPadVPx(density)
        val quoteContPadVPx = QuoteCalloutMetrics.contPadVPx(density)
        val epigraphHorizontalInsetPx = EpigraphMetrics.horizontalInsetPx(density)
        val codeLeftInsetPx = (8f * density).roundToInt()
        val listOuterStartPx = ListHangingMetrics.outerStartPx(density)
        val baseLineHeightPx = ceil(resolveSpPx(config.fontSizeSp * config.lineSpacingMultiplier)).roundToInt().coerceAtLeast(12)
        val dashSpaces = dashSpacePairResolver(config.fontFamily)

        val measurer = measurerFactory(config)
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
                    val captionText = block.plainText
                    val imagePath = document.extractedAssets[block.imageId]
                        ?: document.extractedAssets.entries.firstOrNull { it.key.equals(block.imageId, true) }?.value
                    val dims = imagePath?.let { imageDimensionResolver(it) }?.takeIf { it.first > 0 && it.second > 0 }

                    val minImgH = (72f * density).roundToInt().coerceAtMost(columnHeightPx)
                    val maxImgCapPx = minOf(
                        (columnHeightPx * 0.44f).roundToInt(),
                        (320f * density).roundToInt(),
                    ).coerceAtLeast(minImgH)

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
                    val rawImgBoxH = if (dims != null) {
                        val (natW, natH) = dims
                        ceil(columnWidthPx.toFloat() * natH.toFloat() / natW.toFloat()).roundToInt()
                    } else {
                        minOf((columnHeightPx * 0.34f).roundToInt(), (260f * density).roundToInt())
                    }
                    val imgBoxH = rawImgBoxH.coerceIn(minImgH, minOf(maxImgCapPx, maxImgBoxForColumn))
                    val totalImgSliceH = (imgBoxH + captionTotalPx).coerceAtMost(columnHeightPx)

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
                        emitStyledSlices(
                            blockIdx = blockIdx,
                            baseOffsetInBlock = 0,
                            fullStyled = bodyStyled,
                            kind = PageSliceKind.EPIGRAPH,
                            widthPx = epigraphWidthPx,
                            fontSizePx = resolveSpPx(epigraphSp),
                            fontSizeSp = epigraphSp,
                            explicitLineHeightPx = ceil(resolveSpPx(epigraphSp * config.lineSpacingMultiplier)).roundToInt(),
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
                        emitStyledSlices(
                            blockIdx = blockIdx,
                            baseOffsetInBlock = baseOff,
                            fullStyled = authorRaw,
                            kind = PageSliceKind.EPIGRAPH_AUTHOR,
                            widthPx = epigraphWidthPx,
                            fontSizePx = resolveSpPx(authorSp),
                            fontSizeSp = authorSp,
                            explicitLineHeightPx = ceil(resolveSpPx(authorSp * config.lineSpacingMultiplier)).roundToInt(),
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
                    val listLineHeightPx = ceil(resolveSpPx(listSp * config.lineSpacingMultiplier)).roundToInt()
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
                    val quoteSp = config.fontSizeSp * QuoteCalloutMetrics.FONT_SIZE_SCALE
                    val quoteFontPx = resolveSpPx(quoteSp)
                    val quoteLineHeightPx = ceil(resolveSpPx(quoteSp * config.lineSpacingMultiplier)).roundToInt().coerceAtLeast(12)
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

                else -> {
                    if (block is BlockNode.SectionTitleBlock && block.pageBreakBefore && currentSlices.isNotEmpty()) {
                        advanceFullPage()
                    }

                    val nextBlock = blocks.getOrNull(blockIdx + 1)
                    val citeSubtitleFollowedByQuote = block is BlockNode.SubtitleBlock &&
                        block.inCite &&
                        nextBlock is BlockNode.QuoteBlock
                    val spec = describeTextualBlock(
                        block = block,
                        baseFontPx = baseFontPx,
                        firstLineIndentPx = firstLineIndentPx,
                        bulletIndentPx = bulletFirstLineIndentPx,
                        citeHorizontalInsetPx = citeHorizontalInsetPx,
                        codeLeftInsetPx = codeLeftInsetPx,
                        proseGapPx = proseGapPx,
                        codeGapPx = codeGapPx,
                        columnHeightPx = columnHeightPx,
                        atTopOfPage = yCursor == 0,
                        citeSubtitleFollowedByQuote = citeSubtitleFollowedByQuote,
                    )

                    val citeSubBoxTop = if (block is BlockNode.SubtitleBlock && block.inCite) quoteInnerPadVPx else 0
                    val citeSubBoxCont = if (block is BlockNode.SubtitleBlock && block.inCite) quoteContPadVPx else 0
                    val citeSubBoxBottom = when {
                        citeSubtitleFollowedByQuote -> (baseLineHeightPx * 0.28f).roundToInt().coerceAtLeast(proseGapPx)
                        block is BlockNode.SubtitleBlock && block.inCite -> quoteInnerPadVPx
                        else -> 0
                    }

                    // Keep-with-next for headings (SubtitleBlock and non-page-break SectionTitleBlock):
                    // never leave a heading orphaned at the very bottom of a page without at least 1 line of content below it.
                    if (
                        yCursor > 0 &&
                        (block is BlockNode.SubtitleBlock || (block is BlockNode.SectionTitleBlock && !block.pageBreakAfter)) &&
                        nextBlock != null &&
                        nextBlock !is BlockNode.EmptyLineBlock
                    ) {
                        val headingSp = config.fontSizeSp * spec.fontSizeScale
                        val headingLineH = ceil(resolveSpPx(headingSp * config.lineSpacingMultiplier)).roundToInt().coerceAtLeast(12)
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
                            lineSpacingMultiplier = config.lineSpacingMultiplier,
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
                        )
                        val followerMinH = if (citeSubtitleFollowedByQuote) {
                            ceil(resolveSpPx(config.fontSizeSp * QuoteCalloutMetrics.FONT_SIZE_SCALE * config.lineSpacingMultiplier)).roundToInt() + quoteContPadVPx
                        } else {
                            baseLineHeightPx
                        }
                        val neededForHeadingAndFollower = spec.topGapPx +
                            citeSubBoxTop +
                            headingLines.sumOf { it.heightPx } +
                            citeSubBoxBottom +
                            spec.bottomGapPx +
                            followerMinH
                        if (yCursor + neededForHeadingAndFollower > columnHeightPx) {
                            advanceColumnOrPage()
                        }
                    }

                    // Blank NBSP-only code spacer line: preserve exact text while rendering compact spacer height
                    if (spec.kind == PageSliceKind.CODE_LINE && spec.styledText.text.all { it == '\u00A0' || it == ' ' }) {
                        val blankCodeH = (baseFontPx * 0.55f).roundToInt().coerceAtLeast(8)
                        if (yCursor > 0 && yCursor + blankCodeH > columnHeightPx) {
                            advanceColumnOrPage()
                        }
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
                        )
                        yCursor += blankCodeH
                    } else {
                        val blockSp = config.fontSizeSp * spec.fontSizeScale
                        val blockIndentSp = when {
                            spec.firstLineIndentPx <= 0 -> 0f
                            spec.kind == PageSliceKind.QUOTE || spec.isBulletItem -> config.fontSizeSp * 0.65f
                            else -> config.fontSizeSp * 1.25f
                        }
                        emitStyledSlices(
                            blockIdx = blockIdx,
                            baseOffsetInBlock = 0,
                            fullStyled = spec.styledText,
                            kind = spec.kind,
                            widthPx = (columnWidthPx - spec.extraHorizontalInsetPx).coerceAtLeast(80),
                            fontSizePx = resolveSpPx(blockSp),
                            fontSizeSp = blockSp,
                            explicitLineHeightPx = ceil(resolveSpPx(blockSp * config.lineSpacingMultiplier)).roundToInt(),
                            bold = spec.bold,
                            italic = spec.italic,
                            monospace = spec.monospace,
                            centered = spec.centered,
                            justified = config.justified && spec.allowJustify,
                            hyphenation = config.hyphenation && spec.allowHyphenation,
                            firstLineIndentPx = spec.firstLineIndentPx,
                            firstLineIndentSp = blockIndentSp,
                            topGapFirstSlicePx = spec.topGapPx,
                            bottomGapLastSlicePx = spec.bottomGapPx,
                            boxTopPadFirstSlicePx = citeSubBoxTop,
                            boxTopPadContinuationPx = citeSubBoxCont,
                            boxBottomPadLastSlicePx = citeSubBoxBottom,
                            boxBottomPadContinuationPx = citeSubBoxCont,
                            depth = spec.depth,
                            isBulletItem = spec.isBulletItem,
                            inCite = spec.inCite,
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

        val rawLines = measurer.measureTextLines(
            text = normalizedMeasureTarget,
            widthPx = widthPx,
            fontSizePx = fontSizePx,
            lineSpacingMultiplier = config.lineSpacingMultiplier,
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
                        lineSpacingMultiplier = config.lineSpacingMultiplier,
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
                        lineSpacingMultiplier = config.lineSpacingMultiplier,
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
        val firstLineIndentPx: Int = 0,
        val allowJustify: Boolean = false,
        val allowHyphenation: Boolean = false,
        val extraHorizontalInsetPx: Int = 0,
        val topGapPx: Int = 0,
        val bottomGapPx: Int = 0,
        val depth: Int = 0,
        val isBulletItem: Boolean = false,
        val inCite: Boolean = false,
    )

    private fun describeTextualBlock(
        block: BlockNode,
        baseFontPx: Float,
        firstLineIndentPx: Int,
        bulletIndentPx: Int,
        citeHorizontalInsetPx: Int,
        codeLeftInsetPx: Int,
        proseGapPx: Int,
        codeGapPx: Int,
        columnHeightPx: Int,
        atTopOfPage: Boolean,
        citeSubtitleFollowedByQuote: Boolean = false,
    ): TextBlockSpec = when (block) {
        is BlockNode.SectionTitleBlock -> {
            val isBookCoverTitle = block.sectionId == "__book_title__"
            TextBlockSpec(
                styledText = block.content,
                kind = PageSliceKind.SECTION_TITLE,
                fontSizeScale = when {
                    isBookCoverTitle -> 1.18f
                    block.depth == 0 -> 1.08f
                    else -> 1.04f
                },
                bold = true,
                italic = false,
                centered = true,
                firstLineIndentPx = 0,
                allowJustify = false,
                allowHyphenation = false,
                topGapPx = when {
                    isBookCoverTitle -> (columnHeightPx * 0.04f).roundToInt()
                    !atTopOfPage -> (baseFontPx * 0.75f).roundToInt()
                    else -> (baseFontPx * 0.25f).roundToInt()
                },
                bottomGapPx = (baseFontPx * 0.65f).roundToInt(),
                depth = block.depth,
            )
        }

        is BlockNode.SubtitleBlock -> TextBlockSpec(
            styledText = block.content,
            kind = PageSliceKind.SUBTITLE,
            fontSizeScale = if (block.inCite) QuoteCalloutMetrics.SUBTITLE_FONT_SIZE_SCALE else 1.02f,
            bold = true,
            italic = block.inCite,
            centered = !block.inCite,
            firstLineIndentPx = 0,
            allowJustify = false,
            allowHyphenation = false,
            extraHorizontalInsetPx = if (block.inCite) citeHorizontalInsetPx else 0,
            topGapPx = if (block.inCite) (baseFontPx * 0.35f).roundToInt() else (baseFontPx * 0.55f).roundToInt(),
            bottomGapPx = if (citeSubtitleFollowedByQuote) 0 else (baseFontPx * 0.45f).roundToInt(),
            inCite = block.inCite,
        )

        is BlockNode.ParagraphBlock -> {
            if (block.isCodeBlockLine) {
                TextBlockSpec(
                    styledText = block.content,
                    kind = PageSliceKind.CODE_LINE,
                    fontSizeScale = 0.88f,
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
                )
            } else {
                TextBlockSpec(
                    styledText = block.content,
                    kind = PageSliceKind.PARAGRAPH,
                    fontSizeScale = 1.0f,
                    bold = false,
                    italic = false,
                    centered = false,
                    firstLineIndentPx = when {
                        !block.indentFirstLine -> 0
                        block.isBulletItem -> bulletIndentPx
                        else -> firstLineIndentPx
                    },
                    allowJustify = true,
                    allowHyphenation = true,
                    topGapPx = 0,
                    bottomGapPx = proseGapPx,
                    isBulletItem = block.isBulletItem,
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

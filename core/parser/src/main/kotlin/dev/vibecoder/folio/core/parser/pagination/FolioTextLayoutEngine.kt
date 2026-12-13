package dev.vibecoder.folio.core.parser.pagination

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.text.LineBreaker
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.LeadingMarginSpan
import android.text.style.MetricAffectingSpan
import android.text.style.RelativeSizeSpan
import android.text.style.ReplacementSpan
import android.text.style.StrikethroughSpan
import android.text.style.SubscriptSpan
import android.text.style.SuperscriptSpan
import android.text.style.UnderlineSpan
import androidx.core.graphics.withTranslation
import dev.vibecoder.folio.core.domain.CodeBlockMetrics
import dev.vibecoder.folio.core.domain.CodeSyntaxPaletteArgb
import dev.vibecoder.folio.core.domain.InlineSpan
import dev.vibecoder.folio.core.domain.LineJustificationPlanner
import dev.vibecoder.folio.core.domain.PreparedLayoutText
import dev.vibecoder.folio.core.domain.ReaderTypography
import dev.vibecoder.folio.core.domain.SpanStyleType
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Highlight range (relative to the slice's display text) drawn behind text and stretched spaces.
 */
data class HighlightRange(
    val start: Int,
    val end: Int,
    val colorArgb: Int,
)

/**
 * One pre-justified visual line ready for native Canvas drawing and exact tap/long-press hit-testing.
 */
data class FolioRenderedLine(
    val startOffset: Int,
    val endOffset: Int,
    val visibleEndOffset: Int,
    val indentXPx: Float,
    val yTopPx: Float,
    val drawOffsetYPx: Float,
    val lineLayout: StaticLayout,
)

/**
 * Complete two-pass laid-out text block produced by [FolioTextLayoutEngine]:
 * - Pass 1 (`StaticLayout`, `BREAK_STRATEGY_SIMPLE`, `HYPHENATION_FREQUENCY_FULL`, `JUSTIFICATION_MODE_NONE`)
 *   determines line breaks with full `InlineSpan` metrics — shared 1:1 with [ReflowPaginator].
 * - Pass 2 distributes justification slack per line via [LineJustificationPlanner], guaranteeing
 *   pixel-symmetric spaces around interior dashes (`—`, `–`), locked bullet/dialogue markers,
 *   flush continuation lines without phantom characters, and capped micro-tracking on 2-word lines.
 */
class FolioRenderedTextLayout(
    val widthPx: Int,
    val heightPx: Int,
    val lineHeightPx: Int,
    val lines: List<FolioRenderedLine>,
    val displayText: String,
) {
    fun draw(canvas: Canvas) {
        for (i in lines.indices) {
            val line = lines[i]
            canvas.withTranslation(line.indentXPx, line.yTopPx + line.drawOffsetYPx) {
                line.lineLayout.draw(this)
            }
        }
    }

    fun getOffsetForPosition(x: Float, y: Float): Int {
        if (lines.isEmpty() || displayText.isEmpty()) return 0
        val lineIdx = lineIndexForY(y)
        val line = lines[lineIdx]
        val localX = (x - line.indentXPx).coerceAtLeast(0f)
        val relOffset = line.lineLayout.getOffsetForHorizontal(0, localX)
        val maxRel = (line.visibleEndOffset - line.startOffset).coerceAtLeast(0)
        return (line.startOffset + relOffset.coerceIn(0, maxRel)).coerceIn(0, displayText.length)
    }

    fun isWithinLineBounds(x: Float, y: Float): Boolean {
        if (lines.isEmpty()) return false
        val lineIdx = lineIndexForY(y)
        val line = lines[lineIdx]
        val left = line.indentXPx + line.lineLayout.getLineLeft(0)
        val right = line.indentXPx + line.lineLayout.getLineRight(0)
        return x >= left && x <= right
    }

    private fun lineIndexForY(y: Float): Int {
        if (lineHeightPx <= 0) return 0
        return (y / lineHeightPx.toFloat()).toInt().coerceIn(0, lines.lastIndex)
    }
}

/**
 * Mapped line range in original `prepared.text` coordinates produced by Pass 1.
 */
data class Pass1LineRange(
    val startOffset: Int,
    val endOffset: Int,
    val visibleEndOffset: Int,
    val hasAutoHyphen: Boolean = false,
)

/**
 * Shared Pass 1 result consumed identically by both [SmartAndroidLineMeasurer] (paginator)
 * and [FolioTextLayoutEngine.buildRenderedLayout] (renderer).
 */
data class Pass1LayoutResult(
    val basePaint: TextPaint,
    val rawSpannable: SpannableStringBuilder,
    val lines: List<Pass1LineRange>,
)

/**
 * Shared Android `StaticLayout` engine powering both pagination measurement (`ReflowPaginator`)
 * and custom line-level justified rendering (`ReaderScreen`).
 */
object FolioTextLayoutEngine {

    private const val SCRIPT_RELATIVE_SIZE = 0.68f
    private const val FOOTNOTE_RELATIVE_SIZE = 0.72f
    private const val RENDERED_LAYOUT_CACHE_CAPACITY = 192

    private data class RenderedLayoutKey(
        val rawText: String,
        val spans: List<InlineSpan>,
        val highlights: List<HighlightRange>,
        val widthPx: Int,
        val fontFamily: String,
        val fontSizeBits: Int,
        val lineHeightPx: Int,
        val flags: Int,
        val firstLineIndentPx: Int,
        val lang: String,
        val textColorArgb: Int,
        val linkColorArgb: Int,
        val letterSpacingBits: Int,
        val codePalette: CodeSyntaxPaletteArgb?,
        val resolverIdentity: Int,
    )

    private val renderedLayoutLock = Any()
    private val renderedLayoutCache = object : LinkedHashMap<RenderedLayoutKey, FolioRenderedTextLayout>(
        RENDERED_LAYOUT_CACHE_CAPACITY + 16,
        0.75f,
        true,
    ) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<RenderedLayoutKey, FolioRenderedTextLayout>?,
        ): Boolean = size > RENDERED_LAYOUT_CACHE_CAPACITY
    }

    fun clearRenderedLayoutCache() {
        synchronized(renderedLayoutLock) {
            renderedLayoutCache.clear()
        }
    }

    /**
     * Thread-safe LRU-cached wrapper around [buildRenderedLayout] shared between UI `MeasurePolicy`
     * and background adjacent-page pre-warming (`Dispatchers.Default`).
     */
    fun getOrBuildRenderedLayout(
        rawText: String,
        spans: List<InlineSpan>,
        widthPx: Int,
        fontFamily: String,
        fontSizePx: Float,
        lineHeightPx: Int,
        bold: Boolean,
        italic: Boolean,
        monospace: Boolean,
        centered: Boolean,
        justified: Boolean,
        hyphenation: Boolean,
        firstLineIndentPx: Int,
        startsParagraph: Boolean,
        justifyLastLine: Boolean,
        endsWithAutoHyphen: Boolean = false,
        lang: String,
        textColorArgb: Int,
        linkColorArgb: Int,
        highlights: List<HighlightRange> = emptyList(),
        typefaceResolver: ((family: String, bold: Boolean, italic: Boolean) -> Typeface?)? = null,
        alignEnd: Boolean = false,
        letterSpacingEm: Float = 0f,
        codePalette: CodeSyntaxPaletteArgb? = null,
    ): FolioRenderedTextLayout {
        val safeWidth = widthPx.coerceAtLeast(64)
        val safeLineH = lineHeightPx.coerceAtLeast(12)
        if (rawText.isEmpty()) {
            return FolioRenderedTextLayout(
                widthPx = safeWidth,
                heightPx = 0,
                lineHeightPx = safeLineH,
                lines = emptyList(),
                displayText = "",
            )
        }
        val flags = (if (bold) 1 else 0) or
            (if (italic) 2 else 0) or
            (if (monospace) 4 else 0) or
            (if (centered) 8 else 0) or
            (if (alignEnd) 16 else 0) or
            (if (justified) 32 else 0) or
            (if (hyphenation) 64 else 0) or
            (if (startsParagraph) 128 else 0) or
            (if (justifyLastLine) 256 else 0) or
            (if (endsWithAutoHyphen) 512 else 0)
        val key = RenderedLayoutKey(
            rawText = rawText,
            spans = spans,
            highlights = highlights,
            widthPx = safeWidth,
            fontFamily = fontFamily,
            fontSizeBits = fontSizePx.toBits(),
            lineHeightPx = safeLineH,
            flags = flags,
            firstLineIndentPx = firstLineIndentPx,
            lang = lang,
            textColorArgb = textColorArgb,
            linkColorArgb = linkColorArgb,
            letterSpacingBits = letterSpacingEm.toBits(),
            codePalette = codePalette,
            resolverIdentity = System.identityHashCode(typefaceResolver),
        )
        synchronized(renderedLayoutLock) {
            renderedLayoutCache[key]?.let { return it }
        }
        val built = buildRenderedLayout(
            rawText = rawText,
            spans = spans,
            widthPx = safeWidth,
            fontFamily = fontFamily,
            fontSizePx = fontSizePx,
            lineHeightPx = safeLineH,
            bold = bold,
            italic = italic,
            monospace = monospace,
            centered = centered,
            justified = justified,
            hyphenation = hyphenation,
            firstLineIndentPx = firstLineIndentPx,
            startsParagraph = startsParagraph,
            justifyLastLine = justifyLastLine,
            endsWithAutoHyphen = endsWithAutoHyphen,
            lang = lang,
            textColorArgb = textColorArgb,
            linkColorArgb = linkColorArgb,
            highlights = highlights,
            typefaceResolver = typefaceResolver,
            alignEnd = alignEnd,
            letterSpacingEm = letterSpacingEm,
            codePalette = codePalette,
        )
        synchronized(renderedLayoutLock) {
            renderedLayoutCache[key] = built
        }
        return built
    }

    fun resolveTypeface(
        fontFamily: String,
        bold: Boolean,
        italic: Boolean,
        monospace: Boolean,
        typefaceResolver: ((family: String, bold: Boolean, italic: Boolean) -> Typeface?)?,
    ): Typeface {
        val style = when {
            bold && italic -> Typeface.BOLD_ITALIC
            bold -> Typeface.BOLD
            italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        if (monospace) {
            return typefaceResolver?.invoke(CodeBlockMetrics.MONOSPACE_FONT_FAMILY, bold, italic)
                ?: Typeface.create(Typeface.MONOSPACE, style)
        }
        return typefaceResolver?.invoke(fontFamily, bold, italic)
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

    fun buildTextPaint(
        fontFamily: String,
        fontSizePx: Float,
        bold: Boolean,
        italic: Boolean,
        monospace: Boolean,
        lang: String,
        textColorArgb: Int,
        typefaceResolver: ((family: String, bold: Boolean, italic: Boolean) -> Typeface?)?,
        letterSpacingEm: Float = 0f,
    ): TextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        textSize = fontSizePx
        color = textColorArgb
        textLocale = Locale.forLanguageTag(lang.ifBlank { "en" })
        typeface = resolveTypeface(fontFamily, bold, italic, monospace, typefaceResolver)
        if (letterSpacingEm != 0f) {
            letterSpacing = letterSpacingEm
        }
    }

    /**
     * Pass 1: computes canonical line breaks with full [InlineSpan] metrics.
     * When [hyphenation] is enabled on body text, runs our deterministic greedy bilingual (RU + EN)
     * line-breaker directly over [rawSpannable] using [Hyphenator.findBreakOffsets] and exact
     * Android glyph measurements (`Layout.getDesiredWidth`), guaranteeing maximally aggressive
     * zero-penalty syllable packing independent of OEM Minikin `StaticLayout` heuristics.
     */
    fun computePass1Lines(
        prepared: PreparedLayoutText,
        spans: List<InlineSpan>,
        widthPx: Int,
        fontFamily: String,
        fontSizePx: Float,
        bold: Boolean,
        italic: Boolean,
        monospace: Boolean,
        centered: Boolean,
        hyphenation: Boolean,
        firstLineIndentPx: Int,
        lang: String,
        textColorArgb: Int = 0xFF000000.toInt(),
        linkColorArgb: Int = 0xFF262FAB.toInt(),
        highlights: List<HighlightRange> = emptyList(),
        typefaceResolver: ((family: String, bold: Boolean, italic: Boolean) -> Typeface?)? = null,
        alignEnd: Boolean = false,
        letterSpacingEm: Float = 0f,
        codePalette: CodeSyntaxPaletteArgb? = null,
    ): Pass1LayoutResult {
        val safeWidth = widthPx.coerceAtLeast(64)
        val basePaint = buildTextPaint(
            fontFamily = fontFamily,
            fontSizePx = fontSizePx,
            bold = bold,
            italic = italic,
            monospace = monospace,
            lang = lang,
            textColorArgb = textColorArgb,
            typefaceResolver = typefaceResolver,
            letterSpacingEm = letterSpacingEm,
        )

        val rawText = prepared.text
        val rawSpannable = buildStyledSpannable(
            text = rawText,
            spans = spans,
            fontFamily = fontFamily,
            baseBold = bold,
            baseItalic = italic,
            baseMonospace = monospace,
            linkColorArgb = linkColorArgb,
            highlights = highlights,
            typefaceResolver = typefaceResolver,
            codePalette = codePalette,
        )

        if (hyphenation && !monospace && !centered && !alignEnd && rawText.isNotEmpty()) {
            val greedyLines = breakLinesGreedily(
                text = rawText,
                spannable = rawSpannable,
                spans = spans,
                widthPx = safeWidth,
                fontFamily = fontFamily,
                fontSizePx = fontSizePx,
                baseBold = bold,
                baseItalic = italic,
                baseMonospace = monospace,
                firstLineIndentPx = firstLineIndentPx,
                lang = lang,
                textColorArgb = textColorArgb,
                basePaint = basePaint,
                typefaceResolver = typefaceResolver,
                letterSpacingEm = letterSpacingEm,
            )
            return Pass1LayoutResult(
                basePaint = basePaint,
                rawSpannable = rawSpannable,
                lines = greedyLines,
            )
        }

        val pass1Spannable = SpannableStringBuilder(rawSpannable)
        if (firstLineIndentPx > 0 && !centered && !alignEnd && pass1Spannable.isNotEmpty()) {
            pass1Spannable.setSpan(
                LeadingMarginSpan.Standard(firstLineIndentPx, 0),
                0,
                pass1Spannable.length,
                Spanned.SPAN_INCLUSIVE_EXCLUSIVE,
            )
        }

        val layoutAlignment = when {
            centered -> Layout.Alignment.ALIGN_CENTER
            alignEnd -> Layout.Alignment.ALIGN_OPPOSITE
            else -> Layout.Alignment.ALIGN_NORMAL
        }
        val layout = StaticLayout.Builder.obtain(pass1Spannable, 0, pass1Spannable.length, basePaint, safeWidth)
            .setAlignment(layoutAlignment)
            .setLineSpacing(0f, 1f)
            .setIncludePad(false)
            .setBreakStrategy(LineBreaker.BREAK_STRATEGY_SIMPLE)
            .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
            .setJustificationMode(LineBreaker.JUSTIFICATION_MODE_NONE)
            .build()

        val lineCount = layout.lineCount
        val mapped = ArrayList<Pass1LineRange>(lineCount)
        for (k in 0 until lineCount) {
            val rawStart = layout.getLineStart(k).coerceIn(0, rawText.length)
            val rawEnd = if (k == lineCount - 1) {
                rawText.length
            } else {
                layout.getLineStart(k + 1).coerceIn(rawStart, rawText.length)
            }
            var rawVisEnd = layout.getLineVisibleEnd(k).coerceIn(rawStart, rawEnd)
            while (rawVisEnd > rawStart && (rawText[rawVisEnd - 1] == ' ' || rawText[rawVisEnd - 1] == '\t' || rawText[rawVisEnd - 1] == '\n')) {
                rawVisEnd--
            }
            if (rawEnd > rawStart || (lineCount == 1 && rawText.isEmpty())) {
                mapped += Pass1LineRange(
                    startOffset = rawStart,
                    endOffset = rawEnd,
                    visibleEndOffset = rawVisEnd,
                    hasAutoHyphen = false,
                )
            }
        }

        return Pass1LayoutResult(
            basePaint = basePaint,
            rawSpannable = rawSpannable,
            lines = mapped,
        )
    }

    /**
     * Deterministic maximally-aggressive greedy line-breaker supporting bilingual RU + EN
     * hyphenation inside the same paragraph while respecting `\u00A0` (non-breaking spaces),
     * `CODE` / `FOOTNOTE_REF` exclusions, hard hyphens (`пул-реквеста`), and exact
     * `InlineSpan` typeface metrics.
     */
    private fun breakLinesGreedily(
        text: String,
        spannable: SpannableStringBuilder,
        spans: List<InlineSpan>,
        widthPx: Int,
        fontFamily: String,
        fontSizePx: Float,
        baseBold: Boolean,
        baseItalic: Boolean,
        baseMonospace: Boolean,
        firstLineIndentPx: Int,
        lang: String,
        textColorArgb: Int,
        basePaint: TextPaint,
        typefaceResolver: ((family: String, bold: Boolean, italic: Boolean) -> Typeface?)?,
        letterSpacingEm: Float = 0f,
    ): List<Pass1LineRange> {
        val len = text.length
        if (len == 0) return listOf(Pass1LineRange(0, 0, 0, hasAutoHyphen = false))

        val hasMetricSpans = spans.any {
            it.end > it.start && (
                it.type == SpanStyleType.BOLD ||
                    it.type == SpanStyleType.ITALIC ||
                    it.type == SpanStyleType.CODE ||
                    it.type == SpanStyleType.CODE_KEYWORD ||
                    it.type == SpanStyleType.CODE_COMMENT ||
                    it.type == SpanStyleType.SUBSCRIPT ||
                    it.type == SpanStyleType.SUPERSCRIPT ||
                    it.type == SpanStyleType.FOOTNOTE_REF
                )
        }
        val nonHyphenSpans = if (spans.isEmpty()) {
            emptyList()
        } else {
            spans.filter {
                it.end > it.start && (
                    it.type == SpanStyleType.CODE ||
                        it.type == SpanStyleType.FOOTNOTE_REF ||
                        it.type == SpanStyleType.SUBSCRIPT ||
                        it.type == SpanStyleType.SUPERSCRIPT
                    )
            }
        }

        fun overlapsNonHyphen(start: Int, end: Int): Boolean {
            for (i in nonHyphenSpans.indices) {
                val sp = nonHyphenSpans[i]
                if (start < sp.end && end > sp.start) return true
            }
            return false
        }

        fun measureRange(start: Int, end: Int): Float {
            if (end <= start) return 0f
            return if (!hasMetricSpans) {
                ceil(basePaint.measureText(text, start, end))
            } else {
                Layout.getDesiredWidth(spannable, start, end, basePaint)
            }
        }

        val baseStyleMask = (if (baseBold) 1 else 0) or (if (baseItalic) 2 else 0) or (if (baseMonospace) 4 else 0)
        val hyphenWidthCache = HashMap<Int, Float>(6)
        hyphenWidthCache[baseStyleMask] = ceil(basePaint.measureText("-"))

        fun hyphenWidthAt(charIdx: Int): Float {
            var mask = baseStyleMask
            if (hasMetricSpans) {
                for (k in spans.indices) {
                    val sp = spans[k]
                    if (charIdx >= sp.start && charIdx < sp.end) {
                        when (sp.type) {
                            SpanStyleType.BOLD, SpanStyleType.CODE_KEYWORD, SpanStyleType.FOOTNOTE_REF -> mask = mask or 1
                            SpanStyleType.ITALIC, SpanStyleType.CODE_COMMENT -> mask = mask or 2
                            SpanStyleType.CODE -> mask = mask or 4
                            else -> Unit
                        }
                    }
                }
            }
            return hyphenWidthCache.getOrPut(mask) {
                val p = buildTextPaint(
                    fontFamily = fontFamily,
                    fontSizePx = fontSizePx,
                    bold = (mask and 1) != 0,
                    italic = (mask and 2) != 0,
                    monospace = (mask and 4) != 0,
                    lang = lang,
                    textColorArgb = textColorArgb,
                    typefaceResolver = typefaceResolver,
                    letterSpacingEm = letterSpacingEm,
                )
                ceil(p.measureText("-"))
            }
        }

        fun isBreakableSpace(c: Char): Boolean = c == ' ' || c == '\t'

        val result = ArrayList<Pass1LineRange>(8)
        var segStart = 0

        while (segStart <= len) {
            if (segStart == len) break
            val nlIdx = text.indexOf('\n', segStart)
            val segEnd = if (nlIdx >= 0) nlIdx else len
            val hasNewlineAfter = nlIdx >= 0
            val segEndWithNl = if (hasNewlineAfter) segEnd + 1 else segEnd

            if (segStart == segEnd) {
                result += Pass1LineRange(segStart, segEndWithNl, segStart, hasAutoHyphen = false)
                segStart = segEndWithNl
                continue
            }

            // Pre-scan non-breakable clusters (separated only by ASCII space / tab, never \u00A0)
            val clusterStarts = ArrayList<Int>(16)
            val clusterEnds = ArrayList<Int>(16)
            var scan = segStart
            while (scan < segEnd) {
                while (scan < segEnd && isBreakableSpace(text[scan])) scan++
                if (scan >= segEnd) break
                val cStart = scan
                while (scan < segEnd && !isBreakableSpace(text[scan])) scan++
                clusterStarts.add(cStart)
                clusterEnds.add(scan)
            }
            val clusterCount = clusterStarts.size

            var trimmedSegEnd = segEnd
            while (trimmedSegEnd > segStart && isBreakableSpace(text[trimmedSegEnd - 1])) {
                trimmedSegEnd--
            }

            var lineStart = segStart
            var isFirstOfPara = (segStart == 0 || text[segStart - 1] == '\n')
            var cIdx = 0

            while (lineStart < segEnd) {
                val indent = if (isFirstOfPara && firstLineIndentPx > 0) firstLineIndentPx.toFloat() else 0f
                val targetW = (widthPx - indent).coerceAtLeast(16f)

                val effectiveTrimEnd = trimmedSegEnd.coerceAtLeast(lineStart)
                if (effectiveTrimEnd <= lineStart || measureRange(lineStart, effectiveTrimEnd) <= targetW) {
                    result += Pass1LineRange(
                        startOffset = lineStart,
                        endOffset = segEndWithNl,
                        visibleEndOffset = effectiveTrimEnd,
                        hasAutoHyphen = false,
                    )
                    lineStart = segEndWithNl
                    break
                }

                while (cIdx < clusterCount && clusterEnds[cIdx] <= lineStart) {
                    cIdx++
                }
                if (cIdx >= clusterCount) {
                    result += Pass1LineRange(
                        startOffset = lineStart,
                        endOffset = segEndWithNl,
                        visibleEndOffset = lineStart,
                        hasAutoHyphen = false,
                    )
                    lineStart = segEndWithNl
                    break
                }

                // Binary search for the last complete cluster that fits on this line
                var lo = cIdx
                var hi = clusterCount - 1
                var fitIdx = cIdx - 1
                while (lo <= hi) {
                    val mid = (lo + hi) ushr 1
                    if (measureRange(lineStart, clusterEnds[mid]) <= targetW) {
                        fitIdx = mid
                        lo = mid + 1
                    } else {
                        hi = mid - 1
                    }
                }

                val ovIdx = fitIdx + 1
                if (ovIdx >= clusterCount) {
                    result += Pass1LineRange(
                        startOffset = lineStart,
                        endOffset = segEndWithNl,
                        visibleEndOffset = effectiveTrimEnd,
                        hasAutoHyphen = false,
                    )
                    lineStart = segEndWithNl
                    break
                }

                // Collect all valid hyphenation / hard-hyphen candidates inside the overflowing cluster
                val ovStart = clusterStarts[ovIdx]
                val ovEnd = clusterEnds[ovIdx]
                val candPositions = ArrayList<Int>(12)
                val candNeedsHyphen = ArrayList<Boolean>(12)

                var p = ovStart
                while (p < ovEnd) {
                    if (text[p].isLetter()) {
                        val wStart = p
                        while (p < ovEnd && text[p].isLetter()) p++
                        val wEnd = p
                        if (wEnd - wStart >= 4 && !overlapsNonHyphen(wStart, wEnd)) {
                            val breaks = Hyphenator.findBreakOffsets(text.substring(wStart, wEnd), lang)
                            for (bIdx in breaks.indices) {
                                val absPos = wStart + breaks[bIdx]
                                if (absPos >= lineStart + 2 && absPos <= wEnd - 2) {
                                    candPositions.add(absPos)
                                    candNeedsHyphen.add(true)
                                }
                            }
                        }
                    } else {
                        val ch = text[p]
                        if (
                            ch == '-' &&
                            p > ovStart &&
                            p + 1 < ovEnd &&
                            text[p - 1].isLetterOrDigit() &&
                            text[p + 1].isLetterOrDigit() &&
                            !overlapsNonHyphen(p, p + 1)
                        ) {
                            val absPos = p + 1
                            if (absPos > lineStart) {
                                candPositions.add(absPos)
                                candNeedsHyphen.add(false)
                            }
                        } else if (ch == '\u00AD' && p > ovStart && p + 1 < ovEnd) {
                            val absPos = p + 1
                            if (absPos > lineStart) {
                                candPositions.add(absPos)
                                candNeedsHyphen.add(true)
                            }
                        }
                        p++
                    }
                }

                // Greedy scan: pick the RIGHTMOST (longest fitting) valid break
                var brokeWithHyphen = false
                for (i in candPositions.lastIndex downTo 0) {
                    val candPos = candPositions[i]
                    val needsHyphen = candNeedsHyphen[i]
                    val w = measureRange(lineStart, candPos) +
                        if (needsHyphen) hyphenWidthAt(candPos - 1) else 0f
                    if (w <= targetW) {
                        result += Pass1LineRange(
                            startOffset = lineStart,
                            endOffset = candPos,
                            visibleEndOffset = candPos,
                            hasAutoHyphen = needsHyphen,
                        )
                        lineStart = candPos
                        cIdx = ovIdx
                        isFirstOfPara = false
                        brokeWithHyphen = true
                        break
                    }
                }

                if (!brokeWithHyphen) {
                    if (fitIdx >= cIdx) {
                        val visEnd = clusterEnds[fitIdx]
                        var nextStart = visEnd
                        while (nextStart < segEnd && isBreakableSpace(text[nextStart])) nextStart++
                        result += Pass1LineRange(
                            startOffset = lineStart,
                            endOffset = nextStart,
                            visibleEndOffset = visEnd,
                            hasAutoHyphen = false,
                        )
                        lineStart = nextStart
                        cIdx = ovIdx
                        isFirstOfPara = false
                    } else {
                        // Single unbreakable token wider than line (long URL or CODE span): binary-search char wrap
                        var cLo = lineStart + 1
                        var cHi = ovEnd
                        var bestCharEnd = lineStart + 1
                        while (cLo <= cHi) {
                            val mid = (cLo + cHi) ushr 1
                            if (measureRange(lineStart, mid) <= targetW) {
                                bestCharEnd = mid
                                cLo = mid + 1
                            } else {
                                cHi = mid - 1
                            }
                        }
                        result += Pass1LineRange(
                            startOffset = lineStart,
                            endOffset = bestCharEnd,
                            visibleEndOffset = bestCharEnd,
                            hasAutoHyphen = false,
                        )
                        lineStart = bestCharEnd
                        isFirstOfPara = false
                    }
                }
            }

            segStart = segEndWithNl
        }

        return result
    }

    /**
     * Checks whether justifying a single rolled-back page-end line `[lineStart, lineVisibleEnd)`
     * to [targetWidthPx] would stretch its inter-word spaces beyond
     * [LineJustificationPlanner.MAX_COMFORTABLE_ROLLBACK_SPACE_EM].
     */
    fun wouldRollbackExceedComfortableSpace(
        text: String,
        spans: List<InlineSpan>,
        leadingFixedSpaceIndices: Set<Int>,
        lineStart: Int,
        lineVisibleEnd: Int,
        targetWidthPx: Float,
        fontFamily: String,
        fontSizePx: Float,
        bold: Boolean,
        italic: Boolean,
        monospace: Boolean,
        lang: String,
        typefaceResolver: ((family: String, bold: Boolean, italic: Boolean) -> Typeface?)? = null,
    ): Boolean {
        if (lineVisibleEnd <= lineStart || targetWidthPx <= 0f || fontSizePx <= 0f) return false
        val basePaint = buildTextPaint(
            fontFamily = fontFamily,
            fontSizePx = fontSizePx,
            bold = bold,
            italic = italic,
            monospace = monospace,
            lang = lang,
            textColorArgb = 0xFF000000.toInt(),
            typefaceResolver = typefaceResolver,
        )
        val overlappingMetricSpans = spans.any { sp ->
            sp.end > lineStart && sp.start < lineVisibleEnd && (
                sp.type == SpanStyleType.BOLD ||
                    sp.type == SpanStyleType.ITALIC ||
                    sp.type == SpanStyleType.CODE ||
                    sp.type == SpanStyleType.SUBSCRIPT ||
                    sp.type == SpanStyleType.SUPERSCRIPT ||
                    sp.type == SpanStyleType.FOOTNOTE_REF
                )
        }
        val naturalWidthPx = if (!overlappingMetricSpans) {
            basePaint.measureText(text, lineStart, lineVisibleEnd)
        } else {
            val lineSub = text.substring(lineStart, lineVisibleEnd)
            val lineSpans = sliceSpansForLine(spans, lineStart, lineVisibleEnd, extendLastChar = false)
            val spb = buildStyledSpannable(
                text = lineSub,
                spans = lineSpans,
                fontFamily = fontFamily,
                baseBold = bold,
                baseItalic = italic,
                baseMonospace = monospace,
                linkColorArgb = 0xFF262FAB.toInt(),
                highlights = emptyList(),
                typefaceResolver = typefaceResolver,
            )
            Layout.getDesiredWidth(spb, basePaint)
        }
        val baseSpaceWidthPx = basePaint.measureText(" ").coerceAtLeast(1f)
        val codeSpans = if (spans.isEmpty()) {
            emptyList()
        } else {
            spans.filter { it.type == SpanStyleType.CODE && it.end > it.start }
        }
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

    /**
     * Full Pass 1 + Pass 2 layout for screen rendering.
     */
    fun buildRenderedLayout(
        rawText: String,
        spans: List<InlineSpan>,
        widthPx: Int,
        fontFamily: String,
        fontSizePx: Float,
        lineHeightPx: Int,
        bold: Boolean,
        italic: Boolean,
        monospace: Boolean,
        centered: Boolean,
        justified: Boolean,
        hyphenation: Boolean,
        firstLineIndentPx: Int,
        startsParagraph: Boolean,
        justifyLastLine: Boolean,
        endsWithAutoHyphen: Boolean = false,
        lang: String,
        textColorArgb: Int,
        linkColorArgb: Int,
        highlights: List<HighlightRange> = emptyList(),
        typefaceResolver: ((family: String, bold: Boolean, italic: Boolean) -> Typeface?)? = null,
        alignEnd: Boolean = false,
        letterSpacingEm: Float = 0f,
        codePalette: CodeSyntaxPaletteArgb? = null,
    ): FolioRenderedTextLayout {
        val safeWidth = widthPx.coerceAtLeast(64)
        val safeLineH = lineHeightPx.coerceAtLeast(12)
        if (rawText.isEmpty()) {
            return FolioRenderedTextLayout(
                widthPx = safeWidth,
                heightPx = 0,
                lineHeightPx = safeLineH,
                lines = emptyList(),
                displayText = "",
            )
        }

        val prepared = ReaderTypography.prepareForLayout(
            text = rawText,
            spans = spans,
            isMonospaceBlock = monospace,
            normalizeLeadingMarkerAtStart = startsParagraph,
        )
        val text = prepared.text
        val pass1Result = computePass1Lines(
            prepared = prepared,
            spans = spans,
            widthPx = safeWidth,
            fontFamily = fontFamily,
            fontSizePx = fontSizePx,
            bold = bold,
            italic = italic,
            monospace = monospace,
            centered = centered,
            hyphenation = hyphenation,
            firstLineIndentPx = firstLineIndentPx,
            lang = lang,
            textColorArgb = textColorArgb,
            linkColorArgb = linkColorArgb,
            highlights = highlights,
            typefaceResolver = typefaceResolver,
            alignEnd = alignEnd,
            letterSpacingEm = letterSpacingEm,
            codePalette = codePalette,
        )

        val basePaint = pass1Result.basePaint
        val pass1Spannable = pass1Result.rawSpannable
        val pass1Lines = pass1Result.lines
        val baseSpaceWidthPx = basePaint.measureText(" ").coerceAtLeast(1f)
        val codeSpans = if (spans.isEmpty()) {
            emptyList()
        } else {
            spans.filter { it.type == SpanStyleType.CODE && it.end > it.start }
        }

        // Precompute paint cache per (bold, italic, mono) for exact per-space width lookup
        val stylePaintCache = HashMap<Int, TextPaint>(8)
        fun paintForStyleMask(mask: Int): TextPaint = stylePaintCache.getOrPut(mask) {
            buildTextPaint(
                fontFamily = fontFamily,
                fontSizePx = fontSizePx,
                bold = (mask and 1) != 0,
                italic = (mask and 2) != 0,
                monospace = (mask and 4) != 0,
                lang = lang,
                textColorArgb = textColorArgb,
                typefaceResolver = typefaceResolver,
                letterSpacingEm = letterSpacingEm,
            )
        }
        val baseStyleMask = (if (bold) 1 else 0) or (if (italic) 2 else 0) or (if (monospace) 4 else 0)
        stylePaintCache[baseStyleMask] = basePaint

        fun styleMaskAt(idx: Int): Int {
            var m = baseStyleMask
            for (k in spans.indices) {
                val sp = spans[k]
                if (idx >= sp.start && idx < sp.end) {
                    when (sp.type) {
                        SpanStyleType.BOLD, SpanStyleType.CODE_KEYWORD, SpanStyleType.FOOTNOTE_REF -> m = m or 1
                        SpanStyleType.ITALIC, SpanStyleType.CODE_COMMENT -> m = m or 2
                        SpanStyleType.CODE -> m = m or 4
                        else -> Unit
                    }
                }
            }
            return m
        }

        fun highlightColorAt(idx: Int): Int? {
            var color: Int? = null
            for (k in highlights.indices) {
                val h = highlights[k]
                if (idx >= h.start && idx < h.end) color = h.colorArgb
            }
            return color
        }

        val lineCount = pass1Lines.size
        val renderedLines = ArrayList<FolioRenderedLine>(lineCount)

        for (k in 0 until lineCount) {
            val lineRange = pass1Lines[k]
            val start = lineRange.startOffset
            val end = lineRange.endOffset
            val visEnd = lineRange.visibleEndOffset

            val isParaFirstLine = firstLineIndentPx > 0 && !centered && !alignEnd && (k == 0 || (start > 0 && text[start - 1] == '\n'))
            val indentXPx = if (isParaFirstLine) firstLineIndentPx.toFloat() else 0f
            val lineTargetWidth = (safeWidth - indentXPx).coerceAtLeast(16f)

            val endsWithNewline = end > start && text[end - 1] == '\n'
            val isLastLine = (k == lineCount - 1)

            val hasAutoHyphen = lineRange.hasAutoHyphen ||
                (isLastLine && endsWithAutoHyphen && visEnd > start)

            // Build 1-line Spannable covering [start, visEnd) + optional styled hyphen '-'
            val lineSubText = if (hasAutoHyphen) {
                val rawSub = text.substring(start, visEnd)
                if (rawSub.endsWith('\u00AD')) rawSub.dropLast(1) + "-" else "$rawSub-"
            } else {
                text.substring(start, visEnd)
            }
            val lineSpans = sliceSpansForLine(spans, start, visEnd, extendLastChar = hasAutoHyphen)
            val lineHighlights = sliceHighlightsForLine(highlights, start, visEnd)

            val lineSpannable = buildStyledSpannable(
                text = lineSubText,
                spans = lineSpans,
                fontFamily = fontFamily,
                baseBold = bold,
                baseItalic = italic,
                baseMonospace = monospace,
                linkColorArgb = linkColorArgb,
                highlights = lineHighlights,
                typefaceResolver = typefaceResolver,
                codePalette = codePalette,
            )

            val shouldJustifyLine = justified &&
                !centered &&
                !alignEnd &&
                !monospace &&
                !endsWithNewline &&
                lineSubText.isNotBlank() &&
                (!isLastLine || justifyLastLine)

            var activeLinePaint = basePaint

            val appliedSpaceSpans = ArrayList<Triple<Int, Int, Int?>>(12) // (relIdx, widthPx, highlightColorArgb)

            if (shouldJustifyLine) {
                val naturalLineWidth = Layout.getDesiredWidth(lineSpannable, basePaint)
                val plan = LineJustificationPlanner.planLine(
                    text = text,
                    lineStart = start,
                    lineVisibleEnd = visEnd,
                    codeSpans = codeSpans,
                    leadingFixedSpaceIndices = prepared.leadingFixedSpaceIndices,
                    naturalWidthPx = naturalLineWidth,
                    targetWidthPx = lineTargetWidth,
                    baseSpaceWidthPx = baseSpaceWidthPx,
                    fontSizePx = fontSizePx,
                    hasAutoHyphen = hasAutoHyphen,
                )

                if (!plan.isNoOp) {
                    // Cumulative error-diffusion rounding prevents N spaces rounding up by +0.5px each
                    // and pushing the final glyph 2..4px past the right margin clip!
                    var roundingCarry = 0f
                    for ((absIdx, extraPx) in plan.spaceExtraPx) {
                        val relIdx = absIdx - start
                        if (relIdx in 0 until lineSpannable.length) {
                            val localPaint = paintForStyleMask(styleMaskAt(absIdx))
                            val spaceStr = if (text[absIdx] == '\u00A0') "\u00A0" else " "
                            val origW = localPaint.measureText(spaceStr)
                            val exactTarget = origW + extraPx + roundingCarry
                            val targetSpaceW = exactTarget.roundToInt().coerceAtLeast(1)
                            roundingCarry = exactTarget - targetSpaceW
                            val hl = highlightColorAt(absIdx)
                            appliedSpaceSpans.add(Triple(relIdx, targetSpaceW, hl))
                            lineSpannable.setSpan(
                                FixedSpaceSpan(
                                    widthPx = targetSpaceW,
                                    highlightColorArgb = hl,
                                ),
                                relIdx,
                                relIdx + 1,
                                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                            )
                        }
                    }

                    if (plan.letterSpacingEm > 0f) {
                        activeLinePaint = TextPaint(basePaint).apply {
                            letterSpacing = letterSpacingEm + plan.letterSpacingEm
                        }
                    }
                }
            }

            val lineBuildWidth = if (centered || alignEnd) safeWidth else (safeWidth + 128)
            val layoutAlignment = when {
                centered -> Layout.Alignment.ALIGN_CENTER
                alignEnd -> Layout.Alignment.ALIGN_OPPOSITE
                else -> Layout.Alignment.ALIGN_NORMAL
            }
            var singleLineLayout = StaticLayout.Builder.obtain(
                lineSpannable,
                0,
                lineSpannable.length,
                activeLinePaint,
                lineBuildWidth,
            )
                .setAlignment(layoutAlignment)
                .setLineSpacing(0f, 1f)
                .setIncludePad(false)
                .setBreakStrategy(LineBreaker.BREAK_STRATEGY_SIMPLE)
                .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
                .setJustificationMode(LineBreaker.JUSTIFICATION_MODE_NONE)
                .build()

            // Safety clamp 1: if micro-tracking nudged width past lineTargetWidth, dial letterSpacing back
            if (activeLinePaint !== basePaint && singleLineLayout.lineCount > 0) {
                val drawnW = singleLineLayout.getLineRight(0) - singleLineLayout.getLineLeft(0)
                if (drawnW > lineTargetWidth) {
                    val baseWithSpacesW = Layout.getDesiredWidth(lineSpannable, basePaint)
                    val trackingGain = (drawnW - baseWithSpacesW).coerceAtLeast(1f)
                    val allowedGain = (lineTargetWidth - baseWithSpacesW).coerceAtLeast(0f)
                    val scaledEm = (activeLinePaint.letterSpacing * (allowedGain / trackingGain))
                        .coerceIn(0f, LineJustificationPlanner.MAX_MICRO_TRACKING_EM)
                    activeLinePaint = if (scaledEm > 0.0005f) {
                        TextPaint(basePaint).apply { letterSpacing = scaledEm }
                    } else {
                        basePaint
                    }
                    singleLineLayout = StaticLayout.Builder.obtain(
                        lineSpannable,
                        0,
                        lineSpannable.length,
                        activeLinePaint,
                        lineBuildWidth,
                    )
                        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                        .setLineSpacing(0f, 1f)
                        .setIncludePad(false)
                        .setBreakStrategy(LineBreaker.BREAK_STRATEGY_SIMPLE)
                        .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
                        .setJustificationMode(LineBreaker.JUSTIFICATION_MODE_NONE)
                        .build()
                }
            }

            // Safety clamp 2: if ReplacementSpan kerning/rounding still nudges final glyph past lineTargetWidth,
            // trim the exact excess pixels evenly across the applied FixedSpaceSpans so right edge never clips!
            if (appliedSpaceSpans.isNotEmpty() && singleLineLayout.lineCount > 0) {
                val drawnW = singleLineLayout.getLineRight(0) - singleLineLayout.getLineLeft(0)
                if (drawnW > lineTargetWidth) {
                    var excessPx = ceil(drawnW - lineTargetWidth).toInt()
                    val existing = lineSpannable.getSpans(0, lineSpannable.length, FixedSpaceSpan::class.java)
                    for (sp in existing) lineSpannable.removeSpan(sp)

                    val adjustedWidths = IntArray(appliedSpaceSpans.size) { appliedSpaceSpans[it].second }
                    var pass = 0
                    while (excessPx > 0 && pass < 8) {
                        var trimmedAny = false
                        for (i in adjustedWidths.indices) {
                            if (excessPx <= 0) break
                            if (adjustedWidths[i] > 2) {
                                adjustedWidths[i] -= 1
                                excessPx -= 1
                                trimmedAny = true
                            }
                        }
                        if (!trimmedAny) break
                        pass++
                    }
                    for (i in appliedSpaceSpans.indices) {
                        val (relIdx, _, hl) = appliedSpaceSpans[i]
                        lineSpannable.setSpan(
                            FixedSpaceSpan(
                                widthPx = adjustedWidths[i],
                                highlightColorArgb = hl,
                            ),
                            relIdx,
                            relIdx + 1,
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                        )
                    }
                    singleLineLayout = StaticLayout.Builder.obtain(
                        lineSpannable,
                        0,
                        lineSpannable.length,
                        activeLinePaint,
                        lineBuildWidth,
                    )
                        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                        .setLineSpacing(0f, 1f)
                        .setIncludePad(false)
                        .setBreakStrategy(LineBreaker.BREAK_STRATEGY_SIMPLE)
                        .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
                        .setJustificationMode(LineBreaker.JUSTIFICATION_MODE_NONE)
                        .build()
                }
            }

            val yTop = (k * safeLineH).toFloat()
            val drawOffsetY = ((safeLineH - singleLineLayout.height) / 2f).coerceAtLeast(0f)

            renderedLines += FolioRenderedLine(
                startOffset = start,
                endOffset = end,
                visibleEndOffset = visEnd,
                indentXPx = indentXPx,
                yTopPx = yTop,
                drawOffsetYPx = drawOffsetY,
                lineLayout = singleLineLayout,
            )
        }

        val totalHeightPx = (lineCount * safeLineH).coerceAtLeast(1)
        return FolioRenderedTextLayout(
            widthPx = safeWidth,
            heightPx = totalHeightPx,
            lineHeightPx = safeLineH,
            lines = renderedLines,
            displayText = text,
        )
    }

    private fun sliceSpansForLine(
        spans: List<InlineSpan>,
        lineStart: Int,
        lineVisEnd: Int,
        extendLastChar: Boolean,
    ): List<InlineSpan> {
        if (spans.isEmpty()) return emptyList()
        val lineLen = (lineVisEnd - lineStart).coerceAtLeast(0)
        val out = ArrayList<InlineSpan>(spans.size)
        for (i in spans.indices) {
            val sp = spans[i]
            val s = (sp.start - lineStart).coerceIn(0, lineLen)
            var e = (sp.end - lineStart).coerceIn(s, lineLen)
            if (e > s) {
                if (extendLastChar && e == lineLen && sp.type != SpanStyleType.FOOTNOTE_REF) {
                    e += 1
                }
                out += sp.copy(start = s, end = e)
            }
        }
        return out
    }

    private fun sliceHighlightsForLine(
        highlights: List<HighlightRange>,
        lineStart: Int,
        lineVisEnd: Int,
    ): List<HighlightRange> {
        if (highlights.isEmpty()) return emptyList()
        val lineLen = (lineVisEnd - lineStart).coerceAtLeast(0)
        val out = ArrayList<HighlightRange>(highlights.size)
        for (i in highlights.indices) {
            val h = highlights[i]
            val s = (h.start - lineStart).coerceIn(0, lineLen)
            val e = (h.end - lineStart).coerceIn(s, lineLen)
            if (e > s) {
                out += HighlightRange(s, e, h.colorArgb)
            }
        }
        return out
    }

    private fun buildStyledSpannable(
        text: String,
        spans: List<InlineSpan>,
        fontFamily: String,
        baseBold: Boolean,
        baseItalic: Boolean,
        baseMonospace: Boolean,
        linkColorArgb: Int,
        highlights: List<HighlightRange>,
        typefaceResolver: ((family: String, bold: Boolean, italic: Boolean) -> Typeface?)?,
        codePalette: CodeSyntaxPaletteArgb? = null,
    ): SpannableStringBuilder {
        val sb = SpannableStringBuilder(text)
        val len = text.length
        if (len == 0) return sb

        // 1. Saved quote highlights
        for (i in highlights.indices) {
            val h = highlights[i]
            val s = h.start.coerceIn(0, len)
            val e = h.end.coerceIn(s, len)
            if (e > s) {
                sb.setSpan(BackgroundColorSpan(h.colorArgb), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }

        if (spans.isEmpty()) return sb

        // 2. Non-typeface decorative/script spans + collect typeface intervals
        var hasTypefaceSpan = false
        for (i in spans.indices) {
            val sp = spans[i]
            val s = sp.start.coerceIn(0, len)
            val e = sp.end.coerceIn(s, len)
            if (e <= s) continue
            when (sp.type) {
                SpanStyleType.BOLD, SpanStyleType.ITALIC, SpanStyleType.CODE -> {
                    hasTypefaceSpan = true
                }
                SpanStyleType.CODE_KEYWORD -> {
                    hasTypefaceSpan = true
                    if (codePalette != null) {
                        sb.setSpan(ForegroundColorSpan(codePalette.keywordArgb), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                }
                SpanStyleType.CODE_STRING -> {
                    if (codePalette != null) {
                        sb.setSpan(ForegroundColorSpan(codePalette.stringArgb), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                }
                SpanStyleType.CODE_TYPE -> {
                    if (codePalette != null) {
                        sb.setSpan(ForegroundColorSpan(codePalette.typeArgb), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                }
                SpanStyleType.CODE_COMMENT -> {
                    hasTypefaceSpan = true
                    if (codePalette != null) {
                        sb.setSpan(ForegroundColorSpan(codePalette.commentArgb), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                }
                SpanStyleType.STRIKETHROUGH -> {
                    sb.setSpan(StrikethroughSpan(), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                SpanStyleType.UNDERLINE -> {
                    sb.setSpan(UnderlineSpan(), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                SpanStyleType.SUBSCRIPT -> {
                    sb.setSpan(SubscriptSpan(), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    sb.setSpan(RelativeSizeSpan(SCRIPT_RELATIVE_SIZE), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                SpanStyleType.SUPERSCRIPT -> {
                    sb.setSpan(SuperscriptSpan(), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    sb.setSpan(RelativeSizeSpan(SCRIPT_RELATIVE_SIZE), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                SpanStyleType.FOOTNOTE_REF -> {
                    hasTypefaceSpan = true
                    sb.setSpan(SuperscriptSpan(), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    sb.setSpan(RelativeSizeSpan(FOOTNOTE_RELATIVE_SIZE), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    sb.setSpan(ForegroundColorSpan(linkColorArgb), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                SpanStyleType.LINK, SpanStyleType.INTERNAL_LINK -> {
                    sb.setSpan(UnderlineSpan(), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    sb.setSpan(ForegroundColorSpan(linkColorArgb), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
        }

        // 3. Resolve overlapping BOLD / ITALIC / CODE spans to real font Typeface assets (including variable weights!)
        if (hasTypefaceSpan) {
            val baseMask = (if (baseBold) 1 else 0) or (if (baseItalic) 2 else 0) or (if (baseMonospace) 4 else 0)
            val boundaries = IntArray(spans.size * 2 + 2)
            var bCount = 0
            boundaries[bCount++] = 0
            boundaries[bCount++] = len
            for (i in spans.indices) {
                val sp = spans[i]
                if (
                    sp.type == SpanStyleType.BOLD ||
                    sp.type == SpanStyleType.ITALIC ||
                    sp.type == SpanStyleType.CODE ||
                    sp.type == SpanStyleType.CODE_KEYWORD ||
                    sp.type == SpanStyleType.CODE_COMMENT ||
                    sp.type == SpanStyleType.FOOTNOTE_REF
                ) {
                    val s = sp.start.coerceIn(0, len)
                    val e = sp.end.coerceIn(s, len)
                    if (e > s) {
                        boundaries[bCount++] = s
                        boundaries[bCount++] = e
                    }
                }
            }
            java.util.Arrays.sort(boundaries, 0, bCount)

            val tfCache = HashMap<Int, Typeface>(6)
            for (i in 0 until bCount - 1) {
                val segS = boundaries[i]
                val segE = boundaries[i + 1]
                if (segE <= segS) continue
                var mask = baseMask
                for (j in spans.indices) {
                    val sp = spans[j]
                    if (sp.start <= segS && sp.end >= segE) {
                        when (sp.type) {
                            SpanStyleType.BOLD, SpanStyleType.CODE_KEYWORD, SpanStyleType.FOOTNOTE_REF -> mask = mask or 1
                            SpanStyleType.ITALIC, SpanStyleType.CODE_COMMENT -> mask = mask or 2
                            SpanStyleType.CODE -> mask = mask or 4
                            else -> Unit
                        }
                    }
                }
                if (mask != baseMask) {
                    val tf = tfCache.getOrPut(mask) {
                        resolveTypeface(
                            fontFamily = fontFamily,
                            bold = (mask and 1) != 0,
                            italic = (mask and 2) != 0,
                            monospace = (mask and 4) != 0,
                            typefaceResolver = typefaceResolver,
                        )
                    }
                    sb.setSpan(FolioTypefaceSpan(tf), segS, segE, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
        }

        return sb
    }

    private class FolioTypefaceSpan(private val customTypeface: Typeface) : MetricAffectingSpan() {
        override fun updateDrawState(tp: TextPaint) {
            tp.typeface = customTypeface
        }

        override fun updateMeasureState(tp: TextPaint) {
            tp.typeface = customTypeface
        }
    }

    private class FixedSpaceSpan(
        private val widthPx: Int,
        private val highlightColorArgb: Int? = null,
    ) : ReplacementSpan() {
        override fun getSize(
            paint: Paint,
            text: CharSequence?,
            start: Int,
            end: Int,
            fm: Paint.FontMetricsInt?,
        ): Int = widthPx

        override fun draw(
            canvas: Canvas,
            text: CharSequence?,
            start: Int,
            end: Int,
            x: Float,
            top: Int,
            y: Int,
            bottom: Int,
            paint: Paint,
        ) {
            val bg = highlightColorArgb ?: return
            val prevColor = paint.color
            val prevStyle = paint.style
            paint.color = bg
            paint.style = Paint.Style.FILL
            canvas.drawRect(x, top.toFloat(), x + widthPx.toFloat(), bottom.toFloat(), paint)
            paint.color = prevColor
            paint.style = prevStyle
        }
    }
}

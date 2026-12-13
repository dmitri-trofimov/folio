package dev.vibecoder.folio.core.domain

import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Pair of spaces placed around an interior dash (`—` or `–`) in legacy/fallback non-canvas paths.
 */
data class DashSpacePair(
    val left: Char,
    val right: Char,
) {
    companion object {
        /** Non-breaking space left (prevents orphan dash at line start) + regular space right. */
        val NBSP_AND_SPACE = DashSpacePair(left = '\u00A0', right = ' ')

        /** Preferred Russian narrow spaces for non-justified fallback surfaces (e.g. footnotes). */
        val NARROW = DashSpacePair(left = '\u202F', right = '\u2009')

        val FALLBACK_FOUR_PER_EM = DashSpacePair(left = '\u00A0', right = '\u2005')
        val FALLBACK_THREE_PER_EM = DashSpacePair(left = '\u00A0', right = '\u2004')
    }
}

/**
 * Shared hanging-indent geometry for native [BlockNode.ListBlock] items so that
 * `ReflowPaginator` and `ReaderScreen` compute identical pixel widths.
 */
object ListHangingMetrics {
    const val LIST_OUTER_START_DP: Int = 8

    fun outerStartPx(density: Float): Int = (LIST_OUTER_START_DP * density).roundToInt()

    fun computeMarkerSlotPx(
        ordered: Boolean,
        itemCount: Int,
        baseFontPx: Float,
    ): Int {
        val emFactor = if (ordered) {
            val digits = itemCount.coerceAtLeast(1).toString().length
            0.80f + digits * 0.55f
        } else {
            0.85f
        }
        return ceil(baseFontPx * emFactor).roundToInt().coerceAtLeast(12)
    }

    fun orderedMarkerEndGapPx(baseFontPx: Float): Int =
        (baseFontPx * 0.32f).roundToInt().coerceAtLeast(4)
}

/**
 * Shared callout/blockquote geometry for [BlockNode.QuoteBlock] and in-cite [BlockNode.SubtitleBlock]
 * so `ReflowPaginator` and `ReaderScreen` compute pixel-identical widths and vertical padding.
 */
object QuoteCalloutMetrics {
    const val BAR_WIDTH_DP: Float = 1.5f
    const val CONTENT_START_DP: Float = 13f
    const val CONTENT_END_DP: Float = 0f
    const val BOX_INNER_PAD_V_DP: Float = 2f
    const val BOX_CONT_PAD_V_DP: Float = 2f
    const val FONT_SIZE_SCALE: Float = 0.96f
    const val SUBTITLE_FONT_SIZE_SCALE: Float = 0.98f

    fun horizontalInsetPx(density: Float): Int =
        (CONTENT_START_DP * density).roundToInt() + (CONTENT_END_DP * density).roundToInt()

    fun innerPadVPx(density: Float): Int = (BOX_INNER_PAD_V_DP * density).roundToInt()

    fun contPadVPx(density: Float): Int = (BOX_CONT_PAD_V_DP * density).roundToInt()
}

/**
 * Shared O'Reilly-style geometry and typography tokens for [BlockNode.CalloutBlock]
 * (`PageSliceKind.CALLOUT_KICKER` and `PageSliceKind.CALLOUT_BODY`) so `ReflowPaginator`
 * and `ReaderScreen` compute pixel-identical widths, font sizes, letter spacing, and paddings.
 */
object CalloutMetrics {
    const val BAR_WIDTH_DP: Float = 3f
    const val PAD_AFTER_BAR_START_DP: Float = 13f
    const val CONTENT_START_FROM_CARD_LEFT_DP: Float = BAR_WIDTH_DP + PAD_AFTER_BAR_START_DP
    const val CONTENT_END_DP: Float = 12f
    const val CORNER_RADIUS_DP: Float = 5f
    const val PAD_TOP_DP: Float = 8f
    const val PAD_BOTTOM_DP: Float = 9f
    const val PAD_CONT_TOP_DP: Float = 6f
    const val KICKER_BOTTOM_GAP_DP: Float = 3f
    const val OUTER_VERTICAL_AIR_DP: Float = 7f

    const val KICKER_FONT_FAMILY: String = "System Sans"
    const val KICKER_FONT_SCALE: Float = 0.75f
    const val KICKER_MIN_SP: Float = 11f
    const val KICKER_LETTER_SPACING_EM: Float = 0.07f
    const val KICKER_LINE_HEIGHT_MULT: Float = 1.25f
    const val KICKER_MAX_FB_CHARS: Int = 60

    const val BODY_FONT_SCALE: Float = 0.94f

    fun horizontalInsetPx(density: Float): Int =
        (CONTENT_START_FROM_CARD_LEFT_DP * density).roundToInt() + (CONTENT_END_DP * density).roundToInt()

    fun padTopPx(density: Float): Int = (PAD_TOP_DP * density).roundToInt()

    fun padBottomPx(density: Float): Int = (PAD_BOTTOM_DP * density).roundToInt()

    fun padContTopPx(density: Float): Int = (PAD_CONT_TOP_DP * density).roundToInt()

    fun kickerBottomGapPx(density: Float): Int = (KICKER_BOTTOM_GAP_DP * density).roundToInt()

    fun outerVerticalAirPx(density: Float): Int = (OUTER_VERTICAL_AIR_DP * density).roundToInt()

    fun kickerFontSizeSp(baseFontSizeSp: Int): Float =
        maxOf(baseFontSizeSp * KICKER_FONT_SCALE, KICKER_MIN_SP)

    /**
     * Uppercases [raw] while remapping all [InlineSpan] indices character-by-character so
     * multi-char uppercase expansions (e.g. `ß -> SS`) never shift span boundaries.
     */
    fun uppercaseKicker(raw: StyledText): StyledText {
        val src = raw.text.trim()
        if (src.isEmpty()) return StyledText("")
        val trimStart = raw.text.indexOfFirst { !it.isWhitespace() }.coerceAtLeast(0)
        val trimEnd = trimStart + src.length
        val trimmed = raw.slice(trimStart, trimEnd)
        if (trimmed.spans.isEmpty()) {
            return StyledText(trimmed.text.uppercase(Locale.ROOT))
        }
        val sb = StringBuilder(trimmed.text.length)
        val indexMap = IntArray(trimmed.text.length + 1)
        for (i in trimmed.text.indices) {
            indexMap[i] = sb.length
            sb.append(trimmed.text[i].toString().uppercase(Locale.ROOT))
        }
        indexMap[trimmed.text.length] = sb.length
        val mappedSpans = trimmed.spans.mapNotNull { sp ->
            val s = indexMap[sp.start.coerceIn(0, trimmed.text.length)]
            val e = indexMap[sp.end.coerceIn(0, trimmed.text.length)]
            if (e > s) sp.copy(start = s, end = e) else null
        }
        return StyledText(sb.toString(), mappedSpans)
    }

    /**
     * Applies the FB2 `<cite id="callout_*">` heuristic:
     * when there are >= 2 paragraphs and the first paragraph is short (<= 60 chars) without
     * a trailing period `.`, treats the first paragraph as the uppercase kicker and the rest as body.
     */
    fun splitFbParagraphsIntoKickerAndBody(paragraphs: List<StyledText>): Pair<StyledText?, List<StyledText>> {
        val nonBlank = paragraphs.filter { it.text.isNotBlank() }
        if (nonBlank.size >= 2) {
            val firstTrimmed = nonBlank.first().text.trim()
            if (firstTrimmed.length in 1..KICKER_MAX_FB_CHARS && !firstTrimmed.endsWith('.')) {
                return uppercaseKicker(nonBlank.first()) to nonBlank.drop(1)
            }
        }
        return null to nonBlank
    }
}

data class CodeSyntaxPaletteArgb(
    val keywordArgb: Int,
    val stringArgb: Int,
    val typeArgb: Int,
    val commentArgb: Int,
)

/**
 * Shared editorial code-card geometry and monospace font tokens for contiguous
 * [PageSliceKind.CODE_LINE] blocks (`0dp` left edge with `2.5dp` bar, `5dp` right-side corners)
 * so `ReflowPaginator` and `ReaderScreen` compute pixel-identical widths and paddings.
 */
object CodeBlockMetrics {
    const val MONOSPACE_FONT_FAMILY: String = "JetBrains Mono NL"
    const val BAR_WIDTH_DP: Float = 2.5f
    const val PAD_AFTER_BAR_START_DP: Float = 7.5f
    const val CONTENT_START_FROM_CARD_LEFT_DP: Float = BAR_WIDTH_DP + PAD_AFTER_BAR_START_DP
    const val CONTENT_END_DP: Float = 6.5f
    const val CORNER_RADIUS_DP: Float = 5f
    const val PAD_TOP_DP: Float = 7f
    const val PAD_BOTTOM_DP: Float = 7.5f
    const val PAD_CONT_TOP_DP: Float = 5f
    const val PAD_CONT_BOTTOM_DP: Float = 5f
    const val OUTER_VERTICAL_AIR_DP: Float = 5f
    const val FONT_SIZE_SCALE: Float = 0.72f
    const val MIN_FONT_SIZE_SCALE: Float = 0.50f
    const val TARGET_FIT_COLUMNS: Float = 48.5f
    const val MONOSPACE_ADVANCE_EM: Float = 0.60f
    const val MAX_LINE_HEIGHT_MULT: Float = 1.24f

    fun horizontalInsetPx(density: Float): Int =
        (CONTENT_START_FROM_CARD_LEFT_DP * density).roundToInt() + (CONTENT_END_DP * density).roundToInt()

    fun padTopPx(density: Float): Int = (PAD_TOP_DP * density).roundToInt()

    fun padBottomPx(density: Float): Int = (PAD_BOTTOM_DP * density).roundToInt()

    fun padContTopPx(density: Float): Int = (PAD_CONT_TOP_DP * density).roundToInt()

    fun padContBottomPx(density: Float): Int = (PAD_CONT_BOTTOM_DP * density).roundToInt()

    fun outerVerticalAirPx(density: Float): Int = (OUTER_VERTICAL_AIR_DP * density).roundToInt()

    fun resolveEffectiveFontScale(baseFontPx: Float, innerCardWidthPx: Int): Float {
        if (baseFontPx <= 1f || innerCardWidthPx <= 0) return FONT_SIZE_SCALE
        val fitFontPx = innerCardWidthPx.toFloat() / (TARGET_FIT_COLUMNS * MONOSPACE_ADVANCE_EM)
        val fitScale = fitFontPx / baseFontPx
        return minOf(FONT_SIZE_SCALE, fitScale).coerceAtLeast(MIN_FONT_SIZE_SCALE)
    }

    fun resolveEffectiveLineSpacing(baseMultiplier: Float): Float =
        minOf(baseMultiplier, MAX_LINE_HEIGHT_MULT).coerceAtLeast(1.12f)
}

/**
 * Shared O'Reilly-style geometry and typography tokens for [BlockNode.FormulaBlock]
 * (`PageSliceKind.FORMULA`) so `ReflowPaginator` and `ReaderScreen` compute pixel-identical
 * widths, font scales, non-justified line heights, and paddings.
 */
object FormulaMetrics {
    const val OUTER_START_DP: Float = 8f
    const val BAR_WIDTH_DP: Float = 2.5f
    const val PAD_AFTER_BAR_START_DP: Float = 12f
    const val CONTENT_START_FROM_COLUMN_LEFT_DP: Float = OUTER_START_DP + BAR_WIDTH_DP + PAD_AFTER_BAR_START_DP
    const val CONTENT_END_DP: Float = 0f
    const val PAD_TOP_DP: Float = 2f
    const val PAD_BOTTOM_DP: Float = 2f
    const val OUTER_VERTICAL_AIR_DP: Float = 9f

    const val FONT_SIZE_SCALE: Float = 1.04f
    const val MIN_LINE_HEIGHT_MULT: Float = 1.35f
    const val KEEP_TOGETHER_MAX_HEIGHT_RATIO: Float = 0.35f

    fun outerStartPx(density: Float): Int = (OUTER_START_DP * density).roundToInt()

    fun horizontalInsetPx(density: Float): Int =
        (CONTENT_START_FROM_COLUMN_LEFT_DP * density).roundToInt() + (CONTENT_END_DP * density).roundToInt()

    fun padTopPx(density: Float): Int = (PAD_TOP_DP * density).roundToInt()

    fun padBottomPx(density: Float): Int = (PAD_BOTTOM_DP * density).roundToInt()

    fun outerVerticalAirPx(density: Float): Int = (OUTER_VERTICAL_AIR_DP * density).roundToInt()

    fun effectiveLineSpacing(baseMultiplier: Float): Float =
        maxOf(baseMultiplier, MIN_LINE_HEIGHT_MULT)
}

/**
 * Shared classic book-typography geometry for [BlockNode.EpigraphBlock]
 * (`PageSliceKind.EPIGRAPH` and `PageSliceKind.EPIGRAPH_AUTHOR`) so `ReflowPaginator`
 * and `ReaderScreen` compute pixel-identical widths, typography scales, and spacing.
 */
object EpigraphMetrics {
    const val START_INSET_DP: Float = 48f
    const val END_INSET_DP: Float = 0f
    const val BODY_FONT_SIZE_SCALE: Float = 0.93f
    const val AUTHOR_FONT_SIZE_SCALE: Float = 0.86f
    const val AUTHOR_TEXT_ALPHA: Float = 0.72f
    const val TOP_GAP_EM: Float = 0.30f
    const val GAP_BEFORE_AUTHOR_EM: Float = 0.25f
    const val BOTTOM_GAP_EM: Float = 0.75f
    const val AUTHOR_PREFIX: String = "—\u00A0"

    fun horizontalInsetPx(density: Float): Int =
        (START_INSET_DP * density).roundToInt() + (END_INSET_DP * density).roundToInt()

    /**
     * Ensures an epigraph attribution begins with a typographic em-dash + NBSP (`"—\u00A0"`)
     * unless the trimmed start already begins with `—`, `–`, `-`, or `©`.
     * Shifts all [InlineSpan] offsets strictly by `+2` so footnote refs and links stay aligned.
     */
    fun normalizeAuthor(author: StyledText): StyledText {
        if (author.text.isBlank()) return author
        val trimmedStart = author.text.trimStart { it.isWhitespace() || it == '\u00A0' }
        val first = trimmedStart.firstOrNull() ?: return author
        if (first == '—' || first == '–' || first == '-' || first == '©') {
            return author
        }
        val shift = AUTHOR_PREFIX.length
        val shiftedSpans = if (author.spans.isEmpty()) {
            emptyList()
        } else {
            author.spans.map { sp ->
                sp.copy(start = sp.start + shift, end = sp.end + shift)
            }
        }
        return StyledText(
            text = AUTHOR_PREFIX + author.text,
            spans = shiftedSpans,
        )
    }
}

/**
 * Output of [ReaderTypography.prepareForLayout]:
 * - [text] has strictly the same UTF-16 length as the input string (`text.length == raw.length`).
 * - [leadingFixedSpaceIndices] marks the indices of spaces immediately following paragraph-start
 *   list/dialogue markers (`• `, `1. `, `— `) which must NEVER be stretched under `Justify`.
 */
data class PreparedLayoutText(
    val text: String,
    val leadingFixedSpaceIndices: Set<Int> = emptySet(),
)

/**
 * Strictly 1-to-1 UTF-16 typographic normalizer shared by both the paginator (measurement)
 * and renderer (drawing) so character offsets (`BookLocator`, `InlineSpan`, highlights, search)
 * never shift.
 */
object ReaderTypography {

    private const val EM_DASH = '\u2014'
    private const val EN_DASH = '\u2013'
    private const val NBSP = '\u00A0'

    /**
     * Prepares [text] for Pass 1 line breaking (`StaticLayout` with `JUSTIFICATION_MODE_NONE`)
     * and Pass 2 custom line justification while preserving exact UTF-16 length:
     * 1. Replaces a regular space (`U+0020`) immediately after a paragraph-leading list bullet
     *    or dialogue dash (`• `, `▪ `, `◦ `, `— `, `– `, `- `, `1. `, `12) `) with `U+00A0`
     *    and records its index in [PreparedLayoutText.leadingFixedSpaceIndices].
     * 2. Normalizes interior spaced dashes (`[\u00A0 ]— ` and `[\u00A0 ]– `) to [dashSpaces]
     *    (default: `\u00A0` left + `U+0020` right so `—`/`–` never wraps to the start of a new line,
     *    line breaking after the dash is permitted, and Pass 2 stretches both sides symmetrically).
     * 3. Never modifies monospace blocks or characters covered by [SpanStyleType.CODE] spans.
     */
    fun prepareForLayout(
        text: String,
        spans: List<InlineSpan> = emptyList(),
        isMonospaceBlock: Boolean = false,
        dashSpaces: DashSpacePair = DashSpacePair.NBSP_AND_SPACE,
        normalizeLeadingMarkerAtStart: Boolean = true,
    ): PreparedLayoutText {
        val len = text.length
        if (len < 2 || isMonospaceBlock) return PreparedLayoutText(text)

        val codeSpans = if (spans.isEmpty()) {
            emptyList()
        } else {
            spans.filter { it.type == SpanStyleType.CODE && it.end > it.start }
        }

        fun inCode(idx: Int): Boolean {
            if (codeSpans.isEmpty()) return false
            for (k in codeSpans.indices) {
                val sp = codeSpans[k]
                if (idx >= sp.start && idx < sp.end) return true
            }
            return false
        }

        var out: CharArray? = null
        var fixedIndices: MutableSet<Int>? = null

        fun setChar(idx: Int, value: Char) {
            if (text[idx] == value) return
            val buf = out ?: text.toCharArray().also { out = it }
            buf[idx] = value
        }

        fun markLeadingFixed(idx: Int) {
            val set = fixedIndices ?: HashSet<Int>(4).also { fixedIndices = it }
            set.add(idx)
        }

        var atLineStart = normalizeLeadingMarkerAtStart
        var hasContentOnLine = !normalizeLeadingMarkerAtStart
        var i = 0

        while (i < len) {
            val ch = text[i]
            if (ch == '\n') {
                atLineStart = true
                hasContentOnLine = false
                i++
                continue
            }

            if (atLineStart) {
                if (ch == ' ' || ch == NBSP || ch == '\t') {
                    i++
                    continue
                }

                // Single-character list bullet or dialogue dash at paragraph start: "• ", "▪ ", "— ", etc.
                if (isLeadingSymbolMarker(ch) && i + 1 < len && (text[i + 1] == ' ' || text[i + 1] == NBSP)) {
                    if (!inCode(i) && !inCode(i + 1)) {
                        setChar(i + 1, NBSP)
                        markLeadingFixed(i + 1)
                    }
                    atLineStart = false
                    hasContentOnLine = true
                    i += 2
                    continue
                }

                // Numbered list marker at paragraph start: "1. ", "12) ", etc. (1..3 ASCII digits)
                if (ch in '0'..'9') {
                    var dEnd = i
                    while (dEnd < len && dEnd - i < 3 && text[dEnd] in '0'..'9') {
                        dEnd++
                    }
                    if (
                        dEnd > i &&
                        dEnd + 1 < len &&
                        (text[dEnd] == '.' || text[dEnd] == ')') &&
                        (text[dEnd + 1] == ' ' || text[dEnd + 1] == NBSP)
                    ) {
                        var anyCode = false
                        for (k in i..(dEnd + 1)) {
                            if (inCode(k)) {
                                anyCode = true
                                break
                            }
                        }
                        if (!anyCode) {
                            setChar(dEnd + 1, NBSP)
                            markLeadingFixed(dEnd + 1)
                        }
                        atLineStart = false
                        hasContentOnLine = true
                        i = dEnd + 2
                        continue
                    }
                }

                atLineStart = false
                hasContentOnLine = true
                i++
                continue
            }

            // Interior em-dash or spaced en-dash: [\u00A0 ][—–]
            if (
                hasContentOnLine &&
                (ch == ' ' || ch == NBSP) &&
                i + 2 < len &&
                isSpacedDash(text[i + 1]) &&
                text[i + 2] == ' '
            ) {
                if (!inCode(i) && !inCode(i + 1) && !inCode(i + 2)) {
                    setChar(i, dashSpaces.left)
                    setChar(i + 2, dashSpaces.right)
                }
                i += 3
                continue
            }

            i++
        }

        val finalStr = out?.let { String(it) } ?: text
        return PreparedLayoutText(
            text = finalStr,
            leadingFixedSpaceIndices = fixedIndices ?: emptySet(),
        )
    }

    /**
     * Convenience wrapper returning only the normalized display string (used by footnotes and tests).
     */
    fun normalizeForDisplay(
        text: String,
        spans: List<InlineSpan> = emptyList(),
        isMonospaceBlock: Boolean = false,
        dashSpaces: DashSpacePair = DashSpacePair.NBSP_AND_SPACE,
        normalizeLeadingMarkerAtStart: Boolean = true,
    ): String = prepareForLayout(
        text = text,
        spans = spans,
        isMonospaceBlock = isMonospaceBlock,
        dashSpaces = dashSpaces,
        normalizeLeadingMarkerAtStart = normalizeLeadingMarkerAtStart,
    ).text

    /**
     * Converts typographic spaces (`U+00A0`, `U+202F`, `U+2009`, `U+2005`, `U+2004`) back to
     * ordinary ASCII space (`U+0020`), strictly 1-to-1 in UTF-16 length.
     */
    fun normalizeSpacesToAscii(text: String): String {
        var out: CharArray? = null
        for (i in text.indices) {
            val ch = text[i]
            if (ch == NBSP || ch == '\u202F' || ch == '\u2009' || ch == '\u2005' || ch == '\u2004') {
                val buf = out ?: text.toCharArray().also { out = it }
                buf[i] = ' '
            }
        }
        return out?.let { String(it) } ?: text
    }

    internal fun isSpacedDash(ch: Char): Boolean = ch == EM_DASH || ch == EN_DASH

    private fun isLeadingSymbolMarker(ch: Char): Boolean = when (ch) {
        '•', '▪', '◦', '‣', '⁃', EM_DASH, EN_DASH, '-' -> true
        else -> false
    }
}

/**
 * Per-line justification instructions computed by [LineJustificationPlanner]:
 * - [spaceExtraPx]: map from character index in the slice text to extra integer pixels added
 *   to that space (guarantees `spaceExtraPx[left] == spaceExtraPx[right]` for every interior dash).
 * - [letterSpacingEm]: optional subtle micro-tracking (`0f..0.04f` em) applied only when spaces
 *   hit their cap (prevents rivers on loose lines and flushes 2-word dash-only lines cleanly).
 */
data class LineJustificationPlan(
    val spaceExtraPx: Map<Int, Int> = emptyMap(),
    val letterSpacingEm: Float = 0f,
) {
    val isNoOp: Boolean get() = spaceExtraPx.isEmpty() && letterSpacingEm == 0f

    companion object {
        val NONE = LineJustificationPlan()
    }
}

/**
 * Pure-Kotlin line-level justification planner matching LitRes's even word-space rhythm while
 * strictly enforcing Russian typography invariants:
 * - Both spaces around an interior dash (`\u00A0— `, `\u00A0– `) stretch with weight `1.0`
 *   and receive the exact same integer pixel width (`left == right`).
 * - A line-ending dash (`слово\u00A0—`) keeps its left space synchronized with the line's
 *   word spacing while remaining glued to its preceding word at the right margin.
 * - Leading spaces after paragraph markers (`• `, `1. `, `— `) and spaces inside `<code>`
 *   never stretch.
 * - Space stretching is capped (`0.85em` normal lines, `0.55em` dash-only 2-word lines) with a
 *   gentle micro-tracking safety valve (`<= 0.04em`) so 2-word lines reach the right margin
 *   without rivers or canyons.
 */
object LineJustificationPlanner {

    const val MAX_WORD_SPACE_EM: Float = 0.85f
    const val MAX_SOLO_DASH_SPACE_EM: Float = 0.55f
    const val MAX_MICRO_TRACKING_EM: Float = 0.04f

    /**
     * Upper bound on justified inter-word space width (in `em`, where a normal proportional space
     * is ~0.25–0.30em) when deciding whether rolling a hyphenated word off the bottom of a page
     * is visually acceptable (~2.5× a normal space). Above this threshold, rolling back produces
     * visibly loose "gappy" spacing, so we keep the cross-page hyphen break instead.
     */
    const val MAX_COMFORTABLE_ROLLBACK_SPACE_EM: Float = 0.70f

    private data class StretchableSlotCounts(
        val regularSlots: Int,
        val dashPairs: Int,
    ) {
        val totalSlots: Int get() = regularSlots + dashPairs * 2
    }

    /**
     * Estimates the resulting justified inter-word space width (in `em`, `spaceWidthPx / fontSizePx`)
     * for a single line `[lineStart, lineVisibleEnd)`. Returns [Float.POSITIVE_INFINITY] when the
     * line has no stretchable spaces yet leaves substantial empty slack (`> 0.5em`).
     */
    fun estimateJustifiedSpaceEm(
        text: String,
        lineStart: Int,
        lineVisibleEnd: Int,
        codeSpans: List<InlineSpan>,
        leadingFixedSpaceIndices: Set<Int>,
        naturalWidthPx: Float,
        targetWidthPx: Float,
        baseSpaceWidthPx: Float,
        fontSizePx: Float,
    ): Float {
        if (fontSizePx <= 0f || lineVisibleEnd <= lineStart) return 0f
        val slack = (targetWidthPx - naturalWidthPx).coerceAtLeast(0f)
        val counts = countStretchableSlots(
            text = text,
            lineStart = lineStart,
            lineVisibleEnd = lineVisibleEnd,
            codeSpans = codeSpans,
            leadingFixedSpaceIndices = leadingFixedSpaceIndices,
        )
        if (counts.totalSlots == 0) {
            return if (slack > fontSizePx * 0.50f) Float.POSITIVE_INFINITY else 0f
        }
        val resultingSpacePx = baseSpaceWidthPx + (slack / counts.totalSlots.toFloat())
        return resultingSpacePx / fontSizePx
    }

    /**
     * Returns `true` when rolling a hyphenated word off the bottom of a justified page would
     * stretch the remaining spaces beyond the comfortable typographic threshold
     * ([MAX_COMFORTABLE_ROLLBACK_SPACE_EM], or [MAX_SOLO_DASH_SPACE_EM] on dash-only 2-word lines).
     */
    fun exceedsComfortableRollbackThreshold(
        text: String,
        lineStart: Int,
        lineVisibleEnd: Int,
        codeSpans: List<InlineSpan>,
        leadingFixedSpaceIndices: Set<Int>,
        naturalWidthPx: Float,
        targetWidthPx: Float,
        baseSpaceWidthPx: Float,
        fontSizePx: Float,
    ): Boolean {
        if (fontSizePx <= 0f || lineVisibleEnd <= lineStart) return false
        val slack = (targetWidthPx - naturalWidthPx).coerceAtLeast(0f)
        val counts = countStretchableSlots(
            text = text,
            lineStart = lineStart,
            lineVisibleEnd = lineVisibleEnd,
            codeSpans = codeSpans,
            leadingFixedSpaceIndices = leadingFixedSpaceIndices,
        )
        if (counts.totalSlots == 0) {
            return slack > fontSizePx * 0.50f
        }
        val thresholdEm = if (counts.regularSlots == 0 && counts.dashPairs > 0) {
            MAX_SOLO_DASH_SPACE_EM
        } else {
            MAX_COMFORTABLE_ROLLBACK_SPACE_EM
        }
        val resultingSpaceEm = (baseSpaceWidthPx + slack / counts.totalSlots.toFloat()) / fontSizePx
        return resultingSpaceEm > thresholdEm
    }

    private fun countStretchableSlots(
        text: String,
        lineStart: Int,
        lineVisibleEnd: Int,
        codeSpans: List<InlineSpan>,
        leadingFixedSpaceIndices: Set<Int>,
    ): StretchableSlotCounts {
        fun inCode(idx: Int): Boolean {
            for (k in codeSpans.indices) {
                val sp = codeSpans[k]
                if (idx >= sp.start && idx < sp.end) return true
            }
            return false
        }

        var regularCount = 0
        var dashPairCount = 0
        var i = lineStart
        while (i < lineVisibleEnd) {
            if (i in leadingFixedSpaceIndices || inCode(i)) {
                i++
                continue
            }
            val ch = text[i]
            if (ch == '\u00A0') {
                if (
                    i + 2 < lineVisibleEnd &&
                    ReaderTypography.isSpacedDash(text[i + 1]) &&
                    text[i + 2] == ' ' &&
                    !inCode(i + 1) &&
                    !inCode(i + 2) &&
                    (i + 2) !in leadingFixedSpaceIndices
                ) {
                    dashPairCount++
                    i += 3
                    continue
                }
                if (
                    i + 1 == lineVisibleEnd - 1 &&
                    ReaderTypography.isSpacedDash(text[i + 1]) &&
                    !inCode(i + 1)
                ) {
                    regularCount++
                    i += 2
                    continue
                }
            } else if (ch == ' ') {
                regularCount++
            }
            i++
        }
        return StretchableSlotCounts(regularSlots = regularCount, dashPairs = dashPairCount)
    }

    fun planLine(
        text: String,
        lineStart: Int,
        lineVisibleEnd: Int,
        codeSpans: List<InlineSpan>,
        leadingFixedSpaceIndices: Set<Int>,
        naturalWidthPx: Float,
        targetWidthPx: Float,
        baseSpaceWidthPx: Float,
        fontSizePx: Float,
        hasAutoHyphen: Boolean = false,
    ): LineJustificationPlan {
        val slack = targetWidthPx - naturalWidthPx
        if (slack <= 0.75f || lineVisibleEnd <= lineStart || fontSizePx <= 0f) {
            return LineJustificationPlan.NONE
        }

        fun inCode(idx: Int): Boolean {
            for (k in codeSpans.indices) {
                val sp = codeSpans[k]
                if (idx >= sp.start && idx < sp.end) return true
            }
            return false
        }

        val regularSlots = ArrayList<Int>(12)
        val dashPairs = ArrayList<Pair<Int, Int>>(2)

        var i = lineStart
        while (i < lineVisibleEnd) {
            if (i in leadingFixedSpaceIndices || inCode(i)) {
                i++
                continue
            }
            val ch = text[i]
            if (ch == '\u00A0') {
                // Interior dash pair: \u00A0 + [—|–] + ' '
                if (
                    i + 2 < lineVisibleEnd &&
                    ReaderTypography.isSpacedDash(text[i + 1]) &&
                    text[i + 2] == ' ' &&
                    !inCode(i + 1) &&
                    !inCode(i + 2) &&
                    (i + 2) !in leadingFixedSpaceIndices
                ) {
                    dashPairs += (i to (i + 2))
                    i += 3
                    continue
                }
                // Line-ending dash: \u00A0 + [—|–] at the very end of the visible line
                if (
                    i + 1 == lineVisibleEnd - 1 &&
                    ReaderTypography.isSpacedDash(text[i + 1]) &&
                    !inCode(i + 1)
                ) {
                    regularSlots += i
                    i += 2
                    continue
                }
            } else if (ch == ' ') {
                regularSlots += i
            }
            i++
        }

        val totalSlots = regularSlots.size + dashPairs.size * 2
        val visibleCharCount = (lineVisibleEnd - lineStart) + (if (hasAutoHyphen) 1 else 0)

        val extras = if (totalSlots > 0) LinkedHashMap<Int, Int>(totalSlots * 2) else null

        fun allocateSpaceBudget(budgetPx: Int): Int {
            if (totalSlots <= 0 || extras == null || budgetPx <= 0) return 0
            val baseExtra = budgetPx / totalSlots
            var rem = budgetPx - baseExtra * totalSlots
            var allocated = 0

            val pairExtra = if (regularSlots.isEmpty() && dashPairs.isNotEmpty() && rem >= dashPairs.size * 2) {
                val bump = rem / (dashPairs.size * 2)
                rem -= bump * dashPairs.size * 2
                baseExtra + bump
            } else {
                baseExtra
            }

            for ((leftIdx, rightIdx) in dashPairs) {
                var extra = pairExtra
                if (regularSlots.isEmpty() && rem >= 2) {
                    extra += 1
                    rem -= 2
                }
                if (extra > 0) {
                    extras[leftIdx] = extra
                    extras[rightIdx] = extra
                    allocated += extra * 2
                }
            }

            if (regularSlots.isNotEmpty()) {
                val nReg = regularSlots.size
                for (rIdx in 0 until nReg) {
                    val addRem = if (rem > 0) {
                        val stepHit = ((rIdx + 1) * rem) / nReg - (rIdx * rem) / nReg
                        stepHit.coerceAtMost(1)
                    } else {
                        0
                    }
                    val extra = baseExtra + addRem
                    if (extra > 0) {
                        extras[regularSlots[rIdx]] = extra
                        allocated += extra
                    }
                }
            }
            return allocated
        }

        var letterSpacingEm = 0f

        if (totalSlots > 0) {
            val softCapEm = if (regularSlots.isNotEmpty()) MAX_WORD_SPACE_EM else MAX_SOLO_DASH_SPACE_EM
            val softMaxExtraPerSlot = (softCapEm * fontSizePx - baseSpaceWidthPx).coerceAtLeast(2f)
            val softSpaceBudget = softMaxExtraPerSlot * totalSlots

            if (slack <= softSpaceBudget) {
                // Normal case: fits cleanly within comfortable word-space budget -> zero micro-tracking!
                allocateSpaceBudget(slack.roundToInt())
            } else {
                // Loose line (e.g. 2 long words): use soft space budget + gentle micro-tracking,
                // then flush any residual slack into spaces so justified lines ALWAYS hit the right margin.
                val gaps = (visibleCharCount - 1).coerceAtLeast(1)
                val maxTrackingPx = if (visibleCharCount >= 4) MAX_MICRO_TRACKING_EM * fontSizePx * gaps else 0f
                val excessAfterSoft = slack - softSpaceBudget
                val trackingPx = excessAfterSoft.coerceAtMost(maxTrackingPx)
                if (trackingPx > 1.5f && visibleCharCount >= 4) {
                    letterSpacingEm = (trackingPx / (fontSizePx * gaps)).coerceIn(0f, MAX_MICRO_TRACKING_EM)
                }
                val finalSpaceBudget = (slack - if (letterSpacingEm > 0f) letterSpacingEm * fontSizePx * gaps else 0f)
                    .roundToInt()
                    .coerceAtLeast(0)
                allocateSpaceBudget(finalSpaceBudget)
            }
        } else if (visibleCharCount >= 4) {
            // Single-token line (no stretchable spaces): only engage subtle micro-tracking if it reaches right margin
            val gaps = (visibleCharCount - 1).coerceAtLeast(1)
            val maxTrackingPx = MAX_MICRO_TRACKING_EM * fontSizePx * gaps
            if (slack <= maxTrackingPx * 1.15f) {
                letterSpacingEm = (slack / (fontSizePx * gaps)).coerceIn(0f, MAX_MICRO_TRACKING_EM)
            }
        }

        return if ((extras == null || extras.isEmpty()) && letterSpacingEm == 0f) {
            LineJustificationPlan.NONE
        } else {
            LineJustificationPlan(
                spaceExtraPx = extras ?: emptyMap(),
                letterSpacingEm = letterSpacingEm,
            )
        }
    }
}

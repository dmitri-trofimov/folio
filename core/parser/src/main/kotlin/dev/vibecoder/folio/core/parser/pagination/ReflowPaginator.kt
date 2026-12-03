package dev.vibecoder.folio.core.parser.pagination

import android.graphics.Typeface
import android.graphics.text.LineBreaker
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import dev.vibecoder.folio.core.domain.BlockNode
import dev.vibecoder.folio.core.domain.BookDocument
import dev.vibecoder.folio.core.domain.BookLocator
import dev.vibecoder.folio.core.domain.InlineSpan
import dev.vibecoder.folio.core.domain.PageElementSlice
import dev.vibecoder.folio.core.domain.PageSliceKind
import dev.vibecoder.folio.core.domain.PaginatedBook
import dev.vibecoder.folio.core.domain.PaginationConfig
import dev.vibecoder.folio.core.domain.ReflowPage
import dev.vibecoder.folio.core.domain.StyledText
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToInt

data class MeasuredLine(
    val startOffset: Int,
    val endOffset: Int,
    val heightPx: Int,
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
    ): List<MeasuredLine>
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

            for (idx in windowEnd downTo (cursor + 1)) {
                val ch = text[idx - 1]
                if (ch == ' ' || ch == '\t' || ch == '-') {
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
                    }
                }
            }

            if (breakAt <= cursor) {
                breakAt = windowEnd.coerceAtMost(text.length)
            }

            while (breakAt < text.length && text[breakAt] == ' ') {
                breakAt++
            }

            lines += MeasuredLine(cursor, breakAt, lineHeightPx)
            cursor = breakAt
            isFirstLineOfPara = false
        }

        return lines
    }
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
            val paint = obtainPaint(fontSizePx, bold, italic, monospace, lang)
            val avail = androidLayoutAvailable ?: (paint.measureText("M") > 0f).also { androidLayoutAvailable = it }
            if (!avail) {
                return ProportionalLineMeasurer.measureTextLines(
                    text, widthPx, fontSizePx, lineSpacingMultiplier, bold, italic, monospace, centered, justified, hyphenation, firstLineIndentPx, lang, explicitLineHeightPx,
                )
            }

            val safeWidth = widthPx.coerceAtLeast(64)
            val spannable = if (firstLineIndentPx > 0) {
                android.text.SpannableString(text).apply {
                    setSpan(
                        android.text.style.LeadingMarginSpan.Standard(firstLineIndentPx, 0),
                        0,
                        length,
                        android.text.Spanned.SPAN_INCLUSIVE_EXCLUSIVE,
                    )
                }
            } else {
                text
            }

            val alignment = if (centered) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL
            val layout = StaticLayout.Builder.obtain(spannable, 0, spannable.length, paint, safeWidth)
                .setAlignment(alignment)
                .setLineSpacing(0f, 1f)
                .setIncludePad(false)
                .setBreakStrategy(
                    if (monospace || centered) LineBreaker.BREAK_STRATEGY_SIMPLE else LineBreaker.BREAK_STRATEGY_HIGH_QUALITY,
                )
                .setHyphenationFrequency(
                    if (hyphenation && !monospace && !centered) {
                        Layout.HYPHENATION_FREQUENCY_NORMAL
                    } else {
                        Layout.HYPHENATION_FREQUENCY_NONE
                    },
                )
                .setJustificationMode(
                    if (justified && !centered && !monospace) {
                        LineBreaker.JUSTIFICATION_MODE_INTER_WORD
                    } else {
                        LineBreaker.JUSTIFICATION_MODE_NONE
                    },
                )
                .build()

            val count = layout.lineCount
            if (count <= 0) {
                return ProportionalLineMeasurer.measureTextLines(
                    text, widthPx, fontSizePx, lineSpacingMultiplier, bold, italic, monospace, centered, justified, hyphenation, firstLineIndentPx, lang, explicitLineHeightPx,
                )
            }

            // Compose Text renders fixed lineHeight = spToPx(fontSizeSp * lineSpacingMultiplier) (includeFontPadding = false).
            // Using StaticLayout's natural lineSpacing=1f strictly for line break offsets plus Compose's exact nonlinear
            // sp->px lineHeight matches rendered Android 14+ Compose line height to the pixel!
            val measured = ArrayList<MeasuredLine>(count)
            for (line in 0 until count) {
                val start = layout.getLineStart(line)
                val end = if (line == count - 1) text.length else layout.getLineStart(line + 1)
                if (end > start) {
                    measured += MeasuredLine(start, end, composeLineH)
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
}

class ReflowPaginator(
    private val spToPx: ((Float) -> Float)? = null,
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
        val citeSideInsetPx = (18f * density).roundToInt()
        val epigraphLeftInsetPx = (28f * density).roundToInt()
        val epigraphAuthorLeftInsetPx = (48f * density).roundToInt()
        val codeLeftInsetPx = (8f * density).roundToInt()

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
                    val imgH = (columnHeightPx * 0.44f).roundToInt().coerceIn(80, columnHeightPx)
                    if (yCursor > 0 && yCursor + imgH > columnHeightPx) {
                        advanceColumnOrPage()
                    }
                    currentSlices += PageElementSlice(
                        bodyIndex = 0,
                        blockIndex = blockIdx,
                        startOffset = 0,
                        endOffset = captionText.length,
                        text = captionText,
                        kind = PageSliceKind.IMAGE,
                        columnIndex = currentCol,
                        yTopPx = yCursor,
                        heightPx = imgH,
                        bottomGapPx = proseGapPx,
                        imageId = block.imageId,
                        imageCaption = block.caption,
                    )
                    yCursor += imgH + proseGapPx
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

                    if (bodyStyled.text.isNotEmpty()) {
                        val epigraphSp = config.fontSizeSp * 0.96f
                        emitStyledSlices(
                            blockIdx = blockIdx,
                            baseOffsetInBlock = 0,
                            fullStyled = bodyStyled,
                            kind = PageSliceKind.EPIGRAPH,
                            widthPx = (columnWidthPx - epigraphLeftInsetPx).coerceAtLeast(80),
                            fontSizePx = resolveSpPx(epigraphSp),
                            fontSizeSp = epigraphSp,
                            explicitLineHeightPx = ceil(resolveSpPx(epigraphSp * config.lineSpacingMultiplier)).roundToInt(),
                            bold = false,
                            italic = false,
                            monospace = false,
                            centered = false,
                            justified = config.justified,
                            hyphenation = config.hyphenation,
                            firstLineIndentPx = bulletFirstLineIndentPx,
                            firstLineIndentSp = config.fontSizeSp * 0.65f,
                            topGapFirstSlicePx = if (yCursor > 0) (baseFontPx * 0.25f).roundToInt() else 0,
                            bottomGapLastSlicePx = if (authorStyled != null) (baseFontPx * 0.20f).roundToInt() else (baseFontPx * 0.65f).roundToInt(),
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
                        val authorSp = config.fontSizeSp * 0.94f
                        emitStyledSlices(
                            blockIdx = blockIdx,
                            baseOffsetInBlock = baseOff,
                            fullStyled = authorRaw,
                            kind = PageSliceKind.EPIGRAPH_AUTHOR,
                            widthPx = (columnWidthPx - epigraphAuthorLeftInsetPx).coerceAtLeast(80),
                            fontSizePx = resolveSpPx(authorSp),
                            fontSizeSp = authorSp,
                            explicitLineHeightPx = ceil(resolveSpPx(authorSp * config.lineSpacingMultiplier)).roundToInt(),
                            bold = false,
                            italic = false,
                            monospace = false,
                            centered = false,
                            justified = false,
                            hyphenation = config.hyphenation,
                            firstLineIndentPx = 0,
                            firstLineIndentSp = 0f,
                            topGapFirstSlicePx = 0,
                            bottomGapLastSlicePx = (baseFontPx * 0.70f).roundToInt(),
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

                else -> {
                    if (block is BlockNode.SectionTitleBlock && block.pageBreakBefore && currentSlices.isNotEmpty()) {
                        advanceFullPage()
                    }

                    val spec = describeTextualBlock(
                        block = block,
                        baseFontPx = baseFontPx,
                        firstLineIndentPx = firstLineIndentPx,
                        bulletIndentPx = bulletFirstLineIndentPx,
                        citeSideInsetPx = citeSideInsetPx,
                        codeLeftInsetPx = codeLeftInsetPx,
                        proseGapPx = proseGapPx,
                        codeGapPx = codeGapPx,
                        columnHeightPx = columnHeightPx,
                        atTopOfPage = yCursor == 0,
                    )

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
                            depth = spec.depth,
                            isBulletItem = spec.isBulletItem,
                            inCite = spec.inCite,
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
        justified: Boolean,
        hyphenation: Boolean,
        firstLineIndentPx: Int,
        firstLineIndentSp: Float,
        topGapFirstSlicePx: Int,
        bottomGapLastSlicePx: Int,
        depth: Int = 0,
        isBulletItem: Boolean = false,
        inCite: Boolean = false,
        config: PaginationConfig,
        measurer: BlockLineMeasurer,
        columnHeightPx: Int,
        getCursor: () -> Pair<Int, Int>,
        setCursor: (Int) -> Unit,
        advance: () -> Unit,
        appendSlice: (PageElementSlice) -> Unit,
    ) {
        val measureTarget = if (kind == PageSliceKind.EPIGRAPH_AUTHOR && fullStyled.text.startsWith('\n')) {
            fullStyled.text.substring(1)
        } else {
            fullStyled.text
        }
        val leadingShift = fullStyled.text.length - measureTarget.length

        val rawLines = measurer.measureTextLines(
            text = measureTarget,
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
        )

        val lines = if (leadingShift > 0 && rawLines.isNotEmpty()) {
            rawLines.mapIndexed { idx, ln ->
                MeasuredLine(
                    startOffset = if (idx == 0) 0 else ln.startOffset + leadingShift,
                    endOffset = ln.endOffset + leadingShift,
                    heightPx = ln.heightPx,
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

            if (yCur > 0 && yCur + effectiveTopGap + firstLine.heightPx > columnHeightPx) {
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

            val sliceStartLine = lineIdx
            var sliceHeight = 0
            while (lineIdx < currentLines.size) {
                val ln = currentLines[lineIdx]
                if (sliceHeight > 0 && yCur + topGapOnThisPage + sliceHeight + ln.heightPx > columnHeightPx) {
                    break
                }
                sliceHeight += ln.heightPx
                lineIdx++
                if (yCur + topGapOnThisPage + sliceHeight >= columnHeightPx) break
            }

            val isLastSliceOfBlock = lineIdx >= currentLines.size
            val localStart = currentLines[sliceStartLine].startOffset
            var localEnd = currentLines[lineIdx - 1].endOffset
            var rolledBackMidWord = false

            fun rollBackMidWord(candidateEnd: Int): Pair<Int, Boolean> {
                if (candidateEnd > localStart && candidateEnd < fullStyled.text.length) {
                    val prevCh = fullStyled.text[candidateEnd - 1]
                    val nextCh = fullStyled.text[candidateEnd]
                    if (prevCh.isLetter() && nextCh.isLetter()) {
                        var wordStart = candidateEnd - 1
                        while (wordStart > localStart && fullStyled.text[wordStart - 1].isLetter()) {
                            wordStart--
                        }
                        while (wordStart > localStart && fullStyled.text[wordStart - 1] in "«\"([„“'") {
                            wordStart--
                        }
                        val hasPrefixContent = wordStart > localStart &&
                            fullStyled.text.substring(localStart, wordStart).any { !it.isWhitespace() }
                        if (hasPrefixContent) {
                            return wordStart to true
                        }
                    }
                }
                return candidateEnd to false
            }

            // Avoid splitting a word mid-syllable across a page turn (prevents naked hyphen-less half-words at page end)
            if (!isLastSliceOfBlock) {
                val (adjustedEnd, didRollBack) = rollBackMidWord(localEnd)
                localEnd = adjustedEnd
                rolledBackMidWord = didRollBack
            }

            // Verify the actual standalone slice fits the remaining column height!
            // Guards against Knuth-Plass (LineBreak.Paragraph) re-balancing a truncated slice into +1 extra line
            // when rendered standalone on screen (including when its final line is justified for continuation).
            if (!isLastSliceOfBlock && lineIdx - sliceStartLine > 1) {
                val maxSliceHeight = (columnHeightPx - yCur - topGapOnThisPage).coerceAtLeast(1)
                while (lineIdx > sliceStartLine) {
                    val candidateText = fullStyled.text.substring(localStart, localEnd)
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
                    )
                    val verifiedHeight = verifiedLines.sumOf { it.heightPx }
                    if (verifiedHeight <= maxSliceHeight) {
                        sliceHeight = verifiedHeight
                        break
                    }
                    if (lineIdx - sliceStartLine == 1) {
                        sliceHeight = verifiedHeight.coerceAtMost(maxSliceHeight)
                        break
                    }
                    lineIdx--
                    val (adjustedEnd, _) = rollBackMidWord(currentLines[lineIdx - 1].endOffset)
                    localEnd = adjustedEnd
                    rolledBackMidWord = true
                }
            }

            val bottomGap = if (isLastSliceOfBlock) bottomGapLastSlicePx else 0
            val subStyled = fullStyled.slice(localStart, localEnd)
            val continuesOnNextPage = !isLastSliceOfBlock &&
                subStyled.text.isNotBlank() &&
                !subStyled.text.trimEnd(' ', '\t').endsWith('\n')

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
                    columnIndex = col,
                    yTopPx = yCur + topGapOnThisPage,
                    heightPx = sliceHeight,
                    topGapPx = topGapOnThisPage,
                    bottomGapPx = bottomGap,
                ),
            )

            isFirstSliceOfBlock = false
            setCursor(yCur + topGapOnThisPage + sliceHeight + bottomGap)
            if (!isLastSliceOfBlock) {
                advance()
                if (rolledBackMidWord) {
                    val remainingText = fullStyled.text.substring(localEnd)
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
                    )
                    currentLines = remeasured.map { ln ->
                        MeasuredLine(
                            startOffset = ln.startOffset + localEnd,
                            endOffset = ln.endOffset + localEnd,
                            heightPx = ln.heightPx,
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
        citeSideInsetPx: Int,
        codeLeftInsetPx: Int,
        proseGapPx: Int,
        codeGapPx: Int,
        columnHeightPx: Int,
        atTopOfPage: Boolean,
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
            fontSizeScale = 1.02f,
            bold = true,
            italic = false,
            centered = true,
            firstLineIndentPx = 0,
            allowJustify = false,
            allowHyphenation = false,
            extraHorizontalInsetPx = if (block.inCite) citeSideInsetPx * 2 else 0,
            topGapPx = (baseFontPx * 0.55f).roundToInt(),
            bottomGapPx = (baseFontPx * 0.45f).roundToInt(),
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
            fontSizeScale = 1.0f,
            bold = false,
            italic = false,
            centered = false,
            firstLineIndentPx = bulletIndentPx,
            allowJustify = true,
            allowHyphenation = true,
            extraHorizontalInsetPx = citeSideInsetPx * 2,
            topGapPx = (baseFontPx * 0.20f).roundToInt(),
            bottomGapPx = (baseFontPx * 0.55f).roundToInt(),
            inCite = true,
        )

        is BlockNode.ListBlock -> TextBlockSpec(
            styledText = flattenListItems(block.ordered, block.items),
            kind = PageSliceKind.LIST,
            fontSizeScale = 1.0f,
            bold = false,
            italic = false,
            centered = false,
            firstLineIndentPx = 0,
            allowJustify = true,
            allowHyphenation = true,
            extraHorizontalInsetPx = bulletIndentPx,
            topGapPx = (baseFontPx * 0.15f).roundToInt(),
            bottomGapPx = proseGapPx,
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

    private fun flattenListItems(ordered: Boolean, items: List<StyledText>): StyledText {
        val sb = StringBuilder()
        val spans = mutableListOf<InlineSpan>()
        items.forEachIndexed { index, item ->
            if (index > 0) sb.append('\n')
            val prefix = if (ordered) "${index + 1}. " else "• "
            sb.append(prefix)
            val offset = sb.length
            sb.append(item.text)
            item.spans.forEach { spans += it.copy(start = it.start + offset, end = it.end + offset) }
        }
        return StyledText(sb.toString(), spans)
    }
}

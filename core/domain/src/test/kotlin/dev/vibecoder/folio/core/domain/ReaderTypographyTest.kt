package dev.vibecoder.folio.core.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ReaderTypographyTest {

    @Test
    fun `prepareForLayout locks left side of interior em-dash and spaced en-dash while preserving 1-to-1 UTF-16 length`() {
        val plainEm = "слово — слово"
        val nbspEm = "слово\u00A0— слово"
        val spacedEn = "тест – зелёная реализация"
        val rangeEn = "блок на 5–20 строк"

        assertThat(ReaderTypography.normalizeForDisplay(plainEm)).isEqualTo("слово\u00A0— слово")
        assertThat(ReaderTypography.normalizeForDisplay(nbspEm)).isEqualTo("слово\u00A0— слово")
        assertThat(ReaderTypography.normalizeForDisplay(spacedEn)).isEqualTo("тест\u00A0– зелёная реализация")
        assertThat(ReaderTypography.normalizeForDisplay(rangeEn)).isEqualTo(rangeEn)

        assertThat(ReaderTypography.normalizeForDisplay(plainEm).length).isEqualTo(plainEm.length)
        assertThat(ReaderTypography.normalizeForDisplay(spacedEn).length).isEqualTo(spacedEn.length)
    }

    @Test
    fun `normalizes dash immediately after inline tag boundary preserving span offsets`() {
        val raw = "Заголовок\u00A0— текст"
        val spans = listOf(InlineSpan(start = 0, end = 9, type = SpanStyleType.BOLD))

        val prepared = ReaderTypography.prepareForLayout(raw, spans)

        assertThat(prepared.text).isEqualTo("Заголовок\u00A0— текст")
        assertThat(prepared.text.length).isEqualTo(raw.length)
        assertThat(prepared.text.substring(spans[0].start, spans[0].end)).isEqualTo("Заголовок")
        assertThat(prepared.leadingFixedSpaceIndices).isEmpty()
    }

    @Test
    fun `dialogue em-dash at paragraph start is marked fixed while interior attribution dash is stretchable`() {
        val raw = "— Привет, — сказал он."
        val prepared = ReaderTypography.prepareForLayout(raw)

        assertThat(prepared.text).isEqualTo("—\u00A0Привет,\u00A0— сказал он.")
        assertThat(prepared.text.length).isEqualTo(raw.length)
        assertThat(prepared.leadingFixedSpaceIndices).containsExactly(1)
    }

    @Test
    fun `bullet and numbered paragraph starts lock leading space and record fixed indices`() {
        val samples = listOf(
            "• Параллельные архитектурные — запуск" to ("•\u00A0Параллельные архитектурные\u00A0— запуск" to 1),
            "▪ Пункт второй" to ("▪\u00A0Пункт второй" to 1),
            "◦ Подпункт" to ("◦\u00A0Подпункт" to 1),
            "– Тире списка" to ("–\u00A0Тире списка" to 1),
            "- Дефис списка" to ("-\u00A0Дефис списка" to 1),
            "1. Первый пункт — описание" to ("1.\u00A0Первый пункт\u00A0— описание" to 2),
            "12) Двенадцатый пункт" to ("12)\u00A0Двенадцатый пункт" to 3),
        )

        for ((input, expected) in samples) {
            val (expectedText, expectedFixedIdx) = expected
            val prepared = ReaderTypography.prepareForLayout(input)
            assertThat(prepared.text).isEqualTo(expectedText)
            assertThat(prepared.text.length).isEqualTo(input.length)
            assertThat(prepared.leadingFixedSpaceIndices).containsExactly(expectedFixedIdx)
        }
    }

    @Test
    fun `code blocks and inline code spans remain completely untouched`() {
        val codeLine = "• foo — bar --noEmit — 1. baz"
        val preparedBlock = ReaderTypography.prepareForLayout(codeLine, isMonospaceBlock = true)
        assertThat(preparedBlock.text).isEqualTo(codeLine)
        assertThat(preparedBlock.leadingFixedSpaceIndices).isEmpty()

        val mixed = "Вызов foo — bar — результат проверки"
        val codeSpan = InlineSpan(start = 6, end = 15, type = SpanStyleType.CODE) // "foo — bar"
        val preparedMixed = ReaderTypography.prepareForLayout(mixed, listOf(codeSpan))

        assertThat(preparedMixed.text).isEqualTo("Вызов foo — bar\u00A0— результат проверки")
        assertThat(preparedMixed.text.substring(codeSpan.start, codeSpan.end)).isEqualTo("foo — bar")
        assertThat(preparedMixed.text.length).isEqualTo(mixed.length)

        val leadingCode = "• item"
        val leadingSpan = InlineSpan(start = 0, end = 6, type = SpanStyleType.CODE)
        val preparedLeading = ReaderTypography.prepareForLayout(leadingCode, listOf(leadingSpan))
        assertThat(preparedLeading.text).isEqualTo(leadingCode)
        assertThat(preparedLeading.leadingFixedSpaceIndices).isEmpty()
    }

    @Test
    fun `multi-line blocks and continuation slices respect paragraph boundaries and 1-to-1 length`() {
        val multiLine = "Первый — абзац\n— Второй — абзац\n• Третий\u00A0— 🚀 тест"
        val prepared = ReaderTypography.prepareForLayout(multiLine)

        assertThat(prepared.text).isEqualTo("Первый\u00A0— абзац\n—\u00A0Второй\u00A0— абзац\n•\u00A0Третий\u00A0— 🚀 тест")
        assertThat(prepared.text.length).isEqualTo(multiLine.length)
        assertThat(prepared.leadingFixedSpaceIndices).containsExactly(16, 33)

        val contDash = " — продолжение"
        assertThat(
            ReaderTypography.normalizeForDisplay(contDash, normalizeLeadingMarkerAtStart = false),
        ).isEqualTo("\u00A0— продолжение")

        val contLeadingMarker = "1. середина"
        assertThat(
            ReaderTypography.normalizeForDisplay(contLeadingMarker, normalizeLeadingMarkerAtStart = false),
        ).isEqualTo("1. середина")
    }

    @Test
    fun `clipboard ascii space normalization converts all special spaces 1-to-1`() {
        val display = "•\u00A0Заголовок\u202F—\u2009текст\u00A0—\u2005конец\u2004!"
        val copied = ReaderTypography.normalizeSpacesToAscii(display)
        assertThat(copied).isEqualTo("• Заголовок — текст — конец !")
        assertThat(copied.length).isEqualTo(display.length)
    }

    @Test
    fun `LineJustificationPlanner stretches spaces around interior dash symmetrically with regular spaces`() {
        // Line: "даче\u00A0— если выбранная абстракция гро-"
        val raw = "даче — если выбранная абстракция гро-"
        val prepared = ReaderTypography.prepareForLayout(raw)
        val leftIdx = prepared.text.indexOf('\u00A0')
        val rightIdx = leftIdx + 2

        val plan = LineJustificationPlanner.planLine(
            text = prepared.text,
            lineStart = 0,
            lineVisibleEnd = prepared.text.length,
            codeSpans = emptyList(),
            leadingFixedSpaceIndices = prepared.leadingFixedSpaceIndices,
            naturalWidthPx = 940f,
            targetWidthPx = 1000f, // 60px slack across 5 spaces -> 12px each
            baseSpaceWidthPx = 16f,
            fontSizePx = 60f,
        )

        assertThat(plan.letterSpacingEm).isEqualTo(0f)
        // Left and right spaces around em-dash are strictly identical and match regular word spaces!
        assertThat(plan.spaceExtraPx[leftIdx]).isEqualTo(12)
        assertThat(plan.spaceExtraPx[rightIdx]).isEqualTo(12)
        assertThat(plan.spaceExtraPx.values.sum()).isEqualTo(60)
    }

    @Test
    fun `LineJustificationPlanner keeps dash symmetry even when slack is odd`() {
        val raw = "даче — если выбранная абстракция"
        val prepared = ReaderTypography.prepareForLayout(raw)
        val leftIdx = prepared.text.indexOf('\u00A0')
        val rightIdx = leftIdx + 2

        val plan = LineJustificationPlanner.planLine(
            text = prepared.text,
            lineStart = 0,
            lineVisibleEnd = prepared.text.length,
            codeSpans = emptyList(),
            leadingFixedSpaceIndices = prepared.leadingFixedSpaceIndices,
            naturalWidthPx = 959f,
            targetWidthPx = 1000f, // 41px slack across 4 slots (1 dash pair + 2 regular spaces)
            baseSpaceWidthPx = 16f,
            fontSizePx = 60f,
        )

        assertThat(plan.spaceExtraPx[leftIdx]).isEqualTo(plan.spaceExtraPx[rightIdx])
        assertThat(plan.spaceExtraPx.values.sum()).isEqualTo(41)
    }

    @Test
    fun `LineJustificationPlanner justifies 2-word dash-only line symmetrically with capped spaces and gentle micro-tracking`() {
        val raw = "инструментарий — типизированные"
        val prepared = ReaderTypography.prepareForLayout(raw)
        val leftIdx = prepared.text.indexOf('\u00A0')
        val rightIdx = leftIdx + 2

        val plan = LineJustificationPlanner.planLine(
            text = prepared.text,
            lineStart = 0,
            lineVisibleEnd = prepared.text.length,
            codeSpans = emptyList(),
            leadingFixedSpaceIndices = prepared.leadingFixedSpaceIndices,
            naturalWidthPx = 945f,
            targetWidthPx = 1016f, // 71px slack, 0 regular spaces!
            baseSpaceWidthPx = 16f,
            fontSizePx = 59f,
        )

        // Both sides of dash get identical capped extra pixels (<= 0.55em - baseSpace)
        val leftExtra = plan.spaceExtraPx[leftIdx]!!
        val rightExtra = plan.spaceExtraPx[rightIdx]!!
        assertThat(leftExtra).isEqualTo(rightExtra)
        assertThat(leftExtra).isGreaterThan(0)
        assertThat(16f + leftExtra).isAtMost(LineJustificationPlanner.MAX_SOLO_DASH_SPACE_EM * 59f + 1f)

        // Remaining slack is cleanly closed via subtle micro-tracking <= 0.04em
        assertThat(plan.letterSpacingEm).isGreaterThan(0f)
        assertThat(plan.letterSpacingEm).isAtMost(LineJustificationPlanner.MAX_MICRO_TRACKING_EM)
    }

    @Test
    fun `LineJustificationPlanner never stretches bullet marker space or inline code spaces`() {
        val raw = "• Параллельные архитектурные git worktree"
        val codeSpan = InlineSpan(start = 29, end = 41, type = SpanStyleType.CODE) // "git worktree"
        val prepared = ReaderTypography.prepareForLayout(raw, listOf(codeSpan))

        val plan = LineJustificationPlanner.planLine(
            text = prepared.text,
            lineStart = 0,
            lineVisibleEnd = prepared.text.length,
            codeSpans = listOf(codeSpan),
            leadingFixedSpaceIndices = prepared.leadingFixedSpaceIndices,
            naturalWidthPx = 960f,
            targetWidthPx = 1000f,
            baseSpaceWidthPx = 16f,
            fontSizePx = 60f,
        )

        // Index 1 ("•\u00A0") is locked; index 32 ("git worktree") is inside CODE and locked!
        assertThat(plan.spaceExtraPx).doesNotContainKey(1)
        assertThat(plan.spaceExtraPx).doesNotContainKey(32)
        // Regular prose spaces at indices 14 and 28 absorb the 40px slack (20px each)
        assertThat(plan.spaceExtraPx[14]).isEqualTo(20)
        assertThat(plan.spaceExtraPx[28]).isEqualTo(20)
    }

    @Test
    fun `LineJustificationPlanner synchronizes line-ending dash space with word spaces on the line`() {
        // Line: "седьмом этаже\u00A0— это он помнил. А офис\u00A0—"
        val raw = "седьмом этаже — это он помнил. А офис —"
        val prepared = ReaderTypography.prepareForLayout(raw)
        // Trailing " —" has no trailing space in visibleEnd, so manually prepare as line ending after normalization
        val lineText = "седьмом этаже\u00A0— это он помнил. А офис\u00A0—"
        val lineEndDashSpaceIdx = lineText.lastIndexOf('\u00A0')

        val plan = LineJustificationPlanner.planLine(
            text = lineText,
            lineStart = 0,
            lineVisibleEnd = lineText.length,
            codeSpans = emptyList(),
            leadingFixedSpaceIndices = emptySet(),
            naturalWidthPx = 960f,
            targetWidthPx = 1000f, // 40px across 8 slots -> 5px each
            baseSpaceWidthPx = 16f,
            fontSizePx = 58f,
        )

        assertThat(plan.spaceExtraPx[lineEndDashSpaceIdx]).isEqualTo(5)
        assertThat(plan.spaceExtraPx.values.sum()).isEqualTo(40)
        assertThat(prepared.text.length).isEqualTo(raw.length)
    }

    @Test
    fun `LineJustificationPlanner rollback comfort threshold distinguishes tight lines from gappy lines`() {
        // Case 1: Loose line like "Голая языковая модель\u00A0—" with 3 spaces and ~220px slack -> ~1.47em (> 0.70em)
        val looseLine = "Голая языковая модель\u00A0—"
        val looseSpaceEm = LineJustificationPlanner.estimateJustifiedSpaceEm(
            text = looseLine,
            lineStart = 0,
            lineVisibleEnd = looseLine.length,
            codeSpans = emptyList(),
            leadingFixedSpaceIndices = emptySet(),
            naturalWidthPx = 680f,
            targetWidthPx = 900f,
            baseSpaceWidthPx = 15f,
            fontSizePx = 60f,
        )
        assertThat(looseSpaceEm).isGreaterThan(LineJustificationPlanner.MAX_COMFORTABLE_ROLLBACK_SPACE_EM)
        assertThat(
            LineJustificationPlanner.exceedsComfortableRollbackThreshold(
                text = looseLine,
                lineStart = 0,
                lineVisibleEnd = looseLine.length,
                codeSpans = emptyList(),
                leadingFixedSpaceIndices = emptySet(),
                naturalWidthPx = 680f,
                targetWidthPx = 900f,
                baseSpaceWidthPx = 15f,
                fontSizePx = 60f,
            ),
        ).isTrue()

        // Case 2: Dense line with 6 spaces and 72px slack -> (15 + 12) / 60 = 0.45em (<= 0.70em -> safe to roll back)
        val denseLine = "Один два три четыре пять шесть семь"
        val denseSpaceEm = LineJustificationPlanner.estimateJustifiedSpaceEm(
            text = denseLine,
            lineStart = 0,
            lineVisibleEnd = denseLine.length,
            codeSpans = emptyList(),
            leadingFixedSpaceIndices = emptySet(),
            naturalWidthPx = 828f,
            targetWidthPx = 900f,
            baseSpaceWidthPx = 15f,
            fontSizePx = 60f,
        )
        assertThat(denseSpaceEm).isAtMost(LineJustificationPlanner.MAX_COMFORTABLE_ROLLBACK_SPACE_EM)
        assertThat(
            LineJustificationPlanner.exceedsComfortableRollbackThreshold(
                text = denseLine,
                lineStart = 0,
                lineVisibleEnd = denseLine.length,
                codeSpans = emptyList(),
                leadingFixedSpaceIndices = emptySet(),
                naturalWidthPx = 828f,
                targetWidthPx = 900f,
                baseSpaceWidthPx = 15f,
                fontSizePx = 60f,
            ),
        ).isFalse()

        // Case 3: Single unspaced word left on line with big slack -> infinite spaceEm (must keep hyphen)
        val singleWord = "Слово"
        assertThat(
            LineJustificationPlanner.exceedsComfortableRollbackThreshold(
                text = singleWord,
                lineStart = 0,
                lineVisibleEnd = singleWord.length,
                codeSpans = emptyList(),
                leadingFixedSpaceIndices = emptySet(),
                naturalWidthPx = 200f,
                targetWidthPx = 900f,
                baseSpaceWidthPx = 15f,
                fontSizePx = 60f,
            ),
        ).isTrue()
    }

    @Test
    fun `EpigraphMetrics normalizeAuthor prepends em-dash without duplicating existing dashes and shifts spans by 2`() {
        val rawText = "Автор (1978)[4]"
        val noteStart = rawText.indexOf("[4]")
        val raw = StyledText(
            text = rawText,
            spans = listOf(
                InlineSpan(0, 5, SpanStyleType.ITALIC),
                InlineSpan(noteStart, noteStart + 3, SpanStyleType.FOOTNOTE_REF, targetId = "n4"),
            ),
        )

        val normalized = EpigraphMetrics.normalizeAuthor(raw)
        assertThat(normalized.text).isEqualTo("—\u00A0Автор (1978)[4]")
        assertThat(normalized.spans).hasSize(2)
        assertThat(normalized.text.substring(normalized.spans[0].start, normalized.spans[0].end)).isEqualTo("Автор")
        assertThat(normalized.text.substring(normalized.spans[1].start, normalized.spans[1].end)).isEqualTo("[4]")
        assertThat(normalized.spans[1].start).isEqualTo(noteStart + 2)
        assertThat(normalized.spans[1].end).isEqualTo(noteStart + 5)
        assertThat(normalized.spans[1].targetId).isEqualTo("n4")

        // Already prefixed with em-dash, en-dash, hyphen, or copyright sign -> untouched (no double dash)
        val alreadyPrefixed = listOf(
            "— А. С. Пушкин",
            "– Из дневника",
            "- Неизвестный автор",
            "© Редакция",
            "  — С пробелом в начале",
        )
        for (sample in alreadyPrefixed) {
            val sp = InlineSpan(sample.length - 3, sample.length, SpanStyleType.BOLD)
            val input = StyledText(sample, listOf(sp))
            val out = EpigraphMetrics.normalizeAuthor(input)
            assertThat(out).isEqualTo(input)
        }

        // Blank author stays untouched
        assertThat(EpigraphMetrics.normalizeAuthor(StyledText("   "))).isEqualTo(StyledText("   "))
        // Pixel inset parity
        assertThat(EpigraphMetrics.horizontalInsetPx(2.625f)).isEqualTo(126)
    }
}

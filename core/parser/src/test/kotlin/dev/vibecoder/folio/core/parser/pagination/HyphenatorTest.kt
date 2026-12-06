package dev.vibecoder.folio.core.parser.pagination

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import dev.vibecoder.folio.core.domain.InlineSpan
import dev.vibecoder.folio.core.domain.SpanStyleType
import org.junit.Test

class HyphenatorTest {

    private fun hyphenated(word: String, lang: String = "ru"): String =
        Hyphenator.injectSoftHyphens(word, lang).replace('\u00AD', '-')

    @Test
    fun `russian aggressive hyphenation produces dense orthographic breaks`() {
        // Key real-book words from "Инженерия в эпоху агентов"
        assertThat(Hyphenator.findBreakOffsets("эксперименты", "ru")).containsAtLeast(2, 3, 5, 7, 10)
        assertThat(Hyphenator.findBreakOffsets("инструментарий", "ru")).containsAtLeast(2, 3, 4, 6, 9, 11)
        assertThat(hyphenated("текущей", "ru")).isEqualTo("те-ку-щей")
        assertThat(hyphenated("даче", "ru")).isEqualTo("да-че")
        assertThat(hyphenated("типизированные", "ru")).isEqualTo("ти-пи-зи-ро-ван-ные")
    }

    @Test
    fun `russian orthographic prohibitions are respected`() {
        // Never break before ь, ъ, й
        assertThat(hyphenated("подъезд", "ru")).isEqualTo("подъ-езд")
        assertThat(hyphenated("большой", "ru")).isEqualTo("боль-шой")
        assertThat(hyphenated("майор", "ru")).isEqualTo("май-ор")
        assertThat(hyphenated("прийти", "ru")).isEqualTo("прий-ти")

        // Never break V|CC before doubled identical consonants (кла-ссы / програ-мма forbidden; клас-сы / програм-ма allowed)
        assertThat(hyphenated("классы", "ru")).isEqualTo("клас-сы")
        assertThat(hyphenated("коллега", "ru")).isEqualTo("кол-ле-га")
        val progBreaks = Hyphenator.findBreakOffsets("программа", "ru")
        assertThat(progBreaks).containsAtLeast(3, 4, 7) // про-грамма, прог-рамма, програм-ма
        assertThat(progBreaks).doesNotContain(6)        // програ-мма forbidden

        // Short or single-vowel words never hyphenate
        assertThat(Hyphenator.findBreakOffsets("код", "ru")).isEmpty()
        assertThat(Hyphenator.findBreakOffsets("мост", "ru")).isEmpty()
        assertThat(Hyphenator.findBreakOffsets("день", "ru")).isEmpty()
    }

    @Test
    fun `english aggressive hyphenation covers long words, prefixes, suffixes, and digraphs`() {
        val charBreaks = Hyphenator.findBreakOffsets("characterization", "en")
        assertWithMessage("characterization breaks: ${hyphenated("characterization", "en")}")
            .that(charBreaks).containsAtLeast(4, 6, 9, 10, 12)
        // Must not break inside 'ch' digraph (index 1)
        assertThat(charBreaks).doesNotContain(1)

        assertThat(Hyphenator.findBreakOffsets("implementation", "en")).containsAtLeast(2, 5, 8, 10)
        assertThat(Hyphenator.findBreakOffsets("architecture", "en")).containsAtLeast(2, 5, 8)
        assertThat(Hyphenator.findBreakOffsets("refactoring", "en")).containsAtLeast(2, 5, 8)
        assertThat(hyphenated("system", "en")).isEqualTo("sys-tem")
        assertThat(hyphenated("running", "en")).isEqualTo("run-ning")
        assertThat(hyphenated("table", "en")).isEqualTo("ta-ble")
        assertThat(hyphenated("tables", "en")).isEqualTo("ta-bles")
        assertThat(hyphenated("golden", "en")).isEqualTo("gol-den")
        assertThat(Hyphenator.findBreakOffsets("tested", "en")).containsAtLeast(3, 4) // tes-ted, test-ed
        assertThat(hyphenated("method", "en")).isEqualTo("me-thod")
        assertThat(hyphenated("machine", "en")).isEqualTo("ma-chine")
    }

    @Test
    fun `english protects silent-e monosyllables, acronyms, and inseparable digraphs`() {
        for (mono in listOf(
            "code", "codes", "file", "files", "scale", "state", "line", "lines",
            "tests", "make", "type", "types", "byte", "bytes", "based", "fixed", "saved", "typed",
        )) {
            assertWithMessage("Expected no hyphenation for monosyllable '$mono'")
                .that(Hyphenator.findBreakOffsets(mono, "en")).isEmpty()
        }
        for (acronym in listOf("API", "JSON", "HTTP", "HTML", "REST")) {
            assertWithMessage("Expected no hyphenation for acronym '$acronym'")
                .that(Hyphenator.findBreakOffsets(acronym, "en")).isEmpty()
        }
        // Inseparable digraphs never split
        val graphBreaks = Hyphenator.findBreakOffsets("graphics", "en")
        assertThat(graphBreaks).doesNotContain(4) // never split p|h
        val checkBreaks = Hyphenator.findBreakOffsets("checkout", "en")
        assertThat(checkBreaks).doesNotContain(1) // never split c|h
        assertThat(checkBreaks).doesNotContain(4) // never split c|k
    }

    @Test
    fun `mixed russian and english text hyphenates both scripts while skipping CODE spans and preserving exact maps`() {
        val text = "Пишите characterization tests и запускайте tsc --noEmit для эксперименты."
        val codeStart = text.indexOf("tsc --noEmit")
        val codeEnd = codeStart + "tsc --noEmit".length
        val boldStart = text.indexOf("characterization")
        val boldEnd = boldStart + "characterization".length
        val spans = listOf(
            InlineSpan(boldStart, boldEnd, SpanStyleType.BOLD),
            InlineSpan(codeStart, codeEnd, SpanStyleType.CODE),
        )

        val result = Hyphenator.injectSoftHyphensWithMap(text, spans, lang = "ru")

        // Both English word and Russian word received soft hyphens even with lang="ru"
        val stripped = result.text.replace("\u00AD", "")
        assertThat(stripped).isEqualTo(text)
        assertThat(result.text.contains('\u00AD')).isTrue()

        val injectedBold = result.spans.first { it.type == SpanStyleType.BOLD }
        val boldSlice = result.text.substring(injectedBold.start, injectedBold.end)
        assertThat(boldSlice).contains("\u00AD")
        assertThat(boldSlice.replace("\u00AD", "")).isEqualTo("characterization")

        val injectedCode = result.spans.first { it.type == SpanStyleType.CODE }
        val codeSlice = result.text.substring(injectedCode.start, injectedCode.end)
        assertThat(codeSlice).isEqualTo("tsc --noEmit")
        assertThat(codeSlice).doesNotContain("\u00AD")

        // Verify exact offset round-trip for every raw offset
        for (rawIdx in 0..text.length) {
            val injIdx = result.injectedOffsetForRaw[rawIdx]
            assertThat(result.rawOffsetForInjected[injIdx]).isEqualTo(rawIdx)
        }
        // Verify monotonicity of rawOffsetForInjected across every injected index
        assertThat(result.rawOffsetForInjected.size).isEqualTo(result.text.length + 1)
        for (k in 1 until result.rawOffsetForInjected.size) {
            assertThat(result.rawOffsetForInjected[k]).isAtLeast(result.rawOffsetForInjected[k - 1])
        }
        assertThat(result.rawOffsetForInjected.last()).isEqualTo(text.length)
    }
}

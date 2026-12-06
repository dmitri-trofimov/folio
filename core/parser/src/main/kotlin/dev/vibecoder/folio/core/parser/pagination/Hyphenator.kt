package dev.vibecoder.folio.core.parser.pagination

import dev.vibecoder.folio.core.domain.InlineSpan
import dev.vibecoder.folio.core.domain.SpanStyleType

/**
 * Result of injecting `\u00AD` soft hyphens into a temporary Pass-1 layout string:
 * - [text] contains `\u00AD` break opportunities (outside `CODE` spans).
 * - [spans] are remapped onto [text]'s coordinates.
 * - [rawOffsetForInjected] maps every offset `0..text.length` back to the exact UTF-16 offset
 *   in the original string so paginator locators, highlights, and hit-testing remain 100% lossless.
 */
data class SoftHyphenatedText(
    val text: String,
    val spans: List<InlineSpan>,
    val rawOffsetForInjected: IntArray,
    val injectedOffsetForRaw: IntArray,
)

object Hyphenator {

    private const val SOFT_HYPHEN = '\u00AD'
    private val RU_VOWELS = "аеёиоуыэюяАЕЁИОУЫЭЮЯ"
    private val RU_SIGNS = "ьъйЬЪЙ"
    private val EN_VOWELS = "aeiouyAEIOUY"

    // English digraphs that must never be split across a hyphen
    private val EN_INSEPARABLE_DIGRAPHS = setOf(
        "ch", "sh", "th", "ph", "wh", "ck", "gh", "ng", "qu",
    )

    // English vowel digraphs that form a single syllable nucleus (not split V|V)
    private val EN_VOWEL_DIGRAPHS = setOf(
        "ai", "au", "aw", "ay", "ea", "ee", "ei", "eu", "ew", "ey",
        "ie", "oa", "oe", "oi", "oo", "ou", "ow", "oy", "ue", "ui",
    )

    private val EN_PREFIXES = listOf(
        "counter", "pseudo", "extra", "hyper", "inter", "intra", "macro", "micro",
        "multi", "super", "trans", "ultra", "under", "anti", "auto", "meta", "over",
        "post", "semi", "tele", "dis", "mis", "non", "out", "pre", "pro", "sub",
        "un", "re", "de", "in", "im", "en", "em", "ex", "co", "bi",
    )

    private val EN_SUFFIXES = listOf(
        "graphy", "logy", "tion", "sion", "ment", "ness", "less", "able", "ible",
        "ship", "ward", "wise", "hood", "ence", "ance", "ally", "ful", "ing",
        "ize", "ise", "ist", "ism", "ity", "ive", "ous", "ary", "ory", "ure",
        "est", "ish", "ed",
    )

    /**
     * Finds valid syllable hyphenation break offsets (indices `k` within `word` where
     * `word.substring(0, k) + "-" + word.substring(k)` is valid).
     * Automatically detects Cyrillic vs Latin per word so mixed RU/EN books hyphenate both languages.
     */
    fun findBreakOffsets(word: String, lang: String): List<Int> {
        if (word.length < 4) return emptyList()
        val hasCyrillic = word.any { it in '\u0400'..'\u04FF' }
        val hasLatin = word.any { it in 'A'..'Z' || it in 'a'..'z' }
        return when {
            hasCyrillic && !hasLatin -> findRussianBreaks(word)
            hasLatin && !hasCyrillic -> findEnglishBreaks(word)
            lang.startsWith("ru", ignoreCase = true) -> findRussianBreaks(word)
            else -> findEnglishBreaks(word)
        }
    }

    /**
     * Injects `\u00AD` soft hyphens into words of [text] for aggressive greedy line breaking.
     */
    fun injectSoftHyphens(text: String, lang: String): String =
        injectSoftHyphensWithMap(text, emptyList(), lang).text

    /**
     * Injects `\u00AD` soft hyphens into words of [text] outside [SpanStyleType.CODE] spans,
     * returning exact bidirectional offset tables between original and injected indices.
     */
    fun injectSoftHyphensWithMap(
        text: String,
        spans: List<InlineSpan>,
        lang: String,
    ): SoftHyphenatedText {
        val rawLen = text.length
        if (rawLen < 4) {
            val id = IntArray(rawLen + 1) { it }
            return SoftHyphenatedText(text, spans, id, id)
        }

        val codeSpans = if (spans.isEmpty()) {
            emptyList()
        } else {
            spans.filter { it.type == SpanStyleType.CODE && it.end > it.start }
        }

        fun overlapsCode(start: Int, end: Int): Boolean {
            for (k in codeSpans.indices) {
                val sp = codeSpans[k]
                if (start < sp.end && end > sp.start) return true
            }
            return false
        }

        val sb = StringBuilder(rawLen + rawLen / 4)
        val rawMapList = ArrayList<Int>(rawLen + rawLen / 4 + 1)
        val injectedOffsetForRaw = IntArray(rawLen + 1)

        var i = 0
        while (i < rawLen) {
            if (text[i].isLetter()) {
                val wStart = i
                while (i < rawLen && text[i].isLetter()) i++
                val wEnd = i
                val word = text.substring(wStart, wEnd)
                val breaks = if (overlapsCode(wStart, wEnd)) {
                    emptyList()
                } else {
                    findBreakOffsets(word, lang)
                }

                if (breaks.isEmpty()) {
                    for (pos in wStart until wEnd) {
                        injectedOffsetForRaw[pos] = sb.length
                        rawMapList.add(pos)
                        sb.append(text[pos])
                    }
                } else {
                    var bIdx = 0
                    for (local in 0 until word.length) {
                        val absPos = wStart + local
                        if (bIdx < breaks.size && local == breaks[bIdx]) {
                            rawMapList.add(absPos)
                            sb.append(SOFT_HYPHEN)
                            bIdx++
                        }
                        injectedOffsetForRaw[absPos] = sb.length
                        rawMapList.add(absPos)
                        sb.append(word[local])
                    }
                }
            } else {
                injectedOffsetForRaw[i] = sb.length
                rawMapList.add(i)
                sb.append(text[i])
                i++
            }
        }
        injectedOffsetForRaw[rawLen] = sb.length
        rawMapList.add(rawLen)

        val injectedText = sb.toString()
        val rawOffsetForInjected = IntArray(rawMapList.size) { rawMapList[it] }
        val remappedSpans = if (spans.isEmpty() || injectedText.length == rawLen) {
            spans
        } else {
            spans.map { sp ->
                val s = injectedOffsetForRaw[sp.start.coerceIn(0, rawLen)]
                val e = injectedOffsetForRaw[sp.end.coerceIn(0, rawLen)]
                sp.copy(start = s, end = e)
            }
        }

        return SoftHyphenatedText(
            text = injectedText,
            spans = remappedSpans,
            rawOffsetForInjected = rawOffsetForInjected,
            injectedOffsetForRaw = injectedOffsetForRaw,
        )
    }

    /**
     * Aggressive Russian syllable hyphenation following Russian orthographic rules (Правила 1956 г.):
     * - Min word length 4 (`2 + 2`, e.g. `да-че`, `ко-да`).
     * - Both parts contain at least one vowel.
     * - Never break before `ь`, `ъ`, `й`.
     * - Never break `C | V` (except `S | V` like `подъ-езд`, `семь-я`).
     * - Never break `V | CC` before doubled identical consonants (`кла-ссы` forbidden; `клас-сы` allowed).
     * - Allows all valid break alternatives inside consonant clusters (`эк-с-пе` -> breaker picks longest fit `экс-`).
     */
    private fun findRussianBreaks(word: String): List<Int> {
        val n = word.length
        if (n < 4) return emptyList()
        val classes = CharArray(n) { idx ->
            val c = word[idx]
            when {
                !c.isLetter() -> 'X'
                RU_VOWELS.indexOf(c) >= 0 -> 'V'
                RU_SIGNS.indexOf(c) >= 0 -> 'S'
                else -> 'C'
            }
        }
        if (classes.any { it == 'X' }) return emptyList()

        val lower = word.lowercase()
        val breaks = ArrayList<Int>(n / 2)

        for (split in 2..(n - 2)) {
            // Never start next line with ь, ъ, й
            if (classes[split] == 'S') continue

            // Both prefix and suffix must contain at least one vowel
            var prefixHasVowel = false
            for (k in 0 until split) {
                if (classes[k] == 'V') {
                    prefixHasVowel = true
                    break
                }
            }
            if (!prefixHasVowel) continue

            var suffixHasVowel = false
            for (k in split until n) {
                if (classes[k] == 'V') {
                    suffixHasVowel = true
                    break
                }
            }
            if (!suffixHasVowel) continue

            val cPrev = classes[split - 1]
            val cCurr = classes[split]
            val cNext = if (split + 1 < n) classes[split + 1] else 'X'

            val valid = when {
                // S | C or S | V (подъ-езд, воль-ный, май-ор, тай-на)
                cPrev == 'S' && (cCurr == 'C' || cCurr == 'V') -> true
                // V | V (по-эт, на-ука, ре-а-ли-за-ция, ди-аг-но-сти-ка)
                cPrev == 'V' && cCurr == 'V' -> true
                // V | CV (мо-ло-ко, те-ку-щей, за-да-че, да-че)
                cPrev == 'V' && cCurr == 'C' && cNext == 'V' -> true
                // V | CC when consonants are NOT identical (по-сле-ду-ю-щим, про-стой, те-сты; blocks програ-мма)
                cPrev == 'V' && cCurr == 'C' && cNext == 'C' && lower[split] != lower[split + 1] -> true
                // C | C (кар-ти-на, эк-спе-ри-мен-ты, экс-пе-ри-мен-ты, ин-стру-мен-та-рий, клас-сы)
                cPrev == 'C' && cCurr == 'C' -> true
                else -> false
            }

            if (valid) {
                breaks += split
            }
        }
        return breaks
    }

    /**
     * Aggressive English syllable + morpheme hyphenation:
     * - Protects silent trailing `-e` monosyllables (`code`, `file`, `scale`, `state` never break).
     * - Protects inseparable digraphs (`ch`, `sh`, `th`, `ph`, `wh`, `ck`, `gh`, `ng`, `qu`).
     * - Recognizes common English prefixes & suffixes (`re-fac-tor-ing`, `char-ac-ter-i-za-tion`, `im-ple-men-ta-tion`).
     * - Applies `C|C`, `VC|CV`, `V|CV`, `C|le`, and non-digraph `V|V` syllable breaks aggressively (`min 2 + 2`).
     */
    private fun findEnglishBreaks(word: String): List<Int> {
        val n = word.length
        if (n < 4) return emptyList()
        if (word.any { !it.isLetter() }) return emptyList()

        val lower = word.lowercase()
        // Never hyphenate ALL-CAPS acronyms (API, JSON, HTTP, SDK)
        if (word.all { it.isUpperCase() }) return emptyList()

        val isV = BooleanArray(n) { isEnglishVowelAt(lower, it) }
        val breakSet = BooleanArray(n)

        fun isInseparablePair(split: Int): Boolean {
            if (split <= 0 || split >= n) return false
            val pair = "${lower[split - 1]}${lower[split]}"
            return pair in EN_INSEPARABLE_DIGRAPHS
        }

        fun hasPronouncedVowel(start: Int, end: Int): Boolean {
            var count = 0
            var i = start
            while (i < end) {
                if (isV[i]) {
                    val isTrailingSilentE = isSilentEndingE(lower, i, start, end)
                    if (!isTrailingSilentE) {
                        count++
                    }
                    // Skip consecutive vowel in same digraph
                    while (i + 1 < end && isV[i + 1] && "${lower[i]}${lower[i + 1]}" in EN_VOWEL_DIGRAPHS) {
                        i++
                    }
                }
                i++
            }
            return count > 0
        }

        fun canBreakAt(split: Int): Boolean {
            if (split < 2 || n - split < 2) return false
            if (isInseparablePair(split)) return false
            // Never leave a tiny silent inflectional ending alone (`-ed`, `-es`) unless syllabic `-ted`/`-ded`
            if (n - split == 2) {
                val tail = lower.substring(split)
                if (tail == "es") return false
                if (tail == "ed" && lower[split - 1] != 't' && lower[split - 1] != 'd') return false
            }
            return hasPronouncedVowel(0, split) && hasPronouncedVowel(split, n)
        }

        // 1. Common English prefixes
        for (p in EN_PREFIXES) {
            if (lower.startsWith(p) && lower.length > p.length + 1) {
                val split = p.length
                if (canBreakAt(split)) breakSet[split] = true
            }
        }

        // 2. Common English suffixes
        for (s in EN_SUFFIXES) {
            if (lower.endsWith(s) && lower.length > s.length + 1) {
                val split = n - s.length
                // For doubled consonant before -ing/-est/-able/-ish (e.g. run-ning, wrap-ping), split between consonants
                if (
                    split >= 2 &&
                    !isV[split - 1] &&
                    !isV[split - 2] &&
                    lower[split - 1] == lower[split - 2] &&
                    isV[split]
                ) {
                    if (canBreakAt(split - 1)) breakSet[split - 1] = true
                } else if (canBreakAt(split)) {
                    breakSet[split] = true
                }
            }
        }

        // 3. Syllabic -Cle / -Cles / -Cled ending (ta-ble, ta-bles, sim-ple, bun-dled, han-dled)
        val leEnd = when {
            lower.endsWith("le") -> n
            lower.endsWith("les") || lower.endsWith("led") -> n - 1
            else -> -1
        }
        if (leEnd >= 5 && !isV[leEnd - 3] && lower[leEnd - 3] != 'l') {
            val split = leEnd - 3
            if (canBreakAt(split)) breakSet[split] = true
        }

        // 4. General syllable rules across the word
        for (split in 2..(n - 2)) {
            if (breakSet[split] || !canBreakAt(split)) continue

            val prevV = isV[split - 1]
            val currV = isV[split]
            val nextV = if (split + 1 < n) isV[split + 1] else false
            val prev2V = isV[split - 2]

            val match = when {
                // Double consonant C|C (com-mit, pat-tern, par-al-lel, ag-gres-sive)
                !prevV && !currV && lower[split - 1] == lower[split] -> true
                // Consonant cluster C|C (sys-tem, con-text, char-ac-ter, ar-chi-tec-ture, per-for-mance)
                !prevV && !currV -> true
                // V|CV (re-sult, de-sign, mo-bile, op-ti-mi-za-tion, se-ri-al-ize)
                prevV && !currV && nextV -> true
                // V|(digraph)V (me-thod, ma-chine, fa-ther, gra-phics)
                prevV && !currV && split + 2 < n &&
                    "${lower[split]}${lower[split + 1]}" in EN_INSEPARABLE_DIGRAPHS &&
                    isV[split + 2] -> true
                // Non-digraph V|V (cre-ate, re-act, di-a-gram, se-ri-al, ide-al)
                prevV && currV && "${lower[split - 1]}${lower[split]}" !in EN_VOWEL_DIGRAPHS -> true
                // VC|V for long latin/greek stems after prefix or consonant (char-ac-ter, an-a-lyze)
                !prevV && currV && prev2V && n >= 7 && split >= 3 && lower[split - 1] == 'r' -> true
                else -> false
            }

            if (match) {
                breakSet[split] = true
            }
        }

        val breaks = ArrayList<Int>(n / 2)
        for (idx in 2..(n - 2)) {
            if (breakSet[idx]) breaks += idx
        }
        return breaks
    }

    private fun isEnglishVowelAt(lower: String, idx: Int): Boolean {
        val c = lower[idx]
        if (c == 'y') return idx > 0 // leading 'y' is a consonant ("year"), interior/trailing 'y' is a vowel ("sys-tem", "cy-cle")
        return EN_VOWELS.indexOf(c) >= 0
    }

    private fun isSilentEndingE(lower: String, idx: Int, sliceStart: Int, sliceEnd: Int): Boolean {
        val n = lower.length
        if (sliceEnd != n || lower[idx] != 'e') return false
        // 1. Bare trailing -e (code, file, scale, state) — silent unless syllabic -Cle (table, simple)
        if (idx == n - 1) {
            return !isWordEndingSyllabicLe(lower, sliceStart, n)
        }
        // 2. Trailing -es (files, lines, codes, types, nodes) — silent unless after sibilant or syllabic -Cles
        if (idx == n - 2 && lower[n - 1] == 's') {
            if (isWordEndingSyllabicLe(lower, sliceStart, n - 1)) return false
            if (idx == 0) return false
            val prev = lower[idx - 1]
            val afterSibilant = prev == 's' || prev == 'x' || prev == 'z' || prev == 'c' || prev == 'g' ||
                (idx >= 2 && prev == 'h' && (lower[idx - 2] == 'c' || lower[idx - 2] == 's'))
            return !afterSibilant
        }
        // 3. Trailing -ed (typed, filed, coded, based, fixed) — silent unless after t/d or syllabic -Cled
        if (idx == n - 2 && lower[n - 1] == 'd') {
            if (isWordEndingSyllabicLe(lower, sliceStart, n - 1)) return false
            if (idx == 0) return false
            val prev = lower[idx - 1]
            return prev != 't' && prev != 'd'
        }
        return false
    }

    private fun isWordEndingSyllabicLe(lower: String, sliceStart: Int, endExclusive: Int): Boolean {
        return endExclusive - sliceStart >= 3 &&
            lower[endExclusive - 1] == 'e' &&
            lower[endExclusive - 2] == 'l' &&
            !isEnglishVowelAt(lower, endExclusive - 3)
    }
}

package dev.vibecoder.folio.core.parser.pagination

object Hyphenator {

    private const val SOFT_HYPHEN = '\u00AD'
    private val RU_VOWELS = "аеёиоуыэюяАЕЁИОУЫЭЮЯ"
    private val RU_SIGNS = "ьъйЬЪЙ"
    private val EN_VOWELS = "aeiouyAEIOUY"

    /**
     * Finds valid syllable hyphenation break offsets (indices `k` within `word` where `word.substring(0, k) + "-" + word.substring(k)` is valid).
     */
    fun findBreakOffsets(word: String, lang: String): List<Int> {
        if (word.length < 5) return emptyList()
        val isCyrillic = word.any { it in '\u0400'..'\u04FF' } || lang.startsWith("ru", ignoreCase = true)
        return if (isCyrillic) findRussianBreaks(word) else findEnglishBreaks(word)
    }

    /**
     * Injects `\u00AD` soft hyphens into words of [text] for visual rendering when OEM hyphenation dictionaries are absent.
     */
    fun injectSoftHyphens(text: String, lang: String): String {
        if (text.length < 5) return text
        val sb = StringBuilder(text.length + text.length / 6)
        var i = 0
        while (i < text.length) {
            if (text[i].isLetter()) {
                val start = i
                while (i < text.length && text[i].isLetter()) i++
                val word = text.substring(start, i)
                val breaks = findBreakOffsets(word, lang)
                if (breaks.isEmpty()) {
                    sb.append(word)
                } else {
                    var prev = 0
                    for (b in breaks) {
                        sb.append(word, prev, b)
                        sb.append(SOFT_HYPHEN)
                        prev = b
                    }
                    sb.append(word, prev, word.length)
                }
            } else {
                sb.append(text[i])
                i++
            }
        }
        return sb.toString()
    }

    private fun findRussianBreaks(word: String): List<Int> {
        val n = word.length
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

        val breaks = mutableListOf<Int>()
        for (i in 1 until n - 2) {
            val splitAfter = i + 1 // break between index i and i+1
            if (splitAfter < 2 || n - splitAfter < 2) continue
            // Never break before ь, ъ, й
            if (classes[splitAfter] == 'S') continue
            // Ensure both prefix and suffix contain at least one vowel
            val prefixHasVowel = (0 until splitAfter).any { classes[it] == 'V' }
            val suffixHasVowel = (splitAfter until n).any { classes[it] == 'V' }
            if (!prefixHasVowel || !suffixHasVowel) continue

            val c0 = classes[i]
            val c1 = classes[i + 1]
            val c2 = if (i + 2 < n) classes[i + 2] else 'X'
            val cm1 = if (i - 1 >= 0) classes[i - 1] else 'X'

            val match = when {
                // S-CV (e.g. подъ-езд, май-ор, воль-ный)
                c0 == 'S' && (c1 == 'C' || c1 == 'V') -> true
                // V-CV (e.g. мо-ло-ко)
                c0 == 'V' && c1 == 'C' && c2 == 'V' -> true
                // VC-CV (e.g. кар-ти-на, сес-тра)
                cm1 == 'V' && c0 == 'C' && c1 == 'C' && (c2 == 'V' || c2 == 'C') -> true
                // V-V (e.g. по-эт, на-ука)
                c0 == 'V' && c1 == 'V' -> true
                // CC-CV when preceded by vowel earlier
                c0 == 'C' && c1 == 'C' && c2 == 'V' -> true
                else -> false
            }
            if (match && (breaks.isEmpty() || splitAfter - breaks.last() >= 2)) {
                breaks += splitAfter
            }
        }
        return breaks
    }

    private fun findEnglishBreaks(word: String): List<Int> {
        val n = word.length
        if (word.any { !it.isLetter() }) return emptyList()
        val isV = BooleanArray(n) { EN_VOWELS.indexOf(word[it]) >= 0 }
        val breaks = mutableListOf<Int>()

        for (split in 2..(n - 3)) {
            val prefixHasV = (0 until split).any { isV[it] }
            val suffixHasV = (split until n).any { isV[it] }
            if (!prefixHasV || !suffixHasV) continue

            val prev = isV[split - 1]
            val curr = isV[split]
            val next = isV[split + 1]
            val prev2 = isV[split - 2]

            // Break between double consonants or VC-CV or V-CV in long words
            val match = (!prev && !curr && (prev2 || next)) ||
                (prev && !curr && next && n >= 7)
            if (match && (breaks.isEmpty() || split - breaks.last() >= 2)) {
                breaks += split
            }
        }
        return breaks
    }
}

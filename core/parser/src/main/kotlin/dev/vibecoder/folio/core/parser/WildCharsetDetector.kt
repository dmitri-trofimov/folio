package dev.vibecoder.folio.core.parser

import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

object WildCharsetDetector {

    private val XML_ENCODING_RE = Regex(
        """<\?xml[^>]*?encoding\s*=\s*["']([^"']+)["']""",
        RegexOption.IGNORE_CASE,
    )

    private val RUSSIAN_BIGRAMS = setOf(
        "ст", "но", "то", "на", "ен", "ов", "ни", "ра", "во", "ко",
        "пр", "по", "ор", "ро", "ос", "ть", "ет", "ан", "ре", "ка",
        "ли", "не", "го", "ал", "ве", "ва", "ел", "ом", "те", "ло",
    )

    data class DecodedHeader(
        val charset: Charset,
        val bomSkipBytes: Int,
    )

    fun detect(rawBytes: ByteArray, sampleLimit: Int = 65536): DecodedHeader {
        if (rawBytes.size >= 3 &&
            rawBytes[0] == 0xEF.toByte() &&
            rawBytes[1] == 0xBB.toByte() &&
            rawBytes[2] == 0xBF.toByte()
        ) {
            val valid = isStrictlyValidUtf8(rawBytes, 3, minOf(rawBytes.size, sampleLimit))
            return if (valid) {
                DecodedHeader(StandardCharsets.UTF_8, 3)
            } else {
                DecodedHeader(detectCyrillicFallback(rawBytes, 3), 3)
            }
        }

        if (rawBytes.size >= 2 &&
            rawBytes[0] == 0xFF.toByte() &&
            rawBytes[1] == 0xFE.toByte()
        ) {
            return DecodedHeader(StandardCharsets.UTF_16LE, 2)
        }

        if (rawBytes.size >= 2 &&
            rawBytes[0] == 0xFE.toByte() &&
            rawBytes[1] == 0xFF.toByte()
        ) {
            return DecodedHeader(StandardCharsets.UTF_16BE, 2)
        }

        val prologLen = minOf(rawBytes.size, 512)
        val asciiHeader = String(rawBytes, 0, prologLen, StandardCharsets.ISO_8859_1)
        val declaredName = XML_ENCODING_RE.find(asciiHeader)?.groupValues?.get(1)?.trim()

        val utf8Valid = isStrictlyValidUtf8(rawBytes, 0, minOf(rawBytes.size, sampleLimit))
        val hasHighBytes = hasAnyHighByte(rawBytes, 0, minOf(rawBytes.size, sampleLimit))

        if (!hasHighBytes) {
            return DecodedHeader(StandardCharsets.UTF_8, 0)
        }

        if (declaredName != null) {
            val lower = declaredName.lowercase()
            if (lower == "utf-8" || lower == "utf8") {
                // Critical wild-FB2 guard: header claims UTF-8, verify actual byte sequences!
                return if (utf8Valid) {
                    DecodedHeader(StandardCharsets.UTF_8, 0)
                } else {
                    DecodedHeader(detectCyrillicFallback(rawBytes, 0), 0)
                }
            }
            // If file declares windows-1251/koi8-r, check if bytes are actually valid multi-byte UTF-8
            if (utf8Valid) {
                return DecodedHeader(StandardCharsets.UTF_8, 0)
            }
            val resolved = runCatching { Charset.forName(declaredName) }.getOrNull()
            if (resolved != null) {
                return DecodedHeader(resolved, 0)
            }
        }

        return if (utf8Valid) {
            DecodedHeader(StandardCharsets.UTF_8, 0)
        } else {
            DecodedHeader(detectCyrillicFallback(rawBytes, 0), 0)
        }
    }

    fun isStrictlyValidUtf8(bytes: ByteArray, offset: Int = 0, endExclusive: Int = bytes.size): Boolean {
        var i = offset
        val limit = minOf(endExclusive, bytes.size)
        while (i < limit) {
            val b0 = bytes[i].toInt() and 0xFF
            when {
                b0 < 0x80 -> i += 1
                b0 in 0xC2..0xDF -> {
                    if (i + 1 >= limit) return true // truncated at sample boundary
                    val b1 = bytes[i + 1].toInt() and 0xFF
                    if (b1 and 0xC0 != 0x80) return false
                    i += 2
                }
                b0 in 0xE0..0xEF -> {
                    if (i + 2 >= limit) return true
                    val b1 = bytes[i + 1].toInt() and 0xFF
                    val b2 = bytes[i + 2].toInt() and 0xFF
                    if (b1 and 0xC0 != 0x80 || b2 and 0xC0 != 0x80) return false
                    if (b0 == 0xE0 && b1 < 0xA0) return false
                    if (b0 == 0xED && b1 >= 0xA0) return false
                    i += 3
                }
                b0 in 0xF0..0xF4 -> {
                    if (i + 3 >= limit) return true
                    val b1 = bytes[i + 1].toInt() and 0xFF
                    val b2 = bytes[i + 2].toInt() and 0xFF
                    val b3 = bytes[i + 3].toInt() and 0xFF
                    if (b1 and 0xC0 != 0x80 || b2 and 0xC0 != 0x80 || b3 and 0xC0 != 0x80) return false
                    if (b0 == 0xF0 && b1 < 0x90) return false
                    if (b0 == 0xF4 && b1 >= 0x90) return false
                    i += 4
                }
                else -> return false
            }
        }
        return true
    }

    private fun hasAnyHighByte(bytes: ByteArray, offset: Int, limit: Int): Boolean {
        for (i in offset until minOf(limit, bytes.size)) {
            if ((bytes[i].toInt() and 0x80) != 0) return true
        }
        return false
    }

    private fun detectCyrillicFallback(bytes: ByteArray, offset: Int): Charset {
        val sampleLen = minOf(bytes.size - offset, 16384)
        if (sampleLen <= 0) return Charset.forName("windows-1251")
        val candidates = listOf("windows-1251", "KOI8-R", "IBM866")
            .mapNotNull { runCatching { Charset.forName(it) }.getOrNull() }

        var bestCharset = candidates.first()
        var bestScore = Int.MIN_VALUE

        for (cs in candidates) {
            val text = String(bytes, offset, sampleLen, cs)
            var score = 0
            var prevLower: Char? = null
            for (ch in text) {
                when (ch) {
                    in 'а'..'я', 'ё' -> {
                        score += 3
                        val lower = if (ch == 'ё') 'е' else ch
                        if (prevLower != null && "$prevLower$lower" in RUSSIAN_BIGRAMS) {
                            score += 6
                        }
                        prevLower = lower
                    }
                    in 'А'..'Я', 'Ё' -> {
                        score += 2
                        prevLower = ch.lowercaseChar()
                    }
                    in '\u2500'..'\u259F' -> {
                        // Box-drawing characters indicate wrong Cyrillic codepage (e.g. IBM866/KOI8 mismatch)
                        score -= 8
                        prevLower = null
                    }
                    else -> prevLower = null
                }
            }
            if (score > bestScore) {
                bestScore = score
                bestCharset = cs
            }
        }
        return bestCharset
    }
}

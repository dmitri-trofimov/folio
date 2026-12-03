package dev.vibecoder.folio.core.parser

import java.io.Reader

/**
 * Streaming XML character sanitizer that repairs broken HTML named entities
 * (&nbsp;, &mdash;, &laquo;, &raquo;, &hellip;, etc.), escapes bare '&' characters,
 * and strips illegal XML 1.0 control characters without loading the whole file into a single String.
 */
class XmlEntitySanitizerReader(private val upstream: Reader) : Reader() {

    private val outBuffer = StringBuilder(256)
    private var outPos = 0
    private var eof = false

    override fun read(cbuf: CharArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        var written = 0
        while (written < len) {
            if (outPos < outBuffer.length) {
                val available = outBuffer.length - outPos
                val toCopy = minOf(available, len - written)
                outBuffer.getChars(outPos, outPos + toCopy, cbuf, off + written)
                outPos += toCopy
                written += toCopy
                if (outPos >= outBuffer.length) {
                    outBuffer.setLength(0)
                    outPos = 0
                }
                continue
            }
            if (eof) {
                return if (written == 0) -1 else written
            }
            fillNextChunk()
        }
        return written
    }

    private fun fillNextChunk() {
        val chInt = upstream.read()
        if (chInt == -1) {
            eof = true
            return
        }
        val ch = chInt.toChar()
        if (!isValidXmlChar(ch)) {
            return
        }
        if (ch != '&') {
            outBuffer.append(ch)
            return
        }

        // Read up to 12 characters ahead to inspect entity candidate
        val entityCandidate = StringBuilder(12)
        var foundSemicolon = false
        for (i in 0 until 12) {
            val nextInt = upstream.read()
            if (nextInt == -1) {
                eof = true
                break
            }
            val nextCh = nextInt.toChar()
            if (!isValidXmlChar(nextCh)) continue
            if (nextCh == ';') {
                foundSemicolon = true
                break
            }
            if (nextCh.isLetterOrDigit() || (i == 0 && nextCh == '#')) {
                entityCandidate.append(nextCh)
            } else {
                // Not a valid entity reference — escape bare '&' and emit already read chars + delimiter
                outBuffer.append("&amp;")
                outBuffer.append(entityCandidate)
                if (nextCh == '&') {
                    // Recursively handle adjacent '&' by pushing into sanitizer logic
                    handleTrailingAmpersand()
                } else {
                    outBuffer.append(nextCh)
                }
                return
            }
        }

        val token = entityCandidate.toString()
        if (!foundSemicolon || token.isEmpty()) {
            outBuffer.append("&amp;").append(token)
            return
        }

        when {
            token in XML_STANDARD_ENTITIES -> outBuffer.append('&').append(token).append(';')
            isNumericEntity(token) -> outBuffer.append('&').append(token).append(';')
            HTML_NAMED_ENTITIES.containsKey(token.lowercase()) -> {
                outBuffer.append(HTML_NAMED_ENTITIES.getValue(token.lowercase()))
            }
            else -> outBuffer.append("&amp;").append(token).append(';')
        }
    }

    private fun handleTrailingAmpersand() {
        val sub = StringBuilder(12)
        var semi = false
        for (i in 0 until 12) {
            val n = upstream.read()
            if (n == -1) {
                eof = true
                break
            }
            val c = n.toChar()
            if (!isValidXmlChar(c)) continue
            if (c == ';') {
                semi = true
                break
            }
            if (c.isLetterOrDigit() || (i == 0 && c == '#')) {
                sub.append(c)
            } else {
                outBuffer.append("&amp;").append(sub).append(c)
                return
            }
        }
        val t = sub.toString()
        when {
            semi && (t in XML_STANDARD_ENTITIES || isNumericEntity(t)) -> outBuffer.append('&').append(t).append(';')
            semi && HTML_NAMED_ENTITIES.containsKey(t.lowercase()) -> outBuffer.append(HTML_NAMED_ENTITIES.getValue(t.lowercase()))
            semi -> outBuffer.append("&amp;").append(t).append(';')
            else -> outBuffer.append("&amp;").append(t)
        }
    }

    private fun isValidXmlChar(c: Char): Boolean {
        val code = c.code
        return code == 0x09 || code == 0x0A || code == 0x0D || code in 0x20..0xD7FF || code in 0xE000..0xFFFD
    }

    private fun isNumericEntity(token: String): Boolean {
        if (!token.startsWith('#') || token.length < 2) return false
        return if (token[1] == 'x' || token[1] == 'X') {
            token.length >= 3 && token.substring(2).all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }
        } else {
            token.substring(1).all { it.isDigit() }
        }
    }

    override fun close() {
        upstream.close()
    }

    companion object {
        private val XML_STANDARD_ENTITIES = setOf("amp", "lt", "gt", "quot", "apos")

        private val HTML_NAMED_ENTITIES = mapOf(
            "nbsp" to "\u00A0",
            "mdash" to "\u2014",
            "ndash" to "\u2013",
            "laquo" to "\u00AB",
            "raquo" to "\u00BB",
            "hellip" to "\u2026",
            "bdquo" to "\u201E",
            "ldquo" to "\u201C",
            "rdquo" to "\u201D",
            "lsquo" to "\u2018",
            "rsquo" to "\u2019",
            "copy" to "\u00A9",
            "reg" to "\u00AE",
            "trade" to "\u2122",
            "sect" to "\u00A7",
            "bull" to "\u2022",
            "middot" to "\u00B7",
            "times" to "\u00D7",
            "minus" to "\u2212",
            "shy" to "\u00AD",
            "deg" to "\u00B0",
            "plusmn" to "\u00B1",
            "euro" to "\u20AC",
        )
    }
}

package dev.vibecoder.folio.core.parser

import java.nio.charset.Charset

internal sealed interface HtmlNode {
    data class Text(val text: String) : HtmlNode

    class Element(
        val tag: String,
        val attrs: Map<String, String>,
        val children: MutableList<HtmlNode> = mutableListOf(),
    ) : HtmlNode {
        fun attr(name: String): String? {
            attrs[name]?.let { return it }
            val lower = name.lowercase()
            attrs[lower]?.let { return it }
            for ((k, v) in attrs) {
                if (k.equals(name, ignoreCase = true) || k.substringAfterLast(':').equals(lower, ignoreCase = true)) {
                    return v
                }
            }
            return null
        }

        val id: String?
            get() = attr("id")?.trim()?.takeIf { it.isNotEmpty() }
                ?: if (tag == "a") attr("name")?.trim()?.takeIf { it.isNotEmpty() } else null

        val classes: Set<String> by lazy(LazyThreadSafetyMode.NONE) {
            val raw = attr("class")?.trim().orEmpty()
            if (raw.isEmpty()) {
                emptySet()
            } else {
                raw.split(WHITESPACE_REGEX).filter { it.isNotEmpty() }.mapTo(LinkedHashSet()) { it.lowercase() }
            }
        }

        val epubTypes: Set<String> by lazy(LazyThreadSafetyMode.NONE) {
            val raw = buildString {
                attr("epub:type")?.let { append(it).append(' ') }
                attr("role")?.let { append(it) }
            }.trim()
            if (raw.isEmpty()) {
                emptySet()
            } else {
                raw.split(WHITESPACE_REGEX).filter { it.isNotEmpty() }.mapTo(LinkedHashSet()) { it.lowercase() }
            }
        }

        fun plainText(): String {
            val sb = StringBuilder()
            appendPlain(this, sb)
            return sb.toString()
        }

        private fun appendPlain(node: HtmlNode, sb: StringBuilder) {
            when (node) {
                is Text -> sb.append(node.text)
                is Element -> {
                    if (node.tag == "script" || node.tag == "style") return
                    if (node.tag == "br") {
                        sb.append('\n')
                        return
                    }
                    for (child in node.children) {
                        appendPlain(child, sb)
                    }
                }
            }
        }
    }

    companion object {
        private val WHITESPACE_REGEX = Regex("\\s+")
    }
}

/**
 * Zero-dependency lenient XHTML / HTML5 parser tailored for wild EPUB 2 & EPUB 3 content documents.
 * Tolerates `<!DOCTYPE ...>`, unclosed HTML void elements (`<br>`, `<img>`, `<hr>`, `<meta>`, `<link>`),
 * boolean attributes, implicit `<p>` / `<li>` / `<td>` / `<tr>` tag closures, raw `<style>` / `<script>` blocks,
 * and HTML5 named & numeric character entities.
 */
internal object EpubHtmlParser {

    private val VOID_TAGS = setOf(
        "area", "base", "br", "col", "embed", "hr", "img", "input",
        "link", "meta", "param", "source", "track", "wbr",
    )

    private val P_CLOSING_BLOCK_TAGS = setOf(
        "address", "article", "aside", "blockquote", "details", "div", "dl",
        "fieldset", "figcaption", "figure", "footer", "form", "h1", "h2", "h3",
        "h4", "h5", "h6", "header", "hgroup", "hr", "main", "nav", "ol", "p",
        "pre", "section", "table", "ul",
    )

    fun decodeHtmlBytes(bytes: ByteArray): String {
        val detected = WildCharsetDetector.detect(bytes)
        val asciiHead = String(
            bytes,
            detected.bomSkipBytes,
            minOf(1024, (bytes.size - detected.bomSkipBytes).coerceAtLeast(0)),
            Charsets.ISO_8859_1,
        )
        val metaCharset = extractHtmlMetaCharset(asciiHead)
        val effectiveCharset = if (detected.bomSkipBytes == 0 && metaCharset != null) {
            // Still guard against UTF-8 misdeclaration on high-byte Cyrillic HTML
            if (metaCharset == Charsets.UTF_8) detected.charset else metaCharset
        } else {
            detected.charset
        }
        return String(bytes, detected.bomSkipBytes, bytes.size - detected.bomSkipBytes, effectiveCharset)
    }

    private fun extractHtmlMetaCharset(head: String): Charset? {
        val direct = META_CHARSET_REGEX.find(head)?.groupValues?.getOrNull(1)
            ?: CONTENT_TYPE_CHARSET_REGEX.find(head)?.groupValues?.getOrNull(1)
            ?: return null
        return runCatching { Charset.forName(direct.trim()) }.getOrNull()
    }

    fun parseDocument(bytes: ByteArray): HtmlNode.Element = parse(decodeHtmlBytes(bytes))

    fun parse(html: String): HtmlNode.Element {
        val root = HtmlNode.Element(tag = "#document", attrs = emptyMap())
        val stack = ArrayList<HtmlNode.Element>(16)
        stack.add(root)

        val len = html.length
        var i = 0

        while (i < len) {
            val lt = html.indexOf('<', i)
            if (lt < 0) {
                val tail = decodeEntities(html.substring(i))
                if (tail.isNotEmpty()) stack.last().children.add(HtmlNode.Text(tail))
                break
            }
            if (lt > i) {
                val chunk = decodeEntities(html.substring(i, lt))
                if (chunk.isNotEmpty()) stack.last().children.add(HtmlNode.Text(chunk))
            }

            if (lt + 1 >= len) {
                stack.last().children.add(HtmlNode.Text("<"))
                break
            }

            // 1. Comment <!-- ... -->
            if (html.startsWith("<!--", lt)) {
                val endComment = html.indexOf("-->", lt + 4)
                i = if (endComment >= 0) endComment + 3 else len
                continue
            }

            // 2. CDATA <![CDATA[ ... ]]>
            if (html.startsWith("<![CDATA[", lt, ignoreCase = true)) {
                val endCdata = html.indexOf("]]>", lt + 9)
                val content = if (endCdata >= 0) html.substring(lt + 9, endCdata) else html.substring(lt + 9)
                if (content.isNotEmpty()) stack.last().children.add(HtmlNode.Text(content))
                i = if (endCdata >= 0) endCdata + 3 else len
                continue
            }

            // 3. Processing instruction <?xml ... ?>
            if (html[lt + 1] == '?') {
                val endPi = html.indexOf("?>", lt + 2)
                i = if (endPi >= 0) endPi + 2 else (html.indexOf('>', lt + 2).let { if (it >= 0) it + 1 else len })
                continue
            }

            // 4. DOCTYPE or other declaration <!DOCTYPE ... > (handling internal '[' ... ']' subsets)
            if (html[lt + 1] == '!') {
                i = skipDeclaration(html, lt + 2)
                continue
            }

            // 5. Closing tag </tag>
            if (html[lt + 1] == '/') {
                val gt = html.indexOf('>', lt + 2)
                if (gt < 0) break
                val rawName = html.substring(lt + 2, gt).trim()
                val closeTag = normalizeTagName(rawName)
                if (closeTag.isNotEmpty()) {
                    var matchIdx = -1
                    for (sIdx in stack.lastIndex downTo 1) {
                        if (stack[sIdx].tag == closeTag) {
                            matchIdx = sIdx
                            break
                        }
                    }
                    if (matchIdx >= 1) {
                        while (stack.size > matchIdx) {
                            stack.removeAt(stack.lastIndex)
                        }
                    }
                }
                i = gt + 1
                continue
            }

            // 6. Opening tag <tag attr="val" ...>
            val firstCh = html[lt + 1]
            if (!firstCh.isLetter()) {
                stack.last().children.add(HtmlNode.Text("<"))
                i = lt + 1
                continue
            }

            val parsedTag = parseStartTag(html, lt + 1)
            if (parsedTag == null) {
                stack.last().children.add(HtmlNode.Text("<"))
                i = lt + 1
                continue
            }

            val tag = parsedTag.tag
            i = parsedTag.nextIndex

            // Handle implicit HTML auto-closures so unclosed <p>, <li>, <td>, <tr> don't nest infinitely
            autoCloseOpenPeers(stack, tag)

            val element = HtmlNode.Element(tag = tag, attrs = parsedTag.attrs)
            stack.last().children.add(element)

            if (parsedTag.selfClosing || tag in VOID_TAGS) {
                continue
            }

            // Raw text elements: <style> and <script>
            if (tag == "style" || tag == "script") {
                val closeSeq = "</$tag"
                val closePos = html.indexOf(closeSeq, i, ignoreCase = true)
                if (closePos >= 0) {
                    val rawBody = html.substring(i, closePos)
                    if (rawBody.isNotEmpty()) {
                        element.children.add(HtmlNode.Text(rawBody))
                    }
                    val closeGt = html.indexOf('>', closePos + closeSeq.length)
                    i = if (closeGt >= 0) closeGt + 1 else len
                } else {
                    val rawBody = html.substring(i)
                    if (rawBody.isNotEmpty()) element.children.add(HtmlNode.Text(rawBody))
                    i = len
                }
                continue
            }

            stack.add(element)
        }

        return root
    }

    private fun autoCloseOpenPeers(stack: MutableList<HtmlNode.Element>, incomingTag: String) {
        if (incomingTag in P_CLOSING_BLOCK_TAGS) {
            for (sIdx in stack.lastIndex downTo 1) {
                val open = stack[sIdx].tag
                if (open == "p") {
                    while (stack.size > sIdx) stack.removeAt(stack.lastIndex)
                    break
                }
                if (open == "td" || open == "th" || open == "blockquote" || open == "aside" || open == "body") {
                    break
                }
            }
        }
        when (incomingTag) {
            "li" -> popIfOpenBeforeBoundary(stack, setOf("li"), setOf("ul", "ol", "nav", "body"))
            "dt", "dd" -> popIfOpenBeforeBoundary(stack, setOf("dt", "dd"), setOf("dl", "body"))
            "td", "th" -> popIfOpenBeforeBoundary(stack, setOf("td", "th"), setOf("tr", "table", "thead", "tbody", "tfoot"))
            "tr" -> popIfOpenBeforeBoundary(stack, setOf("tr", "td", "th"), setOf("table", "thead", "tbody", "tfoot"))
            "thead", "tbody", "tfoot" -> popIfOpenBeforeBoundary(stack, setOf("thead", "tbody", "tfoot", "tr", "td", "th"), setOf("table"))
        }
    }

    private fun popIfOpenBeforeBoundary(
        stack: MutableList<HtmlNode.Element>,
        targets: Set<String>,
        boundaries: Set<String>,
    ) {
        for (sIdx in stack.lastIndex downTo 1) {
            val open = stack[sIdx].tag
            if (open in boundaries) return
            if (open in targets) {
                while (stack.size > sIdx) stack.removeAt(stack.lastIndex)
                return
            }
        }
    }

    private data class ParsedStartTag(
        val tag: String,
        val attrs: Map<String, String>,
        val selfClosing: Boolean,
        val nextIndex: Int,
    )

    private fun parseStartTag(html: String, startAfterLt: Int): ParsedStartTag? {
        val len = html.length
        var p = startAfterLt
        while (p < len && !html[p].isWhitespace() && html[p] != '>' && html[p] != '/') {
            p++
        }
        val rawTag = html.substring(startAfterLt, p)
        val tag = normalizeTagName(rawTag)
        if (tag.isEmpty()) return null

        var attrs: LinkedHashMap<String, String>? = null
        var selfClosing = false

        while (p < len) {
            while (p < len && html[p].isWhitespace()) p++
            if (p >= len) return null
            val ch = html[p]
            if (ch == '>') {
                return ParsedStartTag(tag, attrs ?: emptyMap(), selfClosing, p + 1)
            }
            if (ch == '/') {
                selfClosing = true
                p++
                if (p < len && html[p] == '>') {
                    return ParsedStartTag(tag, attrs ?: emptyMap(), true, p + 1)
                }
                continue
            }

            // Attribute name
            val nameStart = p
            while (p < len && !html[p].isWhitespace() && html[p] != '=' && html[p] != '>' && html[p] != '/') {
                p++
            }
            val attrName = html.substring(nameStart, p).trim().lowercase()
            while (p < len && html[p].isWhitespace()) p++

            var attrVal = ""
            if (p < len && html[p] == '=') {
                p++
                while (p < len && html[p].isWhitespace()) p++
                if (p < len) {
                    val q = html[p]
                    if (q == '"' || q == '\'') {
                        p++
                        val valStart = p
                        val endQ = html.indexOf(q, p)
                        if (endQ >= 0) {
                            attrVal = decodeEntities(html.substring(valStart, endQ))
                            p = endQ + 1
                        } else {
                            attrVal = decodeEntities(html.substring(valStart))
                            p = len
                        }
                    } else {
                        val valStart = p
                        while (p < len && !html[p].isWhitespace() && html[p] != '>') {
                            if (html[p] == '/' && p + 1 < len && html[p + 1] == '>') break
                            p++
                        }
                        attrVal = decodeEntities(html.substring(valStart, p))
                    }
                }
            }
            if (attrName.isNotEmpty()) {
                val map = attrs ?: LinkedHashMap<String, String>(4).also { attrs = it }
                map[attrName] = attrVal
            }
        }
        return ParsedStartTag(tag, attrs ?: emptyMap(), selfClosing, len)
    }

    private fun skipDeclaration(html: String, start: Int): Int {
        val len = html.length
        var p = start
        var bracketDepth = 0
        var quote: Char = '\u0000'
        while (p < len) {
            val c = html[p]
            if (quote != '\u0000') {
                if (c == quote) quote = '\u0000'
            } else {
                when (c) {
                    '"', '\'' -> quote = c
                    '[' -> bracketDepth++
                    ']' -> if (bracketDepth > 0) bracketDepth--
                    '>' -> if (bracketDepth == 0) return p + 1
                }
            }
            p++
        }
        return len
    }

    private fun normalizeTagName(raw: String): String {
        val clean = raw.trim().substringBefore(' ').substringBefore('/')
        val local = clean.substringAfterLast(':')
        return local.lowercase()
    }

    fun decodeEntities(input: String): String {
        if (!input.contains('&')) return input
        val len = input.length
        val sb = StringBuilder(len)
        var i = 0
        while (i < len) {
            val c = input[i]
            if (c != '&') {
                sb.append(c)
                i++
                continue
            }
            val semi = input.indexOf(';', i + 1)
            if (semi < 0 || semi - i > 14) {
                sb.append('&')
                i++
                continue
            }
            val entity = input.substring(i + 1, semi)
            val resolved = resolveEntity(entity)
            if (resolved != null) {
                sb.append(resolved)
                i = semi + 1
            } else {
                sb.append('&')
                i++
            }
        }
        return sb.toString()
    }

    private fun resolveEntity(entity: String): String? {
        if (entity.isEmpty()) return null
        if (entity[0] == '#') {
            val codePoint = if (entity.length > 2 && (entity[1] == 'x' || entity[1] == 'X')) {
                entity.substring(2).toIntOrNull(16)
            } else {
                entity.substring(1).toIntOrNull(10)
            } ?: return null
            if (codePoint <= 0 || codePoint > 0x10FFFF || codePoint in 0xD800..0xDFFF) return null
            return String(Character.toChars(codePoint))
        }
        NAMED_ENTITIES[entity]?.let { return it }
        NAMED_ENTITIES[entity.lowercase()]?.let { return it }
        return null
    }

    private val META_CHARSET_REGEX = Regex("""<meta\b[^>]*?\bcharset\s*=\s*["']?\s*([A-Za-z0-9._\-]+)""", RegexOption.IGNORE_CASE)
    private val CONTENT_TYPE_CHARSET_REGEX = Regex("""charset\s*=\s*([A-Za-z0-9._\-]+)""", RegexOption.IGNORE_CASE)

    private val NAMED_ENTITIES: Map<String, String> = mapOf(
        "amp" to "&",
        "lt" to "<",
        "gt" to ">",
        "quot" to "\"",
        "apos" to "'",
        "nbsp" to "\u00A0",
        "ensp" to "\u2002",
        "emsp" to "\u2003",
        "thinsp" to "\u2009",
        "shy" to "\u00AD",
        "zwj" to "\u200D",
        "zwnj" to "\u200C",
        "mdash" to "\u2014",
        "ndash" to "\u2013",
        "minus" to "\u2212",
        "hyphen" to "\u2010",
        "hellip" to "\u2026",
        "laquo" to "\u00AB",
        "raquo" to "\u00BB",
        "lsaquo" to "\u2039",
        "rsaquo" to "\u203A",
        "ldquo" to "\u201C",
        "rdquo" to "\u201D",
        "bdquo" to "\u201E",
        "lsquo" to "\u2018",
        "rsquo" to "\u2019",
        "sbquo" to "\u201A",
        "prime" to "\u2032",
        "Prime" to "\u2033",
        "bull" to "\u2022",
        "middot" to "\u00B7",
        "sect" to "\u00A7",
        "para" to "\u00B6",
        "dagger" to "\u2020",
        "Dagger" to "\u2021",
        "copy" to "\u00A9",
        "reg" to "\u00AE",
        "trade" to "\u2122",
        "deg" to "\u00B0",
        "plusmn" to "\u00B1",
        "times" to "\u00D7",
        "divide" to "\u00F7",
        "frac12" to "\u00BD",
        "frac14" to "\u00BC",
        "frac34" to "\u00BE",
        "euro" to "\u20AC",
        "pound" to "\u00A3",
        "yen" to "\u00A5",
        "cent" to "\u00A2",
        "numero" to "\u2116",
        "larr" to "\u2190",
        "uarr" to "\u2191",
        "rarr" to "\u2192",
        "darr" to "\u2193",
        "harr" to "\u2194",
        "crarr" to "\u21B5",
    )
}

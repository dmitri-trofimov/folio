package dev.vibecoder.folio.core.parser

import dev.vibecoder.folio.core.domain.BlockTextAlignment
import dev.vibecoder.folio.core.domain.BlockTypographyOverride

internal data class CssFontFaceDecl(
    val family: String,
    val sources: List<String>,
    val bold: Boolean,
    val italic: Boolean,
)

internal data class ComputedElementStyle(
    val fontFamily: String? = null,
    val bold: Boolean? = null,
    val italic: Boolean? = null,
    val underline: Boolean = false,
    val strikethrough: Boolean = false,
    val monospace: Boolean = false,
    val uppercase: Boolean = false,
    val sub: Boolean = false,
    val sup: Boolean = false,
    val displayNone: Boolean = false,
    val pageBreakBefore: Boolean = false,
    val textAlign: BlockTextAlignment = BlockTextAlignment.DEFAULT,
    val fontScale: Float? = null,
    val lineHeightMultiplier: Float? = null,
    val firstLineIndentEm: Float? = null,
    val topMarginEm: Float? = null,
    val bottomMarginEm: Float? = null,
) {
    fun toBlockTypographyOverride(embeddedFamiliesLower: Set<String>): BlockTypographyOverride? {
        val resolvedFamily = fontFamily?.takeIf { it.lowercase() in embeddedFamiliesLower }
        val hasAny = resolvedFamily != null ||
            textAlign != BlockTextAlignment.DEFAULT ||
            fontScale != null ||
            lineHeightMultiplier != null ||
            firstLineIndentEm != null ||
            topMarginEm != null ||
            bottomMarginEm != null
        if (!hasAny) return null
        return BlockTypographyOverride(
            fontFamily = resolvedFamily,
            textAlign = textAlign,
            fontScale = fontScale,
            lineHeightMultiplier = lineHeightMultiplier,
            firstLineIndentEm = firstLineIndentEm,
            topMarginEm = topMarginEm,
            bottomMarginEm = bottomMarginEm,
        )
    }
}

/**
 * Lightweight CSS stylesheet and inline `style="..."` parser for EPUB 2 & EPUB 3 typography.
 * Extracts `@font-face` declarations, block alignment, first-line indents, relative font scales,
 * line heights, vertical scene-break margins, and semantic inline styles (bold/italic/underline/code)
 * while deliberately ignoring publisher foreground/background colors so Folio's reader palettes
 * (Sepia, Dark OLED, E-Ink, Custom) remain 100% high-contrast and night-safe.
 */
internal class EpubCssStylesheet(
    val fontFaces: List<CssFontFaceDecl>,
    private val rules: List<CssRule>,
) {
    data class SimpleSelector(
        val tag: String?,
        val id: String?,
        val classes: List<String>,
    )

    data class CompoundSelector(
        val parts: List<SimpleSelector>,
        val directChildFlags: List<Boolean>,
        val specificity: Int,
    )

    data class CssRule(
        val selector: CompoundSelector,
        val declarations: Map<String, String>,
        val order: Int,
    )

    fun computeBodyDefaults(embeddedFamiliesLower: Set<String>): ComputedElementStyle {
        val fakeBody = HtmlNode.Element("body", emptyMap())
        val fakeP = HtmlNode.Element("p", emptyMap())
        val bodyStyle = computeForElement(fakeBody, emptyList())
        val pStyle = computeForElement(fakeP, listOf(fakeBody))
        val mergedFamily = (pStyle.fontFamily ?: bodyStyle.fontFamily)
            ?.takeIf { it.lowercase() in embeddedFamiliesLower }
        return ComputedElementStyle(
            fontFamily = mergedFamily,
            textAlign = if (pStyle.textAlign != BlockTextAlignment.DEFAULT) pStyle.textAlign else bodyStyle.textAlign,
            lineHeightMultiplier = pStyle.lineHeightMultiplier ?: bodyStyle.lineHeightMultiplier,
            firstLineIndentEm = pStyle.firstLineIndentEm,
        )
    }

    fun computeHeadingDefaultFont(embeddedFamiliesLower: Set<String>): String? {
        val fakeBody = HtmlNode.Element("body", emptyMap())
        for (hTag in listOf("h1", "h2", "h3")) {
            val hStyle = computeForElement(HtmlNode.Element(hTag, emptyMap()), listOf(fakeBody))
            val fam = hStyle.fontFamily?.takeIf { it.lowercase() in embeddedFamiliesLower }
            if (fam != null) return fam
        }
        return null
    }

    fun computeForElement(
        element: HtmlNode.Element,
        ancestors: List<HtmlNode.Element>,
    ): ComputedElementStyle {
        val matched = ArrayList<CssRule>(8)
        for (i in rules.indices) {
            val rule = rules[i]
            if (matchesSelector(rule.selector, element, ancestors)) {
                matched.add(rule)
            }
        }
        matched.sortWith(compareBy<CssRule> { it.selector.specificity }.thenBy { it.order })

        val mergedProps = LinkedHashMap<String, String>(12)
        val importantProps = HashSet<String>(4)

        fun applyDeclMap(decls: Map<String, String>, isInline: Boolean) {
            for ((k, rawVal) in decls) {
                val isImp = isInline || rawVal.contains("!important", ignoreCase = true)
                val cleanVal = rawVal.replace(IMPORTANT_REGEX, "").trim()
                if (cleanVal.isEmpty()) continue
                if (isImp || k !in importantProps) {
                    mergedProps[k] = cleanVal
                    if (isImp) importantProps.add(k)
                }
            }
        }

        for (rule in matched) {
            applyDeclMap(rule.declarations, isInline = false)
        }
        element.attr("style")?.takeIf { it.isNotBlank() }?.let { inlineCss ->
            applyDeclMap(EpubCssEngine.parseDeclarations(inlineCss), isInline = true)
        }
        // Legacy HTML align="center|right|left|justify" attribute support
        if ("text-align" !in mergedProps) {
            element.attr("align")?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }?.let {
                mergedProps["text-align"] = it
            }
        }

        return EpubCssEngine.buildComputedStyle(mergedProps)
    }

    private fun matchesSelector(
        sel: CompoundSelector,
        element: HtmlNode.Element,
        ancestors: List<HtmlNode.Element>,
    ): Boolean {
        val parts = sel.parts
        if (parts.isEmpty()) return false
        if (!matchesSimple(parts.last(), element)) return false
        if (parts.size == 1) return true

        var ancIdx = ancestors.lastIndex
        for (pIdx in parts.lastIndex - 1 downTo 0) {
            val mustBeDirect = sel.directChildFlags.getOrElse(pIdx) { false }
            val targetSimple = parts[pIdx]
            if (mustBeDirect) {
                if (ancIdx < 0 || !matchesSimple(targetSimple, ancestors[ancIdx])) return false
                ancIdx--
            } else {
                var found = false
                while (ancIdx >= 0) {
                    val cand = ancestors[ancIdx]
                    ancIdx--
                    if (matchesSimple(targetSimple, cand)) {
                        found = true
                        break
                    }
                }
                if (!found) return false
            }
        }
        return true
    }

    private fun matchesSimple(simple: SimpleSelector, el: HtmlNode.Element): Boolean {
        if (simple.tag != null && simple.tag != "*" && simple.tag != el.tag) return false
        if (simple.id != null && !simple.id.equals(el.id, ignoreCase = true)) return false
        if (simple.classes.isNotEmpty()) {
            val elClasses = el.classes
            for (c in simple.classes) {
                if (c !in elClasses) return false
            }
        }
        return true
    }

    companion object {
        val EMPTY = EpubCssStylesheet(emptyList(), emptyList())
        private val IMPORTANT_REGEX = Regex("""!\s*important""", RegexOption.IGNORE_CASE)
    }
}

internal object EpubCssEngine {

    private val COMMENT_REGEX = Regex("""/\*[\s\S]*?\*/""")
    private val URL_TOKEN_REGEX = Regex("""url\(\s*(['"]?)([^)'"]+)\1\s*\)""", RegexOption.IGNORE_CASE)
    private val MONOSPACE_FAMILIES = setOf(
        "monospace", "courier", "courier new", "consolas", "menlo", "monaco",
        "fira code", "jetbrains mono", "source code pro", "ubuntu mono", "inconsolata",
    )
    private val GENERIC_FAMILIES = setOf("serif", "sans-serif", "monospace", "cursive", "fantasy", "system-ui", "inherit", "initial")

    fun parseStylesheets(
        cssSources: List<Pair<String, String>>,
        resolveImportCss: ((basePath: String, importHref: String) -> String?)? = null,
    ): EpubCssStylesheet {
        if (cssSources.isEmpty()) return EpubCssStylesheet.EMPTY
        val fontFaces = mutableListOf<CssFontFaceDecl>()
        val rules = mutableListOf<EpubCssStylesheet.CssRule>()
        var ruleOrder = 0
        val visitedImports = HashSet<String>()

        fun parseSingleCss(basePath: String, rawCss: String, depth: Int) {
            if (depth > 4) return
            val stripped = COMMENT_REGEX.replace(rawCss, " ")
            var i = 0
            val len = stripped.length
            while (i < len) {
                while (i < len && stripped[i].isWhitespace()) i++
                if (i >= len) break

                if (stripped[i] == '@') {
                    val headerStart = i
                    val semi = stripped.indexOf(';', i)
                    val openBrace = stripped.indexOf('{', i)

                    // Statement @-rule like @import or @charset
                    if (semi >= 0 && (openBrace < 0 || semi < openBrace)) {
                        val stmt = stripped.substring(headerStart, semi).trim()
                        if (stmt.startsWith("@import", ignoreCase = true) && resolveImportCss != null) {
                            val importTarget = extractImportUrl(stmt)
                            if (!importTarget.isNullOrBlank()) {
                                val resolvedPath = OpcPathNormalizer.resolve(basePath, importTarget)
                                if (visitedImports.add(resolvedPath)) {
                                    resolveImportCss(basePath, importTarget)?.let { importedCss ->
                                        parseSingleCss(resolvedPath, importedCss, depth + 1)
                                    }
                                }
                            }
                        }
                        i = semi + 1
                        continue
                    }

                    if (openBrace < 0) break
                    val atHeader = stripped.substring(headerStart, openBrace).trim()
                    val closeBrace = findMatchingBrace(stripped, openBrace)
                    val blockBody = stripped.substring(openBrace + 1, closeBrace)
                    i = (closeBrace + 1).coerceAtMost(len)

                    when {
                        atHeader.startsWith("@font-face", ignoreCase = true) -> {
                            parseFontFace(basePath, blockBody)?.let { fontFaces += it }
                        }
                        atHeader.startsWith("@media", ignoreCase = true) -> {
                            val lowerMedia = atHeader.lowercase()
                            val isApplicable = !lowerMedia.contains("print") &&
                                !lowerMedia.contains("speech") &&
                                !lowerMedia.contains("aural")
                            if (isApplicable) {
                                parseSingleCss(basePath, blockBody, depth + 1)
                            }
                        }
                    }
                    continue
                }

                val openBrace = stripped.indexOf('{', i)
                if (openBrace < 0) break
                val selectorGroup = stripped.substring(i, openBrace).trim()
                val closeBrace = findMatchingBrace(stripped, openBrace)
                val declText = stripped.substring(openBrace + 1, closeBrace)
                i = (closeBrace + 1).coerceAtMost(len)

                val decls = parseDeclarations(declText)
                if (decls.isNotEmpty() && selectorGroup.isNotEmpty()) {
                    for (rawSel in selectorGroup.split(',')) {
                        val parsedSel = parseCompoundSelector(rawSel) ?: continue
                        rules += EpubCssStylesheet.CssRule(
                            selector = parsedSel,
                            declarations = decls,
                            order = ruleOrder++,
                        )
                    }
                }
            }
        }

        for ((basePath, cssText) in cssSources) {
            parseSingleCss(basePath, cssText, depth = 0)
        }
        return EpubCssStylesheet(fontFaces = fontFaces, rules = rules)
    }

    private fun extractImportUrl(stmt: String): String? {
        URL_TOKEN_REGEX.find(stmt)?.groupValues?.getOrNull(2)?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        val q1 = stmt.indexOfAny(charArrayOf('"', '\''))
        if (q1 >= 0) {
            val qCh = stmt[q1]
            val q2 = stmt.indexOf(qCh, q1 + 1)
            if (q2 > q1 + 1) return stmt.substring(q1 + 1, q2).trim()
        }
        return null
    }

    private fun parseFontFace(basePath: String, body: String): CssFontFaceDecl? {
        val decls = parseDeclarations(body)
        val rawFamily = decls["font-family"]?.let { cleanFontFamilyName(it.substringBefore(',')) } ?: return null
        if (rawFamily.isEmpty()) return null
        val srcRaw = decls["src"] ?: return null
        val resolvedUrls = URL_TOKEN_REGEX.findAll(srcRaw)
            .map { it.groupValues[2].trim().substringBefore('#').substringBefore('?') }
            .filter { it.isNotEmpty() && !it.startsWith("data:", ignoreCase = true) && !it.startsWith("local(", ignoreCase = true) }
            .map { OpcPathNormalizer.resolve(basePath, urlDecodePath(it)) }
            .toList()
        if (resolvedUrls.isEmpty()) return null

        val weightVal = decls["font-weight"]?.lowercase().orEmpty()
        val bold = weightVal.contains("bold") || (weightVal.toIntOrNull()?.let { it >= 600 } == true)
        val styleVal = decls["font-style"]?.lowercase().orEmpty()
        val italic = styleVal.contains("italic") || styleVal.contains("oblique")
        return CssFontFaceDecl(
            family = rawFamily,
            sources = resolvedUrls,
            bold = bold,
            italic = italic,
        )
    }

    private fun findMatchingBrace(s: String, openIdx: Int): Int {
        var depth = 0
        var quote = '\u0000'
        for (idx in openIdx until s.length) {
            val c = s[idx]
            if (quote != '\u0000') {
                if (c == quote) quote = '\u0000'
            } else {
                when (c) {
                    '"', '\'' -> quote = c
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth <= 0) return idx
                    }
                }
            }
        }
        return s.length
    }

    private fun parseCompoundSelector(raw: String): EpubCssStylesheet.CompoundSelector? {
        // Strip pseudo-elements; ignore rules with pseudo-classes like :hover / :before / :after that generate content
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.contains(":before", true) || trimmed.contains(":after", true) || trimmed.contains(":hover", true)) {
            return null
        }
        val cleaned = trimmed
            .replace(ATTR_SELECTOR_REGEX, "")
            .replace(PSEUDO_CLASS_REGEX, "")
            .replace(">", " > ")
            .trim()
        if (cleaned.isEmpty()) return null
        if (cleaned.contains('+') || cleaned.contains('~')) return null

        val tokens = cleaned.split(WHITESPACE_REGEX).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return null

        val parts = ArrayList<EpubCssStylesheet.SimpleSelector>(tokens.size)
        val directFlags = ArrayList<Boolean>(tokens.size)
        var nextIsDirect = false
        var idCount = 0
        var classCount = 0
        var tagCount = 0

        for (tok in tokens) {
            if (tok == ">") {
                nextIsDirect = true
                continue
            }
            val simple = parseSimpleSelector(tok) ?: return null
            if (parts.isNotEmpty()) {
                directFlags.add(nextIsDirect)
            }
            nextIsDirect = false
            parts.add(simple)
            if (simple.id != null) idCount++
            classCount += simple.classes.size
            if (simple.tag != null && simple.tag != "*") tagCount++
        }
        if (parts.isEmpty()) return null
        val specificity = idCount * 10_000 + classCount * 100 + tagCount
        return EpubCssStylesheet.CompoundSelector(
            parts = parts,
            directChildFlags = directFlags,
            specificity = specificity,
        )
    }

    private fun parseSimpleSelector(token: String): EpubCssStylesheet.SimpleSelector? {
        var tag: String? = null
        var id: String? = null
        val classes = mutableListOf<String>()

        var i = 0
        val len = token.length
        while (i < len) {
            val ch = token[i]
            when (ch) {
                '.' -> {
                    i++
                    val start = i
                    while (i < len && token[i] != '.' && token[i] != '#') i++
                    val cls = token.substring(start, i).lowercase()
                    if (cls.isNotEmpty()) classes += cls
                }
                '#' -> {
                    i++
                    val start = i
                    while (i < len && token[i] != '.' && token[i] != '#') i++
                    val parsedId = token.substring(start, i)
                    if (parsedId.isNotEmpty()) id = parsedId
                }
                else -> {
                    val start = i
                    while (i < len && token[i] != '.' && token[i] != '#') i++
                    val parsedTag = token.substring(start, i).substringAfterLast('|').lowercase()
                    if (parsedTag.isNotEmpty()) tag = parsedTag
                }
            }
        }
        if (tag == null && id == null && classes.isEmpty()) return null
        return EpubCssStylesheet.SimpleSelector(tag = tag, id = id, classes = classes)
    }

    fun parseDeclarations(cssBlock: String): Map<String, String> {
        val map = LinkedHashMap<String, String>(8)
        var start = 0
        var parenDepth = 0
        var quote = '\u0000'
        for (i in 0..cssBlock.length) {
            val atEnd = i == cssBlock.length
            val ch = if (atEnd) ';' else cssBlock[i]
            if (!atEnd) {
                if (quote != '\u0000') {
                    if (ch == quote) quote = '\u0000'
                    continue
                }
                if (ch == '"' || ch == '\'') {
                    quote = ch
                    continue
                }
                if (ch == '(') {
                    parenDepth++
                    continue
                }
                if (ch == ')') {
                    if (parenDepth > 0) parenDepth--
                    continue
                }
            }
            if (ch == ';' && parenDepth == 0) {
                val entry = cssBlock.substring(start, i).trim()
                start = i + 1
                val colon = entry.indexOf(':')
                if (colon > 0) {
                    val prop = entry.substring(0, colon).trim().lowercase()
                    val value = entry.substring(colon + 1).trim()
                    if (prop.isNotEmpty() && value.isNotEmpty()) {
                        expandShorthandInto(prop, value, map)
                    }
                }
            }
        }
        return map
    }

    private fun expandShorthandInto(prop: String, value: String, out: MutableMap<String, String>) {
        if (prop == "margin") {
            val isImp = value.contains("!important", ignoreCase = true)
            val suffix = if (isImp) " !important" else ""
            val clean = value.replace(IMPORTANT_STRIP_REGEX, "").trim()
            val parts = clean.split(WHITESPACE_REGEX).filter { it.isNotEmpty() }
            val (top, bottom) = when (parts.size) {
                1 -> parts[0] to parts[0]
                2 -> parts[0] to parts[0]
                3 -> parts[0] to parts[2]
                4 -> parts[0] to parts[2]
                else -> return
            }
            out["margin-top"] = top + suffix
            out["margin-bottom"] = bottom + suffix
            return
        }
        out[prop] = value
    }

    fun buildComputedStyle(props: Map<String, String>): ComputedElementStyle {
        if (props.isEmpty()) return ComputedElementStyle()

        var fontFamily: String? = null
        var monospace = false
        props["font-family"]?.let { rawFam ->
            val candidates = rawFam.split(',').map { cleanFontFamilyName(it) }.filter { it.isNotEmpty() }
            if (candidates.any { it.lowercase() in MONOSPACE_FAMILIES }) {
                monospace = true
            }
            fontFamily = candidates.firstOrNull { it.lowercase() !in GENERIC_FAMILIES && it.lowercase() !in MONOSPACE_FAMILIES }
        }

        val bold: Boolean? = props["font-weight"]?.lowercase()?.let { w ->
            when {
                w == "normal" || w == "lighter" -> false
                w == "bold" || w == "bolder" -> true
                else -> w.toIntOrNull()?.let { it >= 600 }
            }
        }
        val italic: Boolean? = props["font-style"]?.lowercase()?.let { s ->
            when {
                s == "normal" -> false
                s.contains("italic") || s.contains("oblique") -> true
                else -> null
            }
        }

        val deco = (props["text-decoration"].orEmpty() + " " + props["text-decoration-line"].orEmpty()).lowercase()
        val underline = deco.contains("underline")
        val strikethrough = deco.contains("line-through")

        val uppercase = props["text-transform"]?.equals("uppercase", ignoreCase = true) == true ||
            props["font-variant"]?.contains("small-caps", ignoreCase = true) == true

        val vAlign = props["vertical-align"]?.lowercase().orEmpty()
        val sub = vAlign == "sub"
        val sup = vAlign == "super"

        val displayNone = props["display"]?.equals("none", ignoreCase = true) == true ||
            props["visibility"]?.equals("hidden", ignoreCase = true) == true

        val pageBreakBefore = props["page-break-before"]?.equals("always", ignoreCase = true) == true ||
            props["break-before"]?.equals("page", ignoreCase = true) == true

        val textAlign = when (props["text-align"]?.lowercase()) {
            "left", "start" -> BlockTextAlignment.LEFT
            "center" -> BlockTextAlignment.CENTER
            "right", "end" -> BlockTextAlignment.RIGHT
            "justify" -> BlockTextAlignment.JUSTIFY
            else -> BlockTextAlignment.DEFAULT
        }

        val fontScale = props["font-size"]?.let { parseFontScale(it) }
        val lineHeight = props["line-height"]?.let { parseLineHeightMultiplier(it) }
        val indentEm = props["text-indent"]?.let { parseIndentEm(it) }
        val topMarginEm = props["margin-top"]?.let { parseVerticalMarginEm(it) }
        val bottomMarginEm = props["margin-bottom"]?.let { parseVerticalMarginEm(it) }

        return ComputedElementStyle(
            fontFamily = fontFamily,
            bold = bold,
            italic = italic,
            underline = underline,
            strikethrough = strikethrough,
            monospace = monospace,
            uppercase = uppercase,
            sub = sub,
            sup = sup,
            displayNone = displayNone,
            pageBreakBefore = pageBreakBefore,
            textAlign = textAlign,
            fontScale = fontScale,
            lineHeightMultiplier = lineHeight,
            firstLineIndentEm = indentEm,
            topMarginEm = topMarginEm,
            bottomMarginEm = bottomMarginEm,
        )
    }

    private fun cleanFontFamilyName(raw: String): String =
        raw.trim().trim('"', '\'').trim()

    private fun parseFontScale(raw: String): Float? {
        val s = raw.trim().lowercase()
        when (s) {
            "xx-small" -> return 0.72f
            "x-small" -> return 0.80f
            "small", "smaller" -> return 0.88f
            "medium" -> return 1.0f
            "large", "larger" -> return 1.14f
            "x-large" -> return 1.32f
            "xx-large" -> return 1.52f
        }
        return parseCssEmValue(s)?.coerceIn(0.70f, 1.80f)
    }

    private fun parseLineHeightMultiplier(raw: String): Float? {
        val s = raw.trim().lowercase()
        if (s == "normal" || s == "inherit" || s == "initial") return null
        s.toFloatOrNull()?.let { return it.coerceIn(1.0f, 2.2f) }
        return parseCssEmValue(s)?.coerceIn(1.0f, 2.2f)
    }

    private fun parseIndentEm(raw: String): Float? {
        val s = raw.trim().lowercase()
        if (s == "0") return 0f
        if (s.endsWith('%')) {
            val pct = s.dropLast(1).trim().toFloatOrNull() ?: return null
            // In CSS text-indent: 5% is 5% of line width (~20em -> ~1.0em)
            return ((pct / 100f) * 22f).coerceIn(0f, 3.5f)
        }
        return parseCssEmValue(s)?.coerceIn(0f, 3.5f)
    }

    private fun parseVerticalMarginEm(raw: String): Float? {
        val s = raw.trim().lowercase()
        if (s == "0" || s == "auto") return if (s == "0") 0f else null
        return parseCssEmValue(s)?.coerceIn(0f, 4.0f)
    }

    private fun parseCssEmValue(s: String): Float? {
        return when {
            s == "0" -> 0f
            s.endsWith("rem") -> s.removeSuffix("rem").trim().toFloatOrNull()
            s.endsWith("em") -> s.removeSuffix("em").trim().toFloatOrNull()
            s.endsWith("%") -> s.removeSuffix("%").trim().toFloatOrNull()?.div(100f)
            s.endsWith("px") -> s.removeSuffix("px").trim().toFloatOrNull()?.div(16f)
            s.endsWith("pt") -> s.removeSuffix("pt").trim().toFloatOrNull()?.div(12f)
            else -> null
        }
    }

    internal fun urlDecodePath(raw: String): String {
        if (!raw.contains('%')) return raw
        return runCatching {
            val out = java.io.ByteArrayOutputStream(raw.length)
            var i = 0
            while (i < raw.length) {
                val c = raw[i]
                if (c == '%' && i + 2 < raw.length) {
                    val hex = raw.substring(i + 1, i + 3).toIntOrNull(16)
                    if (hex != null) {
                        out.write(hex)
                        i += 3
                        continue
                    }
                }
                val bytes = c.toString().toByteArray(Charsets.UTF_8)
                out.write(bytes)
                i++
            }
            String(out.toByteArray(), Charsets.UTF_8)
        }.getOrDefault(raw)
    }

    private val WHITESPACE_REGEX = Regex("\\s+")
    private val ATTR_SELECTOR_REGEX = Regex("""\[[^\]]*]""")
    private val PSEUDO_CLASS_REGEX = Regex(""":+[a-zA-Z0-9_\-]+(?:\([^)]*\))?""")
    private val IMPORTANT_STRIP_REGEX = Regex("""!\s*important""", RegexOption.IGNORE_CASE)
}

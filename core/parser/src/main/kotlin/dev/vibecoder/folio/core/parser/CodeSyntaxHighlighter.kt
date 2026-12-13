package dev.vibecoder.folio.core.parser

import dev.vibecoder.folio.core.domain.InlineSpan
import dev.vibecoder.folio.core.domain.SpanStyleType
import dev.vibecoder.folio.core.domain.StyledText

/**
 * Deterministic, strictly offline 4-tone syntax highlighter for EPUB `<pre>` and FB2 `<p><code>`
 * listings. Preserves every character and index 1-to-1 while leaving plain `text`/prompt blocks uncolored.
 */
internal object CodeSyntaxHighlighter {

    private val NON_HIGHLIGHTED_LANGS = setOf(
        "text", "txt", "plain", "plaintext", "markdown", "md", "prompt", "ascii",
    )

    private val LANG_ALIASES = mapOf(
        "py" to "python",
        "python" to "python",
        "python3" to "python",
        "ts" to "ts",
        "typescript" to "ts",
        "tsx" to "ts",
        "js" to "ts",
        "javascript" to "ts",
        "jsx" to "ts",
        "mjs" to "ts",
        "sql" to "sql",
        "postgres" to "sql",
        "postgresql" to "sql",
        "sqlite" to "sql",
        "sh" to "bash",
        "bash" to "bash",
        "shell" to "bash",
        "zsh" to "bash",
        "console" to "bash",
        "json" to "json",
        "jsonc" to "json",
        "yaml" to "yaml",
        "yml" to "yaml",
        "toml" to "toml",
        "ini" to "toml",
        "go" to "go",
        "golang" to "go",
        "rust" to "rust",
        "rs" to "rust",
        "kotlin" to "kotlin",
        "kt" to "kotlin",
        "kts" to "kotlin",
        "java" to "java",
        "cs" to "csharp",
        "csharp" to "csharp",
        "diff" to "diff",
        "patch" to "diff",
    )

    private val KEYWORDS_BY_LANG: Map<String, Set<String>> = mapOf(
        "python" to setOf(
            "and", "as", "assert", "async", "await", "break", "case", "class", "continue",
            "def", "del", "elif", "else", "except", "finally", "for", "from", "global",
            "if", "import", "in", "is", "lambda", "match", "nonlocal", "not", "or", "pass",
            "raise", "return", "try", "while", "with", "yield",
        ),
        "ts" to setOf(
            "abstract", "as", "async", "await", "break", "case", "catch", "class", "const",
            "continue", "debugger", "declare", "default", "delete", "do", "else", "enum",
            "export", "extends", "finally", "for", "from", "function", "get", "if",
            "implements", "import", "in", "instanceof", "interface", "keyof", "let",
            "namespace", "new", "of", "override", "private", "protected", "public",
            "readonly", "return", "satisfies", "set", "static", "super", "switch", "this",
            "throw", "try", "type", "typeof", "var", "void", "while", "yield",
        ),
        "sql" to setOf(
            "ADD", "ALL", "ALTER", "AND", "AS", "ASC", "BEGIN", "BETWEEN", "BY", "CASCADE",
            "CASE", "CHECK", "COALESCE", "COLUMN", "COMMIT", "CONFLICT", "CONSTRAINT",
            "CREATE", "CROSS", "CURRENT_TIMESTAMP", "DEFAULT", "DELETE", "DESC", "DISTINCT",
            "DO", "DROP", "ELSE", "END", "EXISTS", "FALSE", "FILTER", "FOR", "FOREIGN",
            "FROM", "FULL", "FUNCTION", "GRANT", "GROUP", "HAVING", "IF", "IN", "INDEX",
            "INNER", "INSERT", "INTO", "IS", "JOIN", "KEY", "LEFT", "LIKE", "LIMIT", "LOCK",
            "NOT", "NOTHING", "NULL", "OFFSET", "ON", "ONLY", "OR", "ORDER", "OUTER",
            "OVER", "PARTITION", "PRIMARY", "REFERENCES", "REPLACE", "RESTRICT", "RETURNING",
            "REVOKE", "RIGHT", "ROLLBACK", "ROW", "ROWS", "SELECT", "SET", "TABLE",
            "THEN", "TRANSACTION", "TRIGGER", "TRUE", "UNION", "UNIQUE", "UPDATE", "USING",
            "VALUES", "VIEW", "WHEN", "WHERE", "WINDOW", "WITH",
        ),
        "bash" to setOf(
            "case", "do", "done", "elif", "else", "esac", "export", "fi", "for", "function",
            "if", "in", "local", "readonly", "return", "select", "set", "shift", "source",
            "then", "trap", "unset", "until", "while",
        ),
        "go" to setOf(
            "break", "case", "chan", "const", "continue", "default", "defer", "else",
            "fallthrough", "for", "func", "go", "goto", "if", "import", "interface", "map",
            "package", "range", "return", "select", "struct", "switch", "type", "var",
        ),
        "rust" to setOf(
            "as", "async", "await", "break", "const", "continue", "crate", "dyn", "else",
            "enum", "extern", "fn", "for", "if", "impl", "in", "let", "loop", "match",
            "mod", "move", "mut", "pub", "ref", "return", "self", "static", "struct",
            "super", "trait", "type", "unsafe", "use", "where", "while",
        ),
        "kotlin" to setOf(
            "abstract", "actual", "annotation", "as", "break", "by", "catch", "class",
            "companion", "const", "constructor", "continue", "crossinline", "data", "do",
            "else", "enum", "expect", "external", "final", "finally", "for", "fun", "get",
            "if", "import", "in", "infix", "init", "inline", "inner", "interface",
            "internal", "is", "lateinit", "noinline", "object", "open", "operator", "out",
            "override", "package", "private", "protected", "public", "reified", "return",
            "sealed", "set", "super", "suspend", "tailrec", "this", "throw", "try",
            "typealias", "val", "var", "vararg", "when", "where", "while",
        ),
        "java" to setOf(
            "abstract", "assert", "break", "case", "catch", "class", "continue", "default",
            "do", "else", "enum", "extends", "final", "finally", "for", "if", "implements",
            "import", "instanceof", "interface", "native", "new", "package", "private",
            "protected", "public", "record", "return", "sealed", "static", "super",
            "switch", "synchronized", "this", "throw", "throws", "transient", "try", "var",
            "volatile", "while", "yield",
        ),
        "csharp" to setOf(
            "abstract", "as", "async", "await", "base", "break", "case", "catch", "class",
            "const", "continue", "default", "do", "else", "enum", "event", "explicit",
            "extern", "finally", "fixed", "for", "foreach", "goto", "if", "implicit", "in",
            "interface", "internal", "is", "lock", "namespace", "new", "operator", "out",
            "override", "params", "private", "protected", "public", "readonly", "record",
            "ref", "return", "sealed", "sizeof", "static", "struct", "switch", "this",
            "throw", "try", "typeof", "unchecked", "unsafe", "using", "var", "virtual",
            "volatile", "while", "yield",
        ),
    )

    private val BUILTIN_TYPES_BY_LANG: Map<String, Set<String>> = mapOf(
        "python" to setOf(
            "True", "False", "None", "bool", "bytes", "bytearray", "callable", "complex",
            "dict", "float", "frozenset", "int", "list", "object", "range", "set", "slice",
            "str", "tuple", "type", "Any", "Callable", "Final", "Iterable", "Iterator",
            "Literal", "Mapping", "Optional", "Sequence", "Self", "TypeVar", "Union",
        ),
        "ts" to setOf(
            "true", "false", "null", "undefined", "NaN", "Infinity", "any", "bigint",
            "boolean", "never", "number", "object", "string", "symbol", "unknown",
            "Array", "AbortController", "AbortSignal", "Date", "Error", "Headers", "JSON",
            "Map", "Math", "Omit", "Partial", "Pick", "Promise", "Readonly", "Record",
            "RegExp", "Request", "Response", "Required", "Set", "URL", "URLSearchParams",
        ),
        "sql" to setOf(
            "BIGINT", "BIGSERIAL", "BIT", "BOOL", "BOOLEAN", "BYTEA", "CHAR", "CIDR",
            "DATE", "DECIMAL", "DOUBLE", "FLOAT", "INET", "INT", "INT2", "INT4", "INT8",
            "INTEGER", "INTERVAL", "JSON", "JSONB", "MACADDR", "NUMERIC",
            "REAL", "SERIAL", "SMALLINT", "TEXT", "TIME", "TIMESTAMP", "TIMESTAMPTZ",
            "UUID", "VARCHAR",
        ),
        "go" to setOf(
            "true", "false", "nil", "iota", "any", "bool", "byte", "comparable",
            "complex64", "complex128", "error", "float32", "float64", "int", "int8",
            "int16", "int32", "int64", "rune", "string", "uint", "uint8", "uint16",
            "uint32", "uint64", "uintptr",
        ),
        "rust" to setOf(
            "true", "false", "Self", "bool", "char", "f32", "f64", "i8", "i16", "i32",
            "i64", "i128", "isize", "str", "u8", "u16", "u32", "u64", "u128", "usize",
            "Arc", "Box", "Cow", "Err", "None", "Ok", "Option", "Pin", "Rc", "Result",
            "Some", "String", "Vec",
        ),
        "kotlin" to setOf(
            "true", "false", "null", "Any", "Array", "Boolean", "Byte", "Char", "Double",
            "Float", "Int", "List", "Long", "Map", "Nothing", "Pair", "Result", "Sequence",
            "Set", "Short", "String", "Triple", "UByte", "UInt", "ULong", "UShort", "Unit",
        ),
        "java" to setOf(
            "true", "false", "null", "boolean", "byte", "char", "double", "float", "int",
            "long", "short", "void", "Boolean", "Double", "Exception", "Integer", "List",
            "Long", "Map", "Object", "Optional", "RuntimeException", "Set", "String",
        ),
        "csharp" to setOf(
            "true", "false", "null", "bool", "byte", "char", "decimal", "double", "dynamic",
            "float", "int", "long", "nint", "nuint", "object", "sbyte", "short", "string",
            "uint", "ulong", "ushort", "void",
        ),
        "json" to setOf("true", "false", "null"),
        "yaml" to setOf("true", "false", "null", "yes", "no", "on", "off", "True", "False", "None"),
        "toml" to setOf("true", "false"),
        "bash" to setOf("true", "false"),
    )

    private val KW_HTML_CLASSES = setOf(
        "tok-kw", "kw", "k", "kc", "kd", "kn", "kp", "kr", "ow", "hljs-keyword",
    )
    private val STR_HTML_CLASSES = setOf(
        "tok-str", "st", "s", "sa", "sb", "sc", "dl", "sd", "s2", "se", "sh", "si", "sx",
        "sr", "s1", "ss", "hljs-string",
    )
    private val TYP_HTML_CLASSES = setOf(
        "tok-typ", "dt", "kt", "nc", "ne", "nn", "nb", "bp", "nd", "m", "mb", "mf", "mh",
        "mi", "il", "mo", "dv", "fl", "bn", "hljs-type", "hljs-number", "hljs-built_in", "hljs-title",
    )
    private val CMT_HTML_CLASSES = setOf(
        "tok-cmt", "co", "c", "ch", "cm", "cp", "cpf", "c1", "cs", "hljs-comment",
    )

    private val NUMBER_RE = Regex("^(?:0[xXoObB][0-9a-fA-F_]+|\\d[\\d_]*(?:\\.[\\d_]+)?(?:[eE][+-]?\\d+)?)(?:[a-zA-Z_]\\w*)?")
    private val IDENT_RE = Regex("^[A-Za-z_][A-Za-z0-9_]*")
    private val PASCAL_RE = Regex("^[A-Z][A-Za-z0-9_]*$")
    private val TOML_SEC_RE = Regex("^([ \\t\\u00A0]*)(\\[[^\\]]+\\])")
    private val TOML_KV_RE = Regex("^([ \\t\\u00A0]*)([A-Za-z0-9_.-]+)([ \\t\\u00A0]*=)")
    private val YAML_KV_RE = Regex("^([ \\t\\u00A0]*(?:-[ \\t\\u00A0]+)?)([A-Za-z0-9_./-]+)(:)(?=[ \\t\\u00A0]|$)")

    fun mapHtmlClassToSpanType(rawClassAttr: String?): SpanStyleType? {
        if (rawClassAttr.isNullOrBlank()) return null
        for (cls in rawClassAttr.trim().split(Regex("\\s+"))) {
            val lower = cls.lowercase()
            when {
                lower in KW_HTML_CLASSES -> return SpanStyleType.CODE_KEYWORD
                lower in STR_HTML_CLASSES -> return SpanStyleType.CODE_STRING
                lower in TYP_HTML_CLASSES -> return SpanStyleType.CODE_TYPE
                lower in CMT_HTML_CLASSES -> return SpanStyleType.CODE_COMMENT
            }
        }
        return null
    }

    /**
     * Extracts a normalized language id (`"python"`, `"ts"`, etc.), `""` if explicitly plain-text,
     * or `null` if no language class is present.
     */
    fun parseLanguageHint(vararg classAttrs: String?): String? {
        for (raw in classAttrs) {
            if (raw.isNullOrBlank()) continue
            for (cls in raw.trim().split(Regex("\\s+"))) {
                val lower = cls.lowercase()
                val candidate = when {
                    lower.startsWith("language-") -> lower.removePrefix("language-")
                    lower.startsWith("lang-") -> lower.removePrefix("lang-")
                    lower.startsWith("highlight-source-") -> lower.removePrefix("highlight-source-")
                    else -> lower
                }
                if (candidate in NON_HIGHLIGHTED_LANGS) return ""
                LANG_ALIASES[candidate]?.let { return it }
            }
        }
        return null
    }

    /**
     * Conservative heuristic language detector for unlabeled FB2 / EPUB code listings.
     * Returns `null` on prose, prompts, or ASCII diagrams so natural-language text stays clean.
     */
    fun detectCodeLanguage(lines: List<String>, hasExplicitBoldOrItalic: Boolean): String? {
        val nonBlank = lines.map { it.replace('\u00A0', ' ').trim() }.filter { it.isNotEmpty() }
        if (nonBlank.isEmpty()) return null
        val joined = nonBlank.joinToString("\n")

        // JSON object / array
        if ((nonBlank.first().startsWith("{") || nonBlank.first().startsWith("[")) &&
            Regex("\"[A-Za-z0-9_.-]+\"\\s*:").containsMatchIn(joined)
        ) {
            return "json"
        }
        // SQL
        if (Regex("(?im)^\\s*(SELECT|CREATE\\s+(TABLE|INDEX|UNIQUE)|INSERT\\s+INTO|ALTER\\s+TABLE|UPDATE\\s+\\w+\\s+SET|BEGIN;)\\b")
                .containsMatchIn(joined)
        ) {
            return "sql"
        }
        // Rust
        if (Regex("(?m)^\\s*(pub\\s+)?(async\\s+)?fn\\s+\\w+|impl\\b|let\\s+mut\\b|->\\s*Result<").containsMatchIn(joined)) {
            return "rust"
        }
        // Kotlin
        if (Regex("(?m)^\\s*(suspend\\s+|private\\s+|internal\\s+|override\\s+)*fun\\s+\\w+|\\bval\\s+\\w+\\s*[:=]|data\\s+class\\b")
                .containsMatchIn(joined)
        ) {
            return "kotlin"
        }
        // Go
        if (Regex("(?m)^\\s*(func\\s+[(\\w]|package\\s+\\w+|type\\s+\\w+\\s+struct\\b)").containsMatchIn(joined)) {
            return "go"
        }
        // Python
        if (Regex("(?m)^\\s*(async\\s+def|def|class)\\s+\\w+\\s*[(,:]|^\\s*(from\\s+[\\w.]+\\s+import|import\\s+[\\w.]+|except\\s+\\w+|elif\\s+)").containsMatchIn(joined) ||
            (hasExplicitBoldOrItalic && nonBlank.any { it.startsWith("#") } && Regex("[()=:\\[\\]]").containsMatchIn(joined))
        ) {
            return "python"
        }
        // TypeScript / JavaScript
        if (Regex("(?m)^\\s*(export\\s+|import\\s+.*from\\s+|(async\\s+)?function\\s+\\w+|interface\\s+\\w+|abstract\\s+class\\s+|const\\s+\\w+\\s*[:=]|let\\s+\\w+\\s*[:=])").containsMatchIn(joined) ||
            (nonBlank.any { it.startsWith("//") } && Regex("[{};()=>]").containsMatchIn(joined))
        ) {
            return "ts"
        }
        // Bash / Shell
        if (nonBlank.first().startsWith("#!/") ||
            Regex("(?m)^\\s*(\\$\\s+[a-z]|(git|docker|kubectl|npm|pnpm|pytest|python3?|curl|adb|cargo|go)\\s+-?[A-Za-z])").containsMatchIn(joined)
        ) {
            return "bash"
        }
        // Diff
        if (nonBlank.count { it.startsWith("@@") || it.startsWith("+++") || it.startsWith("---") } >= 2) {
            return "diff"
        }
        return null
    }

    fun enrichFb2CodeRun(lines: List<StyledText>): List<StyledText> {
        if (lines.isEmpty()) return lines
        val hasSemanticCodeSpans = lines.any { st ->
            st.spans.any {
                it.type == SpanStyleType.CODE_KEYWORD ||
                    it.type == SpanStyleType.CODE_STRING ||
                    it.type == SpanStyleType.CODE_TYPE ||
                    it.type == SpanStyleType.CODE_COMMENT
            }
        }
        if (hasSemanticCodeSpans) return lines

        val hasBoldOrItalic = lines.any { st ->
            st.spans.any { it.type == SpanStyleType.BOLD || it.type == SpanStyleType.ITALIC }
        }
        val detectedLang = detectCodeLanguage(lines.map { it.text }, hasBoldOrItalic)
        if (detectedLang != null) {
            return highlightStyledLines(detectedLang, lines)
        }
        if (!hasBoldOrItalic) return lines

        // Unknown language, but publisher explicitly marked keywords/comments with <strong>/<emphasis>:
        // upgrade BOLD -> CODE_KEYWORD and ITALIC -> CODE_COMMENT while preserving all other spans.
        return lines.map { st ->
            val upgraded = st.spans.map { sp ->
                when (sp.type) {
                    SpanStyleType.BOLD -> sp.copy(type = SpanStyleType.CODE_KEYWORD)
                    SpanStyleType.ITALIC -> sp.copy(type = SpanStyleType.CODE_COMMENT)
                    else -> sp
                }
            }
            st.copy(spans = upgraded)
        }
    }

    fun highlightStyledLines(lang: String, lines: List<StyledText>): List<StyledText> {
        val normLang = LANG_ALIASES[lang.lowercase()] ?: return lines
        if (normLang == "diff") {
            return lines.map { st ->
                val raw = st.text.trimStart('\u00A0', ' ')
                val spanType = when {
                    raw.startsWith("+++") || raw.startsWith("---") || raw.startsWith("@@") -> SpanStyleType.CODE_COMMENT
                    raw.startsWith("+") -> SpanStyleType.CODE_TYPE
                    raw.startsWith("-") -> SpanStyleType.CODE_STRING
                    else -> null
                }
                if (spanType != null && st.text.isNotEmpty()) {
                    val kept = st.spans.filter { it.type != SpanStyleType.BOLD && it.type != SpanStyleType.ITALIC }
                    st.copy(spans = kept + InlineSpan(0, st.text.length, spanType))
                } else {
                    st
                }
            }
        }

        val keywords = KEYWORDS_BY_LANG[normLang].orEmpty()
        val builtins = BUILTIN_TYPES_BY_LANG[normLang].orEmpty()
        val hashComment = normLang in setOf("python", "bash", "yaml", "toml")
        val slashComment = normLang in setOf("ts", "go", "rust", "kotlin", "java", "csharp", "json")
        val sqlComment = normLang == "sql"
        val blockComments = slashComment || sqlComment

        var inBlockComment = false
        var multilineDelim: String? = null

        return lines.map { st ->
            val line = st.text
            if (line.isEmpty() || line.all { it == '\u00A0' || it == ' ' }) {
                return@map st
            }
            val newSpans = ArrayList<InlineSpan>(8)
            var i = 0
            val n = line.length

            fun emit(start: Int, end: Int, type: SpanStyleType) {
                if (end <= start) return
                val last = newSpans.lastOrNull()
                if (last != null && last.type == type && last.end == start) {
                    newSpans[newSpans.lastIndex] = last.copy(end = end)
                } else {
                    newSpans += InlineSpan(start, end, type)
                }
            }

            if (!inBlockComment && multilineDelim == null && (normLang == "yaml" || normLang == "toml")) {
                if (normLang == "toml") {
                    val mSec = TOML_SEC_RE.find(line)
                    if (mSec != null) {
                        val g2 = mSec.groups[2]!!
                        emit(g2.range.first, g2.range.last + 1, SpanStyleType.CODE_KEYWORD)
                        i = mSec.range.last + 1
                    } else {
                        val mKv = TOML_KV_RE.find(line)
                        if (mKv != null) {
                            val g2 = mKv.groups[2]!!
                            emit(g2.range.first, g2.range.last + 1, SpanStyleType.CODE_KEYWORD)
                            i = mKv.range.last + 1
                        }
                    }
                } else {
                    val mYk = YAML_KV_RE.find(line)
                    if (mYk != null) {
                        val g2 = mYk.groups[2]!!
                        emit(g2.range.first, g2.range.last + 1, SpanStyleType.CODE_KEYWORD)
                        i = mYk.range.last + 1
                    }
                }
            }

            while (i < n) {
                if (inBlockComment) {
                    val endIdx = line.indexOf("*/", i)
                    if (endIdx == -1) {
                        emit(i, n, SpanStyleType.CODE_COMMENT)
                        i = n
                    } else {
                        emit(i, endIdx + 2, SpanStyleType.CODE_COMMENT)
                        i = endIdx + 2
                        inBlockComment = false
                    }
                    continue
                }

                val delim = multilineDelim
                if (delim != null) {
                    if (delim == "`") {
                        var j = i
                        while (j < n) {
                            if (line[j] == '\\') {
                                j += 2
                                continue
                            }
                            if (line[j] == '`') {
                                j++
                                multilineDelim = null
                                break
                            }
                            j++
                        }
                        val end = j.coerceAtMost(n)
                        emit(i, end, SpanStyleType.CODE_STRING)
                        i = end
                    } else {
                        val endIdx = line.indexOf(delim, i)
                        if (endIdx == -1) {
                            emit(i, n, SpanStyleType.CODE_STRING)
                            i = n
                        } else {
                            emit(i, endIdx + 3, SpanStyleType.CODE_STRING)
                            i = endIdx + 3
                            multilineDelim = null
                        }
                    }
                    continue
                }

                val ch = line[i]

                if (hashComment && ch == '#') {
                    emit(i, n, SpanStyleType.CODE_COMMENT)
                    break
                }
                if (slashComment && line.startsWith("//", i)) {
                    emit(i, n, SpanStyleType.CODE_COMMENT)
                    break
                }
                if (sqlComment && line.startsWith("--", i)) {
                    emit(i, n, SpanStyleType.CODE_COMMENT)
                    break
                }
                if (blockComments && line.startsWith("/*", i)) {
                    val endIdx = line.indexOf("*/", i + 2)
                    if (endIdx == -1) {
                        emit(i, n, SpanStyleType.CODE_COMMENT)
                        inBlockComment = true
                        break
                    }
                    emit(i, endIdx + 2, SpanStyleType.CODE_COMMENT)
                    i = endIdx + 2
                    continue
                }

                // Python prefixed strings
                if (normLang == "python" && ch in "fFrRbBuU") {
                    var pEnd = i + 1
                    if (pEnd < n && line[pEnd] in "fFrRbBuU") pEnd++
                    if (pEnd < n && (line[pEnd] == '"' || line[pEnd] == '\'')) {
                        val q = line[pEnd]
                        val triple = "$q$q$q"
                        if (line.startsWith(triple, pEnd)) {
                            val closeIdx = line.indexOf(triple, pEnd + 3)
                            if (closeIdx == -1) {
                                emit(i, n, SpanStyleType.CODE_STRING)
                                multilineDelim = triple
                                break
                            }
                            emit(i, closeIdx + 3, SpanStyleType.CODE_STRING)
                            i = closeIdx + 3
                            continue
                        }
                        var j = pEnd + 1
                        while (j < n) {
                            if (line[j] == '\\') {
                                j += 2
                                continue
                            }
                            if (line[j] == q) {
                                j++
                                break
                            }
                            j++
                        }
                        val end = j.coerceAtMost(n)
                        emit(i, end, SpanStyleType.CODE_STRING)
                        i = end
                        continue
                    }
                }

                // Triple-quoted strings
                if ((normLang == "python" || normLang == "kotlin" || normLang == "toml") &&
                    (line.startsWith("\"\"\"", i) || (normLang != "kotlin" && line.startsWith("'''", i)))
                ) {
                    val triple = line.substring(i, i + 3)
                    val closeIdx = line.indexOf(triple, i + 3)
                    if (closeIdx == -1) {
                        emit(i, n, SpanStyleType.CODE_STRING)
                        multilineDelim = triple
                        break
                    }
                    emit(i, closeIdx + 3, SpanStyleType.CODE_STRING)
                    i = closeIdx + 3
                    continue
                }

                // Backtick strings
                if ((normLang == "ts" || normLang == "go") && ch == '`') {
                    var j = i + 1
                    var closed = false
                    while (j < n) {
                        if (normLang == "ts" && line[j] == '\\') {
                            j += 2
                            continue
                        }
                        if (line[j] == '`') {
                            j++
                            closed = true
                            break
                        }
                        j++
                    }
                    val end = j.coerceAtMost(n)
                    emit(i, end, SpanStyleType.CODE_STRING)
                    if (!closed && normLang == "ts") multilineDelim = "`"
                    i = end
                    continue
                }

                // Standard single/double quoted strings
                if (ch == '"' || ch == '\'') {
                    if (normLang == "sql" && ch == '"') {
                        i++
                        continue
                    }
                    if (normLang == "rust" && ch == '\'') {
                        val sub = line.substring(i)
                        val mChar = Regex("^'(?:\\\\.|[^'\\\\])'").find(sub)
                        if (mChar != null) {
                            emit(i, i + mChar.value.length, SpanStyleType.CODE_STRING)
                            i += mChar.value.length
                        } else {
                            val mLt = Regex("^'[A-Za-z_][A-Za-z0-9_]*").find(sub)
                            if (mLt != null) {
                                emit(i, i + mLt.value.length, SpanStyleType.CODE_TYPE)
                                i += mLt.value.length
                            } else {
                                i++
                            }
                        }
                        continue
                    }
                    var j = i + 1
                    while (j < n) {
                        if (line[j] == '\\') {
                            j += 2
                            continue
                        }
                        if (line[j] == ch) {
                            j++
                            break
                        }
                        j++
                    }
                    val end = j.coerceAtMost(n)
                    val isJsonKey = normLang == "json" && ch == '"' &&
                        line.substring(end).trimStart(' ', '\t', '\u00A0').startsWith(":")
                    emit(i, end, if (isJsonKey) SpanStyleType.CODE_KEYWORD else SpanStyleType.CODE_STRING)
                    i = end
                    continue
                }

                // Decorators / annotations
                if (ch == '@' && normLang in setOf("python", "ts", "kotlin", "java")) {
                    val mDec = Regex("^@[A-Za-z_][A-Za-z0-9_.]*").find(line.substring(i))
                    if (mDec != null) {
                        emit(i, i + mDec.value.length, SpanStyleType.CODE_TYPE)
                        i += mDec.value.length
                        continue
                    }
                }

                // Bash flags & $VARS
                if (normLang == "bash") {
                    if (ch == '-' && (i == 0 || line[i - 1].isWhitespace() || line[i - 1] == '\u00A0')) {
                        val mFlg = Regex("^--?[A-Za-z0-9][A-Za-z0-9_-]*").find(line.substring(i))
                        if (mFlg != null) {
                            emit(i, i + mFlg.value.length, SpanStyleType.CODE_TYPE)
                            i += mFlg.value.length
                            continue
                        }
                    }
                    if (ch == '$') {
                        val mVar = Regex("^\\$(?:\\{[A-Za-z_][A-Za-z0-9_]*\\}|[A-Za-z_][A-Za-z0-9_]*)").find(line.substring(i))
                        if (mVar != null) {
                            emit(i, i + mVar.value.length, SpanStyleType.CODE_TYPE)
                            i += mVar.value.length
                            continue
                        }
                    }
                }

                // Numbers
                if (ch.isDigit() && (i == 0 || !(line[i - 1].isLetterOrDigit() || line[i - 1] == '_'))) {
                    val mNum = NUMBER_RE.find(line.substring(i))
                    if (mNum != null) {
                        emit(i, i + mNum.value.length, SpanStyleType.CODE_TYPE)
                        i += mNum.value.length
                        continue
                    }
                }

                // Identifiers / keywords / built-in types / PascalCase types
                if ((ch in 'A'..'Z') || (ch in 'a'..'z') || ch == '_') {
                    val mId = IDENT_RE.find(line.substring(i))
                    if (mId != null) {
                        val word = mId.value
                        var p = i - 1
                        while (p >= 0 && (line[p] == ' ' || line[p] == '\t' || line[p] == '\u00A0')) p--
                        val isAttr = p >= 0 && line[p] == '.'
                        val lookup = if (normLang == "sql") word.uppercase() else word
                        when {
                            !isAttr && lookup in keywords -> emit(i, i + word.length, SpanStyleType.CODE_KEYWORD)
                            lookup in builtins || (
                                normLang in setOf("python", "ts", "go", "rust", "kotlin", "java", "csharp") &&
                                    PASCAL_RE.matches(word)
                                ) -> emit(i, i + word.length, SpanStyleType.CODE_TYPE)
                        }
                        i += word.length
                        continue
                    }
                }

                i++
            }

            // Keep outer CODE/LINK/FOOTNOTE spans while replacing generic BOLD/ITALIC token markers with 4-tone spans
            val preservedBase = st.spans.filter {
                it.type != SpanStyleType.BOLD && it.type != SpanStyleType.ITALIC
            }
            st.copy(spans = preservedBase + newSpans)
        }
    }
}

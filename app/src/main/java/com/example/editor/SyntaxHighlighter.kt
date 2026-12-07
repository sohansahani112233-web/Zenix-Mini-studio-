package com.example.editor

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation

enum class CodeLanguage(val label: String) {
    HTML("HTML"),
    CSS("CSS"),
    JS("JavaScript"),
    JSON("JSON"),
    XML("XML"),
    TEXT("Text");

    companion object {
        fun fromPath(path: String): CodeLanguage {
            val ext = path.substringAfterLast('.', "").lowercase()
            return when (ext) {
                "html", "htm" -> HTML
                "css" -> CSS
                "js", "mjs", "jsx", "ts" -> JS
                "json" -> JSON
                "xml", "svg" -> XML
                else -> TEXT
            }
        }
    }
}

object SyntaxPalette {
    val TagBracket = Color(0xFF64748B)
    val TagName = Color(0xFF60A5FA)
    val AttrName = Color(0xFF93C5FD)
    val StringVal = Color(0xFF34D399)
    val Comment = Color(0xFF64748B)
    val Keyword = Color(0xFFC084FC)
    val NumberVal = Color(0xFFFB923C)
    val Builtin = Color(0xFF38BDF8)
    val CssProperty = Color(0xFF38BDF8)
    val CssSelector = Color(0xFFFBBF24)
    val SearchBg = Color(0x66D97706)
    val ActiveSearchBg = Color(0xFFD97706)
    val ActiveSearchFg = Color(0xFF090F1D)
    val BracketMatchBg = Color(0x553B82F6)
    val FoldMarker = Color(0xFFF59E0B)
}

object SyntaxHighlighter {

    private const val MAX_HIGHLIGHT_LENGTH = 36_000
    private const val MAX_CACHE_ENTRIES = 18

    private val jsKeywords = setOf(
        "async", "await", "break", "case", "catch", "class", "const", "continue",
        "debugger", "default", "delete", "do", "else", "export", "extends", "false",
        "finally", "for", "from", "function", "if", "import", "in", "instanceof",
        "let", "new", "null", "return", "static", "super", "switch", "this",
        "throw", "true", "try", "typeof", "undefined", "var", "void", "while", "with", "yield"
    )

    private val jsBuiltins = setOf(
        "document", "window", "console", "Math", "JSON", "Promise", "Array", "Object",
        "String", "Number", "Date", "fetch", "localStorage", "sessionStorage",
        "setTimeout", "setInterval", "navigator", "alert", "confirm", "prompt"
    )

    // Pre-compiled regexes avoid per-keystroke Pattern allocation on low-RAM devices
    private val foldMarkerRegex = Regex("""/\*\s▸\sFolded\s\d+\slines.*?\*/""")
    private val htmlCommentRegex = Regex("<!--[\\s\\S]*?-->")
    private val htmlTagRegex = Regex("</?([a-zA-Z0-9:-]+)")
    private val htmlAttrRegex = Regex("""\s([a-zA-Z_:@.-]+)\s*=\s*("[^"]*"|'[^']*')""")
    private val cssCommentRegex = Regex("/\\*[\\s\\S]*?\\*/")
    private val cssPropRegex = Regex("""([a-zA-Z-]+)\s*:""")
    private val cssColorOrStrRegex = Regex("""(#[0-9a-fA-F]{3,8}|"[^"]*"|'[^']*')""")
    private val cssNumRegex = Regex("""\b\d+(\.\d+)?(px|rem|em|vh|vw|%|s|ms|fr|deg)?\b""")
    private val cssSelectorRegex = Regex("""([.#]?[a-zA-Z_][a-zA-Z0-9_-]*)\s*\{""")
    private val jsStringRegex = Regex("""("([^"\\]|\\.)*"|'([^'\\]|\\.)*'|`([^`\\]|\\.)*`)""")
    private val jsWordRegex = Regex("""\b([A-Za-z_$][A-Za-z0-9_$]*)\b""")
    private val jsNumRegex = Regex("""\b\d+(\.\d+)?\b""")
    private val jsCommentRegex = Regex("""//[^\n]*|/\*[\s\S]*?\*/""")
    private val jsonKeyRegex = Regex(""""([^"\\]|\\.)*"\s*:""")
    private val jsonStrValRegex = Regex(""":\s*("([^"\\]|\\.)*")""")
    private val jsonPrimRegex = Regex("""\b(true|false|null|-?\d+(\.\d+)?)\b""")

    private data class BaseCacheKey(
        val textHash: Int,
        val textLen: Int,
        val language: CodeLanguage
    )

    private val baseSyntaxCache = object : LinkedHashMap<BaseCacheKey, AnnotatedString>(24, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<BaseCacheKey, AnnotatedString>?): Boolean {
            return size > MAX_CACHE_ENTRIES
        }
    }

    fun findMatchingBracket(text: String, cursor: Int): Pair<Int, Int>? {
        if (text.isEmpty() || text.length > 65_000) return null
        val candidates = listOf(cursor - 1, cursor)
        for (pos in candidates) {
            if (pos !in text.indices) continue
            val ch = text[pos]
            val target = when (ch) {
                '(' -> ')'
                '{' -> '}'
                '[' -> ']'
                '<' -> '>'
                ')' -> '('
                '}' -> '{'
                ']' -> '['
                '>' -> '<'
                else -> null
            } ?: continue

            val forward = ch == '(' || ch == '{' || ch == '[' || ch == '<'
            var depth = 0
            val maxScan = 12_000
            if (forward) {
                val limit = (pos + maxScan).coerceAtMost(text.length)
                for (i in pos until limit) {
                    if (text[i] == ch) depth++
                    else if (text[i] == target) {
                        depth--
                        if (depth == 0) return pos to i
                    }
                }
            } else {
                val limit = (pos - maxScan).coerceAtLeast(0)
                for (i in pos downTo limit) {
                    if (text[i] == ch) depth++
                    else if (text[i] == target) {
                        depth--
                        if (depth == 0) return i to pos
                    }
                }
            }
        }
        return null
    }

    private fun getOrBuildBaseSyntax(text: String, language: CodeLanguage): AnnotatedString {
        val key = BaseCacheKey(text.hashCode(), text.length, language)
        synchronized(baseSyntaxCache) {
            baseSyntaxCache[key]?.let { cached ->
                if (cached.text == text) return cached
            }
        }
        val built = buildAnnotatedString {
            append(text)
            if (text.length <= MAX_HIGHLIGHT_LENGTH) {
                when (language) {
                    CodeLanguage.HTML, CodeLanguage.XML -> highlightMarkup(text)
                    CodeLanguage.CSS -> highlightCss(text)
                    CodeLanguage.JS -> highlightJs(text)
                    CodeLanguage.JSON -> highlightJson(text)
                    CodeLanguage.TEXT -> Unit
                }
            }
            if (text.contains("/* ▸ Folded")) {
                foldMarkerRegex.findAll(text).forEach { m ->
                    addStyle(
                        SpanStyle(color = SyntaxPalette.FoldMarker, fontWeight = FontWeight.SemiBold),
                        m.range.first,
                        m.range.last + 1
                    )
                }
            }
        }
        synchronized(baseSyntaxCache) {
            baseSyntaxCache[key] = built
        }
        return built
    }

    fun highlight(
        text: String,
        language: CodeLanguage,
        searchMatches: List<IntRange> = emptyList(),
        activeMatchIndex: Int = -1,
        bracketPair: Pair<Int, Int>? = null
    ): AnnotatedString {
        val base = getOrBuildBaseSyntax(text, language)
        if (searchMatches.isEmpty() && bracketPair == null) {
            return base
        }

        return buildAnnotatedString {
            append(base)
            searchMatches.forEachIndexed { idx, range ->
                val start = range.first.coerceIn(0, text.length)
                val end = (range.last + 1).coerceIn(start, text.length)
                if (start < end) {
                    if (idx == activeMatchIndex) {
                        addStyle(
                            SpanStyle(
                                background = SyntaxPalette.ActiveSearchBg,
                                color = SyntaxPalette.ActiveSearchFg,
                                fontWeight = FontWeight.Bold
                            ),
                            start,
                            end
                        )
                    } else {
                        addStyle(SpanStyle(background = SyntaxPalette.SearchBg), start, end)
                    }
                }
            }
            if (bracketPair != null) {
                listOf(bracketPair.first, bracketPair.second).forEach { idx ->
                    if (idx in text.indices) {
                        addStyle(
                            SpanStyle(
                                background = SyntaxPalette.BracketMatchBg,
                                fontWeight = FontWeight.Bold
                            ),
                            idx,
                            idx + 1
                        )
                    }
                }
            }
        }
    }

    private fun AnnotatedString.Builder.highlightMarkup(text: String) {
        htmlCommentRegex.findAll(text).forEach { m ->
            addStyle(SpanStyle(color = SyntaxPalette.Comment), m.range.first, m.range.last + 1)
        }
        htmlTagRegex.findAll(text).forEach { m ->
            val g = m.groups[1] ?: return@forEach
            addStyle(SpanStyle(color = SyntaxPalette.TagBracket), m.range.first, g.range.first)
            addStyle(SpanStyle(color = SyntaxPalette.TagName, fontWeight = FontWeight.Medium), g.range.first, g.range.last + 1)
        }
        htmlAttrRegex.findAll(text).forEach { m ->
            m.groups[1]?.let { name ->
                addStyle(SpanStyle(color = SyntaxPalette.AttrName), name.range.first, name.range.last + 1)
            }
            m.groups[2]?.let { valG ->
                addStyle(SpanStyle(color = SyntaxPalette.StringVal), valG.range.first, valG.range.last + 1)
            }
        }
    }

    private fun AnnotatedString.Builder.highlightCss(text: String) {
        cssCommentRegex.findAll(text).forEach { m ->
            addStyle(SpanStyle(color = SyntaxPalette.Comment), m.range.first, m.range.last + 1)
        }
        cssPropRegex.findAll(text).forEach { m ->
            m.groups[1]?.let { g ->
                addStyle(SpanStyle(color = SyntaxPalette.CssProperty), g.range.first, g.range.last + 1)
            }
        }
        cssColorOrStrRegex.findAll(text).forEach { m ->
            addStyle(SpanStyle(color = SyntaxPalette.StringVal), m.range.first, m.range.last + 1)
        }
        cssNumRegex.findAll(text).forEach { m ->
            addStyle(SpanStyle(color = SyntaxPalette.NumberVal), m.range.first, m.range.last + 1)
        }
        cssSelectorRegex.findAll(text).forEach { m ->
            m.groups[1]?.let { g ->
                addStyle(SpanStyle(color = SyntaxPalette.CssSelector), g.range.first, g.range.last + 1)
            }
        }
    }

    private fun AnnotatedString.Builder.highlightJs(text: String) {
        jsStringRegex.findAll(text).forEach { m ->
            addStyle(SpanStyle(color = SyntaxPalette.StringVal), m.range.first, m.range.last + 1)
        }
        jsWordRegex.findAll(text).forEach { m ->
            val word = m.value
            when (word) {
                in jsKeywords -> addStyle(
                    SpanStyle(color = SyntaxPalette.Keyword, fontWeight = FontWeight.Medium),
                    m.range.first,
                    m.range.last + 1
                )
                in jsBuiltins -> addStyle(
                    SpanStyle(color = SyntaxPalette.Builtin),
                    m.range.first,
                    m.range.last + 1
                )
            }
        }
        jsNumRegex.findAll(text).forEach { m ->
            addStyle(SpanStyle(color = SyntaxPalette.NumberVal), m.range.first, m.range.last + 1)
        }
        jsCommentRegex.findAll(text).forEach { m ->
            addStyle(SpanStyle(color = SyntaxPalette.Comment), m.range.first, m.range.last + 1)
        }
    }

    private fun AnnotatedString.Builder.highlightJson(text: String) {
        jsonKeyRegex.findAll(text).forEach { m ->
            val quoteEnd = text.lastIndexOf('"', m.range.last) + 1
            if (quoteEnd > m.range.first) {
                addStyle(SpanStyle(color = SyntaxPalette.CssProperty), m.range.first, quoteEnd)
            }
        }
        jsonStrValRegex.findAll(text).forEach { m ->
            m.groups[1]?.let { g ->
                addStyle(SpanStyle(color = SyntaxPalette.StringVal), g.range.first, g.range.last + 1)
            }
        }
        jsonPrimRegex.findAll(text).forEach { m ->
            addStyle(SpanStyle(color = SyntaxPalette.NumberVal), m.range.first, m.range.last + 1)
        }
    }
}

class CodeSyntaxVisualTransformation(
    private val language: CodeLanguage,
    private val searchMatches: List<IntRange>,
    private val activeMatchIndex: Int,
    private val bracketPair: Pair<Int, Int>?
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val styled = SyntaxHighlighter.highlight(
            text = text.text,
            language = language,
            searchMatches = searchMatches,
            activeMatchIndex = activeMatchIndex,
            bracketPair = bracketPair
        )
        return TransformedText(styled, OffsetMapping.Identity)
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CodeSyntaxVisualTransformation) return false
        return language == other.language &&
            searchMatches == other.searchMatches &&
            activeMatchIndex == other.activeMatchIndex &&
            bracketPair == other.bracketPair
    }

    override fun hashCode(): Int {
        var result = language.hashCode()
        result = 31 * result + searchMatches.hashCode()
        result = 31 * result + activeMatchIndex
        result = 31 * result + (bracketPair?.hashCode() ?: 0)
        return result
    }
}

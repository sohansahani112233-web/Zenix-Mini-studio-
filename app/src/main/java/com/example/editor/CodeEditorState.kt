package com.example.editor

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.json.JSONArray
import org.json.JSONObject

data class FoldBlock(
    val startLine: Int, // 0-indexed
    val endLine: Int,   // 0-indexed inclusive
    val label: String
)

data class CollapsedSegment(
    val tokenId: Int,
    val originalBlockLines: List<String>
)

data class EditorTabState(
    val relativePath: String,
    val language: CodeLanguage,
    val value: TextFieldValue,
    val savedText: String,
    val undoStack: List<TextFieldValue> = emptyList(),
    val redoStack: List<TextFieldValue> = emptyList(),
    val collapsedSegments: Map<Int, List<String>> = emptyMap(),
    val nextFoldToken: Int = 1
) {
    val isDirty: Boolean
        get() = EditorTextEngine.expandAllFolds(value.text, collapsedSegments) != savedText

    fun expandedText(): String = EditorTextEngine.expandAllFolds(value.text, collapsedSegments)
}

object EditorTextEngine {

    fun computeLineAndColumn(text: String, cursorOffset: Int): Pair<Int, Int> {
        val safeOffset = cursorOffset.coerceIn(0, text.length)
        var line = 1
        var lastNewline = -1
        for (i in 0 until safeOffset) {
            if (text[i] == '\n') {
                line++
                lastNewline = i
            }
        }
        val col = safeOffset - lastNewline
        return line to col
    }

    fun offsetForLine(text: String, targetLine1Based: Int): Int {
        if (targetLine1Based <= 1) return 0
        var line = 1
        for (i in text.indices) {
            if (text[i] == '\n') {
                line++
                if (line == targetLine1Based) {
                    return (i + 1).coerceAtMost(text.length)
                }
            }
        }
        return text.length
    }

    /**
     * Auto-indents when user inserts a single newline or types closing braces.
     */
    fun applySmartEdit(previous: TextFieldValue, incoming: TextFieldValue): TextFieldValue {
        val prevText = previous.text
        val newText = incoming.text
        if (newText.length == prevText.length + 1) {
            val cursor = incoming.selection.start
            if (cursor > 0 && cursor <= newText.length && newText[cursor - 1] == '\n') {
                val lineStart = newText.lastIndexOf('\n', cursor - 2).let { if (it < 0) 0 else it + 1 }
                val prevLine = newText.substring(lineStart, cursor - 1)
                val baseIndent = prevLine.takeWhile { it == ' ' || it == '\t' }
                val trimmed = prevLine.trimEnd()
                val extraIndent = if (
                    trimmed.endsWith("{") ||
                    trimmed.endsWith("[") ||
                    trimmed.endsWith("(") ||
                    (trimmed.startsWith("<") && trimmed.endsWith(">") && !trimmed.startsWith("</") && !trimmed.endsWith("/>") && !trimmed.contains("</"))
                ) {
                    "  "
                } else {
                    ""
                }
                val insertion = baseIndent + extraIndent
                if (insertion.isNotEmpty()) {
                    val updated = buildString {
                        append(newText, 0, cursor)
                        append(insertion)
                        append(newText, cursor, newText.length)
                    }
                    return incoming.copy(
                        text = updated,
                        selection = TextRange(cursor + insertion.length)
                    )
                }
            }
        }
        return incoming
    }

    fun findMatches(
        text: String,
        query: String,
        caseSensitive: Boolean,
        wholeWord: Boolean,
        useRegex: Boolean
    ): List<IntRange> {
        if (query.isEmpty() || text.isEmpty()) return emptyList()
        val regex = runCatching {
            val pattern = when {
                useRegex -> query
                wholeWord -> "\\b${Regex.escape(query)}\\b"
                else -> Regex.escape(query)
            }
            if (caseSensitive) Regex(pattern) else Regex(pattern, RegexOption.IGNORE_CASE)
        }.getOrNull() ?: return emptyList()

        return regex.findAll(text).map { it.range }.take(500).toList()
    }

    fun replaceOne(
        text: String,
        range: IntRange,
        replacement: String
    ): Pair<String, Int> {
        val start = range.first.coerceIn(0, text.length)
        val end = (range.last + 1).coerceIn(start, text.length)
        val updated = text.substring(0, start) + replacement + text.substring(end)
        return updated to (start + replacement.length)
    }

    fun replaceAllMatches(
        text: String,
        query: String,
        replacement: String,
        caseSensitive: Boolean,
        wholeWord: Boolean,
        useRegex: Boolean
    ): Pair<String, Int> {
        val matches = findMatches(text, query, caseSensitive, wholeWord, useRegex)
        if (matches.isEmpty()) return text to 0
        val sb = StringBuilder(text.length)
        var lastEnd = 0
        for (range in matches) {
            val start = range.first.coerceIn(lastEnd, text.length)
            val end = (range.last + 1).coerceIn(start, text.length)
            sb.append(text, lastEnd, start)
            sb.append(replacement)
            lastEnd = end
        }
        sb.append(text, lastEnd, text.length)
        return sb.toString() to matches.size
    }

    fun indentSelectedLines(value: TextFieldValue, outdent: Boolean): TextFieldValue {
        val text = value.text
        val selStart = value.selection.min.coerceIn(0, text.length)
        val selEnd = value.selection.max.coerceIn(selStart, text.length)
        val lineStart = text.lastIndexOf('\n', (selStart - 1).coerceAtLeast(0)).let { if (it < 0) 0 else it + 1 }
        val lineEnd = text.indexOf('\n', selEnd).let { if (it < 0) text.length else it }

        val block = text.substring(lineStart, lineEnd)
        val lines = block.split('\n')
        val transformed = lines.map { line ->
            if (!outdent) {
                "  $line"
            } else {
                when {
                    line.startsWith("  ") -> line.drop(2)
                    line.startsWith("\t") -> line.drop(1)
                    line.startsWith(" ") -> line.drop(1)
                    else -> line
                }
            }
        }.joinToString("\n")

        val updated = text.substring(0, lineStart) + transformed + text.substring(lineEnd)
        return TextFieldValue(
            text = updated,
            selection = TextRange(lineStart, lineStart + transformed.length)
        )
    }

    fun toggleCommentLine(value: TextFieldValue, language: CodeLanguage): TextFieldValue {
        val text = value.text
        val pos = value.selection.start.coerceIn(0, text.length)
        val lineStart = text.lastIndexOf('\n', (pos - 1).coerceAtLeast(0)).let { if (it < 0) 0 else it + 1 }
        val lineEnd = text.indexOf('\n', pos).let { if (it < 0) text.length else it }
        val line = text.substring(lineStart, lineEnd)
        val trimmed = line.trim()

        val toggled = when (language) {
            CodeLanguage.HTML, CodeLanguage.XML -> {
                if (trimmed.startsWith("<!--") && trimmed.endsWith("-->")) {
                    line.replaceFirst("<!--", "").replaceFirst("-->", "").trimEnd()
                } else {
                    "<!-- $line -->"
                }
            }
            CodeLanguage.CSS -> {
                if (trimmed.startsWith("/*") && trimmed.endsWith("*/")) {
                    line.replaceFirst("/*", "").replaceFirst("*/", "").trimEnd()
                } else {
                    "/* $line */"
                }
            }
            else -> {
                val indent = line.takeWhile { it == ' ' || it == '\t' }
                val body = line.drop(indent.length)
                if (body.startsWith("// ")) {
                    indent + body.removePrefix("// ")
                } else if (body.startsWith("//")) {
                    indent + body.removePrefix("//")
                } else {
                    "$indent// $body"
                }
            }
        }
        val updated = text.substring(0, lineStart) + toggled + text.substring(lineEnd)
        return TextFieldValue(
            text = updated,
            selection = TextRange((lineStart + toggled.length).coerceAtMost(updated.length))
        )
    }

    fun duplicateCurrentLine(value: TextFieldValue): TextFieldValue {
        val text = value.text
        val pos = value.selection.start.coerceIn(0, text.length)
        val lineStart = text.lastIndexOf('\n', (pos - 1).coerceAtLeast(0)).let { if (it < 0) 0 else it + 1 }
        val lineEnd = text.indexOf('\n', pos).let { if (it < 0) text.length else it }
        val line = text.substring(lineStart, lineEnd)
        val updated = text.substring(0, lineEnd) + "\n" + line + text.substring(lineEnd)
        return TextFieldValue(
            text = updated,
            selection = TextRange((lineEnd + 1 + line.length).coerceAtMost(updated.length))
        )
    }

    fun selectCurrentLine(value: TextFieldValue): TextFieldValue {
        val text = value.text
        val pos = value.selection.start.coerceIn(0, text.length)
        val lineStart = text.lastIndexOf('\n', (pos - 1).coerceAtLeast(0)).let { if (it < 0) 0 else it + 1 }
        val lineEnd = text.indexOf('\n', pos).let { if (it < 0) text.length else it }
        return value.copy(selection = TextRange(lineStart, lineEnd))
    }

    fun insertSnippet(value: TextFieldValue, snippet: String): TextFieldValue {
        val text = value.text
        val start = value.selection.min.coerceIn(0, text.length)
        val end = value.selection.max.coerceIn(start, text.length)
        val updated = text.substring(0, start) + snippet + text.substring(end)
        val caret = when (snippet) {
            "{ }" -> start + 2
            "( )" -> start + 1
            "[ ]" -> start + 1
            "<>" -> start + 1
            "\"\"" -> start + 1
            else -> start + snippet.length
        }
        return TextFieldValue(updated, TextRange(caret.coerceIn(0, updated.length)))
    }

    fun selectedText(value: TextFieldValue): String {
        val text = value.text
        val start = value.selection.min.coerceIn(0, text.length)
        val end = value.selection.max.coerceIn(start, text.length)
        return if (start < end) text.substring(start, end) else ""
    }

    fun cutSelection(value: TextFieldValue): Pair<TextFieldValue, String> {
        val text = value.text
        val start = value.selection.min.coerceIn(0, text.length)
        val end = value.selection.max.coerceIn(start, text.length)
        if (start >= end) return value to ""
        val cut = text.substring(start, end)
        val updated = text.substring(0, start) + text.substring(end)
        return TextFieldValue(updated, TextRange(start)) to cut
    }

    fun pasteAtCursor(value: TextFieldValue, clipText: String): TextFieldValue {
        if (clipText.isEmpty()) return value
        val text = value.text
        val start = value.selection.min.coerceIn(0, text.length)
        val end = value.selection.max.coerceIn(start, text.length)
        val updated = buildString(text.length - (end - start) + clipText.length) {
            append(text, 0, start)
            append(clipText)
            append(text, end, text.length)
        }
        val nextCaret = (start + clipText.length).coerceIn(0, updated.length)
        return TextFieldValue(updated, TextRange(nextCaret))
    }

    fun selectAll(value: TextFieldValue): TextFieldValue {
        return value.copy(selection = TextRange(0, value.text.length))
    }

    fun cutAll(value: TextFieldValue): Pair<TextFieldValue, String> {
        return TextFieldValue("", TextRange(0)) to value.text
    }

    // ---- Code Folding (lossless marker-based folding) ----

    private val foldMarkerRegex = Regex("""/\*\s▸\sFolded\s\d+\slines\s\[#(\d+)]\s\*/""")

    fun detectFoldBlocks(text: String): List<FoldBlock> {
        if (text.isEmpty() || text.length > 25_000) return emptyList()
        val lines = text.split('\n')
        val blocks = mutableListOf<FoldBlock>()
        val braceStack = ArrayDeque<Int>()

        for ((idx, line) in lines.withIndex()) {
            if (foldMarkerRegex.containsMatchIn(line)) continue
            for (ch in line) {
                if (ch == '{') {
                    braceStack.addLast(idx)
                } else if (ch == '}' && braceStack.isNotEmpty()) {
                    val openLine = braceStack.removeLast()
                    if (idx > openLine + 1) {
                        blocks.add(FoldBlock(openLine, idx, lines[openLine].trim().take(32)))
                    }
                }
            }
        }

        // Also detect multi-line HTML elements if not covered
        val tagStack = ArrayDeque<Pair<String, Int>>()
        val openTagRegex = Regex("""^\s*<([a-zA-Z][a-zA-Z0-9-]*)\b[^>]*>$""")
        val closeTagRegex = Regex("""^\s*</([a-zA-Z][a-zA-Z0-9-]*)\s*>""")
        val voidTags = setOf("meta", "link", "br", "hr", "img", "input", "base", "!doctype")
        for ((idx, line) in lines.withIndex()) {
            val trim = line.trim()
            if (trim.endsWith("/>") || trim.contains("</")) continue
            val openMatch = openTagRegex.find(trim)
            if (openMatch != null) {
                val tag = openMatch.groupValues[1].lowercase()
                if (tag !in voidTags) {
                    tagStack.addLast(tag to idx)
                }
                continue
            }
            val closeMatch = closeTagRegex.find(trim)
            if (closeMatch != null) {
                val tag = closeMatch.groupValues[1].lowercase()
                val matchIdx = tagStack.indexOfLast { it.first == tag }
                if (matchIdx >= 0) {
                    val (_, openLine) = tagStack.removeAt(matchIdx)
                    if (idx > openLine + 1 && blocks.none { it.startLine == openLine }) {
                        blocks.add(FoldBlock(openLine, idx, "<$tag>"))
                    }
                }
            }
        }

        return blocks.sortedBy { it.startLine }
    }

    fun isFoldedMarkerLine(line: String): Int? =
        foldMarkerRegex.find(line)?.groupValues?.getOrNull(1)?.toIntOrNull()

    fun collapseBlock(tab: EditorTabState, block: FoldBlock): EditorTabState {
        val lines = tab.value.text.split('\n').toMutableList()
        if (block.startLine !in lines.indices || block.endLine !in lines.indices || block.endLine <= block.startLine) {
            return tab
        }
        val tokenId = tab.nextFoldToken
        val hiddenLines = lines.subList(block.startLine + 1, block.endLine + 1).toList()
        val markerLine = "  /* ▸ Folded ${hiddenLines.size} lines [#$tokenId] */"
        val newLines = mutableListOf<String>()
        newLines.addAll(lines.subList(0, block.startLine + 1))
        newLines.add(markerLine)
        if (block.endLine + 1 < lines.size) {
            newLines.addAll(lines.subList(block.endLine + 1, lines.size))
        }
        val updatedText = newLines.joinToString("\n")
        return tab.copy(
            value = TextFieldValue(updatedText, TextRange(0)),
            collapsedSegments = tab.collapsedSegments + (tokenId to hiddenLines),
            nextFoldToken = tokenId + 1
        )
    }

    fun expandFoldToken(tab: EditorTabState, tokenId: Int): EditorTabState {
        val stored = tab.collapsedSegments[tokenId] ?: return tab
        val lines = tab.value.text.split('\n')
        val outLines = mutableListOf<String>()
        var expanded = false
        for (line in lines) {
            if (!expanded && isFoldedMarkerLine(line) == tokenId) {
                outLines.addAll(stored)
                expanded = true
            } else {
                outLines.add(line)
            }
        }
        return tab.copy(
            value = TextFieldValue(outLines.joinToString("\n"), tab.value.selection),
            collapsedSegments = tab.collapsedSegments - tokenId
        )
    }

    fun expandAllFolds(text: String, collapsedSegments: Map<Int, List<String>>): String {
        if (collapsedSegments.isEmpty()) return text
        val lines = text.split('\n')
        val outLines = mutableListOf<String>()
        for (line in lines) {
            val token = isFoldedMarkerLine(line)
            val stored = if (token != null) collapsedSegments[token] else null
            if (stored != null) {
                outLines.addAll(stored)
            } else {
                outLines.add(line)
            }
        }
        return outLines.joinToString("\n")
    }

    // ---- Offline Document Formatter ----

    fun formatCode(raw: String, language: CodeLanguage): String {
        val text = raw.trim()
        if (text.isEmpty()) return raw
        return when (language) {
            CodeLanguage.JSON -> formatJson(text)
            CodeLanguage.HTML, CodeLanguage.XML -> formatMarkup(text)
            CodeLanguage.CSS -> formatBraceLanguage(text)
            CodeLanguage.JS -> formatBraceLanguage(text)
            CodeLanguage.TEXT -> raw
        }
    }

    private fun formatJson(text: String): String {
        return runCatching {
            val trimmed = text.trim()
            if (trimmed.startsWith("[")) JSONArray(trimmed).toString(2)
            else JSONObject(trimmed).toString(2)
        }.getOrDefault(text)
    }

    private fun formatBraceLanguage(text: String): String {
        val out = StringBuilder()
        var indent = 0
        var inString: Char? = null
        var escaped = false
        val normalized = text.lines().joinToString("\n") { it.trim() }

        for (i in normalized.indices) {
            val ch = normalized[i]
            if (inString != null) {
                out.append(ch)
                if (escaped) escaped = false
                else if (ch == '\\') escaped = true
                else if (ch == inString) inString = null
                continue
            }
            when (ch) {
                '"', '\'', '`' -> {
                    inString = ch
                    out.append(ch)
                }
                '{' -> {
                    out.append("{\n")
                    indent++
                    out.append("  ".repeat(indent))
                }
                '}' -> {
                    indent = (indent - 1).coerceAtLeast(0)
                    val trimmedTail = out.toString().trimEnd(' ', '\t')
                    out.setLength(trimmedTail.length)
                    if (!out.endsWith("\n")) out.append('\n')
                    out.append("  ".repeat(indent)).append('}')
                }
                ';' -> {
                    out.append(";\n").append("  ".repeat(indent))
                }
                '\n' -> {
                    if (!out.endsWith("\n")) {
                        out.append('\n').append("  ".repeat(indent))
                    }
                }
                else -> out.append(ch)
            }
        }
        return out.toString()
            .lines()
            .joinToString("\n") { it.trimEnd() }
            .replace(Regex("\n{3,}"), "\n\n")
            .trim() + "\n"
    }

    private fun formatMarkup(text: String): String {
        val voidTags = setOf("meta", "link", "br", "hr", "img", "input", "base", "!doctype", "source")
        val tokens = text.replace(Regex(">\\s+<"), ">\n<").lines().map { it.trim() }.filter { it.isNotEmpty() }
        val sb = StringBuilder()
        var indent = 0
        for (line in tokens) {
            val isClosing = line.startsWith("</")
            if (isClosing) indent = (indent - 1).coerceAtLeast(0)
            sb.append("  ".repeat(indent)).append(line).append('\n')

            val tagMatch = Regex("^<([a-zA-Z0-9!-]+)").find(line)
            val tagName = tagMatch?.groupValues?.getOrNull(1)?.lowercase()
            val selfClosing = line.endsWith("/>") ||
                (tagName != null && tagName in voidTags) ||
                line.startsWith("<!") ||
                (tagName != null && line.contains("</$tagName>", ignoreCase = true))
            if (!isClosing && tagName != null && !selfClosing) {
                indent++
            }
        }
        return sb.toString().trim() + "\n"
    }
}

package com.example.devtools

import android.graphics.Bitmap
import android.graphics.Color
import com.example.editor.CodeLanguage
import com.example.editor.EditorTextEngine
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

data class TextStatsResult(
    val characters: Int,
    val charactersNoSpaces: Int,
    val words: Int,
    val lines: Int,
    val bytesUtf8: Int
)

data class RegexMatchItem(
    val index: Int,
    val range: IntRange,
    val matchedText: String,
    val groups: List<String>
)

data class ColorConversionResult(
    val hex: String,
    val r: Int,
    val g: Int,
    val b: Int,
    val hsl: String,
    val argbInt: Int
)

data class DiffCheckLine(
    val prefix: Char, // '+', '-', ' '
    val leftLine: Int?,
    val rightLine: Int?,
    val text: String
)

object DevToolsEngine {

    // 1. HTML Formatter & Validator
    fun formatHtml(input: String): String = EditorTextEngine.formatCode(input, CodeLanguage.HTML)

    fun validateHtml(html: String): List<String> {
        val issues = mutableListOf<String>()
        if (html.isBlank()) return listOf("HTML input is empty.")
        if (!html.contains("<!doctype", ignoreCase = true)) {
            issues.add("Missing <!DOCTYPE html> declaration.")
        }
        if (!html.contains("<html", ignoreCase = true)) {
            issues.add("Missing root <html> tag.")
        }
        if (!html.contains("viewport", ignoreCase = true)) {
            issues.add("Missing <meta name=\"viewport\"> for mobile responsiveness.")
        }
        val voidTags = setOf("meta", "link", "br", "hr", "img", "input", "base", "source", "!doctype")
        val stack = ArrayDeque<String>()
        val tagRegex = Regex("""<(/?)([a-zA-Z][a-zA-Z0-9-]*)\b([^>]*)>""")
        for (m in tagRegex.findAll(html)) {
            val closing = m.groupValues[1] == "/"
            val name = m.groupValues[2].lowercase()
            val tail = m.groupValues[3]
            if (name in voidTags || tail.trimEnd().endsWith("/")) continue
            if (!closing) {
                stack.addLast(name)
            } else {
                val idx = stack.indexOfLast { it == name }
                if (idx < 0) {
                    issues.add("Unexpected closing tag </$name>.")
                } else {
                    while (stack.size > idx + 1) {
                        val unclosed = stack.removeLast()
                        issues.add("Unclosed <$unclosed> before </$name>.")
                    }
                    stack.removeLast()
                }
            }
        }
        while (stack.isNotEmpty()) {
            issues.add("Unclosed <${stack.removeLast()}> tag at end of document.")
        }
        return if (issues.isEmpty()) listOf("Valid HTML structure: 0 issues detected.") else issues
    }

    // 2. CSS Formatter & Minifier
    fun formatCss(input: String): String = EditorTextEngine.formatCode(input, CodeLanguage.CSS)

    fun minifyCss(input: String): String = input
        .replace(Regex("/\\*[\\s\\S]*?\\*/"), "")
        .replace(Regex("\\s+"), " ")
        .replace(Regex("\\s*([{}:;,])\\s*"), "$1")
        .replace(";}", "}")
        .trim()

    // 3. JavaScript Formatter & Minifier
    fun formatJs(input: String): String = EditorTextEngine.formatCode(input, CodeLanguage.JS)

    fun minifyJs(input: String): String {
        val noComments = input
            .replace(Regex("/\\*[\\s\\S]*?\\*/"), "")
            .replace(Regex("(^|\\s)//[^\\n]*"), "$1")
        return noComments
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(" ")
            .replace(Regex("\\s*([{};,=()])\\s*"), "$1")
            .trim()
    }

    // 4. JSON Formatter & Validator
    fun formatJson(input: String): Result<String> = runCatching {
        val trimmed = input.trim()
        require(trimmed.isNotEmpty()) { "JSON input is empty" }
        if (trimmed.startsWith("[")) JSONArray(trimmed).toString(2)
        else JSONObject(trimmed).toString(2)
    }

    fun minifyJson(input: String): Result<String> = runCatching {
        val trimmed = input.trim()
        require(trimmed.isNotEmpty()) { "JSON input is empty" }
        if (trimmed.startsWith("[")) JSONArray(trimmed).toString()
        else JSONObject(trimmed).toString()
    }

    // 5. Color Picker & Converter
    fun parseHexColor(hexInput: String): Result<ColorConversionResult> = runCatching {
        val clean = hexInput.trim().removePrefix("#")
        val normalized = when (clean.length) {
            3 -> clean.map { "$it$it" }.joinToString("")
            6 -> clean
            8 -> clean.substring(2)
            else -> error("Enter 3, 6, or 8 hex digits (e.g. #1A6DFF)")
        }
        val rgbInt = normalized.toInt(16)
        val r = (rgbInt shr 16) and 0xFF
        val g = (rgbInt shr 8) and 0xFF
        val b = rgbInt and 0xFF
        fromRgb(r, g, b)
    }

    fun fromRgb(r: Int, g: Int, b: Int): ColorConversionResult {
        val cr = r.coerceIn(0, 255)
        val cg = g.coerceIn(0, 255)
        val cb = b.coerceIn(0, 255)
        val hex = String.format(Locale.US, "#%02X%02X%02X", cr, cg, cb)

        val rf = cr / 255.0
        val gf = cg / 255.0
        val bf = cb / 255.0
        val max = maxOf(rf, gf, bf)
        val min = minOf(rf, gf, bf)
        val l = (max + min) / 2.0
        val d = max - min
        val s = if (d == 0.0) 0.0 else d / (1.0 - kotlin.math.abs(2.0 * l - 1.0))
        val h = when {
            d == 0.0 -> 0.0
            max == rf -> 60.0 * (((gf - bf) / d) % 6.0)
            max == gf -> 60.0 * (((bf - rf) / d) + 2.0)
            else -> 60.0 * (((rf - gf) / d) + 4.0)
        }.let { if (it < 0) it + 360.0 else it }

        val argb = (0xFF shl 24) or (cr shl 16) or (cg shl 8) or cb
        return ColorConversionResult(
            hex = hex,
            r = cr,
            g = cg,
            b = cb,
            hsl = "hsl(${h.roundToInt()}, ${(s * 100).roundToInt()}%, ${(l * 100).roundToInt()}%)",
            argbInt = argb
        )
    }

    // 6. Base64
    fun encodeBase64(text: String): String =
        Base64.getEncoder().encodeToString(text.toByteArray(StandardCharsets.UTF_8))

    fun decodeBase64(encoded: String): Result<String> = runCatching {
        String(Base64.getDecoder().decode(encoded.trim()), StandardCharsets.UTF_8)
    }

    // 7. URL Encode / Decode
    fun encodeUrl(text: String): String = URLEncoder.encode(text, "UTF-8")

    fun decodeUrl(text: String): Result<String> = runCatching {
        URLDecoder.decode(text, "UTF-8")
    }

    // 8. Timestamp Converter
    fun formatTimestamp(epochValue: Long, isSeconds: Boolean): Pair<String, String> {
        val ms = if (isSeconds) epochValue * 1000L else epochValue
        val date = Date(ms)
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(date)
        val local = SimpleDateFormat("MMM dd, yyyy HH:mm:ss z", Locale.US).format(date)
        return iso to local
    }

    // 9. Regex Tester
    fun testRegex(
        pattern: String,
        sample: String,
        ignoreCase: Boolean = false,
        multiline: Boolean = false
    ): Result<List<RegexMatchItem>> = runCatching {
        require(pattern.isNotEmpty()) { "Pattern cannot be empty" }
        val opts = buildSet {
            if (ignoreCase) add(RegexOption.IGNORE_CASE)
            if (multiline) add(RegexOption.MULTILINE)
        }
        val regex = Regex(pattern, opts)
        regex.findAll(sample).take(100).mapIndexed { i, match ->
            RegexMatchItem(
                index = i + 1,
                range = match.range,
                matchedText = match.value,
                groups = match.groupValues.drop(1)
            )
        }.toList()
    }

    // 10. Text / Word / Line Counter
    fun countTextStats(text: String): TextStatsResult {
        val trimmed = text.trim()
        val words = if (trimmed.isEmpty()) 0 else trimmed.split(Regex("\\s+")).size
        val lines = if (text.isEmpty()) 0 else text.count { it == '\n' } + 1
        return TextStatsResult(
            characters = text.length,
            charactersNoSpaces = text.count { !it.isWhitespace() },
            words = words,
            lines = lines,
            bytesUtf8 = text.toByteArray(StandardCharsets.UTF_8).size
        )
    }

    // 11. Hash Generator
    fun computeHash(input: String, algorithm: String): String {
        val digest = MessageDigest.getInstance(algorithm)
            .digest(input.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    // 12. QR Code Generator (pure Kotlin ISO-18004 Byte-mode Versions 1..6 ECC-L)
    fun generateQrMatrix(text: String): Array<BooleanArray> = QrCodeEncoder.encode(text)

    fun renderQrBitmap(matrix: Array<BooleanArray>, pixelSize: Int = 360): Bitmap {
        val n = matrix.size
        val quiet = 2
        val totalModules = n + quiet * 2
        val cell = (pixelSize / totalModules).coerceAtLeast(4)
        val dim = totalModules * cell
        val bmp = Bitmap.createBitmap(dim, dim, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.WHITE)
        for (r in 0 until n) {
            for (c in 0 until n) {
                if (matrix[r][c]) {
                    val startX = (c + quiet) * cell
                    val startY = (r + quiet) * cell
                    for (py in startY until startY + cell) {
                        for (px in startX until startX + cell) {
                            bmp.setPixel(px, py, Color.BLACK)
                        }
                    }
                }
            }
        }
        return bmp
    }

    // 14. HTML Entity Converter
    fun encodeHtmlEntities(text: String): String = buildString {
        for (ch in text) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(ch)
            }
        }
    }

    fun decodeHtmlEntities(text: String): String = text
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")

    // 15. Code Diff Checker (LCS line diff)
    fun computeLineDiff(left: String, right: String): List<DiffCheckLine> {
        val a = left.lines()
        val b = right.lines()
        val m = a.size
        val n = b.size
        val dp = Array(m + 1) { IntArray(n + 1) }
        for (i in m - 1 downTo 0) {
            for (j in n - 1 downTo 0) {
                dp[i][j] = if (a[i] == b[j]) dp[i + 1][j + 1] + 1
                else maxOf(dp[i + 1][j], dp[i][j + 1])
            }
        }
        val out = mutableListOf<DiffCheckLine>()
        var i = 0
        var j = 0
        while (i < m && j < n) {
            when {
                a[i] == b[j] -> {
                    out.add(DiffCheckLine(' ', i + 1, j + 1, a[i]))
                    i++; j++
                }
                dp[i + 1][j] >= dp[i][j + 1] -> {
                    out.add(DiffCheckLine('-', i + 1, null, a[i]))
                    i++
                }
                else -> {
                    out.add(DiffCheckLine('+', null, j + 1, b[j]))
                    j++
                }
            }
        }
        while (i < m) {
            out.add(DiffCheckLine('-', i + 1, null, a[i]))
            i++
        }
        while (j < n) {
            out.add(DiffCheckLine('+', null, j + 1, b[j]))
            j++
        }
        return out
    }
}

/**
 * Pure Kotlin ISO-18004 QR Code Matrix generator (Versions 1..6, Byte mode, Error Correction L).
 */
private object QrCodeEncoder {
    private data class QrSpec(val version: Int, val dataBytes: Int, val eccBytes: Int)

    private val specs = listOf(
        QrSpec(1, 19, 7),
        QrSpec(2, 34, 10),
        QrSpec(3, 55, 15),
        QrSpec(4, 80, 20),
        QrSpec(5, 108, 26),
        QrSpec(6, 136, 36)
    )

    private val alignPositions = mapOf(
        1 to emptyList(),
        2 to listOf(6, 18),
        3 to listOf(6, 22),
        4 to listOf(6, 26),
        5 to listOf(6, 30),
        6 to listOf(6, 34)
    )

    fun encode(text: String): Array<BooleanArray> {
        val payload = text.ifEmpty { "https://zenix.local" }
            .toByteArray(StandardCharsets.UTF_8)
            .let { if (it.size > 130) it.copyOf(130) else it }

        val spec = specs.firstOrNull { payload.size + 2 <= it.dataBytes } ?: specs.last()
        val size = 17 + spec.version * 4
        val grid = Array(size) { BooleanArray(size) }
        val isFunction = Array(size) { BooleanArray(size) }

        fun setFunc(r: Int, c: Int, black: Boolean) {
            if (r in 0 until size && c in 0 until size) {
                grid[r][c] = black
                isFunction[r][c] = true
            }
        }

        fun drawFinder(top: Int, left: Int) {
            for (dy in -1..7) {
                for (dx in -1..7) {
                    val r = top + dy
                    val c = left + dx
                    if (r !in 0 until size || c !in 0 until size) continue
                    val black = (dy in 0..6 && dx in 0..6) && (
                        dy == 0 || dy == 6 || dx == 0 || dx == 6 || (dy in 2..4 && dx in 2..4)
                        )
                    setFunc(r, c, black)
                }
            }
        }

        drawFinder(0, 0)
        drawFinder(0, size - 7)
        drawFinder(size - 7, 0)

        // Timing patterns
        for (i in 8 until size - 8) {
            val black = (i % 2 == 0)
            if (!isFunction[6][i]) setFunc(6, i, black)
            if (!isFunction[i][6]) setFunc(i, 6, black)
        }

        // Alignment patterns
        val posList = alignPositions[spec.version].orEmpty()
        for (r in posList) {
            for (c in posList) {
                if (isFunction[r][c]) continue
                for (dy in -2..2) {
                    for (dx in -2..2) {
                        val black = kotlin.math.abs(dy) == 2 || kotlin.math.abs(dx) == 2 || (dy == 0 && dx == 0)
                        setFunc(r + dy, c + dx, black)
                    }
                }
            }
        }

        // Dark module
        setFunc(size - 8, 8, true)

        // Reserve format info areas
        for (i in 0..8) {
            if (!isFunction[8][i]) setFunc(8, i, false)
            if (!isFunction[i][8]) setFunc(i, 8, false)
            if (i < 8) {
                setFunc(8, size - 1 - i, false)
                setFunc(size - 1 - i, 8, false)
            }
        }

        // Build Byte-mode bit stream
        val bits = mutableListOf<Int>()
        fun appendBits(value: Int, len: Int) {
            for (i in len - 1 downTo 0) bits.add((value ushr i) and 1)
        }
        appendBits(0b0100, 4) // Byte mode
        appendBits(payload.size, 8)
        for (b in payload) appendBits(b.toInt() and 0xFF, 8)
        val capacityBits = spec.dataBytes * 8
        repeat(minOf(4, capacityBits - bits.size)) { bits.add(0) }
        while (bits.size % 8 != 0) bits.add(0)
        var padIdx = 0
        while (bits.size < capacityBits) {
            appendBits(if (padIdx % 2 == 0) 0xEC else 0x11, 8)
            padIdx++
        }

        val dataCodewords = ByteArray(spec.dataBytes) { i ->
            var v = 0
            for (bit in 0 until 8) v = (v shl 1) or bits[i * 8 + bit]
            v.toByte()
        }
        val eccCodewords = computeReedSolomon(dataCodewords, spec.eccBytes)
        val allCodewords = dataCodewords + eccCodewords

        // Place codewords zig-zag
        var bitIndex = 0
        val totalBits = allCodewords.size * 8
        var up = true
        var right = size - 1
        while (right >= 1) {
            if (right == 6) right--
            for (vert in 0 until size) {
                val r = if (up) size - 1 - vert else vert
                for (dx in 0..1) {
                    val c = right - dx
                    if (!isFunction[r][c] && bitIndex < totalBits) {
                        val b = (allCodewords[bitIndex / 8].toInt() ushr (7 - (bitIndex % 8))) and 1
                        val masked = if ((r + c) % 2 == 0) b xor 1 else b // Mask 0
                        grid[r][c] = masked == 1
                        bitIndex++
                    }
                }
            }
            up = !up
            right -= 2
        }

        // Format info for ECC-L (01) + Mask 0 (000) -> 0b01000 BCH encoded + mask 0x5412 = 0x77C4 (MSB first)
        val formatBits = 0b111011111000100
        for (i in 0..14) {
            val black = ((formatBits ushr i) and 1) == 1
            if (i < 6) grid[8][i] = black
            else if (i < 8) grid[8][i + 1] = black
            else grid[8][size - 15 + i] = black

            if (i < 8) grid[size - 1 - i][8] = black
            else if (i < 9) grid[15 - i][8] = black
            else grid[14 - i][8] = black
        }
        grid[size - 8][8] = true

        return grid
    }

    private fun computeReedSolomon(data: ByteArray, eccLen: Int): ByteArray {
        val gen = IntArray(eccLen)
        gen[eccLen - 1] = 1
        var root = 1
        for (i in 0 until eccLen) {
            for (j in 0 until eccLen) {
                gen[j] = gfMul(gen[j], root)
                if (j + 1 < eccLen) gen[j] = gen[j] xor gen[j + 1]
            }
            root = gfMul(root, 2)
        }
        val rem = IntArray(eccLen)
        for (b in data) {
            val factor = (b.toInt() and 0xFF) xor rem[0]
            System.arraycopy(rem, 1, rem, 0, eccLen - 1)
            rem[eccLen - 1] = 0
            for (i in 0 until eccLen) {
                rem[i] = rem[i] xor gfMul(gen[i], factor)
            }
        }
        return ByteArray(eccLen) { rem[it].toByte() }
    }

    private fun gfMul(a: Int, b: Int): Int {
        var x = a
        var y = b
        var res = 0
        repeat(8) {
            if ((y and 1) != 0) res = res xor x
            val hi = x and 0x80
            x = (x shl 1) and 0xFF
            if (hi != 0) x = x xor 0x1D
            y = y ushr 1
        }
        return res
    }
}

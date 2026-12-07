package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.EnhancedEncryption
import androidx.compose.material.icons.filled.FindInPage
import androidx.compose.material.icons.filled.FormatAlignLeft
import androidx.compose.material.icons.filled.Html
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Numbers
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material.icons.filled.Style
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.devtools.ApkEditorTool
import com.example.devtools.DevToolsEngine
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ZenixCrimson
import com.example.ui.theme.ZenixEmerald

enum class DevToolId(val title: String, val subtitle: String, val icon: ImageVector) {
    APK_EDITOR("APK Editor", "Edit manifest, permissions, icon & re-sign", Icons.Default.Android),
    HTML_FORMAT_VALIDATE("HTML Formatter", "Format & validate HTML5", Icons.Default.Html),
    CSS_TOOLS("CSS Formatter & Minifier", "Beautify or minify CSS", Icons.Default.Style),
    JS_TOOLS("JS Formatter & Minifier", "Beautify or minify JS", Icons.Default.Code),
    JSON_TOOLS("JSON Formatter & Validator", "Validate, format & minify JSON", Icons.Default.DataObject),
    COLOR_CONVERTER("Color Picker & Converter", "HEX, RGB & HSL sliders", Icons.Default.ColorLens),
    BASE64("Base64 Encoder / Decoder", "UTF-8 safe Base64", Icons.Default.Build),
    URL_CODEC("URL Encoder / Decoder", "Percent-encode & decode URLs", Icons.Default.Link),
    TIMESTAMP("Timestamp Converter", "Epoch ms/sec to ISO & Local", Icons.Default.Schedule),
    REGEX_TESTER("Regex Tester", "Test patterns & capture groups", Icons.Default.FindInPage),
    TEXT_COUNTER("Character & Word Counter", "Chars, words, lines & UTF-8", Icons.Default.FormatAlignLeft),
    HASH_GEN("Hash Generator", "MD5, SHA-1, SHA-256, SHA-512", Icons.Default.EnhancedEncryption),
    QR_GEN("QR Code Generator", "Generate scannable QR matrix", Icons.Default.QrCode2),
    VIEWPORT_TESTER("Responsive Size Tester", "Device breakpoints & px/rem", Icons.Default.Screenshot),
    HTML_ENTITIES("HTML Entity Converter", "Escape & unescape entities", Icons.Default.Numbers),
    CODE_DIFF("Code Diff Checker", "Line-by-line code comparison", Icons.Default.CompareArrows)
}

@Composable
fun DevToolsScreen(
    onToast: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTool by remember { mutableStateOf<DevToolId?>(null) }

    if (selectedTool != null) {
        BackHandler { selectedTool = null }
        ToolWorkbenchScreen(
            tool = selectedTool!!,
            onBack = { selectedTool = null },
            onToast = onToast,
            modifier = modifier
        )
        return
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 700.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Developer Toolkit",
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Text(
                        text = "16 offline utilities built for Web & Android packaging • AJIT // ZENIX",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            val rows = DevToolId.entries.chunked(2)
            items(rows.size) { rowIdx ->
                val pair = rows[rowIdx]
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    pair.forEach { tool ->
                        Surface(
                            onClick = { selectedTool = tool },
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = tool.icon,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(26.dp)
                                )
                                Text(
                                    text = tool.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                                Text(
                                    text = tool.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2
                                )
                            }
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }

            item { Spacer(Modifier.height(14.dp)) }
        }
    }
}

@Composable
private fun ToolWorkbenchScreen(
    tool: DevToolId,
    onBack: () -> Unit,
    onToast: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current

    Column(modifier = modifier.fillMaxSize()) {
        Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Toolkit")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(tool.title, style = MaterialTheme.typography.titleMedium)
                    Text(tool.subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 700.dp),
                contentPadding = PaddingValues(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    when (tool) {
                        DevToolId.HTML_FORMAT_VALIDATE -> TextFormatterTool(
                            initial = "<div class=\"card\"><h1>Hello Zenix</h1><p>Test</p></div>",
                            primaryLabel = "Format HTML",
                            secondaryLabel = "Validate HTML",
                            onPrimary = { DevToolsEngine.formatHtml(it) },
                            onSecondary = { DevToolsEngine.validateHtml(it).joinToString("\n• ", prefix = "• ") },
                            onCopy = { clipboard.setText(AnnotatedString(it)); onToast("Copied output") }
                        )

                        DevToolId.CSS_TOOLS -> TextFormatterTool(
                            initial = "body { background: #090f1d; color: #fff; margin: 0; }",
                            primaryLabel = "Format CSS",
                            secondaryLabel = "Minify CSS",
                            onPrimary = { DevToolsEngine.formatCss(it) },
                            onSecondary = { DevToolsEngine.minifyCss(it) },
                            onCopy = { clipboard.setText(AnnotatedString(it)); onToast("Copied output") }
                        )

                        DevToolId.JS_TOOLS -> TextFormatterTool(
                            initial = "function greet(name){console.log('Hello '+name);return true;}",
                            primaryLabel = "Format JS",
                            secondaryLabel = "Minify JS",
                            onPrimary = { DevToolsEngine.formatJs(it) },
                            onSecondary = { DevToolsEngine.minifyJs(it) },
                            onCopy = { clipboard.setText(AnnotatedString(it)); onToast("Copied output") }
                        )

                        DevToolId.JSON_TOOLS -> TextFormatterTool(
                            initial = "{\"app\":\"Zenix\",\"version\":2,\"features\":[\"APK\",\"AAB\"]}",
                            primaryLabel = "Format & Validate",
                            secondaryLabel = "Minify JSON",
                            onPrimary = {
                                DevToolsEngine.formatJson(it).fold(
                                    onSuccess = { ok -> ok },
                                    onFailure = { err -> "JSON Error: ${err.message}" }
                                )
                            },
                            onSecondary = {
                                DevToolsEngine.minifyJson(it).fold(
                                    onSuccess = { ok -> ok },
                                    onFailure = { err -> "JSON Error: ${err.message}" }
                                )
                            },
                            onCopy = { clipboard.setText(AnnotatedString(it)); onToast("Copied JSON") }
                        )

                        DevToolId.BASE64 -> TextFormatterTool(
                            initial = "Zenix Web2APK Studio",
                            primaryLabel = "Encode Base64",
                            secondaryLabel = "Decode Base64",
                            onPrimary = { DevToolsEngine.encodeBase64(it) },
                            onSecondary = { DevToolsEngine.decodeBase64(it).getOrElse { e -> "Invalid Base64: ${e.message}" } },
                            onCopy = { clipboard.setText(AnnotatedString(it)); onToast("Copied Base64") }
                        )

                        DevToolId.URL_CODEC -> TextFormatterTool(
                            initial = "https://example.com/search?q=zenix web2apk&mode=apk",
                            primaryLabel = "URL Encode",
                            secondaryLabel = "URL Decode",
                            onPrimary = { DevToolsEngine.encodeUrl(it) },
                            onSecondary = { DevToolsEngine.decodeUrl(it).getOrElse { e -> "Decode error: ${e.message}" } },
                            onCopy = { clipboard.setText(AnnotatedString(it)); onToast("Copied result") }
                        )

                        DevToolId.HTML_ENTITIES -> TextFormatterTool(
                            initial = "<script>alert('Zenix & APK')</script>",
                            primaryLabel = "Encode Entities",
                            secondaryLabel = "Decode Entities",
                            onPrimary = { DevToolsEngine.encodeHtmlEntities(it) },
                            onSecondary = { DevToolsEngine.decodeHtmlEntities(it) },
                            onCopy = { clipboard.setText(AnnotatedString(it)); onToast("Copied text") }
                        )

                        DevToolId.COLOR_CONVERTER -> ColorPickerTool(onCopy = { clipboard.setText(AnnotatedString(it)); onToast("Copied $it") })
                        DevToolId.TIMESTAMP -> TimestampTool(onCopy = { clipboard.setText(AnnotatedString(it)); onToast("Copied $it") })
                        DevToolId.REGEX_TESTER -> RegexTesterTool()
                        DevToolId.TEXT_COUNTER -> TextCounterTool()
                        DevToolId.HASH_GEN -> HashGeneratorTool(onCopy = { clipboard.setText(AnnotatedString(it)); onToast("Copied hash") })
                        DevToolId.QR_GEN -> QrGeneratorTool()
                        DevToolId.VIEWPORT_TESTER -> ViewportTesterTool()
                        DevToolId.CODE_DIFF -> DiffCheckerTool()
                        DevToolId.APK_EDITOR -> ApkEditorTool(onToast = onToast)
                    }
                }
            }
        }
    }
}

@Composable
private fun TextFormatterTool(
    initial: String,
    primaryLabel: String,
    secondaryLabel: String,
    onPrimary: (String) -> String,
    onSecondary: (String) -> String,
    onCopy: (String) -> Unit
) {
    var input by remember { mutableStateOf(initial) }
    var output by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            label = { Text("Input") },
            minLines = 5,
            maxLines = 10,
            modifier = Modifier.fillMaxWidth()
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = { output = onPrimary(input) }, modifier = Modifier.weight(1f)) {
                Text(primaryLabel, maxLines = 1)
            }
            OutlinedButton(onClick = { output = onSecondary(input) }, modifier = Modifier.weight(1f)) {
                Text(secondaryLabel, maxLines = 1)
            }
        }
        if (output.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Output", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        IconButton(onClick = { onCopy(output) }, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Default.ContentCopy, contentDescription = "Copy Output", modifier = Modifier.size(16.dp))
                        }
                    }
                    Text(output, fontFamily = JetBrainsMonoFontFamily, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun ColorPickerTool(onCopy: (String) -> Unit) {
    var r by remember { mutableFloatStateOf(26f) }
    var g by remember { mutableFloatStateOf(109f) }
    var b by remember { mutableFloatStateOf(255f) }
    var hexInput by remember { mutableStateOf("#1A6DFF") }
    val converted = remember(r, g, b) { DevToolsEngine.fromRgb(r.toInt(), g.toInt(), b.toInt()) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(84.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(converted.argbInt))
        )
        OutlinedTextField(
            value = hexInput,
            onValueChange = {
                hexInput = it
                DevToolsEngine.parseHexColor(it).onSuccess { res ->
                    r = res.r.toFloat(); g = res.g.toFloat(); b = res.b.toFloat()
                }
            },
            label = { Text("HEX Color") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Text("Red: ${converted.r}", style = MaterialTheme.typography.labelMedium)
        Slider(value = r, onValueChange = { r = it; hexInput = DevToolsEngine.fromRgb(it.toInt(), g.toInt(), b.toInt()).hex }, valueRange = 0f..255f)
        Text("Green: ${converted.g}", style = MaterialTheme.typography.labelMedium)
        Slider(value = g, onValueChange = { g = it; hexInput = DevToolsEngine.fromRgb(r.toInt(), it.toInt(), b.toInt()).hex }, valueRange = 0f..255f)
        Text("Blue: ${converted.b}", style = MaterialTheme.typography.labelMedium)
        Slider(value = b, onValueChange = { b = it; hexInput = DevToolsEngine.fromRgb(r.toInt(), g.toInt(), it.toInt()).hex }, valueRange = 0f..255f)

        listOf(
            "HEX" to converted.hex,
            "RGB" to "rgb(${converted.r}, ${converted.g}, ${converted.b})",
            "HSL" to converted.hsl
        ).forEach { (k, v) ->
            Surface(
                onClick = { onCopy(v) },
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("$k: $v", fontFamily = JetBrainsMonoFontFamily, fontSize = 13.sp)
                    Icon(Icons.Default.ContentCopy, contentDescription = "Copy $k", modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun TimestampTool(onCopy: (String) -> Unit) {
    var input by remember { mutableStateOf(System.currentTimeMillis().toString()) }
    var isSeconds by remember { mutableStateOf(false) }
    val num = input.trim().toLongOrNull()
    val formatted = remember(num, isSeconds) { num?.let { DevToolsEngine.formatTimestamp(it, isSeconds) } }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = input,
            onValueChange = { input = it.filter { c -> c.isDigit() || c == '-' } },
            label = { Text(if (isSeconds) "Unix Epoch (Seconds)" else "Unix Epoch (Milliseconds)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !isSeconds, onClick = { isSeconds = false }, label = { Text("Milliseconds") })
            FilterChip(selected = isSeconds, onClick = { isSeconds = true }, label = { Text("Seconds") })
            OutlinedButton(onClick = {
                input = if (isSeconds) (System.currentTimeMillis() / 1000L).toString() else System.currentTimeMillis().toString()
            }) { Text("Now") }
        }
        if (formatted != null) {
            listOf("ISO-8601 UTC" to formatted.first, "Local Date" to formatted.second).forEach { (label, valStr) ->
                Surface(
                    onClick = { onCopy(valStr) },
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        Text(valStr, fontFamily = JetBrainsMonoFontFamily, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun RegexTesterTool() {
    var pattern by remember { mutableStateOf("""\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Z|a-z]{2,}\b""") }
    var sample by remember { mutableStateOf("Contact dev@zenix.app or ajit@studio.io for APK support.") }
    var ignoreCase by remember { mutableStateOf(false) }
    val result = remember(pattern, sample, ignoreCase) {
        DevToolsEngine.testRegex(pattern, sample, ignoreCase)
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(value = pattern, onValueChange = { pattern = it }, label = { Text("Regex Pattern") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = ignoreCase, onClick = { ignoreCase = !ignoreCase }, label = { Text("Ignore Case (i)") })
        }
        OutlinedTextField(value = sample, onValueChange = { sample = it }, label = { Text("Test Input") }, minLines = 4, modifier = Modifier.fillMaxWidth())
        result.fold(
            onSuccess = { list ->
                Text("${list.size} match(es) found", style = MaterialTheme.typography.titleSmall, color = ZenixEmerald)
                list.forEach { m ->
                    Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "#${m.index} [${m.range.first}..${m.range.last}]: ${m.matchedText}",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            },
            onFailure = { err ->
                Text("Regex Error: ${err.message}", color = ZenixCrimson, style = MaterialTheme.typography.bodySmall)
            }
        )
    }
}

@Composable
private fun TextCounterTool() {
    var text by remember { mutableStateOf("Zenix Web2APK Studio\nBuild HTML/CSS/JS into signed APK & AAB.") }
    val stats = remember(text) { DevToolsEngine.countTextStats(text) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(value = text, onValueChange = { text = it }, label = { Text("Paste text or code") }, minLines = 6, modifier = Modifier.fillMaxWidth())
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatBadge("Chars", stats.characters.toString(), Modifier.weight(1f))
            StatBadge("No Space", stats.charactersNoSpaces.toString(), Modifier.weight(1f))
            StatBadge("Words", stats.words.toString(), Modifier.weight(1f))
            StatBadge("Lines", stats.lines.toString(), Modifier.weight(1f))
        }
        Text("UTF-8 payload size: ${stats.bytesUtf8} bytes", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun StatBadge(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceVariant, modifier = modifier) {
        Column(modifier = Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, fontFamily = JetBrainsMonoFontFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun HashGeneratorTool(onCopy: (String) -> Unit) {
    var input by remember { mutableStateOf("AJIT // ZENIX") }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(value = input, onValueChange = { input = it }, label = { Text("Input String") }, minLines = 3, modifier = Modifier.fillMaxWidth())
        listOf("MD5", "SHA-1", "SHA-256", "SHA-512").forEach { alg ->
            val hash = remember(input, alg) { DevToolsEngine.computeHash(input, alg) }
            Surface(onClick = { onCopy(hash) }, shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(alg, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    Text(hash, fontFamily = JetBrainsMonoFontFamily, fontSize = 11.5.sp)
                }
            }
        }
    }
}

@Composable
private fun QrGeneratorTool() {
    var payload by remember { mutableStateOf("https://zenix.local/") }
    val qrBitmap = remember(payload) {
        val matrix = DevToolsEngine.generateQrMatrix(payload)
        DevToolsEngine.renderQrBitmap(matrix, 420)
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = payload,
            onValueChange = { if (it.length <= 125) payload = it },
            label = { Text("URL or Text (max 125 chars)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Surface(shape = RoundedCornerShape(18.dp), color = Color.White, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
            Image(
                bitmap = qrBitmap.asImageBitmap(),
                contentDescription = "Generated QR Code",
                modifier = Modifier
                    .padding(14.dp)
                    .size(220.dp)
            )
        }
        Text("ISO-18004 QR Matrix generated offline", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ViewportTesterTool() {
    var widthPx by remember { mutableIntStateOf(390) }
    var heightPx by remember { mutableIntStateOf(844) }
    val presets = listOf(
        Triple("iPhone 15 / Pixel", 390, 844),
        Triple("Small Android", 360, 740),
        Triple("Foldable Unfolded", 674, 841),
        Triple("Tablet Portrait", 768, 1024),
        Triple("Desktop HD", 1280, 720)
    )
    val breakpoint = when {
        widthPx < 576 -> "xs (<576px Mobile)"
        widthPx < 768 -> "sm (576px–767px Large Phone)"
        widthPx < 992 -> "md (768px–991px Tablet)"
        widthPx < 1200 -> "lg (992px–1199px Laptop)"
        else -> "xl (>=1200px Desktop)"
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            presets.forEach { (name, w, h) ->
                FilterChip(
                    selected = widthPx == w && heightPx == h,
                    onClick = { widthPx = w; heightPx = h },
                    label = { Text(name, fontSize = 11.sp) }
                )
            }
        }
        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${widthPx}px × ${heightPx}px", style = MaterialTheme.typography.headlineSmall, fontFamily = JetBrainsMonoFontFamily)
                Text("CSS Breakpoint: $breakpoint", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Text("Aspect Ratio: ${String.format(java.util.Locale.US, "%.2f", widthPx.toFloat() / heightPx.coerceAtLeast(1))}:1 • 1rem ≈ 16px (${String.format(java.util.Locale.US, "%.1f", widthPx / 16f)}rem width)", style = MaterialTheme.typography.bodySmall)
                Text("@media (max-width: ${widthPx}px) { /* active rule */ }", fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, color = ZenixEmerald)
            }
        }
    }
}

@Composable
private fun DiffCheckerTool() {
    var left by remember { mutableStateOf("<h1>Zenix v1</h1>\n<p>Old text</p>\n<button>Go</button>") }
    var right by remember { mutableStateOf("<h1>Zenix v2</h1>\n<p>Old text</p>\n<button>Build APK</button>\n<span>New</span>") }
    val diff = remember(left, right) { DevToolsEngine.computeLineDiff(left, right) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(value = left, onValueChange = { left = it }, label = { Text("Original Code") }, minLines = 4, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = right, onValueChange = { right = it }, label = { Text("Modified Code") }, minLines = 4, modifier = Modifier.fillMaxWidth())
        Surface(shape = RoundedCornerShape(14.dp), color = Color(0xFF0A101E), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                diff.forEach { d ->
                    val bg = when (d.prefix) {
                        '+' -> ZenixEmerald.copy(alpha = 0.16f)
                        '-' -> ZenixCrimson.copy(alpha = 0.16f)
                        else -> Color.Transparent
                    }
                    val fg = when (d.prefix) {
                        '+' -> Color(0xFF6EE7B7)
                        '-' -> Color(0xFFFDA4AF)
                        else -> Color(0xFF94A3B8)
                    }
                    Text(
                        text = "${d.prefix} ${d.text}",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.5.sp,
                        color = fg,
                        modifier = Modifier.fillMaxWidth().background(bg).padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }
            }
        }
    }
}

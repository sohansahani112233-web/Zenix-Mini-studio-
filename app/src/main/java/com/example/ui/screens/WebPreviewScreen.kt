package com.example.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.TabletAndroid
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.model.ConsoleLogEntry
import com.example.model.ProjectEntity
import com.example.ui.components.parseColorSafe
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ZenixAmber
import com.example.ui.theme.ZenixCrimson
import com.example.ui.theme.ZenixEmerald
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

enum class PreviewViewport(val label: String, val widthDp: Int?) {
    FIT("Responsive", null),
    MOBILE("Mobile 375", 375),
    TABLET("Tablet 768", 768),
    DESKTOP("Desktop 1100", 1100)
}

private class WebViewBridgeState {
    var wwwRoot: File? = null
    var homeRel: String = "index.html"
    var homeDirPrefix: String = ""
    var isHttpTarget: Boolean = false
    var externalLinksInBrowser: Boolean = true
    var onConsoleEntry: (ConsoleLogEntry) -> Unit = {}
}

@Composable
fun WebPreviewScreen(
    title: String,
    targetUrlOrFile: String,
    project: ProjectEntity?,
    onClose: () -> Unit,
    onAskAiFix: ((List<ConsoleLogEntry>) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var viewport by remember { mutableStateOf(PreviewViewport.FIT) }
    var fitToScreen by remember { mutableStateOf(true) }
    var userZoom by remember { mutableFloatStateOf(1.0f) }
    var isFullscreen by remember { mutableStateOf(false) }
    var showConsoleDrawer by remember { mutableStateOf(false) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    var backTrigger by remember { mutableIntStateOf(0) }
    val consoleLogs = remember { mutableStateListOf<ConsoleLogEntry>() }
    val errorCount = consoleLogs.count { it.level == "ERROR" }

    val hideTitleBar = isFullscreen || project?.hideTitleBar == true || project?.fullscreenMode == true
    val titleBarColor = parseColorSafe(project?.titleBarColorHex ?: "#3F51B5", Color(0xFF3F51B5))

    Column(modifier = modifier.fillMaxSize()) {
        if (!hideTitleBar) {
            Surface(
                color = titleBarColor,
                shadowElevation = 4.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { backTrigger++ },
                        modifier = Modifier.testTag("preview_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Zenix Live Preview • ${viewport.label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.8f),
                            maxLines = 1
                        )
                    }
                    IconButton(onClick = { showConsoleDrawer = !showConsoleDrawer }) {
                        Icon(
                            imageVector = Icons.Default.Terminal,
                            contentDescription = "Toggle JS Console",
                            tint = if (errorCount > 0) ZenixCrimson else Color.White
                        )
                    }
                    IconButton(onClick = { isFullscreen = !isFullscreen }) {
                        Icon(
                            imageVector = Icons.Default.Fullscreen,
                            contentDescription = "Fullscreen Preview",
                            tint = Color.White
                        )
                    }
                    IconButton(onClick = { reloadNonce++ }) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Reload",
                            tint = Color.White
                        )
                    }
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("preview_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close Preview",
                            tint = Color.White
                        )
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { reloadNonce++ }) {
                    Icon(Icons.Default.Refresh, contentDescription = "Reload")
                }
                IconButton(onClick = { isFullscreen = false }) {
                    Icon(Icons.Default.FullscreenExit, contentDescription = "Exit Fullscreen")
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("preview_close_button")
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close Preview")
                }
            }
        }

        // Viewport Preset + Zoom & Fit Toolbar
        if (!isFullscreen) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PreviewViewport.entries.forEach { preset ->
                    val icon = when (preset) {
                        PreviewViewport.FIT -> null
                        PreviewViewport.MOBILE -> Icons.Default.PhoneAndroid
                        PreviewViewport.TABLET -> Icons.Default.TabletAndroid
                        PreviewViewport.DESKTOP -> Icons.Default.DesktopWindows
                    }
                    FilterChip(
                        selected = viewport == preset,
                        onClick = {
                            viewport = preset
                            userZoom = 1.0f
                            fitToScreen = true
                        },
                        label = { Text(preset.label, fontSize = 11.sp) },
                        leadingIcon = if (icon != null) {
                            { Icon(icon, contentDescription = null, modifier = Modifier.size(14.dp)) }
                        } else null
                    )
                }

                if (viewport.widthDp != null) {
                    FilterChip(
                        selected = fitToScreen,
                        onClick = { fitToScreen = !fitToScreen },
                        label = { Text("Fit", fontSize = 11.sp) },
                        leadingIcon = {
                            Icon(Icons.Default.FitScreen, contentDescription = null, modifier = Modifier.size(14.dp))
                        }
                    )
                }

                // Zoom Controls
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    ) {
                        IconButton(
                            onClick = { userZoom = (userZoom - 0.15f).coerceAtLeast(0.5f) },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(Icons.Default.Remove, contentDescription = "Zoom Out", modifier = Modifier.size(14.dp))
                        }
                        TextButton(
                            onClick = { userZoom = 1.0f },
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                        ) {
                            Text("${(userZoom * 100).roundToInt()}%", fontSize = 11.sp, fontFamily = JetBrainsMonoFontFamily)
                        }
                        IconButton(
                            onClick = { userZoom = (userZoom + 0.15f).coerceAtMost(2.0f) },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "Zoom In", modifier = Modifier.size(14.dp))
                        }
                    }
                }

                FilterChip(
                    selected = showConsoleDrawer,
                    onClick = { showConsoleDrawer = !showConsoleDrawer },
                    label = {
                        Text(
                            if (errorCount > 0) "Console ($errorCount err)" else "Console (${consoleLogs.size})",
                            fontSize = 11.sp,
                            color = if (errorCount > 0) ZenixCrimson else MaterialTheme.colorScheme.onSurface
                        )
                    },
                    leadingIcon = {
                        Icon(Icons.Default.Terminal, contentDescription = null, modifier = Modifier.size(14.dp))
                    }
                )
            }
        }

        // Scaled Viewport Container (renders true logical CSS width 375 / 768 / 1100 and scales proportionally)
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Color(0xFF060B16)),
            contentAlignment = Alignment.TopCenter
        ) {
            val targetWidthDp = viewport.widthDp
            val horizontalScroll = rememberScrollState()
            val framePadDp = if (targetWidthDp != null) 12.dp else 0.dp
            val availW = (maxWidth - framePadDp).coerceAtLeast(120.dp)
            val availH = (maxHeight - if (targetWidthDp != null) 16.dp else 0.dp).coerceAtLeast(180.dp)

            val autoScale = if (targetWidthDp != null && fitToScreen && targetWidthDp.dp > availW) {
                (availW.value / targetWidthDp.toFloat()).coerceIn(0.22f, 1.0f)
            } else {
                1.0f
            }
            val effectiveScale = if (targetWidthDp == null) {
                userZoom.coerceIn(0.5f, 2.0f)
            } else {
                (autoScale * userZoom).coerceIn(0.22f, 2.0f)
            }

            val logicalWidthDp = targetWidthDp?.dp ?: availW
            val logicalHeightDp = (availH.value / effectiveScale).coerceAtLeast(180f).dp

            val needsHScroll = (logicalWidthDp.value * effectiveScale) > availW.value + 1f
            val containerModifier = if (needsHScroll) {
                Modifier
                    .fillMaxSize()
                    .horizontalScroll(horizontalScroll)
                    .padding(vertical = if (targetWidthDp != null) 8.dp else 0.dp, horizontal = 6.dp)
            } else {
                Modifier
                    .fillMaxSize()
                    .padding(vertical = if (targetWidthDp != null) 8.dp else 0.dp)
            }

            Box(
                modifier = containerModifier,
                contentAlignment = if (needsHScroll) Alignment.TopStart else Alignment.TopCenter
            ) {
                Surface(
                    shape = if (targetWidthDp != null) RoundedCornerShape(14.dp) else RoundedCornerShape(0.dp),
                    border = if (targetWidthDp != null) {
                        BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
                    } else null,
                    modifier = Modifier.layout { measurable, _ ->
                        val logicalW = logicalWidthDp.roundToPx().coerceAtLeast(1)
                        val logicalH = logicalHeightDp.roundToPx().coerceAtLeast(1)
                        val placeable = measurable.measure(Constraints.fixed(logicalW, logicalH))
                        val scaledW = (logicalW * effectiveScale).roundToInt().coerceAtLeast(1)
                        val scaledH = (logicalH * effectiveScale).roundToInt().coerceAtLeast(1)
                        layout(scaledW, scaledH) {
                            placeable.placeRelativeWithLayer(0, 0) {
                                scaleX = effectiveScale
                                scaleY = effectiveScale
                                transformOrigin = TransformOrigin(0f, 0f)
                            }
                        }
                    }
                ) {
                    ZenixWebPreviewSurface(
                        targetUrlOrFile = targetUrlOrFile,
                        project = project,
                        reloadNonce = reloadNonce,
                        navigateBackNonce = backTrigger,
                        forceDesktopUa = viewport == PreviewViewport.DESKTOP,
                        useWideViewportMode = viewport == PreviewViewport.TABLET || viewport == PreviewViewport.DESKTOP,
                        onCannotGoBack = onClose,
                        onConsoleEntry = { entry ->
                            if (consoleLogs.size > 150) consoleLogs.removeAt(0)
                            consoleLogs.add(entry)
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        // JS Console & Error Drawer
        if (showConsoleDrawer) {
            Surface(
                color = Color(0xFF0A101F),
                tonalElevation = 6.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 130.dp, max = 230.dp)
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF111A2E))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "JavaScript Console (${consoleLogs.size})",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (onAskAiFix != null && consoleLogs.any { it.level == "ERROR" || it.level == "WARN" }) {
                                TextButton(
                                    onClick = { onAskAiFix(consoleLogs.toList()) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Ask AI to Fix", fontSize = 11.sp)
                                }
                            }
                            IconButton(onClick = { consoleLogs.clear() }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Default.DeleteSweep, contentDescription = "Clear Console", tint = Color(0xFF94A3B8), modifier = Modifier.size(16.dp))
                            }
                            IconButton(onClick = { showConsoleDrawer = false }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Default.Close, contentDescription = "Close Console", tint = Color(0xFF94A3B8), modifier = Modifier.size(16.dp))
                            }
                        }
                    }

                    if (consoleLogs.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = "No console messages yet. Use console.log() or trigger events.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF64748B)
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            items(consoleLogs) { log ->
                                val tint = when (log.level) {
                                    "ERROR" -> ZenixCrimson
                                    "WARN" -> ZenixAmber
                                    else -> ZenixEmerald
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(tint.copy(alpha = 0.09f), RoundedCornerShape(6.dp))
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = log.level,
                                        color = tint,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "${log.message} (${log.source.substringAfterLast('/')}:${log.lineNumber})",
                                        color = Color(0xFFE2E8F0),
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 11.sp,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Reusable isolated WebView preview component shared by both Separate Preview Screen and Editor Split Mode.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ZenixWebPreviewSurface(
    targetUrlOrFile: String,
    project: ProjectEntity?,
    reloadNonce: Int,
    modifier: Modifier = Modifier,
    navigateBackNonce: Int = 0,
    forceDesktopUa: Boolean = false,
    useWideViewportMode: Boolean = false,
    onCannotGoBack: (() -> Unit)? = null,
    onConsoleEntry: (ConsoleLogEntry) -> Unit = {}
) {
    val context = LocalContext.current
    var progress by remember { mutableIntStateOf(0) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var lastLoadedTarget by remember { mutableStateOf("") }
    var lastReloadNonce by remember { mutableIntStateOf(reloadNonce) }
    var lastBackNonce by remember { mutableIntStateOf(navigateBackNonce) }
    var lastDesktopUa by remember { mutableStateOf(forceDesktopUa) }
    var lastWideMode by remember { mutableStateOf(useWideViewportMode) }

    val bridgeState = remember { WebViewBridgeState() }

    val enableJs = project?.enableJavaScript ?: true
    val allowZoom = project?.allowZoom ?: true
    val pcMode = (project?.pcMode ?: false) || forceDesktopUa
    val wideView = pcMode || useWideViewportMode
    val mediaAutoplay = project?.mediaAutoplay ?: false
    val allowLongPress = project?.allowLongPress ?: true
    val showLoadingUi = project?.showLoadingUi ?: true
    val externalLinksInBrowser = project?.externalLinksInBrowser ?: true

    val isHttpTarget = targetUrlOrFile.startsWith("http://", true) ||
        targetUrlOrFile.startsWith("https://", true)
    val targetFile = remember(targetUrlOrFile, isHttpTarget) {
        if (!isHttpTarget) File(targetUrlOrFile) else null
    }
    val wwwRoot = remember(targetFile) {
        targetFile?.let { file ->
            generateSequence(file.parentFile) { it.parentFile }
                .firstOrNull { it.name == "www" } ?: file.parentFile
        }
    }
    val homeRel = remember(targetFile, wwwRoot) {
        if (targetFile != null && wwwRoot != null && targetFile.exists()) {
            targetFile.relativeTo(wwwRoot).path.replace('\\', '/')
        } else {
            "index.html"
        }
    }
    val homeDirPrefix = remember(homeRel) {
        homeRel.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }
    }

    bridgeState.wwwRoot = wwwRoot
    bridgeState.homeRel = homeRel
    bridgeState.homeDirPrefix = homeDirPrefix
    bridgeState.isHttpTarget = isHttpTarget
    bridgeState.externalLinksInBrowser = externalLinksInBrowser
    bridgeState.onConsoleEntry = onConsoleEntry

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.apply {
                stopLoading()
                webChromeClient = null
                destroy()
            }
            webViewRef = null
        }
    }

    Column(modifier = modifier) {
        if (showLoadingUi && progress in 1..99) {
            LinearProgressIndicator(
                progress = { progress / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
            )
        }

        AndroidView(
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.apply {
                        javaScriptEnabled = enableJs
                        domStorageEnabled = true
                        databaseEnabled = true
                        allowFileAccess = true
                        allowContentAccess = true
                        allowFileAccessFromFileURLs = true
                        allowUniversalAccessFromFileURLs = true
                        builtInZoomControls = allowZoom
                        displayZoomControls = false
                        setSupportZoom(allowZoom)
                        mediaPlaybackRequiresUserGesture = !mediaAutoplay
                        mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                        useWideViewPort = wideView
                        loadWithOverviewMode = pcMode
                        if (pcMode) {
                            userAgentString = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
                        }
                    }
                    isLongClickable = allowLongPress
                    setOnLongClickListener { !allowLongPress }

                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                            progress = newProgress
                        }

                        override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                            val cm = consoleMessage ?: return false
                            val lvl = when (cm.messageLevel()) {
                                ConsoleMessage.MessageLevel.ERROR -> "ERROR"
                                ConsoleMessage.MessageLevel.WARNING -> "WARN"
                                else -> "LOG"
                            }
                            bridgeState.onConsoleEntry(
                                ConsoleLogEntry(
                                    level = lvl,
                                    message = cm.message(),
                                    source = cm.sourceId().ifBlank { "inline" },
                                    lineNumber = cm.lineNumber()
                                )
                            )
                            return true
                        }
                    }

                    // Cached WebViewClient created once per WebView lifecycle
                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): WebResourceResponse? {
                            val reqUrl = request?.url ?: return super.shouldInterceptRequest(view, request)
                            val root = bridgeState.wwwRoot
                            if (reqUrl.host.equals("zenix.local", ignoreCase = true) && root != null) {
                                val rawPath = (reqUrl.path ?: "").trimStart('/').ifEmpty { bridgeState.homeRel }
                                if (rawPath.contains("..")) return null
                                val directFile = File(root, rawPath)
                                val prefix = bridgeState.homeDirPrefix
                                val resolvedFile = when {
                                    directFile.exists() && directFile.isFile -> directFile
                                    prefix.isNotEmpty() && !rawPath.startsWith(prefix) -> {
                                        File(root, "$prefix$rawPath").takeIf { it.exists() && it.isFile }
                                    }
                                    else -> null
                                }
                                return if (resolvedFile != null) {
                                    WebResourceResponse(
                                        guessWebMimeType(resolvedFile.name),
                                        "UTF-8",
                                        200,
                                        "OK",
                                        mapOf("Access-Control-Allow-Origin" to "*"),
                                        resolvedFile.inputStream()
                                    )
                                } else {
                                    bridgeState.onConsoleEntry(
                                        ConsoleLogEntry(
                                            level = "ERROR",
                                            message = "404 Not Found: $rawPath",
                                            source = "zenix.local",
                                            lineNumber = 0
                                        )
                                    )
                                    WebResourceResponse(
                                        "text/plain",
                                        "UTF-8",
                                        404,
                                        "Not Found",
                                        null,
                                        "Not found".byteInputStream()
                                    )
                                }
                            }
                            return super.shouldInterceptRequest(view, request)
                        }

                        override fun onReceivedError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            error: WebResourceError?
                        ) {
                            if (request?.isForMainFrame == true) {
                                bridgeState.onConsoleEntry(
                                    ConsoleLogEntry(
                                        level = "ERROR",
                                        message = error?.description?.toString() ?: "Page load error",
                                        source = request.url?.toString() ?: "webview",
                                        lineNumber = 0
                                    )
                                )
                            }
                        }

                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): Boolean {
                            val reqUrl = request?.url ?: return false
                            val scheme = reqUrl.scheme?.lowercase() ?: return false
                            if (scheme == "file") return false
                            if ((scheme == "https" || scheme == "http") &&
                                reqUrl.host.equals("zenix.local", ignoreCase = true)
                            ) {
                                return false
                            }
                            if (bridgeState.externalLinksInBrowser && !bridgeState.isHttpTarget) {
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, reqUrl))
                                }
                                return true
                            }
                            return false
                        }
                    }

                    webViewRef = this
                }
            },
            update = { wv ->
                if (lastDesktopUa != forceDesktopUa || lastWideMode != useWideViewportMode) {
                    lastDesktopUa = forceDesktopUa
                    lastWideMode = useWideViewportMode
                    val usePc = (project?.pcMode ?: false) || forceDesktopUa
                    wv.settings.userAgentString = if (usePc) {
                        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
                    } else {
                        WebSettings.getDefaultUserAgent(context)
                    }
                    wv.settings.useWideViewPort = usePc || useWideViewportMode
                    wv.settings.loadWithOverviewMode = usePc
                }

                if (lastBackNonce != navigateBackNonce) {
                    lastBackNonce = navigateBackNonce
                    if (wv.canGoBack()) {
                        wv.goBack()
                    } else {
                        onCannotGoBack?.invoke()
                    }
                }

                if (lastLoadedTarget != targetUrlOrFile) {
                    lastLoadedTarget = targetUrlOrFile
                    lastReloadNonce = reloadNonce
                    if (isHttpTarget) {
                        wv.loadUrl(targetUrlOrFile)
                    } else if (targetFile != null && targetFile.exists()) {
                        wv.loadUrl("https://zenix.local/$homeRel")
                    } else {
                        wv.loadDataWithBaseURL(null, "<h3>Entry file not found</h3>", "text/html", "UTF-8", null)
                    }
                } else if (lastReloadNonce != reloadNonce) {
                    lastReloadNonce = reloadNonce
                    wv.reload()
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .weight(1f)
        )
    }
}

private fun guessWebMimeType(name: String): String {
    val lower = name.lowercase(Locale.US)
    return when {
        lower.endsWith(".html") || lower.endsWith(".htm") -> "text/html"
        lower.endsWith(".css") -> "text/css"
        lower.endsWith(".js") || lower.endsWith(".mjs") -> "application/javascript"
        lower.endsWith(".json") -> "application/json"
        lower.endsWith(".svg") -> "image/svg+xml"
        lower.endsWith(".png") -> "image/png"
        lower.endsWith(".jpg") || lower.endsWith(".jpeg") -> "image/jpeg"
        lower.endsWith(".webp") -> "image/webp"
        lower.endsWith(".gif") -> "image/gif"
        lower.endsWith(".ico") -> "image/x-icon"
        lower.endsWith(".woff") -> "font/woff"
        lower.endsWith(".woff2") -> "font/woff2"
        lower.endsWith(".ttf") -> "font/ttf"
        lower.endsWith(".pdf") -> "application/pdf"
        lower.endsWith(".mp4") -> "video/mp4"
        lower.endsWith(".mp3") -> "audio/mpeg"
        lower.endsWith(".wav") -> "audio/wav"
        lower.endsWith(".txt") -> "text/plain"
        lower.endsWith(".xml") -> "application/xml"
        else -> "application/octet-stream"
    }
}

package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.FindReplace
import androidx.compose.material.icons.filled.FormatIndentDecrease
import androidx.compose.material.icons.filled.FormatIndentIncrease
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Splitscreen
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.ZenixAiService
import com.example.data.AppSettings
import com.example.data.ZenixRepository
import com.example.editor.CodeLanguage
import com.example.editor.CodeSyntaxVisualTransformation
import com.example.editor.EditorTabState
import com.example.editor.EditorTextEngine
import com.example.editor.SyntaxHighlighter
import com.example.model.AiMessageEntity
import com.example.model.ConsoleLogEntry
import com.example.model.ProjectFileItem
import com.example.ui.components.AiAssistantPanel
import com.example.ui.components.AiGenerationUiState
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ZenixAmber
import com.example.ui.theme.ZenixEmerald
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

enum class IdeViewMode { CODE, SPLIT_PREVIEW, AI_ASSISTANT }

@Composable
fun CodeEditorScreen(
    projectId: String,
    initialRelativePath: String,
    initialTargetLine: Int? = null,
    repository: ZenixRepository,
    aiService: ZenixAiService,
    appSettings: AppSettings,
    onBack: () -> Unit,
    onPreviewFullscreen: () -> Unit,
    onSavedToast: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val project by repository.observeProject(projectId).collectAsState(initial = null)
    val aiMessages by repository.observeAiMessages(projectId).collectAsState(initial = emptyList())

    var projectFiles by remember { mutableStateOf<List<ProjectFileItem>>(emptyList()) }
    var openTabs by remember { mutableStateOf<List<EditorTabState>>(emptyList()) }
    var activeTabPath by remember { mutableStateOf(initialRelativePath) }

    var viewMode by remember { mutableStateOf(IdeViewMode.CODE) }
    var splitHorizontal by remember { mutableStateOf(false) }
    var splitFraction by remember { mutableFloatStateOf(0.55f) }
    var previewReloadNonce by remember { mutableIntStateOf(0) }
    val previewConsoleLogs = remember { mutableStateListOf<ConsoleLogEntry>() }

    // Editor toolbar & tools state
    var showFindBar by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var replaceQuery by remember { mutableStateOf("") }
    var caseSensitive by remember { mutableStateOf(false) }
    var wholeWord by remember { mutableStateOf(false) }
    var useRegex by remember { mutableStateOf(false) }
    var searchWholeProject by remember { mutableStateOf(false) }
    var activeMatchIdx by remember { mutableIntStateOf(0) }

    var showGoToLineDialog by remember { mutableStateOf(false) }
    var showOpenTabPicker by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showUnsavedExitDialog by remember { mutableStateOf(false) }

    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val tabScrollStates = remember { mutableMapOf<String, Pair<ScrollState, ScrollState>>() }

    var wordWrap by remember(appSettings.editorWordWrap) { mutableStateOf(appSettings.editorWordWrap) }
    var fontSizeSp by remember(appSettings.editorFontSizeSp) { mutableIntStateOf(appSettings.editorFontSizeSp) }
    var aiUiState by remember { mutableStateOf<AiGenerationUiState>(AiGenerationUiState.Idle) }
    var lastAiPrompt by remember { mutableStateOf<String?>(null) }

    suspend fun openOrActivateFile(path: String, targetLine: Int? = null) {
        val existing = openTabs.firstOrNull { it.relativePath == path }
        if (existing != null) {
            activeTabPath = path
            if (targetLine != null) {
                val off = EditorTextEngine.offsetForLine(existing.value.text, targetLine)
                openTabs = openTabs.map {
                    if (it.relativePath == path) it.copy(value = it.value.copy(selection = TextRange(off))) else it
                }
            }
            return
        }
        val loaded = repository.readProjectFileText(projectId, path)
        val initialOff = if (targetLine != null) EditorTextEngine.offsetForLine(loaded, targetLine) else 0
        val tab = EditorTabState(
            relativePath = path,
            language = CodeLanguage.fromPath(path),
            value = TextFieldValue(loaded, TextRange(initialOff)),
            savedText = loaded
        )
        openTabs = openTabs + tab
        activeTabPath = path
    }

    LaunchedEffect(projectId, initialRelativePath, initialTargetLine) {
        project?.let { p ->
            projectFiles = repository.listProjectFiles(p).filter { !it.isDirectory }
        } ?: run {
            repository.getProject(projectId)?.let { p ->
                projectFiles = repository.listProjectFiles(p).filter { !it.isDirectory }
            }
        }
        openOrActivateFile(initialRelativePath, initialTargetLine)
    }

    val activeTab = openTabs.firstOrNull { it.relativePath == activeTabPath }

    fun updateActiveTab(transform: (EditorTabState) -> EditorTabState) {
        openTabs = openTabs.map { tab ->
            if (tab.relativePath == activeTabPath) transform(tab) else tab
        }
    }

    suspend fun saveTab(tab: EditorTabState, notify: Boolean = false) {
        val fullText = tab.expandedText()
        repository.writeProjectFileText(projectId, tab.relativePath, fullText)
        openTabs = openTabs.map {
            if (it.relativePath == tab.relativePath) it.copy(savedText = fullText) else it
        }
        previewReloadNonce++
        if (notify) onSavedToast("Saved ${tab.relativePath}")
    }

    // Auto-save + live preview reload when dirty (re-checks latest tab state after debounce)
    LaunchedEffect(activeTab?.value?.text, activeTab?.collapsedSegments, appSettings.editorAutoSave, activeTabPath) {
        val currentTab = activeTab ?: return@LaunchedEffect
        if (currentTab.isDirty && appSettings.editorAutoSave) {
            val targetPath = currentTab.relativePath
            delay(1100L)
            val latest = openTabs.firstOrNull { it.relativePath == targetPath }
            if (latest != null && latest.isDirty) {
                saveTab(latest, notify = false)
            }
        }
    }

    fun applyTextMutation(newValue: TextFieldValue, useSmartEdit: Boolean = true) {
        updateActiveTab { tab ->
            val updated = if (useSmartEdit) EditorTextEngine.applySmartEdit(tab.value, newValue) else newValue
            val changed = updated.text != tab.value.text
            val nextUndo = if (changed) (tab.undoStack + tab.value).takeLast(60) else tab.undoStack
            val nextRedo = if (changed) emptyList() else tab.redoStack
            tab.copy(value = updated, undoStack = nextUndo, redoStack = nextRedo)
        }
    }

    var projectHitsState by remember { mutableStateOf<List<com.example.data.ProjectSearchHit>>(emptyList()) }
    LaunchedEffect(searchWholeProject, findQuery, caseSensitive, wholeWord, useRegex) {
        if (searchWholeProject && findQuery.isNotBlank()) {
            delay(220L)
            projectHitsState = repository.searchInProject(projectId, findQuery, caseSensitive, wholeWord, useRegex)
        } else {
            projectHitsState = emptyList()
        }
    }

    val currentText = activeTab?.value?.text ?: ""
    val cursorOffset = activeTab?.value?.selection?.start ?: 0
    val totalLines = remember(currentText) { currentText.count { it == '\n' } + 1 }
    val (cursorLine, cursorCol) = remember(currentText, cursorOffset) {
        EditorTextEngine.computeLineAndColumn(currentText, cursorOffset)
    }

    val searchMatches = remember(currentText, findQuery, caseSensitive, wholeWord, useRegex, showFindBar) {
        if (!showFindBar || findQuery.isEmpty()) emptyList()
        else EditorTextEngine.findMatches(currentText, findQuery, caseSensitive, wholeWord, useRegex)
    }

    LaunchedEffect(searchMatches.size) {
        if (activeMatchIdx >= searchMatches.size) activeMatchIdx = 0
    }

    val bracketPair = remember(currentText, cursorOffset) {
        SyntaxHighlighter.findMatchingBracket(currentText, cursorOffset)
    }

    fun launchAiPrompt(userText: String) {
        val tab = activeTab ?: return
        lastAiPrompt = userText
        scope.launch {
            val userMsg = AiMessageEntity(
                id = UUID.randomUUID().toString(),
                projectId = projectId,
                role = "user",
                text = userText
            )
            repository.insertAiMessage(userMsg)
            aiUiState = AiGenerationUiState.Loading

            val sel = tab.value.selection
            val selectedSnippet = if (sel.min < sel.max && sel.max <= tab.value.text.length) {
                tab.value.text.substring(sel.min, sel.max)
            } else ""

            val result = aiService.streamAssistantReply(
                projectName = project?.name ?: "Zenix App",
                activeFilePath = tab.relativePath,
                activeFileContent = tab.expandedText(),
                selectedSnippet = selectedSnippet,
                projectFileList = projectFiles.map { it.relativePath },
                consoleLogs = previewConsoleLogs.toList(),
                history = aiMessages,
                userPrompt = userText,
                onPartialChunk = { partial ->
                    aiUiState = AiGenerationUiState.Streaming(partial)
                }
            )

            result.fold(
                onSuccess = { fullReply ->
                    val parsed = ZenixAiService.extractFirstCodeBlock(fullReply)
                    repository.insertAiMessage(
                        AiMessageEntity(
                            id = UUID.randomUUID().toString(),
                            projectId = projectId,
                            role = "model",
                            text = fullReply,
                            suggestedCode = parsed?.code,
                            suggestedLang = parsed?.language,
                            targetFile = tab.relativePath
                        )
                    )
                    aiUiState = AiGenerationUiState.Idle
                },
                onFailure = { ex ->
                    aiUiState = AiGenerationUiState.Error(ex.localizedMessage ?: "AI request failed")
                }
            )
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
    ) {
        // IDE Top Bar
        Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 3.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        if (openTabs.any { it.isDirty } && !appSettings.editorAutoSave) {
                            showUnsavedExitDialog = true
                        } else {
                            scope.launch {
                                openTabs.filter { it.isDirty }.forEach { saveTab(it, notify = false) }
                                onBack()
                            }
                        }
                    },
                    modifier = Modifier.testTag("editor_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = (activeTab?.relativePath ?: initialRelativePath) +
                            if (activeTab?.isDirty == true) " •" else "",
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Ln $cursorLine, Col $cursorCol • $totalLines lines • ${activeTab?.language?.label ?: ""}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }

                IconButton(
                    onClick = {
                        activeTab?.let { tab ->
                            if (tab.undoStack.isNotEmpty()) {
                                val prev = tab.undoStack.last()
                                updateActiveTab {
                                    it.copy(
                                        value = prev,
                                        undoStack = it.undoStack.dropLast(1),
                                        redoStack = (it.redoStack + it.value).takeLast(60)
                                    )
                                }
                            }
                        }
                    },
                    enabled = (activeTab?.undoStack?.isNotEmpty() == true)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo")
                }

                IconButton(
                    onClick = {
                        activeTab?.let { tab ->
                            if (tab.redoStack.isNotEmpty()) {
                                val next = tab.redoStack.last()
                                updateActiveTab {
                                    it.copy(
                                        value = next,
                                        redoStack = it.redoStack.dropLast(1),
                                        undoStack = (it.undoStack + it.value).takeLast(60)
                                    )
                                }
                            }
                        }
                    },
                    enabled = (activeTab?.redoStack?.isNotEmpty() == true)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo")
                }

                IconButton(
                    onClick = {
                        scope.launch {
                            activeTab?.let { saveTab(it, notify = true) }
                        }
                    },
                    modifier = Modifier.testTag("editor_save_button")
                ) {
                    Icon(
                        Icons.Default.Save,
                        contentDescription = "Save File",
                        tint = if (activeTab?.isDirty == true) ZenixAmber else MaterialTheme.colorScheme.primary
                    )
                }

                IconButton(
                    onClick = {
                        scope.launch {
                            activeTab?.let { saveTab(it, notify = false) }
                            onPreviewFullscreen()
                        }
                    },
                    modifier = Modifier.testTag("editor_run_button")
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = "Full Preview", tint = ZenixEmerald)
                }

                Box {
                    IconButton(onClick = { showMenu = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Editor Tools")
                    }
                    DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("Find & Replace") },
                            leadingIcon = { Icon(Icons.Default.FindReplace, contentDescription = null) },
                            onClick = { showMenu = false; showFindBar = !showFindBar }
                        )
                        DropdownMenuItem(
                            text = { Text("Format Document") },
                            leadingIcon = { Icon(Icons.Default.AutoFixHigh, contentDescription = null) },
                            onClick = {
                                showMenu = false
                                activeTab?.let { tab ->
                                    val expanded = tab.expandedText()
                                    val formatted = EditorTextEngine.formatCode(expanded, tab.language)
                                    applyTextMutation(TextFieldValue(formatted, TextRange(0)))
                                    updateActiveTab { it.copy(collapsedSegments = emptyMap()) }
                                }
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Go to Line...") },
                            onClick = { showMenu = false; showGoToLineDialog = true }
                        )
                        DropdownMenuItem(
                            text = { Text(if (wordWrap) "Word Wrap: ON" else "Word Wrap: OFF") },
                            onClick = { showMenu = false; wordWrap = !wordWrap }
                        )
                        DropdownMenuItem(
                            text = { Text("Font Size: ${fontSizeSp}sp (+)") },
                            onClick = { showMenu = false; fontSizeSp = (fontSizeSp + 1).coerceAtMost(22) }
                        )
                        DropdownMenuItem(
                            text = { Text("Font Size: ${fontSizeSp}sp (-)") },
                            onClick = { showMenu = false; fontSizeSp = (fontSizeSp - 1).coerceAtLeast(10) }
                        )
                    }
                }
            }
        }

        // Mode & Tabs Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = viewMode == IdeViewMode.CODE,
                onClick = { viewMode = IdeViewMode.CODE },
                label = { Text("Code", fontSize = 11.sp) },
                leadingIcon = { Icon(Icons.Default.Code, contentDescription = null, modifier = Modifier.size(14.dp)) }
            )
            FilterChip(
                selected = viewMode == IdeViewMode.SPLIT_PREVIEW,
                onClick = {
                    scope.launch {
                        activeTab?.let { if (it.isDirty) saveTab(it, notify = false) }
                        viewMode = if (viewMode == IdeViewMode.SPLIT_PREVIEW) IdeViewMode.CODE else IdeViewMode.SPLIT_PREVIEW
                        previewReloadNonce++
                    }
                },
                label = { Text("Split Preview", fontSize = 11.sp) },
                leadingIcon = { Icon(Icons.Default.Splitscreen, contentDescription = null, modifier = Modifier.size(14.dp)) }
            )
            FilterChip(
                selected = viewMode == IdeViewMode.AI_ASSISTANT,
                onClick = { viewMode = if (viewMode == IdeViewMode.AI_ASSISTANT) IdeViewMode.CODE else IdeViewMode.AI_ASSISTANT },
                label = { Text("Zenix AI", fontSize = 11.sp) },
                leadingIcon = { Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(14.dp)) }
            )

            // Open File Tabs
            openTabs.forEach { tab ->
                val isActive = tab.relativePath == activeTabPath
                Surface(
                    onClick = { activeTabPath = tab.relativePath },
                    shape = RoundedCornerShape(10.dp),
                    color = if (isActive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                    border = if (isActive) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null
                ) {
                    Row(
                        modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 5.dp, bottom = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = tab.relativePath.substringAfterLast('/') + if (tab.isDirty) " •" else "",
                            fontSize = 11.sp,
                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1
                        )
                        if (openTabs.size > 1) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close ${tab.relativePath}",
                                modifier = Modifier
                                    .size(14.dp)
                                    .clickable {
                                        tabScrollStates.remove(tab.relativePath)
                                        openTabs = openTabs.filterNot { it.relativePath == tab.relativePath }
                                        if (activeTabPath == tab.relativePath && openTabs.isNotEmpty()) {
                                            activeTabPath = openTabs.last().relativePath
                                        }
                                    }
                            )
                        }
                    }
                }
            }

            TextButton(
                onClick = { showOpenTabPicker = true },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text("+ Tab", fontSize = 11.sp)
            }
        }

        // Collapsible Find & Replace Bar
        if (showFindBar && viewMode != IdeViewMode.AI_ASSISTANT) {
            Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = findQuery,
                            onValueChange = { findQuery = it },
                            placeholder = { Text("Find...", fontSize = 12.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = if (searchMatches.isEmpty()) "0/0" else "${activeMatchIdx + 1}/${searchMatches.size}",
                            fontSize = 11.sp,
                            fontFamily = JetBrainsMonoFontFamily
                        )
                        IconButton(
                            onClick = {
                                if (searchMatches.isNotEmpty()) {
                                    activeMatchIdx = (activeMatchIdx - 1 + searchMatches.size) % searchMatches.size
                                    val r = searchMatches[activeMatchIdx]
                                    updateActiveTab { it.copy(value = it.value.copy(selection = TextRange(r.first, r.last + 1))) }
                                }
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Previous Match")
                        }
                        IconButton(
                            onClick = {
                                if (searchMatches.isNotEmpty()) {
                                    activeMatchIdx = (activeMatchIdx + 1) % searchMatches.size
                                    val r = searchMatches[activeMatchIdx]
                                    updateActiveTab { it.copy(value = it.value.copy(selection = TextRange(r.first, r.last + 1))) }
                                }
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Next Match")
                        }
                        IconButton(onClick = { showFindBar = false }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Close Find")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = replaceQuery,
                            onValueChange = { replaceQuery = it },
                            placeholder = { Text("Replace with...", fontSize = 12.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = {
                                if (searchMatches.isNotEmpty()) {
                                    val range = searchMatches[activeMatchIdx]
                                    val (updated, caret) = EditorTextEngine.replaceOne(currentText, range, replaceQuery)
                                    applyTextMutation(TextFieldValue(updated, TextRange(caret)))
                                }
                            },
                            enabled = searchMatches.isNotEmpty(),
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) { Text("Replace", fontSize = 11.sp) }
                        TextButton(
                            onClick = {
                                val (updated, count) = EditorTextEngine.replaceAllMatches(
                                    currentText, findQuery, replaceQuery, caseSensitive, wholeWord, useRegex
                                )
                                if (count > 0) {
                                    applyTextMutation(TextFieldValue(updated, TextRange(0)))
                                    onSavedToast("Replaced $count occurrence(s)")
                                }
                            },
                            enabled = searchMatches.isNotEmpty(),
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) { Text("All", fontSize = 11.sp) }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(selected = caseSensitive, onClick = { caseSensitive = !caseSensitive }, label = { Text("Aa", fontSize = 11.sp) })
                        FilterChip(selected = wholeWord, onClick = { wholeWord = !wholeWord }, label = { Text("Word", fontSize = 11.sp) })
                        FilterChip(selected = useRegex, onClick = { useRegex = !useRegex }, label = { Text("Regex .*", fontSize = 11.sp) })
                        FilterChip(selected = searchWholeProject, onClick = { searchWholeProject = !searchWholeProject }, label = { Text("All Project Files", fontSize = 11.sp) })
                    }

                    if (searchWholeProject && projectHitsState.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            projectHitsState.take(6).forEach { hit ->
                                Text(
                                    text = "${hit.relativePath}:${hit.lineNumber}  ${hit.linePreview}",
                                    fontSize = 11.sp,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            scope.launch { openOrActivateFile(hit.relativePath, hit.lineNumber) }
                                        }
                                        .padding(vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Main Workspace Area
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (viewMode) {
                IdeViewMode.AI_ASSISTANT -> {
                    AiAssistantPanel(
                        activeFilePath = activeTab?.relativePath ?: initialRelativePath,
                        activeFileContent = activeTab?.expandedText().orEmpty(),
                        selectedCode = activeTab?.let {
                            val s = it.value.selection
                            if (s.min < s.max && s.max <= it.value.text.length) it.value.text.substring(s.min, s.max) else ""
                        }.orEmpty(),
                        consoleErrors = previewConsoleLogs.toList(),
                        messages = aiMessages,
                        aiState = aiUiState,
                        onSendPrompt = { launchAiPrompt(it) },
                        onClearHistory = { scope.launch { repository.clearAiMessages(projectId) } },
                        onApplyReplaceFile = { code ->
                            applyTextMutation(TextFieldValue(code, TextRange(0)), useSmartEdit = false)
                            updateActiveTab { it.copy(collapsedSegments = emptyMap()) }
                            viewMode = IdeViewMode.CODE
                            onSavedToast("Applied AI code to ${activeTab?.relativePath}")
                        },
                        onInsertAtCursor = { code ->
                            activeTab?.let { tab ->
                                applyTextMutation(EditorTextEngine.insertSnippet(tab.value, "\n$code\n"), useSmartEdit = false)
                                viewMode = IdeViewMode.CODE
                                onSavedToast("Inserted snippet at cursor")
                            }
                        },
                        onCreateFileWithCode = { name, code ->
                            scope.launch {
                                repository.writeProjectFileText(projectId, name, code, autoLinkToHomepage = true)
                                project?.let { projectFiles = repository.listProjectFiles(it).filter { f -> !f.isDirectory } }
                                openOrActivateFile(name)
                                viewMode = IdeViewMode.CODE
                                onSavedToast("Created $name")
                            }
                        },
                        onDismissError = { aiUiState = AiGenerationUiState.Idle },
                        onCopiedToast = onSavedToast,
                        onRetry = lastAiPrompt?.let { prev -> { launchAiPrompt(prev) } }
                    )
                }

                IdeViewMode.CODE, IdeViewMode.SPLIT_PREVIEW -> {
                    val homePath = project?.homepage?.takeIf { !it.startsWith("http", true) } ?: "index.html"
                    val previewTarget = if (project?.sourceUrl?.isNotBlank() == true && project?.offlineSnapshot != true) {
                        project?.sourceUrl.orEmpty()
                    } else {
                        File(repository.getProjectWwwDir(projectId), homePath).absolutePath
                    }

                    val codePane: @Composable (Modifier) -> Unit = { paneMod ->
                        val activeScrollPair = tabScrollStates.getOrPut(activeTab?.relativePath ?: "_empty_") {
                            ScrollState(0) to ScrollState(0)
                        }
                        Column(modifier = paneMod) {
                            SynchronizedCodeSurface(
                                tab = activeTab,
                                verticalScroll = activeScrollPair.first,
                                horizontalScroll = activeScrollPair.second,
                                fontSizeSp = fontSizeSp,
                                wordWrap = wordWrap,
                                searchMatches = searchMatches,
                                activeMatchIndex = activeMatchIdx,
                                bracketPair = bracketPair,
                                onValueChange = { applyTextMutation(it) },
                                onToggleFold = { lineIdx ->
                                    activeTab?.let { tab ->
                                        val line = tab.value.text.split('\n').getOrNull(lineIdx).orEmpty()
                                        val token = EditorTextEngine.isFoldedMarkerLine(line)
                                        if (token != null) {
                                            updateActiveTab { EditorTextEngine.expandFoldToken(it, token) }
                                        } else {
                                            val block = EditorTextEngine.detectFoldBlocks(tab.value.text)
                                                .firstOrNull { it.startLine == lineIdx }
                                            if (block != null) {
                                                updateActiveTab { EditorTextEngine.collapseBlock(it, block) }
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f).fillMaxWidth()
                            )

                            // Mobile Clipboard & Symbol Toolbar
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surface)
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 8.dp, vertical = 5.dp),
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                EditorActionChip(
                                    label = "Paste",
                                    icon = Icons.Default.ContentPaste,
                                    testTag = "editor_paste_btn",
                                    onClick = {
                                        val clip = clipboard.getText()?.text.orEmpty()
                                        if (clip.isEmpty()) {
                                            onSavedToast("Clipboard is empty")
                                        } else {
                                            activeTab?.let { tab ->
                                                applyTextMutation(
                                                    EditorTextEngine.pasteAtCursor(tab.value, clip),
                                                    useSmartEdit = false
                                                )
                                            }
                                        }
                                    }
                                )
                                EditorActionChip(
                                    label = "Copy",
                                    icon = Icons.Default.ContentCopy,
                                    testTag = "editor_copy_btn",
                                    onClick = {
                                        activeTab?.let { tab ->
                                            val sel = EditorTextEngine.selectedText(tab.value)
                                            val payload = if (sel.isNotEmpty()) {
                                                sel
                                            } else {
                                                EditorTextEngine.selectedText(EditorTextEngine.selectCurrentLine(tab.value))
                                            }
                                            if (payload.isNotEmpty()) {
                                                clipboard.setText(AnnotatedString(payload))
                                                onSavedToast(if (sel.isNotEmpty()) "Copied selection" else "Copied current line")
                                            } else {
                                                onSavedToast("Nothing to copy")
                                            }
                                        }
                                    }
                                )
                                EditorActionChip(
                                    label = "Cut",
                                    icon = Icons.Default.ContentCut,
                                    testTag = "editor_cut_btn",
                                    onClick = {
                                        activeTab?.let { tab ->
                                            val (updated, cut) = EditorTextEngine.cutSelection(tab.value)
                                            if (cut.isNotEmpty()) {
                                                clipboard.setText(AnnotatedString(cut))
                                                applyTextMutation(updated, useSmartEdit = false)
                                                onSavedToast("Cut selection")
                                            } else {
                                                onSavedToast("Select text to cut or use Cut All")
                                            }
                                        }
                                    }
                                )
                                EditorActionChip(
                                    label = "Select All",
                                    icon = Icons.Default.SelectAll,
                                    testTag = "editor_select_all_btn",
                                    onClick = {
                                        activeTab?.let { tab ->
                                            updateActiveTab { it.copy(value = EditorTextEngine.selectAll(it.value)) }
                                        }
                                    }
                                )
                                EditorActionChip(
                                    label = "Copy All",
                                    testTag = "editor_copy_all_btn",
                                    onClick = {
                                        activeTab?.let { tab ->
                                            val full = tab.expandedText()
                                            clipboard.setText(AnnotatedString(full))
                                            onSavedToast("Copied entire file (${full.length} chars)")
                                        }
                                    }
                                )
                                EditorActionChip(
                                    label = "Cut All",
                                    testTag = "editor_cut_all_btn",
                                    onClick = {
                                        activeTab?.let { tab ->
                                            val full = tab.expandedText()
                                            if (full.isNotEmpty()) {
                                                clipboard.setText(AnnotatedString(full))
                                                val (cleared, _) = EditorTextEngine.cutAll(tab.value)
                                                updateActiveTab { it.copy(collapsedSegments = emptyMap()) }
                                                applyTextMutation(cleared, useSmartEdit = false)
                                                onSavedToast("Cut entire file")
                                            }
                                        }
                                    }
                                )

                                IconButton(
                                    onClick = { activeTab?.let { applyTextMutation(EditorTextEngine.indentSelectedLines(it.value, false), false) } },
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(Icons.Default.FormatIndentIncrease, contentDescription = "Indent", modifier = Modifier.size(16.dp))
                                }
                                IconButton(
                                    onClick = { activeTab?.let { applyTextMutation(EditorTextEngine.indentSelectedLines(it.value, true), false) } },
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(Icons.Default.FormatIndentDecrease, contentDescription = "Outdent", modifier = Modifier.size(16.dp))
                                }
                                listOf("  ", "{ }", "( )", "[ ]", "<>", "\"\"", ";", "/", "=").forEach { sym ->
                                    val label = if (sym == "  ") "Tab" else sym
                                    Surface(
                                        onClick = { activeTab?.let { applyTextMutation(EditorTextEngine.insertSnippet(it.value, sym), false) } },
                                        shape = RoundedCornerShape(7.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant
                                    ) {
                                        Text(
                                            text = label,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                                Surface(
                                    onClick = { activeTab?.let { applyTextMutation(EditorTextEngine.toggleCommentLine(it.value, it.language), false) } },
                                    shape = RoundedCornerShape(7.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant
                                ) { Text("//", fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)) }
                                Surface(
                                    onClick = { activeTab?.let { applyTextMutation(EditorTextEngine.duplicateCurrentLine(it.value), false) } },
                                    shape = RoundedCornerShape(7.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant
                                ) { Text("Dup", fontSize = 11.sp, modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)) }
                                Surface(
                                    onClick = { activeTab?.let { applyTextMutation(EditorTextEngine.selectCurrentLine(it.value), false) } },
                                    shape = RoundedCornerShape(7.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant
                                ) { Text("SelLn", fontSize = 11.sp, modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)) }
                            }
                        }
                    }

                    if (viewMode == IdeViewMode.CODE) {
                        codePane(Modifier.fillMaxSize())
                    } else {
                        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                            val useSideBySide = splitHorizontal || maxWidth >= 720.dp
                            val previewPane: @Composable (Modifier) -> Unit = { prevMod ->
                                Column(modifier = prevMod.background(Color(0xFF0A101E))) {
                                    // Split Preview Header Bar
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(Color(0xFF111A2E))
                                            .padding(horizontal = 8.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "Live Split Preview (${previewConsoleLogs.count { it.level == "ERROR" }} err)",
                                            fontSize = 11.sp,
                                            color = Color.White,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Slider(
                                                value = splitFraction,
                                                onValueChange = { splitFraction = it.coerceIn(0.3f, 0.75f) },
                                                modifier = Modifier.width(84.dp)
                                            )
                                            IconButton(
                                                onClick = { splitHorizontal = !splitHorizontal },
                                                modifier = Modifier.size(28.dp)
                                            ) {
                                                Icon(Icons.Default.SwapHoriz, contentDescription = "Toggle Horizontal/Vertical Split", tint = Color.White, modifier = Modifier.size(16.dp))
                                            }
                                            IconButton(
                                                onClick = {
                                                    scope.launch {
                                                        activeTab?.let { saveTab(it, notify = false) }
                                                        previewReloadNonce++
                                                    }
                                                },
                                                modifier = Modifier.size(28.dp)
                                            ) {
                                                Icon(Icons.Default.Refresh, contentDescription = "Refresh Split Preview", tint = Color.White, modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    }
                                    ZenixWebPreviewSurface(
                                        targetUrlOrFile = previewTarget,
                                        project = project,
                                        reloadNonce = previewReloadNonce,
                                        onConsoleEntry = { entry ->
                                            if (previewConsoleLogs.size > 100) previewConsoleLogs.removeAt(0)
                                            previewConsoleLogs.add(entry)
                                        },
                                        modifier = Modifier.weight(1f).fillMaxWidth()
                                    )
                                }
                            }

                            if (useSideBySide) {
                                Row(modifier = Modifier.fillMaxSize()) {
                                    codePane(Modifier.weight(splitFraction).fillMaxHeight())
                                    previewPane(Modifier.weight(1f - splitFraction).fillMaxHeight())
                                }
                            } else {
                                Column(modifier = Modifier.fillMaxSize()) {
                                    codePane(Modifier.weight(splitFraction).fillMaxWidth())
                                    HorizontalDivider(color = MaterialTheme.colorScheme.primary, thickness = 2.dp)
                                    previewPane(Modifier.weight(1f - splitFraction).fillMaxWidth())
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showGoToLineDialog) {
        var lineInput by remember { mutableStateOf(cursorLine.toString()) }
        AlertDialog(
            onDismissRequest = { showGoToLineDialog = false },
            title = { Text("Go to Line (1..$totalLines)") },
            text = {
                OutlinedTextField(
                    value = lineInput,
                    onValueChange = { lineInput = it.filter { ch -> ch.isDigit() } },
                    singleLine = true,
                    label = { Text("Line number") }
                )
            },
            confirmButton = {
                Button(onClick = {
                    val target = (lineInput.toIntOrNull() ?: 1).coerceIn(1, totalLines)
                    val offset = EditorTextEngine.offsetForLine(currentText, target)
                    updateActiveTab { it.copy(value = it.value.copy(selection = TextRange(offset))) }
                    showGoToLineDialog = false
                }) { Text("Jump") }
            },
            dismissButton = { TextButton(onClick = { showGoToLineDialog = false }) { Text("Cancel") } }
        )
    }

    if (showOpenTabPicker) {
        AlertDialog(
            onDismissRequest = { showOpenTabPicker = false },
            title = { Text("Open File in Tab") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    projectFiles
                        .filter { it.name.substringAfterLast('.', "").lowercase() in setOf("html", "htm", "css", "js", "mjs", "json", "txt", "xml", "svg", "md") }
                        .forEach { fileItem ->
                            TextButton(
                                onClick = {
                                    scope.launch { openOrActivateFile(fileItem.relativePath) }
                                    showOpenTabPicker = false
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(fileItem.relativePath, modifier = Modifier.fillMaxWidth())
                            }
                        }
                }
            },
            confirmButton = { TextButton(onClick = { showOpenTabPicker = false }) { Text("Close") } }
        )
    }

    if (showUnsavedExitDialog) {
        AlertDialog(
            onDismissRequest = { showUnsavedExitDialog = false },
            title = { Text("Unsaved Changes") },
            text = { Text("You have unsaved changes. Save all files before closing the editor?") },
            confirmButton = {
                Button(onClick = {
                    showUnsavedExitDialog = false
                    scope.launch {
                        openTabs.filter { it.isDirty }.forEach { saveTab(it, notify = false) }
                        onBack()
                    }
                }) { Text("Save & Close") }
            },
            dismissButton = {
                TextButton(onClick = { showUnsavedExitDialog = false; onBack() }) { Text("Discard") }
            }
        )
    }
}

@Composable
private fun EditorActionChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(7.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = label, modifier = Modifier.size(13.dp))
            }
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}

private fun findFirstVisibleLineIndex(
    lineStarts: List<Int>,
    layout: TextLayoutResult?,
    layoutLen: Int,
    fallbackLinePx: Float,
    minTopPx: Float
): Int {
    if (lineStarts.isEmpty()) return 0
    if (layout == null || layoutLen < 0) {
        return ((minTopPx / fallbackLinePx).toInt() - 1).coerceIn(0, lineStarts.lastIndex)
    }
    var low = 0
    var high = lineStarts.lastIndex
    while (low < high) {
        val mid = (low + high) ushr 1
        val off = lineStarts[mid]
        val bottom = if (off <= layoutLen) layout.getLineBottom(layout.getLineForOffset(off)) else mid * fallbackLinePx + fallbackLinePx
        if (bottom < minTopPx) low = mid + 1 else high = mid
    }
    return (low - 1).coerceAtLeast(0)
}

@Composable
private fun SynchronizedCodeSurface(
    tab: EditorTabState?,
    verticalScroll: ScrollState,
    horizontalScroll: ScrollState,
    fontSizeSp: Int,
    wordWrap: Boolean,
    searchMatches: List<IntRange>,
    activeMatchIndex: Int,
    bracketPair: Pair<Int, Int>?,
    onValueChange: (TextFieldValue) -> Unit,
    onToggleFold: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var textLayoutResult by remember(tab?.relativePath) { mutableStateOf<TextLayoutResult?>(null) }
    var viewportHeightPx by remember { mutableIntStateOf(0) }

    val value = tab?.value ?: TextFieldValue("")
    val text = value.text
    val lineStarts = remember(text) {
        val list = ArrayList<Int>(256)
        list.add(0)
        for (i in text.indices) {
            if (text[i] == '\n') list.add(i + 1)
        }
        list
    }
    val foldableLines = remember(text) {
        if (text.length > 25_000) emptySet()
        else EditorTextEngine.detectFoldBlocks(text).map { it.startLine }.toSet()
    }
    val foldedLineMap = remember(text, lineStarts) {
        if (!text.contains("Folded")) emptySet()
        else lineStarts.indices.filter { idx ->
            val start = lineStarts[idx]
            val end = lineStarts.getOrElse(idx + 1) { text.length + 1 } - 1
            val lineSlice = text.substring(start, end.coerceIn(start, text.length))
            EditorTextEngine.isFoldedMarkerLine(lineSlice) != null
        }.toSet()
    }
    val (cursorLine, _) = remember(text, value.selection.start) {
        EditorTextEngine.computeLineAndColumn(text, value.selection.start)
    }
    val lineHeightSp = (fontSizeSp + 7)
    val visualTrans = remember(tab?.language, searchMatches, activeMatchIndex, bracketPair) {
        CodeSyntaxVisualTransformation(
            language = tab?.language ?: CodeLanguage.TEXT,
            searchMatches = searchMatches,
            activeMatchIndex = activeMatchIndex,
            bracketPair = bracketPair
        )
    }
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val fallbackLinePx = with(density) { lineHeightSp.sp.toPx() }
    val topPadPx = with(density) { 12.dp.toPx() }
    val contentHeightDp = with(density) {
        val textPx = (textLayoutResult?.size?.height?.toFloat() ?: (lineStarts.size * fallbackLinePx)) + topPadPx * 4f
        textPx.coerceAtLeast(viewportHeightPx.toFloat()).toDp()
    }
    val minFieldHeightDp = with(density) {
        (viewportHeightPx.toFloat() - topPadPx * 2f).coerceAtLeast(220f).toDp()
    }
    val gutterLabelStyle = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontSize = (fontSizeSp - 2).coerceAtLeast(9).sp,
        fontWeight = FontWeight.Normal
    )
    val foldIndicatorStyle = TextStyle(
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold
    )

    Surface(
        color = Color(0xFF0A101E),
        modifier = modifier.onSizeChanged { viewportHeightPx = it.height }
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(verticalScroll)
        ) {
            // Viewport-virtualized Canvas Gutter (60fps even for 10,000+ line files)
            Canvas(
                modifier = Modifier
                    .width(56.dp)
                    .height(contentHeightDp)
                    .background(Color(0xFF0F172A))
                    .pointerInput(lineStarts, foldableLines, foldedLineMap, textLayoutResult, topPadPx, fallbackLinePx) {
                        detectTapGestures { tapOffset ->
                            val relY = (tapOffset.y - topPadPx).coerceAtLeast(0f)
                            val layout = textLayoutResult
                            val layoutLen = layout?.layoutInput?.text?.length ?: -1
                            val tappedIdx = if (layout != null && layoutLen >= 0) {
                                var matched = -1
                                val startIdx = findFirstVisibleLineIndex(lineStarts, layout, layoutLen, fallbackLinePx, relY - fallbackLinePx)
                                val endIdx = (startIdx + 6).coerceAtMost(lineStarts.lastIndex)
                                for (i in startIdx..endIdx) {
                                    val off = lineStarts[i]
                                    if (off <= layoutLen) {
                                        val visual = layout.getLineForOffset(off)
                                        val top = layout.getLineTop(visual)
                                        val bottom = layout.getLineBottom(visual)
                                        if (relY in top..bottom) {
                                            matched = i
                                            break
                                        }
                                    }
                                }
                                matched
                            } else {
                                (relY / fallbackLinePx).toInt()
                            }
                            if (tappedIdx in lineStarts.indices &&
                                (tappedIdx in foldableLines || tappedIdx in foldedLineMap)
                            ) {
                                onToggleFold(tappedIdx)
                            }
                        }
                    }
            ) {
                val layout = textLayoutResult
                val layoutLen = layout?.layoutInput?.text?.length ?: -1
                val scrollY = verticalScroll.value.toFloat()
                val viewH = if (viewportHeightPx > 0) viewportHeightPx.toFloat() else size.height
                val minVisibleY = (scrollY - topPadPx - fallbackLinePx * 2f).coerceAtLeast(0f)
                val maxVisibleY = scrollY - topPadPx + viewH + fallbackLinePx * 2f

                var idx = findFirstVisibleLineIndex(lineStarts, layout, layoutLen, fallbackLinePx, minVisibleY)
                while (idx < lineStarts.size) {
                    val startOffset = lineStarts[idx]
                    val topY = if (layout != null && startOffset <= layoutLen) {
                        layout.getLineTop(layout.getLineForOffset(startOffset))
                    } else {
                        idx * fallbackLinePx
                    }
                    if (topY > maxVisibleY) break

                    val drawY = topPadPx + topY
                    val isCurrent = (idx + 1) == cursorLine
                    if (isCurrent) {
                        drawRect(
                            color = Color(0xFF1E293B),
                            topLeft = Offset(0f, drawY),
                            size = Size(size.width, fallbackLinePx)
                        )
                    }

                    val numLayout = textMeasurer.measure(
                        text = "${idx + 1}",
                        style = gutterLabelStyle.copy(
                            color = if (isCurrent) Color(0xFF60A5FA) else Color(0xFF64748B)
                        )
                    )
                    val numX = 4.dp.toPx()
                    val numY = drawY + ((fallbackLinePx - numLayout.size.height) / 2f).coerceAtLeast(0f)
                    drawText(numLayout, topLeft = Offset(numX, numY))

                    val isFoldedMarker = idx in foldedLineMap
                    if (isFoldedMarker || idx in foldableLines) {
                        val glyph = if (isFoldedMarker) "▸" else "▾"
                        val glyphColor = if (isFoldedMarker) ZenixAmber else Color(0xFF64748B)
                        val glyphLayout = textMeasurer.measure(
                            text = glyph,
                            style = foldIndicatorStyle.copy(color = glyphColor)
                        )
                        val glyphX = (size.width - glyphLayout.size.width - 4.dp.toPx()).coerceAtLeast(numX + numLayout.size.width)
                        val glyphY = drawY + ((fallbackLinePx - glyphLayout.size.height) / 2f).coerceAtLeast(0f)
                        drawText(glyphLayout, topLeft = Offset(glyphX, glyphY))
                    }
                    idx++
                }
            }

            // Code Field
            val fieldModifier = if (wordWrap) {
                Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = minFieldHeightDp)
                    .padding(horizontal = 12.dp, vertical = 12.dp)
                    .testTag("code_editor_input")
            } else {
                Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = minFieldHeightDp)
                    .horizontalScroll(horizontalScroll)
                    .padding(horizontal = 12.dp, vertical = 12.dp)
                    .testTag("code_editor_input")
            }

            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                textStyle = TextStyle(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = fontSizeSp.sp,
                    lineHeight = lineHeightSp.sp,
                    color = Color(0xFFE2E8F0)
                ),
                visualTransformation = visualTrans,
                onTextLayout = { textLayoutResult = it },
                cursorBrush = SolidColor(Color(0xFF38BDF8)),
                modifier = fieldModifier
            )
        }
    }
}

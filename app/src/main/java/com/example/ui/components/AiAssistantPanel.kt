package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.AppCheckCoordinator
import com.example.ai.ZenixAiService
import com.example.model.AiMessageEntity
import com.example.model.ConsoleLogEntry
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ZenixAmber
import com.example.ui.theme.ZenixCrimson
import com.example.ui.theme.ZenixEmerald

sealed interface AiGenerationUiState {
    data object Idle : AiGenerationUiState
    data object Loading : AiGenerationUiState
    data class Streaming(val partialText: String) : AiGenerationUiState
    data class Error(val message: String) : AiGenerationUiState
}

@Composable
fun AiAssistantPanel(
    activeFilePath: String,
    activeFileContent: String,
    selectedCode: String,
    consoleErrors: List<ConsoleLogEntry>,
    messages: List<AiMessageEntity>,
    aiState: AiGenerationUiState,
    onSendPrompt: (String) -> Unit,
    onClearHistory: () -> Unit,
    onApplyReplaceFile: (String) -> Unit,
    onInsertAtCursor: (String) -> Unit,
    onCreateFileWithCode: (String, String) -> Unit,
    onDismissError: () -> Unit,
    onCopiedToast: (String) -> Unit,
    onRetry: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var promptInput by remember { mutableStateOf("") }
    var dismissedMessageIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var tokenCheckDiag by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val appCheckStatus = AppCheckCoordinator.lastStatus

    LaunchedEffect(messages.size, aiState) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem((messages.size - 1).coerceAtLeast(0))
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Header + App Check Status Pill
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Column {
                        Text(
                            text = "Zenix AI Coding Assistant",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Context: $activeFilePath • ${if (appCheckStatus.isInitialized) "App Check Ready" else "Config Required"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = onClearHistory,
                    modifier = Modifier.testTag("ai_clear_history_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteSweep,
                        contentDescription = "Clear AI Conversation",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Quick Action Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val actions = buildList {
                if (selectedCode.isNotBlank()) {
                    add("Explain selection" to "Explain the selected code clearly line by line and note any issues.")
                }
                add("Debug file" to "Find any HTML, CSS, or JavaScript bugs in $activeFilePath and provide fixed code.")
                add("Optimize & Secure" to "Suggest performance, mobile WebView, and security improvements for $activeFilePath and provide refactored code.")
                add("Build UI Component" to "Generate a responsive mobile-friendly HTML/CSS/JS component matching this project's dark theme.")
                if (consoleErrors.any { it.level == "ERROR" }) {
                    add("Fix Console Errors" to "Explain and fix the recent JavaScript console errors in my preview.")
                }
            }
            actions.forEach { (label, prompt) ->
                AssistChip(
                    onClick = { onSendPrompt(prompt) },
                    label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                )
            }
        }

        // Diagnostics / Error Card
        if (aiState is AiGenerationUiState.Error) {
            Surface(
                color = ZenixCrimson.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, ZenixCrimson.copy(alpha = 0.45f)),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = ZenixCrimson, modifier = Modifier.size(18.dp))
                            Text(
                                text = "AI Connection / Attestation Issue",
                                style = MaterialTheme.typography.labelLarge,
                                color = ZenixCrimson
                            )
                        }
                        IconButton(onClick = onDismissError, modifier = Modifier.size(24.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Dismiss", modifier = Modifier.size(16.dp))
                        }
                    }
                    Text(
                        text = aiState.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.Security, contentDescription = null, tint = ZenixAmber, modifier = Modifier.size(14.dp))
                        Text(
                            text = "${appCheckStatus.mode}: ${tokenCheckDiag ?: appCheckStatus.detail}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (onRetry != null) {
                            OutlinedButton(
                                onClick = onRetry,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                modifier = Modifier.height(30.dp)
                            ) {
                                Text("Retry Prompt", fontSize = 11.sp)
                            }
                        }
                        TextButton(
                            onClick = {
                                AppCheckCoordinator.checkAppCheckTokenAsync { _, msg ->
                                    tokenCheckDiag = msg
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Text("Check Token", fontSize = 11.sp)
                        }
                    }
                }
            }
        }

        // Conversation List
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (messages.isEmpty() && aiState is AiGenerationUiState.Idle) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text("Ready to assist on $activeFilePath", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Ask Zenix AI to generate HTML/CSS/JS, explain selected code, debug runtime errors, or refactor your layout. Code suggestions always ask for your approval before modifying files.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            items(messages, key = { it.id }) { msg ->
                val isUser = msg.role == "user"
                val suggested = msg.suggestedCode?.takeIf { msg.id !in dismissedMessageIds }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (isUser) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f)
                        },
                        modifier = Modifier.fillMaxWidth(if (isUser) 0.86f else 0.96f)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = msg.text,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )

                            if (suggested != null) {
                                CodeReviewSuggestionCard(
                                    language = msg.suggestedLang ?: "html",
                                    currentCode = activeFileContent,
                                    suggestedCode = suggested,
                                    onReplaceCurrent = { onApplyReplaceFile(suggested) },
                                    onInsertCursor = { onInsertAtCursor(suggested) },
                                    onCreateNewFile = {
                                        val ext = when ((msg.suggestedLang ?: "").lowercase()) {
                                            "css" -> "css"
                                            "js", "javascript" -> "js"
                                            "json" -> "json"
                                            else -> "html"
                                        }
                                        onCreateFileWithCode("ai_component.$ext", suggested)
                                    },
                                    onCopy = {
                                        clipboard.setText(AnnotatedString(suggested))
                                        onCopiedToast("AI code copied to clipboard")
                                    },
                                    onReject = {
                                        dismissedMessageIds = dismissedMessageIds + msg.id
                                    }
                                )
                            }
                        }
                    }
                }
            }

            if (aiState is AiGenerationUiState.Loading) {
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(8.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text("Zenix AI is analyzing $activeFilePath...", style = MaterialTheme.typography.bodySmall)
                    }
                }
            } else if (aiState is AiGenerationUiState.Streaming) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = aiState.partialText,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
        }

        // Prompt Input Row
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = promptInput,
                    onValueChange = { promptInput = it },
                    placeholder = { Text("Ask AI to write, explain, or fix code...") },
                    maxLines = 3,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ai_prompt_input")
                )
                val busy = aiState is AiGenerationUiState.Loading || aiState is AiGenerationUiState.Streaming
                IconButton(
                    onClick = {
                        val trimmed = promptInput.trim()
                        if (trimmed.isNotEmpty() && !busy) {
                            promptInput = ""
                            onSendPrompt(trimmed)
                        }
                    },
                    enabled = promptInput.isNotBlank() && !busy,
                    modifier = Modifier.testTag("ai_send_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Send to AI",
                        tint = if (promptInput.isNotBlank() && !busy) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun CodeReviewSuggestionCard(
    language: String,
    currentCode: String,
    suggestedCode: String,
    onReplaceCurrent: () -> Unit,
    onInsertCursor: () -> Unit,
    onCreateNewFile: () -> Unit,
    onCopy: () -> Unit,
    onReject: () -> Unit
) {
    var showDiff by remember { mutableStateOf(false) }
    val diffLines = remember(currentCode, suggestedCode, showDiff) {
        if (showDiff) ZenixAiService.buildCompactDiff(currentCode, suggestedCode, maxLines = 28) else emptyList()
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color(0xFF0B1222),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "AI Suggestion (${language.uppercase()})",
                    style = MaterialTheme.typography.labelSmall,
                    color = ZenixEmerald,
                    fontWeight = FontWeight.Bold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { showDiff = !showDiff }, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)) {
                        Text(if (showDiff) "View Code" else "Review Diff", fontSize = 11.sp)
                    }
                    IconButton(onClick = onCopy, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.ContentCopy, contentDescription = "Copy code", modifier = Modifier.size(15.dp), tint = Color.White)
                    }
                    IconButton(onClick = onReject, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Reject suggestion", modifier = Modifier.size(15.dp), tint = ZenixCrimson)
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                if (!showDiff) {
                    Text(
                        text = suggestedCode.lines().take(24).joinToString("\n"),
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        color = Color(0xFFE2E8F0)
                    )
                } else {
                    Column {
                        diffLines.forEach { d ->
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
                                fontSize = 11.sp,
                                color = fg,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(bg)
                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Button(
                    onClick = onReplaceCurrent,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.height(32.dp)
                ) {
                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Apply to File", fontSize = 11.sp)
                }
                OutlinedButton(
                    onClick = onInsertCursor,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.height(32.dp)
                ) {
                    Text("Insert at Cursor", fontSize = 11.sp)
                }
                OutlinedButton(
                    onClick = onCreateNewFile,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.height(32.dp)
                ) {
                    Icon(Icons.Default.NoteAdd, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("New File", fontSize = 11.sp)
                }
            }
        }
    }
}

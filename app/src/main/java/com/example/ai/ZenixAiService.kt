package com.example.ai

import android.util.Log
import com.example.model.AiMessageEntity
import com.example.model.ConsoleLogEntry
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout

data class ParsedCodeSuggestion(
    val language: String,
    val code: String
)

data class DiffLine(
    val prefix: Char, // '+', '-', ' '
    val text: String
)

class ZenixAiService {

    companion object {
        private const val TAG = "ZenixAiService"
        private const val PRIMARY_TIMEOUT_MS = 25_000L
        private const val FALLBACK_TIMEOUT_MS = 35_000L

        private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
        private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
        private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
            "unavailable",
            "overloaded",
            "high demand",
            "resource exhausted",
            "resource_exhausted",
            "quota",
            "rate limit",
            "too many requests",
            "deadline exceeded"
        )

        fun extractFirstCodeBlock(markdown: String): ParsedCodeSuggestion? {
            val regex = Regex("""```([a-zA-Z0-9_-]*)\n([\s\S]*?)```""")
            val match = regex.find(markdown) ?: return null
            val lang = match.groupValues[1].trim().ifEmpty { "html" }.lowercase()
            val code = match.groupValues[2].trimEnd()
            if (code.isBlank()) return null
            return ParsedCodeSuggestion(lang, code)
        }

        fun buildCompactDiff(original: String, proposed: String, maxLines: Int = 40): List<DiffLine> {
            val origLines = original.lines()
            val propLines = proposed.lines()
            val result = mutableListOf<DiffLine>()
            val limit = maxOf(origLines.size, propLines.size).coerceAtMost(maxLines)
            var i = 0
            while (i < limit) {
                val o = origLines.getOrNull(i)
                val p = propLines.getOrNull(i)
                when {
                    o == p && o != null -> result.add(DiffLine(' ', o))
                    o != null && p != null -> {
                        result.add(DiffLine('-', o))
                        result.add(DiffLine('+', p))
                    }
                    o != null -> result.add(DiffLine('-', o))
                    p != null -> result.add(DiffLine('+', p))
                }
                i++
            }
            if (maxOf(origLines.size, propLines.size) > maxLines) {
                result.add(DiffLine(' ', "... (${maxOf(origLines.size, propLines.size) - maxLines} more lines)"))
            }
            return result
        }
    }

    private val systemPrompt: Content = content {
        text(
            """
            You are Zenix AI, a senior mobile Web & Android WebView IDE assistant inside ZENIX WEB2APK (created by AJIT // ZENIX).
            Help the developer build, debug, refactor, secure, and optimize HTML5, CSS3, modern JavaScript, and JSON web bundles targeted for Android WebView & APK/AAB packaging.
            Rules:
            - Be concise, accurate, and actionable.
            - When providing new or updated code, put the complete usable snippet in a single fenced markdown block (```html, ```css, ```javascript, or ```json).
            - Never invent external API keys or hardcoded secrets.
            - Focus on responsive mobile layout, WebView local-origin compatibility (https://zenix.local/), clean accessibility, and zero runtime JS errors.
            """.trimIndent()
        )
    }

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
                maxOutputTokens = 4096
            },
            systemInstruction = systemPrompt
        )

    // Lazy initialization prevents startup crash if Firebase config is inspected lazily
    private val primaryModel by lazy {
        createModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(block: suspend (GenerativeModel) -> T): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model transient error; failing over to flash-lite", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun streamAssistantReply(
        projectName: String,
        activeFilePath: String,
        activeFileContent: String,
        selectedSnippet: String,
        projectFileList: List<String>,
        consoleLogs: List<ConsoleLogEntry>,
        history: List<AiMessageEntity>,
        userPrompt: String,
        onPartialChunk: (String) -> Unit
    ): Result<String> {
        return try {
            val contextHeader = buildString {
                appendLine("=== PROJECT CONTEXT ===")
                appendLine("Project: $projectName")
                appendLine("Files: ${projectFileList.take(20).joinToString(", ")}")
                appendLine("Open File: $activeFilePath")
                if (selectedSnippet.isNotBlank()) {
                    appendLine("Selected Code:\n```\n${selectedSnippet.take(2500)}\n```")
                }
                appendLine("Current File Content (truncated to 5500 chars):\n```\n${activeFileContent.take(5500)}\n```")
                val errors = consoleLogs.filter { it.level == "ERROR" || it.level == "WARN" }.takeLast(6)
                if (errors.isNotEmpty()) {
                    appendLine("Recent Preview Console Issues:")
                    errors.forEach { appendLine("- [${it.level}] ${it.source}:${it.lineNumber}: ${it.message}") }
                }
                appendLine("=== USER REQUEST ===")
                appendLine(userPrompt)
            }

            val conversationHistory = history
                .filter { it.role == "user" || it.role == "model" }
                .takeLast(6)
                .map { msg ->
                    content(role = msg.role) { text(msg.text.take(2000)) }
                }

            val fullText = runWithFallback { model ->
                val chat = model.startChat(history = conversationHistory)
                val sb = StringBuilder()
                chat.sendMessageStream(contextHeader).collect { chunk ->
                    val piece = chunk.text ?: return@collect
                    sb.append(piece)
                    onPartialChunk(sb.toString())
                }
                sb.toString()
            }

            if (fullText.isBlank()) {
                Result.failure(IllegalStateException("AI returned an empty response. Please try again."))
            } else {
                Result.success(fullText)
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI request timed out", e)
            Result.failure(
                IllegalStateException(
                    "AI request timed out after retry (${FALLBACK_TIMEOUT_MS / 1000}s). Check network connectivity and try a shorter prompt."
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI inference failed: ${e.message}", e)
            val appCheckDiag = AppCheckCoordinator.lastStatus.detail
            val msg = buildString {
                append(e.localizedMessage ?: "AI service error")
                if (e.message?.contains("403") == true || e.message?.contains("App Check", true) == true) {
                    append("\nApp Check status: $appCheckDiag")
                }
            }
            Result.failure(IllegalStateException(msg, e))
        }
    }
}

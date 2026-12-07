package com.example.model

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class ProjectTemplate(val label: String) {
    BASE_TEMPLATE("HTML + CSS + JS"),
    HTML_CSS("HTML + CSS"),
    HTML_ONLY("HTML Only"),
    IMAGE_GALLERY("Image Gallery"),
    WEBSITE_URL("Website URL")
}

enum class ExportFormat(val label: String, val shortLabel: String) {
    APK_ONLY("APK Only", "APK Only"),
    AAB_ONLY("AAB Only", "AAB Only"),
    APK_AND_AAB("APK + AAB", "APK + AAB")
}

enum class ScreenRotation(val label: String, val manifestValue: String) {
    AUTO_ROTATE("Auto Rotate", "unspecified"),
    PORTRAIT("Portrait", "portrait"),
    LANDSCAPE("Landscape", "landscape")
}

enum class AppThemeMode(val label: String) {
    SYSTEM("System Default"),
    DARK("Dark Navy"),
    LIGHT("Clean Light")
}

enum class FileCategory(val label: String) {
    HTML_JS("HTML/JS"),
    IMAGE("Image"),
    MEDIA("Media"),
    PDF("PDF"),
    OTHER("Other")
}

object AvailablePermissions {
    data class PermissionSpec(
        val id: String,
        val label: String,
        val description: String,
        val defaultEnabled: Boolean
    )

    val all = listOf(
        PermissionSpec("android.permission.INTERNET", "Internet Access", "Required for web URLs & API calls", true),
        PermissionSpec("android.permission.ACCESS_NETWORK_STATE", "Network State", "Detect online/offline status", true),
        PermissionSpec("android.permission.CAMERA", "Camera", "WebRTC / file capture in WebView", false),
        PermissionSpec("android.permission.ACCESS_FINE_LOCATION", "Location", "HTML5 Geolocation API", false),
        PermissionSpec("android.permission.RECORD_AUDIO", "Microphone", "Audio capture in web apps", false),
        PermissionSpec("android.permission.VIBRATE", "Vibration", "Navigator.vibrate() haptic API", false),
        PermissionSpec("android.permission.POST_NOTIFICATIONS", "Notifications", "Android 13+ local alerts", false)
    )
}

object IconSwatches {
    val presets = listOf(
        "#D92B2B", // Crimson Red
        "#1A6DFF", // Zenix Electric Blue
        "#D97706", // Zenix Amber
        "#059669", // Emerald Green
        "#1E293B", // Midnight Slate
        "#881337"  // Deep Burgundy
    )

    val titleBarPresets = listOf(
        "#3F51B5",
        "#1A6DFF",
        "#0F172A",
        "#059669",
        "#D97706",
        "#DC2626",
        "#7C3AED",
        "#0891B2"
    )
}

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey val id: String,
    val name: String,
    val packageName: String,
    val versionName: String = "1.0.0",
    val versionCode: Int = 1,
    val titleBarColorHex: String = "#3F51B5",
    val screenRotation: String = ScreenRotation.AUTO_ROTATE.name,
    val homepage: String = "index.html",
    val sourceUrl: String = "",
    val offlineSnapshot: Boolean = false,
    val iconColorHex: String = "#D92B2B",
    val exportFormat: String = ExportFormat.APK_AND_AAB.name,
    val fullscreenMode: Boolean = false,
    val hideTitleBar: Boolean = false,
    val allowLongPress: Boolean = true,
    val showLoadingUi: Boolean = true,
    val allowZoom: Boolean = true,
    val pcMode: Boolean = false,
    val mediaAutoplay: Boolean = false,
    val swipeToRefresh: Boolean = true,
    val externalLinksInBrowser: Boolean = true,
    val enableJavaScript: Boolean = true,
    val templateType: String = ProjectTemplate.BASE_TEMPLATE.name,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    // Upgraded Studio fields (Room v2 migration safe)
    val splashEnabled: Boolean = true,
    val splashColorHex: String = "#090F1D",
    val splashDurationMs: Int = 1200,
    val appThemeMode: String = AppThemeMode.SYSTEM.name,
    val permissionsCsv: String = "android.permission.INTERNET,android.permission.ACCESS_NETWORK_STATE",
    val lastBackupAt: Long = 0L,
    val iconConfigJson: String = ""
)

@Entity(tableName = "builds")
data class BuildEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val appName: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Int,
    val iconColorHex: String,
    val exportFormat: String,
    val apkPath: String?,
    val apkSizeBytes: Long,
    val aabPath: String?,
    val aabSizeBytes: Long,
    val signingSha256: String,
    val sourceType: String,
    val createdAt: Long = System.currentTimeMillis(),
    // Upgraded Build Manager fields (Room v2 migration safe)
    val status: String = "SUCCESS",
    val buildLogs: String = "",
    val errorMessage: String? = null
)

@Entity(tableName = "ai_messages")
data class AiMessageEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val role: String, // "user", "model", "error"
    val text: String,
    val suggestedCode: String? = null,
    val suggestedLang: String? = null,
    val targetFile: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

data class ProjectFileItem(
    val name: String,
    val relativePath: String,
    val absolutePath: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val category: FileCategory,
    val isHomepage: Boolean,
    val isDirectory: Boolean = false
)

data class UrlCheckResult(
    val url: String,
    val isReachable: Boolean,
    val statusCode: Int,
    val title: String?,
    val contentType: String?,
    val responseTimeMs: Long,
    val errorMessage: String? = null,
    val finalUrl: String? = null,
    val redirectCount: Int = 0,
    val isHttps: Boolean = false,
    val serverHeader: String? = null,
    val contentLengthBytes: Long = -1L,
    val frameBlocked: Boolean = false
)

data class ZipEntrySummary(
    val name: String,
    val compressedSize: Long,
    val uncompressedSize: Long
)

data class InspectedPackage(
    val fileName: String,
    val fileSizeBytes: Long,
    val packageType: String,
    val appName: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Int,
    val minSdk: Int,
    val targetSdk: Int,
    val homepage: String?,
    val permissions: List<String>,
    val webAssets: List<String>,
    val totalEntries: Int,
    val signatureStatus: String,
    val signerSha256: String,
    val signingAlgorithm: String,
    val builtWithZenix: Boolean,
    val zenixDeveloperTag: String?,
    val manifestSummary: String,
    val entriesPreview: List<ZipEntrySummary>
)

data class BuildProgressState(
    val isBuilding: Boolean = false,
    val currentStep: String = "",
    val progress: Float = 0f,
    val logs: List<String> = emptyList(),
    val completedBuildId: String? = null,
    val error: String? = null
)

data class ConsoleLogEntry(
    val level: String, // "LOG", "WARN", "ERROR"
    val message: String,
    val source: String,
    val lineNumber: Int,
    val timestamp: Long = System.currentTimeMillis()
)

enum class DiagnosticSeverity { ERROR, WARNING, SUCCESS }

data class DiagnosticIssue(
    val id: String,
    val severity: DiagnosticSeverity,
    val category: String,
    val title: String,
    val detail: String,
    val filePath: String? = null,
    val lineNumber: Int? = null
)

data class ProjectAuditReport(
    val projectName: String,
    val readinessScore: Int,
    val isBuildReady: Boolean,
    val totalFiles: Int,
    val totalBundleSizeBytes: Long,
    val htmlCount: Int,
    val cssCount: Int,
    val jsCount: Int,
    val assetCount: Int,
    val issues: List<DiagnosticIssue>
)

data class BackupInspection(
    val archiveName: String,
    val hasProjectMeta: Boolean,
    val projectId: String?,
    val projectName: String,
    val packageName: String,
    val fileCount: Int,
    val totalBytes: Long,
    val hasHomepageHtml: Boolean,
    val warnings: List<String>
)

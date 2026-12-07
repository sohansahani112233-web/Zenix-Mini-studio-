package com.example.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.engine.BuildValidationIssue
import com.example.engine.PackageBuilderEngine
import com.example.engine.PackageInspectorEngine
import com.example.engine.ProjectBackupEngine
import com.example.engine.SigningKeyManager
import com.example.engine.WebsiteFetcher
import com.example.model.AiMessageEntity
import com.example.model.BackupInspection
import com.example.model.BuildEntity
import com.example.model.ExportFormat
import com.example.model.FileCategory
import com.example.model.InspectedPackage
import com.example.model.ProjectEntity
import com.example.model.ProjectFileItem
import com.example.model.ProjectTemplate
import com.example.model.UrlCheckResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.util.UUID
import java.util.zip.ZipInputStream

data class ProjectSearchHit(
    val relativePath: String,
    val lineNumber: Int,
    val linePreview: String
)

class ZenixRepository(private val context: Context) {
    private val db = ZenixDatabase.getInstance(context)
    private val projectDao = db.projectDao()
    private val buildDao = db.buildDao()
    private val aiMessageDao = db.aiMessageDao()
    private val settingsStore = SettingsDataStore(context)

    val signingKeyManager = SigningKeyManager(context)
    private val packageBuilder = PackageBuilderEngine(context, signingKeyManager)
    private val packageInspector = PackageInspectorEngine(context)
    private val websiteFetcher = WebsiteFetcher()
    private val backupEngine = ProjectBackupEngine(context)

    private val projectsRoot = File(context.filesDir, "projects").apply { mkdirs() }

    val allProjects: Flow<List<ProjectEntity>> = projectDao.observeAllProjects()
    val allBuilds: Flow<List<BuildEntity>> = buildDao.observeAllBuilds()
    val appSettings: Flow<AppSettings> = settingsStore.settingsFlow
    val signingSha256: StateFlow<String> = signingKeyManager.sha256Fingerprint

    fun observeProject(projectId: String): Flow<ProjectEntity?> = projectDao.observeProject(projectId)

    fun observeAiMessages(projectId: String): Flow<List<AiMessageEntity>> =
        aiMessageDao.observeMessages(projectId)

    suspend fun insertAiMessage(message: AiMessageEntity) =
        aiMessageDao.insertMessage(message)

    suspend fun clearAiMessages(projectId: String) =
        aiMessageDao.clearProjectMessages(projectId)

    suspend fun getProject(projectId: String): ProjectEntity? = projectDao.getProjectById(projectId)

    fun getProjectDir(projectId: String): File =
        File(projectsRoot, projectId).apply { mkdirs() }

    fun getProjectWwwDir(projectId: String): File =
        File(getProjectDir(projectId), "www").apply { mkdirs() }

    fun getCustomIconFile(projectId: String): File =
        File(getProjectDir(projectId), ProjectBackupEngine.ICON_FILE)

    suspend fun saveCustomProjectIcon(projectId: String, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return@withContext false
            getCustomIconFile(projectId).writeBytes(bytes)
            true
        }.getOrDefault(false)
    }

    suspend fun clearCustomProjectIcon(projectId: String) = withContext(Dispatchers.IO) {
        val f = getCustomIconFile(projectId)
        if (f.exists()) f.delete()
    }

    suspend fun setDarkMode(enabled: Boolean) = settingsStore.setDarkMode(enabled)

    suspend fun setDefaultExportFormat(format: ExportFormat) =
        settingsStore.setDefaultExportFormat(format)

    suspend fun setEditorAutoSave(enabled: Boolean) = settingsStore.setEditorAutoSave(enabled)

    suspend fun setEditorFontSize(sizeSp: Int) = settingsStore.setEditorFontSize(sizeSp)

    suspend fun setEditorWordWrap(enabled: Boolean) = settingsStore.setEditorWordWrap(enabled)

    suspend fun rotateSigningKey(): String = signingKeyManager.rotateKey()

    suspend fun createProject(
        name: String,
        template: ProjectTemplate,
        iconColorHex: String,
        importedUris: List<Uri> = emptyList(),
        pastedHtmlCode: String? = null,
        defaultExportFormat: ExportFormat = ExportFormat.APK_AND_AAB,
        iconConfigJson: String = "",
        customIconUri: Uri? = null
    ): ProjectEntity = withContext(Dispatchers.IO) {
        val cleanName = name.trim().ifEmpty { "MyWebsite" }
        val id = UUID.randomUUID().toString()
        val pkgSlug = sanitizePackageSegment(cleanName)
        val project = ProjectEntity(
            id = id,
            name = cleanName,
            packageName = "com.zenix.$pkgSlug",
            iconColorHex = iconColorHex,
            exportFormat = defaultExportFormat.name,
            templateType = template.name,
            iconConfigJson = iconConfigJson
        )
        if (customIconUri != null) {
            saveCustomProjectIcon(id, customIconUri)
        }
        val wwwDir = getProjectWwwDir(id)

        if (importedUris.isNotEmpty()) {
            importUrisIntoDir(importedUris, wwwDir)
        }

        val cleanPasted = pastedHtmlCode?.trim().orEmpty()
        if (cleanPasted.isNotEmpty()) {
            val normalizedHtml = if (cleanPasted.contains("<html", ignoreCase = true)) {
                cleanPasted
            } else {
                """
                <!DOCTYPE html>
                <html lang="en">
                <head>
                  <meta charset="UTF-8" />
                  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
                  <title>$cleanName</title>
                </head>
                <body>
                $cleanPasted
                </body>
                </html>
                """.trimIndent()
            }
            File(wwwDir, "index.html").writeText(normalizedHtml)
        }

        val existingHtmlFiles = wwwDir.walkTopDown()
            .filter { it.isFile && (it.extension.equals("html", true) || it.extension.equals("htm", true)) }
            .toList()

        if (existingHtmlFiles.isEmpty()) {
            when (template) {
                ProjectTemplate.IMAGE_GALLERY -> writeGalleryTemplate(wwwDir, cleanName)
                ProjectTemplate.HTML_CSS -> writeHtmlCssTemplate(wwwDir, cleanName)
                ProjectTemplate.HTML_ONLY -> writeHtmlOnlyTemplate(wwwDir, cleanName)
                else -> writeBaseTemplate(wwwDir, cleanName)
            }
        }

        val homepageFile = if (File(wwwDir, "index.html").exists()) {
            "index.html"
        } else {
            val firstHtml = wwwDir.walkTopDown()
                .filter { it.isFile && (it.extension.equals("html", true) || it.extension.equals("htm", true)) }
                .firstOrNull()
            firstHtml?.relativeTo(wwwDir)?.path?.replace('\\', '/') ?: "index.html"
        }

        val finalProject = project.copy(homepage = homepageFile)
        projectDao.insertProject(finalProject)
        finalProject
    }

    suspend fun createOrUpdateUrlProject(
        rawUrl: String,
        offlineSnapshot: Boolean,
        defaultExportFormat: ExportFormat
    ): Result<ProjectEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val normalizedUrl = websiteFetcher.normalizeUrl(rawUrl)
            require(normalizedUrl.isNotBlank()) { "Website URL cannot be empty" }
            val host = runCatching {
                java.net.URI(normalizedUrl).host?.removePrefix("www.") ?: "webapp"
            }.getOrDefault("webapp")
            val appName = host.substringBefore('.').replaceFirstChar { it.uppercase() }.ifBlank { "WebApp" }
            val id = UUID.randomUUID().toString()
            val wwwDir = getProjectWwwDir(id)

            if (offlineSnapshot) {
                val res = websiteFetcher.captureOfflineSnapshot(normalizedUrl, wwwDir)
                if (res.isFailure) {
                    writeOfflineFallbackHtml(wwwDir, appName, normalizedUrl, res.exceptionOrNull()?.message)
                }
            } else {
                writeRedirectBridgeHtml(wwwDir, appName, normalizedUrl)
            }

            val project = ProjectEntity(
                id = id,
                name = appName,
                packageName = "com.zenix.${sanitizePackageSegment(appName)}",
                homepage = if (offlineSnapshot) "index.html" else normalizedUrl,
                sourceUrl = normalizedUrl,
                offlineSnapshot = offlineSnapshot,
                iconColorHex = "#1A6DFF",
                exportFormat = defaultExportFormat.name,
                templateType = ProjectTemplate.WEBSITE_URL.name
            )
            projectDao.insertProject(project)
            project
        }
    }

    suspend fun updateProject(project: ProjectEntity) {
        projectDao.updateProject(project.copy(updatedAt = System.currentTimeMillis()))
    }

    suspend fun deleteProject(projectId: String) = withContext(Dispatchers.IO) {
        aiMessageDao.clearProjectMessages(projectId)
        projectDao.deleteProjectById(projectId)
        File(projectsRoot, projectId).deleteRecursively()
    }

    suspend fun listProjectFiles(
        project: ProjectEntity,
        includeDirectories: Boolean = false
    ): List<ProjectFileItem> = withContext(Dispatchers.IO) {
        val wwwDir = getProjectWwwDir(project.id)
        if (!wwwDir.exists()) return@withContext emptyList()
        wwwDir.walkTopDown()
            .filter { it != wwwDir && (includeDirectories || it.isFile) }
            .map { file ->
                val rel = file.relativeTo(wwwDir).path.replace('\\', '/')
                ProjectFileItem(
                    name = file.name,
                    relativePath = rel,
                    absolutePath = file.absolutePath,
                    sizeBytes = if (file.isFile) file.length() else 0L,
                    lastModified = file.lastModified(),
                    category = if (file.isDirectory) FileCategory.OTHER else classifyFile(file.name),
                    isHomepage = !file.isDirectory && rel.equals(project.homepage, ignoreCase = true),
                    isDirectory = file.isDirectory
                )
            }
            .sortedWith(
                compareByDescending<ProjectFileItem> { it.isHomepage }
                    .thenByDescending { it.isDirectory }
                    .thenBy { it.relativePath }
            )
            .toList()
    }

    suspend fun createFolder(projectId: String, relativeFolderPath: String): Boolean = withContext(Dispatchers.IO) {
        val wwwDir = getProjectWwwDir(projectId)
        val clean = relativeFolderPath.trim().trimStart('/').replace("..", "")
        if (clean.isBlank()) return@withContext false
        val target = File(wwwDir, clean)
        val ok = target.mkdirs() || target.exists()
        if (ok) {
            projectDao.getProjectById(projectId)?.let {
                projectDao.updateProject(it.copy(updatedAt = System.currentTimeMillis()))
            }
        }
        ok
    }

    suspend fun renameFileOrFolder(
        projectId: String,
        oldRelativePath: String,
        newRelativePath: String
    ): Boolean = withContext(Dispatchers.IO) {
        val wwwDir = getProjectWwwDir(projectId)
        val cleanOld = oldRelativePath.trimStart('/').replace("..", "")
        val cleanNew = newRelativePath.trimStart('/').replace("..", "")
        if (cleanOld.isBlank() || cleanNew.isBlank() || cleanOld == cleanNew) return@withContext false
        val src = File(wwwDir, cleanOld)
        val dst = File(wwwDir, cleanNew)
        if (!src.exists() || dst.exists()) return@withContext false
        dst.parentFile?.mkdirs()
        val ok = src.renameTo(dst)
        if (ok) {
            projectDao.getProjectById(projectId)?.let { proj ->
                val newHome = if (proj.homepage.equals(cleanOld, true)) cleanNew else proj.homepage
                projectDao.updateProject(proj.copy(homepage = newHome, updatedAt = System.currentTimeMillis()))
            }
        }
        ok
    }

    suspend fun duplicateProjectFile(projectId: String, relativePath: String): String? = withContext(Dispatchers.IO) {
        val wwwDir = getProjectWwwDir(projectId)
        val clean = relativePath.trimStart('/').replace("..", "")
        val src = File(wwwDir, clean)
        if (!src.exists() || !src.isFile) return@withContext null
        val dotIdx = clean.lastIndexOf('.')
        val base = if (dotIdx > 0) clean.substring(0, dotIdx) else clean
        val ext = if (dotIdx > 0) clean.substring(dotIdx) else ""
        var copyIndex = 1
        var candidate = "${base}_copy$ext"
        while (File(wwwDir, candidate).exists()) {
            copyIndex++
            candidate = "${base}_copy$copyIndex$ext"
        }
        File(wwwDir, candidate).apply {
            parentFile?.mkdirs()
            writeBytes(src.readBytes())
        }
        projectDao.getProjectById(projectId)?.let {
            projectDao.updateProject(it.copy(updatedAt = System.currentTimeMillis()))
        }
        candidate
    }

    suspend fun searchInProject(
        projectId: String,
        query: String,
        caseSensitive: Boolean = false,
        wholeWord: Boolean = false,
        useRegex: Boolean = false
    ): List<ProjectSearchHit> = withContext(Dispatchers.IO) {
        if (query.isEmpty()) return@withContext emptyList()
        val wwwDir = getProjectWwwDir(projectId)
        if (!wwwDir.exists()) return@withContext emptyList()

        val regex = runCatching {
            val pattern = when {
                useRegex -> query
                wholeWord -> "\\b${Regex.escape(query)}\\b"
                else -> Regex.escape(query)
            }
            if (caseSensitive) Regex(pattern) else Regex(pattern, RegexOption.IGNORE_CASE)
        }.getOrNull() ?: return@withContext emptyList()

        val textExts = setOf("html", "htm", "css", "js", "mjs", "json", "txt", "xml", "svg", "md")
        val hits = mutableListOf<ProjectSearchHit>()
        wwwDir.walkTopDown()
            .filter { it.isFile && it.extension.lowercase() in textExts && it.length() <= 512_000 }
            .forEach { file ->
                val rel = file.relativeTo(wwwDir).path.replace('\\', '/')
                file.readLines().forEachIndexed { idx, line ->
                    if (regex.containsMatchIn(line)) {
                        hits.add(ProjectSearchHit(rel, idx + 1, line.trim().take(140)))
                    }
                }
            }
        hits
    }

    suspend fun readProjectFileText(projectId: String, relativePath: String): String = withContext(Dispatchers.IO) {
        val file = File(getProjectWwwDir(projectId), relativePath)
        if (file.exists() && file.isFile) file.readText() else ""
    }

    suspend fun writeProjectFileText(
        projectId: String,
        relativePath: String,
        content: String,
        autoLinkToHomepage: Boolean = false
    ) = withContext(Dispatchers.IO) {
        val wwwDir = getProjectWwwDir(projectId)
        val safeRel = relativePath.trimStart('/').replace("..", "")
        val file = File(wwwDir, safeRel)
        file.parentFile?.mkdirs()
        file.writeText(content)

        val project = projectDao.getProjectById(projectId)
        if (autoLinkToHomepage && project != null) {
            val homePath = if (project.homepage.startsWith("http", true)) "index.html" else project.homepage
            val homeFile = File(wwwDir, homePath)
            if (homeFile.exists() && !safeRel.equals(homePath, true)) {
                var html = homeFile.readText()
                if (safeRel.endsWith(".css", true) && !html.contains(safeRel)) {
                    val tag = """<link rel="stylesheet" href="$safeRel" />"""
                    html = if (html.contains("</head>", true)) {
                        html.replaceFirst(Regex("</head>", RegexOption.IGNORE_CASE), "  $tag\n</head>")
                    } else {
                        "$tag\n$html"
                    }
                    homeFile.writeText(html)
                } else if (safeRel.endsWith(".js", true) && !html.contains(safeRel)) {
                    val tag = """<script src="$safeRel"></script>"""
                    html = if (html.contains("</body>", true)) {
                        html.replaceFirst(Regex("</body>", RegexOption.IGNORE_CASE), "  $tag\n</body>")
                    } else {
                        "$html\n$tag"
                    }
                    homeFile.writeText(html)
                }
            }
        }

        project?.let {
            projectDao.updateProject(it.copy(updatedAt = System.currentTimeMillis()))
        }
    }

    suspend fun importFilesToProject(projectId: String, uris: List<Uri>): Int = withContext(Dispatchers.IO) {
        val wwwDir = getProjectWwwDir(projectId)
        val importedNames = mutableListOf<String>()
        val count = importUrisIntoDir(uris, wwwDir, importedNames)
        if (count > 0) {
            projectDao.getProjectById(projectId)?.let { proj ->
                val importedIndex = importedNames.firstOrNull {
                    it.equals("index.html", true) || it.endsWith("/index.html", true)
                }
                val importedHtml = importedIndex ?: importedNames.firstOrNull {
                    it.endsWith(".html", true) || it.endsWith(".htm", true)
                }
                val newHome = if (importedHtml != null && !File(wwwDir, proj.homepage).exists()) {
                    importedHtml
                } else if (importedHtml != null && importedNames.none { it.equals("index.html", true) } && importedNames.count { it.endsWith(".html", true) || it.endsWith(".htm", true) } == 1) {
                    importedHtml
                } else {
                    proj.homepage
                }
                projectDao.updateProject(
                    proj.copy(
                        homepage = newHome,
                        updatedAt = System.currentTimeMillis()
                    )
                )
            }
        }
        count
    }

    suspend fun deleteProjectFile(projectId: String, relativePath: String) = withContext(Dispatchers.IO) {
        val file = File(getProjectWwwDir(projectId), relativePath)
        if (file.exists()) {
            if (file.isDirectory) file.deleteRecursively() else file.delete()
        }
        projectDao.getProjectById(projectId)?.let {
            projectDao.updateProject(it.copy(updatedAt = System.currentTimeMillis()))
        }
    }

    suspend fun checkWebsiteUrl(url: String): UrlCheckResult = websiteFetcher.checkUrl(url)

    fun validateProjectBeforeBuild(project: ProjectEntity): List<BuildValidationIssue> =
        packageBuilder.validateProjectForBuild(
            project = project,
            wwwDir = getProjectWwwDir(project.id),
            customIconFile = getCustomIconFile(project.id).takeIf { it.exists() }
        )

    suspend fun insertRestoredProject(project: ProjectEntity) = withContext(Dispatchers.IO) {
        projectDao.insertProject(project)
    }

    suspend fun buildProject(
        project: ProjectEntity,
        onProgress: suspend (String, Float) -> Unit
    ): Result<BuildEntity> = withContext(Dispatchers.IO) {
        val exportFormat = runCatching { ExportFormat.valueOf(project.exportFormat) }
            .getOrDefault(ExportFormat.APK_AND_AAB)
        val wwwDir = getProjectWwwDir(project.id)
        val customIcon = getCustomIconFile(project.id).takeIf { it.exists() }
        val buildId = UUID.randomUUID().toString()
        val capturedLogs = mutableListOf<String>()

        val result = runCatching {
            if (project.sourceUrl.isNotBlank() && project.offlineSnapshot) {
                capturedLogs.add("Capturing live offline snapshot for ${project.sourceUrl}...")
                onProgress("Capturing live offline snapshot...", 0.08f)
                websiteFetcher.captureOfflineSnapshot(project.sourceUrl, wwwDir)
            }

            packageBuilder.buildPackage(
                buildId = buildId,
                project = project,
                wwwDir = wwwDir,
                exportFormat = exportFormat,
                customIconFile = customIcon,
                onProgress = { msg, p ->
                    capturedLogs.add(msg)
                    onProgress(msg, p)
                }
            )
        }

        val sourceType = when {
            project.sourceUrl.isNotBlank() && project.offlineSnapshot -> "SNAPSHOT"
            project.sourceUrl.isNotBlank() -> "URL"
            else -> detectHtmlBundleLabel(wwwDir)
        }

        result.fold(
            onSuccess = { built ->
                val build = BuildEntity(
                    id = buildId,
                    projectId = project.id,
                    appName = project.name,
                    packageName = project.packageName,
                    versionName = project.versionName,
                    versionCode = project.versionCode,
                    iconColorHex = project.iconColorHex,
                    exportFormat = exportFormat.name,
                    apkPath = built.apkFile?.absolutePath,
                    apkSizeBytes = built.apkFile?.length() ?: 0L,
                    aabPath = built.aabFile?.absolutePath,
                    aabSizeBytes = built.aabFile?.length() ?: 0L,
                    signingSha256 = built.signingSha256,
                    sourceType = sourceType,
                    status = "SUCCESS",
                    buildLogs = built.logs.joinToString("\n"),
                    errorMessage = null
                )
                buildDao.insertBuild(build)
                Result.success(build)
            },
            onFailure = { ex ->
                val errMsg = ex.localizedMessage ?: "Build failed due to an unexpected error."
                capturedLogs.add("ERROR: $errMsg")
                val failedBuild = BuildEntity(
                    id = buildId,
                    projectId = project.id,
                    appName = project.name,
                    packageName = project.packageName,
                    versionName = project.versionName,
                    versionCode = project.versionCode,
                    iconColorHex = project.iconColorHex,
                    exportFormat = exportFormat.name,
                    apkPath = null,
                    apkSizeBytes = 0L,
                    aabPath = null,
                    aabSizeBytes = 0L,
                    signingSha256 = signingKeyManager.sha256Fingerprint.value,
                    sourceType = sourceType,
                    status = "FAILED",
                    buildLogs = capturedLogs.joinToString("\n"),
                    errorMessage = errMsg
                )
                buildDao.insertBuild(failedBuild)
                Result.failure(ex)
            }
        )
    }

    // Manual Backup & Export
    suspend fun exportProjectBackup(
        project: ProjectEntity,
        destinationUri: Uri,
        sourceOnly: Boolean = false
    ): Result<Long> {
        val res = backupEngine.exportProjectBackupToUri(
            project = project,
            projectDir = getProjectDir(project.id),
            destinationUri = destinationUri,
            sourceOnly = sourceOnly
        )
        if (res.isSuccess && !sourceOnly) {
            projectDao.updateProject(project.copy(lastBackupAt = System.currentTimeMillis()))
        }
        return res
    }

    suspend fun exportAllProjectsBackup(destinationUri: Uri): Result<Long> {
        val projects = allProjects.first()
        val pairs = projects.map { it to getProjectDir(it.id) }
        val res = backupEngine.exportAllProjectsBackupToUri(pairs, destinationUri)
        if (res.isSuccess) {
            val now = System.currentTimeMillis()
            projects.forEach { projectDao.updateProject(it.copy(lastBackupAt = now)) }
        }
        return res
    }

    suspend fun inspectBackupArchive(uri: Uri): Result<BackupInspection> =
        backupEngine.inspectBackupUri(uri)

    suspend fun restoreBackupArchive(
        uri: Uri,
        overwriteExistingId: String?
    ): Result<List<ProjectEntity>> {
        val existingIds = allProjects.first().map { it.id }.toSet()
        val res = backupEngine.restoreFromBackupUri(uri, projectsRoot, overwriteExistingId, existingIds)
        res.onSuccess { list ->
            list.forEach { restoredProj ->
                projectDao.insertProject(restoredProj)
            }
        }
        return res
    }

    private fun detectHtmlBundleLabel(wwwDir: File): String {
        val files = wwwDir.walkTopDown().filter { it.isFile }.toList()
        val hasCss = files.any { it.extension.equals("css", true) }
        val hasJs = files.any { it.extension.equals("js", true) || it.extension.equals("mjs", true) }
        return when {
            hasCss && hasJs -> "HTML+CSS+JS"
            hasCss -> "HTML+CSS"
            hasJs -> "HTML+JS"
            else -> "HTML"
        }
    }

    suspend fun deleteBuild(build: BuildEntity) = withContext(Dispatchers.IO) {
        build.apkPath?.let { File(it).parentFile?.deleteRecursively() }
        build.aabPath?.let { File(it).parentFile?.deleteRecursively() }
        buildDao.deleteBuildById(build.id)
    }

    suspend fun exportArtifactToUri(sourcePath: String, destinationUri: Uri): Result<Long> =
        withContext(Dispatchers.IO) {
            runCatching {
                val src = File(sourcePath)
                require(src.exists()) { "Build file not found" }
                context.contentResolver.openOutputStream(destinationUri)?.use { out ->
                    src.inputStream().use { input -> input.copyTo(out) }
                } ?: error("Cannot open destination URI")
                src.length()
            }
        }

    suspend fun inspectBuildFile(path: String): Result<InspectedPackage> =
        packageInspector.inspectFile(File(path))

    suspend fun inspectUri(uri: Uri): Result<InspectedPackage> =
        packageInspector.inspectUri(uri)

    suspend fun clearAppCache(): Long = withContext(Dispatchers.IO) {
        var cleared = 0L
        context.cacheDir?.let { dir ->
            cleared += dirSize(dir)
            dir.listFiles()?.forEach { it.deleteRecursively() }
        }
        cleared
    }

    private fun dirSize(dir: File): Long {
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    private fun importUrisIntoDir(
        uris: List<Uri>,
        targetDir: File,
        importedNames: MutableList<String>? = null
    ): Int {
        var count = 0
        val targetCanonical = targetDir.canonicalFile
        for (uri in uris) {
            val fileName = resolveFileName(uri) ?: "imported_${System.currentTimeMillis()}"
            runCatching {
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: return@runCatching
                if (fileName.endsWith(".zip", ignoreCase = true)) {
                    ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                        var entry = zis.nextEntry
                        while (entry != null) {
                            if (!entry.isDirectory) {
                                val safeName = entry.name.trimStart('/')
                                val dest = File(targetDir, safeName).canonicalFile
                                if (dest.path.startsWith(targetCanonical.path + File.separator)) {
                                    dest.parentFile?.mkdirs()
                                    dest.writeBytes(zis.readBytes())
                                    importedNames?.add(dest.relativeTo(targetCanonical).path.replace('\\', '/'))
                                    count++
                                }
                            }
                            zis.closeEntry()
                            entry = zis.nextEntry
                        }
                    }
                } else {
                    val safeFileName = fileName.trimStart('/').replace("..", "")
                    val dest = File(targetDir, safeFileName).canonicalFile
                    if (dest.path.startsWith(targetCanonical.path + File.separator)) {
                        dest.parentFile?.mkdirs()
                        dest.writeBytes(bytes)
                        importedNames?.add(dest.relativeTo(targetCanonical).path.replace('\\', '/'))
                        count++
                    }
                }
            }
        }
        return count
    }

    private fun resolveFileName(uri: Uri): String? {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return cursor.getString(idx)
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun classifyFile(name: String): FileCategory {
        val ext = name.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "html", "htm", "js", "mjs", "css", "json", "txt", "xml", "svg" -> FileCategory.HTML_JS
            "png", "jpg", "jpeg", "webp", "gif", "bmp", "ico" -> FileCategory.IMAGE
            "mp4", "webm", "mp3", "wav", "ogg", "m4a" -> FileCategory.MEDIA
            "pdf" -> FileCategory.PDF
            else -> FileCategory.OTHER
        }
    }

    fun sanitizePackageSegment(raw: String): String {
        val cleaned = raw.lowercase()
            .replace(Regex("[^a-z0-9]"), "")
            .ifEmpty { "webapp" }
        return if (cleaned.first().isDigit()) "app$cleaned" else cleaned
    }

    private fun writeHtmlOnlyTemplate(wwwDir: File, appName: String) {
        File(wwwDir, "index.html").writeText(
            """
            <!DOCTYPE html>
            <html lang="en">
            <head>
              <meta charset="UTF-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1.0" />
              <title>$appName</title>
            </head>
            <body style="margin:0;min-height:100vh;display:grid;place-items:center;font-family:system-ui,sans-serif;background:#0f172a;color:#f8fafc;padding:24px;">
              <main style="max-width:420px;background:#1e293b;border-radius:20px;padding:28px;text-align:center;">
                <p style="font-size:11px;letter-spacing:1.4px;color:#38bdf8;font-weight:700;">ZENIX // HTML ONLY</p>
                <h1>$appName</h1>
                <p style="color:#cbd5e1;">Single-file HTML app ready to package into .APK &amp; .AAB.</p>
              </main>
            </body>
            </html>
            """.trimIndent()
        )
    }

    private fun writeHtmlCssTemplate(wwwDir: File, appName: String) {
        File(wwwDir, "index.html").writeText(
            """
            <!DOCTYPE html>
            <html lang="en">
            <head>
              <meta charset="UTF-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1.0" />
              <title>$appName</title>
              <link rel="stylesheet" href="style.css" />
            </head>
            <body>
              <main class="card">
                <span class="badge">ZENIX // HTML + CSS</span>
                <h1>$appName</h1>
                <p>Styled HTML &amp; CSS bundle ready for APK &amp; AAB export.</p>
              </main>
            </body>
            </html>
            """.trimIndent()
        )
        File(wwwDir, "style.css").writeText(baseCss())
    }

    private fun writeBaseTemplate(wwwDir: File, appName: String) {
        File(wwwDir, "index.html").writeText(
            """
            <!DOCTYPE html>
            <html lang="en">
            <head>
              <meta charset="UTF-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1.0" />
              <title>$appName</title>
              <link rel="stylesheet" href="style.css" />
            </head>
            <body>
              <main class="card">
                <span class="badge">ZENIX // WEB2APK</span>
                <h1>$appName</h1>
                <p>HTML + CSS + JavaScript bundle ready for signed .APK &amp; .AAB.</p>
                <button id="pingBtn">Test Interactive JS</button>
                <p id="status" class="status"></p>
              </main>
              <script src="app.js"></script>
            </body>
            </html>
            """.trimIndent()
        )
        File(wwwDir, "style.css").writeText(baseCss())
        File(wwwDir, "app.js").writeText(
            """
            document.getElementById('pingBtn')?.addEventListener('click', () => {
              const status = document.getElementById('status');
              if (status) {
                status.textContent = 'JS Runtime Active • ' + new Date().toLocaleTimeString();
              }
            });
            """.trimIndent()
        )
    }

    private fun baseCss(): String = """
        :root {
          --bg: #0f172a;
          --card: #1e293b;
          --accent: #38bdf8;
          --text: #f8fafc;
        }
        * { box-sizing: border-box; margin: 0; padding: 0; }
        body {
          min-height: 100vh;
          display: grid;
          place-items: center;
          font-family: system-ui, -apple-system, sans-serif;
          background: linear-gradient(135deg, #090f1d, #0f172a);
          color: var(--text);
          padding: 24px;
        }
        .card {
          width: 100%;
          max-width: 420px;
          background: var(--card);
          border: 1px solid rgba(255,255,255,0.08);
          border-radius: 20px;
          padding: 28px;
          text-align: center;
          box-shadow: 0 20px 45px rgba(0,0,0,0.4);
        }
        .badge {
          display: inline-block;
          font-size: 11px;
          letter-spacing: 1.5px;
          font-weight: 700;
          color: var(--accent);
          background: rgba(56,189,248,0.12);
          padding: 6px 12px;
          border-radius: 999px;
          margin-bottom: 16px;
        }
        h1 { font-size: 26px; margin-bottom: 10px; }
        p { color: #cbd5e1; line-height: 1.5; margin-bottom: 20px; }
        button {
          background: #1a6dff;
          color: #fff;
          border: none;
          padding: 12px 22px;
          border-radius: 999px;
          font-weight: 600;
          font-size: 15px;
          cursor: pointer;
        }
        .status { margin-top: 16px; margin-bottom: 0; color: #34d399; font-size: 13px; }
    """.trimIndent()

    private fun writeGalleryTemplate(wwwDir: File, appName: String) {
        File(wwwDir, "index.html").writeText(
            """
            <!DOCTYPE html>
            <html lang="en">
            <head>
              <meta charset="UTF-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1.0" />
              <title>$appName Gallery</title>
              <link rel="stylesheet" href="style.css" />
            </head>
            <body>
              <header>
                <h1>$appName</h1>
                <p>Zenix Image Gallery Template</p>
              </header>
              <section class="grid" id="gallery"></section>
              <div id="lightbox" class="lightbox hidden" onclick="this.classList.add('hidden')">
                <div class="lightbox-card" id="lightboxTitle"></div>
              </div>
              <script src="app.js"></script>
            </body>
            </html>
            """.trimIndent()
        )
        File(wwwDir, "style.css").writeText(
            """
            body { font-family: system-ui, sans-serif; margin: 0; padding: 20px; background: #0b1120; color: #f8fafc; }
            header { margin-bottom: 20px; }
            header p { color: #94a3b8; font-size: 14px; }
            .grid { display: grid; grid-template-columns: repeat(2, 1fr); gap: 12px; }
            .tile {
              aspect-ratio: 1;
              border-radius: 16px;
              display: flex;
              align-items: flex-end;
              padding: 12px;
              font-weight: 600;
              font-size: 13px;
              cursor: pointer;
            }
            .lightbox {
              position: fixed; inset: 0; background: rgba(0,0,0,0.8);
              display: grid; place-items: center; padding: 24px;
            }
            .lightbox.hidden { display: none; }
            .lightbox-card {
              background: #1e293b; padding: 28px; border-radius: 20px; font-size: 18px;
            }
            """.trimIndent()
        )
        File(wwwDir, "app.js").writeText(
            """
            const palette = ['#1a6dff', '#0ea5e9', '#d97706', '#10b981', '#8b5cf6', '#e11d48'];
            const grid = document.getElementById('gallery');
            const box = document.getElementById('lightbox');
            const boxTitle = document.getElementById('lightboxTitle');
            palette.forEach((color, idx) => {
              const div = document.createElement('div');
              div.className = 'tile';
              div.style.background = color;
              div.textContent = 'Frame #' + (idx + 1);
              div.onclick = () => {
                boxTitle.textContent = 'Selected Frame #' + (idx + 1);
                box.classList.remove('hidden');
              };
              grid.appendChild(div);
            });
            """.trimIndent()
        )
    }

    private fun writeRedirectBridgeHtml(wwwDir: File, appName: String, url: String) {
        File(wwwDir, "index.html").writeText(
            """
            <!DOCTYPE html>
            <html>
            <head>
              <meta charset="UTF-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1.0" />
              <title>$appName</title>
              <meta http-equiv="refresh" content="0; url=$url" />
            </head>
            <body>
              <p>Loading <a href="$url">$url</a>...</p>
            </body>
            </html>
            """.trimIndent()
        )
    }

    private fun writeOfflineFallbackHtml(wwwDir: File, appName: String, url: String, error: String?) {
        File(wwwDir, "index.html").writeText(
            """
            <!DOCTYPE html>
            <html>
            <head>
              <meta charset="UTF-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1.0" />
              <title>$appName (Offline)</title>
            </head>
            <body style="font-family:system-ui;padding:24px;background:#0f172a;color:#f8fafc;">
              <h2>$appName</h2>
              <p>Target URL: <code>$url</code></p>
              <p>Offline snapshot fallback (${error ?: "Network unavailable"}).</p>
            </body>
            </html>
            """.trimIndent()
        )
    }
}

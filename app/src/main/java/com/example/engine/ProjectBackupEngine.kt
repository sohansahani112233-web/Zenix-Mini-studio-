package com.example.engine

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.model.AppThemeMode
import com.example.model.BackupInspection
import com.example.model.ExportFormat
import com.example.model.ProjectEntity
import com.example.model.ProjectTemplate
import com.example.model.ScreenRotation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Manual-only backup, source ZIP export, validation, and restore engine.
 * Never schedules or uploads automatic backups.
 */
class ProjectBackupEngine(private val context: Context) {

    companion object {
        const val META_FILE = "zenix_project_meta.json"
        const val ICON_FILE = "project_icon.png"
        const val WORKSPACE_MANIFEST = "zenix_workspace_backup.json"
    }

    suspend fun exportProjectBackupToUri(
        project: ProjectEntity,
        projectDir: File,
        destinationUri: Uri,
        sourceOnly: Boolean = false
    ): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val zipBytes = createProjectBackupBytes(project, projectDir, sourceOnly)
            context.contentResolver.openOutputStream(destinationUri)?.use { out ->
                out.write(zipBytes)
            } ?: error("Cannot open destination URI")
            zipBytes.size.toLong()
        }
    }

    suspend fun exportAllProjectsBackupToUri(
        projectsWithDirs: List<Pair<ProjectEntity, File>>,
        destinationUri: Uri
    ): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val zipBytes = createWorkspaceBackupBytes(projectsWithDirs)
            context.contentResolver.openOutputStream(destinationUri)?.use { out ->
                out.write(zipBytes)
            } ?: error("Cannot open destination URI")
            zipBytes.size.toLong()
        }
    }

    fun createProjectBackupBytes(
        project: ProjectEntity,
        projectDir: File,
        sourceOnly: Boolean = false
    ): ByteArray {
        val baos = ByteArrayOutputStream()
        val wwwDir = File(projectDir, "www")
        ZipOutputStream(baos).use { zos ->
            if (!sourceOnly) {
                val metaBytes = projectToJson(project).toString(2).toByteArray(StandardCharsets.UTF_8)
                zos.putNextEntry(ZipEntry(META_FILE))
                zos.write(metaBytes)
                zos.closeEntry()

                val customIcon = File(projectDir, ICON_FILE)
                if (customIcon.exists() && customIcon.isFile) {
                    zos.putNextEntry(ZipEntry(ICON_FILE))
                    zos.write(customIcon.readBytes())
                    zos.closeEntry()
                }
            }

            if (wwwDir.exists()) {
                wwwDir.walkTopDown()
                    .filter { it.isFile }
                    .sortedBy { it.relativeTo(wwwDir).path }
                    .forEach { file ->
                        val rel = file.relativeTo(wwwDir).path.replace('\\', '/')
                        val entryName = if (sourceOnly) rel else "www/$rel"
                        zos.putNextEntry(ZipEntry(entryName))
                        zos.write(file.readBytes())
                        zos.closeEntry()
                    }
            }
        }
        return baos.toByteArray()
    }

    fun createWorkspaceBackupBytes(projectsWithDirs: List<Pair<ProjectEntity, File>>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            val manifest = JSONObject().apply {
                put("format", "zenix-workspace-backup-v1")
                put("developerTag", "AJIT // ZENIX")
                put("exportedAt", System.currentTimeMillis())
                put("projectCount", projectsWithDirs.size)
                val ids = JSONArray()
                projectsWithDirs.forEach { (proj, _) -> ids.put(proj.id) }
                put("projectIds", ids)
            }
            zos.putNextEntry(ZipEntry(WORKSPACE_MANIFEST))
            zos.write(manifest.toString(2).toByteArray(StandardCharsets.UTF_8))
            zos.closeEntry()

            for ((proj, projectDir) in projectsWithDirs) {
                val prefix = "projects/${proj.id}/"
                zos.putNextEntry(ZipEntry("$prefix$META_FILE"))
                zos.write(projectToJson(proj).toString(2).toByteArray(StandardCharsets.UTF_8))
                zos.closeEntry()

                val customIcon = File(projectDir, ICON_FILE)
                if (customIcon.exists() && customIcon.isFile) {
                    zos.putNextEntry(ZipEntry("$prefix$ICON_FILE"))
                    zos.write(customIcon.readBytes())
                    zos.closeEntry()
                }

                val wwwDir = File(projectDir, "www")
                if (wwwDir.exists()) {
                    wwwDir.walkTopDown()
                        .filter { it.isFile }
                        .forEach { file ->
                            val rel = file.relativeTo(wwwDir).path.replace('\\', '/')
                            zos.putNextEntry(ZipEntry("${prefix}www/$rel"))
                            zos.write(file.readBytes())
                            zos.closeEntry()
                        }
                }
            }
        }
        return baos.toByteArray()
    }

    suspend fun inspectBackupUri(uri: Uri): Result<BackupInspection> = withContext(Dispatchers.IO) {
        runCatching {
            val archiveName = resolveFileName(uri) ?: "backup.zip"
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error("Unable to open backup file")
            inspectBackupBytes(bytes, archiveName)
        }
    }

    fun inspectBackupBytes(bytes: ByteArray, archiveName: String): BackupInspection {
        var hasMeta = false
        var projectId: String? = null
        var projectName = archiveName.substringBeforeLast('.').ifBlank { "Restored App" }
        var packageName = "com.zenix.restored"
        var fileCount = 0
        var totalBytes = 0L
        var hasHomepageHtml = false
        val warnings = mutableListOf<String>()

        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val name = entry.name.trimStart('/')
                    if (name.contains("..")) {
                        warnings.add("Skipped unsafe path entry: $name")
                    } else {
                        val content = zis.readBytes()
                        if (name == META_FILE || name.endsWith("/$META_FILE")) {
                            hasMeta = true
                            val json = runCatching {
                                JSONObject(String(content, StandardCharsets.UTF_8))
                            }.getOrNull()
                            if (json != null) {
                                projectId = json.optString("id").takeIf { it.isNotBlank() }
                                projectName = json.optString("name", projectName).ifBlank { projectName }
                                packageName = json.optString("packageName", packageName).ifBlank { packageName }
                            } else {
                                warnings.add("Metadata file could not be parsed cleanly.")
                            }
                        } else if (name != WORKSPACE_MANIFEST && name != ICON_FILE && !name.endsWith("/$ICON_FILE")) {
                            fileCount++
                            totalBytes += content.size
                            if (name.endsWith("index.html", true) || name.endsWith(".html", true) || name.endsWith(".htm", true)) {
                                hasHomepageHtml = true
                            }
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        if (fileCount == 0 && !hasMeta) {
            error("Archive contains no project files or Zenix backup metadata")
        }
        if (!hasHomepageHtml) {
            warnings.add("No HTML entry page detected; index.html will be generated if needed.")
        }
        if (!hasMeta) {
            warnings.add("Plain web ZIP (no Zenix project metadata) — will import with default app settings.")
        }

        return BackupInspection(
            archiveName = archiveName,
            hasProjectMeta = hasMeta,
            projectId = projectId,
            projectName = projectName,
            packageName = packageName,
            fileCount = fileCount,
            totalBytes = totalBytes,
            hasHomepageHtml = hasHomepageHtml,
            warnings = warnings
        )
    }

    suspend fun restoreFromBackupUri(
        uri: Uri,
        projectsRoot: File,
        overwriteExistingId: String?,
        existingIds: Set<String>
    ): Result<List<ProjectEntity>> = withContext(Dispatchers.IO) {
        runCatching {
            val archiveName = resolveFileName(uri) ?: "RestoredProject.zip"
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error("Unable to open backup file")
            restoreFromBackupBytes(bytes, archiveName, projectsRoot, overwriteExistingId, existingIds)
        }
    }

    fun restoreFromBackupBytes(
        bytes: ByteArray,
        archiveName: String,
        projectsRoot: File,
        overwriteExistingId: String?,
        existingIds: Set<String>
    ): List<ProjectEntity> {
        val rawEntries = linkedMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val clean = entry.name.trimStart('/').replace('\\', '/')
                    if (!clean.contains("..")) {
                        rawEntries[clean] = zis.readBytes()
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        val isMultiProject = rawEntries.containsKey(WORKSPACE_MANIFEST) ||
            rawEntries.keys.any { it.startsWith("projects/") }

        val restored = mutableListOf<ProjectEntity>()

        if (isMultiProject) {
            val grouped = rawEntries.entries
                .filter { it.key.startsWith("projects/") }
                .groupBy { it.key.removePrefix("projects/").substringBefore('/') }

            for ((srcId, groupEntries) in grouped) {
                val stripPrefix = "projects/$srcId/"
                val localMap = groupEntries.associate { (k, v) -> k.removePrefix(stripPrefix) to v }
                val targetId = if (overwriteExistingId != null && existingIds.contains(srcId)) {
                    srcId
                } else if (existingIds.contains(srcId)) {
                    UUID.randomUUID().toString()
                } else {
                    srcId
                }
                restored.add(restoreSingleGroup(localMap, archiveName, projectsRoot, targetId))
            }
        } else {
            val metaBytes = rawEntries[META_FILE]
            val metaJson = metaBytes?.let {
                runCatching { JSONObject(String(it, StandardCharsets.UTF_8)) }.getOrNull()
            }
            val metaId = metaJson?.optString("id")?.takeIf { it.isNotBlank() }
            val targetId = when {
                !overwriteExistingId.isNullOrBlank() -> overwriteExistingId
                metaId != null && !existingIds.contains(metaId) -> metaId
                else -> UUID.randomUUID().toString()
            }
            restored.add(restoreSingleGroup(rawEntries, archiveName, projectsRoot, targetId))
        }

        return restored
    }

    private fun restoreSingleGroup(
        entries: Map<String, ByteArray>,
        archiveName: String,
        projectsRoot: File,
        targetId: String
    ): ProjectEntity {
        val projectDir = File(projectsRoot, targetId)
        val wwwDir = File(projectDir, "www").apply {
            if (exists()) deleteRecursively()
            mkdirs()
        }
        val wwwCanonical = wwwDir.canonicalFile

        val metaJson = entries[META_FILE]?.let {
            runCatching { JSONObject(String(it, StandardCharsets.UTF_8)) }.getOrNull()
        }

        entries[ICON_FILE]?.let { iconBytes ->
            File(projectDir, ICON_FILE).writeBytes(iconBytes)
        }

        val hasWwwPrefix = entries.keys.any { it.startsWith("www/") }
        for ((name, data) in entries) {
            if (name == META_FILE || name == ICON_FILE || name == WORKSPACE_MANIFEST) continue
            val relPath = if (hasWwwPrefix) {
                if (!name.startsWith("www/")) continue
                name.removePrefix("www/")
            } else {
                name
            }
            if (relPath.isBlank() || relPath.contains("..")) continue
            val dest = File(wwwDir, relPath).canonicalFile
            if (dest.path.startsWith(wwwCanonical.path + File.separator)) {
                dest.parentFile?.mkdirs()
                dest.writeBytes(data)
            }
        }

        val fallbackName = archiveName.substringBeforeLast('.')
            .replace(Regex("[_-]+"), " ")
            .trim()
            .ifBlank { "Restored App" }

        val parsed = if (metaJson != null) {
            jsonToProject(metaJson, targetId, fallbackName)
        } else {
            val slug = fallbackName.lowercase().replace(Regex("[^a-z0-9]"), "").ifEmpty { "webapp" }
            val firstHtml = wwwDir.walkTopDown()
                .filter { it.isFile && (it.extension.equals("html", true) || it.extension.equals("htm", true)) }
                .firstOrNull()?.relativeTo(wwwDir)?.path?.replace('\\', '/') ?: "index.html"
            ProjectEntity(
                id = targetId,
                name = fallbackName,
                packageName = "com.zenix.$slug",
                homepage = firstHtml,
                lastBackupAt = System.currentTimeMillis()
            )
        }

        return parsed.copy(
            id = targetId,
            updatedAt = System.currentTimeMillis(),
            lastBackupAt = System.currentTimeMillis()
        )
    }

    fun projectToJson(p: ProjectEntity): JSONObject = JSONObject().apply {
        put("format", "zenix-project-v2")
        put("developerTag", "AJIT // ZENIX")
        put("id", p.id)
        put("name", p.name)
        put("packageName", p.packageName)
        put("versionName", p.versionName)
        put("versionCode", p.versionCode)
        put("titleBarColorHex", p.titleBarColorHex)
        put("screenRotation", p.screenRotation)
        put("homepage", p.homepage)
        put("sourceUrl", p.sourceUrl)
        put("offlineSnapshot", p.offlineSnapshot)
        put("iconColorHex", p.iconColorHex)
        put("exportFormat", p.exportFormat)
        put("fullscreenMode", p.fullscreenMode)
        put("hideTitleBar", p.hideTitleBar)
        put("allowLongPress", p.allowLongPress)
        put("showLoadingUi", p.showLoadingUi)
        put("allowZoom", p.allowZoom)
        put("pcMode", p.pcMode)
        put("mediaAutoplay", p.mediaAutoplay)
        put("swipeToRefresh", p.swipeToRefresh)
        put("externalLinksInBrowser", p.externalLinksInBrowser)
        put("enableJavaScript", p.enableJavaScript)
        put("templateType", p.templateType)
        put("splashEnabled", p.splashEnabled)
        put("splashColorHex", p.splashColorHex)
        put("splashDurationMs", p.splashDurationMs)
        put("appThemeMode", p.appThemeMode)
        put("permissionsCsv", p.permissionsCsv)
        put("iconConfigJson", p.iconConfigJson)
        put("createdAt", p.createdAt)
    }

    private fun jsonToProject(json: JSONObject, assignedId: String, fallbackName: String): ProjectEntity {
        val rot = json.optString("screenRotation", ScreenRotation.AUTO_ROTATE.name)
        val exp = json.optString("exportFormat", ExportFormat.APK_AND_AAB.name)
        val tmpl = json.optString("templateType", ProjectTemplate.BASE_TEMPLATE.name)
        val theme = json.optString("appThemeMode", AppThemeMode.SYSTEM.name)

        return ProjectEntity(
            id = assignedId,
            name = json.optString("name", fallbackName).ifBlank { fallbackName },
            packageName = json.optString("packageName", "com.zenix.webapp").ifBlank { "com.zenix.webapp" },
            versionName = json.optString("versionName", "1.0.0"),
            versionCode = json.optInt("versionCode", 1).coerceAtLeast(1),
            titleBarColorHex = json.optString("titleBarColorHex", "#3F51B5"),
            screenRotation = runCatching { ScreenRotation.valueOf(rot).name }.getOrDefault(ScreenRotation.AUTO_ROTATE.name),
            homepage = json.optString("homepage", "index.html"),
            sourceUrl = json.optString("sourceUrl", ""),
            offlineSnapshot = json.optBoolean("offlineSnapshot", false),
            iconColorHex = json.optString("iconColorHex", "#1A6DFF"),
            exportFormat = runCatching { ExportFormat.valueOf(exp).name }.getOrDefault(ExportFormat.APK_AND_AAB.name),
            fullscreenMode = json.optBoolean("fullscreenMode", false),
            hideTitleBar = json.optBoolean("hideTitleBar", false),
            allowLongPress = json.optBoolean("allowLongPress", true),
            showLoadingUi = json.optBoolean("showLoadingUi", true),
            allowZoom = json.optBoolean("allowZoom", true),
            pcMode = json.optBoolean("pcMode", false),
            mediaAutoplay = json.optBoolean("mediaAutoplay", false),
            swipeToRefresh = json.optBoolean("swipeToRefresh", true),
            externalLinksInBrowser = json.optBoolean("externalLinksInBrowser", true),
            enableJavaScript = json.optBoolean("enableJavaScript", true),
            templateType = runCatching { ProjectTemplate.valueOf(tmpl).name }.getOrDefault(ProjectTemplate.BASE_TEMPLATE.name),
            splashEnabled = json.optBoolean("splashEnabled", true),
            splashColorHex = json.optString("splashColorHex", "#090F1D"),
            splashDurationMs = json.optInt("splashDurationMs", 1200).coerceIn(300, 4000),
            appThemeMode = runCatching { AppThemeMode.valueOf(theme).name }.getOrDefault(AppThemeMode.SYSTEM.name),
            permissionsCsv = json.optString("permissionsCsv", "android.permission.INTERNET,android.permission.ACCESS_NETWORK_STATE"),
            createdAt = json.optLong("createdAt", System.currentTimeMillis()),
            updatedAt = System.currentTimeMillis(),
            lastBackupAt = System.currentTimeMillis(),
            iconConfigJson = json.optString("iconConfigJson", "")
        )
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
}

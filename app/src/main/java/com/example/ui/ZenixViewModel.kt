package com.example.ui

import android.app.Application
import android.net.Uri
import android.webkit.WebStorage
import android.webkit.WebView
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.ZenixAiService
import com.example.data.AppSettings
import com.example.data.ProjectSearchHit
import com.example.data.ZenixRepository
import com.example.engine.BuildValidationIssue
import com.example.engine.ProjectAnalyzer
import com.example.model.BackupInspection
import com.example.model.BuildEntity
import com.example.model.BuildProgressState
import com.example.model.ExportFormat
import com.example.model.InspectedPackage
import com.example.model.ProjectAuditReport
import com.example.model.ProjectEntity
import com.example.model.ProjectFileItem
import com.example.model.ProjectTemplate
import com.example.model.UrlCheckResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ZenixViewModel(application: Application) : AndroidViewModel(application) {
    val repository = ZenixRepository(application)
    val aiService = ZenixAiService()

    val projects: StateFlow<List<ProjectEntity>> = repository.allProjects
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val builds: StateFlow<List<BuildEntity>> = repository.allBuilds
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val settings: StateFlow<AppSettings> = repository.appSettings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    val signingSha256: StateFlow<String> = repository.signingSha256

    private val _urlInput = MutableStateFlow("https://example.com")
    val urlInput: StateFlow<String> = _urlInput.asStateFlow()

    private val _offlineSnapshot = MutableStateFlow(false)
    val offlineSnapshot: StateFlow<Boolean> = _offlineSnapshot.asStateFlow()

    private val _isCheckingUrl = MutableStateFlow(false)
    val isCheckingUrl: StateFlow<Boolean> = _isCheckingUrl.asStateFlow()

    private val _urlCheckResult = MutableStateFlow<UrlCheckResult?>(null)
    val urlCheckResult: StateFlow<UrlCheckResult?> = _urlCheckResult.asStateFlow()

    private val _buildProgress = MutableStateFlow(BuildProgressState())
    val buildProgress: StateFlow<BuildProgressState> = _buildProgress.asStateFlow()

    private val _inspectedPackage = MutableStateFlow<InspectedPackage?>(null)
    val inspectedPackage: StateFlow<InspectedPackage?> = _inspectedPackage.asStateFlow()

    private val _isInspecting = MutableStateFlow(false)
    val isInspecting: StateFlow<Boolean> = _isInspecting.asStateFlow()

    private val _projectFiles = MutableStateFlow<List<ProjectFileItem>>(emptyList())
    val projectFiles: StateFlow<List<ProjectFileItem>> = _projectFiles.asStateFlow()

    private val _auditReport = MutableStateFlow<ProjectAuditReport?>(null)
    val auditReport: StateFlow<ProjectAuditReport?> = _auditReport.asStateFlow()

    private val _backupInspection = MutableStateFlow<BackupInspection?>(null)
    val backupInspection: StateFlow<BackupInspection?> = _backupInspection.asStateFlow()

    private val _pendingBackupUri = MutableStateFlow<Uri?>(null)
    val pendingBackupUri: StateFlow<Uri?> = _pendingBackupUri.asStateFlow()

    private val _customIconVersion = MutableStateFlow(0)
    val customIconVersion: StateFlow<Int> = _customIconVersion.asStateFlow()

    private val _toastEvents = MutableSharedFlow<String>()
    val toastEvents: SharedFlow<String> = _toastEvents.asSharedFlow()

    fun emitToast(message: String) {
        viewModelScope.launch {
            _toastEvents.emit(message)
        }
    }

    fun updateUrlInput(value: String) {
        _urlInput.value = value
        _urlCheckResult.value = null
    }

    fun setOfflineSnapshot(enabled: Boolean) {
        _offlineSnapshot.value = enabled
    }

    fun checkUrl() {
        viewModelScope.launch {
            _isCheckingUrl.value = true
            val result = repository.checkWebsiteUrl(_urlInput.value)
            _urlCheckResult.value = result
            _isCheckingUrl.value = false
        }
    }

    fun createProject(
        name: String,
        template: ProjectTemplate,
        iconColorHex: String,
        importedUris: List<Uri>,
        pastedHtmlCode: String? = null,
        iconConfigJson: String = "",
        customIconUri: Uri? = null,
        onCreated: (String) -> Unit
    ) {
        viewModelScope.launch {
            val created = repository.createProject(
                name = name,
                template = template,
                iconColorHex = iconColorHex,
                importedUris = importedUris,
                pastedHtmlCode = pastedHtmlCode,
                defaultExportFormat = settings.value.defaultExportFormat,
                iconConfigJson = iconConfigJson,
                customIconUri = customIconUri
            )
            _toastEvents.emit("Project '${created.name}' created")
            onCreated(created.id)
        }
    }

    fun buildWebsiteUrlDirect(onNavigateToBuilds: () -> Unit) {
        viewModelScope.launch {
            _buildProgress.value = BuildProgressState(
                isBuilding = true,
                currentStep = "Initializing URL project...",
                progress = 0.05f,
                logs = listOf("[init] Preparing website project for ${_urlInput.value}...")
            )
            val createdResult = repository.createOrUpdateUrlProject(
                rawUrl = _urlInput.value,
                offlineSnapshot = _offlineSnapshot.value,
                defaultExportFormat = settings.value.defaultExportFormat
            )
            createdResult.onSuccess { project ->
                runBuildForProject(project, onNavigateToBuilds)
            }.onFailure { err ->
                _buildProgress.value = BuildProgressState(
                    isBuilding = false,
                    error = err.localizedMessage ?: "Invalid URL"
                )
                _toastEvents.emit(err.localizedMessage ?: "Failed to build URL")
            }
        }
    }

    fun openUrlInPublish(onNavigateToPublish: (String) -> Unit) {
        viewModelScope.launch {
            val created = repository.createOrUpdateUrlProject(
                rawUrl = _urlInput.value,
                offlineSnapshot = false,
                defaultExportFormat = settings.value.defaultExportFormat
            )
            created.onSuccess { project ->
                onNavigateToPublish(project.id)
            }.onFailure { err ->
                _toastEvents.emit(err.localizedMessage ?: "Invalid URL")
            }
        }
    }

    fun updateProject(project: ProjectEntity) {
        viewModelScope.launch {
            repository.updateProject(project)
        }
    }

    fun deleteProject(projectId: String) {
        viewModelScope.launch {
            repository.deleteProject(projectId)
            _toastEvents.emit("Project deleted")
        }
    }

    fun refreshProjectFiles(project: ProjectEntity) {
        viewModelScope.launch {
            _projectFiles.value = repository.listProjectFiles(project, includeDirectories = true)
        }
    }

    fun importFiles(project: ProjectEntity, uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val count = repository.importFilesToProject(project.id, uris)
            _projectFiles.value = repository.listProjectFiles(project, includeDirectories = true)
            _toastEvents.emit("Imported $count file(s)")
        }
    }

    fun createNewFile(
        project: ProjectEntity,
        fileName: String,
        initialContent: String,
        autoLinkToHomepage: Boolean = true
    ) {
        viewModelScope.launch {
            repository.writeProjectFileText(
                projectId = project.id,
                relativePath = fileName,
                content = initialContent,
                autoLinkToHomepage = autoLinkToHomepage
            )
            _projectFiles.value = repository.listProjectFiles(project, includeDirectories = true)
            _toastEvents.emit("Created $fileName")
        }
    }

    fun createFolder(project: ProjectEntity, folderPath: String) {
        viewModelScope.launch {
            val ok = repository.createFolder(project.id, folderPath)
            _projectFiles.value = repository.listProjectFiles(project, includeDirectories = true)
            _toastEvents.emit(if (ok) "Created folder $folderPath" else "Could not create folder")
        }
    }

    fun renameFile(project: ProjectEntity, oldPath: String, newPath: String) {
        viewModelScope.launch {
            val ok = repository.renameFileOrFolder(project.id, oldPath, newPath)
            val refreshed = repository.getProject(project.id) ?: project
            _projectFiles.value = repository.listProjectFiles(refreshed, includeDirectories = true)
            _toastEvents.emit(if (ok) "Renamed to $newPath" else "Rename failed (target may exist)")
        }
    }

    fun duplicateFile(project: ProjectEntity, relativePath: String) {
        viewModelScope.launch {
            val copyPath = repository.duplicateProjectFile(project.id, relativePath)
            _projectFiles.value = repository.listProjectFiles(project, includeDirectories = true)
            _toastEvents.emit(if (copyPath != null) "Duplicated -> $copyPath" else "Duplicate failed")
        }
    }

    suspend fun searchProject(projectId: String, query: String): List<ProjectSearchHit> {
        return repository.searchInProject(projectId, query)
    }

    fun deleteProjectFile(project: ProjectEntity, relativePath: String) {
        viewModelScope.launch {
            repository.deleteProjectFile(project.id, relativePath)
            _projectFiles.value = repository.listProjectFiles(project, includeDirectories = true)
            _toastEvents.emit("Removed $relativePath")
        }
    }

    fun getCustomIconFile(projectId: String): File? {
        val f = repository.getCustomIconFile(projectId)
        return if (f.exists()) f else null
    }

    fun saveCustomIcon(projectId: String, uri: Uri) {
        viewModelScope.launch {
            val ok = repository.saveCustomProjectIcon(projectId, uri)
            if (ok) {
                _customIconVersion.value += 1
                _toastEvents.emit("Custom launcher icon saved")
            } else {
                _toastEvents.emit("Failed to read selected icon image")
            }
        }
    }

    fun clearCustomIcon(projectId: String) {
        viewModelScope.launch {
            repository.clearCustomProjectIcon(projectId)
            _customIconVersion.value += 1
            _toastEvents.emit("Reverted to Zenix adaptive vector icon")
        }
    }

    fun validateProjectForBuild(project: ProjectEntity): List<BuildValidationIssue> {
        return repository.validateProjectBeforeBuild(project)
    }

    fun runProjectAudit(project: ProjectEntity) {
        viewModelScope.launch {
            val report = withContext(Dispatchers.IO) {
                ProjectAnalyzer.analyzeProject(project, repository.getProjectWwwDir(project.id))
            }
            _auditReport.value = report
        }
    }

    fun buildProject(project: ProjectEntity, onCompleteNavigate: () -> Unit) {
        viewModelScope.launch {
            repository.updateProject(project)
            runBuildForProject(project, onCompleteNavigate)
        }
    }

    fun retryBuild(build: BuildEntity, onCompleteNavigate: () -> Unit) {
        viewModelScope.launch {
            val project = repository.getProject(build.projectId)
            if (project == null) {
                _toastEvents.emit("Original project no longer exists")
                return@launch
            }
            runBuildForProject(project, onCompleteNavigate)
        }
    }

    private suspend fun runBuildForProject(project: ProjectEntity, onComplete: () -> Unit) {
        val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)
        val logHistory = mutableListOf("[${timeFmt.format(Date())}] Starting Zenix Build Engine...")
        _buildProgress.value = BuildProgressState(
            isBuilding = true,
            currentStep = "Starting Zenix Build Engine...",
            progress = 0.05f,
            logs = logHistory.toList()
        )
        val res = repository.buildProject(project) { step, pct ->
            logHistory.add("[${timeFmt.format(Date())}] $step")
            _buildProgress.value = BuildProgressState(
                isBuilding = true,
                currentStep = step,
                progress = pct,
                logs = logHistory.toList()
            )
        }
        res.onSuccess { build ->
            logHistory.add("[${timeFmt.format(Date())}] Build completed successfully.")
            _buildProgress.value = BuildProgressState(
                isBuilding = false,
                currentStep = "Done",
                progress = 1f,
                logs = logHistory.toList(),
                completedBuildId = build.id
            )
            _toastEvents.emit("${build.appName} built successfully")
            onComplete()
        }.onFailure { err ->
            val errMsg = err.localizedMessage ?: "Build failed"
            logHistory.add("[${timeFmt.format(Date())}] ERROR: $errMsg")
            _buildProgress.value = BuildProgressState(
                isBuilding = false,
                currentStep = "Failed",
                logs = logHistory.toList(),
                error = errMsg
            )
            _toastEvents.emit("Build error: $errMsg")
        }
    }

    fun dismissBuildResult() {
        _buildProgress.value = BuildProgressState()
    }

    fun deleteBuild(build: BuildEntity) {
        viewModelScope.launch {
            repository.deleteBuild(build)
            _toastEvents.emit("Build deleted")
        }
    }

    fun exportBuildFile(sourcePath: String, destinationUri: Uri, label: String) {
        viewModelScope.launch {
            repository.exportArtifactToUri(sourcePath, destinationUri)
                .onSuccess { bytes ->
                    _toastEvents.emit("Saved $label (${formatFileSize(bytes)})")
                }
                .onFailure { err ->
                    _toastEvents.emit("Export failed: ${err.localizedMessage}")
                }
        }
    }

    fun exportProjectBackup(project: ProjectEntity, destinationUri: Uri, sourceOnly: Boolean) {
        viewModelScope.launch {
            repository.exportProjectBackup(project, destinationUri, sourceOnly)
                .onSuccess { bytes ->
                    val kind = if (sourceOnly) "source ZIP" else "full backup ZIP"
                    _toastEvents.emit("Saved $kind (${formatFileSize(bytes)})")
                }
                .onFailure { err ->
                    _toastEvents.emit("Backup export failed: ${err.localizedMessage}")
                }
        }
    }

    fun exportAllBackups(destinationUri: Uri) {
        viewModelScope.launch {
            repository.exportAllProjectsBackup(destinationUri)
                .onSuccess { bytes ->
                    _toastEvents.emit("Manual workspace backup saved (${formatFileSize(bytes)})")
                }
                .onFailure { err ->
                    _toastEvents.emit("Workspace backup failed: ${err.localizedMessage}")
                }
        }
    }

    fun inspectBackup(uri: Uri) {
        viewModelScope.launch {
            repository.inspectBackupArchive(uri)
                .onSuccess { info ->
                    _pendingBackupUri.value = uri
                    _backupInspection.value = info
                }
                .onFailure { err ->
                    _toastEvents.emit("Invalid backup ZIP: ${err.localizedMessage}")
                }
        }
    }

    fun confirmRestoreBackup(overwriteExistingId: String?, onRestored: (String?) -> Unit = {}) {
        val uri = _pendingBackupUri.value ?: return
        viewModelScope.launch {
            _backupInspection.value = null
            _pendingBackupUri.value = null
            repository.restoreBackupArchive(uri, overwriteExistingId)
                .onSuccess { restoredList ->
                    _toastEvents.emit("Restored ${restoredList.size} project(s) from backup")
                    onRestored(restoredList.firstOrNull()?.id)
                }
                .onFailure { err ->
                    _toastEvents.emit("Restore failed: ${err.localizedMessage}")
                }
        }
    }

    fun dismissBackupDialog() {
        _backupInspection.value = null
        _pendingBackupUri.value = null
    }

    fun inspectBuildFile(path: String, onReady: () -> Unit = {}) {
        viewModelScope.launch {
            _isInspecting.value = true
            repository.inspectBuildFile(path)
                .onSuccess {
                    _inspectedPackage.value = it
                    onReady()
                }
                .onFailure { err ->
                    _toastEvents.emit("Inspect failed: ${err.localizedMessage}")
                }
            _isInspecting.value = false
        }
    }

    fun inspectPickedUri(uri: Uri) {
        viewModelScope.launch {
            _isInspecting.value = true
            repository.inspectUri(uri)
                .onSuccess { _inspectedPackage.value = it }
                .onFailure { err ->
                    _toastEvents.emit("Unable to inspect file: ${err.localizedMessage}")
                }
            _isInspecting.value = false
        }
    }

    fun rotateSigningKey() {
        viewModelScope.launch {
            repository.rotateSigningKey()
            _toastEvents.emit("New RSA-2048 signing key generated")
        }
    }

    fun setDarkMode(enabled: Boolean) {
        viewModelScope.launch { repository.setDarkMode(enabled) }
    }

    fun setDefaultExportFormat(format: ExportFormat) {
        viewModelScope.launch { repository.setDefaultExportFormat(format) }
    }

    fun setEditorAutoSave(enabled: Boolean) {
        viewModelScope.launch { repository.setEditorAutoSave(enabled) }
    }

    fun setEditorFontSize(sizeSp: Int) {
        viewModelScope.launch { repository.setEditorFontSize(sizeSp) }
    }

    fun setEditorWordWrap(enabled: Boolean) {
        viewModelScope.launch { repository.setEditorWordWrap(enabled) }
    }

    fun clearCache() {
        viewModelScope.launch {
            runCatching {
                WebView(getApplication()).clearCache(true)
                WebStorage.getInstance().deleteAllData()
            }
            val bytes = repository.clearAppCache()
            _toastEvents.emit("Cache cleared (${formatFileSize(bytes)} freed)")
        }
    }
}

fun formatFileSize(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.2f MB", mb)
}

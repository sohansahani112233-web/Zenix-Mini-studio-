package com.example.cloud

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.ZenixRepository
import com.example.model.ProjectEntity
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class CloudBackupViewModel(
    private val uid: String,
    private val cloudRepo: CloudBackupRepository,
    private val localRepo: ZenixRepository
) : ViewModel() {

    val backupsState: StateFlow<CloudUiState<List<CloudProjectBackup>>> =
        cloudRepo.observeCloudBackups(uid)
            .map<List<CloudProjectBackup>, CloudUiState<List<CloudProjectBackup>>> { list ->
                CloudUiState.Success(list)
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                emit(CloudUiState.Error(rootError.message ?: "Failed to load Google Cloud backups"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = CloudUiState.Loading
            )

    private val _busyMessage = MutableStateFlow<String?>(null)
    val busyMessage: StateFlow<String?> = _busyMessage.asStateFlow()

    fun syncUserProfile(user: FirebaseUser) {
        viewModelScope.launch {
            cloudRepo.upsertUserProfile(user)
        }
    }

    fun backupSingleProject(
        project: ProjectEntity,
        onResult: (String) -> Unit
    ) {
        viewModelScope.launch {
            _busyMessage.value = "Backing up ${project.name}..."
            val res = cloudRepo.backupProjectToCloud(project, localRepo.getProjectWwwDir(project.id))
            _busyMessage.value = null
            res.onSuccess { info ->
                val skipNote = if (info.skippedBinaryFiles > 0) {
                    " (${info.skippedBinaryFiles} large/binary skipped)"
                } else ""
                onResult("Backed up '${project.name}' (${info.uploadedFiles} code files)$skipNote")
            }.onFailure { err ->
                onResult("Google backup failed: ${err.localizedMessage ?: "Unknown error"}")
            }
        }
    }

    fun backupAllProjects(
        projects: List<ProjectEntity>,
        onResult: (String) -> Unit
    ) {
        if (projects.isEmpty()) {
            onResult("No local projects to back up.")
            return
        }
        viewModelScope.launch {
            var successCount = 0
            var totalFiles = 0
            var lastError: String? = null
            for ((idx, proj) in projects.withIndex()) {
                _busyMessage.value = "Backing up ${idx + 1}/${projects.size}: ${proj.name}..."
                val res = cloudRepo.backupProjectToCloud(proj, localRepo.getProjectWwwDir(proj.id))
                res.onSuccess { info ->
                    successCount++
                    totalFiles += info.uploadedFiles
                }.onFailure { err ->
                    lastError = err.localizedMessage
                }
            }
            _busyMessage.value = null
            if (successCount == projects.size) {
                onResult("Backed up $successCount project(s) ($totalFiles code files) to Google Cloud")
            } else {
                onResult("Backed up $successCount/${projects.size}. Error: ${lastError ?: "Partial failure"}")
            }
        }
    }

    fun restoreBackup(
        backup: CloudProjectBackup,
        onResult: (String, ProjectEntity?) -> Unit
    ) {
        viewModelScope.launch {
            _busyMessage.value = "Restoring ${backup.name} from Google Cloud..."
            val res = cloudRepo.restoreBackupFromCloud(backup, localRepo)
            _busyMessage.value = null
            res.onSuccess { proj ->
                onResult("Restored '${proj.name}' (${backup.fileCount} files) from Google Cloud", proj)
            }.onFailure { err ->
                onResult("Restore failed: ${err.localizedMessage ?: "Unknown error"}", null)
            }
        }
    }

    fun deleteBackup(
        backup: CloudProjectBackup,
        onResult: (String) -> Unit
    ) {
        viewModelScope.launch {
            _busyMessage.value = "Deleting cloud backup ${backup.name}..."
            val res = cloudRepo.deleteCloudBackup(backup.id)
            _busyMessage.value = null
            res.onSuccess {
                onResult("Deleted cloud backup '${backup.name}'")
            }.onFailure { err ->
                onResult("Delete failed: ${err.localizedMessage ?: "Unknown error"}")
            }
        }
    }

    companion object {
        fun provideFactory(
            context: Context,
            uid: String,
            localRepo: ZenixRepository
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                CloudBackupViewModel(
                    uid = uid,
                    cloudRepo = CloudBackupRepository(context.applicationContext),
                    localRepo = localRepo
                )
            }
        }
    }
}

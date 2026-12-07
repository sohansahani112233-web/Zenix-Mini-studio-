package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.cloud.CloudBackupViewModel
import com.example.cloud.CloudProjectBackup
import com.example.cloud.CloudUiState
import com.example.cloud.GoogleAuthManager
import com.example.data.ZenixRepository
import com.example.iconstudio.IconConfigPreviewImage
import com.example.iconstudio.IconStudioConfig
import com.example.model.ProjectEntity
import com.example.ui.formatFileSize
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ZenixCrimson
import com.example.ui.theme.ZenixEmerald
import com.google.firebase.auth.FirebaseUser
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ContinueWithGoogleButton(
    onSignedIn: (FirebaseUser) -> Unit,
    onError: (String) -> Unit,
    label: String = "Continue with Google",
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    var isLoading by remember { mutableStateOf(false) }

    Button(
        onClick = {
            isLoading = true
            GoogleAuthManager.onGoogleSignInClicked(
                context = context,
                credentialManager = credentialManager,
                scope = scope,
                onAuthSuccess = { user ->
                    isLoading = false
                    onSignedIn(user)
                },
                onAuthError = { msg ->
                    isLoading = false
                    onError(msg)
                },
                onAuthCancelled = {
                    isLoading = false
                }
            )
        },
        enabled = !isLoading,
        shape = RoundedCornerShape(999.dp),
        modifier = modifier
            .height(48.dp)
            .testTag("continue_with_google_button")
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                color = MaterialTheme.colorScheme.onPrimary,
                strokeWidth = 2.dp
            )
            Spacer(Modifier.width(8.dp))
            Text("Connecting...")
        } else {
            Icon(
                imageVector = Icons.Default.AccountCircle,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(label, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
fun GoogleCloudAccountCard(
    currentUser: FirebaseUser?,
    projectCount: Int,
    onSignedIn: (FirebaseUser) -> Unit,
    onOpenBackupManager: () -> Unit,
    onError: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (currentUser != null) {
            ZenixEmerald.copy(alpha = 0.09f)
        } else {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
        },
        border = BorderStroke(
            1.dp,
            if (currentUser != null) ZenixEmerald.copy(alpha = 0.35f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("google_account_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (currentUser == null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.CloudUpload,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Google Cloud Backup (Optional)",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "Sign in with Google anytime to manually back up & restore HTML/CSS/JS projects and icons.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                ContinueWithGoogleButton(
                    onSignedIn = onSignedIn,
                    onError = onError,
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CloudDone,
                        contentDescription = null,
                        tint = ZenixEmerald,
                        modifier = Modifier.size(28.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = currentUser.displayName?.takeIf { it.isNotBlank() } ?: "Google Account",
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = currentUser.email ?: currentUser.uid,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = onOpenBackupManager,
                        shape = RoundedCornerShape(999.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("open_google_backup_manager_button")
                    ) {
                        Icon(Icons.Default.Backup, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Backup ($projectCount)", fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun GoogleCloudBackupDialog(
    currentUser: FirebaseUser?,
    projects: List<ProjectEntity>,
    localRepo: ZenixRepository,
    onSignedIn: (FirebaseUser) -> Unit,
    onSignedOut: () -> Unit,
    onProjectRestored: (ProjectEntity) -> Unit,
    onToast: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Scaffold(
            topBar = {
                Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 3.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = "Close Google Cloud Backup")
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Google Cloud Backup", style = MaterialTheme.typography.titleLarge)
                            Text(
                                text = "Manual Cloud Backup & Restore • AJIT // ZENIX",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (currentUser != null) {
                            TextButton(
                                onClick = {
                                    GoogleAuthManager.signOut(credentialManager, scope) {
                                        onSignedOut()
                                        onToast("Signed out of Google")
                                    }
                                },
                                modifier = Modifier.testTag("google_sign_out_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Sign Out")
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.TopCenter
            ) {
                if (currentUser == null) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 520.dp)
                            .fillMaxWidth()
                            .padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(72.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.CloudUpload,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(36.dp)
                                )
                            }
                        }
                        Text(
                            text = "Sign in with Google for Cloud Backups",
                            style = MaterialTheme.typography.headlineSmall
                        )
                        Text(
                            text = "Back up all your HTML, CSS, JS source files, project settings, and Zenix Icon Studio configs privately to your Google account. Backups only run manually when you tap Back Up.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        ContinueWithGoogleButton(
                            onSignedIn = { user ->
                                onSignedIn(user)
                                onToast("Signed in as ${user.email ?: user.displayName ?: "Google user"}")
                            },
                            onError = onToast,
                            modifier = Modifier.fillMaxWidth()
                        )
                        TextButton(onClick = onDismiss) {
                            Text("Continue Offline (Local Workspace)")
                        }
                    }
                } else {
                    val uid = currentUser.uid
                    key(uid) {
                        val cloudVm: CloudBackupViewModel = viewModel(
                            key = uid,
                            factory = CloudBackupViewModel.provideFactory(context, uid, localRepo)
                        )
                        LaunchedEffect(uid) {
                            cloudVm.syncUserProfile(currentUser)
                        }

                        val backupsState by cloudVm.backupsState.collectAsStateWithLifecycle()
                        val busyMsg by cloudVm.busyMessage.collectAsStateWithLifecycle()

                        AuthenticatedBackupContent(
                            user = currentUser,
                            projects = projects,
                            backupsState = backupsState,
                            busyMsg = busyMsg,
                            onBackupAll = {
                                cloudVm.backupAllProjects(projects) { msg -> onToast(msg) }
                            },
                            onBackupProject = { project ->
                                cloudVm.backupSingleProject(project) { msg -> onToast(msg) }
                            },
                            onRestoreBackup = { backup ->
                                cloudVm.restoreBackup(backup) { msg, restored ->
                                    onToast(msg)
                                    if (restored != null) onProjectRestored(restored)
                                }
                            },
                            onDeleteBackup = { backup ->
                                cloudVm.deleteBackup(backup) { msg -> onToast(msg) }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AuthenticatedBackupContent(
    user: FirebaseUser,
    projects: List<ProjectEntity>,
    backupsState: CloudUiState<List<CloudProjectBackup>>,
    busyMsg: String?,
    onBackupAll: () -> Unit,
    onBackupProject: (ProjectEntity) -> Unit,
    onRestoreBackup: (CloudProjectBackup) -> Unit,
    onDeleteBackup: (CloudProjectBackup) -> Unit
) {
    val backedUpIds = remember(backupsState) {
        (backupsState as? CloudUiState.Success)?.data
            ?.map { it.projectId.ifBlank { it.id } }
            ?.toSet()
            .orEmpty()
    }
    val localIds = remember(projects) { projects.map { it.id }.toSet() }

    LazyColumn(
        modifier = Modifier
            .widthIn(max = 680.dp)
            .fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = ZenixEmerald.copy(alpha = 0.1f),
                border = BorderStroke(1.dp, ZenixEmerald.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = ZenixEmerald)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = user.displayName?.takeIf { it.isNotBlank() } ?: "Google Account",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = user.email ?: user.uid,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Button(
                        onClick = onBackupAll,
                        enabled = busyMsg == null && projects.isNotEmpty(),
                        shape = RoundedCornerShape(999.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier.testTag("google_backup_all_button")
                    ) {
                        Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Back Up All", fontSize = 12.sp)
                    }
                }
            }
        }

        if (busyMsg != null) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(busyMsg, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        }

        // Section 1: Local Projects -> Manual Upload to Google Cloud
        item {
            Text(
                text = "Local Projects (${projects.size}) — Tap to Back Up",
                style = MaterialTheme.typography.titleMedium
            )
        }
        if (projects.isEmpty()) {
            item {
                Text(
                    text = "No local projects on this device yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(projects, key = { "local_${it.id}" }) { proj ->
                val isBackedUp = proj.id in backedUpIds
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        IconConfigPreviewImage(
                            config = IconStudioConfig.fromJsonOrDefault(proj.iconConfigJson, proj.iconColorHex),
                            size = 38.dp
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(proj.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = "${proj.packageName} • v${proj.versionName}" + if (isBackedUp) " • Synced" else "",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.sp,
                                color = if (isBackedUp) ZenixEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = { onBackupProject(proj) },
                            enabled = busyMsg == null,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("google_backup_proj_${proj.id}")
                        ) {
                            Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (isBackedUp) "Update" else "Back Up", fontSize = 11.sp)
                        }
                    }
                }
            }
        }

        item { HorizontalDivider() }

        // Section 2: Saved Google Cloud Backups -> Manual Restore / Delete
        item {
            Text(
                text = "Saved in Your Google Cloud",
                style = MaterialTheme.typography.titleMedium
            )
        }

        when (backupsState) {
            CloudUiState.Idle, CloudUiState.Loading -> {
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text("Loading cloud backups...", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            is CloudUiState.Error -> {
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = ZenixCrimson.copy(alpha = 0.12f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = ZenixCrimson)
                            Text(backupsState.message, style = MaterialTheme.typography.bodySmall, color = ZenixCrimson)
                        }
                    }
                }
            }

            is CloudUiState.Success -> {
                val cloudList = backupsState.data
                if (cloudList.isEmpty()) {
                    item {
                        Text(
                            text = "No cloud backups saved yet. Use Back Up above to upload a project to your Google account.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    items(cloudList, key = { "cloud_${it.id}" }) { backup ->
                        val dateLabel = remember(backup.updatedAt) {
                            backup.updatedAt?.toDate()?.let {
                                SimpleDateFormat("MMM dd, HH:mm", Locale.US).format(it)
                            } ?: "Just now"
                        }
                        val matchesLocal = backup.projectId.ifBlank { backup.id } in localIds
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                IconConfigPreviewImage(
                                    config = IconStudioConfig.fromJsonOrDefault(backup.iconConfigJson, backup.iconColorHex),
                                    size = 42.dp
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(backup.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = "${backup.fileCount} files • ${formatFileSize(backup.totalCodeBytes)} • $dateLabel",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (matchesLocal) "Matches local project (updates files)" else "Not on this device",
                                        fontSize = 10.sp,
                                        color = if (matchesLocal) ZenixEmerald else MaterialTheme.colorScheme.primary
                                    )
                                }
                                Button(
                                    onClick = { onRestoreBackup(backup) },
                                    enabled = busyMsg == null,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    modifier = Modifier.testTag("google_restore_${backup.id}")
                                ) {
                                    Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (matchesLocal) "Sync" else "Restore", fontSize = 11.sp)
                                }
                                IconButton(
                                    onClick = { onDeleteBackup(backup) },
                                    enabled = busyMsg == null
                                ) {
                                    Icon(
                                        Icons.Default.DeleteOutline,
                                        contentDescription = "Delete Cloud Backup",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

package com.example.ui.screens

import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.example.model.BuildEntity
import com.example.ui.components.ZenixAppIconBadge
import com.example.ui.formatFileSize
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ZenixCrimson
import com.example.ui.theme.ZenixEmerald
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun BuildsScreen(
    builds: List<BuildEntity>,
    onEditBuildProject: (String) -> Unit,
    onRetryBuild: (BuildEntity) -> Unit,
    onDeleteBuild: (BuildEntity) -> Unit,
    onExportFile: (sourcePath: String, destUri: android.net.Uri, label: String) -> Unit,
    onInspectFile: (String) -> Unit,
    onToast: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var pendingExportPath by remember { mutableStateOf<Pair<String, String>?>(null) }
    var buildToDelete by remember { mutableStateOf<BuildEntity?>(null) }

    val apkSaveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/vnd.android.package-archive")
    ) { uri ->
        val pending = pendingExportPath
        if (uri != null && pending != null) {
            onExportFile(pending.first, uri, pending.second)
        }
        pendingExportPath = null
    }

    val aabSaveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val pending = pendingExportPath
        if (uri != null && pending != null) {
            onExportFile(pending.first, uri, pending.second)
        }
        pendingExportPath = null
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 700.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(text = "Builds", style = MaterialTheme.typography.headlineMedium)
                    if (builds.isNotEmpty()) {
                        Surface(shape = RoundedCornerShape(999.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                            Text(
                                text = "${builds.size} build(s)",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            if (builds.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("empty_builds_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Default.Inventory2, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
                            Text(text = "No builds generated yet", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Open any project and tap Build & Publish App, or use Build URL on Home to compile signed .APK and .AAB files.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(builds, key = { it.id }) { build ->
                    BuildArtifactCard(
                        build = build,
                        onEdit = { onEditBuildProject(build.projectId) },
                        onRetry = { onRetryBuild(build) },
                        onDelete = { buildToDelete = build },
                        onDownloadApk = { path ->
                            val fileName = File(path).name
                            pendingExportPath = path to fileName
                            apkSaveLauncher.launch(fileName)
                        },
                        onDownloadAab = { path ->
                            val fileName = File(path).name
                            pendingExportPath = path to fileName
                            aabSaveLauncher.launch(fileName)
                        },
                        onInstallApk = { path ->
                            if (!launchInstallIntent(context, path)) {
                                onToast("Could not launch installer — download or share the .APK to install.")
                            }
                        },
                        onShareFile = { path, mime -> shareArtifact(context, path, mime) },
                        onInspectFile = onInspectFile
                    )
                }
            }

            item { Spacer(Modifier.height(12.dp)) }
        }
    }

    buildToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { buildToDelete = null },
            title = { Text("Delete Build?") },
            text = { Text("Delete ${target.appName} v${target.versionName} artifacts from storage?") },
            confirmButton = {
                TextButton(onClick = { onDeleteBuild(target); buildToDelete = null }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { buildToDelete = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun BuildArtifactCard(
    build: BuildEntity,
    onEdit: () -> Unit,
    onRetry: () -> Unit,
    onDelete: () -> Unit,
    onDownloadApk: (String) -> Unit,
    onDownloadAab: (String) -> Unit,
    onInstallApk: (String) -> Unit,
    onShareFile: (String, String) -> Unit,
    onInspectFile: (String) -> Unit
) {
    var showLogs by remember { mutableStateOf(false) }
    val dateStr = remember(build.createdAt) {
        SimpleDateFormat("MMM dd, HH:mm", Locale.US).format(Date(build.createdAt))
    }
    val isFailed = build.status.equals("FAILED", ignoreCase = true)

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
        border = if (isFailed) BorderStroke(1.dp, ZenixCrimson.copy(alpha = 0.5f)) else null,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("build_card_${build.id}")
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ZenixAppIconBadge(colorHex = build.iconColorHex, size = 48.dp)

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = build.appName,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (isFailed) ZenixCrimson.copy(alpha = 0.16f) else ZenixEmerald.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = if (isFailed) "FAILED" else "v${build.versionName}",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isFailed) ZenixCrimson else ZenixEmerald,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        text = build.packageName,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "$dateStr • ${build.sourceType}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (build.buildLogs.isNotBlank()) {
                    IconButton(onClick = { showLogs = !showLogs }) {
                        Icon(Icons.Default.Terminal, contentDescription = "Toggle Build Logs", tint = MaterialTheme.colorScheme.primary)
                    }
                }
                IconButton(onClick = onEdit) {
                    Icon(Icons.Default.Edit, contentDescription = "Edit Build Config", tint = MaterialTheme.colorScheme.primary)
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete Build", tint = MaterialTheme.colorScheme.primary)
                }
            }

            if (isFailed) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ZenixCrimson.copy(alpha = 0.12f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = ZenixCrimson, modifier = Modifier.size(18.dp))
                        Text(
                            text = build.errorMessage ?: "Build failed.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                OutlinedButton(onClick = onRetry, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Retry Failed Build")
                }
            }

            build.apkPath?.let { path ->
                ArtifactActionRow(
                    label = ".APK (${formatFileSize(build.apkSizeBytes)})",
                    icon = Icons.Default.Download,
                    onDownload = { onDownloadApk(path) },
                    onInstall = { onInstallApk(path) },
                    onShare = { onShareFile(path, "application/vnd.android.package-archive") },
                    onInspect = { onInspectFile(path) }
                )
            }

            build.aabPath?.let { path ->
                ArtifactActionRow(
                    label = ".AAB (${formatFileSize(build.aabSizeBytes)})",
                    icon = Icons.Default.Archive,
                    onDownload = { onDownloadAab(path) },
                    onInstall = null,
                    onShare = { onShareFile(path, "application/octet-stream") },
                    onInspect = { onInspectFile(path) }
                )
            }

            if (showLogs && build.buildLogs.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFF0A101E),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = build.buildLogs,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        color = Color(0xFFCBD5E1),
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ArtifactActionRow(
    label: String,
    icon: ImageVector,
    onDownload: () -> Unit,
    onInstall: (() -> Unit)?,
    onShare: () -> Unit,
    onInspect: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Button(
            onClick = onDownload,
            shape = RoundedCornerShape(999.dp),
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(text = label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }

        if (onInstall != null) {
            Surface(
                onClick = onInstall,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.InstallMobile, contentDescription = "Install APK", tint = ZenixEmerald, modifier = Modifier.size(20.dp))
                }
            }
        }

        Surface(
            onClick = onShare,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.size(48.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Share, contentDescription = "Share $label", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            }
        }

        Surface(
            onClick = onInspect,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.size(48.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Search, contentDescription = "Inspect $label", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            }
        }
    }
}

private fun launchInstallIntent(context: Context, path: String): Boolean {
    return runCatching {
        val file = File(path)
        if (!file.exists()) return false
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        true
    }.getOrDefault(false)
}

private fun shareArtifact(context: Context, path: String, mimeType: String) {
    val file = File(path)
    if (!file.exists()) return
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = mimeType
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, file.name)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, "Share ${file.name}"))
}

package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ProjectSearchHit
import com.example.model.FileCategory
import com.example.model.ProjectEntity
import com.example.model.ProjectFileItem
import com.example.ui.formatFileSize
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ZenixAmber
import com.example.ui.theme.ZenixAmberRich
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProjectWorkspaceScreen(
    project: ProjectEntity,
    files: List<ProjectFileItem>,
    onRefreshFiles: () -> Unit,
    onClose: () -> Unit,
    onPublish: () -> Unit,
    onPreview: () -> Unit,
    onEditFile: (String, Int?) -> Unit,
    onCreateFile: (String, String, Boolean) -> Unit,
    onCreateFolder: (String) -> Unit,
    onRenameFile: (String, String) -> Unit,
    onDuplicateFile: (String) -> Unit,
    onImportFiles: (List<Uri>) -> Unit,
    onExportSourceZip: (Uri) -> Unit,
    onExportBackupZip: (Uri) -> Unit,
    onSearchProject: suspend (String) -> List<ProjectSearchHit>,
    onSetHomepage: (String) -> Unit,
    onDeleteFile: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var showNewItemDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<ProjectFileItem?>(null) }
    var activeFilter by remember { mutableStateOf<FileCategory?>(null) }
    var currentFolder by remember { mutableStateOf("") }
    var flatTreeMode by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var searchHits by remember { mutableStateOf<List<ProjectSearchHit>>(emptyList()) }
    var showSearchBar by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(project.id) {
        onRefreshFiles()
    }

    LaunchedEffect(searchQuery, project.id) {
        searchHits = if (searchQuery.trim().length >= 2) {
            onSearchProject(searchQuery.trim())
        } else {
            emptyList()
        }
    }

    val genericFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) onImportFiles(uris)
    }

    val mediaPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(10)
    ) { uris ->
        if (uris.isNotEmpty()) onImportFiles(uris)
    }

    val sourceZipSaver = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) onExportSourceZip(uri)
    }

    val backupZipSaver = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) onExportBackupZip(uri)
    }

    val displayedItems = remember(files, activeFilter, currentFolder, flatTreeMode) {
        val base = if (activeFilter != null) {
            files.filter { !it.isDirectory && it.category == activeFilter }
        } else if (flatTreeMode) {
            files.filter { !it.isDirectory }
        } else {
            val prefix = if (currentFolder.isEmpty()) "" else "$currentFolder/"
            files.filter { item ->
                if (!item.relativePath.startsWith(prefix)) return@filter false
                val remainder = item.relativePath.removePrefix(prefix)
                remainder.isNotEmpty() && !remainder.contains('/')
            }
        }
        base
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 700.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Top Bar
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = project.name,
                            style = MaterialTheme.typography.headlineSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${project.packageName} • v${project.versionName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { showSearchBar = !showSearchBar }) {
                        Icon(Icons.Default.Search, contentDescription = "Search in Project")
                    }
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("workspace_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close Workspace"
                        )
                    }
                }
            }

            // Project-wide Search Panel
            if (showSearchBar) {
                item {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                label = { Text("Search across all project files") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (searchQuery.trim().length >= 2) {
                                Text(
                                    text = "${searchHits.size} match(es) found",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                searchHits.take(15).forEach { hit ->
                                    Surface(
                                        onClick = { onEditFile(hit.relativePath, hit.lineNumber) },
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "${hit.relativePath}:${hit.lineNumber}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                fontFamily = JetBrainsMonoFontFamily
                                            )
                                            Text(
                                                text = hit.linePreview,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontFamily = JetBrainsMonoFontFamily,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Publish Banner CTA
            item {
                Surface(
                    onClick = onPublish,
                    shape = RoundedCornerShape(18.dp),
                    color = ZenixAmberRich,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("publish_your_app_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Upload,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(26.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Build & Publish App",
                                style = MaterialTheme.typography.titleLarge,
                                color = Color.White
                            )
                            Text(
                                text = "Configure icon, splash, permissions & export .APK / .AAB",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.88f)
                            )
                        }
                    }
                }
            }

            // Explorer Toolbar
            item {
                val fileCount = files.count { !it.isDirectory }
                val hasCss = files.any { it.name.endsWith(".css", true) }
                val hasJs = files.any { it.name.endsWith(".js", true) || it.name.endsWith(".mjs", true) }
                val bundleSummary = when {
                    hasCss && hasJs -> "HTML + CSS + JS"
                    hasCss -> "HTML + CSS"
                    hasJs -> "HTML + JS"
                    else -> "HTML Only"
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "File Explorer",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = "$bundleSummary • $fileCount file(s)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onPreview,
                            modifier = Modifier.testTag("workspace_preview_button")
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = "Live Web Preview")
                        }
                        IconButton(
                            onClick = { showNewItemDialog = true },
                            modifier = Modifier.testTag("workspace_new_file_button")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "New File or Folder")
                        }
                        IconButton(
                            onClick = { genericFilePicker.launch(arrayOf("*/*")) },
                            modifier = Modifier.testTag("workspace_import_file_button")
                        ) {
                            Icon(Icons.Default.NoteAdd, contentDescription = "Import Files or ZIP")
                        }
                    }
                }
            }

            // Breadcrumbs + View Mode + Portable Backup Actions
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = !flatTreeMode,
                        onClick = { flatTreeMode = !flatTreeMode },
                        label = { Text(if (flatTreeMode) "Flat View" else "Folder View", fontSize = 11.sp) }
                    )
                    if (!flatTreeMode && activeFilter == null) {
                        FilterChip(
                            selected = currentFolder.isEmpty(),
                            onClick = { currentFolder = "" },
                            label = { Text("www/", fontSize = 11.sp, fontFamily = JetBrainsMonoFontFamily) }
                        )
                        if (currentFolder.isNotEmpty()) {
                            val parts = currentFolder.split('/')
                            parts.forEachIndexed { idx, part ->
                                val pathUpTo = parts.take(idx + 1).joinToString("/")
                                FilterChip(
                                    selected = idx == parts.lastIndex,
                                    onClick = { currentFolder = pathUpTo },
                                    label = { Text("$part/", fontSize = 11.sp, fontFamily = JetBrainsMonoFontFamily) }
                                )
                            }
                        }
                    }
                }
            }

            // Quick Import & Manual Export Chips
            item {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AssetChip(
                        label = "HTML/JS",
                        icon = Icons.Default.Code,
                        selected = activeFilter == FileCategory.HTML_JS,
                        onClick = {
                            activeFilter = if (activeFilter == FileCategory.HTML_JS) null else FileCategory.HTML_JS
                        }
                    )
                    AssetChip(
                        label = "Images",
                        icon = Icons.Default.Image,
                        selected = activeFilter == FileCategory.IMAGE,
                        onClick = {
                            mediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }
                    )
                    AssetChip(
                        label = "Media",
                        icon = Icons.Default.VideoFile,
                        selected = activeFilter == FileCategory.MEDIA,
                        onClick = {
                            mediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                        }
                    )
                    AssetChip(
                        label = "PDF",
                        icon = Icons.Default.PictureAsPdf,
                        selected = activeFilter == FileCategory.PDF,
                        onClick = { genericFilePicker.launch(arrayOf("application/pdf")) }
                    )
                    AssetChip(
                        label = "Source ZIP",
                        icon = Icons.Default.Archive,
                        selected = false,
                        onClick = {
                            val slug = project.name.lowercase().replace(Regex("[^a-z0-9]+"), "_").ifBlank { "web" }
                            sourceZipSaver.launch("${slug}_source.zip")
                        }
                    )
                    AssetChip(
                        label = "Backup ZIP",
                        icon = Icons.Default.Backup,
                        selected = false,
                        onClick = {
                            val slug = project.name.lowercase().replace(Regex("[^a-z0-9]+"), "_").ifBlank { "project" }
                            backupZipSaver.launch("${slug}_zenix_backup.zip")
                        }
                    )
                }
            }

            // Files & Folders List
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (displayedItems.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = if (currentFolder.isNotEmpty()) "Folder is empty" else "No files in this view",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "Tap + to create files/folders or import assets/ZIPs.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        Column(modifier = Modifier.padding(vertical = 8.dp)) {
                            displayedItems.forEachIndexed { idx, fileItem ->
                                FileItemRow(
                                    item = fileItem,
                                    onClick = {
                                        if (fileItem.isDirectory) {
                                            currentFolder = fileItem.relativePath
                                        } else if (fileItem.category == FileCategory.HTML_JS || fileItem.name.endsWith(".md", true)) {
                                            onEditFile(fileItem.relativePath, null)
                                        } else {
                                            onPreview()
                                        }
                                    },
                                    onSetHomepage = { onSetHomepage(fileItem.relativePath) },
                                    onRename = { renameTarget = fileItem },
                                    onDuplicate = { onDuplicateFile(fileItem.relativePath) },
                                    onDelete = { onDeleteFile(fileItem.relativePath) }
                                )
                                if (idx < displayedItems.lastIndex) {
                                    HorizontalDivider(
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                                        modifier = Modifier.padding(horizontal = 16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    if (showNewItemDialog) {
        NewFileOrFolderDialog(
            currentFolder = currentFolder,
            onDismiss = { showNewItemDialog = false },
            onCreateFile = { fullPath, content, autoLink ->
                onCreateFile(fullPath, content, autoLink)
                showNewItemDialog = false
            },
            onCreateFolder = { fullPath ->
                onCreateFolder(fullPath)
                showNewItemDialog = false
            }
        )
    }

    renameTarget?.let { target ->
        RenameFileDialog(
            currentPath = target.relativePath,
            onDismiss = { renameTarget = null },
            onConfirm = { newPath ->
                onRenameFile(target.relativePath, newPath)
                renameTarget = null
            }
        )
    }
}

@Composable
private fun AssetChip(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)
        },
        border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium
            )
        }
    }
}

@Composable
private fun FileItemRow(
    item: ProjectFileItem,
    onClick: () -> Unit,
    onSetHomepage: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val dateStr = remember(item.lastModified) {
        SimpleDateFormat("MMM dd HH:mm", Locale.US).format(Date(item.lastModified))
    }
    val isHtml = !item.isDirectory && (item.name.endsWith(".html", true) || item.name.endsWith(".htm", true))
    val icon = when {
        item.isDirectory -> Icons.Default.Folder
        item.category == FileCategory.HTML_JS -> if (isHtml) Icons.Default.Description else Icons.Default.Code
        item.category == FileCategory.IMAGE -> Icons.Default.Image
        item.category == FileCategory.MEDIA -> Icons.Default.VideoFile
        item.category == FileCategory.PDF -> Icons.Default.PictureAsPdf
        else -> Icons.AutoMirrored.Filled.InsertDriveFile
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            onClick = onClick,
            color = Color.Transparent,
            modifier = Modifier.weight(1f)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = when {
                        item.isDirectory -> ZenixAmber
                        item.isHomepage -> MaterialTheme.colorScheme.onSurface
                        else -> MaterialTheme.colorScheme.primary
                    },
                    modifier = Modifier.size(24.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (item.isDirectory) "Folder • ${item.relativePath}" else "$dateStr • ${formatFileSize(item.sizeBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (item.isHomepage) {
            Icon(
                imageVector = Icons.Default.Star,
                contentDescription = "Homepage Entry",
                tint = ZenixAmber,
                modifier = Modifier.size(20.dp)
            )
        }

        Box {
            IconButton(onClick = { menuExpanded = true }) {
                Icon(Icons.Default.MoreVert, contentDescription = "File Actions")
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false }
            ) {
                if (!item.isDirectory && isHtml && !item.isHomepage) {
                    DropdownMenuItem(
                        text = { Text("Set as Homepage") },
                        leadingIcon = { Icon(Icons.Default.Star, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onSetHomepage()
                        }
                    )
                }
                DropdownMenuItem(
                    text = { Text("Rename") },
                    leadingIcon = { Icon(Icons.Default.DriveFileRenameOutline, contentDescription = null) },
                    onClick = {
                        menuExpanded = false
                        onRename()
                    }
                )
                if (!item.isDirectory) {
                    DropdownMenuItem(
                        text = { Text("Duplicate") },
                        leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onDuplicate()
                        }
                    )
                }
                if (!item.isHomepage) {
                    DropdownMenuItem(
                        text = { Text("Delete") },
                        leadingIcon = { Icon(Icons.Default.DeleteOutline, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun NewFileOrFolderDialog(
    currentFolder: String,
    onDismiss: () -> Unit,
    onCreateFile: (String, String, Boolean) -> Unit,
    onCreateFolder: (String) -> Unit
) {
    var name by remember { mutableStateOf("component.js") }
    var isFolder by remember { mutableStateOf(false) }
    var autoLink by remember { mutableStateOf(true) }
    val isCssOrJs = !isFolder && (name.trim().endsWith(".css", true) || name.trim().endsWith(".js", true))

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isFolder) "Create Folder" else "Create Web File") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !isFolder,
                        onClick = {
                            isFolder = false
                            if (name == "assets") name = "style.css"
                        },
                        label = { Text("File") },
                        leadingIcon = { Icon(Icons.Default.NoteAdd, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                    FilterChip(
                        selected = isFolder,
                        onClick = {
                            isFolder = true
                            name = "assets"
                        },
                        label = { Text("Folder") },
                        leadingIcon = { Icon(Icons.Default.CreateNewFolder, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(if (isFolder) "Folder name (e.g. components, css)" else "File name (e.g. style.css, app.js, about.html)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (!isFolder) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("style.css", "app.js", "data.json", "about.html").forEach { preset ->
                            TextButton(
                                onClick = { name = preset },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(preset, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                    if (isCssOrJs) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Auto-link in homepage HTML",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            Checkbox(
                                checked = autoLink,
                                onCheckedChange = { autoLink = it }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanName = name.trim().trimStart('/').ifEmpty { if (isFolder) "folder" else "page.html" }
                    val fullPath = if (currentFolder.isNotEmpty() && !cleanName.contains('/')) {
                        "$currentFolder/$cleanName"
                    } else {
                        cleanName
                    }
                    if (isFolder) {
                        onCreateFolder(fullPath)
                    } else {
                        val template = when {
                            cleanName.endsWith(".css", true) -> "/* $cleanName - Zenix Web2APK */\nbody { }\n"
                            cleanName.endsWith(".js", true) -> "// $cleanName - Zenix Web2APK\nconsole.log('Loaded $cleanName');\n"
                            cleanName.endsWith(".json", true) -> "{\n  \"name\": \"$cleanName\"\n}\n"
                            else -> "<!DOCTYPE html>\n<html>\n<head>\n  <meta charset=\"UTF-8\">\n  <meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\">\n  <title>$cleanName</title>\n</head>\n<body>\n  <h1>$cleanName</h1>\n</body>\n</html>\n"
                        }
                        onCreateFile(fullPath, template, autoLink && isCssOrJs)
                    }
                }
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun RenameFileDialog(
    currentPath: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var newPath by remember { mutableStateOf(currentPath) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename File / Folder") },
        text = {
            OutlinedTextField(
                value = newPath,
                onValueChange = { newPath = it },
                label = { Text("Relative path in www/") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { if (newPath.isNotBlank()) onConfirm(newPath.trim()) },
                enabled = newPath.isNotBlank() && newPath.trim() != currentPath
            ) {
                Text("Rename")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

package com.example.devtools

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.example.iconstudio.IconConfigPreviewImage
import com.example.iconstudio.IconStudioConfig
import com.example.iconstudio.IconStudioDialog
import com.example.model.AvailablePermissions
import com.example.ui.formatFileSize
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ZenixAmber
import com.example.ui.theme.ZenixCrimson
import com.example.ui.theme.ZenixEmerald
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun ApkEditorTool(
    onToast: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var isLoading by remember { mutableStateOf(false) }
    var isBuilding by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var buildError by remember { mutableStateOf<String?>(null) }

    var session by remember { mutableStateOf<ApkEditSession?>(null) }
    var editResult by remember { mutableStateOf<ApkEditResult?>(null) }

    // Editable manifest fields
    var appName by remember { mutableStateOf("") }
    var packageName by remember { mutableStateOf("") }
    var versionName by remember { mutableStateOf("1.0.0") }
    var versionCodeText by remember { mutableStateOf("1") }
    var minSdkText by remember { mutableStateOf("24") }
    var targetSdkText by remember { mutableStateOf("34") }
    val selectedPermissions = remember { mutableStateListOf<String>() }
    var customPermInput by remember { mutableStateOf("") }

    // Icon replacement state
    var replaceIcon by remember { mutableStateOf(false) }
    var iconConfig by remember { mutableStateOf(IconStudioConfig()) }
    var galleryIconUri by remember { mutableStateOf<Uri?>(null) }
    var showIconStudio by remember { mutableStateOf(false) }

    val apkPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            isLoading = true
            loadError = null
            buildError = null
            editResult = null
            scope.launch {
                val res = ApkEditorEngine.loadApkFromUri(context, uri)
                isLoading = false
                res.fold(
                    onSuccess = { loaded ->
                        session = loaded
                        appName = loaded.inspected.appName
                        packageName = loaded.inspected.packageName
                        versionName = loaded.inspected.versionName
                        versionCodeText = loaded.inspected.versionCode.toString()
                        minSdkText = loaded.inspected.minSdk.toString()
                        targetSdkText = loaded.inspected.targetSdk.toString()
                        selectedPermissions.clear()
                        selectedPermissions.addAll(loaded.inspected.permissions)
                        replaceIcon = false
                        galleryIconUri = null
                        iconConfig = IconStudioConfig()
                    },
                    onFailure = { err ->
                        loadError = err.message ?: "Failed to inspect selected APK."
                    }
                )
            }
        }
    }

    val exportEditedLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/vnd.android.package-archive")
    ) { destUri ->
        val outFile = editResult?.outputFile ?: return@rememberLauncherForActivityResult
        if (destUri != null && outFile.exists()) {
            scope.launch {
                val copied = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(destUri)?.use { out ->
                            outFile.inputStream().use { inp -> inp.copyTo(out) }
                        } ?: error("Cannot open destination URI")
                    }
                }
                copied.fold(
                    onSuccess = { onToast("Exported edited APK: ${outFile.name}") },
                    onFailure = { err -> onToast("Export failed: ${err.message}") }
                )
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Header + File Picker
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Android,
                        contentDescription = null,
                        tint = ZenixEmerald,
                        modifier = Modifier.size(28.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "APK Manifest, Permission & Icon Editor",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Non-destructive: writes & signs a separate .APK copy via RSA-2048 (v1 + v2).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Button(
                    onClick = {
                        apkPickerLauncher.launch(
                            arrayOf(
                                "application/vnd.android.package-archive",
                                "application/octet-stream",
                                "*/*"
                            )
                        )
                    },
                    enabled = !isLoading && !isBuilding,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("apk_editor_pick_button")
                ) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (session == null) "Pick .APK File to Edit" else "Pick Different .APK")
                }

                if (isLoading) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text("Inspecting APK binary manifest & resources...", style = MaterialTheme.typography.bodySmall)
                    }
                }

                loadError?.let { err ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ZenixCrimson.copy(alpha = 0.14f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = ZenixCrimson,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        }

        session?.let { current ->
            val inspected = current.inspected

            // Package Summary & Compatibility Notes
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        val origBmp = remember(current) { current.originalIconBitmap?.asImageBitmap() }
                        if (origBmp != null) {
                            Image(
                                bitmap = origBmp,
                                contentDescription = "Original APK Icon",
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                            )
                        } else {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(48.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.Android, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = current.sourceFileName,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${formatFileSize(current.fileSizeBytes)} • ${inspected.totalEntries} entries • ${inspected.signatureStatus}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (inspected.builtWithZenix) ZenixEmerald.copy(alpha = 0.16f) else ZenixAmber.copy(alpha = 0.16f),
                                modifier = Modifier.padding(top = 4.dp)
                            ) {
                                Text(
                                    text = if (inspected.builtWithZenix) "Zenix-Built APK" else "Third-Party APK",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 11.sp,
                                    color = if (inspected.builtWithZenix) ZenixEmerald else ZenixAmber,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    current.compatibilityNotes.forEach { note ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = ZenixAmber.copy(alpha = 0.12f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Icon(
                                    imageVector = if (current.isSupportedApk) Icons.Default.Info else Icons.Default.WarningAmber,
                                    contentDescription = null,
                                    tint = if (current.isSupportedApk) ZenixAmber else ZenixCrimson,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = note,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }

            if (current.isSupportedApk) {
                // Manifest Identity Fields
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Manifest Identity & Versioning",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )

                        OutlinedTextField(
                            value = appName,
                            onValueChange = { appName = it },
                            label = { Text("App Name (android:label)") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("apk_editor_app_name")
                        )

                        OutlinedTextField(
                            value = packageName,
                            onValueChange = { packageName = it },
                            label = { Text("Package Name (manifest package)") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("apk_editor_package_name")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = versionName,
                                onValueChange = { versionName = it },
                                label = { Text("Version Name") },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("apk_editor_version_name")
                            )
                            OutlinedTextField(
                                value = versionCodeText,
                                onValueChange = { versionCodeText = it.filter(Char::isDigit).take(6) },
                                label = { Text("Version Code") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("apk_editor_version_code")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = minSdkText,
                                onValueChange = { minSdkText = it.filter(Char::isDigit).take(2) },
                                label = { Text("Min SDK") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("apk_editor_min_sdk")
                            )
                            OutlinedTextField(
                                value = targetSdkText,
                                onValueChange = { targetSdkText = it.filter(Char::isDigit).take(2) },
                                label = { Text("Target SDK") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("apk_editor_target_sdk")
                            )
                        }
                    }
                }

                // Launcher Icon Replacement Section
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Launcher Icon Replacement",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = if (current.hasRasterLauncherIcons) {
                                        "Replace existing mipmap/drawable PNG & WebP launcher slots."
                                    } else {
                                        "No raster PNG/WebP icon slots found in this APK."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = replaceIcon,
                                enabled = current.hasRasterLauncherIcons,
                                onCheckedChange = { replaceIcon = it },
                                modifier = Modifier.testTag("apk_editor_replace_icon_switch")
                            )
                        }

                        if (replaceIcon) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                IconConfigPreviewImage(
                                    config = iconConfig,
                                    galleryUri = galleryIconUri,
                                    size = 56.dp
                                )
                                OutlinedButton(
                                    onClick = { showIconStudio = true },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("apk_editor_open_icon_studio")
                                ) {
                                    Icon(Icons.Default.Palette, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Customize in Icon Studio")
                                }
                            }
                        }
                    }
                }

                // Manifest Permissions Section
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Manifest Permissions (${selectedPermissions.size} enabled)",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )

                        val knownSpecs = remember(current) {
                            val standardIds = AvailablePermissions.all.map { it.id }.toSet()
                            val extraIds = (current.inspected.permissions + selectedPermissions)
                                .distinct()
                                .filter { it !in standardIds }
                            AvailablePermissions.all + extraIds.map { extra ->
                                AvailablePermissions.PermissionSpec(
                                    id = extra,
                                    label = extra.substringAfterLast('.'),
                                    description = extra,
                                    defaultEnabled = true
                                )
                            }
                        }

                        knownSpecs.forEach { spec ->
                            val enabled = spec.id in selectedPermissions
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = enabled,
                                    onCheckedChange = { checked ->
                                        if (checked && spec.id !in selectedPermissions) {
                                            selectedPermissions.add(spec.id)
                                        } else if (!checked) {
                                            selectedPermissions.remove(spec.id)
                                        }
                                    }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(spec.label, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        text = spec.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = customPermInput,
                                onValueChange = { customPermInput = it },
                                label = { Text("Add custom permission") },
                                placeholder = { Text("android.permission.VIBRATE") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(
                                onClick = {
                                    val trimmed = customPermInput.trim()
                                    if (trimmed.isNotEmpty()) {
                                        val normalized = if ('.' in trimmed) trimmed else "android.permission.$trimmed"
                                        if (normalized !in selectedPermissions) {
                                            selectedPermissions.add(normalized)
                                        }
                                        customPermInput = ""
                                    }
                                },
                                modifier = Modifier.height(48.dp)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = "Add Permission", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }

                // Rebuild & Sign Action
                Button(
                    onClick = {
                        isBuilding = true
                        buildError = null
                        editResult = null
                        val patch = ApkEditPatch(
                            appName = appName,
                            packageName = packageName,
                            versionName = versionName,
                            versionCode = versionCodeText.toIntOrNull()?.coerceAtLeast(1) ?: 1,
                            minSdk = minSdkText.toIntOrNull()?.coerceIn(16, 35) ?: 24,
                            targetSdk = targetSdkText.toIntOrNull()?.coerceIn(21, 36) ?: 34,
                            permissions = selectedPermissions.toList()
                        )
                        scope.launch {
                            val res = ApkEditorEngine.rebuildAndSignApk(
                                context = context,
                                session = current,
                                patch = patch,
                                replaceIcon = replaceIcon,
                                iconConfig = if (replaceIcon) iconConfig else null,
                                galleryIconUri = if (replaceIcon) galleryIconUri else null
                            )
                            isBuilding = false
                            res.fold(
                                onSuccess = { built ->
                                    editResult = built
                                    onToast("Edited APK signed & verified: ${built.outputFile.name}")
                                },
                                onFailure = { err ->
                                    buildError = err.message ?: "Failed to rebuild & sign APK."
                                }
                            )
                        }
                    },
                    enabled = !isBuilding && !isLoading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("apk_editor_rebuild_button")
                ) {
                    if (isBuilding) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Patching Manifest & Signing APK...")
                    } else {
                        Icon(Icons.Default.Build, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Rebuild & Sign Copy (.APK)")
                    }
                }

                buildError?.let { err ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ZenixCrimson.copy(alpha = 0.14f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = ZenixCrimson,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
        }

        // Verified Output Artifact Card
        editResult?.let { result ->
            val v = result.inspected
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = ZenixEmerald.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, ZenixEmerald.copy(alpha = 0.55f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("apk_editor_result_card")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = ZenixEmerald)
                        Text(
                            text = "Edited & Signed APK Verified",
                            style = MaterialTheme.typography.titleSmall,
                            color = ZenixEmerald,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Text(
                        text = "${result.outputFile.name} (${formatFileSize(v.fileSizeBytes)})",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 12.sp
                    )
                    Text(
                        text = "${v.appName} • ${v.packageName} • v${v.versionName} (${v.versionCode})",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "SDK min ${v.minSdk} / target ${v.targetSdk} • Permissions: ${v.permissions.size}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = ZenixEmerald, modifier = Modifier.size(16.dp))
                        Text(
                            text = v.signatureStatus,
                            style = MaterialTheme.typography.labelMedium,
                            color = ZenixEmerald
                        )
                    }
                    Text(
                        text = "SHA-256: ${v.signerSha256}",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    result.notes.forEach { note ->
                        Text(
                            text = "• $note",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { exportEditedLauncher.launch(result.outputFile.name) },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("apk_editor_export_button")
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Save APK")
                        }
                        OutlinedButton(
                            onClick = { shareEditedApk(context, result.outputFile, onToast) },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("apk_editor_share_button")
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Share")
                        }
                    }
                }
            }
        }
    }

    if (showIconStudio) {
        IconStudioDialog(
            appName = appName.ifBlank { "EditedApp" },
            initialConfig = iconConfig,
            initialGalleryUri = galleryIconUri,
            onResetDefault = {
                iconConfig = IconStudioConfig()
                galleryIconUri = null
            },
            onApply = { appliedCfg, pickedUri, clearedGallery ->
                iconConfig = appliedCfg
                galleryIconUri = if (clearedGallery) null else (pickedUri ?: galleryIconUri)
                showIconStudio = false
            },
            onDismiss = { showIconStudio = false }
        )
    }
}

private fun shareEditedApk(context: Context, file: File, onToast: (String) -> Unit) {
    runCatching {
        if (!file.exists()) error("Edited APK file does not exist.")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/vnd.android.package-archive"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share ${file.name}"))
    }.onFailure { err ->
        onToast("Share failed: ${err.message}")
    }
}

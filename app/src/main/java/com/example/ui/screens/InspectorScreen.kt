package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BuildCircle
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.DiagnosticSeverity
import com.example.model.InspectedPackage
import com.example.model.ProjectAuditReport
import com.example.model.ProjectEntity
import com.example.ui.formatFileSize
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ZenixAmber
import com.example.ui.theme.ZenixCrimson
import com.example.ui.theme.ZenixEmerald

@Composable
fun InspectorScreen(
    projects: List<ProjectEntity>,
    auditReport: ProjectAuditReport?,
    signingSha256: String,
    inspectedPackage: InspectedPackage?,
    isInspecting: Boolean,
    onRunProjectAudit: (ProjectEntity) -> Unit,
    onJumpToProjectFile: (String, String, Int?) -> Unit,
    onRotateKey: () -> Unit,
    onPickPackageUri: (Uri) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Project Audit, 1 = APK/AAB Binary
    var auditedProjectId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(projects, selectedTab) {
        if (selectedTab == 0 && projects.isNotEmpty()) {
            val chosen = projects.firstOrNull { it.id == auditedProjectId } ?: projects.first()
            auditedProjectId = chosen.id
            onRunProjectAudit(chosen)
        }
    }

    val openDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            selectedTab = 1
            onPickPackageUri(uri)
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = selectedTab) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Project Audit") }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("APK / AAB Binary") }
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 700.dp),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (selectedTab == 0) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("Project Inspector", style = MaterialTheme.typography.headlineMedium)
                                Text(
                                    "Static HTML/CSS/JS, Asset, Security & Build Readiness",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            val currentProj = projects.firstOrNull { it.id == auditedProjectId }
                            if (currentProj != null) {
                                OutlinedButton(onClick = { onRunProjectAudit(currentProj) }) {
                                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Re-Scan")
                                }
                            }
                        }
                    }

                    if (projects.isEmpty()) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Create an HTML or URL project on Home to run full static diagnostics.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(20.dp)
                                )
                            }
                        }
                    } else {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                projects.forEach { proj ->
                                    FilterChip(
                                        selected = proj.id == auditedProjectId,
                                        onClick = {
                                            auditedProjectId = proj.id
                                            onRunProjectAudit(proj)
                                        },
                                        label = { Text(proj.name, fontSize = 12.sp) }
                                    )
                                }
                            }
                        }

                        if (auditReport != null) {
                            item {
                                val scoreColor = when {
                                    auditReport.readinessScore >= 85 -> ZenixEmerald
                                    auditReport.readinessScore >= 60 -> ZenixAmber
                                    else -> ZenixCrimson
                                }
                                Surface(
                                    shape = RoundedCornerShape(22.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column {
                                                Text("Build Readiness", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                                Text(
                                                    text = if (auditReport.isBuildReady) "Ready to Package (.APK / .AAB)" else "Blocking Errors Found",
                                                    style = MaterialTheme.typography.titleMedium,
                                                    color = scoreColor
                                                )
                                            }
                                            Surface(
                                                shape = RoundedCornerShape(14.dp),
                                                color = scoreColor.copy(alpha = 0.16f)
                                            ) {
                                                Text(
                                                    text = "${auditReport.readinessScore}/100",
                                                    fontFamily = JetBrainsMonoFontFamily,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 18.sp,
                                                    color = scoreColor,
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                                )
                                            }
                                        }

                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                                        Text(
                                            text = "Files: ${auditReport.totalFiles} total • HTML ${auditReport.htmlCount} • CSS ${auditReport.cssCount} • JS ${auditReport.jsCount} • Assets ${auditReport.assetCount} (${formatFileSize(auditReport.totalBundleSizeBytes)})",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }

                            item {
                                Text(
                                    text = "Diagnostics (${auditReport.issues.size})",
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }

                            auditReport.issues.forEach { issue ->
                                item(key = issue.id) {
                                    val tint = when (issue.severity) {
                                        DiagnosticSeverity.ERROR -> ZenixCrimson
                                        DiagnosticSeverity.WARNING -> ZenixAmber
                                        DiagnosticSeverity.SUCCESS -> ZenixEmerald
                                    }
                                    val icon = when (issue.severity) {
                                        DiagnosticSeverity.ERROR -> Icons.Default.ErrorOutline
                                        DiagnosticSeverity.WARNING -> Icons.Default.WarningAmber
                                        DiagnosticSeverity.SUCCESS -> Icons.Default.CheckCircle
                                    }
                                    Surface(
                                        onClick = {
                                            val pid = auditedProjectId
                                            if (pid != null && issue.filePath != null) {
                                                onJumpToProjectFile(pid, issue.filePath, issue.lineNumber)
                                            }
                                        },
                                        shape = RoundedCornerShape(16.dp),
                                        color = tint.copy(alpha = 0.10f),
                                        border = BorderStroke(1.dp, tint.copy(alpha = 0.35f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(14.dp),
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            verticalAlignment = Alignment.Top
                                        ) {
                                            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
                                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                                    Text(issue.category.uppercase(), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = tint, fontFamily = JetBrainsMonoFontFamily)
                                                    issue.filePath?.let { fp ->
                                                        Text(
                                                            text = "$fp${issue.lineNumber?.let { ":$it" } ?: ""}",
                                                            fontSize = 10.sp,
                                                            fontFamily = JetBrainsMonoFontFamily,
                                                            color = MaterialTheme.colorScheme.primary
                                                        )
                                                    }
                                                }
                                                Text(issue.title, style = MaterialTheme.typography.titleSmall)
                                                Text(issue.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // Binary APK / AAB Inspector Tab
                    item {
                        Text(
                            text = "Binary Inspector",
                            style = MaterialTheme.typography.headlineMedium
                        )
                    }

                    // Signing Key (RSA-2048) Card
                    item {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Default.Key, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Text("Signing Key (RSA-2048)", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }

                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "SHA-256:\n$signingSha256",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 12.sp,
                                        lineHeight = 18.sp,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier
                                            .padding(14.dp)
                                            .testTag("inspector_sha256_text")
                                    )
                                }

                                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                                    OutlinedButton(
                                        onClick = onRotateKey,
                                        shape = RoundedCornerShape(999.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                        modifier = Modifier.testTag("inspector_rotate_key_button")
                                    ) {
                                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Rotate Key")
                                    }
                                }
                            }
                        }
                    }

                    // Open .APK or .AAB Button
                    item {
                        Button(
                            onClick = { openDocLauncher.launch(arrayOf("*/*")) },
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("inspector_open_package_button")
                        ) {
                            Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Open .APK or .AAB", style = MaterialTheme.typography.titleMedium)
                        }
                    }

                    item {
                        if (isInspecting) {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(20.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                                    Text("Parsing binary manifest & verifying RSA signature...")
                                }
                            }
                        } else if (inspectedPackage == null) {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("inspector_empty_state")
                            ) {
                                Text(
                                    text = "Select an APK or AAB to inspect binary manifest, entries, permissions, and RSA-2048 signature.",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(20.dp)
                                )
                            }
                        } else {
                            InspectedPackageDetails(pkg = inspectedPackage)
                        }
                    }
                }

                item { Spacer(Modifier.height(12.dp)) }
            }
        }
    }
}

@Composable
private fun InspectedPackageDetails(pkg: InspectedPackage) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("inspected_package_card")
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primary
                        ) {
                            Text(
                                text = pkg.packageType,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                        Text(text = pkg.appName, style = MaterialTheme.typography.titleLarge)
                    }
                    Text(
                        text = formatFileSize(pkg.fileSizeBytes),
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (pkg.signatureStatus.startsWith("Verified")) {
                        ZenixEmerald.copy(alpha = 0.14f)
                    } else {
                        MaterialTheme.colorScheme.surface
                    }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = if (pkg.signatureStatus.startsWith("Verified")) Icons.Default.Verified else Icons.Default.Shield,
                            contentDescription = null,
                            tint = if (pkg.signatureStatus.startsWith("Verified")) ZenixEmerald else MaterialTheme.colorScheme.primary
                        )
                        Column {
                            Text(
                                text = pkg.signatureStatus,
                                style = MaterialTheme.typography.titleSmall,
                                color = if (pkg.signatureStatus.startsWith("Verified")) ZenixEmerald else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = pkg.signingAlgorithm,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (pkg.builtWithZenix) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = "Zenix Verified • ${pkg.zenixDeveloperTag ?: "AJIT // ZENIX"}",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                InspectorMetaRow("Package Name", pkg.packageName)
                InspectorMetaRow("Version", "${pkg.versionName} (code ${pkg.versionCode})")
                InspectorMetaRow("SDK Targets", "minSdk ${pkg.minSdk} • targetSdk ${pkg.targetSdk}")
                pkg.homepage?.let { InspectorMetaRow("Homepage", it) }
                InspectorMetaRow("Archive Entries", "${pkg.totalEntries} entries")
                InspectorMetaRow("Signer SHA-256", pkg.signerSha256)
            }
        }

        if (pkg.permissions.isNotEmpty() || pkg.webAssets.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (pkg.permissions.isNotEmpty()) {
                        Text(
                            text = "Manifest Permissions (${pkg.permissions.size})",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        pkg.permissions.forEach { perm ->
                            Text("• $perm", fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp)
                        }
                    }

                    if (pkg.webAssets.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Bundled Web Assets (${pkg.webAssets.size})",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        pkg.webAssets.take(15).forEach { asset ->
                            Text("• $asset", fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InspectorMetaRow(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text = value, fontFamily = JetBrainsMonoFontFamily, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
    }
}

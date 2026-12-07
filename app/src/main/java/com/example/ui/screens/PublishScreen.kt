package com.example.ui.screens

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.BuildValidationIssue
import com.example.iconstudio.IconConfigPreviewImage
import com.example.iconstudio.IconStudioConfig
import com.example.iconstudio.IconStudioDialog
import com.example.model.AppThemeMode
import com.example.model.AvailablePermissions
import com.example.model.ExportFormat
import com.example.model.IconSwatches
import com.example.model.ProjectEntity
import com.example.model.ScreenRotation
import com.example.ui.components.parseColorSafe
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ZenixAmber
import com.example.ui.theme.ZenixCrimson
import com.example.ui.theme.ZenixEmerald
import java.io.File

@Composable
fun PublishScreen(
    project: ProjectEntity,
    customIconFile: File?,
    validationIssues: List<BuildValidationIssue>,
    onBack: () -> Unit,
    onPreview: (ProjectEntity) -> Unit,
    onUpdateProject: (ProjectEntity) -> Unit,
    onPickCustomIcon: (Uri) -> Unit,
    onClearCustomIcon: () -> Unit,
    onBuild: (ProjectEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    var draft by remember(project.id) { mutableStateOf(project) }
    var versionCodeText by remember(project.id) { mutableStateOf(project.versionCode.toString()) }
    var showTitleColorPicker by remember { mutableStateOf(false) }
    var rotationMenuExpanded by remember { mutableStateOf(false) }
    var iconRefreshNonce by remember { mutableIntStateOf(0) }
    var showIconStudio by remember { mutableStateOf(false) }

    val iconConfig = remember(draft.iconConfigJson, draft.iconColorHex, iconRefreshNonce) {
        IconStudioConfig.fromJsonOrDefault(draft.iconConfigJson, draft.iconColorHex)
    }

    val iconPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onPickCustomIcon(uri)
            val updatedCfg = iconConfig.withCleanGalleryDefaults()
            draft = draft.copy(iconConfigJson = updatedCfg.toJson())
            onUpdateProject(draft)
            iconRefreshNonce++
        }
    }

    val selectedRotation = runCatching { ScreenRotation.valueOf(draft.screenRotation) }
        .getOrDefault(ScreenRotation.AUTO_ROTATE)
    val selectedExportFormat = runCatching { ExportFormat.valueOf(draft.exportFormat) }
        .getOrDefault(ExportFormat.APK_AND_AAB)
    val selectedTheme = runCatching { AppThemeMode.valueOf(draft.appThemeMode) }
        .getOrDefault(AppThemeMode.SYSTEM)
    val selectedPermissions = remember(draft.permissionsCsv) {
        draft.permissionsCsv.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }

    fun saveDraft(updated: ProjectEntity) {
        draft = updated
        onUpdateProject(updated)
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            Surface(color = MaterialTheme.colorScheme.surface) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            onUpdateProject(draft)
                            onBack()
                        },
                        modifier = Modifier.testTag("publish_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = "Build & Publish", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = draft.name,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = {
                            onUpdateProject(draft)
                            onPreview(draft)
                        },
                        modifier = Modifier.testTag("publish_preview_button")
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = "Preview", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        },
        bottomBar = {
            val hasBlocking = validationIssues.any { it.isBlocking }
            Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 4.dp) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Button(
                        onClick = {
                            val code = versionCodeText.toIntOrNull()?.coerceAtLeast(1) ?: 1
                            onBuild(draft.copy(versionCode = code))
                        },
                        enabled = !hasBlocking,
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .widthIn(max = 640.dp)
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("publish_build_button")
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (hasBlocking) "Fix Blocking Errors to Build" else "Build Signed Package",
                            style = MaterialTheme.typography.titleMedium
                        )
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
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 700.dp),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Pre-Build Validation Status Card
                item {
                    val blocking = validationIssues.filter { it.isBlocking }
                    val color = when {
                        blocking.isNotEmpty() -> ZenixCrimson
                        validationIssues.isNotEmpty() -> ZenixAmber
                        else -> ZenixEmerald
                    }
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = color.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, color.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(
                                    imageVector = if (blocking.isNotEmpty()) Icons.Default.ErrorOutline else Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = color,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = if (validationIssues.isEmpty()) "Pre-Build Validation Passed" else "Pre-Build Checks (${validationIssues.size})",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = color
                                )
                            }
                            validationIssues.forEach { issue ->
                                Text("• ${issue.message}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }

                // Card 1: App Identity
                item {
                    PublishCard {
                        PublishTextField(
                            label = "Application Name",
                            value = draft.name,
                            onValueChange = { saveDraft(draft.copy(name = it)) },
                            testTag = "publish_app_name_input"
                        )
                        PublishTextField(
                            label = "Package Name",
                            value = draft.packageName,
                            onValueChange = { saveDraft(draft.copy(packageName = it)) },
                            testTag = "publish_package_name_input",
                            trailingIcon = {
                                IconButton(
                                    onClick = {
                                        val slug = draft.name.lowercase()
                                            .replace(Regex("[^a-z0-9]"), "")
                                            .ifEmpty { "webapp" }
                                        saveDraft(draft.copy(packageName = "com.zenix.$slug"))
                                    },
                                    modifier = Modifier.testTag("publish_autogen_package_button")
                                ) {
                                    Icon(Icons.Default.AutoFixHigh, contentDescription = "Auto Generate Package Name", tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                        )
                        PublishTextField(
                            label = "Version Name",
                            value = draft.versionName,
                            onValueChange = { saveDraft(draft.copy(versionName = it)) },
                            testTag = "publish_version_name_input"
                        )
                        PublishTextField(
                            label = "Version Code",
                            value = versionCodeText,
                            onValueChange = { input ->
                                val filtered = input.filter { it.isDigit() }
                                versionCodeText = filtered
                                filtered.toIntOrNull()?.let { code ->
                                    saveDraft(draft.copy(versionCode = code))
                                }
                            },
                            keyboardType = KeyboardType.Number,
                            testTag = "publish_version_code_input"
                        )
                    }
                }

                // Card 2: Window, Rotation & App Theme
                item {
                    PublishCard {
                        PublishTextField(
                            label = "Title Bar Color",
                            value = draft.titleBarColorHex.removePrefix("#"),
                            onValueChange = { raw ->
                                val clean = raw.uppercase().take(6)
                                saveDraft(draft.copy(titleBarColorHex = "#$clean"))
                            },
                            prefix = "#",
                            testTag = "publish_title_color_input",
                            trailingIcon = {
                                IconButton(onClick = { showTitleColorPicker = true }) {
                                    Icon(
                                        Icons.Default.Palette,
                                        contentDescription = "Pick Title Bar Color",
                                        tint = parseColorSafe(draft.titleBarColorHex, MaterialTheme.colorScheme.primary)
                                    )
                                }
                            }
                        )

                        Box(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Text("Screen Rotation", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                Surface(onClick = { rotationMenuExpanded = true }, color = Color.Transparent, modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(selectedRotation.label, style = MaterialTheme.typography.bodyLarge)
                                        Icon(Icons.Default.ArrowDropDown, contentDescription = "Choose Rotation")
                                    }
                                }
                            }
                            DropdownMenu(expanded = rotationMenuExpanded, onDismissRequest = { rotationMenuExpanded = false }) {
                                ScreenRotation.entries.forEach { rot ->
                                    DropdownMenuItem(
                                        text = { Text(rot.label) },
                                        onClick = {
                                            saveDraft(draft.copy(screenRotation = rot.name))
                                            rotationMenuExpanded = false
                                        }
                                    )
                                }
                            }
                        }

                        Text("Generated App Theme", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AppThemeMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = selectedTheme == mode,
                                    onClick = { saveDraft(draft.copy(appThemeMode = mode.name)) },
                                    label = { Text(mode.label, fontSize = 11.sp) }
                                )
                            }
                        }

                        PublishTextField(
                            label = "Homepage",
                            value = draft.homepage,
                            onValueChange = { saveDraft(draft.copy(homepage = it)) },
                            testTag = "publish_homepage_input"
                        )
                    }
                }

                // Card 3: App Icon Studio + Quick Swatches + Gallery Picker
                item {
                    PublishCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Launcher App Icon Studio", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            Text(
                                text = iconConfig.maskShape.label + " • " + iconConfig.sourceMode.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp)
                                .clickable { showIconStudio = true },
                            contentAlignment = Alignment.Center
                        ) {
                            IconConfigPreviewImage(
                                config = iconConfig,
                                galleryFile = customIconFile,
                                size = 76.dp
                            )
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                            IconSwatches.presets.forEach { hex ->
                                val selected = hex.equals(draft.iconColorHex, ignoreCase = true)
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(parseColorSafe(hex))
                                        .then(
                                            if (selected) Modifier.border(2.5.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                            else Modifier
                                        )
                                        .clickable {
                                            val nextCfg = iconConfig.copy(
                                                bgColorHex = hex,
                                                bgColor2Hex = IconStudioConfig.darkenHex(hex)
                                            )
                                            saveDraft(draft.copy(iconColorHex = hex, iconConfigJson = nextCfg.toJson()))
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (selected) {
                                        Icon(Icons.Default.Check, contentDescription = "Selected", tint = Color.White, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { showIconStudio = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("publish_open_icon_studio_button")
                            ) {
                                Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Open Icon Studio", fontSize = 12.sp, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = { iconPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Gallery", fontSize = 12.sp, maxLines = 1)
                            }
                            if (customIconFile != null && customIconFile.exists()) {
                                TextButton(onClick = {
                                    onClearCustomIcon()
                                    val resetCfg = IconStudioConfig(bgColorHex = draft.iconColorHex, bgColor2Hex = IconStudioConfig.darkenHex(draft.iconColorHex))
                                    saveDraft(draft.copy(iconConfigJson = resetCfg.toJson()))
                                    iconRefreshNonce++
                                }) {
                                    Text("Reset", color = ZenixCrimson)
                                }
                            }
                        }
                    }
                }

                // Card 4: Splash Screen Config
                item {
                    PublishCard {
                        Text("Splash Screen", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        OptionSwitchRow("Show Native Splash Overlay", draft.splashEnabled) {
                            saveDraft(draft.copy(splashEnabled = it))
                        }
                        if (draft.splashEnabled) {
                            PublishTextField(
                                label = "Splash Background Hex",
                                value = draft.splashColorHex.removePrefix("#"),
                                onValueChange = { raw -> saveDraft(draft.copy(splashColorHex = "#${raw.uppercase().take(6)}")) },
                                prefix = "#",
                                testTag = "publish_splash_color_input"
                            )
                            Text("Duration: ${draft.splashDurationMs} ms", style = MaterialTheme.typography.labelMedium)
                            Slider(
                                value = draft.splashDurationMs.toFloat(),
                                onValueChange = { saveDraft(draft.copy(splashDurationMs = it.toInt())) },
                                valueRange = 400f..3500f
                            )
                        }
                    }
                }

                // Card 5: Export Format
                item {
                    PublishCard {
                        Text("Export Format", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ExportFormat.entries.forEach { format ->
                                val selected = format == selectedExportFormat
                                Surface(
                                    onClick = { saveDraft(draft.copy(exportFormat = format.name)) },
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                                    border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("export_format_${format.name}")
                                ) {
                                    Box(modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp), contentAlignment = Alignment.Center) {
                                        Text(
                                            text = format.label,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Card 6: Android Manifest Permissions
                item {
                    PublishCard {
                        Text("Android Permissions", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        AvailablePermissions.all.forEach { spec ->
                            val enabled = spec.id in selectedPermissions
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val next = if (enabled) selectedPermissions - spec.id else selectedPermissions + spec.id
                                        saveDraft(draft.copy(permissionsCsv = next.joinToString(",")))
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Checkbox(
                                    checked = enabled,
                                    onCheckedChange = { checked ->
                                        val next = if (checked) selectedPermissions + spec.id else selectedPermissions - spec.id
                                        saveDraft(draft.copy(permissionsCsv = next.joinToString(",")))
                                    }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(spec.label, style = MaterialTheme.typography.bodyMedium)
                                    Text(spec.description, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }

                // Card 7: More Options (WebView Runtime Flags)
                item {
                    PublishCard {
                        Text("WebView Runtime Flags", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        OptionSwitchRow("Fullscreen Mode", draft.fullscreenMode) { saveDraft(draft.copy(fullscreenMode = it)) }
                        OptionSwitchRow("Hide Title Bar", draft.hideTitleBar) { saveDraft(draft.copy(hideTitleBar = it)) }
                        OptionSwitchRow("Allow Long Press", draft.allowLongPress) { saveDraft(draft.copy(allowLongPress = it)) }
                        OptionSwitchRow("Show Loading UI", draft.showLoadingUi) { saveDraft(draft.copy(showLoadingUi = it)) }
                        OptionSwitchRow("Allow Zoom", draft.allowZoom) { saveDraft(draft.copy(allowZoom = it)) }
                        OptionSwitchRow("PC Mode", draft.pcMode) { saveDraft(draft.copy(pcMode = it)) }
                        OptionSwitchRow("Media Autoplay", draft.mediaAutoplay) { saveDraft(draft.copy(mediaAutoplay = it)) }
                        OptionSwitchRow("Swipe to Refresh", draft.swipeToRefresh) { saveDraft(draft.copy(swipeToRefresh = it)) }
                        OptionSwitchRow("External Links in Browser", draft.externalLinksInBrowser) { saveDraft(draft.copy(externalLinksInBrowser = it)) }
                        OptionSwitchRow("Enable JavaScript", draft.enableJavaScript) { saveDraft(draft.copy(enableJavaScript = it)) }
                    }
                }

                item { Spacer(Modifier.height(12.dp)) }
            }
        }
    }

    if (showTitleColorPicker) {
        AlertDialog(
            onDismissRequest = { showTitleColorPicker = false },
            title = { Text("Select Title Bar Color") },
            text = {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    IconSwatches.titleBarPresets.take(4).forEach { hex ->
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(parseColorSafe(hex))
                                .clickable {
                                    saveDraft(draft.copy(titleBarColorHex = hex))
                                    showTitleColorPicker = false
                                }
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showTitleColorPicker = false }) { Text("Done") } }
        )
    }

    if (showIconStudio) {
        IconStudioDialog(
            appName = draft.name,
            initialConfig = iconConfig,
            initialGalleryFile = customIconFile,
            onResetDefault = {
                onClearCustomIcon()
                val defCfg = IconStudioConfig()
                saveDraft(draft.copy(iconColorHex = defCfg.bgColorHex, iconConfigJson = defCfg.toJson()))
                iconRefreshNonce++
            },
            onApply = { newCfg, pickedUri, clearedGallery ->
                if (clearedGallery) {
                    onClearCustomIcon()
                } else if (pickedUri != null) {
                    onPickCustomIcon(pickedUri)
                }
                saveDraft(draft.copy(iconColorHex = newCfg.bgColorHex, iconConfigJson = newCfg.toJson()))
                iconRefreshNonce++
                showIconStudio = false
            },
            onDismiss = { showIconStudio = false }
        )
    }
}

@Composable
private fun PublishCard(content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            content()
        }
    }
}

@Composable
private fun PublishTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    testTag: String,
    prefix: String? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    trailingIcon: (@Composable () -> Unit)? = null
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(text = label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        TextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            prefix = prefix?.let { p -> { Text(p, fontFamily = JetBrainsMonoFontFamily) } },
            trailingIcon = trailingIcon,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent),
            modifier = Modifier.fillMaxWidth().testTag(testTag)
        )
    }
}

@Composable
private fun OptionSwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

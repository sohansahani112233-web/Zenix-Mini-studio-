package com.example.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Html
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Style
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.iconstudio.IconConfigPreviewImage
import com.example.iconstudio.IconStudioConfig
import com.example.iconstudio.IconStudioDialog
import com.example.model.IconSwatches
import com.example.model.ProjectTemplate
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ZenixEmerald

@Composable
fun CreateProjectDialog(
    onDismiss: () -> Unit,
    onCreate: (
        name: String,
        template: ProjectTemplate,
        iconColorHex: String,
        iconConfigJson: String,
        customIconUri: Uri?,
        importedUris: List<Uri>,
        pastedHtmlCode: String?
    ) -> Unit
) {
    var projectName by remember { mutableStateOf("") }
    var selectedTemplate by remember { mutableStateOf(ProjectTemplate.BASE_TEMPLATE) }
    var selectedColorHex by remember { mutableStateOf(IconSwatches.presets.first()) }
    var iconConfig by remember {
        mutableStateOf(
            IconStudioConfig(
                bgColorHex = IconSwatches.presets.first(),
                bgColor2Hex = IconStudioConfig.darkenHex(IconSwatches.presets.first())
            )
        )
    }
    var customIconUri by remember { mutableStateOf<Uri?>(null) }
    var showIconStudio by remember { mutableStateOf(false) }

    var importedUris by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var showPasteHtml by remember { mutableStateOf(false) }
    var pastedHtml by remember { mutableStateOf("") }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            importedUris = uris
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "Create Project",
                    style = MaterialTheme.typography.headlineSmall
                )

                // App Icon Preview + Studio Launcher + Swatches
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "App Icon",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        OutlinedButton(
                            onClick = { showIconStudio = true },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            modifier = Modifier.testTag("create_open_icon_studio_button")
                        ) {
                            Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Icon Studio", fontSize = 11.sp)
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showIconStudio = true },
                        contentAlignment = Alignment.Center
                    ) {
                        IconConfigPreviewImage(
                            config = iconConfig,
                            galleryUri = customIconUri,
                            size = 64.dp
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        IconSwatches.presets.forEach { hex ->
                            val isSelected = hex == selectedColorHex
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(parseColorSafe(hex))
                                    .then(
                                        if (isSelected) {
                                            Modifier.border(2.5.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .clickable {
                                        selectedColorHex = hex
                                        iconConfig = iconConfig.copy(
                                            bgColorHex = hex,
                                            bgColor2Hex = IconStudioConfig.darkenHex(hex)
                                        )
                                    }
                            )
                        }
                    }
                }

                // Project Name Input
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Project Name",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    TextField(
                        value = projectName,
                        onValueChange = { projectName = it },
                        placeholder = { Text("MyWebsite") },
                        singleLine = true,
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("create_project_name_input")
                    )
                }

                // Template Picker (supports HTML+CSS+JS, HTML+CSS, HTML Only, Image Gallery)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Template",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        TextButton(
                            onClick = { showPasteHtml = !showPasteHtml },
                            modifier = Modifier.testTag("toggle_paste_html_button")
                        ) {
                            Text(if (showPasteHtml) "Hide HTML Input" else "Paste HTML")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TemplateOptionCard(
                            title = "HTML+CSS+JS",
                            icon = Icons.Default.Code,
                            selected = selectedTemplate == ProjectTemplate.BASE_TEMPLATE,
                            onClick = { selectedTemplate = ProjectTemplate.BASE_TEMPLATE },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("template_base_card")
                        )
                        TemplateOptionCard(
                            title = "HTML + CSS",
                            icon = Icons.Default.Style,
                            selected = selectedTemplate == ProjectTemplate.HTML_CSS,
                            onClick = { selectedTemplate = ProjectTemplate.HTML_CSS },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("template_html_css_card")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TemplateOptionCard(
                            title = "HTML Only",
                            icon = Icons.Default.Html,
                            selected = selectedTemplate == ProjectTemplate.HTML_ONLY,
                            onClick = { selectedTemplate = ProjectTemplate.HTML_ONLY },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("template_html_only_card")
                        )
                        TemplateOptionCard(
                            title = "Image Gallery",
                            icon = Icons.Default.PhotoLibrary,
                            selected = selectedTemplate == ProjectTemplate.IMAGE_GALLERY,
                            onClick = { selectedTemplate = ProjectTemplate.IMAGE_GALLERY },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("template_gallery_card")
                        )
                    }
                }

                AnimatedVisibility(visible = showPasteHtml) {
                    OutlinedTextField(
                        value = pastedHtml,
                        onValueChange = { pastedHtml = it },
                        label = { Text("Paste HTML / HTML+CSS / HTML+CSS+JS") },
                        placeholder = { Text("<!DOCTYPE html><html>...</html>") },
                        textStyle = TextStyle(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 12.sp
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 110.dp, max = 180.dp)
                            .testTag("paste_html_input")
                    )
                }

                if (importedUris.isNotEmpty()) {
                    Text(
                        text = "${importedUris.size} file(s) / .zip queued to import",
                        style = MaterialTheme.typography.bodySmall,
                        color = ZenixEmerald,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                // Bottom Actions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = { filePicker.launch(arrayOf("*/*")) },
                        modifier = Modifier.testTag("import_files_button")
                    ) {
                        Text(
                            text = "IMPORT FILES / ZIP",
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Button(
                        onClick = {
                            onCreate(
                                projectName.ifBlank { "MyWebsite" },
                                selectedTemplate,
                                selectedColorHex,
                                iconConfig.toJson(),
                                customIconUri,
                                importedUris,
                                pastedHtml.takeIf { showPasteHtml && it.isNotBlank() }
                            )
                        },
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.testTag("create_project_confirm_button")
                    ) {
                        Text(
                            text = "Create",
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                    }
                }
            }
        }
    }

    if (showIconStudio) {
        IconStudioDialog(
            appName = projectName.ifBlank { "MyWebsite" },
            initialConfig = iconConfig,
            initialGalleryUri = customIconUri,
            onResetDefault = {
                val defaultHex = IconSwatches.presets.first()
                selectedColorHex = defaultHex
                customIconUri = null
                iconConfig = IconStudioConfig(
                    bgColorHex = defaultHex,
                    bgColor2Hex = IconStudioConfig.darkenHex(defaultHex)
                )
            },
            onApply = { updatedCfg, pickedUri, clearedGallery ->
                iconConfig = updatedCfg
                selectedColorHex = updatedCfg.bgColorHex
                if (clearedGallery) {
                    customIconUri = null
                } else if (pickedUri != null) {
                    customIconUri = pickedUri
                }
                showIconStudio = false
            },
            onDismiss = { showIconStudio = false }
        )
    }
}

@Composable
private fun TemplateOptionCard(
    title: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
        },
        border = if (selected) {
            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        } else {
            null
        },
        modifier = modifier
    ) {
        Box(modifier = Modifier.padding(10.dp)) {
            if (selected) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = "Selected",
                    tint = ZenixEmerald,
                    modifier = Modifier
                        .size(18.dp)
                        .align(Alignment.TopEnd)
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

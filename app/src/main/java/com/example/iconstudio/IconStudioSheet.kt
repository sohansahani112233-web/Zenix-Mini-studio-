package com.example.iconstudio

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.components.parseColorSafe
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ZenixCrimson
import com.example.ui.theme.ZenixEmerald
import java.io.File

@Composable
fun IconConfigPreviewImage(
    config: IconStudioConfig,
    galleryFile: File? = null,
    galleryUri: Uri? = null,
    size: Dp = 56.dp,
    monochromePreview: Boolean = false,
    maskOverride: LauncherMaskShape? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val decodeTargetPx = if (size <= 48.dp) 160 else 256
    val renderPx = if (size <= 48.dp) 128 else 192
    val galleryBitmap = remember(galleryFile?.absolutePath, galleryFile?.lastModified(), galleryUri, decodeTargetPx) {
        when {
            galleryUri != null -> IconStudioEngine.decodeSampledBitmapFromUri(context, galleryUri, decodeTargetPx)
            galleryFile != null && galleryFile.exists() -> IconStudioEngine.decodeSampledBitmap(galleryFile, decodeTargetPx)
            else -> null
        }
    }
    val rendered = remember(config, galleryBitmap, monochromePreview, maskOverride, renderPx) {
        IconStudioEngine.renderPreviewBitmap(
            config = config,
            galleryBitmap = galleryBitmap,
            sizePx = renderPx,
            monochromePreview = monochromePreview,
            maskOverride = maskOverride
        ).asImageBitmap()
    }
    Image(
        bitmap = rendered,
        contentDescription = "App Icon Preview",
        modifier = modifier.size(size)
    )
}

@Composable
fun IconStudioDialog(
    appName: String,
    initialConfig: IconStudioConfig,
    initialGalleryFile: File? = null,
    initialGalleryUri: Uri? = null,
    onResetDefault: () -> Unit,
    onApply: (config: IconStudioConfig, pickedGalleryUri: Uri?, clearedGallery: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var draft by remember(initialConfig) { mutableStateOf(initialConfig) }
    var activeGalleryUri by remember(initialGalleryUri) { mutableStateOf(initialGalleryUri) }
    var galleryCleared by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableIntStateOf(0) } // 0=Preview, 1=Library, 2=Gallery, 3=Customize

    val activeGalleryBitmap = remember(
        activeGalleryUri,
        initialGalleryFile?.absolutePath,
        initialGalleryFile?.lastModified(),
        galleryCleared
    ) {
        if (galleryCleared) null
        else if (activeGalleryUri != null) IconStudioEngine.decodeSampledBitmapFromUri(context, activeGalleryUri!!, 512)
        else if (initialGalleryFile != null && initialGalleryFile.exists()) IconStudioEngine.decodeSampledBitmap(initialGalleryFile, 512)
        else null
    }

    DisposableEffect(activeGalleryBitmap) {
        onDispose {
            activeGalleryBitmap?.let { bmp ->
                if (!bmp.isRecycled) bmp.recycle()
            }
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            activeGalleryUri = uri
            galleryCleared = false
            draft = draft.withCleanGalleryDefaults()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Scaffold(
                topBar = {
                    Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 3.dp) {
                        Column {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(onClick = onDismiss, modifier = Modifier.testTag("icon_studio_close")) {
                                    Icon(Icons.Default.Close, contentDescription = "Close Icon Studio")
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Launcher Icon Studio", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        text = "${appName.ifBlank { "MyWebsite" }} • Adaptive + Monochrome",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                TextButton(
                                    onClick = {
                                        draft = IconStudioConfig()
                                        activeGalleryUri = null
                                        galleryCleared = true
                                        onResetDefault()
                                    }
                                ) {
                                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Reset")
                                }
                                Button(
                                    onClick = { onApply(draft, activeGalleryUri, galleryCleared) },
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                    modifier = Modifier.testTag("icon_studio_apply_button")
                                ) {
                                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Apply")
                                }
                            }

                            TabRow(selectedTabIndex = selectedTab) {
                                Tab(
                                    selected = selectedTab == 0,
                                    onClick = { selectedTab = 0 },
                                    text = { Text("Preview", fontSize = 11.sp, maxLines = 1) },
                                    icon = { Icon(Icons.Default.PhoneAndroid, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                )
                                Tab(
                                    selected = selectedTab == 1,
                                    onClick = { selectedTab = 1 },
                                    text = { Text("Library", fontSize = 11.sp, maxLines = 1) },
                                    icon = { Icon(Icons.Default.Apps, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                )
                                Tab(
                                    selected = selectedTab == 2,
                                    onClick = { selectedTab = 2 },
                                    text = { Text("Gallery", fontSize = 11.sp, maxLines = 1) },
                                    icon = { Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                )
                                Tab(
                                    selected = selectedTab == 3,
                                    onClick = { selectedTab = 3 },
                                    text = { Text("Style", fontSize = 11.sp, maxLines = 1) },
                                    icon = { Icon(Icons.Default.Palette, contentDescription = null, modifier = Modifier.size(16.dp)) }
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
                            .widthIn(max = 720.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        when (selectedTab) {
                            0 -> item {
                                LauncherPreviewTab(
                                    appName = appName.ifBlank { "MyWebsite" },
                                    initialConfig = initialConfig,
                                    draft = draft,
                                    galleryBitmap = activeGalleryBitmap,
                                    onMaskChange = { draft = draft.copy(maskShape = it) }
                                )
                            }
                            1 -> item {
                                LibraryPickerTab(
                                    draft = draft,
                                    onSelectSpec = { spec ->
                                        draft = draft.copy(
                                            sourceMode = IconSourceMode.LIBRARY,
                                            category = spec.category,
                                            libraryIconId = spec.id,
                                            bgColorHex = spec.defaultBg1,
                                            bgColor2Hex = spec.defaultBg2
                                        )
                                    }
                                )
                            }
                            2 -> item {
                                GalleryImportTab(
                                    draft = draft,
                                    galleryBitmap = activeGalleryBitmap,
                                    onPickGallery = {
                                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                    },
                                    onClearGallery = {
                                        activeGalleryUri = null
                                        galleryCleared = true
                                        draft = draft.copy(sourceMode = IconSourceMode.LIBRARY)
                                    },
                                    onDraftChange = { draft = it }
                                )
                            }
                            3 -> item {
                                StyleCustomizeTab(
                                    draft = draft,
                                    galleryBitmap = activeGalleryBitmap,
                                    onDraftChange = { draft = it }
                                )
                            }
                        }
                        item { Spacer(Modifier.height(16.dp)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun LauncherPreviewTab(
    appName: String,
    initialConfig: IconStudioConfig,
    draft: IconStudioConfig,
    galleryBitmap: Bitmap?,
    onMaskChange: (LauncherMaskShape) -> Unit
) {
    var darkWallpaper by remember { mutableStateOf(true) }
    var themedMonochrome by remember { mutableStateOf(false) }
    var showBeforeAfter by remember { mutableStateOf(false) }
    var iconSizeDp by remember { mutableIntStateOf(56) } // 44=Small, 56=Normal, 66=Large

    val currentIconBmp = remember(draft, galleryBitmap, themedMonochrome, draft.maskShape) {
        IconStudioEngine.renderPreviewBitmap(
            config = draft,
            galleryBitmap = galleryBitmap,
            sizePx = 192,
            monochromePreview = themedMonochrome
        ).asImageBitmap()
    }
    val beforeIconBmp = remember(initialConfig, themedMonochrome) {
        IconStudioEngine.renderPreviewBitmap(
            config = initialConfig,
            galleryBitmap = null,
            sizePx = 144,
            monochromePreview = themedMonochrome
        ).asImageBitmap()
    }

    val companionIcons = remember(themedMonochrome, draft.maskShape) {
        listOf(
            "Browser" to IconStudioConfig(libraryIconId = "web_globe", bgColorHex = "#0EA5E9", bgColor2Hex = "#0369A1", maskShape = draft.maskShape),
            "Notes" to IconStudioConfig(libraryIconId = "edu_check", bgColorHex = "#059669", bgColor2Hex = "#064E3B", maskShape = draft.maskShape),
            "Music" to IconStudioConfig(libraryIconId = "music_note", bgColorHex = "#DB2777", bgColor2Hex = "#831843", maskShape = draft.maskShape),
            "Clock" to IconStudioConfig(libraryIconId = "util_gauge", bgColorHex = "#D97706", bgColor2Hex = "#78350F", maskShape = draft.maskShape),
            "Files" to IconStudioConfig(libraryIconId = "sys_grid", bgColorHex = "#475569", bgColor2Hex = "#1E293B", maskShape = draft.maskShape),
            "Media" to IconStudioConfig(libraryIconId = "vid_play", bgColorHex = "#DC2626", bgColor2Hex = "#7F1D1D", maskShape = draft.maskShape),
            "Tools" to IconStudioConfig(libraryIconId = "dev_terminal", bgColorHex = "#334155", bgColor2Hex = "#0F172A", maskShape = draft.maskShape)
        ).map { (label, cfg) ->
            label to IconStudioEngine.renderPreviewBitmap(cfg, null, 128, themedMonochrome).asImageBitmap()
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Wallpaper & Theme Quick Controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = darkWallpaper,
                onClick = { darkWallpaper = !darkWallpaper },
                label = { Text(if (darkWallpaper) "Dark Wallpaper" else "Light Wallpaper", fontSize = 11.sp) },
                leadingIcon = {
                    Icon(
                        imageVector = if (darkWallpaper) Icons.Default.DarkMode else Icons.Default.LightMode,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp)
                    )
                }
            )
            FilterChip(
                selected = themedMonochrome,
                onClick = { themedMonochrome = !themedMonochrome },
                label = { Text(if (themedMonochrome) "Themed / Monochrome" else "Standard Colors", fontSize = 11.sp) },
                leadingIcon = { Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(15.dp)) }
            )
            FilterChip(
                selected = showBeforeAfter,
                onClick = { showBeforeAfter = !showBeforeAfter },
                label = { Text("Before / After", fontSize = 11.sp) },
                leadingIcon = { Icon(Icons.Default.Compare, contentDescription = null, modifier = Modifier.size(15.dp)) }
            )
        }

        // Realistic Android Launcher Mockup
        val wallpaperBrush = if (darkWallpaper) {
            Brush.verticalGradient(listOf(Color(0xFF0A1328), Color(0xFF172554), Color(0xFF090F1D)))
        } else {
            Brush.verticalGradient(listOf(Color(0xFFDBEAFE), Color(0xFFE0E7FF), Color(0xFFF1F5F9)))
        }
        val labelColor = if (darkWallpaper) Color.White else Color(0xFF0F172A)

        Surface(
            shape = RoundedCornerShape(26.dp),
            border = BorderStroke(2.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(wallpaperBrush)
                    .padding(horizontal = 16.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                // Status clock bar mockup
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("12:30", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = labelColor)
                    Text(
                        text = if (themedMonochrome) "Material You Monochrome" else "Android Home Grid",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        color = labelColor.copy(alpha = 0.72f)
                    )
                }

                // Row 1: Your App highlighted + 3 system apps
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    LauncherSlot(
                        bitmap = currentIconBmp,
                        label = appName,
                        size = iconSizeDp.dp,
                        textColor = labelColor,
                        highlight = true
                    )
                    companionIcons.take(3).forEach { (name, bmp) ->
                        LauncherSlot(
                            bitmap = bmp,
                            label = name,
                            size = iconSizeDp.dp,
                            textColor = labelColor,
                            highlight = false
                        )
                    }
                }

                // Row 2: 4 contextual apps
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    companionIcons.drop(3).forEach { (name, bmp) ->
                        LauncherSlot(
                            bitmap = bmp,
                            label = name,
                            size = iconSizeDp.dp,
                            textColor = labelColor,
                            highlight = false
                        )
                    }
                }
            }
        }

        // Before / After Comparison
        if (showBeforeAfter) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("BEFORE", fontFamily = JetBrainsMonoFontFamily, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Image(bitmap = beforeIconBmp, contentDescription = "Before Icon", modifier = Modifier.size(64.dp))
                    }
                    Text("→", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("AFTER", fontFamily = JetBrainsMonoFontFamily, fontSize = 10.sp, color = ZenixEmerald, fontWeight = FontWeight.Bold)
                        Image(bitmap = currentIconBmp, contentDescription = "After Icon", modifier = Modifier.size(64.dp))
                    }
                }
            }
        }

        // Mask Shape & Icon Size Controls
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Launcher Mask Shape", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    LauncherMaskShape.entries.forEach { shape ->
                        FilterChip(
                            selected = draft.maskShape == shape,
                            onClick = { onMaskChange(shape) },
                            label = { Text(shape.label, fontSize = 11.sp, maxLines = 1) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Text("Preview Grid Size", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Small" to 44, "Standard" to 56, "Large" to 68).forEach { (label, dpVal) ->
                        FilterChip(
                            selected = iconSizeDp == dpVal,
                            onClick = { iconSizeDp = dpVal },
                            label = { Text(label, fontSize = 11.sp) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LauncherSlot(
    bitmap: ImageBitmap,
    label: String,
    size: Dp,
    textColor: Color,
    highlight: Boolean
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier.width(72.dp)
    ) {
        Box(
            modifier = Modifier
                .then(
                    if (highlight) Modifier.border(1.5.dp, Color(0xFF38BDF8), RoundedCornerShape(18.dp)).padding(3.dp)
                    else Modifier.padding(3.dp)
                )
        ) {
            Image(
                bitmap = bitmap,
                contentDescription = label,
                modifier = Modifier.size(size)
            )
        }
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = if (highlight) FontWeight.Bold else FontWeight.Normal,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun LibraryPickerTab(
    draft: IconStudioConfig,
    onSelectSpec: (BuiltInIconSpec) -> Unit
) {
    var selectedCategory by remember(draft.category) { mutableStateOf(draft.category) }
    val categoryIcons = remember(selectedCategory) { IconLibraryCatalog.byCategory(selectedCategory) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = "12 Categories • ${IconLibraryCatalog.icons.size} Ready-Made Icons",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconCategory.entries.forEach { cat ->
                FilterChip(
                    selected = selectedCategory == cat,
                    onClick = { selectedCategory = cat },
                    label = { Text(cat.label, fontSize = 11.sp) }
                )
            }
        }

        val rows = categoryIcons.chunked(2)
        rows.forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                pair.forEach { spec ->
                    val isSelected = draft.sourceMode == IconSourceMode.LIBRARY && draft.libraryIconId == spec.id
                    val previewBmp = remember(spec.id, draft.maskShape) {
                        val cfg = IconStudioConfig(
                            sourceMode = IconSourceMode.LIBRARY,
                            libraryIconId = spec.id,
                            bgColorHex = spec.defaultBg1,
                            bgColor2Hex = spec.defaultBg2,
                            maskShape = draft.maskShape
                        )
                        IconStudioEngine.renderPreviewBitmap(cfg, null, 128).asImageBitmap()
                    }
                    Surface(
                        onClick = { onSelectSpec(spec) },
                        shape = RoundedCornerShape(18.dp),
                        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                        border = if (isSelected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Image(bitmap = previewBmp, contentDescription = spec.label, modifier = Modifier.size(48.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(spec.label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(spec.category.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                            if (isSelected) {
                                Icon(Icons.Default.Check, contentDescription = "Selected", tint = ZenixEmerald, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun GalleryImportTab(
    draft: IconStudioConfig,
    galleryBitmap: Bitmap?,
    onPickGallery: () -> Unit,
    onClearGallery: () -> Unit,
    onDraftChange: (IconStudioConfig) -> Unit
) {
    val previewBmp = remember(draft, galleryBitmap) {
        IconStudioEngine.renderPreviewBitmap(draft, galleryBitmap, 192).asImageBitmap()
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Image(bitmap = previewBmp, contentDescription = "Gallery Icon Preview", modifier = Modifier.size(96.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onPickGallery,
                        modifier = Modifier.weight(1f).testTag("icon_studio_pick_gallery")
                    ) {
                        Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Pick PNG / JPG / WebP")
                    }
                    if (galleryBitmap != null) {
                        OutlinedButton(onClick = onClearGallery) {
                            Text("Remove", color = ZenixCrimson)
                        }
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Scale, Position & Framing", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    TextButton(
                        onClick = {
                            onDraftChange(
                                draft.copy(
                                    galleryScaleMode = GalleryScaleMode.FILL,
                                    galleryCropZoom = 1.0f,
                                    galleryOffsetX = 0f,
                                    galleryOffsetY = 0f,
                                    paddingPercent = 0f,
                                    galleryRoundedOverlay = false
                                )
                            )
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text("Reset Positioning", fontSize = 11.sp)
                    }
                }

                Text("Image Scale Mode", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    GalleryScaleMode.entries.forEach { mode ->
                        FilterChip(
                            selected = draft.galleryScaleMode == mode,
                            onClick = { onDraftChange(draft.copy(galleryScaleMode = mode)) },
                            label = { Text(mode.label, fontSize = 11.sp) }
                        )
                    }
                }

                LabeledSlider("Zoom (${String.format(java.util.Locale.US, "%.2fx", draft.galleryCropZoom)})", draft.galleryCropZoom, 0.7f..2.6f) {
                    onDraftChange(draft.copy(galleryCropZoom = it))
                }
                LabeledSlider("Edge Padding (${(draft.paddingPercent * 100).toInt()}%)", draft.paddingPercent, 0f..0.34f) {
                    onDraftChange(draft.copy(paddingPercent = it))
                }
                LabeledSlider("Pan Horizontal", draft.galleryOffsetX, -0.4f..0.4f) {
                    onDraftChange(draft.copy(galleryOffsetX = it))
                }
                LabeledSlider("Pan Vertical", draft.galleryOffsetY, -0.4f..0.4f) {
                    onDraftChange(draft.copy(galleryOffsetY = it))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Transparent Background", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = draft.bgStyle == IconBackgroundStyle.TRANSPARENT,
                        onCheckedChange = { trans ->
                            onDraftChange(
                                draft.copy(
                                    bgStyle = if (trans) IconBackgroundStyle.TRANSPARENT else IconBackgroundStyle.LINEAR_GRADIENT
                                )
                            )
                        }
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Rounded Inner Frame", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = draft.galleryRoundedOverlay, onCheckedChange = { onDraftChange(draft.copy(galleryRoundedOverlay = it)) })
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Optional Icon Border", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = draft.borderEnabled,
                        onCheckedChange = { enabled ->
                            onDraftChange(
                                draft.copy(
                                    borderEnabled = enabled,
                                    borderWidthDp = if (enabled && draft.borderWidthDp < 0.5f) 2f else draft.borderWidthDp
                                )
                            )
                        }
                    )
                }
                if (draft.borderEnabled) {
                    LabeledSlider("Border Width (${draft.borderWidthDp.toInt()} dp)", draft.borderWidthDp, 1f..6f) {
                        onDraftChange(draft.copy(borderWidthDp = it))
                    }
                    ColorSwatchStrip(selectedHex = draft.borderColorHex, extra = listOf("#FFFFFF", "#0F172A", "#38BDF8")) {
                        onDraftChange(draft.copy(borderColorHex = it))
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Remove Solid Background", style = MaterialTheme.typography.bodyMedium)
                        Text("Auto-clears uniform corner background color", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = draft.galleryRemoveBg, onCheckedChange = { onDraftChange(draft.copy(galleryRemoveBg = it)) })
                }
                if (draft.galleryRemoveBg) {
                    LabeledSlider("Removal Tolerance (${draft.galleryBgTolerance})", draft.galleryBgTolerance.toFloat(), 12f..96f) {
                        onDraftChange(draft.copy(galleryBgTolerance = it.toInt()))
                    }
                }
            }
        }
    }
}

@Composable
private fun StyleCustomizeTab(
    draft: IconStudioConfig,
    galleryBitmap: Bitmap?,
    onDraftChange: (IconStudioConfig) -> Unit
) {
    val previewBmp = remember(draft, galleryBitmap) {
        IconStudioEngine.renderPreviewBitmap(draft, galleryBitmap, 192).asImageBitmap()
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Live mini header preview
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Image(bitmap = previewBmp, contentDescription = "Live Preview", modifier = Modifier.size(64.dp))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Foreground Source", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = draft.sourceMode == IconSourceMode.LIBRARY,
                            onClick = { onDraftChange(draft.copy(sourceMode = IconSourceMode.LIBRARY)) },
                            label = { Text("Icon", fontSize = 11.sp) }
                        )
                        FilterChip(
                            selected = draft.sourceMode == IconSourceMode.TEXT_LOGO,
                            onClick = { onDraftChange(draft.copy(sourceMode = IconSourceMode.TEXT_LOGO)) },
                            label = { Text("Text", fontSize = 11.sp) },
                            leadingIcon = { Icon(Icons.Default.TextFields, contentDescription = null, modifier = Modifier.size(14.dp)) }
                        )
                        if (galleryBitmap != null) {
                            FilterChip(
                                selected = draft.sourceMode == IconSourceMode.GALLERY,
                                onClick = { onDraftChange(draft.copy(sourceMode = IconSourceMode.GALLERY)) },
                                label = { Text("Photo", fontSize = 11.sp) }
                            )
                        }
                    }
                }
            }
        }

        // Custom Text & Subtitle
        if (draft.sourceMode == IconSourceMode.TEXT_LOGO) {
            Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Custom Logo Text", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    OutlinedTextField(
                        value = draft.customText,
                        onValueChange = { onDraftChange(draft.copy(customText = it.take(5))) },
                        label = { Text("Primary Monogram / Symbol (max 5 chars)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = draft.customSubtitle,
                        onValueChange = { onDraftChange(draft.copy(customSubtitle = it.take(10))) },
                        label = { Text("Optional Badge Subtitle (e.g. ZENIX)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // Background & Colors
        Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Background Style & Colors", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IconBackgroundStyle.entries.forEach { bg ->
                        FilterChip(
                            selected = draft.bgStyle == bg,
                            onClick = { onDraftChange(draft.copy(bgStyle = bg)) },
                            label = { Text(bg.label, fontSize = 11.sp) }
                        )
                    }
                }
                if (draft.bgStyle != IconBackgroundStyle.TRANSPARENT) {
                    Text("Primary Color", style = MaterialTheme.typography.labelMedium)
                    ColorSwatchStrip(selectedHex = draft.bgColorHex) {
                        onDraftChange(draft.copy(bgColorHex = it))
                    }
                    if (draft.bgStyle != IconBackgroundStyle.SOLID) {
                        Text("Gradient Secondary Color", style = MaterialTheme.typography.labelMedium)
                        ColorSwatchStrip(selectedHex = draft.bgColor2Hex) {
                            onDraftChange(draft.copy(bgColor2Hex = it))
                        }
                    }
                }
                Text("Foreground / Glyph Color", style = MaterialTheme.typography.labelMedium)
                ColorSwatchStrip(selectedHex = draft.fgColorHex, extra = listOf("#FFFFFF", "#F8FAFC", "#0F172A", "#38BDF8")) {
                    onDraftChange(draft.copy(fgColorHex = it))
                }
            }
        }

        // Geometry & Effects
        Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Padding, Scale & Effects", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                LabeledSlider("Safe Padding (${(draft.paddingPercent * 100).toInt()}%)", draft.paddingPercent, 0f..0.34f) {
                    onDraftChange(draft.copy(paddingPercent = it))
                }
                LabeledSlider("Foreground Scale (${String.format(java.util.Locale.US, "%.2fx", draft.fgScale)})", draft.fgScale, 0.6f..1.5f) {
                    onDraftChange(draft.copy(fgScale = it))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Enable Icon Border", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = draft.borderEnabled,
                        onCheckedChange = { enabled ->
                            onDraftChange(
                                draft.copy(
                                    borderEnabled = enabled,
                                    borderWidthDp = if (enabled && draft.borderWidthDp < 0.5f) 2f else draft.borderWidthDp
                                )
                            )
                        }
                    )
                }
                if (draft.borderEnabled) {
                    LabeledSlider("Border Width (${draft.borderWidthDp.toInt()} dp)", draft.borderWidthDp, 1f..6f) {
                        onDraftChange(draft.copy(borderWidthDp = it))
                    }
                    ColorSwatchStrip(selectedHex = draft.borderColorHex, extra = listOf("#FFFFFF", "#0F172A", "#38BDF8")) {
                        onDraftChange(draft.copy(borderColorHex = it))
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Subtle Shadow", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = draft.shadowEnabled, onCheckedChange = { onDraftChange(draft.copy(shadowEnabled = it)) })
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("3D Glass Gloss", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = draft.glassHighlight, onCheckedChange = { onDraftChange(draft.copy(glassHighlight = it)) })
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Generate Android Monochrome Layer", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = draft.monochromeEnabled, onCheckedChange = { onDraftChange(draft.copy(monochromeEnabled = it)) })
                }
            }
        }
    }
}

@Composable
private fun ColorSwatchStrip(
    selectedHex: String,
    extra: List<String> = emptyList(),
    onPick: (String) -> Unit
) {
    val colors = remember(extra) { (extra + IconLibraryCatalog.colorSwatches).distinct() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        colors.forEach { hex ->
            val selected = hex.equals(selectedHex, ignoreCase = true)
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(parseColorSafe(hex))
                    .border(
                        width = if (selected) 2.5.dp else 1.dp,
                        color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant,
                        shape = CircleShape
                    )
                    .clickable { onPick(hex) }
            )
        }
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium)
        Slider(value = value.coerceIn(range.start, range.endInclusive), onValueChange = onValueChange, valueRange = range)
    }
}

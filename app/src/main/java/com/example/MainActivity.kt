package com.example

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.credentials.CredentialManager
import com.example.ai.AppCheckCoordinator
import com.example.cloud.GoogleAuthManager
import com.example.ui.ZenixViewModel
import com.example.ui.components.BackupRestoreDialog
import com.example.ui.components.BuildProgressDialog
import com.example.ui.components.CreateProjectDialog
import com.example.ui.components.GoogleCloudBackupDialog
import com.example.ui.components.ZenixInfoDialog
import com.example.ui.screens.BuildsScreen
import com.example.ui.screens.CodeEditorScreen
import com.example.ui.screens.DevToolsScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.InspectorScreen
import com.example.ui.screens.ProjectWorkspaceScreen
import com.example.ui.screens.PublishScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.WebPreviewScreen
import com.example.ui.theme.ZenixWeb2ApkTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch
import java.io.File

object Routes {
    const val HOME = "home"
    const val TOOLS = "tools"
    const val BUILDS = "builds"
    const val INSPECTOR = "inspector"
    const val SETTINGS = "settings"
    const val WORKSPACE = "workspace/{projectId}"
    const val PUBLISH = "publish/{projectId}"
    const val EDITOR = "editor/{projectId}?file={file}&line={line}"
    const val PREVIEW = "preview?projectId={projectId}&url={url}"

    fun workspace(projectId: String) = "workspace/$projectId"
    fun publish(projectId: String) = "publish/$projectId"
    fun editor(projectId: String, file: String, line: Int? = null): String {
        val lineArg = line ?: -1
        return "editor/$projectId?file=${Uri.encode(file)}&line=$lineArg"
    }

    fun previewProject(projectId: String) =
        "preview?projectId=${Uri.encode(projectId)}&url="

    fun previewUrl(url: String) =
        "preview?projectId=&url=${Uri.encode(url)}"
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppCheckCoordinator.configureAppCheck(this, intent)
        enableEdgeToEdge()
        setContent {
            val viewModel: ZenixViewModel = viewModel()
            val settings by viewModel.settings.collectAsStateWithLifecycle()

            ZenixWeb2ApkTheme(darkTheme = settings.darkMode) {
                ZenixAppShell(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        AppCheckCoordinator.configureAppCheck(this, intent)
    }
}

@Composable
fun ZenixAppShell(viewModel: ZenixViewModel) {
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val projects by viewModel.projects.collectAsStateWithLifecycle()
    val builds by viewModel.builds.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val signingSha256 by viewModel.signingSha256.collectAsStateWithLifecycle()
    val urlInput by viewModel.urlInput.collectAsStateWithLifecycle()
    val offlineSnapshot by viewModel.offlineSnapshot.collectAsStateWithLifecycle()
    val isCheckingUrl by viewModel.isCheckingUrl.collectAsStateWithLifecycle()
    val urlCheckResult by viewModel.urlCheckResult.collectAsStateWithLifecycle()
    val buildProgress by viewModel.buildProgress.collectAsStateWithLifecycle()
    val inspectedPackage by viewModel.inspectedPackage.collectAsStateWithLifecycle()
    val isInspecting by viewModel.isInspecting.collectAsStateWithLifecycle()
    val projectFiles by viewModel.projectFiles.collectAsStateWithLifecycle()
    val auditReport by viewModel.auditReport.collectAsStateWithLifecycle()
    val backupInspection by viewModel.backupInspection.collectAsStateWithLifecycle()
    val customIconVersion by viewModel.customIconVersion.collectAsStateWithLifecycle()
    val currentUser by remember { GoogleAuthManager.authStateFlow() }
        .collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)

    var showCreateDialog by remember { mutableStateOf(false) }
    var showInfoDialog by remember { mutableStateOf(false) }
    var showCloudBackupDialog by remember { mutableStateOf(false) }

    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) {
        val credentialManager = CredentialManager.create(context)
        GoogleAuthManager.attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            scope = scope,
            onAuthSuccess = { },
            onUnauthenticated = { }
        )
    }

    LaunchedEffect(Unit) {
        viewModel.toastEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showTopLevelNav = currentRoute == Routes.HOME ||
        currentRoute == Routes.TOOLS ||
        currentRoute == Routes.BUILDS ||
        currentRoute == Routes.INSPECTOR

    fun navigateTopTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 700.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            contentWindowInsets = WindowInsets.systemBars,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (showTopLevelNav && !useRail) {
                    NavigationBar {
                        NavigationBarItem(
                            selected = currentRoute == Routes.HOME,
                            onClick = { navigateTopTab(Routes.HOME) },
                            icon = {
                                Icon(
                                    imageVector = if (currentRoute == Routes.HOME) Icons.Filled.Home else Icons.Outlined.Home,
                                    contentDescription = "Home"
                                )
                            },
                            label = { Text("Home") },
                            modifier = Modifier.testTag("nav_home_tab")
                        )
                        NavigationBarItem(
                            selected = currentRoute == Routes.TOOLS,
                            onClick = { navigateTopTab(Routes.TOOLS) },
                            icon = {
                                Icon(
                                    imageVector = if (currentRoute == Routes.TOOLS) Icons.Filled.Build else Icons.Outlined.Build,
                                    contentDescription = "Tools"
                                )
                            },
                            label = { Text("Tools") },
                            modifier = Modifier.testTag("nav_tools_tab")
                        )
                        NavigationBarItem(
                            selected = currentRoute == Routes.BUILDS,
                            onClick = { navigateTopTab(Routes.BUILDS) },
                            icon = {
                                BadgedBox(
                                    badge = {
                                        if (builds.isNotEmpty()) {
                                            Badge { Text(builds.size.toString()) }
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = if (currentRoute == Routes.BUILDS) Icons.Filled.Inventory2 else Icons.Outlined.Inventory2,
                                        contentDescription = "Builds"
                                    )
                                }
                            },
                            label = { Text("Builds") },
                            modifier = Modifier.testTag("nav_builds_tab")
                        )
                        NavigationBarItem(
                            selected = currentRoute == Routes.INSPECTOR,
                            onClick = { navigateTopTab(Routes.INSPECTOR) },
                            icon = {
                                Icon(
                                    imageVector = if (currentRoute == Routes.INSPECTOR) Icons.Filled.Shield else Icons.Outlined.Shield,
                                    contentDescription = "Inspector"
                                )
                            },
                            label = { Text("Inspector") },
                            modifier = Modifier.testTag("nav_inspector_tab")
                        )
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (showTopLevelNav && useRail) {
                    NavigationRail {
                        NavigationRailItem(
                            selected = currentRoute == Routes.HOME,
                            onClick = { navigateTopTab(Routes.HOME) },
                            icon = { Icon(Icons.Filled.Home, contentDescription = "Home") },
                            label = { Text("Home") }
                        )
                        NavigationRailItem(
                            selected = currentRoute == Routes.TOOLS,
                            onClick = { navigateTopTab(Routes.TOOLS) },
                            icon = { Icon(Icons.Filled.Build, contentDescription = "Tools") },
                            label = { Text("Tools") }
                        )
                        NavigationRailItem(
                            selected = currentRoute == Routes.BUILDS,
                            onClick = { navigateTopTab(Routes.BUILDS) },
                            icon = {
                                BadgedBox(
                                    badge = {
                                        if (builds.isNotEmpty()) {
                                            Badge { Text(builds.size.toString()) }
                                        }
                                    }
                                ) {
                                    Icon(Icons.Filled.Inventory2, contentDescription = "Builds")
                                }
                            },
                            label = { Text("Builds") }
                        )
                        NavigationRailItem(
                            selected = currentRoute == Routes.INSPECTOR,
                            onClick = { navigateTopTab(Routes.INSPECTOR) },
                            icon = { Icon(Icons.Filled.Shield, contentDescription = "Inspector") },
                            label = { Text("Inspector") }
                        )
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    NavHost(
                        navController = navController,
                        startDestination = Routes.HOME
                    ) {
                        composable(Routes.HOME) {
                            HomeScreen(
                                projects = projects,
                                urlInput = urlInput,
                                offlineSnapshot = offlineSnapshot,
                                isCheckingUrl = isCheckingUrl,
                                urlCheckResult = urlCheckResult,
                                currentUser = currentUser,
                                getCustomIconFile = { id -> viewModel.getCustomIconFile(id) },
                                onUrlChange = viewModel::updateUrlInput,
                                onOfflineSnapshotChange = viewModel::setOfflineSnapshot,
                                onCheckUrl = viewModel::checkUrl,
                                onPreviewUrl = {
                                    val normalized = if (urlInput.startsWith("http", true)) urlInput else "https://$urlInput"
                                    navController.navigate(Routes.previewUrl(normalized))
                                },
                                onBuildUrl = {
                                    viewModel.buildWebsiteUrlDirect {
                                        navigateTopTab(Routes.BUILDS)
                                    }
                                },
                                onConfigureUrlPublish = {
                                    viewModel.openUrlInPublish { projectId ->
                                        navController.navigate(Routes.publish(projectId))
                                    }
                                },
                                onOpenCreateDialog = { showCreateDialog = true },
                                onImportBackupZip = viewModel::inspectBackup,
                                onOpenCloudBackup = { showCloudBackupDialog = true },
                                onGoogleSignedIn = { user ->
                                    viewModel.emitToast("Signed in as ${user.email ?: user.displayName ?: "Google user"}")
                                    showCloudBackupDialog = true
                                },
                                onGoogleError = { msg -> viewModel.emitToast(msg) },
                                onOpenProject = { projectId ->
                                    navController.navigate(Routes.workspace(projectId))
                                },
                                onDeleteProject = { viewModel.deleteProject(it.id) },
                                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                                onOpenInfo = { showInfoDialog = true }
                            )
                        }

                        composable(Routes.TOOLS) {
                            DevToolsScreen(
                                onToast = { msg -> viewModel.emitToast(msg) }
                            )
                        }

                        composable(Routes.BUILDS) {
                            BuildsScreen(
                                builds = builds,
                                onEditBuildProject = { projectId ->
                                    navController.navigate(Routes.publish(projectId))
                                },
                                onRetryBuild = { build ->
                                    viewModel.retryBuild(build) {
                                        navigateTopTab(Routes.BUILDS)
                                    }
                                },
                                onDeleteBuild = viewModel::deleteBuild,
                                onExportFile = viewModel::exportBuildFile,
                                onInspectFile = { path ->
                                    viewModel.inspectBuildFile(path) {
                                        navigateTopTab(Routes.INSPECTOR)
                                    }
                                },
                                onToast = { msg -> viewModel.emitToast(msg) }
                            )
                        }

                        composable(Routes.INSPECTOR) {
                            InspectorScreen(
                                projects = projects,
                                auditReport = auditReport,
                                signingSha256 = signingSha256,
                                inspectedPackage = inspectedPackage,
                                isInspecting = isInspecting,
                                onRunProjectAudit = viewModel::runProjectAudit,
                                onJumpToProjectFile = { projectId, relPath, line ->
                                    navController.navigate(Routes.editor(projectId, relPath, line))
                                },
                                onRotateKey = viewModel::rotateSigningKey,
                                onPickPackageUri = viewModel::inspectPickedUri
                            )
                        }

                        composable(Routes.SETTINGS) {
                            SettingsScreen(
                                settings = settings,
                                signingSha256 = signingSha256,
                                projectCount = projects.size,
                                currentUser = currentUser,
                                onBack = { navController.popBackStack() },
                                onDarkModeChange = viewModel::setDarkMode,
                                onEditorAutoSaveChange = viewModel::setEditorAutoSave,
                                onEditorWordWrapChange = viewModel::setEditorWordWrap,
                                onEditorFontSizeChange = viewModel::setEditorFontSize,
                                onClearCache = viewModel::clearCache,
                                onDefaultExportFormatChange = viewModel::setDefaultExportFormat,
                                onRotateKey = viewModel::rotateSigningKey,
                                onExportAllBackup = viewModel::exportAllBackups,
                                onRestoreBackupZip = viewModel::inspectBackup,
                                onGoogleSignedIn = { user ->
                                    viewModel.emitToast("Signed in as ${user.email ?: user.displayName ?: "Google user"}")
                                    showCloudBackupDialog = true
                                },
                                onOpenCloudBackup = { showCloudBackupDialog = true },
                                onGoogleError = { msg -> viewModel.emitToast(msg) },
                                onOpenInspector = {
                                    navController.popBackStack()
                                    navigateTopTab(Routes.INSPECTOR)
                                }
                            )
                        }

                        composable(
                            route = Routes.WORKSPACE,
                            arguments = listOf(navArgument("projectId") { type = NavType.StringType })
                        ) { entry ->
                            val projectId = entry.arguments?.getString("projectId") ?: return@composable
                            val project = projects.find { it.id == projectId }
                            if (project != null) {
                                ProjectWorkspaceScreen(
                                    project = project,
                                    files = projectFiles,
                                    onRefreshFiles = { viewModel.refreshProjectFiles(project) },
                                    onClose = { navController.popBackStack() },
                                    onPublish = { navController.navigate(Routes.publish(project.id)) },
                                    onPreview = { navController.navigate(Routes.previewProject(project.id)) },
                                    onEditFile = { rel, line ->
                                        navController.navigate(Routes.editor(project.id, rel, line))
                                    },
                                    onCreateFile = { name, content, autoLink ->
                                        viewModel.createNewFile(project, name, content, autoLink)
                                    },
                                    onCreateFolder = { folder -> viewModel.createFolder(project, folder) },
                                    onRenameFile = { oldPath, newPath -> viewModel.renameFile(project, oldPath, newPath) },
                                    onDuplicateFile = { rel -> viewModel.duplicateFile(project, rel) },
                                    onImportFiles = { uris -> viewModel.importFiles(project, uris) },
                                    onExportSourceZip = { uri -> viewModel.exportProjectBackup(project, uri, sourceOnly = true) },
                                    onExportBackupZip = { uri -> viewModel.exportProjectBackup(project, uri, sourceOnly = false) },
                                    onSearchProject = { query -> viewModel.searchProject(project.id, query) },
                                    onSetHomepage = { rel ->
                                        viewModel.updateProject(project.copy(homepage = rel))
                                        viewModel.refreshProjectFiles(project.copy(homepage = rel))
                                    },
                                    onDeleteFile = { rel -> viewModel.deleteProjectFile(project, rel) }
                                )
                            }
                        }

                        composable(
                            route = Routes.PUBLISH,
                            arguments = listOf(navArgument("projectId") { type = NavType.StringType })
                        ) { entry ->
                            val projectId = entry.arguments?.getString("projectId") ?: return@composable
                            val project = projects.find { it.id == projectId }
                            if (project != null) {
                                val customIcon = remember(project.id, customIconVersion) {
                                    viewModel.getCustomIconFile(project.id)
                                }
                                val validationIssues = remember(project, projectFiles) {
                                    viewModel.validateProjectForBuild(project)
                                }
                                PublishScreen(
                                    project = project,
                                    customIconFile = customIcon,
                                    validationIssues = validationIssues,
                                    onBack = { navController.popBackStack() },
                                    onPreview = { updated ->
                                        viewModel.updateProject(updated)
                                        navController.navigate(Routes.previewProject(updated.id))
                                    },
                                    onUpdateProject = viewModel::updateProject,
                                    onPickCustomIcon = { uri -> viewModel.saveCustomIcon(project.id, uri) },
                                    onClearCustomIcon = { viewModel.clearCustomIcon(project.id) },
                                    onBuild = { updated ->
                                        viewModel.buildProject(updated) {
                                            navController.popBackStack(Routes.HOME, inclusive = false)
                                            navigateTopTab(Routes.BUILDS)
                                        }
                                    }
                                )
                            }
                        }

                        composable(
                            route = Routes.EDITOR,
                            arguments = listOf(
                                navArgument("projectId") { type = NavType.StringType },
                                navArgument("file") { type = NavType.StringType; defaultValue = "index.html" },
                                navArgument("line") { type = NavType.IntType; defaultValue = -1 }
                            )
                        ) { entry ->
                            val projectId = entry.arguments?.getString("projectId") ?: return@composable
                            val relPath = entry.arguments?.getString("file") ?: "index.html"
                            val lineArg = entry.arguments?.getInt("line") ?: -1
                            CodeEditorScreen(
                                projectId = projectId,
                                initialRelativePath = relPath,
                                initialTargetLine = lineArg.takeIf { it > 0 },
                                repository = viewModel.repository,
                                aiService = viewModel.aiService,
                                appSettings = settings,
                                onBack = { navController.popBackStack() },
                                onPreviewFullscreen = { navController.navigate(Routes.previewProject(projectId)) },
                                onSavedToast = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                            )
                        }

                        composable(
                            route = Routes.PREVIEW,
                            arguments = listOf(
                                navArgument("projectId") { type = NavType.StringType; defaultValue = "" },
                                navArgument("url") { type = NavType.StringType; defaultValue = "" }
                            )
                        ) { entry ->
                            val projectId = entry.arguments?.getString("projectId").orEmpty()
                            val urlArg = entry.arguments?.getString("url").orEmpty()
                            val project = projects.find { it.id == projectId }
                            val target = when {
                                urlArg.isNotBlank() -> urlArg
                                project != null && project.sourceUrl.isNotBlank() && !project.offlineSnapshot -> project.sourceUrl
                                project != null -> {
                                    val wwwDir = viewModel.repository.getProjectWwwDir(project.id)
                                    val entryFile = if (project.homepage.startsWith("http", true)) "index.html" else project.homepage
                                    File(wwwDir, entryFile).absolutePath
                                }
                                else -> "https://example.com"
                            }
                            WebPreviewScreen(
                                title = project?.name ?: "Live Preview",
                                targetUrlOrFile = target,
                                project = project,
                                onClose = { navController.popBackStack() },
                                onAskAiFix = if (project != null) {
                                    { logs ->
                                        val entryFile = if (project.homepage.startsWith("http", true)) "index.html" else project.homepage
                                        navController.navigate(Routes.editor(project.id, entryFile))
                                        val errSummary = logs.lastOrNull { it.level == "ERROR" }?.message ?: "console logs"
                                        viewModel.emitToast("Opened editor for ${project.name} ($errSummary)")
                                    }
                                } else null
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        CreateProjectDialog(
            onDismiss = { showCreateDialog = false },
            onCreate = { name, template, colorHex, iconConfigJson, customIconUri, uris, pastedHtml ->
                showCreateDialog = false
                viewModel.createProject(
                    name = name,
                    template = template,
                    iconColorHex = colorHex,
                    importedUris = uris,
                    pastedHtmlCode = pastedHtml,
                    iconConfigJson = iconConfigJson,
                    customIconUri = customIconUri
                ) { createdId ->
                    navController.navigate(Routes.workspace(createdId))
                }
            }
        )
    }

    if (showCloudBackupDialog) {
        GoogleCloudBackupDialog(
            currentUser = currentUser,
            projects = projects,
            localRepo = viewModel.repository,
            onSignedIn = { },
            onSignedOut = { },
            onProjectRestored = { restored ->
                navController.navigate(Routes.workspace(restored.id))
                showCloudBackupDialog = false
            },
            onToast = { msg -> viewModel.emitToast(msg) },
            onDismiss = { showCloudBackupDialog = false }
        )
    }

    if (showInfoDialog) {
        ZenixInfoDialog(
            sha256 = signingSha256,
            onDismiss = { showInfoDialog = false }
        )
    }

    backupInspection?.let { inspection ->
        val matchingProject = inspection.projectId != null && projects.any { it.id == inspection.projectId }
        BackupRestoreDialog(
            inspection = inspection,
            hasMatchingProject = matchingProject,
            onRestoreAsCopy = {
                viewModel.confirmRestoreBackup(overwriteExistingId = null) { restoredId ->
                    if (restoredId != null) {
                        navController.navigate(Routes.workspace(restoredId))
                    }
                }
            },
            onOverwriteExisting = {
                viewModel.confirmRestoreBackup(overwriteExistingId = inspection.projectId)
            },
            onDismiss = viewModel::dismissBackupDialog
        )
    }

    BuildProgressDialog(state = buildProgress)
}

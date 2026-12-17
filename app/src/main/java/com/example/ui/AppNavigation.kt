package com.example.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Psychology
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.data.AiAdvisorRepository
import com.example.data.DeltaRepository
import com.example.data.PreferencesRepository
import com.example.engine.DeltaPatchEngine
import com.example.engine.PackageScanner
import com.example.engine.RootShellManager
import com.example.engine.StorageManagerHelper
import com.example.firebase.authStateFlow
import com.example.firebase.signOut
import com.example.installer.PackageStreamInstaller
import com.example.ui.screens.AiAdvisorScreen
import com.example.ui.screens.AppsAndPatchScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.GitHubCiScreen
import com.example.ui.viewmodel.AiAdvisorViewModel
import com.example.ui.viewmodel.DeltaViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

private enum class AppDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    DASHBOARD("dashboard", "Beranda", Icons.Rounded.Dashboard, Icons.Outlined.Dashboard),
    APPS("apps", "Aplikasi", Icons.Rounded.Apps, Icons.Outlined.Apps),
    GITHUB_CI("github_ci", "GitHub CI", Icons.Rounded.Code, Icons.Outlined.Code),
    AI_ADVISOR("ai_advisor", "Penasihat", Icons.Rounded.Psychology, Icons.Outlined.Psychology)
}

@Composable
fun AppNavigation(auth: FirebaseAuth = Firebase.auth) {
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser

    if (user == null) {
        AuthScreen(onAuthSuccess = { /* AuthStateListener updates automatically */ })
    } else {
        val uid = user.uid
        key(uid) {
            AuthenticatedShell(
                currentUserId = uid,
                userDisplayName = user.displayName ?: "Pengguna",
                userEmail = user.email ?: uid
            )
        }
    }
}

@Composable
private fun AuthenticatedShell(
    currentUserId: String,
    userDisplayName: String,
    userEmail: String
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val deltaViewModel: DeltaViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                val storageHelper = StorageManagerHelper(app)
                val rootShell = RootShellManager()
                val scanner = PackageScanner(app)
                val deltaEngine = DeltaPatchEngine()
                val installer = PackageStreamInstaller(app, deltaEngine, storageHelper, rootShell)
                DeltaViewModel(
                    appContext = app,
                    currentUserId = currentUserId,
                    repository = DeltaRepository(db),
                    preferencesRepository = PreferencesRepository(app),
                    storageHelper = storageHelper,
                    rootShellManager = rootShell,
                    packageScanner = scanner,
                    deltaEngine = deltaEngine,
                    installer = installer
                )
            }
        }
    )

    val aiViewModel: AiAdvisorViewModel = viewModel(
        key = "ai_$currentUserId",
        factory = viewModelFactory {
            initializer {
                AiAdvisorViewModel(AiAdvisorRepository())
            }
        }
    )

    val channelsState by deltaViewModel.channelsState.collectAsStateWithLifecycle()
    val patchLogsState by deltaViewModel.patchLogsState.collectAsStateWithLifecycle()
    val preferences by deltaViewModel.preferences.collectAsStateWithLifecycle()
    val serviceStatus by deltaViewModel.serviceStatus.collectAsStateWithLifecycle()
    val storageInfo by deltaViewModel.storageInfo.collectAsStateWithLifecycle()
    val rootStatus by deltaViewModel.rootStatus.collectAsStateWithLifecycle()
    val installedApps by deltaViewModel.installedApps.collectAsStateWithLifecycle()
    val isScanningApps by deltaViewModel.isScanningApps.collectAsStateWithLifecycle()
    val patchProgress by deltaViewModel.patchProgress.collectAsStateWithLifecycle()
    val apkBreakdown by deltaViewModel.apkBreakdown.collectAsStateWithLifecycle()
    val statusBanner by deltaViewModel.statusBanner.collectAsStateWithLifecycle()
    val aiState by aiViewModel.uiState.collectAsStateWithLifecycle()

    var canInstallUnknownApps by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.packageManager.canRequestPackageInstalls()
            } else true
        )
    }

    var notificationsGranted by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            } else true
        )
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationsGranted = granted
    }

    val installSettingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            canInstallUnknownApps = context.packageManager.canRequestPackageInstalls()
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(statusBanner) {
        val msg = statusBanner
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            deltaViewModel.clearBanner()
        }
    }

    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    val navigateTo: (AppDestination) -> Unit = { dest ->
        navController.navigate(dest.route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(windowInsets = WindowInsets.navigationBars) {
                        AppDestination.entries.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTo(dest) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag("nav_${dest.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail {
                        AppDestination.entries.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTo(dest) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag("rail_${dest.route}")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    NavHost(
                        navController = navController,
                        startDestination = AppDestination.DASHBOARD.route
                    ) {
                        composable(AppDestination.DASHBOARD.route) {
                            DashboardScreen(
                                userDisplayName = userDisplayName,
                                userEmail = userEmail,
                                storageInfo = storageInfo,
                                rootStatus = rootStatus,
                                preferences = preferences,
                                serviceStatus = serviceStatus,
                                channelsState = channelsState,
                                patchLogsState = patchLogsState,
                                canInstallUnknownApps = canInstallUnknownApps,
                                notificationsGranted = notificationsGranted,
                                onRequestInstallPermission = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                        val intent = Intent(
                                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                            Uri.parse("package:${context.packageName}")
                                        )
                                        installSettingsLauncher.launch(intent)
                                    }
                                },
                                onRequestNotificationPermission = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                },
                                onReclaimStorage = { deltaViewModel.reclaimStorageNow() },
                                onRefreshTelemetry = { deltaViewModel.refreshSystemTelemetry() },
                                onToggleRootSilent = { enabled ->
                                    deltaViewModel.updateInstallPrefs(
                                        preferRootSilent = enabled,
                                        autoTrimCache = preferences.autoTrimCacheBeforePatch
                                    )
                                },
                                onToggleAutoTrim = { enabled ->
                                    deltaViewModel.updateInstallPrefs(
                                        preferRootSilent = preferences.preferRootSilentInstall,
                                        autoTrimCache = enabled
                                    )
                                },
                                onScheduleBackground = { hours, wifi ->
                                    deltaViewModel.updateBackgroundSchedule(hours, wifi)
                                },
                                onRunBackgroundNow = { deltaViewModel.runBackgroundSyncNow() },
                                onStopBackground = { deltaViewModel.stopBackgroundService() },
                                onCheckChannel = { deltaViewModel.checkRemoteManifest(it) },
                                onApplyChannel = { deltaViewModel.applyRemoteDeltaChannel(it) },
                                onDeleteChannel = { deltaViewModel.removeChannel(it) },
                                onSignOut = {
                                    signOut(credentialManager = credentialManager, scope = scope)
                                }
                            )
                        }

                        composable(AppDestination.APPS.route) {
                            AppsAndPatchScreen(
                                installedApps = installedApps,
                                isScanning = isScanningApps,
                                patchProgress = patchProgress,
                                apkBreakdown = apkBreakdown,
                                rootGranted = rootStatus.rootGranted,
                                onScanApps = { includeSys -> deltaViewModel.scanInstalledApps(includeSys) },
                                onInspectApk = { deltaViewModel.inspectApkStructure(it) },
                                onDismissBreakdown = { deltaViewModel.clearApkBreakdown() },
                                onApplyLocalPatch = { app, uri -> deltaViewModel.applyLocalPatchFile(app, uri) },
                                onTrackChannel = { app, url, repo, autoBg, preferRoot ->
                                    deltaViewModel.trackAppChannel(app, url, repo, autoBg, preferRoot)
                                }
                            )
                        }

                        composable(AppDestination.GITHUB_CI.route) {
                            GitHubCiScreen(
                                preferences = preferences,
                                onUpdateCiOptions = { s, d, t, r ->
                                    deltaViewModel.updateCiOptions(s, d, t, r)
                                }
                            )
                        }

                        composable(AppDestination.AI_ADVISOR.route) {
                            AiAdvisorScreen(
                                aiState = aiState,
                                storageInfo = storageInfo,
                                rootStatus = rootStatus,
                                onAskAdvisor = { prompt -> aiViewModel.analyzeQuery(prompt) }
                            )
                        }
                    }
                }
            }
        }
    }
}

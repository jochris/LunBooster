package com.example.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.annotation.DrawableRes
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.ui.components.LunMechaBackdrop
import com.example.ui.screens.BatteryScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.GamesScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.LunBoosterTheme
import com.example.ui.viewmodel.LunBoosterViewModel

const val ROUTE_DASHBOARD = "dashboard"
const val ROUTE_GAMES = "games"
const val ROUTE_BATTERY = "battery"
const val ROUTE_SETTINGS = "settings"

private data class NavDestination(
    val route: String,
    val labelRes: Int,
    @DrawableRes val iconRes: Int,
    val testTag: String
)

private val NAV_DESTINATIONS = listOf(
    NavDestination(
        route = ROUTE_DASHBOARD,
        labelRes = R.string.nav_dashboard,
        iconRes = R.drawable.ic_lun_nav_dashboard,
        testTag = "nav_dashboard"
    ),
    NavDestination(
        route = ROUTE_GAMES,
        labelRes = R.string.nav_games,
        iconRes = R.drawable.ic_lun_nav_games,
        testTag = "nav_games"
    ),
    NavDestination(
        route = ROUTE_BATTERY,
        labelRes = R.string.nav_battery,
        iconRes = R.drawable.ic_lun_nav_battery,
        testTag = "nav_battery"
    ),
    NavDestination(
        route = ROUTE_SETTINGS,
        labelRes = R.string.nav_settings,
        iconRes = R.drawable.ic_lun_nav_settings,
        testTag = "nav_settings"
    )
)

@Composable
fun LunBoosterApp(viewModel: LunBoosterViewModel) {
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
    val history by viewModel.telemetryHistory.collectAsStateWithLifecycle()
    val gameProfiles by viewModel.gameProfiles.collectAsStateWithLifecycle()
    val quickChatApps by viewModel.quickChatApps.collectAsStateWithLifecycle()
    val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
    val recentLogs by viewModel.recentBoostLogs.collectAsStateWithLifecycle()
    val isBoosting by viewModel.isBoosting.collectAsStateWithLifecycle()
    val isFocusModeActive by viewModel.isFocusModeActive.collectAsStateWithLifecycle()
    val isFloatingOverlayActive by viewModel.isFloatingOverlayActive.collectAsStateWithLifecycle()
    val isSmartWatcherActive by viewModel.isSmartWatcherActive.collectAsStateWithLifecycle()
    val activeGamingSession by viewModel.activeGamingSession.collectAsStateWithLifecycle()
    val lastSessionSummary by viewModel.lastSessionSummary.collectAsStateWithLifecycle()
    val permissions by viewModel.permissions.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()
    val availableUpdate by viewModel.availableUpdate.collectAsStateWithLifecycle()
    val isCheckingUpdate by viewModel.isCheckingUpdate.collectAsStateWithLifecycle()
    val customAppIcon by viewModel.customAppIcon.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: ROUTE_DASHBOARD

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted ->
            viewModel.refreshSystemStatus()
            if (granted) {
                viewModel.checkForAppUpdates(userInitiated = false)
            }
        }
    )

    val requestNotificationPermission: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !permissions.hasNotificationPermission) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.setTelemetryPollingActive(true)
                Lifecycle.Event.ON_RESUME -> viewModel.onAppResumed()
                Lifecycle.Event.ON_STOP -> viewModel.setTelemetryPollingActive(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(snackbarMessage) {
        val msg = snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeSnackbar()
    }

    LunBoosterTheme(
        palette = preferences.themePalette,
        darkModeOption = preferences.darkModeOption
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavigationRail = maxWidth >= 600.dp

            val navigateTo: (String) -> Unit = { route ->
                navController.navigate(route) {
                    popUpTo(navController.graph.findStartDestination().id) {
                        saveState = true
                    }
                    launchSingleTop = true
                    restoreState = true
                }
            }

            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                bottomBar = {
                    if (!useNavigationRail) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(1.5.dp)
                                    .background(
                                        Brush.horizontalGradient(
                                            colors = listOf(
                                                Color.Transparent,
                                                MaterialTheme.colorScheme.primary.copy(alpha = 0.75f),
                                                MaterialTheme.colorScheme.secondary.copy(alpha = 0.65f),
                                                Color.Transparent
                                            )
                                        )
                                    )
                            )
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.96f),
                                tonalElevation = 0.dp
                            ) {
                                NAV_DESTINATIONS.forEach { dest ->
                                    val selected = currentRoute == dest.route
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { navigateTo(dest.route) },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                                            selectedTextColor = MaterialTheme.colorScheme.primary,
                                            indicatorColor = MaterialTheme.colorScheme.primary,
                                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                        ),
                                        icon = {
                                            Icon(
                                                painter = painterResource(id = dest.iconRes),
                                                contentDescription = stringResource(dest.labelRes)
                                            )
                                        },
                                        label = {
                                            Text(
                                                text = stringResource(dest.labelRes).uppercase(),
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                letterSpacing = 0.6.sp
                                            )
                                        },
                                        modifier = Modifier.testTag(dest.testTag)
                                    )
                                }
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    LunMechaBackdrop(modifier = Modifier.fillMaxSize())
                    Row(
                        modifier = Modifier.fillMaxSize()
                    ) {
                    if (useNavigationRail) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            NAV_DESTINATIONS.forEach { dest ->
                                val selected = currentRoute == dest.route
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateTo(dest.route) },
                                    icon = {
                                        Icon(
                                            painter = painterResource(id = dest.iconRes),
                                            contentDescription = stringResource(dest.labelRes)
                                        )
                                    },
                                    label = { Text(stringResource(dest.labelRes)) },
                                    modifier = Modifier.testTag(dest.testTag)
                                )
                            }
                        }
                    }

                    NavHost(
                        navController = navController,
                        startDestination = ROUTE_DASHBOARD,
                        modifier = Modifier.weight(1f),
                        enterTransition = { fadeIn(animationSpec = tween(140)) },
                        exitTransition = { fadeOut(animationSpec = tween(110)) },
                        popEnterTransition = { fadeIn(animationSpec = tween(140)) },
                        popExitTransition = { fadeOut(animationSpec = tween(110)) }
                    ) {
                        composable(ROUTE_DASHBOARD) {
                            DashboardScreen(
                                telemetry = telemetry,
                                preferences = preferences,
                                permissions = permissions,
                                gameProfiles = gameProfiles,
                                recentLogs = recentLogs,
                                activeGamingSession = activeGamingSession,
                                isBoosting = isBoosting,
                                isFocusModeActive = isFocusModeActive,
                                isFloatingOverlayActive = isFloatingOverlayActive,
                                isSmartWatcherActive = isSmartWatcherActive,
                                onBoostClick = { viewModel.runBoost("Dashboard") },
                                onCleanCacheClick = { viewModel.cleanCacheOnly() },
                                onOpenStorageSettings = { viewModel.openSystemStorageSettings() },
                                onToggleFocusMode = { viewModel.toggleFocusMode() },
                                onToggleFloatingOverlay = { viewModel.toggleFloatingOverlay() },
                                onToggleAutoDetectGame = { viewModel.toggleAutoDetectGame() },
                                onToggleAutoCache = { viewModel.setAutoCacheCleanOnStart(it) },
                                onQuickLaunchGame = { viewModel.launchGameWithProfile(it) },
                                onNavigateToGames = { navigateTo(ROUTE_GAMES) },
                                onRestoreNormal = { viewModel.restoreNormalMode() },
                                lastSessionSummary = lastSessionSummary,
                                onDismissSessionSummary = { viewModel.dismissSessionSummary() },
                                availableUpdate = availableUpdate,
                                onDownloadUpdate = { viewModel.downloadLatestUpdate() },
                                onDismissUpdate = { viewModel.dismissUpdateBanner() },
                                onRequestFastfetchInfo = { viewModel.getFastfetchInfo() }
                            )
                        }

                        composable(ROUTE_GAMES) {
                            GamesScreen(
                                gameProfiles = gameProfiles,
                                installedApps = installedApps,
                                onAddGame = { viewModel.addAppToGameSpace(it) },
                                onSaveProfile = { viewModel.saveGameProfile(it) },
                                onRemoveProfile = { viewModel.removeGameProfile(it) },
                                onComputeRecommendation = { viewModel.computeRecommendedProfile(it) },
                                onApplyGenrePreset = { profile, preset ->
                                    viewModel.applyGenrePreset(profile, preset)
                                },
                                onLaunchGame = { viewModel.launchGameWithProfile(it) }
                            )
                        }

                        composable(ROUTE_BATTERY) {
                            BatteryScreen(
                                telemetry = telemetry,
                                history = history,
                                preferences = preferences,
                                permissions = permissions,
                                onToggleThermalAlert = { viewModel.setThermalAlertEnabled(it) },
                                onChangeThermalThreshold = { viewModel.setThermalThreshold(it) },
                                onRequestNotificationPermission = requestNotificationPermission
                            )
                        }

                        composable(ROUTE_SETTINGS) {
                            SettingsScreen(
                                preferences = preferences,
                                permissions = permissions,
                                quickChatApps = quickChatApps,
                                installedApps = installedApps,
                                onSelectPalette = { viewModel.setThemePalette(it) },
                                onSelectDarkMode = { viewModel.setDarkModeOption(it) },
                                customAppIcon = customAppIcon,
                                onUploadCustomIcon = { viewModel.uploadCustomAppIcon(it) },
                                onResetCustomIcon = { viewModel.resetCustomAppIcon() },
                                onPinCustomIconShortcut = { viewModel.pinCustomIconShortcut() },
                                onSelectOverlayStyle = { viewModel.setOverlayStyle(it) },
                                onSelectOverlaySide = { viewModel.setOverlaySide(it) },
                                onToggleAutoDetectGame = { viewModel.setAutoDetectGameEnabled(it) },
                                onToggleMiniHud = { viewModel.setMiniHudEnabled(it) },
                                onToggleCrosshair = { viewModel.setCrosshairEnabled(it) },
                                onSelectCrosshairStyle = { viewModel.setCrosshairStyle(it) },
                                onSelectCrosshairColor = { viewModel.setCrosshairColor(it) },
                                onToggleQuickChatApp = { app, enabled ->
                                    viewModel.toggleQuickChatApp(app, enabled)
                                },
                                onAddQuickChatApp = { viewModel.addInstalledAppAsQuickChat(it) },
                                onRemoveQuickChatApp = { viewModel.removeQuickChatApp(it) },
                                onTestLaunchQuickChat = { viewModel.testLaunchQuickChat(it) },
                                onGrantDnd = { viewModel.openDndPermissionSettings() },
                                onGrantOverlay = { viewModel.openOverlayPermissionSettings() },
                                onGrantWriteSettings = { viewModel.openWriteSettingsPermissionSettings() },
                                onGrantUsageStats = { viewModel.openUsageStatsPermissionSettings() },
                                onGrantNotifications = requestNotificationPermission,
                                onOpenFreeformSettings = { viewModel.openDeveloperOptionsForFreeform() },
                                onPinWidget = { viewModel.requestPinHomeWidget() },
                                currentAppVersion = viewModel.currentAppVersion,
                                availableUpdate = availableUpdate,
                                isCheckingUpdate = isCheckingUpdate,
                                onCheckForUpdates = { viewModel.checkForAppUpdates(userInitiated = true) },
                                onDownloadUpdate = { viewModel.downloadLatestUpdate() }
                            )
                        }
                    }
                    }
                }
            }
        }
    }
}

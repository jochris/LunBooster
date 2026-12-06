package com.example.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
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
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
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
import com.example.ui.screens.AdbAdvancedSettingsScreen
import com.example.ui.screens.AdditionalSettingsScreen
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
const val ROUTE_SETTINGS_ADDITIONAL = "settings_additional"
const val ROUTE_SETTINGS_ADB_ADVANCED = "settings_adb_advanced"

@Immutable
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
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: ROUTE_DASHBOARD

    LaunchedEffect(currentRoute) {
        viewModel.setCurrentRoute(currentRoute)
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted ->
            viewModel.refreshSystemStatus()
            if (granted) {
                viewModel.checkForAppUpdates(userInitiated = false)
            }
        }
    )

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = {
            viewModel.refreshSystemStatus()
        }
    )

    val requestNotificationPermission: () -> Unit = remember(notificationPermissionLauncher) {
        {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    val requestAudioPermission: () -> Unit = remember(audioPermissionLauncher) {
        {
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !viewModel.permissions.value.hasNotificationPermission
        ) {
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

    val navigateTo: (String) -> Unit = remember(navController) {
        { route ->
            navController.navigate(route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    val useNavigationRail = LocalConfiguration.current.screenWidthDp >= 600

    LunBoosterTheme(
        palette = preferences.themePalette,
        darkModeOption = preferences.darkModeOption
    ) {
        val topBorderBrush = remember(
            MaterialTheme.colorScheme.primary,
            MaterialTheme.colorScheme.secondary
        ) {
            Brush.horizontalGradient(
                colors = listOf(
                    Color.Transparent,
                    Color(0xFFFF2E55).copy(alpha = 0.75f),
                    Color(0xFF00E5FF).copy(alpha = 0.65f),
                    Color.Transparent
                )
            )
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
                                .background(topBorderBrush)
                        )
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.96f),
                            tonalElevation = 0.dp
                        ) {
                            NAV_DESTINATIONS.forEach { dest ->
                                val selected = if (dest.route == ROUTE_SETTINGS) {
                                    currentRoute == ROUTE_SETTINGS ||
                                        currentRoute == ROUTE_SETTINGS_ADDITIONAL ||
                                        currentRoute == ROUTE_SETTINGS_ADB_ADVANCED
                                } else {
                                    currentRoute == dest.route
                                }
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
                                val selected = if (dest.route == ROUTE_SETTINGS) {
                                    currentRoute == ROUTE_SETTINGS ||
                                        currentRoute == ROUTE_SETTINGS_ADDITIONAL ||
                                        currentRoute == ROUTE_SETTINGS_ADB_ADVANCED
                                } else {
                                    currentRoute == dest.route
                                }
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
                        enterTransition = {
                            val target = targetState.destination.route
                            if (target == ROUTE_SETTINGS_ADDITIONAL || target == ROUTE_SETTINGS_ADB_ADVANCED) {
                                slideIntoContainer(
                                    towards = AnimatedContentTransitionScope.SlideDirection.Start,
                                    animationSpec = tween(220, easing = FastOutSlowInEasing),
                                    initialOffset = { it / 7 }
                                ) + fadeIn(animationSpec = tween(180, easing = LinearOutSlowInEasing))
                            } else {
                                fadeIn(animationSpec = tween(170, easing = LinearOutSlowInEasing)) +
                                    scaleIn(
                                        initialScale = 0.985f,
                                        animationSpec = tween(190, easing = FastOutSlowInEasing)
                                    )
                            }
                        },
                        exitTransition = {
                            val target = targetState.destination.route
                            if (target == ROUTE_SETTINGS_ADDITIONAL || target == ROUTE_SETTINGS_ADB_ADVANCED) {
                                slideOutOfContainer(
                                    towards = AnimatedContentTransitionScope.SlideDirection.Start,
                                    animationSpec = tween(200, easing = FastOutSlowInEasing),
                                    targetOffset = { it / 10 }
                                ) + fadeOut(animationSpec = tween(140))
                            } else {
                                fadeOut(animationSpec = tween(120))
                            }
                        },
                        popEnterTransition = {
                            val initial = initialState.destination.route
                            if (initial == ROUTE_SETTINGS_ADDITIONAL || initial == ROUTE_SETTINGS_ADB_ADVANCED) {
                                slideIntoContainer(
                                    towards = AnimatedContentTransitionScope.SlideDirection.End,
                                    animationSpec = tween(210, easing = FastOutSlowInEasing),
                                    initialOffset = { it / 10 }
                                ) + fadeIn(animationSpec = tween(160, easing = LinearOutSlowInEasing))
                            } else {
                                fadeIn(animationSpec = tween(170, easing = LinearOutSlowInEasing)) +
                                    scaleIn(
                                        initialScale = 0.985f,
                                        animationSpec = tween(190, easing = FastOutSlowInEasing)
                                    )
                            }
                        },
                        popExitTransition = {
                            val initial = initialState.destination.route
                            if (initial == ROUTE_SETTINGS_ADDITIONAL || initial == ROUTE_SETTINGS_ADB_ADVANCED) {
                                slideOutOfContainer(
                                    towards = AnimatedContentTransitionScope.SlideDirection.End,
                                    animationSpec = tween(200, easing = FastOutSlowInEasing),
                                    targetOffset = { it / 7 }
                                ) + fadeOut(animationSpec = tween(140))
                            } else {
                                fadeOut(animationSpec = tween(120)) +
                                    scaleOut(
                                        targetScale = 0.985f,
                                        animationSpec = tween(140)
                                    )
                            }
                        }
                    ) {
                        composable(ROUTE_DASHBOARD) {
                            val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
                            val permissions by viewModel.permissions.collectAsStateWithLifecycle()
                            val gameProfiles by viewModel.gameProfiles.collectAsStateWithLifecycle()
                            val recentLogs by viewModel.recentBoostLogs.collectAsStateWithLifecycle()
                            val activeGamingSession by viewModel.activeGamingSession.collectAsStateWithLifecycle()
                            val isBoosting by viewModel.isBoosting.collectAsStateWithLifecycle()
                            val isFocusModeActive by viewModel.isFocusModeActive.collectAsStateWithLifecycle()
                            val isFloatingOverlayActive by viewModel.isFloatingOverlayActive.collectAsStateWithLifecycle()
                            val isSmartWatcherActive by viewModel.isSmartWatcherActive.collectAsStateWithLifecycle()
                            val lastSessionSummary by viewModel.lastSessionSummary.collectAsStateWithLifecycle()
                            val availableUpdate by viewModel.availableUpdate.collectAsStateWithLifecycle()
                            val forceUpdateInfo by viewModel.forceUpdateInfo.collectAsStateWithLifecycle()
                            val activeNotices by viewModel.activeNotices.collectAsStateWithLifecycle()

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
                                onBoostClick = remember(viewModel) { { viewModel.runBoost("Dashboard") } },
                                onCleanCacheClick = remember(viewModel) { { viewModel.cleanCacheOnly() } },
                                onOpenStorageSettings = remember(viewModel) { { viewModel.openSystemStorageSettings() } },
                                onToggleFocusMode = remember(viewModel) { { viewModel.toggleFocusMode() } },
                                onToggleFloatingOverlay = remember(viewModel) { { viewModel.toggleFloatingOverlay() } },
                                onToggleAutoDetectGame = remember(viewModel) { { viewModel.toggleAutoDetectGame() } },
                                onToggleAutoCache = remember(viewModel) { { viewModel.setAutoCacheCleanOnStart(it) } },
                                onQuickLaunchGame = remember(viewModel) { { viewModel.launchGameWithProfile(it) } },
                                onNavigateToGames = remember(navigateTo) { { navigateTo(ROUTE_GAMES) } },
                                onRestoreNormal = remember(viewModel) { { viewModel.restoreNormalMode() } },
                                lastSessionSummary = lastSessionSummary,
                                onDismissSessionSummary = remember(viewModel) { { viewModel.dismissSessionSummary() } },
                                availableUpdate = availableUpdate,
                                forceUpdateInfo = forceUpdateInfo,
                                activeNotices = activeNotices,
                                onNoticeActionClick = remember(viewModel) { { viewModel.openNoticeAction(it) } },
                                onDismissNotice = remember(viewModel) { { viewModel.dismissNotice(it) } },
                                onDownloadUpdate = remember(viewModel) { { viewModel.downloadLatestUpdate() } },
                                onDismissUpdate = remember(viewModel) { { viewModel.dismissUpdateBanner() } },
                                onRequestFastfetchInfo = remember(viewModel) { { viewModel.getFastfetchInfo() } }
                            )
                        }

                        composable(ROUTE_GAMES) {
                            val gameProfiles by viewModel.gameProfiles.collectAsStateWithLifecycle()
                            val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()

                            GamesScreen(
                                gameProfiles = gameProfiles,
                                installedApps = installedApps,
                                onAddGame = remember(viewModel) { { viewModel.addAppToGameSpace(it) } },
                                onSaveProfile = remember(viewModel) { { viewModel.saveGameProfile(it) } },
                                onRemoveProfile = remember(viewModel) { { viewModel.removeGameProfile(it) } },
                                onComputeRecommendation = remember(viewModel) { { viewModel.computeRecommendedProfile(it) } },
                                onApplyGenrePreset = remember(viewModel) {
                                    { profile, preset -> viewModel.applyGenrePreset(profile, preset) }
                                },
                                onLaunchGame = remember(viewModel) { { viewModel.launchGameWithProfile(it) } }
                            )
                        }

                        composable(ROUTE_BATTERY) {
                            val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
                            val history by viewModel.telemetryHistory.collectAsStateWithLifecycle()
                            val permissions by viewModel.permissions.collectAsStateWithLifecycle()

                            BatteryScreen(
                                telemetry = telemetry,
                                history = history,
                                preferences = preferences,
                                permissions = permissions,
                                onToggleThermalAlert = remember(viewModel) { { viewModel.setThermalAlertEnabled(it) } },
                                onChangeThermalThreshold = remember(viewModel) { { viewModel.setThermalThreshold(it) } },
                                onRequestNotificationPermission = requestNotificationPermission
                            )
                        }

                        composable(ROUTE_SETTINGS) {
                            val permissions by viewModel.permissions.collectAsStateWithLifecycle()
                            val quickChatApps by viewModel.quickChatApps.collectAsStateWithLifecycle()
                            val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
                            val customAppIcon by viewModel.customAppIcon.collectAsStateWithLifecycle()
                            val availableUpdate by viewModel.availableUpdate.collectAsStateWithLifecycle()
                            val isCheckingUpdate by viewModel.isCheckingUpdate.collectAsStateWithLifecycle()
                            val isScreenRecording by viewModel.isScreenRecording.collectAsStateWithLifecycle()
                            val recordingElapsedSeconds by viewModel.recordingElapsedSeconds.collectAsStateWithLifecycle()
                            val recordedVideos by viewModel.recordedVideos.collectAsStateWithLifecycle()
                            val adbRuntimeState by viewModel.adbRuntimeState.collectAsStateWithLifecycle()

                            SettingsScreen(
                                preferences = preferences,
                                permissions = permissions,
                                quickChatApps = quickChatApps,
                                installedApps = installedApps,
                                adbRuntimeState = adbRuntimeState,
                                onOpenAdditionalSettings = remember(navController) {
                                    { navController.navigate(ROUTE_SETTINGS_ADDITIONAL) { launchSingleTop = true } }
                                },
                                onSelectPalette = remember(viewModel) { { viewModel.setThemePalette(it) } },
                                onSelectDarkMode = remember(viewModel) { { viewModel.setDarkModeOption(it) } },
                                customAppIcon = customAppIcon,
                                onUploadCustomIcon = remember(viewModel) { { viewModel.uploadCustomAppIcon(it) } },
                                onResetCustomIcon = remember(viewModel) { { viewModel.resetCustomAppIcon() } },
                                onPinCustomIconShortcut = remember(viewModel) { { viewModel.pinCustomIconShortcut() } },
                                onSelectOverlayStyle = remember(viewModel) { { viewModel.setOverlayStyle(it) } },
                                onSelectOverlaySide = remember(viewModel) { { viewModel.setOverlaySide(it) } },
                                onToggleAutoDetectGame = remember(viewModel) { { viewModel.setAutoDetectGameEnabled(it) } },
                                onToggleMiniHud = remember(viewModel) { { viewModel.setMiniHudEnabled(it) } },
                                onToggleCrosshair = remember(viewModel) { { viewModel.setCrosshairEnabled(it) } },
                                onSelectCrosshairStyle = remember(viewModel) { { viewModel.setCrosshairStyle(it) } },
                                onSelectCrosshairColor = remember(viewModel) { { viewModel.setCrosshairColor(it) } },
                                isScreenRecording = isScreenRecording,
                                recordingElapsedSeconds = recordingElapsedSeconds,
                                recordedVideos = recordedVideos,
                                onToggleRecording = remember(viewModel) { { viewModel.toggleScreenRecording() } },
                                onTakeScreenshot = remember(viewModel) { { viewModel.takeQuickScreenshot() } },
                                onSelectRecorderAudioSource = remember(viewModel) { { viewModel.setRecorderAudioSource(it) } },
                                onChangeRecorderMicGain = remember(viewModel) { { viewModel.setRecorderMicGainPercent(it) } },
                                onSelectRecorderResolution = remember(viewModel) { { viewModel.setRecorderResolution(it) } },
                                onSelectRecorderFps = remember(viewModel) { { viewModel.setRecorderFps(it) } },
                                onSelectRecorderBitrate = remember(viewModel) { { viewModel.setRecorderBitrate(it) } },
                                onRequestAudioPermission = requestAudioPermission,
                                onPlayRecordedVideo = remember(viewModel) { { viewModel.playRecordedVideo(it) } },
                                onShareRecordedVideo = remember(viewModel) { { viewModel.shareRecordedVideo(it) } },
                                onDeleteRecordedVideo = remember(viewModel) { { viewModel.deleteRecordedVideo(it) } },
                                onToggleQuickChatApp = remember(viewModel) {
                                    { app, enabled -> viewModel.toggleQuickChatApp(app, enabled) }
                                },
                                onAddQuickChatApp = remember(viewModel) { { viewModel.addInstalledAppAsQuickChat(it) } },
                                onRemoveQuickChatApp = remember(viewModel) { { viewModel.removeQuickChatApp(it) } },
                                onTestLaunchQuickChat = remember(viewModel) { { viewModel.testLaunchQuickChat(it) } },
                                onGrantDnd = remember(viewModel) { { viewModel.openDndPermissionSettings() } },
                                onGrantOverlay = remember(viewModel) { { viewModel.openOverlayPermissionSettings() } },
                                onGrantWriteSettings = remember(viewModel) { { viewModel.openWriteSettingsPermissionSettings() } },
                                onGrantUsageStats = remember(viewModel) { { viewModel.openUsageStatsPermissionSettings() } },
                                onGrantNotifications = requestNotificationPermission,
                                onOpenFreeformSettings = remember(viewModel) { { viewModel.openDeveloperOptionsForFreeform() } },
                                onPinWidget = remember(viewModel) { { viewModel.requestPinHomeWidget() } },
                                currentAppVersion = viewModel.currentAppVersion,
                                availableUpdate = availableUpdate,
                                isCheckingUpdate = isCheckingUpdate,
                                onCheckForUpdates = remember(viewModel) { { viewModel.checkForAppUpdates(userInitiated = true) } },
                                onDownloadUpdate = remember(viewModel) { { viewModel.downloadLatestUpdate() } }
                            )
                        }

                        composable(ROUTE_SETTINGS_ADDITIONAL) {
                            val adbRuntimeState by viewModel.adbRuntimeState.collectAsStateWithLifecycle()
                            val permissions by viewModel.permissions.collectAsStateWithLifecycle()

                            AdditionalSettingsScreen(
                                preferences = preferences,
                                adbState = adbRuntimeState,
                                peakRefreshRateHz = viewModel.devicePeakRefreshRateHz,
                                hasWriteSettingsPermission = permissions.hasWriteSettingsPermission,
                                onTogglePeakRefreshRateLock = remember(viewModel) {
                                    { viewModel.setNativePeakRefreshRateLock(it) }
                                },
                                onToggleWifiLowLatencyLock = remember(viewModel) {
                                    { viewModel.setNativeWifiLowLatencyLock(it) }
                                },
                                onToggleZeroPollingAutoSleep = remember(viewModel) {
                                    { viewModel.setNativeZeroPollingAutoSleep(it) }
                                },
                                onNavigateBack = remember(navController) { { navController.popBackStack() } },
                                onOpenAdbAdvanced = remember(navController) {
                                    { navController.navigate(ROUTE_SETTINGS_ADB_ADVANCED) { launchSingleTop = true } }
                                }
                            )
                        }

                        composable(ROUTE_SETTINGS_ADB_ADVANCED) {
                            val adbRuntimeState by viewModel.adbRuntimeState.collectAsStateWithLifecycle()

                            AdbAdvancedSettingsScreen(
                                preferences = preferences,
                                adbState = adbRuntimeState,
                                onNavigateBack = remember(navController) { { navController.popBackStack() } },
                                onStartPortDiscovery = remember(viewModel) { { viewModel.startAdbPortDiscovery() } },
                                onStopPortDiscovery = remember(viewModel) { { viewModel.stopAdbPortDiscovery() } },
                                onStartNotificationPairing = remember(viewModel) { { viewModel.startAdbNotificationPairing() } },
                                onCancelPairing = remember(viewModel) { { viewModel.cancelAdbPairing() } },
                                onSubmitManualPairing = remember(viewModel) {
                                    { code, pPort, cPort -> viewModel.submitManualAdbPairing(code, pPort, cPort) }
                                },
                                onDisconnectAdb = remember(viewModel) { { viewModel.disconnectAdbEngine() } },
                                onRunOnDemandAdbNow = remember(viewModel) { { viewModel.runOnDemandAdbBoostNow() } },
                                onToggleAdbEngineEnabled = remember(viewModel) { { viewModel.setAdbEngineEnabled(it) } },
                                onToggleForceStopBackground = remember(viewModel) { { viewModel.setAdbForceStopBackground(it) } },
                                onToggleGameModePerformance = remember(viewModel) { { viewModel.setAdbGameModePerformance(it) } },
                                onToggleTrimSystemCache = remember(viewModel) { { viewModel.setAdbTrimSystemCache(it) } },
                                onToggleCompileSpeedProfile = remember(viewModel) { { viewModel.setAdbCompileSpeedProfile(it) } }
                            )
                        }
                    }
                }
            }
        }
    }
}

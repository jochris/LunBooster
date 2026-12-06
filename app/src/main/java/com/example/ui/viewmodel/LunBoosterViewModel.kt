package com.example.ui.viewmodel

import android.Manifest
import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.local.BoostSessionLogEntity
import com.example.data.local.GameProfileEntity
import com.example.data.local.LunBoosterDatabase
import com.example.data.local.QuickChatAppEntity
import com.example.data.local.UserPreferencesRepository
import com.example.data.model.ActiveGamingSession
import com.example.data.model.AdbEngineRuntimeState
import com.example.data.model.AppIconVariant
import com.example.data.model.AppUpdateInfo
import com.example.data.model.BoostResult
import com.example.data.model.CrosshairColor
import com.example.data.model.CrosshairStyle
import com.example.data.model.DarkModeOption
import com.example.data.model.DeviceFastfetchInfo
import com.example.data.model.GameGenrePreset
import com.example.data.model.GameSessionSummary
import com.example.data.model.InstalledAppInfo
import com.example.data.model.OverlaySide
import com.example.data.model.OverlayStyle
import com.example.data.model.RecordedVideoItem
import com.example.data.model.RecorderAudioSource
import com.example.data.model.RecorderBitrate
import com.example.data.model.RecorderFps
import com.example.data.model.RecorderResolution
import com.example.data.model.RemoteFeedResponse
import com.example.data.model.RemoteNotice
import com.example.data.model.TelemetrySample
import com.example.data.model.TelemetrySnapshot
import com.example.data.model.ThemePalette
import com.example.data.model.UserPreferences
import com.example.data.repository.LunBoosterRepository
import com.example.system.AppUpdateManager
import com.example.system.BoostAndFocusEngine
import com.example.system.FloatingBoosterService
import com.example.system.InternalAdbEngine
import com.example.system.OverlayMediaCaptureEngine
import com.example.system.ScreenCapturePermissionActivity
import com.example.system.SmartGameWatcherService
import com.example.system.SystemTelemetryEngine
import com.example.system.ThermalAlertNotifier
import com.example.system.UpdateCheckResult
import com.example.widget.LunBoosterWidgetProvider
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Immutable
data class PermissionsStatus(
    val hasDndAccess: Boolean = false,
    val hasOverlayPermission: Boolean = false,
    val hasNotificationPermission: Boolean = true,
    val supportsFreeformWindow: Boolean = false,
    val hasWriteSettingsPermission: Boolean = false,
    val hasUsageStatsPermission: Boolean = false,
    val hasRecordAudioPermission: Boolean = false
)

class LunBoosterViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val database = LunBoosterDatabase.getInstance(appContext)
    private val prefsRepo = UserPreferencesRepository(appContext)
    private val repository = LunBoosterRepository(
        gameProfileDao = database.gameProfileDao(),
        quickChatAppDao = database.quickChatAppDao(),
        boostSessionLogDao = database.boostSessionLogDao(),
        preferencesRepository = prefsRepo
    )

    private val telemetryEngine = SystemTelemetryEngine(appContext)
    private val boostEngine = BoostAndFocusEngine(appContext, telemetryEngine)
    private val thermalNotifier = ThermalAlertNotifier(appContext)
    private val appUpdateManager = AppUpdateManager(appContext, thermalNotifier)

    private val _preferences = MutableStateFlow(UserPreferences())
    val preferences: StateFlow<UserPreferences> = _preferences.asStateFlow()

    private fun updatePrefsInstant(
        transform: (UserPreferences) -> UserPreferences,
        persist: suspend () -> Unit
    ) {
        _preferences.value = transform(_preferences.value)
        viewModelScope.launch(Dispatchers.IO) {
            persist()
        }
    }

    val adbRuntimeState: StateFlow<AdbEngineRuntimeState> = InternalAdbEngine.runtimeState

    val gameProfiles: StateFlow<List<GameProfileEntity>> = repository.gameProfiles.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val quickChatApps: StateFlow<List<QuickChatAppEntity>> = repository.quickChatApps.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val recentBoostLogs: StateFlow<List<BoostSessionLogEntity>> = repository.recentBoostLogs.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    private val _telemetry = MutableStateFlow(TelemetrySnapshot())
    val telemetry: StateFlow<TelemetrySnapshot> = _telemetry.asStateFlow()

    private val _telemetryHistory = MutableStateFlow<List<TelemetrySample>>(emptyList())
    val telemetryHistory: StateFlow<List<TelemetrySample>> = _telemetryHistory.asStateFlow()

    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    private val _isBoosting = MutableStateFlow(false)
    val isBoosting: StateFlow<Boolean> = _isBoosting.asStateFlow()

    private val _lastBoostResult = MutableStateFlow<BoostResult?>(null)
    val lastBoostResult: StateFlow<BoostResult?> = _lastBoostResult.asStateFlow()

    private val _isFocusModeActive = MutableStateFlow(false)
    val isFocusModeActive: StateFlow<Boolean> = _isFocusModeActive.asStateFlow()

    val isFloatingOverlayActive: StateFlow<Boolean> = FloatingBoosterService.isRunning

    val isScreenRecording: StateFlow<Boolean> = FloatingBoosterService.isRecording

    val recordingElapsedSeconds: StateFlow<Int> = FloatingBoosterService.recordingElapsedSeconds

    private val _recordedVideos = MutableStateFlow<List<RecordedVideoItem>>(emptyList())
    val recordedVideos: StateFlow<List<RecordedVideoItem>> = _recordedVideos.asStateFlow()

    val isSmartWatcherActive: StateFlow<Boolean> = SmartGameWatcherService.isRunning

    private val _activeGamingSession = MutableStateFlow<ActiveGamingSession?>(null)
    val activeGamingSession: StateFlow<ActiveGamingSession?> = _activeGamingSession.asStateFlow()

    private val _lastSessionSummary = MutableStateFlow<GameSessionSummary?>(null)
    val lastSessionSummary: StateFlow<GameSessionSummary?> = _lastSessionSummary.asStateFlow()

    private val _permissions = MutableStateFlow(PermissionsStatus())
    val permissions: StateFlow<PermissionsStatus> = _permissions.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _availableUpdate = MutableStateFlow<AppUpdateInfo?>(null)
    val availableUpdate: StateFlow<AppUpdateInfo?> = _availableUpdate.asStateFlow()

    private val _forceUpdateInfo = MutableStateFlow<AppUpdateInfo?>(null)
    val forceUpdateInfo: StateFlow<AppUpdateInfo?> = _forceUpdateInfo.asStateFlow()

    private val _remoteNotices = MutableStateFlow<List<RemoteNotice>>(emptyList())

    val activeNotices: StateFlow<List<RemoteNotice>> = combine(
        _remoteNotices,
        preferences
    ) { notices, prefs ->
        val nowMs = System.currentTimeMillis()
        notices.filter { notice ->
            notice.id !in prefs.dismissedNoticeIds &&
                !appUpdateManager.isNoticeExpired(notice.expiresAt, nowMs)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _isCheckingUpdate = MutableStateFlow(false)
    val isCheckingUpdate: StateFlow<Boolean> = _isCheckingUpdate.asStateFlow()

    private val _githubRepo = MutableStateFlow(AppUpdateManager.REMOTE_FEED_LABEL)
    val githubRepo: StateFlow<String> = _githubRepo.asStateFlow()

    private val _syncedReleaseInfo = MutableStateFlow<AppUpdateInfo?>(null)
    val syncedReleaseInfo: StateFlow<AppUpdateInfo?> = _syncedReleaseInfo.asStateFlow()

    private val _updateStatusText = MutableStateFlow<String?>(null)
    val updateStatusText: StateFlow<String?> = _updateStatusText.asStateFlow()

    private val _customAppIcon = MutableStateFlow<Bitmap?>(null)
    val customAppIcon: StateFlow<Bitmap?> = _customAppIcon.asStateFlow()

    val currentAppVersion: String = appUpdateManager.getCurrentVersionName()

    private var telemetryJob: Job? = null
    private var isAppInForeground: Boolean = true
    private var currentActiveRoute: String = "dashboard"
    private var hasLeftAppSinceLaunch: Boolean = false

    init {
        viewModelScope.launch(Dispatchers.IO) {
            repository.userPreferences.collect { loadedPrefs ->
                _preferences.value = loadedPrefs
            }
        }
        viewModelScope.launch {
            isScreenRecording.collect {
                delay(400)
                refreshRecordedVideos()
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            thermalNotifier.ensureChannels()
            runCatching {
                FirebaseMessaging.getInstance().subscribeToTopic("lunbooster_all")
            }
            _permissions.value = readPermissions()
            _isFocusModeActive.value = boostEngine.isFocusModeActive()
            _activeGamingSession.value = boostEngine.getActiveGamingSession()
            boostEngine.consumePendingSessionSummary()?.let {
                _lastSessionSummary.value = it
            }
            _customAppIcon.value = boostEngine.loadCustomAppIconBitmap()
            _recordedVideos.value = OverlayMediaCaptureEngine.queryRecordedVideos(appContext)
            val snapPrefs = repository.getPreferencesSnapshot()
            InternalAdbEngine.syncInitialState(appContext, snapPrefs)
            if (boostEngine.isManualOverlayEnabled() &&
                boostEngine.hasOverlayPermission() &&
                !FloatingBoosterService.isRunning.value
            ) {
                withContext(Dispatchers.Main) {
                    FloatingBoosterService.start(appContext)
                }
            }
            if (snapPrefs.autoDetectGameEnabled &&
                boostEngine.hasUsageStatsPermission() &&
                !SmartGameWatcherService.isRunning.value
            ) {
                withContext(Dispatchers.Main) {
                    SmartGameWatcherService.start(appContext)
                }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            gameProfiles.collect { profiles ->
                com.example.ui.components.AppIconBitmapCache.preloadPackages(
                    appContext,
                    profiles.map { it.packageName }
                )
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            quickChatApps.collect { chats ->
                com.example.ui.components.AppIconBitmapCache.preloadPackages(
                    appContext,
                    chats.map { it.packageName }
                )
            }
        }
        refreshInstalledAppsAndSeed()
        startTelemetryPolling()
        checkForAppUpdates(userInitiated = false)
    }

    private fun readPermissions() = PermissionsStatus(
        hasDndAccess = boostEngine.hasDndPermission(),
        hasOverlayPermission = boostEngine.hasOverlayPermission(),
        hasNotificationPermission = thermalNotifier.hasNotificationPermission(),
        supportsFreeformWindow = boostEngine.supportsFreeformWindows(),
        hasWriteSettingsPermission = boostEngine.hasWriteSettingsPermission(),
        hasUsageStatsPermission = boostEngine.hasUsageStatsPermission(),
        hasRecordAudioPermission = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    )

    fun refreshSystemStatus() {
        viewModelScope.launch(Dispatchers.IO) {
            val perms = readPermissions()
            _permissions.value = perms
            _isFocusModeActive.value = boostEngine.isFocusModeActive()
            _activeGamingSession.value = boostEngine.getActiveGamingSession()
            _recordedVideos.value = OverlayMediaCaptureEngine.queryRecordedVideos(appContext)
            InternalAdbEngine.syncInitialState(appContext, preferences.value)
            boostEngine.consumePendingSessionSummary()?.let {
                _lastSessionSummary.value = it
            }
            if (preferences.value.autoDetectGameEnabled &&
                perms.hasUsageStatsPermission &&
                !SmartGameWatcherService.isRunning.value
            ) {
                withContext(Dispatchers.Main) {
                    SmartGameWatcherService.start(appContext)
                }
            }
        }
    }

    fun getFastfetchInfo(): DeviceFastfetchInfo = telemetryEngine.captureFastfetchInfo()

    fun onAppResumed() {
        viewModelScope.launch(Dispatchers.IO) {
            val perms = readPermissions()
            _permissions.value = perms
            _isFocusModeActive.value = boostEngine.isFocusModeActive()
            val session = boostEngine.getActiveGamingSession()
            _activeGamingSession.value = session
            _recordedVideos.value = OverlayMediaCaptureEngine.queryRecordedVideos(appContext)
            InternalAdbEngine.syncInitialState(appContext, preferences.value)
            boostEngine.consumePendingSessionSummary()?.let {
                _lastSessionSummary.value = it
            }
            if (preferences.value.autoDetectGameEnabled &&
                perms.hasUsageStatsPermission &&
                !SmartGameWatcherService.isRunning.value
            ) {
                withContext(Dispatchers.Main) {
                    SmartGameWatcherService.start(appContext)
                }
            }
            if (hasLeftAppSinceLaunch &&
                session != null &&
                System.currentTimeMillis() - session.startedAtMs >= 8000L
            ) {
                val openedFromOverlay = boostEngine.isOutsideActiveGame()
                if (session.autoRestoreOnReturn && !openedFromOverlay) {
                    hasLeftAppSinceLaunch = false
                    withContext(Dispatchers.Main) {
                        restoreNormalMode(
                            stopOverlay = session.overlayStarted && !boostEngine.isManualOverlayEnabled()
                        )
                    }
                } else {
                    boostEngine.markOutsideActiveGame(true)
                }
            }
        }
    }

    fun setCurrentRoute(route: String) {
        if (currentActiveRoute == route) return
        currentActiveRoute = route
        updateTelemetryPollingState()
    }

    fun setTelemetryPollingActive(active: Boolean) {
        isAppInForeground = active
        if (active) {
            refreshSystemStatus()
        } else {
            if (_activeGamingSession.value != null) {
                hasLeftAppSinceLaunch = true
            }
        }
        updateTelemetryPollingState()
    }

    private fun updateTelemetryPollingState() {
        val shouldPoll = isAppInForeground &&
            (currentActiveRoute == "dashboard" || currentActiveRoute == "battery")
        if (shouldPoll) {
            startTelemetryPolling()
        } else {
            telemetryJob?.cancel()
            telemetryJob = null
        }
    }

    private fun startTelemetryPolling() {
        if (telemetryJob?.isActive == true) return
        telemetryJob = viewModelScope.launch(Dispatchers.IO) {
            var tickCount = 0
            while (isActive) {
                val shouldMeasurePing = (tickCount % 2 == 0)
                tickCount++
                val snap = telemetryEngine.captureSnapshot(measureNetworkPing = shouldMeasurePing)
                _telemetry.value = snap
                val sample = TelemetrySample(
                    timestampMs = System.currentTimeMillis(),
                    ramPercent = snap.ramPercent,
                    tempCelsius = snap.temperatureCelsius,
                    cpuLoadPercent = snap.cpuLoadPercent,
                    powerWatts = snap.batteryPowerWatts
                )
                val currentList = _telemetryHistory.value
                val updated = if (currentList.size >= 24) {
                    currentList.drop(1) + sample
                } else {
                    currentList + sample
                }
                _telemetryHistory.value = updated

                val currentPrefs = preferences.value
                thermalNotifier.evaluateAndNotify(
                    currentTempC = snap.temperatureCelsius,
                    thresholdC = currentPrefs.thermalThresholdCelsius,
                    enabled = currentPrefs.thermalAlertEnabled
                )
                delay(3000)
            }
        }
    }

    private fun refreshInstalledAppsAndSeed() {
        viewModelScope.launch(Dispatchers.IO) {
            val scanned = boostEngine.scanInstalledApps()
            _installedApps.value = scanned

            val detectedGames = scanned.filter { it.isGame }.map { app ->
                boostEngine.recommendProfileForDevice(
                    base = GameProfileEntity(
                        packageName = app.packageName,
                        displayName = app.label
                    ),
                    snapshot = _telemetry.value
                )
            }
            repository.seedDetectedGames(detectedGames)

            val messengers = boostEngine.detectInstalledMessengers(scanned)
            repository.seedQuickChatApps(messengers)

            com.example.ui.components.AppIconBitmapCache.preloadPackages(
                appContext,
                scanned.take(24).map { it.packageName }
            )
        }
    }

    fun runBoost(triggerSource: String = "Dashboard") {
        if (_isBoosting.value) return
        viewModelScope.launch {
            _isBoosting.value = true
            try {
                val currentPrefs = preferences.value
                val cleanCache = currentPrefs.autoCacheCleanOnStart
                val peakHz = boostEngine.getDevicePeakRefreshRateHz()
                val result = boostEngine.performBoost(cleanCache = cleanCache, targetFps = peakHz)

                if (currentPrefs.nativePeakRefreshRateLock && boostEngine.hasWriteSettingsPermission()) {
                    boostEngine.setPeakRefreshRateLock(true)
                }
                if (currentPrefs.nativeWifiLowLatencyLock) {
                    boostEngine.setWifiLowLatencyLock(true)
                }

                val adbResult = if (currentPrefs.adbEngineEnabled && currentPrefs.adbPaired) {
                    val whitelist = quickChatApps.value
                        .filter { it.isEnabled }
                        .map { it.packageName }
                        .toSet()
                    InternalAdbEngine.executeOnDemandOptimization(
                        context = appContext,
                        prefs = currentPrefs,
                        targetGamePackages = gameProfiles.value.map { it.packageName },
                        whitelistedPackages = whitelist
                    )
                } else {
                    null
                }

                _lastBoostResult.value = result
                repository.recordBoostLog(
                    BoostSessionLogEntity(
                        ramFreedMb = result.ramFreedMb,
                        cacheCleanedMb = result.cacheCleanedMb,
                        temperatureBeforeC = result.tempBeforeC,
                        temperatureAfterC = result.tempAfterC,
                        triggerSource = if (adbResult?.executed == true) "$triggerSource + ADB" else triggerSource
                    )
                )
                _telemetry.value = withContext(Dispatchers.IO) {
                    telemetryEngine.captureSnapshot(forceRefreshSlowMetrics = true)
                }
                LunBoosterWidgetProvider.requestRefreshAll(appContext)
                _snackbarMessage.value = if (adbResult?.executed == true && adbResult.summaryText.isNotBlank()) {
                    "${appContext.getString(R.string.boost_summary_format, result.ramFreedMb, result.cacheCleanedMb)} • ${adbResult.summaryText}"
                } else {
                    appContext.getString(
                        R.string.boost_summary_format,
                        result.ramFreedMb,
                        result.cacheCleanedMb
                    )
                }
            } finally {
                _isBoosting.value = false
            }
        }
    }

    fun cleanCacheOnly() {
        viewModelScope.launch {
            val cleaned = boostEngine.cleanAppCache()
            _telemetry.value = withContext(Dispatchers.IO) {
                telemetryEngine.captureSnapshot(forceRefreshSlowMetrics = true)
            }
            _snackbarMessage.value = appContext.getString(R.string.boost_summary_format, 0, cleaned)
        }
    }

    fun openSystemStorageSettings() {
        boostEngine.openSystemStorageSettings()
    }

    fun toggleFocusMode() {
        if (!boostEngine.hasDndPermission()) {
            boostEngine.openDndSettings()
            return
        }
        val target = !_isFocusModeActive.value
        if (boostEngine.setFocusMode(target)) {
            _isFocusModeActive.value = boostEngine.isFocusModeActive()
        }
    }

    fun openDndPermissionSettings() = boostEngine.openDndSettings()

    fun toggleFloatingOverlay() {
        if (!boostEngine.hasOverlayPermission()) {
            boostEngine.openOverlayPermissionSettings()
            return
        }
        if (FloatingBoosterService.isRunning.value) {
            boostEngine.setManualOverlayEnabled(false)
            FloatingBoosterService.stop(appContext)
        } else {
            boostEngine.setManualOverlayEnabled(true)
            FloatingBoosterService.start(appContext)
        }
    }

    fun openOverlayPermissionSettings() = boostEngine.openOverlayPermissionSettings()

    fun openWriteSettingsPermissionSettings() = boostEngine.openWriteSettingsPermissionSettings()

    fun openUsageStatsPermissionSettings() = boostEngine.openUsageStatsPermissionSettings()

    fun toggleAutoDetectGame() {
        val currentlyActive = SmartGameWatcherService.isRunning.value || preferences.value.autoDetectGameEnabled
        setAutoDetectGameEnabled(!currentlyActive)
    }

    fun setAutoDetectGameEnabled(enabled: Boolean) {
        if (enabled && !boostEngine.hasUsageStatsPermission()) {
            updatePrefsInstant(
                transform = { it.copy(autoDetectGameEnabled = true) },
                persist = { repository.setAutoDetectGameEnabled(true) }
            )
            boostEngine.openUsageStatsPermissionSettings()
            return
        }
        updatePrefsInstant(
            transform = { it.copy(autoDetectGameEnabled = enabled) },
            persist = { repository.setAutoDetectGameEnabled(enabled) }
        )
        if (enabled) {
            SmartGameWatcherService.start(appContext)
        } else {
            SmartGameWatcherService.stop(appContext)
        }
    }

    fun openDeveloperOptionsForFreeform() = boostEngine.openDeveloperOptionsForFreeform()

    fun addAppToGameSpace(app: InstalledAppInfo) {
        viewModelScope.launch {
            val recommended = boostEngine.recommendProfileForDevice(
                base = GameProfileEntity(
                    packageName = app.packageName,
                    displayName = app.label
                ),
                snapshot = _telemetry.value
            )
            repository.upsertGameProfile(recommended)
        }
    }

    fun saveGameProfile(profile: GameProfileEntity) {
        viewModelScope.launch {
            repository.upsertGameProfile(profile)
        }
    }

    fun removeGameProfile(packageName: String) {
        viewModelScope.launch {
            repository.deleteGameProfile(packageName)
        }
    }

    fun computeRecommendedProfile(current: GameProfileEntity): GameProfileEntity =
        boostEngine.recommendProfileForDevice(current, _telemetry.value)

    fun applyGenrePreset(current: GameProfileEntity, preset: GameGenrePreset): GameProfileEntity =
        boostEngine.applyGenrePreset(current, preset, _telemetry.value)

    fun dismissSessionSummary() {
        _lastSessionSummary.value = null
    }

    fun restoreNormalMode(stopOverlay: Boolean = true) {
        val summary = boostEngine.buildEndedSessionSummary(_telemetry.value)
        if (summary != null) {
            _lastSessionSummary.value = summary
            viewModelScope.launch {
                repository.recordPlaytimeSession(summary.packageName, summary.durationMinutes)
            }
        }
        val restored = boostEngine.restoreNormalMode(stopOverlay = stopOverlay)
        _activeGamingSession.value = null
        _isFocusModeActive.value = boostEngine.isFocusModeActive()
        hasLeftAppSinceLaunch = false
        if (restored) {
            _snackbarMessage.value = appContext.getString(R.string.restore_normal_done)
        }
    }

    fun launchGameWithProfile(profile: GameProfileEntity) {
        viewModelScope.launch {
            _snackbarMessage.value = appContext.getString(
                R.string.launching_with_boost,
                profile.displayName
            )

            val currentPrefs = preferences.value
            val result = boostEngine.performBoost(
                cleanCache = profile.autoCleanCache,
                targetFps = profile.targetFps
            )
            if (currentPrefs.nativePeakRefreshRateLock && boostEngine.hasWriteSettingsPermission()) {
                boostEngine.setPeakRefreshRateLock(true)
            }
            if (currentPrefs.nativeWifiLowLatencyLock || profile.networkPriorityMonitor) {
                boostEngine.setWifiLowLatencyLock(true)
            }
            if (currentPrefs.adbEngineEnabled && currentPrefs.adbPaired) {
                val whitelist = quickChatApps.value
                    .filter { it.isEnabled }
                    .map { it.packageName }
                    .toSet()
                InternalAdbEngine.executeOnDemandOptimization(
                    context = appContext,
                    prefs = currentPrefs,
                    targetGamePackages = listOf(profile.packageName),
                    whitelistedPackages = whitelist
                )
            }

            repository.recordBoostLog(
                BoostSessionLogEntity(
                    ramFreedMb = result.ramFreedMb,
                    cacheCleanedMb = result.cacheCleanedMb,
                    temperatureBeforeC = result.tempBeforeC,
                    temperatureAfterC = result.tempAfterC,
                    triggerSource = profile.displayName
                )
            )
            repository.markGamePlayed(profile.packageName)

            var dndChanged = false
            if (profile.enableFocusMode && boostEngine.hasDndPermission()) {
                dndChanged = boostEngine.setFocusMode(true)
                _isFocusModeActive.value = boostEngine.isFocusModeActive()
            }

            var syncPaused = false
            if (profile.pauseAutoSync) {
                syncPaused = boostEngine.pauseBackgroundAutoSync()
            }

            var brightnessLocked = false
            if (profile.lockBrightness && boostEngine.hasWriteSettingsPermission()) {
                brightnessLocked = boostEngine.setBrightnessLock(true, profile.targetBrightnessPercent)
            }

            var overlayStarted = false
            if (profile.launchFloatingOverlay && boostEngine.hasOverlayPermission()) {
                FloatingBoosterService.start(appContext)
                overlayStarted = true
            }

            hasLeftAppSinceLaunch = false
            val currentSnapshot = _telemetry.value
            _activeGamingSession.value = boostEngine.beginGamingSession(
                profile = profile,
                dndChanged = dndChanged,
                syncPaused = syncPaused,
                overlayStarted = overlayStarted,
                brightnessLocked = brightnessLocked,
                startTempC = currentSnapshot.temperatureCelsius,
                startBatteryPct = currentSnapshot.batteryPercent,
                ramFreedMb = result.ramFreedMb
            )

            LunBoosterWidgetProvider.requestRefreshAll(appContext)

            boostEngine.launchGame(profile.packageName)
        }
    }

    fun toggleQuickChatApp(app: QuickChatAppEntity, enabled: Boolean) {
        viewModelScope.launch {
            repository.upsertQuickChatApp(app.copy(isEnabled = enabled))
            FloatingBoosterService.refreshStyle(appContext)
        }
    }

    fun addInstalledAppAsQuickChat(app: InstalledAppInfo) {
        viewModelScope.launch {
            val nextOrder = (quickChatApps.value.maxOfOrNull { it.sortOrder } ?: -1) + 1
            repository.upsertQuickChatApp(
                QuickChatAppEntity(
                    packageName = app.packageName,
                    label = app.label,
                    isEnabled = true,
                    sortOrder = nextOrder,
                    preferFreeformWindow = true
                )
            )
            FloatingBoosterService.refreshStyle(appContext)
        }
    }

    fun removeQuickChatApp(packageName: String) {
        viewModelScope.launch {
            repository.removeQuickChatApp(packageName)
            FloatingBoosterService.refreshStyle(appContext)
        }
    }

    fun testLaunchQuickChat(app: QuickChatAppEntity) {
        boostEngine.launchAppInFloatingOrQuickSwitch(app.packageName, app.preferFreeformWindow)
    }

    fun setThemePalette(palette: ThemePalette) {
        if (_preferences.value.themePalette == palette) return
        updatePrefsInstant(
            transform = { it.copy(themePalette = palette) },
            persist = {
                repository.setThemePalette(palette)
                FloatingBoosterService.refreshStyle(appContext)
            }
        )
    }

    fun setDarkModeOption(option: DarkModeOption) {
        if (_preferences.value.darkModeOption == option) return
        updatePrefsInstant(
            transform = { it.copy(darkModeOption = option) },
            persist = { repository.setDarkModeOption(option) }
        )
    }

    fun uploadCustomAppIcon(uri: Uri) {
        viewModelScope.launch {
            val savedBitmap = boostEngine.saveCustomAppIcon(uri)
            if (savedBitmap != null) {
                _customAppIcon.value = savedBitmap
                FloatingBoosterService.refreshStyle(appContext)
                _snackbarMessage.value = appContext.getString(R.string.icon_changed_note)
            } else {
                _snackbarMessage.value = appContext.getString(R.string.icon_upload_failed_note)
            }
        }
    }

    fun resetCustomAppIcon() {
        viewModelScope.launch {
            boostEngine.resetCustomAppIcon()
            _customAppIcon.value = null
            FloatingBoosterService.refreshStyle(appContext)
            _snackbarMessage.value = appContext.getString(R.string.icon_reset_note)
        }
    }

    fun pinCustomIconShortcut() {
        boostEngine.pinCustomAppIconShortcut(_customAppIcon.value)
    }

    fun setOverlayStyle(style: OverlayStyle) {
        updatePrefsInstant(
            transform = { it.copy(overlayStyle = style) },
            persist = {
                repository.setOverlayStyle(style)
                FloatingBoosterService.refreshStyle(appContext)
            }
        )
    }

    fun setOverlaySide(side: OverlaySide) {
        updatePrefsInstant(
            transform = { it.copy(overlaySide = side) },
            persist = {
                repository.setOverlaySide(side)
                FloatingBoosterService.refreshStyle(appContext)
            }
        )
    }

    fun setMiniHudEnabled(enabled: Boolean) {
        if (enabled && !boostEngine.hasOverlayPermission()) {
            boostEngine.openOverlayPermissionSettings()
            return
        }
        updatePrefsInstant(
            transform = { it.copy(miniHudEnabled = enabled) },
            persist = {
                repository.setMiniHudEnabled(enabled)
                if (enabled && boostEngine.hasOverlayPermission() && !FloatingBoosterService.isRunning.value) {
                    withContext(Dispatchers.Main) {
                        FloatingBoosterService.start(appContext)
                    }
                } else {
                    FloatingBoosterService.refreshStyle(appContext)
                }
            }
        )
    }

    fun setCrosshairEnabled(enabled: Boolean) {
        if (enabled && !boostEngine.hasOverlayPermission()) {
            boostEngine.openOverlayPermissionSettings()
            return
        }
        updatePrefsInstant(
            transform = { it.copy(crosshairEnabled = enabled) },
            persist = {
                repository.setCrosshairEnabled(enabled)
                if (enabled && boostEngine.hasOverlayPermission() && !FloatingBoosterService.isRunning.value) {
                    withContext(Dispatchers.Main) {
                        FloatingBoosterService.start(appContext)
                    }
                } else {
                    FloatingBoosterService.refreshStyle(appContext)
                }
            }
        )
    }

    fun setCrosshairStyle(style: CrosshairStyle) {
        updatePrefsInstant(
            transform = { it.copy(crosshairStyle = style) },
            persist = {
                repository.setCrosshairStyle(style)
                FloatingBoosterService.refreshStyle(appContext)
            }
        )
    }

    fun setCrosshairColor(color: CrosshairColor) {
        updatePrefsInstant(
            transform = { it.copy(crosshairColor = color) },
            persist = {
                repository.setCrosshairColor(color)
                FloatingBoosterService.refreshStyle(appContext)
            }
        )
    }

    fun setThermalAlertEnabled(enabled: Boolean) {
        updatePrefsInstant(
            transform = { it.copy(thermalAlertEnabled = enabled) },
            persist = { repository.setThermalAlertEnabled(enabled) }
        )
    }

    fun setThermalThreshold(celsius: Float) {
        updatePrefsInstant(
            transform = { it.copy(thermalThresholdCelsius = celsius) },
            persist = { repository.setThermalThresholdCelsius(celsius) }
        )
    }

    fun setAutoCacheCleanOnStart(enabled: Boolean) {
        updatePrefsInstant(
            transform = { it.copy(autoCacheCleanOnStart = enabled) },
            persist = { repository.setAutoCacheCleanOnStart(enabled) }
        )
    }

    fun setRecorderAudioSource(source: RecorderAudioSource) {
        updatePrefsInstant(
            transform = { it.copy(recorderAudioSource = source) },
            persist = { repository.setRecorderAudioSource(source) }
        )
    }

    fun setRecorderResolution(resolution: RecorderResolution) {
        updatePrefsInstant(
            transform = { it.copy(recorderResolution = resolution) },
            persist = { repository.setRecorderResolution(resolution) }
        )
    }

    fun setRecorderFps(fps: RecorderFps) {
        updatePrefsInstant(
            transform = { it.copy(recorderFps = fps) },
            persist = { repository.setRecorderFps(fps) }
        )
    }

    fun setRecorderBitrate(bitrate: RecorderBitrate) {
        updatePrefsInstant(
            transform = { it.copy(recorderBitrate = bitrate) },
            persist = { repository.setRecorderBitrate(bitrate) }
        )
    }

    fun setRecorderMicGainPercent(gainPercent: Int) {
        updatePrefsInstant(
            transform = { it.copy(recorderMicGainPercent = gainPercent) },
            persist = { repository.setRecorderMicGainPercent(gainPercent) }
        )
    }

    val devicePeakRefreshRateHz: Int = boostEngine.getDevicePeakRefreshRateHz()

    fun setNativePeakRefreshRateLock(enabled: Boolean) {
        if (enabled && !boostEngine.hasWriteSettingsPermission()) {
            boostEngine.openWriteSettingsPermissionSettings()
            return
        }
        updatePrefsInstant(
            transform = { it.copy(nativePeakRefreshRateLock = enabled) },
            persist = {
                repository.setNativePeakRefreshRateLock(enabled)
                boostEngine.setPeakRefreshRateLock(enabled)
            }
        )
    }

    fun setNativeWifiLowLatencyLock(enabled: Boolean) {
        updatePrefsInstant(
            transform = { it.copy(nativeWifiLowLatencyLock = enabled) },
            persist = {
                repository.setNativeWifiLowLatencyLock(enabled)
                boostEngine.setWifiLowLatencyLock(enabled)
            }
        )
    }

    fun setNativeZeroPollingAutoSleep(enabled: Boolean) {
        updatePrefsInstant(
            transform = { it.copy(nativeZeroPollingAutoSleep = enabled) },
            persist = { repository.setNativeZeroPollingAutoSleep(enabled) }
        )
    }

    private fun isAdbConnected(): Boolean {
        return preferences.value.adbPaired ||
            adbRuntimeState.value.status == com.example.data.model.AdbConnectionStatus.CONNECTED_READY
    }

    fun setAdbEngineEnabled(enabled: Boolean) {
        if (!isAdbConnected()) {
            _snackbarMessage.value = appContext.getString(R.string.adb_modules_locked_notice)
            return
        }
        updatePrefsInstant(
            transform = { it.copy(adbEngineEnabled = enabled) },
            persist = { repository.setAdbEngineEnabled(enabled) }
        )
    }

    fun setAdbForceStopBackground(enabled: Boolean) {
        if (!isAdbConnected()) {
            _snackbarMessage.value = appContext.getString(R.string.adb_modules_locked_notice)
            return
        }
        updatePrefsInstant(
            transform = { it.copy(adbForceStopBackground = enabled) },
            persist = { repository.setAdbForceStopBackground(enabled) }
        )
    }

    fun setAdbGameModePerformance(enabled: Boolean) {
        if (!isAdbConnected()) {
            _snackbarMessage.value = appContext.getString(R.string.adb_modules_locked_notice)
            return
        }
        updatePrefsInstant(
            transform = { it.copy(adbGameModePerformance = enabled) },
            persist = { repository.setAdbGameModePerformance(enabled) }
        )
    }

    fun setAdbTrimSystemCache(enabled: Boolean) {
        if (!isAdbConnected()) {
            _snackbarMessage.value = appContext.getString(R.string.adb_modules_locked_notice)
            return
        }
        updatePrefsInstant(
            transform = { it.copy(adbTrimSystemCache = enabled) },
            persist = { repository.setAdbTrimSystemCache(enabled) }
        )
    }

    fun setAdbCompileSpeedProfile(enabled: Boolean) {
        if (!isAdbConnected()) {
            _snackbarMessage.value = appContext.getString(R.string.adb_modules_locked_notice)
            return
        }
        updatePrefsInstant(
            transform = { it.copy(adbCompileSpeedProfile = enabled) },
            persist = { repository.setAdbCompileSpeedProfile(enabled) }
        )
    }

    fun startAdbPortDiscovery() {
        InternalAdbEngine.startPortDiscovery(appContext)
    }

    fun stopAdbPortDiscovery() {
        InternalAdbEngine.stopPortDiscovery(appContext)
    }

    fun startAdbNotificationPairing() {
        InternalAdbEngine.startNotificationPairingFlow(
            context = appContext,
            openDeveloperSettings = true
        )
    }

    fun cancelAdbPairing() {
        InternalAdbEngine.cancelPairingFlow(appContext)
    }

    fun submitManualAdbPairing(
        pairingCode: String,
        pairingPort: Int,
        connectPort: Int
    ) {
        InternalAdbEngine.processPairingInputAsync(
            context = appContext,
            rawInput = pairingCode,
            explicitPairingPort = pairingPort,
            explicitConnectPort = connectPort
        ) { _, message ->
            _snackbarMessage.value = message
        }
    }

    fun disconnectAdbEngine() {
        viewModelScope.launch {
            InternalAdbEngine.disconnectAdbEngine(appContext)
            _snackbarMessage.value = appContext.getString(R.string.adb_status_disconnected_detail)
        }
    }

    fun runOnDemandAdbBoostNow() {
        if (!isAdbConnected()) {
            _snackbarMessage.value = appContext.getString(R.string.adb_modules_locked_notice)
            return
        }
        viewModelScope.launch {
            val currentPrefs = preferences.value
            val whitelist = quickChatApps.value
                .filter { it.isEnabled }
                .map { it.packageName }
                .toSet()
            val batch = InternalAdbEngine.executeOnDemandOptimization(
                context = appContext,
                prefs = currentPrefs,
                targetGamePackages = gameProfiles.value.map { it.packageName },
                whitelistedPackages = whitelist,
                forceRunEvenIfDisabled = true
            )
            if (batch.summaryText.isNotBlank()) {
                _snackbarMessage.value = batch.summaryText
            }
        }
    }

    fun toggleScreenRecording() {
        if (FloatingBoosterService.isRecording.value) {
            FloatingBoosterService.stopActiveRecording(appContext)
            viewModelScope.launch {
                delay(500)
                refreshRecordedVideos()
            }
        } else {
            ScreenCapturePermissionActivity.launch(
                appContext,
                ScreenCapturePermissionActivity.MODE_RECORD
            )
        }
    }

    fun takeQuickScreenshot() {
        ScreenCapturePermissionActivity.launch(
            appContext,
            ScreenCapturePermissionActivity.MODE_SCREENSHOT
        )
    }

    fun refreshRecordedVideos() {
        viewModelScope.launch(Dispatchers.IO) {
            _recordedVideos.value = OverlayMediaCaptureEngine.queryRecordedVideos(appContext)
        }
    }

    fun playRecordedVideo(item: RecordedVideoItem) {
        runCatching {
            val uri = Uri.parse(item.contentUri)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "video/mp4")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            appContext.startActivity(intent)
        }.onFailure {
            _snackbarMessage.value = appContext.getString(R.string.recorder_open_video_error)
        }
    }

    fun shareRecordedVideo(item: RecordedVideoItem) {
        runCatching {
            val uri = Uri.parse(item.contentUri)
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "video/mp4"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(sendIntent, item.displayName).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(chooser)
        }
    }

    fun deleteRecordedVideo(item: RecordedVideoItem) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val uri = Uri.parse(item.contentUri)
                appContext.contentResolver.delete(uri, null, null)
            }
            _recordedVideos.value = OverlayMediaCaptureEngine.queryRecordedVideos(appContext)
        }
    }

    fun requestPinHomeWidget() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val widgetManager = AppWidgetManager.getInstance(appContext)
            if (widgetManager.isRequestPinAppWidgetSupported) {
                val provider = ComponentName(appContext, LunBoosterWidgetProvider::class.java)
                val requested = runCatching {
                    widgetManager.requestPinAppWidget(provider, null, null)
                }.getOrDefault(false)
                if (requested) return
            }
        }
        _snackbarMessage.value = appContext.getString(R.string.pin_widget_manual_hint)
    }

    fun consumeSnackbar() {
        _snackbarMessage.value = null
    }

    fun checkForAppUpdates(userInitiated: Boolean = false) {
        if (_isCheckingUpdate.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _isCheckingUpdate.value = true
            try {
                when (val result = appUpdateManager.checkForUpdatesDetailed(forceNotify = userInitiated)) {
                    is UpdateCheckResult.UpdateAvailable -> {
                        val update = result.info
                        val activeRepo = update.repoSlug.ifBlank { AppUpdateManager.REMOTE_FEED_LABEL }
                        _githubRepo.value = activeRepo
                        _syncedReleaseInfo.value = update
                        _forceUpdateInfo.value = if (result.requiresForceUpdate) update else null

                        if (result.requiresForceUpdate || userInitiated || !appUpdateManager.isVersionDismissed(update.latestVersion)) {
                            _availableUpdate.value = update
                        }

                        processRemoteFeedNotices(result.feed)

                        val foundMsg = appContext.getString(
                            R.string.update_found_toast,
                            update.latestVersion
                        )
                        _updateStatusText.value = foundMsg
                        if (userInitiated) {
                            _snackbarMessage.value = foundMsg
                        }
                    }
                    is UpdateCheckResult.UpToDate -> {
                        _availableUpdate.value = null
                        _forceUpdateInfo.value = null
                        _syncedReleaseInfo.value = result.remoteInfo
                        val activeRepo = result.remoteInfo?.repoSlug?.ifBlank { AppUpdateManager.REMOTE_FEED_LABEL }
                            ?: AppUpdateManager.REMOTE_FEED_LABEL
                        _githubRepo.value = activeRepo

                        processRemoteFeedNotices(result.feed)

                        val msg = appContext.getString(
                            R.string.update_up_to_date,
                            result.currentVersion
                        )
                        _updateStatusText.value = msg
                        if (userInitiated) {
                            _snackbarMessage.value = msg
                        }
                    }
                    is UpdateCheckResult.NoReleaseFound -> {
                        _availableUpdate.value = null
                        _syncedReleaseInfo.value = null
                        val activeRepo = result.repo.ifBlank { AppUpdateManager.REMOTE_FEED_LABEL }
                        _githubRepo.value = activeRepo
                        val msg = appContext.getString(
                            R.string.update_no_releases,
                            currentAppVersion
                        )
                        _updateStatusText.value = msg
                        if (userInitiated) {
                            _snackbarMessage.value = msg
                        }
                    }
                    is UpdateCheckResult.Error -> {
                        val activeRepo = result.repo.ifBlank { AppUpdateManager.REMOTE_FEED_LABEL }
                        _githubRepo.value = activeRepo
                        val msg = appContext.getString(
                            R.string.update_check_error
                        )
                        _updateStatusText.value = msg
                        if (userInitiated) {
                            _snackbarMessage.value = msg
                        }
                    }
                }
            } finally {
                _isCheckingUpdate.value = false
            }
        }
    }

    private suspend fun processRemoteFeedNotices(feed: RemoteFeedResponse?) {
        val notices = feed?.notices ?: return
        val nowMs = System.currentTimeMillis()
        val nonExpired = notices.filter { !appUpdateManager.isNoticeExpired(it.expiresAt, nowMs) }
        _remoteNotices.value = nonExpired

        val currentPrefs = repository.getPreferencesSnapshot()
        val alreadyNotified = currentPrefs.notifiedNoticeIds
        val dismissed = currentPrefs.dismissedNoticeIds

        for (notice in nonExpired) {
            if (notice.notify && notice.id !in alreadyNotified && notice.id !in dismissed) {
                if (appUpdateManager.sendNoticeNotification(notice)) {
                    repository.addNotifiedNoticeId(notice.id)
                }
            }
        }
    }

    fun dismissNotice(noticeId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.addDismissedNoticeId(noticeId)
        }
    }

    fun openNoticeAction(url: String?) {
        if (url.isNullOrBlank()) return
        appUpdateManager.openUpdateDownload(url)
    }

    fun updateGitHubRepo(rawRepo: String) {
        val updated = appUpdateManager.setGitHubRepo(rawRepo)
        _githubRepo.value = AppUpdateManager.REMOTE_FEED_LABEL
        _availableUpdate.value = null
        _syncedReleaseInfo.value = null
        _updateStatusText.value = null
        _snackbarMessage.value = appContext.getString(R.string.update_repo_saved_toast, updated)
        checkForAppUpdates(userInitiated = true)
    }

    fun openGitHubReleases() {
        val releasePage = (_availableUpdate.value ?: _syncedReleaseInfo.value)?.releasePageUrl.orEmpty()
        if (releasePage.isNotBlank()) {
            appUpdateManager.openUpdateDownload(releasePage)
        } else {
            appUpdateManager.openGitHubReleasesPage(appUpdateManager.getGitHubRepo())
        }
    }

    fun downloadLatestUpdate() {
        val info = _forceUpdateInfo.value ?: _availableUpdate.value ?: _syncedReleaseInfo.value
        if (info != null) {
            appUpdateManager.openUpdateDownload(info.downloadUrl)
        } else {
            appUpdateManager.openGitHubReleasesPage(appUpdateManager.getGitHubRepo())
        }
    }

    fun dismissUpdateBanner() {
        val info = _availableUpdate.value ?: return
        if (info.forceUpdate) return
        appUpdateManager.dismissUpdateBanner(info.latestVersion)
        _availableUpdate.value = null
    }
}


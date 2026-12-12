package com.jochris.lunbooster.ui.viewmodel

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jochris.lunbooster.R
import com.jochris.lunbooster.data.local.BoostSessionLogEntity
import com.jochris.lunbooster.data.local.GameProfileEntity
import com.jochris.lunbooster.data.local.LunBoosterDatabase
import com.jochris.lunbooster.data.local.QuickChatAppEntity
import com.jochris.lunbooster.data.local.UserPreferencesRepository
import com.jochris.lunbooster.data.model.ActiveGamingSession
import com.jochris.lunbooster.data.model.AdbEngineRuntimeState
import com.jochris.lunbooster.data.model.AppUpdateInfo
import com.jochris.lunbooster.data.model.BoostResult
import com.jochris.lunbooster.data.model.DeviceFastfetchInfo
import com.jochris.lunbooster.data.model.GameGenrePreset
import com.jochris.lunbooster.data.model.GameSessionSummary
import com.jochris.lunbooster.data.model.InstalledAppInfo
import com.jochris.lunbooster.data.model.RecordedVideoItem
import com.jochris.lunbooster.data.model.RemoteNotice
import com.jochris.lunbooster.data.model.TelemetrySample
import com.jochris.lunbooster.data.model.TelemetrySnapshot
import com.jochris.lunbooster.data.model.UserPreferences
import com.jochris.lunbooster.data.repository.LunBoosterRepository
import com.jochris.lunbooster.system.*
import com.jochris.lunbooster.widget.LunBoosterWidgetProvider
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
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

    internal val appContext = application.applicationContext
    private val database = LunBoosterDatabase.getInstance(appContext)
    private val prefsRepo = UserPreferencesRepository(appContext)
    internal val repository = LunBoosterRepository(
        gameProfileDao = database.gameProfileDao(),
        quickChatAppDao = database.quickChatAppDao(),
        boostSessionLogDao = database.boostSessionLogDao(),
        preferencesRepository = prefsRepo
    )

    internal val telemetryEngine = SystemTelemetryEngine(appContext)
    internal val boostEngine = BoostAndFocusEngine(appContext, telemetryEngine)
    internal val thermalNotifier = ThermalAlertNotifier(appContext)
    internal val appUpdateManager = AppUpdateManager(appContext, thermalNotifier)

    internal val _preferences = MutableStateFlow(UserPreferences())
    val preferences: StateFlow<UserPreferences> = _preferences.asStateFlow()

    internal fun updatePrefsInstant(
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

    internal val _telemetry = MutableStateFlow(TelemetrySnapshot())
    val telemetry: StateFlow<TelemetrySnapshot> = _telemetry.asStateFlow()

    private val _telemetryHistory = MutableStateFlow<List<TelemetrySample>>(emptyList())
    val telemetryHistory: StateFlow<List<TelemetrySample>> = _telemetryHistory.asStateFlow()

    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    private val _isBoosting = MutableStateFlow(false)
    val isBoosting: StateFlow<Boolean> = _isBoosting.asStateFlow()

    private val _lastBoostResult = MutableStateFlow<BoostResult?>(null)
    val lastBoostResult: StateFlow<BoostResult?> = _lastBoostResult.asStateFlow()

    internal val _isFocusModeActive = MutableStateFlow(false)
    val isFocusModeActive: StateFlow<Boolean> = _isFocusModeActive.asStateFlow()

    val isFloatingOverlayActive: StateFlow<Boolean> = FloatingBoosterService.isRunning

    val isScreenRecording: StateFlow<Boolean> = FloatingBoosterService.isRecording

    val isRecordingPaused: StateFlow<Boolean> = FloatingBoosterService.isRecordingPaused

    val recordingElapsedSeconds: StateFlow<Int> = FloatingBoosterService.recordingElapsedSeconds

    internal val _recordedVideos = MutableStateFlow<List<RecordedVideoItem>>(emptyList())
    val recordedVideos: StateFlow<List<RecordedVideoItem>> = _recordedVideos.asStateFlow()

    val isSmartWatcherActive: StateFlow<Boolean> = SmartGameWatcherService.isRunning

    internal val _activeGamingSession = MutableStateFlow<ActiveGamingSession?>(null)
    val activeGamingSession: StateFlow<ActiveGamingSession?> = _activeGamingSession.asStateFlow()

    internal val _lastSessionSummary = MutableStateFlow<GameSessionSummary?>(null)
    val lastSessionSummary: StateFlow<GameSessionSummary?> = _lastSessionSummary.asStateFlow()

    private val _permissions = MutableStateFlow(PermissionsStatus())
    val permissions: StateFlow<PermissionsStatus> = _permissions.asStateFlow()

    internal val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    internal val _availableUpdate = MutableStateFlow<AppUpdateInfo?>(null)
    val availableUpdate: StateFlow<AppUpdateInfo?> = _availableUpdate.asStateFlow()

    internal val _forceUpdateInfo = MutableStateFlow<AppUpdateInfo?>(null)
    val forceUpdateInfo: StateFlow<AppUpdateInfo?> = _forceUpdateInfo.asStateFlow()

    internal val _remoteNotices = MutableStateFlow<List<RemoteNotice>>(emptyList())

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

    internal val _isCheckingUpdate = MutableStateFlow(false)
    val isCheckingUpdate: StateFlow<Boolean> = _isCheckingUpdate.asStateFlow()

    internal val _githubRepo = MutableStateFlow(AppUpdateManager.REMOTE_FEED_LABEL)
    val githubRepo: StateFlow<String> = _githubRepo.asStateFlow()

    internal val _syncedReleaseInfo = MutableStateFlow<AppUpdateInfo?>(null)
    val syncedReleaseInfo: StateFlow<AppUpdateInfo?> = _syncedReleaseInfo.asStateFlow()

    internal val _updateStatusText = MutableStateFlow<String?>(null)
    val updateStatusText: StateFlow<String?> = _updateStatusText.asStateFlow()

    internal val _customAppIcon = MutableStateFlow<Bitmap?>(null)
    val customAppIcon: StateFlow<Bitmap?> = _customAppIcon.asStateFlow()

    val currentAppVersion: String = appUpdateManager.getCurrentVersionName()
    val devicePeakRefreshRateHz: Int = boostEngine.getDevicePeakRefreshRateHz()

    private var telemetryJob: Job? = null
    private var isAppInForeground: Boolean = true
    private var currentActiveRoute: String = "dashboard"
    internal var hasLeftAppSinceLaunch: Boolean = false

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
                com.jochris.lunbooster.ui.components.AppIconBitmapCache.preloadPackages(
                    appContext,
                    profiles.map { it.packageName }
                )
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            quickChatApps.collect { chats ->
                com.jochris.lunbooster.ui.components.AppIconBitmapCache.preloadPackages(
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

            com.jochris.lunbooster.ui.components.AppIconBitmapCache.preloadPackages(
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
            val shouldLockRefreshRate = (currentPrefs.nativePeakRefreshRateLock || profile.targetRefreshRateHz > 0) &&
                profile.lockPeakRefreshRate
            if (shouldLockRefreshRate && boostEngine.hasWriteSettingsPermission()) {
                boostEngine.setPeakRefreshRateLock(true, targetHz = profile.targetRefreshRateHz)
            }
            if (currentPrefs.nativeWifiLowLatencyLock || profile.networkPriorityMonitor) {
                boostEngine.setWifiLowLatencyLock(true)
            }
            if (currentPrefs.adbEngineEnabled && currentPrefs.adbPaired && profile.enableAdbBoost) {
                val effectiveAdbPrefs = currentPrefs.copy(
                    adbForceStopBackground = currentPrefs.adbForceStopBackground && profile.adbForceStopBackground,
                    adbCompileSpeedProfile = currentPrefs.adbCompileSpeedProfile || profile.adbCompileSpeedProfile
                )
                val whitelist = quickChatApps.value
                    .filter { it.isEnabled }
                    .map { it.packageName }
                    .toSet()
                InternalAdbEngine.executeOnDemandOptimization(
                    context = appContext,
                    prefs = effectiveAdbPrefs,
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

    fun consumeSnackbar() {
        _snackbarMessage.value = null
    }
}


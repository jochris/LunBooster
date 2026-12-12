package com.jochris.lunbooster.system

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.jochris.lunbooster.MainActivity
import com.jochris.lunbooster.R
import com.jochris.lunbooster.data.local.BoostSessionLogEntity
import com.jochris.lunbooster.data.local.GameProfileEntity
import com.jochris.lunbooster.data.local.LunBoosterDatabase
import com.jochris.lunbooster.data.local.UserPreferencesRepository
import com.jochris.lunbooster.widget.LunBoosterWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SmartGameWatcherService : Service() {

    companion object {
        const val ACTION_START = "com.jochris.lunbooster.action.WATCHER_START"
        const val ACTION_STOP = "com.jochris.lunbooster.action.WATCHER_STOP"
        private const val WATCHER_NOTIFICATION_ID = 4205

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _activeDetectedGame = MutableStateFlow<String?>(null)
        val activeDetectedGame: StateFlow<String?> = _activeDetectedGame.asStateFlow()

        fun start(context: Context) {
            val intent = Intent(context, SmartGameWatcherService::class.java).apply {
                action = ACTION_START
            }
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, SmartGameWatcherService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching {
                context.startService(intent)
            }
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var telemetryEngine: SystemTelemetryEngine
    private lateinit var boostEngine: BoostAndFocusEngine
    private lateinit var database: LunBoosterDatabase
    private lateinit var prefsRepository: UserPreferencesRepository
    private lateinit var notifier: ThermalAlertNotifier

    private var profilesByPackage: Map<String, GameProfileEntity> = emptyMap()
    private var launcherPackages: Set<String> = emptySet()
    private var watcherJob: Job? = null
    private var lastKnownForegroundPkg: String? = null
    private var homeExitCounter: Int = 0
    private var lastNotifiedStatusText: String = ""

    private val isScreenInteractive = MutableStateFlow(true)
    private var screenReceiverRegistered = false
    private val screenStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> isScreenInteractive.value = false
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> isScreenInteractive.value = true
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        telemetryEngine = SystemTelemetryEngine(applicationContext)
        boostEngine = BoostAndFocusEngine(applicationContext, telemetryEngine)
        database = LunBoosterDatabase.getInstance(applicationContext)
        prefsRepository = UserPreferencesRepository(applicationContext)
        notifier = ThermalAlertNotifier(applicationContext)
        notifier.ensureChannels()

        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        isScreenInteractive.value = pm?.isInteractive ?: true
        registerScreenStateReceiver()

        _isRunning.value = true
        startForegroundCompat(buildNotification(getString(R.string.watcher_notif_idle)))

        serviceScope.launch(Dispatchers.IO) {
            launcherPackages = boostEngine.getLauncherPackages()
        }

        serviceScope.launch {
            database.gameProfileDao().observeAllProfiles().collect { list ->
                profilesByPackage = list.associateBy { it.packageName }
            }
        }

        startWatchingLoop()
    }

    private fun registerScreenStateReceiver() {
        if (screenReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        runCatching {
            registerReceiver(screenStateReceiver, filter)
            screenReceiverRegistered = true
        }
    }

    private fun unregisterScreenStateReceiver() {
        if (!screenReceiverRegistered) return
        runCatching { unregisterReceiver(screenStateReceiver) }
        screenReceiverRegistered = false
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                serviceScope.launch(Dispatchers.IO) {
                    prefsRepository.setAutoDetectGameEnabled(false)
                }
                stopSelf()
                return START_NOT_STICKY
            }
        }
        return START_STICKY
    }

    private fun startWatchingLoop() {
        if (watcherJob?.isActive == true) return
        watcherJob = serviceScope.launch {
            while (isActive) {
                if (!isScreenInteractive.value) {
                    isScreenInteractive.first { it }
                    delay(400L)
                }

                if (!boostEngine.hasUsageStatsPermission()) {
                    delay(4000L)
                    continue
                }

                val detected = withContext(Dispatchers.IO) {
                    boostEngine.detectForegroundPackage(lookbackMs = 30_000L)
                }
                if (!detected.isNullOrBlank()) {
                    lastKnownForegroundPkg = detected
                }

                val fgPkg = lastKnownForegroundPkg
                if (!fgPkg.isNullOrBlank()) {
                    handleForegroundPackage(fgPkg)
                }

                delay(2500L)
            }
        }
    }

    private suspend fun handleForegroundPackage(fgPkg: String) {
        val matchedProfile = profilesByPackage[fgPkg]
        val activeSession = boostEngine.getActiveGamingSession()

        if (matchedProfile != null) {
            homeExitCounter = 0
            if (activeSession == null || activeSession.packageName != fgPkg) {
                triggerAutoBoostForGame(matchedProfile)
            } else if (boostEngine.isOutsideActiveGame()) {
                boostEngine.markOutsideActiveGame(false)
            }
            _activeDetectedGame.value = matchedProfile.displayName
            updateNotificationIfNeeded(
                getString(R.string.watcher_notif_playing, matchedProfile.displayName)
            )
            return
        }

        if (activeSession != null && fgPkg != activeSession.packageName) {
            if (fgPkg != packageName) {
                boostEngine.markOutsideActiveGame(true)
            }

            val isHomeLauncher = fgPkg in launcherPackages
            val sessionAgeMs = System.currentTimeMillis() - activeSession.startedAtMs
            if (isHomeLauncher && sessionAgeMs >= 8000L) {
                homeExitCounter++
                if (homeExitCounter >= 3 && activeSession.autoRestoreOnReturn) {
                    homeExitCounter = 0
                    val stopOverlayNow = activeSession.overlayStarted && !boostEngine.isManualOverlayEnabled()
                    autoEndGamingSession(stopOverlayNow)
                }
            } else {
                homeExitCounter = 0
            }
        } else if (activeSession == null) {
            _activeDetectedGame.value = null
            updateNotificationIfNeeded(getString(R.string.watcher_notif_idle))
        }
    }

    private suspend fun triggerAutoBoostForGame(profile: GameProfileEntity) {
        val currentPrefs = withContext(Dispatchers.IO) {
            prefsRepository.getSnapshot()
        }
        val result = boostEngine.performBoost(
            cleanCache = profile.autoCleanCache,
            targetFps = profile.targetFps
        )

        if ((profile.lockPeakRefreshRate || currentPrefs.nativePeakRefreshRateLock) &&
            profile.lockPeakRefreshRate &&
            boostEngine.hasWriteSettingsPermission()
        ) {
            boostEngine.setPeakRefreshRateLock(true, targetHz = profile.targetRefreshRateHz)
        }
        if (currentPrefs.nativeWifiLowLatencyLock || profile.networkPriorityMonitor) {
            boostEngine.setWifiLowLatencyLock(true)
        }

        val adbExecuted = if (currentPrefs.adbEngineEnabled &&
            currentPrefs.adbPaired &&
            profile.enableAdbBoost
        ) {
            val whitelist = withContext(Dispatchers.IO) {
                database.quickChatAppDao().getEnabledNow().map { it.packageName }.toSet()
            }
            val effectivePrefs = currentPrefs.copy(
                adbForceStopBackground = currentPrefs.adbForceStopBackground && profile.adbForceStopBackground,
                adbCompileSpeedProfile = currentPrefs.adbCompileSpeedProfile || profile.adbCompileSpeedProfile
            )
            InternalAdbEngine.executeOnDemandOptimization(
                context = applicationContext,
                prefs = effectivePrefs,
                targetGamePackages = listOf(profile.packageName),
                whitelistedPackages = whitelist
            ).executed
        } else {
            false
        }

        withContext(Dispatchers.IO) {
            database.boostSessionLogDao().insertLog(
                BoostSessionLogEntity(
                    ramFreedMb = result.ramFreedMb,
                    cacheCleanedMb = result.cacheCleanedMb,
                    temperatureBeforeC = result.tempBeforeC,
                    temperatureAfterC = result.tempAfterC,
                    triggerSource = if (adbExecuted) "Auto + ADB • ${profile.displayName}" else "Auto • ${profile.displayName}"
                )
            )
            database.boostSessionLogDao().pruneOldLogs()
            database.gameProfileDao().updateLastPlayed(
                profile.packageName,
                System.currentTimeMillis()
            )
        }

        var dndChanged = false
        if (profile.enableFocusMode && boostEngine.hasDndPermission()) {
            dndChanged = boostEngine.setFocusMode(true)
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
            FloatingBoosterService.start(applicationContext)
            overlayStarted = true
        }

        val currentSnap = withContext(Dispatchers.IO) {
            telemetryEngine.captureSnapshot(measureNetworkPing = false)
        }

        boostEngine.beginGamingSession(
            profile = profile,
            dndChanged = dndChanged,
            syncPaused = syncPaused,
            overlayStarted = overlayStarted,
            brightnessLocked = brightnessLocked,
            startTempC = currentSnap.temperatureCelsius,
            startBatteryPct = currentSnap.batteryPercent,
            ramFreedMb = result.ramFreedMb
        )

        FloatingBoosterService.refreshStyle(applicationContext)
        LunBoosterWidgetProvider.requestRefreshAll(applicationContext)

        Toast.makeText(
            applicationContext,
            getString(R.string.auto_boost_triggered_toast, profile.displayName, result.ramFreedMb),
            Toast.LENGTH_SHORT
        ).show()
    }

    private suspend fun autoEndGamingSession(stopOverlay: Boolean) {
        val currentSnap = withContext(Dispatchers.IO) {
            telemetryEngine.captureSnapshot(measureNetworkPing = false)
        }
        val summary = boostEngine.buildEndedSessionSummary(currentSnap)
        if (summary != null) {
            boostEngine.savePendingSessionSummary(summary)
            withContext(Dispatchers.IO) {
                if (summary.durationMinutes > 0) {
                    database.gameProfileDao().recordPlaytimeSession(
                        summary.packageName,
                        summary.durationMinutes
                    )
                }
            }
        }
        boostEngine.restoreNormalMode(stopOverlay = stopOverlay)
        _activeDetectedGame.value = null
        updateNotificationIfNeeded(getString(R.string.watcher_notif_idle))
        FloatingBoosterService.refreshStyle(applicationContext)
        LunBoosterWidgetProvider.requestRefreshAll(applicationContext)
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                WATCHER_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(WATCHER_NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotificationIfNeeded(statusText: String) {
        if (statusText == lastNotifiedStatusText) return
        lastNotifiedStatusText = statusText
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        runCatching {
            manager.notify(WATCHER_NOTIFICATION_ID, buildNotification(statusText))
        }
    }

    private fun buildNotification(statusText: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, SmartGameWatcherService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, ThermalAlertNotifier.CHANNEL_WATCHER_ID)
            .setSmallIcon(R.drawable.ic_lun_auto_detect)
            .setContentTitle(getString(R.string.watcher_notif_title))
            .setContentText(statusText)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPending)
            .addAction(
                R.drawable.ic_lun_bolt,
                getString(R.string.watcher_notif_stop),
                stopPending
            )
            .build()
    }

    override fun onDestroy() {
        _isRunning.value = false
        _activeDetectedGame.value = null
        unregisterScreenStateReceiver()
        watcherJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }
}


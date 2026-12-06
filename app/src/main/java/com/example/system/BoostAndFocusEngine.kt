package com.example.system

import android.app.ActivityManager
import android.app.ActivityOptions
import android.app.AppOpsManager
import android.app.GameManager
import android.app.GameState
import android.app.NotificationManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Rect
import android.graphics.drawable.Icon
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Process
import android.provider.Settings
import android.view.WindowManager
import com.example.MainActivity
import com.example.R
import com.example.data.local.GameProfileEntity
import com.example.data.local.QuickChatAppEntity
import com.example.data.model.ActiveGamingSession
import com.example.data.model.BoostResult
import com.example.data.model.GameGenrePreset
import com.example.data.model.GameSessionSummary
import com.example.data.model.GraphicsPreset
import com.example.data.model.InstalledAppInfo
import com.example.data.model.PerformanceMode
import com.example.data.model.TelemetrySnapshot
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.min
import kotlin.math.roundToInt

class BoostAndFocusEngine(
    private val context: Context,
    private val telemetryEngine: SystemTelemetryEngine
) {
    private val activityManager =
        context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    private val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val wifiManager =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val sessionPrefs =
        context.getSharedPreferences("lunbooster_session_restore", Context.MODE_PRIVATE)

    @Volatile
    private var activeLowLatencyWifiLock: WifiManager.WifiLock? = null

    companion object {
        private const val KEY_ACTIVE = "session_active"
        private const val KEY_GAME_NAME = "game_name"
        private const val KEY_GAME_PKG = "game_pkg"
        private const val KEY_STARTED_AT = "started_at"
        private const val KEY_AUTO_RESTORE = "auto_restore"
        private const val KEY_DND_CHANGED = "dnd_changed"
        private const val KEY_PREV_DND_FILTER = "prev_dnd_filter"
        private const val KEY_SYNC_PAUSED = "sync_paused"
        private const val KEY_PREV_SYNC_AUTO = "prev_sync_auto"
        private const val KEY_OVERLAY_STARTED = "overlay_started"
        private const val KEY_OUTSIDE_GAME = "outside_game"
        private const val KEY_BRIGHTNESS_LOCKED = "brightness_locked"
        private const val KEY_PREV_BRIGHTNESS_MODE = "prev_brightness_mode"
        private const val KEY_PREV_BRIGHTNESS_VALUE = "prev_brightness_value"
        private const val KEY_REFRESH_RATE_LOCKED = "refresh_rate_locked"
        private const val KEY_PREV_PEAK_REFRESH = "prev_peak_refresh_rate"
        private const val KEY_PREV_MIN_REFRESH = "prev_min_refresh_rate"
        private const val KEY_WIFI_LOW_LATENCY_ACTIVE = "wifi_low_latency_active"
        private const val KEY_START_TEMP = "start_temp_c"
        private const val KEY_START_BATTERY = "start_battery_pct"
        private const val KEY_SESSION_RAM_FREED = "session_ram_freed_mb"
        private const val KEY_PENDING_SUMMARY_AVAILABLE = "pending_summary_available"
        private const val KEY_PENDING_SUMMARY_GAME = "pending_summary_game"
        private const val KEY_PENDING_SUMMARY_PKG = "pending_summary_pkg"
        private const val KEY_PENDING_SUMMARY_MINS = "pending_summary_mins"
        private const val KEY_PENDING_SUMMARY_START_TEMP = "pending_summary_start_temp"
        private const val KEY_PENDING_SUMMARY_END_TEMP = "pending_summary_end_temp"
        private const val KEY_PENDING_SUMMARY_DRAIN = "pending_summary_drain"
        private const val KEY_PENDING_SUMMARY_RAM = "pending_summary_ram"
        private const val KEY_MANUAL_OVERLAY_ENABLED = "manual_overlay_enabled"

        private val KNOWN_MESSENGER_PACKAGES = listOf(
            "com.whatsapp",
            "com.whatsapp.w4b",
            "org.telegram.messenger",
            "org.telegram.plus",
            "com.discord",
            "com.facebook.orca",
            "jp.naver.line.android",
            "com.instagram.android",
            "com.viber.voip",
            "com.tencent.mm"
        )
    }

    /**
     * Signals Android 12+ GameManager API & ADPF PerformanceHintManager for optimal
     * CPU/GPU scheduling and reduced thermal throttling without any background service drain.
     */
    fun applyNativeGameModeAndAdpfHint(targetFps: Int = 60, isLoading: Boolean = false) {
        telemetryEngine.pulseAdpfPerformanceHint(targetFps)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching {
                val gameManager = context.getSystemService(GameManager::class.java) ?: return@runCatching
                @Suppress("UNUSED_VARIABLE")
                val currentMode = gameManager.gameMode
                val gameState = GameState(
                    isLoading,
                    if (isLoading) GameState.MODE_GAMEPLAY_UNINTERRUPTIBLE else GameState.MODE_GAMEPLAY_INTERRUPTIBLE
                )
                gameManager.setGameState(gameState)
            }
        }
    }

    suspend fun performBoost(cleanCache: Boolean, targetFps: Int = 60): BoostResult = withContext(Dispatchers.IO) {
        val before = telemetryEngine.captureSnapshot(measureNetworkPing = false)

        val cleanedMb = if (cleanCache) cleanAppCache() else 0f

        applyNativeGameModeAndAdpfHint(targetFps = targetFps, isLoading = false)

        runCatching {
            val running = activityManager.runningAppProcesses.orEmpty()
            running.forEach { proc ->
                val pkgList = proc.pkgList ?: return@forEach
                pkgList.forEach { pkg ->
                    if (pkg != context.packageName &&
                        proc.importance >= ActivityManager.RunningAppProcessInfo.IMPORTANCE_CACHED
                    ) {
                        activityManager.killBackgroundProcesses(pkg)
                    }
                }
            }
        }

        System.gc()
        delay(320)

        val after = telemetryEngine.captureSnapshot(measureNetworkPing = false)
        val rawFreedMb = (after.ramAvailableMb - before.ramAvailableMb).toInt().coerceAtLeast(0)

        BoostResult(
            ramFreedMb = rawFreedMb,
            cacheCleanedMb = cleanedMb,
            tempBeforeC = before.temperatureCelsius,
            tempAfterC = after.temperatureCelsius
        )
    }

    suspend fun cleanAppCache(): Float = withContext(Dispatchers.IO) {
        var bytesCleared = 0L
        bytesCleared += deleteContents(context.cacheDir)
        context.externalCacheDir?.let { bytesCleared += deleteContents(it) }
        (bytesCleared / (1024f * 1024f)).coerceAtLeast(0f)
    }

    private fun deleteContents(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        var freed = 0L
        dir.listFiles()?.forEach { child ->
            if (child.isDirectory) {
                freed += deleteContents(child)
                child.delete()
            } else {
                val len = child.length()
                if (child.delete()) {
                    freed += len
                }
            }
        }
        return freed
    }

    fun hasDndPermission(): Boolean = notificationManager.isNotificationPolicyAccessGranted

    fun isFocusModeActive(): Boolean {
        if (!hasDndPermission()) return false
        val filter = notificationManager.currentInterruptionFilter
        return filter == NotificationManager.INTERRUPTION_FILTER_PRIORITY ||
            filter == NotificationManager.INTERRUPTION_FILTER_NONE ||
            filter == NotificationManager.INTERRUPTION_FILTER_ALARMS
    }

    fun setFocusMode(enabled: Boolean): Boolean {
        if (!hasDndPermission()) return false
        return runCatching {
            if (enabled) {
                val current = notificationManager.currentInterruptionFilter
                if (!sessionPrefs.contains(KEY_PREV_DND_FILTER)) {
                    sessionPrefs.edit().putInt(KEY_PREV_DND_FILTER, current).apply()
                }
                notificationManager.setInterruptionFilter(
                    NotificationManager.INTERRUPTION_FILTER_PRIORITY
                )
            } else {
                val restore = sessionPrefs.getInt(
                    KEY_PREV_DND_FILTER,
                    NotificationManager.INTERRUPTION_FILTER_ALL
                )
                notificationManager.setInterruptionFilter(restore)
                sessionPrefs.edit().remove(KEY_PREV_DND_FILTER).apply()
            }
            true
        }.getOrDefault(false)
    }

    fun pauseBackgroundAutoSync(): Boolean {
        return runCatching {
            val currentAuto = ContentResolver.getMasterSyncAutomatically()
            if (!sessionPrefs.contains(KEY_PREV_SYNC_AUTO)) {
                sessionPrefs.edit().putBoolean(KEY_PREV_SYNC_AUTO, currentAuto).apply()
            }
            if (currentAuto) {
                ContentResolver.setMasterSyncAutomatically(false)
                true
            } else {
                false
            }
        }.getOrDefault(false)
    }

    fun restoreBackgroundAutoSync() {
        runCatching {
            if (sessionPrefs.contains(KEY_PREV_SYNC_AUTO)) {
                val prev = sessionPrefs.getBoolean(KEY_PREV_SYNC_AUTO, true)
                ContentResolver.setMasterSyncAutomatically(prev)
                sessionPrefs.edit().remove(KEY_PREV_SYNC_AUTO).apply()
            }
        }
    }

    fun hasWriteSettingsPermission(): Boolean = Settings.System.canWrite(context)

    fun openWriteSettingsPermissionSettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_WRITE_SETTINGS,
            Uri.parse("package:${context.packageName}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun isBrightnessLocked(): Boolean = sessionPrefs.getBoolean(KEY_BRIGHTNESS_LOCKED, false)

    fun setBrightnessLock(enabled: Boolean, targetPercent: Int = 78): Boolean {
        if (!hasWriteSettingsPermission()) return false
        return runCatching {
            val cr = context.contentResolver
            if (enabled) {
                if (!sessionPrefs.contains(KEY_PREV_BRIGHTNESS_MODE)) {
                    val prevMode = runCatching {
                        Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE)
                    }.getOrDefault(Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC)
                    val prevVal = runCatching {
                        Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS)
                    }.getOrDefault(150)
                    sessionPrefs.edit()
                        .putInt(KEY_PREV_BRIGHTNESS_MODE, prevMode)
                        .putInt(KEY_PREV_BRIGHTNESS_VALUE, prevVal)
                        .apply()
                }
                val scaled = ((targetPercent.coerceIn(15, 100) * 255) / 100).coerceIn(25, 255)
                Settings.System.putInt(
                    cr,
                    Settings.System.SCREEN_BRIGHTNESS_MODE,
                    Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                )
                Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, scaled)
                sessionPrefs.edit().putBoolean(KEY_BRIGHTNESS_LOCKED, true).apply()
            } else {
                if (sessionPrefs.contains(KEY_PREV_BRIGHTNESS_MODE)) {
                    val prevMode = sessionPrefs.getInt(
                        KEY_PREV_BRIGHTNESS_MODE,
                        Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
                    )
                    val prevVal = sessionPrefs.getInt(KEY_PREV_BRIGHTNESS_VALUE, 150)
                    Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, prevVal)
                    Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, prevMode)
                }
                sessionPrefs.edit()
                    .remove(KEY_PREV_BRIGHTNESS_MODE)
                    .remove(KEY_PREV_BRIGHTNESS_VALUE)
                    .remove(KEY_BRIGHTNESS_LOCKED)
                    .apply()
            }
            true
        }.getOrDefault(false)
    }

    fun beginGamingSession(
        profile: GameProfileEntity,
        dndChanged: Boolean,
        syncPaused: Boolean,
        overlayStarted: Boolean,
        brightnessLocked: Boolean = false,
        startTempC: Float = 34f,
        startBatteryPct: Int = 100,
        ramFreedMb: Int = 0
    ): ActiveGamingSession {
        val now = System.currentTimeMillis()
        sessionPrefs.edit()
            .putBoolean(KEY_ACTIVE, true)
            .putString(KEY_GAME_NAME, profile.displayName)
            .putString(KEY_GAME_PKG, profile.packageName)
            .putLong(KEY_STARTED_AT, now)
            .putBoolean(KEY_AUTO_RESTORE, profile.autoRestoreOnExit)
            .putBoolean(KEY_DND_CHANGED, dndChanged)
            .putBoolean(KEY_SYNC_PAUSED, syncPaused)
            .putBoolean(KEY_OVERLAY_STARTED, overlayStarted)
            .putBoolean(KEY_OUTSIDE_GAME, false)
            .putBoolean(KEY_BRIGHTNESS_LOCKED, brightnessLocked)
            .putFloat(KEY_START_TEMP, startTempC)
            .putInt(KEY_START_BATTERY, startBatteryPct)
            .putInt(KEY_SESSION_RAM_FREED, ramFreedMb)
            .apply()

        return ActiveGamingSession(
            gameName = profile.displayName,
            packageName = profile.packageName,
            startedAtMs = now,
            autoRestoreOnReturn = profile.autoRestoreOnExit,
            dndChanged = dndChanged,
            syncPaused = syncPaused,
            overlayStarted = overlayStarted,
            brightnessLocked = brightnessLocked
        )
    }

    fun buildEndedSessionSummary(currentSnapshot: TelemetrySnapshot): GameSessionSummary? {
        val active = getActiveGamingSession() ?: return null
        val elapsedMs = (System.currentTimeMillis() - active.startedAtMs).coerceAtLeast(0L)
        val durationMins = ((elapsedMs + 30_000L) / 60_000L).toInt().coerceAtLeast(1)
        val startTemp = sessionPrefs.getFloat(KEY_START_TEMP, currentSnapshot.temperatureCelsius)
        val startBattery = sessionPrefs.getInt(KEY_START_BATTERY, currentSnapshot.batteryPercent)
        val batteryDrain = (startBattery - currentSnapshot.batteryPercent).coerceAtLeast(0)
        val ramFreed = sessionPrefs.getInt(KEY_SESSION_RAM_FREED, 0)
        return GameSessionSummary(
            gameName = active.gameName.ifBlank { "Game" },
            packageName = active.packageName,
            durationMinutes = durationMins,
            startTempC = startTemp,
            endTempC = currentSnapshot.temperatureCelsius,
            batteryDrainPercent = batteryDrain,
            ramFreedMb = ramFreed
        )
    }

    fun savePendingSessionSummary(summary: GameSessionSummary) {
        sessionPrefs.edit()
            .putBoolean(KEY_PENDING_SUMMARY_AVAILABLE, true)
            .putString(KEY_PENDING_SUMMARY_GAME, summary.gameName)
            .putString(KEY_PENDING_SUMMARY_PKG, summary.packageName)
            .putInt(KEY_PENDING_SUMMARY_MINS, summary.durationMinutes)
            .putFloat(KEY_PENDING_SUMMARY_START_TEMP, summary.startTempC)
            .putFloat(KEY_PENDING_SUMMARY_END_TEMP, summary.endTempC)
            .putInt(KEY_PENDING_SUMMARY_DRAIN, summary.batteryDrainPercent)
            .putInt(KEY_PENDING_SUMMARY_RAM, summary.ramFreedMb)
            .apply()
    }

    fun consumePendingSessionSummary(): GameSessionSummary? {
        if (!sessionPrefs.getBoolean(KEY_PENDING_SUMMARY_AVAILABLE, false)) return null
        val summary = GameSessionSummary(
            gameName = sessionPrefs.getString(KEY_PENDING_SUMMARY_GAME, "Game") ?: "Game",
            packageName = sessionPrefs.getString(KEY_PENDING_SUMMARY_PKG, "") ?: "",
            durationMinutes = sessionPrefs.getInt(KEY_PENDING_SUMMARY_MINS, 1),
            startTempC = sessionPrefs.getFloat(KEY_PENDING_SUMMARY_START_TEMP, 34f),
            endTempC = sessionPrefs.getFloat(KEY_PENDING_SUMMARY_END_TEMP, 35f),
            batteryDrainPercent = sessionPrefs.getInt(KEY_PENDING_SUMMARY_DRAIN, 0),
            ramFreedMb = sessionPrefs.getInt(KEY_PENDING_SUMMARY_RAM, 0)
        )
        sessionPrefs.edit()
            .remove(KEY_PENDING_SUMMARY_AVAILABLE)
            .remove(KEY_PENDING_SUMMARY_GAME)
            .remove(KEY_PENDING_SUMMARY_PKG)
            .remove(KEY_PENDING_SUMMARY_MINS)
            .remove(KEY_PENDING_SUMMARY_START_TEMP)
            .remove(KEY_PENDING_SUMMARY_END_TEMP)
            .remove(KEY_PENDING_SUMMARY_DRAIN)
            .remove(KEY_PENDING_SUMMARY_RAM)
            .apply()
        return summary
    }

    fun markOutsideActiveGame(outside: Boolean) {
        if (!sessionPrefs.getBoolean(KEY_ACTIVE, false)) return
        sessionPrefs.edit().putBoolean(KEY_OUTSIDE_GAME, outside).apply()
    }

    fun isOutsideActiveGame(): Boolean {
        return sessionPrefs.getBoolean(KEY_ACTIVE, false) &&
            sessionPrefs.getBoolean(KEY_OUTSIDE_GAME, false)
    }

    fun getActiveGamingSession(): ActiveGamingSession? {
        if (!sessionPrefs.getBoolean(KEY_ACTIVE, false)) return null
        return ActiveGamingSession(
            gameName = sessionPrefs.getString(KEY_GAME_NAME, "") ?: "",
            packageName = sessionPrefs.getString(KEY_GAME_PKG, "") ?: "",
            startedAtMs = sessionPrefs.getLong(KEY_STARTED_AT, 0L),
            autoRestoreOnReturn = sessionPrefs.getBoolean(KEY_AUTO_RESTORE, true),
            dndChanged = sessionPrefs.getBoolean(KEY_DND_CHANGED, false),
            syncPaused = sessionPrefs.getBoolean(KEY_SYNC_PAUSED, false),
            overlayStarted = sessionPrefs.getBoolean(KEY_OVERLAY_STARTED, false),
            brightnessLocked = sessionPrefs.getBoolean(KEY_BRIGHTNESS_LOCKED, false)
        )
    }

    fun isManualOverlayEnabled(): Boolean =
        sessionPrefs.getBoolean(KEY_MANUAL_OVERLAY_ENABLED, false)

    fun setManualOverlayEnabled(enabled: Boolean) {
        sessionPrefs.edit().putBoolean(KEY_MANUAL_OVERLAY_ENABLED, enabled).apply()
    }

    fun getDevicePeakRefreshRateHz(): Int {
        return runCatching {
            val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            @Suppress("DEPRECATION")
            val display = wm?.defaultDisplay ?: return@runCatching 60
            val maxSupported = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                display.supportedModes.maxOfOrNull { it.refreshRate.roundToInt() }
            } else {
                null
            }
            @Suppress("DEPRECATION")
            (maxSupported ?: display.refreshRate.roundToInt()).coerceIn(60, 240)
        }.getOrDefault(60)
    }

    fun setPeakRefreshRateLock(enabled: Boolean): Boolean {
        if (!hasWriteSettingsPermission()) return false
        return runCatching {
            val cr = context.contentResolver
            if (enabled) {
                val peakHz = getDevicePeakRefreshRateHz().toFloat()
                if (!sessionPrefs.contains(KEY_PREV_PEAK_REFRESH)) {
                    val prevPeak = runCatching {
                        Settings.System.getFloat(cr, "peak_refresh_rate")
                    }.getOrDefault(-1f)
                    val prevMin = runCatching {
                        Settings.System.getFloat(cr, "min_refresh_rate")
                    }.getOrDefault(-1f)
                    sessionPrefs.edit()
                        .putFloat(KEY_PREV_PEAK_REFRESH, prevPeak)
                        .putFloat(KEY_PREV_MIN_REFRESH, prevMin)
                        .apply()
                }
                runCatching { Settings.System.putFloat(cr, "peak_refresh_rate", peakHz) }
                runCatching { Settings.System.putFloat(cr, "min_refresh_rate", peakHz) }
                runCatching { Settings.System.putInt(cr, "user_refresh_rate", peakHz.roundToInt()) }
                sessionPrefs.edit().putBoolean(KEY_REFRESH_RATE_LOCKED, true).apply()
            } else {
                if (sessionPrefs.contains(KEY_PREV_PEAK_REFRESH)) {
                    val prevPeak = sessionPrefs.getFloat(KEY_PREV_PEAK_REFRESH, -1f)
                    val prevMin = sessionPrefs.getFloat(KEY_PREV_MIN_REFRESH, -1f)
                    if (prevPeak > 0f) {
                        runCatching { Settings.System.putFloat(cr, "peak_refresh_rate", prevPeak) }
                    }
                    if (prevMin >= 0f) {
                        runCatching { Settings.System.putFloat(cr, "min_refresh_rate", prevMin) }
                    } else {
                        runCatching { Settings.System.putFloat(cr, "min_refresh_rate", 60f) }
                    }
                }
                sessionPrefs.edit()
                    .remove(KEY_PREV_PEAK_REFRESH)
                    .remove(KEY_PREV_MIN_REFRESH)
                    .remove(KEY_REFRESH_RATE_LOCKED)
                    .apply()
            }
            true
        }.getOrDefault(false)
    }

    fun setWifiLowLatencyLock(enabled: Boolean): Boolean {
        return runCatching {
            val wm = wifiManager ?: return false
            if (enabled) {
                val existing = activeLowLatencyWifiLock
                if (existing != null && existing.isHeld) {
                    return true
                }
                @Suppress("DEPRECATION")
                val lockMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                val wifiLock = wm.createWifiLock(lockMode, "LunBooster:LowLatencyGamingLock").apply {
                    setReferenceCounted(false)
                    acquire()
                }
                activeLowLatencyWifiLock = wifiLock
                sessionPrefs.edit().putBoolean(KEY_WIFI_LOW_LATENCY_ACTIVE, true).apply()
                true
            } else {
                activeLowLatencyWifiLock?.let { lock ->
                    if (lock.isHeld) {
                        runCatching { lock.release() }
                    }
                }
                activeLowLatencyWifiLock = null
                sessionPrefs.edit().remove(KEY_WIFI_LOW_LATENCY_ACTIVE).apply()
                true
            }
        }.getOrDefault(false)
    }

    fun restoreNormalMode(stopOverlay: Boolean = true): Boolean {
        val active = getActiveGamingSession()
        val hadDnd = isFocusModeActive()
        val hadSyncSaved = sessionPrefs.contains(KEY_PREV_SYNC_AUTO)
        val hadBrightnessLocked = isBrightnessLocked() || sessionPrefs.contains(KEY_PREV_BRIGHTNESS_MODE)
        val hadRefreshRateLocked = sessionPrefs.getBoolean(KEY_REFRESH_RATE_LOCKED, false)
        val hadWifiLowLatency = sessionPrefs.getBoolean(KEY_WIFI_LOW_LATENCY_ACTIVE, false) ||
            activeLowLatencyWifiLock?.isHeld == true

        if (active?.dndChanged == true || hadDnd) {
            setFocusMode(false)
        }

        if (active?.syncPaused == true || hadSyncSaved) {
            restoreBackgroundAutoSync()
        }

        if (active?.brightnessLocked == true || hadBrightnessLocked) {
            setBrightnessLock(false)
        }

        if (hadRefreshRateLocked) {
            setPeakRefreshRateLock(false)
        }

        if (hadWifiLowLatency) {
            setWifiLowLatencyLock(false)
        }

        val shouldStopOverlay = stopOverlay && !isManualOverlayEnabled()
        if (shouldStopOverlay && FloatingBoosterService.isRunning.value) {
            FloatingBoosterService.stop(context)
        }

        sessionPrefs.edit()
            .remove(KEY_ACTIVE)
            .remove(KEY_GAME_NAME)
            .remove(KEY_GAME_PKG)
            .remove(KEY_STARTED_AT)
            .remove(KEY_AUTO_RESTORE)
            .remove(KEY_DND_CHANGED)
            .remove(KEY_SYNC_PAUSED)
            .remove(KEY_OVERLAY_STARTED)
            .remove(KEY_OUTSIDE_GAME)
            .remove(KEY_BRIGHTNESS_LOCKED)
            .remove(KEY_START_TEMP)
            .remove(KEY_START_BATTERY)
            .remove(KEY_SESSION_RAM_FREED)
            .apply()

        return active != null || hadDnd || hadSyncSaved || hadBrightnessLocked || hadRefreshRateLocked || hadWifiLowLatency
    }

    fun openDndSettings() {
        val intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun hasOverlayPermission(): Boolean = Settings.canDrawOverlays(context)

    fun openOverlayPermissionSettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun openSystemStorageSettings() {
        val intent = Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun hasUsageStatsPermission(): Boolean {
        return runCatching {
            val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            @Suppress("DEPRECATION")
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.packageName
                )
            } else {
                appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.packageName
                )
            }
            if (mode == AppOpsManager.MODE_ALLOWED) {
                true
            } else if (mode == AppOpsManager.MODE_DEFAULT) {
                context.checkCallingOrSelfPermission(android.Manifest.permission.PACKAGE_USAGE_STATS) ==
                    PackageManager.PERMISSION_GRANTED
            } else {
                false
            }
        }.getOrDefault(false)
    }

    fun openUsageStatsPermissionSettings() {
        val specificIntent = Intent(
            Settings.ACTION_USAGE_ACCESS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val openedSpecific = runCatching {
            context.startActivity(specificIntent)
            true
        }.getOrDefault(false)
        if (!openedSpecific) {
            val generalIntent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(generalIntent) }
        }
    }

    fun detectForegroundPackage(lookbackMs: Long = 20_000L): String? {
        if (!hasUsageStatsPermission()) return null
        return runCatching {
            val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
                ?: return@runCatching null
            val now = System.currentTimeMillis()
            val events = usm.queryEvents(now - lookbackMs, now)
            val event = UsageEvents.Event()
            var latestPkg: String? = null
            var latestTime = 0L
            while (events != null && events.hasNextEvent()) {
                events.getNextEvent(event)
                if (event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND &&
                    event.timeStamp >= latestTime &&
                    !event.packageName.isNullOrBlank()
                ) {
                    latestTime = event.timeStamp
                    latestPkg = event.packageName
                }
            }
            if (latestPkg != null) return@runCatching latestPkg
            val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 60_000L, now)
            stats?.maxByOrNull { it.lastTimeUsed }?.packageName
        }.getOrNull()
    }

    fun getLauncherPackages(): Set<String> {
        return runCatching {
            val pm = context.packageManager
            val homeIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
            }
            val infos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(homeIntent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(homeIntent, 0)
            }
            infos.mapNotNull { it.activityInfo?.packageName }.toSet()
        }.getOrDefault(emptySet())
    }

    fun supportsFreeformWindows(): Boolean {
        val pm = context.packageManager
        val hasFeature = pm.hasSystemFeature(PackageManager.FEATURE_FREEFORM_WINDOW_MANAGEMENT)
        val devFreeformEnabled = runCatching {
            val cr = context.contentResolver
            Settings.Global.getInt(cr, "enable_freeform_support", 0) == 1 ||
                Settings.Global.getInt(cr, "force_resizable_activities", 0) == 1
        }.getOrDefault(false)
        return hasFeature || devFreeformEnabled
    }

    fun openDeveloperOptionsForFreeform() {
        val devIntent = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val opened = runCatching {
            context.startActivity(devIntent)
            true
        }.getOrDefault(false)
        if (!opened) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_SETTINGS).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
            }
        }
    }

    fun launchAppInFloatingOrQuickSwitch(packageName: String, preferFreeform: Boolean): Boolean {
        val pm = context.packageManager
        val launchIntent = pm.getLaunchIntentForPackage(packageName) ?: return false

        if (preferFreeform && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val metrics = context.resources.displayMetrics
            val isLandscape = metrics.widthPixels > metrics.heightPixels
            val width = if (isLandscape) {
                (metrics.widthPixels * 0.44f).toInt().coerceAtLeast(360)
            } else {
                (metrics.widthPixels * 0.80f).toInt().coerceAtLeast(320)
            }
            val height = if (isLandscape) {
                (metrics.heightPixels * 0.82f).toInt().coerceAtLeast(360)
            } else {
                (metrics.heightPixels * 0.56f).toInt().coerceAtLeast(420)
            }
            val left = ((metrics.widthPixels - width) / 2).coerceAtLeast(16)
            val top = ((metrics.heightPixels - height) / 3).coerceAtLeast(24)
            val bounds = Rect(left, top, left + width, top + height)

            val freeformAttempt = runCatching {
                val options = ActivityOptions.makeBasic()
                options.setLaunchBounds(bounds)
                runCatching {
                    val method = ActivityOptions::class.java.getMethod(
                        "setLaunchWindowingMode",
                        Int::class.javaPrimitiveType
                    )
                    method.invoke(options, 5)
                }
                val bundle = options.toBundle().apply {
                    putInt("android.activity.windowingMode", 5)
                }
                val freeformIntent = Intent(launchIntent).apply {
                    addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_MULTIPLE_TASK or
                            Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT
                    )
                }
                context.startActivity(freeformIntent, bundle)
                true
            }.getOrDefault(false)

            if (freeformAttempt) {
                markOutsideActiveGame(true)
                return true
            }
        }

        return runCatching {
            val fallbackIntent = pm.getLaunchIntentForPackage(packageName)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            } ?: return false
            context.startActivity(fallbackIntent)
            markOutsideActiveGame(true)
            true
        }.getOrDefault(false)
    }

    fun launchGame(packageName: String): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            markOutsideActiveGame(false)
            true
        }.getOrDefault(false)
    }

    fun applyGenrePreset(
        base: GameProfileEntity,
        preset: GameGenrePreset,
        snapshot: TelemetrySnapshot
    ): GameProfileEntity = when (preset) {
        GameGenrePreset.MOBA_PING -> base.copy(
            genrePreset = GameGenrePreset.MOBA_PING.name,
            performanceMode = PerformanceMode.PERFORMANCE.name,
            graphicsPreset = GraphicsPreset.SMOOTH.name,
            targetFps = if (snapshot.ramTotalMb >= 6000) 90 else 60,
            resolutionScalePercent = 90,
            enableFocusMode = true,
            autoCleanCache = true,
            launchFloatingOverlay = true,
            networkPriorityMonitor = true,
            pauseAutoSync = true,
            autoRestoreOnExit = true,
            targetBrightnessPercent = 75
        )
        GameGenrePreset.HEAVY_OPEN_WORLD -> base.copy(
            genrePreset = GameGenrePreset.HEAVY_OPEN_WORLD.name,
            performanceMode = PerformanceMode.PERFORMANCE.name,
            graphicsPreset = if (snapshot.ramTotalMb >= 7500) GraphicsPreset.BALANCED.name else GraphicsPreset.SMOOTH.name,
            targetFps = 60,
            resolutionScalePercent = if (snapshot.temperatureCelsius >= 38f) 85 else 90,
            enableFocusMode = true,
            autoCleanCache = true,
            launchFloatingOverlay = true,
            networkPriorityMonitor = false,
            pauseAutoSync = true,
            autoRestoreOnExit = true,
            targetBrightnessPercent = 70
        )
        GameGenrePreset.CASUAL_SAVER -> base.copy(
            genrePreset = GameGenrePreset.CASUAL_SAVER.name,
            performanceMode = PerformanceMode.SAVER.name,
            graphicsPreset = GraphicsPreset.SMOOTH.name,
            targetFps = 60,
            resolutionScalePercent = 85,
            enableFocusMode = false,
            autoCleanCache = false,
            launchFloatingOverlay = false,
            networkPriorityMonitor = false,
            pauseAutoSync = false,
            autoRestoreOnExit = true,
            targetBrightnessPercent = 60
        )
        GameGenrePreset.CUSTOM -> base.copy(genrePreset = GameGenrePreset.CUSTOM.name)
    }

    fun recommendProfileForDevice(
        base: GameProfileEntity,
        snapshot: TelemetrySnapshot
    ): GameProfileEntity {
        val totalRamGb = snapshot.ramTotalMb / 1024f
        val isWarm = snapshot.temperatureCelsius >= 38.5f

        return when {
            isWarm -> base.copy(
                performanceMode = PerformanceMode.BALANCED.name,
                graphicsPreset = GraphicsPreset.SMOOTH.name,
                targetFps = 60,
                resolutionScalePercent = 85,
                targetBrightnessPercent = 65
            )
            totalRamGb >= 7.5f && snapshot.cpuCores >= 8 -> base.copy(
                performanceMode = PerformanceMode.PERFORMANCE.name,
                graphicsPreset = GraphicsPreset.HD.name,
                targetFps = 90,
                resolutionScalePercent = 100,
                targetBrightnessPercent = 80
            )
            totalRamGb >= 5.0f -> base.copy(
                performanceMode = PerformanceMode.PERFORMANCE.name,
                graphicsPreset = GraphicsPreset.BALANCED.name,
                targetFps = 60,
                resolutionScalePercent = 90,
                targetBrightnessPercent = 75
            )
            else -> base.copy(
                performanceMode = PerformanceMode.BALANCED.name,
                graphicsPreset = GraphicsPreset.SMOOTH.name,
                targetFps = 60,
                resolutionScalePercent = 75,
                targetBrightnessPercent = 70
            )
        }
    }

    suspend fun scanInstalledApps(): List<InstalledAppInfo> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(mainIntent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(mainIntent, 0)
        }

        val seen = HashSet<String>()
        resolveInfos.mapNotNull { info ->
            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
            if (pkg == context.packageName || !seen.add(pkg)) return@mapNotNull null
            val appInfo = info.activityInfo.applicationInfo
            val label = info.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: pkg
            val isGame = isGameApplication(appInfo)
            InstalledAppInfo(packageName = pkg, label = label, isGame = isGame)
        }.sortedWith(compareByDescending<InstalledAppInfo> { it.isGame }.thenBy { it.label.lowercase() })
    }

    fun detectInstalledMessengers(installedApps: List<InstalledAppInfo>): List<QuickChatAppEntity> {
        val byPkg = installedApps.associateBy { it.packageName }
        val result = mutableListOf<QuickChatAppEntity>()
        KNOWN_MESSENGER_PACKAGES.forEachIndexed { idx, pkg ->
            val app = byPkg[pkg]
            if (app != null) {
                result.add(
                    QuickChatAppEntity(
                        packageName = app.packageName,
                        label = app.label,
                        isEnabled = true,
                        sortOrder = idx,
                        preferFreeformWindow = true
                    )
                )
            }
        }
        return result
    }

    private fun isGameApplication(appInfo: ApplicationInfo): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            appInfo.category == ApplicationInfo.CATEGORY_GAME
        ) {
            return true
        }
        @Suppress("DEPRECATION")
        return (appInfo.flags and ApplicationInfo.FLAG_IS_GAME) != 0
    }

    private fun customIconFile(): File = File(context.filesDir, "custom_app_icon.png")

    fun loadCustomAppIconBitmap(): Bitmap? {
        val file = customIconFile()
        if (!file.exists() || file.length() == 0L) return null
        return runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
    }

    suspend fun saveCustomAppIcon(uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val rawBitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            } ?: return@runCatching null

            val side = min(rawBitmap.width, rawBitmap.height).coerceAtLeast(1)
            val xOffset = (rawBitmap.width - side) / 2
            val yOffset = (rawBitmap.height - side) / 2
            val cropped = Bitmap.createBitmap(rawBitmap, xOffset, yOffset, side, side)
            val scaled = Bitmap.createScaledBitmap(cropped, 256, 256, true)

            FileOutputStream(customIconFile()).use { out ->
                scaled.compress(Bitmap.CompressFormat.PNG, 100, out)
            }

            updateDynamicShortcutIcon(scaled)
            scaled
        }.getOrNull()
    }

    fun resetCustomAppIcon() {
        runCatching {
            customIconFile().delete()
            updateDynamicShortcutIcon(null)
        }
    }

    private fun updateDynamicShortcutIcon(customBitmap: Bitmap?) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        runCatching {
            val sm = context.getSystemService(ShortcutManager::class.java) ?: return
            val icon = if (customBitmap != null) {
                Icon.createWithBitmap(customBitmap)
            } else {
                Icon.createWithResource(context, R.drawable.ic_launcher_logo)
            }
            val launchIntent = Intent(context, MainActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val shortcut = ShortcutInfo.Builder(context, "lunbooster_custom_icon")
                .setShortLabel(context.getString(R.string.app_name))
                .setLongLabel(context.getString(R.string.app_name))
                .setIcon(icon)
                .setIntent(launchIntent)
                .build()
            sm.updateShortcuts(listOf(shortcut))
        }
    }

    fun pinCustomAppIconShortcut(customBitmap: Bitmap?): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        return runCatching {
            val sm = context.getSystemService(ShortcutManager::class.java) ?: return false
            if (!sm.isRequestPinShortcutSupported) return false
            val icon = if (customBitmap != null) {
                Icon.createWithBitmap(customBitmap)
            } else {
                Icon.createWithResource(context, R.drawable.ic_launcher_logo)
            }
            val launchIntent = Intent(context, MainActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val shortcut = ShortcutInfo.Builder(context, "lunbooster_custom_icon")
                .setShortLabel(context.getString(R.string.app_name))
                .setLongLabel(context.getString(R.string.app_name))
                .setIcon(icon)
                .setIntent(launchIntent)
                .build()
            sm.requestPinShortcut(shortcut, null)
        }.getOrDefault(false)
    }
}

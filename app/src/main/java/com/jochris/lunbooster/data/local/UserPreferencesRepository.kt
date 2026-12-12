package com.jochris.lunbooster.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.jochris.lunbooster.data.model.AppIconVariant
import com.jochris.lunbooster.data.model.CrosshairColor
import com.jochris.lunbooster.data.model.CrosshairStyle
import com.jochris.lunbooster.data.model.DarkModeOption
import com.jochris.lunbooster.data.model.OverlaySide
import com.jochris.lunbooster.data.model.OverlayStyle
import com.jochris.lunbooster.data.model.RecorderAudioSource
import com.jochris.lunbooster.data.model.RecorderBitrate
import com.jochris.lunbooster.data.model.RecorderFps
import com.jochris.lunbooster.data.model.RecorderResolution
import com.jochris.lunbooster.data.model.ThemePalette
import com.jochris.lunbooster.data.model.UserPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.lunBoosterDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "lunbooster_prefs"
)

class UserPreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME_PALETTE = stringPreferencesKey("theme_palette_v2")
        val DARK_MODE = stringPreferencesKey("dark_mode_v2")
        val ICON_VARIANT = stringPreferencesKey("icon_variant")
        val OVERLAY_STYLE = stringPreferencesKey("overlay_style")
        val OVERLAY_SIDE = stringPreferencesKey("overlay_side")
        val THERMAL_ALERT_ENABLED = booleanPreferencesKey("thermal_alert_enabled")
        val THERMAL_THRESHOLD = floatPreferencesKey("thermal_threshold")
        val AUTO_CACHE_CLEAN = booleanPreferencesKey("auto_cache_clean")
        val MINI_HUD_ENABLED = booleanPreferencesKey("mini_hud_enabled")
        val CROSSHAIR_ENABLED = booleanPreferencesKey("crosshair_enabled")
        val CROSSHAIR_STYLE = stringPreferencesKey("crosshair_style")
        val CROSSHAIR_COLOR = stringPreferencesKey("crosshair_color")
        val AUTO_DETECT_GAME_ENABLED = booleanPreferencesKey("auto_detect_game_enabled")
        val RECORDER_AUDIO_SOURCE = stringPreferencesKey("recorder_audio_source")
        val RECORDER_RESOLUTION = stringPreferencesKey("recorder_resolution")
        val RECORDER_FPS = stringPreferencesKey("recorder_fps")
        val RECORDER_BITRATE = stringPreferencesKey("recorder_bitrate")
        val RECORDER_MIC_GAIN = intPreferencesKey("recorder_mic_gain_percent")
        val RECORDER_COUNTDOWN_SECONDS = intPreferencesKey("recorder_countdown_seconds")
        val ADB_ENGINE_ENABLED = booleanPreferencesKey("adb_engine_enabled")
        val ADB_FORCE_STOP_BG = booleanPreferencesKey("adb_force_stop_bg")
        val ADB_GAME_MODE_PERF = booleanPreferencesKey("adb_game_mode_perf")
        val ADB_TRIM_SYSTEM_CACHE = booleanPreferencesKey("adb_trim_system_cache")
        val ADB_COMPILE_SPEED_PROFILE = booleanPreferencesKey("adb_compile_speed_profile")
        val ADB_PAIRED = booleanPreferencesKey("adb_paired")
        val ADB_LAST_CONNECT_PORT = intPreferencesKey("adb_last_connect_port")
        val ADB_LAST_PAIRING_PORT = intPreferencesKey("adb_last_pairing_port")
        val NATIVE_PEAK_REFRESH_LOCK = booleanPreferencesKey("native_peak_refresh_lock")
        val NATIVE_WIFI_LOW_LATENCY = booleanPreferencesKey("native_wifi_low_latency")
        val NATIVE_ZERO_POLLING_SLEEP = booleanPreferencesKey("native_zero_polling_sleep")
        val DISMISSED_NOTICE_IDS = stringSetPreferencesKey("dismissed_notice_ids")
        val NOTIFIED_NOTICE_IDS = stringSetPreferencesKey("notified_notice_ids")
    }

    val preferencesFlow: Flow<UserPreferences> = context.lunBoosterDataStore.data.map { prefs ->
        UserPreferences(
            themePalette = prefs[Keys.THEME_PALETTE]?.let { runCatching { ThemePalette.valueOf(it) }.getOrNull() }
                ?: ThemePalette.CRIMSON_MECHA,
            darkModeOption = prefs[Keys.DARK_MODE]?.let { runCatching { DarkModeOption.valueOf(it) }.getOrNull() }
                ?: DarkModeOption.DARK,
            iconVariant = prefs[Keys.ICON_VARIANT]?.let { runCatching { AppIconVariant.valueOf(it) }.getOrNull() }
                ?: AppIconVariant.LAVENDER,
            overlayStyle = prefs[Keys.OVERLAY_STYLE]?.let { runCatching { OverlayStyle.valueOf(it) }.getOrNull() }
                ?: OverlayStyle.EDGE_SIDEBAR,
            overlaySide = prefs[Keys.OVERLAY_SIDE]?.let { runCatching { OverlaySide.valueOf(it) }.getOrNull() }
                ?: OverlaySide.RIGHT,
            thermalAlertEnabled = prefs[Keys.THERMAL_ALERT_ENABLED] ?: true,
            thermalThresholdCelsius = prefs[Keys.THERMAL_THRESHOLD] ?: 40f,
            autoCacheCleanOnStart = prefs[Keys.AUTO_CACHE_CLEAN] ?: true,
            miniHudEnabled = prefs[Keys.MINI_HUD_ENABLED] ?: false,
            crosshairEnabled = prefs[Keys.CROSSHAIR_ENABLED] ?: false,
            crosshairStyle = prefs[Keys.CROSSHAIR_STYLE]?.let { runCatching { CrosshairStyle.valueOf(it) }.getOrNull() }
                ?: CrosshairStyle.CROSS_DOT,
            crosshairColor = prefs[Keys.CROSSHAIR_COLOR]?.let { runCatching { CrosshairColor.valueOf(it) }.getOrNull() }
                ?: CrosshairColor.NEON_GREEN,
            autoDetectGameEnabled = prefs[Keys.AUTO_DETECT_GAME_ENABLED] ?: false,
            recorderAudioSource = prefs[Keys.RECORDER_AUDIO_SOURCE]?.let { runCatching { RecorderAudioSource.valueOf(it) }.getOrNull() }
                ?: RecorderAudioSource.INTERNAL_AND_MIC,
            recorderResolution = prefs[Keys.RECORDER_RESOLUTION]?.let { runCatching { RecorderResolution.valueOf(it) }.getOrNull() }
                ?: RecorderResolution.RES_720P,
            recorderFps = prefs[Keys.RECORDER_FPS]?.let { runCatching { RecorderFps.valueOf(it) }.getOrNull() }
                ?: RecorderFps.FPS_60,
            recorderBitrate = prefs[Keys.RECORDER_BITRATE]?.let { runCatching { RecorderBitrate.valueOf(it) }.getOrNull() }
                ?: RecorderBitrate.BITRATE_8M,
            recorderMicGainPercent = (prefs[Keys.RECORDER_MIC_GAIN] ?: 100).coerceIn(50, 150),
            recorderCountdownSeconds = (prefs[Keys.RECORDER_COUNTDOWN_SECONDS] ?: 3).coerceIn(0, 10),
            adbEngineEnabled = prefs[Keys.ADB_ENGINE_ENABLED] ?: true,
            adbForceStopBackground = prefs[Keys.ADB_FORCE_STOP_BG] ?: true,
            adbGameModePerformance = prefs[Keys.ADB_GAME_MODE_PERF] ?: true,
            adbTrimSystemCache = prefs[Keys.ADB_TRIM_SYSTEM_CACHE] ?: true,
            adbCompileSpeedProfile = prefs[Keys.ADB_COMPILE_SPEED_PROFILE] ?: false,
            adbPaired = prefs[Keys.ADB_PAIRED] ?: false,
            adbLastConnectPort = (prefs[Keys.ADB_LAST_CONNECT_PORT] ?: 0).coerceIn(0, 65535),
            adbLastPairingPort = (prefs[Keys.ADB_LAST_PAIRING_PORT] ?: 0).coerceIn(0, 65535),
            nativePeakRefreshRateLock = prefs[Keys.NATIVE_PEAK_REFRESH_LOCK] ?: true,
            nativeWifiLowLatencyLock = prefs[Keys.NATIVE_WIFI_LOW_LATENCY] ?: true,
            nativeZeroPollingAutoSleep = prefs[Keys.NATIVE_ZERO_POLLING_SLEEP] ?: true,
            dismissedNoticeIds = prefs[Keys.DISMISSED_NOTICE_IDS] ?: emptySet(),
            notifiedNoticeIds = prefs[Keys.NOTIFIED_NOTICE_IDS] ?: emptySet()
        )
    }

    suspend fun getSnapshot(): UserPreferences = preferencesFlow.first()

    suspend fun setThemePalette(palette: ThemePalette) {
        context.lunBoosterDataStore.edit { it[Keys.THEME_PALETTE] = palette.name }
    }

    suspend fun setDarkModeOption(option: DarkModeOption) {
        context.lunBoosterDataStore.edit { it[Keys.DARK_MODE] = option.name }
    }

    suspend fun setIconVariant(variant: AppIconVariant) {
        context.lunBoosterDataStore.edit { it[Keys.ICON_VARIANT] = variant.name }
    }

    suspend fun setOverlayStyle(style: OverlayStyle) {
        context.lunBoosterDataStore.edit { it[Keys.OVERLAY_STYLE] = style.name }
    }

    suspend fun setOverlaySide(side: OverlaySide) {
        context.lunBoosterDataStore.edit { it[Keys.OVERLAY_SIDE] = side.name }
    }

    suspend fun setThermalAlertEnabled(enabled: Boolean) {
        context.lunBoosterDataStore.edit { it[Keys.THERMAL_ALERT_ENABLED] = enabled }
    }

    suspend fun setThermalThresholdCelsius(threshold: Float) {
        context.lunBoosterDataStore.edit {
            it[Keys.THERMAL_THRESHOLD] = threshold.coerceIn(36f, 48f)
        }
    }

    suspend fun setAutoCacheCleanOnStart(enabled: Boolean) {
        context.lunBoosterDataStore.edit { it[Keys.AUTO_CACHE_CLEAN] = enabled }
    }

    suspend fun setMiniHudEnabled(enabled: Boolean) {
        context.lunBoosterDataStore.edit { it[Keys.MINI_HUD_ENABLED] = enabled }
    }

    suspend fun setCrosshairEnabled(enabled: Boolean) {
        context.lunBoosterDataStore.edit { it[Keys.CROSSHAIR_ENABLED] = enabled }
    }

    suspend fun setCrosshairStyle(style: CrosshairStyle) {
        context.lunBoosterDataStore.edit { it[Keys.CROSSHAIR_STYLE] = style.name }
    }

    suspend fun setCrosshairColor(color: CrosshairColor) {
        context.lunBoosterDataStore.edit { it[Keys.CROSSHAIR_COLOR] = color.name }
    }

    suspend fun setAutoDetectGameEnabled(enabled: Boolean) {
        context.lunBoosterDataStore.edit { it[Keys.AUTO_DETECT_GAME_ENABLED] = enabled }
    }

    suspend fun setRecorderAudioSource(source: RecorderAudioSource) {
        context.lunBoosterDataStore.edit { it[Keys.RECORDER_AUDIO_SOURCE] = source.name }
    }

    suspend fun setRecorderResolution(resolution: RecorderResolution) {
        context.lunBoosterDataStore.edit { it[Keys.RECORDER_RESOLUTION] = resolution.name }
    }

    suspend fun setRecorderFps(fps: RecorderFps) {
        context.lunBoosterDataStore.edit { it[Keys.RECORDER_FPS] = fps.name }
    }

    suspend fun setRecorderBitrate(bitrate: RecorderBitrate) {
        context.lunBoosterDataStore.edit { it[Keys.RECORDER_BITRATE] = bitrate.name }
    }

    suspend fun setRecorderMicGainPercent(gainPercent: Int) {
        context.lunBoosterDataStore.edit {
            it[Keys.RECORDER_MIC_GAIN] = gainPercent.coerceIn(50, 150)
        }
    }

    suspend fun setRecorderCountdownSeconds(seconds: Int) {
        context.lunBoosterDataStore.edit {
            it[Keys.RECORDER_COUNTDOWN_SECONDS] = seconds.coerceIn(0, 10)
        }
    }

    suspend fun setAdbEngineEnabled(enabled: Boolean) {
        context.lunBoosterDataStore.edit { it[Keys.ADB_ENGINE_ENABLED] = enabled }
    }

    suspend fun setAdbForceStopBackground(enabled: Boolean) {
        context.lunBoosterDataStore.edit { it[Keys.ADB_FORCE_STOP_BG] = enabled }
    }

    suspend fun setAdbGameModePerformance(enabled: Boolean) {
        context.lunBoosterDataStore.edit { it[Keys.ADB_GAME_MODE_PERF] = enabled }
    }

    suspend fun setAdbTrimSystemCache(enabled: Boolean) {
        context.lunBoosterDataStore.edit { it[Keys.ADB_TRIM_SYSTEM_CACHE] = enabled }
    }

    suspend fun setAdbCompileSpeedProfile(enabled: Boolean) {
        context.lunBoosterDataStore.edit { it[Keys.ADB_COMPILE_SPEED_PROFILE] = enabled }
    }

    suspend fun setAdbPaired(paired: Boolean) {
        context.lunBoosterDataStore.edit { it[Keys.ADB_PAIRED] = paired }
    }

    suspend fun setAdbLastConnectPort(port: Int) {
        context.lunBoosterDataStore.edit {
            it[Keys.ADB_LAST_CONNECT_PORT] = port.coerceIn(0, 65535)
        }
    }

    suspend fun setAdbLastPairingPort(port: Int) {
        context.lunBoosterDataStore.edit {
            it[Keys.ADB_LAST_PAIRING_PORT] = port.coerceIn(0, 65535)
        }
    }

    suspend fun setNativePeakRefreshRateLock(enabled: Boolean) {
        context.lunBoosterDataStore.edit { it[Keys.NATIVE_PEAK_REFRESH_LOCK] = enabled }
    }

    suspend fun setNativeWifiLowLatencyLock(enabled: Boolean) {
        context.lunBoosterDataStore.edit { it[Keys.NATIVE_WIFI_LOW_LATENCY] = enabled }
    }

    suspend fun setNativeZeroPollingAutoSleep(enabled: Boolean) {
        context.lunBoosterDataStore.edit { it[Keys.NATIVE_ZERO_POLLING_SLEEP] = enabled }
    }

    suspend fun addDismissedNoticeId(noticeId: String) {
        if (noticeId.isBlank()) return
        context.lunBoosterDataStore.edit { prefs ->
            val current = prefs[Keys.DISMISSED_NOTICE_IDS] ?: emptySet()
            prefs[Keys.DISMISSED_NOTICE_IDS] = current + noticeId
        }
    }

    suspend fun addNotifiedNoticeId(noticeId: String) {
        if (noticeId.isBlank()) return
        context.lunBoosterDataStore.edit { prefs ->
            val current = prefs[Keys.NOTIFIED_NOTICE_IDS] ?: emptySet()
            prefs[Keys.NOTIFIED_NOTICE_IDS] = current + noticeId
        }
    }
}



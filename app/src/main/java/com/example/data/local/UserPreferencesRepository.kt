package com.example.data.local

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
import com.example.data.model.AppIconVariant
import com.example.data.model.CrosshairColor
import com.example.data.model.CrosshairStyle
import com.example.data.model.DarkModeOption
import com.example.data.model.OverlaySide
import com.example.data.model.OverlayStyle
import com.example.data.model.RecorderAudioSource
import com.example.data.model.RecorderBitrate
import com.example.data.model.RecorderFps
import com.example.data.model.RecorderResolution
import com.example.data.model.ThemePalette
import com.example.data.model.UserPreferences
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


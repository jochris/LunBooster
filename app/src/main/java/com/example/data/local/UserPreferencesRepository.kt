package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AppIconVariant
import com.example.data.model.DarkModeOption
import com.example.data.model.OverlaySide
import com.example.data.model.OverlayStyle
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
        val THEME_PALETTE = stringPreferencesKey("theme_palette")
        val DARK_MODE = stringPreferencesKey("dark_mode")
        val ICON_VARIANT = stringPreferencesKey("icon_variant")
        val OVERLAY_STYLE = stringPreferencesKey("overlay_style")
        val OVERLAY_SIDE = stringPreferencesKey("overlay_side")
        val THERMAL_ALERT_ENABLED = booleanPreferencesKey("thermal_alert_enabled")
        val THERMAL_THRESHOLD = floatPreferencesKey("thermal_threshold")
        val AUTO_CACHE_CLEAN = booleanPreferencesKey("auto_cache_clean")
    }

    val preferencesFlow: Flow<UserPreferences> = context.lunBoosterDataStore.data.map { prefs ->
        UserPreferences(
            themePalette = prefs[Keys.THEME_PALETTE]?.let { runCatching { ThemePalette.valueOf(it) }.getOrNull() }
                ?: ThemePalette.LAVENDER_MINT,
            darkModeOption = prefs[Keys.DARK_MODE]?.let { runCatching { DarkModeOption.valueOf(it) }.getOrNull() }
                ?: DarkModeOption.SYSTEM,
            iconVariant = prefs[Keys.ICON_VARIANT]?.let { runCatching { AppIconVariant.valueOf(it) }.getOrNull() }
                ?: AppIconVariant.LAVENDER,
            overlayStyle = prefs[Keys.OVERLAY_STYLE]?.let { runCatching { OverlayStyle.valueOf(it) }.getOrNull() }
                ?: OverlayStyle.EDGE_SIDEBAR,
            overlaySide = prefs[Keys.OVERLAY_SIDE]?.let { runCatching { OverlaySide.valueOf(it) }.getOrNull() }
                ?: OverlaySide.RIGHT,
            thermalAlertEnabled = prefs[Keys.THERMAL_ALERT_ENABLED] ?: true,
            thermalThresholdCelsius = prefs[Keys.THERMAL_THRESHOLD] ?: 40f,
            autoCacheCleanOnStart = prefs[Keys.AUTO_CACHE_CLEAN] ?: true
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
}

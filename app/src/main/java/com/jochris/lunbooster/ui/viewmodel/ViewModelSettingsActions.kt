package com.jochris.lunbooster.ui.viewmodel

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.net.Uri
import android.os.Build
import androidx.lifecycle.viewModelScope
import com.jochris.lunbooster.R
import com.jochris.lunbooster.data.local.QuickChatAppEntity
import com.jochris.lunbooster.data.model.CrosshairColor
import com.jochris.lunbooster.data.model.CrosshairStyle
import com.jochris.lunbooster.data.model.DarkModeOption
import com.jochris.lunbooster.data.model.InstalledAppInfo
import com.jochris.lunbooster.data.model.OverlaySide
import com.jochris.lunbooster.data.model.OverlayStyle
import com.jochris.lunbooster.data.model.RecorderAudioSource
import com.jochris.lunbooster.data.model.RecorderBitrate
import com.jochris.lunbooster.data.model.RecorderFps
import com.jochris.lunbooster.data.model.RecorderResolution
import com.jochris.lunbooster.data.model.ThemePalette
import com.jochris.lunbooster.system.*
import com.jochris.lunbooster.widget.LunBoosterWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

fun LunBoosterViewModel.openSystemStorageSettings() {
    boostEngine.openSystemStorageSettings()
}

fun LunBoosterViewModel.toggleFocusMode() {
    if (!boostEngine.hasDndPermission()) {
        boostEngine.openDndSettings()
        return
    }
    val target = !_isFocusModeActive.value
    if (boostEngine.setFocusMode(target)) {
        _isFocusModeActive.value = boostEngine.isFocusModeActive()
    }
}

fun LunBoosterViewModel.openDndPermissionSettings() {
    boostEngine.openDndSettings()
}

fun LunBoosterViewModel.toggleFloatingOverlay() {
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

fun LunBoosterViewModel.openOverlayPermissionSettings() {
    boostEngine.openOverlayPermissionSettings()
}

fun LunBoosterViewModel.openWriteSettingsPermissionSettings() {
    boostEngine.openWriteSettingsPermissionSettings()
}

fun LunBoosterViewModel.openUsageStatsPermissionSettings() {
    boostEngine.openUsageStatsPermissionSettings()
}

fun LunBoosterViewModel.toggleAutoDetectGame() {
    val currentlyActive = SmartGameWatcherService.isRunning.value || preferences.value.autoDetectGameEnabled
    setAutoDetectGameEnabled(!currentlyActive)
}

fun LunBoosterViewModel.setAutoDetectGameEnabled(enabled: Boolean) {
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

fun LunBoosterViewModel.openDeveloperOptionsForFreeform() {
    boostEngine.openDeveloperOptionsForFreeform()
}

fun LunBoosterViewModel.toggleQuickChatApp(app: QuickChatAppEntity, enabled: Boolean) {
    viewModelScope.launch {
        repository.upsertQuickChatApp(app.copy(isEnabled = enabled))
        FloatingBoosterService.refreshStyle(appContext)
    }
}

fun LunBoosterViewModel.addInstalledAppAsQuickChat(app: InstalledAppInfo) {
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

fun LunBoosterViewModel.removeQuickChatApp(packageName: String) {
    viewModelScope.launch {
        repository.removeQuickChatApp(packageName)
        FloatingBoosterService.refreshStyle(appContext)
    }
}

fun LunBoosterViewModel.testLaunchQuickChat(app: QuickChatAppEntity) {
    boostEngine.launchAppInFloatingOrQuickSwitch(app.packageName, app.preferFreeformWindow)
}

fun LunBoosterViewModel.setThemePalette(palette: ThemePalette) {
    if (_preferences.value.themePalette == palette) return
    updatePrefsInstant(
        transform = { it.copy(themePalette = palette) },
        persist = {
            repository.setThemePalette(palette)
            FloatingBoosterService.refreshStyle(appContext)
        }
    )
}

fun LunBoosterViewModel.setDarkModeOption(option: DarkModeOption) {
    if (_preferences.value.darkModeOption == option) return
    updatePrefsInstant(
        transform = { it.copy(darkModeOption = option) },
        persist = { repository.setDarkModeOption(option) }
    )
}

fun LunBoosterViewModel.uploadCustomAppIcon(uri: Uri) {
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

fun LunBoosterViewModel.resetCustomAppIcon() {
    viewModelScope.launch {
        boostEngine.resetCustomAppIcon()
        _customAppIcon.value = null
        FloatingBoosterService.refreshStyle(appContext)
        _snackbarMessage.value = appContext.getString(R.string.icon_reset_note)
    }
}

fun LunBoosterViewModel.pinCustomIconShortcut() {
    boostEngine.pinCustomAppIconShortcut(_customAppIcon.value)
}

fun LunBoosterViewModel.setOverlayStyle(style: OverlayStyle) {
    updatePrefsInstant(
        transform = { it.copy(overlayStyle = style) },
        persist = {
            repository.setOverlayStyle(style)
            FloatingBoosterService.refreshStyle(appContext)
        }
    )
}

fun LunBoosterViewModel.setOverlaySide(side: OverlaySide) {
    updatePrefsInstant(
        transform = { it.copy(overlaySide = side) },
        persist = {
            repository.setOverlaySide(side)
            FloatingBoosterService.refreshStyle(appContext)
        }
    )
}

fun LunBoosterViewModel.setMiniHudEnabled(enabled: Boolean) {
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

fun LunBoosterViewModel.setCrosshairEnabled(enabled: Boolean) {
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

fun LunBoosterViewModel.setCrosshairStyle(style: CrosshairStyle) {
    updatePrefsInstant(
        transform = { it.copy(crosshairStyle = style) },
        persist = {
            repository.setCrosshairStyle(style)
            FloatingBoosterService.refreshStyle(appContext)
        }
    )
}

fun LunBoosterViewModel.setCrosshairColor(color: CrosshairColor) {
    updatePrefsInstant(
        transform = { it.copy(crosshairColor = color) },
        persist = {
            repository.setCrosshairColor(color)
            FloatingBoosterService.refreshStyle(appContext)
        }
    )
}

fun LunBoosterViewModel.setThermalAlertEnabled(enabled: Boolean) {
    updatePrefsInstant(
        transform = { it.copy(thermalAlertEnabled = enabled) },
        persist = { repository.setThermalAlertEnabled(enabled) }
    )
}

fun LunBoosterViewModel.setThermalThreshold(celsius: Float) {
    updatePrefsInstant(
        transform = { it.copy(thermalThresholdCelsius = celsius) },
        persist = { repository.setThermalThresholdCelsius(celsius) }
    )
}

fun LunBoosterViewModel.setAutoCacheCleanOnStart(enabled: Boolean) {
    updatePrefsInstant(
        transform = { it.copy(autoCacheCleanOnStart = enabled) },
        persist = { repository.setAutoCacheCleanOnStart(enabled) }
    )
}

fun LunBoosterViewModel.setRecorderAudioSource(source: RecorderAudioSource) {
    updatePrefsInstant(
        transform = { it.copy(recorderAudioSource = source) },
        persist = { repository.setRecorderAudioSource(source) }
    )
}

fun LunBoosterViewModel.setRecorderResolution(resolution: RecorderResolution) {
    updatePrefsInstant(
        transform = { it.copy(recorderResolution = resolution) },
        persist = { repository.setRecorderResolution(resolution) }
    )
}

fun LunBoosterViewModel.setRecorderFps(fps: RecorderFps) {
    updatePrefsInstant(
        transform = { it.copy(recorderFps = fps) },
        persist = { repository.setRecorderFps(fps) }
    )
}

fun LunBoosterViewModel.setRecorderBitrate(bitrate: RecorderBitrate) {
    updatePrefsInstant(
        transform = { it.copy(recorderBitrate = bitrate) },
        persist = { repository.setRecorderBitrate(bitrate) }
    )
}

fun LunBoosterViewModel.setRecorderMicGainPercent(gainPercent: Int) {
    updatePrefsInstant(
        transform = { it.copy(recorderMicGainPercent = gainPercent) },
        persist = { repository.setRecorderMicGainPercent(gainPercent) }
    )
}

fun LunBoosterViewModel.setRecorderCountdownSeconds(seconds: Int) {
    val clamped = seconds.coerceIn(0, 10)
    updatePrefsInstant(
        transform = { it.copy(recorderCountdownSeconds = clamped) },
        persist = { repository.setRecorderCountdownSeconds(clamped) }
    )
}

fun LunBoosterViewModel.setNativePeakRefreshRateLock(enabled: Boolean) {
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

fun LunBoosterViewModel.setNativeWifiLowLatencyLock(enabled: Boolean) {
    updatePrefsInstant(
        transform = { it.copy(nativeWifiLowLatencyLock = enabled) },
        persist = {
            repository.setNativeWifiLowLatencyLock(enabled)
            boostEngine.setWifiLowLatencyLock(enabled)
        }
    )
}

fun LunBoosterViewModel.setNativeZeroPollingAutoSleep(enabled: Boolean) {
    updatePrefsInstant(
        transform = { it.copy(nativeZeroPollingAutoSleep = enabled) },
        persist = { repository.setNativeZeroPollingAutoSleep(enabled) }
    )
}

fun LunBoosterViewModel.requestPinHomeWidget() {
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


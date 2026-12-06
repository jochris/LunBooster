package com.example.system

import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.util.TypedValue
import android.view.Choreographer
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.TextView
import android.widget.Toast
import com.example.R
import com.example.data.local.BoostSessionLogEntity
import com.example.data.model.AdbConnectionStatus
import com.example.data.model.PerformanceMode
import com.example.data.model.TelemetrySnapshot
import com.example.data.model.UserPreferences
import com.example.widget.LunBoosterWidgetProvider
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun FloatingBoosterService.updateRecordingUiState(
    elapsedSeconds: Int,
    crimsonRecord: Int = OverlayThemeHelper.COLOR_CRIMSON_PRIMARY,
    accentColor: Int = currentPanelAccentColor,
    @Suppress("UNUSED_PARAMETER") emeraldNeon: Int = OverlayThemeHelper.COLOR_TEMP_GREEN
) {
    val isRec = captureEngine.isRecording.value
    val timeStr = captureEngine.formatElapsed(elapsedSeconds)

    recTileRefs?.let { refs ->
        if (isRec) {
            // Pulsing red effect on odd/even seconds + timer 00:12 label
            val pulseAlpha = if (elapsedSeconds % 2 == 0) 0x42 else 0x24
            refs.container.background = TacticalChamferBoxDrawable(
                context = this,
                fillColor = OverlayThemeHelper.withAlpha(crimsonRecord, pulseAlpha),
                strokeColor = crimsonRecord,
                bracketColor = crimsonRecord,
                cutDp = 8.5f,
                otherCutDp = 3f,
                showBrackets = true,
                strokeWidthDp = 1.3f,
                bracketStrokeDp = 1.8f,
                bracketArmDp = 7.5f
            )
            refs.iconView.setColorFilter(crimsonRecord)
            refs.iconView.alpha = if (elapsedSeconds % 2 == 0) 1.0f else 0.65f
            refs.labelView.text = timeStr
            refs.labelView.setTextColor(Color.WHITE)
        } else {
            refs.iconView.alpha = 1.0f
            refs.labelView.text = "REC"
            OverlayThemeHelper.applyRogQuickTileStyle(
                context = this,
                refs = refs,
                active = false,
                accentColor = accentColor
            )
        }
    }

    val statusDotColor = if (isRec) crimsonRecord else accentColor
    headerStatusDotView?.background = TacticalChamferBoxDrawable(
        context = this,
        fillColor = statusDotColor,
        strokeColor = statusDotColor,
        cutDp = 1.8f,
        otherCutDp = 0.8f,
        showBrackets = false,
        strokeWidthDp = 0.5f
    )
}

internal fun FloatingBoosterService.refreshPerformanceModeButtons(accentColor: Int = currentPanelAccentColor) {
    saverModeBtn?.let {
        OverlayThemeHelper.applyRogModeButtonStyle(
            context = this,
            button = it,
            mode = PerformanceMode.SAVER,
            selectedMode = selectedPerformanceMode,
            accentColor = accentColor
        )
    }
    balancedModeBtn?.let {
        OverlayThemeHelper.applyRogModeButtonStyle(
            context = this,
            button = it,
            mode = PerformanceMode.BALANCED,
            selectedMode = selectedPerformanceMode,
            accentColor = accentColor
        )
    }
    xBoostModeBtn?.let {
        OverlayThemeHelper.applyRogModeButtonStyle(
            context = this,
            button = it,
            mode = PerformanceMode.PERFORMANCE,
            selectedMode = selectedPerformanceMode,
            accentColor = accentColor
        )
    }
}

internal fun FloatingBoosterService.applyRogPerformanceMode(
    mode: PerformanceMode,
    accentColor: Int = currentPanelAccentColor
) {
    savePerformanceMode(mode)
    refreshPerformanceModeButtons(accentColor)

    serviceScope.launch {
        val prefs = prefsRepository.getSnapshot()
        when (mode) {
            PerformanceMode.SAVER -> {
                if (boostEngine.hasWriteSettingsPermission()) {
                    boostEngine.setPeakRefreshRateLock(false)
                }
                boostEngine.setWifiLowLatencyLock(false)
                boostEngine.restoreBackgroundAutoSync()
                boostEngine.applyNativeGameModeAndAdpfHint(targetFps = 60, isLoading = false)
                Toast.makeText(applicationContext, "ROG MODE: SAVER", Toast.LENGTH_SHORT).show()
            }
            PerformanceMode.BALANCED -> {
                if (boostEngine.hasWriteSettingsPermission()) {
                    boostEngine.setPeakRefreshRateLock(false)
                }
                boostEngine.setWifiLowLatencyLock(prefs.nativeWifiLowLatencyLock)
                boostEngine.restoreBackgroundAutoSync()
                boostEngine.performBoost(cleanCache = false, targetFps = 60)
                Toast.makeText(applicationContext, "ROG MODE: BALANCED", Toast.LENGTH_SHORT).show()
            }
            PerformanceMode.PERFORMANCE -> {
                val peakHz = boostEngine.getDevicePeakRefreshRateHz()
                if (boostEngine.hasWriteSettingsPermission()) {
                    boostEngine.setPeakRefreshRateLock(true)
                }
                boostEngine.setWifiLowLatencyLock(true)
                boostEngine.pauseBackgroundAutoSync()
                val res = boostEngine.performBoost(cleanCache = true, targetFps = peakHz)
                withContext(Dispatchers.IO) {
                    database.boostSessionLogDao().insertLog(
                        BoostSessionLogEntity(
                            ramFreedMb = res.ramFreedMb,
                            cacheCleanedMb = res.cacheCleanedMb,
                            temperatureBeforeC = res.tempBeforeC,
                            temperatureAfterC = res.tempAfterC,
                            triggerSource = "ROG X-BOOST"
                        )
                    )
                }
                if (prefs.adbPaired && prefs.adbEngineEnabled) {
                    val activeGamePkg = boostEngine.getActiveGamingSession()?.packageName
                    InternalAdbEngine.executeOnDemandOptimization(
                        context = applicationContext,
                        prefs = prefs,
                        targetGamePackages = listOfNotNull(activeGamePkg)
                    )
                }
                LunBoosterWidgetProvider.requestRefreshAll(applicationContext)
                Toast.makeText(
                    applicationContext,
                    "X-BOOST ACTIVE • +${res.ramFreedMb} MB RAM",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
        updatePanelTelemetry()
    }
}

internal fun FloatingBoosterService.applyTelemetrySnapshotToRogPanel(
    snap: TelemetrySnapshot,
    prefs: UserPreferences
) {
    // Zone 1: Clock, ADB Pill, Battery %
    headerClockView?.text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
    headerBatteryTextView?.text = "${snap.batteryPercent}%"

    val adbReady = (prefs.adbPaired || InternalAdbEngine.runtimeState.value.status == AdbConnectionStatus.CONNECTED_READY) &&
        prefs.adbEngineEnabled
    val adbColor = if (adbReady) OverlayThemeHelper.COLOR_ADB_ON else Color.argb(145, 160, 174, 198)
    headerAdbLabelView?.apply {
        text = if (adbReady) "ADB ON" else "ADB OFF"
        setTextColor(adbColor)
    }
    headerAdbDotView?.background = TacticalChamferBoxDrawable(
        context = this,
        fillColor = adbColor,
        strokeColor = adbColor,
        cutDp = 1.5f,
        otherCutDp = 0.8f,
        showBrackets = false,
        strokeWidthDp = 0.5f
    )
    headerAdbPillContainer?.background = TacticalChamferBoxDrawable(
        context = this,
        fillColor = if (adbReady) OverlayThemeHelper.withAlpha(OverlayThemeHelper.COLOR_ADB_ON, 0x22) else OverlayThemeHelper.COLOR_TILE_INACTIVE_BG,
        strokeColor = if (adbReady) OverlayThemeHelper.withAlpha(OverlayThemeHelper.COLOR_ADB_ON, 190) else OverlayThemeHelper.COLOR_TILE_INACTIVE_BORDER,
        bracketColor = adbColor,
        cutDp = 5f,
        otherCutDp = 2f,
        showBrackets = adbReady,
        strokeWidthDp = 1.0f,
        bracketStrokeDp = 1.4f,
        bracketArmDp = 5f
    )

    // Zone 2: Live Telemetry Ribbon (FPS, CPU, RAM, TEMP)
    val peakHz = boostEngine.getDevicePeakRefreshRateHz().coerceAtLeast(60)
    fpsCellRefs?.let { cell ->
        cell.valueText.text = "$currentMeasuredFps"
        cell.progressBar?.setProgress(currentMeasuredFps.toFloat() / peakHz.toFloat())
    }

    cpuCellRefs?.let { cell ->
        val cpuPct = snap.cpuLoadPercent.coerceIn(1, 100)
        cell.valueText.text = "${cpuPct}%"
        cell.progressBar?.setProgress(cpuPct / 100f)
    }

    ramCellRefs?.let { cell ->
        val usedGb = snap.ramUsedMb / 1024f
        cell.valueText.text = if (snap.ramTotalMb >= 1024L) {
            String.format(Locale.US, "%.1fGB", usedGb)
        } else {
            "${snap.ramPercent}%"
        }
        cell.progressBar?.setProgress((snap.ramPercentExact / 100f).coerceIn(0.05f, 1f))
    }

    tempCellRefs?.let { cell ->
        val tempC = snap.temperatureCelsius
        val tempColor = OverlayThemeHelper.dynamicTempColor(tempC)
        cell.valueText.text = String.format(Locale.US, "%.1f°C", tempC)
        cell.valueText.setTextColor(tempColor)
        val tempFraction = ((tempC - 25f) / 25f).coerceIn(0.1f, 1f)
        cell.progressBar?.setProgress(tempFraction, tempColor)
    }

    // Zone 4: Sync toggle tiles with live system states
    focusTileRefs?.let {
        OverlayThemeHelper.applyRogQuickTileStyle(
            context = this,
            refs = it,
            active = boostEngine.isFocusModeActive(),
            accentColor = currentPanelAccentColor
        )
    }
    brightTileRefs?.let {
        OverlayThemeHelper.applyRogQuickTileStyle(
            context = this,
            refs = it,
            active = boostEngine.isBrightnessLocked(),
            accentColor = currentPanelAccentColor
        )
    }
    hudTileRefs?.let {
        OverlayThemeHelper.applyRogQuickTileStyle(
            context = this,
            refs = it,
            active = prefs.miniHudEnabled,
            accentColor = currentPanelAccentColor
        )
    }
    aimTileRefs?.let {
        OverlayThemeHelper.applyRogQuickTileStyle(
            context = this,
            refs = it,
            active = prefs.crosshairEnabled,
            accentColor = currentPanelAccentColor
        )
    }
}

internal fun FloatingBoosterService.updatePanelTelemetry() {
    serviceScope.launch {
        val (snap, prefs) = withContext(Dispatchers.IO) {
            telemetryEngine.captureSnapshot(measureNetworkPing = false) to prefsRepository.getSnapshot()
        }
        applyTelemetrySnapshotToRogPanel(snap, prefs)
    }
}

internal fun FloatingBoosterService.updateFocusButtonStyle(
    @Suppress("UNUSED_PARAMETER") activeNeonColor: Int,
    accentColor: Int
) {
    focusTileRefs?.let {
        OverlayThemeHelper.applyRogQuickTileStyle(
            context = this,
            refs = it,
            active = boostEngine.isFocusModeActive(),
            accentColor = accentColor
        )
    }
}

internal fun FloatingBoosterService.syncAuxiliaryOverlays(prefs: UserPreferences) {
    val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
    } else {
        @Suppress("DEPRECATION")
        WindowManager.LayoutParams.TYPE_PHONE
    }

    if (prefs.miniHudEnabled) {
        if (miniHudView == null) {
            val (accentColor, _) = paletteColors(prefs.themePalette)
            val hudParams = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                overlayType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = dp(14)
                y = dp(42)
            }
            val hudTv = TextView(this).apply {
                text = "60 FPS • --ms • --°C"
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                typeface = monoTypeface
                setPadding(dp(11), dp(6), dp(11), dp(6))
                background = TacticalChamferBoxDrawable(
                    context = this@syncAuxiliaryOverlays,
                    fillColor = OverlayThemeHelper.COLOR_PANEL_BG,
                    strokeColor = OverlayThemeHelper.withAlpha(accentColor, 200),
                    bracketColor = accentColor,
                    cutDp = 7f,
                    otherCutDp = 2.5f,
                    showBrackets = true,
                    showLeftRail = true,
                    strokeWidthDp = 1.2f
                )
            }
            var initX = 0
            var initY = 0
            var downRawX = 0f
            var downRawY = 0f
            hudTv.setOnTouchListener { v, ev ->
                when (ev.action) {
                    MotionEvent.ACTION_DOWN -> {
                        initX = hudParams.x
                        initY = hudParams.y
                        downRawX = ev.rawX
                        downRawY = ev.rawY
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        hudParams.x = (initX + (ev.rawX - downRawX).toInt()).coerceAtLeast(0)
                        hudParams.y = (initY + (ev.rawY - downRawY).toInt()).coerceAtLeast(0)
                        runCatching { windowManager.updateViewLayout(v, hudParams) }
                        true
                    }
                    else -> false
                }
            }
            miniHudView = hudTv
            miniHudTextView = hudTv
            runCatching { windowManager.addView(hudTv, hudParams) }
        }
        ensureFpsTracking(prefs)
        if (miniHudRefreshJob?.isActive != true) {
            miniHudRefreshJob = serviceScope.launch {
                while (isActive && miniHudView != null) {
                    val snap = withContext(Dispatchers.IO) {
                        telemetryEngine.captureSnapshot(measureNetworkPing = true)
                    }
                    val pingStr = snap.pingMs?.let { "${it}ms" } ?: "--ms"
                    miniHudTextView?.text = String.format(
                        Locale.US,
                        "%d FPS • %s • %.1f°C",
                        currentMeasuredFps,
                        pingStr,
                        snap.temperatureCelsius
                    )
                    delay(1500)
                }
            }
        }
    } else {
        stopMiniHudOverlay()
        ensureFpsTracking(prefs)
    }

    if (prefs.crosshairEnabled) {
        val sizePx = dp(28)
        val existing = crosshairView
        if (existing == null) {
            val chParams = WindowManager.LayoutParams(
                sizePx,
                sizePx,
                overlayType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.CENTER
            }
            val chView = CrosshairOverlayView(
                context = this,
                style = prefs.crosshairStyle,
                colorArgb = prefs.crosshairColor.argb
            )
            crosshairView = chView
            runCatching { windowManager.addView(chView, chParams) }
        } else {
            existing.updateSpec(prefs.crosshairStyle, prefs.crosshairColor.argb)
        }
    } else {
        stopCrosshairOverlay()
    }
}

internal fun FloatingBoosterService.stopMiniHudOverlay() {
    miniHudRefreshJob?.cancel()
    miniHudRefreshJob = null
    detachViewSafely(miniHudView)
    miniHudView = null
    miniHudTextView = null
}

internal fun FloatingBoosterService.stopCrosshairOverlay() {
    detachViewSafely(crosshairView)
    crosshairView = null
}

internal fun FloatingBoosterService.removeAuxiliaryOverlays() {
    fpsTrackingActive = false
    Choreographer.getInstance().removeFrameCallback(fpsFrameCallback)
    stopMiniHudOverlay()
    stopCrosshairOverlay()
}

internal fun FloatingBoosterService.removeViews() {
    panelRefreshJob?.cancel()
    panelRefreshJob = null
    detachViewSafely(handleView)
    detachViewSafely(panelView)
    val snapshotViews = attachedMainViews.toList()
    attachedMainViews.clear()
    snapshotViews.forEach { detachViewSafely(it) }
    handleView = null
    panelView = null
    headerStatusDotView = null
    headerClockView = null
    headerAdbPillContainer = null
    headerAdbDotView = null
    headerAdbLabelView = null
    headerBatteryTextView = null
    fpsCellRefs = null
    cpuCellRefs = null
    ramCellRefs = null
    tempCellRefs = null
    saverModeBtn = null
    balancedModeBtn = null
    xBoostModeBtn = null
    boostTileRefs = null
    focusTileRefs = null
    brightTileRefs = null
    hudTileRefs = null
    aimTileRefs = null
    shotTileRefs = null
    recTileRefs = null
    chatTileRefs = null
    chatFooterContainer = null
    chatHorizontalScroll = null
}

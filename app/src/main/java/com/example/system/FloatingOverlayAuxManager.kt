package com.example.system

import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.util.TypedValue
import android.view.Choreographer
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.example.R
import com.example.data.model.UserPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun FloatingBoosterService.updateRecordingUiState(
    elapsedSeconds: Int,
    crimsonRecord: Int = Color.rgb(255, 59, 92),
    accentColor: Int = Color.rgb(255, 46, 85),
    emeraldNeon: Int = Color.rgb(0, 245, 160)
) {
    val isRec = captureEngine.isRecording.value
    val timeStr = captureEngine.formatElapsed(elapsedSeconds)

    recordButtonText?.apply {
        text = if (isRec) {
            getString(R.string.overlay_record_stop_btn, timeStr).uppercase()
        } else {
            getString(R.string.overlay_record_btn).uppercase()
        }
        setTextColor(Color.WHITE)
    }
    recordButtonIcon?.setColorFilter(if (isRec) crimsonRecord else accentColor)
    recordStatusDot?.background = TacticalChamferBoxDrawable(
        context = this,
        fillColor = if (isRec) crimsonRecord else Color.argb(65, 255, 255, 255),
        strokeColor = if (isRec) crimsonRecord else Color.argb(65, 255, 255, 255),
        cutDp = 1.5f,
        showBrackets = false,
        strokeWidthDp = 0.5f
    )
    recordButtonContainer?.background = TacticalChamferBoxDrawable(
        context = this,
        fillColor = if (isRec) Color.argb(65, 255, 46, 85) else Color.argb(235, 18, 24, 38),
        strokeColor = if (isRec) {
            crimsonRecord
        } else {
            Color.argb(120, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
        },
        bracketColor = if (isRec) crimsonRecord else accentColor,
        cutDp = 8.5f,
        showBrackets = true,
        showLeftRail = true
    )

    val badgeColor = if (isRec) crimsonRecord else emeraldNeon
    liveBadgeLabelView?.apply {
        text = if (isRec) "REC $timeStr" else "ACTIVE"
        setTextColor(badgeColor)
    }
    liveBadgeDotView?.background = TacticalChamferBoxDrawable(
        context = this,
        fillColor = badgeColor,
        strokeColor = badgeColor,
        cutDp = 1.5f,
        showBrackets = false,
        strokeWidthDp = 0.5f
    )
    liveBadgeContainerView?.background = TacticalChamferBoxDrawable(
        context = this,
        fillColor = if (isRec) Color.argb(42, 255, 59, 92) else Color.argb(32, 0, 245, 160),
        strokeColor = if (isRec) Color.argb(170, 255, 59, 92) else Color.argb(135, 0, 245, 160),
        bracketColor = badgeColor,
        cutDp = 6f,
        showBrackets = true
    )
}

internal fun FloatingBoosterService.createToolToggleTile(
    label: String,
    iconRes: Int,
    active: Boolean,
    activeColor: Int,
    accentColor: Int,
    marginStartDp: Int,
    onClick: () -> Unit
): LinearLayout = OverlayThemeHelper.createToolToggleTile(
    context = this,
    label = label,
    iconRes = iconRes,
    active = active,
    activeColor = activeColor,
    accentColor = accentColor,
    marginStartDp = marginStartDp,
    uiTypeface = axgcUiTypeface,
    onClick = onClick
)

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
                typeface = axgcTechTypeface
                setPadding(dp(11), dp(6), dp(11), dp(6))
                background = TacticalChamferBoxDrawable(
                    context = this@syncAuxiliaryOverlays,
                    fillColor = Color.argb(235, 11, 14, 22),
                    strokeColor = Color.argb(195, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)),
                    bracketColor = accentColor,
                    cutDp = 7f,
                    showBrackets = true,
                    showLeftRail = true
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

internal fun FloatingBoosterService.createIconActionButton(
    label: String,
    iconRes: Int,
    textColor: Int,
    iconTint: Int,
    bgColor: Int,
    strokeColor: Int?,
    heightDp: Int,
    weight: Float,
    marginStartDp: Int,
    textSizeSp: Float = 10.5f,
    iconSizeDp: Int = 14,
    cutDp: Float = 8.5f,
    showLeftRail: Boolean = false,
    onClick: () -> Unit
): LinearLayout = OverlayThemeHelper.createIconActionButton(
    context = this,
    label = label,
    iconRes = iconRes,
    textColor = textColor,
    iconTint = iconTint,
    bgColor = bgColor,
    strokeColor = strokeColor,
    heightDp = heightDp,
    weight = weight,
    marginStartDp = marginStartDp,
    uiTypeface = axgcUiTypeface,
    textSizeSp = textSizeSp,
    iconSizeDp = iconSizeDp,
    cutDp = cutDp,
    showLeftRail = showLeftRail,
    onClick = onClick
)

internal fun FloatingBoosterService.updatePanelTelemetry() {
    serviceScope.launch {
        val snap = withContext(Dispatchers.IO) {
            telemetryEngine.captureSnapshot(measureNetworkPing = true)
        }
        fpsStatView?.text = "$currentMeasuredFps"
        ramStatView?.text = String.format("%.1f%%", snap.ramPercentExact)
        tempStatView?.text = String.format("%.1f°C", snap.temperatureCelsius)
        pingStatView?.text = snap.pingMs?.let { "${it}ms" } ?: "--"
    }
}

internal fun FloatingBoosterService.updateFocusButtonStyle(activeNeonColor: Int, accentColor: Int) {
    val active = boostEngine.isFocusModeActive()
    val fgColor = if (active) Color.WHITE else Color.rgb(218, 226, 242)
    focusButtonText?.apply {
        text = getString(R.string.focus_mode_title).uppercase()
        setTextColor(fgColor)
    }
    focusButtonIcon?.setColorFilter(if (active) activeNeonColor else accentColor)
    focusStatusDot?.background = TacticalChamferBoxDrawable(
        context = this,
        fillColor = if (active) activeNeonColor else Color.argb(65, 255, 255, 255),
        strokeColor = if (active) activeNeonColor else Color.argb(65, 255, 255, 255),
        cutDp = 1.5f,
        showBrackets = false,
        strokeWidthDp = 0.5f
    )
    focusButtonContainer?.background = TacticalChamferBoxDrawable(
        context = this,
        fillColor = if (active) Color.argb(48, 0, 229, 255) else Color.argb(235, 18, 24, 38),
        strokeColor = if (active) {
            activeNeonColor
        } else {
            Color.argb(95, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
        },
        bracketColor = if (active) activeNeonColor else accentColor,
        cutDp = 8.5f,
        showBrackets = true,
        showLeftRail = true
    )
}

internal fun FloatingBoosterService.createMetricBox(
    label: String,
    valueColor: Int,
    includeMarginEnd: Boolean
): Pair<LinearLayout, TextView> = OverlayThemeHelper.createMetricBox(
    context = this,
    label = label,
    valueColor = valueColor,
    includeMarginEnd = includeMarginEnd,
    techTypeface = axgcTechTypeface
)

internal fun FloatingBoosterService.makeTacticalIconButton(
    text: String,
    accentColor: Int,
    onClick: () -> Unit
): TextView = OverlayThemeHelper.makeTacticalIconButton(
    context = this,
    text = text,
    accentColor = accentColor,
    displayTypeface = axgcDisplayTypeface,
    onClick = onClick
)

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
    fpsStatView = null
    ramStatView = null
    tempStatView = null
    pingStatView = null
    focusButtonContainer = null
    focusButtonIcon = null
    focusButtonText = null
    focusStatusDot = null
    recordButtonContainer = null
    recordButtonIcon = null
    recordButtonText = null
    recordStatusDot = null
    liveBadgeLabelView = null
    liveBadgeDotView = null
    liveBadgeContainerView = null
}

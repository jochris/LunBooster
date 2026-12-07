package com.example.system

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.example.MainActivity
import com.example.R
import com.example.data.local.BoostSessionLogEntity
import com.example.data.model.OverlaySide
import com.example.data.model.OverlayStyle
import com.example.data.model.PerformanceMode
import com.example.widget.LunBoosterWidgetProvider
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.abs

internal suspend fun FloatingBoosterService.showCollapsedHandle() {
    overlayMutex.withLock {
        val prefs = prefsRepository.getSnapshot()
        val customBitmap = if (prefs.overlayStyle == OverlayStyle.FLOATING_BUBBLE) {
            withContext(Dispatchers.IO) {
                boostEngine.loadCustomAppIconBitmap()
            }
        } else {
            null
        }
        removeViews()
        syncAuxiliaryOverlays(prefs)
        ensureFpsTracking(prefs)
        val (accentColor, _) = paletteColors(prefs.themePalette)
        val isLeft = prefs.overlaySide == OverlaySide.LEFT

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val defaultX = if (prefs.overlayStyle == OverlayStyle.EDGE_SIDEBAR) 0 else dp(10)
        val defaultY = -dp(56)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = (if (isLeft) Gravity.START else Gravity.END) or Gravity.CENTER_VERTICAL
            x = if (prefs.overlayStyle == OverlayStyle.EDGE_SIDEBAR) 0 else if (savedHandleX >= 0) savedHandleX else defaultX
            y = if (savedHandleY != -1) savedHandleY else defaultY
        }

        val view: View = if (prefs.overlayStyle == OverlayStyle.EDGE_SIDEBAR) {
            TacticalEdgeBladeView(
                context = this,
                accentColor = accentColor,
                isLeft = isLeft,
                touchWidthPx = dp(16),
                bladeWidthPx = dp(5),
                heightPx = dp(58)
            )
        } else {
            LinearLayout(this).apply {
                gravity = Gravity.CENTER
                val size = dp(48)
                layoutParams = LinearLayout.LayoutParams(size, size)
                background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.OVAL
                    setColor(Color.argb(235, 10, 12, 18))
                    setStroke(dp(2), accentColor)
                }
                elevation = dp(8).toFloat()
                val icon = ImageView(context).apply {
                    if (customBitmap != null) {
                        setImageBitmap(customBitmap)
                    } else {
                        setImageResource(R.drawable.ic_launcher_logo)
                    }
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    background = android.graphics.drawable.GradientDrawable().apply {
                        shape = android.graphics.drawable.GradientDrawable.OVAL
                        setColor(Color.argb(255, 16, 20, 30))
                    }
                    clipToOutline = true
                    layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
                    contentDescription = getString(R.string.app_name)
                }
                addView(icon)
            }
        }

        var initialY = 0
        var initialX = 0
        var touchY = 0f
        var touchX = 0f
        var moved = false
        var gestureConsumed = false

        view.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialY = params.y
                    initialX = params.x
                    touchY = event.rawY
                    touchX = event.rawX
                    moved = false
                    gestureConsumed = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (gestureConsumed) return@setOnTouchListener true
                    val dy = (event.rawY - touchY).toInt()
                    val dx = (event.rawX - touchX).toInt()
                    if (abs(dy) > dp(6) || abs(dx) > dp(6)) {
                        moved = true
                    }
                    if (prefs.overlayStyle == OverlayStyle.FLOATING_BUBBLE) {
                        params.y = initialY + dy
                        params.x = (if (isLeft) initialX + dx else initialX - dx).coerceAtLeast(0)
                        savedHandleX = params.x
                        savedHandleY = params.y
                    } else {
                        val inwardSwipe = if (isLeft) dx > dp(18) else dx < -dp(18)
                        if (inwardSwipe) {
                            gestureConsumed = true
                            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                            serviceScope.launch { showExpandedPanel(animateDrop = true) }
                            return@setOnTouchListener true
                        }
                        params.y = initialY + dy
                        savedHandleY = params.y
                    }
                    runCatching { windowManager.updateViewLayout(v, params) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!gestureConsumed && !moved) {
                        gestureConsumed = true
                        v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        serviceScope.launch { showExpandedPanel(animateDrop = true) }
                    }
                    true
                }
                else -> false
            }
        }

        handleView = view
        attachedMainViews.add(view)
        runCatching { windowManager.addView(view, params) }
    }
}

internal suspend fun FloatingBoosterService.showExpandedPanel(animateDrop: Boolean = true) {
    overlayMutex.withLock {
        val prefs = prefsRepository.getSnapshot()
        val (accentColor, _) = paletteColors(prefs.themePalette)
        currentPanelAccentColor = accentColor

        val enabledChats = withContext(Dispatchers.IO) {
            database.quickChatAppDao().getEnabledNow()
        }
        val chatIcons = withContext(Dispatchers.IO) {
            enabledChats.associate { app ->
                app.packageName to runCatching {
                    packageManager.getApplicationIcon(app.packageName)
                }.getOrNull()
            }
        }
        val initialSnapshot = withContext(Dispatchers.IO) {
            telemetryEngine.captureSnapshot(measureNetworkPing = false)
        }
        val activeSession = boostEngine.getActiveGamingSession()
        val resolvedGameName = withContext(Dispatchers.IO) {
            if (activeSession != null && activeSession.gameName.isNotBlank()) {
                activeSession.gameName
            } else {
                val fgPkg = if (boostEngine.hasUsageStatsPermission()) {
                    boostEngine.detectForegroundPackage(lookbackMs = 60_000L)
                } else {
                    null
                }
                val fgProfile = if (!fgPkg.isNullOrBlank() && fgPkg != packageName) {
                    database.gameProfileDao().getByPackage(fgPkg)
                } else {
                    null
                }
                fgProfile?.displayName
                    ?: database.gameProfileDao().getMostRecentProfile()?.displayName
                    ?: getString(R.string.app_name)
            }
        }

        removeViews()
        syncAuxiliaryOverlays(prefs)

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val metrics = resources.displayMetrics
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE ||
            metrics.widthPixels > metrics.heightPixels

        val panelWidthPx = if (isLandscape) {
            (metrics.widthPixels * 0.86f).toInt().coerceIn(dp(440), dp(640))
        } else {
            (metrics.widthPixels * 0.94f).toInt().coerceAtMost(dp(420))
        }
        val maxPanelHeightPx = if (isLandscape) {
            (metrics.heightPixels * 0.56f).toInt()
        } else {
            (metrics.heightPixels * 0.54f).toInt()
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        }

        val scrimWrapper = FrameLayout(this).apply {
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    Color.TRANSPARENT,
                    Color.argb(45, 0, 0, 0),
                    Color.argb(165, 0, 0, 0)
                )
            )
            setPadding(dp(8), dp(8), dp(8), 0)
        }

        // Bottom-docked floating tactical console (sits just above the bottom screen edge)
        val rogCockpit = RogGameGenieCockpitLayout(
            context = this,
            accentColor = accentColor
        ).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                panelWidthPx,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            ).apply {
                bottomMargin = if (isLandscape) dp(8) else dp(12)
            }
            elevation = dp(22).toFloat()
            isClickable = true
        }
        cockpitRootView = rogCockpit

        val stickyHeaderColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(6))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val headerDivider = View(this).apply {
            setBackgroundColor(Color.argb(36, 255, 255, 255))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(1)
            ).apply {
                marginStart = dp(14)
                marginEnd = dp(14)
            }
        }

        val maxScrollBodyHeightPx = if (isLandscape) {
            (maxPanelHeightPx - dp(96)).coerceAtLeast(dp(116))
        } else {
            (maxPanelHeightPx - dp(148)).coerceAtLeast(dp(120))
        }
        val scrollView = MaxHeightScrollView(
            context = this,
            maxHeightPx = maxScrollBodyHeightPx
        ).apply {
            clipToPadding = true
            clipChildren = true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(4)
            }
        }

        val contentColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipToPadding = false
            clipChildren = true
            setPadding(dp(12), dp(6), dp(12), dp(8))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        }

        var closingInProgress = false
        val dismissPanelWithAnimation: (Boolean, (() -> Unit)?) -> Unit = { animateExit, onClosed ->
            if (!closingInProgress) {
                closingInProgress = true
                panelRefreshJob?.cancel()
                if (animateExit) {
                    scrimWrapper.animate()
                        .alpha(0f)
                        .setDuration(140L)
                        .setInterpolator(DecelerateInterpolator())
                        .start()
                    rogCockpit.animate()
                        .alpha(0f)
                        .translationY(dp(96).toFloat())
                        .setDuration(150L)
                        .setInterpolator(DecelerateInterpolator())
                        .withEndAction {
                            detachViewSafely(scrimWrapper)
                            serviceScope.launch {
                                showCollapsedHandle()
                                onClosed?.invoke()
                            }
                        }
                        .start()
                } else {
                    detachViewSafely(scrimWrapper)
                    serviceScope.launch {
                        showCollapsedHandle()
                        onClosed?.invoke()
                    }
                }
            }
        }

        scrimWrapper.setOnClickListener {
            dismissPanelWithAnimation(true, null)
        }
        scrimWrapper.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_OUTSIDE) {
                dismissPanelWithAnimation(true, null)
                true
            } else {
                false
            }
        }

        headerCrownModeView = null

        // ============================================================
        // ZONE 1 — Header Status Strip (Active Game | HH:mm | Battery | ADB | X)
        // ============================================================
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val statusDot = OverlayThemeHelper.createGlowingDot(
            context = this,
            color = if (captureEngine.isRecording.value) OverlayThemeHelper.COLOR_CRIMSON_PRIMARY else accentColor,
            sizeDp = 6
        ).apply {
            layoutParams = LinearLayout.LayoutParams(dp(6), dp(6)).apply {
                marginEnd = dp(6)
            }
        }
        headerStatusDotView = statusDot

        val gameTitleView = TextView(this).apply {
            text = resolvedGameName.uppercase()
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = oxaniumTypeface
            letterSpacing = 0.05f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(6)
            }
        }

        val clockView = TextView(this).apply {
            text = SimpleDateFormat("HH:mm", Locale.US).format(Date())
            setTextColor(Color.argb(215, 200, 210, 230))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            typeface = monoTypeface
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginEnd = dp(8)
            }
        }
        headerClockView = clockView

        // Green Segmented Battery Bar + Percentage (/// 84%)
        val batteryBox = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginEnd = dp(8)
            }
        }
        val batteryIcon = ImageView(this).apply {
            setImageResource(R.drawable.ic_lun_battery_health)
            setColorFilter(OverlayThemeHelper.COLOR_TEMP_GREEN)
            layoutParams = LinearLayout.LayoutParams(dp(13), dp(13)).apply {
                marginEnd = dp(3)
            }
        }
        val batteryText = TextView(this).apply {
            text = "${initialSnapshot.batteryPercent}%"
            setTextColor(OverlayThemeHelper.COLOR_TEMP_GREEN)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            typeface = monoTypeface
            maxLines = 1
        }
        headerBatteryTextView = batteryText
        batteryBox.addView(batteryIcon)
        batteryBox.addView(batteryText)

        // ADB Status Pill (ADB ON green #22C55E / ADB OFF dimmed)
        val adbPill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(7), dp(3), dp(7), dp(3))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginEnd = dp(8)
            }
            setOnClickListener { v ->
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                serviceScope.launch {
                    val curPrefs = prefsRepository.getSnapshot()
                    if (curPrefs.adbPaired && curPrefs.adbEngineEnabled) {
                        val res = InternalAdbEngine.executeOnDemandOptimization(
                            context = applicationContext,
                            prefs = curPrefs,
                            targetGamePackages = listOfNotNull(activeSession?.packageName),
                            forceRunEvenIfDisabled = false
                        )
                        if (res.executed && res.summaryText.isNotBlank()) {
                            Toast.makeText(applicationContext, res.summaryText, Toast.LENGTH_SHORT).show()
                        }
                        updatePanelTelemetry()
                    } else {
                        Toast.makeText(
                            applicationContext,
                            getString(R.string.adb_modules_locked_notice),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        }
        val adbDot = OverlayThemeHelper.createGlowingDot(this, OverlayThemeHelper.COLOR_ADB_ON, sizeDp = 5).apply {
            layoutParams = LinearLayout.LayoutParams(dp(5), dp(5)).apply {
                marginEnd = dp(4)
            }
        }
        val adbLabel = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 8.5f)
            typeface = monoTypeface
            letterSpacing = 0.04f
            maxLines = 1
        }
        adbPill.addView(adbDot)
        adbPill.addView(adbLabel)
        headerAdbPillContainer = adbPill
        headerAdbDotView = adbDot
        headerAdbLabelView = adbLabel

        val closeBtn = OverlayThemeHelper.createRogCloseButton(
            context = this,
            accentColor = accentColor,
            displayTypeface = orbitronTypeface
        ) {
            dismissPanelWithAnimation(true, null)
        }

        headerRow.addView(statusDot)
        headerRow.addView(gameTitleView)
        headerRow.addView(clockView)
        headerRow.addView(batteryBox)
        headerRow.addView(adbPill)
        headerRow.addView(closeBtn)
        stickyHeaderColumn.addView(headerRow)

        // ============================================================
        // ZONE 2 — Live Telemetry Ribbon (4 equal columns, gap 6dp)
        // ============================================================
        val telemetryRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        }

        val fpsCell = OverlayThemeHelper.createRogTelemetryCell(
            context = this,
            label = "FPS",
            accentColor = accentColor,
            includeProgressBar = true,
            includeMarginEnd = true,
            numberTypeface = orbitronTypeface,
            monoTypeface = monoTypeface
        )
        val cpuCell = OverlayThemeHelper.createRogTelemetryCell(
            context = this,
            label = "CPU",
            accentColor = Color.rgb(0, 229, 255),
            includeProgressBar = true,
            includeMarginEnd = true,
            numberTypeface = orbitronTypeface,
            monoTypeface = monoTypeface
        )
        val ramCell = OverlayThemeHelper.createRogTelemetryCell(
            context = this,
            label = "RAM",
            accentColor = accentColor,
            includeProgressBar = true,
            includeMarginEnd = true,
            numberTypeface = orbitronTypeface,
            monoTypeface = monoTypeface
        )
        val initialTempColor = OverlayThemeHelper.dynamicTempColor(initialSnapshot.temperatureCelsius)
        val tempCell = OverlayThemeHelper.createRogTelemetryCell(
            context = this,
            label = "TEMP",
            accentColor = initialTempColor,
            includeProgressBar = true,
            includeMarginEnd = false,
            numberTypeface = orbitronTypeface,
            monoTypeface = monoTypeface
        )

        fpsCellRefs = fpsCell
        cpuCellRefs = cpuCell
        ramCellRefs = ramCell
        tempCellRefs = tempCell

        telemetryRow.addView(fpsCell.container)
        telemetryRow.addView(cpuCell.container)
        telemetryRow.addView(ramCell.container)
        telemetryRow.addView(tempCell.container)

        // ============================================================
        // ZONE 3 — Performance Mode Selector (SAVER / BALANCED / BOOST)
        // ============================================================
        val modeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }

        val onSelectMode: (View, PerformanceMode) -> Unit = { clickedView, mode ->
            clickedView.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            applyRogPerformanceMode(mode, accentColor)
        }

        val saverBtn = OverlayThemeHelper.createRogModeButton(
            context = this,
            title = "SAVER",
            mode = PerformanceMode.SAVER,
            includeMarginEnd = true,
            displayTypeface = orbitronTypeface
        ) { v -> onSelectMode(v, PerformanceMode.SAVER) }

        val balancedBtn = OverlayThemeHelper.createRogModeButton(
            context = this,
            title = "BALANCED",
            mode = PerformanceMode.BALANCED,
            includeMarginEnd = true,
            displayTypeface = orbitronTypeface
        ) { v -> onSelectMode(v, PerformanceMode.BALANCED) }

        val xBoostBtn = OverlayThemeHelper.createRogModeButton(
            context = this,
            title = "BOOST",
            mode = PerformanceMode.PERFORMANCE,
            includeMarginEnd = false,
            displayTypeface = orbitronTypeface
        ) { v -> onSelectMode(v, PerformanceMode.PERFORMANCE) }

        saverModeBtn = saverBtn
        balancedModeBtn = balancedBtn
        xBoostModeBtn = xBoostBtn

        refreshPerformanceModeButtons(accentColor)

        modeRow.addView(saverBtn)
        modeRow.addView(balancedBtn)
        modeRow.addView(xBoostBtn)

        if (isLandscape) {
            // Side-by-side telemetry + mode selector in one sleek horizontal ROG bar
            val combinedBar = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(6) }
            }
            telemetryRow.layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1.35f
            ).apply { marginEnd = dp(8) }
            modeRow.layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1.0f
            )
            combinedBar.addView(telemetryRow)
            combinedBar.addView(modeRow)
            stickyHeaderColumn.addView(combinedBar)
        } else {
            stickyHeaderColumn.addView(telemetryRow)
            stickyHeaderColumn.addView(modeRow)
        }

        // ============================================================
        // ZONE 4 — Quick Controls Grid (4 columns x 2 rows = 8 circular ROG tactical nodes)
        // ============================================================
        val gridRow1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
        }

        // Row 1 Tile 1: Speed up / BOOST
        lateinit var boostRefs: RogQuickTileRefs
        boostRefs = OverlayThemeHelper.createRogQuickTile(
            context = this,
            label = "Speed up",
            iconRes = R.drawable.ic_lun_boost_rocket,
            active = false,
            accentColor = accentColor,
            includeMarginEnd = true,
            labelTypeface = sansTypeface
        ) { v ->
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            OverlayThemeHelper.applyRogQuickTileStyle(this, boostRefs, active = true, accentColor = accentColor)
            serviceScope.launch {
                val targetFps = if (selectedPerformanceMode == PerformanceMode.PERFORMANCE) {
                    boostEngine.getDevicePeakRefreshRateHz()
                } else {
                    60
                }
                val result = boostEngine.performBoost(cleanCache = true, targetFps = targetFps)
                withContext(Dispatchers.IO) {
                    database.boostSessionLogDao().insertLog(
                        BoostSessionLogEntity(
                            ramFreedMb = result.ramFreedMb,
                            cacheCleanedMb = result.cacheCleanedMb,
                            temperatureBeforeC = result.tempBeforeC,
                            temperatureAfterC = result.tempAfterC,
                            triggerSource = "Floating Panel"
                        )
                    )
                }
                LunBoosterWidgetProvider.requestRefreshAll(applicationContext)
                Toast.makeText(
                    applicationContext,
                    getString(R.string.overlay_boost_done, result.ramFreedMb),
                    Toast.LENGTH_SHORT
                ).show()
                updatePanelTelemetry()
                delay(320)
                boostTileRefs?.let {
                    OverlayThemeHelper.applyRogQuickTileStyle(
                        this@showExpandedPanel,
                        it,
                        active = false,
                        accentColor = accentColor
                    )
                }
            }
        }
        boostTileRefs = boostRefs

        // Row 1 Tile 2: No alerts / FOCUS (DND)
        lateinit var focusRefs: RogQuickTileRefs
        focusRefs = OverlayThemeHelper.createRogQuickTile(
            context = this,
            label = "No alerts",
            iconRes = R.drawable.ic_lun_focus_shield,
            active = boostEngine.isFocusModeActive(),
            accentColor = accentColor,
            includeMarginEnd = true,
            labelTypeface = sansTypeface
        ) { v ->
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            if (!boostEngine.hasDndPermission()) {
                boostEngine.openDndSettings()
            } else {
                boostEngine.setFocusMode(!boostEngine.isFocusModeActive())
                updateFocusButtonStyle(accentColor, accentColor)
            }
        }
        focusTileRefs = focusRefs

        // Row 1 Tile 3: Lock bright / BRIGHT
        lateinit var brightRefs: RogQuickTileRefs
        brightRefs = OverlayThemeHelper.createRogQuickTile(
            context = this,
            label = "Lock bright",
            iconRes = R.drawable.ic_lun_brightness_lock,
            active = boostEngine.isBrightnessLocked(),
            accentColor = accentColor,
            includeMarginEnd = true,
            labelTypeface = sansTypeface
        ) { v ->
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            if (!boostEngine.hasWriteSettingsPermission()) {
                boostEngine.openWriteSettingsPermissionSettings()
            } else {
                val targetState = !boostEngine.isBrightnessLocked()
                boostEngine.setBrightnessLock(targetState, 82)
                val nowLocked = boostEngine.isBrightnessLocked()
                OverlayThemeHelper.applyRogQuickTileStyle(this, brightRefs, active = nowLocked, accentColor = accentColor)
                Toast.makeText(
                    applicationContext,
                    if (nowLocked) getString(R.string.brightness_locked_toast, 82)
                    else getString(R.string.brightness_unlocked_toast),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
        brightTileRefs = brightRefs

        // Row 1 Tile 4: FPS HUD
        var hudActive = prefs.miniHudEnabled
        lateinit var hudRefs: RogQuickTileRefs
        hudRefs = OverlayThemeHelper.createRogQuickTile(
            context = this,
            label = "FPS HUD",
            iconRes = R.drawable.ic_lun_mini_hud,
            active = hudActive,
            accentColor = accentColor,
            includeMarginEnd = false,
            labelTypeface = sansTypeface
        ) { v ->
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            hudActive = !hudActive
            OverlayThemeHelper.applyRogQuickTileStyle(this, hudRefs, active = hudActive, accentColor = accentColor)
            serviceScope.launch {
                prefsRepository.setMiniHudEnabled(hudActive)
                syncAuxiliaryOverlays(prefsRepository.getSnapshot())
            }
        }
        hudTileRefs = hudRefs

        val gridRow2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }

        // Row 2 Tile 1: Crosshair / AIM
        var aimActive = prefs.crosshairEnabled
        lateinit var aimRefs: RogQuickTileRefs
        aimRefs = OverlayThemeHelper.createRogQuickTile(
            context = this,
            label = "Crosshair",
            iconRes = R.drawable.ic_lun_crosshair,
            active = aimActive,
            accentColor = accentColor,
            includeMarginEnd = true,
            labelTypeface = sansTypeface
        ) { v ->
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            aimActive = !aimActive
            OverlayThemeHelper.applyRogQuickTileStyle(this, aimRefs, active = aimActive, accentColor = accentColor)
            serviceScope.launch {
                prefsRepository.setCrosshairEnabled(aimActive)
                syncAuxiliaryOverlays(prefsRepository.getSnapshot())
            }
        }
        aimTileRefs = aimRefs

        // Row 2 Tile 2: Screenshot / SHOT
        val shotRefs = OverlayThemeHelper.createRogQuickTile(
            context = this,
            label = "Screenshot",
            iconRes = R.drawable.ic_lun_screenshot,
            active = false,
            accentColor = accentColor,
            includeMarginEnd = true,
            labelTypeface = sansTypeface
        ) { v ->
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            dismissPanelWithAnimation(false) {
                ScreenCapturePermissionActivity.launch(
                    applicationContext,
                    ScreenCapturePermissionActivity.MODE_SCREENSHOT
                )
            }
        }
        shotTileRefs = shotRefs

        // Row 2 Tile 3: Record / REC (pulsing red node + timer 00:12 when recording)
        val recRefs = OverlayThemeHelper.createRogQuickTile(
            context = this,
            label = "Record",
            iconRes = R.drawable.ic_lun_screen_record,
            active = captureEngine.isRecording.value,
            accentColor = OverlayThemeHelper.COLOR_CRIMSON_PRIMARY,
            includeMarginEnd = true,
            labelTypeface = monoTypeface
        ) { v ->
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            if (captureEngine.isRecording.value) {
                handleStopRecordingAction()
            } else {
                dismissPanelWithAnimation(false) {
                    ScreenCapturePermissionActivity.launch(
                        applicationContext,
                        ScreenCapturePermissionActivity.MODE_RECORD
                    )
                }
            }
        }
        recTileRefs = recRefs

        // Row 2 Tile 4: PiP Mode / CHAT (expand/scroll to Zone 5 Quick-Chat / Freeform bar)
        lateinit var chatRefs: RogQuickTileRefs
        chatRefs = OverlayThemeHelper.createRogQuickTile(
            context = this,
            label = "PiP Mode",
            iconRes = R.drawable.ic_lun_chat_bubbles,
            active = chatSectionVisible,
            accentColor = accentColor,
            includeMarginEnd = false,
            labelTypeface = sansTypeface
        ) { v ->
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            chatSectionVisible = !chatSectionVisible
            chatFooterContainer?.visibility = if (chatSectionVisible) View.VISIBLE else View.GONE
            OverlayThemeHelper.applyRogQuickTileStyle(
                this,
                chatRefs,
                active = chatSectionVisible,
                accentColor = accentColor
            )
            if (chatSectionVisible) {
                scrollView.post {
                    scrollView.fullScroll(View.FOCUS_DOWN)
                }
            }
        }
        chatTileRefs = chatRefs

        val allQuickTiles = listOf(
            boostRefs.container,
            focusRefs.container,
            brightRefs.container,
            hudRefs.container,
            aimRefs.container,
            shotRefs.container,
            recRefs.container,
            chatRefs.container
        )

        if (isLandscape) {
            // Single horizontal swipeable ROG icon dock in landscape so panel stays low-profile (~half screen)
            val horizontalToolsScroll = HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                overScrollMode = View.OVER_SCROLL_NEVER
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(4) }
            }
            val singleToolRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            allQuickTiles.forEachIndexed { idx, tile ->
                tile.layoutParams = LinearLayout.LayoutParams(dp(72), dp(66)).apply {
                    marginEnd = if (idx < allQuickTiles.lastIndex) dp(6) else 0
                }
                singleToolRow.addView(tile)
            }
            horizontalToolsScroll.addView(singleToolRow)
            contentColumn.addView(horizontalToolsScroll)
        } else {
            gridRow1.addView(boostRefs.container)
            gridRow1.addView(focusRefs.container)
            gridRow1.addView(brightRefs.container)
            gridRow1.addView(hudRefs.container)
            contentColumn.addView(gridRow1)

            gridRow2.addView(aimRefs.container)
            gridRow2.addView(shotRefs.container)
            gridRow2.addView(recRefs.container)
            gridRow2.addView(chatRefs.container)
            contentColumn.addView(gridRow2)
        }

        // ============================================================
        // ZONE 5 — Quick-Chat / Freeform Footer Bar (1 horizontal scrollable row + compact APP button)
        // ============================================================
        val footerBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = if (chatSectionVisible) View.VISIBLE else View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
        }
        chatFooterContainer = footerBar

        val chatScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(8)
            }
        }
        chatHorizontalScroll = chatScroll

        val chatIconsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        if (enabledChats.isEmpty()) {
            val emptyHint = TextView(this).apply {
                text = getString(R.string.overlay_no_chat_apps)
                setTextColor(Color.argb(175, 180, 192, 216))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                typeface = sansTypeface
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding(dp(4), dp(8), dp(4), dp(8))
            }
            chatIconsRow.addView(emptyHint)
        } else {
            enabledChats.forEachIndexed { index, chatApp ->
                val isLast = index == enabledChats.lastIndex
                val box = OverlayThemeHelper.createRogChatIconBox(
                    context = this,
                    appDrawable = chatIcons[chatApp.packageName],
                    appLabel = chatApp.label,
                    accentColor = accentColor,
                    includeMarginEnd = !isLast
                ) {
                    boostEngine.launchAppInFloatingOrQuickSwitch(
                        packageName = chatApp.packageName,
                        preferFreeform = chatApp.preferFreeformWindow
                    )
                    if (!boostEngine.supportsFreeformWindows() && !shownFreeformHint) {
                        shownFreeformHint = true
                        Toast.makeText(
                            applicationContext,
                            getString(R.string.overlay_freeform_hint_toast),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                    dismissPanelWithAnimation(false, null)
                }
                chatIconsRow.addView(box)
            }
        }
        chatScroll.addView(chatIconsRow)

        val restoreCompactBtn = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(8), 0, dp(8), 0)
            background = TacticalChamferBoxDrawable(
                context = this@showExpandedPanel,
                fillColor = OverlayThemeHelper.COLOR_TILE_INACTIVE_BG,
                strokeColor = OverlayThemeHelper.withAlpha(OverlayThemeHelper.COLOR_TEMP_GREEN, 165),
                bracketColor = OverlayThemeHelper.COLOR_TEMP_GREEN,
                cutDp = 7f,
                otherCutDp = 2.5f,
                showBrackets = true,
                strokeWidthDp = 1.0f,
                bracketStrokeDp = 1.5f,
                bracketArmDp = 6f
            )
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dp(38)
            ).apply {
                marginEnd = dp(6)
            }
            contentDescription = getString(R.string.restore_normal_button)
            val icon = ImageView(context).apply {
                setImageResource(R.drawable.ic_lun_restore_normal)
                setColorFilter(OverlayThemeHelper.COLOR_TEMP_GREEN)
                layoutParams = LinearLayout.LayoutParams(dp(16), dp(16))
            }
            addView(icon)
            setOnClickListener { v ->
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                if (captureEngine.isRecording.value) {
                    captureEngine.stopRecording()
                }
                detachViewSafely(scrimWrapper)
                boostEngine.restoreNormalMode(stopOverlay = false)
                savePerformanceMode(PerformanceMode.BALANCED)
                Toast.makeText(
                    applicationContext,
                    getString(R.string.restore_normal_done),
                    Toast.LENGTH_SHORT
                ).show()
                stopOverlayAndSelf()
            }
        }

        val openAppCompactBtn = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(10), 0, dp(10), 0)
            background = TacticalChamferBoxDrawable(
                context = this@showExpandedPanel,
                fillColor = OverlayThemeHelper.withAlpha(accentColor, 0x2E),
                strokeColor = accentColor,
                bracketColor = accentColor,
                cutDp = 7f,
                otherCutDp = 2.5f,
                showBrackets = true,
                strokeWidthDp = 1.2f,
                bracketStrokeDp = 1.6f,
                bracketArmDp = 6f
            )
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dp(38)
            )
            val icon = ImageView(context).apply {
                setImageResource(R.drawable.ic_lun_nav_dashboard)
                setColorFilter(Color.WHITE)
                layoutParams = LinearLayout.LayoutParams(dp(14), dp(14)).apply {
                    marginEnd = dp(5)
                }
            }
            val label = TextView(context).apply {
                text = "APP"
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                typeface = orbitronTypeface
                letterSpacing = 0.05f
            }
            addView(icon)
            addView(label)
            setOnClickListener { v ->
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                boostEngine.markOutsideActiveGame(true)
                startActivity(
                    Intent(applicationContext, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    }
                )
                dismissPanelWithAnimation(false, null)
            }
        }

        footerBar.addView(chatScroll)
        footerBar.addView(restoreCompactBtn)
        footerBar.addView(openAppCompactBtn)
        contentColumn.addView(footerBar)

        scrollView.addView(contentColumn)
        rogCockpit.addView(stickyHeaderColumn)
        rogCockpit.addView(headerDivider)
        rogCockpit.addView(scrollView)
        scrimWrapper.addView(rogCockpit)

        applyTelemetrySnapshotToRogPanel(initialSnapshot, prefs)
        updateRecordingUiState(captureEngine.recordingElapsedSeconds.value)

        panelView = scrimWrapper
        attachedMainViews.add(scrimWrapper)
        ensureFpsTracking(prefs)
        runCatching { windowManager.addView(scrimWrapper, params) }

        if (animateDrop) {
            scrimWrapper.alpha = 0f
            rogCockpit.alpha = 0f
            rogCockpit.translationY = dp(96).toFloat()
            scrimWrapper.animate()
                .alpha(1f)
                .setDuration(180L)
                .setInterpolator(DecelerateInterpolator())
                .start()
            rogCockpit.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(200L)
                .setInterpolator(DecelerateInterpolator(1.6f))
                .start()
        }

        panelRefreshJob?.cancel()
        panelRefreshJob = serviceScope.launch {
            while (isActive && panelView != null) {
                updatePanelTelemetry()
                delay(1500)
            }
        }
    }
}

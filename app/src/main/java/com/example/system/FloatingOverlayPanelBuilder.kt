package com.example.system

import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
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
import com.example.widget.LunBoosterWidgetProvider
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
        val defaultY = -dp(60)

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
                widthPx = dp(13),
                heightPx = dp(84)
            )
        } else {
            LinearLayout(this).apply {
                gravity = Gravity.CENTER
                val size = dp(50)
                layoutParams = LinearLayout.LayoutParams(size, size)
                background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.OVAL
                    setColor(Color.argb(238, 12, 15, 23))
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
                        setColor(Color.argb(255, 18, 22, 32))
                    }
                    clipToOutline = true
                    layoutParams = LinearLayout.LayoutParams(dp(42), dp(42))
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
                        val inwardSwipe = if (isLeft) dx > dp(22) else dx < -dp(22)
                        val downwardPull = dy > dp(34) && abs(dx) > dp(10)
                        if (inwardSwipe || downwardPull) {
                            gestureConsumed = true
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
        val cyanNeon = Color.rgb(0, 229, 255)
        val amberNeon = Color.rgb(255, 184, 48)
        val emeraldNeon = Color.rgb(0, 245, 160)
        val crimsonRecord = Color.rgb(255, 59, 92)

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
        val resolvedGameInfo = withContext(Dispatchers.IO) {
            if (activeSession != null && activeSession.packageName.isNotBlank()) {
                activeSession.packageName to activeSession.gameName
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
                if (fgProfile != null) {
                    fgProfile.packageName to fgProfile.displayName
                } else {
                    val recent = database.gameProfileDao().getMostRecentProfile()
                    if (recent != null) {
                        recent.packageName to recent.displayName
                    } else {
                        null
                    }
                }
            }
        }
        val activeGameDrawable = withContext(Dispatchers.IO) {
            resolvedGameInfo?.first?.let { pkg ->
                runCatching { packageManager.getApplicationIcon(pkg) }.getOrNull()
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
        val maxConsoleWidth = metrics.widthPixels.coerceAtMost(dp(640))

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = 0
            y = 0
        }

        val outerWrapper = FrameLayout(this).apply {
            setPadding(dp(10), dp(6), dp(10), dp(10))
        }

        val consoleRoot = TacticalTopConsoleLayout(
            context = this,
            accentColor = accentColor,
            secondaryColor = cyanNeon,
            cutPx = dp(18).toFloat()
        ).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(10))
            layoutParams = FrameLayout.LayoutParams(
                maxConsoleWidth,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.CENTER_HORIZONTAL
            )
            elevation = dp(18).toFloat()
        }

        var closingInProgress = false
        val collapseImmediately: () -> Unit = {
            if (!closingInProgress) {
                closingInProgress = true
                detachViewSafely(outerWrapper)
                serviceScope.launch { showCollapsedHandle() }
            }
        }

        outerWrapper.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_OUTSIDE) {
                collapseImmediately()
                true
            } else {
                false
            }
        }

        // 1. HEADER BAR
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val headerLogoView = TacticalGameIconView(
            context = this,
            gameIconDrawable = activeGameDrawable,
            fallbackIconRes = R.drawable.ic_lun_nav_games,
            accentColor = accentColor,
            sizePx = dp(36)
        ).apply {
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)).apply {
                marginEnd = dp(10)
            }
            contentDescription = resolvedGameInfo?.second ?: getString(R.string.app_name)
        }

        val titleColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val title = TextView(this).apply {
            text = getString(R.string.app_name).uppercase()
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = axgcDisplayTypeface
            letterSpacing = 0.05f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        titleColumn.addView(title)

        val subtitleText = if (!resolvedGameInfo?.second.isNullOrBlank()) {
            resolvedGameInfo!!.second.uppercase()
        } else {
            getString(R.string.floating_panel_title).uppercase()
        }
        val subtitle = TextView(this).apply {
            text = subtitleText
            setTextColor(Color.rgb(164, 176, 204))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            typeface = axgcTechTypeface
            letterSpacing = 0.04f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        titleColumn.addView(subtitle)

        val liveBadge = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(9), dp(5), dp(9), dp(5))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginEnd = dp(8)
            }
        }
        val badgeDot = OverlayThemeHelper.createSquareDot(this, emeraldNeon, sizeDp = 6).apply {
            layoutParams = LinearLayout.LayoutParams(dp(6), dp(6)).apply {
                marginEnd = dp(5)
            }
        }
        val badgeLabel = TextView(this).apply {
            text = "ACTIVE"
            setTextColor(emeraldNeon)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
            typeface = axgcTechTypeface
            letterSpacing = 0.06f
        }
        liveBadge.addView(badgeDot)
        liveBadge.addView(badgeLabel)
        liveBadgeContainerView = liveBadge
        liveBadgeDotView = badgeDot
        liveBadgeLabelView = badgeLabel

        val collapseBtn = makeTacticalIconButton("✕", accentColor, collapseImmediately)

        header.addView(headerLogoView)
        header.addView(titleColumn)
        header.addView(liveBadge)
        header.addView(collapseBtn)
        consoleRoot.addView(header)

        // 2. 4-COLUMN TELEMETRY MATRIX (CHAMFERED MECHA BOXES)
        val statsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        }
        val fpsCard = createMetricBox("FPS", cyanNeon, includeMarginEnd = true)
        val ramCard = createMetricBox(getString(R.string.widget_ram).uppercase(), accentColor, includeMarginEnd = true)
        val tempCard = createMetricBox(getString(R.string.widget_temp).uppercase(), amberNeon, includeMarginEnd = true)
        val pingCard = createMetricBox(getString(R.string.badge_ping).uppercase(), emeraldNeon, includeMarginEnd = false)

        fpsCard.second.text = "$currentMeasuredFps"
        ramCard.second.text = String.format("%.1f%%", initialSnapshot.ramPercentExact)
        tempCard.second.text = String.format("%.1f°C", initialSnapshot.temperatureCelsius)
        pingCard.second.text = initialSnapshot.pingMs?.let { "${it}ms" } ?: "--"

        fpsStatView = fpsCard.second
        ramStatView = ramCard.second
        tempStatView = tempCard.second
        pingStatView = pingCard.second

        statsRow.addView(fpsCard.first)
        statsRow.addView(ramCard.first)
        statsRow.addView(tempCard.first)
        statsRow.addView(pingCard.first)
        consoleRoot.addView(statsRow)

        // 3A. PRIMARY SYSTEM ACTIONS ROW (OPTIMALKAN & MODE FOKUS)
        val actionsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }

        val boostBtn = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(10), 0, dp(10), 0)
            background = TacticalChamferBoxDrawable(
                context = this@showExpandedPanel,
                fillColor = accentColor,
                endFillColor = Color.argb(
                    255,
                    (Color.red(accentColor) * 0.72f).toInt(),
                    (Color.green(accentColor) * 0.72f).toInt(),
                    (Color.blue(accentColor) * 0.85f).toInt()
                ),
                strokeColor = Color.argb(180, 255, 255, 255),
                bracketColor = Color.WHITE,
                cutDp = 9f,
                showBrackets = true
            )
            layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f)
            val icon = ImageView(context).apply {
                setImageResource(R.drawable.ic_lun_boost_rocket)
                setColorFilter(Color.WHITE)
                layoutParams = LinearLayout.LayoutParams(dp(15), dp(15)).apply {
                    marginEnd = dp(6)
                }
            }
            val label = TextView(context).apply {
                text = getString(R.string.widget_boost_btn).uppercase()
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                typeface = axgcDisplayTypeface
                letterSpacing = 0.05f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            addView(icon)
            addView(label)
            setOnClickListener {
                serviceScope.launch {
                    val result = boostEngine.performBoost(cleanCache = true)
                    withContext(Dispatchers.IO) {
                        database.boostSessionLogDao().insertLog(
                            BoostSessionLogEntity(
                                ramFreedMb = result.ramFreedMb,
                                cacheCleanedMb = result.cacheCleanedMb,
                                temperatureBeforeC = result.tempBeforeC,
                                temperatureAfterC = result.tempAfterC,
                                triggerSource = "Overlay"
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
                }
            }
        }

        val focusContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), 0, dp(10), 0)
            layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f).apply {
                marginStart = dp(6)
            }
            setOnClickListener {
                if (!boostEngine.hasDndPermission()) {
                    boostEngine.openDndSettings()
                } else {
                    boostEngine.setFocusMode(!boostEngine.isFocusModeActive())
                    updateFocusButtonStyle(cyanNeon, accentColor)
                }
            }
        }
        val focusIcon = ImageView(this).apply {
            setImageResource(R.drawable.ic_lun_focus_shield)
            layoutParams = LinearLayout.LayoutParams(dp(15), dp(15)).apply {
                marginEnd = dp(6)
            }
        }
        val focusText = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = axgcUiTypeface
            letterSpacing = 0.03f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val focusDot = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(6), dp(6)).apply {
                marginStart = dp(6)
            }
        }
        focusContainer.addView(focusIcon)
        focusContainer.addView(focusText)
        focusContainer.addView(focusDot)

        focusButtonContainer = focusContainer
        focusButtonIcon = focusIcon
        focusButtonText = focusText
        focusStatusDot = focusDot
        updateFocusButtonStyle(cyanNeon, accentColor)

        actionsRow.addView(boostBtn)
        actionsRow.addView(focusContainer)
        consoleRoot.addView(actionsRow)

        // 3B. IN-GAME MEDIA CAPTURE ROW (1-TAP SCREENSHOT & SCREEN RECORDER)
        val captureRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
        }

        val screenshotBtn = createIconActionButton(
            label = getString(R.string.overlay_screenshot_btn),
            iconRes = R.drawable.ic_lun_screenshot,
            textColor = Color.WHITE,
            iconTint = cyanNeon,
            bgColor = Color.argb(235, 18, 24, 38),
            strokeColor = Color.argb(130, 0, 229, 255),
            heightDp = 38,
            weight = 1f,
            marginStartDp = 0,
            textSizeSp = 10.5f,
            iconSizeDp = 15,
            cutDp = 8.5f,
            showLeftRail = true
        ) {
            collapseImmediately()
            ScreenCapturePermissionActivity.launch(
                applicationContext,
                ScreenCapturePermissionActivity.MODE_SCREENSHOT
            )
        }

        val recContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), 0, dp(10), 0)
            layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f).apply {
                marginStart = dp(6)
            }
            setOnClickListener {
                if (captureEngine.isRecording.value) {
                    handleStopRecordingAction()
                } else {
                    collapseImmediately()
                    ScreenCapturePermissionActivity.launch(
                        applicationContext,
                        ScreenCapturePermissionActivity.MODE_RECORD
                    )
                }
            }
        }
        val recIcon = ImageView(this).apply {
            setImageResource(R.drawable.ic_lun_screen_record)
            layoutParams = LinearLayout.LayoutParams(dp(15), dp(15)).apply {
                marginEnd = dp(6)
            }
        }
        val recText = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = axgcUiTypeface
            letterSpacing = 0.03f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val recDot = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(6), dp(6)).apply {
                marginStart = dp(6)
            }
        }
        recContainer.addView(recIcon)
        recContainer.addView(recText)
        recContainer.addView(recDot)

        recordButtonContainer = recContainer
        recordButtonIcon = recIcon
        recordButtonText = recText
        recordStatusDot = recDot
        updateRecordingUiState(captureEngine.recordingElapsedSeconds.value, crimsonRecord, accentColor, emeraldNeon)

        captureRow.addView(screenshotBtn)
        captureRow.addView(recContainer)
        consoleRoot.addView(captureRow)

        // 4. 3-COLUMN TACTICAL TOOL TOGGLES (HUD FPS, BIDIK, CERAH)
        val toolsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
        }

        var hudActive = prefs.miniHudEnabled
        lateinit var hudTileRef: LinearLayout
        hudTileRef = createToolToggleTile(
            label = getString(R.string.mini_hud_short),
            iconRes = R.drawable.ic_lun_mini_hud,
            active = hudActive,
            activeColor = cyanNeon,
            accentColor = accentColor,
            marginStartDp = 0
        ) {
            hudActive = !hudActive
            OverlayThemeHelper.applyToolToggleTileStyle(
                context = this@showExpandedPanel,
                tile = hudTileRef,
                active = hudActive,
                activeColor = cyanNeon,
                accentColor = accentColor
            )
            serviceScope.launch {
                prefsRepository.setMiniHudEnabled(hudActive)
                syncAuxiliaryOverlays(prefsRepository.getSnapshot())
            }
        }

        var crosshairActive = prefs.crosshairEnabled
        lateinit var crosshairTileRef: LinearLayout
        crosshairTileRef = createToolToggleTile(
            label = getString(R.string.crosshair_short),
            iconRes = R.drawable.ic_lun_crosshair,
            active = crosshairActive,
            activeColor = cyanNeon,
            accentColor = accentColor,
            marginStartDp = 6
        ) {
            crosshairActive = !crosshairActive
            OverlayThemeHelper.applyToolToggleTileStyle(
                context = this@showExpandedPanel,
                tile = crosshairTileRef,
                active = crosshairActive,
                activeColor = cyanNeon,
                accentColor = accentColor
            )
            serviceScope.launch {
                prefsRepository.setCrosshairEnabled(crosshairActive)
                syncAuxiliaryOverlays(prefsRepository.getSnapshot())
            }
        }

        var brightLocked = boostEngine.isBrightnessLocked()
        lateinit var brightTileRef: LinearLayout
        brightTileRef = createToolToggleTile(
            label = getString(R.string.brightness_lock_short),
            iconRes = R.drawable.ic_lun_brightness_lock,
            active = brightLocked,
            activeColor = amberNeon,
            accentColor = accentColor,
            marginStartDp = 6
        ) {
            if (!boostEngine.hasWriteSettingsPermission()) {
                boostEngine.openWriteSettingsPermissionSettings()
            } else {
                val targetState = !boostEngine.isBrightnessLocked()
                boostEngine.setBrightnessLock(targetState, 80)
                brightLocked = boostEngine.isBrightnessLocked()
                OverlayThemeHelper.applyToolToggleTileStyle(
                    context = this@showExpandedPanel,
                    tile = brightTileRef,
                    active = brightLocked,
                    activeColor = amberNeon,
                    accentColor = accentColor
                )
                Toast.makeText(
                    applicationContext,
                    if (brightLocked) getString(R.string.brightness_locked_toast, 80)
                    else getString(R.string.brightness_unlocked_toast),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        toolsRow.addView(hudTileRef)
        toolsRow.addView(crosshairTileRef)
        toolsRow.addView(brightTileRef)
        consoleRoot.addView(toolsRow)

        // 5. QUICK CHAT DOCK (CHAMFERED MECHA CHIPS)
        val chatHeaderRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        }
        val chatAccentSquare = OverlayThemeHelper.createSquareDot(this, accentColor, sizeDp = 6).apply {
            layoutParams = LinearLayout.LayoutParams(dp(6), dp(6)).apply {
                marginEnd = dp(6)
            }
        }
        val chatLabel = TextView(this).apply {
            text = getString(R.string.overlay_quick_chat_label).uppercase()
            setTextColor(Color.rgb(190, 200, 222))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            typeface = axgcTechTypeface
            letterSpacing = 0.07f
        }
        chatHeaderRow.addView(chatAccentSquare)
        chatHeaderRow.addView(chatLabel)
        consoleRoot.addView(chatHeaderRow)

        if (enabledChats.isEmpty()) {
            val hint = TextView(this).apply {
                text = getString(R.string.overlay_no_chat_apps)
                setTextColor(Color.rgb(148, 156, 178))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                typeface = axgcUiTypeface
                setPadding(0, dp(4), 0, dp(2))
            }
            consoleRoot.addView(hint)
        } else {
            val scrollView = HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(6) }
            }
            val chatRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            enabledChats.forEachIndexed { index, chatApp ->
                val isLast = index == enabledChats.lastIndex
                val item = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(10), dp(6), dp(11), dp(6))
                    background = TacticalChamferBoxDrawable(
                        context = this@showExpandedPanel,
                        fillColor = Color.argb(235, 18, 23, 36),
                        strokeColor = Color.argb(78, 160, 176, 210),
                        bracketColor = accentColor,
                        cutDp = 7f,
                        showBrackets = true
                    )
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        marginEnd = if (isLast) 0 else dp(6)
                    }

                    val iconView = ImageView(context).apply {
                        layoutParams = LinearLayout.LayoutParams(dp(20), dp(20)).apply {
                            marginEnd = dp(7)
                        }
                        val appIcon = chatIcons[chatApp.packageName]
                        if (appIcon != null) {
                            setImageDrawable(appIcon)
                        } else {
                            setImageResource(R.drawable.ic_lun_bolt)
                            setColorFilter(accentColor)
                        }
                        contentDescription = chatApp.label
                    }
                    val nameView = TextView(context).apply {
                        text = chatApp.label
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                        setTextColor(Color.rgb(238, 241, 248))
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                        typeface = axgcUiTypeface
                    }
                    addView(iconView)
                    addView(nameView)

                    setOnClickListener {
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
                        collapseImmediately()
                    }
                }
                chatRow.addView(item)
            }
            scrollView.addView(chatRow)
            consoleRoot.addView(scrollView)
        }

        // 6. FOOTER SYSTEM ROW (BALIK NORMAL & BUKA APP)
        val footerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }

        val restoreBtn = createIconActionButton(
            label = getString(R.string.restore_normal_button),
            iconRes = R.drawable.ic_lun_restore_normal,
            textColor = emeraldNeon,
            iconTint = emeraldNeon,
            bgColor = Color.argb(32, 0, 245, 160),
            strokeColor = Color.argb(125, 0, 245, 160),
            heightDp = 34,
            weight = 1f,
            marginStartDp = 0,
            textSizeSp = 10f,
            iconSizeDp = 13,
            cutDp = 7.5f
        ) {
            if (captureEngine.isRecording.value) {
                captureEngine.stopRecording()
            }
            detachViewSafely(outerWrapper)
            boostEngine.restoreNormalMode(stopOverlay = false)
            Toast.makeText(
                applicationContext,
                getString(R.string.restore_normal_done),
                Toast.LENGTH_SHORT
            ).show()
            stopOverlayAndSelf()
        }

        val openAppBtn = createIconActionButton(
            label = getString(R.string.overlay_open_app),
            iconRes = R.drawable.ic_lun_nav_dashboard,
            textColor = Color.rgb(228, 234, 246),
            iconTint = cyanNeon,
            bgColor = Color.argb(235, 18, 23, 36),
            strokeColor = Color.argb(95, 148, 165, 200),
            heightDp = 34,
            weight = 1f,
            marginStartDp = 6,
            textSizeSp = 10f,
            iconSizeDp = 13,
            cutDp = 7.5f
        ) {
            boostEngine.markOutsideActiveGame(true)
            startActivity(
                Intent(applicationContext, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
            )
            collapseImmediately()
        }

        footerRow.addView(restoreBtn)
        footerRow.addView(openAppBtn)
        consoleRoot.addView(footerRow)

        val bottomGripBar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(0, dp(9), 0, dp(2))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            val pill = View(context).apply {
                layoutParams = LinearLayout.LayoutParams(dp(54), dp(4))
                background = TacticalChamferBoxDrawable(
                    context = this@showExpandedPanel,
                    fillColor = Color.argb(215, 0, 229, 255),
                    strokeColor = cyanNeon,
                    cutDp = 2f,
                    showBrackets = false,
                    strokeWidthDp = 0.5f
                )
            }
            addView(pill)
        }

        var swipeStartY = 0f
        consoleRoot.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    swipeStartY = ev.rawY
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (ev.rawY - swipeStartY < -dp(32)) {
                        collapseImmediately()
                        true
                    } else {
                        false
                    }
                }
                else -> false
            }
        }
        bottomGripBar.setOnClickListener { collapseImmediately() }
        consoleRoot.addView(bottomGripBar)

        outerWrapper.addView(consoleRoot)

        panelView = outerWrapper
        attachedMainViews.add(outerWrapper)
        ensureFpsTracking(prefs)
        runCatching { windowManager.addView(outerWrapper, params) }

        if (animateDrop) {
            consoleRoot.translationY = -dp(240).toFloat()
            consoleRoot.alpha = 0f
            consoleRoot.animate()
                .translationY(0f)
                .alpha(1f)
                .setDuration(180L)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }

        panelRefreshJob?.cancel()
        panelRefreshJob = serviceScope.launch {
            while (isActive && panelView != null) {
                updatePanelTelemetry()
                delay(1800)
            }
        }
    }
}

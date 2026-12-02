package com.example.system

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Choreographer
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.BoostSessionLogEntity
import com.example.data.local.LunBoosterDatabase
import com.example.data.local.UserPreferencesRepository
import com.example.data.model.CrosshairColor
import com.example.data.model.CrosshairStyle
import com.example.data.model.OverlaySide
import com.example.data.model.OverlayStyle
import com.example.data.model.ThemePalette
import com.example.data.model.UserPreferences
import com.example.widget.LunBoosterWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

class FloatingBoosterService : Service() {

    companion object {
        const val ACTION_START = "com.example.ACTION_START_FLOATING"
        const val ACTION_STOP = "com.example.ACTION_STOP_FLOATING"
        const val ACTION_RESTORE_NORMAL = "com.example.ACTION_RESTORE_NORMAL_FROM_OVERLAY"
        const val ACTION_REFRESH_STYLE = "com.example.ACTION_REFRESH_FLOATING_STYLE"
        private const val NOTIFICATION_ID = 4201

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun start(context: Context) {
            if (!Settings.canDrawOverlays(context)) return
            val intent = Intent(context, FloatingBoosterService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, FloatingBoosterService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }

        fun refreshStyle(context: Context) {
            if (!_isRunning.value) return
            val intent = Intent(context, FloatingBoosterService::class.java).apply {
                action = ACTION_REFRESH_STYLE
            }
            context.startService(intent)
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var windowManager: WindowManager
    private lateinit var telemetryEngine: SystemTelemetryEngine
    private lateinit var boostEngine: BoostAndFocusEngine
    private lateinit var thermalNotifier: ThermalAlertNotifier
    private lateinit var prefsRepository: UserPreferencesRepository
    private lateinit var database: LunBoosterDatabase

    private var handleView: View? = null
    private var panelView: View? = null
    private var miniHudView: View? = null
    private var miniHudTextView: TextView? = null
    private var crosshairView: CrosshairOverlayView? = null
    private var panelRefreshJob: Job? = null
    private var miniHudRefreshJob: Job? = null

    private var fpsTrackingActive = false
    private var frameCount = 0
    private var lastFpsSampleNs = 0L
    private var currentMeasuredFps = 60
    private val fpsFrameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!fpsTrackingActive) return
            if (lastFpsSampleNs == 0L) {
                lastFpsSampleNs = frameTimeNanos
            }
            frameCount++
            val elapsedNs = frameTimeNanos - lastFpsSampleNs
            if (elapsedNs >= 1_000_000_000L) {
                currentMeasuredFps = ((frameCount * 1_000_000_000L) / elapsedNs).toInt().coerceIn(1, 144)
                frameCount = 0
                lastFpsSampleNs = frameTimeNanos
            }
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    private var ramStatView: TextView? = null
    private var tempStatView: TextView? = null
    private var pingStatView: TextView? = null
    private var focusButtonContainer: LinearLayout? = null
    private var focusButtonIcon: ImageView? = null
    private var focusButtonText: TextView? = null
    private var shownFreeformHint = false

    private var batteryReceiverRegistered = false
    private val batteryThermalReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            serviceScope.launch(Dispatchers.IO) {
                val prefs = prefsRepository.getSnapshot()
                val snapshot = telemetryEngine.captureSnapshot()
                thermalNotifier.evaluateAndNotify(
                    currentTempC = snapshot.temperatureCelsius,
                    thresholdC = prefs.thermalThresholdCelsius,
                    enabled = prefs.thermalAlertEnabled
                )
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        telemetryEngine = SystemTelemetryEngine(applicationContext)
        boostEngine = BoostAndFocusEngine(applicationContext, telemetryEngine)
        thermalNotifier = ThermalAlertNotifier(applicationContext)
        prefsRepository = UserPreferencesRepository(applicationContext)
        database = LunBoosterDatabase.getInstance(applicationContext)
        thermalNotifier.ensureChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopOverlayAndSelf()
                return START_NOT_STICKY
            }
            ACTION_RESTORE_NORMAL -> {
                boostEngine.restoreNormalMode(stopOverlay = false)
                Toast.makeText(
                    applicationContext,
                    getString(R.string.restore_normal_done),
                    Toast.LENGTH_SHORT
                ).show()
                stopOverlayAndSelf()
                return START_NOT_STICKY
            }
            ACTION_REFRESH_STYLE -> {
                if (Settings.canDrawOverlays(this)) {
                    serviceScope.launch {
                        val wasExpanded = panelView != null
                        removeViews()
                        if (wasExpanded) {
                            showExpandedPanel()
                        } else {
                            showCollapsedHandle()
                        }
                    }
                }
                return START_STICKY
            }
        }

        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        val notification = buildForegroundNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        _isRunning.value = true
        registerThermalReceiver()

        serviceScope.launch {
            if (handleView == null && panelView == null) {
                showCollapsedHandle()
            } else {
                syncAuxiliaryOverlays(prefsRepository.getSnapshot())
            }
        }

        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        _isRunning.value = false
        unregisterThermalReceiver()
        panelRefreshJob?.cancel()
        removeAuxiliaryOverlays()
        removeViews()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun stopOverlayAndSelf() {
        _isRunning.value = false
        removeAuxiliaryOverlays()
        removeViews()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun registerThermalReceiver() {
        if (batteryReceiverRegistered) return
        runCatching {
            registerReceiver(batteryThermalReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            batteryReceiverRegistered = true
        }
    }

    private fun unregisterThermalReceiver() {
        if (!batteryReceiverRegistered) return
        runCatching { unregisterReceiver(batteryThermalReceiver) }
        batteryReceiverRegistered = false
    }

    private fun buildForegroundNotification(): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val restoreIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, FloatingBoosterService::class.java).apply { action = ACTION_RESTORE_NORMAL },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, FloatingBoosterService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, ThermalAlertNotifier.CHANNEL_OVERLAY_ID)
            .setSmallIcon(R.drawable.ic_lun_bolt)
            .setContentTitle(getString(R.string.overlay_notif_title))
            .setContentText(getString(R.string.overlay_notif_body))
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openAppIntent)
            .addAction(0, getString(R.string.restore_normal_button), restoreIntent)
            .addAction(0, getString(R.string.overlay_stop_action), stopIntent)
            .build()
    }

    private suspend fun showCollapsedHandle() {
        removeViews()
        val prefs = prefsRepository.getSnapshot()
        syncAuxiliaryOverlays(prefs)
        val (accentColor, _) = paletteColors(prefs.themePalette)
        val isLeft = prefs.overlaySide == OverlaySide.LEFT

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = (if (isLeft) Gravity.START else Gravity.END) or Gravity.CENTER_VERTICAL
            x = if (prefs.overlayStyle == OverlayStyle.EDGE_SIDEBAR) 0 else dp(10)
            y = -dp(40)
        }

        val view: View = if (prefs.overlayStyle == OverlayStyle.EDGE_SIDEBAR) {
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                val bg = GradientDrawable().apply {
                    setColor(Color.argb(215, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)))
                    val r = dp(12).toFloat()
                    cornerRadii = if (isLeft) {
                        floatArrayOf(0f, 0f, r, r, r, r, 0f, 0f)
                    } else {
                        floatArrayOf(r, r, 0f, 0f, 0f, 0f, r, r)
                    }
                }
                background = bg
                setPadding(dp(4), dp(14), dp(4), dp(14))
                val bar = View(context).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(4), dp(38))
                    background = GradientDrawable().apply {
                        setColor(Color.argb(235, 255, 255, 255))
                        cornerRadius = dp(3).toFloat()
                    }
                }
                addView(bar)
            }
        } else {
            val customBitmap = withContext(Dispatchers.IO) {
                boostEngine.loadCustomAppIconBitmap()
            }
            LinearLayout(this).apply {
                gravity = Gravity.CENTER
                val size = dp(48)
                layoutParams = LinearLayout.LayoutParams(size, size)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.WHITE)
                    setStroke(dp(2), accentColor)
                }
                elevation = dp(6).toFloat()
                val icon = ImageView(context).apply {
                    if (customBitmap != null) {
                        setImageBitmap(customBitmap)
                    } else {
                        setImageResource(R.drawable.ic_launcher_logo)
                    }
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(Color.WHITE)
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

        view.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialY = params.y
                    initialX = params.x
                    touchY = event.rawY
                    touchX = event.rawX
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = (event.rawY - touchY).toInt()
                    val dx = (event.rawX - touchX).toInt()
                    if (abs(dy) > dp(6) || abs(dx) > dp(6)) {
                        moved = true
                    }
                    if (prefs.overlayStyle == OverlayStyle.FLOATING_BUBBLE) {
                        params.y = initialY + dy
                        params.x = if (isLeft) initialX + dx else initialX - dx
                    } else {
                        params.y = initialY + dy

                        val inwardSwipe = if (isLeft) dx > dp(28) else dx < -dp(28)
                        if (inwardSwipe) {
                            serviceScope.launch { showExpandedPanel() }
                            return@setOnTouchListener true
                        }
                    }
                    runCatching { windowManager.updateViewLayout(v, params) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        serviceScope.launch { showExpandedPanel() }
                    }
                    true
                }
                else -> false
            }
        }

        handleView = view
        runCatching { windowManager.addView(view, params) }
    }

    private suspend fun showExpandedPanel() {
        removeViews()
        val prefs = prefsRepository.getSnapshot()
        syncAuxiliaryOverlays(prefs)
        val (accentColor, containerColor) = paletteColors(prefs.themePalette)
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
        val customBitmap = withContext(Dispatchers.IO) {
            boostEngine.loadCustomAppIconBitmap()
        }
        val activeGame = boostEngine.getActiveGamingSession()
        val isOutsideGame = boostEngine.isOutsideActiveGame()

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            dp(304),
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = (if (prefs.overlaySide == OverlaySide.LEFT) Gravity.START else Gravity.END) or
                Gravity.CENTER_VERTICAL
            x = dp(10)
            y = 0
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(14))
            background = GradientDrawable().apply {
                setColor(Color.argb(248, 24, 23, 36))
                cornerRadius = dp(22).toFloat()
                setStroke(
                    dp(1),
                    Color.argb(165, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
                )
            }
            elevation = dp(12).toFloat()
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        val headerLogo = ImageView(this).apply {
            if (customBitmap != null) {
                setImageBitmap(customBitmap)
            } else {
                setImageResource(R.drawable.ic_launcher_logo)
            }
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dp(8).toFloat()
            }
            clipToOutline = true
            layoutParams = LinearLayout.LayoutParams(dp(28), dp(28)).apply {
                marginEnd = dp(10)
            }
            contentDescription = getString(R.string.app_name)
        }

        val titleColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val title = TextView(this).apply {
            text = getString(R.string.app_name)
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTypeface(null, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        titleColumn.addView(title)

        if (activeGame != null && activeGame.gameName.isNotBlank()) {
            val subtitle = TextView(this).apply {
                text = activeGame.gameName
                setTextColor(Color.rgb(140, 227, 194))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            titleColumn.addView(subtitle)
        }

        val collapseBtn = makePillButton("—", Color.argb(42, 255, 255, 255), Color.WHITE) {
            serviceScope.launch { showCollapsedHandle() }
        }
        header.addView(headerLogo)
        header.addView(titleColumn)
        header.addView(collapseBtn)
        root.addView(header)

        val statsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
        }
        val ramCard = createMetricBox(getString(R.string.widget_ram), accentColor, includeMarginEnd = true)
        val tempCard = createMetricBox(getString(R.string.widget_temp), Color.rgb(242, 163, 121), includeMarginEnd = true)
        val pingCard = createMetricBox(getString(R.string.badge_ping), Color.rgb(140, 227, 194), includeMarginEnd = false)
        ramStatView = ramCard.second
        tempStatView = tempCard.second
        pingStatView = pingCard.second
        statsRow.addView(ramCard.first)
        statsRow.addView(tempCard.first)
        statsRow.addView(pingCard.first)
        root.addView(statsRow)

        val actionsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        }

        val boostBtn = createIconActionButton(
            label = getString(R.string.widget_boost_btn),
            iconRes = R.drawable.ic_lun_boost_rocket,
            textColor = Color.WHITE,
            iconTint = Color.WHITE,
            bgColor = accentColor,
            strokeColor = null,
            heightDp = 38,
            weight = 1f,
            marginStartDp = 0
        ) {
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

        val focusContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(10), 0, dp(10), 0)
            layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f).apply {
                marginStart = dp(8)
            }
            setOnClickListener {
                if (!boostEngine.hasDndPermission()) {
                    boostEngine.openDndSettings()
                } else {
                    boostEngine.setFocusMode(!boostEngine.isFocusModeActive())
                    updateFocusButtonStyle(containerColor, accentColor)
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
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(null, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        focusContainer.addView(focusIcon)
        focusContainer.addView(focusText)

        focusButtonContainer = focusContainer
        focusButtonIcon = focusIcon
        focusButtonText = focusText
        updateFocusButtonStyle(containerColor, accentColor)

        actionsRow.addView(boostBtn)
        actionsRow.addView(focusContainer)
        root.addView(actionsRow)

        val toolsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }
        val mintActiveBg = Color.rgb(140, 227, 194)
        val darkText = Color.rgb(20, 28, 25)
        val inactiveBg = Color.argb(34, 255, 255, 255)
        val inactiveStroke = Color.argb(70, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))

        val hudActive = prefs.miniHudEnabled
        val hudBtn = createIconActionButton(
            label = getString(R.string.mini_hud_short),
            iconRes = R.drawable.ic_lun_mini_hud,
            textColor = if (hudActive) darkText else Color.WHITE,
            iconTint = if (hudActive) darkText else Color.WHITE,
            bgColor = if (hudActive) mintActiveBg else inactiveBg,
            strokeColor = if (hudActive) null else inactiveStroke,
            heightDp = 33,
            weight = 1f,
            marginStartDp = 0,
            textSizeSp = 10.5f,
            iconSizeDp = 13
        ) {
            serviceScope.launch {
                prefsRepository.setMiniHudEnabled(!prefs.miniHudEnabled)
                showExpandedPanel()
            }
        }

        val crosshairActive = prefs.crosshairEnabled
        val crosshairBtn = createIconActionButton(
            label = getString(R.string.crosshair_short),
            iconRes = R.drawable.ic_lun_crosshair,
            textColor = if (crosshairActive) darkText else Color.WHITE,
            iconTint = if (crosshairActive) darkText else Color.WHITE,
            bgColor = if (crosshairActive) mintActiveBg else inactiveBg,
            strokeColor = if (crosshairActive) null else inactiveStroke,
            heightDp = 33,
            weight = 1f,
            marginStartDp = 6,
            textSizeSp = 10.5f,
            iconSizeDp = 13
        ) {
            serviceScope.launch {
                prefsRepository.setCrosshairEnabled(!prefs.crosshairEnabled)
                showExpandedPanel()
            }
        }

        val brightLocked = boostEngine.isBrightnessLocked()
        val brightBtn = createIconActionButton(
            label = getString(R.string.brightness_lock_short),
            iconRes = R.drawable.ic_lun_brightness_lock,
            textColor = if (brightLocked) darkText else Color.WHITE,
            iconTint = if (brightLocked) darkText else Color.WHITE,
            bgColor = if (brightLocked) mintActiveBg else inactiveBg,
            strokeColor = if (brightLocked) null else inactiveStroke,
            heightDp = 33,
            weight = 1f,
            marginStartDp = 6,
            textSizeSp = 10.5f,
            iconSizeDp = 13
        ) {
            if (!boostEngine.hasWriteSettingsPermission()) {
                boostEngine.openWriteSettingsPermissionSettings()
            } else {
                val targetState = !boostEngine.isBrightnessLocked()
                boostEngine.setBrightnessLock(targetState, 80)
                Toast.makeText(
                    applicationContext,
                    if (targetState) getString(R.string.brightness_locked_toast, 80)
                    else getString(R.string.brightness_unlocked_toast),
                    Toast.LENGTH_SHORT
                ).show()
                serviceScope.launch { showExpandedPanel() }
            }
        }

        toolsRow.addView(hudBtn)
        toolsRow.addView(crosshairBtn)
        toolsRow.addView(brightBtn)
        root.addView(toolsRow)

        val chatHeaderRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
        }
        val chatLabel = TextView(this).apply {
            text = getString(R.string.overlay_quick_chat_label)
            setTextColor(Color.rgb(185, 180, 210))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTypeface(null, Typeface.BOLD)
        }
        chatHeaderRow.addView(chatLabel)
        root.addView(chatHeaderRow)

        if (enabledChats.isEmpty()) {
            val hint = TextView(this).apply {
                text = getString(R.string.overlay_no_chat_apps)
                setTextColor(Color.rgb(155, 150, 180))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                setPadding(0, dp(6), 0, dp(4))
            }
            root.addView(hint)
        } else {
            val scrollView = HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(8) }
            }
            val chatRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            enabledChats.forEachIndexed { index, chatApp ->
                val isLast = index == enabledChats.lastIndex
                val item = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    setPadding(dp(6), dp(8), dp(6), dp(8))
                    background = GradientDrawable().apply {
                        setColor(Color.argb(34, 255, 255, 255))
                        cornerRadius = dp(14).toFloat()
                        setStroke(dp(1), Color.argb(30, 255, 255, 255))
                    }
                    layoutParams = LinearLayout.LayoutParams(
                        dp(64),
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        marginEnd = if (isLast) 0 else dp(8)
                    }

                    val iconView = ImageView(context).apply {
                        layoutParams = LinearLayout.LayoutParams(dp(30), dp(30))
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
                        setTextColor(Color.rgb(235, 233, 245))
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                        gravity = Gravity.CENTER
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { topMargin = dp(5) }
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
                        serviceScope.launch { showCollapsedHandle() }
                    }
                }
                chatRow.addView(item)
            }
            scrollView.addView(chatRow)
            root.addView(scrollView)
        }

        if (activeGame != null && activeGame.packageName.isNotBlank() && isOutsideGame) {
            val backToGameBtn = createIconActionButton(
                label = getString(R.string.overlay_back_to_game, activeGame.gameName),
                iconRes = R.drawable.ic_lun_nav_games,
                textColor = Color.WHITE,
                iconTint = Color.WHITE,
                bgColor = Color.argb(72, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)),
                strokeColor = Color.argb(160, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)),
                heightDp = 36,
                weight = 0f,
                marginStartDp = 0
            ) {
                boostEngine.launchGame(activeGame.packageName)
                serviceScope.launch { showCollapsedHandle() }
            }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(36)
                ).apply { topMargin = dp(10) }
            }
            root.addView(backToGameBtn)
        }

        val footerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        }

        val mintColor = Color.rgb(140, 227, 194)
        val restoreBtn = createIconActionButton(
            label = getString(R.string.restore_normal_button),
            iconRes = R.drawable.ic_lun_restore_normal,
            textColor = mintColor,
            iconTint = mintColor,
            bgColor = Color.argb(34, 140, 227, 194),
            strokeColor = Color.argb(75, 140, 227, 194),
            heightDp = 34,
            weight = 1f,
            marginStartDp = 0,
            textSizeSp = 11f,
            iconSizeDp = 13
        ) {
            boostEngine.restoreNormalMode(stopOverlay = false)
            Toast.makeText(
                applicationContext,
                getString(R.string.restore_normal_done),
                Toast.LENGTH_SHORT
            ).show()
            stopOverlayAndSelf()
        }

        val openAppColor = Color.rgb(205, 196, 255)
        val openAppBtn = createIconActionButton(
            label = getString(R.string.overlay_open_app),
            iconRes = R.drawable.ic_lun_nav_dashboard,
            textColor = openAppColor,
            iconTint = openAppColor,
            bgColor = Color.argb(30, 255, 255, 255),
            strokeColor = Color.argb(55, 255, 255, 255),
            heightDp = 34,
            weight = 1f,
            marginStartDp = 8,
            textSizeSp = 11f,
            iconSizeDp = 13
        ) {
            boostEngine.markOutsideActiveGame(true)
            startActivity(
                Intent(applicationContext, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
            )
            serviceScope.launch { showCollapsedHandle() }
        }

        footerRow.addView(restoreBtn)
        footerRow.addView(openAppBtn)
        root.addView(footerRow)

        panelView = root
        runCatching { windowManager.addView(root, params) }

        panelRefreshJob?.cancel()
        panelRefreshJob = serviceScope.launch {
            while (isActive && panelView != null) {
                updatePanelTelemetry()
                delay(2000)
            }
        }
    }

    private fun syncAuxiliaryOverlays(prefs: UserPreferences) {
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
                    setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
                    setPadding(dp(10), dp(5), dp(10), dp(5))
                    background = GradientDrawable().apply {
                        setColor(Color.argb(210, 20, 19, 32))
                        cornerRadius = dp(12).toFloat()
                        setStroke(
                            dp(1),
                            Color.argb(175, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
                        )
                    }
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
            if (!fpsTrackingActive) {
                fpsTrackingActive = true
                frameCount = 0
                lastFpsSampleNs = 0L
                Choreographer.getInstance().postFrameCallback(fpsFrameCallback)
            }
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
                        delay(1200)
                    }
                }
            }
        } else {
            stopMiniHudOverlay()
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

    private fun stopMiniHudOverlay() {
        fpsTrackingActive = false
        Choreographer.getInstance().removeFrameCallback(fpsFrameCallback)
        miniHudRefreshJob?.cancel()
        miniHudRefreshJob = null
        miniHudView?.let { runCatching { windowManager.removeView(it) } }
        miniHudView = null
        miniHudTextView = null
    }

    private fun stopCrosshairOverlay() {
        crosshairView?.let { runCatching { windowManager.removeView(it) } }
        crosshairView = null
    }

    private fun removeAuxiliaryOverlays() {
        stopMiniHudOverlay()
        stopCrosshairOverlay()
    }

    private fun createIconActionButton(
        label: String,
        iconRes: Int,
        textColor: Int,
        iconTint: Int,
        bgColor: Int,
        strokeColor: Int?,
        heightDp: Int,
        weight: Float,
        marginStartDp: Int,
        textSizeSp: Float = 12f,
        iconSizeDp: Int = 15,
        onClick: () -> Unit
    ): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(8), 0, dp(8), 0)
            background = GradientDrawable().apply {
                setColor(bgColor)
                cornerRadius = dp(12).toFloat()
                if (strokeColor != null) {
                    setStroke(dp(1), strokeColor)
                }
            }
            if (weight > 0f) {
                layoutParams = LinearLayout.LayoutParams(0, dp(heightDp), weight).apply {
                    marginStart = dp(marginStartDp)
                }
            }
            val icon = ImageView(context).apply {
                setImageResource(iconRes)
                setColorFilter(iconTint)
                layoutParams = LinearLayout.LayoutParams(dp(iconSizeDp), dp(iconSizeDp)).apply {
                    marginEnd = dp(5)
                }
            }
            val text = TextView(context).apply {
                text = label
                setTextColor(textColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeSp)
                setTypeface(null, Typeface.BOLD)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            addView(icon)
            addView(text)
            setOnClickListener { onClick() }
        }
    }

    private fun updatePanelTelemetry() {
        serviceScope.launch {
            val snap = withContext(Dispatchers.IO) {
                telemetryEngine.captureSnapshot(measureNetworkPing = true)
            }
            ramStatView?.text = String.format("%.1f%%", snap.ramPercentExact)
            tempStatView?.text = String.format("%.1f°C", snap.temperatureCelsius)
            pingStatView?.text = snap.pingMs?.let { "${it}ms" } ?: "--"
        }
    }

    private fun updateFocusButtonStyle(containerColor: Int, accentColor: Int) {
        val active = boostEngine.isFocusModeActive()
        val fgColor = if (active) Color.rgb(20, 28, 25) else Color.WHITE
        focusButtonText?.apply {
            text = if (active) "DND ON" else getString(R.string.focus_mode_title)
            setTextColor(fgColor)
        }
        focusButtonIcon?.setColorFilter(fgColor)
        focusButtonContainer?.background = GradientDrawable().apply {
            setColor(if (active) Color.rgb(140, 227, 194) else Color.argb(40, 255, 255, 255))
            cornerRadius = dp(12).toFloat()
            if (!active) {
                setStroke(
                    dp(1),
                    Color.argb(95, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
                )
            }
        }
    }

    private fun createMetricBox(
        label: String,
        valueColor: Int,
        includeMarginEnd: Boolean
    ): Pair<LinearLayout, TextView> {
        val valueTv = TextView(this).apply {
            text = "--"
            setTextColor(valueColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            maxLines = 1
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(2) }
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(6), dp(8), dp(6), dp(8))
            background = GradientDrawable().apply {
                setColor(Color.argb(34, 255, 255, 255))
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), Color.argb(26, 255, 255, 255))
            }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = if (includeMarginEnd) dp(6) else 0
            }
            addView(TextView(context).apply {
                text = label
                setTextColor(Color.rgb(175, 170, 200))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                setTypeface(null, Typeface.BOLD)
                maxLines = 1
                gravity = Gravity.CENTER
            })
            addView(valueTv)
        }
        return box to valueTv
    }

    private fun makePillButton(
        text: String,
        bgColor: Int,
        textColor: Int,
        onClick: () -> Unit
    ): TextView = TextView(this).apply {
        this.text = text
        setTextColor(textColor)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        setTypeface(null, Typeface.BOLD)
        gravity = Gravity.CENTER
        background = GradientDrawable().apply {
            setColor(bgColor)
            cornerRadius = dp(10).toFloat()
        }
        layoutParams = LinearLayout.LayoutParams(dp(32), dp(28))
        setOnClickListener { onClick() }
    }

    private fun removeViews() {
        panelRefreshJob?.cancel()
        panelRefreshJob = null
        handleView?.let { runCatching { windowManager.removeView(it) } }
        panelView?.let { runCatching { windowManager.removeView(it) } }
        handleView = null
        panelView = null
        ramStatView = null
        tempStatView = null
        pingStatView = null
        focusButtonContainer = null
        focusButtonIcon = null
        focusButtonText = null
    }

    private fun paletteColors(palette: ThemePalette): Pair<Int, Int> = when (palette) {
        ThemePalette.CRIMSON_MECHA -> Color.rgb(255, 46, 85) to Color.rgb(255, 224, 232)
        ThemePalette.LAVENDER_MINT -> Color.rgb(124, 106, 230) to Color.rgb(234, 230, 255)
        ThemePalette.SAKURA_PEACH -> Color.rgb(225, 107, 146) to Color.rgb(255, 232, 239)
        ThemePalette.SKY_CREAM -> Color.rgb(92, 152, 224) to Color.rgb(227, 241, 255)
        ThemePalette.SAGE_SAND -> Color.rgb(94, 168, 125) to Color.rgb(225, 245, 233)
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()
}

private class CrosshairOverlayView(
    context: Context,
    private var style: CrosshairStyle,
    private var colorArgb: Int
) : View(context) {

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.argb(180, 0, 0, 0)
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    fun updateSpec(newStyle: CrosshairStyle, newColorArgb: Int) {
        style = newStyle
        colorArgb = newColorArgb
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val r = (width.coerceAtMost(height) / 2f) * 0.78f
        val density = resources.displayMetrics.density

        strokePaint.color = colorArgb
        strokePaint.strokeWidth = 2f * density
        outlinePaint.strokeWidth = 3.6f * density
        fillPaint.color = colorArgb

        when (style) {
            CrosshairStyle.CROSS_DOT -> {
                val gap = 4f * density
                canvas.drawLine(cx - r, cy, cx - gap, cy, outlinePaint)
                canvas.drawLine(cx + gap, cy, cx + r, cy, outlinePaint)
                canvas.drawLine(cx, cy - r, cx, cy - gap, outlinePaint)
                canvas.drawLine(cx, cy + gap, cx, cy + r, outlinePaint)

                canvas.drawLine(cx - r, cy, cx - gap, cy, strokePaint)
                canvas.drawLine(cx + gap, cy, cx + r, cy, strokePaint)
                canvas.drawLine(cx, cy - r, cx, cy - gap, strokePaint)
                canvas.drawLine(cx, cy + gap, cx, cy + r, strokePaint)
                canvas.drawCircle(cx, cy, 1.8f * density, fillPaint)
            }
            CrosshairStyle.CIRCLE_DOT -> {
                canvas.drawCircle(cx, cy, r * 0.72f, outlinePaint)
                canvas.drawCircle(cx, cy, r * 0.72f, strokePaint)
                canvas.drawCircle(cx, cy, 2.2f * density, fillPaint)
            }
            CrosshairStyle.CHEVRON -> {
                val arm = r * 0.65f
                canvas.drawLine(cx - arm, cy + arm * 0.55f, cx, cy - arm * 0.35f, outlinePaint)
                canvas.drawLine(cx, cy - arm * 0.35f, cx + arm, cy + arm * 0.55f, outlinePaint)
                canvas.drawLine(cx - arm, cy + arm * 0.55f, cx, cy - arm * 0.35f, strokePaint)
                canvas.drawLine(cx, cy - arm * 0.35f, cx + arm, cy + arm * 0.55f, strokePaint)
                canvas.drawCircle(cx, cy + arm * 0.65f, 1.8f * density, fillPaint)
            }
            CrosshairStyle.DOT_ONLY -> {
                canvas.drawCircle(cx, cy, 3.2f * density, outlinePaint)
                canvas.drawCircle(cx, cy, 2.8f * density, fillPaint)
            }
        }
    }
}

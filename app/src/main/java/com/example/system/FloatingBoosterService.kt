package com.example.system

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.TypedValue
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
import com.example.data.model.OverlaySide
import com.example.data.model.OverlayStyle
import com.example.data.model.ThemePalette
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
    private var panelRefreshJob: Job? = null

    private var ramStatView: TextView? = null
    private var tempStatView: TextView? = null
    private var pingStatView: TextView? = null
    private var focusButtonView: TextView? = null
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
                        removeViews()
                        showCollapsedHandle()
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
            }
        }

        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        _isRunning.value = false
        unregisterThermalReceiver()
        panelRefreshJob?.cancel()
        removeViews()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun stopOverlayAndSelf() {
        _isRunning.value = false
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
        val (accentColor, containerColor) = paletteColors(prefs.themePalette)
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
        val (accentColor, containerColor) = paletteColors(prefs.themePalette)
        val enabledChats = withContext(Dispatchers.IO) {
            database.quickChatAppDao().getEnabledNow()
        }

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            dp(296),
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
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = GradientDrawable().apply {
                setColor(Color.argb(245, 29, 27, 42))
                cornerRadius = dp(24).toFloat()
                setStroke(dp(1), Color.argb(180, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)))
            }
            elevation = dp(10).toFloat()
        }

        val customBitmap = withContext(Dispatchers.IO) {
            boostEngine.loadCustomAppIconBitmap()
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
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
            layoutParams = LinearLayout.LayoutParams(dp(24), dp(24)).apply {
                marginEnd = dp(8)
            }
            contentDescription = getString(R.string.app_name)
        }
        val title = TextView(this).apply {
            text = getString(R.string.app_name)
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val collapseBtn = makePillButton("—", Color.argb(50, 255, 255, 255), Color.WHITE) {
            serviceScope.launch { showCollapsedHandle() }
        }
        header.addView(headerLogo)
        header.addView(title)
        header.addView(collapseBtn)
        root.addView(header)

        val statsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        }
        val ramCard = createMetricBox(getString(R.string.widget_ram), accentColor)
        val tempCard = createMetricBox(getString(R.string.widget_temp), Color.rgb(242, 163, 121))
        val pingCard = createMetricBox(getString(R.string.badge_ping), Color.rgb(140, 227, 194))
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

        val boostBtn = TextView(this).apply {
            text = getString(R.string.widget_boost_btn)
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            compoundDrawablePadding = dp(6)
            ContextCompat.getDrawable(context, R.drawable.ic_lun_boost_rocket)?.mutate()?.let { d ->
                d.setBounds(0, 0, dp(16), dp(16))
                d.setTint(Color.WHITE)
                setCompoundDrawables(d, null, null, null)
            }
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply {
                setColor(accentColor)
                cornerRadius = dp(14).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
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

        val focusBtn = TextView(this).apply {
            text = getString(R.string.focus_mode_title)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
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
        focusButtonView = focusBtn
        updateFocusButtonStyle(containerColor, accentColor)

        actionsRow.addView(boostBtn)
        actionsRow.addView(focusBtn)
        root.addView(actionsRow)

        val chatLabel = TextView(this).apply {
            text = getString(R.string.overlay_quick_chat_label)
            setTextColor(Color.rgb(190, 185, 215))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
        }
        root.addView(chatLabel)

        if (enabledChats.isEmpty()) {
            val hint = TextView(this).apply {
                text = getString(R.string.overlay_no_chat_apps)
                setTextColor(Color.rgb(165, 160, 190))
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
            enabledChats.forEach { chatApp ->
                val item = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    setPadding(dp(8), dp(6), dp(8), dp(6))
                    background = GradientDrawable().apply {
                        setColor(Color.argb(42, 255, 255, 255))
                        cornerRadius = dp(14).toFloat()
                    }
                    layoutParams = LinearLayout.LayoutParams(
                        dp(64),
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { marginEnd = dp(8) }

                    val iconView = ImageView(context).apply {
                        layoutParams = LinearLayout.LayoutParams(dp(30), dp(30))
                        val appIcon = runCatching {
                            packageManager.getApplicationIcon(chatApp.packageName)
                        }.getOrNull()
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
                        setTextColor(Color.WHITE)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                        gravity = Gravity.CENTER
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { topMargin = dp(4) }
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

        val activeGame = boostEngine.getActiveGamingSession()
        if (activeGame != null && activeGame.packageName.isNotBlank()) {
            val backToGameBtn = TextView(this).apply {
                text = getString(R.string.overlay_back_to_game, activeGame.gameName)
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTypeface(null, Typeface.BOLD)
                gravity = Gravity.CENTER
                compoundDrawablePadding = dp(6)
                ContextCompat.getDrawable(context, R.drawable.ic_lun_nav_games)?.mutate()?.let { d ->
                    d.setBounds(0, 0, dp(15), dp(15))
                    d.setTint(Color.WHITE)
                    setCompoundDrawables(d, null, null, null)
                }
                setPadding(dp(12), dp(8), dp(12), dp(8))
                background = GradientDrawable().apply {
                    setColor(Color.argb(65, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)))
                    cornerRadius = dp(12).toFloat()
                    setStroke(dp(1), Color.argb(140, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)))
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(10) }
                setOnClickListener {
                    boostEngine.launchGame(activeGame.packageName)
                    serviceScope.launch { showCollapsedHandle() }
                }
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

        val restoreBtn = TextView(this).apply {
            text = getString(R.string.restore_normal_button)
            setTextColor(Color.rgb(140, 227, 194))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            compoundDrawablePadding = dp(5)
            ContextCompat.getDrawable(context, R.drawable.ic_lun_restore_normal)?.mutate()?.let { d ->
                d.setBounds(0, 0, dp(14), dp(14))
                d.setTint(Color.rgb(140, 227, 194))
                setCompoundDrawables(d, null, null, null)
            }
            setPadding(dp(10), dp(7), dp(10), dp(7))
            background = GradientDrawable().apply {
                setColor(Color.argb(38, 140, 227, 194))
                cornerRadius = dp(12).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.2f)
            setOnClickListener {
                boostEngine.restoreNormalMode(stopOverlay = false)
                Toast.makeText(
                    applicationContext,
                    getString(R.string.restore_normal_done),
                    Toast.LENGTH_SHORT
                ).show()
                stopOverlayAndSelf()
            }
        }

        val openAppBtn = TextView(this).apply {
            text = getString(R.string.overlay_open_app)
            setTextColor(Color.rgb(197, 187, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(7), dp(8), dp(7))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(6)
            }
            setOnClickListener {
                startActivity(
                    Intent(applicationContext, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    }
                )
                serviceScope.launch { showCollapsedHandle() }
            }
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
        focusButtonView?.apply {
            text = if (active) "DND ON" else getString(R.string.focus_mode_title)
            setTextColor(fgColor)
            compoundDrawablePadding = dp(6)
            ContextCompat.getDrawable(context, R.drawable.ic_lun_focus_shield)?.mutate()?.let { d ->
                d.setBounds(0, 0, dp(16), dp(16))
                d.setTint(fgColor)
                setCompoundDrawables(d, null, null, null)
            }
            background = GradientDrawable().apply {
                setColor(if (active) Color.rgb(140, 227, 194) else Color.argb(45, 255, 255, 255))
                cornerRadius = dp(14).toFloat()
                if (!active) setStroke(dp(1), Color.argb(90, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)))
            }
        }
    }

    private fun createMetricBox(label: String, valueColor: Int): Pair<LinearLayout, TextView> {
        val valueTv = TextView(this).apply {
            text = "--"
            setTextColor(valueColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            gravity = Gravity.CENTER
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(6), dp(8), dp(6), dp(8))
            background = GradientDrawable().apply {
                setColor(Color.argb(38, 255, 255, 255))
                cornerRadius = dp(14).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(6)
            }
            addView(TextView(context).apply {
                text = label
                setTextColor(Color.rgb(180, 175, 205))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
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
        setPadding(dp(10), dp(4), dp(10), dp(4))
        background = GradientDrawable().apply {
            setColor(bgColor)
            cornerRadius = dp(10).toFloat()
        }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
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
        focusButtonView = null
    }

    private fun paletteColors(palette: ThemePalette): Pair<Int, Int> = when (palette) {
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

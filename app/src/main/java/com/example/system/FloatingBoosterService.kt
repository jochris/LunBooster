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
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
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
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.BoostSessionLogEntity
import com.example.data.local.LunBoosterDatabase
import com.example.data.local.UserPreferencesRepository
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    private val overlayMutex = Mutex()
    private val attachedMainViews = mutableListOf<View>()

    private lateinit var windowManager: WindowManager
    private lateinit var telemetryEngine: SystemTelemetryEngine
    private lateinit var boostEngine: BoostAndFocusEngine
    private lateinit var thermalNotifier: ThermalAlertNotifier
    private lateinit var prefsRepository: UserPreferencesRepository
    private lateinit var database: LunBoosterDatabase

    private var axgcDisplayTypeface: Typeface = Typeface.DEFAULT_BOLD
    private var axgcUiTypeface: Typeface = Typeface.DEFAULT_BOLD
    private var axgcTechTypeface: Typeface = Typeface.MONOSPACE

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

    private var fpsStatView: TextView? = null
    private var ramStatView: TextView? = null
    private var tempStatView: TextView? = null
    private var pingStatView: TextView? = null
    private var focusButtonContainer: LinearLayout? = null
    private var focusButtonIcon: ImageView? = null
    private var focusButtonText: TextView? = null
    private var focusStatusDot: View? = null
    private var shownFreeformHint = false

    private var savedHandleY: Int = -1
    private var savedHandleX: Int = -1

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

        runCatching {
            ResourcesCompat.getFont(this, R.font.orbitron)?.let {
                axgcDisplayTypeface = Typeface.create(it, Typeface.BOLD)
            }
            ResourcesCompat.getFont(this, R.font.chakra_petch)?.let {
                axgcUiTypeface = Typeface.create(it, Typeface.BOLD)
            }
            ResourcesCompat.getFont(this, R.font.oxanium)?.let {
                axgcTechTypeface = Typeface.create(it, Typeface.BOLD)
            }
        }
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
                        if (wasExpanded) {
                            showExpandedPanel(animateDrop = false)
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
            if (handleView == null && panelView == null && attachedMainViews.isEmpty()) {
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

    private fun ensureFpsTracking(prefs: UserPreferences) {
        val shouldTrack = prefs.miniHudEnabled || panelView != null
        if (shouldTrack && !fpsTrackingActive) {
            fpsTrackingActive = true
            frameCount = 0
            lastFpsSampleNs = 0L
            Choreographer.getInstance().postFrameCallback(fpsFrameCallback)
        } else if (!shouldTrack && fpsTrackingActive) {
            fpsTrackingActive = false
            Choreographer.getInstance().removeFrameCallback(fpsFrameCallback)
        }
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

    private fun detachViewSafely(view: View?) {
        if (view == null) return
        runCatching { view.animate().cancel() }
        val removedImmediate = runCatching {
            windowManager.removeViewImmediate(view)
            true
        }.getOrDefault(false)
        if (!removedImmediate) {
            runCatching { windowManager.removeView(view) }
        }
    }

    private suspend fun showCollapsedHandle() {
        overlayMutex.withLock {
            removeViews()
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
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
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
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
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

    private suspend fun showExpandedPanel(animateDrop: Boolean = true) {
        overlayMutex.withLock {
            removeViews()
            val prefs = prefsRepository.getSnapshot()
            val (accentColor, _) = paletteColors(prefs.themePalette)
            val cyanNeon = Color.rgb(0, 229, 255)
            val amberNeon = Color.rgb(255, 184, 48)
            val emeraldNeon = Color.rgb(0, 245, 160)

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
            val initialSnapshot = withContext(Dispatchers.IO) {
                telemetryEngine.captureSnapshot(measureNetworkPing = false)
            }
            val activeGame = boostEngine.getActiveGamingSession()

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
                cutPx = dp(22).toFloat()
            ).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(14), dp(16), dp(14))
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
                    setColor(Color.rgb(18, 22, 34))
                    cornerRadius = dp(10).toFloat()
                    setStroke(dp(1), Color.argb(190, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)))
                }
                clipToOutline = true
                layoutParams = LinearLayout.LayoutParams(dp(34), dp(34)).apply {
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
                typeface = axgcDisplayTypeface
                letterSpacing = 0.04f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            titleColumn.addView(title)

            val subtitleText = if (activeGame != null && activeGame.gameName.isNotBlank()) {
                activeGame.gameName
            } else {
                getString(R.string.floating_panel_title)
            }
            val subtitle = TextView(this).apply {
                text = subtitleText
                setTextColor(Color.rgb(168, 178, 202))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                typeface = axgcUiTypeface
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            titleColumn.addView(subtitle)

            val liveBadge = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(9), dp(4), dp(9), dp(4))
                background = GradientDrawable().apply {
                    setColor(Color.argb(30, 0, 245, 160))
                    cornerRadius = dp(20).toFloat()
                    setStroke(dp(1), Color.argb(110, 0, 245, 160))
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginEnd = dp(8)
                }
                val dot = View(context).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(6), dp(6)).apply {
                        marginEnd = dp(5)
                    }
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(emeraldNeon)
                    }
                }
                val label = TextView(context).apply {
                    text = "ACTIVE"
                    setTextColor(emeraldNeon)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
                    typeface = axgcTechTypeface
                    letterSpacing = 0.06f
                }
                addView(dot)
                addView(label)
            }

            val collapseBtn = makeTacticalIconButton("✕", accentColor, collapseImmediately)

            header.addView(headerLogo)
            header.addView(titleColumn)
            header.addView(liveBadge)
            header.addView(collapseBtn)
            consoleRoot.addView(header)

            val statsRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(12) }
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

            val actionsRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(10) }
            }

            val boostBtn = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(dp(12), 0, dp(12), 0)
                background = GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    intArrayOf(
                        accentColor,
                        Color.argb(
                            255,
                            (Color.red(accentColor) * 0.82f).toInt(),
                            (Color.green(accentColor) * 0.82f).toInt(),
                            (Color.blue(accentColor) * 0.92f).toInt()
                        )
                    )
                ).apply {
                    cornerRadius = dp(11).toFloat()
                    setStroke(dp(1), Color.argb(135, 255, 255, 255))
                }
                layoutParams = LinearLayout.LayoutParams(0, dp(40), 1.15f)
                val icon = ImageView(context).apply {
                    setImageResource(R.drawable.ic_lun_boost_rocket)
                    setColorFilter(Color.WHITE)
                    layoutParams = LinearLayout.LayoutParams(dp(16), dp(16)).apply {
                        marginEnd = dp(7)
                    }
                }
                val label = TextView(context).apply {
                    text = getString(R.string.widget_boost_btn).uppercase()
                    setTextColor(Color.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    typeface = axgcDisplayTypeface
                    letterSpacing = 0.05f
                    maxLines = 1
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
                gravity = Gravity.CENTER
                setPadding(dp(10), 0, dp(10), 0)
                layoutParams = LinearLayout.LayoutParams(0, dp(40), 1f).apply {
                    marginStart = dp(8)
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
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                typeface = axgcUiTypeface
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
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

            val toolsRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(8) }
            }

            val hudActive = prefs.miniHudEnabled
            val hudTile = createToolToggleTile(
                label = getString(R.string.mini_hud_short),
                iconRes = R.drawable.ic_lun_mini_hud,
                active = hudActive,
                activeColor = cyanNeon,
                accentColor = accentColor,
                marginStartDp = 0
            ) {
                serviceScope.launch {
                    prefsRepository.setMiniHudEnabled(!prefs.miniHudEnabled)
                    showExpandedPanel(animateDrop = false)
                }
            }

            val crosshairActive = prefs.crosshairEnabled
            val crosshairTile = createToolToggleTile(
                label = getString(R.string.crosshair_short),
                iconRes = R.drawable.ic_lun_crosshair,
                active = crosshairActive,
                activeColor = cyanNeon,
                accentColor = accentColor,
                marginStartDp = 7
            ) {
                serviceScope.launch {
                    prefsRepository.setCrosshairEnabled(!prefs.crosshairEnabled)
                    showExpandedPanel(animateDrop = false)
                }
            }

            val brightLocked = boostEngine.isBrightnessLocked()
            val brightTile = createToolToggleTile(
                label = getString(R.string.brightness_lock_short),
                iconRes = R.drawable.ic_lun_brightness_lock,
                active = brightLocked,
                activeColor = amberNeon,
                accentColor = accentColor,
                marginStartDp = 7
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
                    serviceScope.launch { showExpandedPanel(animateDrop = false) }
                }
            }

            toolsRow.addView(hudTile)
            toolsRow.addView(crosshairTile)
            toolsRow.addView(brightTile)
            consoleRoot.addView(toolsRow)

            val chatHeaderRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(11) }
            }
            val chatAccentBar = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(3), dp(12)).apply {
                    marginEnd = dp(6)
                }
                background = GradientDrawable().apply {
                    setColor(accentColor)
                    cornerRadius = dp(2).toFloat()
                }
            }
            val chatLabel = TextView(this).apply {
                text = getString(R.string.overlay_quick_chat_label).uppercase()
                setTextColor(Color.rgb(190, 198, 218))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                typeface = axgcTechTypeface
                letterSpacing = 0.06f
            }
            chatHeaderRow.addView(chatAccentBar)
            chatHeaderRow.addView(chatLabel)
            consoleRoot.addView(chatHeaderRow)

            if (enabledChats.isEmpty()) {
                val hint = TextView(this).apply {
                    text = getString(R.string.overlay_no_chat_apps)
                    setTextColor(Color.rgb(148, 156, 178))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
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
                        setPadding(dp(10), dp(7), dp(11), dp(7))
                        background = GradientDrawable().apply {
                            setColor(Color.argb(30, 255, 255, 255))
                            cornerRadius = dp(10).toFloat()
                            setStroke(dp(1), Color.argb(55, 255, 255, 255))
                        }
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply {
                            marginEnd = if (isLast) 0 else dp(8)
                        }

                        val iconView = ImageView(context).apply {
                            layoutParams = LinearLayout.LayoutParams(dp(22), dp(22)).apply {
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
                            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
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

            val footerRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(10) }
            }

            val restoreBtn = createIconActionButton(
                label = getString(R.string.restore_normal_button),
                iconRes = R.drawable.ic_lun_restore_normal,
                textColor = emeraldNeon,
                iconTint = emeraldNeon,
                bgColor = Color.argb(28, 0, 245, 160),
                strokeColor = Color.argb(85, 0, 245, 160),
                heightDp = 34,
                weight = 1f,
                marginStartDp = 0,
                textSizeSp = 10.5f,
                iconSizeDp = 13
            ) {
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
                bgColor = Color.argb(26, 255, 255, 255),
                strokeColor = Color.argb(65, 255, 255, 255),
                heightDp = 34,
                weight = 1f,
                marginStartDp = 8,
                textSizeSp = 10.5f,
                iconSizeDp = 13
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
                setPadding(0, dp(10), 0, dp(4))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                val pill = View(context).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(52), dp(4))
                    background = GradientDrawable().apply {
                        setColor(Color.argb(210, 0, 229, 255))
                        cornerRadius = dp(2).toFloat()
                    }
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

    private fun createToolToggleTile(
        label: String,
        iconRes: Int,
        active: Boolean,
        activeColor: Int,
        accentColor: Int,
        marginStartDp: Int,
        onClick: () -> Unit
    ): LinearLayout {
        val bgColor = if (active) {
            Color.argb(38, Color.red(activeColor), Color.green(activeColor), Color.blue(activeColor))
        } else {
            Color.argb(24, 255, 255, 255)
        }
        val strokeColor = if (active) {
            Color.argb(190, Color.red(activeColor), Color.green(activeColor), Color.blue(activeColor))
        } else {
            Color.argb(48, 255, 255, 255)
        }
        val contentColor = if (active) activeColor else Color.rgb(225, 230, 242)

        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(9), dp(7), dp(9), dp(7))
            background = GradientDrawable().apply {
                setColor(bgColor)
                cornerRadius = dp(10).toFloat()
                setStroke(dp(1), strokeColor)
            }
            layoutParams = LinearLayout.LayoutParams(0, dp(36), 1f).apply {
                marginStart = dp(marginStartDp)
            }

            val icon = ImageView(context).apply {
                setImageResource(iconRes)
                setColorFilter(if (active) activeColor else accentColor)
                layoutParams = LinearLayout.LayoutParams(dp(14), dp(14)).apply {
                    marginEnd = dp(6)
                }
            }
            val text = TextView(context).apply {
                text = label
                setTextColor(contentColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                typeface = axgcUiTypeface
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val statusDot = View(context).apply {
                layoutParams = LinearLayout.LayoutParams(dp(6), dp(6)).apply {
                    marginStart = dp(4)
                }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(if (active) activeColor else Color.argb(65, 255, 255, 255))
                }
            }

            addView(icon)
            addView(text)
            addView(statusDot)
            setOnClickListener { onClick() }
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
                    typeface = axgcTechTypeface
                    setPadding(dp(10), dp(5), dp(10), dp(5))
                    background = GradientDrawable().apply {
                        setColor(Color.argb(225, 11, 13, 19))
                        cornerRadius = dp(9).toFloat()
                        setStroke(
                            dp(1),
                            Color.argb(195, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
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

    private fun stopMiniHudOverlay() {
        miniHudRefreshJob?.cancel()
        miniHudRefreshJob = null
        detachViewSafely(miniHudView)
        miniHudView = null
        miniHudTextView = null
    }

    private fun stopCrosshairOverlay() {
        detachViewSafely(crosshairView)
        crosshairView = null
    }

    private fun removeAuxiliaryOverlays() {
        fpsTrackingActive = false
        Choreographer.getInstance().removeFrameCallback(fpsFrameCallback)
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
        textSizeSp: Float = 11.5f,
        iconSizeDp: Int = 14,
        onClick: () -> Unit
    ): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(10), 0, dp(10), 0)
            background = GradientDrawable().apply {
                setColor(bgColor)
                cornerRadius = dp(10).toFloat()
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
                    marginEnd = dp(6)
                }
            }
            val text = TextView(context).apply {
                text = label
                setTextColor(textColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeSp)
                typeface = axgcUiTypeface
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
            fpsStatView?.text = "$currentMeasuredFps"
            ramStatView?.text = String.format("%.1f%%", snap.ramPercentExact)
            tempStatView?.text = String.format("%.1f°C", snap.temperatureCelsius)
            pingStatView?.text = snap.pingMs?.let { "${it}ms" } ?: "--"
        }
    }

    private fun updateFocusButtonStyle(activeNeonColor: Int, accentColor: Int) {
        val active = boostEngine.isFocusModeActive()
        val fgColor = if (active) activeNeonColor else Color.WHITE
        focusButtonText?.apply {
            text = getString(R.string.focus_mode_title)
            setTextColor(fgColor)
        }
        focusButtonIcon?.setColorFilter(if (active) activeNeonColor else accentColor)
        focusStatusDot?.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(if (active) activeNeonColor else Color.argb(65, 255, 255, 255))
        }
        focusButtonContainer?.background = GradientDrawable().apply {
            setColor(if (active) Color.argb(42, 0, 229, 255) else Color.argb(28, 255, 255, 255))
            cornerRadius = dp(11).toFloat()
            setStroke(
                dp(1),
                if (active) activeNeonColor else Color.argb(75, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
            )
        }
    }

    private fun createMetricBox(
        label: String,
        valueColor: Int,
        includeMarginEnd: Boolean
    ): Pair<LinearLayout, TextView> {
        val topBar = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(24), dp(2)).apply {
                bottomMargin = dp(4)
            }
            background = GradientDrawable().apply {
                setColor(valueColor)
                cornerRadius = dp(1).toFloat()
            }
        }
        val valueTv = TextView(this).apply {
            text = "--"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = axgcTechTypeface
            maxLines = 1
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(1) }
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(6), dp(7), dp(6), dp(8))
            background = GradientDrawable().apply {
                setColor(Color.argb(28, 255, 255, 255))
                cornerRadius = dp(10).toFloat()
                setStroke(
                    dp(1),
                    Color.argb(58, Color.red(valueColor), Color.green(valueColor), Color.blue(valueColor))
                )
            }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = if (includeMarginEnd) dp(6) else 0
            }
            addView(topBar)
            addView(TextView(context).apply {
                text = label
                setTextColor(valueColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
                typeface = axgcTechTypeface
                letterSpacing = 0.05f
                maxLines = 1
                gravity = Gravity.CENTER
            })
            addView(valueTv)
        }
        return box to valueTv
    }

    private fun makeTacticalIconButton(
        text: String,
        accentColor: Int,
        onClick: () -> Unit
    ): TextView = TextView(this).apply {
        this.text = text
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        typeface = axgcDisplayTypeface
        gravity = Gravity.CENTER
        background = GradientDrawable().apply {
            setColor(Color.argb(45, 255, 255, 255))
            cornerRadius = dp(9).toFloat()
            setStroke(dp(1), Color.argb(120, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)))
        }
        layoutParams = LinearLayout.LayoutParams(dp(34), dp(32))
        setOnClickListener { onClick() }
    }

    private fun removeViews() {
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

private class TacticalEdgeBladeView(
    context: Context,
    private val accentColor: Int,
    private val isLeft: Boolean,
    private val widthPx: Int,
    private val heightPx: Int
) : View(context) {

    private val bodyPath = Path()
    private val corePath = Path()
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(228, 12, 15, 23)
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = context.resources.displayMetrics.density * 1.5f
        color = accentColor
    }
    private val glowBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = context.resources.displayMetrics.density * 2.8f
        color = Color.rgb(0, 229, 255)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(widthPx, heightPx)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val wf = w.toFloat()
        val hf = h.toFloat()
        val cut = wf * 0.72f
        bodyPath.reset()
        if (isLeft) {
            bodyPath.moveTo(0f, 0f)
            bodyPath.lineTo(wf, cut)
            bodyPath.lineTo(wf, hf - cut)
            bodyPath.lineTo(0f, hf)
            bodyPath.close()
        } else {
            bodyPath.moveTo(wf, 0f)
            bodyPath.lineTo(0f, cut)
            bodyPath.lineTo(0f, hf - cut)
            bodyPath.lineTo(wf, hf)
            bodyPath.close()
        }

        corePath.reset()
        val cx = wf * 0.5f
        corePath.moveTo(cx, hf * 0.24f)
        corePath.lineTo(cx, hf * 0.76f)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawPath(bodyPath, fillPaint)
        canvas.drawPath(bodyPath, borderPaint)
        canvas.drawPath(corePath, glowBarPaint)
    }
}

private class TacticalTopConsoleLayout(
    context: Context,
    private val accentColor: Int,
    private val secondaryColor: Int,
    private val cutPx: Float
) : LinearLayout(context) {

    private val hullPath = Path()
    private val bracketPath = Path()
    private val topGlowRect = RectF()
    private val density = context.resources.displayMetrics.density

    private val hullFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val topGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val hullStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * density
        color = Color.argb(135, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
    }
    private val wingHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.4f * density
        strokeCap = Paint.Cap.ROUND
        color = secondaryColor
    }

    init {
        setWillNotDraw(false)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val wf = w.toFloat()
        val hf = h.toFloat()
        val topCut = cutPx * 0.45f
        val bottomCut = cutPx

        hullFillPaint.shader = LinearGradient(
            0f,
            0f,
            0f,
            hf,
            intArrayOf(
                Color.argb(248, 13, 16, 25),
                Color.argb(246, 18, 22, 34)
            ),
            null,
            Shader.TileMode.CLAMP
        )

        topGlowRect.set(0f, 0f, wf, hf * 0.42f)
        topGlowPaint.shader = LinearGradient(
            0f,
            0f,
            0f,
            hf * 0.42f,
            intArrayOf(
                Color.argb(42, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)),
                Color.TRANSPARENT
            ),
            null,
            Shader.TileMode.CLAMP
        )

        hullPath.reset()
        hullPath.moveTo(topCut, 0f)
        hullPath.lineTo(wf - topCut, 0f)
        hullPath.lineTo(wf, topCut)
        hullPath.lineTo(wf, hf - bottomCut)
        hullPath.lineTo(wf - bottomCut, hf)
        hullPath.lineTo(bottomCut, hf)
        hullPath.lineTo(0f, hf - bottomCut)
        hullPath.lineTo(0f, topCut)
        hullPath.close()

        val wingArm = 24f * density
        bracketPath.reset()
        bracketPath.moveTo(0f, hf - bottomCut - wingArm)
        bracketPath.lineTo(0f, hf - bottomCut)
        bracketPath.lineTo(bottomCut, hf)
        bracketPath.lineTo(bottomCut + wingArm, hf)

        bracketPath.moveTo(wf, hf - bottomCut - wingArm)
        bracketPath.lineTo(wf, hf - bottomCut)
        bracketPath.lineTo(wf - bottomCut, hf)
        bracketPath.lineTo(wf - bottomCut - wingArm, hf)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawPath(hullPath, hullFillPaint)
        canvas.save()
        canvas.clipPath(hullPath)
        canvas.drawRect(topGlowRect, topGlowPaint)
        canvas.restore()
        canvas.drawPath(hullPath, hullStrokePaint)
        canvas.drawPath(bracketPath, wingHighlightPaint)
        super.onDraw(canvas)
    }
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

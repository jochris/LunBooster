package com.example.system

import android.app.Activity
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
        const val ACTION_MEDIA_PROJECTION_RESULT = "com.example.ACTION_MEDIA_PROJECTION_RESULT"
        const val ACTION_MEDIA_PROJECTION_CANCELLED = "com.example.ACTION_MEDIA_PROJECTION_CANCELLED"
        const val ACTION_STOP_RECORDING = "com.example.ACTION_STOP_OVERLAY_RECORDING"

        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"

        private const val NOTIFICATION_ID = 4201

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _isRecording = MutableStateFlow(false)
        val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

        private val _recordingElapsedSeconds = MutableStateFlow(0)
        val recordingElapsedSeconds: StateFlow<Int> = _recordingElapsedSeconds.asStateFlow()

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

        fun stopActiveRecording(context: Context) {
            val intent = Intent(context, FloatingBoosterService::class.java).apply {
                action = ACTION_STOP_RECORDING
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
    private lateinit var captureEngine: OverlayMediaCaptureEngine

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
    private var recordButtonContainer: LinearLayout? = null
    private var recordButtonIcon: ImageView? = null
    private var recordButtonText: TextView? = null
    private var recordStatusDot: View? = null
    private var liveBadgeLabelView: TextView? = null
    private var liveBadgeDotView: View? = null
    private var liveBadgeContainerView: LinearLayout? = null
    private var shownFreeformHint = false
    private var mediaProjectionForegroundActive = false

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
        captureEngine = OverlayMediaCaptureEngine(applicationContext, serviceScope)
        thermalNotifier.ensureChannels()

        serviceScope.launch {
            captureEngine.isRecording.collect { rec ->
                _isRecording.value = rec
            }
        }
        serviceScope.launch {
            captureEngine.recordingElapsedSeconds.collect { secs ->
                _recordingElapsedSeconds.value = secs
            }
        }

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
        promoteForegroundNotification(includeMediaProjection = false)
        _isRunning.value = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                boostEngine.setManualOverlayEnabled(false)
                if (captureEngine.isRecording.value) {
                    captureEngine.stopRecording()
                }
                stopOverlayAndSelf()
                return START_NOT_STICKY
            }
            ACTION_RESTORE_NORMAL -> {
                if (captureEngine.isRecording.value) {
                    captureEngine.stopRecording()
                }
                val keepManualOverlay = boostEngine.isManualOverlayEnabled()
                boostEngine.restoreNormalMode(stopOverlay = !keepManualOverlay)
                Toast.makeText(
                    applicationContext,
                    getString(R.string.restore_normal_done),
                    Toast.LENGTH_SHORT
                ).show()
                if (keepManualOverlay && Settings.canDrawOverlays(this)) {
                    serviceScope.launch { showCollapsedHandle() }
                    return START_STICKY
                } else {
                    stopOverlayAndSelf()
                    return START_NOT_STICKY
                }
            }
            ACTION_STOP_RECORDING -> {
                handleStopRecordingAction()
                return START_STICKY
            }
            ACTION_MEDIA_PROJECTION_CANCELLED -> {
                if ((_isRunning.value || boostEngine.isManualOverlayEnabled()) && Settings.canDrawOverlays(this)) {
                    _isRunning.value = true
                    serviceScope.launch { showCollapsedHandle() }
                }
                return START_STICKY
            }
            ACTION_MEDIA_PROJECTION_RESULT -> {
                val mode = intent.getStringExtra(ScreenCapturePermissionActivity.EXTRA_CAPTURE_MODE)
                    ?: ScreenCapturePermissionActivity.MODE_SCREENSHOT
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val resultData = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }
                if (resultCode == Activity.RESULT_OK && resultData != null) {
                    handleMediaProjectionGranted(mode, resultCode, resultData)
                } else if ((_isRunning.value || boostEngine.isManualOverlayEnabled()) && Settings.canDrawOverlays(this)) {
                    _isRunning.value = true
                    serviceScope.launch { showCollapsedHandle() }
                }
                return START_STICKY
            }
            ACTION_REFRESH_STYLE -> {
                if (Settings.canDrawOverlays(this)) {
                    serviceScope.launch {
                        val wasExpanded = panelView != null && panelView?.isAttachedToWindow == true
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

        promoteForegroundNotification(includeMediaProjection = mediaProjectionForegroundActive)

        _isRunning.value = true
        registerThermalReceiver()

        serviceScope.launch {
            val handleAttached = handleView != null && handleView?.isAttachedToWindow == true
            val panelAttached = panelView != null && panelView?.isAttachedToWindow == true
            if (!handleAttached && !panelAttached) {
                showCollapsedHandle()
            } else {
                syncAuxiliaryOverlays(prefsRepository.getSnapshot())
            }
        }

        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        if (!_isRunning.value || !Settings.canDrawOverlays(this)) return
        serviceScope.launch {
            val wasExpanded = panelView != null && panelView?.isAttachedToWindow == true
            if (wasExpanded) {
                showExpandedPanel(animateDrop = false)
            } else {
                showCollapsedHandle()
            }
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        val shouldStayAlive = _isRunning.value ||
            boostEngine.isManualOverlayEnabled() ||
            boostEngine.getActiveGamingSession()?.overlayStarted == true
        if (shouldStayAlive && Settings.canDrawOverlays(this)) {
            start(applicationContext)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        _isRunning.value = false
        _isRecording.value = false
        _recordingElapsedSeconds.value = 0
        if (captureEngine.isRecording.value) {
            captureEngine.stopRecording()
        }
        unregisterThermalReceiver()
        panelRefreshJob?.cancel()
        removeAuxiliaryOverlays()
        removeViews()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun promoteForegroundNotification(includeMediaProjection: Boolean) {
        val notification = buildForegroundNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val hasAudioPerm = ContextCompat.checkSelfPermission(
                this,
                android.Manifest.permission.RECORD_AUDIO
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            val type = if (includeMediaProjection) {
                var mask = ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                if (hasAudioPerm) {
                    mask = mask or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                }
                mask
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            }
            runCatching {
                startForeground(NOTIFICATION_ID, notification, type)
                mediaProjectionForegroundActive = includeMediaProjection
            }.onFailure {
                runCatching {
                    val fallbackType = if (includeMediaProjection) {
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                    } else {
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                    }
                    startForeground(NOTIFICATION_ID, notification, fallbackType)
                    mediaProjectionForegroundActive = includeMediaProjection
                }.onFailure {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                    )
                    mediaProjectionForegroundActive = false
                }
            }
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun handleMediaProjectionGranted(mode: String, resultCode: Int, resultData: Intent) {
        promoteForegroundNotification(includeMediaProjection = true)
        when (mode) {
            ScreenCapturePermissionActivity.MODE_SCREENSHOT -> {
                serviceScope.launch {
                    val shouldKeepOverlay = _isRunning.value ||
                        boostEngine.isManualOverlayEnabled() ||
                        boostEngine.getActiveGamingSession()?.overlayStarted == true
                    removeViews()
                    delay(240)
                    val res = captureEngine.captureScreenshot(resultCode, resultData)
                    res.onSuccess { fileName ->
                        Toast.makeText(
                            applicationContext,
                            getString(R.string.overlay_screenshot_saved, fileName),
                            Toast.LENGTH_SHORT
                        ).show()
                    }.onFailure {
                        Toast.makeText(
                            applicationContext,
                            getString(R.string.overlay_capture_error),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    if (!captureEngine.isRecording.value) {
                        promoteForegroundNotification(includeMediaProjection = false)
                    }
                    if (shouldKeepOverlay && Settings.canDrawOverlays(this@FloatingBoosterService)) {
                        _isRunning.value = true
                        showCollapsedHandle()
                    } else if (!captureEngine.isRecording.value && !shouldKeepOverlay) {
                        stopOverlayAndSelf()
                    }
                }
            }
            ScreenCapturePermissionActivity.MODE_RECORD -> {
                serviceScope.launch {
                    val shouldKeepOverlay = _isRunning.value ||
                        boostEngine.isManualOverlayEnabled() ||
                        boostEngine.getActiveGamingSession()?.overlayStarted == true
                    val prefs = prefsRepository.getSnapshot()
                    if (shouldKeepOverlay && Settings.canDrawOverlays(this@FloatingBoosterService)) {
                        _isRunning.value = true
                        showCollapsedHandle()
                    }
                    val res = captureEngine.startRecording(
                        resultCode = resultCode,
                        resultData = resultData,
                        prefs = prefs,
                        onTick = { elapsed ->
                            updateRecordingUiState(elapsed)
                        },
                        onStoppedUnexpectedly = {
                            promoteForegroundNotification(includeMediaProjection = false)
                            updateRecordingUiState(0)
                            val keepNow = _isRunning.value ||
                                boostEngine.isManualOverlayEnabled() ||
                                boostEngine.getActiveGamingSession()?.overlayStarted == true
                            if (!keepNow) {
                                stopOverlayAndSelf()
                            }
                        }
                    )
                    res.onSuccess {
                        promoteForegroundNotification(includeMediaProjection = true)
                        Toast.makeText(
                            applicationContext,
                            getString(R.string.overlay_record_started),
                            Toast.LENGTH_SHORT
                        ).show()
                    }.onFailure {
                        promoteForegroundNotification(includeMediaProjection = false)
                        Toast.makeText(
                            applicationContext,
                            getString(R.string.overlay_capture_error),
                            Toast.LENGTH_SHORT
                        ).show()
                        if (!shouldKeepOverlay) {
                            stopOverlayAndSelf()
                        }
                    }
                }
            }
        }
    }

    private fun handleStopRecordingAction() {
        val savedName = captureEngine.stopRecording()
        promoteForegroundNotification(includeMediaProjection = false)
        updateRecordingUiState(0)
        if (savedName != null) {
            Toast.makeText(
                applicationContext,
                getString(R.string.overlay_record_saved, savedName),
                Toast.LENGTH_SHORT
            ).show()
        }
        val shouldKeepOverlay = _isRunning.value ||
            boostEngine.isManualOverlayEnabled() ||
            boostEngine.getActiveGamingSession()?.overlayStarted == true
        if (shouldKeepOverlay && Settings.canDrawOverlays(this)) {
            _isRunning.value = true
            if (handleView == null && panelView == null) {
                serviceScope.launch { showCollapsedHandle() }
            }
        } else if (!shouldKeepOverlay) {
            stopOverlayAndSelf()
        }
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

        val isRec = ::captureEngine.isInitialized && captureEngine.isRecording.value
        val bodyText = if (isRec) {
            getString(
                R.string.overlay_notif_recording_body,
                captureEngine.formatElapsed(captureEngine.recordingElapsedSeconds.value)
            )
        } else {
            getString(R.string.overlay_notif_body)
        }

        val builder = NotificationCompat.Builder(this, ThermalAlertNotifier.CHANNEL_OVERLAY_ID)
            .setSmallIcon(R.drawable.ic_lun_bolt)
            .setContentTitle(getString(R.string.overlay_notif_title))
            .setContentText(bodyText)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openAppIntent)

        if (isRec) {
            val stopRecIntent = PendingIntent.getService(
                this,
                3,
                Intent(this, FloatingBoosterService::class.java).apply { action = ACTION_STOP_RECORDING },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, getString(R.string.overlay_record_stop_action), stopRecIntent)
        } else {
            builder.addAction(0, getString(R.string.restore_normal_button), restoreIntent)
        }
        builder.addAction(0, getString(R.string.overlay_stop_action), stopIntent)
        return builder.build()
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

    private suspend fun showExpandedPanel(animateDrop: Boolean = true) {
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
                    context = this@FloatingBoosterService,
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
                    context = this@FloatingBoosterService,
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
                    context = this@FloatingBoosterService,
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
                        context = this@FloatingBoosterService,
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

            val activeMatchedProfile = withContext(Dispatchers.IO) {
                resolvedGameInfo?.first?.let { pkg ->
                    database.gameProfileDao().getByPackage(pkg)
                }
            }
            var potatoActive = activeMatchedProfile?.let {
                boostEngine.potatoGfxEngine.isPotatoModeProfile(it)
            } ?: false
            lateinit var potatoTileRef: LinearLayout
            potatoTileRef = createToolToggleTile(
                label = getString(R.string.potato_overlay_short),
                iconRes = R.drawable.ic_lun_graphics_magic,
                active = potatoActive,
                activeColor = amberNeon,
                accentColor = accentColor,
                marginStartDp = 6
            ) {
                serviceScope.launch {
                    val targetPkg = resolvedGameInfo?.first
                    val profile = withContext(Dispatchers.IO) {
                        if (!targetPkg.isNullOrBlank()) {
                            database.gameProfileDao().getByPackage(targetPkg)
                        } else {
                            database.gameProfileDao().getMostRecentProfile()
                        }
                    }
                    if (profile == null) {
                        Toast.makeText(
                            applicationContext,
                            getString(R.string.potato_no_game_toast),
                            Toast.LENGTH_SHORT
                        ).show()
                        return@launch
                    }

                    val targetBurik = !potatoActive
                    val updated = if (targetBurik) {
                        profile.copy(
                            genrePreset = com.example.data.model.GameGenrePreset.POTATO_BURIK.name,
                            graphicsPreset = com.example.data.model.GraphicsPreset.POTATO_BURIK.name,
                            resolutionScalePercent = 50
                        )
                    } else {
                        profile.copy(
                            genrePreset = com.example.data.model.GameGenrePreset.CUSTOM.name,
                            graphicsPreset = com.example.data.model.GraphicsPreset.SMOOTH.name,
                            resolutionScalePercent = 85
                        )
                    }
                    withContext(Dispatchers.IO) {
                        database.gameProfileDao().upsert(updated)
                    }
                    val report = boostEngine.potatoGfxEngine.applyPotatoGfxForGame(updated)
                    potatoActive = targetBurik
                    OverlayThemeHelper.applyToolToggleTileStyle(
                        context = this@FloatingBoosterService,
                        tile = potatoTileRef,
                        active = potatoActive,
                        activeColor = amberNeon,
                        accentColor = accentColor
                    )
                    Toast.makeText(
                        applicationContext,
                        if (potatoActive) {
                            getString(
                                R.string.potato_mode_enabled_toast,
                                updated.displayName,
                                report.scalePercent,
                                report.targetWidth,
                                report.targetHeight,
                                report.gpuLoadReductionPercent
                            )
                        } else {
                            getString(R.string.potato_mode_disabled_toast, updated.displayName)
                        },
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }

            toolsRow.addView(hudTileRef)
            toolsRow.addView(crosshairTileRef)
            toolsRow.addView(brightTileRef)
            toolsRow.addView(potatoTileRef)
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
                            context = this@FloatingBoosterService,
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
                        context = this@FloatingBoosterService,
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

    private fun updateRecordingUiState(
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
            strokeColor = if (isRec) crimsonRecord else Color.argb(120, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)),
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

    private fun createToolToggleTile(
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
                    setPadding(dp(11), dp(6), dp(11), dp(6))
                    background = TacticalChamferBoxDrawable(
                        context = this@FloatingBoosterService,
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
            strokeColor = if (active) activeNeonColor else Color.argb(95, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)),
            bracketColor = if (active) activeNeonColor else accentColor,
            cutDp = 8.5f,
            showBrackets = true,
            showLeftRail = true
        )
    }

    private fun createMetricBox(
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

    private fun makeTacticalIconButton(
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
        recordButtonContainer = null
        recordButtonIcon = null
        recordButtonText = null
        recordStatusDot = null
        liveBadgeLabelView = null
        liveBadgeDotView = null
        liveBadgeContainerView = null
    }

    private fun paletteColors(palette: ThemePalette): Pair<Int, Int> =
        OverlayThemeHelper.paletteColors(palette)

    private fun dp(value: Int): Int =
        OverlayThemeHelper.dp(this, value)
}

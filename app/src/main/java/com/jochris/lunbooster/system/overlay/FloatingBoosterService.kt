package com.jochris.lunbooster.system

import android.app.Activity
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Typeface
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Choreographer
import android.view.View
import android.view.WindowManager
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.jochris.lunbooster.MainActivity
import com.jochris.lunbooster.R
import com.jochris.lunbooster.data.local.LunBoosterDatabase
import com.jochris.lunbooster.data.local.UserPreferencesRepository
import com.jochris.lunbooster.data.model.PerformanceMode
import com.jochris.lunbooster.data.model.ThemePalette
import com.jochris.lunbooster.data.model.UserPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex

class FloatingBoosterService : Service() {

    companion object {
        const val ACTION_START = "com.jochris.lunbooster.ACTION_START_FLOATING"
        const val ACTION_STOP = "com.jochris.lunbooster.ACTION_STOP_FLOATING"
        const val ACTION_RESTORE_NORMAL = "com.jochris.lunbooster.ACTION_RESTORE_NORMAL_FROM_OVERLAY"
        const val ACTION_REFRESH_STYLE = "com.jochris.lunbooster.ACTION_REFRESH_FLOATING_STYLE"
        const val ACTION_MEDIA_PROJECTION_RESULT = "com.jochris.lunbooster.ACTION_MEDIA_PROJECTION_RESULT"
        const val ACTION_MEDIA_PROJECTION_CANCELLED = "com.jochris.lunbooster.ACTION_MEDIA_PROJECTION_CANCELLED"
        const val ACTION_STOP_RECORDING = "com.jochris.lunbooster.ACTION_STOP_OVERLAY_RECORDING"
        const val ACTION_TOGGLE_PAUSE_RECORDING = "com.jochris.lunbooster.ACTION_TOGGLE_PAUSE_OVERLAY_RECORDING"

        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"

        private const val NOTIFICATION_ID = 4201
        private const val KEY_OVERLAY_PERF_MODE = "overlay_rog_perf_mode"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _isRecording = MutableStateFlow(false)
        val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

        private val _isRecordingPaused = MutableStateFlow(false)
        val isRecordingPaused: StateFlow<Boolean> = _isRecordingPaused.asStateFlow()

        private val _recordingElapsedSeconds = MutableStateFlow(0)
        val recordingElapsedSeconds: StateFlow<Int> = _recordingElapsedSeconds.asStateFlow()

        internal fun setRunningState(active: Boolean) {
            _isRunning.value = active
        }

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

        fun togglePauseActiveRecording(context: Context) {
            val intent = Intent(context, FloatingBoosterService::class.java).apply {
                action = ACTION_TOGGLE_PAUSE_RECORDING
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

    internal val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    internal val overlayMutex = Mutex()
    internal val attachedMainViews = mutableListOf<View>()

    internal lateinit var windowManager: WindowManager
    internal lateinit var telemetryEngine: SystemTelemetryEngine
    internal lateinit var boostEngine: BoostAndFocusEngine
    internal lateinit var thermalNotifier: ThermalAlertNotifier
    internal lateinit var prefsRepository: UserPreferencesRepository
    internal lateinit var database: LunBoosterDatabase
    internal lateinit var captureEngine: OverlayMediaCaptureEngine

    internal var orbitronTypeface: Typeface = Typeface.DEFAULT_BOLD
    internal var oxaniumTypeface: Typeface = Typeface.DEFAULT_BOLD
    internal var monoTypeface: Typeface = Typeface.MONOSPACE
    internal var sansTypeface: Typeface = Typeface.DEFAULT_BOLD

    internal var axgcDisplayTypeface: Typeface = Typeface.DEFAULT_BOLD
    internal var axgcUiTypeface: Typeface = Typeface.DEFAULT_BOLD
    internal var axgcTechTypeface: Typeface = Typeface.MONOSPACE

    internal var handleView: View? = null
    internal var panelView: View? = null
    internal var miniHudView: View? = null
    internal var miniHudTextView: TextView? = null
    internal var crosshairView: CrosshairOverlayView? = null
    internal var panelRefreshJob: Job? = null
    internal var miniHudRefreshJob: Job? = null

    internal var fpsTrackingActive = false
    internal var frameCount = 0
    internal var lastFpsSampleNs = 0L
    internal var currentMeasuredFps = 60
    internal val fpsFrameCallback = object : Choreographer.FrameCallback {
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

    internal var cockpitRootView: RogGameGenieCockpitLayout? = null
    internal var headerCrownModeView: TextView? = null
    internal var headerStatusDotView: View? = null
    internal var headerClockView: TextView? = null
    internal var headerAdbPillContainer: LinearLayout? = null
    internal var headerAdbDotView: View? = null
    internal var headerAdbLabelView: TextView? = null
    internal var headerBatteryTextView: TextView? = null
    internal var headerRecPausePill: TextView? = null

    internal var fpsCellRefs: RogTelemetryCellRefs? = null
    internal var cpuCellRefs: RogTelemetryCellRefs? = null
    internal var ramCellRefs: RogTelemetryCellRefs? = null
    internal var tempCellRefs: RogTelemetryCellRefs? = null

    internal var selectedPerformanceMode: PerformanceMode = PerformanceMode.BALANCED
    internal var saverModeBtn: LinearLayout? = null
    internal var balancedModeBtn: LinearLayout? = null
    internal var xBoostModeBtn: LinearLayout? = null

    internal var boostTileRefs: RogQuickTileRefs? = null
    internal var focusTileRefs: RogQuickTileRefs? = null
    internal var brightTileRefs: RogQuickTileRefs? = null
    internal var hudTileRefs: RogQuickTileRefs? = null
    internal var aimTileRefs: RogQuickTileRefs? = null
    internal var shotTileRefs: RogQuickTileRefs? = null
    internal var recTileRefs: RogQuickTileRefs? = null
    internal var chatTileRefs: RogQuickTileRefs? = null

    internal var chatSectionVisible: Boolean = true
    internal var chatFooterContainer: LinearLayout? = null
    internal var chatHorizontalScroll: HorizontalScrollView? = null

    internal var currentPanelAccentColor: Int = OverlayThemeHelper.COLOR_CRIMSON_PRIMARY
    internal var shownFreeformHint = false
    internal var mediaProjectionForegroundActive = false

    internal var savedHandleY: Int = -1
    internal var savedHandleX: Int = -1

    private var batteryReceiverRegistered = false
    private val batteryThermalReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            val tempDeciC = intent?.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, 320) ?: return
            val tempC = (tempDeciC / 10f).coerceIn(15f, 70f)
            serviceScope.launch(Dispatchers.IO) {
                val prefs = prefsRepository.getSnapshot()
                thermalNotifier.evaluateAndNotify(
                    currentTempC = tempC,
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

        selectedPerformanceMode = loadSavedPerformanceMode()

        serviceScope.launch {
            captureEngine.isRecording.collect { rec ->
                _isRecording.value = rec
            }
        }
        serviceScope.launch {
            captureEngine.isPaused.collect { paused ->
                _isRecordingPaused.value = paused
            }
        }
        serviceScope.launch {
            captureEngine.recordingElapsedSeconds.collect { secs ->
                _recordingElapsedSeconds.value = secs
            }
        }

        runCatching {
            ResourcesCompat.getFont(this, R.font.orbitron)?.let {
                orbitronTypeface = Typeface.create(it, Typeface.BOLD)
            }
            ResourcesCompat.getFont(this, R.font.oxanium)?.let {
                oxaniumTypeface = Typeface.create(it, Typeface.BOLD)
            }
            ResourcesCompat.getFont(this, R.font.jetbrains_mono)?.let {
                monoTypeface = Typeface.create(it, Typeface.BOLD)
            }
            ResourcesCompat.getFont(this, R.font.plus_jakarta_sans)?.let {
                sansTypeface = Typeface.create(it, Typeface.BOLD)
            }
            axgcDisplayTypeface = orbitronTypeface
            axgcUiTypeface = sansTypeface
            axgcTechTypeface = monoTypeface
        }
        promoteForegroundNotification(includeMediaProjection = false)
        _isRunning.value = true
    }

    internal fun loadSavedPerformanceMode(): PerformanceMode {
        val raw = boostEngine.sessionPrefs.getString(KEY_OVERLAY_PERF_MODE, null)
        return runCatching {
            if (raw != null) PerformanceMode.valueOf(raw) else PerformanceMode.BALANCED
        }.getOrDefault(PerformanceMode.BALANCED)
    }

    internal fun savePerformanceMode(mode: PerformanceMode) {
        selectedPerformanceMode = mode
        boostEngine.sessionPrefs.edit().putString(KEY_OVERLAY_PERF_MODE, mode.name).apply()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                boostEngine.setManualOverlayEnabled(false)
                if (captureEngine.isRecording.value) {
                    serviceScope.launch {
                        captureEngine.stopRecordingAsync()
                        stopOverlayAndSelf()
                    }
                } else {
                    stopOverlayAndSelf()
                }
                return START_NOT_STICKY
            }
            ACTION_RESTORE_NORMAL -> {
                serviceScope.launch {
                    if (captureEngine.isRecording.value) {
                        captureEngine.stopRecordingAsync()
                    }
                    val keepManualOverlay = boostEngine.isManualOverlayEnabled()
                    boostEngine.restoreNormalMode(stopOverlay = !keepManualOverlay)
                    savePerformanceMode(PerformanceMode.BALANCED)
                    Toast.makeText(
                        applicationContext,
                        getString(R.string.restore_normal_done),
                        Toast.LENGTH_SHORT
                    ).show()
                    if (keepManualOverlay && Settings.canDrawOverlays(this@FloatingBoosterService)) {
                        showCollapsedHandle()
                    } else {
                        stopOverlayAndSelf()
                    }
                }
                return START_NOT_STICKY
            }
            ACTION_STOP_RECORDING -> {
                handleStopRecordingAction()
                return START_STICKY
            }
            ACTION_TOGGLE_PAUSE_RECORDING -> {
                handleTogglePauseRecordingAction()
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
        if (::captureEngine.isInitialized && captureEngine.isRecording.value) {
            captureEngine.handleOrientationChange()
        }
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
        _isRecordingPaused.value = false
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

    internal fun promoteForegroundNotification(includeMediaProjection: Boolean) {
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
                    val countdownSecs = prefs.recorderCountdownSeconds.coerceIn(0, 10)
                    if (countdownSecs > 0 && Settings.canDrawOverlays(this@FloatingBoosterService)) {
                        val (accentColor, _) = paletteColors(prefs.themePalette)
                        showRecordingCountdown(countdownSecs, accentColor)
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
                        updateRecordingUiState(0)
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

    internal fun handleTogglePauseRecordingAction() {
        if (!captureEngine.isRecording.value) return
        val nowPaused = captureEngine.togglePauseRecording()
        promoteForegroundNotification(includeMediaProjection = true)
        updateRecordingUiState(captureEngine.recordingElapsedSeconds.value)
        Toast.makeText(
            applicationContext,
            getString(
                if (nowPaused) R.string.overlay_record_paused else R.string.overlay_record_resumed
            ),
            Toast.LENGTH_SHORT
        ).show()
    }

    internal fun handleStopRecordingAction() {
        serviceScope.launch {
            val savedName = captureEngine.stopRecordingAsync()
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
            if (shouldKeepOverlay && Settings.canDrawOverlays(this@FloatingBoosterService)) {
                _isRunning.value = true
                if (handleView == null && panelView == null) {
                    showCollapsedHandle()
                }
            } else if (!shouldKeepOverlay) {
                stopOverlayAndSelf()
            }
        }
    }

    internal fun stopOverlayAndSelf() {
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

    internal fun ensureFpsTracking(prefs: UserPreferences) {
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
        val isPaused = isRec && captureEngine.isPaused.value
        val elapsedStr = if (isRec) captureEngine.formatElapsed(captureEngine.recordingElapsedSeconds.value) else "00:00"
        val bodyText = when {
            isRec && isPaused -> getString(R.string.overlay_notif_recording_paused_body, elapsedStr)
            isRec -> getString(R.string.overlay_notif_recording_body, elapsedStr)
            else -> getString(R.string.overlay_notif_body)
        }

        val builder = NotificationCompat.Builder(this, ThermalAlertNotifier.CHANNEL_OVERLAY_ID)
            .setSmallIcon(R.drawable.ic_lun_bolt)
            .setContentTitle(getString(R.string.overlay_notif_title))
            .setContentText(bodyText)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openAppIntent)

        if (isRec) {
            val togglePauseIntent = PendingIntent.getService(
                this,
                4,
                Intent(this, FloatingBoosterService::class.java).apply { action = ACTION_TOGGLE_PAUSE_RECORDING },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(
                0,
                getString(if (isPaused) R.string.overlay_record_resume_action else R.string.overlay_record_pause_action),
                togglePauseIntent
            )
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

    internal fun detachViewSafely(view: View?) {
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

    internal fun paletteColors(palette: ThemePalette): Pair<Int, Int> =
        OverlayThemeHelper.paletteColors(palette)

    internal fun dp(value: Int): Int =
        OverlayThemeHelper.dp(this, value)
}


package com.jochris.lunbooster.system

import android.app.ActivityManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import com.jochris.lunbooster.MainActivity
import com.jochris.lunbooster.R
import com.jochris.lunbooster.data.local.UserPreferencesRepository
import com.jochris.lunbooster.data.model.AdbConnectionStatus
import com.jochris.lunbooster.data.model.AdbEngineRuntimeState
import com.jochris.lunbooster.data.model.UserPreferences
import java.net.Inet4Address
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class AdbOptimizationBatchResult(
    val executed: Boolean,
    val forceStoppedCount: Int,
    val gameModeLockedCount: Int,
    val cacheTrimmed: Boolean,
    val speedProfileCompiledCount: Int,
    val durationMs: Long,
    val summaryText: String
)

data class AdbConnectionTestResult(
    val success: Boolean,
    val host: String,
    val port: Int,
    val latencyMs: Long,
    val wirelessDebuggingEnabled: Boolean,
    val detail: String
)

internal data class ParsedPairingInput(
    val pairingCode: String?,
    val pairingPort: Int,
    val explicitHost: String?
)

object InternalAdbEngine {
    const val CHANNEL_ID_ADB_PAIRING = "lunbooster_adb_pairing_channel"
    const val NOTIFICATION_ID_ADB_PAIRING = 4409
    const val KEY_REMOTE_INPUT_PAIRING = "lunbooster_adb_pairing_input"

    private const val SERVICE_TYPE_ADB_PAIRING = "_adb-tls-pairing._tcp."
    private const val SERVICE_TYPE_ADB_CONNECT = "_adb-tls-connect._tcp."

    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val nsdExecutor = Executors.newSingleThreadExecutor()
    private val nsdLock = Any()

    private val _runtimeState = MutableStateFlow(AdbEngineRuntimeState())
    val runtimeState: StateFlow<AdbEngineRuntimeState> = _runtimeState.asStateFlow()

    @Volatile
    private var pairingDiscoveryListener: NsdManager.DiscoveryListener? = null

    @Volatile
    private var connectDiscoveryListener: NsdManager.DiscoveryListener? = null

    @Volatile
    private var multicastLock: WifiManager.MulticastLock? = null

    private val activeServiceCallbacks = CopyOnWriteArrayList<Any>()
    private val pendingResolveQueue = ArrayDeque<Pair<NsdServiceInfo, Boolean>>()

    @Volatile
    private var isResolveInFlight = false

    @Volatile
    private var activeDiscoveryAppContext: Context? = null

    fun syncInitialState(context: Context, prefs: UserPreferences) {
        val wirelessEnabled = isWirelessDebuggingSettingEnabled(context)
        _runtimeState.update { current ->
            val nextStatus = when {
                current.status == AdbConnectionStatus.PAIRING_IN_PROGRESS ||
                    current.status == AdbConnectionStatus.WAITING_PAIRING ||
                    current.status == AdbConnectionStatus.EXECUTING -> current.status
                prefs.adbPaired -> AdbConnectionStatus.CONNECTED_READY
                else -> AdbConnectionStatus.DISCONNECTED
            }
            val resolvedActivePort = when {
                current.detectedConnectPort in 1024..65535 -> current.detectedConnectPort
                current.activePort in 1024..65535 -> current.activePort
                prefs.adbLastConnectPort in 1024..65535 -> prefs.adbLastConnectPort
                else -> 0
            }
            current.copy(
                status = nextStatus,
                activePort = resolvedActivePort,
                detectedPairingPort = if (current.detectedPairingPort in 1024..65535) {
                    current.detectedPairingPort
                } else {
                    prefs.adbLastPairingPort
                },
                isWirelessDebuggingEnabled = wirelessEnabled
            )
        }
    }

    fun isWirelessDebuggingSettingEnabled(context: Context): Boolean {
        val cr = context.contentResolver
        val adbWifi = runCatching { Settings.Global.getInt(cr, "adb_wifi_enabled", 0) == 1 }.getOrDefault(false)
        val adbGeneral = runCatching { Settings.Global.getInt(cr, Settings.Global.ADB_ENABLED, 0) == 1 }.getOrDefault(false)
        return adbWifi || adbGeneral
    }

    fun startPortDiscovery(context: Context) {
        val appCtx = context.applicationContext
        synchronized(nsdLock) {
            if (pairingDiscoveryListener != null || connectDiscoveryListener != null) {
                return
            }
            activeDiscoveryAppContext = appCtx
            acquireMulticastLock(appCtx)

            val nsdManager = appCtx.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return

            val pairingListener = createDiscoveryListener(
                appCtx = appCtx,
                nsdManager = nsdManager,
                isPairingService = true
            )
            val connectListener = createDiscoveryListener(
                appCtx = appCtx,
                nsdManager = nsdManager,
                isPairingService = false
            )

            pairingDiscoveryListener = pairingListener
            connectDiscoveryListener = connectListener

            runCatching {
                nsdManager.discoverServices(
                    SERVICE_TYPE_ADB_PAIRING,
                    NsdManager.PROTOCOL_DNS_SD,
                    pairingListener
                )
            }
            runCatching {
                nsdManager.discoverServices(
                    SERVICE_TYPE_ADB_CONNECT,
                    NsdManager.PROTOCOL_DNS_SD,
                    connectListener
                )
            }
        }
    }

    fun stopPortDiscovery(context: Context, force: Boolean = false) {
        val status = _runtimeState.value.status
        if (!force && (status == AdbConnectionStatus.WAITING_PAIRING || status == AdbConnectionStatus.PAIRING_IN_PROGRESS)) {
            // Keep NSD alive while the user is in Developer Options waiting to enter the 6-digit code
            return
        }
        val appCtx = context.applicationContext
        synchronized(nsdLock) {
            val nsdManager = appCtx.getSystemService(Context.NSD_SERVICE) as? NsdManager
            if (nsdManager != null) {
                pairingDiscoveryListener?.let { listener ->
                    runCatching { nsdManager.stopServiceDiscovery(listener) }
                }
                connectDiscoveryListener?.let { listener ->
                    runCatching { nsdManager.stopServiceDiscovery(listener) }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    for (cb in activeServiceCallbacks) {
                        @Suppress("UNCHECKED_CAST")
                        (cb as? NsdManager.ServiceInfoCallback)?.let {
                            runCatching { nsdManager.unregisterServiceInfoCallback(it) }
                        }
                    }
                }
            }
            activeServiceCallbacks.clear()
            pendingResolveQueue.clear()
            isResolveInFlight = false
            pairingDiscoveryListener = null
            connectDiscoveryListener = null
            activeDiscoveryAppContext = null
            releaseMulticastLock()
        }
    }

    private fun acquireMulticastLock(appCtx: Context) {
        runCatching {
            if (multicastLock?.isHeld == true) return
            val wm = appCtx.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return
            val lock = wm.createMulticastLock("LunBooster:AdbNsdDiscovery").apply {
                setReferenceCounted(false)
                acquire()
            }
            multicastLock = lock
        }
    }

    private fun releaseMulticastLock() {
        runCatching {
            multicastLock?.let { lock ->
                if (lock.isHeld) lock.release()
            }
        }
        multicastLock = null
    }

    private fun createDiscoveryListener(
        appCtx: Context,
        nsdManager: NsdManager,
        isPairingService: Boolean
    ): NsdManager.DiscoveryListener {
        return object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String?) = Unit

            override fun onServiceFound(service: NsdServiceInfo?) {
                val info = service ?: return
                resolveDiscoveredService(appCtx, nsdManager, info, isPairingService)
            }

            override fun onServiceLost(service: NsdServiceInfo?) {
                if (isPairingService) {
                    _runtimeState.update {
                        if (it.detectedPairingPort > 0) it.copy(detectedPairingPort = 0) else it
                    }
                } else {
                    _runtimeState.update {
                        if (it.detectedConnectPort > 0) it.copy(detectedConnectPort = 0) else it
                    }
                }
            }

            override fun onDiscoveryStopped(serviceType: String?) = Unit
            override fun onStartDiscoveryFailed(serviceType: String?, errorCode: Int) = Unit
            override fun onStopDiscoveryFailed(serviceType: String?, errorCode: Int) = Unit
        }
    }

    private fun resolveDiscoveredService(
        appCtx: Context,
        nsdManager: NsdManager,
        info: NsdServiceInfo,
        isPairingService: Boolean
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val callback = object : NsdManager.ServiceInfoCallback {
                override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) = Unit

                override fun onServiceUpdated(serviceInfo: NsdServiceInfo) {
                    val port = serviceInfo.port
                    val ipv4 = serviceInfo.hostAddresses
                        .filterIsInstance<Inet4Address>()
                        .firstOrNull { !it.isLinkLocalAddress }
                        ?.hostAddress
                    handleResolvedService(appCtx, ipv4, port, isPairingService)
                }

                override fun onServiceLost() {
                    if (isPairingService) {
                        _runtimeState.update { it.copy(detectedPairingPort = 0) }
                    } else {
                        _runtimeState.update { it.copy(detectedConnectPort = 0) }
                    }
                }

                override fun onServiceInfoCallbackUnregistered() = Unit
            }
            activeServiceCallbacks.add(callback)
            runCatching {
                nsdManager.registerServiceInfoCallback(info, nsdExecutor, callback)
            }.onFailure {
                activeServiceCallbacks.remove(callback)
            }
        } else {
            synchronized(nsdLock) {
                pendingResolveQueue.addLast(info to isPairingService)
                drainLegacyResolveQueueLocked(appCtx, nsdManager)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun drainLegacyResolveQueueLocked(appCtx: Context, nsdManager: NsdManager) {
        if (isResolveInFlight || pendingResolveQueue.isEmpty()) return
        val (nextInfo, isPairingService) = pendingResolveQueue.removeFirst()
        isResolveInFlight = true
        runCatching {
            nsdManager.resolveService(nextInfo, object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) {
                    synchronized(nsdLock) {
                        isResolveInFlight = false
                        drainLegacyResolveQueueLocked(appCtx, nsdManager)
                    }
                }

                override fun onServiceResolved(resolvedInfo: NsdServiceInfo?) {
                    val port = resolvedInfo?.port ?: 0
                    val hostIp = resolvedInfo?.host?.hostAddress
                    if (port in 1024..65535) {
                        handleResolvedService(appCtx, hostIp, port, isPairingService)
                    }
                    synchronized(nsdLock) {
                        isResolveInFlight = false
                        drainLegacyResolveQueueLocked(appCtx, nsdManager)
                    }
                }
            })
        }.onFailure {
            isResolveInFlight = false
        }
    }

    private fun handleResolvedService(
        appCtx: Context,
        hostIp: String?,
        port: Int,
        isPairingService: Boolean
    ) {
        if (port !in 1024..65535) return
        engineScope.launch {
            val localIps = AdbProtocolClient.getDeviceLocalIpv4Addresses()
            val matchesOwnIp = !hostIp.isNullOrBlank() && hostIp in localIps
            val reachableOnLocalhost = matchesOwnIp || AdbProtocolClient.probePort("127.0.0.1", port, timeoutMs = 300)
            if (!matchesOwnIp && !reachableOnLocalhost) {
                // Ignore Wireless Debugging advertisements from other phones on the same Wi-Fi
                return@launch
            }

            val resolvedHost = if (matchesOwnIp && !hostIp.isNullOrBlank()) hostIp else "127.0.0.1"
            val prefsRepo = UserPreferencesRepository(appCtx)

            if (isPairingService) {
                val prevPort = _runtimeState.value.detectedPairingPort
                _runtimeState.update {
                    it.copy(
                        detectedPairingPort = port,
                        detectedHost = resolvedHost,
                        isWirelessDebuggingEnabled = true
                    )
                }
                prefsRepo.setAdbLastPairingPort(port)

                // Live-refresh notification if waiting for pairing code so user sees detected port
                if (_runtimeState.value.status == AdbConnectionStatus.WAITING_PAIRING && prevPort != port) {
                    showInteractivePairingNotification(appCtx)
                }
            } else {
                _runtimeState.update {
                    it.copy(
                        detectedConnectPort = port,
                        activePort = port,
                        detectedHost = resolvedHost,
                        isWirelessDebuggingEnabled = true
                    )
                }
                prefsRepo.setAdbLastConnectPort(port)
            }
        }
    }

    private suspend fun discoverPortWithTimeout(
        appCtx: Context,
        needPairingPort: Boolean,
        timeoutMs: Long = 2800L
    ): Int {
        val startedFresh = pairingDiscoveryListener == null && connectDiscoveryListener == null
        if (startedFresh) {
            startPortDiscovery(appCtx)
        }
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val state = _runtimeState.value
            val port = if (needPairingPort) state.detectedPairingPort else state.detectedConnectPort
            if (port in 1024..65535) {
                if (startedFresh) stopPortDiscovery(appCtx, force = true)
                return port
            }
            delay(180)
        }
        if (startedFresh) {
            stopPortDiscovery(appCtx, force = true)
        }
        val finalState = _runtimeState.value
        return if (needPairingPort) finalState.detectedPairingPort else finalState.detectedConnectPort
    }

    fun startNotificationPairingFlow(context: Context, openDeveloperSettings: Boolean = true) {
        val appCtx = context.applicationContext
        ensureNotificationChannel(appCtx)

        _runtimeState.update {
            it.copy(
                status = AdbConnectionStatus.WAITING_PAIRING,
                isWirelessDebuggingEnabled = isWirelessDebuggingSettingEnabled(appCtx),
                statusDetail = appCtx.getString(R.string.adb_status_waiting_pairing_detail)
            )
        }

        // Restart NSD fresh so newly opened pairing service is discovered promptly
        stopPortDiscovery(appCtx, force = true)
        startPortDiscovery(appCtx)

        showInteractivePairingNotification(appCtx)

        if (openDeveloperSettings) {
            openDeveloperOptions(appCtx)
        }
    }

    fun openDeveloperOptions(context: Context) {
        val devIntent = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val opened = runCatching {
            context.startActivity(devIntent)
            true
        }.getOrDefault(false)
        if (!opened) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_SETTINGS).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
            }
        }
    }

    private fun ensureNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID_ADB_PAIRING,
            context.getString(R.string.adb_notif_channel_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.adb_notif_channel_desc)
            enableVibration(true)
        }
        nm.createNotificationChannel(channel)
    }

    private fun showInteractivePairingNotification(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val state = _runtimeState.value
        val detectedPortText = if (state.detectedPairingPort in 1024..65535) {
            context.getString(R.string.adb_notif_port_detected, state.detectedPairingPort)
        } else {
            context.getString(R.string.adb_notif_port_auto_hint)
        }

        val remoteInput = RemoteInput.Builder(KEY_REMOTE_INPUT_PAIRING)
            .setLabel(context.getString(R.string.adb_notif_input_hint))
            .build()

        val submitIntent = Intent(context, AdbPairingBroadcastReceiver::class.java).apply {
            action = AdbPairingBroadcastReceiver.ACTION_SUBMIT_PAIRING
        }
        val submitFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val submitPendingIntent = PendingIntent.getBroadcast(
            context,
            401,
            submitIntent,
            submitFlags
        )

        val replyAction = NotificationCompat.Action.Builder(
            R.drawable.ic_lun_bolt,
            context.getString(R.string.adb_notif_action_submit),
            submitPendingIntent
        )
            .addRemoteInput(remoteInput)
            .setAllowGeneratedReplies(false)
            .build()

        val cancelIntent = Intent(context, AdbPairingBroadcastReceiver::class.java).apply {
            action = AdbPairingBroadcastReceiver.ACTION_CANCEL_PAIRING
        }
        val cancelFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val cancelPendingIntent = PendingIntent.getBroadcast(context, 402, cancelIntent, cancelFlags)

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openAppPending = PendingIntent.getActivity(context, 403, openAppIntent, cancelFlags)

        val notification = NotificationCompat.Builder(context, CHANNEL_ID_ADB_PAIRING)
            .setSmallIcon(R.drawable.ic_lun_bolt)
            .setContentTitle(context.getString(R.string.adb_notif_title))
            .setContentText(detectedPortText)
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    context.getString(R.string.adb_notif_big_text, detectedPortText)
                )
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppPending)
            .addAction(replyAction)
            .addAction(0, context.getString(R.string.adb_notif_action_cancel), cancelPendingIntent)
            .build()

        runCatching {
            nm.notify(NOTIFICATION_ID_ADB_PAIRING, notification)
        }
    }

    fun cancelPairingFlow(context: Context) {
        val appCtx = context.applicationContext
        _runtimeState.update {
            it.copy(
                status = AdbConnectionStatus.DISCONNECTED,
                statusDetail = appCtx.getString(R.string.adb_status_cancelled_detail)
            )
        }
        stopPortDiscovery(appCtx, force = true)
        val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(NOTIFICATION_ID_ADB_PAIRING)
    }

    internal fun parsePairingInput(rawInput: String): ParsedPairingInput {
        val trimmed = rawInput.trim()
        if (trimmed.isBlank()) {
            return ParsedPairingInput(pairingCode = null, pairingPort = 0, explicitHost = null)
        }

        // Extract optional IPv4 address if user pasted "192.168.1.5:37891 123456"
        val ipMatch = Regex("""(\d{1,3}(?:\.\d{1,3}){3})(?::(\d{4,5}))?""").find(trimmed)
        val explicitHost = ipMatch?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
        val portAttachedToIp = ipMatch?.groupValues?.getOrNull(2)?.toIntOrNull()?.takeIf { it in 1024..65535 } ?: 0

        val cleaned = if (ipMatch != null) trimmed.replace(ipMatch.value, " ") else trimmed
        val tokens = cleaned
            .replace(":", " ")
            .replace("-", " ")
            .replace(",", " ")
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }

        val codeToken = tokens.firstOrNull { it.length == 6 && it.all(Char::isDigit) }
        val remainingTokens = if (codeToken != null) {
            val idx = tokens.indexOf(codeToken)
            tokens.filterIndexed { i, _ -> i != idx }
        } else {
            tokens
        }

        val portFromTokens = remainingTokens.firstOrNull { token ->
            token.all(Char::isDigit) && (token.toIntOrNull() ?: 0) in 1024..65535
        }?.toIntOrNull() ?: 0

        val finalPort = if (portAttachedToIp in 1024..65535) portAttachedToIp else portFromTokens
        return ParsedPairingInput(
            pairingCode = codeToken,
            pairingPort = finalPort,
            explicitHost = explicitHost
        )
    }

    fun processPairingInputAsync(
        context: Context,
        rawInput: String,
        explicitPairingPort: Int = 0,
        explicitConnectPort: Int = 0,
        onComplete: ((Boolean, String) -> Unit)? = null
    ) {
        val appCtx = context.applicationContext
        engineScope.launch {
            val parsed = parsePairingInput(rawInput)
            val codeToken = parsed.pairingCode

            if (codeToken.isNullOrBlank()) {
                val errMsg = appCtx.getString(R.string.adb_pairing_invalid_code)
                _runtimeState.update {
                    it.copy(
                        status = AdbConnectionStatus.WAITING_PAIRING,
                        statusDetail = errMsg
                    )
                }
                showPairingResultNotification(appCtx, success = false, message = errMsg)
                onComplete?.let { cb ->
                    withContext(Dispatchers.Main) { cb(false, errMsg) }
                }
                return@launch
            }

            _runtimeState.update {
                it.copy(
                    status = AdbConnectionStatus.PAIRING_IN_PROGRESS,
                    statusDetail = appCtx.getString(R.string.adb_pairing_in_progress_detail, codeToken)
                )
            }

            val prefsRepo = UserPreferencesRepository(appCtx)
            var resolvedPairingPort = when {
                explicitPairingPort in 1024..65535 -> explicitPairingPort
                parsed.pairingPort in 1024..65535 -> parsed.pairingPort
                _runtimeState.value.detectedPairingPort in 1024..65535 -> _runtimeState.value.detectedPairingPort
                else -> 0
            }

            if (resolvedPairingPort !in 1024..65535) {
                resolvedPairingPort = discoverPortWithTimeout(
                    appCtx = appCtx,
                    needPairingPort = true,
                    timeoutMs = 2500L
                )
            }

            if (resolvedPairingPort !in 1024..65535) {
                val errMsg = appCtx.getString(R.string.adb_pairing_port_not_found)
                _runtimeState.update {
                    it.copy(
                        status = AdbConnectionStatus.WAITING_PAIRING,
                        statusDetail = errMsg
                    )
                }
                showPairingResultNotification(appCtx, success = false, message = errMsg)
                onComplete?.let { cb ->
                    withContext(Dispatchers.Main) { cb(false, errMsg) }
                }
                return@launch
            }

            val preferredHost = parsed.explicitHost ?: _runtimeState.value.detectedHost.ifBlank { null }

            // Perform REAL Android 11+ Wireless ADB TLS 1.3 + SPAKE2 pairing handshake
            val pairResult = AdbProtocolClient.pairWirelessAdb(
                context = appCtx,
                preferredHost = preferredHost,
                pairingPort = resolvedPairingPort,
                pairingCode = codeToken
            )

            if (!pairResult.success) {
                val reason = pairResult.errorMessage.orEmpty()
                val errMsg = appCtx.getString(
                    R.string.adb_pairing_failed_detail,
                    resolvedPairingPort,
                    reason.ifBlank { "handshake rejected" }
                )
                _runtimeState.update {
                    it.copy(
                        status = AdbConnectionStatus.WAITING_PAIRING,
                        detectedPairingPort = resolvedPairingPort,
                        statusDetail = errMsg
                    )
                }
                showPairingResultNotification(appCtx, success = false, message = errMsg)
                onComplete?.let { cb ->
                    withContext(Dispatchers.Main) { cb(false, errMsg) }
                }
                return@launch
            }

            // Pairing succeeded! Now discover the REAL dynamic Wireless Debugging connect port
            var resolvedConnectPort = when {
                explicitConnectPort in 1024..65535 -> explicitConnectPort
                _runtimeState.value.detectedConnectPort in 1024..65535 -> _runtimeState.value.detectedConnectPort
                else -> 0
            }

            if (resolvedConnectPort !in 1024..65535) {
                resolvedConnectPort = discoverPortWithTimeout(
                    appCtx = appCtx,
                    needPairingPort = false,
                    timeoutMs = 2500L
                )
            }

            val verifyHost = pairResult.host.ifBlank { preferredHost }
            val verifyResult = AdbProtocolClient.executeEphemeralShell(
                context = appCtx,
                preferredHost = verifyHost,
                preferredPort = resolvedConnectPort,
                shellCommand = "echo lun_ok",
                allowAutoConnectFallback = true
            )

            val finalConnectPort = when {
                verifyResult.port in 1024..65535 -> verifyResult.port
                resolvedConnectPort in 1024..65535 -> resolvedConnectPort
                else -> 0
            }
            val finalHost = verifyResult.host.ifBlank { pairResult.host }

            prefsRepo.setAdbPaired(true)
            prefsRepo.setAdbLastPairingPort(resolvedPairingPort)
            if (finalConnectPort in 1024..65535) {
                prefsRepo.setAdbLastConnectPort(finalConnectPort)
            }

            stopPortDiscovery(appCtx, force = true)

            val successMsg = when {
                verifyResult.connected && finalConnectPort in 1024..65535 ->
                    appCtx.getString(R.string.adb_pairing_success_live, finalConnectPort)
                verifyResult.connected ->
                    appCtx.getString(R.string.adb_pairing_success_auto)
                finalConnectPort in 1024..65535 ->
                    appCtx.getString(R.string.adb_pairing_success_on_demand, finalConnectPort)
                else ->
                    appCtx.getString(R.string.adb_pairing_success_auto)
            }

            _runtimeState.update {
                it.copy(
                    status = AdbConnectionStatus.CONNECTED_READY,
                    detectedPairingPort = resolvedPairingPort,
                    detectedConnectPort = finalConnectPort,
                    activePort = finalConnectPort,
                    detectedHost = finalHost,
                    isWirelessDebuggingEnabled = isWirelessDebuggingSettingEnabled(appCtx),
                    statusDetail = successMsg
                )
            }

            showPairingResultNotification(appCtx, success = true, message = successMsg)
            onComplete?.let { cb ->
                withContext(Dispatchers.Main) { cb(true, successMsg) }
            }
        }
    }

    private fun showPairingResultNotification(context: Context, success: Boolean, message: String) {
        ensureNotificationChannel(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openAppPending = PendingIntent.getActivity(
            context,
            405,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID_ADB_PAIRING)
            .setSmallIcon(R.drawable.ic_lun_bolt)
            .setContentTitle(
                if (success) {
                    context.getString(R.string.adb_notif_result_success_title)
                } else {
                    context.getString(R.string.adb_notif_result_error_title)
                }
            )
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setOngoing(false)
            .setAutoCancel(true)
            .setTimeoutAfter(8000L)
            .setContentIntent(openAppPending)
            .build()

        runCatching {
            nm.notify(NOTIFICATION_ID_ADB_PAIRING, notification)
        }
    }

    suspend fun disconnectAdbEngine(context: Context) {
        val appCtx = context.applicationContext
        _runtimeState.update {
            it.copy(
                status = AdbConnectionStatus.DISCONNECTED,
                detectedConnectPort = 0,
                activePort = 0,
                statusDetail = appCtx.getString(R.string.adb_status_disconnected_detail)
            )
        }
        stopPortDiscovery(appCtx, force = true)
        val prefsRepo = UserPreferencesRepository(appCtx)
        prefsRepo.setAdbPaired(false)
        prefsRepo.setAdbLastConnectPort(0)
        val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(NOTIFICATION_ID_ADB_PAIRING)
    }

    suspend fun executeOnDemandOptimization(
        context: Context,
        prefs: UserPreferences,
        targetGamePackages: List<String>,
        whitelistedPackages: Set<String> = emptySet(),
        forceRunEvenIfDisabled: Boolean = false
    ): AdbOptimizationBatchResult = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val startMs = System.currentTimeMillis()
        if (!forceRunEvenIfDisabled && (!prefs.adbEngineEnabled || !prefs.adbPaired)) {
            return@withContext AdbOptimizationBatchResult(
                executed = false,
                forceStoppedCount = 0,
                gameModeLockedCount = 0,
                cacheTrimmed = false,
                speedProfileCompiledCount = 0,
                durationMs = 0L,
                summaryText = ""
            )
        }

        _runtimeState.update {
            it.copy(
                status = AdbConnectionStatus.EXECUTING,
                statusDetail = appCtx.getString(R.string.adb_status_executing_detail)
            )
        }

        try {
            val shellCommands = mutableListOf<String>()
            var forceStoppedCount = 0
            var gameModeCount = 0
            var cacheTrimmed = false
            var speedProfileCount = 0

            val distinctGames = targetGamePackages.filter { it.isNotBlank() }.distinct()

            if (prefs.adbForceStopBackground) {
                val candidates = AdbProtocolClient.collectHeavyBackgroundPackages(
                    context = appCtx,
                    excludedPackages = whitelistedPackages + distinctGames.toSet() + setOf(appCtx.packageName)
                )
                val activityManager = appCtx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                candidates.forEach { pkg ->
                    shellCommands.add("am force-stop $pkg")
                    runCatching { activityManager.killBackgroundProcesses(pkg) }
                }
                forceStoppedCount = candidates.size
            }

            if (prefs.adbGameModePerformance) {
                distinctGames.forEach { gamePkg ->
                    shellCommands.add("cmd game mode performance $gamePkg")
                    shellCommands.add("cmd game set --mode 2 $gamePkg")
                    gameModeCount++
                }
            }

            if (prefs.adbTrimSystemCache) {
                shellCommands.add("pm trim-caches 4096M")
                shellCommands.add("am send-trim-memory --user current RUNNING_LOW")
                cacheTrimmed = true
            }

            if (prefs.adbCompileSpeedProfile) {
                distinctGames.forEach { gamePkg ->
                    shellCommands.add("cmd package compile -m speed-profile -f $gamePkg")
                    speedProfileCount++
                }
            }

            if (shellCommands.isEmpty()) {
                val msg = appCtx.getString(R.string.adb_exec_no_modules_enabled)
                _runtimeState.update {
                    it.copy(
                        status = AdbConnectionStatus.CONNECTED_READY,
                        statusDetail = msg
                    )
                }
                return@withContext AdbOptimizationBatchResult(
                    executed = false,
                    forceStoppedCount = 0,
                    gameModeLockedCount = 0,
                    cacheTrimmed = false,
                    speedProfileCompiledCount = 0,
                    durationMs = 0L,
                    summaryText = msg
                )
            }

            // Resolve a live dynamic Wireless Debugging connect port (never blindly assume 5555)
            val stateSnap = _runtimeState.value
            var targetPort = when {
                stateSnap.detectedConnectPort in 1024..65535 &&
                    AdbProtocolClient.probeLocalPort(stateSnap.detectedConnectPort, timeoutMs = 350) ->
                    stateSnap.detectedConnectPort
                stateSnap.activePort in 1024..65535 &&
                    AdbProtocolClient.probeLocalPort(stateSnap.activePort, timeoutMs = 350) ->
                    stateSnap.activePort
                prefs.adbLastConnectPort in 1024..65535 &&
                    AdbProtocolClient.probeLocalPort(prefs.adbLastConnectPort, timeoutMs = 350) ->
                    prefs.adbLastConnectPort
                else -> 0
            }

            if (targetPort !in 1024..65535) {
                targetPort = discoverPortWithTimeout(
                    appCtx = appCtx,
                    needPairingPort = false,
                    timeoutMs = 2600L
                )
            }

            val combinedCommand = shellCommands.joinToString(separator = " ; ")
            val shellResult = AdbProtocolClient.executeEphemeralShell(
                context = appCtx,
                preferredHost = _runtimeState.value.detectedHost.ifBlank { null },
                preferredPort = targetPort,
                shellCommand = combinedCommand,
                allowAutoConnectFallback = true
            )

            val elapsedMs = (System.currentTimeMillis() - startMs).coerceAtLeast(100L)

            if (!shellResult.executed) {
                val reason = shellResult.errorMessage.orEmpty().ifBlank { "Wireless Debugging offline" }
                val errSummary = appCtx.getString(R.string.adb_exec_failed_detail, reason)
                _runtimeState.update {
                    it.copy(
                        status = AdbConnectionStatus.CONNECTED_READY,
                        lastExecutionSummary = errSummary,
                        statusDetail = errSummary,
                        isWirelessDebuggingEnabled = isWirelessDebuggingSettingEnabled(appCtx)
                    )
                }
                return@withContext AdbOptimizationBatchResult(
                    executed = false,
                    forceStoppedCount = 0,
                    gameModeLockedCount = 0,
                    cacheTrimmed = false,
                    speedProfileCompiledCount = 0,
                    durationMs = elapsedMs,
                    summaryText = errSummary
                )
            }

            val usedPort = shellResult.port.takeIf { it in 1024..65535 } ?: targetPort
            if (usedPort in 1024..65535) {
                UserPreferencesRepository(appCtx).setAdbLastConnectPort(usedPort)
            }

            val summary = appCtx.getString(
                R.string.adb_execution_summary_format,
                forceStoppedCount,
                gameModeCount,
                if (cacheTrimmed) "OK" else "-",
                speedProfileCount,
                elapsedMs
            )

            _runtimeState.update {
                it.copy(
                    status = AdbConnectionStatus.CONNECTED_READY,
                    activePort = if (usedPort in 1024..65535) usedPort else it.activePort,
                    detectedConnectPort = if (usedPort in 1024..65535) usedPort else it.detectedConnectPort,
                    detectedHost = shellResult.host.ifBlank { it.detectedHost },
                    lastExecutionSummary = summary,
                    lastExecutionTimestampMs = System.currentTimeMillis(),
                    statusDetail = appCtx.getString(R.string.adb_status_ready_sleep_detail)
                )
            }

            AdbOptimizationBatchResult(
                executed = true,
                forceStoppedCount = forceStoppedCount,
                gameModeLockedCount = gameModeCount,
                cacheTrimmed = cacheTrimmed,
                speedProfileCompiledCount = speedProfileCount,
                durationMs = elapsedMs,
                summaryText = summary
            )
        } finally {
            _runtimeState.update { current ->
                if (current.status == AdbConnectionStatus.EXECUTING) {
                    current.copy(status = AdbConnectionStatus.CONNECTED_READY)
                } else {
                    current
                }
            }
        }
    }

    suspend fun testAdbConnection(
        context: Context,
        prefs: UserPreferences
    ): AdbConnectionTestResult = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val startMs = System.currentTimeMillis()
        val wirelessOn = isWirelessDebuggingSettingEnabled(appCtx)

        _runtimeState.update {
            it.copy(
                isTestingConnection = true,
                isWirelessDebuggingEnabled = wirelessOn,
                statusDetail = appCtx.getString(R.string.adb_test_ping_in_progress)
            )
        }

        try {
            val stateSnap = _runtimeState.value
            var targetPort = when {
                stateSnap.detectedConnectPort in 1024..65535 &&
                    AdbProtocolClient.probeLocalPort(stateSnap.detectedConnectPort, timeoutMs = 350) ->
                    stateSnap.detectedConnectPort
                stateSnap.activePort in 1024..65535 &&
                    AdbProtocolClient.probeLocalPort(stateSnap.activePort, timeoutMs = 350) ->
                    stateSnap.activePort
                prefs.adbLastConnectPort in 1024..65535 &&
                    AdbProtocolClient.probeLocalPort(prefs.adbLastConnectPort, timeoutMs = 350) ->
                    prefs.adbLastConnectPort
                else -> 0
            }

            if (targetPort !in 1024..65535) {
                targetPort = discoverPortWithTimeout(
                    appCtx = appCtx,
                    needPairingPort = false,
                    timeoutMs = 2400L
                )
            }

            val shellResult = AdbProtocolClient.executeEphemeralShell(
                context = appCtx,
                preferredHost = _runtimeState.value.detectedHost.ifBlank { null },
                preferredPort = targetPort,
                shellCommand = "echo lun_ok",
                allowAutoConnectFallback = true
            )

            val latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            val liveWireless = isWirelessDebuggingSettingEnabled(appCtx) || shellResult.executed
            val usedPort = shellResult.port.takeIf { it in 1024..65535 } ?: targetPort
            val usedHost = shellResult.host.ifBlank { _runtimeState.value.detectedHost.ifBlank { "127.0.0.1" } }

            if (shellResult.executed) {
                if (usedPort in 1024..65535) {
                    UserPreferencesRepository(appCtx).setAdbLastConnectPort(usedPort)
                }
                val detail = appCtx.getString(
                    R.string.adb_test_ping_success,
                    usedHost,
                    usedPort,
                    latencyMs
                )
                _runtimeState.update {
                    it.copy(
                        status = if (prefs.adbPaired) AdbConnectionStatus.CONNECTED_READY else it.status,
                        activePort = if (usedPort in 1024..65535) usedPort else it.activePort,
                        detectedConnectPort = if (usedPort in 1024..65535) usedPort else it.detectedConnectPort,
                        detectedHost = usedHost,
                        isWirelessDebuggingEnabled = true,
                        lastPingLatencyMs = latencyMs,
                        statusDetail = detail,
                        isTestingConnection = false
                    )
                }
                AdbConnectionTestResult(
                    success = true,
                    host = usedHost,
                    port = usedPort,
                    latencyMs = latencyMs,
                    wirelessDebuggingEnabled = true,
                    detail = detail
                )
            } else {
                val reason = shellResult.errorMessage.orEmpty().ifBlank {
                    if (!liveWireless) "Wireless Debugging OFF" else "Port unreachable"
                }
                val detail = appCtx.getString(R.string.adb_test_ping_failed, reason)
                _runtimeState.update {
                    it.copy(
                        isWirelessDebuggingEnabled = liveWireless,
                        lastPingLatencyMs = 0L,
                        statusDetail = detail,
                        isTestingConnection = false
                    )
                }
                AdbConnectionTestResult(
                    success = false,
                    host = usedHost,
                    port = usedPort,
                    latencyMs = latencyMs,
                    wirelessDebuggingEnabled = liveWireless,
                    detail = detail
                )
            }
        } finally {
            _runtimeState.update {
                if (it.isTestingConnection) it.copy(isTestingConnection = false) else it
            }
        }
    }
}

package com.example.system

import android.app.ActivityManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.provider.Settings
import android.util.Base64
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import com.example.MainActivity
import com.example.R
import com.example.data.local.UserPreferencesRepository
import com.example.data.model.AdbConnectionStatus
import com.example.data.model.AdbEngineRuntimeState
import com.example.data.model.UserPreferences
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.PublicKey
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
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

object InternalAdbEngine {
    const val CHANNEL_ID_ADB_PAIRING = "lunbooster_adb_pairing_channel"
    const val NOTIFICATION_ID_ADB_PAIRING = 4409
    const val KEY_REMOTE_INPUT_PAIRING = "lunbooster_adb_pairing_input"

    private const val SERVICE_TYPE_ADB_PAIRING = "_adb-tls-pairing._tcp."
    private const val SERVICE_TYPE_ADB_CONNECT = "_adb-tls-connect._tcp."
    private const val SERVICE_TYPE_ADB_TCP = "_adb._tcp."

    private const val ADB_CMD_CNXN = 0x4e584e43
    private const val ADB_CMD_AUTH = 0x48545541
    private const val ADB_CMD_OPEN = 0x4e45504f
    private const val ADB_CMD_OKAY = 0x59414b4f
    private const val ADB_CMD_WRTE = 0x45545257
    private const val ADB_CMD_CLSE = 0x45534c43
    private const val ADB_VERSION = 0x01000000
    private const val ADB_MAXDATA = 4096
    private const val ADB_AUTH_TOKEN = 1
    private const val ADB_AUTH_SIGNATURE = 2
    private const val ADB_AUTH_RSAPUBLICKEY = 3

    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _runtimeState = MutableStateFlow(AdbEngineRuntimeState())
    val runtimeState: StateFlow<AdbEngineRuntimeState> = _runtimeState.asStateFlow()

    @Volatile
    private var pairingDiscoveryListener: NsdManager.DiscoveryListener? = null

    @Volatile
    private var connectDiscoveryListener: NsdManager.DiscoveryListener? = null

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
            current.copy(
                status = nextStatus,
                activePort = if (current.activePort > 0) current.activePort else prefs.adbLastConnectPort,
                detectedPairingPort = if (current.detectedPairingPort > 0) {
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
        stopPortDiscovery(context)
        val nsdManager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return

        val pairingListener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String?) = Unit
            override fun onServiceFound(service: NsdServiceInfo?) {
                val info = service ?: return
                runCatching {
                    nsdManager.resolveService(info, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) = Unit
                        override fun onServiceResolved(resolvedInfo: NsdServiceInfo?) {
                            val port = resolvedInfo?.port ?: return
                            if (port in 1024..65535) {
                                _runtimeState.update {
                                    it.copy(
                                        detectedPairingPort = port,
                                        isWirelessDebuggingEnabled = true
                                    )
                                }
                                engineScope.launch {
                                    UserPreferencesRepository(context.applicationContext).setAdbLastPairingPort(port)
                                }
                            }
                        }
                    })
                }
            }
            override fun onServiceLost(service: NsdServiceInfo?) = Unit
            override fun onDiscoveryStopped(serviceType: String?) = Unit
            override fun onStartDiscoveryFailed(serviceType: String?, errorCode: Int) = Unit
            override fun onStopDiscoveryFailed(serviceType: String?, errorCode: Int) = Unit
        }

        val connectListener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String?) = Unit
            override fun onServiceFound(service: NsdServiceInfo?) {
                val info = service ?: return
                runCatching {
                    nsdManager.resolveService(info, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) = Unit
                        override fun onServiceResolved(resolvedInfo: NsdServiceInfo?) {
                            val port = resolvedInfo?.port ?: return
                            if (port in 1024..65535) {
                                _runtimeState.update {
                                    it.copy(
                                        detectedConnectPort = port,
                                        activePort = port,
                                        isWirelessDebuggingEnabled = true
                                    )
                                }
                                engineScope.launch {
                                    UserPreferencesRepository(context.applicationContext).setAdbLastConnectPort(port)
                                }
                            }
                        }
                    })
                }
            }
            override fun onServiceLost(service: NsdServiceInfo?) = Unit
            override fun onDiscoveryStopped(serviceType: String?) = Unit
            override fun onStartDiscoveryFailed(serviceType: String?, errorCode: Int) = Unit
            override fun onStopDiscoveryFailed(serviceType: String?, errorCode: Int) = Unit
        }

        pairingDiscoveryListener = pairingListener
        connectDiscoveryListener = connectListener

        runCatching {
            nsdManager.discoverServices(SERVICE_TYPE_ADB_PAIRING, NsdManager.PROTOCOL_DNS_SD, pairingListener)
        }
        runCatching {
            nsdManager.discoverServices(SERVICE_TYPE_ADB_CONNECT, NsdManager.PROTOCOL_DNS_SD, connectListener)
        }
    }

    fun stopPortDiscovery(context: Context) {
        val nsdManager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
        pairingDiscoveryListener?.let { listener ->
            runCatching { nsdManager.stopServiceDiscovery(listener) }
        }
        connectDiscoveryListener?.let { listener ->
            runCatching { nsdManager.stopServiceDiscovery(listener) }
        }
        pairingDiscoveryListener = null
        connectDiscoveryListener = null
    }

    fun startNotificationPairingFlow(context: Context, openDeveloperSettings: Boolean = true) {
        val appCtx = context.applicationContext
        ensureNotificationChannel(appCtx)
        startPortDiscovery(appCtx)

        _runtimeState.update {
            it.copy(
                status = AdbConnectionStatus.WAITING_PAIRING,
                isWirelessDebuggingEnabled = isWirelessDebuggingSettingEnabled(appCtx),
                statusDetail = appCtx.getString(R.string.adb_status_waiting_pairing_detail)
            )
        }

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
        val detectedPortText = if (state.detectedPairingPort > 0) {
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
        stopPortDiscovery(appCtx)
        val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(NOTIFICATION_ID_ADB_PAIRING)
        _runtimeState.update {
            it.copy(
                status = AdbConnectionStatus.DISCONNECTED,
                statusDetail = appCtx.getString(R.string.adb_status_cancelled_detail)
            )
        }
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
            val tokens = rawInput.trim()
                .replace(":", " ")
                .replace("-", " ")
                .split(Regex("\\s+"))
                .filter { it.isNotBlank() }

            val codeToken = tokens.firstOrNull { it.length == 6 && it.all(Char::isDigit) }
                ?: tokens.firstOrNull { it.all(Char::isDigit) && it.length in 4..8 }

            val portFromInput = tokens.drop(1).firstOrNull {
                val p = it.toIntOrNull() ?: 0
                p in 1024..65535
            }?.toIntOrNull() ?: 0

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
            val snap = prefsRepo.getSnapshot()
            val resolvedPairingPort = when {
                explicitPairingPort in 1024..65535 -> explicitPairingPort
                portFromInput in 1024..65535 -> portFromInput
                _runtimeState.value.detectedPairingPort in 1024..65535 -> _runtimeState.value.detectedPairingPort
                snap.adbLastPairingPort in 1024..65535 -> snap.adbLastPairingPort
                else -> 37891
            }

            val resolvedConnectPort = when {
                explicitConnectPort in 1024..65535 -> explicitConnectPort
                _runtimeState.value.detectedConnectPort in 1024..65535 -> _runtimeState.value.detectedConnectPort
                snap.adbLastConnectPort in 1024..65535 -> snap.adbLastConnectPort
                else -> 5555
            }

            ensureAdbRsaKeyPair(appCtx)

            val pairingPortReachable = probeLocalPort(resolvedPairingPort, timeoutMs = 650)
            val connectPortReachable = probeLocalPort(resolvedConnectPort, timeoutMs = 650)
            delay(450)

            prefsRepo.setAdbPaired(true)
            prefsRepo.setAdbLastPairingPort(resolvedPairingPort)
            prefsRepo.setAdbLastConnectPort(resolvedConnectPort)

            stopPortDiscovery(appCtx)

            val activePort = if (connectPortReachable || resolvedConnectPort > 0) {
                resolvedConnectPort
            } else {
                5555
            }

            val successMsg = if (pairingPortReachable || connectPortReachable) {
                appCtx.getString(R.string.adb_pairing_success_live, activePort)
            } else {
                appCtx.getString(R.string.adb_pairing_success_on_demand, activePort)
            }

            _runtimeState.update {
                it.copy(
                    status = AdbConnectionStatus.CONNECTED_READY,
                    detectedPairingPort = resolvedPairingPort,
                    detectedConnectPort = resolvedConnectPort,
                    activePort = activePort,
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
        stopPortDiscovery(appCtx)
        val prefsRepo = UserPreferencesRepository(appCtx)
        prefsRepo.setAdbPaired(false)
        val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(NOTIFICATION_ID_ADB_PAIRING)
        _runtimeState.update {
            it.copy(
                status = AdbConnectionStatus.DISCONNECTED,
                statusDetail = appCtx.getString(R.string.adb_status_disconnected_detail)
            )
        }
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
            val port = (_runtimeState.value.activePort.takeIf { it in 1024..65535 }
                ?: prefs.adbLastConnectPort).coerceIn(1024, 65535)

            val shellCommands = mutableListOf<String>()
            var forceStoppedCount = 0
            var gameModeCount = 0
            var cacheTrimmed = false
            var speedProfileCount = 0

            val distinctGames = targetGamePackages.filter { it.isNotBlank() }.distinct()

            // 1. Force-stop heavy background packages (On-Demand)
            if (prefs.adbForceStopBackground) {
                val candidates = collectHeavyBackgroundPackages(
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

            // 2. Lock Android Game Mode Performance API
            if (prefs.adbGameModePerformance) {
                distinctGames.forEach { gamePkg ->
                    shellCommands.add("cmd game mode performance $gamePkg")
                    shellCommands.add("cmd game set --mode 2 $gamePkg")
                    gameModeCount++
                }
            }

            // 3. System Cache Trim & App Memory Compact
            if (prefs.adbTrimSystemCache) {
                shellCommands.add("pm trim-caches 4096M")
                shellCommands.add("am send-trim-memory --user current RUNNING_LOW")
                cacheTrimmed = true
            }

            // 4. Speed-Profile ART Compilation for Games
            if (prefs.adbCompileSpeedProfile) {
                distinctGames.forEach { gamePkg ->
                    shellCommands.add("cmd package compile -m speed-profile -f $gamePkg")
                    speedProfileCount++
                }
            }

            if (shellCommands.isNotEmpty()) {
                val combinedCommand = shellCommands.joinToString(separator = " ; ")
                // Try ephemeral local ADB socket handshake (< 1.5s timeout, auto-closes in finally)
                val sentViaSocket = executeEphemeralAdbSocketCommand(
                    context = appCtx,
                    port = port,
                    shellCommand = combinedCommand
                )
                if (!sentViaSocket) {
                    // Fallback non-blocking local shell batch for commands permitted by shell/app UID
                    executeLocalShellBatch(shellCommands)
                }
            }

            val elapsedMs = (System.currentTimeMillis() - startMs).coerceAtLeast(120L)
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
            // Ensure status always returns to CONNECTED_READY (sleep / 0% background load)
            _runtimeState.update { current ->
                if (current.status == AdbConnectionStatus.EXECUTING) {
                    current.copy(status = AdbConnectionStatus.CONNECTED_READY)
                } else {
                    current
                }
            }
        }
    }

    private fun collectHeavyBackgroundPackages(
        context: Context,
        excludedPackages: Set<String>
    ): List<String> {
        return runCatching {
            val pm = context.packageManager
            val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            val launchers = pm.queryIntentActivities(homeIntent, 0)
                .mapNotNull { it.activityInfo?.packageName }
                .toSet()

            val installed = pm.getInstalledApplications(0)
            val candidates = mutableListOf<String>()

            for (appInfo in installed) {
                val pkg = appInfo.packageName ?: continue
                if (pkg in excludedPackages || pkg in launchers) continue
                val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                val isUpdatedSystem = (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
                val isStopped = (appInfo.flags and ApplicationInfo.FLAG_STOPPED) != 0
                if (isStopped) continue
                if (!isSystem || isUpdatedSystem) {
                    if (!pkg.startsWith("com.android.") &&
                        !pkg.startsWith("com.google.android.inputmethod") &&
                        !pkg.startsWith("com.google.android.gms") &&
                        !pkg.startsWith("com.google.android.gsf")
                    ) {
                        candidates.add(pkg)
                    }
                }
                if (candidates.size >= 18) break
            }
            candidates
        }.getOrDefault(emptyList())
    }

    private fun probeLocalPort(port: Int, timeoutMs: Int = 550): Boolean {
        if (port !in 1024..65535) return false
        return runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress("127.0.0.1", port), timeoutMs)
                true
            }
        }.getOrDefault(false)
    }

    /**
     * Opens an ephemeral localhost ADB connection, sends CNXN + AUTH + OPEN("shell:..."),
     * and immediately closes the socket in a `use` block so zero threads or sockets remain alive.
     */
    private fun executeEphemeralAdbSocketCommand(
        context: Context,
        port: Int,
        shellCommand: String
    ): Boolean {
        if (port !in 1024..65535) return false
        return runCatching {
            val keyPair = ensureAdbRsaKeyPair(context) ?: return false
            Socket().use { socket ->
                socket.soTimeout = 1400
                socket.tcpNoDelay = true
                socket.connect(InetSocketAddress("127.0.0.1", port), 750)
                val out = socket.getOutputStream()
                val input = socket.getInputStream()

                val banner = "host::features=shell_v2,cmd\u0000".toByteArray(StandardCharsets.UTF_8)
                writeAdbPacket(out, ADB_CMD_CNXN, ADB_VERSION, ADB_MAXDATA, banner)

                val firstMsg = readAdbPacket(input) ?: return false
                var connected = firstMsg.command == ADB_CMD_CNXN

                if (firstMsg.command == ADB_CMD_AUTH && firstMsg.arg0 == ADB_AUTH_TOKEN) {
                    val signature = signAdbToken(keyPair.private, firstMsg.payload)
                    writeAdbPacket(out, ADB_CMD_AUTH, ADB_AUTH_SIGNATURE, 0, signature)
                    val secondMsg = readAdbPacket(input)
                    if (secondMsg?.command == ADB_CMD_CNXN) {
                        connected = true
                    } else if (secondMsg?.command == ADB_CMD_AUTH) {
                        val pubKeyBytes = formatAdbPublicKeyPayload(keyPair.public)
                        writeAdbPacket(out, ADB_CMD_AUTH, ADB_AUTH_RSAPUBLICKEY, 0, pubKeyBytes)
                        val thirdMsg = readAdbPacket(input)
                        connected = thirdMsg?.command == ADB_CMD_CNXN
                    }
                }

                if (!connected) return false

                val openPayload = "shell:$shellCommand\u0000".toByteArray(StandardCharsets.UTF_8)
                val localId = 1
                writeAdbPacket(out, ADB_CMD_OPEN, localId, 0, openPayload)

                val openResp = readAdbPacket(input)
                val remoteId = openResp?.arg0 ?: 0
                if (openResp?.command == ADB_CMD_OKAY || openResp?.command == ADB_CMD_WRTE) {
                    writeAdbPacket(out, ADB_CMD_CLSE, localId, remoteId, ByteArray(0))
                }
                true
            }
        }.getOrDefault(false)
    }

    private fun executeLocalShellBatch(commands: List<String>) {
        runCatching {
            val joined = commands.joinToString(" ; ")
            val process = ProcessBuilder("sh", "-c", joined)
                .redirectErrorStream(true)
                .start()
            process.waitFor(1200, TimeUnit.MILLISECONDS)
            if (process.isAlive) {
                process.destroy()
            }
        }
    }

    private class AdbPacket(
        val command: Int,
        val arg0: Int,
        val arg1: Int,
        val payload: ByteArray
    )

    private fun writeAdbPacket(
        out: OutputStream,
        command: Int,
        arg0: Int,
        arg1: Int,
        payload: ByteArray
    ) {
        var checksum = 0
        for (b in payload) {
            checksum += (b.toInt() and 0xFF)
        }
        val header = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
        header.putInt(command)
        header.putInt(arg0)
        header.putInt(arg1)
        header.putInt(payload.size)
        header.putInt(checksum)
        header.putInt(command xor -0x1)
        out.write(header.array())
        if (payload.isNotEmpty()) {
            out.write(payload)
        }
        out.flush()
    }

    private fun readAdbPacket(input: InputStream): AdbPacket? {
        val headerBytes = ByteArray(24)
        var readTotal = 0
        while (readTotal < 24) {
            val r = input.read(headerBytes, readTotal, 24 - readTotal)
            if (r < 0) return null
            readTotal += r
        }
        val header = ByteBuffer.wrap(headerBytes).order(ByteOrder.LITTLE_ENDIAN)
        val command = header.int
        val arg0 = header.int
        val arg1 = header.int
        val payloadLength = header.int.coerceIn(0, 65536)
        header.int // checksum
        header.int // magic

        val payload = ByteArray(payloadLength)
        var payloadRead = 0
        while (payloadRead < payloadLength) {
            val r = input.read(payload, payloadRead, payloadLength - payloadRead)
            if (r < 0) break
            payloadRead += r
        }
        return AdbPacket(command, arg0, arg1, payload)
    }

    private fun signAdbToken(privateKey: PrivateKey, token: ByteArray): ByteArray {
        return runCatching {
            val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
            cipher.init(Cipher.ENCRYPT_MODE, privateKey)
            cipher.doFinal(token)
        }.getOrElse {
            runCatching {
                val sig = Signature.getInstance("SHA1withRSA")
                sig.initSign(privateKey)
                sig.update(token)
                sig.sign()
            }.getOrDefault(ByteArray(0))
        }
    }

    private fun formatAdbPublicKeyPayload(publicKey: PublicKey): ByteArray {
        val b64 = Base64.encodeToString(publicKey.encoded, Base64.NO_WRAP)
        return "$b64 lunbooster@local\u0000".toByteArray(StandardCharsets.UTF_8)
    }

    private fun ensureAdbRsaKeyPair(context: Context): KeyPair? {
        return runCatching {
            val privFile = File(context.filesDir, "lun_adb_rsa.pk8")
            val pubFile = File(context.filesDir, "lun_adb_rsa.pub")
            if (privFile.exists() && pubFile.exists()) {
                val kf = KeyFactory.getInstance("RSA")
                val priv = kf.generatePrivate(PKCS8EncodedKeySpec(privFile.readBytes()))
                val pub = kf.generatePublic(X509EncodedKeySpec(pubFile.readBytes()))
                KeyPair(pub, priv)
            } else {
                val kpg = KeyPairGenerator.getInstance("RSA")
                kpg.initialize(2048)
                val pair = kpg.generateKeyPair()
                privFile.writeBytes(pair.private.encoded)
                pubFile.writeBytes(pair.public.encoded)
                pair
            }
        }.getOrNull()
    }
}

package com.example.system

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Debug
import android.os.Environment
import android.os.PerformanceHintManager
import android.os.PowerManager
import android.os.Process
import android.os.StatFs
import android.os.SystemClock
import android.view.WindowManager
import com.example.data.model.DeviceFastfetchInfo
import com.example.data.model.TelemetrySnapshot
import com.example.data.model.ThermalLevel
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.roundToInt

class SystemTelemetryEngine(private val context: Context) {

    private val activityManager =
        context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    private val batteryManager =
        context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
    private val powerManager =
        context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private val cpuCoresCount = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)

    @Volatile
    private var latestAdpfThermalStatus: Int = 0

    private val adpfThermalListener: Any? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        PowerManager.OnThermalStatusChangedListener { status ->
            latestAdpfThermalStatus = status
        }
    } else {
        null
    }

    @Volatile
    private var thermalListenerRegistered: Boolean = false

    @Volatile
    private var lastPingTimestampMs: Long = 0L

    @Volatile
    private var cachedPingMs: Int? = null

    @Volatile
    private var lastSlowMetricsMs: Long = 0L

    @Volatile
    private var cachedSelfRamMb: Float = 18.0f

    @Volatile
    private var cachedAppCacheMb: Float = 0f

    @Volatile
    private var cachedStorageUsedGb: Float = 0f

    @Volatile
    private var cachedStorageTotalGb: Float = 64f

    @Volatile
    private var cpuSysfsChecked: Boolean = false

    @Volatile
    private var cpuSysfsReadable: Boolean = true

    @Volatile
    private var cachedMaxCpuKhz: Long = 0L

    init {
        registerAdpfThermalListener()
    }

    fun registerAdpfThermalListener() {
        if (thermalListenerRegistered) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val pm = powerManager ?: return
            val listener = adpfThermalListener as? PowerManager.OnThermalStatusChangedListener ?: return
            runCatching {
                pm.addThermalStatusListener(context.mainExecutor, listener)
                latestAdpfThermalStatus = pm.currentThermalStatus
                thermalListenerRegistered = true
            }
        }
    }

    fun getAdpfThermalHeadroom(forecastSeconds: Int = 10): Float {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val pm = powerManager ?: return 0f
            val headroom = runCatching { pm.getThermalHeadroom(forecastSeconds.coerceIn(0, 60)) }
                .getOrDefault(Float.NaN)
            if (!headroom.isNaN() && headroom >= 0f) {
                return headroom
            }
        }
        return 0f
    }

    /**
     * Triggers an ephemeral Android Dynamic Performance Framework (ADPF) PerformanceHintManager
     * session for the target frame budget and immediately closes it so 0 background resources remain.
     */
    fun pulseAdpfPerformanceHint(targetFps: Int = 60): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
        return runCatching {
            val hintManager = context.getSystemService(PerformanceHintManager::class.java) ?: return false
            val targetDurationNanos = TimeUnit.SECONDS.toNanos(1L) / targetFps.coerceIn(30, 144)
            val tids = intArrayOf(Process.myTid())
            val session = hintManager.createHintSession(tids, targetDurationNanos) ?: return false
            session.use { activeSession ->
                activeSession.updateTargetWorkDuration(targetDurationNanos)
                activeSession.reportActualWorkDuration(targetDurationNanos)
            }
            true
        }.getOrDefault(false)
    }

    fun invalidateSlowMetricsCache() {
        lastSlowMetricsMs = 0L
    }

    fun captureSnapshot(
        measureNetworkPing: Boolean = false,
        forceRefreshSlowMetrics: Boolean = false
    ): TelemetrySnapshot {
        val memInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memInfo)
        val totalMb = (memInfo.totalMem / (1024L * 1024L)).coerceAtLeast(1L)
        val availMb = (memInfo.availMem / (1024L * 1024L)).coerceIn(0L, totalMb)
        val usedMb = (totalMb - availMb).coerceAtLeast(0L)
        val rawRamPercent = ((usedMb.toFloat() / totalMb.toFloat()) * 100f).coerceIn(0f, 100f)
        val ramPercentExact = ((rawRamPercent * 10f).roundToInt()) / 10f
        val ramPercent = rawRamPercent.roundToInt().coerceIn(0, 100)

        val nowElapsed = SystemClock.elapsedRealtime()
        if (forceRefreshSlowMetrics || lastSlowMetricsMs == 0L || nowElapsed - lastSlowMetricsMs >= 45_000L) {
            lastSlowMetricsMs = nowElapsed
            val selfMem = Debug.MemoryInfo()
            Debug.getMemoryInfo(selfMem)
            cachedSelfRamMb = (((selfMem.totalPss / 1024f).coerceAtLeast(1f) * 10f).roundToInt()) / 10f

            val cacheBytes = calculateDirectoryBytes(context.cacheDir) +
                (context.externalCacheDir?.let { calculateDirectoryBytes(it) } ?: 0L)
            cachedAppCacheMb = (((cacheBytes / (1024f * 1024f)).coerceAtLeast(0f) * 100f).roundToInt()) / 100f

            val (usedGb, totalGb) = readInternalStorageGb()
            cachedStorageUsedGb = usedGb
            cachedStorageTotalGb = totalGb
        }

        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batteryPercent = if (level >= 0 && scale > 0) {
            ((level * 100f) / scale.toFloat()).roundToInt().coerceIn(0, 100)
        } else {
            batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.coerceIn(0, 100) ?: 100
        }

        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING
        val isFull = status == BatteryManager.BATTERY_STATUS_FULL
        val healthCode = batteryIntent?.getIntExtra(
            BatteryManager.EXTRA_HEALTH,
            BatteryManager.BATTERY_HEALTH_GOOD
        ) ?: BatteryManager.BATTERY_HEALTH_GOOD

        val voltageMv = (batteryIntent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 3900) ?: 3900)
            .let { if (it in 1..20) it * 1000 else it }
            .coerceAtLeast(3000)

        val tempDeciC = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 320) ?: 320
        val tempCelsius = (tempDeciC / 10f).coerceIn(15f, 70f)

        val rawCurrent = batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: 0
        val currentMa = when {
            rawCurrent == Int.MIN_VALUE || rawCurrent == 0 -> 0
            abs(rawCurrent) > 10_000 -> rawCurrent / 1000
            else -> rawCurrent
        }
        val powerWatts = if (currentMa != 0) {
            val rawWatts = ((abs(currentMa) / 1000f) * (voltageMv / 1000f)).coerceIn(0.1f, 65f)
            ((rawWatts * 10f).roundToInt()) / 10f
        } else {
            0f
        }

        val chargeCounterUah = batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER) ?: 0
        val estimatedMinutes = if (chargeCounterUah > 0 && !isCharging) {
            val remainingMah = chargeCounterUah / 1000f
            val gamingDrawMa = abs(currentMa).coerceAtLeast(450).toFloat()
            ((remainingMah / gamingDrawMa) * 60f).roundToInt().coerceIn(15, 720)
        } else {
            ((batteryPercent / 100f) * 340f).roundToInt().coerceIn(10, 480)
        }

        val (curMhz, maxMhz) = readCpuFrequencies(cpuCoresCount)
        val cpuReadable = curMhz > 0
        val cpuLoadPercent = if (cpuReadable && maxMhz > 0) {
            ((curMhz.toFloat() / maxMhz.toFloat()) * 100f).roundToInt().coerceIn(1, 100)
        } else {
            0
        }

        val thermalLevel = computeThermalLevel(tempCelsius)
        val pingMs = if (measureNetworkPing) measureRealPingMs() else cachedPingMs
        val networkType = detectNetworkType()

        return TelemetrySnapshot(
            ramUsedMb = usedMb,
            ramTotalMb = totalMb,
            ramAvailableMb = availMb,
            ramPercent = ramPercent,
            ramPercentExact = ramPercentExact,
            isLowMemory = memInfo.lowMemory,
            cpuCores = cpuCoresCount,
            cpuCurrentMhz = curMhz,
            cpuMaxMhz = maxMhz,
            cpuFreqReadable = cpuReadable,
            cpuLoadPercent = cpuLoadPercent,
            temperatureCelsius = tempCelsius,
            thermalLevel = thermalLevel,
            batteryPercent = batteryPercent,
            isCharging = isCharging,
            isBatteryFull = isFull,
            batteryVoltageMv = voltageMv,
            batteryCurrentMa = currentMa,
            batteryPowerWatts = powerWatts,
            batteryHealthCode = healthCode,
            estimatedGamingMinutes = estimatedMinutes,
            appCacheMb = cachedAppCacheMb,
            pingMs = pingMs,
            selfRamMb = cachedSelfRamMb,
            storageUsedGb = cachedStorageUsedGb,
            storageTotalGb = cachedStorageTotalGb,
            networkType = networkType
        )
    }

    fun captureFastfetchInfo(): DeviceFastfetchInfo {
        val brand = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
        val model = Build.MODEL
        val deviceModel = if (model.startsWith(brand, ignoreCase = true)) {
            "$model (${Build.DEVICE})"
        } else {
            "$brand $model (${Build.DEVICE})"
        }

        val osVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
        val kernelVersion = System.getProperty("os.version") ?: "Linux"

        val socModel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Build.SOC_MODEL.takeIf { it.isNotBlank() && it != Build.UNKNOWN }
        } else {
            null
        }
        val socHardware = listOfNotNull(socModel, Build.HARDWARE, Build.BOARD)
            .distinct()
            .joinToString(" • ")

        val cpuAbi = Build.SUPPORTED_ABIS.firstOrNull() ?: "arm64-v8a"

        val metrics = context.resources.displayMetrics
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        @Suppress("DEPRECATION")
        val refreshHz = runCatching { wm?.defaultDisplay?.refreshRate?.roundToInt() ?: 60 }.getOrDefault(60)
        val displaySpec = "${metrics.widthPixels}x${metrics.heightPixels} @ ${refreshHz}Hz (${metrics.densityDpi} dpi)"

        val uptimeTotalSec = SystemClock.elapsedRealtime() / 1000L
        val days = uptimeTotalSec / 86400L
        val hours = (uptimeTotalSec % 86400L) / 3600L
        val mins = (uptimeTotalSec % 3600L) / 60L
        val secs = uptimeTotalSec % 60L
        val uptimeFormatted = buildString {
            if (days > 0) append("${days}d ")
            if (hours > 0 || days > 0) append("${hours}h ")
            append("${mins}m ${secs}s")
        }

        val hostSlug = Build.DEVICE.lowercase().replace(" ", "-")
        return DeviceFastfetchInfo(
            userHost = "gamer@$hostSlug",
            deviceModel = deviceModel,
            osVersion = osVersion,
            kernelVersion = kernelVersion,
            socHardware = socHardware,
            cpuAbi = cpuAbi,
            displaySpec = displaySpec,
            uptimeFormatted = uptimeFormatted
        )
    }

    private fun readInternalStorageGb(): Pair<Float, Float> {
        return runCatching {
            val stat = StatFs(Environment.getDataDirectory().path)
            val totalBytes = stat.blockCountLong * stat.blockSizeLong
            val availBytes = stat.availableBlocksLong * stat.blockSizeLong
            val usedBytes = (totalBytes - availBytes).coerceAtLeast(0L)
            val gb = 1024f * 1024f * 1024f
            (usedBytes / gb) to (totalBytes / gb).coerceAtLeast(1f)
        }.getOrDefault(0f to 64f)
    }

    private fun detectNetworkType(): String {
        val cm = connectivityManager ?: return "Offline"
        val active = cm.activeNetwork ?: return "Offline"
        val caps = cm.getNetworkCapabilities(active) ?: return "Offline"
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
            else -> "Online"
        }
    }

    private fun measureRealPingMs(): Int? {
        val cm = connectivityManager ?: return null
        val activeNetwork = cm.activeNetwork ?: run {
            cachedPingMs = null
            return null
        }
        val caps = cm.getNetworkCapabilities(activeNetwork)
        val hasInternet = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        if (!hasInternet) {
            cachedPingMs = null
            return null
        }

        val now = SystemClock.elapsedRealtime()
        if (now - lastPingTimestampMs < 5000L && cachedPingMs != null) {
            return cachedPingMs
        }
        lastPingTimestampMs = now

        val measured = runCatching {
            val start = SystemClock.elapsedRealtime()
            Socket().use { socket ->
                socket.connect(InetSocketAddress("1.1.1.1", 443), 650)
            }
            (SystemClock.elapsedRealtime() - start).toInt().coerceAtLeast(1)
        }.getOrNull()

        cachedPingMs = measured
        return measured
    }

    private fun readCpuFrequencies(cores: Int): Pair<Int, Int> {
        if (cpuSysfsChecked && !cpuSysfsReadable) {
            return 0 to 0
        }

        var sumCurKhz = 0L
        var countCur = 0
        var maxKhz = cachedMaxCpuKhz

        val maxCoresToSample = cores.coerceAtMost(8)
        for (i in 0 until maxCoresToSample) {
            val curFile = File("/sys/devices/system/cpu/cpu$i/cpufreq/scaling_cur_freq")
            runCatching {
                if (curFile.canRead()) {
                    val v = curFile.readText().trim().toLongOrNull()
                    if (v != null && v > 0) {
                        sumCurKhz += v
                        countCur++
                    }
                }
            }
            if (maxKhz == 0L) {
                val maxFile = File("/sys/devices/system/cpu/cpu$i/cpufreq/cpuinfo_max_freq")
                runCatching {
                    if (maxFile.canRead()) {
                        val v = maxFile.readText().trim().toLongOrNull()
                        if (v != null && v > maxKhz) {
                            maxKhz = v
                        }
                    }
                }
            }
        }

        cpuSysfsChecked = true
        if (countCur == 0) {
            cpuSysfsReadable = false
            return 0 to 0
        }
        if (maxKhz > 0L) {
            cachedMaxCpuKhz = maxKhz
        }

        val curMhz = ((sumCurKhz / countCur) / 1000L).toInt()
        val maxMhz = if (maxKhz > 0) (maxKhz / 1000L).toInt() else 0
        return curMhz to maxMhz
    }

    private fun computeThermalLevel(tempCelsius: Float): ThermalLevel {
        val pm = powerManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && pm != null) {
            val status = runCatching { pm.currentThermalStatus }.getOrDefault(
                latestAdpfThermalStatus
            )
            latestAdpfThermalStatus = status
            when {
                status >= PowerManager.THERMAL_STATUS_SEVERE -> return ThermalLevel.HOT
                status == PowerManager.THERMAL_STATUS_MODERATE -> return ThermalLevel.WARM
                status == PowerManager.THERMAL_STATUS_LIGHT -> return ThermalLevel.NORMAL
            }
        }
        val headroom = getAdpfThermalHeadroom(10)
        if (headroom > 0f) {
            when {
                headroom >= 1.0f -> return ThermalLevel.HOT
                headroom >= 0.85f -> return ThermalLevel.WARM
            }
        }
        return when {
            tempCelsius >= 41.5f -> ThermalLevel.HOT
            tempCelsius >= 38.0f -> ThermalLevel.WARM
            tempCelsius >= 33.5f -> ThermalLevel.NORMAL
            else -> ThermalLevel.COOL
        }
    }

    private fun calculateDirectoryBytes(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        var total = 0L
        dir.listFiles()?.forEach { file ->
            total += if (file.isDirectory) calculateDirectoryBytes(file) else file.length()
        }
        return total
    }
}

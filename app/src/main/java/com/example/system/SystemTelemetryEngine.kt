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
import android.os.PowerManager
import android.os.SystemClock
import com.example.data.model.TelemetrySnapshot
import com.example.data.model.ThermalLevel
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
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

    @Volatile
    private var lastPingTimestampMs: Long = 0L

    @Volatile
    private var cachedPingMs: Int? = null

    fun captureSnapshot(measureNetworkPing: Boolean = false): TelemetrySnapshot {
        // 1. Exact RAM metrics via ActivityManager (no artificial rounding)
        val memInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memInfo)
        val totalMb = (memInfo.totalMem / (1024L * 1024L)).coerceAtLeast(1L)
        val availMb = (memInfo.availMem / (1024L * 1024L)).coerceIn(0L, totalMb)
        val usedMb = (totalMb - availMb).coerceAtLeast(0L)
        val ramPercentExact = ((usedMb.toFloat() / totalMb.toFloat()) * 100f).coerceIn(0f, 100f)
        val ramPercent = ramPercentExact.roundToInt().coerceIn(0, 100)

        // 2. Honest own-process RAM usage (Total PSS in MB) so user can verify LunBooster stays lightweight
        val selfMem = Debug.MemoryInfo()
        Debug.getMemoryInfo(selfMem)
        val selfRamMb = (selfMem.totalPss / 1024f).coerceAtLeast(1f)

        // 3. Real Battery & Thermal telemetry via sticky ACTION_BATTERY_CHANGED + BatteryManager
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
            ((abs(currentMa) / 1000f) * (voltageMv / 1000f)).coerceIn(0.1f, 65f)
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

        // 4. Honest CPU cores & frequency (never fabricate a fake load if OS restricts /sys)
        val cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val (curMhz, maxMhz) = readCpuFrequencies(cpuCores)
        val cpuReadable = curMhz > 0
        val cpuLoadPercent = if (cpuReadable && maxMhz > 0) {
            ((curMhz.toFloat() / maxMhz.toFloat()) * 100f).roundToInt().coerceIn(1, 100)
        } else {
            0
        }

        // 5. Thermal level combining PowerManager thermal status (API 29+) and battery temp
        val thermalLevel = computeThermalLevel(tempCelsius)

        // 6. Real app cache footprint
        val cacheBytes = calculateDirectoryBytes(context.cacheDir) +
            (context.externalCacheDir?.let { calculateDirectoryBytes(it) } ?: 0L)
        val appCacheMb = (cacheBytes / (1024f * 1024f)).coerceAtLeast(0f)

        // 7. Honest unrounded real network ping (ms), probed gently every >=4s when requested
        val pingMs = if (measureNetworkPing) measureRealPingMs() else cachedPingMs

        return TelemetrySnapshot(
            ramUsedMb = usedMb,
            ramTotalMb = totalMb,
            ramAvailableMb = availMb,
            ramPercent = ramPercent,
            ramPercentExact = ramPercentExact,
            isLowMemory = memInfo.lowMemory,
            cpuCores = cpuCores,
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
            appCacheMb = appCacheMb,
            pingMs = pingMs,
            selfRamMb = selfRamMb
        )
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
        if (now - lastPingTimestampMs < 4000L && cachedPingMs != null) {
            return cachedPingMs
        }
        lastPingTimestampMs = now

        val measured = runCatching {
            val start = SystemClock.elapsedRealtime()
            Socket().use { socket ->
                socket.connect(InetSocketAddress("1.1.1.1", 443), 900)
            }
            (SystemClock.elapsedRealtime() - start).toInt().coerceAtLeast(1)
        }.getOrNull()

        cachedPingMs = measured
        return measured
    }

    private fun readCpuFrequencies(cores: Int): Pair<Int, Int> {
        var sumCurKhz = 0L
        var countCur = 0
        var maxKhz = 0L

        for (i in 0 until cores.coerceAtMost(12)) {
            val curFile = File("/sys/devices/system/cpu/cpu$i/cpufreq/scaling_cur_freq")
            val maxFile = File("/sys/devices/system/cpu/cpu$i/cpufreq/cpuinfo_max_freq")
            runCatching {
                if (curFile.canRead()) {
                    val v = curFile.readText().trim().toLongOrNull()
                    if (v != null && v > 0) {
                        sumCurKhz += v
                        countCur++
                    }
                }
            }
            runCatching {
                if (maxFile.canRead()) {
                    val v = maxFile.readText().trim().toLongOrNull()
                    if (v != null && v > maxKhz) {
                        maxKhz = v
                    }
                }
            }
        }

        val curMhz = if (countCur > 0) ((sumCurKhz / countCur) / 1000L).toInt() else 0
        val maxMhz = if (maxKhz > 0) (maxKhz / 1000L).toInt() else 0
        return curMhz to maxMhz
    }

    private fun computeThermalLevel(tempCelsius: Float): ThermalLevel {
        val pm = powerManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && pm != null) {
            val status = runCatching { pm.currentThermalStatus }.getOrDefault(
                PowerManager.THERMAL_STATUS_NONE
            )
            when {
                status >= PowerManager.THERMAL_STATUS_SEVERE -> return ThermalLevel.HOT
                status == PowerManager.THERMAL_STATUS_MODERATE -> return ThermalLevel.WARM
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

package com.jochris.lunbooster.data.model

import androidx.compose.runtime.Immutable

enum class ThemePalette {
    CRIMSON_MECHA,
    LAVENDER_MINT,
    SAKURA_PEACH,
    SKY_CREAM,
    SAGE_SAND
}

enum class DarkModeOption {
    SYSTEM,
    LIGHT,
    DARK
}

enum class AppIconVariant(val aliasClassName: String) {
    LAVENDER("com.jochris.lunbooster.LauncherLavender"),
    MINT("com.jochris.lunbooster.LauncherMint"),
    SAKURA("com.jochris.lunbooster.LauncherSakura"),
    MIDNIGHT("com.jochris.lunbooster.LauncherMidnight")
}

enum class OverlayStyle {
    EDGE_SIDEBAR,
    FLOATING_BUBBLE
}

enum class OverlaySide {
    LEFT,
    RIGHT
}

enum class PerformanceMode {
    SAVER,
    BALANCED,
    PERFORMANCE
}

enum class GraphicsPreset {
    AUTO,
    SMOOTH,
    BALANCED,
    HD
}

enum class ThermalLevel {
    COOL,
    NORMAL,
    WARM,
    HOT
}

enum class GameGenrePreset {
    MOBA_PING,
    HEAVY_OPEN_WORLD,
    CASUAL_SAVER,
    CUSTOM
}

enum class CrosshairStyle {
    CROSS_DOT,
    CIRCLE_DOT,
    CHEVRON,
    DOT_ONLY
}

enum class CrosshairColor(val argb: Int) {
    NEON_GREEN(0xFF00FF66.toInt()),
    CYAN(0xFF00E5FF.toInt()),
    RED_CORAL(0xFFFF4D6D.toInt()),
    GOLD(0xFFFFD60A.toInt())
}

enum class RecorderAudioSource {
    INTERNAL_AND_MIC,
    INTERNAL_ONLY,
    MIC_ONLY,
    MUTE
}

enum class RecorderResolution(val maxLongEdge: Int, val labelShort: String) {
    RES_720P(1280, "720p HD"),
    RES_1080P(1920, "1080p FHD"),
    RES_NATIVE(0, "Native")
}

enum class RecorderFps(val fps: Int) {
    FPS_30(30),
    FPS_60(60),
    FPS_90(90),
    FPS_120(120)
}

enum class RecorderBitrate(val bps: Int, val mbpsLabel: String) {
    BITRATE_4M(4_000_000, "4 Mbps"),
    BITRATE_8M(8_000_000, "8 Mbps"),
    BITRATE_12M(12_000_000, "12 Mbps"),
    BITRATE_16M(16_000_000, "16 Mbps"),
    BITRATE_24M(24_000_000, "24 Mbps"),
    BITRATE_32M(32_000_000, "32 Mbps")
}

@Immutable
data class RecordedVideoItem(
    val id: Long,
    val contentUri: String,
    val displayName: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val dateAddedSec: Long
)

@Immutable
data class GameSessionSummary(
    val gameName: String,
    val packageName: String,
    val durationMinutes: Int,
    val startTempC: Float,
    val endTempC: Float,
    val batteryDrainPercent: Int,
    val ramFreedMb: Int
)

@Immutable
data class ActiveGamingSession(
    val gameName: String,
    val packageName: String,
    val startedAtMs: Long,
    val autoRestoreOnReturn: Boolean,
    val dndChanged: Boolean,
    val syncPaused: Boolean,
    val overlayStarted: Boolean,
    val brightnessLocked: Boolean = false
)

enum class AdbConnectionStatus {
    DISCONNECTED,
    WAITING_PAIRING,
    PAIRING_IN_PROGRESS,
    CONNECTED_READY,
    EXECUTING
}

@Immutable
data class AdbEngineRuntimeState(
    val status: AdbConnectionStatus = AdbConnectionStatus.DISCONNECTED,
    val detectedPairingPort: Int = 0,
    val detectedConnectPort: Int = 0,
    val activePort: Int = 0,
    val detectedHost: String = "",
    val isWirelessDebuggingEnabled: Boolean = false,
    val lastExecutionSummary: String = "",
    val lastExecutionTimestampMs: Long = 0L,
    val statusDetail: String = "",
    val lastPingLatencyMs: Long = 0L,
    val isTestingConnection: Boolean = false
)

@Immutable
data class UserPreferences(
    val themePalette: ThemePalette = ThemePalette.CRIMSON_MECHA,
    val darkModeOption: DarkModeOption = DarkModeOption.DARK,
    val iconVariant: AppIconVariant = AppIconVariant.LAVENDER,
    val overlayStyle: OverlayStyle = OverlayStyle.EDGE_SIDEBAR,
    val overlaySide: OverlaySide = OverlaySide.RIGHT,
    val thermalAlertEnabled: Boolean = true,
    val thermalThresholdCelsius: Float = 40f,
    val autoCacheCleanOnStart: Boolean = true,
    val miniHudEnabled: Boolean = false,
    val crosshairEnabled: Boolean = false,
    val crosshairStyle: CrosshairStyle = CrosshairStyle.CROSS_DOT,
    val crosshairColor: CrosshairColor = CrosshairColor.NEON_GREEN,
    val autoDetectGameEnabled: Boolean = false,
    val recorderAudioSource: RecorderAudioSource = RecorderAudioSource.INTERNAL_AND_MIC,
    val recorderResolution: RecorderResolution = RecorderResolution.RES_720P,
    val recorderFps: RecorderFps = RecorderFps.FPS_60,
    val recorderBitrate: RecorderBitrate = RecorderBitrate.BITRATE_8M,
    val recorderMicGainPercent: Int = 100,
    val recorderCountdownSeconds: Int = 3,
    val adbEngineEnabled: Boolean = true,
    val adbForceStopBackground: Boolean = true,
    val adbGameModePerformance: Boolean = true,
    val adbTrimSystemCache: Boolean = true,
    val adbCompileSpeedProfile: Boolean = false,
    val adbPaired: Boolean = false,
    val adbLastConnectPort: Int = 0,
    val adbLastPairingPort: Int = 0,
    val nativePeakRefreshRateLock: Boolean = true,
    val nativeWifiLowLatencyLock: Boolean = true,
    val nativeZeroPollingAutoSleep: Boolean = true,
    val dismissedNoticeIds: Set<String> = emptySet(),
    val notifiedNoticeIds: Set<String> = emptySet()
)

@Immutable
data class TelemetrySample(
    val timestampMs: Long,
    val ramPercent: Int,
    val tempCelsius: Float,
    val cpuLoadPercent: Int,
    val powerWatts: Float
)

@Immutable
data class TelemetrySnapshot(
    val ramUsedMb: Long = 0L,
    val ramTotalMb: Long = 4096L,
    val ramAvailableMb: Long = 2048L,
    val ramPercent: Int = 0,
    val ramPercentExact: Float = 0f,
    val isLowMemory: Boolean = false,
    val cpuCores: Int = Runtime.getRuntime().availableProcessors(),
    val cpuCurrentMhz: Int = 0,
    val cpuMaxMhz: Int = 0,
    val cpuFreqReadable: Boolean = false,
    val cpuLoadPercent: Int = 0,
    val temperatureCelsius: Float = 32.0f,
    val thermalLevel: ThermalLevel = ThermalLevel.COOL,
    val batteryPercent: Int = 100,
    val isCharging: Boolean = false,
    val isBatteryFull: Boolean = false,
    val batteryVoltageMv: Int = 3900,
    val batteryCurrentMa: Int = 0,
    val batteryPowerWatts: Float = 0f,
    val batteryHealthCode: Int = 2,
    val estimatedGamingMinutes: Int = 180,
    val appCacheMb: Float = 0f,
    val pingMs: Int? = null,
    val selfRamMb: Float = 0f,
    val storageUsedGb: Float = 0f,
    val storageTotalGb: Float = 64f,
    val networkType: String = "Offline"
)

@Immutable
data class DeviceFastfetchInfo(
    val userHost: String,
    val deviceModel: String,
    val osVersion: String,
    val kernelVersion: String,
    val socHardware: String,
    val cpuAbi: String,
    val displaySpec: String,
    val uptimeFormatted: String
)

@Immutable
data class InstalledAppInfo(
    val packageName: String,
    val label: String,
    val isGame: Boolean
)

@Immutable
data class BoostResult(
    val ramFreedMb: Int,
    val cacheCleanedMb: Float,
    val tempBeforeC: Float,
    val tempAfterC: Float,
    val timestampMs: Long = System.currentTimeMillis()
)

@Immutable
data class AppUpdateInfo(
    val latestVersion: String,
    val currentVersion: String,
    val releaseNotes: String,
    val downloadUrl: String,
    val releasePageUrl: String,
    val repoSlug: String = "",
    val publishedAt: String = "",
    val minVersion: String = "",
    val forceUpdate: Boolean = false
)

@Immutable
data class RemoteAppConfig(
    val latestVersion: String,
    val minVersion: String,
    val forceUpdate: Boolean,
    val downloadUrl: String
)

@Immutable
data class RemoteNotice(
    val id: String,
    val type: String,
    val title: String,
    val message: String,
    val actionLabel: String? = null,
    val actionUrl: String? = null,
    val notify: Boolean = false,
    val expiresAt: String? = null,
    val createdAt: String? = null
)

@Immutable
data class RemoteFeedResponse(
    val app: RemoteAppConfig,
    val notices: List<RemoteNotice> = emptyList()
)



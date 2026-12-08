package com.jochris.lunbooster.system

import android.app.ActivityOptions
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Rect
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings
import com.jochris.lunbooster.MainActivity
import com.jochris.lunbooster.R
import com.jochris.lunbooster.data.local.GameProfileEntity
import com.jochris.lunbooster.data.local.QuickChatAppEntity
import com.jochris.lunbooster.data.model.GameGenrePreset
import com.jochris.lunbooster.data.model.GraphicsPreset
import com.jochris.lunbooster.data.model.InstalledAppInfo
import com.jochris.lunbooster.data.model.PerformanceMode
import com.jochris.lunbooster.data.model.TelemetrySnapshot
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.min

fun BoostAndFocusEngine.openDndSettings() {
    val intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}

fun BoostAndFocusEngine.hasOverlayPermission(): Boolean = Settings.canDrawOverlays(context)

fun BoostAndFocusEngine.openOverlayPermissionSettings() {
    val intent = Intent(
        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
        Uri.parse("package:${context.packageName}")
    ).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}

fun BoostAndFocusEngine.openSystemStorageSettings() {
    val intent = Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}

fun BoostAndFocusEngine.hasUsageStatsPermission(): Boolean {
    return runCatching {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        @Suppress("DEPRECATION")
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } else {
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }
        if (mode == AppOpsManager.MODE_ALLOWED) {
            true
        } else if (mode == AppOpsManager.MODE_DEFAULT) {
            context.checkCallingOrSelfPermission(android.Manifest.permission.PACKAGE_USAGE_STATS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            false
        }
    }.getOrDefault(false)
}

fun BoostAndFocusEngine.openUsageStatsPermissionSettings() {
    val specificIntent = Intent(
        Settings.ACTION_USAGE_ACCESS_SETTINGS,
        Uri.parse("package:${context.packageName}")
    ).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val openedSpecific = runCatching {
        context.startActivity(specificIntent)
        true
    }.getOrDefault(false)
    if (!openedSpecific) {
        val generalIntent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(generalIntent) }
    }
}

fun BoostAndFocusEngine.detectForegroundPackage(lookbackMs: Long = 20_000L): String? {
    if (!hasUsageStatsPermission()) return null
    return runCatching {
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return@runCatching null
        val now = System.currentTimeMillis()
        val events = usm.queryEvents(now - lookbackMs, now)
        val event = UsageEvents.Event()
        var latestPkg: String? = null
        var latestTime = 0L
        while (events != null && events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND &&
                event.timeStamp >= latestTime &&
                !event.packageName.isNullOrBlank()
            ) {
                latestTime = event.timeStamp
                latestPkg = event.packageName
            }
        }
        if (latestPkg != null) return@runCatching latestPkg
        val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 60_000L, now)
        stats?.maxByOrNull { it.lastTimeUsed }?.packageName
    }.getOrNull()
}

fun BoostAndFocusEngine.getLauncherPackages(): Set<String> {
    return runCatching {
        val pm = context.packageManager
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
        }
        val infos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(homeIntent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(homeIntent, 0)
        }
        infos.mapNotNull { it.activityInfo?.packageName }.toSet()
    }.getOrDefault(emptySet())
}

fun BoostAndFocusEngine.supportsFreeformWindows(): Boolean {
    val pm = context.packageManager
    val hasFeature = pm.hasSystemFeature(PackageManager.FEATURE_FREEFORM_WINDOW_MANAGEMENT)
    val devFreeformEnabled = runCatching {
        val cr = context.contentResolver
        Settings.Global.getInt(cr, "enable_freeform_support", 0) == 1 ||
            Settings.Global.getInt(cr, "force_resizable_activities", 0) == 1
    }.getOrDefault(false)
    return hasFeature || devFreeformEnabled
}

fun BoostAndFocusEngine.openDeveloperOptionsForFreeform() {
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

fun BoostAndFocusEngine.launchAppInFloatingOrQuickSwitch(packageName: String, preferFreeform: Boolean): Boolean {
    val pm = context.packageManager
    val launchIntent = pm.getLaunchIntentForPackage(packageName) ?: return false

    if (preferFreeform && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
        val metrics = context.resources.displayMetrics
        val isLandscape = metrics.widthPixels > metrics.heightPixels
        val width = if (isLandscape) {
            (metrics.widthPixels * 0.44f).toInt().coerceAtLeast(360)
        } else {
            (metrics.widthPixels * 0.80f).toInt().coerceAtLeast(320)
        }
        val height = if (isLandscape) {
            (metrics.heightPixels * 0.82f).toInt().coerceAtLeast(360)
        } else {
            (metrics.heightPixels * 0.56f).toInt().coerceAtLeast(420)
        }
        val left = ((metrics.widthPixels - width) / 2).coerceAtLeast(16)
        val top = ((metrics.heightPixels - height) / 3).coerceAtLeast(24)
        val bounds = Rect(left, top, left + width, top + height)

        val freeformAttempt = runCatching {
            val options = ActivityOptions.makeBasic()
            options.setLaunchBounds(bounds)
            runCatching {
                val method = ActivityOptions::class.java.getMethod(
                    "setLaunchWindowingMode",
                    Int::class.javaPrimitiveType
                )
                method.invoke(options, 5)
            }
            val bundle = options.toBundle().apply {
                putInt("android.activity.windowingMode", 5)
            }
            val freeformIntent = Intent(launchIntent).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_MULTIPLE_TASK or
                        Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT
                )
            }
            context.startActivity(freeformIntent, bundle)
            true
        }.getOrDefault(false)

        if (freeformAttempt) {
            markOutsideActiveGame(true)
            return true
        }
    }

    return runCatching {
        val fallbackIntent = pm.getLaunchIntentForPackage(packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } ?: return false
        context.startActivity(fallbackIntent)
        markOutsideActiveGame(true)
        true
    }.getOrDefault(false)
}

fun BoostAndFocusEngine.launchGame(packageName: String): Boolean {
    val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return runCatching {
        context.startActivity(intent)
        markOutsideActiveGame(false)
        true
    }.getOrDefault(false)
}

fun BoostAndFocusEngine.applyGenrePreset(
    base: GameProfileEntity,
    preset: GameGenrePreset,
    snapshot: TelemetrySnapshot
): GameProfileEntity = when (preset) {
    GameGenrePreset.MOBA_PING -> base.copy(
        genrePreset = GameGenrePreset.MOBA_PING.name,
        performanceMode = PerformanceMode.PERFORMANCE.name,
        graphicsPreset = GraphicsPreset.SMOOTH.name,
        targetFps = if (snapshot.ramTotalMb >= 6000) 90 else 60,
        resolutionScalePercent = 90,
        enableFocusMode = true,
        autoCleanCache = true,
        launchFloatingOverlay = true,
        networkPriorityMonitor = true,
        pauseAutoSync = true,
        autoRestoreOnExit = true,
        targetBrightnessPercent = 75
    )
    GameGenrePreset.HEAVY_OPEN_WORLD -> base.copy(
        genrePreset = GameGenrePreset.HEAVY_OPEN_WORLD.name,
        performanceMode = PerformanceMode.PERFORMANCE.name,
        graphicsPreset = if (snapshot.ramTotalMb >= 7500) GraphicsPreset.BALANCED.name else GraphicsPreset.SMOOTH.name,
        targetFps = 60,
        resolutionScalePercent = if (snapshot.temperatureCelsius >= 38f) 85 else 90,
        enableFocusMode = true,
        autoCleanCache = true,
        launchFloatingOverlay = true,
        networkPriorityMonitor = false,
        pauseAutoSync = true,
        autoRestoreOnExit = true,
        targetBrightnessPercent = 70
    )
    GameGenrePreset.CASUAL_SAVER -> base.copy(
        genrePreset = GameGenrePreset.CASUAL_SAVER.name,
        performanceMode = PerformanceMode.SAVER.name,
        graphicsPreset = GraphicsPreset.SMOOTH.name,
        targetFps = 60,
        resolutionScalePercent = 85,
        enableFocusMode = false,
        autoCleanCache = false,
        launchFloatingOverlay = false,
        networkPriorityMonitor = false,
        pauseAutoSync = false,
        autoRestoreOnExit = true,
        targetBrightnessPercent = 60
    )
    GameGenrePreset.CUSTOM -> base.copy(genrePreset = GameGenrePreset.CUSTOM.name)
}

fun BoostAndFocusEngine.recommendProfileForDevice(
    base: GameProfileEntity,
    snapshot: TelemetrySnapshot
): GameProfileEntity {
    val totalRamGb = snapshot.ramTotalMb / 1024f
    val isWarm = snapshot.temperatureCelsius >= 38.5f

    return when {
        isWarm -> base.copy(
            performanceMode = PerformanceMode.BALANCED.name,
            graphicsPreset = GraphicsPreset.SMOOTH.name,
            targetFps = 60,
            resolutionScalePercent = 85,
            targetBrightnessPercent = 65
        )
        totalRamGb >= 7.5f && snapshot.cpuCores >= 8 -> base.copy(
            performanceMode = PerformanceMode.PERFORMANCE.name,
            graphicsPreset = GraphicsPreset.HD.name,
            targetFps = 90,
            resolutionScalePercent = 100,
            targetBrightnessPercent = 80
        )
        totalRamGb >= 5.0f -> base.copy(
            performanceMode = PerformanceMode.PERFORMANCE.name,
            graphicsPreset = GraphicsPreset.BALANCED.name,
            targetFps = 60,
            resolutionScalePercent = 90,
            targetBrightnessPercent = 75
        )
        else -> base.copy(
            performanceMode = PerformanceMode.BALANCED.name,
            graphicsPreset = GraphicsPreset.SMOOTH.name,
            targetFps = 60,
            resolutionScalePercent = 75,
            targetBrightnessPercent = 70
        )
    }
}

suspend fun BoostAndFocusEngine.scanInstalledApps(): List<InstalledAppInfo> = withContext(Dispatchers.IO) {
    val pm = context.packageManager
    val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
        addCategory(Intent.CATEGORY_LAUNCHER)
    }
    val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        pm.queryIntentActivities(mainIntent, PackageManager.ResolveInfoFlags.of(0L))
    } else {
        @Suppress("DEPRECATION")
        pm.queryIntentActivities(mainIntent, 0)
    }

    val seen = HashSet<String>()
    resolveInfos.mapNotNull { info ->
        val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
        if (pkg == context.packageName || !seen.add(pkg)) return@mapNotNull null
        val appInfo = info.activityInfo.applicationInfo
        val label = info.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: pkg
        val isGame = isGameApplication(appInfo)
        InstalledAppInfo(packageName = pkg, label = label, isGame = isGame)
    }.sortedWith(compareByDescending<InstalledAppInfo> { it.isGame }.thenBy { it.label.lowercase() })
}

fun BoostAndFocusEngine.detectInstalledMessengers(installedApps: List<InstalledAppInfo>): List<QuickChatAppEntity> {
    val byPkg = installedApps.associateBy { it.packageName }
    val result = mutableListOf<QuickChatAppEntity>()
    BoostAndFocusEngine.KNOWN_MESSENGER_PACKAGES.forEachIndexed { idx, pkg ->
        val app = byPkg[pkg]
        if (app != null) {
            result.add(
                QuickChatAppEntity(
                    packageName = app.packageName,
                    label = app.label,
                    isEnabled = true,
                    sortOrder = idx,
                    preferFreeformWindow = true
                )
            )
        }
    }
    return result
}

private fun isGameApplication(appInfo: ApplicationInfo): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
        appInfo.category == ApplicationInfo.CATEGORY_GAME
    ) {
        return true
    }
    @Suppress("DEPRECATION")
    return (appInfo.flags and ApplicationInfo.FLAG_IS_GAME) != 0
}

private fun BoostAndFocusEngine.customIconFile(): File = File(context.filesDir, "custom_app_icon.png")

fun BoostAndFocusEngine.loadCustomAppIconBitmap(): Bitmap? {
    val file = customIconFile()
    if (!file.exists() || file.length() == 0L) return null
    return runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
}

suspend fun BoostAndFocusEngine.saveCustomAppIcon(uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
    runCatching {
        val rawBitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream)
        } ?: return@runCatching null

        val side = min(rawBitmap.width, rawBitmap.height).coerceAtLeast(1)
        val xOffset = (rawBitmap.width - side) / 2
        val yOffset = (rawBitmap.height - side) / 2
        val cropped = Bitmap.createBitmap(rawBitmap, xOffset, yOffset, side, side)
        val scaled = Bitmap.createScaledBitmap(cropped, 256, 256, true)

        FileOutputStream(customIconFile()).use { out ->
            scaled.compress(Bitmap.CompressFormat.PNG, 100, out)
        }

        updateDynamicShortcutIcon(scaled)
        scaled
    }.getOrNull()
}

fun BoostAndFocusEngine.resetCustomAppIcon() {
    runCatching {
        customIconFile().delete()
        updateDynamicShortcutIcon(null)
    }
}

private fun BoostAndFocusEngine.updateDynamicShortcutIcon(customBitmap: Bitmap?) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    runCatching {
        val sm = context.getSystemService(ShortcutManager::class.java) ?: return
        val icon = if (customBitmap != null) {
            Icon.createWithBitmap(customBitmap)
        } else {
            Icon.createWithResource(context, R.drawable.ic_launcher_logo)
        }
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val shortcut = ShortcutInfo.Builder(context, "lunbooster_custom_icon")
            .setShortLabel(context.getString(R.string.app_name))
            .setLongLabel(context.getString(R.string.app_name))
            .setIcon(icon)
            .setIntent(launchIntent)
            .build()
        sm.updateShortcuts(listOf(shortcut))
    }
}

fun BoostAndFocusEngine.pinCustomAppIconShortcut(customBitmap: Bitmap?): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
    return runCatching {
        val sm = context.getSystemService(ShortcutManager::class.java) ?: return false
        if (!sm.isRequestPinShortcutSupported) return false
        val icon = if (customBitmap != null) {
            Icon.createWithBitmap(customBitmap)
        } else {
            Icon.createWithResource(context, R.drawable.ic_launcher_logo)
        }
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val shortcut = ShortcutInfo.Builder(context, "lunbooster_custom_icon")
            .setShortLabel(context.getString(R.string.app_name))
            .setLongLabel(context.getString(R.string.app_name))
            .setIcon(icon)
            .setIntent(launchIntent)
            .build()
        sm.requestPinShortcut(shortcut, null)
    }.getOrDefault(false)
}


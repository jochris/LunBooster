package com.example.system

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.provider.Settings
import com.example.data.local.GameProfileEntity
import com.example.data.model.GraphicsPreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.Locale
import kotlin.math.roundToInt

data class PotatoDownscaleReport(
    val packageName: String,
    val gameName: String,
    val scalePercent: Int,
    val downscaleFactor: Float,
    val nativeWidth: Int,
    val nativeHeight: Int,
    val targetWidth: Int,
    val targetHeight: Int,
    val gpuLoadReductionPercent: Int,
    val appliedViaRootOrShell: Boolean,
    val appliedAnimatorZero: Boolean,
    val adbCommand: String
)

class PotatoGfxEngine(private val context: Context) {

    private val prefs = context.getSharedPreferences("lunbooster_potato_gfx", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_ANIMATOR_SAVED = "animator_saved"
        private const val KEY_PREV_ANIMATOR_SCALE = "prev_animator_scale"
        private const val KEY_LAST_DOWNSCALED_PKG = "last_downscaled_pkg"
    }

    fun isPotatoModeProfile(profile: GameProfileEntity): Boolean {
        return profile.resolutionScalePercent < 75 ||
            profile.graphicsPreset == GraphicsPreset.POTATO_BURIK.name ||
            profile.graphicsPreset == GraphicsPreset.ULTRA_POTATO.name
    }

    fun buildReport(profile: GameProfileEntity): PotatoDownscaleReport {
        val metrics = context.resources.displayMetrics
        val rawW = metrics.widthPixels.coerceAtLeast(720)
        val rawH = metrics.heightPixels.coerceAtLeast(1280)
        val nativeW = maxOf(rawW, rawH)
        val nativeH = minOf(rawW, rawH)

        val scalePct = profile.resolutionScalePercent.coerceIn(35, 100)
        val factor = (scalePct / 100f).coerceIn(0.35f, 1.0f)

        val targetW = ((nativeW * factor).roundToInt() / 2) * 2
        val targetH = ((nativeH * factor).roundToInt() / 2) * 2

        val pixelRatio = factor * factor
        val gpuSavedPct = ((1f - pixelRatio) * 100f).roundToInt().coerceIn(0, 88)

        val formattedFactor = String.format(Locale.US, "%.2f", factor)
        val pkg = profile.packageName
        val adbCmd = if (scalePct < 100) {
            "adb shell cmd game mode intervention $pkg --downscale $formattedFactor --fps ${profile.targetFps} && adb shell cmd game set --mode 2 $pkg"
        } else {
            "adb shell cmd game reset $pkg"
        }

        return PotatoDownscaleReport(
            packageName = pkg,
            gameName = profile.displayName,
            scalePercent = scalePct,
            downscaleFactor = factor,
            nativeWidth = nativeW,
            nativeHeight = nativeH,
            targetWidth = targetW,
            targetHeight = targetH,
            gpuLoadReductionPercent = gpuSavedPct,
            appliedViaRootOrShell = false,
            appliedAnimatorZero = false,
            adbCommand = adbCmd
        )
    }

    suspend fun applyPotatoGfxForGame(profile: GameProfileEntity): PotatoDownscaleReport =
        withContext(Dispatchers.IO) {
            val base = buildReport(profile)
            val scalePct = base.scalePercent
            val formattedFactor = String.format(Locale.US, "%.2f", base.downscaleFactor)
            val pkg = profile.packageName

            var shellApplied = false
            if (scalePct < 100) {
                val cmdList = listOf(
                    "cmd game mode intervention $pkg --downscale $formattedFactor --fps ${profile.targetFps}",
                    "cmd game set --mode 2 $pkg",
                    "device_config put game_overlay $pkg mode=2,downscaleFactor=$formattedFactor,fps=${profile.targetFps}:mode=3,downscaleFactor=$formattedFactor,fps=${profile.targetFps}"
                )
                shellApplied = tryExecuteCommands(cmdList)
                if (shellApplied) {
                    prefs.edit().putString(KEY_LAST_DOWNSCALED_PKG, pkg).apply()
                }
            } else {
                val resetCmds = listOf(
                    "cmd game reset $pkg",
                    "device_config delete game_overlay $pkg"
                )
                shellApplied = tryExecuteCommands(resetCmds)
            }

            var animatorApplied = false
            if (isPotatoModeProfile(profile) && Settings.System.canWrite(context)) {
                animatorApplied = setZeroAnimatorScale(true)
            }

            base.copy(
                appliedViaRootOrShell = shellApplied,
                appliedAnimatorZero = animatorApplied
            )
        }

    suspend fun restoreNormalGfx() = withContext(Dispatchers.IO) {
        setZeroAnimatorScale(false)
        val lastPkg = prefs.getString(KEY_LAST_DOWNSCALED_PKG, null)
        if (!lastPkg.isNullOrBlank()) {
            tryExecuteCommands(
                listOf(
                    "cmd game reset $lastPkg"
                )
            )
            prefs.edit().remove(KEY_LAST_DOWNSCALED_PKG).apply()
        }
    }

    fun copyAdbDownscaleCommand(profile: GameProfileEntity): String {
        val report = buildReport(profile)
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("LunBooster Potato GFX Command", report.adbCommand))
        return report.adbCommand
    }

    fun copyAdbResetCommand(packageName: String): String {
        val resetCmd = "adb shell cmd game reset $packageName && adb shell device_config delete game_overlay $packageName"
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("LunBooster Reset GFX Command", resetCmd))
        return resetCmd
    }

    private fun setZeroAnimatorScale(enableZero: Boolean): Boolean {
        if (!Settings.System.canWrite(context)) return false
        return runCatching {
            val cr = context.contentResolver
            if (enableZero) {
                if (!prefs.getBoolean(KEY_ANIMATOR_SAVED, false)) {
                    val prev = runCatching {
                        Settings.System.getFloat(cr, Settings.Global.ANIMATOR_DURATION_SCALE)
                    }.getOrDefault(1.0f)
                    prefs.edit()
                        .putBoolean(KEY_ANIMATOR_SAVED, true)
                        .putFloat(KEY_PREV_ANIMATOR_SCALE, prev)
                        .apply()
                }
                Settings.System.putFloat(cr, Settings.Global.ANIMATOR_DURATION_SCALE, 0.0f)
                Settings.System.putFloat(cr, Settings.Global.TRANSITION_ANIMATION_SCALE, 0.0f)
                Settings.System.putFloat(cr, Settings.Global.WINDOW_ANIMATION_SCALE, 0.0f)
            } else if (prefs.getBoolean(KEY_ANIMATOR_SAVED, false)) {
                val prev = prefs.getFloat(KEY_PREV_ANIMATOR_SCALE, 1.0f)
                Settings.System.putFloat(cr, Settings.Global.ANIMATOR_DURATION_SCALE, prev)
                Settings.System.putFloat(cr, Settings.Global.TRANSITION_ANIMATION_SCALE, prev)
                Settings.System.putFloat(cr, Settings.Global.WINDOW_ANIMATION_SCALE, prev)
                prefs.edit()
                    .remove(KEY_ANIMATOR_SAVED)
                    .remove(KEY_PREV_ANIMATOR_SCALE)
                    .apply()
            }
            true
        }.getOrDefault(false)
    }

    private fun tryExecuteCommands(commands: List<String>): Boolean {
        val joined = commands.joinToString(" ; ")
        // 1. Try direct shell execution (works if app has shell/system privileges)
        val directSuccess = runCatching {
            val proc = Runtime.getRuntime().exec(arrayOf("sh", "-c", joined))
            val code = proc.waitFor()
            code == 0
        }.getOrDefault(false)
        if (directSuccess) return true

        // 2. Try root (su) if the user's potato phone is rooted
        val rootSuccess = runCatching {
            val proc = Runtime.getRuntime().exec(arrayOf("su", "-c", joined))
            BufferedReader(InputStreamReader(proc.inputStream)).use { it.readText() }
            val code = proc.waitFor()
            code == 0
        }.getOrDefault(false)
        return rootSuccess
    }
}

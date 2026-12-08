package com.jochris.lunbooster.system

import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import com.jochris.lunbooster.R
import com.jochris.lunbooster.data.local.BoostSessionLogEntity
import com.jochris.lunbooster.data.local.LunBoosterDatabase
import com.jochris.lunbooster.widget.LunBoosterWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LunBoosterTileService : TileService() {

    private val tileScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onStartListening() {
        super.onStartListening()
        refreshTileState()
    }

    override fun onClick() {
        super.onClick()
        val appContext = applicationContext
        val telemetry = SystemTelemetryEngine(appContext)
        val boostEngine = BoostAndFocusEngine(appContext, telemetry)
        val db = LunBoosterDatabase.getInstance(appContext)

        tileScope.launch {
            val result = boostEngine.performBoost(cleanCache = true)
            withContext(Dispatchers.IO) {
                db.boostSessionLogDao().insertLog(
                    BoostSessionLogEntity(
                        ramFreedMb = result.ramFreedMb,
                        cacheCleanedMb = result.cacheCleanedMb,
                        temperatureBeforeC = result.tempBeforeC,
                        temperatureAfterC = result.tempAfterC,
                        triggerSource = "QuickTile"
                    )
                )
            }
            if (Settings.canDrawOverlays(appContext) && !FloatingBoosterService.isRunning.value) {
                FloatingBoosterService.start(appContext)
            }
            LunBoosterWidgetProvider.requestRefreshAll(appContext)
            Toast.makeText(
                appContext,
                appContext.getString(R.string.quick_tile_boost_toast, result.ramFreedMb),
                Toast.LENGTH_SHORT
            ).show()
            refreshTileState()
        }
    }

    private fun refreshTileState() {
        val tile = qsTile ?: return
        val overlayActive = FloatingBoosterService.isRunning.value
        tile.label = getString(R.string.quick_tile_label)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (overlayActive) {
                getString(R.string.quick_tile_subtitle_active)
            } else {
                getString(R.string.quick_tile_subtitle_idle)
            }
        }
        tile.state = if (overlayActive) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.updateTile()
    }

    override fun onDestroy() {
        tileScope.cancel()
        super.onDestroy()
    }
}


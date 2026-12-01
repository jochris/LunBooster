package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.data.local.BoostSessionLogEntity
import com.example.data.local.LunBoosterDatabase
import com.example.system.BoostAndFocusEngine
import com.example.system.SystemTelemetryEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class LunBoosterWidgetProvider : AppWidgetProvider() {

    companion object {
        const val ACTION_QUICK_BOOST = "com.example.ACTION_WIDGET_QUICK_BOOST"

        fun requestRefreshAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, LunBoosterWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            if (ids.isEmpty()) return
            ids.forEach { widgetId ->
                updateSingleWidget(context, manager, widgetId, statusOverride = null)
            }
        }

        private fun updateSingleWidget(
            context: Context,
            manager: AppWidgetManager,
            appWidgetId: Int,
            statusOverride: String?
        ) {
            val telemetry = SystemTelemetryEngine(context).captureSnapshot()
            val views = RemoteViews(context.packageName, R.layout.widget_lunbooster)

            views.setTextViewText(R.id.widget_ram_value, "${telemetry.ramPercent}%")
            views.setTextViewText(
                R.id.widget_temp_value,
                String.format("%.1f°C", telemetry.temperatureCelsius)
            )
            views.setTextViewText(R.id.widget_bat_value, "${telemetry.batteryPercent}%")
            views.setTextViewText(
                R.id.widget_status,
                statusOverride ?: context.getString(R.string.widget_ready)
            )

            // Open LunBooster on widget root tap
            val openAppPending = PendingIntent.getActivity(
                context,
                appWidgetId,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, openAppPending)

            // 1-tap Quick Boost action directly from home screen
            val boostPending = PendingIntent.getBroadcast(
                context,
                appWidgetId + 1000,
                Intent(context, LunBoosterWidgetProvider::class.java).apply {
                    action = ACTION_QUICK_BOOST
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_boost_button, boostPending)

            manager.updateAppWidget(appWidgetId, views)
        }
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        appWidgetIds.forEach { widgetId ->
            updateSingleWidget(context, appWidgetManager, widgetId, statusOverride = null)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_QUICK_BOOST) {
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val telemetryEngine = SystemTelemetryEngine(context.applicationContext)
                    val boostEngine = BoostAndFocusEngine(context.applicationContext, telemetryEngine)
                    val result = boostEngine.performBoost(cleanCache = true)

                    LunBoosterDatabase.getInstance(context.applicationContext)
                        .boostSessionLogDao()
                        .insertLog(
                            BoostSessionLogEntity(
                                ramFreedMb = result.ramFreedMb,
                                cacheCleanedMb = result.cacheCleanedMb,
                                temperatureBeforeC = result.tempBeforeC,
                                temperatureAfterC = result.tempAfterC,
                                triggerSource = "Widget"
                            )
                        )

                    val manager = AppWidgetManager.getInstance(context)
                    val ids = manager.getAppWidgetIds(
                        ComponentName(context, LunBoosterWidgetProvider::class.java)
                    )
                    val msg = context.getString(R.string.overlay_boost_done, result.ramFreedMb)
                    ids.forEach { id ->
                        updateSingleWidget(context, manager, id, statusOverride = msg)
                    }
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }
}

package com.jochris.lunbooster.system

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.jochris.lunbooster.MainActivity
import com.jochris.lunbooster.R

class ThermalAlertNotifier(private val context: Context) {

    companion object {
        const val CHANNEL_THERMAL_ID = "lunbooster_thermal_alerts"
        const val CHANNEL_OVERLAY_ID = "lunbooster_floating_panel"
        const val CHANNEL_UPDATE_ID = "lunbooster_app_updates"
        const val CHANNEL_ANNOUNCEMENT_ID = "lunbooster_announcements"
        const val CHANNEL_WATCHER_ID = "lunbooster_game_watcher"
        const val THERMAL_NOTIFICATION_ID = 4101
        const val UPDATE_NOTIFICATION_ID = 4102
        const val ANNOUNCEMENT_BASE_NOTIFICATION_ID = 4200
        private const val COOLDOWN_MS = 5 * 60 * 1000L
    }

    @Volatile
    private var lastAlertTimestampMs: Long = 0L

    fun ensureChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            val thermalChannel = NotificationChannel(
                CHANNEL_THERMAL_ID,
                context.getString(R.string.channel_thermal_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.channel_thermal_desc)
            }

            val overlayChannel = NotificationChannel(
                CHANNEL_OVERLAY_ID,
                context.getString(R.string.channel_overlay_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.channel_overlay_desc)
                setShowBadge(false)
            }

            val updateChannel = NotificationChannel(
                CHANNEL_UPDATE_ID,
                context.getString(R.string.channel_update_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.channel_update_desc)
            }

            val announcementChannel = NotificationChannel(
                CHANNEL_ANNOUNCEMENT_ID,
                context.getString(R.string.channel_announcement_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.channel_announcement_desc)
            }

            val watcherChannel = NotificationChannel(
                CHANNEL_WATCHER_ID,
                context.getString(R.string.channel_watcher_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.channel_watcher_desc)
                setShowBadge(false)
            }

            manager.createNotificationChannel(thermalChannel)
            manager.createNotificationChannel(overlayChannel)
            manager.createNotificationChannel(updateChannel)
            manager.createNotificationChannel(announcementChannel)
            manager.createNotificationChannel(watcherChannel)
        }
    }

    fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun evaluateAndNotify(currentTempC: Float, thresholdC: Float, enabled: Boolean) {
        if (!enabled || currentTempC < thresholdC) return
        if (!hasNotificationPermission()) return

        val now = System.currentTimeMillis()
        if (now - lastAlertTimestampMs < COOLDOWN_MS) return
        lastAlertTimestampMs = now

        ensureChannels()

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            THERMAL_NOTIFICATION_ID,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_THERMAL_ID)
            .setSmallIcon(R.drawable.ic_lun_bolt)
            .setContentTitle(context.getString(R.string.thermal_notif_title, currentTempC))
            .setContentText(context.getString(R.string.thermal_notif_body, thresholdC))
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(context.getString(R.string.thermal_notif_body, thresholdC))
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(THERMAL_NOTIFICATION_ID, notification)
        }
    }
}


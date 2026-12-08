package com.jochris.lunbooster.system

import com.jochris.lunbooster.data.local.UserPreferencesRepository
import com.jochris.lunbooster.data.model.RemoteNotice
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class LunBoosterMessagingService : FirebaseMessagingService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)

        val data = remoteMessage.data
        val rawNoticeId = data["notice_id"]?.trim()
            .takeUnless { it.isNullOrBlank() }
            ?: data["id"]?.trim().orEmpty()

        val type = data["type"]?.trim()?.lowercase(Locale.ROOT)
            .takeUnless { it.isNullOrBlank() }
            ?: "announcement"

        val title = data["title"]?.trim()
            .takeUnless { it.isNullOrBlank() }
            ?: remoteMessage.notification?.title?.trim().orEmpty()

        val message = data["message"]?.trim()
            .takeUnless { it.isNullOrBlank() }
            ?: remoteMessage.notification?.body?.trim().orEmpty()

        if (title.isBlank() && message.isBlank()) return

        val actionLabel = data["action_label"]?.trim()?.takeIf { it.isNotBlank() }
        val actionUrl = data["action_url"]?.trim()?.takeIf { it.isNotBlank() }

        val effectiveId = rawNoticeId.ifBlank {
            remoteMessage.messageId?.trim().takeUnless { it.isNullOrBlank() }
                ?: "fcm_${System.currentTimeMillis()}"
        }

        val thermalNotifier = ThermalAlertNotifier(applicationContext)
        thermalNotifier.ensureChannels()

        val appUpdateManager = AppUpdateManager(applicationContext, thermalNotifier)
        val notice = RemoteNotice(
            id = effectiveId,
            type = type,
            title = title,
            message = message,
            actionLabel = actionLabel,
            actionUrl = actionUrl,
            notify = true
        )

        appUpdateManager.sendNoticeNotification(notice)

        if (rawNoticeId.isNotBlank()) {
            serviceScope.launch {
                runCatching {
                    UserPreferencesRepository(applicationContext).addNotifiedNoticeId(rawNoticeId)
                }
            }
        }
    }

    override fun onNewToken(token: String) {
        super.onNewToken(token)
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }
}


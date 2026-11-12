package com.aura.ai.communications

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat

class CommunicationNotificationListener : NotificationListenerService() {
    private val store by lazy { CommunicationPreviewStore(this) }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        runCatching {
            val notification = sbn.notification ?: return
            if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
            val extras = notification.extras
            val messages = NotificationCompat.MessagingStyle
                .extractMessagingStyleFromNotification(notification)
                ?.messages
            val latestMessage = messages?.lastOrNull()
            val isCommunication = notification.category == Notification.CATEGORY_MESSAGE ||
                notification.category == Notification.CATEGORY_EMAIL || latestMessage != null
            if (!isCommunication) return

            val sender = latestMessage?.sender?.toString().orEmpty()
            val body = latestMessage?.text?.toString()?.takeIf(String::isNotBlank)
                ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.takeIf(String::isNotBlank)
                ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
            if (body.isBlank()) return
            val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
            val appName = runCatching {
                packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString()
            }.getOrDefault(sbn.packageName)
            store.save(
                CommunicationPreview(
                    notificationKey = sbn.key,
                    appName = appName,
                    sender = sender,
                    title = title,
                    body = body,
                    timestamp = sbn.postTime,
                ),
            )
        }
    }
}

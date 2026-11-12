package com.aura.ai.voice

import android.app.PendingIntent
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.aura.ai.MainActivity
import com.aura.ai.T1000Application

/** Quietly tells the user to reopen Aura when Android cannot legally start its microphone service. */
internal object WakeWordResumeNotifier {
    fun show(context: Context, message: String, title: String = "Resume hands-free listening") {
        val appContext = context.applicationContext
        val notifications = NotificationManagerCompat.from(appContext)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return
        if (!runCatching { notifications.areNotificationsEnabled() }.getOrDefault(false)) return

        val launchApp = Intent(appContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val contentIntent = PendingIntent.getActivity(
            appContext,
            WAKE_WORD_RESUME_NOTIFICATION_ID,
            launchApp,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(appContext, T1000Application.CHANNEL_WAKE)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(title)
            .setContentText(message)
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .build()
        runCatching { notifications.notify(WAKE_WORD_RESUME_NOTIFICATION_ID, notification) }
    }

    fun cancel(context: Context) {
        runCatching {
            NotificationManagerCompat.from(context.applicationContext)
                .cancel(WAKE_WORD_RESUME_NOTIFICATION_ID)
        }
    }
}

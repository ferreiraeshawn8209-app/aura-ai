package com.aura.ai.research

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.aura.ai.MainActivity
import com.aura.ai.R
import com.aura.ai.T1000Application
import com.aura.ai.data.local.entity.ResearchReportEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ResearchUpdateNotifier @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    internal fun showDailyUpdate(result: ResearchBatchResult) {
        val message = ResearchNotificationPolicy.message(result) ?: return
        showNotification(message, "Aura's daily update")
    }

    internal fun showGoalUpdate(report: ResearchReportEntity?) {
        report ?: return
        val message = ResearchNotificationPolicy.goalMessage(report) ?: return
        showNotification(message, "Aura's research update", tag = "aura-research-report-${report.id}")
    }

    private fun showNotification(message: String, title: String, tag: String? = null) {
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return

        val openAura = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, T1000Application.CHANNEL_RESEARCH)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setContentIntent(openAura)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        runCatching {
            if (tag == null) manager.notify(NOTIFICATION_ID, notification)
            else manager.notify(tag, NOTIFICATION_ID, notification)
        }
    }

    companion object {
        private const val NOTIFICATION_ID = 0xA0EA
    }
}

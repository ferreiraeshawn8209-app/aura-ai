package com.aura.ai.agent.tool

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.aura.ai.T1000Application
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ReminderScheduler @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    fun schedule(title: String, seconds: Int): UUID {
        requireNotificationsEnabled()
        val id = UUID.randomUUID()
        val request = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInputData(
                Data.Builder()
                    .putString(ReminderWorker.INPUT_TITLE, title)
                    .putString(ReminderWorker.INPUT_ID, id.toString())
                    .build(),
            )
            .setInitialDelay(seconds.toLong(), TimeUnit.SECONDS)
            .addTag(TAG)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "$WORK_PREFIX$id",
            ExistingWorkPolicy.REPLACE,
            request,
        )
        return id
    }

    private fun requireNotificationsEnabled() {
        val notificationsAllowed = NotificationManagerCompat.from(context).areNotificationsEnabled()
        val runtimePermissionGranted = Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        val channelEnabled = Build.VERSION.SDK_INT < 26 ||
            context.getSystemService(android.app.NotificationManager::class.java)
                ?.getNotificationChannel(T1000Application.CHANNEL_REMINDERS)
                ?.importance != android.app.NotificationManager.IMPORTANCE_NONE
        check(notificationsAllowed && runtimePermissionGranted && channelEnabled) {
            "Aura reminder notifications are off. Open More > Settings, enable reminder notifications, then try again."
        }
    }

    companion object {
        const val TAG = "aura-reminder"
        private const val WORK_PREFIX = "aura-reminder-"
    }
}

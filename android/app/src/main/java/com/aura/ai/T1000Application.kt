package com.aura.ai

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class T1000Application : Application(), Configuration.Provider {
    @Inject lateinit var workerFactory: HiltWorkerFactory

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_WAKE,
                "Wake Word Listener",
                NotificationManager.IMPORTANCE_LOW,
            )
            val reminderChannel = NotificationChannel(
                CHANNEL_REMINDERS,
                "Aura reminders",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Notifications for reminders scheduled in Aura"
            }
            val researchChannel = NotificationChannel(
                CHANNEL_RESEARCH,
                "Aura daily updates",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Quiet notices when daily research and website SEO reports are ready"
                setSound(null, null)
                enableVibration(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannels(listOf(channel, reminderChannel, researchChannel))
        }
    }

    companion object {
        const val CHANNEL_WAKE = "wake_word_channel"
        const val CHANNEL_REMINDERS = "aura_reminders"
        const val CHANNEL_RESEARCH = "aura_research_updates"
    }
}

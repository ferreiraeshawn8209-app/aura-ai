package com.aura.ai.voice

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.UserManager
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.aura.ai.data.settings.WAKE_WORD_ENABLED_KEY
import com.aura.ai.data.settings.WakeWordOptInMirror
import com.aura.ai.data.settings.WakeWordOptInPolicy
import com.aura.ai.data.settings.dataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Prompts the user to resume wake listening after reboot; Android forbids starting the mic service here. */
class WakeWordBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val reason = when (intent?.action) {
            Intent.ACTION_BOOT_COMPLETED -> WakeWordResumeReason.PHONE_RESTART
            Intent.ACTION_MY_PACKAGE_REPLACED -> WakeWordResumeReason.APP_UPDATED
            else -> return
        }
        Log.i(TAG, "Received hands-free resume event: $reason")

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val userUnlocked = runCatching {
                    appContext.getSystemService(UserManager::class.java)?.isUserUnlocked
                }.getOrNull() == true
                val deviceProtectedSetting = runCatching {
                    WakeWordOptInMirror.isEnabled(appContext)
                }.onFailure { Log.e(TAG, "Could not read the device-protected hands-free opt-in", it) }
                    .getOrDefault(false)
                val credentialStoredSetting = if (userUnlocked) {
                    runCatching { appContext.dataStore.data.first()[WAKE_WORD_ENABLED_KEY] }
                        .onFailure { Log.e(TAG, "Could not read the saved hands-free setting", it) }
                        .getOrNull()
                } else {
                    null
                }
                val wakeWordEnabled = WakeWordOptInPolicy.resolve(
                    userUnlocked = userUnlocked,
                    credentialStoredSetting = credentialStoredSetting,
                    deviceProtectedSetting = deviceProtectedSetting,
                )
                if (userUnlocked && credentialStoredSetting != null &&
                    !WakeWordOptInMirror.write(appContext, credentialStoredSetting)
                ) {
                    Log.w(TAG, "Could not mirror the saved hands-free opt-in to device-protected storage")
                }
                val notifications = NotificationManagerCompat.from(appContext)
                val notificationsEnabled = runCatching { notifications.areNotificationsEnabled() }
                    .onFailure { Log.e(TAG, "Could not read notification permission state", it) }
                    .getOrDefault(false)
                if (!WakeWordBootPolicy.shouldNotify(wakeWordEnabled, notificationsEnabled)) {
                    Log.i(TAG, "Resume prompt skipped: handsFree=$wakeWordEnabled notifications=$notificationsEnabled")
                    return@launch
                }

                val microphoneGranted = ContextCompat.checkSelfPermission(
                    appContext,
                    Manifest.permission.RECORD_AUDIO,
                ) == PackageManager.PERMISSION_GRANTED
                WakeWordResumeNotifier.show(
                    context = appContext,
                    title = if (microphoneGranted) "Resume hands-free listening" else "Restore Aura microphone access",
                    message = WakeWordBootPolicy.resumeMessage(reason, microphoneGranted),
                )
                Log.i(TAG, "Posted hands-free resume notification")
            } finally {
                pendingResult.finish()
            }
        }
    }

    private companion object {
        const val TAG = "WakeWordBootReceiver"
    }
}

internal object WakeWordBootPolicy {
    fun shouldNotify(wakeWordEnabled: Boolean, notificationsEnabled: Boolean): Boolean =
        wakeWordEnabled && notificationsEnabled

    fun resumeMessage(reason: WakeWordResumeReason, microphoneGranted: Boolean): String = when {
        !microphoneGranted -> "Tap Aura, then allow microphone access to use the wake phrase again."
        reason == WakeWordResumeReason.APP_UPDATED -> "Tap to resume Yo, yo, yo after Aura updated."
        else -> "Tap to resume Yo, yo, yo after your phone restarted."
    }
}

internal enum class WakeWordResumeReason {
    PHONE_RESTART,
    APP_UPDATED,
}

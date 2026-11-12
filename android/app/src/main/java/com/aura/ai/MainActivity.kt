package com.aura.ai

import android.Manifest
import android.app.KeyguardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.aura.ai.data.settings.SettingsRepository
import com.aura.ai.data.settings.WakeWordOptInMirror
import com.aura.ai.research.DefaultDailyResearchGoalsBootstrapper
import com.aura.ai.ui.T1000App
import com.aura.ai.ui.theme.T1000Theme
import com.aura.ai.voice.WakeWordService
import com.aura.ai.voice.WakeWordStartup
import com.aura.ai.voice.WakeWordResumeNotifier
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var dailyResearchGoalsBootstrapper: DefaultDailyResearchGoalsBootstrapper

    private val wakeRequests = MutableStateFlow(0)
    private val wakeCommand = MutableStateFlow<String?>(null)
    private var wakeResumeCheckJob: Job? = null
    private var dailyResearchGoalsBootstrapJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        consumeWakeRequest(intent)
        setContent {
            val wakeRequest by wakeRequests.collectAsStateWithLifecycle()
            val command by wakeCommand.collectAsStateWithLifecycle()
            T1000Theme { T1000App(wakeRequest, command) }
        }
    }

    override fun onResume() {
        super.onResume()
        checkWhetherWakeListenerCanResume()
    }

    /**
     * An activity opened from Aura's resume notification can reach RESUMED
     * behind the keyguard. Android will not start a microphone FGS from that
     * obscured activity, and unlocking does not always deliver another
     * onResume(). Window focus is the reliable point to retry after unlock.
     */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) checkWhetherWakeListenerCanResume()
    }

    private fun checkWhetherWakeListenerCanResume() {
        if (isFinishing || isDestroyed) return
        wakeResumeCheckJob?.cancel()
        wakeResumeCheckJob = lifecycleScope.launch {
            val savedWakeWordEnabled = runCatching { settings.settings.first().wakeWordEnabled }.getOrNull()
            if (savedWakeWordEnabled != null) {
                withContext(Dispatchers.IO) {
                    WakeWordOptInMirror.write(this@MainActivity, savedWakeWordEnabled)
                }
            }
            val wakeWordEnabled = savedWakeWordEnabled ?: false
            val microphonePermissionGranted = ContextCompat.checkSelfPermission(
                this@MainActivity,
                Manifest.permission.RECORD_AUDIO,
            ) == PackageManager.PERMISSION_GRANTED
            // RESUMED alone is insufficient when the activity is behind the
            // lock screen. Require both a focused window and an unlocked user.
            val activityVisible = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
                hasWindowFocus() &&
                getSystemService(KeyguardManager::class.java)?.isKeyguardLocked != true
            if (activityVisible && dailyResearchGoalsBootstrapJob?.isActive != true) {
                dailyResearchGoalsBootstrapJob = lifecycleScope.launch {
                    runCatching { withContext(Dispatchers.IO) { dailyResearchGoalsBootstrapper.ensureSeeded() } }
                        .onFailure { Log.w(TAG, "Could not set up Aura's daily research tasks", it) }
                }
            }
            if (WakeWordStartup.shouldStart(wakeWordEnabled, microphonePermissionGranted, activityVisible)) {
                runCatching { WakeWordService.start(this@MainActivity) }
                    .onFailure {
                        Toast.makeText(
                            this@MainActivity,
                            "Could not restore wake listening. Open Settings to restart it.",
                            Toast.LENGTH_LONG,
                        ).show()
                    }
            } else if (wakeWordEnabled && microphonePermissionGranted && !activityVisible) {
                showWakeResumeNotification()
            }
        }
    }

    private fun showWakeResumeNotification() {
        WakeWordResumeNotifier.show(
            this,
            "Unlock your phone, then tap this notification to open Aura and resume Yo, yo, yo.",
        )
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeWakeRequest(intent)
    }

    private fun consumeWakeRequest(intent: Intent?) {
        intent?.let { launchIntent ->
            if (launchIntent.getBooleanExtra(WakeWordService.EXTRA_WOKEN, false)) {
                wakeCommand.value = launchIntent.getStringExtra(WakeWordService.EXTRA_COMMAND)
                wakeRequests.value += 1
                launchIntent.removeExtra(WakeWordService.EXTRA_WOKEN)
                launchIntent.removeExtra(WakeWordService.EXTRA_COMMAND)
            }
        }
    }

    private companion object {
        const val TAG = "MainActivity"
    }
}

package com.aura.ai.voice

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioRecord
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.media.audiofx.AcousticEchoCanceler
import android.os.Build
import android.os.IBinder
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import org.vosk.android.RecognitionListener
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.aura.ai.MainActivity
import com.aura.ai.R
import com.aura.ai.T1000Application
import com.aura.ai.agent.AgentEvent
import com.aura.ai.agent.AgentOrchestrator
import com.aura.ai.agent.ClockCommandRouter
import com.aura.ai.agent.FastVoiceCommandRouter
import com.aura.ai.agent.MemoryTeachingCommand
import com.aura.ai.agent.SimpleArithmeticCommandRouter
import com.aura.ai.voice.wake.WakePhraseResult
import com.aura.ai.voice.wake.WakePhraseSession
import com.aura.ai.voice.wake.WakePhraseMatcher
import com.aura.ai.voice.wake.WakeWordBargeInPolicy
import com.aura.ai.voice.wake.WakeWordSpeechPolicy
import com.aura.ai.voice.state.VoiceState
import com.aura.ai.voice.state.VoiceStateManager
import com.aura.ai.data.local.dao.MessageDao
import com.aura.ai.data.local.entity.MessageEntity
import com.aura.ai.data.local.entity.MessageContextPolicy
import com.aura.ai.data.local.entity.MessageRole
import com.aura.ai.data.settings.SettingsRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.SpeechService
import org.vosk.android.StorageService
import org.json.JSONObject
import javax.inject.Inject

private data class QueuedVoiceSpeech(
    val text: String,
    val isFinalReply: Boolean,
    val completion: CompletableDeferred<Boolean>? = null,
)

/** Continuous offline microphone recognition; no platform recognizer restart tones. */
@AndroidEntryPoint
class WakeWordService : Service() {

    @Inject lateinit var orchestrator: AgentOrchestrator
    @Inject lateinit var messages: MessageDao
    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var speaker: Speaker
    @Inject lateinit var speechToText: SpeechToText
    @Inject lateinit var voiceStateManager: VoiceStateManager

    private var recognizer: Recognizer? = null
    private var speechService: SpeechService? = null
    private var acousticEchoCanceler: AcousticEchoCanceler? = null
    private var microphoneAudioSessionId: Int? = null
    private var microphoneCaptureSilenced = false
    private var recordingConfigurationCallback: AudioManager.AudioRecordingCallback? = null
    private var recordingConfigurationCallbackRegistered = false
    private var microphoneCaptureRecoveryCallback: Runnable? = null
    private var captureCpuWakeLock: PowerManager.WakeLock? = null
    private var captureCpuWakeLockRenewalCallback: Runnable? = null
    private var voiceSetupReady = false
    private var model: Model? = null
    private var loadingModel = false
    private var destroyed = false
    private var listening = false
    private var stopRequestedAfterCurrentTurn = false
    private var wakeMicrophoneCaptureHeld = false
    private var sessionId = 0
    private val wakePhraseSession = WakePhraseSession()
    private val bargeInPartialPolicy = WakeWordBargeInPolicy()
    private val retryPolicy = WakeWordRetryPolicy(INITIAL_RESTART_DELAY_MS, MAX_RESTART_DELAY_MS)
    private var commandJob: Job? = null
    private var commandRecognitionJob: Job? = null
    private var wakeAcknowledgementJob: Job? = null
    private var commandCaptureError: String? = null
    private var voiceReplyFailureMessage: String? = null
    private var lastLoggedWakePartialSessionId = -1
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var stableListeningCallback: Runnable? = null
    private var restartCallback: Runnable? = null
    private var awaitingCommandCallback: Runnable? = null
    private var conversationIdleCallback: Runnable? = null
    @Volatile private var responsePlaybackActive = false
    @Volatile private var responsePlaybackIsFinalReply = false
    @Volatile private var responseSpeechPausedForBargeIn = false
    @Volatile private var pendingBargeInCommand: String? = null
    private var pendingBargeInDecision: CompletableDeferred<Boolean>? = null
    private var pendingWakeAcknowledgementCommandPrefix = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        voiceStateManager.clearTranscriptPreview()
        voiceStateManager.clearError()
        voiceStateManager.transitionTo(VoiceState.STARTING)
        val foregroundStarted = runCatching {
            startQuietForeground(buildNotification("Starting quiet hands-free listening…"))
        }.onFailure { error ->
            Log.e(TAG, "Android did not allow Aura to start its microphone service in the background", error)
            voiceStateManager.showError(
                error.message?.let { "Android could not start the microphone service: $it" }
                    ?: "Android could not start the microphone service. Open Aura and try again.",
            )
            voiceStateManager.transitionTo(VoiceState.ERROR)
            WakeWordResumeNotifier.show(
                this,
                "Tap Aura to resume the Yo, yo, yo wake phrase. Android could not start the microphone in the background.",
            )
        }.isSuccess
        if (!foregroundStarted) {
            stopSelf()
            return
        }
        serviceScope.launch {
            val voiceSettings = try {
                settings.settings.first()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                voiceStateManager.showError(error.message ?: "Aura couldn't load its hands-free settings.")
                voiceStateManager.transitionTo(VoiceState.ERROR)
                stopSelf()
                return@launch
            }

            val microphoneGranted = checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            if (!WakeWordStartup.shouldStart(voiceSettings.wakeWordEnabled, microphoneGranted)) {
                if (microphoneGranted) {
                    voiceStateManager.clearError()
                } else {
                    voiceStateManager.showError("Microphone access is off. Re-enable it in Android app settings.")
                }
                voiceStateManager.transitionTo(VoiceState.INACTIVE)
                updateNotification(
                    if (microphoneGranted) "Hands-free is off. Turn on the wake phrase in Aura settings to listen."
                    else "Microphone access is off. Re-enable it in Android app settings.",
                )
                stopSelf()
                return@launch
            }

            val shouldHoldCpuAwake = WakeWordCpuWakeLockPolicy.shouldHold(
                foregroundServiceStarted = foregroundStarted,
                wakeWordEnabled = voiceSettings.wakeWordEnabled,
                microphonePermissionGranted = microphoneGranted,
            )
            if (!shouldHoldCpuAwake) {
                voiceStateManager.showError("Hands-free needs an active, permission-granted microphone service.")
                voiceStateManager.transitionTo(VoiceState.ERROR)
                stopSelf()
                return@launch
            }
            val wakeLockError = runCatching { acquireCaptureCpuWakeLock() }.exceptionOrNull()
            if (wakeLockError != null) {
                Log.e(TAG, "Aura could not keep the CPU awake for screen-off voice capture", wakeLockError)
                voiceStateManager.showError("Android could not keep Aura awake for screen-off listening. Check battery settings, then try again.")
                voiceStateManager.transitionTo(VoiceState.ERROR)
                updateNotification("Screen-off listening could not start. Check battery settings, then reopen Aura.")
                stopSelf()
                return@launch
            }

            speaker.init()
            speaker.selectVoice(voiceSettings.speechVoiceId)
            speaker.setSpeechRate(voiceSettings.speechRatePercent)
            speaker.setSpeechPitch(voiceSettings.speechPitchPercent)
            voiceSetupReady = true
            if (!destroyed) startRecognizer()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent?.action == ACTION_STOP_AFTER_CURRENT_TURN) {
            stopRequestedAfterCurrentTurn = true
            if (commandJob?.isActive == true) {
                if (voiceSetupReady) stopRecognizer()
            } else {
                stopSelf()
            }
            return START_NOT_STICKY
        }
        // Keep an opted-in foreground listener recoverable if Android kills the
        // app process under memory pressure. Android recreates a sticky service
        // with a null intent; onCreate() re-reads the saved setting and checks
        // RECORD_AUDIO before it opens the microphone. If either check fails,
        // that startup path stops the service. Android's background-start ban
        // does not apply to a system restart of an existing sticky FGS.
        if (voiceSetupReady && !destroyed) {
            if (intent?.action == ACTION_RESUME) {
                stopRequestedAfterCurrentTurn = false
                restartCallback?.let(mainHandler::removeCallbacks)
                restartCallback = null
                retryPolicy.reset()
            }
            mainHandler.post { ensureRecognizerCapture() }
        }
        return START_STICKY
    }

    /** MainActivity calls start again on resume; repair a live service whose recorder stopped silently. */
    private fun ensureRecognizerCapture() {
        if (destroyed || !voiceSetupReady || loadingModel || restartCallback != null) return
        if (!listening) {
            startRecognizer()
            return
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val expectedAudioSessionId = microphoneAudioSessionId ?: return
        val configurations = runCatching {
            getSystemService(AudioManager::class.java)?.activeRecordingConfigurations
        }.getOrNull() ?: return
        if (configurations.none { it.clientAudioSessionId == expectedAudioSessionId }) {
            scheduleMissingMicrophoneCaptureRecovery()
        } else {
            clearMissingMicrophoneCaptureRecovery()
            updateMicrophoneCaptureState(configurations)
        }
    }

    private fun buildNotification(status: String): Notification {
        val tapIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, T1000Application.CHANNEL_WAKE)
        .setContentTitle("Aura hands-free")
        .setContentText(status)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(tapIntent)
            .build()
    }

    private fun startQuietForeground(notification: Notification) {
        WakeWordResumeNotifier.cancel(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun startRecognizer() {
        if (destroyed || listening || loadingModel) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            voiceStateManager.transitionTo(VoiceState.ERROR)
            voiceStateManager.showError("Microphone access is off. Re-enable it in Android app settings.")
            updateNotification("Microphone access is off. Re-enable it in Android app settings.")
            stopSelf()
            return
        }
        val readyModel = model
        if (readyModel == null) {
            loadingModel = true
            updateNotification("Preparing offline voice listening...")
            StorageService.unpack(this, "vosk-model-small-en-us-0.15", "aura-offline-speech",
                { loaded ->
                    loadingModel = false
                    if (destroyed) loaded.close() else {
                        model = loaded
                        startRecognizer()
                    }
                },
                {
                    loadingModel = false
                    if (!destroyed) recoverFromFailure("Offline speech could not load")
                })
            return
        }
        runCatching {
            val next = Recognizer(readyModel, 16000.0f)
            // A South African accent can make the offline model rank a wake
            // homophone below its first transcript. Keep a few alternatives
            // available so standby matching can select the wake candidate.
            next.setMaxAlternatives(WAKE_RECOGNITION_ALTERNATIVES)
            recognizer = next
            val service = SpeechService(next, 16000.0f)
            speechService = service
            listening = true
            val currentSession = ++sessionId
            check(service.startListening(WakeListener(currentSession))) { "Microphone did not start" }
            wakeMicrophoneCaptureHeld = true
            microphoneCaptureLease.captureStarted()
            enableAcousticEchoCancellation(service)
            voiceStateManager.transitionTo(
                if (wakePhraseSession.isAwaitingCommand || wakePhraseSession.isConversationActive) {
                    VoiceState.LISTENING
                } else {
                    VoiceState.STANDBY
                },
            )
            if (commandCaptureError == null) voiceStateManager.clearError()
            scheduleStableListeningReset(currentSession)
            updateNotification(readyListeningStatus())
            monitorMicrophoneCapture()
        }.onFailure { error ->
            val detail = error.message?.takeIf(String::isNotBlank)
            recoverFromFailure(detail?.let { "Microphone unavailable: $it" } ?: "Microphone unavailable")
        }
    }

    private fun acquireCaptureCpuWakeLock() {
        val wakeLock = captureCpuWakeLock ?: run {
            val powerManager = getSystemService(PowerManager::class.java)
                ?: error("Android power management is unavailable")
            powerManager.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "$packageName:WakeWordCapture",
            ).apply { setReferenceCounted(false) }.also { captureCpuWakeLock = it }
        }
        if (!wakeLock.isHeld) wakeLock.acquire(WakeWordCpuWakeLockPolicy.LEASE_DURATION_MS)
        scheduleCaptureCpuWakeLockRenewal()
    }

    private fun scheduleCaptureCpuWakeLockRenewal() {
        captureCpuWakeLockRenewalCallback?.let(mainHandler::removeCallbacks)
        captureCpuWakeLockRenewalCallback = null
        if (!WakeWordCpuWakeLockPolicy.shouldRenew(destroyed, captureCpuWakeLock != null)) return

        val callback = Runnable {
            captureCpuWakeLockRenewalCallback = null
            if (!WakeWordCpuWakeLockPolicy.shouldRenew(destroyed, captureCpuWakeLock != null)) return@Runnable
            try {
                captureCpuWakeLock?.let { wakeLock ->
                    if (wakeLock.isHeld) wakeLock.release()
                }
                acquireCaptureCpuWakeLock()
            } catch (error: Exception) {
                Log.e(TAG, "Aura could not renew the screen-off microphone wake lock", error)
                voiceStateManager.showError("Aura could not keep listening with the screen off. Open Aura and restart hands-free.")
                voiceStateManager.transitionTo(VoiceState.ERROR)
                updateNotification("Screen-off listening stopped. Open Aura to restart hands-free.")
                stopSelf()
            }
        }
        captureCpuWakeLockRenewalCallback = callback
        mainHandler.postDelayed(callback, WakeWordCpuWakeLockPolicy.RENEWAL_INTERVAL_MS)
    }

    private fun releaseCaptureCpuWakeLock() {
        captureCpuWakeLockRenewalCallback?.let(mainHandler::removeCallbacks)
        captureCpuWakeLockRenewalCallback = null
        captureCpuWakeLock?.let { wakeLock ->
            if (wakeLock.isHeld) runCatching { wakeLock.release() }
        }
        captureCpuWakeLock = null
    }

    private fun stopRecognizer() {
        stopMicrophoneCaptureMonitor()
        listening = false
        stableListeningCallback?.let(mainHandler::removeCallbacks)
        stableListeningCallback = null
        sessionId++
        val activeSpeechService = speechService
        speechService = null
        val activeRecognizer = recognizer
        recognizer = null
        try {
            runCatching { activeSpeechService?.cancel() }
            acousticEchoCanceler?.let { effect -> runCatching { effect.release() } }
            acousticEchoCanceler = null
            runCatching { activeSpeechService?.shutdown() }
            runCatching { activeRecognizer?.close() }
        } finally {
            if (wakeMicrophoneCaptureHeld) {
                wakeMicrophoneCaptureHeld = false
                microphoneCaptureLease.captureReleased()
            }
        }
    }

    /**
     * Vosk's current public API exposes its AudioRecord session id. The pinned
     * 0.3.75 AAR predates that getter, so fall back to its private recorder field
     * while keeping reflection failures non-fatal. Word-level echo filtering
     * remains active if this device or Vosk build cannot attach Android AEC.
     */
    private fun enableAcousticEchoCancellation(service: SpeechService) {
        val audioSessionId = runCatching {
            val publicGetter = service.javaClass.methods.firstOrNull {
                it.name == "getAudioSessionId" && it.parameterCount == 0
            }
            (publicGetter?.invoke(service) as? Int) ?: run {
                val recorderField = service.javaClass.getDeclaredField("recorder").apply { isAccessible = true }
                (recorderField.get(service) as? AudioRecord)?.audioSessionId
            }
        }.onFailure { error ->
            Log.w(TAG, "Could not read Vosk's microphone audio session for echo cancellation", error)
        }.getOrNull()

        if (audioSessionId == null || audioSessionId <= 0) {
            Log.w(TAG, "Vosk did not expose a usable microphone session; keeping transcript echo filtering")
            return
        }
        microphoneAudioSessionId = audioSessionId

        val available = runCatching { AcousticEchoCanceler.isAvailable() }.getOrDefault(false)
        if (!available) {
            Log.i(TAG, "Android acoustic echo cancellation is unavailable; keeping transcript echo filtering")
            return
        }

        val effect = runCatching { AcousticEchoCanceler.create(audioSessionId) }
            .onFailure { error -> Log.w(TAG, "Could not attach Android acoustic echo cancellation", error) }
            .getOrNull()
        if (effect == null) {
            Log.w(TAG, "Android did not create acoustic echo cancellation; keeping transcript echo filtering")
            return
        }

        val enabled = runCatching {
            effect.enabled = true
            effect.enabled
        }.onFailure { error ->
            Log.w(TAG, "Android acoustic echo cancellation could not be enabled", error)
        }.getOrDefault(false)

        if (enabled) {
            acousticEchoCanceler?.let { runCatching { it.release() } }
            acousticEchoCanceler = effect
            Log.i(TAG, "Android acoustic echo cancellation enabled for hands-free listening")
        } else {
            runCatching { effect.release() }
            Log.w(TAG, "Android acoustic echo cancellation stayed disabled; keeping transcript echo filtering")
        }
    }

    /** Tell the user when Android has opened Aura's recorder but is silencing its audio. */
    private fun monitorMicrophoneCapture() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || microphoneAudioSessionId == null) return
        val audioManager = getSystemService(AudioManager::class.java) ?: return
        val callback = recordingConfigurationCallback ?: object : AudioManager.AudioRecordingCallback() {
            override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>) {
                updateMicrophoneCaptureState(configs)
            }
        }.also { recordingConfigurationCallback = it }

        runCatching {
            if (!recordingConfigurationCallbackRegistered) {
                audioManager.registerAudioRecordingCallback(callback, mainHandler)
                recordingConfigurationCallbackRegistered = true
            }
            val configurations = audioManager.activeRecordingConfigurations
            Log.i(TAG, "Monitoring Aura microphone session ${microphoneAudioSessionId ?: "unknown"} (${configurations.size} active recorder(s))")
            updateMicrophoneCaptureState(configurations)
        }.onFailure { error ->
            Log.w(TAG, "Could not monitor Android's microphone access state", error)
        }
    }

    private fun updateMicrophoneCaptureState(configurations: List<AudioRecordingConfiguration>) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val sessionId = microphoneAudioSessionId ?: return
        val ownCapture = configurations.firstOrNull { it.clientAudioSessionId == sessionId }
        if (ownCapture == null) {
            scheduleMissingMicrophoneCaptureRecovery()
            return
        }
        clearMissingMicrophoneCaptureRecovery()
        val isSilenced = ownCapture.isClientSilenced
        if (isSilenced == microphoneCaptureSilenced) return

        microphoneCaptureSilenced = isSilenced
        val message = MICROPHONE_SILENCED_MESSAGE
        val waitingForUser = commandJob?.isActive != true &&
            commandRecognitionJob?.isActive != true &&
            wakeAcknowledgementJob?.isActive != true

        if (isSilenced) {
            clearCommandCaptureError()
            voiceStateManager.showError(message)
            if (waitingForUser) voiceStateManager.transitionTo(VoiceState.ERROR)
            updateNotification("Android muted Aura's microphone. Close the other app's voice session.")
            Log.w(TAG, "Android is silencing Aura's wake-word microphone capture")
        } else {
            if (voiceStateManager.errorMessage.value == message) voiceStateManager.clearError()
            if (waitingForUser && voiceStateManager.getCurrentState() == VoiceState.ERROR) {
                voiceStateManager.transitionTo(
                    if (wakePhraseSession.isAwaitingCommand || wakePhraseSession.isConversationActive) {
                        VoiceState.LISTENING
                    } else {
                        VoiceState.STANDBY
                    },
                )
            }
            updateNotification(readyListeningStatus())
            Log.i(TAG, "Android restored Aura's wake-word microphone capture")
        }
    }

    private fun scheduleMissingMicrophoneCaptureRecovery() {
        if (destroyed || !listening || microphoneCaptureRecoveryCallback != null) return
        val expectedSession = sessionId
        val callback = Runnable {
            microphoneCaptureRecoveryCallback = null
            if (destroyed || !listening || expectedSession != sessionId) return@Runnable
            val currentSessionId = microphoneAudioSessionId ?: return@Runnable
            val configurations = runCatching {
                getSystemService(AudioManager::class.java)?.activeRecordingConfigurations
            }.getOrNull() ?: return@Runnable
            val ownCapture = configurations.firstOrNull { it.clientAudioSessionId == currentSessionId }
            if (ownCapture == null) {
                Log.w(TAG, "Aura's microphone recorder disappeared while the listener was active; restarting it")
                recoverFromFailure(
                    "Android stopped Aura's microphone capture",
                    preserveSession = wakePhraseSession.isAwaitingCommand || wakePhraseSession.isConversationActive,
                )
            } else {
                updateMicrophoneCaptureState(configurations)
            }
        }
        microphoneCaptureRecoveryCallback = callback
        mainHandler.postDelayed(callback, MISSING_MICROPHONE_CAPTURE_GRACE_MS)
    }

    private fun clearMissingMicrophoneCaptureRecovery() {
        microphoneCaptureRecoveryCallback?.let(mainHandler::removeCallbacks)
        microphoneCaptureRecoveryCallback = null
    }

    private fun stopMicrophoneCaptureMonitor() {
        clearMissingMicrophoneCaptureRecovery()
        val callback = recordingConfigurationCallback
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && recordingConfigurationCallbackRegistered && callback != null) {
            runCatching { getSystemService(AudioManager::class.java)?.unregisterAudioRecordingCallback(callback) }
                .onFailure { error -> Log.w(TAG, "Could not stop microphone access monitoring", error) }
        }
        recordingConfigurationCallbackRegistered = false
        recordingConfigurationCallback = null
        microphoneAudioSessionId = null
        if (microphoneCaptureSilenced && voiceStateManager.errorMessage.value == MICROPHONE_SILENCED_MESSAGE) {
            voiceStateManager.clearError()
        }
        microphoneCaptureSilenced = false
    }

    private fun scheduleStableListeningReset(expectedSession: Int) {
        stableListeningCallback?.let(mainHandler::removeCallbacks)
        val callback = Runnable {
            if (listening && expectedSession == sessionId) retryPolicy.reset()
        }
        stableListeningCallback = callback
        mainHandler.postDelayed(callback, LISTENING_STABLE_RESET_MS)
    }

    private fun recoverFromFailure(message: String, preserveSession: Boolean = false) {
        if (destroyed) return
        clearCommandCaptureError()
        voiceStateManager.clearTranscriptPreview()
        val delayMs = retryPolicy.nextDelayMs()
        voiceStateManager.showError("$message. Retrying offline listening in ${delayMs / 1_000}s.")
        voiceStateManager.transitionTo(VoiceState.ERROR)
        val sessionStatus = if (preserveSession) " Keeping this voice session active." else ""
        updateNotification("$message.$sessionStatus Retrying offline listening in ${delayMs / 1_000}s.")
        restartSoon(delayMs, resetSession = !preserveSession)
    }

    private fun restartSoon(delayMs: Long = INITIAL_RESTART_DELAY_MS, resetSession: Boolean = true) {
        if (resetSession) {
            wakePhraseSession.reset()
            clearSessionTimeouts()
        }
        restartCallback?.let(mainHandler::removeCallbacks)
        stopRecognizer()
        val callback = Runnable {
            restartCallback = null
            startRecognizer()
        }
        restartCallback = callback
        mainHandler.postDelayed(callback, delayMs)
    }

    private fun clearSessionTimeouts() {
        awaitingCommandCallback?.let(mainHandler::removeCallbacks)
        awaitingCommandCallback = null
        conversationIdleCallback?.let(mainHandler::removeCallbacks)
        conversationIdleCallback = null
    }

    private fun scheduleAwaitingCommandTimeout() {
        awaitingCommandCallback?.let(mainHandler::removeCallbacks)
        val callback = Runnable {
            awaitingCommandCallback = null
            if (wakePhraseSession.isAwaitingCommand) {
                wakePhraseSession.reset()
                clearCommandCaptureError()
                voiceStateManager.clearTranscriptPreview()
                voiceStateManager.transitionTo(VoiceState.STANDBY)
                updateNotification("Ready quietly in the background. Say Yo, yo, yo to start.")
            }
        }
        awaitingCommandCallback = callback
        mainHandler.postDelayed(callback, AWAITING_COMMAND_TIMEOUT_MS)
    }

    private fun scheduleConversationIdleTimeout() {
        conversationIdleCallback?.let(mainHandler::removeCallbacks)
        val callback = Runnable {
            conversationIdleCallback = null
            if (wakePhraseSession.isConversationActive) {
                wakePhraseSession.reset()
                clearCommandCaptureError()
                voiceStateManager.clearTranscriptPreview()
                voiceStateManager.transitionTo(VoiceState.STANDBY)
                updateNotification("Ready quietly in the background. Say Yo, yo, yo to start.")
            }
        }
        conversationIdleCallback = callback
        mainHandler.postDelayed(callback, CONVERSATION_IDLE_TIMEOUT_MS)
    }

    private fun readyListeningStatus(): String {
        if (voiceReplyFailureMessage != null) return "Aura couldn't speak the last reply. Open Aura to read it."
        if (commandCaptureError != null) return "I didn't catch that. Say your request again."
        return when {
            wakePhraseSession.isAwaitingCommand -> "Listening for your request."
            wakePhraseSession.isConversationActive -> "Listening for your next request. Say go to sleep when finished."
            else -> "Ready quietly in the background. Say Yo, yo, yo to start."
        }
    }

    private fun pauseSpeechForBargeIn(partial: String): Boolean {
        if (!bargeInPartialPolicy.canCaptureInterruption(
                finalReplyPlaybackActive = responsePlaybackActive && responsePlaybackIsFinalReply,
                responsePausedForBargeIn = responseSpeechPausedForBargeIn,
            )
        ) return false
        if (!bargeInPartialPolicy.shouldPauseFor(partial, speaker.isLikelySpeechEcho(partial))) return false

        responseSpeechPausedForBargeIn = true
        pendingBargeInDecision = CompletableDeferred()
        responsePlaybackActive = false
        voiceStateManager.showTranscriptPreview(partial)
        voiceStateManager.transitionTo(VoiceState.INTERRUPTED)
        speaker.stop()
        updateNotification("Aura paused to listen. Finish your request.")
        return true
    }

    private fun keepListeningForCommand() {
        voiceStateManager.transitionTo(VoiceState.LISTENING)
        updateNotification("Listening for your request.")
        clearSessionTimeouts()
        if (wakePhraseSession.isAwaitingCommand) scheduleAwaitingCommandTimeout()
    }

    /**
     * Start a fresh system-recognizer session only after Aura has finished its
     * reply. Handing the microphone over from a live Vosk partial can cut off
     * the user's current sentence before Android's recognizer begins listening.
     */
    private fun resumeConversationWithCommandCapture() {
        serviceScope.launch {
            delay(RESUME_LISTENING_DELAY_MS)
            val stillEnabled = runCatching { settings.settings.first().wakeWordEnabled }.getOrDefault(false)
            if (
                !destroyed &&
                stillEnabled &&
                wakePhraseSession.isConversationActive &&
                commandJob?.isActive != true
            ) {
                Log.i(TAG, "Starting fresh speech capture for the next conversational turn")
                startCommandRecognition()
            } else if (!destroyed && !stillEnabled) {
                stopSelf()
            }
        }
    }

    private fun handleCommand(command: String) {
        if (commandJob?.isActive == true) {
            updateNotification("Aura is still working on the previous request.")
            return
        }
        val normalizedCommand = SimpleArithmeticCommandRouter.normalizeRecognizedRequest(command)
        val fastAnswer = FastVoiceCommandRouter.answer(normalizedCommand)
        val commandStartedAtMs = SystemClock.elapsedRealtime()
        Log.i(TAG, "Voice command accepted (${command.length} characters, fastLocalRoute=${fastAnswer != null})")
        clearVoiceReplyFailure()
        clearCommandCaptureError()
        responseSpeechPausedForBargeIn = false
        bargeInPartialPolicy.reset()
        voiceStateManager.clearTranscriptPreview()
        voiceStateManager.transitionTo(VoiceState.PROCESSING)
        updateNotification("Working on your request…")
        commandJob = serviceScope.launch {
            var response = ""
            var responseFailed = false
            var assistantMessagePersisted = false
            var finalAnswerReceived = false
            var firstAnswerTokenLogged = false
            val responseBuffer = HandsFreeResponseBuffer()
            val speakReply = runCatching { settings.settings.first().voiceRepliesEnabled }.getOrDefault(true)
            Log.i(TAG, "Voice reply output ${if (speakReply) "enabled" else "disabled"}")
            // Keep one queue available even when final voice replies are disabled: a
            // requested action must still speak its pre-action acknowledgement.
            val speechQueue = Channel<QueuedVoiceSpeech>(Channel.UNLIMITED)
            var finalReplySegmentsQueued = 0
            var finalReplySegmentsCompleted = 0
            var speechPlaybackFailed = false
            suspend fun interruptedByConfirmedSpeech(): Boolean {
                if (!responseSpeechPausedForBargeIn) return false
                val decision = pendingBargeInDecision ?: run {
                    responseSpeechPausedForBargeIn = false
                    bargeInPartialPolicy.reset()
                    voiceStateManager.clearTranscriptPreview()
                    return false
                }
                val interrupted = withTimeoutOrNull(BARGE_IN_CONFIRMATION_TIMEOUT_MS) { decision.await() } ?: false
                if (pendingBargeInDecision === decision) pendingBargeInDecision = null
                if (interrupted) return true

                // A final transcript showed that the candidate was Aura's echo
                // or background noise. Replay the segment that was stopped.
                responseSpeechPausedForBargeIn = false
                bargeInPartialPolicy.reset()
                voiceStateManager.clearTranscriptPreview()
                return false
            }
            val speechJob = speechQueue?.let { queue ->
                launch {
                    for (queuedSpeech in queue) {
                        val segment = queuedSpeech.text
                        var utteranceCompleted = false
                        var replaySegment = true
                        var stopPlayback = false
                        while (replaySegment) {
                            replaySegment = false
                            if (interruptedByConfirmedSpeech()) break
                            responsePlaybackIsFinalReply = queuedSpeech.isFinalReply
                            responsePlaybackActive = true
                            if (
                                VoiceReplyAcknowledgementPolicy.shouldListenDuringPlayback(queuedSpeech.isFinalReply) &&
                                !stopRequestedAfterCurrentTurn
                            ) {
                                startRecognizer()
                            }
                            if (responseSpeechPausedForBargeIn) {
                                if (!interruptedByConfirmedSpeech()) replaySegment = true
                                continue
                            }
                            voiceStateManager.transitionTo(VoiceState.SPEAKING)
                            try {
                                var playbackError: String? = null
                                var playbackCompleted = false
                                try {
                                    Log.i(TAG, "Starting voice reply playback (${segment.length} characters)")
                                    playbackCompleted = speaker.speakAndWait(
                                        segment,
                                        timeoutMs = HANDSFREE_REPLY_SPEECH_TIMEOUT_MS,
                                        queue = true,
                                    )
                                    if (playbackCompleted) {
                                        utteranceCompleted = true
                                        if (queuedSpeech.isFinalReply) finalReplySegmentsCompleted++
                                        Log.i(TAG, "Voice reply playback completed")
                                    } else if (!responseSpeechPausedForBargeIn) {
                                        playbackError = speaker.error.value ?: "The phone's speech engine did not complete this reply."
                                        speechPlaybackFailed = true
                                        Log.w(TAG, "Aura's voice playback did not complete")
                                    }
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (error: Exception) {
                                    playbackError = error.message ?: "The phone's speech engine stopped unexpectedly."
                                    speechPlaybackFailed = true
                                    Log.w(TAG, "Aura's voice playback failed; keeping the answer generation active", error)
                                }
                                val playbackFailure = HandsFreeSpeechOutputPolicy.failureMessage(
                                    playbackError ?: speaker.error.value,
                                    playbackCompleted = playbackCompleted,
                                    wasInterrupted = responseSpeechPausedForBargeIn,
                                )
                                if (playbackFailure != null) {
                                    reportVoiceReplyFailure(playbackFailure)
                                    stopPlayback = true
                                    break
                                }
                            } finally {
                                responsePlaybackActive = false
                                responsePlaybackIsFinalReply = false
                                if (!responseSpeechPausedForBargeIn) {
                                    voiceStateManager.transitionTo(VoiceState.PROCESSING)
                                }
                                if (
                                    !queuedSpeech.isFinalReply &&
                                    !responseSpeechPausedForBargeIn &&
                                    !stopRequestedAfterCurrentTurn
                                ) {
                                    Log.i(TAG, "Resuming microphone after acknowledgement playback")
                                    startRecognizer()
                                }
                            }
                            if (responseSpeechPausedForBargeIn) {
                                if (!interruptedByConfirmedSpeech()) replaySegment = true
                            }
                        }
                        queuedSpeech.completion?.complete(utteranceCompleted && !responseSpeechPausedForBargeIn)
                        if (stopPlayback || responseSpeechPausedForBargeIn) break
                    }
                    responsePlaybackActive = false
                }
            }
            var speechStatusShown = false
            suspend fun queueReadySpeech(flush: Boolean = false) {
                // Buffer replies even while playback is paused for barge-in.
                // The playback job waits for recognition and resumes or cancels;
                // returning here would consume and silently drop these segments.
                val segments = VoiceSpeechSegmenter.takeReadySegments(responseBuffer.speech, flush)
                if (segments.isNotEmpty() && !speechStatusShown) {
                    speechStatusShown = true
                    updateNotification("Aura is replying…")
                }
                segments.forEach {
                    finalReplySegmentsQueued++
                    speechQueue?.send(QueuedVoiceSpeech(it, isFinalReply = true))
                }
            }
            try {
                val history = if (fastAnswer == null) {
                    messages.recent(MAX_HISTORY_LOOKBACK_MESSAGES)
                        .asReversed()
                        .filter { MessageContextPolicy.includeInConversationContext(it.role, it.traceJson) }
                        .takeLast(MAX_HISTORY_MESSAGES)
                        .map { (if (it.role == MessageRole.USER) "user" else "assistant") to it.content }
                } else {
                    emptyList()
                }
                messages.insert(
                    MessageEntity(
                        role = MessageRole.USER,
                        content = MemoryTeachingCommand.redactForHistory(normalizedCommand),
                    ),
                )
                var failure: String? = null
                val events = fastAnswer?.let { flowOf(AgentEvent.Answer(it)) }
                    ?: orchestrator.runVoice(normalizedCommand, history)
                events.collect { event ->
                    when (event) {
                        is AgentEvent.Token -> {
                            if (event.text.isNotBlank()) {
                                if (!firstAnswerTokenLogged) {
                                    firstAnswerTokenLogged = true
                                    Log.i(
                                        TAG,
                                        "First voice answer token arrived after " +
                                            "${SystemClock.elapsedRealtime() - commandStartedAtMs} ms",
                                    )
                                }
                            }
                            responseBuffer.append(event.text)
                            if (speakReply) {
                                queueReadySpeech()
                            }
                        }
                        is AgentEvent.Phase -> VoiceProviderFallbackNoticePolicy
                            .notificationText(event.detail)
                            ?.let(::updateNotification)
                        is AgentEvent.Acknowledgement -> {
                            val spoken = CompletableDeferred<Boolean>()
                            speechQueue.send(
                                QueuedVoiceSpeech(
                                    text = event.text,
                                    isFinalReply = false,
                                    completion = spoken,
                                ),
                            )
                            val completed = withTimeoutOrNull(HANDSFREE_REPLY_SPEECH_TIMEOUT_MS + 1_000L) {
                                spoken.await()
                            } == true
                            event.spoken.complete(completed)
                            if (!completed) Log.w(TAG, "Pre-action acknowledgement playback failed")
                        }
                        is AgentEvent.Answer -> {
                            if (!firstAnswerTokenLogged) {
                                firstAnswerTokenLogged = true
                                Log.i(
                                    TAG,
                                    "Voice answer arrived without streamed tokens after " +
                                        "${SystemClock.elapsedRealtime() - commandStartedAtMs} ms",
                                )
                            }
                            Log.i(TAG, "Voice agent returned an answer (${event.text.length} characters)")
                            finalAnswerReceived = true
                            if (responseBuffer.answer.isBlank()) responseBuffer.append(event.text)
                            // The agent can continue with post-answer learning. Flush the
                            // last spoken segment now instead of waiting for that work to finish.
                            if (speakReply) queueReadySpeech(flush = true)
                        }
                        AgentEvent.ResetPartialAnswer -> {
                            responseBuffer.reset()
                            while (speechQueue?.tryReceive()?.isSuccess == true) Unit
                            if (responsePlaybackActive) {
                                responsePlaybackActive = false
                                speaker.stop()
                            }
                        }
                        is AgentEvent.Failed -> {
                            Log.w(TAG, "Voice agent reported a failed request")
                            failure = event.message
                            responseFailed = true
                        }
                        else -> Unit
                    }
                }
                val partialReply = responseBuffer.answer.toString().trim()
                response = HandsFreeReplyFailurePolicy.reply(
                    partialReply = partialReply,
                    failureMessage = failure,
                ).ifBlank { "I couldn't complete that request. Open Aura to see more details." }
                if (failure != null && partialReply.isNotBlank()) {
                    responseBuffer.append("\n\n${HandsFreeReplyFailurePolicy.INCOMPLETE_NOTICE}")
                }
                messages.insert(
                    MessageEntity(
                        role = MessageRole.ASSISTANT,
                        content = response,
                        traceJson = MessageContextPolicy.assistantTrace(responseFailed),
                    ),
                )
                assistantMessagePersisted = true
            } catch (cancelled: CancellationException) {
                val confirmedInterruption = responseSpeechPausedForBargeIn &&
                    pendingBargeInDecision?.isCompleted == true
                val userInterrupted = confirmedInterruption || responseSpeechPausedForBargeIn ||
                    !pendingBargeInCommand.isNullOrBlank()
                val recoverUnexpectedCancellation = HandsFreeUnexpectedCancellationPolicy.shouldRecover(
                    serviceDestroyed = destroyed,
                    stopRequestedAfterCurrentTurn = stopRequestedAfterCurrentTurn,
                    userInterrupted = userInterrupted,
                )
                Log.w(
                    TAG,
                    "Voice turn cancelled (serviceDestroyed=$destroyed, confirmedInterruption=$confirmedInterruption, " +
                        "pendingCommand=${!pendingBargeInCommand.isNullOrBlank()}, " +
                        "unexpectedCancellationRecovery=$recoverUnexpectedCancellation, " +
                        "partialReplyChars=${responseBuffer.answer.length})",
                )
                if (recoverUnexpectedCancellation) {
                    response = HandsFreeUnexpectedCancellationPolicy.reply(
                        partialReply = responseBuffer.answer.toString(),
                        finalAnswerReceived = finalAnswerReceived,
                    )
                    responseFailed = responseFailed || !finalAnswerReceived
                    voiceReplyFailureMessage = "Aura's last voice reply was cut off. Open Aura to read the recovery response."
                    voiceStateManager.showError(voiceReplyFailureMessage!!)
                    updateNotification("Aura's reply was cut off. Speaking a recovery message.")
                    // The cancelled child speech job may still own the TTS engine. Stop it,
                    // replace any queued fragments with one complete recovery reply, and let
                    // the final-speech fallback speak it after the queue has drained.
                    responsePlaybackActive = false
                    speaker.stop()
                    responseBuffer.reset()
                    responseBuffer.append(response)
                    finalReplySegmentsQueued = 0
                    finalReplySegmentsCompleted = 0
                    while (speechQueue?.tryReceive()?.isSuccess == true) Unit
                    withContext(NonCancellable) {
                        try {
                            messages.insert(
                                MessageEntity(
                                    role = MessageRole.ASSISTANT,
                                    content = response,
                                    traceJson = MessageContextPolicy.assistantTrace(responseFailed),
                                ),
                            )
                            assistantMessagePersisted = true
                        } catch (error: Exception) {
                            Log.w(TAG, "Could not save the voice-turn recovery response", error)
                        }
                    }
                } else {
                    val interruptedReply = HandsFreeInterruptedReplyPolicy.replyToPersist(
                        partialAnswer = responseBuffer.answer.toString(),
                        hasPendingBargeIn = pendingBargeInCommand?.isNotBlank() == true,
                        assistantMessagePersisted = assistantMessagePersisted,
                    )
                    if (interruptedReply != null) {
                        withContext(NonCancellable) {
                            try {
                                messages.insert(
                                    MessageEntity(
                                        role = MessageRole.ASSISTANT,
                                        content = interruptedReply,
                                        traceJson = MessageContextPolicy.interruptedAssistantTrace(),
                                    ),
                                )
                            } catch (error: Exception) {
                                Log.w(TAG, "Could not save the partial answer before a voice interruption", error)
                            }
                        }
                    }
                    throw cancelled
                }
            } catch (error: Exception) {
                responseFailed = true
                val partialReply = responseBuffer.answer.toString().trim()
                val failureMessage = error.message?.takeIf(String::isNotBlank)
                    ?: "I couldn't complete that request. Check the model connection in Aura settings."
                response = HandsFreeReplyFailurePolicy.reply(partialReply, failureMessage)
                if (partialReply.isNotBlank()) {
                    responseBuffer.append("\n\n${HandsFreeReplyFailurePolicy.INCOMPLETE_NOTICE}")
                }
                runCatching {
                    messages.insert(
                        MessageEntity(
                            role = MessageRole.ASSISTANT,
                            content = response,
                            traceJson = MessageContextPolicy.assistantTrace(failed = true),
                        ),
                    )
                }
            } finally {
                Log.i(
                    TAG,
                    "Voice turn finished after ${SystemClock.elapsedRealtime() - commandStartedAtMs} ms " +
                        "(replyChars=${response.length}, spoken=$speakReply, failed=$responseFailed)",
                )
                if (response.isNotBlank()) {
                    if (speakReply) {
                        if (responseBuffer.answer.isBlank()) responseBuffer.append(response)
                        queueReadySpeech(flush = true)
                    }
                }
                withContext(NonCancellable) {
                    speechQueue?.close()
                    speechJob?.join()
                    val shouldRecoverSilentFinalReply = HandsFreeFinalSpeechRecoveryPolicy.shouldReplay(
                        voiceRepliesEnabled = speakReply,
                        finalReply = response,
                        finalReplyFullyPlayed = finalReplySegmentsQueued > 0 &&
                            finalReplySegmentsCompleted >= finalReplySegmentsQueued,
                        wasInterrupted = responseSpeechPausedForBargeIn || !pendingBargeInCommand.isNullOrBlank(),
                    )
                    if (shouldRecoverSilentFinalReply) {
                        Log.w(
                            TAG,
                            "Final voice reply did not finish playback " +
                                "(segments=$finalReplySegmentsCompleted/$finalReplySegmentsQueued); trying one direct speech fallback",
                        )
                        try {
                            responsePlaybackActive = true
                            voiceStateManager.transitionTo(VoiceState.SPEAKING)
                            val playbackCompleted = speaker.speakAndWait(response)
                            if (playbackCompleted) {
                                Log.i(TAG, "Direct final voice reply playback completed")
                            } else if (!responseSpeechPausedForBargeIn) {
                                speechPlaybackFailed = true
                                val failure = HandsFreeSpeechOutputPolicy.failureMessage(
                                    speaker.error.value ?: "The phone's speech engine did not complete this reply.",
                                )
                                if (failure != null) reportVoiceReplyFailure(failure)
                                Log.w(TAG, "Direct final voice reply playback did not complete")
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            speechPlaybackFailed = true
                            Log.w(TAG, "Direct final voice reply playback failed", error)
                        } finally {
                            responsePlaybackActive = false
                            if (!responseSpeechPausedForBargeIn) {
                                voiceStateManager.transitionTo(VoiceState.PROCESSING)
                            }
                        }
                    }
                }
                responsePlaybackActive = false
                responsePlaybackIsFinalReply = false
                val interruptedCommand = pendingBargeInCommand
                pendingBargeInCommand = null
                pendingBargeInDecision?.complete(true)
                pendingBargeInDecision = null
                responseSpeechPausedForBargeIn = false
                bargeInPartialPolicy.reset()
                commandJob = null
                val stillEnabled = runCatching { settings.settings.first().wakeWordEnabled }.getOrDefault(false)
                if (stillEnabled && serviceScope.coroutineContext[Job]?.isActive == true) {
                    if (!interruptedCommand.isNullOrBlank()) {
                        stopRecognizer()
                        handleCommand(interruptedCommand)
                        restartSoon(RESUME_LISTENING_DELAY_MS, resetSession = false)
                    } else if (VoiceCommandCapturePolicy.shouldUsePlatformRecognizerForNextTurn(
                            conversationActive = wakePhraseSession.isConversationActive,
                        )
                    ) {
                        voiceStateManager.transitionTo(VoiceState.LISTENING)
                        updateNotification(
                            if (voiceReplyFailureMessage != null) readyListeningStatus()
                            else "Listening for your next request. Say go to sleep when finished.",
                        )
                        scheduleConversationIdleTimeout()
                        resumeConversationWithCommandCapture()
                    } else {
                        voiceStateManager.transitionTo(VoiceState.STANDBY)
                        updateNotification(readyListeningStatus())
                        restartSoon(RESUME_LISTENING_DELAY_MS, resetSession = false)
                    }
                } else {
                    stopSelf()
                }
            }
        }
    }

    /**
     * Vosk stays in charge of quiet wake detection. Once a conversation is active,
     * hand command capture to Android's configured speech service, which generally
     * provides a much stronger transcript than Aura's bundled small offline model.
     */
    private fun startCommandRecognition(voskPrefix: String = "") {
        if (destroyed || commandRecognitionJob?.isActive == true || commandJob?.isActive == true) return
        clearCommandCaptureError()
        clearSessionTimeouts()
        stopRecognizer()
        voiceStateManager.transitionTo(VoiceState.LISTENING)
        voiceStateManager.clearError()
        updateNotification("Listening to your request…")
        Log.i(TAG, "Starting command speech capture (wakePrefixChars=${voskPrefix.length})")

        commandRecognitionJob = serviceScope.launch {
            val captureStartedAtMs = SystemClock.elapsedRealtime()
            microphoneCaptureLease.captureStarted()
            var recognizedText = ""
            var recognizedAlternatives = emptyList<String>()
            var bestPartialText = ""
            var failureMessage: String? = null
            var speechEnded = false
            var commandHandled = false
            var partialLogged = false
            try {
                speechToText.listen(
                    noSpeechTimeoutMs = HANDOFF_NO_SPEECH_TIMEOUT_MS.takeIf { voskPrefix.isNotBlank() },
                    // The wake listener's Vosk prefix may contain only the wake
                    // phrase (or a partial request). Keep Android's English Vosk
                    // fallback available if the platform recognizer rejects the
                    // device locale or returns no usable command.
                    allowOfflineFallback = true,
                ).collect { event ->
                    when (event) {
                        SpeechEvent.ReadyForSpeech -> {
                            Log.i(TAG, "Command speech recognizer is ready")
                            updateNotification("Listening to your request…")
                        }
                        SpeechEvent.BeginningOfSpeech -> {
                            Log.i(TAG, "Command speech recognizer detected speech")
                            updateNotification("Listening to your request…")
                        }
                        is SpeechEvent.Partial -> {
                            if (!partialLogged) {
                                partialLogged = true
                                Log.i(TAG, "Command speech recognizer produced a partial result")
                            }
                            bestPartialText = HandsFreeTranscriptMerger.bestPartial(bestPartialText, event.text)
                            val preview = HandsFreeTranscriptMerger.merge(voskPrefix, bestPartialText)
                            if (preview.isNotBlank()) voiceStateManager.showTranscriptPreview(preview)
                        }
                        is SpeechEvent.Final -> {
                            Log.i(TAG, "Command speech recognizer returned ${event.text.length} characters")
                            recognizedText = event.text
                            recognizedAlternatives = event.alternatives
                        }
                        is SpeechEvent.Error -> {
                            Log.w(TAG, "Command speech recognizer failed: ${event.message}")
                            failureMessage = event.message
                        }
                        SpeechEvent.EndOfSpeech -> {
                            Log.i(TAG, "Command speech recognizer detected end of speech")
                            speechEnded = true
                        }
                    }
                }

                val selectedFinal = HandsFreeTranscriptMerger.selectFinal(
                    candidates = recognizedAlternatives.ifEmpty { listOf(recognizedText) },
                    liveHypothesis = bestPartialText,
                    preferredCommandMatch = { candidate ->
                        ClockCommandRouter.answer(candidate) != null ||
                            SimpleArithmeticCommandRouter.answer(candidate) != null
                    },
                )
                val transcriptCandidates = recognizedAlternatives.ifEmpty { listOf(recognizedText) }
                val deterministicCommand = HandsFreeTranscriptMerger.selectDeterministicCommand(
                    offlinePrefix = voskPrefix,
                    candidates = transcriptCandidates,
                    liveHypothesis = bestPartialText,
                ) { candidate ->
                    ClockCommandRouter.answer(candidate) != null ||
                        SimpleArithmeticCommandRouter.answer(candidate) != null
                }
                val platformTranscript = if (selectedFinal.isBlank()) {
                    HandsFreeTranscriptMerger.partialIfUsable(bestPartialText, speechEnded)
                } else {
                    HandsFreeTranscriptMerger.preferFinalHypothesis(bestPartialText, selectedFinal)
                }
                val command = deterministicCommand
                    ?: HandsFreeTranscriptMerger.merge(voskPrefix, platformTranscript)
                if (command.isNotBlank()) {
                    Log.i(
                        TAG,
                        "Command capture completed (${command.length} characters; speechEnded=$speechEnded) " +
                            "after ${SystemClock.elapsedRealtime() - captureStartedAtMs} ms",
                    )
                    voiceStateManager.clearTranscriptPreview()
                    commandHandled = routeCapturedCommand(command)
                } else {
                    val fallback = HandsFreeTranscriptMerger.fallback(voskPrefix)
                    if (fallback.isNotBlank()) {
                        voiceStateManager.clearTranscriptPreview()
                        commandHandled = routeCapturedCommand(fallback)
                    } else {
                        reportCommandCaptureFailure(
                            SpeechRecognitionErrorMessages.forCaptureFailure(failureMessage),
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Android speech capture failed; returning to the quiet offline listener", error)
                val fallback = HandsFreeTranscriptMerger.fallback(voskPrefix)
                if (fallback.isNotBlank()) {
                    commandHandled = routeCapturedCommand(fallback)
                } else {
                    reportCommandCaptureFailure(SpeechRecognitionErrorMessages.forCaptureFailure(error.message))
                }
            } finally {
                microphoneCaptureLease.captureReleased()
                commandRecognitionJob = null
                if (!commandHandled && !destroyed && commandJob?.isActive != true && !listening) {
                    if (wakePhraseSession.isAwaitingCommand) scheduleAwaitingCommandTimeout()
                    else if (wakePhraseSession.isConversationActive) scheduleConversationIdleTimeout()
                    restartSoon(RESUME_LISTENING_DELAY_MS, resetSession = false)
                }
            }
        }
    }

    private fun routeCapturedCommand(command: String): Boolean {
        return when (val result = wakePhraseSession.onFinalResults(listOf(command))) {
            is WakePhraseResult.Command -> {
                Log.i(TAG, "Wake session accepted a command (${result.text.length} characters)")
                clearSessionTimeouts()
                voiceStateManager.clearTranscriptPreview()
                stopWakeAcknowledgement()
                voiceStateManager.transitionTo(VoiceState.WAKE_WORD_DETECTED)
                handleCommand(result.text)
                true
            }
            WakePhraseResult.AwaitingCommand -> {
                Log.i(TAG, "Wake phrase recognized; waiting for the command")
                voiceStateManager.clearTranscriptPreview()
                keepListeningForCommand()
                acknowledgeWakePhrase()
                true
            }
            WakePhraseResult.Sleeping -> {
                Log.i(TAG, "Voice session returned to quiet standby")
                clearSessionTimeouts()
                clearCommandCaptureError()
                voiceStateManager.clearTranscriptPreview()
                stopWakeAcknowledgement()
                voiceStateManager.transitionTo(VoiceState.STANDBY)
                updateNotification("Quiet standby. Say Yo, yo, yo to start.")
                restartSoon(RESUME_LISTENING_DELAY_MS, resetSession = false)
                true
            }
            WakePhraseResult.NoMatch -> {
                Log.i(TAG, "Captured speech did not match the active wake session")
                false
            }
        }
    }

    private fun isFastLocalVoiceCommand(command: String): Boolean {
        val normalized = SimpleArithmeticCommandRouter.normalizeRecognizedRequest(command)
        return ClockCommandRouter.answer(normalized) != null ||
            SimpleArithmeticCommandRouter.answer(normalized) != null
    }

    private fun updateNotification(status: String) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.notify(NOTIFICATION_ID, buildNotification(status))
    }

    private suspend fun reportCommandCaptureFailure(message: String) {
        commandCaptureError = message
        voiceStateManager.showError(message)
        updateNotification("I didn't catch that. Say your request again.")
        val settingsSnapshot = try {
            settings.settings.first()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        if (!VoiceCommandCaptureFeedbackPolicy.shouldSpeak(
                wakeWordEnabled = settingsSnapshot?.wakeWordEnabled == true,
                voiceRepliesEnabled = settingsSnapshot?.voiceRepliesEnabled == true,
            )
        ) return

        responsePlaybackActive = true
        voiceStateManager.transitionTo(VoiceState.SPEAKING)
        try {
            speaker.speakAndWait(VoiceCommandCaptureFeedbackPolicy.MESSAGE, timeoutMs = CAPTURE_FEEDBACK_TIMEOUT_MS)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Could not speak the hands-free recovery prompt", error)
        } finally {
            responsePlaybackActive = false
            voiceStateManager.transitionTo(VoiceState.LISTENING)
        }
    }

    private fun clearCommandCaptureError() {
        val previous = commandCaptureError ?: return
        commandCaptureError = null
        if (voiceStateManager.errorMessage.value == previous) voiceStateManager.clearError()
    }

    private fun reportVoiceReplyFailure(message: String) {
        voiceReplyFailureMessage = message
        voiceStateManager.showError(message)
        updateNotification("Reply saved, but Aura couldn't speak it. Open Aura to read the response.")
    }

    private fun clearVoiceReplyFailure() {
        val previous = voiceReplyFailureMessage ?: return
        voiceReplyFailureMessage = null
        if (voiceStateManager.errorMessage.value == previous) voiceStateManager.clearError()
    }

    /** Vosk callbacks can arrive on its worker thread; keep service/session state on the main thread. */
    private fun dispatchRecognizerCallback(expectedSession: Int, action: () -> Unit) {
        val callback = Runnable {
            if (destroyed || expectedSession != sessionId || !listening) return@Runnable
            action()
        }
        if (Looper.myLooper() == Looper.getMainLooper()) callback.run() else mainHandler.post(callback)
    }

    private inner class WakeListener(private val expectedSession: Int) : RecognitionListener {
        override fun onPartialResult(hypothesis: String?) {
            dispatchRecognizerCallback(expectedSession) {
                val partial = runCatching { JSONObject(hypothesis.orEmpty()).optString("partial") }.getOrDefault("")
                if (partial.isBlank()) return@dispatchRecognizerCallback
                if (lastLoggedWakePartialSessionId != expectedSession) {
                    lastLoggedWakePartialSessionId = expectedSession
                    Log.i(TAG, "Wake listener received a speech hypothesis (session=$expectedSession)")
                }
                val wakeAcknowledgementActive = wakeAcknowledgementJob?.isActive == true
                if (
                    commandJob?.isActive != true &&
                    wakePhraseSession.isAwaitingCommand &&
                    !WakeWordSpeechPolicy.mayHandOffCommandPartial(
                        awaitingCommand = wakePhraseSession.isAwaitingCommand,
                        wakeAcknowledgementActive = wakeAcknowledgementActive,
                    )
                ) {
                    if (pauseSpeechForBargeIn(partial)) {
                        pendingWakeAcknowledgementCommandPrefix =
                            WakeWordSpeechPolicy.commandPrefixAfterAcknowledgementInterruption(partial)
                    }
                    return@dispatchRecognizerCallback
                }
                if (commandJob?.isActive != true && wakePhraseSession.onPartialResults(partial)) {
                    Log.i(TAG, "Wake phrase detected in live speech")
                    voiceStateManager.transitionTo(VoiceState.WAKE_WORD_DETECTED)
                    keepListeningForCommand()
                }
                if (commandJob?.isActive != true) {
                    if (wakePhraseSession.shouldShowPartialPreview(partial)) {
                        voiceStateManager.showTranscriptPreview(partial)
                    } else {
                        voiceStateManager.clearTranscriptPreview()
                    }
                    when {
                        wakePhraseSession.isAwaitingCommand -> scheduleAwaitingCommandTimeout()
                        wakePhraseSession.isConversationActive -> scheduleConversationIdleTimeout()
                    }
                    if (wakePhraseSession.isAwaitingCommand) {
                        val commandPreview = WakePhraseMatcher.strip(partial).trim()
                        if (WakeWordSpeechPolicy.shouldHandOffCommandPartial(
                                awaitingCommand = wakePhraseSession.isAwaitingCommand,
                                wakeAcknowledgementActive = wakeAcknowledgementActive,
                                commandPrefix = commandPreview,
                                completeDeterministicCommand = isFastLocalVoiceCommand(commandPreview),
                            )
                        ) {
                            // Vosk remains responsible for quiet wake detection, but its
                            // small en-US model is weak on the user's South African speech.
                            // Wait for a useful two-word prefix before transferring, and retain
                            // Vosk's already-heard words in case Android starts mid-sentence.
                            Log.i(TAG, "Handing the first post-wake command words to Android speech recognition")
                            startCommandRecognition(commandPreview)
                            return@dispatchRecognizerCallback
                        }
                    }
                    return@dispatchRecognizerCallback
                }
                pauseSpeechForBargeIn(partial)
            }
        }
        override fun onFinalResult(hypothesis: String?) = Unit
        override fun onTimeout() {
            dispatchRecognizerCallback(expectedSession) {
                restartSoon(RESUME_LISTENING_DELAY_MS, resetSession = false)
            }
        }
        override fun onError(error: Exception?) {
            dispatchRecognizerCallback(expectedSession) {
                val preserveSession = wakePhraseSession.onRecognitionError()
                val detail = error?.message?.takeIf(String::isNotBlank)
                recoverFromFailure(detail?.let { "Offline listening failed: $it" } ?: "Offline listening failed", preserveSession)
            }
        }
        override fun onResult(hypothesis: String?) {
            dispatchRecognizerCallback(expectedSession) {
                val resultJson = runCatching { JSONObject(hypothesis.orEmpty()) }.getOrNull()
                    ?: return@dispatchRecognizerCallback
                val transcripts = buildList {
                    add(resultJson.optString("text"))
                    val alternatives = resultJson.optJSONArray("alternatives")
                    if (alternatives != null) {
                        for (index in 0 until alternatives.length()) {
                            add(alternatives.optJSONObject(index)?.optString("text").orEmpty())
                        }
                    }
                }.filter(String::isNotBlank).distinct()
                val transcript = transcripts.firstOrNull() ?: return@dispatchRecognizerCallback
                Log.i(
                    TAG,
                    "Wake listener finalized speech (alternatives=${transcripts.size}, " +
                        "wakePhraseDetected=${transcripts.any(WakePhraseMatcher::matches)})",
                )
                val likelySpeechEcho = speaker.isLikelySpeechEcho(transcript)
                if (wakeAcknowledgementJob?.isActive == true) {
                    val commandPrefix = WakeWordSpeechPolicy.commandPrefixAfterAcknowledgementResult(
                        transcript = transcript,
                        likelySpeechEcho = likelySpeechEcho,
                    )
                    if (commandPrefix != null) {
                        pendingWakeAcknowledgementCommandPrefix = commandPrefix
                        stopWakeAcknowledgement()
                    }
                    return@dispatchRecognizerCallback
                }
                if (
                    bargeInPartialPolicy.shouldResolvePausedBargeInAsEcho(
                        commandActive = commandJob?.isActive == true,
                        responsePausedForBargeIn = responseSpeechPausedForBargeIn,
                        likelySpeechEcho = likelySpeechEcho,
                    )
                ) {
                    pendingBargeInDecision?.complete(false)
                    voiceStateManager.clearTranscriptPreview()
                    Log.i(TAG, "Filtered Aura's own speech echo and resumed the pending reply")
                    return@dispatchRecognizerCallback
                }
                if (responsePlaybackActive && likelySpeechEcho) {
                    return@dispatchRecognizerCallback
                }
                if (commandJob?.isActive == true) {
                    if (!bargeInPartialPolicy.canCaptureInterruption(
                            finalReplyPlaybackActive = responsePlaybackActive && responsePlaybackIsFinalReply,
                            responsePausedForBargeIn = responseSpeechPausedForBargeIn,
                        ) || likelySpeechEcho
                    ) {
                        return@dispatchRecognizerCallback
                    }
                    when (
                        val interruption = wakePhraseSession.onFinalResults(
                            listOf(transcript),
                            ::isFastLocalVoiceCommand,
                        )
                    ) {
                        is WakePhraseResult.Command -> {
                            Log.i(TAG, "Confirmed barge-in while Aura was speaking; cancelling the current reply")
                            pendingBargeInDecision?.complete(true)
                            voiceStateManager.clearTranscriptPreview()
                            pendingBargeInCommand = interruption.text
                            responseSpeechPausedForBargeIn = true
                            responsePlaybackActive = false
                            voiceStateManager.transitionTo(VoiceState.INTERRUPTED)
                            speaker.stop()
                            commandJob?.cancel()
                        }
                        WakePhraseResult.AwaitingCommand,
                        WakePhraseResult.Sleeping -> {
                            Log.i(TAG, "Confirmed voice-session interruption while Aura was speaking")
                            pendingBargeInDecision?.complete(true)
                            voiceStateManager.clearTranscriptPreview()
                            pendingBargeInCommand = null
                            responseSpeechPausedForBargeIn = true
                            responsePlaybackActive = false
                            voiceStateManager.transitionTo(VoiceState.INTERRUPTED)
                            speaker.stop()
                            commandJob?.cancel()
                        }
                        WakePhraseResult.NoMatch -> {
                            if (
                                responseSpeechPausedForBargeIn &&
                                bargeInPartialPolicy.shouldResumeReplyAfterFinalResult(
                                    result = interruption,
                                    likelySpeechEcho = likelySpeechEcho,
                                )
                            ) {
                                pendingBargeInDecision?.complete(false)
                            }
                        }
                    }
                    return@dispatchRecognizerCallback
                }
                when (val result = wakePhraseSession.onFinalResults(transcripts, ::isFastLocalVoiceCommand)) {
                    is WakePhraseResult.Command -> {
                        Log.i(TAG, "Wake listener accepted a command (${result.text.length} characters)")
                        clearSessionTimeouts()
                        voiceStateManager.clearTranscriptPreview()
                        stopWakeAcknowledgement()
                        stopRecognizer()
                        voiceStateManager.transitionTo(VoiceState.WAKE_WORD_DETECTED)
                        handleCommand(result.text)
                    }
                    WakePhraseResult.AwaitingCommand -> {
                        Log.i(TAG, "Wake phrase recognized; awaiting a spoken command")
                        voiceStateManager.clearTranscriptPreview()
                        voiceStateManager.transitionTo(VoiceState.WAKE_WORD_DETECTED)
                        keepListeningForCommand()
                        acknowledgeWakePhrase()
                    }
                    WakePhraseResult.Sleeping -> {
                        Log.i(TAG, "Voice session returned to quiet standby")
                        clearSessionTimeouts()
                        voiceStateManager.clearTranscriptPreview()
                        stopWakeAcknowledgement()
                        stopRecognizer()
                        voiceStateManager.transitionTo(VoiceState.STANDBY)
                        updateNotification("Quiet standby. Say Yo, yo, yo to start.")
                        restartSoon(RESUME_LISTENING_DELAY_MS, resetSession = false)
                    }
                    WakePhraseResult.NoMatch -> Unit
                }
            }
        }
    }

    private fun acknowledgeWakePhrase() {
        if (!wakePhraseSession.isAwaitingCommand || wakeAcknowledgementJob?.isActive == true) return
        Log.i(TAG, "Starting spoken wake acknowledgement")
        wakeAcknowledgementJob = serviceScope.launch {
            val voiceOn = runCatching { settings.settings.first().voiceRepliesEnabled }.getOrDefault(false)
            if (!voiceOn || !wakePhraseSession.isAwaitingCommand) {
                wakeAcknowledgementJob = null
                if (wakePhraseSession.isAwaitingCommand) startCommandRecognition()
                return@launch
            }
            responsePlaybackActive = true
            voiceStateManager.transitionTo(VoiceState.SPEAKING)
            try {
                speaker.speakAndWait("I'm listening. Go ahead.", timeoutMs = WAKE_ACK_TIMEOUT_MS)
                Log.i(TAG, "Spoken wake acknowledgement completed")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Spoken wake acknowledgement failed", error)
            } finally {
                responsePlaybackActive = false
                responseSpeechPausedForBargeIn = false
                bargeInPartialPolicy.reset()
                val commandPrefix = pendingWakeAcknowledgementCommandPrefix
                pendingWakeAcknowledgementCommandPrefix = ""
                voiceStateManager.transitionTo(
                    if (wakePhraseSession.isAwaitingCommand) VoiceState.LISTENING else VoiceState.STANDBY,
                )
                wakeAcknowledgementJob = null
                if (wakePhraseSession.isAwaitingCommand && !destroyed) {
                    Log.i(TAG, "Starting command capture after the wake acknowledgement")
                    startCommandRecognition(commandPrefix)
                }
            }
        }
    }

    private fun stopWakeAcknowledgement() {
        wakeAcknowledgementJob?.cancel()
        wakeAcknowledgementJob = null
        if (commandJob?.isActive != true && responsePlaybackActive) {
            responsePlaybackActive = false
            speaker.stop()
        }
    }

    override fun onDestroy() {
        destroyed = true
        Log.i(
            TAG,
            "Destroying wake service (commandActive=${commandJob?.isActive == true}, " +
                "responsePlaybackActive=$responsePlaybackActive, pendingBargeIn=${!pendingBargeInCommand.isNullOrBlank()})",
        )
        mainHandler.removeCallbacksAndMessages(null)
        restartCallback = null
        clearSessionTimeouts()
        commandJob?.cancel()
        commandRecognitionJob?.cancel()
        commandRecognitionJob = null
        wakeAcknowledgementJob?.cancel()
        serviceScope.cancel()
        stopRecognizer()
        responsePlaybackActive = false
        responsePlaybackIsFinalReply = false
        releaseCaptureCpuWakeLock()
        model?.close()
        model = null
        listening = false
        wakePhraseSession.reset()
        voiceStateManager.clearTranscriptPreview()
        voiceStateManager.transitionTo(VoiceState.INACTIVE)
        super.onDestroy()
    }

    companion object {
        private const val TAG = "WakeWordService"
        private const val ACTION_RESUME = "com.aura.ai.voice.action.RESUME"
        private const val ACTION_STOP_AFTER_CURRENT_TURN = "com.aura.ai.voice.action.STOP_AFTER_CURRENT_TURN"
        const val NOTIFICATION_ID = 4242
        const val EXTRA_WOKEN = "woken"
        const val EXTRA_COMMAND = "wake_command"
        private const val INITIAL_RESTART_DELAY_MS = 2_000L
        private const val MAX_RESTART_DELAY_MS = 30_000L
        private const val LISTENING_STABLE_RESET_MS = 30_000L
        private const val AWAITING_COMMAND_TIMEOUT_MS = 60_000L
        private const val CONVERSATION_IDLE_TIMEOUT_MS = 5 * 60_000L
        private const val BARGE_IN_CONFIRMATION_TIMEOUT_MS = 4_000L
        private const val HANDOFF_NO_SPEECH_TIMEOUT_MS = 4_000L
        private const val CAPTURE_FEEDBACK_TIMEOUT_MS = 8_000L
        private const val RESUME_LISTENING_DELAY_MS = 400L
        // Use the selected ElevenLabs voice if it responds quickly; otherwise fall back to
        // Android TTS promptly so the user can start their request without a long pause.
        private const val WAKE_ACK_TIMEOUT_MS = 1_800L
        // Spoken answer chunks are at most 48 characters. Bound both custom-voice generation
        // and playback per chunk, falling back to the phone voice if ElevenLabs stalls.
        private const val HANDSFREE_REPLY_SPEECH_TIMEOUT_MS = 15_000L
        private const val MISSING_MICROPHONE_CAPTURE_GRACE_MS = 3_000L
        private const val MICROPHONE_SILENCED_MESSAGE =
            "Android is muting Aura's microphone because another app is using it. Close that app's voice session, then Aura can listen again."
        private const val MAX_HISTORY_MESSAGES = 4
        private const val MAX_HISTORY_LOOKBACK_MESSAGES = 16
        private const val WAKE_RECOGNITION_ALTERNATIVES = 5
        private const val MICROPHONE_RELEASE_TIMEOUT_MS = 2_000L
        private val microphoneCaptureLease = WakeWordMicrophoneCaptureLease()

        fun start(context: Context) {
            val intent = Intent(context, WakeWordService::class.java).setAction(ACTION_RESUME)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopAfterCurrentTurn(context: Context) {
            val intent = Intent(context, WakeWordService::class.java).setAction(ACTION_STOP_AFTER_CURRENT_TURN)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, WakeWordService::class.java))
        }

        /** Stop the always-on recorder and wait for AudioRecord to close before dictation opens. */
        suspend fun stopAndAwaitMicrophoneRelease(context: Context) {
            val captureWasActive = microphoneCaptureLease.isCaptureActive
            stop(context)
            if (captureWasActive && !microphoneCaptureLease.awaitRelease(MICROPHONE_RELEASE_TIMEOUT_MS)) {
                throw IllegalStateException("Aura's hands-free microphone is still closing. Try the mic again in a moment.")
            }
        }
    }
}

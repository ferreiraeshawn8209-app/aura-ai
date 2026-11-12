package com.aura.ai.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.SpeechService
import org.vosk.android.StorageService
import org.vosk.android.RecognitionListener as VoskRecognitionListener

/** One emission per recognition lifecycle event, consumed by the UI. */
sealed interface SpeechEvent {
    data object ReadyForSpeech : SpeechEvent
    data object BeginningOfSpeech : SpeechEvent
    data class Partial(val text: String) : SpeechEvent
    data class Final(val text: String, val alternatives: List<String> = listOf(text)) : SpeechEvent
    data class Error(val message: String) : SpeechEvent
    data object EndOfSpeech : SpeechEvent
}

/**
 * Prefers Android's on-device recognizer when available, then uses the system
 * recognizer and falls back to the bundled offline English model for language
 * and network failures. Audio is never sent to a T1000-controlled server.
 */
@Singleton
class SpeechToText @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private data class PreferredSpeechLanguage(
        val deviceLanguageBase: String,
        val recognizedLanguageTag: String?,
    )

    private val preferredSpeechLanguage = AtomicReference<PreferredSpeechLanguage?>(null)

    fun isAvailable(): Boolean {
        val onDeviceAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(context) }.getOrDefault(false)
        val platformAvailable = runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false)
        return onDeviceAvailable || platformAvailable ||
            OfflineSpeechFallbackPolicy.supportsLanguage(Locale.getDefault().toLanguageTag())
    }

    fun listen(
        noSpeechTimeoutMs: Long? = null,
        allowOfflineFallback: Boolean = true,
    ): Flow<SpeechEvent> = callbackFlow {
        val onDeviceAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(context) }.getOrDefault(false)
        val platformAvailable = runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false)
        val languageTag = Locale.getDefault().toLanguageTag()
        val canUseOffline = OfflineSpeechFallbackPolicy.supportsLanguage(languageTag)
        val backend = SpeechRecognitionBackendPolicy.choose(
            apiLevel = Build.VERSION.SDK_INT,
            onDeviceAvailable = onDeviceAvailable,
            platformAvailable = platformAvailable,
            offlineAvailable = canUseOffline,
        )
        if (backend == SpeechRecognitionBackend.UNAVAILABLE) {
            trySend(SpeechEvent.Error("Speech recognition is unavailable, and Aura's offline speech model supports English only."))
            close()
            return@callbackFlow
        }

        val deviceLanguageBase = languageTag.substringBefore('-').lowercase(Locale.ROOT)
        val rememberedLanguage = preferredSpeechLanguage.get()
            ?.takeIf { it.deviceLanguageBase == deviceLanguageBase }
        val languageFallbackForTurn = WakeWordLanguageFallback(
            deviceLanguageTag = languageTag,
            preferredLanguageTag = rememberedLanguage?.recognizedLanguageTag,
            hasPreferredLanguage = rememberedLanguage != null,
        )
        val mainHandler = Handler(Looper.getMainLooper())
        val timeoutHandler = Handler(Looper.getMainLooper())
        var active = true
        var platformSpeechEnded = false
        var recognizer: SpeechRecognizer? = null
        var offlineModel: Model? = null
        var offlineRecognizer: Recognizer? = null
        var offlineService: SpeechService? = null
        var loadingOfflineModel = false
        var offlineRecognitionStarted = false
        var timeoutCallback: Runnable? = null
        lateinit var startRecognizer: () -> Unit
        lateinit var startOfflineRecognition: () -> Unit
        lateinit var createRecognitionListener: (Long) -> RecognitionListener
        val recognitionAttemptGate = SpeechRecognitionAttemptGate()

        fun rememberWorkingLanguage() {
            preferredSpeechLanguage.set(
                PreferredSpeechLanguage(
                    deviceLanguageBase = deviceLanguageBase,
                    recognizedLanguageTag = languageFallbackForTurn.current(),
                ),
            )
        }

        fun clearRecognitionTimeout() {
            timeoutHandler.post {
                timeoutCallback?.let(timeoutHandler::removeCallbacks)
                timeoutCallback = null
            }
        }

        fun armRecognitionTimeout(phase: SpeechRecognitionTimeoutPolicy.Phase) {
            val timeout = SpeechRecognitionTimeoutPolicy.timeoutFor(phase, noSpeechTimeoutMs)
            timeoutHandler.post {
                timeoutCallback?.let(timeoutHandler::removeCallbacks)
                val callback = Runnable {
                    if (!active) return@Runnable
                    if (
                        SpeechRecognitionTimeoutPolicy.mayRestartWithOfflineCapture(phase) &&
                        allowOfflineFallback &&
                            OfflineSpeechFallbackPolicy.shouldFallbackOnTimeout(languageTag, offlineRecognitionStarted)
                    ) {
                        startOfflineRecognition()
                    } else {
                        trySend(SpeechEvent.Error(timeout.message))
                        close()
                    }
                }
                timeoutCallback = callback
                timeoutHandler.postDelayed(callback, timeout.delayMs)
            }
        }

        fun offlineText(hypothesis: String?, key: String): String =
            runCatching { JSONObject(hypothesis.orEmpty()).optString(key) }.getOrDefault("")

        startOfflineRecognition = {
            if (active && canUseOffline && !loadingOfflineModel && offlineModel == null) {
                offlineRecognitionStarted = true
                recognitionAttemptGate.invalidate()
                clearRecognitionTimeout()
                recognizer?.destroy()
                recognizer = null
                mainHandler.removeCallbacksAndMessages(null)
                loadingOfflineModel = true
                armRecognitionTimeout(SpeechRecognitionTimeoutPolicy.Phase.LOADING_OFFLINE_MODEL)
                runCatching {
                    StorageService.unpack(
                        context,
                        OFFLINE_MODEL_ASSET,
                        OFFLINE_MODEL_DIRECTORY,
                        { loaded ->
                            loadingOfflineModel = false
                            if (!active) {
                                loaded.close()
                            } else {
                                offlineModel = loaded
                                runCatching {
                                    val nextRecognizer = Recognizer(loaded, AUDIO_SAMPLE_RATE)
                                    offlineRecognizer = nextRecognizer
                                    val nextService = SpeechService(nextRecognizer, AUDIO_SAMPLE_RATE)
                                    offlineService = nextService
                                    check(nextService.startListening(object : VoskRecognitionListener {
                                        override fun onPartialResult(hypothesis: String?) {
                                            val text = offlineText(hypothesis, "partial")
                                            if (active && text.isNotBlank()) {
                                                armRecognitionTimeout(SpeechRecognitionTimeoutPolicy.Phase.SPEAKING)
                                                trySend(SpeechEvent.Partial(text))
                                            }
                                        }

                                        override fun onResult(hypothesis: String?) {
                                            val text = offlineText(hypothesis, "text")
                                            if (active && text.isNotBlank()) {
                                                trySend(SpeechEvent.Final(text))
                                                close()
                                            }
                                        }

                                        override fun onFinalResult(hypothesis: String?) {
                                            val text = offlineText(hypothesis, "text")
                                            if (!active) return
                                            if (text.isBlank()) trySend(SpeechEvent.Error("Didn't catch that — try again."))
                                            else trySend(SpeechEvent.Final(text))
                                            close()
                                        }

                                        override fun onError(error: Exception?) {
                                            if (!active) return
                                            trySend(SpeechEvent.Error(error?.message ?: "Offline speech recognition failed."))
                                            close()
                                        }

                                        override fun onTimeout() {
                                            if (!active) return
                                            trySend(SpeechEvent.Error("No speech detected — try again."))
                                            close()
                                        }
                                    })) { "Offline speech recognition could not start." }
                                    armRecognitionTimeout(SpeechRecognitionTimeoutPolicy.Phase.WAITING_FOR_SPEECH)
                                    trySend(SpeechEvent.ReadyForSpeech)
                                }.onFailure { error ->
                                    if (active) {
                                        trySend(SpeechEvent.Error(error.message ?: "Offline speech recognition could not start."))
                                        close()
                                    }
                                }
                            }
                        },
                        { error ->
                            loadingOfflineModel = false
                            if (active) {
                                trySend(SpeechEvent.Error(error.message ?: "Aura's offline speech model could not load."))
                                close()
                            }
                        },
                    )
                }.onFailure { error ->
                    loadingOfflineModel = false
                    if (active) {
                        trySend(SpeechEvent.Error(error.message ?: "Aura's offline speech model could not load."))
                        close()
                    }
                }
            }
        }

        fun recognitionIntent(): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            languageFallbackForTurn.current()?.let { putExtra(RecognizerIntent.EXTRA_LANGUAGE, it) }
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, MAX_RECOGNITION_ALTERNATIVES)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                putStringArrayListExtra(
                    RecognizerIntent.EXTRA_BIASING_STRINGS,
                    ArrayList(RECOGNITION_BIASING_STRINGS),
                )
            }
        }

        createRecognitionListener = { attempt ->
            object : RecognitionListener {
                private fun isCurrentAttempt(): Boolean =
                    active && !offlineRecognitionStarted && recognitionAttemptGate.isCurrent(attempt)

                override fun onReadyForSpeech(params: Bundle?) {
                    if (!isCurrentAttempt()) return
                    rememberWorkingLanguage()
                    armRecognitionTimeout(SpeechRecognitionTimeoutPolicy.Phase.WAITING_FOR_SPEECH)
                    trySend(SpeechEvent.ReadyForSpeech)
                }

                override fun onBeginningOfSpeech() {
                    if (!isCurrentAttempt()) return
                    rememberWorkingLanguage()
                    armRecognitionTimeout(SpeechRecognitionTimeoutPolicy.Phase.SPEAKING)
                    trySend(SpeechEvent.BeginningOfSpeech)
                }

                override fun onRmsChanged(rmsdB: Float) {}

                override fun onBufferReceived(buffer: ByteArray?) {}

                override fun onEndOfSpeech() {
                    if (!isCurrentAttempt()) return
                    platformSpeechEnded = true
                    armRecognitionTimeout(SpeechRecognitionTimeoutPolicy.Phase.WAITING_FOR_FINAL_RESULT)
                    trySend(SpeechEvent.EndOfSpeech)
                }

                override fun onError(error: Int) {
                    if (!isCurrentAttempt()) return
                    if (!SpeechRecognitionTimeoutPolicy.mayRestartAfterPlatformError(platformSpeechEnded)) {
                        clearRecognitionTimeout()
                        trySend(SpeechEvent.Error(SpeechRecognitionErrorMessages.fromCode(error)))
                        close()
                        return
                    }
                    if (
                        OfflineSpeechFallbackPolicy.shouldTryBaseEnglishLocale(
                            errorCode = error,
                            deviceLanguageTag = languageTag,
                            currentLanguageTag = languageFallbackForTurn.current(),
                        ) && languageFallbackForTurn.advance()
                    ) {
                        recognitionAttemptGate.invalidate()
                        clearRecognitionTimeout()
                        recognizer?.destroy()
                        recognizer = null
                        mainHandler.postDelayed({ startRecognizer() }, RESTART_DELAY_MS)
                        return
                    }
                    if (allowOfflineFallback && OfflineSpeechFallbackPolicy.shouldFallbackForLanguageFailure(error, languageTag)) {
                        startOfflineRecognition()
                        return
                    }
                    if (SpeechRecognitionErrorMessages.isLanguageFailure(error) && languageFallbackForTurn.advance()) {
                        recognitionAttemptGate.invalidate()
                        clearRecognitionTimeout()
                        recognizer?.destroy()
                        recognizer = null
                        mainHandler.postDelayed({ startRecognizer() }, RESTART_DELAY_MS)
                        return
                    }
                    if (allowOfflineFallback && OfflineSpeechFallbackPolicy.shouldFallback(error, languageTag)) {
                        startOfflineRecognition()
                        return
                    }
                    clearRecognitionTimeout()
                    trySend(SpeechEvent.Error(SpeechRecognitionErrorMessages.fromCode(error)))
                    close()
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    if (!isCurrentAttempt()) return
                    partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.let {
                            armRecognitionTimeout(SpeechRecognitionTimeoutPolicy.Phase.SPEAKING)
                            trySend(SpeechEvent.Partial(it))
                        }
                }

                override fun onResults(results: Bundle?) {
                    if (!isCurrentAttempt()) return
                    val alternatives = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.map(String::trim)
                        ?.filter(String::isNotBlank)
                        .orEmpty()
                    clearRecognitionTimeout()
                    if (allowOfflineFallback && OfflineSpeechFallbackPolicy.shouldFallbackForEmptyResult(
                            languageTag = languageTag,
                            offlineRecognitionStarted = offlineRecognitionStarted,
                            resultCount = alternatives.size,
                        )
                    ) {
                        startOfflineRecognition()
                        return
                    }
                    trySend(SpeechEvent.Final(alternatives.firstOrNull().orEmpty(), alternatives))
                    close()
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            }
        }

        startRecognizer = {
            if (active) {
                val attempt = recognitionAttemptGate.begin()
                runCatching {
                    val next = if (
                        backend == SpeechRecognitionBackend.ON_DEVICE &&
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                    ) {
                        SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
                    } else {
                        SpeechRecognizer.createSpeechRecognizer(context)
                    }
                    next.also {
                        recognizer = next
                        it.setRecognitionListener(createRecognitionListener(attempt))
                        it.startListening(recognitionIntent())
                        armRecognitionTimeout(SpeechRecognitionTimeoutPolicy.Phase.WAITING_FOR_SPEECH)
                    }
                }.onFailure { error ->
                    if (canUseOffline && error !is SecurityException) {
                        startOfflineRecognition()
                    } else {
                        trySend(SpeechEvent.Error(error.message ?: "Speech recognition could not start."))
                        close()
                    }
                }
            }
        }

        if (backend == SpeechRecognitionBackend.OFFLINE) startOfflineRecognition() else startRecognizer()

        awaitClose {
            active = false
            recognitionAttemptGate.invalidate()
            timeoutCallback?.let(timeoutHandler::removeCallbacks)
            timeoutCallback = null
            mainHandler.removeCallbacksAndMessages(null)
            recognizer?.destroy()
            recognizer = null
            offlineService?.cancel()
            offlineService?.shutdown()
            offlineService = null
            offlineRecognizer?.close()
            offlineRecognizer = null
            offlineModel?.close()
            offlineModel = null
        }
    }

    private companion object {
        const val RESTART_DELAY_MS = 250L
        const val OFFLINE_MODEL_ASSET = "vosk-model-small-en-us-0.15"
        const val OFFLINE_MODEL_DIRECTORY = "aura-offline-speech"
        const val AUDIO_SAMPLE_RATE = 16_000.0f
        const val MAX_RECOGNITION_ALTERNATIVES = 5
        val RECOGNITION_BIASING_STRINGS = listOf(
            "Yo, yo, yo",
            "Aura",
            "T1000",
            "Qwen",
            "Ollama",
            "Waze",
            "VirtualDJ",
            "BeatKulture",
            "ElevenLabs",
        )
    }

}

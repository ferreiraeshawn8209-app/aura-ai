package com.aura.ai.voice

import android.content.Context
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

data class SpeechVoiceOption(
    val id: String,
    val label: String,
    val requiresNetwork: Boolean,
    val gender: String? = null,
)

/**
 * Text-to-speech wrapper. Initializes lazily and exposes a [isSpeaking] state so
 * the UI can pause the microphone while T1000 is talking (avoids self-hearing).
 */
@Singleton
class Speaker @Inject constructor(
    @ApplicationContext private val context: Context,
    private val elevenLabs: ElevenLabsSpeechService,
) {
    private var tts: TextToSpeech? = null
    private var ready = false
    private var initializationResult: CompletableDeferred<Boolean>? = null

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking
    private val _isReady = MutableStateFlow(false)
    val isReady: StateFlow<Boolean> = _isReady.asStateFlow()
    private val _availableVoices = MutableStateFlow<List<SpeechVoiceOption>>(emptyList())
    val availableVoices: StateFlow<List<SpeechVoiceOption>> = _availableVoices.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()
    private val nativeSpeechPlayback = NativeSpeechPlaybackState()
    private val recentSpeechEchoReference = RecentSpeechEchoReference(nowMs = { SystemClock.elapsedRealtime() })
    private val pendingSpeech = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()
    private val speechScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var selectedVoiceId = ""
    private var speechRatePercent = 94
    private var speechPitchPercent = 88
    @Volatile private var speechGeneration = 0
    private var customSpeechJob: Job? = null
    private var nativeSpeechReadyJob: Job? = null
    private var mediaPlayer: MediaPlayer? = null
    private var activePlayback: CompletableDeferred<Unit>? = null
    @Volatile private var currentSpeechText = ""

    fun init() {
        if (ready || initializationResult?.isActive == true) return
        val attempt = CompletableDeferred<Boolean>()
        initializationResult = attempt
        try {
            val engine = TextToSpeech(context) { status ->
                mainHandler.post {
                    if (initializationResult !== attempt) return@post
                    if (status != TextToSpeech.SUCCESS) {
                        tts?.shutdown()
                        tts = null
                        ready = false
                        _isReady.value = false
                        _availableVoices.value = emptyList()
                        initializationResult = null
                        _error.value = "Android's installed text-to-speech engine could not start. Check the phone's Text-to-speech output settings."
                        attempt.complete(false)
                        return@post
                    }

                    ready = true
                    _isReady.value = true
                    _error.value = null
                    tts?.language = Locale.getDefault()
                    refreshVoices()
                    applySelectedVoice()
                    applySpeechStyle()
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            utteranceId?.let { id ->
                                mainHandler.post { if (nativeSpeechPlayback.isCurrent(id)) _isSpeaking.value = true }
                            }
                        }

                        override fun onDone(utteranceId: String?) { finishUtterance(utteranceId, succeeded = true) }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            _error.value = "Android's installed speech engine couldn't speak this reply."
                            finishUtterance(utteranceId, succeeded = false)
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            _error.value = "Android's installed speech engine couldn't speak this reply (error $errorCode)."
                            finishUtterance(utteranceId, succeeded = false)
                        }
                    })
                    attempt.complete(true)
                }
            }
            tts = engine
        } catch (error: Exception) {
            if (initializationResult === attempt) {
                tts = null
                ready = false
                _isReady.value = false
                initializationResult = null
                _error.value = error.message
                    ?.takeIf(String::isNotBlank)
                    ?: "Android's installed text-to-speech engine could not start. Check the phone's Text-to-speech output settings."
                attempt.complete(false)
            }
        }
    }

    fun selectVoice(voiceId: String) {
        selectedVoiceId = voiceId
        _error.value = null
        if (voiceId.startsWith(ELEVENLABS_VOICE_PREFIX)) return
        applySelectedVoice()
    }

    fun setSpeechRate(percent: Int) {
        speechRatePercent = percent.coerceIn(50, 150)
        applySpeechStyle()
    }

    fun setSpeechPitch(percent: Int) {
        speechPitchPercent = percent.coerceIn(50, 150)
        applySpeechStyle()
    }

    private fun refreshVoices() {
        val engineVoices = tts?.voices.orEmpty()
            .filter { it.locale.language.isNotBlank() }
            .sortedWith(compareBy<android.speech.tts.Voice> { voiceGenderOrder(voiceGenderLabel(it.name, it.features)) }
                .thenBy { it.locale.displayName }
                .thenBy { it.name })
        _availableVoices.value = buildList {
            add(SpeechVoiceOption("", "System default · voice type follows your phone setting (${Locale.getDefault().displayName})", false))
            engineVoices.forEachIndexed { index, voice ->
                val voiceType = voiceGenderLabel(voice.name, voice.features)
                val gender = SpeechVoiceGenderPolicy.classify(voice.name, featureHints = voice.features)
                val label = buildString {
                    append(voiceType).append(" · ")
                    append(readableVoiceName(voice.name, index)).append(" · ")
                    append(voice.locale.displayName)
                    append(if (voice.isNetworkConnectionRequired) " · Online" else " · On this phone")
                }
                add(SpeechVoiceOption(voice.name, label, voice.isNetworkConnectionRequired, gender))
            }
        }.distinctBy(SpeechVoiceOption::id)
    }

    private fun readableVoiceName(voiceName: String, index: Int): String {
        val suffix = voiceName.substringAfter('#', "").trim()
        val numberedProviderVoice = Regex(
            "^(?:male|female)[ _-]*(\\d+)(?:[ _-]*(?:local|network))?$",
            RegexOption.IGNORE_CASE,
        ).matchEntire(suffix)
        if (numberedProviderVoice != null) return "Voice ${numberedProviderVoice.groupValues[1]}"

        val readableSuffix = suffix
            .replace(Regex("(?i)\\b(?:local|network)\\b"), "")
            .replace('_', ' ')
            .replace('-', ' ')
            .trim()
        return readableSuffix.takeIf { it.isNotBlank() } ?: "Voice ${index + 1}"
    }

    private fun applySelectedVoice() {
        if (selectedVoiceId.startsWith(ELEVENLABS_VOICE_PREFIX)) return
        val engine = tts ?: return
        val selected = engine.voices.orEmpty().firstOrNull { it.name == selectedVoiceId }
        if (selected != null) {
            engine.voice = selected
        } else {
            selectedVoiceId = ""
            val available = engine.voices.orEmpty()
            val englishMaleVoice = available.firstOrNull {
                it.locale.language.equals(Locale.ENGLISH.language, ignoreCase = true) && isLikelyMale(it) &&
                    !it.isNetworkConnectionRequired
            } ?: available.firstOrNull {
                it.locale.language.equals(Locale.ENGLISH.language, ignoreCase = true) && isLikelyMale(it)
            }
            val localLanguageVoice = available.firstOrNull {
                it.locale.language == Locale.getDefault().language &&
                    !it.isNetworkConnectionRequired && isLikelyMale(it)
            } ?: available.firstOrNull {
                it.locale.language == Locale.getDefault().language && !it.isNetworkConnectionRequired
            } ?: available.firstOrNull { !it.isNetworkConnectionRequired && isLikelyMale(it) }
            val defaultVoice = englishMaleVoice ?: localLanguageVoice
            if (defaultVoice != null) engine.voice = defaultVoice
            else engine.language = Locale.getDefault()
        }
    }

    private fun applySpeechStyle() {
        tts?.setSpeechRate(speechRatePercent / 100f)
        tts?.setPitch(speechPitchPercent / 100f)
    }

    fun speak(text: String) {
        val spokenText = SpeechTextFormatter.clean(text)
        if (spokenText.isBlank()) return
        if (selectedVoiceId.startsWith(ELEVENLABS_VOICE_PREFIX)) {
            val generation = ++speechGeneration
            customSpeechJob?.cancel()
            customSpeechJob = speechScope.launch {
                if (!speakElevenLabsAndWait(spokenText, 90_000, generation) && generation == speechGeneration) {
                    _error.value = SpeechOutputFallbackPolicy.selectedVoiceFailure(_error.value)
                }
            }
            return
        }
        speakNativeWhenReady(spokenText)
    }

    private fun speakNativeWhenReady(text: String) {
        init()
        nativeSpeechReadyJob?.cancel()
        nativeSpeechReadyJob = speechScope.launch {
            if (!awaitNativeReady()) return@launch
            speakNative(text)
        }
    }

    private suspend fun awaitNativeReady(): Boolean {
        if (ready) return true
        init()
        if (ready) return true
        val attempt = initializationResult ?: return false
        val initialized = kotlinx.coroutines.withTimeoutOrNull(NATIVE_INIT_TIMEOUT_MS) {
            attempt.await()
        } == true
        if (initialized && ready) return true
        if (attempt.isActive) {
            withContext(Dispatchers.Main.immediate) {
                if (initializationResult === attempt) {
                    tts?.shutdown()
                    tts = null
                    ready = false
                    _isReady.value = false
                    initializationResult = null
                    _error.value = "Android's installed text-to-speech engine did not become ready. Check the phone's Text-to-speech output settings."
                    attempt.complete(false)
                }
            }
        }
        return false
    }

    private fun speakNative(text: String) {
        if (!ready || text.isBlank()) return
        _error.value = null
        val utteranceId = UUID.randomUUID().toString()
        nativeSpeechPlayback.begin(utteranceId, text)
        rememberSpeech(text)
        val result = tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId) ?: TextToSpeech.ERROR
        if (result != TextToSpeech.SUCCESS) {
            _error.value = "Android's installed speech engine couldn't start this reply (error $result)."
            finishUtterance(utteranceId, succeeded = false)
        }
    }

    fun isLikelySpeechEcho(transcript: String): Boolean {
        val activeSpeech = nativeSpeechPlayback.currentText().ifBlank { currentSpeechText }
        val speechReference = recentSpeechEchoReference.forRecognition(activeSpeech)
        return SpeechEchoMatcher.isLikelyEcho(speechReference, transcript)
    }

    suspend fun speakAndWait(text: String, timeoutMs: Long = 60_000, queue: Boolean = false): Boolean {
        val spokenText = SpeechTextFormatter.clean(text)
        if (spokenText.isBlank()) return false
        init()
        if (selectedVoiceId.startsWith(ELEVENLABS_VOICE_PREFIX)) {
            _error.value = null
            val generation = ++speechGeneration
            customSpeechJob?.cancel()
            if (speakElevenLabsAndWait(spokenText, timeoutMs, generation)) return true
            if (generation == speechGeneration) {
                _error.value = SpeechOutputFallbackPolicy.selectedVoiceFailure(_error.value)
            }
            return false
        }
        return speakNativeAndWait(spokenText, timeoutMs, queue)
    }

    private suspend fun speakNativeAndWait(
        text: String,
        timeoutMs: Long,
        queue: Boolean,
    ): Boolean {
        if (text.isBlank()) return false
        _error.value = null
        if (!awaitNativeReady()) {
            if (_error.value.isNullOrBlank()) {
                _error.value = "Android's installed text-to-speech engine did not become ready. Check the phone's Text-to-speech output settings."
            }
            return false
        }

        val utteranceId = UUID.randomUUID().toString()
        val completion = CompletableDeferred<Boolean>()
        nativeSpeechPlayback.begin(utteranceId, text)
        pendingSpeech[utteranceId] = completion
        rememberSpeech(text)
        val queueMode = if (queue) TextToSpeech.QUEUE_ADD else TextToSpeech.QUEUE_FLUSH
        val result = tts?.speak(text, queueMode, null, utteranceId) ?: TextToSpeech.ERROR
        if (result != TextToSpeech.SUCCESS) {
            _error.value = "Android's installed speech engine couldn't start this reply (error $result)."
            pendingSpeech.remove(utteranceId)?.complete(false)
            clearNativeSpeechIfCurrent(utteranceId)
            return false
        }
        try {
            val completed = withTimeoutOrNull(timeoutMs) { completion.await() }
            if (completed == null) {
                stopNativeUtterance(utteranceId)
                _error.value = "Android's installed speech engine took too long to finish this reply."
                return false
            }
            if (!completed) return false
            return true
        } catch (cancelled: CancellationException) {
            stopNativeUtterance(utteranceId)
            throw cancelled
        }
    }

    /** Play the exact audio returned by ElevenLabs voice design so users can compare samples before saving one. */
    suspend fun playAudioPreview(audio: ByteArray, spokenText: String, timeoutMs: Long = 60_000) {
        require(audio.isNotEmpty()) { "The voice sample was empty." }
        withContext(Dispatchers.Main.immediate) { stop() }
        val generation = speechGeneration
        val completion = CompletableDeferred<Unit>()
        activePlayback = completion
        rememberSpeech(spokenText)
        _isSpeaking.value = true
        var audioFile: File? = null
        var player: MediaPlayer? = null
        try {
            val generatedFile = withContext(Dispatchers.IO) {
                File.createTempFile("aura-voice-design-", ".mp3", context.cacheDir).apply { writeBytes(audio) }
            }
            audioFile = generatedFile
            withContext(Dispatchers.Main.immediate) {
                if (generation != speechGeneration) {
                    completion.complete(Unit)
                    return@withContext
                }
                val nextPlayer = MediaPlayer()
                player = nextPlayer
                mediaPlayer = nextPlayer
                nextPlayer.setOnPreparedListener { prepared ->
                    if (generation == speechGeneration) runCatching { prepared.start() }
                        .onFailure { completion.completeExceptionally(it) }
                    else completion.complete(Unit)
                }
                nextPlayer.setOnCompletionListener { completion.complete(Unit) }
                nextPlayer.setOnErrorListener { _, _, _ ->
                    completion.completeExceptionally(IOException("The voice sample could not play on this phone."))
                    true
                }
                nextPlayer.setDataSource(generatedFile.absolutePath)
                nextPlayer.prepareAsync()
            }
            withTimeout(timeoutMs) { completion.await() }
        } finally {
            if (activePlayback === completion) activePlayback = null
            withContext(Dispatchers.Main.immediate) {
                if (mediaPlayer === player) {
                    runCatching { player?.stop() }
                    player?.release()
                    mediaPlayer = null
                } else if (player != null && mediaPlayer !== player) {
                    player?.release()
                }
            }
            withContext(Dispatchers.IO) { audioFile?.delete() }
            if (generation == speechGeneration) {
                stopRememberingSpeech()
                _isSpeaking.value = false
            }
        }
    }

    private suspend fun stopNativeUtterance(utteranceId: String) {
        withContext(NonCancellable + Dispatchers.Main.immediate) {
            pendingSpeech.remove(utteranceId)?.complete(false)
            if (nativeSpeechPlayback.isCurrent(utteranceId)) {
                clearNativeSpeechIfCurrent(utteranceId)
                tts?.stop()
            }
        }
    }

    private suspend fun speakElevenLabsAndWait(text: String, timeoutMs: Long, generation: Int): Boolean {
        withContext(Dispatchers.Main.immediate) { stopNativeSpeech() }
        val voiceId = selectedVoiceId.removePrefix(ELEVENLABS_VOICE_PREFIX)
        if (text.length > 5_000) {
            _error.value = "This ElevenLabs voice reply is over 5,000 characters."
            return false
        }
        _error.value = null
        rememberSpeech(text)
        _isSpeaking.value = true
        val completion = CompletableDeferred<Unit>()
        activePlayback = completion
        var audioFile: File? = null
        var player: MediaPlayer? = null
        try {
            val audio = withTimeout(timeoutMs) { elevenLabs.synthesize(voiceId, text, speechRatePercent) }
            if (generation != speechGeneration) return false
            val generatedFile = withContext(Dispatchers.IO) {
                File.createTempFile("aura-elevenlabs-", ".mp3", context.cacheDir).apply { writeBytes(audio) }
            }
            audioFile = generatedFile
            if (generation != speechGeneration) return false

            withContext(Dispatchers.Main.immediate) {
                if (generation != speechGeneration) {
                    completion.complete(Unit)
                    return@withContext
                }
                val nextPlayer = MediaPlayer()
                player = nextPlayer
                mediaPlayer = nextPlayer
                nextPlayer.setOnPreparedListener { prepared ->
                    if (generation == speechGeneration) {
                        runCatching { prepared.start() }
                            .onFailure { completion.completeExceptionally(it) }
                    } else {
                        completion.complete(Unit)
                    }
                }
                nextPlayer.setOnCompletionListener { completion.complete(Unit) }
                nextPlayer.setOnErrorListener { _, _, _ ->
                    completion.completeExceptionally(IOException("The ElevenLabs audio could not play on this phone."))
                    true
                }
                nextPlayer.setDataSource(generatedFile.absolutePath)
                nextPlayer.prepareAsync()
            }
            withTimeout(timeoutMs) { completion.await() }
            return generation == speechGeneration
        } catch (error: TimeoutCancellationException) {
            _error.value = "ElevenLabs took too long to speak."
            return false
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            _error.value = error.message ?: "The selected ElevenLabs voice failed."
            return false
        } finally {
            if (activePlayback === completion) activePlayback = null
            withContext(Dispatchers.Main.immediate) {
                if (mediaPlayer === player) {
                    runCatching { player?.stop() }
                    player?.release()
                    mediaPlayer = null
                } else if (player != null && mediaPlayer !== player) {
                    player?.release()
                }
            }
            withContext(Dispatchers.IO) { audioFile?.delete() }
            if (generation == speechGeneration) {
                stopRememberingSpeech()
                _isSpeaking.value = false
            }
        }
    }

    private fun finishUtterance(utteranceId: String?, succeeded: Boolean = true) {
        if (utteranceId == null) return
        mainHandler.post {
            pendingSpeech.remove(utteranceId)?.complete(succeeded)
            clearNativeSpeechIfCurrent(utteranceId)
        }
    }

    private fun clearNativeSpeechIfCurrent(utteranceId: String) {
        if (!nativeSpeechPlayback.finish(utteranceId)) return
        stopRememberingSpeech()
        _isSpeaking.value = false
    }

    private fun stopNativeSpeech() {
        stopRememberingSpeech()
        nativeSpeechPlayback.stop()
        tts?.stop()
        _isSpeaking.value = false
        pendingSpeech.values.forEach { it.complete(false) }
        pendingSpeech.clear()
    }

    fun stop() {
        speechGeneration++
        customSpeechJob?.cancel()
        customSpeechJob = null
        nativeSpeechReadyJob?.cancel()
        nativeSpeechReadyJob = null
        stopRememberingSpeech()
        activePlayback?.complete(Unit)
        nativeSpeechPlayback.stop()
        mainHandler.post {
            mediaPlayer?.let { player ->
                runCatching { player.stop() }
                player.release()
            }
            mediaPlayer = null
        }
        tts?.stop()
        _isSpeaking.value = false
        pendingSpeech.values.forEach { it.complete(false) }
        pendingSpeech.clear()
    }

    fun shutdown() {
        stop()
        tts?.shutdown()
        tts = null
        ready = false
        _isReady.value = false
        initializationResult?.complete(false)
        initializationResult = null
        pendingSpeech.values.forEach { it.complete(false) }
        pendingSpeech.clear()
        speechScope.cancel()
    }

    private fun rememberSpeech(text: String) {
        currentSpeechText = text
        recentSpeechEchoReference.playbackStarted(text)
    }

    private fun stopRememberingSpeech() {
        recentSpeechEchoReference.playbackStopped(currentSpeechText)
        currentSpeechText = ""
    }

    private fun isLikelyMale(voice: android.speech.tts.Voice): Boolean =
        SpeechVoiceGenderPolicy.classify(voice.name, featureHints = voice.features) == "male"

    private fun voiceGenderLabel(voiceName: String, featureHints: Set<String> = emptySet()): String =
        SpeechVoiceGenderPolicy.label(voiceName, featureHints)

    private fun voiceGenderOrder(label: String): Int = when (label) {
        "Male voice" -> 0
        "Female voice" -> 1
        else -> 2
    }

    private companion object {
        const val ELEVENLABS_VOICE_PREFIX = "elevenlabs:"
        const val NATIVE_INIT_TIMEOUT_MS = 5_000L
    }
}

private fun String.normalizedSpeechText(): String =
    lowercase(Locale.ROOT).filter(Char::isLetterOrDigit)

package com.aura.ai.voice.wake

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import javax.inject.Inject

class WakeWordDetector @Inject constructor(
    private val context: Context
) {
    private val audioManager: AudioManager
        get() = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    fun detectWakeWord(text: String): Boolean {
        return WakePhraseMatcher.matches(text)
    }

    fun requestAudioFocus(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()

            val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(audioAttributes)
                .build()

            audioManager.requestAudioFocus(focusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(
                null,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
            ) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }
    }

    fun abandonAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioManager.abandonAudioFocusRequest(AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).build())
        } else {
            @Suppress("DEPRECATION")
            audioManager.abandonAudioFocus(null)
        }
    }
}

internal object WakePhraseMatcher {
    // Offline ASR often transcribes the spoken "yo" as "you", "yoo", or the
    // South African pronunciation "yoh". On some South African voices it can
    // also return "yeah", "yeh", "ya", or "yah", and it may merge all three
    // syllables into one token. Accept those narrow homophones so the user's
    // chosen wake phrase survives normal offline-ASR variation.
    // Keep the requested three-word trigger strict while also supporting the
    // requested phrase when the recognizer uses those common homophones.
    private const val YO_WAKE_TOKEN = "(?:yo|yoh|you|yoo|yeah|yeh|ya|yah)"
    private val yoPhrase = Regex(
        "(?:\\b$YO_WAKE_TOKEN(?:[\\s,.:;!?-]+$YO_WAKE_TOKEN){2}\\b|\\b(?:$YO_WAKE_TOKEN){3}\\b)",
        RegexOption.IGNORE_CASE,
    )
    private val partialYoPhrase = Regex(
        "^\\s*(?:$YO_WAKE_TOKEN(?:[\\s,.:;!?-]+$YO_WAKE_TOKEN){0,2}|(?:$YO_WAKE_TOKEN){2,3})[\\s,.:;!?-]*$",
        RegexOption.IGNORE_CASE,
    )
    private val sleepCommand = Regex(
        "^(?:please\\s+)?(?:go\\s+to\\s+sleep|sleep|stop\\s+listening|that(?:'s|\\s+is)\\s+all)[.!?\\s]*$",
        RegexOption.IGNORE_CASE,
    )

    fun matches(text: String): Boolean = yoPhrase.containsMatchIn(text)

    fun isPartial(text: String): Boolean = partialYoPhrase.matches(text)

    fun isSleepCommand(text: String): Boolean = sleepCommand.matches(text.trim())

    fun strip(text: String): String = yoPhrase.replaceFirst(text, "")
        .trim()
        .trimStart(',', '.', ':', ';', '-', '!', '?', ' ')
        .take(700)
}

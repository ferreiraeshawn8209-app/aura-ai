package com.aura.ai.voice

import com.aura.ai.data.settings.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class ElevenLabsVoice(
    val id: String,
    val name: String,
    val gender: String,
    val category: String,
    val accent: String? = null,
)

data class ElevenLabsVoiceDesignPreview(
    val generatedVoiceId: String,
    val audioBase64: String,
    val index: Int,
    val styleId: String = AustrianVoiceDesignStyle.CINEMATIC.id,
)

internal data class ElevenLabsVoicePage(
    val voices: List<ElevenLabsVoice>,
    val hasMore: Boolean,
    val nextPageToken: String?,
)

@Singleton
class ElevenLabsSpeechService @Inject constructor(
    private val httpClient: OkHttpClient,
    private val settings: SettingsRepository,
) {
    suspend fun loadSavedVoices(apiKey: String): List<ElevenLabsVoice> = withContext(Dispatchers.IO) {
        val key = apiKey.trim()
        if (key.length < 16 || key.any { it == '\r' || it == '\n' }) {
            throw IOException("Paste a valid ElevenLabs API key, then load your voices.")
        }
        val client = httpClient.newBuilder()
            .callTimeout(45, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .build()
        val savedVoices = linkedMapOf<String, ElevenLabsVoice>()
        val seenPageTokens = mutableSetOf<String>()
        var nextPageToken: String? = null
        repeat(MAX_VOICE_LIST_PAGES) {
            val url = VOICE_LIST_URL.toHttpUrl().newBuilder()
                .addQueryParameter("voice_type", "saved")
                .addQueryParameter("page_size", VOICE_PAGE_SIZE.toString())
                .apply { nextPageToken?.let { token -> addQueryParameter("next_page_token", token) } }
                .build()
            val request = Request.Builder()
                .url(url)
                .header("xi-api-key", key)
                .get()
                .build()
            val page = executeCancellable(client.newCall(request)) { response ->
                if (!response.isSuccessful) throw IOException(errorMessage(response.code, "load voices"))
                ElevenLabsVoiceParser.parsePage(response.body?.string().orEmpty())
            }
            page.voices.forEach { voice -> savedVoices.putIfAbsent(voice.id, voice) }
            if (!page.hasMore) return@withContext savedVoices.values.toList()

            val token = page.nextPageToken?.takeIf(String::isNotBlank)
                ?: throw IOException("ElevenLabs said more voices are available but did not return a page token.")
            if (!seenPageTokens.add(token)) {
                throw IOException("ElevenLabs repeated a voice-list page token. Try loading voices again.")
            }
            nextPageToken = token
        }
        throw IOException("ElevenLabs returned too many voice-list pages. Narrow your saved voices and try again.")
    }

    /** Generate sample voices only after the user explicitly requests a design. This consumes account credits. */
    suspend fun designVoice(
        apiKey: String,
        voiceDescription: String,
        previewText: String,
        styleId: String = AustrianVoiceDesignStyle.CINEMATIC.id,
    ): List<ElevenLabsVoiceDesignPreview> = withContext(Dispatchers.IO) {
        val key = apiKey.trim()
        if (key.length < 16 || key.any { it == '\r' || it == '\n' }) {
            throw IOException("Paste a valid ElevenLabs API key, then create the voice.")
        }
        val description = voiceDescription.trim()
        val sample = previewText.trim()
        if (description.length !in 20..1_000 || sample.length !in 100..1_000) {
            throw IOException("ElevenLabs needs a voice description of 20–1,000 characters and sample text of 100–1,000 characters.")
        }
        val body = buildJsonObject {
            put("voice_description", description)
            put("text", sample)
        }.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val request = Request.Builder()
            .url(VOICE_DESIGN_URL)
            .header("xi-api-key", key)
            .post(body)
            .build()
        val client = httpClient.newBuilder().callTimeout(90, TimeUnit.SECONDS).readTimeout(90, TimeUnit.SECONDS).build()
        executeCancellable(client.newCall(request)) { response ->
            if (!response.isSuccessful) throw IOException(errorMessage(response.code, "design a voice"))
            ElevenLabsVoiceParser.parseDesignPreviews(response.body?.string().orEmpty())
                .map { it.copy(styleId = AustrianVoiceDesignStyle.fromId(styleId).id) }
        }
    }

    suspend fun saveDesignedVoice(
        apiKey: String,
        generatedVoiceId: String,
        voiceName: String,
        voiceDescription: String,
    ): String = withContext(Dispatchers.IO) {
        val key = apiKey.trim()
        if (key.length < 16 || key.any { it == '\r' || it == '\n' }) {
            throw IOException("Paste a valid ElevenLabs API key, then save the voice.")
        }
        if (!VOICE_ID.matches(generatedVoiceId)) throw IOException("Choose one of the generated voice samples.")
        val name = voiceName.trim().takeIf(String::isNotBlank)
            ?: throw IOException("Enter a name for the new voice.")
        val description = voiceDescription.trim().takeIf(String::isNotBlank)
            ?: throw IOException("The voice description is missing.")
        val body = buildJsonObject {
            put("voice_name", name)
            put("voice_description", description)
            put("generated_voice_id", generatedVoiceId)
            put("labels", buildJsonObject {
                put("gender", "male")
                put("accent", "Austrian German")
            })
        }.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val request = Request.Builder()
            .url(VOICE_SAVE_DESIGN_URL)
            .header("xi-api-key", key)
            .post(body)
            .build()
        val client = httpClient.newBuilder().callTimeout(45, TimeUnit.SECONDS).readTimeout(45, TimeUnit.SECONDS).build()
        executeCancellable(client.newCall(request)) { response ->
            if (!response.isSuccessful) throw IOException(errorMessage(response.code, "save the voice"))
            ElevenLabsVoiceParser.parseSavedVoiceId(response.body?.string().orEmpty())
        }
    }

    suspend fun synthesize(voiceId: String, text: String, speechRatePercent: Int = 100): ByteArray = withContext(Dispatchers.IO) {
        val key = settings.elevenLabsApiKey()
            ?: throw IOException("Add your ElevenLabs key in Aura Settings on this phone.")
        if (!VOICE_ID.matches(voiceId)) throw IOException("Choose one of your loaded ElevenLabs voices.")
        val cleanText = text.trim()
        if (cleanText.isBlank() || cleanText.length > MAX_TEXT_LENGTH) {
            throw IOException("This voice reply is empty or longer than 5,000 characters.")
        }
        val body = buildJsonObject {
            put("text", cleanText)
            put("model_id", "eleven_flash_v2_5")
            // Keep ElevenLabs' saved voice character settings, while honoring Aura's
            // speaking-speed control within the provider's supported range.
            put("voice_settings", buildJsonObject {
                put("speed", speechRatePercent.coerceIn(70, 120) / 100.0)
            })
        }.toString()
            .toRequestBody("application/json; charset=utf-8".toMediaType())
        val request = Request.Builder()
            .url("https://api.elevenlabs.io/v1/text-to-speech/$voiceId?output_format=mp3_44100_128")
            .header("xi-api-key", key)
            .post(body)
            .build()
        val client = httpClient.newBuilder()
            .callTimeout(90, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .build()
        executeCancellable(client.newCall(request)) { response ->
            if (!response.isSuccessful) throw IOException(errorMessage(response.code, "create speech"))
            response.body?.bytes()?.takeIf { it.isNotEmpty() }
                ?: throw IOException("ElevenLabs returned no audio.")
        }
    }

    /** Cancel the active request promptly when voice playback is interrupted. */
    private suspend fun <T> executeCancellable(call: Call, consume: (Response) -> T): T =
        suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, error: IOException) {
                    continuation.resumeWithException(error)
                }

                override fun onResponse(call: Call, response: Response) {
                    val result = try {
                        response.use(consume)
                    } catch (error: Exception) {
                        continuation.resumeWithException(error)
                        return
                    }
                    continuation.resume(result)
                }
            })
        }

    private fun errorMessage(code: Int, action: String): String = when (code) {
        401 -> "ElevenLabs rejected this API key. Check that it was pasted correctly and has not expired."
        403 -> if (action == "load voices") {
            "ElevenLabs blocked voice listing. Check that this key has Voices read access and that its IP restriction allows this phone's network."
        } else {
            "ElevenLabs blocked speech generation. Check that this key has Voice generation access and that its IP restriction allows this phone's network."
        }
        404 -> "That ElevenLabs voice is unavailable. Load your voices again."
        429 -> "ElevenLabs is busy or the account has reached its usage limit. Try again shortly."
        422 -> if (action == "design a voice") {
            "ElevenLabs rejected the voice design. Sample text must be 100–1,000 characters."
        } else {
            "ElevenLabs rejected the voice request. Check the voice details and try again."
        }
        else -> "Aura could not $action with ElevenLabs ($code)."
    }

    private companion object {
        const val VOICE_LIST_URL = "https://api.elevenlabs.io/v2/voices"
        const val VOICE_DESIGN_URL = "https://api.elevenlabs.io/v1/text-to-voice/design"
        const val VOICE_SAVE_DESIGN_URL = "https://api.elevenlabs.io/v1/text-to-voice"
        const val VOICE_PAGE_SIZE = 100
        const val MAX_VOICE_LIST_PAGES = 100
        const val MAX_TEXT_LENGTH = 5_000
        val VOICE_ID = Regex("^[A-Za-z0-9_-]{6,100}$")
    }
}

internal object ElevenLabsVoiceParser {
    private val json = Json { ignoreUnknownKeys = true }
    private val voiceIdPattern = Regex("^[A-Za-z0-9_-]{6,100}$")

    fun parse(payload: String): List<ElevenLabsVoice> = parsePage(payload).voices

    fun parsePage(payload: String): ElevenLabsVoicePage {
        val root = try {
            json.parseToJsonElement(payload).jsonObject
        } catch (_: SerializationException) {
            throw IOException("ElevenLabs returned an unreadable voice list.")
        } catch (_: IllegalArgumentException) {
            throw IOException("ElevenLabs returned an unreadable voice list.")
        }
        val entries = try {
            root["voices"]?.jsonArray
        } catch (_: IllegalArgumentException) {
            null
        } ?: return ElevenLabsVoicePage(emptyList(), hasMore = false, nextPageToken = null)

        val voices = entries.mapNotNull { entry ->
            val voice = runCatching { entry.jsonObject }.getOrNull() ?: return@mapNotNull null
            val id = voice["voice_id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val name = voice["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (!voiceIdPattern.matches(id) || name.isBlank()) return@mapNotNull null
            val labels = runCatching { voice["labels"]?.jsonObject }.getOrNull()
            val suppliedGender = labels?.get("gender")?.jsonPrimitive?.contentOrNull
            val gender = SpeechVoiceGenderPolicy.classify(name, suppliedGender) ?: "other"
            val category = voice["category"]?.jsonPrimitive?.contentOrNull?.ifBlank { "saved" } ?: "saved"
            val suppliedAccent = labels?.get("accent")?.jsonPrimitive?.contentOrNull?.trim()?.takeIf(String::isNotBlank)
            val accent = suppliedAccent ?: "Austrian German".takeIf { name.contains("Austrian", ignoreCase = true) }
            ElevenLabsVoice(id = id, name = name, gender = gender, category = category, accent = accent)
        }
        val hasMore = runCatching { root["has_more"]?.jsonPrimitive?.booleanOrNull }.getOrNull() ?: false
        val nextPageToken = runCatching {
            root["next_page_token"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf(String::isNotBlank)
        }.getOrNull()
        return ElevenLabsVoicePage(voices, hasMore, nextPageToken)
    }

    fun parseDesignPreviews(payload: String): List<ElevenLabsVoiceDesignPreview> {
        val root = runCatching { json.parseToJsonElement(payload).jsonObject }.getOrNull()
            ?: throw IOException("ElevenLabs returned unreadable voice samples.")
        val previews = runCatching { root["previews"]?.jsonArray }.getOrNull().orEmpty()
        val parsed = previews.mapIndexedNotNull { index, element ->
            val preview = runCatching { element.jsonObject }.getOrNull() ?: return@mapIndexedNotNull null
            val generatedId = preview["generated_voice_id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val audio = preview["audio_base_64"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (!voiceIdPattern.matches(generatedId) || audio.isBlank()) return@mapIndexedNotNull null
            ElevenLabsVoiceDesignPreview(generatedVoiceId = generatedId, audioBase64 = audio, index = index + 1)
        }
        if (parsed.isEmpty()) throw IOException("ElevenLabs did not return any playable voice samples.")
        return parsed
    }

    fun parseSavedVoiceId(payload: String): String {
        val root = runCatching { json.parseToJsonElement(payload).jsonObject }.getOrNull()
            ?: throw IOException("ElevenLabs returned an unreadable saved voice.")
        return root["voice_id"]?.jsonPrimitive?.contentOrNull?.trim()
            ?.takeIf(voiceIdPattern::matches)
            ?: throw IOException("ElevenLabs saved the voice but returned no usable voice ID.")
    }
}

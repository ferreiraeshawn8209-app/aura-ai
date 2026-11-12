package com.aura.ai.voice

import com.aura.ai.data.settings.SettingsRepository
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Call
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class ElevenLabsSpeechServiceTest {
    @Test
    fun listsSavedVoicesWithTheReadKeyAndParsesVoiceLabels() = runBlocking {
        val captured = AtomicReference<Request>()
        val settings = mock<SettingsRepository>()
        val service = service(settings, captured) {
            response(
                it,
                200,
                """{"voices":[{"voice_id":"Voice_123","name":"My Voice","category":"cloned","labels":{"gender":"male","accent":"Austrian"}}]}""",
            )
        }

        val voices = service.loadSavedVoices("unit-test-api-key")

        assertEquals("GET", captured.get().method)
        assertEquals("saved", captured.get().url.queryParameter("voice_type"))
        assertEquals("100", captured.get().url.queryParameter("page_size"))
        assertEquals("unit-test-api-key", captured.get().header("xi-api-key"))
        assertEquals(listOf(ElevenLabsVoice("Voice_123", "My Voice", "male", "cloned", "Austrian")), voices)
    }

    @Test
    fun identifiesAuraAustrianDeepMaleVoicesWhenProviderOmitsLabels() = runBlocking {
        val settings = mock<SettingsRepository>()
        val service = service(settings, AtomicReference()) {
            response(
                it,
                200,
                """{"voices":[{"voice_id":"Voice_123","name":"Aura Austrian Deep Male 2","category":"generated"}]}""",
            )
        }

        val voices = service.loadSavedVoices("unit-test-api-key")

        assertEquals(listOf(ElevenLabsVoice(
            "Voice_123",
            "Aura Austrian Deep Male 2",
            "male",
            "generated",
            "Austrian German",
        )), voices)
    }

    @Test
    fun generatesVoiceDesignSamplesOnlyThroughTheExplicitDesignRequest() = runBlocking {
        val captured = AtomicReference<Request>()
        val settings = mock<SettingsRepository>()
        val service = service(settings, captured) {
            response(
                it,
                200,
                """{"previews":[{"generated_voice_id":"Generated_123","audio_base_64":"YXVkaW8="}]}""",
            )
        }

        val previewText = "Yo, yo, yo. I'm Aura. I can help you plan your day, find a song, or sort out a task. Tell me what you need, and we'll take it one step at a time. I'll keep it simple, speak clearly, and stay with you while you work through it."
        val previews = service.designVoice("unit-test-api-key", "Deep Austrian male voice", previewText)

        assertEquals("POST", captured.get().method)
        assertEquals("/v1/text-to-voice/design", captured.get().url.encodedPath)
        assertEquals("unit-test-api-key", captured.get().header("xi-api-key"))
        val body = Json.parseToJsonElement(captured.get().body!!.let { requestBody ->
            Buffer().also(requestBody::writeTo).readUtf8()
        }).jsonObject
        assertEquals("Deep Austrian male voice", body["voice_description"]?.jsonPrimitive?.content)
        assertEquals(previewText, body["text"]?.jsonPrimitive?.content)
        assertEquals(listOf(ElevenLabsVoiceDesignPreview("Generated_123", "YXVkaW8=", 1)), previews)
    }

    @Test
    fun savesTheChosenVoiceDesignAndReturnsItsSavedVoiceId() = runBlocking {
        val captured = AtomicReference<Request>()
        val settings = mock<SettingsRepository>()
        val service = service(settings, captured) {
            response(it, 200, """{"voice_id":"Voice_123"}""")
        }

        val voiceId = service.saveDesignedVoice(
            apiKey = "unit-test-api-key",
            generatedVoiceId = "Generated_123",
            voiceName = "Aura Austrian Deep Male 1",
            voiceDescription = "Deep Austrian male voice",
        )

        assertEquals("Voice_123", voiceId)
        assertEquals("POST", captured.get().method)
        assertEquals("/v1/text-to-voice", captured.get().url.encodedPath)
        assertEquals("unit-test-api-key", captured.get().header("xi-api-key"))
        val body = Json.parseToJsonElement(captured.get().body!!.let { requestBody ->
            Buffer().also(requestBody::writeTo).readUtf8()
        }).jsonObject
        assertEquals("Generated_123", body["generated_voice_id"]?.jsonPrimitive?.content)
        assertEquals("Aura Austrian Deep Male 1", body["voice_name"]?.jsonPrimitive?.content)
        val labels = body["labels"]?.jsonObject
        assertEquals("male", labels?.get("gender")?.jsonPrimitive?.content)
        assertEquals("Austrian German", labels?.get("accent")?.jsonPrimitive?.content)
    }

    @Test
    fun followsVoiceListPagesSoSavedVoicesBeyondTheFirstHundredAreAvailable() = runBlocking {
        val requests = mutableListOf<Request>()
        val settings = mock<SettingsRepository>()
        val service = service(settings, AtomicReference()) { request ->
            requests += request
            if (request.url.queryParameter("next_page_token").isNullOrBlank()) {
                response(
                    request,
                    200,
                    """{"voices":[{"voice_id":"First_123","name":"First voice"}],"has_more":true,"next_page_token":"next/page 2"}""",
                )
            } else {
                response(
                    request,
                    200,
                    """{"voices":[{"voice_id":"MyVoice_123","name":"My custom voice","labels":{"gender":"male"}}],"has_more":false,"next_page_token":null}""",
                )
            }
        }

        val voices = service.loadSavedVoices("unit-test-api-key")

        assertEquals(2, requests.size)
        assertEquals("saved", requests[1].url.queryParameter("voice_type"))
        assertEquals("100", requests[1].url.queryParameter("page_size"))
        assertEquals("next/page 2", requests[1].url.queryParameter("next_page_token"))
        assertEquals(listOf("First_123", "MyVoice_123"), voices.map(ElevenLabsVoice::id))
    }

    @Test
    fun reportsVoiceListingPermissionAndPossibleIpBlockWithoutClaimingGenerationPermissionIsRequired() = runBlocking {
        val settings = mock<SettingsRepository>()
        val service = service(settings, AtomicReference()) {
            response(it, 403, """{"detail":"forbidden"}""")
        }

        val error = runCatching { service.loadSavedVoices("unit-test-api-key") }.exceptionOrNull()

        assertTrue(error is IOException)
        assertTrue(error?.message.orEmpty().contains("Voices read access"))
        assertTrue(error?.message.orEmpty().contains("IP restriction"))
        assertTrue(!error?.message.orEmpty().contains("Voice generation access")!!)
    }

    @Test
    fun distinguishesAnInvalidOrExpiredKeyFromAKeyPermissionFailure() = runBlocking {
        val settings = mock<SettingsRepository>()
        val service = service(settings, AtomicReference()) {
            response(it, 401, """{"detail":"unauthorized"}""")
        }

        val error = runCatching { service.loadSavedVoices("unit-test-api-key") }.exceptionOrNull()

        assertTrue(error is IOException)
        assertTrue(error?.message.orEmpty().contains("pasted correctly"))
        assertTrue(error?.message.orEmpty().contains("expired"))
        assertTrue(!error?.message.orEmpty().contains("Voices read access")!!)
    }

    @Test
    fun reportsVoiceGenerationPermissionAndPossibleIpBlockWhenSpeechIsDenied() = runBlocking {
        val settings = mock<SettingsRepository>()
        whenever(settings.elevenLabsApiKey()).thenReturn("unit-test-api-key")
        val service = service(settings, AtomicReference()) {
            response(it, 403, """{"detail":"forbidden"}""")
        }

        val error = runCatching { service.synthesize("Voice_123", "Hello there.") }.exceptionOrNull()

        assertTrue(error is IOException)
        assertTrue(error?.message.orEmpty().contains("Voice generation access"))
        assertTrue(error?.message.orEmpty().contains("IP restriction"))
    }

    @Test
    fun postsSpeechWithTheSavedGenerationKeyAndSelectedVoice() = runBlocking {
        val captured = AtomicReference<Request>()
        val settings = mock<SettingsRepository>()
        whenever(settings.elevenLabsApiKey()).thenReturn("unit-test-api-key")
        val service = service(settings, captured) {
            response(it, 200, "fake-mp3", "audio/mpeg")
        }

        val audio = service.synthesize("Voice_123", "Hello there.", speechRatePercent = 94)

        assertEquals("POST", captured.get().method)
        assertEquals("/v1/text-to-speech/Voice_123", captured.get().url.encodedPath)
        assertEquals("unit-test-api-key", captured.get().header("xi-api-key"))
        val body = Buffer().also { captured.get().body!!.writeTo(it) }.readUtf8()
        val json = Json.parseToJsonElement(body).jsonObject
        assertEquals("Hello there.", json.getValue("text").jsonPrimitive.content)
        assertEquals("eleven_flash_v2_5", json.getValue("model_id").jsonPrimitive.content)
        assertEquals(0.94, json.getValue("voice_settings").jsonObject.getValue("speed").jsonPrimitive.content.toDouble(), 0.001)
        assertEquals("fake-mp3", audio.decodeToString())
    }

    @Test
    fun clampsElevenLabsSpeakingSpeedToTheProviderRange() = runBlocking {
        val captured = AtomicReference<Request>()
        val settings = mock<SettingsRepository>()
        whenever(settings.elevenLabsApiKey()).thenReturn("unit-test-api-key")
        val service = service(settings, captured) {
            response(it, 200, "fake-mp3", "audio/mpeg")
        }

        service.synthesize("Voice_123", "Hello there.", speechRatePercent = 150)

        val body = Buffer().also { captured.get().body!!.writeTo(it) }.readUtf8()
        val voiceSettings = Json.parseToJsonElement(body).jsonObject.getValue("voice_settings").jsonObject
        assertEquals(1.2, voiceSettings.getValue("speed").jsonPrimitive.content.toDouble(), 0.001)
    }

    @Test
    fun cancellingVoiceGenerationCancelsItsInFlightHttpCall() = runBlocking {
        val requestEntered = CountDownLatch(1)
        val releaseRequest = CountDownLatch(1)
        val activeCall = AtomicReference<Call?>()
        val settings = mock<SettingsRepository>()
        whenever(settings.elevenLabsApiKey()).thenReturn("unit-test-api-key")
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                activeCall.set(chain.call())
                requestEntered.countDown()
                check(releaseRequest.await(5, TimeUnit.SECONDS)) { "Test request was not released" }
                response(chain.request(), 200, "fake-mp3", "audio/mpeg")
            }
            .build()
        val service = ElevenLabsSpeechService(client, settings)
        val generation = async(SupervisorJob() + Dispatchers.IO) { service.synthesize("Voice_123", "Stop this reply.") }

        try {
            assertTrue(withContext(Dispatchers.IO) { requestEntered.await(2, TimeUnit.SECONDS) })
            generation.cancel()
            assertTrue("The OkHttp call should cancel immediately", activeCall.get()?.isCanceled() == true)
        } finally {
            releaseRequest.countDown()
            generation.cancelAndJoin()
        }
    }

    private fun service(
        settings: SettingsRepository,
        captured: AtomicReference<Request>,
        responseFactory: (Request) -> Response,
    ): ElevenLabsSpeechService {
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val request = chain.request()
                captured.set(request)
                responseFactory(request)
            }
            .build()
        return ElevenLabsSpeechService(client, settings)
    }

    private fun response(request: Request, code: Int, body: String, contentType: String = "application/json") =
        Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code in 200..299) "OK" else "Forbidden")
            .body(body.toResponseBody(contentType.toMediaType()))
            .build()
}

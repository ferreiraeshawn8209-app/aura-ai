package com.aura.ai.data.settings

import android.content.Context
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.aura.ai.core.security.SecureStorage
import com.aura.ai.data.remote.ollama.OllamaEndpointPolicy
import com.aura.ai.data.remote.ollama.OllamaPhysicalDeviceAddressRecoveryPolicy
import com.aura.ai.data.remote.ollama.OllamaEndpointValidation
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URI
import javax.inject.Inject
import javax.inject.Singleton

internal val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "t1000_settings")
internal val WAKE_WORD_ENABLED_KEY = booleanPreferencesKey("wake_word_enabled")
private const val SPEECH_VOICE_GENDER_OVERRIDE_PREFIX = "speech_voice_gender_override:"

/**
 * User-configurable runtime settings. Provider, endpoint, and model choices can
 * be changed here without rebuilding the app.
 */
data class T1000Settings(
    val aiProvider: AiProvider = DEFAULT_AI_PROVIDER,
    val ollamaBaseUrl: String = DEFAULT_OLLAMA_URL,
    val ollamaLastLanBaseUrl: String = DEFAULT_OLLAMA_URL,
    val selectedModel: String? = DEFAULT_OLLAMA_MODEL,
    val ollamaModelKeptWarm: Boolean = false,
    val ollamaCloudModel: String = DEFAULT_OLLAMA_CLOUD_MODEL,
    val cloudBaseUrl: String = DEFAULT_CLOUD_URL,
    val cloudModel: String = "",
    val requestTimeoutSeconds: Int = 120,
    val temperature: Int = 70, // stored as 0..100, divided by 100 at call time
    val autonomyEnabled: Boolean = true,
    val directResponseMode: Boolean = true,
    val automaticProviderFallback: Boolean = true,
    val wakeWordEnabled: Boolean = false,
    val voiceRepliesEnabled: Boolean = true,
    val speechVoiceId: String = "",
    val austrianVoiceDesignStyleId: String = DEFAULT_AUSTRIAN_VOICE_STYLE_ID,
    val speechRatePercent: Int = 94,
    val speechPitchPercent: Int = 88,
    val githubBusinessRepository: String = "",
    val musicFolderUri: String = "",
    val virtualDjHost: String = "",
    val virtualDjPort: Int = 80,
    val windowsAgentHost: String = "",
    val windowsAgentPort: Int = 3002,
) {
    companion object {
        val DEFAULT_AI_PROVIDER = AiProvider.OLLAMA
        const val DEFAULT_OLLAMA_URL = OllamaPhysicalDeviceAddressRecoveryPolicy.DEFAULT_LAN_OLLAMA_URL
        const val DEFAULT_OLLAMA_MODEL = PreferredLocalModel.TAG
        const val EMULATOR_OLLAMA_URL = "http://10.0.2.2:11434"
        const val DEFAULT_CLOUD_URL = "https://openrouter.ai/api/v1"
        const val DEFAULT_OLLAMA_CLOUD_URL = "https://ollama.com"
        const val DEFAULT_OLLAMA_CLOUD_MODEL = "gemma4:31b"
        const val DEFAULT_AUSTRIAN_VOICE_STYLE_ID = "cinematic"

        fun savedOllamaUrlOrDefault(
            savedUrl: String?,
            isAndroidEmulator: Boolean = false,
        ): String {
            val candidate = savedUrl?.trim()?.takeIf(String::isNotBlank)
                ?: return DEFAULT_OLLAMA_URL
            val uriCandidate = if (candidate.contains("://")) candidate else "http://$candidate"
            if (uriCandidate.trimEnd('/').equals(
                    OllamaPhysicalDeviceAddressRecoveryPolicy.LEGACY_DEFAULT_LAN_OLLAMA_URL,
                    ignoreCase = true,
                )
            ) return DEFAULT_OLLAMA_URL
            val host = runCatching { URI(uriCandidate).host?.trim('[', ']')?.lowercase() }.getOrNull()

            return when {
                host != null && host in setOf("0.0.0.0", "::", "0:0:0:0:0:0:0:0") ->
                    if (isAndroidEmulator) EMULATOR_OLLAMA_URL else DEFAULT_OLLAMA_URL
                host == "10.0.2.2" && !isAndroidEmulator -> DEFAULT_OLLAMA_URL
                else -> candidate
            }
        }

        fun isAndroidEmulator(): Boolean =
            Build.FINGERPRINT.orEmpty().startsWith("generic", ignoreCase = true) ||
                Build.MODEL.orEmpty().contains("Emulator", ignoreCase = true) ||
                Build.HARDWARE.orEmpty().equals("goldfish", ignoreCase = true) ||
                Build.HARDWARE.orEmpty().equals("ranchu", ignoreCase = true)
    }
}

enum class AiProvider { OLLAMA, OLLAMA_CLOUD, OPENAI_COMPATIBLE }

/** Recover the local-first setup when an older install only saved an empty cloud default. */
internal object LocalFirstProviderPolicy {
    fun resolve(
        savedProvider: AiProvider?,
        savedLocalModel: String?,
        savedCloudModel: String?,
        cloudKeyConfigured: Boolean,
    ): AiProvider {
        val provider = savedProvider ?: T1000Settings.DEFAULT_AI_PROVIDER
        val localModel = savedLocalModel?.trim().orEmpty()
        val cloudModel = savedCloudModel?.trim().orEmpty()
        return if (
            provider == AiProvider.OPENAI_COMPATIBLE &&
            localModel.isBlank() &&
            (cloudModel.isBlank() || !cloudKeyConfigured)
        ) AiProvider.OLLAMA else provider
    }
}

/** Persist a new API key before making its provider active. */
internal object ProviderConfigCommit {
    suspend fun save(
        apiKey: String,
        saveSecret: suspend (String) -> Unit,
        saveConfiguration: suspend () -> Unit,
    ) {
        val trimmedApiKey = apiKey.trim()
        if (trimmedApiKey.isNotEmpty()) {
            saveSecret(trimmedApiKey)
        }
        saveConfiguration()
    }
}

@Singleton
class SettingsRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val secureStorage: SecureStorage,
) {
    internal object Keys {
        val PROVIDER = stringPreferencesKey("ai_provider")
        val BASE_URL = stringPreferencesKey("ollama_base_url")
        val LAST_LAN_BASE_URL = stringPreferencesKey("ollama_last_lan_base_url")
        val MODEL = stringPreferencesKey("selected_model")
        val OLLAMA_MODEL_KEPT_WARM = booleanPreferencesKey("ollama_model_kept_warm")
        val OLLAMA_CLOUD_MODEL = stringPreferencesKey("ollama_cloud_model")
        val CLOUD_BASE_URL = stringPreferencesKey("cloud_base_url")
        val CLOUD_MODEL = stringPreferencesKey("cloud_model")
        val TIMEOUT = intPreferencesKey("request_timeout")
        val TEMPERATURE = intPreferencesKey("temperature")
        val AUTONOMY = booleanPreferencesKey("autonomy_enabled")
        val DIRECT_RESPONSE = booleanPreferencesKey("direct_response_mode")
        val AUTOMATIC_PROVIDER_FALLBACK = booleanPreferencesKey("automatic_provider_fallback")
        val VOICE = booleanPreferencesKey("voice_replies_enabled")
        val SPEECH_VOICE = stringPreferencesKey("speech_voice_id")
        val AUSTRIAN_VOICE_STYLE = stringPreferencesKey("austrian_voice_design_style_id")
        val SPEECH_RATE = intPreferencesKey("speech_rate_percent")
        val SPEECH_PITCH = intPreferencesKey("speech_pitch_percent")
        val GITHUB_BUSINESS_REPOSITORY = stringPreferencesKey("github_business_repository")
        val MUSIC_FOLDER_URI = stringPreferencesKey("music_folder_uri")
        val VIRTUAL_DJ_HOST = stringPreferencesKey("virtual_dj_host")
        val VIRTUAL_DJ_PORT = intPreferencesKey("virtual_dj_port")
        val WINDOWS_AGENT_HOST = stringPreferencesKey("windows_agent_host")
        val WINDOWS_AGENT_PORT = intPreferencesKey("windows_agent_port")
    }

    val settings: Flow<T1000Settings> = context.dataStore.data.map { p ->
        val isEmulator = T1000Settings.isAndroidEmulator()
        val savedCloudModel = p[Keys.CLOUD_MODEL]?.trim().orEmpty()
        val savedLocalModel = p[Keys.MODEL]?.trim()?.takeIf(String::isNotBlank)
        val savedProvider = runCatching {
            AiProvider.valueOf(p[Keys.PROVIDER] ?: T1000Settings.DEFAULT_AI_PROVIDER.name)
        }.getOrNull()
        // Earlier installs defaulted to OpenRouter without a model or key. Treat that
        // unconfigured legacy state as local-first so the PC Qwen model is usable
        // immediately, while keeping any working, explicitly configured cloud route.
        val effectiveProvider = LocalFirstProviderPolicy.resolve(
            savedProvider = savedProvider,
            savedLocalModel = savedLocalModel,
            savedCloudModel = savedCloudModel,
            cloudKeyConfigured = hasCloudApiKey(),
        )
        T1000Settings(
            aiProvider = effectiveProvider,
            ollamaBaseUrl = T1000Settings.savedOllamaUrlOrDefault(
                p[Keys.BASE_URL],
                isAndroidEmulator = isEmulator,
            ),
            ollamaLastLanBaseUrl = OllamaLanAddressPolicy.restore(
                savedLastLanUrl = p[Keys.LAST_LAN_BASE_URL],
                savedCurrentUrl = p[Keys.BASE_URL],
                isAndroidEmulator = isEmulator,
            ),
            selectedModel = savedLocalModel ?: T1000Settings.DEFAULT_OLLAMA_MODEL,
            ollamaModelKeptWarm = p[Keys.OLLAMA_MODEL_KEPT_WARM] ?: false,
            ollamaCloudModel = p[Keys.OLLAMA_CLOUD_MODEL] ?: T1000Settings.DEFAULT_OLLAMA_CLOUD_MODEL,
            cloudBaseUrl = p[Keys.CLOUD_BASE_URL] ?: T1000Settings.DEFAULT_CLOUD_URL,
            cloudModel = p[Keys.CLOUD_MODEL] ?: "",
            requestTimeoutSeconds = p[Keys.TIMEOUT] ?: 120,
            temperature = p[Keys.TEMPERATURE] ?: 70,
            autonomyEnabled = p[Keys.AUTONOMY] ?: true,
            directResponseMode = p[Keys.DIRECT_RESPONSE] ?: true,
            automaticProviderFallback = p[Keys.AUTOMATIC_PROVIDER_FALLBACK] ?: true,
            wakeWordEnabled = p[WAKE_WORD_ENABLED_KEY] ?: false,
            voiceRepliesEnabled = p[Keys.VOICE] ?: true,
            speechVoiceId = p[Keys.SPEECH_VOICE] ?: "",
            austrianVoiceDesignStyleId = p[Keys.AUSTRIAN_VOICE_STYLE]
                ?: T1000Settings.DEFAULT_AUSTRIAN_VOICE_STYLE_ID,
            speechRatePercent = p[Keys.SPEECH_RATE] ?: 94,
            speechPitchPercent = p[Keys.SPEECH_PITCH] ?: 88,
            githubBusinessRepository = p[Keys.GITHUB_BUSINESS_REPOSITORY] ?: "",
            musicFolderUri = p[Keys.MUSIC_FOLDER_URI] ?: "",
            virtualDjHost = p[Keys.VIRTUAL_DJ_HOST] ?: "",
            virtualDjPort = p[Keys.VIRTUAL_DJ_PORT] ?: 80,
            windowsAgentHost = p[Keys.WINDOWS_AGENT_HOST] ?: "",
            windowsAgentPort = p[Keys.WINDOWS_AGENT_PORT] ?: 3002,
        )
    }

    val speechVoiceGenderOverrides: Flow<Map<String, String>> = context.dataStore.data.map { preferences ->
        preferences.asMap().entries.mapNotNull { (key, value) ->
            if (!key.name.startsWith(SPEECH_VOICE_GENDER_OVERRIDE_PREFIX)) return@mapNotNull null
            val voiceId = key.name.removePrefix(SPEECH_VOICE_GENDER_OVERRIDE_PREFIX)
            val gender = (value as? String)?.trim()?.lowercase()
                ?.takeIf { it == "male" || it == "female" }
            if (voiceId.isBlank() || gender == null) null else voiceId to gender
        }.toMap()
    }

    suspend fun setBaseUrl(url: String) = context.dataStore.edit { preferences ->
        val normalized = url.trim().trimEnd('/')
        preferences[Keys.BASE_URL] = normalized
        OllamaLanAddressPolicy.normalize(normalized, T1000Settings.isAndroidEmulator())?.let {
            preferences[Keys.LAST_LAN_BASE_URL] = it
        }
    }
    suspend fun rememberOllamaLanBaseUrl(url: String) = context.dataStore.edit { preferences ->
        OllamaLanAddressPolicy.normalize(url, T1000Settings.isAndroidEmulator())?.let {
            preferences[Keys.LAST_LAN_BASE_URL] = it
        }
    }
    suspend fun setModel(model: String) = context.dataStore.edit { it[Keys.MODEL] = model }
    suspend fun selectLocalModel(model: String, baseUrl: String) = context.dataStore.edit { preferences ->
        LocalOllamaSettingsUpdate.apply(
            preferences = preferences,
            model = model,
            baseUrl = baseUrl,
            isAndroidEmulator = T1000Settings.isAndroidEmulator(),
        )
    }
    suspend fun setOllamaModelKeptWarm(enabled: Boolean) =
        context.dataStore.edit { it[Keys.OLLAMA_MODEL_KEPT_WARM] = enabled }
    suspend fun setOllamaCloudConfig(model: String, apiKey: String) {
        ProviderConfigCommit.save(
            apiKey = apiKey,
            saveSecret = { secureStorage.saveSecretDurably(OLLAMA_CLOUD_API_KEY, it) },
            saveConfiguration = {
                context.dataStore.edit {
                    it[Keys.OLLAMA_CLOUD_MODEL] = model.trim()
                    it[Keys.PROVIDER] = AiProvider.OLLAMA_CLOUD.name
                }
            },
        )
    }
    suspend fun setCloudConfig(baseUrl: String, model: String, apiKey: String) {
        ProviderConfigCommit.save(
            apiKey = apiKey,
            saveSecret = { secureStorage.saveSecretDurably(CLOUD_API_KEY, it) },
            saveConfiguration = {
                context.dataStore.edit {
                    it[Keys.CLOUD_BASE_URL] = baseUrl.trim().trimEnd('/')
                    it[Keys.CLOUD_MODEL] = model.trim()
                    it[Keys.PROVIDER] = AiProvider.OPENAI_COMPATIBLE.name
                }
            },
        )
    }
    suspend fun useOllama() = context.dataStore.edit { it[Keys.PROVIDER] = AiProvider.OLLAMA.name }
    fun cloudApiKey(): String? = secureStorage.getSecret(CLOUD_API_KEY)
    fun hasCloudApiKey(): Boolean = secureStorage.hasSecret(CLOUD_API_KEY)
    fun ollamaCloudApiKey(): String? = secureStorage.getSecret(OLLAMA_CLOUD_API_KEY)
    fun hasOllamaCloudApiKey(): Boolean = secureStorage.hasSecret(OLLAMA_CLOUD_API_KEY)
    fun elevenLabsApiKey(): String? = secureStorage.getSecret(ELEVENLABS_API_KEY)
    fun hasElevenLabsApiKey(): Boolean = secureStorage.hasSecret(ELEVENLABS_API_KEY)
    suspend fun saveElevenLabsApiKey(apiKey: String) =
        secureStorage.saveSecretDurably(ELEVENLABS_API_KEY, apiKey.trim())
    fun clearElevenLabsApiKey() = secureStorage.deleteSecret(ELEVENLABS_API_KEY)

    fun githubToken(): String? = secureStorage.getSecret(GITHUB_TOKEN)
    fun hasGitHubToken(): Boolean = secureStorage.hasSecret(GITHUB_TOKEN)
    fun saveGitHubToken(token: String) = secureStorage.saveSecret(GITHUB_TOKEN, token.trim())
    fun clearGitHubToken() = secureStorage.deleteSecret(GITHUB_TOKEN)

    fun gmailAccessToken(): String? = secureStorage.getSecret(GMAIL_ACCESS_TOKEN)
    fun hasGmailAccessToken(): Boolean = secureStorage.hasSecret(GMAIL_ACCESS_TOKEN)
    fun saveGmailAccessToken(token: String) = secureStorage.saveSecret(GMAIL_ACCESS_TOKEN, token.trim())
    fun clearGmailAccessToken() = secureStorage.deleteSecret(GMAIL_ACCESS_TOKEN)
    fun hasGmailSendAccessToken(): Boolean = secureStorage.hasSecret(GMAIL_SEND_ACCESS_TOKEN)
    fun saveGmailSendAccessToken(token: String) = secureStorage.saveSecret(GMAIL_SEND_ACCESS_TOKEN, token.trim())
    fun gmailSendAccessToken(): String? = secureStorage.getSecret(GMAIL_SEND_ACCESS_TOKEN)
    fun clearGmailSendAccessToken() = secureStorage.deleteSecret(GMAIL_SEND_ACCESS_TOKEN)

    companion object {
        const val CLOUD_API_KEY = "cloud_api_key"
        const val OLLAMA_CLOUD_API_KEY = "ollama_cloud_api_key"
        const val ELEVENLABS_API_KEY = "elevenlabs_api_key"
        const val GITHUB_TOKEN = "github_access_token"
        const val GMAIL_ACCESS_TOKEN = "gmail_access_token"
        const val GMAIL_SEND_ACCESS_TOKEN = "gmail_send_access_token"
        const val GMAIL_READONLY_SCOPE = "https://www.googleapis.com/auth/gmail.readonly"
        const val GMAIL_SEND_SCOPE = "https://www.googleapis.com/auth/gmail.send"
        const val VIRTUAL_DJ_PASSWORD = "virtual_dj_network_control_password"
        const val WINDOWS_AGENT_TOKEN = "windows_desktop_agent_pairing_token"
    }
    suspend fun setTimeout(seconds: Int) = context.dataStore.edit { it[Keys.TIMEOUT] = seconds.coerceIn(10, 600) }
    suspend fun setTemperature(value: Int) = context.dataStore.edit { it[Keys.TEMPERATURE] = value.coerceIn(0, 100) }
    suspend fun setAutonomy(enabled: Boolean) = context.dataStore.edit { it[Keys.AUTONOMY] = enabled }
    suspend fun setDirectResponseMode(enabled: Boolean) = context.dataStore.edit { it[Keys.DIRECT_RESPONSE] = enabled }
    suspend fun setAutomaticProviderFallback(enabled: Boolean) =
        context.dataStore.edit { it[Keys.AUTOMATIC_PROVIDER_FALLBACK] = enabled }
    suspend fun setWakeWord(enabled: Boolean) {
        context.dataStore.edit { HandsFreeSettingsUpdate.apply(it, enabled) }
        withContext(Dispatchers.IO) {
            WakeWordOptInMirror.write(context, enabled)
        }
    }
    suspend fun setVoiceReplies(enabled: Boolean) = context.dataStore.edit {
        HandsFreeSettingsUpdate.setVoiceReplies(it, enabled)
    }
    suspend fun setSpeechVoice(id: String) = context.dataStore.edit { it[Keys.SPEECH_VOICE] = id }
    suspend fun setAustrianVoiceDesignStyle(id: String) = context.dataStore.edit { preferences ->
        preferences[Keys.AUSTRIAN_VOICE_STYLE] = id
    }
    suspend fun setSpeechVoiceGenderOverride(voiceId: String, gender: String?) {
        if (voiceId.isBlank()) return
        val key = stringPreferencesKey(SPEECH_VOICE_GENDER_OVERRIDE_PREFIX + voiceId)
        val normalized = gender?.trim()?.lowercase()?.takeIf { it == "male" || it == "female" }
        context.dataStore.edit { preferences ->
            if (normalized == null) preferences.remove(key) else preferences[key] = normalized
        }
    }
    suspend fun setSpeechRate(percent: Int) = context.dataStore.edit { it[Keys.SPEECH_RATE] = percent.coerceIn(50, 150) }
    suspend fun setSpeechPitch(percent: Int) = context.dataStore.edit { it[Keys.SPEECH_PITCH] = percent.coerceIn(50, 150) }
    suspend fun setGitHubBusinessRepository(ownerAndRepo: String) = context.dataStore.edit {
        it[Keys.GITHUB_BUSINESS_REPOSITORY] = ownerAndRepo.trim().trim('/')
    }
    suspend fun setMusicFolderUri(uri: String) = context.dataStore.edit { it[Keys.MUSIC_FOLDER_URI] = uri }
    suspend fun setVirtualDjConnection(host: String, port: Int) = context.dataStore.edit {
        it[Keys.VIRTUAL_DJ_HOST] = host.trim()
        it[Keys.VIRTUAL_DJ_PORT] = port.coerceIn(1, 65535)
    }
    suspend fun setWindowsAgentConnection(host: String, port: Int) = context.dataStore.edit {
        it[Keys.WINDOWS_AGENT_HOST] = host.trim()
        it[Keys.WINDOWS_AGENT_PORT] = port.coerceIn(1, 65535)
    }
    fun windowsAgentToken(): String? = secureStorage.getSecret(WINDOWS_AGENT_TOKEN)
    fun hasWindowsAgentToken(): Boolean = secureStorage.hasSecret(WINDOWS_AGENT_TOKEN)
    fun saveWindowsAgentToken(token: String) = secureStorage.saveSecret(WINDOWS_AGENT_TOKEN, token.trim())
    fun clearWindowsAgentToken() = secureStorage.deleteSecret(WINDOWS_AGENT_TOKEN)
    fun virtualDjPassword(): String? = secureStorage.getSecret(VIRTUAL_DJ_PASSWORD)
    fun hasVirtualDjPassword(): Boolean = secureStorage.hasSecret(VIRTUAL_DJ_PASSWORD)
    fun saveVirtualDjPassword(password: String) = secureStorage.saveSecret(VIRTUAL_DJ_PASSWORD, password.trim())
    fun clearVirtualDjPassword() = secureStorage.deleteSecret(VIRTUAL_DJ_PASSWORD)

}

/** Apply the complete local-model choice as one Preferences update. */
internal object LocalOllamaSettingsUpdate {
    fun apply(
        preferences: MutablePreferences,
        model: String,
        baseUrl: String,
        isAndroidEmulator: Boolean = false,
    ) {
        val normalizedBaseUrl = baseUrl.trim().trimEnd('/')
        preferences[SettingsRepository.Keys.MODEL] = model.trim()
        preferences[SettingsRepository.Keys.BASE_URL] = normalizedBaseUrl
        OllamaLanAddressPolicy.normalize(normalizedBaseUrl, isAndroidEmulator)?.let {
            preferences[SettingsRepository.Keys.LAST_LAN_BASE_URL] = it
        }
        preferences[SettingsRepository.Keys.PROVIDER] = AiProvider.OLLAMA.name
    }
}

/** Keeps the PC's Wi-Fi destination when Settings temporarily saves an ADB loopback URL. */
internal object OllamaLanAddressPolicy {
    fun normalize(rawUrl: String, isAndroidEmulator: Boolean = false): String? =
        when (val result = OllamaEndpointPolicy.validate(rawUrl, isAndroidEmulator = isAndroidEmulator)) {
            is OllamaEndpointValidation.Valid -> result.baseUrl
            is OllamaEndpointValidation.Invalid -> null
        }

    fun restore(
        savedLastLanUrl: String?,
        savedCurrentUrl: String?,
        isAndroidEmulator: Boolean = false,
    ): String {
        fun currentAddress(rawUrl: String?): String? {
            val normalized = normalize(rawUrl.orEmpty(), isAndroidEmulator) ?: return null
            return if (normalized.equals(
                    OllamaPhysicalDeviceAddressRecoveryPolicy.LEGACY_DEFAULT_LAN_OLLAMA_URL,
                    ignoreCase = true,
                )
            ) T1000Settings.DEFAULT_OLLAMA_URL else normalized
        }

        return currentAddress(savedLastLanUrl)
            ?: currentAddress(savedCurrentUrl)
            ?: T1000Settings.DEFAULT_OLLAMA_URL
    }
}

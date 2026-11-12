package com.aura.ai.communications

import com.aura.ai.core.security.SecureStorage
import com.aura.ai.data.settings.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

data class GmailMessage(
    val id: String,
    val from: String,
    val subject: String,
    val date: String,
    val snippet: String,
    val body: String,
)

/** Read-only Gmail access. The bearer token is retrieved from encrypted local storage and never returned to tools. */
@Singleton
class GmailInboxRepository @Inject constructor(
    private val client: OkHttpClient,
    private val json: Json,
    private val secureStorage: SecureStorage,
) {
    suspend fun read(query: String, limit: Int): Result<List<GmailMessage>> = withContext(Dispatchers.IO) {
        runCatching {
            val token = secureStorage.getSecret(SettingsRepository.GMAIL_ACCESS_TOKEN)
                ?.takeIf(String::isNotBlank)
                ?: error("Connect Gmail in Settings before asking Aura to read your inbox.")
            val search = query.trim().take(MAX_QUERY_LENGTH).ifBlank { DEFAULT_INBOX_QUERY }
            val messagesUrl = "$GMAIL_API/users/me/messages".toHttpUrl().newBuilder()
                .addQueryParameter("maxResults", limit.coerceIn(1, MAX_MESSAGES).toString())
                .addQueryParameter("q", search)
                .build()
            val listing = json.decodeFromString<GmailMessageList>(get(messagesUrl.toString(), token))
            listing.messages.orEmpty().take(limit.coerceIn(1, MAX_MESSAGES)).mapNotNull { reference ->
                if (reference.id.isBlank()) return@mapNotNull null
                val messageUrl = "$GMAIL_API/users/me/messages/${reference.id}".toHttpUrl()
                    .newBuilder()
                    .addQueryParameter("format", "full")
                    .build()
                val message = json.decodeFromString<GmailMessagePayload>(get(messageUrl.toString(), token))
                GmailMessageParser.parse(message)
            }
        }
    }

    suspend fun send(recipient: String, subject: String, body: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(EMAIL.matches(recipient.trim())) { "Provide one valid recipient email address." }
            require(subject.isNotBlank() && subject.length <= MAX_SUBJECT_LENGTH && !subject.contains('\r') && !subject.contains('\n')) {
                "Provide an email subject under $MAX_SUBJECT_LENGTH characters."
            }
            require(body.isNotBlank() && body.length <= MAX_SEND_BODY_LENGTH) {
                "Provide an email message under $MAX_SEND_BODY_LENGTH characters."
            }
            val token = secureStorage.getSecret(SettingsRepository.GMAIL_SEND_ACCESS_TOKEN)
                ?.takeIf(String::isNotBlank)
                ?: error("Enable Gmail sending in Settings before asking Aura to send email.")
            val raw = GmailMessageComposer.encode(recipient.trim(), subject.trim(), body.trim())
            val payload = buildJsonObject { put("raw", raw) }.toString()
            val request = Request.Builder()
                .url("$GMAIL_API/users/me/messages/send")
                .header("Authorization", "Bearer $token")
                .header("Accept", "application/json")
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            client.newCall(request).execute().use { response ->
                if (response.code == 401) error("Gmail sending access has expired. Re-enable Gmail sending in Settings, then retry.")
                if (response.code == 403) error("Gmail denied send access. Confirm the Gmail API and gmail.send permission are enabled for this Google project.")
                if (response.code == 429) error("Gmail is temporarily rate-limiting requests. Wait a moment and try again.")
                if (!response.isSuccessful) error("Gmail send request failed (HTTP ${response.code}).")
                val result = response.body?.string().orEmpty()
                val id = runCatching { json.parseToJsonElement(result).jsonObject["id"]?.jsonPrimitive?.contentOrNull }.getOrNull()
                require(!id.isNullOrBlank()) { "Gmail accepted the send request but returned no message ID." }
                "Gmail accepted the email to ${recipient.trim()} for sending (message ID $id)."
            }
        }
    }

    private fun get(url: String, token: String): String {
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/json")
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            if (response.code == 401) error("Gmail access has expired. Reconnect Gmail in Settings, then retry.")
            if (response.code == 403) error("Gmail denied read access. Confirm the Gmail API and read-only permission are enabled for this Google project.")
            if (response.code == 429) error("Gmail is temporarily rate-limiting requests. Wait a moment and try again.")
            if (!response.isSuccessful) error("Gmail inbox request failed (HTTP ${response.code}).")
            return response.body?.string()?.takeIf(String::isNotBlank)
                ?: error("Gmail returned an empty response.")
        }
    }

    private companion object {
        const val GMAIL_API = "https://gmail.googleapis.com/gmail/v1"
        const val DEFAULT_INBOX_QUERY = "in:inbox"
        const val MAX_MESSAGES = 10
        const val MAX_QUERY_LENGTH = 200
        const val MAX_SUBJECT_LENGTH = 300
        const val MAX_SEND_BODY_LENGTH = 20_000
        val EMAIL = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")
    }
}

internal object GmailMessageComposer {
    fun encode(recipient: String, subject: String, body: String): String {
        val encodedSubject = Base64.getEncoder().encodeToString(subject.toByteArray(Charsets.UTF_8))
        val encodedBody = Base64.getMimeEncoder(76, "\r\n".toByteArray(Charsets.US_ASCII))
            .encodeToString(body.replace("\r\n", "\n").replace('\r', '\n').replace("\n", "\r\n").toByteArray(Charsets.UTF_8))
        val mime = "To: $recipient\r\n" +
            "Subject: =?UTF-8?B?$encodedSubject?=\r\n" +
            "MIME-Version: 1.0\r\n" +
            "Content-Type: text/plain; charset=UTF-8\r\n" +
            "Content-Transfer-Encoding: base64\r\n\r\n" +
            encodedBody
        return Base64.getUrlEncoder().withoutPadding().encodeToString(mime.toByteArray(Charsets.UTF_8))
    }
}

internal object GmailMessageParser {
    fun parse(message: GmailMessagePayload): GmailMessage {
        val headers = message.payload?.allHeaders().orEmpty()
        val body = message.payload?.plainTextBody().orEmpty().ifBlank {
            message.payload?.htmlTextBody().orEmpty()
        }.ifBlank {
            message.snippet.takeIf(String::isNotBlank) ?: "No plain-text message body was available."
        }
        return GmailMessage(
            id = message.id,
            from = headers.firstValue("from").orEmpty().take(MAX_HEADER_LENGTH),
            subject = headers.firstValue("subject").orEmpty().ifBlank { "(no subject)" }.take(MAX_HEADER_LENGTH),
            date = headers.firstValue("date").orEmpty().take(MAX_HEADER_LENGTH),
            snippet = message.snippet.take(MAX_BODY_LENGTH),
            body = body.take(MAX_BODY_LENGTH),
        )
    }

    private fun List<GmailHeader>.firstValue(name: String): String? =
        firstOrNull { it.name.equals(name, ignoreCase = true) }?.value

    private const val MAX_HEADER_LENGTH = 300
    private const val MAX_BODY_LENGTH = 5_000
}

internal object GmailHtmlText {
    private val nonContentBlocks = Regex("(?is)<!--.*?-->|<(script|style|head)\\b[^>]*>.*?</\\1\\s*>")
    private val lineBreakTags = Regex("(?i)<br\\b[^>]*>|<hr\\b[^>]*>|</(address|article|blockquote|div|dl|fieldset|figcaption|figure|footer|form|h[1-6]|header|li|main|nav|ol|p|pre|section|table|tr|ul)>|</td>")
    private val tags = Regex("(?s)<[^>]*>")
    private val entities = Regex("&(#x[0-9a-fA-F]+|#\\d+|[a-zA-Z][a-zA-Z0-9]+);")
    private val namedEntities = mapOf(
        "amp" to "&", "apos" to "'", "gt" to ">", "lt" to "<", "quot" to "\"",
        "nbsp" to " ", "copy" to "©", "reg" to "®", "trade" to "™",
        "ndash" to "–", "mdash" to "—", "hellip" to "…",
        "lsquo" to "‘", "rsquo" to "’", "ldquo" to "“", "rdquo" to "”",
    )

    fun convert(html: String): String {
        val text = html
            .replace(nonContentBlocks, " ")
            .replace(lineBreakTags, "\n")
            .replace(tags, " ")
            .replace(entities) { match -> decodeEntity(match.groupValues[1]) }
            .replace("\r", "")
            .replace(Regex("[\\t\\x0B\\f ]+"), " ")
            .replace(Regex(" *\\n *"), "\n")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
        return text
    }

    private fun decodeEntity(entity: String): String {
        if (!entity.startsWith('#')) return namedEntities[entity.lowercase()] ?: " "
        val codePoint = runCatching {
            if (entity.startsWith("#x", ignoreCase = true)) {
                entity.substring(2).toInt(16)
            } else {
                entity.substring(1).toInt(10)
            }
        }.getOrNull()?.takeIf(Character::isValidCodePoint) ?: return " "
        return String(Character.toChars(codePoint))
    }
}

@Serializable
internal data class GmailMessageList(val messages: List<GmailMessageReference>? = null)

@Serializable
internal data class GmailMessageReference(val id: String = "")

@Serializable
internal data class GmailMessagePayload(
    val id: String = "",
    val snippet: String = "",
    val payload: GmailPayload? = null,
)

@Serializable
internal data class GmailPayload(
    val mimeType: String = "",
    val headers: List<GmailHeader> = emptyList(),
    val body: GmailBody? = null,
    val parts: List<GmailPayload>? = null,
) {
    fun allHeaders(): List<GmailHeader> = headers + parts.orEmpty().flatMap(GmailPayload::allHeaders)

    fun plainTextBody(): String? {
        if (mimeType.equals("text/plain", ignoreCase = true)) {
            body?.data?.let { encoded ->
                runCatching { Base64.getUrlDecoder().decode(encoded).toString(Charsets.UTF_8) }
                    .getOrNull()?.takeIf(String::isNotBlank)?.let { return it }
            }
        }
        return parts.orEmpty().firstNotNullOfOrNull(GmailPayload::plainTextBody)
    }

    fun htmlTextBody(): String? {
        if (mimeType.equals("text/html", ignoreCase = true)) {
            body?.data?.let { encoded ->
                runCatching { Base64.getUrlDecoder().decode(encoded).toString(Charsets.UTF_8) }
                    .getOrNull()?.let(GmailHtmlText::convert)?.takeIf(String::isNotBlank)?.let { return it }
            }
        }
        return parts.orEmpty().firstNotNullOfOrNull(GmailPayload::htmlTextBody)
    }
}

@Serializable
internal data class GmailHeader(val name: String = "", val value: String = "")

@Serializable
internal data class GmailBody(val data: String? = null)

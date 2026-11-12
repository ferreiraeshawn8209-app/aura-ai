package com.aura.ai.agent.tool

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import javax.inject.Inject

/** Input validation and link generation are kept pure so routing can be unit tested without Android. */
internal object WhatsAppLinkPolicy {
    private val allowedNumberCharacters = setOf('+', ' ', '(', ')', '-', '.')

    fun normalizeInternationalNumber(number: String): String? {
        val value = number.trim()
        if (value.isBlank() || value.length > 80) return null
        if (value.any { !it.isDigit() && it !in allowedNumberCharacters }) return null
        val digits = value.filter(Char::isDigit)
        return digits.takeIf { it.length in 7..15 }
    }

    fun composeUrl(number: String, message: String): String? {
        val normalized = normalizeInternationalNumber(number) ?: return null
        val content = message.trim()
        if (content.isBlank() || content.length > 10_000) return null
        val encoded = URLEncoder.encode(content, StandardCharsets.UTF_8.name()).replace("+", "%20")
        return "https://wa.me/$normalized?text=$encoded"
    }
}

class OpenWhatsAppTool @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : Tool {
    override val name = "open_whatsapp"
    override val description = "Open the installed WhatsApp app. This only opens the app and does not send a message."
    override val parameters = emptyMap<String, String>()

    override suspend fun execute(args: Map<String, String>): ToolResult {
        for (packageName in WHATSAPP_PACKAGES) {
            val intent = Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setPackage(packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(intent)
                return ToolResult(true, "Android accepted the request to open WhatsApp. No message was sent.")
            } catch (_: ActivityNotFoundException) {
                // Try WhatsApp Business before reporting that neither app is installed.
            } catch (error: SecurityException) {
                return ToolResult(false, "", error.message ?: "Android blocked the request to open WhatsApp.")
            }
        }
        return ToolResult(false, "", "WhatsApp is not installed, or Android could not open it.")
    }
}

class ComposeWhatsAppMessageTool @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : Tool {
    override val name = "compose_whatsapp_message"
    override val description = "Open a WhatsApp chat with the exact phone number and message supplied by the user. The user reviews the recipient and text and taps Send in WhatsApp; this tool never sends silently. Use the full international number including country code."
    override val parameters = mapOf(
        "phone_number" to "Exact recipient number in international format, including country code",
        "message" to "Exact message text the user asked to prepare",
    )

    override suspend fun execute(args: Map<String, String>): ToolResult {
        val url = WhatsAppLinkPolicy.composeUrl(args["phone_number"].orEmpty(), args["message"].orEmpty())
            ?: return ToolResult(false, "", "Provide a valid international phone number and exact message text (up to 10,000 characters).")
        for (packageName in WHATSAPP_PACKAGES) {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .setPackage(packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(intent)
                return ToolResult(true, "Android opened the WhatsApp chat with your message prepared. Review the recipient and text, then tap Send. Aura did not send it.")
            } catch (_: ActivityNotFoundException) {
                // Try WhatsApp Business before reporting that neither app can handle the link.
            } catch (error: SecurityException) {
                return ToolResult(false, "", error.message ?: "Android blocked the WhatsApp message link.")
            }
        }
        return ToolResult(false, "", "WhatsApp is not installed, or it could not open the prepared message.")
    }
}

private val WHATSAPP_PACKAGES = listOf("com.whatsapp", "com.whatsapp.w4b")

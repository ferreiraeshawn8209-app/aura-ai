package com.aura.ai.agent.tool

import android.content.Context
import android.content.Intent
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

class DialPhoneNumberTool @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : Tool {
    override val name = "dial_phone_number"
    override val description = "Open the phone dialer with the exact number supplied by the user. The user reviews and places the call in the dialer; this tool does not start a call or record audio."
    override val parameters = mapOf("phone_number" to "Exact phone number supplied by the user")

    override suspend fun execute(args: Map<String, String>): ToolResult {
        val number = args["phone_number"].orEmpty().trim()
        if (number.isBlank()) return ToolResult(false, "", "Provide the phone number to dial.")
        if (number.length > 80 || number.any { !it.isDigit() && it !in "+()-. #*" }) {
            return ToolResult(false, "", "That phone number contains unsupported characters.")
        }
        return launch(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)), "Opened the phone dialer for $number. Review the number and tap call to place the call.")
    }

    private fun launch(intent: Intent, success: String): ToolResult = try {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        ToolResult(true, success)
    } catch (error: Exception) {
        ToolResult(false, "", error.message ?: "No phone dialer could open that number.")
    }
}

class ComposeTextMessageTool @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : Tool {
    override val name = "compose_text_message"
    override val description = "Open the user's SMS app with the exact recipient and message they supplied. The user reviews and sends it in that app; this tool does not read the inbox or send silently."
    override val parameters = mapOf(
        "phone_number" to "Exact recipient phone number supplied by the user",
        "message" to "Message text the user asked to send",
    )

    override suspend fun execute(args: Map<String, String>): ToolResult {
        val number = args["phone_number"].orEmpty().trim()
        val message = args["message"].orEmpty().trim()
        if (number.isBlank() || message.isBlank()) return ToolResult(false, "", "Provide both the recipient's phone number and the message text.")
        if (number.length > 80 || number.any { !it.isDigit() && it !in "+()-. #*" }) return ToolResult(false, "", "That phone number contains unsupported characters.")
        if (message.length > 10_000) return ToolResult(false, "", "The message is too long to compose.")
        val intent = Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null))
            .putExtra("sms_body", message)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            ToolResult(true, "Opened the SMS app with the message addressed to $number. Review it and tap send.")
        } catch (error: Exception) {
            ToolResult(false, "", error.message ?: "No SMS app could open a message for that number.")
        }
    }
}

class ComposeEmailTool @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : Tool {
    override val name = "compose_email"
    override val description = "Open an installed email app with the exact recipient, subject, and body supplied by the user. The user reviews and sends the email in that app; this tool does not access mailboxes or send silently."
    override val parameters = mapOf(
        "recipient" to "Exact email address supplied by the user",
        "subject" to "Email subject requested by the user",
        "body" to "Email body requested by the user",
    )

    override suspend fun execute(args: Map<String, String>): ToolResult {
        val recipient = args["recipient"].orEmpty().trim()
        val subject = args["subject"].orEmpty().trim()
        val body = args["body"].orEmpty().trim()
        if (recipient.isBlank() || !EMAIL.matches(recipient)) return ToolResult(false, "", "Provide one valid recipient email address.")
        if (subject.length > 300 || body.length > 20_000) return ToolResult(false, "", "The email subject or body is too long.")
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:").buildUpon().appendQueryParameter("to", recipient).build())
            .putExtra(Intent.EXTRA_EMAIL, arrayOf(recipient))
            .putExtra(Intent.EXTRA_SUBJECT, subject)
            .putExtra(Intent.EXTRA_TEXT, body)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            ToolResult(true, "Opened an email app addressed to $recipient. Review it and tap send.")
        } catch (error: Exception) {
            ToolResult(false, "", error.message ?: "No email app could open a message for that address.")
        }
    }

    private companion object {
        val EMAIL = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")
    }
}

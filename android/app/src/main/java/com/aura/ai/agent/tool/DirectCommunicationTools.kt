package com.aura.ai.agent.tool

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

class StartPhoneCallTool @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : Tool {
    override val name = "start_phone_call"
    override val description = "Place an outgoing phone call to the exact number supplied by the user, only after the user explicitly asks to call it. Requires the user to enable Phone call access in More > Assistant access."
    override val parameters = mapOf("phone_number" to "Exact phone number the user explicitly asked Aura to call")

    override suspend fun execute(args: Map<String, String>): ToolResult {
        val number = args["phone_number"].orEmpty().trim()
        if (!validNumber(number)) return ToolResult(false, "", "Provide the exact phone number to call.")
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
            return ToolResult(false, "", "Phone call access is off. Enable it in More > Assistant access, then ask me to call again.")
        }
        return runCatching {
            context.startActivity(
                Intent(Intent.ACTION_CALL, Uri.fromParts("tel", number, null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            ToolResult(true, "Started a phone call to $number. Android handed the call to the phone service; connection or answer was not verified.")
        }.getOrElse { ToolResult(false, "", it.message ?: "Android could not start the call.") }
    }
}

class SendTextMessageTool @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : Tool {
    override val name = "send_text_message"
    override val description = "Prepare the exact SMS text for the exact phone number supplied by the user. Open the SMS composer so the user can review the recipient and text and tap Send to confirm; never send silently."
    override val parameters = mapOf(
        "phone_number" to "Exact phone number the user explicitly gave as recipient",
        "message" to "Exact text the user asked Aura to send",
    )

    override suspend fun execute(args: Map<String, String>): ToolResult {
        val number = args["phone_number"].orEmpty().trim()
        val message = args["message"].orEmpty().trim()
        if (!validNumber(number)) return ToolResult(false, "", "Provide the exact phone number to text.")
        if (message.isBlank() || message.length > 10_000) return ToolResult(false, "", "Provide the exact message text (up to 10,000 characters).")
        return runCatching {
            context.startActivity(
                Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null))
                    .putExtra("sms_body", message)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            ToolResult(true, "Opened the SMS composer for $number with the requested text. Review it and tap Send to confirm.")
        }.getOrElse { ToolResult(false, "", it.message ?: "No SMS app could open a message for that number.") }
    }
}

private fun validNumber(number: String): Boolean =
    number.isNotBlank() && number.length <= 80 && number.count(Char::isDigit) >= 7 &&
        number.all { it.isDigit() || it in "+()-. #*" }

internal object SmsMessageDispatchPolicy {
    fun dispatch(
        parts: List<String>,
        sendSingle: (String) -> Unit,
        sendMultiple: (List<String>) -> Unit,
    ) {
        require(parts.isNotEmpty()) { "Android could not split the SMS into sendable parts." }
        if (parts.size == 1) sendSingle(parts.single()) else sendMultiple(parts)
    }
}

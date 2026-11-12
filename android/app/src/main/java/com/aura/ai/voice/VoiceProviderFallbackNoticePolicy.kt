package com.aura.ai.voice

/** Surfaces the existing hosted-provider cost notice in the hands-free notification. */
internal object VoiceProviderFallbackNoticePolicy {
    private const val HOSTED_CHARGE_NOTICE = "may incur charges"

    fun notificationText(phaseDetail: String): String? =
        phaseDetail.takeIf { it.contains(HOSTED_CHARGE_NOTICE, ignoreCase = true) }
}

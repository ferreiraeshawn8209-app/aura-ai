package com.aura.ai.voice

/** Keeps the visible and spoken text for one provider attempt in sync. */
internal class HandsFreeResponseBuffer {
    val answer = StringBuilder()
    val speech = StringBuilder()

    fun append(text: String) {
        answer.append(text)
        speech.append(text)
    }

    fun reset() {
        answer.setLength(0)
        speech.setLength(0)
    }
}

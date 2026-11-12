package com.aura.assistant

class AuraController(
    private val engine: AuraEngine,
    private val speechProvider: SpeechInputProvider,
    private val ttsProvider: TTSProvider,
) {
    @Volatile
    private var started = false

    fun startAura() {
        if (started) return
        started = true
        engine.setState(AuraState.LISTENING)
        try {
            speechProvider.startListening { transcript ->
                engine.setState(AuraState.PROCESSING)
                val response = engine.processCommand(transcript)
                executeResponse(response)
                if (started) engine.setState(AuraState.LISTENING)
            }
        } catch (error: Exception) {
            started = false
            engine.setState(AuraState.ERROR)
            executeResponse(error.message ?: "I couldn't start listening.")
        }
    }

    fun executeResponse(text: String) {
        engine.setState(AuraState.SPEAKING)
        try {
            ttsProvider.speak(text)
        } catch (error: Exception) {
            engine.setState(AuraState.ERROR)
            throw error
        }
    }

    fun stopAura() {
        started = false
        speechProvider.stopListening()
        ttsProvider.stopSpeaking()
        engine.setState(AuraState.IDLE)
    }
}

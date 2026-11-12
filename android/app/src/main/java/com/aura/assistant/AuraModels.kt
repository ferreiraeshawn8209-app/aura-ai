package com.aura.assistant

enum class AuraState { IDLE, LISTENING, PROCESSING, SPEAKING, ERROR }

enum class TaskPriority { LOW, MEDIUM, HIGH, CRITICAL }

data class Memory(val key: String, val value: String, val timestamp: Long)

data class AuraTask(
    val id: String,
    val description: String,
    val priority: TaskPriority,
    var isCompleted: Boolean = false,
)

interface SpeechInputProvider {
    fun startListening(onResult: (String) -> Unit)
    fun stopListening()
}

interface TTSProvider {
    fun speak(text: String)
    fun stopSpeaking()
}

/** Executes a task and returns a result only when its work has actually completed. */
fun interface AuraTaskHandler {
    fun execute(task: AuraTask): Result<String>
}

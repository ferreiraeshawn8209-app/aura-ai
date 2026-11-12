package com.aura.assistant

import java.util.UUID

/** In-memory session engine. Use a persistent repository if memories must survive app restarts. */
class AuraEngine {
    private val lock = Any()
    private val memoryBank = linkedMapOf<String, Memory>()
    private val taskQueue = mutableListOf<AuraTask>()

    @Volatile
    var currentState: AuraState = AuraState.IDLE
        private set

    fun setState(state: AuraState) {
        currentState = state
    }

    fun saveMemory(key: String, value: String) {
        val cleanKey = key.trim()
        val cleanValue = value.trim()
        if (cleanKey.isEmpty() || cleanValue.isEmpty()) return
        synchronized(lock) {
            memoryBank[cleanKey] = Memory(cleanKey, cleanValue, System.currentTimeMillis())
        }
    }

    fun getMemory(key: String): String? = synchronized(lock) { memoryBank[key]?.value }

    fun addTask(description: String, priority: TaskPriority = TaskPriority.MEDIUM): AuraTask? {
        val cleanDescription = description.trim()
        if (cleanDescription.isEmpty()) return null
        val task = AuraTask(UUID.randomUUID().toString(), cleanDescription, priority)
        synchronized(lock) {
            taskQueue += task
            taskQueue.sortByDescending { it.priority.ordinal }
        }
        return task
    }

    fun getNextPendingTask(): AuraTask? = synchronized(lock) {
        taskQueue.firstOrNull { !it.isCompleted }?.copy()
    }

    fun markTaskCompleted(id: String): Boolean = synchronized(lock) {
        val task = taskQueue.firstOrNull { it.id == id } ?: return@synchronized false
        task.isCompleted = true
        true
    }

    fun processCommand(input: String): String {
        currentState = AuraState.PROCESSING
        return try {
            val rememberMatch = REMEMBER_PATTERN.find(input)
            val taskMatch = TASK_PATTERN.find(input)
            when {
                rememberMatch != null -> {
                    val fact = rememberMatch.groupValues[1].trim()
                    if (fact.isBlank()) "Tell me what you want me to remember."
                    else {
                        saveMemory("fact_${UUID.randomUUID()}", fact)
                        "I saved that for this session."
                    }
                }
                taskMatch != null -> {
                    val task = addTask(taskMatch.groupValues[1])
                    if (task == null) "Tell me what task to add."
                    else "Task added to the ${task.priority.name.lowercase()} priority queue. It will only be marked complete after a task handler confirms success."
                }
                else -> "I heard: $input"
            }
        } finally {
            currentState = AuraState.IDLE
        }
    }

    private companion object {
        val REMEMBER_PATTERN = Regex("\\bremember\\b\\s*[:,-]?\\s*(.+)", RegexOption.IGNORE_CASE)
        val TASK_PATTERN = Regex("\\btask\\b\\s*[:,-]?\\s*(.+)", RegexOption.IGNORE_CASE)
    }
}

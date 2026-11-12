package com.aura.assistant

import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/** Polls the queue while enabled. No handler means no task is executed or falsely reported as complete. */
class AuraAutonomousCore(
    private val engine: AuraEngine,
    private val controller: AuraController,
    private val taskHandler: AuraTaskHandler? = null,
    private val scheduler: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "AuraTaskQueue").apply { isDaemon = true }
    },
) : AutoCloseable {
    private val lock = Any()
    @Volatile
    private var isAutonomousModeActive = false
    private var autonomyJob: ScheduledFuture<*>? = null

    fun setAutonomousMode(active: Boolean) {
        synchronized(lock) {
            if (isAutonomousModeActive == active) return
            isAutonomousModeActive = active
            if (active) {
                autonomyJob = scheduler.scheduleWithFixedDelay(
                    ::processNextTask,
                    0L,
                    POLL_INTERVAL_SECONDS,
                    TimeUnit.SECONDS,
                )
            } else {
                autonomyJob?.cancel(false)
                autonomyJob = null
            }
        }
    }

    private fun processNextTask() {
        if (!isAutonomousModeActive) return
        val handler = taskHandler ?: return
        val task = engine.getNextPendingTask() ?: return
        try {
            val result = handler.execute(task)
            result.fold(
                onSuccess = { message ->
                    if (engine.markTaskCompleted(task.id)) {
                        controller.executeResponse(message.ifBlank { "Task completed: ${task.description}" })
                    }
                },
                onFailure = { error ->
                    controller.executeResponse("I couldn't complete '${task.description}': ${error.message ?: "the task handler reported a failure"}")
                },
            )
        } catch (error: Exception) {
            runCatching {
                controller.executeResponse("I couldn't complete '${task.description}': ${error.message ?: "the task handler failed"}")
            }
        }
    }

    override fun close() {
        setAutonomousMode(false)
        scheduler.shutdownNow()
    }

    private companion object {
        const val POLL_INTERVAL_SECONDS = 10L
    }
}

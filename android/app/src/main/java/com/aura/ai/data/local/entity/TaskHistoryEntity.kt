package com.aura.ai.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * A record of an actual agent run. Captures the request, the plan that was
 * produced, the observed outcome of each step, and whether the task was
 * genuinely verified as successful (never assumed).
 *
 * The row is written when the plan starts (`RUNNING`) and updated after every
 * completed step, so a run that Android killed can be found and resumed instead of
 * being repeated from the beginning. `finishedAt` is 0 while the run is unfinished.
 */
@Entity(tableName = "task_history")
data class TaskHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val request: String,
    val planJson: String,
    val outcomeJson: String,
    val outcome: TaskOutcome,
    val skillId: Long? = null,
    val startedAt: Long,
    val finishedAt: Long,
    /** What the agent understood the user to want, in one sentence. */
    @ColumnInfo(defaultValue = "''") val objective: String = "",
    /** One of [TaskRunStatus]; old rows are complete runs. */
    @ColumnInfo(defaultValue = "'COMPLETED'") val status: String = TaskRunStatus.COMPLETED.name,
    /** Index of the step that was running when progress was last saved, or -1. */
    @ColumnInfo(defaultValue = "-1") val currentStepIndex: Int = -1,
    /** JSON array of the step indexes whose work is finished and must not run again. */
    @ColumnInfo(defaultValue = "'[]'") val completedStepsJson: String = "[]",
    /** JSON array of {role,text} turns that were in the conversation when the run started. */
    @ColumnInfo(defaultValue = "'[]'") val contextJson: String = "[]",
    @ColumnInfo(defaultValue = "0") val updatedAt: Long = 0,
)

enum class TaskOutcome {
    SUCCESS,
    PARTIAL,
    FAILED,
    ABORTED,
}

/** Lifecycle of a chat task, separate from the learning outcome of its last attempt. */
enum class TaskRunStatus {
    /** Started and not finished: the app died, or the run is still going in this process. */
    RUNNING,
    COMPLETED,
    FAILED,
    /** The owner stopped the response, so the task must not be offered for resume. */
    CANCELLED,
    /** The owner chose to drop the interrupted task. */
    DISCARDED,
}

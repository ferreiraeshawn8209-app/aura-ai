package com.aura.ai.data.local.entity

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

/** Persisted run counts for one reusable skill. Older rows only stored lastResult. */
@Serializable
data class SkillUsageMetrics(
    val totalUses: Int = 0,
    val successfulUses: Int = 0,
    val failedUses: Int = 0,
    val lastResult: String? = null,
) {
    val successRate: Float
        get() = if (totalUses == 0) 0f else successfulUses.toFloat() / totalUses

    fun record(succeeded: Boolean): SkillUsageMetrics = copy(
        totalUses = totalUses + 1,
        successfulUses = successfulUses + if (succeeded) 1 else 0,
        failedUses = failedUses + if (succeeded) 0 else 1,
        lastResult = if (succeeded) "SUCCESS" else "FAILURE",
    )

    companion object {
        fun fromStored(value: String): SkillUsageMetrics {
            val parsed = runCatching { Json.decodeFromString<SkillUsageMetrics>(value) }.getOrNull()
                ?: return SkillUsageMetrics()
            if (parsed.totalUses > 0) {
                val total = parsed.totalUses.coerceAtLeast(0)
                val successful = parsed.successfulUses.coerceIn(0, total)
                return parsed.copy(
                    totalUses = total,
                    successfulUses = successful,
                    failedUses = total - successful,
                )
            }

            // Older releases overwrote the record with only the most recent result.
            // Preserve that one known use as a lower bound; earlier counts are unrecoverable.
            return when (parsed.lastResult) {
                "SUCCESS" -> SkillUsageMetrics(1, 1, 0, "SUCCESS")
                "FAILURE" -> SkillUsageMetrics(1, 0, 1, "FAILURE")
                else -> SkillUsageMetrics()
            }
        }
    }
}

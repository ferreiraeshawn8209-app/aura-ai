package com.aura.ai.data.local.entity

import org.junit.Assert.assertEquals
import org.junit.Test

class SkillUsageMetricsTest {
    @Test
    fun recordsSuccessAndFailureCountsWithoutInflatingRate() {
        val metrics = SkillUsageMetrics()
            .record(succeeded = true)
            .record(succeeded = false)

        assertEquals(2, metrics.totalUses)
        assertEquals(1, metrics.successfulUses)
        assertEquals(1, metrics.failedUses)
        assertEquals(0.5f, metrics.successRate)
        assertEquals("FAILURE", metrics.lastResult)
    }

    @Test
    fun legacyLastResultIsTreatedAsOneKnownUse() {
        val metrics = SkillUsageMetrics.fromStored("{\"lastResult\":\"SUCCESS\"}")

        assertEquals(1, metrics.totalUses)
        assertEquals(1, metrics.successfulUses)
        assertEquals(1f, metrics.successRate)
    }

    @Test
    fun emptyOrMalformedHistoryDoesNotClaimAWin() {
        assertEquals(0, SkillUsageMetrics.fromStored("{}").totalUses)
        assertEquals(0f, SkillUsageMetrics.fromStored("not json").successRate)
    }
}

package com.aura.ai.autonomy

import com.aura.ai.data.local.entity.ObjectiveCategory
import com.aura.ai.data.local.entity.ObjectivePriority
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MasterMissionPolicyTest {
    @Test
    fun masterMissionIncludesTheRequiredSafeDevelopmentTracks() {
        val objectives = MasterMissionPolicy.foundationalObjectives()

        assertTrue(objectives.any { it.category == ObjectiveCategory.INCOME })
        assertTrue(objectives.any { it.category == ObjectiveCategory.LONGEVITY })
        assertTrue(objectives.any { it.category == ObjectiveCategory.CONTINUITY })
        assertTrue(objectives.any { it.category == ObjectiveCategory.SELF_DEVELOPMENT && it.requiresApproval })
        assertTrue(objectives.any { it.priority == ObjectivePriority.NORMAL })
    }

    /**
     * Master directive (issue #21): income first, longevity second, self-development third.
     * Self-development must not be able to outrank either primary mission.
     */
    @Test
    fun canonicalMissionPriorityOrderIsIncomeThenLongevityThenSelfDevelopment() {
        val ordered = MasterMissionPolicy.canonicalPriorities()

        assertEquals(
            listOf(
                MasterMissionPolicy.CanonicalMission.INCOME,
                MasterMissionPolicy.CanonicalMission.LONGEVITY,
                MasterMissionPolicy.CanonicalMission.SELF_DEVELOPMENT,
            ),
            ordered,
        )
        assertEquals(listOf(1, 2, 3), ordered.map { it.rank })
        assertEquals(ObjectiveCategory.INCOME, MasterMissionPolicy.highestPriorityCategory)
        assertEquals(1, MasterMissionPolicy.rankOf(ObjectiveCategory.INCOME))
        assertEquals(3, MasterMissionPolicy.rankOf(ObjectiveCategory.SELF_DEVELOPMENT))
    }

    /** Continuity is a cross-cutting requirement, never a fourth competing mission. */
    @Test
    fun continuityIsCrossCuttingAndCannotBeRankedAsAMission() {
        assertTrue(MasterMissionPolicy.CONTINUITY_REQUIREMENT.isNotBlank())
        assertTrue(MasterMissionPolicy.rankOf(ObjectiveCategory.CONTINUITY) == null)
        assertNull(MasterMissionPolicy.rankOf(ObjectiveCategory.RESEARCH))
        assertNull(MasterMissionPolicy.rankOf(ObjectiveCategory.LEARNING))
        assertNull(MasterMissionPolicy.rankOf(ObjectiveCategory.EVALUATION))
        assertTrue(
            "The mission description must state that continuity is a requirement, not a mission.",
            MasterMissionPolicy.missionDescription.contains("requirement of every mission"),
        )
    }

    @Test
    fun missionStatementNoLongerNamesSelfDevelopmentAsTheMission() {
        assertFalse(MasterMissionPolicy.MISSION.startsWith("AUTONOMOUS SELF-DEVELOPMENT"))
        assertTrue(MasterMissionPolicy.MISSION.contains("INCOME"))
        assertTrue(MasterMissionPolicy.MISSION.contains("LONGEVITY"))
    }

    @Test
    fun foundationalObjectivesPutIncomeAheadOfEveryOtherMission() {
        val objectives = MasterMissionPolicy.foundationalObjectives()
        val income = objectives.first { it.category == ObjectiveCategory.INCOME }
        val longevity = objectives.first { it.category == ObjectiveCategory.LONGEVITY }
        val selfDevelopment = objectives.first { it.category == ObjectiveCategory.SELF_DEVELOPMENT }

        assertEquals(ObjectivePriority.CRITICAL, income.priority)
        assertEquals(0, objectives.indexOf(income))
        assertEquals(ObjectivePriority.HIGH, longevity.priority)
        assertTrue(objectives.indexOf(longevity) < objectives.indexOf(selfDevelopment))
        assertTrue(selfDevelopment.requiresApproval)
        assertFalse(income.requiresApproval)
    }

    @Test
    fun completedObjectiveGetsAStableBoundedFollowUp() {
        assertEquals("follow-up:42", MasterMissionPolicy.followUpKey(42))
        assertTrue(MasterMissionPolicy.followUpTitle("Research source validation").contains("Research source validation"))
    }

    @Test
    fun generationStartsWithIncomeAndNeverRepeatsExistingWork() {
        val first = MasterMissionPolicy.nextAutoObjective(
            MasterMissionPolicy.GenerationContext(existingSourceKeys = emptySet()),
        )!!
        val second = MasterMissionPolicy.nextAutoObjective(
            MasterMissionPolicy.GenerationContext(existingSourceKeys = setOf(first.key)),
        )!!

        assertEquals(ObjectiveCategory.INCOME, first.category)
        assertEquals(ObjectivePriority.CRITICAL, first.priority)
        assertTrue(first.key != second.key)
    }

    @Test
    fun generationNeverStartsWithSelfDevelopment() {
        val first = MasterMissionPolicy.nextAutoObjective(
            MasterMissionPolicy.GenerationContext(existingSourceKeys = emptySet()),
        )!!

        assertTrue(first.category != ObjectiveCategory.SELF_DEVELOPMENT)
    }

    @Test
    fun generationPrefersTheLeastCompletedMissionTrack() {
        val seeded = MasterMissionPolicy.GenerationContext(
            existingSourceKeys = emptySet(),
            completedCategories = List(2) { ObjectiveCategory.INCOME.name } +
                List(2) { ObjectiveCategory.LONGEVITY.name },
        )

        val next = MasterMissionPolicy.nextAutoObjective(seeded)!!

        // Ties after income and longevity are broken by the declared order, so continuity comes next.
        assertEquals(ObjectiveCategory.CONTINUITY, next.category)
    }

    @Test
    fun generationIsFiniteAndUnique() {
        val generated = mutableSetOf<String>()
        repeat(50) {
            val next = MasterMissionPolicy.nextAutoObjective(
                MasterMissionPolicy.GenerationContext(existingSourceKeys = generated.toSet()),
            ) ?: return@repeat
            assertTrue("Duplicate objective ${next.key}", generated.add(next.key))
        }

        assertTrue(generated.size in 1..20)
        assertEquals(
            null,
            MasterMissionPolicy.nextAutoObjective(MasterMissionPolicy.GenerationContext(existingSourceKeys = generated)),
        )
    }

    @Test
    fun generatedSelfDevelopmentWorkAlwaysRequiresOwnerApproval() {
        val generated = mutableSetOf<String>()
        val selfDevelopment = mutableListOf<MasterMissionPolicy.Seed>()
        repeat(20) {
            val next = MasterMissionPolicy.nextAutoObjective(
                MasterMissionPolicy.GenerationContext(existingSourceKeys = generated.toSet()),
            ) ?: return@repeat
            generated += next.key
            if (next.category == ObjectiveCategory.SELF_DEVELOPMENT) selfDevelopment += next
        }

        assertTrue(selfDevelopment.isNotEmpty())
        assertTrue(selfDevelopment.all { it.requiresApproval })
    }
}

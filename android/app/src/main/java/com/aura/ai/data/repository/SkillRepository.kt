package com.aura.ai.data.repository

import com.aura.ai.data.local.dao.SkillDao
import com.aura.ai.data.local.entity.SkillEntity
import com.aura.ai.data.local.entity.SkillUsageMetrics
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject

class SkillRepository @Inject constructor(
    private val skillDao: SkillDao,
    private val json: Json,
) {
    suspend fun findRelevant(query: String): List<SkillEntity> {
        val storedSkills = skillDao.getAllSkills().firstOrNull().orEmpty()
        return SkillRelevancePolicy.rank(query, storedSkills)
    }

    suspend fun createDraft(name: String, description: String, instructions: String): Long =
        skillDao.insertSkill(
            SkillEntity(
                name = name,
                description = description,
                instructions = instructions,
                status = "DRAFT",
                testCriteria = "[]",
                verificationCriteria = "[]",
            ),
        )

    suspend fun approveDraft(id: Long): Boolean {
        val skill = skillDao.getSkillById(id) ?: return false
        // LEARN is the legacy status used for failed-run revision candidates.
        if (skill.status !in REVIEWABLE_DRAFT_STATUSES) return false
        skillDao.updateSkill(skill.copy(status = "STORE", updatedTimestamp = System.currentTimeMillis()))
        return true
    }

    suspend fun recordUse(skillId: Long, succeeded: Boolean) {
        val skill = skillDao.getSkillById(skillId) ?: return
        val metrics = skill.usageMetrics.record(succeeded)
        skillDao.updateSkill(
            skill.copy(
                evaluationData = json.encodeToString(metrics),
                lastEvaluatedTimestamp = System.currentTimeMillis(),
                updatedTimestamp = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun create(name: String, description: String, procedureJson: String): Long {
        return createSkill(
            name = name,
            description = description,
            instructions = procedureJson,
            testCriteria = "[]",
            verificationCriteria = "[]"
        )
    }

    suspend fun markVerified(id: Long) {
        updateSkillStatus(id, "VERIFIED")
    }

    suspend fun evolve(parent: SkillEntity, newProcedureJson: String): Long {
        return createDraft(
            name = "${parent.name} (revision draft)",
            description = parent.description,
            instructions = buildString {
                appendLine("Revision candidate for skill #${parent.id} \"${parent.name}\".")
                appendLine("Created from a run that did not pass verification. This candidate is inactive and has not been proven to work.")
                appendLine()
                append(newProcedureJson)
            },
        )
    }

    fun observeAll(): Flow<List<SkillEntity>> {
        return getAllSkills()
    }
    suspend fun createSkill(
        name: String,
        description: String,
        instructions: String,
        testCriteria: String,
        verificationCriteria: String
    ): Long {
        return skillDao.insertSkill(
            SkillEntity(
                name = name,
                description = description,
                instructions = instructions,
                status = "LEARN",
                testCriteria = testCriteria,
                verificationCriteria = verificationCriteria
            )
        )
    }

    suspend fun updateSkillStatus(id: Long, newStatus: String) {
        val skill = skillDao.getSkillById(id) ?: return
        skillDao.updateSkill(
            skill.copy(
                status = newStatus,
                updatedTimestamp = System.currentTimeMillis()
            )
        )
    }

    suspend fun recordEvaluation(id: Long, evaluationData: String) {
        val skill = skillDao.getSkillById(id) ?: return
        skillDao.updateSkill(
            skill.copy(
                evaluationData = evaluationData,
                lastEvaluatedTimestamp = System.currentTimeMillis(),
                updatedTimestamp = System.currentTimeMillis()
            )
        )
    }

    suspend fun getSkillByName(name: String): SkillEntity? {
        return skillDao.getSkillByName(name)
    }

    fun getSkillsByStatus(status: String): Flow<List<SkillEntity>> {
        return skillDao.getSkillsByStatus(status)
    }

    fun getAllSkills(): Flow<List<SkillEntity>> {
        return skillDao.getAllSkills()
    }

    fun getTrustedSkills(): Flow<List<SkillEntity>> {
        return skillDao.getTrustedSkills()
    }

    suspend fun getSkillCount(): Int {
        return skillDao.getSkillCount()
    }

    private companion object {
        val REVIEWABLE_DRAFT_STATUSES = setOf("DRAFT", "LEARN")
    }
}

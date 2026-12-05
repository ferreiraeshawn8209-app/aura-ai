package com.aura.ai.autonomy

import com.aura.ai.data.local.dao.AutonomousWorkDao
import com.aura.ai.data.local.entity.ActivityKind
import com.aura.ai.data.local.entity.AutonomousActivityEntity
import com.aura.ai.data.local.entity.SelfDevelopmentRunEntity
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Narrow persistence port for self-development runs and the durable activity log. Keeping it
 * an interface lets the runner be tested headlessly with an in-memory store while production
 * uses Room.
 *
 * The lease operations are single statements rather than a read followed by a write: atomic
 * acquisition is the whole point, so it cannot be expressed as load-then-save here. The
 * `…IfOwned` writes are the same idea in the other direction: they change the row only while the
 * caller still owns its lease, so a superseded attempt cannot record a result or overwrite the
 * attempt that replaced it.
 */
interface SelfDevelopmentRunStore {
    suspend fun runFor(objectiveId: Long): SelfDevelopmentRunEntity?

    /**
     * The newest verified run with the same [capability] other than [excludingObjectiveId], used
     * as the measured baseline. Null when this is the capability's first verified run.
     */
    suspend fun previousVerifiedRun(
        capability: String,
        excludingObjectiveId: Long,
    ): SelfDevelopmentRunEntity?
    suspend fun insertRun(run: SelfDevelopmentRunEntity): Long

    /** Unconditional write, used only by an owner action that deliberately takes the run over. */
    suspend fun updateRun(run: SelfDevelopmentRunEntity)

    /** Returns 1 only for the caller that now owns the run's lease, 0 for every other attempt. */
    suspend fun claimRun(id: Long, owner: String, until: Long, now: Long): Int

    /** Returns 1 when the owning attempt extended its lease, 0 when it no longer owns it. */
    suspend fun renewRunLease(id: Long, owner: String, until: Long, now: Long): Int

    suspend fun releaseRunLease(id: Long, owner: String, now: Long): Int

    suspend fun resumeRunIfOwned(id: Long, owner: String, starts: Int, now: Long): Int
    suspend fun pinRunIfOwned(id: Long, owner: String, sha: String, now: Long): Int
    suspend fun recordTestsIfOwned(id: Long, owner: String, detail: String, now: Long): Int
    suspend fun recordBuildIfOwned(id: Long, owner: String, detail: String, now: Long): Int
    suspend fun finishRunIfOwned(
        id: Long,
        owner: String,
        status: String,
        reason: String,
        gapKind: String?,
        failureKind: String?,
        now: Long,
    ): Int

    /**
     * Stores the evidence of a completed inspection on the run. 0 when there is no such run.
     *
     * Deliberately not lease-scoped: the run is already finished and unleased when the
     * inspection runs, and this write touches only the evidence columns. A null
     * [candidateCommit] records the four file reads of a run that stopped before pinning.
     */
    suspend fun recordInspection(
        objectiveId: Long,
        baseCommit: String,
        candidateCommit: String?,
        now: Long,
    ): Int

    suspend fun appendActivity(activity: AutonomousActivityEntity): Long
    fun observeRecentActivity(limit: Int): Flow<List<AutonomousActivityEntity>>

    /** Newest rows of one log [stage]; an empty stage matches nothing that was recorded. */
    fun observeRecentActivityForStage(stage: String, limit: Int): Flow<List<AutonomousActivityEntity>>

    /**
     * Newest row of one log [stage] for this objective with exactly this [detail], or null. Read
     * before appending a decision so the same one is not stored twice for one observation.
     */
    suspend fun recordedStageEntry(
        objectiveId: Long,
        stage: String,
        detail: String,
    ): AutonomousActivityEntity?
}

@Singleton
class RoomSelfDevelopmentRunStore @Inject constructor(
    private val dao: AutonomousWorkDao,
) : SelfDevelopmentRunStore {
    override suspend fun runFor(objectiveId: Long): SelfDevelopmentRunEntity? = dao.runFor(objectiveId)

    override suspend fun previousVerifiedRun(
        capability: String,
        excludingObjectiveId: Long,
    ): SelfDevelopmentRunEntity? = dao.previousVerifiedRun(capability, excludingObjectiveId)
    override suspend fun insertRun(run: SelfDevelopmentRunEntity): Long = dao.insertRun(run)
    override suspend fun updateRun(run: SelfDevelopmentRunEntity) = dao.updateRun(run)
    override suspend fun claimRun(id: Long, owner: String, until: Long, now: Long): Int =
        dao.claimRun(id, owner, until, now)
    override suspend fun renewRunLease(id: Long, owner: String, until: Long, now: Long): Int =
        dao.renewRunLease(id, owner, until, now)
    override suspend fun releaseRunLease(id: Long, owner: String, now: Long): Int =
        dao.releaseRunLease(id, owner, now)
    override suspend fun resumeRunIfOwned(id: Long, owner: String, starts: Int, now: Long): Int =
        dao.resumeRunIfOwned(id, owner, starts, now)
    override suspend fun pinRunIfOwned(id: Long, owner: String, sha: String, now: Long): Int =
        dao.pinRunIfOwned(id, owner, sha, now)
    override suspend fun recordTestsIfOwned(id: Long, owner: String, detail: String, now: Long): Int =
        dao.recordTestsIfOwned(id, owner, detail, now)
    override suspend fun recordBuildIfOwned(id: Long, owner: String, detail: String, now: Long): Int =
        dao.recordBuildIfOwned(id, owner, detail, now)
    override suspend fun finishRunIfOwned(
        id: Long,
        owner: String,
        status: String,
        reason: String,
        gapKind: String?,
        failureKind: String?,
        now: Long,
    ): Int = dao.finishRunIfOwned(id, owner, status, reason, gapKind, failureKind, now)
    override suspend fun recordInspection(
        objectiveId: Long,
        baseCommit: String,
        candidateCommit: String?,
        now: Long,
    ): Int = dao.recordInspection(objectiveId, baseCommit, candidateCommit, now)
    override suspend fun appendActivity(activity: AutonomousActivityEntity): Long = dao.insertActivity(activity)
    override fun observeRecentActivity(limit: Int): Flow<List<AutonomousActivityEntity>> =
        dao.observeRecentActivity(limit)
    override fun observeRecentActivityForStage(
        stage: String,
        limit: Int,
    ): Flow<List<AutonomousActivityEntity>> = dao.observeRecentActivityForStage(stage, limit)
    override suspend fun recordedStageEntry(
        objectiveId: Long,
        stage: String,
        detail: String,
    ): AutonomousActivityEntity? = dao.recordedStageEntry(objectiveId, stage, detail)
}

/** Convenience factory used by the ledger; keeps every log row shaped the same way. */
internal fun activity(
    kind: ActivityKind,
    message: String,
    objectiveId: Long? = null,
    step: String? = null,
    detail: String = "",
): AutonomousActivityEntity = AutonomousActivityEntity(
    kind = kind.name,
    objectiveId = objectiveId,
    stage = step,
    message = message.take(240),
    detail = detail.take(SelfDevelopmentRunPolicy.MAX_DETAIL_CHARS),
)

package com.aura.ai.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.aura.ai.data.local.entity.AutonomousActivityEntity
import com.aura.ai.data.local.entity.SelfDevelopmentRunEntity
import com.aura.ai.data.local.entity.WorkflowDispatchClaimEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AutonomousWorkDao {
    /** The unique objectiveId index makes a second insert for the same objective a no-op. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertRun(run: SelfDevelopmentRunEntity): Long

    /** Unconditional write, used only by an owner action that deliberately takes the run over. */
    @Update
    suspend fun updateRun(run: SelfDevelopmentRunEntity)

    /**
     * Takes the run's lease in one statement. SQLite applies an UPDATE atomically, so of two
     * attempts racing for the same row only one can match: the other sees the fresh, unexpired
     * lease and gets 0. The same owner may re-take its own lease, which makes a resumed attempt
     * idempotent, and an expired lease is claimable so a killed process cannot wedge the run.
     */
    @Query(
        "UPDATE self_development_runs SET leaseOwner = :owner, leaseUntil = :until, updatedAt = :now " +
            "WHERE id = :id AND (leaseOwner IS NULL OR leaseOwner = :owner " +
            "OR leaseUntil IS NULL OR leaseUntil <= :now)",
    )
    suspend fun claimRun(id: Long, owner: String, until: Long, now: Long): Int

    /** Extends the lease for the attempt that owns it; 0 means the lease is no longer ours. */
    @Query(
        "UPDATE self_development_runs SET leaseUntil = :until, updatedAt = :now " +
            "WHERE id = :id AND leaseOwner = :owner",
    )
    suspend fun renewRunLease(id: Long, owner: String, until: Long, now: Long): Int

    /** Frees the lease of a finished run so a new attempt can start without waiting for expiry. */
    @Query(
        "UPDATE self_development_runs SET leaseOwner = NULL, leaseUntil = NULL, updatedAt = :now " +
            "WHERE id = :id AND leaseOwner = :owner",
    )
    suspend fun releaseRunLease(id: Long, owner: String, now: Long): Int

    /**
     * Every write a running attempt makes is scoped by `leaseOwner`, in the same statement that
     * changes the row. An attempt whose lease expired and was taken over therefore cannot write a
     * result or overwrite the new owner's state: it matches no row and gets 0.
     */
    @Query(
        "UPDATE self_development_runs SET starts = :starts, updatedAt = :now " +
            "WHERE id = :id AND leaseOwner = :owner",
    )
    suspend fun resumeRunIfOwned(id: Long, owner: String, starts: Int, now: Long): Int

    @Query(
        "UPDATE self_development_runs SET candidateSha = :sha, updatedAt = :now " +
            "WHERE id = :id AND leaseOwner = :owner",
    )
    suspend fun pinRunIfOwned(id: Long, owner: String, sha: String, now: Long): Int

    @Query(
        "UPDATE self_development_runs SET testResult = :detail, updatedAt = :now " +
            "WHERE id = :id AND leaseOwner = :owner",
    )
    suspend fun recordTestsIfOwned(id: Long, owner: String, detail: String, now: Long): Int

    @Query(
        "UPDATE self_development_runs SET buildResult = :detail, updatedAt = :now " +
            "WHERE id = :id AND leaseOwner = :owner",
    )
    suspend fun recordBuildIfOwned(id: Long, owner: String, detail: String, now: Long): Int

    @Query(
        "UPDATE self_development_runs SET status = :status, lastError = :reason, gapKind = :gapKind, " +
            "failureKind = :failureKind, finishedAt = :now, updatedAt = :now, " +
            "leaseOwner = NULL, leaseUntil = NULL " +
            "WHERE id = :id AND leaseOwner = :owner",
    )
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
     * Stores the evidence of the read-only inspection that just finished for a blocked run.
     *
     * Not lease-scoped on purpose: the attempt that ran the inspection has already finished the
     * run and released its lease. The statement only fills the three evidence columns, so it
     * cannot restart the run, change its status or overwrite a recorded test or build result.
     * A null [candidateCommit] records the four file reads of a run that stopped before
     * pinning: the candidate branch did not exist, and a retry resolves it live.
     */
    @Query(
        "UPDATE self_development_runs SET inspectionBaseCommit = :baseCommit, " +
            "inspectionCommit = :candidateCommit, inspectionRecordedAt = :now " +
            "WHERE objectiveId = :objectiveId",
    )
    suspend fun recordInspection(
        objectiveId: Long,
        baseCommit: String,
        candidateCommit: String?,
        now: Long,
    ): Int

    @Query("SELECT * FROM self_development_runs WHERE objectiveId = :objectiveId LIMIT 1")
    suspend fun runFor(objectiveId: Long): SelfDevelopmentRunEntity?

    /**
     * The newest verified run with the same [capability] other than [excludingObjectiveId]: the
     * measured baseline a finished run is compared against. The review branch embeds the objective
     * id, so matching on the branch would never find a baseline; the capability key is what
     * objectives developing the same capability share. Both recorded results must be present, so an
     * unmeasured historical run never becomes a baseline.
     */
    @Query(
        "SELECT * FROM self_development_runs WHERE capability = :capability AND status = 'VERIFIED' " +
            "AND testResult != '' AND buildResult != '' AND objectiveId != :excludingObjectiveId " +
            "ORDER BY finishedAt DESC, id DESC LIMIT 1",
    )
    suspend fun previousVerifiedRun(
        capability: String,
        excludingObjectiveId: Long,
    ): SelfDevelopmentRunEntity?

    /** Returns 1 for the attempt that now owns the dispatch right, 0 when another one holds it. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertDispatchClaim(claim: WorkflowDispatchClaimEntity): Long

    /** Takes over a claim whose holder died, in one statement; 0 means it is still live. */
    @Query(
        "UPDATE workflow_dispatch_claims SET holder = :holder, claimedAt = :now, expiresAt = :expires " +
            "WHERE claimKey = :claimKey AND expiresAt <= :now",
    )
    suspend fun takeExpiredDispatchClaim(
        claimKey: String,
        holder: String,
        now: Long,
        expires: Long,
    ): Int

    @Query("DELETE FROM workflow_dispatch_claims WHERE claimKey = :claimKey AND holder = :holder")
    suspend fun releaseDispatchClaim(claimKey: String, holder: String): Int

    @Query(
        "SELECT holder FROM workflow_dispatch_claims " +
            "WHERE claimKey = :claimKey AND expiresAt > :now LIMIT 1",
    )
    suspend fun liveDispatchHolder(claimKey: String, now: Long): String?

    @Insert
    suspend fun insertActivity(activity: AutonomousActivityEntity): Long

    @Query("SELECT * FROM autonomous_activity_log ORDER BY createdAt DESC, id DESC LIMIT :limit")
    fun observeRecentActivity(limit: Int): Flow<List<AutonomousActivityEntity>>

    /**
     * The newest rows of one [stage], so a kind of decision can be read without parsing
     * free text. An implementation proposal is recorded with the `PROPOSAL` stage, so it can be
     * shown next to the blocked objective it was written for.
     */
    @Query(
        "SELECT * FROM autonomous_activity_log WHERE stage = :stage " +
            "ORDER BY createdAt DESC, id DESC LIMIT :limit",
    )
    fun observeRecentActivityForStage(
        stage: String,
        limit: Int,
    ): Flow<List<AutonomousActivityEntity>>

    /**
     * The newest row of one [stage] recorded for an objective with exactly this [detail], so a
     * repeated observation can be recognised without parsing text and without a new column.
     */
    @Query(
        "SELECT * FROM autonomous_activity_log WHERE objectiveId = :objectiveId " +
            "AND stage = :stage AND detail = :detail ORDER BY createdAt DESC, id DESC LIMIT 1",
    )
    suspend fun recordedStageEntry(
        objectiveId: Long,
        stage: String,
        detail: String,
    ): AutonomousActivityEntity?
}

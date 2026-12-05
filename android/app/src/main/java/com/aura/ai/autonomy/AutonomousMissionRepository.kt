package com.aura.ai.autonomy

import com.aura.ai.data.local.dao.AutonomousMissionDao
import com.aura.ai.data.local.dao.ResearchDao
import com.aura.ai.data.local.entity.ActivityKind
import com.aura.ai.data.local.entity.AutonomousActivityEntity
import com.aura.ai.data.local.entity.AutonomousMissionEntity
import com.aura.ai.data.local.entity.AutonomousObjectiveEntity
import com.aura.ai.data.local.entity.ObjectiveCategory
import com.aura.ai.data.local.entity.ObjectivePriority
import com.aura.ai.data.local.entity.ObjectiveStatus
import com.aura.ai.data.local.entity.SelfDevelopmentRunStatus
import com.aura.ai.data.settings.SettingsRepository
import com.aura.ai.research.ResearchScheduler
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

data class AutonomousMissionDashboard(
    val mission: AutonomousMissionEntity,
    val active: AutonomousObjectiveEntity?,
    val queue: List<AutonomousObjectiveEntity>,
    /** Objectives a run gave up on; the owner can still ask for a fresh CI run on one of them. */
    val blocked: List<AutonomousObjectiveEntity>,
    val completed: List<AutonomousObjectiveEntity>,
    val nextGeneratedObjective: String,
    val researchProgress: String,
    val learningProgress: String,
    val selfDevelopmentProgress: String,
    val selfDevelopmentTarget: String,
    /** Most recent durable decisions, results, failures and recoveries, newest first. */
    val activity: List<AutonomousActivityEntity>,
    /**
     * The recorded implementation proposal for each blocked objective, keyed by objective id.
     * It is the plan the owner can act on: what was observed, the files, and the check each
     * step must satisfy. Aura has not made the change; the plan says so itself. An objective
     * with no recorded proposal is absent from the map rather than shown with a guess.
     */
    val blockedProposals: Map<Long, String> = emptyMap(),
)

/** How many recorded proposals are read; each is tied to one blocked objective. */
private const val BLOCKED_PROPOSAL_LIMIT = 24

/**
 * Persistent backing for the existing Aura task engine. Safe research and evaluation
 * run automatically; code changes run only inside the self-development workspace with
 * owner approval, an isolated branch, and real build/test evidence.
 */
@Singleton
class AutonomousMissionRepository @Inject constructor(
    private val missionDao: AutonomousMissionDao,
    private val researchDao: ResearchDao,
    private val researchScheduler: ResearchScheduler,
    private val scheduler: AutonomousMissionScheduler,
    private val settings: SettingsRepository,
    private val selfDevelopmentRunner: SelfDevelopmentRunner,
    private val gapInspection: DevelopmentGapInspection,
    private val ledger: SelfDevelopmentLedger,
) {
    val dashboard: Flow<AutonomousMissionDashboard> = combine(
        missionDao.observeMission(),
        missionDao.observeObjectives(),
        researchDao.observeReports(),
        settings.settings,
        ledger.observeActivity(12),
    ) { savedMission, objectives, reports, savedSettings, recentActivity ->
        val mission = savedMission ?: defaultMission()
        val active = objectives.firstOrNull { it.status == ObjectiveStatus.ACTIVE.name }
        val pendingApproval = objectives.count {
            it.requiresOwnerApproval && it.status == ObjectiveStatus.AWAITING_APPROVAL.name
        }
        val completedLearning = objectives.count {
            it.category == ObjectiveCategory.LEARNING.name && it.status == ObjectiveStatus.COMPLETED.name
        }
        val queuedLearning = objectives.count {
            it.category == ObjectiveCategory.LEARNING.name &&
                it.status in setOf(ObjectiveStatus.QUEUED.name, ObjectiveStatus.AWAITING_APPROVAL.name)
        }
        val completedSelfDevelopment = objectives.count {
            it.category == ObjectiveCategory.SELF_DEVELOPMENT.name && it.status == ObjectiveStatus.COMPLETED.name
        }
        val approvedReports = reports.count { it.status == "COMPLETE" && it.reviewedAt != null }
        AutonomousMissionDashboard(
            mission = mission,
            active = active,
            queue = objectives.filter {
                it.status in setOf(ObjectiveStatus.QUEUED.name, ObjectiveStatus.AWAITING_APPROVAL.name)
            },
            blocked = objectives.filter { it.status == ObjectiveStatus.BLOCKED.name },
            completed = objectives.filter { it.status == ObjectiveStatus.COMPLETED.name },
            nextGeneratedObjective = ObjectiveSelectionPolicy.selectNext(objectives)?.title
                ?: mission.nextObjective,
            researchProgress = if (reports.isEmpty()) {
                "No mission research report has completed yet."
            } else {
                "${reports.count { it.status == "COMPLETE" }} completed research report(s); " +
                    "$approvedReports approved for agent answers."
            },
            learningProgress = "$completedLearning learning objective(s) completed; $queuedLearning queued.",
            selfDevelopmentProgress = "$completedSelfDevelopment tested self-development objective(s) completed" +
                if (pendingApproval > 0) {
                    "; $pendingApproval awaiting your approval before any code runs. Production deployment always needs owner approval."
                } else {
                    "; production deployment always needs owner approval."
                },
            selfDevelopmentTarget = savedSettings.selfDevelopmentRepository,
            activity = recentActivity,
        )
        // The proposal is recorded when a run blocks, so it is combined separately: reading it
        // from the newest activity alone would drop it as soon as newer decisions arrived.
    }.combine(ledger.observeProposals(BLOCKED_PROPOSAL_LIMIT)) { dashboard, proposals ->
        dashboard.copy(blockedProposals = proposalsForBlocked(dashboard.blocked, proposals))
    }

    suspend fun ensureInitialized() {
        val existing = missionDao.mission()
        if (existing == null) missionDao.saveMission(defaultMission())
        MasterMissionPolicy.foundationalObjectives().forEach { seed ->
            missionDao.insertObjective(
                AutonomousObjectiveEntity(
                    title = seed.title,
                    category = seed.category.name,
                    priority = seed.priority.name,
                    requiresOwnerApproval = seed.requiresApproval,
                    sourceKey = seed.key,
                    gapDerived = false,
                ),
            )
        }
        // Existing enabled research goals remain intact and are represented as sub-objectives rather than replaced.
        researchDao.observeGoals().first().filter { it.enabled }.forEach { goal ->
            missionDao.insertObjective(
                AutonomousObjectiveEntity(
                    title = "Continue existing research: ${goal.topic}".take(240),
                    category = ObjectiveCategory.RESEARCH.name,
                    priority = ObjectivePriority.NORMAL.name,
                    researchGoalId = goal.id,
                    sourceKey = "existing-research:${goal.id}",
                    // Adopting an existing research goal is planned work, never gap-derived:
                    // stated rather than left to the column default.
                    gapDerived = false,
                ),
            )
        }
        markAwaitingApproval()
        runCycle()
    }

    suspend fun setPursueGoal(enabled: Boolean) {
        ensureMissionExists()
        val current = missionDao.mission() ?: defaultMission()
        missionDao.saveMission(
            current.copy(
                pursueEnabled = enabled,
                currentActivity = if (enabled) "Selecting the next safe mission objective." else "Pursue Goal is paused by the owner.",
                updatedAt = System.currentTimeMillis(),
            ),
        )
        scheduler.sync(enabled)
        if (enabled) {
            scheduler.runNow()
            runCycle()
        }
    }

    /** Called by WorkManager and after an owner action; idempotent across app restarts. */
    /**
     * Records a cycle that WorkManager will not retry, with the evidence needed to explain it.
     * Without this a permanent failure would only be visible as a worker that stopped.
     */
    suspend fun recordCycleFailure(message: String, detail: String) {
        ledger.record(com.aura.ai.data.local.entity.ActivityKind.FAILURE, null, message, detail)
    }

    suspend fun runCycle() {
        ensureMissionExists()
        var mission = missionDao.mission() ?: return
        if (!mission.pursueEnabled) return
        markAwaitingApproval()
        val active = missionDao.activeObjective()
        if (active != null) {
            reconcileCompletedResearch(active)
            mission = missionDao.mission() ?: return
            if (mission.activeObjectiveId != null) {
                // An approved self-development objective continues from its stored checkpoints after
                // a restart; other categories wait for their own pipeline or the owner's review.
                if (active.category == ObjectiveCategory.SELF_DEVELOPMENT.name) {
                    runSelfDevelopment(active)
                }
                return
            }
        }
        replenishQueue()
        val next = ObjectiveSelectionPolicy.selectNext(missionDao.eligibleObjectives()) ?: return
        val now = System.currentTimeMillis()
        ledger.recordDecision(
            objectiveId = next.id,
            message = "Selected '${next.title.take(120)}' (${next.priority}) as the next safe objective.",
        )
        missionDao.updateObjectiveStatus(next.id, ObjectiveStatus.ACTIVE.name, "Selected by the master-mission scheduler.", now)
        missionDao.saveMission(
            mission.copy(
                activeObjectiveId = next.id,
                currentActivity = "Working on: ${next.title}",
                nextObjective = nextObjectiveText(),
                updatedAt = now,
            ),
        )
        // The existing research pipeline remains responsible for all external research and source validation.
        next.researchGoalId?.let { researchScheduler.runNow(it) }
    }

    /**
     * Owner approval for one queued objective. Self-development objectives then run
     * through the isolated coding workspace; nothing is merged or deployed here.
     */
    suspend fun approveObjective(id: Long) {
        ensureMissionExists()
        val objective = missionDao.objective(id) ?: return
        if (!objective.requiresOwnerApproval) return
        if (objective.status != ObjectiveStatus.QUEUED.name &&
            objective.status != ObjectiveStatus.AWAITING_APPROVAL.name
        ) return
        val now = System.currentTimeMillis()
        missionDao.updateObjectiveStatus(
            id,
            ObjectiveStatus.ACTIVE.name,
            "Owner approved this objective for isolated execution.",
            now,
        )
        val mission = missionDao.mission() ?: defaultMission()
        missionDao.saveMission(
            mission.copy(
                activeObjectiveId = id,
                currentActivity = "Owner approved: ${objective.title}",
                updatedAt = now,
            ),
        )
        ledger.recordDecision(
            objectiveId = id,
            message = "Owner approved '${objective.title.take(120)}' for isolated execution.",
        )
        if (objective.category == ObjectiveCategory.SELF_DEVELOPMENT.name) {
            // The status was updated in the database above; the entity read at the top still
            // carries the old one, and runSelfDevelopment refuses anything that is not ACTIVE. A
            // stale copy therefore made an approval record its decision and start nothing until
            // the next periodic cycle.
            runSelfDevelopment(objective.copy(status = ObjectiveStatus.ACTIVE.name))
        }
    }

    /**
     * The owner's override for a blocked self-development verification: verify the same pinned
     * commit with a new CI run instead of accepting the failed or cancelled run that reuse found.
     *
     * Reuse stays the default everywhere else; this is the only path that spends a second run on
     * one commit, and it still writes, merges and deploys nothing. The result is the same evidence
     * a normal run produces, so a second failure cannot be reported as anything but blocked.
     */
    suspend fun retryWithFreshVerification(id: Long) {
        ensureMissionExists()
        val objective = missionDao.objective(id) ?: return
        if (objective.category != ObjectiveCategory.SELF_DEVELOPMENT.name) return
        if (objective.status != ObjectiveStatus.BLOCKED.name) return
        val run = ledger.run(id) ?: return
        if (run.status != SelfDevelopmentRunStatus.BLOCKED.name) return
        val now = System.currentTimeMillis()
        ledger.reopenForFreshVerification(run, now)
        missionDao.updateObjectiveStatus(
            id,
            ObjectiveStatus.ACTIVE.name,
            "Owner asked for a fresh CI run for the pinned commit.",
            now,
        )
        missionDao.mission()?.let { mission ->
            missionDao.saveMission(
                mission.copy(
                    activeObjectiveId = id,
                    currentActivity = "Fresh CI run requested by the owner: ${objective.title}",
                    updatedAt = now,
                ),
            )
        }
        runSelfDevelopment(objective.copy(status = ObjectiveStatus.ACTIVE.name))
    }

    /**
     * Queues development tasks derived from signals Aura actually observed (a failed build, a
     * failing test run, a repository without a test workflow, a marker in a read file). Each gap
     * has a stable source key, so re-observing the same gap cannot queue duplicate work, and every
     * gap is approval-gated: this stores work; it does not run code.
     *
     * @return how many new objectives were queued.
     */
    suspend fun queueDevelopmentGaps(signals: List<DevelopmentGapPolicy.Signal>): Int {
        ensureMissionExists()
        val gaps = DevelopmentGapPolicy.identify(signals)
        var queued = 0
        for (gap in gaps) {
            val seed = gap.toSeed()
            val rowId = missionDao.insertObjective(
                AutonomousObjectiveEntity(
                    title = seed.title,
                    category = seed.category.name,
                    priority = seed.priority.name,
                    requiresOwnerApproval = true,
                    sourceKey = seed.key,
                    // Every gap makes a gap-derived objective; the flag is set here, where the
                    // gap is known, instead of being carried through the seed.
                    gapDerived = true,
                ),
            )
            if (rowId == -1L) continue
            queued++
            ledger.recordDecision(
                objectiveId = rowId,
                message = "Queued a self-development task from an observed gap.",
                detail = gap.detail,
            )
        }
        if (queued > 0) {
            markAwaitingApproval()
            val mission = missionDao.mission() ?: defaultMission()
            missionDao.saveMission(
                mission.copy(
                    nextObjective = "Awaiting owner approval: ${gaps.first().title}",
                    updatedAt = System.currentTimeMillis(),
                ),
            )
        }
        return queued
    }

    /**
     * Queues one owner-authored objective, such as an income idea the evaluator rated
     * WORTH_TESTING. It is inserted with the existing unique `sourceKey`, so pressing the action
     * twice cannot duplicate it, and it is always approval-gated: this method stores a queue entry
     * and starting state only. It never spends, trades, purchases, sends or executes anything, and
     * an approval-required objective is excluded from [ObjectiveSelectionPolicy]'s runnable set, so
     * the scheduler cannot pick it up on its own.
     *
     * @return true when a new row was inserted, false when the objective already existed.
     */
    suspend fun queueOwnerObjective(seed: MasterMissionPolicy.Seed): Boolean {
        ensureMissionExists()
        val rowId = missionDao.insertObjective(
            AutonomousObjectiveEntity(
                title = seed.title,
                category = seed.category.name,
                priority = seed.priority.name,
                // Forced, not taken from the caller: an owner-authored objective is never auto-run.
                requiresOwnerApproval = true,
                sourceKey = seed.key,
                gapDerived = false,
            ),
        )
        if (rowId == -1L) return false
        markAwaitingApproval()
        val mission = missionDao.mission() ?: defaultMission()
        missionDao.saveMission(
            mission.copy(
                nextObjective = "Awaiting owner approval: ${seed.title}",
                updatedAt = System.currentTimeMillis(),
            ),
        )
        return true
    }

    suspend fun setSelfDevelopmentRepository(repository: String) {
        settings.setSelfDevelopmentRepository(repository)
    }

    suspend fun markActiveObjectiveReviewed() {
        val active = missionDao.activeObjective() ?: return
        // Self-development work is finished only by its verified pipeline, never by a review tap:
        // reviewing is not build or test evidence.
        if (active.category == ObjectiveCategory.SELF_DEVELOPMENT.name) {
            runSelfDevelopment(active)
            return
        }
        complete(active, "Owner reviewed this objective; next safe objective generated.")
        runCycle()
    }

    /**
     * Runs or resumes the approved objective from its durable checkpoints. The runner owns the
     * ordered steps and stores each real result, so repeating this call after a restart continues
     * where the killed run stopped, and the objective is completed only from verified evidence.
     */
    private suspend fun runSelfDevelopment(objective: AutonomousObjectiveEntity) {
        if (objective.status != ObjectiveStatus.ACTIVE.name) return
        if (objective.category != ObjectiveCategory.SELF_DEVELOPMENT.name) return
        val plan = SelfDevelopmentPolicy.plan(objective.id, objective.title)
        val target = settings.settings.first().selfDevelopmentRepository
        when (val outcome = selfDevelopmentRunner.run(objective.id, plan, target, ownerApproved = true)) {
            is SelfDevelopmentRunner.Outcome.Blocked -> {
                val completedAt = System.currentTimeMillis()
                // A run that never started (missing branch, workflow or token scope) is not a
                // verdict on the code, so the objective returns to the approval queue instead of
                // becoming terminal: the owner fixes the input and approves it again.
                if (outcome.retryable) {
                    missionDao.updateObjectiveStatus(
                        objective.id,
                        ObjectiveStatus.AWAITING_APPROVAL.name,
                        "Not started: ${outcome.reason}",
                        completedAt,
                    )
                    missionDao.mission()?.let { mission ->
                        missionDao.saveMission(
                            mission.copy(
                                activeObjectiveId = null,
                                currentActivity = "Not started: ${outcome.reason}",
                                updatedAt = completedAt,
                            ),
                        )
                    }
                    ledger.recordDecision(
                        objectiveId = objective.id,
                        message = "Self-development run did not start; the objective is back in the approval queue.",
                        detail = outcome.reason,
                    )
                    return
                }
                queueGapsFromBlockedRun(objective, plan, target, outcome)
                missionDao.updateObjectiveStatus(
                    objective.id,
                    ObjectiveStatus.BLOCKED.name,
                    "Blocked: ${outcome.reason}",
                    completedAt,
                )
                missionDao.mission()?.let { mission ->
                    missionDao.saveMission(
                        mission.copy(
                            activeObjectiveId = null,
                            currentActivity = "Blocked: ${outcome.reason}",
                            updatedAt = completedAt,
                        ),
                    )
                }
            }
            // Another attempt (a WorkManager cycle, the owner's action, or a retry) already owns
            // this run. The objective stays ACTIVE because that attempt is still working on it;
            // rewriting its state here is what would strand or duplicate the work.
            is SelfDevelopmentRunner.Outcome.InProgress -> Unit
            is SelfDevelopmentRunner.Outcome.Verified -> {
                complete(objective, outcome.evidence)
                runCycle()
            }
        }
    }

    /**
     * Turns what a blocked run actually observed into approval-gated development tasks: the
     * failing build/test/no-test/candidate evidence from the stage that ran, plus anything the
     * read-only inspection pass found. With no observed signal and nothing found by inspection,
     * no task is created — gap detection never invents work from an opinion.
     *
     * This runs only after a real attempt and only through [queueDevelopmentGaps], so every row
     * keeps its stable source key and owner-approval gate.
     */
    private suspend fun queueGapsFromBlockedRun(
        objective: AutonomousObjectiveEntity,
        plan: SelfDevelopmentPolicy.Plan,
        target: String,
        outcome: SelfDevelopmentRunner.Outcome.Blocked,
    ): Int {
        val signals = mutableListOf<DevelopmentGapPolicy.Signal>()
        outcome.gap?.let { signals += DevelopmentGapPolicy.Signal(it, outcome.reason) }
        val inspection = inspectForRetry(objective, plan, target)
        signals += inspection.signals
        val baseCommit = inspection.baseCommit
        val candidateCommit = inspection.candidateCommit
        val pinned = ledger.run(objective.id)?.candidateSha?.trim().orEmpty()
        if (!inspection.reused && inspection.complete && baseCommit != null &&
            // A pinned run records both refs: its candidate resolution is part of what the pass
            // observed. A run that stopped before pinning records its four file reads alone,
            // because that is all its retry may reuse and its branch is resolved live.
            (candidateCommit != null || pinned.isEmpty())
        ) {
            // The evidence is stored before the proposals so the next retry can use it. It
            // describes only what this pass read; it never completes or verifies the run.
            ledger.recordInspection(objective.id, baseCommit, candidateCommit)
        }
        ledger.recordDecision(
            objectiveId = objective.id,
            message = if (inspection.reused) {
                "Reused the recorded read-only inspection for this blocked objective."
            } else {
                "Read-only inspection pass finished for the blocked objective."
            },
            detail = inspection.summary,
        )
        if (signals.isEmpty()) return 0

        // The plan is kept with the observation: a title alone tells the owner nothing about
        // what to change or how it would be checked. Recording each proposal is a durable
        // decision, not a write, a build or a test. A retry of the same blocked objective
        // replays the recorded plan instead of appending a second identical copy of it.
        val queueable = mutableListOf<DevelopmentGapPolicy.Signal>()
        for (signal in signals) {
            DevelopmentGapPolicy.identify(listOf(signal)).firstOrNull()
                ?.let(DevelopmentProposalPolicy::propose)
                ?.let { proposal -> ledger.recordProposalOnce(objective.id, proposal) }
            // The provenance is the one stored on the objective, not its source key.
            if (DevelopmentProposalPolicy.queuesFollowUp(objective.gapDerived, signal.kind)) {
                queueable += signal
            }
        }
        if (queueable.isEmpty()) {
            // This objective came from a gap, so its branch only exists once the proposed change
            // is implemented. Re-observing its own missing branch would queue the same work
            // under a new id forever, so the proposal above is the whole next action.
            ledger.recordDecision(
                objectiveId = objective.id,
                message = "No new objective was queued: this objective came from a gap, and its " +
                    "candidate branch only exists once the proposed change is implemented.",
                detail = "The recorded proposal is the next action. Approving this objective " +
                    "again would repeat the same missing-branch preflight and change nothing.",
            )
            return 0
        }

        val queued = queueDevelopmentGaps(queueable)
        ledger.recordDecision(
            objectiveId = objective.id,
            message = if (queued > 0) {
                "Queued $queued development task(s) from observed gaps; each needs owner approval."
            } else {
                "Observed gaps matched existing tasks; nothing new was queued."
            },
            detail = queueable.joinToString("\n") { "${it.kind}: ${it.detail}" },
        )
        return queued
    }

    /**
     * The read-only inspection for a blocked run: either a fresh pass, or the evidence an earlier
     * pass recorded when that evidence still describes the same workspace.
     *
     * Reuse never rests on "the same objective" or "the same commit": the recorded pass must
     * have completed every read, the default branch head it read must still be the current one,
     * and the evidence must be young enough. A pinned run then reuses its candidate resolution
     * too, but only while it is still pinned to the recorded commit. A run that stopped before
     * pinning reuses only its four file reads and resolves the candidate branch live, because
     * creating that branch changes nothing on the default branch but is exactly what differs
     * between two attempts. Anything else — no record, a changed pinned commit, a moved base
     * branch, missing or stale evidence — runs the inspection again for the stated reason, which
     * is kept in the audit log.
     */
    private suspend fun inspectForRetry(
        objective: AutonomousObjectiveEntity,
        plan: SelfDevelopmentPolicy.Plan,
        target: String,
    ): DevelopmentGapInspection.Report =
        when (val decision = InspectionEvidencePolicy.decide(ledger.run(objective.id))) {
            is InspectionEvidencePolicy.Decision.Inspect ->
                gapInspection.inspect(target, plan.branch, decision.reason)
            is InspectionEvidencePolicy.Decision.CheckBase -> {
                val base = gapInspection.baseHead(target)
                if (InspectionEvidencePolicy.matchesBase(decision.evidence, base)) {
                    gapInspection.reusedReport(decision.evidence, decision.reason)
                } else {
                    gapInspection.inspect(
                        target,
                        plan.branch,
                        decision.reason + "; the base branch head is now " +
                            "${base?.take(12) ?: "unreadable"} instead of " +
                            decision.evidence.baseCommit.take(12),
                    )
                }
            }
            is InspectionEvidencePolicy.Decision.CheckBaseReadsOnly -> {
                val base = gapInspection.baseHead(target)
                if (InspectionEvidencePolicy.matchesBase(decision.evidence, base)) {
                    // The four reads are unchanged, but the candidate branch is resolved live:
                    // creating it is what a retry must observe, and it never moves the base head.
                    gapInspection.inspect(
                        target,
                        plan.branch,
                        decision.reason,
                        reuseReads = decision.evidence,
                    )
                } else {
                    gapInspection.inspect(
                        target,
                        plan.branch,
                        decision.reason + "; the base branch head is now " +
                            "${base?.take(12) ?: "unreadable"} instead of " +
                            decision.evidence.baseCommit.take(12) + ", so the recorded reads " +
                            "no longer describe the files",
                    )
                }
            }
        }

    /** Approval-only work must never appear as if it were running automatically. */
    private suspend fun markAwaitingApproval() {
        val now = System.currentTimeMillis()
        missionDao.allObjectives()
            .filter { it.requiresOwnerApproval && it.status == ObjectiveStatus.QUEUED.name }
            .forEach { objective ->
                missionDao.updateObjectiveStatus(
                    objective.id,
                    ObjectiveStatus.AWAITING_APPROVAL.name,
                    "Waiting for the owner to approve this objective before it runs.",
                    now,
                )
            }
    }

    /** Adds at most one new bounded objective when no safe queued work remains. */
    private suspend fun replenishQueue() {
        if (missionDao.eligibleObjectives().isNotEmpty()) return
        val all = missionDao.allObjectives()
        val seed = MasterMissionPolicy.nextAutoObjective(
            MasterMissionPolicy.GenerationContext(
                existingSourceKeys = all.map { it.sourceKey }.toSet(),
                completedCategories = all
                    .filter { it.status == ObjectiveStatus.COMPLETED.name }
                    .map { it.category },
            ),
        ) ?: return
        missionDao.insertObjective(
            AutonomousObjectiveEntity(
                title = seed.title,
                category = seed.category.name,
                priority = seed.priority.name,
                requiresOwnerApproval = seed.requiresApproval,
                sourceKey = seed.key,
                gapDerived = false,
            ),
        )
    }

    private suspend fun nextObjectiveText(): String =
        ObjectiveSelectionPolicy.selectNext(missionDao.eligibleObjectives())?.title
            ?: missionDao.allObjectives()
                .firstOrNull { it.status == ObjectiveStatus.AWAITING_APPROVAL.name }
                ?.title
                ?.let { "Awaiting owner approval: $it" }
            ?: "The bounded objective catalog is complete; Aura waits for new owner guidance."

    private suspend fun reconcileCompletedResearch(active: AutonomousObjectiveEntity) {
        val researchGoalId = active.researchGoalId ?: return
        val report = researchDao.latestCompletedReportForGoal(researchGoalId) ?: return
        if ((report.completedAt ?: report.createdAt) < active.updatedAt) return
        complete(active, "Research report ${report.id} completed with saved source evidence.")
    }

    /** Finishes an objective with the evidence that proves it finished; a blank claim is refused. */
    private suspend fun complete(active: AutonomousObjectiveEntity, evidence: String) {
        require(evidence.isNotBlank()) {
            "An objective cannot be completed without recorded evidence."
        }
        val now = System.currentTimeMillis()
        missionDao.updateObjectiveStatus(active.id, ObjectiveStatus.COMPLETED.name, evidence, now, now)
        missionDao.insertObjective(
            AutonomousObjectiveEntity(
                parentObjectiveId = active.id,
                title = MasterMissionPolicy.followUpTitle(active.title),
                category = ObjectiveCategory.EVALUATION.name,
                priority = ObjectivePriority.NORMAL.name,
                requiresOwnerApproval = false,
                sourceKey = MasterMissionPolicy.followUpKey(active.id),
                // A follow-up evaluation comes from a completed objective, not from an
                // observed gap, so it is planned work like every other derived objective.
                gapDerived = false,
            ),
        )
        ledger.recordDecision(
            objectiveId = active.id,
            message = "Objective completed with recorded evidence.",
            detail = evidence,
        )
        val mission = missionDao.mission() ?: defaultMission()
        missionDao.saveMission(
            mission.copy(
                activeObjectiveId = null,
                currentActivity = "Completed with evidence. Selecting a subsequent objective.",
                nextObjective = MasterMissionPolicy.followUpTitle(active.title),
                updatedAt = now,
            ),
        )
    }

    /**
     * One proposal per blocked objective: the newest recorded one, which describes the state
     * the run stopped in. Rows arrive newest first, and a proposal that is not a decision, or
     * whose detail is blank, is not shown as a plan because there is nothing to act on.
     */
    private fun proposalsForBlocked(
        blocked: List<AutonomousObjectiveEntity>,
        proposals: List<AutonomousActivityEntity>,
    ): Map<Long, String> {
        if (blocked.isEmpty()) return emptyMap()
        val blockedIds = blocked.map { it.id }.toSet()
        val newest = LinkedHashMap<Long, String>()
        for (entry in proposals) {
            val objectiveId = entry.objectiveId ?: continue
            if (objectiveId !in blockedIds || newest.containsKey(objectiveId)) continue
            if (entry.kind != ActivityKind.DECISION.name || entry.detail.isBlank()) continue
            newest[objectiveId] = entry.detail
        }
        return newest
    }

    private suspend fun ensureMissionExists() {
        if (missionDao.mission() == null) missionDao.saveMission(defaultMission())
    }

    private fun defaultMission() = AutonomousMissionEntity(
        mission = "${MasterMissionPolicy.MISSION}: ${MasterMissionPolicy.missionDescription}",
        nextObjective = "Enable Pursue Goal to select a safe, bounded objective.",
    )
}

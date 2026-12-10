package com.aura.ai.agent

import com.aura.ai.agent.task.TaskCheckpoint
import com.aura.ai.agent.task.TaskCheckpointStore
import com.aura.ai.agent.tool.ToolRegistry
import com.aura.ai.data.local.entity.MemoryCategory
import com.aura.ai.data.local.entity.SkillEntity
import com.aura.ai.data.local.entity.TaskOutcome
import com.aura.ai.data.local.entity.TaskRunStatus
import com.aura.ai.data.remote.ProviderChatRouter
import com.aura.ai.data.repository.MemoryRepository
import com.aura.ai.data.repository.ResearchKnowledgeRepository
import com.aura.ai.data.repository.SkillRepository
import com.aura.ai.data.settings.SettingsRepository
import com.aura.ai.voice.EmergencyStopController
import com.aura.ai.voice.EmergencyStopPhrase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The T1000 reasoning engine. Every request flows through the full loop:
 *
 *   UNDERSTAND -> PLAN -> EXECUTE -> VERIFY -> (re-plan if unverified) -> LEARN
 *
 * Nothing is assumed complete: tool outputs are observed, the verifier judges the
 * answer against explicit success criteria using only gathered evidence, and the
 * loop re-plans up to [MAX_ATTEMPTS] times before reporting honest failure.
 */
@Singleton
class AgentOrchestrator @Inject constructor(
    private val chatRouter: ProviderChatRouter,
    private val settings: SettingsRepository,
    private val memory: MemoryRepository,
    private val researchKnowledge: ResearchKnowledgeRepository,
    private val skills: SkillRepository,
    private val registry: ToolRegistry,
    private val learning: LearningEngine,
    private val json: Json,
    private val emergencyStop: EmergencyStopController,
    private val checkpoints: TaskCheckpointStore,
) {
    fun run(
        request: String,
        conversationHistory: List<Pair<String, String>> = emptyList(),
    ): Flow<AgentEvent> = runInternal(request, conversationHistory, voiceMode = false)

    fun runVoice(
        request: String,
        conversationHistory: List<Pair<String, String>> = emptyList(),
    ): Flow<AgentEvent> = runInternal(request, conversationHistory, voiceMode = true)

    /**
     * Continue a task that started before the app was closed, from the last saved step.
     *
     * A step whose index was already recorded is filtered out before anything runs, so a resumed
     * task never repeats an action the phone already completed. The answer is built from the saved
     * observations plus the results of the steps that are still owed.
     */
    fun resume(checkpoint: TaskCheckpoint, voiceMode: Boolean = false): Flow<AgentEvent> = channelFlow {
        val replyConfig = settings.settings.first()
        // The stop phrase outranks recovery: a latched stop means Aura does nothing, and the task
        // stays on disk so the owner can still resume it after clearing the stop.
        if (replyConfig.emergencyStopEngaged) {
            send(AgentEvent.Answer(EmergencyStopPhrase.STOPPED_NOTICE))
            return@channelFlow
        }
        val resumedAt = System.currentTimeMillis()
        val resumedTemperature = replyConfig.temperature / 100.0
        val understanding = Understanding(
            goal = checkpoint.objective.ifBlank { checkpoint.request },
            successCriteria = listOf("Finish the planned steps and answer the request"),
        )
        send(AgentEvent.Phase(AgentPhase.UNDERSTAND, "Continuing the interrupted task"))
        send(AgentEvent.Understood(understanding))
        send(AgentEvent.Phase(AgentPhase.PLAN, "Continuing from the last finished step"))
        send(AgentEvent.Planned(checkpoint.plan, reusedSkill = false))

        val observations = checkpoint.observations.toMutableList()
        try {
            // A step that had started may already have acted, so it is reported, never repeated.
            checkpoint.interruptedStepIndex?.let { interrupted ->
                val observation = Observation(
                    stepIndex = interrupted,
                    success = false,
                    output = "",
                    error = "The app closed while this step was running. It was not repeated, so check its result before relying on it.",
                )
                observations.add(observation)
                send(AgentEvent.StepObserved(observation))
            }
            val remaining = checkpoint.remainingSteps()
            if (remaining.isNotEmpty()) {
                send(AgentEvent.Phase(AgentPhase.EXECUTE, "Running the remaining steps"))
                for (step in remaining) {
                    send(AgentEvent.StepStarted(step))
                    checkpoints.recordStepStart(checkpoint.taskId, step.index)
                    val observation = executeStep(step, toolsEnabled = replyConfig.autonomyEnabled)
                    observations.add(observation)
                    checkpoints.recordStep(checkpoint.taskId, step.index, observation)
                    send(AgentEvent.StepObserved(observation))
                }
            }
            val transcript = buildTranscript(checkpoint.plan, observations)
            send(AgentEvent.Phase(AgentPhase.EXECUTE, "Composing the answer"))
            val answer = chatRouter.complete(
                config = replyConfig,
                messages = AgentPrompts.synthesize(understanding, transcript, checkpoint.request, replyConfig.directResponseMode),
                temperature = resumedTemperature,
                timeoutSeconds = replyConfig.requestTimeoutSeconds,
                voiceMode = voiceMode,
                onToken = { token -> send(AgentEvent.Token(token)) },
                onDiscardPartial = { send(AgentEvent.ResetPartialAnswer) },
            ).text

            val usedTools = checkpoint.plan.steps.any { it.tool != null }
            val verdict = if (usedTools) {
                send(AgentEvent.Phase(AgentPhase.VERIFY, "Checking the work against success criteria"))
                parseVerdict(
                    chatRouter.complete(
                        config = replyConfig,
                        messages = AgentPrompts.verify(understanding, answer, transcript, replyConfig.directResponseMode),
                        temperature = resumedTemperature,
                        timeoutSeconds = replyConfig.requestTimeoutSeconds,
                    ).text,
                ).also { send(AgentEvent.Verified(it)) }
            } else {
                null
            }
            val verified = verdict?.verified ?: true
            send(AgentEvent.Answer(answer))
            checkpoints.finish(
                taskId = checkpoint.taskId,
                status = if (verified) TaskRunStatus.COMPLETED else TaskRunStatus.FAILED,
                outcome = if (verified) TaskOutcome.SUCCESS else TaskOutcome.FAILED,
                transcript = transcript,
                observations = observations,
                completedStepIndexes = observations.map { it.stepIndex },
            )
            learning.recordRun(
                request = checkpoint.request,
                plan = checkpoint.plan,
                transcript = transcript,
                outcome = if (verified) TaskOutcome.SUCCESS else TaskOutcome.FAILED,
                startedAt = resumedAt,
                skillId = checkpoint.plan.fromSkillId,
                taskId = checkpoint.taskId,
            )
            if (!verified) {
                send(
                    AgentEvent.Failed(
                        "I couldn't fully verify the resumed task. Unmet: " +
                            verdict?.unmetCriteria?.joinToString("; ").orEmpty(),
                    ),
                )
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            withContext(NonCancellable) {
                runCatching { checkpoints.retire(checkpoint.taskId, TaskRunStatus.CANCELLED) }
            }
            throw cancelled
        } catch (e: Exception) {
            // A provider or tool error is a failure, not an owner cancellation. Marking it FAILED
            // keeps it out of the resume offer, which is right: the same call would fail again.
            withContext(NonCancellable) {
                runCatching {
                    checkpoints.finish(
                        taskId = checkpoint.taskId,
                        status = TaskRunStatus.FAILED,
                        outcome = TaskOutcome.FAILED,
                        transcript = e.message.orEmpty(),
                        observations = observations,
                        completedStepIndexes = observations.map { it.stepIndex },
                    )
                }
            }
            send(AgentEvent.Failed(e.message ?: "Agent error"))
        }
    }

    private fun runInternal(
        request: String,
        conversationHistory: List<Pair<String, String>>,
        voiceMode: Boolean,
    ): Flow<AgentEvent> = channelFlow {
        val cfg = settings.settings.first()
        // The owner's stop phrase is a latch, not a request: it is checked before
        // memory teaching, tool routing and any model call, so no reasoning step can
        // talk Aura out of it, and while it is set Aura answers with nothing else.
        if (EmergencyStopPhrase.matches(request)) {
            // One halt for both entry points: the same controller the voice path uses,
            // so a typed stop also silences speech and turns hands-free off. Writing
            // only the latch left wakeWordEnabled=true, which made every resume check
            // start a listener that refused and stopped itself again.
            runCatching { emergencyStop.engage() }
            send(AgentEvent.Answer(EmergencyStopPhrase.CONFIRMATION))
            return@channelFlow
        }
        if (cfg.emergencyStopEngaged) {
            send(AgentEvent.Answer(EmergencyStopPhrase.STOPPED_NOTICE))
            return@channelFlow
        }
        var spokenActionAcknowledged = false
        suspend fun acknowledgeBeforeAction(): Boolean {
            if (!voiceMode || spokenActionAcknowledged) return true
            val confirmation = CompletableDeferred<Boolean>()
            send(AgentEvent.Acknowledgement("I'll be back", confirmation))
            val completed = withTimeoutOrNull(20_000L) { confirmation.await() } == true
            if (!completed) {
                send(AgentEvent.Failed("Aura couldn't finish speaking the acknowledgement, so the action was not started."))
                return false
            }
            spokenActionAcknowledged = true
            return true
        }
        if (MemoryTeachingCommand.isSensitiveTeachingRequest(request)) {
            send(AgentEvent.Answer("I can't save passwords, API keys, or access tokens as memory. Add service keys in Aura Settings instead."))
            return@channelFlow
        }
        MemoryTeachingCommand.extract(request)?.let { fact ->
            if (!acknowledgeBeforeAction()) return@channelFlow
            send(AgentEvent.Phase(AgentPhase.LEARN, "Saving what you taught me"))
            try {
                memory.remember(fact, MemoryCategory.FACT, importance = 0.8f, source = "user")
                send(AgentEvent.Answer("Saved on this phone. I'll remember: $fact"))
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                send(AgentEvent.Failed("I couldn't save that memory. Please try again."))
            }
            return@channelFlow
        }
        // A stated correction replaces the saved statement it corrects. It is handled before any
        // model call so the reply is immediate, and the old memory stays on disk as SUPERSEDED.
        MemoryCorrectionCommand.extract(request)?.let { corrected ->
            if (!acknowledgeBeforeAction()) return@channelFlow
            send(AgentEvent.Phase(AgentPhase.LEARN, "Correcting saved memory"))
            try {
                val result = memory.applyCorrection(corrected)
                val answer = result.previous?.let { previous ->
                    "Corrected. I replaced \"${previous.content.take(120)}\" with: $corrected"
                } ?: "Saved the correction. I'll remember: $corrected"
                send(AgentEvent.Answer(answer))
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                send(AgentEvent.Failed("I couldn't save that correction. Please try again."))
            }
            return@channelFlow
        }
        val temperature = cfg.temperature / 100.0
        val timeout = cfg.requestTimeoutSeconds
        val startedAt = System.currentTimeMillis()
        // Set when this request starts a multi-step plan, so progress can be saved after every
        // step and an interrupted run can be offered for resume after a restart.
        var activeTaskId: Long? = null
        // Kept outside the try block so the error path can still save what the run reached.
        var transcript = ""
        var observationsForFinish: List<Observation> = emptyList()

        suspend fun complete(
            messages: List<Pair<String, String>>,
            streamTokens: Boolean,
            numCtx: Int = 8192,
            maxOutputTokens: Int? = null,
        ): String {
            return chatRouter.complete(
                config = cfg,
                messages = messages,
                temperature = temperature,
                timeoutSeconds = timeout,
                voiceMode = voiceMode,
                numCtx = numCtx,
                maxOutputTokens = maxOutputTokens,
                onToken = { token -> if (streamTokens) send(AgentEvent.Token(token)) },
                onDiscardPartial = { if (streamTokens) send(AgentEvent.ResetPartialAnswer) },
                // A provider switch is diagnostics, not part of the answer. It goes out as its
                // own event so the chat can show one quiet line instead of an EXEC card over the
                // conversation.
                onFallback = { failedRoute, nextRoute, reason ->
                    send(
                        AgentEvent.ProviderFallback(
                            failedProvider = failedRoute.displayName,
                            nextProvider = nextRoute.displayName,
                            reason = reason,
                            hosted = nextRoute.isHosted,
                        ),
                    )
                },
            ).text
        }

        try {
            ClockCommandRouter.answer(request)?.let { answer ->
                send(AgentEvent.Phase(AgentPhase.EXECUTE, "Reading the phone's local clock"))
                send(AgentEvent.Answer(answer))
                return@channelFlow
            }

            SimpleArithmeticCommandRouter.answer(request)?.let { answer ->
                send(AgentEvent.Phase(AgentPhase.EXECUTE, "Calculating locally"))
                send(AgentEvent.Answer(answer))
                return@channelFlow
            }

            InternalScreenCommandRouter.route(request)?.let { screen ->
                if (!acknowledgeBeforeAction()) return@channelFlow
                send(AgentEvent.Phase(AgentPhase.EXECUTE, "Opening ${screen.label}"))
                send(AgentEvent.NavigateToScreen(screen))
                send(AgentEvent.Answer("Opening ${screen.label}."))
                return@channelFlow
            }

            if (cfg.autonomyEnabled) {
                val directPlan = routeClearFeatureCommand(request, Plan(emptyList()))
                if (directPlan.steps.isNotEmpty()) {
                    send(AgentEvent.Phase(AgentPhase.UNDERSTAND, "Matching your command to an app feature"))
                    val understanding = Understanding(
                        goal = request.trim().take(200),
                        successCriteria = directPlan.steps.mapNotNull { it.verify }.ifEmpty { listOf("Run the requested app feature") },
                    )
                    send(AgentEvent.Understood(understanding))
                    val plan = directPlan.copy(fromSkillId = null)
                    send(AgentEvent.Phase(AgentPhase.PLAN, "Selecting the requested feature"))
                    send(AgentEvent.Planned(plan, reusedSkill = false))

                    if (planNeedsSpokenActionAcknowledgement(plan) && !acknowledgeBeforeAction()) return@channelFlow

                    send(AgentEvent.Phase(AgentPhase.EXECUTE, "Running the requested feature"))
                    val observations = mutableListOf<Observation>()
                    var earlierStepFailed = false
                    for (step in plan.steps.sortedBy { it.index }) {
                        send(AgentEvent.StepStarted(step))
                        val observation = if (earlierStepFailed) {
                            Observation(step.index, false, "", "Skipped because an earlier step failed.")
                        } else {
                            executeStep(step, toolsEnabled = true)
                        }
                        observations += observation
                        earlierStepFailed = earlierStepFailed || !observation.success
                        send(AgentEvent.StepObserved(observation))
                    }
                    val transcript = buildTranscript(plan, observations)
                    val succeeded = observations.isNotEmpty() && observations.all { it.success }
                    val verdict = Verdict(
                        verified = succeeded,
                        reasoning = if (succeeded) "The selected T1000 feature returned success." else "The selected T1000 feature returned an error.",
                        unmetCriteria = if (succeeded) emptyList() else listOf("The requested feature action did not complete successfully"),
                    )
                    send(AgentEvent.Phase(AgentPhase.VERIFY, "Checking the feature result"))
                    send(AgentEvent.Verified(verdict))

                    val answer = plan.steps.sortedBy { it.index }.mapNotNull { step ->
                        val observation = observations.firstOrNull { it.stepIndex == step.index } ?: return@mapNotNull null
                        when {
                            observation.success -> observation.output
                                .takeIf(String::isNotBlank)
                                ?.removePrefix("(reasoning) ")
                                ?: step.description
                            else -> "I couldn't complete '${step.description}': ${observation.error ?: "the feature returned no result."}"
                        }
                    }.joinToString("\n")

                    // The tool result has already been checked above. Publish it
                    // before doing best-effort learning/history writes so voice
                    // replies do not wait on database cleanup or skill storage.
                    send(AgentEvent.Answer(answer.ifBlank { "The requested feature finished without a response." }))
                    if (!succeeded) {
                        val failure = observations.firstOrNull { !it.success }
                        send(AgentEvent.Failed(failure?.error ?: "The requested feature action did not complete successfully."))
                    }

                    send(AgentEvent.Phase(AgentPhase.LEARN, "Recording the feature outcome"))
                    try {
                        // Learning/history is best-effort after the result was already sent.
                        // Do not leave the user's action flow open if storage stalls.
                        withTimeoutOrNull(2_000L) {
                            learning.recordRun(
                                request = request,
                                plan = plan,
                                transcript = transcript,
                                outcome = if (succeeded) TaskOutcome.SUCCESS else TaskOutcome.FAILED,
                                startedAt = startedAt,
                                skillId = null,
                            )
                        }
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        // Run history is useful, but a storage failure must not hide the feature result.
                    }
                    return@channelFlow
                }
            }

            if (isOrdinaryConversation(request)) {
                send(AgentEvent.Phase(AgentPhase.EXECUTE, "Answering directly"))
                val replyPrompt = if (voiceMode) {
                    val savedMemories = memory.recallRelevant(request, AgentPrompts.MAX_VOICE_MEMORIES)
                    AgentPrompts.voiceQuickReply(
                        request = request,
                        conversationHistory = conversationHistory.takeLast(4),
                        directResponseMode = cfg.directResponseMode,
                        memories = savedMemories,
                    )
                } else {
                    AgentPrompts.quickReply(
                        request,
                        conversationHistory,
                        cfg.directResponseMode,
                        memories = memory.recallRelevant(request, 8),
                        researchNotes = researchKnowledge.contextFor(request),
                    )
                }
                val answer = complete(
                    replyPrompt,
                    streamTokens = true,
                    numCtx = if (voiceMode) 2048 else 4096,
                    maxOutputTokens = if (voiceMode) 80 else 128,
                )
                send(AgentEvent.Answer(answer))
                return@channelFlow
            }

            // ---- PHASE 1: UNDERSTAND ---------------------------------------
            send(AgentEvent.Phase(AgentPhase.UNDERSTAND, "Interpreting your request"))
            val memories = memory.recallRelevant(request)
            val researchNotes = researchKnowledge.contextFor(request)
            val understanding = parseUnderstanding(
                complete(
                    AgentPrompts.understand(request, memories, conversationHistory, cfg.directResponseMode, researchNotes),
                    streamTokens = false,
                ),
            )
            send(AgentEvent.Understood(understanding))
            understanding.clarificationNeeded?.takeIf { it.isNotBlank() }?.let {
                send(AgentEvent.Answer(it))
                learning.recordRun(request, Plan(emptyList()), it, TaskOutcome.PARTIAL, startedAt, null)
                return@channelFlow
            }

            // ---- Look for a reusable skill ---------------------------------
            val priorSkill: SkillEntity? = skills.findRelevant(understanding.goal).firstOrNull()

            var attempt = 0
            var verdict: Verdict? = null
            var answer = ""
            var plan = Plan(emptyList())

            while (attempt < MAX_ATTEMPTS) {
                attempt++

                // ---- PHASE 2: PLAN -----------------------------------------
                send(AgentEvent.Phase(AgentPhase.PLAN, if (attempt == 1) "Devising a plan" else "Revising the plan"))
                plan = parsePlan(
                    complete(
                        AgentPrompts.plan(understanding, registry, priorSkill, toolsEnabled = cfg.autonomyEnabled, directResponseMode = cfg.directResponseMode),
                        streamTokens = false,
                    ),
                )
                plan = plan.copy(fromSkillId = priorSkill?.id)
                send(AgentEvent.Planned(plan, reusedSkill = priorSkill != null && attempt == 1))

                if (planNeedsSpokenActionAcknowledgement(plan) && !acknowledgeBeforeAction()) return@channelFlow

                // Save the task before its first step runs, so a process kill is detectable. A
                // re-plan replaces the saved plan but keeps the steps already completed.
                val existingTaskId = activeTaskId
                if (existingTaskId == null) {
                    if (plan.steps.isNotEmpty()) {
                        activeTaskId = checkpoints.start(
                            request = request,
                            objective = understanding.goal,
                            plan = plan,
                            startedAt = startedAt,
                        )
                    }
                } else {
                    checkpoints.replacePlan(existingTaskId, plan)
                }

                // ---- PHASE 3: EXECUTE --------------------------------------
                send(AgentEvent.Phase(AgentPhase.EXECUTE, "Carrying out the plan"))
                val observations = mutableListOf<Observation>()
                for (step in plan.steps.sortedBy { it.index }) {
                    send(AgentEvent.StepStarted(step))
                    // Saved before the action runs: if the app dies inside the tool, resume knows
                    // this step may have acted and must not repeat it.
                    activeTaskId?.let { id -> checkpoints.recordStepStart(id, step.index) }
                    val obs = executeStep(step, toolsEnabled = cfg.autonomyEnabled)
                    observations.add(obs)
                    activeTaskId?.let { id -> checkpoints.recordStep(id, step.index, obs) }
                    send(AgentEvent.StepObserved(obs))
                }
                transcript = buildTranscript(plan, observations)
                observationsForFinish = observations

                // Synthesize the user-facing answer from real observations.
                send(AgentEvent.Phase(AgentPhase.EXECUTE, "Composing the answer"))
                answer = complete(AgentPrompts.synthesize(understanding, transcript, request, cfg.directResponseMode), streamTokens = true)

                // Ordinary conversation needs a useful answer, not extra verifier and
                // skill-distillation model calls. Keep verification for plans that used tools.
                if (plan.steps.none { it.tool != null }) {
                    send(AgentEvent.Answer(answer))
                    activeTaskId?.let { id ->
                        checkpoints.finish(
                            taskId = id,
                            status = TaskRunStatus.COMPLETED,
                            outcome = TaskOutcome.SUCCESS,
                            transcript = transcript,
                            observations = observations,
                            completedStepIndexes = observations.map { it.stepIndex },
                        )
                    }
                    return@channelFlow
                }

                // ---- PHASE 4: VERIFY ---------------------------------------
                send(AgentEvent.Phase(AgentPhase.VERIFY, "Checking the work against success criteria"))
                verdict = parseVerdict(
                    complete(AgentPrompts.verify(understanding, answer, transcript, cfg.directResponseMode), streamTokens = false),
                )
                send(AgentEvent.Verified(verdict))

                if (verdict.verified) break

                if (attempt < MAX_ATTEMPTS) {
                    send(AgentEvent.Replan("Unmet: ${verdict.unmetCriteria.joinToString("; ")}", attempt))
                }
            }

            val success = verdict?.verified == true
            send(AgentEvent.Answer(answer))
            activeTaskId?.let { id ->
                checkpoints.finish(
                    taskId = id,
                    status = if (success) TaskRunStatus.COMPLETED else TaskRunStatus.FAILED,
                    outcome = if (success) TaskOutcome.SUCCESS else TaskOutcome.FAILED,
                    transcript = transcript,
                    observations = observationsForFinish,
                    completedStepIndexes = observationsForFinish.map { it.stepIndex },
                )
            }

            // ---- PHASE 5: LEARN --------------------------------------------
            send(AgentEvent.Phase(AgentPhase.LEARN, "Updating memory and skills"))
            if (priorSkill != null) {
                learning.updateSkillStats(priorSkill.id, success)
            }
            if (success) {
                if (priorSkill == null) {
                    val distilled = runCatching {
                        parseDistilled(
                            complete(AgentPrompts.distillSkill(understanding, plan, transcript, cfg.directResponseMode), streamTokens = false),
                        )
                    }.getOrNull()
                    if (distilled != null) {
                        val id = learning.learnSkill(distilled.first, distilled.second, distilled.third)
                        send(AgentEvent.Learned("Learned new skill \"${distilled.first}\" (#$id)"))
                    }
                }
                // Persist salient facts from this run for future recall.
                memory.remember(
                    content = "Completed: ${understanding.goal}",
                    category = MemoryCategory.TASK,
                    importance = 0.4f,
                    source = "task",
                )
            } else {
                priorSkill?.let {
                    if (plan.steps.isNotEmpty()) {
                        learning.evolveSkill(it, runCatching { json.encodeToString(Plan.serializer(), plan) }.getOrDefault("{}"))
                        send(AgentEvent.Learned("Saved an unverified revision draft for skill \"${it.name}\". Review it in More > Skills before approving it."))
                    } else {
                        send(AgentEvent.Learned("No revision draft was saved for skill \"${it.name}\" because no attempt steps were recorded."))
                    }
                }
            }

            learning.recordRun(
                request = request,
                plan = plan,
                transcript = transcript,
                outcome = if (success) TaskOutcome.SUCCESS else TaskOutcome.FAILED,
                startedAt = startedAt,
                skillId = priorSkill?.id,
                taskId = activeTaskId,
            )

            if (!success) {
                send(
                    AgentEvent.Failed(
                        "I couldn't fully verify this after $MAX_ATTEMPTS attempts. " +
                            "Unmet: ${verdict?.unmetCriteria?.joinToString("; ").orEmpty()}",
                    ),
                )
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            // The owner stopped the response. The task is not offered for resume: it was ended on
            // purpose, and re-running it later would be a surprise action, not a recovery.
            activeTaskId?.let { id ->
                withContext(NonCancellable) { runCatching { checkpoints.retire(id, TaskRunStatus.CANCELLED) } }
            }
            throw cancelled
        } catch (e: Exception) {
            // A provider or tool error is a failure, not an owner cancellation. Marking it FAILED
            // keeps it out of the resume offer, which is right: the same call would fail again.
            activeTaskId?.let { id ->
                withContext(NonCancellable) {
                    runCatching {
                        checkpoints.finish(
                            taskId = id,
                            status = TaskRunStatus.FAILED,
                            outcome = TaskOutcome.FAILED,
                            transcript = transcript.ifBlank { e.message.orEmpty() },
                            observations = observationsForFinish,
                            completedStepIndexes = observationsForFinish.map { it.stepIndex },
                        )
                    }
                }
            }
            send(AgentEvent.Failed(e.message ?: "Agent error"))
        }
    }

    private suspend fun executeStep(step: PlanStep, toolsEnabled: Boolean): Observation {
        val toolName = step.tool ?: return Observation(step.index, true, "(reasoning) ${step.description}")
        if (!toolsEnabled) {
            return Observation(step.index, false, "", "Autonomous mode is off, so I did not run the tool.")
        }
        val tool = registry.get(toolName)
            ?: return Observation(step.index, false, "", "Unknown tool: $toolName")
        return try {
            val result = tool.execute(step.args)
            Observation(step.index, result.success, result.output, result.error)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            Observation(step.index, false, "", e.message ?: "tool crashed")
        }
    }

    private fun buildTranscript(plan: Plan, observations: List<Observation>): String =
        plan.steps.sortedBy { it.index }.joinToString("\n") { step ->
            val obs = observations.firstOrNull { it.stepIndex == step.index }
            val status = when {
                obs == null -> "SKIPPED"
                obs.success -> "OK"
                else -> "FAILED"
            }
            val detail = obs?.error ?: obs?.output.orEmpty()
            "Step ${step.index} [$status] ${step.description}\n   -> ${detail.take(600)}"
        }

    /** Prefer a known app feature over a generic model response for unmistakable commands. */
    private suspend fun routeClearFeatureCommand(request: String, proposed: Plan): Plan {
        val text = request.trim()
        HandsFreeCommandRouter.route(text)?.let { handsFreeStep ->
            return Plan(listOf(handsFreeStep), proposed.fromSkillId)
        }
        PhoneHardwareCommandRouter.route(text)?.let { hardwareStep ->
            return Plan(listOf(hardwareStep), proposed.fromSkillId)
        }
        DeviceStatusCommandRouter.route(text)?.let { deviceStatusStep ->
            return Plan(listOf(deviceStatusStep), proposed.fromSkillId)
        }
        ReminderCommandRouter.route(text)?.let { reminderStep ->
            return Plan(listOf(reminderStep), proposed.fromSkillId)
        }
        MusicLibraryCommandRouter.route(text)?.let { musicStep ->
            return Plan(listOf(musicStep), proposed.fromSkillId)
        }
        AndroidSecurityCommandRouter.route(text)?.let { securityStep ->
            return Plan(listOf(securityStep), proposed.fromSkillId)
        }
        GitHubCompareCommandRouter.route(text)?.let { compareStep ->
            return Plan(listOf(compareStep), proposed.fromSkillId)
        }
        GitHubWorkflowCommandRouter.route(text)?.let { workflowStep ->
            return Plan(listOf(workflowStep), proposed.fromSkillId)
        }
        GitHubMergeCommandRouter.route(text)?.let { mergeStep ->
            return Plan(listOf(mergeStep), proposed.fromSkillId)
        }
        GmailSendCommandRouter.route(text)?.let { emailStep ->
            return Plan(listOf(emailStep), proposed.fromSkillId)
        }
        WhatsAppCommandRouter.route(text)?.let { whatsappStep ->
            return Plan(listOf(whatsappStep), proposed.fromSkillId)
        }
        VirtualDjCommandRouter.route(text)?.let { virtualDjStep ->
            return Plan(listOf(virtualDjStep), proposed.fromSkillId)
        }
        CommunicationCommandRouter.route(text)?.let { communicationSteps ->
            return Plan(communicationSteps, proposed.fromSkillId)
        }
        DemoTradingBalanceCommandRouter.route(text)?.let { tradingStep ->
            return Plan(listOf(tradingStep), proposed.fromSkillId)
        }
        DemoTradeCommandRouter.route(text)?.let { tradeStep ->
            return Plan(listOf(tradeStep), proposed.fromSkillId)
        }
        val asksToAddBuiltApp = Regex("\\b(add|publish|upload|push)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) &&
            Regex("\\b(github|lovable|repository|repo|business app)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text)
        val repoMatch = Regex("(?:https?://)?github\\.com/([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)|\\b(?:repo|repository)\\s*[:=]?\\s*([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)", RegexOption.IGNORE_CASE).find(text)
        val explicitlyBuildsApp = Regex("^(please\\s+)?(build|create|make|generate)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) &&
            Regex("\\b(app|application|website|web\\s+app|tracker|tool)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text)
        val savedRepo = settings.settings.first().githubBusinessRepository.split('/', limit = 2)
        val explicitOwner = repoMatch?.let { match -> match.groupValues[1].ifBlank { match.groupValues[3] } }
        val explicitRepository = repoMatch?.let { match -> match.groupValues[2].ifBlank { match.groupValues[4] } }
        val owner = explicitOwner?.takeIf(String::isNotBlank) ?: savedRepo.getOrNull(0)?.takeIf(String::isNotBlank)
        val repo = explicitRepository?.takeIf(String::isNotBlank) ?: savedRepo.getOrNull(1)?.takeIf(String::isNotBlank)
        if (explicitlyBuildsApp && asksToAddBuiltApp && (owner == null || repo == null)) {
            return Plan(
                steps = listOf(PlanStep(0, "Ask the user to save the Lovable-synced GitHub repository as owner/repository in Settings before building and publishing the app", verify = "The user can configure the repository in Settings")),
                fromSkillId = proposed.fromSkillId,
            )
        }
        if (explicitlyBuildsApp && asksToAddBuiltApp && owner != null && repo != null) {
            val appRequest = text.replace(
                Regex("\\s+(?:and\\s+)?(?:then\\s+)?(?:add|publish|upload|push)\\s+(?:it|the app|this app)?\\s*(?:to|into|in)\\s+.*$", RegexOption.IGNORE_CASE),
                "",
            ).trim()
            return Plan(
                steps = listOf(
                    PlanStep(0, "Build the requested web app", "build_web_app", mapOf("request" to appRequest), "The HTML app is saved in T1000"),
                    PlanStep(1, "Open a review pull request to add the built app and update the $owner/$repo app gallery", "github_publish_built_web_app", mapOf("owner" to owner, "repo" to repo), "A GitHub review pull request adds the page under public/apps and lists it in the /apps/ gallery"),
                ),
                fromSkillId = proposed.fromSkillId,
            )
        }
        val toolStep = when {
            Regex("^(please\\s+)?(call|phone)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) -> {
                val number = Regex("(?<!\\w)\\+?\\d[\\d ()-]{5,}\\d(?!\\w)").find(text)?.value?.trim()
                if (number != null && number.count(Char::isDigit) >= 7) {
                    PlanStep(0, "Place the call the user explicitly requested", "start_phone_call", mapOf("phone_number" to number), "Android starts a call to the exact supplied number")
                } else ContactCommandRouter.callContactStep(text)
            }
            Regex("^(please\\s+)?(send|text)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) &&
                Regex("\\b(sms|text|message)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) &&
                Regex("\\b(saying|that says|with (?:this )?message)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) &&
                !Regex("(?<!\\w)\\+?\\d[\\d ()-]{5,}\\d(?!\\w)").containsMatchIn(text) -> {
                ContactCommandRouter.textContactStep(text)
            }
            Regex("^(please\\s+)?(send|text)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) &&
                Regex("\\b(sms|text|message)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) -> {
                val numberMatch = Regex("(?<!\\w)\\+?\\d[\\d ()-]{5,}\\d(?!\\w)").find(text)
                val body = numberMatch?.let { match ->
                    text.substring(match.range.last + 1).trim().trimStart(':', '-', ' ').replace(
                        Regex("^(?:saying|that says|with (?:this )?message|message is|message|text)\\s*[:=,-]?\\s*", RegexOption.IGNORE_CASE),
                        "",
                    ).trim().trim('"', '\'')
                }.orEmpty()
                if (numberMatch == null || numberMatch.value.count(Char::isDigit) < 7 || body.isBlank()) null
                else PlanStep(0, "Send the exact SMS the user requested", "send_text_message", mapOf("phone_number" to numberMatch.value.trim(), "message" to body), "Android accepts the exact SMS for submission to the carrier")
            }
            Regex("^(please\\s+)?(learn|study|teach yourself)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) -> {
                val sourceMatch = Regex("https://[^\\s<>]+", RegexOption.IGNORE_CASE).find(text)
                val source = sourceMatch?.value?.trimEnd('.', ',', ';', '!', '?', ')', ']')
                if (source == null) {
                    PlanStep(0, "Ask for a public HTTPS learning page", verify = "The user can provide a public documentation or article link")
                } else {
                    val topic = text.removeRange(sourceMatch.range).replace(
                        Regex("^(please\\s+)?(learn|study|teach yourself)(\\s+(how\\s+to|about|from))?\\s*", RegexOption.IGNORE_CASE),
                        "",
                    ).trim().ifBlank { "Practical guidance from this source" }
                    PlanStep(0, "Study the public source and save a reviewable skill draft", "learn_skill_from_webpage", mapOf("topic" to topic, "url" to source), "A sourced skill draft is saved and is inactive until the user approves it")
                }
            }
            Regex("^(please\\s+)?(navigate|take me|directions|route|get directions|find directions|start navigation)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) -> {
                val destination = text.replace(
                    Regex("^(please\\s+)?(navigate(\\s+to)?|take me(\\s+to)?|directions(\\s+to)?|route(\\s+to)?|get directions(\\s+to)?|find directions(\\s+to)?|start navigation(\\s+to)?)\\s*[:,-]?\\s*", RegexOption.IGNORE_CASE),
                    "",
                ).trim()
                if (destination.isBlank()) null else {
                    val mode = when {
                        Regex("\\b(walk|walking)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) -> "walking"
                        Regex("\\b(bike|bicycle|bicycling|cycling)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) -> "bicycling"
                        Regex("\\b(transit|bus|train|public transport)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) -> "transit"
                        else -> "driving"
                    }
                    PlanStep(0, "Open Waze driving directions to $destination", "start_gps_navigation", mapOf("destination" to destination, "mode" to mode), "Waze opens the requested destination for driving navigation")
                }
            }
            Regex("^(please\\s+)?(open|launch|start)\\s+(?:the\\s+)?(?:app\\s+)?(.+)$", RegexOption.IGNORE_CASE).containsMatchIn(text) -> {
                val appName = Regex("^(please\\s+)?(open|launch|start)\\s+(?:the\\s+)?(?:app\\s+)?(.+)$", RegexOption.IGNORE_CASE)
                    .find(text)?.groupValues?.get(3)?.trim().orEmpty()
                val internalScreens = setOf("agent", "browser", "finance", "build", "trading", "more", "settings", "skills", "memory")
                if (internalScreens.any { appName.lowercase() == it || appName.lowercase().startsWith("$it ") } || appName.isBlank()) null
                else PlanStep(0, "Open the requested Android app", "launch_installed_app", mapOf("app_name" to appName), "Android launches the uniquely matched installed app")
            }
            Regex("^(?:(?:can|could|would)\\s+you\\s+)?(?:please\\s+)?(?:search|look up|find)\\s+(?:the\\s+)?(?:web|internet|online)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) -> {
                val query = text.replace(
                    Regex("^(?:(?:can|could|would)\\s+you\\s+)?(?:please\\s+)?(?:search|look up|find)\\s+(?:the\\s+)?(?:web|internet|online)(?:\\s+(?:for|about))?\\s*[:,-]?\\s*", RegexOption.IGNORE_CASE),
                    "",
                ).trim().trimEnd('?', '.', '!', ',').ifBlank { text }
                PlanStep(0, "Search the public web for the requested information", "search_public_web", mapOf("query" to query), "A source summary or honest no-answer result is returned")
            }
            Regex("^(please\\s+)?(create|make|generate|draw|illustrate)\\s+(?:an?\\s+)?(image|picture|illustration|photo|logo|poster|artwork|drawing|graphic)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) ->
                PlanStep(0, "Create the requested image", "create_image", mapOf("prompt" to text), "The image is generated and saved in More > Creations")
            Regex("^(please\\s+)?(animate|bring to life)\\b.*\\b(image|photo|picture|artwork)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) ||
                Regex("^(please\\s+)?(create|make|generate|produce|turn|convert)\\b.*\\b(video|clip|animation)\\b.*\\b(from|using|with)\\b.*\\b(image|photo|picture|artwork)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) -> {
                val frameUrl = Regex("https://[^\\s<>]+", RegexOption.IGNORE_CASE).find(text)?.value?.trimEnd('.', ',', ';', '!', '?', ')', ']')
                if (frameUrl == null) {
                    PlanStep(0, "Ask for a public HTTPS image link for image-to-video", verify = "The user knows the image-to-video starting-frame field needs a public HTTPS image link")
                } else {
                    val duration = Regex("\\b(4|6|8)\\s*(?:s|sec|seconds)\\b", RegexOption.IGNORE_CASE).find(text)?.groupValues?.get(1) ?: "4"
                    val prompt = text.replace(frameUrl, "").trim()
                    PlanStep(0, "Animate the supplied image into a ${duration}-second video", "create_video", mapOf("prompt" to prompt, "duration_seconds" to duration, "first_frame_image_url" to frameUrl), "The video is generated and saved in More > Creations")
                }
            }
            Regex("^(please\\s+)?(create|make|generate|produce)\\s+(?:an?\\s+)?(?:short\\s+)?(video|clip|animation)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) -> {
                val duration = Regex("\\b(4|6|8)\\s*(?:s|sec|seconds)\\b", RegexOption.IGNORE_CASE).find(text)?.groupValues?.get(1) ?: "4"
                PlanStep(0, "Create a ${duration}-second video", "create_video", mapOf("prompt" to text, "duration_seconds" to duration), "The video is generated and saved in More > Creations")
            }
            !asksToAddBuiltApp && Regex("^(please\\s+)?(build|create|make|generate)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) &&
                Regex("\\b(app|application|website|web\\s+app|tracker|tool)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) ->
                PlanStep(0, "Build the requested web app", "build_web_app", mapOf("request" to text), "The generated app is saved and can be previewed in the Build tab")
            Regex("\\b(analy[sz]e|summari[sz]e|review)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) &&
                Regex("\\b(transaction|statement|spending|finance|bank\\s+csv)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) ->
                PlanStep(0, "Analyze imported finance transactions", "analyze_imported_finances", emptyMap(), "A summary is computed from locally imported statement rows")
            Regex("\\b(what('?s| is) the (current )?(price|rate)|current (price|market price)|market data|live price)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) -> {
                val symbol = Regex("\\b[A-Z0-9]{5,20}\\b", RegexOption.IGNORE_CASE).find(text)?.value?.uppercase() ?: "BTCUSDT"
                PlanStep(0, "Fetch the current public market ticker", "demo_market_price", mapOf("symbol" to symbol), "The exchange ticker returns a price and timestamp")
            }
            else -> null
        }
        return if (toolStep == null) proposed else Plan(listOf(toolStep), proposed.fromSkillId)
    }

    /** Read-only status questions stay direct; commands that perform a task get one spoken line. */
    private fun planNeedsSpokenActionAcknowledgement(plan: Plan): Boolean = plan.steps.any { step ->
        when (step.tool) {
            null,
            "device_status",
            "demo_market_price",
            "read_demo_trading_balances",
            "read_gmail_inbox",
            "read_recent_message_previews",
            "analyze_imported_finances"
            -> false
            "control_phone_hardware" -> step.args["action"] != "get_media_volume"
            else -> true
        }
    }

    /** Keep tool/action and freshness-sensitive requests on the existing planner path. */
    private fun isOrdinaryConversation(request: String): Boolean {
        val text = request.trim()
        if (text.isEmpty() || text.length > 1_000 || Regex("https?://", RegexOption.IGNORE_CASE).containsMatchIn(text)) return false

        // Reminder requests must reach the tool planner rather than the chat shortcut.
        if (Regex("\\b(remind|reminder|timer|alarm|calendar|remember|memorize|memorise|recall)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text)) return false

        val actionIntent = Regex(
            "\\b(search the web|search online|look up|find (?:on )?(?:the )?(?:web|internet|online)|navigate|take me to|directions to|get directions|start navigation|call|phone|send (?:an? )?email|send (?:(?:a|an) )?(?:sms|text|message)|text \\+?\\d|text .{1,80} (?:saying|that says)|send .{1,80} (?:a )?(?:sms|text|message)|(?:read|show|check|summari[sz]e).{0,80}(?:messages?|sms|texts?|emails?)|open (?:the )?(?:app|website|browser)|launch (?:the )?app|create (?:an? )?(?:image|picture|video|clip|app|website)|generate (?:an? )?(?:image|picture|video|clip|app|website)|build (?:an? )?(?:app|website|tracker|tool)|publish|upload|push to github|analy[sz]e (?:my )?(?:transactions|finances|statement)|trade|buy|sell|(?:check|show|read|view|list|display).{0,80}(?:demo|binance|crypto|trading).{0,80}(?:balance|balances|portfolio|account)|scan.{0,60}(?:malware|spy app|duplicates?)|find.{0,40}(?:malware|spy app|duplicates?)|(?:organize|organise|sort) (?:my )?(?:music|songs|tracks)|(?:flashlight|torch|media volume)|learn from https?|virtual\\s*dj|vdj|(?:battery|device status|phone model|android version))\\b",
            RegexOption.IGNORE_CASE,
        )
        if (actionIntent.containsMatchIn(text)) return false

        val freshnessIntent = Regex(
            "\\b(current|currently|latest|today|tonight|right now|live|real[- ]time|price|market data|news|weather|forecast|score|exchange rate|stock quote)\\b",
            RegexOption.IGNORE_CASE,
        )
        return !freshnessIntent.containsMatchIn(text)
    }

    // --- Parsers ------------------------------------------------------------

    private fun parseUnderstanding(raw: String): Understanding {
        val obj = JsonExtraction.firstJsonObject(raw)
            ?: return Understanding(goal = raw.trim().take(200), successCriteria = listOf("Address the request"))
        return runCatching { json.decodeFromString(Understanding.serializer(), obj) }
            .getOrElse { Understanding(goal = raw.trim().take(200), successCriteria = listOf("Address the request")) }
    }

    private fun parsePlan(raw: String): Plan {
        val obj = JsonExtraction.firstJsonObject(raw)
            ?: return Plan(listOf(PlanStep(0, "Respond directly", verify = "Answer addresses the goal")))
        return runCatching { json.decodeFromString(Plan.serializer(), obj) }
            .getOrElse { Plan(listOf(PlanStep(0, "Respond directly", verify = "Answer addresses the goal"))) }
    }

    private fun parseVerdict(raw: String): Verdict {
        val obj = JsonExtraction.firstJsonObject(raw)
            ?: return Verdict(verified = false, reasoning = "No structured verdict was returned.", unmetCriteria = listOf("Could not verify the response"))
        return runCatching { json.decodeFromString(Verdict.serializer(), obj) }
            .getOrElse { Verdict(verified = false, reasoning = "The verification response could not be parsed.", unmetCriteria = listOf("Could not verify the response")) }
    }

    private fun parseDistilled(raw: String): Triple<String, String, String>? {
        val obj = JsonExtraction.firstJsonObject(raw) ?: return null
        val element = runCatching { json.parseToJsonElement(obj) }.getOrNull() ?: return null
        val map = element as? kotlinx.serialization.json.JsonObject ?: return null
        val name = (map["name"] as? kotlinx.serialization.json.JsonPrimitive)?.content ?: return null
        val description = (map["description"] as? kotlinx.serialization.json.JsonPrimitive)?.content ?: name
        val procedure = map["procedure"]?.toString() ?: "[]"
        return Triple(name, description, procedure)
    }

    companion object {
        const val MAX_ATTEMPTS = 3
    }
}

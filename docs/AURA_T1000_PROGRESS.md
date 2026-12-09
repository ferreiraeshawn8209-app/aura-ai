# Aura T1000 — implementation progress

Reconciled against the code on 2026-12-09, branch `feature/desktop-app`. Earlier claims that this
file existed were checked and were wrong: the file was absent. Nothing here is copied from an
older progress note; each line comes from reading the current sources and from test results run in
this session.

## Execution architecture

- **One live path.** `AgentOrchestrator` handles typed chat (`ChatViewModel`) and hands-free voice
  (`WakeWordService`). The duplicate `agent/core/AgentPipeline` boundary was unreachable: nothing
  constructed it with tools and nothing called it. It was removed with its private registry, DI
  module and test. `AgentRepository` and the `agent_actions` table were left in place so the audit
  data model and its stored rows survive.
- **Autonomous mode is enforced in code.** `SettingsRepository.autonomyEnabled` is read once per
  run by the orchestrator. It gates the direct feature router and every plan tool execution
  (`executeStep` returns "Autonomous mode is off" and does not run the tool). Turning it off does
  not stop ordinary conversation, and it cannot be bypassed by a model prompt.
- **Verification.** Tool plans are verified by `AgentPrompts.verify` against explicit success
  criteria; a plan that used no tool returns without a verifier call. Failures are reported with
  the unmet criteria, never as success.

## Memory

Implemented in the existing store (`MemoryRepository`, `MemoryDao`, `MemoryEntity`), not a second
memory system:

- **Provenance and confidence.** Each memory names its source (owner-stated, owner-confirmed,
  observed, imported, Aura-inferred, Aura-generated) and stores a confidence. Inferred memories
  lose confidence with age; expired memories are marked "may be outdated".
- **Relevance recall.** Candidates are bounded and ranked by request-word overlap, importance,
  current confidence, recency and past use. A topic-free follow-up still receives the strongest
  saved memories. Superseded and contradicted memories are never recalled.
- **Corrections.** Explicit phrases ("no, …", "actually …", "that's wrong …", "I meant …") save
  the correction as owner-confirmed and retire the closest matching memory as `SUPERSEDED` with a
  link to its replacement. The old row is kept, never deleted.
- **Consolidation.** Duplicates (near-identical content) are retired behind the most confident copy;
  memories past their expiry become `OUTDATED`. A correction also seeds the usage statistics.
- **Prompt honesty.** Every memory line in a prompt carries its label, e.g.
  `Prefers tea [confirmed by the owner; high confidence]` or
  `Owner may use a Pixel [inferred by Aura, not confirmed; uncertain]`. The prompt tells the model
  that an inferred or uncertain memory is an assumption and must be described as one.
- **Persistence.** Schema 13 adds the columns with defaults. Existing memories become ACTIVE
  owner statements. The migration skips columns that already exist so a partial upgrade can finish;
  Room still validates the full schema.

## Learning and self-improvement

- `LearningEngine` records each run (request, plan, observations, outcome), updates skill success
  statistics from real outcomes, learns a new skill only after a verified success, and stores a
  failed procedure as an inactive revision draft for owner review.
- `SelfDevelopmentRunner` verifies a candidate commit on an isolated `aura/self-dev-…` branch:
  preflight, pin commit, run tests, run build, store each result as it exists. A killed process
  resumes from the recorded step. A verified result needs both real results for the pinned commit.
  It never writes, merges or deploys. Blocked runs produce approval-gated follow-up objectives.
- No model weights are trained. The app states behavioural learning, not fine-tuning.

## Durable autonomous work

- `AutonomousMissionRepository` keeps mission state and objectives in Room, selects the next
  eligible objective with `ObjectiveSelectionPolicy`, and runs through WorkManager
  (`AutonomousMissionScheduler`, 15-minute periodic plus an owner-triggered immediate cycle).
- Approval-required objectives are excluded from automatic selection by query and by policy.
- Chat task history (`task_history`) is recorded but **not** resumable: an interrupted chat run is
  not offered for continuation. This is the largest open gap against the directive.

## Verification recorded in this session

- Whole module: `./gradlew :app:testDebugUnitTest :app:assembleDebug` → **BUILD SUCCESSFUL**;
  **236 suites / 1238 tests / 0 failures / 0 errors / 2 skipped**.
- New memory suites: 27 tests (quality 5, retrieval 5, maintenance 6, correction parser 6,
  correction repository 5), all passing.
- APK: `android/app/build/outputs/apk/debug/app-debug.apk`, 106,411,576 bytes, SHA-256
  `241ce5ee36f26a9f960ace5abb7f2f6bcf1235c2f4e6d1a2a9b57d7281733886`.
- **No install and no device test** in this session. Device acceptance for persistence, correction
  behaviour and the emergency phrase is still owed, and must not be reported as passed until run.

## Next

1. Owner approval of the SHA-256 above, then install and run the device acceptance list.
2. Persist an interrupted chat task (plan plus completed step index) and offer resume.
3. Surface memory provenance, confidence and replaced-memory history in the Memory screen.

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
## Device acceptance on the Honor CRT-NX1 — 2026-12-09

The APK above was installed with `adb install -r` after the owner approved that digest and after the
new signer was compared with the installed one (`59df53c4…`, CN=Android Debug). The app updated in
place and kept its data, and the database migrated 12 → 13 on the device (the single existing memory
became `USER_STATED` / `ACTIVE` / confidence 80; 434 messages intact).

| Test | Result | What was seen |
| --- | --- | --- |
| A. Persistence across a full close | PASS | A taught fact was still used after force-stop and relaunch; `useCount` and `lastUsedAt` changed. |
| B. Correction supersedes | PASS | Old row `SUPERSEDED` with `supersededBy`, new row `USER_CONFIRMED` (95); the next answer used the new value and the retired row stayed unused. |
| C. Relevance | FAIL | The answer was correct, but all five active memories gained `useCount`, including the car and office memories. |
| D. Wake word and voice | PARTIAL | The spoken phrase reached `AgentOrchestrator` and produced a reply, but only as text: the speech-synthesis provider rejected its key, so nothing was spoken. |
| E. `STOP KULTURE AURA` | PASS | Exact stop notice, `08 01` latch, listening halted, wake service destroyed, wake phrase off, and the latch plus the refusal survived a restart. Cleared in Settings afterwards. |

Test C is the expected result of two working parts that combine badly: `MemoryRetrieval.rank` fills
free slots with the strongest active memories so a topic-free follow-up still has context, and
`MemoryRepository.recallRelevant` marks every returned memory as used. Unrelated memories are thus
sent to the model and rise in future ranking. Fix options: add fillers only when the request has no
content words, or do not mark fillers as used.

The wake-word test also showed the speech key problem: the reply was text and the provider error was
drawn as a card over the transcript. Separately, the chat draws provider-fallback `EXEC` lines as
bubbles.

## Next

1. Persist an interrupted chat task (plan plus completed step index) and offer resume.
2. Fix relevance recall so unrelated memories are neither injected nor marked used.
3. Fix or replace the rejected speech-synthesis key, then re-run the spoken part of test D.
4. Surface memory provenance, confidence and replaced-memory history in the Memory screen.

# Aura T1000 — handover

**Session:** 2026-12-09 (workspace date 2026-12-08/09)
**Branch:** `feature/desktop-app` at `9b61522` (previous head `e790e09`), pushed to `origin/feature/desktop-app`
**Remote:** `origin` = `https://github.com/ferreiraeshawn8209-app/aura-ai.git`

## 1. Current state: what was audited

| Area | Finding |
| --- | --- |
| Live execution path | `AgentOrchestrator` is the only path used by chat and wake-word voice. `ChatViewModel` and `WakeWordService` both call it. |
| Second path | `agent/core/AgentPipeline` + `agent/core/ToolRegistry` + `di/AgentModule` had **no caller** and no registered tools. It could never execute a tool. |
| `autonomyEnabled` | Set in Settings, stored in `SettingsRepository`, and read by `AgentOrchestrator`. It gates the direct feature route and `executeStep`; with it off no tool runs. Enforcement is in code, not only in prompts. |
| Memory | `MemoryRepository` is the only memory store (`T1000MemoryRepository` does not exist). It had type/content/importance only: no provenance, no confidence, no relevance ranking, no correction handling, no consolidation. |
| Learning | `LearningEngine` records every run in `task_history`, updates skill statistics, learns only verified successes, and keeps failed procedures as inactive drafts. |
| Durable background work | `AutonomousMission*` uses Room objectives plus a checkpointed self-development run ledger and WorkManager. Chat task history is recorded but is **not** resumable after a restart. |
| Self-improvement | `SelfDevelopmentRunner` pins a candidate commit on an isolated branch, runs tests and build, stores each result, and requires owner approval. It writes, merges and deploys nothing. |
| CI | `.github/workflows/android-ci.yml` runs `:app:testDebugUnitTest :app:assembleDebug :app:lintDebug`. |
| Docs | `docs/AURA_T1000_PROGRESS.md` did **not** exist. The claim that it did was out of date. |

## 2. Implemented this session

1. **Consolidated execution.** Removed the unreachable second boundary (`AgentPipeline`, its private `ToolRegistry`, `AgentModule`, and its test). `AgentOrchestrator` is now the only execution path. Working device features, tools and the action-audit table were kept.
2. **Extended the existing memory store** (`MemoryRepository`, `MemoryDao`, `MemoryEntity`):
   - provenance (owner-stated, owner-confirmed, observed, imported, inferred, generated) and stored confidence;
   - relevance ranking by request words, importance, confidence, recency and past use;
   - usage marking, so useful memories rank higher;
   - explicit corrections: the new statement is saved as confirmed and the old one becomes `SUPERSEDED` with a link to its replacement (never deleted);
   - consolidation: duplicate merge and expiry marking;
   - honest labels in prompts: "inferred by Aura, not confirmed", "uncertain", "may be outdated".
3. **Schema 13** with `MemoryProvenanceMigration12To13`. Existing memories become ACTIVE owner statements. The migration skips a column that already exists, so a partly applied upgrade can finish; Room still validates the full schema.
4. **Wired correction handling** into `AgentOrchestrator` before any model call, with a sensitive-content guard shared with the teaching path.

## 3. Files changed

**New**
- `android/app/src/main/java/com/aura/ai/data/local/entity/MemoryProvenance.kt`
- `android/app/src/main/java/com/aura/ai/memory/MemoryQuality.kt`
- `android/app/src/main/java/com/aura/ai/memory/MemoryRetrieval.kt`
- `android/app/src/main/java/com/aura/ai/memory/MemoryMaintenance.kt`
- `android/app/src/main/java/com/aura/ai/agent/MemoryCorrectionCommand.kt`
- `android/app/src/main/java/com/aura/ai/data/local/MemoryProvenanceMigration12To13.kt`
- `android/app/src/test/java/com/aura/ai/memory/MemoryQualityTest.kt`
- `android/app/src/test/java/com/aura/ai/memory/MemoryRetrievalTest.kt`
- `android/app/src/test/java/com/aura/ai/memory/MemoryMaintenanceTest.kt`
- `android/app/src/test/java/com/aura/ai/agent/MemoryCorrectionCommandTest.kt`
- `android/app/src/test/java/com/aura/ai/data/repository/MemoryCorrectionRepositoryTest.kt`
- `HANDOVER.md`, `docs/AURA_T1000_PROGRESS.md`

**Modified**
- `android/app/src/main/java/com/aura/ai/data/local/entity/MemoryEntity.kt`
- `android/app/src/main/java/com/aura/ai/data/local/dao/MemoryDao.kt`
- `android/app/src/main/java/com/aura/ai/data/repository/MemoryRepository.kt`
- `android/app/src/main/java/com/aura/ai/data/local/T1000Database.kt` (schema 12 → 13)
- `android/app/src/main/java/com/aura/ai/di/DatabaseModule.kt`
- `android/app/src/main/java/com/aura/ai/agent/AgentOrchestrator.kt`
- `android/app/src/main/java/com/aura/ai/agent/AgentPrompts.kt`
- `android/app/src/main/java/com/aura/ai/agent/MemoryTeachingCommand.kt`
- Tests updated for the new schema and memory API: `DatabaseMigrationTest`, `DatabaseMigrationSequenceTest`, `SelfDevelopmentRunMigrationTest`, `CapabilityBaselineUpgradeTest`, `VoiceQuickReplyPromptTest`, `AgentOrchestratorDirectRouteTest`.

**Deleted**
- `android/app/src/main/java/com/aura/ai/agent/core/AgentPipeline.kt`
- `android/app/src/main/java/com/aura/ai/agent/core/ToolRegistry.kt`
- `android/app/src/main/java/com/aura/ai/di/AgentModule.kt`
- `android/app/src/test/java/com/aura/ai/agent/core/ToolRegistryTest.kt`

## 4. Tests actually executed

- `./gradlew :app:testDebugUnitTest` (whole module) → **BUILD SUCCESSFUL**, `EXIT=0`; **236 suites / 1238 tests / 0 failures / 0 errors / 2 skipped**. Log `/tmp/aura-final-check-2.log`.
- New and touched memory suites: 58 tests, 0 failures (Quality 5, Retrieval 5, Maintenance 6, Correction parser 6, Correction repository 5, MemoryRepository 4, DatabaseMigration 13, AgentPrompts 6, ConversationMemory 2, MemoryTeaching 6).
- `./gradlew :app:assembleDebug` → **BUILD SUCCESSFUL** in the same run. Artifact `android/app/build/outputs/apk/debug/app-debug.apk`, 106,411,576 bytes, 2026-12-09 02:53, SHA-256 `241ce5ee36f26a9f960ace5abb7f2f6bcf1235c2f4e6d1a2a9b57d7281733886`.
- Three intermediate full runs failed on test-harness assumptions (mock returning null for the new suspend recall, a prompt-length assertion, and migration tests that build the current schema first). The production code was fixed only for the real duplicate-column case; the others were test corrections. No assertion was weakened.

## 5. Not verified

- **No APK was installed and no device test was run.** The owner must approve the exact SHA-256 above.
- Memory persistence across a real app restart, a real correction changing a later reply, and the emergency phrase `STOP KULTURE AURA` on this build are **not** device-verified. They are covered by unit tests only; the emergency path was device-verified on the previous build (`5cf1115f…`).
- No Compose UI test covers the Memory screen.
- No lint run this session; CI runs it.

## 6. Blockers and owner decisions

- Owner approval of SHA-256 `241ce5ee…` before install.
- Device availability for the acceptance pass.
- Decision on the next scope: generic durable chat-task queue (Phase 2E) versus self-improvement reporting.

## 7. Next exact task

After approval: `adb install -r` the APK above, then prove (a) a saved fact survives an app restart, (b) an explicit correction changes the next reply, (c) the emergency phrase still latches. Then implement restart recovery for interrupted chat tasks: persist plan plus step index in `task_history` and offer resume from the chat screen.

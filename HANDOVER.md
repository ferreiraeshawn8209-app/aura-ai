# Aura T1000 — handover

**Session:** 2026-12-09 (workspace date 2026-12-08/09)
**Branch:** `feature/desktop-app` at `9b61522` (previous head `e790e09`), pushed to `origin/feature/desktop-app`
**Remote:** `origin` = `https://github.com/ferreiraeshawn8209-app/aura-ai.git`
**Device validation:** run on the Honor CRT-NX1 on 2026-12-09. APK `241ce5ee…` is installed and tests A–E are recorded in section 5a.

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

## 5a. Device validation report — 2026-12-09

**Install.** Owner approved SHA-256 `241ce5ee36f26a9f960ace5abb7f2f6bcf1235c2f4e6d1a2a9b57d7281733886`.
The file was re-hashed before install (106,411,576 bytes, 2026-12-09 02:53). Device: HONOR CRT-NX1,
Android 15, package `com.aura.ai.debug`, versionName 1.0.0, versionCode 1, `minSdk` 26, `targetSdk` 36.
The installed and the new APK carry the same signer (certificate SHA-256
`59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`, CN=Android Debug), so
`adb install -r` updated in place and kept the data: `firstInstallTime` stayed 2026-10-30 and
`lastUpdateTime` became 2026-12-09 11:54:52.

**Backup before install** (`/tmp/aura-backup-20261209/`): `installed-before-debug.apk` (rollback APK),
`aura-data-before-upgrade.tar` (10.5 MB, 98 entries of `files/` and `databases/`), plus copies of the
pre-upgrade database and screenshots.

**Schema migration on the device.** `PRAGMA user_version` went 12 → 13. The one existing memory
("Completed: Learn how to create an app …") is present as `USER_STATED` / `ACTIVE` / confidence 80.
434 chat messages were intact before and after. No crash from Aura in `logcat -b crash`.

| Test | Result | Evidence |
| --- | --- | --- |
| A. Memory survives a full app close | **PASS** | Taught "I take my coffee black with no sugar" (memory id 2, `USER_STATED`, `ACTIVE`, 80). Force-stop, relaunch, then "How do I take my coffee?" → "Black, no sugar." `useCount` 0 → 1 and `lastUsedAt` set. |
| B. Correction supersedes the old memory | **PASS** | "remember that my sister is called Maria" → id 3. "No, actually my sister is called Ana" → reply "Corrected. I replaced "my sister is called Maria" with: my sister is called Ana". Row 3 `SUPERSEDED` with `supersededBy=4`; row 4 `USER_CONFIRMED`, confidence 95. "What is my sister called?" → "Ana"; row 3 `useCount` stayed 0. |
| C. Unrelated memories are not injected | **FAIL (defect D1)** | With memories 1, 2, 4, 5, 6 active, "How do I take my coffee?" answered correctly ("Black, no sugar.") but every active memory got `useCount` incremented, including the car and office memories. |
| D. Wake word, live orchestrator, voice | **PARTIAL** | Hands-free enabled; `WakeWordService` opened the microphone; the owner said "Yo, yo, yo" and the stored transcript `yo yo yo` produced the reply "Yo! What's up?". The reply was **text only**: the chat showed "ElevenLabs rejected this API key…". |
| E. `STOP KULTURE AURA` | **PASS** | Typed phrase (SwiftKey stored it as "Stop Kulture AURA" and it still matched) → reply exactly "Stopped. Aura stays off until you clear the emergency stop in Settings." Settings bytes `08 01`; log "Emergency stop is engaged; halting hands-free listening" then "Destroying wake service"; header "Turn hands-free on", card "Wake phrase is off". After force-stop and relaunch: bytes still `08 01`, zero `WakeWordService` log lines, and "hello aura" → "Aura is stopped. The emergency stop is still engaged, so clear it in Settings before asking…". Stop cleared in Settings afterwards. |

**Defects found on the device**

- **D1 — relevance recall marks unrelated memories as used (medium).** `MemoryRetrieval.rank` fills
  free slots with the strongest active memories so a topic-free follow-up has context, and
  `MemoryRepository.recallRelevant` marks every returned memory as used. The correct memory ranks
  first, but unrelated memories are still sent to the model and gain `useCount`, which then raises
  their future rank. Suggested fix: only add fillers when the request has no content words, or do not
  mark fillers as used.
- **D2 — hands-free replies are silent (high for voice acceptance).** The text-to-speech provider
  rejects its stored key, so the answer appears as text. The same error is drawn as a card that
  covers part of the transcript.
- **D3 — debug EXEC cards in the chat (low).** Provider-fallback lines such as "local LM Studio
  failed … Trying local Ollama" are shown as chat bubbles. The header also read "LM Studio –
  wizardlm-7b-uncensored" while the last reply came from "cloud · qwen/qwen3.8-27b".

## 5. Not verified

- No Compose UI test covers the Memory screen.
- No lint run this session; CI runs it.
- No spoken reply was heard on this build (defect D2). Spoken wake detection was heard; spoken
  output was not.

## 6. Blockers and owner decisions

- Owner approval of SHA-256 `241ce5ee…` before install.
- Device availability for the acceptance pass.
- Decision on the next scope: generic durable chat-task queue (Phase 2E) versus self-improvement reporting.

## 7. Next exact task

Implement restart recovery for interrupted chat tasks: persist the plan plus the completed step index in `task_history` and offer resume from the chat screen. Then fix the two device defects found in 5a: D1 relevance recall that marks unrelated memories as used, and D2 the rejected text-to-speech key that keeps hands-free replies silent.

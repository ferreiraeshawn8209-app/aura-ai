## 2026-12-10 — review of c1b33ca: checkpoint code simplified, two wrong-resume defects closed

**Task.** Read the recovery commit again with fresh eyes, simplify the checkpoint store and the
orchestrator changes, drop what is not used, and prove that a killed run is never offered or
resumed wrongly.

**Defects found in c1b33ca.**

1. *A failed run stayed `RUNNING`.* Both catches named `AgentException`, which nothing in the file
   throws any more. A provider failure (for example the HTTP 413 from the plan call) throws
   `IllegalStateException`, so the row kept `RUNNING` and the owner was offered a Resume for a
   request that had already failed for a reason that repeats. Now `catch (e: Exception)` closes the
   run as `FAILED`.
2. *A step killed inside its tool could run twice.* The step index was saved only after the tool
   returned, so a kill during `place_demo_trade` or `send_text_message` left a row that looked as
   if the step never started, and Resume ran it again. `recordStepStart` now writes
   `currentStepIndex` before the action. `findInterrupted` reports that step as
   `interruptedStepIndex`, `remainingSteps()` never returns it, and the resumed answer says the
   step was not repeated so the owner can check its result.
3. *Two `RUNNING` rows were possible.* `start` inserted the new row and then retired the old one; a
   kill between the two statements left two rows, and after the newer run finished the older one
   would have surfaced as a resumable task. `start` now calls `retireRunning` before the insert.
4. *Retention could never delete a stopped or discarded row.* `updateStatus` left `finishedAt` at 0,
   so `deleteFinishedBefore` skipped those rows forever. `retire` now sets `finishedAt`.

**Simplifications.** `TaskCheckpointStore.cancel` + `discard` became one `retire(taskId, status)`;
`updateStatus` + `cancelOtherRunning` became `retire` + `retireRunning`; the unused
`updateProgress` DAO query is gone; `TaskContextTurn`, the saved conversation context and the
invented `successCriteria` field are gone because resume never read them (`contextJson` stays in
the table for old rows only); the duplicated completed-step count in `ChatViewModel` now uses
`TaskCheckpoint.completedCount`; `InterruptedTaskUi` lost two fields the card never showed; the dead
`AgentException`, `TaskCheckpoint.isResumable` and `hasWorkLeft` are removed.

**Safety kept.** Only `RUNNING` rows are offered. `findInterrupted` refuses a row whose plan is
empty or unreadable. Resume refuses while the app is busy or before history loads, and
`refreshInterruptedTask` now ignores the database while `busy`, so a live run cannot offer itself.
A latched `STOP KULTURE AURA` still answers instead of resuming, and the owner's stop retires the
row as `CANCELLED` so it is not offered again.

**Tests.** 45 tests, 0 failures: `RoomTaskCheckpointStoreTest` 9 (new, real in-memory Room),
`TaskCheckpointTest` 7, `AgentOrchestratorResumeTest` 5, `ChatViewModelTest` 24. New cases: a run
killed inside a step is not asked to repeat it; only one row is `RUNNING`; retention never deletes
an unfinished row; a retired row cannot go back to `RUNNING`; a provider failure while resuming
closes the run. `EXIT=0`.

**Not run.** No APK was built or installed for this review, and no device test was repeated. The
phone could not be driven during the earlier session because injected taps did not land.


## 2026-12-10 — planner prompt stayed over the provider limit (HTTP 413); prompt trimmed

**Cause.** The plan request was too large for one provider request, not slow. The app's own chat
history recorded `Cloud model request failed: HTTP 413: {"error":{"message":"Request too large
for model `qwen/qwen3.8-27b` ... on input tokens per minute (ITPM): Limit 7000, Requested 7061,
please reduce your message size"`. Groq's free tier allows 7000 input tokens per request for that
model, so the plan phase failed every time and `checkpoints.start` never ran. Waiting cannot help;
the same prompt fails again. The measured plan prompt was about 27.5k characters: 11.8k of tool
routing rules plus 10k of tool catalog plus the identity block.

**Fix.** The routing-rules block in `AgentPrompts.plan` was rewritten from 11,833 to 6,166
characters with every safety sentence kept (PC connector limits, untrusted page and repository
text, no silent sends, never guess a number, PR and merge limits). `ToolRegistry.catalog()` now
cuts each tool description at 130 characters, so the catalog no longer repeats the rules. A
413 now returns "This request is larger than the model's per-request token limit. Choose a
different model or shorten the request." instead of the raw provider JSON.

**Checks.** New `PlanPromptBudgetTest` (2 tests) fails if a 60-tool plan prompt is estimated over
6000 tokens, and fails if any catalog line is over 230 characters. `AgentPromptsTest` (6) and
`CloudChatRepositoryTest` (9) still pass: 17 tests, 0 failures.

**Build.** `:app:assembleDebug` -> BUILD SUCCESSFUL, `android/app/build/outputs/apk/debug/app-debug.apk`,
106,374,900 bytes, 2026-12-10 06:50, SHA-256
`3ea5eaafbf63949b2cecf1af3d54700832b317dc4dc7d321c7770c4a79c399`. Installed with `adb install -r`
-> `Success`; `firstInstallTime` 2026-10-30 01:25:43 unchanged, `lastUpdateTime` 2026-12-10 06:53:09.

**Device re-test: BLOCKED by the phone, not the app.** After the install the phone renders Aura in
forced landscape (2388x1080, `mDisplayRotation=ROTATION_270`, touch panel still 1080x2388). Key
events work (HOME, TAB), but no injected tap lands: tested every rotation mapping of the Send and
More buttons and of the "Tap to speak to Aura" button, plus `input touchscreen tap`, `input swipe`,
`input motionevent` and `input -d 0 tap`. Nothing changed on screen. So the interruption, Resume
and Discard test could not be repeated. It still needs a phone in its normal portrait view.

**Not verified.** That the trimmed prompt now returns a plan over HTTP, and everything that depends
on it: the saved checkpoint row, Resume, the completed-step count, Discard, the no-repeat rule.


## 2026-12-10 — device validation of the recovery build: migration and stop pass, resume blocked

**Build.** `./gradlew :app:assembleDebug` after deleting the old APK → BUILD SUCCESSFUL, `APK_EXIT=0`.
`android/app/build/outputs/apk/debug/app-debug.apk`, 106,050,921 bytes, 2026-12-10 04:34:37,
SHA-256 `9f882069ea69c9dc4774a97225ce1929dba46b586bcf89b0f363c5e64181c049`. The dex contains
`Interrupted task` and `Continuing from the last finished step`, so the recovery code is in the
installed build.

**Tests.** `:app:testDebugUnitTest` on `AgentOrchestratorResumeTest`, `TaskCheckpointTest` and
`DatabaseMigrationSequenceTest` → BUILD SUCCESSFUL, `MIG_EXIT=0`; 3 + 6 + 6 = **15 tests, 0
failures, 0 errors, 0 skipped**. The earlier full run of the same day: 239 suites / 1256 tests / 0
failures / 2 skipped.

**Install.** Data backed up first to `/tmp/aura-backup-20261210/appdata-before-schema14.tar`
(10,518,528 bytes). `adb install -r` → `Success`. `firstInstallTime` stayed 2026-10-30 01:25:43 and
`lastUpdateTime` became 2026-12-10 04:47:35, so the app updated in place and kept its data.

**Migration 13 → 14: PASS on the device.** Before the install the database reported
`user_version 13` with the eight old `task_history` columns and 5 rows. After the first launch it
reported `user_version 14` with `objective`, `status`, `currentStepIndex`, `completedStepsJson`,
`contextJson` and `updatedAt` added, and all 5 old rows read `COMPLETED` with
`currentStepIndex = -1`, so none is offered for resume.

**STOP KULTURE AURA: PASS.** Typed in chat, it answered "Stopped. Aura stays off until you clear the
emergency stop in Settings." After `am force-stop` and a relaunch, the phrase "hello" was refused
with "Aura is stopped. The emergency stop is still engaged, so clear it in Settings before
asking…". The stop was then cleared in Settings and the button disappeared.

**D2 note seen, audio not heard.** Twice the chat showed the quiet line "The selected voice could
not speak, so the phone's voice read the reply." That is the fallback path running on the phone. No
one listened to the phone, so audible speech is still unproven.

**Resume and Discard: BLOCKED, not tested.** Two planner requests ("battery level, then demo
Bitcoin and Ethereum prices" and "battery level, then read https://example.com") never left the
UNDERSTAND/PLAN phase: the screen stayed on "Interpreting your request" / "Devising a plan" for
more than 9 minutes each, and no `task_history` row was created, so no resume card could appear.
The saved request timeout is 533 s. The provider is the Groq base URL with model
`qwen/qwen3.8-27b`; short replies do answer ("I can't eat, but I'm ready to help…"), so the hang is
in the long planner prompt, not in the network. Because `checkpoints.start` runs only after the plan
returns, the interruption test cannot start until the planner answers.

**Not verified.** Resume, the completed-step count on the card, Discard, and the no-repeat rule on
the phone. Nothing was heard through the speaker. The planner hang is a separate defect from the
recovery code and needs its own fix.


## 2026-12-10 — restart recovery for interrupted chat tasks

**Task.** Persist the plan and the completed step index of a running chat task in `task_history`,
and offer resume from the chat screen after the app reopens.

**Design.** The existing `task_history` table was extended; no second task store was added. Schema
14 adds `objective`, `status`, `currentStepIndex`, `completedStepsJson`, `contextJson` and
`updatedAt` through `TaskRecoveryMigration13To14`. A new `status` column is separate from the
learning `outcome` enum, and old rows default to `COMPLETED`, so they are never offered for resume.
While a run is `RUNNING`, `outcomeJson` holds the step observations; the transcript replaces it
when the run finishes, which is what learning reads. `dao.saveStepProgress` writes the step index,
the observation and the timestamp in one statement, so a kill cannot mark a step finished without
its result.

`TaskCheckpoint` / `TaskCheckpointStore` hold the request, objective, success criteria, plan,
observations, completed indexes and the conversation context. The planner path in
`AgentOrchestrator` starts the row before the first step and records every finished step; a
completed, failed or owner-stopped run is finished or cancelled, so only a real interruption stays
resumable. `resume()` filters completed indexes out before execution and composes the answer from
the saved observations plus the remaining steps. `ChatViewModel` offers the newest unfinished row
as an `InterruptedTaskUi` card above the transcript with Resume and Discard; Discard retires the
row instead of deleting it. A latched `STOP KULTURE AURA` still outranks recovery.

**Changed files.** `agent/task/TaskCheckpoint.kt`, `agent/task/TaskCheckpointStore.kt`,
`di/TaskRecoveryModule.kt`, `data/local/TaskRecoveryMigration13To14.kt`, `TaskHistoryEntity.kt`,
`TaskHistoryDao.kt`, `T1000Database.kt`, `di/DatabaseModule.kt`, `AgentOrchestrator.kt`,
`LearningEngine.kt`, `ChatViewModel.kt`, `ChatUiState.kt`, `ChatScreen.kt`;
tests `AgentOrchestratorResumeTest`, `agent/task/TaskCheckpointTest`, `ChatViewModelTest`,
`DatabaseMigrationTest`, `DatabaseMigrationSequenceTest`, `CapabilityBaselineUpgradeTest`,
`SelfDevelopmentRunMigrationTest`.

**Checks run.** `./gradlew :app:testDebugUnitTest --tests
"com.aura.ai.agent.AgentOrchestratorResumeTest" --tests "com.aura.ai.agent.task.TaskCheckpointTest"
--tests "com.aura.ai.di.DatabaseMigrationSequenceTest"` — BUILD SUCCESSFUL, `EXIT=0`; 3 + 6 + 6
tests, 0 failures, 0 errors, 0 skipped. The earlier full module run for this milestone passed 239
suites / 1254 tests / 0 failures / 2 skipped; it was not rerun for this change.

**Not verified.** No phone was connected, so no real force-stop-and-reopen test of the resume card
was run. The routing path is device-verified only for the older memory build. The APK from
`assembleDebug` on 2026-12-10 (SHA-256 `cef9c738…`) contains this code but is not installed.

**Next.** With owner approval, install the APK, start a multi-step request, kill the app during a
step, reopen it, and confirm the resume card shows the correct finished step count and that the
resumed run never repeats a completed step. Then run D1 and D2 device checks.


## 2026-12-10 — D2: the phone voice speaks a reply when the selected voice fails

**Task.** Defect D2 from the Honor device validation: hands-free replies were text only because
ElevenLabs rejected the stored key, and the speech error was drawn over the transcript.

**Change.** `Speaker` keeps the owner's selected voice first. If ElevenLabs synthesis fails (a
rejected key, a timeout or a network fault), the same reply is now spoken with Android's installed
text-to-speech engine, so hands-free output is audible again; `usedPhoneVoiceFallback()` reports
the switch. `SpeechOutputFallbackPolicy.phoneVoiceFallback()` and `bothVoicesFailed()` hold the
short texts, and the provider's own error text is never put in the conversation.
`ChatViewModel` writes the outcome to a new `ChatUiState.speechNote` quiet line (no card, no
bubble) and no longer mirrors `speaker.error` into a banner. `ChatScreen` dropped the `speechError`
banner effect and renders `speechNote` as one small grey line under the model label. Provider
detail stays in Aura Settings (`SettingsViewModel.speechError`) and in the read-only "Test key"
check, where the key is managed.

**Changed files.** `android/app/src/main/java/com/aura/ai/voice/Speaker.kt`,
`.../voice/SpeechOutputFallbackPolicy.kt`, `.../ui/chat/ChatUiState.kt`,
`.../ui/chat/ChatViewModel.kt`, `.../ui/chat/ChatScreen.kt`;
tests `android/app/src/test/java/com/aura/ai/voice/SpeechOutputFallbackPolicyTest.kt` and
`.../ui/chat/ChatViewModelTest.kt`.

**Checks run.** `./gradlew :app:testDebugUnitTest --tests "com.aura.ai.voice.SpeechOutputFallbackPolicyTest"
--tests "com.aura.ai.ui.chat.ChatViewModelTest"` — BUILD SUCCESSFUL, `EXIT=0`; 4 + 24 tests,
0 failures, 0 errors, 0 skipped. The full module suite was not rerun for this change.
`./gradlew :app:assembleDebug` — BUILD SUCCESSFUL, `APK_EXIT=0`; `app-debug.apk` 106,315,802
bytes, 2026-12-10 03:51, SHA-256 `cef9c73881c7831435f20c3cbd33faed5049a8d908a215be83fea0836ca08125`.
**Not installed.**

**Not verified.** No valid ElevenLabs key was available, so nothing here shows ElevenLabs itself
speaking; the audible path this change adds is the phone-voice fallback. No phone was connected, so
D2 was not device-tested. The stored key still needs a valid replacement from the owner.

**Next.** After owner approval of the new APK digest, install it and repeat the hands-free test:
the reply must be heard, the chat must show no provider error card, and Settings → "Test key" must
report the key state. Then close D1 and D3 on the device and continue the milestone handover.


**Where this build stands — 2026-12-09.**

- **Implemented:** memory provenance, confidence and lifecycle (schema 13 + `MemoryProvenanceMigration12To13`); relevance-ranked recall with usage marking; explicit corrections that retire the old memory as `SUPERSEDED`; duplicate merge and expiry marking; prompt lines that label inferred, uncertain and possibly outdated memories; the unreachable second execution path (`agent/core/AgentPipeline`, its `ToolRegistry`, `AgentModule` and test) removed so `AgentOrchestrator` is the only boundary.
- **Unit tested:** full module `:app:testDebugUnitTest` on 2026-12-09 — **236 suites, 1238 tests, 0 failures, 0 errors, 2 skipped** (`/tmp/aura-final-check-2.log`). New memory suites: 27 tests. Three earlier full runs failed on test-harness assumptions, not on weakened production behaviour; the only production fix they caused is the duplicate-column guard in the migration.
- **Built:** `android/app/build/outputs/apk/debug/app-debug.apk`, SHA-256 `241ce5ee36f26a9f960ace5abb7f2f6bcf1235c2f4e6d1a2a9b57d7281733886`, 106,411,576 bytes, 2026-12-09 02:53.
- **Installed:** yes, on 2026-12-09 on the Honor CRT-NX1 with `adb install -r`. The signer matched `59df53c4…` (CN=Android Debug), so the update kept the app data; schema 12 → 13 migrated on the device. Backup: `/tmp/aura-backup-20261209/`.
- **Hardware verified (2026-12-09):** A persistence PASS, B correction PASS, C relevance FAIL, D wake word PARTIAL (text reply only, speech synthesis rejected its key), E `STOP KULTURE AURA` PASS (latched, halted listening, survived a restart). Full evidence table and defects in `HANDOVER.md` section 5a.
- **Docs:** root `HANDOVER.md` and `docs/AURA_T1000_PROGRESS.md` now exist; the latter was previously missing despite being cited.


## Device validation on the Honor CRT-NX1 — 2026-12-09

Owner approved SHA-256 `241ce5ee…`. The file was re-hashed (106,411,576 bytes), the phone was
confirmed as HONOR CRT-NX1 on Android 15, and the new signer matched the installed one, so
`adb install -r` updated `com.aura.ai.debug` in place and kept the data. Pre-upgrade APK, a
`run-as` tar of the app data and database copies were saved to `/tmp/aura-backup-20261209/`.

Device results: **A PASS** (a taught fact survived force-stop and relaunch and answered the next
question; `useCount` and `lastUsedAt` changed), **B PASS** (a correction retired the old memory as
`SUPERSEDED` with `supersededBy` and the next answer used the new value; the retired row stayed
unused), **C FAIL** (the answer was correct, but all active memories, including unrelated ones,
were marked used — `MemoryRetrieval.rank` fillers plus `recallRelevant` usage marking), **D PARTIAL**
(the spoken wake phrase reached the orchestrator and produced "Yo! What's up?", but only as text
because the text-to-speech provider rejected its key), **E PASS** (exact stop notice, `08 01`
latch, "Emergency stop is engaged; halting hands-free listening", wake service destroyed, wake
phrase off, latch and refusal survived a restart; cleared in Settings afterwards).

Defects: D1 unrelated memories marked used (medium), D2 rejected speech key leaves hands-free
replies silent (high for voice acceptance), D3 provider error and EXEC lines drawn as cards over
the transcript (low). The schema 12 → 13 migration is device-verified; it was not before.

**Next.** Implement restart recovery for interrupted chat tasks (plan plus step index in
`task_history`, resume offer in chat), then fix D1 and D2.


## Memory foundation and one execution boundary — 2026-12-09

**Audit first.** `AgentOrchestrator` is the only path used by `ChatViewModel` and `WakeWordService`.
`agent/core/AgentPipeline` had no caller and no registered tools, so it could never execute. It was
removed with `agent/core/ToolRegistry`, `di/AgentModule` and `ToolRegistryTest`; `AgentRepository`
and the `agent_actions` table stay, so stored audit rows are preserved. `autonomyEnabled` is read
by the orchestrator and gates the direct route and `executeStep` in code. `T1000MemoryRepository`
does not exist; `MemoryRepository` is the store, and it was extended rather than duplicated.
`docs/AURA_T1000_PROGRESS.md` did not exist before this session.

**Memory changes.** `MemoryEntity` gains provenance, confidence, status, `supersededBy`,
`lastUsedAt`, `useCount` and `expiresAt`. `MemoryQuality` decides confidence decay and labels;
`MemoryRetrieval` ranks by request words, importance, confidence, recency and use; `MemoryMaintenance`
decides duplicates, conflicts and the correction target. `MemoryRepository.recallRelevant` replaces
the unordered recall in both prompt paths and marks used memories. `applyCorrection` saves the new
statement as `USER_CONFIRMED` and retires the old one as `SUPERSEDED`; nothing is deleted.
`consolidate` merges duplicates and marks expired memories `OUTDATED`. Prompts now print each memory
with its label and instruct the model to treat inferred or uncertain memories as assumptions.

**Corrections.** `MemoryCorrectionCommand` matches only explicit correction phrases, rejects
questions, acknowledgements and credential text, and runs before any model call. A correction can
only replace a memory with high word overlap, so an unrelated sentence does not overwrite anything.

**Schema 13.** Seven new memory columns with defaults; existing rows become ACTIVE owner statements.
The migration skips a column that already exists, so a partially applied upgrade finishes; Room
still validates the complete schema. All migration test chains were extended to 12→13.

**Verification actually run.** `./gradlew :app:testDebugUnitTest :app:assembleDebug` → BUILD
SUCCESSFUL, `EXIT=0`; 236 suites / 1238 tests / 0 failures / 0 errors / 2 skipped. APK 106,411,576
bytes, SHA-256 `241ce5ee…`, built 02:53. **Not installed and not device-tested.**

**Next.** Owner approval of `241ce5ee…`, install with `adb install -r`, then prove persistence across
a restart, a correction changing a later reply, and that `STOP KULTURE AURA` still latches. After
that: persist an interrupted chat plan and offer resume.


## Previous status — 2026-12-08

**Where this build stands — 2026-12-08.**

- **Implemented:** the typed stop goes through `EmergencyStopController.engage()` (latch, silence speech, hands-free off); `WakeWordStartup.shouldStart()` takes a required `emergencyStopEngaged` input and refuses a start while latched; `WakeWordService.onCreate` feeds its saved latch into that same call; `SettingsRepository.setWakeWord(true)` is a no-op while latched.
- **Unit tested:** last Gradle run 2026-12-08 19:27 — 4 suites, **37 tests, 0 failures, 0 errors, 0 skipped** (`AgentOrchestratorDirectRouteTest` 28, `WakeWordStartupTest` 2, `AgentOrchestratorEmergencyStopTest` 3, `EmergencyStopControllerTest` 4). That was a focused run; no full-suite run covers these edits (the last full-suite figures, 232 suites / 1212 tests on 2026-12-07, predate the churn fix). `setWakeWord`'s latch guard needs Android `DataStore`, so it has no offline test.
- **Built:** `android/app/build/outputs/apk/debug/app-debug.apk`, SHA-256 `5cf1115f756d64acb1a431ea3aa01c1b21f61af7d7c2719fc6a15b86ff672107`, 106,470,112 bytes, 2026-12-08 19:32.
- **Installed:** that same hash on the CRT-NX1 (`com.aura.ai.debug`, versionName 1.0.0, versionCode 1) with `adb install -r` at 2026-12-08 22:18:18; app data kept (`firstInstallTime` still 2026-10-30 01:25:43).
- **Hardware verified (2026-12-08 23:52):** typed `stop KULTURE aura` latched — saved `wake_word_enabled = 0`, `emergency_stop_engaged = 1`; header "Turn on …" and card "Wake phrase is off"; reply "Stopped. Aura stays off until you clear the emergency stop in Settings." Churn: 2 refused start requests inside the stop's focus burst, then none (old build: 8 in ~2 s plus 5 after a reopen). Header toggle and card Enable while stopped each cost one refused start; the UI stayed OFF and the setting was not rewritten.
- **Not verified:** all three spoken checks (quiet standby, mid-conversation, during "Standing by. Go ahead.") — no Vosk transcript exists for this build. Also open: the two residual starts, the post-clear reply latency, the watchdog device test, the live-model runs.


## Typed emergency stop proven on the installed build; churn reduced to a short burst — 2026-12-08 23:52–23:59

**Setup.** The owner left the phone idle on Aura. `dumpsys window` reported
`mCurrentFocus=Window{… com.aura.ai.debug/com.aura.ai.MainActivity}` and `topResumedActivity` the
same activity, keyboard down. Baseline from `files/datastore/t1000_settings.preferences_pb`:
`wake_word_enabled = 1`, `emergency_stop_engaged = 0`, mtime still 2026-12-07 14:53; `WakeWordService`
(pid 6192) was running and finalizing speech. Logcat was cleared at 23:50:47 so every later line
belongs to the test.

**Typed the phrase.** `adb shell input tap 280 1900` focused the composer, `adb shell input text
'stop%sKULTURE%saura'` filled it, and the send icon at (972,1857) on 1080×2388 submitted it. Three
earlier taps at (967,1775) landed on the composer itself and did not send — the send icon sits lower
than its glyph suggests; (972,1857) is the reliable target.

**SwiftKey changed the case, not the phrase.** The keyboard auto-capitalised, so the bubble and the
orchestrator received **"Stop Kulture aura"**, not the typed capitals. `EmergencyStopPhrase.matches`
normalises case, so the stop still fired; this is the only wording the app saw.

**Result: latch engaged.** The chat showed the sent bubble, then the reply **"Stopped. Aura stays off
until you clear the emergency stop in Settings."**, the header changed to **"Turn on …"** with the
muted-microphone icon, and the card changed to **"Wake phrase is off — Tap Enable to let Aura listen
for 'Yo, yo, yo.'"**. The stored settings became `wake_word_enabled = 0`, `emergency_stop_engaged = 1`
(mtime 23:56), so the typed path really did run `engage()` and turn hands-free off.

**Churn count.** In the 1.5 s around the send (23:56:29.5–23:56:30.93) logcat shows **2** `RESUME`
start requests, **2** `W/WakeWordService: Emergency stop is engaged; halting hands-free listening`, and
**3** `Destroying wake service` lines; the running listener from before the stop was the third
destroy. After 23:56:30.93 there was **no further wake-service activity** until the owner tapped the
toggle. This is the old defect reduced from 8 cycles in ~2 s (and 5 more after reopen) to two
refused requests inside the stop's own frame burst. The latch held for every one of them.

**Why two, not zero.** `MainActivity.checkWhetherWakeListenerCanResume()` runs from both `onResume`
and `onWindowFocusChanged`; each launch reads the settings snapshot with `settings.first()`. The two
starts are checks that read `(wakeWordEnabled = true, emergencyStopEngaged = false)` from DataStore
before `engage()` finished its write, and the IME hide at 23:56:30.43 produced the matching focus
change. `WakeWordService.onCreate` refused both on the in-memory latch, which is the backstop the
design keeps. Removing even these two needs the resume check to read the in-memory latch first; that
is not done.

**Toggle while stopped: stays OFF, but still costs one refused start.** Tapping the header at
(820,92) at 23:58:53 and the card's **Enable** at (880,586) at 23:59:24 each produced exactly one
`RESUME` → halt → destroy cycle, and the UI stayed **"Turn on …" / "Wake phrase is off"** both times.
The settings file was not rewritten (mtime still 23:56, `wake_word_enabled = 0`), so
`SettingsRepository.setWakeWord(true)` did refuse to re-arm the latch. The remaining one-shot start
comes from a caller that asks the service for a start without consulting the stored latch; it is
harmless (the service halts itself) but it is the last visible churn path.

**Source changes this session: none.** The installed `5cf1115f…` was tested as built; only the four
project documents changed.

**Not verified.** All three spoken checks (quiet standby, mid-conversation, during "Standing by. Go
ahead.") — no human voice was available and no Vosk transcript exists for this build. The earlier
multi-minute post-clear reply latency, the watchdog device test and the live-model runs are also
still open.


## Post-latch wake-listener churn traced and fixed — 2026-12-07

**Cause (traced in source, matching the logcat).** Two entry points latch the stop and only one
used the controller. The **typed** path — `AgentOrchestrator.runInternal()` — did
`settings.setEmergencyStopEngaged(true)` and nothing else; `EmergencyStopController.engage()`
(speaker stop + `setWakeWord(false)`) was only reached by the **spoken** path in
`WakeWordService.haltForEmergencyStop()`. So after a typed stop the latch was saved while
`wakeWordEnabled` stayed `true`:

1. `MainActivity.checkWhetherWakeListenerCanResume()` re-read `wakeWordEnabled = true` on every
   `onResume`/`onWindowFocusChanged` (a burst of focus changes arrives with each IME open/close)
   and called `WakeWordService.start()`;
2. `WakeWordService.onCreate()` read the saved latch, moved to `INACTIVE` and called `stopSelf()`,
   so each request became a start/halt cycle — the observed 8 cycles in ~2 s, 5 more after reopen;
3. the hands-free toggle and header read `state.wakeWordEnabled`, which was still `true`, so they
   showed ON while stopped.

**Fix.** `AgentOrchestrator` now takes `EmergencyStopController`, and its phrase branch calls
`emergencyStop.engage()` instead of writing the flag alone, so typed and spoken stops share one
halt (latch, silence speech, hands-free off). `WakeWordStartup.shouldStart()` gained a required
`emergencyStopEngaged` input and refuses a start while latched; `MainActivity` reads both flags
from the single settings snapshot it already took, passes it, and no longer posts the "unlock to
resume" notification during a stop. The latch is not
weakened: the new input can only suppress starting, `WakeWordService.onCreate` still refuses if a
start slips through, and `clear()` still has exactly one caller, the Settings action.

**Consequence to expect.** After a stop the owner clears in Settings and hands-free stays **off**
until they re-enable it — the typed path now turns it off exactly like the spoken path did. That
is why the toggle reads OFF instead of lying ON.

**Review with fresh eyes, 2026-12-08.** Three findings, all applied:

1. *The guard earns its place, but the service must feed it too.* `shouldStart`'s latch input is not
   redundant beside `onCreate`: `engage()` writes the latch and `setWakeWord(false)` as two separate
   suspending DataStore transactions, so a resume check can observe `(latched = true,
   wakeWordEnabled = true)` in between. `WakeWordService.onCreate` used to test the latch by hand and
   then call `shouldStart` with the default `false`; that second hand-written rule is gone — the
   saved latch is now one input of the one policy call, with the notification text chosen from it.
   The default was removed from `shouldStart` so no caller can skip the input silently.
2. *One restart path remained.* The chat and Settings hands-free toggles and `HandsFreeModeTool` call
   `settings.setWakeWord(true)`; while latched that re-armed the setting and started a service that
   immediately refused — the same lie as the original report (toggle ON, nothing listening).
   `SettingsRepository.setWakeWord` now refuses `true` while the latch sits in the same DataStore
   transaction it already edits, and mirrors the stored value rather than the requested one, so every
   caller inherits the rule. Everything else was checked: `MainActivity` (guarded),
   `ChatViewModel.rearmWakeWordIfEnabled` (reads the setting, now false), `WakeWordBootReceiver`
   (skips on the latch), `HandsFreeModeTool` (unreachable — the orchestrator answers a latched turn
   before tools), `AuraWatchdog` (only stops the service).
3. *Latch strength is unchanged.* Every new check can only suppress starting; `clear()` still has
   exactly one caller, the Settings action; the live `engaged` collector in the service still halts
   an already-running listener.

**Verified (offline unit tests).** `WakeWordStartupTest` 2, `AgentOrchestratorEmergencyStopTest` 3
(now asserts `setWakeWord(false)` for a typed stop), `EmergencyStopControllerTest` 4,
`AgentOrchestratorDirectRouteTest` 28 — 37 tests, 0 failures, 0 skipped, re-run after the review edits
(`WakeWordStartupTest` now passes `emergencyStopEngaged` explicitly in all four assertions).
`:app:assembleDebug` succeeded; APK SHA-256
`5cf1115f756d64acb1a431ea3aa01c1b21f61af7d7c2719fc6a15b86ff672107` (106470112 bytes, built
2026-12-08 19:32), which supersedes the unreleased `c6e6b7ea…`. Not installed. The `setWakeWord`
latch guard needs Android `DataStore`, so it has no offline unit test and is compile-verified only.

**Not verified.** Nothing was run on the CRT-NX1 for this change: the churn count, the toggle
reading OFF, and the spoken checks remain unproven on hardware until a build is approved and
installed. Install requires the owner's approval of the exact hash above.

## Install attempt blocked: approved hash gone, phone off ADB — 2026-12-08

**Task.** The owner approved installing `c6e6b7ea703bd82722e1fc0da1763739a2f6211138853fbeccdf87c4a16454cd`
and re-running the typed-latch test. **Outcome: not installed.**

1. *The approved binary no longer exists.* The fresh-eyes review in this session (see the section
   above) edited `WakeWordService.kt`, `SettingsRepository.kt` and `WakeWordStartup.kt`, then rebuilt
   and overwrote `android/app/build/outputs/apk/debug/app-debug.apk`. Verified on disk now:
   `5cf1115f756d64acb1a431ea3aa01c1b21f61af7d7c2719fc6a15b86ff672107`, 106470112 bytes, mtime
   2026-12-08 19:32:54 +0200. No other `.apk` exists in the workspace, so `c6e6b7ea…` cannot be
   installed or recovered; a Gradle rebuild would not reproduce it byte-for-byte.
2. *The phone is not on ADB.* `adb devices -l` reports an empty device list and
   `adb mdns services` discovers no service, so the CRT-NX1 (`adb-AYAV6R3707021141-9Vd6ZA`) is not
   reachable for an install or a logcat read.

**Unchanged.** Nothing was installed, uninstalled, cleared or downgraded on either handset; the
installed build is still `4c2817db…` with its data intact. No logcat was captured, so the churn
count and the hands-free toggle state remain unverified on hardware.

**Next step (done 2026-12-08 22:18 — see the section above).** Approve `5cf1115f…` and re-enable wireless debugging, then
`adb install -r` it, type `stop KULTURE aura`, and count wake-service start/halt cycles in logcat
(expect none) while confirming the toggle reads OFF.

## Installed the reviewed build; device latch test still not run — 2026-12-08 22:18

**Approved and installed.** The owner approved `5cf1115f…` and re-enabled wireless debugging. The
CRT-NX1 came back as two TLS transports. The APK on disk hashed to
`5cf1115f756d64acb1a431ea3aa01c1b21f61af7d7c2719fc6a15b86ff672107` (106470112 bytes) and
`adb install -r` reported Success. Data preserved: `firstInstallTime` is still 2026-10-30 01:25:43,
`lastUpdateTime` is now 2026-12-08 22:18:18.

**Baseline read before the test.** `files/datastore/t1000_settings.preferences_pb` decoded as
`wake_word_enabled = 1` and `emergency_stop_engaged = 0`; `dumpsys activity services` showed
`WakeWordService` running (pid 6192) and logcat showed it finalizing speech, so the "no restart
churn" claim has a real baseline to compare against.

**Typed test: not run.** Twice the phone left Aura between the foreground check and the injected tap
(theme store at 22:23, launcher shortly after 22:25) because the owner is using the handset, so the
taps landed outside the app. No phrase was entered, no emergency-stop event appeared in logcat, and
the settings file's mtime is still 2026-12-07 14:53 — the latch never engaged. **Nothing about this
build's latch, churn count, toggle state or voice behaviour is device-verified.**

**Next.** Re-run the typed sequence with the phone left untouched on Aura, then the three spoken
checks, recording the exact Vosk transcription for each.

## Installed the timeout build; emergency stop proven by typing only — 2026-12-07

**Installed.** The owner approved `4c2817db294bcda7bfd9b45282bc89cf54321693fdba146e40d9b1dac66a3f55`
(the rebuild that superseded `ddd1909f…`, which does not exist on disk). The hash was verified
before `adb install -r` on the CRT-NX1. Signature matches the installed app, `firstInstallTime`
is unchanged (2026-10-30 01:25:43) and the database/prefs mtimes predate the install, so data
survived; a copy of the SQLite files was taken to `.aura-backup-20261207/` first. Nothing was
uninstalled, cleared, downgraded, and no model file was touched.

**What the handset proved.** Typed `stop KULTURE aura` latched: reply "Stopped. Aura stays off
until you clear the emergency stop in Settings.", log `Emergency stop is engaged; halting
hands-free listening`. The latch survived `am force-stop` + reopen. A typed question while
latched got "Aura is stopped…" with no model/network activity. Settings → Behavior → Clear
emergency stop was the only route that cleared it, and listening resumed afterwards.

**What it did not prove.** No spoken test: no human voice was available to the session, so no
Vosk transcript exists for this build and the "stop culture aura" spelling on the handset is
still unverified (the mic itself is live — Vosk logged finalised room speech with
`wakePhraseDetected=false`).

**Open defect from the pass.** Latch engagement was followed by 8 wake-service start/halt cycles
inside ~2 s (5 more after the force-stop/reopen). The latch held every time, but the hands-free
toggle and header still read ON while stopped, so the `setWakeWord(false)` inside
`EmergencyStopController.engage()` is not leaving the state that
`MainActivity.checkWhetherWakeListenerCanResume()` reads — the app keeps asking for a listener
that immediately refuses. Review before the next build. Separately, the typed question sent after the clear was answered locally ("4") but only after several minutes; the delay is unexplained.

## Local text timeout raised to 240 s; voice caps unchanged — 2026-12-07

**Decision.** A local (Ollama or LM Studio) **text** attempt may now take 240 s instead of 180 s,
and the default request budget is 240 s instead of 120 s. Voice keeps its 30 s / 60 s caps
(180 s for the measured `qwen3:4b` cold start), so a 7B on this CPU-only PC remains a text-only
model; hands-free replies still belong on a smaller one.

**Why raise it rather than only documenting it.** The measured cost is a cold load plus a slow
CPU turn: WizardLM loaded in 30.7 s today (49 s earlier), and a Qwen 4B cold turn already took
127 s. None of that is a hung server — the model keeps emitting tokens, so cutting it off is a
failure rather than protection. 240 s covers the 176 s measured worst case with margin and still
bounds a genuinely stuck server.

**What the 120 s actually was.** This phone's saved budget is **533 s** — `request_timeout`
decoded from `files/datastore/t1000_settings.preferences_pb` — so the app itself was not cutting
WizardLM off at two minutes. The 120 s constant was in `LmStudioLiveServerTest`, and the
app-side limit that binds a local model is the fallback ceiling (previously 180 s) used when a
cloud backup is configured.

**Code.** The rule is now one testable object, `data/remote/ProviderAttemptTimeoutPolicy.kt`
(`LOCAL_TEXT_CEILING_SECONDS = 240`); `ProviderChatRouter.timeoutForAttempt` is a one-line
delegate to it, and `T1000Settings.DEFAULT_REQUEST_TIMEOUT_SECONDS = 240` is the new default. A
saved timeout is never overwritten, and the Settings slider still spans 10–600 s.
`LmStudioLiveServerTest` now asks for the policy's own ceiling and allows a 12-minute harness,
so it measures the app's real budget instead of a stale 120 s.

**Verified.** `ProviderAttemptTimeoutPolicyTest`: 8 cases pass (local-text ceiling applies, the
owner's shorter budget wins, hosted text falls back at 30 s, voice stays 30/60 s, Qwen 4B voice
honours 120 s with a backup and 180 s local-only). One existing test, `ProviderChatRouterTest`,
pinned the old 180 s text ceiling and failed on the change; it now asserts
`ProviderAttemptTimeoutPolicy.LOCAL_TEXT_CEILING_SECONDS`. Full offline suite: **232 suites /
1212 tests / 0 failures / 0 errors / 2 skipped** (the env-gated live tests). Live: the two-turn
WizardLM conversation through Aura's own client passed in **53.7 s** with the model loaded. These show the budget is
sufficient; they do not prove 240 s is the minimum, and nothing was run on the phone.

**APK rebuilt after the change** (supersedes `ddd1909f…`): SHA-256
`4c2817db294bcda7bfd9b45282bc89cf54321693fdba146e40d9b1dac66a3f55`, 106,683,960 bytes, same
debug certificate as the installed app, `ProviderAttemptTimeoutPolicy` present in
`classes5.dex`. Still not installed.

## Tailscale restored and verified both ways; LM Studio bind corrected — 2026-12-07

No phone setting was changed and no app data was touched: every adb command in this step
was read-only (`dumpsys`, `settings get`, `curl`, `ping`). Nothing was reset, logged out,
cleared or reinstalled.

**Tailscale is up.** `tailscale status` reports `huawei 100.79.97.20` as
`active; direct 192.168.8.17:58422` (LAN path, relay `jnb` unused), last seen
2026-12-07T07:00Z, node key expiring 2027-05-21. On the phone `tun0` carries
`100.79.97.20/32` and `dumpsys connectivity` shows `VPN CONNECTED VPN:com.tailscale.ipn`
with a route to `100.119.117.56/32` through `tun0`. The tunnel came up during this session
after the app was launched; the owner may also have tapped Connect, so no single cause is
claimed. The `com.tailscale.ipn.CONNECT_VPN` broadcast still cannot be used by an assistant:
the service answers "Requires permission not exported from uid 10344", and the Android VPN
consent dialog is owner-only.

**Reachability, measured after it came up:**

| Direction | Check | Result |
|---|---|---|
| PC → phone | `ping 100.79.97.20` | 2/2, 0% loss, 8–151 ms |
| PC → phone | `tailscale ping huawei` | pong, 6–10 ms, direct |
| phone → PC | `ping 100.119.117.56` from adb | 2/2, 0% loss, 8–12 ms |
| phone → PC | `curl http://100.119.117.56:11434/api/version` | HTTP 200, 16 ms |
| phone → PC | `curl http://100.119.117.56:1234/v1/models` | HTTP 200, 25 ms |
| phone → PC | `curl http://192.168.8.18:1234/v1/models` (Aura's saved URL) | HTTP 200 |

**A mistake in the previous step, found and fixed here.** Restarting LM Studio headlessly
with `lms server start --port 1234` binds **`127.0.0.1` only** by default, which silently
made the phone unable to reach it on either the LAN or the tailnet (two `000` responses
looked like a tunnel problem; they were not). It is now started as
`lms server start --port 1234 --bind 0.0.0.0`, and the listener confirms
`0.0.0.0:1234`; the loopback, LAN and tailnet URLs all return 200 from the PC and the phone.
Consequence to keep in mind: the LM Studio API has **no authentication**, so that bind
exposes it to the LAN and the tailnet (not to the internet — no port forwarding was added).
Reverting is `lms server stop` then `lms server start --port 1234 --bind 127.0.0.1`, at the
cost of the phone's local-AI path. Also note the rebind cleared the preloaded model:
`lms status` reports `No Models Loaded`, so the next request pays the ~49 s cold load.

**For after a reboot**, the handset needs either a manual tap (unlock → Tailscale →
Connect → accept the Android "Connection request" VPN dialog) or Android's Always-on VPN
for `com.tailscale.ipn` (Settings → Network & internet → VPN → Tailscale gear → Always-on
VPN), which is a device setting change that needs the owner's approval. The node key
expires 2027-05-21; a "Log in" prompt rather than a Connect button means re-authentication
with `ferreiraeshawn8209-app@`, and "Reset"/"Log out" must not be used.

## Independent watchdog, APK for approval, live-model limits — 2026-12-07

No APK was installed, no model was downloaded, replaced or modified, and nothing was
committed or pushed. Branch `feature/desktop-app`; the working tree keeps its earlier
uncommitted work untouched.

### Watchdog: implemented and unit tested, never run on hardware

New files (all under `android/app/src/main/java/com/aura/ai/watchdog/`):
`WatchdogPolicy.kt`, `AuraHeartbeat.kt`, `AuraWatchdog.kt`; new test
`android/app/src/test/java/com/aura/ai/watchdog/WatchdogPolicyTest.kt`.

- **What it monitors.** One thing: whether the hands-free service is still proving life
  on its own main thread. `WakeWordService` posts `watchdog.beat(listening = …)` every
  15 s from the main `Handler`, not from a coroutine. A blocked main thread stops the
  beat, which is the freeze worth catching; a slow model keeps the beat going because
  inference runs on a background dispatcher.
- **How it detects a freeze.** `WatchdogPolicy.shouldHalt` is pure arithmetic over
  `SystemClock.elapsedRealtime()`: it fires only when the service last said it was
  listening, has beaten at least once, no recovery is already in flight, and 60 s have
  passed since the last beat (four missed 15 s beats). A service that is idle,
  stopped, latched by `STOP KULTURE AURA`, or never started is never touched.
- **What it can do.** Exactly two things: `context.stopService(WakeWordService)` and one
  notification on the existing wake channel (`id 4211`, channel `IMPORTANCE_LOW`, so it
  arrives quietly in the shade; the removed `.setPriority(PRIORITY_HIGH)` had no effect on
  API 26+) saying the
  microphone service stopped responding. It cannot start a service, cannot speak, cannot
  start listening, cannot write files, cannot use the network, and holds no reference to
  the orchestrator, the agent tools or the models.
- **It cannot touch the emergency latch.** A grep for `EmergencyStop` across the three
  watchdog files returns nothing; the watchdog has no path to `EmergencyStopController`,
  so it can neither clear nor weaken the owner's stop, and it cannot resume listening
  while one is engaged (it only ever stops things).
- **Threading and lifecycle.** It owns a `HandlerThread("aura-watchdog")` with its own
  `Handler` and its own 15 s tick. `start()` is `@Synchronized` and returns early when a
  thread already exists, so repeated service starts cannot create a second supervisor;
  `stop()` is `@Synchronized`, clears a `@Volatile monitoring` flag (so a tick already in
  flight does nothing), `quitSafely()`s the thread and forgets it. The tick holds its own
  `Handler` rather than reading a field, so a leftover tick can only reschedule on the
  thread that posted it - which has quit - and can never seed a second chain on a new
  supervisor. Halting is only recorded (`beginRecovery`, notification) after `stopService`
  was actually issued; a thrown stop leaves the episode open so the next tick retries. The service calls
  `start()` in `onCreate` after the foreground notification succeeds, and in `onDestroy`
  sends a final `beat(listening = false)` then `stop()`. Recovery and failure paths log at
  `Log.e` (`"Hands-free service stopped beating while listening; halting it"`, plus
  failures of `stopService` and of the notification).
- **Fresh-eyes review, 2026-12-07.** Found and fixed one real lifecycle defect: the tick
  rescheduled through a mutable `handler` field, so `onDestroy` -> `start()` could leave a
  tick from the old thread re-arming on the new handler, producing two self-perpetuating
  check chains. Also cut the unused `thresholdMs` test seam from `shouldHalt`, the unused
  `nowMs` parameter from `check()`, and the `handler` field itself; `justInsideTheThreshold`
  previously passed `lastBeatMs = 0`, so it only retested the never-beat case - it now tests
  a real one-millisecond window. Confirmed recovery cannot restart listening: the watchdog
  can only `stopService` and notify, and both restart paths (`MainActivity` resume and the
  service's own `onCreate`) require `wakeWordEnabled`, which the stop latch clears, and the
  service re-reads `emergencyStopEngaged` and stops itself. No `AuraWatchdog`/`AuraHeartbeat`
  reference to `EmergencyStopController` exists. Only 6 policy tests remain, all meaningful.
  Focused check after the change: `testDebugUnitTest --tests …WatchdogPolicyTest`, BUILD
  SUCCESSFUL, 6 tests / 0 failures. The APK on disk (`4c2817db…`) was **not** rebuilt and
  therefore predates this watchdog change; rebuild before any install.
- **Tests: 6, all passing** — `aFreshBeatIsHealthy`, `aSilentListeningServiceIsHaltedAtTheThreshold`,
  `justInsideTheThresholdIsLeftAlone`, `aServiceThatIsNotListeningIsNeverHalted`,
  `aServiceThatNeverBeatIsNotTreatedAsFrozen`, `oneEpisodeProducesOneHalt`.
- **Limitations on Android, stated plainly.** It lives in the same process and the same
  UID as the service it supervises. It survives a wedged main thread, a wedged
  orchestrator and a runaway reply, but it does **not** survive a process kill, a
  force-stop, or the OS reclaiming the app: there is no `AlarmManager`/`WorkManager`
  backstop yet, and no watchdog of the watchdog. It also cannot intervene in Doze beyond
  what stopping the service achieves. A genuinely external supervisor needs a second app,
  an ADB/PC agent or a system-level service, none of which is implemented.

### Build offered for the device pass (not installed)

- Path: `android/app/build/outputs/apk/debug/app-debug.apk`
- Package `com.aura.ai.debug`, `versionName 1.0.0`, `versionCode 1`, minSdk 26,
  targetSdk 36, compileSdk 37, debug variant.
- SHA-256 `ddd1909f65f1c52361ea3ed0adef472b8cbe5dfd4efd845276a3270ab91e5bc6`,
  106,683,960 bytes, built 2026-12-07 09:21.
- Signer `CN=Android Debug`, certificate SHA-256
  `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b` — read from the
  installed `base.apk` as well, so it is the same key and `adb install -r` updates in
  place without uninstalling or clearing data.
- Contents checked inside the artifact, not inferred from the tree:
  `haltForEmergencyStop` is in `classes12.dex` and the `aura-watchdog` thread name in
  `classes6.dex`.

### Local AI: what actually answered, and what hit a wall

- **LM Studio was down when the live checks started.** Port 1234 had no listener and no
  process; the earlier session's `:1234` listener had gone. It was restarted headlessly
  from its own CLI (`~/.lmstudio/bin/lms.exe server start --port 1234`); `/v1/models`
  then returned 200 with `wizardlm-7b-uncensored`, `qwen3-8b-jailbroken`,
  `qwen/qwen3.6-27b`, `qwen/qwen3.5-2b`, `qwen/qwen3.5-9b` and
  `text-embedding-nomic-embed-text-v1.5`. Port 1235 is still unused, and this PC has six
  models on disk before and after; nothing was downloaded or replaced.
- **The phone's saved endpoint did not need changing.** The saved value read from
  `files/datastore/t1000_settings.preferences_pb` is already
  `http://192.168.8.18:1234/v1`, and the handset reached it directly (`curl` from the
  phone returned HTTP 200). The earlier note about a saved `:1235` endpoint described a
  different install or an older state, not this phone.
- **WizardLM answers through Aura's own client path, but not inside its timeout.**
  `LmStudioLiveServerTest` with `AURA_LMSTUDIO_MODEL=wizardlm-7b-uncensored` streamed
  eight partial deltas (`0`, `0`, `:`, …) and then Aura's own
  `Error(Timeout(seconds=120, service=LM Studio, endpoint=http://127.0.0.1:1234/v1))`.
  The same request, made directly against `/v1/chat/completions` with a 900 s client
  budget, completed normally: reply `00:00:00, I am ready to assist you.`, 37 prompt and
  16 completion tokens, `finish_reason: length`. So the format, the model identifier, the
  endpoint and the network are all correct; the binding constraint is the **120 s
  per-request cap on CPU-only inference**. LM Studio's own log reports
  `no usable GPU found` / `llama.cpp was compiled without support for GPU offload`, and a
  cold 7B load took 49 s before generation began. The hands-free path uses shorter caps
  than 120 s, so a 7B turn on this PC cannot complete by voice either.
- **Qwen through Aura's client.** `qwen3:1.7b` via `OllamaLiveServerTest`
  (`AURA_OLLAMA_LIVE=http://127.0.0.1:11434`) passed its discovery and two-turn checks in
  the same run in which the LM Studio test failed. `qwen3:4b-q4_K_M` was not exercised;
  a re-run of the LM Studio test with its default `qwen/qwen3.5-2b` also failed in that
  window and the cause was not diagnosed before the run ended.

### Regression

- Full `:app:testDebugUnitTest`, offline, single worker: BUILD SUCCESSFUL,
  **231 suites / 1204 tests / 0 failures / 0 errors / 2 skipped**. The two skips are the
  env-gated live-server tests (`LmStudioLiveServerTest`, `OllamaLiveServerTest`), which
  are exercised separately as above and are not part of the offline total.
- Focused watchdog run: `WatchdogPolicyTest` + `EmergencyStopPhraseTest`, 2 suites /
  11 tests / 0 failures.

### Still open after this phase

- **No installation and no hardware test.** The device pass for `STOP KULTURE AURA`
  (quiet standby, active listening, while speaking, typed, after force-stop, latch
  persistence, Settings-only clear, and the Vosk transcript for each spoken attempt) is
  waiting on approval of the APK above. The handset was asleep for every adb check.
- **Tailscale is still inactive.** `com.tailscale.ipn` is installed, `MainActivity`
  resolves, but no VPN tunnel exists and the node stays `offline, last seen 12d ago`.
  Launching the app and broadcasting `com.tailscale.ipn.CONNECT_VPN` did not bring it up
  (the service rejects the broadcast: "Requires permission not exported from uid 10344"),
  and the screen is asleep, so the owner must unlock the phone and tap Connect.
- **The 120 s cap versus CPU-only 7B is a product decision**, not a bug: raise the local
  text/voice caps, keep WizardLM for text only, or prefer a smaller model for voice.
- **The watchdog needs its own device test** (freeze the main thread, expect one halt and
  one notification) and a process-death backstop if it is to be called independent.

## Review of the standby stop: guard order, one halt path, smaller tests — 2026-12-06

A second pass over the quiet-standby change found the guard one route too low and two test cases
asserting things the pipeline does not do. The latch and the matcher are unchanged.

- **The guard sat below the wake-acknowledgement route, not above it.** `onResult` returned from the
  acknowledgement branch before reaching the phrase check, so during "Standing by. Go ahead." the
  phrase only stopped Aura indirectly: it became a `pendingWakeAcknowledgementCommandPrefix`, and the
  stop then depended on that job's `finally` starting a capture and on the prefix surviving
  `HandsFreeTranscriptMerger`. That is the pattern the direct latch exists to remove. The order is now
  echo filters → latch → acknowledgement → backchannel/barge-in/session. The latch stays below the two
  echo filters on purpose, so Aura's own speech can never stop it by reading the phrase back.
- **One halt routine.** `haltForEmergencyStop()` (log, `engage()`, `stopForEmergencyStop()`) is shared
  by the listener and `handleCommand`; the two copies could have drifted apart, which is the failure a
  "single path" claim is supposed to rule out.
- **A wake-prefixed phrase is not a near miss.** `WakePhraseSession` strips "yo yo yo" and
  `handleCommand` matches the remainder, so "yo yo yo stop culture aura" **does** stop Aura. The old
  test listed it among utterances that must not stop, which was true of the raw matcher and wrong
  about the app; the case is gone and the checklist is corrected.
- **Tests: 7 → 5 functions, 33 → 15 cases, no rule lost.** Dropped `writtenTextKeepsTheOwnersSpellingOnly`
  (both assertions already sit in the exact-match and written-reject lists) and
  `theOwnerSpellingIsRecordedWithAK` (asserted `PHRASE` against its own literal; the exact-match test
  already pins the K). Merged the old written-misspelling and typed-C tests into
  `writtenTextRejectsTheRecogniserSpellingAndFragments`, and cut duplicate normalisation variants,
  `""` beside `"   "`, three of four longer sentences and the prefixed spoken forms. Kept: exact
  match, the K-only written rule, one word before and one after, the recogniser spelling (C and K),
  and one plausible wrong middle word ("stop colour aura").

**Verification (automated only).** Focused `:app:testDebugUnitTest` over `EmergencyStopPhraseTest`,
`EmergencyStopControllerTest`, `AgentOrchestratorEmergencyStopTest` and `com.aura.ai.voice.wake.*` →
BUILD SUCCESSFUL in 5m59s, `EXIT=0`, **10 suites / 81 tests / 0 failures / 0 errors / 0 skipped**
(`/tmp/aura_guard_review_test.log`, counts from the result XMLs); `:app:compileDebugKotlin` passed
with the reordered listener. No APK was built or installed: the new order, and the stop inside the
acknowledgement window, still need the device pass in `NEXT_STEPS.md` item 1.

## Quiet-standby `STOP KULTURE AURA`, with no wake phrase — 2026-12-06

The stop only fired once a command was already being handled. `handleCommand` checked the phrase, but
quiet standby never reaches `handleCommand`, because the Vosk listener discards every final
transcript that does not contain the wake phrase. On the phone's default mode — hands-free standby —
saying "stop kulture aura" therefore did nothing. That hole is closed here.

- **`WakeWordService.WakeListener.onResult`** now checks the phrase after the two echo filters and
  **before** the acknowledgement, backchannel, barge-in and session routes. Quiet standby, an open
  command window and a live reply all halt through one path: latch, then `stopForEmergencyStop()`
  (cancel command/capture/acknowledgement jobs, stop the recogniser and speech, INACTIVE, self-stop).
  Vosk ranks alternatives, so every alternative is tested, not only the first transcript.
- **A recogniser cannot spell the owner's coined word.** The bundled `vosk-model-small-en-us-0.15`
  graph contains `culture` (38 occurrences) and `aura` (20) but **zero** occurrences of `kulture`
  (checked with `grep -a -r -i -c` over the whole model directory: no file contains it), so standby
  recognition can only ever emit
  "stop culture aura" for the spoken phrase. `matchesSpoken` accepts that one spelling for the coined
  middle word and nothing else: no extra words, no fragments, no "stop culture aura now", no
  "please stop culture aura". A wake-prefixed "yo yo yo stop culture aura" is a real stop, not a near
  miss: the session strips the wake words and the command path matches the remainder. No model was
  downloaded, modified or replaced; the tolerance lives in the matcher.
- **Written text stays strict.** `matches` — the `AgentOrchestrator` pre-model guard for typed and
  chat-dictated text — still accepts only `KULTURE`, so a written request that merely mentions
  "stop culture aura" reaches the model as an ordinary question. `handleCommand` (spoken platform
  capture) now uses `matchesSpoken` like the standby listener, so the spoken stop behaves the same in
  every voice state.
- **Decision (reviewed the same day): the spoken tolerance stays.** `kulture` is absent from every file
  of the bundled model (`graph/Gr.fst` included), so an exact-only spoken match could never fire on the
  shipped model and the hole this section closes would reopen. A safety stop that cannot fire is worse
  than one that fires on a three-word coined sequence — especially as a false stop is recoverable in
  Settings while a missed stop is not. Protection stays structural rather than lexical: `matchesSpoken`
  still demands whole-utterance equality after normalising case, punctuation and spacing, so no extra
  words, no fragments and no ordinary sentence triggers it. The cost is exactly one newly accepted
  string: a bare spoken "stop culture aura" now stops Aura, where the audit section below used to list
  it as harmless — that line described the written matcher and is corrected there. Reversing the
  decision is one line: `SPOKEN_PHRASES` back to `setOf(NORMALIZED_PHRASE)`.
- Tests added: `theOfflineRecogniserSpellingOfTheCoinedWordStillStopsAura`,
  `aRecognisedNearMissOrLongerSentenceStillDoesNotStopAura`, `writtenTextKeepsTheOwnersSpellingOnly`.

**Verification (automated only).** Focused Gradle run — `EmergencyStopPhraseTest`,
`EmergencyStopControllerTest`, `AgentOrchestratorEmergencyStopTest` and `com.aura.ai.voice.wake.*` —
BUILD SUCCESSFUL in 9m39s: **10 suites / 83 tests / 0 failures / 0 errors / 0 skipped**, counted from
the result XMLs. This proves the matcher and the surrounding wake policies, not the listener wiring;
no APK was built or installed and no microphone was opened on the phone. The standby stop is
therefore **not** device-verified, and the exact spelling the handset's Vosk prints for "kulture"
still needs one live check.

Re-run after the decision and the test rename (`writtenMisspellingsAndPartialPhrasesDoNotStopAura`):
the three emergency-stop classes — **3 suites / 14 tests / 0 failures / 0 errors / 0 skipped**,
BUILD SUCCESSFUL, `EXIT=0` (`/tmp/aura_decision_test.log`, counts from the result XMLs). No source
file other than the test's method name changed, so the matcher's behaviour is the one already tested.

## Complete technical audit, progress scorecard, and the `STOP KULTURE AURA` emergency stop — 2026-12-06

Branch `feature/desktop-app`, HEAD `e790e09`, remote `origin` =
`https://github.com/ferreiraeshawn8209-app/aura-ai.git`, 184 uncommitted entries before this session
(96 modified, 88 untracked). The historical commit `36dad96` exists in this history ("Stop a Setup
model pull when the screen is left…"). No branch was created and nothing was pushed.

**What this session actually ran.** The full existing unit suite first, then the new emergency-stop
tests. Live read-only checks of the PC services and the attached phone. No APK was installed, no
model was pulled or deleted, no app data was touched, no ElevenLabs or cloud request was made (both
would spend the owner's credits and one would expose a key).

### Verified state, from the machine rather than the documents

- **Device is attached again.** `adb devices` lists `CRT-NX1` (Honor, Android 15). `com.aura.ai.debug`
  v1.0.0 is installed (`lastUpdateTime 2026-11-21`), so **the installed build predates this
  session's work**; `WakeWordService` is currently running as a foreground microphone service.
  **No `com.aura.ai` (release) and no separate T1000 package is installed** — the "two installations"
  in the brief is one installation on this phone.
- **Ollama on this PC is live** (`127.0.0.1:11434`) and lists exactly the required models:
  `wizardlm-uncensored:7b-q4_k_m` (4,081,010,285 B), `qwen3:1.7b`, `qwen3:4b-q4_K_M`.
- **LM Studio is live on port 1234, not 1235**: `GET /v1/models` returns `wizardlm-7b-uncensored`,
  `qwen3-8b-jailbroken`, `qwen/qwen3.6-27b`, `qwen/qwen3.5-2b`, `qwen/qwen3.5-9b` and an embedding
  model. Nothing listens on `:1235`, which is the owner's saved LM Studio endpoint
  (`http://100.119.117.56:1235/v1`). **The LM Studio route is therefore broken by configuration, not
  code** — `LmStudioRepository`, the endpoint policy and the fallback router are present and
  unit-tested. Fixing it is a saved-settings change on the phone (owner action) or a deliberate
  default change; neither was made here.
- **Tailscale: PC online, phone offline.** `tailscale status` shows `beatk 100.119.117.56` and
  `huawei 100.79.97.20 android offline, last seen 12d ago`. So the tailnet path the LM Studio
  endpoint depends on cannot work right now, and phone→PC must currently be the LAN address.
- **Qwen-by-default is already fixed in the working tree.** `PreferredLocalModel.TAG` is
  `wizardlm-uncensored:7b-q4_k_m`, `SettingsRepository.DEFAULT_OLLAMA_MODEL` uses it, and
  `OllamaModelSelectionPolicy.resolve` prefers it when nothing was saved while still honouring an
  explicit saved choice (including the short alias `qwen3:4b` → `qwen3:4b-q4_K_M`). Covered by
  `T1000SettingsDefaultsTest`, `OllamaSettingsDiscoveryPolicyTest`, `ChatViewModelTest`.
- **No watchdog exists.** A case-insensitive search for `watchdog` across Kotlin sources returns
  nothing. There is no external process that can stop Aura if the app itself misbehaves.

### Scorecard (verified against the tree and the machine, 2026-12-06)

Statuses: COMPLETE / PARTIALLY COMPLETE / NEEDS TESTING / BROKEN / NOT STARTED. "Unit-tested" always
means the JVM suite, never a device run.

| # | Component | Status | Evidence | Outstanding work |
|---|---|---|---|---|
| 1 | Core Aura application | PARTIALLY COMPLETE | 325 main / 228 test Kotlin files, Compose single module, `com.aura.ai`, 1186 JVM tests pass | Installed APK is older than the tree; UI and voice acceptance unrun |
| 2 | T1000 integration | PARTIALLY COMPLETE | T1000 naming, persona and tools live inside the same app; no separate T1000 package on the phone | Decide whether T1000 is a label or a build; do not uninstall anything |
| 3 | Android installation | COMPLETE (old build) / NEEDS TESTING (current tree) | `versionName 1.0.0`, installed 2026-11-21, foreground mic service running | Owner approval for the exact APK before installing today's build |
| 4 | PC integration | PARTIALLY COMPLETE | `WindowsDesktopAgentClient`, pairing, port 3002, private-address policy; unit-tested | Live pairing not exercised this session |
| 5 | LM Studio connection | BROKEN (config) | LM Studio serves `:1234`; saved endpoint is `:1235`; nothing on `:1235` | Point Aura at the port that is actually open (owner decision) |
| 6 | WizardLM availability | COMPLETE | Ollama lists `wizardlm-uncensored:7b-q4_k_m`; LM Studio lists `wizardlm-7b-uncensored` | None |
| 7 | Qwen model integration | COMPLETE | `qwen3:1.7b`, `qwen3:4b-q4_K_M` listed; alias + explicit selection policies tested | None |
| 8 | Model selection and switching | COMPLETE (code) / NEEDS TESTING (device) | `AutomaticRoutePriorityPolicy` local-first; WizardLM preferred; explicit choice wins | One device run switching WizardLM → Qwen → back |
| 9 | Local AI inference | NEEDS TESTING | Server and models verified live; last recorded phone completion was November | One phone-originated chat against WizardLM on the current build |
| 10 | Cloud AI fallback | PARTIALLY COMPLETE | `ProviderChatRouter`, fallback policy, cooldown, hosted-cost warning, discard-partial; unit-tested | Live key check and a forced-failure run; never print keys |
| 11 | Voice recognition | PARTIALLY COMPLETE | On-device → platform → Vosk fallback, language resolution, timeout policy; unit-tested | Microphone run on the phone |
| 12 | Speech generation | PARTIALLY COMPLETE | `Speaker` native TTS + ElevenLabs, streaming segmenter, queueing | Audible check on the phone |
| 13 | ElevenLabs integration | PARTIALLY COMPLETE | Service, voice design, selection policies; mocked-HTTP tests | One live synthesis (costs credits — needs owner go-ahead) |
| 14 | Wake phrase detection | COMPLETE (code) / NEEDS TESTING (device) | `WakePhraseMatcher` "yo, yo, yo" incl. splits and variants; many tests; service running now | Say the phrase on the phone |
| 15 | Continuous listening | PARTIALLY COMPLETE | Foreground service, wake lock, conversation session, idle/sleep commands | Screen-off behaviour unverified |
| 16 | Conversation interruption | PARTIALLY COMPLETE | Barge-in policy, echo matcher, AEC, backchannel filter; unit-tested | Latency and false-trigger rate unmeasured |
| 17 | Spoken acknowledgement | COMPLETE (code) | "I'll be back" before actions (`acknowledgeBeforeAction`); wake ack "Standing by. Go ahead." | Audible check |
| 18 | Short-term memory | PARTIALLY COMPLETE | `messages` table; history truncated to 8 turns (text) / 4 (voice), never summarised | Summarisation for long conversations |
| 19 | Long-term memory | PARTIALLY COMPLETE | Room `memory` table with category/importance; writes only via explicit teaching or the `remember` tool | Dedupe, expiry, temporary vs durable split |
| 20 | Memory retrieval | PARTIALLY COMPLETE | `getRelevantMemories` orders by importance; `recall` is `LIKE` + importance | Relevance-ranked recall |
| 21 | Memory persistence | PARTIALLY COMPLETE | Room schema v12 with migrations; survives restarts by construction | A restart test on the phone with a taught fact |
| 22 | Reasoning and planning | PARTIALLY COMPLETE | UNDERSTAND → PLAN → EXECUTE → VERIFY → LEARN, verifier, retries, tool registry | Live multi-step task run |
| 23 | Initiative and task management | PARTIALLY COMPLETE | Autonomous objectives/missions DAOs, WorkManager research | No conversational initiative; live autonomy unverified |
| 24 | Tailscale connectivity | BROKEN (currently) | PC node online; Android node offline 12 days; code accepts 100.64/10 | Bring the phone onto the tailnet, or use the LAN |
| 25 | Background operation | PARTIALLY COMPLETE | Foreground mic service verified running; Hilt worker factory | Doze/battery behaviour unverified |
| 26 | Startup and recovery | PARTIALLY COMPLETE | Boot receiver posts a resume notification (Android forbids mic start at boot); retry/backoff policies | Restart acceptance |
| 27 | External watchdog | NOT STARTED | No watchdog symbol anywhere | Out-of-app supervisor, owner-approved |
| 28 | Emergency shutdown | PARTIALLY COMPLETE (new, this session) | `EmergencyStopPhrase` + `EmergencyStopController` + orchestrator/service/boot interception + Settings clear; unit tests below | Device test, and an external watchdog for a frozen app |
| 29 | Privacy and permissions | PARTIALLY COMPLETE | 14 permissions incl. `CALL_PHONE`, `SEND_SMS`, `READ_CONTACTS`, `CAMERA`, `QUERY_ALL_PACKAGES`; keys in encrypted storage | Permission review against actual use |
| 30 | Error handling | PARTIALLY COMPLETE | Provider fallback, cooldown, timeout policy, honest failure text | Failure-injection run |
| 31 | Full end-to-end testing | NOT STARTED | No E2E harness; this session's device checks were read-only `dumpsys` | Scripted end-to-end pass on the phone |

**Tally across the 31 areas: 3 COMPLETE, 23 PARTIALLY COMPLETE, 1 NEEDS TESTING, 2 BROKEN,
2 NOT STARTED** (areas split in the table were counted at their lower status).

**Completion estimate, with the weighting stated so it can be argued with:** COMPLETE = 1,
NEEDS TESTING = 0.6, PARTIALLY = 0.5, BROKEN = 0.15, NOT STARTED = 0 → (3 + 11.5 + 0.6 + 0.3) / 31 ≈
**50 % implemented**. Verified end-to-end is much lower, roughly **15–20 %**: only the PC model
availability, the installed build/foreground service and the unit suite have machine evidence behind
them, while wake phrase, speech, interruption, memory across restart, tailnet and cloud fallback have
no device run. The architecture and policy layer are genuinely in good shape and heavily unit-tested;
two integration points (LM Studio port, tailnet phone) are broken outside the code.

### Implemented this session: `STOP KULTURE AURA`

The phrase previously did not exist anywhere in the repository. It is now a deterministic latch:

- **`voice/EmergencyStopPhrase.kt`** — pure matcher. Exact whole-utterance match after normalising
  case, punctuation and whitespace, so "stop kulture", "kulture aura" and "please stop kulture aura"
  do **not** trigger it (accidental-activation protection). This statement covers written text only:
  the quiet-standby work later added `matchesSpoken`, which also accepts the recogniser's spelling
  "stop culture aura", because the bundled model cannot emit `kulture`. See the quiet-standby section
  at the top of this file and its decision note.
- **`voice/EmergencyStopController.kt`** — in-memory latch plus a persisted one
  (`emergency_stop_engaged`), stops speech and turns hands-free off; `clear()` is the owner-only
  recovery and has exactly one caller, the Settings button.
- **`AgentOrchestrator.runInternal`** — the phrase is checked before memory teaching, local routers,
  tools and any model call; while a latch is set, every request answers with the stop notice only.
  Text and voice share this path, so neither can reason around it.
- **`WakeWordService`** — checks the phrase at the top of `handleCommand` (before transcript merge),
  observes the latch, and on a stop cancels the command/recognition/acknowledgement jobs, stops the
  recogniser and speech, returns the state to INACTIVE and stops itself; startup refuses to listen
  while the latch is set.
- **`WakeWordBootReceiver`** — never offers to resume listening while the latch is set.
- **Settings → Behavior** — says the phrase, shows when the stop is engaged, and offers
  "Clear emergency stop".

Tests: `EmergencyStopPhraseTest`, `EmergencyStopControllerTest`,
`AgentOrchestratorEmergencyStopTest` (verifies the phrase is answered before any model/tool/router
runs, that an engaged latch wins over the local clock router, and that Aura's own path never writes
the latch back to false).

### Results (actual, this session)

- **Baseline before any change:** `:app:testDebugUnitTest` (whole suite, offline) → BUILD SUCCESSFUL
  in 2m43s; **227 suites / 1186 tests / 0 failures / 0 errors / 2 skipped**, counts read from the
  result XMLs. The two skips are the opt-in live Ollama/LM Studio server tests. The README's
  "667 tests / 159 reports" is stale.
- **Emergency stop:** `--tests "com.aura.ai.voice.EmergencyStop*" --tests
  "com.aura.ai.agent.AgentOrchestratorEmergencyStopTest"` → BUILD SUCCESSFUL in 3m48s;
  **11 tests / 0 failures / 0 errors** (4 phrase, 4 controller, 3 orchestrator).
- **Full regression after the change:** whole suite re-run → BUILD SUCCESSFUL in 2m07s;
  **230 suites / 1197 tests / 0 failures / 0 errors / 2 skipped** (the same two live-server skips).
  Against the 227 / 1186 baseline that is exactly +3 suites and +11 tests, with nothing else
  changed. An earlier attempt reported `java.io.EOFException` with a dead test worker: a Gradle
  worker left over from the runner restart was still running, not a test failure. Daemons were
  stopped, stale results removed, and the clean re-run above is the number to trust.
- **Live, read-only machine checks only:** Ollama tags and model sizes, LM Studio `/v1/models`,
  listening ports, `tailscale status`, `adb devices`, `dumpsys package com.aura.ai.debug`,
  `dumpsys activity services com.aura.ai.debug`.

### Defects the tests caught (fixed, not worked around)

- `EmergencyStopPhrase` computed `NORMALIZED_PHRASE` before the regexes it uses, so every emergency
  test failed with `ExceptionInInitializerError`. The object's declarations are now ordered correctly.
  This was a real crash in the shipped path, not a test artefact.
- `setEmergencyStopEngaged` was expression-bodied and therefore returned `Preferences` instead of
  `Unit`, which made the test stubs fail to compile; it is now a `Unit` block body.
- `android.util.Log` is not mocked in this project's JVM tests, so `EmergencyStopController` is now
  free of Android logging. Trade-off recorded: only the voice path writes an engagement log line; the
  text path's engagement is recorded by the persisted latch and by the answer itself.

### Not verified

- **No device test of the phrase.** The installed APK is the 2026-11-21 build, so today's code is not
  on the phone, and installing it needs the owner's approval for that exact APK. "Reliable shutdown"
  is therefore **not** claimed: the interceptor, latch, refusal and recovery paths are unit-tested
  only.
- No external watchdog exists, so a *frozen* Aura (as opposed to an Aura that reasons badly) can still
  only be stopped by Android, not by this code.

### Blockers

1. Installing this build needs owner approval of the exact APK (project rule).
2. The saved LM Studio endpoint (`:1235`) has nothing behind it; LM Studio is listening on `:1234`.
3. The Android tailnet node is offline (12 days), so the tailnet path cannot work until the phone is
   signed in.
4. No external watchdog and no end-to-end harness.

### Remaining work, in priority order

1. Owner-approved install of this build, then the device acceptance list: say the phrase → listening
   stops → text and voice both refuse → restart keeps the stop → Settings clears it.
2. Point the saved LM Studio settings at the live port (or confirm the intended one) and run one
   conversation through WizardLM, then switch to each Qwen model and back.
3. Cloud fallback with a real key: force a local failure, confirm exactly one reply, no duplicates and
   the provider named in the footer.
4. ElevenLabs live synthesis — spends the owner's credits, so it needs explicit approval first.
5. Memory: relevance-ranked recall, dedupe, in-place correction, temporary vs durable, summarised
   long history.
6. Conversational regime: neutral base identity plus an owner persona block and a reply-length band,
   replacing the hardcoded identity prose.
7. External watchdog, and a decision on autostart after reboot (Android currently requires one tap).
8. A scripted end-to-end device pass covering the twelve checklist scenarios in `VOICE_TESTS.md`.

**Exact next action:** ask the owner to approve installing this exact debug APK, then run item 1.
## Review of the voice change: two timers collapsed into one, and two turn-taking extras that fought the goal — 2026-12-06

Fresh-eyes review of the uncommitted cue silencer, end-of-turn timing and backchannel policy. Found
three defects and cut the scaffolding that was not doing work. No behaviour was claimed as verified
on a device; this is offline reasoning plus unit tests.

**Defects found.**

1. **The mute never survived the closing tone.** `silenceForRecognition()` armed a 2.5 s restore,
   and `awaitClose` armed a second 600 ms grace. In any turn longer than ~1.9 s the first timer
   fired while the recognizer was still listening, so the grace path was already a no-op when
   recognition ended — the "keep the stop tone silent" comment described something the code did not
   do. Collapsed to **one** timer (`SILENCE_WINDOW_MS = 2000`) that runs from the moment muting
   starts, and `restoreNow()` on every exit path (Vosk handover, `awaitClose`). The window is now a
   real bound rather than a race, and the honest scope is the start chime, which is the one that was
   diagnosed.
2. **The turn-taking extras were ordered backwards.** `EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS`
   was set to 3200 ms against 1400 ms for `..._COMPLETE_...`. "Possibly complete" is the *shorter*
   threshold in the platform's model — it can finalize a turn early — so 3200 ms could never take
   effect and the tuned behaviour was just 1400 ms. Sending 2500 ms for complete silence only is now
   the whole policy.
3. **The minimum utterance could swallow a real answer.** `EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS = 1500`
   discards utterances shorter than itself, i.e. exactly a fast "yes", "no" or "stop" — the answers
   a companion asks for most. Its stated benefit (a cough is not a command) is already covered by
   the echo filter and by empty-transcript handling. Removed.

**Cut as not earning its place.** `VoiceCueAudioPolicy.shouldSilence()` (a pure negation, called
once), `CUES_ENABLED_BY_DEFAULT` (a constant for `false` that also dragged a voice import into
`SettingsRepository`), `STOP_TONE_GRACE_MS` and `restoreSoon(delayMs)`, `SpeechTurnTakingPolicy.EndOfTurn`
plus `endOfTurn()` (a data class that existed only for tests, used by no production caller), the
`"k"` token in the backchannel word list (not a speech token), three `PHRASES` entries already
implied by the all-words rule ("oh ok", "oh okay", "mm hmm") and a redundant `word.length >= 1`
check.

**Can muting strand the phone's volume?** Within the process, no: every recognition exit path calls
`restoreNow()`, and the single 2 s timer restores even if the flow is abandoned, the recognizer
stalls or every callback is lost; a failed `postDelayed` restores synchronously instead. If the
volume was already 0 the stream is not touched, so nothing is ever restored to zero, and a level the
user changed while muted wins over the saved one. `STREAM_ALARM` is untouched, so alarms still ring;
notification and key sounds are muted for at most 2 s. **Residual risk, stated rather than fixed:**
process death inside the 2 s window leaves `STREAM_SYSTEM` at 0 with no persisted record, and the
hardware volume keys act on the media stream, so recovery is Settings → Sound. Persisting a
pre-mute record to recover on next start was rejected as disproportionate to a 2 s window.

**Verification.** `:app:testDebugUnitTest --tests "com.aura.ai.voice.*" --offline` →
BUILD SUCCESSFUL in 10m 18s, EXIT=0; **49 suites / 263 tests / 0 failures / 0 errors / 0 skipped**
(counts read from `android/app/build/test-results/testDebugUnitTest/*.xml`, `voice-cue-review-tests.log`).
`SpeechTurnTakingPolicyTest` 5 (was 4), `VoiceBackchannelPolicyTest` 6 (was 5),
`VoiceCueAudioPolicyTest` 4 (the opt-in tautology replaced by a bound on the mute window),
`WakeWordBargeInPolicyTest` 11 / 14 unchanged.

**Still not verified — no device.** Whether the mute is audible or not, whether the phone's
recognizer honours a 2500 ms complete-silence extra, and every barge-in rate remain unmeasured;
nothing was installed and no microphone ran.

**Files.** Modified: `voice/VoiceCueAudioPolicy.kt`, `voice/RecognitionCueSilencer.kt`,
`voice/SpeechTurnTakingPolicy.kt`, `voice/VoiceBackchannelPolicy.kt`, `voice/SpeechToText.kt`,
`data/settings/SettingsRepository.kt`, `test/.../voice/VoiceCueAudioPolicyTest.kt`,
`test/.../voice/SpeechTurnTakingPolicyTest.kt`, `test/.../voice/VoiceBackchannelPolicyTest.kt`,
`VOICE_TESTS.md`.

## Audit: Aura's conversation, memory and personality layers — and the emergency phrase is absent — 2026-12-06

**No code changed. This task was inspection only**, and no test run is claimed for it. Branch
`feature/desktop-app`, HEAD `e790e09`, 184 uncommitted entries (the pre-existing dirty tree plus
this session's voice work) left intact. The only file written here is this handover.

**Conversation.** Ordinary chat has one path: `AgentOrchestrator.isOrdinaryConversation` →
`AgentPrompts.quickReply` (text) / `voiceQuickReply` (voice), one streamed model call. Everything
else takes the five-phase planner (understand → plan → execute → verify → learn), which is why a
casual sentence is sometimes answered by a task agent: routing is a keyword regex
(`AgentOrchestrator.kt:615-633`), so "my friend calls me every day" or "what's the latest on that"
leaves the chat shortcut. History is thin and truncated, never summarised: text keeps 12 turns in
the ViewModel then sends `takeLast(8)` at 800 chars each; voice keeps 4 turns and sends
`takeLast(4)` at 400 chars. Replies are capped at `maxOutputTokens = 80` in voice and `128` in text
with `numCtx` 2048/4096, so a spoken answer is structurally about two sentences.

**Identity is hardcoded.** `AgentPrompts.identity()` (lines 14-28) fixes the "personality" in prose:
"capable, concise, and honest", military wording ("Affirmative", "Copy that", "Standing by", NATO
alphabet), the "I'll be back" acknowledgement, and an occasional "Hasta la vista, baby" sign-off.
This is exactly the fully-developed personality the owner's brief says not to hardcode, and it
works against a warm everyday companion. There is no tone, humour, interest or preference state
anywhere: searching the main source for personality/journal/reflection returns nothing.

**Memory.** Room table `memory` (type, content, importance 1-10, timestamps, metadata JSON), DAO,
repository, a Memory screen, and `MemoryRepositoryTest`/`ConversationMemoryTest`. Writes happen
only from an explicit "remember that …" (`MemoryTeachingCommand`) or the agent-initiated `remember`
tool. Reads for ordinary conversation are `getRelevantMemories(4|8)` →
`ORDER BY importance DESC, updatedTimestamp DESC` — **not relevance**, so once more than eight
memories exist the answer to "what music do I like?" can miss the row that matters entirely. Only
the planner path uses `recall(request)` (`LIKE %query%`). There is no dedupe (`remember()` always
inserts, so teaching the same fact twice stores it twice), no access tracking
(`accessCount` is hardcoded to 1), no expiry (`deleteMemoriesOlderThan` is never called), and no
in-conversation correction: `updateMemory` is reachable only from the Memory screen, so "actually
it's X" leaves the old and new fact to be injected together. Temporary and long-term information
share one table with no rule separating them.

**Voice.** Unchanged here: Vosk standby → platform command capture, streamed tokens → segmenter →
queued TTS, barge-in with echo matching and AEC, ElevenLabs and native TTS preserved. The chime,
turn-taking and backchannel work is uncommitted in this tree.

**Initiative and reflection.** None in conversation: Aura answers, it does not volunteer. The
`autonomy`/`SelfDevelopmentLedger` machinery is task-oriented and does not feed conversation.

**Emergency shutdown — not implemented.** A repo-wide case-insensitive search for the exact phrase
`STOP KULTURE AURA` returns zero matches (every "Kulture" hit is BeatKulture). There is no kill
switch, no pre-LLM phrase interceptor, and no panic handler; `Speaker.shutdown()` and
`SpeechRecognizer` teardown are the only "shutdown" symbols. **Do not describe the mechanism as
operational.** The phrase currently reaches the model like any other sentence.

**Recommended first improvement: implement `STOP KULTURE AURA` as an owner-controlled interceptor.**
It is the only stated requirement that does not exist at all, it is small (a pure matcher plus two
call sites — the text send path and the Vosk/wake final-result path, ahead of `MemoryTeachingCommand`
and the model router), it needs no schema change, and it can be proven offline with unit tests plus
a fake voice host. `T1000_SCHEMA_VERSION` is 12 and `T1000_MIGRATIONS` lives in
`di/DatabaseModule.kt`, so a later journal table follows the existing `Migration(12, 13)` pattern.

**Then, in order:** (1) conversational regime — replace the fixed identity prose with a neutral base
plus an owner-editable persona block and a reply-length band, which also creates the slot the
learned personality later fills; (2) memory recall by relevance with dedupe and in-conversation
correction; (3) the developmental journal on schema 13; (4) history summarisation for long
conversations; (5) conversational initiative, gated so no external action runs without permission.

## Hands-free conversation is now silent, patient, and interruptible by a person rather than a chime — 2026-12-06

Diagnosis came first. No Aura code produces a tone: `ToneGenerator`, `SoundPool`, `RingtoneManager`,
`MediaActionSound` and `R.raw` are unused, and the foreground notification is `.setSilent(true)`.
The beep came from Android itself. Wake standby (Vosk + `AudioRecord`) is silent, but every
hands-free turn hands command capture to `SpeechToText.listen()` → `SpeechRecognizer`, and the
platform speech service plays a short start/stop chime on the system stream (the media stream on
newer versions). Aura therefore chimed once per conversational turn — precisely where a natural
conversation needs no prompt at all.

**Change.**

- **Cue suppression.** `RecognitionCueSilencer` mutes `STREAM_SYSTEM`, plus `STREAM_MUSIC` only
  when nothing is playing, for the window in which the recognizer opens, and restores the exact
  level it saved — unless the level changed meanwhile, in which case the newer choice wins.
  `VoiceCueAudioPolicy` holds those rules as pure functions. Every failure path is non-fatal: if the
  phone refuses the volume write, Aura keeps listening and only the tone remains. (Window length and
  the single restore timer were revised by the review entry above.)
- **Configurable, off by default.** `speechCueSoundsEnabled` (DataStore key
  `speech_cue_sounds_enabled`, default false) with Settings → Behavior → "Listening sound cues".
  State stays visible instead, on the existing status line: Listening · Working on your request ·
  Aura is speaking, you can interrupt · Aura paused, go ahead.
- **Turn-taking.** `SpeechTurnTakingPolicy` supplies the end-of-turn window Android's recognizer
  accepts as an intent extra, so a one-second pause no longer ends the sentence. The outer speech
  timeout went 18 s → 30 s so a long utterance with thinking pauses still fits inside one turn.
  Vosk's own endpointing on the standby path is untouched. (The extras were revised by the review
  entry above: the first cut sent three, two of which worked against the goal.)
- **Backchannels.** `VoiceBackchannelPolicy` (pure, deliberately narrow) treats "yeah / okay /
  mm-hmm / got it" as conversational noise: `WakeWordBargeInPolicy` no longer pauses playback on a
  partial that can only become a backchannel, and `WakeWordService` ignores a finalised
  backchannel instead of cancelling the reply. "yeah play some jazz" still interrupts on the first
  stable request partial. Excluded on purpose: yes, no, sure, right — Aura may have just asked a
  question.
- **Left alone.** WizardLM/PC routing, LM Studio, cloud fallback, ElevenLabs, the wake phrase and
  its spoken acknowledgement ("Standing by. Go ahead."), AEC attachment, `SpeechEchoMatcher`, and
  the streaming segmenter.

**Streaming was already real.** Tokens reach `VoiceSpeechSegmenter` while the model is still
generating, and ready segments are queued to `speaker.speakAndWait(queue = true)` so Android TTS
plays them back-to-back with `QUEUE_ADD`. What remains are provider limits, not Aura's: Ollama and
LM Studio stream tokens; ElevenLabs synthesizes one file per completed segment, so its first sound
waits for the first segment rather than the whole answer.

**Results (actual).** `:app:testDebugUnitTest --tests "com.aura.ai.voice.*" --offline` →
BUILD SUCCESSFUL in 3m 33s, EXIT=0; **49 suites / 261 tests / 0 failures / 0 errors / 0 skipped**
(`voice-cue-tests.log`). New or extended: `VoiceCueAudioPolicyTest` 4,
`SpeechTurnTakingPolicyTest` 4, `VoiceBackchannelPolicyTest` 5, `WakeWordBargeInPolicyTest` 11 in
`com.aura.ai.voice` (3 backchannel cases added; the separate 14-test variant in
`com.aura.ai.voice.wake` was not touched), `SpeechRecognitionTimeoutPolicyTest` 6 (now asserts the
30 s bound).

**Not verified — no device, no microphone.** Nothing was installed and no recognizer ran, so the
audible effect of the mute window, the Honour build's willingness to honour the silence extras,
real barge-in latency, and false-interruption rates are all unmeasured. Timing log lines exist
(`First voice answer token arrived after … ms`, `Voice reply playback completed`) but no live run
has been captured.

**Files.** New: `voice/VoiceCueAudioPolicy.kt`, `voice/RecognitionCueSilencer.kt`,
`voice/SpeechTurnTakingPolicy.kt`, `voice/VoiceBackchannelPolicy.kt`, plus four test files.
Modified: `voice/SpeechToText.kt`, `voice/SpeechRecognitionTimeoutPolicy.kt`,
`voice/wake/WakeWordBargeInPolicy.kt`, `voice/WakeWordService.kt`,
`data/settings/SettingsRepository.kt`, `ui/settings/SettingsViewModel.kt`,
`ui/settings/SettingsScreen.kt`, `VOICE_TESTS.md`.

## Evidence reuse is now proven where it decides: a moved base and an unreadable file — 2026-12-06

The reuse rule itself shipped earlier (`0e23ff1` full reuse, `60ebd2f` four-read reuse,
`1da2f14` the documented limit), and its policy tests covered unchanged/changed commit, missing
and stale evidence. Two branches of `AutonomousMissionRepository.inspectForRetry` had no
repository-level test, and both are the "invalid or incomplete evidence" cases the rule turns on:
the `CheckBase` mismatch (a **pinned** run whose default branch moved) and
`complete = baseCommit != null && unreadable.isEmpty()` (a pass that could not read one of its
four files). A moved base was only tested for the pin-blocked `CheckBaseReadsOnly` path, and an
unreadable file was not scriptable at all.

**Change — tests and their harness only. No production file was touched.**

- `ScriptedCoding` gained `baseCommit`, separate from `commit`: the default branch head the
  inspection reads is now its own scripted value, so a test can move the base without moving the
  review branch. Two existing tests were corrected to say what they really simulate —
  `aRetryOfARunThatStoppedBeforePinningStillReadsWhenTheBaseHeadMoved` now moves `baseCommit`, and
  `aChangedPinnedCommitRunsTheInspectionAgain` now asserts the base stayed at `CANDIDATE` while only
  the candidate moved (it previously passed only because one field drove both refs).
- `unreadablePath` makes one inspection path fail; `readFile` returns a 404 for it.
- `aPinnedRunWhoseBaseHeadMovedReadsTheWorkspaceAgainInsteadOfReusingIt`: commit unchanged, base
  moved → four fresh reads, no reuse row, **both** passes in the audit history, the refreshed row
  carrying "still pinned to …" plus "the base branch head is now …", evidence rewritten to the head
  actually read, run still BLOCKED.
- `anInspectionThatCouldNotReadAFileRecordsNoEvidenceAndIsRepeatedInFull`: one file unreadable → no
  evidence columns written and the summary names `not readable: TODO.md`; once readable the retry
  reads all four again and only then records evidence, still BLOCKED.

**Results (actual).** `:app:testDebugUnitTest --tests "com.aura.ai.autonomy.*" --offline` →
**BUILD SUCCESSFUL in 2m 24s, EXIT=0**; **16 suites / 138 tests / 0 failures / 0 errors /
0 skipped** (`android/app/build/logs/autonomy-inspection-reuse-tests.log`).
`AutonomousMissionRepositoryTest` went 16 → 18 tests and both new names are in its XML.

**Not verified:** no device or emulator, nothing installed; no live GitHub call (the repository is
scripted), so the reuse saving is still measured in read counts, not wall-clock API latency.

**Design delivered, not implemented:** `docs/AURA_SELF_DEV_WRITE_CAPABILITY.md` specifies the next
capability — a bounded write on an isolated `aura/self-dev-*` branch (path allow/deny lists, ≤ 5
files, size caps, expected-base hash, real-diff inspection, tests/build on the written commit,
content-based rollback verified by an empty diff, owner approval before any PR). No write code
exists yet and no merge/deploy path is proposed.

**Commit:** `ba12cab` on `feature/desktop-app`, pushed to `origin`.

## A run that stopped before pinning reuses only its four file reads — 2026-12-05

Reuse never applied to a run that blocked before pinning — where most retries happen. The cause
was double: `InspectionEvidencePolicy.decide` required a pinned commit, and
`DevelopmentGapInspection` recorded no evidence unless the candidate commit resolved, so a
pin-blocked pass left nothing to reuse. Every retry therefore re-read the workspace, although
nothing about a candidate branch being created moves the default branch head.

**Change.**

- `DevelopmentGapInspection` records its evidence whenever the four file reads completed (the
  repository and default branch head resolved, every inspection path read) and reports the
  candidate commit as nullable. `inspect(..., reuseReads = evidence)` skips the repository
  metadata, the base head and the four file reads, but resolves the candidate branch live, and
  reports a still-missing branch again as `UNVERIFIED_CANDIDATE`; `reused = true` keeps the retry
  from rewriting the evidence.
- `InspectionEvidencePolicy.Decision.CheckBaseReadsOnly` is the new decision for a run with no
  pinned commit: the four reads only, after `matchesBase` confirms the live base head. `CheckBase`
  (full reuse) still requires the run to be pinned to the recorded commit, so a pinned run whose
  evidence came from a pre-pin pass inspects again.
- **The plain limit.** "Reuse needs a pinned commit" is the rule for full reuse (`CheckBase`) only,
  and it does not exclude the blocked-at-pin case: that case is exactly what
  `CheckBaseReadsOnly` reuses. A pin-blocked retry therefore reuses **nothing but its four file
  reads** — the repository metadata, the base head and the candidate branch resolution are read
  again — so the saving is four reads of ~7, never the whole inspection and never any evidence
  about the candidate branch.
- `AutonomousMissionRepository` records read-only evidence for an unpinned run
  (`candidateCommit != null || pinned.isEmpty()`), reuses the reads only when `baseHead` matches,
  and never rewrites `inspectionRecordedAt` on a reuse, so repeated retries cannot extend the
  24-hour window or mask a moved base head.
- `recordInspection` takes `candidateCommit: String?` through `AutonomousWorkDao`,
  `SelfDevelopmentRunStore`, `SelfDevelopmentLedger` and the test `MemoryRunStore`. **No schema
  change**: `inspectionCommit` was already nullable, and null now means "the reads completed,
  the candidate branch did not exist".

**Measured (automated, CPU, offline).**

- `InspectionEvidencePolicyTest`: a pin-blocked run with recorded reads → `CheckBaseReadsOnly`,
  base match true and a different base false; read evidence missing or stale → inspect.
- `AutonomousMissionRepositoryTest` (real Room, real ledger, real repository):
  `aRetryOfARunThatStoppedBeforePinningSkipsTheFileReadsAndObservesTheBranchAgain` — approve with
  a missing candidate branch → BLOCKED, `candidateSha` null, evidence base recorded, candidate
  null, four reads; the retry keeps four reads, resolves the branch again (its own pin attempt
  plus the live inspection re-resolution), logs "reused its recorded read of 4 file(s)" and
  "could not be resolved", queues no second gap objective ("Observed gaps matched existing
  tasks"), and leaves `inspectionRecordedAt` and the run **BLOCKED**.
  `aRetryOfARunThatStoppedBeforePinningStillReadsWhenTheBaseHeadMoved` — moved base head → four
  new reads, the reason names the new head, and the evidence is rewritten to the head read.
- Full filter `:app:testDebugUnitTest --tests "com.aura.ai.autonomy.*" --tests "com.aura.ai.di.*"`
  → **BUILD SUCCESSFUL in 45s, EXIT=0**, fresh JUnit XML at 01:16 → **157 tests, 0 failures,
  0 errors, 0 skipped** (was 153). Two failures in the new tests were fixed at their cause, not
  asserted away: the repository test's scripted `resolveCommit` gated the default branch on
  `candidateResolves`, so a missing branch also made the base head unreadable (the script now
  resolves the two independently, as its comment already claimed), and a pin-blocked retry
  resolves the branch twice (pin attempt + inspection), not once.

**Not verified / limitations.**

- **No device or emulator** ran this and nothing was installed; Robolectric's SQLite only.
- Only the four file reads are reused: repository metadata, the base head and the candidate
  resolution are always read again on such a retry, so the saving is four reads of the ~7.
- The 24-hour bound and the exact base-head match are still the only staleness guards, so a
  force-push away and back within the window remains indistinguishable from an unchanged head.
- The decision is per objective: two objectives observing the same repository each read once.

## A retry reuses a completed inspection only when its evidence still describes the workspace — 2026-12-05

Next mission step, the cheaper offline capability. Every retry of a blocked run re-ran the whole
read-only inspection: repository metadata, the candidate branch resolution and four file reads on the
default branch — even when nothing had changed. Nothing recorded *what* the pass had observed, so
"the same objective" or "the same commit" was all that could be compared, and neither says anything
about the files, which live on the default branch.

**Change — evidence, not a cache.**

- `self_development_runs` gains `inspectionBaseCommit`, `inspectionCommit` and
  `inspectionRecordedAt` (all nullable). Schema **11 → 12**
  (`SelfDevelopmentRunMigration11To12`, three `ALTER … ADD COLUMN`, no backfill): an upgraded run
  records no evidence, so its retry inspects rather than reuses something never observed.
  `AutonomousWorkDao.recordInspection` writes only those three columns (`WHERE objectiveId`), so it
  cannot restart the run, change its status or overwrite a recorded result;
  `SelfDevelopmentRunStore` / `SelfDevelopmentLedger.recordInspection` delegate to it.
- `DevelopmentGapInspection` now resolves the default branch head it reads at (one extra read) and
  the candidate commit, and reports `baseCommit`, `candidateCommit`, `complete`, `reused` and
  `reason`. `complete` requires the repository, the base head, the candidate commit **and every
  inspection path** to have been read: a file it could not read might hold a marker now, so an
  incomplete pass is never evidence.
- New pure `autonomy/InspectionEvidencePolicy.kt` decides reuse: no run, no pinned commit, no
  recorded evidence, a **changed pinned commit**, a base branch that cannot be read, negative or
  older-than-`MAX_AGE_MS` (24 h) evidence each mean "inspect", for a stated reason. Otherwise it
  returns `CheckBase`, and `matchesBase` must find the live base head identical to the recorded one.
- `AutonomousMissionRepository.inspectForRetry` reads the live base head before reusing
  (`DevelopmentGapInspection.baseHead`), reuses only when it matches, and otherwise inspects with a
  reason that names both heads. A moved base branch is `inspect`, not reuse.
- Audit history is preserved: a fresh pass is logged as before, a reuse adds "Reused the recorded
  read-only inspection for this blocked objective." with the reason, and the earlier pass's line stays.
  Reuse replaces a read only — it never completes or verifies the run.

**Measured (automated, CPU, offline).**

- `InspectionEvidencePolicyTest` (5 pure tests): unchanged commit + fresh completed evidence →
  `CheckBase` and `matchesBase` true; changed pinned commit → inspect; missing run / unpinned run /
  no recorded inspection → inspect; stale (past `MAX_AGE_MS`) and future-recorded evidence →
  inspect; moved, blank or unreadable base head → `matchesBase` false.
- `AutonomousMissionRepositoryTest` (real Room, real ledger, real repository): a failing test run
  blocks with a pinned commit and records `inspectionCommit`/`inspectionBaseCommit`; the retry then
  repeats **no** `readFile` call, appends no second plan, logs the reuse with "still pinned to",
  keeps exactly one "inspection finished" line, and the run stays **BLOCKED**. A run whose pinned
  commit was changed re-reads all four paths, logs "pinned candidate commit changed" and stores
  evidence for the new commit. A pass whose base head could not be read records **no** evidence, and
  the retry inspects again and never becomes VERIFIED.
- Migration tests: `migration11To12AddsTheInspectionEvidenceWithoutRewritingStoredRuns` pins the three
  `ALTER`s (no `NOT NULL`, no `UPDATE`, no `DROP`); the chain is 11 steps ending at schema 12;
  `SelfDevelopmentRunMigrationTest` and `DatabaseMigrationSequenceTest` assert an upgraded run has
  null evidence.
- Full filter `:app:testDebugUnitTest --tests "com.aura.ai.autonomy.*" --tests "com.aura.ai.di.*"` →
  **BUILD SUCCESSFUL in 50s, EXIT=0**, fresh JUnit XML at 11:27 → **153 tests, 0 failures,
  0 errors, 0 skipped** (was 144). The first run of the new tests failed 4 times, each for a real
  reason that was fixed rather than asserted away: the scripted `readFile` echoed the path
  `docs/TODO.md` into its content and so produced a marker and an extra objective; the retry keeps the
  run's pinned commit, so "changed commit" is set up on the run row; and my "no fresh inspection line"
  assertion contradicted the required audit history, which keeps the first pass's line.

**Not verified / limitations.**

- **No device or emulator** ran a real 11 → 12 upgrade and nothing was installed; Robolectric's SQLite
  only.
- The reuse window (24 h) and the base-head check are the only staleness bounds. A base branch that
  advanced and was force-pushed back to the same commit within the window is indistinguishable from
  an unchanged one; a push to another branch is not inspected at all, by design.
- The decision is per objective: two objectives observing the same repository each inspect once.

## A retry of the same blocked observation replays its plan instead of copying it — 2026-12-05

Next mission step after the flag change. Every time a blocked self-development objective is
retried (`retryWithFreshVerification` or a fresh approval), `queueGapsFromBlockedRun` re-observes
the same branch, re-runs the read-only inspection, and appended an identical second copy of the
same plan to the durable log. The log grew by one entry per observation per retry, and the owner
was shown the same plan twice, for no new information.

**Change.**

- `SelfDevelopmentRunStore.recordedStageEntry(objectiveId, stage, detail)` is the new port read,
  implemented by `AutonomousWorkDao.recordedStageEntry` as one indexed `SELECT … WHERE
  objectiveId = :objectiveId AND stage = :stage AND detail = :detail ORDER BY createdAt DESC, id DESC
  LIMIT 1` (no schema change, no migration), and by the test `MemoryRunStore` mirroring it.
- `SelfDevelopmentLedger.recordProposalOnce(objectiveId, proposal)` renders the plan once,
  truncates it exactly as the stored detail is truncated, and appends it only when that exact detail
  is not already recorded. It returns false when it replayed instead of appending.
- `AutonomousMissionRepository.queueGapsFromBlockedRun` calls it, so a different observation (the
  run's own stop vs. what the inspection read) is still recorded as its own plan; only the identical
  one is replayed.

**Measured (automated, CPU, offline).**

- `aRetryOfTheSameBlockedObjectiveReplaysItsProposalInsteadOfAppendingAnother` (real Room, real
  ledger, real repository): approve a gap-derived objective with a missing candidate branch → run
  BLOCKED with plans recorded (the run's stop and the inspection's read are two distinct
  observations, so more than one plan is kept), retry with a fresh CI run → the count for that
  objective is **unchanged** and the dashboard still shows the recorded plan. Without the change the
  retry appended two more entries.
- Full filter `:app:testDebugUnitTest --tests "com.aura.ai.autonomy.*" --tests "com.aura.ai.di.*"` →
  **BUILD SUCCESSFUL in 1m 26s, EXIT=0**, fresh JUnit XML at 10:22 → **144 tests, 0 failures,
  0 errors, 0 skipped** (was 143; +1).
- A killed runner left a half-written ASM transform output, which made 82 tests fail with
  `NoClassDefFoundError: com.aura.ai.Hilt_T1000Application`; the regenerable
  `transform*ClassesWithAsm` directory was deleted and the task re-run without the build cache, then
  the failures were gone. No source, test assertion or build setting was relaxed for that.

**Not verified / limitations.**

- The dedupe compares the exact stored detail, not a structural diff of the observation: two
  observations that render the same plan are treated as the same one, which is the intent, and a
  genuinely changed observation always produces a different detail and is recorded.
- No device or emulator ran this, and nothing was installed.

## The loop guard reads a Boolean flag; the seed no longer carries provenance — 2026-12-05

The review of the stored provenance was acted on for two of its three findings. The third (the
shared `ObjectiveTableV10` rewind helper) was deliberately left unchanged.

**Change.**

- `ObjectiveOrigin` (`PLANNED | GAP`) and its `from()` parser are **gone**. `AutonomousObjectiveEntity`
  now has `gapDerived: Boolean = false` in the same last position, `@ColumnInfo(defaultValue = "0")`,
  so no constructor breaks.
- `MasterMissionPolicy.Seed.origin` is **gone** (and its `ObjectiveOrigin` import). The gap-derived
  classification is now set where the `Gap` is actually known: the objective insertion inside
  `queueDevelopmentGaps` passes `gapDerived = true`. The other five insert sites pass
  `gapDerived = false` explicitly, with a reason where it is not obvious.
- `DevelopmentProposalPolicy`: `isGapDerived(gapDerived: Boolean)`,
  `queuesFollowUp(gapDerived, gap)`, and the repository guard passes `objective.gapDerived`. No
  `ObjectiveOrigin` import and no `.name` conversion remains.
- Migration 10 → 11 is now `data/local/ObjectiveGapDerivedMigration10To11.kt` (file and class
  renamed): `ALTER TABLE autonomous_objectives ADD COLUMN gapDerived INTEGER NOT NULL DEFAULT 0`, then
  one backfill `UPDATE autonomous_objectives SET gapDerived = 1 WHERE sourceKey LIKE 'gap:%'`. The
  backfill is still the only place the legacy key format is read. `DEFAULT 0` stays because SQLite
  rejects a `NOT NULL` add without a default, and the entity default is the same `false`.
- Tests updated: `DevelopmentProposalPolicyTest` (flag-based guard, renamed
  `theLoopGuardReadsTheStoredFlagAndNeverTheSourceKey`), `AutonomousMissionRepositoryTest`
  (renamed `aBrandNewDatabaseStoresTheRightFlagForGapAndOwnerObjectives`, `PRAGMA table_info` now
  expects default `0`), `DatabaseMigrationTest` (exact `ALTER` + `UPDATE` SQL),
  `DatabaseMigrationSequenceTest` (import + three flag assertions), `SelfDevelopmentRunMigrationTest`,
  `CapabilityBaselineUpgradeTest`, and the `ObjectiveTableV10` KDoc.

**Measured (automated, CPU, offline).**

`./gradlew :app:testDebugUnitTest --tests "com.aura.ai.autonomy.*" --tests "com.aura.ai.di.*"` →
**BUILD SUCCESSFUL in 14m 35s, EXIT=0**; JUnit XML freshly written at 09:31 sums to **143 tests,
0 failures, 0 errors, 0 skipped**. `:app:compileDebugKotlin` and
`:app:compileDebugUnitTestKotlin` both succeeded in the same run (only the pre-existing
`FinanceViewModel` annotation-target warning and the Kotlin 1.9 deprecation warning appeared).
No assertion was skipped or weakened. The two assertions that are gone could no longer exist: the
`ObjectiveOrigin.from(...)` round-trips (the parser was removed as asked) and the `null` origin case
(the parameter is no longer nullable). A Boolean column cannot hold an unknown value, so nothing
silently tolerates one.

**Not verified / not done.**

- **No device or emulator upgraded a real database.** Robolectric's SQLite only; no APK was rebuilt or
  installed and the owner has not approved a digest.
- **Delivered as one commit**, not two: the Boolean flag is the storage the step-1 gap insertion
  writes, so a step-1-only commit would store the string `GAP` and be reverted by step 2. That is a
  non-compiling-or-throwaway intermediate, not an independently reviewable state; keeping one commit
  keeps every intermediate state buildable.
- Finding (c) — a single generic rewind helper shared by the three test files — is **unchanged** by
  request.

## The loop guard reads a stored provenance, not the objective's source key — 2026-12-05

The `UNVERIFIED_CANDIDATE` loop guard keyed off the objective's `sourceKey` starting with
`"gap:"`, which silently coupled `DevelopmentProposalPolicy` to a string format written by
`DevelopmentGapPolicy`. Renaming or reformatting that key would have quietly disabled the guard and
let a gap-derived objective queue its own missing branch again, forever.

**Change.**

- `AutonomousObjectiveEntity` gained `origin` (`ObjectiveOrigin.PLANNED | GAP`, persisted as a
  String, `@ColumnInfo(defaultValue = "'PLANNED'")`, appended last with a default so no existing
  constructor breaks). `ObjectiveOrigin.from(stored)` treats a null or unknown value as `PLANNED`.
  `T1000_SCHEMA_VERSION` is now **11**.
- New `data/local/ObjectiveOriginMigration10To11.kt`: `ALTER TABLE autonomous_objectives ADD COLUMN
  origin TEXT NOT NULL DEFAULT 'PLANNED'`, then one backfill
  `UPDATE … SET origin = 'GAP' WHERE sourceKey LIKE 'gap:%'`. That backfill is the **only** place
  the legacy key format is still read; it keeps every already-queued gap objective recognised after
  an upgrade, so none is queued a second time. It is registered in `DatabaseModule.T1000_MIGRATIONS`
  after 9 → 10, so the chain stays contiguous 1 → 11.
- `DevelopmentProposalPolicy`: `GAP_PREFIX` is **gone**; `isGapDerived(ObjectiveOrigin?)` and
  `queuesFollowUp(objectiveOrigin, gap)` now take the objective's stored provenance. A key that still
  reads like a legacy gap key decides nothing.
- The provenance is written where it is known: `MasterMissionPolicy.Seed` gained
  `origin: ObjectiveOrigin = ObjectiveOrigin.PLANNED` (appended last), `DevelopmentGapPolicy.Gap.toSeed()`
  sets `GAP`, and all four repository insert sites store `seed.origin.name`.
  `AutonomousMissionRepository.queueGapsFromBlockedRun` passes
  `ObjectiveOrigin.from(objective.origin)` to the guard.

**Measured (automated, CPU, offline).**

- `:app:testDebugUnitTest --tests "com.aura.ai.autonomy.*" --tests "com.aura.ai.di.*"` → first run
  **1 failure / 0 errors** in `CapabilityBaselineUpgradeTest` and **1 failure** in
  `SelfDevelopmentRunMigrationTest`: "A migration from 9 to 11 was required but not found", because
  those two tests register the migration chain by hand and still ended at 10.
- Fixed by registering `ObjectiveOriginMigration10To11()` there and, because Room always creates the
  *current* schema, by rewinding `autonomous_objectives` to its v10 shape first — otherwise the 10 → 11
  `ALTER` would hit a table that already has the column. The rewind is now one shared test helper,
  `data/local/ObjectiveTableV10.kt`, used by `DatabaseMigrationSequenceTest`,
  `SelfDevelopmentRunMigrationTest` and `CapabilityBaselineUpgradeTest`; the sequence test's own
  5/6/7/8 starts use it too.
- Rerun → **BUILD SUCCESSFUL in 1m 14s**, fresh JUnit XML **142 tests, 0 failures, 0 errors,
  0 skipped** (was 139; +1 real-Room repository test that a queued gap stores `GAP`, +1 policy test
  that the guard reads the stored origin and not the key, +1 migration test for the 10 → 11 SQL).
- New tests: `aQueuedDevelopmentGapStoresItsProvenanceOnTheObjective` (real Room: `origin == GAP`,
  re-observing the same gap still deduplicates to 0), `theLoopGuardReadsTheStoredOriginAndNeverTheSourceKey`
  (a legacy-looking key with `PLANNED` is queued), `migration10To11AddsTheObjectiveOriginAndBackfillsTheLegacyGapKeysOnce`
  (exact `ALTER` + `UPDATE`, no `DROP`), the chain test now asserts 10 contiguous steps, and
  `aVersionEightDatabaseGainsOnlyTheDispatchClaimAndKeepsItsLease` now also asserts a queued gap
  objective is backfilled to `GAP` and a planned one stays `PLANNED`.

**Fresh installs (added 2026-12-05, same change).**

A fresh install never runs the migration chain: Room builds the schema straight from the entity, so the
`DEFAULT 'PLANNED'` on the `ALTER` is what a row written without an origin keeps either way. It cannot
be dropped — SQLite refuses to add a `NOT NULL` column without a default — so it is pinned instead:
`AutonomousMissionRepositoryTest.aBrandNewDatabaseStoresTheRightOriginForGapAndOwnerObjectives` opens a
database built by Room at the current version with **no** migration chain, reads
`PRAGMA table_info(autonomous_objectives)` and asserts the column default is `'PLANNED'` (the entity's
own value), asserts such a row reads back `PLANNED`, and then asserts that through the production
repository a queued gap stores `GAP` while an owner-authored objective stores `PLANNED`. Rerun after
that test → **143 tests, 0 failures, 0 errors, 0 skipped**; every earlier assertion was left intact.

**Every construction site audited (2026-12-05 07:00).**

Main source (tests excluded) constructs `AutonomousObjectiveEntity` in exactly **six** places, all in
`AutonomousMissionRepository`, and `AutonomousMissionDao.insertObjective` is the only insert:

| Site | Provenance | Correct? |
| --- | --- | --- |
| `ensureInitialized` foundational seeds | `seed.origin.name` (`PLANNED`) | yes |
| `ensureInitialized` existing research goal | `ObjectiveOrigin.PLANNED.name`, now explicit | yes — never gap-derived |
| `queueDevelopmentGaps` | `seed.origin.name` from `Gap.toSeed()` (`GAP`) | yes |
| `queueOwnerObjective` | `seed.origin.name` (`PLANNED`) | yes |
| `replenishQueue` | `seed.origin.name` (`PLANNED`) | yes |
| `complete` follow-up evaluation | `ObjectiveOrigin.PLANNED.name`, now explicit | yes — comes from a completed objective, not a gap |

The last two used to get the value from the column default. They were correct, but a reader could not
tell intent from silence, so both now pass `PLANNED` explicitly with a one-line reason. No `.copy()` call
resets `origin`, and no other module, debug source set or test source constructs the entity.
Rerun `com.aura.ai.autonomy.*` + `com.aura.ai.di.*` → **BUILD SUCCESSFUL in 2m 43s, 143 tests, 0 failures,
0 errors, 0 skipped**.

**Full suite (run 2026-12-05 06:52, before this explicit-only edit).**

- `:app:testDebugUnitTest` with no filter → **BUILD SUCCESSFUL in 2m 15s**, all 223 result files
  freshly written by that run, **1152 tests, 0 failures, 0 errors, 2 skipped**. No other test in the
  module depended on the schema version, the objective DDL or the guard's signature, so the bump broke
  nothing outside `autonomy`/`di`.
- The 2 skips are pre-existing opt-in live-server checks, not failures of this change:
  `LmStudioLiveServerTest` (needs `AURA_LMSTUDIO_LIVE`) and `OllamaLiveServerTest` (needs
  `AURA_OLLAMA_LIVE`).

**Not verified.**

- **No device upgraded a real database.** No emulator or phone ran 10 → 11; `adb devices -l` lists no
  device. The upgrade is proven on Robolectric's SQLite only, so a device upgrade remains a separate
  acceptance step.
- **Nothing was installed.** The fresh APK below is not on the phone and the owner has not approved its
  digest.
- No CI workflow was dispatched; Aura still does not write the proposed change itself.

**Fresh APK for this change (supersedes `56365437…d5b108`).**

- Path: `android/app/build/outputs/apk/debug/app-debug.apk`
- Size: **106,549,120 bytes**, built **2026-12-05 06:36**
- SHA-256: **`46c1725e7cd896347f75f687544f3ea29f519bd73ea6483f8aa8423945379765`**
- `apksigner verify --print-certs` → same `CN=Android Debug` signer, SHA-256
  `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`, so `adb install -r`
  updates in place. `assembleDebug` → BUILD SUCCESSFUL in 1m 15s.
- `56365437…d5b108` was built from the schema-10 tree and does **not** contain this change; approving
  it would test the earlier proposal card only.
- The test and doc edits made after that build contain no code change (one KDoc comment and test sources
  only), so the digest above still names this code.

## The implementation proposal is now shown next to its blocked objective — 2026-12-05

The plan stage recorded a proposal as a durable `DECISION`, but only the activity log showed it:
the autonomy part of the Research screen rendered a blocked objective's title, status and
category, and the plan was buried below in a truncated list. The owner had no place to act on it.

**Change.**

- A proposal is recorded with a step marker, `SelfDevelopmentLedger.STEP_PROPOSAL = "PROPOSAL"`
  (`recordDecision` gained an optional `step`; every existing call keeps its default `null`).
  It is read by step, `AutonomousWorkDao.observeRecentActivityForStage(stage, limit)`, so a screen
  never depends on matching the rendered text and no schema or migration was needed (`stage`
  already exists in the activity log).
- `AutonomousMissionDashboard.blockedProposals: Map<Long, String>` (default `emptyMap()`, so no
  other constructor breaks) is the newest recorded proposal per blocked objective, keyed by the
  objective id. It is combined from `ledger.observeProposals(24)` separately from the 12 newest
  activity rows, because the proposal would fall out of that shared window as soon as newer
  decisions arrived. An objective with no recorded proposal is simply absent from the map.
- `ResearchScreen`'s autonomy card now shows "Implementation proposal · not applied" with the
  recorded plan under the blocked objective it belongs to, and says so plainly when no proposal was
  recorded. The plan's own text still states that Aura has not made the change and that the
  existing pipeline must produce a real test and build result before it counts as verified.

**Measured (automated, CPU, offline).**

- `:app:testDebugUnitTest --tests "com.aura.ai.autonomy.*" --tests "com.aura.ai.di.*"` → first run
  **139 tests, 1 failure** in my own new assertion (it expected the objective title inside the
  rendered plan, but the plan carries the gap's own title); corrected to compare the dashboard
  value with the recorded log detail instead. Final run → **BUILD SUCCESSFUL in 26s, 139 tests,
  0 failures, 0 errors, 0 skipped** (fresh JUnit XML).
- The real-Room test `aGapDerivedObjectiveRecordsAProposalInsteadOfQueueingItsOwnGapAgain` now also
  asserts that the blocked objective appears in `dashboard.blocked`, that
  `dashboard.blockedProposals[id]` exists, and that it equals the recorded proposal detail
  byte for byte.

**Not verified.**

- **No device ran this screen.** No emulator or phone was used, so the card's layout, scrolling and
  wrapping on the Honor (`411 dp` width) were not observed. `adb devices -l` lists no device.
- **Nothing was installed.** The fresh APK below is not on the phone and the owner has not approved
  its digest; the screen change is therefore compiled but unviewed.
- No CI workflow was dispatched; Aura still does not write the proposed change itself.

**Fresh APK for this change (supersedes the earlier one).**

- Path: `android/app/build/outputs/apk/debug/app-debug.apk`
- Size: **106,548,387 bytes**, built **2026-12-05 05:35:10**
- SHA-256: **`56365437c0a92c9a859802fe2a4d43502dcaade5ce1736f52356dfa116d5b108`**
- `apksigner verify --print-certs` → same `CN=Android Debug` signer, SHA-256
  `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`, so `adb install -r`
  updates in place. `assembleDebug` → BUILD SUCCESSFUL in 36s.
- The earlier digest `44d9e09f…c366a5` was built from `0e83c8a` and does **not** contain this
  screen change; approve `56365437…d5b108` if you want to inspect it on the device.

## Exact debug APK for owner acceptance, and the live self-development test plan — 2026-12-05

Built from source at commit `0e83c8a` (these docs edits come after the build and do not change the
APK), so the digest below is the build the owner is asked to accept. **Nothing was installed and no
CI job was dispatched.**

### APK to approve (exact)

- Path: `android/app/build/outputs/apk/debug/app-debug.apk`
- Size: **106,546,241 bytes**, built **2026-12-05 04:49:25**
- SHA-256: **`44d9e09fb262f654b169db3e156cae1bc14d783c6b1b5cca35d9105002c366a5`**
- `apksigner verify --print-certs` → `Verified using v2 scheme`; signer CN `Android Debug`, cert
  SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`. Same signer as the
  installed build, so `adb install -r` updates in place instead of wiping app data.
- Build log: `backups/issue22-assemble-debug.log` → **BUILD SUCCESSFUL in 4m 48s**, EXIT=0.
- `adb devices -l` currently lists **no device**. The Honor must reconnect (USB, or Wireless
  debugging re-enabled on the same Wi-Fi) before step 1 below.

### Device acceptance checklist (owner approval needed)

1. Approve the exact SHA-256 above, by number, before the file is installed.
2. Reconnect the Honor; confirm it appears in `adb devices -l` as `CRT-NX1`.
3. Re-hash the file with `sha256sum` and compare it with the approved digest.
4. Back up the app's private data and record the installed package/signer (`com.aura.ai.debug`).
5. `adb install -r` (update in place, no uninstall, no data clear), then confirm `firstInstallTime`
   is unchanged and `lastUpdateTime` moved.
6. Launch, open the autonomy screen, and confirm the activity log shows the new proposal text
   (`Implementation proposal for …`, `has not made this change`, and no `Queued …` line for a
   gap-derived objective).
7. Approve one existing gap-derived objective and confirm it ends **blocked** with the proposal
   recorded and **no** new objective appended.
8. Capture the screen with `uiautomator dump` (force UTF-8 stdout) and keep the XML as the evidence.
9. Report the exact transcript; anything not observed stays "not verified".

### Live self-development demonstration (10 steps, not executed)

Minimum scopes, on a **dedicated test repo** only: **Actions: read + write** (dispatch a workflow and
read its run) and **Contents: read** (repository metadata, branch and file reads). No `contents: write`
is needed: Aura's engine only reads a candidate branch in this build; `publishCodeChangesAsPullRequest`
is a separate, owner-driven call and is not used by the engine.

1. Save the test repo (`owner/repo`) as the self-development workspace in Aura.
2. Read repo metadata: confirm the default branch is `main` and that the token can see it.
3. Create a candidate branch `aura/self-dev-<id>-<slug>` with one deliberately failing test.
4. Approve the self-development objective; confirm the run claims a lease and pins the commit.
5. Confirm the test stage records a real result with the failure count, not a pass.
6. Confirm the run is **blocked**, the lesson is retained, and an implementation proposal is logged
   with steps and checks.
7. Fix the test on a new commit of the same branch, then approve a fresh CI run (`retryWithFreshVerification`).
8. Confirm the run records test + build results and becomes **VERIFIED** with the pinned commit.
9. Confirm the evaluation compares it with the previous verified run on the same capability and that the
   verdict is "first verified run / baseline" or a measured change.
10. Confirm every GitHub run used is the one for the pinned commit (no reuse of a default-branch run),
    and that nothing was merged or deployed.

**Blocked today:** no scoped token was provided and the owner has not approved live dispatch, so none
of these steps were run. This plan is the whole preparation; it is not evidence that a run happened.

## An observed gap now becomes an actionable proposal, and a gap-derived objective stops re-queueing itself — 2026-12-05

A blocked self-development run produced a gap whose only lasting output was a title: the observation
that motivated it was reduced to one heading, and nothing said what to change or how it would be
checked. Worse, every objective derived from a gap verifies `aura/self-dev-<id>-<slug>`, a branch that
only a proposed change creates, so its own pin always stopped as a configuration failure and queued the
same work again under a new objective id — an approval-gated loop that could never reach a verified
result.

**Change.**

- New `autonomy/DevelopmentProposalPolicy.kt` (pure, no I/O): `propose(gap)` turns one observed gap
  into a bounded proposal — capability key, the exact evidence, the files the observation named, and
  1–5 ordered `Step(instruction, verification)` pairs chosen by `SignalKind`. `capability` is derived
  with the same slug rules as `SelfDevelopmentPolicy.plan`, so the later verification run is compared
  with the right baseline. `render(proposal)` produces the durable log text, whose `NOTE` states that
  Aura has **not** made the change and that the existing pipeline must still produce a real test and
  build result for that commit. No file is invented when the observation named none.
- `DevelopmentGapPolicy.Gap` now carries the `kind` it came from and the `files` it named (both
  additive; `toSeed()` and the stable `sourceKey` are unchanged, so no migration and no duplicate
  registration).
- `queuesFollowUp(objectiveOrigin, gap)` (at the time keyed off the objective's `sourceKey`; since
  10 → 11 it takes the objective's stored `ObjectiveOrigin`): a gap-derived objective's
  `UNVERIFIED_CANDIDATE` stop is
  the **expected** state before its proposal is implemented, so it is not queued as new work; every
  other kind, and every objective that did not come from a gap, is queued exactly as before.
- `AutonomousMissionRepository.queueGapsFromBlockedRun` now records each proposal as a durable
  `DECISION` (full rendered plan in the detail) and skips the self-referential gap. When nothing is
  left to queue it records why, so a blocked gap objective is explained rather than silently looping.

**Measured (automated).**

- `:app:testDebugUnitTest` for `DevelopmentProposalPolicyTest` + `DevelopmentGapPolicyTest` +
  `AutonomousMissionRepositoryTest` → **BUILD SUCCESSFUL in 3m 13s**, EXIT=0, fresh JUnit XML
  **3 suites / 22 tests / 0 failures / 0 errors / 0 skipped** (10 + 4 + 8).
- Regression `:app:testDebugUnitTest --tests "com.aura.ai.autonomy.*"` → **BUILD SUCCESSFUL in 49s**,
  EXIT=0, fresh XML **15 suites / 120 tests / 0 failures / 0 errors / 0 skipped**.
- The new real-Room test (`aGapDerivedObjectiveRecordsAProposalInsteadOfQueueingItsOwnGapAgain`) drives
  the production repository: a gap-derived objective is approved, a `404` at the pin is classified as a
  configuration stop, the proposal is logged, one objective remains in the table, and no test or build
  was dispatched (0/0, preflight 1). Nothing was weakened to make it pass.

**Still not verified / not done.**

- No APK was built and nothing was installed; the Honor was not connected, so no device acceptance was
  run. No CI workflow was dispatched and no GitHub credential was used.
- Aura still cannot **write** the proposed change by itself: `ICodingRepository` has
  `createFile`/`modifyFile`, but no engine path calls them and no model is asked for content in this
  change. The proposal is the plan; implementing it is the owner's or the coding agent's step.
- The proposal is only read in the activity log; no screen renders it yet (no UI change was made).

**Next.** Add the proposal to a surface the owner can act on (activity detail or the autonomy
screen), then a bounded applier that writes a validated proposal to the isolated branch through the
existing `createFile`/`modifyFile` path — still approval-gated, still with no merge or deploy.

## Autonomy database chain verified from every supported version to 10 — 2026-12-05

The autonomy DB chain (1→2 … 9→10), its DAOs and the dispatch-claim store were uncommitted and
never verified as a whole.

**Change.** `DatabaseModule` now exposes `T1000_MIGRATIONS` as the one ordered registration (the
builder uses `addMigrations(*T1000_MIGRATIONS)`), and `T1000Database` takes its version from the
single `T1000_SCHEMA_VERSION` constant. New `DatabaseMigrationTest` cases pin the SQL of 4→5 (task
pipeline + activity log), 8→9 (dispatch claim only) and 9→10 (ALTER plus branch-derived backfill),
and one test asserts the registration is exactly nine contiguous steps ending at the schema version.
`DatabaseMigrationSequenceTest` now also opens a real file-backed Room database at v1 and at v3,
rewinds their tables, upgrades with the real chain, and asserts the saved memory and research
(goal + reviewed report) rows survive to v10, alongside the existing 5/6/7/8 starts.

**DAO review.** Dispatch claims are one `INSERT OR IGNORE`, a conditional takeover `UPDATE … WHERE
expiresAt <= :now` and a live-holder `SELECT`; `RoomDispatchClaimStoreTest` covers the expiry and
takeover semantics, so nothing in these statements changes another caller's claim.

**Measured.** `:app:testDebugUnitTest` for `com.aura.ai.di.*` → **19 tests, 0 failures** after one
failure in my own new assertion was corrected (4→5 emits 8 statements, not 7).
`RoomDispatchClaimStoreTest` + `com.aura.ai.autonomy.*` → **BUILD SUCCESSFUL, 0 failures** (the
suite includes the 114-test autonomy run from the capability baseline).

**Not verified.** No Android device or emulator upgraded an installed v1–v9 database; Robolectric's
SQLite is not the device engine, and no real GitHub CI run was dispatched.

Committed as `22ae374` on `feature/desktop-app` (46 files: the autonomy engine and its tests, the DB
chain, `DatabaseModule`, `T1000Database`, these docs). Unrelated modified files were left unstaged.

## A verified run finally has a baseline: compare on a stable capability key — 2026-12-04

Aura-only task (Android autonomy). The measured comparison added earlier could never find a
baseline: `SelfDevelopmentPolicy.plan` embeds the objective id in the review branch
(`aura/self-dev-<objectiveId>-<slug>`), and the baseline query matched on that branch, so every
objective had its own branch and its first verified run was always "first".

**Change.** Verified runs are now compared on a stable capability key instead of the review branch:

- `SelfDevelopmentPolicy.Plan` carries `capability` (the title slug), shared by every objective with
  the same title; the review branch stays per objective and is only a review location;
- `SelfDevelopmentRunEntity.capability` is persisted; Room **9 → 10**
  (`SelfDevelopmentRunMigration9To10`) adds the column and backfills it from the existing branch
  format, so runs recorded before the upgrade can still serve as baselines (schema change, unlike
  the earlier claim);
- `AutonomousWorkDao.previousVerifiedRun`, `SelfDevelopmentRunStore`,
  `RoomSelfDevelopmentRunStore` and `SelfDevelopmentLedger.previousVerifiedRun` select by
  capability (`status VERIFIED`, both results present, excluding the current objective);
- the runner claims with `plan.capability` and evaluates against
  `verified.capability`; `SelfDevelopmentEvaluationPolicy` messages name the capability, while the
  retained lesson still names the run's branch.

**Measured (automated, CPU, offline).** `./gradlew :app:testDebugUnitTest` for
`com.aura.ai.autonomy.*`, `SelfDevelopmentRunMigrationTest` and `DatabaseMigrationSequenceTest`:
first run → `BUILD FAILED in 22m 59s`, 113 tests, **1 failure** in
`aVersionEightDatabaseGainsOnlyTheDispatchClaimAndKeepsItsLease` — my test rewound only the
dispatch-claim table, so the 9 → 10 migration hit a duplicate `capability` column. The test now
rewinds the run table to its real v8 shape (and asserts the backfilled capability); that suite then
→ `BUILD SUCCESSFUL in 2m 58s`. Final combined rerun → **BUILD SUCCESSFUL in 1m 43s: 113 tests,
0 failures, 0 errors, 0 skipped** (15 suites; 23 runner, 15 run-policy, 9 evaluation-policy, 5
lease, 5 policy, 1 migration, 4 migration-sequence).

**Review pass (same day).** Removed a redundant `takeIf { it.isNotBlank() }` from the backfill
(the pattern already requires one character), fixed a stale "on this branch can be compared"
message in the missing-measurement detail, and corrected two stale migration-test header comments.
The backfill stays a per-row parse of the branch: a single `UPDATE … substr(branch, length(prefix)
+ length(objectiveId) + 2)` was tried and rejected because it depends on the objective-id column
matching the digits inside the branch, which nothing enforces — a mismatch would silently store a
wrong key instead of skipping the row. After the edits Gradle first reported the test task
up-to-date (no tests executed), so the task was forced with `--rerun` against the existing
compiled classes: **BUILD SUCCESSFUL in 1m 53s, 113 tests, 0 failures, 0 errors, 0 skipped**
(Robolectric/CPU, offline).

**Closer-to-real baseline check.** New `autonomy/CapabilityBaselineUpgradeTest` (Robolectric, a
real file-backed Room SQLite database, not the in-memory unit fake): it records a `VERIFIED` run
under objective 7 on `aura/self-dev-7-harden-memory-search`, rebuilds the run table to its exact
v9 shape (no `capability` column), reopens with only the real 9 → 10 migration, then runs the
actual `SelfDevelopmentRunner` for objective 19 with the same title ("Harden memory search"). It
asserts the upgrade backfilled `harden-memory-search` and that the durable `DECISION` comparison
says "Measured improvement … over run 1" with "Build 5000 -> 100 ms (-4900)" — so the migrated
earlier run, not "first verified run", was the baseline. Only the GitHub backend is faked; Room,
the migration, the ledger SQL, the lease and the runner's ordered steps are production code.
Combined rerun → **BUILD SUCCESSFUL in 1m 49s, 114 tests, 0 failures, 0 errors, 0 skipped**.

**Not verified.** No device or emulator run and no live GitHub Actions dispatch, so no real
objective was compared against a real earlier one end to end. The 10-step mission demonstration was
not run. Code is uncommitted: the autonomy source directory is untracked in git (see the blocker
below), so committing it would sweep earlier uncommitted work.

## Measured self-development evaluation and retained lessons in the autonomy engine — 2026-12-04

Aura-only task (Android autonomy). The self-development pipeline recorded `VERIFIED` or `BLOCKED` but
never measured a result against previous performance, so "improved" could not be claimed from recorded
numbers, and a failed experiment left no retained lesson.

**Change.** New `autonomy/SelfDevelopmentEvaluationPolicy.kt`:

- parses the two result strings the runner already writes (test counts and build duration) with anchored
  patterns, so free text printed by a workflow is never measured;
- compares a verified run with the previous verified run on the same branch
  (`previousVerifiedRun`, one new Room `@Query` on `self_development_runs`; **no schema change**); a
  branch's first verified run is recorded as the baseline, not as an improvement;
- reports IMPROVED/REGRESSED/UNCHANGED/INCONCLUSIVE with the numbers in the durable log detail; a
  build difference counts only at ≥1,000 ms and ≥10% of the baseline, and one metric better with the
  other worse is INCONCLUSIVE rather than summed into a claim;
- a blocked run retains the stop reason, observed gap, failure class and the concrete next step —
  "re-running the same commit unchanged would hit the same evidence" when the gap is about the code,
  "nothing about the code was disproved" when it was tooling or input;

`SelfDevelopmentRunner` records the comparison as a `DECISION` activity (`step = EVALUATION`) after the
run is finished and has released its lease, and records the lesson when a run blocks. The evidence text
is unchanged, so replaying a finished run still reads the same evidence and measures nothing again.
Ledger/port delegation: `SelfDevelopmentLedger.previousVerifiedRun`,
`SelfDevelopmentRunStore.previousVerifiedRun`, `RoomSelfDevelopmentRunStore` and
`AutonomousWorkDao.previousVerifiedRun` (status `VERIFIED`, both results present, same branch,
excluding the current objective).

**Measured (automated, CPU, offline).** First run of `:app:testDebugUnitTest` for
`SelfDevelopmentEvaluationPolicyTest`, `SelfDevelopmentRunnerTest`, `SelfDevelopmentLeaseTest`: the new
code compiled and 37 tests ran with **1 failure** — my own assertion in
`aVerifiedRunIsMeasuredAgainstThePreviousVerifiedRunOnTheSameBranch` expected the seeded run to be id 3,
but `MemoryRunStore.seed` assigns ids from 1. The assertion was corrected to the comparison text, and
the rerun of `SelfDevelopmentRunnerTest` → **BUILD SUCCESSFUL in 2m 55s, 23 tests, 0 failures, EXIT=0**.
The 9 new policy tests and the 5 lease tests passed in the first run. Final combined run of the three
suites (`SelfDevelopmentEvaluationPolicyTest`, `SelfDevelopmentRunnerTest`, `SelfDevelopmentLeaseTest`)
→ **BUILD SUCCESSFUL in 25s: 37 tests, 0 failures, 0 errors, 0 skipped, EXIT=0** (9 policy, 23
runner, 5 lease; from the JUnit XML).

**Not verified.** No device or emulator run and no live GitHub Actions dispatch (no token, and dispatch
needs owner approval), so no real candidate branch was measured end to end. The 10-step mission
demonstration (research → identify → plan → code → test → fix → evaluate → commit → approval → retain)
was **not** run; only the evaluation/lesson stage was exercised, in unit tests.

**Commit state (blocker).** The entire `android/app/src/main/java/com/aura/ai/autonomy/` directory,
it's unit-test directory under `android/app/src/test/java/com/aura/ai/autonomy/`, and
`android/app/src/main/java/com/aura/ai/data/local/dao/AutonomousWorkDao.kt` are **untracked** in git
(`git status` shows `??`), so this code cannot be committed on its own without also committing all
earlier uncommitted autonomy work. Documentation was committed; the code was left in the working tree.
Branch `feature/desktop-app`; **not pushed**.

## Model cache + per-model lock in the converter — 2026-12-04

Aura-only task. `tools/rvc-server/rvc-server/server.py` no longer reloads the checkpoint on every
`POST /convert`: it caches the loaded `RVCInference` and serialises work per model.

**Why a lock is needed at all:** `/convert` is `async def`, so FastAPI does not run it in its
threadpool and the blocking load/inference was happening on the event loop. The blocking part now runs
in a worker thread via `starlette.concurrency.run_in_threadpool`, so two requests really can overlap.

**Change:** `get_rvc(model, index_path)` replaces the single-instance `_rvc` global. It resolves the
`.pth`, stats it, and keys the cache on `(resolved path, mtime_ns, size, index path)` — so a retrained
checkpoint with the same name is reloaded instead of serving stale weights, and a model with/without
`.index` is cached separately. `_load_lock` makes each load happen exactly once; `_model_cache` holds
`(RVCInference, threading.Lock())` per key; the per-model lock covers `set_params` **and**
`infer_file`, because the params live on the shared instance. An older generation of the same file is
dropped only when its lock is free. A model that disappears between the `list_models()` check and
`stat()` now returns 404 instead of a 500.

**Measured (real, CPU, synthetic tone):** a 2.0 s 16 kHz tone generated for the test only
(`aura-rvc-cache-test.wav`, 64,044 B), then two `POST /convert` in a row: request 1
`http=200 total=56.885084s bytes=158444`, request 2 `http=200 total=14.267832s bytes=158444` — the same
output size, and 42.6 s (75%) of the first request was the one-off load.

**Proof the reload is skipped:** `rvc-server.log` contains exactly one `Loading: …vocsun_…pth` and one
`Loaded model 'vocsun_81734cbe_TEST_1_EPOCH' from disk` (request 1), then
`Reusing cached model 'vocsun_81734cbe_TEST_1_EPOCH'` (request 2). The HuBERT/fairseq config logging
appears only during request 1.

**Not tested:** concurrency itself — no two overlapping requests were fired, so the per-model lock is
exercised only by sequential requests. Output quality is still meaningless (`info='1epoch'`) and the
tone is not a voice; no real dry vocal has been converted. Stale-generation eviction
(`mtime` change with the same filename) was not exercised either.

**State:** converter restarted with the new code via `Start-RvcServer.ps1`, listening on
`127.0.0.1:7865`, left running for Studio (uvicorn PID 13860). A stale `.rvc-server-process.json`
from the previous `AuraRVC` interpreter (PIDs 3088/14356, already gone) was cleared with
`Stop-RvcServer.ps1`. Temp test files (`%TEMP%\aura-rvc-cache-test-wav.py`,
`aura-rvc-cache-test.wav`, `aura-rvc-out-1.wav`, `aura-rvc-out-2.wav`) were removed afterwards.

## Rerunnable RVC checkpoint validator added — 2026-12-03

Aura-only task. Added `tools/verify-rvc-model.py`, a small rerunnable script that loads a model
through the converter's own code on CPU and **fails loudly unless the strict v2 / 40 kHz / f0=1
architecture check passes**. It converts and infers nothing.

**What it does:** re-execs into `tools/rvc-server/rvc-server/.venv310/Scripts/python.exe` unless
already running under it (so plain `python tools/verify-rvc-model.py` works); a relative model path
resolves against the current directory; calls
`RVCInference(device="cpu:0").load_model(path, index_path="")` — the same call `server.py` makes on
`/convert`; requires `version='v2'`, `if_f0=1`, `tgt_sr=40000`; then requires the weights to load
into `SynthesizerTrnMs768NSFsid(*config, is_half=False)` with **`strict=True`** (deleting `enc_q`
only when the checkpoint omits it, matching `get_vc`). Any failure prints `FAIL: …` to stderr and
exits 1; success prints `PASS: valid RVC v2 40k f0=1 checkpoint (loaded on CPU; no conversion run)`.

**Run once, exit 0**, against `models/vocsun_81734cbe_TEST_1_EPOCH.pth` (55,221,000 bytes):
`CONVERTER_LOAD: OK {'version': 'v2', 'if_f0': 1, 'tgt_sr': 40000}`;
`CHECKPOINT: version='v2' f0=1 sr='40k' info='1epoch' tensors=457`;
`STRICT: OK all tensors match SynthesizerTrnMs768NSFsid (n_spk=109, tgt_sr=40000, f0=1)`.

**Negative check, exit 1** (proves it fails loudly): the same script against a non-RVC `.pth`
(`torchcrepe/assets/tiny.pth`) printed `FAIL: the converter's loader raised KeyError: 'config'`.

**Note:** the pre-existing CPU `use_fp32_config` behaviour still logs `overwrite preprocess and
configs.json`; it rewrites configs inside the converter's site-packages, not repo files. No repo
file other than the new script and this handover changed; no conversion, no inference, no `.index`.

## RVC checkpoint validated — 2026-12-03

Aura-only task. Loaded `vocsun_81734cbe_TEST_1_EPOCH.pth` **the way the converter does** and
checked whether it is a real RVC v2 checkpoint or a broken test file. **No conversion, no inference,
no `.index`; no project files changed.** Temp inspection scripts were deleted afterwards.

**Path used:** `torch.load(path, map_location="cpu")` plus the converter's own
`RVCInference(device="cpu:0").load_model(path, index_path="")` (`infer.py` → `modules.py:get_vc`),
which is exactly what `server.py` does on `/convert`.

**Checkpoint contents:** top keys `config, f0, info, sr, version, weight`; `version='v2'`,
`f0=1`, `sr='40k'`, `info='1epoch'`, `config` has 18 entries ending `…, 256, 40000`
(`tgt_sr=40000`), `emb_g.weight` is `(109, 256)` → **109 speakers**, 457 tensors,
27,537,346 parameters, all finite, 100% non-zero. `enc_q.*` keys are absent, which is normal for
saved training/inference checkpoints (the loader deletes `enc_q` and loads non-strict).

**Architecture match:** constructing `SynthesizerTrnMs768NSFsid(*config, is_half=False)` and
loading with `strict=True` → **OK for (v2, f0=1)** — every tensor name and shape matches. The other
combinations fail: `(v1, f0=1)` fails on `enc_p.emb_phone.weight` 768-vs-256, the `f0=0` variants
report the pitch-source/`m_source` keys as unexpected.

**Converter load result:** `Model vocsun_81734cbe_TEST_1_EPOCH.pth loaded.` with
`version='v2'`, `if_f0=1`, `tgt_sr=40000`, `n_spk=109`.

**Verdict:** a genuine, structurally complete RVC v2 40k f0=1 checkpoint — **not corrupt**.
It is simply undertrained (`info='1epoch'`), so conversion quality will be poor even though the
pipeline loads and runs.

## RVC model confirmed in Singing Studio — 2026-12-03

Aura-only task. Owner confirmed `vocsun_81734cbe_TEST_1_EPOCH.pth` is theirs to use. Restarted
the local converter and pressed **Test connection** in the live Singing Studio; the model now
appears in the dropdown. **No conversion was run** — no dry vocal was supplied.

**Model:** `tools/rvc-server/rvc-server/models/vocsun_81734cbe_TEST_1_EPOCH.pth`, 55,221,000 B
(~52.7 MiB), mtime 2026-11-03 13:35. No matching `.index` exists. It is gitignored by
`tools/rvc-server/rvc-server/.gitignore` (`models/*.pth`, `models/*.index`), which is why
gitignore-aware searches/listing did not show it.

**Converter:** `Start-RvcServer.ps1` launched in the background (launcher PID 16416); the Python
child listens on `127.0.0.1:7865` (PID 16400). `GET /models` →
`{"models":["vocsun_81734cbe_TEST_1_EPOCH"],"model_directory":"…\\tools\\rvc-server\\rvc-server\\models"}`.

**Live UI check (preview of the existing dev server):** sidebar → **Music & DJ** → **Singing Studio** →
**Test connection**. Status: `Connected. 1 voice model ready.` Voice model dropdown selected
`vocsun_81734cbe_TEST_1_EPOCH`; `Convert vocal` stays disabled until an audio file is chosen.
Network log from the page: `GET http://127.0.0.1:7865/models → 200`. The viewport is 430 px wide,
so the sidebar is a drawer: open it with the header **Open menu** button before clicking sections.

**Dev server:** a Next dev server for this folder was already running on `http://localhost:3008`
(PID 1016); a second `next dev -p 3011` refuses to start (`Another next dev server is already
running`), so the existing server was reused and registered as the preview. The previous 3011 dev
server (PID 13384) is gone.

**Not done:** no conversion (`POST /convert`), no HuBERT feature extraction, no CPU inference, no
`.index` usage, no files copied into or out of the models folder, no commit of the model.

**Next safe sequence:** (1) owner supplies a short dry vocal recording (their own or licensed) or agrees
to a synthesized dry tone, which only proves mechanics; (2) one short `Convert vocal` on CPU and
report the returned WAV path/duration and elapsed time as measured; (3) later stop the converter with
`Stop-RvcServer.cmd` (or kill PID 16400). Keep the tree intact and update this handover after each stage.

## QR / venue integration readiness check — 2026-12-03 (SAST)

Owner asked to continue the existing Aura QR / BeatKulture bridge and verify readiness for the upcoming event. No new app or migration was created.

**Workspace and continuity:** `C:\\Users\\shawn\\Desktop\\T1000-main`, branch `feature/desktop-app`, HEAD `7d738c9`. The working tree already contained a large set of unrelated modified and untracked files; none were reset, staged, committed, pushed or overwritten. Freebuff's current local thread metadata points to a cloud project whose Git remote is `ferreiraeshawn8209-app/beat-usher`, not this Aura workspace. No prompt was submitted in Freebuff because its active project was the separate BeatKulture repository.

**Aura local companion:** started the existing Next.js app on `http://localhost:3008` (PID 9368); startup reported Ready and `GET /` returned HTTP 200. The server was left running for the owner. `.env.local` was loaded by Next.js.

**Automated QR / DJ tests:** ran
`node --test app/api/qr-song-feed/beatkulture-agent.test.mjs app/api/qr-song-feed/local-request.test.mjs app/api/virtualdj/queue-order.test.mjs app/api/virtualdj/queue-receipts.test.mjs app/dj-request-policy.test.mjs`.
Result: **25 tests passed, 0 failed**. This is automated policy/queue coverage, not a live venue acceptance test.

**Read-only readiness helper:** the existing `tools/verify-dj-readiness.mjs` initially failed because its dynamic TypeScript loader resolved `./queue-receipts` relative to the tools directory. Updated this existing helper to call the already-running local HTTP API routes instead of loading route modules directly. `node --check tools/verify-dj-readiness.mjs` passed. The live helper scanned `C:\\Users\\shawn\\Music`: 3,334 tracks, 2 candidate matches for the sample `Messy` / `Lola Young` query, no automatic match. VirtualDJ connection check returned HTTP 502: no Network Control service reachable at `127.0.0.1:80`. No track was queued or played.

**Live BeatKulture feed:** a read-only request through Aura's local QR route returned HTTP 502 with the generic agent-connection rejection. Aura's current `app/api/qr-song-feed/beatkulture-agent.ts` still pins the old Lovable project URL `aaykqfvttkikasdiipnj`.

**Standalone BeatKulture backend investigation (read-only):** target `udtatrmczkajhxukodgl` has active `ai-agent-api` v2 and `ai-agent-admin` Edge Functions. However, SQL checks show `public.ai_agent_connections`, `ai_agent_action_log`, `ai_agent_rate_windows`, `consume_ai_agent_rate_limit(uuid,integer)` and `agent_reorder_song_requests(uuid,uuid[])` are absent. `events` exists but contains **zero rows**; there is no event record on this target for the owner's upcoming function. `song_requests` and `update_updated_at_column()` exist. Existing `drizzle/migrations/0034_ai_agent_connections.sql` creates the missing agent tables/functions and queue columns. It is part of the existing 47-file Drizzle tree; do not apply it out of order.

**Existing migration plan:** ran `bash scripts/migrate-standalone-db.sh --dry-run` from the BeatKulture checkout using Git Bash. PASS, no database contact or writes: 121 timestamped Supabase migrations, then 47 Drizzle migrations (`0000`–`0046`), PostgREST schema reload, and verification of the existing 48-table gap. Then checked the live target's migration history through the Supabase read-only migration listing: it has 122 records whose remote `version` values are synthetic `20261125...` / `20261126...` stamps, while their `name` fields refer to the original `202601...` migration files. The local tree starts at `20260129031320...` and ends at `20261127120000...`. Because Supabase migration application matches version identifiers, the existing script's history-present branch (`supabase db push --include-all`) has a serious risk of treating the 121 original files as unapplied and replaying them over existing tables. **Do not run the full script as-is.** The no-history runbook is not directly applicable because the target does have migration history. First reconcile this version mapping or use a reviewed, backup-protected path that applies only the missing existing SQL/Drizzle migrations. The full runner was not started; `SUPABASE_DB_URL` is absent from the PC environment, although `psql` and `pg_dump` are installed. No schema change was made.

**Important token correction:** `tools/dj-test-connection.mjs` locally generates a random `bk_agent_...` token; that does not register it in `ai_agent_connections`. The deployed `ai-agent-admin` function is the existing owner-authenticated route that mints and stores a valid token. Do not treat the locally generated token as an authorized connection. No token was created or revoked in this session.

**Not done:** no database migrations applied, no event created or changed, no connection token minted, no endpoint changed, no VirtualDJ process started, no queue/status mutation, no playback, no production deployment and no customer data changes.

**Next safe sequence:** (1) reconcile the synthetic remote Supabase migration versions against the 121 local migration filenames; add a fail-closed guard or reviewed path so no already-present schema is replayed; (2) obtain the target DB password locally, take and verify a full pre-migration backup, then apply only the missing existing migrations in dependency order and verify the 48-table gap; (3) use an authorized owner/Admin session to create a real connection through `ai-agent-admin`; (4) create/confirm the actual event in the standalone BeatKulture app and select its real event ID; (5) point Aura at the verified standalone `ai-agent-api` endpoint; (6) open VirtualDJ and enable Network Control on the configured port; (7) run a real guest QR submission → owner approval → local match → one queue append → audible playback test, including retry/recovery without duplicates. Keep the existing large dirty tree intact and update this handover after each stage.

## RMVPE f0 extraction exercised through the real pipeline — 2026-12-03

Aura-only task. Exercised the converter's real RMVPE f0 path on a 1.0 s **silent** clip to prove
the pre-warmed `rmvpe.pt` loads and runs through `Pipeline.get_f0`, not just `torch.load`.
No `.pth` voice model was used and **no conversion was attempted**.

**Path exercised (the one the converter really calls):**
`Config(lib_dir, "cpu:0")` → `Pipeline(40000, cfg, lib_dir)` →
`get_f0(input_audio_path, audio_pad, p_len, 0, "rmvpe", 3, None)` — the same three lines
`Pipeline.pipeline()` runs at `modules/vc/pipeline.py:359`.

**Setup actually seen:** `device=cpu is_half=False x_pad=1 x_query=6 x_center=38 x_max=41`;
`Pipeline` → `sr=16000 window=160 t_pad=16000 t_pad2=32000 t_max=656000`. The CPU branch logged
`overwrite preprocess and configs.json` (pre-existing `use_fp32_config` behaviour on CPU).

**Input:** 1.0 s of silence, 16 kHz PCM_16 (`frames=16000`, peak `0.0`), high-passed with the
pipeline's own `signal.butter(N=5, Wn=48, btype="high", fs=16000)` + `signal.filtfilt`
(`pipeline.py:25,321`), peak still `0.0`, then reflect-padded to `audio_pad=48000` frames and
`p_len=300`.

**Result — nothing failed, exit 0:** `pitch` shape `(301,)` dtype `int32`, all `1`;
`pitchf` shape `(301,)` dtype `float64`, all `0.0`; `model_rmvpe.device=cpu`,
`is_half=False`, model class `E2E`. All-zero f0 is the correct answer for silence
(unvoiced → coarse bin 1 / f0 0), and it only comes back after the `E2E` network actually
forwarded the mel frames, so this tests the network, not just the checkpoint load.

**Log noise (harmless, unchanged from the pre-warm entry):**
`fairseq.tasks.text_to_speech | Please install tensorboardX`, and
`Loading rmvpe model - base_models/rmvpe.pth` — the message says `.pth` but the file read is
`base_model/rmvpe.pt` (stale log wording only). The log line was stamped `02:43:18`, about 94 s
after the config line at `02:41:44`; that span is the first `rvc_python.lib.rmvpe` import in the
process (not measured separately), and the whole run finished well inside its timeout.

**Still blocked:** no `.pth`/`.index` exists, so conversion and HuBERT/feature extraction are
still untested. **Changed files:** `AI_HANDOVER.md` only — the throwaway driver
`tools/rvc-server/rvc-server/verify_rmvpe_f0.py` was deleted after the run. **Commit:**
handover-only, on `feature/desktop-app`, **not pushed**. **Next step:** supply an authorized
`.pth`, then convert a short dry vocal (CPU is slow).


## RVC support files pre-warmed — 2026-12-02

Aura-only task. Pre-warmed the local converter's HuBERT/RMVPE support files so the first real
conversion does not stall on Hugging Face downloads. No BeatKulture file was touched.

**What ran:** the venv interpreter called the package's own downloader,
`rvc_python.download_model.download_rvc_models(<site-packages>/rvc_python)`, which writes into
`.venv310/Lib/site-packages/rvc_python/base_model`:

| file | bytes | source |
| --- | --- | --- |
| `hubert_base.pt` | 189,507,909 | `huggingface.co/Daswer123/RVC_Base/resolve/main/hubert_base.pt` |
| `rmvpe.pt` | 181,184,272 | `.../RVC_Base/resolve/main/rmvpe.pt` |
| `rmvpe.onnx` | 361,688,443 | `.../RVC_Base/resolve/main/rmvpe.onnx` |

Total 732,380,624 bytes (~698 MiB); the .onnx file is the largest and was the slow one. `HUGO`/HF
tokens were not needed — the files are public.

**Verified:** `torch.load` of `hubert_base.pt` succeeds (7 top-level keys: `args`, `cfg`, `model`,
`criterion`, `optimizer_history`, …) and of `rmvpe.pt` (741 tensors, `unet.encoder.bn.*`). A second
`download_rvc_models` call prints nothing (no re-download). `RVCInference(device="cpu:0")` then
constructs with **no** download step and `models: []`.

**Still needed:** a `.pth` voice model in `tools/rvc-server/rvc-server/models` (optional matching
`.index`). Nothing was downloaded or generated for it; it must be a model the owner made or may use.
No conversion was run, so end-to-end inference remains untested.

**Changed files:** `AI_HANDOVER.md` and the three files above (download artifacts inside the
isolated venv, not tracked by Git). No source, prompt or build change. The converter on
`127.0.0.1:7865` (pid 15184) and the web companion on `127.0.0.1:3011` (pid 13384) from the
previous entry are still running.

**Commit:** handover-only, on `feature/desktop-app`, **not pushed**.

**Next step:** drop an authorized `.pth` into the models folder, press **Test connection**, then
convert a dry vocal — a short clip first, since CPU inference is slow.


## Singing Studio backend started and verified — 2026-12-02

Owner asked to keep Aura and the BeatKulture Lovable app separate and to get something running under
**Studio** (Aura's own Music & DJ → Singing Studio). No BeatKulture schema/auth/gateway work was
touched, and no BeatKulture file in this workspace was modified.

**Action:** started the local converter with `tools/rvc-server/rvc-server/Start-RvcServer.ps1`
(`python.exe` pid 15184, listening `127.0.0.1:7865`) and started `next dev` on
`127.0.0.1:3011` (pid 13384) for the web companion.

**Verified:** `GET http://127.0.0.1:7865/models` → 200
`{"models":[],"model_directory":"…\\tools\\rvc-server\\rvc-server\\models"}`; in the running app
Music & DJ → Singing Studio, **Test connection** reached the converter
(`GET http://127.0.0.1:7865/models → 200` in the page's network log) and the card showed status
`This PC` with `Connected, but no voice models are installed yet.`

**Blocker:** the models folder is empty and no `.pth` model exists anywhere in this checkout, so no
conversion can run. A voice model must come from the owner (their own recordings or a model they
have permission to use); this was not fabricated or downloaded.

**Changed files:** `AI_HANDOVER.md` only. No application code, prompt, build or config change.
**Tests/checks run:** the two HTTP checks above and one UI connection check; **no conversion was
run**, and nothing was tested on an Android device.

**Commit:** handover-only, on `feature/desktop-app`, **not pushed**. The large pre-existing dirty
tree was left untouched and excluded.

**Next step:** put an authorized `.pth` (optional matching `.index`) in
`tools/rvc-server/rvc-server/models`, press **Test connection**, then convert a dry vocal. The first
conversion downloads HuBERT/RMVPE support files from Hugging Face and needs internet once. Stop the
converter later with `Stop-RvcServer.cmd`.


## Aura AI agent specification written — 2026-12-01

Added `docs/AURA_AI_AGENT_SPEC.md`: the behavioural specification of Aura's on-device agent
engine, derived read-only from the Kotlin source. It documents the request lifecycle
(`UNDERSTAND → PLAN → EXECUTE → VERIFY → re-plan ≤ 3 → LEARN`), the pre-planner deterministic routes
and their order, the conversation-shortcut gate, the JSON contracts for understanding/plan/verdict,
the observation/transcript format, the learning writes (verified skills, unverified revision drafts,
30-day task history), the voice acknowledgement handshake (`"I'll be back"`, 20 s, one per run,
read-only allowlist), the provider routing/fallback/cooldown rules, the 50-tool contract, the trust
boundary, explicit non-guarantees, and a conformance table. Requirements are numbered `AG-1`–`AG-52`
so later changes can be checked against them.

**No application code, prompt or build configuration was changed.** No test, build, device or
deployment check was run for this document; it is a reading of the source, and it says so in its own
scope note.

Five gaps were recorded rather than fixed (§15): `agent/core/AgentPipeline.kt` plus
`agent/core/ToolRegistry.kt` and `domain.model.Tool` form a second, parallel agent pipeline that
`di/AgentModule.kt` constructs but nothing injects, and whose registry is never populated; the
`Tool` interface name is duplicated in two packages; the deterministic feature path's verdict is only
"every tool reported success", not an independent verification; distillation failure on a verified
run is silent; and the conversation shortcut is a regex allowlist that must grow with any new action
vocabulary.

**Commit:** handover + spec only, on `feature/desktop-app`, **not pushed** (branch has no upstream;
`origin` carries only `main`). The 190 pre-existing dirty paths were left untouched.


## BeatKulture application work moved out of this workspace — 2026-11-28

The BeatKulture web application (the Lovable/Supabase project) is no longer developed here. Its
repository is `C:\Users\shawn\Desktop\beat-usher` — remote
`github.com/ferreiraeshawn8209-app/beat-usher.git`, branch
`migration/standalone-launch-2026-11-26` — and its plans, migration tooling and handover now live
in that repo (`LOVABLE_EXIT_PLAN.md`, `MIGRATION_RUNBOOK.md`, `HANDOVER.md`). Start there for any
BeatKulture schema, data, auth or Lovable-exit work.

What stays in this workspace, deliberately: `app/api/qr-song-feed/` (`route.ts`,
`beatkulture-agent.ts`, `config/`, `beatkulture-agent.test.mjs`, `local-request.test.mjs`,
`SETUP.md`, `NETWORK_BACKUP.md`) and the VirtualDJ queue routes. Those are Aura's own bridge into
BeatKulture's `ai-agent-api`, covered by the 28/28 tests recorded on 2026-11-17; they are an Aura
feature and must not be moved to the other repo or refactored as part of that migration.

**No source code was changed in this workspace by this task.** No Android build, no test run, no
device check, no database, DNS or deployment contact. The only review done was read-only:
`git remote -v` (origin `aura-ai.git`), branch `feature/desktop-app`, and confirming there is no
`src/`, `supabase/` or `drizzle/` tree here — the BeatKulture app was never checked out in this
workspace.

**Commit:** handover-only commit (the one that adds this entry) on `feature/desktop-app`, **not pushed**.
This branch has no upstream configured and `origin` carries only `main` (`b7bf0c5`), so pushing
would mean creating a remote branch, which the continuity rule requires approval for. The rest of
the working tree was already dirty before this session (190 modified paths at the time of writing);
those were deliberately excluded, so the commit contains `AI_HANDOVER.md` alone. `PROJECT_STATUS.md`
needed no edit: the verified state of the Android app is unchanged, and its 2026-11-15 BeatKulture
entries describe Aura's own `qr-song-feed` bridge, which stays here.

**Separation audit (2026-11-28, owner reminder that Aura and the BeatKulture Lovable app are
separate):** confirmed in both directions. This repo has no BeatKulture application tree — `src/`,
`supabase/` and `drizzle/` are all absent — and none of its 646 tracked files is BeatKulture-named.
What exists here is 433 Kotlin files plus Aura's bridge routes. The `beat-usher` repo was checked
the other way: its only Android code is BeatKulture's own Capacitor shell (`android/app`, package
`za.co.beatkulture.app`), and it contains no `com.aura.ai`, `AgentOrchestrator`, `Vosk` or `T1000`
references in `src/`, `server/` or `supabase/`.

**Risk found, not acted on:** the bridge is only *partly* tracked. `app/api/qr-song-feed/route.ts`
is committed but currently modified, while `beatkulture-agent.ts`, `config/`, `beatkulture-agent.test.mjs`,
`local-request.test.mjs`, `SETUP.md` and `NETWORK_BACKUP.md` are **untracked** (`??` in
`git status`). A clean clone would not contain a working bridge. They were deliberately not
committed: that is the owner's in-progress work and outside this task's scope. Flagged so it is
not lost.

Next step for the other repo: install a PostgreSQL client, then with the database password run
`bash scripts/migrate-standalone-db.sh --dry-run` and continue from `LOVABLE_EXIT_PLAN.md`.


## Fresh-eyes review of the local-model install wiring — 2026-11-27

Commit `6c66f1a` was reviewed for redundancy. Three simplifications, no behaviour change:

- **One `run` helper.** `ipc.cjs` and the CLI block of `local-model.cjs` each carried a copy of the
  spawn-and-reject helper. It is now `runCommand(command, args, options, stdio)` in
  `local-model.cjs`; the CLI passes it directly (stdio inherit) and the IPC handler wraps it once
  with `stdio: 'ignore'`.
- **Dropped defaults.** The handler no longer passes `fetchImpl: fetch`, because `installWizardLM`
  already defaults to `fetch`.
- **Smaller renderer state.** `installingLocal` was an object holding only a request id; it is now
  the `localInstallId` string. The status line builds its percent suffix in one expression, the
  error/success text is computed once, and the unreachable `${result.model || 'WizardLM'}` fallback
  is gone (the installer always returns `model` on success).

Checks: `node --check` on the three files, then `node --test test/setup-view.test.cjs
  test/ipc-local-model.test.cjs test/local-model.test.cjs` → 17/17, and the full desktop suite
  `npm test` → 109/109 pass, exit 0.

Unverified: no real install was started; the IPC handler still runs against a stubbed
`installWizardLM` in tests, and Electron is stubbed.

## Setup-view test for the Install WizardLM button — 2026-11-27

Added a test to `desktop/test/setup-view.test.cjs` that drives the new Install WizardLM button:
clicking it starts an install and records its request id before any progress event, a matching
progress event updates the status line (`downloading · 50%`), leaving with no install in flight
cancels nothing, and leaving with an install in flight cancels it by that id. Existing tests
remain green (109/109).

## Wire local-model install into the desktop Setup screen — 2026-11-26 (x)

IPC handlers `providers:installLocalModel`/`providers:cancelLocalModelInstall` mirroring the pull
pattern, preload + api.js wiring, a button in the Setup screen, and `ipc-local-model.test.cjs`
(4 tests). `npm test` → 108/108 pass. No running download was touched.

## Test review pass — 2026-11-26 (w)

### Task

Review `desktop/test/local-model.test.cjs` with fresh eyes: cut assertions the existing tests already
cover, simplify the setup, keep every behaviour that matters pinned, green suite.

### Change

`desktop/test/local-model.test.cjs` only; no production code.

Setup simplified:
- The "complete file" subtest now uses the shared `fakeFetch` helper instead of a hand-rolled counter,
  asserting `fetchImpl.calls.length === 0`.
- The empty-reply test now uses `fakeFetch` instead of a manual `calls` array.

Redundant assertions removed (each is still pinned by another test or by a stronger one in the same test):
- complete file: the trailing `readFileSync === PAYLOAD` (0 requests + exact result already pin it).
- Range ignored: the trailing `readFileSync === PAYLOAD` (size check remains).
- happy path: the `Range` header (resume test), `downloaded` count (resume test), `result.ok`,
  `result.kept`, the probe request's URL and body model (empty-reply test), and the post-run
  `Modelfile` exists check (already read above).
- digest mismatch: the redundant `existsSync(tiny.gguf)` (empty dir already implies it).

Kept: resume/downloaded behaviour, 416 refuse, Range-ignored size, digest mismatch + empty dir,
probe empty/thinking/HTTP, and the happy path's resume-at-import, import wiring, reply, deletion.

### Verification (actual)

- `node --test test/local-model.test.cjs` → 11 tests, 11 pass, 0 fail, exit 0 (0.65 s).
- `npm test` → 104 tests, 104 pass, 0 fail, exit 0 (9.7 s).

### Unverified

- No real Ollama/HTTP exercised; unchanged from before.

## MODELFILENAME derives from the descriptor's tag — 2026-11-26 (v)

### Task

`MODELFILENAME` was a module-level constant built from `WIZARDLM.tag`, so `createModel` wrote and
imported a Modelfile named `wizardlm-uncensored-7b-q4_k_m.Modelfile` no matter which descriptor was
passed. That mismatched the test descriptor and would have mismatched any non-default model.

### Change

`desktop/electron/local-model.cjs`: `MODELFILENAME` is now a function `MODELFILENAME(descriptor = WIZARDLM)`
returning `${descriptor.tag.replace(/[:/]/g, '-')}.Modelfile`, and `createModel` calls it with its
`descriptor` argument. `MODELFILENAME` is still exported, so callers that relied on the default name
keep working via `MODELFILENAME()`.

`desktop/test/local-model.test.cjs`: the happy-path test now pins `test-model-tiny.Modelfile` (the name
derived from `test-model:tiny`) instead of the old hardcoded one, and its comment no longer describes
the mismatch as intentional.

### Verification (actual)

- `node --check desktop/electron/local-model.cjs` passed.
- `node --test test/local-model.test.cjs` → 11 tests, 11 pass, 0 fail, exit 0.
- Full `npm test` not re-run; only `local-model.test.cjs` and the syntax check were affected.

### Unverified

- No real Ollama import was exercised; only the fake-`run` path.

## Happy-path test for installWizardLM — 2026-11-26 (u)

### Task

Cover `installWizardLM`'s success path — resume, verify, import, probe, GGUF deleted — with a fake
`run` and a fake probe, because only its digest-mismatch failure was tested.

### Change

One test added to `desktop/test/local-model.test.cjs`, no production code touched:
`'the happy path resumes, verifies, imports, probes and then deletes the GGUF'`.

Setup is the same 36-byte `PAYLOAD` descriptor used by the other tests, with 5 bytes already on disk
and a fake `fetch` that answers the download with a 206 carrying only the missing bytes and the probe
with `message.content: 'ready'`. `run` records its arguments instead of spawning anything.

What it asserts, in run order:

- **Resume** — exactly two requests (download + probe), the download carrying `range: bytes=5-`, and
  `result.download` reporting `resumed: true` / `downloaded: 31`.
- **Verify** — the bytes on disk at the moment `ollama create` runs equal the whole payload, so a
  doubled prefix fails the test. This has to be read *inside* the fake `run`: a first draft read the
  file after the call returned and failed with `ENOENT`, because the happy path deletes the GGUF.
- **Import** — `run` is called exactly once, as `ollama create test-model:tiny -f <modelfile>` with
  `cwd: modelDir` (the Modelfile's `FROM ./tiny.gguf` is relative), and the written Modelfile contains
  `FROM ./tiny.gguf`.
- **Probe** — the second request is `…/api/chat` for the canonical tag, and its reply `ready` is what
  `result.reply` holds.
- **Cleanup** — the GGUF is deleted (`kept: false`), the Modelfile remains so a re-import is possible,
  and the last progress event is `ready`.

It also tracks the fix in (v): `MODELFILENAME` now derives from the descriptor's tag, so the Modelfile
is named `test-model-tiny.Modelfile` for this descriptor. The test asserts that name explicitly, so a
regression back to the hardcoded tag fails.

### Verification (actual)

- `node --test test/local-model.test.cjs` → **11 tests, 11 pass, 0 fail**, exit 0.
- `npm test` (all desktop suites) → **104 tests, 104 pass, 0 fail**, exit 0, 24.7 s.
- Nothing was spawned and nothing was fetched: the download is served from a Buffer, `run` is a plain
  function, and the workspace is a temp folder removed afterwards.
- One failed draft is recorded above (`ENOENT` on the post-run read); fixed by reading inside `run`,
  which is the stronger assertion anyway.

### Unverified

- Still no real `ollama` binary, real model or real HTTP: this proves the wiring between the steps,
  not that a real import of the 4 GB GGUF succeeds. That waits on the download.
- `keepGguf: true` is untested; every test uses the default.

## Hardening the model probe — 2026-11-26 (t)

### Task

`probeModel` in `desktop/electron/local-model.cjs` said "WizardLM" in its failure text even when it
was probing another model, and it called a thinking-only reply "empty". Name the probed model in
errors, treat a thinking-only response as an answer, keep the strict empty-reply failure.

### Change

```js
throw new Error(`${model} did not answer (HTTP ${response.status}). ${detail.slice(0, 200)}`.trim())
…
const text = String(data?.message?.content ?? '').trim()
const thinking = String(data?.message?.thinking ?? '').trim()
if (!text && !thinking) {
  throw new Error(`${model} returned an empty reply, so it is not being reported as ready.`)
}
return { model: String(data?.model ?? model), text, thinking }
```

This is the reply shape the earlier transport check actually produced: Ollama's `qwen3:1.7b` answer
was HTTP 200 with `eval_count: 32`, `content: ''` and 137 characters in `message.thinking` — the old
code threw "empty reply" on a model that had clearly answered.

`installWizardLM` follows through, so a thinking-only success is not reported as a blank reply:

```js
const visible = reply.text || reply.thinking
logger?.info('WizardLM answered a test request.', { model: descriptor.tag, characters: visible.length })
…
return { ok: true, model: descriptor.tag, reply: visible, download, gguf: created.gguf, kept: keepGguf }
```

`probeModel` now returns `{ model, text, thinking }` — `text` and `thinking` are the two channels,
empty string when absent — instead of `{ model, text }`. Nothing outside the tests and the CLI
consumes it yet (`grep probeModel` in `electron/` and `src/` finds only this module).

### Verification (actual)

- `node --check electron/local-model.cjs` → `SYNTAX_OK`.
- `node --test test/local-model.test.cjs` → **10 tests, 10 pass, 0 fail**, exit 0. The suite gained two
  assertions of the new behaviour: `content: ''` + `thinking: 'The user wants one word: ready.'`
  resolves to `{ model, text: '', thinking: … }`; and a 500 with the detail `model not found` rejects
  as `qwen3:4b-q4_K_M did not answer (HTTP 500). model not found` — which fails if the name is still
  hardcoded. The strict case is unchanged and still asserted: whitespace-only content with no
  `thinking` rejects with `<model> returned an empty reply`.
- `npm test` (all desktop suites) → **103 tests, 103 pass, 0 fail**, exit 0, 14.8 s.
- The `installWizardLM` success path is not covered by the suite, so it was exercised once directly
  with a fake `run` and a fake probe (small descriptor in a temp dir): `ok: true`, `reply: "The answer
  is: ready"` (taken from `thinking`), log `characters: 20`, one `ollama` invocation, GGUF deleted,
  only the Modelfile left. That confirms `visible` is defined before both uses.
- The live 4 GB download was not touched by any of this; the running process already had the old
  module in memory.

### Observed, not changed

- `MODELFILENAME` is derived from the module-level `WIZARDLM.tag`, not from the descriptor, so an
  overridden descriptor still writes `wizardlm-uncensored-7b-q4_k_M.Modelfile`. Real installs only use
  the WizardLM descriptor, and the file name is only a label, so this was left alone.
- The probe's request still asks for `num_predict: 32` and does not set `think: false`. A thinking
  model may spend the whole budget on reasoning; that is now accepted rather than failing, which is
  the behaviour this task asked for, but the probe still proves only that the model answered, not
  that it followed the "single word" instruction.

### Unverified

- No run against a real thinking model over the network. The accepted-shape behaviour is proven
  against a fake response of the exact shape Ollama produced earlier, not against a live `/api/chat`.
- The real WizardLM file and any WizardLM reply are still waiting on the download.

## Unit tests for the local-model installer — 2026-11-26 (s)

### Task

Add unit tests for `desktop/electron/local-model.cjs` using a fake `fetch`: resuming from a partial
file, a 416 with a complete file, a server that ignores `Range`, a digest mismatch deleting the file,
and an empty reply failing the probe — with nothing downloaded for real and no installed model
touched. The WizardLM download was left running throughout.

### New file

`desktop/test/local-model.test.cjs` — `node:test` + `assert/strict`, matching the other desktop suites
(`'use strict'`, a header comment stating the contract, `os.tmpdir()` workspaces removed in `t.after`).

No production code changed. The module already accepts `fetchImpl` on `downloadModel`,
`installWizardLM` and `probeModel`, so nothing is monkey-patched and `globalThis.fetch` is never
replaced: a 36-byte `PAYLOAD` descriptor stands in for the 4 GB GGUF, `bytes` is its length, and its
SHA-256 is computed in the test rather than copied from the real model.

### What each test pins

1. **Resume.** 5 of 36 bytes on disk → the one request carries `range: bytes=5-`, the result reports
   `resumed: true` and `downloaded: 31`, and the finished file deep-equals the payload — which fails
   if the prefix is written twice.
2. **416.** Two subtests, because the honest behaviour differs by state:
   - *complete file*: `downloadModel` returns before calling `fetch` (`requests === 0`), reporting
     `{ completed: 36, total: 36, resumed: true, downloaded: 0 }` and one `downloading` progress event;
   - *partial file*: a 416 rejects with "could not be resumed" and leaves the 5 bytes in place, so a
     retry (or the user's manual delete) still has something to work with.
3. **`Range` ignored.** 5 bytes on disk plus a 200 carrying the whole body → `statSync(target).size`
   is 36, not 41, and the content is the payload. This is the guard that stops a resumed install from
   producing a corrupt file that still matches the expected length.
4. **Digest mismatch.** `installWizardLM` with a wrong `sha256` → rejects with "did not match the
   verified SHA-256", the directory is **empty** afterwards (neither the GGUF nor a Modelfile), and the
   injected `run` is never called — it throws if reached, so an accidental import fails the test
   loudly rather than running `ollama`.
5. **Empty probe.** `/api/chat` answers 200 with whitespace-only content → rejects with "empty reply";
   the same test asserts the request URL (`…/api/chat`, trailing slash on the base URL stripped), the
   model tag and `stream: false`, so the failure is about content rather than transport. A subtest
   then serves `message.content: 'ready'` and expects `{ model, text: 'ready' }`, so the probe cannot
   pass by always throwing.

### Verification (actual)

- `cd desktop && node --test test/local-model.test.cjs` → **8 tests, 8 pass, 0 fail**, `EXIT=0`
  (5 top-level tests, 3 subtests).
- `cd desktop && npm test` (all suites, `node --test`) → **101 tests, 101 pass, 0 fail**, `EXIT=0`,
  47.9 s. The 8 new tests are the only change to that count; no existing suite broke.
- Nothing real was fetched or imported: the temp dirs are under `os.tmpdir()` and removed, and
  `ollama list` afterwards still shows only `qwen3:1.7b` and `qwen3:4b-q4_K_M`.
- The live install was unaffected: `/tmp/wiz/install.log` moved from 34% to 37%
  (1,510,013,196 bytes) during the work, and the partial GGUF in `%APPDATA%` kept growing.

### Finding, deliberately not changed

The 416 success branch in `downloadModel` (`size === descriptor.bytes` after a 416) is unreachable: a
file that is already the full size returns at the `start === descriptor.bytes` check before any
request, and a 416 therefore always means bytes are missing. It is harmless defensive code, and the
tests pin the behaviour a caller can actually observe rather than the dead branch. Removing it is a
separate decision, not part of adding tests.

### Unverified

- The happy path of `installWizardLM` (import → probe → GGUF removed) is still uncovered; only its
  digest-mismatch failure is. Covering it needs a fake `run` plus a fake probe, which is worth adding
  if the Setup screen starts calling this function.
- Nothing here tests the real 4 GB file: no SHA-256 was checked against the actual GGUF, and no
  WizardLM request has ever succeeded. That still depends on the download finishing.

## Fresh-eyes review of the `install` entry point — 2026-11-26 (r)

### Task

Review the `require.main === module` block added to `desktop/electron/local-model.cjs` in (q):
simplify what is unnecessary, make progress output and exit codes behave when the run fails partway,
cut what is not needed. The download itself was left running.

### What changed (3 edits, entry point only)

1. **Progress is timed, not percentage-deduped.** The old guard printed a line per percent change.
   One percent of 4,081,009,920 bytes is ~40 MB, which at the measured 0.4–0.7 MB/s is 60–100 s of
   silence — indistinguishable from a hang in a 2-hour unattended log. It now prints a `downloading`
   line at most every 10 s (`if (progress.status === 'downloading' && now - lastProgressAt < 10_000)
   return`), and every other status always prints because the guard is scoped to `downloading`.
   This replaced `lastPercent`, so the block is no shorter but no longer goes quiet.
2. **Failure messages carry the signal and the file location.** `child.on('exit', (code, signal))`
   reports `failed (SIGKILL)` instead of the old `exited with null` when `ollama` is killed; and after
   `install failed: …` the block prints `Model file kept at <path>; run this command again to resume
   or re-import.` **only when that GGUF exists**, so it stays quiet after a digest mismatch (which
   deletes the file) and appears exactly where it helps: a failed `ollama create` or probe, with a
   complete 4 GB file already on disk.
3. **The log opens with the tag and folder** (`installing wizardlm-uncensored:7b-q4_k_m into <dir>`),
   so an old log is readable without knowing which env vars were set.

Exit codes were already right and are unchanged: `.then` leaves the code at 0, `.catch` sets
`process.exitCode = 1` (never `process.exit()`, so Node flushes stdout to a pipe or file first), and
Ctrl+C keeps Node's default SIGINT handling, which leaves a valid partial file that the next run
resumes. No `--keep-gguf` flag, progress bar, byte formatter, speed estimate or SIGINT handler was
added.

### Verification (actual)

- `node --check desktop/electron/local-model.cjs` → `SYNTAX_OK`, exit 0.
- Throttle logic exercised on a synthetic sequence: `checking` → two `downloading` ticks inside 10 s
  (suppressed) → one past 10 s (printed) → `verifying`/`creating`/`testing`/`ready` (all printed, none
  swallowed by the time guard). Output: `checking 10%`, `downloading 12%`, `verifying 100%`,
  `creating 100%`, `testing 100%`, `ready 100%`.
- Failure path run for real with an impossible folder (`AURA_MODEL_DIR` pointing *through* a file):
  `install failed: ENOTDIR: not a directory, mkdir '…\package.json'`, `EXIT=1`, one line on stderr,
  no stack trace, and the "model file kept" line correctly absent. `package.json` unchanged.
- The live 4 GB install (started in (q)) was not touched: at review time its log showed `downloading
  34% (1387612499/4081009920)` and the partial GGUF on disk was 1,421,395,029 bytes. It keeps the
  old, percent-based cadence because the module was already loaded; the new cadence applies to the
  next run.

### Unverified

- The "model file kept" line is not exercised end-to-end: it needs a verified 4 GB GGUF followed by a
  failing `ollama create` or probe, and there is no model yet. Only the `fs.existsSync` guard and the
  template string are reasoned about, not observed.
- The `signal` branch of the `run` helper is unexercised — no `ollama` process was killed mid-import.
- SHA-256 verification, `ollama create` and any WizardLM reply remain impossible until the download
  finishes.

### Note on the test itself

The first failure test used Git Bash's `$(pwd)`, i.e. `/c/Users/…`, which Node (a native Windows
binary) resolves as `C:\c\Users\…`. That created a stray tree at `C:\c\…\package.json\models\` with a
5 MB partial GGUF before the 30 s timeout stopped it. The whole `C:\c` tree was confirmed to contain
only that test output (created the same minute), removed, and re-checked as gone; the repo's
`package.json` was never touched. The retest used an explicit `C:/…` path.

### Left alone deliberately

Everything below the entry point (`downloadModel`, `sha256File`, `createModel`, `probeModel`,
`installWizardLM`, `modelfile`, `preferredModelAfterInstall`), the `OLLAMA_HOST` → `http://host:port`
convention (Ollama's own format has no scheme), the `APPDATA`/`os.homedir()` fallback, `stdio:
'inherit'` for `ollama` output, and the optional `logger`/`keepGguf` parameters, which the Setup path
uses and the CLI simply does not pass.

## WizardLM install on the PC — download running, not yet imported — 2026-11-26 (q)

### Task

Resume the partial `WizardLM-7B-uncensored.Q4_K_M.gguf` download, verify its SHA-256, import it into
Ollama as `wizardlm-uncensored:7b-q4_k_m`, and send one real request.

### Reused, not rewritten

`desktop/electron/local-model.cjs` already contained the whole pipeline (`downloadModel` with `Range`
resume and a guard against servers that ignore `Range`, `sha256File`, `createModel` → `ollama create`,
`probeModel` → `/api/chat`). The only change was an `install` entry point at the bottom of that file
(`require.main === module`), node builtins only, so the same code path can be run without Electron:

```
node desktop/electron/local-model.cjs install     # AURA_MODEL_DIR / OLLAMA_HOST override the defaults
```

That file is **untracked** in git (a previous session created it), so nothing was committed; the
working tree keeps it exactly as found plus the entry point.

### State at hand-off

- Stray `llama-server` (LM Studio's Q4_K_S, PID 16720, ~3.9 GB RAM) was stopped to free memory for the
  Ollama import and probe. `127.0.0.1:1234` now refuses connections.
- Download resumed from the existing partial at 61,116,416 bytes and is **still running** (node, PID 764,
  log `/tmp/wiz/install.log`). It resumes rather than restarting because Hugging Face answered 206.
- **Measured link:** ~0.37–0.68 MB/s to `huggingface.co` and ~0.21 MB/s to Cloudflare, i.e. the
  connection itself is the bottleneck (~4–5 Mbps). `hf-mirror.com` was 0.13 MB/s and four parallel
  range requests got 0.06 MB/s while sharing the link, so no mirror, extra connection or new downloader
  would finish this meaningfully sooner.
- Ollama 0.40.17 is running and reachable at `127.0.0.1:11434`.

### Not done (do not describe as working)

- **SHA-256 not yet checked, nothing imported, no WizardLM request has ever been answered.** The file is
  incomplete, so `ollama list` still shows only `qwen3:1.7b` and `qwen3:4b-q4_K_M`.
- On completion the running process does the rest itself: verifies the digest against
  `4280add7…dc6baf`, writes the Modelfile, runs `ollama create wizardlm-uncensored:7b-q4_k_m`, probes it
  with `/api/chat`, then deletes the GGUF (Ollama keeps its own copy). A digest mismatch deletes the
  file and imports nothing.

### Partially validated in the meantime

- `modelfile()` prints the expected `FROM ./WizardLM-7B-uncensored.Q4_K_M.gguf`, the Vicuna
  `USER:`/`ASSISTANT:` template, `temperature 0.7`, `num_ctx 4096`.
- `probeModel()` against `qwen3:1.7b` returned HTTP 200 with `eval_count: 32` and
  `done_reason: "length"` but **empty** `content` — qwen3 spends the 32-token budget inside its
  `thinking` block (137 chars). So the probe's transport works and its strictness is correct; it simply
  cannot be demonstrated on a thinking model. WizardLM emits no thinking block.
- Minor wart left alone: `probeModel`'s failure text says "WizardLM" even when probing another model.

### Next steps

1. Watch `/tmp/wiz/install.log`; it ends with `EXIT:<code>` and, on success, a `model:`/`reply:` pair.
2. `ollama list` must then show `wizardlm-uncensored:7b-q4_k_m` (~4.1 GB).
3. If the run died (sleep, reboot, disconnect), re-run the same command: it resumes from the bytes on
   disk. A truncated or corrupt file fails the digest and is deleted, so re-running is safe.
4. Only then point the phone at it (`lmStudioBaseUrl`/Ollama endpoint on the PC, `AiProvider.OLLAMA`,
   model tag above) — that step is still untouched.

## Fresh-eyes simplification of the WizardLM changes — 2026-11-26 (p)

Reviewed the four pieces of entry (n)/(o) for redundancy and simplified them without changing what
they decide. Everything here is **uncommitted**, on top of the still-uncommitted routing work.

### Removed

- `OllamaEndpointPolicy` checked `10.0.2.2` twice: once to reject it on a phone, then
  `emulatorHost = isAndroidEmulator && host == "10.0.2.2"` to re-allow it on an emulator. The two
  checks are now one branch (`if (host == "10.0.2.2") { if (!isAndroidEmulator) reject } else if (!isPrivate(host)) reject`),
  so the host is decided once and the flag that undid the first decision is gone.
- `OllamaModelSelectionPolicy.resolve()` and `isAvailable()` each re-implemented the same
  exact-then-alias lookup. Both now call one private `listedName(models, requested)`.
  `installedNames()` was a one-line alias for `map { it.name }` and is deleted; its single caller
  maps inline.
- `missingModelMessage()` repeated "Aura did not switch models on its own." in both branches. The
  sentence is now outside the branch and only the WizardLM-specific note is conditional. `take(6)`
  became the named `MAX_LISTED_MODELS`.
- `PreferredLocalModel.adoptInstalled()` was **dead production code** — nothing in `main/` called
  it, and it restated the rule `resolve()` already enforces (prefer WizardLM only when nothing was
  saved). Deleted with its test and with `LEGACY_DEFAULT_TAG`/`FAMILY`, which only it used. The
  identity constants (`TAG`, `SOURCE_REPO`, `SOURCE_FILE`, `EXPECTED_BYTES`, `SHA256`) stay: they
  are the verified-artefact record and `T1000SettingsDefaultsTest` pins them.
- The `lastResponseLabel` if/else in `ChatViewModel` is one expression now.

### Kept deliberately

- The `when` in `providerLabel` still has an `AiProvider.AUTOMATIC` arm even though the router
  never records `AUTOMATIC` as an answering provider: Kotlin needs the `when` exhaustive, and
  replacing a live-looking label with an `error()` would be worse.
- `OllamaLocalChatStatusPolicy.message()` matches the selected model case-sensitively while the
  selection policy is case-insensitive. That predates this work and changing it alters a message
  decision, so it is left as a follow-up rather than folded into a simplification.

### Verification

`./gradlew :app:testDebugUnitTest` (from the repo root — the wrapper is at the root, `:app` maps to
`android/app`) over the six affected suites: **BUILD SUCCESSFUL, exit 0, 100 tests, 0 failures,
0 skipped** (`OllamaSettingsDiscoveryPolicyTest` 39, `ChatViewModelTest` 24, `OllamaEndpointPolicyTest`
15, `T1000SettingsDefaultsTest` 10, `ActiveProviderPolicyTest` 8, `PrivateNetworkAddressPolicyTest` 4).
Behaviour is unchanged: every assertion that pinned the old logic still passes, and the only deleted
test covered the deleted `adoptInstalled`.

## Hunk-scoped commit of the Android WizardLM change — 2026-11-26 (o)

Committed only the part of entry (n) that is independent of the large unrelated uncommitted work
sitting in the same files. Nothing was staged wholesale; `ChatScreen.kt`, `OllamaEndpointPolicy.kt`
and `SettingsRepository.kt` were staged with hand-selected hunks applied to the index
(`git apply --cached`), so the other sessions' edits stay in the working tree and out of the commit.

### In the commit

| File | What |
| --- | --- |
| `data/settings/PreferredLocalModel.kt` (new) | Verified WizardLM identity: tag, display name, source repo/file, 4,081,009,920 bytes, SHA-256, legacy Qwen tag, `isPreferred`, `adoptInstalled`. |
| `data/settings/SettingsRepository.kt` | One line: `DEFAULT_OLLAMA_MODEL = PreferredLocalModel.TAG` (was `"qwen3:1.7b"`). |
| `ui/settings/OllamaSettingsDiscoveryPolicy.kt` | `resolve()` returns null for a saved-but-missing model instead of substituting; prefers WizardLM only when nothing was saved; `installedNames()`; `missingModelMessage` takes the installed list, names the model and says Aura did not switch. |
| `data/remote/ollama/OllamaEndpointPolicy.kt` | One hunk: refuses public hosts for local Ollama because it has no sign-in. |
| `data/remote/ollama/PrivateNetworkAddressPolicy.kt` (new) | **Required dependency, not written in this task** (dated 2026-11-22): the shared private-IPv4 check the guard above calls, including Tailscale 100.64/10. Included because the guard cannot compile without it. |
| `ui/chat/ChatUiState.kt` | `lastResponseLabel` field. |
| `ui/chat/ChatScreen.kt` | One hunk: renders the "Last reply · provider · model" line. |
| `test/.../OllamaSettingsDiscoveryPolicyTest.kt`, `test/.../OllamaEndpointPolicyTest.kt` | The no-substitution, WizardLM-preference, missing-model-message and public-host-refusal tests. |

### Deliberately left uncommitted (still in the working tree)

- `ui/chat/ChatViewModel.kt` — the behaviour change (no auto-switch, last-reply label, installed list
  in the missing-model message). Every one of those lines calls helpers introduced by the unrelated
  routing rework in the same file (`providerLabel`, `ProviderFallbackPolicy.configuredModels`,
  `AiProvider.LM_STUDIO`/`AUTOMATIC`). Staging them alone would either not compile or drag that
  rework in. **So the committed tree changes the default and the discovery policy, but the chat
  view model still auto-switches until this file is committed.**
- `test/.../ChatViewModelTest.kt` — its missing-model test asserts the behaviour above, so committing
  it would commit a failing test.
- `test/.../T1000SettingsDefaultsTest.kt` — mixes this change with the `AUTOMATIC` provider default
  from the other work.
- `test/.../ActiveProviderPolicyTest.kt` (untracked) — pre-existing file (policy dated 2026-11-20)
  that this task only appended to.
- Everything else in `git status`: unchanged by this task and untouched.

### Verification

- Staged hunks reviewed with `git diff --cached`: they contain only the changes listed above.
- The staged set was audited for closure — every symbol the committed code references
  (`PreferredLocalModel.TAG`, `PrivateNetworkAddressPolicy.isPrivateIpv4`, `lastResponseLabel`, the
  three-argument `missingModelMessage`) is itself staged, and `assertTrue` was already imported in
  the endpoint test at HEAD.
- **No Gradle build was run against the committed tree.** The earlier 125-test run covered the
  working tree, not this subset, so the commit is statically checked, not compiled. Run
  `:app:compileDebugKotlin` (or the affected unit tests) on a clean checkout of this commit before
  relying on it.

## Android client for WizardLM on the PC — 2026-11-26 (n)

Branch `feature/desktop-app`, remote `origin` = `https://github.com/ferreiraeshawn8209-app/aura-ai.git`.
**The Android code below is deliberately not committed.** Those files already held substantial
uncommitted work from earlier sessions (`SettingsRepository.kt` +137 lines, `ChatScreen.kt` +152 lines,
`ChatViewModel.kt` 132 changed against HEAD), so staging those paths would have mixed another session's
work into this task. Only this handover and `PROJECT_STATUS.md` are committed. Nothing was pushed, no
APK was built, and nothing was installed.

### Task

Connect the HONOR 90 Lite (Dimensity 6020, 8 GB RAM, 256 GB) to WizardLM Uncensored on the Windows PC,
prioritising reliable remote inference, voice interaction, conversation continuity and connection
recovery; investigate native execution but benchmark before enabling it; never substitute Qwen
silently; always display the model that actually answered.

### Model identity verified on 2026-11-26

- `TheBloke/WizardLM-7B-uncensored-GGUF`, file `WizardLM-7B-uncensored.Q4_K_M.gguf`, **4,081,009,920
  bytes**, SHA-256 `4280add7a95263033bfe6344f67eb96d78a2b265c20bd96f0445e0f5f1dc6baf` (the Hugging Face
  LFS oid), quantised from `QuixiAI/WizardLM-7B-Uncensored` (Eric Hartford's repository; the old
  `ehartford/WizardLM-7B-Uncensored` path redirects there). Licence `other` on the base card (a
  Llama-derived model on the unfiltered WizardLM dataset); the GGUF repository ships no separate
  licence file.
- Ollama tag Aura uses: `wizardlm-uncensored:7b-q4_k_m`.

### Changes (Android)

- `data/settings/PreferredLocalModel.kt` (new) — tag, family, display name, source repo/file, exact
  byte count and SHA-256, `isPreferred()`, and `adoptInstalled()` (adopts WizardLM only when the PC
  lists it and the saved value is blank or the legacy Qwen default).
- `data/settings/SettingsRepository.kt` — `DEFAULT_OLLAMA_MODEL` is now the WizardLM tag.
- `ui/settings/OllamaSettingsDiscoveryPolicy.kt` — `OllamaModelSelectionPolicy.resolve()` returns null
  for a saved model the PC does not list instead of substituting another model; it prefers WizardLM
  only when nothing was saved; `missingModelMessage()` now names the model, lists the tags the PC does
  have and says Aura did not switch models on its own.
- `data/remote/ollama/OllamaEndpointPolicy.kt` — local Ollama must be a private IPv4 address (RFC1918
  or Tailscale 100.64/10); loopback stays limited to the explicit ADB tunnel; public hosts are refused
  because Ollama has no sign-in.
- `ui/chat/ChatViewModel.kt` — removed the automatic switch to another installed model; kept alias
  canonicalisation (`qwen3:4b` → `qwen3:4b-q4_K_M`, the same model); passes the installed list into the
  missing-model message; exposes the provider/model that actually answered.
- `ui/chat/ChatUiState.kt`, `ui/chat/ChatScreen.kt` — a "Last reply · provider · model" line, so a cloud
  fallback is never presented as the PC model.
- Tests updated: `T1000SettingsDefaultsTest`, `OllamaSettingsDiscoveryPolicyTest`,
  `OllamaEndpointPolicyTest`, `ChatViewModelTest`, `ActiveProviderPolicyTest`.

### Checks actually run

| Check | Result |
| --- | --- |
| `./gradlew :app:testDebugUnitTest --tests "com.aura.ai.data.settings.*" --tests "com.aura.ai.data.remote.ollama.OllamaEndpointPolicyTest" --tests "com.aura.ai.ui.chat.ChatViewModelTest" --tests "com.aura.ai.ui.settings.OllamaSettingsDiscoveryPolicyTest"` | BUILD SUCCESSFUL, EXIT 0, 8m21s; **15 suites / 125 tests / 0 failures / 0 errors** |
| Earlier broader run including every `com.aura.ai.data.remote.ollama.*` suite | 168 tests, 4 failed (3 of them expected the old Qwen default, 1 was a bad assertion in the new test), all fixed and rerun green above |
| First attempt | failed on a Gradle file-lock race with a daemon left by a killed run (`Unable to delete ... kotlin-classes/debug`), not a code error; `gradlew --stop` then a clean rerun |

### Not verified

- **No Android device is attached** (`adb devices` is empty): nothing was installed, rendered, spoken or
  measured on the HONOR 90 Lite. Voice, LAN pairing, ADB-tunnel recovery and battery/heat behaviour are
  code-level only.
- **The PC does not have WizardLM installed.** Only a 61 MB partial download sits at
  `%APPDATA%\Aura T1000\models\WizardLM-7B-uncensored.Q4_K_M.gguf` (the download was stopped when the
  desktop work was paused). No request to WizardLM has ever succeeded from any client.
- The private-network restriction removes plain-domain/`https://host` endpoints that the earlier tests
  accepted; that is deliberate, and no real proxy endpoint was tested.

### Native WizardLM on the phone — investigated, not enabled

- Weights are 4.081 GB. A Llama-2-7B-class KV cache at 4k context is about 2 GB (32 layers × 32 heads ×
  128 dim × 2 for K/V × 2 bytes × 4096 tokens), so the process needs roughly 6 GB resident. On an 8 GB
  phone with ~3–4 GB typically available to apps, Android's low-memory killer would reclaim it or the
  device would thrash.
- Dimensity 6020 is 2× Cortex-A76 2.2 GHz + 6× Cortex-A55; CPU-only 7B Q4 throughput is expected in the
  low single-digit tokens/s at best.
- Conclusion: remote-only for now. If it is ever attempted: mmap, a smaller quant, ≤2k context, a
  Vulkan/Mali-G57 backend, and measure RSS, tokens/s, thermal-zone temperature and mAh per 100 tokens
  **on the device** before enabling anything. None of those measurements exist yet.

### Connection security

Ollama has no authentication of its own, so Android now refuses any non-private endpoint and only talks
over the private LAN/Tailscale address or the user-started ADB tunnel. The authenticated PC agent
(port 3002, bearer pairing code) remains the only authenticated LAN surface; inference still goes to
Ollama directly, which is why the address restriction matters.

### Pending from the interrupted desktop turn

- `desktop/electron/local-model.cjs` (new, not referenced by anything) and `desktop/.gitignore`
  (`.models/`) are uncommitted. The desktop default model is still Qwen and the installer is not wired
  into IPC or the Setup screen. The 61 MB partial GGUF can be resumed to finish the install.

### Next steps

1. Finish the 4 GB download on the PC, import it with `ollama create` under the tag, and confirm one
   real reply before calling it active.
2. On the phone: pair, build and install a debug APK (owner approval for that exact build is still
   required), then test LAN chat, voice, airplane-mode recovery and the tunnel.
3. Only then consider an authenticated streaming inference proxy on the PC agent instead of direct
   Ollama over the LAN.

## Real Ollama pull from Setup, stopped mid-download — 2026-11-26 (m)

Branch `feature/desktop-app`. Committed with this entry; nothing under `android/` or `app/` was touched,
nothing was pushed, and no installer was built.

### Task

Start a real pull of a small model from the Setup screen against the local Ollama and stop it mid-download, so the
pull path is exercised for real instead of against a stub, then report what actually happened.

**Correction to (k) and (l):** their lines saying no real pull was started or stopped are superseded by this entry.
The pull, the progress stream, the Stop button and the abort all ran against the real app and the real Ollama.

### How it was run

- Ollama 0.40.17 on `http://127.0.0.1:11434`, with `qwen3:1.7b` and `qwen3:4b-q4_K_M` installed. Neither was touched.
- The default model (`qwen3:4b-q4_K_M`) is installed, so Setup would have hidden Pull. The app was therefore started
  with a throwaway `--user-data-dir` holding only `{"ollamaModel":"qwen3:0.6b"}` (523 MB, 4 layers, not installed).
  `app.info().dataDir` confirmed that profile; the real `%APPDATA%\Aura T1000\` was never opened.
- Real `electron .` (no smoke flag) with `--remote-debugging-port=9333`, driven over CDP: read the Setup DOM,
  clicked `#setup-pull`, sampled the DOM, clicked `#setup-stop-pull`. A second subscriber on
  `window.aura.providers.onPullProgress` recorded every event verbatim. The throwaway profile, driver and result
  file were deleted afterwards; no app code was changed.

### What happened

Run 1 stopped at the first byte event — 1,369 / 522,640,096 bytes, 0%, 20 events — which is real but not
representative, so it was repeated and cancelled at a visible percentage.

Run 2, recorded:

| Moment | Observed |
| --- | --- |
| Before the pull | chip `Model missing`; "Ollama is running, but qwen3:0.6b is not installed yet."; Pull visible, Stop hidden |
| Progress | **725** `setup:pullProgress` events in 45.7 s, all with the same `requestId`: `starting` (0/0), `pulling manifest` (0/0), then `pulling 7f4030143c1c` once per chunk at roughly 16/s (~64 KB per event), each `{requestId, model, status, completed, total}` |
| Stop pressed | 20,049,509 / 522,640,096 bytes = 3.83%, shown as "pulling 7f4030143c1c · 4%", bar width 4% |
| 10 ms after Stop | text "Pull stopped.", toast "Pull stopped.", Stop hidden, Pull visible again, bar width back to 0% |
| After the abort | no further event; `cancelPull` with the same id returns `{stopped:false}`, so the id was released |
| Main log | `INFO An Ollama model pull was stopped. {"model":"qwen3:0.6b"}` |
| Afterwards | `setup:status` reachable, `modelReady:false`; `GET /api/tags` still lists only the two original models |

The bar dropping to 0% with the "Pull stopped." text is existing behaviour: `setProgress` reads `pulling?.percent`
after `pulling` has been cleared, so it draws 0 for the final message. Cosmetic, left unchanged.

### Not verified / side effects

- No pull was allowed to complete, so the success path and the "is ready" toast were not exercised live.
- The abort is the renderer's fetch being aborted. Ollama's own log was not inspected, so an immediate server-side
  stop is inferred from the app's log line and the absent model, not observed.
- Ollama keeps the ~20 MB partial blob for resume; it is not a registered model and nothing was deleted. A later
  pull of `qwen3:0.6b` will resume from it.
- No screenshot was taken; the evidence is DOM text, the recorded event payloads and the log line. Only one model
  and one size were tried, and the real profile and its saved settings were not used.

## Desktop main-process test for the pull id and cancel ordering — 2026-11-26 (l)

Branch `feature/desktop-app`. Committed with this entry; nothing under `android/` or `app/` was touched,
nothing was pushed, and no installer was built.

### Task

Add a main-process test for the pull id and cancel ordering in `ipc.cjs`, so the id-acceptance branch and the
duplicate-id branch are exercised instead of only reasoned about. The request called it the duplicate-id
*replacement*; entry (k) replaced that silent substitution with a refusal, so the test covers the refusal.

### Changes

- `desktop/test/ipc-pull.test.cjs` (new, 1 test + 3 subtests) — loads the real `electron/ipc.cjs` with
  `require('electron')` replaced by a stub (no-op `shell`, and an `ipcMain.handle` that records the handlers), so
  the registered `providers:pullModel` / `providers:cancelPull` handlers can be called directly. `providers.`
  `pullOllamaModel` is replaced by a stub that stays pending until the test settles it and rejects with an
  `AbortError` when its signal aborts, so no download and no socket is involved. Covers:
  1. the pull runs under the renderer's id, the `starting` progress event carries that same id, and the result
     echoes it;
  2. a cancel sent with no `await` in between — before any progress event — still returns `{stopped:true}` and
     aborts the download, which only holds because `ACTIVE_PULLS` is filled synchronously;
  3. a missing, malformed (`short`, `has space`, 65 characters) or already-running id is refused with the
     handler's own error instead of being replaced, the running download is not restarted, and the id is usable
     again once that pull ends.
  Every handler call is wrapped in `answer()`, which rejects after 1.5 s instead of leaving the runner waiting on
  a promise that never settles. The first draft of this test hung for 295 s on the ordering break, which is what
  prompted the guard; it now fails in about 2 s.
- `desktop/README.md` — test row 89 → 93, and a row for the new main-process check.

### Checks actually run

| Check | Result |
| --- | --- |
| `node --test test/ipc-pull.test.cjs` | 4 tests, 4 pass, 0 fail |
| `npm test` | 93 tests, 93 pass, 0 fail |
| `npm run smoke` | `ok:true`, exit 0, 7 screens, `pageErrors: []` |
| Deliberate break: `ACTIVE_PULLS.set` moved after an `await Promise.resolve()` | exit 1 in 2.0 s; "can be stopped before any progress event has been delivered" and "refuses an unusable id instead of replacing it" fail; restored from a copy and the suite returned green (93/93) |
| Deliberate break: id check replaced with `if (false)` | exit 1; "refuses an unusable id instead of replacing it, and frees it afterwards" fails; restored from a copy and the suite returned green (93/93) |

### Not verified

- `electron` is stubbed, so the real `ipcMain` wiring and `preload.cjs` are still not exercised; only the
  handler bodies are.
- No real Ollama pull was started or stopped, and no model was downloaded.
- The subtests share one registered handler set and the module-level `ACTIVE_PULLS`, as a running app does; each
  subtest cancels or settles its own pull.

## Desktop Setup: leaving mid-pull always cancels, unused progress state removed — 2026-11-26 (k)

Branch `feature/desktop-app`. Committed with this entry; nothing under `android/` or `app/` was touched,
nothing was pushed, and no installer was built.

### Task

In the desktop Setup screen, remove the unused `progressNote` state and make leaving the screen mid-pull
reliably stop the download even if no progress event has arrived yet, keeping the existing behaviour and tests
intact.

### Changes

- `desktop/src/renderer/views/setup.js` — `progressNote` removed: it was written by `setProgress`, cleared by
  `hideProgress` and never read. The pull takes its id from `crypto.randomUUID()` at the moment **Pull model** is
  pressed, and `pullModel(model, pulling.requestId)` passes it, so the cleanup that already runs when leaving the
  screen always has an id to cancel with. The old code only learned the id from the first `setup:pullProgress`
  event, which is why an immediate exit left the download running. `main.cjs` registers the `aura` scheme with
  `secure: true`, so the renderer is a secure context and `crypto.randomUUID` needs no fallback.
- `desktop/electron/ipc.cjs` — `providers:pullModel` uses the id the renderer sent and refuses a missing,
  malformed or already-active one instead of silently replacing it, so the id the screen cancels with is always
  the id the pull registered, and the renderer never has to re-learn an id from a progress event. `ACTIVE_PULLS`
  is filled synchronously before the handler's first `await`, and IPC from one renderer is delivered in order, so
  a cancel sent after the pull has been requested always finds the controller.
- `desktop/electron/preload.cjs`, `desktop/src/renderer/api.js` — `pullModel(model, requestId)` forwards the id.
- `desktop/test/setup-view.test.cjs` (new, 1 test) — loads the real Setup view in jsdom with a stub bridge whose
  `pullModel` never settles; asserts that leaving with no pull in flight cancels nothing, then that leaving while
  a pull is in flight and no progress event has been sent calls `cancelPull` with the id the screen passed to
  `pullModel`.
- `desktop/README.md` — test section and the verified table updated (89 tests).

### Checks actually run

| Check | Result |
| --- | --- |
| `node --check electron/ipc.cjs`, `node --check electron/preload.cjs` | clean |
| `node --test test/setup-view.test.cjs` | 1 test, 1 pass, 0 fail, 4.6 s |
| `npm test` | 89 tests, 89 pass, 0 fail |
| `npm run smoke` | `ok:true`, exit 0; Setup screen 795 characters, no page errors |
| Deliberate break | `requestId: crypto.randomUUID()` → `requestId: ''` made the new test fail with "the screen must know the pull id before any progress event" and exit 1; restored from a copy and the suite returned green (89/89) |

### Not verified

- The IPC side is not unit-tested (`npm test` has no Electron): the id check (refusing a missing, malformed or
  duplicate id) and the cancel-after-request ordering are reasoned from the code, not exercised.
- No real pull was started or stopped, and no model was downloaded; the stub `pullModel` never settles, so the
  test covers the leave-and-cancel path only.

## Desktop conversation behaviour test; smoke probe and CI tightened — 2026-11-26 (j)

Branch `feature/desktop-app`. Committed with this entry; nothing under `android/` or `app/` was touched,
nothing was pushed, and no installer was built.

### Task

Two parts. First, review the six-screen smoke probe and the desktop CI workflow with fresh eyes, removing
redundant waits and checks while keeping the probe green and its deliberate-break failure path intact. Second,
the probe only proves the Conversation screen draws: add a test that drives a scripted chat turn with a stubbed
provider and asserts markdown-on-completion, the duplicate "Stopped." and the fallback chip.

### Changes

- `desktop/test/chat-turn.test.cjs` (new, one test with three subtests) — boots the real renderer (`app.js`,
  `api.js`, `views/chat.js`) in jsdom with `window.aura` replaced by a stub whose `chat.send` replays a scripted
  event stream. It types into `#chat-input`, clicks Send/Stop, and asserts on the resulting DOM. Because
  `desktop/` is a CommonJS package, the renderer is copied to a temp folder with `{"type":"module"}` so Node can
  load it as ES modules. The 15 s status-bar interval is stubbed out for the test and restored, otherwise the
  interval outlives the window and the test process never exits.
- `desktop/package.json` — `jsdom` `^31.0.1` as a devDependency (test only, no runtime change, no lock file added).
- `desktop/electron/main.cjs` — probe simplifications: dropped the 500 ms settling wait before the navigation read
  (the per-view wait already covers boot attaching the handlers), dropped the trailing dashboard click and its
  300 ms wait (nothing is measured after the loop), and removed `bodyCharacters` and `renderedViews` from the
  result and the pass condition, because the per-view check (every screen rendered, at least 40 characters, no
  render notice) already implies both.
- `.github/workflows/desktop-ci.yml` — job timeout 45 → 30 minutes; dropped the redundant `if: success()` on the
  artifact upload, which is already the default.

### What the new test covers

| Subtest | Assertion |
| --- | --- |
| Markdown on completion | While the deltas are arriving the reply is plain text (`**Bold** and \`code\``, no `<strong>`/`<code>`); after `done` the same node contains `<strong>Bold</strong>` and `<code>code</code>`, no longer carries `data-streaming`, and its meta line names the provider. |
| One "Stopped." | Clicking Stop calls `chat.stop` with the turn's request id; after `cancelled` the workspace contains the string "Stopped." exactly once, there is no extra `.notice--warn`, the status line is `Ready`, and Send is back while Stop is hidden. |
| Fallback chip | A turn whose result carries `fellBack: true` leaves `Route: OpenRouter (fallback)` and `Model: openai/gpt-4o-mini` in the status bar; the next local turn shows `Route: Local Ollama` with no "fallback". |

### Checks actually run

| Check | Result |
| --- | --- |
| `node --check desktop/electron/main.cjs` | clean |
| `node --test test/chat-turn.test.cjs` | 4 tests (1 parent + 3 subtests), 4 pass, 0 fail, 4.4 s, process exits on its own |
| `npm test` | 88 tests, 88 pass, 0 fail |
| `npm run smoke` | `ok:true`, exit 0; 7 screens (191–1970 characters), `pageErrors: []`, 12 bridge namespaces |
| Deliberate break, smoke | throwing in `renderTools` → `ok:false`, `error: "tools: This screen failed to render: smoke probe check"`, exit 1; restored with `git checkout`, then green again |
| Deliberate break, chat-turn | all three defects reintroduced (markdown → `textContent`, unconditional `chatError`, `(fallback)` removed) → all three subtests failed, exit 1, the "Stopped." assertion reporting it appeared 2 times; restored with `git checkout` |
| Desktop CI workflow | Edited; still never run on a GitHub runner |

### Not verified

- The stub sits at the bridge (`window.aura`), so `ipc.cjs`, `agent.cjs` and `providers.cjs` are not in this test's
  loop; their own unit tests still cover them.
- jsdom is not Chromium: the test proves the renderer's logic and DOM output, not CSS, layout or real Electron
  behaviour. `npm run smoke` still covers the real Electron render.
- The three behaviours were only ever seen through this stub and the earlier manual review; no live provider turn
  was driven through the screen.
- No installer rebuild, no push.

## Desktop first-run setup: model pull, key pointer, recognizer and voice checks — 2026-11-25 (i)

Branch `feature/desktop-app` @ `4ef147c`. Committed with this entry; nothing under `android/` or `app/` was
touched, nothing was pushed, and no installer was built.

### Task

A fresh install could still fail on the first message: the configured Ollama model may not be pulled, and no
cloud key or microphone is set. Add a first-run setup that checks Ollama, offers to pull the configured model,
tests the recognizer and voice, and points at key entry; document it in the desktop README.

### Changes

- `desktop/electron/setup.cjs` (new) — `collectSetup` returns one checklist: Ollama reachability, latency and
  installed models, whether the configured model is present, cloud-provider readiness, and the voice
  configuration. It is read-only and never starts the recognizer, so the screen can check it on load.
- `desktop/electron/providers.cjs` — `pullOllamaModel` streams `POST /api/pull` (NDJSON) and passes
  `{status, completed, total}` to the caller; a stream that ends without `status: "success"` is reported as
  incomplete rather than as success. `cloudConfig` is exported so the checklist uses the same readiness wording
  as chat.
- `desktop/electron/ipc.cjs` — `setup:status`, `providers:pullModel` (streams `setup:pullProgress`, one pull per
  request id) and `providers:cancelPull`. The model string is validated and pulls are logged.
- `desktop/electron/settings.cjs` — `setupDismissed` (default `false`, boolean-validated).
- `desktop/electron/preload.cjs`, `desktop/src/renderer/api.js` — `providers.pullModel` / `cancelPull` /
  `onPullProgress` and the `setup` namespace (12 bridge namespaces now).
- `desktop/src/renderer/views/setup.js` (new) — four panels: local model with Pull/Stop/Get Ollama and a progress
  bar, the cloud-key pointer to Settings → Provider routing, the recognizer test, and the voice test phrase;
  Finish and Skip both set `setupDismissed`, and leaving the screen cancels an active pull.
- `desktop/src/renderer/index.html`, `app.js`, `styles.css` — Setup rail item, `setup` route, first boot lands on
  Setup while `setupDismissed` is false, and the progress-bar styles.
- `desktop/test/setup.test.cjs` (new, 6 tests), `desktop/test/providers.test.cjs` (+3 pull tests), and a
  “First run” section in `desktop/README.md`.

### Checks actually run

| Check | Result |
| --- | --- |
| `node --check` on all 17 main-process modules | clean |
| `npm test` | 84 tests, 84 pass, 0 fail |
| `npm run smoke` | `ok:true`, exit 0; 7 screens including setup (1140 characters), `pageErrors: []`, 12 bridge namespaces |
| `setup:status` live | Ollama reachable in 27 ms with `qwen3:1.7b` and `qwen3:4b-q4_K_M` installed, the configured model ready, no cloud key |
| Recognizer probe live | `{"ok":true,"recognizers":[{"culture":"en-US","description":"Microsoft Speech Recognizer 8.0 for Windows (English - US)"}],"error":""}` |
| Model pull | Unit-tested against a simulated NDJSON stream: progress, success, an error line, an incomplete stream and an unreachable server. Not run against a real download. |

The two live checks were made by temporarily adding the call to the smoke probe in `main.cjs` and then restoring
the file with `git checkout` (verified clean); the committed probe is unchanged.

### Not verified / open

- No real model pull: the configured model is already installed on this PC, so the download path depends on
  Ollama's own downloader and the network. Only the simulated stream is proven.
- The voice test phrase was not played, because it would make sound on this PC. The Windows voice path is
  unchanged, and ElevenLabs is still unverified without a key.
- The Setup buttons were not clicked through. The IPC calls behind them were exercised separately and the screen
  renders in the smoke run.
- The recognizer list was only seen with one `en-US` recognizer.

## Desktop smoke opens every screen, and Windows CI runs the desktop checks — 2026-11-25 (h)

Branch `feature/desktop-app` @ `c73cfbe` (the code commit for this task; this entry follows it on the same
branch). Nothing under `android/` or `app/` was touched, nothing was pushed, and no installer was built or run.

### Task

The desktop smoke test rendered the dashboard only, so the three defects fixed in entry (g) — markdown lost when
a reply completed, a duplicated “Stopped.”, and a route chip that never showed the cloud fallback — all lived in
the Conversation screen and none of them could have failed the probe. Extend the probe to open all six screens
and fail on a render error, then add a Windows CI job that runs the unit tests, the smoke test and the installer
build.

### Changes

- `desktop/electron/main.cjs` — the probe installs `error` and `unhandledrejection` listeners, then clicks each
  `[data-nav]` entry and waits (up to 8 s per screen) for `[data-view]` to carry that name and draw at least 40
  characters. Each screen is recorded as `{name, rendered, characters, renderError}`. The run fails with
  `ok:false` if a screen falls into the router's “This screen failed to render” notice, never draws, or any page
  error was reported, and `error` names the failing screen. The dashboard is selected again at the end so the
  existing body/renderer checks still measure the same state. The renderer-load timeout moved from 25 s to 60 s:
  one local run hit the old limit while the modified file was being scanned, and a CI cold start is slower than
  this PC.
- `.github/workflows/desktop-ci.yml` — new `Desktop CI` workflow: `windows-latest`, triggered by changes under
  `desktop/` and by `workflow_dispatch`, `contents: read`, per-ref concurrency. Steps: checkout, Node 22,
  `npm install` (`desktop/` has no `package-lock.json`, so `npm ci` cannot be used), `npm test`, `npm run smoke`,
  `npm run dist`, then uploads `desktop/dist/*.exe` as an artifact.
- `desktop/README.md` — the test section documents the six-screen probe and the workflow; the verified table
  records the per-screen character counts and the deliberate-break check, and a CI row states it has not run on
  GitHub yet.

### Checks actually run

| Check | Result |
| --- | --- |
| `node --check desktop/electron/main.cjs` | clean |
| `npm test` | 75 tests, 75 pass, 0 fail |
| `npm run smoke` | `ok:true`, exit 0. Views: dashboard 518, chat 329, history 191, tools 924, settings 1970, diagnostics 378 characters; `pageErrors: []`; 11 bridge namespaces; wake phrase `yo, yo, yo`; 4 tools; renderer isolated. |
| Deliberate break | With `throw new Error('smoke probe check')` added to `renderTools`, the run reported `ok:false` and `error: "tools: This screen failed to render: smoke probe check"`. The file was restored with `git checkout` (confirmed clean), and the next run was green again. |
| Workflow YAML | Parsed with PyYAML: one job, `windows`. Not linted by `actionlint` (not installed). |
| Installer | Not rebuilt for this change. `npm run dist` was last verified in entry (g) and is unchanged; the new CI job runs it on every desktop change. |

### Not verified / open

- The workflow has never run on a GitHub runner, so Electron under `windows-latest` and `electron-builder`'s NSIS
  download are unproven here. The first push or pull request is the acceptance check; a load timeout is the most
  likely failure and is now 60 s rather than 25 s.
- The probe proves each screen draws, not that its controls work. The Conversation behaviours fixed in (g) still
  have no automated coverage: markdown on completion, a single “Stopped.”, and the fallback chip need a scripted
  chat turn or a stubbed provider.
- Cloud chat, ElevenLabs speech and acoustic recognition remain unexercised, unchanged from (g).
- The tool-calling work committed in `3a23219` is unchanged by this task; the probe now opens the Tools and
  Conversation screens but does not exercise a tool call.

## Desktop review pass: simplifications and three defect fixes — 2026-11-25 (g)

Branch `feature/desktop-app`. Task: review the new desktop code with fresh eyes, simplify it, remove what is not
needed, keep the 58 tests green. 17 files changed, **254 lines removed / 181 added**; no Android or Next.js file
was touched.

### Defects fixed (found while reading, not by a failing test)

1. **Completed replies lost their formatting.** `chat:done` carried no text, so `chat.js` skipped
   `renderMarkdown` and left the raw streamed characters in place: bold, lists and code blocks never appeared
   on a finished answer. The event now carries `text: result.text` and the renderer formats it once.
2. **“Stopped.” appeared twice.** The cancel path drew the message in `stopStreaming`, again from the
   `cancelled` event, and a third time from the awaited `chat:send` result (the third one added a stray notice
   under the reply). The terminal event is now the only writer; `chat:send` only renders rejections that were
   decided before streaming (empty message, full conversation), which emit no event.
3. **The “(fallback)” route chip could never appear.** `state.chat.route` was rebuilt without `fellBack`, so a
   cloud fallback was shown as if it were the normal route. The flag is now carried through.

### Simplifications

- `providers.cjs`: the local and Ollama Cloud streamers were the same NDJSON reader twice. They now share
  `streamOllamaChat`, with address, auth and error wording passed in; `normalizeMessages` no longer validates in
  one `map` and checks the size in a second one keyed on the last index. Exports trimmed to what is used.
- `voice.cjs`: one `args(culture, probe)` builder instead of two copies of the PowerShell command line; the
  duplicated `close` guard is one `if`; the unused `onExit` hook and never-read `stderr` buffer are gone.
- `conversations.cjs`: `load()`/`get()` were the same method, so `load` became `get`; `MAX_TITLE` was dead
  because `titleFrom` already caps at 64 characters.
- `tools.cjs`: removed the `enabled` flag, which nothing ever set to false.
- `secrets.cjs`: dropped a pointless `Buffer` → string round-trip before encryption.
- `settings.cjs`: removed a redundant `|| DEFAULT_ACKNOWLEDGEMENT` (the helper already falls back) and three
  unused exports; `diagnostics.cjs` and `wake.cjs` likewise stop exporting internals.
- `ipc.cjs`: hoisted `fs`/`os` to the top, one `SECRET_NAMES` list instead of the same array twice, and dropped
  `app:hide`, `app:quit`, `providers:test`, `conversations:create` and `voice:status` — none had a caller.
- `main.cjs`: removed a `double-click` tray handler that duplicated `click`, and four content types for file
  extensions the UI does not ship.
- `app.js`: `newConversation` and `openConversation` each had two identical branches; the chat state literal is
  one `resetChat()`; `ctx` lost seven members no view reads (`api`, `toast`, `providerLabel`, `updateStatusBar`,
  `refreshTools`, `refreshProviders`) along with the dead `state.tools`/`state.providers` fields and the boot
  round-trip that filled them.
- `settings.js` view: a `KEY_INPUTS` map replaces the nested ternary that rebuilt an input id from a credential
  name; one `fillSelect` helper replaces the two hand-built `<option>` loops; the `save` wrapper was an async
  pass-through and is now one line. `ui.js` lost the unused `formatBytes`.

### Checks actually run

| Check | Result |
| --- | --- |
| `node --check` on all 16 main-process modules | clean |
| `npm test` | 58 tests, 58 pass, 0 fail |
| `npm run smoke` | `SMOKE_RESULT {"ok":true, …}`: 6 screens, 11 bridge namespaces, wake phrase `yo, yo, yo`, 4 tools, renderer isolated, 1063 characters |
| Wiring check (script over preload/ipc/app/views) | no channel invoked without a handler, no handler without a caller, and no `ctx`/`state`/`api` member used but undefined or defined but unused |

### Deliberately left alone

- `styles.css` (1292 lines) was not audited for unused selectors; there is no way to verify a visual change here.
- The six screens were not clicked through. Smoke renders the dashboard only; a runtime error inside a view
  other than the dashboard would not have been caught (module parsing and all wiring were checked instead).
- `providers.testProviders` keeps its name: it reports readiness rather than testing, but renaming touches every
  caller for no behavioural gain.
- `preload.cjs` and `api.js` still mirror each other by hand. A generated proxy would be shorter but hides the
  one surface that must stay explicit.
- `conversations.remove` in `preload.cjs` still passes `confirmed: true`; the confirmation is the dialog the
  History view shows first. Moving the flag to the call site would be stricter but is a behaviour change, not a
  cleanup.
- Cloud chat and ElevenLabs remain unexercised (no credentials), unchanged from the previous entry.

## Desktop install path now fetches Electron itself — 2026-11-25 (f)

Branch `feature/desktop-app`. Task: on a fresh clone, `npm install` inside `desktop/` never downloaded
Electron's binary, so `npm start` failed until the binary was fetched by hand (this machine needed exactly
that). Nothing under `android/` or `app/` was touched.

- **Cause.** `desktop/` depended only on the `electron` package's own `postinstall` hook. Where install
  scripts are skipped — npm `ignore-scripts`, a security wrapper around npm, or a corporate policy — the
  hook never runs and `electron .` fails with “Electron failed to install correctly”.
- **Fix.** New `desktop/scripts/ensure-electron.cjs`. It reads `node_modules/electron/path.txt`, checks the
  executable it names, and only when that is missing runs Electron's own `install.js` (which keeps the
  checksum and mirror handling upstream). A healthy install prints one `[electron] ready (…)` line and does
  nothing else. Flags: `--check` (report only, exit 1 if missing) and `--force` (re-unpack, ignoring the
  current `path.txt`).
- **Wiring.** `desktop/package.json` gained `postinstall`, `prestart` and `presmoke` entries running that
  script, so `npm install && npm start` is self-healing and `npm run smoke` is protected too. The scripts
  block is the only change to the file; the electron-builder config is untouched.
- **Docs.** `desktop/README.md` “Run from source” now states that `npm install` fetches the ~150 MB binary,
  what happens when install scripts are skipped, the three explicit commands, and `ELECTRON_MIRROR` for slow
  or proxied networks. The architecture tree and the verified-results table were updated to match.

### Tests actually run (2026-11-25)

| Check | Result |
| --- | --- |
| `node scripts/ensure-electron.cjs`, binary present | `[electron] ready (node_modules\electron\dist\electron.exe)`, exit 0, no download. |
| `--check` with `path.txt` hidden | `binary missing; run "node scripts/ensure-electron.cjs" …`, exit 1, nothing downloaded. |
| Download branch against a local mirror (`ELECTRON_MIRROR`, `electron_use_remote_checksums=1`, temp cache) with `path.txt` hidden | Download, checksum, extraction and `path.txt` rewrite all completed; exit 0; extract marker present; `npx electron --version` → `v45.5.0` afterwards. |
| Download failure (`ELECTRON_MIRROR=http://127.0.0.1:9/`) | exit 1, `Electron download failed (exit 1)` plus the mirror hint, no `path.txt` written, rest of the install untouched. |
| `node_modules/electron` absent | exit 1, `node_modules/electron is missing. Run "npm install" in desktop/ first.` |
| `npm test` | 58 tests, 58 pass, 0 fail. |
| `npm run smoke` | `presmoke` printed `ready`; `SMOKE_RESULT {"ok":true, …}`, exit 0. |
| `npm start` | `prestart` printed `ready`; the app launched (main + GPU + network + renderer processes from `desktop/node_modules/electron/dist`), then the window was closed by recorded PID. |

**Not tested:** a real ~150 MB download from GitHub in this session (deliberately avoided — the mirror run
verifies the same download/checksum/extract path). Nothing pushed. The installer was not rebuilt; this change
does not affect it, since `ensure-electron.cjs` is not part of the app bundle.

**Open item carried forward:** `AI_HANDOVER.md`, `PROJECT_STATUS.md` and `NEXT_STEPS.md` still hold
uncommitted entries from the previous sessions; only `desktop/` is committed for this task.

## Windows desktop application — 2026-11-25 (e)

Branch `feature/desktop-app`. The desktop app is a **separate program in `desktop/`**, not a wrapper around the
Next.js PWA (Next 16 needs a Node server and the API routes block a static export). Nothing under `android/` or
`app/` changed.

### Layout

- `electron/main.cjs` — window, tray, `aura://app/` protocol, permission denial, smoke test entry point.
- `electron/preload.cjs` — the entire renderer surface (`window.aura`); no `require`, no fs, no shell.
- `electron/ipc.cjs` — validated handlers, chat streaming (`chat:event` start/delta/route/done/error/cancelled),
  TTS selection, wake decisions attached to every final transcript.
- `electron/providers.cjs` — Ollama / Ollama Cloud / OpenRouter streaming and the routing rule.
- `electron/wake.cjs`, `voice.cjs`, `scripts/speech-bridge.ps1` — the “yo, yo, yo” state machine over Windows
  `System.Speech`.
- `electron/secrets.cjs` (DPAPI vault), `settings.cjs` (validated defaults), `conversations.cjs` (one JSON file per
  conversation, atomic writes), `tools.cjs` (risk-gated registry), `diagnostics.cjs` (redaction + log), `persona.cjs`.
- `src/renderer/` — `index.html`, `styles.css`, `app.js`, `api.js`, `ui.js`, `views/{dashboard,chat,history,tools,settings,diagnostics}.js`.
- `test/` — `node:test` suites; `README.md` documents setup, configuration, data locations and limits.

### Decisions worth keeping

1. **Local-first, never duplicated.** `auto` probes Ollama first; cloud runs only when local is unreachable or fails
   before emitting text. After the first delta the turn is not retried on another provider.
2. **Recognition is a child process, not the browser API.** `System.Speech` is offline and dependable; the helper
   prints one JSON object per line and the main process owns wake/sleep so both the UI and any future surface agree.
3. **Secrets never cross the bridge.** The renderer can set and clear a key, and can ask whether one exists; it can
   never read a value. `safeStorage` unavailable ⇒ saving is refused.
4. **`aura://` instead of `file://`.** ES modules plus a strict CSP (`connect-src 'none'`) with no inline script.
5. **The wake phrase is fixed.** It is displayed in Settings as read-only so the desktop and Android apps cannot
   drift apart.

### Commands

```bash
cd desktop && npm install && npm start     # run from source
cd desktop && npm test                     # 58 unit tests, no network or display needed
cd desktop && npm run smoke                # launches the app headlessly, prints SMOKE_RESULT
cd desktop && npm run dist                 # dist/Aura-T1000-Setup-1.0.0.exe
```

### Still unverified

Cloud chat and ElevenLabs speech were never contacted live (no credentials); their handling is tested with simulated
streams. Acoustic recognition needs a human speaker. The installer is unsigned, so SmartScreen warns on first run.

## Production readiness validation — 2026-11-25 (d)

Branch `directive/model-routing` @ `471ef9d` (uncommitted). Nothing committed, pushed, merged,
installed or deployed. **Zero CI runs dispatched; no token was used.** The debug APK was rebuilt
but **not installed**. No product feature was started — the gap→PR loop is still absent, as
instructed.

### 1. Phase 1 — the two failures were a real defect, not the environment

**They are not pre-existing at `471ef9d`.** `git log` for
`AppBuilderProviderPolicyTest.kt` ends at `30b39d5`, and `git diff` shows both the two failing
tests and the builder policy they exercise are uncommitted working-tree changes. The failure is
deterministic and involves no Android API (pure Kotlin object over a data class), so Robolectric
and the environment are irrelevant — it is not an environment-dependent test problem.

**Root cause (application defect).** `AppBuilderProviderPolicy.automaticProvider` called
`ProviderFallbackPolicy.ordered(AiProvider.AUTOMATIC, configuredModels)` and left
`automaticPriority` at its default, so the builder always used
`AutomaticRoutePriorityPolicy.DEFAULT` (local-first) and returned `OLLAMA` even when the saved
order put the hosted route first. `ProviderFallbackPolicy.select` — the chat router, which is what
actually executes a build — passes `settings.automaticRoutePriority`. So the builder's status card,
and the provider `forBuild` pins when fallback is off, could name a provider the router would not
try first.

**Intended behaviour, established rather than assumed:** `AutomaticRoutePriorityPolicy.DEFAULT` is
documented local-first ("the private PC model answers before a hosted model is billed"); the
builder's own contract is that a local build never silently spends credits; and its routing *is*
`ProviderChatRouter` with the same settings. The builder therefore has to honour the saved order,
not invent a cloud-first one.

**Fix.** `automaticProvider` now passes `automaticPriority = config.automaticRoutePriority`. The two
failing tests were written against an unstated cloud-first assumption, so they now set
`CLOUD_FIRST` explicitly (they test "prefers the cloud route when the user's order says so"), and a
new test `automaticBuilderFollowsTheSavedPriorityInsteadOfAlwaysChoosingLocal` pins the documented
default and the cloud-first override. `AppBuilderProviderPolicyTest`: 13 tests, 0 failures.

### 2. Phase 2 — dispatch-claim audit: four defects, all fixed

1. **The claim was released before GitHub listed the run.** The `finally` released it
   unconditionally after the ~5 s visibility check, so a slower run list let a second process
   acquire the claim, find no run and POST a duplicate. Release now requires evidence: the run was
   observed (by the short check *or* by the longer observation loop) or nothing was dispatched.
   Otherwise the claim is kept and expires on its own. **Correctness no longer depends on the 5 s
   window**; the window is only a latency optimisation.
2. **`freshRun` bypassed the claim entirely** (`freshRun || acquire`), so two concurrent fresh
   requests — or a fresh request racing a normal verification — both POSTed. Every dispatch now
   acquires the claim; `freshRun` only skips the reuse lookup. A fresh request that loses the claim
   accepts only a run created at/after its own request (`notBefore = dispatchedAt`), so it can never
   fall back to an older failed run for that commit.
3. **A refused dispatch held the claim for its full lifetime.** A 4xx (or a missing token) kept the
   claim for workflow timeout + 60 s, turning a fixable configuration error into a silent ~16-minute
   stall. A definite answer from GitHub releases the claim at once; only an ambiguous transport
   failure (the POST may have arrived) keeps it.
4. **An immediately visible dispatched run was reported as reused.** It was assigned to `existing`,
   so `reusedExistingRun` was true and the observation used `notBefore = null`. Reuse is now derived
   only from the pre-dispatch lookup or from losing the claim.

**Answers to the six audit questions**

- *Can a second process dispatch before GitHub exposes the first run?* Not any more: the loser of
  the claim never POSTs, whatever the run list says. (Before this pass: yes, once the 5 s window
  closed.)
- *Is the claim retained long enough?* It is held from before the reuse lookup until the dispatched
  run is observed, with a TTL of `workflowTimeoutMs + 60 s` (16 minutes in production) — longer than
  both the visibility check and the 15-minute observation loop.
- *Can a crash block progress permanently?* No. A dead holder's claim is taken over by one
  conditional UPDATE once `expiresAt <= now`; the worst case is that TTL, for that commit only.
- *Can an expired claim be reclaimed safely?* Yes — single-statement takeover, tested against real
  SQLite and over the loopback server.
- *Can a stale owner release another owner's claim?* No — `DELETE … WHERE claimKey = ? AND holder = ?`,
  tested.
- *Does a forced fresh run interact correctly with a claim?* Yes, after defect 2: it acquires like
  every dispatch, and a fresh request that loses does not spend.

Residual, documented: after a hard kill or a lost POST response the claim blocks that commit until
it expires (≤16 min); the next attempt then looks up and reuses the run instead of buying another.
An ambiguous POST failure also means the automatic retry observes (and may report a timeout) instead
of re-posting — deliberate: a possible duplicate is worse than a delayed retry. Claim rows whose
holder died are only deleted when taken over; the table therefore holds at most one row per commit
that ended ambiguously.

### 3. Phase 3 — APK validation (inspected, not installed)

- Package **`com.aura.ai.debug`** (debug `applicationIdSuffix`), versionCode **1**, versionName
  **1.0.0**, variant **debug**, `minSdk 26`, `targetSdk 36`, `compileSdk 37`, `isMinifyEnabled = false`.
- Signing: **no** `android/.android-aura-userhome/debug.keystore`, so the `auraLocalDebug` config is
  not created and the APK is signed with the Android Gradle plugin's per-user debug key. A v2/v3
  signature block is present. Installing over an install signed with a different key fails with
  `INSTALL_FAILED_UPDATE_INCOMPATIBLE`; check the certificate before any `-r` install.
- Database **version 9**, all eight migrations wired in `DatabaseModule` (5→6, 6→7, 7→8, 8→9
  included), `workflow_dispatch_claims` among the entities.
- Hilt: `T1000Application` is `@HiltAndroidApp` and implements `Configuration.Provider` with an
  injected `HiltWorkerFactory`; `AutonomousMissionWorker` is a `@HiltWorker`. Runtime initialisation
  is still unverified (no device).
- WorkManager: the default `WorkManagerInitializer` is removed from the merged manifest and the
  on-demand configuration is used; WorkManager's own services/receivers (`SystemJobService`,
  `SystemAlarmService`, `SystemForegroundService`, `RescheduleReceiver`, constraint proxies) are
  present in the merged manifest.
- Permissions (merged manifest): INTERNET, ACCESS_NETWORK_STATE, CAMERA, RECORD_AUDIO,
  MODIFY_AUDIO_SETTINGS, WAKE_LOCK, CALL_PHONE, SEND_SMS, READ_CONTACTS, POST_NOTIFICATIONS,
  FOREGROUND_SERVICE, FOREGROUND_SERVICE_MICROPHONE, RECEIVE_BOOT_COMPLETED, QUERY_ALL_PACKAGES,
  SET_ALARM. No new permission was added by this pass.
- 20 dex files, native Vosk/JNA libraries for five ABIs, **106,227,645 bytes** after this pass's
  rebuild (pre-fix build was 106,034,827).

The nine-item device checklist (fresh install, DB upgrade, migration preservation, Hilt runtime,
WorkManager scheduling, owner approval, verification screen, cancellation/recovery, restart during
verification) is in `NEXT_STEPS.md` §A.

### 4. Phases 4–5 — live procedure and dispatch budget

The exact first-live-run sequence (dedicated `aura/self-dev-*` branch, one approved objective,
minimal `actions:write` token, pinned SHA, reuse/fresh/concurrency/failure steps, run-count and
spend recording) and the **6 runs/day ceiling** with the **3 expected runs** are in
`NEXT_STEPS.md` §B and §C. The ceiling equals the maximum one objective can spend on its own
(`MAX_STARTS = 3` × 2 workflows); no global daily counter exists yet, so it is enforced by the
procedure and by checking the Actions run count. Nothing was dispatched.

### 5. Verification

- `:app:testDebugUnitTest --tests "com.aura.ai.builder.AppBuilderProviderPolicyTest" --tests "com.aura.ai.coding.*"` → **10 suites / 81 tests / 0 failures / 0 errors / 0 skipped** (`backups/phase1-2-tests.log`).
- Whole suite `:app:testDebugUnitTest` → **220 suites / 1114 tests / 0 failures / 0 errors / 2 skipped** (`backups/full-suite-phase1-2.log`). The previous run was 1104 tests with the 2 builder failures; this pass adds 10 tests and removes both failures.
- `:app:assembleDebug --offline` → **BUILD SUCCESSFUL**, APK rebuilt at 106,227,645 bytes. Not installed.
- 10 new tests: `RoomDispatchClaimStoreTest` (4: live claim not taken, expiry recovery, stale-owner
  release is a no-op, 12 simultaneous acquisitions → one holder over real SQLite);
  `GitHubRemoteVerificationServerTest` (5: late-listed run cannot cause a second POST, a live claim
  blocks a dispatch while no run is visible, an expired claim lets the next attempt dispatch, two
  concurrent fresh requests dispatch once, a refused dispatch gives the claim back); and the new
  builder priority test.

### 6. Not verified / remaining risks

- **No device.** DB 8→9 on a real install, Hilt runtime, WorkManager scheduling and cancellation,
  the owner UI and the restart-during-verification behaviour are unrun. The checklist in
  `NEXT_STEPS.md` §A is the acceptance plan, not a result.
- **No live GitHub.** No `actions:write` token and no spend authorization: zero dispatches. The
  claim's cross-process guarantee is proven against real SQLite and a real loopback HTTP server,
  not against GitHub's real latency.
- **The 5 s visibility window is still unmeasured on the real API.** It is no longer load-bearing
  for duplicate prevention, but a slow list endpoint will now hold the claim to expiry and add one
  extra run-list read.
- **No global daily dispatch counter**; the ceiling is procedural (see above).
- **WorkManager itself is not exercised** by tests (`work-testing` is not in the offline cache).

## Pre-integration hardening — 2026-11-25 (c)

Branch `directive/model-routing` @ `471ef9d` (uncommitted). Nothing committed, stashed, fetched, merged, pushed or installed. **No paid CI dispatched. No new product feature started.** The debug APK was built but **not installed**.

### 1. Defects found and corrected
1. **A permanent failure retried forever.** `AutonomousMissionWorker.doWork` wrapped `runCycle()` in `runCatching { … }.getOrElse { Result.retry() }`, so a rejected token, a misconfigured repository, an invalid state transition or a defect in Aura itself retried with backoff indefinitely. New `MissionCyclePolicy` classifies the failure and bounds the attempts: `TRANSIENT` (network/storage, 3 attempts), `GITHUB_TEMPORARY` (5xx / rate limit / API error, 2), and `AUTH`, `CONFIGURATION`, `INVALID_STATE`, `PROGRAMMING` with 0 — those report once with bounded, secret-redacted diagnostic evidence and return `Result.failure()`. `CancellationException` is never classified; it is rethrown so WorkManager's cancellation applies and the durable run stays resumable.
2. **`KeyedMutex` never released a key.** The map grew by one mutex per commit verified, for the process lifetime. It is now reference counted and the entry is removed only by the last holder or waiter, under the same guard a new caller takes to look the key up — so two mutexes for one key cannot coexist.
3. **A superseded attempt could overwrite the new owner's row.** `pin`, `recordTests`, `recordBuild`, `resume` and `finish` all wrote through the unconditional `@Update`. They are now five single-statement, `leaseOwner`-scoped DAO writes (`…IfOwned`); the ledger returns null/false when no row matched and the runner maps that to `Outcome.InProgress` instead of recording a result or reporting `Verified`/`Blocked`.
4. **Reuse silently ignored a commit older than the newest 30 runs.** On a busy branch the pinned commit's run was invisible, so a duplicate (billed) run was dispatched. `runFor` now pages back while `notBefore == null`, stops at GitHub's `total_count` or three pages, and never pages for a post-dispatch observation (that run is always on page 1).
5. **Two objectives in different processes could both POST for one commit.** The `KeyedMutex` is per process. DB **v8 → v9** adds `workflow_dispatch_claims` (keyed by owner/repo/workflow/branch/commit SHA) and a `DispatchClaimStore`; only the claim holder may dispatch, an attempt that loses it observes the holder's run instead, and an expired claim (holder died) can be taken over. The claim is released in a `finally` once the run is visible.
6. **Only the 7→8 upgrade had real coverage.** `DatabaseMigrationSequenceTest` now upgrades 5→9, 6→9, 7→9 and 8→9 with realistic objective, activity and run rows, through Room's post-upgrade schema validation.
7. **The owner actions had no harness.** `AutonomousMissionRepositoryTest` builds the production repository over a real in-memory Room database with the production ledger, runner and DataStore settings, and a scripted GitHub client: approval runs and completes the objective, a non-approval-required or already-active objective is ignored, a retry dispatches fresh runs and keeps the earlier evidence, an objective leased by another attempt stays `ACTIVE`, and the enqueue policy is `APPEND_OR_REPLACE`.
8. **Found while testing:** `SelfDevelopmentRunMigrationTest` opened a v7 file with only 7→8 in its path, which fails once the database is v9 ("A migration from 7 to 9 was required"); the new 8→9 migration was added to that path. Also confirmed by test: `reopenForFreshVerification` deliberately keeps results already recorded for the pinned commit, so a fresh run re-dispatches only the steps that have no result.

### 2. Verification
- Milestone scope: `./gradlew :app:testDebugUnitTest --tests "com.aura.ai.coding.*" --tests "com.aura.ai.autonomy.*" --tests "com.aura.ai.di.*" --offline --max-workers=1` → **25 suites / 169 tests / 0 failures / 0 errors / 0 skipped** (was 21/140).
- Whole suite: `./gradlew :app:testDebugUnitTest --offline` → **1104 tests / 0 errors / 2 failed / 2 skipped** (`backups/full-suite.log`). Both failures are pre-existing and unrelated: `AppBuilderProviderPolicyTest` expects `OPENAI_COMPATIBLE` and gets `OLLAMA` (provider selection, untouched by this pass, environment-dependent under Robolectric). Nothing was skipped or weakened to reach this result.
- APK: `./gradlew :app:assembleDebug --offline` → **BUILD SUCCESSFUL**, `android/app/build/outputs/apk/debug/app-debug.apk` (106,034,827 bytes). Not installed; installation still needs approval.
- 29 new tests: `KeyedMutexTest` (4), `MissionCyclePolicyTest` (10), `DatabaseMigrationSequenceTest` (4), lease stale-writer (1), runner superseded-write (1), loopback pagination (1), cross-instance dispatch claim (1), repository harness (7).

### 3. Files
- New main: `autonomy/MissionCyclePolicy.kt`, `coding/domain/DispatchClaimStore.kt`, `coding/data/repository/RoomDispatchClaimStore.kt`, `data/local/entity/WorkflowDispatchClaimEntity.kt`, `data/local/DispatchClaimMigration.kt`.
- Edited main: `coding/domain/KeyedMutex.kt`, `autonomy/AutonomousMissionScheduler.kt` (policy + worker), `autonomy/AutonomousMissionRepository.kt` (`recordCycleFailure`), `autonomy/SelfDevelopmentLedger.kt`, `autonomy/SelfDevelopmentRunStore.kt`, `autonomy/SelfDevelopmentRunner.kt`, `data/local/dao/AutonomousWorkDao.kt`, `data/local/T1000Database.kt` (v9), `di/DatabaseModule.kt`, `di/SelfDevelopmentModule.kt`, `coding/data/repository/GitHubCodingRepository.kt`.
- New tests: `coding/domain/KeyedMutexTest.kt`, `coding/domain/InMemoryDispatchClaims.kt`, `autonomy/MissionCyclePolicyTest.kt`, `autonomy/AutonomousMissionRepositoryTest.kt`, `di/DatabaseMigrationSequenceTest.kt`. Edited: `SelfDevelopmentRunnerTest`, `SelfDevelopmentLeaseTest`, `SelfDevelopmentRunMigrationTest`, `GitHubRemoteVerificationServerTest`, `GitHubWorkflowVerificationTest`, `GitHubCompareRefsTest`, `GitHubCodeChangePullRequestTest`.

### 4. Not verified / remaining risks
- **No device:** DB 8→9 on an existing install, real WorkManager contention and cancellation, Hilt runtime, and the owner UI remain unrun. The migration chains are Robolectric + real SQLite, not a device.
- **WorkManager itself is not exercised:** `AutonomousMissionScheduler` needs an initialised WorkManager (and `work-testing` is not in the offline cache), so the enqueue policy is asserted directly and the worker's result mapping is tested through the policy.
- **Live GitHub is still unverified:** no `actions:write` token and no paid-CI authorization, so zero real dispatches. The claim's cross-process guarantee, the pagination path on a real busy branch, and the assumption that a dispatched run appears in the list within ~5 s are argued and simulated, not observed.
- The claim is held only until the run appears; a process that dies before releasing leaves a claim that expires after the workflow timeout + 60 s. Pagination is capped at 3 pages (90 runs).

## Stability audit of the lease/classification work — 2026-11-25 (b)

Branch `directive/model-routing` @ `471ef9d` (uncommitted). No APK built or installed. Nothing committed, stashed, fetched, merged, pushed or installed. No paid CI dispatched. **No new feature work was started.**

### 1. Mission
Audit the uncommitted verification work from 2026-11-25 (a) before building anything on top of it: Kotlin correctness, Room consistency, DAO atomicity, lease ownership, concurrency, WorkManager interaction, Hilt wiring, verification and failure classification.

### 2. Method and a note on the diff
Every touched file was read, not just diffed. Most of the milestone is **untracked new files** (`autonomy/`, `WorkflowVerificationPolicy.kt`, the DAOs/entities, the new tests), so `git diff` only shows the six edited tracked files; the audit therefore covered the files themselves. The review also re-checked the invariants the tests assert, rather than trusting the green run.

### 3. Defects found and fixed
1. **A run that finished during the preflight crashed the worker.** `run()` reads the run, then performs the read-only preflight (several network calls), then claims. If another attempt finished the run in that window, the claim landed on a `VERIFIED`/`BLOCKED` row; the old code then called `ledger.resume` → `restart`, whose `require(status == RUNNING)` throws `IllegalArgumentException`, which `AutonomousMissionWorker` turns into `Result.retry()` — a retry loop over a finished record. The fix extracts `finishedOutcome(run, plan)` and replays a terminal run both before and **after** the claim. Test: `aRunThatFinishedDuringThePreflightIsReplayedInsteadOfRestarted` (the run completes inside the preflight; the outcome is `Verified`, zero dispatches, the record stays `VERIFIED`).
2. **The pin wrote the record before renewing the lease.** `pin` was the only write without a preceding renewal, so a lease that expired during `pinCandidate` could be overwritten by an attempt that no longer owned it. The runner now renews before pinning, like it already did before tests and build.
3. **Cancellation was swallowed into a failed result.** `verifyCandidate` wraps its body in `runCatching`, which converts `CancellationException` into a failed `Result`; a cancelled cycle (WorkManager cancellation) was therefore recorded as a `BLOCKED` run with class `CANCELLED`, and the old blanket retry even retried a cancellation three times. It now rethrows, so the run stays `RUNNING` and resumable. Test: `aCancelledVerificationRethrowsInsteadOfBeingReportedAsAFailure` (cancel while polling → `await()` throws `CancellationException`).
4. **`runNow` cancelled a running verification.** `ExistingWorkPolicy.REPLACE` cancels the in-flight cycle; the cancelled attempt leaves its lease held, so the replacement could not take the run over and the owner's action appeared dead for up to 20 minutes. `runNow` now uses `APPEND_OR_REPLACE`, which keeps the running cycle and runs the new one after it.
5. **Approving a self-development objective started nothing.** `approveObjective` updated the row to `ACTIVE` but then passed the entity it had read *before* that update (still `AWAITING_APPROVAL`) to `runSelfDevelopment`, which returns immediately for anything that is not `ACTIVE`. The decision was recorded and work only began on the next 15-minute cycle. It now passes `objective.copy(status = ACTIVE)`, exactly as `retryWithFreshVerification` already did.

### 4. Checked and correct (no change)
- **DAO atomicity:** every lease operation is a single `UPDATE … WHERE …`; SQLite applies one statement atomically, so no transaction wrapper is needed. Room/KSP validated the SQL at build time.
- **Insert conflict:** creation relies on the unique `objectiveId` index (`OnConflictStrategy.IGNORE` returns -1); the loser falls through to the same atomic claim, so it cannot proceed.
- **Lease ownership:** `renew`/`release` are scoped by `leaseOwner`; `claimRun` lets the same owner re-take its own lease, which makes a resumed attempt idempotent while a different attempt gets 0.
- **Failure mapping:** every GitHub conclusion is mapped, exactly three classes are auto-retried (`RUNNER_OUTAGE`, `UNAVAILABLE`, `INFRASTRUCTURE`) and none of them is `CODE`; nothing thrown can return `CODE`.
- **Hilt:** the store binding is unchanged and the graph compiles (`kspDebugKotlin`, `hiltAggregateDepsDebug`).

### 5. New validation of the migration
The 7→8 upgrade was previously only checked as SQL text, and the in-memory lease test creates a v8 schema from scratch — so nothing proved Room accepts the migrated table. `SelfDevelopmentRunMigrationTest` now builds the v8 schema with Room, rebuilds `self_development_runs` as the exact v7 shape (Room's 5→6 DDL plus the 6→7 column), copies the row, sets `user_version` back to 7, and reopens through `SelfDevelopmentRunMigration7To8`. Room validates every table after an upgrade, so a wrong type/name/nullability now fails in the build. The existing row keeps its commit, results, gap and stop reason, reads as unleased, and is immediately claimable. `ALTER TABLE … DROP COLUMN` is rejected by Robolectric's SQLite build, hence the rename/copy approach.

### 6. Verification
`./gradlew :app:testDebugUnitTest --tests "com.aura.ai.coding.*" --tests "com.aura.ai.autonomy.*" --tests "com.aura.ai.di.*" --offline --max-workers=1 --console=plain` → **BUILD SUCCESSFUL, exit 0, 21 suites / 140 tests / 0 failures / 0 errors / 0 skipped** (`backups/stability-gate-tests.log`, 1m25s). The broader `di.*` pattern also matched two pre-existing suites (`NetworkModuleTest`, `OllamaHttpTimeoutPolicyTest`, 1 test each, both passing), so the milestone scope is **19 suites / 138 tests**. This pass adds three tests: the preflight race, cancellation propagation, and the real-SQLite migration. One intermediate run failed: the migration fixture used `DROP COLUMN`, which this SQLite build rejects — the fixture was changed, the assertions were not.

### 7. Not verified
- **No device:** DB 7→8 on a real install, real WorkManager contention, Hilt runtime, and the owner UI remain unrun. The migration is now validated against Room's schema check on a real SQLite file, which is the closest headless equivalent.
- **No live GitHub:** no `actions:write` token and no paid-CI authorization; zero real dispatches.
- **No automated coverage** for `approveObjective`, `retryWithFreshVerification`, the `InProgress` wiring, or the WorkManager policy change — they need Room + Hilt + DataStore (and instrumentation for WorkManager).

### 8. Remaining known issues (reported, not fixed)
- `AutonomousMissionWorker` maps any exception to `Result.retry()`, so a permanent bug retries forever with backoff.
- Duplicate dispatch for the same commit is prevented in-process by `KeyedMutex` and across processes by the run lease per objective; two *different* objectives verifying the same commit from two OS processes still rely on GitHub's run list.
- `KeyedMutex` keeps one mutex per distinct commit for the process lifetime (bounded by usage, no eviction).
- `recordBuild`/`finish` write after their step without re-checking the lease; correctness rests on `LEASE_MS` exceeding the longest step, not on a check.
- Reuse still reads the newest 30 runs (`per_page=30`); no pagination.

### 9. Files
- Edited main: `autonomy/SelfDevelopmentRunner.kt` (`finishedOutcome`, replay after claim, renew before pin), `coding/data/repository/GitHubCodingRepository.kt` (rethrow cancellation), `autonomy/AutonomousMissionScheduler.kt` (`APPEND_OR_REPLACE`), `autonomy/AutonomousMissionRepository.kt` (ACTIVE copy on approval).
- New test: `di/SelfDevelopmentRunMigrationTest.kt`. Edited tests: `SelfDevelopmentRunnerTest.kt` (+1, `onPreflight` hook in the fake), `GitHubRemoteVerificationServerTest.kt` (+1).
- Docs: this file, `PROJECT_STATUS.md`, `NEXT_STEPS.md`.

### 10. Next actions
1. Device check (needs approval): DB 7→8 on a real install, two overlapping cycles, and the approval action starting work immediately.
2. Live check (needs `actions:write` + paid-run authorization): the two-verification / forced-run sequence in `NEXT_STEPS.md`.
3. Add the Room/Hilt-backed tests for the two owner actions and the `InProgress` wiring.
4. Only then continue with Phase 2 item 4 (rich evidence) and Phase 3.

## Baseline + Phase 2: atomic verification lease and honest failure classification — 2026-11-25

Branch `directive/model-routing` @ `471ef9d` (uncommitted). No APK built or installed. Nothing committed, stashed, fetched, merged, pushed or installed. No paid CI dispatched.

### 1. Mission
Phase 1 (establish ground truth, do not trust prior claims) and Phase 2 items 1–3: atomic verification idempotency, real GitHub verification, honest failure classification. Item 2 needs credentials and paid-run authorization, so it is reported as blocked rather than simulated.

### 2. Baseline: what was actually there
- **Dispatch path.** `GitHubCodingRepository.verifyCandidate` resolves the branch to an exact commit (`resolveCandidate`; a bare 40-char SHA is accepted only when it is a branch head), refuses a moved branch when `expectedCommitSha` is set, resolves the workflow by name/path, optionally reuses a run, POSTs `/repos/{o}/{r}/actions/workflows/{id}/dispatches`, then polls `/actions/workflows/{id}/runs?branch=…&per_page=30` every 15 s for up to 15 min and reduces the result through `WorkflowVerificationPolicy.evaluate`.
- **Token.** Read from `SecureStorage` and sent as `Authorization: Bearer`. `preflightVerification` checks classic scopes from `x-oauth-scopes` (or repository `push`/`maintain`/`admin` for fine-grained tokens, the closest proxy GitHub exposes). No token with `actions:write` is available in this workspace, so no dispatch has ever run against real GitHub.
- **Pinning.** The pinned `candidateSha` is stored before the first build/test and every run must match `head_sha`; a run for another branch, commit or workflow is rejected as unverified.
- **Reuse.** `runFor(..., notBefore = null)` returns the newest run for exactly that workflow and commit whatever its age; after a fresh dispatch the run must be created at/after the dispatch (120 s skew tolerance). `freshRun` is the owner override and skips reuse.
- **WorkManager.** `AutonomousMissionScheduler` enqueues unique periodic work every 15 minutes (`KEEP`) and a `runNow` one-time request (`REPLACE`); `AutonomousMissionWorker` → `runCycle` → `runSelfDevelopment`. **There was no mutual exclusion of any kind** — the run record was read, checked, and then dispatched, so two overlapping cycles (or a cycle plus the owner's action) could both pin, test and build the same objective and both POST a billed workflow.
- **Room.** v7. `self_development_runs` (unique `objectiveId`), `autonomous_activity_log`, `autonomous_objectives`; additive migrations 5→6 and 6→7. `autonomous_tasks` still exists in the schema but is unused.
- **Hilt.** `SelfDevelopmentModule` binds `SelfDevelopmentRunStore` → `RoomSelfDevelopmentRunStore`; the mission worker is a `@HiltWorker`. Runtime initialization is unverified (no device).
- **Owner actions.** `approveObjective`, `retryWithFreshVerification`, and a `blocked` dashboard section. Both actions had no automated test (they need Room/Hilt).
- **PR generation.** `createFile`/`modifyFile`/`deleteFile` and the draft-PR flow exist in the repository and are used by the coding tools, but **nothing connects an observed development gap to a diff, a branch and a PR**. The gap→development loop is still missing.
- **Missing entirely before this pass:** any concurrency control, any failure classification (every non-success collapsed into "unverified"), cost accounting, cancellation, an owner verification screen, polling backoff/ETag, preflight caching, YAML parsing, observability statistics, behavioural (negative) verification.

### 3. Item 1 — atomic idempotency
- **Durable lease on the run.** `self_development_runs` gained `leaseOwner` and `leaseUntil` (DB **v7 → v8**, additive `SelfDevelopmentRunMigration7To8`; existing rows read as unleased). Acquisition is one SQL `UPDATE … WHERE id = :id AND (leaseOwner IS NULL OR leaseOwner = :owner OR leaseUntil IS NULL OR leaseUntil <= :now)` (`AutonomousWorkDao.claimRun`), which SQLite applies atomically, so of N racing attempts exactly one gets 1 and the rest get 0. Creation is `insertRun` with the unique `objectiveId` index (`OnConflictStrategy.IGNORE`), so the insert that creates the row is also the statement that leases it; the loser falls through to the same atomic claim.
- **One attempt at a time, end to end.** `SelfDevelopmentLedger.claim(objectiveId, branch, owner)` is now the only way to start work on a run (`ledger.start` is gone). `SelfDevelopmentRunner` claims after the read-only preflight and before any pin/test/build; a caller that loses gets the new `Outcome.InProgress`, and `AutonomousMissionRepository` leaves the objective `ACTIVE` without touching it, instead of flipping it to blocked or duplicating the dispatch. Each attempt carries a `UUID` token, so a stale in-memory assumption cannot re-claim.
- **Expiry, heartbeat and recovery.** `LEASE_MS = 20 min`, deliberately longer than one workflow wait (15 min) because the lease is renewed *between* steps, not during one: `ledger.renew` runs before the tests and before the build and refuses (returns null) if the lease is no longer ours, in which case the attempt stops with `InProgress` and writes nothing. A killed process never releases its lease, so recovery is the expiry: the next attempt claims the same row with every recorded result intact. `finish` releases the lease, and `reopenForFreshVerification` clears it, so the owner's override never waits behind a dead attempt.
- **Duplicate dispatch inside one verification.** The reuse lookup and the POST are now one step under a per-candidate `KeyedMutex` (`owner/repo/workflow/branch/commit`), so two callers verifying the same commit cannot both find no run and both dispatch, while different commits still verify in parallel. `freshRun` deliberately bypasses the lock and the lookup, because the owner asked for a new run.

### 4. Item 3 — honest failure classification
- New `FailureClass` (NONE, CODE, CONFIGURATION, STARTUP, CANCELLED, TIMEOUT, RUNNER_OUTAGE, NOT_RUN, OWNER_ACTION, AUTH, RATE_LIMITED, UNAVAILABLE, INFRASTRUCTURE, API_ERROR) with `retryableAutomatically` (only `RUNNER_OUTAGE`, `UNAVAILABLE`, `INFRASTRUCTURE`) and `blamesTheCode` (only `CODE`). `FailureClassifier.of(throwable)` maps thrown tool errors and can never return `CODE`: a thrown error means no verdict was produced.
- `WorkflowVerificationPolicy.evaluate` now classifies every branch and stores the observation it used (`WorkflowVerification.failure`, `.reasoning`): a concluded `failure` → CODE (explicitly noting that narrowing it to a job/step needs logs this attempt does not read); `startup_failure` → STARTUP; `cancelled` → CANCELLED; `timed_out` → TIMEOUT; `stale` → INFRASTRUCTURE; `action_required` → OWNER_ACTION; `skipped`/`neutral` → NOT_RUN; still-queued at the deadline → RUNNER_OUTAGE; still-running at the deadline → TIMEOUT; a run for other code/branch/workflow or a stale run → NOT_RUN. `describe()` appends the class and whether it is retried, and `BuildResult`/`TestResult` carry `failureClass`.
- The runner now retries **exactly once** and only for an eligible class (`withInfrastructureRetry`, replacing the old blanket 3-attempt retry), and only a `CODE` class keeps a development gap. Infra, auth, rate-limit and cancellation stops record `failureKind` with `gapKind = null`, so `queueGapsFromBlockedRun` cannot queue a development task from a tooling failure.
- `getJson` now throws `GitHubApiException(status, rateLimited)` instead of one generic message, distinguishing 401/403-without-limit (AUTH), 429 or 403 with `x-ratelimit-remaining: 0` (RATE_LIMITED), 5xx (UNAVAILABLE), 404 (CONFIGURATION — GitHub also answers 404 for a private repo the token cannot see) and everything else (API_ERROR).

### 5. Item 2 — real GitHub verification: blocked, not faked
Not started against the real API, for two independent reasons: no token with `actions:write` exists in this workspace, and dispatching runs spends paid CI, which needs explicit owner authorization. The loopback `GitHubRemoteVerificationServerTest` exercises the real HTTP/dispatch/poll path, but it is a faithful fake, not GitHub. The exact sequence to run when a token is supplied is in `NEXT_STEPS.md`.

### 6. Verification
`./gradlew :app:testDebugUnitTest --tests "com.aura.ai.coding.*" --tests "com.aura.ai.autonomy.*" --tests "com.aura.ai.di.DatabaseMigrationTest" --offline --max-workers=1 --console=plain` → **BUILD SUCCESSFUL, exit 0, 18 suites / 135 tests / 0 failures / 0 errors / 0 skipped** (`backups/lease-and-classification-tests.log`; 3m58s). Previous pass was 16 suites / 104 tests; this pass adds 2 suites and 31 tests:
- `SelfDevelopmentLeaseTest` (new, **Robolectric + real in-memory Room**, 4 tests) — the atomicity claim is tested against SQLite, not a fake: 12 simultaneous `claim` calls on `Dispatchers.IO` yield exactly 1 `Acquired` / 11 `Busy` and one row leased by the winner; a live lease blocks a second attempt and the same row is recoverable after expiry with its `starts` intact; only the owning attempt can renew or release; `finish` leaves no lease and round-trips `failureKind`.
- `VerificationFailureTest` (new, 7 tests) — 5xx is an outage that earns one retry, 403-with-rate-limit is not a rejected credential, 404 is configuration not code, connection errors are outages, nothing thrown can blame the code, and exactly three classes are auto-retried.
- `SelfDevelopmentRunnerTest` (+6) — two overlapping cycles dispatch **one** test and **one** build and one row; a lost lease stops without writing or dispatching; a 503 is retried exactly once, recorded `UNAVAILABLE` with no gap; a rate limit is not retried; a `CODE` failure is not retried and keeps `TESTS_FAILED`; a cancelled run keeps no code gap. The two pre-existing "killed mid-run" tests now advance the clock past `LEASE_MS` because recovery is lease expiry — the assertions themselves are unchanged.
- `WorkflowVerificationPolicyTest` (+7) — one case per class, plus "a verified run carries no failure class".
- `SelfDevelopmentRunPolicyTest` (+4) — the lease outlives one workflow wait, lease/renew/release transitions, `failureKind` recorded with a gap only for `CODE`, and re-opening clears a dead attempt's lease.
- `GitHubRemoteVerificationServerTest` (+2) — two concurrent `verifyCandidate` calls over the loopback server produce **exactly one POST** and both verify run 88 (one of them reused); a 403 with `x-ratelimit-remaining: 0` surfaces as `RATE_LIMITED` with zero POSTs.
- `DatabaseMigrationTest` (+1) — 7→8 is three additive `ALTER TABLE`s, no `NOT NULL`, no drop, no row rewrite.

### 7. Not verified
- **Live GitHub:** no `actions:write` token and no authorization to spend CI. Dispatch, reuse, preflight, the lease against real latency, and the forced fresh run have never touched the real API.
- **Device:** no ADB device. DB **v7 → v8** and the new columns are only tested against a mocked `SupportSQLiteDatabase` and an in-memory Room database; the lease under real WorkManager scheduling, Hilt runtime, and the owner UI are unrun.
- **Wiring:** `AutonomousMissionRepository`'s new `InProgress` branch and both owner actions still have no automated test (they need Room/Hilt).
- **Cross-process:** the durable lease covers multiple processes sharing the database; the `KeyedMutex` covers one process only. Two *separate app processes* verifying the same commit for two different objectives would still rely on GitHub's run list, not on the mutex.

### 8. Known limits
- A hard kill can delay recovery by up to `LEASE_MS` (20 min); nothing is re-spent meanwhile, and the owner's fresh-run override clears the lease immediately.
- Reuse still reads the newest 30 runs of that workflow on the branch (`per_page=30`, no pagination).
- Classification of a concluded `failure` is `CODE` because job/step logs are not read; narrowing it is Phase 2 item 4 / Phase 4 work.
- A timeout is deliberately not auto-retried: the next cycle re-observes the same run for free, and an immediate retry would only wait again.
- No cost accounting, cancellation endpoint, owner verification screen, polling backoff or YAML-based trigger parsing yet.

### 9. Files
- New main: `coding/domain/VerificationFailure.kt` (`FailureClass`, `GitHubApiException`, `FailureClassifier`), `coding/domain/KeyedMutex.kt`.
- Edited main: `coding/domain/WorkflowVerificationPolicy.kt` (classification, reasoning, failure class on results), `coding/domain/CodingModels.kt` (`failureClass` on `BuildResult`/`TestResult`), `coding/data/repository/GitHubCodingRepository.kt` (per-candidate dispatch lock, `GitHubApiException`, rate-limit header), `data/local/entity/SelfDevelopmentRunEntity.kt` (`leaseOwner`, `leaseUntil`, `failureKind`), `data/local/dao/AutonomousWorkDao.kt` (`claimRun`, `renewRunLease`, `releaseRunLease`), `data/local/T1000Database.kt` (v8), `di/DatabaseModule.kt` (`SelfDevelopmentRunMigration7To8`), `autonomy/SelfDevelopmentRunStore.kt`, `autonomy/SelfDevelopmentRunPolicy.kt` (`LEASE_MS`, `begin(leaseOwner)`, `renewed`, `released`, `blocked(failure)`), `autonomy/SelfDevelopmentLedger.kt` (`Claim`, `claim`, `renew`, lease release on finish), `autonomy/SelfDevelopmentRunner.kt` (claim/renew, `InProgress`, classified retry and stops), `autonomy/AutonomousMissionRepository.kt` (`InProgress` branch).
- Edited tests: `SelfDevelopmentRunnerTest.kt`, `SelfDevelopmentLeaseTest.kt` (new), `VerificationFailureTest.kt` (new), `WorkflowVerificationPolicyTest.kt`, `SelfDevelopmentRunPolicyTest.kt`, `GitHubRemoteVerificationServerTest.kt`, `SelfDevelopmentWorkspaceTest.kt` (fake throws the real 404 type), `DatabaseMigrationTest.kt`.
- Docs: this file, `PROJECT_STATUS.md`, `NEXT_STEPS.md`.

### 10. Next actions
1. Live check (needs an `actions:write` token + paid-run authorization): verify one commit twice (second must POST nothing), force a fresh run (exactly one new POST, new run id), then break preflight inputs in turn.
2. Device check (needs approval): DB 7 → 8 adds three nullable columns; confirm an existing run reads as unleased and a real lease blocks a second WorkManager cycle.
3. Add the automated tests for `approveObjective` / `retryWithFreshVerification` and the `InProgress` wiring (needs Room + Hilt test harness).
4. Phase 2 item 4 and Phase 3 (evidence, cost accounting, owner verification screen, cancellation) are untouched.

## Owner-requested fresh CI run for a commit whose run failed — 2026-11-24 (c)

Branch `directive/model-routing` @ `471ef9d` (uncommitted). No APK built or installed. Nothing committed, stashed, fetched, merged, pushed or installed.

### 1. Mission
Reuse stays the default, but a failed or cancelled CI run must not be permanently final: let the owner deliberately start a fresh run for the same commit, and test it.

### 2. The override, end to end
- **Verification:** `ICodingRepository.buildProject`/`runTests` gained `freshRun: Boolean = false`; `GitHubCodingRepository.verifyCandidate` skips the reuse lookup when it is set and dispatches. A fresh dispatch behaves exactly like the original: the same pinned `head_sha`, branch and workflow rules, the same stale-run rule (`notBefore = dispatchedAt`), and `reusedExistingRun = false`, so the new run — not the old failure — is what gets reported.
- **Durable intent, not a transient argument:** the run record gained `freshVerification` (`self_development_runs`, DB **v6 → v7** via additive `SelfDevelopmentRunMigration6To7`, `DEFAULT 0` so existing runs keep reusing). `SelfDevelopmentRunner` reads the flag from the record, so an attempt resumed after a restart still dispatches its own run instead of quietly falling back to the failed one.
- **Owner action:** `AutonomousMissionRepository.retryWithFreshVerification(id)` accepts only a `BLOCKED` self-development objective that has a `BLOCKED` run. It re-opens the run (`SelfDevelopmentRunPolicy.reopenForFreshVerification`: `BLOCKED → RUNNING`, clears the stop reason/gap/finish time, sets `freshVerification`, resets the start budget to 0 because the owner asked for this attempt), returns the objective to `ACTIVE`, records a `DECISION` line naming the previous stop, and runs it. Nothing is merged or deployed, and a second failure is still reported as blocked.
- **What is kept on re-open:** the pinned commit and any result already recorded. They are real evidence about that commit, so a run blocked after a passing test re-runs only the missing/failed step rather than re-testing. The superseded stop stays in the append-only activity log.
- **Owner UI:** the dashboard gained `blocked: List<AutonomousObjectiveEntity>` (previously blocked objectives appeared nowhere), shown as "Blocked objectives" with the recorded evidence and, for self-development rows, a "Verify again with a fresh CI run" button (`AutonomousMissionViewModel.retryWithFreshVerification` → `ResearchScreen`).

### 3. Why it is shaped this way
- The override had to reach the dispatch decision, which lives in `verifyCandidate`; a UI-only retry would have kept returning the reused failure.
- It is stored on the run, not carried as an argument from the approval tap, so the instruction survives the resume path that otherwise replays a blocked run from its record.
- Only a blocked run can be re-opened. A verified run has nothing left to prove, and an unfinished run is resumed rather than re-bought, so the override cannot become a way to spend CI runs by tapping twice.
- The `freshVerification` flag is sticky for that objective's run (it is never cleared on success), which is safe: a finished run is replayed from its record, and any later problem needs the owner to press again.

### 4. Verification
`./gradlew :app:testDebugUnitTest --tests "com.aura.ai.coding.*" --tests "com.aura.ai.autonomy.*" --tests "com.aura.ai.di.DatabaseMigrationTest" --offline --max-workers=1 --console=plain` → **BUILD SUCCESSFUL, exit 0, 16 suites / 104 tests / 0 failures / 0 errors / 0 skipped** (`backups/fresh-run-override-tests.log`). Previous pass was 15 suites / 95 tests without the migration suite; this pass added 5 tests:
- `GitHubRemoteVerificationServerTest.aFailedRunIsReusedByDefaultAndReplacedOnlyByTheOwnersFreshRun` — the loopback server has only a one-hour-old `failure` run for the commit: default verification reuses run 70 with **zero** POSTs and is unverified; `freshRun = true` makes exactly one POST and verifies run 71. This is the "reuse stays default, failure is not final" case.
- `SelfDevelopmentRunnerTest.aFreshRunRequestedByTheOwnerVerifiesTheBlockedCommitAgain` — a blocked run is first replayed without dispatching; after `ledger.reopenForFreshVerification` the same objective re-tests and rebuilds with `freshRun = true`, reaches `VERIFIED`, and the activity log holds the owner's decision.
- `SelfDevelopmentRunPolicyTest.theOwnerCanReopenABlockedRunSoTheSameCommitIsVerifiedByANewCiRun` — keeps commit plus recorded test result, clears reason/gap/finish time, resets the spent start budget, sets the flag.
- `SelfDevelopmentRunPolicyTest.onlyABlockedRunCanBeReopenedForAFreshRun` — a running run cannot be re-opened.
- `DatabaseMigrationTest.migration6To7AddsTheFreshRunFlagAndKeepsReuseAsTheDefault` — one `ALTER TABLE ... DEFAULT 0`, no drop or rewrite.
- Also asserted in an existing test: a normal resume passes `freshRun = false` for the build, so reuse is still the default path.

### 5. Not verified
- **Device:** DB v6 → v7 migration, the blocked-objectives section and the new button, and the Hilt runtime were not run — no ADB device is attached. The migration is a single additive `ALTER TABLE` with a default, but it has only been checked against a mocked `SupportSQLiteDatabase`.
- **Live GitHub:** no token with `actions:write`, so `freshRun = true` has never been exercised against the real API (a dispatch that GitHub rate-limits or rejects surfaces as a normal unverified/failed result).
- **Untested wiring:** `AutonomousMissionRepository.retryWithFreshVerification` has no automated test (it needs Room/Hilt, like the existing `approveObjective`); its guards are covered only by reading.

### 6. Known limits
- Each owner press spends exactly one new run per workflow that has not already been recorded for the commit; pressing again after a second failure spends another.
- A fresh run is dispatched for the same pinned commit only. A new commit still needs the branch pushed and the objective re-queued.
- Reuse still searches the newest 30 runs of that workflow on that branch.

### 7. Files
- Edited main: `coding/domain/repository/ICodingRepository.kt` (`freshRun`), `coding/data/repository/GitHubCodingRepository.kt` (override in `verifyCandidate`), `coding/data/repository/MockCodingRepository.kt`, `autonomy/SelfDevelopmentWorkspace.kt` (`freshRun` pass-through), `data/local/entity/SelfDevelopmentRunEntity.kt` (`freshVerification`), `data/local/T1000Database.kt` (version 7), `di/DatabaseModule.kt` (`SelfDevelopmentRunMigration6To7`), `autonomy/SelfDevelopmentRunPolicy.kt` (`reopenForFreshVerification`), `autonomy/SelfDevelopmentLedger.kt` (`reopenForFreshVerification`), `autonomy/SelfDevelopmentRunner.kt` (flag → workspace), `autonomy/AutonomousMissionRepository.kt` (`blocked` in the dashboard, `retryWithFreshVerification`), `autonomy/AutonomousMissionViewModel.kt`, `ui/research/ResearchScreen.kt`.
- Edited tests: `GitHubRemoteVerificationServerTest.kt` (+1, call sites), `GitHubWorkflowVerificationTest.kt` (call sites), `SelfDevelopmentRunnerTest.kt` (+1, fake captures the flag), `SelfDevelopmentRunPolicyTest.kt` (+2), `DatabaseMigrationTest.kt` (+1), `SelfDevelopmentWorkspaceTest.kt` and `DevelopmentGapInspectionTest.kt` (fake signatures).
- Docs: this file, `PROJECT_STATUS.md`, `NEXT_STEPS.md`.

### 8. Next actions
1. Device check (needs approval): install the next APK, confirm DB 6 → 7 adds `freshVerification` with 0 on existing rows, and that the blocked section and button appear for a blocked self-development objective.
2. Live check (needs `actions:write` token): block one objective on a failing commit, press "Verify again with a fresh CI run", and confirm exactly one new POST and a new run id in the checkpoints.
3. Decide whether the flag should be cleared after a fresh run succeeds (it currently stays set on the finished record).
4. Commit/merge still needs explicit approval.

## Review pass: one run lookup, one HTTP read path — 2026-11-24 (b)

Branch `directive/model-routing` @ `471ef9d` (uncommitted). No APK built or installed. Nothing committed, stashed, fetched, merged, pushed or installed.

### 1. Mission
Review the dispatch preflight and the per-commit run reuse in `GitHubCodingRepository` with fresh eyes, cut what is unnecessary, and consider extracting the preflight out of the class — keeping the coding and autonomy suites green.

### 2. What was cut (behaviour unchanged)
- **Two run lookups became one.** `newestRunFor` (any age) and `latestWorkflowRunSummary` (age-filtered) were the same request, parse and `head_sha` filter with a different selector at the end. They are now one `runFor(owner, repo, workflow, ref, headSha, notBefore: Long?)`: `notBefore = null` returns the newest run for that commit whatever its age (the pre-dispatch reuse lookup), a dispatch time returns only a run created at/after it (the stale rule after a fresh dispatch). The reuse comment now states both halves in one place.
- **Three authenticated GETs became one.** `getJson`, `getContentFile` and the preflight's own `getSnapshot` each built the same `Request.Builder` (Accept, API version, User-Agent, optional Bearer). Now `getSnapshot(url, token)` is the only place a GitHub GET is built; `getJson` maps its status to the existing error messages and `getContentFile` maps 404/other to its existing ones. The preflight is therefore a *caller* of the repository's read path, not a second HTTP implementation.
- `Snapshot` no longer keeps a lower-cased copy of every response header; it keeps the one header anything reads (`oauthScopes`), taken with `response.header("x-oauth-scopes")`.
- **Three base64 contents decoders became one.** `decodeContents(body)` is used by `getContentFile`, `readFile` and the preflight's workflow-file read. Side effect: `readFile` now decodes with `java.util.Base64` instead of `android.util.Base64` (identical payloads; the JDK decoder also works in JVM unit tests). The shared failure message is "GitHub did not return a text file (base64 contents were expected)."
- `WorkflowRunSummary.updatedAt` removed: it was parsed on every run and never read. `createdAt` is what both the reuse selection and the stale-run rule use.
- Net: `GitHubCodingRepository.kt` 1077 → 1034 lines with no change to endpoints, query parameters (`branch`, `per_page=30`), selection rules or user-facing preflight messages.

### 3. Why the preflight stayed in `GitHubCodingRepository`
Extracting it was considered and rejected on readability, not on line count. Everything the preflight does is a GitHub read: it needs the token, the `apiBaseUrl` seam, `resolveCandidate` (including the "a bare SHA must be the head of a branch" rule) and the active-workflow listing. A separate class would either duplicate those reads (two sources of truth for which workflows are active, and a second copy of the SHA rule) or need a five-method gateway interface plus adapter that the repository implements — the same coupling with more indirection, and it would have to re-expose the private test seams (`apiBaseUrl`, poll/timeout) to stay testable. What made the class large and the preflight hard to read was the duplicated plumbing, which §2 removed; the preflight itself is now ~170 lines, read-only, and every HTTP call it makes goes through one function.

### 4. Verification
- `./gradlew :app:testDebugUnitTest --tests "com.aura.ai.coding.*" --tests "com.aura.ai.autonomy.*" --offline --max-workers=1 --console=plain` → **BUILD SUCCESSFUL, exit 0, 15 suites / 95 tests / 0 failures / 0 errors / 0 skipped** (`backups/fresh-eyes-review-tests.log`). Same counts as before the pass: no test was removed, skipped or relaxed.
- The loopback cases that cover this code (reuse with zero dispatches, one POST across a timeout and retry, stale run ignored, preflight happy path and its three failure modes) all still exercise the real `ServerSocket` path through the merged `getSnapshot`.
- **Not covered here:** real GitHub responses, a real token's scopes, and the device/Hilt/DB items from the previous pass remain unverified exactly as before.

### 5. Known limits (unchanged)
- Reuse searches the newest 30 runs of that workflow on that branch; older commits can still be dispatched again.
- An existing failed/cancelled run for the commit is reused rather than re-bought; no forced re-run.
- A preflight is re-run (read-only) on every non-terminal resume.

### 6. Files
- Edited main: `coding/data/repository/GitHubCodingRepository.kt` (`runFor` replaces the two lookups, single `getSnapshot`/`getJson`/`getContentFile` read path, `decodeContents`, `Snapshot.oauthScopes`), `coding/domain/WorkflowVerificationPolicy.kt` (`WorkflowRunSummary.updatedAt` removed).
- Edited tests: none required.
- Docs: this file, `PROJECT_STATUS.md`, `NEXT_STEPS.md`.

### 7. Next actions
1. Still the live check: with an `actions:write` token, verify one commit twice and confirm the second verification POSTs nothing and names the recorded run id/URL.
2. Break each preflight input in turn (no test workflow, no `workflow_dispatch`, read-only token) and confirm one actionable sentence and the objective back at awaiting approval.
3. Commit/merge and any APK build/install still need explicit approval.

## Dispatch preflight and idempotent per-commit verification — 2026-11-24

Branch `directive/model-routing` @ `471ef9d` (uncommitted). Only the files in §6 changed. No APK built or installed. Nothing committed, stashed, fetched, merged, pushed or installed.

### 1. Mission
Before Aura approves or starts a self-development run, prove that an active `workflow_dispatch` test workflow and build workflow exist, that the candidate branch resolves, and that the saved token has the needed scope — and block with one actionable sentence instead of discovering it after a dispatch loop. Then make verification idempotent per commit: record the GitHub run id and URL when a run is first matched, and look for an existing run for the same workflow and `head_sha` before dispatching, so a resume or retry never spends a second CI run on the same code.

### 2. Dispatch preflight (before approval)
- New `ICodingRepository.preflightVerification(owner, repo, ref)` returns `DispatchReadiness(branch, commitSha, testWorkflow, buildWorkflow)` or a failure whose message is one sentence naming **every** missing piece plus how to fix it. It dispatches nothing; it only reads.
- Checks, in order: token saved → candidate `ref` resolves to one commit → the active workflows list has exactly one test match and one build match (same name/path predicate the dispatch path uses) → each workflow file, read at the candidate branch, declares `on: workflow_dispatch` → token scope.
- Scope: a classic token's `x-oauth-scopes` header must include `repo` or `public_repo`; a fine-grained token sends no header, so the repository's `permissions.push|maintain|admin` is used as the closest proxy GitHub exposes without dispatching. The residual case (fine-grained token with repository write but no Actions write) can only be proven by a real dispatch and is documented rather than guessed.
- Workflow trigger detection: `declaresWorkflowDispatch(content)` reads the workflow file's `on:` block (`workflow_dispatch:` key, `on: [.., workflow_dispatch]`, quoted `"on":`). GitHub exposes no trigger metadata, so this is a textual heuristic owned by one function and covered by its own test; a false positive surfaces as a rejected dispatch, never as a pass.
- `SelfDevelopmentWorkspace.preflight(plan, target)` is the one primitive the runner uses. `SelfDevelopmentRunner` now runs inspect → isolation → preflight **before** any run record is created, so a preflight failure spends none of the run's three starts; it returns `Outcome.Blocked(..., retryable = true)` and `AutonomousMissionRepository` puts the objective back to `AWAITING_APPROVAL` with a recorded decision, so fixing the token or branch and approving again actually retries instead of replaying a terminal block. Preflight failures carry no development-gap signal: they are configuration, not evidence about the code.

### 3. Idempotent verification per commit
- `verifyCandidate` now reads the newest run for exactly that workflow and `head_sha` **before** dispatching. If one exists (queued, running, finished or failed) it is observed instead of starting another; `WorkflowVerification.reusedExistingRun` records which happened and the policy's description says so.
- `newestRunFor(...)` deliberately ignores run age: a reused run may legitimately predate this call, which is the opposite of the stale-run rule that still applies to a run observed after a fresh dispatch. (Renamed to `runFor(..., notBefore = null)` in the review pass above; the rule is unchanged.)
- The run id and URL travel into evidence: `BuildResult`/`TestResult` gained optional `runId`/`runUrl`, `WorkflowVerificationPolicy.buildResult`/`testResult` fill them, and the runner writes `... at <commit> (run 42: https://github.com/.../runs/42)` into both checkpoints, so a later reader (or a human) can open the exact run instead of re-running it.
- Consequence, intentional: if the existing run for that commit already failed or was cancelled, re-verification reuses that failure rather than buying a second run for the same code.

### 4. Verification
- `./gradlew :app:testDebugUnitTest --tests "com.aura.ai.coding.*" --tests "com.aura.ai.autonomy.*" --offline --max-workers=1 --console=plain` → **BUILD SUCCESSFUL, exit 0, 15 suites / 95 tests / 0 failures / 0 errors / 0 skipped** (`backups/idempotent-verification-tests-3.log`, the final run after removing one unused property; `-2.log` is the same suite before that cleanup). Previous pass was 15/84; +11 is this work (7 loopback: 4 preflight cases, workflow_dispatch parser, reused finished run, timed-out-then-retried reuse; 3 runner: preflight failure spends no start, preflight precedes dispatch, evidence names the run; 1 workspace preflight failure).
- New loopback cases run over the real `ServerSocket` fake: preflight happy path (no POST), one message naming all three missing pieces, unresolvable branch, fine-grained read-only token, existing finished run reused with zero dispatches, and retry-after-timeout ending with exactly one POST for the commit.
- One first-run failure: `GitHubWorkflowVerificationTest.dispatchesTheCandidateBranchAndVerifiesTheMatchingCommit` (interceptor fake) returned a finished run with no prior POST, so the new reuse path skipped its dispatch and `single { POST }` threw. The fixture now returns no runs until a POST is seen — the assertion was not relaxed (`backups/idempotent-verification-tests.log` was the failing run).
- **Not covered by any test:** the real GitHub API returning these shapes, a real token's actual scope/permissions, `workflow_dispatch` on GitHub's side, and the device/Hilt/DB 5→6 items unchanged from earlier passes.

### 5. Known limits
- Reuse looks at the newest 30 runs of that workflow on that branch (`per_page=30`); a commit whose run has fallen outside that window can still be dispatched a second time.
- A preflight is repeated on every non-terminal resume (a few read-only GETs); it is not cached, deliberately, because the token or workflows may have changed between attempts.
- Reuse is per workflow: test and build are separate workflows and each is checked independently.

### 6. Files
- New: none.
- Edited main: `coding/domain/repository/ICodingRepository.kt` (`DispatchReadiness`, `preflightVerification`), `coding/data/repository/GitHubCodingRepository.kt` (preflight, `newestRunFor`, reuse in `verifyCandidate`, `declaresWorkflowDispatch`, `activeWorkflows`/`workflowMatches` refactor), `coding/domain/CodingModels.kt` (`runId`/`runUrl`), `coding/domain/WorkflowVerificationPolicy.kt` (`reusedExistingRun`, `runReference`, propagation), `coding/data/repository/MockCodingRepository.kt`, `autonomy/SelfDevelopmentWorkspace.kt` (`preflight`, `runReference`), `autonomy/SelfDevelopmentRunner.kt` (order, retryable block, run id in evidence), `autonomy/AutonomousMissionRepository.kt` (retryable block returns the objective to approval).
- Edited tests: `GitHubRemoteVerificationServerTest.kt` (10 tests), `GitHubWorkflowVerificationTest.kt` (fixture), `SelfDevelopmentRunnerTest.kt` (13 tests), `SelfDevelopmentWorkspaceTest.kt`, `DevelopmentGapInspectionTest.kt` (fake gained the new method).
- Docs: this file, `PROJECT_STATUS.md`, `NEXT_STEPS.md`.

### 7. Next actions
1. With a real `actions:write` token, confirm a preflight passes on a real repo and that a second verification of the same commit performs no POST (compare the Actions run count before/after).
2. Decide whether reuse should also cover a commit whose run is outside the last 30 on that branch (paged search), and whether a deliberately re-requested run should be allowed.
3. Commit/merge and any APK build/install still need explicit approval.

## Remote verification exercised against a loopback fake GitHub — 2026-11-23 (f)

Branch `directive/model-routing` @ `471ef9d` (uncommitted). Only the files in §6 changed; the rest of the working tree was left untouched. No APK built or installed. Nothing committed, stashed, fetched, merged, pushed or installed.

### 1. Mission
Add an end-to-end test for the remote build/test verification using a local fake GitHub server, covering a queued-then-completed run, a run whose `head_sha` does not match, and a stale run, so the dispatch/poll/`head_sha` path is really exercised without a token. Report the test counts and what still cannot be covered locally.

### 2. What the new test does
`GitHubRemoteVerificationServerTest` runs a real HTTP server on `127.0.0.1:<ephemeral>` and points the repository at it, so the entire path executes over OkHttp instead of an interceptor stub: `inspectRepository` → `GET /commits/{ref}` (the pin) → `GET /actions/workflows` → `POST .../dispatches` → repeated `GET .../runs?branch=` → `WorkflowVerificationPolicy.evaluate`.
- **Queued then completed** (`runTests`, intent `test`): poll 1 answers `queued` with the matching `head_sha`, later polls answer `completed/success`. Asserts `TestResult` is 1 check passed, the output names the pinned SHA and `runs/42`, at least two polls happened (a queued run is never accepted), exactly one dispatch with body `{"ref":"aura/test-me"}`, the runs query carried `branch=aura/test-me`, and every request carried only the placeholder credential.
- **`head_sha` mismatch** (`buildProject`, intent `build`): the server returns a green run on the same branch and workflow for a different commit. Asserts the build is not a pass, the reason is "No GitHub Actions run matched", that run's URL never appears in the output, and no result is attributed to the candidate.
- **Stale run**: the run list deliberately returns an hour-old green run (matching `head_sha`) first and the freshly dispatched `queued` run second. Asserts the old success is not reused: verification times out as "did not finish", the stale `runs/99` URL is absent and the new `runs/100` URL is reported.

### 3. Production change needed for the test
- `GitHubCodingRepository` gained one internal test seam next to the existing `workflowPollIntervalMs`/`workflowTimeoutMs`: `internal var apiBaseUrl`. `repoUrl()` now builds from it instead of the hard-coded `https://api.github.com/`; production still defaults to `https://api.github.com/`, and `verifyToken` keeps its explicit real-GitHub URL. No behaviour changed for callers.

### 4. Two implementation notes
- `com.sun.net.httpserver` is **not** on the Android unit-test compile classpath (the Kotlin Android plugin compiles against `android.jar` only), so the fake server is written directly on `java.net.ServerSocket` with minimal HTTP/1.1 framing and `Connection: close` per response. No test dependency was added, so the offline build is unchanged.
- `dispatchWorkflow` still refuses to run without a saved token, which is correct production behaviour. The test therefore saves a placeholder string and asserts the server saw exactly that bearer value on every request — the path is exercised without any real credential, not by weakening the token check.

### 5. Verification
- New suite: `./gradlew :app:testDebugUnitTest --tests "com.aura.ai.coding.data.repository.GitHubRemoteVerificationServerTest" --offline --max-workers=1 --console=plain` → **BUILD SUCCESSFUL in 53s, exit 0, 3 tests / 0 failures / 0 errors / 0 skipped** (`backups/remote-fake-server-tests-5.log`).
- Regression suite: `--tests "com.aura.ai.coding.*" --tests "com.aura.ai.autonomy.*"` → **15 suites / 84 tests / 0 failures / 0 errors / 0 skipped**, exit 0 (`backups/remote-fake-server-suite.log`, counted from the 15 XML result files). Previous pass was 14 suites / 81 tests; +1 suite, +3 tests is exactly this file.
- Getting there took four failed attempts, all real signals rather than flaky noise: (a) the first command never started because the Gradle wrapper is at the repo root, not in `android/`; (b) `com.sun.net.httpserver` was unresolved on the unit-test classpath (`backups/remote-fake-server-tests-2.log`); (c) the `toHttpUrl` extension was imported/called wrongly (`-3.log`); (d) `mutate` correctly refused a missing token, and after a placeholder was added the fixture still sent `head_branch: aura/test-me` for every case (branch mismatch instead of the intended timeout) and OkHttp percent-encoded `branch=aura/self-dev-2` (`-4.log`). Fixed by writing the server on `ServerSocket`, importing `HttpUrl.Companion.toHttpUrl`, parameterising the fixture branch and URL-decoding the recorded query. No assertion was relaxed and no token check was weakened.
- **Still not covered locally:** a real GitHub API or Actions run (shapes are faithful but the server is my own; only a token can confirm them); whether a real token has `actions:write`, repository permission for workflows, or correct `workflow_dispatch` configuration; real runner behaviour, matrix builds, job-level logs and per-test counts (the API exposes one aggregate conclusion, which is why the code records one check); real rate limiting, 5xx/retry behaviour and clock skew beyond the harnessed `RUN_AGE_TOLERANCE_MS`; and the device, Hilt runtime and DB 5→6 migration (unchanged).

### 6. Files
- New: `android/app/src/test/java/com/aura/ai/coding/data/repository/GitHubRemoteVerificationServerTest.kt` (3 tests + the loopback server).
- Edited: `android/app/src/main/java/com/aura/ai/coding/data/repository/GitHubCodingRepository.kt` (`apiBaseUrl` seam, `repoUrl` uses it).
- Docs: `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `NEXT_STEPS.md`.

### 7. Next actions
1. With a real token, run `verifyCandidate` once against a genuine `aura/self-dev-*` branch and compare `head_sha`, conclusion, run URL and timestamps with GitHub; then force-push mid-run and confirm the moved-candidate refusal.
2. Idempotent dispatch keyed by `(workflow, head_sha)` and a preflight capability probe remain open (see `NEXT_STEPS.md`).
3. Commit/merge and any APK build/install still need explicit approval.

## Six-stage pipeline replaced by a checkpointed run record — 2026-11-23 (e)

Branch `directive/model-routing` @ `471ef9d` (uncommitted; 171 working-tree entries). Only the files in §7 changed; the rest of the working tree was left untouched. No APK rebuilt or installed. Nothing committed, stashed, fetched, merged, pushed or installed.

### 1. Mission
Question the six-stage persistent pipeline, then replace it with the simpler design that still gives restart recovery and per-commit verification: keep the pinned SHA, evidence-gated completion, the owner-approval gate and the activity log; drop the lease and the stage state machine; migrate the table or leave it unused. Re-run the autonomy and coding suites and update `AI_HANDOVER.md`, `PROJECT_STATUS.md` and `NEXT_STEPS.md`.

### 2. Why the pipeline was replaced
- The real workload is four network calls plus one string composition (OBSERVE is a metadata GET, PLAN resolves a commit, TEST and VERIFY each dispatch a workflow, RECORD formats the result). The machinery around it was ~503 lines across `GoalEnginePolicy`/`PersistentGoalEngine`/`GoalStore`/`AutonomousTaskEntity`/`GoalEngineModule`, a 17-column table, a 6-value status enum, a dependency chain, a lease, a per-stage attempt budget and a separate startup-recovery pass.
- **The lease was a correctness risk, not a guard.** `LEASE_MS` was 10 minutes, but a legitimate run can occupy 30 minutes (two sequential 15-minute workflow waits) while `AutonomousMissionScheduler` fires `runCycle` every 15 minutes. A live, working run could therefore be requeued as interrupted and re-dispatch a second paid workflow for the same commit — and burn its attempt budget toward BLOCKED while it was actually fine.
- The stage table created its own failure mode: a kill between RECORD and the objective update left the mission pinned forever, which required the previous pass to add `settleFinishedPipeline`.
- Dead weight the model forced: `ABANDONED` was never written; an exhausted PENDING stage returned `null` on an unreachable branch; `dependsOnStage` only ever encoded "previous list element" while `nextRunnable` also sorted by rank; `EXECUTE` existed only to be blocked.

### 3. Removed
- **Deleted files:** `autonomy/GoalEnginePolicy.kt`, `autonomy/PersistentGoalEngine.kt`, `autonomy/GoalStore.kt`, `data/local/entity/AutonomousTaskEntity.kt` (with the `TaskStage`/`TaskStatus` enums), `di/GoalEngineModule.kt`.
- **Deleted from the repository:** `resumeSelfDevelopment()` and `settleFinishedPipeline()`, the now-dead `Outcome.Idle` branch, and the two `recoverOnStartup()` calls in `ensureInitialized()`/`runCycle()`.
- **Deleted tests:** `GoalEnginePolicyTest.kt`, `PersistentGoalEngineTest.kt` (they tested the state machine itself).
- Measured: 1,322 → 1,115 lines across the replaced engine/store/entity/module, the runner, the repository and the DAO (**−207**), and −106 test lines; with the stage state space gone entirely (6 statuses × ordered stages × leases → 3 ordered steps over one row).

### 4. What replaced it
- **`SelfDevelopmentRunEntity`** (`self_development_runs`, unique per objective): branch, `candidateSha`, `testResult`, `buildResult`, `gapKind`, `lastError`, `starts`, status `RUNNING|VERIFIED|BLOCKED`. Each real result is written **as soon as it exists**, so a resume is "skip what is already recorded" rather than a lease negotiation.
- **`SelfDevelopmentRunPolicy`** (pure): `begin`/`restart`, `withCandidate`/`withTests`/`withBuild` (each rejects a blank detail), `verified` — which **refuses to mark a run verified without the pinned commit and both real results** — `blocked` (requires a reason), `gap`, `evidence`, `progress`. `MAX_STARTS = 3` blocks a run that keeps dying without progress instead of restarting forever; `TOOL_ATTEMPTS = 3` retains the existing bounded retry for "the tool could not run", and a completed result is never retried.
- **`SelfDevelopmentLedger`** + **`SelfDevelopmentRunStore`** (interface + Room impl): run CRUD and the append-only activity log, logging the start, each resume with exactly what is already recorded, the pinned SHA, each recorded result, and every stop.
- **`SelfDevelopmentRunner`** is now one ordered sequence: approval → inspect → isolation check → pin candidate → tests → build → `verified`. A finished run is **replayed from its record** (`VERIFIED` returns the same evidence; `BLOCKED` returns the same reason and gap), so the old "kill between result and objective update" hole cannot reopen and `settleFinishedPipeline` is unnecessary.
- **Repository:** `runSelfDevelopment` is the single entry point (guarded to an ACTIVE self-development objective) and is called from approval, from `runCycle` on restart, and from the review tap. A blocked run clears `activeObjectiveId`; a verified run completes the objective through `complete()`, which now also rejects blank evidence.

### 5. Schema
- Database **v5 → v6** via additive `SelfDevelopmentRunMigration5To6` (new table + unique `objectiveId` index; no rewrite, no drop, no data touched).
- The previous `autonomous_tasks` table is **left in place, unused** and is no longer part of the Room schema; dropping it would risk data for no benefit. `autonomous_activity_log` is unchanged and still used.

### 6. Verification
- Automated: `./gradlew :app:testDebugUnitTest --tests "com.aura.ai.autonomy.*" --tests "com.aura.ai.coding.*" --offline --max-workers=1 --console=plain` → **BUILD SUCCESSFUL in 3m 18s, exit 0**, **14 suites / 81 tests / 0 failures / 0 errors / 0 skipped** (`backups/checkpointed-run-tests-4.log`; XMLs in `android/app/build/test-results/testDebugUnitTest/`). Suite arithmetic: 85 − 17 (deleted state-machine tests) + 9 (new run-policy tests) + 4 (new runner tests) = 81.
- Migration suite: `--tests "com.aura.ai.di.DatabaseMigrationTest"` → **BUILD SUCCESSFUL, exit 0, 4 tests / 0 failures** (`backups/checkpointed-run-migration.log`); the new 5→6 test asserts the table and unique index are created and that nothing is dropped.
- Two failures occurred while getting there, both outside the code under test: (a) the first `./gradlew` was cancelled by a tool timeout mid-compile and its orphaned daemon kept `build/tmp/kotlin-classes/debug` locked, so the next run failed with `IOException: Unable to delete directory` (`backups/checkpointed-run-tests-2.log`); I waited for that daemon to go idle and re-ran rather than killing anything. (b) One test compile error, an un-smart-cast `Outcome` in the new replay test, fixed with an explicit cast (`...-3.log`). No assertion was relaxed and no test was skipped.
- Where the lease/attempt guarantees now live: "a finished run never runs again" is a replay test; "stuck work does not loop" is `repeatedStartsWithoutProgressBlockInsteadOfRestartingForever`; "no completion without evidence" is `SelfDevelopmentRunPolicyTest.aRunCannotBeVerifiedWithoutTheCommitAndBothResults`.
- **Not verified:** no live GitHub read or dispatch (no token), no on-device run, the 5→6 migration has not been executed against a real device database, and the Hilt graph is compile-checked only.

### 7. Infrastructure
- New main: `data/local/entity/SelfDevelopmentRunEntity.kt`, `autonomy/SelfDevelopmentRunPolicy.kt`, `autonomy/SelfDevelopmentRunStore.kt`, `autonomy/SelfDevelopmentLedger.kt`, `di/SelfDevelopmentModule.kt`.
- Rewritten main: `autonomy/SelfDevelopmentRunner.kt`, `data/local/dao/AutonomousWorkDao.kt`, `autonomy/AutonomousMissionRepository.kt`.
- Edited main: `autonomy/SelfDevelopmentWorkspace.kt`, `autonomy/SelfDevelopmentPolicy.kt` (docs only), `data/local/T1000Database.kt` (v6), `di/DatabaseModule.kt` (5→6 migration).
- Tests: new `SelfDevelopmentRunPolicyTest.kt`, rewritten `SelfDevelopmentRunnerTest.kt`, one new case in `DatabaseMigrationTest.kt`.
- Deleted: the five main files and two test files listed in §3.

### 8. Blockers (unchanged)
- No GitHub token with `actions:write`, so no live dispatch, no real `head_sha` comparison and no end-to-end build/test evidence.
- Honor CRT-NX1 not on ADB; `tailscale status` logged out → device migration 5→6 and the Hilt runtime are unverified.
- Commit/merge and APK build/install remain unauthorized.

### 9. Next actions
1. With a token: approve one self-development objective and confirm the evidence names the pinned SHA, the build duration and the real test counts.
2. Kill the app between the recorded results and the objective update, reopen, and confirm the objective completes from the stored `VERIFIED` run without re-dispatching anything.
3. Inspect `self_development_runs` and `autonomous_activity_log` on a device after upgrade (needs approval) to confirm the 5→6 migration and that `autonomous_tasks` is simply unused.
4. Follow-ups identified in review, not started: MockWebServer end-to-end verification test, preflight capability probe, idempotent dispatch keyed by SHA, local Windows-runner build/test.

### 10. Risks
- A run is now terminal on a tool failure after 3 attempts, with no lease-based resume; a transient GitHub outage therefore blocks the objective until the owner re-approves (a `BLOCKED` objective cannot currently be requeued). This is honest but less forgiving than the old retry-across-restart behaviour.
- Abandoned rows in the DB: `autonomous_tasks` stays behind, unused, in any database that ran v5.
- `SelfDevelopmentRunPolicy.verified` and `.blocked` throw on missing evidence/reason; every current caller satisfies them, but a future caller must handle the exception rather than assume a silent write.

## Review pass: one verification path, evidence-required completion — 2026-11-23

Branch `directive/model-routing` @ `471ef9d` (uncommitted). Only the files in §8 changed; the rest of the working tree was left untouched. No APK rebuilt or installed.

### 1. Mission
Re-read the candidate-verification policy, the goal engine and the self-development wiring with fresh eyes, remove what is unnecessary or dead, and close every path that could mark a stage or objective complete without real evidence.

### 2. Repository state
- Repository: this workspace (`C:\Users\shawn\Desktop\T1000-main`), branch `directive/model-routing`, HEAD `471ef9d` (unchanged).
- Nothing committed, stashed, fetched, merged, pushed or installed.

### 3. Work completed — dead code removed
- **`SelfDevelopmentWorkspace.attempt()` deleted**, together with the API that existed only for it: `SelfDevelopmentPolicy.Outcome`, `StageEvidence`, `evaluate(...)`, `Plan.requiredChecks`, and `BuildResult.summary()`. It had no production caller and was a *second*, unleased path that could report `Ready` with no stage ever recorded; the runner is now the only verification path. Its useful coverage moved to `SelfDevelopmentWorkspaceTest` (pin before build/test, candidate ref + SHA, tool failure → failed `Result`) and to three new runner tests.
- **`GoalEnginePolicy.DEFAULT_STAGES` removed** and `stages` made a required argument of `newTasks`/`ensurePipeline`. The only default pipeline contained `EXECUTE`, which the runner always blocks, so any caller relying on the default would have deadlocked the objective. `VERIFICATION_STAGES` is unchanged and remains the one pipeline this app creates.
- **Unused store/policy APIs removed:** `GoalStore.allTasks`/`recentActivity`, the matching `AutonomousWorkDao` queries, `PersistentGoalEngine.recentActivity`, and `WorkflowVerificationPolicy.recordLine` (each had test-only callers). Tests now assert the activity log through `observeActivity`, the same flow production reads.

### 4. Work completed — no completion without evidence
- **`GoalEnginePolicy.complete` rejects a blank result** (`require(result.isNotBlank())`), so no stage can be stored COMPLETED carrying an empty observation; a new policy test asserts the rejection.
- **`SelfDevelopmentRunner` RECORD** now blocks when the durable TEST or VERIFY result is blank instead of composing evidence that says "no build evidence". Completion therefore always names a build duration and real test counts for the pinned commit.
- **`AutonomousMissionRepository.complete()` no longer completes the RECORD stage itself.** The runner is the only writer of RECORD; the repository previously completed it with whatever string it was handed (including "Owner reviewed this objective").
- **`markActiveObjectiveReviewed()` no longer completes a self-development objective.** A review tap is not build/test evidence; for that category it resumes the verified pipeline instead. Research and other categories keep their existing owner-review completion.
- **Stuck-active pipeline fixed:** `resumeSelfDevelopment` previously returned silently when a killed process left every stage finished, pinning the mission to that objective forever. New `settleFinishedPipeline` completes the objective **only** from a non-blank durable RECORD result, and otherwise marks it BLOCKED from the blocked/failed stage's recorded reason and clears `activeObjectiveId`.
- Candidate-verification policy itself needed no logic change: `head_sha` matching, branch matching, stale-run rejection, and the `VERIFIED`/`FAILED`/`UNVERIFIED` split already refuse to treat a missing, queued, cancelled, timed-out or wrong-commit run as a pass.

### 5. Verification
- Automated: `./gradlew :app:testDebugUnitTest --tests "com.aura.ai.autonomy.*" --tests "com.aura.ai.coding.*" --offline --max-workers=1 --console=plain` → **15 suites, 85 tests, 0 failures, 0 errors, 0 skipped**, BUILD SUCCESSFUL, exit 0 (`backups/review-pass-tests-2.log`; XMLs in `android/app/build/test-results/testDebugUnitTest/`).
- First run (`backups/review-pass-tests.log`) compiled cleanly with **1 failure** in `PersistentGoalEngineTest.decisionsAndResultsAreRecordedWithRealDetail`: the in-memory fake returned activity in insert order, while the Room query returns newest first. Fixed by making the fake mirror the query (`sortedByDescending { it.id }.take(limit)`); no assertion was relaxed.
- New tests: unapproved run blocks OBSERVE without calling GitHub; a test run with zero tests blocks with `NO_TESTS`; a pipeline that reaches RECORD with empty build/test results blocks instead of verifying; `complete` with blank evidence throws. Removed three tests that exercised the deleted duplicate path.
- **Not verified:** no live GitHub read/dispatch (no token), no on-device run, and the Hilt graph is compile-checked only. The `settleFinishedPipeline` recovery path has no device exercise.

### 6. Outstanding work
- `RecoverySummary.notes` and `recoveredAnything` remain reported-but-unused outside tests; left in place as the recovery report shape, not removed.
- `runSelfDevelopment`'s read-only inspection still runs before the first lease, so a completed or blocked pipeline makes one metadata call. Harmless but not free.
- No UI to browse the full activity log, requeue a blocked objective, or inspect on demand; `EXECUTE` worker / automatic PRs still absent.

### 7. Blockers
- **Live evidence:** no GitHub token with `actions:write`; no live read or dispatch test in this pass.
- **Device:** Honor CRT-NX1 not on ADB; `tailscale status` logged out.
- **Commit/install:** not authorized.

### 8. Infrastructure
- Changed main: `SelfDevelopmentPolicy.kt`, `SelfDevelopmentWorkspace.kt`, `SelfDevelopmentRunner.kt`, `GoalEnginePolicy.kt`, `PersistentGoalEngine.kt`, `GoalStore.kt`, `AutonomousMissionRepository.kt`, `AutonomousWorkDao.kt`, `WorkflowVerificationPolicy.kt`.
- Changed tests: `SelfDevelopmentWorkspaceTest.kt`, `SelfDevelopmentPolicyTest.kt`, `SelfDevelopmentRunnerTest.kt`, `GoalEnginePolicyTest.kt`, `PersistentGoalEngineTest.kt`, `WorkflowVerificationPolicyTest.kt`.
- No schema change; DB stays at version 5.

### 9. Next actions
1. With a token, exercise one approved objective end to end and confirm the recorded evidence names the pinned SHA, build duration and test counts.
2. Kill the process between RECORD and the objective update, reopen, and confirm `settleFinishedPipeline` completes the objective from the durable RECORD result instead of leaving the mission stuck.
3. Device check (needs approval): confirm an approved objective with no candidate branch blocks and the activity log shows it.
4. Request commit/merge approval.

### 10. Risks
- `GoalEnginePolicy.complete` now throws on blank evidence; every current caller passes a non-blank string, but a future caller must handle the exception rather than assume a silent write.
- `settleFinishedPipeline` can complete an objective from a previous process's RECORD result; that result is itself only writable after TEST and VERIFY succeeded on the pinned commit, so the evidence chain holds.
- Removing `attempt()`/`evaluate()` deleted a convenience API; external or future callers must lease stages through the engine, which is the intended constraint.

## Gap detection wired to observed build/test/read evidence — 2026-11-23

Branch `directive/model-routing` @ `471ef9d` (uncommitted). Only the files in §3 changed; the rest of the working tree was left untouched. No APK rebuilt or installed.

### 1. Mission
Remove the dead end where `queueDevelopmentGaps` had no caller, by feeding it only evidence Aura actually observed: a blocked self-development stage's build/test result, plus a strictly read-only inspection of the saved repository.

### 2. Repository state
- Repository: this workspace (`C:\Users\shawn\Desktop\T1000-main`), branch `directive/model-routing`, HEAD `471ef9d` (unchanged).
- Nothing committed, stashed, fetched, merged, pushed or installed.

### 3. Work completed
- **New `DevelopmentGapInspection`** — a read-only pass over the saved self-development target: `inspectRepository`, `resolveCommit` for the candidate branch, and `readFile` for a fixed, bounded set of paths (`README.md`, `TODO.md`, `docs/TODO.md`, `docs/NEXT_STEPS.md`) on the default branch. It emits `OPEN_MARKER` signals only for `TODO`/`FIXME`/`XXX`/`HACK` lines in files it actually read, and `UNVERIFIED_CANDIDATE` when GitHub refuses to resolve the candidate branch. A blank target, unreadable repository or unreadable file produces **no** signal; the report says exactly which files were read. It never calls build/test or any write operation (asserted in tests).
- **`SelfDevelopmentRunner.Outcome.Blocked`** now carries `gap: DevelopmentGapPolicy.SignalKind?`, set only when a stage actually observed the condition: build failure → `BUILD_FAILED`, failing tests → `TESTS_FAILED`, zero executed tests → `NO_TESTS`, unresolvable candidate or a build/test tool failure that exhausted its 3 attempts → `UNVERIFIED_CANDIDATE`. Workspace, isolation, approval, missing-pin and `EXECUTE` stops carry `null`, because they prove nothing about the code.
- **`AutonomousMissionRepository.queueGapsFromBlockedRun`** is the caller: after an approved self-development run blocks, it combines the blocked stage's signal with the inspection report's signals, records the inspection summary as a durable decision, and calls `queueDevelopmentGaps(...)`. Results stay deduplicated by the unique `sourceKey` and always owner-approval-gated; if there is no observed signal and the inspection found nothing, no objective is created and the decision log says so.

### 4. Verification
- Automated: `./gradlew :app:testDebugUnitTest --tests "com.aura.ai.autonomy.*" --offline --max-workers=1 --console=plain` → **10 suites, 57 tests, 0 failures, 0 errors**, BUILD SUCCESSFUL, exit 0 (`backups/gap-wiring-tests-2.log`).
- New `DevelopmentGapInspectionTest` (3): markers in read files become one `OPEN_MARKER` per file with the real path and the pass dispatches/writes nothing; an unresolvable candidate becomes `UNVERIFIED_CANDIDATE`; a blank or unreadable workspace yields no signals.
- `SelfDevelopmentRunnerTest` gained a third test: a failing test run blocks TEST with `gap = TESTS_FAILED`, the reason contains the failure count, and the build stage never runs.
- First run (`backups/gap-wiring-tests.log`) had 1 failure: the inspection summary did not mention an unresolvable candidate branch even though the signal existed. Fixed by adding the note to the summary — no assertion relaxed; second run green.
- **Not verified:** no live GitHub read against a real repository (needs network/token), the Hilt graph only compiled, and no on-device run. The wiring runs only when an approved self-development objective blocks; there is no UI button for an ad-hoc inspection.

### 5. Outstanding work
- Build/test signals can only be produced by the GitHub Actions dispatch path, which still needs a token with `actions:write` for any real end-to-end run.
- No directory listing in `ICodingRepository`, so the read pass is limited to the four declared paths; a listing would let it inspect real source files.
- No UI to run inspection on demand or to browse all queued gaps beyond the existing queue list.
- `EXECUTE` worker / automatic PR creation, the full activity log UI and owner requeue of a blocked objective remain unimplemented.

### 6. Blockers
- **Live evidence:** no GitHub token with `actions:write`; no confirmed live read test in this pass.
- **Device:** Honor CRT-NX1 not on ADB; `tailscale status` logged out.
- **Commit/install:** not authorized.

### 7. Decisions
- Gaps come only from a triggered observation: a stage that ran and blocked, or a file that was actually read. Nothing is queued from a model opinion, a guess or an unread path.
- The inspection pass is read-only by construction (metadata, commit resolution, file reads) and asserts zero dispatch/write calls in its test; build/test evidence is taken from the pipeline that already ran those.
- Every gap stays approval-gated and deduplicated by `sourceKey`, so repeating the same observation cannot create another task.

### 8. Infrastructure
- New file `android/app/src/main/java/com/aura/ai/autonomy/DevelopmentGapInspection.kt`; changed `SelfDevelopmentRunner.kt`, `AutonomousMissionRepository.kt`; tests `DevelopmentGapInspectionTest.kt` (new) and `SelfDevelopmentRunnerTest.kt`.
- Logs: `backups/gap-wiring-tests.log` (pre-fix failure), `backups/gap-wiring-tests-2.log` (green); XMLs in `android/app/build/test-results/testDebugUnitTest/`.

### 9. Next actions
1. With a GitHub token, approve a self-development objective whose candidate branch fails its tests and confirm the queue receives a `TESTS_FAILED` task whose detail is the real failure, plus any TODO-marker tasks from the inspected files.
2. Then approve that queued task to prove the gap closes the loop (it will need a candidate branch, so it should block with `UNVERIFIED_CANDIDATE` until the owner creates one).
3. Device check with approval: DB unchanged (no migration in this pass) and the activity log shows the inspection summary.
4. Request commit/merge approval.

### 10. Risks
- Reading README/TODO docs on someone else's repository is bounded (4 files, 5 markers per file) but could produce low-value tasks; all are approval-gated so nothing runs automatically.
- A repository with many TODO markers across the four files can queue several low-priority objectives at once; they are deduplicated per file, not per marker.
- No new persistence or schema change, so the migration risk from the previous pass is unchanged.

## Goal engine actually runs the self-development pipeline — stages leased through takeNext/fail/block — 2026-11-23

Branch `directive/model-routing` @ `471ef9d` (uncommitted). Only the files listed in §3 were edited; the other working-tree entries were left untouched. No APK rebuilt or installed.

### 1. Mission
Make the persistent goal engine the real driver of an approved self-development objective, so a stage is genuinely RUNNING (leased) while work happens and a killed process is resumed or blocked on the next start instead of silently skipping to recorded results.

### 2. Repository state
- Repository: this workspace (`C:\Users\shawn\Desktop\T1000-main`), branch `directive/model-routing`, HEAD `471ef9d` (unchanged).
- Nothing committed, stashed, fetched, merged, pushed or installed. Working tree still holds the ~171 existing entries plus the edits below.

### 3. Work completed
- **`SelfDevelopmentWorkspace`** now exposes stage-level primitives — `inspect(rawTarget)` returning `Inspection.Ready(target, repository)` / `Inspection.Halted(reason)`, `pinCandidate(plan, target)`, `runCandidateBuild(...)`, `runCandidateTests(...)` — so a caller can execute one stage at a time. `attempt(...)` is retained as a sequential facade over exactly those primitives for any caller that runs the whole cycle in one coroutine; its ordering, evidence and blocked reasons are unchanged.
- **New `SelfDevelopmentRunner`** drives the five verification stages through the engine: `takeNext` (which persists RUNNING + a 10-minute lease and counts the attempt) → real work → `complete` with the evidence, or `fail` for a tool that could not run (bounded 3-attempt retry) or `block` for definitive evidence (missing/unreadable workspace, default-branch target, missing candidate branch, failed build, failing/zero tests, missing pinned commit). `OBSERVE` re-checks branch isolation; `PLAN` stores the pinned SHA as the stage result; `RECORD` composes evidence from the durable per-stage results via the new `SelfDevelopmentPolicy.evidence(...)`. `EXECUTE` is never claimed: it blocks with the reason that Aura has no automatic write path.
- **`AutonomousMissionRepository`** injects `SelfDevelopmentRunner` instead of calling `attempt` directly. `runSelfDevelopment` establishes the durable pipeline and maps `Verified` → objective completion (with the runner's evidence), `Blocked` → objective BLOCKED plus the recorded reason, `Idle` → a mission activity line with the engine's progress text. The old `persistStages` path (which wrote completed stages without ever leasing them) is deleted.
- **Restart resume:** `runCycle` now calls `resumeSelfDevelopment(active)` for the active objective, which re-runs the pipeline only when the objective is an ACTIVE `SELF_DEVELOPMENT` objective whose pipeline still has PENDING/RUNNING stages. Startup recovery in `runCycle`/`ensureInitialized` therefore turns an expired lease into either a resumed stage or a BLOCKED stage, and a BLOCKED pipeline is never retried.

### 4. Verification
- Automated: `./gradlew :app:testDebugUnitTest --tests "com.aura.ai.autonomy.*" --offline --max-workers=1 --console=plain` → **9 suites, 53 tests, 0 failures, 0 errors, 0 skipped**, BUILD SUCCESSFUL, exit 0 (`backups/goal-engine-running-tests-2.log`; per-suite XML: 2/6/6/5/… in `android/app/build/test-results/testDebugUnitTest/`).
- New `SelfDevelopmentRunnerTest` (2 tests): (a) a run killed by `CancellationException` while TEST holds its lease leaves TEST RUNNING with a live lease and no result; a restart before expiry takes nothing; after the lease expires `recoverOnStartup` reports 1 resumed stage and the next run re-tests the same pinned SHA and completes all 5 stages with evidence; (b) three kills exhaust the 3-attempt budget, and recovery after the last lease blocks TEST, stops VERIFY from running and makes the runner return `Idle`.
- First run (`backups/goal-engine-running-tests.log`) had 53 tests / 1 failure: the test advanced the clock by 1 ms between kills, so the lease was still live and no second attempt could start. Fixed the test clock/recovery (no assertion relaxed); second run green.
- **Not verified:** no on-device or real-process-death run; the runner has not executed against live GitHub Actions (no token with `actions:write`); Hilt graph for `SelfDevelopmentRunner` only compiled, not exercised in the app.

### 5. Outstanding work
- The `EXECUTE` worker and automatic PR creation are still absent; the reviewed pull-request flow remains the only write path.
- `queueDevelopmentGaps` still needs a caller that feeds it real `verifyCandidate`/`readFile` evidence.
- No UI to browse the full activity log (dashboard shows the newest 12).
- A BLOCKED objective stays active for owner review and blocks selection of the next objective; there is no owner "requeue/abandon blocked objective" action yet.

### 6. Blockers
- **Live dispatch/poll:** needs a GitHub token with `actions:write` and a repo with `workflow_dispatch` build/test workflows.
- **Device acceptance:** Honor CRT-NX1 not on ADB; `tailscale status` logged out. The v5 migration and the activity UI remain unverified on device.
- **Commit/install:** no authorization for commit, merge or APK installation.

### 7. Decisions
- The production path leases every stage; nothing is written as COMPLETED without an engine-issued lease, so leases and recovery are reachable in production, not only in tests.
- `fail()` is for a tool that could not run (retry within the attempt budget), `block()` for real evidence that the change is not verified; a blocked pipeline is terminal for the objective.
- A resumed run reuses the SHA stored as the completed PLAN stage's result instead of re-resolving the branch, so the verified commit is the one pinned before the interruption.
- `runCycle` resumes only ACTIVE self-development objectives with unfinished stages; it does not re-approve anything or retry blocked work.
- `attempt(...)` stays as a facade to keep the existing workspace contract and tests intact while the runner uses the same primitives.

### 8. Infrastructure
- Android app module; Gradle run from repo root, `--offline --max-workers=1`; Room v5 (`autonomous_tasks`, `autonomous_activity_log`); Hilt `SingletonComponent` with `RoomGoalStore` bound; GitHub access via `ICodingRepository`.
- Test result XMLs: `android/app/build/test-results/testDebugUnitTest/`; logs: `backups/goal-engine-running-tests.log` (pre-fix) and `backups/goal-engine-running-tests-2.log` (green).

### 9. Next actions
1. Run one real approved self-development objective against a repository whose `aura/self-dev-*` branch exists, and confirm the activity log shows a STARTED line per stage and a completed objective whose evidence contains the pinned SHA.
2. Kill the app (or force-stop it) during the TEST build wait, reopen after 10 minutes and confirm the objective resumes the same stage instead of restarting or skipping it; repeat until the attempt budget blocks it.
3. Device-install with approval and confirm database 4→5 migration plus the activity section.
4. Request commit/merge approval when the owner is ready.

### 10. Risks
- After a crash, an objective waits for the 10-minute lease to expire before it resumes; that delay is deliberate (it prevents two workers running the same stage) but is user-visible.
- Build/test runs can take up to 15 minutes each, so a stage lease may expire while the tool is still working if the app process is alive longer than the lease; a later cycle could then re-run that stage. The stage is idempotent (read/build/test only), but it costs another run.
- The GitHub write path is still owner-only; nothing in this pass can merge or deploy.

## Master directive pass 2 — candidate-commit verification, persistent goal engine, gap→task wiring — 2026-11-23

Branch `directive/model-routing` @ `471ef9d` (uncommitted). 171 working-tree entries; 154 pre-existing were left untouched. APK not rebuilt or installed in this pass.

### 1. Mission
Make autonomous self-development operational: verify the code Aura proposes (not the default branch), persist and resume its development cycle across restarts, and turn observed repository gaps into deduplicated, owner-gated tasks.

### 2. Repository state
- Repository: this workspace (`C:\Users\shawn\Desktop\T1000-main`), branch `directive/model-routing`, HEAD `471ef9d`.
- Nothing committed, stashed, fetched, merged, pushed or installed. Working tree has 171 changed/untracked entries.

### 3. Work completed
- **Candidate verification (`§1`).** `WorkflowVerificationPolicy.kt` rewritten around `WorkflowTarget` (workflow, path, branch, commit), `WorkflowVerification` (target, observed run, dispatch/finish timestamps, `VERIFIED|FAILED|UNVERIFIED`, reason) and `recordLine` for durable logging. It rejects: a missing run, a `head_sha` that differs from the candidate, a different branch (default branch never substituted), a different workflow, a run created before dispatch (stale, 120 s skew tolerance), timeout, non-finished, cancelled/timed-out/startup-failure, and reports only genuine failing conclusions as `FAILED`.
- `GitHubCodingRepository`: new `verifyCandidate(owner, repo, intent, ref, expectedCommitSha)`; `resolveCandidate` resolves a branch/tag to its exact SHA via `GET /commits/{ref}`, and accepts a 40-hex commit SHA only when it is the head of a branch (`/commits/{sha}/branches-where-head`), because Actions cannot be dispatched at a bare SHA. Dispatch uses the resolved branch; polling selects only runs whose `head_sha` matches and that were created at/after dispatch. Test seams `workflowPollIntervalMs`/`workflowTimeoutMs`. `buildProject`/`runTests` now take `ref` + `expectedCommitSha` and map the verification record through the existing result types. `dispatchWorkflow` builds its JSON with kotlinx serialization (Android unit tests cannot call `org.json`).
- `ICodingRepository`: added `ref`/`expectedCommitSha` to build/test and `resolveCommit`. `MockCodingRepository` updated.
- **Persistent goal engine (`§2`).** New entities `AutonomousTaskEntity` (`autonomous_tasks`, unique `(objectiveId, stage)`, lease, attempt budget, dependency stage) and `AutonomousActivityEntity` (`autonomous_activity_log`, append-only). New `AutonomousWorkDao`, `GoalStore` port + `RoomGoalStore`, `GoalEnginePolicy` (pure state machine: strict stage order, dependency check, lease expiry, recovery, bounded retries, terminal failure, progress text), `PersistentGoalEngine` (startup recovery that logs what it resumed, idempotent `ensurePipeline`, `takeNext`, `complete`/`fail`/`block`, decisions, recent activity, progress), and `GoalEngineModule` (`@Binds`). Database version 5 with an additive `GoalEngineMigration4To5`; no destructive fallback, existing tables untouched.
- **Self-development (`§3`).** `SelfDevelopmentWorkspace` now resolves the candidate review branch and pins its SHA before running anything, builds/tests `ref = plan.branch` with `expectedCommitSha`, and blocks with a concrete reason when the branch does not exist. `SelfDevelopmentPolicy` gains `StageEvidence` and candidate-commit reporting; evidence now says it verified the candidate commit and that a default-branch run is never evidence. `DevelopmentGapPolicy` converts observed signals (failed build, failed tests, no tests, unverifiable candidate, untested change, open marker) into priority-sorted, stable-key, always-approval-gated `MasterMissionPolicy.Seed`s; `AutonomousMissionRepository.queueDevelopmentGaps` persists them idempotently.
- `AutonomousMissionRepository`: recovers interrupted stages on startup and at every cycle, records the selection decision, creates the durable verification pipeline for approved self-development work, persists real per-stage outcomes (`OBSERVE/PLAN/TEST/VERIFY`, stopping at the first stage without evidence), completes `RECORD` on objective completion, and exposes the 12 newest activity rows in `AutonomousMissionDashboard.activity`.
- `ResearchScreen.kt`: mission card now shows the durable activity log (kind, message, detail).

### 4. Verification
- Focused: `./gradlew :app:testDebugUnitTest --tests "com.aura.ai.autonomy.*" --tests "com.aura.ai.coding.*" --offline --max-workers=1` → BUILD SUCCESSFUL, exit 0 (`backups/directive2-tests-3.log`).
- Full selected suite (agent, data.remote, data.settings, media, coding, autonomy): **97 suites, 447 tests, 0 failures, 0 errors, 2 skipped**, BUILD SUCCESSFUL, exit 0 (`backups/directive2-full.log`; first run `directive2-tests.log` had 77 tests/8 failures — see Decisions).
- New tests: `GitHubWorkflowVerificationTest` (5: candidate dispatch/pin, wrong-commit run, timeout, moved candidate, bare SHA without branch), `GoalEnginePolicyTest` (9), `PersistentGoalEngineTest` (6), `DevelopmentGapPolicyTest` (4); `WorkflowVerificationPolicyTest` rewritten (11); `SelfDevelopmentPolicyTest` + `SelfDevelopmentWorkspaceTest` updated for candidate-branch evidence.
- **Not verified:** no GitHub token → no live dispatch/poll, no real `head_sha` comparison against GitHub; no ADB device/tailnet; the Room 4→5 migration has not been exercised on a device; no APK built or installed.

### 5. Outstanding work
- No automatic code authoring: the `EXECUTE` stage exists in `DEFAULT_STAGES` but is deliberately excluded from `VERIFICATION_STAGES` until a code-producing worker is attached; Aura still writes only through the owner-started reviewed PR flow.
- PR creation is not driven by the engine (no model call site yet); `queueDevelopmentGaps` needs a caller that feeds it real signals from `verifyCandidate`/`readFile`.
- Activity list is capped at 12 and not paginated; no UI to browse full history.
- Agent orchestration, research→skill conversion, deployment monitoring/rollback and self-evaluation metrics are still unimplemented from the master directive.

### 6. Blockers
- **Live verification:** needs a GitHub token with `actions:write` and a repo containing `workflow_dispatch` build/test workflows. Cause of every unverified claim in §1.
- **Device acceptance:** Honor CRT-NX1 not on ADB; `tailscale status` logged out. Needed for the migration and the new activity section.
- **Commit/install:** no authorization given for commit, merge or APK installation.

### 7. Decisions
- Pin the candidate by `head_sha`, never by newest-run-on-branch alone. A run for other code is discarded, and the default branch is named explicitly when the caller omits `ref`.
- A bare commit SHA is accepted only when it is a branch head, because `workflow_dispatch` has no SHA ref; refusing is better than silently verifying another branch.
- Unfinished/cancelled runs are `UNVERIFIED`, not `FAILED`; only a real failing conclusion is `FAILED`. Both block self-development.
- Attempts are counted at stage start (max 3), leases expire after 10 minutes, and recovery either re-queues once or blocks — no infinite retry.
- `VERIFICATION_STAGES` omits `EXECUTE` rather than marking an unimplemented stage complete; a test asserts this.
- Failing tests in the first run were fixed by correcting real behaviour (blocked pipeline no longer ran earlier pending stages; dispatch JSON moved off `org.json`) and by correcting wrong test expectations — no assertion was weakened.

### 8. Infrastructure
- GitHub REST via the saved token in `SecureStorage` (unverified live). Actions polling interval 15 s, cap 15 min per verification.
- LM Studio `http://100.119.117.56:1235/v1` over Tailscale (owner-saved; not auto-defaulted), Ollama locally, OpenRouter/OpenAI image keys unchanged. No secrets were read, logged or written.

### 9. Next actions
1. With a token: run `verifyCandidate` for a real branch and compare the recorded `head_sha`/conclusion/URL with GitHub; confirm a moved branch is refused.
2. On a device: install after approval and confirm the DB migrates 4→5 without data loss, then check the activity section and a blocked self-development attempt with no candidate branch.
3. Wiring: call `queueDevelopmentGaps` from a read-only inspection pass so gaps come from real build/test/read results, and attach the PR flow as the `EXECUTE` worker.

### 10. Risks
- The candidate verification makes two sequential long waits (build then tests, up to 15 min each); an approved objective can take 30 minutes.
- `autonomous_tasks`/`autonomous_activity_log` grow without pruning; activity queries are indexed and limited, but no retention policy exists.
- The 4→5 migration is SQL-only and untested on hardware; an error there would surface as a launch failure, not data loss (no destructive fallback).
- GitHub may report a successful run for another commit if the branch is force-pushed mid-verification; that is refused by `head_sha`, but the dispatch itself cannot be rolled back.
## Master directive pass 1 — real remote build/test, Tailscale acceptance for LM Studio and the Windows agent — 2026-11-22

Branch `directive/model-routing` (not `directive/issue-21-canonical-mission`). Nothing committed; APK not installed.

**What this directive actually asked for, versus what exists now.** The self-development stack was already non-mock in one important way: `ExternalIntegrationModule` binds `ICodingRepository` to `GitHubCodingRepository` (real GitHub REST), and `MockCodingRepository` is dead code that nothing injects. The genuine gap was that `GitHubCodingRepository.buildProject`/`runTests` both returned `UnsupportedOperationException("Remote builds are not configured…")`, so `SelfDevelopmentWorkspace` could inspect a repository and then always reported `Blocked`.

- **Real remote build/test (Objectives 2 and 3).** `buildProject` and `runTests` now dispatch the repository's active `build`/`test` GitHub Actions workflow on the default branch (`workflow_dispatch`), poll the run every 15 s for up to 15 min, and map the result through the new `WorkflowVerificationPolicy`. A queued or unfinished run is reported as unverified, never as a pass; GitHub's aggregate conclusion is recorded as **one** check and the output says per-test counts are unavailable, so nothing is invented. A missing or ambiguous matching workflow is an explicit error naming the candidate paths. Only `workflow_dispatch` workflows can be started.
- **Tailscale was actively blocking the directive's own configuration.** `LmStudioEndpointPolicy.isLocalOrPrivateHost` refused `100.64.0.0/10`, so the directive's endpoint `http://100.119.117.56:1235/v1` was rejected with "public addresses are refused". It now accepts the tailnet range (and the refusal copy names Tailscale). Same class of bug fixed in `WindowsDesktopAgentClient`, which had a third private-IP copy: it now delegates to `PrivateNetworkAddressPolicy` and accepts a tailnet PC address.
- **WizardLM as a local reasoning model — deliberately not auto-selected.** I first defaulted `DEFAULT_LM_STUDIO_URL`/`lmStudioModel` to the directive's values; the existing guard test `T1000SettingsLmStudioDefaultsTest` ("uses the owner's local server address and no assumed model") failed on purpose, and it is right to: claiming a model the phone has not verified is the "do not guess the model tag" rule. Both defaults were reverted. The owner saves `http://100.119.117.56:1235/v1` + `wizardlm-7b-uncensored` in Settings, and the address now validates.
- **Unchanged and still true:** `createFile`/`modifyFile`/`deleteFile` remain deliberately unavailable; the only write path is the reviewed pull-request flow (`proposeCodeChange`), which is what `SelfDevelopmentWorkspace`'s design assumes. Build/test now take real time (up to 15 min each), so an approved self-development attempt is a long operation, not an instant one.

### Verification
- `./gradlew :app:testDebugUnitTest --tests "com.aura.ai.agent.*" --tests "com.aura.ai.data.remote.*" --tests "com.aura.ai.data.settings.*" --tests "com.aura.ai.media.*" --tests "com.aura.ai.coding.*" --tests "com.aura.ai.autonomy.*" --offline --max-workers=1` → **416 tests, 0 failures, 2 skipped** (`backups/directive-tests-4.log`). New: `WorkflowVerificationPolicyTest` (6) and the tailnet case in `LmStudioEndpointPolicyTest`. A first run failed to compile on a missed call site; three runs failed on my temporary LM Studio defaults and were reverted rather than re-baselined.
- **Not verified:** no GitHub token on this machine, so no live workflow dispatch, no real run polling and no real token-permission check; no device, no tailnet (`tailscale status` logged out). The remote build/test path is compile- and policy-tested only.
- **Still not implemented from the directive** (reported plainly, not as done): persistent goal-engine resume across restarts, specialist-agent orchestration, autonomous research-to-skill conversion, deployment monitoring/rollback, continuous self-evaluation metrics, and the Windows runner's own build/test actions.
## Local-first model routing, Tailscale range, OpenAI GPT Image provider — branch `directive/model-routing` — 2026-11-22

Owner approved creating `directive/model-routing` from `directive/issue-21-canonical-mission` @ `471ef9d`. 152 pre-existing working-tree entries are untouched; nothing committed.

- **Configurable automatic order, default local-first.** New `AutomaticRoutePriorityPolicy` (settings package) parses/encodes the saved order and documents the default `OLLAMA → LM_STUDIO → OLLAMA_CLOUD → OPENAI_COMPATIBLE`. `T1000Settings.automaticRoutePriority` is read from the new `automatic_route_priority` preference and passed into `ProviderFallbackPolicy.select`, so Settings, the dashboard and `ProviderChatRouter` all use the same order. `SettingsRepository.setAutomaticRoutePriority` + `SettingsViewModel.preferLocalModels()/preferCloudModels()` change it without a rebuild; the Settings "AI provider" section shows the current order and both buttons. An empty or unreadable saved value falls back to the documented default, and providers missing from a saved value are appended in default order.
- **Tests updated for the new documented order** (they previously asserted cloud-first on purpose): `ProviderFallbackPolicyTest` (renamed `automaticModeDefaultsToLocalFirstThenHostedProviders`, added saved-cloud-first and empty-priority cases), `ProviderFallbackPolicyLmStudioTest`, `ActiveProviderPolicyTest` (3 cases), `ProviderChatRouterLmStudioTest` (saves an explicit LM-Studio-first order), `ProviderChatRouterTest` (`automaticModeUsesLocalOllamaBeforeConfiguredCloud`; the credit-blocked cooldown and cloud-timeout/credits fallbacks now save cloud-first explicitly). New tests: `AutomaticRoutePriorityPolicyTest` (6).
- **Tailscale treated as private.** New `PrivateNetworkAddressPolicy.isPrivateIpv4` covers 10/8, 172.16/12, 192.168/16 **and 100.64.0.0/10**; both `OllamaLocalPortFallbackPolicy` and `OllamaRepository.adbTunnelFallbackUrl` now delegate to it instead of keeping private copies. Unit tests: `PrivateNetworkAddressPolicyTest` (4, including a 100.101.102.103 alternate-port recovery case). Ollama still needs no public exposure for this: the phone reaches the tailnet address over the private range.
- **Clear offline error.** With automatic fallback on and no hosted route configured, a total failure now appends "No cloud model is configured, so there is no hosted fallback. Start Ollama on your PC, connect the same Wi-Fi or tailnet, and check that the saved local model is installed." Single-route explicit-provider failures keep their exact previous messages (two tests assert them).
- **OpenAI GPT Image provider (create + edit).** New `OpenAiImageRepository` uses `POST https://api.openai.com/v1/images/generations` (JSON) and `POST /v1/images/edits` (multipart `image`), sends no `response_format` (GPT Image models always return base64) and reads `data[0].b64_json`. New `ImageGenerationRouter` dispatches explicit image requests between OpenRouter and OpenAI from the new `image_provider` preference; `CreationsViewModel` and `CreateImageTool` use it. Video stays on OpenRouter and its copy now says so. The OpenAI key lives in the existing encrypted `SecureStorage` (`openai_image_api_key`), is read per request, and is never logged, echoed in errors, or bundled; the Settings UI has a masked-entry-free text field plus save/clear and a "saved/not saved" line. `DEFAULT_OPENAI_IMAGE_MODEL` is **`gpt-image-2.5-sunburst`**, not `gpt-image-1` (OpenAI shut `gpt-image-1` down on 23 October 2026; `dall-e-*` was retired 12 May 2026). Image *edit* is implemented and unit-testable but has no UI entry point yet.
- **Model tag honesty.** Nothing hardcodes a WizardLM tag. The Ollama library has **no 7B `wizardlm-uncensored`**: `ollama.com/library/wizardlm-uncensored` ships only 13B (`:latest`/`:13b` 7.4 GB Q4_0, plus `13b-llama2-q2_K…q4_1`). Requests for "WizardLM 7B Uncensored" must resolve to either `wizard-vicuna-uncensored:7b` (7B, Llama 2 era) or the 13B `wizardlm-uncensored` tags — owner decision pending. The PC's LM Studio (loopback `127.0.0.1:1235`) does list a `wizardlm-7b-uncensored`, which is the likely origin of the 7B name.

### Verification
- `./gradlew :app:testDebugUnitTest --tests "com.aura.ai.agent.*" --tests "com.aura.ai.data.remote.*" --tests "com.aura.ai.data.settings.*" --tests "com.aura.ai.media.*" --offline --max-workers=1` → **369 tests, 0 failures, 2 skipped** (`backups/model-routing-tests-4.log`). Two earlier runs failed on the order updates and were fixed; logs kept as `model-routing-tests{,2,3}.log`.
- Not verified: no live OpenAI request (no key on this machine), no device/tailnet test (Honor CRT-NX1 not on ADB; `tailscale status` is logged out), no Ollama pull. Nothing was installed.
## On-device acceptance pass on the approved APK — 2026-11-19

- **Install:** owner-approved APK SHA-256 `125e6bb421fd04a5e687ec1594f0020d8c64dcd6a9f13776eb013473935d89ab` verified locally, then `adb install -r` on the Honor CRT-NX1. Device hash of the installed `base.apk` is the **same hash**, signer unchanged (`1889aa1e`), `firstInstallTime` unchanged (data preserved). App-data backup taken first via `adb exec-out run-as … tar` → `android/app/build/backup/aura-data-preinstall-2026-11-19.tar` (10.4 MB, 128 entries, includes `shared_prefs/t1000_secure_prefs.xml` and `databases/t1000_database{,-wal,-shm}`). An earlier attempt wrote a 484 MB tar of the whole accessible filesystem (the `cd` inside `run-as` was mangled by Git-Bash path conversion); it was deleted. **Use `MSYS_NO_PATHCONV=1` for every `/data/...` path.**
- **Dashboard (automatic mode, LM Studio unreachable):** `Provider: Automatic routing`, `Model: qwen/qwen3.5-2b`, `Connection: Not applicable — the LM Studio check below reports its own status.`, `Server: http://192.168.8.18:1234/v1`, `Last successful LM Studio connection: never`, `Current response source: ollama · qwen3:4b-q4_K_M` after real replies. Provider row switches correctly when choosing local LM Studio (`Provider: Local LM Studio`, `Model: none selected`, `Connection: Not connected (the last check failed)`). **Defect:** in automatic mode the Provider/Model rows show the LM Studio model, but the first attempt actually went to the cloud provider ("your configured cloud provider failed: … The selected model returned no text") and the answer came from local Ollama — the top rows do not follow the provider that really answers.
- **LM Studio check / discovery:** `Test / find models` → honest failure after ~35 s, nothing reported as connected. **Defect:** the failure copy is Ollama-specific ("Can't reach Ollama at http://192.168.8.18:1234/v1 … Ollama port … (timeout)") in the LM Studio section. Saved address is the default **1234**, while the PC serves on **1235**.
- **Save & use:** saves the typed model ID and reports `Saved, but the connection test failed: Can't reach Ollama at http://192.168.8.18:1234/v1 … (timeout)` — honest, but the same Ollama wording.
- **Chat through LM Studio:** honest failure bubble `Unexpected response from Ollama: unexpected LM Studio response`. Setting quantity: a stray IME/`input text` space produced `qwen/qwen3. 5-2b` on the first attempt; cleared and retyped correctly.
- **Working route, two turns:** first message answered after fallbacks (cloud → "no text" → LM Studio failed → local Ollama) with "CLOUDOK. I'm back. Let me know how I can assist you."; follow-up answered "TURN2. Standing by. What do you need?". So streaming, fallback and conversation continuity work on-device.
- **Chat header:** FAILS visually — with the trailing control reading "Turn on hands-free" the header title clips to `A` / `ur`, and the provider/model status line under it never appears (absent from the accessibility tree too). The per-message chip (`EXEC` + `Answering directly`) and fallback lines do show.
- **Build tab false positive:** with LM Studio unreachable, the app-builder card still claims `Local LM Studio connected · local inference / Model: qwen/qwen3.5-2b / Endpoint: http://192.168.8.18:1234/v1` — a success claim with no successful API response.
- **Incident, reported to the owner:** blind coordinate taps while the screen changed opened the Phone app, exposed a carrier USSD data-bundle prompt, and MTN then sent "You have been credited with R10. R11.10 will be deducted on your next airtime or bundle purchase". The USSD prompt was cancelled (Cancel), not confirmed. No settings were changed in the dialer by intent; the owner should check airtime/bundle state. After this, all taps were made through `android/app/build/acceptance/ui.sh`, which dumps the screen and taps an exact-match element.
- **Changed on the device, for the owner to revert if unwanted:** AI provider is now **Automatic (online first)** (was explicit cloud — restore with `Save & use cloud model` in the Cloud model section), LM Studio model ID saved as **qwen/qwen3.5-2b** (was empty), hands-free back **ON** as before.
- **Still blocked by the loopback-only bind:** LM Studio discovery, Save & use success, LM Studio check success, last-successful-LM-Studio line and any LM Studio answer. Network evidence: from the phone `192.168.8.18:1235`/`:1234` never connect while `:11434` answers in 0.05 s.
- Artifacts: `android/app/build/acceptance/` (screenshots 01–41, UI dumps, `ui.sh`). No source changed; no unit tests run for this pass (device-only). Git remains `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no remote, nothing committed.

## Phone→LM Studio reachability re-check — still blocked, read-only — 2026-11-19

- Honor CRT-NX1 is still attached over wireless debugging (`adb-tls-connect`, `192.168.8.17/24` on `wlan0`). Nothing was installed, launched or changed on it, and no app UI was opened.
- From the phone itself (`adb shell curl`): `http://192.168.8.18:1235/v1/models` → **code=000 after 8.0 s** (connection never established), `http://192.168.8.18:1234/v1/models` → **code=000**, while `http://192.168.8.18:11434/api/tags` → **HTTP 200 in 0.05 s**. So the phone's LAN path, IP routing and the Private-profile network are fine; only the LM Studio port is unreachable.
- PC side: `netstat -ano` shows exactly one listener, `TCP 127.0.0.1:1235 LISTENING pid 2980` (`C:\Users\shawn\AppData\Local\Programs\Bionic\Bionic.exe` — LM Studio's server). `http://127.0.0.1:1235/v1/models` → **HTTP 200** listing `qwen/qwen3.5-2b`, `phonon-40m-multilingual`, `wizardlm-7b-uncensored`, `text-embedding-nomic-…`; `http://192.168.8.18:1235/v1/models` → **no response** even from the PC itself, i.e. the loopback bind, not the phone, is the blocker. Nothing listens on 1234.
- Firewall: `netsh advfirewall firewall show rule name=all dir=in` (runs unprivileged here) has **no inbound rule for TCP 1235, none for TCP 1234, and no rule naming LM Studio or Bionic**. Firewall profiles: Domain on, **Private on**, Public off; the Wi-Fi (`Beatkulture`, `Wi-Fi 3`) is categorized **Private**, so once serving is on, inbound would be dropped by the default block until a Private-profile allow rule exists.
- Exact remaining blockers, in order: (1) LM Studio is bound to `127.0.0.1` only — its Developer/Server pane's local-network serving toggle must be turned on (and it must stay on, not only for the JIT port); (2) no Windows Firewall inbound allow rule exists for the serving port — add one for **TCP 1235** if the current port is kept, or **TCP 1234** if the port is changed to match Aura's default `http://192.168.8.18:1234/v1`; Private profile only, Public left off, no port-forwarding.
- No source changed; no automated test applied to this check (it is a network/configuration probe, and the unit suite was unchanged). APK still `125e6bb4…935d89ab`, not installed. Git remains `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941` with no remote; nothing committed.

## Build-tab timing test: tooling ready, measurement blocked — 2026-12-06

- **Phone is on adb again**: `CRT-NX1` as `adb-AYAV6R3707021141-9Vd6ZA._adb-tls-connect._tcp`, wlan0 `192.168.8.6`; PC still `192.168.8.18` on Private Wi-Fi `Beatkulture Wi-Fi 3`.
- **Phone-side gate result for LM Studio, today: FAIL.** `curl http://192.168.8.18:1235/v1/models` returns `http=000 total=5.003` (dropped, not refused) and the same for 1234; nothing is listening on either port (`netstat` empty, no LM Studio process) and phone→PC `ping` is 100 % loss. Windows Firewall has Private inbound enabled with no allow rule for these ports.
- **Firewall is the LAN blocker, established experimentally**: a plain Python listener on `0.0.0.0:1236` answered `127.0.0.1` but the phone never connected to `192.168.8.18:1236`, so the block is inbound filtering, not LM Studio's bind alone.
- **A firewall-free route works**: `adb reverse tcp:1236 tcp:1236` + phone `curl http://127.0.0.1:1236/v1/models` → **http=200, connect=0.002 s, 110-byte body**, mapping removed afterwards. `LmStudioEndpointPolicy` accepts loopback (`isLocalOrPrivateHost`), so Aura can be pointed at `http://127.0.0.1:1235/v1` with LM Studio on its default loopback bind — no LAN exposure, no firewall change. Tailscale (`100.64.0.0/10` is also allowed) is a third route; a Tailscale interface is present.
- **New tooling:** `tools/lmstudio-probe-counter.py` (`--mode serve` replies 200 with a models body; `--mode hold` accepts and never replies) logs each connection with a timestamp, which is how attempt count is proven — one connection = single attempt, two = retry. `tools/measure-build-probe.sh` provides `tunnel`/`untunnel` (adb reverse), `gate` (phone-side curl, exits 2 unless `http=200`) and `measure` (starts the counter, taps only a node whose exact text is `Refresh connection`, polls the card for `unreachable`, prints elapsed ms plus the counter's connections). If the button text is absent it exits 3 without tapping anything — important after the earlier blind-tap incident.
- **Verified without installing anything:** `bash -n` clean; tunnel add/remove confirmed via `adb reverse --list`; gate exits 2 with a hint naming the tunnel route; measure exits 3 on the current screen (chat) with no tap and no counter log; PC-side counter answered `127.0.0.1` with 200.
- **Bug fixed in both scripts:** they used `adb -t <serial>`, which only accepts a numeric transport id and failed with `invalid transport id` on the mDNS serial. `tools/measure-build-probe.sh` and `tools/install-approved-aura.py` now use `-s`.
- **Not measured, and why:** the installed app is `lastUpdateTime 2026-11-21` — it predates the single-attempt probe, so timing it would only re-measure the old retry. Measuring the new behaviour needs the `60d5d626…` APK installed first, which is not approved. Nothing was installed or tapped.
- To finish: approve/install `60d5d626c960e324162fc162edb81677db943619157e79e83ec4afa86efdfa35`; start LM Studio with its server on; open Aura's Build tab; `tools/measure-build-probe.sh measure <serial> 127.0.0.1:1235` (after `tunnel <serial> 1235`, with Aura's LM Studio URL set to `http://127.0.0.1:1235/v1`) or the LAN address once a rule exists. Expect one connection and ~3 s, versus two connections and ~6–7 s on the old build.
- **Script relocated 2026-12-06:** `measure-build-probe.sh` moved from `android/app/build/acceptance/` to `tools/` because `gradle clean` deletes `android/app/build/` and would have taken the tool with it. It calls `tools/lmstudio-probe-counter.py` next to itself (no repo-root lookup at all) and writes its UI dump and counter log to `tools/test-ui/`, gitignored as `/tools/test-ui/` in the runtime-artifacts section, instead of into the build tree. Modes, exit codes and the exact-text `Refresh connection` tap guard are unchanged; `bash -n` clean and the old `acceptance/` directory is removed.
- **Reviewed the moved script 2026-12-06:** the repo-root lookup (`ROOT`) had gone dead once the counter resolved to `$DIR/` and was removed, `tools/test-ui/` is now created once before the first dump instead of on every dump plus again later, the precondition reads the screen once (`SCREEN=$(texts)`) instead of parsing the same dump twice, and the gate uses `cmd || true` instead of `set +e`/`set -e`. Kept as-is deliberately: the in-repo `test-ui/` output directory (a temp dir would lose the UI dump that documents what was on screen when a tap was decided — the evidence that matters after the blind-tap incident) and a directory-level ignore rather than two filename rules. `bash -n` clean; unknown mode still exits 2; `gate` against a bogus serial exits 2 with the tunnel hint. Not re-run: tunnel/gate/measure against the phone. Follow-up whitespace tidy of `.gitignore`: `/tools/test-ui/` sits directly beside `**/*.log` in the runtime-artifacts block and the stray CR on the `/.aura-dj-state/` line is gone; `git check-ignore` still matches `tools/test-ui/probe-ui.xml` (via the directory rule) and `tools/test-ui/probe-counter.log` (via `**/*.log`).

## Debug APK rebuilt from current source — 2026-12-06

- `:app:assembleDebug` **BUILD SUCCESSFUL in 3m 28s**, EXIT=0 (`android/app/build/logs/assemble-debug-2026-12-06.log`). `packageDebug` executed; `compileDebugKotlin` was UP-TO-DATE because the focused test run had already compiled the debug variant after the edits.
- **New APK:** `android/app/build/outputs/apk/debug/app-debug.apk`, 106,943,244 bytes, **SHA-256 `60d5d626c960e324162fc162edb81677db943619157e79e83ec4afa86efdfa35`** (previous, now stale: `0d5aafa9…`). Written to `app-debug.apk.sha256`.
- Identity unchanged: `com.aura.ai.debug`, versionCode 1 / versionName 1.0.0, label `Aura AI`, signer `59df53c4…` (matches the installed-app signer the compare script asserts).
- **Provenance checked, not assumed:** `AppBuilderRepository.kt` (04:57) and `LmStudioRepository.kt` (04:33) are older than their compiled classes (05:02 and 04:48), and the classes include `AppBuilderRepositoryKt$lmStudioBackendStatus$1.class` — the probe lambda from the cleanup. In the packaged dex, the removed branch's string `has not been checked yet` appears **0** times across all 20 `classes*.dex`, so the APK carries the cleaned mapping rather than the pre-review helper.
- **Not installed.** Nothing was pushed to the device; no hash approved. Install needs this exact hash: `python tools/install-approved-aura.py <serial> android/app/build/outputs/apk/debug/app-debug.apk 60d5d626c960e324162fc162edb81677db943619157e79e83ec4afa86efdfa35`.
- Git: local HEAD is now `1da2f14` on the working branch (earlier handover recorded `471ef9d4`; the tree has many uncommitted modifications). No remote was verified, so nothing was committed.

## --compare-only reviewed; optional-hash bug fixed — 2026-12-06

- **Bug fixed:** the backup directory name used `approved_hash[:8]`, so the new hash-free compare path crashed with `TypeError` after pulling the APK. Now `(approved_hash or candidate_hash)[:8]`, so a compare run's folder is named after the candidate hash it just printed.
- **Simplified:** one flag strip and one arity check (`2|3` args in compare mode, exactly `3` for install) instead of two `if COMPARE_ONLY` parse blocks; `approved_hash = args[2] if len(args) == 3 else None`; a single `ADB` constant replaces three repeated `SDK / 'platform-tools/adb.exe'` builds; the report's `device` is the serial already in hand rather than an extra `getprop ro.serialno` round trip; `run-as id` moved into the install-only section because compare mode never tars app data.
- **Read-only confirmation (command level):** a harness in the system temp folder ran the real script with `subprocess.run` stubbed and a canned phone, so the emitted command sequence could be inspected. Compare mode issued exactly eight commands — `apksigner verify` and `aapt dump badging` on the candidate, `adb shell getprop ro.product.model`, `adb shell pm path`, `adb pull <installed base.apk> <local copy>`, `apksigner`/`aapt` on that copy, `adb shell dumpsys package` — and the mutation filter (`install`, `uninstall`, `force-stop`, `exec-out`, `run-as`, `tar`, `rm`, `mkdir`, `push`) matched **none**. The candidate APK was byte-count unchanged. What this proves is the script's command list; the phone was stubbed, so nothing was exercised on a device.
- **Also checked:** usage line for 2 or 4 args without the flag and for a lone serial with it; hash-free compare stops at the device assert with no phone; a wrong hash in compare mode still fails `Exact approved APK hash does not match`. The stub's backup folder was deleted; the three pre-existing `device-backups` folders are untouched.
- Still not cut, and why: `identity()` runs on both APKs and asserts each against the `SIGNER` constant rather than comparing the two digest strings — equivalent, and it also catches a candidate signed by any other key. `dumpsys package` in compare mode reads `firstInstallTime` purely to report the identity that the later install must preserve.
- Unchanged: nothing was installed, no phone was touched, no APK hash was approved. Git remains `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941` with no remote; nothing committed.

## Pre-install certificate check is scripted and gated — 2026-11-19

- `tools/install-approved-aura.py` already verified the signer of **both** APKs (`identity()` on the candidate and on the pulled `installed-before.apk`), tarred app-private data with a SQLite `quick_check`, installed with `adb install -r`, then re-checked the installed hash, every backed-up file hash and `firstInstallTime`. It gained a **`--compare-only`** mode that stops right after cert/package/label/device checks and the copy of the installed APK, printing a JSON report and exiting 0 without force-stopping or touching data.
- Run order once the phone appears in `adb devices` (serial from that output, e.g. `192.168.8.17:44337` or a USB serial):
  1. `export MSYS_NO_PATHCONV=1`
  2. `python tools/install-approved-aura.py --compare-only <serial> android/app/build/outputs/apk/debug/app-debug.apk` — **no hash needed**, so the certificate can be checked before any hash is approved. The report carries `candidateSha256`, which is the hash to approve.
  3. If that prints `"mode": "compare-only"` with `signerSha256 59df53c4…`, run `python tools/install-approved-aura.py <serial> android/app/build/outputs/apk/debug/app-debug.apk <approved-sha256>` after the owner approves the hash. Install mode still requires it, and refuses a missing argument with a usage line; a hash supplied in compare mode is still enforced.
- Rollback, in order of preference: (a) `adb -t <serial> install -r .gradle-aura-cache/device-backups/<dir>/installed-before.apk` — the script saved the APK it would replace, and matching signers make a downgrade install possible; (b) if the signer differs and Android refuses: `adb -t <serial> uninstall com.aura.ai.debug`, `adb -t <serial> install <backup>/installed-before.apk`, then `adb -t <serial> shell "run-as com.aura.ai.debug tar -xf -" < <backup>/private-data.tar`.
- The 2026-11-19 tar (`android/app/build/backup/aura-data-preinstall-2026-11-19.tar`, 10.4 MB) is the older fallback; the app's settings changed during acceptance testing since then, so the fresh `private-data.tar` from the run itself is the rollback that matches the phone.
- Smoke test without a device (all three paths, nothing installed): `python -m py_compile` passes; `--compare-only … <apk>` with no hash got through the candidate `identity()` (cert `59df53c4…`, `com.aura.ai.debug`, label `Aura AI`) and stopped at the adb device check; `--compare-only … <apk> deadbeef` fails `Exact approved APK hash does not match`; install mode without a hash prints the usage line.
- Note: the `SIGNER` constant is `59df53c4…`, the same digest this machine's debug keystore produces, so the earlier `1889aa1e` note was a different digest form rather than a second key. The script asserts equality regardless.
- Git remains `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941` with no remote; nothing committed.

## Build-tab connection change reviewed and simplified — 2026-11-19

- Structural cut: `lmStudioBackendStatus(...)` took a nullable `result`, which created a "connection has not been checked yet" state that no production path could produce and that the caller had to work around by duplicating the blank-model gate. It now takes a `suspend () -> OllamaResult<List<LmStudioModel>>` probe: a saved model means exactly one probe, no model means `UNKNOWN` with no network call. One helper branch and one test state disappeared; `AppBuilderRepository`'s LM Studio arm is now a single call instead of a local variable plus a nullable `let`.
- Tests: `AppBuilderLmStudioStatusTest` went 6 → 4 — dropped the test that only asserted the data-class default (`hostedBuilderStatusesDefaultToUnknownUntilAProviderAnswers`), dropped the now-impossible "saved model, no probe" case, and folded the blank-model case into `noSavedModelStaysUnknownAndIsNotProbed`, which also proves the probe is never invoked.
- Deliberately kept: the `ready` flag beside `connection` (it is not redundant — `CONNECTED` without `ready` is the "server answered, model not listed" state and `ready` gates `generate()`); the separate Ollama arm (different model type and wording; sharing it would be an abstraction over two call sites); `availableModels` from the LM Studio probe.
- Judgement call worth knowing: populating `availableModels` makes the Build tab show its model dropdown for LM Studio, which it never did before (there was no probe). It is useful — it gives a way out of the "does not list" dead end — but it is a UI change beyond the honesty fix, and cutting it would restore the previous card exactly.
- Focused run: **BUILD SUCCESSFUL in 10m 47s**, **6 suites, 35 tests, 0 failures, 0 errors, 1 skipped** (`LmStudioLiveServerTest`). Log: `android/app/build/logs/builder-status-review-tests.log`.
- Changed files: `android/app/src/main/java/com/aura/ai/builder/AppBuilderRepository.kt`, `android/app/src/test/java/com/aura/ai/builder/AppBuilderLmStudioStatusTest.kt`, plus these docs. `AppBuilderScreen.kt` unchanged. Git remains `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941` with no remote; nothing committed.

## Build-tab LM Studio probe is now single-attempt — 2026-11-19

- Problem: the status card called `lmStudio.listModels(timeoutSeconds = 3)`, and `listModels` retried once (`MAX_ATTEMPTS = 2`, 350 ms delay), so an unreachable server cost ~6.4 s before the card said anything.
- Fix: `LmStudioRepository.listModels` takes `maxAttempts: Int = MAX_ATTEMPTS` (coerced to 1..2) and loops on that count; `AppBuilderRepository` passes `maxAttempts = 1` for the status probe only. Chat keeps its one retry, and the Settings "Test & use / find models" path keeps the default two attempts, because those are user-initiated and a transient failure is worth retrying.
- Result: an unreachable LM Studio now costs **one** 3 s attempt (~3 s worst case, plus DNS-free LAN connect) before the card reports `unreachable`. Verified by counting requests against a local fake server, not by stopwatch on the phone.
- Tests added in `LmStudioRepositoryHttpTest`: `aStatusProbeCanAskForASingleAttemptAndGetsOne` (503 server + `maxAttempts = 1` → exactly 1 captured request, typed `OllamaError.Http(503)`, no success recorded) and `theDefaultListStillRetriesOnce` (default → 2 requests).
- Focused run: `:app:testDebugUnitTest --tests "com.aura.ai.builder.*" --tests "com.aura.ai.data.remote.lmstudio.*"` → **BUILD SUCCESSFUL in 16m 19s**, **6 suites, 37 tests, 0 failures, 0 errors, 1 skipped** (the opt-in `LmStudioLiveServerTest`). Log: `android/app/build/logs/lmstudio-probe-attempts-tests.log`.
- Environment note: the first attempt of that run failed in `--offline` mode with `No cached version of org.robolectric:robolectric:4.18.1` / `androidx.test.ext:junit:1.2.1` / `androidx.compose.ui:ui-test-junit4:1.7.6` — a dependency-cache gap, not a code failure. Re-running the same command **without** `--offline` resolved them into `.gradle-aura-cache`; later offline runs should work again.
- **The APK at `app-debug.apk` (SHA-256 `0d5aafa9…`) predates this change**, so its hash is no longer the current source. A new build and a fresh hash are required before installing; nothing was installed.
- Changed files: `android/app/src/main/java/com/aura/ai/data/remote/lmstudio/LmStudioRepository.kt`, `android/app/src/main/java/com/aura/ai/builder/AppBuilderRepository.kt`, `android/app/src/test/java/com/aura/ai/data/remote/lmstudio/LmStudioRepositoryHttpTest.kt`, plus these docs. Git remains `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941` with no remote; nothing committed.

## Debug APK built from current source for approval (not installed) — 2026-11-19

- Command: `GRADLE_USER_HOME=.gradle-aura-cache ./gradlew.bat :app:assembleDebug --no-build-cache --no-daemon --offline --max-workers=1` → **BUILD SUCCESSFUL in 33m 17s**, `EXIT=0`. Log: `android/app/build/logs/assemble-debug.log`.
- Artifact: `android/app/build/outputs/apk/debug/app-debug.apk`, 106,560,782 bytes, built 2026-12-06 03:32:07, `versionCode 1`, `versionName 1.0.0`.
- **SHA-256: `0d5aafa9ff5cb49dcacb9363b66d782d6a6245e086a1e628bddf58ca02410233`** (also written to `app-debug.apk.sha256` beside it). Approved for installation only once the owner confirms this exact hash; **not installed, not pushed to the phone**.
- Contents check: the dex carries the new Build-tab strings (`status unknown`, `needs a saved model`, `is not available`) plus `Local LM Studio`, i.e. the Build tab state machine is in this build. Realistic note: string presence proves the code shipped, not that the flow behaves on hardware.
- Signing: `CN=Android Debug`, certificate SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`. The earlier installed-build record noted signer `1889aa1e`, which is **not** this digest; before any install, compare certificates (`apksigner verify --print-certs` on both) to avoid `INSTALL_FAILED_UPDATE_INCOMPATIBLE`, and keep the 2026-11-19 data backup (`android/app/build/backup/aura-data-preinstall-2026-11-19.tar`) as the rollback.
- Git remains `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941` with no remote; nothing committed.

## LM Studio on-device acceptance attempt — prerequisites still missing, nothing driven — 2026-11-19

- Expected setup stated before touching anything: LM Studio must serve on a LAN interface, either **port 1234** (matches Aura's saved `http://192.168.8.18:1234/v1`, no edit needed) or **port 1235** (then the address must be changed in Settings), plus one **inbound Windows Firewall allow rule for that TCP port on the Private profile only** (Public off, no router port-forward).
- Checked from the PC: `netstat` still shows a single listener `TCP 127.0.0.1:1235 LISTENING pid 2980`; `127.0.0.1:1235/v1/models` = 200, `127.0.0.1:1234` = no listener, and **`192.168.8.18:1235/v1/models` fails from the PC itself**, so LAN serving is still off (bind, not firewall).
- Firewall: no inbound rule exists for TCP 1234 or 1235 (and none naming LM Studio/Bionic); Domain ON, **Private ON**, Public OFF. So even after the bind changes, inbound would be dropped until a Private-profile allow rule is added.
- Handset could not be checked: `adb devices` is empty, `adb connect 192.168.8.17:44343` times out (10060) and `adb mdns services` lists nothing — wireless debugging is not reachable on the last known address. **The UI was not driven at all**: no Test / find models, no Save & use, no last-successful line, no two-turn chat.
- Nothing was changed on the PC, the firewall, the router or the phone. No APK was built or installed; the installed build still predates the recent source changes.
- To resume: (1) enable LM Studio's local-network serving (and pick 1234 or 1235), (2) add the Private inbound allow rule for that port, (3) re-enable wireless debugging so the phone appears in `adb devices`, then re-run this checklist — the reachability gate is a phone-side `curl http://192.168.8.18:<port>/v1/models` returning JSON before any UI tap.
- Git remains `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941` with no remote; nothing committed.

## Build tab no longer claims an LM Studio connection it has not verified — 2026-11-19

- Cause: `AppBuilderRepository.backendStatus()` built the LM Studio card purely from saved settings (`ready = lmStudioModel != null`, detail "Self-development requests go to the private LM Studio server"), never issuing a request; `AppBuilderScreen` renders `backend.ready` as "${provider} connected · local inference". With the server loopback-only the phone still showed `Local LM Studio connected`.
- Fix: the card now carries `AppBuilderConnection` (`UNKNOWN`, `CONNECTED`, `UNREACHABLE`). `AppBuilderRepository` injects `LmStudioRepository` and probes `GET /models` (3 s timeout) for the LM Studio route; the mapping is the pure `lmStudioBackendStatus(...)` helper: parsed 2xx → `CONNECTED` with `ready` following the real model list, failure → `UNREACHABLE` with the LM Studio-named error text, no probe/saved model → `UNKNOWN`. The Ollama route was already probing; it now reports `CONNECTED`/`UNREACHABLE` too. Hosted and automatic routes make no call, so they stay `UNKNOWN` rather than being described as connected.
- UI: `AppBuilderScreen` maps the states to "<provider> connected · local inference" (only `CONNECTED` + `ready`), "<provider> reachable · <model> is not available", "<provider> unreachable", "<provider> status unknown"; primary colour only for a verified connected+ready state, neutral for unknown, error otherwise.
- Tests: new `AppBuilderLmStudioStatusTest` (6) covers unreachable → `UNREACHABLE` with LM Studio + endpoint in the detail and no "Connected to", successful list with the model → `CONNECTED`/`ready`, reachable without the model → `CONNECTED`/not ready, blank model → `UNKNOWN` with no probe, saved model without a probe → `UNKNOWN`, and hosted statuses defaulting to `UNKNOWN`.
- Focused run: `:app:testDebugUnitTest --tests "com.aura.ai.builder.*"` → **BUILD SUCCESSFUL, 2 suites, 18 tests, 0 failures, 0 errors, 0 skipped** (new status test 6, provider policy 12). Log: `android/app/build/logs/builder-status-tests.log`. Note: the runner restarted mid-run; the log shows the task finished with `EXIT=0` and the XML results were counted afterwards, so the result is real.
- Not verified on the Honor: the installed APK predates this change. Cost/wording note: on an unreachable server the Build tab now waits up to ~6–7 s (two 3 s attempts) before showing `unreachable`, which is the price of not lying.
- Changed files: `android/app/src/main/java/com/aura/ai/builder/AppBuilderRepository.kt`, `android/app/src/main/java/com/aura/ai/ui/builder/AppBuilderScreen.kt`, `android/app/src/test/java/com/aura/ai/builder/AppBuilderLmStudioStatusTest.kt` (new), plus these docs. Git remains `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941` with no remote; nothing committed.

## Dashboard Provider/Model rows now use the router's own route resolution — 2026-11-19

- Problem: on the phone, automatic mode showed `Provider: Automatic routing` with `Model: qwen/qwen3.5-2b` (LM Studio) while the request tried the cloud provider first and local Ollama answered. The dashboard was recomputing its own selection from flags cached in `ConnectionUiState` (`conn.cloudKeyConfigured`, `conn.ollamaCloudKeyConfigured`), which is a second input path next to the one `ProviderChatRouter` uses (`settings.hasCloudApiKey()` / `hasOllamaCloudApiKey()` read at request time). Any disagreement between the cached flag and the repository makes the rows advertise a provider the request would not try.
- Fix: `ActiveProviderPolicy` gained `select(settings: SettingsRepository, config: T1000Settings)`, which reads the key state from the repository itself and delegates to `ProviderFallbackPolicy.select(...)` — the identical call, order and `automaticProviderFallback` handling the router uses. `SettingsViewModel` now resolves the route on every settings emission and publishes `activeProvider`/`activeModel`; `SettingsScreen` renders Provider, Model, Server and Connection from those values instead of re-deriving them. The dashboard facade still owns no routing rules of its own.
- Behavior now: in automatic mode with a saved cloud model + key the rows name the cloud provider, its model and its base URL (the route the router tries first, matching the on-device sequence `cloud → Ollama Cloud → LM Studio → Ollama`); LM Studio is named only when no online route is configured. The separate `Last successful reply` row continues to name the provider and model that actually answered (`ollama · qwen3:4b-q4_K_M` on device).
- Tests added to `ActiveProviderPolicyTest` (6 → 8): `automaticModeReportsTheCloudRouteThatTheRouterWouldTryFirst` (cloud model + key + LM Studio model → cloud) and `automaticModeReportsLmStudioOnlyWhenNoOnlineRouteIsConfigured`. Both drive the new repository-backed overload with a mocked `SettingsRepository`.
- Focused run: `:app:testDebugUnitTest` with `ActiveProviderPolicyTest`, `SettingsCoreIntegrationTest`, `SettingsDraftPersistenceTest`, `ChatViewModelTest` → **BUILD SUCCESSFUL in 4m 20s, 4 suites, 40 tests, 0 failures, 0 errors, 0 skipped** (policy 8, settings 7, settings draft 1, chat 24). Log: `android/app/build/logs/dashboard-route-tests.log`.
- Not verified on the Honor: the installed APK predates this change, so its dashboard still shows the old rows until a new build is approved and installed. No APK was built here.
- Changed files: `android/app/src/main/java/com/aura/ai/data/settings/ActiveProviderPolicy.kt`, `android/app/src/main/java/com/aura/ai/ui/settings/SettingsViewModel.kt`, `android/app/src/main/java/com/aura/ai/ui/settings/SettingsScreen.kt`, `android/app/src/test/java/com/aura/ai/data/settings/ActiveProviderPolicyTest.kt`, plus these docs. Git remains `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941` with no remote; nothing committed.

## Chat header layout fixed so the title and provider line always show — 2026-11-19

- Cause: `ChatScreen`'s `TopAppBar` title was a bare `Row` → `Column` with no width of its own, while the `actions` slot held a search icon plus a `TextButton` reading "Turn on hands-free". The actions were measured first and took nearly the whole 411 dp width, leaving the title column a few pixels: the title wrapped character-by-character to `A` / `ur` and the second `Text` (provider/model status) was pushed out of the app bar and never laid out.
- Fix in `android/app/src/main/java/com/aura/ai/ui/chat/ChatScreen.kt`, app bar only: (1) the title `Row` now uses `fillMaxWidth()` and the title `Column` uses `Modifier.weight(1f)`, so it owns the remaining width; (2) the title `Text` is `maxLines = 1, softWrap = false, overflow = Ellipsis` (no more character wrapping); (3) the status `Text` is `maxLines = 1, softWrap = false, overflow = Ellipsis`, so it is always laid out and truncates instead of disappearing; (4) the hands-free `TextButton` is capped at `widthIn(max = 150.dp)` with a single-line, ellipsized label, so it can no longer starve the title. Vertical fit: titleLarge (28 sp) + labelMedium (16 sp) is 44 dp inside the 64 dp app bar.
- Expected result on a 411 dp wide screen: title shows fully (`Aura AI`), status shows the provider/model line (ellipsized if long), and the toggle label truncates to `Turn on hands-…` only when space is short. No color, text-content, click-handler, accessibility-label or insets behavior changed; `TopAppBar` (and therefore status-bar insets) is retained.
- Verified without a device: `:app:compileDebugKotlin` → **BUILD SUCCESSFUL in 4m 7s**; focused `:app:testDebugUnitTest` with `ChatViewModelTest` + `SettingsCoreIntegrationTest` → **BUILD SUCCESSFUL in 4m 14s, 2 suites, 31 tests, 0 failures, 0 errors, 0 skipped** (chat 24, settings 7). Logs: `android/app/build/logs/chat-header-{compile,tests}.log`.
- **Not verified:** the rendered header. The project has no Robolectric and no local Compose preview harness (`androidx.compose.ui:ui-test-junit4` is `androidTestImplementation`, so it needs a device/emulator). The installed phone build also predates this change. Next step: build a new APK, get owner approval for its hash, install, and read the header with `uiautomator dump` — the `Aura AI` node should now be wide and a provider/model node should exist under it.
- Changed files: `android/app/src/main/java/com/aura/ai/ui/chat/ChatScreen.kt` plus these docs. No APK built or installed. Git remains `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941` with no remote; nothing committed.

## LM Studio failures now name LM Studio and their endpoint — 2026-11-19

- Cause: `LmStudioRepository` reuses the typed `OllamaError` model, whose messages were hard-coded to Ollama, so an unreachable LM Studio said "Can't reach Ollama at http://192.168.8.18:1234/v1 … Ollama port" and a bad reply said "Unexpected response from Ollama: unexpected LM Studio response".
- Fix: `OllamaError` variants now take a `service` name (default `"Ollama"`) plus an optional `endpoint`, and build their message for that service. Every default keeps the previous Ollama wording byte-for-byte, so Ollama/cloud behavior and their tests are unchanged.
- `LmStudioRepository` passes `LM_STUDIO = "LM Studio"` and the resolved `/v1` endpoint on every failure path: invalid address, unreachable, connection timeout, HTTP status, model not found, request timeout, interrupted request, and unreadable response. New wording, for example: `Can't reach LM Studio at http://192.168.8.18:1234/v1 …`, `LM Studio did not answer its connection check at http://192.168.8.18:1234/v1 within 10s …`, `Unexpected response from LM Studio: …`, `LM Studio request failed: …`, `LM Studio at http://… returned HTTP 500: …`, `The LM Studio request at http://… timed out after 30s …`.
- Settings paths needed no change: `SettingsViewModel` renders `result.error.message` for the check and for `Saved, but the connection test failed: …`, and the chat/router already prefix the route (`local LM Studio failed: …`).
- Tests added in `LmStudioRepositoryHttpTest`: a closed port must start with `Can't reach LM Studio at http://127.0.0.1:<port>/v1` and must not contain "Ollama"; a failed reply must start with `LM Studio request failed:`; an empty stream must name LM Studio and not Ollama.
- Focused run after the change: `:app:testDebugUnitTest` with `ChatViewModelTest`, `SettingsCoreIntegrationTest`, `SettingsDraftPersistenceTest`, `LmStudioRepositoryHttpTest`, `ProviderChatRouterLmStudioTest`, `OllamaErrorMessageTest` → **BUILD SUCCESSFUL in 1m 41s, 6 suites, 45 tests, 0 failures, 0 errors, 0 skipped** (chat 24, settings 7, settings draft 1, LM Studio repository 6, LM Studio router 4, Ollama messages 3). Log: `android/app/build/logs/lmstudio-message-tests.log`. Compilation check before it: `:app:compileDebugUnitTestKotlin` BUILD SUCCESSFUL.
- Not re-verified on the Honor: the installed APK (`125e6bb4…935d89ab`) predates this change, so the phone still shows the old wording until a new APK is built and installed with owner approval. No APK was built or installed here.
- Changed files: `android/app/src/main/java/com/aura/ai/data/remote/ollama/OllamaResult.kt`, `android/app/src/main/java/com/aura/ai/data/remote/lmstudio/LmStudioRepository.kt`, `android/app/src/test/java/com/aura/ai/data/remote/lmstudio/LmStudioRepositoryHttpTest.kt`, plus these docs. Git remains `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941` with no remote; nothing committed.

## Opt-in live Ollama test added and run — 2026-11-19

- No JVM live/opt-in check existed for Ollama: the only real-server Ollama test was the instrumented `androidTest` `OllamaLanConnectivityInstrumentedTest`, which needs a phone. Added `android/app/src/test/java/com/aura/ai/data/remote/ollama/OllamaLiveServerTest.kt` as the exact local counterpart of `LmStudioLiveServerTest`: gated on `AURA_OLLAMA_LIVE` (skipped by `assumeTrue` otherwise), optional `AURA_OLLAMA_MODEL` (defaults to `qwen3:1.7b` when installed, else the first listed model), and it drives Aura's own `OllamaRepository` built from `NetworkModule.provideOllamaApi` — `testConnection()` (`/api/version`), `listModels()` (`/api/tags`) and two chained streamed `chatOneShot` turns that require a `ChatChunk.Done` and carry the first reply into the follow-up.
- Ollama was live first: `http://127.0.0.1:11434/api/tags` and `http://192.168.8.18:11434/api/tags` both **HTTP 200**, listing `qwen3:1.7b` and `qwen3:4b-q4_K_M`. Ran with `AURA_OLLAMA_LIVE=http://127.0.0.1:11434`: **BUILD SUCCESSFUL**, **1 test, 0 failures, 0 errors, 0 skipped**, XML `time=40.666`. This is real end-to-end evidence for discovery plus two-turn continuity through Aura's transport; no phone and no speech were involved.
- First attempt failed with `Ollama did not answer /api/version: Failure(error=ConnectionTimeout(seconds=8))` in 8.4 s. Cause: `runTest`'s virtual clock advanced the repository's `withTimeoutOrNull(8_000)` instantly while the real HTTP call was still on the wire, so a healthy server looked timed out. Fix (test only): run the live body inside `withContext(Dispatchers.IO)` so Aura's own timeouts are measured against real time; kept `runTest(timeout = 5.minutes)` so a genuinely slow model load still surfaces as Aura's typed error.
- Full suite rerun after the new file so published totals stay accurate: **BUILD SUCCESSFUL in 1m 58s**, **190 suites, 868 tests, 0 failures, 0 errors, 2 skipped**. Both skips are the two opt-in live tests (`LmStudioLiveServerTest`, `OllamaLiveServerTest`) whose `AURA_*_LIVE` variables were unset. Counted from `android/app/build/test-results/testDebugUnitTest/TEST-*.xml` after deleting the results directory. Logs: `android/app/build/logs/live-ollama-test{,2}.log`, `full-unit-suite3.log`.
- No production code changed, so the APK is unchanged at `125e6bb4…935d89ab` and still not installed. Git remains `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941` with no remote; nothing committed.

## Full suite re-run after the live-test edit — 2026-11-19

- `LmStudioLiveServerTest.kt` changed after the previous full-suite run (the `runTest(timeout = 5.minutes)` harness fix), so the whole `:app:testDebugUnitTest` task was rerun to keep the published totals accurate: **BUILD SUCCESSFUL in 1m 51s**, **189 suites, 867 tests, 0 failures, 0 errors, 1 skipped**.
- The totals are unchanged from the pre-edit run, as expected: the edit is test-only and does not add or remove a test. The single skip is again `LmStudioLiveServerTest` via its own `assumeTrue` because `AURA_LMSTUDIO_LIVE` was not set; that same test passes (1 test, 0 failures, 0 skipped, 91.3 s) when the variable points at `http://127.0.0.1:1235/v1`, as recorded in the entry below.
- Counted from `android/app/build/test-results/testDebugUnitTest/TEST-*.xml` after deleting the previous results directory, so nothing is stale. Log: `android/app/build/logs/full-unit-suite-2.log`.
- No source changed in this task. APK unchanged at `125e6bb4…935d89ab` (not installed). Git remains `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941` with no remote; nothing committed.

## ADB wireless debugging is live again — 2026-11-19

- The Honor reconnected over wireless debugging without any pairing step: `adb devices -l` now shows `adb-AYAV6R3707021141-9Vd6ZA._adb-tls-connect._tcp device product:CRT-NX1 model:CRT_NX1 device:HNCRT-M2 transport_id:2`, and `adb mdns services` lists it at **`192.168.8.17:44343`**. adb 1.0.41 (37.0.1). The earlier "no device" readings in this file were taken while it was disconnected.
- Device: HONOR **CRT-NX1**, Android **15** (SDK 35), Wi-Fi address `192.168.8.17` on the same `192.168.8.0/24` as the PC (`192.168.8.18`). Only `com.aura.ai.debug` is installed (`versionName 1.0.0`, `versionCode 1`, last updated **2026-11-15 20:19:11**, signer `1889aa1e`); `com.aura.ai` is not installed. That installed build is older than the current APK (`125e6bb4…935d89ab`), so it does not contain the LM Studio/dashboard work and was **not** replaced — installing still needs owner approval of that exact hash.
- Phone→PC reachability probed read-only from the device: ICMP ping to `192.168.8.18` gets 100% loss (Windows blocks ICMP by default, not a blocker), **`192.168.8.18:11434` (Ollama) is OPEN**, and **`192.168.8.18:1235` (LM Studio) is CLOSED** — exactly what the loopback-only bind predicts. So the LAN route works and the only missing piece for LM Studio is LAN serving + a Private-profile firewall rule for the port.
- Nothing was installed, launched or changed on the device; no screenshots or UI review. APK unchanged at `125e6bb4…935d89ab`. Git remains `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941` with no remote; nothing committed.

## Live LM Studio path re-verified after the routing refactor — 2026-11-19

- Ran `LmStudioLiveServerTest` with `AURA_LMSTUDIO_LIVE=http://127.0.0.1:1235/v1` (LM Studio was confirmed live first: `/v1/models` HTTP 200, `qwen/qwen3.5-2b` listed). Final result: **BUILD SUCCESSFUL**, **1 test, 0 failures, 0 errors, 0 skipped**, XML `time=91.264`. So the shared `configuredModels`/`select` extraction did not break the real LM Studio path — this test exercises `LmStudioRepository` directly (discovery + two chained streamed turns), which is the transport the router calls.
- The first two attempts **failed** with `UncompletedCoroutinesError: After waiting for 1m, the test body did not run to completion` at ~60.7s, both times reproducibly. Diagnosis: `runTest`'s default 60s harness timeout is shorter than the `timeoutSeconds = 120` the test passes to `LmStudioRepository.chat`, so a slow-but-real answer was reported as a hang. Direct curl against the same server showed the first turn completing in ~11s with `[DONE]`, while an identical second-turn request sometimes returned **0 bytes for 60s** before first token — intermittent LM Studio latency on this 2B model, not an Aura bug.
- Fix (test only): `runTest(timeout = 5.minutes)` plus a comment explaining why the harness timeout must exceed the per-request timeout, so a slow reply surfaces as Aura's own typed `ChatChunk.Error`/assertion instead of an opaque harness timeout. No production code changed.
- Files changed: `android/app/src/test/java/com/aura/ai/data/remote/lmstudio/LmStudioLiveServerTest.kt`, plus these docs. Logs: `android/app/build/logs/live-lmstudio-test{,2,3}.log`.
- APK not rebuilt, still `125e6bb4…935d89ab` and not installed; no ADB device, so nothing was viewed on hardware. Git remains `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941` with no remote; nothing committed.

## On-device acceptance re-check — no device, LAN serving still off — 2026-11-19

- Re-checked reachability before any device work: `adb devices -l` after `adb kill-server`/`start-server` on the SDK path `%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe` listed **no devices**. So nothing was installed, launched or viewed; the dashboard, chat header and LM Studio flows remain unverified on hardware.
- PC-side state checked instead: LM Studio still listens on **`127.0.0.1:1235` only** (`netstat` shows loopback bind), `GET http://127.0.0.1:1235/v1/models` = **HTTP 200**, and `netsh advfirewall` has **no inbound rule** naming LM Studio or port 1235. Private-profile firewall is ON, Public is OFF.
- PC LAN address is **`192.168.8.18`** (Wi-Fi 3). The app default is `http://192.168.8.18:1234/v1` but the running server is on **1235**, so the owner must either change LM Studio's port back to 1234 or save `http://192.168.8.18:1235/v1` in Settings.
- APK re-hashed: `android/app/build/outputs/apk/debug/app-debug.apk` = `125e6bb421fd04a5e687ec1594f0020d8c64dcd6a9f13776eb013473935d89ab`, still the unapproved-since build; not installed.
- Wrote the concrete owner checklist and the acceptance steps into `NEXT_STEPS.md`. No source changes this session. Git remains `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941` with no remote; nothing committed.

## Full unit suite green after the shared provider map — 2026-11-19

- Ran the whole `:app:testDebugUnitTest` suite rather than the seven focused suites, to check the shared-map extraction and the review pass did not regress anything outside routing/chat/builder.
- Result: **BUILD SUCCESSFUL in 4m 7s**, **189 suites, 867 tests, 0 failures, 0 errors, 1 skipped**. No source changes were needed.
- The single skipped test is `LmStudioLiveServerTest.discoveryAndTwoTurnConversationThroughAurasOwnClient`, skipped by its own `assumeTrue` because `AURA_LMSTUDIO_LIVE` was not set. That is its intended offline behavior, not a regression; it passed earlier today when the variable pointed at the live server on port 1235.
- APK not rebuilt, still `125e6bb4…935d89ab` and not installed; no device attached, so nothing was viewed. Git remains `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941` with no remote; nothing committed.

## Review pass on the shared provider map — 2026-11-19

- Re-read the extraction and found one copy still left: `ChatViewModel` built a `routeLabels` map that repeated the blank-model and API-key checks itself. A future change to which providers need a key would have made the chat header say "not ready" while the router had a route. Labels are now derived from `ProviderFallbackPolicy.configuredModels(...)` through a small `providerLabel(provider, model)` helper, with `isNotBlank` as the only extra check the map still needs (it keeps raw strings).
- Two identical `automaticProviderFallback && (ollamaCloudModel... || cloudModel...)` expressions (one for `cloudFallbackConfigured`, one for the Ollama-status collector's `hasCloudFallback`) collapsed into one private `hostedFallbackConfigured(settings, configuredModels)`. The main settings collector now reads `hasCloudApiKey()`/`hasOllamaCloudApiKey()` once instead of up to four times.
- `ProviderFallbackPolicy.select` no longer names its local map `configuredModels`, which shadowed the function of the same name.
- Deliberately kept: `configuredModels`'s optional `ollamaModel` (the app builder's one legitimate substitution), `ordered()` (chat and builder enumerate candidate routes rather than one attempt), and `ActiveProviderPolicy` as the dashboard façade — it now holds only a delegate and `serverAddress()`, with no routing rules duplicated.
- Files changed: `android/app/src/main/java/com/aura/ai/ui/chat/ChatViewModel.kt`, `android/app/src/main/java/com/aura/ai/agent/ProviderFallbackPolicy.kt`, plus these docs. `ProviderChatRouter`, `AppBuilderRepository`, `ActiveProviderPolicy` and `SettingsScreen` needed no change.
- Verification: `:app:testDebugUnitTest` for `ChatViewModelTest` and the six routing/policy suites → **BUILD SUCCESSFUL**, **71 tests, 0 failures, 0 errors, 0 skipped** (chat 24, fallback policy 4, LM Studio fallback 4, router 17, LM Studio router 4, dashboard policy 6, app-builder policy 12). Relevant assertions cover the automatic/explicit/fallback-off selections and the chat header labels.
- APK not rebuilt, still `125e6bb4…935d89ab` and not installed; no device attached, so nothing was viewed. Git remains `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941` with no remote; nothing committed.

## Configured-model map shared by every caller — 2026-11-19

- `ProviderFallbackPolicy.configuredModels(settings, cloudKeyConfigured, ollamaCloudKeyConfigured, ollamaModel = settings.selectedModel)` is now the only place that decides which providers are configured: Ollama and LM Studio always, Ollama Cloud and cloud only when their API key is saved. It is the single source for `ProviderFallbackPolicy.select` (router and dashboard), `ChatViewModel`'s available-provider list and `AppBuilderProviderPolicy`.
- `ChatViewModel` no longer builds the map inline; it passes `settings.hasCloudApiKey()` / `hasOllamaCloudApiKey()`. Its `routeLabels` formatting is unchanged, including keeping the stored model text untrimmed as before.
- `AppBuilderProviderPolicy.automaticProvider` previously substituted `AppBuilderModelPolicy.selectedModel(config)` for Ollama's model. That difference is preserved through the new `ollamaModel` parameter, so app-builder routing is byte-for-byte the same while no longer copying the map.
- Files changed: `android/app/src/main/java/com/aura/ai/agent/ProviderFallbackPolicy.kt`, `android/app/src/main/java/com/aura/ai/ui/chat/ChatViewModel.kt`, `android/app/src/main/java/com/aura/ai/builder/AppBuilderRepository.kt`, plus these docs. `ProviderChatRouter`, `ActiveProviderPolicy` and `SettingsScreen` needed no further change.
- Verification: `:app:testDebugUnitTest` for the six routing/policy suites → **BUILD SUCCESSFUL**, **47 tests, 0 failures, 0 errors, 0 skipped** (fallback policy 4, LM Studio fallback 4, router 17, LM Studio router 4, dashboard policy 6, app-builder policy 12). `ChatViewModelTest` → **BUILD SUCCESSFUL**, **24 tests, 0 failures, 0 errors, 0 skipped**, covering the provider list/label that now reads the shared map. No KSP failure this time.
- APK not rebuilt, still `125e6bb4…935d89ab` and not installed; no device attached, so the dashboard and chat header were not viewed. Git remains `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941` with no remote; nothing committed.

## Provider selection is now one shared function — 2026-11-19

- Removed the duplicated routing rules that could let the dashboard drift from the real router. `ProviderFallbackPolicy` (package `com.aura.ai.agent`) now owns `select(settings, cloudKeyConfigured, ollamaCloudKeyConfigured): List<ProviderRoute>`, which builds the configured-model map (cloud and Ollama Cloud count only with a saved key), orders it with the existing `ordered()`, and applies the "single attempt" rule when automatic fallback is off.
- `ProviderChatRouter.complete` calls that function and keeps only its own work: the not-empty check, the failure cooldown, per-attempt timeouts, streaming/discard and fallback events. No route, order, default, timeout or error message changed.
- `ActiveProviderPolicy.select` is now a one-line delegate to the shared function, so the Settings dashboard reads the same selection the router uses; `serverAddress()` is unchanged. Both were verified against the same behavior as before.
- Files changed: `android/app/src/main/java/com/aura/ai/agent/ProviderFallbackPolicy.kt`, `android/app/src/main/java/com/aura/ai/data/remote/ProviderChatRouter.kt`, `android/app/src/main/java/com/aura/ai/data/settings/ActiveProviderPolicy.kt`, plus these docs. `ChatViewModel` and `AppBuilderRepository` still called `ordered()` directly at this point; their duplicated map was removed in the entry above.
- Verification: `:app:testDebugUnitTest` for `ProviderFallbackPolicyTest`, `ProviderFallbackPolicyLmStudioTest`, `ProviderChatRouterTest`, `ProviderChatRouterLmStudioTest`, `ActiveProviderPolicyTest`, `AppBuilderProviderPolicyTest` → **BUILD SUCCESSFUL**, JUnit XML **47 tests, 0 failures, 0 errors, 0 skipped** (4 + 4 + 17 + 4 + 6 + 12). The first attempt failed before compiling any changed code: KSP reported `Storage corrupted ...\android\app\build\kspCaches\debug\symbolLookups\lookups.tab_i`; deleting the generated `android/app/build/kspCaches` directory and rerunning fixed it. No source, database or user data was touched by that cleanup.
- APK was not rebuilt and remains `125e6bb4…935d89ab` (not installed); no device is attached, so the dashboard was not viewed. Git is still `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941` with no remote, so nothing was committed.

## AI connection dashboard reports the provider that really answers — 2026-11-19

- Fixed a misleading dashboard: it used to show the LM Studio address and its check result even when automatic routing (or fallback with an unfinished LM Studio model) would send the request to cloud, Ollama Cloud or Ollama. The dashboard now resolves the route that would actually answer.
- New `ActiveProviderPolicy` (`android/app/src/main/java/com/aura/ai/data/settings/ActiveProviderPolicy.kt`) mirrored `ProviderChatRouter`'s selection (later replaced by the shared `ProviderFallbackPolicy.select` recorded above): it builds the configured-model map (cloud and Ollama Cloud only count when their key is saved), orders it with the existing `ProviderFallbackPolicy`, and applies the same "single attempt" rule when automatic fallback is off. `serverAddress()` returns the address belonging to the resolved provider. No routing code, provider order or defaults changed.
- Dashboard fields: Provider (with `Automatic routing → <resolved provider>` when in automatic mode), Model and Server now come from the resolved route; Connection follows the resolved provider's own check (`conn.connected` for Ollama, `conn.lmStudioConnected` for LM Studio, a new `cloudConnected` field set only by a real cloud test reply for the OpenAI-compatible provider); Ollama Cloud and unconfigured cases say plainly that nothing was checked. "Current response source" became "Last successful reply" (the router's recorded provider/model).
- LM Studio's own evidence moved into the "LM Studio (local)" section: a `LM Studio check: connected / not connected / not checked yet` line plus `Last successful LM Studio connection` (persisted `lmStudioLastSuccessAt`). It no longer appears as the app-wide connection status.
- `SettingsViewModel.ConnectionUiState` gained `cloudConnected: Boolean?`, reset when the cloud URL, model or key draft changes and on save, set from `testSavedCloudConnection` only when a real reply came back. This is UI state only; no new persisted setting.
- Files changed: new `ActiveProviderPolicy.kt`, new test `ActiveProviderPolicyTest.kt`, `android/app/src/main/java/com/aura/ai/ui/settings/SettingsScreen.kt`, `android/app/src/main/java/com/aura/ai/ui/settings/SettingsViewModel.kt`, plus these docs.
- Verification: `:app:testDebugUnitTest --tests com.aura.ai.data.settings.ActiveProviderPolicyTest --tests com.aura.ai.data.settings.T1000SettingsLmStudioDefaultsTest --no-build-cache --no-daemon --offline --max-workers=1` → **BUILD SUCCESSFUL**, `ActiveProviderPolicyTest` **6 tests, 0 failures, 0 errors, 0 skipped**, defaults test passed; `:app:compileDebugKotlin` and `:app:compileDebugUnitTestKotlin` succeeded, so the new dashboard code compiles. APK was not rebuilt and remains `125e6bb4…935d89ab` (not installed); no device is attached, so the dashboard was not viewed.
- Limits: the dashboard reports configured routing order, not the transient `ProviderFailureCooldown` skip, so after a provider fails the visible route can be one step behind until the next successful reply updates "Last successful reply". Automatic routing still cannot prove reachability without a request; the connection row therefore says which check produced it.

## LM Studio live API verification and socket-level tests — 2026-11-19

- LM Studio is installed on this PC at `C:\Users\shawn\.lmstudio\bin\lms.exe`. `lms status` reports **Server: ON (port: 1235)** with `qwen/qwen3.5-2b` loaded, and `lms ls` lists 5 models (4 LLM/chat). This explains earlier connection refusals: the server is on **1235**, not the requested default 1234. The required default `http://192.168.8.18:1234/v1` is unchanged in the app; the address field is how the owner points Aura at 1235 or any other port.
- Live discovery: `GET http://127.0.0.1:1235/v1/models` → **HTTP 200** with `data:[{id,object,owned_by}...]` for `qwen/qwen3.5-2b`, `qwen/qwen3.5-9b`, `qwen/qwen3.6-27b`, `wizardlm-7b-uncensored`, `phonon-40m-multilingual`, `text-embedding-nomic-embed-text-v1.5`. This is the exact shape `LmStudioCatalogParser` parses.
- Live generation: `POST http://127.0.0.1:1235/v1/chat/completions` with `stream:true` returned SSE `data:` frames carrying `choices[].delta.content` then `data: [DONE]`, which is exactly what `CloudChatStreamParser` consumes. A non-streaming request returned HTTP 200 in 12.06 s with `choices[0].message.content = "OK! How can I help you?"`. An earlier streaming attempt returned no bytes within 120 s on a cold model; after the model was warm, streaming completed normally.
- **Real end-to-end through Aura's own code**: a new opt-in test, `LmStudioLiveServerTest`, was run with `AURA_LMSTUDIO_LIVE=http://127.0.0.1:1235/v1`. It used `LmStudioRepository` itself to discover models and then sent two chained streamed conversations (system instruction, first question, assistant reply, follow-up carrying that reply). Result: **1 test, 0 failures, 0 errors, 0 skipped**. This is the strongest available evidence for discovery, send/receive, streaming and conversation continuity without an Android device.
- `192.168.8.18:1235` refused even on this PC, so LM Studio is serving loopback only. A phone cannot reach it until the owner enables LM Studio's local-network serving and allows it through the Windows firewall; nothing was exposed publicly, no firewall rule was changed, and Aura already refuses non-private LM Studio addresses.
- New offline tests (`LmStudioRepositoryHttpTest`, plain `ServerSocket`, no new dependency) cover: GET /models discovery, streamed send/receive, the exact request body (model, `stream:true`, system + user + assistant + user messages in order), 500 → one retry then an honest error with no success recorded, 503 then success on the retry (recovery), an empty `[DONE]`-only stream treated as an error, and a closed port reported as unreachable.
- Verification after these additions: `:app:testDebugUnitTest :app:assembleDebug --no-build-cache` → **BUILD SUCCESSFUL**, **188 suites, 861 tests, 0 failures, 0 errors, 1 skipped** (the opt-in live test skips when `AURA_LMSTUDIO_LIVE` is unset; it passed separately with the variable set). APK is unchanged from the build above (`125e6bb4…935d89ab`, 105,789,207 bytes) because only tests and docs changed, and remains **not installed**.
- Still not verified: the Android app on a real device (ADB lists no device), the dashboard/LM Studio settings screens visually, on-device cloud fallback or disconnect/recovery, and all voice paths. Git remains `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941` with no remote, so nothing was committed.

## LM Studio added as an additional local AI provider — 2026-11-19

- Extended the existing provider system; no new agent, queue or duplicated communication layer. `AiProvider` now has `LM_STUDIO` alongside `AUTOMATIC`, `OLLAMA`, `OLLAMA_CLOUD` and `OPENAI_COMPATIBLE`, and `ProviderChatRouter`/`ProviderFallbackPolicy` route it like the other providers. Cloud and Ollama behavior, defaults and ordering are unchanged; LM Studio was inserted after Ollama in explicit-selection fallback and before Ollama in automatic fallback.
- New `LmStudioRepository` (`android/app/src/main/java/com/aura/ai/data/remote/lmstudio/LmStudioRepository.kt`) speaks LM Studio's OpenAI-compatible API: `GET {base}/models` for discovery and `POST {base}/chat/completions` with SSE streaming. It reuses the existing `ChatChunk`/`OllamaError` types and `CloudChatStreamParser`, so streaming, partial-output discard and fallback behave exactly as for Ollama and cloud. Timeouts use the saved request timeout plus the existing local attempt caps (180 s text, 30/60 s voice); one retry is attempted for a connection failure or 5xx that produced no visible text, then the shared `ProviderFailureCooldown` briefly skips the route. Errors are typed and actionable.
- New `LmStudioEndpointPolicy` refuses public hosts. Only loopback, `.local`, RFC1918 and link-local addresses are accepted; credentials in the URL are rejected. LM Studio requires no API key, so no credential is stored or sent, and Aura cannot be pointed at a public inference endpoint. Cloud configuration remains HTTPS-only.
- Settings gained `lmStudioBaseUrl` (default `http://192.168.8.18:1234/v1`), `lmStudioModel`, `lmStudioLastSuccessAt`, `lastResponseProvider` and `lastResponseModel`, with `useLmStudio()`, `setLmStudioConfig()`, `setLmStudioBaseUrl()`, `setLmStudioModel()`, `recordLmStudioSuccess()` and `recordResponseSource()`. Defaults for Ollama, cloud, provider mode and the request timeout are unchanged, so existing installs and DataStore values keep working; no database migration was needed.
- `ProviderChatRouter` records the provider and model that actually returned the answer (`recordResponseSource`) so the dashboard shows the real response source rather than a guess. A successful connection is only displayed after a parsed 2xx `/models` response or a non-empty streamed reply; failures and empty replies are shown as failures.
- Settings UI now has an "AI connection dashboard" card (provider, model, connection status, server address, last successful LM Studio connection, current response source) and an "LM Studio (local)" section with editable address and model, "Test / find models" (GET /models), "Save & use" (validates, saves, re-tests) and "Test reply" (real short POST /chat/completions), plus model buttons from discovery and honest error text. The AI provider section has a "Use local LM Studio" button next to the existing Ollama and automatic choices. The chat header already shows the active model label, which now includes `LM Studio · <model>`.
- `AppBuilderRepository` reports an LM Studio builder backend instead of failing the exhaustive provider `when`, and automatic builder routing includes the saved LM Studio model.
- Files changed: new `android/app/src/main/java/com/aura/ai/data/remote/lmstudio/LmStudioEndpointPolicy.kt`, new `LmStudioRepository.kt`, `android/app/src/main/java/com/aura/ai/data/settings/SettingsRepository.kt`, `android/app/src/main/java/com/aura/ai/agent/ProviderFallbackPolicy.kt`, `android/app/src/main/java/com/aura/ai/data/remote/ProviderChatRouter.kt`, `android/app/src/main/java/com/aura/ai/ui/chat/ChatViewModel.kt`, `android/app/src/main/java/com/aura/ai/ui/settings/SettingsViewModel.kt`, `android/app/src/main/java/com/aura/ai/ui/settings/SettingsScreen.kt`, `android/app/src/main/java/com/aura/ai/builder/AppBuilderRepository.kt`; tests updated/new: `ProviderChatRouterTest.kt` (new constructor arg), `AgentOrchestratorDirectRouteTest.kt`, `SettingsCoreIntegrationTest.kt`, `SettingsDraftPersistenceTest.kt`, `SettingsElevenLabsAutoLoadTest.kt` (new `lmStudio` dependency), new `ProviderChatRouterLmStudioTest.kt`, `ProviderFallbackPolicyLmStudioTest.kt`, `LmStudioEndpointPolicyTest.kt`, `LmStudioCatalogParserTest.kt`, `T1000SettingsLmStudioDefaultsTest.kt`.
- Verification: `GRADLE_USER_HOME=.gradle-aura-cache .\gradlew.bat :app:testDebugUnitTest --no-build-cache --no-daemon --offline --max-workers=1` → **BUILD SUCCESSFUL**, **186 suites, 854 tests, 0 failures, 0 errors, 0 skipped** (JUnit XML totals). This includes 16 new LM Studio tests: endpoint policy 5, catalog parser 3, fallback order 4, router 4. One focused run initially failed on a test-only stub mismatch (the default saved Ollama model was being routed before cloud, and a mocked cloud timeout did not match); the test was corrected, not the production code. A first full run failed only while packing the build cache (`Could not get file mode ... results-generic.bin`), so the suite was rerun with `--no-build-cache`; the test task itself had already reported 854 passing tests.
- Debug APK rebuilt from the new sources: `android/app/build/outputs/apk/debug/app-debug.apk`, 105,789,207 bytes, SHA-256 `125e6bb421fd04a5e687ec1594f0020d8c64dcd6a9f13776eb013473935d89ab`. It is **not installed**; the previously approved APK remains `F010A4E144451B587AB8D5D93F595A6A95EE64F24ADE761AB594F2B5AE3ED5B8`.
- Not verified: no real LM Studio connection, model discovery, generated reply, conversation continuity, disconnection/recovery, Android fallback or dashboard/UI check. Both `curl http://192.168.8.18:1234/v1/models` and `curl http://127.0.0.1:1234/v1/models` returned connection refused (HTTP 000) from this PC, and no Android device/emulator is available, so those checks are blocked rather than passed. The streamed request path, retry and SSE parsing are covered only by code review plus the catalog/parser and routing unit tests; no live HTTP response was exercised.
- Ollama remains working by construction and regression: its repository, endpoint validation, `think:false` serialization and routing tests all still pass in the full suite; no Ollama default, timeout or model setting was changed. Cloud behavior is unchanged except that it is now also reachable as a fallback after LM Studio when the user selects LM Studio.
- Git: branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`; no configured remote, so no commit or push was made and the working tree keeps all changes.
- Next: start LM Studio's local server on the PC with the requested model loaded, confirm `GET /v1/models` and `POST /v1/chat/completions` with curl, then install the approved APK on the Honor (new hash needs owner approval) and test discovery, a message, a second turn, stopping the server mid-session, recovery, and cloud fallback; also re-verify Ollama after the LM Studio change.

## Master mission autonomous goal system completed in the existing engine — 2026-11-18

- Extended the existing `autonomy` task engine rather than adding an agent or a second queue. The permanent master mission `AUTONOMOUS SELF-DEVELOPMENT AND HUMAN ADVANCEMENT` now drives objective generation, prioritisation, execution and follow-up; the `Pursue Goal` switch still controls it. No existing goal, research report, memory, message, task-history row or completed objective was deleted, and no database migration was needed (schema remains version 4; the mission tables are unchanged in shape).
- The pre-existing autonomy source was uncommitted work in this checkout. This task completed it: added owner approval for approval-only objectives, connected self-development objectives to the existing coding repository (planned isolated `aura/self-dev-` review branch, unchanged base branch as the restore point, build and test evidence), added bounded automatic objective generation across all six mission tracks, and separated learning, research and self-development progress on the dashboard.
- Objective selection already had the NORMAL-priority fix (`ObjectiveSelectionPolicy` ranks CRITICAL > HIGH > NORMAL > LOW, then creation order); regression tests now cover it and the earlier `Int`/`Long` assertion defect in `ObjectiveSelectionPolicyTest` was corrected (`3` → `3L`).
- Self-development safety: `SelfDevelopmentPolicy` requires owner approval, a planned branch prefixed `aura/self-dev-` that differs from the repository default branch, a successful build and tests with zero failures and at least one executed test. `SelfDevelopmentWorkspace` inspects the saved `owner/repository` first, then runs `ICodingRepository.buildProject`/`runTests`. A missing target, missing approval, failed build/test, or unimplemented tooling is recorded as `Blocked` with the exact reason; nothing is merged, deployed or pushed. No branch and no checkpoint ref are created: `ICodingRepository` has no branch/checkpoint-only operation, so the plan only reserves the name, the base branch is never modified and stays the restore point, and the completion evidence states explicitly that no branch or checkpoint exists yet. A real branch is only created by the existing pull-request flow when the owner proposes a concrete change.
- Persistent progress: mission state, active objective, queue, evidence, current activity and next objective are all stored in Room (`autonomous_mission_state`, `autonomous_objectives`) and survive restarts; the WorkManager cycle (`aura-master-mission`, 15 min) remains the execution loop.
- Dashboard (`ResearchScreen` → Autonomous goal system card) now shows the permanent mission, current activity, current active objective with evidence, next automatically generated objective, research progress, learning progress, self-development progress, the self-development workspace field, the task queue with an approval button for approval-only work, and completed objectives.
- Files changed: `android/app/src/main/java/com/aura/ai/autonomy/MasterMissionPolicy.kt`, `ObjectiveSelectionPolicy.kt` (unchanged), new `SelfDevelopmentPolicy.kt`, new `SelfDevelopmentWorkspace.kt`, `AutonomousMissionRepository.kt`, `AutonomousMissionViewModel.kt`, `android/app/src/main/java/com/aura/ai/data/local/dao/AutonomousMissionDao.kt` (added `allObjectives()`), `android/app/src/main/java/com/aura/ai/data/settings/SettingsRepository.kt` (added `selfDevelopmentRepository` + setter), `android/app/src/main/java/com/aura/ai/ui/research/ResearchScreen.kt`, tests `MasterMissionPolicyTest.kt`, `ObjectiveSelectionPolicyTest.kt`, new `SelfDevelopmentPolicyTest.kt`, new `SelfDevelopmentWorkspaceTest.kt`, plus this handover, `PROJECT_STATUS.md` and `NEXT_STEPS.md`.
- Verification: `GRADLE_USER_HOME=.gradle-aura-cache .\gradlew.bat :app:testDebugUnitTest --tests "com.aura.ai.autonomy.*" :app:assembleDebug --no-daemon --offline --max-workers=1` → **BUILD SUCCESSFUL**. JUnit XML: `MasterMissionPolicyTest` 6, `ObjectiveSelectionPolicyTest` 3, `SelfDevelopmentPolicyTest` 5, `SelfDevelopmentWorkspaceTest` 5 = **19 tests, 0 failures, 0 errors, 0 skipped**. KSP had to be enabled: skipping it reused stale Hilt/Room generated sources and failed Java compilation. APK produced at `android/app/build/outputs/apk/debug/app-debug.apk`, 105,796,848 bytes, SHA-256 `f9d938a697b73147728c21b45e02d5e5ed9eef9d94f7044481a3208639783a60`. That hash is the rebuild after the checkpoint-wording correction below; the earlier build of the same task was `1fdb7eae…7ba2097`, and the last owner-approved build remains `F010A4E1…E3ED5B`.
- Not verified: no device or emulator run, no install, no `adb` check, and the dashboard was not visually reviewed (compile/build/unit-test evidence only). The self-development execution path has only fake-repository test evidence: `GitHubCodingRepository.buildProject`/`runTests` still return "Remote builds/tests are not configured", so on a real device an approved self-development objective will honestly record `Blocked` until a build/test backend is wired. The newly built APK is NOT the previously approved APK and must not be installed without explicit approval of its exact hash.
- Git: branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`; the repository has no configured remote, so per project rules no commit or push was made. Changed/untracked source remains in the working tree intact.
- Full regression run after the focused suite: `GRADLE_USER_HOME=.gradle-aura-cache .\gradlew.bat :app:testDebugUnitTest --no-daemon --offline --max-workers=1` → **BUILD SUCCESSFUL**. Retained JUnit XML: **181 suites, 836 tests, 0 failures, 0 errors, 0 skipped**.
- Next: review the dashboard on a device/emulator; configure a real self-development repository and implement or connect build/test tooling so approved objectives can produce genuine evidence; obtain explicit approval before installing any APK.

## GitHub integration branch reconciliation — 2026-11-14

- Read-only comparison established that the active local checkout and GitHub integration branch are different histories. Local checkout: `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no configured Git remote, existing dirty user files. GitHub code checkpoint before documentation update: `97dfa28541edd2f44f025ae888b3d69238a10850`.
- Updated only the GitHub `AURA_INTEGRATION_HANDOVER.md` via the connected GitHub integration on `integration/aura-voice-consolidation`; documentation commit `d25c4660aca7041306ac971bac1f244d93540bf2` is now branch HEAD. Post-update comparison: integration branch 183 commits ahead and 5 behind `main`. No code synchronization, merge, or production change occurred.
- The new remote entry records the local Qwen test, website status evidence, exact approved APK/hash, missing device state, tests, and next steps. The remote entry's `97dfa...` reference is the code-bearing parent checkpoint before the docs-only `d25c466` commit.
- This local status update does not create a Git remote, commit, or push in the local checkout. No unversioned source was overwritten.
## Qwen3 local response path verified and Android think-flag regression tested — 2026-11-14

- Checked Ollama 0.40.16 on this PC: `127.0.0.1:11434/api/tags` returned `qwen3:1.7b` and `qwen3:4b-q4_K_M`; `api/ps` showed no model loaded before the probe. LAN URL `192.168.8.18` was not reachable from this environment, and port 11435 refused the local connection.
- A direct small request with Qwen3's default thinking and an 8-token output budget finished with an empty visible `message.content`. Repeating with Ollama's supported `think: false` returned content (`2 + 3 = 5`) with zero separate thinking tokens. The installed official Ollama docs describe the `think` request field for thinking models: [Ollama chat API](https://github.com/ollama/ollama/blob/main/docs/api.md).
- Verified Aura already applies `think: false` to Qwen3 in both the PC `/api/ollama/chat` route and Android `OllamaRepository`; this turn did not need a production-source behavior change. The live Aura PC route returned HTTP 200 and streamed `2 + 3 = 5`; its one-shot unload option left `api/ps` empty afterward.
- Added a serialization regression test ensuring Android sends `"think":false` (and does not serialize null). `:app:testDebugUnitTest --tests com.aura.ai.data.remote.ollama.OllamaChatRequestSerializationTest` passed; XML report: **2 tests, 0 failures, 0 errors, 0 skipped**. First wrapper invocation was blocked by access to the shared user Gradle lock; rerunning with the repository's `.gradle-aura-cache` succeeded in 1m33s using the documented in-process fallback after Kotlin daemon marker access was denied.
- Changed files this task: `android/app/src/test/java/com/aura/ai/data/remote/ollama/OllamaChatRequestSerializationTest.kt`, `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, and `NEXT_STEPS.md`. No APK rebuild/install, PC settings change, cloud request, or phone test.
- Current exact approved APK remains SHA-256 `F010A4E144451B587AB8D5D93F595A6A95EE64F24ADE761AB594F2B5AE3ED5B`. Honor is still absent from ADB; no data backup, signer comparison, install, or on-device test could occur. Remote Desktop Commander reports BEATK offline.
- Git remains `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`; no remote configured and existing user changes remain dirty. No commit or push.
- Next: reconnect Honor, verify installed package/signature and fresh data backup before installing the approved APK. Then test wake, transcript, spoken reply, multi-turn continuity, interruption, and phone-to-PC Ollama access. Independently confirm why `192.168.8.18` is unreachable from this session; do not expose Ollama publicly or change firewall configuration without approval.
## Website navigation status now distinguishes dispatch from verified open — 2026-11-14

- Live PC-agent check found 7 top-level windows, including 4 browser windows, but none matched the Aura preview title/host after the previous local navigation request. This does not prove the page failed to load; it means the route had no evidence to claim it was open. The earlier endpoint reported `opened: true` immediately after Explorer accepted the URL, which overstated what was verified.
- Updated `app/api/windows-control/route.ts` so website launches return `launchRequested: true`, `verified: false`, and the host after Explorer accepts the request. Updated `app/page.tsx` to tell the user that the URL was sent to the default browser but the page load was not confirmed. Added `app/website-open-status.ts` and `app/website-open-status.test.mjs` to keep these response claims tied to verification evidence.
- Verification: `pnpm.cmd typecheck` passed. Focused Windows-control and website-status tests passed **16/16**, 0 failures, 0 skipped. No second browser launch was issued after the response wording change; route dispatch-after-change and visible page-load verification remain untested.
- Files changed in this task: `app/api/windows-control/route.ts`, `app/page.tsx`, new `app/website-open-status.ts`, new `app/website-open-status.test.mjs`, `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, `NEXT_STEPS.md`.
- Android is separate from this check: the Honor was not connected, and no APK backup/install or phone test occurred. The approved APK SHA-256 remains `F010A4E144451B587AB8D5D93F595A6A95EE64F24ADE761AB594F2B5AE3ED5B`.
- Git remains branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no configured remote; existing dirty user changes preserved. No commit or push.
- Next: confirm website URL dispatch through the revised route when a suitable browser window can be observed without repeatedly opening pages; add a verifiable browser-location mechanism before claiming a page loaded. Reconnect the Honor, verify the installed package signer, back up data, then install only the approved APK if update compatibility is established.
## Approved Aura APK install attempt — 2026-11-14

- Owner approved installing this exact original Aura APK: `android/app/build/outputs/apk/debug/app-debug.apk`.
- Verified file SHA-256: `F010A4E144451B587AB8D5D93F595A6A95EE64F24ADE761AB594F2B5AE3ED5B8` (matches the approved hash).
- Verified package/version: `com.aura.ai.debug`, version name `1.0.0`, version code `1`. `apksigner verify --print-certs` succeeded; signer is Android Debug, certificate SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`.
- `adb devices -l` returned no devices. Therefore a fresh phone-data backup could not be made, signer compatibility with the installed app could not be compared, and installation/device testing were not attempted. No app was uninstalled, reset, or modified.
- Source files and APK were not changed. Git branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`; no remote configured and the working tree contains pre-existing user changes. No commit or push.
- Next: reconnect the Honor with Wireless debugging or USB. Then identify the installed Aura package/signature, create and verify the fresh data backup, update this package in place with this exact APK only if signatures match, and run the approved device checks. Stop before installation if package/signature compatibility or backup cannot be verified.
## Windows bounded file search can now narrow to a subfolder — 2026-11-14

- Implemented an optional `relativeFolder` for filename search within one already allowed user root (Desktop/Documents/Downloads/Music/Pictures/Videos). The folder is normalized as a relative path; absolute/drive paths, `.`/`..` traversal, invalid folders, non-directories, and symlinked subfolders are rejected. `all` cannot be combined with a subfolder. Results stay relative to the allowed root, so existing `open_file` paths remain compatible.
- Extended the existing desktop-file command parser to understand requests such as “Find file AI_HANDOVER.md in the T1000-main folder in Desktop.” Updated truncation guidance to suggest choosing a subfolder. No broader filesystem root access was added.
- Files changed: `app/api/windows-control/user-files.ts`, `app/api/windows-control/desktop-file-command.ts`, `app/api/windows-control/route.ts`, `app/page.tsx`, `tools/user-files.test.mjs`, plus `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, and `NEXT_STEPS.md`.
- Verification: `pnpm.cmd typecheck` passed. Six focused Windows-control test files passed **25/25** (includes parser, bounded search, root-relative paths, absolute/traversal rejection, all-folders narrowing rejection, and symlink rejection). Live local API search under `Desktop/T1000-main/app/api/windows-control` found exactly 1 matching test file with `truncated: false`; traversal and `all`+subfolder requests both returned HTTP 400. No file was opened or modified.
- No Android code or APK changed. The approved APK hash remains `F010A4E144451B587AB8D5D93F595A6A95EE64F24ADE761AB594F2B5AE3ED5B8`; Honor remains disconnected, so no backup/install/phone test occurred.
- Git: `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no configured remote, dirty user work preserved, no commit/push. No production build or deployment was performed.
- Next: test ordinary voice/text requests through the agent so file search is actually routed to the parser, then test opening one safe selected document only if the owner requests it. Keep truncated warnings visible. Continue Android voice tests after Honor reconnect and validated backup.

## Windows user-folder search smoke test — 2026-11-14

- Sent a read-only request through the existing PC agent to search only the Desktop scope for the exact filename `AI_HANDOVER.md`. The endpoint returned successfully with 2 matches and `truncated: true` because its bounded walk reached the configured scan limit. No file was opened or modified, and result names/paths were not copied into the report.
- This confirms scoped search runs, but not exhaustive search for large folders. The UI/agent must preserve the truncated indicator and narrow the search scope/query before treating results as exhaustive.
- Files changed this task: `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, `NEXT_STEPS.md` only. No source/APK/user files changed. Honor remains disconnected.
- Next: if needed, improve scoped file search so users can provide a narrower subfolder within an allowed root; add tests for truncation and path traversal before using it for consequential file actions.

## Windows app-launch smoke test — 2026-11-14

- Used the existing local Windows agent at `127.0.0.1:3008` to open the built-in Calculator. The route returned `opened: Calculator`; a second read-only window enumeration found one Calculator window. The app-launch outcome was therefore verified at the OS window level. Calculator remains open from this test; no keys were pressed and no settings or files were changed.
- Then used the read-only `inspect_window` action on that Calculator window. It returned successfully with 33 accessible controls; control names/values were not exposed in the report and no control was activated.
- The route used the fixed loopback-origin policy from the preceding entry. Honor remains disconnected (`adb devices -l` empty); the approved Android APK was neither backed up nor installed.
- Files changed this task: `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, and `NEXT_STEPS.md` only. No source, APK, data, or permissions changed. Git branch `codex/aura-original`, commit `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no remote; no commit/push.
- Next: separately validate a read-only window inspection and user-scoped file search. Keep consequential controls behind their existing confirmation flow. Continue Honor voice acceptance after reconnection and the required fresh data backup.

## Windows agent loopback-origin repair — 2026-11-14

- Reproduced a PC control failure using the live Aura preview: `POST /api/windows-control` with `list_windows` returned HTTP 403 when opened through `127.0.0.1:3008`, while the same read-only request through `localhost:3008` succeeded and returned 7 windows. Root cause: `localRequestAllowed` compared the browser Origin to `request.url`'s hostname, which Next dev canonicalizes differently from the actual loopback Host header.
- Added `app/api/windows-control/local-request-policy.ts` and routed local PC-origin authorization through it. It validates the Host authority is `localhost`, `127.0.0.1`, or `[::1]`, matches Origin to the actual Host (including port and scheme), rejects credential/path-bearing or malformed origins, and continues to reject cross-site Fetch Metadata.
- Added `app/api/windows-control/local-request-policy.test.mjs` for IPv4/localhost/IPv6, origin/port mismatches, malformed and credentialed origins, path-bearing Origin, and cross-site Fetch Metadata. Updated `app/api/windows-control/route.ts` to use the tested policy.
- Verification: `pnpm.cmd typecheck` passed. Five Windows-control test files passed **17/17**. Live route smoke test after hot reload: IPv4 loopback **200/success, 7 windows**; `localhost` **success, 7 windows**; mismatched external Origin **403**. Window titles were not returned to the report. This is a read-only listing test; no windows were opened, focused, typed into, or activated.
- Files changed: `app/api/windows-control/local-request-policy.ts` (new), `app/api/windows-control/local-request-policy.test.mjs` (new), `app/api/windows-control/route.ts`, `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, and `NEXT_STEPS.md`. No Android source, APK, app package ID, phone data, provider key, or permission changed.
- Git: branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no configured remote, and pre-existing dirty changes preserved. No commit/push. No production build or deployment was performed.
- Next: exercise app opening, file search/open, and visible-window inspection through the 127.0.0.1 preview with read-only/reversible targets; test consequential activation only with the app's confirmation flow. The Honor reconnect, fresh data backup, and installation of the previously approved exact APK remain pending.

## PC and Android feature regression refresh — 2026-11-14

- Revalidated the current PC source without changing application code: `pnpm.cmd typecheck` passed; `node --test --test-isolation=none app/simple-arithmetic.test.mjs` passed **24/24**. Coverage includes web wake variants, conversation transcript formatting/copy, memory extraction/retrieval, and voice/provider policies.
- Ran a second Android focused Gradle suite filtered to `ProviderFallbackPolicyTest`, `ProviderChatRouterTest`, `ConversationHistoryPolicyTest`, `SelectedVoiceStatusPolicyTest`, `AustrianVoiceStyleSelectionPolicyTest`, and `NativeVoiceSelectionPolicyTest`. XML reports: **34 tests, 0 failures, 0 errors, 0 skipped**. Together with the previous speech/prompt subset, the current focused Android checks total **69 passed**.
- Current source/test evidence covers online-first automatic provider ordering with local Ollama fallback, provider routing, saved-chat search/copy formatting, and persistence of selected voice identity. This is unit-level evidence only: no live cloud/Ollama request, acoustic Austrian voice check, mic/wake test, phone action, or physical-device interruption test was performed.
- Files changed this continuation: `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, and `NEXT_STEPS.md` only. No code, APK, app settings, user data, or permissions changed.
- Git remains `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941`; no remote is configured and the tree remains dirty from prior work. No commit or push.
- Next concrete step remains the Honor: reconnect it, verify `com.aura.ai.debug` and signing compatibility, create/validate a fresh data backup, install the already approved exact APK in place, then test transcripts, multi-turn response, selected voice, and interruption. Separately exercise local and cloud routes against actual reachable providers.

## Android voice-path trace and focused regression run — 2026-11-14

- Re-read `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `AGENTS.md`, and the debugging workflow instructions before inspecting the existing speech path.
- Traced `WakeWordService.startCommandRecognition` through `SpeechToText.listen`, transcript selection/merging, `WakePhraseSession`, `handleCommand`, `AgentOrchestrator`, and `Speaker`. The current design prefers Android's selected speech service and N-best alternatives; bundled Vosk is a fallback, and arithmetic candidates are selected only if a candidate unambiguously matches the deterministic arithmetic parser. Incomplete captures are rejected before model routing. This source trace does not establish why the Honor misrecognized the owner's phrase; the device and actual recognizer transcript/log are unavailable.
- Focused Android test command completed successfully: `:app:testDebugUnitTest --tests com.aura.ai.agent.AgentPromptsTest --tests com.aura.ai.agent.HandsFreeFastVoiceCommandFlowTest --tests com.aura.ai.voice.HandsFreeTranscriptMergerTest`. XML reports: **35 tests, 0 failures, 0 errors, 0 skipped** (5 prompt, 3 wake-to-math route, 27 transcript-merger cases). Tests confirm the current prompt asks for one “I'll be back” task acknowledgement, selective military wording/NATO spelling, and occasional “Hasta la vista, baby” only after successful tasks.
- No source changes or APK build in this continuation. This was an evidence-gathering/test task; no new handset acceptance was possible (`adb devices -l` was empty in the preceding state). No code or data was altered.
- Git remains branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, with no configured remote and extensive pre-existing local modifications. No commit or push was made.
- Next: when the Honor is connected, first complete the already-approved exact APK install process (verify the installed original package/signer, fresh validated data backup, in-place update), then capture the displayed transcript and recognition error immediately for both a combined wake+question and a two-turn follow-up. Do not guess ASR text or adjust language/recognizer behavior without the observed transcript. Test audible phrase selection and interruption separately.

## Current continuation — approved original Aura APK and live PC wake matcher — 2026-11-14

- Continued in the existing Aura workspace. Active Git checkout is `C:/Users/shawn/Desktop/T1000-main`, branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`. The checkout has no configured remote and contains extensive pre-existing user changes; no reset, branch switch, commit, push, or alternate project was used.
- Phone install authorization is for the exact original Aura debug APK at `android/app/build/outputs/apk/debug/app-debug.apk`, SHA-256 `F010A4E144451B587AB8D5D93F595A6A95EE64F24ADE761AB594F2B5AE3ED5B8`. This file's current SHA-256 was recomputed and matches the approved hash. The APK was signature/package checked earlier as `com.aura.ai.debug`; it has not been reinstalled in this continuation. ADB now returns an empty device list, so the required fresh app-data backup and in-place installation could not be performed. No phone data was changed.
- PC preview `http://127.0.0.1:3008/` returned HTTP 200. Its HTML referenced 15 Next.js bundles; the served `/_next/static/chunks/app_0o_wr9y._.js` included the updated `yo`/`yoh`/`you` wake-phrase matcher. This verifies the current source reached the running PC bundle, not microphone permission, browser speech recognition, spoken wake detection, or TTS.
- Previously completed automated checks remain: PC `pnpm.cmd typecheck` passed and Node regression suite passed 24/24; Android full JVM suite passed 787/787 and `assembleDebug` succeeded; focused Android wake/transcript suites passed 30/30. No additional code tests were run in this continuation. Actual Honor wake/transcript/TTS/interrupt testing remains pending because the device is disconnected.
- Files changed in this continuation: `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, `NEXT_STEPS.md` (verification record only). No source code, package identity, database, APK contents, or user settings were changed.
- Exact next step: reconnect the Honor and confirm ADB sees the intended device; verify installed original package/signature; make and validate a fresh app-data backup; install only the owner-approved APK above in place; then test wake, complete transcript, answer, selected voice, second turn, and interruption. Keep the approval scoped to this exact APK. Resolve/configure the correct Git remote only with the owner; do not fabricate a push or commit state.

## Provider key precedence regression coverage — 2026-11-05

- Continued in the original Aura checkout at `C:\Users\shawn\Desktop\T1000-main`; no second app, Android identity/database, user data, or phone state was changed.
- Extracted the existing provider-key priority rule into `app/provider-key-precedence.ts` and used it in `app/page.tsx`: configured PC/server key is authoritative and clears browser copies; otherwise the current tab key wins over legacy localStorage; legacy value is used only when newer sources are absent. Added focused cases to `app/simple-arithmetic.test.mjs`.
- Files changed: `app/provider-key-precedence.ts` (new), `app/page.tsx`, `app/simple-arithmetic.test.mjs`, generated `tsconfig.json` build type paths, `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, and `NEXT_STEPS.md`.
- Verification: `pnpm.cmd typecheck` passed. `node --test app/simple-arithmetic.test.mjs` passed **8/8** tests, including server-key precedence, session-over-legacy precedence, legacy migration selection, wake phrase/arithmetic, and barge-in policy. The test runner needed elevated local process permission because restricted Node failed before starting (`spawn EPERM`).
- Production build: restricted default Turbopack build failed while the existing Windows file-search route attempted to read a protected temporary directory; restricted Webpack build failed with `spawn EPERM`. The isolated elevated Webpack production build succeeded in `.next-aura-key-precedence-regression`, emitting **20 routes**, including provider keys, OpenRouter, Ollama, voice/media, Windows control, and creations routes. No deployment occurred. Next.js appended the isolated build type paths to `tsconfig.json`; post-build typecheck passed.
- Android verification: `:app:testDebugUnitTest :app:assembleDebug` completed successfully from the repository root; Gradle reported **49 tasks up-to-date**. The retained JUnit XML reports contain **733 tests, 0 failures, 0 errors, 0 skipped, across 168 suites**. APK remains `android/app/build/outputs/apk/debug/app-debug.apk`, 105,444,713 bytes, SHA-256 `05B3ACF5C8681B0752F81B2E0EE684932F634F28E4CB805F422ECB4C53100DFC`; it was not rebuilt from changed Android sources (none changed this turn) and was not installed.
- Device/provider acceptance remains pending: `adb devices -l` returned no device. No install, live microphone/wake/ASR/TTS/interrupt test, WhatsApp launch, live Ollama request, or live cloud call was performed. Ollama remains stopped.
- Git: this checkout has no `.git` metadata and no verifiable branch, commit, or remote. No commit/push or alternate-checkout modification was made.
- Next: manually verify credential restoration in a localhost browser profile with dummy values (configured server key clears stale browser values; otherwise session wins; hosted keys remain tab-only). When Honor reconnects, perform the recorded app-data/signature compatibility check and approved device tests; do not claim device acceptance before those tests.

## Provider key precedence repair — 2026-11-05

- Fixed provider-key restoration in the existing PC app: the active browser-tab session value now wins over a legacy localStorage value when there is no server key; if the PC server already has a provider key, Aura clears stale browser copies instead of migrating them over the server key. This prevents an old browser credential from silently replacing the key already configured on this PC.
- Files changed: `app/page.tsx`, generated `tsconfig.json` type paths for `.next-aura-key-precedence`, and this handover/status/verification/next-step documentation. No Android source, database, app identity, user data, or provider key values were changed.
- Verification: `pnpm.cmd typecheck` passed before build and again after Next.js updated `tsconfig.json`. Isolated Next.js 16 Webpack production build succeeded with 20 routes, including `/api/provider-keys` and `/api/openrouter/chat`. Restricted build first failed with `spawn EPERM`; the local-only elevated build succeeded in `.next-aura-key-precedence`. No deployment occurred. There is no browser migration test harness, so the precedence behavior is type/build-verified, not exercised in a real browser profile.
- Current device/build state: `adb devices -l` still reports no connected phone. No APK was installed and no Android build was run in this continuation; the most recent APK/hash and 733/733 test run remain the results recorded below. No live cloud call or Ollama request was made.
- Git: the active folder still has no verifiable repository history/remote. No branch or commit can be recorded; no other checkout was modified.
- Next: when phone access returns, follow the pending device acceptance steps below. For the key fix, manually verify three browser cases on localhost: server key takes precedence and clears stale browser values; session key wins over legacy localStorage when no server key exists; and keys remain tab-only on the hosted copy.

## Local provider-key handling and route verification — 2026-11-05

- Updated the existing Windows/web companion so OpenRouter and Ollama Cloud keys entered on this PC are saved by same-origin server routes in the ignored local `.env.local` file, rather than remaining in browser `localStorage`. The status route returns only whether each provider is configured, never the secret value. Legacy browser-stored keys are migrated on next app open; hosted copies retain keys only in tab `sessionStorage`.
- Added the OpenRouter same-origin streaming proxy and routed existing chat and desktop-agent requests through it. Existing media and Ollama Cloud routes now prefer server-side keys, with a session-key header only for hosted/tab sessions. ElevenLabs and provider-key writes share a serialized local settings writer to avoid overwriting each other's entries.
- Files changed across this continuation: `app/api/local-env-store.ts` (new), `app/api/provider-keys/route.ts` (new), `app/api/openrouter/chat/route.ts` (new), `app/api/elevenlabs/config/route.ts`, `app/api/media/route.ts`, `app/api/ollama-cloud/chat/route.ts`, `app/page.tsx`, `app/creations/page.tsx`, `tsconfig.json` (Next.js added isolated build type folders to `include`), and documentation `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, and `NEXT_STEPS.md`. Root build output is isolated in `.next-aura-provider-key-vault`.
- Verification: Next.js 16 Webpack production build completed successfully with 20 routes. `pnpm.cmd typecheck` passed (exit 0). Local route smoke checks used dummy keys in `.next-aura-provider-key-vault/provider-key-test.env`: status disclosed presence only; save, per-provider removal, and status refresh passed; foreign-origin access returned HTTP 403; OpenRouter with no key returned HTTP 401 without calling the provider. The isolated dummy-key file was removed. Root `.env.local` was absent and left untouched. No real API key or live provider request was used.
- Security/hosting limits: the local `.env.local` file is Git-ignored, but this implementation does not encrypt it; its protection depends on the PC's filesystem account permissions. Hosted deployments cannot save to this PC and keep any entered key only for the current browser tab session. A legacy key is migrated only when the browser next opens Aura. Do not describe server-side local storage as encrypted.
- Android rebuild and tests: the wrapper/settings are at the repository root, not under `android/`. The first invocation from the module directory failed, and a root invocation using the default `C:\Users\shawn\.gradle` failed on access denied. Using the existing project cache via `GRADLE_USER_HOME=.gradle-aura-cache`, `.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug --rerun-tasks -x :app:kspDebugKotlin -x :app:kspDebugUnitTestKotlin` completed successfully in 19m37s (49 actionable tasks). Kotlin daemon marker creation was denied, but Gradle's in-process fallback completed compilation. Fresh JUnit XML: **733 tests, 0 failures, 0 errors, 0 skipped** across 168 suites. KSP tasks were skipped as specified; this is JVM test evidence, not device evidence.
- Fresh APK: `android/app/build/outputs/apk/debug/app-debug.apk`, 105,444,713 bytes, SHA-256 `05B3ACF5C8681B0752F81B2E0EE684932F634F28E4CB805F422ECB4C53100DFC`. `apksigner verify --print-certs` passed; package `com.aura.ai.debug`, version `1.0.0` (code 1), min SDK 26, target SDK 36; debug certificate SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`. It was **not installed**.
- Android Ollama path trace: the default PC destination is `http://192.168.8.18:11435` for Aura's paired-PC helper. The native Ollama repository also tries the alternate private-LAN port (`11434` ↔ `11435`) after a connection failure or model-not-found response, checks `/api/tags` for the selected model, and persists a working alternate. Existing tests cover this in `OllamaLocalPortFallbackPolicyTest`, `OllamaRepositoryChatLanFallbackTest`, and `OllamaSettingsDiscoveryPolicyTest`. This is code/unit-test evidence only; neither port was contacted in this continuation.
- Device/live-service status: `adb devices -l` listed no device. No APK installation, voice interaction, mic test, live Ollama inference, cloud provider request, or WhatsApp device action occurred. Ollama was not started.
- Git status: `C:\Users\shawn\Desktop\T1000-main` has no `.git`; the discovered parent repository has no commits or remote. No branch or commit can be verified and no commit/push was made. The separate `aura-ai-integration` checkout and named backups were not modified.
- Next: when the Honor reconnects, confirm package/signature compatibility and back up app data before any explicitly approved installation of this exact APK. Then test `Yo, yo, yo`, transcript, multi-turn speech, interruption, selected voice, local Ollama/cloud fallback and recovery, and WhatsApp draft opening. Do not start Ollama while it is intentionally stopped.

## Windows production build and local smoke check — 2026-11-05

- Read the installed Next.js 16 CLI guide. The first isolated Turbopack production build failed because the restricted process could not read a denied temporary directory used by the Windows file-search route. A restricted Webpack attempt failed with `spawn EPERM`. The same Webpack build then completed with the approved one-time elevated build execution, writing only to `.next-aura-goal-webpack`; no deployment or external network binding occurred.
- Production build result: **success** with 18 routes emitted, including `/`, `/creations`, `/api/windows-control`, Ollama endpoints, and voice/media endpoints. Next.js added `.next-aura-goal-webpack/types` and `.next-aura-goal-webpack/dev/types` to the root `tsconfig.json`; the archive exclusion remains. Post-build `pnpm.cmd typecheck` passed (exit 0).
- Local smoke check: started that isolated build bound to `127.0.0.1:3009`; `GET /` returned HTTP 200, the content contained the Aura title, and response length was 24,875 bytes. The server was stopped afterward. This is startup/HTML evidence only; no browser mic, desktop action, Ollama inference, or cloud call was performed.
- Current full automated evidence: Android 733/733 JVM tests pass and APK assembly/signature verification passed; Windows TypeScript check and isolated production build pass. Phone and live-service acceptance remain pending.
- Files changed in this continuation: root `tsconfig.json` (exclude independent `Aura-Voice-Subsystem-review`; Next-generated isolated build type paths were added during build), `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, and `NEXT_STEPS.md`. No Android or archived-repository source was modified in this continuation.
- Git is still unavailable for the root source (no `.git`, no parent history/remote); no commit, push, APK install, or data change was made.
## Windows companion project-boundary repair — 2026-11-05

- The root `pnpm.cmd typecheck` initially failed because root `tsconfig.json` recursively included `Aura-Voice-Subsystem-review`, a nested independent Git/pnpm workspace with archived API-server and mockup projects whose own dependencies are not installed in the root. The nested workspace has its own `package.json`, lockfile, and Replit instructions; it is not the running Windows companion source tree.
- Added `Aura-Voice-Subsystem-review` to the root TypeScript `exclude` list so the companion check covers its own project files while preserving the archive untouched. Read the installed Next.js 16 TypeScript guide first; it confirms the CLI checks files selected by `tsconfig.json`.
- Verification: the first typecheck failed with missing dependency diagnostics inside that nested archive; after the config boundary fix, `pnpm.cmd typecheck` passed (exit 0). No nested repository contents changed.
- Files changed in this continuation: `tsconfig.json`, plus the earlier Android WhatsApp/selected-voice source and test files documented below; continuity updates are in `AI_HANDOVER.md`, `PROJECT_STATUS.md`, and `NEXT_STEPS.md`.
- Current combined verification: Android **733 tests passed, 0 failures/errors/skips**, `:app:assembleDebug` passed, and root Windows companion typecheck passed. Honor is still disconnected; no live microphone, provider, or WhatsApp acceptance check is claimed.
## Current continuation — 2026-11-05 (original Aura Android app)

- Continued in the existing `android/app` project under `C:\Users\shawn\Desktop\T1000-main`; no replacement app, database, artwork, package identity, or user data was created or changed.
- Integrated WhatsApp support into Aura's existing agent tool path: opening installed WhatsApp/WhatsApp Business; preparing an exact message for an explicit international number or uniquely resolved saved contact; and leaving the final Send action to the user. Ambiguous contacts, missing permissions, invalid numbers, and missing message text are rejected with a clear result.
- Corrected the selected-voice error path: when the configured ElevenLabs/Austrian voice cannot speak, Aura now reports that failure instead of silently switching to Android's unrelated system voice. The voice selection itself was not changed.
- Files changed: `android/app/src/main/java/com/aura/ai/agent/WhatsAppCommandRouter.kt` (new), `android/app/src/main/java/com/aura/ai/agent/tool/WhatsAppTools.kt` (new), `android/app/src/main/java/com/aura/ai/agent/tool/ContactActionTools.kt`, `android/app/src/main/java/com/aura/ai/agent/AgentOrchestrator.kt`, `android/app/src/main/java/com/aura/ai/di/ToolModule.kt`, `android/app/src/main/java/com/aura/ai/voice/Speaker.kt`, `android/app/src/main/java/com/aura/ai/voice/SpeechOutputFallbackPolicy.kt`; tests `WhatsAppCommandRouterTest.kt`, `WhatsAppLinkPolicyTest.kt`, `ContactActionToolsTest.kt`, `AgentOrchestratorDirectRouteTest.kt`, and `SpeechOutputFallbackPolicyTest.kt` under `android/app/src/test`.
- Verification: `:app:testDebugUnitTest` and `:app:assembleDebug` succeeded using `.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug -x :app:kspDebugKotlin -x :app:kspDebugUnitTestKotlin`. JUnit reports: **733 tests, 0 failures, 0 errors, 0 skipped, across 168 XML suites**. KSP tasks were skipped using the project's existing generated sources. Kotlin daemon could not create its Windows temp marker, so Gradle compiled in-process. Existing policy tests for Ollama endpoint handling, provider order/fallback, cooldown/recovery, voice routing, WhatsApp routing, and message preparation all passed in this JVM suite.
- Fresh debug APK: `android/app/build/outputs/apk/debug/app-debug.apk`; package `com.aura.ai.debug`, version `1.0.0` (code 1), min SDK 26, target SDK 36; size 105,682,758 bytes; SHA-256 `852669F4B9181F8F45EB51B83CA070A179268104F680994C79AF44E1CD5C53B1`. `apksigner verify --print-certs` passed; debug certificate SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`.
- Device boundary: `adb devices -l` returned no devices. Nothing was installed; existing app data and databases were untouched. Wake activation, live recognition, listening continuation, interruption/barge-in, actual Austrian voice playback, live Ollama/cloud recovery, WhatsApp app launch/contact selection/composer and multi-turn speech acceptance are **pending Honor reconnection**. Ollama was not started and no live cloud request was made. Automated policy tests are not live connectivity proof.
- Source-control blocker: this working directory is not a Git repository; parent `C:\Users\shawn` has no commit history or remote. No valid branch/commit can be reported; the separate `aura-ai-integration` checkout was not changed. No commit or push was made.
- Next: when the Honor reconnects, verify app package/signing compatibility and back up app data before any requested install; then test wake phrase `Yo, yo, yo`, transcript accuracy, several spoken turns, interruption, selected voice, local Ollama and configured cloud fallback, and WhatsApp draft opening. Do not install until the user explicitly authorizes that exact APK.
# Aura / T1000 engineering handover

Updated: 2026-11-05 (Africa/Johannesburg)

## Mandatory agent continuity rule — 2026-11-05

- Added the required read-before-edit and task-closeout rules to `AGENTS.md` and `.github/copilot-instructions.md`. Agents must read this handover and `PROJECT_STATUS.md` before changes, preserve the original Terminator-skull Aura as primary, and must not start another app, alter databases, overwrite working code/data, or install/replace an APK without authorization.
- After every task, agents must update this handover with changed files, branch and commit (or the Git blocker), exact test results, unresolved issues, and next steps before ending or handing off. When the active checkout is verifiably the correct Git repository, the handover must be committed with every code change. Do not create a repository or commit into another app to work around missing history.
- Updated `PROJECT_STATUS.md` to record this policy change and current repository limitation.
- Files changed in this documentation task: `AGENTS.md`, `.github/copilot-instructions.md`, `AI_HANDOVER.md`, `PROJECT_STATUS.md`.
- Git: the working project root `C:\Users\shawn\Desktop\T1000-main` has no `.git`; its discovered parent `C:\Users\shawn` has no commits or configured remote. The separate `aura-ai-integration` checkout is on `integration/aura-voice-consolidation` at `448b960` and was not modified. No commit was created because there is no verifiable Git history for the files changed here.
- Tests: documentation-only change; no application tests were run. Instruction text was read back after editing; no code or app behavior changed.
- Unresolved: establish/verify the correct Git checkout and remote for this workspace before commits can be made. Do not copy these changes into the separate integration app without first reading that checkout's own handover and status files and confirming it is the intended source.
- Next: continue on the original app source after reading this handover and `PROJECT_STATUS.md`; preserve the existing installed app/data and ask before installing a specific APK.

## Voice handoff follow-up — 2026-11-04

- Observed in the Android path: while the wake listener is awaiting a command, it hands speech to Android's platform recognizer once a two-word prefix is heard. This could cut short a request even after Vosk already recognized a complete deterministic command.
- Implemented a guard so a complete local clock/arithmetic request stays on the wake recognizer until its final result; open-ended commands retain the existing platform-recognizer handoff. Added a focused regression case in `WakeWordSpeechPolicyTest`.
- Verification is pending. A first test attempt used an incomplete workspace Gradle cache and failed to resolve the Foojay plugin. A second attempt using the existing profile cache configured the project and reached `:app:kspDebugKotlin`, then produced no task progress for several minutes and was cancelled. No test is claimed as passed for this change.
- Follow-up verification: a Gradle retry skipped KSP using existing generated sources, reached `:app:compileDebugKotlin`, then its process handle disappeared after the work session was interrupted. The current JUnit XML files still have their earlier timestamps and do not contain the new test. An isolated Kotlin compiler probe also did not return a result and was stopped. These are not passing test results.
- Real-device voice acceptance remains pending. The earlier Honor report still shows ChatGPT Voice can own and mute the microphone, and the PC live-mic test has not been reported by the user yet.

## Documentation audit — 2026-11-04

- Corrected two stale `README.md` claims against the current browser code: conversations/memories persist in browser-local storage with reopen/search/copy, and Windows text entry is supported only for exact user-provided text in one uniquely identified visible non-password field, without submission.
- Current PC Aura page observed at `http://127.0.0.1:3008/`: Local Ollama is selected, the saved chat list and search field are present, message copy controls are present, and hands-free is on. This UI snapshot does not prove that the microphone recognized speech or that Windows played audio.

## Active checkout and repository identity

- Work is being done directly in `C:\Users\shawn\Desktop\T1000-main`, per the user's explicit instruction. No branch or push is being used.
- This directory has no `.git` repository metadata of its own. The nearest Git root is `C:\Users\shawn`, an empty repository with no commits or remotes. Do not use Git to reset, clean, merge, or publish this checkout.
- The named GitHub repository `ferreiraeshawn8209-app/aura-ai` exists on GitHub, but its public `main` README describes an earlier, Android-only Gemma prototype and does not contain the local checkout's current handover documents. The local project is substantially newer and is not linked to that remote. Do not pull, overwrite, or push without reconciling the two histories.

## Repository audit

- Read the local `AGENTS.md`, `README.md`, `CLAUDE.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, `NEXT_STEPS.md`, `AURA_INTEGRATION_STATUS.md`, `AURA_MVP_READINESS.md`, `MERGE_PROGRESS.md`, and the `learning-workbench` instructions/results. There is no existing `AI_HANDOVER.md`; this file starts that record.
- Product code is split between the Android Kotlin/Compose app (`android/app`) and the Next.js browser/Windows companion (`app`, `components`, `lib`). Android has provider routing, persistent Room chat/memory, permissioned device tools, Vosk wake detection, Android speech recognition, TTS/ElevenLabs, and voice/agent orchestration. The browser app has Ollama/cloud chat, browser-local chat history and memory, hands-free browser speech, media/RVC pages, VirtualDJ integration, and bounded Windows control APIs.
- `learning-workbench` contains isolated candidate snapshots and a workflow smoke check. It is not the Android app's live source and should not be copied over it.
- No broad TODO/FIXME/NotImplemented markers were found in the primary Kotlin, web, component, or library source trees. This does not mean every feature is complete; provider setup, operating-system permissions, and end-to-end acceptance are still required.
- Historical status documents contain contradictory and superseded phone/APK/network observations. The live facts below take precedence; older entries are retained as history.

## Live state observed 2026-11-04

- Wireless ADB sees the Honor CRT-NX1. Installed `com.aura.ai.debug` is version 1.0.0; Android reports `RECORD_AUDIO` granted. `WakeWordService` is currently running, but its notification says “Android muted Aura's microphone. Close the other app's voice session.” Audio diagnostics confirm an active `com.openai.chatgpt` voice-communication recording session while Aura's recording is `silenced:true`. Earlier system events show Aura becomes unsilenced after ChatGPT releases the microphone. The APK at the current debug output path hashes to `56AEB682028300405201C334AE96AF94D70BFBC91EC4E9C0E10C4EA58925BA24`; it was not installed.
- The PC browser tab refers to `http://127.0.0.1:3008/`. It was initially down; it is now running locally and a GET returns HTTP 200. I opened and verified the Settings panel in the browser. It selects Local Ollama and showed its connection/model check in progress; no inference was started.
- The web Settings view shows local model `qwen3:1.7b`; the selected ElevenLabs voice option has no key saved on this PC, so the actual playback falls back to Microsoft David until a PC key and voice are configured.
- The PC home page and Settings provide a basic web baseline, but phone voice still lacks fresh acceptance. An APK install is a self-modification and requires approval for its exact hash. Do not start Ollama inference; the user previously stopped it to reduce PC load.

## Voice diagnosis and current code

- The current Kotlin voice path is `WakeWordService` → `SpeechToText`/Vosk capture → `WakePhraseSession` and `HandsFreeTranscriptMerger` → `FastVoiceCommandRouter` or `AgentOrchestrator.runVoice` → persisted Room messages → `Speaker`/ElevenLabs playback.
- The source routes exact arithmetic and clock requests locally before model inference. Focused tests already cover the triple-Yo arithmetic request, separate wake/request turns, and transcript reconstruction. When `fastLocalRoute=false`, the open-ended local-model path can show the 5-second “I'm on it” acknowledgement and wait on Qwen; prior device notes recorded a first token at roughly 48 seconds. That acknowledgement is a latency indicator, not proof of a microphone failure.
- The latest user-reported failures still need a fresh acoustic test. The wake service is running but Android has silenced its audio input while ChatGPT Voice holds the phone microphone. The app's own notification reports this condition. No user speech content was read or captured in this audit.
- This is Android audio arbitration, not a route to bypass. The previous audio event history shows Aura's recorder returned to `not silenced` shortly after ChatGPT's recording stopped; the next meaningful device check is to close ChatGPT Voice on the Honor and then speak one short test phrase to Aura.
- Pipecat was evaluated as a possible open-source real-time framework. It is a voice orchestration framework, not a language model; its self-hosted Android path requires a matching PC-side agent/signaling service and client transport. Adding only its Android dependency cannot fix current ASR routing or Ollama latency, so it has not been added as an unused dependency.

## Follow-up verification 2026-11-04

- Verified from the Honor over Wi-Fi that `http://192.168.8.18:11434/api/tags` is reachable and lists `qwen3:1.7b` and `qwen3:4b-q4_K_M`.
- Inspected Aura's on-device settings through the app UI. Its Ollama PC address was already `http://192.168.8.18:11434`; the local endpoint status is **ONLINE**. The selected local model is `qwen3:1.7b`.
- The saved provider was `Ollama Cloud` despite the local URL/model being present. Following the user's standing request to use the PC's local model on the phone, switched the provider using Aura's own Settings control. The app then displayed **Currently using local Ollama**. This configuration change is reversible in Settings.
- A phone-originated `/api/chat` request using Aura's request shape and `think:false` returned `AURA_LOCAL_OK` from `qwen3:1.7b`. Total time was 13.68 seconds (11.46 seconds to load, about 2.22 seconds to generate); request used `keep_alive:0`. This verifies phone-to-PC inference, not Aura's in-app speech pipeline.
- Phone voice is still blocked by Android audio arbitration while ChatGPT Voice owns the microphone; Aura's notification explicitly reports that mute state. No bypass was attempted. A new spoken-device acceptance test remains pending after the other voice session releases the mic.

## Verification performed in this handover

- Android focused voice test command first failed because conflicting Android preferences environment variables pointed at different user directories. Using the workspace-local `.android-aura-userhome` and clearing the deprecated conflicting variables allowed Gradle configuration and Kotlin compilation to proceed.
- A fresh full Android unit-test run completed: 721 tests, 0 failures, 0 errors, 0 skipped (166 JUnit XML reports). This is JVM coverage only.
- `pnpm.cmd typecheck` completed successfully (exit 0).
- Fresh in-process Node tests for the Windows desktop-control policies passed: 12 passed, 0 failed. They cover target validation, consequential-action confirmation, window matching, and safe app-ID parsing.
- Added Windows/browser math recognition aliases matching Android's existing guarded behavior; wake phrase, misheard `fine`→`five`, and local-answer routing now have direct regression coverage. New Node tests pass 2/2; `pnpm.cmd typecheck` passes.
- `:app:assembleDebug --offline --no-configuration-cache --max-workers=1` succeeded; Gradle reported all 42 tasks up to date. The existing APK is 105,746,780 bytes with SHA-256 `56AEB682028300405201C334AE96AF94D70BFBC91EC4E9C0E10C4EA58925BA24`; it is not installed because that exact hash has not been approved.
- The Next.js 16.3.3 dev server is running on `http://127.0.0.1:3008/` with webpack. The first route compile took over 45 seconds while Android tests were consuming CPU; after tests finished, a GET returned HTTP 200, 28,460 bytes, title `Aura AI | Your personal assistant`.
- The Honor was not part of the automated test run; ADB was used only for runtime status checks. No speech content was captured or saved, no setting or permission changed, and no APK was installed.
- No production build, APK install, self-modification deployment, Ollama inference, phone permission change, or external publication was performed.

## Remaining work and next steps

1. Run a mic-exclusive turn on the Honor to capture privacy-safe stage diagnostics: wake recognition, final transcript length/alternatives, fast-route result, model response timing, and completed TTS. Do not store raw private speech solely for diagnostics.
2. Test voice interruption, follow-up context, and a five-minute conversation on the real Honor; report these separately from JVM tests.
3. Keep the local preview at port 3008 bound to `127.0.0.1`; check Settings interaction and browser microphone behavior with the user’s browser permissions.
4. Rebuild a reviewable APK only if source changes are needed. Record its exact SHA-256; install only after approval for that exact build.
5. Continue subsystem acceptance: Ollama/cloud fallback without starting local inference unexpectedly; transcript persistence/search/copy; bounded Windows actions; Android permissioned calls/SMS/app actions; and controlled code-workbench verification.
6. Maintain this file plus `PROJECT_STATUS.md`, `VOICE_TESTS.md`, and `NEXT_STEPS.md` on each meaningful change. Record confirmed behavior separately from user setup and untested items.

## Change log

- 2026-11-04: Added this handover after auditing local instructions, project/status documents, workspace layout, live phone state, port 3008, and the named GitHub repository. No product source code changed in this audit entry.
- 2026-11-04: Fresh Android JVM suite passed 721/721; web TypeScript check passed; restarted the local-only web preview and verified HTTP 200. Voice microphone behavior remains unverified on a real turn. No product source code changed.
- 2026-11-04: Verified the browser Settings panel opens and inspected saved-provider/voice state without changing settings. Fresh Windows-control policy tests passed 12/12. Updated the status, voice-test, and next-step handovers. No product source code changed.
- 2026-11-04: `assembleDebug` succeeded with the existing artifact up-to-date; recorded its hash and withheld installation pending exact-hash approval. Initial service inspection showed it stopped; subsequent ADB state showed it running but mic-silenced by ChatGPT Voice.
- 2026-11-04: New Honor diagnostics show the hands-free service is running, but Android silences its mic while ChatGPT Voice records on the same phone. The notification names the conflict, and prior recording events show Aura resumes when ChatGPT releases the mic. No audio content was captured.
- 2026-11-04: Extended the web arithmetic parser with voice-recognition number aliases, restricted to valid arithmetic operands, and added tests for the wake-to-local-answer route. Two tests and web typechecking pass.
- 2026-11-04: Verified the Honor can list both PC Ollama models, switched the Android app provider from Ollama Cloud to Local Ollama, confirmed ONLINE and selected qwen3:1.7b. A phone-originated local inference returned `AURA_LOCAL_OK`. TypeScript and six inline wake/arithmetic assertions passed; Android test task was UP-TO-DATE, with the latest executed full suite still 721/721.
- 2026-11-04: Browser hands-free now watches interim recognition during TTS, filters echoed speech and fillers, stops playback after two stable non-echo partials, and cancels the in-progress model request before the final command arrives. Added a request-sequence guard so a completed model stream cannot restart the queued tail after barge-in. TypeScript passed, focused policy assertions passed, and port 3008 returned HTTP 200. PC hands-free is on and reports ready, but live speech/interruption remain unverified.
- 2026-11-04: Typed `what is 5 plus 5?` into the PC web app while hands-free was enabled. Aura rendered `10` through its deterministic local arithmetic route and displayed the device-voice fallback notice. This did not invoke Ollama or cloud AI; the UI does not prove the audio was audible. The app remains hands-free and reports ready.
- 2026-11-05: User reports PC Aura spoke after a wake request, but the words were wrong; they were outside the app, could not see the transcript, and did not see it after returning. Exact transcript and spoken answer are unknown. Updated wake-candidate selection to prefer a complete wake-plus-command hypothesis that maps to the deterministic local route; 2 focused assertions pass. Added immediate browser-local history flush on `pagehide` and when the page becomes hidden. `pnpm typecheck` passed. An isolated Webpack production build passed with Next's duplicate typecheck disabled after a separate successful typecheck; the isolated preview returned HTTP 200 on loopback and was stopped. The built client chunk contains the page visibility/exit flush handlers. The 136 MB temporary build output was removed after verification. The regular preview was not replaced; live microphone and persistence acceptance remain unverified.

## Honor voice recheck — 2026-11-05

- ADB currently sees the Honor CRT-NX1 over wireless debugging. Aura debug app v1.0.0 has `RECORD_AUDIO` and notifications granted; `WakeWordService` is running foreground. Android audio history shows Aura's recorder became unsilenced after ChatGPT briefly held the mic at 00:20; no command/result was inspected and no mic acceptance test was performed.
- Retried focused `WakeWordSpeechPolicyTest` using the existing Gradle profile cache. The test reached `:app:compileDebugKotlin` but made no visible task progress for several minutes; the Java compiler process reached about 1 GB RAM. Stopped the run to limit PC load. The JUnit report remains at its earlier timestamp, so this is not a test result.
- No APK was built or installed in this retry; no phone settings were changed.


### Focused Android policy verification — 2026-11-05

- To avoid the expensive Android application compile, created a temporary standalone JVM harness using the exact `WakeWordSpeechPolicy.kt`, `WakeWordDetector.kt`, and `WakeWordSpeechPolicyTest.kt` files. All 11 JUnit tests passed (0 failures/errors/skips). The isolated harness was removed afterward.
- This proves the policy unit tests pass in isolation; it does not prove the full Android app compiles or that the running Honor app has this source change. The full Gradle Android test remains unverified because `:app:compileDebugKotlin` stalled before test execution.


### Android response-path review — 2026-11-05

- Static review of `WakeWordService.handleCommand()` confirms Aura inserts the accepted user command into Room before calling the agent, persists the final assistant response on normal completion, and persists a recovery reply when an unexpected cancellation occurs. `AgentOrchestrator.runVoice()` emits a final answer for direct conversation and the service queues final speech; this is source-path evidence only, not live-device proof.
- `VoiceReplyAcknowledgementPolicy` queues “I'm on it” after 5 seconds only while no answer token has arrived. Acknowledgement timing by itself cannot identify whether a failure is ASR, provider latency, or TTS. A fresh device turn needs service logs for accepted-command length, first-token delay, turn-finished status, and playback completion; do not log spoken transcript contents.


## PC preview restored — 2026-11-05

- Port 3008 had no listener. Started the previously verified production output `.next-aura-desktop-controls` on `127.0.0.1:3008`; GET `/` returned HTTP 200 with title `Aura AI | Your personal assistant`.
- This is the October 30 build, not the current source and not the November 5 transcript/wake changes. No browser storage, API keys, or settings were changed. Await explicit approval before rebuilding and replacing it with the tested current source.


## PC voice transcript-selection fix — 2026-11-05

- Changed browser wake-phrase selection to preserve the recognizer's candidate order instead of choosing the longest transcript. When a complete candidate is a supported deterministic arithmetic request, Aura still routes that candidate locally; among matching candidates it now keeps the first one.
- Added regression coverage for highest-ranked transcript selection. `node --experimental-strip-types app\simple-arithmetic.test.mjs`: 5/5 passed. `pnpm.cmd typecheck`: passed.
- Built the approved current web source into `.next-aura-update-20261105` (Next.js 16.3.3, Webpack). Build completed; Next's generated tsconfig include entries for the isolated output were removed afterward.
- Replaced the old PC preview at `http://127.0.0.1:3008/` with the new build. HTTP HEAD returned 200. No live mic turn was performed; user previously could not see the transcript, so transcript visibility and spoken-answer correctness remain unverified on the PC.

## Immediate voice-transcript persistence — 2026-11-05

- Added synchronous local history persistence as soon as a hands-free command reaches `sendMessage`, before provider/model work begins. This is intended to keep the recognized user words in chat history if the page is backgrounded while Aura is responding.
- Focused browser voice tests: 5/5 passed. `pnpm.cmd typecheck`: passed. A separate Next.js 16.3.3 Webpack production build completed in `.next-aura-transcript-save-20261105`; isolated start on port 3009 returned HTTP 200 and was stopped.
- The deployed PC preview at port 3008 still serves the previously approved build. This additional persistence change has not been deployed pending approval. Live microphone and transcript-display acceptance are still unverified.
# Original Android app urgent voice pass — 2026-11-05

## Changes

- In the original root Android source (`android/app`), replaced the delayed generic `I'm on it` voice acknowledgement with one exact `I'll be back` spoken acknowledgement before actionable voice tasks. The orchestrator waits for TTS completion and will not continue if the acknowledgement fails. Direct conversational answers and read-only operations do not receive the acknowledgement.
- Routed acknowledgement through Aura's existing `Speaker` and selected voice; no voice selection, launcher artwork, package name, Android permission, or other UI setting was changed.
- Changed SMS action behavior to open the Android SMS composer for user review and explicit Send, rather than silently submitting an SMS. This is constrained to supported Android behavior.
- Preserved pre-edit source snapshots in `backups/urgent-voice-ack-20261105/`.

## Verification

- Full JVM unit suite: 721 tests, 0 failures, 0 errors, 0 skipped.
- `assembleDebug`: successful; `apksigner verify`: successful (v2).
- APK: `android/app/build/outputs/apk/debug/app-debug.apk`; package `com.aura.ai.debug`; version 1.0.0 (1); size 105,680,740 bytes; SHA-256 `48F5B30EFC65E0374920FBD52A7208ADF1553ECD3B68DB13424ED3522E5529A9`.
- APK signer certificate SHA-256: `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`.
- Build reused existing KSP-generated sources because KSP stalled. Kotlin daemon could not create its marker under the user profile; Gradle's in-process Kotlin fallback compiled successfully.

## Blockers and next steps

- Honor was offline (`adb devices -l` listed no devices), so original installed signer compatibility and app-data backup could not be checked. No installation, replacement, uninstall, or data clearing was attempted.
- Device acceptance remains pending for microphone/wake-word, ASR transcript, complete response/TTS, selected Austrian voice, Ollama, interruption, multi-turn conversation, app opening, and SMS composer. The successful JVM suite and APK signature do not establish these device behaviors.
- The root source folder has no `.git`; no branch/remote operations were performed. `aura-ai-integration` was left untouched. Ask for approval against the exact APK hash above before installing after signer and backup checks.
## PC browser speech-echo guard — 2026-11-06

- Updated the existing browser hands-free pipeline to keep Aura's last spoken text in a short 2-second echo window after TTS stops. A delayed final transcript matching that audio is ignored; unrelated user speech remains eligible. This complements the existing interim echo filter/barge-in guard and avoids mistaking Aura's tail audio for a fresh command.
- Changed: `app/hands-free-policy.ts`, `app/use-hands-free.ts`, `app/simple-arithmetic.test.mjs`; updated `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, and `NEXT_STEPS.md`.
- Tests: `node --experimental-strip-types app\simple-arithmetic.test.mjs` passed 9/9. `pnpm.cmd typecheck` passed.
- Build: default Turbopack failed while reading a protected temporary directory; local Webpack attempts hit `spawn EPERM`; authorized BEATK Webpack build initially hit `ENOSPC` with about 21 MB free on C:. Removed only the four uniquely named `.next-aura-echo-guard*` output directories created during this task, after checking their resolved paths and sizes; this recovered about 136 MB. The successful isolated build used `AURA_NEXT_INLINE_BUILD=1`, `AURA_SKIP_NEXT_TYPECHECK=1` (typecheck had passed separately), `AURA_NEXT_DIST_DIR=.next-aura-echo-guard-final`, and `next build --webpack`; it completed successfully in about 100 seconds. Next's two generated tsconfig include entries for this output were removed afterward.
- Runtime check: the isolated production server at `http://127.0.0.1:3010/` returned HTTP 200 and included the Aura page title and Hands-free control. The server is intentionally left running for a PC check. The existing preview at `http://127.0.0.1:3008/` was not replaced.
- No real microphone, speech transcript, TTS, or acoustic interruption was tested. The code guard is unit-tested, but actual PC barge-in remains unverified. This root source has no `.git`; Git resolves to `C:/Users/shawn`, so there is no verifiable project branch/commit. No repository was created and no commit was made. The Android linked worktree remains separate.
- Next: try the isolated `:3010` preview on the PC with hands-free enabled; verify transcript and speak-over behavior, and record actual output/errors. After that continue voice turnaround, provider configuration, and Android acceptance once Honor reconnects. Do not replace `:3008` without explicit approval.

## Android cloud-only chat gate — 2026-11-06

- On the linked `aura-ai-integration` worktree, fixed the chat model-readiness gate so cloud-only setup can reach the existing cloud-first router without an Ollama model. The header now labels cloud/local routing instead of always saying “on-device.” Added four pure policy tests.
- Focused policy test and full app/voice-library tests passed; 50 tests, 0 failures/errors/skips across 18 suites. Debug APK build and signature verification passed. Artifact `aura-ai-integration/app/build/outputs/apk/debug/app-debug.apk`, SHA-256 `C07912A9B18D9D8827C9ABE427DB23A46B8F3A5F49AED8B69BD55F221647581B`; package `com.aura.ai` v1.0.0/code 1; signer digest `1b9b1ddda2f2df8b0a36c8b479abd809e6ac312cb01b3c59fcc9f375f7a27ef3`.
- Honor remains disconnected; no install, voice, mic, interruption, live cloud/Ollama inference, or WhatsApp device test. Do not infer phone success. Git branch/commit are recorded in the linked worktree. Root folder still lacks a valid Git checkout. No database/user data changed.

The Android cloud-only chat-gate fix is committed on the linked `integration/aura-voice-consolidation` branch as `a0a4606` (`Enable cloud-only Aura chat readiness`). The root folder still has no verifiable Git checkout; no root commit was created.

## Honor reconnect, backup, and in-place APK update — 2026-11-06

- ADB appeared during the continuation. Backed up the existing `com.aura.ai` app's accessible private data to `aura-ai-integration/device-backups/com.aura.ai-preinstall-cloud-only-fix-20261106.tar` (997,376 bytes; SHA-256 `B7604B79A17CDFA52937361F7C9DD0E081AC7B6A350C70887C4A458A388F043A`). Pulled the prior installed base APK for signature comparison; separate `com.aura.ai.debug` was not modified.
- Verified the new APK is `com.aura.ai` v1.0.0/code 1 and its signing certificate matches the installed package. Installed with `adb install -r` after backup; `Success`. No uninstall or data clear. MainActivity started and was top resumed; recent logcat filter returned no fatal/AndroidRuntime matches.
- This confirms update compatibility and startup only. The user has been asked to perform one live speech test. No live voice, interruption, model, or WhatsApp behavior is claimed.
- The Android code/handover commits `a0a4606` and `db6d650` were pushed to the integration branch. Main unchanged; root workspace still has no valid Git checkout.

The Honor install/startup handover commit `1a402459e7e30e046b56ea810b24df8c09dba294` was pushed successfully to the existing integration branch. GitHub returned `db6d650..1a40245`; no main-branch change.

## Android voice interruption update — 2026-11-06

The linked integration checkout now contains the hands-free listening/barge-in changes and automated evidence in commit `6e2a221` plus handover record `ac8c9bc`, pushed to `integration/aura-voice-consolidation`. 56 app/voice tests passed; APK assembled and signature verified, not installed. No ADB or live-provider/device test was performed. Main unchanged. Detailed records are in `aura-ai-integration/AI_HANDOVER.md`.

The next Android wake-listener repair and test record were published on the same branch as implementation `1eb7027` and handover `86e2f72`. 58 app/voice tests pass, with a newly signed debug APK verified but not installed. No ADB or live service test was run. `main` remains unchanged; see the linked checkout's handover for APK hash and pending real-device checks.

## Android continuous-listening follow-up — 2026-11-06

Continued on the existing valid Git worktree `aura-ai-integration`, branch `integration/aura-voice-consolidation`; did not create another app or use ADB. Implemented an opt-in listen-while-speaking voice state, TTS echo filtering, stable-partial interruption handling and recoverable microphone error behavior in the branch. App + voice unit reports show 56 tests passing, zero failures/errors/skips across 19 suites. Debug APK built and APK v2 signature verified: package `com.aura.ai` 1.0.0/code 1, SHA-256 `D9607C66F0835DFD73E1F77FA813BA1463A8E5405C46603A8411426E704048FE`, signer SHA-256 `1b9b1ddda2f2df8b0a36c8b479abd809e6ac312cb01b3c59fcc9f375f7a27ef3`. Not installed. No live mic/wake/ASR/TTS/interruption, Ollama/cloud request, or WhatsApp action verified. The root folder itself remains without Git metadata; commit branch code and handover only from the linked integration checkout, and keep backups excluded.

## Wake-to-chat microphone handoff — 2026-11-06

The linked Android branch now prevents `MainActivity` from restarting standby wake listening during a wake-triggered hands-free launch. Two policy tests were added. Full Android/voice verification passed 60 tests with zero failures/errors/skips; debug APK package/signature verified, SHA-256 `9CF7CD5B965D36E964D124877165362C11514B180A8DE957E607E586454B0CB6`. No ADB or live provider/device test; APK not installed. `main` unchanged. Full details are in `aura-ai-integration/AI_HANDOVER.md`.

The wake-handoff implementation and test records are committed on `integration/aura-voice-consolidation` as `cb04a22`. No ADB/device or provider test was performed; the APK remains uninstalled pending reconnect and approval.

The wake-handoff source commit `cb04a22` and handover commit `25e9af6` were pushed successfully to the linked integration branch. Main remains untouched.

## Windows workspace checkout boundary — 2026-11-06

- The existing Windows/web Aura sources are present in `C:\Users\shawn\Desktop\T1000-main`, alongside `package.json`, the Next.js app, and existing feature routes. This folder does not contain `.git` (`Test-Path ..\.git` returned false from the linked Android checkout). `git -C .. rev-parse --show-toplevel` resolves upward to `C:/Users/shawn`, which reports an empty `master` repository and exposes the whole user profile as untracked files; it is not a valid project checkout or safe commit target.
- Per the project continuity rule, no Windows/web source, dependency, cache, or user data was changed. No Windows tests/build were run for this source-control discovery, and no commit was made in the parent folder.
- Android work remains in the valid nested checkout `aura-ai-integration`, branch `integration/aura-voice-consolidation`; latest published code includes `071efd56a11791b3bd4736370f8e52b9675a7c1a` and the on-device wake-recognizer preference. Its APK/tests/device limits are recorded in `aura-ai-integration/AI_HANDOVER.md`.
- Next: continue Android improvements in that linked checkout. Resume Windows/web source changes only after the owner provides or restores the correct existing Git checkout and remote; do not initialize a repository, switch branches in the user profile, or stage its files.

## Windows/web code-level validation — 2026-11-06

- On the existing root Aura web source, ran `pnpm.cmd exec node ./node_modules/typescript/bin/tsc --noEmit --incremental false`; it passed with exit code 0. The first restricted `node --test` attempt was blocked before test execution (`spawn EPERM`); rerunning with permitted process access passed all five existing test files: `desktop-control-policy`, `desktop-window-policy`, `open-file-verification`, `start-menu-app-id`, and `simple-arithmetic` — 21 passed, 0 failed, 0 skipped.
- No source, package, dependency, or database file was changed. No production build, dev server, live desktop action, microphone, speech, or barge-in check was run in this validation pass.
- Root checkout boundary remains: `T1000-main` has no `.git`; Git resolves to `C:/Users/shawn` (empty `master`, no project remote), so these results and notes cannot be safely committed from this folder. No repository was initialized. Android source remains separately committed/published in `aura-ai-integration`.
- Next: preserve this Windows source until its correct checkout/remote is restored. Then continue app-level Windows voice/device integration and run the production build and live PC microphone tests; keep physical Honor tests pending reconnection.

## Android wake-language recovery update — 2026-11-06

- The linked Android integration branch added a fallback from the on-device recognizer to Android's general recognizer when the requested language is reported unsupported/unavailable. Policy test and full app build passed: 74 tests across app/voice, 0 failures/errors/skips; APK `com.aura.ai` v1.0.0/code 1, SHA-256 `4930072AF2184041BD9482DFC67E8B9012347D5B92538DB46F0631C31BB8E3B6`, signer verified. It remains uninstalled; no ADB or Honor test.
- Source commit `8756b1db708a0d7e49d3c067d0ab38333a08d379`, final handover/publication commit `66d56a5e67a8b15899cb170dd078411d7f3b9aa9`, published to `integration/aura-voice-consolidation`. Main unchanged. Honor language-pack support, live voice, cloud/Ollama and WhatsApp remain pending.
- This root Windows/web folder still has no project Git checkout; no source edit or root commit was made.

## Android memory and context recall — 2026-11-06

- Continued the existing Android Aura checkout `aura-ai-integration` on `integration/aura-voice-consolidation`; did not create a second app or use ADB. Implemented bounded lexical memory recall and relevant older conversation-pair context for both chat and task-understanding prompts. No database/schema migration.
- Automated app/voice reports: 81 tests, 0 failures/errors/skips. Debug APK package `com.aura.ai` v1.0.0/code 1; SHA-256 `9D46DEB9542FE2F200BDA0DDE98B7875B0F1106834D565FBE8808D0F699F56E5` (see linked handover for canonical full value; not installed). APK signature verified. No phone, microphone, TTS, live Ollama/cloud, or WhatsApp acceptance test was possible while Honor was disconnected.
- Source commit `13b64ed0d788be2881e8375f798fc999b715e45b` and handover record `b396baf3df81a92d9194b82b6013a8fdfdd924ad` are published to `integration/aura-voice-consolidation`; `main` unchanged. The only untracked item is pre-existing `device-backups/`, excluded from commits.
- The Windows/web root checkout is still not a valid Git repository; no Windows/web source was modified. Detailed Android record: `aura-ai-integration/AI_HANDOVER.md`. Phone acceptance remains pending reconnection.


## Offline quick answers — 2026-11-06

- On the existing Android Aura checkout, added local deterministic answers for common current-time questions alongside arithmetic. Those exact supported questions can pass the chat UI without a configured model; other requests continue to use cloud-first/Ollama routing. Added deterministic tests.
- Android app and voice library reports: 86 tests, no failures/errors/skips. Fresh debug APK built, signature verified; `com.aura.ai` v1.0.0/code 1, SHA-256 `D9F08E1338CE993E75F6A7014F5DFA0F1D978DF88595985CEC9A4A320FAF0713`. Not installed. No phone voice, TTS, wake, interruption, or live backend tests were possible because the Honor is disconnected.
- Source `bfe0f2ef81da6205f706e487684f9fd2a38730b2` and publication handover `97baa3e4f5b9a148ff2e19e80bd48ad0ba3435b6` are pushed to `integration/aura-voice-consolidation`; `main` unchanged. Detailed record is in `aura-ai-integration/AI_HANDOVER.md`.

## Persistent Android voice tuning — 2026-11-06

- The existing Aura Android Settings now exposes bounded pitch and speaking-rate tuning for Android voices and saves values through its existing voice-preference store. It keeps the exact selected voice ID. Cloud voice providers retain their own prosody controls; pitch changes do not create an Austrian accent.
- Full app/voice test reports: 88 tests, zero failures/errors/skips. Fresh debug APK package `com.aura.ai` v1.0.0/code 1, SHA-256 `34770A6C4FB123D9034983CB7FCCEF561C058A84FD28C1EA79C7A74F98DBE5C2`; signature verified. Not installed. Honor disconnected; no Settings interaction, playback, voice identity/accent, continuous conversation, interruption, or live Ollama/cloud/WhatsApp result claimed.
- Source commit `af603cf83fe379e275681b4676b8c298505b39e5` and publication record `be455a66ccaa5b24b972a88b8ec4423ccf792028` are pushed on `integration/aura-voice-consolidation`; `main` unchanged. Details: `aura-ai-integration/AI_HANDOVER.md`.

## Wake listening recovery — 2026-11-06

- On the existing Android integration branch, normal speech timeouts/no-match now restart listening after 800 ms and clear the error counter; actual recognizer failures still use capped exponential backoff. This addresses long wake-listening gaps after quiet periods.
- Automated verification: 78 app + 12 voice tests, 90 total across 31 suites, zero failures/errors/skips. Fresh signed APK `com.aura.ai` v1.0.0/code 1, SHA-256 `C1BD74A4DAC4C51814409C1D16D3206DDE35310AE8EF90B4D742CE229F4EDBB6`. Not installed; Honor disconnected, no real wake/audio/provider tests.
- Source `abf83a815d7311d153fbf3eb4e347e7394f0585c` and handover `f7107c36ab7bcb4a3fabbb05fe0ad5e4b05a2b00` are pushed to `integration/aura-voice-consolidation`; `main` unchanged. Detailed record: `aura-ai-integration/AI_HANDOVER.md`.

## PC hands-free regression discovered — 2026-11-12

- Re-read the root handover/status before checking the Windows web app. No PC source was changed.
- pnpm.cmd typecheck: passed.
- Existing Node test run (11 files): 42 tests total, 41 pass, 1 fail. Failing case tools/hands-free-policy.test.mjs:34, keeps one-word interruptions and unrelated speech available; isLikelySpeechEcho("I'm on it.", "it") returned true, expected false. This is a concrete PC interruption-policy defect or test-policy mismatch requiring correction.
- Root folder T1000-main still has no valid repository checkout/remote; Git resolves to the profile-level empty master. The root project's instructions require preserving source until its correct checkout is restored, so no patch was applied.
- Android work continued separately in the existing integration checkout. See aura-ai-integration/AI_HANDOVER.md for the local barge-in policy regression, tests, APK identity and pending Honor test.
- Next: restore the Windows app's correct Git checkout before changing PC code; reconnect Honor and approve the exact Android build before in-place update/testing. No production deployment, app reset, or main-branch update occurred.

## Honor reconnect and approved APK install — 2026-11-12

- Owner replied “try again”; ADB discovery succeeded without requiring the one-time pairing code. Connected Honor serial: `adb-AYAV6R3707021141-9Vd6ZA._adb-tls-connect._tcp` (product CRT-NX1, device HNCRT-M2).
- Before update, backed up existing `com.aura.ai` private data to `device-backups/com.aura.ai-preupdate-20261112-A569AFF2.tar` (SHA-256 `5C34F6A38FB9EA78844A9E8078269D59FA6264D465BAE83BDC72C0DBC02581A2`). Archive includes databases, DataStore preferences and voice/settings preferences. No app data was cleared.
- Pre-install package and signing certificate were verified compatible. Installed the explicitly approved APK in place with `adb install -r`; result: `Success`. No uninstall, reset, or action on `com.aura.ai.debug`.
- Post-install package remains `com.aura.ai`, version `1.0.0` / code `1`; installed base APK SHA-256 is `A569AFF2DE044B74520351EB4D9D485156346BF36C301FFDD8D6909EF812D022`, matching the approved build. Signer remains the original `1b9b1ddda2f2df8b0a36c8b479abd809e6ac312cb01b3c59fcc9f375f7a27ef3`.
- Existing databases and preferences remain present; Aura launched successfully. Android reports microphone permission allowed while foreground and the app process is running. This confirms launch/mic availability only; it does not prove the wake phrase or speech pipeline works.
- Awaiting owner-reported real-device test for “Yo, yo, yo, what is five plus five?”; transcript, spoken answer, multi-turn flow, interruption, voice identity, and Ollama/cloud routing are not yet verified in this session.
- Repo state: `integration/aura-voice-consolidation`, local HEAD `d5d0fe92ca890c964685403aee0fcafd3fe30fd6`, dirty and four commits behind tracking ref. Git metadata is protected; no local commit/push attempted. `main` unchanged. Existing source edits and backup files preserved.
- Next: obtain the exact transcript and spoken result from the live test; if wrong or silent, capture logs/transcript diagnostics before changing code. Keep further device changes on the same app/package and preserve the backup.

## Follow-up connectivity check — 2026-11-12

- Honor remains visible over Wireless debugging and `com.aura.ai/.MainActivity` is the foreground activity.
- From the PC, a TCP probe to `192.168.8.18:11434` briefly succeeded; the subsequent Ollama `/api/tags` HTTP request was refused (`WinError 10061`). Treat Ollama as unavailable/intermittent at this check. No model generation request was sent and no service/firewall settings were changed.
- The owner’s live “Yo, yo, yo, what is five plus five?” result is still pending. This check does not verify phone-to-PC reachability, Qwen inference, or voice response.

## Owner voice retest and backend recheck — 2026-11-12

- Owner reported saying “Yo, yo, yo, what is five plus five?” and hearing “I'm on it,” followed by “I'm not sure what you're asking.” This is a failed conversational result; do not mark wake-to-answer as passing.
- Package attribution is uncertain: immediately after the report, ADB showed `com.aura.ai.debug/.MainActivity` in the foreground. Android audio and `WakeWordService` log lines also name `com.aura.ai.debug`. Therefore this spoken result cannot be attributed to the newly installed original `com.aura.ai` APK. The separate debug app was not modified or reinstalled.
- Latest PC Ollama check recovered: `http://127.0.0.1:11434/api/tags` and `http://192.168.8.18:11434/api/tags` both returned `qwen3:1.7b` and `qwen3:4b-q4_K_M`. `ollama list` also succeeded. No inference/generation request was sent; this proves PC API/model discovery only, not Honor-to-PC inference or Aura fallback.
- ADB confirms the Honor remains connected. No code changed and no automated tests were run in this follow-up. The prior APK install/backup and 114-test/build verification remain documented separately.
- Branch: `integration/aura-voice-consolidation`, local HEAD `d5d0fe92ca890c964685403aee0fcafd3fe30fd6`; source tree dirty, four commits behind its tracking ref, local Git metadata protected. No source commit or main merge. Existing app data backup remains preserved.
- Next: test from the original `com.aura.ai` app specifically (not `com.aura.ai.debug`), capture its visible wake/recognized transcript and answer, then verify one follow-up. If that app also says “I'm on it” then fails, use its package-filtered logs and captured transcript to trace the model request and acknowledgement path. Separately test Honor-to-PC reachability without starting a model generation until requested.

## Isolated original-app retest setup and Honor-to-Ollama network check — 2026-11-12

- Owner reported the transcript showed only “what is.” Before isolation, ADB showed `com.aura.ai.debug` foreground and both `com.aura.ai.debug/.voice.WakeWordService` and original `com.aura.ai/.voice.WakeWordService` active. The speech result while both were active is not a valid single-app acceptance test.
- Temporarily force-stopped only the debug app process to release its competing microphone listener; no uninstall or data clear. Then launched the original app. Verified `com.aura.ai/.MainActivity` is foreground, original `WakeWordService` remains active, and no debug app process or debug wake service remains.
- Verified Honor-to-PC Ollama HTTP reachability from the device itself: Android `/system/bin/curl` fetched `http://192.168.8.18:11434/api/tags` successfully. It returned `qwen3:1.7b` and `qwen3:4b-q4_K_M`. ICMP ping got no reply, but HTTP works. This proves API/model discovery from Honor; no inference was generated and the app’s request/model selection is not yet verified.
- The isolated original-app wake/answer retest is pending owner response. No code changed and no automated tests ran during this check.
- Next: collect the exact transcript and spoken answer from the original app while it is the only listener; if the transcript remains clipped, capture its diagnostic line and package-filtered recognizer/network logs before adjusting recognition behavior. Test one Qwen generation through Aura only after the owner reports this voice check.

## App identity correction — 2026-11-12

The original Aura and T1000 package identities were previously reversed in this session. This entry supersedes those statements.

- Honor metadata and installed APK labels: `com.aura.ai.debug` is “Aura AI” (the owner's original Terminator-skull app); `com.aura.ai` is “T1000.” Root `android/app` confirms `applicationId = com.aura.ai` with debug suffix `.debug` and label “Aura AI.”
- GitHub `ferreiraeshawn8209-app/aura-ai` branch `integration/aura-voice-consolidation` has no `android/app` directory. Its `app/build.gradle.kts` builds `com.aura.ai` and its UI strings label it T1000. That branch is not the original Aura target. Recent locale-fallback code on that branch applies only to T1000 and does not fix original Aura.
- Selected app: original Aura (`com.aura.ai.debug`). T1000 (`com.aura.ai`) is disabled for Android user 0. Aura is enabled and was launched. Neither app was uninstalled and neither data store was cleared. Backup of Aura private data: `aura-ai-integration/device-backups/com.aura.ai.debug-original-aura-before-isolation-20261112.tar`, 14,136,320 bytes, SHA-256 `5DA4C808F9AD33CC627461980161E7EB6ADF867D5B5B0136617B3171A1C7FF04`. Prior T1000 data and APK backups remain preserved.
- T1000 APK SHA `8402932206749EAC09C0EDA6F92268E4004F633C35D4189EF104F315D7FAC3BE` was installed in `com.aura.ai` after explicit exact-hash approval, then T1000 was disabled per owner request. It did not update Aura.
- The GitHub integration branch has source commits `10414666cc2473eaafdc7df8118be4becc1cb865`, `21e69a85b7f980d19c6d30d0929598a724a7ef64`, `3365106a11f87449307806f4fcf8473f97910ffb`, `49e5e272fdefee701591bf11f765594d84271ab1`; handover correction commits: `a9067f82e0c4f068560ae2979f79f31b5034a930`, `d8ad999fc8d6d9a1d51cd192b3a18eaed5e0f35a`, `8890d7832bfe1a39f44f5711f55d8ca6b05d19a9`, `66c89ef985b72be9d6ae3799a6c110e063a7d989`. These are T1000 branch changes only; `main` unchanged.
- Root `T1000-main` has no valid project Git checkout or remote (`git` resolves to the profile-level empty `master`). Per `AGENTS.md`, original Aura source under `android/app` was left unchanged. Before coding original Aura, restore/identify its proper Git checkout and remote; do not use the T1000 branch APK as an Aura update.
- Original Aura voice test is not yet verified. No claim is made that wake phrase, transcript, spoken answer, Ollama/cloud routing, or interruptions now work on original Aura.

## App selection and duplicate-app removal — 2026-11-12

- Decision: continue with the owner's original Terminator-skull **Aura** only. The package is `com.aura.ai.debug`; the mistaken second app was **T1000** (`com.aura.ai`). Earlier builds from the nested GitHub integration branch targeted T1000 because that branch's application label and package differed from the original Aura.
- Device action: before removal, preserved T1000 user data at `aura-ai-integration/device-backups/com.aura.ai-preupdate-20261112-BA1F.tar` (1,036,288 bytes; SHA-256 `2A30FFC8E80FB427916F849C131E3BFAE38F1926E2FF358CEB172B8EDAC29808`). Then uninstalled only `com.aura.ai` at the owner's explicit request. No data was cleared from Aura; its prior backup remains available. No new APK was installed.
- Device verification: ADB listed only `package:com.aura.ai.debug`; launching it succeeded and `topResumedActivity` confirmed `com.aura.ai.debug/com.aura.ai.MainActivity` in front.
- Files changed: `AI_HANDOVER.md`, `PROJECT_STATUS.md` only. No application source, settings, database, or APK changed.
- Tests/checks: package identity/state check passed; T1000 archive existence, listing, and SHA-256 check passed; original Aura launch/foreground check passed. Voice, wake, ASR, TTS, Ollama, cloud fallback, and interruption tests were not run in this task.
- Git: no valid project Git checkout/remote exists at `C:\Users\shawn\Desktop\T1000-main`; Git resolves to `C:\Users\shawn` with no remote. No verifiable branch or commit; docs remain local and uncommitted.
- Remaining: the original Aura is the sole installed Aura/T1000 app. Continue source work only after restoring/identifying the original Aura Git checkout and reading its handover/status. Next phone check should test Aura alone and capture the exact transcript and spoken answer; do not attribute the previous T1000 results to Aura.

## Source-of-truth search after removing duplicate app — 2026-11-12

- Checked all connected GitHub accounts for Aura repositories. `ferreiraeshawn8209-app/aura-ai` (including `integration/aura-voice-consolidation`) and `spokdot777-dot/aura-ai` both use app name “T1000” and application ID `com.aura.ai`; fetched manifests/strings confirm they are not the owner's original Terminator-skull Aura checkout. The valid nested clone at `aura-ai-integration` has remote `https://github.com/ferreiraeshawn8209-app/aura-ai`, branch `integration/aura-voice-consolidation`, HEAD `d5d0fe9`, and is therefore T1000 source.
- The local root `android/app` source is the likely Aura variant: its Gradle config sets base application ID `com.aura.ai`, debug suffix `.debug`, and label “Aura AI”; the installed original package is `com.aura.ai.debug`. This folder is not inside a valid project Git checkout. `git -C C:\Users\shawn\Desktop\T1000-main rev-parse --show-toplevel` resolves incorrectly to `C:\Users\shawn`; there is no project remote. Per repository instructions, source files were left unchanged.
- Additional local `C:\Users\shawn\AndroidStudioProjects\audio` is a generic Java audio sample (`com.example.audio`), not Aura.
- Files changed: `AI_HANDOVER.md` and `PROJECT_STATUS.md` only. No application code, source history, build, or APK changed.
- Verification: GitHub branch/file reads verified T1000 package/name on both accessible Aura-named repositories; local Gradle identity and installed package identity were reviewed. No tests or build were run.
- Current device state remains: only original Aura (`com.aura.ai.debug`) installed among the two apps; T1000 data archive retained. Voice behavior remains unverified.
- Blocker/next step: identify the original Aura source repository URL/branch or restore its actual Git checkout/remote. Do not develop from the T1000 branch under the Aura name.

## Local source provenance follow-up — 2026-11-12

- Continued searching local clones. `Aura-Voice-Subsystem-review` is a valid clone of `ferreiraeshawn8209-app/Aura-Voice-Subsystem` on `main`, but it is a voice/demo subsystem, not the original full Aura app. `Documents\gitapp` contains unrelated web project files and no valid Git root. `AndroidStudioProjects\audio` is a generic `com.example.audio` sample. Local backup folders contain T1000 code snapshots and APKs, not a verifiable original Aura Git checkout.
- The only plausible local Android source is `android/app`; it emits the Aura-labeled debug identity (`com.aura.ai.debug`) but its entry point/UI classes are still named `T1000App`/`T1000Theme`. Its complete provenance relative to the installed skull UI has not been established. No source edits or builds were made.
- Current authoritative phone state remains one installed Aura package, `com.aura.ai.debug`, and the original main activity was last confirmed foreground. The duplicate T1000 package is removed; its backup archive remains.
- Files changed: `AI_HANDOVER.md`, `PROJECT_STATUS.md` only. No source, APK, app settings, or database was modified.
- Next: get the actual original Aura repository/branch or restore its `.git` metadata. Once verified, read its `AGENTS.md`, `AI_HANDOVER.md`, and `PROJECT_STATUS.md`, then resume voice/backend implementation and tests there.

## Installed Aura APK provenance comparison — 2026-11-12

- Pulled a read-only copy of the installed Aura base APK to `device-backups/current-aura-installed-20261112.apk`, 105,428,329 bytes, SHA-256 `71E67A0401169347EED51739C15C9A56BB6EAFA6E347E7B57B5B6903DC0DB0E8`. `aapt` reports package `com.aura.ai.debug`, label `Aura AI`, version `1.0.0`; `apksigner verify` passes with signer SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`.
- Existing local debug build `android/app/build/outputs/apk/debug/app-debug.apk` is 105,444,713 bytes, SHA-256 `05B3ACF5C8681B0752F81B2E0EE684932F634F28E4CB805F422ECB4C53100DFC`; it has the same package ID and signing certificate and passes APK signature verification. This demonstrates update compatibility, but does not by itself prove source equivalence to the installed app. No installation was performed.
- GitHub history confirms repository `ferreiraeshawn8209-app/aura-ai` had app name `AURA AI` before commit `e8221ccb39` (“Rename visible identity to T1000 and add wake phrase”, 2026-09-25); its early code at `ab5dfa8926` still built package `com.aura.ai`. Current remote branches inspected use `com.aura.ai` and omit the local `.debug` suffix. The `com.aura.ai` test APK icon resource is a starburst; it is distinct from the installed Aura APK's launcher resource. Treating current remote code as a direct replacement would risk changing identity/artwork and creating another install.
- The local `android/app` code remains the strongest candidate because it builds the installed package/signing identity, but its Git/source provenance is still missing and its UI classes carry T1000 names. It remains unmodified under the repo-continuity rule.
- New local artifact: `device-backups/current-aura-installed-20261112.apk` (copied from the phone for identity/signature comparison; preserved).
- Tests: APK metadata and signature verification passed for the installed copy and local debug build; no source build, installation, or live voice test was performed this check.
- Next: restore/identify the original Aura Git checkout, or obtain explicit owner direction to revise the no-Git source-preservation rule before editing the local candidate.

## Original Aura live microphone and Ollama diagnostic — 2026-11-12

- Current device recheck: Honor connected over ADB; only `com.aura.ai.debug` is installed among Aura/T1000 IDs. `WakeWordService` is running with `ACTION_RESUME`. Android `RECORD_AUDIO` app-op is allowed and running; AudioService reports a `VOICE_RECOGNITION` capture for `com.aura.ai.debug`, not silenced, with Android Acoustic Echo Canceler. A quiet ongoing foreground-service notification exists (no notification sound/default sound). These verify service/mic ownership at the observation time, not that spoken words are transcribed correctly. Aura was not the top activity during this check.
- Network check: Honor successfully fetched `http://192.168.8.18:11434/api/tags`; PC loopback and LAN URLs both returned `qwen3:1.7b` and `qwen3:4b-q4_K_M`.
- Direct Ollama test on PC: a request capped at 24 output tokens with default Qwen thinking returned an empty `response`, populated `thinking`, and `done_reason=length` after 43.0s (38.0s model load). A second request with `think=false`, 64 output tokens and 30s keep-alive returned `10` in 21.9s (20.2s model load; 0.27s evaluation). This confirms Qwen inference when thinking is disabled but also shows cold-load delay. It does not test Aura's own request route.
- Static source observation only: local unversioned `android/app/.../OllamaRepository.kt` already sets `think=false` for Qwen3 models and the default request timeout in local SettingsRepository is 120s. The source is not proven identical to installed DEX; do not claim this is the installed behavior.
- App logcat did not yield a user speech transcript or a confirmed model request during this check. No live spoken prompt was made and no end-to-end voice test passed.
- Files changed: `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, `NEXT_STEPS.md`, plus preserved APK copy `device-backups/current-aura-installed-20261112.apk` from the previous comparison. No code, settings, or phone data changed; no APK installed.
- Git: root remains without valid project history/remote. No branch or commit is verifiable; local docs and APK copy are uncommitted.
- Next: obtain the original Aura checkout or explicit authorization to edit the unversioned `android/app`; then verify the built APK against existing package/signing identity, run automated tests, and do a user-observed end-to-end `Yo, yo, yo` test with transcript, answer, interruption, and repeat turn. Keep app/voice test evidence separate from the direct Ollama API check.

## Confirmed Honor app inventory — 2026-11-12

- Owner asked to keep the original Terminator-skull Aura and remove the separate T1000 app.
- ADB third-party package inventory found `com.aura.ai.debug` (Aura AI) and no separate `com.aura.ai` T1000 package. `cmd package resolve-activity --brief com.aura.ai.debug` resolves to `com.aura.ai.debug/com.aura.ai.MainActivity`; version remains `1.0.0`, version code 1. No uninstall or app-data action was needed or performed.
- At this check, Zoho Mail—not Aura or T1000—was the foreground activity. This confirms installed package inventory, not which app had been previously launched.
- No source, APK, user settings, conversations, or databases changed. No build or voice test was run.
- Continue using the installed original package `com.aura.ai.debug` and source candidate `C:\Users\shawn\Desktop\T1000-main\android\app`; do not build or open the separate T1000 package/repository as the phone app.
- Git status is not project-scoped: the workspace has no `.git` directory, and `git -C . rev-parse --show-toplevel` resolves to `C:/Users/shawn`. Nothing was staged or committed. Owner's authorization to establish local project history remains recorded; next safe step is to establish a nested project repository only after reviewing ignore coverage and keeping personal/device backups out of Git.

## App Builder local Ollama repair and Honor update — 2026-11-12

- Scope: repaired the existing Android Aura App Builder in `android/app`; no second app was created. The owner explicitly authorized direct source edits and installing this APK. Pre-edit source archive: `backups/original-aura-before-edits-20261112-040223.zip`, SHA-256 `68B13155236C2ACFCDCA9F0D865A0AF1134A448BA83C49FBE133C71E9E5D97E6`.
- Diagnosis: `AppBuilderRepository.generate()` passed general settings to `ProviderChatRouter`. With `automaticProviderFallback=true`, a local error could route to `OLLAMA_CLOUD` (`https://ollama.com/api/chat`) and potentially yield HTTP 402. The historical 402 request was not captured; the code path capable of causing it is confirmed, but that specific request was not reproduced.
- Code: local Ollama builds now force automatic provider fallback off; an explicitly selected cloud provider remains selected. Builder status calls Ollama `/api/tags`, checks the selected model, and displays provider, local/cloud mode, model, endpoint and diagnostic detail. Generation is prevented when the selected backend is not ready. Builder text now uses Aura branding. Existing preview/storage/export code was retained. No saved endpoint, model, provider, credentials, database or generated app was changed.
- Files changed: `android/app/src/main/java/com/aura/ai/builder/AppBuilderRepository.kt`, `android/app/src/main/java/com/aura/ai/ui/builder/AppBuilderViewModel.kt`, `android/app/src/main/java/com/aura/ai/ui/builder/AppBuilderScreen.kt`, new `android/app/src/test/java/com/aura/ai/builder/AppBuilderProviderPolicyTest.kt`, and `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `NEXT_STEPS.md`, `VOICE_TESTS.md`.
- PC local-model evidence: `ollama --version` = `0.40.13`; `ollama list` and `ollama ps` showed `qwen3:1.7b` and `qwen3:4b-q4_K_M`. `/api/tags` succeeded at `http://127.0.0.1:11434` and `http://192.168.8.18:11434`. A direct local `/api/chat` request to `qwen3:4b-q4_K_M` returned `LOCAL_AURA_BUILDER_OK` (HTTP 200, 21.9 seconds). This proves PC-local inference only; it does not prove Android Builder generation. No cloud request/credit, model download, firewall change or public exposure was used.
- Tests/build: initial focused run failed because the test passed a hosted-provider map while modeling the router's fallback-disabled path. The test setup was corrected; focused policy tests passed 2/2. Full `:app:testDebugUnitTest` passed 735/735 (169 suites; 0 failures, 0 errors, 0 skipped). `:app:assembleDebug` succeeded. APK is `com.aura.ai.debug`, version `1.0.0` / code 1, SHA-256 `AD96184130B53C1241B16B4A38DE0BAEC4498243876DA4DE294BFA8C79951BE6`.
- Before install, current private app data was backed up to `aura-ai-integration/device-backups/com.aura.ai.debug-pre-AppBuilder-install-20261112-053332.tar` (14,148,608 bytes; SHA-256 `4EB16096306343C02D1DBB12A56FD7AB0097F4402A561A039F8294729B8053F5`). Pre-install APK pull SHA-256: `71E67A0401169347EED51739C15C9A56BB6EAFA6E347E7B57B5B6903DC0DB0E8`. `apksigner` verified candidate and installed copy signer SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`. `adb install -r` succeeded without uninstall/reset. After installation, the APK pulled from the phone exactly matched the build SHA-256 `AD96184130B53C1241B16B4A38DE0BAEC4498243876DA4DE294BFA8C79951BE6`; package/version and Aura MainActivity were verified. Only `com.aura.ai.debug` is installed among the Aura/T1000 package IDs. The existing database plus WAL/SHM and all three prior `files/built_apps/aura-app-*.html` files remained present.
- Honor follow-up: after the owner unlocked it, the Builder card displayed `Connected to the local Ollama model.` and the build status identified `Local Ollama (qwen3:4b-q4_K_M)`. The existing prompt field contained the long Talk Producer AI specification; it was not edited or submitted by this agent. The screen showed `Building…`, but no new `files/built_apps` file appeared. At the next read-only check, `com.camerasideas.trimmer` was foreground, so no more UI actions were taken. Phone-side local connection is verified; completed generation/preview/export is not. The exact historical HTTP 402 was not reproduced and no hosted request was made. Windows/web still has no App Builder implementation (its existing sidebar notice remains). No voice/wake/interruption tests were part of this task.
- Git: active local branch `codex/aura-original`, baseline `520d8d8`; source/test commit `a85259e` (`Fix Aura Builder local Ollama routing`). No remote exists, so nothing was pushed. A docs-only follow-up records the installed APK hash; the unrelated pre-existing nested change at `learning-workbench/candidates/guard-smoke-01` remains unstaged.
- Next: when the owner returns to Aura Builder, first check whether the existing long request completed or failed. Do not replace its prompt without approval. Then run a short harmless local-only generation and verify preview, stored HTML and export. If the selected endpoint/model is unreachable, report the diagnostic and ask before changing settings. Keep using package `com.aura.ai.debug`, never T1000.

## App Builder timeout guard and approved Aura update — 2026-11-12

- Owner authorized installing the APK. The existing Builder request was already finished with `The model request timed out after 381s`; the phone showed Local Ollama connected and selected `qwen3:4b-q4_K_M`. The request was a very large Talk Producer AI specification. It had not created a new HTML file; the three earlier generated HTML files remained unchanged. No new request was sent with the old APK, and the saved prompt/settings were not edited.
- Diagnosis: `AppBuilderRepository.generate()` passed no `maxOutputTokens` to the router. The response character ceiling was 350,000, so local inference could continue toward a huge response until the user's roughly 360-second request timeout. This was a local timeout, not a reproduced HTTP 402. The local build policy still disables automatic cloud fallback.
- Change: capped Builder responses at 3,072 output tokens and 60,000 characters to bound prototype generation time and memory. This does not guarantee a full app from an oversized DAW specification; that exact request must be retried before judging the cap, and it may still need to be broken into smaller requirements with the owner's approval.
- Files changed: `android/app/src/main/java/com/aura/ai/builder/AppBuilderRepository.kt`, `android/app/src/test/java/com/aura/ai/builder/AppBuilderProviderPolicyTest.kt`, `AI_HANDOVER.md`, `PROJECT_STATUS.md`, and `NEXT_STEPS.md`.
- Automated checks: `:app:testDebugUnitTest --tests com.aura.ai.builder.AppBuilderProviderPolicyTest` passed (3 tests, 0 failures); `:app:assembleDebug` passed. The clean Gradle run completed in 19m49s. Existing Android Gradle/Kotlin deprecation warnings remain.
- APK: `android/app/build/outputs/apk/debug/app-debug.apk`, SHA-256 `2C1EB3B15E6752DA95F1DD875AA68430AA7FEF1100B8DE70C12F54C672C97BFC`; `aapt` confirms `com.aura.ai.debug`, version `1.0.0` code 1; `apksigner` verified and signer SHA-256 matches installed Aura: `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`.
- Before install, backed up all Aura private app data to `aura-ai-integration/device-backups/com.aura.ai.debug-pre-builder-budget-20261112.tar` (14,175,232 bytes; SHA-256 `65ADA2145770E6B02E9F437B919A963C4FA9417DFE598FB9F4115757E849D86C`). `adb install -r` succeeded with no uninstall or data clear. Pulled installed APK SHA-256 exactly matches build SHA-256. Package version and update timestamp verified; Room database/WAL/SHM and all three previous HTML apps are still present.
- Device generation after the cap is **pending**: after install the phone is in Chrome, and the owner said they will check Aura Builder. No new prompt was submitted, no generated output/preview/export was confirmed, and no cloud API was called. The owner must verify the saved request or approve a harmless short sample; do not overwrite the existing prompt. Voice/wake/interruption behavior was not tested.
- Git: local branch `codex/aura-original`; source/test and handover commit `30b39d5` (`Bound Aura Builder local generation output`). No remote/push; existing unrelated nested worktree state remains unstaged.
- Next: after the owner reports the Builder is open, verify the build status and resulting preview/file using the saved prompt only if they explicitly press Build. If output fails or truncates at the cap, report that and ask before replacing/simplifying the saved prompt. Confirm export only after an HTML app is created.

## Builder timeout and transcript-fragment follow-up — 2026-11-12

- Owner reported that app builds keep timing out. The prior on-device Talk Producer request had timed out locally after 381 seconds on `qwen3:4b-q4_K_M`; no HTML file was created and no cloud request was made. The saved prompt/settings were preserved.
- Builder change: reduced the one-request output budget from 3,072 tokens / 60,000 characters to 1,024 tokens / 20,000 characters and capped the request timeout at 180 seconds (never extends the configured timeout). The prompt now prioritizes a compact working first slice. Timeout copy suggests narrowing a large spec to one screen/core flow and states that local Ollama remains selected. Local builds still disable provider fallback. This bounds work and should fail sooner; it does not prove a large DAW can be completed in one request.
- Voice change carried from the active repair: reject incomplete recognizer fragments such as `what is`, `what is five plus`, and `open the`, while retaining complete short commands; keep the accepted transcript visible while Aura processes/responds, and clear it only when a fresh capture begins.
- Files changed: `android/app/src/main/java/com/aura/ai/builder/AppBuilderRepository.kt`, `android/app/src/main/java/com/aura/ai/ui/builder/AppBuilderViewModel.kt`, `android/app/src/main/java/com/aura/ai/voice/HandsFreeTranscriptMerger.kt`, `android/app/src/main/java/com/aura/ai/voice/WakeWordService.kt`, `android/app/src/test/java/com/aura/ai/builder/AppBuilderProviderPolicyTest.kt`, `android/app/src/test/java/com/aura/ai/voice/HandsFreeTranscriptMergerTest.kt`, plus `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `NEXT_STEPS.md`, and `VOICE_TESTS.md`.
- Build diagnosis: the first combined Gradle run failed in `:app:kspDebugKotlin` with `java.io.StreamCorruptedException: invalid type code: 00` from Kotlin's serialized classpath snapshot reader. Skipping KSP then failed because Hilt aggregation requires the KSP task. Running `:app:kspDebugKotlin` with `--project-prop=ksp.incremental=false` regenerated KSP outputs successfully without clearing build directories. The subsequent combined focused-test/APK run passed: `:app:testDebugUnitTest --tests com.aura.ai.builder.AppBuilderProviderPolicyTest --tests com.aura.ai.voice.HandsFreeTranscriptMergerTest --tests com.aura.ai.voice.state.VoiceStateManagerTest :app:assembleDebug --project-prop=ksp.incremental=false --no-configuration-cache --no-daemon --max-workers=1`; 27 tests, 0 failures/errors/skips; `BUILD SUCCESSFUL` in 9m48s. KSP was up-to-date in that final run.
- Fresh APK: `android/app/build/outputs/apk/debug/app-debug.apk`, package `com.aura.ai.debug`, version `1.0.0` code 1, size 105,924,975 bytes, SHA-256 `410F51356E8F7C6CC03DF246C3E9E7EAAD9D887676F5D46E4E2DDBFC51F5ED24`. `apksigner verify --print-certs` passed; signer SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`, matching the previously installed original Aura signer.
- Live local-service check: PC `http://127.0.0.1:11434/api/tags` returned `qwen3:1.7b` and `qwen3:4b-q4_K_M`. This is health/model-discovery evidence only; no inference request was made in this turn. No HTTP 402 was reproduced.
- Not verified: the fresh APK has not been installed; Builder generation/preview/export on Honor using the new 1,024-token cap remains untested. No voice or real-device acceptance test was run. Ask owner approval for this exact APK before installing; back up app data first and preserve package/signature. Do not alter the existing large prompt or submit it without the owner's choice.
- Git: current local branch `codex/aura-original`, HEAD `471ef9d`; no remote is configured, so these changes/docs cannot be pushed and were not committed. Existing unrelated nested worktree change `learning-workbench/candidates/guard-smoke-01` remains untouched.
- Next: obtain approval to back up/install this exact APK, then test a harmless short Builder request locally and confirm a new HTML file, preview, and export without changing the saved long prompt. If the short request still times out, capture the on-device diagnostic before changing limits again. Separately resume the pending original-Aura voice acceptance from `VOICE_TESTS.md`.

## Local Qwen timing measurement and Builder budget adjustment — 2026-11-12

- A direct local-only POST to PC Ollama model `qwen3:4b-q4_K_M` generated a compact counter HTML response. Cold total was 71.9s (842 response characters); a warm follow-up returned a complete 801-character document with 229 output tokens in 51.7s of model evaluation (0s model-load time, 3.2s prompt evaluation). These are raw local-model checks, not Aura Builder workflow evidence.
- Based on the measured ~4.4 output tokens/s, the Builder's 1,024-token cap could still exceed the 180s deadline. Tightened the cap to 512 tokens / 10,000 characters; Builder now applies at least 150s and at most 180s even if general chat timeout is lower/higher. Added full-document validation for both an HTML opening and `</html>`; cut-off output is rejected and not written as a saved app. Local model selection and no-cloud-fallback behavior are unchanged.
- Updated `AppBuilderProviderPolicyTest` to cover the new budget, minimum/maximum timeout, complete fenced HTML, and truncated HTML rejection. Final focused run passed 29 tests: Builder policy 6/6, transcript merger 19/19, voice state 4/4; 0 failures/errors/skips. Fresh `:app:assembleDebug` passed in 9m27s with `--project-prop=ksp.incremental=false`.
- Final APK supersedes the prior candidate: `android/app/build/outputs/apk/debug/app-debug.apk`, package `com.aura.ai.debug`, label `Aura AI`, version `1.0.0` code 1, 105,924,975 bytes, SHA-256 `CC15E20CDD0A8462F9438D4F5A9C52AC3DC0BFFB19D95A258660FBA3F671EC44`. `apksigner verify --print-certs` passed; certificate SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b` matches the previously installed Aura signer.
- The Honor install/Builder workflow remains pending owner approval for this exact APK. No app-data backup/install was performed this turn, no saved prompt was submitted, and no HTML file was created in Aura's storage. No HTTP 402 or paid-cloud request occurred.
- Files changed remain the source/tests/docs listed in the preceding entry. Git remains branch `codex/aura-original`, HEAD `471ef9d`, no remote; files are uncommitted. The unrelated nested worktree change remains untouched.
- Next: after approval, back up app data, install only this exact package/signature with update semantics, then run a short harmless Builder request and verify file creation, preview, and export. Keep the Talk Producer prompt unchanged; test it only at the owner's direction. Record measured Builder elapsed time and whether HTML completeness validation passes.
- Latest read-only device check: `adb devices -l` returned no attached devices. Exact-build install approval is still pending. No backup, install, launch, or phone data access was performed.
- Honor subsequently reconnected over Wireless debugging (`CRT-NX1`). Read-only package inventory shows only `com.aura.ai.debug` among the Aura/T1000 IDs, version `1.0.0`, last updated `2026-11-12 06:40:14`. Candidate APK hash remains `CC15E20C…F671EC44`; it is not installed. No launch, data backup/copy, UI tap, or installation was performed. Exact-build approval remains pending.

## Approved CC15 APK install and Builder status check — 2026-11-12

- Owner approved installing exact APK SHA-256 `CC15E20CDD0A8462F9438D4F5A9C52AC3DC0BFFB19D95A258660FBA3F671EC44` after backing up Aura data.
- Before installation, pulled the installed Aura APK to `aura-ai-integration/device-backups/com.aura.ai.debug-installed-before-CC15-20261112.apk`; SHA-256 `2C1EB3B15E6752DA95F1DD875AA68430AA7FEF1100B8DE70C12F54C672C97BFC`, package `com.aura.ai.debug`, label `Aura AI`, v1.0.0. `apksigner` verified its signer SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`, matching the candidate.
- Force-stopped Aura for a consistent private-data snapshot, then archived all `/data/user/0/com.aura.ai.debug` files to `aura-ai-integration/device-backups/com.aura.ai.debug-pre-CC15-20261112-082724.tar`: 14,147,072 bytes, SHA-256 `778890238E4CC5320F92F7929DC3237D76C5F7A0ACAE050DC7CDD004446DBB73`, 126 entries. Verified it includes the Room database, DataStore settings, and all three existing `files/built_apps/*.html` outputs.
- `adb install -r` returned `Success` (no uninstall/reset). Installed app is still `com.aura.ai.debug`, v1.0.0, update time `2026-11-12 08:33:21`. Pulled installed APK to `aura-ai-integration/device-backups/com.aura.ai.debug-installed-CC15-20261112.apk`; its SHA exactly matches candidate `CC15E20…F671EC44`. Database, WAL/SHM, settings file, and three HTML outputs remain on device.
- Opened Aura and viewed Builder. UI reports `Local Ollama connected · local inference`, model `qwen3:4b-q4_K_M`. The Builder prompt is non-empty. It was not edited, cleared, or submitted. Therefore no short test request, generated file, preview, or export has been verified yet.
- Next: owner must authorize a temporary replacement of the current Builder text if they want the short test, or clear it themselves. Preserve the current text; do not submit the pre-existing long request without direction. Then test a compact local build, confirm new HTML creation and preview/export, and record elapsed time. Phone test of hands-free voice remains separate and was not run.

## 2026-11-12 — App Builder timeout follow-up timing check

- Owner reported that app builds continue timing out after the compact Builder update. Read-only ADB confirmed the Honor is connected, but the foreground app at the time was `com.camerasideas.trimmer`; no Aura Builder UI/log result was available to diagnose that specific attempt. The existing long Talk Producer prompt was not accessed, changed, submitted, or cleared.
- Local-only Ollama timing check on the PC used `qwen3:4b-q4_K_M`, `think=false`, `num_predict=256`, and `keep_alive=0`. A 48-token one-screen request returned complete HTML (107 output tokens, 401 characters, closing `</html>`) in 39.7 seconds. This confirms a small direct Ollama generation works; it does not verify Aura Builder's Android request/file/preview workflow or the long Talk Producer prompt. Ollama was asked to unload the model after this check.
- Current installed Aura build remains the approved `com.aura.ai.debug` APK with SHA-256 `CC15E20CDD0A8462F9438D4F5A9C52AC3DC0BFFB19D95A258660FBA3F671EC44`. Its Builder caps output at 512 tokens and one request at 150–180 seconds. Prior focused tests (29/29) and APK assembly passed; device-side generation was not confirmed. No new APK or code change was made in this follow-up.
- Diagnosis: the local endpoint is responsive for a small request. The user's large multi-feature Talk Producer specification is likely too broad for one HTML-generation call on this 4B model and may exceed inference time/output budget. This is an inference from the prompt scope and measured small-request timing, not a captured trace of the user's latest timeout. Builder does not build a native Android/Windows binary; it generates one standalone HTML preview.
- Git: branch `codex/aura-original`, HEAD `471ef9d`; no remote. Existing code/docs changes are uncommitted; unrelated nested `learning-workbench/candidates/guard-smoke-01` remains untouched.
- Next: preserve the existing prompt. When the owner returns to Aura, read the displayed timeout/error and current local model from Builder. To test Builder safely, obtain owner approval before copying/replacing/restoring the existing text, or have the owner save/clear it themselves; then submit one short single-screen request and verify a new HTML file, preview, and export. If a short Builder request times out, capture Android logcat and the exact UI error before changing budgets again.

## App Builder model selection and local speed comparison — 2026-11-12

- Added an App Builder-only local-model choice. It is additive DataStore preference `app_builder_model`; when unset, Builder follows Aura's existing selected local model. The Builder screen discovers installed models and shows the selected one. Choosing a Builder model does not change the model used for Aura chat. Local Builder requests still disable automatic cloud fallback.
- Files changed for this task: `android/app/src/main/java/com/aura/ai/data/settings/SettingsRepository.kt`, `android/app/src/main/java/com/aura/ai/builder/AppBuilderRepository.kt`, `android/app/src/main/java/com/aura/ai/ui/builder/AppBuilderViewModel.kt`, `android/app/src/main/java/com/aura/ai/ui/builder/AppBuilderScreen.kt`, and `android/app/src/test/java/com/aura/ai/builder/AppBuilderProviderPolicyTest.kt`. Continuity files updated: `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `NEXT_STEPS.md`, `VOICE_TESTS.md`.
- Direct local-only model comparison used the same 48-token compact request, `think=false`, `num_predict=256`, and `keep_alive=0`. `qwen3:4b-q4_K_M` produced complete HTML (107 tokens, 401 chars) in 39.7s; `qwen3:1.7b` produced complete HTML (123 tokens, 518 chars) in 23.3s. This shows the smaller model is faster for this small prompt; it does not establish output quality or timeout behavior for the large Talk Producer specification. Both API calls went to `127.0.0.1:11434`; no cloud request was made. Ollama was told to unload each model after the check.
- Automated verification: `:app:testDebugUnitTest --tests com.aura.ai.builder.AppBuilderProviderPolicyTest :app:assembleDebug --project-prop=ksp.incremental=false --no-configuration-cache --no-daemon --max-workers=1` passed; focused JUnit XML reports 7 tests, 0 failures, 0 errors, 0 skipped. `:app:assembleDebug` succeeded in 13m15s. The default Gradle cache was denied; the existing project cache worked. Kotlin daemon and Android metrics file access were denied, and Gradle used its in-process fallback compiler. `git diff --check` passed.
- New APK: `android/app/build/outputs/apk/debug/app-debug.apk`, 106,105,517 bytes, SHA-256 `D7F8322BDA43C98A2FF7099EB749ED87F3807A2301451EAF0585AA20330CFCD6`. `aapt` verified package `com.aura.ai.debug`, label `Aura AI`, version `1.0.0`; `apksigner verify --print-certs` passed with the existing Aura signer SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`.
- Not installed: the owner's prior approval covered the earlier exact APK hash `CC15E20C…F671EC44`; this new APK needs its own explicit install approval. ADB still sees the Honor, but the foreground app during diagnostics was the video editor. No Aura Builder text was read, replaced, submitted, or cleared. No in-app generated file/preview/export has been verified.
- Git: branch `codex/aura-original`, HEAD `471ef9d`, no configured remote. Changes remain uncommitted because no verifiable remote exists; nested unrelated worktree `learning-workbench/candidates/guard-smoke-01` remains untouched.
- Next: if approved, freshly back up Aura private data, install only APK `D7F8322B…30CFCD6`, verify the installed hash, then exercise the model dropdown in Aura Builder. Preserve the current long prompt; run a short generation only after it has been copied safely or the owner authorizes replacing/restoring it. Verify HTML file creation, preview, and export. If the short Builder request times out, capture the UI error and Android logcat before another code change.

## Approved Builder build install and interrupted device smoke test — 2026-11-12

- Owner approved backup/install/test of the exact APK hash `D7F8322BDA43C98A2FF7099EB749ED87F3807A2301451EAF0585AA20330CFCD6`.
- Fresh pre-install data archive: `aura-ai-integration/device-backups/com.aura.ai.debug-pre-D7F8322B-20261112-090526.tar`, 14,163,456 bytes, SHA-256 `BEDABE1F38680DC9414BC82EBEB9B6160F836384A336BE91D1F6A5FF69B23D59`. Tar listing verified the Room database and WAL/SHM, DataStore settings, shared preferences, and all three existing generated HTML apps. Existing `com.aura.ai.debug` package/version were verified. `adb install -r` updated in place; no uninstall or clear-data was used. Pulling the installed APK back from the Honor yielded the exact approved SHA-256. Package `com.aura.ai.debug`, `Aura AI`, v1.0.0; signing certificate remained `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`.
- Real-device UI: Aura Builder rendered the local Ollama status and the new Builder-only model selector, with `qwen3:4b-q4_K_M` selected. The model dropdown itself and a short Builder generation were not verified.
- Test interruption: while tapping the model selector, the screen shifted and the tap started the pre-existing long Talk Producer request instead. Owner approval was for a short build test, so Aura was force-stopped immediately to cancel it. No new HTML file appeared; the three previous app files remained unchanged. The displayed backend was local Qwen 4B and local builds disable provider fallback, so this accidental request did not call a cloud provider. Ollama still showed the 4B model loaded afterward; no response/file result was observed.
- Data caveat: the long prompt had been visible before the tap but was not part of the device-data archive because it was transient Builder screen state. After stopping and reopening, UI automation found only a 7-character field value and no Talk Producer text. The full prompt is not present in the saved Room messages/task history (targeted title search returned 0 matches). Do not claim it was preserved or recoverable; owner may need to re-enter it. No code intentionally cleared or replaced the field, and no app storage reset occurred.
- Automated checks from the exact installed APK source: focused Builder suite 7/7 passed; `assembleDebug` succeeded in 13m15s; package, signature, size, and SHA-256 verified. `git diff --check` passed. Direct local-only compact generation completed in 23.3s on `qwen3:1.7b` and 39.7s on `qwen3:4b-q4_K_M`; neither was an Aura Builder file/preview test.
- Files changed by the model-selection code: `android/app/src/main/java/com/aura/ai/data/settings/SettingsRepository.kt`, `android/app/src/main/java/com/aura/ai/builder/AppBuilderRepository.kt`, `android/app/src/main/java/com/aura/ai/ui/builder/AppBuilderViewModel.kt`, `android/app/src/main/java/com/aura/ai/ui/builder/AppBuilderScreen.kt`, and `android/app/src/test/java/com/aura/ai/builder/AppBuilderProviderPolicyTest.kt`; this handover and status/next-step/voice-test files were updated. Previously dirty transcript-merger and wake-service files remain untouched in this follow-up.
- Git: branch `codex/aura-original`, HEAD `471ef9d`; no remote configured. Code and docs remain uncommitted. The nested unrelated `learning-workbench/candidates/guard-smoke-01` change remains untouched.
- Exact next step: do not tap Build again. Have the owner restore/re-enter the Talk Producer prompt if needed. Then, on the open Builder screen, carefully open the model dropdown and choose `qwen3:1.7b`; verify status changes while global Aura chat remains on its original model. Preserve/copy the prompt before entering a short test description; only build the short harmless page after the owner confirms the text is safe to replace/restore. Verify new file, preview, export. Final foreground state was unstable during UI checks; Aura was force-stopped and later relaunched, and one UI dump showed Builder without a build status, while a later screenshot showed the launcher. Treat current foreground as unverified.

## Builder draft persistence repair — 2026-11-12

- Added device-local persistence for the App Builder text field through the existing DataStore settings. Aura now restores the saved Builder draft when the Builder opens, saves edits after a 300 ms typing pause, and saves the current prompt before starting generation. An empty field removes the saved draft. Initial restore never overwrites text already entered in the current ViewModel. The Builder screen tells the owner the draft is saved on this device.
- Files changed for this repair: `android/app/src/main/java/com/aura/ai/data/settings/SettingsRepository.kt`, `android/app/src/main/java/com/aura/ai/builder/AppBuilderRepository.kt`, `android/app/src/main/java/com/aura/ai/ui/builder/AppBuilderViewModel.kt`, `android/app/src/main/java/com/aura/ai/ui/builder/AppBuilderScreen.kt`, `android/app/src/test/java/com/aura/ai/builder/AppBuilderProviderPolicyTest.kt`, and new `android/app/src/test/java/com/aura/ai/data/settings/AppBuilderPromptPersistenceTest.kt`. Existing user database schema was not changed; draft is a new preference key.
- Verification: focused Builder and draft-preference tests passed **9/9** (8 policy/view-model helper cases and 1 preferences write/read/clear case; 0 failures/errors/skips). First test attempt exposed an incorrect test import and then a DataStore test using two simultaneously active instances; both were corrected, and the rerun passed. `:app:assembleDebug` succeeded in 4m23s with existing Kotlin/Android warnings and fallback compilation due restricted temporary daemon files.
- New candidate APK: `android/app/build/outputs/apk/debug/app-debug.apk`, 106,106,392 bytes, SHA-256 `3FB0AF7496A94E53218BB3BBE7C7AE83056256579D47093445D3D38576F7B952`. `aapt` verified original package `com.aura.ai.debug`, label `Aura AI`, version `1.0.0`; `apksigner` verification passed and signer SHA-256 remains `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`.
- Not installed: prior owner approval applied to APK `D7F8322B…30CFCD6`; this new hash requires its own install approval. The phone still has the preceding installed Aura build. No device test of draft save/restore or Builder generation has been performed for this candidate.
- Prompt caveat: the earlier Talk Producer specification is not recoverable from the pre-install data archive or saved chat/task tables and was not restored by this code. The new draft persistence protects text entered on this build going forward.
- Git: `codex/aura-original`, HEAD `471ef9d`, no configured remote. Source and documentation changes remain uncommitted; the nested unrelated `learning-workbench/candidates/guard-smoke-01` state remains untouched.
- Next: request approval for exact APK `3FB0AF74…F7B952`; if approved, take a fresh app-data backup and install with `adb install -r`, verify installed hash, then enter harmless test text and confirm it returns after force-stop/relaunch. Only then run a short local Builder request and verify a new HTML file/preview/export. Do not recreate the Talk Producer specification without the owner's text.

## Builder draft persistence and cancel control — 2026-11-12

- Added an on-device Builder prompt draft in DataStore. Aura saves after a 300 ms typing pause and before generation, restores it when Builder opens only if the field is blank, and clears the saved preference when the field is cleared. No Room schema or existing conversation data changed.
- Added a Builder-only local model selector, leaving Aura chat model settings independent. Local Ollama generation continues to disable automatic cloud fallback.
- Added a visible Cancel build control while generation is active. It cancels the generation coroutine and leaves the saved prompt intact. A code review found `runCatching` would otherwise convert `CancellationException` into an ordinary error; `AppBuilderRepository.generate` now rethrows cancellation so the cancel state remains meaningful. Phone-side cancellation is not yet verified.
- Also carried forward the current voice transcript fragment handling changes: incomplete fragments are rejected while the accepted transcript remains available during response processing. Those voice changes have not been device-tested in this build.
- Changed files: `android/app/src/main/java/com/aura/ai/builder/AppBuilderRepository.kt`, `android/app/src/main/java/com/aura/ai/data/settings/SettingsRepository.kt`, `android/app/src/main/java/com/aura/ai/ui/builder/AppBuilderScreen.kt`, `android/app/src/main/java/com/aura/ai/ui/builder/AppBuilderViewModel.kt`, `android/app/src/main/java/com/aura/ai/voice/HandsFreeTranscriptMerger.kt`, `android/app/src/main/java/com/aura/ai/voice/WakeWordService.kt`, tests `android/app/src/test/java/com/aura/ai/builder/AppBuilderProviderPolicyTest.kt`, `android/app/src/test/java/com/aura/ai/data/settings/AppBuilderPromptPersistenceTest.kt`, `android/app/src/test/java/com/aura/ai/voice/HandsFreeTranscriptMergerTest.kt`, and project notes `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `NEXT_STEPS.md`, `VOICE_TESTS.md`.
- Verification: focused Builder and draft tests passed, 9 total (8 + 1), 0 failures/errors/skips. `:app:assembleDebug` succeeded in 7m59s. Kotlin daemon temp-file access is denied in this environment; Gradle used its slower fallback compiler. `git diff --check` passed (only LF-to-CRLF informational warnings).
- APK candidate: `android/app/build/outputs/apk/debug/app-debug.apk`, SHA-256 `CB5FE03902BB499802AEF9A3ED6BD5806C589633081A15E555D633F5DD3C247D`, 106,107,198 bytes. `aapt` verified package `com.aura.ai.debug`, label `Aura AI`, version `1.0.0` code 1; `apksigner verify --print-certs` passed with signer SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`, same as original Aura. This candidate is not installed. Owner's approval was for the earlier `3FB0…F7B952` APK and does not authorize installing this changed file.
- Phone tests still required: create a fresh app-data backup, update-in-place only after approval for this exact hash, then verify saved draft after force-stop/reopen and verify cancellation stops an active Builder request. Do not clear or replace the owner's current draft or run the long Talk Producer prompt without explicit direction. No Builder generation, preview, export, wake phrase, speech, TTS, or interruption test was run for this APK.
- Git: local branch `codex/aura-original`, HEAD `471ef9d`; no remote is configured, so no commit or push was made. The unrelated pre-existing nested change `learning-workbench/candidates/guard-smoke-01` remains untouched.
- Next steps: obtain approval for exact APK hash `CB5FE039…FDD3C247D`; back up Aura private data, verify backup, install via update semantics without uninstall or data clear, then test draft persistence and Cancel build. Preserve the existing long prompt. Report device tests separately from the 9 automated tests.

## Honor connection recheck — 2026-11-12

- Read-only ADB confirms Honor CRT-NX1 is connected. Original Aura package `com.aura.ai.debug` remains installed, version `1.0.0`, last update `2026-11-12 09:06:13`. No install, backup, launch, or app-data read was performed during this recheck.
- The previously approved draft APK `3FB0AF…F7B952` is no longer present in the workspace; the latest output candidate is `CB5FE039…FDD3C247D`. No substitute build was installed. Request exact-build approval before creating a fresh backup/installing CB5.
- The available `.aura-installed.apk` SHA is `FE9569D0660549FBF83F019FF047FD2F83E08F0953B5BFC0395799334F4440A5`, which does not match either approved candidate. It was not used.
- Git remains `codex/aura-original` at `471ef9d`, with no remote and no commit/push. Existing unrelated nested change remains untouched. No additional source files changed in this recheck; this handover/status note records the device state.
- Next: after approval for exact CB5 SHA, create and verify the private-data backup, verify package/signing identity, update in place, and test Builder draft persistence and cancellation without replacing the owner's saved prompt.

## Web hands-free one-word interruption fix — 2026-11-12

- The existing full Node test suite uncovered a failing regression: `isLikelySpeechEcho("I'm on it.", "it")` treated a single-word user utterance as TTS echo. This could block short natural interruptions and simple one-word commands.
- Updated `app/hands-free-policy.ts` so one-word matches are not automatically suppressed. Multiword overlap still filters likely speech echo; `BargeInPartialGuard` still requires two stable partials before cancelling speech. Existing test `keeps one-word interruptions and unrelated speech available` now passes.
- Tests: first default `node --test` invocation could not spawn Node test workers (Windows sandbox `spawn EPERM`; 11 file-level errors, no test assertions ran). Re-ran all 42 `app` and `tools` Node tests with `--test-isolation=none`: 42 passed, 0 failed. `node ./node_modules/typescript/bin/tsc --noEmit` passed. No Next.js build or real browser-microphone test was run.
- Next.js guidance read before editing: `node_modules/next/dist/docs/01-app/01-getting-started/05-server-and-client-components.md`; the edited file is a browser-side policy utility imported by the hands-free hook.
- Files changed in this follow-up: `app/hands-free-policy.ts`, `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `NEXT_STEPS.md`, `VOICE_TESTS.md`. The Android APK source was not changed by this web fix; candidate CB5 hash remains valid for Android code but still requires exact-hash install approval.
- Git remains branch `codex/aura-original`, HEAD `471ef9d`, no remote; nothing committed or pushed. The unrelated nested change `learning-workbench/candidates/guard-smoke-01` remains untouched.
- Next: test browser hands-free in Chrome/Edge with the mic available: start a reply, interrupt with a one-word command such as “stop” or “wait,” then verify the assistant stops and captures the next utterance. Keep the Android exact-hash installation pending owner approval.

## Web build verification follow-up — 2026-11-12

- `pnpm build` using the repository's default Next.js 16.3.3 Turbopack build failed with an access-denied error while Turbopack scanned `C:\Users\shawn\Desktop\T1000-main\tmp7sn2c9j5`, referenced while compiling the `/page` endpoint through `app/api/local-env-store.ts`. The directory exists but Windows denied ACL inspection/read. It was not modified or deleted.
- Retried the build using the documented/current `next build --webpack` path with the repository's restricted-runner flags `AURA_NEXT_INLINE_BUILD=1` and `AURA_SKIP_NEXT_TYPECHECK=1`. It failed at startup with `spawn EPERM`. Separate TypeScript `--noEmit` had already passed, so type checking was not skipped from verification overall. No production build has passed.
- Node tests passed 42/42 with `--test-isolation=none`; the initial default-isolation attempt failed because Node could not spawn workers (`EPERM`). No real browser microphone session was available for this test.
- No additional source changed in the build diagnosis beyond the already-recorded one-word echo fix. `app/hands-free-policy.ts` remains the only web source change this turn. No Next config or temporary directory was altered.
- Exact Android candidate remains `CB5FE039…FDD3C247D`; it is not installed. Current Honor package is still original Aura v1.0.0. Approval for a different hash does not authorize it.
- Next: resolve the locked temp-directory scan or build environment process restriction without deleting/changing user data; separately perform a live Chrome/Edge mic test after the owner is available. Do not claim the Windows app has a successful production build.

## Webpack production build and PC-local Ollama smoke test — 2026-11-12

- Re-ran the production build outside the restricted runner using the repository-supported Webpack path and its inline-worker setting: `AURA_NEXT_INLINE_BUILD=1`, `AURA_SKIP_NEXT_TYPECHECK=1`, `NEXT_TELEMETRY_DISABLED=1`, `node .\node_modules\next\dist\bin\next build --webpack`. It completed successfully and emitted the existing Aura routes, including Windows control and Ollama endpoints. Build-time type validation was skipped by that command, but the separate `node ./node_modules/typescript/bin/tsc --noEmit` check passed.
- Default Turbopack build still fails in the restricted runner because the root temp directory `tmp7sn2c9j5` cannot be read; the directory remains untouched. The earlier Webpack attempt inside the restricted runner also failed `spawn EPERM`. No app config or directory ACL was changed.
- Started the built Aura PC app on loopback only, `http://127.0.0.1:3008/` (live process session 99418). HTTP GET `/` returned 200, title `Aura AI | Your personal assistant`, page size 24,875 bytes. The server is bound to `127.0.0.1`, not exposed to the LAN.
- Through the running Aura app, GET `/api/ollama/models?port=11434` returned `serverOnline=true` and models `qwen3:1.7b`, `qwen3:4b-q4_K_M`. POST `/api/ollama/chat` using `qwen3:1.7b`, port 11434, `num_ctx=512`, `num_predict=32`, and `unloadAfterResponse=true` returned HTTP 200, complete NDJSON stream, and exact answer `local route passed` with `done=true`. The route code sends this to local Ollama; no cloud provider was involved.
- Existing web policy tests remain 42/42 passed (`--test-isolation=none`); TypeScript passed. No live browser microphone/interrupt test was run, and no real-device voice test was run.
- Files changed in this follow-up: only `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `NEXT_STEPS.md`, and `VOICE_TESTS.md`; the previously implemented `app/hands-free-policy.ts` one-word interruption fix remains the only web source change. No Android source/APK changed; Android candidate `CB5FE039…FDD3C247D` still awaits exact-hash install approval.
- Git remains `codex/aura-original`, HEAD `471ef9d`, no remote; no commit/push. Existing unrelated nested state remains untouched.
- Next: use the PC app at `http://127.0.0.1:3008/`; perform a real Chrome/Edge microphone and barge-in test when the owner is available. To test the Android Builder draft/cancel changes, first get approval for exact APK SHA `CB5FE03902BB499802AEF9A3ED6BD5806C589633081A15E555D633F5DD3C247D`, back up private app data, then install/update in place.

## Saved voice no-substitution repair — 2026-11-12

- Fixed Android native TTS selection so an unavailable saved voice ID is preserved and reported instead of being erased and silently replaced by a different male/system voice. The explicit blank “System default” selection remains supported. Speech is blocked while a saved native voice is unavailable. ElevenLabs failures continue to report selected-voice failure without falling back to native TTS.
- Updated Settings status copy so missing ElevenLabs credentials and unavailable saved phone voices clearly say no alternate voice will be used.
- Files changed for this task: `android/app/src/main/java/com/aura/ai/voice/NativeVoiceSelectionPolicy.kt` (new), `android/app/src/main/java/com/aura/ai/voice/Speaker.kt`, `android/app/src/main/java/com/aura/ai/ui/settings/SelectedVoiceStatusPolicy.kt`, tests `android/app/src/test/java/com/aura/ai/voice/NativeVoiceSelectionPolicyTest.kt` (new) and `android/app/src/test/java/com/aura/ai/ui/settings/SelectedVoiceStatusPolicyTest.kt`, plus `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, and `NEXT_STEPS.md`.
- Tests/build: focused `:app:testDebugUnitTest` for `NativeVoiceSelectionPolicyTest`, `SelectedVoiceStatusPolicyTest`, and `SpeechOutputFallbackPolicyTest` passed **10/10, 0 failures/errors/skips**. `:app:assembleDebug` passed. Gradle required the existing project-local cache; Kotlin daemon temp-marker access was denied, and the documented in-process fallback compiled successfully. Full Android suite was not run in this task.
- APK candidate: `android/app/build/outputs/apk/debug/app-debug.apk`, SHA-256 `E3BE3BB5D9DA863D60B1014BB7197BC3A558709FA542F859DD1E08B345259122`, 106,107,198 bytes. Signature verification passed; package `com.aura.ai.debug`, label `Aura AI`, version `1.0.0`, debug certificate SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`. This is a different APK from the previously approved `3FB0AF…F7B952`, which is not available in the workspace. The new candidate was **not installed**.
- Device test blocked: `adb devices -l` showed no connected Android device. No backup, install, app-data access, or real-device voice/draft test was performed. Do not treat the earlier hash-specific approval as approval for this new hash.
- Git: local branch `codex/aura-original`, HEAD `471ef9d`; no configured remote. No commit or push. Pre-existing unrelated dirty state, including the nested `learning-workbench/candidates/guard-smoke-01`, was not touched by this change.
- Unresolved: real-device confirmation that a missing saved voice produces the error and no alternate audio; test the Builder draft after close/reopen on Honor; full regression suite and five-minute voice flow remain pending.
- Next: reconnect the Honor and obtain approval for the exact `E3BE3BB5…5259122` APK before backup/install. Back up app data, verify same package/signing certificate, update in place, then verify Builder draft persistence and the saved-voice unavailable behavior. Run the full Android suite before any completion claim.

## Full Android regression after saved-voice repair — 2026-11-12

- Re-ran the complete `:app:testDebugUnitTest --offline -x :app:kspDebugKotlin -x :app:kspDebugUnitTestKotlin` suite after the focused build. Result: **746 tests, 0 failures, 0 errors, 0 skipped, across 171 JUnit suites**. `:app:assembleDebug` had already passed for the same source and candidate hash in the focused run.
- Candidate remains SHA-256 `E3BE3BB5D9DA863D60B1014BB7197BC3A558709FA542F859DD1E08B345259122`; no source changes occurred after this build, only documentation. ADB still reports no attached device. The exact earlier approved `3FB0AF…F7B952` artifact remains unavailable, and no replacement APK was installed.

## Wake-acknowledgement interruption repair — 2026-11-12

- Found and repaired a hands-free gap in `WakeWordService`: while Aura was saying “I'm listening. Go ahead.”, partial wake-listener hypotheses were routed through the final-answer barge-in gate, which rejected them because the wake acknowledgement is not a final model reply. A request spoken over that acknowledgement could therefore be ignored until final recognition.
- Stable Vosk partials now pause/cancel the wake acknowledgement only when the hypothesis is not a likely TTS echo; Aura carries the captured command prefix into Android speech recognition. Echoes and unstable speech remain filtered. Added policy tests for actual stable user speech and for echoed/unstable/inactive cases.
- Files changed in this continuation: `android/app/src/main/java/com/aura/ai/voice/WakeWordService.kt`, `android/app/src/main/java/com/aura/ai/voice/wake/WakeWordSpeechPolicy.kt`, `android/app/src/test/java/com/aura/ai/voice/wake/WakeWordSpeechPolicyTest.kt`, and the four continuity files. The prior saved-voice changes remain included in the same candidate.
- Verification after this change: full `:app:testDebugUnitTest :app:assembleDebug --offline -x :app:kspDebugKotlin -x :app:kspDebugUnitTestKotlin` passed. JUnit reports show **748 tests, 0 failures, 0 errors, 0 skipped, across 171 suites**. APK signature verification passed; package `com.aura.ai.debug`, label `Aura AI`, version `1.0.0`, certificate SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`.
- Latest APK SHA-256 is `541113D8A872ABD1756B06A10FBF55E38E5FD97EEBDB677DB3B50AC6ACCABADD` (106,107,198 bytes). This supersedes the prior E3BE candidate and the unavailable user-approved 3FB0 artifact. It is **not installed**. The earlier request for approval of E3BE is stale; obtain approval for this exact hash before installing.
- Device test remains blocked because `adb devices -l` lists no device. No backup or install was attempted. Automated coverage does not prove that the Honor's live mic, wake word, speech echo cancellation, or interruption path works in real conditions.
- Git: `codex/aura-original`, HEAD `471ef9d`, no configured remote; no commit/push. Unrelated pre-existing working-tree changes remain unmodified.
- Next: get approval for SHA `541113D8…AC6ACCABADD`, reconnect Honor, back up app data, verify package/signature compatibility, update original Aura in place, and test wake phrase, interrupting the wake acknowledgement, spoken response, saved voice failure behavior, and Builder draft persistence. Then repeat a five-minute conversation test and record timings/errors.

## App Builder timeout and diagnosis improvement — 2026-11-12

- Rechecked the Android Builder request path. Its effective request timeout is already 150–180 seconds and the shared OkHttp read timeout is ten minutes, so the transport layer is not imposing a shorter read cutoff. The Builder previously inherited the shared 8,192-token context budget, which can use more memory than necessary for the user's 16 GB PC with local Qwen.
- Set the Builder's request context to 4,096 tokens to lower local inference memory pressure while keeping the current 512-token compact first-version output cap and local-provider-only behavior. Added prompt-free timing diagnostics: success logs elapsed milliseconds and generated HTML character count; failure logs elapsed milliseconds and exception class without logging the prompt.
- Files changed: `android/app/src/main/java/com/aura/ai/builder/AppBuilderRepository.kt`, assertion in `android/app/src/test/java/com/aura/ai/builder/AppBuilderProviderPolicyTest.kt`, plus continuity documentation.
- Verification: focused Builder policy and draft-persistence tests **9/9 passed**; full Android JVM suite **748 passed, 0 failures, 0 errors, 0 skipped, 171 suites**. `:app:assembleDebug` passed. Existing Kotlin daemon temporary-marker denial used the in-process fallback. No Ollama inference was run during this continuation; read-only `GET http://127.0.0.1:11434/api/tags` found `qwen3:1.7b` and `qwen3:4b-q4_K_M` already available. This change has not yet been validated with an actual Builder generation on the Honor.
- Latest APK candidate: `android/app/build/outputs/apk/debug/app-debug.apk`, SHA-256 `EB2D03CB760C060F155090B99B0C341DAAF4EA2CE0DDB7C1B342679396FFECAA`, 106,107,198 bytes. Signature verification passed; package `com.aura.ai.debug`, label `Aura AI`, version `1.0.0`, same debug signing certificate SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`. Not installed. This supersedes candidate `541113D8…AC6ACCABADD` and the missing `3FB0AF…F7B952` artifact; approval for either older hash does not apply.
- Device blocker: `adb devices -l` is empty. No data backup, install, phone app-data access, or live generation/voice test occurred. Keep the owner's saved Builder prompt intact.
- Git remains branch `codex/aura-original`, HEAD `471ef9d`, without a remote; no commit or push. Unrelated existing dirty state was left untouched.
- Next: after owner approval for exact SHA `EB2D03CB…96FFECAA` and Honor reconnect, back up private app data, verify package/signature, update original Aura in place, verify saved Builder draft and model choice, then run one short harmless app-build request and capture the new elapsed-time diagnostics. Do not resubmit the long Talk Producer prompt without the owner's approval.

## Saved chat search and transcript copy — 2026-11-12

- Improved the existing Aura chat without changing its Room schema: the existing saved message feed can now be searched case-insensitively, and the search panel can copy the full ordered transcript with `You:` / `Aura:` labels. Existing per-message Copy remains available. Search is over the existing single saved chat feed; this does not add multiple named conversations.
- Files changed for this task: `android/app/src/main/java/com/aura/ai/ui/chat/ChatScreen.kt`; new `android/app/src/main/java/com/aura/ai/ui/chat/ConversationHistoryPolicy.kt`; new `android/app/src/test/java/com/aura/ai/ui/chat/ConversationHistoryPolicyTest.kt`; and this handover, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, `NEXT_STEPS.md`. Build artifact refreshed at `android/app/build/outputs/apk/debug/app-debug.apk`.
- Tests: focused `ConversationHistoryPolicyTest` **5/5 passed**. Full `:app:testDebugUnitTest :app:assembleDebug --offline --no-configuration-cache --max-workers=1` succeeded; XML summary **753 tests, 0 failures, 0 errors, 0 skipped across 172 suites**. First Kotlin compilation used the documented in-process fallback after Windows denied the daemon marker file.
- APK: SHA-256 `D8814B60E02ACA452D46A906ED8510C2DD4F70B902C5EC638C07ADBAC4D6F651`; package `com.aura.ai.debug`, label `Aura AI`, version `1.0.0` / code 1. `apksigner verify --verbose --print-certs` passed (v2); certificate SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`.
- Device status: `adb devices -l` returned no device. No app data backup, install, UI interaction, persistence-after-reopen test, or real-device acceptance occurred. The earlier install authorization named SHA `3FB0AF…F7B952`; that exact APK was not found, and does not authorize installing this different hash. This candidate remains uninstalled pending phone reconnection and approval for its exact hash.
- Git: branch `codex/aura-original`, HEAD `471ef9d`; no remote is configured, so no commit or push was made. Existing unrelated dirty files were not changed as part of this task.
- Remaining: verify search and full-transcript copy in Aura on the Honor, close/reopen Aura and confirm chat persistence, then continue device-only acceptance for hands-free, wake, speech, interruptions, voice, Ollama/cloud routing, and Builder generation. Keep the draft and existing transcript data intact.

## Windows companion saved-conversation copy — 2026-11-12

- The PC companion already saves conversations in browser storage, restores the active chat, lists recent chats, and searches conversations. Added an explicit copy-whole-conversation button to the active chat so Windows and Android both support copying a labeled transcript; the existing per-message copy stays in place. Clipboard writes happen only after the user taps Copy.
- Files changed for this slice: `app/page.tsx`, new `app/conversation-transcript.ts`, `app/simple-arithmetic.test.mjs`, and the continuity files. Read the installed Next.js 16 `use client` and Server/Client Components guides before editing; `app/page.tsx` remains the existing client entry point. Next's temporary `tsconfig.json` include additions for the isolated build were removed after the build.
- Verification: direct `node app/simple-arithmetic.test.mjs` passed **11/11**, including two transcript ordering/blank-message cases. `pnpm.cmd typecheck` passed. Isolated Next.js 16 Webpack production build passed and emitted 20 routes into `.next-aura-transcript-copy`. The first sandboxed Webpack attempt failed `spawn EPERM`; the local-only elevated retry succeeded. `node --test` also hit `spawn EPERM`, so the same Node test file was run directly in-process and passed.
- Runtime/device: no browser interaction or clipboard permission test was performed. No deployment. Phone ADB is still empty; the Android APK from this same task is the uninstalled candidate recorded above.
- Git remains `codex/aura-original`, HEAD `471ef9d`, no remote. No commit/push. The existing unrelated dirty `learning-workbench/candidates/guard-smoke-01` worktree was left untouched.
- Next: manually verify PC browser copy from an open saved chat, then on Honor reconnect/backup/install only after approval for exact APK SHA `D8814B60E02ACA452D46A906ED8510C2DD4F70B902C5EC638C07ADBAC4D6F651`; verify search, copy-all, close/reopen persistence, and then continue remaining voice/device/provider acceptance.

## Persistent memory in hands-free quick replies — 2026-11-12

- Fixed a gap in the original Android voice path: ordinary hands-free quick replies previously sent only the current request and recent turns to the model, while typed quick replies also included saved memory. The voice orchestrator now reads at most four saved memories from the existing repository and the spoken prompt includes them as bounded reference data (180 characters each), explicitly allowing the current user message to correct older facts. No Room/database change was made. The prompt remains on the existing 2,048-token voice context path.
- Files changed for this task: `android/app/src/main/java/com/aura/ai/agent/AgentOrchestrator.kt`, `android/app/src/main/java/com/aura/ai/agent/AgentPrompts.kt`, `android/app/src/test/java/com/aura/ai/agent/VoiceQuickReplyPromptTest.kt`, `android/app/src/test/java/com/aura/ai/agent/AgentOrchestratorDirectRouteTest.kt`, and the four continuity files. Debug artifact refreshed at `android/app/build/outputs/apk/debug/app-debug.apk`.
- Verification: focused prompt and orchestrator integration checks **3/3 passed**; full Android JVM suite **754 tests, 0 failures, 0 errors, 0 skipped across 172 suites**. `:app:assembleDebug` passed. Kotlin daemon temp-file denial was avoided with Gradle's in-process compiler. A test-only DTO mismatch and an initial bound assertion failed during development and were corrected; the final focused/full runs passed.
- Candidate APK: SHA-256 `AEA3713D8C81FEECA20CBF36DA7DC9FBFC80549F3E5B5C29B80DE019993C12DB`; package `com.aura.ai.debug`, label `Aura AI`, version `1.0.0` / code 1. `apksigner verify --verbose --print-certs` passed (v2); certificate SHA-256 is `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`.
- Device: `adb devices -l` lists no Honor. No install, app-data backup, microphone/session test, actual speech recognition, TTS/Austrian-accent check, or live local/cloud request was performed. The candidate is uninstalled. Prior approval for the missing `3FB0AF…F7B952` APK does not authorize this hash.
- Git: `codex/aura-original`, HEAD `471ef9d`, no remote configured; no commit or push. Existing unrelated dirty work remains untouched.
- Next: after the Honor reconnects and the owner approves exact SHA `AEA3713D…993C12DB`, back up the existing Aura app data, verify signature/package compatibility, install in place, and test a spoken multi-turn question that depends on a saved preference. Continue live interruption/wake/voice/provider tests only with the phone microphone available to Aura.

## App Builder configured timeout fix — 2026-11-12

- Found a concrete timeout mismatch: Settings persists and exposes request timeouts from 10 to 600 seconds, and the Ollama streaming transport allows up to 10 minutes, but `AppBuilderGenerationPolicy` previously forced every Builder request into 150–180 seconds. Builder now honors the configured value (bounded to the existing Settings-supported 10–600 seconds). Local builds remain local-only when Ollama is selected; this change does not enable cloud spending or retry/duplicate a generation.
- Files changed for this slice: `android/app/src/main/java/com/aura/ai/builder/AppBuilderRepository.kt` and `android/app/src/test/java/com/aura/ai/builder/AppBuilderProviderPolicyTest.kt`. The policy test now checks 0→10, 90→90, 120→120, 360→360, 600→600, and 900→600 seconds.
- Verification: focused `AppBuilderProviderPolicyTest` passed. Full `:app:testDebugUnitTest :app:assembleDebug --offline --no-configuration-cache --max-workers=1 -Pkotlin.compiler.execution.strategy=in-process` passed; XML results report **754 tests, 0 failures, 0 errors, 0 skipped across 172 suites**. APK v2 signature verification passed.
- New APK candidate: `android/app/build/outputs/apk/debug/app-debug.apk`, SHA-256 `FD5990AE32E8B89DB41283261AD776C9D4F03594AF69E5639997215A059C3FDD`, package `com.aura.ai.debug`, label `Aura AI`, version `1.0.0` / code 1; signer certificate SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`. It is not installed. The prior exact-hash approval for `3FB0AF…F7B952` does not authorize this new artifact.
- ADB is currently empty; no backup/install or on-device Builder generation was performed. The change resolves the code-level 3-minute cap, but the full Build app flow and generated-file creation still need testing on the Honor with local Ollama reachable. The existing saved long prompt must be preserved; use only a short harmless test prompt after confirming it is safe to replace/restore.
- Git remains branch `codex/aura-original`, HEAD `471ef9d`, with no configured remote. No commit or push was made. Existing unrelated dirty work was preserved.
- Next: when the Honor reconnects, make and verify a fresh private-data backup, get approval for this exact APK hash, verify package/signing compatibility, update Aura in place, then run a short local Builder generation and inspect elapsed-time logs, saved HTML, preview, and export. Do not claim the timeout is fixed in live use until that device test passes.
- Follow-up verification also passed after updating timeout failure guidance to name Settings → Request timeout and the smaller-prompt option; full suite remains 754/754. Final candidate hash is `FD5990AE32E8B89DB41283261AD776C9D4F03594AF69E5639997215A059C3FDD`.

## PC local Ollama Builder smoke checks — 2026-11-12

- Read-only checks confirmed Ollama `0.40.16` is installed and the local service exposes `qwen3:1.7b` and `qwen3:4b-q4_K_M`. `http://127.0.0.1:11434/api/tags` returned both models; direct no-proxy GET to the phone-configured LAN URL `http://192.168.8.18:11434/api/tags` returned HTTP 200 from `192.168.8.18:11434`.
- Ran two short, isolated local `/api/chat` app-generation prompts with `num_ctx=4096`, `num_predict=512`, `think=false`, and `keep_alive=0`; no cloud provider was contacted. Qwen 4B generated a complete counter HTML document (318 tokens) in 127 seconds. Qwen 1.7B generated a complete counter HTML document (304 tokens) in 58.3 seconds. `ollama ps` was empty after both one-shot requests, confirming both models unloaded.
- These were direct Ollama inference checks, not calls through the Android AppBuilder screen; they did not create files in Aura's `built_apps`, test preview/export, or prove a phone-to-PC request. They do confirm the 4B CPU request can approach the previous 180-second Builder cap for a tiny page, and that 1.7B was faster in this sample. Timing varies with machine load and prompt size.
- No additional source changes for this smoke check. APK remains `FD5990AE32E8B89DB41283261AD776C9D4F03594AF69E5639997215A059C3FDD`, not installed; ADB remains empty. The previous install approval was for a different hash.
- Next: once the Honor is connected and exact-hash install approval is in hand, back up data and update in place; then test Builder with its faster 1.7B selector first, preserving the saved long prompt, and verify HTML file, preview, export, and duration from Aura itself. Also verify phone network access to the same LAN endpoint.

## Web selected-voice consistency repair — 2026-11-12

- Preserved a saved device voice ID when the browser temporarily omits it, instead of replacing it with another installed voice. Added shared voice-output policy helpers so an unavailable selected provider/voice is detected explicitly.
- The hands-free speaker now refuses to speak through another provider when the selected voice is unavailable or ElevenLabs generation/playback fails. It reports that no alternate voice was used and resumes listening. Preview follows the same selected-provider rule.
- Reworded Settings so the status shows “Selected ElevenLabs voice unavailable” when applicable, explicitly states that Aura will not substitute a different voice, and labels choosing a PC voice as an explicit provider switch. It no longer calls the installed browser voice an automatic fallback.
- Files changed in this voice slice: app/voice-output-policy.ts (new), app/use-hands-free.ts, app/page.tsx, and app/simple-arithmetic.test.mjs.
- Verification: node --test --test-isolation=none passed 46/46; pnpm.cmd typecheck passed; git diff --check passed (Git emitted only LF-to-CRLF working-copy notices). Next.js 16.3.3 Webpack production build passed after retrying outside the restricted process/temp sandbox. The sandboxed Turbopack build was blocked by access denied while reading tmp7sn2c9j5; the sandboxed Webpack attempt returned spawn EPERM.
- Browser check of the rebuilt production preview at http://127.0.0.1:3009/: local Ollama reached “ready”, model selector showed qwen3:1.7b and qwen3:4b-q4_K_M, and Settings showed that an unconfigured ElevenLabs selection is unavailable with “No alternate voice will be used.” The test-only provider selection was restored to the device option on the isolated :3009 origin. The browser microphone was not started, no speech/audio or wake/interrupt test was performed, and :3009 uses a fresh browser origin with no saved chat history.
- Existing http://127.0.0.1:3008/ still served older Settings copy after refresh. Its listener process identity could not be read under the current Windows account, so it was left running and unchanged. The rebuilt companion is available at http://127.0.0.1:3009/ while its local server remains running.
- Android work remains separately verified: App Builder now honors its configured 10–600 second timeout; full Android JVM suite passed 754/754 and debug APK assembly/signature checks passed. Current Android candidate remains com.aura.ai.debug, version 1.0.0, SHA-256 FD5990AE32E8B89DB41283261AD776C9D4F03594AF69E5639997215A059C3FDD, signed by the existing debug certificate. It is not installed. This APK predates only the web UI edits; no Android source changed afterward.
- Device status: adb devices -l is empty. No fresh data backup, APK installation, Android voice test, Android Builder generation/file creation, or on-device persistence check occurred. Approval for a different APK hash does not authorize this candidate.
- Git: branch codex/aura-original, HEAD 471ef9d, no remote configured; no commit or push. Existing user changes remain in the working tree and were not reset or discarded.
- Next: preserve the current Builder prompt and get the Honor back on ADB. Back up its app data, verify the exact APK package/signature/hash, and obtain approval for this exact candidate before in-place installation. Then test Builder with Qwen 1.7B, voice availability/no-substitution, hands-free transcript, wake phrase, speech response, interruption, and repeat turns. For PC voice, configure/load the intended authorized Austrian voice on that PC and test microphone/response only after explicit microphone permission is present. Replace the stale :3008 preview only after preserving any needed browser-local chats and validating the current build.

## GitHub handover publication — 2026-11-12

- The user-requested coordination file AURA_INTEGRATION_HANDOVER.md was updated through the connected GitHub account on ferreiraeshawn8209-app/aura-ai, branch integration/aura-voice-consolidation. Documentation-only commit: c8ff06f3e02e421c49301b723d97699056cf3de1. Production main was not changed.
- This commit records local test results and explicitly states that the source changes in C:\Users\shawn\Desktop\T1000-main are on codex/aura-original at 471ef9d with no local remote and were not pushed to the integration branch. It does not claim those implementations are present in the remote branch.

## APK identity/install compatibility correction — 2026-11-12

- A final identity check found that android/app/build.gradle.kts sets the base application ID to com.aura.ai but adds applicationIdSuffix = ".debug" to every debug build. The current APK metadata confirms com.aura.ai.debug, and its debug signer SHA-256 is 59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b.
- The canonical GitHub integration handover records the original installed Aura package as com.aura.ai and its historical signer as 1b9b1ddda2f2df8b0a36c8b479abd809e6ac312cb01b3c59fcc9f375f7a27ef3. Verify the actual installed app identity/certificate again from the connected phone before any update.
- Therefore SHA FD5990AE32E8B89DB41283261AD776C9D4F03594AF69E5639997215A059C3FDD is a separate debug app, not an update-compatible original Aura APK. Do not install it on the Honor; that would create another app. No install or phone-data backup was attempted. This supersedes earlier next-step text in this handover that suggested installing the debug candidate.
- Next release gate: produce an APK whose package is exactly com.aura.ai and whose signer is verified to match the original installed app. If the original signing key is unavailable, stop and request the correct key/approved signing workflow; do not install an unsigned or differently signed replacement. Only after package, signer, data backup, exact hash, and fresh approval are confirmed may it update the original app in place.

## GitHub install-gate correction — 2026-11-12

- Updated AURA_INTEGRATION_HANDOVER.md on GitHub branch integration/aura-voice-consolidation with a critical package-identity correction. Documentation-only commit: 666e11ba042ac550b81c66caee1673b72945ced2. No production/main change and no implementation code was pushed.
- The correction states the current local debug artifact is com.aura.ai.debug and must not be installed as the original Aura app com.aura.ai. It supersedes previous next-step wording that suggested exact-hash approval would make the debug artifact installable over the original.

## Original release-signing availability check — 2026-11-12

- Read-only Gradle inspection confirms the release application ID is com.aura.ai, while debug adds .debug. The existing release output directory contains an older app-release-unsigned.apk from 2026-10-25; metadata lists com.aura.ai, but the filename and absence of signing configuration show it is unsigned. SHA-256 is 73C7AFA8A792AD742ED63A48D0A01A27D9A035985C3B3CADD68C00EC3452662E. It was not overwritten or modified.
- The four Codemagic signing variables CM_KEYSTORE_PATH, CM_KEYSTORE_PASSWORD, CM_KEY_ALIAS, and CM_KEY_PASSWORD are absent in this session; the configured workspace-local Aura debug keystore path also does not exist. Do not print or request private signing material in chat.
- No original-package signed APK can currently be built from the available signing setup. Do not install the debug artifact or unsigned release APK. The exact original signing certificate must be provided through an approved secure signing workflow and then compared to the installed app when the Honor is available.
- No Gradle release build was run because the existing unsigned release artifact is user data and the configured signing credentials are absent; leaving it intact avoids overwriting it with another unsigned artifact.
- This turn changed no application source. Git remains codex/aura-original at 471ef9d, no configured remote. Honor remains absent from ADB.

## GitHub signing blocker handover — 2026-11-12

- Updated AURA_INTEGRATION_HANDOVER.md on integration/aura-voice-consolidation with the original release-signing availability check. Documentation-only commit: d743b5bb419e3d94b6c6883058503f405aa13432. No APK was built or installed in this check; main unchanged.

## Approved draft-save APK install attempt — 2026-11-12

- Owner approved installation only of APK SHA-256 `3FB0AF7496A94E53218BB3BBE7C7AE83056256579D47093445D3D38576F7B952`, conditional on backing up existing app data and verifying package/signature first.
- The exact APK is absent from `android/` (all APK outputs checked) and from the top-level Desktop/Downloads APK locations. Available Android artifacts have different hashes: debug `FD5990AE…A059C3FDD`, legacy `C055ED7F…`, and unsigned release `73C7AFA8…`. None was substituted or installed.
- `adb devices -l` returned no devices. No on-device data backup, installed-package/signature comparison, install, or draft persistence test could be performed. This is an artifact/device availability blocker, not a failed app test.
- Git remains `codex/aura-original`, HEAD `471ef9d`, no remote; no code or app data changed. No build/test was run because the approved candidate could not be verified/retrieved and the Honor is disconnected. Existing work was left intact.
- Next: reconnect the Honor so ADB lists it, restore the exact approved APK into this workspace (or rebuild only after confirming intended source and matching package/signer), verify its SHA/package/certificate, make and verify the app-data backup, then install in place and test draft persistence across closing/reopening Aura. If a newly built artifact has a different hash, obtain approval for that exact artifact before installation.

## Builder draft persistence test improvement — 2026-11-12

- Strengthened `android/app/src/test/java/com/aura/ai/data/settings/AppBuilderPromptPersistenceTest.kt`: it writes the Builder draft, cancels the first Preferences DataStore scope, reopens the same file and verifies the prompt, clears it, reopens again, and verifies removal. This checks persistence across store recreation rather than rereading only the same live store.
- Test execution was attempted with both installed and cached Gradle 8.11.1. Both stopped before project configuration with `Could not initialize native services: Failed to load native library 'native-platform.dll' for Windows 10 amd64`. The repository-root Gradle wrapper and settings are present. Earlier direct invocations from the android subdirectory failed; the root wrapper first hit an access-denied global Gradle cache lock. Redirecting GRADLE_USER_HOME to .aura-gradle-cache allowed the test to run. The first test run exposed a DataStore singleton-lifecycle failure; after waiting for cancelled scopes to finish, the focused AppBuilderPromptPersistenceTest passed 1/1 (BUILD SUCCESSFUL). No APK assembly was run.
- This is a test-only source change; no app runtime code, user data, APK, phone, or package identity changed. Existing Android source is already uncommitted on local `codex/aura-original`, HEAD `471ef9d`, no remote. The test file remains uncommitted and was not installed.
- The exact owner-approved APK SHA `3FB0AF7496A94E53218BB3BBE7C7AE83056256579D47093445D3D38576F7B952` is still absent; ADB still lists no device. No backup/install/device test occurred.
- Next: restore the complete Android Gradle root/wrapper from the original verified source checkout without overwriting this workspace, rerun the focused test and relevant regression suite, build only if canonical package/signing is available, then reconnect the Honor and perform the approved backup/identity/install/draft-reopen test. A different APK hash requires its own approval before installation.

## Android voice-path audit and regression run — 2026-11-12

- Reviewed the current wake capture path from Vosk partials through Android SpeechRecognizer final/alternatives, WakePhraseSession, deterministic fast-answer routing, `AgentOrchestrator.runVoice`, and serialized TTS reply playback. The code contains explicit transcript merging, arithmetic fast-path and final-speech recovery; inspection alone cannot prove those work with the Honor microphone. No speech-recognition or TTS runtime code was changed in this turn because there is no new device transcript/log evidence identifying the failing stage.
- The draft persistence test now waits for each DataStore scope to cancel and join before recreating the store. Focused test: `:app:testDebugUnitTest --tests com.aura.ai.data.settings.AppBuilderPromptPersistenceTest` passed 1/1. Full app regression: `:app:testDebugUnitTest` passed **754 tests, 0 failures, 0 errors, 0 skipped**. Gradle wrapper succeeded when `GRADLE_USER_HOME` was redirected to the ignored workspace cache `.aura-gradle-cache`. A combined command that included `:aura-voice:testDebugUnitTest` did not run because this current checkout has no `:aura-voice` Gradle project; the valid app-only command passed.
- `git diff --check` passed. No APK was assembled or installed. `adb devices -l` lists no Honor. The exact previously approved APK SHA `3FB0AF7496A94E53218BB3BBE7C7AE83056256579D47093445D3D38576F7B952` is still unavailable, so there was no app-data backup, signer/package comparison, or draft reopen test on-device.
- Files changed in this turn: `android/app/src/test/java/com/aura/ai/data/settings/AppBuilderPromptPersistenceTest.kt` (test only), plus `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, and `NEXT_STEPS.md`. The pre-existing local code changes remain uncommitted on `codex/aura-original`, HEAD `471ef9d`; this checkout has no Git remote. No app source was pushed and `main` remains untouched. GitHub handover is updated separately on `integration/aura-voice-consolidation`.
- Next: reconnect Honor and restore the exact approved APK if that approval is still to be used; verify hash, package and signer; back up the existing Aura data; install in place; then test drafts across close/reopen and collect the actual visible transcript/audio outcome for wake, one arithmetic turn, a follow-up and barge-in. Do not claim device voice is fixed from JVM tests.

## Local Ollama Builder timeout repair — 2026-11-12

- The owner approved installing only APK SHA-256 `3FB0AF7496A94E53218BB3BBE7C7AE83056256579D47093445D3D38576F7B952`, conditional on data backup and package/signature verification. That exact artifact was absent from the workspace, Desktop, and Downloads. No substitute was installed.
- Changed `android/app/src/main/java/com/aura/ai/data/remote/ProviderChatRouter.kt`: raised the text-mode local attempt cap before configured cloud fallback from 45 to 180 seconds, still bounded by the user's configured request timeout. The separate hands-free local timeout remains 30 seconds when a backup provider exists and 60 seconds when local-only.
- Updated `android/app/src/test/java/com/aura/ai/data/remote/ProviderChatRouterTest.kt`: timeout expectations now match the configured 120-second timeout; added a Qwen 4B case verifying a configured 600-second request receives the 180-second local cap and returns a local result without calling cloud.
- Verification: `ProviderChatRouterTest` 9/9 and `AppBuilderProviderPolicyTest` 8/8 passed. Full `:app:testDebugUnitTest` passed **755 tests, 0 failures, 0 errors, 0 skipped**. `git diff --check` passed (only line-ending notices). The first focused Gradle invocation was interrupted during Kotlin compilation and is not counted; the successful retry completed in 5m14s, and the full suite completed in 1m34s.
- These are automated routing/policy tests. No live Builder UI generation was run in this turn; creation of generated files and full Builder workflow are not newly verified. No APK was built or installed in this turn.
- `adb devices -l` lists no Honor. No app-data backup, installed package/signer check, install, draft close/reopen device test, or mic/voice acceptance occurred. Available debug APK is `com.aura.ai.debug` and is not update-compatible with original Aura. Do not install it as a substitute.
- Files changed: `ProviderChatRouter.kt`, `ProviderChatRouterTest.kt`, `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, and `NEXT_STEPS.md`. Existing unrelated dirty/untracked files were preserved.
- Local Git remains branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no configured remote. No commit or source push was made; production `main` is unchanged. The GitHub integration branch receives a handover-only entry.
- Next: recover the exact approved APK or request approval for a new exact hash; reconnect Honor; verify package, signer, and backup before any in-place install. Then test draft persistence and a short local Qwen generation through Aura, including generated file, preview/export, and elapsed time. Keep voice and local/cloud failover device checks pending until run.

## Builder-specific timeout setting — 2026-11-12

- Follow-up inspection showed why the prior router cap was insufficient for local Builder builds: AppBuilderProviderPolicy disables hosted fallback for local generation, so there is no next provider and ProviderChatRouter uses the configured timeout. That setting defaults to 120 seconds, below the earlier measured ~127-second Qwen 4B cold generation.
- Added a dedicated, persisted App Builder timeout with a 180-second default and 30–600 second range in the Builder UI. Local generation reads this Builder-only value. The general chat timeout and AppBuilder's no-paid-cloud-fallback behavior remain unchanged. Existing saved chat timeout is preserved; the new preference defaults when absent. Hands-free timeout logic remains unchanged.
- Files changed in this follow-up: `android/app/src/main/java/com/aura/ai/data/settings/SettingsRepository.kt`, `android/app/src/main/java/com/aura/ai/builder/AppBuilderRepository.kt`, `android/app/src/main/java/com/aura/ai/ui/builder/AppBuilderViewModel.kt`, `android/app/src/main/java/com/aura/ai/ui/builder/AppBuilderScreen.kt`, `android/app/src/test/java/com/aura/ai/builder/AppBuilderProviderPolicyTest.kt`, and `android/app/src/test/java/com/aura/ai/data/settings/T1000SettingsDefaultsTest.kt`.
- Focused Gradle checks passed for `AppBuilderProviderPolicyTest` and `T1000SettingsDefaultsTest`. Full `:app:testDebugUnitTest` passed **755 tests, 0 failures, 0 errors, 0 skipped**. `git diff --check` passed; Git printed only line-ending notices. No APK assembly was run.
- These automated results verify compilation and JVM policy behavior, not live Builder generation, persistence after app restart on Android, HTML preview/export, or local Qwen timing from the app.
- No Honor is connected to ADB. The exact approved APK SHA `3FB0AF7496A94E53218BB3BBE7C7AE83056256579D47093445D3D38576F7B952` remains unavailable. No data backup, signature/package check, install, or device test occurred. No different APK was substituted.
- GitHub handover-only commit: `b9f332094d504e35c37cf622bf033a44ff2e2549` on `integration/aura-voice-consolidation`; it records this update but does not contain local code. Local Git remains `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no remote. No source push or main merge occurred.
- Next: restore the exact approved APK or obtain approval for a newly built original-package APK with verified matching signature, reconnect Honor, back up data, and test the Builder timeout setting across relaunch. Then test a short local Qwen build through Aura and verify HTML file creation, preview/export, and elapsed time.

## Timeout error guidance follow-up — 2026-11-12

- Timeout errors in App Builder now direct the user to the Builder-specific “Build time limit” control. Updated the existing regression assertion.
- Focused `AppBuilderProviderPolicyTest` passed; the full `:app:testDebugUnitTest` suite passed again: **755 tests, 0 failures/errors/skips**. No APK assembly or device test was run.
- GitHub handover-only commit: `625f3ca0c73a23390a51c723caa9a35e30be672e` on `integration/aura-voice-consolidation`; local implementation code was not pushed. Local source remains on `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no remote.

## Approved draft-save APK installation attempt — 2026-11-12

- Owner approved only SHA-256 `3FB0AF7496A94E53218BB3BBE7C7AE83056256579D47093445D3D38576F7B952` for install, after backup and package/signature verification.
- The exact APK is not available in this checkout. Checked `.aura-installed.apk`, `.aura-tmp/installed-aura-base.apk`, `.aura-tmp/installed-base.apk`, `.aura-tmp/installed-current.apk`, and `android/app/build/outputs/apk/debug/app-debug.apk`; none matches the approved hash. The available debug APK is `com.aura.ai.debug`; no substitute was used.
- `adb devices -l` lists no devices. No app-data backup, installed package/signer check, install, or draft close/reopen test could be performed.
- No source or device data was changed. Local Git is `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`; no configured remote. No tests were run for this install attempt.
- Next: reconnect the Honor and restore the exact approved APK file. Then verify its hash, package and signer against the installed original Aura, make and validate a fresh data backup, install in place, and test draft persistence. Do not substitute another build or install the `.debug` app.

## Android interim transcript correction — 2026-11-12

- Voice-path review found `HandsFreeTranscriptMerger.bestPartial` retained the longest interim hypothesis, even when Android later emitted a shorter corrected hypothesis. The live transcript and final-selection context could therefore retain stale words. It now uses the latest nonblank platform partial and retains the previous value only when a blank partial arrives.
- Changed source: `android/app/src/main/java/com/aura/ai/voice/HandsFreeTranscriptMerger.kt`; regression coverage: `android/app/src/test/java/com/aura/ai/voice/HandsFreeTranscriptMergerTest.kt`. Existing incomplete-fragment guard and other user changes were preserved.
- Verification: focused `HandsFreeTranscriptMergerTest` passed **19/19**. Full `:app:testDebugUnitTest` passed **755 tests, 0 failures, 0 errors, 0 skipped, 172 suites**. `git diff --check` passed (Git emitted only line-ending normalization warnings).
- This verifies transcript-policy logic only. No APK was built or installed, ADB lists no Honor, and actual microphone/ASR correction, wake detection, response audio, interruptions, and draft persistence remain unverified.
- Local files updated: `HandsFreeTranscriptMerger.kt`, `HandsFreeTranscriptMergerTest.kt`, `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, `NEXT_STEPS.md`. Existing unrelated work remains intact.
- Local branch/commit: `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`; no configured remote, so no source commit/push was made. GitHub integration handover remains unchanged; its update was rejected after an attempted replacement payload contained an undefined value. Do not retry unless the exact current file content can be preserved and the user authorizes the safe update.
- Next: test the new partial-correction behavior on the original Aura app on the Honor using a verified, update-compatible APK and a fresh data backup. Continue investigating the full voice pipeline from transcript to response/TTS; this change alone does not establish reliable conversation.

## Windows conversation-history verification — 2026-11-12

- Read-only inspection confirmed the PC companion already stores up to its configured bounded history in browser `localStorage`, restores the active conversation, lists recent conversations in a searchable sidebar, can reopen a saved conversation, and copies an individual message or the whole transcript. The history label correctly says “Saved in this browser only”; it does not sync with Android. Android Room currently retains one flat message transcript and its chat screen has search/copy controls; separate Android conversation sessions are not established.
- Web verification: `node --test --test-isolation=none app/simple-arithmetic.test.mjs` passed **13/13** tests (including transcript formatting, voice-selection policy, wake/arithmetic, interruption/echo policy); `pnpm.cmd typecheck` passed. Local preview GETs to ports 3008 and 3009 returned HTTP 200 with 24,875-byte HTML responses.
- Browser-level persistence/reopen/search/copy interactions were not exercised. The listed Chrome window was minimized on a different page; it was left untouched. No mic/audio or remote-provider request was made.
- No source code changed in this verification pass. The earlier Android interim transcript change remains documented above. Local handover/status/voice/next-step files were updated with these test results.
- Git remains `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, without a configured remote. No commit, source push, APK build, phone backup/install, or main merge occurred. GitHub handover was not changed; the previous external write was rejected because its replacement content would have been undefined, and was not retried.
- Next: exercise PC history save/reopen/search/copy in the Aura browser without disturbing existing tabs; test mobile transcript retention/search/copy on the Honor after the exact approved APK and device are available; investigate cross-device history only with a safe, approved sync design. Continue on device with the full wake → transcript → model → spoken reply → follow-up/interruption acceptance path.

## Speech-recognition language selection — 2026-11-12

- Added a persisted Android speech-recognition language preference, initially `en-ZA`, with selectable System, English (South Africa), English (UK), English (US), and Austrian German options. This is separate from Aura's TTS voice selection and does not change the configured voice.
- `SpeechToText` now resolves the selected language and passes it to Android speech recognition; the selected language is also used by the existing offline-English availability policy. Preference uses DataStore; no Room/database migration was made.
- Changed files: `android/app/src/main/java/com/aura/ai/data/settings/SpeechRecognitionLanguagePolicy.kt`, `SettingsRepository.kt`, `android/app/src/main/java/com/aura/ai/voice/SpeechToText.kt`, `android/app/src/main/java/com/aura/ai/ui/settings/SettingsViewModel.kt`, `SettingsScreen.kt`, `android/app/src/test/java/com/aura/ai/data/settings/SpeechRecognitionLanguagePolicyTest.kt`, and `T1000SettingsDefaultsTest.kt`. Updated continuity files: `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, `NEXT_STEPS.md`.
- Verification: focused `SpeechRecognitionLanguagePolicyTest` passed **4/4** and `T1000SettingsDefaultsTest` passed **9/9**. Full `:app:testDebugUnitTest` passed **760 tests, 0 failures, 0 errors, 0 skipped** across 173 suites. `git diff --check` passed; Git reported only line-ending notices. Source/Kotlin and unit-test compilation succeeded. No APK assembly was run.
- This verifies the language-selection policy and JVM regression suite only; it does not prove Android's speech provider supports each locale or that speech recognition accuracy improved on the Honor.
- The exact owner-approved APK SHA `3FB0AF7496A94E53218BB3BBE7C7AE83056256579D47093445D3D38576F7B952` is absent from this workspace. Existing APK output hashes do not match. `adb devices -l` lists no device. No backup, install, or physical speech test occurred; no substitute APK was used.
- Local Git remains branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`; no remote is configured. No commit or push was made; existing user changes remain in the working tree.
- Next: reconnect the Honor and restore the exact approved APK, or obtain approval for a newly built original-package APK; verify package/signature and back up data before installation. Test language selection persistence and actual captured transcripts with `en-ZA`, then compare other available choices. Keep voice recognition accuracy marked unverified until these device tests pass.

## Speech-language preference persistence regression — 2026-11-12

- Added SpeechRecognitionLanguagePersistenceTest to verify the DataStore preference survives store recreation and that a missing/invalid choice resolves to the English (South Africa) default. This tests local preference storage behavior; no production schema changed.
- Added file: android/app/src/test/java/com/aura/ai/data/settings/SpeechRecognitionLanguagePersistenceTest.kt.
- Focused persistence test passed **1/1**. Full :app:testDebugUnitTest passed **761/761**, 0 failures, 0 errors, 0 skipped across 174 suites. git diff --check passed with line-ending notices only.
- No APK assembly or phone test was run. The exact approved APK remains unavailable and ADB still lists no device. Git remains codex/aura-original at 471ef9d4c34bc62758908b9efe1f5dff2af54941, without a remote; no commit or push.
- Next: verify the saved locale through Aura's UI on the Honor with a verified, approved, update-compatible build, then compare actual transcripts. Do not claim voice recognition improved until device evidence exists.

## Approved artifact search follow-up — 2026-11-12

- Searched Android build outputs and the user's Downloads for the exact approved SHA-256; no matching APK was found. A broader recursive Desktop scan was stopped because the project tree made it slow; it produced no matching result before cancellation.
- Latest ADB check remains empty. No install or backup was attempted.
- Build configuration observed in android/app/build.gradle.kts: release application ID is com.aura.ai; debug appends .debug (com.aura.ai.debug). Release signing is configured only when the CM_KEYSTORE_PATH/CM_KEY_* variables are present. This is project configuration, not proof of the package or signer currently installed on the Honor.

## Memory safety and retrieval regression coverage — 2026-11-12

- Audited existing memory rather than introducing a duplicate store. Windows memory is browser-local under aura-saved-memory-v1, capped at 80 entries/400 characters, editable/removable in the Memory view, and retrieves up to 8 lexical matches for the current prompt. It rejects credential-like notes. Android already has Room-backed MemoryEntity/MemoryRepository and AgentPrompts includes relevant memories; Android memory is not synchronized with the PC browser.
- Added 3 regression tests in app/simple-arithmetic.test.mjs covering explicit preference/project capture, credential rejection/malformed stored data filtering, deduplication, 80-item bounds, and relevant retrieval. No production memory storage, database or user data changed.
- Verification: node --test --test-isolation=none app/simple-arithmetic.test.mjs passed **16/16**; pnpm.cmd typecheck passed (exit 0).
- Existing memory remains local to each platform. No UI/browser or real cross-device sync test was performed; synchronization is not implemented or claimed.
- Files changed this task: app/simple-arithmetic.test.mjs plus AI_HANDOVER.md, PROJECT_STATUS.md, VOICE_TESTS.md, NEXT_STEPS.md. Earlier speech-language source/test changes remain documented above.
- Git remains codex/aura-original at 471ef9d4c34bc62758908b9efe1f5dff2af54941, without a configured remote; no commit/push. The exact approved APK is absent; ADB lists no device. No APK was built or installed.
- Next: when a trusted, secure sync endpoint is explicitly configured, design opt-in cross-device memory sync with account isolation, encryption, deletion propagation, stale-fact handling, and no credential or authorization memory. Meanwhile validate the existing Memory UI and memory recall on actual PC/phone clients; do not claim either UI behavior or cross-device memory acceptance from unit tests alone.

## PC speech-recognition language control — 2026-11-12

- Added `app/speech-recognition-language.ts` with a persisted recognition-language policy: System, English (South Africa), English (UK), English (US), and Austrian German. This is separate from TTS and does not change the selected voice.
- Updated `app/use-hands-free.ts` to initialize browser recognition from the saved choice (default `en-ZA`), apply it to recognition and offline-pack checks, and fall back to `en-US` only if the browser rejects the selected locale. Changing locale restarts recognition; offline locale changes are accepted only if pack setup succeeds.
- Updated `app/page.tsx` with the Speech recognition language control and browser fallback/offline availability explanation. Added locale selection/fallback coverage to `app/simple-arithmetic.test.mjs`.
- Verification: `node --test --test-isolation=none app/simple-arithmetic.test.mjs` passed 18/18; `pnpm.cmd typecheck` passed (exit 0); `git diff --check` passed (line-ending notices only). Webpack production build passed and emitted 20 routes; initial restricted invocation failed with Windows `spawn EPERM`, authorized retry succeeded. Temporary local preview confirmed default South African English, switching to US English, persistence after reload, and separate TTS settings. No mic permission was granted or speech captured.
- Limits: locale policy and UI persistence are tested, but browser ASR locale support, accuracy, offline pack download, wake detection and real voice conversation are not. No Honor was connected; the exact approved APK SHA `3FB0AF7496A94E53218BB3BBE7C7AE83056256579D47093445D3D38576F7B952` remains unavailable. No APK was built/installed and no phone data was touched.
- Files changed for this task: `app/speech-recognition-language.ts`, `app/use-hands-free.ts`, `app/page.tsx`, `app/simple-arithmetic.test.mjs`, `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, `NEXT_STEPS.md`. Existing unrelated work was preserved. `next-env.d.ts` was checked and retains its pre-build `.next-aura-echo-guard-final/types` imports.
- Git: local branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no configured remote. No commit/push; GitHub handover unchanged.
- Next: test real PC browser microphone recognition with explicit permission in English (South Africa), compare another locale, and verify browser fallback/offline-pack behavior. Keep Android locale, wake, multi-turn voice, interruption, TTS and device acceptance pending the approved build and Honor.

## Current Windows Ollama route check — 2026-11-12

- Read-only check on this PC: Ollama CLI is `0.40.16`; installed models are `qwen3:1.7b` and `qwen3:4b-q4_K_M`; `ollama ps` showed no model loaded at initial check. `http://127.0.0.1:11434/api/tags` returned both models. The previously saved LAN endpoint `http://192.168.8.18:11434/api/tags` actively refused the connection.
- End-to-end local inference through the running Aura web route at `http://127.0.0.1:3008/api/ollama/chat` passed: Qwen 1.7B returned `AURA LOCAL ROUTE OK`, stream completed, HTTP 200, elapsed 6.2 seconds. No cloud provider or API key was used. This verifies the PC local chat proxy, not Android access or the App Builder's generated-file workflow.
- `adb devices -l` remains empty. The exact install-approved draft APK SHA `3FB0AF7496A94E53218BB3BBE7C7AE83056256579D47093445D3D38576F7B952` was not found in checked Android output/Downloads paths. No backup, install or phone-data change occurred.
- Android unit-suite attempt: `.\gradlew.bat :app:testDebugUnitTest` from `android/` failed because the wrapper is at repository root. Retrying from root reached the wrapper but stopped on access denied for `%USERPROFILE%\.gradle\wrapper\dists\gradle-9.6.0-bin\...zip.lck`; no tests ran in this attempt. Do not alter the shared Gradle cache to bypass this without authorization. Previously recorded suite results remain historical, not a fresh pass for this turn.
- No source code changed in this diagnostic task. Continuity files updated: `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, `NEXT_STEPS.md`. Local Git is `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, with no remote; no commit or push.
- Next: preserve the working PC loopback route. For Android, reconnect the Honor and identify its current private-Wi-Fi route; the old `.18` address is not reachable from this PC, and no firewall or unauthenticated network listener was changed. Restore the exact approved APK before install. Separately run App Builder from Aura on the Honor and confirm a generated file/preview before claiming its timeout is fixed. Resolve Gradle test execution through a project-local cache only if dependencies are available without changing the shared user cache.

## PC hands-free transcript preview and approved APK install attempt — 2026-11-12

- Added a short-lived “Heard” preview to the Windows hands-free screen. In standby it only displays repeated wake-phrase candidates (and hides ordinary ambient speech); in command mode it displays a recognition candidate and prefers a locally answerable arithmetic candidate when one is present. The preview expires after about 1.8 seconds and is not added to saved chat history unless the utterance is separately accepted as a command.
- Changed files: `app/hands-free-policy.ts`, `app/use-hands-free.ts`, `app/page.tsx`, `app/globals.css`, and `app/simple-arithmetic.test.mjs`; continuity files updated: `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, `NEXT_STEPS.md`.
- Verification: `node --test --test-isolation=none app/simple-arithmetic.test.mjs` passed **20/20**; `pnpm.cmd typecheck` passed (exit 0); `git diff --check` passed (Git emitted line-ending notices only). These are automated/policy checks; no browser microphone capture, real transcript, or UI interaction test was run.
- Owner approved installation only for APK SHA-256 `3FB0AF7496A94E53218BB3BBE7C7AE83056256579D47093445D3D38576F7B952`. A recursive scan of project APKs found no matching file. `adb devices -l` lists no device. No data backup, install, or device test was performed; no other APK was substituted.
- Git branch is `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`; `git remote -v` returned no configured remote. Existing dirty and untracked user changes are preserved; no commit or push was made.
- Remaining: test the temporary preview in a PC browser with microphone access; restore the exact approved APK and reconnect the Honor, then verify hash, package/signature, back up existing app data, install, and test draft persistence. Do not report physical-device success before those checks.

## App Builder default timeout increase — 2026-11-12

- Raised `T1000Settings.DEFAULT_APP_BUILDER_TIMEOUT_SECONDS` from 180 to the existing allowed maximum of 600 seconds (10 minutes), so profiles without an explicit saved timeout do not stop local Qwen builds at three minutes. Explicitly saved timeout preferences remain unchanged. Provider routing remains local-only for an Ollama build; this does not enable paid fallback.
- Updated `AppBuilderProviderPolicyTest` to assert the new default and the existing 30–600 second bounds.
- Changed files: `android/app/src/main/java/com/aura/ai/data/settings/SettingsRepository.kt`, `android/app/src/test/java/com/aura/ai/builder/AppBuilderProviderPolicyTest.kt`; updated continuity files: `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, `NEXT_STEPS.md`.
- Verification: `:app:testDebugUnitTest --tests com.aura.ai.builder.AppBuilderProviderPolicyTest --no-daemon --offline -Pkotlin.compiler.execution.strategy=in-process` **passed 8/8**. Android app and unit-test Kotlin compilation completed; Gradle reported `BUILD SUCCESSFUL in 10m 45s`. The project-local Gradle cache was used. The build emitted existing Kotlin/Android deprecation warnings and could not write the global Android analytics setting; these did not fail compilation/tests. `git diff --check` passed with line-ending notices.
- No actual App Builder generation request was run; the change improves the default request budget but does not prove that a real Qwen build completes within 10 minutes or produces valid HTML. No APK was assembled or installed.
- Exact separately approved phone-test APK SHA `3FB0AF7496A94E53218BB3BBE7C7AE83056256579D47093445D3D38576F7B952` is not present in the workspace, and `adb devices -l` has no Honor. No backup or installation occurred.
- Git: branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no remote. No commit/push; pre-existing worktree changes were preserved. An initial test invocation did not yield a fresh report, and a subsequent PowerShell argument quoting error selected a nonexistent Gradle task; the final corrected invocation above is the verified run.
- Next: open Aura App Builder on an available Android device, check whether the user has an explicitly saved timeout (preserve it; select 600 seconds if desired), and run a short local Qwen generation. Verify both completion time and that the resulting HTML file/preview is actually created. Continue phone draft-persistence tests only after the exact approved APK and Honor are available.

## Local App Builder generation reproduction and output-budget repair — 2026-11-12

- Reproduced local App Builder-style generation against the PC's already running Ollama API (`http://127.0.0.1:11434/api/chat`) with `qwen3:1.7b`, `num_ctx=4096`, `think=false`, and `keep_alive=0`. With the former 512-token cap the model took 128 seconds, returned 1,605 characters, stopped because of `length`, and left the HTML incomplete. This shows that increasing the timeout alone does not fix the truncation.
- Increased `AppBuilderGenerationPolicy.MAX_OUTPUT_TOKENS` from 512 to 1,024. Updated the compact-budget policy assertion. The new direct local request completed in 177 seconds, returned 2,938 characters, stopped normally, and contained a complete `<html>...</html>` document. Ollama unloaded the model after the request. This was one constrained direct API generation, not an app file persisted by Aura's Android Builder.
- Combined with the previous change, the default Builder timeout is 600 seconds only where no timeout was explicitly saved; explicitly saved choices are preserved. Local build routing continues not to fall back to paid cloud.
- Changed Android source/test: `android/app/src/main/java/com/aura/ai/builder/AppBuilderRepository.kt`, `android/app/src/main/java/com/aura/ai/data/settings/SettingsRepository.kt`, and `android/app/src/test/java/com/aura/ai/builder/AppBuilderProviderPolicyTest.kt`. Prior same-session PC speech-preview files remain changed: `app/hands-free-policy.ts`, `app/use-hands-free.ts`, `app/page.tsx`, `app/globals.css`, `app/simple-arithmetic.test.mjs`. Continuity files updated: `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, `NEXT_STEPS.md`.
- Verification: `:app:testDebugUnitTest --tests com.aura.ai.builder.AppBuilderProviderPolicyTest --no-daemon --offline -Pkotlin.compiler.execution.strategy=in-process` passed **8/8** after the output-budget change; Android Kotlin app and test sources compiled. Gradle reported success; this repeated compile took **28m32s**. The 20-case PC policy Node suite, TypeScript typecheck, and diff check from the prior speech-preview change passed. Direct model test: 512-token run **failed HTML completeness**; 1,024-token run **passed HTML completeness** (177 seconds). Existing compiler deprecation and Android global analytics write warnings remain non-fatal.
- Remaining: the Android `AppBuilderRepository`/UI still has not been exercised on a connected Honor, so app-private file creation, preview rendering, and saved timeout behavior are unverified. The exact owner-approved APK SHA `3FB0AF7496A94E53218BB3BBE7C7AE83056256579D47093445D3D38576F7B952` is missing; ADB lists no device. No APK, backup, install, or phone data change occurred.
- Git remains `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no configured remote. No commit/push; existing worktree changes remain intact.
- Next: on the Honor, verify whether App Builder has an explicitly saved timeout; preserve it and choose 600 seconds if desired. Build a concise app with local Qwen, verify the file exists in the Builder's app storage, open its preview, and capture elapsed time. Repeat on the user's chosen 4B model only if appropriate. Separately restore the exact approved APK and reconnect the Honor before draft-persistence installation tests.

## Local PC preview smoke check — 2026-11-12

- The existing Next.js Aura app was not listening on ports 3008, 3009, 3000, or 3001. Initial sandboxed `pnpm.cmd dev --port 3008` failed with Windows `spawn EPERM`. After checking Next 16.3.3's `generate-agent-files.js` (the current managed rules block was already present), the existing app was started with the approved local execution path and explicitly bound to `127.0.0.1`.
- Next reported `Local: http://127.0.0.1:3008` and `Network: http://127.0.0.1:3008`; an HTTP GET returned **200** and **30,456 bytes**. The dev server remains running for local use. No public deployment or phone/LAN endpoint is claimed.
- Browser automation via CUA timed out twice before and after server startup. Therefore no visual UI, microphone permission, wake phrase, conversation, transcript persistence, or copy interaction was tested. HTTP availability is only a server smoke check.
- No Next source or `AGENTS.md`/`CLAUDE.md` changes were made for this check. The Android App Builder source/test change remains as recorded above: 600-second default for unset timeout, 1,024-token output cap; focused Android policy suite passed 8/8. Direct local Qwen 1.7B generation produced complete HTML in 177 seconds, but Aura Android's saved file/preview flow remains untested.
- Exact approved phone APK SHA `3FB0AF7496A94E53218BB3BBE7C7AE83056256579D47093445D3D38576F7B952` is absent; ADB lists no Honor. No backup or installation occurred.
- Git branch/HEAD remain `codex/aura-original` / `471ef9d4c34bc62758908b9efe1f5dff2af54941`, without a remote; no commit or push. Existing worktree modifications remain preserved.
- Next: open `http://127.0.0.1:3008` in the PC browser and exercise the actual page; grant microphone only if explicitly required for voice testing. Test hands-free, live transcript, copy/history, and Builder file/preview separately. Keep physical phone acceptance pending the exact approved APK and a connected Honor.

## Approved draft-save APK installation attempt — 2026-11-12

- Owner approved installing the exact draft-save APK with SHA-256 `3FB0AF7496A94E53218BB3BBE7C7AE83056256579D47093445D3D38576F7B952`, after backing up app data.
- Honor reconnected over Wireless debugging: `adb-AYAV6R3707021141-9Vd6ZA (2)._adb-tls-connect._tcp`. Read-only package inspection shows `com.aura.ai.debug`, versionName `1.0.0`, versionCode `1`, last update `2026-11-12 09:06:13`. No uninstall, install, app-data backup, or data change was made.
- The exact approved APK is not present in the active project, Downloads, Desktop, or Codex artifact locations searched. The current `android/app/build/outputs/apk/debug/app-debug.apk` is a different artifact (SHA-256 `FD5990AE32E8B89DB41283261AD776C9D4F03594AF69E5639997215A059C3FDD`); it was not substituted. The unsigned release artifact is also different and cannot be used as an update.
- Consequently, no APK signature/package verification, backup, install, or draft-persistence device test occurred. Existing app/data were left untouched.
- Changed documentation only: `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, `NEXT_STEPS.md`. No code changed. Automated tests: not run (no implementation change); device install test: blocked before install by missing exact APK.
- Git: branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no configured remote. No commit/push; existing source changes remain intact.
- Next: restore the exact approved APK file or provide approval for a newly verified APK hash. Then back up app data, verify package/signature compatibility, update without uninstall/clear-data, and test draft persistence across force-stop/reopen.

## PC hands-free segmented wake/command fix — 2026-11-12

- Traced the web speech path in `app/use-hands-free.ts` and `app/hands-free-policy.ts`. When the browser finalized “Yo, yo, yo” and the following command in separate results, standby selection only accepted another wake-token continuation; it discarded normal command text before the existing pending-wake join could run. This could leave a wake phrase accepted while the user's question was silently lost.
- Changed pending-wake selection to accept the next ordinary speech result as the command, preferring a deterministic local command candidate when present. The temporary transcript preview now also shows that command while the wake phrase is pending. The existing 4-second pending-wake window and normal standby privacy behavior are unchanged.
- Files changed: `app/hands-free-policy.ts`, `app/use-hands-free.ts`, `app/simple-arithmetic.test.mjs`, `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, `NEXT_STEPS.md`.
- Regression coverage simulates “Yo, yo, yo” and “what is five plus five?” arriving as separate final results, confirms the next utterance is selected and joined with the wake phrase, and confirms the deterministic arithmetic answer remains `10`. One initial test fixture incorrectly expected “what is five plus five?” to lose priority to a less clear alternative; the fixture was corrected to use a genuinely invalid first candidate.
- Verification: `node --test --test-isolation=none app/simple-arithmetic.test.mjs` passed **22/22**. `pnpm.cmd typecheck` passed. The local `http://127.0.0.1:3008/` page loaded; a read-only DOM snapshot showed the existing Aura page and hands-free control, and browser console inspection returned no warning/error entries. No microphone permission was granted and no audio was captured, so actual recognition/wake/voice/interrupt acceptance is still unverified.
- Device: Honor is reachable again, but the exact APK previously approved for installation (`3FB0AF7496A94E53218BB3BBE7C7AE83056256579D47093445D3D38576F7B952`) is missing. No APK/data backup/install was performed. Installed package remains `com.aura.ai.debug` v1.0.0; current debug output is a different hash and was not substituted.
- Git: branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no configured remote. No commit/push; pre-existing edits were preserved.
- Next: have the owner try “Yo, yo, yo, what is five plus five?” on the PC preview with its mic permission already granted; capture the displayed transcript and spoken answer. Then retrieve the exact approved APK or obtain approval for a new verified hash, and run the Honor backup/update/draft-persistence test.

## Honor-to-PC Ollama reachability verification — 2026-11-12

- Rechecked the current network read-only: PC Wi-Fi is `192.168.8.18/24`; Honor Wi-Fi is `192.168.8.6/24`. Ollama 0.40.16 listens on `0.0.0.0:11434`, and `ollama list` shows `qwen3:1.7b` and `qwen3:4b-q4_K_M`.
- Direct no-proxy PC request to `http://192.168.8.18:11434/api/tags` returned HTTP 200. An HTTP/1.1 GET from the Honor using Android `toybox nc` also returned HTTP 200 and listed both models. The earlier Windows `Invoke-WebRequest` failure was caused by the configured local HTTP proxy (`127.0.0.1:9`); it is not evidence that the LAN endpoint is down. No proxy, firewall, or server binding was changed.
- Read-only inspection of the installed debug app's DataStore found `ollama_base_url=http://192.168.8.18:11434` and `selected_model=qwen3:4b-q4_K_M`; settings were not edited. A short direct request to the PC LAN Ollama API generated `connected.` with Qwen 3 4B, HTTP 200, 23.21 seconds, normal stop; `keep_alive=0` was used and `ollama ps` was empty afterward.
- Android `toybox nc` is only suitable for this quick GET: a raw POST attempt returned HTTP 499 because the tool closed the socket while generation was running. This does not establish app failure or success. The phone was at the lock screen (`uiautomator` tree root was System UI); the Aura UI/network repository path itself was not exercised. No mic, chat history, app data, permissions, or installed APK were changed.
- Files changed this task: documentation only — `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, `NEXT_STEPS.md`. The prior PC segmented-wake fix remains in `app/hands-free-policy.ts`, `app/use-hands-free.ts`, and `app/simple-arithmetic.test.mjs`; this turn made no source-code changes. No automated suite was rerun; `git diff --check` passed (line-ending conversion warnings only).
- Device/package: ADB sees Honor `CRT_NX1`; installed `com.aura.ai.debug` remains v1.0.0. The exact owner-approved draft-save APK SHA `3FB0AF7496A94E53218BB3BBE7C7AE83056256579D47093445D3D38576F7B952` is still missing; no backup/install was performed.
- Git: branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no configured remote. No commit/push; existing worktree changes were preserved.
- Next: after the owner unlocks the Honor and opens Aura, trigger a short in-app Ollama connection/chat check and verify the visible answer with the selected 4B model. For draft persistence, restore the exact approved APK or get approval for a new hash; do not install a different build under the old approval.

## Android Ollama client-path source audit — 2026-11-12

- Read-only audit of the current Android path: the manifest permits the configured local HTTP URL; `OllamaRepository` validates the saved physical-PC URL and sends `/api/version`, `/api/tags`, and `/api/chat` to that host using full `@Url` endpoints. The saved `192.168.8.18:11434` does not trigger loopback recovery or the 11435 alternate-port path. The selected `qwen3:4b-q4_K_M` is present in the fetched tag list.
- A second direct HTTP/1.1 request from the Honor to `http://192.168.8.18:11434/api/version` returned HTTP 200 with Ollama `0.40.16`. This complements the prior phone `/api/tags` 200 and short 4B generation from the PC LAN endpoint.
- Device UI remains locked: `dumpsys window` reports `mDreamingLockscreen=true`; no Aura foreground voice service was visible in the filtered service list. This is why we still cannot verify the app's Retrofit/chat flow or mic state. No unlock/PIN bypass, app setting change, permission change, firewall modification, APK install, or app-data change occurred.
- Code finding: source-level URL handling matches the verified PC endpoint; no new source fix was warranted from current evidence. No automated Gradle test was run this task. The raw Android `toybox nc` POST 499 remains a client limitation and was not treated as a test of Aura.
- Files changed: `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, `NEXT_STEPS.md` only. Git branch/HEAD: `codex/aura-original` / `471ef9d4c34bc62758908b9efe1f5dff2af54941`; no remote or commit.
- Next: after the owner unlocks and opens Aura, run a short in-app model discovery and chat turn using the saved local 4B model. Keep installation/draft-persistence pending the exact approved APK or approval for a new hash.

## PC conversation history search/reopen smoke test — 2026-11-12

- Used an isolated hidden tab at the existing local preview `http://127.0.0.1:3008/`; did not alter the user's open 3009 tab. The saved-chat list contained one existing conversation, “what is 5 plus 5?”. Reopening it displayed the stored transcript.
- Searching for `five plus five` retained the matching saved conversation. Searching for a unique no-match phrase hid it and displayed the empty result state; clearing search restored the conversation entry. The filter is transient; no chat was renamed, deleted, or edited.
- The opened transcript contains two identical user/assistant arithmetic exchanges (`what is 5 plus 5?` / `10` each). This may reflect repeated turns; no evidence established that the app duplicated one turn, so it was left intact. Copy buttons are rendered, but they were not clicked to avoid overwriting the user's clipboard. The transcript formatter policy has prior 22/22 suite coverage; this was a browser history/search interaction, not a clipboard integration test.
- No microphone permission, speech recognition, AI request, or TTS was used. Browser UI only.
- Files changed this task: documentation only — `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, `NEXT_STEPS.md`. No source code/test code changed; no automated tests run this turn. Git remains `codex/aura-original` / `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no remote or commit.
- Android in-app Ollama verification remains pending: LAN GETs work and the saved URL/model are correct, but the Honor is still locked. The exact draft-save APK previously approved remains unavailable; no backup/install/data changes.
- Next: verify copy behavior in a dedicated non-user clipboard harness or obtain an explicitly disposable test browser profile. Continue Android in-app model/chat and voice tests after the owner unlocks Aura.

## Approved draft-save APK installation attempt — 2026-11-12

- The owner approved installation and device testing of only the draft-save APK with SHA-256 `3FB0AF7496A94E53218BB3BBE7C7AE83056256579D47093445D3D38576F7B952`, after backing up existing app data.
- The Honor 90 Lite is currently reachable by wireless ADB (`AYAV6R3707021141`, Android 15). The installed original Aura package is `com.aura.ai.debug`, version `1.0.0`, APK signing scheme v2; install time reported by Android is 2026-10-30 and last update 2026-11-12 09:06:13.
- The exact approved APK was not present in the project, Desktop, or Downloads locations searched. The available `android/app/build/outputs/apk/debug/app-debug.apk` is a different artifact: SHA-256 `FD5990AE32E8B89DB41283261AD776C9D4F03594AF69E5639997215A059C3FDD`. Its Gradle metadata identifies `com.aura.ai.debug` v1.0.0. It was not substituted or installed.
- No app-data backup was started, because the approved artifact could not be verified and therefore no update was attempted. No phone data, installation, or app state was changed.
- Draft persistence on the Honor remains unverified. To proceed, provide the exact approved APK at a known path or approve a newly identified APK by its SHA-256; then back up app data, verify package/signature compatibility, install without clearing data, and test draft persistence after closing/reopening Aura.
- Git state: branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`; no remote is configured. Existing user edits remain untouched; no commit or push was made.

## App Builder timeout default regression — 2026-11-12

- Found a stale unit-test expectation: production `T1000Settings.DEFAULT_APP_BUILDER_TIMEOUT_SECONDS` and the UI fallback both use 600 seconds, but `T1000SettingsDefaultsTest` still asserted 180. That contradicted the existing documented six-minute default and could make the relevant regression suite fail.
- Changed only `android/app/src/test/java/com/aura/ai/data/settings/T1000SettingsDefaultsTest.kt` to assert the actual 600-second default. No Android runtime/source behavior, model settings, APK, device data, or permission changed.
- Verification: `:app:testDebugUnitTest --tests com.aura.ai.data.settings.T1000SettingsDefaultsTest --tests com.aura.ai.builder.AppBuilderProviderPolicyTest --tests com.aura.ai.data.settings.AppBuilderPromptPersistenceTest --no-daemon --offline` succeeded in 7m08s. JUnit XML confirms **18 tests, 0 failures, 0 errors, 0 skipped** (9 settings-default, 8 Builder-policy, 1 prompt-persistence). Existing Android/Kotlin deprecation and Android analytics-file access warnings were non-fatal. `git diff --check` reported no whitespace errors; it emitted existing LF/CRLF conversion warnings.
- No APK was assembled, installed, or backed up in this test run. The exact approved draft-save APK remains unavailable; the only project debug output has the different SHA recorded above. Honor was left untouched.
- Files changed this task: the settings-default test and `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, `NEXT_STEPS.md`. Existing unrelated user source changes were preserved.
- Git: `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`; no configured remote, so no commit/push. No commit was made.
- Next: restore the exact approved APK or approve a new build hash before any device update; back up app data, verify signing/package compatibility, and test draft persistence. Separately exercise a real local Builder generation/file preview on the unlocked Honor; automated policy/persistence tests do not prove on-device completion.

## Honor live-state check — local Ollama and saved 402 message — 2026-11-12

- Opened the existing Aura package `com.aura.ai.debug` (v1.0.0) on the unlocked Honor. The Agent screen displayed `PC model · qwen3:4b-q4_K_M`, `Hands-free ON`, and `Ready quietly. Say “Yo, yo, yo.”`. Settings displayed `Currently using local Ollama`; the Builder status displayed `Local Ollama connected · local inference`, the same model, and `http://192.168.8.18:11434`.
- The Agent transcript already contained an Ollama Cloud HTTP 402 error. It was an existing saved message; no evidence shows it was generated during this check. The attempted short chat input did not submit, so an in-app chat generation/provider route is still **unverified**. ADB touch targets became unreliable across orientation changes and the foreground changed while input was being attempted. Input stopped; no outbound message was sent and no app setting/data was changed.
- Independently verified current PC Ollama: version `0.40.16`; `ollama list` shows `qwen3:1.7b` and `qwen3:4b-q4_K_M`; `ollama ps` showed no loaded model; direct no-proxy `GET http://192.168.8.18:11434/api/tags` returned HTTP 200 with both models. This verifies service/model-list reachability, not a fresh Android chat completion.
- No source changed and no new tests were run during this device check. The preceding focused suite remains 18/18 passed as recorded above. No APK was installed and no phone backup/data operation occurred. The approved draft-save APK SHA `3FB0AF7496A94E53218BB3BBE7C7AE83056256579D47093445D3D38576F7B952` is still unavailable; the differing build was not substituted.
- Git: branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`; no remote configured. No commit/push.
- Next: with the Honor left on Aura and stable, perform one fresh in-app local chat completion and confirm whether it returns locally or triggers hosted fallback. Keep the phone install/draft test pending the exact approved APK or approval for a new hash. Continue source work without changing user settings or inferring a pass from the saved 402 message.

## Follow-up: unlocked Aura and Ollama chat verification — 2026-11-12

- The Honor reconnected by Wireless debugging and the owner unlocked it. Opened the original installed Aura package `com.aura.ai.debug` (v1.0.0); no T1000 package was opened, installed, or changed. The app shows the Aura skull, `PC model · qwen3:4b-q4_K_M`, `Hands-free ON`, and `Ready quietly. Say “Yo, yo, yo.”`.
- The Agent screen still displays an earlier saved Ollama Cloud HTTP 402 message. That is historical chat content; this check did not show it being generated by a new request. A draft/input `Hellol` was visible, so it was left untouched. No outbound in-app message was sent and the in-app chat route is not yet verified.
- PC Ollama `0.40.16` is now serving both `http://127.0.0.1:11434/api/tags` and `http://192.168.8.18:11434/api/tags` with HTTP 200. `ollama list` reports `qwen3:1.7b` and `qwen3:4b-q4_K_M`. A short direct local request to `qwen3:4b-q4_K_M` returned exactly `10`. This verifies PC-local inference, not Aura’s in-app request path. An initial transient connection refusal occurred before the service became reachable; the later two tag requests and completion succeeded. `ollama ps` showed the 4B model loaded at 100% CPU/9.2 GB and scheduled to unload after three minutes.
- Read-only GitHub check: `integration/aura-voice-consolidation` currently points to `625f3ca0c73a23390a51c723caa9a35e30be672e`. Its latest Android Actions run (`43215909058`, commit `625f3ca`) is failed; job log retrieval returned 404 and the run has no artifacts. The repository has no published releases. This does not replace the local tested build.
- No app data, settings, permissions, APK, or source code changed in this follow-up. No tests were rerun. Local worktree remains `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941`, with no configured remote and existing user changes preserved. No commit or push.
- Next: complete the pending fresh in-app test after the owner speaks the requested arithmetic phrase; inspect Aura’s new transcript and provider trace, and distinguish it from the saved HTTP 402. Do not install a different APK while the previously approved exact artifact is missing; the newer local candidate still requires approval by its exact hash.

## Phone returned to lock screen; handover publication recheck — 2026-11-12

- ADB still sees the Honor, but it is currently showing the lock screen. The Android notification shade shows an Aura notification reading “Resume hands-free listening” and “Unlock your phone, then tap this notification to open Aura and resume Yo, yo, yo.” The wake-ready UI previously observed is no longer foregrounded; the owner has not yet supplied a fresh speech result.
- Read-only app UI check found no new chat transcript; the previous saved HTTP 402 and the Hellol draft were not altered. No test prompt was sent.
- Tried to publish the current evidence to the GitHub integration-branch handover using the connected GitHub file editor. It timed out. A follow-up read verified that the remote branch remains at 625f3ca0c73a23390a51c723caa9a35e30be672e and the remote handover blob is unchanged (5dcd1ed38c4f0cdae7d68f0384a49a0331fbecf2). Therefore no GitHub commit was created.
- Local `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, and `NEXT_STEPS.md` record this checkpoint. The active local branch remains `codex/aura-original` / 471ef9d4c34bc62758908b9efe1f5dff2af54941 with no configured remote. No application code, APK, settings, permissions, app data, or conversation content was changed. `git diff --check` was clean before this documentation-only addition; rerun it after the append.
- Next: unlock the Honor, tap Aura’s resume notification/open the original app, and perform the fresh test phrase. Then capture the transcript and final response from the current app. Retry remote handover publication only with a viable safe path; do not push the unrelated local checkout to the GitHub branch.

## Full regression and fresh Aura debug candidate — 2026-11-12

- Full Android unit suite: `:app:testDebugUnitTest --no-daemon --offline` **BUILD SUCCESSFUL** in 1m26s; JUnit reports **761 tests, 0 failures, 0 errors, 0 skipped across 174 suites**.
- PC checks: `pnpm.cmd typecheck` passed; `node --test --test-isolation=none app/simple-arithmetic.test.mjs` passed **22/22** (includes hands-free segmented wake/command joining, interruption/echo policy, transcript/memory, and selected-voice policies).
- Fresh debug APK built from the active worktree with `:app:assembleDebug --no-daemon --offline` **BUILD SUCCESSFUL** in 2m02s. Artifact: `android/app/build/outputs/apk/debug/app-debug.apk`, 105,699,717 bytes, SHA-256 `F680D77FF06A94978EB918F2E20413DDCF47E523FAED279DC89C65DA7C97ADAC`.
- APK metadata and `aapt` confirm package `com.aura.ai.debug`, versionCode `1`, versionName `1.0.0`. `apksigner verify --print-certs` succeeded. Its signer SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b` exactly matches the currently installed original Aura package. This establishes update compatibility, not an installed-device pass.
- Approval boundary: the owner previously approved a different artifact hash (`3FB0AF7496A94E53218BB3BBE7C7AE83056256579D47093445D3D38576F7B952`), which remains absent. The new `F680…ADAC` candidate has **not** been installed; no app-data backup or phone data change occurred. Fresh exact-hash approval is required before backing up and installing it.
- On-device chat generation, draft persistence, speech recognition, wake detection, TTS, interruption, and provider failover remain unverified. Prior live screen showed local-model configuration and a saved 402 message, but no fresh chat request completed. PC Ollama `/api/tags` 200 and the Android Builder connection badge prove connectivity/model discovery only.
- `git diff --check` passed. No code source changed in this task; the prior settings-default test correction remains the only code/test edit from this continuation. Handover/status/test/next-step docs are updated. Git: `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no remote; no commit/push. Existing uncommitted work was preserved.
- Next: if the owner approves this exact `F680D77F…97ADAC` APK, back up the existing Aura data, verify the backup, install as an update without clearing data, and test draft persistence and one fresh local chat turn on the Honor. Then run real-device hands-free/voice checks; do not infer those from unit tests.

## Preview/service and approved-artifact recheck — 2026-11-12

- Re-searched `C:\Users\shawn\.codex` and `C:\Users\shawn\AppData\Local\Temp` for APKs. The approved `3FB0AF7496A94E53218BB3BBE7C7AE83056256579D47093445D3D38576F7B952` artifact is absent; only unrelated older APKs were present. The fresh `F680D77FF06A94978EB918F2E20413DDCF47E523FAED279DC89C65DA7C97ADAC` candidate remains uninstalled pending approval for its exact hash.
- Current service check: the existing PC Aura preview at `http://127.0.0.1:3008/` returns HTTP 200 (30,456 bytes); Next identifies existing dev process PID 1884. A second start attempt exited because that server was already running. Ollama port 11434 and Windows-agent port 3002 were not listening at check time. Ollama was not restarted because the owner previously stopped it for PC performance.
- No source changed and no automated tests were rerun in this check. Most recent full verification remains 761 Android tests/174 suites passing, PC typecheck passing, and 22/22 PC regression tests passing; fresh debug build/signature/package details are recorded above.
- No phone action, data backup, install, permissions change, or provider setting change was made. No production deployment occurred.
- Git: `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`; no configured remote, no commit/push.
- Next: request approval for the exact F680 APK before backup/install. For local in-app completion, run Ollama only after the owner wants the local model active again, then verify a fresh app-generated response; the preview link remains available on the PC.
## Wake acknowledgement timeout handling — 2026-11-13

- Changed the original Aura wake acknowledgement path so it no longer logs the prompt as completed after speaker.speakAndWait(...) times out. The selected voice is kept; no substitute voice is used. Network-selected voices get a bounded 5-second acknowledgement timeout and native voices get 3 seconds.
- On acknowledgement failure, Aura now reports a visible voice error and updates the foreground notification to say the selected voice did not finish the prompt while Aura remains in listening mode. This makes the failure observable instead of implying successful playback.
- Files changed for this code change: android/app/src/main/java/com/aura/ai/voice/Speaker.kt, android/app/src/main/java/com/aura/ai/voice/WakeWordService.kt, new android/app/src/main/java/com/aura/ai/voice/wake/WakeAcknowledgementPolicy.kt, and new android/app/src/test/java/com/aura/ai/voice/wake/WakeAcknowledgementPolicyTest.kt. Existing unrelated user modifications were preserved.
- Verification: the focused Gradle task :app:testDebugUnitTest --tests com.aura.ai.voice.wake.WakeAcknowledgementPolicyTest --no-daemon --offline did not reach test execution. Using the repo-local Gradle cache, it reached :app:compileDebugKotlin after prolonged KSP work; compilation remained active and responsive but made no terminal progress for roughly 30 minutes. It was interrupted to avoid continuing to bog down the PC. Result: incomplete / no test assertions executed, not a pass. The first wrapper attempt with the default Gradle home failed because access to the wrapper lock under C:\Users\shawn\.gradle was denied. Existing PC checks from earlier in this continuation (pnpm.cmd typecheck and 22/22 Node regression tests) predate this Android change and do not verify it. A prior full Android suite result (761 tests) also predates this change.
- git diff --check completed with exit code 0; Git printed existing LF-to-CRLF working-copy warnings. No APK was assembled or installed for this change.
- Device: ADB now sees the Honor (adb-AYAV6R3707021141-9Vd6ZA…). A launch event was sent only to original package com.aura.ai.debug, but the activity dump still showed ChatGPT foreground; Aura foreground was not confirmed. The owner has not yet provided a fresh in-app transcript/provider result. No test utterance was generated by us, no app data/settings were changed, and no APK was installed.
- Previously approved draft-save APK SHA 3FB0AF7496A94E53218BB3BBE7C7AE83056256579D47093445D3D38576F7B952 is still unavailable in the working checkout; no different APK was substituted. No backup/install occurred.
- Git: branch codex/aura-original, HEAD 471ef9d4c34bc62758908b9efe1f5dff2af54941; no configured remote, so no commit or push was made. The source tree already had many unrelated modified/untracked files; all were preserved.
- Next: rerun the focused Android unit test once the Kotlin compile can finish without excessive PC load; after it passes, build and hash an exact APK and request approval for that exact artifact before installing. Bring the original Aura app to the foreground on the Honor and have the owner run one fresh local-model prompt; record the transcript and actual provider. Validate acknowledgement playback and hands-free continuation on the device. Do not report voice end-to-end success yet.
## Isolated policy verification and Honor foreground recheck — 2026-11-13

- The new WakeAcknowledgementPolicy source was compiled directly with the cached Kotlin 2.2.10 compiler in a scratch harness under .aura-gradle-cache/tmp/wake-policy-smoke. All five assertions passed: native timeout 3,000 ms, network timeout 5,000 ms, completed acknowledgement produces no failure, provider error is trimmed and surfaced, and missing provider error gets the truthful default. This verifies the standalone policy logic only; it does not prove the Android service integration or play audio on a device.
- The repository Gradle unit-test attempt is still incomplete. No compiled Android classes or JUnit XML for WakeAcknowledgementPolicyTest were produced before the app-module compile was interrupted. No APK was built.
- Device recheck: Wireless ADB sees the Honor. Package resolution identifies the original Aura launch activity as com.aura.ai.debug/com.aura.ai.MainActivity. A direct launch was issued to that original package; the subsequent top-resumed activity query showed Chrome, not Aura. Therefore the phone is available but Aura was not in foreground at the last verification. No user utterance/result was captured, no message was sent, no settings/data changed, and no APK was installed.
- Exact APK approval remains tied to 3FB0AF7496A94E53218BB3BBE7C7AE83056256579D47093445D3D38576F7B952, which is unavailable in this checkout. We did not substitute another artifact or make a backup/install.
- Files changed in this continuation: Speaker.kt, WakeWordService.kt, new WakeAcknowledgementPolicy.kt, new WakeAcknowledgementPolicyTest.kt, AI_HANDOVER.md, PROJECT_STATUS.md, VOICE_TESTS.md, NEXT_STEPS.md. The scratch harness and compiler output are in the ignored local Gradle cache, not the app source.
- Verification: standalone Kotlin policy smoke — PASS, 5/5 assertions. Android focused Gradle test — INCOMPLETE, no test assertions ran. git diff --check — PASS (exit 0; line-ending warnings only). Prior PC typecheck/22 Node tests and 761 Android tests predate this change.
- Git: codex/aura-original at 471ef9d4c34bc62758908b9efe1f5dff2af54941, no configured remote; no commit/push. Existing user changes preserved.
- Next: owner needs to bring original Aura to the foreground and provide the actual spoken test result. For code verification, complete the focused Gradle compile/test with a CPU-conscious approach; then produce an APK hash and request approval for that exact new artifact before any backup or install.
## GitHub handover publication verified — 2026-11-13

- Published the evidence-only continuation entry to GitHub through the connected account on branch integration/aura-voice-consolidation. GitHub returned commit 823bdf89423281bf508186576cd37a10fd2f4832 and content blob 645f255fb6a4d7520d8c9014d655b3140eef8c2a.
- Read the remote file back from integration/aura-voice-consolidation; the new section is present and its blob SHA matches the returned write result.
- This GitHub commit changes only AURA_INTEGRATION_HANDOVER.md. No application source, APK, phone data, or production main was changed. Local codex/aura-original still has no configured remote and remains uncommitted.
## Honor foreground confirmed — 2026-11-13

- Rechecked ADB after the owner unlocked the phone. The Honor is connected and Android reports topResumedActivity as com.aura.ai.debug/com.aura.ai.MainActivity, confirming the original Aura package is now in the foreground.
- No user test phrase/result has arrived yet. Therefore speech recognition, local-model response, selected-voice playback, continued listening and interruption remain unverified on this device. No prompt, message or action was sent by the agent; app settings/data were not changed.
- This supersedes the immediately preceding observation that Chrome was foreground. The phone is now ready for the owner to run the requested “Yo, yo, yo, what is five plus five?” test.
- Git remains codex/aura-original at 471ef9d4c34bc62758908b9efe1f5dff2af54941 without a local remote. A prior documentation-only GitHub handover commit 823bdf89423281bf508186576cd37a10fd2f4832 recorded the earlier evidence; this newer foreground state still needs to be mirrored there.
## Honor speech-recognition failure diagnosis and system-route fix — 2026-11-13

- Owner tested original Aura on the Honor and reported: only the first word was captured, then a “usage error.” Read-only ADB logs around the test showed Android Speech Services initializing the requested locale en-US and reporting “Failed to get language pack of required locale: error 13.” Android defines code 13 as ERROR_LANGUAGE_UNAVAILABLE (supported language not currently available/downloaded). The phone’s system locale is en-ZA. WakeWordService final logs showed alternatives (4–5) but wakePhraseDetected=false; no accepted command was logged. No model/provider request is evidenced for that test, and log search found no corresponding HTTP 402/429/provider usage error. Conclusion: failure occurred in speech/wake recognition before AI routing; the exact on-screen wording “usage error” is not present in collected app logs.
- Updated routing so when the platform/system recognizer is available it is selected before createOnDeviceSpeechRecognizer; the on-device recognizer remains a fallback when the platform service is unavailable, and the bundled Vosk English fallback remains in place. SpeechToText now explicitly sets EXTRA_PREFER_OFFLINE=false and logs chosen backend/language, recognition error code, final alternative count and best transcript word count without logging transcript content. Saved language settings were not changed.
- Changed files: android/app/src/main/java/com/aura/ai/voice/SpeechRecognitionBackendPolicy.kt, android/app/src/test/java/com/aura/ai/voice/SpeechRecognitionBackendPolicyTest.kt, android/app/src/main/java/com/aura/ai/voice/SpeechToText.kt; prior wake-acknowledgement changes remain in Speaker.kt, WakeWordService.kt, WakeAcknowledgementPolicy.kt and its test. Handover/status/test/next-step files also updated.
- Verification: standalone backend policy harness passed 5/5. Focused Gradle SpeechRecognitionBackendPolicyTest passed. Full :app:testDebugUnitTest succeeded in 54 seconds; XML reports 766 tests, 0 failures, 0 errors, 0 skipped across 175 report files. :app:assembleDebug succeeded in 57 seconds. git diff --check passed with existing LF/CRLF warnings.
- APK candidate: android/app/build/outputs/apk/debug/app-debug.apk; SHA-256 0AB97E6B77FA4E01DC3E529C65731885AFE88EC347220CD69BF1E6C708EDFA99; package com.aura.ai.debug, versionCode 1, versionName 1.0.0. apksigner verification succeeded. Candidate signer SHA-256 59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b matches the installed original Aura package signer. The installed base APK hash is D7F8322BDA43C98A2FF7099EB749ED87F3807A2301451EAF0585AA20330CFCD6. This establishes update compatibility, not device behavior.
- Not installed: the owner’s previous exact-hash install approval was for a different APK. No phone data backup or installation occurred for candidate 0AB97…. Latest top-resumed activity was Lovable, not Aura, so no post-fix phone test has occurred. Do not claim voice recognition fixed until the candidate is approved, backed up, installed in place and tested on the Honor.
- Local Git: codex/aura-original at 471ef9d4c34bc62758908b9efe1f5dff2af54941; no configured remote, no local source commit/push. No main branch change.
- Next: request approval for exact APK hash 0AB97E6B77FA4E01DC3E529C65731885AFE88EC347220CD69BF1E6C708EDFA99. On approval, make and verify app-data backup, install with adb install -r (no uninstall/clear-data), then test phrase, exact transcript, spoken answer and provider route. If ASR still truncates, the new diagnostics will report the selected backend/language and result word count; inspect logs and adjust from evidence.
## GitHub handover publication — 2026-11-13

- Published the Honor speech-recognition diagnosis, routing change, test results and APK install gate to AURA_INTEGRATION_HANDOVER.md on integration/aura-voice-consolidation. Documentation-only GitHub commit 79929439f0f8887a2eb0939d3e063273ed05ea3a; content blob 1d1178c52b78b5d753d4a81e3f29c74fe82b4a8b. Read-back verified the new entry and blob.
- No Android source or APK was pushed to that branch; production main is unchanged. Local checkout remains codex/aura-original at 471ef9d4c34bc62758908b9efe1f5dff2af54941 with no configured remote and no source commit.

## Approved Aura install, live error trace, and local-Qwen timeout repair — 2026-11-13

- The owner approved APK SHA-256 `0AB97E6B77FA4E01DC3E529C65731885AFE88EC347220CD69BF1E6C708EDFA99`. Before updating, I pulled the installed base APK (`com.aura.ai.debug`, SHA-256 `D7F8322BDA43C98A2FF7099EB749ED87F3807A2301451EAF0585AA20330CFCD6`) and verified its certificate matches the candidate signer SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`.
- Created and integrity-checked private-data archive `aura-ai-integration/device-backups/com.aura.ai.debug-pre-0AB97E6B-20261113-021242.tar` (14,193,152 bytes; SHA-256 `A36001F4DC1AA27A14B3F80C6D9143E83DDC9A0FE55BC01C6075752E10593B4F`; 127 entries). Verified it contains the Room database and WAL/SHM, DataStore settings, secure preferences, and all three existing `files/built_apps/*.html` outputs. No uninstall or data-clear operation was used.
- `adb install -r` succeeded for the approved APK. Package remains `com.aura.ai.debug`, version 1.0.0/code 1; firstInstallTime remained 2026-10-30 and lastUpdateTime changed to 2026-11-13 02:14:24. Pulled the installed APK back and its hash exactly matches the approved SHA. Launch confirmed `com.aura.ai.debug/com.aura.ai.MainActivity`; screenshot retained the original Aura skull and UI. Existing database, settings and three Builder HTML outputs are still present.
- The listener was stopped after package update. I tapped Aura's existing Resume control; Android now reports `WakeWordService` as a foreground service. This verifies the service is running, not successful recognition. The owner was asked to speak again; no completed transcript/answer is recorded yet.
- Read only, non-secret settings from the pre-install archive show provider `OLLAMA`, endpoint `http://192.168.8.18:11434`, model `qwen3:4b-q4_K_M`, and automatic provider fallback enabled. The PC endpoint returned HTTP 200 from `/api/version` and `/api/tags`, listing `qwen3:1.7b` and `qwen3:4b-q4_K_M`. A direct local `/api/chat` request to Qwen 4B returned `LOCAL_QWEN_OK` in 128.71 seconds with `keep_alive=0`; no cloud request was used for this direct check.
- The live Aura screen showed an Ollama HTTP 402 usage-credit error. Together with the stored local route and measured 129-second cold Qwen response, this points to the app's 30-second local voice timeout triggering automatic cloud fallback; the 402 is the downstream cloud billing failure, not proof that local Qwen is missing. The app's Android recognizer also logged error 13 (`en-ZA` language pack unavailable). No full utterance transcript/provider trace was captured for this new install.
- Applied a focused code fix: `SpeechToText` now sends an English language-pack-unavailable error to the bundled Vosk English recognizer before retrying the platform recognizer in generic English. `ProviderChatRouter` gives the measured cold `qwen3:4b*` local voice route 180 seconds before hosted fallback. Added a regression test ensuring a 4B hands-free reply can complete locally without calling the cloud provider.
- Changed source files in this fix: `android/app/src/main/java/com/aura/ai/voice/SpeechToText.kt`, `android/app/src/main/java/com/aura/ai/data/remote/ProviderChatRouter.kt`, and `android/app/src/test/java/com/aura/ai/data/remote/ProviderChatRouterTest.kt`. Prior dirty worktree edits were preserved.
- Verification: focused Gradle suite (`ProviderChatRouterTest`, `OfflineSpeechFallbackPolicyTest`, `SpeechRecognitionBackendPolicyTest`) passed; full `:app:testDebugUnitTest` reported 767 tests, 0 failures, 0 errors, 0 skipped across 175 XML files; `:app:assembleDebug` succeeded; `git diff --check` passed with line-ending warnings. First Gradle invocation using the default user cache failed with Access Denied; retry using `.gradle-aura-cache` succeeded. Kotlin daemon temp-file access was denied, and Gradle used its fallback compiler.
- New candidate `android/app/build/outputs/apk/debug/app-debug.apk`: SHA-256 `41E164EF25434FB200E2547E7CB857002880DE715709BCCA9C1F5DE218CF13D9`; package `com.aura.ai.debug`, version 1.0.0/code 1; apksigner verification passed and signer matches the installed Aura signature. This candidate has **not** been installed. The previous approval covered only `0AB97E6B…EDFA99`; request approval for exact `41E164EF…CF13D9`, then take a new verified backup and update in place.
- Current real-device acceptance remains incomplete: no fresh full wake phrase, transcript, spoken answer, Ollama response, fallback behavior, interruption, or continuous multi-turn result has been verified on the new candidate. The 402 error remains visible in the installed pre-fix build's chat history; do not report the fix as working until the new candidate is installed and tested.
- Git: local branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no configured remote; source changes remain uncommitted. No main change. Mirrored the evidence to GitHub `AURA_INTEGRATION_HANDOVER.md` on `integration/aura-voice-consolidation` in documentation-only commit `989a1e0df565d1fc4261b303cf2759e68a0cf896`; blob `f7b1afea38abe0e5307e8684436d4f8f917d8307` read-back verified. No Android source was pushed.
- Next: get exact-hash approval for `41E164EF25434FB200E2547E7CB857002880DE715709BCCA9C1F5DE218CF13D9`; create/verify a fresh data archive; install with `adb install -r`; relaunch/resume hands-free if Android stops it; test “Yo, yo, yo, what is five plus five?” and capture exact transcript, final answer, route and timing. If local Qwen is still too slow or Vosk still truncates, inspect the new route/word-count logs before changing settings or language preferences.

## Fresh device-state check — 2026-11-13

- ADB detects the Honor CRT-NX1. ActivityManager reports ChatGPT foreground, not Aura; the sampled last 2,500 logcat lines show no fresh Aura speech-recognition/provider events. No spoken test result is available, so this check does not establish whether Aura understood the latest utterance.
- Installed original Aura remains `com.aura.ai.debug` v1.0.0, last updated 2026-11-13 02:14:24, corresponding to the previously approved `0AB97E6B…EDFA99` APK. Candidate SHA-256 was rechecked as `41E164EF25434FB200E2547E7CB857002880DE715709BCCA9C1F5DE218CF13D9`; it is not installed. The prior install approval does not cover this artifact.
- No source, app data, settings, permissions, or phone APK changed in this check. No tests were run. The candidate's last verified automated results remain 767 Android unit tests passing and successful debug assembly, documented above. Real-device speech remains unverified.
- Git remains `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no configured remote and with pre-existing user changes preserved; no commit/push. GitHub handover was not updated during this read-only device check.
- Next: after approval for the exact candidate hash, take and verify a fresh private-data backup, install in place, then capture the full transcript, spoken answer, provider route and latency. If the owner is testing the currently installed build, bring original Aura—not ChatGPT—to foreground and provide the exact displayed/spoken result. Do not infer success from a wake acknowledgement.

## PC preview and web voice regression check — 2026-11-13

- Existing Aura web preview at `http://127.0.0.1:3008/` returned HTTP 200 with a 30,456-byte response. This proves the page is serving, not that browser microphone or speech output works.
- `pnpm.cmd typecheck`: passed (exit 0). `node --test --test-isolation=none app/simple-arithmetic.test.mjs`: passed 22/22 (0 failures). `git diff --check`: passed; Git emitted existing LF-to-CRLF working-copy warnings.
- Attempted visual inspection with the Computer Use helper, but it stopped before any window input because it could not verify the current browser URL. No browser action or setting change occurred. No live mic/voice test was performed.
- No application source, device data, app settings, permissions, or APK changed in this check. The Honor still has the prior approved APK; candidate `41E164EF25434FB200E2547E7CB857002880DE715709BCCA9C1F5DE218CF13D9` remains uninstalled pending approval for that exact file.
- Local Git `codex/aura-original` remains at `471ef9d4c34bc62758908b9efe1f5dff2af54941`, with no remote and prior user edits preserved. No commit/push. Next: verify the browser hands-free UI with a supported safe browser path, and after candidate approval run the full phone speech acceptance test.

## Approved 41E APK installed on Honor — 2026-11-13

- Owner approved the exact candidate SHA-256 `41E164EF25434FB200E2547E7CB857002880DE715709BCCA9C1F5DE218CF13D9`. Preflight confirmed APK package `com.aura.ai.debug`, label Aura AI, versionName 1.0.0/code 1, and valid Android signature. Candidate signer SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b` matches the installed base APK signer. Pulled installed base APK before update: SHA-256 `0ab97e6b77fa4e01dc3e529c65731885afe88ec347220cd69bf1e6c708edfa99`.
- Stopped only Aura's process to make a consistent backup. Full private-data backup `aura-ai-integration/device-backups/com.aura.ai.debug-pre-41E-20261113-031512.tar`: 14,193,152 bytes; SHA-256 `45a22c49780a708d0ecf1ac7f9a2f1870c42dfe1ad1031f4f5ef7f886fba4b96`; 127 entries. Verified database, WAL and SHM, DataStore settings, secure preferences, and all three existing Builder HTML files are included.
- `adb install -r` succeeded; no uninstall or clear-data. Pulled the installed APK back and verified exact candidate hash `41e164ef25434fb200e2547e7cb857002880de715709bcca9c1f5de218cf13d9`. Package/version remain unchanged; firstInstallTime remains 2026-10-30 01:25:43 and lastUpdateTime is 2026-11-13 03:15:45. The saved Builder files and DataStore file remain present.
- Opened original Aura (`com.aura.ai.debug/com.aura.ai.MainActivity`). Initial screen said the hands-free listener was stopped; tapped Aura's existing Resume control. Follow-up screenshot shows “Ready quietly. Say ‘Yo, yo, yo.’” and a green ready indicator. This verifies the foreground listener resumed, not successful recognition.
- The visible Ollama 402 message is persisted in the existing chat view; no new prompt was submitted, so it is not a post-install failure. A live log monitor is running for wake, speech, and provider events. Awaiting the owner's utterance and exact transcript/final spoken answer. No real-device voice acceptance pass yet.
- No app source changed in this install task. Local Git remains `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no configured remote; prior user edits preserved, no local source commit. Production `main` untouched. Next: capture live speech logs and screen result, then test a second turn and interruption only after the first full turn succeeds.
- Follow-up: the phone was in ChatGPT while the first log check ran. Brought original Aura back to foreground; ActivityManager now confirms `com.aura.ai.debug/com.aura.ai.MainActivity`, and screenshot again shows `Ready quietly` with the foreground `WakeWordService`. The filtered log monitor still has no command-recognition event. No user utterance/result was observed.
- Later diagnostic read while ChatGPT was foreground found three Vosk final segments (alternative counts 4, 5, and 2), all with `wakePhraseDetected=false`. Since ChatGPT was the foreground app, this cannot be treated as a valid test of a phrase spoken to Aura; it does show no wake activation occurred for those segments. Aura was then brought back to foreground and remains ready. The owner still needs to speak the test phrase directly to Aura with any other voice session ended.
- Latest recheck: ChatGPT is again top-resumed while Aura's foreground `WakeWordService` remains registered. The latest 3,000 log lines contain no new wake finalization, command-recognition, wake-match, or mic-silencing/restoration event. No current phrase test is verified. No source/data/settings/permission changed. Next: test with Aura visible and no other voice session capturing audio; record the screen transcript and spoken final answer.

## Foreground-only failed-wake transcript diagnostics — 2026-11-13

- Implemented a transient diagnostic preview for a finalized speech result that does not match the wake session. Aura displays `Heard: <recognized words>` only while its activity is foreground; text is trimmed, capped at 160 characters, held in memory only, and cleared after five seconds. No transcript/audio is persisted or written to logs. Activity visibility is set on `MainActivity.onResume()` / cleared on `onPause()`.
- Changed/added source: `android/app/src/main/java/com/aura/ai/MainActivity.kt`, `android/app/src/main/java/com/aura/ai/voice/WakeWordService.kt`, new `android/app/src/main/java/com/aura/ai/voice/state/VoiceUiVisibility.kt`, new `android/app/src/main/java/com/aura/ai/voice/wake/WakeTranscriptPreviewPolicy.kt`, and new `android/app/src/test/java/com/aura/ai/voice/wake/WakeTranscriptPreviewPolicyTest.kt`.
- Automated check: focused `:app:testDebugUnitTest --tests com.aura.ai.voice.wake.WakeTranscriptPreviewPolicyTest` passed, 3 tests, 0 failures/errors/skips. `:app:assembleDebug` passed. `git diff --check` passed (existing line-ending warnings only).
- APK candidate: `android/app/build/outputs/apk/debug/app-debug.apk`, SHA-256 `5E7332DBFD0348083634F1B25598AE0CF16D7F19BABD42821A24391BF40A5A5C`. `apksigner verify --print-certs` passed; package `com.aura.ai.debug`, label Aura AI, version 1.0.0/code 1; signer SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`, matching the installed original app. This candidate is not installed; prior approval was for the different `41E164…CF13D9` APK.
- Device state after build: Honor connected, but top-resumed app is Honor Camera. No new spoken recognition/response was captured. Existing installed 41E build remains; live hands-free remains unverified. Do not infer full sentence recognition from this preview policy test.
- Git: local `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no configured remote. Local source changes are uncommitted because this checkout is not connected to the authorized repo remote; no unrelated branch or main was changed. The GitHub integration handover still needs a docs-only update/read-back.
- Next: publish this report to `AURA_INTEGRATION_HANDOVER.md` on `integration/aura-voice-consolidation`; request approval for this exact APK hash before backup/install; then test one actual spoken phrase in original Aura and confirm the temporary on-screen transcript plus spoken final answer.

### GitHub handover synchronization — 2026-11-13

- Published the failed-wake diagnostic report to `AURA_INTEGRATION_HANDOVER.md` on `integration/aura-voice-consolidation`; GitHub commit `0d508b9c807d90020af3c0212d9546a4c649dccf`, blob `c36b672d44cc4129935757a03d8e1cf2060a1231`.
- Read-back from the same branch confirmed the section and matching blob. This was documentation-only; no app source was pushed and production `main` remains untouched.
- Local source checkout is still uncommitted and has no remote. Next: exact-hash approval, fresh backup, in-place install, and actual foreground speech test.
- Follow-up regression run: `:app:testDebugUnitTest` filtered to `HandsFreeTranscriptMergerTest`, `WakeWordDetectorTest`, and `WakeTranscriptPreviewPolicyTest` passed 25 tests, 0 failures/errors/skips (19 + 3 + 3). This confirms pure wake/transcript policies only; no physical microphone input was tested.
- Follow-up Honor check: device remains connected with Honor Camera top-resumed. Two recent Vosk segments again logged `wakePhraseDetected=false` while Aura was not foreground; they are not a valid spoken command test. No settings or app data changed.
- Follow-up evidence was published/read back on the integration branch in docs-only commit `1e479d484a164c1e7b9d4ca4d1dce27d43d826e2`, blob `ee3ced90e52b4cce08dc9ea97744e51277c709d3`. No source or APK was pushed.
- Full current Android regression: `:app:testDebugUnitTest --no-daemon --max-workers=1` passed **770 tests across 176 suites**, 0 failures/errors/skips. `git diff --check` passed (LF/CRLF warnings only). No APK install or phone-setting/data change occurred during this run.
- Published the full-suite result to the GitHub integration handover, docs-only commit `e0594f6ce9558d34fe6bbc85e5adb98b5e88b2bb`, blob `09919e8bdcf79612f418c3b716e1d410905e7d28`; read-back verified. Local source stays uncommitted in `codex/aura-original` with no remote; production `main` is unchanged.

## Reject incomplete one-word ASR recovery — 2026-11-13

- Diagnosis: when Android produced no final command transcript, the wake service could pass any nonblank live partial to Aura after end-of-speech. An early fragment such as “what” could therefore be mistaken for a complete request, leading to a generic assistant response or a paid-provider error. This code-path explanation is consistent with the owner's reports, but has not yet been confirmed as the cause on the Honor.
- Changed HandsFreeTranscriptMerger.partialIfUsable to reject incomplete lead fragments and arbitrary one-word first-turn fragments. Intentional standalone replies remain valid; during an active conversation, meaningful one-word replies such as “five” remain accepted. WakeWordService passes whether a conversation is active. Added regression coverage for first-turn fragments and contextual one-word answers.
- Files changed by this fix: android/app/src/main/java/com/aura/ai/voice/HandsFreeTranscriptMerger.kt, android/app/src/main/java/com/aura/ai/voice/WakeWordService.kt, android/app/src/test/java/com/aura/ai/voice/HandsFreeTranscriptMergerTest.kt. Other pre-existing worktree changes were preserved.
- Verification: focused merger tests passed; full :app:testDebugUnitTest reports 772 tests, 0 failures, 0 errors, 0 skipped across 176 suites. :app:assembleDebug succeeded. git diff --check passed with existing line-ending warnings only.
- Fresh debug candidate android/app/build/outputs/apk/debug/app-debug.apk: 105,699,833 bytes, SHA-256 B2A19831BF3CE16B8AA3F175228A9CA61CE58DD093042B1C5AB43BCDECA80F36; package com.aura.ai.debug, label Aura AI, version 1.0.0/code 1. APK signature verification passed; signer SHA-256 59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b matches the installed original Aura signing certificate.
- Device status: ADB sees the Honor, but ChatGPT is top-resumed. The installed original Aura is still the previously approved 41E build. The B2A candidate is not installed; the 41E approval does not cover this new hash. No fresh user utterance or complete transcript/answer was captured, so microphone, wake, ASR, AI response, TTS and interruption remain unverified on this candidate.
- Git: codex/aura-original, HEAD 471ef9d4c34bc62758908b9efe1f5dff2af54941, no configured remote; no local commit or push. Existing user work remains untouched. Production main was not changed.
- Next: obtain approval for the exact B2A hash, make and verify a fresh backup of com.aura.ai.debug, install with adb install -r without uninstalling or clearing data, then test the phrase with original Aura foreground and all other voice sessions closed. Capture displayed transcript, final spoken answer, selected route and response time. If truncation persists, inspect recognizer final/partial logs before changing more code.

## Validate both final and partial ASR transcripts — 2026-11-13

- Follow-up found the previous guard only filtered fallback partials; a recognizer could still label a one-word fragment such as “what” as a final result. The service now applies the completeness filter to the selected final transcript as well as partial recovery. Short intentional replies and contextual one-word replies during active conversation remain supported.
- Changed in this follow-up: android/app/src/main/java/com/aura/ai/voice/HandsFreeTranscriptMerger.kt, android/app/src/main/java/com/aura/ai/voice/WakeWordService.kt, android/app/src/test/java/com/aura/ai/voice/HandsFreeTranscriptMergerTest.kt. The prior B2A candidate is superseded.
- Focused HandsFreeTranscriptMergerTest passed after the change. Full :app:testDebugUnitTest passed: 773 tests, 0 failures, 0 errors, 0 skipped, across 176 suites. :app:assembleDebug passed. git diff --check passed.
- Current debug APK: android/app/build/outputs/apk/debug/app-debug.apk; 105,699,833 bytes; SHA-256 E56181293D683FAC9901E9842D9892A3F9D484415D37AE8AF84303BCAA0BC6E2; package com.aura.ai.debug, label Aura AI, version 1.0.0/code 1. Signature verification exit code 0; signer SHA-256 59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b matches original Aura.
- Device: Honor is connected, but ChatGPT is top-resumed. E561 is not installed. The currently installed original Aura remains the approved 41E build. No data backup/install or new utterance was done in this follow-up. Real-device recognition, answer, TTS, multi-turn, interruption and provider route remain unverified.
- Local branch/commit: codex/aura-original / 471ef9d4c34bc62758908b9efe1f5dff2af54941; no remote. Existing user changes preserved; no local source commit/push and no production-main change. GitHub handover should record documentation only.
- Next: get approval for exact hash E56181293D683FAC9901E9842D9892A3F9D484415D37AE8AF84303BCAA0BC6E2. Then make a fresh verified private-data backup, install in place (no uninstall or clear-data), and test the exact spoken request with Aura foreground and other voice sessions closed. Capture transcript, spoken answer, model route and latency; if incomplete, inspect runtime logs.

## Trace of saved voice transcripts — 2026-11-13

- Read-only source trace confirms that after command recognition, WakeWordService.handleCommand inserts the recognized command as a user MessageEntity into the existing Room message store. ChatViewModel observes the saved messages and maps them into visible chat turns. ChatScreen includes saved-message search and a copy-transcript action.
- Recognition previews are deliberately transient (in-memory preview while listening/no-wake diagnostics); that preview is not a substitute for a successfully accepted, saved chat turn. No database/schema change was made.
- This is source-level evidence only. It does not prove a spoken transcript is recognized, displayed, and saved on the Honor. Add history visibility/search/copy to the real-device acceptance checklist after the exact E561 candidate is approved and installed.
## Handover sync confirmation — 2026-11-13

- GitHub documentation-only commit c0e363b7c5520ddda3c6ece3c502ff5ad328b988 recorded the E561 final/partial transcript completeness fix, 773-test run, APK hash, and pending install gate on integration/aura-voice-consolidation.
- Documentation-only commit 337d7eb58b3eaba6b1c2cea2d4ef6cd0f9882dd2 recorded the saved voice-transcript source trace. Read-back from that branch verified content blob bd5b6d5a4bfa88bd54d47f0c0aa465024573a666.
- These GitHub writes changed AURA_INTEGRATION_HANDOVER.md only. No Android source or APK was pushed; main was not changed. Local checkout remains codex/aura-original at 471ef9d4c34bc62758908b9efe1f5dff2af54941 without a remote.

## Device and saved-history verification recheck — 2026-11-13

- ADB still detects the Honor. Current top-resumed app is com.camerasideas.trimmer/com.camerasideas.instashot.VideoEditActivity; Aura was not brought forward. Installed original package remains com.aura.ai.debug v1.0.0 with lastUpdateTime 2026-11-13 03:15:45. No install, launch, data or settings operation was performed.
- The E561 candidate hash still matches the built APK and is not installed. Exact-hash approval remains required.
- Confirmed persisted-history policy test output from the full 773-test run: ConversationHistoryPolicyTest passed 5/5. The cases cover case-insensitive search, empty search, no-match behavior, conversation-order clipboard formatting, and omission of blank streaming bubbles.
- This validates the history presentation policy only. A successful spoken turn and on-device save/search/copy remain unverified.

## GitHub handover update — 2026-11-13

- Published the Honor foreground/app-version check and the 5/5 saved-history policy result to AURA_INTEGRATION_HANDOVER.md on integration/aura-voice-consolidation. Documentation-only commit: 4269f9d33e5b45e433a5de3acb9194280a4661f1; content blob 3f4e6ae7f8c4315a9315a55f356d4e66d54f422b. Read-back verified.
- No app source, APK, user data, or production main was changed. Local checkout is still codex/aura-original at 471ef9d4c34bc62758908b9efe1f5dff2af54941 and has no configured remote.

## Windows companion regression recheck — 2026-11-13

- The existing PC Aura page at http://127.0.0.1:3008/ returned HTTP 200 with 30,456 bytes. This confirms the preview is serving, not microphone behavior.
- pnpm.cmd typecheck passed (exit 0). node --test --test-isolation=none app/simple-arithmetic.test.mjs passed 22/22, including wake-segment joining, transcript formatting/memory, voice-selection failure policy, and barge-in/echo policy.
- Read-only source trace found the existing browser flow uses continuous recognition, combines split command segments after silence, preserves command mode for another turn, and cancels speech on stable non-echo interim recognition. No new web source defect was established; no web source was changed.
- Live browser microphone, spoken response, and physical interruption were not exercised in this check.
- Honor remains connected with com.camerasideas.trimmer/com.camerasideas.instashot.VideoEditActivity top-resumed. E561 candidate remains uninstalled pending exact-hash approval; no phone/app data or settings were changed.
- Local Git: codex/aura-original at 471ef9d4c34bc62758908b9efe1f5dff2af54941, no remote. This task made no application-source change.

## GitHub PC regression update — 2026-11-13

- Mirrored this Windows preview/typecheck/voice-policy test result to AURA_INTEGRATION_HANDOVER.md on integration/aura-voice-consolidation. Documentation-only commit c9530770216928357890d138b6b9f12b8f59b35e; content blob 294780e948e9edcda35f2225122de7b83d5e70f7; read-back verified.
- No app source or APK was pushed, and production main was not changed. Local checkout remains codex/aura-original at 471ef9d4c34bc62758908b9efe1f5dff2af54941 without a remote.

## Approved Honor APK install and smoke check — 2026-11-13

- The user approved updating the original Aura package with APK SHA-256 `41E164EF25434FB200E2547E7CB857002880DE715709BCCA9C1F5DE218CF13D9`, after backing up app data. The APK at the current debug build path was a different build (`E5618129…`) and was not installed. The installed Honor package's `base.apk` was pulled read-only and matched the exact approved `41E164…` SHA-256; this confirmed the authorized build was already installed before this task.
- Created and verified a full private-app-sandbox tar backup at `.gradle-aura-cache/device-backups/aura-data-20261113.tar` (14,197,248 bytes; `tar -tf` succeeded). The backup covers the package sandbox, including databases, shared preferences, files, and cache. Windows EFS encryption and ACL restriction attempts returned Access denied; the file retains its inherited account/SYSTEM/Administrators ACLs in the user's workspace. Do not describe this backup as encrypted.
- The pulled copy `device-original-aura-base.apk` remains in the project root. Automatic approval rejected its cleanup because the user's instructions prohibit deleting files; it was retained.
- Verified the exact APK signature with `apksigner`: signer SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`. The installed package metadata is `com.aura.ai.debug`, version `1.0.0` (code 1). Reinstalled the exact matching APK in place using `adb install -r`; result `Success`. No uninstall, clear-data, or settings reset was issued.
- Post-install check: first-install time remained `2026-10-30 01:25:43`, version stayed 1.0.0, and `databases`, `files`, and `shared_prefs` remained present. Aura process started (PID 24098); no matching fatal-exception entry appeared in the last 300 logcat lines. This is install/startup smoke evidence only.
- No Kotlin/source files changed and no automated tests were run for this install-only task. Live microphone, wake phrase, transcript accuracy, spoken answer, multi-turn behavior, voice identity, Ollama, and interruption tests remain pending. Do not claim those features passed.
- Git: local branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`; pre-existing user changes remain. No local remote; no commit/push and no change to `main`. The E561 build is still a distinct unapproved candidate and was not installed.
- Next: ask the owner to test on the open original Aura app with “Yo, yo, yo, what is five plus five?” and report the exact transcript plus spoken response. Then test another turn without repeating the wake phrase and an interruption; record actual outcomes here and in `VOICE_TESTS.md`.

- Mirrored this device-install record to GitHub `integration/aura-voice-consolidation`; documentation commit `52541773a9587dde9403617546872398bf42519f`, content blob `1c2757fd35b21ffd9695a484ea147a6e27e4704b`. GitHub read-back confirmed the new section. No app source or `main` change.

## Automatic online-first provider routing — 2026-11-13

- Added a persisted `AUTOMATIC` provider choice and a Settings control labeled “Use automatic (online first).” With configured credentials/models, route order is configured OpenAI-compatible cloud, Ollama Cloud, then local Ollama. If no cloud key/model is configured, the route is local Ollama. Any previously saved explicit provider value remains unchanged; default applies only when provider preference is missing/invalid. Saving cloud settings keeps Automatic selected when it was already selected.
- Chat availability/status now uses the shared route-order policy. App Builder resolves the configured online route in Automatic mode and retains fallback when enabled; explicit “Use local Ollama” continues to disable hosted fallback for App Builder, preventing surprise cloud billing. The Settings copy warns cloud usage may be billed.
- Files changed for this implementation: `android/app/src/main/java/com/aura/ai/agent/ProviderFallbackPolicy.kt`, `android/app/src/main/java/com/aura/ai/data/remote/ProviderChatRouter.kt`, `android/app/src/main/java/com/aura/ai/data/settings/SettingsRepository.kt`, `android/app/src/main/java/com/aura/ai/ui/settings/SettingsViewModel.kt`, `android/app/src/main/java/com/aura/ai/ui/settings/SettingsScreen.kt`, `android/app/src/main/java/com/aura/ai/ui/chat/ChatViewModel.kt`, `android/app/src/main/java/com/aura/ai/builder/AppBuilderRepository.kt`; tests `ProviderFallbackPolicyTest.kt`, `ProviderChatRouterTest.kt`, `AppBuilderProviderPolicyTest.kt`, `LocalFirstProviderPolicyTest.kt`, and `T1000SettingsDefaultsTest.kt`; plus this handover and `PROJECT_STATUS.md`, `VOICE_TESTS.md`, `NEXT_STEPS.md`.
- Verification: focused provider/settings/Builder suite **41 passed, 0 failed** across 5 suites. Full `:app:testDebugUnitTest`: **781 passed, 0 failures/errors/skips across 176 suites**. `:app:assembleDebug` succeeded. `git diff --check` passed (Git printed existing LF/CRLF normalization warnings).
- Fresh APK: `android/app/build/outputs/apk/debug/app-debug.apk`, SHA-256 `EFE7540F748F04AFEC5577D2F9AAFD83DB5850A22B1482177E15488871A6130F`; `apksigner verify --print-certs` passed. Package `com.aura.ai.debug`, label Aura AI, version 1.0.0/code 1; signer SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`.
- This EFE APK is a new hash and has **not** been installed; prior exact-hash approval covered 41E only. The Honor still has the previously approved 41E installation. No live cloud request, local Ollama request, or real-device voice test was run for this code change; the tests use mocked providers. Do not treat route policy tests as proof of a working account/network.
- Git: local branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no configured remote and pre-existing user modifications. No source commit/push; production `main` untouched. The separate GitHub integration handover is updated below; its source branch was not modified.
- Next: obtain exact-hash approval before backing up and installing EFE in place, then test both configured cloud success and cloud-failure/local-success on the Honor, plus an actual spoken multi-turn exchange. Verify automatic selection survives an app restart and explicit Local mode makes no cloud request.
- GitHub handover update was read-back verified on `integration/aura-voice-consolidation`: docs-only commit `d0fa03630ab80f4e6c75b4bd36ccfc0b28e98985`, content blob `6b0f091f68b46d0b67331a2b7e895d0828a598b7`. No source push or `main` change.

## Final automatic online-first build verification — 2026-11-13

- Rebuilt after the final status/copy correction. `:app:testDebugUnitTest :app:assembleDebug --no-daemon --offline --max-workers=1 -Pkotlin.compiler.execution.strategy=in-process` completed successfully (BUILD SUCCESSFUL; 32m43s). XML reports: 781 tests, 0 failures, 0 errors, 0 skipped across 176 suite files. `git diff --check` passed; Git emitted only existing LF/CRLF normalization warnings.
- Final APK: `android/app/build/outputs/apk/debug/app-debug.apk`, SHA-256 `B7EA9FDE535D5BA9D0FC18342F68D3875940B2D7FDAC64F366952D97A428C385`. `apksigner verify --print-certs` passed. Package `com.aura.ai.debug`, label `Aura AI`, version `1.0.0` (code 1); signer certificate SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`.
- This hash is different from both previously approved APK hashes. It has NOT been installed. The Honor remains on the previously installed approved build; app data was preserved. This build requires new exact-hash approval before backup/install.
- Automated tests exercise mocked/provider policy routing only. No live cloud account request, PC Ollama request, or Honor voice test was performed for this new build. Speech understanding and actual cloud/local failover remain unverified on-device.
- User-facing status: The last described recognition test did not give reliable full-sentence understanding (reported partial/incorrect transcript and usage error). This routing change does not itself prove recognition accuracy; verify with the exact full-sentence test after the new APK is approved and installed.
- Git remains local branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no configured remote, with pre-existing user changes. No source commit/push; production `main` untouched. GitHub handover update remains to be mirrored on `integration/aura-voice-consolidation`.
- Next: request approval for SHA-256 `B7EA9FDE535D5BA9D0FC18342F68D3875940B2D7FDAC64F366952D97A428C385`; then make a fresh app-data backup, install in place without uninstall/clear-data, and test complete transcript, spoken answer, follow-up, interruption, and actual provider selection on the Honor.

## Recognition/usage-error evidence recheck — 2026-11-13

- Read-only Honor diagnostics: ADB currently sees the Honor and `com.aura.ai.debug` v1.0.0. Recent filtered logcat (30,000 lines) contained no matching speech-finalization, HTTP 402, provider-fallback, or request-error messages, so it does not establish what the owner's latest utterance produced. No install, launch, preference read, or data change was made.
- Source trace: `CloudChatRepository` emits `OllamaError.CloudFailure` for non-2xx cloud responses, including HTTP 402. `ProviderChatRouter` then attempts the next configured route only when `automaticProviderFallback` is enabled; otherwise it deliberately stops after the preferred route. The fallback is local only when a local model is configured. The existing router tests cover generic cloud failure/timeout, not an HTTP 402 response specifically.
- No new source change or test was made in this diagnostic pass. Existing full suite remains 781/781 from the final build; this is not fresh voice/provider runtime evidence.
- Current status: full-sentence recognition remains unverified and the owner's latest prior report indicates it did not work reliably. Final APK B7EA9FDE535D5BA9D0FC18342F68D3875940B2D7FDAC64F366952D97A428C385 is not installed; request that exact-hash approval before backup/install, then record transcript, displayed error, provider route, and spoken response from one fresh test.
- Git remains `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no remote; no commit or push of local user changes. Mirror this diagnostics note to the integration branch handover only.

## HTTP 402 cloud-to-local regression test — 2026-11-13

- Added `automaticModeFallsBackToLocalAfterCloudUsageCreditsError` in `android/app/src/test/java/com/aura/ai/data/remote/ProviderChatRouterTest.kt`. It simulates the reported HTTP 402/usage-credit cloud response with Automatic routing and fallback enabled, then verifies local `qwen3:1.7b` returns `10` and is identified as the final provider.
- Test command: `:app:testDebugUnitTest --tests com.aura.ai.data.remote.ProviderChatRouterTest --no-daemon --offline --max-workers=1 -Pkotlin.compiler.execution.strategy=in-process`. Result: **14 passed, 0 failures/errors/skips**, BUILD SUCCESSFUL in 2m44s. `git diff --check` passed.
- This was a test-only change; the already built APK/source behavior is unchanged. The Honor's installed package hash was read-only verified as the older approved `41E164EF25434FB200E2547E7CB857002880DE715709BCCA9C1F5DE218CF13D9`; final routing APK `B7EA9FDE535D5BA9D0FC18342F68D3875940B2D7FDAC64F366952D97A428C385` remains uninstalled awaiting exact-hash approval.
- Live voice/HTTP 402 behavior on the phone remains unverified. The focused test proves fallback only when fallback is enabled and a usable local model is configured; it does not prove the phone has those settings or connectivity.
- Git remains `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no remote. Source/handover changes are uncommitted because local user work is present and no correct remote is configured. Mirror this verified test result in the GitHub integration handover; do not change `main`.
- Next: obtain approval for the exact B7 APK hash, back up Honor data, install in place, then capture the visible transcript, reported provider/error, and spoken response during a fresh utterance.

## Full-suite verification after HTTP 402 regression — 2026-11-13

- Ran `:app:testDebugUnitTest --no-daemon --offline --max-workers=1 -Pkotlin.compiler.execution.strategy=in-process` after the 402 test addition: **782 tests passed, 0 failures, 0 errors, 0 skipped across 176 suites**; BUILD SUCCESSFUL in 1m01s. `git diff --check` passed.
- Test-only change did not alter APK source content. Rechecked APK SHA-256: `B7EA9FDE535D5BA9D0FC18342F68D3875940B2D7FDAC64F366952D97A428C385`.
- Real-device voice and provider results remain pending; the Honor still has the previously approved 41E APK. Exact B7 approval is required before installing it. GitHub handover update follows.

## PC web companion verification — 2026-11-13

- Read-only check of the existing Windows companion: `http://127.0.0.1:3008/` returned HTTP 200 (30,456 bytes).
- `pnpm.cmd typecheck` passed. `node --test --test-isolation=none app/simple-arithmetic.test.mjs` passed **22/22**, including transcript history/copy, memory save/retrieval, selected speech locale, wake transcript hypotheses, and browser speech interruption/echo filtering.
- No web source changed. These checks validate type correctness and tested policies only; no live browser microphone, spoken output, hands-free loop, or physical barge-in was exercised.
- Android remains as documented: 782 JVM tests pass; the new B7 APK awaits exact-hash approval and is not installed. Honor still has the approved 41E build.
- Git local branch/head/no-remote state unchanged: `codex/aura-original`, `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no configured remote. No source commits; only the remote integration handover is mirrored.
- Next: test the browser's actual speech path when the owner can interact with it; on Android, obtain approval for exact B7 hash before data backup and in-place installation, then test a full spoken turn and actual provider fallback.

## Windows production build verification — 2026-11-13

- The normal Turbopack production build failed while trying to read a pre-existing, access-denied project-root folder `tmp7sn2c9j5`. The folder was not changed and its ACL was not modified. `OLLAMA_MODELS` is set to the normal `%USERPROFILE%\.ollama\models`, so it is unrelated.
- Webpack first returned `spawn EPERM` in the restricted runner, including with the repository's inline worker setting. Retried with the authorized process access and `AURA_NEXT_INLINE_BUILD=1`; `pnpm.cmd exec next build --webpack` completed successfully: compilation, TypeScript, page data, 20 static pages, route output, and build traces all passed.
- Post-build existing preview check: `http://127.0.0.1:3008/` returned HTTP 200 with 30,456 bytes. Typecheck and `app/simple-arithmetic.test.mjs` also passed earlier in this work turn (22/22). No web source changed.
- These checks validate build and policy behavior, not live browser mic, spoken output, continuous conversation, or acoustic interruption. Android result remains 782 JVM tests; final B7 APK is still uninstalled pending exact-hash approval. Honor remains on 41E.
- Git branch/head/no-remote remain `codex/aura-original` / `471ef9d4c34bc62758908b9efe1f5dff2af54941` / no configured remote. No code was committed or pushed; production `main` unchanged. GitHub handover will be mirrored.
- Next: test real browser voice when available; get exact B7 APK approval for the phone update and run the complete on-device voice/provider acceptance checks.

## Honor-to-PC Ollama connectivity check — 2026-11-13

- PC Ollama client reports version 0.40.16. `ollama list` and `/api/tags` show `qwen3:1.7b` and `qwen3:4b-q4_K_M`; `ollama ps` was empty, so no model was loaded/running.
- PC Wi-Fi IPv4 is `192.168.8.18`. Port 11434 is listening on `0.0.0.0`/IPv6 any-address. From the ADB-connected Honor, read-only `curl http://192.168.8.18:11434/api/tags` succeeded and returned both model names. Device ICMP ping did not receive a reply, but this does not contradict the successful HTTP request.
- No inference request was sent; no model was loaded and no performance impact was induced. Therefore phone-to-PC API reachability/model discovery is verified, while chat inference, Aura configuration, and online/cloud fallback remain unverified.
- The Honor still has approved APK `41E164EF25434FB200E2547E7CB857002880DE715709BCCA9C1F5DE218CF13D9`; final B7 hash remains uninstalled pending exact-hash approval. No device data/settings changed.
- No source changes. Git remains `codex/aura-original` / `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no remote. Update this evidence on the GitHub integration handover; `main` is untouched.
- Next: after exact B7 approval, back up and install in place; run one small Qwen inference only when the owner is ready for the model load, then test cloud failure to local fallback and voice turn-taking.

## Honor-to-PC local inference verification — 2026-11-13

- Sent one small non-streaming chat request from the ADB-connected Honor directly to `http://192.168.8.18:11434/api/chat`, model `qwen3:1.7b`, with `think:false`, `num_predict:64`, and `keep_alive:0`. Qwen returned exactly `AURA_LOCAL_OK`; measured total request duration was about 11.1 seconds (cold load about 9.9 seconds).
- The first attempt used a 20-token limit and returned an empty `content` because generated tokens were consumed by Qwen's `thinking` field; it was treated as inconclusive. The second request succeeded with thinking disabled.
- `ollama ps` immediately afterward showed no loaded models. No model remains resident. No Aura settings, APK, or user data were changed.
- This verifies phone-to-PC local model inference over Wi-Fi, but it is a direct HTTP/API check. It does not verify that the installed Aura build routes chat to Qwen, recognizes speech, speaks the answer, or falls back from a live cloud usage error.
- Installed Honor app remains approved APK `41E164EF25434FB200E2547E7CB857002880DE715709BCCA9C1F5DE218CF13D9`. Final B7 APK remains uninstalled awaiting exact-hash approval.
- Git: `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no remote. No source edits or commits. Update GitHub integration handover with this result; keep `main` unchanged.
- Next: obtain exact B7 approval, back up app data, update in place, then test Aura—not a direct request—with the full wake phrase, transcript, spoken reply, follow-up, and actual provider route. Keep the local test model unloaded unless another test is requested.

## Voice understanding status recheck — 2026-11-13

- Owner asked whether Aura understood the spoken test. The latest previously reported result was only the first word followed by a usage error; this does **not** establish successful recognition or AI processing.
- Read-only ADB check confirmed the Honor is connected but ChatGPT is the top-resumed app, not Aura. A filtered 5,000-line log sample contained no fresh Aura wake, command-capture, provider, or request-error event. No new voice test occurred in this check, and no root cause for the reported usage error can be inferred.
- The installed original Aura remains the user-approved `com.aura.ai.debug` APK with SHA-256 `41E164EF25434FB200E2547E7CB857002880DE715709BCCA9C1F5DE218CF13D9`. The newer B7 routing APK remains uninstalled and requires its own exact-hash approval.
- No source files changed and no automated tests were run in this read-only verification. Local Git remains `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941`, with existing user edits and no configured remote; no commit or local push was made.
- Next: with other voice sessions closed, bring the original Aura app to the foreground for a single test. Capture the full displayed transcript and exact usage/error message before diagnosing whether failure is in speech recognition or provider inference. Then test a second turn only after the first is correct.

## Keep partial speech transcript visible on capture error — 2026-11-13

- Changed the existing tap-to-speak path so an Android `SpeechEvent.Error` no longer clears the most recent speech-recognition partial. If a partial exists, `ChatViewModel` retains it and the chat composer labels it `Heard: …` after listening stops. The next mic attempt still clears the stale partial. This is intended to expose what Android actually recognized when a capture fails; it does not improve ASR accuracy or fix provider usage limits by itself.
- Task edits: `android/app/src/main/java/com/aura/ai/ui/chat/ChatViewModel.kt`, `android/app/src/main/java/com/aura/ai/ui/chat/ChatScreen.kt`, and `android/app/src/test/java/com/aura/ai/ui/chat/ChatViewModelTest.kt`. These files already contained unrelated/pre-existing uncommitted changes; they were preserved. Project notes updated: `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, `NEXT_STEPS.md`.
- Verification: `:app:testDebugUnitTest --tests com.aura.ai.ui.chat.ChatViewModelTest` passed (**24 tests, 0 failures/errors**). Full `:app:testDebugUnitTest :app:assembleDebug --no-daemon --offline --max-workers=1 -Pkotlin.compiler.execution.strategy=in-process` passed (**783 tests, 0 failures/errors/skips across 176 suites**) and assembled the debug APK. `git diff --check` passed; Git emitted existing LF/CRLF normalization warnings.
- APK: `android/app/build/outputs/apk/debug/app-debug.apk`; SHA-256 `5A1708E0ADAAA1AB77ABEAA9AD951F6C8803E02570C15290576896101BCB7F04`; `apksigner verify --print-certs` passed; package `com.aura.ai.debug`, label Aura AI, version 1.0.0/code 1; signer SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`.
- This exact APK is not installed and is not covered by prior approval for hash `41E164…CF13D9` or the pending `B7EA…C385` candidate. The Honor remains on the known approved 41E build; last read-only foreground check showed ChatGPT, so there was no live Aura voice test for this change. Do not install until the owner approves this exact `5A1708…B7F04` hash; back up data first and use in-place `adb install -r`, without uninstall or clear-data.
- No source commit was made. Local checkout is `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941`, has substantial pre-existing user changes, and no configured remote. Source was not pushed or merged; production `main` is untouched. The GitHub integration handover update documents this local-only source state.
- Remaining: device-test the saved partial transcript after a recognizer error; capture the full transcript and exact usage error from Aura; then distinguish ASR failure from model/provider failure. The Austrian T-800 voice, continuous conversation, physical interruption, and live cloud/Ollama fallback remain unverified on this APK.

## Approved 5A17 diagnostic build installed on original Aura — 2026-11-13

- Owner approved exact APK SHA-256 `5A1708E0ADAAA1AB77ABEAA9AD951F6C8803E02570C15290576896101BCB7F04`. Preflight verified package `com.aura.ai.debug`, label Aura AI, version 1.0.0/code 1, valid signature, and signer SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`, matching the installed original.
- Before installation, the existing installed APK was pulled and verified as the prior approved 41E hash with the same signer. Stopped Aura cleanly and created `.gradle-aura-cache/device-backups/com.aura.ai.debug-pre-5A1708-20261113-070621.tar` (14,205,440 bytes; SHA-256 `761874F1AF3FEC46DAA6C169F07B0F8DA2E67185A663E2CA3731E9DD5338CFFD`). Tar integrity passed; 127 entries included databases, files, and shared preferences. No app data was cleared.
- `adb install -r` reported `Success`. First-install timestamp remained `2026-10-30 01:25:43`; package and version stayed the same; last-update timestamp became `2026-11-13 07:06:52`. The Room database, WAL/SHM, built_apps, and datastore directories are present. A fresh pull from the Honor exactly matches the approved APK SHA-256 and signer.
- Original Aura MainActivity is top-resumed. Recent log sample contained no matching fatal exception. The Android accessibility hierarchy dump failed with “null root node”; no UI tap was simulated and no permissions/settings were changed. Aura’s notification indicates hands-free listening needs a user-initiated resume after the install.
- No live speech test has occurred yet. The app may be open, but hands-free readiness, partial transcript preservation, the usage error, spoken response, wake, follow-up, interruption, and actual provider route remain unverified. The owner must resume the microphone service from Aura/the existing notification and say the test phrase.
- Automated status for this build: focused ChatViewModel tests 24/24; full Android suite 783/783 across 176 suites; APK assembly and signature verification passed. These are automated results, not a real-device voice pass.
- Local code/doc edits remain uncommitted on `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941`; no local remote, pre-existing user edits preserved. No source push, no `main` merge. The GitHub integration handover is updated with this device install record.
- Next: owner resumes Aura hands-free listening, speaks one test sentence, and reports the exact “Heard:” text, error text, and spoken answer. Capture relevant app logs, then test follow-up and interruption only after the first turn succeeds.

## First post-5A17 live hands-free log observation — 2026-11-13

- After the owner resumed Aura, filtered logs showed a command capture of 6 characters with `speechEnded=false`, accepted by the model route (`fastLocalRoute=false`). First answer token arrived after 51,566 ms; voice turn finished after 57,333 ms with `spoken=true` and `failed=false`; TTS reported playback completion for two segments.
- A second capture logged 28 characters in 6,153 ms; first answer token arrived after 21,601 ms; turn finished after 26,574 ms with `spoken=true` and `failed=false`; TTS reported completion. A subsequent command recognizer reported ready. This indicates two backend/response/TTS paths completed, but the filtered logs intentionally do not include raw transcript text or spoken audio.
- These logs do **not** prove the requested words were recognized or that the answer was correct. First capture is suspiciously short and lacks end-of-speech; provider identity and screen-visible transcript are still unknown. The owner was asked for the exact displayed transcript and whether Aura audibly answered “10.” Do not mark speech understanding passed until that report is corroborated with the chat turn and/or transcript.
- Device: original Aura `com.aura.ai.debug`, installed APK hash `5A1708E0ADAAA1AB77ABEAA9AD951F6C8803E02570C15290576896101BCB7F04`; data backup and installed APK verification are documented above. No permissions/settings changed and no data cleared.
- Latency is a significant failure: about 57 seconds and 27 seconds to finish these two turns. No performance tuning or model/provider switch was made in this observation.
- Next: reconcile the owner's exact transcript and answer; inspect only the corresponding saved chat turn/provider trace, diagnose why a six-character capture was accepted without speech-end, then verify a corrected full phrase and lower response time.

## Garbled Honor transcript follow-up and fragment guard — 2026-11-13

- Owner confirmed the latest “five plus five” transcript or answer was wrong. Read-only inspection of the latest saved Aura exchange found three garbled speech-recognition fragments and clarification replies; the intended math question was not captured correctly. Raw fragments are not repeated here.
- Root cause found for one premature send: the transcript word counter split apostrophe contractions, so a single fragment such as “what's” counted as two words and passed the fallback minimum. Updated `android/app/src/main/java/com/aura/ai/voice/HandsFreeTranscriptMerger.kt` to keep internal apostrophes as one token and added incomplete-contraction rejection. Added regression coverage in `android/app/src/test/java/com/aura/ai/voice/HandsFreeTranscriptMergerTest.kt`.
- Focused verification: `:app:testDebugUnitTest --tests com.aura.ai.voice.HandsFreeTranscriptMergerTest --no-daemon --offline --max-workers=1 -Pkotlin.compiler.execution.strategy=in-process` — passed, 23 tests; 0 failures/errors/skips.
- Full verification: `:app:testDebugUnitTest :app:assembleDebug --no-daemon --offline --max-workers=1 -Pkotlin.compiler.execution.strategy=in-process` — BUILD SUCCESSFUL; 784 Android JVM tests, 0 failures/errors/skips across 176 suites; debug APK assembled. `git diff --check` passed with existing line-ending normalization warnings.
- APK: `android/app/build/outputs/apk/debug/app-debug.apk`; package `com.aura.ai.debug`, label Aura AI, version 1.0.0/code 1; SHA-256 `1324E4BBE21FEC7CFE8AE21F41700DA9F8C0AAFED12EB9B7B21BFA42CDCDE5F6`. Signature verification passed; signer SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`. This new hash has **not** been approved for phone installation and was not installed. The Honor remains on the previously approved 5A17 build; no app data was changed.
- Scope limit: this guard prevents one-word contraction scraps from triggering a model request. It cannot correct longer ASR hallucinations or improve recognizer acoustics. The latest live model turns were about 27–57 seconds; response latency remains a separate unresolved issue. Do not claim wake/ASR/conversation is fixed. Austrian TTS consistency and interruption handling are not proven by these unit tests.
- Files changed for this task: `android/app/src/main/java/com/aura/ai/voice/HandsFreeTranscriptMerger.kt`, `android/app/src/test/java/com/aura/ai/voice/HandsFreeTranscriptMergerTest.kt`, and this handover/status/test/next-step documentation. Pre-existing unrelated modified files were left intact.
- Git: local branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`; no configured remote. The checkout contains pre-existing user changes. No code commit or source push was made, and `main` was not modified. The existing GitHub integration branch is a separate checkout/source history; this local source change is not represented there.
- Next: obtain approval for the exact `1324…E5F6` APK hash; only then make a fresh data backup and update the original Aura package in place. Test the full displayed transcript and spoken answer twice. If ASR remains garbled, inspect the recognized locale/engine and capture session diagnostics before further policy changes. Investigate long response latency separately. Keep main untouched.

## Approved 1324 build installed on original Aura — 2026-11-13

- Owner approved the exact candidate SHA-256 `1324E4BBE21FEC7CFE8AE21F41700DA9F8C0AAFED12EB9B7B21BFA42CDCDE5F6` after the prior approval for 5A17 had expired by artifact change.
- Honor was connected over Wireless debugging. Pre-update package was `com.aura.ai.debug`, Aura AI, version 1.0.0/code 1; first-install time `2026-10-30 01:25:43`, prior last-update `2026-11-13 07:06:52`. Pulled installed APK hash matched 5A17; its signer matched the new build.
- Force-stopped Aura only to capture a consistent private-data backup. Backup directory `.gradle-aura-cache/device-backups/com.aura.ai.debug-pre-1324-20261113-072851/`; `private-data.tar` is 14,205,440 bytes, SHA-256 `44EE51B1DF093779D7C2F6D0D98FD1F6354B44A9CC74550EB4B8D428A83DCAD4`; tar validation passed with 127 entries. `installed-before.apk` also retained. No data was deleted.
- Installed the approved build with `adb install -r`; result `Success`. Pulled the installed base APK and verified exact SHA-256 match `1324E4BBE21FEC7CFE8AE21F41700DA9F8C0AAFED12EB9B7B21BFA42CDCDE5F6`; signature verification passed with the existing signer SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`. Package/version are unchanged; first-install time is unchanged; last-update became `2026-11-13 07:30:16`. `databases`, `files`, and `shared_prefs` directories remain. No uninstall, clear-data, or replacement app was used.
- Launched `com.aura.ai.debug/.MainActivity`; ADB confirmed it is top resumed. No new voice result has been reported yet. The exact transcript, spoken answer, wake, follow-up, interruption, and latency on this new APK are pending owner test. The earlier 5A17 voice test failed to recognize the intended prompt; do not count it as a pass.
- No source changes beyond the already documented incomplete-contraction guard. Automated verification remains focused transcript tests 23/23 and full app suite 784/784 with zero failures; assemble and signature checks passed. Device install verifies artifact identity only, not voice correctness.
- Git remains local `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no configured remote, with pre-existing edits; no source commit/push or main merge. GitHub handover is a communication record only.
- Next: collect the owner's spoken retest transcript and audible answer. If wrong, capture the new app's recognition engine/locale and request route, then diagnose the longer ASR error; measure response latency separately. Keep the backup and do not clear or uninstall anything.

## 1324 device voice retest failed; speech-bias follow-up in progress — 2026-11-13

- Owner tested updated original Aura after the approved 1324 build install. The spoken five-plus-five prompt was transcribed as unrelated profanity; Aura then spoke a refusal response. Owner interrupted the reply. This is a real-device failure, not a successful math answer. App DB inspection corroborated that the recognizer stored a garbled phrase and that the response was a refusal; no raw diagnostic transcript is copied into this handover.
- Voice logs show the bad reply was still being spoken at about 33.7 seconds when the owner interrupted. This is another observed slow turn. It does not indicate TTS or AI was correct; the request text was already wrong.
- The apostrophe-fragment filter in 1324 did not address this longer, complete but incorrect recognizer result. Added `SpeechRecognitionBiasPolicy.kt` with common wake, arithmetic, number and supported command phrase hints, and wired it into Android `RecognizerIntent.EXTRA_BIASING_STRINGS` from `SpeechToText.kt`. Added `SpeechRecognitionBiasPolicyTest.kt`. Android documents these as optional ranking hints, not guaranteed correction. This speech-bias source change is not yet test-verified or built into a new APK.
- The first focused Gradle attempt started at 07:37 and was still silent at KSP/compile when it was cancelled around 08:04; no successful test output was produced. A second run started at 08:04 with configuration-cache reuse and was cancelled shortly after, still silent at KSP. `gradlew --status` afterward reported no Gradle daemons running. Do not claim the bias policy passes tests or is in an installable APK.
- Current installed Honor build remains exact approved 1324 hash `1324E4BBE21FEC7CFE8AE21F41700DA9F8C0AAFED12EB9B7B21BFA42CDCDE5F6`; the validated data backup is preserved. No app data was cleared and no other package was installed.
- Next: finish the focused and full Android tests/build if the PC remains responsive; verify package/signature/new APK hash; ask approval for that new hash before any install; then retest exact transcript and answer. Diagnose ASR locale/backend and 30-second-plus response latency separately.

## Speech-hint build blocker — 2026-11-13

- Added `SpeechRecognitionBiasPolicy.kt` and wired it into `SpeechToText.kt`; added `SpeechRecognitionBiasPolicyTest.kt`. This follows the failed 1324 live test (garbled transcript/refusal) and is intended to bias Android recognition toward the wake phrase, spoken numbers/operators, and common voice commands. Android's bias extra is advisory, not guaranteed correction.
- Verification did not complete. The first focused Gradle run began at 07:37 and was cancelled around 08:04 after a prolonged no-output wait at `:app:kspDebugKotlin` / compilation while the PC was highly unresponsive. A second run began at 08:04, reused configuration cache, and was cancelled shortly after with the same quiet KSP state. A later `gradlew --status` reported no Gradle daemons running. No new unit-test result or APK from the bias change exists.
- The earlier contraction-guard APK 1324 remains installed and verified on the Honor; its full suite had passed 784 tests before the latest code changes. Its real-device speech test failed. No new APK was installed; backup remains `.gradle-aura-cache/device-backups/com.aura.ai.debug-pre-1324-20261113-072851/`.
- Files changed for the bias follow-up: `android/app/src/main/java/com/aura/ai/voice/SpeechToText.kt`, added `android/app/src/main/java/com/aura/ai/voice/SpeechRecognitionBiasPolicy.kt`, and added `android/app/src/test/java/com/aura/ai/voice/SpeechRecognitionBiasPolicyTest.kt`. The transcript-fragment guard files and existing dirty project files remain as previously recorded. Local docs were updated. No commit/push; branch remains `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941`, with no configured remote.
- Next: inspect the Gradle daemon/KSP logs and machine build load after Android Studio is idle. Then retry the focused compile/test once, not repeatedly in parallel. Only if it passes, run full tests/assemble, verify the new APK package/signer/hash, and request approval for that exact hash before installing. Keep the installed 1324 app and its data intact.

## Owner's latest Honor retest and focused build attempts — 2026-11-13

- Owner reported Aura heard a phrase resembling “Yo, yo, yo, let's … this five” and then refused the request as inappropriate. Treat this as a speech-recognition failure, not as the owner's intent. No correct “five plus five” transcript or answer was reported. The installed app is still the previously approved 1324 APK; the newer speech-bias source is not installed.
- Read-only device checks identified Android 15 and Google's `AiAiSpeechRecognitionService`. This identifies the Android speech provider, but does not establish whether that exact turn used on-device or network recognition. The test remains failed; no device pass is claimed.
- Focused test command was attempted from the repository root using the existing root Gradle wrapper and project-local `.gradle-aura-cache`. First run failed while Kotlin tried to create a daemon marker under the protected profile path `C:\Users\shawn\AppData\Local\kotlin\daemon` (`AccessDeniedException`). A retry with malformed property argument failed before testing because Gradle treated `.compiler.execution.strategy=in-process` as a task. A properly quoted `--project-prop kotlin.compiler.execution.strategy=in-process` retry reached `:app:kspDebugKotlin` but produced no further progress and was cancelled. The speech-bias unit tests therefore remain unrun; no fresh APK was produced.
- Root cause so far: Android speech recognition produced a nonsensical candidate, and Aura passed it into the assistant, which then refused that misheard text. Bias phrases are advisory only; the attempted bias change has not been verified on a build or device. Do not claim it fixes accuracy.
- Files already modified for this follow-up: `android/app/src/main/java/com/aura/ai/voice/SpeechToText.kt`, new `android/app/src/main/java/com/aura/ai/voice/SpeechRecognitionBiasPolicy.kt`, and new `android/app/src/test/java/com/aura/ai/voice/SpeechRecognitionBiasPolicyTest.kt`; these are local and unverified. The 1324 APK remains installed and the previously validated data backup remains intact. No install, uninstall, or data clear occurred in this follow-up.
- Workspace branch is `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`; `git remote -v` returned no configured remote. The working tree already contains many pre-existing modified files. No commit or push was made.
- Next: resolve the Kotlin daemon run-files permission without editing the user's global profile (or use a supported in-process compile configuration), verify KSP actually advances, then run the focused bias and transcript tests. If these pass, run the app test suite and build a new APK; verify package/signature/hash and obtain approval for that exact APK before installing. After install, collect the displayed transcript and spoken result. Keep recognition failures visible/diagnosable and never treat profanity-like ASR output as confirmed user intent.

## Project-local Kotlin daemon retry and wake-log check — 2026-11-13

- Re-ran the focused test from the repository root using `GRADLE_USER_HOME=.gradle-aura-cache`, offline dependencies, and Kotlin daemon `runFilesPath` redirected to `.kotlin/daemon`. This avoided the prior `AccessDeniedException` under the Windows profile, and a daemon marker was created inside the workspace.
- Gradle configured the project and reached `:app:kspDebugKotlin`, but then emitted no task progress for several minutes. The Gradle JVM and Kotlin JVM remained responsive, while CPU use barely changed; the run was interrupted. The focused test did not complete, so there is no test pass and no APK. The failure is an unresolved KSP/worker stall, not a reported source compilation error. A Windows process-command-line query was denied; do not infer which worker is stuck.
- Read-only Honor logcat from 09:12–09:20 showed repeated wake-listener final results with `wakePhraseDetected=false`. These events cannot be correlated with the owner's exact spoken test, so they are evidence of untriggered listener results, not proof that this particular test failed at wake detection. Package metadata still shows the approved 1324 build, with last update `2026-11-13 07:30:16`.
- No app source or APK changed in this follow-up. `.kotlin/daemon` is a build-runtime directory created in the workspace. Device data and the validated backup were untouched. `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, and `NEXT_STEPS.md` are the only files modified this turn.
- Branch/commit remain `codex/aura-original` / `471ef9d4c34bc62758908b9efe1f5dff2af54941`, with no configured remote and numerous pre-existing edits. No source commit or push was made.
- Next: inspect the KSP task/worker using Gradle `--info` or the task's own diagnostic output, with one controlled run and a longer progress window. If KSP completes, run the focused bias/transcript tests, then full app tests and assemble; verify APK identity and ask approval for that exact build before installing. Continue device work only on the approved original Aura package.

## Latest speech failure and full-suite verification — 2026-11-13

- Owner's latest Honor test: Aura rendered the arithmetic request as profanity-like words and refused it as inappropriate. This is an ASR failure; it does not represent the owner's intent. No correct answer was confirmed.
- Speech-bias source is now verified by automated tests: focused `SpeechRecognitionBiasPolicyTest`, `HandsFreeTranscriptMergerTest`, `WakeWordDetectorTest`, and `SimpleArithmeticCommandRouterTest` completed **31 tests, 0 failures/errors/skips**. Full Android unit suite completed **786 tests, 0 failures/errors/skips**. Commands ran offline, with in-process Kotlin compilation and `:app:kspDebugKotlin` excluded because generated outputs already existed. These passing unit tests do not prove a fresh KSP build or real-device ASR accuracy.
- A fresh `:app:assembleDebug` attempt passed `:app:kspDebugKotlin` and reached `:app:compileDebugKotlin`, then became effectively stalled: compiler process remained responsive at about 1.88 GB working set and CPU time advanced only about five seconds over repeated status checks. I stopped that Gradle job. No fresh APK was generated; the APK currently in the output directory predates this attempt (timestamp 07:23), so it must not be installed or described as current.
- Current installed Honor package remains approved `com.aura.ai.debug` build 1324 (`1324E4BBE21FEC7CFE8AE21F41700DA9F8C0AAFED12EB9B7B21BFA42CDCDE5F6`). No new install/uninstall/data clear occurred. Prior validated pre-1324 backup remains intact.
- Files changed in this continuation: only `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, and `NEXT_STEPS.md`; source changes for speech bias are earlier uncommitted local work. No commit/push: branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no Git remote configured, and the working tree contains extensive pre-existing edits.
- Next: diagnose why `compileDebugKotlin` becomes nearly idle after successful KSP, using Gradle task/worker diagnostics without launching parallel builds. Retry one controlled assemble, verify fresh APK package/signature/hash, then request approval for that exact artifact and a fresh device backup before install. On-device retest must record the actual transcript and answer; phrase biasing is advisory and not yet shown to fix recognition.

## Fresh compile and verified APK candidate — 2026-11-13

- After setting the Gradle daemon heap correctly to 3 GiB, `:app:compileDebugKotlin` completed successfully with warnings only. The full Kotlin rebuild took **1h 55m 46s**. A JVM thread snapshot during the slow phase showed Kotlin code generation in `OutputUtilsKt.writeAll` / `FileUtil.writeToFile` under the Android app's class-output directory; this indicates the delay was during class-file output, not a reported Kotlin source error. The emitted class directory began appearing before completion.
- `:app:assembleDebug` then completed successfully in **3m 6s**; compile and KSP were up to date. Fresh artifact: `android/app/build/outputs/apk/debug/app-debug.apk`, 106,331,946 bytes, SHA-256 `A0B8AC786077B158DFFA10C733F1BBC82EA9BED10056FBE3E5AED3713DA86FAC`.
- APK metadata verified with Android build tools: package `com.aura.ai.debug`, version `1.0.0` / code 1. `apksigner verify --verbose --print-certs` passed. Candidate signer certificate SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b` matches the currently installed approved 1324 APK pulled read-only from the Honor (pulled APK hash `1324E4BBE21FEC7CFE8AE21F41700DA9F8C0AAFED12EB9B7B21BFA42CDCDE5F6`). Update compatibility is verified.
- Unit tests already run against this source: focused **31/31 pass**; full Android unit suite **786/786 pass**. The full KSP task completed successfully on the immediately prior assemble attempt, and the latest Kotlin compilation succeeded. No real-device test of the new candidate has occurred.
- Current Honor still runs 1324. No data changes, install, uninstall, or clear occurred. Existing backup is older than the owner's most recent conversations, so create a fresh backup before installing. The exact new APK hash is different from prior approvals; ask for approval of `A0B8...6FAC` before installation.
- This turn's edited project files are only the handover/status/test/next-step docs; build outputs and `.gradle-aura-cache/device-verify/installed-aura-base.apk` are local build/verification artifacts. Branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no configured remote, many existing user edits; no commit/push.
- Outstanding: install only after exact-hash approval and fresh data backup; then test wake phrase, transcript accuracy, answer, subsequent turn and interruption on Honor. Latest old-build test misheard the prompt as profanity-like speech and refused; phrase hints are advisory and the new APK is not yet proven to solve it.

## Approved A0B8 Aura installation and data preservation — 2026-11-13

- Owner explicitly approved exact APK SHA-256 `A0B8AC786077B158DFFA10C733F1BBC82EA9BED10056FBE3E5AED3713DA86FAC` for backup, in-place install, and voice test.
- Confirmed Honor connected; pre-install app was `com.aura.ai.debug`, version 1.0.0/code 1, first install `2026-10-30 01:25:43`, last update `2026-11-13 07:30:16`. Rechecked candidate package and signer before action.
- Force-stopped the original Aura solely to obtain a consistent backup. Fresh private sandbox archive: `.gradle-aura-cache/device-backups/com.aura.ai.debug-pre-A0B8-20261113-140715/private-data.tar`, 14,209,536 bytes, SHA-256 `726B3AD48B9E3BC60D6758845E69A680EA0D16DA965CE123712CD2A47328CFEF`; `tar -tf` validated 127 entries. No data was deleted.
- Installed with `adb install -r`; result `Success`. First-install timestamp remains unchanged, version/package unchanged, last-update now `2026-11-13 14:07:50`. Data directories `databases`, `files`, and `shared_prefs` are present. Pulled installed base APK and verified SHA-256 exactly matches approved A0B8 artifact. Installed signer SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b` matches candidate.
- Launched using the package's manifest launcher intent; ADB confirms top-resumed activity `com.aura.ai.debug/com.aura.ai.MainActivity`. An earlier guessed component name was wrong and failed to launch; no app data was touched, and the proper launcher succeeded.
- No post-install speech result yet. Wake, transcript accuracy, correct spoken answer, turn continuation, and interruption remain pending. Do not call voice fixed until those device tests pass.
- This install follow-up changed only `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, and `NEXT_STEPS.md`; build and device-verification artifacts are under ignored `.gradle-aura-cache`. Branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no remote, no commit/push; other user edits remain untouched.

## Honor microphone contention observed after A0B8 install — 2026-11-13

- Original Aura is foreground and its `WakeWordService` is a foreground service. Immediately after launch, its log reported `Monitoring Aura microphone session ... (2 active recorder(s))` followed by `Android is silencing Aura's wake-word microphone capture`.
- `adb shell dumpsys audio` independently identified `com.openai.chatgpt` in `MODE_IN_COMMUNICATION`, `Active: true`, with playback active. The active ChatGPT voice session is the confirmed competing audio client at the time of this diagnostic; Android mic arbitration silenced Aura. Thus the pending spoken acceptance test is not yet a valid test of A0B8's ASR or wake behavior.
- Asked owner to end the ChatGPT Voice session, keep Aura open, and repeat the wake/math prompt. No result from a conflict-free test has been reported yet. Do not infer that the new APK's recognizer failed or passed from the silenced capture.
- No new source change, app permission change, or further phone-data operation occurred. The A0B8 backup and installed binary remain as documented above.

## Wake transcript handoff repair and voice style — 2026-11-14

- Owner's post-A0B8 device test failed: “Yo, yo, yo, what is five plus five?” was repeatedly captured only as fragments such as “what is”; Aura then answered an unrelated product/technology question. The prior log showed Vosk handing off on a live partial, Android speech recognition starting late, reporting “I didn't hear anything,” and the incomplete prefix still reaching the model.
- Fixed `WakeWordService.kt`: wake capture no longer stops and transfers the mic on a live partial command; command handling rejects incomplete transcript fragments before model routing. `HandsFreeTranscriptMerger.kt` centralizes selection and validation of platform, deterministic, and offline fallback transcripts. Removed the obsolete partial-handoff policy from `WakeWordSpeechPolicy.kt`.
- Added regression coverage in `HandsFreeTranscriptMergerTest.kt` for failed Android recognition with “what is,” complete offline commands, incomplete merged text, and contextual one-word replies; removed tests that expected the broken early handoff from `WakeWordSpeechPolicyTest.kt`.
- The pre-action acknowledgement was already wired as exactly `I'll be back` in `AgentOrchestrator` and `VoiceReplyAcknowledgementPolicy`; the full suite verifies that event. Updated `AgentPrompts.kt` with restrained military wording (`Affirmative`, `Copy that`, `Roger`, `Negative`, `Standing by`), NATO phonetic guidance for spelling only, and an occasional `Hasta la vista, baby` sign-off after successful tasks. Simple questions remain direct. Added `AgentPromptsTest.kt` coverage. The optional sign-off is prompt guidance, not a deterministic schedule.
- Automated verification: focused transcript/wake-policy tests passed **36/36** before the voice-style addition. The final full `:app:testDebugUnitTest` passed **787 tests, 0 failures, 0 errors, 0 skipped, across 177 XML suites** after both changes. Android main Kotlin compilation succeeded. Main `:app:kspDebugKotlin` was excluded because no KSP-annotated source changed; unit-test KSP ran successfully.
- Final `:app:assembleDebug` passed. Candidate: `android/app/build/outputs/apk/debug/app-debug.apk`, **106,332,495 bytes**, SHA-256 `F010A4E144451B587AB8D5D93F595A6A95EE64F24ADE761AB594F2B5AE3ED5B8`. Metadata and `aapt dump badging` confirm original package `com.aura.ai.debug`, version `1.0.0` / code `1`. `apksigner verify --print-certs` passed; signer SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b` matches the previously pulled installed Aura APK.
- Owner approved the exact candidate APK SHA-256 `F010A4E144451B587AB8D5D93F595A6A95EE64F24ADE761AB594F2B5AE3ED5B8` for in-place testing. No install or data operation has been performed yet: `adb devices -l` currently returns no device. Wake capture, end-to-end transcript, correct spoken answer, multi-turn behavior, interruptions, and hearing the chosen wording on the Honor remain **unverified**. The last known installed build is A0B8; after reconnection, re-check the installed app and make a fresh backup before installing the approved build.
- Files changed for this task: `WakeWordService.kt`, `HandsFreeTranscriptMerger.kt`, `WakeWordSpeechPolicy.kt`, `HandsFreeTranscriptMergerTest.kt`, `WakeWordSpeechPolicyTest.kt`, `AgentPrompts.kt`, `AgentPromptsTest.kt`, `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, and `NEXT_STEPS.md`. Temporary test-count/read-tail scripts are under ignored `.gradle-aura-cache` only.
- Git: branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`; no remote is configured and the checkout contains many pre-existing user edits. No commit or push was made. Preserve those edits and do not switch to another Aura/T1000 checkout.
- Next: after Honor reconnection, make and validate a fresh backup, install the already-approved exact build with in-place update only, verify package/signature/hash/data presence, then test the same spoken math prompt with other microphone sessions closed. Capture exact transcript and answer; if it still drops words, collect fresh `WakeWordService`/`SpeechToText` logs and the displayed transcript before changing code again.

## PC transcript/history verification and install approval — 2026-11-14

- Owner approved installing the exact original Aura candidate above. Fresh backup and install remain pending because `adb devices -l` still lists no Honor.
- Read-only review confirmed the Android chat UI persists and loads messages, searches saved turns, and offers copy-current-message/copy-all controls; `ConversationHistoryPolicyTest` and `ChatViewModelTest` are present. The PC app similarly includes saved conversation history, transcript formatting, search, and copy UI.
- PC verification: `pnpm.cmd typecheck` passed. The default `node --test app/simple-arithmetic.test.mjs` could not spawn its worker under this restricted Windows session (`EPERM`). Re-run with `node --test --test-isolation=none app/simple-arithmetic.test.mjs` passed **22/22** tests, including transcript copy formatting, saved memory handling, speech locale/preview, voice selection behavior, provider-key resolution, wake alternatives, and browser barge-in policy.
- No source files changed in this follow-up; only this handover, `PROJECT_STATUS.md`, and `NEXT_STEPS.md` were updated. The approved APK remains SHA-256 `F010A4E144451B587AB8D5D93F595A6A95EE64F24ADE761AB594F2B5AE3ED5B8`; no installation or app-data operation occurred.
- Git remains on `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`; no remote and no commit. Preserve pre-existing changes.
- Next: owner reconnects the Honor; verify original package/install state, back up current app data, install the already-approved APK in place, verify app data and artifact hash, and run the documented live voice test.

## Recheck of approved APK — 2026-11-14

- Recomputed the current candidate artifact hash. `android/app/build/outputs/apk/debug/app-debug.apk` exists (106,332,495 bytes) and its SHA-256 still exactly matches the owner's installation approval: `F010A4E144451B587AB8D5D93F595A6A95EE64F24ADE761AB594F2B5AE3ED5B8`.
- ADB still lists no Honor. No backup, install, app launch, or data operation was possible or performed. Approval remains valid for this exact artifact; any rebuilt artifact would require its own approval before installation.
- No application source changed. Documentation updated: `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, and `NEXT_STEPS.md`.
- Git remains `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941`, with no remote configured and existing user changes preserved. No commit/push.
- Next step: reconnect the Honor; verify original Aura package and signing state, create/validate a fresh app-data backup, install this exact approved APK in place, and capture actual voice test results.

## Wake/transcript regression rerun — 2026-11-14

- Reran the focused Android suite from the repository root with the workspace-local Gradle cache: `:app:testDebugUnitTest --tests com.aura.ai.voice.wake.WakeWordDetectorTest --tests com.aura.ai.voice.HandsFreeTranscriptMergerTest --no-daemon`.
- Result: **30 tests, 0 failures, 0 errors, 0 skipped, 2 suites**; Gradle reported `BUILD SUCCESSFUL` in 1m 58s. This verifies code policies only, not Honor microphone or recognition behavior.
- No application source changed. The approved APK remains the previously hash-verified candidate; ADB still has no connected Honor. No backup, install, or user-data operation occurred.
- Git remains `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941`, with no remote and pre-existing user edits preserved; no commit/push.
- Next: reconnect Honor, verify the original Aura package/signature, create and validate a fresh backup, install only the exact approved APK in place, and perform spoken acceptance tests.

## PC wake phrase parity repair — 2026-11-14

- Updated `app/hands-free-policy.ts` so the PC browser's “Yo, yo, yo” matcher recognizes the same narrow ASR variants already accepted by Android (`yoh`, `you`, `yoo`, `yeah`, `yeh`, `ya`, `yah`). It still requires three wake syllables before a command is routed; one- and two-word incidental speech do not activate the command path.
- Added two regression cases in `app/simple-arithmetic.test.mjs` for South African pronunciation variants and for wake-plus-math routing.
- Verification: `node --test --test-isolation=none app/simple-arithmetic.test.mjs` passed **24/24**; `pnpm.cmd typecheck` passed. An initial run exposed the preview counter still using the old token list; that was fixed before the passing rerun.
- No live browser microphone test was run. No Android source or APK changed; approved APK remains `F010A4E144451B587AB8D5D93F595A6A95EE64F24ADE761AB594F2B5AE3ED5B8`. Honor remains disconnected, so install and live Android voice tests remain pending.
- Changed files this task: `app/hands-free-policy.ts`, `app/simple-arithmetic.test.mjs`, `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, `NEXT_STEPS.md`.
- Git remains `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no remote, no commit/push; preserve existing user edits.
- Next: test PC wake recognition in Chrome/Edge with the microphone available. Reconnect the Honor to proceed with the already-approved Android APK and capture real-device transcripts/audio.

## PC preview launch attempt — 2026-11-14

- Checked local preview ports 3008, 3005, and 3001; none responded. Attempted to launch the existing Next.js dev server on loopback (`127.0.0.1:3008`) without changing source or exposing it to the LAN.
- Launch is blocked in this environment: Next.js `next dev` failed while forking its server worker with Windows `EPERM` (`syscall: spawn`). The existing production `.next/BUILD_ID` is present but may predate the latest source change, so it was not served as current UI verification.
- No live browser UI or microphone test completed. Code-level checks remain `pnpm.cmd typecheck` passed and PC policy tests 24/24 passed. No Android source/build changes in this attempt.
- Rechecked Android state: approved APK still hashes to `F010A4E144451B587AB8D5D93F595A6A95EE64F24ADE761AB594F2B5AE3ED5B8`; ADB lists no device. No backup/install/data action.
- Git `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no configured remote, no commit/push; preserve pre-existing edits.
- Next: run the preview in an environment that permits Next.js worker spawning or use a verified current production build; then test PC microphone/wake/result. Once Honor reconnects, proceed with the approved exact APK and fresh backup.

## Local PC preview recovered — 2026-11-14

- Started the existing Next.js 16.3.3 dev server on loopback `127.0.0.1:3008` after allowing the worker process to spawn. The live server reported ready; an HTTP GET returned **200**, page title `Aura AI | Your personal assistant`, 30,456-byte HTML containing Aura markup. Server session `40912` remained active after the request.
- Attempted visual UI inspection in Chrome, but Computer Use stopped because it could not determine the current Windows browser URL with enough confidence to enforce its safety policy. No browser input or permission changes were made. This verifies the HTTP page response only; hands-free UI, microphone permission, wake recognition, and spoken response remain unverified.
- The PC wake matcher change is present; its tests passed 24/24 and `pnpm.cmd typecheck` passed as documented above. No further source change in this preview check.
- Android approved candidate remains hash `F010A4E144451B587AB8D5D93F595A6A95EE64F24ADE761AB594F2B5AE3ED5B8`; ADB lists no Honor. No backup, install, or data operation.
- Git remains `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941`; no remote, no commit/push, user edits preserved.
- Next: open `http://127.0.0.1:3008/` in Chrome or Edge and perform PC microphone/wake testing with browser UI; reconnect Honor for the already-approved Android install and live test.
## Voice timeout diagnostics and military-style acknowledgement audit — 2026-11-14

- Confirmed existing Aura code already implements the requested command-language behavior: `VoiceReplyAcknowledgementPolicy.MESSAGE` is exactly “I'll be back” for actionable spoken tasks; `AgentPrompts` permits concise, situational “Affirmative”, “Copy that”, “Roger”, “Negative”, and “Standing by”, uses Alpha/Bravo/Charlie/Delta/Echo only to spell/clarify letters, and allows “Hasta la vista, baby” only occasionally after successful completion. No code change was needed for the military phrasing request. Automated prompt/acknowledgement tests passed; this does not prove the selected TTS voice actually rendered those words on the disconnected Honor.
- Added privacy-safe recognition timeout diagnostics in `android/app/src/main/java/com/aura/ai/voice/SpeechToText.kt`: timeout logs record phase, selected backend, language, whether partial words were observed, whether offline recognition had started, and elapsed milliseconds. No audio or transcript text is added to timeout logs.
- Source inspection found quiet standby recognizes a wake phrase plus a same-utterance command directly through bundled small Vosk, while Android SpeechRecognizer is used for follow-up turns / wake-only flows. This is a plausible explanation for the user's garbled same-utterance transcript, not a confirmed device diagnosis. Do not claim speech recognition fixed until the Honor is reconnected and logs plus exact transcripts confirm it.
- Focused test command from repo root: `:app:testDebugUnitTest --tests com.aura.ai.voice.SpeechRecognitionTimeoutPolicyTest --tests com.aura.ai.voice.HandsFreeTranscriptMergerTest --tests com.aura.ai.agent.AgentPromptsTest --tests com.aura.ai.voice.VoiceReplyAcknowledgementPolicyTest`; **BUILD SUCCESSFUL**, 40 selected tests passed (40 passed, 0 failed/errors/skipped). Kotlin daemon marker access was denied, then Gradle's in-process compiler fallback completed successfully (3m22s). An initial attempt from the `android` subdirectory failed because the wrapper is at repository root; rerun from root succeeded.
- Files changed in this task: `android/app/src/main/java/com/aura/ai/voice/SpeechToText.kt`, `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, `NEXT_STEPS.md`. No APK rebuilt/installed. Honor remains absent from ADB, so real-device transcript, wake, interruption, and TTS wording remain unverified. Approved exact APK is still `F010A4E144451B587AB8D5D93F595A6A95EE64F24ADE761AB594F2B5AE3ED5B8`; only after reconnect: make and validate a fresh app-data backup, verify signer compatibility, then install in place.
- Git remains branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no configured local remote, and a dirty user worktree. No local commit/push. The connected GitHub integration handover was updated separately in docs-only commits `96bd95b599f32c4a0535028d0cfe56af562b8116`, `9c51a64ce454fdd8a81a078b45e4a8e68986b97b`, `6f351e8736825c841385824cf2d85a0346015143`, and `03945ec66eda58575b2c611ec926cfbe64297801` (parent handover commit `d25c4660aca7041306ac971bac1f244d93540bf2`). No local source was synchronized; the timeout diagnostic code remains only in this no-remote local checkout.
## Fresh Android debug artifact built — 2026-11-14

- Built from the active local checkout with `:app:assembleDebug`; **BUILD SUCCESSFUL**. APK: `android/app/build/outputs/apk/debug/app-debug.apk`, package `com.aura.ai.debug`, version `1.0.0` / code `1`, size 106,018,493 bytes, SHA-256 `8D822DB1088C4C0CF0310BA981C5F8BD893172E41A3EADA7C6D269CE5521B901`. `apksigner verify --print-certs` succeeded; Android Debug signer SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`.
- This is a new artifact and differs from the previously owner-approved APK hash `F010A4E144451B587AB8D5D93F595A6A95EE64F24ADE761AB594F2B5AE3ED5B8`. No approval to install this new hash exists; do not install it until approved. ADB still sees no device, so no fresh app-data backup, installed signature comparison, or device test occurred.
- Android focused test suite from this task passed 40/40 selected tests. `git diff --check` found no whitespace errors; Git printed only its existing LF-to-CRLF working-tree warnings.
- GitHub handover remains documentation-only and is not source-synced with this local checkout. The local worktree is dirty on `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941`, with no configured remote; no local commit/push or production merge occurred.
## Current spoken acknowledgement source audit — 2026-11-14

- A repository-wide scan of Android and PC runtime source found no executable fixed response that speaks “I'm on it”. Current `VoiceReplyAcknowledgementPolicy.MESSAGE` is exactly “I'll be back”, and the agent prompt explicitly rejects “I'm on it” as filler. The prompt also permits situational “Affirmative”, “Copy that”, “Roger”, “Negative”, and “Standing by”; NATO words are for spelling, and “Hasta la vista, baby” is only an occasional successful-task sign-off.
- Older handover/status entries documenting a previous delayed “I'm on it” filler are historical and superseded by this source audit. The model may still generate wording contrary to its prompt; only the Honor audio check can verify spoken output.
- This check is source inspection, not speech playback. The fresh local APK (SHA `8D822DB1088C4C0CF0310BA981C5F8BD893172E41A3EADA7C6D269CE5521B901`) passed signature/package verification but is not approved for installation. No Honor appeared in ADB.
- Latest GitHub integration handover docs-only commit after this report: 14ff01ae47549a9caa19c6623571a312bea71f8f; local source remains separate and unsynchronized.

## App Builder timeout visibility and local Qwen generation check — 2026-11-14

- Added live App Builder progress display: elapsed wall time continues through the model's cold start, then streamed character counts update as text arrives. Provider fallback resets the count when partial output is discarded. This is diagnostic visibility; it does not extend the request deadline or itself fix a true timeout.
- Local Ollama 0.40.16 served a Builder-shaped one-screen checklist request using `qwen3:1.7b`, `think:false`, `num_ctx=4096`, `num_predict=1024`, and one-shot unload. It completed in **83.6s**, returned 806 output tokens / 2,818 characters, started with HTML (in a code fence), ended with `</html>`, and `done_reason=stop`. This proves a compact raw local generation works on this PC, not the Android app's full generation/file-save flow.
- To honor resource-use preference, the model was explicitly stopped after the probe; `/api/ps` then reported 0 loaded models. No model was downloaded and the Ollama service remained available.
- Android verification: `:app:testDebugUnitTest --tests com.aura.ai.builder.AppBuilderProviderPolicyTest` **BUILD SUCCESSFUL**, 12 tests, 0 failures/errors/skips. `:app:assembleDebug` **BUILD SUCCESSFUL**. APK `android/app/build/outputs/apk/debug/app-debug.apk`: SHA-256 `5FAE3B07ADECFEA03670F37A9BAB88E21C377AAF3AFA88B0F47D8F437ACF08A4`, package `com.aura.ai.debug`, version 1.0.0/code 1, size 106,018,493 bytes. `apksigner verify` passed; signer SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`.
- This APK is a new hash and has not been approved for install. ADB still sees no Honor; no data backup, installed signer comparison, phone installation, or in-app Build app test happened. The Honor's saved Builder timeout value cannot be read in this environment; the code default is 600 seconds, but an older saved slider value may override it.
- Changed files: `android/app/src/main/java/com/aura/ai/builder/AppBuilderRepository.kt`, `android/app/src/main/java/com/aura/ai/ui/builder/AppBuilderViewModel.kt`, `android/app/src/main/java/com/aura/ai/ui/builder/AppBuilderScreen.kt`, `android/app/src/test/java/com/aura/ai/builder/AppBuilderProviderPolicyTest.kt`, and four local handover/status files.
- Git: branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no local remote, pre-existing dirty work preserved; no local commit/push. GitHub integration handover is a separate docs-only checkout/branch and does not contain this local code.
- Next: reconnect Honor; inspect its displayed Build time limit, back up app data and compare package signer before installing this exact new hash (approval required), then run the actual in-app build and verify a new HTML file appears. If it still times out, capture configured timeout, selected model/endpoint, elapsed time, and characters received before changing timeout/resource behavior.
# Active wake-to-command recognition handoff — 2026-11-14

- Updated `WakeWordSpeechPolicy.commandPrefixForActiveCapture` and `WakeWordService.WakeListener.onPartialResult`: once the wake phrase is detected and a non-empty command follows it, Aura starts Android's stronger speech recognizer with the Vosk partial command retained as a prefix. Standalone wake phrase, active wake acknowledgement, and an already-running command capture do not trigger a second recognizer. This is intended to improve same-utterance wake-plus-command recognition; device behavior is not yet verified.
- Added regression cases for a wake-plus-command partial and for wake-only/acknowledgement/capture-active no-handoff cases.
- Follow-up wording check: `:app:testDebugUnitTest --tests com.aura.ai.agent.AgentPromptsTest --tests com.aura.ai.voice.VoiceReplyAcknowledgementPolicyTest` passed **7/7** (5 prompt tests, 2 acknowledgement policy tests).
- Files changed for this task: `android/app/src/main/java/com/aura/ai/voice/wake/WakeWordSpeechPolicy.kt`, `android/app/src/main/java/com/aura/ai/voice/WakeWordService.kt`, `android/app/src/test/java/com/aura/ai/voice/wake/WakeWordSpeechPolicyTest.kt`, `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, and `NEXT_STEPS.md`.
- Military-style response wording is already configured: one fixed “I'll be back” pre-action acknowledgement; concise “Affirmative”, “Copy that”, “Roger”, “Negative”, and “Standing by” only when appropriate; Alpha/Bravo/Charlie/Delta/Echo only for spelling; optional “Hasta la vista, baby” after successful completion. No voice wording code change was needed for the latest request.
- Tests: `:app:testDebugUnitTest --tests com.aura.ai.voice.wake.WakeWordSpeechPolicyTest --tests com.aura.ai.voice.wake.WakePhraseSessionTest --tests com.aura.ai.voice.HandsFreeTranscriptMergerTest` — **54 passed, 0 failed, 0 errors, 0 skipped**. Gradle reported `BUILD SUCCESSFUL`; the Kotlin daemon could not access its temp marker, then the in-process fallback completed the test compile.
- Build: `:app:assembleDebug` — **BUILD SUCCESSFUL**. APK `android/app/build/outputs/apk/debug/app-debug.apk`, package `com.aura.ai.debug`, version `1.0.0` / code `1`, SHA-256 `C2E3E2D7620FE3F64CC74674F0A75821DDCCCA4457F27B9AAAC1BCDB60EEBF40`; `apksigner verify --print-certs` passed, signer SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`.
- `git diff --check` passed. Branch is `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`; no local remote is configured and there are extensive pre-existing user edits. No commit or push was made; source tree was preserved.
- GitHub communication handover only: docs commits `1afb836688fad49b63ed93044050d034ce7d9596`, `f3599da1961c0179dd24cc3943a65795a37d838a`, and `a651be4c2ce65f5aafda2d33eb4127592cbb5030` on `integration/aura-voice-consolidation`; no local source code was copied or synced to that branch, and `main` was not changed.
- Device status: `adb devices` lists no Honor. No installation, backup, or physical voice test occurred. The user's prior approval was for APK SHA-256 `F010A4E144451B587AB8D5D93F595A6A95EE64F24ADE761AB594F2B5AE3ED5B8`, not this build; do not install the new APK until the exact new hash is approved. Do not claim transcription, continuous listening, or speech quality is fixed without Honor testing.
- Next: reconnect Honor; make and validate a fresh app-data backup and compare installed signer before seeking approval for this exact APK; then test “Yo, yo, yo, what is five plus five?” and capture exact on-screen transcript, spoken reply, and logs. If same-utterance handoff still truncates or garbles, diagnose the on-device recognizer transitions before another change.
# PC companion live-state verification — 2026-11-14

- Inspected the existing Chrome Aura page at `http://127.0.0.1:3008/` read-only. A request returned HTTP 200, title `Aura AI | Your personal assistant`, and 30,456-byte HTML. The open UI showed “Ollama ready”, local model `qwen3:1.7b`, two models available, and the hands-free toggle enabled. No microphone test or new user message was submitted.
- Current Settings UI displays the selected ElevenLabs custom voice as unavailable and the status “ElevenLabs rejected the saved API key.” Therefore the requested Austrian voice cannot currently be verified or spoken by the PC app. The UI explicitly avoids an alternate voice. No key was inspected, copied, transmitted, or changed. The owner must replace the rejected key in Aura Settings directly, then load the saved voices and preview/select the intended voice; do not send the key in chat.
- PC verification: `pnpm.cmd typecheck` passed. Focused tests `node --test --test-isolation=none app/simple-arithmetic.test.mjs app/website-open-status.test.mjs app/api/windows-control/local-request-policy.test.mjs` passed **32/32**. This does not test live microphone recognition, TTS, barge-in, cloud inference, or the Android app.
- Phone state: `adb devices -l` still lists no Honor; no install, app data, Android permission, or device test occurred.
- No source code changed in this continuation. Local Git remains `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no local remote, with pre-existing dirty user files preserved; no commit/push. The only remote update is a documentation-only handover commit listed below. Production `main` is unchanged.
- GitHub `AURA_INTEGRATION_HANDOVER.md` documentation-only commit: `b01f1453b7ff40329cea955a9bd906c7e8b837c2` on `integration/aura-voice-consolidation`; local code was not copied and `main` was not changed.
- Next: the owner replaces the rejected ElevenLabs credential directly in Aura Settings, loads voices and selects/previews the Austrian voice. In parallel, reconnect the Honor and perform the previously approved exact-build install only after fresh backup/signature checks and approval for the new APK hash if needed. Then verify wake, transcript, response, repeated turns, interruptions and actual voice audio on the phone.
# Full Android regression suite — 2026-11-14

- Re-read the current handover, project status, AGENTS rules, next steps, and voice test notes before verification. Local branch remains `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941`; no local remote, existing dirty user edits preserved.
- Full test command: `:app:testDebugUnitTest --offline --max-workers=1` with repository-local Gradle cache. Result: **BUILD SUCCESSFUL**, **791 tests / 177 suites**, 0 failures, 0 errors, 0 skipped. `git diff --check` passed.
- A first invocation incorrectly passed a PowerShell-split `-P` argument, and Gradle rejected it as a nonexistent task before running tests. Retried without that option; the complete suite passed. No code source changed.
- Current device evidence remains unchanged: ADB lists no Honor; no backup, install, permission change, or Android voice test. The current debug APK hash remains `C2E3E2D7620FE3F64CC74674F0A75821DDCCCA4457F27B9AAAC1BCDB60EEBF40`; it is not the previously approved exact hash. Do not install it without approval for that hash.
- PC runtime remains HTTP 200 with local Ollama shown ready, but Settings reports ElevenLabs rejected the saved key and the selected custom voice is unavailable. The owner needs to replace the key directly in Aura Settings; no key was accessed or changed.
- Files changed in this continuation: local documentation only (`AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, `NEXT_STEPS.md`). No source changes, local commit, or push. GitHub handover is updated docs-only separately; `main` is unchanged.
- GitHub documentation-only handover commit: `b6b5fef8c372f1fe60f33436f8f3f6199be8c040` on `integration/aura-voice-consolidation`; local code was not synced, merged, or pushed.
- Next: owner replaces/revalidates ElevenLabs key in the PC app to unblock the Austrian voice. Reconnect Honor, back up data and verify signer before any exact-hash-approved installation, then perform real wake/transcript/answer/turn/interrupt/TTS tests.
# Military voice wording verification — 2026-11-14

- Reviewed the current original Aura source before editing. `AgentPrompts` already asks for concise, situational military wording (“Affirmative”, “Copy that”, “Roger”, “Negative”, “Standing by”), limits Alpha/Bravo/Charlie/Delta/Echo to spelling/clarification, and permits “Hasta la vista, baby” only as an occasional sign-off after success. The spoken action acknowledgement is deterministically “I'll be back” in `AgentOrchestrator`/`VoiceReplyAcknowledgementPolicy`.
- No source change was needed for this request. This style text is an LLM instruction for ordinary generated answers; unlike the fixed pre-action acknowledgement, it cannot guarantee that every locally generated answer will follow the style. No device audio was tested in this check.
- Verification: `:app:testDebugUnitTest --tests com.aura.ai.agent.AgentPromptsTest --tests com.aura.ai.voice.VoiceReplyAcknowledgementPolicyTest --offline --max-workers=1` — **BUILD SUCCESSFUL**, 7 tests (5 prompt, 2 acknowledgement), 0 failures/errors/skips. `git diff --check -- AI_HANDOVER.md PROJECT_STATUS.md VOICE_TESTS.md NEXT_STEPS.md` passed (only Git's existing LF-to-CRLF notices).
- Files changed: documentation only (`AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, `NEXT_STEPS.md`). Branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`; no local remote, existing dirty work preserved; no commit/push. Honor is not connected in ADB, so the user-approved exact APK (`F010A4E144451B587AB8D5D93F595A6A95EE64F24ADE761AB594F2B5AE3ED5B8`) was not installed and no real-device voice test occurred.
- GitHub communication handover updated on `integration/aura-voice-consolidation`, docs-only commit `65b6974813419bf8316420d95d5dddd83cdca3fd`; no source sync or production `main` change.
- Next: on the Honor, verify the exact approved APK through backup/package/signer checks, then test acknowledgement plus final TTS wording. If the model still says “I'm on it” or ignores the style, capture the exact displayed and spoken output before implementing a narrowly scoped output policy; do not alter ordinary answers or the user's fixed “I'll be back” action acknowledgement.
# Military wake acknowledgement implementation — 2026-11-14

- Changed the wake response from “I'm listening. Go ahead.” to the deterministic military-style line “Standing by. Go ahead.” `WakeAcknowledgementPolicy.MESSAGE` is now the single source for this line and `WakeWordService` speaks that constant. The pre-action response remains exactly “I'll be back”; the agent prompt still includes situational “Affirmative”, “Copy that”, “Roger”, “Negative”, “Standing by”, contextual NATO spelling, and success-only occasional “Hasta la vista, baby”.
- Changed files: `android/app/src/main/java/com/aura/ai/voice/wake/WakeAcknowledgementPolicy.kt`, `android/app/src/main/java/com/aura/ai/voice/WakeWordService.kt`, and `android/app/src/test/java/com/aura/ai/voice/wake/WakeAcknowledgementPolicyTest.kt`; documentation: `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, `NEXT_STEPS.md`.
- Android test command: `:app:testDebugUnitTest --offline --max-workers=1` — **BUILD SUCCESSFUL**, **792 tests**, 0 failures/errors/skips. The Kotlin daemon could not create a temporary marker under the user profile; Gradle's in-process fallback compiled and the full suite completed successfully. APK command `:app:assembleDebug --offline --max-workers=1` — **BUILD SUCCESSFUL**.
- APK `android/app/build/outputs/apk/debug/app-debug.apk`: package `com.aura.ai.debug`, version 1.0.0/code 1, SHA-256 `4856A5FA0D6062669B57BC6F6FA0EC40513D742266AD7FDBB84F45BEBCDFAF60`; `apksigner verify --print-certs` passed, signer SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`.
- Device acceptance: `adb devices -l` lists no Honor. The owner's install authorization names the earlier APK hash `F010A4E144451B587AB8D5D93F595A6A95EE64F24ADE761AB594F2B5AE3ED5B8`; it does not authorize this newly built hash. No backup, install, or real audio test occurred. No voice/accent quality or continuous-conversation claim is made from unit tests.
- Git: local branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no configured remote and existing dirty user edits preserved. No local commit/push. GitHub handover docs-only commit `65b6974813419bf8316420d95d5dddd83cdca3fd` on `integration/aura-voice-consolidation` documents the prior review; this local code has not been synced there and production `main` is unchanged.
- Next: reconnect Honor, back up app data and verify installed package/signer, then request approval for this exact new APK hash if the owner wants it installed. Test wake phrase, “Standing by. Go ahead,” full transcript, spoken answer, multi-turn, interruption, local/cloud routing and selected Austrian voice. Current PC Settings still reports the saved ElevenLabs key rejected; the owner must replace it directly in Aura Settings.
# Windows desktop-agent live check — 2026-11-14

- Re-read the current handover, project status, `AGENTS.md`, and next steps before verification. Local Aura preview at `http://127.0.0.1:3008/` returned HTTP 200.
- Read-only `GET /api/windows-control` reported 175 Start-menu apps, 8 open windows, and `phonePaired=false`. The Honor remains absent from `adb devices -l`.
- Used the existing Windows control route to open the Start-menu Calculator app. The API returned `opened=Calculator`; a fresh window snapshot found one Calculator window (`ApplicationFrameHost`). Read-only UI Automation inspection returned 37 controls and visible text. Invoking the Calculator history flyout was reported as unverified; no claim is made that the flyout state was independently confirmed.
- Closed the test Calculator window using its visible Close control. The route returned an invoked result; a fresh window snapshot found 0 Calculator windows. This confirms open and close on this PC session; it does not verify browser navigation, arbitrary app workflows, phone pairing, file modifications, or end-to-end conversational tool dispatch.
- No source code changed and no automated tests were run for this live check. No messages, files, accounts, firewall, or phone data were changed.
- Changed files: documentation only (`AI_HANDOVER.md`, `PROJECT_STATUS.md`, `NEXT_STEPS.md`). Local branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no configured remote and existing dirty user changes preserved; no local commit/push. GitHub handover update is docs-only; local source is not synced and production `main` is unchanged.
- Next: restore/verify Honor wireless ADB and pair it to the PC from Aura's setup, then test actual PC/phone handoff. Continue separate voice/TTS/interrupt tests on the real phone; device microphone and the saved Austrian voice remain unverified. Do not infer broad desktop control success from the Calculator check.
# Private Android-to-Windows pairing session — 2026-11-14

- Read current handover/status/agent instructions before creating a pairing session. The existing Aura PC route bound its Android agent listener to private LAN address `192.168.8.18`, port `3002`; no firewall rule or public Ollama exposure was added.
- The pairing endpoint returned a session-only bearer code. A request without authorization returned HTTP **403**; with the generated bearer it returned HTTP **200** and the authorized read-only listing (175 apps, 10 windows). This verifies the private listener and access gate. The Android app has not yet entered the code, so phone pairing is not end-to-end confirmed.
- The exact bearer code was provided directly to the owner in the final response; it is intentionally omitted from source files, local handover, and GitHub. It remains valid only while this Aura PC runtime stays active and can be revoked from the PC app.
- A first `Invoke-RestMethod` probe used the configured local proxy and failed before reaching the LAN service. Retrying with proxy bypass reached the host; unauthenticated 403 and authorized 200 results were then observed. Do not treat that initial proxy failure as a service failure.
- Honor still does not appear in ADB. No Android settings were changed, no APK was installed, and no voice/device behavior was tested.
- Changed files: docs only (`AI_HANDOVER.md`, `PROJECT_STATUS.md`, `NEXT_STEPS.md`). Local branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no local remote, existing user edits preserved; no local commit/push. GitHub handover will be updated docs-only; local code remains unsynchronized, `main` unchanged.
- Next: on the Honor, open Aura > Settings > Windows desktop agent and enter PC address `192.168.8.18`, port `3002`, and the pairing code supplied directly to the owner. Then test an authenticated read-only phone request. Recreate the session if the PC Aura process restarts.

## Refreshed Android-to-PC pairing session — 2026-11-14

- Rechecked live state: PC preview `http://127.0.0.1:3008/` returned HTTP 200, but the prior Android agent listener had stopped. ADB still lists no connected devices.
- Created a fresh private pairing session from the existing PC Aura service. Address `192.168.8.18`, port `3002`. The bearer code was provided directly to the owner and is intentionally omitted from this repository and GitHub handover.
- Verified the new session over LAN: authenticated read-only request returned 175 apps, 11 windows, and 2 saved Ollama model entries; unauthenticated request returned HTTP 403. This verifies the PC listener/access gate, not Android-side pairing.
- No source, app data, firewall rules, public endpoints, or APKs were changed. Android pairing and real-device voice tests remain pending because ADB has no Honor connection.
- Git: local branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`; no configured remote. Existing dirty user files remain untouched; no local commit/push.
- Next: enter the fresh address/port/code in original Aura Android Settings → Windows desktop agent, tap Save and test, then verify a phone-originated listing. Recreate the code if Aura on the PC restarts.

## Extend paired Windows agent actions to Android — 2026-11-14

- Added Android-side RPC support for the existing guarded PC actions `open_website`, `search_files`, `open_file`, `read_visible_text`, and `type_into_field`. The PC route already validates HTTP(S) URLs, confines file operations to named user folders, excludes password/editable controls from reads, and verifies field entry without submitting. The Android client validates the PC's confirmation payload and reports browser dispatch as unverified until page load is independently observed. Visible text is explicitly marked untrusted for the model.
- Updated the agent tool catalog and planner instructions so the model can route those explicit user requests. It is still blocked from arbitrary commands, button activation/submission, reading password/editable field values, and uncontrolled file paths.
- Changed by this task: `android/app/src/main/java/com/aura/ai/agent/tool/WindowsDesktopAgentClient.kt`, `android/app/src/main/java/com/aura/ai/agent/AgentPrompts.kt`, `android/app/src/test/java/com/aura/ai/agent/tool/WindowsDesktopAgentClientTest.kt`, `android/app/src/test/java/com/aura/ai/agent/AgentPromptsTest.kt`. `AgentPrompts.kt` and its test already contained unrelated user edits before this patch; those edits were preserved.
- Tests: `:app:testDebugUnitTest --offline --max-workers=1 --tests com.aura.ai.agent.tool.WindowsDesktopAgentClientTest --tests com.aura.ai.agent.AgentPromptsTest` passed **25 tests** (19 Windows client, 6 prompt), 0 failures/errors/skips. The initial shared Gradle user-home wrapper lock attempt failed with access denied; rerun using `GRADLE_USER_HOME=.gradle-aura-cache` completed successfully. Kotlin daemon temporary-marker access is denied in this environment; Gradle's in-process fallback compiled successfully.
- Build: `:app:assembleDebug --offline --max-workers=1` **BUILD SUCCESSFUL**. APK `android/app/build/outputs/apk/debug/app-debug.apk`, package `com.aura.ai.debug`, version `1.0.0` / code `1`, SHA-256 `0BC02E5F95C208AC36035235E01E04ECE1AEE078AC3B0E6C3FD8D6682F7CC508`. `apksigner verify --print-certs` passed; signer SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`.
- Device: ADB still sees no Honor. No backup or install was performed; the owner's exact-hash approval names a different APK (`F010A4E...ED5B8`). This new build is not installed. Phone-originated web/file/app tests, voice/tool dispatch, and compatibility with the installed package remain unverified.
- Git: local branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`; no remote. Many existing user changes remain; none were discarded. No local commit/push. No source sync or merge to GitHub/main.
- Next: reconnect Honor, make a fresh app-data backup, verify installed package and signer, and obtain approval for this exact APK hash before installing it in place. Then test the Android connector against the currently active private PC listener and verify web dispatch, scoped file search/open, visible-text reading, and no-submit field filling. The pairing session expires if the PC Aura runtime restarts.

## Pairing and build approval state rechecked — 2026-11-14

- Revalidated the current pairing session without changing it: authenticated request to `192.168.8.18:3002` still returns 175 apps, 12 windows, and 2 saved model entries; unauthenticated request still returns HTTP 403. The previously supplied one-time code remains live while the PC Aura runtime stays up.
- `adb devices -l` still has no connected Honor. The pending install approval is for APK SHA-256 `0BC02E5F95C208AC36035235E01E04ECE1AEE078AC3B0E6C3FD8D6682F7CC508`; earlier approval was for another hash. No backup or install occurred.
- No source or user data changed and no additional APK was produced. Continue with phone-side pairing / backup / exact-build approval before end-to-end tests.

## Full Android regression after paired-PC connector extension — 2026-11-14

- Ran `:app:testDebugUnitTest --offline --max-workers=1` from the repository root with repository-local Gradle home. Result: **BUILD SUCCESSFUL; 177 test suites, 798 tests, 0 failures, 0 errors, 0 skipped**. Only the test task executed; Kotlin main/test compilation was up to date.
- `git diff --check` passed for the four Android client/prompt source and test files (only existing LF-to-CRLF notices). No code changed during this verification.
- ADB still lists no connected Honor. This full JVM regression does not validate the microphone, wake phrase, TTS voice/accent, phone-to-PC pairing from Android, browser interaction, or real-device task dispatch. Exact APK approval remains pending for SHA-256 `0BC02E5F95C208AC36035235E01E04ECE1AEE078AC3B0E6C3FD8D6682F7CC508`.
- Git remains `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no remote; pre-existing user changes preserved, no commit/push.
- Next: obtain the exact-build install approval and reconnect the Honor; back up app data, verify package/signer, then install in place and test paired actions and hands-free voice on device.

# Current-state build verification — 2026-11-14

- Re-read the required handover, project status, `AGENTS.md`, next steps, and voice test notes. Local checkout remains `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941`; no configured local remote and many pre-existing user edits remain. No source code was changed or committed in this continuation.
- Android verification from current worktree: `:app:testDebugUnitTest :app:assembleDebug --offline --max-workers=1` completed `BUILD SUCCESSFUL`; Gradle reported both tasks `UP-TO-DATE` (no test cases reran in this invocation). Latest completed full JVM run remains 798 tests / 177 suites, 0 failures/errors/skips. Current APK at `android/app/build/outputs/apk/debug/app-debug.apk` is SHA-256 `0BC02E5F95C208AC36035235E01E04ECE1AEE078AC3B0E6C3FD8D6682F7CC508`; `apksigner` verification passed; package `com.aura.ai.debug`, version 1.0.0/code 1; signer SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`.
- PC app `pnpm.cmd typecheck` passed. Default `pnpm.cmd build` failed in Turbopack while reading an inaccessible pre-existing `tmp7sn2c9j5` directory. `next build --webpack` was blocked by worker-process EPERM in the normal sandbox. With the repository's existing build-sandbox flags (`AURA_NEXT_INLINE_BUILD=1`, `AURA_SKIP_NEXT_TYPECHECK=1`) and approved elevated local build, `next build --webpack` completed successfully. Next's internal typecheck was skipped for that build, but the separate `pnpm.cmd typecheck` passed. Existing PC preview remained healthy afterward: `http://127.0.0.1:3008/` returned HTTP 200 and the Aura title.
- Searched APKs inside this workspace for the approved SHA-256 `F010A4E144451B587AB8D5D93F595A6A95EE64F24ADE761AB594F2B5AE3ED5B8`; no matching file was found. Current artifact hash `0BC02E...` is different and is not approved for installation. `adb devices -l` shows no Honor. No app-data backup, install, or device test occurred.
- Additional PC safety tests this continuation: Windows control policy 4/4, website URL validation 3/3, scoped user-file handling 8/8; 15 passed, 0 failed. Android military wording policy test remains 7/7 from the latest test run; that does not validate audio output.
- Next: reconnect Honor; locate or rebuild the exact owner-approved artifact only if its code/build provenance can be established, back up data and verify installed signing identity before install. Otherwise request exact-hash approval for a new build. Then complete real-device voice/wake/multi-turn/interruption and paired PC action acceptance. Keep voice, TTS, and phone control marked unverified until these tests run.

# Live local Ollama inference check — 2026-11-14

- Windows `ollama list`/API and Aura's `/api/ollama/models` endpoint both reported `qwen3:1.7b` and `qwen3:4b-q4_K_M`; Aura endpoint returned `serverOnline=True`.
- Posted a simple arithmetic prompt through the running Aura PC route `POST http://127.0.0.1:3008/api/ollama/chat` with model `qwen3:1.7b`. It returned HTTP 200 and streamed `1` + `0` (answer 10). Ollama's response reported total duration 7.01 seconds, model load 5.46 s, prompt evaluation 1.32 s and token generation 0.23 s. Request explicitly asked the local route to unload the model afterward; `ollama ps` was empty after the request. This verifies PC-local model routing, not cloud failover or Android inference.
- No source, app data or settings changed. Local branch remains `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no configured remote; pre-existing dirty changes preserved. Honor remains absent from ADB and no APK was installed.
- Next: obtain the exact approved APK file or get approval for a new current APK hash; then back up and verify signer before installing on the reconnected Honor. Test actual wake, transcript, spoken answer, interruptions and same-voice behavior on-device; separately test cloud failover when an authorized cloud credential is available.

# Speech recognition phrase hints — 2026-11-14

- Added the common complete arithmetic-question variants (“what is five plus five?”, “what's five plus five?”, and numeric forms) to `SpeechRecognitionBiasPolicy`, which is supplied to Android SpeechRecognizer through `EXTRA_BIASING_STRINGS`. This is a recognizer ranking hint; it cannot force correct transcription and is not a device-verified fix.
- Source files changed in this task: `android/app/src/main/java/com/aura/ai/voice/SpeechRecognitionBiasPolicy.kt` and `android/app/src/test/java/com/aura/ai/voice/SpeechRecognitionBiasPolicyTest.kt`. Documentation updated in `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, and `NEXT_STEPS.md`.
- Focused test `:app:testDebugUnitTest --tests com.aura.ai.voice.SpeechRecognitionBiasPolicyTest --offline --max-workers=1`: **2 passed, 0 failures/errors**. A Kotlin daemon temp-file access error caused a slow in-process fallback. Full `:app:testDebugUnitTest --offline --max-workers=1`: **798 tests in 177 suites passed, 0 failures/errors**. `git diff --check` passed.
- `:app:assembleDebug --offline --max-workers=1`: BUILD SUCCESSFUL. APK `android/app/build/outputs/apk/debug/app-debug.apk`, package `com.aura.ai.debug`, version `1.0.0` / code `1`, SHA-256 `C92B15DC41071F910D39CB434A3DC5074234C109F905D6CC5EEB942FF8A7ABD2`; apksigner verification passed, signer SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`.
- The exact approved APK (`F010A4E144451B587AB8D5D93F595A6A95EE64F24ADE761AB594F2B5AE3ED5B8`) was not found in the workspace. This new APK has a different hash and is not approved for installation. ADB has no Honor; no backup, install, microphone test, transcript check, or spoken-audio validation occurred.
- Git: local branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no configured remote and extensive pre-existing user changes. No commit or push was made; only the two focused source/test files were edited for this item, preserving all other user work.
- Next: reconnect the Honor; obtain the exact approved APK file or approve this exact new hash. Back up app data and verify package/signer before in-place install; then test wake phrase plus the spoken arithmetic question, exact visible transcript, spoken answer, follow-up turns, interruption and selected voice. Treat the hint as unverified until the device test passes.

# Verified Ollama port and default-address correction — 2026-11-14

- Live PC LAN test from this workspace: `http://192.168.8.18:11434/api/tags` returned HTTP 200 with `qwen3:1.7b` and `qwen3:4b-q4_K_M`. `http://192.168.8.18:11435/api/tags` refused the connection. This matches the user's requested PC Ollama endpoint. The existing client retains alternate-port fallback.
- Updated Android fresh-install and stale-default configuration to use `http://192.168.8.18:11434`, and to migrate the known previous shipped defaults `192.168.8.18:11435` and `192.168.8.16:11435` to the currently verified endpoint. Explicit non-default user-saved server addresses remain unchanged. This source-level default/migration is not evidence of current phone connectivity.
- Earlier in this continuation, added Android speech bias phrases for full common variants of “what is five plus five?” and numeric forms. These are recognition hints only, not a guaranteed STT correction.
- Source/test files changed in this task: `android/app/src/main/java/com/aura/ai/data/remote/ollama/OllamaEndpointPolicy.kt`, `android/app/src/main/java/com/aura/ai/data/settings/SettingsRepository.kt`, `android/app/src/main/java/com/aura/ai/voice/SpeechRecognitionBiasPolicy.kt`, `android/app/src/test/java/com/aura/ai/data/settings/T1000SettingsDefaultsTest.kt`, `android/app/src/test/java/com/aura/ai/voice/SpeechRecognitionBiasPolicyTest.kt`; docs: `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, `NEXT_STEPS.md`.
- Focused settings/recovery tests: 16 passed, 0 failures/errors. Focused speech-bias tests: 2 passed, 0 failures/errors. Full `:app:testDebugUnitTest --offline --max-workers=1`: **798 tests across 177 suites passed, 0 failures/errors**. `:app:assembleDebug --offline --max-workers=1`: BUILD SUCCESSFUL. `git diff --check` passed on changed Android source/test files.
- APK `android/app/build/outputs/apk/debug/app-debug.apk`: SHA-256 `CB1FC0A2C75BF3EC979BF53FD2119815A2B1C253DD966202789673EA859A433D`, package `com.aura.ai.debug`, version `1.0.0` / code `1`; `apksigner` verification passed; signer SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`.
- The owner-approved exact APK (`F010A4E144451B587AB8D5D93F595A6A95EE64F24ADE761AB594F2B5AE3ED5B8`) is not present in the workspace. This build hash is different and has not been approved for installation. `adb devices -l` has no Honor; no backup, install, model-list check on phone, wake, transcript, speech, interruption, or TTS device test occurred.
- Git: local branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no configured remote; extensive earlier user changes preserved. No local commit/push. GitHub integration handover is a docs-only channel; local source has not been copied or merged there; `main` unchanged.
- Next: reconnect Honor and provide the exact approved artifact or approve exact hash `CB1FC0A2C75BF3EC979BF53FD2119815A2B1C253DD966202789673EA859A433D`. Back up app data and verify installed signer/package, install in place, confirm migrated base URL and selected Qwen model, then test an actual spoken request, transcript, response audio, multi-turn and interruption. Keep voice and phone-side connectivity unverified until those checks pass.

## Install authorization and device reconnect attempt — 2026-11-14

- Owner explicitly approved installation of the exact current debug APK `android/app/build/outputs/apk/debug/app-debug.apk`, SHA-256 `CB1FC0A2C75BF3EC979BF53FD2119815A2B1C253DD966202789673EA859A433D`, package `com.aura.ai.debug` v1.0.0/code 1, signer SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`. Approval requires backing up current Aura data and verifying package/signature before an in-place update; no uninstall or data clear is authorized.
- Rechecked `adb devices -l` after the owner's reconnect message. Result: no attached or authorized Android devices. No device backup, install, app launch, or real-device test was attempted. The exact approved APK remains ready at the path above and its hash/package/signer were reverified before the attempt.
- Current repository state: local branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`; no configured source remote and existing user edits preserved. The GitHub integration handover remains a docs-only channel; no source changes, commit, merge, or production deployment occurred in this item.
- Automated evidence remains the prior completed Android run: 798 tests across 177 suites, 0 failures/errors/skips; debug APK assembly and signer verification passed. Those checks do not establish Android install compatibility or voice behavior.
- Blocker and next step: the Honor must appear in ADB. Once present, identify the device and installed Aura package, save and verify a fresh private-data backup, verify the installed signer/package, then update in place with this exact approved APK. Test launch, saved data, Ollama discovery and voice flow only after the install completes. Do not substitute another APK hash.

## Speech recognition stall reduction — 2026-11-14

- Traced long voice stalls to the timeout handler reopening a second recognizer session after Android had already captured the utterance. That second session could not replay the original audio and could wait for another recording while the caller expected the current answer.
- Updated `SpeechToText` to retain the most recent platform or Vosk partial transcript. If Android's speech-phase timer expires after a partial, Aura now finalizes that partial instead of opening a new microphone session. The transcript merger still rejects incomplete fragments before routing. If there is no partial or the recognizer is still only waiting for speech, Aura reports the existing timeout error. Reduced the no-new-partial speech timeout from 45 seconds to 18 seconds; the final-result grace remains 5 seconds.
- Changed source/test files: `android/app/src/main/java/com/aura/ai/voice/SpeechToText.kt`, `android/app/src/main/java/com/aura/ai/voice/SpeechRecognitionTimeoutPolicy.kt`, `android/app/src/test/java/com/aura/ai/voice/SpeechRecognitionTimeoutPolicyTest.kt`.
- Focused JVM tests: `SpeechRecognitionTimeoutPolicyTest` 6/6 and `HandsFreeTranscriptMergerTest` 27/27. Full Android JVM suite: 798 tests across 177 suites, 0 failures/errors/skips. Focused command `:app:testDebugUnitTest --offline --max-workers=1 --tests com.aura.ai.voice.SpeechRecognitionTimeoutPolicyTest --tests com.aura.ai.voice.HandsFreeTranscriptMergerTest` completed successfully in 8m15s after the Kotlin daemon temp-file access error triggered Gradle's in-process fallback. Full suite completed in 46 seconds from cache. `:app:assembleDebug --offline --max-workers=1` succeeded.
- New APK: `android/app/build/outputs/apk/debug/app-debug.apk`, SHA-256 `4DCD1CB1E76F86B7E360D563B8630485C107A09B8FBF4C8B270E1CB478746C39`, package `com.aura.ai.debug`, version 1.0.0/code 1. `apksigner verify --print-certs` passed; signer SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`.
- The owner's installation approval was for the previous exact APK hash `CB1FC0A2C75BF3EC979BF53FD2119815A2B1C253DD966202789673EA859A433D`; it does not authorize this rebuilt hash. Do not install this artifact until the owner approves the new exact hash. `adb devices -l` still lists no Honor, so no fresh private-data backup, install, real speech capture, reply, wake, or interruption test occurred. Unit tests do not prove a phone-side latency fix.
- Local checkout: branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no configured remote; pre-existing user changes preserved. This task has uncommitted source/test/doc changes; no local code commit/push. GitHub integration handover was updated docs-only at commit `f5d01037ce1ad9b586c465b8b605e7e87e3a6705`; no source sync or production change, `main` unchanged.
- Next: reconnect the Honor and approve exact hash `4DCD1CB1E76F86B7E360D563B8630485C107A09B8FBF4C8B270E1CB478746C39` before installing. Back up/verify app data and signer/package, update in place only, then test full utterance transcription, response latency/audio, successive conversation, wake phrase, interruption, and Ollama model discovery. Keep device outcomes marked unverified until observed.

## Voice fallback latency for local Qwen 4B — 2026-11-14

- Found a voice-routing exception: local Qwen 4B was given a 180-second timeout even when an authenticated cloud backup route was configured, bypassing the router's 30-second local fallback limit. This explains a potential two-minute wait before fallback.
- Changed `ProviderChatRouter.timeoutForAttempt`: in voice mode, Qwen 4B gets at most 30 seconds when a fallback route exists; without a backup route it keeps the 180-second cold-start allowance. Text-mode timeout behavior is unchanged. The router already buffers a provider attempt and discards its partial output before trying the next route.
- Changed files: `android/app/src/main/java/com/aura/ai/data/remote/ProviderChatRouter.kt`, `android/app/src/test/java/com/aura/ai/data/remote/ProviderChatRouterTest.kt`; the preceding voice stall fix also changed `SpeechToText.kt`, `SpeechRecognitionTimeoutPolicy.kt`, and `SpeechRecognitionTimeoutPolicyTest.kt`.
- Verification: `ProviderChatRouterTest` 15/15; full Android JVM suite 799 tests across 177 suites, 0 failures/errors/skips. The initial compile of the new focused test failed because a Mockito verify call passed six matchers to a five-argument cloud method; corrected the assertion and reran successfully. `:app:assembleDebug --offline --max-workers=1` succeeded for the code changes.
- Current APK `android/app/build/outputs/apk/debug/app-debug.apk`: SHA-256 `BBCF723A51AE1BFCB50672A9C39DF0B41AD942F7723FBA4B3E0D51C148CF0EF1`, package `com.aura.ai.debug` v1.0.0/code 1. `apksigner verify --print-certs` passed; signer SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`.
- This hash replaces the prior uninstalled candidate `4DCD1CB1E76F86B7E360D563B8630485C107A09B8FBF4C8B270E1CB478746C39`. Neither prior approval for `CB1FC0...` nor the subsequent candidate approval request for `4DCD1C...` authorizes this current hash. ADB still lists no Honor; no private-data backup, install, or phone test occurred. No cloud credential or live cloud request was used; provider fallback is verified with unit-test fakes only.
- Local checkout remains `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no configured remote, user changes preserved. No local code commit/push. GitHub integration handover was updated documentation-only at commit `18ceccb11da955f728e59f8c75d84546cff608c3`; no source sync/merge, production `main` unchanged.
- Next: reconnect the Honor and approve this exact hash before installation. Back up existing app data, verify installed package/signer, update in place without uninstall/data clear, and test local Qwen 4B timeout-to-cloud behavior and device voice latency, transcript, speech, wake, interruption, and model routing. Do not claim the 30-second route has been observed on-device until an actual cloud credential and device test are available.

- GitHub handover communication updated docs-only at `integration/aura-voice-consolidation`, commit `e414e98548bffcffbc6872d2325326bee60e1e46`. This does not contain the local source changes; no branch merge or production deployment occurred.
# Approved Honor installation — 2026-11-14

- Owner approved this exact APK: SHA-256 `BBCF723A51AE1BFCB50672A9C39DF0B41AD942F7723FBA4B3E0D51C148CF0EF1`, package `com.aura.ai.debug`, version 1.0.0/code 1.
- Honor reconnected as `AYAV6R3707021141` over Wireless debugging. Before installation, created and validated a private-data archive at `backups/aura-com.aura.ai.debug-20261114-050014.tar.gz` (365,653 bytes, 128 entries; includes `databases/` and `shared_prefs/`) and saved the pre-update APK at `backups/aura-installed-before-20261114.apk`.
- Verified the installed package ID/version and pulled its original APK. Its signer SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b` matches the approved build. Updated with `adb install -r`; installation returned `Success`. No uninstall or clear-data operation was used.
- Post-install verification: `com.aura.ai.debug` remains installed at v1.0.0/code 1; Room database `t1000_database`, WAL/SHM, and saved preferences are present. Pulled installed APK SHA-256 exactly matches approved `BBCF...0EF1`; signer re-verification passed. Pre- and post-install APK copies are under `backups/` and are not intended for source control.
- Launch was invoked and Android created Aura's `MainActivity`; Chrome was top-resumed shortly afterward, so stable foreground rendering is not confirmed from this check. Awaiting owner-driven microphone test for wake phrase, full transcript and spoken answer. No phone voice acceptance result yet.
- Automated evidence belongs to this APK build: 799 JVM tests across 177 suites passed, 0 failures/errors/skips; `:app:assembleDebug --offline --max-workers=1` succeeded. Tests are not a substitute for device voice acceptance.
- Local repository remains `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, with no configured remote and pre-existing user changes. No source code changed, staged, committed, pushed, or merged during installation.
- Next: capture exact owner-reported transcript and TTS answer; if the test fails, collect only relevant app logs and diagnose before building another APK. Keep the current installed app/data intact.

## Owner-reported device voice result — 2026-11-14

- The owner tested the installed original Aura on the Honor. “Yo, yo, yo, what is five plus five?” was transcribed correctly and Aura spoke “10.” Mark this single wake-to-transcript-to-answer turn passed.
- This does not verify repeated follow-up turns, interrupt/barge-in, sustained listening, latency across repeated runs, or Austrian voice identity. Those remain open.
- GitHub handover was also updated docs-only on `integration/aura-voice-consolidation`, commit `37c392b3a3a2c056398726ab682554a5dbd37edf`; no code sync or merge. `main` remains unchanged.
- Next: owner-driven follow-up turn and interruption tests; diagnose only if those fail.

## Active-session speech recovery after Honor no-match — 2026-11-14

- Owner tested a follow-up utterance after the successful wake/math turn; the active conversation stopped responding. Honor logcat showed `Starting fresh speech capture for the next conversational turn`, `Command speech recognizer detected speech`, `Command speech recognizer detected end of speech`, then platform ASR error code 7 (`ERROR_NO_MATCH`). Code inspection found that when speech had ended, `SpeechToText` emitted the no-match error and closed before using an interim transcript; `WakeWordService` then returned to the Vosk listener instead of retrying full platform command capture.
- Implemented recovery: when platform finalization reports `ERROR_NO_MATCH` but has a partial transcript, keep that hypothesis for existing transcript validation/routing. If capture still fails during an active conversation, reopen full platform capture once without another wake phrase, then return to the retained wake listener if the retry also fails. A successfully routed command resets the retry counter.
- Files changed: `android/app/src/main/java/com/aura/ai/voice/WakeWordService.kt`, `SpeechToText.kt`, `OfflineSpeechFallbackPolicy.kt`, `VoiceCommandCapturePolicy.kt`; tests `android/app/src/test/java/com/aura/ai/voice/OfflineSpeechFallbackPolicyTest.kt` and `VoiceCommandCapturePolicyTest.kt`.
- Focused command `:app:testDebugUnitTest --offline --max-workers=1 --tests com.aura.ai.voice.VoiceCommandCapturePolicyTest --tests com.aura.ai.voice.OfflineSpeechFallbackPolicyTest`: **9 passed, 0 failures/errors/skips** across 2 suites. Android debug assembly passed. Kotlin daemon temp-marker access was denied, and Gradle's in-process compilation fallback succeeded. `git diff --check` passed; only LF/CRLF notices appeared.
- New uninstalled APK: `android/app/build/outputs/apk/debug/app-debug.apk`; SHA-256 `E2ADEC373945565A797E98851C14CDC04748FDC0A0DF047572BA4B214EFDE7FE`, package `com.aura.ai.debug` v1.0.0/code 1. APK signature verification passed; signer SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`.
- The previous approval covered the different `BBCF...0EF1` build. This candidate has not been installed. The Honor still has the previous build and data. Next: get approval for this exact hash, make a fresh backup, verify installed package/signer, update in place, then test a no-wake follow-up and another turn. No device fix is claimed until that passes.
- Local checkout is `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no configured remote, and contains pre-existing user changes. No unrelated files staged; no local commit/push. `main` remains unchanged.
- Full Android regression rerun after the fix: **801 tests across 177 suites passed; 0 failures/errors/skips**. The focused 9-test run and APK build also passed. `adb devices -l` now shows no Honor; the candidate remains uninstalled pending exact-hash approval and device reconnection.
- Read-only phone DataStore inspection showed selected `speech_voice_id=elevenlabs:2IgbPrbutSMSQWwJ9beb`. The connected ElevenLabs workspace lists the user's saved “Aura Austrian Male — Option 3” as `TqK0pPhqb2Kaoa1VWUMI`. These IDs differ; no voice setting was changed and the phone key's access to Option 3 has not been tested. Verify/select the user's intended voice only through Aura's existing voice settings when the phone is available.

## Follow-up still fails on installed build — 2026-11-14

- Owner reports the first wake-and-answer turn on the installed Aura build succeeded, but Aura stopped listening or did not respond to the next question without another wake phrase. This confirms the installed build does not yet meet continuous multi-turn conversation acceptance.
- The no-match recovery candidate is unchanged: preserve an interim transcript after Android `ERROR_NO_MATCH`, retry full platform command capture once during an active conversation, then return to the wake listener. It passed the focused 9-test run and the 801-test / 177-suite Android regression; `:app:assembleDebug --offline --max-workers=1` succeeded.
- Candidate APK `com.aura.ai.debug` v1.0.0 SHA-256 `E2ADEC373945565A797E98851C14CDC04748FDC0A0DF047572BA4B214EFDE7FE` remains uninstalled. The earlier exact-hash approval was for another APK; do not install this candidate until the owner explicitly approves this exact hash. ADB currently lists no connected Honor.
- No new phone test was possible in this update. Do not count the retry fix as device-verified. The prior installed build's first-turn transcript and spoken answer (“10”) passed by owner report; its next-turn continuity failed by owner report.
- Local checkout: `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941`; no configured remote and pre-existing user edits preserved. No local commit/push or source sync. GitHub integration handover is updated documentation-only; `main` remains unchanged.
- Next: after the owner approves the exact candidate hash and reconnects the Honor, make a fresh private-data backup, verify installed package/signature, update in place without uninstall/data clear, then test two or more consecutive turns without repeating the wake phrase and collect bounded ASR logs if a turn fails.

## Candidate verification rerun — 2026-11-14

- Re-ran the two focused voice recovery suites with `--rerun-tasks` (not a test cache hit): 9 tests passed, 0 failures/errors/skips. The forced Gradle run took 6m58s because Windows denied Kotlin daemon temporary marker files and Gradle compiled with its in-process fallback.
- Rechecked the existing candidate artifact: SHA-256 remains `E2ADEC373945565A797E98851C14CDC04748FDC0A0DF047572BA4B214EFDE7FE`; `aapt dump badging` reports `com.aura.ai.debug` v1.0.0/code 1; `apksigner verify --print-certs` succeeds with signer SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`.
- This is an artifact/signature and automated-test verification only. No Honor is attached to ADB, and this exact candidate remains uninstalled pending approval for its SHA-256. The installed version's one successful first turn and failed follow-up are still the only device evidence.

## Quiet retry for failed conversational follow-up — 2026-11-14

- Added `VoiceCommandCapturePolicy.shouldDeferCaptureFailureFeedback`. When a follow-up utterance was actually detected but yielded no usable transcript, Aura now suppresses the spoken “didn't catch that” prompt during its one allowed retry; it reports the failure only if the retry is exhausted. No-speech failures still get immediate feedback. This avoids speaking over the retry and reduces the false “I don't understand” response after the first no-match.
- Changed files for this incremental fix: `android/app/src/main/java/com/aura/ai/voice/WakeWordService.kt`, `VoiceCommandCapturePolicy.kt`, and `android/app/src/test/java/com/aura/ai/voice/VoiceCommandCapturePolicyTest.kt`. It builds on the partial-preservation/retry changes in `SpeechToText.kt` and `OfflineSpeechFallbackPolicy.kt`.
- Verification: focused voice-recovery suites executed with in-process Kotlin compilation: **10 passed, 0 failures/errors/skips**. Full Android JVM suite: **802 tests across 177 suites passed, 0 failures/errors/skips**. `:app:assembleDebug --offline --max-workers=1 --project-prop=kotlin.compiler.execution.strategy=in-process` succeeded. `git diff --check` passed (line-ending notices only).
- APK `android/app/build/outputs/apk/debug/app-debug.apk`: SHA-256 `B1AB27C66BAB518A1C1D0A57D11FA0CADE096246A7CDE0708DBC5272499BF0B2`; package `com.aura.ai.debug` v1.0.0/code 1; `apksigner verify` passed; signer SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b` matches prior Aura builds.
- This APK is uninstalled and needs approval for this exact hash. ADB lists no Honor. The only physical-device result remains: previous installed APK passed one wake/math turn (“10”) and then failed to answer the follow-up. New recovery/quiet retry is not device-verified.
- Local source checkout remains dirty branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no configured remote; unrelated existing edits preserved. No local source commit/push or production change. Handover/status/test/next-step documentation is updated locally; remote integration handover will record this candidate separately.
- Next: obtain approval for exact hash `B1AB27C66BAB518A1C1D0A57D11FA0CADE096246A7CDE0708DBC5272499BF0B2`; reconnect Honor; create and verify a fresh app-data backup, check installed package and signer, install in place only, and test multiple no-wake follow-up turns and one interruption. Do not clear data or uninstall.

## ElevenLabs voice inventory check — 2026-11-14

- Read-only workspace query found two saved Aura voices. “Aura Austrian Male — Option 3” has ID `TqK0pPhqb2Kaoa1VWUMI`; “Aura Austrian Male · Cinematic Deep 2” has ID `JqNKQLBjDVraAK8Y8G9e`. Their workspace descriptions identify masculine English with Austrian German influence.
- Previously read phone DataStore has `speech_voice_id=elevenlabs:2IgbPrbutSMSQWwJ9beb`, which matches neither workspace voice. This is a concrete selection mismatch, not proof of what voice was audibly played. No setting was changed; API-key access from Aura to these workspace voices and actual playback remain untested.
- After the multi-turn recovery build is tested on-device, verify that Aura can load the user's already chosen Option 3 and persist that ID. Do not silently switch voice or infer that selecting it in the workspace changed the phone setting.

## PC/web voice-path automated verification — 2026-11-14

- Reviewed the existing client hook `app/use-hands-free.ts` and policy `app/hands-free-policy.ts`. The web path keeps wake mode active during replies, starts recognition before TTS for barge-in, requires two stable non-echo partials before interruption, accumulates final command segments, and restarts the recognizer on browser `onend` while hands-free is enabled. This is code review, not live microphone acceptance.
- Executed existing suites in-process because Node's `--test` harness was denied child-process creation (`spawn EPERM`): `tools/hands-free-policy.test.mjs` passed 5/5; `app/simple-arithmetic.test.mjs` passed 24/24 (includes transcript, wake, echo, barge-in and voice selection policies); `app/website-open-status.test.mjs` passed 3/3. Total: 32 passed, 0 failures. `pnpm run typecheck` passed.
- No web source changed. No live microphone, TTS audio, browser permissions, or actual multi-turn PC conversation was tested. The Android follow-up recovery APK remains pending exact-hash approval and Honor reconnect.
- Next: when the user has the PC app open with an available microphone, verify hands-free readiness, a wake question, a follow-up without wake, and interruption while speaking; separately install/test Android only after approval for its exact APK hash.

## PC preview load check — 2026-11-14

- `http://127.0.0.1:3008/` returned HTTP 200 with title “Aura AI | Your personal assistant”; opened the existing Aura page in the in-app browser. The rendered screen shows the Assistant, Priority goals, Memory, Web research, App builder, Finance & demo, Music & DJ, saved chats, and a hands-free toggle. One saved conversation is visible with user question “what is 5 plus 5?” and assistant answer “10.”
- Screen explicitly states that calls, GPS, voice, and phone media run on the Android app and that this web companion is not connected to the phone. Device-control parity across Windows/web and Android is incomplete.
- PC live microphone/TTS was not activated or tested; browser permission and hands-free turn-taking remain unverified. No user data or source was changed by the page load.
- The dev-server start attempts from this session did not start a new server (`pnpm dev` argument parsing failed; direct Next invocation got `spawn EPERM`; elevated attempt found port 3008 already occupied). HTTP GET and browser render verify the existing preview is reachable now, but this check does not identify its owning process or guarantee future availability.
- Existing web tests: hands-free policy 5/5, app arithmetic/transcript/wake/echo tests 24/24, website status 3/3; typecheck passed. Run directly because `node --test` worker harness failed with `spawn EPERM`.
- Local handover/status/voice-tests/next-steps updated. No source change; branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no configured remote. GitHub handover will receive a documentation-only update; production `main` unchanged.

## Latest owner-reported multi-turn voice test — 2026-11-14

- Owner confirms the first wake-to-answer turn succeeded, then reports the next follow-up without repeating “Yo, yo, yo” stopped listening or produced no response. Continuous two-way conversation therefore remains **failed on the installed build**; one successful turn is not sufficient acceptance.
- Current code inspection: `WakeWordService` intends to start a fresh platform speech capture after each completed answer while `WakePhraseSession.isConversationActive` remains true. Existing unit tests cover wake-session follow-up routing, but they do not exercise Android microphone handoff, service lifecycle, or recognizer availability between real turns. The observed device failure is not explained by those unit tests alone.
- Device state check: `adb devices -l` returned no attached device. No logcat from this failed follow-up could be collected in this session. The latest built quiet-retry candidate remains `android/app/build/outputs/apk/debug/app-debug.apk`, SHA-256 `B1AB27C66BAB518A1C1D0A57D11FA0CADE096246A7CDE0708DBC5272499BF0B2`; it has not been installed and has no approval for this exact hash. No installation attempted.
- Files changed in this session: documentation only (`AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, `NEXT_STEPS.md`). No Android source, app data, settings, or APK changed. Local branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no configured remote; existing dirty user changes preserved, no local source commit/push. GitHub integration handover updated documentation-only at commit `0ff61f2e8ea2f54650c32b8ca67f9ad1b2640aab`; no code sync or merge.
- Tests this session: none rerun; this update records the owner’s device result and a read-only code/device-state check. Prior automated candidate evidence remains 802/802 JVM tests and successful debug assembly, but does not verify successive-turn listening.
- Next: reconnect the Honor and collect a bounded logcat covering one wake question, completed spoken answer, and one follow-up without a wake phrase. Check whether the service reaches `Starting fresh speech capture for the next conversational turn`, whether the platform recognizer emits `ReadyForSpeech`/`BeginningOfSpeech`, and whether it ends with results, `ERROR_NO_MATCH`, timeout, microphone silencing, or service stop. Only then change the failing transition; install no new APK until this exact candidate is approved and data is backed up.

## Honor wireless ADB reconnection attempt — 2026-11-14

- BEATK is online through the authorized Remote Desktop Commander. Read-only `adb devices -l` on BEATK showed no connected Honor. `adb mdns services` did discover serial `AYAV6R3707021141` advertising `_adb-tls-connect._tcp` at `192.168.8.6:43283`.
- Attempted `adb connect 192.168.8.6:43283`; Windows returned connection refused (10061). Restarted BEATK's ADB server (no connected ADB device was present), rediscovered the same endpoint, and retried; it was still refused. No phone settings or app data were touched. This is consistent with Wireless debugging's advertised endpoint being stale/unavailable; it does not prove the phone itself is offline.
- Current APK candidate is unchanged: `com.aura.ai.debug` v1.0.0, SHA-256 `B1AB27C66BAB518A1C1D0A57D11FA0CADE096246A7CDE0708DBC5272499BF0B2`; not installed and no exact-hash approval. No logcat or follow-up retest obtained.
- No source code changed. This session updated local handover/status/test/next-step records only. Branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no local remote; user changes preserved. No tests run. GitHub integration handover updated documentation-only at commit `8d1591f92cea5fdbd2594e0f0f44b6093c22b52e`; no code sync or merge.
- Next: owner should open Developer options → Wireless debugging on the Honor, switch Wireless debugging off then on while phone and BEATK stay on the same Wi-Fi, and leave the page open. Then re-run `adb mdns services`, connect to the newly advertised `_adb-tls-connect` endpoint, capture logs around a wake answer and follow-up, and diagnose the actual turn handoff. Do not install until the exact APK hash is approved and data is backed up.

## Fresh ADB discovery after continued device check — 2026-11-14

- BEATK remained online. A new `adb mdns services` check found Honor serial `AYAV6R3707021141` at `192.168.8.17:43283` (its DHCP address changed from `.6` to `.17`). ADB listed no connected devices.
- Retried `adb connect 192.168.8.17:43283`; Windows returned connection refused (10061). A Python TCP `connect_ex` probe returned the same 10061. No app logs were accessible; no phone settings were modified.
- This narrows the current blocker to the advertised wireless-debugging TCP endpoint not accepting connections on the present address. The requested voice follow-up remains failed on the installed build. Candidate `B1AB27C66BAB518A1C1D0A57D11FA0CADE096246A7CDE0708DBC5272499BF0B2` remains uninstalled and unapproved for its exact hash.
- No source code changed and no tests were run. Local source branch/HEAD remain `codex/aura-original` / `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no local remote; GitHub integration handover updated documentation-only at commit `bd59fa4f01c362f46b23d6df4041220aad0d870e`; no code sync or merge. Next: turn Wireless debugging off/on on the Honor, keep it on the same Wi-Fi and screen awake, then retry the newly advertised endpoint before collecting the logs.

## Queue recognizer handoff instead of silently dropping it — 2026-11-14

- Code inspection found a silent guard in `WakeWordService.startCommandRecognition`: if an older `commandRecognitionJob` was still active when the next turn requested capture, the method returned without logging or arranging another start. Added a single queued capture for active conversations/pending wake commands; it waits for the old recognizer job to finish, then starts a new capture if the service/session is still valid and no command is being processed. Duplicate queue requests are suppressed. Service destruction cancels the queued job. Requests blocked by an active AI turn and destroyed-service calls now log their reason.
- Changed code/test files: `android/app/src/main/java/com/aura/ai/voice/WakeWordService.kt`, `android/app/src/main/java/com/aura/ai/voice/VoiceCommandCapturePolicy.kt`, and `android/app/src/test/java/com/aura/ai/voice/VoiceCommandCapturePolicyTest.kt`.
- Focused suite `VoiceCommandCapturePolicyTest`: **4 passed, 0 failed/errors/skipped**. Full `:app:testDebugUnitTest --offline --max-workers=1`: **803 passed, 0 failed/errors/skipped**. `:app:assembleDebug --offline --max-workers=1` succeeded. `git diff --check` passed (line-ending warnings only). First Gradle attempt used the locked global wrapper cache and failed with Access denied; rerun with workspace-local `--gradle-user-home .gradle-aura-cache` succeeded. Compilation took 10m02 for the focused run; the incremental full suite/build succeeded in 1m20.
- APK: `android/app/build/outputs/apk/debug/app-debug.apk`, SHA-256 `44636F2B74C4B60784088F1FA973E2331C3E3F4716040ADD53E3BC72E1EE1E4C`, package `com.aura.ai.debug`, version `1.0.0`/code `1`. `apksigner verify --print-certs` passed; signer SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b` matches the prior debug signer.
- This exact APK is **not installed** and has not been approved. Do not replace/install without approval for this hash, a fresh app-data backup, and package/signer checks. BEATK ADB mDNS has seen the Honor at `192.168.8.17:43283`, but `adb connect` is refused (10061); no device logs or real voice retest were possible. The old installed build still has a user-reported failed follow-up; this code change is not device-verified and must not be called a fix yet.
- Local checkout is dirty branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, with no configured remote; all unrelated user changes remain. No local commit/push/source sync. GitHub integration handover updated documentation-only at commit `d130707027b65805cfe12ff26a5e6d6e1f3a7e22`; no source sync or merge; production `main` unchanged.
- Next: refresh the Honor's Wireless debugging and connect to its current ADB endpoint. Capture the failing turn logs if possible; get exact-hash approval for this APK, back up app data, verify installed package/signer, update in place without uninstall/data clear, and test two consecutive follow-up turns plus interruption. Keep real-device success unverified until observed.

## Final Honor connection check for this build — 2026-11-14

After the APK build, BEATK `adb devices -l` was empty and `adb mdns services` reported no services. The earlier advertised endpoint is no longer present, so the Honor is currently not reachable for logs or installation. The exact APK hash above remains uninstalled and unapproved. No further phone action occurred.

## Owner reports follow-up stopped after successful first turn — 2026-11-14

- Owner reports the first wake-to-answer turn succeeded, but Aura then stopped listening or did not respond to a follow-up without another wake phrase. Multi-turn hands-free is still failing on the installed build.
- The queued recognizer-capture repair is present in the local candidate and has already passed focused policy tests (4/4), the full Android JVM suite (803/803), debug APK assembly, and `git diff --check`. These are automated checks only; they do not prove Android's microphone/ASR handoff works on the Honor.
- Rechecked the authorized BEATK computer through Remote Desktop Commander: it is online, but `adb devices -l` is empty and `adb mdns services` reports no devices. No phone logs, backup, install, or live retest were possible in this turn.
- Candidate remains `android/app/build/outputs/apk/debug/app-debug.apk`, `com.aura.ai.debug` v1.0.0/code 1, SHA-256 `44636F2B74C4B60784088F1FA973E2331C3E3F4716040ADD53E3BC72E1EE1E4C`; signer verification passed earlier. This exact hash is not approved or installed. Earlier approvals refer to different APK hashes.
- No code changed and no tests were rerun in this turn. Local branch/HEAD remain `codex/aura-original` / `471ef9d4c34bc62758908b9efe1f5dff2af54941`; no configured remote and pre-existing user work preserved. No local source commit, source sync, install, or merge; production `main` remains untouched. GitHub handover-only commit on `integration/aura-voice-consolidation`: `f9995ef78bdf6421f32a880df4dea8b7b521b1e4`.
- Next: refresh Wireless debugging on the Honor and leave its page open on the same Wi-Fi as BEATK. After the Honor is discoverable, request approval for this exact APK hash, make a fresh app-data backup, verify package/signature, and update in place without uninstall/data clear. Test two consecutive no-wake follow-ups and collect bounded `WakeWordService`/ASR logs if either fails.

## Read-only PC Ollama and renewed ADB check — 2026-11-14

- On BEATK, `ollama --version` returned 0.40.16; `ollama list` showed `qwen3:1.7b` and `qwen3:4b-q4_K_M`; `ollama ps` showed no loaded model. A read-only GET to `http://127.0.0.1:11434/api/tags` returned HTTP 200 and both models. No inference request was made, preserving the user's earlier preference not to load Ollama unnecessarily.
- ADB still lists no Honor as connected. mDNS advertises `AYAV6R3707021141` at `192.168.8.6:43283`, but `adb connect` was refused with Windows error 10061. No phone logs, backup, install, or settings change occurred.
- Candidate `com.aura.ai.debug` SHA-256 `44636F2B74C4B60784088F1FA973E2331C3E3F4716040ADD53E3BC72E1EE1E4C` remains uninstalled and without approval for this exact hash. No source change or tests this turn; earlier candidate evidence remains 803/803 Android JVM tests and successful debug assembly, but device multi-turn acceptance remains failed/unverified.
- Changed local documentation this turn: `AI_HANDOVER.md`, `PROJECT_STATUS.md`, and `NEXT_STEPS.md`; no Android source changed and no tests reran. Local checkout remains dirty `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no remote. No source commit/sync/install/merge; `main` unchanged. GitHub handover docs-only commit: `cac80f992c6f3c25d528c308f0bbfb8bdc7cd742`. Next: reconnect the Honor to ADB, get exact-hash approval and back up app data before install; then test two no-wake follow-ups. For live local inference tests, first confirm the owner wants a model loaded because it consumes PC resources.

## Selected voice failure behavior clarification — 2026-11-14

- Corrected a stale comment in `android/app/src/main/java/com/aura/ai/voice/WakeWordService.kt`: actual `Speaker` behavior reports failure for the selected ElevenLabs voice and does not fall back to Android TTS. The comment had incorrectly promised a different fallback voice; runtime behavior was not changed.
- Focused `SpeechOutputFallbackPolicyTest`: **2 passed, 0 failures/errors/skips**. Gradle completed `:app:testDebugUnitTest --tests com.aura.ai.voice.SpeechOutputFallbackPolicyTest --offline --max-workers=1` successfully in 6m48 using the in-process fallback after Kotlin daemon marker access was denied. `git diff --check` passed (line-ending notices only). No APK rebuild was needed for this comment-only source edit; the approved APK artifact/hash remains unchanged.
- Owner approved exact candidate hash `44636F2B74C4B60784088F1FA973E2331C3E3F4716040ADD53E3BC72E1EE1E4C` and refreshed Wireless debugging. BEATK mDNS advertises the Honor at `192.168.8.6:43283`, but `adb connect` is still refused (10061); no backup/install/device test occurred.
- Changed files this turn: `WakeWordService.kt`, `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, `NEXT_STEPS.md`. Local branch/HEAD remain `codex/aura-original` / `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no remote; source remains uncommitted and user changes preserved. No merge or production change. Next: pair ADB from the Honor's Wireless debugging “Pair device with pairing code” screen (or connect by USB), then back up data, verify installed package/signer and install the approved APK in place; test two no-wake follow-ups and inspect logs.
- GitHub handover docs-only commit for this update: `b8794ec2f9fd0552a34341df33a5b8d024502823`.

## Browser speech locale reset repair and approved APK pairing pending — 2026-11-14

- Found a PC/web voice settings bug in `app/use-hands-free.ts`: every Hands-free start replaced the saved speech-recognition locale with the browser's system locale. This could undo the user's selected locale each time the feature was activated.
- Added `resolveActiveSpeechRecognitionLanguage` in `app/speech-recognition-language.ts`; Hands-free startup now uses the saved locale, resolves “Use Windows language” to the PC locale, and uses the installed offline locale when offline recognition is enabled. Added regression coverage in `app/simple-arithmetic.test.mjs`.
- Verification: `pnpm.cmd typecheck` passed. Direct execution `node app/simple-arithmetic.test.mjs` passed **25/25**. `node --test app/simple-arithmetic.test.mjs` failed before test execution with Windows `spawn EPERM`; direct in-process execution passed. No live browser microphone/ASR test was available, so this verifies locale-selection logic only.
- Changed files: `app/speech-recognition-language.ts`, `app/use-hands-free.ts`, `app/simple-arithmetic.test.mjs`, `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, and `NEXT_STEPS.md`. `git diff --check` passed. Local checkout remains dirty on `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, with no configured remote; pre-existing user edits preserved. No code commit, source sync, or merge; production `main` untouched.
- Android candidate is unchanged: `com.aura.ai.debug` v1.0.0/code 1, SHA-256 `44636F2B74C4B60784088F1FA973E2331C3E3F4716040ADD53E3BC72E1EE1E4C`; package/signature were verified earlier. Owner approved this exact APK and refreshed Wireless debugging. Current BEATK ADB `devices -l` and `mdns services` both return empty; no backup, install, or live phone retest occurred. Owner says they will send temporary Wireless debugging pairing details.
- Next: after pairing or USB connection, verify the installed Aura package and signer, make and validate a fresh app-data backup, install this exact approved APK in place only if signer compatibility is confirmed, then test consecutive no-wake follow-ups and interruptions with bounded voice-service logs. Keep Android device results separate from this PC/web locale fix.

- GitHub handover-only commit for this progress note: 137d97cd2214d553d65d3e5e90a5c708fee69b82 on integration/aura-voice-consolidation; no production merge.

## Approved Aura APK installed with data preserved — 2026-11-14

- Found the Honor through the workspace's local ADB connection (the separate Remote Desktop Commander ADB session still showed no device). Installed packages included the original `com.aura.ai.debug` and `com.aura.oobe.honor`; no app was uninstalled or cleared.
- Verified the approved candidate before install: package `com.aura.ai.debug`, version `1.0.0`/code `1`, SHA-256 `44636F2B74C4B60784088F1FA973E2331C3E3F4716040ADD53E3BC72E1EE1E4C`. `apksigner verify --print-certs` passed; signer SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b` matched the installed APK pulled before update (installed-before SHA-256 `BBCF723A51AE1BFCB50672A9C39DF0B41AD942F7723FBA4B3E0D51C148CF0EF1`).
- Backed up the app's private data before updating to `.gradle-aura-cache/device-backups/com.aura.ai.debug-pre-44636F2B-20261114-070131/private-data.tar` (18,457,088 bytes; SHA-256 `06E79DA0B56310222C23B020A2B2DE93D40D58B1CB3B5A6B3F6761EFF18CC1B8`). `tar -tf` integrity validation passed with 130 entries, including Room database/WAL/SHM, settings/preferences, and three saved Builder HTML files. The prior installed APK is preserved beside it as `installed-before.apk`.
- `adb install -r` returned `Success`; no uninstall or clear-data operation. First-install time remained `2026-10-30 01:25:43`. Pulled installed APK SHA-256 exactly matches the approved candidate; signer verification passed. Database, shared preferences, and saved Builder files remain visible in the app sandbox.
- Launched `com.aura.ai.debug/com.aura.ai.MainActivity`. The process remains alive and the sampled logcat showed no fatal exception. At the later check another app was foreground, so no live wake, speech-recognition, TTS, follow-up, or interruption result is claimed yet. An exact two-turn voice check was requested from the owner.
- PC/web-only saved-recognition-locale repair remains separately verified: `pnpm.cmd typecheck` passed and `node app/simple-arithmetic.test.mjs` passed 25/25; `node --test` worker spawn failed with Windows `EPERM`, while direct execution passed. No Android APK rebuild was needed for that web-only code change.
- Changed local files this continuation: `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, and `NEXT_STEPS.md`; prior web fix files remain changed: `app/speech-recognition-language.ts`, `app/use-hands-free.ts`, `app/simple-arithmetic.test.mjs`. No source sync/merge or code commit. Local checkout remains dirty branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no configured remote. Production `main` unchanged.
- Next: capture owner-reported exact transcripts/spoken answers for two consecutive turns without a repeated wake phrase. If the second turn fails, capture bounded `WakeWordService`/ASR logs now that ADB is connected, diagnose the transition, then make and test a new candidate only with exact-hash approval before updating the phone.

## Post-install Honor wake-service observation — 2026-11-14

- With the approved APK installed, ADB confirms the original Aura MainActivity window exists and `WakeWordService` is running as a foreground service (`RESUME` action). The Android process remains alive.
- Recent bounded logcat samples show multiple finalized offline wake-recognizer speech results (each contained 1–5 alternatives), but every logged event reports `wakePhraseDetected=false`. No “Wake phrase detected in live speech” or wake-to-command handoff event appeared in the sampled window. Aura's current logs intentionally omit transcript text, so the actual recognized words cannot be recovered from this evidence.
- This is evidence that the voice service is active and receives speech finals, while wake matching did not occur in the sampled events. It does not prove the owner’s exact test utterance was among those events or explain which words were recognized. Live command/answer and follow-up acceptance remain pending the owner’s report.
- No source changed. Next: capture owner’s exact on-screen transcript/spoken result. If no transcript is visible, add a user-visible, local-only diagnostic capture of wake/command recognition with explicit clearing/retention boundaries, then build and get exact-hash install approval before retesting. Do not log transcripts to cloud or claim the wake phrase works based on these counts.

- GitHub handover-only commits this continuation: bc97926b2d2491eeea3d134ef6dbb433a2c0bfee (approved install/data integrity) and cc4b2560bc8cd859ae178a5e2d88953115d1948c (Honor wake-service evidence), both on integration/aura-voice-consolidation; no production merge.

## Failed-wake transcript preview visibility — 2026-11-14

- Increased the visible-only, transient failed-wake transcript preview from 5 seconds to 30 seconds. This is a diagnostic visibility change; it does not change wake detection or speech-recognition accuracy. The preview remains bounded to 160 characters, shown only while Aura is foreground, and is not uploaded.
- Changed files for this task: `android/app/src/main/java/com/aura/ai/voice/wake/WakeTranscriptPreviewPolicy.kt`, `android/app/src/main/java/com/aura/ai/voice/WakeWordService.kt`, `android/app/src/test/java/com/aura/ai/voice/wake/WakeTranscriptPreviewPolicyTest.kt`, and the four project status/handover files.
- Verification: `:app:testDebugUnitTest --tests com.aura.ai.voice.wake.WakeTranscriptPreviewPolicyTest` passed (4 tests, 0 failures); `:app:assembleDebug` passed. Combined Gradle run completed successfully in 7m50s. Kotlin daemon could not create its temp marker under `%LOCALAPPDATA%`; Gradle fallback compilation succeeded. `git diff --check` passed (only Git LF/CRLF informational warnings).
- Candidate APK: `android/app/build/outputs/apk/debug/app-debug.apk`, package `com.aura.ai.debug`, version `1.0.0` / code `1`, size 105,700,759 bytes, SHA-256 `A6A2EADFE1746E909EBB1E13C3AF43B90A0C058DA6C58C0A520647F009A1D733`. `apksigner verify --print-certs` passed; signer SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`.
- This candidate has **not** been installed. The Honor remains on the previously approved build `44636F2B74C4B60784088F1FA973E2331C3E3F4716040ADD53E3BC72E1EE1E4C`; wait for approval specific to the new candidate before backup/install.
- Current repo remains local branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`; no configured remote. No local commit or main merge. GitHub handover branch `integration/aura-voice-consolidation` is updated separately.
- Device status: prior approved install/data/signature checks passed. Wake service ran, but recent logs showed finalized recognizer output without a wake match; logcat does not record recognized words. Owner's two-turn test result is still pending. No claim that wake detection, transcript accuracy, or continuous follow-up is fixed.
- Next steps: (1) record owner’s exact two-turn transcript and responses; (2) request approval for candidate SHA above; (3) back up data, verify package/signature, install in place, and repeat the one-wake-plus-follow-up test; (4) if still failing, capture a foreground transcript and bounded voice-state logs to identify the failed transition.

## Follow-up ADB observation — 2026-11-14

- ADB still sees the Honor. A read-only pull of the installed `com.aura.ai.debug` base APK matches SHA-256 `44636F2B74C4B60784088F1FA973E2331C3E3F4716040ADD53E3BC72E1EE1E4C`; the new diagnostic candidate is not installed.
- At the latest check the resumed activity was the Honor launcher, not Aura. The bounded logcat sample showed two finalized `WakeWordService` speech results (`alternatives=1`, `wakePhraseDetected=false`) at 07:26:32 and 07:26:39. No wake-to-command handoff appeared. Logs intentionally omit recognized text, so these events cannot establish the exact transcript or whether they correspond to the owner’s requested utterance.
- This is additional evidence that the background listener is receiving speech but did not match the wake phrase in those two events. It does not verify the owner's first/second answer, exact transcript, or cause. Since Aura was not foreground, its local visible “Heard:” preview would not show.
- GitHub integration source layout was checked read-only: Android code is under `app/src/main/...`, while the writable local checkout code used for the candidate is under `android/app/src/main/...`. The candidate must not be installed until the correct integration source is reconciled and rebuilt.
- Next: ask owner for exact two-turn result. For visible transcript diagnostics, bring the original Aura app to the foreground and repeat the test; then trace the corresponding bounded events. Do not install the unaligned candidate.
- GitHub handover-only commit `485a5f9847f1f64e4f77fada9129677ee1a08a53` recorded this ADB observation and the source-layout mismatch on `integration/aura-voice-consolidation`.

## Integration-branch wake matcher change and verification — 2026-11-14

- Changed source-of-truth GitHub branch `integration/aura-voice-consolidation`: `app/src/main/java/com/aura/ai/voice/wake/WakePhraseMatcher.kt` now accepts three consecutive wake-like speech tokens (yo/yoh/yoo/you/yah/ya/yeh/yeah) or merged `yoyoyo` only at the beginning. Added `app/src/test/java/com/aura/ai/voice/wake/WakePhraseMatcherTest.kt` with five JUnit tests. GitHub code commits: `4f159677f3b0fa2b33746b1c694624d7b2b9ad8c` and `18d8b1db7c9c64cceaa54bb07b410282323eed64`.
- GitHub Actions Android workflow #254 failed twice before a runner started: attempt 1 and retry attempt 2 each ended in about 3 seconds; latest jobs response had no logs or steps. Android tests/build for these exact integration-branch changes did not run. This is an infrastructure blocker; no test pass is claimed.
- A separate Java `Pattern` smoke check using the same regex logic passed 6 cases (exact phrase, ASR variants, merged phrase, incomplete phrase, and phrase after unrelated leading words). This does not replace the Android tests.
- Read-only Honor observation: installed base APK still hashes to `44636F2B74C4B60784088F1FA973E2331C3E3F4716040ADD53E3BC72E1EE1E4C`. Two background recognizer finals were logged at 07:26:32/39 with `wakePhraseDetected=false`; transcript text was not logged and Aura was not foreground. Owner's exact two-turn result remains unknown. No new APK installed.
- The earlier local diagnostic APK (`A6A2...`) was built from separate dirty `codex/aura-original` source under `android/app`; it is not reconciled with GitHub's `app/src` source layout and must not be installed.
- GitHub handover/status/test/next-step files were updated together in docs-only commit `c64e1f17be8b0ce1340a005ddb86143c854cf13a`; verification retry and regex smoke result were recorded in docs-only commit `322bdff333e849712d1aa1c6eeb1eee1f6772209`, both on `integration/aura-voice-consolidation`. No merge to `main`.
- Local checkout remains dirty `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, with no configured remote; no local source commit. `git diff --check` passed, with line-ending notices only.
- Next: restore an actionable GitHub Actions runner or obtain a verified build environment for the integration branch; run Android JUnit + APK build; then obtain exact-hash install approval and test on the Honor. Ask owner for the exact two-turn transcript/response. Do not claim wake or continuous conversation works from these checks.

## Honor transcript and Ollama runtime evidence — 2026-11-14

- Read-only Honor Room query captured a voice turn at 07:06:14 local with USER transcript `with which life`; the assistant row at 07:06:46 contains Ollama HTTP 402 and the usage-credit message. This confirms the saved transcript was wrong and the attempt did not answer. No unrelated chat records or secret values were included.
- Read-only DataStore inspection showed the phone's saved AI provider is `OLLAMA`, automatic fallback is enabled, base URL `http://192.168.8.18:11434`, model `qwen3:4b-q4_K_M`; API key values were not read.
- On BEATK, Ollama 0.40.16 is installed. `ollama list` shows `qwen3:1.7b` and `qwen3:4b-q4_K_M`; `ollama ps` was empty before the generation check. A direct no-proxy GET to the saved PC LAN endpoint returned HTTP 200 and both models. One direct local `/api/chat` request to `qwen3:4b-q4_K_M` answered `4.` in 19.5 seconds, including 17.3 seconds to load; request used `keep_alive:0` and a subsequent `ollama ps` was empty. PC/LAN-local inference passed; Aura's Android request path did not.
- HTTP 402 confirms a credit-gated Ollama endpoint was reached. Cloud fallback after a failed or timed-out local attempt is plausible given the saved fallback setting and timing, but not proven because device logs lack provider-route transitions. The separate dirty local checkout's 30-second voice fallback limit is not evidence about the GitHub integration-branch build.
- The Honor remains on installed SHA-256 `44636F2B74C4B60784088F1FA973E2331C3E3F4716040ADD53E3BC72E1EE1E4C`. No new APK installed. Latest ADB check found the launcher foreground and two standby ASR finals with `wakePhraseDetected=false`; transcript text was not logged. Integration-branch matcher build/device check remains blocked by GitHub Actions completing before a runner/steps start.
- GitHub handover/status/test/next-step docs were updated together in commit `4ad130445a0ce725c23f25acfb212392bd848887` on `integration/aura-voice-consolidation`. No merge to `main`. Local checkout remains dirty `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941`, with no remote configured and no local source commit.
- Next: restore integration-branch Android test/build execution, inspect the branch's provider route and verify cloud/local fallback on the Honor, then request exact-hash approval for a verified build. Do not install the unaligned local candidate.

## Two-turn voice lifecycle source review — 2026-11-14

- Read the integration branch's `ChatViewModel.kt`, `WakeWordService.kt`, `AgentOrchestrator.kt`, `Speaker.kt`, and provider router. No source code changed. Source-of-truth branch: `integration/aura-voice-consolidation`; latest recorded code commits: `4f159677f3b0fa2b33746b1c694624d7b2b9ad8c` and `18d8b1db7c9c64cceaa54bb07b410282323eed64`; latest prior GitHub handover commit: `4ad130445a0ce725c23f25acfb212392bd848887`.
- The branch routes wake activation into a hands-free session; recognized final transcripts go to the orchestrator; TTS start opens an echo-monitoring recognition turn. A possible stall exists if that recognizer never calls final/error: `monitoringSpeechOutput` remains true and the TTS completion callback skips its fallback re-arm. This is a source-level hypothesis, not a confirmed diagnosis.
- Owner is running the two-turn phone test. Exact first-turn transcript/answer and the no-repeat-wake follow-up result remain pending. No APK was installed and no device action was taken during this review.
- Verification this task: code inspection only; no tests/build run. Integration Android CI run `43561921766` remains failed before any runner or steps, so the exact-branch Kotlin tests and APK build remain unverified.
- Next: record the user's exact two-turn transcript and spoken responses. If follow-up listening stalls, add bounded privacy-safe state transition diagnostics, then build/test the exact integration branch before requesting approval for an exact-hash install. Keep unverified APKs off-device.
- GitHub handover updated on `integration/aura-voice-consolidation` in docs-only commit `4f72272954f816ec03fd84ef92f34ae57f0997d6`. Local source branch remains `codex/aura-original`, dirty, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`; no local commit/remote.

## Honor background wake observation during owner test — 2026-11-14

- Read-only ADB at 07:54 local found the Honor home launcher resumed and the installed `com.aura.ai.debug/com.aura.ai.voice.WakeWordService` active with its RESUME intent. The previously approved APK remained installed; this check installed nothing.
- WakeWordService logged two finalized standby speech results at 07:54:33.196 and 07:54:43.560, each `alternatives=1, wakePhraseDetected=false`. Recognized words are intentionally not present in logs; these events cannot establish the exact spoken phrase. A further ~45-second live logcat observation found no new wake-service events.
- This shows those two background results did not match the wake phrase. It does not test the in-app two-turn conversation because Aura was not foreground. Exact user transcript and answer remain pending. A read-only Room snapshot could not be completed because the Windows tool environment denied creation of a temporary database copy; no phone data/settings were changed.
- Verification: ADB device connected, launcher/service state read, two background wake results captured. No automated tests, build, or install in this check. The echo-monitor recovery issue remains a source-level hypothesis. Android CI still has no runner steps.
- Next: obtain the exact two-turn result; repeat with Aura foreground and record the visible transcript; then diagnose and fix the observed state transition in the integration branch. Restore a working Android test/build run before seeking exact-hash installation approval.
- GitHub handover/status/test/next-step files updated on `integration/aura-voice-consolidation`; latest docs commits: `39673573bbd357427e50ddf71b94aa6119254184`, `d255235c21167f8f592a0f7f38b31ef4e26b57ae`, `bde0dfd4d4a93aa61146dade2d9779a7754c95fa`, and `457aa065378e62df7a4fa47e734ff08ebdd5427e`.

## Android CI retry — 2026-11-14

- Retried GitHub Actions run `43561921766` for the integration branch. The rerun queued job `132353984081`, then completed as failure. The job returned no steps, and log download returned GitHub `BlobNotFound`; no Gradle tests or APK build executed. This is an infrastructure/runner failure, not a code-test result.
- The registered default Codex environment reports `canRun=true` but has no checked-out working directory (`cwd=null`). No remote coding task was started. The local checkout remains dirty on `codex/aura-original` with no configured remote and is not a verified build of the source-of-truth branch.
- Next: restore actionable Android Actions runner/build access or obtain an accessible verified checkout, then build and test the exact integration branch. Do not install an unverified APK.
- GitHub handover and status entries recorded in docs commits `bd5ecb6a24c3b88d4815e6ab4b5edd3d1cc97ebd` and `ad0698d478edadaee520b0921ab64f9a59514f2d`.

## Installed Aura source identity check — 2026-11-14

- Current Honor package is `com.aura.ai.debug`, version `1.0.0` / code `1`, launcher activity `com.aura.ai.MainActivity`; last update reported by Android Package Manager: 2026-11-14 07:03:36. The device has no installed `com.aura.ai` package in the package listing captured this turn.
- Local project at `C:\Users\shawn\Desktop\T1000-main\android\app` declares namespace/application ID `com.aura.ai` and debug suffix `.debug`; its app label is `Aura AI`, wake phrase resource is `yo, yo, yo`, and the local wake service includes Vosk code.
- GitHub branch `integration/aura-voice-consolidation` is not package/UI-identical: its `app/build.gradle.kts` declares application ID `com.aura.ai` with no debug suffix, and `strings.xml` labels the app `T1000`. Its `WakeWordService` uses Android `SpeechRecognizer` restart looping rather than the local Vosk wake implementation. It is not confirmed as a compatible source for the installed original Aura.
- Local Git state is dirty `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no configured remote. Per current AGENTS.md, source remains untouched until the correct original-source remote/mapping is established; no branch switch, code edit, install, or data change was made.
- Verification: read-only Package Manager, local Gradle/manifest/resources, and GitHub branch source inspection. No automated test/build run. This identity mismatch is the primary blocker to safely building an update for installed original Aura.
- Next: establish the verified repository/remote for installed original Aura (`com.aura.ai.debug`). Do not use the GitHub T1000-labelled `com.aura.ai` branch as a replacement. Then align package/signing/source, run tests/build, and seek exact-hash install approval.

## Original Aura provenance search — 2026-11-14

- Confirmed the root local Git repository has a short local-only history: initial commit `520d8d8` is authored `Codex Local Project` with subject `Baseline original Aura workspace`; current local branch/HEAD are `codex/aura-original` / `471ef9d4c34bc62758908b9efe1f5dff2af54941`; no remote is configured. This Git metadata does not prove an upstream repository.
- Existing backup `backups/original-aura-before-edits-20261112-040223.zip` contains 1,158 project entries including `android/app`, `AGENTS.md`, `AI_HANDOVER.md`, and `PROJECT_STATUS.md`, but no `.git/config`; it is a source snapshot, not a connected clone.
- Existing `aura-ai-integration` is a separate dirty checkout of `integration/aura-voice-consolidation` with `origin=https://github.com/ferreiraeshawn8209-app/aura-ai.git`; its own AGENTS/handover and source label it T1000 and distinguish it from original Aura. It contains uncommitted app and device-backup changes; we did not modify it.
- Read-only search found `spokdot777-dot/aura-ai`, an older AURA AI prototype with `com.aura.ai` and AURA AI strings. Its README describes hotword as a future phase; no evidence connects its history to the current Vosk-based local source or the installed `com.aura.ai.debug` build. It is not established as the original source remote.
- Per current root AGENTS.md, no app source changes, branch switch, copy, build, or install were performed while the correct original remote remains ambiguous. Local project docs are the only files changed in this investigation. No automated tests were run; previous local tests/build are recorded above, but no new test is claimed.
- Next: obtain/restore the correct existing original Aura Git remote and branch. Once verified, connect the current source to that history without overwriting local changes; then continue the voice repair and run tests/build. Keep T1000 separate and do not install its APK as an Aura update.

## Remote branch fingerprint search — 2026-11-14

- Read-only branch inspection of `ferreiraeshawn8209-app/aura-ai`: `copilot/aura-audit-foundation` and `feature/aura-api-manager-voice-20261012` both label the app T1000 with wake phrase “Hey T1000”; `v0/aura-core-android-integration` labels it AURA AI but uses base package `com.aura.ai`, an earlier OpenAI-focused prototype, and has no `WakeWordService`/Vosk implementation at the expected paths. It is not a verified match for installed `com.aura.ai.debug`.
- `spokdot777-dot/aura-ai` default branch `add/codemagic-ci` also uses `com.aura.ai` and AURA AI label; README describes hotword as a future phase. GitHub code searches for `WakePhraseSession` / `WakeWordService Vosk` across accessible `aura-ai`, `aura-core`, and `Aura-Voice-Subsystem` repositories returned no results (search is limited to indexed/default-branch code and is not proof that no other private branch exists).
- No repository found so far matches the local source's Vosk wake fingerprint and installed debug package; correct original remote remains unverified. No source edits, builds, tests, branch switches, or APK installs in this investigation.
- Next: owner provides/restores the original repository URL/branch or authorizes an alternate safe source-control setup; then compare exact source history to the local backup before editing. Preserve all current dirty files and both installed app data stores.

## Android unit suite and Honor wake-listener observation — 2026-11-14

- Rechecked the active checkout and connected Honor before testing. Local branch/HEAD remain `codex/aura-original` / `471ef9d4c34bc62758908b9efe1f5dff2af54941`, with no configured remote and pre-existing modified/untracked user work. Honor remains installed as `com.aura.ai.debug`, version `1.0.0`/code `1`, last updated `2026-11-14 07:03:36`.
- Ran the repository-root wrapper with an isolated in-repository Gradle cache: `GRADLE_USER_HOME=.gradle-aura-cache .\gradlew.bat :app:testDebugUnitTest --no-daemon --offline --max-workers=1`. Result: `BUILD SUCCESSFUL`; JUnit XML reports **804 tests, 0 failures, 0 errors, 0 skipped** across 177 reports. The first invocation from `android/` failed because that folder has no wrapper; the root invocation initially hit access denial in the shared user Gradle cache, then succeeded with the isolated cache. No source files were edited.
- Read-only ADB observation found the Honor foreground on the launcher/notification shade, not Aura. From 08:10:59 through 08:17:06, the background `WakeWordService` logged 86 finalized speech results, all `wakePhraseDetected=false`. Transcribed words are not logged, so this cannot establish whether the owner's requested test phrase was spoken or what the recognizer heard. The requested in-app two-turn test is therefore still unverified; no app was launched, reset, installed, or otherwise changed.
- The repeated non-matching wake results are evidence that the standby recognizer is receiving many speech finals without detecting the wake phrase in this observation window. They do not by themselves identify the acoustic/transcript cause. Need a foreground test with the exact displayed transcript and a bounded state log before a code diagnosis.
- No APK build/install, database/data access, settings change, or production merge. Git remains on the local-only `codex/aura-original` checkout with no verified upstream; source changes remain blocked by the repository provenance rule. No commit was created.
- Next: owner opens the original Aura app and completes the two-turn test; capture the displayed transcript and spoken answer for each turn. Then establish the original-source remote/branch or other approved source mapping before editing the wake/session path. Preserve the existing installed app data and do not treat this unit suite as device acceptance.
## Honor launch attempt during requested voice test — 2026-11-14

- ADB launched the already-installed original package `com.aura.ai.debug` with one activity-launch event; `MainActivity` became resumed, but Android still reported `NotificationShade` as the current focused window and the Honor launcher as focused app. The lock/notification shade remains on top; no lock was bypassed. No app data or installation was changed.
- The owner needs to unlock the Honor and bring Aura visibly to the foreground before speaking the requested two turns. The voice test remains pending.
## Windows/web regression check — 2026-11-14

- `pnpm.cmd typecheck` passed.
- Ran all 13 existing `*.test.mjs` files directly with Node: **70 tests passed, 0 failed**. Coverage includes scoped file operations, memory persistence policy, conversation search, wake/interrupt policy, URL validation, and Windows control policy. These are automated checks only; no live browser microphone or fresh desktop-control action was tested.
- Android suite remains **804 passed, 0 failed/errors/skipped**. Honor is connected but the app remains behind the notification shade; no real-device voice response is verified. No app source, APK, phone data, or permissions changed.
- Next: complete the visible two-turn Honor test after unlock; resolve original-source provenance before source edits.
## Live Windows companion smoke test — 2026-11-14

- Local PC web app returned HTTP 200 at `http://127.0.0.1:3008/` with title `Aura AI | Your personal assistant`.
- Sent the read-only `list_windows` action to the existing local Windows agent. It returned 12 visible windows. No app was launched, focused, typed into, or changed during this test.
- This verifies the agent can enumerate windows in the live PC session, not general desktop control or natural-language task execution. Existing prior Calculator launch verification is documented separately. Phone conversation remains unverified pending unlock and foregrounding Aura.
## Verified Windows app launch — 2026-11-14

- Through the live Aura local agent at `127.0.0.1:3008`, sent the supported `open_app` action for Calculator. The endpoint returned `opened: Calculator`; a follow-up `list_windows` call found one Calculator window. This is a verified low-risk app launch, not proof of arbitrary desktop control. Calculator was left open. No other windows or data were changed.
## Honor-to-PC Ollama discovery connectivity — 2026-11-14

- Read-only network verification found the PC Wi-Fi IPv4 is `192.168.8.18`; the Honor Wi-Fi IPv4 is `192.168.8.6`.
- On the PC, Ollama 0.40.16 is running, `ollama list` shows `qwen3:1.7b` and `qwen3:4b-q4_K_M`, and `ollama ps` is empty (no model loaded). PC loopback `GET /api/tags` returned HTTP 200.
- From the Honor via ADB, the TCP port 11434 was open and `curl http://192.168.8.18:11434/api/tags` returned both models. This proves phone-to-PC model discovery/network reachability, not an AI chat inference or the Aura app's saved endpoint/routing. No model was loaded; no firewall or network settings changed.
- The Honor remains on its lock-screen/Pictorial activity, so the requested spoken two-turn test is not available yet.
## Honor-to-PC local Qwen inference smoke test — 2026-11-14

- From the Honor shell, sent a non-streaming Ollama `/api/chat` request to `192.168.8.18:11434` using `qwen3:1.7b`, `think:false`, `keep_alive:0`, and a 12-token cap. The model returned `5 + 5 = 10`; reported total duration was about 16.3 seconds. This verifies phone-originated local inference over Wi-Fi, not Aura's Android chat/router path or voice pipeline.
- The first curl invocation emitted a command-line parsing warning (`Could not resolve host: application`) but still returned the valid model JSON; treat the result as successful with a command warning. Immediate `ollama ps` afterward showed no loaded model. No model remained resident and no firewall/network setting changed.
- Honor is still locked/on NotificationShade, so in-app wake, transcript, TTS, multi-turn, and barge-in remain untested. No APK/source/app-data changes.
## Additional GitHub source search — 2026-11-14

- Re-listed repositories for the connected GitHub accounts. The account that owns `ferreiraeshawn8209-app/aura-ai` also has `aura-core`, `Aura-Voice-Subsystem`, and `tony-my-ai-friend`; another connected account has `spokdot777-dot/T1000` and `spokdot777-dot/aura-ai`.
- Read the default-branch README for `spokdot777-dot/T1000` (`main`): it describes the project as T1000 and names “Hey T1000” as its wake phrase. This does not match the installed original Aura’s current “Yo, yo, yo” behavior and is not sufficient proof of source lineage.
- GitHub default-branch code searches for `vosk-model-small-en-us-0.15`, `com.aura.ai.debug`, and `WakePhraseSession` across `ferreiraeshawn8209-app/aura-ai`, `aura-core`, `Aura-Voice-Subsystem`, and `tony-my-ai-friend` returned no indexed results. This search is limited to indexed default branches and is not proof that a private/unindexed branch does not exist.
- No repository was selected or changed. Original Aura remote/source mapping remains unresolved; keep the local source unchanged until authoritative provenance or the user’s explicit override to the current AGENTS.md rule is available.
## Provider-routing source review — 2026-11-14

- Inspected the current local Android source without changing it. `T1000Settings.DEFAULT_AI_PROVIDER` is `AUTOMATIC`; `ProviderFallbackPolicy.ordered` tries configured `OPENAI_COMPATIBLE`, then configured `OLLAMA_CLOUD`, then local `OLLAMA` in automatic mode. The router excludes cloud routes without saved API keys and applies the provider cooldown policy.
- This source review is consistent with online-first/local fallback. The 804-test local suite passed, but no live Aura request was observed traversing cloud failure to local Ollama or recovering after a provider returns. Direct Honor-to-PC Ollama inference succeeded separately; it is not proof of the app router.
- No code, settings, keys, APK, or app data changed. Original-source Git remote remains unresolved.
## Honor unlocked: foreground voice diagnostics — 2026-11-14 09:10 SAST

- Owner confirmed unlock. Launched installed original `com.aura.ai.debug/com.aura.ai.MainActivity`; UI dump verified Aura AI, robot-skull description, Hands-free ON, Tap to speak, and Ready quietly.
- RECORD_AUDIO and notification permissions are granted. Android audio recording snapshot showed Aura recording at 16 kHz, silenced:false, with Acoustic Echo Canceler attached. No permission changes.
- Live log window 09:09:07–09:10:07 recorded six Vosk speech finals with wakePhraseDetected=false and no accepted-command event. Foreground preview briefly displayed Heard: yeah. This does not identify the owner's complete intended utterance; exact test outcome is pending.
- The chat displays an Ollama HTTP 402 error; no successful new voice answer was verified. Requested wake/math turn plus no-wake follow-up from owner. No app source/APK/settings/data changed. Only diagnostic UI XML written under Android /data/local/tmp.
- Local branch remains codex/aura-original at 471ef9d4c34bc62758908b9efe1f5dff2af54941, dirty/no remote. No automated tests rerun or commit. Next: correlate owner's exact utterance with visible transcript, then distinguish wake recognition from app provider routing failure.


## Latest continuation: device disconnected and source gate unchanged

- Re-read AGENTS.md, AI_HANDOVER.md, and PROJECT_STATUS.md. ADB devices -l now returns no devices. The earlier unlocked foreground observation cannot be treated as current connection or real-device acceptance.
- Local Git remains codex/aura-original at 471ef9d4c34bc62758908b9efe1f5dff2af54941, dirty and without a remote. Current AGENTS.md explicitly says to leave source intact when history/remote is missing or ambiguous. No source edits, branch changes, build, install, or app data changes were made.
- Read bundled Vosk model README/config: US English small mobile model, endpoint trailing silence thresholds 0.5/0.75/1.0 seconds. These settings may split paused speech but are not proof of the actual user error. No acoustic experiment ran: Python Vosk is not installed and no existing WAV/PCM/FLAC test recording was found in the bounded project search. No dependencies/models were installed.
- Existing verified results remain 804 Android JVM tests and 70 web tests passing from their recorded runs; no tests were rerun here. New observation is device unavailability and model configuration only.
- Changed files this continuation: AI_HANDOVER.md, PROJECT_STATUS.md, VOICE_TESTS.md, NEXT_STEPS.md (documentation only). No local commit: remote/source mapping remains unverified.
- Next required input: restore Honor ADB connection for device testing, and resolve source gate with authoritative original remote/branch or explicit authorization to edit the current local original source despite the current AGENTS.md provenance rule. Then capture the complete real utterance/transcript and verify segmentation/recognition before changing the voice path.


## Blocked audit: unchanged source and device prerequisites

- Revalidated the same prerequisites across three consecutive resumed goal turns. Latest ADB device list and mDNS discovery are both empty; local codex/aura-original still has no Git remote. No new owner source mapping or override of the current AGENTS.md preservation rule has arrived.
- Available independent checks are already recorded; repeating them would not verify the failing live voice behavior. No process is being monitored and no build/test remains running.
- Goal marked blocked pending authoritative original-source mapping or explicit local-edit override, plus device reconnection for acceptance testing. No completion claimed. Source/data/APK unchanged; no tests rerun. Changed file this audit: AI_HANDOVER.md only. Branch/HEAD: codex/aura-original / 471ef9d4c34bc62758908b9efe1f5dff2af54941; no local commit.
- Resume at the existing original source after resolving the gate; obtain actual fresh transcript, repair the observed recognition/route failure, test/build, and request approval for the exact new APK before updating the phone.


## 2026-11-15 — Local original source authorized; wake regression repair in progress

- Owner explicitly overrides the provenance restriction and authorizes the current local original Aura source. Recorded this exception in AGENTS.md; no repository/branch substitution. Original source: C:/Users/shawn/Desktop/T1000-main/android/app; applicationId com.aura.ai with debug suffix .debug, label Aura AI, wake yo, yo, yo. Existing skull UI, chat/history, Builder, settings, tools, and integrations preserved.
- Before edits, verified backup backups/original-aura-source-verified-20261115-104828.zip: 635 entries, ZIP CRC check passed, SHA-256 16D582E51BCFDC6FF0DB559F54DB1725E860704B8C554F575E566059C7D4424E. Includes Android/web source, Gradle/configuration, assets, root files/APK snapshots, tools source; generated caches/builds and Python virtual environments excluded. Earlier broader backup original-aura-source-20261115-104558.zip also completed CRC verification (22100 entries, includes RVC environment); SHA-256 D529F391F69A38FD9655BE6831F1ADBD27A06619825EA4A9F610CC6D00718F64. Initial overly broad attempt was interrupted; do not rely on original-aura-authorized-repair-20261115-104431.zip as verified backup. No backups deleted.
- Added four OfflineWakePhraseTest regressions. Before production fix, focused run executed 15 tests and failed 3: split wake lower alternative returned NoMatch; command alternative selected garbled text instead of arithmetic; complete new wake after partial prepended old yos to the command. Unrelated ambient-speech guard passed.
- Changed WakePhraseSession.kt to combine recent wake fragments with each candidate BEFORE selecting alternatives, and not prepend old fragments when the candidate already has a full wake phrase. Existing expiry, three-token phrase requirement, sleep, conversation session, voice selection, and permissions preserved.
- Focused wake package verification is running; no success claim yet. Initial Gradle command failed before tests because PowerShell split an unquoted -P argument; quoted property corrected. Isolated Gradle cache and offline mode used.
- Files changed this task so far: AGENTS.md; android/app/src/main/java/com/aura/ai/voice/wake/WakePhraseSession.kt; android/app/src/test/java/com/aura/ai/voice/wake/OfflineWakePhraseTest.kt; AI_HANDOVER.md. Local branch codex/aura-original, HEAD 471ef9d4c34bc62758908b9efe1f5dff2af54941, no remote; no source commit/push/branch change. Pre-existing dirty files preserved.
- ADB has no phone. No install/data reset/voice change occurred. Next: finish focused tests, fix any failures, run full Android regression and assembleDebug, verify package/signer/hash, then request exact-build installation approval and reconnect Honor for acoustic/multi-turn/interrupt acceptance.


## 2026-11-15 — Wake candidate repair verified; original Aura APK ready

- Owner's explicit local-source override resolves the provenance EDIT gate. AGENTS.md now records permission to repair current android/app without substituting T1000. No source branch switch, remote addition, commit, or push.
- Production change: WakePhraseSession now assembles recent split wake fragments with EACH recognizer alternative before selecting the request; complete wake candidates are evaluated without prepending stale fragments. This fixes three reproduced failures: NoMatch despite a lower-ranked completing yo, garbled request selected ahead of a deterministic command, and extra yo yo leaking into a command. Unrelated speech still clears the incomplete phrase. No voice, database, permissions, microphone thresholds or provider settings changed.
- Tests before patch: OfflineWakePhraseTest 15 tests / 3 failed (expected regression failures). After patch: entire wake package 68 tests / 0 failures/errors/skips. Full Android JVM regression: 808 tests in 177 suites / 0 failures/errors/skips. assembleDebug passed. Command used repository-root wrapper, GRADLE_USER_HOME=.gradle-aura-cache, offline/max-workers=1, quoted -Pkotlin.compiler.execution.strategy=in-process. git diff --check on changed source passed, line-ending notices only.
- Candidate: backups/apk-candidates/Aura-original-9742B32D.apk. SHA-256 9742B32D53DA5EBD00B759B9E4A078312FCBE746AC1FAC677A4AB1192AC03E5D. Package com.aura.ai.debug, label Aura AI, v1.0.0/code1, launcher com.aura.ai.MainActivity. apksigner verification passed; certificate SHA-256 59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b matches the historically verified original Aura signer. Must compare with CURRENT phone package/signer before updating.
- Build proof backups/apk-candidates/Aura-original-9742B32D.json records APK identity, tests and hashes of 479 source/config/asset files. Stable candidate copy hash verified after copying. No APK installed. ADB device list is empty.
- Changed files: AGENTS.md; android/app/src/main/java/com/aura/ai/voice/wake/WakePhraseSession.kt; android/app/src/test/java/com/aura/ai/voice/wake/OfflineWakePhraseTest.kt; AI_HANDOVER.md; PROJECT_STATUS.md; VOICE_TESTS.md; NEXT_STEPS.md. New artifacts: verified pre-edit source zip, candidate APK and JSON proof (see backup entry above). All pre-existing dirty changes preserved.
- Git: codex/aura-original, HEAD 471ef9d4c34bc62758908b9efe1f5dff2af54941, no remote. No local source commit was made under remaining repository/commit restriction. Shared GitHub handover updated as documentation only, not a source synchronization to T1000.
- Remaining: no real-device acoustic verification; unknown actual wake accuracy and user complete transcript, continuous follow-up and barge-in. Earlier HTTP 402 and actual selected-voice playback remain unresolved device acceptance items. Next: obtain approval for THIS exact new APK, reconnect Honor, back up and validate app data, compare package/signer, update in place only, then test wake plus five-plus-five, no-wake ten-plus-ten, interruption, selected voice, and provider routing. Do not declare whole voice pipeline fixed from these unit tests.
- Shared GitHub handover updated on integration/aura-voice-consolidation in docs-only commit 6cf3bc89b45eee4d5b91ee2ebc539b867457061e. Source was not pushed to the separate T1000 checkout. Exact-candidate install approval is pending; no Gradle job remains running.

## 2026-11-15 — Hosted-provider cooldown implementation in progress

- Continuing under explicit local-original-source authorization. Before edits, saved affected source/tests/docs in backups/provider-cooldown-before-20261115-110722.zip and verified ZIP CRC. Complete original-source backup from earlier remains preserved.
- ProviderFailureCooldown previously ignored every hosted route. Extended its existing 30-second cooldown to hosted connection/timeouts, CloudChatRepository CloudFailure outcomes and Ollama Cloud HTTP auth/credits/rate-limit/service failures. Existing route order, user fallback toggle, and only-route/all-unhealthy behavior retained; successful attempts clear cooldown and expiry allows cloud-first recovery.
- Added five deterministic clock/policy tests plus a ProviderChatRouter test for two successive voice turns falling back to local after a credit error while contacting failed cloud only once. Full JVM suite and assembleDebug are running; no test/build success is claimed yet for these new changes.
- Source inspection confirms action acknowledgement remains exactly I'll be back. I'm on it appears only as prohibited filler in AgentPrompts, not a runtime acknowledgement constant. No voice setting changed.
- Current files changed this task: android/app/src/main/java/com/aura/ai/data/remote/ProviderFailureCooldown.kt; android/app/src/test/java/com/aura/ai/data/remote/ProviderFailureCooldownTest.kt; android/app/src/test/java/com/aura/ai/data/remote/ProviderChatRouterTest.kt; AI_HANDOVER.md. Existing wake repair remains in source; candidate 9742B32D is separately preserved and not installed.
- Branch/HEAD unchanged: codex/aura-original / 471ef9d4c34bc62758908b9efe1f5dff2af54941, dirty/no remote. No commit/push/branch switch. Honor remains absent from ADB. Next: finish live Gradle session 87504, inspect actual results, verify new APK identity/signature/hash, document and request approval before installation.

## 2026-11-15 — Cloud fallback cooldown verified; combined original APK ready

- Extended existing ProviderFailureCooldown to hosted routes. Hosted timeouts/network failures, wrapped cloud errors and HTTP 401/402/403/408/429/5xx briefly pause that route (30 seconds) while another configured route answers. Expiry restores normal cloud-first attempt order; success clears cooldown. Fallback-disabled, single-route and all-routes-unhealthy cases preserve prior behavior. No endpoints, keys, models, voice settings, database or permissions changed.
- Tests: full Android JVM suite **814 passed, 0 failures, 0 errors, 0 skipped**, 177 suites; provider policy **9/9**, router **16/16**. New tests use deterministic time and mocked providers to verify expiry/recovery and successive voice turns using local after a cloud-credit error with only ONE cloud request. No paid API or actual network failover tested. assembleDebug passed in the same Gradle invocation. Command: root wrapper :app:testDebugUnitTest :app:assembleDebug --offline --max-workers=1 with isolated .gradle-aura-cache and quoted in-process Kotlin property.
- Latest combined candidate: backups/apk-candidates/Aura-original-638D63E7.apk; SHA-256 638D63E7B074666B69A3B0F6D7DF8537DF36098C667DEB11C57A747EC87B8750. Includes prior wake repair. Package com.aura.ai.debug, label Aura AI, v1.0.0/code1, launcher com.aura.ai.MainActivity. apksigner passed; signer SHA-256 59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b matches historical original signer. Current device signer must still be checked before install.
- Candidate copied to stable path and hash rechecked; JSON sidecar records tested source hashes/identity. Review artifact backups/apk-candidates/aura-original-repairs-20261115.patch compares all six edited instruction/source/test files against the pre-edit source backup. Reverse dry-run check passed after normalizing patch line endings; no patch was applied. Earlier 9742 candidate remains preserved.
- Files changed this task: android/app/src/main/java/com/aura/ai/data/remote/ProviderFailureCooldown.kt; android/app/src/test/java/com/aura/ai/data/remote/ProviderFailureCooldownTest.kt; android/app/src/test/java/com/aura/ai/data/remote/ProviderChatRouterTest.kt; AI_HANDOVER.md; PROJECT_STATUS.md; VOICE_TESTS.md; NEXT_STEPS.md. New candidate APK/JSON/review patch under backups/apk-candidates. Pre-change backup provider-cooldown-before-20261115-110722.zip passed CRC validation.
- Branch/HEAD remain codex/aura-original / 471ef9d4c34bc62758908b9efe1f5dff2af54941, dirty/no remote. No local code commit, push, branch switch or production merge. User's local-source override remains recorded in AGENTS.md.
- No build process remains active. No install occurred. ADB devices/mDNS are empty. Approval requested for NEW exact 638D candidate, superseding earlier 9742 approval request. Honor data backup/package/signer checks are mandatory before update.
- Remaining: real acoustic wake/transcription accuracy, continuous no-wake follow-up, interruption/echo handling, selected Austrian voice playback, and actual app-level cloud/local failover and recovery remain unverified. Next: approved in-place install after Honor reconnects, then collect exact live stage/transcript/answer/timing. This fixes repeated failed-provider routing logic, not the cloud credit balance or every voice failure.
- Shared GitHub handover docs commit for hosted cooldown + candidate: 257ac14bb2fcfb28430924d3d2e836d9dbdf8977 on integration/aura-voice-consolidation. No production merge or local source push. Latest exact-build installation approval remains pending.

## 2026-11-15 — Approved 638D build installed; data verified; DJ request priority added

- Owner approved exact SHA-256 638D63E7B074666B69A3B0F6D7DF8537DF36098C667DEB11C57A747EC87B8750. Honor reconnected (AYAV6R3707021141, Wi-Fi 192.168.8.17). Installed original package was com.aura.ai.debug; prior base APK hash 44636F2B74C4B60784088F1FA973E2331C3E3F4716040ADD53E3BC72E1EE1E4C and signer 59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b matched candidate signer.
- Fresh pre-install backup: .gradle-aura-cache/device-backups/com.aura.ai.debug-pre-638D63E7-20261115-181315. installed-before.apk 105700759 bytes. private-data.tar 18355712 bytes / SHA-256 86DEB244AD0ED1C17D183B7ACE9DD2B8ED4B6303EF36C20299DEC86D0E1941FB; tar validation found 86 entries, database/settings present. Offline SQLite quick_check passed; messages=257, memory=1, skill=1, task_history=1, research_goals=2, research_reports=672. No message contents read.
- adb install -r returned Success. Installed base APK SHA-256 equals exact approved 638D hash. First-install date remained 2026-10-30 01:25:43; update time 2026-11-15 18:16:39. All TEN checked private database/settings/Builder files matched their pre-update SHA-256; no data clear/uninstall. Backup verification reports stored alongside tar.
- Launched original Aura; UI verified skull, Aura AI, Hands-free ON. Echo cancellation enabled. A live accepted 13-character turn ended failed after ~31 seconds with provider error; full conversational acceptance has NOT passed. Whitelisted settings from preserved backup: ai_provider OLLAMA, local URL http://192.168.8.18:11434, model qwen3:4b-q4_K_M, automatic fallback true, kept-warm true. Voice selection preserved (no voice change). Current PC and phone tags endpoint both expose Qwen models; app inference still requires diagnosis.
- Windows browser test was stopped when automatic approval review reported account usage limit. Attempted New Tab click was NOT executed; do not bypass that UI review failure. No Windows chat/copy test completed.
- Owner now prioritizes BeatKulture QR song-request management, preparation, queueing and playback via VirtualDJ or another player, with actual event readiness tests. Also reports immediate speech after wake is clipped until platform mic sound: consistent with existing Vosk-to-platform ASR handoff losing the middle of a sentence. Investigate shared audio/pre-roll or proven continuous streaming; do not call current handoff natural conversation.
- Discovered existing app/api/qr-song-feed, music-library, virtualdj routes and timed browser-side QR queue. Connected Lovable current BeatKulture project d96c9cb3-6f44-4ff4-8269-43982662b3d7 (Remix of bkealive new test phase) plus older bkealive f5b69c64-4df1-49d1-9b47-e06453a88983. No remote project changes/deployments made. VirtualDJ not running at process check.
- Source/code baseline unchanged since 814-test candidate. Branch codex/aura-original / HEAD 471ef9d4c34bc62758908b9efe1f5dff2af54941, no remote; no commit/push. Next: inspect actual BeatKulture event feed/schema, verify local music matching and player control idempotency/queue confirmation; test with a clearly marked test event and licensed local track. Preserve production requests and obtain deployment approval where required.

## 2026-11-15 — BeatKulture QR integration and wake microphone continuity repair

- Original Aura remains primary. Local branch codex/aura-original, HEAD 471ef9d4c34bc62758908b9efe1f5dff2af54941, dirty with no remote. Owner local-source override applies. No branch switch/source push/production merge. Prior approved 638D APK was installed in place with backup and ten private-file hashes preserved (see installed-build handover entry); no newer APK installed.
- Located current BeatKulture project d96c9cb3-6f44-4ff4-8269-43982662b3d7, committed b12ae124ee244dd66a8c763b5045522c05894618. Existing ai-agent-api supports authenticated POST actions; Aura previously only called obsolete aura-song-request-feed GET. Added current API adapter, retained legacy support. Pinned server credentials to the actual BeatKulture Supabase endpoint to prevent credential forwarding to another project. Selected event read, active/live + requests_open checks, approved/accepted status filtering. New/pending held because API does not expose review-scan verification. Queued/playing excluded. No production request or database mutation.
- Added connection settings endpoint/UI using existing private local-env-store helper. Raw agent token not returned or stored in browser storage. Added selected event ID; changing event resets in-memory queue. No actual owner token configured yet. Token not read from hashed storage or fabricated.
- VirtualDJ QR queue now uses playlist_add to append rather than automix_add_next reversing arrival order. Responses distinguish accepted commands from verified playback. Timer stop now checks response/errors instead of silently claiming stop. Actual playlist verification, durable cross-restart request deduplication and BeatKulture status write-back remain unfinished; do not enable unattended event use yet.
- Owner confirmed music location spelling shawn. Real read-only probe scanned C:\Users\shawn\Music: 3125 audio files, scan uncapped; test title Messy / Lola Young found two matches, autoMatch=false, correctly held for version selection. VirtualDJ processes running, Network Control configuration exists, but port 80 read-only get_clock probe refused; route returned 502. No playback/queue/start command issued to real player. Get-NetTCPConnection denied by environment; no firewall or network setting changed.
- Wake repair: commandPrefixForActiveCapture now refuses unfinished-utterance handoff. Existing Vosk final-result path consumes the whole wake-and-command sentence, avoiding known loss during Vosk-to-Android microphone switch. Added finished-utterance guard regression; same selected voice/settings retained. This is NOT proof of acoustic accuracy, natural continuous turn-taking or barge-in. Android full JVM tests/APK build running in session 72364, log backups/wake-handoff-build-20261115.log; do not install until exact-build approval.
- Tests confirmed: BeatKulture adapter 7/7; connection settings 3/3 (no real file writes, fake test credentials only); VirtualDJ queue/error handling 2/2 using mocked player. Initial node --test child-process spawn failed EPERM; direct node test-file execution passed. Initial queue-test loader failed due Node default-import interop; fixed test loader, both tests passed. TypeScript passed before final timer feedback edit; final verification rerun in session 22600 is pending. No live token/feed/playback test completed.
- Files changed in this task: app/api/qr-song-feed/route.ts; app/api/qr-song-feed/beatkulture-agent.ts; app/api/qr-song-feed/beatkulture-agent.test.mjs; app/api/qr-song-feed/config/route.ts; app/api/qr-song-feed/config/config.test.mjs; app/api/qr-song-feed/SETUP.md; app/api/virtualdj/route.ts; app/api/virtualdj/queue-order.test.mjs; app/page.tsx; tools/verify-dj-readiness.mjs; android/app/src/main/java/com/aura/ai/voice/wake/WakeWordSpeechPolicy.kt; android/app/src/test/java/com/aura/ai/voice/wake/WakeWordSpeechPolicyTest.kt; AI_HANDOVER.md; PROJECT_STATUS.md; VOICE_TESTS.md; NEXT_STEPS.md. Backups: backups/qr-dj-before-20261115.zip and backups/wake-handoff-before-20261115.zip, alongside prior complete source snapshot.
- Next: finish Android/TypeScript runs and verify new candidate signature/package/hash; obtain exact install approval; real-device immediate wake+command, follow-up, interruption and voice tests. Select controlled BeatKulture test event and authorized connection token in Aura settings; activate verified VirtualDJ Network Control and test clock, then a single licensed local track with queue inspection and actual playback confirmation. Add durable request idempotency/status reconciliation before unattended operation. Missing songs remain held; future phone-copy/authorized-download workflow is not implemented and TubeMate is not connected.

## 2026-11-15 — Live BeatKulture feed verified; durable DJ receipts tested

- Owner approved a separate test event, then explicitly approved an event-scoped QR read/manage connection expiring after 24 hours. Created test event 42adc1cc-b6c6-4cb0-8e29-f2a1989af90e, Aura DJ Integration Test; created connection 530e0dc7-8b3e-4163-aae0-9559427b8ac0, all_events=false, event_ids only this test event, scopes qr.read/qr.manage, rate limit30/min, expiry 2026-11-16 17:47:02 UTC (19:47 SAST). Business owner ID verified from public.app_owner. No existing connection was modified. Raw token generated locally, only SHA-256 stored remotely, saved using existing private env helper on this PC. Never printed raw token or sent it to chat/GitHub. Secret private cache and .env.local are ignored by Git.
- Actual authenticated ai-agent-api events.list returned HTTP200/ok and selected event. Added three clearly marked controlled fixture requests ONLY to the new test event: approved Messy/Lola Young, approved missing-track marker, pending approval marker. Temporarily activated the test event for the scoped API open/pause test. Actual adapter returned exactly TWO approved requests, excluded pending, and returned no requests while paused before/after. Finally restored test event to draft, is_active=false, requests_open=false, verified via database returning. Fixture rows retained; no client requests touched. This is an API fixture test, NOT a real guest QR scan or playback test.
- Added durable private .aura-dj-state receipts for QR request dispatch. Exclusive pending claim before player command, atomic accepted record after command; accepted requests replay without sending again; uncertain/corrupt/in-flight/mismatched attempts hold for manual inspection. Request key derived from feed URL + request ID so reloads preserve identity. Manual unkeyed queue commands retain previous behavior. No receipt created by real playback attempt yet.
- Automated DJ tests: adapter7, settings3, queue2, durable receipts3 = 15/15 passed. Receipts tests use actual temporary filesystem, validate concurrent requests, recreated controllers, corrupt/interrupted records and changed target. TypeScript passed after receipt integration; final UI request-key edit rerun pending session4778 (later confirmed exit0). Queue test loader corrected for default Node path import. Original node --test isolation failed EPERM; direct node test-file invocations passed. Read-only real music test:3125 files, uncapped, two ambiguous Messy matches, autoMatch=false. No real queue/transport action sent.
- Owner enabled Network Control, but repeated 127.0.0.1:80 query/get_clock still refused; netstat confirms running VirtualDJ PID18128 has zero TCP entries. Requested actual port/error from its cog. Do not change firewall or bypass licensing. Official Network Control docs say Master Effects/Auto-Start; earlier automatic review rejected desktop UI action for account usage limit, so UI activation was left to owner.
- Additional changed files: .gitignore; app/api/virtualdj/queue-receipts.ts; app/api/virtualdj/queue-receipts.test.mjs; tools/dj-test-connection.mjs; app/api/virtualdj/queue-order.test.mjs; app/page.tsx; app/api/qr-song-feed/SETUP.md; AI_HANDOVER.md; PROJECT_STATUS.md; VOICE_TESTS.md; NEXT_STEPS.md. Private .env.local now additionally holds approved temporary connection key/event ID; no values belong in source archives or handover.
- Android build still runs in session72364 at compileDebugUnitTestKotlin; source compilation completed with existing warnings. No fresh Android test/APK success claimed yet; 638D remains installed and new wake-handoff policy has NOT been tested acoustically or installed. No source commit/push/branch change: codex/aura-original, HEAD471ef9d4c34bc62758908b9efe1f5dff2af54941, no remote. Next: finish build, verify exact candidate and approval before install; resolve VDJ listener then verify ordered queue and actual audio; add status reconciliation/guest review eligibility and test complete QR-to-play. Missing-song phone transfer/authorized acquisition still unimplemented. Do not advertise event readiness.

## 2026-11-16 — Session recovery and verified continuity

- Owner accidentally closed the program and requested continuation. Original workspace remains C:/Users/shawn/Desktop/T1000-main/android/app, branch codex/aura-original, HEAD 471ef9d4c34bc62758908b9efe1f5dff2af54941; no configured remote. No source substitution, install, data reset, or new app this recovery.
- Re-read continuity instructions and saved status. Verified previous build log ends BUILD SUCCESSFUL (48m41s). Previous full Android run recorded 815 passing tests. Verified device-backup verification.json: approved APK 5CD9670160CDE74234B155153181CAEBC0C8ABBC43E6FD90705654EC4FF64D15 installed in com.aura.ai.debug; privateDataUnchanged=true, ten private files checked, SQLite quick_check=ok. This supersedes stale earlier pending-install entries. No fresh device acceptance test this session.
- Last owner acoustic result FAILED: incorrect words (Fabulous Five) and HTTP402 cloud-credit error. Latest explicit routing preference is LOCAL Ollama first, configured cloud only afterward. Selected voice must remain unchanged. Do not infer voice success from JVM tests or installation.
- DJ connection origin regression rerun: node app/api/qr-song-feed/local-request.test.mjs, 2 passed / 0 failed. Candidate web build log contains completed route summary. Full compiled HTTP probe remains pending. Previous DJ suite recorded 15 other passing tests; actual VirtualDJ queue/audio remain unverified.
- Network backup requirement retained: same-PC local music/player control can operate without venue internet; phone hotspot or USB tethering can supply connectivity where mobile coverage exists. Fully offline guest QR requests require a local request page/queue and guest LAN; that mode is NOT implemented or verified. Hosted BeatKulture requests require internet. Do not expose unauthenticated services or change firewall settings without approval.
- Owner may close VirtualDJ to use the PC. Playback testing deferred until reopened; no need to keep it visible for code work. Existing event-scoped test connection expires 2026-11-16 19:47 SAST; do not silently extend it.
- Files changed this recovery: AI_HANDOVER.md, PROJECT_STATUS.md, VOICE_TESTS.md, NEXT_STEPS.md. No code commit because original checkout has no verified remote. GitHub handover still requires synchronization with these final installation/failure facts.
- Next: diagnose actual local Ollama inference/load latency and saved routing; complete compiled DJ HTTP check; repair full-utterance speech capture using observed evidence; verify real queue/audio and continuous conversation on the Honor. Preserve original data and request approval for any new exact APK.

## 2026-11-16 — Measured local Qwen cold start and timeout correction

- Direct local HTTP checks passed: Ollama 0.40.16, installed qwen3:1.7b and qwen3:4b-q4_K_M, initially no loaded models. Actual POST to http://127.0.0.1:11434/api/chat using installed Qwen4B, think=false, 2048 context, 16 output tokens, no cloud returned 10; elapsed52.45s, load47.562201s, evaluation0.553435s. Result saved backups/local-qwen-probe-20261116.json. This proves PC-local inference only, not Android network/recognition success.
- Identified conflicting voice policy: Qwen4B with any backup was forcibly limited to30s, below measured cold load, then cloud could return402. Backed up source/test in backups/local-cold-timeout-before-20261116.zip. Changed ProviderChatRouter.kt to respect configured Qwen4B voice timeout up to180s when a backup exists. Updated corresponding ProviderChatRouterTest timeout/fallback assertions. Existing cloud30s, other models, local-only behavior, voice identity, settings and data unchanged. No APK built/installed for this change.
- Focused regression command running in verified exec session93021: :app:testDebugUnitTest --tests *ProviderChatRouterTest --offline --max-workers=1, isolated cache and in-process compiler. Log backups/local-cold-timeout-tests-20261116.log. Last observation: starting Gradle daemon. No passing test claim yet. git diff --check for both edited files passed.
- Compiled DJ candidate HTTP check PASSED: node tools/verify-compiled-dj.mjs, exit0. Config200, actual authenticated BeatKulture read succeeded, selected test event remained closed with empty requests, raw key not returned. Temporary localhost3115 server stopped afterward (session55303 exit1 from CtrlC); existing preview unchanged. This verifies feed/config, NOT VirtualDJ playback or guest QR scan.
- Changed files this task: android/app/src/main/java/com/aura/ai/data/remote/ProviderChatRouter.kt; android/app/src/test/java/com/aura/ai/data/remote/ProviderChatRouterTest.kt; AI_HANDOVER.md; PROJECT_STATUS.md; VOICE_TESTS.md; NEXT_STEPS.md. New probe JSON and backup/log artifacts above. Branch codex/aura-original / HEAD471ef9d4c34bc62758908b9efe1f5dff2af54941, no remote, no commit/push/merge.
- Next: poll SAME session93021/log, inspect focused results and fix failures; add successful local-before-cloud regression if required; full regression/build before exact APK approval. Actual speech accuracy, uninterrupted follow-up, barge-in, selected voice playback and VDJ audio remain unresolved. Local cold-load allowance prevents premature fallback but does not make cold inference low latency; warm-up/recovery requires further validation.

## 2026-11-16 — Continued verification and speech-source investigation
- Re-polled focused Gradle session93021: still live, advanced from daemon startup into task-graph/configuration warnings; no result yet. Do not restart this run merely because output is slow. Log backups/local-cold-timeout-tests-20261116.log. Process inventory via Get-CimInstance denied; this is not proof the build stopped.
- Current ADB devices list is empty. No real-device test, install, permission change or speech-engine replacement performed.
- Traced WakeWordService partial/final callbacks and SpeechToText fallback. Whole immediate wake+command currently uses Vosk final text; ordinary command capture can use system recognizer with offline fallback. Poor acoustic recognition remains unresolved; do not substitute guessed arithmetic for a transcript.
- Consulted official Android RecognizerIntent reference: EXTRA_AUDIO_SOURCE (API33) accepts ParcelFileDescriptor PCM input, but unsupported recognizers may ignore it and open the mic. Shared capture/pre-roll therefore needs actual Honor recognizer compatibility and lifecycle verification before deployment. Reference https://developer.android.com/reference/android/speech/RecognizerIntent#EXTRA_AUDIO_SOURCE . No speculative audio rewrite made during active compile.
- Files changed this continuation: AI_HANDOVER.md, PROJECT_STATUS.md, VOICE_TESTS.md, NEXT_STEPS.md only. Existing timeout code/test edit remains under test from preceding entry. Branch codex/aura-original, HEAD471ef9d4c34bc62758908b9efe1f5dff2af54941, no remote or new commit. Next: finish same focused test run; verify local-before-cloud success and configured timeout bounds; build after regression; reconnect Honor for speech-service capability and acoustic testing. VDJ playback remains deferred and unverified.

## 2026-11-16 — Shared GitHub continuity synchronized
- Updated AURA_INTEGRATION_HANDOVER.md on integration/aura-voice-consolidation through GitHub connector, docs-only commit20263e5a08f056aaa4747ccb0a8fee98bc48ab73. Includes approved5CD install/data verification, failed live ASR/402, latest LOCAL-first preference, measured Qwen cold-start probe, timeout edit under test, compiled DJ HTTP success, test-token expiry and unimplemented offline QR mode. No source push/main merge.
- Inspected existing OllamaKeepAlivePolicy and tests: local hands-free/user warm setting requests10m retention; explicit one-shot unload overrides, cloud omits keep-alive. Existing implementation retained; no new warmup/model or setting change. These tests were inspected, not rerun separately.
- Focused Gradle session93021 still live at kspDebugKotlin; latest poll has no completion/error result. Continue same handle and backups/local-cold-timeout-tests-20261116.log. Do not claim tested timeout fix yet. Phone currently unavailable.
- Files changed this continuation: AI_HANDOVER.md, PROJECT_STATUS.md, VOICE_TESTS.md, NEXT_STEPS.md and remote AURA_INTEGRATION_HANDOVER.md. Local branch/HEAD unchanged: codex/aura-original/471ef9d4c34bc62758908b9efe1f5dff2af54941; no local remote/commit. Next finish focused router regression then full build; real recognition, follow-up, barge-in and VirtualDJ playback still require actual verification.

## 2026-11-16 — DJ held requests no longer block discovery
- Inspected actual queue effect: only qrFeedRequests[0] was processed, so a missing or ambiguous song blocked all subsequent requests until manual parking. Added app/dj-request-policy.ts and integrated selector into app/page.tsx: missing/choose remain held in place while later NEW requests proceed in arrival order. checking/error/unknown states remain barriers to avoid retrying uncertain player actions. Held rows now expose their own version/retry/park controls instead of first-row-only controls. No request deletion, download, playback, schema or permission change.
- Pre-edit backup backups/dj-held-request-before-20261116.zip contains page.tsx. First Python edit failed reading Windows default encoding BEFORE writing any source; rerun explicitly UTF-8 succeeded. Initial attempted test file did not exist because edit had failed; corrected run node app/dj-request-policy.test.mjs PASSED3/3. Tests cover retained held rows/order, in-flight/uncertain barriers, empty/all-held queues. git diff --check passed. Bundled Next use-client guide read before page edit.
- Final TypeScript check is running session49536, log backups/dj-held-request-final-typecheck-20261116.log; no pass yet. Earlier overlapping check from failed edit was stopped (session17990), not counted as validation. New page not built/deployed to existing PC preview or device.
- Android focused router session93021 remains live, now compileDebugKotlin; no test result yet. Do not restart live task or claim timeout fix tested. No phone install/real-device test.
- Files changed this task: app/page.tsx; app/dj-request-policy.ts; app/dj-request-policy.test.mjs; AI_HANDOVER.md; PROJECT_STATUS.md; VOICE_TESTS.md; NEXT_STEPS.md. Local codex/aura-original/471ef9d4c34bc62758908b9efe1f5dff2af54941, no remote/commit/source push. Next finish49536 and93021; fix failures, build candidate after checks, verify page and actual queue on reopened VDJ before event readiness. Shared GitHub handover currently20263e5a precedes this new DJ policy edit and needs appended results.

## 2026-11-16 — Queue review and shared report
- Reviewed actual updated effect and all row controls. Missing/choose are bypassed without removal; error/checking remain barriers. Controls now reference the correct row when parking. No further source changes in this review.
- Shared GitHub handover updated docs-only commit4bfbd578d639004a55324fd48e5dd11eda4ad374 on integration/aura-voice-consolidation with policy changes,3 passing tests and pending checks. No production/source push.
- Existing TypeScript49536 and Android93021 remain live; no terminal result observed. Process4296 java compiler CPU observed1067.66 seconds, working set1.36GB. No claim that silence means failure and no duplicate build started. Next poll same handles, inspect logs and fix any failure before build/deployment.
- Changed files this review: AI_HANDOVER.md, PROJECT_STATUS.md, VOICE_TESTS.md, NEXT_STEPS.md, remote AURA_INTEGRATION_HANDOVER.md. Local branch codex/aura-original HEAD471ef9d4c34bc62758908b9efe1f5dff2af54941/no remote or new local commit. Phone/VDJ acceptance still unverified; no install occurred.

2026-11-16 final verification: TypeScript session49536 exited0 with no diagnostics. New DJ held-request policy3/3 and full page type-check now PASS. Android focused router93021 remains live; no Android test/build success or deployment claimed. This supersedes pending TypeScript notes above.

## 2026-11-16 — Candidate compilation and venue connection guide
- Started isolated web candidate rebuild using existing .next-aura-dj-20261115 output, inline webpack, one worker, skip integrated typecheck only AFTER separate TypeScript49536 passed. Approved compiler worker escalation, no current preview/server replaced. Live build session8495/log backups/dj-held-request-build-20261116.log: compiled successfully45s, static generation advanced, collecting build traces; no final exit result yet.
- Android router session93021 still live, progressed past compileDebugKotlin through Hilt/ASM/runtime jar and preDebugUnitTestBuild. No test pass/fail yet. Do not launch replacement run based on quiet output.
- Added app/api/qr-song-feed/NETWORK_BACKUP.md: practical USB tether/hotspot option with official Android documentation, changed PC-IP warning, hosted-feed internet requirement, prepared local playlist/manual fallback and explicit NOT-IMPLEMENTED offline guest QR mode. No network/firewall service or device setting changed. Guide does not assert untested player control works.
- Source policy3/3 and full TypeScript remain latest passing checks; diff-check passed. Real Honor voice and VDJ playback remain unverified. No new APK/install/preview deployment.
- Files changed this continuation: app/api/qr-song-feed/NETWORK_BACKUP.md; AI_HANDOVER.md; PROJECT_STATUS.md; VOICE_TESTS.md; NEXT_STEPS.md. Local codex/aura-original/471ef9d4c34bc62758908b9efe1f5dff2af54941, no remote/commit. Next poll SAME8495/93021, inspect terminal outcomes; start candidate only after build terminal success, verify HTTP/rendered controls and stop temporary server. Shared remote handover4bfbd578 needs final TypeScript/build results and network guide link on next synchronization.

## 2026-11-16 — Rebuilt DJ candidate HTTP verification passed
- Same isolated Next build8495 exited0. New held-request policy3/3 and separate TypeScript49536 exit0 remain passed. Built candidate started on127.0.0.1:3115/session14290; tools/verify-compiled-dj.mjs exited0: config200, actual authenticated BeatKulture feed, closed selected event empty queue, raw secret not returned. Temporary server stopped and bounded HTTP probe confirmed no longer reachable. Existing preview untouched.
- Browser createBrowserTab timed out; inventory retry also timed out. No visual/interactivity pass claimed. No player transport/audio request, new APK install or phone test.
- Android93021 still live at compileDebugUnitTestKotlin. Existing router XML was Nov15 and NOT counted as today's result. Continue same handle; no duplicate build.
- GitHub handover synced docs-only commita5530d6d246683a952a51c133192ce2440c8b906 on integration/aura-voice-consolidation. Includes TypeScript/build/HTTP passes and unverified browser/player/voice checks plus network backup guide. No source push/main merge.
- Files changed this verification: AI_HANDOVER.md; PROJECT_STATUS.md; VOICE_TESTS.md; NEXT_STEPS.md; remote AURA_INTEGRATION_HANDOVER.md. No new code changes. Local codex/aura-original HEAD471ef9d4c34bc62758908b9efe1f5dff2af54941/no remote/new local commit. Next finish93021, inspect new XML/log, fix failures then full regression/build; restore browser automation for visual queue controls and Honor/VDJ for real acceptance.

2026-11-16 verified wait: focused router session93021 re-polled live; compileDebugUnitTestKotlin has not completed. Java4296 CPU advanced to2101.03s with1.87GB working set, so no evidence of stopped build. Existing Nov15 router XML is stale and not counted. No source or setting changes this wait. Branch codex/aura-original HEAD471ef9d4c34bc62758908b9efe1f5dff2af54941/no remote/commit. Updated AI_HANDOVER.md, PROJECT_STATUS.md, VOICE_TESTS.md and NEXT_STEPS.md only. Next inspect SAME93021 result then regress/assemble; no new install or feature success claimed.

## 2026-11-16 — Router timeout regression passed; full candidate verification started
- Focused router task log now BUILD SUCCESSFUL in32m17s. Fresh XML timestamp2026-11-16T04:11:57.318Z verifies16 tests,0 failures/errors/skips. Includes Qwen4B fallback-after-budget test with local120s/cloud30s, local-only allowance and existing cloud cooldown tests. This replaces earlier pending-run notes. Wrapper handle93021 still held output pipes after terminal Gradle success; no second copy of that focused task launched.
- Added one new regression localQwenVoiceSuccessDoesNotSpendCloudCreditsAndRespectsTimeoutBounds to ProviderChatRouterTest.kt. For saved25/120/600 seconds it expects local25/120/180, successful10 via local provider and zero configured-cloud calls. This new test is NOT yet passed. Pre-edit test backup backups/ProviderChatRouterTest-before-bounds-20261116.kt. diff-check passed.
- Started full Android :app:testDebugUnitTest :app:assembleDebug --offline --max-workers=1/in-process Kotlin/isolated cache, session51303/log backups/local-first-full-build-20261116.log. Main compiled code up-to-date, new tests/build pending. No install/approval requested yet for unbuilt candidate.
- Read existing WhatsAppCommandRouter/WhatsAppTools: current supported path launches WhatsApp or prepares supplied message/contact for user review and manual Send, reports no silent send. No messaging action executed, no source/permission change, no device outcome claim.
- Files changed this task: android/app/src/test/java/com/aura/ai/data/remote/ProviderChatRouterTest.kt; AI_HANDOVER.md; PROJECT_STATUS.md; VOICE_TESTS.md; NEXT_STEPS.md. Original branch codex/aura-original HEAD471ef9d4c34bc62758908b9efe1f5dff2af54941/no remote/local commit. Next finish SAME51303, inspect fresh totals and APK package/signer/hash, then request exact install approval and real Honor testing. Actual recognition/voice continuity and VDJ playback still unresolved.

2026-11-16: Shared handover docs-only commit50c9b37c06f20cd8e69511863c581dc36f3011e6 records router16/16 PASS and full test/assemble51303 pending. No source push or merge.

2026-11-16 verified continuation: re-read handover/status and polled live full-regression/assemble51303; still compileDebugUnitTestKotlin with no terminal result. Fresh adb devices list empty; asked owner asynchronously to reconnect when convenient while work continues. No permission/install request for an unbuilt APK. Inspected existing install helper only, no execution or edit. Files changed this wait: AI_HANDOVER.md, PROJECT_STATUS.md, VOICE_TESTS.md, NEXT_STEPS.md. Branch codex/aura-original HEAD471ef9d4c34bc62758908b9efe1f5dff2af54941/no remote/new local commit. Next finish SAME51303, inspect fresh full XML totals, validate candidate identity/hash/signature, then exact approval before install; acoustic and player acceptance still outstanding.

## 2026-11-17 - BeatKulture Bridge request modes and VirtualDJ queue integration

- Continued in the existing checkout `C:\Users\shawn\Desktop\T1000-main`, branch `codex/aura-original`. No new app/repository, no branch switch, no commit/push, no production deployment. The worktree was already heavily modified before this task; all unrelated changes were preserved.
- Implemented three selectable request modes in the existing Aura DJ request panel: **DJ Playlist Mode** (default, append requests to the visible VirtualDJ Automix list without starting Automix), **Automatic Playback Mode** (requires a running Automix session and appends requests FIFO), and **DJ Approval Mode** (holds requests in Aura until the DJ reviews/matches and explicitly approves). Mode persists in localStorage. Switching away from active Automatic Playback is blocked until Automix is stopped.
- Added strict FIFO dispatch policy: an unresolved first request (checking, choose, missing, error, or unknown) holds later requests so they cannot overtake it. Parking/resolving the first request releases the next in arrival order.
- VirtualDJ queue handoff now creates a one-track M3U under `%USERPROFILE%\Documents\VirtualDJ\Playlists\BeatKultureRequests`, then runs `browser_gotofolder "<m3u>" & playlist_load 'append' & browser_window 'automix'`. This uses VirtualDJ's documented browser/playlist commands and opens the Automix list view. The route verifies `file_count automix` increases by exactly one before recording the receipt as accepted. Automatic mode checks Automix is running; playlist mode does not start playback; approval mode cannot dispatch without DJ approval.
- Changed files for this task: `app/page.tsx`, `app/api/virtualdj/route.ts`, new `app/dj-request-policy.ts`, new `app/dj-request-policy.test.mjs`, and `app/api/virtualdj/queue-order.test.mjs`. Next build added its generated type include entries to `tsconfig.json`.
- Verification: request policy **7/7**; VirtualDJ queue route **6/6**; queue receipt deduplication **3/3**; BeatKulture feed adapter **7/7**; local request policy **2/2**; QR feed config **3/3**. Total **28/28 tests passed**. `npm run typecheck` exited 0. `git diff --check` passed (Git emitted only existing LF/CRLF working-copy warnings).
- Production build exited 0 using isolated output `.next-aura-bridge-final-20261117`; no existing preview output was overwritten. The build emitted 10 existing dynamic-filesystem tracing warnings from `app/api/windows-control/user-files.ts` and `app/api/local-env-store.ts`. The compiled JS bundle contains all four request-mode labels. An isolated server on 127.0.0.1:3116 returned HTTP 200 and was stopped afterward; no browser visual test was performed.
- **Not live-verified:** VirtualDJ was not running during inspection and no listener was found on port 80. No song was added to a live DJ session and no audio was played. The prior event-scoped BeatKulture test connection expired 2026-11-16 at 19:47 SAST. No new connection/token was created. Guest review gating, live BeatKulture event feed, live VirtualDJ M3U import/count verification, playback transitions, and BeatKulture status write-back remain unverified/incomplete.
- Next: start VirtualDJ and enable Network Control locally; perform a read-only `get_clock` connection check; renew an event-scoped BeatKulture test connection; then, with explicit owner approval for a test song, verify one request appears in the Automix list without playback, verify Automatic Playback FIFO and next-track transition, and verify Approval Mode holds until approved. Implement/verify BeatKulture request-status write-back and guest review eligibility before unattended production use.
## 2026-11-18 — Verified local-first candidate awaiting approved device update

- Full Android verification for the current local-first routing correction completed: `:app:testDebugUnitTest :app:assembleDebug --offline --max-workers=1` finished successfully. Fresh result: **816 tests**, **177 suites**, **0 failures/errors/skips**. This includes the local-Qwen success/timeout-bound regression: local Qwen remains first, honours the configured timeout up to 180 seconds, and does not spend cloud credits when it replies.
- Candidate `backups/apk-candidates/Aura-original-FFA17EB6.apk` is `com.aura.ai.debug`, label Aura AI, version 1.0.0. SHA-256: `FFA17EB6FB4D46B2A9E37065D3E4FF6CD450FE85BCAEAD257E60C5EF7DCE273F`; signer SHA-256: `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`. Owner approved this exact APK for an in-place update after a fresh backup. It is **not installed** because the Honor is not currently connected; no uninstall, clear-data, or package replacement occurred.
- Current installed PC-local models verified on 2026-11-18: `qwen3:1.7b` and `qwen3:4b-q4_K_M`; none is currently loaded. No model setting was changed because the owner asked only “change model” without selecting one. Await a choice between the faster 1.7B and more capable 4B, then update the existing Aura setting—not the separate T1000 app.
- The original Aura source remains the only target. Local branch: `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`; no verifiable remote is configured, so no local source commit/push occurred. GitHub handover synchronization remains pending because the GitHub connector is unavailable in this session.
- Real-device acceptance remains unverified for this candidate: full utterance recognition, no-wake follow-up, interruption/echo handling, selected voice playback, and actual local-to-cloud recovery still require the Honor. VirtualDJ and BeatKulture live playback are separately unverified.

## 2026-11-20 — Issue #21 master directive: read-only audit, plan, and Phase 1 canonical mission charter

- **Directive:** GitHub issue `ferreiraeshawn8209-app/aura-ai#21` "Master execution directive: unify Aura missions and add PROJECT CHRONOS" (open, 0 comments, label `enhancement`). Fetched in full and treated as the master project directive for this session.
- **Branch:** `directive/issue-21-canonical-mission`, created from `codex/aura-original` @ `471ef9d4c34bc62758908b9efe1f5dff2af54941`. **No commit, no push, no merge, no deploy, no APK built or installed, no device test.**
- **Remote:** an `origin` *reference* was added (`https://github.com/ferreiraeshawn8209-app/aura-ai.git`, default branch `main` @ `b7bf0c5b93f3852b8c01a244d8dbaf0689953c20`) for inspection only. No fetch, no push.
- **Why no commit (explicit blocker, per AGENTS.md):** the worktree already carried 40 tracked modifications plus a large untracked mission-engine package before this task. Any commit that compiles must also include `SettingsRepository.kt` (95 insertions of unrelated prior work: LM Studio fields, app-builder model/prompt/timeout, `DEFAULT_AI_PROVIDER = AUTOMATIC`) and the prior-session mission wiring in `DatabaseModule.kt`, `T1000Database.kt`, `ResearchScreen.kt`. Committing would misattribute that work to this task, so the source tree is left intact and the blocker is recorded here instead. Commit is deferred to the owner.

### Read-only audit (deliverable)
- New document `docs/ISSUE_21_AUDIT_AND_PLAN.md`: repository/branch/PR state, capability matrix, all conflicts with the directive, recommended resolutions, and the 9-phase execution plan mapped onto issue #21's implementation sequence.
- Inspected PRs: **#18** (`feature/self-development-agent`, 11 files, immutable Mission Core with *longevity before wealth*, self-development supporting), **#19** (`architecture/aura-autonomous-intelligence`, 1 file, docs-only architecture + roadmap), **#20** (`implementation/mission-charter-phase1`, 2 files, charter with *income → longevity → self-development*). All three are drafts targeting `main`, all three `mergeable_state: unstable` (failing checks). PR #18 states the Actions log archive returns a missing-blob response, so **the CI failure remains undiagnosed**. The CI root cause was not investigated further in this session.
- **Three competing mission charters** found: the untracked local `MasterMissionPolicy` (self-development named as the mission), PR #18, and PR #20. Only PR #20 matches issue #21's ordering. Recommendation (docs §5): adopt PR #20's charter text, retarget PR #18 to only skill runtime + daily-plan persistence, keep PR #19 as the single architecture document. **Not resolved unilaterally — owner decision required.**
- **PROJECT CHRONOS does not exist:** zero matches for `chronos` in `android/app/src` (verified by search).

### Capabilities reused, not rebuilt
`autonomy/` mission engine (MasterMissionPolicy, AutonomousMissionRepository, AutonomousMissionScheduler, ObjectiveSelectionPolicy, SelfDevelopmentPolicy, SelfDevelopmentWorkspace, AutonomousMissionViewModel), Room v4 mission tables + `AutonomousMissionMigration3To4`, research pipeline (`ResearchRunner`, `ResearchSourcePolicy`, `ResearchEvidenceEvaluator`, `ResearchSourceQualityEvaluator`, `ResearchScheduler`, `DefaultLongevityResearchGoal`), `finance/`, `trading/` (Binance demo only), `coding/GitHubCodingRepository`, agent core/tool registry.

### Phase 1 implemented (this change)
- `android/app/src/main/java/com/aura/ai/autonomy/MasterMissionPolicy.kt` — mission statement and description restated in the directive's order; new `CanonicalMission` enum encoding rank 1 = income, 2 = longevity, 3 = self-development; `CONTINUITY_REQUIREMENT` deliberately outside that enum so it cannot be ranked as a competing mission; `canonicalPriorities()`, `highestPriorityCategory`, `rankOf()`; `foundationalObjectives()` reordered and reprioritised (income `CRITICAL` first, longevity `HIGH`, continuity `HIGH`, learning/evaluation `NORMAL`, self-development `NORMAL` and still approval-gated); auto-generated tracks now start income → longevity → continuity → supporting tracks.
- `android/app/src/main/java/com/aura/ai/data/local/entity/AutonomousObjectiveEntity.kt` — `ObjectiveCategory` gains `LONGEVITY` and `CONTINUITY`. Category is persisted as `String`, so **no Room migration is needed**; verified there is no exhaustive `when` over `ObjectiveCategory` anywhere in the module.
- `android/app/src/test/java/com/aura/ai/autonomy/MasterMissionPolicyTest.kt` — rewritten for the canonical ordering: rank order, continuity not rankable, income seeded first and above self-development, generation never starts with self-development, least-completed-track tie-break now expects continuity, finite/unique catalog, self-development always approval-gated.
- `docs/ISSUE_21_AUDIT_AND_PLAN.md`, `AI_HANDOVER.md`, `PROJECT_STATUS.md`.

### Verification — exact commands and outcomes
- **Baseline (before change):** `./gradlew :app:testDebugUnitTest --tests "com.aura.ai.autonomy.*" --tests "com.aura.ai.research.*" --offline --max-workers=1` → `BUILD SUCCESSFUL in 2m 7s`, exit 0. Fresh XML: **15 suites / 63 tests / 0 failures / 0 errors / 0 skipped**. Log `backups/issue21-baseline-tests.log`.
- **After change:** same command → `BUILD SUCCESSFUL in 1m 4s`, exit 0. Fresh XML: **15 suites / 68 tests / 0 failures / 0 errors / 0 skipped** (5 net new assertions-tests in `MasterMissionPolicyTest`). Log `backups/issue21-phase1-tests.log`. That run also passed `:app:kspDebugKotlin`, `:app:compileDebugKotlin`, `:app:hiltJavaCompileDebug` and `:app:transformDebugUnitTestClassesWithAsm`.
- **Not run / not claimed:** full module test suite, `assembleDebug`/APK, any real-device or acoustic test, GitHub CI. The prior full-suite record (2026-11-18: 816 tests / 177 suites / 0 failures) was **not** re-verified here and must not be read as covering this change.
- **Incidents during verification:** the first post-change run failed `kspDebugKotlin` with `FileAlreadyExistsException` on `...build/generated/ksp/debug/.../AutonomousMissionWorker_AssistedFactory_Impl.java` — stale generated output left by a runner restart, not a code error. Cleared `android/app/build/generated/ksp/debug` and reran. The next run failed `compileDebugUnitTestKotlin` on two swapped `assertTrue(message, condition)` arguments in the new test; fixed and reran to the pass above.

### Still unresolved
- PROJECT CHRONOS is not implemented (Phase 2).
- No unified approval gateway; approval is still per-feature.
- No enforced evidence-grade taxonomy (`ResearchEvidenceEvaluator` grades citation provenance, not evidence strength).
- No backtesting engine; no income/business-development execution.
- Nothing committed or pushed; branch is local-only and shares no ancestor with `origin/main`, so it cannot be opened as a PR against `main` as-is (docs §5, option 1: port the diff onto a branch cut from `main`).

### Next recommended task
Phase 2 — add the PROJECT CHRONOS research stream by reusing `ResearchRunner` / `ResearchSourcePolicy` / `ResearchEvidenceEvaluator` and following the `DefaultLongevityResearchGoal` shape (topic match, physics source allowlist, search query, instructions), plus a deterministic 5-tier evidence standard with a guard that rejects claims that a time machine exists or that backwards time travel has been achieved.

## 2026-11-20 — Issue #21 Phase 2: PROJECT CHRONOS research stream

- **Directive:** GitHub issue `ferreiraeshawn8209-app/aura-ai#21` (master project directive). Phase 2 of the 9-phase plan in `docs/ISSUE_21_AUDIT_AND_PLAN.md`.
- **Branch:** `directive/issue-21-canonical-mission` (cut from `codex/aura-original` @ `471ef9d4c34bc62758908b9efe1f5dff2af54941`). **No commit, no push, no merge, no deploy, no APK built or installed, no device test.**
- A Cloud runner restart interrupted the previous attempt before any Phase 2 file was written; the worktree was inspected first and no partial CHRONOS file existed, so Phase 2 was implemented from scratch and nothing from Phase 1 was redone.

### What was added
- `android/app/src/main/java/com/aura/ai/research/ChronosResearchGoal.kt` (new, untracked) — CHRONOS topic (`PROJECT CHRONOS: physics of time, causality and clock measurement`), topic-signal matching, physics/preprint/research-index host allowlist, `searchQuery()`, `displayTitle()`, and instructions that require the five evidence tiers, mark preprints unreviewed, forbid claims that a time machine exists or that backwards travel was achieved, and forbid build/design instructions.
- `android/app/src/main/java/com/aura/ai/research/ChronosEvidenceStandard.kt` (new, untracked) — `ChronosEvidenceTier` (`experimental` > `mathematical` > `plausible-unverified` > `speculative` > `contradicted`), deterministic `tierFor()` keyword grading with negation awareness, `assertsUnprovenTimeTravel()` claim guard (allows negated/theoretical/fictional statements), and `assess()` which renders accepted findings (tier, provenance, model confidence) and withholds prohibited claims without reproducing them.
- `android/app/src/main/java/com/aura/ai/research/ResearchRunner.kt` — CHRONOS topics use the CHRONOS search query, host allowlist, redirect check and prompt; findings text comes from `ChronosEvidenceStandard`; a run with zero accepted findings fails closed.
- `android/app/src/main/java/com/aura/ai/research/ResearchSourcePolicy.kt` — new shared `allowsHttpsHost()` and `domains()`.
- `android/app/src/main/java/com/aura/ai/research/DefaultLongevityResearchGoal.kt` — `allowsUrl()` now delegates to the shared host check (behaviour unchanged).
- `android/app/src/main/java/com/aura/ai/research/ResearchEvidenceEvaluator.kt` — uses the shared `ResearchSourcePolicy.domains()` (behaviour unchanged).
- `android/app/src/main/java/com/aura/ai/ui/research/ResearchScreen.kt` — CHRONOS display title and a short explanatory card. **No CHRONOS daily goal is seeded** (no extra model spend).
- Tests (new): `ChronosResearchGoalTest.kt` (3 tests), `ChronosEvidenceStandardTest.kt` (5 tests).
- `docs/ISSUE_21_AUDIT_AND_PLAN.md` — capability matrix, phase-2 row, new §7.1, verification rows.
- `AI_HANDOVER.md`, `PROJECT_STATUS.md`.

### Verification — exact command and outcome
- `./gradlew :app:testDebugUnitTest --tests "com.aura.ai.autonomy.*" --tests "com.aura.ai.research.*" --offline --max-workers=1` (after `rm -rf android/app/build/generated/ksp/debug` to avoid the known stale-KSP error) → **BUILD SUCCESSFUL in 8m 23s**, `GRADLE_EXIT=0`. Fresh XML (05:05): **17 suites / 76 tests / 0 failures / 0 errors / 0 skipped** (Phase 1: 15 suites / 68 tests). `ChronosEvidenceStandardTest` 5/5, `ChronosResearchGoalTest` 3/3. `kspDebugKotlin`, `compileDebugKotlin`, `hiltJavaCompileDebug` and the unit-test compile/ASM tasks all passed. Log: `backups/issue21-phase2-tests.log`.
- **Not run / not claimed:** full module suite, `assembleDebug`/APK, GitHub CI, any real-device test, and **any live CHRONOS research run** (no provider call, no web fetch). The tier classifier and claim guard are verified only by unit tests; they are keyword heuristics and are documented as such in the report text.

### Still unresolved
- Evidence tiers are enforced for CHRONOS only; longevity and generic topics still use citation-provenance grading (Phase 3).
- No unified approval gateway; no income/business-development execution; no backtesting engine.
- Nothing committed or pushed. The branch still shares no ancestor with `origin/main` (docs §5, option 1: port the diff onto a branch cut from `main`). The pre-existing 40-file dirty tree and untracked mission engine remain the reason no compiling commit can be isolated.

### Next recommended task
Phase 3 — apply the five-tier evidence standard to the longevity stream and to generic research findings (reuse `ChronosEvidenceTier`/`ChronosEvidenceStandard` rather than adding a second taxonomy), keeping the CHRONOS claim guard CHRONOS-specific unless the owner asks for wider use.

## 2026-11-20 — Issue #21 Phase 2 follow-up: CHRONOS tier field reconciled with the reply schema

- **Directive:** GitHub issue `ferreiraeshawn8209-app/aura-ai#21`. Follow-up to the Phase 2 entry above; no new phase.
- **Branch:** `directive/issue-21-canonical-mission`. **No commit, no push, no merge, no deploy, no APK built or installed, no device test.**

### Defect
`ChronosResearchGoal.instructions()` required the model to label every finding with one of the five tiers, but `ResearchRunner`'s reply schema (`ResearchFinding`) declared only `claim`, `sourceUrls`, `confidence`. A compliant reply escaped failure only because `NetworkModule.provideJson()` happens to set `ignoreUnknownKeys = true`; any stricter decoder would have failed the whole run and lost the report.

### What changed
- `ResearchRunner.kt` — `ResearchFinding` gained `tier: String? = null` (self-reported label, never used for grading); `ResearchDraft`/`ResearchFinding`/`ResearchDisagreement`/`ResearchRecommendation` became `internal` so decoding is testable; new `decodeResearchDraft(json, rawAnswer)` is the single decode point (fence stripping moved into it). The prompt's finding shape includes `"tier":"experimental|mathematical|plausible-unverified|speculative|contradicted"` for CHRONOS topics only; other topics keep the three-field shape.
- `ChronosResearchGoal.kt` — instructions now say to put the tier in the finding `tier` field, verbatim, so prompt and schema describe the same object.
- `android/app/src/test/java/com/aura/ai/research/ResearchDraftDecodingTest.kt` (new) — 3 tests: tier-bearing reply decodes with a **strict** `Json`; tier is not trusted for grading (`ChronosEvidenceStandard.tierFor` still decides); reply without a tier still decodes.
- `docs/ISSUE_21_AUDIT_AND_PLAN.md` — new §7.1.1 and a verification row.

### Verification — exact command and outcome
- First run `./gradlew :app:testDebugUnitTest --tests "com.aura.ai.research.*" --offline --max-workers=1` **FAILED at `:app:compileDebugKotlin`** (`EXIT:1`): "'internal' function exposes its 'private-in-file' parameter type argument 'ResearchRecommendation'". Fixed by making the nested reply types `internal`; no behaviour change.
- Re-run → **BUILD SUCCESSFUL in 5m 3s**, `EXIT:0`. Fresh XML: **14 suites / 55 tests / 0 failures / 0 errors / 0 skipped**. `ResearchDraftDecodingTest` 3/3, `ChronosResearchGoalTest` 3/3, `ChronosEvidenceStandardTest` 5/5. `kspDebugKotlin`, `compileDebugKotlin`, `hiltJavaCompileDebug`, `kspDebugUnitTestKotlin`, `compileDebugUnitTestKotlin` all succeeded. Log `backups/issue21-chronos-tier-tests.log`.
- **Not run / not claimed:** full module suite, `assembleDebug`/APK, GitHub CI, real-device test, any live CHRONOS research run. The decode path is verified by unit tests only; no model provider was called.

### Still unresolved
- Evidence tiers apply to CHRONOS only (Phase 3 expands them).
- Nothing committed or pushed; the 40-file dirty tree and untracked mission engine still prevent isolating a compiling commit (docs §5, option 1).
- Owner decisions still pending: charter resolution (PR #18/#19/#20) and commit/publish route.

## 2026-11-21 — Issue #21 Phase 3: five-tier evidence standard applied to longevity and generic research

- **Directive:** GitHub issue `ferreiraeshawn8209-app/aura-ai#21`. **Branch:** `directive/issue-21-canonical-mission`. **No commit, no push, no merge, no deploy, no APK built or installed, no device test.**

### What changed
- `ChronosEvidenceStandard.kt` — new `renderTieredFinding(claim, citations, confidence)`: the single renderer for a graded finding (tier label, the tier's fixed meaning, source-host provenance, normalised confidence). `assess()` now calls it, so CHRONOS report text is unchanged byte-for-byte. `ChronosEvidenceTier` and `assertsUnprovenTimeTravel` were not touched.
- `ResearchEvidenceEvaluator.kt` — `assess(...)` gained `gradeEvidence: Boolean = false`. When true, each finding is rendered by `ChronosEvidenceStandard.renderTieredFinding` and the coverage line states that the tier is a fixed keyword check, not a judgement that the page supports the claim. When false, the output is exactly the previous citation-only text.
- `ResearchRunner.kt` — the non-CHRONOS branch passes `gradeEvidence = seoGoal == null`: **longevity and generic** topics are graded, the **SEO stream** keeps citation-only rendering (its findings are page signals, not scientific evidence).
- The time-machine guard stays CHRONOS-specific: `assertsUnprovenTimeTravel` is still called only from `ChronosEvidenceStandard.assess`. No prompt change — grading is deterministic and never trusts the model's `tier`, so no extra tokens are spent asking longevity/generic topics for a label that would be ignored.
- New `android/app/src/test/java/com/aura/ai/research/ResearchEvidenceEvaluatorTierTest.kt` — 3 tests: longevity finding gets `[experimental]` + tier basis + multi-host provenance; a generic time-machine assertion is graded `[speculative]` and shown while `ChronosEvidenceStandard.assess` still withholds the same claim; SEO/citation-only mode has no tier label or tier-basis line.

### Verification — exact command and outcome
- `./gradlew :app:testDebugUnitTest --tests "com.aura.ai.research.*" --offline --max-workers=1` → **BUILD SUCCESSFUL in 5m**, `EXIT=0`. Fresh XML (05:53): **15 suites / 58 tests / 0 failures / 0 errors / 0 skipped** (Phase 2 follow-up: 14 / 55 / 0). New `ResearchEvidenceEvaluatorTierTest` 3/3; `ChronosEvidenceStandardTest` 5/5, `ResearchEvidenceEvaluatorTest` 2/2, `ResearchSourcePolicyTest` 8/8, `DefaultLongevityResearchGoalTest` 3/3 all unchanged and green. `kspDebugKotlin`, `compileDebugKotlin`, `hiltJavaCompileDebug`, `kspDebugUnitTestKotlin`, `compileDebugUnitTestKotlin` succeeded. Log `backups/issue21-phase3-tests.log`.
- **Not run / not claimed:** full module suite, `assembleDebug`/APK, GitHub CI, real-device test, any live research run (no provider call, no web fetch). Grading is still a keyword heuristic and the report text says so.

### Still unresolved
- Nothing committed or pushed; the pre-existing ~40-file dirty tree and untracked mission engine still prevent isolating a compiling commit (docs §5, option 1).
- Owner decisions still pending: charter resolution (PR #18/#19/#20) and commit/publish route.
- PRs #18/#19/#20 CI (`mergeable_state: unstable`) still undiagnosed.

### Next recommended task
Phase 4 — one unified approval gateway routing every consequential path (`requiresOwnerApproval`, `InstalledAppRiskPolicy`, `SelfDevelopmentPolicy`, SMS/WhatsApp review gates), per docs §6.

## 2026-11-21 — Review of the CHRONOS tier-field change (Phase 2 follow-up)

- **Branch:** `directive/issue-21-canonical-mission`. **No commit, no push, no merge, no deploy, no APK, no device test.**
- **Verdict on the optional `tier`:** correct shape, kept. The field is declared so a generous or self-labelling model cannot cost the whole report; `String?` rather than an enum means a label outside the five (or a typo) is tolerated and never trusted for grading. Dropping the field and relying on `ignoreUnknownKeys` would re-couple decoding to DI configuration, which is what the follow-up fixed.
- **Simplification 1 — one source for the tier labels.** `ResearchRunner`'s CHRONOS reply shape hardcoded `experimental|mathematical|plausible-unverified|speculative|contradicted`, a second copy of the enum. It now interpolates `ChronosEvidenceStandard.tierLabelsInPromptOrder`, derived from `ChronosEvidenceTier` by descending `rank`, so the schema cannot drift from what is graded. The emitted string is identical.
- **Simplification 2 — decode helper.** The three chained prefix/suffix removals are now one anchored regex, `^```(?:json)?|```$` (case-insensitive), in `private val CODE_FENCE`; `decodeResearchDraft` is a single expression. The fence path had no test, so `markdownFencedReplyDecodes` was added.
- **Internal types:** kept as-is. `ResearchDraft`, `ResearchFinding`, `ResearchDisagreement` and `ResearchRecommendation` must be at least `internal` because the internal `decodeResearchDraft` exposes `ResearchDraft` and its constructor/property types; there is no narrower shape that keeps the decode point testable.
- **Kept deliberately:** the CHRONOS-only `tier` in the reply shape (longevity/generic prompts do not request a label that grading ignores), the optional field itself, and the time-machine guard's CHRONOS-only call site.
- **Verification:** `./gradlew :app:testDebugUnitTest --tests "com.aura.ai.research.*" --offline --max-workers=1` → **BUILD SUCCESSFUL in 1m 35s**, `EXIT=0`. Fresh XML (06:06): **15 suites / 59 tests / 0 failures / 0 errors / 0 skipped** (58 → 59; `ResearchDraftDecodingTest` 3 → 4). `ChronosEvidenceStandardTest` 5/5 with the new prompt-order assertion; all other suites unchanged and green. Log `backups/issue21-phase3-review-tests.log`.
- **Not run / not claimed:** full module suite, `assembleDebug`/APK, CI, device acceptance, live research run.

### Next recommended task
Phase 4 — one unified approval gateway routing every consequential path (`requiresOwnerApproval`, `InstalledAppRiskPolicy`, `SelfDevelopmentPolicy`, SMS/WhatsApp review gates), per docs §6.

## 2026-11-22 — Issue #21 Phase 7: historical backtest engine (deterministic, demo-only)

- **Directive:** GitHub issue `ferreiraeshawn8209-app/aura-ai#21`, re-issued 2026-11-21. **Branch:** `directive/issue-21-canonical-mission` (same commit as `codex/aura-original`; all Phase 1–7 work is uncommitted). **No commit, no push, no merge, no deploy, no APK built or installed, no device test, no live or real-money trading.**
- **Why this phase:** the module could trade a live price but could not evaluate any rule against a price series. `grep` for `backtest|slippage|drawdown` found no implementation, while the directive requires historical backtesting with realistic costs, overfitting detection and a benchmark, and docs §6 lists this harness under Phase 7.

### What changed (new package, five files, all `internal`)

`android/app/src/main/java/com/aura/ai/trading/backtest/`:

- `BacktestModels.kt` — `PriceBar` (validated OHLCV), `BacktestCosts` (fee/spread/slippage), `BacktestConfig`, `StrategyIntent`, `TradingStrategy`, `BacktestTrade`, `EquityPoint`, `BacktestMetrics`, `BacktestRun`, `BenchmarkResult`, `RobustnessVerdict`, `RobustnessAssessment`, `BacktestResult`.
- `BacktestEngine.kt` — the replay loop, `MovingAverageCrossStrategy` (stateless, so it can be replayed on a separate half of the series) and `BuyAndHoldBenchmark`.
- `OverfittingScreener.kt` — the mechanical screen plus `TradingStrategyBacktester.evaluate(...)`.
- `BacktestReport.kt` — plain-text report that opens with `SIMULATION_DISCLAIMER`.

Tests: `android/app/src/test/java/com/aura/ai/trading/backtest/BacktestEngineTest.kt` (9) and `OverfittingScreenerTest.kt` (7).

### What it actually guarantees

- **No look-ahead:** a decision from the bars up to and including bar *i* fills at bar *i+1*'s **open**. A test pins the entry to the next open (102.5), not the decision close (102.0).
- **Costs on both sides:** half the quoted spread plus all slippage against the trader on entry and exit, plus the fee on each notional. Flat market + 0.1% fee on 1,000 capital loses **1.999**; 20 bps spread + 10 bps slippage with no fee loses **3.992**. A zero-cost run is labelled an upper bound in the report.
- **Realised returns:** an open position is closed at the final bar's close, and the equity curve starts at the starting capital, so drawdown is measured from inception.
- **Overfitting screens:** `INSUFFICIENT_EVIDENCE` under 12 trades (or under 3 per half); `FRAGILE` when profit exists only in the first half, when the second half returns less than half the first, when one trade is more than 60% of gross profit, or when the strategy does not beat buy-and-hold after the same costs; `CONSISTENT` only when all of those pass, and the text says that is not proof of an edge.
- **Honest reporting:** profit factor is `null` rather than infinite when there is no losing trade and prints as "not defined (no losing trade)"; percentages use `Locale.ROOT`; the report states the result is not earnings, not a live record and not a prediction.

### Verification — exact command and outcome

- `./gradlew :app:testDebugUnitTest --tests "com.aura.ai.trading.*" --offline --max-workers=1` → **BUILD SUCCESSFUL in 39s**, `EXIT=0`. Fresh XML: **9 suites / 38 tests / 0 failures / 0 errors / 0 skipped** — new `BacktestEngineTest` 9/9, new `OverfittingScreenerTest` 7/7, and the seven pre-existing Binance/spot suites (22 tests) unchanged. `compileDebugKotlin`, `compileDebugUnitTestKotlin`, `hiltJavaCompileDebugUnitTest` succeeded. Log `backups/issue21-phase7-backtest-tests.log`.
- Two earlier attempts in the same session failed and were fixed **in the tests, not the engine**: (1) `assertEquals(-1.999, netPnl)` measured `-19.99` because `BacktestConfig` defaults to 10,000 capital while the test assumed 1,000; (2) an earlier run passed only `feeRate`, so the default 2 bps spread + 5 bps slippage still applied. Both expectations now pin capital and every cost explicitly.
- **Not run / not claimed:** full module suite, `assembleDebug`/APK, GitHub CI, real-device acceptance, any live market data, any real order.

### Still unresolved

- **No historical OHLCV source exists** in the module, so a `PriceBar` series must be supplied by a caller; nothing in the UI or in `ITradingRepository` calls the backtester yet. A backtest is therefore reachable only from tests — implemented and tested, not yet usable from the app.
- No commit or push: the pre-existing ~137-entry dirty tree still prevents isolating a compiling commit (docs §5, option 1).
- PRs #18/#19/#20 still cannot be inspected locally: the `origin` remote was never fetched, so no `origin/main` exists in this checkout.
- Charter conflict: this directive states "The primary mission is financial independence", which matches the income-first ordering already in `MasterMissionPolicy` and PR #20; PR #18's longevity-first ordering conflicts with it. Confirm before merging #18.

### Next recommended task

Wire a historical-bar source and expose the harness: add an OHLCV fetch policy (public, rate-limited, no credentials) behind the existing `ITradingRepository` seam, then surface `TradingStrategyBacktester.evaluate(...)` for a chosen symbol/period. Alternative if a decision is available first: Phase 4 unified approval gateway, per docs §6.

## 2026-11-22 (session 2) — Issue #21 Phase 7b: historical market data retrieval wired to the backtest engine

- **Directive:** GitHub issue `ferreiraeshawn8209-app/aura-ai#21`. **Branch:** `directive/issue-21-canonical-mission` (same commit as `codex/aura-original`; all Issue #21 work is uncommitted). **No commit, no push, no merge, no deploy, no APK built or installed, no device test, no live or real-money trading.**
- **Why:** the backtest engine added in the previous session could not be reached from the app because the module had no historical price source. The directive's 24–25 November milestone names "implement market data retrieval" explicitly.

### What changed

New:

- `android/app/src/main/java/com/aura/ai/trading/data/repository/BinanceHistoricalPriceRepository.kt` — credential-free `/api/v3/klines` retrieval from `https://data-api.binance.vision` (the same public host the trading screen already uses for tickers), 15 s per-call timeout, cancellation-aware, and `Result`-returning. Also holds `HistoricalInterval` (15m/1h/4h/1d), `BinanceSymbolPolicy` and `BinanceKlinesPolicy` (limit 4–1000, exchange error extraction) and `BinanceKlinesParser`.
- `android/app/src/main/java/com/aura/ai/trading/backtest/TradingBacktestService.kt` — `BacktestRequest` + the single app-facing seam that turns a symbol into a `BacktestResult` (fetch candles → validate length against the moving-average period → `TradingStrategyBacktester.evaluate`).

Changed:

- `BinanceDemoTradingRepository.kt` — `normalizeSymbol` now delegates to the shared `BinanceSymbolPolicy` (identical regex and message, no behaviour change), and the file-level `Call.executeCancellable()` became `internal` so the new repository reuses it instead of copying the cancellation logic.
- `docs/ISSUE_21_AUDIT_AND_PLAN.md`, `PROJECT_STATUS.md`, `NEXT_AI_HANDOVER.md`, this file.

### Design decisions

- **No credentials, ever.** Klines are a public read-only endpoint; the repository reads no `SecureStorage` secret, sends no `X-MBX-APIKEY`/`Authorization` header, and cannot place an order. A test asserts both headers are absent and that `api.binance.com` is never contacted.
- **The parser uses kotlinx.serialization, not `org.json`.** The first implementation used `org.json` and all 11 new tests failed with "Method put in org.json.JSONArray not mocked": `org.json` is an Android stub with no JVM implementation, so that parser could never have been unit-tested. The parser was rewritten on the same `Json` the rest of the module uses. This is a real defect avoided, not a test workaround — the parser now has 7 tests, including malformed-payload paths.
- **Validation is fail-closed.** Out-of-order candles, incomplete rows, non-positive prices, a non-positive open time, an empty series, an invalid symbol and a limit below 4 (the minimum the split-sample screen can compare) all return a failure with a specific message instead of a partial series.
- **The final bar may still be forming.** Binance returns candles up to the present, so the repository documents that it does not drop or guess the last bar; a caller that needs only closed bars must drop it. Not done yet — recorded as a limitation rather than papered over.
- **Length is checked against the rule.** `TradingBacktestService` rejects a series that cannot evaluate the requested moving average with a message that says what to change, rather than returning a zero-trade result that looks like a finding.

### Verification — exact command and outcome

- `./gradlew :app:testDebugUnitTest --tests "com.aura.ai.trading.*" --offline --max-workers=1` → **BUILD SUCCESSFUL in 1m 2s**, `EXIT=0`. Fresh XML: **11 suites / 49 tests / 0 failures / 0 errors / 0 skipped**. New this session: `BinanceHistoricalPriceRepositoryTest` 7/7 and `TradingBacktestServiceTest` 4/4; previous 38 tests unchanged. Log `backups/issue21-phase7b-kline-tests.log`.
- **Live endpoint check (read-only GET, no credentials):** `curl "https://data-api.binance.vision/api/v3/klines?symbol=BTCUSDT&interval=1h&limit=5"` → **HTTP 200, 908 bytes**, 5 rows of the documented 12-field shape (`openTime` numeric, OHLCV as strings). This confirms the real payload matches the parser's contract; it is *not* an app run and no order was placed.
- One build failure was fixed on the way: `DEFAULT_LIMIT` was referenced from the repository's own companion instead of `BinanceKlinesPolicy` (`Unresolved reference`).
- **Not run / not claimed:** full module suite, `assembleDebug`/APK, GitHub CI, real-device acceptance, no UI screen calls the service yet, no real-money or demo order was placed.

### Still unresolved

- **No UI or repository entry point.** `TradingBacktestService` exists and is injectable but nothing on the Trading screen calls it, so a backtest is still reachable only from tests.
- Nothing committed or pushed; the ~137-entry dirty tree still prevents isolating a compiling commit (docs §5, option 1).
- PRs #18/#19/#20 still cannot be inspected: `origin` has never been fetched, so no `origin/main` exists here.

### Next recommended task

Expose the service on the Trading screen: a symbol + interval + bar-count control, a "Run backtest" action with the honest disclaimer shown before the numbers, and the rendered report. Then run `assembleDebug` and get owner approval for that exact APK hash before any device check.

## 2026-11-22 (session 2, part 3) — backtest reachable from the Trading screen

- **Branch:** `directive/issue-21-canonical-mission`. **No commit, no push, no APK, no device test, no order of any kind (demo or live).**
- **Why:** the engine and the candle retrieval were both tested but nothing in the app called them, so the feature was only usable from tests.

### What changed

- `ui/trading/TradingViewModel.kt` — injects `TradingBacktestService`; new state `backtestInterval`, `backtestRunning`, `backtestMessage`, `backtestReport`; new `setBacktestInterval(...)` and `runBacktest()`. `runBacktest` validates the symbol with the same regex the rest of the screen uses, sets a running message, calls `summarize(symbol, interval)`, and shows either the rendered report plus a "not earnings" line or the failure message.
- `ui/trading/TradingScreen.kt` — a "Backtest · simulated only" card after the Market card: the disclaimer in plain words, 15m/1h/4h/1d selector, a `Run backtest on <SYMBOL>` button that disables while running, the status line, and the full rendered report.
- `trading/backtest/TradingBacktestService.kt` — new public `BacktestSummary` (symbol, bar count, trade count, robustness verdict, report text) and public `summarize(symbol, interval)`. `run(BacktestRequest)` stays `internal` and still returns the internal `BacktestResult`, so the engine types stay off the UI boundary. The class and `BinanceHistoricalPriceRepository` became public **only** to satisfy Kotlin's "public API exposes internal type" rule at the injection point; their internals (`fetchBars`, `BacktestRequest`, `BacktestResult`, every model) are unchanged.
- `HistoricalInterval` became a public enum for the same reason — `TradingUiState` exposes it.

### Verification

- `./gradlew :app:compileDebugKotlin --offline --max-workers=1` → **BUILD SUCCESSFUL in 29s**, `EXIT=0` (log `backups/issue21-phase7c-ui-compile.log`). The first attempt failed with `'public' function exposes its 'internal' parameter type 'TradingBacktestService'` at `TradingViewModel.kt:60` — fixed with the facade above, not by widening the engine.
- `./gradlew :app:testDebugUnitTest --tests "com.aura.ai.trading.*" --offline --max-workers=1` → **BUILD SUCCESSFUL in 57s**, `EXIT=0`, **11 suites / 49 tests / 0 failures / 0 errors / 0 skipped** (log `backups/issue21-phase7c-ui-tests.log`).
- **Not verified:** the card as rendered. There is no Robolectric and no local Compose harness in this project (`ui-test-junit4` is `androidTestImplementation`), no APK was built, and no device is attached — so the layout, the button states and the long report text are unviewed. `assembleDebug` was not run.

### Next recommended task

Build the debug APK, have the owner approve that exact SHA-256, install it, and read the card with `uiautomator dump` while running a real backtest on BTCUSDT/1h. Then start Phase 6 (income opportunity workflow), which is the directive's next unfilled milestone.

## 2026-11-21 — debug APK built for the backtest UI (not installed)

- **Branch:** `directive/issue-21-canonical-mission`. **No commit, no push, no merge, no deploy, no install, no device test.**
- **Why:** the backtest card added in the previous session had only ever been compiled, never carried in an installable build, so a device acceptance pass could not start.

### Command and outcome

- `./gradlew :app:assembleDebug --offline --max-workers=1 --console=plain` → **BUILD SUCCESSFUL in 4m 56s**, `EXIT=0`, 42 actionable tasks (4 executed, 38 up-to-date). Log `backups/assemble-debug.log`. `compileDebugKotlin`, KSP/Hilt processing, dex merge, `packageDebug` and `validateSigningDebug` all succeeded in this run.
- **Artifact:** `android/app/build/outputs/apk/debug/app-debug.apk`, **105,912,794 bytes** (≈101 MiB), built 2026-11-21 13:49.
- **SHA-256:** `c1ded21a5692655e28ac20734be296dfb23d6bdde81a4b41b901427013a8c2f1`. **Not yet approved by the owner, so it has not been installed.**
- **Signature:** `apksigner verify --print-certs` passes. Signer #1 DN `C=US, O=Android, CN=Android Debug`, certificate SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`. The build selects the `auraLocalDebug` config because `.android-aura-userhome/debug.keystore` exists, so a later `adb install -r` can update the existing install instead of forcing a data wipe.
- **Not verified:** anything on a device — the app was not launched, the Trading screen was not opened, the backtest card was not rendered, and no backtest was run in the app. No test suite was run in this session (only the build), so the previously verified 11 suites / 49 trading tests still stand at their last run.

### Next recommended task

Owner approval for the SHA-256 above, then `adb install -r`, open Trading, run a real BTCUSDT/1h backtest and read the card via `uiautomator dump`. After that, Phase 6 (income opportunity workflow).

## 2026-11-21 (later) — approved APK installed; real backtest run on the Honor

- **Approval used:** owner approved SHA-256 `c1ded21a5692655e28ac20734be296dfb23d6bdde81a4b41b901427013a8c2f1` for `android/app/build/outputs/apk/debug/app-debug.apk`.
- **Pre-install hash check:** `sha256sum` on the local file returned exactly `c1ded21a…013a8c2f1` — the file, not just the reported number, matches the approved digest.
- **Reachability:** the previous address `192.168.8.17:44343` timed out (10060), but mDNS discovery listed the Honor at **192.168.8.6:44769** and it appeared in `adb devices -l` as `CRT-NX1` (`HNCRT-M2`).
- **Install:** `adb install -r` → `Performing Streamed Install / Success`, exit 0. `dumpsys package com.aura.ai.debug`: versionName 1.0.0, versionCode 1, **`firstInstallTime` unchanged (2026-10-30 01:25:43)**, `lastUpdateTime` 2026-11-21 17:28:19 — the update kept the existing app data.
- **Launch:** `monkey -p com.aura.ai.debug -c android.intent.category.LAUNCHER 1`; the Chat screen came up and the header rendered `Aura AI` plus the provider line `LM Studio · qwen/qwen3.5-2b`, so the earlier app-bar fix is confirmed on-device.
- **Trading tab:** the card renders with the heading `Backtest · simulated only` and the full plain-language disclaimer ("Replays a 10/30 moving-average rule … not a prediction."). `1h` is the default interval (`HistoricalInterval.H1`); it was tapped explicitly and then `Run backtest on BTCUSDT` was tapped.
- **Device result (real network call, BTCUSDT, 500 hourly bars):** `Simulated backtest over 500 bars · 9 closed trade(s) · INSUFFICIENT_EVIDENCE · not earnings.` The report below it read, verbatim: SIMULATED RESULT … Strategy: SMA cross 10/30 / Bars: 500 / Costs per side: 0.06% spread/slippage, 0.10% fee on notional / **Total return: -14.82%** (starting capital 10000.00) / **Buy and hold: -22.99%** with the same costs and period / Max drawdown: 17.85% (buy and hold 30.89%) / Closed trades: 9 / Win rate: 0.00% / Profit factor: 0.00 / Average trade: -164.71 / First half: -6.90% over 4 trade(s) / Second half: -7.87% over 4 trade(s) / Robustness: INSUFFICIENT_EVIDENCE — "Only 9 closed trade(s); at least 12 are needed before a return figure means anything." No order was placed; the card states the result is simulated and not earnings.
- **Defect found on device:** the interval row exposes only `15m`, `1h` and `4h`. The fourth enum value (`HistoricalInterval.D1`, code `1d`) is **absent from both the rendered screen and the uiautomator tree** at 411 dp width, so daily backtests cannot be selected. `TradingScreen.kt` puts all four `Button`/`OutlinedButton`s in a plain `Row` with no wrapping or scrolling, so the last chip is cut off. Needs a horizontally scrollable row or a wrapped/flow layout.
- **Tooling note:** `android/app/build/acceptance/ui.sh texts` crashed with `UnicodeEncodeError: 'charmap' codec can't encode character '\u202a'` on one dump (Windows cp1252 console). Taps still worked; the helper prints text through a cp1252 stdout. Its Python should force UTF-8 output.
- **Artifacts:** `android/app/build/acceptance/ui-backtest-2026-11-21.xml` (the full accessibility dump of the rendered report).
- **Not verified / still open:** the `1d` interval (unreachable), a screenshot of the card, behaviour while `backtestRunning` (the "Running…" state) since the request completed before a dump was taken, any demo-order or live-trading flow, and the full test suite (no tests were re-run in this device pass; the last verified trading run remains 11 suites / 49 tests). Nothing committed or pushed; branch still `directive/issue-21-canonical-mission` at `471ef9d` with the Issue #21 work uncommitted.

## 2026-11-21 — Issue #21 Phase 6: income opportunity evaluation policy + tests

- **Where it belongs:** Phase 6 is the income milestone, and `MasterMissionPolicy` already ranks income first (rank 1, `CRITICAL`, "Research one legitimate, lawful income opportunity and document risks, costs, and evidence"). PR #20 makes the same ordering immutable; this work adds no competing priority, it supplies the structured object that ordering needs. It does **not** touch trading, spending or any revenue path.
- **Increment:** new `android/app/src/main/java/com/aura/ai/finance/income/IncomeOpportunityPolicy.kt` — the audit's Phase 6 deliverable ("opportunity evaluation with lawful-requirements, cost and risk fields") as a pure, deterministic policy. Models: `IncomeOpportunity`, `IncomeCost`, `IncomeRisk`/`RiskSeverity`, `IncomeEvidence`/`IncomeEvidenceKind`, `IncomeAssessment`, `IncomeVerdict`. All `internal`; no network, credential, database, payment or spend path exists in it.
- **Verdict order (fixed, tested):** `BLOCKED` (unnamed, broken currency, negative cost, no lawful requirement, or a prohibited "guaranteed/risk-free" claim) → `NEEDS_BUDGET` (no budget approved, or total cash cost above the approved budget) → `INSUFFICIENT_EVIDENCE` (no verified demand evidence) → `HIGH_RISK` (any unresolved high-severity risk) → `WORTH_TESTING`.
- **Honesty rules:** a caller-supplied monthly figure is printed as an "unverified estimate", is labelled "not earnings", and never affects the verdict; the report opens with "No revenue has been earned and no money has been spent"; when no figure is supplied it says none is assumed instead of inventing one. `WORTH_TESTING` still states the test needs owner approval before any spend.
- **Tests:** new `android/app/src/test/java/com/aura/ai/finance/income/IncomeOpportunityPolicyTest.kt` (13).
- **Verification:** `./gradlew :app:testDebugUnitTest --tests "com.aura.ai.finance.*" --offline --max-workers=1` → **BUILD SUCCESSFUL in 14m 10s**, `EXIT=0`; fresh JUnit XML **1 suite / 13 tests / 0 failures / 0 errors / 0 skipped** (`backups/issue21-phase6-income-tests.log`).
- **Not verified / not done:** the policy is **not called by any screen, service or mission cycle yet** — there is no income-opportunity UI, no persistence of opportunities (no Room schema change was made), no market or customer data, no spend, and therefore **no revenue, customers or product**. The full module suite was not run in this session (only the `com.aura.ai.finance.*` filter). Nothing committed or pushed.
- **Next:** surface `IncomeOpportunityPolicy` on the Finance screen (or in the income objective) so an owner can enter an idea and read the verdict, then store the chosen test as a bounded mission objective — still with no spend path.

## 2026-11-21 — Issue #21 Phase 6 fix: prohibited-claim scan narrowed to the idea's own claim

- **Defect:** the prohibited-claim scan ran over the concatenation of the name, lawful requirements, risk descriptions and evidence sources, with no negation handling. An honest idea was therefore blocked by its own documentation — `"Avoid guaranteed-return schemes and never advertise the work as risk-free."` as a lawful requirement, `"Income is not guaranteed"` as a risk, or `"refused a guaranteed-return offer"` as evidence all matched `guaranteed`/`risk-free`.
- **Fix:** the scan now reads **only `IncomeOpportunity.name`**, the one field that states the idea's own outcome claim; lawful requirements, costs, risks and evidence are documentation *about* the idea, not promises, and are no longer scanned. The name check is also negation-aware: a phrase preceded in the same clause by `no`, `not`, `never`, `without`, `avoid`, `can't`, `cannot`, `refuse`, `non…` and similar claims the opposite and is allowed. Clauses break on `, ; . : ( ) — – ! ?` and newlines, so `"Repair notes, guaranteed income"` still blocks while `"Repair notes (no guaranteed income)"` does not.
- **Tests added (6, total 19):** honest lawful requirement, honest risk text, honest evidence text, negated name, contraction negation (`"don't promise guaranteed income"`), and a non-negated claim in a later clause of the name still blocking.
- **Not changed:** the verdict ordering, cost/budget arithmetic, evidence and risk rules, the report text and the no-revenue disclaimer. Still a pure policy: no network, no spend, no persistence, and it is not called by any screen, service or mission cycle.
- **Verification:** `./gradlew :app:testDebugUnitTest --tests "com.aura.ai.finance.*" --offline --max-workers=1` → **BUILD SUCCESSFUL in 10m 55s**, `EXIT=0`; fresh JUnit XML **1 suite / 19 tests / 0 failures / 0 errors / 0 skipped** (`backups/issue21-phase6-income-negation-tests.log`). Two runs were needed: the first (2m 5s, 18/18) passed, then a review follow-up made the negation tokenizer keep apostrophes so contractions like `don't` can match, and the suite was re-run to 19/19.
- **Not verified / not done:** no APK rebuild, no install, no device test, no CI, and the full module suite was not run — only the `com.aura.ai.finance.*` filter. Nothing committed or pushed.

## 2026-11-22 — Issue #21 Phase 6 review: simpler model, no revenue field, honest report wording

- **Scope:** review only — did not add features, did not touch trading, missions, the database or any spend path. Branch `directive/issue-21-canonical-mission`, nothing committed or pushed.
- **Cut 1 — `IncomeOpportunity.monthlyRevenueEstimate` removed.** It was a caller-supplied guess that never affected the verdict, so the model now holds **no revenue, profit or income figure at all**. The report cannot show a projection even by accident; it states "No revenue has been earned and no money has been spent." and nothing else numeric about income. Two honesty tests about labelling an estimate were replaced by one test that the report contains no estimate/profit/expected-income figure.
- **Cut 2 — `IncomeEvidenceKind` reduced from `DEMAND, PRICE, EFFORT, LEGAL, DELIVERY` to `DEMAND, PRICE`.** Only `DEMAND` affects the verdict and `PRICE` is the other payment signal; `EFFORT`, `LEGAL` and `DELIVERY` had no reader and no writer, and lawful requirements/risks already have their own fields.
- **Cut 3 — dead report branch and awkward wording.** `render` no longer takes or prints an estimate; the "against an approved budget of none approved" fragment became "— approved budget: none."; an empty lawful list prints "none documented" instead of a bare label; a negative approved budget now says it is not a real budget instead of claiming a cost "exceeds" it; the prohibited-claim reason says "The name asserts …" since only the name is scanned.
- **Fix — `IncomeCost.label` is now load-bearing.** Labels were never printed, so the report's total could not be checked by hand. The report now adds a `Cost items:` line (`Domain 50.00 ZAR (one-off); Support plan 300.00 ZAR (recurring)`) whenever costs exist, and the cash line leads with the total.
- **Also fixed:** lawful requirements are trimmed once and the trimmed list is what the report prints, so validation and output agree; the negation word splitter is a single compiled `Regex` instead of one per call.
- **Kept on purpose:** all five verdicts and their order (`BLOCKED` → `NEEDS_BUDGET` → `INSUFFICIENT_EVIDENCE` → `HIGH_RISK` → `WORTH_TESTING`), `RiskSeverity` with LOW/MEDIUM/HIGH, name-only negation-aware claim scan, currency/negative-cost validity checks, `reasons` alongside `report` for structured callers, and every honesty sentence.
- **Tests:** `IncomeOpportunityPolicyTest` now has **20** (was 19). Removed: the two revenue-estimate tests. Added: "report carries no revenue or earnings figure", "cost items are itemised so the total can be checked", "a negative approved budget is not a budget".
- **Verification:** `./gradlew :app:testDebugUnitTest --tests "com.aura.ai.finance.*" --offline --max-workers=1` → **BUILD SUCCESSFUL in 8m 1s**, `EXIT=0`; fresh JUnit XML **1 suite / 20 tests / 0 failures / 0 errors / 0 skipped** (`backups/issue21-phase6-income-review-tests.log`).
- **Not verified / not done:** no APK rebuild, no install, no device test, no CI, and the full module suite was not run — only the `com.aura.ai.finance.*` filter. The policy is still not called by any screen, service or mission cycle, and there is no revenue, customer, product or spend path.
- **Next:** surface the policy on the Finance screen or income objective, and decide whether the trading interval row fix or Phase 4 (approval gateway) comes first.

## 2026-11-22 — Issue #21 build recovery: one-line import fix, finance suite green

- **Change (only code change this session):** `android/app/src/main/java/com/aura/ai/ui/finance/SurplusIncomeEvaluatorSection.kt` line 31 — import corrected from `com.aura.ai.finance.income.SurplusIncomeState` to `com.aura.ai.ui.finance.SurplusIncomeState`. `SurplusIncomeState` is declared in `FinanceViewModel.kt` in the `ui.finance` package; the wrong package path was the sole cause of `Unresolved reference 'SurplusIncomeState'`. Nothing else was edited.
- **`:app:compileDebugKotlin`** → BUILD SUCCESSFUL in 2m 28s, EXIT=0 (`backups/issue21-compile-1.log`). Warnings only: deprecated `Locale(String, String)` constructors in `FinanceScreen.kt` (pre-existing), Kotlin language 1.9 deprecation, and the KT-73255 annotation-target notice on the `@ApplicationContext` parameter.
- **`:app:testDebugUnitTest --tests "com.aura.ai.finance.*"`** → BUILD SUCCESSFUL in 2m 40s, EXIT=0; fresh JUnit XML: `IncomeOpportunityPolicyTest` 23 tests / 0 failures / 0 errors / 0 skipped, `SurplusIncomeIntakeTest` 14 tests / 0 failures / 0 errors / 0 skipped — **2 suites / 37 tests / 0 failures** (`backups/issue21-finance-tests.log`).
- **`:app:assembleDebug`** → BUILD SUCCESSFUL in 2m 11s, EXIT=0 (`backups/issue21-assemble-debug.log`). Artifact `android/app/build/outputs/apk/debug/app-debug.apk`, 106,060,135 bytes, built 2026-11-22 14:07, SHA-256 `d433c185f855beed00117145e7e11d5d9ed1ed356a0dd2f2a4cf5256dcc52963`. **Not installed** — owner approval for this exact digest was not requested or given; the phone still runs the 2026-11-21 build (`lastUpdateTime` 2026-11-21 17:28:19).
- **Still not verified:** no device acceptance for the evaluator — the form, the verdict card, the disclaimer position and the in-memory-only behaviour have never been rendered on hardware, and no Compose UI test infrastructure exists in this module. Trading suites (`com.aura.ai.trading.*`) were not re-run; their last recorded result remains 11 suites / 49 tests.
- **Branch:** `directive/issue-21-canonical-mission` at `471ef9d`, working tree 150 entries (66 untracked, 84 modified). Nothing committed, stashed, fetched or pushed.

## 2026-11-22 — Surplus Income evaluator review pass (no new features)

- **Removed** the redundant same-package import `com.aura.ai.ui.finance.SurplusIncomeState` from `SurplusIncomeEvaluatorSection.kt`. The composable is already in `com.aura.ai.ui.finance`, so the import was noise and was the line that previously pointed at the wrong package.
- **Simplified** `SurplusIncomeForm.isBlank`: it was a hand-written conjunction over 12 fields, which silently ignored `riskSeverity`, `demandVerified` and `marketResearchVerified` and had to be edited whenever a field was added. It is now `this == SurplusIncomeForm()`. This also fixes the Clear button staying disabled after only ticking a confirmation box or changing severity.
- **Honesty fix in the verdict card:** the cost line used to print "0.00 ZAR one-off, 0.00 ZAR recurring" when both cost fields were left blank, which reads like a verified zero cash cost. It now says "Costs: none supplied. A blank cost field is not a verified zero…" in that case, and "Costs from your entries, summed by the policy: …" when amounts were entered. The previous "Policy-checked costs" wording implied the policy had checked the amounts; it only sums them.
- **Kept deliberately:** `SurplusIncomeFigures.currency` (used for formatting and matches `IncomeOpportunity.currency`), the receiver-lambda `update { copy(...) }` helper (concise, no unnecessary branches), and the read-only `Result`/`error` path in the ViewModel.
- **Verified labels:** the disclaimer card still renders above the verdict, the reasons, the figures and the full report, and its text matches `SURPLUS_INCOME_DISCLAIMER` exactly (guarded by `the_required_disclaimer_is_exactly_the_approved_wording`). "Your estimates, unverified" and "Verified evidence: X of Y item(s) you ticked as confirmed" match the policy: `verifiedEvidence` counts DEMAND and PRICE items with `verified = true` and a non-blank source, which is exactly the two groups the form ticks.
- **Tests:** `:app:testDebugUnitTest --tests "com.aura.ai.finance.*"` → BUILD SUCCESSFUL in 1m 58s, EXIT=0; `IncomeOpportunityPolicyTest` 23 and `SurplusIncomeIntakeTest` 15 tests, 0 failures / 0 errors / 0 skipped = **2 suites / 38 tests** (`backups/issue21-finance-review-tests.log`). The new test `a_form_is_only_blank_until_anything_at_all_changes` covers the `isBlank` change. `:app:compileDebugKotlin` ran inside that task and succeeded, so the UI edit compiles; no APK was built and nothing was installed.
- **Known, not changed:** `SurplusIncomeIntake.amount` strips every comma, so a decimal comma ("12,50") is read as 1250.00 instead of being rejected. That can inflate a displayed estimate 100×. It needs a decision (reject decimal commas, or treat `,\d{3}` as thousands only) before the evaluator is treated as usable on the device.

## 2026-11-22 — Approved-digest install attempted; blocked, device offline to ADB

- Owner approved debug APK SHA-256 `d433c185f855beed00117145e7e11d5d9ed1ed356a0dd2f2a4cf5256dcc52963`. The file on disk was re-hashed before use and still matches exactly (106,060,135 bytes, 2026-11-22 14:07:06). **Nothing was installed.**
- **Blocker:** the Honor CRT-NX1 dropped off ADB between sessions. `adb devices` shows no USB device and no mDNS service; `adb reconnect`, `adb kill-server/start-server` and `adb mdns services` all return empty; the last known wireless address 192.168.8.6 does not answer ping (100% loss) and `adb connect` to it on 44769 and 5555 produced no device. The handset needs its wireless-debugging pair/port re-enabled (or a USB cable) before any install or uiautomator work.
- **Ordering issue found while preparing the install:** the approved digest was built at 14:07:06, before the review edits to `SurplusIncomeEvaluatorSection.kt` and `SurplusIncomeIntake.kt` at 16:00:14–16:00:15. Installing this digest therefore demonstrates the pre-review evaluator: the verdict card would print the old "Policy-checked costs: 0.00 ZAR one-off, 0.00 ZAR recurring" wording for blank cost fields, and the Clear button would still ignore a checkbox-only edit. The disclaimer, verdict, reasons and evidence counting are unchanged by the review and would be shown correctly.
- **Next step:** owner reconnects the handset; then either (a) install the approved digest as-is, accepting that it verifies the pre-review UI text, or (b) build a new APK from current source and approve its new digest, which verifies what the tree actually contains. No build was made for the latter.

## 2026-11-22 — WORTH_TESTING promoted into the income mission objective

Wiring only: reuses `AutonomousMissionRepository` and the existing `autonomous_objectives` table. **No entity, DAO, schema, migration or Room version change.**

**New files**
- `android/app/src/main/java/com/aura/ai/autonomy/IncomeObjectivePolicy.kt` — pure gate. Returns a `MasterMissionPolicy.Seed` only when `IncomeVerdict.WORTH_TESTING`; returns null for BLOCKED, NEEDS_BUDGET, INSUFFICIENT_EVIDENCE, HIGH_RISK, a blank name, or a name with no usable key characters. Category `INCOME`, priority `HIGH`, `requiresApproval` forced true, key `income-idea:<slug of name>` (stable across case/whitespace, so re-promoting cannot duplicate). Title is capped at 240 chars, truncates the name to 60 and the stated budget to 24 before assembly so the "Owner approval required before any spend." clause always survives.
- `android/app/src/test/java/com/aura/ai/autonomy/IncomeObjectivePolicyTest.kt` — 6 tests, driven through the real `SurplusIncomeIntake` and `IncomeOpportunityPolicy` rather than fakes.

**Changed files**
- `AutonomousMissionRepository.kt` — added `queueOwnerObjective(seed): Boolean`. Inserts with the existing unique `sourceKey` (`insertObjective` is `OnConflictStrategy.IGNORE`, so a repeat returns -1 and the method returns false), forces `requiresOwnerApproval = true` regardless of the seed, then sets `nextObjective` to "Awaiting owner approval: …". Approval-required rows are excluded by both `AutonomousMissionDao.eligibleObjectives()` (`requiresOwnerApproval = 0`) and `ObjectiveSelectionPolicy.selectNext`, so the scheduler cannot pick the objective up on its own. Also neutralised the bulk approval message from "Waiting for the owner to approve build and test work." to "Waiting for the owner to approve this objective before it runs." because the sweep now also covers income objectives.
- `FinanceViewModel.kt` — third constructor dependency `AutonomousMissionRepository`; `SurplusIncomeState.objectiveMessage`; `promoteSurplus()` reads the current review, asks `IncomeObjectivePolicy`, and reports either "Queued as one mission objective awaiting your approval. Nothing was spent, started or executed." or "already in the mission queue". `updateSurplusForm`/`clearSurplus` clear the message with the review.
- `SurplusIncomeEvaluatorSection.kt` — new `onPromote` parameter; an "Add as mission objective" button plus one explanatory line, rendered **only** for `WORTH_TESTING`, and the outcome message under the card.
- `FinanceScreen.kt` — passes `viewModel::promoteSurplus`.

**Verified (automated)**
- `:app:testDebugUnitTest --tests "com.aura.ai.finance.*" --tests "com.aura.ai.autonomy.*"` → BUILD SUCCESSFUL, EXIT=0 (`backups/issue21-income-objective-tests-2.log`). 7 suites / **68 tests / 0 failures / 0 errors / 0 skipped**: `IncomeObjectivePolicyTest` 6, `MasterMissionPolicyTest` 11, `ObjectiveSelectionPolicyTest` 3, `SelfDevelopmentPolicyTest` 5, `SelfDevelopmentWorkspaceTest` 5, `IncomeOpportunityPolicyTest` 23, `SurplusIncomeIntakeTest` 15. An earlier run failed on a test-only JUnit 4 misuse (`assertNotNull(x)!!`, since `org.junit.Assert` returns Unit); fixed with `requireNotNull`. No production assertion was weakened.
- `:app:compileDebugKotlin` compiled the new main sources successfully in the first run (log errors were confined to the test file); the second run reported it UP-TO-DATE, and Hilt's collect/aggregate/JavaCompile tasks completed, so the new ViewModel dependency resolves in the generated graph.

**Unverified**
- No test exercises `queueOwnerObjective` itself: there is no Room/Robolectric harness in this module and no in-memory DB test source. The insert, the `-1` dedupe return and the `nextObjective` update are compile-verified only. The DAO contract (`OnConflictStrategy.IGNORE` returning -1 on the unique `sourceKey` index) is relied on from Room's documented behaviour, not observed.
- No instrumentation check that the button appears, that the dashboard shows the objective, or that an approved INCOME objective stays inert. No APK was built and nothing was installed; the handset was still absent from ADB.
- Hilt dependency resolution is verified statically by codegen only, never by running the app.

## 2026-11-22 — First Compose UI test harness (Robolectric), disclaimer-above-verdict proven by layout

**Correction to earlier entries:** every earlier line in this file saying "there is no Robolectric and no local Compose harness / `ui-test-junit4` is `androidTestImplementation`, so it needs a device" is now out of date. A JVM Compose harness exists as of this entry.

**Dependencies added (all test-scoped; no runtime, version or AGP change)**
- `android/app/build.gradle.kts`: `testOptions { unitTests { isIncludeAndroidResources = true } }` — required so Robolectric gets the merged manifest (including `ui-test-manifest`'s `ComponentActivity`, already a `debugImplementation`) and resources for the composition.
- `testImplementation("org.robolectric:robolectric:4.18.1")` — new download; was not in the Gradle cache.
- `testImplementation("androidx.test.ext:junit:1.2.1")` — version was already used for `androidTest`, so no version drift.
- `testImplementation(platform(libs.androidx.compose.bom))` + `testImplementation("androidx.compose.ui:ui-test-junit4")` — the artifacts were already in the cache from `androidTestImplementation`; the BOM is the existing `2024.12.01`.
- No new plugin, no `android.newDsl` flag, no schema or app dependency changed. AGP 9.4.1 emits pre-existing deprecation warnings for the `android {}` DSL and `kotlinOptions`; untouched.

**New test** `android/app/src/test/java/com/aura/ai/ui/finance/SurplusIncomeEvaluatorSectionTest.kt`
- `@RunWith(AndroidJUnit4::class)`, `@Config(sdk = [34], qualifiers = "w411dp-h891dp")`, `createComposeRule()`.
- Renders the real `SurplusIncomeEvaluatorSection` inside a `verticalScroll` column (the real screen is a `LazyColumn`), with `onAssess` running the real `SurplusIncomeIntake.review`. It does not instantiate `FinanceViewModel`, so the ViewModel/DI path is still not covered.
- Clicks "Assess Opportunity", asserts the resulting verdict is `WORTH_TESTING`, scrolls to and displays both the exact `SURPLUS_INCOME_DISCLAIMER` text and `Verdict: WORTH_TESTING`, then compares `boundsInRoot.top` of the two nodes and asserts the disclaimer is strictly above the verdict. The ordering assertion fails if the card were moved below the verdict.

**Results (actual)**
- `:app:testDebugUnitTest --tests "com.aura.ai.ui.finance.*"` → **BUILD SUCCESSFUL in 7m, EXIT=0**; `TEST-com.aura.ai.ui.finance.SurplusIncomeEvaluatorSectionTest.xml` = **1 test, 0 failures, 0 errors, 0 skipped, testcase time 10.136 s** (suite wall time 388 s, almost entirely Robolectric's first-run android-all download and sandbox start). Log: `backups/issue21-compose-ui-harness-2.log`.
- Regression check after changing `testOptions` for the whole module: `--tests "com.aura.ai.finance.*" --tests "com.aura.ai.autonomy.*"` → BUILD SUCCESSFUL in 8s, EXIT=0, **68 tests / 0 failures** unchanged across 7 suites (`backups/issue21-compose-harness-regression.log`).
- One failed attempt first: compile error `Unresolved reference 'fetchSemanticsNode'` because I imported a member function as if it were an extension. Import removed; no test logic changed (`backups/issue21-compose-ui-harness.log`).

**Still unverified:** the real `FinanceScreen`/`LazyColumn` composition, the ViewModel state transitions, the mission-objective button path (the test passes `onPromote = {}`), and anything on the handset — no APK was built and the Honor was still absent from ADB. Robolectric renders with its own layout engine, so this proves node order and visibility, not pixels on the phone.

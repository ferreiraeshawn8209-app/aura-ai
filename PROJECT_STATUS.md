**Where this build stands — 2026-12-10 (recovery commit reviewed and tightened).**

- **Fixed after review of `c1b33ca`:** a provider failure now closes the run as `FAILED` instead of
  leaving it `RUNNING`; a step that was running when the app died is reported and not repeated
  (`recordStepStart` + `interruptedStepIndex`); only one row can be `RUNNING`, because `start`
  retires older rows before it inserts; a stopped or discarded row now gets `finishedAt`, so
  retention can delete it.
- **Simplified:** one `retire(taskId, status)` replaces `cancel`/`discard`, `retire`/`retireRunning`
  replace the two old update queries, and the unused conversation-context and success-criteria
  fields, the unused DAO query, the dead `AgentException` and the doubled step count are gone.
- **Unit tested:** `RoomTaskCheckpointStoreTest` 9, `TaskCheckpointTest` 7,
  `AgentOrchestratorResumeTest` 5, `ChatViewModelTest` 24 — 45 tests, 0 failures.
- **Not verified:** no APK built or installed for this review and no device test repeated; the
  phone could not be driven at the time.


**Where this build stands — 2026-12-10 (planner prompt fixed, device re-test blocked).**

- **Cause found:** the plan request was rejected with HTTP 413, not slow. The app's saved chat read
  `Request too large for model qwen/qwen3.8-27b ... on input tokens per minute (ITPM): Limit 7000,
  Requested 7061`. Groq's free tier allows 7000 input tokens per request for that model, so the
  plan phase failed every time and no `task_history` row was written.
- **Fixed:** the plan routing rules were cut from 11.8k to 6.2k characters with every safety line
  kept, each tool catalog description is now cut at 130 characters, and a 413 now says the request
  is over the model's limit instead of printing the provider JSON.
- **Unit tested:** `PlanPromptBudgetTest` (2), `AgentPromptsTest` (6), `CloudChatRepositoryTest`
  (9) — 17 tests, 0 failures.
- **Installed:** `app-debug.apk`, 106,374,900 bytes, 2026-12-10 06:50, SHA-256
  `3ea5eaafbf63949b2cecf1af3d54700832b317dc4dc7d321c7770c4a79c399`; `adb install -r` succeeded and
  kept the app data.
- **Device re-test BLOCKED:** the phone now shows Aura in forced landscape, and no injected tap
  lands (key events still work), so no task could be started. The interruption, Resume and Discard
  test is still owed and needs the phone in its normal portrait view.
- **Not verified:** that the trimmed prompt returns a plan over the network, and all of the resume
  behaviour that depends on it.


**Where this build stands — 2026-12-10 (device validation of the recovery build).**

- **Installed:** `app-debug.apk`, 106,050,921 bytes, 2026-12-10 04:34:37, SHA-256
  `9f882069ea69c9dc4774a97225ce1929dba46b586bcf89b0f363c5e64181c049`. `adb install -r` succeeded
  and kept the app data (`firstInstallTime` unchanged). App data was backed up first to
  `/tmp/aura-backup-20261210/`.
- **Unit tested:** the three recovery suites passed again — 3 + 6 + 6 = 15 tests, 0 failures. The
  full module run of the same day: 239 suites / 1256 tests / 0 failures / 2 skipped.
- **Device PASS:** schema 13 → 14 migrated on the phone (`user_version` 13 before, 14 after; the
  six new columns exist; the 5 old rows read `COMPLETED` and are not offered for resume).
  `STOP KULTURE AURA` latched, refused a later "hello" after a force-stop and relaunch, and was
  cleared in Settings.
- **Device BLOCKED:** the resume card, Resume and Discard were not tested. Two planner requests
  stayed in UNDERSTAND/PLAN for more than 9 minutes and created no `task_history` row, so no
  interrupted task existed to resume. The planner prompt does not return with the current provider
  (Groq, `qwen/qwen3.8-27b`); short replies still answer.
- **D2:** the quiet line "The selected voice could not speak, so the phone's voice read the reply."
  appeared on the phone. No one heard the audio, so audible speech is still unproven.


**Where this build stands — 2026-12-09.**

- **Implemented:** the memory store now records provenance, confidence and lifecycle; recall is relevance-ranked and marks used memories; explicit corrections replace the old memory as `SUPERSEDED`; duplicates and expiry are consolidated; prompts label inferred, uncertain and outdated memories. The unreachable second execution path was removed, so `AgentOrchestrator` is the only boundary.
- **Unit tested:** full module run 2026-12-09 — **236 suites, 1238 tests, 0 failures, 0 errors, 2 skipped**. New memory suites: 27 tests.
- **Built:** `app-debug.apk`, 106,411,576 bytes, SHA-256 `241ce5ee36f26a9f960ace5abb7f2f6bcf1235c2f4e6d1a2a9b57d7281733886`, 2026-12-09 02:53.
- **Installed:** yes. `241ce5ee…` was installed on the Honor CRT-NX1 on 2026-12-09 with `adb install -r`; the signer matched, so the app updated in place and kept its data. Schema 12 → 13 migrated on the device.
- **Hardware verified (2026-12-09):** test A (a saved fact survives a full app close) PASS, test B (a correction retires the old memory and the next answer uses the new one) PASS, test E (`STOP KULTURE AURA` latches, halts listening, survives a restart) PASS, test C (unrelated memories are not injected) FAIL — every active memory is marked used, test D (wake word → orchestrator → voice) PARTIAL — the phrase woke Aura and produced a text reply, but speech output failed on a rejected text-to-speech key. Details in `HANDOVER.md` section 5a.


## 2026-12-10 — restart recovery for interrupted chat tasks

The plan, completed step indexes, observations and conversation context of a multi-step chat task
are saved in `task_history` while it runs (schema 14, `TaskRecoveryMigration13To14`). One row is
one task, `saveStepProgress` writes a step and its observation atomically, and only a `RUNNING` row
is offered. After the app reopens, the chat screen shows an interrupted-task card with Resume and
Discard; resume runs only the steps still owed and builds the answer from the saved observations.
Old history rows default to `COMPLETED` and are never offered; `STOP KULTURE AURA` still wins.
Focused tests passed (3 + 6 + 6, 0 failures). **Not device-tested: no phone was connected.**


## 2026-12-10 — D2: phone-voice fallback and speech errors out of the transcript

Hands-free replies no longer go silent when the selected ElevenLabs voice fails. `Speaker` tries
the selected voice first, then reads the same reply with Android's installed text-to-speech
engine, and `usedPhoneVoiceFallback()` reports the switch. Speech problems are a quiet
`ChatUiState.speechNote` line in chat, not a banner or bubble, and the provider's error text stays
in Aura Settings and the "Test key" check. Focused unit tests passed (4 + 24, 0 failures).
`./gradlew :app:assembleDebug` passed: `app-debug.apk` 106,315,802 bytes, 2026-12-10 03:51,
SHA-256 `cef9c73881c7831435f20c3cbd33faed5049a8d908a215be83fea0836ca08125`; it is not installed.
**Not device-tested; no phone was connected, and the stored ElevenLabs key is still rejected
(401), so ElevenLabs speech itself remains unproven until the owner supplies a valid key.**


## 2026-12-09 — device validation of the memory build on the Honor CRT-NX1

APK `241ce5ee36f26a9f960ace5abb7f2f6bcf1235c2f4e6d1a2a9b57d7281733886` (106,411,576 bytes) was
installed over the previous debug build after the owner approved that digest and after the signer
was compared: both APKs carry certificate `59df53c4…` (CN=Android Debug), so `adb install -r`
updated in place and kept the data (`firstInstallTime` unchanged, `lastUpdateTime` 11:54:52).
App data and the old APK were backed up to `/tmp/aura-backup-20261209/` first.

The database migrated 12 → 13 on the device: the single existing memory became `USER_STATED` /
`ACTIVE` / confidence 80, and 434 messages survived.

- **A — persistence: PASS.** A taught fact ("I take my coffee black with no sugar") was still used
  after a force-stop and relaunch; "How do I take my coffee?" answered "Black, no sugar." and the
  row's `useCount` rose to 1 with `lastUsedAt` set.
- **B — correction: PASS.** "No, actually my sister is called Ana" marked "my sister is called
  Maria" as `SUPERSEDED` with `supersededBy` pointing at the new `USER_CONFIRMED` row, and the next
  question answered "Ana". The retired row's `useCount` stayed 0.
- **C — relevance: FAIL.** The answer was right, but all five active memories gained `useCount`,
  including the car and office memories. `MemoryRetrieval.rank` fills free slots with the strongest
  active memories and `recallRelevant` marks every returned memory as used.
- **D — wake word and voice: PARTIAL.** Hands-free opened the microphone, the spoken "Yo, yo, yo"
  reached the orchestrator (stored transcript `yo yo yo`) and produced "Yo! What's up?". The reply
  was text only: the chat showed "ElevenLabs rejected this API key…", so no speech was heard.
- **E — emergency stop: PASS.** The typed phrase gave the exact stop notice, saved
  `emergency_stop_engaged` as `08 01`, logged "Emergency stop is engaged; halting hands-free
  listening", destroyed the wake service, and turned the wake phrase off in the UI. After a restart
  the latch was still set, no `WakeWordService` started, and a normal message was refused with "Aura
  is stopped…". The stop was cleared in Settings afterwards.

Open defects: D1 relevance recall marks unrelated memories used (medium); D2 the rejected
speech-synthesis key keeps hands-free replies silent (high for voice acceptance); D3 provider
fallback lines and the provider error appear as cards over the transcript (low).


## 2026-12-09 — memory foundation and one execution boundary

Memory gains provenance, confidence, relevance recall, corrections and consolidation in the existing
`MemoryRepository`/`MemoryDao`/`MemoryEntity`; schema 13 adds the columns with defaults and keeps
every row. `RecallRelevant` replaces unordered recall in both prompt paths. Corrections are handled
before any model call. The unreachable `AgentPipeline` path was removed; `AgentOrchestrator` is the
only execution boundary.

Full module tests and `assembleDebug` passed in one run: 236 suites / 1238 tests / 0 failures /
0 errors / 2 skipped. APK `241ce5ee…` is built but **not installed**. No device acceptance was run.


**Previous status — 2026-12-08.**

**Where this build stands — 2026-12-08.**

- **Implemented:** the typed stop goes through `EmergencyStopController.engage()` (latch, silence speech, hands-free off); `WakeWordStartup.shouldStart()` takes a required `emergencyStopEngaged` input and refuses a start while latched; `WakeWordService.onCreate` feeds its saved latch into that same call; `SettingsRepository.setWakeWord(true)` is a no-op while latched.
- **Unit tested:** last Gradle run 2026-12-08 19:27 — 4 suites, **37 tests, 0 failures, 0 errors, 0 skipped** (`AgentOrchestratorDirectRouteTest` 28, `WakeWordStartupTest` 2, `AgentOrchestratorEmergencyStopTest` 3, `EmergencyStopControllerTest` 4). That was a focused run; no full-suite run covers these edits (the last full-suite figures, 232 suites / 1212 tests on 2026-12-07, predate the churn fix). `setWakeWord`'s latch guard needs Android `DataStore`, so it has no offline test.
- **Built:** `android/app/build/outputs/apk/debug/app-debug.apk`, SHA-256 `5cf1115f756d64acb1a431ea3aa01c1b21f61af7d7c2719fc6a15b86ff672107`, 106,470,112 bytes, 2026-12-08 19:32.
- **Installed:** that same hash on the CRT-NX1 (`com.aura.ai.debug`, versionName 1.0.0, versionCode 1) with `adb install -r` at 2026-12-08 22:18:18; app data kept (`firstInstallTime` still 2026-10-30 01:25:43).
- **Hardware verified (2026-12-08 23:52):** typed `stop KULTURE aura` latched — saved `wake_word_enabled = 0`, `emergency_stop_engaged = 1`; header "Turn on …" and card "Wake phrase is off"; reply "Stopped. Aura stays off until you clear the emergency stop in Settings." Churn: 2 refused start requests inside the stop's focus burst, then none (old build: 8 in ~2 s plus 5 after a reopen). Header toggle and card Enable while stopped each cost one refused start; the UI stayed OFF and the setting was not rewritten.
- **Not verified:** all three spoken checks (quiet standby, mid-conversation, during "Standing by. Go ahead.") — no Vosk transcript exists for this build. Also open: the two residual starts, the post-clear reply latency, the watchdog device test, the live-model runs.


## 2026-12-08 — typed emergency stop verified on the installed build; churn down to a short burst

With the phone idle on Aura, the typed phrase `stop KULTURE aura` (SwiftKey auto-capitalised it to
"Stop Kulture aura") latched the stop on the installed `5cf1115f…` build. The stored settings became
`wake_word_enabled = 0` and `emergency_stop_engaged = 1`, the header read "Turn on …", the card read
"Wake phrase is off", and the reply was "Stopped. Aura stays off until you clear the emergency stop in
Settings."

Churn: 2 refused start requests inside the stop's own focus burst (23:56:29.5–23:56:30.93), then
nothing. The old build produced 8 cycles in ~2 s and 5 more after a reopen. The two residual requests
are resume checks that read the pre-stop DataStore snapshot; the service refused both on the latch.

Tapping the header toggle (23:58:53) and the card's Enable button (23:59:24) while stopped each cost
one start the service refused; the UI stayed OFF and the settings file was not rewritten, so the
`setWakeWord` guard held.

Still unverified on hardware: every spoken check (no Vosk transcript exists for this build), the
post-clear reply latency, the watchdog test and the live-model runs.


## 2026-12-08 — reviewed churn-fix build installed; device latch test still not run

The owner approved `5cf1115f…` and turned wireless debugging back on. Hash verified on disk, then
`adb install -r` returned Success at 22:18 on the CRT-NX1. `firstInstallTime` is still
2026-10-30 01:25:43 (only `lastUpdateTime` moved), so app data survived the update.

As launched, the app read `wake_word_enabled = 1`, `emergency_stop_engaged = 0`, and its
`WakeWordService` was running and finalizing speech — a valid baseline for the churn check.

The typed-stop verification did not happen: between each foreground check and the injected tap the
phone switched to the theme store and then the launcher because the owner is using the handset, so
the taps missed Aura, no phrase was typed, and the settings file has no write since 2026-12-07 14:53.
The churn count, the hands-free toggle state and all spoken checks therefore remain unverified on
this build.

## 2026-12-07 — post-latch wake-listener churn fixed in source

The churn came from the typed stop path: `AgentOrchestrator` set only `emergencyStopEngaged`, never
calling `EmergencyStopController.engage()`, so `wakeWordEnabled` stayed true and
`MainActivity.checkWhetherWakeListenerCanResume()` started a listener on every resume/focus change
that `WakeWordService.onCreate` immediately refused and stopped. Now the typed phrase goes through
the same `engage()` as the spoken one, and `WakeWordStartup.shouldStart()` takes a required
`emergencyStopEngaged` input and refuses to start while latched. A fresh-eyes review (2026-12-08)
removed the duplicate refusal in `WakeWordService.onCreate` — the service now feeds its saved latch
into that same policy call — and closed the last restart path: `SettingsRepository.setWakeWord(true)`
is a no-op while the latch is stored, so the hands-free toggle and the Settings enable button can no
longer start a listener the latch would stop, nor leave the toggle reading ON. Clearing the stop
leaves hands-free off until the owner re-enables it (the setting really is off, so the toggle shows
OFF).

Verified offline: `WakeWordStartupTest` 2, `AgentOrchestratorEmergencyStopTest` 3,
`EmergencyStopControllerTest` 4, `AgentOrchestratorDirectRouteTest` 28 — 37 tests, 0 failures;
`:app:assembleDebug` succeeded on the reviewed sources. New APK `5cf1115f756d64acb1a431ea3aa01c1b21f61af7d7c2719fc6a15b86ff672107` (106470112 bytes, built 2026-12-08 19:32) is **not installed** (it supersedes the unreleased `c6e6b7ea…`);
the churn, the toggle state and all spoken checks remain unverified on hardware.

## 2026-12-07 — timeout build installed; emergency stop proven by typing, not by voice

`4c2817db…` is now installed on the CRT-NX1 with `adb install -r`. The hash was checked on disk
first, the certificate matches the installed app (`59df53c4…`), and `firstInstallTime` plus the
database/prefs mtimes are unchanged, so app data survived (a copy of the SQLite files was taken to
`.aura-backup-20261207/` before installing).

On hardware, with typed input: `stop KULTURE aura` latched and answered "Stopped. Aura stays off
until you clear the emergency stop in Settings."; the latch outlived `am force-stop` and a reopen;
a normal question while latched was refused with no model or network activity; and
Settings → Behavior → **Clear emergency stop** was the only thing that cleared it.

Not proven: the three spoken checks. No microphone test ran and no Vosk transcript exists for this
build, so "stop culture aura" from the handset remains unverified. Two device findings are open:
the wake listener was requested 8 times in ~2 s immediately after latching (each instance halting
itself — the latch held, but hands-free still read ON, so `setWakeWord(false)` from `engage()`
is not taking effect as intended), the typed question sent after the clear was answered locally ("4") but only after several minutes.

## 2026-12-07 — local text timeout raised to 240 s, voice caps untouched

Decided to give local models more text budget rather than only documenting the limit: local text
attempts now cap at 240 s (was 180 s) and the default request budget is 240 s (was 120 s), while
voice keeps 30 s / 60 s (180 s for `qwen3:4b`). The rule moved into
`data/remote/ProviderAttemptTimeoutPolicy.kt` so it can be tested; `ProviderChatRouter` delegates
to it. Measured basis: 30.7 s WizardLM cold load today (49 s earlier), 127 s Qwen 4B cold turn.
The 120 s that failed was the live test's own constant — this phone's saved budget is 533 s, and
the app-side limit for a local model with a cloud backup was the 180 s ceiling.

Verified: `ProviderAttemptTimeoutPolicyTest` 8/8 pass, `ProviderChatRouterTest` now asserts the
policy ceiling instead of the old 180 s, and the full offline suite is **232 suites / 1212 tests /
0 failures / 0 errors / 2 skipped**. The live two-turn WizardLM conversation through Aura's own
client passed in 53.7 s. Not device-tested. Rebuilt debug APK (not installed):
SHA-256 `4c2817db294bcda7bfd9b45282bc89cf54321693fdba146e40d9b1dac66a3f55`, 106,683,960 bytes, supersedes `ddd1909f…`, same debug certificate,
`ProviderAttemptTimeoutPolicy` in `classes5.dex`.

## 2026-12-07 — Tailscale tunnel restored; both directions verified

`huawei` (100.79.97.20) is online over a direct LAN path (192.168.8.17:58422), `tun0` is up
on the phone with a route to the PC, and the node key is valid until 2027-05-21. Verified:
PC→phone ICMP 2/2 and `tailscale ping` 6–10 ms; phone→PC ICMP 2/2 and HTTP 200 from both
`http://100.119.117.56:11434` (Aura's saved Ollama URL) and `http://100.119.117.56:1234`
(LM Studio), plus HTTP 200 on the LAN URL Aura has saved for LM Studio. No phone setting,
app data or installation was changed; the VPN consent dialog remains owner-only and the
`CONNECT_VPN` broadcast is rejected by the app.

One PC-side correction is recorded with it: the headless LM Studio restart had bound
`127.0.0.1` only, which broke phone access until it was restarted with `--bind 0.0.0.0`.
That bind now exposes the unauthenticated LM Studio API to the LAN and tailnet; reverting to
loopback is one command but removes the phone's local-AI path. Rebinding also unloaded the
preloaded WizardLM, so the next request pays a ~49 s cold load.

## 2026-12-07 — independent watchdog, APK hash, and WizardLM's timeout wall

Implemented an independent watchdog (`watchdog/WatchdogPolicy.kt`, `AuraHeartbeat.kt`,
`AuraWatchdog.kt` plus `WatchdogPolicyTest`) that runs on its own `HandlerThread`, reads a
15 s main-thread heartbeat from `WakeWordService`, and after 60 s of silence from a service
that claims to be listening does exactly two things: stops that service and posts one
notification. It holds no orchestrator, tool, model or network reference and cannot clear
the `STOP KULTURE AURA` latch (no `EmergencyStop` reference in its files). `start()`/`stop()`
are synchronized and idempotent, wired to `onCreate`/`onDestroy`. A 2026-12-07 review fixed a
tick that could re-arm on a new supervisor after stop/start and removed two unused test
seams; 6 policy tests pass. It is not device-tested and does not survive a process kill.

Debug APK for the device pass, not installed:
`android/app/build/outputs/apk/debug/app-debug.apk`, `com.aura.ai.debug` 1.0.0
(versionCode 1), SHA-256 `ddd1909f65f1c52361ea3ed0adef472b8cbe5dfd4efd845276a3270ab91e5bc6`,
106,683,960 bytes, signed with the same debug certificate as the installed build
(`59df53c4…`), so `adb install -r` preserves app data. `haltForEmergencyStop` and
`aura-watchdog` were found in its dex files.

Full offline suite: **231 suites / 1204 tests / 0 failures / 0 errors / 2 skipped** (the two
skips are the env-gated live tests). Focused watchdog run: 11 tests, 0 failures.

Local AI: LM Studio had to be restarted headlessly on port 1234; the phone's saved URL is
already the correct `http://192.168.8.18:1234/v1` and the handset reaches it. WizardLM
answered through Aura's own client path but exceeded the 120 s per-request cap on this
GPU-less PC (partial stream, then Aura's typed timeout); a direct request with a 900 s
budget returned a valid reply in 16 tokens. `qwen3:1.7b` passed Aura's live two-turn test;
`qwen3:4b-q4_K_M` is still unexercised. Tailscale remains inactive pending the owner
unlocking the phone and tapping Connect. No hardware test of the emergency stop has run.

## 2026-12-06 — review pass: latch before the acknowledgement route, one halt path, fewer tests

The quiet-standby guard was documented as sitting before the wake-acknowledgement route but actually
sat below it, where the phrase only reached the latch through a forwarded command prefix and the
transcript merger. It now runs after the two echo filters and before the acknowledgement, backchannel,
barge-in and session routes, and both callers share one `haltForEmergencyStop()`. A wake-prefixed
phrase ("yo yo yo stop culture aura") is a real stop — the session strips the wake words — so the
checklist claim that it must not stop was corrected. `EmergencyStopPhraseTest` went from 7 tests / 33
cases to 5 / 15 with no rule dropped. Focused run: 10 suites / 81 tests / 0 failures. No APK built or
installed; device acceptance is unchanged.

## 2026-12-06 — the emergency stop now works from quiet standby, without the wake phrase

`STOP KULTURE AURA` previously only fired once a command was already being handled, so saying it
during quiet standby — the phone's default hands-free mode — did nothing. `WakeWordService.WakeListener`
now tests every Vosk final alternative before the acknowledgement, backchannel, barge-in and session
routes, and halts through the same latch and `stopForEmergencyStop()` as the command path.

The bundled offline model has no `kulture` in its graph (`culture` present, `kulture` absent), so
`EmergencyStopPhrase.matchesSpoken` accepts the recogniser's spelling of that one coined word while
still requiring the whole utterance; typed text keeps the exact `KULTURE` rule. That tolerance is a
deliberate, recorded decision: no file of the bundled model contains `kulture`, so an exact-only
spoken match could never fire and the control would be dead on the shipped model, while
whole-utterance equality still keeps accidental activation out and the only newly accepted string is
the bare "stop culture aura". Focused run: 10 suites / 83 tests / 0 failures; after the decision the
three emergency-stop classes were re-run green (3 suites / 14 tests). No APK was built or installed,
so standby recognition on the phone is unverified — the handset's spelling for the coined word
still needs one live check, and the device checks in `NEXT_STEPS.md` item 1 were rewritten accordingly.

## 2026-12-06 — Audit, scorecard and the `STOP KULTURE AURA` emergency stop

The full tree was audited against the machine, not the documents. Unit suite 1186 tests pass (227
suites, 2 opt-in live-server skips). Verified live: Ollama lists `wizardlm-uncensored:7b-q4_k_m`,
`qwen3:1.7b` and `qwen3:4b-q4_K_M`; LM Studio serves `wizardlm-7b-uncensored` and several Qwen models
on **port 1234**, so the saved `:1235` endpoint has nothing behind it; the PC tailnet node is online
but the phone's node is offline; the phone (`CRT-NX1`, Android 15) has only `com.aura.ai.debug`
v1.0.0 from 2026-11-21 with `WakeWordService` running, so the installed build predates this work and
no separate T1000 package exists.

Implemented this session: `STOP KULTURE AURA` as a deterministic pre-model interceptor
(`EmergencyStopPhrase`), a persisted owner-only-cleared latch (`EmergencyStopController`), refusal in
`AgentOrchestrator` before memory teaching/routers/tools/model, halt-and-stop in `WakeWordService`
(command path, latch observer, startup gate), no resume prompt from `WakeWordBootReceiver` while
latched, and a Settings status line plus "Clear emergency stop". 11 new tests pass. No device test
exists yet, and no external watchdog exists. See `AI_HANDOVER.md` for the full scorecard (3 COMPLETE,
23 PARTIALLY COMPLETE, 1 NEEDS TESTING, 2 BROKEN, 2 NOT STARTED; ~50 % implemented, ~15–20 %
verified end-to-end).
## 2026-12-06 — Reuse evidence is proven where it decides: moved base, unreadable file

`AutonomousMissionRepository.inspectForRetry` had two untested branches, both in the
"invalid or incomplete evidence" half of the reuse rule: the `CheckBase` mismatch for a pinned run
whose default branch moved, and an inspection that could not read one of its four files. The test
harness now scripts the base head separately from the review branch (`ScriptedCoding.baseCommit`),
so a pinned run's base can move while its commit does not, and one inspection path can be made
unreadable. Two existing tests were corrected to match what they actually simulate: the pin-blocked
moved-base test moves `baseCommit`, and the changed-commit test now asserts the base stayed put
while only the candidate moved (previously one field drove both refs). Two new repository tests:
an unchanged pinned commit with a moved base re-reads all four files, appends a refreshed audit row
naming both the unchanged pin and the new head, rewrites the evidence and keeps the run BLOCKED; an
unreadable file records **no** evidence, names it in the summary, and the retry reads all four again
before recording anything. No production code changed. Measured: `com.aura.ai.autonomy.*` →
**BUILD SUCCESSFUL, EXIT=0, 16 suites, 138 tests, 0 failures, 0 errors, 0 skipped**;
`AutonomousMissionRepositoryTest` 16 → 18. **Not verified:** no device, nothing installed, no live
GitHub call. Next capability is designed (not implemented) in
`docs/AURA_SELF_DEV_WRITE_CAPABILITY.md`.

## 2026-12-05 — A run that stopped before pinning reuses only its four file reads

`DevelopmentGapInspection` records inspection evidence whenever its four file reads completed
(default branch head resolved, every path read) and reports the candidate commit as nullable, so a
run that stopped at the pin now records what it read. `InspectionEvidencePolicy` decides
`CheckBaseReadsOnly` for a run with no pinned commit: the four reads are reused only when
`matchesBase` confirms the live default branch head, and the candidate branch is resolved live
because creating it is exactly what changed; `CheckBase` still requires the run to be pinned to the
recorded commit. That pinned requirement is the rule for full reuse only and does not exclude the
blocked-at-pin case: a pin-blocked retry reuses nothing but its four file reads (repository
metadata, base head and candidate branch resolution are read again), so the saving is four reads of
~7, never the whole inspection. `AutonomousMissionRepository` records read-only evidence for an
unpinned run and never rewrites `inspectionRecordedAt` on a reuse, so retries cannot extend the 24-hour window; a
moved base head still re-inspects. `recordInspection` takes `candidateCommit: String?` (no schema
change). Measured: policy tests plus two real-Room repository tests — the retry skipped its four
reads (`readFileCalls` unchanged), resolved the branch again, re-reported the missing branch,
queued no duplicate objective and left the run BLOCKED; a moved base head re-read all four files.
Full `com.aura.ai.autonomy.*` + `com.aura.ai.di.*` filter → **BUILD SUCCESSFUL, EXIT=0, 157
tests, 0 failures, 0 errors, 0 skipped**. **Not verified:** no device or emulator, nothing
installed.

## 2026-12-05 — A retry reuses a completed inspection only when its evidence matches

`self_development_runs` stores the evidence of the last completed read-only inspection
(`inspectionBaseCommit`, `inspectionCommit`, `inspectionRecordedAt`, all nullable; schema **11 → 12**,
`SelfDevelopmentRunMigration11To12`, three `ALTER`s and no backfill). `DevelopmentGapInspection`
resolves and reports the base head it read, the candidate commit, whether every read completed, and
why it ran; `InspectionEvidencePolicy` (pure) decides reuse and `matchesBase` confirms the live base
head, so a changed pinned commit, missing/incomplete/stale evidence, a moved base branch or a run
without a pinned commit all inspect again for a stated reason. Reuse replaces a read only and never
verifies the run; the audit log records both fresh and reused passes. Measured: 5 policy tests plus
real-Room repository tests (no repeated `readFile`, no duplicate plan, run stays BLOCKED, changed
commit re-inspects, incomplete pass records no evidence) and the migration/chain tests; full
`com.aura.ai.autonomy.*` + `com.aura.ai.di.*` filter → **BUILD SUCCESSFUL, EXIT=0, 153 tests,
0 failures, 0 errors, 0 skipped**. **Not verified:** no device or emulator upgraded a real database and
nothing was installed.

## 2026-12-05 — Retrying a blocked observation replays its plan instead of copying it

`SelfDevelopmentLedger.recordProposalOnce` appends an implementation proposal only when that exact
plan (the detail as it is stored, truncated identically) is not already recorded for the objective;
`SelfDevelopmentRunStore.recordedStageEntry` / `AutonomousWorkDao.recordedStageEntry` is the one new
read (no schema change). `queueGapsFromBlockedRun` uses it, so a retry of the same blocked
observation no longer appends a duplicate plan on every attempt, while a different observation (the
run's own stop vs. the inspection's read) is still recorded as its own.
Measured: real-Room test asserts the count is unchanged after `retryWithFreshVerification` and that
the dashboard still shows the recorded plan; full `com.aura.ai.autonomy.*` + `com.aura.ai.di.*` filter
→ **BUILD SUCCESSFUL in 1m 26s, EXIT=0, 144 tests, 0 failures, 0 errors, 0 skipped**. **Not
verified:** no device or emulator, nothing installed. A killed runner's partial ASM transform output
was deleted and the task re-run without the build cache to clear 82 `NoClassDefFoundError` failures;
no assertion was relaxed.

## 2026-12-05 — The loop guard reads a Boolean flag, and the seed no longer carries it

The review of the stored provenance was acted on for two of its three findings. `ObjectiveOrigin`
(`PLANNED | GAP`) and its `from()` parser are gone: it named a taxonomy but carried one bit.
`AutonomousObjectiveEntity.origin` (a `String`) is now `gapDerived: Boolean = false`
(`@ColumnInfo(defaultValue = "0")`, same last position), and `DevelopmentProposalPolicy` reads
`objective.gapDerived` — `isGapDerived(Boolean)` is a direct test, `queuesFollowUp` takes the
Boolean. `MasterMissionPolicy.Seed.origin` is gone; the gap-derived classification is set once, at
the objective insertion inside `queueDevelopmentGaps`, where the `Gap` is known. The other five
insert sites pass `gapDerived = false` explicitly, so no site relies on the column default and none
silently tolerates an unknown stored value: a Boolean column cannot hold one.

Migration 10 → 11 is `ObjectiveGapDerivedMigration10To11`: `ALTER TABLE autonomous_objectives ADD
COLUMN gapDerived INTEGER NOT NULL DEFAULT 0`, then one backfill `UPDATE … SET gapDerived = 1 WHERE
sourceKey LIKE 'gap:%'` — still the only reader of the legacy key format. The `DEFAULT 0` stays
(SQLite refuses a `NOT NULL` add without one) and is pinned by 
`aBrandNewDatabaseStoresTheRightFlagForGapAndOwnerObjectives` (`PRAGMA table_info` default `0`, a row
written without the column reads `false`, a queued gap reads `true`, an owner objective reads `false`).

Measured: `:app:testDebugUnitTest --tests "com.aura.ai.autonomy.*" --tests "com.aura.ai.di.*"` →
**BUILD SUCCESSFUL in 14m 35s, EXIT=0**, fresh JUnit XML at 09:31 → **143 tests, 0 failures,
0 errors, 0 skipped**. No assertion was skipped or weakened; the only assertions removed were the
`null` origin case (the parameter is no longer nullable) and `ObjectiveOrigin.from(...)` round-trips
(the parser no longer exists). A fake `null` gap flag cannot exist either.

**Not verified:** nothing re-ran on a device or emulator, so no real installed 10 → 11 upgrade was
observed; no APK was rebuilt or installed. Finding (c) — the shared `ObjectiveTableV10` rewind helper —
is deliberately unchanged. Delivered as **one commit**: the flag is the storage the step-1 insertion
writes, so a step-1-only commit would store the string `GAP` and be reverted by the next commit,
adding review noise instead of an independently verifiable state.

## 2026-12-05 — Every objective construction site's origin audited

Main source constructs `AutonomousObjectiveEntity` in six places, all in
`AutonomousMissionRepository`, with `AutonomousMissionDao.insertObjective` the only insert: foundational
seeds, existing research goals, `queueDevelopmentGaps` (`GAP` via `Gap.toSeed()`), `queueOwnerObjective`,
`replenishQueue`, and the `complete` follow-up evaluation. The two that had been relying on the column
default (existing research goal, follow-up evaluation) now pass `PLANNED` explicitly with a one-line
reason; both were already correct. No `.copy()` resets `origin`, and no other module, debug source set or
test constructs the entity. `com.aura.ai.autonomy.*` + `com.aura.ai.di.*` → **143 tests, 0 failures,
0 errors, 0 skipped** (BUILD SUCCESSFUL in 2m 43s).

## 2026-12-05 — The loop guard reads a stored provenance, not the source key

`DevelopmentProposalPolicy.queuesFollowUp` no longer infers "this objective came from a gap" from
`sourceKey.startsWith("gap:")`. `AutonomousObjectiveEntity` now stores `origin`
(`ObjectiveOrigin.PLANNED | GAP`, default `PLANNED`, appended last), `DevelopmentGapPolicy.Gap.toSeed()`
and `MasterMissionPolicy.Seed.origin` carry it, and all four repository insert sites persist it.
Schema **10 → 11** adds the column and backfills `origin = 'GAP' WHERE sourceKey LIKE 'gap:%'`
once, so already-queued gap objectives stay recognised after an upgrade; that backfill is the only
code left that reads the legacy key format. `com.aura.ai.autonomy.*` + `com.aura.ai.di.*` → 142
tests, 0 failures, 0 errors (was 139; +3). **Not verified:** no device or emulator upgraded the real
database and nothing was installed. Fresh debug APK for this change:
106,549,120 bytes, built 2026-12-05 06:36, SHA-256
`46c1725e7cd896347f75f687544f3ea29f519bd73ea6483f8aa8423945379765`, awaiting owner approval.
A fresh install never runs the migrations, so the `DEFAULT 'PLANNED'` on the `ALTER` (required by
SQLite for a `NOT NULL` add, and identical to the entity's own default) is pinned rather than dropped:
`aBrandNewDatabaseStoresTheRightOriginForGapAndOwnerObjectives` reads the column default on a database
Room built at the current version with no migration chain (`'PLANNED'`), reads back a row written
without an origin (`PLANNED`), and asserts the production repository stores `GAP` for a queued gap and
`PLANNED` for an owner-authored objective → **143 tests, 0 failures**.
Full module suite `:app:testDebugUnitTest` (no filter, 06:52): 223 suites, **1152 tests, 0 failures,
0 errors, 2 skipped** — the skips are the pre-existing opt-in live-server tests
(`AURA_LMSTUDIO_LIVE`, `AURA_OLLAMA_LIVE`). Nothing outside `autonomy`/`di` depended on the schema
version or the guard's signature.

## 2026-12-05 — The implementation proposal is shown next to its blocked objective

The autonomy card on the Research screen now shows "Implementation proposal · not applied" with
the recorded plan under the blocked objective it belongs to, and says plainly when none was
recorded. Proposals are read by a step marker (`SelfDevelopmentLedger.STEP_PROPOSAL`) through
`AutonomousWorkDao.observeRecentActivityForStage`, and `AutonomousMissionDashboard` carries them
as `blockedProposals` keyed by objective id; the proposal's own text states Aura has not made the
change. `com.aura.ai.autonomy.*` + `com.aura.ai.di.*` → 139 tests, 0 failures (one failure in my
own new assertion on the first run, corrected). **Not verified:** no device ran the screen, nothing
was installed, and no CI was dispatched. Fresh debug APK for this change:
106,548,387 bytes, built 2026-12-05 05:35:10, SHA-256
`56365437c0a92c9a859802fe2a4d43502dcaade5ce1736f52356dfa116d5b108`, awaiting owner approval.

## 2026-12-05 — Exact debug APK built for owner acceptance; live test plan prepared (not run)

`android/app/build/outputs/apk/debug/app-debug.apk` from source at `0e83c8a`: 106,546,241 bytes, built
2026-12-05 04:49:25, SHA-256 `44d9e09fb262f654b169db3e156cae1bc14d783c6b1b5cca35d9105002c366a5`, signed
by the existing `CN=Android Debug` key so `adb install -r` keeps app data. `assembleDebug` → BUILD
SUCCESSFUL in 4m 48s. **Not installed:** the owner has not approved this digest and `adb devices -l`
lists no device. The 10-step live self-development demo (Actions read+write, Contents read on a test
repo) is written down in `AI_HANDOVER.md` and was not executed.

## 2026-12-05 — An observed gap becomes an actionable proposal; a gap-derived objective no longer re-queues itself

`DevelopmentProposalPolicy` turns a blocked run's observed gap into a bounded plan (capability key,
exact evidence, files the observation named, 1–5 ordered steps each with a check) and a durable log
text that states Aura has not made the change. `DevelopmentGapPolicy.Gap` now carries its `kind` and
`files`, and `queuesFollowUp` stops the loop where a gap-derived objective re-observed its own missing
candidate branch forever — that stop is expected until the proposal is implemented. The repository
records the proposal and explains when nothing is queued. `com.aura.ai.autonomy.*` → 15 suites /
120 tests / 0 failures (new: 10 policy tests, 1 real-Room repository test). Not verified: no APK, no
device, no CI; Aura still cannot write the change itself (`createFile`/`modifyFile` are unused by the
engine).

## 2026-12-05 — The autonomy database chain is verified from every supported version to 10

`DatabaseModule.T1000_MIGRATIONS` is now the single ordered 1→…→10 registration, and
`T1000Database` gets its version from `T1000_SCHEMA_VERSION`. Tests pin the 4→5, 8→9 and 9→10 SQL,
assert the nine steps are contiguous, and upgrade real file-backed Room databases from v1 and v3 (plus
the existing 5/6/7/8 starts) to v10, asserting saved memory and research rows survive. Dispatch
claims stay single-statement `INSERT OR IGNORE` / conditional takeover and are covered by
`RoomDispatchClaimStoreTest`. `com.aura.ai.di.*` → 19 tests, 0 failures; DAO + autonomy suites →
BUILD SUCCESSFUL. Not verified: no device/emulator upgrade, no real CI dispatch. Committed as
`22ae374` on `feature/desktop-app`.

## 2026-12-04 — Self-development runs are compared on a capability key, so a baseline can exist

The comparison added earlier could never find a baseline: the review branch embeds the objective id,
and the baseline query matched on it, so every objective was its own first run. Verified runs are now
compared on `SelfDevelopmentPolicy.Plan.capability` (the title slug), persisted as
`SelfDevelopmentRunEntity.capability`; Room **9 → 10** (`SelfDevelopmentRunMigration9To10`) adds the
column and backfills it from the branch. `AutonomousWorkDao.previousVerifiedRun` and its store/ledger
delegations select by capability, and the runner claims and evaluates with it; evaluation messages
name the capability, the retained lesson still names the branch.

Verified by unit tests only (`:app:testDebugUnitTest` on `com.aura.ai.autonomy.*` plus the two
migration suites): first run 113 tests → 1 failure in my own v8-rewind helper (duplicate
`capability` column); fixed, then the combined rerun → BUILD SUCCESSFUL, 113 tests, 0 failures.
A later review pass removed a redundant backfill guard, fixed a leftover "on this branch"
message, and forced the test task with `--rerun` (Gradle had reported it up-to-date) →
BUILD SUCCESSFUL, 113 tests, 0 failures. A single-UPDATE backfill was rejected: it would depend
on the objective-id column matching the digits in the branch, which nothing enforces.

New `autonomy/CapabilityBaselineUpgradeTest` then checked the baseline on a closer-to-real path:
a file-backed Room database records a run under objective 7, is rewound to its v9 shape, upgraded by
only the real 9 → 10 migration, and the actual `SelfDevelopmentRunner` verifies objective 19 with the
same title. The durable comparison names the migrated run as its baseline ("over run 1", build
5000 → 100 ms). Combined run → BUILD SUCCESSFUL, 114 tests, 0 failures. It is still Robolectric's
SQLite on the JVM, so it proves the Room migration, ledger SQL and runner path, not the phone's
database engine, WorkManager scheduling or real GitHub CI.

**Not verified:** no device run and no live GitHub dispatch; the 10-step mission demonstration was
not run. Code is uncommitted because the autonomy source directory is untracked in git.

## 2026-12-04 — Self-development results are now measured, and failed runs keep a lesson

The autonomy engine records a verified run's numbers against the previous verified run on the same
branch, and a blocked run retains why it stopped. New
`android/app/src/main/java/com/aura/ai/autonomy/SelfDevelopmentEvaluationPolicy.kt` parses only the
result strings the runner writes, treats a build-time difference as a change only at ≥1,000 ms and ≥10%,
and reports one metric better plus the other worse as inconclusive. `SelfDevelopmentRunner` writes the
comparison and the lesson to the durable activity log (`DECISION`, `step = EVALUATION`);
`AutonomousWorkDao.previousVerifiedRun` backs the comparison without a schema change.

Verified by unit tests only (`:app:testDebugUnitTest`): first run 37 tests → 1 failure in my own new
assertion (seeded run id), corrected; final combined run of the three autonomy suites → BUILD SUCCESSFUL, 37 tests,
0 failures (9 policy, 23 runner, 5 lease). **Not verified:** no device
run and no live GitHub dispatch; the 10-step mission demonstration was not run. Code is uncommitted
because the whole autonomy source directory is untracked in git (see `AI_HANDOVER.md`).

## 2026-11-27 — Local-model install wiring reviewed and simplified

Commit `6c66f1a` was reviewed for redundancy. The spawn helper now exists once
(`runCommand` in `local-model.cjs`), the IPC handler no longer re-passes the default
`fetchImpl: fetch`, and the Setup screen keeps only a string install id instead of a
one-field object, with the status/error text built once. `node --check` on the three
files, the three affected suites (17/17) and the full desktop suite (109/109) pass.
No real install was started; the IPC handler is still tested against a stub.

## 2026-11-26 (x) — Local-model install wired into the desktop Setup screen

IPC handlers, preload/api wiring, Setup-screen button, and `ipc-local-model.test.cjs` (4 tests).
`npm test` → 108/108 pass. No running download touched.

## 2026-11-26 (w) — Test review pass on local-model.test.cjs

Cut redundant assertions, unified setup on the shared `fakeFetch` helper, kept behaviour-pinned checks.
11/11 in the file and 104/104 across the desktop suite pass (9.7 s). No production code changed.

## 2026-11-26 (v) — MODELFILENAME now follows the descriptor's tag

`MODELFILENAME` was a module-level constant built from `WIZARDLM.tag`, so `createModel` always wrote a
Modelfile named `wizardlm-uncensored-7b-q4_k_m.Modelfile` regardless of the descriptor passed. It is
now `MODELFILENAME(descriptor = WIZARDLM)`, and `createModel` calls it with its descriptor, so the file
follows the model's tag (e.g. `test-model-tiny.Modelfile` for `test-model:tiny`). Exported as before.
The happy-path test pins the derived name. `node --check` and `node --test test/local-model.test.cjs`
(11/11) pass.

## 2026-11-26 (u) — The installer's happy path is now tested, not just its failure

`installWizardLM` had only its digest-mismatch failure covered. One new test in
`desktop/test/local-model.test.cjs` drives the whole success path with a fake fetch and a fake
`run`: a 5-of-36-byte file resumes with `range: bytes=5-`, the imported bytes are read at the moment
`ollama create` would see them (the payload once, so a doubled prefix fails), `ollama create` runs
exactly once with the canonical tag, the Modelfile path and `cwd`, the probe's reply comes back as
`reply`, the GGUF is deleted afterwards, the Modelfile stays, and progress ends in `ready`. It also
pins the `MODELFILENAME` quirk noted in (t): the file is named from `WIZARDLM.tag`, not the
descriptor. 11 tests in the file, 104 across the desktop suite, all passing.

## 2026-11-26 (t) — The probe names the model it actually asked, and accepts reasoning as an answer

`probeModel` hardcoded "WizardLM" in both failure messages even though it takes a `model`, and it
treated a thinking-only reply as empty — the exact reply the earlier `qwen3:1.7b` transport check
produced (32 eval tokens, all in `thinking`, `content: ''`). Errors now read
`<model> did not answer (HTTP 500). …` and `<model> returned an empty reply…`; a reply with content in
`message.thinking` is accepted and returned as `thinking`, and only a reply with neither channel
still fails. `installWizardLM` reports `text || thinking` as the reply and logs that length, so a
thinking-only install no longer prints a blank `reply:`. Tests 8 → 10 (thinking-only accepted, HTTP
error names the model), full desktop suite 103/103, exit 0. The live download was untouched.

## 2026-11-26 (s) — The local-model installer now has tests, run against a fake fetch

New `desktop/test/local-model.test.cjs` (8 tests) pins the five failure modes of
`desktop/electron/local-model.cjs` without a socket or an Ollama call. The module already takes
`fetchImpl` as a parameter, so every test injects a fake; a 36-byte descriptor stands in for the 4 GB
WizardLM file and each test works in its own `os.tmpdir()` folder. Covered: a partial file resumes
with `range: bytes=N-` and ends as the payload exactly once; a complete file is reported done with
**no request at all**; a 416 for a partial file is refused and the file kept; a 200 that ignores
`Range` restarts the file instead of doubling it; a digest mismatch deletes the file and never calls
`ollama`; an empty reply fails the probe (plus the answering case, so the probe cannot pass by always
throwing). `node --test test/local-model.test.cjs` → 8/8, exit 0; full `npm test` → 101/101, exit 0.
The live 4 GB install was not disturbed (37% at the time) and `ollama list` still shows only the two
Qwen models. One finding, not changed: the 416 success branch in `downloadModel` is unreachable
because a complete file returns before the request is made.

## 2026-11-26 (r) — The `install` entry point now fails and reports like a CLI

Fresh-eyes review of the `require.main === module` block in `desktop/electron/local-model.cjs` changed
three things and left the pipeline alone. Progress is now timed (one line every 10 s) instead of
deduped by percentage — one percent of 4 GB is ~40 MB, i.e. 60–100 s of silence on this link — and
one-off statuses (`checking`/`verifying`/`creating`/`testing`/`ready`) still always print. A failed
`ollama` run now names the signal instead of `exited with null`, a failure line says where the model
file was kept so the next run resumes or re-imports, and the log opens with the tag and target
folder. The failure path was exercised for real: bad model folder → `install failed: ENOTDIR…`,
exit 1, no stack trace. The 4 GB resume is still running and was not disturbed.

## 2026-11-26 (q) — WizardLM download resumed on the PC, install still in flight

The existing `desktop/electron/local-model.cjs` installer was reused (plus a small `install` CLI entry
point) and started: it resumes the 61 MB partial, then verifies SHA-256, imports
`wizardlm-uncensored:7b-q4_k_m` and probes it, unattended. The transfer is link-bound (~0.4–0.7 MB/s,
~4–5 Mbps measured against Hugging Face and Cloudflare; a mirror and parallel requests were slower), so
it needs roughly 1.5–2 hours for the remaining ~3.5 GB. **Nothing is verified, imported or answering
yet** — `ollama list` still has only the Qwen models. The stray LM Studio `llama-server` was stopped.

## 2026-11-26 (p) — The WizardLM policies are simplified, not just added

Reviewing (n)/(o) removed four kinds of redundancy: a doubled `10.0.2.2` check in the endpoint
rule, a duplicated alias lookup between `resolve()` and `isAvailable()`, the "did not switch models"
sentence repeated in both message branches, and the unused `adoptInstalled()` API (with its legacy
tag) that restated what `resolve()` already does. No decision changed: the six affected suites pass,
100 tests, 0 failures. Uncommitted, stacked on the routing work.

## 2026-11-26 (o) — The WizardLM change is now committed, hunk by hunk

The files from (n) also carry unrelated uncommitted work, so this commit contains only the part
that does not depend on it: `PreferredLocalModel`, the `DEFAULT_OLLAMA_MODEL` line, the
no-substitution discovery policy and its message, the private-network Ollama guard, the
`lastResponseLabel` field and its one-line UI, plus their tests. `PrivateNetworkAddressPolicy.kt`
was included because the guard cannot compile without it. `ChatViewModel.kt` is **not** committed:
its WizardLM lines call helpers from the uncommitted routing rework, so staging them alone would
break the build. Until that file lands, the committed tree still auto-switches models at runtime.
Verified by staged-diff review and a symbol-closure audit; **not** compiled on its own.

## 2026-11-26 (n) — Android prefers WizardLM and never swaps models silently

- **Problem.** The Android app defaulted to Qwen 3 1.7B, and when the saved model was missing it saved
  and used another installed model behind a one-line banner. Its Ollama endpoint validator also accepted
  public hosts, which would have pointed an unauthenticated inference server at the internet.
- **Change.** New `PreferredLocalModel` holds the verified WizardLM identity (`TheBloke/WizardLM-7B-
  uncensored-GGUF`, Q4_K_M, 4,081,009,920 bytes, SHA-256 `4280add7…dc6baf`, tag
  `wizardlm-uncensored:7b-q4_k_m`); the local default is that tag. A saved-but-missing model now resolves
  to null and is reported by name, with the PC's installed tags listed, instead of being replaced.
  Endpoints must be private IPv4 (RFC1918 or Tailscale) or the explicit ADB-tunnel loopback. The chat
  screen shows the provider/model that actually answered, so cloud fallback is visible.
- **Verified.** `:app:testDebugUnitTest` over the affected suites: BUILD SUCCESSFUL, EXIT 0, **15 suites /
  125 tests / 0 failures / 0 errors**. Main sources compile. **Not verified:** no device is attached, so
  nothing was installed or exercised on the HONOR 90 Lite, and the PC has no WizardLM model yet (61 MB
  partial download only), so no real reply has come from it.
- **Commit state.** Android sources are left uncommitted because those files already carry unrelated
  uncommitted work from earlier sessions; only the handover and this file are committed.
- **Native 7B:** investigated and left disabled — ~4.1 GB weights plus ~2 GB KV cache at 4k context on an
  8 GB phone, with a 2×A76 CPU; benchmark RSS, tokens/s, heat and battery on the device before enabling.

## 2026-11-26 (m) — A real model pull was started from Setup and stopped mid-download

- **Problem.** Every earlier statement about the pull path was made against a stubbed `pullOllamaModel`; no download,
  no progress stream and no real abort had ever run.
- **Change.** No app code changed. The real app was launched on a throwaway `--user-data-dir` with `qwen3:0.6b`
  configured (523 MB, not installed), then driven over CDP through the actual Setup screen: Pull clicked, Stop
  clicked at 4%.
- **Verified.** 725 progress events in 45.7 s (`starting` → `pulling manifest` → `pulling 7f4030143c1c`, ~16/s);
  stop at 20,049,509 / 522,640,096 bytes; "Pull stopped." text and toast 10 ms later, Pull back and Stop hidden;
  the id was released (`cancelPull` → `{stopped:false}`); the main log records the stop; `qwen3:0.6b` is still not
  installed and the two existing models are untouched.
- **Not verified.** No pull completed; Ollama's server-side abort was not observed directly; a ~20 MB partial blob
  is retained by Ollama for resume. Nothing was deleted.

## 2026-11-26 (l) — The main process's pull id handling is tested, not only reasoned about

- **Problem.** `ipc.cjs` accepts, refuses and cancels model pulls by id, but `npm test` runs without Electron, so
  the id-acceptance and duplicate-id branches had only been read, never executed.
- **Change.** New `desktop/test/ipc-pull.test.cjs` loads the real `ipc.cjs` against a stubbed `electron` module and
  a stubbed `pullOllamaModel` that aborts like the real one, and covers: the pull runs under the renderer's id and
  reports it back; a cancel sent before any progress event still stops it; a missing, malformed or already-running
  id is refused rather than replaced, and is freed once that pull ends. Handler calls are guarded by a 1.5 s
  timeout so a broken ordering fails instead of hanging the suite.
- **Verified.** `npm test` 93/93 (4 new); `npm run smoke` `ok:true` with no page errors. Registering the controller
  after an `await`, or removing the id check, each fails the new test with exit 1. Not verified: the real
  `ipcMain`/`preload.cjs` wiring (Electron is stubbed), and no real model pull was started or stopped.

## 2026-11-26 (k) — Desktop Setup: leaving mid-pull always stops the download

- **Problem.** The Setup screen learned a pull's request id only from its first `setup:pullProgress` event, so
  leaving the screen before that event arrived never called `cancelPull` and the download kept running. The
  screen also carried a `progressNote` variable that was written and cleared but never read.
- **Change.** `views/setup.js` now takes the id from `crypto.randomUUID()` when Pull is pressed (the `aura`
  scheme is registered `secure: true`, so no fallback is needed), passes it to `pullModel`, and the existing
  leave-screen cleanup cancels with it; `progressNote` is gone. `ipc.cjs` uses that id and refuses a missing,
  malformed or duplicate one rather than replacing it, so the screen never re-learns an id from a progress event;
  `preload.cjs` / `api.js` forward it. New `desktop/test/setup-view.test.cjs` drives the real view in jsdom.
- **Verified.** `npm test` 89/89 (1 new); `npm run smoke` `ok:true` with Setup rendering; setting the id back to
  `''` makes the new test fail. Not verified: the IPC id check and the cancel ordering are not unit-tested (no
  Electron in `npm test`), and no real model pull was started or stopped.

## 2026-11-26 (j) — Conversation behaviour is now tested; probe and CI tightened

- **Problem.** The smoke probe only proved the Conversation screen draws, so three renderer defects (markdown lost
  when a reply completed, "Stopped." shown twice, no fallback chip) had no automated coverage. The probe also
  carried waits and checks that measured nothing new.
- **Change.** New `desktop/test/chat-turn.test.cjs` boots the real renderer in jsdom against a stub bridge whose
  `chat.send` replays a scripted turn, and asserts all three behaviours; `jsdom` is a devDependency. The probe lost
  its 500 ms pre-wait, its trailing dashboard click and 300 ms wait, and the `bodyCharacters`/`renderedViews` checks
  that the per-view check already implies. CI timeout 45 → 30 minutes and the redundant `if: success()` was dropped.
- **Verified.** `npm test` 88/88 (4 new); `npm run smoke` `ok:true`, 7 screens, no page errors; the smoke
  deliberate-break still yields `ok:false` naming `tools` and exit 1; reintroducing all three defects fails all
  three new subtests with exit 1. Not verified: the stub bypasses `ipc.cjs`/`agent.cjs`, jsdom is not Chromium, and
  the CI workflow still has not run on a GitHub runner.

## 2026-11-25 (i) — Desktop first-run setup

- **Problem.** A fresh install could fail on the first message: the configured Ollama model may not be pulled and
  no cloud key or microphone is set, with no guidance in the app.
- **Change.** New Setup screen (rail item, shown on first boot until finished or skipped) checks Ollama and whether
  the configured model is installed, pulls it through `POST /api/pull` with progress and a stop button, points at
  the key fields in Settings → Provider routing, runs the offline recognizer probe, and plays a voice test phrase.
  `desktop/electron/setup.cjs` builds the checklist, `providers.pullOllamaModel` streams the pull, and
  `setupDismissed` records that it is done.
- **Verified.** `npm test` 84/84; `npm run smoke` `ok:true` with all seven screens and no page errors;
  `setup:status` live on this PC (Ollama 27 ms, `qwen3:4b-q4_K_M` present, no cloud key); the recognizer probe
  returned the installed `en-US` recognizer. The pull stream, checklist and flag are unit-tested. Not verified: a
  real model download, the spoken test phrase, and clicking through the screen.

## 2026-11-25 (h) — Desktop smoke opens every screen; Windows CI added

- **Problem.** `npm run smoke` rendered only the dashboard, so a runtime error in any other screen — including the
  Conversation defects fixed in (g) — could not fail the probe.
- **Change.** `desktop/electron/main.cjs` now clicks every navigation entry, waits for that view to draw, and fails
  on the router's render-error notice, a view that never draws, or an uncaught page error; the renderer-load
  timeout is 60 s for slow CI cold starts. New `.github/workflows/desktop-ci.yml` runs `npm test`, `npm run smoke`
  and `npm run dist` on `windows-latest` for `desktop/**` changes and uploads the installer as an artifact.
- **Verified.** `npm test` 75/75; `npm run smoke` `ok:true` with all six screens (191–1970 characters) and no page
  errors, exit 0; a deliberately broken view produced `ok:false` naming that screen; the break was reverted and the
  run returned green. The workflow has not run on GitHub yet and the installer was not rebuilt for this change.

## 2026-11-25 (f) — Desktop install path is self-healing

- **Problem.** A fresh clone's `npm install` in `desktop/` did not fetch Electron's binary wherever install scripts
  are skipped, so `npm start` failed until the binary was downloaded manually.
- **Change.** `desktop/scripts/ensure-electron.cjs` runs as `postinstall`, `prestart` and `presmoke`: it verifies
  `node_modules/electron/path.txt` and the executable it names and, only when they are missing, runs Electron's own
  installer. A healthy install is a no-op. `desktop/README.md` documents the behaviour, the explicit `--check` /
  `--force` commands and `ELECTRON_MIRROR`.
- **Verified.** No-op path, missing-binary detection, the full download/checksum/extract path against a local mirror,
  download failure (exit 1, no partial state), missing `node_modules/electron` (clear message), `npm test` 58/58,
  `npm run smoke` `ok:true`, and `npm start` launching the app. A real GitHub download and the installer were not
  re-run.

## 2026-11-25 (e) — Aura T1000 Windows desktop application (Electron)

- **New application, nothing replaced.** `desktop/` now contains a standalone Windows desktop client for Aura/T1000.
  The Android app, the Next.js web app, its API routes and all existing data are untouched; the desktop app reuses
  their protocols (Ollama `/api/chat` NDJSON with `think:false` for Qwen 3, `ollama.com/api/chat`, OpenRouter SSE,
  ElevenLabs `eleven_flash_v2_5` at `mp3_44100_128`) rather than rewriting them. Branch `feature/desktop-app`.
- **Local-first routing.** `auto` probes `GET /api/tags` (2.5 s) and sends the turn to local Ollama when it answers;
  otherwise, or when local fails **before** emitting any text, the configured cloud provider runs. A stream that has
  already produced text is never retried elsewhere, so an answer cannot appear twice. Cancel aborts via
  `AbortController` and the partial reply is not stored.
- **Voice identity preserved.** Wake phrase `yo, yo, yo` and acknowledgement `I'll be back` are unchanged and the wake
  phrase is not configurable. The wake/sleep state machine lives in the main process (`wake.cjs`); recognition uses
  Windows `System.Speech` through a PowerShell helper because Chromium's Web Speech API needs a cloud service and is
  unreliable in Electron. Aura stops the recognizer while it speaks and resumes afterwards.
- **Security.** Renderer runs with `contextIsolation`, `sandbox`, no Node integration, served from a private
  `aura://app/` scheme under a strict CSP (`connect-src 'none'`). API keys live in a `safeStorage` (DPAPI) vault and
  are never sent to the renderer — it only sees names and whether they are set. Saving is refused if Windows
  encryption is unavailable. Logs are redacted (`sk-…`, `ghp_…`, bearer headers, `api_key=…`) before storage. Every
  tool except a read-only local one requires `confirmed: true`, shown as an explicit approval dialog.
- **Screens:** Overview (route, model, voice, history, system, recent activity), Conversation (streaming, stop, copy,
  speak, push-to-talk, hands-free), History (search, open, rename, confirmed delete), Tools (risk badges, parameters,
  approval), Settings (routing, models, keys, voice, context, tray, start-at-login), Diagnostics (service checks,
  recognizer probe, redacted log, export). Tray icon, close-to-tray, single instance, start-at-login.
- Automated: **58 unit tests / 0 failures** (`npm test`: routing + fallback + no-retry-after-text, wake/sleep, vault
  encryption and plaintext checks, conversation store, tool policy, redaction, ElevenLabs request, persona/context).
  `npm run smoke` launches the real app headlessly and checks navigation, bridge surface, wake phrase, tools, renderer
  isolation and rendered content. Installer built with `electron-builder` (NSIS, per-user, x64).
- **Not verified:** no OpenRouter/Ollama Cloud/ElevenLabs credentials were available, so cloud chat and ElevenLabs
  speech are unit-tested against simulated streams but were never contacted live; acoustic microphone recognition
  needs a person speaking (only the recognizer probe and the logic are tested). The installer is unsigned.
- Nothing in `android/` or `app/` was modified, built or installed for this milestone.

## 2026-11-25 (d) — production readiness validation: provider-priority defect fixed, dispatch claim hardened

- **The two full-suite failures are fixed, and they were a real defect.** `AppBuilderProviderPolicy.automaticProvider`
  ignored the saved `automaticRoutePriority` and always used the local-first default, so a cloud-first install
  still built on local Ollama and the builder's status card could name a different provider than the router would
  use. It now passes the saved order; the two tests set their cloud-first order explicitly and a new test pins the
  local-first default. Both failures were uncommitted working-tree work, not a regression against `471ef9d` and not
  environment-dependent.
- **Dispatch claim hardened (4 defects).** The claim was released after the ~5 s visibility check even when GitHub
  had not listed the run (now released only with evidence: run observed, existing run found, or nothing dispatched);
  `freshRun` bypassed the claim entirely (it now acquires it and only skips the reuse lookup); a refused dispatch held
  the claim for its full TTL (now released at once — only an ambiguous transport failure keeps it); and an immediately
  visible dispatched run was mislabelled as reused.
- **New coverage:** `RoomDispatchClaimStoreTest` (real SQLite: live claim, expiry takeover, stale-owner release,
  12-way contention) and five loopback cases (late-listed run, live claim blocks dispatch, expired claim, concurrent
  fresh runs, refused dispatch).
- Automated: targeted **10 suites / 81 tests / 0 failures**; whole suite **220 suites / 1114 tests / 0 failures /
  0 errors / 2 skipped** (was 1104 tests with 2 failures). `:app:assembleDebug` → **BUILD SUCCESSFUL**, APK 106,227,645
  bytes, not installed. Zero CI runs dispatched.
- APK verified by inspection only: `com.aura.ai.debug`, 1.0.0 (1), debug variant, minSdk 26 / targetSdk 36, DB v9 with
  all eight migrations, Hilt + `HiltWorkerFactory`, WorkManager default initializer removed, signed with the per-user
  debug key (no workspace-local keystore). Device checklist and the first-live-run procedure with a 6-run/day ceiling
  are in `NEXT_STEPS.md`. Still unverified: device DB 8→9, Hilt runtime, WorkManager execution, owner UI, and all live
  GitHub behaviour. Nothing committed; branch `directive/model-routing` @ `471ef9d`.
## 2026-11-25 (c) — pre-integration hardening: eight defects closed, DB v9

- **Worker retries are now bounded and classified.** `MissionCyclePolicy` replaces the blanket `Result.retry()`: transient network/storage failures retry 3 times, temporary GitHub failures (5xx, rate limit, API error) 2 times, and authentication, configuration, invalid-state and programming failures are reported once with bounded, secret-redacted evidence and returned as `Result.failure()`. `CancellationException` is always rethrown. The rule: a permanent failure can no longer loop in the background.
- **`KeyedMutex` is reference counted** and drops a key when its last holder or waiter leaves, under the same guard used for lookup, so the map no longer grows with every commit verified and two mutexes for one key cannot coexist.
- **Every post-claim write is owner-checked.** `pin`, `recordTests`, `recordBuild`, `resume` and `finish` are five single-statement `leaseOwner`-scoped DAO writes; a superseded attempt matches no row, gets null/false, and reports `InProgress` instead of writing a result or claiming `Verified`/`Blocked`.
- **Cross-process dispatch is durable.** DB **v8 → v9** adds `workflow_dispatch_claims` keyed by owner/repo/workflow/branch/commit; only the claim holder may dispatch, a loser observes the holder's run, and an expired claim is recoverable. The in-process mutex stays as the fast path; it is no longer the only guarantee.
- **Reuse no longer stops at the newest 30 runs.** `runFor` pages back (max 3 pages, stops at GitHub's `total_count`) only when looking for an existing run; a post-dispatch observation never pages.
- **Migration coverage:** `DatabaseMigrationSequenceTest` upgrades 5→9, 6→9, 7→9 and 8→9 with realistic rows through Room's schema validation. `SelfDevelopmentRunMigrationTest` needed the new 8→9 migration added to its path once the database became v9.
- **Owner actions are tested:** `AutonomousMissionRepositoryTest` uses the production repository over real in-memory Room with the production ledger, runner and DataStore settings — approval completes an objective from evidence, invalid transitions are ignored, a retry dispatches fresh runs while keeping earlier evidence, an objective leased elsewhere stays `ACTIVE`, and the enqueue policy is `APPEND_OR_REPLACE`.
- Automated: milestone scope **25 suites / 169 tests / 0 failures / 0 errors / 0 skipped** (was 21/140), +29 tests. Whole suite: **1104 tests, 2 failed, 2 skipped**, the two failures being pre-existing `AppBuilderProviderPolicyTest` provider-selection assertions (untouched, environment-dependent under Robolectric). `:app:assembleDebug` → **BUILD SUCCESSFUL**, `app-debug.apk` (106 MB), not installed.
- Still not verified: device DB 8→9, real WorkManager execution, Hilt runtime, owner UI, and any live GitHub behaviour (no `actions:write`, no paid-CI authorization). Nothing committed; branch `directive/model-routing` @ `471ef9d`.
## 2026-11-25 (b) — stability audit of the lease/classification work: five defects fixed

- **Audit, not new features.** Every file touched by the 2026-11-25 (a) milestone was re-read (most of it is untracked, so `git diff` only shows the six edited tracked files). Five real defects were found and fixed:
  1. A run that finished while another attempt was in the read-only preflight made the claim land on a `VERIFIED`/`BLOCKED` row, and `ledger.resume` then threw (`restart` requires `RUNNING`), which the worker turns into `Result.retry()`. Terminal runs are now replayed from `finishedOutcome` before **and after** the claim.
  2. `pin` wrote the record before renewing the lease; the runner now renews before pinning like it already did before tests and build.
  3. `verifyCandidate` swallowed `CancellationException` into a failed result, so a cancelled cycle was recorded as a `BLOCKED` run (and the old retry loop retried cancellations). It now rethrows, leaving the run `RUNNING` and resumable.
  4. `runNow` used `REPLACE`, cancelling a running verification and leaving its lease held, so the owner's action looked dead for up to 20 minutes; it now uses `APPEND_OR_REPLACE`.
  5. `approveObjective` passed the pre-update (`AWAITING_APPROVAL`) entity into `runSelfDevelopment`, which refuses non-`ACTIVE` work — an approval recorded its decision and started nothing until the next periodic cycle. It now passes an `ACTIVE` copy.
- **Room consistency now actually proven for 7→8:** `SelfDevelopmentRunMigrationTest` builds the v8 schema with Room, rewinds `self_development_runs` to the exact v7 shape, sets `user_version` to 7 and reopens through the real migration, so Room's post-upgrade schema validation runs. The existing row keeps its evidence, reads as unleased, and is immediately claimable.
- Verified as correct without change: single-statement atomic DAO updates, the insert-conflict → claim fallthrough, owner-scoped renew/release, exhaustive conclusion mapping with only three auto-retried classes, and the Hilt store binding.
- Automated: `:app:testDebugUnitTest --tests "com.aura.ai.coding.*" --tests "com.aura.ai.autonomy.*" --tests "com.aura.ai.di.*"` → **21 suites / 140 tests / 0 failures / 0 errors / 0 skipped**, exit 0 (`backups/stability-gate-tests.log`); 19 suites / 138 tests in the milestone scope (the broader pattern also matched two pre-existing di suites). +3 tests: preflight race replay, cancellation propagation, real-SQLite 7→8 migration.
- Still not verified: device DB 7→8, real WorkManager contention, Hilt runtime, live GitHub (no `actions:write`, no paid-CI authorization), and automated coverage for the two owner actions. Known and unfixed: the worker maps any exception to `Result.retry()`; cross-process same-commit dispatch still relies on GitHub's run list. Nothing committed; branch `directive/model-routing` @ `471ef9d`.
## 2026-11-25 — atomic verification lease, classified failures, baseline report

- **Baseline established first (Phase 1):** dispatch, token scope, pinning, reuse, WorkManager scheduling, Room v7, Hilt wiring, owner actions and PR generation were each read and classified as implemented / tested / mocked / missing. The two hard findings: self-development verification had **no mutual exclusion at all** (read-then-dispatch, so overlapping cycles or a cycle plus an owner action could double-dispatch), and every non-success outcome collapsed into "unverified" with no distinction between a broken change and broken tooling.
- **Atomic idempotency:** `self_development_runs` gained `leaseOwner`/`leaseUntil` (DB **v7 → v8**, additive). Acquisition is one SQL `UPDATE … WHERE id AND (lease free or expired)`, so exactly one of N racing attempts wins; `SelfDevelopmentLedger.claim` is now the only way to start work, a loser gets `Outcome.InProgress` and the objective is left `ACTIVE` untouched. `LEASE_MS = 20 min` (longer than one 15-min workflow wait), renewed before each paid step, with `finish` and the owner's fresh-run override releasing it; a killed process is recovered by lease expiry with every recorded result intact. The reuse lookup and POST are additionally one step under a per-candidate `KeyedMutex`, so two objectives verifying the same commit cannot both dispatch.
- **Honest failure classification:** new `FailureClass` + `GitHubApiException` + `FailureClassifier`. A concluded `failure` is `CODE`; `startup_failure`, `cancelled`, `timed_out`, `stale`, `action_required`, `skipped/neutral`, still-queued and still-running timeouts, wrong-code runs, 401/403, 429/rate-limited, 5xx and other API errors each get their own class plus the observation behind it. Exactly one automatic retry, and only for `RUNNER_OUTAGE`/`UNAVAILABLE`/`INFRASTRUCTURE`; only `CODE` may queue a development gap, so tooling failures can no longer become "the code is broken".
- Automated: `:app:testDebugUnitTest --tests "com.aura.ai.coding.*" --tests "com.aura.ai.autonomy.*" --tests "com.aura.ai.di.DatabaseMigrationTest"` → **18 suites / 135 tests / 0 failures / 0 errors / 0 skipped**, exit 0 (`backups/lease-and-classification-tests.log`). New: `SelfDevelopmentLeaseTest` (4, Robolectric + real in-memory Room: 12 simultaneous claims → exactly one owner), `VerificationFailureTest` (7), runner concurrency/retry/classification (+6), policy classification (+7), lease policy (+4), loopback concurrent dispatch → one POST and rate-limit classification (+2), 7→8 migration (+1).
- **Phase 2 item 2 (real GitHub) is blocked, not done:** no `actions:write` token and no authorization to spend paid CI, so nothing was dispatched to the real API. **Not verified:** device DB 7→8, real WorkManager contention, Hilt runtime, the mission-repository `InProgress` wiring and both owner actions (no Room/Hilt test). Nothing committed; branch `directive/model-routing` @ `471ef9d`.
## 2026-11-24 (c) — owner can force a fresh CI run for a commit whose reused run failed

- Reuse is still the default, but a failed or cancelled run is no longer final. `ICodingRepository.buildProject`/`runTests` (and `verifyCandidate`) take `freshRun`, which skips the reuse lookup and dispatches one new run for the same pinned commit; the new run is then held to the same `head_sha`, branch, workflow and stale-run rules, so only it can verify the commit.
- The owner's instruction is durable: `self_development_runs.freshVerification` (DB **v6 → v7**, additive `ALTER TABLE ... DEFAULT 0`) is read by the runner, so an attempt resumed after a restart still dispatches instead of falling back to the failed run. `SelfDevelopmentRunPolicy.reopenForFreshVerification` turns a `BLOCKED` run back into `RUNNING`, clearing the stop reason/gap/finish time, keeping the pinned commit and any result already recorded, and restarting the start budget because the attempt was requested by the owner.
- Owner action: `AutonomousMissionRepository.retryWithFreshVerification(id)` (ViewModel + a "Verify again with a fresh CI run" button in the new "Blocked objectives" dashboard section). It only accepts a blocked self-development objective with a blocked run, records a `DECISION` line naming the previous stop, and merges/deploys nothing; a second failure is still reported as blocked.
- Automated: `:app:testDebugUnitTest --tests "com.aura.ai.coding.*" --tests "com.aura.ai.autonomy.*" --tests "com.aura.ai.di.DatabaseMigrationTest"` → **16 suites / 104 tests / 0 failures / 0 errors / 0 skipped**, exit 0 (`backups/fresh-run-override-tests.log`); +5 tests: loopback reuse-vs-forced-run over a real server (0 POSTs then 1), runner re-verify of a blocked commit with `freshRun = true`, two policy re-open cases, and the 6→7 migration.
- Not verified: the DB 6→7 migration and the new dashboard section on a device, any live forced dispatch (no `actions:write` token), and the mission-repository wiring (no Room/Hilt test for it). Nothing committed; branch `directive/model-routing` @ `471ef9d`.
## 2026-11-24 (b) — review pass on the preflight and per-commit reuse

- Collapsed the duplicated plumbing behind this pass: the two run lookups (`newestRunFor` any-age and `latestWorkflowRunSummary` age-filtered) are one `runFor(..., notBefore)`, the three hand-built authenticated GETs (`getJson`, `getContentFile`, preflight `getSnapshot`) go through one `getSnapshot`, and the three base64 contents decoders are one `decodeContents`. `WorkflowRunSummary.updatedAt` (parsed, never read) is gone. Endpoints, query parameters, selection rules and preflight messages are unchanged; the class is 1077 → 1034 lines.
- The preflight stays in `GitHubCodingRepository` deliberately: it is a read-only user of the repository's token, base-URL seam, candidate resolution (including the branch-head rule for bare SHAs) and workflow listing, so extracting it would either duplicate those or add a gateway/adapter with the same coupling.
- Automated: `:app:testDebugUnitTest --tests "com.aura.ai.coding.*" --tests "com.aura.ai.autonomy.*"` → **15 suites / 95 tests / 0 failures / 0 errors / 0 skipped**, exit 0 (`backups/fresh-eyes-review-tests.log`), i.e. the same counts with nothing skipped or relaxed.
- Still not verified: real GitHub responses and token scopes, device DB 5→6 migration, Hilt runtime. Nothing committed; branch `directive/model-routing` @ `471ef9d`.
## 2026-11-24 — dispatch preflight before approval, idempotent verification per commit

- A self-development run can no longer start blind. New `ICodingRepository.preflightVerification` proves, read-only, that the candidate branch resolves, that exactly one active test workflow and one active build workflow exist and declare `on: workflow_dispatch` (checked by reading each workflow file at the candidate branch), and that the saved token can start them (classic: `repo`/`public_repo` scope from `x-oauth-scopes`; fine-grained: repository `push`/`maintain`/`admin`, the closest proxy GitHub exposes). Every missing piece is collected into one actionable sentence, so the owner sees it once instead of after a dispatch loop.
- The runner checks this **before** creating a run record, so a preflight failure spends none of the run's three starts and returns `Blocked(retryable = true)`; the mission repository then returns the objective to `AWAITING_APPROVAL` instead of a terminal BLOCKED, so fixing the token or branch and approving again retries. Preflight failures queue no development gaps — they are configuration, not evidence about code.
- Verification is now idempotent per commit: `verifyCandidate` reads the newest run for exactly that workflow and `head_sha` before dispatching and observes it instead of starting a second run. Reuse is recorded (`WorkflowVerification.reusedExistingRun`) and the run id/URL flow into `BuildResult`/`TestResult` and into the durable checkpoints (`... at <sha> (run 42: <url>)`). A retry after a timed-out dispatch therefore makes exactly one POST for that commit.
- Automated: `:app:testDebugUnitTest --tests "com.aura.ai.coding.*" --tests "com.aura.ai.autonomy.*"` → **15 suites / 95 tests / 0 failures / 0 errors / 0 skipped**, exit 0 (`backups/idempotent-verification-tests-3.log`). New coverage includes the preflight happy path and its three failure modes against the loopback server, the `workflow_dispatch` parser, reuse of a finished run with zero dispatches, and one-dispatch-total across a timeout and retry.
- Known limits: reuse searches the newest 30 runs of that workflow on the branch, so a much older run can still be dispatched again; and an existing failed/cancelled run is reused, by design, rather than re-bought. Still not verified: real GitHub responses and token permissions, device migration, Hilt runtime. Nothing committed; branch `directive/model-routing` @ `471ef9d`.
## 2026-11-23 (f) — remote verification now exercised end-to-end against a loopback GitHub

- New `GitHubRemoteVerificationServerTest` runs a real HTTP server on `127.0.0.1` and points `GitHubCodingRepository` at it through a new `internal var apiBaseUrl` seam (production default unchanged: `https://api.github.com/`). The dispatch → poll → `head_sha` path therefore executes over OkHttp instead of an interceptor stub, with only a placeholder credential.
- Three cases: a `queued` run that later completes (`completed/success`, one check passed, two polls, one dispatch on the candidate branch); a green run for a **different** `head_sha` (never accepted — "No GitHub Actions run matched", that run's URL absent); and an hour-old green run returned first alongside the freshly dispatched `queued` run (the stale success is not reused; verification times out as "did not finish" and reports the new run only).
- The fake server is written on `java.net.ServerSocket` because `com.sun.net.httpserver` is not on the Android unit-test compile classpath; no dependency was added. The placeholder token is required by `mutate`, which still refuses to dispatch without one — the check was not weakened.
- Automated: new suite **3 tests / 0 failures**, exit 0, BUILD SUCCESSFUL (`backups/remote-fake-server-tests-5.log`); `--tests "com.aura.ai.coding.*" --tests "com.aura.ai.autonomy.*"` → **15 suites / 84 tests / 0 failures / 0 errors / 0 skipped**, exit 0 (`backups/remote-fake-server-suite.log`), i.e. the previous 14 suites / 81 tests plus this file.
- Still not covered locally: a real GitHub API/Actions response (the fake's shapes are faithful, not authoritative), a token's actual `actions:write`/workflow permissions, real runner matrices and job logs, real rate limiting/5xx/skew, plus the device, Hilt runtime and DB 5→6 migration. Nothing committed; branch `directive/model-routing` @ `471ef9d`.
## 2026-11-23 (e) — six-stage pipeline replaced by a checkpointed run record

- The persistent six-stage pipeline (lease, attempt budget, dependency chain, 6-value status enum, 17-column table) is gone. Self-development verification is now **one ordered run with durable checkpoints**: `self_development_runs` stores the branch, the pinned `candidateSha`, the real test and build results, a gap kind and the stop reason, each written as soon as it exists. A resume re-enters the steps and skips what is already recorded; a finished run is replayed from its record.
- Kept: the pinned-SHA rule, evidence-gated completion (`SelfDevelopmentRunPolicy.verified` refuses without the commit plus both real results), the owner-approval gate, the append-only activity log, and the existing `WorkflowVerificationPolicy`. Dropped: `LEASE_MS`, per-stage attempts, `dependsOnStage`, `GoalEnginePolicy`/`PersistentGoalEngine`/`GoalStore`/`AutonomousTaskEntity`, `settleFinishedPipeline`, `Outcome.Idle` and the startup recovery pass.
- Why: the lease (10 min) was shorter than a legitimate run (up to 30 min) while the worker fires every 15 min, so a working run could be requeued and re-dispatch a paid workflow for the same commit; the stage table also created the stuck-mission bug that `settleFinishedPipeline` existed to patch.
- Schema: database **v5 → v6** via additive `SelfDevelopmentRunMigration5To6`; the old `autonomous_tasks` table is left in place, unused, and never dropped or rewritten.
- **Measured change:** main code −207 lines (503 lines of engine/store/entity/module plus the runner and repository edits become 394 + a 208-line runner), tests −106 lines, and the stage state space is gone.
- Automated: `:app:testDebugUnitTest --tests "com.aura.ai.autonomy.*" --tests "com.aura.ai.coding.*"` → **14 suites / 81 tests / 0 failures / 0 errors / 0 skipped**, exit 0, BUILD SUCCESSFUL (`backups/checkpointed-run-tests-4.log`). `:app:testDebugUnitTest --tests "com.aura.ai.di.DatabaseMigrationTest"` → **4 tests / 0 failures**, exit 0 (`backups/checkpointed-run-migration.log`), including the new 5→6 case.
- Not verified: live GitHub read/dispatch (no token), on-device 5→6 migration, Hilt runtime. Nothing committed; branch `directive/model-routing` @ `471ef9d`.
## 2026-11-23 (d) — review pass: one verification path, evidence-required completion

- Deleted the duplicate, unleased verification path: `SelfDevelopmentWorkspace.attempt()`, `SelfDevelopmentPolicy.Outcome`/`StageEvidence`/`evaluate`, `Plan.requiredChecks` and `BuildResult.summary()`. `SelfDevelopmentRunner` (stages leased through `takeNext`) is now the only way a self-development result is produced.
- Deleted remaining dead API: `GoalEnginePolicy.DEFAULT_STAGES` (its default pipeline contained the always-blocked `EXECUTE`; `stages` is now required), `GoalStore`/DAO `allTasks` and `recentActivity`, `PersistentGoalEngine.recentActivity`, `WorkflowVerificationPolicy.recordLine`.
- Closed the completion holes: `complete` rejects blank evidence; RECORD blocks without durable build and test results; the repository no longer completes RECORD itself; a review tap no longer completes a self-development objective; and `settleFinishedPipeline` clears a mission left ACTIVE after a fully finished pipeline, completing only from a non-blank RECORD result and marking blocked/failed work BLOCKED.
- Automated: `:app:testDebugUnitTest --tests "com.aura.ai.autonomy.*" --tests "com.aura.ai.coding.*"` → 15 suites / **85 tests / 0 failures / 0 errors / 0 skipped**, exit 0 (`backups/review-pass-tests-2.log`). One first-run failure was an in-memory fake ordering mismatch (now mirrors the Room query); no assertion relaxed. Not verified: live GitHub, Hilt runtime, device. No schema change. Nothing committed; branch `directive/model-routing` @ `471ef9d`.
## 2026-11-23 (c) — gap detection wired to observed evidence

- `queueDevelopmentGaps` now has a real caller. When an approved self-development run blocks, `AutonomousMissionRepository.queueGapsFromBlockedRun` passes the stage's observed signal (build failure → `BUILD_FAILED`, failing tests → `TESTS_FAILED`, zero tests → `NO_TESTS`, unresolvable candidate or exhausted tooling → `UNVERIFIED_CANDIDATE`) plus the results of a new read-only inspection pass (`DevelopmentGapInspection`: repository metadata, candidate-branch resolution, and `README.md`/`TODO.md`/`docs/TODO.md`/`docs/NEXT_STEPS.md` marker reads).
- The inspection never dispatches a workflow or writes anything, and produces no signal when the target, repository or file cannot be read, so no task is invented. Every queued gap remains approval-gated and deduplicated by its stable `sourceKey`; the inspection summary is recorded as a durable decision.
- Automated: `:app:testDebugUnitTest --tests "com.aura.ai.autonomy.*"` → 10 suites / **57 tests / 0 failures / 0 errors**, exit 0 (`backups/gap-wiring-tests-2.log`). Not verified: live GitHub reads, Hilt runtime, device. No schema change. Nothing committed; branch `directive/model-routing` @ `471ef9d`.
## 2026-11-23 (b) — goal engine now really runs the self-development pipeline

- Approved self-development objectives are now executed stage by stage through `PersistentGoalEngine`: `takeNext` persists RUNNING + a 10-minute lease and counts the attempt before any work, then the real result is written with `complete`, `fail` (tool could not run, bounded 3-attempt retry) or `block` (missing branch/workspace, failed build, failing or zero tests, no pinned commit). The old path that wrote completed stages without leasing them (`persistStages`) is gone.
- New `SelfDevelopmentRunner` owns that loop; `SelfDevelopmentWorkspace` exposes the per-stage primitives and keeps `attempt()` as a facade. `AutonomousMissionRepository.runCycle` resumes an ACTIVE self-development objective that still has pending/leased stages, so an interrupted run is resumed after its lease expires or blocked when its attempts are spent — a blocked pipeline is never retried.
- Automated: `:app:testDebugUnitTest --tests "com.aura.ai.autonomy.*"` → 9 suites / **53 tests / 0 failures / 0 errors**, exit 0 (`backups/goal-engine-running-tests-2.log`). New test kills a run mid-TEST, checks the surviving lease, then verifies resume re-tests the same pinned SHA and completes all stages; a second test verifies the budget-spent case blocks on recovery.
- Not verified: real process death on a device, live GitHub Actions dispatch, the Hilt graph at runtime. Nothing committed; branch `directive/model-routing` @ `471ef9d`.
## 2026-11-23 — master directive pass 2: candidate verification + persistent goal engine

- GitHub build/test verification now targets the exact candidate: the workflow is dispatched on the resolved review branch, the branch's commit SHA is pinned before dispatch, and only a run whose `head_sha` matches counts. Missing, queued, cancelled, timed-out, stale or wrong-commit runs are `UNVERIFIED`; the default branch is never substituted, and a bare SHA is accepted only when it is a branch head.
- New persistent goal engine: Room-backed task pipeline (`autonomous_tasks`, unique per objective+stage) and append-only activity/decision log (`autonomous_activity_log`), database v5 via additive migration. Restart recovery re-queues an interrupted stage once or blocks it when its 3-attempt budget is spent; completed stages never re-run; blocked/failed stages stop the pipeline.
- Self-development verifies `aura/self-dev-*` branches and their pinned commits only, and reports the candidate SHA in its evidence. `DevelopmentGapPolicy` turns observed build/test/read signals into deduplicated, approval-gated development tasks; nothing is auto-merged or deployed.
- Automated: **447 tests, 0 failures, 2 skipped** (`backups/directive2-full.log`). Not verified: live GitHub Actions dispatch, device migration 4→5, APK install. Nothing committed; branch `directive/model-routing` @ `471ef9d`.
## 2026-11-22 (b) — master directive pass 1: real remote build/test + tailnet acceptance

- `GitHubCodingRepository.buildProject`/`runTests` are no longer "not configured" stubs: they dispatch the repo's `build`/`test` GitHub Actions workflow (`workflow_dispatch`), poll the run (15 s interval, 15 min cap) and map it through `WorkflowVerificationPolicy`. Unfinished runs are unverified, never passes; aggregate conclusions are recorded as one honest check.
- `LmStudioEndpointPolicy` now accepts Tailscale `100.64.0.0/10` (it previously refused the directive's own `100.119.117.56:1235` endpoint). `WindowsDesktopAgentClient` delegates to the shared private-address policy.
- LM Studio address/model defaults were deliberately **not** changed: the existing guard test requires no assumed model. The owner saves the tailnet endpoint and `wizardlm-7b-uncensored` in Settings.
- Automated: 416 tests, 0 failures, 2 skipped. Unverified: live GitHub Actions, device, tailnet. No commit; APK rebuilt, not installed.
## 2026-11-22 — local-first routing + OpenAI GPT Image (branch `directive/model-routing`)

Automatic routing is now a saved, configurable order that defaults to local-first (Ollama → LM Studio → Ollama Cloud → cloud). Tailscale's 100.64.0.0/10 is treated as a private network, so the phone's local recovery paths still apply on a tailnet. Explicit image creation can use OpenAI GPT Image (current model, create + edit) via a key stored only in the phone's encrypted store, selectable in Settings next to OpenRouter. Verified by unit tests (369 run, 0 failures, 2 skipped); no device, tailnet, or live-OpenAI check was possible. See `AI_HANDOVER.md` for details and open owner decisions (WizardLM tag, image-edit UI, merge approval).
## 2026-11-21 — Issue #21 Phase 6: income opportunity evaluation (policy + 13 tests)

- Placed under income, rank 1 in `MasterMissionPolicy` (PR #20 uses the same ordering): new `finance/income/IncomeOpportunityPolicy.kt` is the audit's Phase 6 deliverable — opportunity evaluation with lawful-requirements, cost and risk fields — as a deterministic, credential-free policy.
- Fixed verdict order: `BLOCKED` (invalid identity/currency/cost, no lawful requirement, or a "guaranteed/risk-free" claim) → `NEEDS_BUDGET` (no approved budget, or cost above it) → `INSUFFICIENT_EVIDENCE` (no verified demand evidence) → `HIGH_RISK` (unresolved high-severity risk) → `WORTH_TESTING`.
- No money path exists: no network, no credentials, no database, no payment provider, no spend. A caller-supplied monthly figure is printed as an unverified estimate labelled "not earnings" and never affects the verdict; the report states "No revenue has been earned and no money has been spent."
- Checks: `:app:testDebugUnitTest --tests "com.aura.ai.finance.*"` → **BUILD SUCCESSFUL in 14m 10s**, exit 0, **1 suite / 13 tests / 0 failures / 0 errors / 0 skipped** (`backups/issue21-phase6-income-tests.log`).
- **Not verified / not done:** nothing in the app calls the policy yet (no income UI, no persistence, no customer or market data), the full module suite was not run, and there is **no revenue, customer or product**. Nothing committed or pushed.

## 2026-11-21 (later) — approved APK installed; real backtest accepted on the Honor

- Approved APK `c1ded21a…013a8c2f1` re-hashed locally (exact match), then `adb install -r` → **Success**, exit 0. Device: `CRT-NX1` via mDNS at `192.168.8.6:44769` (old `192.168.8.17:44343` no longer answers). `firstInstallTime` unchanged (2026-10-30 01:25:43), `lastUpdateTime` 2026-11-21 17:28:19 — data preserved.
- Chat header render confirmed on-device: `Aura AI` title plus `LM Studio · qwen/qwen3.5-2b` provider line, both complete.
- Trading → Backtest card: heading and disclaimer render; `1h` selected; **Run backtest on BTCUSDT** produced a real result over 500 bars: `9 closed trade(s) · INSUFFICIENT_EVIDENCE · not earnings`, total return **-14.82%** vs buy-and-hold **-22.99%**, max drawdown 17.85% vs 30.89%, win rate 0.00%, average trade -164.71, first half -6.90% (4 trades), second half -7.87% (4 trades), and the screen's own verdict "Only 9 closed trade(s); at least 12 are needed before a return figure means anything." No order placed.
- **Defect:** only `15m`/`1h`/`4h` are visible or in the accessibility tree; the `1d` chip is clipped off the plain `Row` at 411 dp, so daily backtests cannot be selected.
- Dump saved: `android/app/build/acceptance/ui-backtest-2026-11-21.xml`. No source changed; no tests run in this pass (last verified: 11 suites / 49 tests). Nothing committed or pushed.

## 2026-11-21 — debug APK built for the backtest UI (not installed)

- `./gradlew :app:assembleDebug --offline --max-workers=1 --console=plain` → **BUILD SUCCESSFUL in 4m 56s**, `EXIT=0`, 42 actionable tasks (4 executed, 38 up-to-date); log `backups/assemble-debug.log`.
- Artifact: `android/app/build/outputs/apk/debug/app-debug.apk`, **105,912,794 bytes**, SHA-256 **`c1ded21a5692655e28ac20734be296dfb23d6bdde81a4b41b901427013a8c2f1`**, applicationId `com.aura.ai.debug`, versionCode 1 / versionName 1.0.0.
- `apksigner verify --print-certs` passes; signed with the `auraLocalDebug` key from `.android-aura-userhome/debug.keystore` (cert SHA-256 `59df53c4…7da3a3b`), so `adb install -r` can preserve app data.
- **Not verified:** nothing on a device — not installed, not launched, backtest card never rendered, no backtest run in the app. No tests were run in this session. Nothing committed or pushed.

## 2026-11-22 (session 2, part 3) — backtest reachable from the Trading screen

- `TradingViewModel` now injects `TradingBacktestService` and exposes `runBacktest()` with `backtestInterval`/`backtestRunning`/`backtestMessage`/`backtestReport`; `TradingScreen` gained a "Backtest · simulated only" card (15m/1h/4h/1d selector, run button, disclaimer first, full rendered report).
- Public boundary kept narrow: `BacktestSummary` + `summarize(symbol, interval)` are public; `BacktestRequest`, `BacktestResult` and every engine model stay `internal`. `TradingBacktestService`, `BinanceHistoricalPriceRepository` and the `HistoricalInterval` enum became public only because the public ViewModel/UI state must not expose internal types.
- The first compile failed with `'public' function exposes its 'internal' parameter type 'TradingBacktestService'` (`TradingViewModel.kt:60`); fixed with the facade rather than by widening the engine or the models.
- Checks: `:app:compileDebugKotlin` **BUILD SUCCESSFUL in 29s**, exit 0 (`backups/issue21-phase7c-ui-compile.log`); `:app:testDebugUnitTest --tests "com.aura.ai.trading.*"` **BUILD SUCCESSFUL in 57s**, exit 0, **11 suites / 49 tests / 0 failures / 0 errors / 0 skipped** (`backups/issue21-phase7c-ui-tests.log`).
- **Not verified:** the card as rendered — no Robolectric/Compose harness exists, no APK was built and no device is attached. `assembleDebug` not run. Nothing committed or pushed.

## 2026-11-22 (session 2) — historical market data retrieval wired to the backtest engine

- The backtest engine had no price source, so it was unreachable from the app. Added `BinanceHistoricalPriceRepository` (credential-free `data-api.binance.vision/api/v3/klines`, 15 s timeout, cancellation-aware) and `TradingBacktestService` (`BacktestRequest` → fetch → validate → `TradingStrategyBacktester.evaluate`).
- Public read-only endpoint: no `SecureStorage` secret is read, no API-key header is sent, and the class cannot place an order. Tests assert `X-MBX-APIKEY`/`Authorization` are absent and `api.binance.com` is never contacted.
- Parser moved from `org.json` to kotlinx.serialization: `org.json` is an Android stub that does not exist in JVM unit tests, so the first version could not be tested at all (11 tests failed with "not mocked"). Fail-closed validation now covers out-of-order candles, incomplete rows, invalid prices/open times, empty series, bad symbols and limits below 4.
- `BinanceDemoTradingRepository.normalizeSymbol` now delegates to the shared `BinanceSymbolPolicy` (same regex and message) and its `executeCancellable()` helper is `internal` so the new repository reuses it instead of duplicating cancellation handling.
- Tests: `./gradlew :app:testDebugUnitTest --tests "com.aura.ai.trading.*" --offline --max-workers=1` → **BUILD SUCCESSFUL in 1m 2s**, `EXIT=0`, **11 suites / 49 tests / 0 failures / 0 errors / 0 skipped** (11 new: repository 7, service 4). Log `backups/issue21-phase7b-kline-tests.log`.
- Live payload checked with curl (read-only): HTTP 200, 908 bytes, 5 bars in the documented 12-field shape — the real payload matches the parser contract.
- **Not verified / not done:** no UI calls the service, no `assembleDebug`, no device test, no order placed, nothing committed or pushed. The final candle may still be forming and is not dropped automatically.

## 2026-11-22 — historical backtest engine added (demo-only, not wired to the app)

- Trading previously had live paper trading only (`BinanceDemoTradingRepository` + `SpotPositionCalculator`); no rule could be evaluated against a price series. Docs §6 Phase 7 named the missing harness.
- New `trading/backtest/` package (5 files, all `internal`): validated `PriceBar` series, `BacktestCosts` (fee + spread + slippage), a replay engine that fills a decision at the **next bar's open** (no look-ahead), `MovingAverageCrossStrategy`, `BuyAndHoldBenchmark`, `OverfittingScreener` and a report whose first line is a simulation disclaimer.
- Costs are charged against the trader on both sides. Flat market, 1,000 capital: 0.1% fee → **−1.999**; 20 bps spread + 10 bps slippage, no fee → **−3.992**. Zero-cost runs are labelled an upper bound.
- Overfitting screens: fewer than 12 trades (or 3 per half) → `INSUFFICIENT_EVIDENCE`; profit only in the first half, second half under half the first, one trade > 60% of gross profit, or losing to buy-and-hold → `FRAGILE`; otherwise `CONSISTENT`, explicitly not proof of an edge.
- Honest output: profit factor `null` (printed "not defined (no losing trade)") when nothing lost, `Locale.ROOT` percentages, and "not earnings, not a live-trading record, not a prediction" in every report.
- Tests: `./gradlew :app:testDebugUnitTest --tests "com.aura.ai.trading.*" --offline --max-workers=1` → **BUILD SUCCESSFUL in 39s**, `EXIT=0`, **9 suites / 38 tests / 0 failures / 0 errors / 0 skipped** (16 new: engine 9, screener 7; the 22 existing trading tests unchanged). Two earlier attempts failed on test arithmetic (capital defaulted to 10,000; fee-only config still paid default spread/slippage) and were fixed in the tests.
- **Not verified / not done:** no historical OHLCV source, no UI or repository entry point, no `assembleDebug`, no device test, no live or real-money trading. Nothing was committed or pushed.

## 2026-11-19 — approved APK installed; on-device acceptance pass

- Installed the owner-approved APK (`125e6bb4…935d89ab`) with `adb install -r`; device `base.apk` hashes identically, signer `1889aa1e` unchanged, app data preserved. Pre-install backup: `android/app/build/backup/aura-data-preinstall-2026-11-19.tar` (10.4 MB incl. prefs + Room DB).
- Dashboard: honest and accurate about the LM Studio check (`never`), connection status and `Current response source: ollama · qwen3:4b-q4_K_M`; provider row follows explicit selection. Defect: in automatic mode the Provider/Model rows name the LM Studio model although the cloud provider was tried first and local Ollama actually answered.
- LM Studio flows: check, discovery and Save & use all fail honestly (timeout) — **blocked by the loopback-only bind** (PC serves on 1235, app targets 1234, phone cannot reach either). Their error copy wrongly says "Ollama"; chat shows `Unexpected response from Ollama: unexpected LM Studio response`.
- Chat: two turns through the real fallback chain answered by local Ollama (`CLOUDOK…`, `TURN2…`). Chat header **fails visually**: title clips to `A`/`ur` and the provider/model line is missing.
- Build tab claims `Local LM Studio connected` while the server is unreachable — false positive.
- Owner-facing incident: stray automated taps opened the dialer and a carrier USSD data-bundle prompt; it was cancelled, but MTN sent an R10 credit/R11.10 deduction SMS. Reported for the owner to verify.
- Device settings now: provider **Automatic (online first)** (was explicit cloud), LM Studio model `qwen/qwen3.5-2b` saved, hands-free ON.

## 2026-11-19 — phone still cannot reach LM Studio (read-only check)

- From the Honor (`adb shell curl`): `192.168.8.18:1235/v1/models` and `:1234/v1/models` both fail to connect (code 000 after 8 s), while `192.168.8.18:11434/api/tags` returns HTTP 200 in 0.05 s — the phone's LAN path is healthy, only LM Studio's port is unreachable.
- LM Studio (`Bionic.exe`, pid 2980) listens on **127.0.0.1:1235 only**; `/v1/models` is HTTP 200 locally but dead on the LAN IP even from the PC. No inbound firewall rule exists for TCP 1235 or 1234, Private profile is enabled and the Wi-Fi is Private.
- Blockers: enable LM Studio's local-network serving toggle, then add a Private-profile inbound allow rule for **1235** (or **1234** if the port is changed to match the app default). Nothing was changed on the phone or PC.

## 2026-12-06 — Build-tab timing test prepared, not measured

- Phone back on adb (`CRT-NX1`, wlan0 `192.168.8.6`). Phone-side gate to LM Studio FAILS: `192.168.8.18:1235` times out (dropped), nothing listening, no LAN allow rule; ping 100 % loss.
- Firewall confirmed as the LAN blocker: a test listener on `0.0.0.0:1236` answered loopback but the phone could not connect to `192.168.8.18:1236`.
- `adb reverse tcp:1236 tcp:1236` works (phone → `127.0.0.1:1236` gave http=200 in 2 ms), and `LmStudioEndpointPolicy` permits loopback, so the timing test needs no firewall change.
- Added `tools/lmstudio-probe-counter.py` (counts probe connections; serve/hold modes) and `tools/measure-build-probe.sh` (tunnel/untunnel/gate/measure; taps only exact `Refresh connection`, exits 3 otherwise). Both verified without installing; `-t`→`-s` adb flag bug fixed in this script and in `tools/install-approved-aura.py`. The script was moved out of `android/app/build/acceptance/` into `tools/` so `gradle clean` cannot delete it, with its UI dump and counter log now in `tools/test-ui/` (ignored via `/tools/test-ui/`); modes and guards unchanged, and a follow-up review dropped the then-dead repo-root lookup and the duplicate output-dir creation.
- Measurement itself blocked: installed app is the 2026-11-21 build (pre-single-attempt), and `60d5d626…` is not approved for install.

## 2026-12-06 — debug APK rebuilt

- `:app:assembleDebug` BUILD SUCCESSFUL (3m 28s). New `app-debug.apk` 106,943,244 bytes, SHA-256 `60d5d626c960e324162fc162edb81677db943619157e79e83ec4afa86efdfa35`; supersedes the stale `0d5aafa9…`.
- Includes the single-attempt status probe and the `lmStudioBackendStatus` probe-lambda cleanup: compiled classes are newer than both edited sources, and the removed `has not been checked yet` branch text is absent from all packaged dex files.
- Identity unchanged: `com.aura.ai.debug` 1.0.0, label `Aura AI`, signer `59df53c4…`. **Not installed**; approval of the hash above is still needed.

## 2026-12-06 — compare-only path reviewed

- Fixed the hash-free compare crash (`approved_hash[:8]` on `None`; folder now falls back to the candidate hash). Simplified argument parsing to one arity check, one `ADB` constant, no extra `getprop ro.serialno` call, and `run-as id` moved to install-only.
- Compare mode's eight emitted commands were inspected with a stubbed `subprocess.run`: `getprop`, `pm path`, `pull`, `dumpsys`, plus local `apksigner`/`aapt` — no `install`, `uninstall`, `force-stop`, `exec-out`, `run-as`, `tar`, `push`. Phone was stubbed, so this is a command-list guarantee, not device evidence.
- Nothing installed; candidate hash still unapproved; APK on disk is still `0d5aafa9…`.

## 2026-11-19 — install gated by a scripted certificate check

- `tools/install-approved-aura.py --compare-only <serial> <apk>` verifies the candidate's signer, package and label, pulls the installed `base.apk`, verifies the same signer on it, and exits 0 without modifying the phone. The hash argument is optional there — it prints `candidateSha256` to approve — but still enforced when supplied, and mandatory for install mode. The full run (same command minus the flag) then backs up app data + the replaced APK, installs, and re-verifies hashes and `firstInstallTime`.
- Rollback: reinstall `<backup>/installed-before.apk`, or uninstall → reinstall → `run-as … tar -xf -` with `<backup>/private-data.tar`. The fresh backup from that run matches the phone; the 2026-11-19 tar is the older fallback.
- Dry check with no device passed hash + candidate identity and stopped at the device assert; nothing installed.

## 2026-11-19 — Build-tab connection mapping simplified

- `lmStudioBackendStatus` now takes a probe lambda instead of a nullable result, removing the unreachable "not checked yet" state and the caller's duplicated blank-model gate; no model means `UNKNOWN` with no network call.
- `AppBuilderLmStudioStatusTest` 6 → 4 tests: default-value and impossible-state tests dropped, blank-model case now also asserts the probe never runs. Focused run BUILD SUCCESSFUL, **6 suites, 35 tests, 0 failures, 1 skipped**.
- Open judgement call: the probe populates `availableModels`, so the Build tab now shows a model dropdown for LM Studio where it previously showed none.

## 2026-11-19 — Build-tab probe is one attempt

- `LmStudioRepository.listModels` gained `maxAttempts` (default 2); `AppBuilderRepository`'s status probe now passes `maxAttempts = 1`, so an unreachable server costs one 3 s attempt instead of ~6.4 s. Chat and the Settings model test keep their retry.
- Tests: 2 new in `LmStudioRepositoryHttpTest` (single attempt = 1 request; default = 2). Focused run BUILD SUCCESSFUL, **6 suites, 37 tests, 0 failures, 1 skipped** (opt-in live test).
- The previously handed APK (`0d5aafa9…`) predates this tweak; a rebuild and new hash are needed before install. First test attempt failed offline on uncached Robolectric/AndroidX-test artifacts; the networked rerun cached them.

## 2026-11-19 — debug APK built for approval, not installed

- `:app:assembleDebug` → BUILD SUCCESSFUL (33m 17s), `app-debug.apk` 106,560,782 bytes, versionCode 1 / versionName 1.0.0.
- SHA-256 `0d5aafa9ff5cb49dcacb9363b66d782d6a6245e086a1e628bddf58ca02410233` — awaiting owner approval; nothing installed. Signer cert SHA-256 starts `59df53c4…`, which differs from the previously recorded `1889aa1e`; compare certs before installing and keep the 2026-11-19 data backup.
- Dex contains the new Build-tab strings, so the LM Studio error wording, chat header, dashboard rows and Build tab state are all in this build; on-device behaviour is still unverified.

## 2026-11-19 — LM Studio acceptance blocked before UI work

- LM Studio still listens on **127.0.0.1:1235 only**; `192.168.8.18:1235/v1/models` fails from the PC itself, and nothing listens on 1234. No inbound firewall rule exists for either port (Private profile ON, Public OFF).
- The handset is not available: `adb devices` empty, `adb connect 192.168.8.17:44343` times out, no mDNS services. No UI flow was driven (Test / find models, Save & use, last-successful line, two-turn chat all untested).
- Prerequisites: LM Studio LAN serving on 1234 (matches the saved address) or 1235, a Private-profile inbound allow rule for that port, and wireless debugging back on. Reachability is gated by a phone-side `/v1/models` check before any tap.

## 2026-11-19 — Build tab reports honest LM Studio state

- The Build tab claimed `Local LM Studio connected` from settings alone. `AppBuilderBackendStatus` now carries `AppBuilderConnection` and the LM Studio route performs a real `GET /models` probe (3 s timeout): parsed 2xx → connected (ready only if the model is listed), failure → unreachable with the LM Studio-named error, no probe → unknown. Hosted/automatic routes stay unknown because no call is made.
- Screen text: `connected · local inference` only when verified and ready, otherwise `reachable · <model> is not available`, `unreachable`, or `status unknown`; neutral colour for unknown.
- Tests: new `AppBuilderLmStudioStatusTest` (6) plus existing provider policy (12) → BUILD SUCCESSFUL, **2 suites, 18 tests, 0 failures**. Installed APK predates the change.

## 2026-11-19 — dashboard rows follow the router's route

- Automatic mode advertised `Automatic routing` + the LM Studio model while the request tried cloud first and Ollama answered. The dashboard re-derived its selection from UI-cached key flags instead of the repository state the router reads.
- `ActiveProviderPolicy.select(SettingsRepository, T1000Settings)` now resolves the route with the router's exact inputs, `SettingsViewModel` publishes `activeProvider`/`activeModel` on each settings emission, and `SettingsScreen` renders Provider/Model/Server/Connection from them.
- Focused tests: BUILD SUCCESSFUL, **4 suites, 40 tests, 0 failures** (policy 8 incl. 2 new, settings 7 + 1 draft, chat 24). Installed APK predates the change, so the phone still shows the old rows.

## 2026-11-19 — chat header layout fixed (unverified visually)

- The app-bar title column had no width of its own and the hands-free `TextButton` ("Turn on hands-free") took almost the whole row, so the title wrapped to `A`/`ur` and the provider/model line was never laid out.
- `ChatScreen.kt` now gives the title `Row` `fillMaxWidth()`, the title `Column` `weight(1f)`, single-line + ellipsis on both the title and the status line, and caps the hands-free button at `150.dp` with an ellipsized single-line label.
- Checks without a device: `:app:compileDebugKotlin` BUILD SUCCESSFUL (4m 7s); focused `ChatViewModelTest` + `SettingsCoreIntegrationTest` = **2 suites, 31 tests, 0 failures**. No Robolectric or local Compose test harness exists, so the rendered header is **not** verified; the installed APK predates the change.

## 2026-11-19 — LM Studio failures name LM Studio and the endpoint

- `OllamaError` variants now carry a `service` name (default `"Ollama"`) and optional `endpoint`; `LmStudioRepository` passes `"LM Studio"` plus the resolved `/v1` endpoint on every failure path (invalid address, unreachable, connection timeout, HTTP, model missing, timeout, interrupted, unreadable response). Ollama and cloud messages are byte-for-byte unchanged.
- New device-visible wording: `Can't reach LM Studio at http://192.168.8.18:1234/v1 …`, `LM Studio did not answer its connection check at … within 10s …`, `Unexpected response from LM Studio: …`, `LM Studio request failed: …`.
- Focused tests after the change: BUILD SUCCESSFUL, **6 suites, 45 tests, 0 failures, 0 errors, 0 skipped** (chat 24, settings 7 + 1 draft, LM Studio repository 6, LM Studio router 4, Ollama messages 3). Log `android/app/build/logs/lmstudio-message-tests.log`.
- The installed APK predates the change, so the phone still shows the old text until a new build is approved and installed; none was built here.

## 2026-11-19 — opt-in live Ollama test added and run

- There was no JVM live check for Ollama (only the device-side instrumented `OllamaLanConnectivityInstrumentedTest`). Added `OllamaLiveServerTest` to `android/app/src/test`, the counterpart of `LmStudioLiveServerTest`: skipped unless `AURA_OLLAMA_LIVE` is set, drives Aura's own `OllamaRepository` (`testConnection`, `listModels`, two chained streamed `chatOneShot` turns).
- Ollama was live at `127.0.0.1:11434` (`/api/tags` HTTP 200, `qwen3:1.7b` and `qwen3:4b-q4_K_M`). Run with `AURA_OLLAMA_LIVE=http://127.0.0.1:11434`: BUILD SUCCESSFUL, **1 test, 0 failures, 0 errors, 0 skipped** (40.7s).
- The first attempt failed at `/api/version` with a spurious 8s `ConnectionTimeout` because `runTest` advanced virtual time past the repository's probe timeout; the live body now runs on `Dispatchers.IO`. Test-only change.
- Full suite rerun: **190 suites, 868 tests, 0 failures, 0 errors, 2 skipped** (both skips are the opt-in live tests with their env vars unset). APK unchanged (`125e6bb4…935d89ab`, not installed); on-device acceptance still pending.

## 2026-11-19 — full suite re-run after the live-test edit

- Reran all of `:app:testDebugUnitTest` because `LmStudioLiveServerTest.kt` changed after the last full run: BUILD SUCCESSFUL, **189 suites, 867 tests, 0 failures, 0 errors, 1 skipped**. Same totals as before the test-only edit; the skip is that live test's own `assumeTrue` (`AURA_LMSTUDIO_LIVE` unset).
- With the variable set it passes on its own (1 test, 0 failures, 0 skipped). APK unchanged (`125e6bb4…935d89ab`, not installed); on-device acceptance still pending.

## 2026-11-19 — Honor back on ADB wireless debugging

- `adb devices -l` shows the Honor CRT-NX1 (Android 15, SDK 35) as `device` over `adb-tls-connect` at **192.168.8.17:44343**. Installed app is `com.aura.ai.debug` 1.0.0 (versionCode 1, last updated 2026-11-15), i.e. older than the current APK `125e6bb4…935d89ab`; it was not replaced.
- From the phone: `192.168.8.18:11434` (Ollama) is **open**, `192.168.8.18:1235` (LM Studio) is **closed** because the server still binds loopback only. ICMP ping is dropped by Windows, so TCP is the meaningful probe.
- Nothing installed or launched; on-device acceptance is now unblocked pending APK approval and LM Studio LAN serving.

## 2026-11-19 — live LM Studio path re-verified

- `LmStudioLiveServerTest` run with `AURA_LMSTUDIO_LIVE=http://127.0.0.1:1235/v1` against the real server: BUILD SUCCESSFUL, **1 test, 0 failures, 0 errors, 0 skipped** (91.3s). Discovery plus two chained streamed turns still work after the shared routing-map refactor.
- Two earlier attempts failed at exactly ~60.7s with `runTest`'s `UncompletedCoroutinesError`, not a provider error: the harness's default 60s timeout is shorter than the 120s request timeout the test passes. A direct curl showed the same server occasionally taking 60s+ to emit a first token. The test now uses `runTest(timeout = 5.minutes)` so slowness reports as Aura's own typed error. Test-only change.
- APK unchanged (`125e6bb4…935d89ab`, not installed); no device attached, so on-device acceptance is still outstanding.

## 2026-11-19 — full unit suite confirms the refactor

- Ran all of `:app:testDebugUnitTest` (not just the focused suites) after the shared-map and review changes: BUILD SUCCESSFUL, **189 suites, 867 tests, 0 failures, 0 errors, 1 skipped**. The skip is the opt-in `LmStudioLiveServerTest`, gated on `AURA_LMSTUDIO_LIVE`. No source changes were required.
- APK unchanged (`125e6bb4…935d89ab`, not installed); no device attached, so no visual check. Device acceptance of the dashboard, chat header and LM Studio flows is still outstanding.

## 2026-11-19 — review pass: chat UI now reads the shared map

- Removed the last second copy of the configured-provider rules: `ChatViewModel` no longer re-checks model blanks and API keys to build labels; labels come from `ProviderFallbackPolicy.configuredModels`, and the two identical hosted-fallback expressions share one helper. Key flags are read once per settings emission instead of up to four times.
- `ProviderFallbackPolicy.select` no longer shadows its own function name with a local. No routing, ordering or UI behavior changed.
- Verification: `ChatViewModelTest` + six routing/policy suites → BUILD SUCCESSFUL, **71 tests, 0 failures, 0 errors, 0 skipped**. APK unchanged (`125e6bb4…935d89ab`, not installed); no device, so no visual check.

## 2026-11-19 — one configured-provider map for all callers

- `ProviderFallbackPolicy.configuredModels(...)` is now the single source of which providers count as configured (hosted routes require a saved key). `select()` (router + dashboard), `ChatViewModel`'s provider list and `AppBuilderProviderPolicy` all use it; `ChatViewModel` and `AppBuilderRepository` no longer build their own copies.
- App-builder behavior is unchanged: its own model choice is passed as the optional `ollamaModel` override instead of a copied map.
- Verification: focused `:app:testDebugUnitTest` routing/policy suites → BUILD SUCCESSFUL, **47 tests, 0 failures**; `ChatViewModelTest` → BUILD SUCCESSFUL, **24 tests, 0 failures**. APK unchanged (`125e6bb4…935d89ab`, not installed); no device, so no visual check.

## 2026-11-19 — provider selection shared by router and dashboard

- Routing rules no longer exist in two places. `ProviderFallbackPolicy.select(...)` builds the configured-model map (hosted routes need their saved key), orders routes, and keeps a single attempt when automatic fallback is off. `ProviderChatRouter` uses it for real requests and `ActiveProviderPolicy` delegates to it for the Settings dashboard, so a future routing change updates both.
- Behavior is unchanged: same providers, order, key gating, defaults, timeouts and cooldown handling.
- Verification: focused `:app:testDebugUnitTest` over the router, fallback-policy, dashboard-policy and builder-policy tests → BUILD SUCCESSFUL, **47 tests, 0 failures, 0 errors, 0 skipped**. A first run failed only on a corrupted generated KSP cache (`android/app/build/kspCaches`), which was deleted and regenerated. APK unchanged (`125e6bb4…935d89ab`, not installed); dashboard not viewed because no device is attached.

## 2026-11-19 — AI connection dashboard now follows real routing

- The dashboard previously showed the LM Studio server address and check result while automatic routing (or fallback past an unfinished LM Studio model) would have used cloud, Ollama Cloud or Ollama. It now resolves the provider and model that would actually answer via a new `ActiveProviderPolicy` that mirrors `ProviderChatRouter` (configured models only, saved API keys required, same fallback-off single-attempt rule) and shows that provider's address and its own connection result.
- LM Studio's own status and last successful connection moved into the "LM Studio (local)" section, alongside its test buttons. A new `cloudConnected` UI field makes the cloud row report only a real cloud test reply; Ollama Cloud and unconfigured cases state that no check was made.
- Verification: focused `:app:testDebugUnitTest` for `ActiveProviderPolicyTest` + `T1000SettingsLmStudioDefaultsTest` → BUILD SUCCESSFUL, **6 tests, 0 failures, 0 errors, 0 skipped** for the new policy; app and test Kotlin compiled. No routing defaults changed. APK unchanged (`125e6bb4…935d89ab`, not installed) and the dashboard was not viewed because no device is attached.

## 2026-11-19 — LM Studio verified against a live server; Android device check still blocked

- LM Studio runs on this PC at `127.0.0.1:1235` (not 1234) with `qwen/qwen3.5-2b` loaded. `GET /v1/models` returned HTTP 200 with the expected `data[].id` shape, and `POST /v1/chat/completions` streamed OpenAI-style `data:` deltas and `[DONE]`; a non-streaming reply returned in 12 s.
- Aura's own `LmStudioRepository` was run against that server via the opt-in `LmStudioLiveServerTest` (`AURA_LMSTUDIO_LIVE=http://127.0.0.1:1235/v1`): model discovery plus two chained streamed turns passed (**1 test, 0 failures**). New socket-level tests also cover discovery, request payload/context, retry after 500, recovery after 503, empty-stream rejection and an unreachable port.
- Full suite: **188 suites, 861 tests, 0 failures, 0 errors, 1 skipped** (the live test skips without the env var). APK unchanged at 105,789,207 bytes, SHA-256 `125e6bb421fd04a5e687ec1594f0020d8c64dcd6a9f13776eb013473935d89ab`, not installed.
- Not verified: the Android application on a device (no ADB device), dashboard/settings UI, on-device disconnect/recovery and cloud fallback, and voice. LM Studio is loopback-only, so the phone needs LM Studio's local-network serving enabled before it can connect; nothing was exposed publicly.

## 2026-11-19 — LM Studio added as a local AI provider

- The existing provider system now includes LM Studio through its OpenAI-compatible API (`GET /models`, `POST /chat/completions` with SSE streaming). It joins `AUTOMATIC`, `OLLAMA`, `OLLAMA_CLOUD` and `OPENAI_COMPATIBLE` in `ProviderChatRouter` and `ProviderFallbackPolicy`; no agent or parallel communication layer was added.
- Default address is `http://192.168.8.18:1234/v1` and is editable in Settings. Only loopback/private-LAN addresses are accepted, no credentials are used or stored for LM Studio, and public hosts are refused.
- Settings has an AI connection dashboard (provider, model, connection status, server address, last successful LM Studio connection, current response source) and an LM Studio section with discover/save/test-reply actions. The chat header shows the active `LM Studio · <model>` label. A connection is reported as working only after a parsed 2xx model list or a non-empty reply.
- Cloud and Ollama behavior is preserved. LM Studio is a local (non-hosted) route, so it never triggers the hosted-charge notice; automatic fallback can move from LM Studio to the configured cloud provider when fallback is enabled.
- Verification: full `:app:testDebugUnitTest` with `--no-build-cache` → **BUILD SUCCESSFUL**, **186 suites, 854 tests, 0 failures, 0 errors, 0 skipped**, including 16 new LM Studio tests. Debug APK rebuilt: 105,789,207 bytes, SHA-256 `125e6bb421fd04a5e687ec1594f0020d8c64dcd6a9f13776eb013473935d89ab` (not installed).
- Not verified: no live LM Studio server was reachable (`192.168.8.18:1234` and `127.0.0.1:1234` both refused connections) and no Android device/emulator is available, so discovery, real replies, continuity, disconnection/recovery, on-device cloud fallback and the dashboard UI were not run. Git branch `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no remote, no commit/push.

## 2026-11-18 — master mission replaces the single static autonomous goal

- The existing Aura autonomy engine now runs a permanent master mission (`AUTONOMOUS SELF-DEVELOPMENT AND HUMAN ADVANCEMENT`) with six tracks: self-development, longevity research, knowledge/skills, tools, legitimate income, and intelligence/memory improvement. The existing task queue, completed history, research goals and memories are preserved; the previous active objective remains a sub-objective.
- Added bounded automatic objective generation (finite catalog, stable keys, least-completed-track priority), owner approval for approval-only objectives, and self-development execution through the existing coding repository with a planned isolated `aura/self-dev-` review branch (no branch or checkpoint is created by the policy), and build/test evidence. All missing or failing evidence is recorded as Blocked, never as success.
- Dashboard now shows mission, active objective, current activity, next generated objective, queue, completed objectives, and separate research, learning and self-development progress.
- Verification: `:app:testDebugUnitTest --tests "com.aura.ai.autonomy.*" :app:assembleDebug` → BUILD SUCCESSFUL; autonomy JUnit **19 tests, 0 failures, 0 errors, 0 skipped**; APK 105,796,848 bytes, SHA-256 `f9d938a697b73147728c21b45e02d5e5ed9eef9d94f7044481a3208639783a60` (not installed; rebuilt after the checkpoint-wording correction).
- Full suite passed after the focused run: **181 suites, 836 tests, 0 failures, 0 errors, 0 skipped** (`:app:testDebugUnitTest`, offline, project Gradle cache).
- Not verified: no device/emulator run, no visual dashboard check, and real self-development build/test execution remains blocked because `ICodingRepository` build/test are still unimplemented. Git branch `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no remote, no commit/push.

## 2026-11-14 — GitHub and local checkout reconciled

- GitHub `integration/aura-voice-consolidation` is distinct from the active local `codex/aura-original` checkout. The latest GitHub handover update is docs-only commit `b8794ec2f9fd0552a34341df33a5b8d024502823`; no merge or code sync occurred. `main` remains untouched.
- The local working tree remains dirty and has no configured Git remote. Local changes remain uncommitted; no unrelated files were staged or overwritten.

## 2026-11-14 — Android suite rerun; phone wake test still pending

- Current local Android unit suite passed: **804 tests, 0 failures, 0 errors, 0 skipped**. Command: `GRADLE_USER_HOME=.gradle-aura-cache .\gradlew.bat :app:testDebugUnitTest --no-daemon --offline --max-workers=1` from the repository root.
- Honor is connected but the foreground is the launcher/notification shade. The background wake service produced 86 final speech events from 08:10:59–08:17:06; every event reported `wakePhraseDetected=false`. Transcript content is not in logs. No two-turn voice acceptance test can be claimed.
- No source, APK, app data, settings, or package changed. Local Git checkout remains dirty with no remote; correct original-source provenance remains unresolved.
## 2026-11-14 — Qwen3 local generation verified

- Local Ollama at `127.0.0.1:11434` is reachable and lists Qwen3 1.7B and 4B. Aura's PC local chat route streamed the correct arithmetic reply using `think:false`; a one-shot request unloaded the model afterward. The 192.168.8.18 LAN address and port 11435 were unavailable from this environment.
- Added Android JSON serialization coverage for `think:false`; focused Android suite passed **2/2**. No production app code or APK changed.
- Phone wake/recognition/TTS/device fallback remain unverified because ADB has no Honor. See handover for exact APK hash and required backup/install steps.
## 2026-11-14 — website navigation reports dispatch honestly

- Found that the PC route called `opened: true` after Explorer accepted a website URL, even though the live window list could not confirm the page was displayed. Replaced that success claim with `launchRequested: true, verified: false`; the chat now reports the request was sent and the load could not be confirmed.
- Added a focused status formatter and tests. `pnpm.cmd typecheck` passed; focused Windows-control/status tests passed **16/16**. No additional website launch was made after this change.
- Actual page navigation remains unverified. Android device testing also remains pending because ADB has no connected Honor.
## 2026-11-14 — approved APK verified; phone unavailable

- Verified the owner-approved APK hash, package `com.aura.ai.debug`, version `1.0.0`/code `1`, and Android Debug signer certificate SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`.
- No device appeared in `adb devices -l`; no fresh backup, installed-app signer comparison, installation, or device test was possible. Nothing was uninstalled or cleared.
- Source/APK unchanged. Branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no configured remote; existing changes preserved.
## 2026-11-14 — bounded file search supports safe subfolder narrowing

- Added relative subfolder search within the existing user-approved folders. The helper rejects absolute paths, traversal, symlinks, and attempts to narrow the all-folders search. Results remain rooted to the selected Desktop/Documents/etc. folder.
- Extended the spoken/text command parser for nested-folder search and changed truncation guidance to recommend a subfolder.
- `pnpm.cmd typecheck` passed; Windows-control tests passed **25/25**. Live API search in a narrow project subfolder returned one match without truncation; path traversal and all+subfolder requests returned HTTP 400.
- No file was opened or modified. No Android source/APK changed. Honor installation and voice acceptance remain pending reconnection.

## 2026-11-14 — Windows scoped file search smoke test

- Read-only Desktop search for `AI_HANDOVER.md` succeeded and returned 2 matches; the route marked the results truncated because the bounded traversal reached its entry cap. No file was opened or edited.
- This is positive evidence the search action works within its scope. It is not exhaustive for a large Desktop; the truncation result must remain visible and narrower subfolder selection would improve follow-up searches.

## 2026-11-14 — Windows app launch verified

- Opened Calculator through Aura's existing Windows agent at `127.0.0.1:3008`; the route reported success and follow-up window enumeration confirmed one Calculator window. Calculator remains open. No typing or consequential actions occurred.
- Read-only inspection of the Calculator window returned 33 UI controls; none were activated and no text values were read.
- This verifies one app-launch path only. File operations, control activation, real conversation-driven execution, and Android phone actions remain separate acceptance items.
- Honor remains disconnected; no approved APK update or phone test has occurred.

## 2026-11-14 — PC control works on both loopback address forms

- Fixed the local Windows agent rejecting browser calls at `127.0.0.1` due to comparing Origin against a Next.js-canonicalized URL host. It now validates loopback and Origin against the actual Host authority.
- `pnpm.cmd typecheck` passed; Windows-control unit tests passed **17/17**. Live read-only `list_windows` succeeded at both `http://127.0.0.1:3008` and `http://localhost:3008` (7 windows each); a mismatched external Origin remained blocked with HTTP 403.
- No app activation, text entry, file launch, phone operation, APK rebuild, or deployment occurred. The fix only affects the existing Windows companion route.
- Changed source: `app/api/windows-control/route.ts`; new policy and tests: `app/api/windows-control/local-request-policy.ts`, `app/api/windows-control/local-request-policy.test.mjs`. Handover docs also updated. Git branch/commit unchanged; no remote/commit/push.
- Honor installation/test still awaits reconnection and a fresh verified data backup.

## 2026-11-14 — current PC and Android policy checks refreshed

- PC: `pnpm.cmd typecheck` passed; Node suite passed **24/24**. This covers tested web wake matching, saved-conversation transcript formatting, memory helpers, and voice/provider policies.
- Android: six focused test classes covering online-first/local fallback, provider routing, saved chat search/copy, and persistent voice selection passed **34/34**. Combined with the earlier 35 speech/prompt tests, **69 focused Android tests pass**.
- These checks do not prove live microphone or speech accuracy, selected voice audio/accent, actual local/cloud availability, phone actions, or interruption behavior. No Honor is connected and no provider request was made.
- No application source changed and no APK was rebuilt this continuation. Handover documents were refreshed. Git branch `codex/aura-original`, commit `471ef9d4c34bc62758908b9efe1f5dff2af54941`; no remote and no commit/push.

## Provider-key precedence regression coverage — 2026-11-05

- Extracted provider key source selection into `app/provider-key-precedence.ts` and wired the existing Settings restoration flow to it. Server-configured key is authoritative; absent that, current-tab session beats legacy browser storage; the legacy key is used only as a migration source. Added regression coverage in `app/simple-arithmetic.test.mjs`.
- Verification: web typecheck passed; focused Node suite passed **8/8**. Isolated Next.js 16 Webpack build passed with **20 routes**. Default Turbopack failed on the existing protected temp-directory scan, and sandboxed Webpack failed `spawn EPERM`; the local elevated Webpack build succeeded. No deployment or live browser profile test.
- Android check: Gradle test and assemble tasks completed successfully and were up-to-date; retained XML reports show **733/733** tests passing. Existing debug APK SHA-256 remains `05B3ACF5C8681B0752F81B2E0EE684932F634F28E4CB805F422ECB4C53100DFC`. Android source was not changed this turn.
- Honor remains disconnected (`adb devices -l` empty); no installation, device audio/voice, WhatsApp, or live Ollama/cloud provider request occurred. Ollama remains intentionally stopped. Git metadata is absent in this checkout, so no branch/commit can be verified and none was created.

## Provider-key precedence repair — 2026-11-05

- The existing PC app now prefers the active tab's key over a legacy localStorage copy when no server key is configured. If the same-origin PC server already has a key, Aura discards stale browser copies rather than overwriting the server key.
- `pnpm.cmd typecheck` passed before and after the isolated production build; the Next.js 16 Webpack build passed with 20 routes in `.next-aura-key-precedence`. No browser migration harness was available, so this change has compile/build evidence but no live browser-storage acceptance.
- `adb devices -l` is empty. No APK install or live phone/provider test. The previously built Android APK and 733/733 JVM run are unchanged from the last verification.
- No valid Git history or remote in this checkout; no commit made. Details in `AI_HANDOVER.md`.

## Provider credentials and current build status — 2026-11-05

- The PC/web app now stores OpenRouter and Ollama Cloud keys entered on localhost in the ignored local settings file via same-origin routes; the browser status API exposes configured/not-configured only. Legacy localStorage keys migrate on next app open. Hosted copies use tab-only session storage. The local file is not encrypted; filesystem account permissions protect it.
- Verification: isolated Next.js 16 Webpack production build passed (20 routes), `pnpm.cmd typecheck` passed, and dummy-key route checks passed save/status/remove, foreign-origin denial (403), and missing-key proxy denial (401). Tests used a temporary file within the isolated build output; it was removed. No real key/provider request was used.
- Android test/build was rerun from the repository root with the existing `.gradle-aura-cache`: `:app:testDebugUnitTest :app:assembleDebug --rerun-tasks` (KSP tasks excluded) succeeded; fresh reports show **733 passed, 0 failed/errors/skipped** across 168 XML suites. The Kotlin daemon could not create its marker under the user profile and the in-process fallback succeeded. APK signature verification passed. Fresh APK SHA-256: `05B3ACF5C8681B0752F81B2E0EE684932F634F28E4CB805F422ECB4C53100DFC`, package `com.aura.ai.debug`, version 1.0.0. It was not installed.
- Android local Ollama source path defaults to Aura's paired-PC helper on `192.168.8.18:11435`, and contains tested fallback between ports 11435 and standard Ollama 11434 after confirming the selected model is listed. The current source's fallback is covered by unit tests but has not been exercised against the stopped PC Ollama or the disconnected Honor.
- Phone disconnected (`adb devices -l` empty). No installation or real-device test; no Ollama was started, and no live cloud call was made. Voice, local/cloud live fallback, and WhatsApp acceptance remain unverified.
- Root source has no usable `.git` history/remote; no branch or commit created. See `AI_HANDOVER.md` for changed files and exact next steps.

## Windows build and startup verification — 2026-11-05

- Isolated Next.js production build using Webpack passed and emitted 18 routes. Turbopack first failed while reading a denied temp directory; sandboxed Webpack failed to spawn (`EPERM`); an approved elevated build succeeded into `.next-aura-goal-webpack` only.
- Root `pnpm.cmd typecheck` passed after the Next-generated build type paths were included and the independent archived voice-subsystem workspace stayed excluded. Production server smoke check bound to `127.0.0.1:3009`; `GET /` returned HTTP 200 with Aura content; server stopped afterward.
- This does not verify hands-free audio, voice interruption, desktop actions, or live provider calls. Android device checks remain pending. Details are in `AI_HANDOVER.md`.
## Windows companion typecheck repair — 2026-11-05

- Root TypeScript was compiling the separate archived `Aura-Voice-Subsystem-review` workspace because the root `tsconfig.json` included all nested `.ts/.tsx` files. Excluded only that nested workspace from the root app check; did not edit its contents. Read the installed Next.js 16 TypeScript guide, which confirms `tsconfig.json` defines the CLI's check scope.
- `pnpm.cmd typecheck`: initially failed on missing dependencies in the archive; passed after the exclusion. This validates the root Windows companion's configured TypeScript project, not its runtime microphone or OS-control behavior.
- Combined automated status: Android 733/733 JVM tests pass and debug APK assembles; root web typecheck passes. Device and live-provider checks remain pending.
## Current original Aura status — 2026-11-05

- Android code work stayed in the existing `android/app` app. WhatsApp open/message-preparation tools now route through Aura's current orchestrator and existing saved-contact permission flow. Aura never taps Send; the user reviews and sends. The selected Austrian voice failure path no longer silently changes to a different Android voice.
- Automated verification: **733/733 Android JVM tests passed**, 0 failures/errors/skips across 168 reports; debug APK assembly passed. Gradle reused generated sources while skipping KSP and used in-process Kotlin compilation after the Windows Kotlin-daemon temp-file permission error.
- Latest uninstalled debug APK: `android/app/build/outputs/apk/debug/app-debug.apk`, package `com.aura.ai.debug`, version `1.0.0` code 1, SHA-256 `852669F4B9181F8F45EB51B83CA070A179268104F680994C79AF44E1CD5C53B1`; signature verification passed. No phone is connected (`adb devices -l` empty), and no installation or app-data change occurred.
- Existing Ollama/cloud routing policies are covered by unit tests; no live Ollama or cloud request was run. Live speech recognition, wake/listen/interruption, selected voice playback, failover/recovery and WhatsApp app behavior remain device/provider acceptance tasks.
- Git branch/commit: unavailable in this workspace because it has no `.git`; parent has no history or remote. Separate integration checkout was not touched.
- See `AI_HANDOVER.md`, `VOICE_TESTS.md`, and `NEXT_STEPS.md` for files changed, build details, and pending device checks.
# Aura / T1000 project status

## 2026-11-14 — Android speech-path trace and focused tests

- Traced the existing Android voice flow from wake detection through platform speech recognition, Vosk fallback, transcript merging, command routing, model, and speaker. The source already rejects incomplete transcripts and prefers a ranked alternative only when it matches a deterministic arithmetic command. The reported Honor misrecognition cannot be localized to the OS recognizer, microphone capture, or later processing without the actual device transcript/log.
- Ran focused Android tests for prompt acknowledgement rules, wake-to-arithmetic routing, and transcript merge/selection: **35 passed, 0 failed, 0 errors, 0 skipped**.
- No source code changed and no APK was rebuilt this turn. Honor remains disconnected; physical microphone, wake, TTS, and interruption behavior are unverified. Git branch/commit and no-remote status remain unchanged; no commit/push.
- Next evidence needed: connect Honor, back up data and install only the already approved exact APK, then record the exact displayed transcript and route result immediately after the test.

## 2026-11-14 — PC wake bundle confirmed; approved phone APK awaits reconnection

- The live localhost PC preview at `http://127.0.0.1:3008/` returned HTTP 200. Inspection of its referenced bundles confirmed the updated wake matcher is present in `/_next/static/chunks/app_0o_wr9y._.js`. This is delivery verification only; browser microphone, wake recognition, and speech output were not exercised.
- The owner approved installation of the exact original Aura APK `com.aura.ai.debug`, SHA-256 `F010A4E144451B587AB8D5D93F595A6A95EE64F24ADE761AB594F2B5AE3ED5B8`. Its current file hash still matches. `adb devices -l` is empty, so no fresh device backup or installation occurred. Do not uninstall or clear data; wait for the Honor to reconnect, back up app data, then update in place.
- Automated results already recorded: Android full suite 787/787 and assembleDebug passed; focused wake/transcript tests 30/30; PC typecheck and 24/24 Node tests passed. No new automated test was run in this continuation.
- Git checkout: `codex/aura-original`, commit `471ef9d4c34bc62758908b9efe1f5dff2af54941`; no remote is configured, and pre-existing changes remain. No commit or push was made.
- See `AI_HANDOVER.md` and `NEXT_STEPS.md` for exact install and device-test sequence.

## Required coding-agent continuity — 2026-11-05

- Added mandatory read-before-edit and task-closeout instructions to `AGENTS.md` and `.github/copilot-instructions.md`. Every coding agent must read `AI_HANDOVER.md` and `PROJECT_STATUS.md` before changes and update the handover with files, Git state, tests, blockers, and exact next steps after each task.
- Product identity rule: the original Aura Android app with the Terminator skull stays primary; T1000 is not a replacement. No new app, database change, overwrite, or APK installation/replacement without explicit authorization.
- Git status: this workspace root has no `.git`; the parent has no commits or remote. The separate `aura-ai-integration` checkout remains untouched. No commit was created and no application tests were run for this documentation-only task.
- See `AI_HANDOVER.md` for the full handoff and next steps.

## Original Android voice acknowledgement build — 2026-11-05

- Updated the existing `android/app` project only. Actionable spoken tasks now request the exact phrase `I'll be back` from the existing speaker once, wait for speech completion before executing, and do not use it for ordinary direct questions or read-only status requests. The legacy delayed `I'm on it` acknowledgement was removed from the hands-free reply path. SMS tool behavior remains review-and-send via Android's composer; no silent SMS sending was added.
- Existing app identity and launcher artwork were not changed. Debug APK metadata: package `com.aura.ai.debug`, version `1.0.0` (code 1). APK: `android/app/build/outputs/apk/debug/app-debug.apk`, 105,680,740 bytes, SHA-256 `48F5B30EFC65E0374920FBD52A7208ADF1553ECD3B68DB13424ED3522E5529A9`. `apksigner verify` passed (APK Signature Scheme v2); certificate fingerprint `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`.
- Full Android JVM unit suite: **721 passed, 0 failures, 0 errors, 0 skipped**. Debug APK assembly succeeded. KSP tasks were excluded after a long stall, with the existing generated sources reused; Kotlin compilation completed using Gradle's in-process fallback after a Windows permission issue blocked the Kotlin daemon marker.
- Real-device verification is **not done**: `adb devices` currently lists no phone. Therefore installed-app signer compatibility, app-data backup, wake phrase, mic ownership, Austrian voice, Ollama requests, two-way conversation, interruption and phone actions have not been verified on this build. No APK was installed and no app data was changed.
- The source directory is not itself a Git checkout; no reset, branch switch, or push was performed. The separate `aura-ai-integration` checkout remains untouched by this task.

## Voice command handoff follow-up (2026-11-04)

- Changed Android wake listening so an already complete deterministic local command is not handed to the platform recognizer mid-utterance. Open-ended requests still use the existing Android recognizer.
- Added a regression case for retaining a complete local command.
- Android tests are **not verified for this change**: the project configured and reached Kotlin compilation after KSP was skipped, but the test process ended without a report. Existing JUnit XML files are from an older run. The workspace-only cache also lacks required dependencies. Details are in `AI_HANDOVER.md`.
- No APK was assembled or installed from this change. Real-phone mic ownership and voice reply remain unverified.

## Current verification snapshot (2026-11-04)

- Working directly from `C:\Users\shawn\Desktop\T1000-main`; no local Git history or remote is configured here. The GitHub repository named by the user is a different, older Android-only prototype. No pull, merge, push, or reset was performed.
- Fresh Android JVM unit suite: 721 tests passed, 0 failures, 0 errors, 0 skipped. This does not verify phone microphone/audio behavior.
- Android `assembleDebug` succeeded with all tasks up to date. Current APK: 105,746,780 bytes, SHA-256 `56AEB682028300405201C334AE96AF94D70BFBC91EC4E9C0E10C4EA58925BA24`; not installed because that exact binary needs approval.
- `pnpm.cmd typecheck`: passed. Fresh tests: Windows desktop-control policies 12/12 and browser wake-to-arithmetic policy 2/2. The web arithmetic parser now accepts common ASR number homophones only in valid calculations. Local preview is serving current checkout at `http://127.0.0.1:3008/`; GET returned HTTP 200 and Settings opens. This server is local only.
- Current Honor state: Aura 1.0.0 installed, microphone permission granted, wake service previously observed running but silenced while ChatGPT Voice held the phone mic. Aura's local provider is selected, `qwen3:1.7b` is selected, and phone-originated inference returned `AURA_LOCAL_OK` from the PC. No new APK was installed. In-app hands-free speech is still unverified.
- Added a narrow Windows/browser speech-recognition improvement: common number homophones now work only when they form a valid arithmetic expression, with a test for “Yo, yo, yo, what is fine plus five?” routing locally to `10`. This does not establish general ASR accuracy. Live wake/ASR/TTS still needs a mic-exclusive phone test. Local Ollama inference was run once from the phone and unloaded after the request.
- See [AI_HANDOVER.md](AI_HANDOVER.md), [VOICE_TESTS.md](VOICE_TESTS.md), and [NEXT_STEPS.md](NEXT_STEPS.md) for detailed evidence and remaining work.

Updated: 2026-11-04

## Browser interruption improvement — 2026-11-04

- Browser hands-free now evaluates interim transcripts while Aura speaks. Two consistent non-echo partials stop current TTS and cancel the current response request while leaving recognition active to capture the complete user command.
- Echoed words and filler sounds are filtered before interruption; final transcripts still use the existing command handler and conversation context.
- Verification: TypeScript passed; 12 focused policy/wake assertions passed; local port 3008 returned HTTP 200. No real microphone interruption was performed, so on-device/browser timing still needs acceptance.
- PC browser runtime: hands-free was switched on and the page reports “Hands-free is ready.” No spoken command or interruption has been recorded. Austrian TTS remains inactive in the browser because this PC has no ElevenLabs key/voice configured.
- Follow-up: added a request-sequence guard that prevents the rest of a completed streamed answer from speaking after interruption. TypeScript passed, seven focused barge-in/echo assertions passed, and the web preview still returns HTTP 200.
- PC UI check: with hands-free enabled, typing `what is 5 plus 5?` rendered `10` via the local arithmetic route and displayed the device-voice fallback notice. This confirms response routing and fallback selection, not audible playback or wake-word recognition.

## Current verified state (2026-10-29, evening)

- PC voice setup checked in the open Aura app at `http://127.0.0.1:3008/`: the active playback is Microsoft David (Windows/browser fallback). Aura reports that no ElevenLabs key is saved on this PC. The Austrian presets are design prompts; the Austrian accent only becomes active after samples are generated, previewed, saved and selected. Android and PC store their keys separately.
- Updated the cinematic, warm, and raspy Austrian male voice design prompts on PC and Android to request a subtle metallic/futuristic tint while keeping speech natural and intelligible. TypeScript typecheck and the isolated PC production build passed. The PC local ElevenLabs endpoint returns `configured:false`; it still speaks Microsoft David until a voice is generated and selected.
- Restored the PC Aura preview at `http://127.0.0.1:3008/`; it returns HTTP 200. The preview is local only and was not deployed.
- After the voice prompt update, reran `pnpm.cmd typecheck` (passed) and the 9 focused Windows file/URL/history-search tests (9 passed). The isolated production build also passed. These checks do not verify generated accent quality or phone playback.
- The PC Settings panel is open on “ElevenLabs custom voice · key needed on this PC,” with the key field and “Save ElevenLabs key” action. No key was read, copied, or sent by the assistant.
- Added a Windows desktop-agent action to fill one uniquely named, visible, non-password text field with exact user-provided text. It rejects ambiguous fields, read-only/disabled controls, password fields, overlong input, and control characters; Windows UI Automation verifies the value after setting it. It never clicks or submits.
- The PC text-entry parser, payload validation, and existing Windows URL/file checks passed: 11 focused tests, 0 failures. `pnpm.cmd typecheck` and an isolated Next.js Webpack production build in `.next-aura-desktop-text-validation` passed. Port 3008's `list_windows` matched the visible desktop and no longer returns native handles. A live Calculator check exposed duplicate UWP windows (the app and `ApplicationFrameHost`); the server now keeps the app-owned entry and preserves other same-title ambiguities. Three isolated duplicate-window policy tests pass. Read-only inspection returned Calculator's 33 named controls, and visible-text reading returned its display text. Calculator was closed after the check; no button was pressed and no text was entered. UI Automation text-field entry remains unverified.
- Windows inspect/read traversal now uses the raw UI Automation tree with bounded depth and node counts; typing still requires a uniquely matched enabled, non-password field exposing a writable `ValuePattern`, then exact readback verification.
- Live Windows action test on 2026-10-29 found and fixed a Start-menu ID compatibility bug: `Get-StartApps` exposes Notepad as `{GUID}\\notepad.exe`, which Aura had rejected. Added a strict allowlisted AppsFolder target builder; 10 focused Windows-agent tests and `pnpm.cmd typecheck` pass, and port 3008 successfully opened Notepad through Aura's `open_app` action. Chrome was restored to the foreground afterward. No Notepad text was entered or submitted. A throwaway form test launched outside the interactive desktop and was not visible to Aura; its process and script were removed. Desktop UI Automation could not be tested because the computer-use runtime failed to initialize, so text-field entry remains unverified.
- Read-only live filename search through the port 3008 Windows-agent API found `Desktop\\T1000-main\\PROJECT_STATUS.md` when scoped to Desktop. The response correctly marked the crawl `truncated: true` after reaching its 4,000-entry bound; Aura must describe that result as partial, not complete.
- Fixed a live `open_file` failure: Aura had passed the unsupported `-LiteralPath` parameter to `Start-Process` and only checked that PowerShell spawned. It now invokes `Start-Process -FilePath ... -Verb Open`, waits for the shell command to finish, and verifies an exact filename segment in a visible window title. Live port 3008 opened the project RVC `requirements.txt` and returned `verified:true`, `windowTitle:"requirements.txt - Notepad"`. No file contents were edited. Twelve focused Windows-agent tests pass in-process and `pnpm.cmd typecheck` passes. The attempt to restore Chrome by its former title failed because its current title changed and is duplicated; the file remains open in Notepad.
- Fresh Android debug APK is present with the Austrian metallic-tint prompts and a 2-second bound on post-answer learning/history writes: 105,732,896 bytes, SHA-256 `F6F4DE3EADA0A12026794B5B6633723CC4B2F0C5D925EC99D467202E94945150`. It is a review candidate and has not been installed.
- Reran the full Android unit suite after the history-write bound using the populated `.gradle-aura-build` cache: 717 passed, 0 failures, 0 errors, 0 skipped. The first offline invocation used an incomplete cache and could not configure; the successful run used the correct local cache.
- `adb devices -l` sees the Honor CRT-NX1 over wireless debugging. Read-only package inspection confirms `com.aura.ai.debug` version 1.0.0 is installed. The current F6F4 APK candidate has not been installed or live-tested; approval is still required for this newer candidate.
- Windows action policy checks were rerun in-process: 7 tests passed for scoped file-command parsing, filename search/path containment, and HTTP(S)-only website validation. The default Node test isolation mode was blocked by `spawn EPERM` in this environment; the same tests passed with `--test-isolation=none`. These are unit checks, not proof that Aura launched or controlled a real application.
- PC chat history was exercised in the open web app: started a blank chat, searched the saved transcript for the assistant answer `10`, and reopened the saved conversation; the prior user question and answer appeared. Searching the phrase “five plus five” did not match the stored numeric text “5 plus 5.” Refresh persistence and the copy buttons were not tested; copying was skipped to avoid replacing the user's clipboard.
- The same PC Settings view currently selects Local Ollama, model `qwen3:1.7b`, port 11434, but Aura reports it cannot reach Ollama and disables “Test reply.” I did not start Ollama or the helper because the user previously stopped the local model to reduce PC load.
- Improved saved-chat search to normalize common English number words and compounds into digits, so “five plus five” matches the saved transcript “5 plus 5.” Added two focused regression tests. All 9 Windows file/URL/history-search tests passed; `pnpm.cmd typecheck` passed. The 3008 PC preview is now serving the current source; the saved browser permission still blocks inspection of port 3005. No deployment was performed.
- Android already normalizes unusable Ollama destinations: `0.0.0.0`/wildcard bind addresses recover to Aura's saved PC LAN URL, and `10.0.2.2` is only retained for an emulator. Address-policy tests are present. Device-side settings and voice remain unverified.
- An isolated Next.js Webpack production build succeeded in `.next-aura-search-validation`; it compiled and generated the app routes without changing the running PC preview. The build used the isolated output directory and relied on the separate successful typecheck. No running app was restarted or deployed.
- Rebuilt the updated voice-design prompt in `.next-aura-voice-validation`; the production build succeeded and emitted the Aura pages and API routes. Removed the temporary Next-generated type include from `tsconfig.json`. The correct Gradle-root Android test/build completed; results are listed above.

## 2026-10-29: Android voice and chat-history follow-up

- Kept the microphone closed while Aura speaks the delayed “I'm on it” acknowledgement, then reopens it afterward; final-answer playback still permits interruption. This targets the reported 3–4 second acknowledgement followed by a delayed fallback response.
- Sensitive memory-teaching requests (passwords, API keys, tokens, credentials) are now redacted from saved chat history in both Android chat and hands-free paths. The local refusal and existing provider guard remain in place.
- The earlier 20:59 follow-up build was verified installed on Honor CRT-NX1 at that time; APK SHA-256 `1B70DC97496F3C17B9CD0F55475838674D874D11A408931F564FFA799F425C42` (105,732,682 bytes). Current phone connection/install state is unverified; see the current verified state at the top of this file.
- Previous installed-build logs showed Android speech-recognition language error, `fastLocalRoute=false`, and first answer token after 47,979 ms. The later hands-free test log showed a 3-character Vosk command fragment triggering a model call and subsequent barge-in; it did not verify the full arithmetic request.
- Added deterministic-command selection across wake prefix, ranked finals and live partials, plus a guard that ignores standalone wake-word fragments during an active conversation. Full Android unit suite passes: 717 tests, 0 failures/errors/skips; debug APK assembly succeeded. Post-guard spoken acceptance is still pending.

## 2026-10-29: PC speech echo filtering

- The Windows browser's hands-free recognizer now ignores exact multiword fragments of Aura's currently spoken segment, including short clips like “on it.” One-word interruptions still reach command handling, and unrelated speech is not filtered.
- Five focused browser voice-policy tests passed; `pnpm.cmd typecheck` passed. No production build or live browser-microphone test was run for this change.
- The Android voice-fix candidate was installed on Honor CRT-NX1 during that earlier check; current connection/install state is recorded at the top of this file.
- Started an isolated PC development preview at `http://127.0.0.1:3005/` using `.next-aura-echo-preview`; both HEAD and GET return HTTP 200, and the emitted browser bundle contains the new echo filter. Existing port 3008 was left untouched and still serves an older cached build. Live browser microphone/interrupt acceptance remains untested.

## 2026-10-29 18:30: hands-free acknowledgement echo fix

- The latest user report matched a self-cancellation path: when Aura queued the delayed “I'm on it” acknowledgement, `WakeWordService` started the wake recognizer before playback. If that short TTS phrase was misclassified as user speech, the active voice turn could be interrupted and replaced by a model request for Aura's own acknowledgement.
- Changed voice playback so the microphone remains closed while the acknowledgement is spoken, then reopens immediately after it completes. Microphone capture remains active during final answer playback for barge-in. Added a policy test for the two states.
- Full Android verification passed: 712 unit tests, 0 failures, 0 errors, 0 skipped; `:app:assembleDebug` succeeded. Candidate APK is 105,978,377 bytes, SHA-256 `4E8DB16492B338812EDD4CCD2987EA9E3278A449F13DE58C5080F652C97E2411`.
- Candidate is not installed. The active project directive requires approval before deploying self-modifications. The connected Honor currently reports Aura's foreground wake service running; no voice test was captured from this build yet.
- This is a targeted fix for the acknowledgement echo path, not verified proof of reliable continuous conversation. On-device acceptance still needs one clean request and interruption test after candidate installation.

## Current focus

Make Android hands-free voice turns prompt, accurately transcribed, interruptible, and honest about failures. Keep the existing Kotlin, Jetpack Compose, Android speech, Vosk wake-word, Ollama/cloud routing, and tool architecture.

## Current implementation

- Standby wake detection uses the bundled Vosk model for the configured “Yo, yo, yo” phrase. Android speech recognition captures the active request and returns ranked alternatives; deterministic local command routes can select a matching alternative.
- Voice requests stream through the existing agent and selected model. Local-only voice calls are now bounded to 60 seconds; when a configured fallback provider exists, the local attempt remains 30 seconds and hosted attempts are capped at 30 seconds each. Text-chat timeouts are unchanged.
- Hands-free ElevenLabs speech segments are at most 48 characters. Synthesis and playback are now each capped at 15 seconds per segment, after which Aura falls back to Android TTS instead of waiting up to 60 seconds for each stage.
- Short arithmetic voice commands accept common English number homophones (such as “fine” for “five”) only after an arithmetic operator has matched, allowing a ranked speech alternative to bypass the model.
- The Android wake service now routes recognized clock and arithmetic requests directly to local deterministic answers before starting the agent planner. These known-fast requests skip the “I'm on it” acknowledgement timer and do not invoke Qwen/cloud reasoning.
- The first wake-session result now checks ranked Vosk alternatives for a clear deterministic clock/math command before accepting the recognizer's top candidate. It still requires the wake phrase in quiet standby and does not rewrite ordinary speech.
- Android 13+ speech requests now include a short list of Aura product terms to bias supported recognizers. Active-turn handling now trusts Android’s final transcript unless it is an exact, shorter prefix of the live transcript.
- The deterministic agent route now recognizes polite requests such as “Can you please search the web for …?” and sends the cleaned query directly to the web-search tool without depending on a model planner.
- Android tools remain permissioned and use supported APIs. No permission expansion, self-deployment, or automatic merge is enabled.
- The Windows desktop agent can now open an explicitly named HTTP/HTTPS URL in the PC's default browser. It rejects non-web schemes, embedded credentials, control characters, oversized addresses, and unspecified bind addresses; the response reports the host and does not claim to inspect the page.
- The Windows desktop agent can read visible, non-editable text from one uniquely named window via Windows UI Automation. It excludes editable/password controls and caps the extracted text at 10,000 characters. The actual content extraction still needs a real-window acceptance check.
- The PC web companion now saves recent chat transcripts in the current browser, lists and searches them in the sidebar, and reopens a selected conversation. Per-message copy controls already exist. Browser storage is capped and the UI labels history as browser-only; cross-device synchronization has not been implemented.
- The Windows/browser hands-free path now checks the browser's alternate transcripts for a complete deterministic arithmetic command before using the top-ranked transcript. This helps exact local requests avoid unnecessary model latency when the speech service offers a clearer alternative.
- Android explicit memory-teaching requests now reject passwords, API keys, access/refresh tokens, secrets, credentials, and bearer values. The orchestrator returns a local explanatory answer before any model/provider request; ordinary explicit memories still save locally. Credential patterns are not logged or echoed.

## Architecture decision

Retain the current native pipeline for this reliability pass. LiveKit has a Kotlin/Compose Android starter and WebRTC-based agent frontends, but its documented path requires a token server and a hosted or separately deployed Python/Node agent. That would add infrastructure and replace existing local-model routing without fixing this specific two-minute timeout or transcript-merging defect. Reconsider it only as a separate, optional realtime backend after the current path is verified. References: [LiveKit Android quickstart](https://docs.livekit.io/transport/sdk-platforms/android/) and [LiveKit Android starter](https://docs.livekit.io/frontends/start/starter-apps/android/).

## Repository state and limitation

The project directory has no local `.git` metadata. The Git metadata found above it is an empty repository on `master` with no commits or remote, so it cannot provide this checkout’s history or a safe project branch. The connected GitHub repository `ferreiraeshawn8209-app/aura-ai` is available for history inspection, but this working copy is not linked to it. No files were merged or deployed.

## Verification status

- Full Android JVM unit suite on 2026-10-29 after the memory guard change: 711 tests passed, 0 failures, 0 errors, 0 skipped on the successful final rerun (`:app:testDebugUnitTest --offline`). One first full-suite run had a 60-second coroutine timeout in an unrelated GitHub merge test; the isolated test and full-suite rerun both passed. The suite includes wake-session, transcript-merging, arithmetic-route, and speech-acknowledgment policies; it does not test live microphone capture or TTS on hardware.
- The currently installed APK on Honor CRT-NX1 is the 17:22:49 build (SHA-256 `D5F2B7EDC24DEC70882325CBC6FB5CE47232D556F2B469C472A923446C87188C`). A new memory-security candidate built successfully at 18:02; SHA-256 `37CE7C14711AD8E0027428345DFAA6F4334AB4EB22A9FF08D1EEA8D4B84B3493` (105,675,534 bytes). It has not been installed; explicit approval is required before deployment.
- The Honor is still ADB-connected but at the lock screen/asleep; `WakeWordService` is not running. Android requires the owner to unlock and open Aura before its microphone foreground service can resume. No phone security or permission setting was changed.
- AudioService logs previously confirmed Android silenced Aura while other phone apps opened microphone sessions, including ChatGPT and WhatsApp; Chrome also held a voice-communication capture during the install window. This is verified microphone contention. A clean post-install voice turn has not yet been captured.
- The user-reported “I'm on it” then uncertain answer occurred before this latest APK install. The exact arithmetic phrase is covered by passing local-router tests; actual post-install route selection and TTS remain unverified until one mic-exclusive device test.
- The PC web preview at `http://127.0.0.1:3008/` returned HTTP 200 and `pnpm.cmd typecheck` passed. The PC app API query `/api/ollama/models?port=11434` reports `serverOnline:true` and lists `qwen3:1.7b` plus `qwen3:4b-q4_K_M`; the alternate paired-phone route on 11435 reports offline while showing those tags as saved. A Windows listener query did not show a socket, so the exact server boundary still needs reconciliation. No model inference was run and no Ollama process was started.
- Previously reported broad desktop transcript/history and Android app-tool capabilities still need acceptance tests against the current build. Five-minute conversation, barge-in, Android app launching, website search, original Austrian-accented voice, cross-device memory/history sync, and full local/cloud fallback are not verified end to end.

## 2026-10-29: arithmetic voice turn reliability

- Expanded the local arithmetic matcher to accept narrow, common wrappers such as “Can you tell me what is five plus five?” and “Please tell me five plus five, please.” It still requires a complete, unambiguous two-operand expression and leaves unrelated requests to the agent.
- Added privacy-safe route diagnostics to log whether a voice turn took the deterministic local path; the recognized request text itself is not logged.
- Focused verification: 3 `SimpleArithmeticCommandRouterTest` cases passed; `:app:assembleDebug --offline` succeeded. APK SHA-256: `152AA64327967E1AA4976C67E2453A41D2D94BEDE4FA855F0E14097AC7050FFB`.
- Device acceptance remains pending. ADB lists no attached device; mDNS advertises `192.168.8.17:33521`, but connecting to that address was refused. The new build has not been installed or spoken-tested.

## PC conversation history update

- Added browser-local transcript persistence, recent conversation listing, full-text search over saved conversations, and reopen behavior in the Windows web companion.
- Verification: TypeScript check passed; optimized Next.js 16.3.3 webpack production build passed. The default Turbopack build hit a protected temporary-directory scan error; the webpack production build succeeded.
- The production preview is running at `http://127.0.0.1:3005/`; an HTTP check returned 200 and the page included the recent-chat UI and browser-only storage note.
- Browser interaction and refresh acceptance (create, refresh, search, reopen, copy) has not yet been run in the user's browser. History stays in the browser profile and does not sync to Android.
- Website action verification: TypeScript passed, nine URL validation assertions passed, and the webpack production build passed. The production preview returns HTTP 200 at `http://127.0.0.1:3005/`; an invalid `javascript:` address was rejected with HTTP 400 before any browser launch. A valid browser launch was not triggered during verification.
- Desktop text route verification: the loopback preview returned HTTP 404 for a deliberately nonexistent window and successfully ran its Windows window lookup. This checks route wiring and the local PowerShell bridge; actual visible-text extraction from an open window is still unverified.

## 2026-10-29: PC website navigation

- Added a local `open_website` action to the existing Windows control route and tool agent, with a direct command for requests such as “open https://example.com”. It launches through Windows Explorer with shell execution disabled and reports only the destination host.
- Added URL validation tests for accepted HTTP(S) URLs and rejected scripts, files, credentials, control characters, oversized URLs, and unspecified addresses.
- Added an opt-in `AURA_NEXT_INLINE_BUILD=1` build setting so restricted local runners can avoid Next's default child-process Webpack worker; regular builds keep Next's default behavior. The generated build passed using the in-process option; type checking was run separately.
- Added `read_visible_text` to the Windows route and agent tool definitions. It reads only visible UI Automation text from a specifically named window, excludes editable/password controls, and marks the result as untrusted. The feature compiled successfully; the live route has not yet been exercised against a real text-bearing window.

## 2026-10-29: prefer an available correct wake transcript

- The phone's saved Agent screen showed a failed arithmetic turn captured as “was fabulous far,” followed by a clarification. That confirms at least one failure was speech recognition, rather than a correct “five plus five” transcript being answered incorrectly.
- Updated `WakePhraseSession` to prefer a ranked recognition alternative when it matches an existing deterministic clock or arithmetic route. Added quiet-standby and active-session regression cases.
- Focused Android tests passed: 12 `WakePhraseSessionTest`, 3 `WakeWordDetectorTest`, and 3 `SimpleArithmeticCommandRouterTest` (18 total; no failures, errors, or skips). `:app:assembleDebug --offline` succeeded.
- Installed APK SHA-256 `4F2B4F24A06DD9B68403D647D58B4958C699989CE2738C8A7C836CEDD04683D` was pulled from the Honor CRT-NX1 and matches the build exactly. `MainActivity` resumed and Android reports `WakeWordService` with the `RESUME` action.
- A live spoken retest on this exact build is still required. The screenshot inspected the saved failed turn; it is not evidence that the new build has already recognized the phrase correctly.

## 2026-10-29: local PC file search and open

- Added direct, local commands to search filenames in Desktop, Documents, Downloads, Music, Pictures, and Videos, or across those folders. Search is bounded to 4,000 entries, five nested levels, and 25 results; it does not read file contents.
- Added an explicit open-file action for common document, image, audio, video, and ZIP formats. It resolves only within the selected user folder, rejects path traversal and linked files, and does not open executable or script formats.
- The web UI sends these direct commands to the local Windows route before considering a hosted model, so file names and search results are not sent to the cloud model.
- Added regression tests for command parsing, recognized folder names, filename-only search, empty queries, and path traversal. TypeScript passed. Four file-action tests and three URL tests passed in-process.
- The existing `127.0.0.1:3005` endpoint is serving an older route build and rejects the new action. I left that process untouched and built the current source as a separate preview at `http://127.0.0.1:3006/`.
- Production Webpack build passed. TypeScript check passed. Seven focused tests passed (four file-action tests and three URL validation tests). Live preview returned HTTP 200; a local filename-search request returned HTTP 200 and checked Downloads. No file-open action was triggered during verification.
- The Honor CRT-NX1 reappeared on ADB; the latest debug APK was installed successfully. It is currently in ChatGPT, so no microphone test was attempted. The voice behavior of the newly installed APK is still unverified.
- Android remains unresolved: the user confirmed the displayed words were correct, but Aura still said “I'm on it” after about 3–4 seconds and an uncertain fallback 15–20 seconds later. The updated APK is now installed, but no spoken retest has been made on that exact build.

## 2026-10-29: PC long-term memory

- Added browser-local saved memories for explicit “remember that …” requests and clear preference/business/project statements. Aura can list and delete memories in the Memory page, and matching memories are added to relevant chat and desktop-agent prompts as reference data.
- The memory store is capped at 80 entries of up to 400 characters. Credential-like content such as API keys, passwords, secrets, tokens, and private keys is filtered. Memory stays in this browser; it does not sync with Android yet.
- Added focused tests for explicit and automatic memory capture, credential filtering, length limits, deduplication, and relevant-memory ranking. All 10 focused tests pass; TypeScript passes.
- Optimized Webpack build passes. The memory-enabled preview at `http://127.0.0.1:3007/` returns HTTP 200, renders the Memory navigation, and the local Windows filename-search endpoint returns HTTP 200. No file was opened during verification.
- The phone is connected to ADB and the latest APK is installed. The foreground app is ChatGPT, so no live microphone test was attempted.

## 2026-10-29: PC hands-free transcript selection

- Updated browser hands-free capture to prefer a transcript alternative that forms a complete local arithmetic request, while leaving the browser's top alternative in place for all other requests.
- Verification: all 13 focused PC policy, memory, file, and URL tests passed; TypeScript passed; the optimized Next.js 16.3.3 Webpack build passed; the preview returned HTTP 200 and included the Memory navigation. No live microphone exchange was performed.
- Updated preview: `http://127.0.0.1:3008/` using a separate build directory. The previous preview ports were not modified.
- The earlier full Android suite passed 706 tests before the latest narrow voice changes. The current handoff and transcript-repair changes passed 29 focused tests and the APK assembled successfully. A candidate build was installed once; the final build is ready but its reinstall awaits the phone's wireless-debugging connection. See [VOICE_TESTS.md](VOICE_TESTS.md) and [NEXT_STEPS.md](NEXT_STEPS.md).

## Next actions

See [NEXT_STEPS.md](NEXT_STEPS.md).

## 2026-10-29: post-wake capture and transcript repair

- The user reports a delayed “I'm on it” followed by an uncertain response on the first request. Source review showed Aura handed over to Android recognition after only one Vosk command word; that can leave the final transcript without a short connector such as “is,” causing an ordinary arithmetic request to fall through to the model.
- Android handoff now waits for two command words, keeping a more useful Vosk prefix. Arithmetic normalization restores a missing “is” only when the repaired sentence matches a complete, unambiguous arithmetic expression; unrelated wording is preserved.
- Focused verification passed: 10 `WakeWordSpeechPolicyTest`, 3 `SimpleArithmeticCommandRouterTest`, and 16 `HandsFreeTranscriptMergerTest` cases (29 total). Debug APK assembly succeeded. Final APK SHA-256: `694A12F1FC6873DF32FD1A3B5FB83DA1EF00D7BA0D330CD008B80D1BB280C1AB`.
- A candidate APK was installed successfully on the Honor CRT-NX1. After the final wording-preservation correction, Wireless debugging disappeared from ADB and the final APK could not be reinstalled. No real-device speech test has been made on the final APK; the root cause of the reported delayed model reply is still unconfirmed until that retest.

## 2026-10-29: PC preview settings audit

- In the running `http://127.0.0.1:3008/` preview, the Settings panel opened and showed the current selection as Local Ollama, model `qwen3:1.7b`, port `11434`; the page reports that this server is unreachable. Clicking “Find models on this PC” returned “Failed to fetch.” The optional Aura helper port is `11435`.
- The Windows/browser fallback voice is labeled male Microsoft David (en-US). The Austrian male voice designs are visible, but the page says they require an ElevenLabs key stored on this PC; a key on Android does not transfer. No voice key or server was changed during this audit.
- The saved conversation list is empty (0). Existing PC history, search, reopen, and per-message-copy code has automated coverage, but this browser session did not contain a conversation to inspect interactively. Hands-free is currently off in this preview; no browser microphone test was run.

## 2026-10-29: first post-wake speech recognizer handoff

- The user reports the off-screen wake request receives “I'm on it” after about 3–4 seconds, followed 15–20 seconds later by an uncertain answer. The exact transcript from this attempt was unavailable. Earlier source review showed the first command could be passed directly from Vosk's small en-US model to the AI, while Android's configured recognizer was used on later turns.
- Updated the wake listener to hand off once it hears the first command words after “Yo, yo, yo.” The words heard by Vosk are preserved as a prefix while Android recognition captures the rest of the request.
- Verification: 9 `WakeWordSpeechPolicyTest` cases passed; debug APK assembly passed. APK SHA-256: `B9C99C01A68858ED7B4E7FA58B9B0AE8CCABF91D2628D199A612788A61AAD2DD`.
- Device check: ADB currently sees no connected phone. Wireless debugging advertises `192.168.8.17:33521`, but connection is refused. The previous installed APK hash (`152AA64327967E1AA4976C67E2453A41D2D94BEDE4FA855F0E14097AC7050FFB`) was confirmed; the new build is not installed and no real-device voice check has been made.

## 2026-10-29: reported correct transcript still falls through to delayed model reply

- The user now reports the visible transcript is correct, but Aura still says “I'm on it” after about 3–4 seconds and produces an uncertain answer 15–20 seconds later.
- The deterministic router unit tests cover the exact phrase and return `10`. In `WakeWordService`, the delayed acknowledgement is only scheduled when the fast local route is missed. Therefore this run indicates that the internal command did not match the fast route, despite the visible transcript; whether that is due to a stale APK or a divergence between displayed and merged command is not yet known.
- The APK at `android/app/build/outputs/apk/debug/app-debug.apk` is SHA-256 `694A12F1FC6873DF32FD1A3B5FB83DA1EF00D7BA0D330CD008B80D1BB280C1AB`. `adb devices -l` currently reports no connected device. Existing route logging records `fastLocalRoute=true/false` without recording user speech; that single flag will distinguish the remaining cases after reconnect.
- Do not change the recognition merger or arithmetic parser again until a failed turn is captured on this exact APK.

## 2026-10-29: PC preview restored

- The latest available production build is served at `http://127.0.0.1:3008/` from `.next-aura-handsfree-alt-20261029`. It returned HTTP 200 and includes the Aura and Settings UI.
- Next's development launcher failed with a Windows `spawn EPERM`; using `next start` with the existing production build succeeded. The preview process is currently running in the active terminal session.
- No browser microphone test was run. Ollama was not started.

## 2026-10-29: current PC UI audit

- The live 3008 page renders the Assistant, Priority goals, Memory, Web research, App builder, Finance & demo, Music & DJ, and Image & video studio sections.
- Current settings show Local Ollama selected, auto-fallback enabled, and two models listed (`qwen3:1.7b` and `qwen3:4b`). The local model picker is reachable in this browser session. No model inference was started.
- Hands-free is off. The PC voice falls back to Male · Microsoft David; the page says no ElevenLabs key is saved on this PC. The PC web companion reports it is not paired with the Android device.
- Saved conversations shows zero for this browser profile and states they are browser-local. Browser mic, speech playback, cloud fallback, app action, and phone-pairing acceptance remain unverified.

## 2026-10-29: local Ollama availability rechecked

- The rendered Settings panel showed `qwen3:1.7b` and `qwen3:4b-q4_K_M`; a read-only GET to the local Aura route `/api/ollama/models?port=11434` confirmed `serverOnline=true` and the same two models.
- This updates the earlier offline observation: Ollama is now reachable on this PC. No prompt was sent and no model inference was started. The Android web companion still reports no pairing.

## 2026-10-29: PC local answer and saved-history end-to-end check

- In the live 3008 preview, typed `what is 5 plus 5?`; Aura displayed `10`. Source order confirms `simpleArithmeticAnswer` returns before any model request, so this check did not run Ollama inference.
- Aura saved the conversation in the browser: the sidebar count changed from 0 to 1. After a page refresh, the chat remained visible; searching the exact prompt found it and reopening the result preserved the transcript. The test chat is intentionally left in the browser history.
- The conversation includes per-message Copy controls, but clipboard behavior was not exercised to avoid overwriting the user's clipboard.
- Offline English speech setup was started from the Windows-microphone settings. After about 20 seconds, its UI still says “Downloading the English speech pack…”; no completion or error is confirmed yet. No microphone permission was requested and no speech was captured.

## 2026-10-29: offline speech pack attempt in the embedded browser

- The `Set up offline speech` action remained at “Downloading the English speech pack…” for about one minute in the in-app browser, with no completion or error. Reloading returned the setting to its idle “Set up offline speech” state; installation is not confirmed.
- The embedded browser did not expose a usable Chrome/Edge browser session for a standalone-browser check. This attempt does not prove the feature fails in regular Chrome or Edge.
- The PC conversation test still survives reload and remains in the saved-chat list.

## 2026-10-29: Android voice follow-up retest status

- Current user report remains: correct visible transcript, “I'm on it” after a few seconds, then an uncertain answer much later. This is consistent with the deterministic local route being missed; source inspection does not identify why.
- No code was changed. ADB and mDNS currently detect no phone. The Gradle focused retest was stopped before tests completed after the Kotlin daemon temp-directory denial and expensive in-process compilation; prior recorded tests/build are unchanged.
- Resume with the device attached: verify installed APK hash, capture route flag for one failed turn, and only then change recognition or command handling.

## 2026-10-29: build-process cleanup

- The focused Gradle test command was stopped before test execution; cancelling its console session had left two Java/Gradle daemons running. Those two processes, started by this turn's test attempts, have now been stopped. A separate older Java process remains and was not touched.
- Rechecked the debug APK: SHA-256 remains `694A12F1FC6873DF32FD1A3B5FB83DA1EF00D7BA0D330CD008B80D1BB280C1AB` (106,496,372 bytes; 2026-10-29 15:34). No new APK was built or installed.
- `adb devices -l` and `adb mdns services` both remain empty. The phone-side route mismatch still needs a live trace.

## 2026-10-29: handset APK mismatch and install

- ADB returned online device `AYAV6R3707021141` (Honor CRT-NX1). Installed Aura package had last been updated at 15:14, while the workspace APK was built at 15:34. The handset had not received that candidate build.
- Updated `com.aura.ai.debug` using `adb install -r`; install succeeded and package `lastUpdateTime` changed to 16:36. Installed artifact SHA-256: `694A12F1FC6873DF32FD1A3B5FB83DA1EF00D7BA0D330CD008B80D1BB280C1AB`.
- The source tree contains further wake handoff edits from 15:37, newer than the installed APK. A fresh-source Gradle build remained in Kotlin compilation under high PC load and was stopped; no new artifact was produced.
- Device logs show no active Aura wake service after the update, and the app was not left in the foreground. No voice test was claimed. Next: user opens Aura, resumes hands-free, then one test is captured with logs; build the 15:37 source after the live route is captured or when system load permits.

## 2026-10-29: post-install voice check pending

- After install, wireless ADB remains connected and Aura's package update timestamp is 16:36:14. No `WakeWordService` is registered and no post-install voice route appears in filtered logs; therefore the phone has not completed a speech test on this candidate.
- A source-current `assembleDebug` retry again stopped at `compileDebugKotlin` without producing a new APK. The Gradle command was stopped cleanly; process check shows only a pre-existing Java process. Installed APK hash remains `694A12F1FC6873DF32FD1A3B5FB83DA1EF00D7BA0D330CD008B80D1BB280C1AB`.
- No permissions were changed. Need one user-opened/resumed Aura turn to test the installed candidate and capture `fastLocalRoute` before deciding on further parser or handoff changes.

## 2026-10-29: handset not yet opened for post-install test

- Device is reachable, but Android reports WhatsApp Business as the foreground app and no Aura `WakeWordService`. The filtered voice logs have no new command; the requested post-install utterance has not occurred.
- Source inspection confirms Aura starts microphone listening only when hands-free is saved on, RECORD_AUDIO permission is granted, and Aura is focused/unlocked. No settings or permissions were modified.
- Await one Aura foreground/resume/test turn; then inspect the fast-route flag. Current candidate remains the installed 15:34 APK; the 15:37 source build is incomplete.

## 2026-10-29: Android mic conflict confirmed

- Phone ADB is online, Aura RECORD_AUDIO app-op is allowed, and its foreground microphone service is running.
- AudioService logs show Android marking Aura's `VOICE_RECOGNITION` capture as silenced while another microphone client is active: WhatsApp Business at 16:58:15 and the ChatGPT app at 16:59:37. Aura capture became unsilenced when each competing capture stopped. No Aura command route or transcript was logged during this period.
- This explains why speech recognition can miss words during hands-free use while ChatGPT Voice or a WhatsApp call/recording is using the phone microphone. Source already reports silencing and recovery. No settings/permissions were modified.
- Next acceptance attempt requires the phone mic to be free: close ChatGPT Voice and WhatsApp voice activity, open Aura, ensure its muted-mic error clears, and test once. Do not change parsers based on a microphone-contention run.

## 2026-10-29: latest phone recheck

- Honor remains connected, and Aura's foreground microphone service is active with RECORD_AUDIO allowed. No new command-route log or mic handoff has appeared since the 16:59:43 recovery.
- Device test remains pending a user utterance while other phone apps release the microphone. No code, permission, or provider changes were made.

## 2026-10-29 17:22: Android package refreshed and installed

- Forced a full `:app:packageDebug` rebuild after discovering that Gradle's prior assemble had left the 15:34 APK on disk despite newer Kotlin class files. Full package build succeeded in 11m27s.
- New APK: `android/app/build/outputs/apk/debug/app-debug.apk`, built 17:22:16, 105,428,329 bytes, SHA-256 `D5F2B7EDC24DEC70882325CBC6FB5CE47232D556F2B469C472A923446C87188C`.
- Installed successfully to the connected Honor; package `com.aura.ai.debug` reports `lastUpdateTime=2026-10-29 17:22:49`. Launched Aura once after install. No permissions were changed.
- Android AudioService logs show Aura released its microphone during package replacement. At 17:22, a Chrome `VOICE_COMMUNICATION` capture was active and Android reports Aura had been silenced during earlier overlapping capture. Current post-install voice turn is not verified; listener/service is not currently confirmed active.
- User reports a recent turn had correct visible words, “I'm on it” after about 3–4 seconds, then a delayed “I'm not sure...” reply after about 15–20 seconds. This suggests the turn passed recognition but still lacks a correlated command-route/model/playback log. Do not assume the arithmetic fast path was taken until a new log shows `fastLocalRoute=true`.
- Focused JVM verification after install: `SimpleArithmeticCommandRouterTest`, `VoiceReplyAcknowledgementPolicyTest`, and `WakeWordDetectorTest` all passed (`:app:testDebugUnitTest`, 47s; 33 tasks, one executed).

## 2026-10-29: post-install test access state

- Re-ran focused JVM tests after the APK refresh: arithmetic parser, voice acknowledgment, and wake detector tests passed (47s).
- Rechecked the phone: `com.aura.ai.debug` was installed at 17:22:49, but `WakeWordService` is not running. Device power state was asleep and the lock screen requires the owner's authentication; ADB cannot unlock it. The display was briefly woken for inspection and returned to asleep without unlocking or changing settings.
- No post-install voice utterance or matching route log exists. The next test requires the owner to unlock the phone, open Aura, confirm “Ready quietly,” and speak once with competing phone mic sessions closed.
# 2026-10-30: Austrian voice activation recheck

- The live PC Aura instance on port 3008 reports `configured:false` from its ElevenLabs config endpoint. It is still using the PC fallback voice; no Austrian sample is currently active there.
- Source includes three Austrian male voice designs (cinematic deep, warm conversational, raspy gravelly) and the create/preview/save/select flow. These are prompts until generated and saved with a PC ElevenLabs key.
- Honor is reachable over wireless ADB; installed Aura is version 1.0.0, last updated 2026-10-29 20:59:46, and its process is running. No phone key, selected voice, microphone, or spoken response was inspected or verified during this check.
- No code or permissions were changed and no voice samples or credits were used. PC voice activation remains blocked on a key saved through the PC Aura Settings; Android key storage is separate.
- 2026-10-30 live phone test setup: wireless ADB reached the Honor, Aura was brought to the foreground, and its foreground listener notification reported that it was ready quietly. No spoken test has been recorded yet; no APK or permission was changed.
- Current recheck: PC Aura at port 3008 returns HTTP 200; its read-only Ollama status endpoint reports online with two models available. No model inference was started. PC ElevenLabs remains unconfigured. The phone's wake service remains foreground, Chrome is foreground, and there are no voice-turn logs. Android AudioService confirms Aura's microphone capture is actively recording, not silenced, at 16 kHz with Acoustic Echo Canceler attached.
- 2026-10-30 official ElevenLabs API documentation review: Aura's Voice Design endpoint and save flow match the current documented API. The documented design request requires a 20–1,000-character description and 100–1,000-character preview; it returns three previews. The provider says preview generation charges by the preview text once for the three options, and generated voice quality can vary, so an actual sample must be auditioned before claiming the accent is achieved. Official docs: https://elevenlabs.io/docs/api-reference/text-to-voice/design and https://elevenlabs.io/docs/eleven-creative/voices/voice-design.
- Read-only Windows voice inventory shows only US English David, Mark, and Zira entries; there is no installed Austrian voice for an offline browser fallback.
- Added an Android integration-level unit test for the hands-free recognition handoff into the deterministic arithmetic answer: combined wake phrase, separate wake and command, and a command recovered from a live partial. The focused Gradle test task succeeded with all 3 cases passing. This verifies routing logic only; it does not verify microphone recognition or speech playback on the Honor.
- Added privacy-preserving wake diagnostics to `WakeWordService`: one log per listening session when Vosk emits its first nonblank speech hypothesis, and a final-result log containing only alternative count and whether any alternative matched the wake phrase. The debug APK built successfully at `android/app/build/outputs/apk/debug/app-debug.apk`, SHA-256 `DBF4BB1396F63995FD97119CD81F129E93C742370463EFDD25C14C2AB115F3F6` (105,733,393 bytes). Candidate is not installed; obtain approval for this exact hash before installing.

## 2026-10-30 phone-to-PC Ollama tunnel check

- Honor `192.168.8.6/24` and PC `192.168.8.18` are on the same LAN. A phone-side TCP probe reached PC port 11434.
- Fixed `connect_phone_ollama.ps1`: curl's expected connection-refused output during route discovery no longer aborts the script under PowerShell's stop-on-error mode.
- Ran the helper successfully. It created a loopback-only PC bridge on port 11436 targeting Ollama at `192.168.8.18:11434`. The bridge's read-only `/api/tags` request listed `qwen3:1.7b` and `qwen3:4b-q4_K_M`.
- Confirmed Android reverse mapping `tcp:11436 tcp:11436` and a phone-side TCP connection to `127.0.0.1:11436`.
- This verifies network reachability and model discovery only; no model inference ran. Aura's Android “Use ADB tunnel” toggle and “Connect & test” still need to be activated in app Settings.
- Latest full Android JVM suite on 2026-10-30: `:app:testDebugUnitTest --offline` completed successfully; JUnit XML reports 720 tests, 0 failures, 0 errors, and 0 skipped. This verifies JVM unit tests only and does not replace live-device acceptance.

## 2026-10-30 Austrian voice preview generation

- Used the connected ElevenLabs voice-design workspace to generate three English preview candidates from the user's previously supplied sample lines and requested original deep masculine Austrian-accented profile with a subtle metallic tint. No real-person voice imitation was requested or used.
- Preview IDs: `ZYuOx1ro4KRaQUCecTLS`, `JqNKQLBjDVraAK8Y8G9e`, `TqK0pPhqb2Kaoa1VWUMI`; design view `viewstate_01m64xsvcbfz18s4rx15bfzskh`.
- This generated the candidate previews and used workspace credits. No candidate has been saved to the library or selected for Aura; wait for the user's choice, then save only that preview.
- The PC Aura app still reports no local ElevenLabs key configured, so this connector-generated voice is not yet proven selectable by the PC or Android app. Do not claim Austrian playback until the chosen voice is saved and tested in Aura on each device.

## 2026-10-30 hands-free arithmetic diagnosis

- Source review: `VoiceReplyAcknowledgementPolicy` queues “I'm on it” only after five seconds without an answer, and `WakeWordService` skips that acknowledgement when `FastVoiceCommandRouter` already recognizes a deterministic answer.
- The current Android unit tests cover the exact “Yo, yo, yo, what is five plus five?” flow as one utterance, wake followed by a separate request, and recovery from a live partial; each routes to `10`. The latest full JVM suite is 720/720 green.
- The installed Honor remains on Aura 1.0.0. Current `WakeWordService` logcat has no recent command/answer events, so the source tests do not identify why the live turn fell through to the delayed acknowledgement. The diagnostics APK `DBF4BB1396F63995FD97119CD81F129E93C742370463EFDD25C14C2AB115F3F6` remains uninstalled pending approval for that exact build.

## Correction: Android tunnel fallback is automatic

- Source review of `SettingsViewModel.saveUrlAndTest` and `OllamaAdbTunnelFallbackPolicy` shows that with a private PC Wi-Fi address saved and the explicit “Use ADB tunnel” toggle off, connection testing automatically tries the ADB reverse tunnel after the direct LAN route/port fallbacks fail. The toggle is optional; it forces the loopback URL directly. The prior note saying the toggle had to be enabled was inaccurate.
- With the bridge and `adb reverse tcp:11436 tcp:11436` already active, the next phone action is simply **Connect & test** in Ollama Settings (use the existing PC private address `192.168.8.18`). Then refresh models. No inference is needed to verify listing.

## 2026-10-30 device test cleanup incident

- A connected instrumentation run unexpectedly removed `com.aura.ai.debug` during Gradle test cleanup; read-only package checks now show Aura is absent from the Honor. The runner reported uninstall cleanup errors for both app and test package. Do not repeat `connectedDebugAndroidTest` without a specific single device target and a verified reinstall plan.
- The only locally recovered APKs do not match the exact previously approved SHA-256 `4E8DB16492B338812EDD4CCD2987EA9E3278A449F13DE58C5080F652C97E2411`. The newer diagnostic APK remains unapproved; do not install it without explicit approval.

## 2026-10-30: Option 3 selected; updated APK built

- User changed the chosen voice from Option 2 to Option 3 (existing preview ID `TqK0pPhqb2Kaoa1VWUMI`). The Android Settings screen now offers **Save & select Austrian voice · Option 3**. It saves the already-generated preview with the user's ElevenLabs key and does not generate additional previews.
- Focused Android unit tests passed: `SettingsElevenLabsAutoLoadTest` 3/3 and `ElevenLabsVoiceSelectionPolicyTest` 6/6; 9 total, 0 failures/errors.
- `:app:assembleDebug` succeeded. APK: `android/app/build/outputs/apk/debug/app-debug.apk`, SHA-256 `412785D9018BD521BE4B50373ED6D863BD56EAB501E167D5BC616F54466C4EDA` (105,744,649 bytes).
- This new APK is not installed. User approval for the earlier diagnostics APK hash does not apply to this different build. The latest physical-device voice playback and actual accent quality remain unverified. The user will need to enter/restore the ElevenLabs key on Android if app data was lost, then use the new Settings action to save and select Option 3.

## 2026-10-30: Option 3 Windows/web path and current device state

- Added the same **Save & select Austrian voice · Option 3** action to the Windows/web Settings panel. It submits the existing preview ID using the PC's separately stored ElevenLabs key, selects the returned voice, and generates no new preview.
- `pnpm typecheck` passed. `next build --webpack` passed with an isolated `.next-aura-option3-build` output folder; the default Turbopack build hit a permissions error reading a locked temp directory. The custom build entries Next appended to `tsconfig.json` were removed after the successful build.
- Current read-only ADB check shows `com.aura.ai.debug` is installed and running on the Honor (PID 22957); this corrects earlier notes that it was absent. Retained logcat contains no recent voice-turn events, so hands-free behavior remains unverified.
- The Option 3 APK above is still not installed; it requires approval for its exact hash. Neither device has confirmed audible playback of Option 3 yet. PC key/configuration and phone key/configuration remain independent.

## 2026-10-30: Windows/web Option 3 and PC preview

- The PC/web Settings screen now has **Save & select Austrian voice · Option 3**, wired to the same previously generated preview ID as Android. It requires the PC's saved ElevenLabs key, saves/selects without generating or charging for another preview, and reports provider errors in the Settings status.
- Web `pnpm typecheck` passed after the change. Isolated production `next build --webpack` succeeded in `.next-aura-option3-build`; the initial default Turbopack build failed on a denied locked temp folder. A subsequent `pnpm typecheck` passed after Next updated the separate preview type paths.
- Started the PC preview hidden on port 3008; `http://127.0.0.1:3008/` returned HTTP 200, and the compiled client bundle contains the Option 3 action.
- No PC ElevenLabs key was configured/used by this action and no external voice was saved or selected on the PC during this turn. The actual voice remains unverified until the user saves the key, clicks the action, and plays the preview.

## 2026-10-30: Honor microphone permission blocks hands-free

- Read-only Android package inspection confirms `android.permission.RECORD_AUDIO` is `granted=false`; `appops` reports `RECORD_AUDIO: ignore`. Aura cannot capture speech under this permission state, which explains why its listener has no recognition/voice-turn logs.
- Opened Android's standard Aura app-details screen on the connected Honor. No permission was changed or bypassed. The owner must set **Permissions → Microphone → Allow while using the app** (or the closest equivalent shown by Honor MagicOS).
- Installed Aura is still the prior debug build, not the new Option 3 APK. Its process was running, Chrome had been foreground, and no voice request was present in retained logcat.

## 2026-10-30 follow-up: Aura foreground with mic denied

- Rechecked Honor: microphone permission remains `granted=false` and `RECORD_AUDIO` app-op remains `ignore`.
- Brought the existing Aura debug app to the foreground (`com.aura.ai.debug/com.aura.ai.MainActivity`). No build, permission, app-op, or install changes were made. The next action must be the owner's tap through Android's microphone permission UI.

## 2026-10-30: PC preview runtime recheck

- The existing PC preview on port 3008 returns the Aura page and CSS/JavaScript assets with HTTP 200 from the host. This alone does not establish that the browser rendered or operated the app.
- In the user's current embedded browser tab, Aura renders as unstyled default HTML. The stylesheet link has no attached `CSSStyleSheet` in that browser context, computed body text is Times New Roman, and clicking Settings leaves the app on the home screen with no dialog. Browser console returned no warnings/errors.
- PC Settings and voice selection are not runtime-verified. The PC ElevenLabs config endpoint still reports no key configured. Continue by diagnosing why the embedded browser does not apply the served stylesheet and why Settings does not open; do not claim Option 3 is active on PC.

## 2026-10-30: Option 3 saved to connected ElevenLabs library

- The user explicitly chose Option 3. Saved the existing generated sample as **Aura Austrian Male — Option 3** in the connected ElevenLabs voice library (`voice_id: TqK0pPhqb2Kaoa1VWUMI`). No new preview was generated, no alternatives were discarded, and this save returned successfully.
- This does not by itself configure the API key stored separately by Aura on Windows or Android, nor prove that either app has selected or spoken the voice. PC voice settings remain inaccessible in the current unstyled embedded preview; the Android Option 3 APK is still uninstalled pending approval for its exact hash.

## Correction: PC preview now serves the production build

- Replaced the dev server on the existing port 3008 with the already-verified production build in `.next-aura-option3-build`, keeping the user's link unchanged.
- Reloaded the existing embedded browser tab. The production UI now renders with styling, and the Settings button opens the model/settings dialog. The Austrian voice section and Option 3 action are visible.
- The Option 3 action is disabled because `/api/elevenlabs/config` reports no PC key configured. No credential was entered. The page's interactive Settings behavior and styled rendering are now verified, but voice activation and playback remain pending the PC key.

## 2026-10-30: Idempotent selection of saved Option 3

- Saved the user's selected Option 3 in the connected ElevenLabs voice library (`TqK0pPhqb2Kaoa1VWUMI`). Updated both PC and Android selection flows to load the user's saved voices first and select the existing Option 3 if present, avoiding a duplicate save. If it is not present for that API key, the existing save-preview flow remains available.
- Android focused test `SettingsElevenLabsAutoLoadTest`: 3 tests passed after updating the regression case to represent an already-saved Option 3. `:app:assembleDebug` succeeded. New APK: `android/app/build/outputs/apk/debug/app-debug.apk`, SHA-256 `56AEB682028300405201C334AE96AF94D70BFBC91EC4E9C0E10C4EA58925BA24` (105,746,780 bytes). This exact build is not installed; previous approval does not apply.
- PC `pnpm typecheck` passed, and `next build --webpack` passed with isolated output `.next-aura-option3-idempotent-build`. The build updated `tsconfig.json` with output-only type paths; those new entries were removed afterward.
- Restarted the same port 3008 with that production output. Rechecked the existing embedded browser: styling is present, Settings opens, and the Austrian voice panel shows the PC key field and Option 3 action. The Option 3 action remains disabled because the PC ElevenLabs config is unconfigured. No key was entered; no voice playback has been verified on PC or phone.

## 2026-10-30 latest Honor recheck

- Wireless ADB currently lists the Honor twice under duplicate TLS serials. On the working serial, `com.aura.ai.debug` is installed at version 1.0.0, but it is not running and Chrome is in the foreground.
- Android still reports `RECORD_AUDIO: granted=false` and AppOps `RECORD_AUDIO: ignore`. This prevents microphone-based acceptance testing until the owner grants it in Android Settings. No permission was changed.
- The current candidate APK remains uninstalled pending approval for SHA-256 `56AEB682028300405201C334AE96AF94D70BFBC91EC4E9C0E10C4EA58925BA24`.

## 2026-10-30: Option 3 activation recheck
- The connected ElevenLabs voice library confirms the saved voice `Aura Austrian Male — Option 3` exists (voice ID `TqK0pPhqb2Kaoa1VWUMI`), described as original deep masculine Austrian-accented English with a subtle metallic tint.
- The live PC Aura instance at `http://127.0.0.1:3008/` returns `configured:false` from `/api/elevenlabs/config`; the PC is still using its device fallback voice. No key was read or changed.
- Settings visibly has `Save & select Austrian voice · Option 3`, currently disabled until a key is saved on this PC. Android key storage is separate. The exact current APK remains uninstalled.

## 2026-10-30: Voice-turn source check
- Re-read Android voice routing: `FastVoiceCommandRouter` answers clock and simple arithmetic locally before the model call. The exact test request “Yo, yo, yo, what is five plus five?” is expected to return `10` without entering the delayed acknowledgement path. “I'm on it” is a fixed acknowledgement queued after 5 seconds only when a model request has not produced an answer token.
- Focused Gradle unit tests passed: `FastVoiceCommandRouterTest` and `VoiceReplyAcknowledgementPolicyTest` (BUILD SUCCESSFUL; 2 test classes, no failures).
- This points the reported math-turn failure toward the live captured transcript/installed runtime path; the source fast-route test itself passes. Current Honor state still has RECORD_AUDIO denied, no running Aura process, and the latest candidate APK is not installed, so real-device reproduction is not currently available.

## 2026-10-30: PC agent can activate named visible controls
- Added a Windows UI Automation action for activating one exact, visible, enabled button, menu item, hyperlink, tab, list item, checkbox, or radio button in one uniquely matched window. Checkboxes and selection controls return a verified state when Windows exposes it; button invocation is reported separately from downstream app completion.
- The action requires an explicit user request, rejects ambiguous window/control matches, and requires a separate affirmative reply after Aura asks about a consequential control (for example Send or Delete). It uses UI Automation only; no arbitrary shell execution or coordinate clicking was added.
- The phone pairing description now includes named control activation. The isolated production build and direct API/UI Automation checks are recorded in the verification section below.
- `pnpm typecheck` passed and control-policy checks passed 4/4. The local shell's worker-spawn restriction was bypassed by running the isolated build through the connected PC runner.

## 2026-10-30: isolated PC control build and runtime verification
- Built the updated source successfully with `next build --webpack` into `.next-aura-desktop-controls` on the connected Windows PC. The local restricted shell still cannot spawn Next workers (`spawn EPERM`); the authorized PC runner completed the build. Next's temporary `tsconfig.json` / `next-env.d.ts` entries for this dist folder were removed afterward.
- Started the isolated production preview on port 3009, tested it, then stopped that preview. The regular PC preview on port 3008 was not replaced or modified.
- Runtime GET `/api/windows-control`: HTTP 200, listing 16 visible windows and 185 Start-menu apps.
- Runtime window inspection on an open Notepad document returned only an `editable text field` marker and Automation ID; the document text was not returned. This caught and fixed a pre-existing field-content leak in control inspection.
- Runtime activation of the reversible `Details` radio button in `This PC` returned HTTP 200 and Windows confirmed the selected state.
- Runtime activation request for `Delete` without confirmation returned HTTP 409 with a separate-confirmation requirement; no control was activated.
- `pnpm typecheck` passed; the focused desktop-control policy suite passed 4/4. The full OpenRouter tool-call flow and Android-to-PC action path are not yet verified, and the new build has not been deployed to the regular PC app.
# Current verification — 2026-11-04

- Honor → PC Ollama network reachability: verified. The phone reaches `http://192.168.8.18:11434/api/tags` and sees `qwen3:1.7b` and `qwen3:4b-q4_K_M`.
- Aura Android Settings: provider switched to Local Ollama through the app UI; PC endpoint shows ONLINE; `qwen3:1.7b` is selected. A phone-originated `/api/chat` request with `think:false` returned `AURA_LOCAL_OK` in 13.68 seconds total (11.46-second model load, about 2.22-second generation) and used `keep_alive:0`.
- Phone hands-free acceptance: pending. Android reports Aura's mic is muted while another voice session holds the microphone. Release that session before retesting.
- Existing web math ASR alias fix: 2/2 focused tests passed; TypeScript check passed. Existing Android suite last recorded at 721 tests passed, 0 failures/errors/skips. These prior checks are not a fresh rerun of all suites in this follow-up.
- Follow-up: TypeScript passed and six inline wake/arithmetic assertions passed. Android `:app:testDebugUnitTest` succeeded but was UP-TO-DATE, so test methods were not executed in this invocation. The earlier executed 721-test result remains the latest full Android run. Phone-to-PC model inference succeeded, but in-app speech remains untested.


## PC voice follow-up — 2026-11-05

- User reports audible output but incorrect words; no transcript was visible after returning to Aura. Exact recognized text is unknown.
- Wake-plus-local-command alternative selection now prefers a recognized deterministic command; focused assertions pass 2/2.
- Browser chat now flushes its latest in-memory conversation on page hide/page exit. This reduces the chance of losing a just-spoken turn, but does not establish that browser speech works while hidden or improve every ASR result.
- `pnpm typecheck` passed. An isolated Webpack production build passed; its preview returned HTTP 200 on loopback and was stopped. Its temporary output was removed. The live PC microphone/transcript test and page-hide persistence behavior remain unverified. The regular preview was not replaced.


## Honor voice and Android test recheck — 2026-11-05

- Phone connected over wireless ADB; Aura debug v1.0.0 installed, microphone/notification permissions granted, foreground `WakeWordService` active. Audio history shows Aura was briefly silenced while ChatGPT used the mic, then became unsilenced. No new spoken acceptance test was performed.
- Focused `WakeWordSpeechPolicyTest` retry reached `:app:compileDebugKotlin`, then made no visible task progress for several minutes while a Java process used approximately 1 GB RAM. Stopped it to limit PC load. Test report timestamp is unchanged; result **not run / unverified**.


## Focused Android wake-policy test — 2026-11-05

- A temporary JVM harness compiled the exact production `WakeWordSpeechPolicy.kt` and `WakeWordDetector.kt` sources plus the repository's `WakeWordSpeechPolicyTest.kt`; **11/11 passed**, 0 failures/errors/skips. Temporary harness removed after the test.
- Full Android app compile/test remains unverified: the app Gradle run stalled at `:app:compileDebugKotlin` and was stopped before tests. The passing isolated policy suite does not verify APK integration or device behavior.


## Android response-path code review — 2026-11-05

- Source review: the Android service persists accepted user commands to Room, persists final answers and recovery replies, and queues final TTS. The delayed “I'm on it” acknowledgement is scheduled after 5 seconds if no answer token has started.
- This does not prove the Honor's current installed app follows the latest source or that a live transcript is correct. Need a fresh device test correlated by status-only logs before changing the model/voice path.


## PC preview — 2026-11-05

- Restored `http://127.0.0.1:3008/` from the existing `.next-aura-desktop-controls` production output; HTTP 200 verified.
- The running preview is the older October 30 build. Current transcript-save and wake-selection changes are not deployed. No saved settings or chat history were changed. Approval is pending before replacement.


## PC hands-free transcript selection — 2026-11-05

- Updated browser wake handling to choose the first complete transcript in browser ranking order, avoiding the former longest-text heuristic. Deterministic arithmetic candidates remain eligible for the local answer path.
- Focused web tests passed 5/5; project typecheck passed; production Webpack build completed. Updated PC preview at `http://127.0.0.1:3008/` responds HTTP 200.
- Real speech acceptance remains pending: no transcript or spoken answer has yet been verified after this deployment.

## Voice transcript durability update — 2026-11-05

- Voice commands now write the recognized user text to the active local conversation history synchronously before AI processing, reducing loss risk when the browser is backgrounded.
- Focused suite 5/5, project typecheck passed, separate production build completed, isolated HTTP 200 check passed. No microphone turn was tested. This additional change is built locally but not on the port 3008 preview pending approval.
## PC hands-free delayed-echo guard — 2026-11-06

- Browser voice now filters delayed final transcript echoes of Aura's just-finished speech for two seconds, in addition to the existing live echo/barge-in logic.
- Verification: focused suite 9/9 passed; `pnpm.cmd typecheck` passed; isolated Next.js 16.3.3 Webpack production build succeeded with typecheck run separately. Local isolated server `http://127.0.0.1:3010/` returned HTTP 200 and included Aura/Hands-free UI. Existing `:3008` preview unchanged.
- The first build attempts exposed protected temp-folder access, process spawn restrictions, and low disk space. Cleaned only temporary output folders created in this task, recovering 136 MB; no existing app data, user backup, or prior build output was removed.
- Real PC mic/transcript/TTS/barge-in remains unverified. Root source has no `.git`; Git resolves to the user's home, so no branch/commit is available. No commit was made.

## Android cloud-only chat availability — 2026-11-06

- Linked GitHub integration branch fixed the readiness bug: cloud-only settings can enable Chat/Talk when cloud URL/model/key are present, and the header names cloud-first, cloud-only, or Ollama-only routing. Existing router/fallback remains.
- Focused and full app/voice tests passed; fresh APK assembled and signature-verified. SHA-256 `C07912A9B18D9D8827C9ABE427DB23A46B8F3A5F49AED8B69BD55F221647581B`; package `com.aura.ai` v1.0.0/code 1. Exact branch/commit details are in `aura-ai-integration/AI_HANDOVER.md`.
- Automated verification only. Honor disconnected; no install, live voice, provider call, or WhatsApp phone test. Root checkout still has no verifiable Git metadata.

The linked integration-branch commit for the Android cloud-only readiness repair is `a0a4606`. It is a separate valid Git worktree; the original root workspace has no verifiable Git metadata.

## Honor app update and startup — 2026-11-06

- Honor reconnected. Backed up accessible `com.aura.ai` private files before installation; verified matching package/version/signer; installed the new debug APK in place. MainActivity resumed and recent logcat scan had no fatal startup exception. The distinct `com.aura.ai.debug` app was not changed.
- The updated app still needs live user speech acceptance. No microphone, wake, interruption, Ollama/cloud inference, or WhatsApp action is claimed as passing. Backup retained under `aura-ai-integration/device-backups/` and not committed.

The latest device-startup handover commit `1a40245` was pushed to the linked GitHub integration branch; no main change. The root working folder still has no verifiable Git checkout.

Android voice changes (`6e2a221`) and verified handover (`ac8c9bc`) are pushed on the linked integration branch; 56 automated tests passed and a signed debug APK was built. It remains uninstalled. No phone or live-provider test was performed. See `aura-ai-integration/AI_HANDOVER.md`.

Wake-listener callback recovery (`1eb7027`) and publication record (`86e2f72`) are also pushed. The latest automated run passes 58 tests and builds a signed APK; it remains uninstalled. No phone or live-provider test was performed.

## Android voice overlap build — 2026-11-06

On the linked `aura-ai-integration` checkout, the existing Aura branch now has code-level mic monitoring during TTS and echo-filtered interruption handling. Full unit/build verification passed: 56 tests across app and voice library, zero failures/errors/skips; debug APK package/version/signer verified and SHA-256 recorded in the branch handover. The APK was not installed and ADB was not used. Honor device voice, real provider calls, and WhatsApp remain unverified. Root source remains outside a verifiable Git checkout; detailed code records are in `aura-ai-integration/AI_HANDOVER.md`.

The wake-triggered mic-handoff guard also passed full Android/voice verification: 60 tests, no failures/errors/skips; APK built and signature verified but not installed. No ADB or real provider call was made. See the linked integration handover for the exact hash and remaining phone checks.

Implementation commit `cb04a22` records the fix on the linked integration branch; no main merge or APK install.

The source and handover commits `cb04a22` and `25e9af6` are published; APK remains uninstalled.

## Current continuation boundary — 2026-11-06

- The Windows/web Aura project remains in this folder, but this folder has no `.git`. Git resolves to `C:/Users/shawn`, an empty `master` checkout spanning the user profile, so no Windows source files were changed or committed. No repository was initialized.
- The Android integration checkout remains separate at `aura-ai-integration`, on `integration/aura-voice-consolidation`. Latest wake-recognizer code and the fresh, uninstalled debug APK are documented there; 73 tests report passed, with Android/provider acceptance pending.
- Next: continue isolated Android work. For Windows/web implementation, first restore/provide its existing project checkout and correct remote without overwriting the current local source.

## Windows/web validation — 2026-11-06

- Existing Windows/web source typecheck passed (`tsc --noEmit --incremental false`). Five existing test files passed 21/21 tests after the restricted Node worker launch was retried with required process access. No Windows production build or real microphone check was run.
- Source files were not edited. Root `T1000-main` has no `.git`; Git resolves to the user profile's empty master checkout, so no root commit/remote operation was performed. Preserve source until the correct project checkout is available.

## Latest Android branch status — 2026-11-06

- Wake standby now prefers Android's on-device recognizer when available and falls back to the system recognizer if creation or language support fails. Automated policy and build verification: 74 tests passed, zero failures/errors/skips; APK signature/package verified, SHA-256 `4930072AF2184041BD9482DFC67E8B9012347D5B92538DB46F0631C31BB8E3B6`. Not installed; no device claim.
- Commits `8756b1d` and `66d56a5` are published on `integration/aura-voice-consolidation`. `main` is untouched. Honor is disconnected; do not use ADB or install until it reconnects and the exact APK has approval.

## Current Android continuation — 2026-11-06

- Android source remains on `integration/aura-voice-consolidation`. Memory recall/prior exchange context is implemented; 81 app/voice tests passed and the debug APK assembled and signature verified. APK SHA-256 is recorded in `aura-ai-integration/AI_HANDOVER.md`; it is not installed.
- Source `13b64ed0d788be2881e8375f798fc999b715e45b` and handover publication record `b396baf3df81a92d9194b82b6013a8fdfdd924ad` are pushed; `main` untouched. No real-device or live-provider result claimed.
- Honor remains disconnected. Continue source/test work without ADB. Resume actual voice, Ollama/cloud fallback, TTS, interruption, and WhatsApp acceptance checks after reconnection.
- Root Windows/web source remains unmodified because `T1000-main` has no valid project Git checkout or remote; Git resolves to the profile-level empty repository. Do not initialize a new repository or stage profile files.

## Offline quick-answer progress — 2026-11-06

- Android now has deterministic local-time and arithmetic replies that do not require a model. All other requests still require a backend.
- 86 app/voice automated test reports passed; a fresh signed APK was built but not installed. No Honor or live cloud/Ollama acceptance was done.
- Published commits: implementation `bfe0f2ef81da6205f706e487684f9fd2a38730b2`, handover `97baa3e4f5b9a148ff2e19e80bd48ad0ba3435b6`; branch `integration/aura-voice-consolidation`; `main` untouched. The Windows/web root still has no safe Git checkout, so its source was not modified.

## Android voice configuration update — 2026-11-06

- Persisted Android voice pitch and speaking-rate controls are now available in the existing Settings screen; selected voice identity remains unchanged. Cloud-provider voice prosody is controlled by the provider. Accent is not verified from tuning values.
- 88 app/voice test reports passed, and the fresh signed APK remains uninstalled. No Honor or live backend/device acceptance was possible.
- Published implementation `af603cf83fe379e275681b4676b8c298505b39e5` and handover commit `be455a66ccaa5b24b972a88b8ec4423ccf792028`; `main` unchanged. Windows/web source still has no valid project checkout and was not modified.

## Android wake recovery update — 2026-11-06

- Wake timeout/no-match recovery is now prompt (800 ms) with error backoff reserved for actual recognizer failures. Full app/voice test reports show 90 passes; fresh signed APK remains uninstalled and no real-device wake behavior is verified.
- Published implementation `abf83a815d7311d153fbf3eb4e347e7394f0585c` and handover `f7107c36ab7bcb4a3fabbb05fe0ad5e4b05a2b00` on the integration branch; `main` unchanged.
- Continue code work without ADB. Honor acoustic wake, voice, live backends/actions still require device/provider validation. Windows/web source still has no valid Git checkout and is unchanged.

## 2026-11-12 PC hands-free test result

- PC TypeScript check passed. 11 existing Node test files: 42 tests, 41 passed, 1 failed.
- The failing one-word interruption policy case is in tools/hands-free-policy.test.mjs; word "it" is treated as echo for TTS "I'm on it.".
- No PC source was edited because the root directory has no valid Git checkout/remote. Restore the existing repository connection before modifying PC code.
- Android local changes/tests/APK and Honor status are documented in aura-ai-integration/PROJECT_STATUS.md; Honor is disconnected and no current APK was installed.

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

## App identity and device state — 2026-11-12

- Primary app selected: original Terminator-skull Aura, package `com.aura.ai.debug`.
- Removed the mistaken T1000 app (`com.aura.ai`) after preserving its data archive at `aura-ai-integration/device-backups/com.aura.ai-preupdate-20261112-BA1F.tar` (SHA-256 `2A30FFC8E80FB427916F849C131E3BFAE38F1926E2FF358CEB172B8EDAC29808`). Aura's own stored data was not cleared and its earlier backup remains preserved.
- ADB verified Aura is the only installed app among those two package IDs and its main activity was foreground after launch.
- No new build/install or voice acceptance test was performed. Wake recognition, transcript accuracy, spoken conversation, Ollama/cloud fallback, and interruption remain unverified for original Aura.
- Source work remains blocked on a verifiable original Aura Git checkout/remote; the current root folder resolves to an empty profile-level Git repository with no remote. Do not use the T1000 integration branch as Aura source.

## Original Aura source checkout — 2026-11-12

- Confirmed source mismatch: both accessible GitHub repositories named `aura-ai` build/display T1000 (`com.aura.ai`); `aura-ai-integration` is the T1000 `integration/aura-voice-consolidation` checkout at `d5d0fe9`.
- Likely original Aura code exists in local `android/app` (base package `com.aura.ai`, debug package `com.aura.ai.debug`, label Aura AI), but the current parent folder has no valid project Git history or remote. It was not edited. The generic `AndroidStudioProjects/audio` sample is unrelated.
- Required next step: obtain/restore the original Aura Git remote and branch, then read that checkout's handover/status and continue the voice/backend repair there. Current phone remains single-app Aura; no new build or voice test in this investigation.

## Local source provenance follow-up — 2026-11-12

- No original Aura Git checkout was found in the checked local locations. `Aura-Voice-Subsystem-review` is the separate voice/demo repo; `Documents\gitapp` and `AndroidStudioProjects\audio` are unrelated.
- Local `android/app` builds an Aura-labeled debug package but contains T1000-named entry/theme classes; its provenance against the installed original skull UI is not established, and there is no project remote/history. It remains untouched.
- The Honor has only `com.aura.ai.debug` installed for Aura/T1000; the separate `com.aura.ai` T1000 package was removed after its data backup. Voice still requires fresh acceptance testing.
- Next required input: original Aura repository URL/branch or restored verifiable checkout. Do not use T1000 code as a substitute.

## Installed Aura source/signature comparison — 2026-11-12

- Read-only APK copy from Honor is preserved at `device-backups/current-aura-installed-20261112.apk` (SHA-256 `71E67A0401169347EED51739C15C9A56BB6EAFA6E347E7B57B5B6903DC0DB0E8`). It is `com.aura.ai.debug`, label Aura AI, version 1.0.0; signature verification passes.
- The local `android/app` debug artifact is also `com.aura.ai.debug` and uses the same signing certificate (`59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`), so it is install-compatible. This does not establish exact code provenance.
- Git history shows the connected `ferreiraeshawn8209-app/aura-ai` project was visibly renamed from AURA AI to T1000 in Sep 2026. Its current branches build `com.aura.ai` without the local `.debug` suffix. Do not install those artifacts as Aura.
- No application source was changed. Original Aura voice, interruption, transcript, memory, device actions, and backend behavior remain to be tested/fixed. Safe code work still needs the original checkout or the owner's explicit direction to proceed against the unversioned local source.

## Aura microphone and local Ollama diagnostics — 2026-11-12

- Honor connected; only original Aura `com.aura.ai.debug` is installed. At observation time its wake service was running, microphone RECORD_AUDIO permission/app-op was allowed, and AudioService reported unsilenced VOICE_RECOGNITION capture with Android echo cancellation. A quiet foreground notification exists. This does not verify speech recognition or spoken replies; Aura was not in foreground.
- Honor reached PC Ollama and discovered both `qwen3:1.7b` and `qwen3:4b-q4_K_M`. Direct PC Qwen 1.7B returned `10` with `think=false`; cold model load accounted for ~20s of a ~22s response. Default thinking with a 24-token cap yielded no answer text after 43s. This diagnoses the standalone Ollama API only, not Aura's installed-app request path.
- Local source inspection shows the unversioned candidate `OllamaRepository` already disables Qwen3 thinking and has a 120s default request timeout. Since installed source provenance is unverified, this is not treated as proof that the installed APK contains that behavior.
- No speech was spoken; no voice end-to-end pass, automated test, build, or install occurred. Voice/wake/transcript/interrupt acceptance remains pending.
- Source edits remain blocked by missing original Aura Git checkout/remote under AGENTS.md. Next: restore that checkout or explicitly revise the source-preservation rule for local `android/app`.

## Honor app selection check — 2026-11-12

- The only Aura/T1000 app installed is the original Terminator-skull Aura: label `Aura AI`, package `com.aura.ai.debug`, version `1.0.0` (code 1). The T1000 package `com.aura.ai` is absent, so no second app was removed in this check.
- The resolved launcher activity is `com.aura.ai.debug/com.aura.ai.MainActivity`. Current foreground activity was Zoho Mail.
- No app data, APK, source, or settings changed. Voice and build checks not run.
- Keep the phone app selection on original Aura. Do not use the separate T1000 integration checkout/package.
- Git remains unscoped to this project: no `.git` under the workspace; parent resolution points to `C:/Users/shawn`. No staging or commit performed.

## App Builder Ollama local-only repair — 2026-11-12

- After explicit owner authorization, updated the existing Android Aura Builder in place. Local Ollama builds disable provider fallback; the screen checks installed model availability and shows provider, local/cloud mode, endpoint, model and diagnostic detail. Explicit cloud selection remains available. No saved settings, credentials, models, databases or generated user apps were changed.
- PC diagnostics: Ollama `0.40.13`; `qwen3:1.7b` and `qwen3:4b-q4_K_M` installed/running; tags endpoint worked on loopback and LAN. Direct local Qwen 4B request returned `LOCAL_AURA_BUILDER_OK` (HTTP 200). This is not an Android Builder generation test.
- Focused tests: 2/2 passed after correcting test setup. Full Android unit suite: 735/735, 169 suites, no failures/errors/skips. Debug APK built: `com.aura.ai.debug`, version `1.0.0`, SHA-256 `AD96184130B53C1241B16B4A38DE0BAEC4498243876DA4DE294BFA8C79951BE6`; signer SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`.
- Before install, backed up app data to `aura-ai-integration/device-backups/com.aura.ai.debug-pre-AppBuilder-install-20261112-053332.tar` (14,148,608 bytes; SHA-256 `4EB16096306343C02D1DBB12A56FD7AB0097F4402A561A039F8294729B8053F5`). Pulled the old installed APK and confirmed matching signer. `adb install -r` succeeded; no uninstall/reset. The APK pulled back from the phone exactly matches build SHA-256 `AD96184130B53C1241B16B4A38DE0BAEC4498243876DA4DE294BFA8C79951BE6`. Only original Aura package is installed. Existing Room database/WAL/SHM and three saved HTML apps remained present; package/version and MainActivity verified.
- Honor Builder card displayed `Connected to the local Ollama model` and `Building with Local Ollama (qwen3:4b-q4_K_M)`. Existing prompt was a long Talk Producer AI specification; it was not changed or submitted by this agent. No new HTML appeared in `files/built_apps`. The phone later showed `com.camerasideas.trimmer` in front, so no more UI actions were taken. Local connection is verified; completed generation/preview/export and exact 402 reproduction remain unverified. No cloud usage or voice test in this task.
- Git branch `codex/aura-original`, baseline `520d8d8`, source/test commit `a85259e`, no remote/push. This documentation follow-up records the phone-side exact APK hash. Unrelated nested worktree state untouched.

## App Builder generation timeout guard — 2026-11-12

- Observed on Honor: the saved large Talk Producer specification ended with a local model timeout after 381 seconds. Aura reported local Ollama connected; no new HTML was produced. The request was not sent to a cloud provider.
- Updated local Builder generation to cap output at 3,072 tokens and 60,000 characters. Local provider fallback remains disabled for local builds. Existing prompt, settings, database, and generated apps were preserved.
- Focused Builder tests passed 3/3; `:app:assembleDebug` passed (clean run 19m49s, with existing deprecation warnings).
- Built and installed original Aura package `com.aura.ai.debug` version `1.0.0`, APK SHA-256 `2C1EB3B15E6752DA95F1DD875AA68430AA7FEF1100B8DE70C12F54C672C97BFC`, signer matches existing app. Installation used `adb install -r` after private app-data backup; no uninstall/reset. Room database/WAL/SHM and three saved HTML files remain present.
- Private-data backup: `aura-ai-integration/device-backups/com.aura.ai.debug-pre-builder-budget-20261112.tar`, 14,175,232 bytes, SHA-256 `65ADA2145770E6B02E9F437B919A963C4FA9417DFE598FB9F4115757E849D86C`.
- Git: local branch `codex/aura-original`, code/test/handover commit `30b39d5`; no remote/push.
- Pending: the phone was in Chrome after install and the owner said they would check Aura Builder. The new cap has not yet been exercised by an on-device generation, preview, or export. Voice was not tested.

## 2026-11-12 — Builder and transcript repair candidate

- Builder now limits one local response to 1,024 tokens / 20,000 characters and no more than 180 seconds; instructions target a compact working first slice. Local-only inference remains selected with automatic provider fallback disabled.
- Voice transcript-merger changes reject incomplete fragments and retain the accepted transcript while Aura processes the response.
- Focused Android tests passed: AppBuilder provider policy 4/4, transcript merger 19/19, voice state manager 4/4 (27 total). APK assembly passed after regenerating KSP metadata with incremental KSP disabled for that Gradle run.
- Fresh debug APK: `com.aura.ai.debug` v1.0.0, SHA-256 `410F51356E8F7C6CC03DF246C3E9E7EAAD9D887676F5D46E4E2DDBFC51F5ED24`; signer matches the installed Aura certificate. Not installed; requires approval for this exact build.
- PC Ollama tags endpoint answered and listed `qwen3:1.7b` and `qwen3:4b-q4_K_M`. No model generation was issued. The new Builder cap has not yet been tested on the phone; no preview/export result is verified.
- Build issue found and worked around: stale KSP classpath metadata caused `StreamCorruptedException`; `--project-prop=ksp.incremental=false` regenerated it, after which the combined focused tests and assemble succeeded in 9m48s. No build outputs were deleted.
- Git: branch `codex/aura-original`, HEAD `471ef9d`, no remote configured. Code/docs changes are uncommitted; unrelated nested worktree status was left untouched.

## 2026-11-12 — measured local Qwen generation budget

- Direct PC Ollama check with `qwen3:4b-q4_K_M` returned complete small counter HTML: cold request 71.9s, warm request 229 output tokens / 801 characters at 51.7s model evaluation (~4.4 tokens/s). No cloud provider was used. This was a local API test, not an Aura Builder test.
- Builder cap is now 512 output tokens / 10,000 characters; Builder request timeout is bounded to 150–180 seconds. HTML must contain an opening document tag and closing `</html>` before it is saved, so truncated output fails clearly rather than being stored as a finished app.
- Focused tests passed 29/29 (Builder 6, transcript merger 19, voice state 4). `assembleDebug` succeeded in 9m27s using `--project-prop=ksp.incremental=false`.
- Latest APK: `com.aura.ai.debug`, label Aura AI, v1.0.0, SHA-256 `CC15E20CDD0A8462F9438D4F5A9C52AC3DC0BFFB19D95A258660FBA3F671EC44`; signature verified and matches installed Aura signer. It has not been installed; phone Builder generation, HTML file creation, preview, and export are pending exact-build approval.
- Existing saved Talk Producer prompt and app data were not changed. No 402 reproduced; no cloud inference attempted.
- Git branch `codex/aura-original`, HEAD `471ef9d`, no remote. Code and handover updates remain uncommitted; nested unrelated worktree untouched.
- Latest ADB check found no connected Honor. Install approval for the exact APK is pending; no phone operation was performed.
- Honor has since reconnected. Read-only ADB shows original package `com.aura.ai.debug`, v1.0.0, with no separate `com.aura.ai` T1000 package. The latest `CC15E20C…F671EC44` candidate is still not installed; approval remains pending and no backup/data/UI operation was performed.

## 2026-11-12 — approved Builder APK installation

- Backed up Aura private data before install: `aura-ai-integration/device-backups/com.aura.ai.debug-pre-CC15-20261112-082724.tar`, 14,147,072 bytes, SHA-256 `778890238E4CC5320F92F7929DC3237D76C5F7A0ACAE050DC7CDD004446DBB73`, 126 entries. Verified database, settings and three existing built HTML apps are included.
- `adb install -r` succeeded for approved APK `CC15E20CDD0A8462F9438D4F5A9C52AC3DC0BFFB19D95A258660FBA3F671EC44`; package `com.aura.ai.debug`, label Aura AI, v1.0.0. Installed APK was pulled back and SHA-256 matched exactly. Signature matches pre-install app. No uninstall or data clear.
- Honor Builder screen shows local Ollama connected and selected model `qwen3:4b-q4_K_M`.
- Builder input already contained a long prompt. It was left unchanged and not submitted. Short generation, output creation, preview and export remain untested pending authorization to temporarily replace the current input or owner clearing it.

## 2026-11-12 — Builder timeout follow-up

- Direct local Ollama test with `qwen3:4b-q4_K_M` returned a complete compact HTML page in 39.7 seconds (48 prompt tokens, 107 output tokens, 401 characters). This verifies direct PC inference, not Aura Builder's save/preview flow.
- Honor was connected but foregrounded on another app during the read-only check. No Builder error/log from the latest attempt was captured. The existing long Talk Producer prompt was preserved.
- Installed Aura APK remains `com.aura.ai.debug`, SHA-256 `CC15E20CDD0A8462F9438D4F5A9C52AC3DC0BFFB19D95A258660FBA3F671EC44`. It caps one Builder request at 512 output tokens and 150–180 seconds. Device-side successful generation remains unverified.
- Likely cause is the size and breadth of the multi-feature prompt relative to one-shot HTML generation on Qwen 4B; this is an inference, not a captured trace. Need test one short screen in the actual Builder while preserving the current prompt.

## 2026-11-12 — App Builder model choice and speed check

- Added a Builder-only local model selection stored as a separate DataStore preference. By default, Builder follows the existing chat model; selecting another installed model affects Builder only. Builder continues to disable cloud fallback for local inference.
- Same compact local request: `qwen3:1.7b` returned complete HTML in 23.3s; `qwen3:4b-q4_K_M` returned complete HTML in 39.7s. Direct PC API tests only; actual Aura Builder generation is still unverified.
- Focused Builder tests: 7 passed, 0 failures/errors/skips. APK assembly succeeded in 13m15s. New APK SHA-256 `D7F8322BDA43C98A2FF7099EB749ED87F3807A2301451EAF0585AA20330CFCD6`; package/signature are compatible with the original Aura. It has not been installed; previous approval was for a different APK hash.
- Next: back up and install only after approval for this exact hash, then exercise dropdown and in-app short prompt. Keep the existing long prompt intact until copied/approved for replacement.

## 2026-11-12 — Approved APK installed; device test interrupted

- Fresh private app-data backup verified before updating: `aura-ai-integration/device-backups/com.aura.ai.debug-pre-D7F8322B-20261112-090526.tar`, SHA-256 `BEDABE1F38680DC9414BC82EBEB9B6160F836384A336BE91D1F6A5FF69B23D59`. It contains Aura's database, settings, and three prior generated HTML apps.
- Installed only the approved `com.aura.ai.debug` APK with `adb install -r`; no uninstall/data clear. Pulled APK hash matches `D7F8322BDA43C98A2FF7099EB749ED87F3807A2301451EAF0585AA20330CFCD6`; original signing certificate matches.
- Builder status and the new model-selector control rendered on the Honor with local Qwen 4B. A screen shift caused the selector tap to start the long Talk Producer request; Aura was force-stopped to cancel the unapproved long generation. No new HTML file was created. The dropdown change and actual short Builder generation remain unverified.
- The prompt was transient and is no longer present in full after stop/reopen; targeted search of saved chat/task tables in the pre-install database found no matching Talk Producer text. It may need to be re-entered. No app data reset occurred.
- Focused Builder tests 7/7 passed; APK assembly and exact installed-hash verification passed. Direct local model tests: 1.7B compact page 23.3s; 4B 39.7s. These do not verify Aura Builder save/preview.

## 2026-11-12 — Builder draft persistence

- Builder prompt now saves locally to a separate DataStore preference after a 300 ms pause and immediately before generation; it restores on opening Builder without overwriting current typed text. Clearing the prompt removes the saved draft. No database schema change.
- Focused tests passed 9/9; Android APK assembly passed in 4m23s. New original Aura candidate SHA-256 `3FB0AF7496A94E53218BB3BBE7C7AE83056256579D47093445D3D38576F7B952`; package/signature verified. Candidate is not installed; earlier approval applied to a different hash.
- The lost Talk Producer prompt was not found in backup chat/task rows and is not restored. Device draft save/restore, dropdown, and generation remain unverified.
- Next: seek approval for this exact build, back up data, then install and verify saved draft survives app process stop/relaunch before testing Builder generation.

## 2026-11-12 — Builder cancel control and rebuilt candidate

- Builder now saves/restores its prompt draft locally and offers a Cancel build button during generation. Cancellation is rethrown through the repository instead of being converted to a normal error. This source behavior is compiled, but cancel-on-device remains untested.
- Focused tests passed: Builder policy 8/8 and draft preference persistence 1/1; 9 total, 0 failures/errors/skips. `:app:assembleDebug` passed in 7m59s. `git diff --check` passed.
- Candidate APK: `com.aura.ai.debug`, label `Aura AI`, v1.0.0, 106,107,198 bytes, SHA-256 `CB5FE03902BB499802AEF9A3ED6BD5806C589633081A15E555D633F5DD3C247D`. Signature verification passed; signer matches original Aura. Not installed: latest approval was for the different `3FB0…F7B952` candidate.
- No real-device draft/cancel test, Builder generation, preview/export, or voice test was run on this APK. Do not overwrite the existing Builder prompt or submit the long Talk Producer request.
- Current Git: `codex/aura-original`, HEAD `471ef9d`, no remote configured; changes remain uncommitted. Existing unrelated nested worktree change remains untouched.
- Next: obtain approval for exact hash `CB5FE039…FDD3C247D`; back up private app data, update Aura in place without uninstall/data clear, verify draft after relaunch and cancel behavior. Then test a short Builder request only after preserving/clearing prompt with the owner's direction.

## Honor recheck — 2026-11-12

- Read-only ADB sees the Honor connected with original Aura `com.aura.ai.debug` v1.0.0 still installed; last update time `2026-11-12 09:06:13`. No install or app-data access was performed.
- The newly built `CB5FE039…FDD3C247D` candidate remains uninstalled. Existing approval was for the different `3FB0…F7B952` APK, which is no longer available in the workspace. A fresh exact-hash approval is needed before backup/update.

## Web hands-free interruption policy — 2026-11-12

- Fixed a discovered echo-filter regression: a one-word transcript matching a word in Aura's active speech is no longer dropped as echo. Multiword echo protection and stable-partial confirmation remain in place.
- All 42 existing web Node tests passed using `node --test --test-isolation=none`; default worker isolation is unavailable here because child-process spawn returns EPERM. TypeScript `--noEmit` passed.
- Browser microphone interruption was not tested. Android candidate SHA-256 remains `CB5FE039…FDD3C247D`, package/signature verified, not installed. Install still needs approval for this exact hash.

## Web production build — 2026-11-12

- `pnpm build` failed: Turbopack was denied access while scanning a root temporary directory (`tmp7sn2c9j5`) through the local env settings route. That directory was left untouched.
- Alternate `next build --webpack` failed with `spawn EPERM`, even with the repository's inline-worker flag. TypeScript `--noEmit` passed separately; all 42 existing Node tests pass with test isolation disabled.
- The Windows/web production build is therefore not verified. Browser hands-free microphone behavior also still requires a live test.

## Webpack production build and local Ollama route — 2026-11-12

- Production build now passes with Webpack using the configured inline-worker option outside the restricted runner. Separate TypeScript check passes. Default Turbopack still cannot read the restricted temp directory; no ACL or files were changed.
- PC Aura is running at `http://127.0.0.1:3008/`, bound to loopback. Page GET returned HTTP 200. Local model discovery through Aura returned Qwen `1.7b` and `4b-q4_K_M`; a Qwen 1.7B request through Aura's `/api/ollama/chat` returned HTTP 200 and exact text `local route passed`. No cloud inference was used.
- Existing Node policy tests: 42/42 pass with isolation disabled; TypeScript passes. Live browser microphone/interruption remains unverified.
- Android candidate remains uninstalled pending approval for exact SHA `CB5FE039…FDD3C247D`.

## 2026-11-12 saved voice behavior

Android no longer silently replaces a saved native TTS voice when that voice ID is unavailable. The saved choice remains visible; speaking is blocked and Settings reports that no alternate voice will be used. The explicit System default option remains available when deliberately selected. ElevenLabs failures do not switch to Android TTS.

Focused Android tests: 10/10 passed. Debug APK assembled and signature/package verified, SHA-256 `E3BE3BB5D9DA863D60B1014BB7197BC3A558709FA542F859DD1E08B345259122`; package `com.aura.ai.debug`, signing certificate matches the existing Aura debug certificate. This candidate is not installed. The previously approved APK SHA `3FB0AF…F7B952` is absent; current ADB device list is empty. New-hash approval and real-device acceptance are pending. Full test suite was not run.

Full Android JVM regression after the saved-voice repair: **746/746 passed**, 0 failures/errors/skips across 171 suites. The candidate APK remains uninstalled; ADB has no attached Honor, and approval is pending for the exact new candidate hash.

## 2026-11-12 voice interruption follow-up

Aura now has a code path to stop its spoken wake acknowledgement when stable, non-echo user speech is heard, and preserve that prefix for the command recognizer. Full Android JVM regression passed **748/748**, 0 failures/errors/skips (171 suites); `:app:assembleDebug` passed. Latest candidate SHA-256: `541113D8A872ABD1756B06A10FBF55E38E5FD97EEBDB677DB3B50AC6ACCABADD`, package `com.aura.ai.debug`, certificate matches original debug Aura. Not installed; the Honor is not connected. Prior E3BE install-approval request is stale; approval for the latest exact hash and a connected phone are required.

## 2026-11-12 App Builder timeout follow-up

The existing Android Builder request was already allowed 150–180 seconds; OkHttp's streaming read timeout is 10 minutes. It now uses a 4,096-token context budget (instead of shared 8K) for lower local-model memory pressure and logs generation duration/result length without prompt text. Local-only provider selection and 512-token compact output cap are unchanged. Focused Builder tests passed 9/9 and full Android tests passed 748/748; debug APK assembly/signature verification passed. No inference was run. Latest candidate SHA-256 `EB2D03CB760C060F155090B99B0C341DAAF4EA2CE0DDB7C1B342679396FFECAA`, original package `com.aura.ai.debug`, same signing cert. Not installed; Honor is disconnected and exact-hash approval is needed. Device build-timing behavior is not yet verified.

## Saved transcript search and copy — 2026-11-12

The existing persisted chat can now be searched from the chat screen, and the search panel has a `Copy all` action that copies the saved messages in order with speaker labels. Existing individual-message copy remains. The Android Room schema and data were not changed. Focused history-policy tests passed 5/5; full Android JVM suite passed **753/753** (172 suites); `:app:assembleDebug` passed. The rebuilt original Aura candidate is package `com.aura.ai.debug`, label `Aura AI`, version `1.0.0`, SHA-256 `D8814B60E02ACA452D46A906ED8510C2DD4F70B902C5EC638C07ADBAC4D6F651`, signed with the existing debug certificate. It is not installed: ADB has no connected Honor, and the prior approval was for a different hash. Real-device UI and close/reopen persistence remain unverified. Current source branch is `codex/aura-original`, HEAD `471ef9d`, with no remote configured, so no commit was made.

The Windows companion already saves/restores and searches recent chats; it now has a copy-whole-conversation action beside New conversation, in addition to per-message copying. Direct Node tests passed **11/11**, `pnpm.cmd typecheck` passed, and an isolated Next.js 16 Webpack build passed with **20 routes** in `.next-aura-transcript-copy`. No browser clipboard interaction or deployment was performed. The first restricted build attempt hit `spawn EPERM`; the same isolated local build passed on retry. `tsconfig.json` generated build-folder entries were removed after build and typecheck passed again.

## Hands-free saved-memory context — 2026-11-12

Android voice quick replies now include up to four saved memory entries as bounded reference context (180 characters each), matching the typed quick-reply memory behavior while retaining the short 2,048-token voice context. The current user message can override a stale memory; no database changes were made. Focused prompt/orchestrator tests passed 3/3; full Android JVM suite passed **754/754** across 172 suites; debug assembly and APK signature verification passed. Candidate package `com.aura.ai.debug`, label `Aura AI`, version `1.0.0`, SHA-256 `AEA3713D8C81FEECA20CBF36DA7DC9FBFC80549F3E5B5C29B80DE019993C12DB`. It is not installed: ADB has no Honor and this exact hash has no install approval. Live voice/memory behavior remains unverified.

## 2026-11-12 — App Builder timeout cap

Builder no longer overrides the request timeout to 150–180 seconds. It honors the existing user setting from 10 seconds up to 600 seconds, matching the configured Ollama streaming transport ceiling. Focused timeout-policy test passed; full Android suite passed **754/754**; debug APK assembled and v2 signature verified. Candidate SHA-256: `FD5990AE32E8B89DB41283261AD776C9D4F03594AF69E5639997215A059C3FDD` (`com.aura.ai.debug`, Aura AI 1.0.0). Not installed: ADB sees no Honor; prior approval named a different APK hash. Live Builder generation/file/preview remains unverified.
Timeout failures now point users to Settings → Request timeout as well as a smaller first build; the final focused test and full suite passed.

## 2026-11-12 — PC local Ollama smoke checks

Ollama 0.40.16 is running locally. Both Qwen models are installed and model discovery succeeded via `127.0.0.1:11434`; a direct no-proxy check to the configured LAN endpoint `192.168.8.18:11434/api/tags` returned HTTP 200. Direct local app-page generation completed with Qwen 4B in 127s (318 tokens) and Qwen 1.7B in 58.3s (304 tokens); both returned complete HTML and unloaded afterward. These are direct Ollama checks only, not the Android Builder flow. No cloud was used. ADB remains empty; APK `FD5990AE…A059C3FDD` is not installed.

## Verified update — 2026-11-12

- Android App Builder timeout now follows its configured range (10–600 seconds) rather than a hard 150–180 second cap. Android regression: 754/754 passed, APK assembly and signature verification passed. Qwen local smoke checks through Ollama generated complete small HTML pages: Qwen 4B in 127 seconds and Qwen 1.7B in 58.3 seconds. This is direct Ollama evidence only; the Android Builder file/preview/export flow is still untested on the phone.
- PC voice behavior was aligned with the one-selected-voice requirement: missing/unavailable voice IDs are preserved and Aura does not silently switch to another provider/voice. Web checks: 46/46 tests passed, TypeScript check passed, production Webpack build passed, and the rebuilt Settings preview showed an unavailable selected voice without substitution. No microphone/audio test was done.
- New local production preview: http://127.0.0.1:3009/ (running from this checkout). The previously open :3008 preview still shows old voice-settings wording and was not stopped or modified. Preview at :3009 starts with a fresh browser origin; saved chat sync/history across ports is not provided.
- Android candidate: android/app/build/outputs/apk/debug/app-debug.apk, SHA-256 FD5990AE32E8B89DB41283261AD776C9D4F03594AF69E5639997215A059C3FDD, package com.aura.ai.debug, existing debug signer. It is not installed. ADB sees no Honor; previous approval was for a different hash. Back up and get approval for this exact artifact before installing.
- Git remains branch codex/aura-original, HEAD 471ef9d, no remote configured; no commit/push. Pre-existing dirty source remains intact.

- GitHub coordination handover updated on integration/aura-voice-consolidation in documentation-only commit c8ff06f3e02e421c49301b723d97699056cf3de1. No code was pushed from the local no-remote checkout; main unchanged.

## Install identity blocker — 2026-11-12

The available debug APK is not the original Aura package: the debug build adds the .debug application ID suffix, producing com.aura.ai.debug, with a debug signer different from the historical original signer recorded by the GitHub handover. Do not install it; that would add another app. The current file is not update-compatible with com.aura.ai. Build and verify the original com.aura.ai package with a signing certificate matching the phone's installed app before asking to install. Honor is disconnected, so actual installed signer/data backup cannot yet be checked.

- GitHub handover correction published in documentation-only commit 666e11ba042ac550b81c66caee1673b72945ced2. The debug APK has a separate .debug package identity; no installation is authorized or appropriate for the original Aura app.

## Release signing blocker — 2026-11-12

The correct release package ID is com.aura.ai, but no release signing credentials are available in this session (all CM_KEY_* variables are unset and the configured local debug keystore path is absent). The existing com.aura.ai release artifact is unsigned and was preserved. The .debug APK is a separate package. No installable update-compatible artifact can be produced until the original signing workflow is restored; do not install either current artifact.

- GitHub handover records missing original release signing credentials in documentation-only commit d743b5bb419e3d94b6c6883058503f405aa13432. No release artifact was overwritten and no APK was installed.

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

## Latest verified update — local Builder timeout — 2026-11-12

- Android local text inference now allows up to 180 seconds before cloud fallback, constrained by the configured request timeout. This addresses measured local Qwen cold-generation samples of about 58 seconds (1.7B) and 127 seconds (4B) for a tiny page. Hands-free voice timeouts were not changed.
- Verification: focused router tests 9/9; Builder provider policy 8/8; full Android unit suite 755/755 with no failures/errors/skips; `git diff --check` passed.
- No APK build/install or Builder UI generation was performed. ADB has no connected Honor. The exact approved APK hash is absent; the available debug artifact is a different package (`com.aura.ai.debug`).
- Source remains uncommitted on `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941`, with no remote. Production and GitHub code branches are unchanged.

## Latest verified update — dedicated Builder timeout — 2026-11-12

- Root cause refinement: local App Builder intentionally disables cloud fallback, so the router's fallback cap did not apply; it used the general 120-second timeout, shorter than the earlier measured ~127-second Qwen 4B cold generation.
- Added an independent persisted Builder timeout (default 180 seconds, adjustable 30–600 seconds in the Builder). Existing general chat timeout remains untouched; local Builder still will not spend paid cloud credits unless the user explicitly changes provider selection.
- Focused Builder/settings tests passed; full Android JVM suite passed 755/755 (0 failures/errors/skips). `git diff --check` passed.
- No APK was built/installed and no live Builder UI or Honor acceptance was run. Honor is absent from ADB; the exact approved APK SHA is unavailable.
- Source remains uncommitted on `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941`, with no remote. GitHub handover-only commit `b9f332094d504e35c37cf622bf033a44ff2e2549`; no code pushed or merged.

## Timeout guidance follow-up — 2026-11-12

App Builder timeout messages now point to the Builder's own time-limit control. Focused Builder policy tests and the full 755-test Android unit suite passed. GitHub handover-only commit `625f3ca0c73a23390a51c723caa9a35e30be672e`; source remains local and uncommitted. No APK or phone test.

## Approved APK install status — 2026-11-12

Install is pending: the exact owner-approved APK SHA `3FB0AF7496A94E53218BB3BBE7C7AE83056256579D47093445D3D38576F7B952` was not found among the checked local artifacts, and `adb devices -l` returned no Honor. No backup/install/device test occurred; no alternate APK was used. Reconnect the phone and restore the exact file, then verify hash/package/signer and backup before installing in place.

## Voice transcript correction policy — 2026-11-12

Android interim transcript selection now follows the latest nonblank recognition hypothesis, allowing a later shorter correction to replace stale longer words. Focused merger tests passed 19/19; full app JVM tests passed 755/755 across 172 suites, no failures/errors/skips; `git diff --check` passed. This is policy-level verification only. No APK or Honor test was run; ADB has no device. Local branch `codex/aura-original` remains at `471ef9d4c34bc62758908b9efe1f5dff2af54941`, without a remote. Physical ASR and end-to-end voice remain pending.

## PC conversation history verification — 2026-11-12

The Windows companion already saves bounded conversations to browser-local storage, restores the active chat, supports sidebar search/reopen and message/conversation copy. The history is per-browser and does not sync to Android. Android keeps a Room-backed flat transcript with in-screen search/copy controls; distinct mobile chat sessions were not verified. Web checks passed: Node suite 13/13; `pnpm.cmd typecheck` passed; ports 3008 and 3009 returned HTTP 200. Browser interaction and actual voice tests were not run; Chrome was minimized on another page and left untouched. No code change or APK/device change in this verification pass. See AI_HANDOVER.md for pending physical-phone acceptance and exact install blocker.

## Speech-recognition language setting — 2026-11-12

Android Settings now offers persisted speech input language choices (System, English (South Africa), English (UK), English (US), Austrian German), defaulting to English (South Africa). `SpeechToText` uses this setting for recognition and for the existing offline-English availability check. TTS voice configuration is unchanged. Focused tests passed 13/13; full Android JVM suite passed 760/760, no failures/errors/skips, 173 suites; diff check passed. No APK was assembled and no device test was possible: approved SHA `3FB0AF7496A94E53218BB3BBE7C7AE83056256579D47093445D3D38576F7B952` is not present, and ADB lists no device. Therefore locale compatibility, transcript quality and preference persistence on Android remain unverified. See AI_HANDOVER.md for changed files, Git state and next steps.

## Speech preference persistence regression — 2026-11-12

Added a DataStore recreation test for the selected recognition language. Focused persistence test passed 1/1; full Android JVM suite passed 761/761 across 174 suites, with no failures/errors/skips; diff check passed. Phone/UI acceptance is still blocked by missing approved APK and no ADB device. Actual locale support and ASR quality remain unverified.

## Approved build artifact search — 2026-11-12

Searched build outputs and Downloads for the approved APK hash; no match was found. A recursive Desktop scan was stopped due to the size of the project tree. No ADB device is present. Gradle config distinguishes release package com.aura.ai from debug com.aura.ai.debug; release signing depends on configured Codemagic keystore variables. The installed phone package/signature are not currently verifiable.

## Memory safety/retrieval coverage — 2026-11-12

Verified existing memory boundaries: PC memory is per-browser, limited to 80 records/400 characters, explicit or recognizable preference/project facts, and credential-filtered. Android already has Room memory consumed by AgentPrompts. Added policy tests to app/simple-arithmetic.test.mjs: suite now passes 16/16; TypeScript typecheck passes. No storage/schema changes. Cross-device sync and actual UI recall remain unverified and are not implemented. Exact APK missing and ADB has no device.

## PC speech-language setting — 2026-11-12

The PC web app now exposes a persistent speech-recognition language setting (default English (South Africa)), independent of TTS voice. Browser recognition and offline-pack checks use the selected locale; browser rejection falls back to English (US) with explanatory UI. Node suite: 18/18 passed; TypeScript typecheck passed; Webpack production build passed with 20 routes; temporary preview smoke confirmed setting persistence after reload. No mic permission, speech capture, or offline pack download was tested. Honor remains disconnected and the approved APK is unavailable, so Android/device voice acceptance remains pending. Details in `AI_HANDOVER.md`.

## Local Ollama connectivity — 2026-11-12

PC verification: Ollama 0.40.16 has `qwen3:1.7b` and `qwen3:4b-q4_K_M`. Loopback `/api/tags` and Aura's PC `/api/ollama/chat` route work; a short local Qwen response completed in 6.2 seconds with HTTP 200 and no cloud use. The saved LAN address `192.168.8.18:11434` refuses connections, so phone reachability is not established. The exact approved APK is absent and ADB lists no phone. Android regression run was blocked before tests by access denied to the shared Gradle wrapper lock file; no suite pass is claimed for this turn. See `AI_HANDOVER.md`.

## 2026-11-12 — PC speech preview and APK install status

A temporary, non-persisted “Heard” preview now exposes repeated wake-word hypotheses in standby and command hypotheses after wake. It hides ordinary standby speech, prefers deterministic arithmetic among command alternatives, and expires after about 1.8 seconds. Node policy tests passed 20/20, TypeScript typecheck passed, and `git diff --check` passed with line-ending notices. No browser microphone/UI acceptance was performed.

The separately approved draft-save APK (SHA-256 `3FB0AF7496A94E53218BB3BBE7C7AE83056256579D47093445D3D38576F7B952`) was not present among workspace APKs, and ADB reported no attached device. No backup/install occurred and no substitute was used. Git: `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no remote; no commit/push. Restore that exact artifact and reconnect the Honor before installation/testing.

## 2026-11-12 — App Builder default timeout

The default App Builder timeout is now 600 seconds (10 minutes) for configurations without a saved user choice; explicit saved values are preserved. Local Ollama builds continue to disable hosted fallback. Focused Android test passed 8/8; Kotlin app/test compilation completed; Gradle reported success in 10m45s using project-local Gradle cache and in-process Kotlin compilation. Existing compiler deprecation warnings and denied write to global Android analytics did not fail the test. `git diff --check` passed with line-ending notices. No model generation or APK/device test was performed, so real build completion is still unverified. Exact approved APK is unavailable and ADB has no Honor.

## 2026-11-12 — Local Builder generation and truncation repair

A direct, bounded local request to Ollama reproduced the Builder's output-cutoff cause: `qwen3:1.7b` returned 1,605 characters after 128 seconds and hit the old 512-token cap before closing the HTML. App Builder's local output budget is now 1,024 tokens; a repeat returned 2,938 characters and complete HTML in 177 seconds. The default build timeout is 600 seconds only when no explicit timeout was saved. Focused Android Builder test passed 8/8 with app and test compilation. This proves local model output can complete under the new budget, but it does not verify the Android Builder's file-save or preview flow. Honor is disconnected, and the exact approved APK is unavailable.

## 2026-11-12 — PC preview availability

Started the existing Next app at `http://127.0.0.1:3008`, restricted to loopback. HTTP root returned 200 (30,456 bytes). Browser automation timed out, so this confirms server availability only; no screen, microphone, hands-free, transcript, or Builder interaction was tested. The dev server remains active locally. Android App Builder policy 8/8 and direct local Qwen generation (complete HTML in 177s at 1,024-token cap) are separately verified, but Android file persistence/preview and Honor tests remain pending. Approved APK SHA is unavailable and ADB has no phone.

## 2026-11-12 — Approved draft-save APK install attempt

The Honor reconnected and read-only ADB inspection confirmed `com.aura.ai.debug` v1.0.0 is installed. The owner-approved APK SHA `3FB0AF7496A94E53218BB3BBE7C7AE83056256579D47093445D3D38576F7B952` was not found. Current debug APK SHA is `FD5990AE32E8B89DB41283261AD776C9D4F03594AF69E5639997215A059C3FDD`, so it was not substituted. No backup/install/data changes or draft persistence test occurred. Restore the exact artifact or approve a newly verified hash before proceeding.

## 2026-11-12 — PC split-result wake command fix

Fixed a web hands-free edge case: after a recognized wake phrase was finalized separately, the next ordinary speech result was dropped in standby. Pending wake now accepts that next command and shows its short preview, while keeping the existing 4-second join window. Regression suite passed **22/22**; `pnpm.cmd typecheck` passed; local 3008 preview had no console errors. No microphone permission or speech capture was used, so real wake/recognition remains pending. Honor is connected, but the exact previously approved APK is absent and no install/data change occurred. Branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no remote/no commit.

## 2026-11-12 — Honor-to-PC Ollama reachability

PC Wi-Fi `192.168.8.18` and Honor Wi-Fi `192.168.8.6` are on the same `/24`. Ollama 0.40.16 listens on all interfaces; PC direct no-proxy `/api/tags` and Honor HTTP GET both returned 200 and listed `qwen3:1.7b` and `qwen3:4b-q4_K_M`. Aura's saved debug-app settings already contain base URL `http://192.168.8.18:11434` and model `qwen3:4b-q4_K_M`. A short Qwen 3 4B generation over the PC LAN endpoint returned `connected.` (HTTP 200, 23.21s); model unloaded afterward. The earlier Windows request failed because it used a bad local proxy, not because the Ollama LAN API was down. Actual Aura UI chat remains unverified because the phone is locked; no settings, permissions, firewall, or APK changed. Exact approved APK remains unavailable.

## 2026-11-12 — Android Ollama client source audit

Android's current Ollama client uses the saved physical-PC URL directly for `/api/version`, `/api/tags`, and `/api/chat`; local HTTP is permitted. The Honor received HTTP 200 for both version (0.40.16) and model tags at PC `192.168.8.18:11434`; Aura's stored model is installed on that server. No endpoint mismatch was found. The phone remains locked (`mDreamingLockscreen=true`), so in-app chat and microphone behavior are still unverified. No source, app data, settings, permissions, firewall, or APK changed; no Gradle suite ran.

## 2026-11-12 — PC conversation history smoke check

In the isolated 3008 preview, reopening the saved “what is 5 plus 5?” conversation displayed its transcript. Search matched `five plus five`; a no-match query produced an empty result state; clearing it restored the saved entry. The transcript currently shows two identical arithmetic exchanges; preserved because these could be two real turns. Copy controls are visible but were not clicked to protect the user's clipboard. No microphone, AI, or speech operation occurred. No code changed. Android in-app Ollama remains unverified until Honor is unlocked; exact approved APK remains unavailable.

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

## 2026-11-12 follow-up

- Original Aura (`com.aura.ai.debug`, v1.0.0) is open on the unlocked Honor; screen confirms hands-free is on and quietly ready. Existing saved 402 content and visible `Hellol` draft were preserved; no new app message was submitted.
- PC Ollama 0.40.16 lists both installed Qwen models. `/api/tags` returned HTTP 200 on loopback and PC LAN; a direct local Qwen 4B arithmetic request returned `10`. This does not yet verify the Android app’s fresh request.
- GitHub integration branch is at `625f3ca0c73a23390a51c723caa9a35e30be672e`; its latest Actions build failed and no artifact/release is available. Exact failure logs could not be retrieved (404).
- Current checkout is still `codex/aura-original` with uncommitted user work and no remote. No source/data/settings/install changes were made. Latest full Android unit suite remains 761/761 passing from the preceding run; no suite was rerun this follow-up.
- Pending: owner’s live in-app voice/chat test; safe installation still requires the exact previously approved APK or approval for the currently built hash.

## Phone lock-state follow-up — 2026-11-12

- ADB remains connected, but the Honor is at its lock screen. Android shows Aura’s “Resume hands-free listening” notification. No fresh in-app voice request/result was captured; previous 402 content and the visible draft remain unchanged.
- GitHub handover update timed out; a read-back confirms no remote commit and no branch movement. Current remote integration branch is still `625f3ca0c73a23390a51c723caa9a35e30be672e`.
- Local handover contains this update. No code/data/settings/permission/APK changes; no new tests run.
- Next action: unlock/open original Aura and complete the pending spoken test.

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

- Android change: wake acknowledgement timeouts now depend on the selected engine (native 3s, network voice 5s), without changing the selected voice. Failed acknowledgement playback produces visible error state and notification text; it is no longer silently logged as completed.
- Focused Android test task reached :app:compileDebugKotlin but stayed active without test results for about 30 minutes; it was interrupted. No assertion ran. Treat as not verified, not passed. Default Gradle home had a lock-access denial; repo-local Gradle cache got further. Existing PC checks and previous 761-test Android suite predate this change.
- git diff --check: exit 0, with LF/CRLF warnings. No APK built or installed for this change.
- Honor is visible to ADB, but Aura foreground and a fresh spoken/in-app response are not confirmed. No user data/settings changed. The previously approved exact APK hash is unavailable; no alternate APK was installed.
- Files changed this task: Speaker.kt, WakeWordService.kt, new WakeAcknowledgementPolicy.kt, new WakeAcknowledgementPolicyTest.kt, and the four handover/status/test/next-step docs.
- Git remains codex/aura-original at 471ef9d4c34bc62758908b9efe1f5dff2af54941, with no remote and no commit.
- Next: repeat focused Gradle test when compilation completes within reasonable PC load; verify on original Aura with owner-supplied test utterance; then build, verify hash/signature/package, and ask approval for that exact APK before installation.
## Isolated policy check and Honor recheck — 2026-11-13

- Standalone Kotlin compilation/execution of WakeAcknowledgementPolicy passed 5/5 assertions using Kotlin 2.2.10. This does not verify Android service wiring or device audio.
- Focused Android Gradle test remains incomplete: app compile did not finish before interruption; no JUnit tests or APK produced.
- Honor wireless ADB is connected; the original Aura package/activity resolves. The latest top-resumed activity is Chrome, not Aura. No new phone speech test was captured, and no user data, settings, or installation changed.
- The exact approved APK 3FB0AF…F7B952 remains unavailable; no substitute installed. git diff --check passed, with line-ending warnings.
- Git remains codex/aura-original / 471ef9d4c34bc62758908b9efe1f5dff2af54941, no remote and no commit.
- Next: owner opens original Aura and gives the live phrase result; complete Android compile/test under reasonable PC load; only then build and request approval for its exact APK hash.
## GitHub handover publication — 2026-11-13

- Verified documentation-only update of AURA_INTEGRATION_HANDOVER.md on integration/aura-voice-consolidation. Commit: 823bdf89423281bf508186576cd37a10fd2f4832; blob 645f255fb6a4d7520d8c9014d655b3140eef8c2a; read-back confirms the appended entry.
- No source code was pushed, no APK installed, and main was not changed. The local codex/aura-original checkout still has no remote.
## Honor foreground update — 2026-11-13

- Latest ADB top-resumed activity confirms original Aura: com.aura.ai.debug/com.aura.ai.MainActivity. This supersedes the prior Chrome-foreground sample.
- Waiting for an owner-run voice phrase and exact transcript/spoken result; no device conversation outcome is verified.
- No app data/settings or APK changed.
## Honor recognition fix and APK candidate — 2026-11-13

- Device trace for the owner-reported “first word, then usage error”: Android Speech Services requested en-US and logged language-pack error 13; WakeWordService reported 4–5 alternatives but no wake phrase match. No AI provider request/402/429 was found for that attempt. System locale is en-ZA; stored Aura recognition language was not modified.
- Code now prioritizes the regular Android system recognizer when available, keeps on-device recognition as fallback, preserves bundled Vosk fallback, sets EXTRA_PREFER_OFFLINE=false, and logs backend/language, error code, alternatives and word count without logging transcript text.
- Focused backend routing test passed; full :app:testDebugUnitTest passed **766/766** (0 failures/errors/skips, 175 report files). Debug APK assembly succeeded.
- APK candidate SHA-256 0AB97E6B77FA4E01DC3E529C65731885AFE88EC347220CD69BF1E6C708EDFA99; package com.aura.ai.debug v1.0.0/code 1. Signature verified; signer matches the installed Aura package. This new exact hash is not yet approved for installation. No backup/install occurred.
- Honor currently has Lovable foreground, so the new recognizer path has not been device-tested. Voice fix remains unverified.
- Local branch codex/aura-original / 471ef9d4c34bc62758908b9efe1f5dff2af54941, no configured remote, no local commit. Main unchanged.
- Next: obtain approval for this exact APK hash, back up app data, install in place, then test wake phrase, transcript, spoken answer and fallback.
## GitHub handover publication — 2026-11-13

- Published the Honor speech-recognition diagnosis, routing change, test results and APK install gate to AURA_INTEGRATION_HANDOVER.md on integration/aura-voice-consolidation. Documentation-only GitHub commit 79929439f0f8887a2eb0939d3e063273ed05ea3a; content blob 1d1178c52b78b5d753d4a81e3f29c74fe82b4a8b. Read-back verified the new entry and blob.
- No Android source or APK was pushed to that branch; production main is unchanged. Local checkout remains codex/aura-original at 471ef9d4c34bc62758908b9efe1f5dff2af54941 with no configured remote and no source commit.

## Honor update and voice-routing repair candidate — 2026-11-13

- Installed the owner-approved `0AB97E6B…EDFA99` build in place after checking package/signer compatibility and verifying a private-data archive. No uninstall/data clear. The original Aura identity and stored data remain intact; installed APK exactly matched the approved hash.
- Data backup: `aura-ai-integration/device-backups/com.aura.ai.debug-pre-0AB97E6B-20261113-021242.tar`, 14,193,152 bytes, SHA-256 `A36001F4DC1AA27A14B3F80C6D9143E83DDC9A0FE55BC01C6075752E10593B4F`. It contains the DB/WAL/SHM, settings, secure preferences and three existing Builder outputs.
- Live diagnostics show saved provider `OLLAMA`, model `qwen3:4b-q4_K_M`, base URL `http://192.168.8.18:11434`; local endpoint and model discovery work. Direct local Qwen 4B answered the test sentinel in 128.71s. Aura's screen showed HTTP 402 because automatic fallback is enabled and local voice attempts were capped at 30s. Android speech recognition separately returned error 13 for `en-ZA`.
- Code now falls back to bundled English Vosk immediately on platform language-pack failure and allows 180s for the measured cold local Qwen 4B voice route. Added a local-only route regression test.
- Full automated checks: 767 Android unit tests passed (0 failures/errors/skips); `assembleDebug` succeeded; `git diff --check` passed. Gradle used the local project cache after the default cache returned Access Denied; Kotlin daemon temp files were denied and fallback compilation completed.
- New APK candidate SHA-256 `41E164EF25434FB200E2547E7CB857002880DE715709BCCA9C1F5DE218CF13D9`, package `com.aura.ai.debug` v1.0.0/code 1, signer matches installed Aura. Not installed; requires fresh exact-hash approval and fresh backup.
- Real-device speech after the fix is not yet verified. The installed 0AB build still displays an old 402 error; user was asked for a live phrase result. Pending: approval/install new hash, fresh exact transcript/spoken answer/local-route timing, then multi-turn/interrupt tests.
- Local branch `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no remote, no source commit. Main unchanged.
- GitHub handover updated/read back on `integration/aura-voice-consolidation`: documentation-only commit `989a1e0df565d1fc4261b303cf2759e68a0cf896`, blob `f7b1afea38abe0e5307e8684436d4f8f917d8307`; no app source pushed.

## Current voice verification state — 2026-11-13

- Latest read-only device check: Honor connected; ChatGPT foreground. No fresh Aura speech/provider logs or owner-reported result are available, so speech understanding remains unverified.
- Installed Aura remains the previously approved `0AB97E6B…EDFA99` build. Candidate `41E164EF25434FB200E2547E7CB857002880DE715709BCCA9C1F5DE218CF13D9` hash rechecked; it is not installed.
- No code, app data, configuration, or permissions changed. No tests ran during this check. Most recent candidate verification remains 767 Android unit tests passed and successful debug assembly; details are in AI_HANDOVER.md.

## PC web check — 2026-11-13

- Existing preview returns HTTP 200 (30,456 bytes); UI microphone/voice behavior not verified.
- `pnpm.cmd typecheck` passed; targeted browser voice/transcript regression suite passed 22/22; `git diff --check` passed with existing line-ending warnings.
- Computer Use declined UI inspection because it could not verify the browser URL. No UI input was sent. Phone candidate remains uninstalled; voice comprehension on device remains unverified.

## Approved 41E device update — 2026-11-13

- Exact approved APK `41E164EF25434FB200E2547E7CB857002880DE715709BCCA9C1F5DE218CF13D9` installed with `adb install -r` after signer/package verification and a fresh full private-data archive. No uninstall or clear-data.
- Archive SHA-256 `45a22c49780a708d0ecf1ac7f9a2f1870c42dfe1ad1031f4f5ef7f886fba4b96`, 127 entries, 14,193,152 bytes; includes DB/WAL/SHM, settings, secure preferences, and three Builder outputs. Pulled installed APK hash exactly matches approved candidate. Package/version unchanged; first-install time preserved.
- Original Aura is open; listener resumed and screenshot shows “Ready quietly”. Speech answer is not yet tested. Existing 402 message remains in chat but no new prompt was sent after install.
- A live diagnostic log monitor is running pending the owner's utterance. Automated verification remains 767 Android tests plus successful assembly from this build; no test rerun during installation.
- Follow-up confirms original Aura is back in the foreground and says “Ready quietly”; no fresh command-recognition event or spoken answer has been recorded.
- When ChatGPT was foreground, Vosk finalized three audio segments but each reported `wakePhraseDetected=false`; this is not a valid Aura-directed phrase test. Original Aura was subsequently brought back to foreground and remains ready.
- Latest recheck shows ChatGPT foreground again and Aura's WakeWordService still registered, with no new recognition or mic-silencing event in the recent log sample. No fresh voice result is verified.

## 2026-11-13 — failed-wake transcript diagnostic

- Added a five-second, in-memory “Heard:” preview for final wake-session no-match results, gated to Aura being foreground. Preview is limited to 160 characters; no ambient audio/transcript is saved or logged.
- Focused unit suite passed 3/3; debug APK assembly passed. Candidate SHA-256 `5E7332DBFD0348083634F1B25598AE0CF16D7F19BABD42821A24391BF40A5A5C`, package `com.aura.ai.debug`, signer matches existing Aura. Not installed; approval required for this new exact hash.
- Honor is connected, but Camera is foreground. Voice recognition and spoken response remain unverified on the installed build; no new test utterance was captured.
- Local branch remains `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941`, without a remote. Source edits remain local. The evidence-only GitHub handover was synchronized and read back on `integration/aura-voice-consolidation` in commit `0d508b9c807d90020af3c0212d9546a4c649dccf`; no source was pushed.
- Follow-up wake/transcript regression tests passed 25/25 (19 merger, 3 detector, 3 preview-policy); this does not verify microphone recognition on hardware. Latest Honor foreground is Camera and no valid phrase result was captured.
- Follow-up results were published/read back to the integration-branch handover in docs-only commit `1e479d484a164c1e7b9d4ca4d1dce27d43d826e2`; source remains local.
- Full current Android regression passed 770/770 tests across 176 suites, 0 failures/errors/skips. This is automated JVM coverage only; Honor microphone, voice output and interruption remain unverified.
- Full-suite evidence was mirrored/read back on the GitHub integration branch in docs-only commit `e0594f6ce9558d34fe6bbc85e5adb98b5e88b2bb`; no application source was pushed.

## 2026-11-13 — incomplete ASR fragment guard

- Android code now rejects arbitrary or incomplete one-word partial transcripts after recognizer failure; explicit short replies and contextual single-word conversation answers remain supported.
- Full JVM suite: 772 passed, 0 failed, 0 errors, 0 skipped. Debug APK assembly passed.
- Candidate APK SHA-256: B2A19831BF3CE16B8AA3F175228A9CA61CE58DD093042B1C5AB43BCDECA80F36; package com.aura.ai.debug; signer matches the installed original Aura certificate.
- Honor is connected, but ChatGPT is foreground. Candidate not installed; no real-device speech result for this fix. A fresh exact-hash approval and verified data backup are required before install.
- Speech understanding and hands-free reliability remain unverified, not complete.

## 2026-11-13 — final and partial ASR completeness check

- The recognition flow now filters incomplete fragments whether Android returns them as partials or as a final result. Active-conversation short replies remain allowed.
- Latest full Android suite: 773 passed, 0 failed/errors/skipped across 176 suites. Debug APK build and signature/package verification passed.
- Current candidate SHA-256: E56181293D683FAC9901E9842D9892A3F9D484415D37AE8AF84303BCAA0BC6E2; com.aura.ai.debug v1.0.0. Not installed.
- Honor connected, ChatGPT foreground. Previously approved 41E build remains installed; no fresh backup/install or post-change voice test. Real-device understanding remains unverified.

## 2026-11-13 — transcript persistence source trace

- Source trace: accepted voice commands are inserted as user rows in the existing Room message store; ChatViewModel reloads those rows into chat; ChatScreen has saved-history search and a copy-transcript action.
- No schema, saved data, or app settings were changed. Runtime behavior on Honor remains unverified until the updated candidate is approved, installed, and exercised.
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

## Honor install check — 2026-11-13

- The exact user-approved `41E164EF…` Aura APK was already installed on the Honor. Its package is `com.aura.ai.debug`, version `1.0.0`, signer matches the debug certificate recorded in `AI_HANDOVER.md`; an in-place `adb install -r` succeeded after a verified 14,197,248-byte app-data tar backup. No data clear or uninstall occurred.
- Package first-install time and the `databases`, `files`, and `shared_prefs` directories remained present. Aura started and no recent fatal-exception log entry was found. Live voice acceptance remains pending.
- The APK currently in the build output has a different SHA (`E5618129…`) and was not installed. The local checkout has pre-existing changes; no source code or tests changed for this install task.
- GitHub handover on `integration/aura-voice-consolidation` was updated and read-back verified in docs-only commit `52541773a9587dde9403617546872398bf42519f` (blob `1c2757fd35b21ffd9695a484ea147a6e27e4704b`). No production `main` update.

## Automatic provider routing implementation — 2026-11-13

- Added Automatic (online-first) routing to existing Aura settings and provider orchestration. Cloud model/key routes are tried before local Ollama; local-only remains selectable and App Builder suppresses hosted fallback in explicit local mode. Existing explicit saved provider preferences are not migrated.
- Automated verification: focused 41/41; full Android unit suite 781/781 across 176 suites; debug APK assembly and signer verification passed; `git diff --check` passed with existing line-ending warnings.
- New APK EFE7540F748F04AFEC5577D2F9AAFD83DB5850A22B1482177E15488871A6130F has not been installed because the earlier approval was for the different 41E hash. Honor remains on 41E. No live provider network or new voice acceptance test has been performed.
- GitHub handover was updated and read-back verified on the integration branch in docs-only commit `d0fa03630ab80f4e6c75b4bd36ccfc0b28e98985`; `main` is unchanged.

## 2026-11-13 — final automatic online-first APK

- Final Android build passed: 781 unit tests (0 fail/error/skip; 176 suites), debug APK assembly, signature/package checks, and `git diff --check`.
- APK SHA-256: `B7EA9FDE535D5BA9D0FC18342F68D3875940B2D7FDAC64F366952D97A428C385`; package `com.aura.ai.debug`, Aura AI 1.0.0; signer matches installed Aura signing certificate.
- This exact hash is not installed. The Honor retains the previously approved build and its data. Live recognition, speech, local Ollama, and cloud failover are not yet verified on this candidate. Prior speech report indicates unreliable/partial recognition and a usage error.
- Next: get approval for this exact APK hash, back up app data, install in place, then test full-sentence voice, follow-up, barge-in, and real provider routing.

## 2026-11-13 — read-only voice/error diagnostics

- The Honor is ADB-visible. Recent filtered device logs supplied no transcript-finalization or HTTP 402/fallback records, so the reported latest voice result cannot be diagnosed from logs yet.
- Source shows cloud HTTP errors enter the router fallback loop only when Automatic fallback is enabled and a next provider is configured. No focused test targets HTTP 402 specifically.
- No source change, install, or user-data change in this diagnostic pass. Voice understanding and live provider behavior remain unverified; final B7 APK awaits exact-hash approval.

## 2026-11-13 — HTTP 402 fallback regression

- Added a router test for a cloud HTTP 402/usage-credit response; with Automatic fallback and local Qwen configured, the result is the local answer. Focused suite: 14/14 passed; diff check passed.
- This test change does not alter the APK. Honor still has prior approved hash 41E; latest B7 build needs exact-hash approval before install. Live phone behavior remains unverified.

## 2026-11-13 — full test suite after 402 regression

- Full Android unit suite: 782 passed, 0 failures/errors/skips across 176 suites. Diff check passed. APK remains SHA-256 B7EA9FDE535D5BA9D0FC18342F68D3875940B2D7FDAC64F366952D97A428C385 because only test code changed.
- Honor remains on approved 41E; live voice/provider test awaits exact B7 hash approval.

## 2026-11-13 — PC web companion recheck

- Existing preview returned HTTP 200. pnpm.cmd typecheck passed and web voice-policy tests passed 22/22. No web source changed.
- Live browser microphone, TTS, continuous listening, and acoustic interruption remain unverified. Android remains 782/782 JVM tests; latest B7 APK awaits exact-hash approval before install.

## 2026-11-13 — PC production build

- Turbopack failed on access to a locked pre-existing root folder; no folder permission was changed. Next's Webpack production build passed using AURA_NEXT_INLINE_BUILD=1 with authorized child-process access.
- The 3008 preview still returns HTTP 200. No web source changed. Live browser voice remains unverified; Android B7 awaits exact-hash install approval.

## 2026-11-13 — phone-to-PC Ollama connectivity

- Local PC Ollama 0.40.16 has qwen3:1.7b and qwen3:4b-q4_K_M; it is idle. The Honor's read-only HTTP GET to  + 'http://192.168.8.18:11434/api/tags' +  returned both models. Ping did not reply, but HTTP works.
- No model inference was run or loaded. Chat generation, Aura settings, and provider fallback remain unverified. Final B7 APK still requires exact-hash approval before install.

## 2026-11-13 — local Qwen inference from Honor

- A direct phone-to-PC  + 'qwen3:1.7b' +  request returned  + 'AURA_LOCAL_OK' +  in about 11 seconds.  + 'keep_alive:0' +  worked;  + 'ollama ps' +  confirmed no model remained loaded.
- This validates direct API inference only. Aura app routing, speech recognition, spoken reply, and cloud fallback are still unverified. Honor remains on approved 41E; B7 still needs exact-hash approval.

## Voice understanding — latest recheck (2026-11-13)

Speech understanding is not verified. Owner's latest test report: only first word captured, then a usage error. Current ADB check found ChatGPT foreground and no fresh Aura voice/provider logs. Installed package remains original Aura com.aura.ai.debug SHA 41E164…CF13D9; B7 candidate remains uninstalled pending exact-hash approval. No code changed in this check.

## Capture-error transcript visibility — 2026-11-13

The tap-to-speak UI retains and labels the last partial speech hypothesis after a recognizer error, rather than clearing it. This is a diagnostic/UI improvement, not proof of better recognition. Focused ChatViewModel tests passed 24/24; full Android JVM suite passed 783/783 (176 suites); debug APK assembled and signature verified. Fresh APK SHA-256 5A1708E0ADAAA1AB77ABEAA9AD951F6C8803E02570C15290576896101BCB7F04 (full value in AI_HANDOVER.md); not installed because exact-hash approval is pending. No real-device voice verification.

## Approved 5A17 diagnostic build installed — 2026-11-13

Exact approved APK 5A1708E0ADAAA1AB77ABEAA9AD951F6C8803E02570C15290576896101BCB7F04 installed in place on com.aura.ai.debug; pulled installed APK matches. Backup at .gradle-aura-cache/device-backups/com.aura.ai.debug-pre-5A1708-20261113-070621.tar (14,205,440 bytes; SHA-256 761874F1AF3FEC46DAA6C169F07B0F8DA2E67185A663E2CA3731E9DD5338CFFD) validated with 127 entries including database/files/preferences. No uninstall or data clear; first-install time and package/version preserved. No fatal app exception in recent sample. Original Aura activity foreground, but hands-free requires manual resume after install. Voice test not yet performed; automated tests 783/783 do not establish live voice acceptance.

## First post-5A17 hands-free log observation — 2026-11-13

Two Aura voice requests completed after resume; filtered logs show spoken TTS completion and no request failure. First capture was only 6 characters and speechEnded=false; answer token latency 51.6s, turn 57.3s. Second capture was 28 characters; answer token latency 21.6s, turn 26.6s. This shows request/response/TTS execution only; transcript semantics and answer correctness await owner confirmation. Latency is still poor and the first capture is suspicious. No permissions or data changed.

## Latest voice diagnostic — 2026-11-13

The Honor test failed: the owner reports the transcript or answer was wrong. Saved exchange inspection found garbled ASR fragments rather than the requested arithmetic question. A regression guard now keeps apostrophe contractions together and rejects the incomplete one-word contraction fragment that previously could reach the model. Focused transcript-merger suite passed 23/23. Full Android suite passed 784/784 across 176 suites; debug APK assembled and signature verified.

New candidate: `com.aura.ai.debug`, Aura AI v1.0.0, SHA-256 `1324E4BBE21FEC7CFE8AE21F41700DA9F8C0AAFED12EB9B7B21BFA42CDCDE5F6`, signer unchanged. Not installed; exact-hash approval is required. The Honor is still on previously approved 5A17; data remains intact. Local source branch is `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941`, with no configured remote and pre-existing edits; no source commit/push. Recognition accuracy and 27–57 second turn latency remain unresolved; do not report voice as fixed.

## Approved 1324 APK installation — 2026-11-13

The owner approved and the exact `com.aura.ai.debug` v1.0.0 APK (`1324E4BBE21FEC7CFE8AE21F41700DA9F8C0AAFED12EB9B7B21BFA42CDCDE5F6`) was installed in place on the connected Honor. The existing signer matched; pulled installed APK hash matches the approved file. Package, version, first-install timestamp, and data directories were preserved. No uninstall or data clear.

Fresh private-data archive is `.gradle-aura-cache/device-backups/com.aura.ai.debug-pre-1324-20261113-072851/private-data.tar`, 14,205,440 bytes, SHA-256 `44EE51B1DF093779D7C2F6D0D98FD1F6354B44A9CC74550EB4B8D428A83DCAD4`; 127 entries, archive validated. Aura is open. Real-device transcript/answer test is pending, so this build is not yet accepted for voice correctness. See AI_HANDOVER.md for the exact pre/post package metadata.

## Latest Honor result — speech accuracy still failing

The installed approved 1324 Aura build misrecognized the five-plus-five speech prompt as unrelated profanity and spoke a refusal; the owner interrupted it. Saved messages corroborate a garbled transcript. The response was still speaking at about 33.7 seconds. This is a real-device failure. The 1324 contraction-fragment guard did not solve this longer ASR error.

A new Android recognizer-bias policy for wake/math/number/common command phrases was added, but test verification did not complete. The first focused Gradle run began at 07:37 and was cancelled around 08:04 after a prolonged no-output wait at KSP/compile; the second began at 08:04 and was cancelled shortly after, also silent at KSP. `gradlew --status` afterward showed no daemons running. No new test result or APK is claimed. The 1324 build remains installed, with its validated pre-install backup preserved. See AI_HANDOVER.md.

## Speech-hint build status — 2026-11-13

Added a phrase-bias policy and focused unit test to address the failed 1324 recognition test. Two focused Gradle attempts stalled silently at KSP/compile for about 10 minutes each while the PC became very slow; both were cancelled. Bias policy tests and a fresh APK are unverified/not produced. The Honor still runs approved build 1324, whose transcript/response test failed. Next: inspect KSP/Gradle load/logs when Android Studio is idle; retry once, then full tests and APK only after focused pass. No new install or data change.

### Latest owner retest — 2026-11-13

- The Honor retest still failed: Aura transcribed the math prompt as an unrelated profanity-like phrase and refused it. The assistant did not provide the expected arithmetic answer. The refusal reflects the misheard transcript, not the owner's intent.
- Phone was Android 15 and reports Google's `AiAiSpeechRecognitionService`. Provider identified; exact route for that turn remains unverified.
- The speech-bias source change has no passing test/build yet. One focused build failed because Kotlin daemon temp files under the protected Windows profile were denied; a misquoted in-process retry failed at Gradle argument parsing; a correctly quoted retry reached `:app:kspDebugKotlin` but stalled and was cancelled. No new APK was produced.
- Still installed: approved `com.aura.ai.debug` build 1324, SHA-256 `1324E4BBE21FEC7CFE8AE21F41700DA9F8C0AAFED12EB9B7B21BFA42CDCDE5F6`. The pre-install private-data backup remains preserved. No app data was cleared and no APK was installed during this follow-up.
- Local branch is `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`; no Git remote is configured. Multiple pre-existing local edits remain; no commit/push was made.

### Current build and wake-log evidence — 2026-11-13

- A project-local Kotlin daemon path avoided the Windows-profile write denial. The focused test configured the Android project and reached `:app:kspDebugKotlin`, then showed no task progress for several minutes while the Java processes were responsive but nearly idle. I stopped that run; the test remains unverified and no APK was produced.
- Honor logcat showed multiple wake-listener final results with `wakePhraseDetected=false` between 09:12 and 09:20. These results are not reliably attributable to the owner's exact speech test. Current installed app remains 1324; no install or data modification occurred.
- Next blocker is diagnosing the KSP task/worker stall, then completing focused and full tests before producing an install candidate.

### Latest status — 2026-11-13

- Owner's latest original Aura device result remains **failed**: the math prompt was misrecognized as profanity-like speech and received an inappropriate-content refusal. Treat this as speech-recognition error, not user intent.
- Automated checks passed: 31 focused tests across speech bias, transcript merge, wake detector, and arithmetic routing; full Android unit suite: **786 passed, 0 failed/errors/skipped**. The Gradle test invocation excluded `:app:kspDebugKotlin` and used existing generated KSP outputs; it is not a fresh KSP verification.
- Fresh `:app:assembleDebug` passed KSP but stalled at `:app:compileDebugKotlin`; process remained responsive but nearly idle, and the run was stopped. There is **no fresh APK**. Existing APK output timestamp is 07:23 and is stale relative to current source.
- Installed phone app remains approved build 1324, SHA-256 `1324E4BBE21FEC7CFE8AE21F41700DA9F8C0AAFED12EB9B7B21BFA42CDCDE5F6`; no app update or data changes were made. Existing validated backup remains available.
- Branch/HEAD remain `codex/aura-original` / `471ef9d4c34bc62758908b9efe1f5dff2af54941`; no remote; no commit/push.
- Remaining blocker: diagnose the near-idle Kotlin compile after KSP, produce and verify a new APK, obtain approval for that exact APK, then repeat real-device voice testing. The speech-bias change has not yet been tested on-device.

### Fresh APK candidate — 2026-11-13

- Kotlin compile succeeded after a 1h 55m 46s full rebuild (warnings only); thread snapshot showed class-output writes during the slow phase.
- `:app:assembleDebug` succeeded in 3m 6s. Fresh APK: `android/app/build/outputs/apk/debug/app-debug.apk`, SHA-256 `A0B8AC786077B158DFFA10C733F1BBC82EA9BED10056FBE3E5AED3713DA86FAC`, package `com.aura.ai.debug`, version 1.0.0/code 1.
- APK signature verified; signer SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b` matches installed 1324. Candidate is update-compatible.
- Tests: focused 31/31 passed; full unit suite 786/786 passed. No new-candidate phone test. Honor remains on 1324; no install/data change. Fresh current-data backup is required before install, and approval is pending for this exact new hash.
- Branch/HEAD unchanged; no remote, no commit/push. Current device acceptance remains failed due the previous profanity-like misrecognition/refusal.

### Approved A0B8 install — 2026-11-13

- Exact APK approved and installed in place: `com.aura.ai.debug` v1.0.0/code 1, SHA-256 `A0B8AC786077B158DFFA10C733F1BBC82EA9BED10056FBE3E5AED3713DA86FAC`.
- Fresh pre-install private-data backup: `.gradle-aura-cache/device-backups/com.aura.ai.debug-pre-A0B8-20261113-140715/private-data.tar`, 14,209,536 bytes, SHA-256 `726B3AD48B9E3BC60D6758845E69A680EA0D16DA965CE123712CD2A47328CFEF`, 127 validated archive entries. No data deletion/clear/uninstall.
- `adb install -r` succeeded. Pulled installed APK hash matches approved hash; signer matches installed/candidate certificate. Version and first-install timestamp unchanged; last-update `2026-11-13 14:07:50`. `databases`, `files`, `shared_prefs` remain.
- Manifest launcher started; top-resumed activity is original Aura `com.aura.ai.debug/com.aura.ai.MainActivity`.
- Automated tests: focused 31/31 and full unit suite 786/786 passed before installation. Live voice acceptance on this new APK is pending; previous 1324 test was a recognition/refusal failure.
- Branch/HEAD unchanged, no remote, no commit/push.

### Microphone contention — 2026-11-13

- After A0B8 installation, Aura's foreground wake service reported two active recorders and that Android was silencing Aura's microphone capture.
- Audio diagnostics showed `com.openai.chatgpt` active in communication mode with playback active. ChatGPT Voice is the observed competing mic/audio session. The pending spoken test cannot verify Aura while Android silences its capture.
- Owner was asked to end the ChatGPT Voice session and repeat the prompt with Aura open. Conflict-free live result is pending.

## Latest voice repair and candidate — 2026-11-14

- The owner's A0B8 test exposed a real capture bug: Vosk transferred the microphone to Android speech recognition on a live partial, which cut off the question; if Android returned no result, the partial prefix was still sent to the model. The early handoff is removed, and transcript validation now blocks incomplete fragments before model routing.
- Voice guidance retains the exact pre-action line `I'll be back`, uses restrained military phrasing when appropriate, uses NATO words only for spelling, and permits an occasional `Hasta la vista, baby` sign-off after successful tasks. This is model guidance, not a deterministic schedule. Ordinary questions should remain direct.
- Final automated verification: **787/787 JVM tests passed**, 0 failures/errors/skips across 177 report suites. Main Kotlin compile and `:app:assembleDebug` passed; main KSP was not rerun because no annotated source changed. Unit-test KSP completed successfully.
- Fresh candidate `android/app/build/outputs/apk/debug/app-debug.apk`: `com.aura.ai.debug`, v1.0.0/code 1, SHA-256 `F010A4E144451B587AB8D5D93F595A6A95EE64F24ADE761AB594F2B5AE3ED5B8`; signature verified and certificate matches the previously installed Aura build.
- Owner approved exact candidate hash `F010A4E144451B587AB8D5D93F595A6A95EE64F24ADE761AB594F2B5AE3ED5B8` for in-place installation. Candidate is **not installed** because ADB currently reports no connected device. The previous A0B8 live test failed with an incomplete transcript and an unrelated response; this source change has not passed real-device testing. A fresh data backup is still required after the Honor reconnects.
- Git remains branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no configured remote, pre-existing user changes preserved, no commit/push.

## PC app checks and exact APK approval — 2026-11-14

- Owner approved exact APK hash `F010A4E144451B587AB8D5D93F595A6A95EE64F24ADE761AB594F2B5AE3ED5B8` for in-place test installation. ADB still reports no Honor; fresh backup and installation have not happened.
- Read-only review found existing Android and PC conversation-history search/copy paths. Android messages persist in the existing Room message flow; the PC keeps bounded saved conversations and exposes search/copy controls.
- PC checks: `pnpm.cmd typecheck` passed; `node --test --test-isolation=none app/simple-arithmetic.test.mjs` passed **22/22**. The default Node test runner first failed because spawning its child process returned `EPERM`; no-isolation mode passed.
- No application source changes in this follow-up. No APK installed; no database or settings changed. See `AI_HANDOVER.md` and `NEXT_STEPS.md` for evidence and exact next action.

## Approved artifact integrity recheck — 2026-11-14

- The exact approved APK remains present at `android/app/build/outputs/apk/debug/app-debug.apk` (106,332,495 bytes); a fresh SHA-256 calculation matches approval: `F010A4E144451B587AB8D5D93F595A6A95EE64F24ADE761AB594F2B5AE3ED5B8`.
- ADB still reports no connected Honor. No app backup or installation has been performed. The approved artifact is unchanged; a new build would require separate exact-hash approval before installation.
- No application source changed. Automated checks are as recorded above; the current artifact has not passed real-device tests.
- Git remains `codex/aura-original` / `471ef9d4c34bc62758908b9efe1f5dff2af54941`; no remote, no commit/push, and prior user modifications remain untouched.
- Next: reconnect Honor, verify the installed original Aura package/signature, create and validate a fresh backup, install only this approved APK in place, then test live voice.

## Focused wake/transcript tests rerun — 2026-11-14

- Ran the `WakeWordDetectorTest` and `HandsFreeTranscriptMergerTest` Android suites using the project-local Gradle cache.
- Result: **30 tests passed; 0 failures, 0 errors, 0 skipped; 2 suites**. Gradle build succeeded. This does not verify real-device recognition.
- No application source changed. Honor remains disconnected; no backup, install, or data operation was performed. The exact approved APK is still awaiting device access.
- Git remains `codex/aura-original` / `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no remote and no commit/push.
- Next: after reconnection, verify app identity, back up current data, install the exact approved build in place, then capture the actual transcript and spoken response.

## PC wake phrase parity — 2026-11-14

- PC hands-free now uses Android's existing limited phonetic variants for the three-part “Yo, yo, yo” phrase; arithmetic requests in a full variant wake transcript still reach the deterministic local answer route.
- Added coverage for variant recognition, incidental two-word speech, and wake-plus-arithmetic selection.
- Tests: `node --test --test-isolation=none app/simple-arithmetic.test.mjs` **24/24 passed**; `pnpm.cmd typecheck` passed. Initial test run caught and fixed a stale preview-token count. No live browser microphone test yet.
- Android source/APK unchanged; exact approved APK hash remains `F010A4E144451B587AB8D5D93F595A6A95EE64F24ADE761AB594F2B5AE3ED5B8`. ADB still has no Honor; no backup/install/data changes.
- Git `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no remote/commit. Next: verify browser microphone behavior on PC and, after reconnection, install/test the approved Android build.

## PC preview launch blocker — 2026-11-14

- Ports 3008, 3005, and 3001 did not respond. Starting the existing Next.js dev server bound to `127.0.0.1:3008` failed at worker startup with Windows `EPERM` from `child_process.fork` (`syscall: spawn`). No app window was navigated and no browser permission was changed.
- The existing production build directory exists but its freshness relative to the latest source was not established; it was not treated as verification.
- PC code tests remain 24/24 and typecheck passes, but live PC UI/mic/wake acceptance remains unverified. Android candidate hash was rechecked and still matches approval; ADB lists no Honor, so no install or backup occurred.
- Next: use an environment allowing the Next.js worker process or produce a verified current build before attempting browser UI/mic acceptance. Then reconnect the Honor for in-place approved APK testing.

## Local web preview — 2026-11-14

- Existing Next.js dev app now runs on loopback `http://127.0.0.1:3008/`. The server reported ready and an HTTP GET returned 200 with title `Aura AI | Your personal assistant`.
- Visual browser inspection was blocked when Computer Use could not confidently determine the current browser URL. No browser actions or microphone permission changes occurred. Thus page delivery is verified; interactive UI and live voice are not.
- PC unit/policy tests remain 24/24 passed and typecheck passed. The latest PC wake sound-alike change is included.
- Android exact approved APK hash still matches; ADB reports no Honor, so no backup/install/device test occurred.
- Next: manually open the loopback link and test hands-free in Chrome/Edge; reconnect Honor for the approved, data-preserving APK installation and voice test.
## Voice diagnostics / acknowledgement status — 2026-11-14

- Existing task acknowledgements are “I'll be back”; response guidance already includes concise military wording when appropriate. Local unit tests for prompts and acknowledgement passed. Honor audio phrasing is not verified.
- Speech recognition timeout logging now captures backend, phase, configured language, partial-result presence, fallback status, and elapsed time without transcript/audio content.
- Quiet standby's same-utterance wake+command path uses the bundled small Vosk recognizer directly. This could explain poor transcription but is not confirmed; user-reported device capture still needs logs and repeat testing.
- Focused Android Gradle tests passed (voice timeout policy, transcript merge, agent prompt, acknowledgement). The Kotlin daemon marker access failure fell back to in-process compilation. No APK build/install this task; ADB still has no Honor device.
- See `AI_HANDOVER.md` for exact command and current approved APK hash; `VOICE_TESTS.md` for acceptance boundaries; `NEXT_STEPS.md` for device follow-up.
## Fresh local debug APK — 2026-11-14

- `:app:assembleDebug` succeeded. Package `com.aura.ai.debug`, version `1.0.0` / code `1`, APK SHA-256 `8D822DB1088C4C0CF0310BA981C5F8BD893172E41A3EADA7C6D269CE5521B901`, Android Debug signer SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`.
- This hash differs from the earlier approved artifact; the new APK has not been approved for install. ADB still has no Honor device, so no backup/signature comparison/install/device test was possible.
## Current acknowledgement source audit — 2026-11-14

- Current Android/PC runtime source contains no fixed spoken “I'm on it” response; the action acknowledgement is exactly “I'll be back”, and the model prompt discourages “I'm on it” filler while allowing situational military wording. A model can still disobey the prompt. Historical status notes about a prior delayed filler are superseded; only real-device audio can confirm the new APK's actual words.
## App Builder progress feedback — 2026-11-14

- Builder now shows elapsed time from backend check through generation and streamed character count; before the first token it explicitly shows elapsed waiting time. Progress resets when provider routing discards a failed route's partial output.
- Raw local Ollama compact generation with `qwen3:1.7b` completed in 83.6 seconds and produced complete HTML. This does not verify Android App Builder file creation or explain the user's exact timeout, because the Honor's persisted timeout and live app execution were unavailable.
- Focused Builder test class passed **12/12**. Debug APK built and signature/package verified; SHA-256 `5FAE3B07ADECFEA03670F37A9BAB88E21C377AAF3AFA88B0F47D8F437ACF08A4`. New hash not approved/installed; ADB has no Honor.
# 2026-11-14 update: same-utterance wake command handoff

- Source now hands a recognized post-wake Vosk partial to Android SpeechRecognizer with the already-heard command text supplied as its prefix. It avoids handoff for wake-only partials, while a wake acknowledgement is active, or while another command capture is active.
- Focused Android unit tests: **54 passed, 0 failed/errors/skipped** across `WakeWordSpeechPolicyTest`, `WakePhraseSessionTest`, and `HandsFreeTranscriptMergerTest`.
- Military wording/acknowledgement follow-up tests: **7 passed, 0 failures/errors/skipped** across `AgentPromptsTest` and `VoiceReplyAcknowledgementPolicyTest`.
- Debug APK assembled and signature verified: package `com.aura.ai.debug`, v1.0.0/code 1, SHA-256 `C2E3E2D7620FE3F64CC74674F0A75821DDCCCA4457F27B9AAAC1BCDB60EEBF40`. This hash has no install approval yet.
- Honor absent from ADB: microphone, recognition, interruption, TTS, and actual spoken military phrasing remain unverified on device.
- Branch/HEAD: `codex/aura-original` / `471ef9d4c34bc62758908b9efe1f5dff2af54941`; local checkout has no configured remote and contains existing user edits. No commit/push.
- GitHub handover was updated docs-only at commits `1afb836688fad49b63ed93044050d034ce7d9596`, `f3599da1961c0179dd24cc3943a65795a37d838a`, and `a651be4c2ce65f5aafda2d33eb4127592cbb5030` on `integration/aura-voice-consolidation`; local source code was not synchronized and `main` is unchanged.
- Existing voice guidance already includes “I'll be back” for task acknowledgements and situational military wording; no prompt change was needed for the latest lingo request.
# 2026-11-14 PC companion check

- Live Chrome page `127.0.0.1:3008` returned HTTP 200; title and page content loaded. UI showed Ollama ready (`qwen3:1.7b`, 2 models) and hands-free enabled.
- PC settings report the saved ElevenLabs key was rejected and the selected custom voice is unavailable. The Austrian voice is therefore blocked on PC pending the owner replacing the key directly in Aura Settings. No key content was inspected or changed, and no voice fallback was selected.
- `pnpm.cmd typecheck`: passed. Focused web suite: **32/32 passed**. No live microphone/TTS interaction was performed.
- Honor still absent from ADB. No Android install/test/data action.
- No source changes. Branch/HEAD remain `codex/aura-original` / `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no configured remote. Working tree remains dirty with existing user changes.
- GitHub handover was updated docs-only at commit `b01f1453b7ff40329cea955a9bd906c7e8b837c2`; no local source sync or `main` modification.
# 2026-11-14 full Android regression run

- `:app:testDebugUnitTest --offline --max-workers=1` passed **791/791 tests across 177 suites**, no failures/errors/skips. The first invocation had a PowerShell-split Gradle property and failed during task selection before tests; corrected command passed. `git diff --check` passed.
- No source code changed in this continuation. Local branch/HEAD: `codex/aura-original` / `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no remote; existing edits preserved. No local commit/push.
- ADB still has no Honor. No device test or install. Current APK `C2E3E2D7620FE3F64CC74674F0A75821DDCCCA4457F27B9AAAC1BCDB60EEBF40` has not been approved for installation.
- PC page is live, but selected ElevenLabs voice remains unavailable because Settings says the saved key was rejected. Needs owner update in Aura Settings; no credential was read or changed.
- GitHub handover was updated docs-only in commit `b6b5fef8c372f1fe60f33436f8f3f6199be8c040`; no local code sync or `main` change.
# 2026-11-14 military wording review

- Existing prompt already includes situational military vocabulary and guarded NATO alphabet / “Hasta la vista, baby” usage; spoken action ack is the fixed “I'll be back”. No source code changed.
- Prompt/ack tests: 7 passed, 0 failed/errors/skipped. Real device speech/style remains unverified because ADB has no Honor connected. Locally approved APK hash F010A4E…ED5B8 remains uninstalled; do not install any other hash without approval.
- Local branch/HEAD: `codex/aura-original` / `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no remote; dirty work preserved and no commit/push. Next: reconnect device and run the approved exact-build voice test.
# 2026-11-14 military wake response

- Wake response now uses centralized text “Standing by. Go ahead.”; action acknowledgement remains “I'll be back.” No alternate voice behavior was added.
- Full Android JVM suite: **792 passed, 0 failed/errors/skipped**. Debug APK build and signature verification passed. APK SHA-256: `4856A5FA0D6062669B57BC6F6FA0EC40513D742266AD7FDBB84F45BEBCDFAF60`; package `com.aura.ai.debug` 1.0.0/code 1; signer `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`.
- Honor absent from ADB. This exact APK is not covered by the earlier install approval and was not installed. Device audio, accent, wake, interruption, and multi-turn behavior remain unverified.
- Files: two voice source files, one test, and four handover/status files. Local Git remains `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no remote, existing edits preserved; no commit/push. GitHub handover is docs-only, local code is not synced, `main` unchanged.
# 2026-11-14 Windows desktop-agent smoke check

- PC Aura preview is HTTP 200. Existing Windows route returned 175 Start-menu apps and 8 windows; phone pairing is off.
- Live safe test: opened Calculator through the Windows agent and found its window. UI Automation read-only inspection returned 37 controls. Closed that test window and confirmed no Calculator window remained. An invoked history-flyout control was explicitly reported as unverified.
- This verifies basic open, inspect, close on the PC only. No browser workflow, files, phone pairing, voice-to-tool dispatch, or Honor action tested. ADB has no Honor.
- No code or automated tests changed in this task; updated handover/status/next steps only. Local Git `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no remote; existing edits preserved. No commit/push.
# 2026-11-14 private pairing session created

- Aura's PC listener is active at private LAN `192.168.8.18:3002`. No-auth request returned 403; authorized read-only request returned 175 apps / 10 windows. This confirms the listener gate but not Android-side pairing.
- Pair code supplied to owner directly and intentionally not recorded in project files. It expires when the PC Aura runtime restarts and can be revoked from PC Settings. No firewall change or public Ollama exposure.
- Honor absent from ADB; no phone settings, APK, or voice tests changed. Next: owner enters address, port, and code in Android Aura > Settings > Windows desktop agent, then run a phone-originated read-only check.

## Current pairing status — 2026-11-14

- PC Aura preview is reachable on port 3008. A fresh private pairing session is active at `192.168.8.18:3002`; its bearer code was sent directly to the owner and is not stored in project files.
- Authenticated LAN read returned 175 apps, 11 windows, and 2 saved-model entries; no-auth request returned 403. Android pairing remains unverified; ADB shows no Honor.
- No code or APK changed. Local branch/HEAD unchanged; no remote; existing dirty work preserved.

## Paired PC connector implementation — 2026-11-14

- Android client now supports the existing PC service's browser launch, scoped file search/open, visible-text read, and exact text entry into a named non-password field. No form submission, button click, shell command, arbitrary path, or password-field access is enabled.
- Focused Android tests passed 25/25. Debug APK build succeeded and signer verification passed; package `com.aura.ai.debug` v1.0.0. APK SHA-256: `0BC02E5F95C208AC36035235E01E04ECE1AEE078AC3B0E6C3FD8D6682F7CC508`.
- The new APK was not installed: ADB sees no Honor, and exact-hash approval was for a different build. No phone-originated action has been verified. Local source remains dirty with existing edits; branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no remote.

## Live device/pairing recheck — 2026-11-14

- Private PC pairing session remains live: authenticated inventory returned 175 apps, 12 windows, 2 saved model entries; unauthenticated access returned 403.
- Honor remains absent from ADB. New paired-PC APK is not installed; exact-hash approval is pending. No phone backup or changes occurred.

## Full Android regression — 2026-11-14

- `:app:testDebugUnitTest --offline --max-workers=1`: **798 tests / 177 suites passed**, 0 failures/errors/skips; build successful.
- This is JVM-only verification. Honor remains absent from ADB; new Android-to-PC actions, hands-free voice, selected Austrian TTS, and interruption behavior remain device-unverified. Exact APK approval is pending for hash `0BC02E5F95C208AC36035235E01E04ECE1AEE078AC3B0E6C3FD8D6682F7CC508`.

## Current build verification — 2026-11-14

- `pnpm.cmd typecheck` passed. Production build succeeded with documented Webpack mode and existing restricted-build flags; default Turbopack hit access denied reading a pre-existing `tmp7sn2c9j5`, and ordinary Webpack startup was blocked by sandbox EPERM. The successful build skipped Next’s internal typecheck; independent typecheck passed. The PC preview remained HTTP 200.
- Android Gradle test/build tasks were up-to-date, not rerun in this invocation. Latest full unit run remains 798/798. Current APK SHA is `0BC02E5F95C208AC36035235E01E04ECE1AEE078AC3B0E6C3FD8D6682F7CC508`, package `com.aura.ai.debug` v1.0.0/code 1, verified signer. Approved F010 hash artifact was not found in workspace; current APK is not approved. No Honor in ADB, no installation or physical test.
- PC test checks: 15/15 passed. Voice output remains device-unverified.

## Live local model check — 2026-11-14

Aura PC model discovery reports online with `qwen3:1.7b` and `qwen3:4b-q4_K_M`. A simple Qwen 1.7B test through Aura's local Ollama route returned “10” with HTTP 200 in 7.01 seconds cold; the model was unloaded afterward. This verifies PC local inference only. Honor voice, cloud fallback, and device pairing are not verified; ADB still has no phone.

## Android speech hint improvement — 2026-11-14

Added complete common “what is five plus five?” and numeric forms as Android speech-recognition bias hints. Focused policy test passed 2/2; full Android unit suite passed 798/798 across 177 suites; debug APK built and signature verified (`com.aura.ai.debug` 1.0.0/code 1, SHA-256 `C92B15DC41071F910D39CB434A3DC5074234C109F905D6CC5EEB942FF8A7ABD2`). This is only a ranking hint, not confirmed transcription improvement. Honor remains absent in ADB; no backup, install, or device voice test occurred. The exact previously approved APK was unavailable; this new hash is not approved for installation.

## Local Ollama address correction and voice-hint status — 2026-11-14

The PC LAN Ollama endpoint `192.168.8.18:11434` returned HTTP 200 and both Qwen models; port `11435` refused connections. Android fresh-install/known-old-default routing now prefers `11434` and retains alternate-port fallback; explicit custom saved addresses remain unchanged. Speech recognition phrase bias includes full “five plus five” variants as a hint only.

Focused settings/recovery tests passed 16/16; phrase-bias tests 2/2; full Android JVM suite 798/798 across 177 suites; debug APK build/signature checks passed. Current APK is `com.aura.ai.debug` 1.0.0/code 1, SHA-256 `CB1FC0A2C75BF3EC979BF53FD2119815A2B1C253DD966202789673EA859A433D`, signer SHA `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`. Exact approved artifact F010…ED5B8 is unavailable, the current hash is not approved, and ADB sees no Honor. No install or phone test occurred.

GitHub handover document updated separately on integration/aura-voice-consolidation at docs-only commit 414e98548bffcffbc6872d2325326bee60e1e46; local code was not synchronized or merged.
# Current device-install state — 2026-11-14

- Owner approved the exact APK SHA-256 `CB1FC0A2C75BF3EC979BF53FD2119815A2B1C253DD966202789673EA859A433D` for an in-place update of `com.aura.ai.debug`, with data backup and package/signer checks first; no uninstall or data clear.
- ADB recheck after the owner's reconnect message returned no devices. No backup/install or real-device test occurred. APK remains verified and available at `android/app/build/outputs/apk/debug/app-debug.apk`.
- Latest completed Android automation: 798 tests / 177 suites passed, 0 failures/errors/skips. This is not phone acceptance. The next step is to reconnect the Honor so backup, signature compatibility, in-place installation and on-device voice/Ollama checks can proceed.
- Local checkout remains `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941`, with no configured remote. No source code changed in this install attempt.

## Voice timeout repair — 2026-11-14

- Android STT now finalizes its most recent usable partial after 18 seconds without a newer speech hypothesis, rather than reopening a second microphone session that cannot recover the previous audio. Incomplete fragments remain rejected; no-partial timeouts remain explicit errors.
- Tests passed: timeout policy 6/6, transcript merger 27/27, full JVM suite 798/798 across 177 suites. Android debug assembly passed. New APK SHA-256 `4DCD1CB1E76F86B7E360D563B8630485C107A09B8FBF4C8B270E1CB478746C39`, package `com.aura.ai.debug` v1.0.0/code 1; signer verified as `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`.
- Earlier exact-hash approval covered the previous APK, not this rebuild. ADB still sees no phone; no backup/install/device test. The new hash needs approval before installation; phone-side latency and recognition remain unverified.
- GitHub integration handover updated documentation-only at commit `f5d01037ce1ad9b586c465b8b605e7e87e3a6705`; no source sync or merge.

## Voice Qwen 4B fallback timing — 2026-11-14

- With voice mode and a configured cloud backup, local Qwen 4B now times out at 30 seconds before trying that backup. Without a configured backup it retains the measured 180-second cold-start allowance. Text chat is unchanged.
- Focused provider router tests passed 15/15; full Android JVM suite passed **799/799** across 177 suites. Debug assembly succeeded. Current APK SHA-256 `BBCF723A51AE1BFCB50672A9C39DF0B41AD942F7723FBA4B3E0D51C148CF0EF1`, package `com.aura.ai.debug` v1.0.0/code 1, verified signer.
- Existing exact APK approval does not cover this hash; ADB still sees no Honor. No backup, install, or real cloud/device fallback test occurred. New exact-hash approval and Honor reconnect are required before install.
- GitHub integration handover updated documentation-only at commit `18ceccb11da955f728e59f8c75d84546cff608c3`; source remains only in the separate local checkout.
# 2026-11-14 — Approved Honor APK installed

- Installed only the owner-approved APK (`com.aura.ai.debug` v1.0.0, SHA-256 `BBCF723A51AE1BFCB50672A9C39DF0B41AD942F7723FBA4B3E0D51C148CF0EF1`) using an in-place update. Package and signer matched the installed original Aura before installation; no uninstall or data clear.
- Verified a 128-entry private-data backup including the Room database and preferences. Post-install database, WAL/SHM and preference files remain present. The pulled installed APK matches the approved hash and signer.
- Automated build/tests: 799/799 JVM tests passed; Android debug APK assembly succeeded. Device installation passed. Voice/wake/transcript/TTS acceptance remains pending owner test. Aura activity launched, but Chrome was top-resumed afterward, so stable foreground UI is unverified.
- Backup artifacts: `backups/aura-com.aura.ai.debug-20261114-050014.tar.gz`, `backups/aura-installed-before-20261114.apk`, `backups/aura-installed-after-20261114.apk`.
- Branch/commit: `codex/aura-original` at `471ef9d4c34bc62758908b9efe1f5dff2af54941`; no configured remote. No code change or commit was made for this install operation.

## Voice result update — 2026-11-14

- Owner reports the installed original Aura correctly transcribed “Yo, yo, yo, what is five plus five?” and audibly answered “10.” One wake-to-answer turn passed. Follow-up, interruption, sustained listening, and Austrian voice are still unverified.
- GitHub handover docs-only commit: `37c392b3a3a2c056398726ab682554a5dbd37edf` on `integration/aura-voice-consolidation`.

## 2026-11-14 — Follow-up voice no-match recovery prepared

- Honor logcat confirmed the failed follow-up: Android ASR detected speech and end-of-speech, then returned `ERROR_NO_MATCH` (code 7). The ended-session path skipped partial transcript finalization and did not open another full command capture.
- Updated Android to preserve a partial after final no-match and retry full platform capture once during an active conversation without requiring another wake phrase; after the retry limit it returns to the normal wake listener.
- Focused tests passed 9/9; `:app:assembleDebug --offline --max-workers=1` passed. New APK is `com.aura.ai.debug` v1.0.0, SHA-256 `E2ADEC373945565A797E98851C14CDC04748FDC0A0DF047572BA4B214EFDE7FE`, signer verified. Not installed; exact-hash approval required.
- Real-device follow-up failed on the previous build; this fix is pending installation and device retest. Local checkout remains dirty `codex/aura-original`, no remote, no commit.
- Full Android regression rerun passed: 801/801 tests across 177 suites, 0 failures/errors/skips. ADB now shows no Honor; candidate is still not installed.
- Phone's stored ElevenLabs voice ID (`2IgbPrbutSMSQWwJ9beb`) differs from the connected workspace's saved Option 3 ID (`TqK0pPhqb2Kaoa1VWUMI`). No voice setting changed; verify intended voice and phone-key access after reconnect.

## Multi-turn voice status — 2026-11-14

Owner reports first wake-to-answer turn passed, but the next no-wake turn on the installed build stopped listening/did not respond. Multi-turn hands-free is therefore still failing. The 801-test recovery candidate (E2ADEC373945565A797E98851C14CDC04748FDC0A0DF047572BA4B214EFDE7FE) is not installed; exact-hash approval and Honor reconnection are still required. No new device test occurred; candidate remains unverified on phone.

## Recovery candidate re-verification — 2026-11-14

Forced focused test rerun actually executed 9 tests across the two voice-recovery suites: 9 passed, 0 failed/errors/skipped. Android debug candidate package/signature and SHA-256 rechecked successfully (`com.aura.ai.debug` v1.0.0, `E2ADEC373945565A797E98851C14CDC04748FDC0A0DF047572BA4B214EFDE7FE`). This candidate remains uninstalled; no Honor is currently connected. No device recovery is claimed.

## Follow-up recovery candidate with quiet retry — 2026-11-14

After a captured follow-up yields no usable transcript, Aura now retries once without speaking an error prompt over the retry; no-speech remains immediately reported. Focused tests: 10/10 passed. Full JVM suite: 802/802 across 177 suites. Debug APK build succeeded. Candidate `com.aura.ai.debug` v1.0.0 SHA-256 `B1AB27C66BAB518A1C1D0A57D11FA0CADE096246A7CDE0708DBC5272499BF0B2`; signature verifies and matches the established signer. It is not installed; Honor is absent from ADB. Device multi-turn behavior remains unverified and failed on the previously installed APK.

## Saved voice mismatch — 2026-11-14

Read-only ElevenLabs inventory contains the saved user voice “Aura Austrian Male — Option 3” (`TqK0pPhqb2Kaoa1VWUMI`) and “Cinematic Deep 2” (`JqNKQLBjDVraAK8Y8G9e`). The previously read phone preference is `speech_voice_id=elevenlabs:2IgbPrbutSMSQWwJ9beb`, which matches neither. No setting was modified; voice access/playback on phone is unverified. Check Aura selection and preview after reconnect.

## PC/web voice automated checks — 2026-11-14

Review of existing browser voice hook found continuous-recognition restart and stable non-echo interruption logic. Existing web policy tests passed 32/32 when run directly in-process; `pnpm run typecheck` passed. The Node test-runner wrapper itself was blocked by Windows `spawn EPERM`, so tests were run directly. No live PC microphone, TTS, permission, or end-to-end conversation was verified.

## PC preview and feature scope — 2026-11-14

The existing Aura PC preview at `http://127.0.0.1:3008/` returned HTTP 200 and rendered the saved workspace/conversation. Hands-free toggle is visible; no live mic/TTS test was run. The screen states calls, GPS, voice, and phone media are Android-only, and the web companion is not connected to the phone. Cross-device control parity remains incomplete. Existing web policy suites passed 32/32 in-process and typecheck passed. No code/data changed.

## Latest owner-reported multi-turn voice test — 2026-11-14

- First wake-to-answer turn passed by owner report. The following question without another wake phrase did not respond / Aura stopped listening. Continuous conversation is still failing on the installed build.
- The newly built quiet-retry APK is not installed and its exact SHA-256 `B1AB27C66BAB518A1C1D0A57D11FA0CADE096246A7CDE0708DBC5272499BF0B2` is not approved. No install or app-data operation occurred.
- `adb devices -l` shows no connected Honor, so this failed follow-up has no new logcat evidence. Next step: reconnect, capture logs across the answer-to-listen handoff and following utterance, then repair the specific state transition and retest multiple turns on-device.
- No code changed in this update. Documentation only; branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no configured remote. No tests rerun in this session.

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

## Recognizer handoff queue repair — 2026-11-14

A silent active-capture guard could drop the next command-recognition request. The service now queues one follow-up capture behind the active recognizer, validates the conversation state before starting, suppresses duplicates, and cancels the queued job on service destruction. Capture-request rejection reasons are logged. Files: `WakeWordService.kt`, `VoiceCommandCapturePolicy.kt`, `VoiceCommandCapturePolicyTest.kt`.

Verification: focused policy suite 4/4; full Android JVM suite 803/803; debug APK assembly passed; `git diff --check` passed. Candidate SHA-256 `44636F2B74C4B60784088F1FA973E2331C3E3F4716040ADD53E3BC72E1EE1E4C`, `com.aura.ai.debug` v1.0.0/code 1, signer verified and matches established signer. Candidate is not installed or approved for this exact hash. Honor ADB is still refused at the advertised endpoint; no live test/logs. Do not call multi-turn voice fixed until the phone test passes.

## Final Honor connection check for this build — 2026-11-14

After the APK build, BEATK `adb devices -l` was empty and `adb mdns services` reported no services. The earlier advertised endpoint is no longer present, so the Honor is currently not reachable for logs or installation. The exact APK hash above remains uninstalled and unapproved. No further phone action occurred.

## Latest owner follow-up report — 2026-11-14

- First wake-to-answer passed by owner report; Aura stopped listening or did not respond to the following no-wake turn. Continuous multi-turn voice is **not working/verified** on the installed build.
- Local queued-capture candidate: `com.aura.ai.debug` v1.0.0, SHA-256 `44636F2B74C4B60784088F1FA973E2331C3E3F4716040ADD53E3BC72E1EE1E4C`; not installed and exact hash not approved. Automated evidence remains 803/803 JVM tests and successful debug assembly; no new tests run this turn.
- BEATK remote is online; its ADB reports no attached Honor and no mDNS device. No phone logs/installation/retest occurred. Require exact-hash approval and a fresh data backup before in-place installation.
- GitHub handover was updated docs-only at commit `f9995ef78bdf6421f32a880df4dea8b7b521b1e4`; local source remains uncommitted on its separate dirty checkout.

## PC Ollama availability and renewed ADB discovery — 2026-11-14

- BEATK Ollama 0.40.16 is running. `http://127.0.0.1:11434/api/tags` returned HTTP 200 and listed `qwen3:1.7b` and `qwen3:4b-q4_K_M`; `ollama ps` was empty. No model generation was started.
- ADB lists no Honor, although mDNS advertises `AYAV6R3707021141` at `192.168.8.6:43283`; connection is actively refused (10061). No install/log collection was possible.
- Candidate APK SHA-256 `44636F2B74C4B60784088F1FA973E2331C3E3F4716040ADD53E3BC72E1EE1E4C` remains uninstalled; owner approval for this exact hash is recorded, but multi-turn voice still requires device acceptance.

## Voice fallback behavior clarification and install approval — 2026-11-14

- Corrected a stale `WakeWordService.kt` comment: selected ElevenLabs speech failures are surfaced; Aura does not switch to Android's system voice. Runtime behavior is unchanged.
- Focused `SpeechOutputFallbackPolicyTest`: 2/2 passed. Gradle test task succeeded (6m48, Kotlin daemon fallback after temp-marker access denial); `git diff --check` passed. No APK rebuild needed for this comment-only edit.
- Owner approved candidate SHA-256 `44636F2B74C4B60784088F1FA973E2331C3E3F4716040ADD53E3BC72E1EE1E4C` and refreshed Wireless debugging. Honor mDNS advertises `192.168.8.6:43283`, but ADB refuses the connection (10061); backup/install/device retest still pending.
- GitHub handover docs-only commit for this update: `b8794ec2f9fd0552a34341df33a5b8d024502823`.

## 2026-11-14 — Hands-free startup respects saved speech locale

- Fixed PC/web Hands-free startup overriding Aura's saved speech-recognition locale with the browser locale. Explicit locale persists across starts; “Use Windows language” resolves to the PC locale; offline mode uses its installed locale.
- TypeScript typecheck passed. Direct `node app/simple-arithmetic.test.mjs` passed **25/25**. `node --test` could not spawn its worker (`EPERM`), so the same test module was run directly and passed. No live microphone check.
- Changed `app/speech-recognition-language.ts`, `app/use-hands-free.ts`, `app/simple-arithmetic.test.mjs`, and handover docs. `git diff --check` passed. Local branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no remote; no code commit.
- Exact approved Android candidate remains `44636F2B74C4B60784088F1FA973E2331C3E3F4716040ADD53E3BC72E1EE1E4C`. BEATK ADB and mDNS show no phone. Owner is preparing wireless pairing details; no backup or installation occurred.

- GitHub handover-only commit: 137d97cd2214d553d65d3e5e90a5c708fee69b82 on integration/aura-voice-consolidation; no code sync or main change.

## Approved Aura APK installed with data preserved — 2026-11-14

- Found the Honor through the workspace's local ADB connection (the separate Remote Desktop Commander ADB session still showed no device). Installed packages included the original `com.aura.ai.debug` and `com.aura.oobe.honor`; no app was uninstalled or cleared.
- Verified the approved candidate before install: package `com.aura.ai.debug`, version `1.0.0`/code `1`, SHA-256 `44636F2B74C4B60784088F1FA973E2331C3E3F4716040ADD53E3BC72E1EE1E4C`. `apksigner verify --print-certs` passed; signer SHA-256 `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b` matched the installed APK pulled before update (installed-before SHA-256 `BBCF723A51AE1BFCB50672A9C39DF0B41AD942F7723FBA4B3E0D51C148CF0EF1`).
- Backed up the app's private data before updating to `.gradle-aura-cache/device-backups/com.aura.ai.debug-pre-44636F2B-20261114-070131/private-data.tar` (18,457,088 bytes; SHA-256 `06E79DA0B56310222C23B020A2B2DE93D40D58B1CB3B5A6B3F6761EFF18CC1B8`). `tar -tf` integrity validation passed with 130 entries, including Room database/WAL/SHM, settings/preferences, and three saved Builder HTML files. The prior installed APK is preserved beside it as `installed-before.apk`.
- `adb install -r` returned `Success`; no uninstall or clear-data operation. First-install time remained `2026-10-30 01:25:43`. Pulled installed APK SHA-256 exactly matches the approved candidate; signer verification passed. Database, shared preferences, and saved Builder files remain visible in the app sandbox.
- Launched `com.aura.ai.debug/com.aura.ai.MainActivity`. The process remains alive and the sampled logcat showed no fatal exception. At the later check another app was foreground, so no live wake, speech-recognition, TTS, follow-up, or interruption result is claimed yet. An exact two-turn voice check was requested from the owner.
- PC/web-only saved-recognition-locale repair remains separately verified: `pnpm.cmd typecheck` passed and `node app/simple-arithmetic.test.mjs` passed 25/25; `node --test` worker spawn failed with Windows `EPERM`, while direct execution passed. No Android APK rebuild was needed for that web-only code change.
- Changed local files this continuation: `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `VOICE_TESTS.md`, and `NEXT_STEPS.md`; prior web fix files remain changed: `app/speech-recognition-language.ts`, `app/use-hands-free.ts`, `app/simple-arithmetic.test.mjs`. No source sync/merge or code commit. Local checkout remains dirty branch `codex/aura-original`, HEAD `471ef9d4c34bc62758908b9efe1f5dff2af54941`, no configured remote. Production `main` unchanged.
- Next: capture owner-reported exact transcripts/spoken answers for two consecutive turns without a repeated wake phrase. If the second turn fails, capture bounded `WakeWordService`/ASR logs now that ADB is connected, diagnose the transition, then make and test a new candidate only with exact-hash approval before updating the phone.

## 2026-11-14 — Honor wake service is active; wake phrase not confirmed

- `WakeWordService` is running foreground and receives offline ASR final results. Recent bounded logs report multiple finals, all with `wakePhraseDetected=false`; no wake-to-command handoff was logged. The service does not log transcript words, so the exact misrecognition remains unknown.
- The app installation and data-preservation checks passed, but live wake/answer/follow-up acceptance is still pending the owner’s exact test result. No new code/APK change this check.

- GitHub handover-only commits: bc97926b2d2491eeea3d134ef6dbb433a2c0bfee, cc4b2560bc8cd859ae178a5e2d88953115d1948c on integration/aura-voice-consolidation; production main unchanged.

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

## Latest Honor observation — 2026-11-14

- The background WakeWordService is active while the Honor launcher is foreground. Two finalized recognizer results at 07:54:33 and 07:54:43 had `wakePhraseDetected=false`; recognized words are not logged. This does not verify the in-app two-turn conversation.
- Exact user test result remains pending. Integration-branch matcher code/tests are not built or installed; GitHub Actions run `43561921766` ended before a runner or steps. No app/device change occurred during this check.

## Android CI retry result — 2026-11-14

- Rerun of workflow `43561921766` failed before executing steps: job `132353984081` returned an empty step list and GitHub logs were unavailable (`BlobNotFound`). No Gradle test or APK build ran.
- The registered default environment has `cwd=null`; the dirty local checkout is not the integration source and was not used for this build.

## Source/package identity blocker — 2026-11-14

- Honor reports `com.aura.ai.debug` v1.0.0. Local `android/app` builds that debug ID and uses the `Aura AI` label plus Vosk wake code.
- GitHub `integration/aura-voice-consolidation` instead defines `com.aura.ai`, labels the app `T1000`, and its wake service uses platform `SpeechRecognizer`. It is not confirmed as a compatible source for the installed original Aura.
- Root local Git repository has only Codex-created baseline history (`520d8d8`) and no remote. The timestamped original-source zip contains no Git config. No source change or install was made. A verified original Aura remote/source mapping is needed before producing an update-compatible build.
- Additional read-only branch/repository search found only the T1000-labelled integration branches and an older OpenAI/AURA AI prototype without the installed Vosk wake implementation. No matching original remote is established.
## 2026-11-14 — Aura launch staged for owner test

- Launched installed `com.aura.ai.debug` without touching app data. `MainActivity` is resumed behind the notification shade; the app is not yet visible. No unlock was attempted. Owner needs to unlock and bring Aura forward before the two-turn voice test can be observed.
## 2026-11-14 — Windows/web automated checks

- TypeScript typecheck passed (`pnpm.cmd typecheck`). All 13 existing Node test files passed: **70/70**. This does not verify a live browser voice session or desktop control.
- Android unit tests remain **804/804**. Honor is connected, but Aura is behind the notification shade, so phone voice acceptance remains pending. No APK or app-data change.
## 2026-11-14 — Live PC companion smoke test

- Aura web app served successfully at `127.0.0.1:3008` (HTTP 200). The Windows agent's read-only `list_windows` action returned 12 windows. No desktop action was taken.
- This proves the page and one PC-agent read path are live; it does not verify task execution, live voice, or phone control.
## 2026-11-14 — Windows app launch verified

- Aura's live Windows agent opened Calculator and then found its window with `list_windows`. Verified one supported app-launch path; Calculator remains open. No other PC changes.
## 2026-11-14 — Phone-to-PC Ollama discovery confirmed

- PC Ollama 0.40.16 responds on loopback and lists `qwen3:1.7b` and `qwen3:4b-q4_K_M`; no model is currently loaded.
- Honor `192.168.8.6` reached PC `192.168.8.18:11434/api/tags` over Wi-Fi and received both models. Discovery connectivity is confirmed; app chat inference/fallback is not tested. No model or firewall/network setting changed.
## 2026-11-14 — Phone-originated local Qwen inference

- Honor shell sent a local Ollama chat request to PC `192.168.8.18:11434` with `qwen3:1.7b`; it answered `5 + 5 = 10` in about 16.3 seconds. `ollama ps` was empty afterward due to `keep_alive:0`.
- Curl reported a header-argument parsing warning while still returning the valid response. This verifies local API inference from the phone, not Aura's own routing or voice. No code/APK/data/network changes.
## 2026-11-14 — Additional GitHub provenance search

- Reviewed the accessible account repository lists. `spokdot777-dot/T1000` default-branch README identifies it as T1000 and uses “Hey T1000”; it is not a verified match for the installed original Aura.
- Default-branch indexed searches for the local Vosk model fingerprint, debug package ID, and `WakePhraseSession` across the four Aura-related repositories returned no results. Search-index limits apply; original source is still not established.
## 2026-11-14 — Provider router inspected

- Android source defaults to `AUTOMATIC`; automatic order is configured OpenAI-compatible cloud, configured Ollama Cloud, then local Ollama. Cloud routes require their saved API keys. Unit tests pass, but live app-level cloud failover/recovery has not been verified.
## 2026-11-14 09:10 SAST — Honor foreground verified

- Original Aura is now visible, skull icon verified, Hands-free ON/Ready quietly. Mic permission is granted and active capture is not silenced; AEC is attached.
- Six observed speech finals did not match the wake phrase; UI preview showed Heard: yeah. Exact owner test result remains pending. No voice success is claimed. No source/APK/settings changed.

## Latest continuation verification

ADB lists no Honor; live phone tests cannot continue. Source remains intact under the current AGENTS.md provenance gate (local codex/aura-original, no remote). No source/build/install/test rerun. See AI_HANDOVER.md for model endpoint configuration findings and precise next input. Restore device connection and resolve original-source mapping before the next implementation/device test.

## 2026-11-15 — Original local source unblocked; tested wake fix ready

- Owner overrides provenance restriction for local original Aura edits; AGENTS.md records this. No T1000 replacement or branch change.
- Fixed wake candidate assembly/selection and stale yo fragments in WakePhraseSession. Three regressions reproduced before repair, then wake package passed 68/68 and full Android suite passed 808/808; debug APK assembled successfully.
- New candidate com.aura.ai.debug / Aura AI / v1.0.0: backups/apk-candidates/Aura-original-9742B32D.apk, SHA-256 9742B32D53DA5EBD00B759B9E4A078312FCBE746AC1FAC677A4AB1192AC03E5D. Signature verified and matches historical original signer.
- Not installed or approved yet. Honor disconnected; wake acoustics, complete spoken transcript, no-wake follow-up, interruption, voice identity/audio, and actual cloud/local routing remain unverified. Local source repair is now permitted even though no remote exists.

## 2026-11-15 — Latest combined original Aura candidate

- Wake repair plus hosted-provider cooldown implemented locally. Failed cloud routes briefly yield to another configured provider; normal cloud-first routing resumes after expiry. Provider choice/fallback toggle and existing voice identity settings preserved.
- Full Android suite: 814/814 passed; provider policy 9/9 and router 16/16. APK assembly/signature/package checks passed.
- Latest candidate backups/apk-candidates/Aura-original-638D63E7.apk; SHA-256 638D63E7B074666B69A3B0F6D7DF8537DF36098C667DEB11C57A747EC87B8750; Aura AI / com.aura.ai.debug / v1.0.0. Exact-build approval pending; this supersedes the 9742 install request. Both candidates preserved.
- Honor disconnected, nothing installed. Device voice, real provider failover and voice identity playback remain unverified. Local edits authorized; no provenance edit blocker remains.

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

## 2026-11-17 - BeatKulture Bridge progress
- Implemented three DJ request modes and strict FIFO handling in the existing Aura DJ panel.
- VirtualDJ route now hands off each request as a one-track M3U to the Automix list, opens the Automix browser pane, and checks that the list count increments before acknowledging the request.
- 28/28 focused DJ/QR tests passed; TypeScript check passed; isolated production build passed. No production deploy.
- VirtualDJ was closed during inspection; actual plugin connection, track insertion, playback and guest review gate remain untested. Previous BeatKulture test connection expired. See AI_HANDOVER.md 2026-11-17 entry for exact verification and next steps.
## 2026-11-18 — Current verified state

- Local-first Android build/test candidate passed: **816 tests / 177 suites / 0 failures** and debug APK assembly succeeded.
- Approved-but-not-installed original Aura candidate: `Aura-original-FFA17EB6.apk`, package `com.aura.ai.debug`, SHA-256 `FFA17EB6FB4D46B2A9E37065D3E4FF6CD450FE85BCAEAD257E60C5EF7DCE273F`.
- Installed local models: `qwen3:1.7b`, `qwen3:4b-q4_K_M`. The owner has not selected which one Aura should switch to; existing settings were left untouched.
- Phone and real-device checks remain pending until the Honor reconnects. No feature is reported as device-verified from this candidate.

## 2026-11-20 — Issue #21 directive: canonical mission priorities enforced in code (Phase 1)

- Master directive issue #21 is now recorded as the project's source of truth for mission priorities: **income → longevity → self-development**, with **continuity as a cross-cutting requirement** and explicitly not a fourth ranked mission.
- `MasterMissionPolicy` now encodes that order as data (`CanonicalMission` rank 1/2/3 + `CONTINUITY_REQUIREMENT`) instead of naming self-development as the mission. Income is seeded at `CRITICAL` and reaches the queue first; longevity is `HIGH`; self-development stays `NORMAL` and approval-gated.
- `ObjectiveCategory` gained `LONGEVITY` and `CONTINUITY`, so the mission engine can finally express two of the four directives. Persisted as `String` — **no Room migration required and no database changed**.
- Verification: focused `:app:testDebugUnitTest` on `com.aura.ai.autonomy.*` + `com.aura.ai.research.*` → **68 tests / 15 suites / 0 failures** (baseline before the change: 63 / 15 / 0). Full module suite, APK build, CI and real-device acceptance were **not** run for this change.
- Branch `directive/issue-21-canonical-mission`, cut from `codex/aura-original` @ `471ef9d4c34bc62758908b9efe1f5dff2af54941`. **No commit, no push, no merge, no deploy.** The `origin` reference was added for inspection only.
- Audit, conflict list and the 9-phase plan: `docs/ISSUE_21_AUDIT_AND_PLAN.md`. **PROJECT CHRONOS is not implemented yet** — it is Phase 2.
- Open decision for the owner: three competing mission charters exist (untracked local policy, PR #18, PR #20). Recommended resolution: adopt PR #20 as canonical, reduce PR #18 to skill runtime + daily-plan persistence, keep PR #19 as the single architecture document.

## 2026-11-20 — Issue #21 Phase 2: PROJECT CHRONOS research stream

- PROJECT CHRONOS now exists as a research stream instead of a missing capability. `research/ChronosResearchGoal` mirrors the longevity goal (topic match, physics/preprint allowlist, search query, instructions) and `research/ChronosEvidenceStandard` grades findings on five fixed tiers — `experimental`, `mathematical`, `plausible-unverified`, `speculative`, `contradicted` — and withholds claims that a time machine exists or that backwards time travel has been achieved. `ResearchRunner` uses both for matching topics; `ResearchScreen` labels them "PROJECT CHRONOS research".
- **No daily CHRONOS goal is seeded**, so nothing new spends model credits unless the owner adds a topic. No longevity, SEO or generic research behaviour was changed; the host-check and domain helpers were shared instead of duplicated.
- Verification: focused `:app:testDebugUnitTest` on `com.aura.ai.autonomy.*` + `com.aura.ai.research.*` → **76 tests / 17 suites / 0 failures** (Phase 1: 68 / 15 / 0), including 8 new CHRONOS tests. Full module suite, APK build, CI, real-device acceptance and a live research run were **not** performed.
- Branch `directive/issue-21-canonical-mission`. **No commit, no push, no merge, no deploy.** Branch/charter decision (PR #18/#19/#20) still awaits the owner.

## 2026-11-20 — Issue #21 Phase 2 follow-up: CHRONOS tier prompt/schema fix

- The CHRONOS prompt asked for a per-finding tier that the findings JSON schema did not declare, so decoding a compliant reply depended on `ignoreUnknownKeys`. `ResearchFinding` now has an optional `tier` field, the prompt includes it for CHRONOS topics only, the instructions point at that field, and `decodeResearchDraft` is the single decode point. Grading is unchanged and still deterministic from claim text.
- Verification: `:app:testDebugUnitTest --tests "com.aura.ai.research.*"` → **55 tests / 14 suites / 0 failures**, including new `ResearchDraftDecodingTest` (3 tests, one of which decodes a tier-bearing reply with strict `Json`). Full module suite, APK build, CI, device acceptance and a live research run were **not** performed.
- Branch `directive/issue-21-canonical-mission`. **No commit, no push, no merge, no deploy.**

## 2026-11-21 — Issue #21 Phase 3: five-tier evidence standard applied to longevity and generic research

- Longevity and generic research reports now grade every cited finding with the same five tiers CHRONOS uses — `experimental`, `mathematical`, `plausible-unverified`, `speculative`, `contradicted` — through one shared renderer (`ChronosEvidenceStandard.renderTieredFinding`). No `EvidenceGrade`/second taxonomy was added; `ChronosEvidenceTier` is unchanged.
- `ResearchEvidenceEvaluator.assess(..., gradeEvidence: Boolean = false)` opts in. `ResearchRunner` passes `gradeEvidence = seoGoal == null`, so longevity and generic findings are graded while the SEO stream keeps citation-only text — its findings are page signals, not evidence.
- The time-machine claim guard remains CHRONOS-specific; a generic stream now shows a time-machine assertion as a graded `[speculative]` finding, and a test proves CHRONOS still withholds it.
- Verification: `:app:testDebugUnitTest --tests "com.aura.ai.research.*"` → **58 tests / 15 suites / 0 failures / 0 errors / 0 skipped**, including new `ResearchEvidenceEvaluatorTierTest` (3 tests). Full module suite, APK build, CI, device acceptance and a live research run were **not** performed.
- Review follow-up (same day): the optional `tier` field was kept as the right tolerance, the prompt's tier list now derives from `ChronosEvidenceTier` instead of a second hardcoded copy, and `decodeResearchDraft` uses one anchored fence regex with a new fenced-reply test. Re-run → **59 tests / 15 suites / 0 failures / 0 errors / 0 skipped**.

## 2026-11-21 — Issue #21 Phase 6 fix: prohibited-claim scan narrowed to the idea's own claim

- The Phase 6 policy blocked honest ideas: its `guaranteed` / `risk-free` / `can't lose` scan ran over the name **plus** lawful requirements, risk descriptions and evidence sources, so a requirement such as "Avoid guaranteed-return schemes and never advertise the work as risk-free", a risk such as "Income is not guaranteed" or evidence such as "refused a guaranteed-return offer" triggered `BLOCKED`.
- `IncomeOpportunityPolicy` now scans **only `IncomeOpportunity.name`** — the field that states the idea's own outcome claim — and is negation-aware inside the name, so "no guaranteed income" or "not risk-free" claims the opposite and is allowed. Clause punctuation still separates a negated disclaimer from a real claim, so "Repair notes, guaranteed income" remains `BLOCKED`.
- 6 new tests (19 total in `IncomeOpportunityPolicyTest`): honest lawful requirement, honest risk, honest evidence, negated name, contraction negation, non-negated claim in a later name clause.
- Verification: `:app:testDebugUnitTest --tests "com.aura.ai.finance.*"` → **BUILD SUCCESSFUL in 10m 55s**, exit 0, **1 suite / 19 tests / 0 failures / 0 errors / 0 skipped** (`backups/issue21-phase6-income-negation-tests.log`). Full module suite, APK build, CI and device acceptance were **not** run. Branch `directive/issue-21-canonical-mission`; **no commit, no push, no merge, no deploy**, and still no revenue, customers, spend path or UI wiring for the policy.

## 2026-11-22 — Issue #21 Phase 6 review: simpler model, no revenue field, honest report wording

- **Removed `IncomeOpportunity.monthlyRevenueEstimate`.** It was a caller guess that never changed a verdict; the policy now holds no revenue, profit or estimate field, so no income figure can be displayed at all. The two estimate-labelling tests were replaced by one that asserts the report carries no estimate/profit/expected-income figure.
- **`IncomeEvidenceKind` cut from 5 cases to `DEMAND` and `PRICE`.** Only `DEMAND` drives the verdict; `EFFORT`, `LEGAL` and `DELIVERY` had no reader. Lawful requirements and risks keep their own fields.
- **`IncomeCost.label` is now used:** the report adds a `Cost items:` line with each label, amount and one-off/recurring flag, so the printed total can be checked. Cash line now reads `Cash cost: 350.00 ZAR total (50.00 ZAR one-off, 300.00 ZAR recurring) — approved budget: 500.00 ZAR.`
- **Wording fixes:** an empty lawful list prints "none documented"; a negative approved budget says it is not a real budget instead of claiming a cost "exceeds" it; the prohibited-claim reason says "The name asserts …" since only the name is scanned; trimmed lawful requirements are used for both validation and output.
- **Unchanged:** all five verdicts and their order, `RiskSeverity` (LOW/MEDIUM/HIGH), the name-only negation-aware claim scan, validity checks, `reasons` + `report`, and every honesty sentence.
- Verification: `:app:testDebugUnitTest --tests "com.aura.ai.finance.*"` → **BUILD SUCCESSFUL in 8m 1s**, exit 0, **1 suite / 20 tests / 0 failures / 0 errors / 0 skipped** (`backups/issue21-phase6-income-review-tests.log`). Full module suite, APK build, CI and device acceptance were **not** run; the policy is still not wired into any screen, service or mission cycle, and there is no revenue, customer, product or spend path. Branch `directive/issue-21-canonical-mission`; **no commit, no push, no merge, no deploy.**

## 2026-11-22 — Issue #21 build recovery (verified)

- Import fix in `ui/finance/SurplusIncomeEvaluatorSection.kt`: `SurplusIncomeState` is in `com.aura.ai.ui.finance`, not `com.aura.ai.finance.income`. This was the only cause of the failed build; no other code changed.
- Verified: `:app:compileDebugKotlin` BUILD SUCCESSFUL 2m 28s (exit 0); `:app:testDebugUnitTest --tests "com.aura.ai.finance.*"` BUILD SUCCESSFUL 2m 40s (exit 0) with **2 suites / 37 tests / 0 failures / 0 errors / 0 skipped** (23 policy + 14 intake); `:app:assembleDebug` BUILD SUCCESSFUL 2m 11s (exit 0), APK SHA-256 `d433c185f855beed00117145e7e11d5d9ed1ed356a0dd2f2a4cf5256dcc52963`, **not installed** (no approval for that digest).
- Not verified: the evaluator has never been rendered on the device, and the module has no Compose UI test harness. Branch `directive/issue-21-canonical-mission` @ `471ef9d`; 150 working-tree entries; no commit, stash, fetch or push.

## 2026-11-22 — Income idea → mission objective bridge (verified: unit tests only)

- `IncomeObjectivePolicy` (new, pure) converts a WORTH_TESTING assessment into one `MasterMissionPolicy.Seed` (INCOME / HIGH / forced approval / dedupe key `income-idea:<slug>`); every other verdict returns null. `AutonomousMissionRepository.queueOwnerObjective` stores it in the existing `autonomous_objectives` table — no entity, DAO or schema change — and it is excluded from auto-selection because it requires owner approval. `FinanceViewModel.promoteSurplus` and an "Add as mission objective" button (shown only for WORTH_TESTING) expose it.
- Verified: 7 suites / 68 tests / 0 failures (`backups/issue21-income-objective-tests-2.log`), including 6 new tests; main sources compile and Hilt codegen succeeds.
- Unverified: the repository insert/dedupe path itself (no Room or Robolectric test harness exists here), the dashboard display, and any device behaviour — no APK built or installed.

## 2026-11-22 — First Compose UI harness (verified on the JVM)

- Added Robolectric 4.18.1, `androidx.test.ext:junit` for unit tests, the existing Compose BOM plus `ui-test-junit4` as `testImplementation`, and `testOptions.unitTests.isIncludeAndroidResources = true`. No runtime dependency, plugin, AGP or schema change.
- New `SurplusIncomeEvaluatorSectionTest` (1 test) renders the real evaluator, clicks "Assess Opportunity", and asserts by measured `boundsInRoot` that the exact mandatory disclaimer sits above `Verdict: WORTH_TESTING`. **Ran and passed:** 1 test, 0 failures, 10.1 s testcase time, BUILD SUCCESSFUL in 7m (`backups/issue21-compose-ui-harness-2.log`). Finance + autonomy suites re-run under the new `testOptions`: 68 tests, 0 failures.
- Earlier statements in this file that "no Robolectric/Compose harness exists" are superseded by this entry. Still unverified: `FinanceScreen` itself, ViewModel transitions, the promote-to-objective button, and all device rendering.

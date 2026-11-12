# Aura AI integration status — 21 October 2026

Product target: one Aura AI app integrating the T1000 agent engine and useful Aura features.
Working source: C:\Users\shawn\Desktop\T1000-main.
Internal application ID com.aura.ai.debug is retained so debug updates preserve existing data.

## 21 October 2026: reduce English speech fallback delay

- The phone's audio history showed several short system-recognizer sessions before Aura switched to its bundled English Vosk recognizer. The earlier user-reported recognition error 12 is Android's `ERROR_LANGUAGE_NOT_SUPPORTED`.
- English `ERROR_LANGUAGE_NOT_SUPPORTED` and `ERROR_LANGUAGE_UNAVAILABLE` now switch directly to Aura's bundled offline English recognizer. Other language families still use the existing locale fallback because Aura's bundled model only supports English.
- `OfflineSpeechFallbackPolicyTest` and `WakeWordLanguageFallbackTest` passed 9 checks total; `:app:assembleDebug` succeeded. APK SHA-256: `A8D1B21DCB6A56D5CBC6774F889B920EDE2CB59F9FC57D0B3D596D731C951FAE`.
- The full Android unit suite passed after the change: 485 tests across 132 suites, with 0 failures, 0 errors, and 0 skipped.
- Wireless ADB dropped during the long compile. `adb devices` is empty and `adb mdns services` reports no discovered device, so this APK has not been installed and the handset behavior is not yet verified.

## 21 October 2026: phone reconnected and voice checks rerun

- Wireless ADB sees the Honor CRT-NX1. The display was asleep at the lock screen; its already-started `WakeWordService` was running. Android's audio history shows ChatGPT Voice acquired the phone microphone at 14:03:44 SAST and silenced Aura's recording. ChatGPT released the mic at 14:06:53; afterward Aura logged a live recorder and enabled acoustic echo cancellation. I did not unlock the phone or capture audio.
- Focused speech and wake-policy unit tests passed again: 118 tests across 27 suites, with 0 failures and 0 errors. These checks do not prove microphone wake, audible response, follow-up listening, or interruption on the handset.
- The microphone conflict explains why Aura could not hear while ChatGPT Voice was active on the same handset. The acoustic wake/reply/follow-up/interruption check still needs the user to speak while ChatGPT is not using that phone mic. The latest app APK is already installed; no app data was changed in this check.

## 21 October 2026: selecting a local model now activates it

- Root cause found in Settings: tapping an installed PC model only saved its name. The AI provider could remain set to cloud, leaving local chat inactive even though the model row looked selected.
- Selecting an installed model now saves the model, the currently discovered Ollama address, and `OLLAMA` as the active provider in one DataStore edit. The Settings list now tells the user that tapping a model activates local chat.
- The PC and connected phone both fetched `http://192.168.8.16:11434/api/tags`; the phone received HTTP 200 with `qwen3:1.7b` and `qwen3:4b-q4_K_M`. No inference was sent.
- `OllamaSettingsDiscoveryPolicyTest` passed 21 checks and `LocalOllamaSettingsUpdateTest` passed its DataStore persistence check (22 total, zero failures/errors/skips); `:app:assembleDebug` succeeded. APK SHA-256: `A85D6285E5EA1DEBAE0C4BCA67EA43FD28CC6E3FABC9DD79EFFB30A63EBD82F6`.
- Wireless ADB connected to the Honor CRT-NX1 at `192.168.8.17`; the APK was installed over `com.aura.ai.debug` with app data preserved. Aura's in-app model refresh/selection and local inference still need checking.
- Opening Aura restored its opted-in `WakeWordService` as a microphone foreground service. Android audio diagnostics then showed Aura's 16 kHz capture silenced while ChatGPT had a separate active 48 kHz voice session; Aura's ongoing notification reported the conflict. Wake detection and spoken conversation were not tested because Android was withholding audio from Aura.
- Full verification rerun on 21 October: `:app:testDebugUnitTest` passed 480 tests across 132 suites (0 failures, errors, or skips), and `:app:assembleDebug` succeeded. APK hash remains `A85D6285E5EA1DEBAE0C4BCA67EA43FD28CC6E3FABC9DD79EFFB30A63EBD82F6`.
- The 21 October `:app:lintDebug` retry stalled during `lintAnalyzeDebugAndroidTest` for more than six minutes without producing a report; it was canceled. Static analysis for the latest source remains unverified.

## 19 October 2026: database migrations verified on the connected phone

- Added Android instrumented checks for both Room upgrades (version 1 to 3 and version 2 to 3), using disposable database files so Aura's saved app data is untouched.
- Both checks passed on the connected Honor CRT-NX1: version 1 chat history survived and the expected research tables/indexes were present; version 2 research rows survived and `reviewedAt` could be read and written.
- The phone stayed on its lock screen. This verifies SQLite/Room migration behavior, not hands-free audio or conversational behavior.

## 19 October 2026: prevent Aura from interrupting itself

- The barge-in path previously let explicit words such as “stop” and “no, check” override the speech-echo filter. When the recognizer heard Aura say the same words, that could pause Aura's own reply.
- Echo matches now always remain filtered. Unrelated user speech still pauses a reply after stable consecutive partial recognition, and a short stop command still qualifies when it does not match Aura's spoken audio.
- Validation: the two barge-in policy test classes passed (11 checks, zero failures); `:app:assembleDebug` succeeded; the updated APK was installed over the existing package without clearing app data (SHA-256 `7C8B3A5B0A2B0705E10AB60AAB54D1677B46FEBAA3D9A8CD7F4D5A58D05016BB`).
- The phone remained locked after installation, so microphone capture, wake phrase detection, speech playback, and real acoustic interruption are still unverified on-device.

## 19 October 2026: refreshed phone microphone and local Ollama checks

- Wireless ADB sees the Honor CRT-NX1 phone, but it remains at the lock screen. Android currently reports Aura's `RECORD_AUDIO` permission as denied; hands-free cannot start until that permission is restored in Android app settings.
- The repository's `start_phone_ollama.ps1 -CheckOnly` diagnostic reported the PC Wi-Fi IP as `192.168.8.16` and confirmed no Ollama API is accepting connections on port `11434`. It did not start Ollama or change the PC.
- Aura already validates that physical phones must use the PC's Wi-Fi/VPN address or an explicitly established ADB tunnel; it rejects `0.0.0.0` and the emulator-only `10.0.2.2` address. A live model connection remains unverified while Ollama is stopped.

## 19 October 2026: shorten slow local-model fallback

- When local Ollama is the selected route and another configured provider is available, Aura now gives that local attempt at most 15 seconds before switching providers. A local-only setup still receives the full timeout the user configured; hosted attempts with a later backup keep their existing 30-second cap.
- Validation: all four `ProviderChatRouterTest` cases passed, including the new 15-second local cap, preserving the full timeout without a backup, and discarding partial local output before cloud fallback. `:app:assembleDebug` succeeded, and the APK installed over the current package without clearing app data (SHA-256 `41B9E51EB2D6DC63EC64C5D580B3ABFDF42F499ADCB87EE3C62557A30AC6477D`).
- The phone remains locked and Android still reports microphone access denied. Ollama remains stopped, so live provider fallback and voice interaction are not yet verified on-device.

## Integration decisions

| Area | Current implementation | Decision / remaining evidence |
| --- | --- | --- |
| Identity | Aura AI main label, chat and agent identity | Keep T1000 internal class names for compatibility; use the user's chosen “Yo, yo, yo” wake phrase only. |
| Local AI | Configurable Ollama provider and ADB reverse helper | On 21 October the handset reached the PC Ollama server at `192.168.8.16:11434`, listed both Qwen models, and generated a non-empty Qwen3 reply through Aura's production Retrofit client. The phone now selects `OLLAMA` with `qwen3:1.7b`. Chat-screen rendering remains to be checked on an awake phone. |
| Cloud credentials | OpenAI-compatible provider key stored in Android secure storage; provider failures are shown in chat | Keys echoed by a provider in an HTTP error response are redacted before chat history can persist the message. Live provider requests remain user-triggered and were not sent during this check. |
| Calls / SMS / contacts | Registered contact and direct communication tools; Assistant access screen | Keep newer tools. Do not place test calls or send messages without an intended recipient. |
| Explicit agent commands | Clear supported requests route directly to their registered feature tools before AI understanding or planning; chat input and wake-command submission remain available without a model | These commands now run without a configured model and respond from tool results. Dependent steps stop after a failed prerequisite. Open-ended requests still need a configured model. |
| Reminders | Relative timers enqueue persistent Android WorkManager jobs and post Aura notifications; dated reminders still open a Calendar draft | Parser, model-free command dispatch, and argument tests pass. The phone currently grants `POST_NOTIFICATIONS`; live WorkManager delivery is still unverified. Notification-listener access is a separate permission used only to read incoming message previews. |
| Voice | Offline Vosk wake listener for “Yo, yo, yo”; recognized commands use the same model-independent direct feature path as typed requests | The latest Android package check reports `RECORD_AUDIO` denied, and the phone is still locked. Restore microphone permission, unlock, and open Aura before checking the foreground listener. Acoustic wake detection, response speech, and interruption still need a live handset check. Manual English dictation now falls back to bundled Vosk after platform errors, empty results, or a stalled recognition timeout; offline model startup has its own bounded timeout. |
| Memory | Room storage and review UI; ordinary chat now receives memory; explicit teaching now saves locally | Verify the new tests and phone persistence. No claim that this retrains model weights. |
| Skills | Verified outcomes produce skills; failed revisions remain drafts | Existing LearningEngine, retained and inspected. Model verification does not establish correctness for every task. |
| Web learning | Public HTTPS reader, cited inactive skill drafts, bounded persistent research reports, and daily SEO plus human-longevity research goal setup on the first focused, unlocked app open | Reports use the selected model (cloud calls may consume paid credits), run when Android can schedule network work, and remain suggestions for review. Research runs are limited to three active topics, three topics per daily run, two sources per topic, 5,000 extracted characters per source, one configured-model call capped at 90 seconds, and 90-day report retention. Reports enter agent context only after explicit user approval and are marked as dated, untrusted reference material. No automatic skill activation or code execution. |
| GitHub / app building | Registered repository, workflow and built-web-app publishing tools | These do not implement Android self-rewriting or a PC training sandbox. |
| Older Aura Core controls | Authenticated remote CoreService / TaskControl screens in AURAMAIN | Depend on an external server contract. Copying UI/DAO files does not supply that server. Preserve old source until backend integration is implemented. |
| Media / music / trading | Newer screens and tools remain in working base; music organization and exact-duplicate review are local | The music sorter now reads tags without hashing song contents. Exact duplicate scans still hash entire files and require a separate user action; deletion still requires review and confirmation. External provider outcomes remain unverified. |

## Requested growth system: remaining requirements

1. Improve source-quality review before surfacing knowledge for reuse. Reports now include deterministic host-category and publisher-declared metadata cues alongside exact URLs and retrieval times. These are not trust ratings; stronger quality signals and real-source validation remain needed. Model citations are filtered to fetched URLs, and user approval is required before relevant reports enter agent context.
2. Generate current, evidence-backed code improvement proposals against this Android source. The PC-side generator now ranks current app/tests files against a goal and records their hashes, and has a cloud OpenRouter path; a real cloud proposal and full isolated candidate build comparison have not yet been verified.
3. Build/test candidate code in an isolated PC workspace and compare against a baseline. The isolated workspace workflow now exists, but a real changed candidate has not yet been built/tested there.
4. Keep change history and rollback; release only reviewed, passing candidates. Candidate-local Git history, patch hash review, and rollback exist; applying, installing, merging, and deploying still require a separate reviewed release step.
5. Consider separate small-model training experiments only after measuring PC hardware/resources.
6. Configure private remote access to the home PC for use away from home.

Sentience cannot be promised or verified by implementing those features.
This document is a status record, not a declaration that the full app is complete.

## 19 October 2026: daily SEO and longevity research goals

- The first focused, unlocked app launch now seeds two separate daily research topics: BeatKulture SEO and evidence-based human longevity research. Existing or paused topics are respected, and both use the selected model through the bounded research runner.
- The longevity topic prioritizes human clinical results, registered-trial status, and public evidence sources (PubMed, ClinicalTrials.gov, NIH/NIA, WHO, FDA, and Cochrane). It explicitly disallows claims that immortality has been achieved and avoids diagnosis or personal treatment instructions. Redirected source pages are checked against the allowed HTTPS hosts.
- The Research screen explains that reports are evidence summaries rather than medical advice and that selected cloud models may use paid credits. Reports still require user approval before being supplied to chat context.
- Validation: `:app:assembleDebug` succeeded, and the latest debug APK was installed on the connected Honor phone with app data preserved (SHA-256 `F22697AF4280607675335EC12D045BD58B92C53B45F056BD0AA8F60C25F5F499`). After correcting one wording-only assertion in the new tests, the full `:app:testDebugUnitTest` suite passed: 443 tests across 126 suites, with zero failures, errors, or skips.
- The phone is connected over wireless debugging, but Android currently shows the lock screen. In-app model settings, the first-launch goal bootstrap, wake-word audio, and spoken replies could not be verified on-device in this turn.

## 19 October 2026: recover stalled English speech recognition

- Android's speech recognizer could time out without returning an error, causing Aura to end dictation without trying its bundled English recognizer. English dictation now makes one Vosk fallback attempt on platform timeout, as it already did for selected platform errors and empty transcripts.
- Aura now waits until the offline model and microphone listener are actually ready before reporting that offline listening is ready. Offline model loading has a separate 60-second limit, and an offline recognition timeout ends cleanly instead of looping back to the platform recognizer.
- Verified that the APK includes the bundled `vosk-model-small-en-us-0.15` assets. This confirms the offline fallback has its model package available; it does not substitute for a live microphone test.
- Validation: `:app:assembleDebug` succeeded; the focused voice tests passed, then the full `:app:testDebugUnitTest` suite passed against the updated source: 444 tests across 126 suites, zero failures, errors, or skips. Installed the resulting APK on the connected Honor phone with app data preserved (SHA-256 `37377942988956EC848AE7FAAC55698511D72FB26A5A46F43FFBDFFBFC3BC3E9`).
- Live audio remains unverified because the phone is still at the lock screen. The local Ollama server is also stopped; no inference test was attempted.

## 11 October 2026: direct feature dispatch and device verification

- Clear feature commands now bypass model understanding, planning, response synthesis, and verification calls. The selected app tool's actual result is returned directly, which reduces latency and lets supported commands work when no AI model is selected.
- Multi-step direct plans stop after the first failed step, preventing dependent actions such as publishing an app after a failed build.
- Added regression tests for model-free web search, direct reporting of tool failures, and stopping the GitHub publish step after a failed build.
- Removed the chat composer and wake-command model-ready gate so a user can actually reach the model-free feature path. The chat banner now explains that a model is needed for open-ended chat, while supported direct commands still work.
- Added a ViewModel regression test that submits a wake-phrase command with no model selected.
- Removed the background wake service's separate model-ready rejection. It now sends recognized commands to the orchestrator, which can run direct features without a model and returns a model-required failure for open-ended requests.
- Validation: `:app:testDebugUnitTest` and `:app:assembleDebug` succeeded. All 124 unit tests passed (45 suites, 0 failures, 0 errors, 0 skipped).
- Installed the latest debug APK on the connected Honor phone (`CRT-NX1`, package `com.aura.ai.debug`, version `1.0.0`) with app data preserved. Enabled the previously requested wake toggle; the foreground service reached “Listening offline,” and Android reports microphone capture running.
- On-device direct-command smoke check: typed a battery/device-status request in the chat UI. The trace showed a one-step plan, `Read basic phone status`, success, and a returned HONOR CRT-NX1 device result. No startup crash appeared in the Android runtime log.
- Not yet verified on-device: actual acoustic wake-phrase detection and spoken replies, a model-based chat response, and external provider outcomes.

## 11 October 2026: persistent research MVP

- Added Room database version 3 with 1→2 and 2→3 migrations for research goals, sourced reports, and explicit report review state; the migration SQL was checked against Room's generated schema. The connected phone's screen was locked during the update, so runtime migration/data-count verification remains outstanding.
- Added More > Research for adding, pausing, removing, and manually running topics, and reviewing saved reports and source links. Limits are 20 saved topics, 3 active topics, at most 3 topic runs/day, 2 public HTTPS sources/topic, 5,000 characters/source, one selected-model call/run (up to 90 seconds), and 90-day report retention.
- Android WorkManager uses a Hilt worker, waits for network connectivity, and schedules daily background work. Android may defer periodic work based on system conditions; the screen describes it as daily, not at an exact time.
- Research text is treated as untrusted input, and model-generated citations are kept only when they exactly match pages fetched for that report. The feature does not activate skills, update source code, or execute downloaded content.
- Completed reports can be explicitly approved for Aura. Only approved reports relevant to the current request are supplied to ordinary chat and agent understanding; their dates and source links are retained in a prompt section that labels them as untrusted and possibly outdated.
- Added regression tests for HTTPS source selection, host deduplication, search-page rejection, and citation filtering.
- Added deterministic citation-provenance checks: claim citations must match fetched pages; reports count findings citing one or multiple hosts and retain potential disagreements only when they cite at least two fetched hosts. This does not establish that the pages support a claim or that publishers are independent.
- Validation: `:app:testDebugUnitTest` and `:app:assembleDebug` succeeded; 130 unit tests passed across 47 suites (0 failures, 0 errors, 0 skipped). The latest debug APK was installed on the connected Honor phone without uninstalling the app. The phone stayed locked, so screen-level verification and runtime database migration/data-count verification were not completed. Microphone permission remains granted, but the wake-word service is currently stopped after the latest package update; it must be re-enabled from the unlocked app.
- Still outstanding: runtime-check the database migration and Research screen after the phone is unlocked, independently assess source quality, the code proposal/build/rollback pipeline, measured PC training experiments, and private remote access.

## 11 October 2026: isolated PC candidate workflow

- Added `learning-workbench/New-AndroidCandidate.ps1` and its README. It creates a private snapshot and local baseline commit without editing the working project, limits changes to app/unit-test Kotlin or Java source, exports a patch for review, and requires the exact patch SHA-256 before building.
- Verification is designed to run the detached baseline and candidate through the same Android unit-test and debug-APK build, compare test counts/failures and APK hashes, and reject failures or removed tests. Candidate build environment is reduced and uses `--no-daemon`; the workflow does not install, merge, publish, or deploy.
- Smoke-checked candidate snapshot creation, patch export, rejection of a mismatched approval hash before build execution, and rollback to a clean candidate baseline. No candidate application code was executed in that smoke check; full baseline-versus-candidate build verification remains to be run on a reviewed code change.
- Still outstanding: replace stale proposal generation with a current code review flow; run a real reviewed code candidate through baseline/candidate tests and compare results; verify database migration and Research screen after the phone is unlocked; independently assess source quality; measured PC training experiments; and private remote access.

## 11 October 2026: sharing generated creations

- Added a share action to saved image/video cards in More > Creations.
- Shares use Android `FileProvider` content URIs with temporary read permission. The provider is limited to Aura's private `generated_media/` directory, and the share action verifies the canonical file remains directly inside that directory before exposing it.
- Validation: `:app:testDebugUnitTest` and `:app:assembleDebug` succeeded; 130 unit tests passed across 47 suites (0 failures, 0 errors, 0 skipped). Installed the updated debug APK on the connected Honor phone with app data preserved. The share chooser itself cannot be exercised until the phone is unlocked.
- Attempting instrumentation on the live phone failed because the test APK and app had different debug signatures. Android then removed `com.aura.ai.debug`; the debug APK has since been reinstalled, but the previous package database/preferences were not restored. Android's explicit backup restore returned no restore session. The separate `com.aura.ai` installation remains present. User settings/API credentials previously stored in the removed debug package may need to be entered again. Do not run connected instrumentation against this phone until its signing configuration is resolved.
- Launch smoke after reinstall: `MainActivity` started and Room created a new database; no Android runtime crash was reported. This was a fresh database creation, not evidence that the old-data migration works. The phone remains locked and hands-free listening is not verified for the fresh install.

## 11 October 2026: verify demo trading credentials before saving

- The Trading screen now checks new Binance credentials against the signed Spot Demo account endpoint before storing them. Invalid or blank keys are not saved; a previous valid credential pair remains intact if a replacement fails verification.
- The verification call uses the demo API host only, sends the API key in its header, signs the request with the secret, and does not include the secret in the URL or returned error text.
- Added tests for valid demo credentials, rejected credentials, no secret leakage, and blank-input rejection. Validation: `:app:testDebugUnitTest` passed 133 tests across 48 suites (0 failures, 0 errors, 0 skipped); `:app:assembleDebug` succeeded. The latest debug APK was installed after the instrumentation runner removed the earlier debug package, but its prior app data was not restored.

## 11 October 2026: calibrate research evidence wording

- Research reports no longer call cross-host citations “corroboration.” They say when a finding cites one or multiple hosts, identify confidence as model-reported, and explain that citation presence does not verify claim support, source quality, or publisher independence.
- Potential disagreements are now explicitly labeled as model-flagged and ask the reader to review both source pages. This corrects the earlier mismatch where two citations alone were presented as evidence of a real disagreement.
- Updated regression coverage verifies the calibrated wording and still rejects citations to pages that were not fetched. `:app:testDebugUnitTest --tests com.aura.ai.research.ResearchSourcePolicyTest` passed all 4 tests; `:app:assembleDebug` succeeded. This build was not installed to the phone.

## 11 October 2026: cloud-backed current-source proposal generator

- Replaced the proposal generator's local-only Ollama request with OpenRouter's HTTPS chat-completions API. It accepts an account-enabled model ID and a PowerShell environment key; it does not save the key. The endpoint host is restricted to `openrouter.ai`. It cannot read the separate key saved in Aura's Android encrypted settings.
- The generator ranks current Android Kotlin/Java app and unit-test files against the requested goal, redacts common hard-coded key patterns, sends up to 24,000 characters of line-numbered excerpts, and records SHA-256 hashes for source review. It provides a no-network preview of the selected paths and hashes.
- Validation: PowerShell parsed the script and the preview selected current wake-word and speech recognition files with hashes. No cloud proposal request was sent, so model/key interoperability and proposal quality have not been verified.
- The research wording update's APK was installed to `com.aura.ai.debug` with `adb install -r`; its first-install time stayed 10:38 and last-update time advanced to 10:56, confirming this was an update that preserved the current fresh-profile data. The phone remains locked, so the Research screen and share chooser were not exercised.

## 11 October 2026: verify direct Waze and device-security commands

- Added end-to-end orchestrator tests proving “Navigate to N1 City Mall” reaches the Waze tool and “Scan my phone for malware and spyware” reaches the local risk review directly, without calling a configured chat model.
- All 5 `AgentOrchestratorDirectRouteTest` tests passed. Existing behavior opens Waze's supported HTTPS deep link for driving, and the device scan reports local permission/installation-source signals rather than claiming malware detection. These new checks run in JVM tests; live Waze launch and phone inventory remain unverified on the locked device.

## 11 October 2026: GitHub branch comparison flow

- Implemented GitHub's read-only compare-refs request for exact branch, tag, or commit IDs, including behind/ahead and commit counts, changed-file summaries, and bounded patch excerpts. Invalid refs and identical base/head values are rejected before networking; returned patches are labeled untrusted content.
- Added the `github_compare_refs` agent tool, which uses the saved business repository by default, plus direct command routing for requests such as “Compare branch main to branch feature/voice”.
- Validation: full `:app:testDebugUnitTest` passed 142 tests (0 failures, 0 errors, 0 skipped), and `:app:assembleDebug` succeeded. API behavior was tested with mocked GitHub responses; no real GitHub token or remote compare request was used.
- Installed the APK with `adb install -r`; the package first-install time stayed 10:38 and last-update time advanced to 11:34. MainActivity launch showed no Android runtime crash, but the phone remained locked, so the screen and live GitHub call were not verified.

## 11 October 2026: direct GitHub Actions build and deploy commands

- Added model-free routing for clear GitHub project commands such as “Build and deploy my GitHub project on branch release/1.2”. The route passes the requested build/deploy/test intents and optional branch to the existing tool, which finds a unique matching workflow in the saved business repository.
- Kept app-builder publishing separate: requests to build a tracker/app and publish it to GitHub continue through the generated-app pull-request flow rather than dispatching the repository's Actions workflow.
- Validation: `GitHubWorkflowCommandRouterTest` and `AgentOrchestratorDirectRouteTest` passed together (10 tests, 0 failures). `:app:assembleDebug` succeeded. No GitHub workflow was dispatched because no repo credentials were used in this verification.
- Installed the debug APK to `com.aura.ai.debug` with `adb install -r`; first-install time remained 10:38 and last-update time advanced to 11:56, confirming the app data was preserved. The phone is locked, so the updated screen and an actual workflow run remain unverified.

## 11 October 2026: expose wake microphone permission state

- The connected Honor phone is currently asleep and Android reports `RECORD_AUDIO: ignore` for `com.aura.ai.debug`; no `WakeWordService` is running. This confirms the immediate reason hands-free listening cannot work on this install.
- Settings now refreshes microphone permission state on resume. If the wake toggle is enabled while permission is denied, the screen explains that Android is blocking listening and provides a button to open Aura's Android app settings. After access is granted, returning to Aura refreshes the permission state.
- Validation: `:app:testDebugUnitTest --tests com.aura.ai.voice.WakeWordStartupTest` and `:app:assembleDebug` succeeded. Installed the APK with `adb install -r`; first-install time stayed 10:38 and last-update time advanced to 12:07, so app data remained in place.
- Still requires the phone owner to unlock the phone and grant microphone access. The app screen and actual acoustic wake command have not been tested on-device.

## 11 October 2026: avoid full-file hashing during music sorting

- `organizeByGenre()` now reads only embedded genre metadata before moving files; it no longer runs the duplicate scanner first. The Music Library screen no longer immediately rescans and re-hashes the full library after sorting. Exact duplicate discovery remains a separate explicit action, and deletion still requires review and confirmation.
- The operation reports moved, already-sorted, and failed file counts, and reports when it reaches the 3,000-file scan limit.
- Validation: `:app:testDebugUnitTest --tests com.aura.ai.music.DuplicateRemovalPolicyTest --tests com.aura.ai.agent.AgentOrchestratorDirectRouteTest` passed all 11 selected tests (0 failures/errors), and `:app:assembleDebug` succeeded. Added a model-free agent regression covering separate genre-sort and duplicate-scan commands. Installed the APK with app data preserved; first-install time remained 10:38 and last-update time advanced to 12:18.
- The live music folder was not available for an on-device move or duplicate-removal check.

## 11 October 2026: research source review cues

- The public webpage reader now extracts a bounded page title, publisher-declared author/date metadata, and the HTTP `Last-Modified` header when present. These fields are explicitly untrusted and carried into the saved research source records; older saved source records still decode with missing metadata.
- Added deterministic review cues for a small configured official-documentation/research-host list, government-domain signals, academic-domain signals, and unclassified hosts. Reports state that these signals are not a trust or accuracy rating and that publisher metadata can be absent or incorrect. Reports still require user approval before reuse by Aura.
- Research model prompts now bracket the complete source record (including title and publisher metadata) as untrusted input, closing the earlier gap where search-result titles appeared outside that boundary.
- Validation: metadata parser, source-quality evaluator, and research citation/serialization suites passed 9 tests (0 failures/errors); `:app:assembleDebug` succeeded. Installed the APK with app data preserved; first-install time stayed 10:38 and last-update time advanced to 12:40.
- Still unverified: live fetched-page metadata extraction and whether these limited cues help users judge real source quality. They do not establish publisher identity, claim support, source independence, or accuracy.

## 11 October 2026: direct exact-pull-request merge command

- Added a deterministic agent route for explicit commands such as “Merge PR #27”. A missing number produces a request for the exact PR number; an explicitly supplied repository is parsed, while omitted owner/repository values default to the saved business repository in Settings.
- The merge tool still delegates to GitHub's guarded implementation: it requires an open PR that GitHub confirms is mergeable and pins the merge to the reviewed head SHA. The agent prompt also forbids guessing PR numbers or repositories.
- Validation: `GitHubMergeCommandRouterTest`, `AgentOrchestratorDirectRouteTest`, `MergeGitHubPullRequestToolTest`, and `GitHubWorkflowCommandRouterTest` passed all 16 selected tests (0 failures/errors); `:app:assembleDebug` succeeded. The APK was installed with the app profile preserved; first-install time stayed 10:38 and last-update time advanced to 12:58.
- No live GitHub merge was attempted. Token permissions, an actual repository/PR state, and a successful remote merge remain unverified.

## 11 October 2026: Android candidate verification guard hardening

- Candidate source validation now rejects traversal segments, paths that resolve outside the isolated candidate, and reparse points in any existing component of an allowed source path.
- Candidate verification re-exports and checks the approved patch hash after both the baseline and candidate builds, preventing source edits during verification from being accepted under the original approval.
- Validation: PowerShell AST parse succeeded. A temporary isolated candidate patch was prepared; verification with an intentionally incorrect SHA-256 stopped with the exact-hash requirement before creating the baseline build worktree. No Android build was started for this smoke check.
- A real baseline-versus-candidate build remains outstanding; it runs two Android build/test passes and needs a reviewed, meaningful candidate change before it is worth the machine load.

## 11 October 2026: wake listener permission recovery

- The connected Honor phone is currently reachable over ADB, but Android reports `RECORD_AUDIO` denied (`granted=false`, app-op `ignore`). This is the current device state; hands-free listening cannot work until microphone access is granted in Android.
- `WakeWordService` now checks microphone permission before loading or starting offline recognition. If Android restores the sticky service after permission was revoked, Aura stops the service instead of retrying the microphone indefinitely and keeps the user's wake-listening preference available for recovery after permission is restored.
- Validation: targeted voice tests passed (13 tests, 0 failures/errors/skips) and `:app:assembleDebug` succeeded.
- `adb install -r` initially failed because the build used a different signing certificate. A later audit found the matching workspace-local debug key and fixed the debug signing configuration; see “recover phone-compatible debug signing.” Screen-level behavior remains unverified while the phone is disconnected.

## 11 October 2026: resilient demo market stream

- The demo trading repository uses Binance Spot Demo REST endpoints for account and order operations and the Binance Spot Demo WebSocket stream for live demo prices. It has no production order endpoint configured; this matches Binance's published Spot Demo endpoint list: https://github.com/binance/binance-spot-api-docs/blob/master/demo-mode/general-info.md.
- The trading screen now reconnects after network/server stream failures with a delay growing from 1 to 30 seconds. Permanent HTTP client errors remain visible instead of retrying forever; HTTP 429 remains retryable.
- Validation: reconnect policy, demo credentials, account parsing, and position calculation tests passed (12 tests, 0 failures/errors/skips); `:app:assembleDebug` succeeded.
- No live or demo order was submitted. External Binance credentials and on-device stream behavior remain unverified; the new APK could not update the connected phone because its signing certificate differs from the installed app.

## 11 October 2026: cloud chat timeout and cancellation handling

- Compatible cloud chat now cancels its active OkHttp call when the collecting coroutine is cancelled, including during a blocked stream read. This prevents a stopped chat request from occupying the network client until its configured timeout.
- OkHttp socket/call timeout exceptions are reported through Aura's typed timeout result rather than as a generic connection error; timeout wording is provider-neutral for both local and cloud models.
- Validation: `CloudChatRepositoryTest` passed 4 tests (including direct coverage that coroutine cancellation cancels the OkHttp call); `CloudChatStreamParserTest` passed 3 tests in the preceding run. Both runs had 0 failures/errors/skips, and `:app:assembleDebug` succeeded after the cancellation regression was added.
- No live provider request was made. The APK was not installed on the phone at that time because of the signing-key mismatch; the key mismatch is resolved in a later entry, but the phone is currently offline from ADB.

## 11 October 2026: Windows and Android browser companion

- Replaced the root Next.js placeholder with a responsive Aura web companion for Windows and Android browsers. It can stream cloud chat from OpenRouter using a key entered in Settings; the key stays in the current tab session and chat history is not persisted.
- Added PWA manifest, Aura app icon, and service worker shell fallback so HTTPS-hosted builds can be installed through supported desktop/mobile browsers. Local HTTP development remains available on the PC; phone-to-PC local testing requires both devices on the same Wi-Fi.
- The web companion explicitly indicates that Android phone permissions, calls, SMS, GPS, voice wake, local music, saved memory, and registered agent tools are not connected to its browser chat. Those continue to run in the native Android app until a shared authenticated service is built.
- Validation: `pnpm install --frozen-lockfile` completed. `pnpm build` succeeded after granting Next.js its required worker process permission; the route is statically prerendered. `tsc --noEmit` also passed. Music scan summary and duplicate-removal policy tests passed (5 tests, 0 failures/errors) and the Android debug APK assembled successfully during the preceding change.
- Not yet done: deploy the web companion to a trusted HTTPS host, exercise a real OpenRouter request in Windows and Android browsers, add offline-safe/versioned asset caching, or bridge browser chat to Android agent tools. The first browser production build took about 5 minutes on this PC.

## 11 October 2026: recover phone-compatible debug signing

- The local workspace contains `.android-aura-userhome/debug.keystore`; its SHA-1 fingerprint matches the debug APK currently installed on the Honor phone (`e62249cc7dc55cda3de33e37580968e53499f1c2`). The previously generated APK used a different user-level debug key, which caused `adb install -r` to reject updates.
- Android debug builds now use this workspace-local key when present, with the ordinary Android Gradle debug key as a fallback for clean checkouts. The keystore and lock file are excluded by `.gitignore`.
- When the user returns from Android app settings after restoring microphone access, Aura now resumes an already-enabled wake listener. Added a permission-transition policy and regression coverage.
- Validation: `WakeWordPermissionRecoveryTest`, `WakeWordStartupTest`, and `WakeWordRetryPolicyTest` passed (6 tests, 0 failures/errors); `:app:assembleDebug` succeeded; `apksigner` confirmed the output fingerprint matches the installed package certificate.
- The phone's wireless ADB connection disappeared before `adb install -r`; its mDNS entry is still advertised but refuses the connection. The existing app and its data were not changed. Microphone permission remains denied, and acoustic wake behavior remains unverified on-device.

## 11 October 2026: stop an in-flight agent response

- Added a visible Stop response control while chat is busy. The chat ViewModel cancels the active agent flow and leaves a clear stopped state; if partial text was already streamed, it is kept and marked stopped. The message also explains that any completed tool actions are not rolled back.
- Interrupted assistant text is saved to Room even when the request coroutine is cancelled, so a stopped partial response survives leaving and reopening chat.
- Microphone input is disabled while a request is in progress, preventing a recognized new utterance from being silently dropped by the busy guard.
- `AgentOrchestrator.executeStep()` now rethrows coroutine cancellation instead of converting it into an ordinary tool failure. This prevents a cancelled agent run from continuing into dependent work such as publishing after a build step.
- Validation: `ChatViewModelTest` and `AgentOrchestratorDirectRouteTest` passed (12 tests, 0 failures/errors) for cancellation and dependent-step stopping. After adding Room persistence for interrupted responses, `ChatViewModelTest` passed again (2 tests, 0 failures/errors), and `:app:assembleDebug` remained successful/up-to-date. `apksigner` confirmed the APK certificate still matches the installed app.
- The connected-phone check still shows no ADB device. Stop behavior is verified by unit tests; on-screen behavior and cancellation of a live network request remain unverified on the phone.

## 11 October 2026: wake listener recovery audit

- Reviewed the current foreground wake service, settings permission flow, and startup path. The service checks microphone permission before loading Vosk, uses bounded retry backoff after recoverable failures, and discards an unfinished wake phrase after a recognition error.
- Updated the shared recognizer restart path to clear a pending two-utterance wake phrase even when a restart comes from a startup failure or another non-listener error. Added regression coverage so background speech after a restart cannot be treated as a command without a fresh wake phrase.
- Validation: `WakePhraseSessionTest`, `WakeWordRetryPolicyTest`, and `WakeWordStartupTest` passed (7 tests, 0 failures/errors). `:app:assembleDebug` succeeded and produced the current debug APK.
- Current device check: `adb devices -l` and `adb mdns services` both returned no devices/services. The APK could not be installed or tested acoustically this turn. Restore the phone's Wireless debugging connection to verify the hands-free flow end to end.

## 11 October 2026: full Android unit-test audit

- Ran the complete `:app:testDebugUnitTest` suite against the integrated Android source after the wake-listener restart change.
- Validation: 169 tests across 58 suites passed (0 failures, 0 errors, 0 skipped). The debug APK was built successfully in the preceding verification run.
- `adb devices -l` still reports no connected phone, so microphone behavior, provider-backed chat, and other Android runtime flows remain unverified on the device.

## 11 October 2026: open web sources from chat

- Assistant chat bubbles now render valid HTTPS URLs as semantic, tappable links so users can open public search results and citations directly from Aura. URL punctuation stays outside the link, and malformed or non-HTTPS strings are not made clickable.
- Added local coverage for source-link ranges and unsafe/malformed URL rejection.
- Validation: focused `ChatMessageLinksTest` passed (2 tests); `:app:assembleDebug` succeeded; the complete Android unit suite passed (171 tests across 59 suites, 0 failures/errors/skips).
- The current debug APK was rebuilt. The phone is not connected to ADB, so opening a source from the Android chat still needs device verification.

## 11 October 2026: persist provider and agent failures in chat

- Assistant failure responses are now saved in Room with a small error marker in the existing trace column. Reopened chats retain the error styling, and failed assistant turns are excluded from future model context.
- Added a regression flow that produces a provider timeout, recreates the chat ViewModel against the same message store, and confirms the failed response remains visible without being sent as prior assistant context.
- Validation: `ChatViewModelTest` passed (3 tests); the debug APK assembled; the complete Android unit suite passed (172 tests across 59 suites, 0 failures/errors/skips).
- The current device check still shows no ADB devices; persistence behavior is verified with the local Room DAO contract fake, not a live phone database.

## 11 October 2026: retry failed chat requests

- Failed assistant responses now show a Retry response button. Retrying reuses the original user request, preserves the previous failed attempt, and does not insert a duplicate user message.
- Retry history includes earlier successful conversation turns but excludes the failed assistant response. A successful retry is persisted as a new assistant message.
- Validation: the ViewModel regression test confirmed a timeout persists across reopen, retry succeeds without duplicating the prompt, and the error is not included in model history. The debug APK assembled; the complete Android unit suite passed (172 tests across 59 suites, 0 failures/errors/skips).
- Wireless ADB advertises the Honor phone at `192.168.8.6:35409`, but connecting is actively refused. No phone installation or UI verification was possible.

## 11 October 2026: minified Android release package

- The minified `:app:assembleRelease` variant completed successfully, including the release lint-vital gate.
- Output: `app/build/outputs/apk/release/app-release-unsigned.apk` (84,502,783 bytes), compared with the 104,980,825-byte debug APK. This release artifact is unsigned and is not installable as a normal production update until a release signing key is configured.
- Release verification took 28 minutes 50 seconds on this PC. The debug variant remains the practical development/install path; the release package is available for a later signed release workflow.

## 11 October 2026: Android API 36 target and Codemagic App Bundle path

- The app now targets Android API 36 and compiles against API 37.0. Codemagic installs the API 37.0 platform/build tools explicitly, calls the Gradle wrapper from the repository root, and builds a versioned release App Bundle for Google Play.
- Codemagic references the Android signing identity `aura-t1000-release`. Gradle wires Codemagic's `CM_*` signing variables to release builds and fails early if a CI release task has no signing identity. The release version code/name can be supplied with Gradle project properties; the workflow increments the latest Google Play build number when available.
- Validation: `:app:assembleDebug` succeeded; `:app:bundleRelease` succeeded in 36 minutes 13 seconds. The AAB is 60,598,699 bytes, contains the merged manifest targeting API 36, and is unsigned locally as expected when Codemagic signing credentials are absent. The release lint-vital checks passed.
- Codemagic publishing is not yet verified. The keystore must be uploaded in Codemagic with reference `aura-t1000-release`, and the Google Play service-account group must be configured there. The phone is not connected through ADB, so device behavior remains unverified.

## 11 October 2026: workspace and Android runtime readiness recheck

- Current Android unit-test reports contain 172 tests across 59 suites, with 0 failures, errors, or skips (latest report timestamp: 15:36 local time). The API 36/37 Gradle changes after that report were verified with debug and release builds; app source and test source were unchanged.
- ADB currently reports no connected or discovered devices, and this SDK has no configured Android Virtual Device. A live Android launch or permission-flow check remains outstanding.
- The intended project directory has no `.git` metadata; Git resolves to `C:/Users/shawn`, with no configured remotes. Do not stage, commit, or push from that parent directory. The repository URL/account is needed before wiring the Copilot instructions into the user's GitHub project.

## 11 October 2026: Windows companion production build

- Added a project `typecheck` script and made Codemagic run it before the web build. Removed the web workflow's ignored lint failure and duplicate `pnpm build` step.
- Limited Next.js page-generation workers to one worker thread to avoid this Windows process sandbox's `spawn EPERM`. Type checking remains enabled by default; the sandbox-only build override is explicit and the independent type check must pass first.
- Validation: `pnpm typecheck` passed, and `pnpm build` with the sandbox-only type-check override completed successfully. Next.js compiled the app and prerendered `/` and `/_not-found`. The default child-process type-check path and Codemagic/Vercel publishing still need a normal CI run.

## 11 October 2026: duplicate scan results in the agent

- The duplicate scan result returned by the agent now uses the same summary as the Music Library screen. It reports exact duplicate group and extra-copy counts, unreadable files, and the 3,000-file cap so the agent does not imply an incomplete scan was complete.
- Validation: `:app:testDebugUnitTest --tests com.aura.ai.music.MusicScanSummaryTest` passed (2 tests); Gradle compiled the updated main and test Kotlin sources. The run took 24m58s because the normal Gradle/Kotlin cache locations are outside the writable workspace; an isolated local Gradle home and in-process fallback were used.
- A follow-up `:app:assembleDebug` reached `:app:mergeProjectDexDebug` but was stopped before completion when Java memory use approached 2 GB. Do not treat this attempt as a successful APK build. A previous debug APK build is recorded above; the phone still is not connected for live device verification.

## 11 October 2026: resume hands-free listening after reboot

- When wake listening was enabled before a reboot, Aura now posts a silent tap-to-resume notification after Android finishes booting, provided notifications are enabled. Tapping opens Aura; the existing visible-activity flow starts the microphone foreground service. If microphone permission was revoked, the notification says to restore it.
- The receiver does not start microphone capture from `BOOT_COMPLETED`: Android forbids apps targeting API 34+ from starting a microphone foreground service from that broadcast. See [Android foreground-service restrictions](https://developer.android.com/develop/background-work/services/fgs/service-types#microphone).
- Updated the wake setting disclosure: wake-phrase detection is on-device, the spoken request may go to the selected AI provider, and Aura must be opened once after restart.
- Validation: `:app:testDebugUnitTest --tests com.aura.ai.voice.WakeWordBootPolicyTest` passed; all changed Android Kotlin sources compiled; the merged debug manifest contains the non-exported boot receiver. `:app:assembleDebug` and reboot/notification behavior were not run. ADB currently reports no connected device.

## 11 October 2026: keep wake-triggered failures out of model history

- Wake-triggered assistant turns now persist provider/tool failures with the same structured error marker used by chat, so reopening chat can distinguish a failed attempt from a normal answer. Wake-command context also filters prior failed assistant messages, while keeping successful user/assistant turns.
- Moved the shared failed-message/context policy into `MessageContextPolicy` and reused it from both `ChatViewModel` and `WakeWordService`. Added focused coverage for failed, successful, user, and tool messages.
- Validation: the focused `MessageContextPolicyTest` and `WakeWordBootPolicyTest` passed (3 tests). The full Android unit suite then passed 175 tests across 61 suites (0 failures/errors/skips). `:app:assembleDebug --max-workers=1` succeeded in 5m14s; `apksigner` verified the v2 signature and its SHA-1 `e62249cc7dc55cda3de33e37580968e53499f1c2` matches the workspace debug key previously confirmed against the installed phone package. `aapt` confirmed the packaged manifest targets API 36 and includes `WakeWordBootReceiver` with `BOOT_COMPLETED`.
- The APK at `app/build/outputs/apk/debug/app-debug.apk` is 105,072,513 bytes. ADB still reports no connected phone, so installation, reboot notification delivery, and live wake/provider behavior were not tested.

## 11 October 2026: prevent ambiguous Gmail send parsing

- Tightened the deterministic Gmail send-command parser so it splits subject and body only on explicit `body:` or `message:` labels. This prevents ordinary words inside a subject or message from being mistaken for field boundaries.
- Added focused regression coverage for a subject containing the word “body”, message text containing “message”, and incomplete unlabeled commands.
- Validation: `:app:testDebugUnitTest --tests com.aura.ai.agent.GmailSendCommandRouterTest` passed; `:app:assembleDebug --max-workers=1` succeeded in 1m41s. `apksigner` verified the APK v2 signature and the SHA-1 fingerprint matches the workspace debug signing key. The resulting debug APK is 105,249,440 bytes. ADB reports no connected phone, so Gmail OAuth/send behavior could not be tested on device.

## 11 October 2026: extend the local Android app-risk review

- The installed-app review now includes packages with enabled notification-listener access as a signal to check, alongside accessibility, device-admin, sensitive permissions, and installer source. It states how many non-system apps were inspected, how many system apps were excluded, and whether the accessibility, notification-listener, or device-admin checks were unavailable.
- The report continues to distinguish review signals from confirmed malware and says that system apps and app code are not scanned and that T1000 does not block or remove apps.
- Validation: `:app:testDebugUnitTest` targeted at `InstalledAppRiskPolicyTest`, `AndroidSecurityCommandRouterTest`, and `AgentOrchestratorDirectRouteTest` passed; `:app:assembleDebug --max-workers=1` succeeded in 2m42s. `apksigner` verified the APK v2 signature; SHA-1 `e62249cc7dc55cda3de33e37580968e53499f1c2` matches the workspace debug signing key. The debug APK is 105,249,472 bytes. ADB reports no connected phone, so the scan could not be exercised against the live device inventory.

## 11 October 2026: use Android's SMS segmentation

- SMS sending now asks Android's `SmsManager.divideMessage()` to split the text according to the device's SMS encoding and segment limits, then dispatches one part or the ordered multipart message. It no longer guesses from raw string length, which was incorrect for Unicode and other non-GSM text.
- Validation: `:app:testDebugUnitTest --tests com.aura.ai.agent.tool.SmsMessageDispatchPolicyTest` passed (3 tests); `:app:assembleDebug --max-workers=1` succeeded in 2m27s. `apksigner` verified the APK v2 signature and the SHA-1 matches the workspace debug signing key. The APK is 105,249,472 bytes. ADB still reports no connected phone, so SMS submission was not tested on-device.
- Added direct-route integration coverage for calls and texts to saved contacts and explicit phone numbers, with no selected model. `:app:testDebugUnitTest --tests com.aura.ai.agent.AgentOrchestratorDirectRouteTest` passed in 3m17s; this test-only change does not alter the APK.
- Full regression validation: `:app:testDebugUnitTest` passed 186 tests across 63 suites with 0 failures, errors, or skips in 1m10s.

## 11 October 2026: cancel timed-out Ollama chat streams

- Changed the streaming Retrofit endpoint to return a cancellable `Call<ResponseBody>` and execute it under the configured coroutine timeout. Timeout and user cancellation now cancel the underlying HTTP call, which closes a blocked socket read instead of leaving a timed-out generation running in the background.
- Socket-close IO exceptions are checked against the timed request context so an expired request remains a timeout error instead of being mislabeled as an unreachable host. Normal Ollama NDJSON streaming and HTTP error mapping are preserved.
- Validation: focused `OllamaRepositoryCancellationTest` passed (3 tests), covering timeout cancellation, Stop cancellation, and parsing streamed NDJSON. The full Android unit suite passed (189 tests across 64 suites, 0 failures/errors/skips); `:app:assembleDebug` succeeded. Current debug APK: `app/build/outputs/apk/debug/app-debug.apk` (105,249,472 bytes).
- A phone-level request test was not possible in this run; a device must be connected through ADB to verify the installed app against the user's Ollama host.

## 11 October 2026: avoid false duplicate-scan routing

- The one-command agent previously routed phrases such as “find music for my gym playlist” into the duplicate scanner because any mention of music, songs, or tracks satisfied the duplicate-scan route. It now requires an explicit “duplicate” or “duplicates” request before scanning.
- Validation: `AgentOrchestratorDirectRouteTest` passed, including the new negative case and the existing positive music-organization/duplicate-scan case. The full Android unit suite passed (190 tests across 64 suites, 0 failures/errors/skips), and `:app:assembleDebug` succeeded. Current debug APK: `app/build/outputs/apk/debug/app-debug.apk` (105,249,463 bytes).
- The device is not connected through ADB, so this router change is verified in the app logic and build, not in a phone UI session.

## 11 October 2026: open T1000 screens from Agent commands

- Added explicit internal navigation commands such as “Open T1000 Settings”, “Go to the Trading screen”, and “Take me to Music Library”. They now navigate to a fixed set of T1000 destinations from the Agent screen, without needing an AI model or enabling autonomous tool access.
- Unrecognized `open`/`launch` app names still continue to the installed-app routing path; GPS destinations do not match internal-screen commands. The ViewModel forwards navigation requests to the Compose navigation graph and the app reports the destination it opened.
- Validation: `InternalScreenCommandRouterTest`, `AgentOrchestratorDirectRouteTest`, and `ChatViewModelTest` passed as part of the full Android unit suite (194 tests across 65 suites, 0 failures/errors/skips). `:app:assembleDebug` succeeded. Current debug APK: `app/build/outputs/apk/debug/app-debug.apk` (105,072,513 bytes).
- Phone UI navigation was not exercised because no ADB device is connected.

## 11 October 2026: remove exact duplicate music from Agent

- Added a dedicated `remove_duplicates` action for explicit Agent commands such as “Remove duplicate songs from my music”. Scan-only commands continue to use `scan_duplicates` and never delete. Removal is scoped to the SAF-granted music folder, hashes the files again immediately before deleting extra copies, rescans afterward, and reports removed/skipped/remaining counts plus scan-limit and unreadable-file caveats.
- Music commands are routed before Android installed-app removal commands, so “remove duplicate songs” cannot be mistaken for “remove an app”. Music sorting and duplicate scan requests continue to route to their original actions.
- Validation: `MusicLibraryCommandRouterTest`, `ManageMusicLibraryToolTest`, and `AgentOrchestratorDirectRouteTest` passed; the full Android unit suite passed (201 tests across 67 suites, 0 failures/errors/skips). `:app:assembleDebug` succeeded. Current debug APK: `app/build/outputs/apk/debug/app-debug.apk` (105,252,526 bytes).
- Actual file deletion and metadata permission behavior were verified through pure/tool tests and APK build, not against a connected phone or real SAF provider.

## 11 October 2026: harden image/video generation requests

- Image and video generation now propagate coroutine cancellation instead of converting it into an ordinary failure. OkHttp calls are cancelled when the coroutine is cancelled, and the cancellation hook remains active until each response body has been fully read and closed, including large video downloads.
- All provider responses are closed on success and failure. Provider payloads and saved metadata use the existing Kotlin JSON serializer rather than Android-only `org.json`, making the repository testable on the JVM. The image flow now accepts PNG, JPEG, and WebP and reports unsupported media types clearly instead of mislabeling them as PNG.
- Validation: `OpenRouterMediaRepositoryTest` passed (3 tests: raster image save, unsupported vector rejection, and in-flight HTTP cancellation). In the same Gradle run, `:app:assembleDebug` succeeded. Current debug APK: `app/build/outputs/apk/debug/app-debug.apk` (105,256,161 bytes). No API key or connected phone was available, so generation against OpenRouter and phone UI behavior were not exercised live.

## 11 October 2026: install and inspect Android debug build

- Installed the current debug APK as an in-place update on the wireless-connected Huawei CRT-NX1 (`com.aura.ai.debug`); Android reported `Success`. The installed package reports target SDK 36 and version 1.0.0. The app process launched and no `FATAL EXCEPTION` or `AndroidRuntime` startup crash appeared in the inspected log window.
- The phone display was asleep during inspection, and Android reported no running `WakeWordService`; therefore the wake listener could not be verified live in this session. The screen was not unlocked and no microphone permission or wake-word setting was changed remotely.

## 11 October 2026: route navigation directly to Waze when installed

- Android's intent query on the connected Huawei showed both Waze and Chrome can handle the Waze HTTPS destination link, allowing the default resolver/browser to divert a route. The navigation tool now targets the Waze package directly when available and falls back to the HTTPS deep link if the app is absent. Its tool schema now says Waze supports driving only.
- Validation: `WazeNavigationLinkTest` passed (2 tests), checking query-safe destination encoding, navigation parameters, and Waze package. `:app:assembleDebug` succeeded; current APK: `app/build/outputs/apk/debug/app-debug.apk` (105,256,161 bytes). The updated APK installed successfully on the connected phone. Android lists `com.waze/.FreeMapAppActivity` as a handler for the requested route URL. I did not start a route; the phone display remains asleep.
- Follow-up device check: the regular `com.aura.ai` package has microphone permission granted; the updated `com.aura.ai.debug` package has microphone and notification permission denied. Android showed no running `WakeWordService` for either package. I did not grant permissions or start microphone listening.

## 12 October 2026: verify saved cloud model from Settings

- Added an explicit “Test saved cloud setup” action under the OpenAI-compatible provider settings. It sends a short prompt only after the user taps the button, caps the response at 8 tokens, uses a 45-second maximum timeout, and reports a provider response or the returned error. The UI discloses that provider usage charges may apply.
- The normal four-argument chat API remains unchanged; the capped request is a separate repository method so existing agent tool routes keep their original contract.
- Validation: the full Android unit suite passed (207 tests across 69 suites, 0 failures/errors/skips); `:app:assembleDebug` succeeded. The debug APK is 105,257,162 bytes and installed successfully as an in-place update to `com.aura.ai.debug` on the connected Huawei phone.
- The saved-cloud probe was not sent. On-device `appops` still reports microphone and notification access as `ignore`; no permission was changed and the phone UI was not opened.

## 12 October 2026: protect local data when a migration is missing

- Removed Room's destructive migration fallback, which could silently delete the entire local database when no migration path existed. The supported 1→2 and 2→3 research migrations remain registered; an unsupported version now surfaces a migration error instead of erasing chat, memory, skills, and task history.
- Added unit coverage that captures the SQL submitted by both migration steps and checks the research tables, indexes, foreign key, and review timestamp column.
- Validation: the complete Android unit suite passed (209 tests across 70 suites, 0 failures/errors/skips), and `:app:assembleDebug` succeeded. The 105,257,206-byte APK installed as an in-place update; Android kept the original first-install time and updated the package at 00:24 on 12 October. Microphone and notification app-ops remain `ignore`.
- I did not open the app, so Room did not run a migration on the phone; device-level preservation remains to be confirmed on the next user-opened launch.

## 11 October 2026: full Android unit-test audit

- Ran the complete `:app:testDebugUnitTest` suite after the Waze routing and media request changes. The generated reports contain 206 tests across 69 suites, with 0 failures, errors, or skips.
- The current Waze debug APK had already assembled and installed successfully before this test-only audit. Wake-word acoustic behavior remains unverified because the debug package's microphone permission is denied and no wake service is running; the app must be opened and permission granted on the phone to continue that check.

## 12 October 2026: exclude stored credentials from Android backup

- Added Android cloud-backup, device-transfer, and legacy full-backup rules excluding `t1000_secure_prefs.xml`, which contains device-bound encrypted API and account credentials. Other app data remains eligible for the existing Android backup behavior.
- Validation: `:app:assembleDebug` succeeded in 9m46s. Inspected the packaged manifest and both compiled XML rules with Android `aapt`; all three references point to the exact `sharedpref` file exclusion. The 105,819,788-byte debug APK installed successfully with `adb install -r` on the connected Huawei phone.
- The app was not opened, and backup/restore was not run on-device. Microphone and notification app-ops still report `ignore`; wake-word runtime behavior remains unverified.

## 12 October 2026: default to cloud setup for the Agent

- Fresh or unset provider settings now select the OpenAI-compatible cloud path and prefill OpenRouter's API base URL; Ollama remains available through an explicit provider choice. The user still supplies the exact provider model ID and API key. The Settings copy explains the OpenRouter setup.
- When open-ended chat has no ready provider, the Agent screen now shows a direct button to AI Settings. This is separate from transient microphone and speech-recognition banners, and supported model-free feature commands remain available.
- Validation: the default-settings regression test passed as part of the full Android suite (210 tests across 71 suites, 0 failures/errors/skips). `ChatViewModelTest` passed (4 tests, 0 failures/errors/skips), and `:app:assembleDebug` succeeded in 13m03s. The 105,819,788-byte APK installed successfully on the connected Huawei; first-install time remained unchanged. The app was not opened and no provider request was sent. Android still reports microphone access as `ignore`.

## 12 October 2026: browse compatible cloud models in Settings

- Added an on-demand model catalog picker in AI Settings. It uses the provider URL and either the unsaved key currently entered in the form or the saved encrypted key, lists model names and exact IDs, and lets the user search and select an ID. This is a GET catalog request only; selecting a model does not generate a chat response. Providers without a model-list endpoint can still use a manually entered ID. OpenRouter's documented endpoint is [GET /api/v1/models](https://openrouter.ai/docs/api/api-reference/models/get-models).
- Requests require HTTPS, use a 30-second default call timeout (bounded to 5–60 seconds), cancel the underlying OkHttp call when the screen request is cancelled, and return short status-specific auth/URL errors without displaying a response body.
- Validation: all 10 focused `CloudChatRepositoryTest` and `CloudModelCatalogParserTest` tests passed (0 failures/errors/skips), covering model parsing, exact IDs/names, the bearer header, base URL version handling, and call cancellation. `:app:assembleDebug` succeeded in 12m17s. The 105,819,788-byte APK installed successfully on the connected Huawei; first-install time remained unchanged. The live provider catalog was not requested and the app was not opened. Android still reports microphone access as `ignore`.

## 12 October 2026: offline fallback for manual English dictation

- Manual microphone input still prefers Android's speech provider, but now switches to the bundled Vosk English model after Android reports an unsupported/unavailable language (including error 12 after the locale fallbacks) or a network failure. If the platform recognizer is absent, English devices can start directly with Vosk. Other languages continue using the platform recognizer and are not advertised as offline-supported.
- Offline model loading and audio capture are scoped to the microphone flow; canceling or completing the flow shuts down the Vosk service, recognizer, and model. Chat remains unchanged: a final transcript is submitted as the user's request, and stopping capture cancels recognition.
- Validation: 7 focused voice-policy/language tests passed (0 failures/errors/skips); `:app:assembleDebug` succeeded in 12m13s; the debug APK installed successfully on the connected Huawei and retained its original first-install time. The phone still reports `RECORD_AUDIO: ignore`, so the actual platform-error-to-Vosk fallback and live transcription could not be exercised.

## 12 October 2026: schedule local Aura reminders

- Replaced the Clock handoff for relative timers with a persistent WorkManager job that posts a local Aura notification. Clear commands such as “remind me in 10 minutes to call Shawn” route directly to this tool without model planning.
- Added a reminder notification channel and a Settings section to request Android 13+ notification access or open app notification settings. The tool refuses to report success while notifications are disabled. Dated reminders still open Calendar drafts.
- Validation: 28 targeted unit tests passed across the reminder parser, orchestrator direct-route, and reminder argument suites (0 failures/errors/skips); `:app:assembleDebug` succeeded in 14m26s. The debug APK is 105,819,788 bytes at `app/build/outputs/apk/debug/app-debug.apk`.
- WorkManager provides approximate delivery and can be delayed by Android battery policy. The connected debug package has notification access denied; no permission was changed and the phone UI was not opened, so delivery on the phone remains unverified.

## 12 October 2026: redact cloud keys from provider errors

- Cloud chat error responses now replace the configured API key before provider details are shown in the chat. This prevents an HTTPS-compatible provider that echoes its `Authorization` credential in an error body from causing Aura to save that key in ordinary chat history.
- Added a regression test with a mocked 401 response that echoes the bearer key. The focused `CloudChatRepositoryTest` suite passed 9 tests (0 failures/errors/skips), and `:app:assembleDebug` succeeded in 10 minutes. No live provider request was sent.
- Installed the 105,819,788-byte debug APK as an in-place update on the wireless-connected Huawei CRT-NX1. Android retained first-install time `2026-10-11 10:38:52` and advanced last-update time to `2026-10-12 02:39:10`, confirming an update rather than a reinstall. The app was not launched; `RECORD_AUDIO` and `POST_NOTIFICATION` remain denied (`ignore`).

## 12 October 2026: simplify first-run cloud provider setup

- Reordered the OpenAI-compatible provider form to put API key entry before model browsing, followed by model ID, save, and connection test. Added helper text that says the key enables browsing and that a model ID can be entered manually if the provider has no catalog endpoint.
- `:app:assembleDebug` succeeded in 6m18s. Installed the APK as an in-place update on the Huawei CRT-NX1; first-install time remained `2026-10-11 10:38:52` and last-update time advanced to `2026-10-12 02:47:57`. The app was not launched, and microphone/notification permissions remain denied.

## 12 October 2026: integrated Android unit-test audit

- Ran the complete `:app:testDebugUnitTest` suite against the current workspace after the reminder scheduler, model-free reminder routing, cloud-key error redaction, and provider setup form changes.
- Result: 224 tests across 74 suites; 0 failures, 0 errors, 0 skipped. The latest app sources had already passed `:app:assembleDebug` and were installed as an in-place update. Device permissions and live provider requests were not changed or exercised.

## 12 October 2026: recover chat dictation after microphone denial

- Chat still requests `RECORD_AUDIO` when the user taps the microphone. If Android denies the request, the chat banner now offers a direct link to Aura's app settings, where microphone access can be restored even after Android stops showing the permission prompt. Returning after granting access clears the stale banner.
- Validation: the complete Android suite passed again (224 tests across 74 suites; 0 failures/errors/skips), and `:app:assembleDebug` succeeded in 9m48s. The 105,819,788-byte APK installed as an in-place update on the Huawei CRT-NX1; first-install time remained `2026-10-11 10:38:52`, last-update time became `2026-10-12 03:08:50`. The app was not opened, so the permission dialog/settings return flow is not yet verified on-screen.

## 12 October 2026: open Assistant Access from call/SMS permission errors

- Error bubbles for disabled phone-call, SMS, or contacts access now offer an `Open Assistant access` action that navigates to the matching permission screen; retry remains available. Added a policy test for all three messages and unrelated/success cases.
- Validation: focused `ChatPermissionActionPolicyTest` passed (2 tests; 0 failures/errors/skips), and `:app:assembleDebug` succeeded in 9m23s. Installed the APK in place on the Huawei CRT-NX1; first-install time remained `2026-10-11 10:38:52`, last-update time advanced to `2026-10-12 03:21:27`. The app was not opened, and call/SMS/contacts permissions were not changed; on-screen behavior remains unverified.

## 12 October 2026: keep public web requests off the chat UI thread

- Public web search and page reading now run on the IO dispatcher. Cancelling the Agent request cancels its active OkHttp call, cancellation remains cancellation instead of becoming an ordinary tool error, and both tools read at most 500 KB from each response to bound memory use.
- Validation: `PublicWebResponseBodyTest` (2 tests) and `AgentOrchestratorDirectRouteTest` (17 tests) passed with 0 failures/errors/skips; `:app:assembleDebug` succeeded in 11m03s. Installed the 105,819,788-byte APK in place on the Huawei CRT-NX1; first-install time remained `2026-10-11 10:38:52`, last-update time advanced to `2026-10-12 03:39:42`. The app was not opened and permissions were not changed; a live web request and on-screen behavior remain unverified.

## 12 October 2026: recover wake-word setup after microphone denial

- Settings now keeps an `Open Android app settings` action visible after a denied microphone request even though the wake-word toggle correctly stays off. The wake-word status message now says to wait for the foreground notification to confirm `Listening offline`, instead of claiming the listener is already running while the offline model may still be preparing.
- Validation: `WakeWordPermissionActionPolicyTest` (3 tests) and `WakeWordPermissionRecoveryTest` (3 tests) passed with 0 failures/errors/skips; `:app:assembleDebug` succeeded in 9m17s. Installed the APK in place on the Huawei CRT-NX1; first-install time remained `2026-10-11 10:38:52`, last-update time advanced to `2026-10-12 03:51:37`. The app was not opened; Android still denies `RECORD_AUDIO`, so the screen action and wake-word listening remain unverified on-device.

## 12 October 2026: integrated Android suite after voice and web changes

- Ran the complete `:app:testDebugUnitTest` suite after the web-thread/cancellation and wake-word permission recovery changes. Result: 231 tests across 77 suites; 0 failures, 0 errors, 0 skipped.

## 12 October 2026: bound Binance demo REST requests

- All Binance demo REST calls now have a 15-second total timeout and cancel their active OkHttp call when the associated coroutine is cancelled. This prevents credential checks, balances, position/history reads, market refreshes, and demo orders from inheriting the app's long AI response timeout; uncertain order outcomes still follow the existing refresh-before-retry message.
- Validation: `BinanceDemoRequestPolicyTest` (2 tests, covering timeout and cancellation) and `BinanceDemoCredentialsTest` (3 tests) passed with 0 failures/errors/skips. `:app:assembleDebug` succeeded in 13m49s. Installed the 105,819,788-byte APK in place on the Huawei CRT-NX1; first-install time remained `2026-10-11 10:38:52`, last-update time advanced to `2026-10-12 09:57:21`. The app was not opened, permissions were unchanged, and no live Binance request was sent.

## 12 October 2026: report actual Binance demo order outcomes

- The demo order repository now parses Binance's order ID, status, executed quantity, and cumulative quote quantity into a typed receipt. The Trading screen and Agent response distinguish filled, partially filled, and pending orders from terminal unfilled statuses; fill quantity and average price are shown when Binance reports them. Incomplete or invalid success responses are rejected instead of being presented as a completed order.
- Validation: `BinanceDemoOrderParserTest` (3 tests) and `BinanceDemoRequestPolicyTest` (2 tests) passed; 0 failures/errors/skips. `:app:assembleDebug` succeeded. The 105,819,788-byte APK installed in place on the Huawei CRT-NX1; first-install time stayed `2026-10-11 10:38:52`, last-update time advanced to `2026-10-12 10:24:23`. The app was not opened, microphone access remains denied, and no Binance request/order was sent.

## 12 October 2026: route explicit demo orders from the Agent

- Added a deterministic no-model route for one clearly specified Binance Spot Demo buy or sell. It normalizes lower-case symbols and requires one side, one valid symbol, one positive quantity, and explicit Demo context. Questions, negated instructions, missing details, and multiple orders do not take the direct route. Updated the Autonomy setting copy to explain that Agent trades are demo-only and must include the exact symbol, side, and quantity.
- Validation: `DemoTradeCommandRouterTest` (4 tests) and `AgentOrchestratorDirectRouteTest` (18 tests) passed; 0 failures/errors/skips. The app sources compiled, `:app:assembleDebug` succeeded, and the 105,819,788-byte APK installed in place on the Huawei CRT-NX1. First-install time remained `2026-10-11 10:38:52`; last-update time advanced to `2026-10-12 10:44:28`. I did not launch Aura or change permissions, and no Binance request/order was sent. A read-only ADB check now sees microphone access as allowed; I did not change it.

## 12 October 2026: surface microphone and notification access on Assistant Access

- The Assistant Access screen now shows whether microphone access is enabled for wake phrase/dictation and whether app notifications are enabled for reminders/wake status. User-triggered buttons request the relevant Android permission or open the matching settings page. The screen does not prompt automatically.
- Validation: `:app:assembleDebug --offline --max-workers=1` succeeded in 20m41s; the 105,819,788-byte debug APK installed in place on the Huawei CRT-NX1. First-install time remained `2026-10-11 10:38:52`; last-update time advanced to `2026-10-12 13:55:31`. Aura was not launched and no phone permission was changed. Read-only ADB shows microphone allowed; SMS, call, contacts, and notification posting remain denied, so those actions still need the user to enable access in Android.

## 12 October 2026: make Markdown links tappable in chat

- Chat now renders Markdown HTTPS links as clickable link titles, instead of leaving the title as plain text and linking only the raw URL. Plain HTTPS URLs keep their existing behavior, and malformed or unsafe destinations remain non-clickable.
- Validation: all 3 `ChatMessageLinksTest` cases passed; `:app:assembleDebug --offline --max-workers=1` succeeded in 14m07s. The 105,819,788-byte debug APK installed in place on the Huawei CRT-NX1. First-install time remained `2026-10-11 10:38:52`; last-update time advanced to `2026-10-12 14:17:21`. Aura was not launched and permissions were not changed. Read-only ADB still shows microphone allowed and SMS, call, contacts, and notification posting denied. Link taps have not yet been observed on the phone screen.

## 12 October 2026: voice controls and Windows companion scope

- Android voice settings now expose installed device TTS voices, let the user preview the selected voice, and save speaking speed and pitch. Custom voice cloning, singing, and beat generation need a separate media provider and are not supplied by the phone's TTS engine.
- The wake foreground service now explicitly declares the microphone service type and uses a silent, ongoing status notification. After a spoken reply it returns to quiet wake-phrase standby. The service uses Vosk's unlimited listening session; it does not restart on a periodic recognition timeout.
- The Windows browser companion already registered its service worker and had a manifest. It now declares 192px and 512px Aura icons, caches those icons, and offers an Install action that invokes the browser's native prompt when supported and provides menu guidance otherwise. It remains cloud chat only.
- Newly confirmed Windows requirements: paired file/folder sharing, user-directed desktop and command-line control, code edits/builds, protected secret storage, and user-editable long-term memory. These require a separate local Windows helper; the browser page itself cannot access arbitrary local files or control the desktop. Design the helper around scoped credentials, per-action records, a user stop control, and user-selected files. It must not attempt self-preservation or bypass platform security.
- Validation: `pnpm typecheck` passed, and `AURA_SKIP_NEXT_TYPECHECK=1 pnpm build` produced the optimized static Windows/browser companion. The default Next build compiled before its own duplicate type-check subprocess hit Windows `spawn EPERM`; the separate TypeScript check was clean. After adding the icon sizes, the production build passed. `:app:assembleDebug` succeeded in 10m26s; the 105,819,788-byte APK installed in place on Huawei CRT-NX1. First-install time remained `2026-10-11 10:38:52`; last-update time advanced to `2026-10-12 14:57:21`. The app was not launched and no phone permissions were changed. Read-only checks show microphone allowed, notification posting denied, and no wake service running yet.

## 12 October 2026: Windows hands-free voice and exact music duplicate removal

- Added a Hands-free control to the Windows browser companion. In supported browsers, the user starts listening with the button, says “Hey Aura” followed by one command, and Aura submits that command to cloud chat, speaks the reply with the browser's default voice, then returns to quiet wake-phrase standby. “Go to sleep”, “sleep”, “stop listening”, or “that's all” returns to standby without sending a chat message. The microphone is not started automatically.
- Added a Music & DJ page that opens a user-selected music folder in Edge or Chrome, recursively scans common audio formats, checks matching-size candidates with SHA-256, keeps one path-sorted copy per exact-content group, and lets the user select duplicates for removal after a second confirmation. Files changed since the scan are skipped. Folder access is held in memory for that page session; no files are uploaded.
- Limitations: Web Speech recognition support and audio processing depend on the browser; internet may be required. The Aura page must remain open and Windows must not suspend it. The browser file picker only grants access to the folder selected by the user; it cannot control the desktop or run commands. Exact duplicate matching does not find edited or differently encoded tracks. Browser removal may bypass the Recycle Bin. Genre classification and sorting are not included in this Windows page yet.
- Validation: `pnpm typecheck` passed after the feature implementation. The production Next.js build compiled successfully with the repository's documented Windows child-process workaround and generated the static `/` route; the build took 10.2 minutes on this PC. The production preview started at `http://localhost:3000/` and returned HTTP 200 with the Hands-free control in the initial page response. The microphone flow, browser permission dialog, selected-folder scan, and file removal have not been exercised interactively.

## 13 October 2026: local Windows and Android command controls

- Android explicit commands now route hands-free on/off requests to a dedicated tool without an AI model call. The tool checks Android microphone permission, starts or stops Aura's own wake-listener service, and avoids treating status questions such as “Is hands-free on?” as state-changing commands. Existing Android direct routes for launching installed apps and initiating phone calls remain subject to Android's runtime permissions.
- The Windows web companion now routes explicit hands-free on/off requests directly to its browser voice hook. On this PC, “open/launch/start [app name]” sends a request to a same-origin loopback-only API. It resolves exact or unique names from the Windows Start menu and launches only the selected entry; arbitrary shell commands and remote/LAN access are not enabled. Start-menu results are cached for 15 minutes after the first read.
- Validation: the two focused Android test classes passed (21 tests; 0 failures/errors/skips), and :app:assembleDebug succeeded. The 105,819,788-byte debug APK installed as an in-place update on Huawei CRT-NX1; first-install time remains 2026-10-11 10:38:52, and last-update time is 2026-10-13 12:13:16. Read-only AppOps shows RECORD_AUDIO: allow and POST_NOTIFICATION: ignore; the app was not opened, so wake listening and its visible status indicator have not been exercised. pnpm typecheck passed. The optimized Turbopack build stalled and was stopped; the isolated Webpack preview at http://127.0.0.1:3001/ returned HTTP 200 after its first compile. The local Windows API returned 179 Start-menu entries, rejected a cross-origin request with 403, and returned 404 for a deliberately nonexistent app name without launching an app.
- Remaining device scope: the web companion is not paired to the phone, Android system settings such as Wi-Fi/Bluetooth are not universally changeable by a regular app, and Windows desktop/terminal control and paired file sharing still need a separate scoped local helper. Browser hands-free requires a supported browser, microphone permission, and the Aura page to remain open.

## 14 October 2026: first Windows desktop-agent controls

- Expanded the same-origin loopback Windows API with a bounded desktop agent surface: list open top-level app windows, bring one uniquely matched window to the foreground, and inspect up to 80 exposed button/tab/menu labels. Inspection does not read typed values or invoke controls. Existing Start-menu app launch remains available.
- Added model-free direct chat commands for “show open windows”, “switch to [window]”, and “inspect [window]”. Clear multi-step PC and VirtualDJ requests can also use OpenRouter tool calling: app/window list, open, focus, inspection, and the eight fixed VirtualDJ actions. Each request is limited to four local tool executions; user-supplied tool arguments are validated by the local routes.
- Android already routes explicit requests through registered, permission-aware phone tools; ordinary Android apps cannot silently change all system/hardware settings. The Windows agent is still loopback-only and cannot yet be reached from the phone. Desktop clicking/typing, arbitrary command execution, and paired phone-to-PC access remain unimplemented.
- Validation: `pnpm typecheck` passed. The local preview at `http://127.0.0.1:3001/` returned 200, as did its Windows API; live calls listed 180 Start-menu apps and 10 open windows, inspected Chrome without returning field contents (Windows exposed no named buttons/tabs for that window), focused Chrome, and restored focus to ChatGPT using Windows `AppActivate`. A non-loopback Host was rejected with 403. The configured VirtualDJ plugin did not respond on its port. No OpenRouter request was made, so a real model tool-call turn remains unverified. Android Gradle validation remains blocked: the default Gradle cache lock is access-denied, and a project-local offline run could not resolve the uncached Foojay toolchain settings plugin.

## 16 October 2026: Android voice conversation and ElevenLabs fixes

- Found `C:\Users\shawn\Desktop\Aura-AI-2026-10-10.apk` and confirmed it has the same `com.aura.ai.debug` package as the current Aura APK. Earlier Aura source on the PC used one direct chat request followed by TTS. The current ordinary-chat route still uses a direct conversational response; the wake listener additionally keeps multi-turn context.
- Fixed wake-mode interruption: Vosk partial transcripts were ignored, so Aura could only stop after speech recognition finalized the user's sentence. Aura now pauses current speech after a stable non-echo partial transcript, ignores likely playback echo and filler sounds, and routes the completed utterance as the next conversation turn.
- Added speech cleanup so device TTS and ElevenLabs do not read Markdown markers, raw URLs, or code blocks aloud. Replies refer the user to links or code displayed in chat.
- ElevenLabs now loads saved voices (including custom and collection-saved voices) rather than filtering strictly to personal voices. Key errors distinguish voice-list permission from speech-generation permission, and empty results explain that the voice must be saved to the account/collection.
- Validation: `WakeWordBargeInPolicyTest` and `SpeechTextFormatterTest` passed (8 cases, 0 failures). `:app:assembleDebug` succeeded. The 105,777,156-byte APK was installed as an in-place update on the connected Honor CRT-NX1; Android retained first-install time `2026-10-11 10:38:52` and recorded last update `2026-10-16 00:05:18`. Aura launched, the quiet wake notification reports “Ready quietly in the background. Say Yo, yo, yo to start,” `RECORD_AUDIO` is allowed, and the wake service is active.
- Still unverified: an acoustic interruption during a spoken response, a live ElevenLabs voice-list request on Android, and model response quality/latency on the user's selected provider. The Android device needs its own ElevenLabs key because credentials are stored locally per device. The active Windows app's `/api/elevenlabs/config` currently returns `configured: false`; the web key must be saved again in the port-3006 app independently of the phone.
- Added offline ElevenLabs service-contract coverage for saved-voice listing, the distinct Voices-read error, and speech generation using the selected saved voice. Full Android unit suite: 262 tests, 0 failures, 0 errors, 0 skipped. `:app:assembleDebug` succeeded; the 105,777,156-byte APK was installed in place on the connected Honor CRT-NX1 at `2026-10-16 00:35:36` (first install remains `2026-10-11 10:38:52`), and `pidof` confirmed the Aura process is running. No live ElevenLabs request was sent. Chrome remained the phone's foreground activity, and hands-free interruption still needs an actual spoken-device check.

## 16 October 2026: validate Android Ollama server address

- The Ollama settings field now identifies itself as a PC server address, not a model-folder path. Before saving or testing, Aura normalizes a missing `http://` scheme and rejects wildcard bind address `0.0.0.0`, device loopback, emulator-only `10.0.2.2` on a physical device, API subpaths, credentials/query strings, and invalid ports. The visible setup text explains the PC/phone Wi-Fi requirement and VPN address use. Explicit server addresses now persist as saved; previously, the settings loader silently replaced the emulator address with the PC default, breaking subsequent discovery and chat.
- Validation: all 10 focused endpoint/settings cases passed, covering physical-device versus emulator addressing, invalid input, and saved endpoint persistence. `:app:assembleDebug` succeeded. The 105,777,156-byte debug APK installed with `adb install -r` on Honor CRT-NX1; package `com.aura.ai.debug` retained first-install time `2026-10-11 10:38:52` and recorded last update `2026-10-16 01:25:29`.
- After installing, opened Aura. Android reports `RECORD_AUDIO: allow`, `WakeWordService` foreground, and the silent status “Ready quietly in the background. Say Yo, yo, yo to start.” The phone remains lock-screen protected, so settings/voice-picker UI and acoustic speech behavior were not exercised. No live Ollama connection was attempted and no PC firewall/server setting was changed; device-to-PC model discovery and chat still require an end-to-end network check.

## 16 October 2026: verify ordinary chat round trips

- Added a `ChatViewModel` regression that sends two successful conversational turns, verifies both user/assistant pairs are saved, and checks that the second model request receives the first exchange as conversation history. This covers the ordinary back-and-forth path separately from the wake-mode service and from isolated provider streaming tests.
- Validation: all 5 `ChatViewModelTest` cases passed (0 failures, errors, or skipped). The test changes do not alter the already installed APK. Provider behavior remains covered offline; no live cloud request was sent.

## 16 October 2026: tune conversational style and ElevenLabs speech

- Kept the old APK's straightforward conversational flow: ordinary questions go through the direct chat reply path, recent turns are passed back as context, and the Android voice listener remains a separate layer. The app now explicitly uses recent user messages and saved preferences to adapt reply length and formality while avoiding canned phrasing or claims that chat history retrained the model.
- Connected Aura's speaking-speed setting to ElevenLabs TTS within the provider's supported 70–120% range. The pitch slider is shown only for installed phone voices because ElevenLabs uses its own saved voice settings instead. The existing saved-voice list and voice selection remain available in Android Settings.
- Validation: focused ElevenLabs and prompt tests passed (8 tests, 0 failures/errors/skips); `:app:assembleDebug` succeeded. Installed the updated debug APK in place on the connected Honor CRT-NX1; first-install time remained `2026-10-11 10:38:52` and last update is `2026-10-16 02:14:35`. No live ElevenLabs key/list/speech call or acoustic interruption check was performed. After installation the phone's foreground app was another app, and Aura's wake service was not active; the phone must be unlocked and Aura reopened before a live hands-free check.

## 16 October 2026: resume hands-free after app updates

- The existing boot receiver now also handles Android's app-replaced broadcast. If the user had enabled hands-free and notifications are allowed, it posts the same silent resume prompt after an app update; it never starts the microphone service from the background. Tapping the notification opens Aura, whose visible activity restores the service when the saved toggle and microphone permission are present.
- Validation: `WakeWordBootPolicyTest` passed 3 tests (0 failures/errors/skips), and `:app:assembleDebug` succeeded. Installed APK last-update time is `2026-10-16 02:40:43`; package-manager output confirms the receiver is registered for `MY_PACKAGE_REPLACED`. A narrow read of the app's local settings confirms hands-free is enabled; Android reports microphone permission allowed and notifications are not app-op blocked. `WakeWordService` was not running and no resume notification was observed after installation, so package-update notification delivery remains unverified despite the receiver being registered. The phone was left in its existing foreground app; no unlock or acoustic test was attempted.

## 16 October 2026: latest installed voice and wake-resume build

- Confirmed the connected phone's installed app id is `com.aura.ai.debug` (the earlier package-name check used the release id and therefore did not inspect this install). The new debug APK installed successfully at `2026-10-16 03:10:00`; its manifest registers `WakeWordBootReceiver` for both `BOOT_COMPLETED` and `MY_PACKAGE_REPLACED`.
- Validation: `WakeWordBootPolicyTest` passed (3 tests, 0 failures/errors/skips) and `:app:assembleDebug` succeeded. The post-install filtered receiver log, notification record, and broadcast history did not show a delivered resume event or prompt; `WakeWordService` is not active. No microphone or screen interaction was attempted.
- Ordinary chat remains the direct response path with recent turns passed as context. Wake mode includes Vosk partial-transcript interruption, ElevenLabs voice listing/selection, and the configured speech-rate path. Style adapts from recent messages and saved preferences; this is prompt-level tone adaptation, not model training or automatic cloning of the user's voice.
- Still requires live device verification: unlock/open Aura, start hands-free, speak a wake phrase, interrupt a spoken answer, and load/select/speak an ElevenLabs voice with the phone's own saved key. The app-update resume notification is not confirmed on this device.

## 16 October 2026: current-source voice-flow regression run

- Re-ran the focused Android checks after the latest build: `ChatViewModelTest` (5), `WakeWordBargeInPolicyTest` (4), `ElevenLabsSpeechServiceTest` (4), and `AgentPromptsTest` (4) all passed (17 total, 0 failures/errors/skips).
- Read only the `wake_word_enabled` preference from the installed `com.aura.ai.debug` app; it is `true`. Android grants `RECORD_AUDIO` and `POST_NOTIFICATIONS`. `MainActivity.onStart` checks both saved enablement and microphone permission before restoring the wake service while Aura is visible.
- Launched Aura through Android while the phone was locked. Android kept the notification shade/keyguard in front, and `WakeWordService` did not start. Reinstalled the same debug APK in place (data retained; last update `2026-10-16 03:32:40`); no receiver log was observed while locked. No unlock, microphone capture, or spoken utterance was attempted. A user-unlocked foreground session is still required to validate acoustic wake, interruption, notification delivery, and live ElevenLabs voices.

## 16 October 2026: full Android unit-suite audit

- Ran the complete `:app:testDebugUnitTest` suite against the current source and aggregated all result XML: 276 tests across 85 suites, 0 failures, 0 errors, 0 skipped. The app source had not changed since the successful debug APK build/install at `2026-10-16 03:32:40`.
- The phone is now unlocked but the foreground screen is Android Nearby Share. Aura is installed, permissions were previously confirmed granted, and the wake service is not running. Left the phone screen untouched; no spoken command, actual microphone detection, live AI provider request, or ElevenLabs voice load has been verified on-device.

## 16 October 2026: Android permission and API-level lint fixes

- Fixed `ReminderWorker` to check the runtime notification permission and notification setting before posting, and to handle permission revocation without crashing. Replaced API-30-only framework message parsing with AndroidX `NotificationCompat.MessagingStyle` extraction for the app's API-26 minimum. Marked telephony optional so tablets and Chromebooks remain installable. Kept `QUERY_ALL_PACKAGES` for the user-requested whole-device installed-app/security inventory, with a lint annotation documenting that reason. The microphone service now passes the microphone foreground-service type only on API 30+, using the legacy foreground start on Android 10.
- Verification: `:app:assembleDebug` and `:app:lintDebug` succeeded; lint reports 0 errors and 84 warnings. The complete Android unit suite passed again: 276 tests across 85 suites, 0 failures/errors/skips. The resulting 105,777,156-byte debug APK was installed in place on `com.aura.ai.debug`; package update time is `2026-10-16 05:06:08`, preserving app data.
- Device state after install: Android remains at the Notification Shade; `WakeWordService` is not running. This turn did not bring Aura to the foreground or capture speech. Real wake detection, conversational interruption, provider reply, and live ElevenLabs playback remain unverified on-device.

## 16 October 2026: local singing converter and web companion recheck

- The local RVC service responds on `127.0.0.1:7865`; its model list is empty because the supplied archive contains no `.pth` voice model. Add a model the user is authorized to use to `tools/rvc-server/rvc-server/models` before expecting conversion output.
- The current browser companion at `http://127.0.0.1:3006/` returns HTTP 200. `pnpm run typecheck` passed, and an isolated Turbopack production build completed successfully. The generated verification build was removed afterward, and only its temporary `tsconfig.json` entries were reverted.
- A live request to `/api/priority-update` returned six ClinicalTrials.gov aging studies and six recent PubMed records with no source errors.
- ElevenLabs is not configured in the current PC web server: `/api/elevenlabs/config` returns `configured: false`, the voice-list endpoint returns 401, and this workspace has no `.env.local`. No key was read or changed.
- ADB currently reports no attached Android device. The installed Android source already includes the Vosk wake service and conversational interruption path, but live microphone behavior cannot be confirmed until a phone is connected and unlocked.

## 16 October 2026: triple-Yo wake phrase and build verification

- Standardized the active Android and web wake phrase to “Yo, yo, yo”; legacy “Hey Aura” aliases are no longer active. Added/updated matcher tests for the phrase and for rejecting those old aliases.
- Verification: Android debug unit tests passed (21 tests, 0 failures/errors/skips) and `:app:assembleDebug` succeeded. The resulting APK is `android/app/build/outputs/apk/debug/app-debug.apk` (105,777,156 bytes). It was not installed because ADB currently has no connected device.
- Web production build and `pnpm run typecheck` passed. Temporary build output and the generated `tsconfig.json` entries were removed/reverted.
- The PC RVC endpoint still responds on `127.0.0.1:7865`, but reports an empty model list. The ZIP was unpacked into the project as a local server; it is not a Windows installer, and conversion still needs a compatible `.pth` model placed in its `models` folder.

## 16 October 2026: image and video creation

- Android More → Creations and the Windows web companion now expose text-to-image, text-to-video, and image-to-video. Android chat tools can also create images and videos; an HTTPS starting-image URL is passed as the first frame for image-to-video.
- Added a web Image & Video Studio at `/creations`, linked from the main sidebar. It uses the OpenRouter key already saved in that browser, shows generated media, and lets the user download it.
- Image-to-video needs a public, directly downloadable HTTPS image URL because OpenRouter's frame-image input uses image URLs. A file kept only on the phone or PC is not uploaded by Aura. Video clips support 4, 6, or 8 seconds. Provider usage may be billed.
- Verification: `OpenRouterMediaRepositoryTest` passed (6 tests, 0 failures/errors); `:app:assembleDebug` succeeded. `pnpm typecheck` and an isolated Next.js production build passed; the live web route returned HTTP 200 and the media endpoint correctly returned HTTP 401 without a key. No paid image/video request was sent, and no phone was connected for a live Android screen check.
- Debug APK: `android/app/build/outputs/apk/debug/app-debug.apk` (105,777,156 bytes). Local production preview: `http://127.0.0.1:3005/creations`.

## 16 October 2026: local Ollama settings request safety

- Local connection checks and model refreshes now cancel or ignore stale work when the server address changes or a newer request starts. Model discovery uses the address captured for that request, so an older reply cannot replace the current server's model list or selected model.
- Settings fields now load persisted drafts once instead of being reset by unrelated DataStore updates. Editing a server address is preserved while other preferences save.
- Verification: settings and draft regression tests passed; the complete Android unit suite passed (326 tests across 97 suites, 0 failures/errors/skips), and `:app:assembleDebug` succeeded. The resulting debug APK is `android/app/build/outputs/apk/debug/app-debug.apk` (105,432,024 bytes). ADB reported no attached device, so this APK was not installed or tested live against a phone.

## 16 October 2026: durable cloud-key save and connected-phone launch check

- Cloud provider settings now save a nonblank API key to encrypted storage durably before switching the active provider in DataStore. If encrypted storage reports a failed save, the provider selection is left unchanged. A blank key keeps the previously saved key.
- Verification: `ProviderConfigCommitTest` passed (3 tests); `OllamaSettingsDiscoveryPolicyTest`, `SettingsDraftPersistenceTest`, and `SettingsElevenLabsAutoLoadTest` passed (12 tests combined). `:app:assembleDebug` succeeded. The 105,432,024-byte debug APK installed successfully to `com.aura.ai.debug` on the connected phone; Android reports `lastUpdateTime=2026-10-16 22:47:10`, preserving the existing install/data. Launching Aura via Android succeeded, the app process remained alive, and no `AndroidRuntime` crash appeared in the recent log window.
- This confirms installation and startup only. It does not confirm a live API request with the user's key, local Ollama connectivity, acoustic wake-word detection, hands-free conversation, or audio playback.

## 16 October 2026: live phone microphone and local Ollama reachability

- On the connected CRT-NX1, `com.aura.ai.debug` has a foreground `WakeWordService`; the ongoing silent notification says “Ready quietly in the background. Say Yo, yo, yo to start.” Android's audio diagnostics show Aura's `VOICE_RECOGNITION` AudioRecord session active and not silenced, with `RECORD_AUDIO` and notification permissions granted.
- The PC is `192.168.8.16`; its Ollama process is running and `GET /api/tags` returns HTTP 200 with `qwen3:1.7b` and `qwen3:4b-q4_K_M`. An HTTP request from the phone itself to `192.168.8.16:11434/api/tags` also returned HTTP 200 with the same model list, confirming phone-to-PC Ollama API connectivity and discovery over the LAN.
- No user-spoken wake phrase was captured, no recognition result was observed, and no model inference was sent (to avoid loading a local model and increasing PC load). Therefore acoustic wake detection and a full Android-to-Ollama chat reply still need a live user speech check.
- Added a regression test through `AgentOrchestrator.runVoice`: “what time is it” returns a local-clock answer with neither cloud nor Ollama chat invoked, even when no model is selected. The targeted test passed (1 test, 0 failures/errors/skips); this makes the next spoken wake check independent of API keys and local-model performance.
- At 23:07 SAST, ADB no longer listed the phone. mDNS still advertised `192.168.8.17:45471`, but the wireless-debugging port refused the connection. The PC's Ollama `/api/tags` endpoint continued to return HTTP 200. Reconnect wireless debugging to resume device-side observation.

## 16 October 2026: detect the wake phrase from offline partial speech

- `WakeWordService` now opens its command-listening window as soon as Vosk's on-device partial transcript contains the complete “Yo, yo, yo” phrase. It still waits for the final utterance before submitting a request, avoiding sending a changing partial transcript to the agent.
- Verification: `OfflineWakePhraseTest` passed all 7 cases, including the split-transcript case where a partial contains “Yo, yo, yo” and the final result contains only “what time is it,” plus rejection of a partial with only two “yo” words. `:app:assembleDebug` succeeded; APK is `android/app/build/outputs/apk/debug/app-debug.apk` (105,432,024 bytes).
- No phone was attached to ADB at build completion (`adb devices` empty; the advertised mDNS port still refused the connection), so this APK has not been installed and the improvement has not been tested with the phone microphone. The acoustic wake and spoken reply still require a live check.

## 16 October 2026: full Android regression and APK check

- Re-ran the full Android debug unit suite and debug APK task from the current workspace. The test reports contain 332 tests across 98 suites: 0 failures, 0 errors, and 0 skipped. Gradle completed `:app:testDebugUnitTest` and `:app:assembleDebug` successfully.
- The debug APK remains `android/app/build/outputs/apk/debug/app-debug.apk` (105,432,024 bytes; built 23:18 SAST). This run found the assembled APK up to date and did not install it. `adb devices -l` is still empty, so no current device install, microphone recognition, or live spoken response can be confirmed.

## 16 October 2026: on-screen hands-free recognition feedback

- While Aura is in an active wake/listening session, the chat status now shows a short-lived “Heard: …” preview of offline speech recognition. It is held in memory, capped at 160 characters, cleared when a request is processed, hands-free sleeps/times out, the listener errors, or the service stops, and is never persisted or placed in the notification. Standby ambient speech remains hidden.
- Verification: `VoiceStateManagerTest` covers trimming, length limiting, and clearing; the complete Android suite passed (333 tests, 0 failures/errors/skips). `:app:assembleDebug` succeeded and produced the APK at 23:47 SAST (105,432,024 bytes). `adb devices -l` remains empty, so the new visual feedback and microphone behavior still need an on-phone check.

## 17 October 2026: wake-phrase partial feedback and verification

- Standby feedback now shows only partial speech that resembles the configured three-word wake phrase; unrelated ambient speech stays hidden. Once a wake session is active, the preview continues to show the words Aura is hearing until the request is processed or the session ends.
- Verification: `OfflineWakePhraseTest` passed 8 tests and `VoiceStateManagerTest` passed 3 tests (0 failures/errors/skips). `:app:assembleDebug` succeeded. APK: `android/app/build/outputs/apk/debug/app-debug.apk` (105,432,024 bytes; 00:00 SAST). `adb devices -l` still lists no device, so this build is not installed on the phone and acoustic recognition remains unverified.
- Added a chat-UI regression check that the same transient preview is delivered from the shared voice state to the displayed chat state and clears afterward. `ChatViewModelTest` passed all 7 tests (0 failures/errors/skips).

## 17 October 2026: full Android verification and device-connection check

- Ran `:app:testDebugUnitTest :app:assembleDebug` against the current source: 334 tests across 98 suites passed, with 0 failures, 0 errors, and 0 skipped. The debug APK is `android/app/build/outputs/apk/debug/app-debug.apk` (105,432,024 bytes; last built at 00:27 SAST).
- Ran `:app:lintDebug`: successful with 0 errors and 84 warnings. Most warnings are dependency/version catalog suggestions, unused resources, and AndroidX/KTX recommendations; the report is `android/app/build/reports/lint-results-debug.html`.
- After the user reported the phone connected, checked `adb devices -l`, ADB mDNS discovery, and Windows present devices. All returned no Android, MTP, or ADB device. The APK has therefore not been installed in this check, and live wake-word acoustics, voice interruption, and spoken replies remain unverified on the phone.

## 17 October 2026: serialize offline wake-listener callbacks

- Vosk recognition callbacks now run through a main-thread/session gate before reading or changing wake-session, command-job, notification, or playback state. This prevents background recognition events from racing UI-thread conversation transitions and drops callbacks from stopped or superseded listener sessions.
- Verification: `:app:testDebugUnitTest :app:assembleDebug` succeeded; 334 tests across 98 suites, 0 failures/errors/skips. APK: `android/app/build/outputs/apk/debug/app-debug.apk` (105,432,024 bytes; built 00:46 SAST).
- `:app:lintDebug` then succeeded against the serialized-callback source with 0 errors and 84 warnings. Updated the README integration matrix to distinguish configured implementations from FNB, live trading, generic GitHub code edits, and on-device wake checks that are not complete.
- Rechecked ADB devices, ADB mDNS, and Windows present devices after the user said the phone was connected; all remain empty. This APK is built but not installed. Acoustic wake, live interruption, and spoken Android responses still need an attached debugging device and a user speech check.

## 17 October 2026: guard speech output against stale completion callbacks

- Native Android TTS now tracks the active utterance ID. A delayed completion from a stopped or replaced utterance cannot clear a newer reply's speaking state or the text used to suppress Aura hearing its own speech. Starting ElevenLabs playback also invalidates and stops native speech first.
- Added two `NativeSpeechPlaybackStateTest` regressions for a stale completion after a newer utterance starts and after stop. Both focused tests passed.
- Verification: the full Android suite passed (336 tests across 99 suites, 0 failures/errors/skips), `:app:assembleDebug` succeeded, and `:app:lintDebug` succeeded with 0 errors and 84 warnings. Latest APK: `android/app/build/outputs/apk/debug/app-debug.apk` (105,432,024 bytes; built 01:11 SAST). The APK contains Vosk model files.
- ADB, wireless-debugging discovery, and Windows device enumeration still show no phone. The APK is not installed on the phone, so actual microphone recognition, interruption, and speech playback remain unverified there.

## 17 October 2026: VirtualDJ Automix Mix Now routing

- Corrected the VirtualDJ `Mix now` action: when Automix is active, Aura now sends `automix_skip` to advance Automix to its next track; when Automix is inactive, it sends `mix_now` for the loaded-deck crossfade. The routing follows VirtualDJ's documented script verbs: https://virtualdj.com/manuals/virtualdj/appendix/vdjscriptverbs.html.
- Added two regression tests for the Automix-on and Automix-off cases. Both pass.
- Verification: `:app:testDebugUnitTest :app:assembleDebug` succeeded; 338 tests across 100 XML suites, with 0 failures, 0 errors, and 0 skipped. `:app:lintDebug` also succeeded; its SARIF report contains 84 findings.
- Debug APK: `android/app/build/outputs/apk/debug/app-debug.apk` (105,432,024 bytes; built 01:34 SAST). ADB device listing, wireless-debugging discovery, and Windows present-device enumeration still show no phone, so this APK has not been installed or exercised against a live VirtualDJ server.

## 17 October 2026: show hands-free listener failures in chat

- Added a bounded, in-memory voice error message to the shared voice state. The chat hands-free panel now shows the reason when Android blocks microphone-service startup, microphone permission is missing, local speech cannot start, or recognition fails; it clears the error after a successful listener start. This replaces the generic retry-only UI when an actionable failure is available.
- Added coverage for trimming, length limiting, clearing the error, and delivering it from the shared voice state into chat UI state.
- Verification: `:app:testDebugUnitTest :app:assembleDebug` succeeded; 339 tests across 100 XML suites, with 0 failures, 0 errors, and 0 skipped. `:app:lintDebug` succeeded; its SARIF report contains 84 findings.
- Debug APK: `android/app/build/outputs/apk/debug/app-debug.apk` (105,432,024 bytes; built 01:55 SAST). ADB and wireless-debugging discovery still list no phone, so actual Android microphone and wake-phrase behavior remain unverified on hardware.

## 17 October 2026: bound local Ollama connection probes

- Ollama's status and installed-model checks now use an 8-second deadline instead of inheriting the general 30-second HTTP connection timeout. They return an actionable `ConnectionTimeout` error; model generation keeps its separate user-configured timeout so slower local Qwen replies are not cut short.
- Added regression tests with a non-responding server for both the connection check and model discovery; both return the typed timeout after eight seconds.
- Verification: `:app:testDebugUnitTest :app:assembleDebug` succeeded; 341 tests across 101 XML suites, with 0 failures, 0 errors, and 0 skipped. `:app:lintDebug` succeeded; its SARIF report contains 84 findings.
- Debug APK: `android/app/build/outputs/apk/debug/app-debug.apk` (105,432,024 bytes; built 02:16 SAST). Current PC checks show no listener on port 11434 and ADB still sees no phone; Ollama was not started as part of this verification.

## 17 October 2026: cancel ElevenLabs synthesis on voice interruption

- ElevenLabs voice-listing and speech-generation HTTP calls now cancel their active OkHttp request when the calling coroutine is cancelled. This prevents an interrupted reply from leaving a long-running network call behind.
- Added a regression test confirming that cancelling an in-flight ElevenLabs synthesis cancels its HTTP call.
- Verification: the full Android unit suite passed (342 tests across 101 XML suites; 0 failures, 0 errors, 0 skipped); `:app:assembleDebug` and `:app:lintDebug` succeeded. Lint reports 0 errors and 84 warnings. Debug APK: `android/app/build/outputs/apk/debug/app-debug.apk` (105,432,024 bytes; built 02:35 SAST).
- After the user reported the phone connected, Windows device enumeration, `adb devices -l`, and ADB mDNS discovery still returned no device. The last phone address in the session (`192.168.8.6`) did not reply to a local reachability check. The APK therefore could not be installed or live-tested on the phone; voice recognition, hands-free response, and interruption still require a visible debugging connection and on-device check.

## 17 October 2026: use cancellable asynchronous ElevenLabs requests

- ElevenLabs voice listing and speech generation now use OkHttp's asynchronous callbacks with `suspendCancellableCoroutine`. Cancelling Aura's voice job cancels the active HTTP call without blocking a worker thread or depending on an internal coroutine API.
- Verification: the focused `ElevenLabsSpeechServiceTest` passed all 6 cases, including cancelling an in-flight synthesis call. The full Android unit suite passed (342 tests across 101 XML suites; 0 failures, 0 errors, 0 skipped), and `:app:assembleDebug` succeeded. The latest debug APK is `android/app/build/outputs/apk/debug/app-debug.apk` (105,432,024 bytes; built 03:00 SAST). Lint was not rerun for this refactor; the immediately preceding full check reported 0 lint errors and 84 warnings.
- ADB still lists no phone, so this build is not installed or acoustically verified on the device. The PC currently has an Ollama process but no listener on port 11434; the model service was not started.

## 17 October 2026: cancel open Binance Spot Demo orders

- Implemented signed cancellation of open or partially filled orders against Binance Spot Demo `DELETE /api/v3/order`; the Trading screen only offers cancellation for those demo order states and refreshes account data after a successful cancellation. Live trading remains disabled.
- Added four tests for request signing, input validation, response identity/status, and cancellable order states.
- Verification: the focused cancellation tests and `:app:assembleDebug` succeeded; the full Android unit suite passed (346 tests across 102 XML suites, 0 failures, 0 errors, 0 skipped). `:app:lintDebug` succeeded with 0 errors and 84 warnings.
- Debug APK: `android/app/build/outputs/apk/debug/app-debug.apk` (105,618,915 bytes; built 03:37 SAST). After the user reported the phone connected, `adb start-server` followed by `adb devices -l` still returned an empty device list, so installation, live Binance requests, and on-device voice behavior remain unverified.

## 17 October 2026: expose Binance demo positions in the Trading screen

- Replaced the unused `getPositions` and `watchPositions` placeholders with account-backed average-cost positions from signed Spot Demo trade fills. Position discovery uses nonzero base-asset balances with an active USDT Spot pair; snapshots refresh once per minute while the Trading screen is open. Market P/L refreshes with the selected market stream.
- Added a visible open-positions section that labels the USDT and fill-history scope. It excludes other quote assets and fails visibly when Binance returns a capped 1,000-fill history rather than presenting an incomplete cost basis.
- Added repository tests for demo account signing, symbol discovery filters, fill commission/cost calculations, live ticker P/L, and one-shot collection cancellation.
- Verification: `:app:testDebugUnitTest :app:assembleDebug :app:lintDebug` succeeded. The full Android suite passed (349 tests across 103 XML suites, 0 failures, 0 errors, 0 skipped); lint reported 0 errors and 84 warnings.
- Debug APK: `android/app/build/outputs/apk/debug/app-debug.apk` (105,867,298 bytes; built 04:21 SAST). `adb devices -l` still returns an empty list, so this build remains uninstalled and phone microphone behavior is not verified on hardware. No Binance account or order request was sent; repository tests use mocked responses.

## 17 October 2026: verify the PC Ollama host

- The PC's Wi-Fi address is `192.168.8.16`, matching Aura Android's saved default. Ollama is currently listening on port 11434 and responds directly on that address (version `0.40.5`); installed tags are `qwen3:1.7b` and `qwen3:4b-q4_K_M`. The check used only `/api/version` and `/api/tags`; no prompt was generated.
- Windows reports its current firewall profile as Public with firewall disabled, and the Ollama TCP port is listening on the Wi-Fi interface. The phone was not visible to `adb devices -l`. The previously reported phone address `192.168.8.6` did not answer ping. A wireless-debugging service briefly advertised `192.168.8.17:45471`, but its TCP port refused the connection; restarting ADB cleared that stale advertisement. The Ollama route is therefore verified from the PC only, not from the phone.

## 17 October 2026: current phone and local-model recheck

- The PC still has Wi-Fi IPv4 `192.168.8.16`. An `ollama.exe` process exists, but nothing is listening on TCP 11434 and a direct `/api/version` request to `127.0.0.1:11434` fails. Do not assume the local model is available until Ollama's API is listening again. Ollama was not started because the user previously stopped it to keep the PC responsive.
- `adb devices -l` is empty. A phone on the same Wi-Fi may still use direct LAN access without ADB; ADB is required for installing/debugging the APK and for the optional reverse tunnel.
- Fresh Gradle invocation completed successfully for `:app:testDebugUnitTest`, `:app:assembleDebug`, and `:app:lintDebug`; tasks were up to date. The current saved unit-test XML reports 349 tests across 103 suites, with 0 failures, 0 errors, and 0 skipped. Lint reports 0 errors and 84 warnings. The debug APK remains `android/app/build/outputs/apk/debug/app-debug.apk` (105,867,298 bytes; built 04:21 SAST).
- No fresh phone browser/API check or on-device voice check has been received. Do not describe the latest phone-to-PC route or wake behavior as currently verified.

## 17 October 2026: wireless phone restored and local route tested

- The Honor CRT-NX1 is now visible through ADB wireless debugging. Two mDNS transport entries resolve to the same Android serial (`AYAV6R3707021141`). Updating with `adb install -r` preserved the installed app data; the installed package's `lastUpdateTime` advanced to 07:05 SAST. The installed `base.apk` was pulled back and its SHA-256 exactly matches the workspace APK: `5C93E754646EA8A0B4783C505742DE8B7A358FE600EA3DFF69C2E24DA32E61D4`.
- Android reports `RECORD_AUDIO` and `POST_NOTIFICATIONS` granted. From the phone's Android shell, `toybox nc -z -w 3 192.168.8.16 11434` exited 0, proving the phone can open a TCP connection to Ollama's port. The PC-side `/api/version` and `/api/tags` calls return Ollama 0.40.5 and `qwen3:1.7b`, `qwen3:4b-q4_K_M`; no generation was sent.
- Added `start_phone_ollama.ps1` for optional on-demand PC hosting. It selects a private IPv4 address, reports existing models when the API is already reachable, can start `ollama serve` bound only to that address when needed, and supports `-CheckOnly`. It does not change persistent environment variables, stop a process, or edit firewall rules. PowerShell parsing and `-CheckOnly` both passed; the current check found the existing Wi-Fi endpoint and models.
- The phone screen was on the keyguard during the check. It has no built-in `wget` command, so only TCP reachability—not the phone's HTTP response or Aura's Settings connection test—is confirmed. The user needs to unlock the phone before in-app settings and hands-free behavior can be inspected. Acoustic wake and spoken response still need a user speech check.

## 17 October 2026: bypass local proxy for Ollama helper checks

- The PC's configured HTTP proxy caused inconsistent `Invoke-RestMethod` results for its private Ollama address. `start_phone_ollama.ps1` now uses a direct HTTP request with proxy use disabled for `/api/version` and `/api/tags`.
- Verification: PowerShell parser passed; `start_phone_ollama.ps1 -CheckOnly` consistently reported Ollama 0.40.5 at `http://192.168.8.16:11434` and both installed Qwen models. Direct, no-proxy PC requests to `/api/version` and `/api/tags` also succeeded. No model generation was sent and the script did not start or stop a service.
- Phone-side network probe: `toybox nc -z -w 3` returned exit 0 for `192.168.8.16:11434` and exit 1 for closed control port 11435. This confirms phone-to-PC TCP reachability, not an HTTP response or the Aura settings flow.
- The debug APK was updated on the Honor phone with data preserved; its installed `base.apk` SHA-256 matches the current workspace APK exactly. Android reports microphone and notifications permissions granted. The phone is still locked, so Aura's in-app model selection, wake listener, and actual spoken conversation have not been exercised yet.
- A later service check while the phone remained locked found no Aura process and no active `WakeWordService`. Wake listening is therefore not active at that moment. The saved wake toggle and any startup error cannot be distinguished until Aura is opened and its settings/status are visible.

## 17 October 2026: shorten local Ollama chat connection failure

- Ollama now uses a dedicated HTTP client with an 8-second connection timeout; its 10-minute read timeout remains intact for slow model generation. The shared HTTP client used by hosted providers retains its existing timeout, so a stopped local server should yield to configured provider fallback sooner without cutting off a local model that is responding slowly.
- Verification: `OllamaHttpTimeoutPolicyTest`, `OllamaRepositoryProbeTimeoutTest`, and `ProviderChatRouterTest` passed (5 tests total, 0 failures/errors/skips). `:app:assembleDebug` succeeded. The updated APK was installed on the connected Honor CRT-NX1 with app data preserved (package `lastUpdateTime` 17:16 SAST).
- Runtime state at verification: the phone's saved wake phrase setting is off, so `WakeWordService` is not running; the Vosk model is packaged and microphone permission is granted. The PC has no listener on port 11434, and Ollama was not started. Live cloud fallback, local generation, wake acoustics, and spoken replies remain unverified.
- Follow-up regression audit: corrected the ElevenLabs voice-picker test to expect the name-first label and assert its male metadata. The complete Android suite now passes (376 tests across 110 suites, 0 failures/errors/skips); `:app:lintDebug` reports 0 errors and 86 findings. The product APK did not change after its successful build/install; only the test expectation changed.

## 17 October 2026: current hands-free and local-model audit

- ADB currently sees the Honor CRT-NX1. The installed `com.aura.ai.debug` package is version 1.0.0 (last updated 17:16 SAST); `RECORD_AUDIO` and `POST_NOTIFICATIONS` are granted. The installed APK SHA-256 matches `android/app/build/outputs/apk/debug/app-debug.apk` (`45b890bd26b54a2d801714e2b5f20bb96062d2c137d4f5933eb304972b83b246`). No Aura process or `WakeWordService` was running during this check, so acoustic wake and spoken conversation were not tested.
- The on-demand helper's `-CheckOnly` check now reports Ollama 0.40.5 reachable at `http://192.168.8.16:11434`, but `/api/tags` returned no installed models. No model was started or downloaded, and no prompt was generated. Aura's local provider therefore has a reachable host but nothing to select until a model is installed on the PC.
- A fresh Gradle test/build attempt did not start: Windows denied access to the default Gradle wrapper lock file under `C:\Users\shawn\.gradle\wrapper\dists\gradle-9.6.0-bin`. No source change was made after the previously recorded successful build and 376-test run. A fresh verification still requires a writable Gradle cache or an available Gradle installation.

## 17 October 2026: install an Ollama model from Android Settings

- Added an explicit model-download flow in the Android Ollama Settings section. When the PC is reachable, the user can enter an Ollama model name (default `qwen3:1.7b`) and tap **Download to PC**. Settings streams the host's status and byte progress, lets the user cancel, reports server errors, then refreshes installed models and selects one if needed. The refresh control is disabled during a pull to avoid overlapping requests. It does not download automatically; the screen tells the user that the model uses PC storage and internet data.
- The repository validates model names before sending a request, streams Ollama's NDJSON `/api/pull` progress, maps API errors to the UI, and cancels the HTTP request when the user cancels. Ollama documents that a cancelled pull can resume when started again.
- Verification: the focused unit tests passed (11 total across model-name validation, progress/error parsing, cancellation of the underlying HTTP call, and Ollama probe timeouts; 0 failures/errors). The final `:app:assembleDebug` succeeded after the progress-bar API and refresh-control updates. The APK SHA-256 is `493A1F5AF16A2B53EC0E7B7999D9CA22D9C1D740531B468D69A5ACEBB03CFC8D` (105,708,467 bytes, built 18:50 SAST). `:app:lintDebug` was started but stopped after extended high CPU use; lint is unverified. The Honor phone is still absent from ADB, so this build has not been installed or tried on the handset.
- Current external dependency state remains: Ollama 0.40.5 is reachable at `http://192.168.8.16:11434`, but it currently reports no installed models. The model-pull flow addresses that missing setup when the updated APK is installed and opened; no model download was initiated in this audit.

## 17 October 2026: clearer voice selection and microphone echo cancellation

- The Settings voice picker now sorts voices into Male voice, Female voice, and Voice type unknown groups, puts the type label before each voice name, and marks Android's system default as following the phone's voice setting. ElevenLabs entries use the same type-first labels.
- The hands-free Vosk microphone now attempts Android AcousticEchoCanceler on its AudioRecord session while Aura speaks, keeping the existing transcript echo filter when AEC is unavailable. Android documents attaching AEC to the AudioRecord session ID; the pinned Vosk 0.3.75 AAR lacks the newer public getter, so this implementation uses a guarded fallback to its recorder field and logs if attachment cannot be enabled.
- Verification: `:app:assembleDebug` succeeded; the focused `SpeechEchoMatcherTest`, `WakeWordBargeInPolicyTest`, and `VoiceStateManagerTest` suites passed (12 tests, 0 failures/errors/skips); and the updated APK installed successfully on the connected Honor CRT-NX1. APK size: 105,283,492 bytes; SHA-256: `42B382847E1A833431B4281B4773B49D340AE0330D11F0BAF6ADA6D83C573D10`. The device had no active `WakeWordService` after installation, so AEC availability and acoustic wake/interruption behavior are not runtime-verified yet.
- Generated Hilt code confirms the chat screen and Android service receive the same singleton `VoiceStateManager`; that was not the cause of the reported voice problem.

## 17 October 2026: recover phone Ollama connection before a model is installed

- Read the connected phone's saved settings: provider is `OLLAMA_CLOUD`, local model selection is `qwen3:1.7b`, and the saved PC address is `http://127.0.0.1:11434`. There is no ADB reverse/forward tunnel mapping, so that loopback endpoint is stale for the phone. The PC Ollama server is listening at `192.168.8.16:11434`; the phone successfully opened a TCP connection to it. The PC's `/api/tags` response is HTTP 200 with an empty `models` list.
- Fixed Settings fallback so an unreachable saved ADB loopback route can switch to a verified PC Wi-Fi endpoint even when Ollama has no models yet. Settings now reports that the host is connected but needs a model. It preserves an ADB tunnel that still works when the LAN fallback also has no models.
- Verification: `OllamaSettingsDiscoveryPolicyTest` passed all 16 tests (0 failures/errors/skips); `:app:assembleDebug` succeeded; the debug APK installed successfully on the connected Honor CRT-NX1. APK size: 105,283,909 bytes; SHA-256: `769EB58BE4CDE345C038BE73045207E4397D2F0AC0BEEA2D1D14B9FAD2E22E36`.
- The current provider remains Ollama Cloud. Local endpoint recovery will be exercised when the user switches the provider to Local PC or taps **Connect & test**. No model was downloaded or started, and local chat remains unavailable until a model is installed on the PC.

## 17 October 2026: preview voices before selecting them

- Kept the type-first picker labels (Male voice / Female voice / Voice type unknown, followed by the voice name and provider) and added a **Preview** action to every voice row. A preview temporarily selects that voice, speaks a short sample, and restores the user's saved voice afterward; the picker prevents changing voices while a sample is playing. ElevenLabs previews are marked as using account credits.
- Updated the voice-list regression test to check the type-first label and verify the temporary voice is restored. The focused test passed, then the full Android unit suite passed: 385 tests across 112 suites, 0 failures/errors/skips. `:app:assembleDebug` succeeded. Installed the resulting debug APK to the connected Honor CRT-NX1 while preserving app data. APK SHA-256: `3BB7F7E53B48CF4DF32FF98ADB24799131B328FD3CF16ACAC14C29E08AFDC5C5`; Android reports `lastUpdateTime=2026-10-17 20:12:13`.
- Runtime preview playback has not yet been tried on the handset. A custom deep cinematic voice can be generated in ElevenLabs Voice Design and then loaded in Aura; the picker itself currently lists and previews saved voices rather than creating a new voice.

## 17 October 2026: handset wake state after voice-picker update

- Rechecked the Honor CRT-NX1 after installing the voice-picker APK. The app update is present and the microphone permission is allowed, but the persisted `wake_word_enabled` preference is `false`; no `WakeWordService` is running and ChatGPT is the foreground app. This explains why the phone is not currently listening. No microphone was started during this check, so wake accuracy and voice playback still need a user-initiated listening session.

## 17 October 2026: full-suite and current local-model audit

- The current source passes the full Android unit suite: 385 tests across 112 suites, 0 failures/errors/skips. The latest installed APK remains the voice-picker build above.
- Current PC Ollama responds at `http://127.0.0.1:11434/api/tags` with HTTP 200 but an empty `models` list. The phone still selects `OLLAMA_CLOUD`; its stored local URL is `http://127.0.0.1:11434`, which is phone loopback and cannot reach the PC directly. No model was downloaded or started. The Settings route fallback and explicit **Download to PC** flow are in the app, but the on-device local chat path still needs the user to select Local PC, test the connection, and install a model.

## 17 October 2026: make downloaded local models directly selectable

- Added a **Use local Ollama for chat** action beside the installed-model list when Aura is currently using a hosted provider. The action keeps provider choice explicit, calls the existing connection test and LAN fallback, and does not switch automatically when a model is downloaded.
- Verification: full Android suite passed again (385 tests across 112 suites, 0 failures/errors/skips) and `:app:assembleDebug` succeeded. APK SHA-256: `3689B24DFB3B07D9AC28EC63B6EDA9DA870E8760D9A2F8C25965D60B8BD5AC15` (105,286,259 bytes; built 20:27 SAST). The attempted install did not proceed because ADB had lost the phone; the wireless-debugging service advertisement refused the connection. The last confirmed installed APK remains the voice-picker build from 20:12 SAST.
- A later wireless-debugging check still found no attached device, so the update remains uninstalled. `:app:lintDebug` was attempted with two workers but stopped during analysis after several minutes at roughly 1.4 GB Java memory use; no lint result was produced.

## 17 October 2026: keep the selected custom voice when applying the deeper preset

- The deeper cinematic voice preset now preserves the currently selected male voice, including a saved ElevenLabs voice. If the selected voice is not male, it chooses an available male option; if none exists, it uses the system default. This avoids unexpectedly replacing a custom narrator with the first phone voice.
- Added focused policy coverage for preserving a custom male voice, choosing a male option from another selected voice type, and falling back to the system default when no male option exists.
- Verification: the focused `SpeechVoicePresetPolicyTest` passed all 3 cases; `:app:assembleDebug` succeeded. APK: `android/app/build/outputs/apk/debug/app-debug.apk` (105,286,042 bytes; built 21:12 SAST; SHA-256 `D6962DD1632992D6B746D8D8BA37F0FF1F3276CAE43AB64837F64B24E5549DF0`).
- ADB still lists no attached handset. Wireless debugging advertised `192.168.8.17:45471`, but the connection was refused. This APK has not been installed; voice behavior remains unverified on the phone.

## 17 October 2026: prevent the wake acknowledgement from being captured as a command

- Fixed a hands-free race in `WakeWordService`: while Aura says “I'm listening,” Vosk partial speech is no longer handed to Android's second speech recognizer. Those partials can still trigger the existing interruption logic; command capture resumes after the acknowledgement ends. This prevents the acknowledgement audio from being treated as the user's request.
- Added a small routing policy and regression tests. The focused wake-policy, barge-in, and wake-phrase suites passed (15 tests total; 0 failures or errors). `:app:assembleDebug` succeeded.
- Updated APK: `android/app/build/outputs/apk/debug/app-debug.apk` (105,286,042 bytes; built 21:29 SAST; SHA-256 `914E993A969A99472CF2076496F9896AC576AE75DA23ACA252D71FC81F772C4A`).
- `adb devices -l` still lists no phone. The updated APK has not been installed and speech recognition, acknowledgement echo, and interruption still need a live handset check.

## 17 October 2026: PC web app local model discovery and fallback

- Confirmed downloaded models are already in `C:\Users\shawn\.ollama\models`: `qwen3:1.7b` and `qwen3:4b-q4_K_M`. No re-download is needed. The PC Ollama endpoint at `192.168.8.16:11434` exposes both; loopback returned an empty list, so the web server now resolves its Ollama endpoint from `OLLAMA_BASE_URL` or `OLLAMA_HOST` rather than assuming phone/loopback addressing.
- The web settings now scan models on app open, use the exact installed Qwen tag when migrating the old `qwen3:4b` name, explain an empty Ollama list without telling the user to download again, and offer automatic fallback to another saved provider. A provider has 45 seconds to return response headers and begin its reply; the original choice stays selected and is retried on the next message. The UI discloses that cloud fallback sends the message online and may incur usage charges.
- Verification: `npm run typecheck` passed; the dev app at `http://localhost:3005` returns HTTP 200; `/api/ollama/models` lists both Qwen models. A short request through Aura's local chat route returned `local model works` using `qwen3:1.7b`; the model was unloaded afterward (`/api/ps` returned no loaded models).
- `npm run build` compiled successfully but stopped at Next's type-check worker launch with Windows `spawn EPERM`; the standalone typecheck passed. The web dev server is running on port 3005. Cloud fallback was not triggered during testing, to avoid an unrequested paid call. Zoho mail is not integrated; the Android Gmail connector does not connect to Zoho.
- Android build verification was stopped because Kotlin's compiler daemon failed and the in-process fallback stalled. No current APK or phone install was verified from this turn.

## 18 October 2026: recover hands-free after Android kills the app process

- `WakeWordService` now returns `START_STICKY`, allowing Android to recreate the opted-in foreground listener after process death. The recreated service still loads the saved wake setting and checks microphone permission before starting capture; it stops itself if either requirement is missing. This corrects the earlier `START_NOT_STICKY` behavior that left wake listening off until Aura was reopened.
- Verification: `WakeWordStartupTest`, `WakeWordBootPolicyTest`, and `WakeWordRetryPolicyTest` passed (6 tests, 0 failures/errors/skips); then the full Android suite passed 400 tests across 117 suites (0 failures/errors/skips). `:app:assembleDebug` succeeded in 13m 6s. APK size: 105,392,828 bytes; SHA-256: `5B9F21E4259AB73122FDF791F8132256882646A5E35FAB1FCAE3C8D261A15739`.
- Installed the updated APK to the connected Honor phone with `adb install -r`; package data was preserved and `lastUpdateTime` advanced to 03:18:48. Android stopped the prior wake service during package replacement. The manifest still registers `WakeWordBootReceiver` for `MY_PACKAGE_REPLACED`, and Android reports `POST_NOTIFICATIONS` granted, but no resume notification or receiver log was observed after installation. Reopening Aura is still required to start the updated microphone service; automatic update-resume prompting needs investigation.
- Before installation, Android reported Aura's foreground listener running but its audio capture silenced while ChatGPT held a `VOICE_COMMUNICATION` recording. The phone remains in ChatGPT, so I did not foreground Aura or test wake acoustics/interruption; automatic sticky restart on the updated APK is still unverified.

## 18 October 2026: make the post-update wake reminder work before unlock

- The connected phone currently grants Aura microphone permission, but no `WakeWordService` is running after the APK update. Android does not allow this app to silently start a microphone foreground service from the update receiver, so the app must show a quiet prompt and wait for the user to open Aura.
- Made `WakeWordBootReceiver` Direct-Boot aware. It reads only a device-protected boolean opt-in before unlock; when credential storage is available it reads the existing DataStore value and refreshes the mirror. The SettingsRepository writes the mirror when the user changes hands-free, and MainActivity migrates existing saved settings on resume. The receiver never starts the microphone service.
- Added two policy tests covering locked-device and unlocked/legacy-setting behavior. Verification: the focused `WakeWordOptInPolicyTest` and `WakeWordBootPolicyTest` run passed (5 tests, 0 failures/errors); `:app:assembleDebug` succeeded in 3m 59s. APK size: 105,392,828 bytes; SHA-256: `A561705F4520C7ADB817EF7FF36E559C080EA84491A9F4003B65C9FB8DE7D384`.
- The wireless ADB session disappeared during the build. Android mDNS advertised `192.168.8.17:45471`, but reconnect was refused, so this APK was not installed and the notification behavior remains unverified on-device. The last confirmed phone install is still the 03:18:48 build above.

## 18 October 2026: audit the Android local-model connection path

- Rechecked endpoint validation, LAN fallback, installed-model selection, and provider routing. Focused tests for `OllamaEndpointPolicyTest`, `OllamaRepositoryEndpointValidationTest`, `OllamaRepositoryChatLanFallbackTest`, `ProviderChatRouterTest`, `ProviderFallbackPolicyTest`, and `OllamaSettingsDiscoveryPolicyTest` passed; Gradle completed in 50 seconds with 32 tasks up to date.
- The phone's wireless ADB service still advertises `192.168.8.17:45471`, but no device is attached and reconnect is refused, so the APK cannot be installed or the phone's model route checked live.
- The PC's local `/api/tags` endpoint answered with zero models. A LAN-address request could not be verified because the PowerShell request was routed to a local proxy and refused. `ollama list` then reported a locked `app.log`, timed out waiting for its server, and the later port check showed no listener. This command may start Ollama itself; avoid repeating it. No `ollama serve`, model download, or model load/unload command was run.
- Broader verification after the focused suites: the full Android unit suite passed 402 tests across 118 suites (0 failures, errors, or skipped tests) in 1m 34s. The build used the existing APK output; no new source was edited during this broader test run.
- Current verified conclusion: Aura's app code accepts a real PC Wi-Fi host and handles the common loopback/emulator-address errors. Live phone-to-PC access and model visibility remain unverified until the phone reconnects and Ollama exposes the installed model through its HTTP API.

## 18 October 2026: reinstall the latest Android build after handset reconnect

- The Honor CRT-NX1 reconnected to wireless ADB. The latest debug APK (SHA-256 `A561705F4520C7ADB817EF7FF36E559C080EA84491A9F4003B65C9FB8DE7D384`) installed successfully with app data preserved; Android reports `lastUpdateTime=2026-10-18 04:27:13`. `RECORD_AUDIO` and `POST_NOTIFICATIONS` remain granted.
- The direct-boot mirror reports the saved hands-free opt-in is `true`. After package replacement, Android had no active `WakeWordService`; the quiet Aura resume notification (ID 4243) is present. Opening Aura via ADB did not leave it in the foreground; the phone was back in another app. A direct shell start of the non-exported service was correctly refused, and no microphone service was started that way.
- Verification: `:app:testDebugUnitTest` and `:app:assembleDebug` both completed successfully (Gradle reported all tasks up to date). The handset install is verified, but wake detection, speech recognition, barge-in, and reply playback were not acoustically tested; the app was not left foregrounded with its listener active.

## 18 October 2026: verify handset wake standby and locate the phone's Qwen models

- The Honor CRT-NX1 is connected over wireless ADB. Aura's `WakeWordService` is running as a foreground microphone service (notification ID 4242); its status says `Ready quietly in the background. Say Yo, yo, yo to start.` With the phone screen asleep, AudioFlinger still shows an active 16 kHz record track on Aura's audio session (12361) and an effect chain on that session. This verifies background screen-off capture, but not acoustic wake recognition or a spoken AI reply.
- ADB exposed the same phone twice, with one mDNS alias suffixed `(2)`. Updated `connect_phone_ollama.ps1` to group duplicate aliases while leaving distinct phones selectable. It now creates the reverse mapping before checking Ollama and never starts Ollama. If the tunnel reaches an empty instance, it runs `start_phone_ollama.ps1 -CheckOnly` to find the PC Wi-Fi endpoint. PowerShell parsing, duplicate-alias grouping, and a live helper run passed.
- The PC has two pre-existing Ollama processes. `http://127.0.0.1:11434/api/tags` reports no models, while `http://192.168.8.16:11434/api/tags` reports `qwen3:1.7b` and `qwen3:4b-q4_K_M`. Both `/api/ps` endpoints report no model currently loaded. The phone is `192.168.8.17/24`; a phone-side TCP probe succeeded, and a phone-side HTTP GET to `/api/tags` returned HTTP 200 with both Qwen models. Configure Aura with `http://192.168.8.16:11434`; entering a non-loopback address turns off the ADB-tunnel toggle. The provider/address have not been changed in the app yet. No model inference was run, and no Ollama process was started by this work.
- A direct `ollama list` attempt timed out because the CLI could not open its locked log. No new Ollama process appeared; the two processes above predate that attempt. Avoid repeating the CLI command while the log remains locked.
- Latest `connect_phone_ollama.ps1` run confirms the empty ADB-loopback Ollama is not the model host; it now probes the PC Wi-Fi endpoint even when loopback is empty or offline and found both Qwen models at `192.168.8.16:11434`. This used `/api/version` and `/api/tags` only; it did not start a server or load a model. The phone remains asleep, so Aura's saved endpoint/provider have not been changed.
- The phone's system locale is `en-ZA`. The speech code already retries `en-ZA`, then `en`, then the recognition service's default, and falls back to bundled English Vosk for language error 12. This path is covered by policy tests; an actual spoken command/response still needs a live user test.
- Fresh verification: forced `:app:testDebugUnitTest` and `:app:assembleDebug` completed successfully in 9m 48s. All 402 tests across 118 suites passed (0 failures, errors, or skips). Debug APK SHA-256: `4BC210FDC456D19501EAE7E9FF728F8D1EB65EEB06853F1260B4E3625A6928A1`. The Kotlin build emitted existing annotation/deprecation warnings and packaged native libraries it could not strip.

## 18 October 2026: current handset model connection and RVC status

- The Honor CRT-NX1 is currently visible over wireless ADB. Aura's on-device settings are saved as provider `OLLAMA`, host `http://192.168.8.16:11434`, and model `qwen3:1.7b`; this supersedes earlier notes saying those settings had not been changed. The PC check-only helper sees Ollama 0.40.5 and models `qwen3:1.7b` and `qwen3:4b-q4_K_M`. A phone-side TCP check to port 11434 succeeded. No inference was run, so response latency and a live answer remain unverified.
- Aura's local-model host is the PC's LAN address; the model files remain on the PC. The prior saved URL/provider do not need changing. The phone screen is asleep, so no app UI was opened for this check.
- The RVC source checkout is under `tools/rvc-server/rvc-server`; its server reads `.pth` weights from that checkout's `models` folder. The installed runtime is also present under `%LOCALAPPDATA%\AuraRVC`. The top-level `rvc-server` folder is an older duplicate and should not be started directly.
- Android DI binds the production finance, demo-trading, and GitHub interfaces to `StatementFinanceRepository`, `BinanceDemoTradingRepository`, and `GitHubCodingRepository`; the similarly named mock repositories are not wired into those production bindings.
- No app source changed during this audit; no Gradle build was rerun. Acoustic wake detection, a generated local-model reply, RVC conversion with a real model, and hands-free interruption still need runtime verification.

## 18 October 2026: let users trade local-model memory for speed

- Fixed the Ollama request contract: `keepAlive` had no `@SerialName("keep_alive")` and chat requests never set it, so Aura left model retention to the Ollama server. Aura now sends `keep_alive: "0"` by default, unloading the local model after each reply, or `keep_alive: "10m"` when the new Settings switch is enabled. Hosted Ollama Cloud requests omit this local-PC memory setting. Official API docs confirm `0` unloads immediately and timed values keep a model loaded.
- The Settings switch is **Keep the PC model warm for 10 minutes**. It explains the tradeoff between faster follow-up replies and PC memory use. The stored default is off, matching the user's prior PC-speed preference.
- Verification: `OllamaRepositoryCancellationTest` (5 tests) and `OllamaChatRequestSerializationTest` (1 test) passed; `:app:assembleDebug` succeeded. The build took 15m 27s because shared Gradle/Kotlin daemon directories were inaccessible, so it used the in-process fallback. APK SHA-256: `BE2062677F85799F71A7B3540E54EFB981B85D27E2F896B63EF2019C5E5C195D` (105,402,022 bytes).
- Installed the APK on the connected Honor CRT-NX1 with `adb install -r`; app data and the saved local Ollama provider, PC address, Qwen model, wake opt-in, and microphone permission remain present. Android stopped the old wake service during replacement. The quiet update reminder is posted (notification 4243, **Resume hands-free listening**). Starting Aura from ADB while the display was asleep left the activity resumed but did not restart the microphone service; Android showed the lock screen, so it was not bypassed. The phone needs a normal unlock-and-tap on the reminder to resume listening. The display was returned to sleep; no spoken wake/chat test was run.
- A direct local API check with `think=false` returned the expected answer in 12.7 seconds cold; Ollama unloaded the model afterward (`/api/ps` returned an empty list). This verifies Qwen and the faster request mode at the PC API level, but not a full chat from Aura on the phone.
- Fresh handset recheck: wireless ADB still sees the Honor twice as aliases for one device. The phone remains on the lock screen, `WakeWordService` is not running, and quiet notification 4243 is still posted with its tap target pointing to Aura. A phone-side HTTP GET to `http://192.168.8.16:11434/api/tags` returned both installed Qwen models; no inference was sent and no model was loaded. The PC loopback address `127.0.0.1:11434` returns an empty model list, so the phone's saved LAN address is the correct model host. Hands-free audio behavior still requires unlocking and opening Aura for a live check.
- Follow-up phone-side inference check: sent one short request to the PC's `qwen3:1.7b` API with `think=false` and `keep_alive: 0`. It returned `Local phone test passed.` in 26.9 seconds (24.2 seconds model load); the phone then queried `/api/ps` and received `{"models":[]}`. This verifies the handset-to-PC model request and immediate unload at the Ollama API level, not Aura's in-app chat UI. The test did not start Ollama or leave a model loaded.

## 18 October 2026: retry hands-free when Aura gains focus after unlock

- Fixed a resume lifecycle gap in `MainActivity`: Android may leave Aura `RESUMED` behind the keyguard and then grant it window focus on unlock without another `onResume()`. Aura now checks for wake startup on both resume and window-focus gain, and only starts the microphone foreground service when the activity has focus and the keyguard is clear. It still honors the saved opt-in and microphone permission. The quiet reminder text now tells the user to unlock and tap the reminder.
- Verification: `WakeWordStartupTest` passed (1 test, no failures/errors); `:app:assembleDebug` succeeded. The build needed its in-process Kotlin fallback because the shared Kotlin daemon temp directory is access denied. APK SHA-256: `B940070AAA8D22AB260DA458FD5013B0A1E869A7E93D9FAC45757AA16596A749` (105,513,189 bytes).
- Installed the APK with `adb install -r`; package `com.aura.ai.debug` reports `lastUpdateTime=2026-10-18 06:16:05`. The handset remains locked, with no `WakeWordService` running. No update reminder notification is currently posted, so open Aura normally after unlocking; actual focus-triggered service startup and acoustic wake detection still require a live unlock test.
- Rechecked the post-install handset state: `WakeWordBootReceiver` is registered, the device-protected wake opt-in is `true`, and both `RECORD_AUDIO` and `POST_NOTIFICATIONS` are granted. The Honor launcher is the resumed activity behind the lock screen; no Aura service or Aura reminder notification is active. The phone needs to be unlocked and Aura opened from its app icon to verify the focus-triggered restart.
- Follow-up regression check: the complete Android unit suite passed all 404 tests across 119 suites (0 failures, errors, or skips) against the updated source.

## 18 October 2026: recheck handset wake flow and media generation contracts

- Wireless ADB sees the Honor CRT-NX1 under two aliases for the same device. The current debug package is installed (`lastUpdateTime=2026-10-18 06:16:05`), but Android is still on the lock screen; no `WakeWordService` or Aura resume notification is active. Do not foreground or unlock the phone through ADB. The user must unlock it and open Aura before a live microphone check can run.
- Static voice-path audit: standby uses bundled Vosk; the selected trigger is `Yo, yo, yo` with Vosk homophones `yoh`, `you`, and `yoo`; command capture switches to Android SpeechRecognizer and falls back to bundled English Vosk. During speech, the service keeps Vosk active for barge-in and applies Android acoustic echo cancellation plus transcript matching. No code-only cause for the reported self-interruption was established; confirm the microphone session and acoustic behavior on the unlocked handset before changing this path.
- Media API audit: current OpenRouter image catalog contains `google/gemini-3.1-flash-lite-image`, and the OpenRouter model page lists `google/veo-3.1-lite`. The repository calls the unified image endpoint and asynchronous video submit/poll/content endpoints. Image-to-video currently accepts a public HTTPS first-frame URL; video settings are fixed to silent 720p, 16:9, 4/6/8 seconds. This limitation is disclosed in the Creations screen.
- No source code changed and no tests/build were run during this audit. The prior full Android unit suite and debug APK build remain the latest successful code verification; live wake recognition, barge-in, and spoken reply remain unverified on-device.

## 18 October 2026: verify ElevenLabs saved-voice loading path

- The app calls ElevenLabs `GET /v2/voices` with `voice_type=saved`, `page_size=100`, and `next_page_token` pagination, then maps the returned `voices`, `has_more`, and `next_page_token` fields into selectable male/female/unknown voice options. This matches the current official List voices contract. The user key remains in the app's encrypted settings and was not read or printed.
- Focused local verification passed: `ElevenLabsSpeechServiceTest` (6 tests) and `SettingsElevenLabsAutoLoadTest` (1 test), with zero failures/errors/skips. Coverage includes the read-key header, pagination, permission error message, speech generation request, cancellation, and automatic Settings loading from a saved key.
- This does not prove the user's live account/key returns voices. The handset remains locked, so the live request and any account-specific response are still unverified. No Android source code changed; no APK build was needed for this test-only audit.

## 18 October 2026: add explicit phone flashlight and media-volume controls

- Added a phone hardware tool for flashlight on/off and reading or setting music/media volume. It uses Android's CameraManager torch API and AudioManager media stream; it never captures camera data and does not alter call, ringtone, or alarm volume. Tool responses report Android's observed result rather than assuming a request succeeded.
- Added a separate **Flashlight control** permission action under More > Assistant access. Android requires CAMERA permission for the flashlight API; the screen explains Aura uses it only for the LED. Declared the optional flash hardware feature and normal audio-settings permission so phones without a flash remain installable.
- Registered the tool in Hilt and added agent-routing instructions for explicit flashlight and media-volume requests. Device capability check on the connected Honor CRT-NX1 reports Android API 35 and `android.hardware.camera.flash`.
- Focused unit tests passed: `PhoneHardwareToolTest` (6), `ElevenLabsSpeechServiceTest` (6), and `SettingsElevenLabsAutoLoadTest` (1), with zero failures/errors/skips. The debug APK assembled successfully.
- Installed the updated `com.aura.ai.debug` APK on the connected Honor phone with existing app data preserved (`lastUpdateTime=2026-10-18 07:09:35`; SHA-256 `7B27F906C9D512A96C20926CA4ECF4F83C201BAEB41BFA7D6ED98B415B588ADA`). The phone remains on its lock screen; the user must unlock and open Aura to grant flashlight permission and try live flashlight/volume actions. No live hardware command was sent.

## 18 October 2026: let explicit interruption phrases pass speech-echo filtering

- Fixed the hands-free barge-in path so short, clear commands such as “stop”, “no”, “wait”, “cancel”, “hold on”, and “forget that” are not discarded just because those words also appear in Aura's current reply. The two-stable-partial debounce remains in place for partial-result interruptions; final transcripts use the same explicit-command exception.
- Targeted tests passed: `WakeWordBargeInPolicyTest` (4) and `SpeechEchoMatcherTest` (4), zero failures/errors/skips. `:app:assembleDebug` succeeded.
- Installed the updated debug APK on the connected Honor phone with existing app data preserved (`lastUpdateTime=2026-10-18 07:32:52`; SHA-256 `715EFD7630AFA5E328A092A563CD337497C3A2D7836E9482913B08F428F4E5D5`). The phone remains on the lock screen, so microphone startup, spoken reply, and real acoustic interruption still need an unlocked handset check.

## 18 October 2026: verify automatic model-provider fallback

- Confirmed the chat router starts with the selected provider, then uses only providers with a configured model and saved API key. On a failed stream it clears partial output before retrying, and when automatic fallback is disabled it does not call the cloud route.
- `ProviderChatRouterTest` passed (2 tests, zero failures/errors/skips), including the local Ollama timeout to cloud response path and disabled-fallback behavior. This verifies routing logic, not a live request to the user's currently selected provider.
- The complete Android unit suite passed after the voice barge-in, phone hardware, and transcript completion changes: 416 tests across 121 suites, with zero failures/errors/skips. This full run completed in 2m 1s with all Kotlin/Java compile tasks up to date.
- Fresh handset permission check: `RECORD_AUDIO` and `POST_NOTIFICATIONS` are granted; `CAMERA` is denied (expected until the user enables flashlight access). The screen is still on the lock screen and no `WakeWordService` is running, so this does not verify live microphone or torch behavior.

## 18 October 2026: don't submit unfinished speech as a completed command

- Updated command capture to prefer Android's final transcript, use a partial as the command only after `EndOfSpeech`, and require the existing two-word fallback threshold when recognition fails before speech ends. This prevents a short live preview from being sent to the model as if the user finished speaking while retaining short final commands such as “stop”.
- Focused checks passed: `HandsFreeTranscriptMergerTest` (9) and `WakeWordBargeInPolicyTest` (4), zero failures/errors/skips. The debug APK assembled successfully.
- Installed the APK while preserving phone data (`lastUpdateTime=2026-10-18 08:07:52`; SHA-256 `10AE762CE8C3CCB4A7AEE8EB3DBA9F2AE7DD11D0BFD4986E52F116E28B0A97BA`). The phone is still on the lock screen, so real microphone/wake/interruption behavior remains unverified.

## 18 October 2026: show actionable speech-capture failures

- Fixed a hands-free error-reporting gap: when Android recognition and Aura's offline fallback both fail, Aura no longer hides the recognizer's failure behind the same generic “didn't catch that” message. Empty/no-match and microphone-permission failures get direct guidance; other diagnostic details are whitespace-normalized and capped at 160 characters.
- `SpeechRecognitionErrorMessagesTest` passed (6 tests, zero failures/errors/skips). `:app:assembleDebug` succeeded in 1m 49s.
- The full Android unit suite passed 419 tests across 121 suites, zero failures/errors/skips (1m 53s; compile tasks up to date).
- Installed the updated debug APK on the connected Honor phone with app data preserved (`lastUpdateTime=2026-10-18 08:38:16`; SHA-256 `001F18168BE4288EBCF80DE0412177C2AA3DFBEDCBB053FA86FF1AEC7EDB4EE8`). The handset is still locked and `WakeWordService` is not running, so live speech behavior remains unverified until Aura is opened after unlock.

## 18 October 2026: recheck voice prerequisites and microphone arbitration

- The connected Honor reports system locale `en-ZA`; Aura has `RECORD_AUDIO` granted and Android AppOps allows recording while the app is foreground. The screen remains locked and no `WakeWordService` is active, so this check cannot verify wake detection or speech capture.
- Confirmed the existing hands-free service registers an Android recording-configuration callback and checks `isClientSilenced` for Aura's Vosk audio session. If Android mutes Aura because another app owns the microphone, Aura sets a visible error and updates its quiet notification to tell the user to close that app's voice session. Prior device audio diagnostics observed this kind of microphone arbitration while ChatGPT Voice was active.
- Android speech capture tries the device locale (`en-ZA`) before falling back to the provider default. Aura's bundled offline fallback is the small Vosk US English model; the [official Vosk model catalog](https://alphacephei.com/vosk/models) lists that model but no South African English model. That may reduce accuracy only when Aura uses its offline fallback; it does not establish the cause of the current live recognition problem.
- Next live check: unlock the phone, end any other voice-call/voice-assistant session using its microphone, open Aura, and confirm the notification says it is listening before speaking.

## 18 October 2026: fresh Android verification and phone-to-PC model route

- Forced a fresh `:app:testDebugUnitTest` execution after recompiling the Android source. All 419 tests across 121 suites passed (0 failures, errors, or skips). `:app:assembleDebug` also succeeded. APK SHA-256 remains `001F18168BE4288EBCF80DE0412177C2AA3DFBEDCBB053FA86FF1AEC7EDB4EE8`; this matches the installed package.
- Wireless ADB currently sees the Honor CRT-NX1. Android reports Aura 1.0.0 installed, `RECORD_AUDIO` and `POST_NOTIFICATIONS` granted, and microphone AppOps allowed while foregrounded. The phone remains on the lock screen and `WakeWordService` is not running, so no acoustic wake, speech, reply, or interruption test was possible.
- From the phone itself, direct HTTP GETs to the PC Ollama host `192.168.8.16:11434` returned HTTP 200 for `/api/version` (`0.40.5`) and `/api/tags`. The phone can see `qwen3:1.7b` and `qwen3:4b-q4_K_M` over Wi-Fi. No model inference was run. The previously recorded Aura settings use `OLLAMA`, `http://192.168.8.16:11434`, and `qwen3:1.7b`; a live in-app test still requires unlocking and opening Aura.
- Fresh RVC check: Python PID 17692 (`%LOCALAPPDATA%\AuraRVC\Python310\python.exe`) owns the `127.0.0.1:7865` listener; `GET /models` returns HTTP 200 with an empty list. The RVC checkout's `models` folder has no `.pth` weights, and a scoped search of Downloads and the installed runtime found no RVC `.pth` model. The server is running, but vocal conversion cannot run until a compatible voice model is added to the configured models folder.

## 18 October 2026: live background wake-listener recheck

- Wireless ADB sees the Honor CRT-NX1; Aura debug process PID 18748 is running. `WakeWordService` is an Android foreground service with microphone type enabled, and its notification says “Ready quietly in the background. Say Yo, yo, yo to start.”
- Android AppOps reports Aura's microphone operation in `fgsvc` state, active for more than 34 minutes. Audio diagnostics show Aura's `VOICE_RECOGNITION` recorder started without being silenced. This proves background audio capture is active while the screen is asleep; it does not prove the wake phrase was recognized.
- The phone is currently asleep on the lock/notification layer. The notification still shows standby and no wake event has been observed. A live acoustic test still needs the user to say “Yo, yo, yo” followed by a short request while the listener is ready, then check whether the notification changes to listening/working and Aura responds.
## 18 October 2026: restore the phone's local Ollama model list

- Root cause: the Ollama desktop app had launched its server with `OLLAMA_MODELS=C:\Users\shawn\.qwen`, an empty store. The two Qwen manifests and all referenced model blobs are under `C:\Users\shawn\.ollama\models`; the persistent user environment already points there.
- The idle desktop app/server was replaced with a hidden `ollama.exe serve` process using `OLLAMA_MODELS=C:\Users\shawn\.ollama\models` and `OLLAMA_HOST=192.168.8.16:11434`. No model was loaded or downloaded.
- Verified PC `/api/tags` reports `qwen3:1.7b` and `qwen3:4b-q4_K_M`; `/api/ps` reports zero loaded models. The phone's own HTTP GET to `/api/tags` returned HTTP 200 with both models. The phone-to-PC route and model discovery are now working at the network/API level; the Aura Settings refresh and inference still need an on-screen app check.
- Updated `start_phone_ollama.ps1` to prefer the persistent user `OLLAMA_MODELS` path, apply it when launching a server, and explain a stale model-store mismatch when the live API is empty but local manifests exist. PowerShell parser validation and `-CheckOnly` both passed; the latter lists both Qwen models.
- The phone remains asleep with Aura's foreground wake listener in quiet standby. Its mic service is active; wake recognition itself has not been acoustically verified.
## 18 October 2026: restore and verify the PC web preview

- Started the existing Next.js 16.3.3 development app at `http://127.0.0.1:3005/` (loopback only). Direct HTTP returned 200 for the page.
- The web app's `/api/ollama/models` route returned both `qwen3:1.7b` and `qwen3:4b-q4_K_M` from the corrected Ollama server. CORS preflight for `POST /api/chat` returned 204 and allowed both `http://127.0.0.1:3005` and `http://localhost:3005` with `Content-Type`/`Authorization` headers.
- The server's `/api/ps` still reports zero loaded models; no inference was run. The phone remains asleep, so Aura's Settings refresh and live wake phrase still need handset interaction.
## 18 October 2026: handset connectivity and RVC runtime recheck

- The connected Honor is on Wi-Fi at `192.168.8.17`. A direct request from the phone to `http://192.168.8.16:11434/api/tags` returned HTTP 200 and listed `qwen3:1.7b` and `qwen3:4b-q4_K_M`. This verifies the phone-to-PC Ollama network route; no inference was run and Aura's on-screen provider/model selection was not changed.
- The managed RVC environment is installed under `tools/rvc-server/rvc-server/.venv310`. Its server had stopped, so it was restarted with the existing hidden launcher. `http://127.0.0.1:7865/models` now returns HTTP 200 with an empty model list. No compatible `.pth` voice model is installed, so the connection check can pass but conversion cannot run yet. The RVC server is loopback-only and currently serves the PC web app, not the phone app.
- Aura's Android microphone AppOps remain active, but the phone is asleep and no acoustic wake-phrase response was observed during this check.

## 18 October 2026: prevent speech echoes from cancelling Aura replies

- Tightened immediate interruption matching so a single-word command such as `no` must be the entire transcript; multi-word commands such as `stop talking` can still include follow-up words. This prevents Aura's own spoken reply starting with “No problem” from being mistaken for a user interruption and bypassing echo filtering.
- Added regression coverage for “no problem”, other replies beginning with “no”, standalone “no”, and echoed “no problem”. Focused `WakeWordBargeInPolicyTest`: 6 tests, zero failures/errors/skips.
- `:app:assembleDebug` succeeded. Installed and launched the updated debug APK on the connected Honor while preserving app data; APK SHA-256 `B6800FBCBB70BFFAD5765490657220A4ED1D8C2AFCA3C17AA37D0DEE9470A6BE`.
- The phone currently has NotificationShade in focus with Aura behind it, and its microphone AppOps are not currently marked running after the update. The new build is installed, but hands-free must be reactivated from an unlocked Aura screen before a live acoustic check can be completed.

## 18 October 2026: add reviewed GitHub source-change proposals

- Registered `github_create_code_change_pr`, which can apply exact create/modify/delete operations to a newly created `aura/code-*` branch and open a pull request. It does not write directly to the default branch or merge automatically; merging remains a separate explicit request.
- Added repository and tool tests for branch/PR contents, preflight validation, failure behavior, and credential protection. The focused suite passed: 5 tests, 0 failures/errors/skips.
- Added protections against reading or proposing local environment files, Android local settings, common credential files, keystores and private-key files. Content scans also reject recognized key formats and long credential assignments before reading a file into chat or proposing a write.
- `:app:assembleDebug` succeeded. Installed the updated debug APK on the connected Honor over wireless ADB with existing app data preserved. APK SHA-256: `23E3D7731901B79FE022FA0E957B51E7ACB0C4D8B530F502F13628B979FCAF44`.
- The handset is connected but asleep at the lock screen. No app launch or live GitHub account request was performed. This verifies the local mocked GitHub flow, not the user's saved token's permission to create branches or pull requests.

## 18 October 2026: restore explicit correction barge-in

- The focused voice-policy run exposed a regression: `no, check` was filtered as echo even though it is a clear user correction. It also verified that the plain replies `no problem` and `no, I can help with that` must remain echo-filtered.
- Added explicit correction prefixes after `no` (including `check`, `actually`, `wait`, `cancel`, and `i mean`) while keeping a lone `no` whole-transcript-only. Wake/barge-in tests now pass: 10 tests, 0 failures/errors/skips.
- `:app:assembleDebug` succeeded and the updated APK was installed on the connected Honor with app data preserved. APK SHA-256: `64E3C0F6E03A0B27AC426CC519B70DA92A28F0BE96E559F4E606EA82D18338A2`.
- Device checks show the saved wake opt-in is still true and the microphone permission is allowed, but `WakeWordService` is not active while the phone is locked after the update. Android requires Aura to be reopened while unlocked before the microphone foreground service can resume. No live acoustic test was performed.

## 18 October 2026: full Android regression suite after voice and GitHub updates

- Ran the full `:app:testDebugUnitTest` suite after the reviewed GitHub code-change feature and barge-in correction fix: 426 tests across 123 suites, 0 failures, 0 errors, 0 skipped.
- Current handset check: Honor remains connected over wireless ADB but asleep; wake opt-in and microphone permission are present, yet the microphone foreground service is not active after package update. Live wake and conversation remain unverified until Aura is opened while unlocked.
- Current RVC check: local `/models` endpoint returns HTTP 200 with an empty model list. The supplied server zip and Downloads folder contain no `.pth` voice model, so conversion cannot be tested yet.

## 18 October 2026: bound wait time before automatic provider fallback

- Automatic provider fallback previously passed the complete configured timeout to every provider; a slow first provider could delay the next option for up to the full setting. When another configured provider exists, Aura now caps that attempt at 30 seconds. The last available provider retains the user's full timeout, and selecting only one provider does not shorten it.
- Added routing tests for the 30-second fallback cap and the no-backup full-timeout case. Full Android suite passed: 428 tests across 123 suites, 0 failures/errors/skips.
- `:app:assembleDebug` succeeded; the updated APK was installed over wireless ADB with app data preserved. APK SHA-256: `F51E64E70C7DA8B43FDE36BE91B85D0D6FA33682E7F05CE90877C8BB716E1B05`.
- Live PC health check showed Ollama port 11434 actively refusing connections; no server was started by this check, respecting the user's earlier request to stop Ollama for speed. Automatic fallback behavior is covered by mock tests; live cloud fallback remains unverified on-device.

## 18 October 2026: make hands-free battery restrictions actionable

- Added a live battery-optimization status in Aura's voice settings. When Android battery optimization may constrain background listening, the user can open Android's allowlist settings; the status refreshes when they return to Aura. The setting is optional and does not override manufacturer-specific background limits.
- Verified the full Android unit suite: 428 tests across 123 suites, 0 failures/errors/skips. `:app:assembleDebug` succeeded using the project-local Gradle cache and in-process Kotlin compilation.
- Installed the updated debug APK over wireless ADB with existing app data preserved. APK SHA-256: `A5F3AC2302E93872E6B52FBB59A25DCA83303FDE9230B391C01BAF527A5F2BC5`; device package update time: 2026-10-18 21:23:24.
- The phone remains in another app; Aura's microphone foreground service is not currently active, so wake recognition and conversation were not acoustically verified after this update. Open Aura while the phone is unlocked to resume the opted-in listener.

## 18 October 2026: show live hands-free listener state in Settings

- Settings now displays the shared microphone-listener state (starting, ready, listening, speaking, stopped, or error) instead of implying the saved wake toggle proves the service is active. When stopped or failed, a Resume listening button retries while Aura is open.
- Focused status tests passed: 3 tests, 0 failures/errors. `:app:assembleDebug` succeeded.
- Installed the updated debug APK over wireless ADB with existing app data preserved. APK SHA-256: `267E1B90CD3C7F5BB575A21E3D4FE4940D844BC899E69DF6BFC2EC1F50628899`; device package update time: 2026-10-18 21:42:14.
- The phone remains in another app and Aura's microphone foreground service is inactive. The listener state UI is installed, but wake recognition and conversation still need an unlocked, in-app acoustic check.

## 18 October 2026: surface listener health and resume control in Settings

- Added live listener-state text and a Resume listening button for stopped or failed hands-free service states. The UI reads the same singleton state manager as the chat screen, so it distinguishes saved opt-in from an actually running listener.
- Focused `WakeWordSettingsStatusTest`: 3 tests, 0 failures/errors. `:app:assembleDebug` succeeded.
- Installed the updated debug APK over wireless ADB without clearing app data. APK SHA-256: `267E1B90CD3C7F5BB575A21E3D4FE4940D844BC899E69DF6BFC2EC1F50628899`; device update time: 2026-10-18 21:42:14.
- Post-install phone check still shows the video editor in front and no running Aura microphone service. Audio recording permission is allowed, but there was no active mic session. The new status UI is installed; wake recognition and speech response remain unverified until Aura is opened while unlocked and an acoustic command is tried.

## 18 October 2026: audit the offline and command-recognition path

- Confirmed the built APK contains the complete bundled Vosk model: 15 files, 70,898,987 bytes. The wake matcher accepts the requested `Yo, yo, yo` phrase and common offline-recognizer spellings (`yoh`, `you`, `yoo`, and joined `yoyoyo`).
- After wake detection, Aura uses Android's configured speech recognizer with the handset locale first, then its base language, then the provider default. For English, network/no-match/empty-result failures fall back to the bundled offline English model. This is static/package evidence only; it cannot prove the Honor microphone will recognize Shawn's voice.
- The installed phone is still showing another app and has no active Aura microphone session. The required next runtime check remains an unlocked in-app wake-and-reply attempt.

## 18 October 2026: confirm Kotlin daemon can use the project cache

- Re-ran `:app:compileDebugKotlin` with Gradle's project-local cache and Kotlin's daemon run files redirected into `.gradle-aura-build`. The compile succeeded in 9 minutes 18 seconds; this is faster than the earlier 12–15 minute in-process fallback.
- This was a compile-only performance check. It did not change app code or produce/install a new APK.

## 18 October 2026: reopen Aura and recheck phone-to-PC Ollama discovery

- Opened the installed Aura debug app on the connected Honor. Android reports `WakeWordService` running as a microphone foreground service; the notification says “Ready quietly in the background. Say Yo, yo, yo to start,” and AppOps reports `RECORD_AUDIO: allow (running)`. Wake recognition and spoken reply still need an acoustic user attempt.
- The PC's Ollama process is running. Its loopback URL did not answer, while a request from the phone to `http://192.168.8.16:11434/api/version` returned version `0.40.6` and `/api/tags` returned `qwen3:1.7b` and `qwen3:4b-q4_K_M`. This confirms the phone's direct Wi-Fi route and model discovery at the Ollama API; no model inference was started.
- Android settings discovery, Ollama connection policy, and hands-free status tests passed: 21 tests, 0 failures/errors/skips. The app manifest permits the local HTTP connection used by the PC server.
- Full Android unit suite passed: 431 tests, 0 failures/errors/skips. Gradle reported the Android compile tasks up to date; this run did not produce or install a new APK.

## 18 October 2026: keep command-capture failures visible during hands-free recovery

- Fixed the hands-free recovery path so a failed speech capture is not cleared immediately when the offline wake listener restarts. The listener and Settings now keep the short “I didn't catch that” recovery prompt visible, and failed captures re-arm the existing conversation timeout.
- Full Android unit suite passed: 433 tests, 0 failures/errors/skips. `:app:assembleDebug` succeeded.
- Installed the updated debug APK over wireless ADB without clearing app data. APK SHA-256: `014284474F80A4549D09C5C44DC6DC7B49917891550EC070CCC262197454E027`.
- The Honor is connected, but Android reports the screen asleep and locked; the app process is present while `WakeWordService` is not running. Wake-word detection and the spoken reply therefore still need an unlocked, in-app acoustic check. This update improves failure visibility and recovery, but does not by itself prove that the phone recognizes Shawn's wake phrase.
- Follow-up diagnosis: the handset reports Android 15 (API 35). `MainActivity` deliberately starts microphone listening only after the app is focused and the keyguard is unlocked; `WakeWordStartupTest` covers the hidden/locked case. The manifest already registers `MY_PACKAGE_REPLACED`, so no duplicate startup change is needed. The next evidence requires unlocking Aura and confirming that its notification says it is listening.
- Current permission audit: Android package state confirms both `RECORD_AUDIO` and `POST_NOTIFICATIONS` are granted. The previous reminder note incorrectly attributed delivery uncertainty to notification-listener access; that is only needed for reading message previews. No live reminder was scheduled or posted during this check.

## 18 October 2026: refresh local-model and notification prerequisites

- Ran the PC's Ollama check-only helper. It found Ollama 0.40.6 reachable at `http://192.168.8.16:11434` and listed `qwen3:1.7b` and `qwen3:4b-q4_K_M`. Check-only made GET requests only; it did not start Ollama, load a model, or run inference. A previous phone-side API check also reached this host.
- Android's installed package state confirms `POST_NOTIFICATIONS` and `RECORD_AUDIO` are both granted. `WakeWordService` remains stopped because the handset is asleep and locked. Local chat inference and reminder delivery remain unverified in Aura's UI.

## 18 October 2026: verify the wake-to-clock command path without a model

- Added a regression that passes both “Yo, yo, yo, tell me the time” in one utterance and a wake phrase followed by “Tell me the time” through `WakePhraseSession` into the local clock answerer. This command does not need an AI model.
- Targeted `OfflineWakePhraseTest` passed: 9 tests, 0 failures/errors/skips. The change only adds test coverage, so no APK rebuild or installation was needed.

## 18 October 2026: automatically set up the requested daily SEO review

- Added a one-time setup for the default BeatKulture target, `https://beatkulture.co.za` / “DJ hire in Pretoria,” after Aura is focused and Android confirms the phone is unlocked. It does not duplicate an existing BeatKulture goal, respects the 20 saved / 3 active topic limits, and leaves an existing paused goal paused.
- The first report is queued when setup succeeds; existing WorkManager scheduling handles subsequent daily runs when network is available. Reports still use the selected model, so a cloud provider may consume paid API credits. The Research screen explains this and shows when the suggested topic is already saved.
- Full Android unit suite passed: 438 tests across 125 suites (0 failures/errors/skips). `:app:assembleDebug` succeeded. Installed the APK to `com.aura.ai.debug` with `adb install -r`; the command succeeded and does not clear app data. APK SHA-256: `9A59872DE8A89E790D4D3D6B44E49C04EA2F27FF2D05FF254C7C4256D6EC8F97`.
- The connected Honor phone is still asleep at the lock screen. The daily SEO task has not seeded yet; it will do so the next time Aura is opened with the screen unlocked. Wake-word recognition and spoken response also remain unverified until an acoustic check can be made while unlocked.
- The phone currently has only `com.aura.ai.debug` installed; there is no separate release package to confuse with this updated build. The phone remains locked, so the mic, real transcript, and spoken clock reply still need an unlocked on-device check.

## 18 October 2026: answer the RVC engine status

- The uploaded `C:\Users\shawn\Downloads\rvc-server.zip` contains the server code, requirements, README, and an empty `models` folder; it contains no RVC voice weights. The isolated Python 3.10 runtime and server are installed on the PC.
- Live check: `http://127.0.0.1:7865/models` responds HTTP 200 from the RVC Python process, but returns `{"models":[]}`. The app can connect to the server, but cannot convert vocals until a compatible `.pth` model the user has permission to use is added to `tools/rvc-server/rvc-server/models`.
- This RVC converter is for uploaded singing vocals in the PC Singing Studio. Its server is bound to PC loopback (`127.0.0.1`), so the Android app cannot use it over Wi-Fi; it is also separate from Aura's conversational text-to-speech voice.

## 18 October 2026: live phone-to-PC Ollama route check

- The connected Honor reports Wi-Fi route `192.168.8.17` to PC `192.168.8.16`. Direct GETs issued from the phone to `/api/version` and `/api/tags` returned HTTP 200, Ollama 0.40.6, and `qwen3:1.7b` plus `qwen3:4b-q4_K_M`. A GET to `/api/ps` returned no loaded model, so this check did not load a model or add PC load.
- This proves the current network route and Ollama catalog are working independently of Aura. Aura's saved provider/model screen and actual inference still need a live in-app check; the handset remains locked, so no inference was requested.
- ADB woke the display and launched Aura's MainActivity, but the notification shade/keyguard stayed in front and the screen returned to sleep. `WakeWordService` is not active. A physical unlock is still required for Settings refresh and an acoustic check; no lock-screen bypass was attempted.

## 19 October 2026: explain microphone permission in hands-free Chat status

- Updated Chat's hands-free status to check the current Android microphone permission when the app resumes. If access is denied or revoked, it now names the missing permission and offers an `Open settings` action instead of showing only a generic stopped-listener message.
- `:app:assembleDebug` succeeded. Installed the APK over the connected Honor phone with `adb install -r`, preserving app data. APK SHA-256: `FBAC4B68447DE4E8EC933574EF4BC150F6BC28E06E046E872172FB9D1FBD92E7`; package update time: 2026-10-19 02:13:49.
- The phone is still locked at the Android keyguard, and `RECORD_AUDIO` is reported as ignored by app-ops. Hands-free acoustic behavior cannot be verified until the phone is unlocked and microphone access is allowed in Aura's Android app settings. This change diagnoses and links to that setting; it does not grant permission silently.

## 19 October 2026: focused Android voice and routing regression checks

- Ran the targeted unit suites for both wake-bar-in behavior policies, TTS echo matching, hands-free Settings listener status, and provider fallback routing: 24 tests, 0 failures, 0 errors, 0 skipped.
- This verifies the current deterministic voice/routing policies, not microphone acoustics or live provider inference. The latter still require the handset unlocked with Aura microphone access allowed; Ollama remains stopped per the user's earlier request.

- Focused results: 24 voice, echo-filter, settings-status, and provider-router unit tests passed (0 failures/errors/skips) on 19 October 2026.
- Full Android unit suite rerun after the hands-free UI update: 445 tests, 0 failures, 0 errors, 0 skipped; Gradle reported BUILD SUCCESSFUL on 19 October 2026.

## 19 October 2026: restore Aura microphone permission on the connected phone

- Rechecked the Honor over wireless ADB. The device remained at the keyguard and Android had microphone app-op `ignore`. Based on the user's repeated request for Aura hands-free wake listening, granted `RECORD_AUDIO` to the installed debug app using the already-authorized ADB pairing; package state now reports `granted=true` / app-op `foreground`.
- Opened Aura's launcher activity behind the lock screen. `WakeWordService` is not active while the phone is locked. `POST_NOTIFICATIONS` remains denied; it is not required to keep the microphone permission granted, but Android may hide Aura's quiet foreground-service notification.
- No app-data reset or model launch occurred. Acoustic wake/reply still needs the user to unlock the handset and enable hands-free in Aura.

## 19 October 2026: enable quiet listener status notification on Honor

- Granted `POST_NOTIFICATIONS` through the already-authorized ADB pairing, consistent with the user's request to see hands-free availability while keeping it quiet. Android now reports both `RECORD_AUDIO` and `POST_NOTIFICATIONS` as granted; the listener channel has low importance and its notification uses `setSilent(true)`.
- Aura's MainActivity is resumed behind the keyguard, but Android has no running `WakeWordService` while locked. The mic/listener will start only after the user unlocks the phone and Aura's hands-free setting is enabled.

## 19 October 2026: resume hands-free after granting microphone in Android settings

- Chat now remembers the user's explicit Turn on hands-free request across the trip to Android app settings. When the user returns after granting microphone access, Aura enables hands-free automatically (and requests notification access only if it is still missing), instead of clearing the warning and silently leaving the feature off.
- Added focused regression coverage for restoring the pending request only when microphone access is actually granted. Full Android unit suite: 447 tests, 0 failures, 0 errors, 0 skipped. Gradle reported BUILD SUCCESSFUL.
- :app:assembleDebug succeeded and the APK was installed over wireless ADB without clearing app data. APK SHA-256: $hash; package update time: 2026-10-19 02:58:11. Both microphone and notification permissions remain granted.
- Aura's MainActivity is open behind the phone's keyguard. The foreground microphone service remains inactive until Android is physically unlocked; a live wake/reply check is still pending.

## 19 October 2026: make hands-free permission recovery consistent across Chat and Settings

- Chat and Settings now distinguish Android's runtime permission dialog from a return from Aura's app-settings page. Aura enables hands-free after an app-settings grant only when the user had explicitly requested it, avoids duplicate service starts when the runtime dialog returns, and leaves unrelated one-shot microphone permission grants alone.
- Updated the permission-recovery policy tests. Full Android unit suite passed: 447 tests, 0 failures, 0 errors, 0 skipped. `:app:assembleDebug` succeeded.
- Installed the APK over wireless ADB without clearing app data. APK SHA-256: `EAB849F046544DD30740B9DC463162EBE847DD26B3873193F55C928E025B0668`; package update time: 2026-10-19 03:19:50. Android still reports microphone and notification permissions granted.
- Aura's MainActivity was relaunched behind the keyguard; Android has no active `WakeWordService` until the user unlocks and enables hands-free. Live wake/reply remains unverified.

## 19 October 2026: verify Android local/cloud model routing

- Reran `ProviderChatRouterTest` and `OllamaEndpointPolicyTest` against the current Android source: 14 tests, 0 failures, 0 errors, 0 skipped.
- This verifies configured provider fallback and actionable validation for phone-to-PC Ollama addresses, including rejecting `0.0.0.0`, device-local loopback, and emulator-only `10.0.2.2` on a physical phone. It does not verify a live model response. Ollama remains stopped at the user's request; live in-app inference still needs a running selected provider and the phone unlocked.

## 19 October 2026: confirm current phone-to-PC Ollama network settings

- The connected Honor is `192.168.8.17/24`; the PC Wi-Fi adapter is `192.168.8.16/24`. Aura's default physical-phone Ollama endpoint matches the PC address. The PC has no listener on port 11434, so local inference is unavailable because Ollama is stopped, not because the phone is using `10.0.2.2` or `0.0.0.0`.
- No Ollama process was started and no model was loaded. Cloud chat remains the usable provider until Ollama is started again; saved provider keys remain available in Aura Settings.

## 19 October 2026: recheck Android speech error 12 recovery

- Reran the language fallback, offline speech fallback, error-message, and wake-phrase suites against current source: 21 tests, 0 failures, 0 errors, 0 skipped. Gradle reported `BUILD SUCCESSFUL`.
- Error 12 (`ERROR_LANGUAGE_NOT_SUPPORTED`) advances the phone's regional English locale to base English and then the provider default; English speech can fall back to Aura's bundled Vosk model. The unit checks verify this policy, not live recognition on the handset. The phone remains locked, so the real wake phrase and spoken reply still need an unlocked audio check.

## 19 October 2026: remember the working Android speech locale

- `SpeechToText` now remembers the locale that reaches `onReadyForSpeech` or `onBeginningOfSpeech` for later turns. On an `en-ZA` handset, if the system speech recognizer only accepts base `en`, Aura starts the next turn with `en` instead of paying the error-12 retry delay again. A locale change to another base language clears the remembered choice.
- Targeted fallback, offline speech, error-message, and wake-phrase suites passed: 23 tests, 0 failures, 0 errors, 0 skipped. `:app:assembleDebug` succeeded.
- Installed the debug APK over wireless ADB with `install -r`, preserving app data. SHA-256: `AEEEB278B68940C0A57141F6B03C2EEB89E448E33D3A5853420E5BBCED1863CD`; package update time: 2026-10-19 04:15:25. Android still grants `RECORD_AUDIO`.
- The Honor is connected but asleep at the lock screen, and `WakeWordService` is not running. The language fallback is unit-verified and installed, but live wake phrase capture, hands-free turn-taking, and speech output remain unverified until Aura is open and listening on an unlocked phone.
- Ran the broader voice-module suite after installation: 104 tests across speech capture, language fallback, wake detection/session, barge-in, echo matching, voice playback, and voice settings; 0 failures, 0 errors, 0 skipped.
- Full Android unit suite passed after the speech-locale change: 449 tests across 126 suites, 0 failures, 0 errors, 0 skipped. The installed APK hash remained `AEEEB278B68940C0A57141F6B03C2EEB89E448E33D3A5853420E5BBCED1863CD`; no rebuild or reinstall was needed for this test-only run.

## 19 October 2026: inspect current Android permission readiness

- The connected Honor still reports Android asleep at the lock screen; `WakeWordService` is not active. `RECORD_AUDIO` and `POST_NOTIFICATIONS` are granted.
- `CALL_PHONE`, `SEND_SMS`, `CAMERA`, and `READ_CONTACTS` are not granted. Aura cannot perform the corresponding direct phone actions until Android grants them; keep these prompts tied to the user's first use of each feature rather than granting unrelated access in advance.
- For the next live check, the display was woken and Aura's `MainActivity` brought to the foreground behind Android's lock screen. Android still reports the lockscreen active, and no microphone service was started.

## 19 October 2026: make chat readiness honor automatic provider fallback

- Updated `ChatViewModel` so its ready state follows the same configured-provider order as chat routing. If the selected provider has no model but a saved fallback model and key exist on this phone, Aura now reports the fallback route instead of incorrectly saying a model must be selected.
- Replaced the generic no-model chat error with guidance to either start Ollama and refresh the PC model list or save a cloud model and key in Aura Settings on the phone.
- Android Kotlin compilation and `:app:assembleDebug` both succeeded. Installed the new debug APK over the connected wireless ADB device with `install -r`; install reported `Success`. No unit tests were run in this pass.
- The PC Wi-Fi address is still `192.168.8.16`, but port 11434 actively refuses connections. Ollama was not started. A live local response is therefore unavailable until the server is running; automatic cloud fallback only works if a cloud model and key are configured in the mobile app.

## 19 October 2026: repair and recheck the local RVC singing converter

- The Aura RVC API was already reachable on `127.0.0.1:7865`, but it exposed an empty model list. The managed server is now running from `tools/rvc-server/rvc-server/.venv310` and reports its exact models folder: `tools/rvc-server/rvc-server/models`.
- Updated `/models` to return the model folder path so Singing Studio can show where an authorized `.pth` file belongs. Updated conversion to pass a same-name `.index` file into `RVCInference.load_model`, matching the UI's model-detail setting.
- `pnpm typecheck` and Python AST syntax validation passed. The refreshed local endpoint returned HTTP 200 with the folder path and allowed the local Aura origin; a non-local Origin received HTTP 403.
- No `.pth` model is installed, so conversion has not been run. The user's own or otherwise authorized RVC model file is still required before audio inference can be verified.

## 19 October 2026: verify the managed RVC controls

- Fixed the Windows start/stop record to track both the launcher and the actual local API listener, with executable and process-start-time checks before Aura stops anything.
- Stopped and restarted the converter through its managed controls. The local `/models` endpoint returned HTTP 200 and the exact model folder afterward; the process record now includes both process IDs.
- Updated the setup note inside the installed converter folder with the correct `.pth` location, managed start/stop actions, and the same-PC limitation. The RVC ZIP still has no voice model, so conversion remains unavailable until one is added.
- The wireless Android device is connected but asleep at the lock screen. No acoustic wake or spoken-reply test was performed.

## 19 October 2026: verify the full Android build and installed APK

- Ran `:app:testDebugUnitTest` and `:app:assembleDebug`: 450 tests across 126 suites, 0 failures, 0 errors, and 0 skipped; build successful.
- The APK task was up to date. Its SHA-256 is `3C21CBB897D7E92CCC0EA5AADB72D56AA3734A26AE6FA70E4009A891B3DF3601`; the installed `com.aura.ai.debug` APK has the same hash and package update time 2026-10-19 14:16:56.
- Runtime checks: the web preview at `http://127.0.0.1:3005/` returned HTTP 200; the RVC API returned HTTP 200 and an empty model list with its folder path.
- The Honor is connected but asleep and locked; `WakeWordService` is not active. The full test suite verifies code behavior, not acoustic recognition or the live spoken conversation on this handset.

## 19 October 2026: allow more time for Android speech transcription to finish

- Increased the Android recognizer's final-transcript timeout from 6 to 15 seconds. Longer speech and network-backed Android recognition could otherwise be discarded shortly after the user stopped speaking.
- The targeted `SpeechRecognitionTimeoutPolicyTest` passed, and `:app:assembleDebug` succeeded. Installed the updated debug APK over wireless ADB without clearing app data; its SHA-256 is `156583FE0520857292F8F2BBD9C784F8694B80FD7D37007044B2692687039CC1`, matching the installed APK.
- Reran the full Android unit suite after the change: 450 tests across 126 suites, 0 failures, 0 errors, and 0 skipped.
- The Honor remains asleep at the lock screen and Aura's wake listener is not running, so this code change still needs a real spoken-turn check after the phone is unlocked.

## 19 October 2026: recheck handset wake-listener recovery after APK update

- The handset's saved settings confirm `wake_word_enabled=true`, selected provider `OLLAMA`, model `qwen3:1.7b`, and physical-phone endpoint `http://192.168.8.16:11434`.
- Installing the debug APK ended Aura's prior process. I reopened MainActivity behind the lock screen; the activity is resumed, Android reports `deviceLocked=1`, and no `WakeWordService` is active. `MainActivity` waits for the window to regain focus after unlock before starting the microphone foreground service, which follows Android's lock-screen restrictions.
- The current local model cannot answer because the user previously stopped Ollama on the PC. No attempt was made to start it or bypass the phone lock.

## 19 October 2026: keep the saved PC model visible while Ollama is offline

- Settings now shows the saved model name when the PC's live list is unavailable, explains that Aura cannot verify it until Ollama responds, and keeps the install form collapsed when a selection already exists. A fresh setup with no selected model still opens the install form.
- Added policy checks for a saved selection missing from the live list, matching a listed model, and first-use install-form behavior. The full Android unit suite passed: 452 tests across 126 suites, 0 failures, 0 errors, 0 skipped. `:app:assembleDebug` succeeded.
- Installed over wireless ADB without clearing app data. Built and installed APK SHA-256: `E53FC9358816E4E9995BCDC998E8B42673F998856CEB7CE82C8A69A9FA133D3D`; package update time: 2026-10-19 17:11:58.
- After installation, Android reported the handset unlocked, but the notification shade still held window focus; MainActivity was resumed and `WakeWordService` was not active. The wireless ADB transport then dropped during the focus check. mDNS still advertises `192.168.8.17:45471`, but direct reconnect timed out, so live microphone verification is pending a restored device connection. Ollama remains stopped, so a local model response also remains unavailable.

## 19 October 2026: discard failed-provider text in voice replies

- `WakeWordService` now handles `ResetPartialAnswer` from automatic provider fallback. It clears both the persisted answer buffer and unsaid speech segments, and stops any failed-provider speech still playing before the fallback response arrives.
- Added a regression test proving a fallback starts with only the new provider's text. Full Android unit suite passed: 453 tests across 127 suites, 0 failures, 0 errors, 0 skipped. `:app:assembleDebug` succeeded.
- APK SHA-256: `10936C242305592B9B5D79F781B3CB0022E62D9F34D7FE43F0C218307FDD6350`. This build is not installed on the phone yet: wireless ADB now lists no connected device and no mDNS service, so the hands-free fallback fix still needs handset installation and live audio validation.

## 19 October 2026: keep PC hands-free speech turns together

- The browser listener now combines final speech fragments and waits for 1.8 seconds of quiet before sending a command. New interim speech or speech-start events reset that wait, so natural sentence pauses can stay in one request.
- Echo filtering now removes only alternatives matching Aura's active speech, instead of discarding an entire recognition result when just one alternative looked like an echo. This helps keep a real interruption if the browser also returns an echo hypothesis.
- `pnpm typecheck` passed. An isolated Next.js production build completed successfully and listed all 15 routes; Next's own type-check worker could not start in this Windows environment (`spawn EPERM`), so the build used the repository's configured type-check skip after the standalone typecheck passed. The PC preview at `http://127.0.0.1:3005/` returned HTTP 200.
- Browser microphone recognition and spoken interruption have not been live-tested. Android's latest build remains uninstalled because wireless ADB is currently disconnected.

## 19 October 2026: revalidate the Android handoff build

- Re-ran `:app:testDebugUnitTest` and `:app:assembleDebug` against the current Android sources. Gradle completed successfully with the tasks up to date; the current XML reports contain 453 tests across 127 suites, with 0 failures, 0 errors, and 0 skipped.
- The debug APK is still `10936C242305592B9B5D79F781B3CB0022E62D9F34D7FE43F0C218307FDD6350`. I started the local ADB server and checked again; it lists no device and no wireless mDNS service, so this APK is still not installed on the phone.
- Ollama remains stopped as requested. Local inference and live phone microphone behavior cannot be verified in this state.

## 19 October 2026: hand off a command spoken during the wake acknowledgement

- Fixed the wake listener so a finalized command captured while Aura says “I'm listening. Go ahead” is held for the command recognizer instead of being routed as acknowledgement text or lost. The handler strips the acknowledgement when present, accepts the recognizer's “I am listening” variant, and discards likely TTS echo.
- Added regression coverage for an early finalized command, the “I am listening” transcript variant, and filtering Aura's own acknowledgement. Focused wake speech-policy tests passed. The full Android unit suite passed: 456 tests across 127 suites, 0 failures, 0 errors, 0 skipped. `:app:assembleDebug` succeeded.
- Debug APK SHA-256: `8B2D98DE619D6A9D7358AAB17982B29F978180FA465A2E04AD6567037546D25B`.
- No Android device or wireless ADB service is currently visible, so the APK could not be installed and wake-word capture, acoustic echo filtering, and live command handoff remain unverified on the phone. Ollama remains stopped as requested.

## 19 October 2026: make ElevenLabs voice loading clearer on Android

- The mobile Settings button opened the voice picker immediately while the network request was still loading. It now stays on Settings during the request, where Aura can show the loading state or a key/permission error; the user can open “Choose voice” after the load finishes.
- Added the required ElevenLabs key access directly under the key field: Voices read for listing, and Voice generation for spoken replies.
- Confirmed the app's `GET /v2/voices` request uses the documented `saved` voice filter and paginates with `next_page_token`.
- Full Android unit suite passed: 456 tests across 127 suites, 0 failures, 0 errors, 0 skipped. `:app:assembleDebug` succeeded.
- Debug APK SHA-256: `BD989D89848CF94C50BB9CC38B21B408EA1F8542C166CEEDB6EB5D9730E04733`. No Android device or wireless ADB service is visible, so it could not be installed or checked against the user's ElevenLabs account.

## 19 October 2026: distinguish ElevenLabs key errors on Android

- A 401 now tells the user the key may be mistyped or expired. A 403 now distinguishes voice-list permission from speech-generation permission and mentions that an IP allowlist can block the phone's network.
- The focused `ElevenLabsSpeechServiceTest` suite passed: 8 tests, 0 failures, 0 errors. `:app:assembleDebug` succeeded.
- Current debug APK SHA-256: `BDD71C92170C4436CA43E2B6F5336D79E4D9F2D8554AD15C4594B501C81881EA`. No device or wireless ADB service is visible; account-level key validation and handset installation remain unverified.

## 19 October 2026: clarify empty ElevenLabs voice lists

- If the voice-list request succeeds but returns no voices, Android Settings now tells the user to check that the voice is accessible to the key and to share it with the service account when using a service-account key.
- The focused `SettingsElevenLabsAutoLoadTest` passed: 1 test, 0 failures, 0 errors. `:app:assembleDebug` succeeded.
- Current debug APK SHA-256: `6538B1F3E9345142EA2FEE023993FBC868F534E9DA3636C8400EAAF52D899EBF`. No Android device or wireless ADB service is visible, so phone installation and account-level loading remain unverified.

## 19 October 2026: filter two-word TTS echo fragments

- Extended echo matching to recognize a two-word ASR fragment when both words occur in Aura's active spoken segment, even when recognition skipped a word between them. A two-word user interruption sharing only one word with Aura remains eligible to interrupt.
- Targeted echo and barge-in suites passed: 17 tests total, 0 failures, 0 errors. `:app:assembleDebug` succeeded.
- Current debug APK SHA-256: `11DEB59C58C3FA595AFFDF6D6166D5C72B0BBB79CE0A958064DFB53E4B2B89C1`. No Android device or wireless ADB service is visible, so acoustic self-echo and real barge-in behavior remain unverified on the phone.

## 19 October 2026: avoid repeating failed local-model requests

- Added a 30-second in-memory cooldown for local Ollama connection failures and request timeouts. When automatic fallback is on and a configured backup exists, Aura skips the recently unreachable local route on the next chat and tries the backup immediately. The first local attempt is capped at 8 seconds when a backup exists; local-only mode retains the full configured timeout. Disabled fallback, non-connection errors, and a successful retry keep their previous behavior.
- Added four cooldown-policy tests and a router regression test for a second request after local Ollama refuses the connection. Focused provider tests passed: 9 tests, 0 failures, 0 errors, and 0 skipped; the current full Android suite passed: 465 tests across 128 suites, 0 failures, 0 errors, and 0 skipped. `:app:assembleDebug` succeeded.
- Current debug APK SHA-256: `954B761E166BA220BB35DA35F885C3A7C3FB9D68C8728E8E6EF11BE886CBC05B`. No Android device or wireless ADB service is visible, so this APK could not be installed. Ollama remains stopped as requested; the change prepares cloud fallback for when a cloud model and key are configured, but live phone/cloud behavior is unverified.

## 19 October 2026: persist a validated ElevenLabs key before returning to the app

- Changed the ElevenLabs key save to use the same durable encrypted write as the cloud provider keys. Aura only saves the submitted key after ElevenLabs successfully returns the voice list; the key is still not shown again in the Settings draft.
- Full Android unit suite passed: 465 tests across 128 suites, 0 failures, 0 errors, and 0 skipped. `:app:assembleDebug` succeeded.
- Current debug APK SHA-256: `9448DAF11D7C2B08A166E32BC9DAD478C6F05BB03AA20F776FB30FDD4D5668D8`. No Android device or wireless ADB service is visible, so the build could not be installed and app-restart persistence has not been exercised on the phone.

## 19 October 2026: make hands-free resume restart immediately after listener errors

- An explicit hands-free start now cancels any scheduled listener retry and clears the retry backoff before attempting microphone capture again. The chat screen offers “Try again” when the listener is in an error state, as well as “Resume” when it is inactive.
- Full Android unit suite passed: 465 tests across 128 suites, 0 failures, 0 errors, and 0 skipped. `:app:assembleDebug` succeeded.
- Current debug APK SHA-256: `3F1EF0B23C89FD35461A7BBB9A0B2633ECFC080B365EE54C554EE52E7195AE7C`.
- ADB currently lists no connected handset or wireless debugging service, so the APK could not be installed and the recovery behavior still needs a live microphone check on the phone. Ollama remains stopped as requested.

## 19 October 2026: verify the PC Ollama endpoint without generating a response

- During a read-only local-model check, Ollama was already running as a background process; I did not start or stop it. The PC Wi-Fi address is `192.168.8.16`, and `http://192.168.8.16:11434/api/tags` returned HTTP 200 with `qwen3:1.7b` and `qwen3:4b-q4_K_M`.
- Windows Firewall is enabled for the Private profile and has an enabled inbound TCP allow rule for `ollama.exe`. No firewall or network settings were changed.
- No model generation request was sent, to avoid adding inference load to the PC. The Android phone is not connected to ADB and no wireless-debugging mDNS service is visible, so phone-to-PC reachability and an on-phone response remain unverified.

## 19 October 2026: recheck Android provider and hands-free policies

- Re-ran focused tests for Ollama endpoint validation and discovery, provider routing, offline speech fallback, wake-listener retry/startup, and the chat/settings resume status. All 36 tests across 7 suites passed with 0 failures, 0 errors, and 0 skipped.
- `adb devices -l`, wireless-debugging mDNS discovery, and the installed AVD list are all empty. Phone installation and live microphone/provider checks still need the handset to reconnect.

## 19 October 2026: prefer on-device Android dictation

- Android 12/API 31 and newer now use the OS on-device speech recognizer when it reports availability. Older or unsupported devices keep using the configured system recognizer; English still falls back to Aura's bundled Vosk model on language/network failures or when no system recognizer is available.
- Added four backend-selection policy tests. The full Android unit suite passed: 469 tests across 129 suites, 0 failures, 0 errors, and 0 skipped. `:app:assembleDebug` succeeded.
- Current debug APK SHA-256: `B838BB747DD4DF79D7180511E62B39165CC081A6D63651E8E210EAA5FE56F82E`.
- No Android device or wireless ADB service is visible, so on-device speech availability, transcription quality, wake capture, and spoken interruption still need a handset check.

## 19 October 2026: close lint findings in the Android speech update

- Added an explicit API 31 runtime guard around `createOnDeviceSpeechRecognizer`. Marked camera hardware optional because Aura's camera permission is not a device requirement.
- `:app:lintDebug` now passes with 0 errors; 89 project warnings remain. The full Android unit suite passed again: 469 tests across 129 suites, 0 failures, 0 errors, and 0 skipped. `:app:assembleDebug` succeeded.
- Current debug APK SHA-256: `2E7F57E2E9453F853543EF4353D738F2501DBBC523097911B106AF82A2E88D5F`.
- The phone is still not visible to ADB, so live device speech and local-model checks remain unverified.

## 19 October 2026: add repeatable Android CI

- Added `.github/workflows/android-ci.yml`. Android-related pushes and pull requests, plus manual runs, execute the unit suite, assemble the debug APK, and run lint; successful runs upload the APK, lint report, and JUnit XML for 14 days.
- Workflow permissions are read-only for repository contents and checkout credentials are not persisted. It builds only the debug variant and needs no signing or API-key secrets.
- The workflow file has not yet run on GitHub; its first hosted-runner result is still pending.

## 21 October 2026: route explicit phone hardware commands directly

- Added deterministic parsing for explicit flashlight on/off and media-volume read/set requests. Common variants such as “turn on my flashlight,” “disable the torch,” “what's my media volume?” and “set my media volume to 45 percent” now reach `control_phone_hardware` without depending on the model to select a tool. The router also accepts a leading “Yo, yo, yo” and common polite prefixes. Ambiguous volume commands and status questions do not trigger hardware changes.
- Added router and orchestrator tests. The first run found and fixed a trailing-punctuation case; the final focused run passed all 25 tests across `PhoneHardwareCommandRouterTest` and `AgentOrchestratorDirectRouteTest`.
- `:app:assembleDebug` succeeded. APK SHA-256: `6B1B6ABB533CECD1D1F0850F7AB5B5BA59D5552E4D6FBCC788807829E60CBCD8`.
- Wireless ADB connected to the phone; the debug APK installed successfully over `com.aura.ai.debug`, preserving its app data. Android reports version 1.0.0. No flashlight, volume, microphone, or wake command was triggered during install, so live action and voice behavior remain to be checked.
- After launch, the phone stayed at the lock screen and the Aura process had no active `WakeWordService`. Android reports `RECORD_AUDIO` granted, with no ongoing audio capture at the time of the check. I did not unlock the phone or start listening; an unlocked foreground check is still needed.
- Gradle's Kotlin daemon could not write a temporary marker under the user profile, so validation used an in-process compiler setting in the workspace-local Gradle cache. Existing Gradle deprecation warnings remain.

## 21 October 2026: recheck local-model discovery and provider routing

- Source audit confirms that Settings persists the selected installed Ollama model after a successful model-list response. It preserves a still-installed selection, prefers `qwen3:1.7b` when present, otherwise chooses the first installed model; the provider router uses the saved local model and retains configured cloud fallback ordering.
- Focused regression suites for `ProviderChatRouter`, `ProviderFallbackPolicy`, `OllamaSettingsDiscoveryPolicy`, and Ollama endpoint validation passed: 26 tests, 0 failures, 0 errors, and 0 skipped.
- Wireless ADB still sees the phone at its lock screen. I did not start Ollama or send a model-list or inference request, so the current PC endpoint, phone-to-PC path, and real local response are not verified. The 19 October PC endpoint/model check remains historical evidence only.

## 21 October 2026: recheck hands-free state on the connected phone

- Wireless ADB sees the Honor CRT-NX1. After it was unlocked, I opened Aura and turned Hands-free on using its visible in-app control; the device-protected `aura_wake_word_state` setting now reads `enabled=true`.
- Android reports `WakeWordService` running as a foreground service. Its Vosk recorder is active at 16 kHz, Android reports `silenced=false`, and the service log confirms acoustic echo cancellation is enabled.
- Aura's chat screen displays “Ready quietly. Say ‘Yo, yo, yo.’” after the listener starts.
- The focused wake/session/settings/retry/interruption test run passed 43 tests across 9 suites, with 0 failures, 0 errors, and 0 skipped. This validates code policies only; it does not prove acoustic recognition, response playback, or live barge-in.
- A second focused run passed 33 speech-output, ElevenLabs, echo-filter, and transcript-merging tests across 7 suites, with 0 failures, 0 errors, and 0 skipped. No ElevenLabs account request or live phone playback was made.
- Next, test `Yo, yo, yo`, a spoken command, a second turn, and interruption while Aura speaks. These require a live voice from the user; no acoustic result is claimed yet.

## 21 October 2026: last observed phone AI provider before the latest update

- Before the latest APK update, the chat header read `Ollama Cloud · gemma4:31b`. The phone was using the cloud route then; its post-update selection has not been rechecked.
- I left that selection unchanged and did not contact Ollama. Local model discovery and automatic fallback are covered by 26 focused tests, but phone-to-PC connectivity still needs a live check when Ollama is deliberately running.

## 21 October 2026: reject stale Android speech-recognition callbacks

- Each Android speech-recognition attempt now has a generation token. When Aura falls back to bundled offline Vosk or starts a newer attempt, callbacks from the older recognizer are ignored so they cannot replace or cancel the current result.
- Focused tests for the callback gate, offline fallback, backend selection, timeout policy, wake-language fallback, and transcript merging passed: 24 tests across 6 suites, 0 failures, 0 errors, and 0 skipped.
- The full `:app:testDebugUnitTest` suite passed: 364 tests across 95 suites, 0 failures, 0 errors, and 0 skipped.
- `:app:assembleDebug` succeeded in 7m 58s. APK SHA-256: `7B7C6D1D91B085115B0EE0088CD8C5621ECB5B719E7B24A0217ECE7BCFB37258`.
- Wireless ADB installed the freshly built APK over `com.aura.ai.debug` successfully, preserving app data. After Aura was brought to the foreground, Android reported `WakeWordService` running as a microphone foreground service; AudioManager showed active 16 kHz capture with `silenced=false` and acoustic echo cancellation attached. The service and capture remained active with the lock screen in front. Acoustic wake, response, and interruption still need a live voice test; true screen-off behavior is not verified on this latest build.
- Provider source review confirms the selected provider is tried first, then configured local/cloud routes are attempted when automatic fallback is on. No inference request was made; a later read-only check below found Ollama running with an empty model list.
- A current `:app:lintDebug` rerun entered analysis but produced no further output for more than five minutes, so I canceled it. This is not a lint failure; the latest source's lint result remains unverified. The last completed lint report recorded 0 errors and 89 warnings.

## 21 October 2026: diagnose local Ollama model-store mismatch

- Updated `start_phone_ollama.ps1` so check-only diagnostics show the configured model-store path and manifest names. When the API is reachable but exposes no models despite manifests on disk, normal mode now stops with instructions to close the tray instance and rerun the helper; it does not kill or replace a running process.
- The check-only run found `C:\Users\shawn\.ollama\models` with `qwen3:1.7b` and `qwen3:4b-q4_K_M`. Ollama 0.40.6 is reachable at `192.168.8.16:11434`, but its `/api/tags` response is empty.
- Rechecked after installation: Android API 35 remains asleep, with no `WakeWordService` running. The phone's ADB shell can open a TCP connection to `192.168.8.16:11434`; Android's app manifest also permits HTTP cleartext. This rules out a basic LAN-port or cleartext-policy failure, but the Ollama model list is still empty.
- Both check-only and normal helper paths were exercised. Check-only exited successfully without starting Ollama; normal mode exited with the model-store mismatch guidance before making any process change. No chat/generation request was sent.
- This confirms the phone's missing local model list is currently caused by the running server's configuration, not by Aura's installed-model selection policy. Phone-to-PC model selection and inference are still unverified.
- A later `/api/ps` check found no loaded model. A normal stop attempt from this session was denied by Windows; the tray-supervised server remains active on port 11434 with an empty model list. The existing Ollama app must be quit from its tray before the helper can launch the corrected server.

## 21 October 2026: start Ollama with the saved local model store

- The previous Ollama tray/server processes were stopped after confirming `/api/tags` was empty and `/api/ps` showed no loaded model.
- Started `start_phone_ollama.ps1` in a persistent terminal session. It uses `C:\Users\shawn\.ollama\models` and binds to the PC Wi-Fi address `192.168.8.16:11434`.
- Verified Ollama 0.40.6 responds at that address and `/api/tags` now lists `qwen3:1.7b` and `qwen3:4b-q4_K_M`. No model was loaded for inference, to avoid slowing the PC.
- The server session must remain open while Aura uses the local provider. At this check, wireless ADB had no connected device, so phone-side Connect & test, model refresh, and an actual Aura response remain unverified.

## 21 October 2026: re-audit hands-free echo and interruption paths

- Reviewed the active service path: Vosk handles the offline `Yo, yo, yo` standby phrase; command capture switches to Android speech recognition with the Vosk partial carried forward; the microphone stays active during speech for barge-in; and echo filtering uses the active or recently spoken text plus Android acoustic echo cancellation when available.
- Ran focused regression tests for wake phrase recognition, speech segmentation, transcript merging, echo filtering, native playback state, and stable interruption detection: 41 tests across 7 suites, 0 failures, 0 errors, and 0 skipped.
- This verifies the local state and policy logic only. The phone currently has no wireless ADB connection, so the actual wake, spoken answer, second conversational turn, and interruption still need to be checked on the handset.

## 21 October 2026: verify local/cloud model routing

- Ran focused tests for provider routing/fallback, Ollama endpoint validation, ADB-to-LAN recovery, and automatic local model discovery/selection: 38 tests across 6 suites, 0 failures, 0 errors, and 0 skipped.
- After Gradle completed, rechecked the live PC API: Ollama 0.40.6 still returns both `qwen3:1.7b` and `qwen3:4b-q4_K_M` from `http://192.168.8.16:11434`. No inference request was sent.
- App-side phone model discovery and a generated response remain unverified because the phone is not currently available to ADB; these checks must happen in Aura on the handset over the same Wi-Fi.

## 21 October 2026: verify the offline voice clock smoke test

- Ran the local clock command, offline wake/session, and deterministic agent-route suites: 34 tests across 3 suites, 0 failures, 0 errors, and 0 skipped.
- Tests confirm that a recognized `Yo, yo, yo, tell me the time` request is stripped to a plain clock command and answered from the device clock without waiting on an AI provider, and that the same command works as a follow-up turn.
- This does not verify microphone recognition or audible TTS on the physical phone; the live voice path remains the outstanding evidence gate.

## 21 October 2026: clarify the active local model in Settings

- Settings now states which installed Ollama model local chat is set to use, or asks the user to select one if the list has no saved selection. Cloud-provider mode is not described as using a local model.
- The focused `OllamaSettingsDiscoveryPolicyTest` suite passed: 21 tests, 0 failures, 0 errors, and 0 skipped. `:app:assembleDebug` succeeded.
- The new APK is `android/app/build/outputs/apk/debug/app-debug.apk`, SHA-256 `8ED296F9248FA5B69FE40BF224259A7430375CA47BE06A9E7F9ECF0FBADB8012`. Wireless ADB lists no phone, so this APK is built but not installed or visually verified on the handset.

## 21 October 2026: preserve the PC Ollama address across temporary tunnels

- Settings now persists the last validated PC LAN address separately from the active Ollama URL. Enabling an ADB loopback tunnel no longer replaces the recovery address; chat and Settings fallback probe the saved LAN address after a tunnel failure.
- The focused `LocalOllamaSettingsUpdateTest`, `OllamaRepositoryChatLanFallbackTest`, and `T1000SettingsDefaultsTest` suites passed: 9 tests, 0 failures, 0 errors, and 0 skipped. `:app:assembleDebug` succeeded in 19m 12s, and `git diff --check` passed.
- APK SHA-256: `FDC78F9EAD8D97F6C82EC9456949966FE1109A02AC15C8B453287EB04FB5A40D`. It was installed over `com.aura.ai.debug` with app data preserved.
- The Honor remains visible to wireless ADB, but after installation its screen is locked/off, the app process is absent, and `WakeWordService` is not running. Settings, a local reply, and hands-free still need an unlocked phone check. No model inference was sent.

## 21 October 2026: verify the saved Qwen model responds without staying loaded

- The current PC endpoint `http://192.168.8.16:11434/api/tags` returns `qwen3:1.7b` and `qwen3:4b-q4_K_M`.
- Initial manual probes omitted Aura's `think=false` setting and exhausted their small output limits in Qwen's separate reasoning field, without returning visible content. A corrected request to `qwen3:1.7b` matching Aura's setting returned `OK.`. It used a 16-token limit and `keep_alive: 0`; elapsed time was 18.2 seconds including a 15.7-second cold load, while generating three tokens took about 0.25 seconds.
- A follow-up `/api/ps` confirmed the model was unloaded. No model remains resident from this check.
- `OllamaRepositoryCancellationTest` passed again: 5 tests, 0 failures, 0 errors, and 0 skipped. It verifies Qwen3 chat sets `think=false` and local model retention defaults to off unless enabled in Settings.
- Read-only inspection of the phone's non-secret DataStore entries shows `ai_provider=OLLAMA_CLOUD` while `selected_model=qwen3:1.7b` and the PC LAN address are saved. This means the current phone setting still selects Ollama Cloud for chat; the local model has not yet been activated on the installed build. No API-key storage was read or changed.
- This proves the PC Ollama endpoint and selected model can answer with Aura's fast-chat option. It does not prove Aura's Android request path; the phone is still locked with its screen off and Aura isn't running. The app needs to be opened on an unlocked phone to check Settings and an actual local chat.

## 21 October 2026: verify daily research work is registered on the phone

- The phone's `aura_daily_seo_setup.xml` contains `beatkulture_daily_goal_seeded=true` and `longevity_daily_goal_seeded=true`.
- Android JobScheduler lists a periodic job through `androidx.work.systemjobscheduler` for `com.aura.ai.debug`, with `EXTRA_IS_PERIODIC=true` and a network constraint. Source code schedules the unique `aura-research-daily` WorkManager request every 24 hours.
- This verifies that both default goals were seeded and periodic work is registered. It does not prove the SEO/research worker has recently produced a report or delivered a notification. The phone remains locked, so no report UI was opened.

## 21 October 2026: allow local fallback models to cold-start

- A direct `qwen3:1.7b` request had taken about 15.7 seconds to load when Ollama was configured to unload the model after each answer. `ProviderChatRouter` previously canceled a local model after 8 seconds whenever another provider was available, so a reachable, unloaded local model could not finish its cold start in fallback mode.
- Raised the bounded local fallback window to 30 seconds; unreachable servers still fail through the short connection probe. All 5 `ProviderChatRouterTest` cases passed, including timeout bounding, partial-response discard, and local-route cooldown. `:app:assembleDebug` succeeded.
- Installed the new APK over `com.aura.ai.debug` on the connected Honor; Android reports version 1.0.0. The update preserved app data. APK SHA-256: `50D084DA58A917CC620B711878192F1611D8982B38508987926C13450652932C`.
- The phone display is asleep and Aura has no running process, so a live local reply and hands-free check remain open. Earlier read-only settings showed Cloud as the selected provider and `qwen3:1.7b` saved as the local model; this change does not switch the provider automatically.

## 21 October 2026: prevent chat speech from racing wake-listener restart

- The chat view model previously called non-blocking TTS and restarted `WakeWordService` as soon as generation ended. That allowed the standby listener to start while Aura was still speaking. Chat replies now await TTS completion before rearming the listener.
- Native TTS now stops and clears its active utterance when the waiting coroutine is canceled or times out. A completed answer is kept intact if the user stops speech playback; it is not persisted a second time as a canceled response.
- `ChatViewModelTest` passed all 10 tests, including the new awaited-speech regression. `:app:assembleDebug` succeeded. The updated APK was installed over `com.aura.ai.debug` on the connected Honor without clearing app data; version 1.0.0, package update time `2026-10-21 07:47:26`, SHA-256 `4D5DBDE285FA00521FB255F2FFA3E80323B0566BA390F87296AF7C675193541A`.
- The phone display remains asleep and Aura is not running. This verifies the code path and installation, not acoustic behavior; an actual spoken reply and barge-in check remain unverified on-device.
- The full `:app:testDebugUnitTest` suite passed after the provider and speech changes: 482 tests across 132 suites, 0 failures, 0 errors, and 0 skipped; Gradle completed in 54 seconds.

## 21 October 2026: refresh saved local models while Cloud is selected

- Settings now refreshes the PC Ollama model list on its initial load when a local model has been saved, even if the active chat provider is Cloud. It still requires a user tap on an installed model to switch chat to local; providers are not silently changed.
- `OllamaSettingsDiscoveryPolicyTest` passed with coverage for saved-local-plus-cloud and cloud-without-saved-local cases. The full Android unit suite passed: 484 tests across 132 suites, 0 failures, 0 errors, and 0 skipped. `:app:assembleDebug` succeeded.
- Installed the build over `com.aura.ai.debug` on the connected Honor, preserving data. Package update time is `2026-10-21 08:01:39`; APK SHA-256 is `948661A902DB9B7CDD602ECC5712E5E24EDA7A03017CBCA7921A31D907830249`.
- The handset remains asleep. Aura's MainActivity has since been started behind the keyguard, but app-side model-list refresh and a local chat response remain unverified until the phone is unlocked.

## 21 October 2026: phone reconnect and lock-screen resume check

- Wireless ADB sees the Honor CRT-NX1 on two duplicate transport entries. I woke the display to the lock screen; no unlock input was sent.
- Aura's `MainActivity` is resumed behind the keyguard. Android has not started `WakeWordService` while locked.
- The silent `Resume hands-free listening` notification is present. Tapping it opens Aura; the microphone service should start after Android reports an unlocked, focused app window.
- The live wake phrase, spoken reply, second turn, barge-in, and local model selection/chat remain unverified until the phone is unlocked.

## 21 October 2026: verify hands-free prerequisites on the installed phone

- Read-only inspection of the installed app shows the wake opt-in mirror is enabled, and Android grants Aura both `RECORD_AUDIO` and `POST_NOTIFICATIONS`. `WakeWordService` is not running while the phone is asleep.
- The code correctly avoids starting a microphone foreground service from the update receiver. `MainActivity` starts it after a focused, unlocked activity is visible; otherwise the receiver/Activity only offers a quiet resume notification.
- The installed APK contains the bundled Vosk model (15 files, 70,898,987 bytes uncompressed), and the merged app manifest declares `RECORD_AUDIO`, `FOREGROUND_SERVICE_MICROPHONE`, and `foregroundServiceType="microphone"`. The wake phrase has not yet been acoustically tested after this install.
- I started `com.aura.ai.debug/.MainActivity` through ADB while the phone was asleep. Android reports the activity resumed behind the keyguard, with `mKeyguardOccluded=false`; the wake service remains stopped. The phone has not been unlocked or bypassed.

## 21 October 2026: recheck local Ollama reachability from the connected phone

- A direct PC request to `http://192.168.8.16:11434/api/tags` currently returns `qwen3:1.7b` and `qwen3:4b-q4_K_M`.
- The phone can open a TCP connection to `192.168.8.16:11434`; this confirms LAN reachability but not an Aura chat request.
- The phone's non-secret settings still show `ai_provider=OLLAMA_CLOUD`, `selected_model=qwen3:1.7b`, and `ollama_base_url=http://192.168.8.16:11434`. Therefore Cloud is still preferred; the saved local model is not the currently selected chat provider. The app route must be checked after unlocking and selecting local Ollama in Settings.
- Added and ran `OllamaLanConnectivityInstrumentedTest` on the Honor. Aura's production Retrofit client successfully fetched the PC Ollama version and confirmed `qwen3:1.7b` appears in `/api/tags` (1 test, 0 failures, 0 errors, 0 skipped). This did not load or generate with the model, and the phone is still locked with Cloud selected.

## 21 October 2026: restore local Qwen on the phone and verify inference

- Wireless ADB reconnected to the Honor. Aura remained installed after the earlier test cleanup; I did not run Gradle's device-test task again.
- A one-time recovery test wrote the local model selection through Aura's production DataStore update policy: provider `OLLAMA`, model `qwen3:1.7b`, PC address `http://192.168.8.16:11434`.
- A follow-up handset-side check instantiated Aura's production `SettingsRepository`, `OllamaRepository`, `CloudChatRepository`, and `ProviderChatRouter`—the same router used by `AgentOrchestrator`. It verified `OLLAMA` was selected, routed to the saved PC address, returned a completed Qwen answer, and streamed the same text as the final answer (1 test passed). The temporary test APK was uninstalled and its source removed; no cloud/ElevenLabs secrets were accessed.
- Aura's main Activity was opened afterward, but the phone display is asleep and `WakeWordService` is not active. Android grants microphone and notification permissions and the device-protected wake opt-in is enabled; the user must wake/unlock the phone for Aura's Activity to start the mic service.
- This establishes the same provider-router and streaming repository path used by normal agent chat, but bypasses `AgentOrchestrator`, `ChatViewModel`, and the Compose UI. The visible chat reply, actual spoken wake phrase, continuous turn-taking, and interruption still need live interaction on the unlocked handset. The earlier app-data loss is only partly recovered: local provider/model settings are restored; encrypted provider keys were not recoverable from the fresh install.
- A later PC health check found an `ollama` process but no listener on port `11434`; requests to `http://192.168.8.16:11434` are currently refused. The local profile remains saved, but the PC API server must be started before the phone can use it. I left it stopped because the user previously said Ollama was killed for speed.
- At the latest handset check the phone was awake with `com.openai.chatgpt/.MainActivity` in front. Aura's wake service was not running; I did not take over the foreground app or mic. The owner must bring Aura to the front on the unlocked phone for the acoustic test.

## 21 October 2026: restore handset after device-test cleanup

- After `:app:connectedDebugAndroidTest`, Android no longer listed `com.aura.ai.debug`. I reinstalled the exact existing APK (SHA-256 `948661A902DB9B7CDD602ECC5712E5E24EDA7A03017CBCA7921A31D907830249`) and opened Aura behind the lock screen.
- Android backup is enabled. A package-only restore for Aura completed with status 0, but the fresh app data still has no DataStore preferences or `shared_prefs`; the prior app settings and encrypted key store were not recovered locally.
- The fresh install currently denies `RECORD_AUDIO` and `POST_NOTIFICATIONS`. The microphone foreground-service permission is granted, but hands-free cannot start until the user unlocks, re-enables the required permissions, and turns the wake phrase back on.
- The previous `ai_provider`, saved Qwen model, and PC address were observed before the test cleanup; they are not verified in the current fresh app data. PC Ollama and the device-side Retrofit tags request did pass. Avoid another connected instrumentation run against this handset until its app data is backed up.
- After the phone was unlocked, Aura requested microphone and notification access. Both grants were accepted through Android's permission dialogs. The chat screen then showed `Hands-free ON` and `Ready quietly. Say “Yo, yo, yo.”`; `WakeWordService` is a live foreground service with its silent ongoing notification. This verifies service startup and standby, not acoustic wake recognition or a spoken model reply.
- The app's current DataStore contains only the wake opt-in key; no local model, provider, or PC Ollama address is saved. The chat screen reports no model provider configured. The phone returned to ChatGPT while the settings screen was being inspected, so no model-selection taps or microphone speech test were performed.
- Android's active recording configuration now reports Aura's `VOICE_RECOGNITION` session as unsilenced, with acoustic echo cancellation attached. This verifies that Aura currently holds a live microphone capture session; it still does not prove the phrase matcher recognizes the user's voice.

## 21 October 2026: recheck after the phone was reported connected

- Windows `adb devices -l` and `adb mdns services` both returned empty. Android Studio is open on the T1000 project, but its device panel could not be captured, so the phone is not verified as connected to ADB and the latest APK was not installed.
- Source audit: `useOllama()` selects the local provider, tests the saved PC URL, and starts model discovery. Discovery preserves the saved model or selects `qwen3:1.7b` or the first installed model. This requires a reachable PC Ollama server; Ollama remains intentionally stopped to avoid loading the PC.
- `automaticProviderFallback` defaults to enabled. The router adds Ollama Cloud or the configured OpenAI-compatible provider only when the corresponding key is already stored. Settings explicitly warns that a hosted fallback may be billed.
- The managed RVC server was restarted and `GET http://127.0.0.1:7865/models` returned HTTP 200 with an empty model list from `tools/rvc-server/rvc-server/models`. No authorized `.pth` voice model is present, so conversion remains unverified and unavailable.

## 21 October 2026: install current build and start hands-free on the phone

- Wireless ADB rediscovered the Honor handset. `adb install -r` installed the newly built `com.aura.ai.debug` APK successfully without clearing app data. Android reports version `1.0.0` and an update time of `17:18:54`.
- Aura opened to Agent and showed the saved local route `PC model · qwen3:1.7b`, but the chat screen reported that `http://192.168.8.16:11434` could not be reached. The PC Ollama app is stopped by the user's choice, so local inference is unavailable until that server is started.
- The app's saved hands-free opt-in was `false`, explaining why no listener started on launch. I enabled it with Aura's own **Turn on hands-free** control; no Android permissions were changed. The screen then showed **Hands-free ON** and `Ready quietly. Say “Yo, yo, yo.”`
- ActivityManager confirms `WakeWordService` is an active microphone foreground service with the silent ongoing notification. Android AppOps reports `RECORD_AUDIO: allow` and `running`. This proves capture startup, not acoustic wake recognition or a successful spoken reply.
- Speech recognition now retries Android's generic English locale once when a regional English locale fails with language-not-supported/unavailable, then falls back to bundled English Vosk. `OfflineSpeechFallbackPolicyTest` and `WakeWordLanguageFallbackTest` passed (10 tests total), and `:app:assembleDebug` succeeded. APK SHA-256: `0175411DDAFCA0990669C187E5CDE7E96CA37222B3E5501EC5A61B0A4216AA3E`.
- The remaining voice proof is a user-spoken `Yo, yo, yo` request, a second turn without tapping, and interruption while Aura speaks. Keep ChatGPT Voice closed on the phone during this check.

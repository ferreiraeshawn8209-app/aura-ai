## App Builder build note — 2026-11-12

No wake phrase, speech recognition, two-way conversation, voice, barge-in, or hands-free test was run for the App Builder repair. The original Aura APK was installed in place after a fresh app-data backup, but the Honor was locked during Builder UI inspection. See `AI_HANDOVER.md` and `NEXT_STEPS.md` for the pending local-generation verification.

## 2026-11-05 — Provider-key regression checks (not a voice acceptance test)

- Extracted the current-tab/server/legacy provider-key source priority into a tested pure helper. `node --test app/simple-arithmetic.test.mjs`: **8 passed, 0 failed**, including 3 provider-key selection cases and existing wake/arithmetic/barge-in policy cases.
- `pnpm.cmd typecheck` passed; isolated Webpack production build passed with 20 routes. No real browser storage profile was exercised.
- Android `:app:testDebugUnitTest :app:assembleDebug` succeeded with tasks up-to-date; XML reports show 733/733. `adb devices -l` is empty: no Honor voice test or APK installation was performed. Wake, live ASR, multi-turn, interruption, selected Austrian TTS, Ollama/cloud fallback, and WhatsApp still require phone/provider acceptance.

## 2026-11-05 — PC provider-key precedence (not a voice test)

- Changed restore ordering so the current tab session is preferred to a legacy persistent browser key, while a configured localhost server key is authoritative and stale browser copies are cleared.
- TypeScript checks passed before and after an isolated Next.js production build (20 routes). This was not tested in a real browser profile and is unrelated to mic/ASR/TTS behavior.
- `adb devices -l` returned no phone. No handset voice test or APK installation occurred.

## 2026-11-05 — PC credential-route smoke check (not a voice test)

- Dummy-key-only route checks verified provider status returns presence booleans without key fields, save and per-provider remove work, foreign-origin access is denied with HTTP 403, and the OpenRouter proxy rejects missing credentials with HTTP 401 without a live provider call.
- Next.js production build (20 routes) and TypeScript check passed. No microphone, wake phrase, speech recognition, TTS, interruption, Ollama inference, or cloud inference was exercised in this continuation.
- Fresh Android verification completed from the repository root: 733 JVM tests passed, 0 failures/errors/skips; debug APK rebuilt and signature-verified (SHA-256 `05B3ACF5C8681B0752F81B2E0EE684932F634F28E4CB805F422ECB4C53100DFC`). Build used existing `.gradle-aura-cache`; Kotlin daemon marker access was denied and in-process fallback succeeded. KSP tasks were skipped. The Honor is disconnected, so no APK was installed or device voice acceptance performed.
- Source audit confirms Android local chat has a LAN port fallback between Aura's helper port 11435 and standard Ollama port 11434 after checking the selected model via `/api/tags`; relevant fallback/discovery tests are included in the fresh 733-test suite. No live Ollama probe was made.
- Android voice acceptance remains pending: test `Yo, yo, yo`, transcript accuracy, multi-turn response, interruption, selected Austrian voice, local Ollama and cloud fallback/recovery after reconnecting the phone.

## 2026-11-05 — PC production packaging smoke check (not a voice acceptance test)

- Isolated Next.js production build passed; local loopback `GET /` returned HTTP 200 with Aura content. This does not verify microphone access, speech recognition, TTS, or interruption behavior.
- `pnpm.cmd typecheck` passed afterward. Android's 733 JVM tests and APK build results are recorded above. Honor remains disconnected; no device-level voice test was run.
## 2026-11-05 — Android automated verification, device pending

- Source changes: added deterministic WhatsApp open/message routing, validated WhatsApp link construction and saved-contact resolution; selected Austrian voice failure now reports an error rather than switching to system TTS.
- Automated result: **733 tests passed, 0 failed, 0 errors, 0 skipped** across 168 JUnit XML suites. Coverage includes WhatsApp parser/link/contact/orchestrator routes, selected-voice failure behavior, existing Ollama endpoint policies, and provider fallback/cooldown policies.
- Build: `:app:assembleDebug` passed. KSP was excluded and existing generated code reused; Kotlin compilation fell back in-process because Windows denied creation of a daemon marker file.
- APK was built and signature-verified, but **not installed**. `adb devices -l` returned no connected devices.
- Not verified on device: wake/listen loop, ASR accuracy, TTS playback/accent, interruption, multi-turn voice, live local Ollama/cloud failover, and launching WhatsApp or preparing a draft in the installed WA app. These remain pending phone reconnection; no live provider request was made.
# Aura / T1000 voice verification log

## 2026-11-04 recognizer handoff guard

- Added a policy guard to avoid switching away from Vosk once it has a complete local arithmetic/clock request; open-ended commands continue to hand off after a useful prefix.
- Added a regression test for the complete-command case.
- Test status: **not completed**. Gradle reached `:app:kspDebugKotlin`; a retry skipping KSP reached `:app:compileDebugKotlin` but ended without producing a test report. Existing JUnit XML is from an older run. A separate compiler probe also produced no result. A previous run failed before configuration because its fresh cache lacked the Foojay plugin.
- Device acceptance: not performed. The Honor must have the microphone available to Aura, and the current Windows browser needs a user-reported spoken test.

## 2026-11-04 current verification

- Earlier fresh command: `:app:testDebugUnitTest --offline --no-configuration-cache --max-workers=1 --rerun-tasks` completed successfully. XML reports: 721 tests, 0 failures, 0 errors, 0 skipped. This covers deterministic voice routing and unit-level speech policies, not device audio.
- Existing tests explicitly verify the combined `Yo, yo, yo, what is five plus five?` wake-and-command path and direct fast route to `10` without model inference; separate wake/request and partial-transcript flows are covered too.
- Current live phone state: Honor CRT-NX1 has Aura 1.0.0 installed, microphone permission granted, and `WakeWordService` running. Android's notification says it muted Aura because another voice session is active. Audio diagnostics identify ChatGPT Voice as the active recorder and Aura's input as `silenced:true`.
- System event history shows Aura's input becomes `not silenced` after ChatGPT stops recording, then is silenced again when ChatGPT starts another voice session. This confirms the blocker is concurrent Android microphone ownership. No spoken content was captured.
- No new APK was built or installed. The prior build approvals apply only to their exact recorded hashes; do not reuse them for a changed binary.
- `:app:assembleDebug` succeeded with the existing APK up to date: SHA-256 `56AEB682028300405201C334AE96AF94D70BFBC91EC4E9C0E10C4EA58925BA24`. This hash is not approved for installation.
- PC web preview restarted at `http://127.0.0.1:3008/`; after its initial compile, GET returned HTTP 200. TypeScript checking passed. Browser microphone permission and hands-free behavior remain untested.
- Fresh Windows desktop-control policy suite: 12 passed, 0 failed. This is an adjacent PC action check, not a live hands-free voice test.
- Added and ran two browser voice-route tests: common ASR number aliases are accepted only inside arithmetic, and “Yo, yo, yo, what is fine plus five?” routes to local `10`. Both passed; web TypeScript check passed. No live microphone was used.

Updated: 2026-11-04

## Browser barge-in policy — 2026-11-04

- Added interim-result barge-in handling to the browser voice hook. It stops the current speech and aborts the pending answer after two consistent non-echo partials, then keeps the microphone session available for the completed command.
- Focused assertions passed for stable interruption, echoed full and single words, filler rejection, arithmetic and wake phrase selection (12 assertions). `pnpm.cmd typecheck` passed; port 3008 returned HTTP 200.
- Not verified with a live browser microphone. Android hands-free also remains unverified while another voice app owns the Honor microphone.
- PC browser runtime: hands-free enabled through the UI; it reports “Hands-free is ready.” No spoken command or interruption was recorded in this session.
- Follow-up guard: TypeScript passed; seven focused assertions cover stable interruption and echo/filler rejection; the request-sequence check prevents a queued answer tail from restarting after interruption. Preview returned HTTP 200. Live microphone behavior remains unverified.
- PC UI test: hands-free was active; a typed arithmetic prompt returned `10` and showed the selected device-voice fallback notice. No model request was made. Audible playback, wake detection, and interruption still need a human speech test.

## Installed build and review candidate

- Installed on Honor CRT-NX1: `android/app/build/outputs/apk/debug/app-debug.apk`, SHA-256 `1B70DC97496F3C17B9CD0F55475838674D874D11A408931F564FFA799F425C42` (105,732,682 bytes), installed 20:59. Aura is open and Android reports `WakeWordService` in the foreground.
- This build keeps the microphone closed during Aura's spoken “I'm on it” acknowledgement and reopens afterward; redacts explicit credential-memory requests from chat history; selects complete deterministic commands from wake prefixes/final alternatives/live partials; and ignores a standalone wake-word fragment during active conversation.

## Automated checks

- Full Android JVM suite on the latest run: 717 tests passed, 0 failures, 0 errors, 0 skipped. Includes tests for truncated deterministic transcripts and ignoring a standalone wake-word fragment in an active session.
- Memory policy and orchestrator tests pass: explicit API key and access-token memories are rejected; an integration test confirms no memory save or Ollama/cloud call occurs; ordinary teaching and questions are unaffected.
- Exact “Yo, yo, yo, what is five plus five?” arithmetic routing is covered by tests and returns `10` locally without model inference.
- The latest full Android run had 716 passes and one timeout in `AgentOrchestratorDirectRouteTest.explicitGitHubMergeUsesExactPullNumberWithoutASelectedModel`. I added a 2-second timeout around best-effort post-answer learning/history persistence so the result flow cannot hang on stalled storage. The isolated failing test then passed (1/1); the full suite was not rerun after this code change.
- Fresh Android debug APK assembled successfully: `android/app/build/outputs/apk/debug/app-debug.apk`, SHA-256 `F6F4DE3EADA0A12026794B5B6633723CC4B2F0C5D925EC99D467202E94945150` (105,732,896 bytes). It has not been installed.
- Read-only ADB inspection confirms the connected Honor CRT-NX1 currently has `com.aura.ai.debug` version 1.0.0, last updated 2026-10-29 20:59. The newer APK is not installed.
- PC web app `pnpm.cmd typecheck` passed. These checks do not verify the phone microphone, device audio arbitration, five-minute conversation, or actual spoken output.
- PC desktop control check (2026-10-30): Aura's `open_file` had invoked unsupported PowerShell `Start-Process -LiteralPath`, then treated PowerShell process spawn as success. Replaced this with `Start-Process -FilePath ... -Verb Open` and a visible-window-title verification. Port 3008 opened `T1000-main\\tools\\rvc-server\\rvc-server\\requirements.txt` and returned `verified:true` with `requirements.txt - Notepad`; no text was entered. Twelve focused Windows-agent tests and TypeScript checking passed. The default isolated Node test runner hit `spawn EPERM`, so tests ran in-process. Chrome focus restore was inconclusive because its old title was gone and the new title matched multiple windows. Safe `type_into_field` end-to-end verification remains untested.

## Windows browser voice update

- The browser now filters a multiword transcript only when it exactly matches a fragment of the current spoken segment. This catches short speech echo such as “on it” and keeps one-word interruptions and unrelated phrases available.
- Focused voice-policy checks: 5 passed, 0 failed. `pnpm.cmd typecheck` passed on the initial change and was rerun successfully on 2026-10-29. The PC web build and live mic interruption are not yet rechecked for this change.
- An isolated development preview is running at `http://127.0.0.1:3005/` and returns HTTP 200; the served client bundle includes the new filter. Port 3008 remains on its previous build. Actual mic capture and speech interruption are not verified by the HTTP or bundle checks.
- Browser automation could not inspect the 3005 page because a saved origin permission denies page observation. No alternate browser surface or workaround was used. The live microphone test must be done manually or after the user grants that origin access.

## Windows desktop text entry

- Added a `fill_desktop_text_field` agent tool backed by Windows UI Automation `ValuePattern`. It only targets a uniquely named, visible `Edit` control, refuses password/read-only/disabled fields, sets only exact text the user supplied, verifies the value, and reports only the field name and character count. It does not click or submit.
- 11 focused parser, validation, URL, and file-scope tests passed; three new window-deduplication tests and the post-change TypeScript typecheck passed. Port-3008 `list_windows` matched the visible PC desktop and omits native handles. A live Calculator check verified duplicate UWP-window resolution, read-only control inspection (33 controls), and visible text reading. The Calculator opened for this test was closed afterward; no button was pressed and no text was entered. UI Automation field entry remains unverified.

## Device evidence and status

- Read-only logs from the older installed build showed a speech-recognizer language failure, `fastLocalRoute=false`, and first answer token after 47,979 ms. On the first test with the 20:39 build, logs showed a 3-character wake-listener command, `fastLocalRoute=false`, a model answer token after 1,291 ms, speech playback, then confirmed barge-in and service restart. No transcript text was logged; this does not prove the requested arithmetic phrase was captured.
- Device check at 21:00 during the earlier session: Aura was foreground, `WakeWordService` was foreground, Android AppOps reported mic `allow`, and Aura's recording session was `not silenced`. No successful full-question/answer test was captured on that build.
- AudioService logs confirmed Android silenced Aura while other phone applications opened microphone sessions. Aura's microphone service was released during package replacement.
- ADB currently sees the Honor CRT-NX1 over wireless debugging. The fresh candidate still needs approval and installation before any current-build microphone or voice playback test.
- The PC app reports `phonePaired:false`. Wireless ADB debugging is not the same as pairing Aura to the PC app. The phone-side local Ollama helper route is therefore not ready.

## Test procedure

1. With the newly installed build open, wait for Aura's “Ready quietly” status.
2. Keep PC chat available and release the phone mic from other voice/call apps.
3. Say “Yo, yo, yo, what is five plus five?” once.
4. Correlate `fastLocalRoute`, agent answer, and TTS completion logs. Report route, latency, and any visible error. Avoid repeated attempts before reading the first test.

## Remaining acceptance

- Continuous multi-turn conversation for five minutes.
- User interruption while Aura speaks, with playback stopping promptly and context retained.
- Reliable transcript capture on the Honor in a clean microphone session.
- PC browser microphone conversation and interruption in standalone Chrome/Edge.
- Natural original Austrian-accented voice and synthesis on both platforms.
## 2026-10-29: latest voice setup and Android candidate check

- PC web app was inspected at `http://127.0.0.1:3008/`. Settings showed Microsoft David as the active fallback voice, and explicitly showed no ElevenLabs key saved on the PC. The Austrian deep male styles are selectable design prompts, not already-installed voices. Creating samples, previewing, and saving one is still required before the PC can speak with the requested accent.
- The PC Settings view was switched to the ElevenLabs setup panel. It shows an empty API-key field, disabled save/load/create controls until a key is entered, and labels the phone key as separate. No credential was copied or transmitted.
- Voice-design prompts on PC and Android now include the requested faint metallic/futuristic timbre alongside a deep male Austrian-accented English voice. `pnpm.cmd typecheck` and the isolated Webpack production build passed. The prompt change is not a voice playback result: the PC local endpoint reports `configured:false`, so it still falls back to Microsoft David. No real-device Austrian TTS playback has been verified.
- Follow-up Android unit-test run after bounding the post-answer history write completed successfully with 717 tests, 0 failures, 0 errors, and 0 skipped, using the populated `.gradle-aura-build` cache. The Honor is currently visible over wireless ADB and has Aura version 1.0.0 installed; the F6F4 APK candidate has not been installed. This test result does not verify real-phone microphone or Austrian TTS playback.
- Reran the 9 focused Windows file/URL/history-search tests after the voice prompt change; all 9 passed. They do not cover TTS audio or Austrian accent quality.
- Latest Android unit-test run: 717 passed, 0 failed, 0 errors, 0 skipped. Current candidate APK: `android/app/build/outputs/apk/debug/app-debug.apk`, SHA-256 `F6F4DE3EADA0A12026794B5B6633723CC4B2F0C5D925EC99D467202E94945150`.
- Current read-only ADB check sees the Honor CRT-NX1 over wireless debugging with Aura version 1.0.0 installed. The F6F4 candidate has not been installed or spoken-tested; previous microphone attempts do not count as a pass for this build.

# 2026-10-30 Austrian voice state check

- **PC config check:** live `/api/elevenlabs/config` on port 3008 returned `configured:false`. This directly confirms the PC app has no active ElevenLabs credential and cannot generate or synthesize the requested Austrian voice yet.
- **Source check:** Austrian voice design generation, preview, save, selection, and speech routes are present. Source descriptions alone do not prove an accent or audio quality.
- **Phone check:** Honor is online and Aura 1.0.0 is installed/running. No audio was captured or played; phone accent remains unverified.
- No API credential was read or exposed. No API credit was used. No APK was installed.
- 2026-10-30 live phone test setup: Aura was opened on the connected Honor and the listener reported ready quietly. The app was not upgraded and permissions were not changed. No command transcript or answer appeared in current logs at that point; microphone capture had not yet been verified.
- Recheck: phone remains ADB-connected and WakeWordService remains foreground, but Chrome is foreground; no voice-command, answer, or playback-completion events are present in recent logs. Android AudioService reports Aura's recorder actively capturing at 16 kHz, not silenced, with Acoustic Echo Canceler attached. This confirms microphone capture only, not successful wake detection or transcription. PC Aura responds HTTP 200 and Ollama reports two available models; no inference was started. PC ElevenLabs config remains false.
- Official API research check: current ElevenLabs docs agree with Aura's Voice Design and save endpoint paths and required preview/description lengths. This is a source compatibility check only; no authenticated API call, credit use, preview generation, or accent playback test occurred. Windows currently exposes only US English speech voices, so its installed fallback cannot supply the requested Austrian accent.
- Focused Android integration test `HandsFreeFastVoiceCommandFlowTest`: 3 passed, 0 failed/errors. It verifies the `WakePhraseSession` output is accepted by `FastVoiceCommandRouter` for combined wake+question, two-part wake/command, and live-partial recovery. It does not exercise Android ASR, Ollama/cloud, or TTS. Gradle succeeded after Kotlin fell back from an inaccessible daemon temp directory to in-process compilation.
- `WakeWordService` now logs, without transcript text, whether a session receives its first Vosk speech hypothesis and whether a final Vosk result contains the wake phrase. `:app:testDebugUnitTest --tests com.aura.ai.agent.HandsFreeFastVoiceCommandFlowTest --offline` passed (3/3), and `:app:assembleDebug --offline` succeeded. Candidate hash: `DBF4BB1396F63995FD97119CD81F129E93C742370463EFDD25C14C2AB115F3F6`. Not installed or device-tested pending approval for that exact candidate.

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

## 2026-10-30 Android instrumentation cleanup

- The Ollama connectivity instrumentation executed against the Honor and passed the phone tunnel read and Android Ollama version/model-tag discovery checks; one model assertion lacked its expected-model argument. Gradle then attempted package cleanup and Aura (`com.aura.ai.debug`) was removed. Subsequent package listing confirms Aura is absent. Device acceptance is therefore blocked until the user approves a specific recoverable APK or build.
- Do not count this as an app test pass; the JVM suite remains 720/720, while physical-device voice checks are not currently available.

## 2026-10-30: Option 3 save flow build verification

- Option 3 preview (`TqK0pPhqb2Kaoa1VWUMI`) is selected by the user. Added a Settings action that saves that existing preview through the user's ElevenLabs API key and selects the returned voice ID; it does not create new previews.
- Focused unit results: `SettingsElevenLabsAutoLoadTest` 3/3 passed; `ElevenLabsVoiceSelectionPolicyTest` 6/6 passed; total 9 passed, 0 failures/errors.
- Debug APK built successfully: `android/app/build/outputs/apk/debug/app-debug.apk`; SHA-256 `412785D9018BD521BE4B50373ED6D863BD56EAB501E167D5BC616F54466C4EDA`.
- APK not yet installed; the earlier installation approval was for a different hash. No real-device audio/voice-quality test has been run for this build.

## 2026-10-30 web voice selection verification

- Added a Windows/web Settings button to save and select the already-generated Option 3 preview with the PC's own ElevenLabs key; no preview generation is invoked.
- `pnpm typecheck` passed. Isolated production build `next build --webpack` passed and emitted the complete route list, including the ElevenLabs settings API routes. The default Turbopack build failed on an access-denied temp folder; the Webpack build was used for successful verification.
- Current Honor check confirms Aura's prior debug build remains installed and its process is running. No current speech-turn logs or user-confirmed voice playback were available, and the new Option 3 APK is not installed.

## 2026-10-30 PC/web Option 3 check

- `pnpm typecheck` passed after the PC Settings save/select action was added.
- Isolated production build `next build --webpack` completed successfully, with ElevenLabs routes included. The regular Turbopack build first failed because it could not read a locked temporary folder; build output was separated from the current preview.
- Local PC preview now responds HTTP 200 at `http://127.0.0.1:3008/`, and its compiled client code includes the Option 3 action. This checks page delivery and bundled code, not that the connected user's ElevenLabs key accepts the saved preview or that the accent sounds right.
- No voice preview was generated. No connected key or account write was attempted.

## 2026-10-30 microphone permission diagnosis

- Honor ADB package state: `RECORD_AUDIO` runtime permission is denied (`granted=false`, flag `USER_SENSITIVE_WHEN_DENIED`) and the app-op is `ignore`. No speech input or hands-free recognition can succeed until the owner enables the permission in Android Settings.
- Opened the official Aura app-details settings page only; did not grant the permission, alter app-ops, or bypass the Android prompt. Device speech acceptance remains pending.

## 2026-10-30 follow-up: Aura foreground with mic denied

- Rechecked Honor: microphone permission remains `granted=false` and `RECORD_AUDIO` app-op remains `ignore`.
- Brought the existing Aura debug app to the foreground (`com.aura.ai.debug/com.aura.ai.MainActivity`). No build, permission, app-op, or install changes were made. The next action must be the owner's tap through Android's microphone permission UI.

## 2026-10-30 PC preview browser interaction check

- Checked the existing in-app browser tab at `http://127.0.0.1:3008/`. The host can fetch the page, CSS, and script assets with HTTP 200.
- Browser rendering failed acceptance: page appears as plain unstyled HTML; the linked stylesheet has no attached stylesheet object in this browser context. Clicking **Settings** did not open the dialog. Console log query returned no warnings/errors.
- Result: PC voice settings cannot be exercised through this preview yet. No key was submitted, no voice was saved remotely, and no voice playback was tested.

### Correction after switching to the production build

- Restarted the same port 3008 with the already-built production output and reloaded the same user tab. Styling appeared, and the **Settings** button opened its dialog.
- The dialog shows the Austrian voice section and **Save & select Austrian voice · Option 3**. The action is disabled because the PC has no ElevenLabs key configured. No key was entered and no voice playback was attempted.
- The previous unstyled/dev preview observation is superseded by this production-preview check.

## 2026-10-30 existing Option 3 selection flow

- Added a check on Windows and Android that loads the current ElevenLabs voice library before saving the preview. If Option 3 is already present in that account, Aura selects it rather than attempting a duplicate save.
- Android `SettingsElevenLabsAutoLoadTest`: 3/3 passed. The first assertion run exposed a second expected selection from startup auto-load; the test now accounts for both startup and explicit selection. The APK build succeeded with SHA-256 `56AEB682028300405201C334AE96AF94D70BFBC91EC4E9C0E10C4EA58925BA24`.
- Web `pnpm typecheck` passed; isolated `next build --webpack` passed. The rebuilt production preview on port 3008 rendered with styling, Settings opened, and the Austrian voice field was visible. Option 3 remains disabled until the PC's own ElevenLabs key is saved. No API key was entered, no PC voice was selected, and audible output was not tested.
- The APK has not been installed. Physical-device selection and playback remain untested.

## 2026-10-30 latest Honor permission recheck

- ADB lists two duplicate TLS serials for the same Honor. On the working connection, Aura 1.0.0 is installed but not running; Chrome is foreground.
- `RECORD_AUDIO` remains denied and the AppOps mode is `ignore`. Phone voice acceptance is blocked until the owner enables Aura's microphone permission in Android Settings. No permission change was made.
- The current debug APK remains uninstalled; approval is still required for SHA-256 `56AEB682028300405201C334AE96AF94D70BFBC91EC4E9C0E10C4EA58925BA24`.

## 2026-10-30 Option 3 runtime check
- ElevenLabs account lookup: PASS — saved Aura Austrian Male — Option 3 is present.
- PC Aura configuration check: NOT READY — endpoint reports `configured:false`.
- Audible playback in Aura: NOT TESTED / NOT ACTIVE — PC key is absent; Android activation also requires its own saved key and current build.

## 2026-10-30 Android fast-route regression check
- `FastVoiceCommandRouterTest`: PASS, including exact “Yo, yo, yo, what is five plus five?” -> `10` local answer.
- `VoiceReplyAcknowledgementPolicyTest`: PASS, including the 5-second delayed “I'm on it” behavior when no answer has started.
- Build invocation completed successfully using the repository-local Gradle cache. No physical microphone or speech test was possible: the connected Honor reports Aura RECORD_AUDIO denied and current candidate APK not installed.
- Diagnosis remains unconfirmed on-device: if this exact math utterance reaches the fast route, the model and acknowledgement should not run. Need current APK plus microphone permission, then compare captured transcript with the spoken result.
# Latest device observations — 2026-11-04

- Android local provider path: Aura Settings now shows Local Ollama, PC endpoint `http://192.168.8.18:11434` as ONLINE, and `qwen3:1.7b` selected. The phone's `/api/tags` request returned both installed Qwen models. A phone-originated `/api/chat` request with `think:false` returned `AURA_LOCAL_OK` in 13.68 seconds total (11.46 seconds model load, about 2.22 seconds generation); it used `keep_alive:0`. This verifies local inference, not Aura's app UI or speech output.
- Hands-free microphone: not accepted yet. The Honor currently reports Aura is muted because another voice session is using the microphone. Close that session and confirm Aura shows “Ready quietly” before testing the wake phrase or a conversation.
- PC/Android build tests: use the last recorded results in `PROJECT_STATUS.md`; no full suite was rerun for this diagnostics-only follow-up.
- Follow-up automated checks: TypeScript passed; six inline wake/arithmetic assertions passed; Android `:app:testDebugUnitTest` was UP-TO-DATE (no test methods executed). The earlier executed Android result remains 721 passed, 0 failed.


## PC voice follow-up — 2026-11-05

- User reports Aura spoke, but its words were wrong. The user could not see the transcript because they were outside the app and did not see it after returning. Exact transcript and spoken answer: **unknown**.
- Automated wake-plus-arithmetic alternative selection: **PASS**, 2/2 focused assertions. This verifies selection logic only, not actual browser recognition accuracy.
- Hidden/page-exit history flush: implemented; runtime persistence test **not run**. Post-change live PC voice test **not run**.
- `pnpm typecheck`: **PASS**. Isolated Webpack production build and loopback HTTP 200 check: **PASS**; preview stopped without replacing the regular app and its temporary 136 MB output was removed. The live PC microphone/transcript test and page-hide persistence behavior remain **unverified**. No Android device check was performed for these web changes.


## Honor Android regression retry — 2026-11-05

- Connected device state: Aura foreground microphone service running; RECORD_AUDIO and notifications granted. System audio history indicates a short other-app mic session silenced Aura, followed by Aura becoming unsilenced again.
- `:app:testDebugUnitTest --tests com.aura.ai.voice.wake.WakeWordSpeechPolicyTest --offline --no-configuration-cache`: **INCOMPLETE**. It reached `:app:compileDebugKotlin`, then stalled without further task output for several minutes; process used about 1 GB RAM and was stopped. No new JUnit report was written. No APK installation or microphone test occurred.


### Focused isolated wake-policy suite — 2026-11-05

- Compiled the exact production wake-policy and wake-detector files with the existing `WakeWordSpeechPolicyTest` in a temporary JVM harness: **PASS, 11 tests; 0 failures, 0 errors, 0 skipped**.
- Harness output and compiled classes were removed after verification. The Android app's own Gradle test still has not completed because `:app:compileDebugKotlin` stalled; there is no fresh full-app test report and no new APK/device test.


### Android response-path inspection — 2026-11-05

- Source inspection confirms the service inserts the accepted command into Room and saves a final or recovery assistant message. The ordinary voice-agent path emits its answer before best-effort learning finishes. These are code-path facts, not a passing physical-device test.
- The 5-second “I'm on it” acknowledgement only indicates that no answer token had arrived at the delay boundary. It does not distinguish speech-recognition error, model/provider delay, or TTS failure. Live test still required; diagnostic logging should record timings/state and avoid transcript contents.


## PC preview availability — 2026-11-05

- Port 3008 was down, then restarted from existing October 30 production output `.next-aura-desktop-controls`. Home page returned HTTP 200.
- This verifies page delivery only. It does not include the latest source changes or verify microphone, transcript persistence, voice recognition, or playback. No live speech was tested.


## Browser wake transcript ranking — 2026-11-05

- Added a regression asserting that, when several complete wake transcripts are supplied, Aura retains the first (browser-ranked) transcript rather than preferring a longer lower-ranked guess. The existing deterministic arithmetic route is covered with its actual predicate.
- `node --experimental-strip-types app\simple-arithmetic.test.mjs`: **5 passed, 0 failed**. `pnpm.cmd typecheck`: **passed**. Current Webpack production build completed and serves from the PC preview with HTTP 200.
- No live microphone utterance was run after deployment. These checks do not prove speech recognition, visible transcript capture, TTS correctness, barge-in, or multi-turn behavior.

## Voice command persistence verification — 2026-11-05

- Existing focused browser voice suite: **5/5 passed** after the persistence change. Project TypeScript check passed. Next.js production build completed and isolated preview on 3009 returned HTTP 200.
- No automated browser-mic or real speech test was performed. The persistence path is typechecked and production-built, but its behavior under a live background voice turn is not yet device/browser accepted.
# Original Android voice acknowledgement build — 2026-11-05

- **Automated:** `:app:testDebugUnitTest` — 721 tests passed, 0 failures/errors/skips. The result XMLs are timestamped 2026-11-05 20:25 local time.
- **Build/signature:** `:app:assembleDebug` succeeded. `apksigner verify` passed with v2 signature. Artifact identity and SHA-256 are recorded in `PROJECT_STATUS.md`.
- **Source-level behavior:** acknowledgement is emitted once before actionable voice tool execution, waits for the same `Speaker` path to report completion, and is omitted for direct answers/read-only tools. The delayed generic `I'm on it` path was removed.
- **Honor device:** not tested in this run. `adb devices -l` returned no connected devices. No install was attempted. Existing app signer comparison and app-data backup remain prerequisites before installing this exact artifact.
- **Not verified:** continuous listening, `Yo, yo, yo` wake, microphone arbitration, actual speech recognition, audible Austrian T-800 voice, Ollama reachability/model selection, barge-in, multi-turn conversation, WhatsApp launch, and SMS composer behavior. Do not treat source changes or JVM tests as device acceptance.
## PC delayed speech-echo regression — 2026-11-06

- `node --experimental-strip-types app\simple-arithmetic.test.mjs`: 9/9 passed, including new tests that filter matching delayed final speech echoes, allow unrelated speech, and expire the echo window.
- `pnpm.cmd typecheck`: passed.
- Isolated Next.js production build: passed using Webpack after clearing only this task's temporary build outputs to recover disk space. The separate server returned HTTP 200 at `http://127.0.0.1:3010/` and served Aura/Hands-free HTML.
- No physical PC microphone or audio interruption test was performed. HTTP/build checks do not verify browser speech recognition or audible TTS.

## Android provider availability policy — 2026-11-06

- The linked Android branch added tests for cloud-only readiness, cloud-first plus local fallback, local-only readiness, and incomplete cloud settings. Focused and full automated tests passed; debug APK built and signature verified.
- No phone test, provider request, or WhatsApp launch occurred. Honor remains disconnected; checks do not verify microphone, wake, speech, interruption, Ollama from phone, or live cloud fallback.

## Android listen-while-speaking implementation — 2026-11-06

- Branch unit/build checks passed: 56 app/voice tests, zero failures/errors/skips; fresh debug APK assembled and signature verified. Detailed results are in `aura-ai-integration/AI_HANDOVER.md`.
- No ADB or physical test was performed because the phone is disconnected by instruction. Wake, live mic capture, spoken response, full-duplex audio, interruption, actual Ollama/cloud calls, and WhatsApp draft launch remain pending.

## Wake-to-chat mic handoff — 2026-11-06

- The lifecycle policy prevents wake-triggered Activity startup from starting a competing standby listener; unit/build verification passed 60 tests, and APK signature verified.
- This has no real-device evidence. Test the wake launch, mic ownership, spoken answer and barge-in on Honor after reconnect and approved installation.

## Wake-triggered mic handoff policy — 2026-11-06

- Automated coverage checks that wake-triggered Activity launch does not start a competing standby listener, while a normal opted-in launch may start it. Full suite passed 60 tests and APK signature verified.
- No physical test was performed. Confirm on Honor that wake launch leaves the microphone to active chat, then test recognition, speech output, interruption, and multi-turn behavior.

## Wake service callback guard — 2026-11-06

- Added pure JVM coverage for stale callback invalidation on recognizer replacement and stop. The full Android + voice suite passes 58/58, and the APK signature verifies.
- This does not validate actual Android wake detection or background microphone behavior. No ADB or physical test was performed; live Ollama/cloud/WhatsApp checks are also pending.

## Android listen-while-speaking implementation — 2026-11-06

- Branch unit/build checks passed: 56 app/voice tests, zero failures/errors/skips; package/signature verification passed for a fresh debug APK. Detailed hash and test command are in `aura-ai-integration/AI_HANDOVER.md`.
- No ADB or physical test was performed because the phone is disconnected by instruction. Wake, real mic capture, spoken response, simultaneous mic/TTS, interruption, actual Ollama/cloud calls, and WhatsApp draft launch are pending.

## App identity correction — 2026-11-12

The original Aura and T1000 package identities were previously reversed in this session. This entry supersedes those statements.

- Honor metadata and installed APK labels: `com.aura.ai.debug` is “Aura AI” (the owner's original Terminator-skull app); `com.aura.ai` is “T1000.” Root `android/app` confirms `applicationId = com.aura.ai` with debug suffix `.debug` and label “Aura AI.”
- GitHub `ferreiraeshawn8209-app/aura-ai` branch `integration/aura-voice-consolidation` has no `android/app` directory. Its `app/build.gradle.kts` builds `com.aura.ai` and its UI strings label it T1000. That branch is not the original Aura target. Recent locale-fallback code on that branch applies only to T1000 and does not fix original Aura.
- Selected app: original Aura (`com.aura.ai.debug`). T1000 (`com.aura.ai`) is disabled for Android user 0. Aura is enabled and was launched. Neither app was uninstalled and neither data store was cleared. Backup of Aura private data: `aura-ai-integration/device-backups/com.aura.ai.debug-original-aura-before-isolation-20261112.tar`, 14,136,320 bytes, SHA-256 `5DA4C808F9AD33CC627461980161E7EB6ADF867D5B5B0136617B3171A1C7FF04`. Prior T1000 data and APK backups remain preserved.
- T1000 APK SHA `8402932206749EAC09C0EDA6F92268E4004F633C35D4189EF104F315D7FAC3BE` was installed in `com.aura.ai` after explicit exact-hash approval, then T1000 was disabled per owner request. It did not update Aura.
- The GitHub integration branch has source commits `10414666cc2473eaafdc7df8118be4becc1cb865`, `21e69a85b7f980d19c6d30d0929598a724a7ef64`, `3365106a11f87449307806f4fcf8473f97910ffb`, `49e5e272fdefee701591bf11f765594d84271ab1`; handover correction commits: `a9067f82e0c4f068560ae2979f79f31b5034a930`, `d8ad999fc8d6d9a1d51cd192b3a18eaed5e0f35a`, `8890d7832bfe1a39f44f5711f55d8ca6b05d19a9`, `66c89ef985b72be9d6ae3799a6c110e063a7d989`. These are T1000 branch changes only; `main` unchanged.
- Root `T1000-main` has no valid project Git checkout or remote (`git` resolves to the profile-level empty `master`). Per `AGENTS.md`, original Aura source under `android/app` was left unchanged. Before coding original Aura, restore/identify its proper Git checkout and remote; do not use the T1000 branch APK as an Aura update.
- Original Aura voice test is not yet verified. No claim is made that wake phrase, transcript, spoken answer, Ollama/cloud routing, or interruptions now work on original Aura.

## Original Aura live service and Ollama checks — 2026-11-12

- Device/package: Honor connected; only `com.aura.ai.debug` installed among Aura/T1000 package IDs. WakeWordService was running with RESUME action. RECORD_AUDIO was allowed/running, VOICE_RECOGNITION audio capture was active and not silenced, and Android echo cancellation was active. An ongoing foreground notification was present with no notification sound/default sound.
- This validates microphone service/permission state only. No spoken wake phrase was tested during this check; no transcript, AI response, speech output, multi-turn exchange, barge-in, or wake recovery result is claimed.
- PC and Honor both reached Ollama `/api/tags`; models discovered: `qwen3:1.7b`, `qwen3:4b-q4_K_M`.
- Direct PC API, not Aura: Qwen 1.7B with default thinking and 24-token cap returned blank response/`done_reason=length` (43.0s total, 38.0s load); with `think=false`, 64-token cap, it returned `10` (21.9s total, 20.2s load). Qwen requires adequate output budget or disabled thinking for this short-answer setup. This does not prove the installed APK uses the local source's already-present `think=false` behavior.
- No build, install, or automated tests were run.

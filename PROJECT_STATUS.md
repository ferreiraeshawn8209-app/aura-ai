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

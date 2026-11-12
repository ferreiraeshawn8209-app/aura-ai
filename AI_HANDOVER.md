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

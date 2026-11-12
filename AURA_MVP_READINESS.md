# Aura current service checkpoint

## 26 October 2026: serialize the wake-listener and tap-to-talk microphone handoff

- The user confirmed the regular mic button also showed no words. `ChatViewModel` stopped `WakeWordService` and immediately started Android speech recognition, even though `stopService()` is asynchronous and Vosk may still hold its `AudioRecord`. Added a shared capture lease: tap-to-talk waits up to two seconds for the wake recorder to shut down before opening Android recognition; stopping tap-to-talk cancels and joins Android recognition before restarting the wake listener. A timeout produces a clear error, and the mic UI remains active until final transcription arrives.
- Verification: focused capture-lease and tap-to-talk tests passed; the full Android unit suite passed **677 tests, 0 failures, 0 skipped**. `:app:assembleDebug` succeeded. APK size is 105,933,937 bytes; SHA-256 `949F792D99002C62E01366323C61BF2C287DE766A3E98DFFDF44EEC76C463758`. It is installed on the Honor CRT-NX1, and the installed `base.apk` hash matches the build. Wireless ADB is connected, but another app is currently foreground; the updated mic-button behavior still needs a live retest in Aura.

## 26 October 2026: phone wake request produced no response or error

- The user reports the latest “Yo, yo, yo” test produced no response or visible error. At the time of the device check, Aura was foregrounded, `RECORD_AUDIO` was allowed, its 16 kHz Vosk recorder was active, and Android acoustic echo cancellation was enabled. The post-test log snapshot contained no wake detection, recognized command, or agent-answer event; this attempt did not reach local Qwen or final TTS playback. This points to speech/wake recognition before model invocation, but does not identify whether the recognizer received usable speech.
- The phone has since disconnected from wireless ADB; both `adb devices -l` and `adb mdns services` currently show no device. A regular mic-button test was requested to distinguish wake detection from command recognition; no result is available yet.

## 26 October 2026: text answer arrived without spoken final reply

- The user reported the latest hands-free request produced a written answer only. This confirms the request reached an answer path; it does not confirm successful text-to-speech playback.
- Updated `HandsFreeFinalSpeechRecoveryPolicy` and `WakeWordService` to count final-answer segments that actually completed. If the final answer is incomplete or silent, Aura now attempts one direct speech fallback; completed speech and confirmed interruptions are not replayed.
- The focused recovery test passed (2 tests, 0 failures), `:app:assembleDebug` succeeded, and the full `:app:testDebugUnitTest` suite passed (674 tests across 160 suites, 0 failures/errors/skips). APK: 105,933,937 bytes, SHA-256 `3B1B67C8AA56C50CB1A44AEA6DD0404BE12DED2954EF12A721E479519E441C46`. This APK was installed on the Honor CRT-NX1; the installed `base.apk` SHA-256 matches the build output. Wireless ADB was previously connected through two duplicate transports. The latest live test result is recorded above.
- Qwen3.5:9b is not installed. The helper on `192.168.8.18:11435` is stopped and its manifests list only `qwen3:1.7b` and `qwen3:4b-q4_K_M`. Its prior registry request failed because it inherited a dead proxy at `127.0.0.1:9`. A proxy-cleared temporary pull ended before Ollama wrote a model manifest; the 5.24 GB partial blob fails the expected SHA-256 check and is not an installed model. Codex Process Jobs reports this host as unsupported (`win32`), so no detached pull is running. `tools/download-qwen3_5.ps1` parses successfully but has not been run end-to-end.

## 26 October 2026: keep final speech recovery after an acknowledgement failure

- The user confirmed the last local-Qwen turn produced a written answer but no spoken final answer. The earlier recovery policy treated a failed short acknowledgement as a reason to suppress the final-answer retry. It now allows one direct final speech attempt whenever no final segment started and the user did not interrupt.
- `HandsFreeFinalSpeechRecoveryPolicyTest` passed and `:app:assembleDebug` succeeded. The updated APK was installed and launched on the Honor CRT-NX1; local APK and installed `base.apk` SHA-256 both equal `E16C0E1557DF542088216E43F6A888B63383AD1E275C66D6A089E16A72ECA07C`.
- A fresh voice/wake regression run passed 187 tests across 40 suites with 0 failures, errors, or skips. The phone is visible to wireless ADB on two duplicate transports; Android grants `RECORD_AUDIO` and `POST_NOTIFICATIONS`, and the device-protected hands-free opt-in remains `true`.
- The full `:app:testDebugUnitTest` suite then passed 674 tests across 160 suites with 0 failures, errors, or skips. This caught two stale ElevenLabs Settings expectations; the preview-text assertions and mock speech result were corrected before the green rerun. The production APK source was unchanged by those test-only fixes.
- Read-only handset checks confirm the saved hands-free opt-in is `true` and `RECORD_AUDIO` is granted, but `WakeWordService` is not currently running. The phone is showing the lock/notification shade with Aura not in the foreground, so this does not verify the new spoken-reply attempt. User retest is pending after unlocking and opening Aura.
- The read-only `start_phone_ollama.ps1 -CheckOnly -Port 11435` probe reports Ollama 0.40.11 reachable at `http://192.168.8.18:11435` and lists `qwen3:1.7b` plus `qwen3:4b-q4_K_M`. The default `11434` model list still does not include `qwen3.5:9b`.
- The requested `qwen3.5:9b` pull's last tracked progress reached 4.3/5.6 GB (77%) on its larger layer. A fresh `11434/api/tags` check still does not list the model, so installation is not confirmed; the displayed rate and ETA fluctuate.
- The tracked CLI retry then exited with code 1 because it tried to start another server and could not open the locked Ollama app log. A direct non-streaming `POST /api/pull` is now running against the existing `127.0.0.1:11434` server; the qwen3.5 manifest is still absent, while the large blob has a fresh write timestamp. The C: drive had 13.6 GB free before this retry, so the pull has room to finish without loading the model.

## 26 October 2026: make hands-free playback report actual speech completion

- `Speaker.speakAndWait` now returns whether native or ElevenLabs audio actually completed. Native TTS callbacks distinguish `onDone` from `onError`, startup/rejection/timeout are reported as failures, and a successful phone-voice fallback remains a successful reply. `WakeWordService` no longer stops the answer because a fallback notice is present, and a user barge-in is not reported as a TTS failure.
- `HandsFreeSpeechOutputPolicyTest` and `SpeechOutputFallbackPolicyTest` passed in the targeted Gradle run (`BUILD SUCCESSFUL`). `:app:assembleDebug` also succeeded. The updated debug APK installed successfully on the Honor CRT-NX1. Android stopped the foreground listener during replacement; bringing Aura to the foreground restored the existing hands-free service. A new spoken turn on this revision is pending user verification.
- The requested `qwen3.5:9b` pull remains active in the tracked shell session. The latest progress display was 426 MB of a 921 MB layer (46%); earlier progress readings fluctuated, so the displayed rate/ETA is not reliable. `127.0.0.1:11434/api/tags` still lists only `qwen3:1.7b` and `qwen3:4b-q4_K_M`, and `/api/ps` shows no model currently loaded. The PC had about 19 GB free when checked; the requested model has not finished installing.

## 26 October 2026: recover hands-free replies that stop after acknowledgement

- The user reported that a local-Qwen voice turn spoke only “I'm on it” and never spoke the final answer. `WakeWordService` now marks queued final-answer segments separately from the delayed acknowledgement. After the queue drains, it speaks the final answer directly once if no answer segment reached playback; it avoids replay after a confirmed interruption or a speech-engine failure.
- Added focused policy coverage for the silent-final-answer recovery. `:app:testDebugUnitTest --tests com.aura.ai.voice.HandsFreeFinalSpeechRecoveryPolicyTest` passed and `:app:assembleDebug` succeeded. Debug APK SHA-256: `E8AEE3D6EEC620298E3C23CAB433AC5373BED9F74AF82E1C18AE2A3D8A58053F`. It was installed on the connected Honor CRT-NX1 and Aura was launched; the foreground wake service is running. A fresh hands-free utterance on this build is still needed to confirm audible output.
- The user also requested `qwen3.5:9b`. Ollama's official model library lists that tag at about 6.6–7.6 GB. The PC's active Ollama API on `127.0.0.1:11434` is receiving the pull; download speed is low, and the model is not installed yet. The default Ollama server's first CLI startup attempt logged a Windows access-denied error for `AppData\\Local\\Ollama\\app.log`, but its API subsequently responded and the pull began. The tracked Codex Process Jobs controller is unsupported on this Windows host, so the pull is running in the live terminal session. Restarting it did not reuse the partial blob; the current attempt is progressing from the beginning.

## 26 October 2026: verify Android-to-PC local model path

- On the connected Honor phone, Aura Settings showed `http://192.168.8.18:11435` as **ONLINE**, selected `qwen3:1.7b`, and listed both `qwen3:1.7b` and `qwen3:4b-q4_K_M`. The PC's standard `127.0.0.1:11434` endpoint is a different Ollama instance with an empty model list; the phone-compatible helper on the PC's private LAN address is the working endpoint.
- Ran Aura's built-in **Test selected model reply** on the phone. The Android app received `AURA_LOCAL_OK` from the selected Qwen model. The test sends no chat entry or cloud request and asks Ollama to unload; the subsequent `/api/ps` check returned no loaded models. This verifies app-to-PC connection, model selection, inference and cleanup for the local test flow.
- The hands-free screen showed Android had muted Aura's capture. `dumpsys audio` identified a live `com.openai.chatgpt` voice-communication recorder while Aura's Vosk `VOICE_RECOGNITION` recorder was `silenced:true`. At `00:13:53 +02:00`, Android recorded that ChatGPT's session stopped and Aura's capture changed to `not silenced`. This is Android microphone arbitration; Aura cannot listen while the phone's ChatGPT voice session owns the microphone. A single wake-to-Qwen voice turn still needs confirmation after ChatGPT Voice has released the mic.

## 25 October 2026: refine Aura's voice personality

- Updated the original Austrian male voice prompts on Android and PC to ask for a strong but intelligible Austrian German influence, a natural deep baritone, controlled rasp, confident yet friendly delivery and dry humour. The prompts explicitly avoid real-person imitation, excessive slowing and distortion. The sample now previews the requested status/command lines.
- The PC ElevenLabs speech route now receives and applies Aura's Speaking speed setting to both previews and replies. PC and Android settings explain that direct pitch adjustment is available for installed device voices; ElevenLabs pitch and accent come from the selected saved voice.
- The open PC app at `http://127.0.0.1:3005/` reports `configured: false` for its ElevenLabs key. The PC therefore cannot load or speak the custom Austrian voice until the key is saved through Aura Settings on this PC. The phone's saved key remains separate. No key was read, copied, or transmitted.
- Verification: `pnpm typecheck`, the optimized PC production build, and 9 focused Android voice-selection tests passed. `:app:assembleDebug` succeeded; APK SHA-256 is `B6322921664E9ADE524139F82778F95E05EE85F22DF549970A1A30BB36706E2C`. The updated APK was installed and Aura was opened on the connected Honor phone. The wake listener was not active immediately after launch, so Hands-free still needs to be enabled in Aura before a live listening check.

## 25 October 2026: live handset and local Qwen check

- Wireless ADB now sees the Honor handset, and `com.aura.ai.debug` version `1.0.0` is installed. Android grants `RECORD_AUDIO`; the `WakeWordService` runs as a foreground service with a 16 kHz Vosk audio session. The user reported a reply to “Yo, yo, yo, what time is it?” and later selected “Correct time; Local Qwen” in the follow-up. However, `ClockCommandRouter` answers time requests before model routing, so that request confirms wake/reply behavior but cannot prove Qwen inference. The user also reported hearing only “Give me a sec” while waiting. That was a fixed acknowledgement queued after 1.3 seconds; this revision delays it to 5 seconds and changes it to the shorter “I'm on it.” The next model test must use an open-ended question.
- Repository audit against the supplied GitHub repo: `ferreiraeshawn8209-app/aura-ai` is public, defaults to `main`, and has 25 listed branches. Open draft PR #15 covers build/Ollama repairs; open draft PR #16 covers fail-closed task verification and wake-recognizer backoff. Both are based on `main` SHA `4b48185e9f110764938f10548f80a29acda674f7`. This local `T1000-main` folder has no `.git` directory, so a local branch or commit cannot be inspected or safely created here; the dedicated-branch/commit part of the directive remains pending until this code is opened in its matching Git worktree. The Gradle wrapper is at the project root, with the Android module at `android/app`.
- PC Ollama `0.40.11` remains running on `11434` and exposes an empty model list. The existing model store has intact manifests and blobs for `qwen3:1.7b` and `qwen3:4b-q4_K_M` (8 blobs, about 3.98 GB total). Aura's helper is running separately on the PC's private Wi-Fi address `192.168.8.18:11435`; its check-only probe lists both models, and a handset TCP probe to that port succeeded. The original `11434` instance was not stopped or changed.
- A direct, one-shot `qwen3:1.7b` API request returned `LOCAL MODEL OK` in 18.6 seconds. The request set `keep_alive=0`; a follow-up `/api/ps` check found no model left loaded. This verifies the saved model and helper can generate locally, but does not yet verify Aura's Android app routed a chat through it.
- The voice provider router previously cut a local attempt off at 15 seconds when cloud fallback was available, shorter than the measured 18.6-second cold-start reply. Raised that voice-only limit to 30 seconds. `ProviderChatRouterTest` passed 7 tests and `AgentOrchestratorDirectRouteTest` passed 24 tests (31 total, no failures). `:app:assembleDebug` succeeded, and the fresh APK installed successfully on the connected Honor CRT-NX1 (`com.aura.ai.debug`, version 1.0.0). APK: 105,621,138 bytes; SHA-256 `5B616383E235ED831926AC6FB4160CCC11E09C0336603AF84AE88D80F454297D`.
- Follow-up voice repair: the spoken waiting acknowledgement now waits 5 seconds and says “I'm on it” once, instead of speaking “Give me a sec” after 1.3 seconds. `VoiceReplyAcknowledgementPolicyTest` passed 2 cases and `ClockCommandRouterTest` passed 3 (5 focused tests total); `:app:assembleDebug` succeeded. APK installed on the connected Honor CRT-NX1: 105,892,814 bytes, SHA-256 `8B631BDBC6F3C47E0118B2619676756E8DC22405EFFFC792ED4F3FA2B35275DE`. Reinstall stopped the foreground listener, so Aura must be reopened to resume hands-free. A voice request that actually reaches Local Qwen is still unverified.
- Next live gate: verify an app-originated open-ended chat and spoken reply with Local Qwen selected. The time request is handled by Aura's on-device clock shortcut, and available logs did not identify the provider used for a model request.

## 25 October 2026: self-improvement and voice capability audit

- Existing building blocks: `AgentOrchestrator` coordinates model calls, tools, result checks and recovery; `agent.tool.ToolRegistry` injects the current tool catalog; Room-backed `MemoryRepository`, `SkillRepository`, task history and `LearningEngine` retain facts, outcomes and reusable procedures. Failed skill revisions remain inactive drafts. This is workflow learning, not model-weight training.
- `ResearchRunner` performs bounded public-source research and stores reports. The Android `GitHubCodingRepository` can create a scoped `aura/code-*` branch, commit a validated set of proposed file changes and open a pull request. It does not clone the repo locally, run tests/builds in an isolated workspace, or independently verify those changes. No resource-limited self-development runner was found. There are two `ToolRegistry` classes; `AgentOrchestrator` uses the DI-set-based `com.aura.ai.agent.tool.ToolRegistry`, while the older `com.aura.ai.agent.core.ToolRegistry` is separate and should be reconciled before expanding agent tooling.
- Voice settings already include male/female grouping, speech-rate and pitch sliders, native Android TTS, ElevenLabs saved-voice loading, voice preview, and three original Austrian-male voice-design styles (cinematic deep, warm conversational, raspy gravelly) with sample generation and save/select actions. The phone voice is the offline fallback; ElevenLabs requires a saved API key and network. The user-requested original Austrian baritone direction is already represented in the design prompt, but actual selected voice quality and latency still require handset playback verification.

## 25 October 2026: full non-cached Android verification

- Rebuilt the current Android source and ran `:app:testDebugUnitTest :app:assembleDebug :app:lintDebug --rerun-tasks`; Gradle completed successfully in 13 minutes 56 seconds with all 61 requested tasks executed.
- All 667 unit tests across 159 reports passed with 0 failures, errors, or skips. Android lint reported 0 errors and 91 warnings.
- Fresh debug APK: 105,379,177 bytes, SHA-256 `DE697E7014E653C836997432C9BA21B20AF06B63CD83288B311D3067E050809F`.
- `:app:assembleRelease` completed successfully with R8/resource shrinking in 12 minutes 25 seconds. The unsigned optimized APK is 84,737,019 bytes, SHA-256 `73C7AFA8A792AD742ED63A48D0A01A27D9A035985C3B3CADD68C00EC3452662E`; `apksigner` confirmed it has no signing certificate. The package is `com.aura.ai` version `1.0.0`, and inspection confirms the Vosk English wake model plus ARM64, ARMv7, x86, and x86_64 Vosk libraries are included.
- Wireless ADB and mDNS still show no phone; the last recorded address `192.168.8.17:43505` did not connect. No Android virtual device or system image is configured either, so the APK is built but not installed or live-tested.
- The PC preview at `http://127.0.0.1:3005/` returned HTTP 200. Read-only helper checks show Ollama 0.40.11 is reachable from the phone network on port `11434`, but it exposes no models even though `C:\Users\shawn\.ollama\models` contains the `qwen3:1.7b` and `qwen3:4b-q4_K_M` manifests. The running server likely has a different `OLLAMA_MODELS` path. Port `11435` is free. The checks did not change the server; no model was loaded or inference sent.

## 25 October 2026: require PC confirmation for desktop actions

- `WindowsDesktopAgentClient` now rejects successful HTTP responses that omit the expected `opened` or `focused` confirmation, rather than filling in the requested target and claiming the action worked.
- Fixed `list_apps` request construction, which rejected the action before sending it to the PC. The client also requires the expected JSON arrays and inspected-window fields instead of presenting missing response data as an empty result.
- The connection test now also rejects HTTP 200 responses missing the required `apps` or `windows` arrays, instead of reporting a successful connection with zero results.
- The full `:app:testDebugUnitTest` suite passed 667 tests across 159 reports with 0 failures, errors, or skips. The focused `WindowsDesktopAgentClientTest` passed all 14 cases. `:app:assembleDebug` succeeded.
- Latest debug APK: 106,059,481 bytes, SHA-256 `A5B2CEC9E6FDA42768F2DA61A25F087C241FA3DD895ADBB2F08E761FEDEA6F2C`.
- `:app:lintDebug` completed on this revision with 0 errors and 91 warnings.
- Wireless ADB/mDNS show no phone; a connection attempt to the last known `192.168.8.17:43505` address timed out. The APK remains uninstalled and phone behavior is unverified. The PC is `192.168.8.18`; Ollama port `11434` is reachable but returns an empty model list, and the phone helper on `11435` is stopped. Two Qwen model manifests remain on disk; no helper or model was started.

## 25 October 2026: full Android regression and lint rerun

- The full `:app:testDebugUnitTest` suite passed 658 tests across 159 reports with 0 failures, errors, or skips. `:app:lintDebug` completed with 0 errors and 91 warnings.
- The debug APK remains 106,059,481 bytes with SHA-256 `EEE71F87A960184B8757DB71303856B0298307CFF23F25518E9D3FFAEA93D3E3`.
- Wireless ADB and mDNS still show no phone. The APK remains built but not installed or tested on the handset; wake detection, spoken reply, and interruption still need live device verification.

## 25 October 2026: report failed PC agent actions accurately

- Fixed `WindowsDesktopAgentClient` so network and HTTP errors from the paired PC propagate to Aura instead of becoming an empty response. This prevented a failed action such as opening an app from being reported as successful. The client now uses the existing Kotlin JSON library, which also allows its response behavior to run in JVM tests.
- `WindowsDesktopAgentClientTest` passed all 5 cases, covering successful desktop launch, failed HTTP 503 handling, phone-helper response parsing, and PC connection summaries. `:app:assembleDebug` succeeded. The debug APK is 106,059,481 bytes with SHA-256 `EEE71F87A960184B8757DB71303856B0298307CFF23F25518E9D3FFAEA93D3E3`.
- Wireless ADB and mDNS still show no phone. This APK is built but not installed or tested on-device. Android lint was not rerun after this change.

## 25 October 2026: keep speech recognition on complete conversational turns

- Compared the current service with the retained October 10 voice service. The current version could hand the microphone from the offline wake listener to Android speech recognition after a live partial, potentially cutting off the rest of a long request. Aura now keeps the offline recognizer on the whole wake-plus-command utterance and starts a fresh Android speech-recognition session after each spoken reply for the next conversational turn.
- `:app:testDebugUnitTest :app:assembleDebug` passed: 655 tests across 159 reports, 0 failures, errors, or skips. The new debug APK is 106,059,481 bytes with SHA-256 `A8A64D4A43A96351EE2F885F7D65365C0F6E8790D52F00C4C38C87A30FD0C83B`.
- `:app:lintDebug` also succeeded with 0 errors and 91 warnings.
- The phone disappeared from wireless ADB and mDNS after the build. Installing the new APK and testing a real spoken turn are still pending; the source/build tests do not prove handset recognition or audible replies.

## 25 October 2026: full Android regression rerun

- `:app:testDebugUnitTest :app:assembleDebug` passed with all 657 tests across 159 reports passing and no failures, errors, or skips. The debug APK is 106,059,982 bytes with SHA-256 `911C79DC8B8B5E35DF558D74FFDD1ED2D0ABE21F1869DEC1F5AE208CE575A7C0`, matching the previously installed build.
- The phone's latest AudioFlinger trace recorded additional mute/restore transitions for Aura at 13:46 SAST. No wake, command, or AI-response stages were logged. Unit tests and a successful build confirm code health, not live microphone recognition.

## 25 October 2026: hands-free microphone trace

- The phone still has Aura's foreground `WakeWordService` and its 16 kHz recorder. Android's recording history shows that it silenced Aura at 13:37:58 SAST and restored capture at 13:38:06 SAST. The service logged those mute and restore events, but no wake detection or command-capture event in that interval.
- This confirms the app can lose microphone audio when Android prioritizes another capture. A live wake test must be made while no other app is actively using the microphone; otherwise the OS can mute Aura before wake detection. The latest trace does not establish whether Aura recognized the wake phrase or handled a command.

## 25 October 2026: recheck phone access to the PC model server

- The Honor phone is connected to wireless ADB and can open a TCP connection to the PC's `192.168.8.18:11434`. The Ollama API on that port responds locally but reports zero installed/served models. Aura's on-demand PC helper port `11435` is not listening, so the phone currently has no model to select there.
- The saved local-model files and the currently running Ollama API are not using the same model store. The next local-model check needs the paired-PC helper pointed at the existing model directory, or the running Ollama instance configured to that directory. No server was started and no model was loaded, keeping the PC's current resource use unchanged.

## 25 October 2026: verify the PC pairing listener over Wi-Fi

- The PC web preview is healthy at `http://127.0.0.1:3005/` and intentionally listens on loopback. Creating a temporary phone pairing through its local API opened the separate authenticated listener on PC port `3002`; the connected Honor phone reached that port over Wi-Fi. No firewall rule was changed.
- The phone left Aura Settings before the pairing code could be entered. I revoked the unused code immediately; the PC reports `phonePaired=false`, and port `3002` is closed again. Pairing and starting the local-model helper remain unfinished, and Ollama was left unchanged.

## 25 October 2026: verify PC Settings access and restore the web preview

- The PC Settings control now has a clear accessible name, dialog hint, open/closed state, and tooltip. `pnpm typecheck` passed and the optimized `pnpm build` passed. The live preview at `http://127.0.0.1:3005/` returns HTTP 200 and its served page contains the updated Settings accessibility attributes.
- The user’s open browser tab was not reloaded so it would not interrupt the hands-free voice check; the new Settings label will appear after a refresh. A spoken wake phrase and response have not yet been confirmed on PC or phone.

## 25 October 2026: add Android voice-turn diagnostics and install on the phone

- `WakeWordService` now logs privacy-safe checkpoints for wake detection, command-recognizer readiness/final/error, accepted text length, agent answer/failure, speech playback, and total voice-turn time. It does not log transcripts or response content.
- `:app:assembleDebug` and 56 focused wake, transcript-merger, recognizer-timeout, clock-route, and direct-response tests passed with 0 failures, errors, or skips (`BUILD SUCCESSFUL`, 7m 30s). The installed debug APK is 106,059,982 bytes with SHA-256 `911C79DC8B8B5E35DF558D74FFDD1ED2D0ABE21F1869DEC1F5AE208CE575A7C0`.
- The APK update succeeded on the connected Honor phone. Opening Aura restored its saved hands-free setting: `WakeWordService` is foreground, the notification says it is ready quietly, and Android reports an active 16 kHz microphone recording that is not silenced. This confirms readiness after the update; the wake phrase, command, AI reply, and spoken playback still need one live utterance to verify the complete turn.
- The saved `backups/20261010-assistant-merge/WakeWordService.kt` used Android `SpeechRecognizer` for its listening/restart loop. The current service uses Vosk for quiet wake detection, then hands command capture to Android speech recognition. That handoff is a candidate source of the reported “I'm listening, then nothing” behavior; the new stage logs will confirm or rule it out on the next spoken test.

## 25 October 2026: recheck Android microphone readiness

- Wireless ADB currently sees the Honor CRT-NX1 with `com.aura.ai.debug` version `1.0.0` installed. Android grants `RECORD_AUDIO`; `WakeWordService` is foreground and its quiet notification says it is ready. AudioFlinger reports Aura's 16 kHz recording track active and not silenced at the time of the check.
- Audio history shows Aura's capture can be silenced when another app takes the microphone, then restored when that recording ends. The current capture is not silenced. This confirms microphone readiness, but wake phrase recognition, command transcription, and spoken reply still require an actual utterance on the phone.

## 25 October 2026: add a private PC agent listener for Android pairing

- The PC pairing action now starts a small HTTP listener on the PC's private IPv4 address at port `3002`, which is the port Android already uses. It serves only `/api/windows-control`; requests need the current bearer pairing code, and the PC preview on port `3005` remains bound to loopback. Revoking pairing clears the code and closes the listener.
- Runtime checks against the live PC preview passed: authenticated GET returned HTTP 200 (185 apps, 5 windows, and 2 saved Ollama model names); authenticated `list_windows` POST returned HTTP 200; missing credentials returned HTTP 403; an unrelated path returned HTTP 404. The phone connected over wireless ADB, and its TCP probe to `192.168.8.18:3002` succeeded while the temporary test pairing was active. The temporary code was revoked after the check; the phone still needs a fresh code entered in Android Settings > Windows desktop agent.
- `pnpm typecheck` passed and the optimized `pnpm build` passed. The PC preview at `http://127.0.0.1:3005/` still returns HTTP 200.
- Ollama `0.40.11` answers on port `11434`, but `/api/tags` is empty. Aura finds `qwen3:1.7b` and `qwen3:4b-q4_K_M` under `C:\Users\shawn\.ollama\models`; the read-only helper check confirms that the running `11434` server uses a different model store. Port `11435` remains stopped. No model was loaded and no inference was sent. After pairing, Android's **Start local server on paired PC** action can start the helper against the saved model folder without stopping the existing server.
- On the phone, `WakeWordService` remains foreground and Android reports `RECORD_AUDIO` allowed and running. The phone is currently showing another app; no spoken wake-word/response test has been completed in this checkpoint.

## 25 October 2026: show saved PC models in Android pairing status

- Aura's authenticated Windows pairing response includes model names found in the PC's configured Ollama store. Android now parses and shows saved files separately from models served by Ollama, then directs the user to start Aura's paired-PC helper. Older PC app responses that omit this field are reported as unavailable. Android's test-connection path uses Kotlin serialization for its response parsing so it can be exercised in JVM tests.
- The live PC route returned `qwen3:1.7b` and `qwen3:4b-q4_K_M`; a simulated unpaired LAN request returned HTTP 403. `pnpm typecheck` passed. The full Android `:app:testDebugUnitTest` suite passed 657 tests across 159 reports with 0 failures, errors, or skips; the HTTP-client tests passed 2 cases and `WindowsDesktopAgentConnectionSummaryTest` passed all 3 cases. `:app:assembleDebug` succeeded, producing `android/app/build/outputs/apk/debug/app-debug.apk`, 105,787,812 bytes, SHA-256 `95BFDD76421619E37DF8BB3299EBA4B6B0D60062943281A53C9029F053134B46`. The last `:app:lintDebug` run succeeded with 0 errors and 92 warnings.
- The phone reappeared on wireless ADB; `adb install -r` succeeded and Aura launched (`com.aura.ai.debug`, version 1.0.0). The PC preview returned HTTP 200 but listens only on loopback, so the phone cannot reach it over Wi-Fi. On the handset, microphone permission is granted, but the saved hands-free opt-in is `false` and `WakeWordService` is not running. The phone was locked, so no in-app hands-free activation or speech test was possible; Aura correctly left microphone capture off. The phone can reach PC port 11434, but `GET /api/tags` returns an empty model list; port 11435 is closed. Aura's PC model route still finds `qwen3:1.7b` and `qwen3:4b-q4_K_M`; the on-demand helper must be started before those files can serve inference. An `ollama list` diagnostic unexpectedly attempted to start the CLI server and timed out on an access-denied log; the existing listener (PID 10400) remained in place, and no extra server was left running. No model inference was sent.

## 25 October 2026: show the exact Windows model folder in chat recovery

- The missing-model/empty-model chat error now shows Windows' default `%USERPROFILE%\.ollama\models` folder, identifies `Ollama > Settings > Model location`, tells the user to select the existing folder and refresh, and explains that the existing tray app only needs restarting if the folder is changed. It also points phone users to the paired-PC helper and explicitly confirms Aura did not delete model files.
- `OllamaSettingsDiscoveryPolicyTest` passed all 36 cases. The full `:app:testDebugUnitTest` suite passed 652 tests across 157 reports with 0 failures, errors, or skips. `:app:assembleDebug` succeeded. Debug APK: 105,787,812 bytes, SHA-256 `F953523389A6EF17BCE69A72E2D87404F0AE7DD432CD93FD6AEB7F9B4A0046B3`.
- `:app:lintDebug` succeeded after this change with 0 errors and 92 warnings. The phone is not visible to ADB, so the updated screen and local inference still need live-device verification.

## 25 October 2026: verify saved-model discovery without starting Ollama

- The PC preview's `/api/ollama/models?port=11435` returned `serverOnline=false` and the two saved models `qwen3:1.7b` and `qwen3:4b-q4_K_M`, matching the manifests in `C:\Users\shawn\.ollama\models`. This confirms Aura can discover the local files while the Ollama API itself is empty.
- `start_phone_ollama.ps1 -CheckOnly -Port 11435` reported PC Wi-Fi `192.168.8.18`, the same two model manifests, and no Ollama listener on 11435. Check-only mode did not start or stop a server. The known prior ADB endpoint `192.168.8.17:43505` is currently unreachable, and ADB/mDNS show no connected phone.
- Static audit of `WakeWordService` and `SpeechToText` confirmed the intended loop: Vosk listens for `Yo, yo, yo`, Android speech capture handles the request, and the service schedules Vosk listening again after each reply. This does not prove recognition quality or interruption behavior on a live phone; those still require microphone testing.

## 25 October 2026: explain the local-model setup when the model is missing

- The chat error for a missing local Ollama model now says whether the server was reached and the selected model is absent, points to AI Settings > Model Location and Refresh, and gives the paired-PC helper as the route for exposing the model folder to the phone. It clarifies that Aura did not delete the model files. This replaces the less useful refresh/download-only guidance.
- `OllamaSettingsDiscoveryPolicyTest` passed all 36 cases. The full `:app:testDebugUnitTest` suite passed 652 tests across 157 reports with 0 failures, errors, or skips. `:app:assembleDebug` succeeded. The current debug APK is 105,787,812 bytes with SHA-256 `A662DD7189D20E7EAC5BBEFE56F3D06A3C9592AA06386C1B6D3372475DEDE481`.
- Fresh runtime checks: ADB and wireless mDNS show no phone; the PC preview at `http://127.0.0.1:3005/` returns HTTP 200; Ollama port `11434` responds but `/api/tags` is empty, while Aura's helper port `11435` is closed. The saved model store still contains `qwen3:1.7b` and `qwen3:4b-q4_K_M` manifests, so the running Ollama instance is not exposing those saved models. No server was started or stopped, and no inference was sent. `:app:lintDebug` succeeded after this change with 0 errors and 92 warnings.

## 25 October 2026: return verified feature answers before background learning

- Directly routed feature commands now emit their answer as soon as the action result is known, before recording the run in learning history. A slow Room cleanup or task-history write no longer delays the first spoken response. Failed direct actions publish their error alongside the answer before the same best-effort history write.
- `AgentOrchestratorDirectRouteTest` passed all 24 tests, including assertions that successful and failed action responses arrive before the learning phase. The full `:app:testDebugUnitTest` suite then passed 650 tests across 157 reports with 0 failures, errors, or skips. `:app:assembleDebug` succeeded. The current debug APK is 105,787,812 bytes with SHA-256 `49D9D1FF8F7CA1EDB8262328A195F7CA9278DA652BB852BDF48BDC562BF20C86`.
- No phone is visible to ADB, and the installed emulator image has no configured AVD; the emulator hypervisor driver is also absent. Live microphone and phone-to-PC inference remain unverified. The PC preview at `http://127.0.0.1:3005/` returned HTTP 200.
- Fresh `:app:lintDebug` succeeded with 0 errors and 92 warnings. The warning count is one higher than the prior checkpoint; the generated report is `android/app/build/reports/lint-results-debug.txt`.

## 25 October 2026: start the phone-compatible Ollama helper from Android Settings

- Android Settings now has a manual **Start local server on paired PC** action. It requires the saved PC pairing token, asks the Windows app to launch Aura's fixed helper on port `11435`, uses the saved Ollama model folder, and leaves the standard `11434` server alone. It never loads a model automatically. If the helper answers, Android saves the returned private PC URL and checks the available models; it does not switch the active chat provider. The UI now explains that this pairing token remains valid until Aura restarts on the PC or the user replaces/unpairs it.
- The Android pairing endpoint accepts only this fixed helper action with the existing pairing token; arbitrary shell commands are not exposed. The PC pairing dialog now describes this added permission. The PC web start route and phone action share the same launcher, which now recognizes an already reachable Ollama server with an empty model list instead of trying to launch a duplicate.
- If Android cannot persist the returned address after the PC starts, Settings now clears its loading state, retains the returned address for retry, and explains the failure. `SettingsCoreIntegrationTest` passed all 7 cases, including success without changing the provider and a simulated DataStore failure.
- The full Android unit suite passed 650 tests across 157 reports with 0 failures or skips. `:app:lintDebug` succeeded with 0 errors and 91 warnings. `:app:assembleDebug` succeeded. Debug APK: `android/app/build/outputs/apk/debug/app-debug.apk`, 105,787,812 bytes, SHA-256 `3C96ACBAA0EDAFF12F7C6B74F339C2991B0F632FABC37B5C574EF8A7880C2BC2`.
- `pnpm typecheck` and the production `pnpm build` succeeded after the pairing-permission description update. The local preview at `http://127.0.0.1:3005/` returned HTTP 200. ADB still lists no phone, and Ollama was not started, so the new action and local inference have not been exercised live on the handset.

## Current Android MVP audit — 25 October 2026

| Flow | Current evidence | Status |
| --- | --- | --- |
| Debug APK build | Fresh non-cached `:app:assembleDebug` succeeded; APK 105,379,177 bytes, SHA-256 `DE697E7014E653C836997432C9BA21B20AF06B63CD83288B311D3067E050809F`. | Verified as a build artifact; not yet installed on the disconnected phone |
| Android unit coverage | Fresh non-cached `:app:testDebugUnitTest` passed 667 tests across 159 reports with 0 failures, errors, or skips. `WindowsDesktopAgentClientTest` passed all 14 cases. | Verified in unit tests |
| Android lint | Fresh non-cached `:app:lintDebug` completed with 0 errors and 91 warnings. | Static analysis completed; warning cleanup remains |
| Optimized release build | Fresh `:app:assembleRelease` completed with R8 and resource shrinking; `app-release-unsigned.apk`, 84,737,019 bytes, SHA-256 `73C7AFA8A792AD742ED63A48D0A01A27D9A035985C3B3CADD68C00EC3452662E`. The package is unsigned, and inspection confirms Vosk assets/native libraries are included. | Optimized packaging verified; a signing key and installation are still needed |
| Wake phrase, hands-free turns, and interruption | Android source and regression suites cover the `Yo, yo, yo` flow, offline recognition, reply speech, echo filtering, and barge-in. The previously installed build's foreground listener and active microphone capture were confirmed; this turn-boundary change is built but not installed. | Build/test verified; latest APK install and a spoken turn remain unverified |
| Local/cloud provider selection | Settings discovery, local/cloud ordering, and connection-error handling have regression coverage. Hands-free requests now allow 30 seconds for a cold local attempt before a saved alternate provider is tried; ordinary chat retains the 45-second cap. The handset can reach the verified Qwen helper on 11435. | Code/test verified; app-originated phone inference remains unverified |
| ElevenLabs saved-voice loading | Encrypted key retrieval, `/v2/voices` saved-voice pagination, parsing, and automatic settings load are implemented. Current reports show 11 service tests and 2 settings auto-load tests passing. | Code/test verified; the phone account's live API response remains unverified |
| Phone hardware actions | Android routes and permission/error handling have unit coverage. | Runtime permissions and physical actions still need the phone |
| Release distribution | The optimized release APK is confirmed unsigned; the debug APK remains the installable development artifact. | Release signing and store distribution are not verified |

**Open runtime gates:** Wireless ADB and mDNS currently list no phone; the last known address `192.168.8.17:43505` did not connect. There is no configured Android virtual device or installed system image for an emulator fallback. A prior connected-device snapshot showed `com.aura.ai.debug` version 1.0.0 installed with Aura's foreground wake listener and microphone capture active. The fresh APK is built but not installed, and a spoken `Yo, yo, yo` command and reply still need a live utterance. The private PC agent listener was verified from the phone and then closed with the temporary test pairing; a fresh code must be created in the PC app and entered in Android Settings > Windows desktop agent. Ollama 0.40.11 is reachable on port `11434`, but it lists no models while two Qwen manifests are present in `C:\Users\shawn\.ollama\models`; the read-only setup check reports a likely model-store path mismatch. Port `11435` is free, and the helper has not been started. No model was loaded or inference sent. The PC preview returns HTTP 200. Live phone-to-PC inference remains unverified. API keys and provider secrets were not read during this audit.

## 25 October 2026: shorten Ollama port recovery

- When Aura's saved Ollama address fails and it tries a known alternate route, the model-list request now serves as the reachability check. This removes a separate sequential version request from each fallback path; the optional server-version label stays blank for a recovered route.
- `SettingsCoreIntegrationTest.failedDefaultPortUsesReachableAlternateServerEvenWhenItHasNoModels` verifies that Aura can recover the reachable alternate port without making the redundant version request; all 5 tests in that integration class passed. The full Android unit suite passed 648 tests across 157 reports (0 failures/errors), and `:app:lintDebug` completed with 0 errors and 91 warnings.
- `:app:assembleDebug` succeeded after the change. The current debug APK is 105,787,812 bytes, SHA-256 `BE2004CD84BEA68E0F309FDE1F41D4A9A7A6CE29A2C841BA539E253F8DB4D06F`. The open phone and Ollama runtime gates above still apply.

## 25 October 2026: recheck the keeper before every duplicate deletion

- Duplicate removal now recomputes the keeper's full content hash before each extra-copy deletion. If another app edits or replaces the keeper while a group is being processed, later duplicate copies are skipped instead of relying on a stale keeper hash.
- Focused duplicate-removal and music-tool tests passed. The full `:app:testDebugUnitTest` suite passed 648 tests across 157 reports with no failures, errors, or skips. `:app:assembleDebug` succeeded. Current debug APK: `android/app/build/outputs/apk/debug/app-debug.apk`, 105,787,812 bytes, SHA-256 `4DF04F13505E199106FA67F451CDB94ED180D8CE7EFD0998CD078AE67FA2F300`.
- The latest optimized `:app:assembleRelease` also succeeded with R8 and resource shrinking. Current release artifact: `android/app/build/outputs/apk/release/app-release-unsigned.apk`, 84,720,635 bytes, SHA-256 `F7146A2CD5A202BEF7DE3C9723DE7EE3F1B89F0519CD12F1E6FE18B80E85EC9C`. It remains unsigned and was not installed.
- The handset and PC model-store runtime gates remain unchanged: ADB shows no device, and the running Ollama server returns no models. The check-only diagnostic made no changes and sent no inference.

## 25 October 2026: shorten hands-free wait before a configured provider fallback

- Agent voice requests now cap a local Ollama attempt at 15 seconds when automatic fallback has a saved alternate provider. Regular chat keeps the existing 45-second local cap; local-only requests keep the user's configured timeout. A fallback still uses the saved provider order and existing hosted-charge notice.
- The hands-free service now shows the existing hosted-provider cost notice in its foreground notification instead of dropping the event. Router, notice-policy, and agent-orchestrator tests confirm the 15-second timeout reaches real `runVoice` requests; the full `:app:testDebugUnitTest` passed 648 tests across 157 reports with no failures, errors, or skips. `:app:assembleDebug` succeeded. At that checkpoint, the debug APK was 105,787,812 bytes, SHA-256 `03A844A604280B07B203EE8A3C41997DF04C8172221772F6233FF6D1C37164EF`.
- No connected phone was available for installation or live voice timing. PC Ollama currently lists no models, so no real local or cloud inference was sent.

## 25 October 2026: report a reachable Ollama server even when its model list is empty

- If Aura's saved port is down but the alternate Ollama port responds, chat now retries that reachable server even when it does not list the selected model. Ollama's 404 then produces the existing actionable model-location guidance and Aura saves the responding endpoint. This avoids claiming Ollama is offline when the PC is reachable but its running Ollama instance uses an empty or different model store.
- Added a repository regression test for 11435 refusing connections while 11434 responds with an empty model list. The test verifies Aura retries 11434, saves it, and reports `ModelNotFound` with the Windows model-location steps. The focused Ollama fallback suites passed; the full `:app:testDebugUnitTest` suite passed 644 tests across 156 reports with 0 failures, errors, or skips.
- `:app:assembleDebug` and optimized `:app:assembleRelease` both succeeded. Current debug APK: `android/app/build/outputs/apk/debug/app-debug.apk`, 105,787,812 bytes, SHA-256 `E6F4ACE44DBE08307D8F6C0B1A2DCB15669E8F21FA219B34B5B8EB4571CEE27E`. Current release APK: `android/app/build/outputs/apk/release/app-release-unsigned.apk`, 84,720,635 bytes, SHA-256 `54924C366DEF5A95F692A99D44B5A322F7EBFBF4971641FA5320C443404EE72A`; it is unsigned.
- The phone's ADB connect endpoint is advertising but refuses the connection. Check-only Ollama reports 11435 closed and two Qwen model manifests on disk; no server was started or stopped.

## 25 October 2026: preserve the reply when the user interrupts

- A confirmed voice barge-in can cancel the active assistant generation. The service now saves any partial reply that arrived before cancellation, tags it as interrupted, and restores it in chat with the status “I stopped here when you spoke.” The partial reply remains available as context for the next turn. Ordinary cancellation does not create an interrupted reply, and an already-saved assistant response is not duplicated.
- Added coverage for the save conditions, conversation-context handling, and restoring the interrupted status from message history. The focused policy and `ChatViewModelTest` suites passed.
- The current build and artifact details are recorded in the latest section above. ADB still refuses the phone connection, so the behavior is verified by tests and builds, not by a live microphone interruption on the handset.
- ADB and wireless mDNS discovery still return no phone. The behavior is verified by unit tests and builds, not by a live microphone interruption on the handset.

## 25 October 2026: verify optimized release packaging

- `:app:assembleRelease` completed successfully, including code shrinking and resource optimization. Gradle produced `android/app/build/outputs/apk/release/app-release-unsigned.apk` (84,720,635 bytes; SHA-256 `FA3AA3ABD795A1ADB5D0C71B95C794625EC1E54ADA1650A934EF6DE6C22E228B`). This is an unsigned local build artifact, not a distributable or installable release package; no release keystore was configured for this build.
- The host emitted Android Gradle Plugin deprecation warnings and a read-only SDK analytics warning. Neither prevented packaging. The optimized APK has not been installed or runtime-checked.

## 25 October 2026: keep cloud model errors separate from local model recovery

- A missing Ollama Cloud model now directs the user to check the model ID in Aura's Ollama Cloud settings. It no longer recommends Windows model folders or local-server recovery. Local Ollama's missing-model message retains the Windows model-location path and safe tray-app restart steps.
- Added a repository regression test for the hosted 404 path. It verifies the cloud-specific message and that the repository does not probe the local server. The focused cloud/error and repository suites passed; the full `:app:testDebugUnitTest` suite passed 637 tests across 155 reports with 0 failures, errors, or skips. `:app:assembleDebug` succeeded.
- Latest debug APK: `android/app/build/outputs/apk/debug/app-debug.apk`, 105,921,205 bytes, SHA-256 `DD2C677DA7E9D29F440F8258683A75CECDC14A13A824CFA6019BD07A1A6B5D4F`.
- ADB and wireless mDNS discovery returned no phone. Check-only Ollama discovery found port `11435` closed and the two Qwen manifests in `C:\Users\shawn\.ollama\models`; it did not start or stop Ollama. Phone installation, live voice behavior, and local inference remain runtime gates.

## 25 October 2026: make empty-model guidance consistent across Aura Settings

- When Ollama responds but returns an empty model list, Aura now tells the user to select the existing Windows model folder in Ollama > Settings > Model location. It includes the default `%USERPROFILE%\.ollama\models` path and directs the user to quit and reopen the existing tray app before refreshing; it warns against starting a duplicate server. The Model section now points to these same steps instead of suggesting a second server on port 11435.
- The chat's missing-model error now uses the same Windows path and safe restart guidance as the Settings screen. It tells users not to start another server.
- `OllamaSettingsDiscoveryPolicyTest` (34) and `OllamaErrorMessageTest` (2) passed; the full Android suite passed 635 tests across 155 reports with 0 failures/errors. `:app:assembleDebug` succeeded.
- Latest debug APK: `android/app/build/outputs/apk/debug/app-debug.apk`, 105,921,205 bytes, SHA-256 `F395B8DC5D95435489FF09D3D9504E39FC7CEFA7258938B8BE1323F2087EDE3F`.
- Final ADB device and mDNS discovery returned no phone, so no APK install, live microphone check, or phone-to-PC inference was performed.

## 25 October 2026: verify PC Ollama model-store state without changing it

- The check-only helper found Ollama 0.40.11 reachable at `http://192.168.8.18:11434`, but `/api/tags` exposes no models. Two manifests (`qwen3:1.7b` and `qwen3:4b-q4_K_M`) exist in `C:\Users\shawn\.ollama\models`; the helper reports that the running instance likely uses a different `OLLAMA_MODELS` location. Port `11435` is closed.
- No process was started or stopped, and no inference was sent. The PC-side model-store mismatch must be corrected before Aura's local chat can be verified.

## 25 October 2026: make missing research notifications actionable

- Research now shows whether Android is blocking scheduled update alerts while keeping the saved-report behavior clear. Its button requests the Android 13+ notification permission when needed, or opens Aura's notification settings directly to the research channel when app/channel alerts are disabled. The screen refreshes the status when returning from Settings.
- Added action-policy coverage. `ResearchNotificationPolicyTest` passed 8 tests with 0 failures/errors/skips, and `:app:assembleDebug` succeeded. APK: `android/app/build/outputs/apk/debug/app-debug.apk`, SHA-256 `F090D7BA84DEF2F811E8586B80B55E4A2656FE25C836C32E7FE60C1CE2449DC1` (105,655,638 bytes; 25 October 2026, 05:41 local).
- `:app:lintDebug` reached analysis but stopped producing output and made no CPU progress; that lint run was cancelled. The APK is not installed or live-checked on the phone because wireless ADB remains unavailable.

## 25 October 2026: recheck local Ollama discovery without starting a model

- The PC check-only probe found Ollama 0.40.11 already reachable at `192.168.8.18:11434`, but that running server exposes no models. The saved model store at `C:\Users\shawn\.ollama\models` contains `qwen3:1.7b` and `qwen3:4b-q4_K_M`; the helper reports the empty server likely uses a different model location. Port `11435` is not accepting connections. Both probes were check-only; no Ollama process was started or stopped.
- Android currently defaults a physical phone to the PC endpoint on `11435`, rejects `0.0.0.0`, and includes a Settings explanation for an empty model list. When a server exposes models, Settings discovery auto-selects an installed model if the saved selection is missing. Verified with `SettingsCoreIntegrationTest` (4), `OllamaEndpointPolicyTest` (14), and `ChatViewModelTest` (19): 37 tests passed with 0 failures/errors/skips.
- The full Android unit suite then passed 626 tests across 154 suites with 0 failures/errors/skips. This verifies policy and mocked integration paths; it does not verify Android hardware or phone-to-PC inference.
- Wireless ADB still advertises the Honor at `192.168.8.17:43505`, but the connection is actively refused (10061); the current APK cannot be installed or live-checked. The user previously asked to keep Ollama stopped for performance, so no server was started. Local model chat on Android remains unverified.

## 25 October 2026: reserve daily runs for SEO and longevity goals

- The default SEO and longevity goals could both be skipped when a user already had three active topics. Raised the shared cap to five so both requested daily goals can coexist with three other active topics, and aligned the worker's daily run limit and Research screen text with that cap. All five active topics can run once a day when they are due and the device has network access. This can use up to five model-backed research requests per day, depending on configured providers and active goals.
- Added a regression test for seeding a requested goal alongside three existing active topics and for keeping the daily run limit equal to the active cap. The focused class passed 5 tests with 0 failures/errors/skips; `:app:assembleDebug` succeeded. Current APK: `android/app/build/outputs/apk/debug/app-debug.apk`, SHA-256 `70245FB4A6565E73DA0B3A17E304B4880E559E680B33E022DB8F701BABA75480` (105,655,638 bytes; 25 October 2026, 05:36).
- ADB still lists no connected phone; wireless discovery advertises `192.168.8.17:43505` but `adb connect` is actively refused (10061). This APK is not installed or live-checked.

## 25 October 2026: Android lint audit and non-blocking daily-goal setup

- `:app:lintDebug` completed successfully with 0 errors and 92 warnings. The WebView JavaScript warnings were reviewed: the generated-app preview blocks network/file/content access and navigation, while the automation browser restricts navigation to HTTPS, disables file/content access, and rejects certificate errors. The report also found synchronous preference commits in first-run SEO/longevity setup; changed them to AndroidX `SharedPreferences.edit {}` so startup does not wait on disk. Room goal records remain the idempotency source.
- `:app:testDebugUnitTest --tests com.aura.ai.research.DefaultWebsiteSeoGoalPolicyTest :app:assembleDebug` passed. The focused policy class passed 4 tests with 0 failures/errors/skips. Current APK: `android/app/build/outputs/apk/debug/app-debug.apk`, SHA-256 `1A7C73D1D67713FF49F9BD580F636F4127825B2628C6174B223FEC5542407085` (105,655,638 bytes; 25 October 2026, 05:32).
- Wireless ADB still advertises the Honor phone at `192.168.8.17:43505`, but `adb connect` is actively refused (10061). This APK has not been installed; live wake, speech, and phone-to-PC model behavior remain unverified.

## 25 October 2026: make local-to-cloud fallback status visible

- The Android chat header now distinguishes an unreachable PC Ollama server from the existence of a configured cloud fallback. When the PC is offline or the selected local model is missing, Aura says that a cloud fallback is configured; it does not claim that cloud handled a request before a request has actually routed there. Without a configured fallback, the prior warning remains.
- Added `cloudFallbackConfigured` to chat UI state and covered both configured and unconfigured cases in `ChatViewModelTest`. The targeted class passed 19 tests with 0 failures/errors/skips. A full Kotlin source recompile succeeded, `:app:assembleDebug` succeeded, and the combined targeted test/build invocation completed successfully.
- Current APK: `android/app/build/outputs/apk/debug/app-debug.apk`, SHA-256 `7CF78DE511243B6906172F1742829385339691E20787A191E890D710459CE29A` (105,655,638 bytes; 25 October 2026, 05:18). Wireless ADB still advertises the phone at `192.168.8.17:43505`, but connecting is actively refused (10061), so this APK is not installed or live-checked yet.
- Rechecked the PC with `start_phone_ollama.ps1 -CheckOnly -Port 11435`: both Qwen model manifests remain on disk, PC Wi-Fi is `192.168.8.18`, and Aura’s Android physical-device default endpoint matches at `http://192.168.8.18:11435`. The server is stopped, as requested earlier; check-only did not start it. Provider fallback, partial-response discard, and cooldown tests passed 12 tests across 3 suites with 0 failures/errors/skips.

## 25 October 2026: spoken recovery when hands-free capture fails

- A failed hands-free command capture now keeps the detailed error in Aura and speaks a short recovery prompt, “Sorry, I didn't catch that. Please say it again.” This runs only when wake mode or voice replies are enabled and uses Aura's selected voice; speech failure is logged while the on-screen error remains available.
- Added coverage for hands-free speech feedback policy. The full `:app:testDebugUnitTest` suite passed 622 tests across 154 suites with 0 failures, errors, or skips, and `:app:assembleDebug` succeeded.
- Current APK: `android/app/build/outputs/apk/debug/app-debug.apk`, SHA-256 `80B43B0FEDB47932E75C83E63A1FEC81A0CC06C80AE6D77C70E12CC4C17443B3`. The phone still refuses wireless ADB at `192.168.8.17:43505`, so this APK has not been installed or acoustically tested.
- Read-only `netsh` inspection confirms the Aura Ollama firewall rule is already enabled for the Private profile, TCP `11435`, PC address `192.168.8.18/32`, and remote `LocalSubnet`. No firewall change is needed; the current local-model blocker is that Ollama is stopped.

## 25 October 2026: bound silent Vosk-to-platform handoffs

- When Vosk has already captured a command prefix and Aura hands the remainder to Android speech recognition, the recognizer now waits at most 4 seconds for new speech. If it stays silent or returns no result, Aura uses the captured prefix directly instead of spending up to 15 seconds and then starting another offline recognition pass. Ordinary dictation and wake-acknowledgement capture keep their existing timeout and offline-fallback behavior.
- Added policy checks for the bounded timeout and its limits. Focused voice tests passed 21 tests across `SpeechRecognitionTimeoutPolicyTest`, `VoiceCommandCapturePolicyTest`, and `HandsFreeTranscriptMergerTest`; the full `:app:testDebugUnitTest` suite then passed 620 tests across 153 suites with 0 failures, errors, or skips. `:app:assembleDebug` succeeded.
- Updated debug APK: `android/app/build/outputs/apk/debug/app-debug.apk`, SHA-256 `E90F348629BF46B8522377338F105F1D76592A7EAF23422A0DEB79B64E89A798`. The phone advertises wireless ADB at `192.168.8.17:43505` but actively refuses the connection; the APK has not been installed. Spoken wake detection, transcript quality, response speed, and TTS still need a live phone check.
- Rechecked the PC after the build with `start_phone_ollama.ps1 -CheckOnly -Port 11435`: the current PC Wi-Fi address is `192.168.8.18`, both saved Qwen model manifests are present, and Ollama is stopped on `11435`. Check-only mode did not start it. Once the user wants local phone chat again, the matching endpoint is `http://192.168.8.18:11435` while the helper is running.

## 25 October 2026: reduce premature Android speech handoffs

- Raised the Android voice command handoff threshold from three to five words. Short requests can now finish on Aura's already-open offline Vosk stream instead of switching late to Android speech recognition and waiting for new speech after the utterance has ended. Longer requests still hand off for stronger transcription.
- The focused `:app:testDebugUnitTest` run passed 20 tests across 3 suites with 0 failures/errors/skips; `:app:assembleDebug` succeeded. APK: `android/app/build/outputs/apk/debug/app-debug.apk`, SHA-256 `45D381EE5CCE9F5F80A77052AF9F0F7A90D795B823C1BB611F760CBCDCBAAAD5`.
- `adb install -r` could not update the phone: wireless debugging dropped during the build. mDNS still advertised `192.168.8.17:43505`, but the phone refused the TLS ADB connection, so the new APK remains on the PC and the phone still has the previous build.

## 25 October 2026: live Android hands-free capture recheck

- ADB currently sees the Honor CRT-NX1 phone. `com.aura.ai.debug` is installed and Android reports `RECORD_AUDIO` granted. `WakeWordService` is running as a foreground service; Android audio policy shows an active 16 kHz mono `AudioRecord` for Aura's UID and an enabled acoustic echo canceller. The live notification reads “Ready quietly in the background. Say Yo, yo, yo to start.” This proves the listener is in quiet standby with capture open, not that a spoken wake phrase was recognized or answered.
- The installed debug APK is timestamped 24 October, 06:19, newer than the latest Android source timestamp (06:17), so it includes the current source. The focused wake/voice-routing suites passed 74 tests across 8 suites, with 0 failures, errors, or skips.
- The PC is currently `192.168.8.18` and the connected phone is `192.168.8.17`, on the same Wi-Fi subnet. Aura's default Android Ollama URL, `http://192.168.8.18:11435`, matches the current PC address. A check-only run of `start_phone_ollama.ps1 -Port 11435` found both `qwen3:1.7b` and `qwen3:4b-q4_K_M` in `C:\Users\shawn\.ollama\models`; port 11435 is stopped. The check did not start Ollama or change the model files.
- Restored the PC preview at `http://127.0.0.1:3005/`; it returns HTTP 200 and is bound to loopback. The local Ollama server was not started.
- A hands-free spoken command still needs a real user utterance to verify wake detection, transcript quality, response latency, and TTS playback end to end.

## 25 October 2026: Android install and current local-model state

- ADB detected the Honor CRT-NX1 handset (`AYAV6R3707021141`). Installed `android/app/build/outputs/apk/debug/app-debug.apk` (`com.aura.ai.debug`, 105,655,638 bytes). `pm path` confirmed the package is installed, `topResumedActivity` showed `com.aura.ai.debug/com.aura.ai.MainActivity`, and the recent AndroidRuntime error log was empty. A later ADB check no longer sees the phone.
- The installed APK timestamp (24 October, 06:19) is later than the newest Android source timestamp (24 October, 06:17). Full `:app:testDebugUnitTest` passed: 618 tests across 153 report files, 0 failures/errors/skips; `BUILD SUCCESSFUL` in 2m49s, 33 tasks (32 up-to-date). Gradle needed the workspace-local `.aura-gradle-cache` because the shared user Gradle wrapper cache is inaccessible in this sandbox.
- `RECORD_AUDIO` is declared but not currently granted to the newly installed debug package. Hands-free has not been validated on this install; the user must enable it in Aura Settings and accept Android's microphone prompt.
- The PC page at `http://127.0.0.1:3005/` returns HTTP 200. Current Windows Wi-Fi address is `192.168.0.128`; the Android app's shipped physical-device Ollama default remains `http://192.168.8.18:11435`. No Ollama API listener responded on local ports 11434, 11435, or 11436, so local chat cannot run until the user starts a server. Do not start it automatically: the user previously stopped Ollama to keep the PC responsive. A live phone-to-PC Ollama request and voice capture remain unverified.
- The better fit for this 16 GB PC among the installed choices is `qwen3:4b-q4_K_M`; its Ollama listing is about 2.6 GB on disk. `qwen3:1.7b` is lighter/faster but less capable.

## 24 October 2026: local Ollama and voice-selection follow-up

- The live PC web app at `http://127.0.0.1:3005/` is set to Local Ollama on port 11435 and lists `qwen3:1.7b` and `qwen3:4b-q4_K_M`. Aura's own selected-model check returned `AURA_LOCAL_OK` from `qwen3:4b-q4_K_M` and requested that Ollama unload it afterward. Port 11434 answers with an empty model list; use port 11435 for the installed models.
- The current phone endpoint shown by Aura is `http://192.168.8.16:11435`. The Private Wi-Fi firewall rule is not installed. Aura's “Allow phone access” setup has requested the Windows administrator approval; Android connectivity is still unverified because `adb devices -l` and `adb mdns services` list no handset.
- The PC ElevenLabs config endpoint reports `configured: false`. PC voice settings expose Male/Female grouping and three Male · Austrian German styles (Cinematic deep, Warm conversational, Raspy gravelly). Those are generation presets, not active voices. The current PC voice remains Microsoft David until a key is saved on this PC and an ElevenLabs voice is loaded or created and selected. No key was read and no ElevenLabs credits were used.
- Android source has the PC Wi-Fi Ollama endpoint, model discovery/fallback, encrypted ElevenLabs key storage, and the same Austrian style selector. A live Android model reply and spoken custom-voice playback were not verified in this check.

## 23 October 2026: user report follow-up — live PC checks

- Aura's PC Ollama route returned HTTP 200 and the exact reply `AURA_LOCAL_OK` from both `qwen3:1.7b` and the selected `qwen3:4b-q4_K_M` model on port 11435. Both checks requested immediate unload; `/api/ps` then showed no loaded models. Local chat on this PC is working without leaving a model resident.
- The live web voice preview completed, but the currently selected ElevenLabs provider had no loaded voice and fell back to Male · Microsoft David. The PC `/api/elevenlabs/config` endpoint reports `configured: false`. The Austrian male styles are available as three design presets (Cinematic deep, Warm conversational, Raspy gravelly), but they cannot speak until an ElevenLabs key is saved on this PC and one generated sample is saved. A phone key does not sync to the PC.
- `adb devices -l` currently lists no device. The PC model list is confirmed; a current Android app connection/chat and Android-side voice state could not be checked from this run.

## 23 October 2026: refreshed Android local-model and voice checks

- Forced a fresh run of seven focused Android suites covering Ollama endpoint validation, physical-device address recovery, settings model discovery, ADB-tunnel fallback, ElevenLabs voice selection/service, and automatic voice loading. All passed; Gradle reported `BUILD SUCCESSFUL` in 13m 27s.
- `:app:assembleDebug` succeeded (up-to-date). The available debug APK is `android/app/build/outputs/apk/debug/app-debug.apk`, SHA-256 `B0AD164CD108B8532E484063E9A1D5EC807AF92557C0EDCA1E0386F9CDB8B250`.
- A fresh `adb devices -l` check still lists no handset, so this APK was not installed and Android local-chat or voice playback was not exercised on the phone.

## 23 October 2026: current Ollama and voice-selection check

- The live Aura web app at `http://127.0.0.1:3005/` showed Local Ollama selected on port 11435, with `qwen3:1.7b` and `qwen3:4b-q4_K_M` available and the 4B model selected. Its model-list route returned the same two models. No new inference was sent.
- The connected phone reports Wi-Fi address `192.168.8.17`; the PC is `192.168.8.16`. A phone-side TCP check to `192.168.8.16:11435` succeeded. The Android Aura screen was not opened, so its saved model/provider choice and a full phone-side HTTP model-list response remain unverified. Use `http://192.168.8.16:11435` in Android Ollama settings, then Connect & test and Refresh.
- The web ElevenLabs config endpoint still reports `configured: false`. The current voice picker lists Windows voices grouped under Male and Female; its Austrian German choices (Cinematic deep, Warm conversational, Raspy gravelly) are voice designs that must be generated and saved before they become playable voices. The create/load controls are disabled until an ElevenLabs key is saved on this PC. The Android key is stored separately and does not sync to the web app. No key was read and no ElevenLabs credits were used.
- `ollama ps` against the standard CLI/default service timed out while trying to start its server, but Aura's separate port-11435 service remained reachable and returned both models. This check did not load a model.
- Focused Android unit tests passed for Ollama model discovery/selection, ElevenLabs auto-load policy, and Male/Female voice labeling/overrides (`:app:testDebugUnitTest` with four test classes; 6m30s). The phone was on FNB Connect while checked, so Aura was not brought to the foreground or used to change permissions. These tests verify local policies, not a live phone chat or generated voice.
- A second focused Android unit run passed for wake phrase session handling, offline fallback, voice-command handoff, transcript merging, and speech-recognition timeouts (`:app:testDebugUnitTest` with six test classes; 2m02s). ADB package diagnostics still show Aura's `RECORD_AUDIO` and `POST_NOTIFICATIONS` permissions denied, and FNB Connect is foreground. This prevents a live wake-word test; no permission was granted or prompt opened.

## 23 October 2026: handset Ollama model-list request

- From the Honor phone (`192.168.8.17`), `GET http://192.168.8.16:11435/api/version` returned Ollama `0.40.6`, and `GET /api/tags` returned HTTP 200 with `qwen3:1.7b` and `qwen3:4b-q4_K_M`. The PC's Aura web settings also show the 4B model selected. No prompt was sent and no model was loaded.
- A first raw TCP probe got `context canceled` because the test client half-closed before the tags handler finished; keeping the client connection open returned the valid model list. Treat that earlier 500 as a probe artifact, not a phone/PC Ollama failure.
- The phone remains in FNB Connect, so Aura was not opened. The debug app sandbox has no saved settings file yet, so the app's live selected provider/model is still unverified. Microphone and notification permissions remain denied.

## 23 October 2026: Ollama and voice-picker report follow-up

- The web app's `/api/ollama/models?port=11435` route returned `qwen3:1.7b` and `qwen3:4b-q4_K_M`; the PC helper check reported Ollama 0.40.6 at `http://192.168.8.16:11435`. A request from the connected Honor phone to that Wi-Fi address also returned both models. The service is bound to the PC's Wi-Fi interface, so `127.0.0.1:11435` is not its usable address. No chat inference was sent and no model was loaded.
- The PC ElevenLabs config endpoint reports `configured: false`. The PC key is separate from a key saved on Android, so Austrian samples cannot be loaded or played on the PC until that PC has a key. No key was read and no credits were used.
- Updated the Android voice picker so the three male Austrian German designs (Cinematic deep, Warm conversational, Raspy gravelly) are explicit selections before sample creation, with a clear note that they are designs rather than preinstalled voices. Generated and saved samples then appear in the Male voices group. `:app:assembleDebug` succeeded in 8m45s with one Gradle worker. Installed the APK with `adb install -r` on Honor CRT-NX1, preserving app data; installed APK SHA-256 matches the built APK (`A3E035F07BEC273F43E15552AC1E2D9618DB5541B8AF58D8AB07A9058ECEC825`). The phone's foreground remained Zoho Mail, so the Aura UI was not opened or disturbed.
- Rechecked after installation: Aura's PC model route still returns both Qwen models, and the phone still reads `/api/tags` from `192.168.8.16:11435`. The PC ElevenLabs endpoint still reports `configured: false`; no key was read and no credits were used. No inference was sent or model loaded.
- The installed app currently has Android `RECORD_AUDIO` and `POST_NOTIFICATIONS` permissions denied. Hands-free wake listening cannot operate until the user grants microphone permission in Aura/Android; the app already requests it from the wake-phrase toggle and provides a Settings recovery action after denial. The phone display is asleep and Zoho Mail is still the foreground app, so no app UI or permission prompt was opened.
- Audited both Android entry points in source: the chat mic button requests microphone permission before dictation, and the chat hands-free control requests it before enabling the wake service. Denial produces an explanatory banner and an app-Settings recovery route. This is source-level confirmation only; the prompt itself was not displayed while the handset was asleep.

## 23 October 2026: PC Ollama and voice setup recheck

- The live PC app at `http://127.0.0.1:3005/` is set to Local Ollama, port `11435`, model `qwen3:4b-q4_K_M`. Its model-list API returned `qwen3:1.7b` and `qwen3:4b-q4_K_M`; port `11434` answered but listed no server models. I did not run inference, to avoid loading a model and slowing the PC.
- The check-only Ollama helper reports the current PC address as `192.168.8.16` and Ollama `0.40.6` reachable at `http://192.168.8.16:11435`, with two model manifests. On Android, use that URL, then connect, refresh, and select one of the listed Qwen models. ADB and mDNS currently show no connected handset, so the phone UI cannot be verified in this session.
- The live PC ElevenLabs config endpoint reports `configured: false`. The web voice picker has Male voices (Microsoft David and Mark) and Female voices (Microsoft Zira); it also has Austrian cinematic deep, warm conversational, and raspy gravelly design choices. Those custom options require saving the ElevenLabs key on the PC, generating samples, and saving one. The phone key is separate. No key was read/copied, and no credit-using voice generation was triggered.
- Audited the Android wake-to-reply flow: the configured `Yo, yo, yo` wake phrase enters a continuing session, ordinary spoken turns use the one-call voice prompt, and clock questions have a local model-free answer. No static source defect was confirmed in this path. Focused tests passed 32 wake, transcript, clock, voice prompt, timeout, and segmentation cases; a separate 23-case direct-route suite also passed, including wake-style clock questions. These tests do not prove live microphone capture or speech playback.
- Audited the opt-in startup lifecycle: the app starts the microphone foreground service only with saved opt-in, microphone permission, and a visible/unlocked activity. After reboot or app update, Android blocks a direct microphone-service start from the receiver, so Aura posts a resume notification instead. Five focused startup, reboot, wake-lock, and permission policy suites passed 16 tests with 0 failures. The handset is currently absent from ADB, so live resume and screen-off capture remain unverified.
- Rechecked Android local-model routing: selecting a downloaded model saves the selected Ollama provider, model ID, and normalized LAN address together; request routing tries the user's provider first, buffers/discards partial output on failure, and follows the configured fallback order. Seven focused endpoint, LAN fallback, settings persistence, and provider-router suites passed 60 tests with 0 failures. These tests use fakes and policy logic; they do not replace an on-phone request to the live PC model.

## 23 October 2026: direct LAN and current APK recheck

- Rechecked the live PC LAN endpoint without using the machine's configured HTTP proxy: `http://192.168.8.16:11435/api/tags` returned `qwen3:1.7b` and `qwen3:4b-q4_K_M`. This confirms the PC helper is listening on its Wi-Fi interface; it does not prove the absent phone can currently connect. No chat inference was sent.
- The Android full unit suite passed again: 571 tests, 0 failures, 0 errors, and 0 skipped. `:app:assembleDebug` succeeded and was up to date. APK SHA-256: `3C6F0B39F81E371BF18A31B1206649A33A396DD100FE17370CE8A4251665CE03`.
- The PC voice settings now state the actual speaking voice. The live page shows `Male · Microsoft David` as the current PC fallback, indicates an ElevenLabs key is needed on this PC, and lists the male/female device voices. ElevenLabs config remains `configured: false`; no key was read and no voice generation credits were used.
- `adb devices -l` lists no handset. The APK is available locally but has not been installed or exercised on the phone in this check. Phone-side Ollama chat, saved ElevenLabs key, voice selection/playback, and wake behavior remain live verification gates.

## 23 October 2026: phone Ollama verification and honest voice status

- Android Settings now distinguishes a missing phone-side ElevenLabs key from a custom voice that is not in the phone's loaded voice list. When a selected custom voice cannot be used because no key is saved on that phone, the summary explicitly says replies use the system voice. Added `SelectedVoiceStatusPolicyTest` for loaded custom, missing-key fallback, unloaded custom, default, and missing device voice states.
- The new focused voice-status tests passed (5 tests, 0 failures), and the full Android unit suite passed (576 tests across 149 suites, 0 failures, 0 errors, 0 skipped). `:app:assembleDebug` succeeded. APK SHA-256: `EDF2507DC2B84523A6F5797F8AC6704BD11B24A2FD1CF666412DA623034AC697`.
- Installed that APK on Honor CRT-NX1; the installed package hash matched the built APK. The phone-side `OllamaLanConnectivityInstrumentedTest` passed all 3 cases against `http://192.168.8.16:11435`, including Android API-client reads of `/api/version` and `/api/tags` and confirmation that `qwen3:4b-q4_K_M` is listed. This is live phone-to-PC discovery evidence, not a chat inference. No model was loaded.
- The Gradle connected-test cleanup uninstalled `com.aura.ai.debug` after the instrumentation run. Android clears app-private data on uninstall. I reinstalled the same APK afterward and verified its hash again; prior app-local chat history, settings, and saved keys may need to be entered again. Aura has not been opened since reinstall, so wake capture, TTS playback, and the visible voice picker still need a live app-open check. No secret settings were read.

## 22 October 2026: Ollama discovery and voice picker follow-up

- The PC Ollama server is reachable on `192.168.8.16:11435`. A direct request from the connected phone (`192.168.8.17`) to `/api/tags` returned `qwen3:1.7b` and `qwen3:4b-q4_K_M`.
- Fixed PC web discovery for Aura's port `11435`: when its local-only API receives no saved LAN-host cookie, it now finds a private IPv4 address belonging to this PC. The live `/api/ollama/models?port=11435` route now returns both models without a cookie. Port `11434` still responds but exposes no models; Aura can select the working `11435` server.
- Web and Android voice pickers now allow assigning a persistent Male/Female label to a selected voice when its engine/provider label is missing or wrong. Web labels are stored in this browser; Android labels are stored in Aura settings on the phone. Applying a label moves that voice into the corresponding group.
- Android focused voice tests passed (6 tests total), and `:app:assembleDebug` succeeded. The updated APK was installed on the connected phone with `adb install -r` (SHA-256: `0C6F8DFDB93EE1DA90F9AB8741A1F71D0F54915DFFDD67E2258331E590050576`). Aura was not opened on the phone, so its Settings and chat UI have not been exercised after install.
- `pnpm run typecheck` passed for the web changes. PC ElevenLabs configuration reports `configured: false`; the Austrian deep male option generator remains available, but its key must be saved separately on the PC before voice samples can be created there. No voice samples were generated and no ElevenLabs credits were used.

## 22 October 2026: Android full-suite and microphone permission audit

- Ran all Android unit tests after fixing two test-fixture issues: the obsolete listen-address chat test now covers a genuinely invalid API path (physical-device chat intentionally recovers old `0.0.0.0` settings), and the ElevenLabs settings test now supplies the newly required voice-gender override flow. `:app:testDebugUnitTest` passed all 558 tests.
- The connected Honor still has FNB foreground. Android reported `RECORD_AUDIO` denied for Aura, which would prevent hands-free from hearing any wake phrase. Granted Aura's already-requested runtime microphone permission; verification now reports `granted=true`.
- The microphone service is not running, and Aura was not opened or enabled over FNB. No audio capture was started. Aura's first-run Settings, saved hands-free opt-in, and real wake/response behavior remain unverified on the handset.

## 22 October 2026: follow-up to Ollama and voice selection report

- Rechecked the live PC web settings: local Ollama is selected on port `11435`, and the server returns `qwen3:1.7b` and `qwen3:4b-q4_K_M`. The standard `11434` Ollama instance responds but has no models. The Aura helper intentionally listens on the PC LAN address `192.168.8.16:11435`, so `127.0.0.1:11435` is not its endpoint.
- ADB port forwarding is present from the phone to the PC's private `11436` bridge. The bridge log records phone request bytes and a `1020`-byte Ollama response for `/api/tags`, consistent with the PC's current response. The Android instrumentation runner still stalled before reporting a test result, and the handset's raw `nc` command did not expose the body, so this verifies bridge forwarding but not Aura's Android UI/chat parsing. FNB remains foreground; Aura was not launched.
- Android voice grouping now checks explicit gender hints in TTS engine feature metadata as well as voice names, so opaque device voice IDs can still be grouped Male/Female when the engine supplies that metadata. Added regression coverage for `gender=male` and `voice_gender:female` hints. `SpeechVoiceGenderPolicyTest` passed and `:app:assembleDebug` succeeded. Installed APK SHA-256 matches the build: `101984C4697BD2E0E0D5AF4A742DFABC2031386BC762843DBD889A268E5F9CE5`. Aura was not launched; FNB remained foreground.
- The web voice selector currently lists Male and Female Windows voices. The PC ElevenLabs status is still `configured: false`, so the Austrian deep male samples are not available on the PC yet. The phone's ElevenLabs key is stored separately. The Android picker and voice-design controls are in the installed APK, but the phone voice list has not been opened in this session.
- The targeted Ollama and voice unit tests and debug APK build completed successfully. The PC model endpoint is operational. The Android app-level Ollama connection remains unresolved because both live instrumentation probes stalled before reporting network results. The PC's custom Austrian voice remains unavailable until its ElevenLabs key is saved there.

## 22 October 2026: phone Ollama recovery and voice selection

- The phone can reach Ollama through both its PC ADB reverse bridge at `127.0.0.1:11436` and directly at `192.168.8.16:11435`; `/api/tags` returned `qwen3:1.7b` and `qwen3:4b-q4_K_M` through both routes. This confirms the server and phone-to-PC routes are live, but does not by itself confirm a reply from Aura's Android chat screen.
- Added a direct LAN chat regression test for the phone's configured `192.168.8.16:11435` route. It and the endpoint-recovery, ADB-tunnel chat, and voice-loading tests all pass.
- Fixed physical-phone recovery for saved emulator and wildcard addresses. Settings discovery and the actual local chat request now try the last usable PC LAN address or the ADB tunnel instead of stopping on `10.0.2.2` or `0.0.0.0`; an explicitly enabled ADB tunnel remains selected. Added regression cases for LAN recovery, tunnel fallback, chat through the recovered tunnel, and preserving emulator behavior.
- The voice picker now offers **Reload saved voices** and **Change key** even when an ElevenLabs key is already stored, and explains that Austrian options appear under Male after a sample is previewed and saved. The key remains stored per device. Voice design still requires tapping the create action and uses ElevenLabs credits; no samples were generated in this turn.
- Added the 10-minute Ollama keep-alive policy for hands-free conversations and a Settings explanation of its PC-memory use.
- Focused Android Ollama and voice unit tests passed, and `:app:assembleDebug` succeeded. Installed the APK with `adb install -r` on the connected phone. FNB was still in the foreground, so Aura was not opened; the chat screen, saved phone voice list, and audio playback remain unverified on-device.
- The live PC web app on port `3005` reports Ollama online with `qwen3:1.7b` and `qwen3:4b-q4_K_M`. Its ElevenLabs config reports `configured: false`; the Android key does not transfer to this PC. No key was read or copied, and no ElevenLabs request or credit use occurred.
- Revalidated the running PC app and phone route: Aura's web settings currently select local Ollama on `11435`, list both Qwen models, and a short `qwen3:1.7b` chat through Aura's route returned `OK`. Port `11434` answers but lists no models. The phone's system `curl` retrieved both models from `192.168.8.16:11435` and through `127.0.0.1:11436`.
- The installed Android package currently has no `t1000_settings.preferences_pb` DataStore file, so Android has not persisted local provider/model settings in this install. FNB is foreground; Aura was not brought forward. Its in-app Ollama chat and voice picker therefore remain unverified on the handset.
- The open PC voice picker labels its installed voices Male (Microsoft David/Mark) and Female (Microsoft Zira). The Austrian deep male ElevenLabs voice still cannot be loaded or created on this PC because its key is not configured there; the phone key remains separate. Voice design was not triggered and no credits were used.

## 22 October 2026: Android microphone permission recovered

- A read-only phone check showed `RECORD_AUDIO` was denied on the installed Aura debug app, so its wake listener could not receive any audio. Granted the app's already-requested microphone permission through Android's package manager; the permission now reports granted. The app itself and its wake service were not launched.
- FNB was the foreground app and Aura's wake service was not running. I left FNB untouched; therefore this confirms the permission blocker is cleared but does not verify hands-free acoustically or confirm the in-app wake toggle.
- Focused Android unit tests passed for voice, wake phrase, barge-in, clock reply, Ollama chat fallback, and ADB tunnel fallback: `:app:testDebugUnitTest` (BUILD SUCCESSFUL, 1m 11s). The first Gradle attempt used the locked user-level cache and failed; rerunning with the project-local Gradle cache succeeded.
- Re-ran `AgentOrchestratorDirectRouteTest`; all tests passed. Its voice clock case confirms “what time is it” returns from the phone clock without waiting on Ollama or a cloud model.

## 22 October 2026: PC Ollama request and voice-key status

- The open PC web Settings page reports Local Ollama selected and lists `qwen3:1.7b` and `qwen3:4b-q4_K_M`. A short request through Aura's own `/api/ollama/chat` route returned HTTP 200 and the expected `AURA_WEB_OLLAMA_OK` response using Qwen 1.7B. This verifies the PC web companion's local chat route; the phone's prior tunnel API inference succeeded, but its Aura chat screen was not opened while another app was foreground.
- The PC ElevenLabs config endpoint still reports `configured: false`. Updated the device-voice setup text to say plainly that the key must be saved in Aura on this PC and that a phone key does not transfer. After selecting **Set up Austrian deep male voices**, the existing key field can be filled, then the three samples can be generated, previewed, saved, and selected.
- The voice picker in the current web UI shows Male and Female groups for identified device voices. `pnpm run typecheck` passed after the status copy change. No ElevenLabs request or credit use occurred.

## 22 October 2026: phone Ollama response timeout repaired

- The phone's ADB reverse tunnel successfully listed both PC models, but a phone-originated chat request returned an empty response. The tunnel proxy kept its five-second socket-connect timeout active for the entire response; Ollama model generation exceeded that timeout.
- The bridge now clears the socket timeout after connecting. `python tools/test_ollama_adb_proxy.py` passed a simulated reply delayed beyond five seconds. The stop helper now verifies the recorded loopback listener before terminating it and records process start time so it does not silently orphan a tunnel process.
- Stopped and restarted only Aura's loopback bridge; the Ollama server stayed running and the phone remained in its existing app. PowerShell parsing passed. From the phone, `/api/tags` returned `qwen3:1.7b` and `qwen3:4b-q4_K_M`; a phone-to-PC chat with Qwen 1.7B returned the expected `AURA_LOCAL_OK` response in 11.7 seconds with `keep_alive=0`, and Ollama's `/api/ps` then reported zero loaded models.
- The live response proves phone-to-PC Ollama inference through ADB, but Aura's Android UI was not opened because BarkPro was foreground. Model selection and chat in Aura itself still need that in-app confirmation. This PC still has no ElevenLabs key configured; custom voice listing/design remains blocked until the key is saved in Aura on this PC.
- The web Settings refresh and voice gender-label fixes from the preceding checkpoint passed `pnpm run typecheck`; `SpeechVoiceGenderPolicyTest` passed and the updated APK was installed on the connected phone. The browser companion returned HTTP 200 and the model route listed both Qwen models.

## 22 October 2026: phone Ollama tunnel and voice picker follow-up

- PC Ollama at `192.168.8.16:11435` responds with `qwen3:1.7b` and `qwen3:4b-q4_K_M`; Aura's web model route also returned both. No chat inference was started.
- Direct phone-to-PC HTTP had timed out. Added a loopback-only PC bridge on `127.0.0.1:11436` plus an ADB reverse mapping to the connected Honor. `connect_phone_ollama.ps1` starts or reuses it and prints both models; the bridge does not change firewall rules or expose an Ollama port on other interfaces.
- Android's ADB tunnel setting now points to `http://127.0.0.1:11436`. The chooser marks the currently selected voice. The APK build succeeded and was installed with app data preserved; SHA-256: `D14A76F04799053CD1D65AC1BD137313892C0F0295C935C40468BEDBD4E113BE`.
- TypeScript typecheck passed. The Android instrumentation runner started but stalled during both the Retrofit and raw-socket phone probes without producing a result; those runs were stopped. Therefore the phone app's full HTTP response through the tunnel remains unconfirmed. In Aura Settings, enable **Use ADB tunnel**, then **Connect & test** and refresh the model list. Rerun `connect_phone_ollama.ps1` after ADB disconnects or a reboot.
- The PC's ElevenLabs status is `configured: false`; its custom voice picker cannot list or create the Austrian deep male options until a key is saved in Aura on that PC. The phone and PC keep separate keys. Device voices remain grouped under Male and Female where the speech engine provides a clear label; unknown voice metadata stays under Other. No ElevenLabs credits were used.

## 22 October 2026: local-first Ollama and voice setup repair

- The web companion now defaults to local Ollama on port 11435, checks the alternate local port if the chosen port has no models or is offline, and remembers the working port. Fresh web setup selects Ollama automatically when a local model is found. TypeScript typecheck passed.
- Android now defaults to local Ollama with `qwen3:1.7b`; older unconfigured OpenRouter defaults fall back to that local-first setup. The existing endpoint fallback can switch between 11434 and 11435 after confirming a model is served. `:app:assembleDebug` succeeded in 6m 37s.
- Installed the updated debug APK over Aura on the connected Honor. The installed package SHA-256 matches the built APK: `21D0E4A7351AA3B39A56B573D525B63F92D6EB4D5F9BA595BBA2F547422631BF`. The app was not opened from ADB.
- The live PC Ollama route returns `qwen3:1.7b` and `qwen3:4b-q4_K_M`. No model inference was started. The web voice selector shows Male and Female device voices, but the PC has no ElevenLabs key saved (`configured: false`), so its custom Austrian deep male voices cannot load or be created yet. Keys are separate on the PC and phone; saving the PC key now triggers voice-list refresh automatically. No ElevenLabs credits were used.

## 22 October 2026: fresh-install Ollama port default

- Updated the Android fresh-install Ollama endpoint from the empty `11434` port to the live Aura PC helper at `http://192.168.8.16:11435`. The local fallback now switches between `11434` and `11435` in either direction, only for private-LAN IPv4 hosts and only after models are confirmed.
- Rechecked the PC helper: HTTP 200 with `qwen3:1.7b` and `qwen3:4b-q4_K_M`. The focused `OllamaLocalPortFallbackPolicyTest` (2), `T1000SettingsDefaultsTest` (6), and `OllamaSettingsDiscoveryPolicyTest` (25) passed with no failures; `:app:assembleDebug` succeeded. APK SHA-256: `A7D5A70240D8434B62AF5DBA71FA1682CF3499D078625B7115B0A65589D2C1D2`.
- The new APK was not installed because the phone had a different app in the foreground and device UI work was paused. The connected phone's earlier model-list request passed against `11435`, but its saved provider/model are still unconfigured. No model inference was run and the PC ElevenLabs key remains absent.

## 22 October 2026: live local model connection and PC voice-key status

- Started Aura's on-demand Ollama helper on the PC at `192.168.8.16:11435`. The existing `11434` service remains untouched and still lists no models.
- The same-origin Aura Ollama start route confirmed the helper was already running, and the authenticated local model-list route returned `qwen3:1.7b` and `qwen3:4b-q4_K_M` with `serverOnline: true`. A direct request to `http://192.168.8.16:11435/api/tags` returned HTTP 200 with the same two models. The Android network test for this address/port had passed earlier; no model inference was run in this checkpoint.
- Re-ran `:app:connectedDebugAndroidTest` on `CRT-NX1 - 15` against `http://192.168.8.16:11435` with expected model `qwen3:4b-q4_K_M`; Gradle reported `BUILD SUCCESSFUL` in 1m 45s.
- The Android voice picker now exposes the masked ElevenLabs key field and `Save key & load voices` action when no key is configured. Voice design stays disabled until a saved or entered key is available. `SpeechVoiceGenderPolicyTest`, `SpeechVoicePresetPolicyTest`, and `ElevenLabsSpeechServiceTest` passed; `:app:assembleDebug` and `:app:installDebug` succeeded on the connected Honor. App data preservation was not verified for this install.
- Android's `RECORD_AUDIO` permission was re-granted after the user had previously requested hands-free operation. On first launch, Aura showed `Turn on hands-free` and `No model provider is configured`; the in-app switch remains off and `WakeWordService` was not started. The phone's direct network test passes, but its saved Ollama endpoint/model still need in-app setup. A later UI hierarchy read failed and 1DM appeared in the foreground, so phone UI automation stopped; no further taps were made.
- Android reported `restoreFinished: 0` when asked to restore `com.aura.ai.debug` from its available restore set, but no `shared_prefs`, DataStore, or Room database files were present afterward. Prior phone settings/history preservation is therefore unverified; the backup rules explicitly exclude the device-bound secure-key preferences, so an ElevenLabs key stored only on the phone may need to be entered again.
- The current PC web app still reports ElevenLabs as unconfigured, and its voices endpoint returns 401. The key must be saved in this PC's Aura Settings; no key was copied from the phone or chat, and no ElevenLabs credits were used.
- No firewall rule or network security setting was changed. The helper is bound to the PC's private Wi-Fi address. Keep the on-demand server session open while using local models.

# Aura Android MVP readiness

## 22 October 2026: Ollama disk discovery and voice-picker fixes

- The Windows app's local-model refresh reads Ollama's saved manifest folder directly when the selected server is empty or offline. The live PC endpoint returned `qwen3:1.7b` and `qwen3:4b-q4_K_M` in 3.3 seconds with `serverOnline: false`; Ollama remains stopped. Selecting a downloaded model switches Aura to port `11435`, and the server still starts only after the user taps the start button.
- The `11435` start route stores the PC's private Wi-Fi address in a same-origin, HttpOnly cookie. Model discovery and chat read the cookie independently, so they do not rely on one API route mutating a shared Node environment variable.
- Android now retries its saved private PC address on port `11435` if a request to `11434` fails, and saves that endpoint only after confirming the selected model is available there. Saving a newly designed Austrian voice also adds it immediately to the Male voices picker if ElevenLabs' list has not refreshed yet.
- The voice picker supports three original Austrian-accented deep male samples, preview, save, and selection on Android and web. Clearly identified voices appear under Male or Female; ambiguous provider entries remain marked as unspecified instead of being mislabeled. Voice design uses ElevenLabs credits only when a user taps create.
- `pnpm run typecheck`, Android `:app:compileDebugKotlin`, the focused Ollama/voice/wake tests, and `:app:assembleDebug` succeeded. The updated APK installed over the connected Honor with app data preserved; APK SHA-256: `A60B9911B56566783BEF9446AF06C5423D02682263D3CE37B9CE6E1903CC1E84`.
- The live web app returned HTTP 200. The PC has no ElevenLabs key configured (`/api/elevenlabs/voices` returns 401); the Android key is stored separately. No voice samples were created and no ElevenLabs credits were used. No local model inference is possible until the user explicitly starts Ollama on the PC. This update did not start Ollama, change the firewall, or load a model. Hands-free acoustic behavior and phone inference still need an unlocked-device trial.

## 22 October 2026: use saved Ollama models alongside an existing server

- A fresh read-only check confirms the PC Ollama server is reachable from the phone network at `http://192.168.8.16:11434` and reports version `0.40.6`, but `/api/tags` is empty. The configured `C:\Users\shawn\.ollama\models` store contains Qwen3 1.7B and 4B manifests. No Ollama process was stopped and no model was loaded.
- `start_phone_ollama.ps1` now accepts an optional `-Port` value (default remains `11434`). When the current tray server uses a different model store, the helper explains how to launch the saved store on an unused port such as `11435`, then enter the printed PC address in Aura. The Android empty-model message shows this recovery path.
- PowerShell parsing passed. `-CheckOnly` on the default port confirmed the live server/model-store mismatch; `-Port 11435 -CheckOnly` confirmed no server is listening there. Both checks left processes and model state untouched. `:app:testDebugUnitTest --tests com.aura.ai.ui.settings.OllamaSettingsDiscoveryPolicyTest` passed all 25 tests, and `:app:assembleDebug` succeeded. The new APK was installed over Aura while preserving app data; its SHA-256 `5CD3490DE34CA65A3CD1242348A076882EFEC79C47333AA49F6DDFA0D87E5375` matches the installed package. I did not open Aura, start microphone capture, or load a model.
- Android's [Doze guidance](https://developer.android.com/training/monitoring-device-state/doze-standby) says Doze can suspend network access and ignore wake locks. The earlier 97-second screen-off probe versus 289 ms while awake makes device idle a plausible contributor, but that timing alone does not establish Doze as the cause. No Wi-Fi lock was added.

## 22 October 2026: installed phone voice-listener checkpoint

- The updated debug APK is installed on the connected Honor with app data preserved; the installed `base.apk` SHA-256 matches the workspace APK (`5CD3490DE34CA65A3CD1242348A076882EFEC79C47333AA49F6DDFA0D87E5375`). Android AppOps reports `RECORD_AUDIO` allowed, but no `WakeWordService` is registered and the last recorded microphone operation was about 16 hours earlier.
- This means the phone is not currently listening, so live acoustic wake, command transcription, spoken reply, and interruption cannot be inferred from the successful build. The user needs to open Aura and enable Hands-free in the app for a live trial; I did not launch the service or microphone from ADB.
- Follow-up read-only check now sees `WakeWordService` running as a foreground service with `RECORD_AUDIO` active. Its notification says, "Listening for your next request." This confirms the listener is on, but does not prove that Aura recognized a wake phrase, transcribed a request, or completed a spoken reply.

## 22 October 2026: Windows duplicate-music flow audit

- Audited the PC web app's folder picker, recursive audio scan, SHA-256 matching, review selection, and confirmed removal path. It requests access only to the folder selected in Chrome/Edge, keeps one file per exact byte-for-byte match, rechecks the duplicate before deleting it, and skips a file changed after review. Different files with the same size are not treated as duplicates.
- Ran a temporary in-memory check against the actual `app/music-library.ts` module. It verified nested-folder grouping, same-size non-matches, keeper preservation, selected duplicate removal, and changed-file protection. All assertions passed; no real music folder was opened or modified.
- Current live gates at that check were: the Honor had no `WakeWordService` registered, and the PC Ollama listener exposed no models. I left the phone and Ollama unchanged; acoustic wake testing requires Aura to be unlocked and hands-free enabled, and local model inference requires an Ollama server exposing the selected model.

## 22 October 2026: prefer complete browser wake transcripts

- The web speech hook previously chose the first matching SpeechRecognition alternative. A short homophone result such as “you, you” could win before a later alternative containing “yo, yo, yo” and the request, dropping that request. The new `app/hands-free-policy.ts` ranks complete wake phrases first, prefers the longest attached command, then considers a continuation or partial wake phrase.
- Seven focused assertions passed for complete-phrase priority, homophones, pending continuation, partial-wake hold, and strict three-word activation. `npm run typecheck` passed, and the existing preview at `http://127.0.0.1:3005/` returned HTTP 200 after the change. I did not run a production build because an isolated copy would have scanned the project's old build caches; the running preview was left intact.
- Live microphone permission and acoustic recognition are still unverified. The browser inspection tool could not identify the active page URL with enough confidence, so I did not interact with the browser or activate its microphone.

Updated 22 October 2026 after preventing TTS playback failures from cancelling hands-free answer generation and avoiding unnecessary microphone restarts after speech has already ended. The latest APK is installed on the connected handset. This is an evidence-based snapshot of the Android MVP, not a claim that every requested Aura feature is complete.

## Core flows

| Flow | Current evidence | Remaining proof or dependency |
| --- | --- | --- |
| Chat with a selected provider | Android provider routing and fallback have unit coverage. Earlier PC checks completed a short `qwen3:1.7b` request through Aura and unloaded the model afterward. In the current check, the PC's `11434` API responds but lists no models; two Qwen manifests remain in the model store. | No current handset is attached to ADB, and the running `11434` server has no visible models. Android provider discovery and a phone chat remain unverified. |
| Local model on a phone | Android source defaults to the LAN helper port, rejects `0.0.0.0` and emulator-only `10.0.2.2` on a physical phone, and retries the alternate port when appropriate. The current PC Wi-Fi address is `192.168.8.18`; the configured model store contains `qwen3:1.7b` and `qwen3:4b-q4_K_M`. | The running `11434` server lists no models and the phone helper on `11435` is stopped. ADB and wireless mDNS currently show no phone. After reconnecting the phone, start Aura's paired-PC helper on the trusted home Wi-Fi, then refresh the model list and verify a short local chat at `http://192.168.8.18:11435`. |
| Hands-free voice | Android has Vosk wake detection for `Yo, yo, yo`, command capture, continuous conversation, TTS, echo filtering, and barge-in paths. The current full unit suite and focused wake/turn-taking suites pass. | The user reports that the phone wake phrase still gives no completed response. No handset is attached to ADB, so microphone capture, an audible reply, follow-up turn, screen-off behavior, and interruption remain unverified on hardware. |
| Voice output | Android and web code offer Male/Female groups and original Austrian male styles (cinematic deep, warm conversational, raspy gravelly). Android prefers a saved cinematic-deep Austrian male voice when no explicit voice is saved; the PC web picker follows that preference. | The PC reports no ElevenLabs key configured. The phone's key/voice state cannot be checked without the handset. Custom voice playback remains unverified; creating a voice uses ElevenLabs credits. |
| VirtualDJ control | Android can test the PC's Network Control connection, control Automix/playback, and queue tracks already selected in VirtualDJ. Five new request-level tests cover `/query`, `/execute`, state verification, auth headers/errors, and rejection of public hosts. | Live control is unverified because no VirtualDJ session was used. The official plugin requires VirtualDJ 2023+ and a Pro license; Android cannot add arbitrary local-library or QR-request files to VirtualDJ, and this Android build has no BeatKulture QR event feed integration. |
| Android actions | Phone flashlight, media-volume, battery/device status, direct calls/SMS, and app-risk review have deterministic routes and policy tests. | The handset is currently unavailable to ADB, so its runtime permissions and live hardware/call/SMS behavior are unknown. Android OS limits still apply. |
| Daily SEO and research | The phone's setup preferences mark the requested BeatKulture SEO and longevity goals as seeded. Android JobScheduler currently contains an Aura WorkManager periodic job with a network constraint; source schedules this work every 24 hours. SEO reviews now compare against the last completed report and show only progress backed by exact same-site pages fetched in the current run. | This confirms goals and recurring work are registered, not that the worker completed a report or delivered a notification. A report/notification result still needs an unlocked-app check and successful provider/web access. The SEO run is read-only and produces recommendations; it does not edit or deploy the website. |
| On-device app risk review | Explicit malware/spyware requests route to a local review of non-system apps for granted sensitive permissions, enabled accessibility/notification access, device-admin status, and install source. Policy and deterministic-route tests exist. | This is a risk-signal review, not antivirus: app code and system apps are not scanned, a signal is not a malware verdict, and Android does not let Aura silently block or uninstall apps. Live package-inventory behavior still needs an unlocked-phone check. |

## Build evidence

- Current local-model check (25 October 2026): the PC Wi-Fi address is `192.168.8.18`. Ollama `0.40.11` responds on `127.0.0.1:11434`, but `/api/tags` is empty; port `11435` is closed. `start_phone_ollama.ps1 -CheckOnly -Port 11435` found `qwen3:1.7b` and `qwen3:4b-q4_K_M` in `C:\Users\shawn\.ollama\models`. ADB and wireless mDNS list no phone. No model was loaded and no inference was sent.
- `VirtualDjClientTest` passed all 5 request-level tests. It verifies the Network Control HTTP request contract and failure handling with a local interceptor; it did not contact a VirtualDJ installation. The app APK is unchanged by this test-only addition and remains at SHA-256 `3950D847B96E5657C3477ADBF3CC04C339D72E77C72F0A50285D0512CF019F05`. The [official Network Control plugin notes](https://virtualdj.com/wiki/networkcontrolplugin/1000) require VirtualDJ 2023 or later and a Pro license.
- Current handset gate check: the Honor CRT-NX1 is asleep, `RECORD_AUDIO` is granted, the device-protected Aura hands-free opt-in is `enabled=false`, and no `WakeWordService` is registered. CAMERA, CALL_PHONE, and SEND_SMS are denied. This explains the absent wake listener and shows the remaining user-controlled permission setup for those actions.
- The full Android unit suite passed after the 5-second final-transcript grace change: 524 tests across 140 suites, 0 failures, 0 errors, and 0 skipped. The installed APK remains identical to the local build (`3950D847B96E5657C3477ADBF3CC04C339D72E77C72F0A50285D0512CF019F05`). The handset is asleep, so this does not verify live speech recognition or playback.
- The end-of-speech final-transcript grace period was reduced from 15 to 5 seconds; when Android withholds its final result, the wake service can route the fullest live partial transcript already captured. `SpeechRecognitionTimeoutPolicyTest`, `OfflineSpeechFallbackPolicyTest`, and `HandsFreeTranscriptMergerTest` passed 18 tests (0 failures, errors, or skips). `:app:assembleDebug` succeeded, and the APK was installed with app data preserved. Local and installed APK SHA-256: `3950D847B96E5657C3477ADBF3CC04C339D72E77C72F0A50285D0512CF019F05`. The connected phone remains asleep, so acoustic latency and transcript quality still need a live trial.
- Voice selection is available in both clients: Android Settings > Choose voice and the PC web app's Settings > Aura's spoken voice. Both provide Male/Female groups and the three-option Austrian deep male voice designer. The PC preview at `http://127.0.0.1:3005/` returned HTTP 200 during this update. Voice generation and audio playback were not triggered; they require the ElevenLabs key configured in that client, and generation uses account credits.
- Latest focused speech-recognition rerun passed 18 tests across `SpeechRecognitionTimeoutPolicyTest`, `OfflineSpeechFallbackPolicyTest`, and `HandsFreeTranscriptMergerTest` (0 failures, errors, or skips). `:app:assembleDebug` succeeded, and `adb install -r` updated the connected Honor CRT-NX1 while preserving app data. The local APK and installed `com.aura.ai.debug` APK both hash to `C6549DC865065C5723142ECE8E8D000DED5D3600B9690BA0CC9678B248204751`. The phone remained asleep; microphone capture and live voice behavior were not exercised.
- The hands-free timeout, offline-fallback, and transcript-merging checks passed 18 tests across 3 suites, 0 failures, 0 errors, and 0 skipped. They confirm a final-result timeout does not start another microphone capture after end-of-speech, while the existing pre-speech offline fallback remains allowed. `:app:assembleDebug` succeeded. APK SHA-256 `9346E23428F6FEB8BF93E8A106C84777D3F4A325A1E70D025E6B582C2C9C50A6` matches the installed `com.aura.ai.debug` package. The phone remains asleep and `WakeWordService` is not running; live speech behavior remains unverified.
- Voice-package regression checks passed: 136 tests across 31 suites, 0 failures, 0 errors, and 0 skipped. This includes the four CPU wake-lock policy cases and the two new speech-output feedback cases. `:app:assembleDebug` succeeded. APK SHA-256 `0F59518127A2E8DCE7F769A0F635C63F5ABC66FF753A70190D0410E07BD39DE2` matches the installed `com.aura.ai.debug` package. The phone remains asleep and `WakeWordService` is not running, so live microphone and TTS behavior were not exercised.
- `WakeWordCpuWakeLockPolicyTest` passed all 4 cases (active opted-in foreground microphone service acquires; hands-free-off, no microphone permission, and no foreground service do not). `:app:assembleDebug` succeeded. APK SHA-256 `2215E74E6C0D611FD4A2DAA4FA7804B8B527F0C657520105AA96B8FBF1D09A91` matches the installed `com.aura.ai.debug` package. The service was not started, so this verifies policy and packaging, not screen-off microphone behavior.
- Battery-specific phone-status requests now return only the percentage and produce a failure result when Android returns no usable reading; general device-status requests remain available without a battery percentage. The full `:app:testDebugUnitTest` suite passed: 516 tests across 138 suites, 0 failures, 0 errors, and 0 skipped. `:app:assembleDebug` succeeded. Installed APK SHA-256 `4D23923C01C74A99C3C767A5464D29B9825281B5495605A01A5DDB8CE7DB65D9` matches the local APK; Android reports update time `2026-10-22 07:39:38`. The connected phone remains asleep; live audio and hardware behavior were not tested.
- The full `:app:testDebugUnitTest` suite passed after the device-status routing change: 513 tests across 137 suites, 0 failures, 0 errors, and 0 skipped. The updated APK installed on the connected phone has SHA-256 `E11D5C8736495EEB2E875300FEB49615274B22CCD29FE712742BBFB73918437F` and Android reports update time `2026-10-22 07:17:55`. The phone is asleep; live hands-free and physical-action behavior remain unverified.
- `DeviceStatusCommandRouter` narrows basic device-status routing to clear requests and avoids hijacking unrelated battery questions. Four focused suites passed 34 tests (0 failures, errors, or skips), covering router phrases, model-free voice orchestration, flashlight/media-volume routing, and tool behavior. `:app:assembleDebug` succeeded. APK SHA-256 `E11D5C8736495EEB2E875300FEB49615274B22CCD29FE712742BBFB73918437F` matches the installed app; Android reports update time `2026-10-22 07:17:55`. The connected phone remains asleep; no microphone or physical hardware action was exercised.
- Latest full `:app:testDebugUnitTest`: 499 tests across 134 suites, 0 failures, 0 errors, 0 skipped. `:app:assembleDebug` also succeeded after the chat wake-state banner change. The installed APK SHA-256 is `9F2BD9620F31D396C2B129E0D111C56262AFC83B57A5DF10999B5AD4F97C0700`; a handset hash check confirmed it matches.
- The voice-picker UI update then passed `:app:assembleDebug` and `tsc --noEmit`. The Android unit suite was not rerun for this presentation-only change. The new APK SHA-256 is `CF2DB0C616B7E1366C88BF08749A07AB624E26601A982329D27F3579D4ADE165` and was installed over the existing app at `2026-10-22 04:13:43`.
- A later hands-free fix adds an explicit incomplete notice when an agent fails after streaming part of a reply. `HandsFreeReplyFailurePolicyTest` passed all 3 cases (completed reply, partial reply followed by failure, and failure without streamed output); `:app:assembleDebug` succeeded. APK SHA-256 `ECCEEC2E11B864C9A01D9934499FBF90FFA9CE065A1F904F7CB12990262C28A9` exactly matches the installed package; Android reports install time `2026-10-22 04:37:48`. The full Android suite was not rerun after this change.
- Latest targeted speech-recognition race/fallback checks: 24 tests across 6 suites, 0 failures, 0 errors, 0 skipped.
- The current English regional-locale retry change passed `OfflineSpeechFallbackPolicyTest` and `WakeWordLanguageFallbackTest` (10 tests, 0 failures); `:app:assembleDebug` succeeded. Current APK SHA-256: `0175411DDAFCA0990669C187E5CDE7E96CA37222B3E5501EC5A61B0A4216AA3E`.
- Latest focused hardware-route recheck: 25 tests across 2 suites; latest local provider/discovery recheck: 26 tests across 4 suites; latest voice rechecks: 76 tests across 16 suites. All passed with 0 failures, 0 errors, and 0 skipped.
- A subsequent hands-free echo/interruption audit reran 41 focused tests across 7 suites, 0 failures, 0 errors, and 0 skipped. This covers local phrase, transcript, playback-state, echo, segmentation, and interruption policies, not acoustic behavior on the phone.
- A subsequent local/cloud provider and Ollama discovery audit passed 38 focused tests across 6 suites, 0 failures, 0 errors, and 0 skipped. The PC API was rechecked afterward and still lists both Qwen models; this does not prove phone-side discovery or inference.
- A subsequent offline voice-clock smoke test passed 34 tests across 3 suites, 0 failures, 0 errors, and 0 skipped. The recognized wake phrase plus clock request is handled locally without an AI provider; actual microphone capture and audible speech still require the handset check.
- The installed-model selection now activates local Ollama in the same action and persists the discovered server address with the model. The new DataStore regression test verifies all three settings are saved together. The two targeted Settings suites passed 22 tests (0 failures, errors, or skips); `:app:assembleDebug` succeeded.
- The latest saved-PC-address recovery change passed 9 focused tests across `LocalOllamaSettingsUpdateTest`, `OllamaRepositoryChatLanFallbackTest`, and `T1000SettingsDefaultsTest`, with 0 failures, 0 errors, and 0 skipped. `:app:assembleDebug` succeeded in 19m 12s.
- The existing `OllamaRepositoryCancellationTest` passed again: 5 tests, 0 failures, 0 errors, and 0 skipped. It verifies Qwen3 requests disable the separate thinking channel and that the model unloads unless the user enables warm retention.
- A direct PC request using `qwen3:1.7b`, Aura's `think=false` setting, a 16-token output limit, and `keep_alive: 0` returned `OK.` in 18.2s including a 15.7s cold load; generation took about 0.25s. A follow-up `/api/ps` returned no loaded models. This verifies the model API only, not the phone app's request path.
- Read-only inspection of non-secret Android preferences shows the phone still has `ai_provider=OLLAMA_CLOUD`, `selected_model=qwen3:1.7b`, and the PC LAN address. The local model is saved but is not the provider currently selected for chat; no secure key storage was read.
- On the handset, `aura_daily_seo_setup.xml` records both SEO and longevity goals as seeded. Android JobScheduler lists a periodic `androidx.work.systemjobscheduler` job for Aura with `EXTRA_IS_PERIODIC=true` and a network requirement. The source defines the unique `aura-research-daily` job at 24-hour intervals. No completed report or delivered daily notification was checked.
- `:app:assembleDebug`: successful.
- Current APK: `android/app/build/outputs/apk/debug/app-debug.apk`.
- SHA-256: `9F2BD9620F31D396C2B129E0D111C56262AFC83B57A5DF10999B5AD4F97C0700`.
- This APK was installed over `com.aura.ai.debug` on the connected Honor with `adb install -r`, preserving app data. Android reports version 1.0.0 and update time `2026-10-22 03:42:11`. The phone is currently locked, hands-free is off, and `WakeWordService` is absent, so live microphone behavior is still unverified.
- The most recent prior handset `/api/tags` check returned both Qwen models. A bounded direct PC inference check was performed; the final request unloaded the model after completion.
- The last successful lint run reported 0 errors and 89 project warnings. A fresh retry on 21 October stalled during `lintAnalyzeDebugAndroidTest` for more than six minutes without producing a report and was canceled, so current lint status remains unverified.
- Added `.github/workflows/android-ci.yml` to run unit tests, assemble the debug APK, run lint, and upload the APK/reports on Android-relevant pushes, pull requests, or manual dispatch. The workflow has not run on GitHub yet.
- Wireless ADB sees the Honor CRT-NX1 at `192.168.8.17`. The latest debug APK is installed. Unit tests and package installation do not verify wake detection, spoken answers, or physical flashlight/volume behavior.
- The latest provider-routing fix passed all 5 `ProviderChatRouterTest` cases. It raises the local fallback attempt window from 8 to 30 seconds so a reachable but unloaded PC model can cold-load before Aura falls back to cloud. `:app:assembleDebug` succeeded and the APK was installed over the existing app with data preserved; SHA-256: `50D084DA58A917CC620B711878192F1611D8982B38508987926C13450652932C`.
- The phone is connected to wireless ADB. Aura's MainActivity is now started behind the keyguard, but the display is asleep and `WakeWordService` is absent. Unlocking should bring Aura forward and let `MainActivity` start hands-free from the saved opt-in.
- A fresh handset readiness check found the mirrored hands-free opt-in is `true`, `RECORD_AUDIO` and `POST_NOTIFICATIONS` are granted, and the wake foreground service is absent while the phone is asleep. `MainActivity` starts it only with a focused, unlocked window; the post-update receiver only posts a resume notification. The missing live wake test is therefore an app-open/unlock step, not a missing model or runtime permission.
- The installed APK contains the Vosk model asset tree (15 files, 70,898,987 bytes uncompressed), and the manifest includes microphone permission plus a microphone-type foreground service. This verifies packaging and declarations, not acoustic detection.
- The chat UI now waits for spoken replies to finish before restarting the wake listener; native speech playback is stopped and cleaned up if its coroutine is canceled. `ChatViewModelTest` passed all 10 tests, including a regression check for the awaited reply path. `:app:assembleDebug` succeeded, and the updated APK was installed with app data preserved; SHA-256: `4D5DBDE285FA00521FB255F2FFA3E80323B0566BA390F87296AF7C675193541A`.
- When Settings opens, a saved local model now triggers one Ollama refresh even while a cloud provider is active. It leaves the active provider unchanged until the user selects a local model. The policy tests cover this case and the no-saved-model cloud case. The full suite now passes 484 tests across 132 suites; the latest APK was installed with data preserved (SHA-256 `948661A902DB9B7CDD602ECC5712E5E24EDA7A03017CBCA7921A31D907830249`).
- Earlier Android 15 (API 35) checks showed `WakeWordService` running as a microphone foreground service and Aura capture alternating between silenced and unsilenced while `com.openai.chatgpt` opened and closed microphone sessions. That is historical evidence; the post-install phone is currently locked with no Aura service running.
- Earlier handset checks showed Aura's capture unsilenced with acoustic echo cancellation attached and confirmed the PC Ollama port was reachable. The current local-model check additionally fetched `/api/tags` from the phone and returned both models.
- Ollama is currently reachable at `192.168.8.16:11434` and lists both saved Qwen models. A direct `qwen3:1.7b` request returned `OK.` with Aura's fast-chat option, and `keep_alive: 0` left `/api/ps` empty. The phone app still needs to be unlocked and opened to verify its Settings and chat route.

## Other requested features

RVC conversion, VirtualDJ/QR request mixing, Meta ads, SEO upkeep, image/video generation, PC control, and business-app building are not proven end-to-end by the Android build and unit suite. The RVC setup currently has no voice model file, so conversion itself is unavailable. These remain separate integrations and must be audited and verified before Aura can be called complete.

## Next verification gates

1. Reconnect the handset to ADB, install the current debug APK, open Aura, and verify its saved provider/model and microphone permissions.
2. On the trusted home Wi-Fi, start the paired-PC model helper on `11435`, then test Android model discovery and one short `qwen3:1.7b` reply. Check the Private-network firewall rule only if the phone cannot reach the helper.
3. Enable hands-free while the phone is unlocked; verify wake phrase, spoken reply, a second request without tapping, and interruption. Then check screen-off behavior separately.
4. Save/load the ElevenLabs voice on the actual client, select a Male · Austrian German voice, and verify playback without creating additional paid samples unless needed.

## 21 October 2026: phone reconnect and lock-screen resume check

- Wireless ADB sees the Honor CRT-NX1 on two duplicate transport entries. The display was woken to the lock screen; no unlock input was sent.
- Aura's `MainActivity` is resumed behind the keyguard. Android has not started `WakeWordService` while locked.
- Aura's silent `Resume hands-free listening` notification is posted. Its tap opens Aura; the microphone service should start after Android reports an unlocked, focused app window.
- The live wake phrase, spoken reply, second turn, barge-in, and local model selection/chat remain unverified until the phone is unlocked.

## 21 October 2026: recheck local Ollama reachability from the connected phone

- A direct PC request to `http://192.168.8.16:11434/api/tags` currently returns `qwen3:1.7b` and `qwen3:4b-q4_K_M`.
- The phone can open a TCP connection to `192.168.8.16:11434`; this confirms LAN reachability but not an Aura chat request.
- The phone's non-secret settings still show `ai_provider=OLLAMA_CLOUD`, `selected_model=qwen3:1.7b`, and `ollama_base_url=http://192.168.8.16:11434`. Therefore Cloud is still preferred; the saved local model is not the currently selected chat provider. The app route must be checked after unlocking and selecting local Ollama in Settings.
- Added and ran `OllamaLanConnectivityInstrumentedTest` on the Honor. Aura's production Retrofit client successfully fetched the PC Ollama version and confirmed `qwen3:1.7b` appears in `/api/tags` (1 test, 0 failures, 0 errors, 0 skipped). This did not load or generate with the model, and the phone is still locked with Cloud selected.

## 21 October 2026: restore handset after device-test cleanup

- After `:app:connectedDebugAndroidTest`, Android no longer listed `com.aura.ai.debug`. I reinstalled the exact existing APK (SHA-256 `948661A902DB9B7CDD602ECC5712E5E24EDA7A03017CBCA7921A31D907830249`) and opened Aura behind the lock screen.
- Android backup is enabled. A package-only restore for Aura completed with status 0, but the fresh app data still has no DataStore preferences or `shared_prefs`; the prior app settings and encrypted key store were not recovered locally.
- The fresh install currently denies `RECORD_AUDIO` and `POST_NOTIFICATIONS`. The microphone foreground-service permission is granted, but hands-free cannot start until the user unlocks, re-enables the required permissions, and turns the wake phrase back on.
- The previous `ai_provider`, saved Qwen model, and PC address were observed before the test cleanup; they are not verified in the current fresh app data. PC Ollama and the device-side Retrofit tags request did pass. Avoid another connected instrumentation run against this handset until its app data is backed up.
- After the phone was unlocked, Aura requested microphone and notification access. Both grants were accepted through Android's permission dialogs. The chat screen then showed `Hands-free ON` and `Ready quietly. Say “Yo, yo, yo.”`; `WakeWordService` is a live foreground service with its silent ongoing notification. This verifies service startup and standby, not acoustic wake recognition or a spoken model reply.
- The app's current DataStore contains only the wake opt-in key; no local model, provider, or PC Ollama address is saved. The chat screen reports no model provider configured. The phone returned to ChatGPT while the settings screen was being inspected, so no model-selection taps or microphone speech test were performed.
- Android's active recording configuration now reports Aura's `VOICE_RECOGNITION` session as unsilenced, with acoustic echo cancellation attached. This verifies that Aura currently holds a live microphone capture session; it still does not prove the phrase matcher recognizes the user's voice.

## 21 October 2026: restore local Qwen selection and verify a phone-side reply

- The phone remained connected to wireless ADB. The main Aura package stayed installed; no Gradle connected-test task was run.
- A one-time settings recovery used Aura's existing `LocalOllamaSettingsUpdate` against its DataStore. It saved `ai_provider=OLLAMA`, `selected_model=qwen3:1.7b`, and `ollama_base_url=http://192.168.8.16:11434` together.
- A follow-up handset check instantiated Aura's production `SettingsRepository`, `OllamaRepository`, `CloudChatRepository`, and `ProviderChatRouter`—the same provider router used by `AgentOrchestrator`. It confirmed `OLLAMA` was selected, routed to the saved PC address, returned a completed Qwen answer, and verified streamed tokens matched the final answer (1 handset test passed). The temporary test APK and source were removed afterward.
- This verifies the phone-to-PC local model connection and inference, but it bypasses Aura's chat screen. The phone display is now asleep with Aura's Activity behind the lock screen, and `WakeWordService` is not running; live UI rendering and acoustic wake still need an unlocked, focused Aura screen.
- Android currently grants `RECORD_AUDIO` and `POST_NOTIFICATIONS`, and the device-protected wake opt-in is `true`. Prior app-data loss from the earlier connected test remains: local model settings have been restored, but encrypted cloud/ElevenLabs keys were not recoverable or read.
- After the successful handset test, a PC check found an `ollama` process but no TCP listener on port `11434`; the API request is currently refused. I did not start the server because the user had stopped Ollama to keep the PC responsive. The saved phone setting is ready to use once the PC API is started.
- The phone was asleep at the lock screen, but its already-started `WakeWordService` continued running. Android audio history showed ChatGPT Voice take the microphone at 14:03:44 SAST and mark Aura's recorder silenced; ChatGPT released the microphone at 14:06:53. Aura's service then logged an active recorder and acoustic echo cancellation. This is a verified microphone conflict, not proof of wake-word recognition.
- Focused Android speech and wake-policy tests were rerun: 118 tests across 27 suites, with 0 failures and 0 errors. This validates policy/state code, not acoustic recognition on the handset.

## 22 October 2026: improve wake-to-command latency and short-request capture

- Android now waits for a three-word Vosk partial before handing a free-form request to Android's platform recognizer. One- and two-word requests stay on Aura's always-listening path so the handoff is less likely to lose the rest of a short utterance.
- Partial clock and date requests stay on the deterministic local route until the phrase is complete. This protects requests such as “Yo, yo, yo, what time is it?” from an early handoff that could leave only an incomplete prefix.
- The wake acknowledgement timeout is now 1.8 seconds. If the selected ElevenLabs voice is not ready quickly, `Speaker` falls back to the phone's installed TTS instead of delaying command capture for up to eight seconds.
- `VoiceCommandCapturePolicyTest`: 3 tests passed, 0 failures, 0 errors. `:app:assembleDebug` succeeded.
- APK SHA-256 `C19579C57C7D5EB0A05804FE56E32ED31F7C5442661D40107B96B75D706ABE5D` was installed on the connected Honor CRT-NX1. Android reports package version 1.0.0 and update time `2026-10-22 05:29:42`.
- The device diagnostics did not show a running `WakeWordService`; no live wake, transcript, spoken answer, second-turn, or barge-in test was performed. The changed capture behavior is verified by unit tests/build, not yet by an acoustic test on the handset.
- Follow-up device check: the phone is currently at the lock screen, microphone and notification permissions are granted, but the app's saved hands-free opt-in is `enabled=false`. This explains why the listener service is absent after the APK update. I left the setting untouched; Aura must be opened and hands-free enabled from its UI before microphone listening can resume.

## 22 October 2026: voice selection and research completion notifications

- The voice picker can generate three original Austrian-accented deep male samples on Android and web, preview them, and save each variant without discarding the other previews. Saved variants remain in the Male group after voices reload, even when ElevenLabs omits gender/accent labels. Voice-generation requests use the configured ElevenLabs account and credits.
- Android system/ElevenLabs voices are grouped by provider gender metadata or clear gender words in the voice name; ambiguous system voices remain marked unknown rather than being assigned an unsupported gender.
- One-time or manually requested research jobs now notify after their final outcome. Intermediate retry attempts remain silent, and lock-screen notification text does not reveal report topic, findings, or error details. Daily batch notifications retain their existing aggregate wording.
- Web TypeScript check passed, and the local preview returns HTTP 200 at `http://127.0.0.1:3005/`. Refreshing the stale tab restored its interactive controls; Settings opened and showed the Austrian voice design control. That control is disabled until an ElevenLabs key is saved on this PC. The full Android unit suite passed: 498 tests across 134 suites, 0 failures, 0 errors, 0 skipped. The focused voice and research subset accounts for 16 passing tests across 2 suites. `:app:assembleDebug` succeeded.
- APK: `android/app/build/outputs/apk/debug/app-debug.apk`, SHA-256 `321453EC22ED11DC67B069850875D32BBE5CDDF0B5994B34C1024CDC669F2A1B`.
- The phone is not currently visible to ADB, so this APK was not installed. These checks validate compilation, selected rules, packaging, and local page delivery; they do not establish live acoustic wake-word success, spoken multi-turn behavior on the phone, or user-account ElevenLabs generation.

## 22 October 2026: latest voice-picker APK installed on the reconnected phone

- Wireless ADB sees the Honor CRT-NX1. The latest `app-debug.apk` was installed over `com.aura.ai.debug` with `adb install -r`, preserving app data. Android reports version `1.0.0` and update time `2026-10-22 04:13:43`; workspace APK SHA-256: `CF2DB0C616B7E1366C88BF08749A07AB624E26601A982329D27F3579D4ADE165`.
- Android grants `RECORD_AUDIO` and `POST_NOTIFICATIONS`. The device-protected hands-free preference is currently `enabled=false`; the Aura process and `WakeWordService` are absent. The phone is at the lock screen with Android Settings/notification shade in focus.
- This explains why the phone did not respond in the current state: Aura is not opted into listening and no wake-word service is running. The latest build is installed, but acoustic recognition and spoken response remain unverified until the phone is unlocked, hands-free is turned on in Aura, and the live wake phrase is tested. No attempt was made to unlock the phone or enable microphone listening through ADB.
- Rechecked the installed handset after the update: the wake opt-in remains `false`, the screen remains locked, and `WakeWordService` is absent. The local web companion still returns HTTP 200 at `http://127.0.0.1:3005/`.
- The chat screen now displays an explicit “Wake phrase is off” notice with an `Enable` button that starts the normal permission/opt-in flow. The new UI APK is installed; checking its rendered state still requires unlocking Aura.
- The voice picker now has visible Phone default, Male voices, Female voices, and Voice type not provided sections. The Austrian deep male designer creates three labeled options; previewing and saving still requires an ElevenLabs key and uses its account credits. The option-generation and actual speech playback were not triggered.
- Source audit: the default SEO and longevity tasks seed on the first unlocked app focus, periodic work requires internet and runs about every 24 hours, each successful report cites only pages fetched for that run, and failures retry twice before an attention notification. The SEO task produces suggestions for owner review; it does not edit or publish the website. No report was triggered during this audit because the selected model may use paid API credits.

## 22 October 2026: partial hands-free answer failure fix

- `WakeWordService` previously saved and spoke an agent's streamed partial text without marking it incomplete if `AgentEvent.Failed` arrived afterward. It now appends “I couldn't finish or verify that request.” to the stored and spoken reply. The same notice is added if a thrown exception occurs after partial text has streamed.
- The focused policy suite passed 3 tests; Android APK assembly succeeded and the build was installed over the existing app with data preserved. No full suite or live microphone/playback check was run after this change.

## 22 October 2026: read-only Ollama model-store check

- `start_phone_ollama.ps1 -CheckOnly` found Ollama 0.40.6 reachable at the PC Wi-Fi address `192.168.8.16:11434`, but the running server exposes no models. The configured store `C:\Users\shawn\.ollama\models` contains the Qwen 3 1.7B and 4B Q4 manifests.
- A read-only manifest check confirmed every referenced blob for both Qwen models exists in that store. The Windows user-level `OLLAMA_MODELS` value points to this same path. The current Ollama process started at `00:19`, has 9.8 MB working set and 54.7 MB private memory, and has used about 2 CPU seconds; no model is loaded. Its startup environment could not be inspected because Windows denied the process command-line query, so the exact source of the store mismatch is still unconfirmed.
- Check-only made no changes and did not start/load a model. The running server must be closed before the helper can bind to the same port using the verified store; left it untouched. The phone and web app can still use cloud meanwhile if configured.
- `ProviderChatRouterTest` passed all 6 tests, including the new case where the reachable local server returns `ModelNotFound` and Aura falls back to the already configured cloud provider. This confirms mocked routing behavior only; no live model inference or paid cloud request was made.
- Targeted unit checks passed for the hands-free request path: `OfflineWakePhraseTest` (10), `ClockCommandRouterTest` (3), and `VoiceCommandCapturePolicyTest` (2), totaling 15 tests with 0 failures, errors, or skips. A new regression covers the exact `Yo, yo, yo, what time is it?` transcript, punctuation preservation, and local clock routing without a platform recognizer/model round trip. This proves transcript/session rules, not acoustic microphone capture on the handset.
- The full suite briefly hit a Windows `AccessDeniedException` while DataStore atomically replaced a pre-created temporary test file. The settings test now gives DataStore a fresh, nonexistent destination path; the full suite then passed 499 tests across 134 suites with 0 failures, errors, or skips. The same 499-test suite passed again after adding the chat wake-off banner.

## 21 October 2026: fresh build and current hands-free opt-in check

- `:app:testDebugUnitTest` and `:app:assembleDebug` completed successfully. The unit-test reports contain 494 tests across 134 suites, with 0 failures, 0 errors, and 0 skipped.
- The built APK SHA-256 is `A3BFB5A08034B617D6F946F42A7B5635DA86E76BAEB054ADE54C83E7F5DD3158`. The installed `/data/app/.../base.apk` on the Honor has the same hash.
- Android reports `RECORD_AUDIO` and `POST_NOTIFICATIONS` granted. The device-protected `aura_wake_word_state` preference is `enabled=false`; ActivityManager did not report a running `WakeWordService`.
- Aura was briefly brought to the foreground to inspect whether its saved opt-in would start the service. The UI hierarchy subsequently showed Google Play services Nearby Share, so no controls were tapped and no microphone speech test was attempted.
- The phone's wake phrase, voice reply, multi-turn conversation, and interruption are not verified in this state. Turn hands-free on from Aura's own control before attempting those live checks.

## 21 October 2026: production integration binding audit

- Hilt binds `StatementFinanceRepository`, `BinanceDemoTradingRepository`, and `GitHubCodingRepository` for production. The matching `Mock*Repository` classes are not included in the production bindings.
- The GitHub agent tools call the production repository's workflow dispatch/status and pull-request methods. Two legacy `ICodingRepository` methods, `buildProject` and `runTests`, still return `UnsupportedOperationException`; no production call site uses them, because the current build/test agent tools dispatch GitHub Actions workflows instead.
- A source scan found no production `TODO`, `FIXME`, or `NotImplementedError` markers. This is static evidence only; it does not verify external service credentials or end-to-end account behavior.

## 21 October 2026: Android lint and WebView security review

- `:app:lintDebug -x :app:lintAnalyzeDebugAndroidTest` completed successfully in 6m 27s. The app and unit-test source analysis reported 0 errors and 91 warnings; Android instrumentation-test lint analysis was excluded because that analyzer has stalled in prior runs.
- The two `setJavaScriptEnabled(true)` warnings are for required generated-app previews and the browser agent. Both WebViews disable file/content access and mixed content; the preview also blocks network loads and all navigation, while the browser agent permits only HTTPS and exposes no JavaScript interface. The warnings remain visible rather than being suppressed.
- Other warnings are mostly Gradle/AGP deprecations, unused resources, and API-level guards. No lint error currently blocks the debug build.
- Updated `.github/workflows/android-ci.yml` to use the same `lintDebug` exclusion after the instrumentation-test-source lint analyzer stalled in earlier runs. The integrated CI command (`testDebugUnitTest`, `assembleDebug`, and `lintDebug -x lintAnalyzeDebugAndroidTest`) completed successfully locally in 1m 05s; tests and APK assembly were up to date, and lint completed from the generated report.
- The English language-error fallback change passed 9 checks across `OfflineSpeechFallbackPolicyTest` and `WakeWordLanguageFallbackTest`; `:app:assembleDebug` succeeded. APK SHA-256: `A8D1B21DCB6A56D5CBC6774F889B920EDE2CB59F9FC57D0B3D596D731C951FAE`.
- Full `:app:testDebugUnitTest` was rerun after that change: 485 tests across 132 suites, 0 failures, 0 errors, 0 skipped.
- Wireless ADB disconnected during the build (`adb devices` empty; no wireless-debugging mDNS service). The new APK was not installed, and the on-phone fallback still needs validation after reconnecting.
- Focused Android speech and wake-policy tests were rerun: 118 tests across 27 suites, with 0 failures and 0 errors. This validates policy/state code, not acoustic recognition on the handset.

## 22 October 2026: clarify an empty PC Ollama model list

- Android Settings now says the running Ollama server returned an empty model list, and tells users who already downloaded models to check Ollama's Model Location setting, restart the server, and refresh. This avoids claiming the PC has no model files just because `/api/tags` is empty; the in-app model download option remains available.
- `OllamaSettingsDiscoveryPolicyTest` passed all 25 tests with 0 failures and 0 errors. `:app:assembleDebug` succeeded.
- APK SHA-256 `E8312BE85358B2FF64E9D6111544B3A66B336D8FA3C6499F875A8D2AFC242820` was installed on the connected Honor CRT-NX1 and matches the installed base APK. Android reports update time `2026-10-22 05:50:33`.
- On the post-install device check, microphone and notification permissions were granted, but the phone was at the lock screen and `aura_wake_word_state` still had `enabled=false`; the wake service was not running. The microphone listener was not started or forced on from the lock screen. A live voice test still requires opening Aura and enabling hands-free in its UI.
- Re-ran `ProviderChatRouterTest` and `OllamaSettingsDiscoveryPolicyTest`: 31 tests total, 0 failures, 0 errors. The local `ModelNotFound` fallback scenario is covered in the current Android test sources; provider routing still requires the cloud API key to be saved for the fallback route to be eligible.
- Re-ran the hands-free settings/startup/permission policies (`HandsFreeSettingsUpdateTest`, `WakeWordStartupTest`, `WakeWordPermissionRecoveryTest`, `WakeWordPermissionActionPolicyTest`, and `WakeWordSettingsStatusTest`): 17 tests total, 0 failures, 0 errors. The connected phone still has `enabled=false`, so these checks verify the opt-in/start rules, not an active microphone session.

## 22 October 2026: daily SEO progress comparison

- The daily SEO runner now reads the most recent completed report for the same goal and includes its bounded summary/findings as untrusted comparison context. The current run asks for progress only when a freshly fetched same-site page supports the comparison; the stored progress section rejects missing, stale, or cross-site citations. The first report is explicitly marked as a baseline. Recommendations remain review-only; Aura does not claim to edit or deploy the site.
- `WebsiteSeoProgressPolicyTest` passed 4 cases with 0 failures, 0 errors, and 0 skips. `:app:assembleDebug` succeeded in 15m 12s.
- APK SHA-256 `B201C6088FE58BFF6343C61B5E4BBBCD54AFC8C0B2BFF106CCDA558C8F51D59C` was installed on the Honor CRT-NX1; the installed `base.apk` hash matches. Android reported update time `2026-10-22 06:37:10`.
- After installation, Android JobScheduler still listed Aura's periodic WorkManager job, with `EXTRA_IS_PERIODIC=true`, a validated network requirement, and about 24 hours minimum delay. This proves scheduling only, not report completion or notification delivery.
- The handset is asleep at the lock screen, `aura_wake_word_state` has `enabled=false`, and `WakeWordService` is absent. Its microphone listener was not started. The PC has no listener on Ollama port `11434`; Ollama remains stopped. No paid model research request was triggered, so daily SEO progress output and notification delivery remain unverified at runtime.

## 22 October 2026: hands-free speech-path audit

- Audited the current Android capture path: the bundled offline recognizer keeps the `Yo, yo, yo` wake listener running; an English platform-recognizer timeout or language/network failure falls back to the bundled Vosk model; the final command merger retains sufficiently complete live partials when Android does not provide a final result.
- Re-ran 73 focused wake, capture, timeout, transcript-merger, echo, interruption, startup, and local-clock tests: 0 failures, 0 errors, 0 skipped. This covers the policy/state paths, not real microphone recognition.
- The connected Honor remains asleep and locked, the saved wake opt-in is `false`, and `WakeWordService` is absent. Android grants microphone and notification permission, but live phrase detection and spoken conversation still require Aura to be opened and hands-free enabled in the app.

## 22 October 2026: Ollama port selection and voice picker

- The web app now routes local model discovery and chat through the selected PC port: standard Ollama `11434` or the separate Aura helper `11435`. `0.0.0.0` bind addresses are normalized to loopback before Aura makes a local request. A manually entered model name can be tried when Ollama responds but returns an empty model list.
- Live web settings showed port `11434` responding with zero models and port `11435` offline. I did not start Ollama because the user had previously stopped it to keep the PC responsive. The phone's Settings already explains how to point it at the PC IP and port `11435` when that helper is started.
- The web voice endpoint now asks ElevenLabs for saved voices, matching the Android app. Known gender labels remain grouped as Male/Female; voices without gender metadata are visible in an unlabelled group so they can still be selected. The web Settings currently reports that no ElevenLabs key is saved on this PC; a key stored in Android is separate.
- `pnpm run typecheck` completed successfully. Live browser checks confirmed the alternate-port setting and truthful offline/empty states. No ElevenLabs credits were used.
- `:app:compileDebugKotlin` and `:app:assembleDebug` succeeded. The updated APK was installed in place on the connected Honor CRT-NX1 (`com.aura.ai.debug`, update time `2026-10-22 11:40:20`), preserving app data. APK SHA-256: `69F3429C8456DCDB94791626AAF43075B35D49B8CA1AEED5D874C0A0BD6A334C`.
- Live voice-list loading and voice playback still depend on the user's ElevenLabs key and saved account voices. The current web Settings confirms no ElevenLabs key is saved on this PC; no key was copied from Android or entered into chat, and no voice-design credits were used.

## 22 October 2026: local Ollama launcher and Austrian voice design

- Live diagnostics found Ollama answering on port `11434` but returning zero models. The configured local model store contains the existing `qwen3:1.7b` and `qwen3:4b-q4_K_M` manifests. The helper's previous guard treated any Ollama process on `11434` as a reason to refuse starting a second server on `11435`; it now checks only the requested port so the separate server can use the saved model store without stopping the existing process.
- Added a local-only Windows route and an explicit Settings button to open the helper in a visible PowerShell window on port `11435`. It uses the helper's private Wi-Fi address for Aura's local proxy, leaves firewall settings unchanged, and does not start until the user taps the button.
- The helper's read-only check confirmed `192.168.8.16`, two manifests in the saved model folder, and no Ollama listener on `11435`; no server or model was started. The existing `11434` API still returns an empty list. A request with a mismatched origin to the new start route returned `403`.
- Fixed the Austrian voice-design sample text in both web and Android. The prior sample was shorter than ElevenLabs' documented 100-character minimum, so the voice-design request could be rejected. The replacement is long enough, and Android now validates the documented sample and description length ranges before spending credits. [ElevenLabs voice-design API](https://elevenlabs.io/docs/api-reference/text-to-voice/design)
- Live `GET /api/elevenlabs/config` still reports no key saved on this PC. The phone key is stored separately, so web voice loading/design stays blocked until the same key is saved in the PC web Settings; no key was copied from Android or entered in chat.
- `pnpm run typecheck` passed. `ElevenLabsSpeechServiceTest` passed all 11 cases, and Gradle completed `:app:compileDebugKotlin` and `:app:assembleDebug` successfully. APK SHA-256: `ED3714D5E8122C5BBC3600D61C6715A45691748EA743FFEA0469925EBC372CCF`; update installed on Honor CRT-NX1 at `2026-10-22 12:34:13` with app data preserved. Voice generation/audio could not be exercised without the web key, and no ElevenLabs credits were used.

## 22 October 2026: local model selection and phone tunnel recovery

- Fixed the PC model dropdown so it displays the selected model when the live Ollama list contains it. The current PC page now shows `qwen3:4b-q4_K_M` selected and reports two available models.
- Android model selection now matches case-insensitively and maps the saved short name `qwen3:4b` to the installed `qwen3:4b-q4_K_M`, instead of silently choosing the smaller default model.
- Android can retry a private PC Ollama address through the ADB reverse tunnel at `127.0.0.1:11436` after LAN/port recovery attempts fail. The tunnel is active for the connected Honor and returns `qwen3:1.7b` and `qwen3:4b-q4_K_M` from the PC. One short request through the web app's local chat route returned `OK` from `qwen3:4b-q4_K_M` on port `11435`; no cloud provider was used. A complete chat reply inside the Android app remains unverified.
- Focused Android policy tests passed and `:app:assembleDebug` succeeded. The latest APK was installed over the existing phone app with data preserved; SHA-256: `25DEDEC194695BC419EA1145FFA6314BA3B93B9FADC835C2453410AE253EF517`. `pnpm run typecheck` passed for the web fix.
- The PC reports no ElevenLabs key saved. The built-in device voices remain selectable and labeled Male/Female; the original Austrian deep male voice options require saving the key on this PC and separately on Android, then creating/saving the samples. No voice credits were used.

## 22 October 2026: Android chat-level Ollama tunnel recovery

- Android local chat now tries the alternate Ollama port first, then checks the ADB reverse tunnel only for a private HTTP PC address and only switches if the tunnel serves the exact selected model. Before saving the tunnel URL, it preserves the PC Wi-Fi URL for recovery after ADB disconnects. A public/custom HTTPS endpoint is never redirected through the local tunnel.
- Added a repository test that begins with a refused private PC route, confirms the alternate port cannot serve it, then returns a streamed chat reply from the verified tunnel model. The focused Android chat and settings tests passed (33 total), and `:app:assembleDebug` succeeded.
- Installed the updated APK over the existing Aura app on the connected Honor, preserving app data. APK SHA-256: `42720263334488E5C1D15248F442635CE368AF105A8DE0C85B056B052AEC6C91`. The live phone bridge still reports both Qwen models; a full reply in the phone UI remains unverified because Aura is not open on the handset.

## 22 October 2026: live Ollama and voice-selection recheck

- The live PC web app on `127.0.0.1:3005` is set to Local Ollama, port `11435`, model `qwen3:4b-q4_K_M`. Its model refresh returned `qwen3:1.7b` and `qwen3:4b-q4_K_M`; standard port `11434` is online but has no models. No inference was started, to avoid loading a model and slowing the PC.
- The web voice settings expose Windows voices under Male/Female and the Austrian male styles **Cinematic deep**, **Warm conversational**, and **Raspy gravelly**. The PC ElevenLabs config still reports `configured: false`, so listing saved ElevenLabs voices and generating those samples are disabled until the key is saved in Aura on this PC. No key was read, sent, or saved, and no credits were used.
- Android Debug Bridge currently reports no connected devices or wireless-debugging services. The handset’s settings and install state could not be checked or updated this turn.

## 22 October 2026: Android Ollama address guidance and build

- Corrected the Android Ollama settings guidance: it now displays the current saved PC address and explains that this Aura setup serves its Qwen models on port `11435`, while standard port `11434` may be empty. It also reiterates that `0.0.0.0` is not a phone destination and `10.0.2.2` is emulator-only.
- Focused Android tests passed for `T1000SettingsDefaultsTest`, `OllamaLocalPortFallbackPolicyTest`, `OllamaSettingsDiscoveryPolicyTest`, `SpeechVoiceGenderPolicyTest`, `SpeechVoiceGenderOverridePolicyTest`, and `ElevenLabsSpeechServiceTest`.
- `:app:assembleDebug` succeeded. The updated APK is at `android/app/build/outputs/apk/debug/app-debug.apk` (105,845,080 bytes). ADB reports no connected device, so it was not installed. No Ollama inference or ElevenLabs generation was run.

## 22 October 2026: PC Ollama reply and voice fallback

- The PC web app is set to Local Ollama on port `11435`, with `qwen3:4b-q4_K_M` selected. Aura found both installed Qwen models. A short reply through Aura's `/api/ollama/chat` route returned `LOCAL OK` from `qwen3:1.7b` with HTTP 200; no cloud provider was used. The test model was unloaded immediately afterward, and `/api/ps` confirmed no models remain loaded.
- When ElevenLabs is selected but no saved ElevenLabs voice is available on this PC, the web settings now expose installed PC voices as a fallback selector, grouped as Male/Female with label overrides. Preview now uses the selected PC voice instead of failing or attempting a stale ElevenLabs voice ID.
- Live browser state showed Microsoft David and Microsoft Mark under Male voices and Microsoft Zira under Female voices. The Austrian voice styles remain available as Cinematic deep, Warm conversational, and Raspy gravelly; actual samples require an ElevenLabs key saved on this PC. The current PC config reports `configured: false`, so no ElevenLabs voices loaded and no credits were used.
- `npm run typecheck` passed. The optimized Next.js build completed successfully. It reported an existing warning that dynamic model-store path resolution traces 14,449 project files; this did not fail the build.
- ADB reports no attached phone, so Android local-model connectivity and phone voice playback remain unverified in this check.

## 23 October 2026: local Ollama and voice-selection follow-up

- The live PC Aura settings are set to Local Ollama on port `11435`, with `qwen3:4b-q4_K_M` selected. Aura's model-discovery route returned both `qwen3:1.7b` and `qwen3:4b-q4_K_M`. A short request through Aura's local chat route returned `AURA_LOCAL_OK` from `qwen3:1.7b`; the diagnostic model was then unloaded and `/api/ps` returned no loaded models.
- Android Settings now includes a real local-reply probe for the selected Ollama model. It uses a short local-only prompt, reports the actual reply/error, asks Ollama to unload the model after the probe, and blocks rapid duplicate taps. Cloud fallback and chat history are not involved.
- Android voice choices remain grouped as Male/Female, with options to relabel engine voices and Austrian German male design styles (Cinematic deep, Warm conversational, Raspy gravelly). The PC web UI shows Microsoft David and Mark under Male and Microsoft Zira under Female. The PC ElevenLabs endpoint currently reports no saved key, so generating the Austrian sample voices is still unavailable until the key is saved in Aura on the PC. No key was read or copied, and no ElevenLabs credits were used.
- Focused Ollama and voice-service tests passed: 53 tests, 0 failures, 0 errors, 0 skipped. `:app:compileDebugKotlin` and `:app:assembleDebug` succeeded. APK: `android/app/build/outputs/apk/debug/app-debug.apk`, 105,621,165 bytes, SHA-256 `549466A3851F7D13E489513B8F3608B2EAC9B5F2EAB3D195D3A44EA899AB010D`.
- ADB currently has no attached device or wireless-debugging service, so I could not install the APK or confirm the Android phone's LAN connection or voice playback. The PC's local model path is verified; phone-to-PC verification remains pending until the phone reconnects.

## 23 October 2026: truthful Android Ollama connection status

- The Android chat header no longer treats a saved model name as proof of connectivity. When the local provider and model are selected, Aura checks the configured PC endpoint and selected model list in the background, then labels the route as checking, connected, reachable-with-model-missing, or unreachable. Connection failures include the PC address and same-Wi-Fi/server guidance; a successful recheck clears the stale error.
- Model presence checks recognize the saved short name `qwen3:4b` as the installed `qwen3:4b-q4_K_M` alias. The check is non-blocking for chat input and does not send a prompt or load a model.
- ChatViewModel and Ollama model-discovery regression tests passed: 40 total, 0 failures, 0 errors, 0 skipped. `:app:assembleDebug` succeeded.
- Updated APK: `android/app/build/outputs/apk/debug/app-debug.apk`, 105,621,165 bytes, SHA-256 `218CC7196716EC592ADCA7EF7169AF6AE0AC3B2E46652A82A95C1755E4224979`. ADB still reports no connected device or wireless-debugging service, so installation and live phone behavior remain unverified.

## 23 October 2026: PC Ollama and voice setup check

- The PC web app is responding at `http://127.0.0.1:3005/`. Its live Settings show Local Ollama selected on port `11435`, `qwen3:4b-q4_K_M` selected, and two models available: `qwen3:1.7b` and `qwen3:4b-q4_K_M`. The standard `11434` server responds but has no model entries; Aura correctly uses the populated `11435` server. The separate server reports the phone address `http://192.168.8.16:11435`. A short request through Aura's own local chat route using Qwen 1.7B returned `AURA_LOCAL_OK`; `/api/ps` showed the model loaded during the request, then it was unloaded and the model list returned to empty.
- The web voice picker visibly groups installed voices as Male (Microsoft David and Mark) and Female (Microsoft Zira). Austrian German male styles are present as Cinematic deep, Warm conversational, and Raspy gravelly. The PC's ElevenLabs configuration endpoint reports `configured: false`, so saved voice listing and sample generation are disabled until the key is entered and saved locally on this PC. No key was read, copied, or entered.
- Full Android unit suite passed: 563 tests, 0 failures, 0 errors, 0 skipped. `:app:assembleDebug` succeeded. APK: `android/app/build/outputs/apk/debug/app-debug.apk`, 105,453,505 bytes, SHA-256 `2689B7F63931BCD218986126CC14A6B209FF221F3E4BAB25CEFA71A5CB8C45D6`.
- ADB currently lists no connected phone. The LAN address is ready for Android Settings → Ollama connection, but phone installation and live phone-side voice/model verification remain unconfirmed.

## 23 October 2026: Android Ollama status refresh on resume

- The Android chat screen now rechecks the selected local Ollama endpoint whenever Aura returns to the foreground. This clears a stale “PC Ollama unreachable” status after the user starts or reconnects the PC server without requiring an unrelated settings change.
- Added a regression test that starts with an unreachable endpoint, retries on resume, and verifies that the status changes to connected when the selected model appears.
- `:app:testDebugUnitTest --tests com.aura.ai.ui.chat.ChatViewModelTest :app:assembleDebug` succeeded (13 ChatViewModel tests, 0 failures; APK assembled). APK SHA-256: `BE11EA59523F2C9012E28063523BA42242CFE2C65DFD0F78CA6556B49C90B042`.
- The current PC Ollama helper is available at `192.168.8.16:11435` and lists both Qwen models. ADB and mDNS currently show no connected Android device, so the APK was not installed and the phone's Ollama/voice screens could not be checked live. PC ElevenLabs remains unconfigured; custom Austrian samples still require the user to save the key locally on the device where they want to generate or use them.

## 23 October 2026: voice-selection regression recheck

- Focused Android voice tests passed: 22 tests across gender classification/overrides, male preset selection, ElevenLabs voice auto-load, and service API parsing (0 failures, 0 errors).
- These tests confirm the Male/Female grouping and saved-voice code paths, not live handset playback or the account's saved voice list. No connected Android device is visible to ADB, and no ElevenLabs key is configured in the PC companion, so custom Austrian sample creation and device playback remain unverified.

## 23 October 2026: Ollama and voice setup follow-up

- The PC Ollama endpoint `http://192.168.8.16:11435/api/tags` responds with `qwen3:1.7b` and `qwen3:4b-q4_K_M`; port `11434` responds with an empty model list. The open Aura web settings page is using port `11435` and shows both models. No new inference was run in this check to avoid loading a model and slowing the PC.
- The web voice picker visibly groups local voices under Male and Female and lists Austrian male styles (Cinematic deep, Warm conversational, Raspy gravelly). Austrian sample generation and saved ElevenLabs voices are disabled because the PC web app reports no ElevenLabs key saved on this PC. A key entered in Android is stored separately; it must be entered in the PC web app settings to load/generate those voices.
- Android chat trace completion/failure statuses are preserved when the saved-message stream refreshes after a response. `:app:testDebugUnitTest --tests '*ChatViewModelTest' :app:assembleDebug` passed (15 chat tests, 0 failures); Ollama endpoint/settings and voice-selection tests also passed (55 tests, 0 failures).
- Current APK: `android/app/build/outputs/apk/debug/app-debug.apk`, 105,453,505 bytes, SHA-256 `F15DA3450016C6CAFEB26AA8922A6FC4ECDDF0F7619D4C53FE2D6D51B57A77E3`. ADB lists no connected phone, so this latest APK was not installed and phone-side Ollama inference/voice playback remain unverified.

## 23 October 2026: hands-free echo recovery

- Fixed two barge-in failure paths in the Android wake service: when final recognition identifies echo/noise, the paused speech segment is replayed; while playback is paused, newly generated response segments continue buffering instead of being consumed and dropped. A confirmed command still cancels the previous response and takes priority. Added tests for echo, noise, and real-interruption resolution.
- Full Android unit suite passed: 569 tests, 0 failures, 0 errors. `:app:assembleDebug` succeeded.
- Current APK: `android/app/build/outputs/apk/debug/app-debug.apk`, 105,453,505 bytes, SHA-256 `92FFD2DF3C9A49F2CCBDE65FF13F19F72B650FA88760BFEC9F25959A4193965`.
- PC Ollama port `11435` continues to list both Qwen models; no inference was started. ADB still reports no connected phone, so the latest APK is not installed and hands-free wake, echo handling, phone-to-PC model chat, and voice playback still need live handset verification.

## 23 October 2026: PC local-chat timeout and voice setup recheck

- Reproduced the web chat failure with `qwen3:4b-q4_K_M`: Aura cancelled local replies at 45 seconds and showed a generic aborted-signal error. The PC server on port `11435` is reachable and lists `qwen3:1.7b` plus `qwen3:4b-q4_K_M`; port `11434` has no model entries.
- Changed the web chat startup window so local-only chats get up to 90 seconds for a cold model start. When another saved provider is available, the existing 45-second fallback behavior remains. The settings text now explains both cases.
- Verified the current web chat returned `Local model is responding.` from the selected Qwen 4B model through Aura's local Ollama route. `npm run typecheck` passed; no cloud provider was used.
- The current PC voice settings still show no ElevenLabs key saved on this PC. Installed voices are selectable under Male/Female; the Austrian Cinematic deep, Warm conversational, and Raspy gravelly designs still require a key saved on this PC before Aura can create/load those actual samples. No key was read or entered and no credits were used.
- ADB reports no connected phone, so the Android Ollama and voice settings were not changed or live-verified in this check.

## 23 October 2026: Android local-model fallback timeout

- Raised the Android local Ollama attempt limit from 30 to 45 seconds when another provider is configured. The prior limit could cancel a cold local response before the model finished starting; cloud fallback timing remains unchanged.
- `:app:testDebugUnitTest --tests com.aura.ai.data.remote.ProviderChatRouterTest :app:assembleDebug` succeeded: 6 router tests passed, 0 failures. APK: `android/app/build/outputs/apk/debug/app-debug.apk`, 105,453,505 bytes, SHA-256 `3C6F0B39F81E371BF18A31B1206649A33A396DD100FE17370CE8A4251665CE03`.
- Current PC web settings list Qwen 1.7B and 4B on Ollama port `11435` and show phone address `http://192.168.8.16:11435`. The PC's read-only `start_phone_ollama.ps1 -CheckOnly -Port 11435` check reports Ollama 0.40.6 reachable at that address and lists both models. The actual Android app still could not be checked because ADB has no connected handset; the APK was not installed.
- The PC voice picker shows Male/Female device voices and the Austrian Cinematic deep, Warm conversational, and Raspy gravelly styles. The PC ElevenLabs key is not configured, so custom Austrian samples cannot yet be loaded or generated there. A key saved in Android is separate; no key was read or copied and no credits were used.

## 23 October 2026: active PC voice selection and Ollama recheck

- Selecting a listed PC/browser voice now switches Aura's active speech provider to that voice. Previously the selector only changed the fallback voice while ElevenLabs remained selected, so choosing Male/Female could appear to have no effect. The UI now labels this control as the PC voice.
- `pnpm run typecheck` passed. The live page hot-reloaded with the updated label. The PC's Ollama helper check-only still reports `192.168.8.16:11435` serving both Qwen models; the Aura model-list API returned HTTP 200 and both models. No model inference was started.
- The PC ElevenLabs configuration remains empty, so Austrian samples still require saving the key in PC Settings. Android ADB currently shows no attached handset, so phone-side Ollama access and voice playback remain unverified. Phone connection address: `http://192.168.8.16:11435`.
- The focused Android Ollama fallback and Male/Female voice tests also passed: 38 tests, 0 failures, 0 errors, 0 skipped. Web typecheck passed; no model inference was started.

## 23 October 2026: Android settings end-to-end regressions

- Added `SettingsCoreIntegrationTest` for the two user-facing Android settings paths: an empty `11434` server switches to `11435` after that server returns the installed Qwen list, and selecting a voice persists its ID and applies the same ID to `Speaker`.
- Both new integration tests passed (2 tests, 0 failures). The focused Ollama and voice regression set passed 38 tests total. No model inference was started.
- ADB and mDNS still show no Android handset. The PC check-only helper continues to report both Qwen models on `http://192.168.8.16:11435`; actual phone-to-PC network access and playback still need live handset verification.

## 23 October 2026: full Android suite and debug APK

- Full `:app:testDebugUnitTest` passed: 571 tests, 0 failures, 0 errors, 0 skipped. `:app:assembleDebug` succeeded (up to date).
- APK: `android/app/build/outputs/apk/debug/app-debug.apk`, 105,453,505 bytes, SHA-256 `3C6F0B39F81E371BF18A31B1206649A33A396DD100FE17370CE8A4251665CE03`.
- ADB still lists no attached phone or mDNS debugging service, so this build was not installed. The Android setup and voice paths have automated coverage, but live device connectivity, speech selection, and wake behavior remain unverified.

## 23 October 2026: live phone Ollama and voice setup recheck

- The connected Android phone can reach the PC's Ollama API over Wi-Fi at `http://192.168.8.16:11435`. A phone-side HTTP request returned Ollama `0.40.6` and the model list `qwen3:1.7b`, `qwen3:4b-q4_K_M`; no model inference was started. The server binds to the private LAN address, so `127.0.0.1:11435` on the PC is expected to refuse connections. Standard port `11434` responds but has an empty model list.
- The Android app's fresh-install defaults point to `http://192.168.8.16:11435` and `qwen3:1.7b`; its Settings screen starts model discovery on first settings load and resolves the installed model automatically. The handset screen was asleep with Zoho Mail in the foreground, so Aura was not opened or changed during this check.
- The Android voice picker has Male/Female groups and Austrian German styles (Cinematic deep, Warm conversational, Raspy gravelly). Actual custom samples require the ElevenLabs key on the phone and use the account's generation allowance. A prior connected-test cleanup uninstalled the app, which may have cleared the phone's saved key and settings; those need to be entered again if absent. Voice playback was not tested.
- Focused Android model-discovery and voice-selection tests passed: 44 tests, 0 failures, 0 errors, 0 skipped. No instrumented test was run, so the handset app data was not touched in this follow-up.
- A read-only handset package check confirms Android currently denies Aura `RECORD_AUDIO` and `POST_NOTIFICATIONS`. Together with the fresh-install default `wakeWordEnabled=false`, this means hands-free cannot listen after the earlier uninstall until the user re-enables it in Aura and grants Android's microphone permission. The app's Chat screen and Settings flow request that permission when hands-free is turned on; no permission was granted remotely in this check.
- The APK installed on the handset matches the current debug APK exactly (SHA-256 `EDF2507DC2B84523A6F5797F8AC6704BD11B24A2FD1CF666412DA623034AC697`).

## 23 October 2026: local Qwen reply smoke check

- Sent one short local-only chat request to `qwen3:1.7b`; it returned the exact expected `AURA_LOCAL_OK` response in 31.4 seconds. The request used a 512-token context, 24-token output limit, and `keep_alive=0`; `/api/ps` confirmed no model remained loaded afterward. No cloud provider was used.
- The result verifies that the PC model can generate a reply, not that Aura's Android chat UI completed a reply. The phone can reach the API and list both Qwen models, but Aura's microphone permission remains denied after reinstall; no phone app interaction or voice playback was performed.
- Repeated the same kind of one-line `qwen3:1.7b` request from the connected phone's network shell to the PC endpoint. The phone received `AURA_PHONE_OK` in 14.7 seconds; `keep_alive=0` was used, and a follow-up PC `/api/ps` check showed zero loaded models. This proves phone-to-PC model inference at the network/API level, but still does not prove Aura's in-app chat path.
- A manual run of Aura's existing Android HTTP-client instrumentation test did not advance past its first test-start event; the runner stayed active without producing a result. I stopped that runner and removed only the test APK. Aura remained installed and its existing permission state was unchanged. The phone was asleep during the attempt; the reason for the test stall is unknown, so this check is inconclusive for Aura's Retrofit client.
- Retried the three-test connectivity class with the display awake but still locked. It stalled at the same first Retrofit-client test and the PC showed no established request from the handset; reason remains unknown. Stopped only the runner, removed its test APK, verified Aura remained installed and microphone/notification permissions stayed denied, then returned the display to sleep.
- The handset reports Android API 35, `INTERNET` and `ACCESS_NETWORK_STATE` granted to Aura, app standby bucket 20, and device idle state `IDLE`. Android's Android 16 local-network opt-in is not applicable to this API-35 handset. A shell process can reach the Ollama host, while `run-as` app-UID curl times out with the locked/idle device; that does not establish behavior while Aura is foreground and awake.

## 23 October 2026: current Ollama and voice picker diagnosis

- The live Aura web page at `http://127.0.0.1:3005/` is set to Local Ollama, port `11435`, and `qwen3:4b-q4_K_M`. Its `/api/ollama/models?port=11435` route returns HTTP 200 with both installed models; Settings reports two models available. No new inference was run in this diagnosis.
- A current read-only request from the connected phone's ADB shell to `http://192.168.8.16:11435/api/version` returned Ollama `0.40.6`; `/api/tags` returned `qwen3:1.7b` and `qwen3:4b-q4_K_M`. The PC server and phone Wi-Fi route are reachable; this does not itself verify Aura's foreground Android settings flow.
- The live web voice panel shows selectable Male voices (Microsoft David and Microsoft Mark) and Female voices (Microsoft Zira). It also shows Austrian German Cinematic deep, Warm conversational, and Raspy gravelly styles. The selected ElevenLabs provider has no key saved on this PC, so loading saved custom voices and generating actual Austrian samples are disabled. A key stored by the Android app is separate.
- Installed Android debug package remains `com.aura.ai.debug` version `1.0.0`, last updated 2026-10-23 10:52. No Android UI action or inference was performed during this check.
- `pnpm typecheck` passed. No source code change was necessary to correct the PC Ollama endpoint or the gender-grouped voice selector; the remaining verified dependency for actual Austrian custom samples is the ElevenLabs key on the device where Aura is being used.

## 23 October 2026: voice preference persistence and production build

- Fixed web voice initialization so saved Male/Female overrides affect the default selected device voice after a reload. The selected Austrian voice-design style now persists in browser storage.
- Prevented the Ollama saved-model discovery route from making Turbopack trace the user's entire `.ollama/models` folder into the production bundle.
- `pnpm typecheck` passed. `pnpm build` passed with `AURA_SKIP_NEXT_TYPECHECK=1`; Next's own type-check worker failed with `spawn EPERM` in this sandbox, and the separate TypeScript CLI check passed against the same source. The successful production build no longer reported the broad model-store tracing warning.
- Live PC Ollama and phone network access remain verified at `192.168.8.16:11435` with both Qwen models. The Android app's in-foreground settings/chat flow remains unverified because the handset is asleep with another app active. The PC still has no ElevenLabs key saved, so actual Austrian sample generation remains unavailable there.

## 23 October 2026: Android Ollama endpoint and Austrian voice selection follow-up

- Confirmed the PC currently serves `qwen3:1.7b` and `qwen3:4b-q4_K_M` at `http://192.168.8.16:11435/api/tags`. The separate Ollama listener on port `11434` is reachable but returns an empty model list; Aura should use the PC LAN address on port `11435`.
- The live PC web app shows Local Ollama selected with `qwen3:4b-q4_K_M`; its own model-list route returns both Qwen models and `serverOnline: true`. No inference was started.
- Android Settings now persists the selected Austrian male voice-design style in DataStore. Cinematic deep remains the default; Warm conversational and Raspy gravelly remain selectable. Choosing a style is saved across leaving/reopening Settings, and generated voices still require an ElevenLabs key and the explicit Create/Save actions.
- Focused Android unit tests passed: 9 tests, 0 failures, 0 errors. `:app:assembleDebug` succeeded. Updated APK SHA-256: `F075CC4994CF20CA05AD272C41289AB6FD85E6880C42AD88EB50984D3916D674`.
- Installed the updated debug APK over the connected phone's existing `com.aura.ai.debug` package with `adb install -r`; Android reported `Success`. The app was not opened, so its foreground Ollama chat, voice list, and actual speech playback remain to be checked on the phone.
- The PC web app's ElevenLabs config endpoint currently reports `configured: false`. The phone's key is separate; actual custom Austrian voices on the PC require saving that key in PC Settings. Existing device voices remain selectable under Male/Female without it.
- The handset's `RECORD_AUDIO` permission was explicitly granted to Aura after confirming Android had denied it; no recording was started. `POST_NOTIFICATIONS` remains denied. The phone is asleep and `WakeWordService` is not running, so Aura still needs to be opened and hands-free enabled in the foreground before the listener can start.
- Rechecked the installed handset: microphone permission remains granted, notifications remain denied, and the display is asleep with no wake service running. ChatViewModel plus wake permission/startup tests passed: 21 tests, 0 failures, 0 errors. They cover setting enablement and permission recovery, not live microphone recognition.

## 23 October 2026: stale Ollama address recovery and voice setup status

- Found and fixed an Android recovery bug: a stale emulator or wildcard Ollama address with no remembered LAN host incorrectly switched a physical phone to an ADB tunnel that had not been enabled. It now recovers to the configured PC Wi-Fi endpoint; an explicitly saved loopback tunnel is still preserved.
- Added regression coverage for stale `10.0.2.2` and `0.0.0.0` URLs, remembered LAN address recovery, valid endpoints, and explicit ADB tunnel preservation.
- Verified PC Aura lists `qwen3:1.7b` and `qwen3:4b-q4_K_M` through its port `11435` route. Port `11434` has no models. The phone-to-PC Ollama port test succeeds; no inference was started.
- Android Settings already contains Male/Female voice groups and the Austrian German Cinematic deep, Warm conversational, and Raspy gravelly design styles. These become playable saved voices only after the ElevenLabs key is configured on that device, sample voices are created, and one is saved. The PC web app currently reports no ElevenLabs key saved on the PC; a phone key is stored separately.
- Focused Android tests passed: 71 tests, 0 failures, 0 errors. `:app:assembleDebug` succeeded. APK SHA-256: `FEB16957D1EB9A6567E456673E62A127D3165C1F3E187E99B9569D14912AA969`.
- Installed the updated debug APK over the existing `com.aura.ai.debug` installation using `adb install -r` (success; existing app data retained). The phone is asleep, so foreground Ollama discovery and actual voice playback have not been verified on-device.

## 23 October 2026: Ollama chat smoke test through Aura web route

- Sent a short prompt through `http://127.0.0.1:3005/api/ollama/chat` to `qwen3:1.7b` on port `11435`; Aura returned HTTP 200 and the model answered `READY`.
- Cold request took 20.5 seconds, including a 17.0-second model load. A warm repeat took 3.3 seconds. This verifies PC Ollama inference through Aura, not the selected 4B model or the Android chat screen.
- PC voice settings code exposes the requested Male/Female groups and the three Austrian German styles. The local ElevenLabs config endpoint still reports `configured: false`; actual PC custom-voice generation/playback cannot be verified until a key is saved in that PC instance.
- After the smoke test, the PC Ollama `/api/ps` endpoint reported no loaded models, so the short inference did not leave Qwen resident in memory. The ElevenLabs PC config endpoint still reports `configured: false`.
- Attempted a read-only foreground check on the phone, but it is locked and Aura could not be brought to the foreground. The screen was returned to sleep; no phone setting or permission was changed.

## 23 October 2026: full Android suite and device-side Ollama discovery

- Corrected an old chat test that described a stale `10.0.2.2` address as an active ADB tunnel. It now asserts the intended default PC LAN recovery. The dedicated explicit-tunnel fallback test remains in the suite.
- The complete Android unit suite passed: 582 tests, 0 failures, 0 errors, 0 skipped. `:app:assembleDebug` succeeded. The local APK and installed `com.aura.ai.debug` APK both hash to `FEB16957D1EB9A6567E456673E62A127D3165C1F3E187E99B9569D14912AA969`.
- Ran one instrumented test on Honor CRT-NX1 using Aura's production Retrofit client against `http://192.168.8.16:11435`; `/api/version` succeeded and `/api/tags` included the expected `qwen3:1.7b` model (1 test, 0 failures). No model inference was run from the phone.
- The phone remains asleep. `RECORD_AUDIO` is granted; `POST_NOTIFICATIONS`, CAMERA, CALL_PHONE, and SEND_SMS are denied. Aura has not been opened after the update, its DataStore settings file is still absent, and `WakeWordService` is not running. Therefore an in-app chat, wake listening, and speech playback still need an unlocked foreground app check.

## 23 October 2026: live endpoint, phone installation, and voice setup diagnosis

- The PC Aura page is available at `http://127.0.0.1:3005/`. Its model route returns HTTP 200 and lists `qwen3:1.7b` and `qwen3:4b-q4_K_M` on port 11435.
- Direct checks confirm Ollama 0.40.6 is reachable at the PC's private Wi-Fi address `http://192.168.8.16:11435`; `/api/tags` returns both Qwen models. The service is not reachable at `127.0.0.1:11435`, which is expected for this LAN-only listener. Port 11434 responds with an empty model list.
- The current PC web app reports ElevenLabs `configured: false`. No key was read or changed. The Android app and PC web app store their keys separately. Official ElevenLabs docs confirm the app's voice-design, save-preview, and saved-voice-list endpoints match the documented API flow.
- The connected Honor CRT-NX1 reported no installed `com.aura.ai` or `com.aura.ai.debug` package. A fresh debug build completed successfully; the full test and assembly tasks were up to date. APK SHA-256: `FEB16957D1EB9A6567E456673E62A127D3165C1F3E187E99B9569D14912AA969`.
- Wireless ADB disconnected before installation. mDNS advertised `192.168.8.17:43735`, but the port refused a reconnect; the APK was not installed or launched. No lockscreen bypass was attempted.
- No model inference was run. The next phone-side verification requires Aura installed and the phone's Wireless debugging connection restored. After installation, a custom Austrian voice still requires the ElevenLabs key to be entered in Aura on that device, then a sample to be created, previewed, and saved.

## 23 October 2026: fresh focused Android regression run

- Forced a clean Android compilation and reran the focused local-model and voice regression classes: 57 tests, 0 failures, 0 errors. The run compiled app and test sources from scratch; it took 20m25s. Kotlin emitted existing deprecation and annotation-target warnings only.
- The debug APK was rebuilt with SHA-256 `FEB16957D1EB9A6567E456673E62A127D3165C1F3E187E99B9569D14912AA969`.
- Rechecked the live PC endpoints afterward: Ollama at `192.168.8.16:11435` and Aura's model route on port 3005 both returned the two Qwen models; port 11434 still returns an empty model list. This was a model-list check only; no inference ran.

## 23 October 2026: web Ollama and voice-picker follow-up

- The open web app is set to Local Ollama and `qwen3:4b-q4_K_M`. Aura's `/api/ollama/models?port=11435` returned both installed Qwen models, and a direct LAN `/api/tags` request to `192.168.8.16:11435` returned the same list. Port 11434 has no models. No model inference was started in this check.
- Fixed the web voice picker so a saved Male/Female label override immediately moves that ElevenLabs voice into the corresponding group and updates the selected voice label. Previously, the override was saved but grouping continued to use ElevenLabs' original label.
- `pnpm typecheck` passed. The running settings page still reports ElevenLabs is not configured on this PC; the current fallback voices are Microsoft David and Mark (Male), and Microsoft Zira (Female). Austrian German Cinematic deep, Warm conversational, and Raspy gravelly options are design presets; they become actual selectable voices only after the API key is saved on this device, samples are generated, and one is saved.
- ADB and mDNS show no connected Android device, so phone installation, in-app model selection, and actual voice playback could not be verified in this turn. No key was read, logged, or changed.
- ADB currently lists no connected device and no mDNS service, so phone installation and foreground settings/voice checks remain pending.

## 23 October 2026: voice loading and fallback regression checks

- Ran the additional voice auto-load, speech-output fallback, hands-free speech-output, and gender-override tests: 7 tests, 0 failures, 0 errors. Production/test compile tasks were already up to date.
- ADB and mDNS still show no connected phone, so the APK could not be installed or exercised in Aura's foreground UI.

## 23 October 2026: Android voice interruption regression fix

- Fixed a barge-in routing bug in `WakeWordService`: a final transcript was treated as a false alarm before Aura checked whether it contained an actual conversational command. Now the wake-phrase session classifies the transcript first; Aura resumes its paused reply only for a confirmed `NoMatch` result. Real commands, wake-only speech, and sleep commands remain confirmed interruptions.
- Added regression coverage for final commands, false barge-ins, and wake/sleep results. `WakeWordBargeInPolicyTest` passed: 8 tests, 0 failures, 0 errors. The Android debug build also succeeded.
- Reran the complete Android unit suite after the fix: 585 tests, 0 failures, 0 errors, 0 skipped.
- Updated APK: `android/app/build/outputs/apk/debug/app-debug.apk`, SHA-256 `FFBB2884550505926230C6AB6D0ACDD68D5E79DA47297850A734AB844CB63E5B`.
- ADB and mDNS still list no connected phone, so this fix is not yet installed or verified against live microphone and speaker audio. No Ollama inference was started.

## 23 October 2026: current Ollama visibility and voice selection follow-up

- The web app's Ollama model route currently returns HTTP 200 with `qwen3:1.7b` and `qwen3:4b-q4_K_M` from port 11435. The same response now includes the PC's current phone URL (`http://192.168.8.16:11435`), and the web settings show it after the next model refresh. Port 11434 has no listed models. This was a read-only model-list check; no inference was run.
- Kept the three original Austrian German male styles visible in the web voice settings whether the PC is currently using browser speech or ElevenLabs. The UI now says clearly that these are style designs, not installed voices, and that a key saved on Android is separate from the PC key.
- The PC ElevenLabs config endpoint returns only `configured: false`; no key was read or changed. This explains why the PC cannot load saved ElevenLabs voices or create the Austrian samples until a key is saved in the PC web app.
- Web TypeScript check passed. The current Android device list is empty, so phone-side settings behavior and audio output could not be rechecked in this turn.

## 23 October 2026: fresh Android suite and APK verification

- Recompiled the current Android sources and ran the complete `:app:testDebugUnitTest` suite: 585 tests, 0 failures, 0 errors, 0 skipped.
- `:app:assembleDebug` succeeded. Current APK: `android/app/build/outputs/apk/debug/app-debug.apk`, SHA-256 `01E30A633831C23FBCE2F219AAE4F422DE106C12D109A21745B11F6777CF6425`.
- ADB and mDNS currently report no connected phone. The APK is built, but install, in-app Ollama discovery, wake phrase capture, voice playback, and barge-in remain unverified on a live handset in this turn.
- No Ollama model inference was run.
- Rechecked the PC LAN endpoint with proxy bypass: `http://192.168.8.16:11435/api/tags` returns both installed Qwen models. A prior direct PowerShell attempt was routed through the configured local proxy and does not indicate an Ollama outage. Aura's PC-side model list route also remains HTTP 200.

## 24 October 2026: explicit Austrian voice labels and current local-model check

- Generated Austrian voice saves now include explicit ElevenLabs labels `gender=male` and `accent=Austrian German` on Android and the web app. This keeps the requested gender/accent labels available when saved voices are reloaded, rather than relying on voice-name inference.
- `ElevenLabsSpeechServiceTest` passed: 11 tests, 0 failures, 0 errors. `pnpm typecheck` passed. `:app:assembleDebug` succeeded.
- Updated debug APK: `android/app/build/outputs/apk/debug/app-debug.apk`, SHA-256 `2A2A89129158CD0C683641F7E266D9C49E80C0D86BF47CA843882CF24187BFAA`.
- The live PC Ollama API and Aura's model route on port 3005 both return HTTP 200 with `qwen3:1.7b` and `qwen3:4b-q4_K_M` on port 11435. No model inference was run.
- ADB and mDNS list no connected handset, so the APK could not be installed and the phone's saved Ollama address, ElevenLabs key, and voice selection could not be inspected. The web app's ElevenLabs config remains `configured: false`; no API key was read or changed.

## 23 October 2026: local Ollama reply diagnostic

- Added a user-triggered `Test reply from selected model` action in PC Settings. It sends one short prompt to the selected local model, streams its answer, reports success or the server error, and asks Ollama to unload the model immediately afterward (`keep_alive: 0`). The check does not run automatically.
- Added explicit PC voice status: when no ElevenLabs key is saved in the PC app, Settings now says the Austrian voice is not active and names the current PC fallback. Saved phone keys remain separate.
- `pnpm run typecheck` passed. No model inference was run in this turn, and no API key was read or changed. The new local-reply control is available after the PC Settings panel is opened; the user can choose when to load the model for the check.
- Ollama documents `keep_alive: 0` as unloading immediately after the chat response: https://docs.ollama.com/api/chat.

## 23 October 2026: Android speech alternatives and transcript merging

- Android SpeechRecognizer now requests up to five final hypotheses instead of one. Hands-free command capture selects the final alternative that best matches Android's live partial transcript, while retaining the recognizer's top-ranked option when no partial hypothesis is available.
- Improved transcript merging to avoid repeating a rephrased final result when the partial and final share enough words.
- Focused `HandsFreeTranscriptMergerTest`: 12 tests, 0 failures, 0 errors. `:app:assembleDebug` succeeded.
- Updated APK: `android/app/build/outputs/apk/debug/app-debug.apk`, SHA-256 `7D2343875CC9DA827ABAF77425172E958C4F3DF35AB6DA19BD9B42AAB3600E9C`.
- ADB and mDNS currently list no connected handset, so the new speech path is compile/unit verified but not yet exercised with the phone microphone.

## 23 October 2026: local reply verification and tap-to-talk transcript selection

- Sent one short prompt through the PC web app's local Ollama chat route to the selected `qwen3:4b-q4_K_M` model. It returned the exact `AURA_LOCAL_OK` response; the request used `keep_alive: 0`, and Ollama's `/api/ps` then reported no loaded models.
- Updated Android tap-to-talk to choose the final SpeechRecognizer candidate that best matches the live partial transcript, using the same candidate-ranking logic already used by hands-free.
- Focused Android chat tests: 16 passed, 0 failures. The new `tapToTalkUsesTheFinalCandidateThatMatchesLiveSpeech` regression test passed.
- Focused voice-selection tests: 13 passed, 0 failures across settings selection persistence, ElevenLabs auto-load, gender labels, and selected-voice status.
- `:app:assembleDebug` succeeded. APK SHA-256: `969F6A5EBFC8E334E2E73C63750A8955538DF6B41C47735287DC606802BC6234`.
- ADB still lists no connected phone, so Android Ollama connection and actual voice playback remain unverified on the handset. The PC web app reports no ElevenLabs key configured; Austrian custom voice generation requires saving the key in Aura on that device.

## 23 October 2026: Android spoken requests use the voice response path

- Routed Android tap-to-talk transcripts and wake-phrase commands through `AgentOrchestrator.runVoice`, which applies Aura's shorter voice reply prompt and output limits. Typed chat and retries continue through the standard chat path.
- Updated `ChatViewModelTest` to verify voice input uses `runVoice` and never falls back to the standard `run` call. All 16 focused chat tests passed with 0 failures, errors, or skips.
- `:app:assembleDebug` succeeded. Current APK SHA-256: `F43114DFA61E61C2FFAE4BE7C3F730137FDADF5019CF11D369962717A9AE929C`.
- ADB reports no connected device, so installation and live speech response timing remain unverified on the phone. No Ollama inference was run during this change.
- Re-ran focused Android settings and repository suites for Ollama model discovery/address recovery, ElevenLabs voice loading/saving, voice gender labels, and voice selection: 64 tests passed with 0 failures, errors, or skips.

## 23 October 2026: streamed Android voice replies

- Android tap-to-talk now speaks short text chunks as they arrive instead of waiting for the complete model answer. It discards queued chunks if the provider resets a partial answer and keeps wake listening paused until playback ends.
- Added `voiceReplyStartsSpeakingBeforeModelGenerationCompletes`; `ChatViewModelTest` passed all 17 tests with 0 failures, errors, or skips. `:app:assembleDebug` succeeded.
- Current debug APK SHA-256: `9907BC0DAB7F764B6866E51F48296408B13B48F5A0490E25D74AA2A79F775702`. ADB still lists no connected phone, so playback timing and interruption remain unverified on-device.

## 23 October 2026: Android Ollama empty-port fallback and PC status

- Android chat now handles a reachable Ollama server that returns `model not found` by checking the alternate local port for the exact selected model, then retrying and saving that working address. Added regression coverage for 11434 returning 404 while 11435 serves the requested model.
- `OllamaRepositoryChatLanFallbackTest`: 7 tests passed, 0 failures/errors/skips. `:app:assembleDebug` succeeded. Updated APK SHA-256: `7E90B68701E478FD03D9B3CCF3A7B315EC25B56AA2431C5F5BBB270A5B10BC6B`.
- PC web app is open and reports Local Ollama selected with `qwen3:4b-q4_K_M`; its model endpoint lists `qwen3:1.7b` and `qwen3:4b-q4_K_M` on port 11435. Port 11434 has no live models. No inference was run in this turn.
- The PC ElevenLabs config reports no key saved. The app already offers Male/Female voice groups and Austrian German cinematic-deep, warm, and raspy styles, but it cannot load/create PC voices until a key is saved in the PC app. ADB currently lists no connected phone, so the APK is not installed or live-checked on the handset.

## 23 October 2026: saved Austrian voice style selection

- Selecting an Austrian male style now switches Aura to the matching saved ElevenLabs voice when available. Loading voices also honors the saved style preference (cinematic deep, warm conversational, or raspy gravelly). If no matching voice has been saved, Settings explains that the current voice stays active and gives the next step to create and save a sample.
- Focused Android suites passed: `AustrianVoiceStyleSelectionPolicyTest` (3), `ElevenLabsVoiceSelectionPolicyTest` (6), and `SettingsElevenLabsAutoLoadTest` (2), with 0 failures/errors/skips. `:app:assembleDebug` succeeded.
- Updated APK: `android/app/build/outputs/apk/debug/app-debug.apk`, SHA-256 `B4B2D4352C28C7B9C51F4B82718AC087CC162A32EA25C33EDD0A904160499EFD`.
- Current PC Ollama model endpoint reports online at `http://192.168.8.16:11435` and lists `qwen3:1.7b` and `qwen3:4b-q4_K_M`. The PC web app's ElevenLabs status is still `configured: false`, so it needs the key saved in that PC app before PC voices can load or be generated. The handset still is not visible in ADB, so mobile connection and installation remain unverified.
- The PC web voice selector now also activates a matching saved Austrian style and prefers the chosen style when loading voices. `npm run typecheck` passed, the live web preview returned HTTP 200, and the local Ollama model endpoint still returns both Qwen models.

## 23 October 2026: bounded screen-off wake lock

- The hands-free foreground service now requests a 10-minute partial wake-lock lease and renews it every 5 minutes while the service remains alive. Renewal also recovers if Android has already expired the lease; shutdown removes the pending renewal and releases the lock. Renewal failure reports an error and stops the service instead of silently claiming screen-off listening is still active.
- Focused Android suites passed: `WakeWordCpuWakeLockPolicyTest` (6), `WakeWordStartupTest` (1), and `WakeWordRetryPolicyTest` (2), 9 tests total with 0 failures/errors/skips. `:app:assembleDebug` and `:app:lintDebug` both succeeded. Lint reports 0 errors and 92 warnings; the `WakelockTimeout` finding is gone.
- Updated APK: `android/app/build/outputs/apk/debug/app-debug.apk`, SHA-256 `7224973DBFA2DB3A3D05B7CEE21B054F0B485EDB0D165F8BD5067B1E236E084E`.
- ADB still lists no connected phone, so actual screen-off wake listening and handset installation have not been verified on hardware.

## 23 October 2026: Austrian voice save-and-select integration check

- Added an Android Settings integration test covering the saved ElevenLabs key path: create a raspy Austrian sample, save it, verify the voice appears with Male/Austrian labels, and verify Settings applies the same ID to the reply speaker.
- `SettingsElevenLabsAutoLoadTest`: 2 tests passed, 0 failures/errors/skips. This used mocked ElevenLabs responses; it did not read or use the user's key or make network calls.
- No production source changed in this audit step, so the APK remains the verified build from the prior Ollama fix. The phone is still absent from ADB, so actual ElevenLabs audio playback remains unverified on-device.
- Fresh read-only PC recheck on 23 October: Aura's port-11435 route still lists `qwen3:1.7b` and `qwen3:4b-q4_K_M` and reports `http://192.168.8.16:11435` for the phone. Port 11434 has zero active models and two saved model files. PC ElevenLabs still reports `configured: false`. ADB again lists no attached handset; no model inference or key access was performed.

## 23 October 2026: current PC Ollama reply and Android voice/model verification

- The PC web app is open at `http://127.0.0.1:3005/` and its live UI shows `Local Ollama selected` with `qwen3:4b-q4_K_M`.
- The PC local service on `192.168.8.16:11435` lists `qwen3:1.7b` and `qwen3:4b-q4_K_M`. A short reply probe to `qwen3:1.7b` returned exactly `AURA_OK`; the request unloaded the model immediately, and `/api/ps` then showed no loaded models.
- Focused Android tests passed: `SettingsElevenLabsAutoLoadTest`, `OllamaRepositoryChatLanFallbackTest`, and `SpeechVoiceGenderPolicyTest`. Gradle reported `BUILD SUCCESSFUL`.
- Rebuilt debug APK: `android/app/build/outputs/apk/debug/app-debug.apk`, 106,016,856 bytes, SHA-256 `6C1B59F75CD778CABA8102D5B3A742939AD6BB89ADCF6F2DAECD3D14242C4BC8`.
- ADB currently lists no connected device, so the APK was not installed and the phone's live Ollama connection or voice playback could not be verified. The PC ElevenLabs config reports `configured: false`; the PC needs its own key saved before it can load or create the Austrian voice samples. The phone's encrypted key is separate and was not read or changed.

## 23 October 2026: Android voice auto-selection and phone Ollama firewall diagnostic

- Android now applies an available saved ElevenLabs voice when no custom voice has been selected, preferring an Austrian German Male voice, then another Male voice, then the first available voice. It preserves a still-available ElevenLabs choice and does not replace an explicitly selected phone TTS voice.
- Added `ElevenLabsVoiceSelectionPolicyTest` and extended the Settings auto-load integration test. Both focused suites passed: 6 tests, 0 failures, errors, or skips. `:app:assembleDebug` succeeded.
- Updated APK: `android/app/build/outputs/apk/debug/app-debug.apk`, 105,848,657 bytes, SHA-256 `326150B526B6D54B2D3652D7887B1E876CFA950B31D1945E2BB3D079A6AB6F1D`.
- PC Ollama remains bound to `192.168.8.16:11435`, with Qwen available and a prior short local reply probe successful. No matching Windows Firewall rule is present. Direct rule creation was denied to the current shell; Windows elevation launch also failed in this environment. Added `allow_phone_ollama_firewall.ps1`, which requests administrator elevation and, only on an active Private network, allows TCP 11435 from LocalSubnet to the PC's Ollama address. PowerShell syntax parsing passed; the script was not run because the environment could not elevate.
- ADB still lists no phone, and the Desktop Commander device is offline. The PC web app still reports `configured: false` for ElevenLabs. No phone key was read, copied, or changed; live handset voice playback and network access remain unverified.

## 23 October 2026: current PC Ollama and voice-picker report

- The live web app is `http://127.0.0.1:3005/`. Its Ollama model endpoint returned `qwen3:1.7b` and `qwen3:4b-q4_K_M` from the PC server. A real chat through Aura's `/api/ollama/chat` route using the selected `qwen3:4b-q4_K_M` returned exactly `AURA_LOCAL_OK` in about 25 seconds; the request asked Ollama to unload afterward, and `/api/ps` then showed zero loaded models. This verifies PC web local chat, not Android's own selected provider. `127.0.0.1:11435` refuses connections because this server is reached on the PC LAN address `192.168.8.16:11435`.
- The PC ElevenLabs config endpoint returned `configured: false`; the voices endpoint returned HTTP 401. The web picker has Male/Female groups and three Austrian German male design styles (cinematic deep, warm conversational, raspy gravelly), but those are not playable until the key is saved on this PC and a sample is generated and saved. No key was read or transmitted. A key saved only in Aura on Android is separate.
- `adb devices -l` currently returned no handset, so the actual Android Ollama and speech-voice selection could not be inspected from this PC session.

## 23 October 2026: Android Ollama and voice code verification

- Focused Android suites for Ollama endpoint validation, LAN-port fallback, ElevenLabs voice loading/selection, voice gender classification, and missing-voice status passed: 37 tests, 0 failures/errors/skips.
- `:app:assembleDebug` succeeded. Current APK: `android/app/build/outputs/apk/debug/app-debug.apk`, 105,848,657 bytes, SHA-256 `326150B526B6D54B2D3652D7887B1E876CFA950B31D1945E2BB3D079A6AB6F1D`.
- Source confirms the phone Ollama default is `http://192.168.8.16:11435`; stale wildcard/emulator URLs are recovered to the LAN address. Settings has a short local reply test and an unload request. Live Android still cannot be confirmed because `adb devices -l` shows no device.
- The Android voice picker groups real installed/saved voices under Male/Female and offers three clearly marked Austrian German male designs. A design is not an active speech voice until the phone's ElevenLabs key is saved, a sample is created, and one is saved/selected. The PC and phone key stores are separate.

## 23 October 2026: prefer the requested cinematic deep Austrian voice

- Updated Android's automatic ElevenLabs voice choice: when a user has no saved custom selection, Aura now picks a saved Male · Austrian German voice named Cinematic Deep before Warm or Raspy options. Existing ElevenLabs selections and explicit phone TTS choices remain unchanged.
- Official ElevenLabs documentation confirms Aura's current Voice Design (`POST /v1/text-to-voice/design`), save (`POST /v1/text-to-voice`), and saved voice list (`GET /v2/voices?voice_type=saved`) endpoints are current. This does not verify account credentials or perform a paid generation.
- Targeted tests passed: voice-selection policy (5), Settings auto-load (2), and selected-voice status (5), for 12 tests with 0 failures/errors/skips. `:app:assembleDebug` succeeded.
- Current debug APK: `android/app/build/outputs/apk/debug/app-debug.apk`, 105,848,824 bytes, SHA-256 `E373B03F8D911BB3A1F824677EA88C8F8479F721393C920504B5764FF36E50D3`.
- The phone remains absent from `adb devices -l`; device-level Ollama and voice selection are still not live-verified. The PC web app still has no ElevenLabs key configured, so no custom voice generation was made.

## 23 October 2026: PC Ollama default and voice selection

- Changed the PC app's default local model to the installed `qwen3:1.7b`, matching Android and reducing the initial local-model load. Existing saved model choices are preserved.
- Changed ElevenLabs voice loading to keep a still-available saved choice; when there is no saved choice, it prefers a Male · Austrian German · Cinematic Deep voice, then another Austrian Male, then another Male voice. The status text names the selected voice. Existing Male/Female grouping remains.
- Live PC checks: preview returned HTTP 200; the PC Ollama endpoint reports online with `qwen3:1.7b` and `qwen3:4b-q4_K_M` at the advertised phone address `http://192.168.8.16:11435`. A one-shot `qwen3:1.7b` reply returned exactly `AURA_LOCAL_OK` through Aura's chat route and requested immediate unload. PC ElevenLabs remains `configured: false`.
- `pnpm typecheck` passed. `pnpm build` compiled successfully but the built-in Next type-check worker hit `spawn EPERM`; the repo-supported build setting skipped that worker, after which the production build completed. The independent typecheck had already passed.
- Tried the existing restricted firewall helper. Windows requested administrator approval; no matching firewall rule was observed afterward. Phone-side access remains unverified because ADB lists no handset.

## 23 October 2026: Android Ollama, voice, and hands-free regression run

- Re-ran focused Android suites for Ollama endpoint validation, LAN fallback, settings discovery, chat voice routing, ElevenLabs selection/auto-load, and selected-voice status: 78 tests passed with 0 failures, errors, or skips.
- Re-ran wake phrase recognition policy, Vosk wake matching, barge-in, turn-taking, speech timeout, and transcript merge suites: 54 tests passed with 0 failures, errors, or skips.
- `:app:assembleDebug` completed successfully (up-to-date). Current APK remains 105,848,824 bytes, SHA-256 `E373B03F8D911BB3A1F824677EA88C8F8479F721393C920504B5764FF36E50D3`.
- `adb devices -l` still lists no handset, so actual phone networking, wake-word pickup, and ElevenLabs playback cannot be verified on hardware. The PC Ollama route is verified separately; the phone path still depends on PC LAN access and Windows firewall approval.

## 23 October 2026: full Android unit-suite recheck

- Ran the complete `:app:testDebugUnitTest` suite and `:app:assembleDebug`: 599 tests across 152 suites, 0 failures, 0 errors, 0 skipped; build successful.
- APK remains 105,848,824 bytes, SHA-256 `E373B03F8D911BB3A1F824677EA88C8F8479F721393C920504B5764FF36E50D3`.
- Current PC route check: port 11435 lists `qwen3:1.7b` and `qwen3:4b-q4_K_M`; port 11434 lists no models. The PC ElevenLabs config remains unconfigured. No handset is attached to ADB, and no private-LAN 11435 firewall rule is present.

## 23 October 2026: latest local Ollama and voice-picker check

- The live web app at `http://127.0.0.1:3005/` shows Local Ollama selected. Its Settings UI now reports both `qwen3:1.7b` and `qwen3:4b-q4_K_M` available on port 11435.
- Verified the port-11435 Ollama listener is bound to `192.168.8.16`, not loopback only. `curl --noproxy "*" http://192.168.8.16:11435/api/tags` returned both models. Windows Firewall is using the Private profile and already has the enabled Private/LocalSubnet allow rule for TCP 11435. The earlier PowerShell direct-IP check was routed through a configured proxy and was not a valid LAN test.
- `adb devices -l` still lists no handset, so Android's Connect & test and model refresh were not run on the phone. Android should use `http://192.168.8.16:11435` while both devices are on the same Wi-Fi; phone access remains unverified.
- The PC voice status still reports `configured: false` for ElevenLabs. Its current UI lists installed Male and Female device voices and the Austrian German Cinematic Deep, Warm Conversational, and Raspy Gravelly designs. Those custom voices cannot be generated or selected until the key is saved in the PC app, a design is generated, and one sample is saved. A key entered in the Android app is stored separately.
- Android `lintDebug` completed successfully. Its report contains 93 findings, including API compatibility and deprecation notices; the task reported no build failure.
- Fresh recheck after this entry: `/api/tags` still returns both Qwen models and `/api/ps` returns an empty model list, so the PC is not holding a model in memory. `adb devices -l` and `adb mdns services` return no handset. Desktop Commander lists its only registered device as offline (last seen 201 hours ago). PC ElevenLabs still reports `configured: false`; no API key was read or sent.

## 24 October 2026: Windows Aura and local Qwen recovery

- The Windows web app at `http://127.0.0.1:3005/` was not listening. Restarted the existing Next.js dev server; the page reloads with its styling, the Settings panel opens, and the local chat UI is available.
- Standard Ollama on port 11434 was reachable but returned no models. The existing local store contains `qwen3:1.7b` and `qwen3:4b-q4_K_M`. Started the repository's separate Ollama helper on port 11435 using that store, bound to this PC's current private Wi-Fi address `192.168.8.18`.
- Aura's model list now reports both models online. The selected `qwen3:4b-q4_K_M` passed Aura's `AURA_LOCAL_OK` model probe and a chat through the Windows app returned `AURA_WINDOWS_OK`. This machine is CPU-only (Intel i7-4500U); the 4B model loads on CPU and may be slow.
- The Windows Firewall rule still points at the previous PC address `192.168.8.16/32`, not the current `192.168.8.18`. Phone access is not verified; update the narrow Private/LocalSubnet TCP 11435 rule after user approval/UAC. Android ADB pairing remains unavailable in this session.
- PC ElevenLabs status is still `configured: false`. The UI offers Male/Female device voice groups plus Male Austrian German Cinematic Deep, Warm Conversational, and Raspy Gravelly designs. The Austrian designs need the ElevenLabs key saved in the Windows app and a generated sample saved before they are usable voices. No key was read or transmitted.

## 24 October 2026: current Windows Ollama address and Android migration

- The live Ollama helper is bound to `192.168.8.18:11435`; a direct request with proxy bypass lists `qwen3:1.7b` and `qwen3:4b-q4_K_M`. Aura's PC API also reports the helper online and returns both models. Windows Firewall now has an enabled Private/LocalSubnet inbound rule limited to TCP 11435 and local address `192.168.8.18`.
- Android's built-in PC URL was still `192.168.8.16:11435`, so a fresh install and recovery from the prior shipped default could target the wrong PC address. Updated the Android default to `192.168.8.18:11435` and migrate the previous `.16` default for both current and saved LAN settings.
- Targeted tests passed: `T1000SettingsDefaultsTest` (8), `LocalOllamaSettingsUpdateTest` (3), and `OllamaPhysicalDeviceAddressRecoveryPolicyTest` (3), all with 0 failures or errors. `:app:assembleDebug` succeeded. APK SHA-256: `2881EAFAB702F255DE3B903EC3F1EEC4BB7AFB1A12E817E93512E83080F4C2EC`.
- ADB discovery advertises the phone at `192.168.8.17:43735`, but the endpoint refused `adb connect` before and after restarting the ADB server; `adb devices -l` remains empty. The APK was built but not installed or verified on the handset.
- This shell's HTTP proxy points to a dead local proxy, so direct PowerShell HTTP requests are misleading. `curl --noproxy "*"` reaches the PC helper successfully. The PC web chat previously returned `WIN_AURA_OK`; hands-free in the Codex embedded browser currently reports a Chrome speech-service timeout. PC ElevenLabs remains unconfigured; no key was read or transmitted.

## 24 October 2026: Android pairing now refreshes the local-model host

- After the phone successfully tests and saves its Windows Desktop Agent pairing, Android now updates its Ollama URL to that same private PC address when the current URL is the shipped/default or previously paired host. A custom Ollama endpoint is preserved; public addresses are rejected.
- Pairing credentials are saved only after the PC pairing test succeeds. If the Ollama address changes, Settings immediately re-tests the new local endpoint and refreshes the model list.
- Focused tests passed: `OllamaSettingsDiscoveryPolicyTest` (32), `T1000SettingsDefaultsTest` (8), `LocalOllamaSettingsUpdateTest` (3), and `OllamaPhysicalDeviceAddressRecoveryPolicyTest` (3): 46 tests, 0 failures/errors/skips. `:app:assembleDebug` succeeded.
- Debug APK: `android/app/build/outputs/apk/debug/app-debug.apk`, 105,655,859 bytes, SHA-256 `14E21226CAA0042FFDFF293FC70AE7075AFF13B55872F565314F8D29CC2BBF7E`.
- ADB still lists no attached handset. Wireless discovery advertises `192.168.8.17:43735`, but `adb connect` is actively refused, so the APK has not been installed and this pairing flow remains unverified on the phone.

## 24 October 2026: verify successful and rejected PC pairing end to end

- Added Settings integration coverage for PC pairing: a successful PC check saves the connection and token, moves the local Ollama URL to the paired PC, and verifies/discovers models at that URL. A rejected pairing saves neither credentials nor a new Ollama URL.
- The new success test caught a duplicate `setBaseUrl` call. Removed the redundant write; the normal Ollama connection check now persists the paired URL once.
- `SettingsCoreIntegrationTest`: 4 tests passed, 0 failures/errors/skips. `:app:assembleDebug` succeeded.
- Updated debug APK: `android/app/build/outputs/apk/debug/app-debug.apk`, 105,655,638 bytes, SHA-256 `1A3DBF6DC908FC05AD817FA03236A89E80438892EBDA42E666BC24F059F318BA`.
- `adb devices -l` still lists no handset, so app installation and the live PC-pairing flow remain unverified on hardware.

## 24 October 2026: recover Android speech on empty platform transcripts

- Android's platform recognizer could report a successful result with an empty alternatives list. The hands-free command capture previously treated that as a completed turn and did not try the bundled English recognizer. It now retries that case once with Aura's bundled Vosk model; non-English sessions and already-offline attempts do not loop.
- Added policy coverage for empty results, existing transcripts, non-English locales, and already-started offline recognition.
- Focused speech regression suites passed: 32 tests across offline fallback, recognition timeout, recognition error messages, backend selection, and transcript merging; 0 failures/errors/skips. `:app:assembleDebug` succeeded.
- Updated debug APK: `android/app/build/outputs/apk/debug/app-debug.apk`, 105,655,638 bytes, SHA-256 `168CA8D89BBE5FA5AAA64E08332B11B25C1D0BE000AC5BE405504C57BA8B5867`.
- ADB still lists no attached phone; live microphone behavior remains unverified on device.

## 24 October 2026: full Android regression after voice and pairing fixes

- Ran the full `:app:testDebugUnitTest` suite and `:app:assembleDebug`: 618 tests across 153 suites, 0 failures/errors/skips; build successful.
- Current debug APK: `android/app/build/outputs/apk/debug/app-debug.apk`, 105,655,638 bytes, SHA-256 `168CA8D89BBE5FA5AAA64E08332B11B25C1D0BE000AC5BE405504C57BA8B5867`.
- ADB still lists no connected handset. Wireless discovery advertises `192.168.8.17:43735`; live install and microphone verification remain outstanding.

## 24 October 2026: Windows Aura health check

- The Windows web app at `http://127.0.0.1:3005/` is listening and returns HTTP 200. Aura's local Ollama endpoint on port 11435 reports `serverOnline: true` and lists `qwen3:1.7b` and `qwen3:4b-q4_K_M`.
- The active web-app UI shows hands-free enabled but reports that Chrome's speech service timed out. This is a browser speech-recognition failure; it is separate from Ollama and its chat endpoint. The browser-control tool could not verify the external Chrome URL to open a direct Chrome tab, so hands-free in regular Chrome/Edge remains unverified.
- The PC's ElevenLabs config endpoint reports `configured: false`. The Austrian custom voice cannot load or speak on Windows until a key is saved in Aura on that PC; Android's key store is separate.
- Android `:app:lintDebug` completed successfully. Lint report: 0 errors, 92 warnings.

## 24 October 2026: Android handset reachability recheck

- `adb devices -l` lists no handset. Wireless discovery advertises `192.168.8.17:43735`, but `adb connect 192.168.8.17:43735` is actively refused (Windows socket error 10061). The current APK therefore cannot be installed or exercised on the phone from this session.
- Android permits the app's required local HTTP traffic, and the PC Ollama helper is online at `192.168.8.18:11435`; Aura's model-list API returns both installed Qwen models. This verifies the PC side only, not the handset route or its saved model selection.
- Source review confirms Android's voice picker groups installed/saved options under Male and Female and includes the Austrian German styles. The phone's saved key, actual available TTS voices, and spoken playback remain unverified without an attached handset.
- Focused regression run passed 70 tests across 9 suites (local/cloud provider routing, paired-PC model discovery, ElevenLabs auto-load and voice selection, native-voice fallback, offline transcript fallback, wake matching, and barge-in): 0 failures, errors, or skips. Gradle reported `BUILD SUCCESSFUL` in 24 seconds.
- Inspected the built APK with Android build-tools: the bundled `vosk-model-small-en-us-0.15` acoustic model and Vosk native libraries for ARM64, ARMv7, x86, and x86_64 are packaged. The compiled manifest includes `RECORD_AUDIO`, `FOREGROUND_SERVICE_MICROPHONE`, and declares `WakeWordService` as a microphone foreground service. Packaging is verified; live microphone permission, audio capture, and wake response still require the handset.

## 24 October 2026: Windows companion microphone recovery

- The live Windows page at `http://127.0.0.1:3005/` returned HTTP 200 and, after loading, reported `Ollama ready` with `qwen3:4b-q4_K_M` selected. `/api/ollama/models?port=11435` returned both `qwen3:1.7b` and `qwen3:4b-q4_K_M` with `serverOnline: true`; the local model endpoint is reachable from this PC.
- The live page showed the browser speech service timeout. Traced hands-free input to the browser Web Speech recognition service; added an explicit Settings action to prepare the browser's English on-device speech pack, select local recognition, and return to browser speech if needed. This only works where the browser exposes the on-device recognition API and pack.
- PC ElevenLabs endpoint still reports `configured: false`, so the custom Austrian voices are not available on this PC yet. A key saved in Android is stored separately.
- Verification: `pnpm typecheck` passed; optimized Next production build completed with exit code 0 in a separate output directory; the live page loaded the updated bundle containing the offline speech control. No microphone permission or actual voice capture was exercised in the embedded browser, so on-device listening still needs its one-time setup and runtime confirmation.

## 25 October 2026: Ollama alternate-port empty-model recovery

- Fixed Android Settings fallback when its chosen local Ollama port refuses the connection but the other supported port answers. Aura now saves the reachable alternate even if its model list is empty and shows the Model Location/restart guidance instead of leaving the original timeout visible. An empty alternate does not replace a current route that is already responding.
- Focused regression suites passed: `SettingsCoreIntegrationTest` (5), `OllamaLocalPortFallbackPolicyTest` (3), and `OllamaSettingsDiscoveryPolicyTest` (33); 41 tests total, 0 failures/errors/skips. `:app:assembleDebug` succeeded.
- Updated debug APK: `android/app/build/outputs/apk/debug/app-debug.apk`, 105,655,664 bytes, SHA-256 `094164BC75800F25DF7E0D0BBA5946B95DC76B9499C065A4113758806D8D7772`.
- The PC check found Ollama on `192.168.8.18:11434`, but its API returned an empty model list while local manifests exist under `C:\Users\shawn\.ollama\models`; this suggests the running service is using a different model store. Port `11435` was not accepting connections. No Ollama process was started or stopped. ADB still refuses the phone connection, so live phone installation and model selection remain unverified.

## 25 October 2026: accept barge-in while a voice task is finishing

- Fixed a hands-free turn-taking gap: once Aura finished speaking a segment, it could ignore the user's next command while the same voice task was still verifying or recording its result. Stable, non-echo speech can now enter the existing barge-in path during an active conversation turn; quiet standby and idle processing do not start interruption capture.
- `WakeWordBargeInPolicyTest`: 12 tests, 0 failures/errors/skips. `:app:assembleDebug` succeeded.
- Updated debug APK: `android/app/build/outputs/apk/debug/app-debug.apk`, 105,921,205 bytes, SHA-256 `B89B066DE5B27853A47B800C07AB9D97DDDB54ADAA37919CEF13EA6C68DB0D31`.
- Wireless debugging currently advertises the Honor at `192.168.8.17:43505`, but ADB connection is actively refused and `adb devices -l` is empty. The APK therefore remains uninstalled on the phone and real microphone/echo behavior is still unverified.

## 25 October 2026: clarify unreachable Ollama guidance

- Replaced Android's `Can't reach Ollama` suggestion to run `ollama serve` with LAN-address/port checks and a warning that “address already in use” means a server is already running, so a second instance should not be launched.
- `OllamaErrorMessageTest`: 1 test, 0 failures/errors/skips. `:app:assembleDebug` succeeded.
- Updated debug APK: `android/app/build/outputs/apk/debug/app-debug.apk`, 105,921,205 bytes, SHA-256 `C8F142A3CCB21CEE2F960170EE4695C6BA77E3655A7E2744A1201A3AFE17BE4C`.
- Current PC check shows the existing Ollama process predates this turn, but no local listener is accepting connections on ports 11434 or 11435. The `ollama list` diagnostic unexpectedly attempted CLI auto-start and timed out on Ollama log-file access errors; it created no new process and no model request/download was made. No server was manually started or stopped.
- ADB still sees the phone's mDNS advertisement at `192.168.8.17:43505`, but connection is refused; live handset checks remain open.

## 25 October 2026: full Android regression after voice and Ollama fixes

- Ran `:app:testDebugUnitTest` after the barge-in and Ollama error-guidance changes: 633 tests across 155 suites, 0 failures/errors/skips; `BUILD SUCCESSFUL`.
- The verified debug APK remains `android/app/build/outputs/apk/debug/app-debug.apk`, 105,921,205 bytes, SHA-256 `C8F142A3CCB21CEE2F960170EE4695C6BA77E3655A7E2744A1201A3AFE17BE4C`.
- Current phone discovery still advertises `192.168.8.17:43505` but refuses ADB. The PC has no Ollama listener on 11434 or 11435, so phone microphone behavior and live local-model chat remain unverified.

## 25 October 2026: guide recovery when Ollama cannot see a downloaded model

- `OllamaError.ModelNotFound` now says the selected model is unavailable from the current server, asks the user to refresh Aura's model list, directs users with existing model files to Ollama's Model Location setting, and offers Aura Settings for a genuinely missing download. It no longer tells users to issue `ollama pull` from a second command line.
- `OllamaErrorMessageTest`: 2 tests, 0 failures/errors/skips. `:app:assembleDebug` succeeded.
- Latest debug APK: `android/app/build/outputs/apk/debug/app-debug.apk`, 105,921,205 bytes, SHA-256 `1E70DD2B7F82282DB516CFD0511DB1B6437B7C5E362A58B77A2EAC67185C9FA3`.
- ADB retry to the currently advertised endpoint `192.168.8.17:43505` was refused again. No Ollama process or model was started.

## 25 October 2026: clarify restart guidance for an empty Ollama model list

- Updated the empty-model-list message to say to restart the existing Ollama server after changing its Model Location, avoiding wording that could sound like starting a duplicate instance. Missing-model and unreachable-server messages now use consistent guidance.
- `OllamaSettingsDiscoveryPolicyTest` (33 tests) and `OllamaErrorMessageTest` (2 tests) passed: 35 total, 0 failures/errors/skips. `:app:assembleDebug` succeeded.
- Latest debug APK: `android/app/build/outputs/apk/debug/app-debug.apk`, 106,230,466 bytes, SHA-256 `B7DB81C62664FA7B5D94B24A3D9CD73BD5265E5954B170AB313F74A97AC27FCD`.
- ADB still advertises the phone at `192.168.8.17:43505` but refuses the connection; live phone checks remain open.
# 27 October 2026: make the Android chat microphone visible

- Replaced the small icon-only chat microphone control with a labeled `Speak`/`Stop` button so the standard push-to-talk entry point is easier to find.
- `:app:assembleDebug` succeeded. APK: `android/app/build/outputs/apk/debug/app-debug.apk`, 105,933,937 bytes, SHA-256 `167E360F186B06EAFEF8B5718BC77157ED8F2FD98B223B68585F80D3112692CA`.
- Installed the APK on the connected Honor CRT-NX1 (`com.aura.ai.debug`) and verified the installed `base.apk` SHA-256 matches the local build.
- The phone is currently on its lock screen, so the chat UI and microphone transcription could not be confirmed on-device. Next live check: unlock the phone, open Aura, confirm `Speak` is visible, tap it, and verify recognized text appears.
- Device diagnostics: `RECORD_AUDIO` is granted, system locale is `en-ZA`, and Android reports Google speech-recognition services installed. No new recognition callback appears in the device logs since the update because Aura has not been opened and exercised while unlocked.
- Initially mistook the phone's `com.aura.oobe.honor` package for an older Aura app. Inspection of its installed APK shows its label is `AppSelector`; it is not T1000 Aura. The debug launcher label was subsequently returned to the app's normal `Aura AI` name.
- Rebuilt and reinstalled that corrected `Aura AI` debug package. APK: 106,496,372 bytes, SHA-256 `AA8C7ABC8FC895C57C9A07B0BE17B74CF0992D9E95BC643D69CF9F81DE5EDB2A`; installed `base.apk` hash matches. This label-only revert does not change the 678-test result or the empty-transcript feedback already built into the APK.
- `:app:lintDebug` completed successfully with no errors or fatal findings. It reported 92 warnings, primarily dependency/update suggestions and unused resources. Audited the two JavaScript-enabled WebViews: both disable file/content access and mixed content; the app builder also blocks network loads, while the browser permits HTTPS navigation only.
- Added a visible chat banner when speech recognition finishes with an empty transcript, instead of silently dropping the turn. `ChatViewModelTest.emptySpeechRecognitionResultShowsActionableFeedback` passed; `:app:assembleDebug` succeeded. Reinstalled the APK on the Honor and verified installed `base.apk` SHA-256 `8EB81E65DE405ECB675D507CC41E34A05AA894DB1C501332A1905D7F12D12C19` matches the local build. An unlocked live speech capture is still required to prove transcription works end-to-end.
- Full Android unit suite after the voice feedback change: 678 tests across 161 suites, 0 failures, 0 errors, 0 skipped. A fresh device check still reports the screen asleep at the lockscreen, so end-to-end microphone capture cannot be performed remotely until the phone is unlocked.

## 27 October 2026: read-only local Ollama availability check

- Direct HTTP checks (with proxy bypassed) to `127.0.0.1:11434` and `192.168.8.18:11434` both returned HTTP 200 with `{"models":[]}`. Port `11435` is not listening. PID 11624 (`ollama.exe`, started 26 October 2026) owns port 11434.
- The current `OLLAMA_MODELS` environment setting points to `C:\Users\shawn\.ollama\models`, where manifests and all referenced blobs for `qwen3:1.7b` and `qwen3:4b-q4_K_M` are present. The live server still reports zero models, so Android model selection cannot succeed until the running Ollama instance sees that model store. No Ollama process was started, stopped, or reconfigured; no model was loaded.

## 27 October 2026: Android chat microphone visibility

- Live Honor CRT-NX1 screenshot showed the mic was not missing from the layout code: an unbounded Ollama setup diagnostic occupied most of the chat screen and pushed the composer below the viewport.
- Updated `ChatScreen` to clamp provider notices to four lines and temporary banners to three lines, with the complete diagnostic available in a scrollable Details dialog. The chat composer remains in the normal bottom position.
- `:app:assembleDebug --offline --console=plain` succeeded (3 tasks executed, 39 up to date). Installed the APK on the connected Honor. Local APK and installed `base.apk` SHA-256 both equal `D0AF55417415ABB956E967FE1D5A4A6E384AF385A2E901358B77AC537EFCFD6B`.
- A post-install handset screenshot visibly shows the green mic and `Speak` control at the bottom. This verifies UI visibility only; actual speech capture and answer playback remain unverified. The phone currently reports `no model connected`, and hands-free is off, so end-to-end spoken answers still need model connectivity and a live capture check.

## 27 October 2026: repair Ollama model directory and local CLI host

- Ollama's local settings database showed the selected model `qwen3:1.7b`, but its model directory was incorrectly set to `C:\Users\shawn\.qwen`. That folder contains Qwen app settings; the complete Ollama model manifests and blobs are under `C:\Users\shawn\.ollama\models`.
- Updated only the Ollama `settings.models` value to the existing Ollama model folder and restarted its app. The API now lists `qwen3:1.7b` and `qwen3:4b-q4_K_M` at both `127.0.0.1:11434` and the PC LAN address `192.168.8.18:11434`; the phone had previously been reaching that LAN endpoint.
- The user-level `OLLAMA_HOST` also pointed at the old PC address `192.168.8.16`, making terminal `ollama list` time out. Changed it to `127.0.0.1:11434`; `ollama list` now returns both models. The Ollama app's `expose` setting keeps its service bound to `0.0.0.0:11434` for LAN access.
- Targeted local inference check: `qwen3:1.7b` answered `10` to “What is 5 plus 5?” with `keep_alive=0`; `/api/ps` confirmed zero models remained loaded afterward.
- The phone was relaunched after the Ollama repair, but it went back to sleep and wireless ADB disconnected before a refreshed Aura status could be captured. The server, model discovery, and PC inference are verified; Aura's refreshed phone status and live speech capture/reply still require the phone to be awake and unlocked.

## 27 October 2026: make the Agent voice entry point unmistakable

- Added a full-width `Tap to speak to Aura` button immediately below the Android chat header. It requests microphone permission when needed and changes to `Stop listening` or `Stop speaking` while those actions are active. The original composer control and hands-free toggle remain available.
- `:app:assembleDebug --offline --console=plain` succeeded. APK: `android/app/build/outputs/apk/debug/app-debug.apk`, SHA-256 `0E79DDC070C0091426E7A4ED28FEADAE2E84ED932D948A841BBFBC87A6028D94`.
- Installed the APK successfully on the Honor CRT-NX1 (`com.aura.ai.debug`); Android reports `lastUpdateTime=2026-10-27 21:49:27`.
- The phone returned to its lock screen immediately after install. The app UI button and a live microphone-to-answer turn still require an unlocked-phone check. The previously passing 678 unit tests do not exercise real handset capture, audio focus, or spoken model replies.
- Follow-up handset check: wireless ADB reconnected after the user unlocked the Honor. Android UI hierarchy confirms `Tap to speak to Aura` is visible, `Hands-free ON` is selected, and the voice status is `Ready quietly. Say “Yo, yo, yo.”`; `WakeWordService` is running as a microphone foreground service. A stale `Hands-free is starting...` banner is also still visible after the service reaches ready and should be cleared. A live spoken request has been requested and is not yet verified.

## 27 October 2026: keep hands-free requests alive while the model is thinking

- The last captured failed voice turn had already accepted the command and played the 10-character acknowledgement, but ended about 21.5 seconds later with no answer. That rules out a missing wake phrase or microphone permission for that attempt; the voice turn stopped after capture.
- Narrowed barge-in eligibility to final answer playback or confirmation of a paused answer. Background speech while Qwen is generating, or while Aura plays the non-final “I'm on it” acknowledgement, can no longer cancel the model request. Genuine interruption during the final spoken answer remains enabled.
- Unexpected voice-turn cancellations now log lifecycle/interruption state without logging transcript content, and surface an actionable status in Aura. The service now marks itself destroyed before cancelling child work to avoid reporting normal teardown as a failed answer.
- `WakeWordBargeInPolicyTest` passed and `:app:assembleDebug` succeeded. Latest APK: `android/app/build/outputs/apk/debug/app-debug.apk`, SHA-256 `2551C18ED4EFFDB15FBE04F113AA2973C412B6B4EFD61C8ACCCAA218EC70599B`.
- Installed the APK on the Honor CRT-NX1 (`com.aura.ai.debug`); Android reports `lastUpdateTime=2026-10-27 22:50:50`. After the phone was unlocked and Aura brought to the foreground, the screen showed `PC model · qwen3:1.7b`, `Hands-free ON`, and `Ready quietly. Say “Yo, yo, yo.”`; Android reports the microphone foreground service active. No voice turn after this installation has appeared in logs yet, so spoken model output remains unverified.

## 28 October 2026: improve offline wake phrase transcription tolerance

- The latest reported test produced no response or visible error. Before installing the new build, Android showed Aura's microphone recorder active and not silenced, but no wake-accepted event appeared; this places that attempt before Ollama and answer generation.
- Expanded the three-syllable `Yo, yo, yo` matcher to accept common offline recognizer renderings (`you`, `yoo`, `yoh`, `yeah`, `yeh`, `ya`, and `yah`), including a fully merged three-syllable token. It still requires three syllables. Added targeted regression coverage.
- `:app:testDebugUnitTest --tests com.aura.ai.voice.wake.OfflineWakePhraseTest :app:assembleDebug --offline` succeeded. APK size: 106,496,372 bytes. SHA-256: `C975B63A6F62FDD597FC5C5FFC3E9E95B3B9C3A8E384057EF8838E72FA5D405D`.
- Installed on the connected Honor CRT-NX1 (`com.aura.ai.debug`) and verified the pulled installed `base.apk` SHA-256 matches the local APK. Android blocked Aura's microphone foreground service from restarting after installation while the app was backgrounded/phone locked, as required by its foreground-microphone rules. The user must unlock and open Aura once; hands-free wake detection on this new build still needs that live test.

## 28 October 2026: allow cold local Qwen voice startup

- Increased the local voice-provider fallback window from 30 to 90 seconds. A direct `qwen3:1.7b` request on this PC took 48.3 seconds on a cold start (42.9 seconds loading the model), so the old cap could cancel a voice request before its first answer. Hands-free requests already keep the local model warm for ten minutes after it answers.
- Restored the PC Ollama server as a hidden background process bound to `0.0.0.0:11434` for phone/LAN access. The PC API returned both installed models (`qwen3:1.7b`, `qwen3:4b-q4_K_M`) on loopback and LAN; a bounded, unload-after-response local test returned `10`. The requested `qwen3.5:9b` manifest is not present in the Ollama model store.
- `ProviderChatRouterTest`: 7 tests, 0 failures/errors/skips. `:app:assembleDebug` succeeded. APK: `android/app/build/outputs/apk/debug/app-debug.apk`, 106,496,372 bytes, SHA-256 `D77771E477F9FE66F0FED15415DD07DBD7C9B05285B9986198C59A321DF82E4A`.
- The handset still has the prior APK (`C975B63A6F62FDD597FC5C5FFC3E9E95B3B9C3A8E384057EF8838E72FA5D405D`). Wireless ADB currently advertises `192.168.8.17:33521` but refuses connections, so the new APK is not installed and a live phone voice turn is not yet verified.

## 28 October 2026: current learning and phone-control scope

- The inspected `LearningEngine` records task outcomes, updates skill success metrics, promotes verified procedures to reusable skills, and keeps failed revisions inactive for review. It does not edit Aura's source code or update model weights.
- The Android agent has a limited set of public-API actions: flashlight/media volume, app launch, device status and risk-signal review, plus phone-call/SMS actions when their Android permissions are enabled. Email/SMS compose tools open the user's app for review; the phone-call and SMS send tools require explicit instructions and permissions. It cannot change every Android setting, silently control arbitrary apps, or inspect everything on the device.
- The Windows desktop client exposes listing apps/windows, opening an app, focusing a window and inspecting window metadata. It does not click controls, type into apps, read arbitrary field contents, or run terminal commands. The full Windows helper connection still needs an end-to-end check.
- Aura has a scheduled research/knowledge layer and a Windows desktop-agent client in source. Their complete end-to-end behavior and the phone-to-PC route have not been verified in this handset session.

## 28 October 2026: remove the local-model cold-start timeout and retain learning provenance

- Raised the voice-mode local Ollama fallback attempt limit to 90 seconds. A cold `qwen3:1.7b` request on this PC took 48.3 seconds before returning its short answer, so the previous 30-second cutoff could end the request before the model answered. This permits a slow first response; it does not make cold model loading faster.
- `MemoryRepository.remember()` now stores the memory source and category in the existing JSON metadata field. No Room schema change was needed. The focused voice-router tests passed (7/7), and the focused memory repository tests passed (4/4).
- `:app:assembleDebug` succeeded. Current APK: `android/app/build/outputs/apk/debug/app-debug.apk`, 106,496,372 bytes, SHA-256 `FB4DEDCDC9DA9C9CB5257E6D6E4576C9008005760B893905B585FE7D8CAF87E5`.
- This APK is not installed on the phone. Wireless ADB advertises `192.168.8.17:33521`, but a fresh connection was actively refused; no live hands-free or TTS result is claimed for this build.
- Learning remains bounded to recorded task outcomes, skill metrics, reusable procedures and memory. The new source field improves provenance; it does not update model weights or authorize independent code deployment. The Android agent also has the limited phone actions listed in the scope audit above; it is not yet a general-purpose device-control agent.

## 28 October 2026: verify PC Ollama route and clarify Android port fallback

- The repository's proxy-bypassing `start_phone_ollama.ps1 -CheckOnly` reports Ollama 0.40.11 reachable at `http://192.168.8.18:11434`, with `qwen3:1.7b` and `qwen3:4b-q4_K_M`. A plain PowerShell request to that private IP used the configured system proxy and was not a valid LAN check; no firewall or server settings were changed.
- Android already retries the alternate supported local Ollama port (11434/11435) and remembers the endpoint that serves the selected model. Updated Settings text to explain that behavior and distinguish the standard server from Aura's paired-PC helper.
- `OllamaLocalPortFallbackPolicyTest` (3), `OllamaRepositoryChatLanFallbackTest` (9), and `OllamaSettingsDiscoveryPolicyTest` (36) passed: 48 tests, 0 failures/errors. `:app:assembleDebug` succeeded. Current APK: `android/app/build/outputs/apk/debug/app-debug.apk`, 106,496,372 bytes, SHA-256 `3CC8901CD5DF189DBC4B293FBF35AC8C1E1ED384DA5777AF5E42DCC28A22C30F`.
- ADB currently discovers the phone's wireless-debug service at `192.168.8.17:33521`, but the phone refuses the connection. This build is not installed, and phone-to-PC model access is not verified from the handset.

## 28 October 2026: voice response and hands-free status pass

- Added a local, deterministic arithmetic route before model selection. Short prompts such as “Yo, yo, yo, what is five plus five?” now return immediately, avoiding a cold local-model wait for simple calculations.
- `set_hands_free_mode` now waits up to 20 seconds for the shared voice state to reach a usable state and reports a startup error or an unconfirmed timeout instead of treating Android's service-start request as proof that the listener is ready. The planner now names this tool and the bounded Windows desktop actions explicitly.
- Corrected a stale test that still expected a 30-second local voice fallback after the code was raised to 90 seconds. The focused run passed 43 tests; `:app:assembleDebug` succeeded.
- APK: `android/app/build/outputs/apk/debug/app-debug.apk`, 106,496,372 bytes, SHA-256 `DEB7DEE08C89DE326F6C43C6F7CC91A6A0F974ADC33E1CF36591DE052D87F0E4`.
- ADB currently lists no connected or discovered device, so this APK is not installed and live microphone/TTS playback is not verified. The arithmetic route and readiness policy are unit-tested; those tests cannot prove phone microphone or speaker behavior.
- The existing learning system still learns from saved memories, verified task outcomes, skill metrics and reusable procedures; it does not retrain the model or rewrite/deploy its own source. Android and Windows control remain limited to the implemented, permissioned actions described above, not unrestricted access to every device feature.

## 28 October 2026: recover from an unexpected hands-free turn cancellation

- Closed the silent cancellation path after the short spoken acknowledgement. An unrequested cancellation now preserves a final answer if one already arrived, or persists and speaks the partial answer with an incomplete notice; if no answer arrived it speaks a clear retry message. Confirmed user interruption, an explicit deferred stop, and service destruction keep their existing behavior.
- Added four focused cancellation-policy tests. The focused run passed 19 tests total across cancellation recovery, final-speech recovery, interruption persistence, arithmetic/time shortcuts, and hands-free start/stop policy. `:app:assembleDebug` succeeded in 23m23s.
- Installed APK on the reconnected Honor phone; the pulled installed `base.apk` SHA-256 matches the build: `D74C5C60B9E4E9E3E5F4FF05496245099ABA95AF7381888003FCCE11F004F900`. A screenshot confirms Aura is open, `Hands-free ON`, and `Ready quietly`; an actual spoken request on this build is still pending.
- Started `ollama pull qwen3.5:4b` against the existing Ollama service. It is downloading the official Qwen 3.5 4B tag (about 3.3–4.0 GB total); at the latest check, the first 675 MB layer was about 2% complete at roughly 450 KB/s. The model is not installed yet.

## 28 October 2026: PC voice shortcut and preview recovery

- Added the same local arithmetic shortcut to the PC web chat. When hands-free is active, its result is sent through the selected TTS voice without waiting for Ollama or a cloud provider.
- PC hands-free activation now waits for the browser's `onstart` event before saying it is on. A failed or timed-out microphone start is reported as not ready.
- `pnpm typecheck` passed; a runtime check of the exact spoken arithmetic prompt returned `10`. The existing preview process had exited; restarting Next.js initially hit a restricted child-process spawn error, then succeeded with the approved local process start. `http://127.0.0.1:3005/` now returns HTTP 200.
- This verifies that the web page is being served and the code type-checks. It does not verify live browser microphone capture or speaker playback; no hardware voice test was performed in this turn.

## 28 October 2026: finish a hands-free shutdown without cutting off the current answer

- Fixed the Android `set_hands_free_mode(false)` action so that, when Aura is processing or speaking, it turns the setting off and lets the active reply finish before stopping its microphone service. In quiet standby or ordinary listening it stops immediately. The speech queue does not start another listener during the deferred reply.
- Targeted Android checks passed: 43 tests across voice acknowledgement, command routing, arithmetic/time shortcuts, provider fallback, hands-free startup/stop policy and direct agent routing. `:app:assembleDebug` succeeded.
- Current debug APK: `android/app/build/outputs/apk/debug/app-debug.apk`, 106,496,372 bytes, SHA-256 `D084A6E3DE22AD43220ED2E8810F417CFC6E88BDEC7732A0D34CE7FB03F75233`.
- ADB has no connected or discoverable phone right now, so this APK is not installed and this build does not prove that the handset's TTS completes. The report “I'm on it” followed by silence remains an unresolved live-device symptom; code now retries a missing final spoken answer once, but must be verified on the phone to identify whether the remaining cause is recognition, provider completion or Android TTS.
- Learning remains bounded to saved user memories, verified task outcomes, skill metrics and reusable procedures. Device actions remain limited to the explicit Android and Windows integrations already listed above; this build does not grant Aura unrestricted access to every hardware control or allow it to rewrite/deploy its own code.

## 28 October 2026: latest arithmetic and device checks

- Added regression coverage for the exact spoken contraction `what's five plus five`, including the voice-orchestrator route. The two targeted suites passed: 28 tests total, 0 failures/errors/skips.
- `:app:assembleDebug` completed successfully and reported all tasks up to date. The current APK on disk and pulled phone `base.apk` both hash to `D74C5C60B9E4E9E3E5F4FF05496245099ABA95AF7381888003FCCE11F004F900`. This differs from the earlier `D084...` note above; the current file and installed package are the authoritative observed state.
- The phone's `WakeWordService` was not active during the latest check. Android had a quiet “Resume hands-free listening” notification; the phone was unlocked but TubeMate was foregrounded. A live voice check after reopening Aura remains pending.
- The older saved “Can't reach Ollama” test turn is dated before the current APK installation, so it does not establish the result of the latest voice attempt. The PC currently serves Ollama on `192.168.8.18:11434`; the LAN `/api/tags` request lists `qwen3:1.7b` and `qwen3:4b-q4_K_M`, and the phone can open the TCP port.
- `ollama pull qwen3.5:4b` is still active. At the latest poll it had moved from the first layer to the 2.6 GB weights layer (about 10 MB transferred at approximately 426 KB/s). It is not installed yet.

## 28 October 2026: prefer speech alternatives that match deterministic commands

- The phone's saved voice transcript showed the arithmetic phrase misrecognized as `what's fabulous five`, which was handled as a general question. Updated final transcript selection to prefer any Android speech alternative that matches Aura's deterministic local clock or arithmetic route, even if the live partial better matches a different alternative. Added a regression test for selecting `what's five plus five` over `what's fabulous five`.
- `:app:assembleDebug` succeeded. Debug APK: `android/app/build/outputs/apk/debug/app-debug.apk`, 106,496,372 bytes, SHA-256 `60A45599960302E977AE6B55B007FEF83601EED2DF7FED414E2D4D4FE62E566A`. Installed on the connected Honor CRT-NX1 at 2026-10-28 11:53:39.
- The focused unit-test task compiled the main app but could not compile the project's full unit-test source set because unrelated existing tests reference missing symbols (`readCapped`, `WAKE_WORD_ENABLED_KEY`, `buildVideoRequestPayload`, and `normalizePublicImageUrl`). Therefore the new regression test has not run. Android stopped the mic foreground service after the update; the user needs to reopen Aura and resume hands-free for one live check.
- `qwen3.5:4b` pull remains active. Latest observed progress: 755 MB / 2.6 GB for the current weights layer (29%, about 351 KB/s, estimated 1h29m remaining). It is not installed yet.

## 28 October 2026: shorten slow hands-free provider fallback

- The phone's saved turns from 11:57–12:02 show a misrecognized arithmetic request (`what he's five plus five`) followed by a 107-second wait. These turns predate the 12:07 APK install and do not verify the repaired transcript path.
- Fixed the hands-free timeout chain: when a hosted backup is configured, the local Ollama voice attempt now gets at most 30 seconds, and each hosted voice attempt at most 30 seconds. Non-voice timeouts are unchanged; a local-only route still honors the user's configured timeout.
- The guarded speech repair for `what he's five plus five` normalizes it only when the resulting phrase parses as arithmetic. Ordinary phrases such as `what he's talking about` remain unchanged. The existing final-alternative selector continues to prefer a recognized arithmetic/time command when Android supplies it.
- `ProviderChatRouterTest`: 7 passed, 0 failed. `:app:assembleDebug --offline`: succeeded. APK SHA-256: `C7D63B536305C6AD9EA274C1C8DEF54812B767CC2FA30FBE92A6CE9C812D63FC`.
- Installed and verified on the connected Honor CRT-NX1 at 12:29:48. The first post-install screenshot showed Hands-free ON but the microphone listener stopped, and a stale connection error for Ollama at `192.168.8.18:11435` (consistent with the user having stopped Ollama). A later UI dump showed ChatGPT in the foreground, so Aura's listener was not restarted and no post-install spoken result is claimed.
- Next live check: close ChatGPT Voice, open Aura, tap Resume if shown, then say `Yo, yo, yo, what is 5 plus 5?` once. Confirm both that the transcript reads correctly and whether the answer arrives sooner. If no cloud backup is configured, Aura will continue to honor the local-only timeout rather than silently switch providers.
- After installation, the installed `base.apk` hash matched the built APK exactly. The handset is currently showing ChatGPT in the foreground, so I did not take the microphone from it or restart Aura's listener.
- Current PC Ollama check: the server responds on standard port 11434 and lists `qwen3:1.7b` and `qwen3:4b-q4_K_M`; `qwen3.5:4b` is not installed. A phone-side TCP probe can reach PC port 11434 but not Aura's alternate 11435 port. The earlier 11435 error therefore does not prove that the standard Ollama route is down; the app's fallback should use 11434 when that host is reachable.
- Follow-up targeted tests passed: `SimpleArithmeticCommandRouterTest` 3/3 and `HandsFreeTranscriptMergerTest` 13/13. Together with `ProviderChatRouterTest` 7/7, all 23 focused voice-routing/transcription assertions pass. No additional APK was needed after this run; the installed APK hash still matches the successful build.
- Rechecked phone-to-PC local Ollama fallback coverage: `OllamaRepositoryChatLanFallbackTest` 9/9 and `OllamaLocalPortFallbackPolicyTest` 3/3 passed. This covers chat recovery and alternate-port selection in code; live model discovery from Aura Settings still needs an on-device check.

## 28 October 2026: cap slow local voice turns and protect final transcripts

- Local-only hands-free model calls now stop at 60 seconds instead of inheriting the 120-second text-chat timeout. When automatic fallback is available, the local attempt remains capped at 30 seconds and hosted retries at 30 seconds each. Ordinary text chat behavior is unchanged.
- Android 13+ speech requests now carry a short optional bias list for Aura-specific terms. Android recognizer implementations may ignore this hint.
- Hands-free transcript assembly now uses Android's selected final transcript as-is unless it is an exact shorter prefix of the live hypothesis. This avoids adding inaccurate preview words to a corrected final result.
- Full Android unit suite passed: 696 tests, 0 failures/errors/skips. `:app:assembleDebug --offline` succeeded. The updated APK was installed and opened on the Honor CRT-NX1; the installed APK hash matches build `D0F971350B1B51504FD00D2A0D55F659DF44079387EBC5D22E5CCC08F5C68813`.
- The five-minute live conversation and phone-side ASR accuracy are still unverified. No claim is made that Android's speech recognizer will always transcribe correctly.

## 28 October 2026: make polite web-search requests deterministic

- Expanded the direct search route to recognize “Can/could/would you please search/look up/find the web/internet/online for/about …” and strip trailing question punctuation from the query. This keeps a common voiced action out of the small-model planner.
- Added `politeVoiceStyleWebSearchRunsThroughTheDirectRoute`; all 26 tests in `AgentOrchestratorDirectRouteTest` passed. The full Android unit suite passed: 697 tests, 0 failures/errors/skips.
- `:app:assembleDebug --offline` succeeded. Latest APK SHA-256: `0C6E5CD738F23626FFC05EEE6DF0BCF9D508EDC8A02E0E5612962000B37AA474`. The handset is no longer visible to ADB, so the latest build is not installed and this turn did not perform a live phone check.

## 28 October 2026: measure voice-turn latency

- Added privacy-safe logs for speech-capture duration and time to the first streamed or direct answer. Logs record transcript length only, not the spoken words.
- `:app:testDebugUnitTest :app:assembleDebug --offline` succeeded: 697 tests passed, 0 failures/errors. Latest APK SHA-256: `99D482A63CD92E7D856EDCE654D7AC1DBF3457BAB4553E9476D2A49C43249281`.
- On the previously installed APK, the user confirmed “Yo, yo, yo, what is 5 plus 5?” appeared correctly in the transcript. The spoken result and elapsed time remain unconfirmed. Wireless ADB advertised `192.168.8.17:33521` but refused the connection, so the new diagnostics build could not be installed this turn.

## 28 October 2026: bound slow hands-free speech playback

- Hands-free answer chunks now pass a 15-second timeout to ElevenLabs synthesis and playback; a stalled custom voice falls back to the phone's speech engine. Chat and preview timeouts are unchanged.
- A clean rerun of `:app:testDebugUnitTest --rerun-tasks` passed all 697 tests; `:app:assembleDebug --offline` succeeded. Latest APK SHA-256: `CC4B53D76FCF08B6153164D46DE1920250E964DD6EFC2355BE1BE9D30E32E446`.
- The user reports a later off-app test produced “I'm on it” after about 3–4 seconds, then an unclear follow-up around 15–20 seconds later. The exact transcript is unavailable. The latest APK is not installed because wireless ADB at `192.168.8.17:33521` refused connection.

## 28 October 2026: route common spoken-number homophones locally

- The deterministic arithmetic route now recognizes common number homophones only when the utterance also matches an arithmetic expression. This helps the speech recognizer's ranked alternatives bypass the LLM for a simple calculation.
- All 3 `SimpleArithmeticCommandRouterTest` tests pass; the debug APK builds. Latest APK SHA-256: `F71F7D478F0908143A3F48AFD35A6ACEA22B7CB0F34A9725ED46609D607FBB65`.
- The full 697-test suite passed before this localized arithmetic change; the latest code was checked with the targeted arithmetic suite. Live phone validation is pending because ADB currently sees no device.

## 29 October 2026: prefer accurate alternatives for the first wake request

- The saved Agent screen on the Honor showed an arithmetic request transcribed as “was fabulous far,” then a generic clarification. This verifies a real ASR failure on that saved turn.
- `WakePhraseSession` now receives a preference callback and selects a ranked candidate that matches deterministic clock or arithmetic routing. Quiet standby still requires a recognized wake phrase. Added tests for both wake-plus-request and request-after-wake alternatives.
- Focused tests: 18 passed (12 wake-session, 3 wake-detector, 3 arithmetic); debug APK built successfully.
- Installed the exact new APK on the Honor CRT-NX1 and pulled its `base.apk`; both SHA-256 hashes are `4F2B4F24A06DD9B68403D647D58B4958C699989CE2738C8A7C836CEDD04683D`. MainActivity is resumed and Android reports the hands-free service with action `RESUME`.
- Device-side speech acceptance remains pending. The inspected screenshot showed a saved prior transcript, not a new test performed after this APK install.


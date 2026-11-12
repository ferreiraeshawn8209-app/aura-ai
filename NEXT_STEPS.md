## Current PC provider-key follow-up — 2026-11-05

- The provider-key resolver now has focused automated coverage: server configured → authoritative/clear stale copies; otherwise tab session → legacy browser value. `node --test app/simple-arithmetic.test.mjs` passes 8/8, web typecheck passes, and isolated Next.js 16 Webpack build emits 20 routes. Still exercise those storage transitions manually with dummy keys in a browser profile; automated pure-policy tests do not verify browser storage APIs or a live provider request.
- Android test/assemble tasks succeeded but were up-to-date; retained XML reports show 733 tests passing. No Android source changed in this continuation. Honor is still disconnected, no APK was installed, and device voice/WhatsApp/provider acceptance is pending.

1. Manually verify the changed key precedence in localhost Aura Settings using non-production dummy keys: server-configured key beats and clears stale browser copies; otherwise sessionStorage wins over legacy localStorage.
2. Verify hosted settings remain tab-session-only and that provider requests continue through the same-origin proxy.
3. Android and device priorities remain listed below: reconnect Honor, obtain approval for the exact current APK before install, then test wake/listen/interruption/voice/Ollama and WhatsApp. Phone remains disconnected today.

## Current continuation priorities — 2026-11-05

1. When the Honor reconnects, first verify installed package/signing compatibility and back up app data before any explicitly approved install. Candidate APK is `android/app/build/outputs/apk/debug/app-debug.apk`, SHA-256 `05B3ACF5C8681B0752F81B2E0EE684932F634F28E4CB805F422ECB4C53100DFC`; do not install until reconnect and authorization for that exact build.
2. Run wake/listen/transcript/multi-turn/interruption/voice tests on device. Fresh Android JVM run now passes 733 tests, but does not prove microphone or audio behavior.
3. For the Windows companion, configure keys in Settings on `localhost` to save them in the ignored local settings file. The change is not encrypted. Hosted copies keep entered keys only in the active browser tab. Verify real provider calls only when the owner has configured valid keys; this continuation used dummy values only.
4. Verify local Ollama and cloud failover/recovery with explicit permission to start/use Ollama; it was intentionally left stopped. Verify WhatsApp launch and draft review on the Honor; do not send messages without the user's confirmation.
   The current Android default uses the Aura helper at `192.168.8.18:11435`, with tested source fallback to standard Ollama `192.168.8.18:11434` if the selected model is listed there. When testing, inspect which port succeeds and persist that result.
5. Preserve the existing APK and user data; the new candidate was rebuilt and signature-verified, but no installation occurred.
6. Repository metadata is still missing in the active root; establish the correct Git source/branch/remote before commits. No Git operations were performed against the separate integration checkout or backup.

## PC production packaging — 2026-11-05

- Isolated Webpack production build passed (18 routes); root typecheck passed. Loopback smoke check on `127.0.0.1:3009` returned HTTP 200 for Aura's home page, and that server was stopped. No desktop control action or live voice interaction was tested.
- Prior Android build/tests remain green (733 tests), but no phone is connected; defer all handset acceptance and installation until the Honor reconnects and the specific build is approved.
## Additional verified PC check — 2026-11-05

- Root Windows companion `pnpm.cmd typecheck` passes after excluding the independent archived `Aura-Voice-Subsystem-review` workspace from root `tsconfig.json`; the archive itself was not modified. No live Windows mic/session or desktop-action acceptance was run in this continuation.
## Next actions — original Aura Android app (2026-11-05)

1. Wait for the Honor phone to reconnect; do not install anything while it is absent. Before an explicitly approved installation, verify installed package/signing compatibility and back up app data.
2. On the phone, test `Yo, yo, yo` → transcript → answer across several turns, interruption, and continued listening. Check the selected Austrian voice and confirm Aura does not switch voices when ElevenLabs fails.
3. With the user's local-model preference and the PC server available, verify the phone can reach the saved Ollama URL/model; then test configured cloud failover and local recovery. Automated router tests passed, but no live request was made in this run.
4. Verify WhatsApp open and exact draft preparation for a uniquely matched saved contact and a supplied number. Confirm the user sees the draft and must tap Send; test ambiguous contact refusal.
5. Current build/tests: 733 JVM tests passed; debug APK built and signed. APK SHA-256 `852669F4B9181F8F45EB51B83CA070A179268104F680994C79AF44E1CD5C53B1`. Device acceptance remains pending.
6. Repository setup must be repaired before any commit: this workspace has no Git metadata/history/remote, and the separate `aura-ai-integration` checkout is not this source tree. Do not initialize a repo or copy changes to that other app to bypass the blocker.
# Aura / T1000 next steps

## Current verified state (2026-11-04)

- Android JVM tests: 721 passed, 0 failed/errors/skipped. Web `pnpm.cmd typecheck`: passed. Windows-control policy tests: 12/12 passed; browser wake-to-local-arithmetic tests: 2/2 passed. Preview: `http://127.0.0.1:3008/` returns HTTP 200 on this PC; Settings opens.
- Honor CRT-NX1 is connected over wireless ADB; Aura's hands-free service is running and has mic permission, but Android silences Aura while ChatGPT Voice is recording on the same phone. Close ChatGPT Voice on the Honor, wait for Aura's “Ready quietly” notification, then run one short phrase and trace the resulting route/TTS logs. No fresh spoken phone test was performed during this audit.
- The exact arithmetic route is already implemented and unit-tested. Do not add another voice framework or alter the audio pipeline until a real turn identifies the failing stage.
- Web arithmetic now handles common recognized number homophones such as “fine” for “five” after a valid operator matches. This improves short commands but does not solve general ASR accuracy; verify it in a real mic session.
- No new APK was created or installed; an exact-hash approval is needed before installing any new self-modified build.
- Current review artifact already present at `android/app/build/outputs/apk/debug/app-debug.apk` (105,746,780 bytes; SHA-256 `56AEB682028300405201C334AE96AF94D70BFBC91EC4E9C0E10C4EA58925BA24`). Gradle assembly verified it was up to date. Install only after approval for this exact hash.

## Current blockers to voice acceptance

1. PC: In the already-open Aura Settings → ElevenLabs setup panel, Shawn needs to paste the API key directly into “ElevenLabs API key for this PC” and save it. Do not send the key in chat. Then load saved voices, create the cinematic deep Austrian male samples, preview one, and press “Save & select.” Generation spends ElevenLabs credits only when requested. The phone key is separate.
2. Phone: the Honor CRT-NX1 is visible over wireless ADB, with Aura version 1.0.0 installed and microphone permission granted. The latest full Android JVM suite passes 721/721. Current local APK SHA-256 is `56AEB682028300405201C334AE96AF94D70BFBC91EC4E9C0E10C4EA58925BA24`; it does not match a recorded approved hash, so do not install it until this exact binary is approved.
3. On Android, check its own ElevenLabs key and selected voice in Aura Settings. A voice-design preset alone does not activate the Austrian accent; generate, preview, save, and select an actual voice there too if needed.
4. The matching PC and Android voice-design prompts now request a subtle metallic/futuristic edge while preserving natural speech. After selecting/generating the voice, preview it and adjust the design if ElevenLabs does not deliver a clearly Austrian accent or if the robotic tint is too strong.
5. Port 3008 now enumerates visible windows, resolves duplicate UWP host/app entries, inspects controls, reads visible text through the bounded raw UIA tree, and opens Notepad using its registered executable Start-menu ID. Ten focused Windows-agent tests pass in-process and `pnpm.cmd typecheck` passes. Calculator inspection returned 33 controls and visible display text. `type_into_field` still needs a safe, disposable field in the actual interactive desktop for end-to-end verification; the computer-use runtime currently fails to initialize and the shell-created test window was outside that desktop session. It must confirm exact readback and leave the field unsubmitted.

## Candidate review and immediate phone setup

1. The Honor is connected, and the exact candidate hash is recorded above. The diagnostics candidate is not installed yet; approval for that hash is pending.
2. After approval, install this exact candidate and run one mic-exclusive test. Say “Yo, yo, yo, what is five plus five?” once; verify whether Vosk received speech, recognized the phrase, took the fast route, answered 10, and completed playback. The new logs do not include spoken transcript content.
3. For the device test, close phone voice-input/call apps first; Android has previously silenced Aura while another app held the microphone.
4. PC app pairing status was last `phonePaired:false`; wireless ADB alone does not pair Aura to the PC web app. Recheck pairing after the phone reconnects.

## PC browser voice

- The browser echo filter change is implemented and passes five focused tests plus TypeScript checking. Updated preview: `http://127.0.0.1:3005/` (isolated dev build, HTTP 200). Refresh the PC web app, enable hands-free, ask one short question, then interrupt a longer spoken answer to confirm both echo suppression and barge-in. Browser automation is denied page access by a saved origin permission, so this acceptance test remains manual unless the user grants the origin.

## Windows agent action verification

- Seven isolated policy tests pass for scoped filename search/open command parsing, safe path containment, and HTTP(S) website URL validation. The default Node worker-isolated run failed with `spawn EPERM`; rerunning in-process passed all 7.
- Verified on the live PC: Notepad launched through Aura; Desktop-scoped filename search found this project's `PROJECT_STATUS.md` and correctly marked the result partial at the 4,000-entry crawl cap. After fixing the PowerShell launcher, `open_file` visibly opened this project's `requirements.txt` in Notepad and returned `verified:true`. Still required: live website launch, visible-window read via the current route, and safe `type_into_field` end-to-end verification.

## PC history acceptance

- Verified from the open app: a saved chat can be searched by its answer text (“10”), then reopened with the question and answer restored. The source now normalizes spelled-out and compound number words for search; its tests pass, but the old 3008 page still shows old behavior.
- Still required: verify the saved chat survives a browser refresh and verify Copy message without discarding the user's existing clipboard contents.
- Live preview check is pending: browser page inspection at 3005 is blocked by its saved origin permission. Do not use another browser, port, or raw browser interface to bypass that setting. The user can change the permission or inspect the preview manually.

## Local model connection

- Current PC Aura status endpoint reports Ollama online on port 11434 and lists two models. This is a read-only availability check; no inference was started. Do not start Ollama or run inference without renewed user authorization because they previously stopped it to reduce PC load.
- Android has code and unit coverage for correcting `0.0.0.0` and emulator-only `10.0.2.2` URLs, but the disconnected phone prevents checking which endpoint the installed app currently has saved. After reconnecting, verify Aura Settings → Local Ollama and test the PC LAN endpoint.

## Web build and preview

- The history-search source passes its focused tests and `pnpm.cmd typecheck`. The isolated production build is not yet verified: Turbopack hit an access-denied temp-directory scan; Webpack failed with `spawn EPERM` even with the inline worker option. The open 3008 instance remains old; the 3005 preview is behind a saved browser-origin block.

## Remaining project work

6. Verify five-minute continuous conversation, interruption/barge-in, follow-up context, and screen-off behavior on Honor; record recognition, first-answer, and playback timings.
7. Verify PC browser hands-free and interruption in standalone Chrome/Edge. Preview `http://127.0.0.1:3008/` returned HTTP 200, but browser microphone acceptance remains untested.
8. Verify PC chat history survives refresh and can be searched/reopened/copied. Memory and history are browser-local today; cross-device sync remains unimplemented.
9. PC app API currently lists two models via its standard Ollama route (`serverOnline:true`). The phone helper route on 11435 was previously offline; verify after pairing. Do not run inference or start Ollama without user approval because the user stopped it to reduce PC load.
10. Verify permissioned desktop tools (open a validated URL, read visible non-editable text from a named window) and Android actions (launch app, contact/call flows) with non-destructive, user-approved actions.
11. Assess the selected voice and ElevenLabs integration. The original deep masculine Austrian-accented voice is not yet verified on both platforms.
12. Preserve the Git setup limitation: this checkout has no usable project history/remote, so do not create a branch, merge, or push until it is linked to the intended repository.

## Latest automated verification

- Latest `:app:testDebugUnitTest --offline`: 720 tests passed, 0 failures/errors/skips. The Gradle task completed successfully; the count was verified from 166 JUnit XML result files.
- `pnpm.cmd typecheck`: passed.
- `:app:assembleDebug --offline`: succeeded for the current diagnostics candidate (hash above). It is not installed on the phone pending approval for the exact hash.
- These checks do not replace the pending physical-device voice test.
- Phone-to-PC Ollama tunnel is now active and lists `qwen3:1.7b` and `qwen3:4b-q4_K_M` over a loopback-only bridge; no inference was run. The phone still needs “Use ADB tunnel” enabled and “Connect & test” tapped in Aura Settings.
# Immediate: activate the Austrian voice

1. Save the ElevenLabs key in Aura on the PC itself (Settings → Voice → Set up Austrian deep male voices). The live PC config currently returns `configured:false`; the phone has separate key storage.
2. Once PC config reports configured, load voices or generate the cinematic deep options, preview a sample, and save/select the chosen voice.
3. Verify an actual spoken PC reply before calling the Austrian accent active. Repeat voice setup and playback verification separately on Android.
- Live follow-up: Aura's wake service and microphone recorder are active on the Honor, even with Chrome foreground; Android reports the input is not silenced and Acoustic Echo Canceler is attached. No command utterance is logged. A single user utterance is required to correlate wake detection, ASR transcript, fast-route decision, model answer, and TTS completion.
- Latest PC check: Aura is reachable on port 3008 and Ollama is online with two models (status-only; no inference). Do not start or query the model until the user chooses to use local inference; the Austrian TTS setup on PC still needs its own saved ElevenLabs key.
- Voice creation is implemented against the current official ElevenLabs Voice Design endpoints. Once the PC key is saved, generate and audition the three samples; ElevenLabs documents one credit charge based on preview-text length for the three previews, and says generated quality can vary. Select only after listening for the pronounced Austrian accent and subtle robotic tint.
- The fast-arithmetic handoff now has a focused passing Android integration test (3 cases). If the live phone still falls through to Qwen, the remaining diagnostic is the actual ASR transcript and `fastLocalRoute` log from that turn; the unit test cannot identify the live recognizer output.
- A new debug candidate adds privacy-preserving Vosk-stage logs (speech-hypothesis received; final alternatives count; wake-phrase match flag). Build succeeded; SHA-256 `DBF4BB1396F63995FD97119CD81F129E93C742370463EFDD25C14C2AB115F3F6`. It is not installed. Get approval for this exact build, then install and run one hands-free phrase to identify whether Vosk receives speech and recognizes the wake phrase.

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

## Restore phone before more device acceptance

- Aura is currently absent from the Honor following Gradle instrumentation cleanup on 2026-10-30. Search for the exact previously approved APK hash `4E8DB16492B338812EDD4CCD2987EA9E3278A449F13DE58C5080F652C97E2411`; do not install the different diagnostic APK (`DBF4BB1396F63995FD97119CD81F129E93C742370463EFDD25C14C2AB115F3F6`) without the user's explicit approval.

## Next: install and verify Option 3 build

- Ask user approval for the current APK hash `56AEB682028300405201C334AE96AF94D70BFBC91EC4E9C0E10C4EA58925BA24`, then install only that build. Older approvals apply to other APKs.
- On Android, restore/paste the ElevenLabs key if needed; in Settings tap **Save & select Austrian voice · Option 3**. Verify the app reports success, then play a voice preview and confirm the audible voice before calling Austrian playback complete.
- Keep PC voice configuration separate: it needs its own ElevenLabs key and its own save/select/preview check.
- On PC/web, save the ElevenLabs key in Aura Settings, then use the new **Save & select Austrian voice · Option 3** button and play **Preview selected ElevenLabs voice**.
- Do not use additional ElevenLabs voice-design generation unless the user explicitly authorizes credit usage.

## PC Option 3 voice setup

- The PC web Settings panel now includes **Save & select Austrian voice · Option 3**. Open `http://127.0.0.1:3008/`, open Settings, enter and save the PC's ElevenLabs key if it is not already configured, select the ElevenLabs provider, then click the Option 3 button and play the selected-voice preview.
- The current page request returned HTTP 200, but the user-facing settings action and audible voice have not yet been accepted/verified in the PC browser.
- On Honor, install only after approval for SHA-256 `56AEB682028300405201C334AE96AF94D70BFBC91EC4E9C0E10C4EA58925BA24`; then select Option 3 with the phone's key and audition it.

## Phone voice blocker: Android microphone permission

- The connected Honor is currently on Aura's app-details screen. Tap **Permissions → Microphone → Allow while using the app** (wording may vary on MagicOS), then report when done. Current `RECORD_AUDIO` is denied and app-op is ignored, so Aura cannot hear any wake phrase until this is changed.
- After the permission is granted, request approval for the new Option 3 APK hash already listed above before installing it. Then resume hands-free and test one request while checking voice-turn logs.

## 2026-10-30 follow-up: Aura foreground with mic denied

- Rechecked Honor: microphone permission remains `granted=false` and `RECORD_AUDIO` app-op remains `ignore`.
- Brought the existing Aura debug app to the foreground (`com.aura.ai.debug/com.aura.ai.MainActivity`). No build, permission, app-op, or install changes were made. The next action must be the owner's tap through Android's microphone permission UI.

## Current PC preview blocker

- Resolved for the current preview: port 3008 now serves the production build, which renders with styling and opens Settings in the existing embedded browser tab.
- The Option 3 button is disabled until the PC has its own ElevenLabs key saved. Option 3 is saved in the connected ElevenLabs voice library, but neither PC nor phone playback is verified. The current Android APK (`56AEB682028300405201C334AE96AF94D70BFBC91EC4E9C0E10C4EA58925BA24`) is not installed; obtain explicit approval for this exact build before deployment.

## Option 3 voice library state

- Option 3 has now been saved successfully to the connected ElevenLabs library as **Aura Austrian Male — Option 3** (`TqK0pPhqb2Kaoa1VWUMI`). No new preview was generated.
- Continue with Aura's own setup: save the PC ElevenLabs key in the now-working Settings panel, then select/preview the saved voice. On Android, install the current Option 3 APK only after its hash is explicitly approved; then select/preview the voice using the phone's own ElevenLabs key. Verify audible Austrian accent before claiming voice work complete.

## Voice Option 3
1. User saves the ElevenLabs API key in Aura Settings on the PC; do not send the key in chat.
2. Then load saved voices and press “Save & select Austrian voice · Option 3”. Confirm the UI reports Option 3 selected and test actual spoken playback.
3. Save the key separately in the Android app, install only the exact APK after approval, then select Option 3 and perform a phone playback check.

## Hands-free voice regression
1. Install the exact latest APK only after its current hash is approved (candidate SHA-256 is recorded in PROJECT_STATUS.md).
2. On Honor, grant Aura's microphone permission in Android Settings; do not grant it over ADB.
3. Reproduce once with “Yo, yo, yo, what is five plus five?” and record the visible transcript, spoken output, and service logs. The deterministic local route should answer “10” without the delayed filler acknowledgement.
4. Re-test Option 3 after entering the ElevenLabs key separately in Aura on PC and phone.

## Windows control follow-up
- The isolated production build and direct Windows API/UI Automation tests now pass. Verify the model-driven OpenRouter tool loop with a benign app action and a two-turn confirmation for a consequential control.
- Check the same non-sensitive action through the paired Honor route after pairing; keep the pairing token private and report the action outcome only from Windows UI Automation results.

## Desktop agent deployment and remaining verification
- The isolated production build and direct Windows API/UI Automation checks passed; its port 3009 preview has been stopped. Port 3008 remains on its prior build.
- The new build is not deployed to port 3008. The project instructions require approval before deploying self-modifications; get approval for the isolated build before replacing the regular preview.
- Verify the model-driven OpenRouter tool loop with a benign app action and a two-turn confirmation for a consequential control. Then pair Android and verify the same non-sensitive action through its bearer-authenticated PC route.
# Next verified actions — 2026-11-04

1. With the phone microphone free, run one short hands-free acceptance test and inspect the captured transcript, final answer, and TTS completion. Do not test while ChatGPT Voice is holding Android's microphone.
2. After unlocking the phone, use Aura Settings → Model → **Test selected model reply** once to verify the in-app local inference action itself; the direct phone-to-PC `/api/chat` route already returned a correct response.
3. Re-run the Android and web test suites after substantive code changes, then update this file and `VOICE_TESTS.md` with separate automated and real-device results.
4. The phone is configured for PC-local `qwen3:1.7b` at `192.168.8.18:11434`, and phone-originated inference returned `AURA_LOCAL_OK`. Unlock the Honor, close any other app using its microphone, then test Aura's in-app voice path end to end.
5. Test browser barge-in in Chrome/Edge with a live mic: start a long spoken response, interrupt with a new command, confirm TTS stops before the utterance ends, the old answer does not resume, and the new final transcript is handled with context.
6. The PC browser is now listening. Say “Yo, yo, yo, what is 5 plus 5?” once to verify the live transcript and audible `10`, then test barge-in during a longer answer. The typed UI route already rendered `10`, but did not verify sound or wake detection.
# Immediate voice follow-up (2026-11-04)

1. Re-run the focused Android `WakeWordSpeechPolicyTest` and the full JVM suite with the profile Gradle cache. Diagnose why `:app:compileDebugKotlin` stalls even when KSP is skipped; do not use the incomplete workspace cache.
2. Rebuild only after tests complete, then perform the already-authorized device install/test workflow if a reviewable APK is produced.
3. Repeat a mic-exclusive “Yo, yo, yo, what is 5 plus 5?” test on the Honor and a spoken wake/answer test in the PC browser. Record transcripts, spoken output, and timings separately.


## PC transcript follow-up — 2026-11-05

1. `pnpm typecheck` and the isolated production build passed; keep the existing PC preview untouched until the user approves deploying this change.
2. With Aura visible on the PC, say “Yo, yo, yo, what is 5 plus 5?” once. Verify the recognized user words appear in the chat before judging the answer; record the exact transcript and spoken result.
3. Navigate away and return; confirm the turn is still in the active chat and saved history. The page-hidden flush is implemented but still needs runtime verification.
4. If the visible words are wrong, capture the exact transcript to isolate ASR. If they are correct but missing from the chat, investigate the message-render path separately.


## Android voice follow-up — 2026-11-05

1. Diagnose why the focused Gradle test spends several minutes in `:app:compileDebugKotlin`; inspect compiler/Gradle daemon diagnostics before another attempt and keep resource use bounded.
2. After the focused test completes, rebuild only if needed and get approval for the exact APK before installation.
3. Perform a fresh Honor speech test only when the user is ready and competing apps are not holding the microphone; record whether Aura detects the wake phrase, captures a command, produces a response, and saves the transcript.


### Android build follow-up

1. The focused wake-policy logic now passes 11/11 in an isolated JVM harness. Diagnose the full app's slow `:app:compileDebugKotlin` task before retrying the Android Gradle suite; limit memory/CPU use.
2. After full app compilation/test succeeds, build an APK only if needed and obtain approval for its exact hash before installing it.
3. Run a fresh Honor spoken acceptance test when the mic is available; record captured command and spoken result without logging transcript contents in diagnostic logs.


### Android live-turn diagnosis

1. After the full Android compile issue is understood and an approved build is available, run one short mic-exclusive command on the Honor.
2. Compare status-only timestamps for accepted command, first answer token, final answer persisted, and TTS playback completion. Do not log or expose spoken content.
3. If command capture is wrong, fix recognition/turn merging; if capture is correct but first token is slow, tune provider/model settings; if final text exists but playback fails, fix the speaker path.


## PC preview deployment gate — 2026-11-05

1. The existing PC link is restored at `http://127.0.0.1:3008/`, serving the October 30 production build.
2. Wait for the user's explicit approval before rebuilding/replacing the preview with current source containing transcript flush and wake-alternative selection changes.
3. After approval, build into an isolated output, serve on loopback, verify HTTP 200, then point the preview to that build and run a visible live transcript test.


## Next PC voice check — 2026-11-05

- Reload `http://127.0.0.1:3008/` so the browser loads the newly built app, then try one wake phrase plus a short request.
- Check whether the recognized words appear in the transcript, what response text Aura displays, and whether the spoken response matches. If the transcript is absent, inspect browser recognition events and UI state before changing the AI provider or voice path.
- Keep phone voice acceptance separate; no new Android APK was built or installed in this web update.

## Transcript persistence change awaiting preview approval — 2026-11-05

- Current source and isolated production build include immediate saving of each recognized hands-free user request. Build output is `.next-aura-transcript-save-20261105`.
- Port 3008 remains on the previous approved build. Ask whether to replace that preview with this tested persistence change; then have the user refresh and perform one live voice turn to verify visible and saved transcript behavior.
# Immediate Android handoff — 2026-11-05

1. Reconnect and unlock the Honor over wireless debugging. Before install, identify the installed `com.aura.ai.debug` signer and make a backup of accessible app data; compare its signer with the new APK. Do not uninstall or clear data.
2. Obtain explicit approval for this exact APK before installing: SHA-256 `48F5B30EFC65E0374920FBD52A7208ADF1553ECD3B68DB13424ED3522E5529A9`, package `com.aura.ai.debug`, version `1.0.0`.
3. With ChatGPT/other microphone sessions closed by the user, test wake phrase, visible transcript, spoken arithmetic answer, a second turn, interruption, selected voice, Ollama Qwen, app launch, and SMS composer. Record observed results separately from automated tests.
4. If signer or data backup cannot be verified, stop before installation and report the exact blocker. Do not change voice settings or package identity.
## PC voice echo guard follow-up — 2026-11-06

1. Use the isolated preview at `http://127.0.0.1:3010/` to test one hands-free multi-turn interaction and speak over Aura while it is talking. Check that it stops, captures the new transcript, and does not mistake its own final audio for a command.
2. Record exact PC microphone/transcript/TTS outcomes in `VOICE_TESTS.md`. Keep `:3008` unchanged unless separately approved.
3. Continue backend/key security, local Ollama/cloud recovery, voice consistency, and agent tool verification. Run Android tests/device checks on the integration branch independently once the Honor reconnects.
4. Root source has no verified Git checkout/remote. Do not create a repository or commit to the user's home directory; record this constraint until the correct source checkout is available.

## Android cloud-first follow-up — 2026-11-06

1. On the integration branch, test cloud-only chat with owner-configured provider key, then cloud-first/local fallback and recovery with live providers.
2. When the Honor reconnects, verify package/signature and accessible app-data backup before installation; then run real-device voice, interruption, Ollama, cloud, and WhatsApp draft checks.
3. Do not merge into `main`, install on the disconnected phone, or stage `device-backups/`.

## Continue Android work — 2026-11-06

1. Use `aura-ai-integration`, branch `integration/aura-voice-consolidation`, for source changes. Voice code/tests and records are committed as `6e2a221`; keep backups excluded.
2. Keep the new APK uninstalled. After Honor reconnects, verify package/version/signer and back up existing data before seeking approval to install this exact APK; test repeated voice turns and interruption.
3. Verify real cloud-first/local Ollama fallback and recovery, plus WhatsApp draft flow. These were not live-tested in the current automated build.

## Wake-to-chat microphone handoff — 2026-11-06

1. The handoff fix passes automated checks, but its APK remains uninstalled. When Honor reconnects, verify package/signature and back up existing data before requesting approval for this exact build.
2. Test wake-triggered versus ordinary launch, repeated wake/listen cycles, transcript accuracy, spoken replies, and interruption on device.
3. Validate live local/cloud fallback and WhatsApp draft behavior separately; automated tests are not provider or device acceptance.

## Wake-to-chat microphone handoff — 2026-11-06

1. The Activity handoff fix passes the automated suite and builds a signed APK, but it remains uninstalled. When the Honor reconnects, verify package/signature and back up existing data before requesting approval for this exact build.
2. Test wake-triggered versus normal app start, repeated wake/listen cycles, transcript accuracy, spoken answers, and interruption on device.
3. Validate live cloud/local fallback and WhatsApp draft behavior separately; automated coverage is not live-service acceptance.

## Wake recognizer follow-up — 2026-11-06

The stale-callback guard and its unit/build evidence are published on `integration/aura-voice-consolidation` (`1eb7027`, handover `86e2f72`). Keep the fresh APK uninstalled. When Honor reconnects, back up and verify identity before asking approval; then exercise repeated wake/restart behavior, full voice turns and interruption. Live backend and WhatsApp checks remain separate pending steps.

## Continue Android work — 2026-11-06

1. Use only `aura-ai-integration`, branch `integration/aura-voice-consolidation`, for source changes. Commit code and the in-branch handover together; the root workspace has no Git metadata.
2. Keep the new APK uninstalled. After Honor reconnects, verify package/version/signer and back up existing data before seeking approval to install this exact APK; test repeated voice turns and interruption.
3. Verify real cloud-first/local Ollama fallback and recovery, plus WhatsApp draft flow. These were not live-tested in the current automated build.

## Cross-platform worktree boundary — 2026-11-06

1. Continue code changes in `aura-ai-integration` on `integration/aura-voice-consolidation`; keep the phone disconnected and APK uninstalled until reconnection and exact-build approval.
2. Windows/web source exists here, but there is no `.git` in `T1000-main`; Git resolves to the whole `C:/Users/shawn` profile and an empty `master`. Do not edit/commit Windows source in that ambiguous checkout or create a new repository.
3. Resume Windows/web implementation once the correct versioned project checkout/remote is available. Keep current files, caches, local services, and user data intact meanwhile.

## Windows/web code checks — 2026-11-06

1. Existing TypeScript typecheck passed and current focused Windows desktop/wake/arithmetic tests passed 21/21; no source was changed during this validation.
2. Run a Windows production build and live PC voice/desktop-agent checks only from the correct version-controlled project checkout. `T1000-main` itself lacks `.git`; do not create a repository or use the parent user-profile repository.
3. Continue Android source work in the separate `aura-ai-integration` branch. Phone acceptance remains pending Honor reconnection.

## App Builder local-model device check — 2026-11-12

1. When the owner returns to Aura Builder, inspect the existing long Talk Producer generation state first; do not change its prompt.
2. The Builder has displayed local Ollama connected with `qwen3:4b-q4_K_M`. Confirm whether the current request completes or errors before starting another.
3. After preserving the existing prompt, run a short harmless sample if the owner is ready. Verify preview, a new `files/built_apps` file and export.
4. Do not change saved settings, firewall rules, expose Ollama, download models or use paid cloud inference while local is selected.
5. Full Android Builder generation remains unverified; PC direct inference and Android unit tests passed. Windows/web sidebar Builder is not implemented.

## Latest Android voice check — 2026-11-06

1. Android wake language fallback (`8756b1d`, publication `66d56a5`) is published; 74 app/voice tests pass and the debug APK is signed, but uninstalled.
2. On Honor reconnection, verify current app data backup and package/signer before approved install. Test offline `en-ZA` recognizer availability, system fallback, wake phrase, multi-turn speech, interruption and selected TTS voice.
3. Verify real cloud-first/Ollama fallback/recovery and WhatsApp intent on the actual connected device; mocks do not count as live acceptance.

## App identity correction — 2026-11-12

The original Aura and T1000 package identities were previously reversed in this session. This entry supersedes those statements.

- Honor metadata and installed APK labels: `com.aura.ai.debug` is “Aura AI” (the owner's original Terminator-skull app); `com.aura.ai` is “T1000.” Root `android/app` confirms `applicationId = com.aura.ai` with debug suffix `.debug` and label “Aura AI.”
- GitHub `ferreiraeshawn8209-app/aura-ai` branch `integration/aura-voice-consolidation` has no `android/app` directory. Its `app/build.gradle.kts` builds `com.aura.ai` and its UI strings label it T1000. That branch is not the original Aura target. Recent locale-fallback code on that branch applies only to T1000 and does not fix original Aura.
- Selected app: original Aura (`com.aura.ai.debug`). T1000 (`com.aura.ai`) is disabled for Android user 0. Aura is enabled and was launched. Neither app was uninstalled and neither data store was cleared. Backup of Aura private data: `aura-ai-integration/device-backups/com.aura.ai.debug-original-aura-before-isolation-20261112.tar`, 14,136,320 bytes, SHA-256 `5DA4C808F9AD33CC627461980161E7EB6ADF867D5B5B0136617B3171A1C7FF04`. Prior T1000 data and APK backups remain preserved.
- T1000 APK SHA `8402932206749EAC09C0EDA6F92268E4004F633C35D4189EF104F315D7FAC3BE` was installed in `com.aura.ai` after explicit exact-hash approval, then T1000 was disabled per owner request. It did not update Aura.
- The GitHub integration branch has source commits `10414666cc2473eaafdc7df8118be4becc1cb865`, `21e69a85b7f980d19c6d30d0929598a724a7ef64`, `3365106a11f87449307806f4fcf8473f97910ffb`, `49e5e272fdefee701591bf11f765594d84271ab1`; handover correction commits: `a9067f82e0c4f068560ae2979f79f31b5034a930`, `d8ad999fc8d6d9a1d51cd192b3a18eaed5e0f35a`, `8890d7832bfe1a39f44f5711f55d8ca6b05d19a9`, `66c89ef985b72be9d6ae3799a6c110e063a7d989`. These are T1000 branch changes only; `main` unchanged.
- Root `T1000-main` has no valid project Git checkout or remote (`git` resolves to the profile-level empty `master`). Per `AGENTS.md`, original Aura source under `android/app` was left unchanged. Before coding original Aura, restore/identify its proper Git checkout and remote; do not use the T1000 branch APK as an Aura update.
- Original Aura voice test is not yet verified. No claim is made that wake phrase, transcript, spoken answer, Ollama/cloud routing, or interruptions now work on original Aura.

## Original Aura source and voice follow-up — 2026-11-12

1. Preserve the current one-app phone state: original Aura `com.aura.ai.debug`; T1000 `com.aura.ai` removed after its data archive. Do not install T1000 builds as Aura.
2. Restore/provide the original Aura Git checkout and remote, or explicitly authorize direct changes to the unversioned `android/app` candidate despite the AGENTS.md no-Git preservation rule. That local candidate has the Aura debug package/signing certificate but T1000-named classes; lineage is not fully proven.
3. Before source changes, confirm original skull assets and read that checkout's AGENTS/handover/status. Keep updates package `com.aura.ai.debug` and use its signing compatibility evidence.
4. Then trace installed/built voice path: WakeWordService -> wake phrase capture -> transcript -> AgentOrchestrator/ChatRouter -> Speaker. Add diagnostic logs/tests around empty/failing model responses and competing speech capture; avoid repeating a premature acknowledgement as the final answer.
5. Current diagnostics: Honor microphone capture is allowed and active/unsilenced; phone reaches PC Ollama tags; standalone Qwen3 1.7B returns `10` with thinking disabled, cold load ~20s. These checks do not prove Aura's own transcript, inference, TTS, or interruption behavior.
6. After authorized changes, run focused/full automated tests, build and inspect exact package/signature/hash, request install approval for that exact APK, then test `Yo, yo, yo, what is five plus five?`, transcript, spoken `10`, follow-up turn, and interruption on Honor. Record every result in VOICE_TESTS.md and AI_HANDOVER.md.

## App Builder output-budget retest — 2026-11-12

1. The new local-only APK is installed: `com.aura.ai.debug`, SHA-256 `2C1EB3B15E6752DA95F1DD875AA68430AA7FEF1100B8DE70C12F54C672C97BFC`.
2. Before install, Aura private data was archived at `aura-ai-integration/device-backups/com.aura.ai.debug-pre-builder-budget-20261112.tar` (SHA-256 `65ADA2145770E6B02E9F437B919A963C4FA9417DFE598FB9F4115757E849D86C`). Database and three existing HTML app files remain present.
3. The Builder output now has a 3,072-token and 60,000-character cap. Focused tests passed 3/3 and debug APK assembly passed.
4. Do not replace the owner's long Talk Producer prompt. Its earlier attempt timed out after 381 seconds. Wait for owner to open Builder and choose whether to retry it; verify a new HTML file and preview if generated.
5. No generation/preview/export test after the new cap, no cloud call, and no voice check have been completed yet.
6. Code, tests and handover are on local branch `codex/aura-original`, commit `30b39d5`; no remote is configured, so do not push.

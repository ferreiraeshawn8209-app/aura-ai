# Aura / T1000 progress — 10 October 2026

Active implementation: C:\Users\shawn\Desktop\T1000-main

Review: AURAMAIN contains the older Aura Android foundation. The amalgamation folder contains architecture/specification documents and older Aura code. T1000-main contains the newer Android assistant, both Hey Aura and Hey T1000 wake phrases, configurable Ollama, durable memory, communications, DJ features and regression tests. Continue in T1000-main; preserve the other copies as references.

Changes:
- Added set_timer and create_calendar_reminder tools to the central Hilt tool registry.
- Added SET_ALARM permission for the Clock intent.
- Routed reminder/timer/calendar requests to the planner rather than the plain-chat shortcut.
- Added the phone's current date/time and timezone to planner prompts for relative reminder dates.
- Added duration/date/time regression tests, including South African UTC offset handling.
- Added connect_phone_ollama.ps1; verified against the Honor phone's wireless ADB identifier, including its embedded space.
- Updated app connection instructions for USB and wireless ADB reverse.

Validation: BUILD SUCCESSFUL for :app:testDebugUnitTest and :app:assembleDebug. All 106 tests across 37 suites passed, with zero failures/errors. The six new ReminderArguments tests passed. Hilt factories for both new tools were generated and compiled. The phone's Clock and Calendar handlers were resolved successfully. Compilation has existing deprecation/annotation warnings.

Build command (PowerShell):
$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug --no-daemon --no-configuration-cache --max-workers=1 '-Dorg.gradle.jvmargs=-Xmx1024m -Dfile.encoding=UTF-8' '-Pkotlin.compiler.execution.strategy=in-process' --console=plain

The first offline attempt lacked the cached Google sign-in dependency. The first online attempt was stopped due to memory pressure. The successful build used one worker and a 1 GB heap, and took 21 minutes.

APK: app\build\outputs\apk\debug\app-debug.apk (21,795,134 bytes). A copy is saved to C:\Users\shawn\Desktop\T1000-Aura-2026-10-10.apk.

Installation remains BLOCKED: adb install -r returned 'no devices/emulators found'. The wireless debugging connection dropped during the long build. adb devices and adb mdns services now list no phone. No new APK was installed. Unlock and reconnect the phone through USB debugging, or restore authorized wireless debugging, before retrying installation.

Ollama verification: local Ollama 0.40.2 answered; installed models are qwen3:1.7b and qwen3:4b-q4_K_M. The connection script successfully created adb reverse tcp:11434 tcp:11434 earlier in the session. Rerun it after the phone reconnects, then use http://127.0.0.1:11434 in the app and select local Qwen. Forwarding requires Android debugging to remain connected. Visible phone connection, voice and wake phrase behavior are not yet verified.

Reminder behavior: Clock timers and Calendar reminders open for user confirmation. These tools do not verify a running timer or a saved event/notification. They do not add background scheduling within Aura.

Rollback: backups\20261010-assistant-merge contains the previous APK and changed existing source files.

Version control: no project-level .git exists here. Do not use the inherited repository at the Windows user-profile root. No commit or push performed.

Next: reconnect the phone; install the validated APK with adb install -r; launch com.aura.ai.debug/com.aura.ai.MainActivity; configure and visibly test local Ollama; test both wake phrases, manual microphone, replies, timer drafts and calendar drafts. Remaining capability gaps still need review before calling the overall app complete.

## 10 October 2026 follow-up: phone connected; quiet voice and learning
- Installed the previously verified 21,795,134-byte APK successfully on the Honor via adb install -r; retained app data.
- Re-established ADB reverse for local Ollama 0.40.2; qwen3:1.7b and qwen3:4b-q4_K_M available.
- Visible phone UI initially used Ollama Cloud gemma4:cloud. Switched provider to local Ollama through Settings. URL/model selection and live chat still need checking.
- Shawn clarified the product should be one Aura AI integrating T1000 capabilities.
- Shawn requested persistent knowledge enrichment, online learning, and tested improvements to the app's own code. These are requirements, not a claim of sentience or autonomous model training.
- Mic activation tones were reported as constant and annoying. Stopped the existing app temporarily during the rebuild.
- Replaced WakeWordService's repeating Android SpeechRecognizer sessions with Vosk continuous offline recognition. Bundled vosk-model-small-en-us-0.15 (41,205,931-byte archive), added vosk-android 0.3.75 and JNA 5.18.1. Wake notifications silent/only-alert-once; microphone released during responses. Model errors stop the listener instead of repeating an audible platform fallback.
- Main label/chat/agent identity changed to Aura AI; internal package IDs remain compatible for updates.
- Ordinary chat now receives bounded saved memories (20 memories, 500 characters each).
- Explicit "remember that ..." teaching saves locally without requiring an AI model. Questions and "remember to ..." tasks do not become facts.
- Added conversation memory, teaching-command, and offline wake transcript tests.
- Debug build/tests in progress. Final source was adjusted during the build, so repeat the incremental verification command after it completes.
- Manual microphone still uses the platform recognizer for a single requested recording; the repeating wake-listener loop was the target of the tone fix.
- Existing LearningEngine records verified task procedures; LearnFromWebpageTool creates inactive cited skill drafts. Continuous research scheduling, model fine-tuning, and a working PC code-improvement sandbox are not implemented.
- Older Aura has Core task controls that depend on a separate authenticated backend. Do not transplant those screens without their server and API contract.

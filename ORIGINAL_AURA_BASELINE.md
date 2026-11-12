# Original Aura AI baseline

Recorded: 2026-11-12 (Africa/Johannesburg)

## Identity and source location

- Project root: `C:\Users\shawn\Desktop\T1000-main`
- Original Android app module: `C:\Users\shawn\Desktop\T1000-main\android\app`
- Android namespace: `com.aura.ai`
- Base application ID: `com.aura.ai`; the debug build suffix `.debug` produces the installed original package `com.aura.ai.debug`.
- Installed label/version: `Aura AI`, `1.0.0` (version code 1).
- Installed signer SHA-256: `59df53c4026967ee86f6313a0ae8aa1ce4f4fbd9c025cd808e41d3eaf7da3a3b`.
- The original app is the Terminator-skull Aura shown in `device-backups/original-aura-debug.png`. The separate T1000 package `com.aura.ai` was removed from the Honor after its data backup; Aura data was not cleared.

## Existing source functionality

Source inspection shows an Android/Kotlin application with Jetpack Compose, Room persistence, settings and memory repositories, a Vosk-backed `WakeWordService`, Android speech/TTS, `Speaker`, ElevenLabs integration, Ollama and cloud chat routing, and permissioned Android action routers. Existing agent/router source includes arithmetic and clock handling, app opening, contacts/communications, reminders, music and VirtualDJ, GitHub, email, security/device status, and demo trading. The desktop/web companion is under `app/` with supporting `components/`, `lib/`, and `public/`; RVC and learning-workbench sources are under `rvc-server/`, `tools/`, and `learning-workbench/`.

This inventory confirms code is present; it does not certify each feature's runtime behavior.

## Baseline observations and known failures

- The saved original Aura screenshot shows the skull, Agent/Finance/Build/Trading/More navigation, copyable chat messages, a Hands-free indicator, and Tap to Speak. At that screenshot, the UI reported that the listener was not running.
- The owner's recent voice report was that Aura said an acknowledgement and then failed to understand or complete the request. Wake-to-answer, reliable transcript, interruption, consistent Austrian TTS, phone actions, and Aura's own Ollama/cloud request path are not yet verified as passing.
- On 2026-11-12, ADB confirmed only `com.aura.ai.debug` was installed among Aura/T1000 IDs. Its audio capture was allowed and unsilenced at the observation time.
- Direct Ollama diagnostics showed the Honor can reach `http://192.168.8.18:11434/api/tags` and discover `qwen3:1.7b` and `qwen3:4b-q4_K_M`. A direct PC request to Qwen 1.7B returned `10` with `think=false`; this is not an Aura-app end-to-end test.

## Pre-edit backup

- Archive: `backups/original-aura-before-edits-20261112-040223.zip`
- SHA-256: `68B13155236C2ACFCDCA9F0D865A0AF1134A448BA83C49FBE133C71E9E5D97E6`
- Contents: 1,157 project/source/config/data-backup files; all 1,157 archive entries were re-read and matched the SHA-256 manifest. Generated build outputs, package caches, and Python virtual environments are excluded as regenerable artifacts.

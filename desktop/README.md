# Aura T1000 — Windows desktop application

A native-feeling Windows desktop client for the Aura/T1000 assistant. It is a separate application
from the Android app and the Next.js web app: it reuses their AI endpoints, voice identity and
policies, but it runs as its own Electron program with its own local data folder.

- Dark, responsive interface with Overview, Setup, Conversation, History, Tools, Settings and Diagnostics.
- Local-first AI: Ollama on this PC answers first; a configured cloud provider takes over only when
  local is unreachable or fails before producing any text.
- Voice in and out: Windows speech recognition (offline), Windows speech synthesis, and optional
  ElevenLabs speech.
- Wake phrase **“yo, yo, yo”**, spoken acknowledgement **“I'll be back”**, both unchanged from the
  existing Aura identity.
- Encrypted credential vault (Windows DPAPI), no keys in source, no keys in the renderer.
- Confirmation before every consequential action (destructive, financial, external, or writes).
- Model tool calling: the assistant can call the built-in tools, and any consequential call pauses
  the reply with an Approve/Deny card in the conversation.
- First-run setup: checks Ollama, offers to pull the configured model, tests the recognizer and the
  voice, and points at the key fields in Settings.

## Requirements

| Requirement | Notes |
| --- | --- |
| Windows 10 or 11, x64 | Developed and tested on Windows 11. |
| Node.js 20+ and npm | Only needed to build or run from source. |
| Ollama (optional) | Local model server. Default `http://127.0.0.1:11434`, model `qwen3:4b-q4_K_M`. |
| OpenRouter or Ollama Cloud key (optional) | Only needed for the cloud route. |
| ElevenLabs key (optional) | Only needed for ElevenLabs speech. |
| Windows speech recognizer | Ships with Windows. `en-US` is installed by default; other languages need the matching Windows speech pack. |

## Run from source

```bash
cd desktop
npm install
npm start
```

Those three commands are all that a fresh clone needs. `npm install` also downloads the Electron
binary (about 150 MB, once) through Electron's own `postinstall` hook. If install scripts are
disabled — npm's `ignore-scripts`, a security wrapper around npm, or a corporate policy — that hook
is skipped and `electron .` would otherwise fail with "Electron failed to install correctly" until
the binary is fetched by hand. `scripts/ensure-electron.cjs` closes that gap: it runs after
`npm install` and before `npm start` and `npm run smoke`, checks that
`node_modules/electron/path.txt` and the executable it names both exist, and only when they do not
it runs Electron's installer to download and unpack the binary. On a healthy install it prints one
`[electron] ready (...)` line and does nothing else.

To fetch or repair the binary explicitly:

```bash
node scripts/ensure-electron.cjs           # download only if missing
node scripts/ensure-electron.cjs --check   # report status, download nothing (exit 1 if missing)
node scripts/ensure-electron.cjs --force   # re-unpack, ignoring the current path.txt
```

On a slow or proxied network set `ELECTRON_MIRROR` before the command, for example
`ELECTRON_MIRROR=https://npmmirror.com/mirrors/electron/`; it is passed straight to Electron's
installer. If a download fails the command exits non-zero, says so, and leaves the rest of the
project untouched.

## First run

A new install opens the **Setup** screen until it is finished or skipped, and the rail item reopens
it later. Aura needs one working route — a pulled local model or a cloud key — before it can answer,
so the screen checks the four things a fresh install is usually missing:

1. **Local model.** It probes Ollama at the configured address and reports whether the configured
   model is installed, listing the ones that are. If Ollama answers but the model is missing,
   **Pull model** downloads it through Ollama with a progress bar; the pull can be stopped, and it
   stops if you leave the screen. If Ollama is not running, **Get Ollama** opens the download page.
2. **Cloud key (optional).** It shows whether the configured provider has a saved key, with a
   button that opens Settings → Provider routing where the key fields are. No key is needed while
   local Ollama answers.
3. **Microphone.** **Test recognizer** runs the same offline Windows probe as Diagnostics and lists
   the recognizers installed for the chosen language. Listening itself still starts with the
   microphone button, and the wake phrase is unchanged.
4. **Voice output.** **Play test phrase** speaks one sentence through the current setting — the
   Windows voice or ElevenLabs — so the volume and voice can be checked. When spoken replies are
   off, the screen says so instead of playing.

**Finish setup** (or **Skip for now**) records `setupDismissed` in `settings.json`. Nothing else is
changed, and every choice remains editable in Settings.

## Build the executable and installer

```bash
cd desktop
npm run dist
```

Output: `desktop/dist/Aura-T1000-Setup-1.0.0.exe` (NSIS installer, per-user, lets you choose the
install folder and creates Start Menu and desktop shortcuts). `npm run pack` produces an unpacked
build under `desktop/dist/win-unpacked/` without an installer.

The installer is **not code-signed**, so Windows SmartScreen will warn on first run. Signing needs a
certificate that is not part of this repository.

## Tests

```bash
cd desktop
npm test          # unit tests for routing, wake logic, vault, storage, tools, redaction, conversation
npm run smoke     # launches the real app headlessly, checks the UI and bridge, then exits
```

`npm test` needs no network, no keys and no display. `test/chat-turn.test.cjs` loads the real
Conversation screen (`app.js`, `api.js`, `views/chat.js`) in jsdom with a stubbed bridge that replays
a scripted chat turn — no provider and no Electron — and asserts what the smoke probe cannot see:
the streamed text stays raw until the reply ends and is markdown afterwards, stopping a reply shows
“Stopped.” once and adds no second warning, and the status bar flags a cloud fallback but not a local
answer. `test/setup-view.test.cjs` does the same for the Setup screen and proves that leaving it
during a pull cancels that pull, even before the first progress event arrives. `jsdom` is a dev
dependency used only by those two tests. `npm run smoke` starts Electron, loads the
renderer, opens all seven screens, reads the navigation, bridge surface, wake phrase and tool list,
prints one `SMOKE_RESULT {...}` line and exits with a non-zero code if a check fails — including a
screen that failed to render or an uncaught error in the page.

`.github/workflows/desktop-ci.yml` runs on `windows-latest` for changes under `desktop/`: it
installs the dependencies, runs `npm test`, `npm run smoke` and `npm run dist`, and uploads the
installer as a build artifact. The workflow itself has not run on GitHub yet.

## Configuration

Open **Settings** in the app. Everything below is stored in the app's own data folder.

**Routing**

| Setting | Meaning |
| --- | --- |
| Mode | `Automatic` (local first, cloud fallback), `Local Ollama only`, `Cloud only`. |
| Ollama address | Default `http://127.0.0.1:11434`. Only `http`/`https` is accepted. |
| Local model | Any installed Ollama model. `Detect` lists what Ollama has. |
| Cloud provider | `OpenRouter` or `Ollama Cloud`. |
| Cloud model | `Load` lists models for the selected provider. |
| API keys | Stored encrypted. `Save` and `Clear` per key. |

**Voice**

| Setting | Meaning |
| --- | --- |
| Spoken replies | `Windows voice` (offline), `ElevenLabs`, or `Off`. |
| Windows voice | Any installed Windows voice, or the system default. |
| Speaking rate / pitch | 0.5–2.0. |
| ElevenLabs voice | Chosen from your account after the key is saved. |
| ElevenLabs speed | 0.7–1.2, the same limit as the web app. |
| Recognizer language | Which Windows recognizer to use. Falls back to the first installed one. |
| Acknowledgement | Default “I'll be back”. Reset restores it. |
| Speak every reply | Off means Aura only speaks when you press Speak. |
| Start hands-free with the app | Starts the recognizer when Aura launches. |

**Behaviour**

- Keep Aura in the tray when the window is closed (quit from the tray menu).
- Start with Windows (hidden in the tray).
- Conversation context: how many recent messages are sent to the model. Older messages stay in
  history but are not transmitted.

### Where the data lives

`%APPDATA%\Aura T1000\` (Electron `userData`):

```
settings.json                    validated settings
secrets.bin                      DPAPI-encrypted API keys (base64 blob)
data\conversations\<id>.json     one file per conversation
data\notes.json                  notes created by the notes tool
logs\aura-desktop.log            redacted log, rotated at 2 MB
logs\aura-diagnostics-*.txt      exported diagnostics
```

Nothing is written into the repository, and Aura does not scan your documents.

## Architecture

```
desktop/
  electron/
    main.cjs          window, tray, aura:// protocol, permissions, smoke test
    preload.cjs       the only renderer API surface (contextBridge)
    ipc.cjs           validated IPC handlers, chat streaming, TTS selection
    context.cjs       builds the long-lived services
    providers.cjs     Ollama / Ollama Cloud / OpenRouter streaming + routing
    persona.cjs       Aura identity, system prompt, context window
    setup.cjs         first-run checklist: Ollama, model, cloud key, voice
    agent.cjs         the turn loop: tool calls, results, approval hand-off, limits
    wake.cjs          wake phrase, command extraction, wake/sleep state machine
    voice.cjs         Windows System.Speech bridge (PowerShell child process)
    elevenlabs.cjs    speech synthesis matching the web route
    tools.cjs         explicit tool registry with risk levels
    conversations.cjs per-file conversation store with atomic writes
    settings.cjs      defaults and validation
    secrets.cjs       DPAPI vault
    diagnostics.cjs   redaction, ring buffer, log file, system info
    atomic.cjs        atomic JSON write / tolerant read
  scripts/
    speech-bridge.ps1 Windows speech recognizer helper
    ensure-electron.cjs  downloads Electron's binary if npm skipped its postinstall
  src/renderer/       index.html, styles.css, app.js, api.js, ui.js, views/
  test/               node:test unit tests
```

**Process split.** The renderer has `nodeIntegration: false`, `contextIsolation: true` and
`sandbox: true`. It reaches the main process only through `window.aura` in `preload.cjs`. All
network calls, file writes and credential reads happen in the main process.

**Protocol.** The UI is served from a private `aura://app/` scheme (registered as standard and
secure) rather than `file://`, so ES modules load and a strict Content-Security-Policy applies:
`default-src 'self'`, `connect-src 'none'`, no inline script, no remote content. The handler refuses
any path outside `src/renderer/`.

**Routing.** `auto` probes `GET /api/tags` with a 2.5 s timeout. If local answers, the turn is sent
to Ollama with `think: false` for Qwen 3 models. If local is unreachable, or fails before any text
was emitted, the configured cloud provider runs instead. Once text has been emitted the request is
never retried elsewhere, so an answer cannot appear twice. Cancelling aborts the request with an
`AbortController` and the reply is not saved.

**Voice.** Recognition runs in a PowerShell child process using `System.Speech`
(`SpeechRecognitionEngine`), which is offline and part of Windows. It emits one JSON object per line
(`ready`, `final`, `silence`, `error`). Chromium's Web Speech API was rejected because it needs a
cloud service and is unreliable inside Electron. The wake/sleep decision is made in the main process
(`wake.cjs`), so there is one implementation. While Aura speaks, the recognizer is stopped so Aura
cannot hear itself, then resumed.

**Speech output.** `tts:speak` returns either an MP3 (ElevenLabs) or a request for the renderer to
use the Windows voice. If ElevenLabs is selected but no key or voice is configured, or the call
fails, Aura falls back to the Windows voice and says why.

**Tools.** A fixed registry; there is no shell, no arbitrary file access and no credential access.
Each tool declares a risk: `low` (read-only) runs directly, everything else requires
`confirmed: true`, and the UI shows what will run before it does.

**Tool calling.** The chat request sends the registry as provider tool definitions (Ollama and
OpenAI-compatible formats), so the model can call a tool instead of describing it. `agent.cjs` runs
the loop: it appends the model's tool calls and each result to the transcript, then asks the model
for a final answer, for at most 4 rounds and 8 calls per turn. The approval gate stays in the main
process: `tools.run` still refuses a consequential call without `confirmed: true`, and a chat turn
waits for the owner's Approve/Deny answer (`chat:toolApproval`), treating a deny, a stop or a
2-minute timeout as a refusal. Arguments are re-validated against the declared parameters — unknown
keys dropped, strings clamped — and a result is serialised, clipped to 4,000 characters and labelled
as untrusted data before the model sees it, so text inside a tool result cannot act as an instruction.
Only local, read-only tools and note saving are registered today; there is still no shell, network
or filesystem tool.

## Security notes

- Keys are encrypted with Electron `safeStorage` (DPAPI on Windows) into one blob. If Windows
  encryption is unavailable, saving is refused rather than falling back to plain text.
- The renderer receives only key **names** and whether each is configured, never values.
- Logs pass through a redaction filter for `sk-…`, `ghp_…`, `github_pat_…`, `xi-api-key`, bearer
  headers and `api_key`/`token`/`password`/`secret` assignments before they are stored or written.
- The window denies all device/browser permissions; nothing in the renderer needs one.
- External links are opened by the main process and only `https://` is accepted.
- Deleting a conversation, running a write/destructive/financial/external tool, or sending a message
  to a cloud provider is always an explicit, visible action.

## Verified in this build (2026-11-25)

| Check | Result |
| --- | --- |
| `npm test` | 93 tests, 0 failures (routing, fallback, no-retry-after-text, tool calls and results, approval denial, tool limits, first-run checklist and model pull, conversation behaviour, leaving Setup mid-pull, pull id and cancel ordering in the main process, wake/sleep, vault, store, tools, redaction, ElevenLabs request, persona). |
| Conversation screen | A scripted turn through the real renderer (jsdom, stubbed bridge) proves markdown is applied only when the reply ends, a cancelled reply shows “Stopped.” once with no extra notice, and the status bar flags a cloud fallback. Reintroducing any of the three defects fails the test. |
| Main-process pull id | `electron/ipc.cjs` is loaded against a stubbed `electron` module and a stub download, proving the pull runs under the renderer’s own id and reports it back, that a cancel sent before any progress event still stops it, and that a missing, malformed or already-running id is refused rather than replaced and freed when that pull ends. Registering the controller after an `await`, or removing the id check, fails the test. |
| `npm run smoke` | App loads from source and every screen is opened: dashboard, setup, conversation, history, tools, settings and diagnostics all render (191–1970 characters each), no page error, 12 bridge namespaces, wake phrase `yo, yo, yo`, 4 tools, `window.require`/`process` absent. A deliberately broken view fails the run with `ok:false` and names that screen. |
| First-run setup | `setup:status` returned live data on this PC: Ollama reachable in 27 ms with `qwen3:1.7b` and `qwen3:4b-q4_K_M` installed, the configured model present, and no cloud key. The recognizer probe returned the installed `en-US` recognizer, and the Setup screen rendered 1140 characters in the smoke run. The checklist, the pull stream and the settings flag are unit-tested. |
| Install path | `postinstall`, `prestart` and `presmoke` all run `scripts/ensure-electron.cjs`; with the binary hidden it reports `binary missing` and `--check` exits 1, with the binary present it reports `ready` and downloads nothing. `npm start` and `npm run smoke` both still launch after the change. |
| Packaged executable | `dist/win-unpacked/Aura T1000.exe --smoke-test` passes the same checks, so the asar build serves the UI and bridge correctly. |
| Windows speech synthesis | 3 SAPI voices (David, Mark, Zira) become available to the renderer after the asynchronous voice list loads, and `speechSynthesis.speak()` reaches its `start` event. |
| Installer | `npm run dist` produced `dist/Aura-T1000-Setup-1.0.0.exe`, 121,849,945 bytes, unsigned. |
| Tool calling | Request shapes, streamed tool-call assembly (Ollama objects and OpenRouter fragments), tool-result serialisation, argument validation, the approval gate, denial, the round limit and result clipping are unit-tested against simulated streams. A live model has not called a tool, because no provider key or local model was available. |
| Desktop CI | The workflow file is added and each of its steps was run by hand on this PC; it has not executed on a GitHub runner yet. |
| Not verified | Cloud chat and ElevenLabs speech (no credentials available), acoustic recognition (needs a person speaking), and the installer was not executed, since installing would modify this PC. |

## Known limitations

- **Cloud chat and ElevenLabs were implemented but not exercised end-to-end**, because no
  OpenRouter, Ollama Cloud or ElevenLabs credentials were available during development. Their
  request/response handling is unit-tested with simulated streams; the real services were not
  contacted.
- **Microphone recognition cannot be automated.** The recognizer probe and the wake/sleep logic are
  tested, but actual acoustic recognition needs a person to speak. If Windows has no recognizer for
  the chosen language, Aura reports it instead of silently failing.
- The Windows recognizer returns final results only, so there are no live partial transcripts.
- Speech recognition accuracy depends on the Windows speech pack and the microphone.
- The installer is unsigned, so SmartScreen warns. No auto-update channel is configured.
- There is no global daily request counter on the desktop side; the Android app's counter is
  unchanged and unaffected.
- **Tool calling needs a model that supports it.** Ollama tool support depends on the model and
  version; a model that ignores the definitions simply answers in text. The loop was verified with
  simulated provider streams, not with a live model choosing a tool.
- **The model pull was tested against a simulated stream, not a real download**, because the
  configured model was already installed on this PC. A real pull depends on Ollama's downloader and
  the network. The voice test was not played during verification because it would make sound on this
  PC; the Windows voice path is unchanged and the ElevenLabs path is still unverified without a key.
- The Setup screen was rendered by the smoke test but its buttons were not clicked through. The
  `setup:status` call and the recognizer probe behind them were exercised separately.
- Tool activity is shown in the conversation but not written into the saved conversation file, so
  reopening a conversation shows the text and the answer, not the tool cards.
- Tools are local-only. Research agents, scheduling, connected apps and multi-agent work are not
  implemented; the registry and IPC layer are the extension points for them, and any future
  financial, external or destructive tool must go through the same confirmation gate.

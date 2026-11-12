# Aura AI / T1000 - Personal AI Assistant

## Overview

Aura AI (T1000) is a personal assistant with a native Android application and a browser companion that can be installed on Windows or Android. The Android app retains device features such as calls, voice wake, GPS handoff, phone music, and local Ollama access. The browser companion provides cloud chat and is not yet linked to Android device controls or the Android app's saved memory and tools.

## Windows and Android browser companion

The `app/` directory at the repository root is the Next.js progressive web app. The native Android project is in `android/app/`. Keeping the Android module outside the web app folder prevents web development from scanning Android sources and build outputs. The web app is responsive for desktop and mobile browsers, registers its service worker, includes an installable app manifest, and shows an Install action when the browser supports it. The web app supports local Ollama on the PC, OpenRouter cloud, and Ollama Cloud.

- Start it on Windows with `pnpm install --frozen-lockfile` followed by `pnpm dev`.
- Open `http://localhost:3000` on the PC. To open the same development server on a phone, both devices need to be on the same Wi-Fi; start Next with `pnpm dev -- --hostname 0.0.0.0` and use the PC's local network address from the phone. This is for development and should not be exposed on a public network.
- For installation as a Windows desktop app or Android home-screen app, host the site over HTTPS, then use the browser's Install app / Add to Home screen option.
- On Windows, the companion's Install action opens the browser install prompt where supported. If the browser has no prompt, use its menu and choose Apps or Install this site as an app. `localhost` is treated as a secure origin for local development.
- Enter an OpenRouter or Ollama API key in the companion Settings. Each key stays in that browser tab's `sessionStorage` and is cleared when the tab session ends. OpenRouter requests go directly from the browser to OpenRouter; Ollama Cloud requests are forwarded by the Aura route to `https://ollama.com/api/chat` and the key is not saved in server settings. Chat history and saved memories are stored in that browser's `localStorage`; recent chats can be reopened, searched, and copied. This is browser-local storage, not account sync or a backup, and clearing the site's browser data removes it. Ollama Cloud accepts model IDs available to the signed-in Ollama account; Gemma 4 Cloud is the configured default.
- Android phone actions remain in the native app and use dedicated tools, Android runtime permissions, and app links: for example, opening apps and maps, requesting device status, and placing calls or sending SMS after the relevant access is granted. Android does not let an ordinary app silently change every hardware or system setting. The browser companion is not yet paired to the phone's native tools.
- The Windows Music & DJ page and Android DJ Auto-Pilot can control VirtualDJ Automix on the same Wi-Fi network through the official Network Control extension: connect, start or stop Automix, pause or resume, skip, request a mix, and queue tracks selected in VirtualDJ's browser. The Android screen uses the PC's private Wi-Fi IP and plugin port; no public internet port is needed. VirtualDJ 2023 or later with a Pro license is required; selected-track queueing uses VirtualDJ's own browser selection. The plugin password is kept only in the browser tab on Windows and Android secure storage on the phone. Windows can scan a folder selected by the user in Microsoft Edge or Google Chrome, compare same-size audio files by SHA-256, and remove selected exact duplicates after a second confirmation. It can also sort MP3 and FLAC tracks into genre folders based on their existing tags, after review and confirmation; copies are verified before originals are removed. Untagged, unsupported formats and large files are left where they are. It does not identify edited or differently encoded duplicates or automatically select tracks from Aura's folder picker inside VirtualDJ. Browser access is limited to the selected folder, and removal may bypass the Recycle Bin.
- Hands-free voice is available in browsers that implement Web Speech recognition. Turn it on with the button, say “Yo, yo, yo”, then speak a command; Aura returns to quiet wake-phrase standby. Brief Chrome speech-service network errors are retried automatically. Replies can use a device voice or an ElevenLabs personal voice. To configure ElevenLabs, open Aura Settings on the PC, choose ElevenLabs custom voice, paste the key, and save; the key is written only to the ignored `.env.local` file on the PC and is never saved in browser storage. Load voices, choose one, and press Preview. The PC server uses the key for voice listing and speech generation; do not expose this development server to the public internet. The phone browser can use the configured PC voice when it connects to the same Aura server. Microphone access, an open Aura tab, and possibly internet access for browser speech recognition are required; the web app cannot keep listening after it is closed or suspended by Windows.
- The Windows desktop agent runs from Aura on the PC. Local browser requests use the loopback web app. When the user creates a phone pairing from PC Settings, Aura also opens a separate listener on the PC's private Wi-Fi address at port `3002`; Android must be on the same private network and save the pairing code. The paired phone can list and launch Start-menu apps, list and focus open windows, inspect exposed control names, and request Aura's fixed local Ollama helper. The session-scoped pairing code is removed when Aura restarts or the user revokes it. This does not provide arbitrary shell commands, free-form typing/clicking, or access to every PC file.
- When OpenRouter is selected, clear PC or VirtualDJ requests can use model-selected tool calls for the supported actions. The model must support OpenRouter tool calling; Aura limits each request to four actions. Ollama chat keeps its existing plain-chat path. Aura does not expose a generic terminal, credential store, unrestricted screen clicker, or unrestricted typing. Its Windows agent can enter only the exact text the user provided into one uniquely matched, visible, writable, non-password field, then verify the field value; it does not submit or send the form.

## Architecture

T1000 follows **Clean Architecture** with clear separation of concerns:

```
com.aura.ai/
├── core/                 # Core utilities, security, permissions, logging
├── data/                 # Data layer (local DB, remote APIs, repositories)
├── domain/               # Business logic, use cases, interfaces
├── agent/                # Autonomous agent pipeline and tool registry
├── memory/               # Persistent memory system
├── skills/               # Skill learning and verification
├── ollama/               # Ollama AI engine integration
├── voice/                # Speech recognition, text-to-speech, wake word
├── androidcontrol/       # Android system integrations (apps, device, etc.)
├── webagent/             # Browser automation boundary
├── coding/               # Software development workflows
├── finance/              # Financial integrations
├── trading/              # Trading and market data
├── creative/             # Media generation providers
├── dj/                   # DJ Auto-Pilot engine
└── ui/                   # Jetpack Compose UI layer
```

## Key Components

### 1. Ollama AI Engine
- Real Ollama server integration (configurable URL)
- Connection testing and model discovery
- Model selection and switching
- Streaming response support
- Timeout, retry, and error handling
- Lifecycle-aware cancellation

### 2. Agent Core Pipeline
```
UNDERSTAND → PLAN → SELECT TOOL → CHECK PERMISSION → EXECUTE → VERIFY → RESPOND → REMEMBER
```
- Tool Registry with dynamic registration
- Permission levels (LOW_RISK, CONFIRM_REQUIRED, HIGH_IMPACT)
- State machine for action tracking
- Verification handlers before marking success
- Non-blocking UI execution

### 3. Memory System (Room Database)
- Persistent memory with types: PREFERENCE, FACT, WORKFLOW, INSTRUCTION, PROJECT_CONTEXT, USER_SETTING, SKILL_REFERENCE
- Relevance-based retrieval (not dumping entire DB)
- No passwords, credentials, or sensitive data in ordinary memory
- Explicit memory management (remember, forget, search, update)

### 4. Skills System
- Skill lifecycle: LEARN → UNDERSTAND → PRACTICE → TEST → VERIFY → STORE → USE → EVALUATE → IMPROVE
- Version tracking and evaluation history
- Test and verification criteria
- Skills must pass verification before trusting

### 5. Voice System
```
STANDBY → WAKE → LISTEN → SPEECH TO TEXT → AGENT → ACTION → VERIFY → TEXT TO SPEECH → STANDBY
```
- Wake word detection: "Yo, yo, yo"
- Manual microphone control
- Lifecycle-aware state management
- Prevents recognizer races and TTS feedback loops
- Handles permission denial gracefully

### 6. DJ Auto-Pilot Engine
- Independent operation (works without Ollama)
- Modes: Current Vibe, Energy Up/Down, Wedding/Corporate, Party, Custom
- BPM and key-aware track selection
- Phrase-aware transitions with crossfading
- Energy management and safe fallbacks
- TAKE CONTROL for immediate manual override

### 7. Android Control Tools
- **Applications**: Launch apps, list installed apps
- **Device**: Get device info, battery status
- **Permissions**: Runtime permission checking and management
- **Other integrations**: SMS, calls, contacts, calendar, notifications, media, etc. (interface boundaries ready)

### 8. Financial & Trading Systems
- Finance: Account balances, transactions, categorization
- Trading: Market data, signals, positions, risk management
- Separate READ/PREPARE/EXECUTE boundaries
- Never fabricates data; requires provider confirmation

### 9. Web Agent
- Browser automation boundary with security respects
- Authentication, MFA, CAPTCHA, rate limits are respected
- Clear failure states for unhandled protections

### 10. Coding Agent
- Repository inspection
- File CRUD operations
- Build and test execution
- Git workflows

## Database Schema

### MemoryEntity
```kotlin
data class MemoryEntity(
    val id: Long,
    val type: String, // PREFERENCE, FACT, WORKFLOW, etc.
    val content: String,
    val importance: Int, // 1-10
    val createdTimestamp: Long,
    val updatedTimestamp: Long,
    val metadata: String // JSON
)
```

### SkillEntity
```kotlin
data class SkillEntity(
    val id: Long,
    val name: String,
    val description: String,
    val instructions: String,
    val status: String, // LEARN, UNDERSTAND, PRACTICE, TEST, VERIFY, STORE, USE, EVALUATE, IMPROVE
    val version: String,
    val testCriteria: String, // JSON array
    val verificationCriteria: String, // JSON array
    val evaluationData: String, // JSON object
    val lastEvaluatedTimestamp: Long?,
    val createdTimestamp: Long,
    val updatedTimestamp: Long
)
```

### AgentActionEntity
```kotlin
data class AgentActionEntity(
    val id: Long,
    val requestId: String,
    val tool: String,
    val status: String, // REQUESTED, PLANNED, AWAITING_PERMISSION, EXECUTING, VERIFYING, SUCCEEDED, FAILED, CANCELLED
    val parameters: String, // JSON
    val result: String?,
    val errorMessage: String?,
    val executionTimeMs: Long?,
    val createdTimestamp: Long,
    val completedTimestamp: Long?
)
```

## Dependency Injection (Hilt)

Modular DI setup with feature modules:
- **CoreModule**: Permissions, security, logging
- **DatabaseModule**: Room DAOs and database
- **NetworkModule**: Retrofit, OkHttp, JSON serialization
- **VoiceModule**: Speech recognition, TTS, wake word detection
- **AgentModule**: Tool registry, agent pipeline
- **DjModule**: DJ engine, track selection, transitions
- **AndroidControlModule**: App and device control
- **ExternalIntegrationModule**: statement-based finance, Binance Spot Demo trading, and GitHub coding repositories. Mock repositories remain in source for tests but are not the production bindings.

## Security

- **EncryptedSharedPreferences** for sensitive data
- **Android Keystore** for credentials where needed
- **Permission framework** for runtime permissions
- **No hardcoded secrets**
- **No credentials in logs**
- **Explicit confirmation** for high-impact actions
- **No bypassing** of Android security mechanisms

## Building & Testing

### Build
```bash
./gradlew build
```

### Run Unit Tests
```bash
./gradlew testDebugUnitTest
```

### Run Android Tests
```bash
./gradlew connectedAndroidTest
```

### Run Lint
```bash
./gradlew lint
```

### Build APK
```bash
./gradlew assembleDebug   # Debug APK
./gradlew assembleRelease # Release APK (requires signing config)
```

## Configuration

### Android local Ollama
The Android app connects to Ollama running on the PC; the model files stay on the PC. Its current physical-device Wi-Fi default is `http://192.168.8.18:11435`, matching this PC's current Wi-Fi address and Aura's on-demand helper port. The PC's address can change, so check the address printed by the helper and update Aura Settings when needed. For a direct connection, both devices must be on the same network and Ollama must accept local-network connections. `0.0.0.0` is a server bind address, never the phone's destination address.

On Windows, open Aura Settings and pair the phone in **Windows desktop agent**. Then tap **Start local server on paired PC** in **Ollama connection** to open the on-demand phone-compatible server on port `11435`. It uses the saved model folder, leaves an existing `11434` service running, binds only to the PC's active private IPv4 address for that session, and keeps the visible PowerShell window open until you press Ctrl+C. It does not load a model until you chat or test, change a permanent environment variable, or modify Windows Firewall. To start it manually instead, run `./start_phone_ollama.ps1 -Port 11435` from PowerShell in this repository. Run `./start_phone_ollama.ps1 -CheckOnly -Port 11435` to inspect the address and server status without starting anything. Ollama's API has no sign-in, so use phone access only on a trusted private network and stop the on-demand server when finished.

If Ollama should stay bound to the PC only, use the ADB tunnel instead. Start Ollama on the PC, connect the phone to ADB over USB or wireless debugging, and run `./connect_phone_ollama.ps1` from PowerShell in this repository. In Aura Settings, enable **Use ADB tunnel**, then tap **Connect & test**. The tunnel uses `http://127.0.0.1:11434` on the phone and must be recreated after an ADB disconnect, reboot, or Ollama restart. The script checks the existing Ollama server; it does not start one.

### Permissions
Required Android permissions (declared in AndroidManifest.xml):
- `android.permission.INTERNET`
- `android.permission.RECORD_AUDIO` (voice)
- `android.permission.POST_NOTIFICATIONS` (notifications)
- `android.permission.FOREGROUND_SERVICE` (background tasks)
- `android.permission.RECEIVE_BOOT_COMPLETED` (startup)

## Development Workflow

Follow the **IMPLEMENT → TEST → FIX → DOCUMENT → CONTINUE** cycle:

1. **Implement** actual functionality (not mocks)
2. **Test** with unit tests and integration tests
3. **Fix** any failures before moving forward
4. **Document** status and decisions
5. **Continue** with next subsystem

## Integration Status and Limits

The Android interfaces are backed by working implementations, but some provider connections still need user setup or are intentionally limited:

- **AI models**: Android can connect to an Ollama server on the PC over Wi-Fi or an ADB tunnel. Model files remain on the PC. Cloud providers require the user's own API key in Aura settings.
- **Hands-free voice**: The app packages Vosk English speech recognition and listens for the configured “Yo, yo, yo” phrase while its microphone foreground service is active. A command can be followed by more turns, and speech can interrupt playback. Microphone access and Android's foreground-service rules apply; unit tests and an APK build do not prove that a particular phone recognizes speech acoustically.
- **Speech output**: Android system voices and configured ElevenLabs voices are supported. A valid ElevenLabs key and a saved voice in that account are required for its voice list and generated speech.
- **Finance**: `StatementFinanceRepository` imports bank CSV transactions into encrypted local storage. FNB account balances and transactions are not connected to an FNB API yet.
- **Trading**: `BinanceDemoTradingRepository` uses Binance Spot Demo endpoints for market data, balances, orders, cancellation, and average-cost positions. The account view tracks assets with an active USDT Spot pair and fewer than 1,000 fills; other quote assets and incomplete fill histories are excluded. It does not submit live exchange orders.
- **GitHub**: `GitHubCodingRepository` can inspect repositories, read files, compare refs, dispatch configured GitHub Actions workflows, read their latest run, merge an exact open and mergeable pull request, and publish a generated HTML app through a review pull request. General file edits/deletes and remote build/test execution are not enabled.
- **Browser and device actions**: Browser automation is limited to Aura's controlled browser session. Android actions use Android APIs and their permissions; Aura cannot bypass the operating system or control every app and setting.

The repository also contains mock implementations for unit tests. The bindings above show which implementations the Android app actually uses.

## Continuous Integration

Codemagic CI/CD pipeline configured in `codemagic.yaml`:
- Android build, lint, unit tests
- APK generation and release
- Web build for Next.js frontend

## Project Status

The current Android debug build completed successfully in a fresh, non-cached run at `android/app/build/outputs/apk/debug/app-debug.apk` (105,379,177 bytes; SHA-256 `DE697E7014E653C836997432C9BA21B20AF06B63CD83288B311D3067E050809F`). The optimized release build also completed with R8 and resource shrinking; `android/app/build/outputs/apk/release/app-release-unsigned.apk` is unsigned and must be signed before installation. The full Android unit suite passed 667 tests across 159 reports with 0 failures, errors, or skips. `:app:lintDebug` completed with 0 errors and 91 warnings. The PC preview at `http://127.0.0.1:3005/` returned HTTP 200. The phone is currently absent from wireless ADB and mDNS, so the debug APK is built but not installed. The PC's Ollama 0.40.11 server answers on 11434 but lists no models even though two Qwen manifests exist in `C:\Users\shawn\.ollama\models`; the read-only setup check reports a likely model-store path mismatch. Port 11435 is free, and the helper was left stopped. These checks cover code behavior and packaging; they do not replace live provider, microphone, or Android-permission checks. See [AURA_MVP_READINESS.md](AURA_MVP_READINESS.md) for the current detailed checkpoint.

### Still needs setup or device verification

- The last connected-phone check showed `com.aura.ai.debug` version `1.0.0` installed with Aura's foreground wake service running. After the latest voice-flow build, wireless ADB and mDNS list no phone, so the new APK is not installed yet. Android has intermittently silenced Aura's microphone; acoustic wake detection, a complete spoken response, and interruption still need a live check while no other app is capturing audio.
- A prior phone check reached the PC's Ollama port `11434`, but that server returned an empty model list. The Qwen model files are present in the PC model store; Aura's phone-compatible helper on port `11435` is stopped. The PC pairing listener on port `3002` was verified from the phone and then revoked before the pairing code was entered. To use the saved Qwen files from Android, create a new pairing code in PC Settings, enter the PC address, port, and code in Android Settings > Windows desktop agent, then use **Start local server on paired PC**. The helper does not load a model until chat or a connection test.
- Enter valid provider credentials and verify actual requests for each provider the user wants to use.
- Connect a supported FNB API integration if automatic account balances are required; current finance support is statement import.
- Configure a Binance Spot Demo account before placing a simulated order; live trading is not implemented.
- Configure repository-specific GitHub tokens and Actions workflows before dispatching builds or deployments.

## License

T1000 - Autonomous Personal AI Assistant

## Support

For issues, feature requests, or contributions, please refer to the repository's issue tracker.

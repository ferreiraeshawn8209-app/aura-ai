# GitHub Copilot instructions for Aura AI / T1000

## Required continuity and product identity

- Before editing, read `AI_HANDOVER.md` and `PROJECT_STATUS.md`, then these instructions and any relevant area-specific instructions.
- The original Aura Android app with the Terminator skull is the primary app; T1000 is not a replacement. Do not create another app, restart the project, change databases, overwrite working code or user data, or install/replace an APK without explicit authorization for that exact action/build.
- After every task, update `AI_HANDOVER.md` before ending or handing off. Include the task result, changed files, active branch and commit (or state that this checkout has no verifiable Git history/commit), tests run with pass/fail results, unresolved issues, and exact next steps. Keep `PROJECT_STATUS.md` aligned with verified state changes.
- If the active checkout has valid history and the correct remote, commit the updated handover with every code change. Do not initialize a repository or commit into a different app/checkout to satisfy this rule; document Git blockers instead.
- Never claim a feature works without running the relevant verification. Clearly separate automated results from real-device tests and report unrun checks and blockers.

## Project shape

- This repository contains a native Android app built with Kotlin, Jetpack Compose, and Gradle, plus a Next.js browser companion built with TypeScript, React, and pnpm.
- First identify which surface the request affects. Android device features belong in the native Android module; browser companion features belong in the web app. Do not assume the two apps share runtime state or device access.
- Read the relevant source, existing tests, and nearby patterns before editing. Treat the implementation as the source of truth; documentation can be stale.

## Make changes efficiently

- Inspect the current Git diff before editing. Preserve the user's existing work and avoid reverting or overwriting unrelated changes.
- Make the smallest complete change for the requested behavior. Avoid broad rewrites, unrelated cleanup, new dependencies, and duplicate features.
- For slow or unreliable behavior, find the measured or reproducible bottleneck first, then change one cause at a time. Prefer incremental builds and focused checks; do not run multiple Gradle builds at once or run `clean` unless the task requires it.
- Ollama is intentionally stopped on this development PC to keep it responsive. Do not start `ollama serve`, download a model, or route app requests to a local model unless the user asks. Preserve the existing cloud-provider configuration and report when credentials or a live provider are needed.
- Keep credentials, API keys, keystores, local properties, and machine-specific configuration out of source control and logs. Never print secret values.
- Do not claim a feature works just because a screen or interface exists. Trace the user action through its implementation and report any missing provider, permission, device, or service dependency.

## Build and check the affected app

Run only checks relevant to the change, and report the exact result. Do not claim a phone-level check when no Android device is connected.

### Android

- Use the Windows wrapper: `.\gradlew.bat :app:assembleDebug`.
- For a focused local unit test, use `.\gradlew.bat :app:testDebugUnitTest --tests "fully.qualified.TestClass"`.
- Reuse Gradle's incremental build and daemon. Do not delete build caches to try to make development faster.
- The debug app ID is `com.aura.ai.debug`. A workspace-local debug keystore may be configured so an update can preserve installed app data. Never replace, delete, print, or commit that key.
- Android features such as microphone, calls, messages, GPS, and media access depend on runtime permissions and a connected device. Distinguish a successful build from a successful device test.

### Release builds and CI

- The app targets Android API 36 and compiles against API 37.0. Keep `app/build.gradle.kts` and `codemagic.yaml` aligned when changing SDK levels.
- The Gradle wrapper is at the repository root. Run local Android tasks from the root with `.\gradlew.bat :app:<task>`; Codemagic must call `bash ./gradlew :app:<task>` from the same root.
- `:app:bundleRelease` runs resource shrinking and R8 and can take much longer than an incremental debug build on a developer PC. Run it when the change affects release packaging/signing/versioning or when release verification is requested; use the focused debug build for routine Android changes.
- Codemagic uses the signing identity reference `aura-t1000-release`. Never generate, print, or commit release keystore material. A signed release requires that identity and the Google Play service-account variables to be configured in Codemagic.

### Web companion

- Use the repository's pnpm lockfile and existing package scripts.
- Run `pnpm typecheck` when TypeScript is affected, then build with `pnpm build`.
- Keep Next.js type checking enabled by default. Only set `AURA_SKIP_NEXT_TYPECHECK=1` for a local process sandbox that blocks Next's type-check child process, and run `pnpm typecheck` separately first.
- Do not expose a local development server to a public network or place provider secrets in client code beyond the existing design.

## Finish each task clearly

- Summarize the behavior changed and the main files touched.
- State which build or targeted check was run and whether it passed. If a check was not run, say why.
- Call out blockers such as a disconnected phone or unavailable API credentials instead of implying they were verified.

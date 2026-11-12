<!-- BEGIN:nextjs-agent-rules -->

# This is NOT the Next.js you know

This version has breaking changes — APIs, conventions, and file structure may all differ from your training data. Read the relevant guide in `node_modules/next/dist/docs/` (resolved from this file's directory; in monorepos the `next` package may not be visible from the repo root) before writing any code. Heed deprecation notices.

This block is written and re-added by `next dev` — verify at `node_modules/next/dist/server/lib/generate-agent-files.js`. Removing it from a diff only re-creates the uncommitted change; committing it with your work keeps the tree clean.

<!-- END:nextjs-agent-rules -->

## Mandatory Aura project continuity rule

- Before making any change, read `AI_HANDOVER.md` and `PROJECT_STATUS.md`, then read this file and the instructions for the affected area. Treat the handover and status files as required project context, not optional references.
- Keep the original Aura Android application with the Terminator skull as the primary app. T1000 is not a replacement. Do not start a second app, restart development from scratch, replace a working feature, alter databases, overwrite user work, or install/replace an APK without explicit authorization for that action/build.
- After every task, update `AI_HANDOVER.md` before ending the session or handing work to another agent. Record the task outcome, every changed file, active Git branch and commit (or explicitly state that no verifiable Git checkout/commit exists), exact tests and pass/fail results, unresolved problems, and concrete next steps. Keep `PROJECT_STATUS.md` consistent when the verified project state changes.
- When the active checkout has verifiable Git history and the correct remote, commit the handover together with each code change. Never create a repository, switch to another checkout, or commit into a different app merely to satisfy this rule. If history/remote is missing or ambiguous, leave the source intact and document the blocker in the handover.
- Separate automated checks from real-device acceptance. Never describe a feature as working unless the relevant test was actually run; identify skipped checks, unavailable devices, credentials, permissions, and other blockers plainly.
- Do not hand off unfinished work without first updating `AI_HANDOVER.md` with the exact current state and next step.

## Aura / T1000 Android project

- The Android application lives under `android/app` and uses Kotlin, Jetpack Compose, Android speech APIs, Vosk wake-word detection, Ollama/cloud routing, and existing permissioned action tools. Inspect and extend these components instead of rebuilding the app.
- For voice work, trace the full path from wake detection and transcript capture through `AgentOrchestrator`, tool execution, and `Speaker`; preserve the user's transcript and conversation history.
- Keep Android actions within supported APIs and existing permissions. Confirm sensitive or irreversible actions, verify outcomes, and do not bypass Android security restrictions or silently deploy self-changes.
- Maintain `PROJECT_STATUS.md`, `VOICE_TESTS.md`, and `NEXT_STEPS.md`. Record build and automated-test results separately from real-device acceptance checks; never claim an unrun device test passed.
- Do not create a branch or push changes unless the active checkout has verifiable repository history and a remote. If it does not, document the repository setup blocker and leave the user's source tree intact.
- The Next.js rules above apply to Next.js work. They do not replace Android-specific project inspection for Kotlin changes.

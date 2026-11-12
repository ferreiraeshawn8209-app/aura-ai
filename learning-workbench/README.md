# T1000 learning and Android candidate workbench

The old `proposals/20261010-043151.md` is an unverified draft. It contains suggestions that the current app already implements, so do not treat it as a current code audit.

## Isolated Android code proposals

`New-AndroidCandidate.ps1` creates a private Git snapshot under `candidates/<id>`; it never edits the working Android project. Candidate edits are restricted to Kotlin/Java app or unit-test source. Gradle scripts, manifests, resources, wrapper files, and dependencies are outside the allowed change list.

Run the script from PowerShell in the project root:

```powershell
.\learning-workbench\New-AndroidCandidate.ps1 -Action prepare -Id voice-fix-01
```

Edit the candidate copy, then inspect and record the exact patch and its SHA-256:

```powershell
.\learning-workbench\New-AndroidCandidate.ps1 -Action inspect -Id voice-fix-01
```

Review `learning-workbench/results/voice-fix-01/candidate.patch`. Only after reviewing that diff, verify the exact same hash:

```powershell
.\learning-workbench\New-AndroidCandidate.ps1 -Action verify -Id voice-fix-01 -ApprovedPatchSha256 <reviewed-sha256>
```

Verification checks the original source fingerprint, builds and tests the baseline in a detached worktree, then builds and tests the candidate in its isolated checkout. It rejects failing tests, removed tests, and changes outside the allowed source directories. It records both test summaries and APK hashes under `learning-workbench/results/<id>`.

The patch check rejects path traversal, resolved paths outside the candidate, and reparse points anywhere along a changed source path. Verification also re-exports and re-hashes the approved patch after the baseline build and again after the candidate build, so source changes during either build invalidate the run.

Rollback affects only the isolated candidate checkout, and requires an explicit flag:

```powershell
.\learning-workbench\New-AndroidCandidate.ps1 -Action rollback -Id voice-fix-01 -ConfirmRollback
```

Passing a candidate does not install it on a phone, copy it into the working project, merge it, publish it, or deploy it. Human review of the patch and verification report is still required before separately applying or releasing a change. Builds run with a reduced environment and `--no-daemon`; candidate tests execute candidate code, so inspect the exact patch before supplying its hash.

## Research proposals

`research_aura_improvement.ps1` is a manual PC-side proposal generator. It now calls OpenRouter's OpenAI-compatible HTTPS chat completion endpoint instead of requiring a local Ollama server. It ranks current Kotlin/Java app and unit-test files against the requested goal, sends up to 24,000 characters of line-numbered relevant excerpts with file hashes, and records the hashes in the proposal. Common hard-coded key/password assignments and common key formats are redacted before upload, but inspect the selected files and never rely on pattern redaction to catch every secret. The project source and public documentation are sent to the selected cloud model.

Configure a model ID in `AURA_REVIEW_MODEL` (or pass `-Model`) and an OpenRouter key in `OPENROUTER_API_KEY` or `AURA_REVIEW_API_KEY`. The key is sent only as a bearer token to HTTPS on `openrouter.ai`; it is never written to proposal files. `AURA_REVIEW_ENDPOINT` can select another path on that same host. The request is capped at 1,200 output tokens and 180 seconds. To inspect which files would be included without calling a model, use:

This PC script does not read the API key saved in Aura's Android encrypted settings; the app and Windows workbench do not currently share credentials.

```powershell
.\research_aura_improvement.ps1 -Goal 'voice wake recognition' -Sources @() -PreviewCodeContextOnly
```

The proposal is still an untrusted draft, not an implementation or test result. Verify its referenced files and claims, make changes only in an isolated candidate, and run the candidate workflow above. The generator does not run generated code, fine-tune weights, merge, install, or deploy anything.

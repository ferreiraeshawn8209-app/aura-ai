# Bounded self-development write capability — design

Status: **design only. Nothing in this document is implemented.** Aura currently writes no
repository content at all; its self-development pipeline reads, pins, tests and builds a
candidate branch that a human or an external agent creates.

## 1. Where the ladder stands

| Step | Capability | State |
| --- | --- | --- |
| 0 | Read-only inspection of the saved workspace | done, with evidence reuse |
| 1 | Pin a candidate commit and verify it (tests + build) | done |
| 2 | Record a proposal when a run blocks | done |
| 3 | **Write the proposed change on an isolated branch** | this design |
| 4 | Open a pull request for an approved change | requires step 3 |
| 5 | Merge / deploy | out of scope |

The gap between 2 and 3 is the reason Aura repeatedly observes the same missing change:
it can say what to do and prove the current code fails, but it cannot produce the commit
that would make its own proposal real.

## 2. Non-goals

Explicitly excluded from this capability:

- writing to `main`, any protected branch, or any branch not named `aura/self-dev-*`;
- merging, force-pushing, tagging, releasing, deploying, or installing an APK;
- editing CI workflows, signing configuration, Gradle wrapper/plugin versions, secrets,
  `.env*`, keystores, `local.properties`, or the Android manifest permissions;
- deleting files;
- touching any repository other than the saved self-development workspace;
- any write without a fresh owner approval for that exact intent.

## 3. Shape of the capability

Five new pieces, each testable on its own, layered on the existing pipeline.

### 3.1 `SelfDevelopmentWritePolicy` (pure, no I/O)

The single gate every write must pass. Pure functions only, so its rules can be tested
without a network or database.

```kotlin
object SelfDevelopmentWritePolicy {
    data class Operation(
        val path: String,          // repository-relative, no leading "/", no ".."
        val content: String,       // complete new file content, UTF-8 text
        val expectedBaseSha: String, // hash of the content the intent was planned from
        val mode: Mode,            // CREATE or MODIFY
    )

    data class Intent(
        val objectiveId: Long,
        val branch: String,
        val baseCommit: String,
        val operations: List<Operation>,
        val rationale: String,     // why this change, tied to the recorded gap
    )

    sealed interface Verdict {
        data object Allowed : Verdict
        data class Refused(val reason: String) : Verdict
    }

    fun check(intent: Intent, pinnedCommit: String?): Verdict
}
```

Rules, all refusing with a stated reason:

| Rule | Bound | Why |
| --- | --- | --- |
| Branch shape | `aura/self-dev-<objectiveId>-<slug>` | cannot address another branch |
| Base commit | must equal the run's pinned commit | the write is planned against code that was verified |
| File count | ≤ 5 operations | a bounded change, reviewable by a human |
| Per-file size | ≤ 64 KiB of UTF-8 text | no binaries, no vendored blobs |
| Total size | ≤ 200 KiB | bounds the blast radius |
| Path allowlist | `docs/**`, `android/app/src/main/java/com/aura/ai/**`, `android/app/src/test/java/com/aura/ai/**`, `app/**`, `components/**`, `lib/**`, `tools/**` | code and docs Aura may own |
| Path denylist | `.github/**`, `**/*.gradle*`, `gradle/**`, `**/*.keystore`, `**/*.jks`, `**/.env*`, `local.properties`, `**/AndroidManifest.xml`, `android/app/build/**` | build, identity and secret surface |
| Mode | `CREATE` only when the file does not exist; `MODIFY` only when it does | never silently overwrite |
| Content | valid UTF-8, no NUL bytes, ≤ 20 000 lines | text only |
| Rationale | non-empty | every write is explainable in the audit log |

The policy is the only place these bounds exist. Enforcement in the executor is a
re-check, never the original definition, so the two can be compared in tests.

### 3.2 `SelfDevelopmentWriteIntent` storage

One row per intent, keyed to the objective and the run, so a restart resumes rather than
replans. New columns on the existing run record (or its own table) for: branch, base
commit, rendered operations, diff summary, applied commit, rollback point, approval state.
Requires one schema migration from the current version.

### 3.3 `SelfDevelopmentWriteExecutor`

Ordered, checkpointed steps — the same shape as `SelfDevelopmentRunner`, which already
proves this pattern:

1. **Re-validate** the intent through `SelfDevelopmentWritePolicy` against the live pinned
   commit. A mismatch stops before any write.
2. **Read** each target file at the branch (`ICodingRepository.readFile`) and compare its
   hash with `expectedBaseSha`. Drift means the plan was made against different code →
   refused, not merged blindly.
3. **Apply** through `createFile` / `modifyFile` only. The repository interface already
   has these; no new network primitive is introduced.
4. **Inspect the real diff** with `getGitDiff(baseCommit, branch)`. Parse the changed paths
   and the added/removed line counts, then refuse and roll back if any path is outside the
   intent or the diff exceeds the operation budget. This is the check that catches a
   repository that applied something other than what was asked.
5. **Pin and verify** the written commit through the existing `SelfDevelopmentWorkspace`:
   resolve the new branch head, record it, run the tests and build against it. A failed
   verification does not make the write disappear — it triggers rollback (§3.4).
6. **Record** an audit row for every step with its real result.

### 3.4 Rollback

Rollback is content-based, not branch-based, because the branch is isolated and only Aura
writes to it:

- before applying, the executor stores each original file's content (or reads it again);
- rollback rewrites those originals through `modifyFile`, or `deleteFile` for files the
  intent created;
- rollback is verified with `getGitDiff(baseCommit, branch)` — an empty diff is the only
  accepted proof that the branch is back to its verified state;
- every rollback writes an audit row naming what was restored and why.

An abandoned `aura/self-dev-*` branch is never deleted automatically; it stays as visible
evidence, and deleting it remains an owner action.

### 3.5 Owner approval

Writes happen on an isolated branch that nothing reads, so applying one is not externally
consequential. Everything after it is:

- opening a pull request requires an explicit approval of the rendered diff;
- merging, deploying or installing anything is never performed by this capability;
- the approval names the commit, the branch, the file list and the verification result, so
  the owner approves a specific change rather than a category of change.

## 4. State machine

```
(read-only inspection) → BLOCKED with a proposal
        ↓ owner approves the write intent
WRITE_PLANNED → WRITE_APPLIED → WRITE_DIFF_CHECKED → WRITE_VERIFIED
                        ↓ any refusal or failed verification
                   WRITE_ROLLED_BACK (branch restored to its verified state)
        ↓ owner approves the diff
PR_OPENED  (terminal; merge is a human action)
```

The objective's own status is untouched by a write: a written change is verified evidence,
not a completed objective, and the follow-up evaluation objective still decides whether the
capability actually improved.

## 5. Required tests (deterministic, no network)

Policy unit tests, one per rule, each asserting the exact refusal reason:

- branch not `aura/self-dev-*` → refused;
- base commit different from the pinned commit → refused;
- six operations → refused; 64 KiB + 1 byte → refused;
- `.github/workflows/ci.yml` → refused; `**/AndroidManifest.xml` → refused;
- `CREATE` for an existing file, `MODIFY` for a missing one → refused;
- empty rationale → refused.

Executor tests over a scripted `ICodingRepository` (the same style as
`AutonomousMissionRepositoryTest`), proving:

- a valid intent writes exactly the planned files and opens no pull request;
- content drift between planning and applying leaves the branch untouched;
- a diff that contains an unplanned path triggers rollback and a recorded reason;
- failing tests after the write leave the branch restored and the run BLOCKED;
- a rollback whose diff is not empty is reported as a failure, never as success;
- the audit history contains one row per step and names every path touched.

## 6. Risks and mitigations

| Risk | Mitigation |
| --- | --- |
| A model produces a plausible but wrong change | tests and build on the written commit; owner approves the diff |
| The write touches something outside the plan | diff parse after applying; rollback |
| A branch name escapes the isolated namespace | branch shape is a policy rule and a re-check |
| Secrets or signing files are modified | denylist, and the files are never in the inspection set either |
| A retry double-applies | the intent is durable; an applied intent verifies instead of reapplying |
| A failed verification leaves broken code on the branch | rollback to originals, verified by an empty diff |

## 7. Delivery slices

- **W1** — `SelfDevelopmentWritePolicy` plus its unit tests. No I/O, no schema change.
- **W2** — intent storage and the apply/diff steps against the scripted repository.
- **W3** — rollback and its verification, still scripted.
- **W4** — owner-approved pull request, reusing the existing PR primitive.
- **W5** — one live run on a disposable repository, with the owner watching.

W1–W3 are local, offline and reversible. W4 is the first externally observable action and
requires per-action approval. W5 is acceptance, not development.

## 8. What stays true

- No write without an approved intent that names a pinned commit.
- No merge, deploy, install, or protected-branch write, ever, in this capability.
- A failed verification is reported as failed and rolled back — never as a successful
  self-modification.
- Every applied, refused and rolled-back step leaves a durable audit row with its reason.

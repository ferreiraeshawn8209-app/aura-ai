# Candidate workflow smoke check

- Prepared an isolated Android source snapshot and a local baseline commit.
- A temporary Kotlin comment produced a one-file patch and SHA-256 for review.
- Verification rejected a different SHA-256 before creating a baseline worktree or running a build.
- Candidate rollback restored the snapshot; `git diff` is clean.
- No app code was executed, installed, or copied to the working project by this smoke check.

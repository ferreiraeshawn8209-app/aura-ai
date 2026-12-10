package com.aura.ai.autonomy

/**
 * The single gate every self-development write must pass.
 *
 * This object is pure: it performs no I/O, no network access and no database access, so
 * its rules can be tested without a repository. The executor (a later slice) re-checks
 * the same policy against the live pinned commit; enforcement there is a re-check, never
 * the original definition, so the two can be compared in tests.
 *
 * A write is allowed only when every rule below holds. Each refusal names the rule it
 * failed, so the audit log and the owner can see exactly why a change was not applied.
 */
object SelfDevelopmentWritePolicy {
    /** The only two write modes. Existence of the file is decided by the caller's evidence. */
    enum class Mode { CREATE, MODIFY }

    data class Operation(
        val path: String,
        val content: String,
        /** Hash of the content the intent was planned from; blank for a file that did not exist. */
        val expectedBaseSha: String,
        val mode: Mode,
    )

    data class Intent(
        val objectiveId: Long,
        val branch: String,
        val baseCommit: String,
        val operations: List<Operation>,
        val rationale: String,
    )

    sealed interface Verdict {
        data object Allowed : Verdict
        data class Refused(val reason: String) : Verdict
    }

    private const val MAX_OPERATIONS = 5
    private const val MAX_FILE_BYTES = 64 * 1024
    private const val MAX_TOTAL_BYTES = 200 * 1024
    private const val MAX_LINES = 20_000

    private val branchRegex = Regex("^aura/self-dev-(\\d+)-[A-Za-z0-9][A-Za-z0-9-]*$")

    private val allowlist = listOf(
        "docs/**",
        "android/app/src/main/java/com/aura/ai/**",
        "android/app/src/test/java/com/aura/ai/**",
        "app/**",
        "components/**",
        "lib/**",
        "tools/**",
    )

    private val denylist = listOf(
        ".github/**",
        "**/*.gradle*",
        "gradle/**",
        "**/*.keystore",
        "**/*.jks",
        "**/.env*",
        "local.properties",
        "**/AndroidManifest.xml",
        "android/app/build/**",
    )

    /**
     * Decides whether [intent] may be applied.
     *
     * [pinnedCommit] is the commit the run is pinned to; the write is only valid against
     * that exact commit. [existingPaths] is the set of paths that already exist on the
     * branch; when it is empty the existence of a file is inferred from whether its
     * [Operation.expectedBaseSha] is blank, so the policy stays pure and testable.
     */
    fun check(
        intent: Intent,
        pinnedCommit: String?,
        existingPaths: Set<String> = emptySet(),
    ): Verdict {
        // Branch shape: aura/self-dev-<objectiveId>-<slug>, addressing no other branch.
        val branchMatch = branchRegex.matchEntire(intent.branch.trim())
        if (branchMatch == null || branchMatch.groupValues[1] != intent.objectiveId.toString()) {
            return Verdict.Refused(
                "the branch must be 'aura/self-dev-${intent.objectiveId}-<slug>', got '${intent.branch}'",
            )
        }

        // Base commit must be the run's pinned commit.
        val pinned = pinnedCommit?.trim().orEmpty()
        if (pinned.isEmpty()) {
            return Verdict.Refused("no pinned commit is available, so the write has no verified base")
        }
        if (intent.baseCommit.trim() != pinned) {
            return Verdict.Refused(
                "the intent's base commit ${intent.baseCommit.take(12)} does not match the " +
                    "pinned commit ${pinned.take(12)}",
            )
        }

        // Bounded change size.
        if (intent.operations.isEmpty()) {
            return Verdict.Refused("the intent contains no operations")
        }
        if (intent.operations.size > MAX_OPERATIONS) {
            return Verdict.Refused(
                "the intent has ${intent.operations.size} operations, more than the $MAX_OPERATIONS allowed",
            )
        }
        var totalBytes = 0
        for (operation in intent.operations) {
            val bytes = operation.content.toByteArray(Charsets.UTF_8).size
            if (bytes > MAX_FILE_BYTES) {
                return Verdict.Refused(
                    "'${operation.path}' is $bytes bytes, more than the $MAX_FILE_BYTES-byte per-file limit",
                )
            }
            totalBytes += bytes
            if (totalBytes > MAX_TOTAL_BYTES) {
                return Verdict.Refused(
                    "the intent totals $totalBytes bytes, more than the $MAX_TOTAL_BYTES-byte limit",
                )
            }
        }

        // Rationale is mandatory.
        if (intent.rationale.trim().isEmpty()) {
            return Verdict.Refused("the intent has no rationale")
        }

        // Per-operation path, mode and content rules.
        for (operation in intent.operations) {
            val path = operation.path
            if (path.isBlank() || path.startsWith("/") || path.contains("\\") ||
                path.split("/").any { it == ".." || it == "" }
            ) {
                return Verdict.Refused("'$path' is not a repository-relative path")
            }

            // Denylist first, then allowlist.
            if (denylist.any { globMatches(it, path) }) {
                return Verdict.Refused("'$path' is on the write denylist")
            }
            if (allowlist.none { globMatches(it, path) }) {
                return Verdict.Refused("'$path' is not on the write allowlist")
            }

            // Mode vs. existence.
            val exists = if (existingPaths.isNotEmpty()) {
                existingPaths.contains(path)
            } else {
                operation.expectedBaseSha.trim().isNotEmpty()
            }
            when (operation.mode) {
                Mode.CREATE -> if (exists) {
                    return Verdict.Refused("'$path' already exists, so it cannot be created")
                }
                Mode.MODIFY -> if (!exists) {
                    return Verdict.Refused("'$path' does not exist, so it cannot be modified")
                }
            }

            // Content must be text.
            val content = operation.content
            if (content.contains('\u0000')) {
                return Verdict.Refused("'$path' contains a NUL byte")
            }
            if (content != String(content.toByteArray(Charsets.UTF_8), Charsets.UTF_8)) {
                return Verdict.Refused("'$path' is not valid UTF-8 text")
            }
            val lines = content.split('\n').size
            if (lines > MAX_LINES) {
                return Verdict.Refused("'$path' has $lines lines, more than the $MAX_LINES limit")
            }
        }

        return Verdict.Allowed
    }

    private fun globMatches(pattern: String, path: String): Boolean =
        globToRegex(pattern).matches(path)

    private fun globToRegex(pattern: String): Regex {
        val sb = StringBuilder()
        var i = 0
        while (i < pattern.length) {
            when {
                pattern.startsWith("**", i) -> {
                    sb.append(".*")
                    i += 2
                }
                pattern[i] == '*' -> {
                    sb.append("[^/]*")
                    i++
                }
                else -> {
                    sb.append(Regex.escape(pattern[i].toString()))
                    i++
                }
            }
        }
        return Regex("^" + sb.toString() + "$")
    }
}

package com.aura.ai.autonomy

import com.aura.ai.coding.domain.repository.ICodingRepository
import javax.inject.Inject
import javax.inject.Singleton

/**
 * A strictly read-only inspection pass over the saved self-development repository. It reads
 * repository metadata, resolves the candidate branch and reads a small fixed set of text files,
 * then reports only what it actually saw:
 *
 * - a candidate branch GitHub refused to resolve becomes an [DevelopmentGapPolicy.SignalKind.UNVERIFIED_CANDIDATE];
 * - each open `TODO`/`FIXME`/`XXX`/`HACK` marker found in a file it read becomes an
 *   [DevelopmentGapPolicy.SignalKind.OPEN_MARKER] naming that file.
 *
 * A missing target, an unreadable repository or an unreadable file produces no signal, so a gap
 * can never be inferred from a read that did not happen. Nothing is dispatched, written or
 * deployed by this pass; build/test observations come from the stage pipeline instead.
 *
 * The pass records the exact refs it observed: the default branch head whose files it read and
 * the candidate commit it resolved. That is what lets a retry reuse this evidence only when the
 * workspace really is the same one — an unchanged objective or an unchanged pinned commit alone
 * proves nothing about the files, which live on the default branch. Resolving the base head
 * costs one extra read here and saves the branch resolution plus four file reads on a reuse.
 */
@Singleton
class DevelopmentGapInspection @Inject constructor(
    private val coding: ICodingRepository,
) {
    data class Report(
        val signals: List<DevelopmentGapPolicy.Signal>,
        /** What was actually read, for the durable decision log. */
        val summary: String,
        /** Default branch head the files were read at, or null when it could not be resolved. */
        val baseCommit: String? = null,
        /** Candidate branch commit, or null when no branch was named or it did not resolve. */
        val candidateCommit: String? = null,
        /**
         * True only when this pass is reusable evidence: the repository and its base head
         * resolved, a candidate branch resolved to a commit, and every inspection path was read.
         * A failed, partial or interrupted pass is never reusable, so a retry inspects again.
         */
        val complete: Boolean = false,
        /** True when recorded evidence was reused instead of reading the repository again. */
        val reused: Boolean = false,
        /** Why the repository was read, or why the recorded evidence could be reused. */
        val reason: String = "",
    )

    companion object {
        /** Files Aura may read without a directory listing; only these are ever inspected. */
        val INSPECTION_PATHS = listOf("README.md", "TODO.md", "docs/TODO.md", "docs/NEXT_STEPS.md")

        private const val MAX_MARKERS_PER_FILE = 5
        private val MARKER = Regex("(?im)\\b(TODO|FIXME|XXX|HACK)\\b[^\\n]*")
    }

    /**
     * The default branch head right now, or null when it could not be read.
     *
     * Used only to confirm that recorded evidence still describes the current files, so a failure
     * to read it means "cannot confirm" and the inspection runs — never "unchanged".
     */
    suspend fun baseHead(rawTarget: String): String? {
        val target = SelfDevelopmentTarget.parse(rawTarget).getOrNull() ?: return null
        val repository = coding.inspectRepository(target.owner, target.repo).getOrNull()
            ?: return null
        return coding.resolveCommit(target.owner, target.repo, repository.defaultBranch)
            .getOrNull()
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    }

    /** The report for a retry that reused [evidence] instead of reading the repository. */
    fun reusedReport(evidence: InspectionEvidencePolicy.Evidence, reason: String): Report = Report(
        signals = emptyList(),
        summary = "Reused the recorded read-only inspection of " +
            "base ${evidence.baseCommit.take(12)} and candidate " +
            "${evidence.candidateCommit.take(12)}, recorded at ${evidence.recordedAt}: $reason.",
        baseCommit = evidence.baseCommit,
        candidateCommit = evidence.candidateCommit,
        complete = true,
        reused = true,
        reason = reason,
    )

    /** [reason] is why this pass ran; it is recorded with the evidence rather than implied. */
    suspend fun inspect(
        rawTarget: String,
        candidateBranch: String? = null,
        reason: String = "",
    ): Report {
        val target = SelfDevelopmentTarget.parse(rawTarget).getOrElse {
            return Report(
                emptyList(),
                "No self-development workspace is configured, so no read-only inspection ran.",
                reason = reason,
            )
        }
        val repository = coding.inspectRepository(target.owner, target.repo).getOrElse { failure ->
            return Report(
                emptyList(),
                "Aura could not read ${target.owner}/${target.repo}: " +
                    "${failure.message ?: "unknown error"}. No gap was inferred.",
                reason = reason,
            )
        }
        val branch = repository.defaultBranch
        // The files are read on the default branch, so its head is what the evidence is about.
        val baseCommit = coding.resolveCommit(target.owner, target.repo, branch)
            .getOrNull()
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        val signals = mutableListOf<DevelopmentGapPolicy.Signal>()
        val notes = mutableListOf<String>()
        if (baseCommit == null) {
            notes += "the default branch head could not be resolved, so this pass is not reusable"
        }

        var candidateCommit: String? = null
        val branchName = candidateBranch?.trim()?.takeIf { it.isNotBlank() }
        if (branchName != null) {
            coding.resolveCommit(target.owner, target.repo, branchName).fold(
                onSuccess = {
                    candidateCommit = it.trim().takeIf(String::isNotEmpty)
                    notes += "candidate branch '$branchName' resolves to ${it.take(12)}"
                },
                onFailure = { failure ->
                    notes += "candidate branch '$branchName' could not be resolved"
                    signals += DevelopmentGapPolicy.Signal(
                        DevelopmentGapPolicy.SignalKind.UNVERIFIED_CANDIDATE,
                        "Candidate branch '$branchName' could not be resolved on " +
                            "${target.owner}/${target.repo}: ${failure.message ?: "unknown error"}",
                        path = branchName,
                    )
                },
            )
        }

        val read = mutableListOf<String>()
        val unreadable = mutableListOf<String>()
        var markers = 0
        for (path in INSPECTION_PATHS) {
            val content = coding.readFile(target.owner, target.repo, path, branch).getOrNull()
            if (content == null) {
                unreadable += path
                continue
            }
            read += path
            for (marker in MARKER.findAll(content).take(MAX_MARKERS_PER_FILE).map { it.value.trim().take(160) }) {
                if (marker.isBlank()) continue
                markers++
                signals += DevelopmentGapPolicy.Signal(
                    DevelopmentGapPolicy.SignalKind.OPEN_MARKER,
                    marker,
                    path,
                )
            }
        }

        val summary = buildString {
            append("Read-only inspection of ${target.owner}/${target.repo} on '$branch': ")
            append("read ${read.size}/${INSPECTION_PATHS.size} file(s)")
            if (read.isNotEmpty()) append(" (${read.joinToString()})")
            if (unreadable.isNotEmpty()) append("; not readable: ${unreadable.joinToString()}")
            append("; $markers open marker(s)")
            if (notes.isNotEmpty()) append("; ${notes.joinToString()}")
            append('.')
            if (reason.isNotEmpty()) append(" Why: $reason.")
        }
        return Report(
            signals = signals,
            summary = summary,
            baseCommit = baseCommit,
            candidateCommit = candidateCommit,
            // Every read must have succeeded: a file that could not be read might contain a
            // marker now, so evidence that skipped it can never stand in for a fresh read.
            complete = baseCommit != null && candidateCommit != null && unreadable.isEmpty(),
            reason = reason,
        )
    }
}

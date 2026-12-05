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
 */
@Singleton
class DevelopmentGapInspection @Inject constructor(
    private val coding: ICodingRepository,
) {
    data class Report(
        val signals: List<DevelopmentGapPolicy.Signal>,
        /** What was actually read, for the durable decision log. */
        val summary: String,
    )

    companion object {
        /** Files Aura may read without a directory listing; only these are ever inspected. */
        val INSPECTION_PATHS = listOf("README.md", "TODO.md", "docs/TODO.md", "docs/NEXT_STEPS.md")

        private const val MAX_MARKERS_PER_FILE = 5
        private val MARKER = Regex("(?im)\\b(TODO|FIXME|XXX|HACK)\\b[^\\n]*")
    }

    suspend fun inspect(rawTarget: String, candidateBranch: String? = null): Report {
        val target = SelfDevelopmentTarget.parse(rawTarget).getOrElse {
            return Report(
                emptyList(),
                "No self-development workspace is configured, so no read-only inspection ran.",
            )
        }
        val repository = coding.inspectRepository(target.owner, target.repo).getOrElse { failure ->
            return Report(
                emptyList(),
                "Aura could not read ${target.owner}/${target.repo}: " +
                    "${failure.message ?: "unknown error"}. No gap was inferred.",
            )
        }
        val branch = repository.defaultBranch
        val signals = mutableListOf<DevelopmentGapPolicy.Signal>()
        val notes = mutableListOf<String>()

        val branchName = candidateBranch?.trim()?.takeIf { it.isNotBlank() }
        if (branchName != null) {
            coding.resolveCommit(target.owner, target.repo, branchName).fold(
                onSuccess = { notes += "candidate branch '$branchName' resolves to ${it.take(12)}" },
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
            append(".")
        }
        return Report(signals, summary)
    }
}

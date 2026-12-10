package com.aura.ai.autonomy

import com.aura.ai.autonomy.SelfDevelopmentWritePolicy.Mode
import com.aura.ai.autonomy.SelfDevelopmentWritePolicy.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SelfDevelopmentWritePolicyTest {
    private val pinned = "abcdef1234567890abcdef1234567890abcdef12"
    private val branch = "aura/self-dev-7-harden-memory-search"

    private fun op(
        path: String = "docs/TODO.md",
        content: String = "# todo\n",
        expectedBaseSha: String = "",
        mode: Mode = Mode.MODIFY,
    ) = SelfDevelopmentWritePolicy.Operation(path, content, expectedBaseSha, mode)

    private fun intent(
        objectiveId: Long = 7L,
        branch: String = this.branch,
        baseCommit: String = pinned,
        operations: List<SelfDevelopmentWritePolicy.Operation> = listOf(op()),
        rationale: String = "fixes the observed gap",
    ) = SelfDevelopmentWritePolicy.Intent(objectiveId, branch, baseCommit, operations, rationale)

    private fun refused(v: Verdict): String = (v as Verdict.Refused).reason

    @Test
    fun allowedIntentPasses() {
        val v = SelfDevelopmentWritePolicy.check(
            intent(operations = listOf(op(mode = Mode.CREATE, expectedBaseSha = ""))),
            pinned,
            existingPaths = emptySet(),
        )
        assertTrue(v is Verdict.Allowed)
    }

    @Test
    fun branchNotIsolatedIsRefused() {
        val v = SelfDevelopmentWritePolicy.check(intent(branch = "main"), pinned)
        assertTrue(v is Verdict.Refused)
        assertTrue(refused(v).contains("branch must be"))
    }

    @Test
    fun branchWithWrongObjectiveIdIsRefused() {
        val v = SelfDevelopmentWritePolicy.check(intent(branch = "aura/self-dev-99-slug"), pinned)
        assertTrue(v is Verdict.Refused)
    }

    @Test
    fun baseCommitDifferentFromPinnedIsRefused() {
        val v = SelfDevelopmentWritePolicy.check(intent(baseCommit = "2222222222222222222222222222222222222222"), pinned)
        assertTrue(v is Verdict.Refused)
        assertTrue(refused(v).contains("does not match the pinned"))
    }

    @Test
    fun noPinnedCommitIsRefused() {
        val v = SelfDevelopmentWritePolicy.check(intent(), null)
        assertTrue(v is Verdict.Refused)
        assertTrue(refused(v).contains("no pinned commit"))
    }

    @Test
    fun sixOperationsIsRefused() {
        val ops = (1..6).map { op(path = "docs/f$it.md") }
        val v = SelfDevelopmentWritePolicy.check(intent(operations = ops), pinned, existingPaths = emptySet())
        assertTrue(v is Verdict.Refused)
        assertTrue(refused(v).contains("more than the 5"))
    }

    @Test
    fun oversizedFileIsRefused() {
        val big = "a".repeat(64 * 1024 + 1)
        val v = SelfDevelopmentWritePolicy.check(intent(operations = listOf(op(content = big))), pinned)
        assertTrue(v is Verdict.Refused)
        assertTrue(refused(v).contains("per-file limit"))
    }

    @Test
    fun oversizedTotalIsRefused() {
        val chunk = "a".repeat(64 * 1024)
        val ops = listOf(op(path = "docs/a.md", content = chunk), op(path = "docs/b.md", content = chunk),
            op(path = "docs/c.md", content = chunk), op(path = "docs/d.md", content = chunk))
        val v = SelfDevelopmentWritePolicy.check(intent(operations = ops), pinned)
        assertTrue(v is Verdict.Refused)
        assertTrue(refused(v).contains("total"))
    }

    @Test
    fun deniedPathGithubIsRefused() {
        val v = SelfDevelopmentWritePolicy.check(
            intent(operations = listOf(op(path = ".github/workflows/ci.yml"))), pinned)
        assertTrue(v is Verdict.Refused)
        assertTrue(refused(v).contains("denylist"))
    }

    @Test
    fun deniedPathManifestIsRefused() {
        val v = SelfDevelopmentWritePolicy.check(
            intent(operations = listOf(op(path = "android/app/src/main/AndroidManifest.xml"))), pinned)
        assertTrue(v is Verdict.Refused)
    }

    @Test
    fun deniedPathGradleIsRefused() {
        val v = SelfDevelopmentWritePolicy.check(
            intent(operations = listOf(op(path = "build.gradle.kts"))), pinned)
        assertTrue(v is Verdict.Refused)
    }

    @Test
    fun deniedPathEnvIsRefused() {
        val v = SelfDevelopmentWritePolicy.check(
            intent(operations = listOf(op(path = ".env.local"))), pinned)
        assertTrue(v is Verdict.Refused)
    }

    @Test
    fun deniedPathLocalPropertiesIsRefused() {
        val v = SelfDevelopmentWritePolicy.check(
            intent(operations = listOf(op(path = "local.properties"))), pinned)
        assertTrue(v is Verdict.Refused)
    }

    @Test
    fun notAllowlistedPathIsRefused() {
        val v = SelfDevelopmentWritePolicy.check(
            intent(operations = listOf(op(path = "secrets/foo.txt"))), pinned)
        assertTrue(v is Verdict.Refused)
        assertTrue(refused(v).contains("allowlist"))
    }

    @Test
    fun createForExistingFileIsRefused() {
        val v = SelfDevelopmentWritePolicy.check(
            intent(operations = listOf(op(mode = Mode.CREATE, expectedBaseSha = ""))),
            pinned,
            existingPaths = setOf("docs/TODO.md"),
        )
        assertTrue(v is Verdict.Refused)
        assertTrue(refused(v).contains("already exists"))
    }

    @Test
    fun createForExistingFileInferredIsRefused() {
        val v = SelfDevelopmentWritePolicy.check(
            intent(operations = listOf(op(mode = Mode.CREATE, expectedBaseSha = "abc123"))),
            pinned,
        )
        assertTrue(v is Verdict.Refused)
        assertTrue(refused(v).contains("already exists"))
    }

    @Test
    fun modifyForMissingFileIsRefused() {
        val v = SelfDevelopmentWritePolicy.check(
            intent(operations = listOf(op(mode = Mode.MODIFY, expectedBaseSha = ""))),
            pinned,
            existingPaths = setOf(),
        )
        assertTrue(v is Verdict.Refused)
        assertTrue(refused(v).contains("does not exist"))
    }

    @Test
    fun modifyForMissingFileInferredIsRefused() {
        val v = SelfDevelopmentWritePolicy.check(
            intent(operations = listOf(op(mode = Mode.MODIFY, expectedBaseSha = ""))),
            pinned,
        )
        assertTrue(v is Verdict.Refused)
        assertTrue(refused(v).contains("does not exist"))
    }

    @Test
    fun nulByteIsRefused() {
        val v = SelfDevelopmentWritePolicy.check(
            intent(operations = listOf(op(mode = Mode.CREATE, content = "a\u0000b"))), pinned)
        assertTrue(v is Verdict.Refused)
        assertTrue(refused(v).contains("NUL"))
    }

    @Test
    fun tooManyLinesIsRefused() {
        val content = (1..20001).joinToString("\n") { "x" }
        val v = SelfDevelopmentWritePolicy.check(
            intent(operations = listOf(op(mode = Mode.CREATE, content = content))), pinned)
        assertTrue(v is Verdict.Refused)
        assertTrue(refused(v).contains("lines"))
    }

    @Test
    fun emptyRationaleIsRefused() {
        val v = SelfDevelopmentWritePolicy.check(intent(rationale = "   "), pinned)
        assertTrue(v is Verdict.Refused)
        assertTrue(refused(v).contains("no rationale"))
    }

    @Test
    fun emptyOperationsIsAllowedByCountButRefusedAsEmpty() {
        // Empty intent is refused as containing no operations.
        val v = SelfDevelopmentWritePolicy.check(intent(operations = emptyList()), pinned)
        assertTrue(v is Verdict.Refused)
        assertTrue(refused(v).contains("no operations"))
    }

    @Test
    fun pathTraversalIsRefused() {
        val v = SelfDevelopmentWritePolicy.check(
            intent(operations = listOf(op(path = "docs/../secrets/x.md"))), pinned)
        assertTrue(v is Verdict.Refused)
    }

    @Test
    fun leadingSlashIsRefused() {
        val v = SelfDevelopmentWritePolicy.check(
            intent(operations = listOf(op(path = "/docs/TODO.md"))), pinned)
        assertTrue(v is Verdict.Refused)
    }
}

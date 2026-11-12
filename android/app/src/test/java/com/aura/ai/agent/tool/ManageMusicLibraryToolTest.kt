package com.aura.ai.agent.tool

import android.net.Uri
import com.aura.ai.music.DuplicateRemovalResult
import com.aura.ai.music.MusicFile
import com.aura.ai.music.MusicLibraryManager
import com.aura.ai.music.MusicScan
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class ManageMusicLibraryToolTest {
    @Test
    fun explicitRemovalRehashesViaManagerAndReportsVerificationScan() = runTest {
        val library = mock<MusicLibraryManager>()
        val keeper = musicFile("keeper.mp3")
        val duplicate = musicFile("copy.mp3")
        val before = MusicScan(listOf(keeper, duplicate), listOf(listOf(keeper, duplicate)))
        val after = MusicScan(listOf(keeper), emptyList())
        whenever(library.scan()).thenReturn(before, after)
        whenever(library.removeExtraDuplicates(before)).thenReturn(DuplicateRemovalResult(1, 0))

        val result = ManageMusicLibraryTool(library).execute(mapOf("action" to "remove_duplicates"))

        assertTrue(result.success)
        assertTrue(result.output.contains("Removed 1 of 1 extra exact duplicate"))
        assertTrue(result.output.contains("Verification scan"))
        assertTrue(result.output.contains("found 0 exact duplicate group(s)"))
        verify(library).removeExtraDuplicates(before)
    }

    @Test
    fun scanOnlyNeverInvokesRemoval() = runTest {
        val library = mock<MusicLibraryManager>()
        val keeper = musicFile("keeper.mp3")
        val duplicate = musicFile("copy.mp3")
        whenever(library.scan()).thenReturn(MusicScan(listOf(keeper, duplicate), listOf(listOf(keeper, duplicate))))

        val result = ManageMusicLibraryTool(library).execute(mapOf("action" to "scan_duplicates"))

        assertTrue(result.success)
        assertTrue(result.output.contains("Review and confirm removal"))
        assertFalse(result.output.contains("Removed 1"))
        org.mockito.kotlin.verify(library, org.mockito.kotlin.never()).removeExtraDuplicates(org.mockito.kotlin.any())
    }

    @Test(expected = CancellationException::class)
    fun cancellationIsNotTurnedIntoAnOrdinaryToolFailure() = runTest {
        val library = mock<MusicLibraryManager>()
        whenever(library.scan()).thenThrow(CancellationException("Stopped"))

        ManageMusicLibraryTool(library).execute(mapOf("action" to "scan_duplicates"))
    }

    private fun musicFile(name: String) = MusicFile(
        uri = mock<Uri>(),
        parentUri = mock<Uri>(),
        name = name,
        title = name.substringBeforeLast('.'),
        artist = "Test artist",
        genre = "Test genre",
        hash = "same-content-hash",
    )
}

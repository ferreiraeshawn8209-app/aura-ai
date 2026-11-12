package com.aura.ai.music

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DuplicateHashPolicyTest {
    @Test
    fun skipsHashingKnownUniqueSizes() {
        assertFalse(DuplicateHashPolicy.shouldHash(sizeBytes = 1234L, sameSizeFileCount = 1))
    }

    @Test
    fun hashesFilesWithMatchingSizesAsDuplicateCandidates() {
        assertTrue(DuplicateHashPolicy.shouldHash(sizeBytes = 1234L, sameSizeFileCount = 2))
    }

    @Test
    fun hashesFilesWhenTheirSizeIsUnknownOrInvalid() {
        assertTrue(DuplicateHashPolicy.shouldHash(sizeBytes = null, sameSizeFileCount = 0))
        assertTrue(DuplicateHashPolicy.shouldHash(sizeBytes = -1L, sameSizeFileCount = 0))
    }
}

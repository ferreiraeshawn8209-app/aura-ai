package com.aura.ai.music

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DuplicateRemovalPolicyTest {
    @Test
    fun `allows deleting an unchanged exact duplicate`() {
        assertTrue(
            DuplicateRemovalPolicy.stillExactDuplicate(
                keeperScannedHash = "same-hash",
                duplicateScannedHash = "same-hash",
                keeperCurrentHash = "same-hash",
                duplicateCurrentHash = "same-hash",
            ),
        )
    }

    @Test
    fun `skips if either file changed after the review scan`() {
        assertFalse(
            DuplicateRemovalPolicy.stillExactDuplicate(
                keeperScannedHash = "old-hash",
                duplicateScannedHash = "old-hash",
                keeperCurrentHash = "new-keeper-hash",
                duplicateCurrentHash = "old-hash",
            ),
        )
        assertFalse(
            DuplicateRemovalPolicy.stillExactDuplicate(
                keeperScannedHash = "old-hash",
                duplicateScannedHash = "old-hash",
                keeperCurrentHash = "old-hash",
                duplicateCurrentHash = "new-duplicate-hash",
            ),
        )
    }

    @Test
    fun `skips missing or unreadable content`() {
        assertFalse(
            DuplicateRemovalPolicy.stillExactDuplicate(
                keeperScannedHash = "same-hash",
                duplicateScannedHash = "same-hash",
                keeperCurrentHash = null,
                duplicateCurrentHash = "same-hash",
            ),
        )
        assertFalse(
            DuplicateRemovalPolicy.stillExactDuplicate(
                keeperScannedHash = "",
                duplicateScannedHash = "",
                keeperCurrentHash = "",
                duplicateCurrentHash = "",
            ),
        )
    }
}

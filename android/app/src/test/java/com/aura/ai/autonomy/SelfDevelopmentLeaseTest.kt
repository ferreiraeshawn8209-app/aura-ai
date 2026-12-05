package com.aura.ai.autonomy

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aura.ai.coding.domain.FailureClass
import com.aura.ai.data.local.T1000Database
import com.aura.ai.data.local.entity.SelfDevelopmentRunStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The atomic-claim guarantee, exercised against a real in-memory Room database rather than a
 * fake: the property being tested is that one SQL UPDATE decides ownership, so a mock cannot
 * demonstrate it. Robolectric runs the same Room and SQLite code the device runs.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class SelfDevelopmentLeaseTest {
    private lateinit var database: T1000Database
    private lateinit var store: SelfDevelopmentRunStore
    private lateinit var ledger: SelfDevelopmentLedger

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            RuntimeEnvironment.getApplication(),
            T1000Database::class.java,
        ).allowMainThreadQueries().build()
        store = RoomSelfDevelopmentRunStore(database.autonomousWorkDao())
        ledger = SelfDevelopmentLedger(store)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun onlyOneOfManySimultaneousAttemptsAcquiresTheSameRun() = runBlocking {
        val now = 1_000L

        // Overlapping WorkManager cycles and owner actions all reach this at once.
        val outcomes = (1..12).map { index ->
            async(Dispatchers.IO) {
                ledger.claim(OBJECTIVE, BRANCH, CAPABILITY, "attempt-$index", now)
            }
        }.awaitAll()

        val acquired = outcomes.filterIsInstance<SelfDevelopmentLedger.Claim.Acquired>()
        assertEquals(1, acquired.size)
        assertEquals(11, outcomes.count { it is SelfDevelopmentLedger.Claim.Busy })

        // Exactly one run row exists, and its lease names the attempt that won.
        val stored = database.autonomousWorkDao().runFor(OBJECTIVE)
        assertNotNull(stored)
        assertEquals(acquired.single().run.leaseOwner, stored!!.leaseOwner)
        assertEquals(now + SelfDevelopmentRunPolicy.LEASE_MS, stored.leaseUntil)
    }

    @Test
    fun aLeaseLeftByAKilledAttemptIsRecoverableOnceItExpires() = runBlocking {
        assertTrue(
            ledger.claim(OBJECTIVE, BRANCH, CAPABILITY, "attempt-a", 1_000L)
                is SelfDevelopmentLedger.Claim.Acquired,
        )

        // While the lease is live, a second attempt must not touch the run.
        assertEquals(
            SelfDevelopmentLedger.Claim.Busy,
            ledger.claim(OBJECTIVE, BRANCH, CAPABILITY, "attempt-b", 2_000L),
        )

        // A killed process never releases; the expiring lease is what lets the run recover.
        val recovered = ledger.claim(
            OBJECTIVE,
            BRANCH,
            CAPABILITY,
            "attempt-b",
            1_000L + SelfDevelopmentRunPolicy.LEASE_MS + 1,
        )
        assertTrue(recovered is SelfDevelopmentLedger.Claim.Acquired)
        assertEquals("attempt-b", database.autonomousWorkDao().runFor(OBJECTIVE)?.leaseOwner)
        // The recorded run was taken over, not duplicated.
        assertEquals(1, (recovered as SelfDevelopmentLedger.Claim.Acquired).run.starts)
    }

    @Test
    fun onlyTheOwningAttemptCanRenewOrReleaseTheLease() = runBlocking {
        val acquired = ledger.claim(OBJECTIVE, BRANCH, CAPABILITY, "attempt-a", 1_000L)
            as SelfDevelopmentLedger.Claim.Acquired

        // A different attempt cannot renew or release somebody else's lease.
        assertNull(ledger.renew(acquired.run.copy(leaseOwner = "attempt-b"), 2_000L))
        assertEquals(0, store.releaseRunLease(acquired.run.id, "attempt-b", 2_000L))

        val renewed = ledger.renew(acquired.run, 2_000L)
        assertNotNull(renewed)
        assertEquals(2_000L + SelfDevelopmentRunPolicy.LEASE_MS, renewed!!.leaseUntil)

        assertEquals(1, store.releaseRunLease(acquired.run.id, "attempt-a", 3_000L))
        // With the lease released, the next attempt starts immediately instead of waiting.
        assertTrue(
            ledger.claim(OBJECTIVE, BRANCH, CAPABILITY, "attempt-b", 4_000L)
                is SelfDevelopmentLedger.Claim.Acquired,
        )
    }

    @Test
    fun aFinishedRunIsNotLeftLookingBusyAndKeepsItsClassifiedStop() = runBlocking {
        val acquired = ledger.claim(OBJECTIVE, BRANCH, CAPABILITY, "attempt-a", 1_000L)
            as SelfDevelopmentLedger.Claim.Acquired
        val blocked = SelfDevelopmentRunPolicy.blocked(
            acquired.run,
            "Tests could not run (GitHub temporarily unavailable).",
            gap = null,
            now = 2_000L,
            failure = FailureClass.UNAVAILABLE,
        )

        ledger.finish(blocked)

        val stored = database.autonomousWorkDao().runFor(OBJECTIVE)
        assertNotNull(stored)
        // The lease is gone, so the owner's fresh-run override can start at once.
        assertNull(stored!!.leaseOwner)
        assertNull(stored.leaseUntil)
        assertEquals(SelfDevelopmentRunStatus.BLOCKED.name, stored.status)
        // The classification survives the round trip through the new columns.
        assertEquals(FailureClass.UNAVAILABLE.name, stored.failureKind)
        assertNull(stored.gapKind)
    }

    @Test
    fun aSupersededOwnerCannotWriteOrFinishTheRunItLost() = runBlocking {
        val acquired = ledger.claim(OBJECTIVE, BRANCH, CAPABILITY, "attempt-a", 1_000L)
            as SelfDevelopmentLedger.Claim.Acquired
        val pinned = requireNotNull(ledger.pin(acquired.run, SHA, 1_100L))

        // attempt-a's lease expires and another attempt takes the same run over.
        val taken = ledger.claim(
            OBJECTIVE,
            BRANCH,
            CAPABILITY,
            "attempt-b",
            1_000L + SelfDevelopmentRunPolicy.LEASE_MS + 1,
        ) as SelfDevelopmentLedger.Claim.Acquired
        assertEquals(acquired.run.id, taken.run.id)

        // attempt-a still holds a copy that says it owns the run. Every write is owner-checked,
        // so none of them can land on attempt-b's row.
        val now = 9_000L
        assertNull(ledger.recordTests(pinned, "5/5 passed", now))
        assertNull(ledger.recordBuild(pinned, "build passed", now))
        assertNull(ledger.resume(pinned, now))
        assertNull(ledger.renew(pinned, now))
        assertFalse(ledger.finish(SelfDevelopmentRunPolicy.blocked(pinned, "stale stop", gap = null, now = now)))

        val stored = database.autonomousWorkDao().runFor(OBJECTIVE)
        assertNotNull(stored)
        assertEquals(SelfDevelopmentRunStatus.RUNNING.name, stored!!.status)
        assertEquals("", stored.testResult)
        assertEquals("", stored.buildResult)
        assertEquals("", stored.lastError)
        // The attempt that actually owns the run is untouched by the stale one.
        assertEquals("attempt-b", stored.leaseOwner)
        assertEquals(SHA, stored.candidateSha)
    }

    private companion object {
        const val SHA = "abcdef1234567890abcdef1234567890abcdef12"
        const val OBJECTIVE = 41L
        const val BRANCH = "aura/self-dev-41-harden-memory-search"
        const val CAPABILITY = "harden-memory-search"
    }
}

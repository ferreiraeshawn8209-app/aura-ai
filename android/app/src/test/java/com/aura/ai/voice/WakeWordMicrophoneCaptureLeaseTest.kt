package com.aura.ai.voice

import kotlinx.coroutines.async
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeWordMicrophoneCaptureLeaseTest {
    @Test
    fun micButtonCanStartImmediatelyWhenWakeCaptureIsAlreadyReleased() = runTest {
        val lease = WakeWordMicrophoneCaptureLease()

        assertTrue(lease.awaitRelease(timeoutMs = 500))
    }

    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun waitsForAllActiveCapturesToReleaseBeforeStartingDictation() = runTest {
        val lease = WakeWordMicrophoneCaptureLease()
        lease.captureStarted()
        lease.captureStarted()

        val waitForRelease = async { lease.awaitRelease(timeoutMs = 500) }
        runCurrent()

        assertFalse(waitForRelease.isCompleted)
        lease.captureReleased()
        assertFalse(lease.awaitRelease(timeoutMs = 100))
        lease.captureReleased()
        assertTrue(waitForRelease.await())
    }

    @Test
    fun reportsWhenWakeCaptureDoesNotReleaseInTime() = runTest {
        val lease = WakeWordMicrophoneCaptureLease()
        lease.captureStarted()

        assertFalse(lease.awaitRelease(timeoutMs = 100))
    }
}

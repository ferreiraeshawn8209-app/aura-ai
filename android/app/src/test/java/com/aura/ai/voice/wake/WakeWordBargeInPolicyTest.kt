package com.aura.ai.voice.wake

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeWordBargeInPolicyTest {
    @Test
    fun doesNotCaptureSpeechWhileTheModelIsStillGeneratingTheAnswer() {
        val policy = WakeWordBargeInPolicy()

        assertFalse(policy.canCaptureInterruption(finalReplyPlaybackActive = false, responsePausedForBargeIn = false))
    }

    @Test
    fun doesNotCaptureInterruptionOutsideFinalPlaybackOrPausedPlayback() {
        val policy = WakeWordBargeInPolicy()

        assertFalse(policy.canCaptureInterruption(finalReplyPlaybackActive = false, responsePausedForBargeIn = false))
    }

    @Test
    fun permitsInterruptionWhileAuraIsSpeaking() {
        val policy = WakeWordBargeInPolicy()

        assertTrue(policy.canCaptureInterruption(finalReplyPlaybackActive = true, responsePausedForBargeIn = false))
    }

    @Test
    fun keepsCapturingSpeechWhileAReplyIsPausedForInterruptionConfirmation() {
        val policy = WakeWordBargeInPolicy()

        assertTrue(policy.canCaptureInterruption(finalReplyPlaybackActive = false, responsePausedForBargeIn = true))
    }

    @Test
    fun waitsForAStablePartialBeforePausingSpeech() {
        val policy = WakeWordBargeInPolicy()

        assertFalse(policy.shouldPauseFor("turn", likelySpeechEcho = false))
        assertTrue(policy.shouldPauseFor("turn the music down", likelySpeechEcho = false))
    }

    @Test
    fun repeatedShortInterruptionCanPauseSpeech() {
        val policy = WakeWordBargeInPolicy()

        assertFalse(policy.shouldPauseFor("no", likelySpeechEcho = false))
        assertTrue(policy.shouldPauseFor("no", likelySpeechEcho = false))
    }

    @Test
    fun echoedSpeechAndHesitationsDoNotPause() {
        val policy = WakeWordBargeInPolicy()

        assertFalse(policy.shouldPauseFor("please call me", likelySpeechEcho = true))
        assertFalse(policy.shouldPauseFor("um", likelySpeechEcho = false))
        assertFalse(policy.shouldPauseFor("um", likelySpeechEcho = false))
    }

    @Test
    fun unrelatedPartialsNeedTheirOwnConfirmation() {
        val policy = WakeWordBargeInPolicy()

        assertFalse(policy.shouldPauseFor("play", likelySpeechEcho = false))
        assertFalse(policy.shouldPauseFor("turn", likelySpeechEcho = false))
        assertTrue(policy.shouldPauseFor("turn it down", likelySpeechEcho = false))
    }

    @Test
    fun echoedShortWordsAndCorrectionPhrasesDoNotBypassEchoFiltering() {
        val policy = WakeWordBargeInPolicy()

        assertFalse(policy.shouldPauseFor("no", likelySpeechEcho = true))
        assertFalse(policy.shouldPauseFor("no, check", likelySpeechEcho = true))
        assertFalse(policy.shouldPauseFor("stop talking now", likelySpeechEcho = true))
    }

    @Test
    fun echoedNoProblemDoesNotPauseAura() {
        val policy = WakeWordBargeInPolicy()

        assertFalse(policy.shouldPauseFor("no problem", likelySpeechEcho = true))
        assertFalse(policy.shouldPauseFor("no problem", likelySpeechEcho = true))
    }

    @Test
    fun resumesReplyWhenFinalRecognitionConfirmsEchoAfterPartialPausedIt() {
        val policy = WakeWordBargeInPolicy()

        assertTrue(policy.shouldResumeReplyAfterFinalResult(likelySpeechEcho = true, matchedCommand = false))
    }

    @Test
    fun resumesReplyWhenPartialWasOnlyBackgroundNoise() {
        val policy = WakeWordBargeInPolicy()

        assertTrue(policy.shouldResumeReplyAfterFinalResult(likelySpeechEcho = false, matchedCommand = false))
    }

    @Test
    fun keepsReplyPausedForAnActualInterruption() {
        val policy = WakeWordBargeInPolicy()

        assertFalse(policy.shouldResumeReplyAfterFinalResult(likelySpeechEcho = false, matchedCommand = true))
    }

    @Test
    fun echoAfterPartialPauseResumesTheCurrentReplyInsteadOfTreatingItAsACommand() {
        val policy = WakeWordBargeInPolicy()

        assertTrue(
            policy.shouldResolvePausedBargeInAsEcho(
                commandActive = true,
                responsePausedForBargeIn = true,
                likelySpeechEcho = true,
            ),
        )
        assertFalse(
            policy.shouldResolvePausedBargeInAsEcho(
                commandActive = true,
                responsePausedForBargeIn = true,
                likelySpeechEcho = false,
            ),
        )
        assertFalse(
            policy.shouldResolvePausedBargeInAsEcho(
                commandActive = false,
                responsePausedForBargeIn = true,
                likelySpeechEcho = true,
            ),
        )
    }
}

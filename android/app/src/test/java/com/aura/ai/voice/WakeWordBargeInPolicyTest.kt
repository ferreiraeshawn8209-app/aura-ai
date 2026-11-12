package com.aura.ai.voice

import com.aura.ai.voice.wake.WakeWordBargeInPolicy
import com.aura.ai.voice.wake.WakePhraseResult
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeWordBargeInPolicyTest {
    @Test
    fun stopPhraseThatMatchesAuraSpeechDoesNotInterrupt() {
        val policy = WakeWordBargeInPolicy()

        assertFalse(policy.shouldPauseFor("stop", likelySpeechEcho = true))
        assertFalse(policy.shouldPauseFor("stop", likelySpeechEcho = true))
    }

    @Test
    fun correctionPhraseThatMatchesAuraSpeechDoesNotInterrupt() {
        val policy = WakeWordBargeInPolicy()

        assertFalse(policy.shouldPauseFor("no, check", likelySpeechEcho = true))
        assertFalse(policy.shouldPauseFor("no, check", likelySpeechEcho = true))
    }

    @Test
    fun ordinaryTranscriptMatchingAuraSpeechIsStillFiltered() {
        val policy = WakeWordBargeInPolicy()

        assertFalse(policy.shouldPauseFor("that sounds good", likelySpeechEcho = true))
        assertFalse(policy.shouldPauseFor("that sounds good", likelySpeechEcho = true))
    }

    @Test
    fun unrelatedUserSpeechStillRequiresStableConsecutivePartials() {
        val policy = WakeWordBargeInPolicy()

        assertFalse(policy.shouldPauseFor("play that song", likelySpeechEcho = false))
        assertTrue(policy.shouldPauseFor("play that song", likelySpeechEcho = false))
    }

    @Test
    fun shortStopPhraseCanStillInterruptWhenItDoesNotEchoAura() {
        val policy = WakeWordBargeInPolicy()

        assertFalse(policy.shouldPauseFor("stop", likelySpeechEcho = false))
        assertTrue(policy.shouldPauseFor("stop", likelySpeechEcho = false))
    }

    @Test
    fun finalUserCommandIsNotMistakenForNoiseAfterAuraPauses() {
        val policy = WakeWordBargeInPolicy()

        assertFalse(
            policy.shouldResumeReplyAfterFinalResult(
                result = WakePhraseResult.Command("check the weather"),
                likelySpeechEcho = false,
            ),
        )
    }

    @Test
    fun finalNoMatchResumesReplyAfterFalseBargeIn() {
        val policy = WakeWordBargeInPolicy()

        assertTrue(
            policy.shouldResumeReplyAfterFinalResult(
                result = WakePhraseResult.NoMatch,
                likelySpeechEcho = false,
            ),
        )
    }

    @Test
    fun wakeAndSleepCommandsRemainConfirmedInterruptions() {
        val policy = WakeWordBargeInPolicy()

        assertFalse(policy.shouldResumeReplyAfterFinalResult(WakePhraseResult.AwaitingCommand, false))
        assertFalse(policy.shouldResumeReplyAfterFinalResult(WakePhraseResult.Sleeping, false))
    }
}

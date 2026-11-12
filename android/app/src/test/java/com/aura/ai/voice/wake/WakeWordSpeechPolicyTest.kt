package com.aura.ai.voice.wake

import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeWordSpeechPolicyTest {
    @Test
    fun doesNotHandAnAwaitingPartialToTheSecondRecognizerDuringWakeAcknowledgement() {
        assertFalse(WakeWordSpeechPolicy.mayHandOffCommandPartial(awaitingCommand = true, wakeAcknowledgementActive = true))
    }

    @Test
    fun handsAnAwaitingPartialToTheSecondRecognizerAfterAcknowledgement() {
        assertTrue(WakeWordSpeechPolicy.mayHandOffCommandPartial(awaitingCommand = true, wakeAcknowledgementActive = false))
    }

    @Test
    fun handsTheFirstPostWakeWordsToAndroidRecognitionAndKeepsThemAsPrefix() {
        assertTrue(
            WakeWordSpeechPolicy.shouldHandOffCommandPartial(
                awaitingCommand = true,
                wakeAcknowledgementActive = false,
                commandPrefix = "what is five",
            ),
        )
    }

    @Test
    fun waitsForTwoCommandWordsBeforeHandingOffSoThePrefixHasUsefulContext() {
        assertFalse(
            WakeWordSpeechPolicy.shouldHandOffCommandPartial(
                awaitingCommand = true,
                wakeAcknowledgementActive = false,
                commandPrefix = "what",
            ),
        )
        assertTrue(
            WakeWordSpeechPolicy.shouldHandOffCommandPartial(
                awaitingCommand = true,
                wakeAcknowledgementActive = false,
                commandPrefix = "what is",
            ),
        )
    }

    @Test
    fun keepsACompleteLocalCommandOnTheWakeRecognizerInsteadOfCuttingItOffForHandoff() {
        assertFalse(
            WakeWordSpeechPolicy.shouldHandOffCommandPartial(
                awaitingCommand = true,
                wakeAcknowledgementActive = false,
                commandPrefix = "what is five plus five",
                completeDeterministicCommand = true,
            ),
        )
        assertTrue(
            WakeWordSpeechPolicy.shouldHandOffCommandPartial(
                awaitingCommand = true,
                wakeAcknowledgementActive = false,
                commandPrefix = "what is five",
                completeDeterministicCommand = false,
            ),
        )
    }

    @Test
    fun doesNotHandOffBeforeACommandWordOrDuringWakeAcknowledgement() {
        assertFalse(
            WakeWordSpeechPolicy.shouldHandOffCommandPartial(
                awaitingCommand = true,
                wakeAcknowledgementActive = false,
                commandPrefix = "",
            ),
        )
        assertFalse(
            WakeWordSpeechPolicy.shouldHandOffCommandPartial(
                awaitingCommand = true,
                wakeAcknowledgementActive = true,
                commandPrefix = "what is five",
            ),
        )
    }

    @Test
    fun neverCapturesCommandPartialsBeforeTheWakePhrase() {
        assertFalse(WakeWordSpeechPolicy.mayHandOffCommandPartial(awaitingCommand = false, wakeAcknowledgementActive = false))
    }

    @Test
    fun preservesTheUserCommandPrefixWhenTheyInterruptTheWakeAcknowledgement() {
        assertEquals(
            "Check the weather",
            WakeWordSpeechPolicy.commandPrefixAfterAcknowledgementInterruption(
                "I'm listening. Go ahead. Check the weather",
            ),
        )
    }

    @Test
    fun preservesACommandFinalizedBeforeTheAcknowledgementFinishes() {
        assertEquals(
            "What's the weather?",
            WakeWordSpeechPolicy.commandPrefixAfterAcknowledgementResult(
                transcript = "I'm listening. Go ahead. What's the weather?",
                likelySpeechEcho = false,
            ),
        )
    }

    @Test
    fun supportsTheRecognizerTranscribingTheAcknowledgementAsIAmListening() {
        assertEquals(
            "Check the weather",
            WakeWordSpeechPolicy.commandPrefixAfterAcknowledgementResult(
                transcript = "I am listening. Go ahead. Check the weather",
                likelySpeechEcho = false,
            ),
        )
    }

    @Test
    fun doesNotHandTheAcknowledgementsOwnSpeechBackAsACommand() {
        assertEquals(
            null,
            WakeWordSpeechPolicy.commandPrefixAfterAcknowledgementResult(
                transcript = "I'm listening. Go ahead.",
                likelySpeechEcho = true,
            ),
        )
    }
}

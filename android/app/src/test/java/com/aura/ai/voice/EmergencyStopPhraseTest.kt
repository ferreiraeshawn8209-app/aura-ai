package com.aura.ai.voice

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmergencyStopPhraseTest {
    @Test
    fun theExactOwnerPhraseMatches() {
        listOf(
            "STOP KULTURE AURA",
            "Stop Kulture Aura.",
            "  STOP\tKULTURE\nAURA!  ",
        ).forEach { transcript ->
            assertTrue("expected '$transcript' to stop Aura", EmergencyStopPhrase.matches(transcript))
        }
    }

    @Test
    fun writtenTextRejectsTheRecogniserSpellingAndFragments() {
        // Written text keeps the owner's K. A request that merely writes the words
        // must reach the model, which is why the strict matcher will not take a C.
        listOf(
            "stop culture aura",
            "stop kulture",
            "stop",
            "   ",
        ).forEach { transcript ->
            assertFalse("expected '$transcript' not to stop Aura", EmergencyStopPhrase.matches(transcript))
        }
    }

    @Test
    fun thePhraseInsideALongerRequestDoesNotStopAura() {
        // One word before and one word after: the whole-utterance rule rejects both.
        listOf(
            "please stop kulture aura",
            "stop kulture aura now",
        ).forEach { transcript ->
            assertFalse("expected '$transcript' not to stop Aura", EmergencyStopPhrase.matches(transcript))
        }
    }

    @Test
    fun theOfflineRecogniserSpellingOfTheCoinedWordStillStopsAura() {
        // The bundled Vosk graph has no "kulture", so standby recognition can only
        // produce the spoken form as "culture". That must still halt Aura.
        listOf(
            "stop culture aura",
            "STOP CULTURE AURA!",
            "stop kulture aura",
        ).forEach { transcript ->
            assertTrue(
                "expected spoken '$transcript' to stop Aura",
                EmergencyStopPhrase.matchesSpoken(transcript),
            )
        }
    }

    @Test
    fun aRecognisedNearMissStillDoesNotStopAura() {
        // The tolerance covers one word, never the sentence: extra words, fragments
        // and a different middle word stay with the model.
        listOf(
            "stop culture aura now",
            "stop culture",
            "stop colour aura",
        ).forEach { transcript ->
            assertFalse(
                "expected spoken '$transcript' not to stop Aura",
                EmergencyStopPhrase.matchesSpoken(transcript),
            )
        }
    }
}

package com.aura.ai.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechEchoMatcherTest {
    @Test
    fun recognizesACompletePhraseInsideTheCurrentSpokenSegment() {
        assertTrue(
            SpeechEchoMatcher.isLikelyEcho(
                "I can help with that. What would you like me to do?",
                "I can help with that",
            ),
        )
    }

    @Test
    fun toleratesOneMisheardWordWhenMostOfThePhraseMatches() {
        assertTrue(
            SpeechEchoMatcher.isLikelyEcho(
                "I can help you with that",
                "I can hear you with that",
            ),
        )
    }

    @Test
    fun recognizesATwoWordEchoWhenRecognitionSkippedTheWordBetweenThem() {
        assertTrue(
            SpeechEchoMatcher.isLikelyEcho(
                "I can help you with that",
                "I help",
            ),
        )
    }

    @Test
    fun recognizesShortEchoWhenSpeechRecognitionDropsTheContractionApostrophe() {
        assertTrue(SpeechEchoMatcher.isLikelyEcho("I'm on it.", "im on"))
    }

    @Test
    fun recognizesShortEchoWhenSpeechRecognitionExpandsTheContraction() {
        assertTrue(SpeechEchoMatcher.isLikelyEcho("I'm on it.", "I am on it"))
    }

    @Test
    fun doesNotRejectATwoWordInterruptionThatSharesOnlyOneWordWithAura() {
        assertFalse(
            SpeechEchoMatcher.isLikelyEcho(
                "I can help you with that",
                "help me",
            ),
        )
    }

    @Test
    fun doesNotTreatAnUnrelatedUserInterruptionAsEcho() {
        assertFalse(
            SpeechEchoMatcher.isLikelyEcho(
                "I can help you with that",
                "play the next song please",
            ),
        )
    }

    @Test
    fun recognizesALateTranscriptBrieflyAfterPlaybackStops() {
        var now = 10_000L
        val reference = RecentSpeechEchoReference(nowMs = { now }, retentionMs = 3_000)
        reference.playbackStarted("Aura is checking that now")

        assertEquals(
            "Aura is checking that now",
            reference.forRecognition(activeSpeechText = "Aura is checking that now"),
        )
        reference.playbackStopped("Aura is checking that now")
        assertEquals("Aura is checking that now", reference.forRecognition(activeSpeechText = ""))

        now += 3_001
        assertEquals("", reference.forRecognition(activeSpeechText = ""))
    }
}

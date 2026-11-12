package com.aura.ai.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class HandsFreeTranscriptMergerTest {
    @Test
    fun prefersTheStrongerTranscriptWhenItStartsWithTheSameWords() {
        assertEquals(
            "What time is it",
            HandsFreeTranscriptMerger.merge("what time", "What time is it"),
        )
    }

    @Test
    fun preservesTheLiveTranscriptWhenTheFinalIsAnAbruptPrefix() {
        assertEquals(
            "open the music folder",
            HandsFreeTranscriptMerger.merge("open the music folder", "open the"),
        )
    }

    @Test
    fun keepsTheFullestPartialUntilAFinalTranscriptArrives() {
        assertEquals(
            "please check my website",
            HandsFreeTranscriptMerger.bestPartial("please check", "please check my website"),
        )
        assertEquals(
            "please check my website",
            HandsFreeTranscriptMerger.bestPartial("please check my website", "please check"),
        )
    }

    @Test
    fun usesTheFinalTranscriptInsteadOfAppendingWordsFromAnIncorrectPreview() {
        assertEquals(
            "please check the weather tomorrow",
            HandsFreeTranscriptMerger.preferFinalHypothesis(
                liveHypothesis = "please check my website tomorrow",
                finalTranscript = "please check the weather tomorrow",
            ),
        )
    }

    @Test
    fun keepsTheLiveWordsWhenTheFinalTranscriptIsAnExactTruncatedPrefix() {
        assertEquals(
            "please open the music folder",
            HandsFreeTranscriptMerger.preferFinalHypothesis(
                liveHypothesis = "please open the music folder",
                finalTranscript = "please open the",
            ),
        )
    }

    @Test
    fun allowsASameLengthFinalTranscriptToCorrectTheLiveHypothesis() {
        assertEquals(
            "open the map",
            HandsFreeTranscriptMerger.merge("open the app", "open the map"),
        )
    }

    @Test
    fun selectsTheFinalAlternativeThatBestMatchesTheLiveHypothesis() {
        assertEquals(
            "book a table for three at eight",
            HandsFreeTranscriptMerger.selectFinal(
                candidates = listOf("book a ticket for free", "book a table for three at eight", "book table for six"),
                liveHypothesis = "book a table for three",
            ),
        )
    }

    @Test
    fun keepsTheRecognizerRankedFirstAlternativeWhenThereIsNoLiveHypothesis() {
        assertEquals(
            "open the music folder",
            HandsFreeTranscriptMerger.selectFinal(
                candidates = listOf("open the music folder", "open my music"),
                liveHypothesis = "",
            ),
        )
    }

    @Test
    fun prefersAnAlternativeThatMatchesAProvenLocalArithmeticCommand() {
        assertEquals(
            "what he's five plus five",
            HandsFreeTranscriptMerger.selectFinal(
                candidates = listOf("what's fabulous five", "what he's five plus five"),
                liveHypothesis = "what's fabulous five",
                preferredCommandMatch = { com.aura.ai.agent.SimpleArithmeticCommandRouter.answer(it) != null },
            ),
        )
    }

    @Test
    fun keepsACompleteFastCommandWhenAndroidFinalIsTruncated() {
        val command = HandsFreeTranscriptMerger.selectDeterministicCommand(
            offlinePrefix = "what is five plus five",
            candidates = listOf("what is five plus"),
            liveHypothesis = "what is five plus",
            matchesCommand = { com.aura.ai.agent.SimpleArithmeticCommandRouter.answer(it) != null },
        )

        assertEquals(
            "10",
            command?.let(com.aura.ai.agent.SimpleArithmeticCommandRouter::answer),
        )
    }

    @Test
    fun reconstructsFastCommandFromOverlappingWakeAndPartialWords() {
        val command = HandsFreeTranscriptMerger.selectDeterministicCommand(
            offlinePrefix = "what is five plus",
            candidates = emptyList(),
            liveHypothesis = "five plus five",
            matchesCommand = { com.aura.ai.agent.SimpleArithmeticCommandRouter.answer(it) != null },
        )

        assertEquals(
            "10",
            command?.let(com.aura.ai.agent.SimpleArithmeticCommandRouter::answer),
        )
    }

    @Test
    fun usesAStrongWordOverlapInsteadOfDuplicatingARephrasedFinal() {
        assertEquals(
            "please check weather tomorrow",
            HandsFreeTranscriptMerger.merge("check the weather tomorrow", "please check weather tomorrow"),
        )
    }

    @Test
    fun joinsOfflineBeginningWhenPlatformRecognitionStartsMidSentence() {
        assertEquals(
            "please open maps",
            HandsFreeTranscriptMerger.merge("please open", "open maps"),
        )
    }

    @Test
    fun joinsWhenThereIsNoRecognizedOverlap() {
        assertEquals(
            "what time is it",
            HandsFreeTranscriptMerger.merge("what time", "is it"),
        )
    }

    @Test
    fun recoversArithmeticWhenThePostWakeRecognizerDropsTheShortCopula() {
        val merged = HandsFreeTranscriptMerger.merge("what", "5 plus 5")
        assertEquals("10", com.aura.ai.agent.FastVoiceCommandRouter.answer(merged))
    }

    @Test
    fun doesNotUseAnIncompleteOneWordPreviewAsFallback() {
        assertEquals("", HandsFreeTranscriptMerger.fallback("weather"))
        assertEquals("check the weather", HandsFreeTranscriptMerger.fallback("check the weather"))
    }

    @Test
    fun acceptsAOneWordPartialOnlyAfterSpeechHasEnded() {
        assertEquals("stop", HandsFreeTranscriptMerger.partialIfUsable("stop", speechEnded = true))
        assertEquals("", HandsFreeTranscriptMerger.partialIfUsable("stop", speechEnded = false))
    }

    @Test
    fun requiresMultipleWordsWhenRecoveringBeforeEndOfSpeech() {
        assertEquals(
            "tell me the time",
            HandsFreeTranscriptMerger.partialIfUsable("tell me the time", speechEnded = false),
        )
        assertEquals("tell me", HandsFreeTranscriptMerger.partialIfUsable("tell me", speechEnded = false))
        assertEquals("", HandsFreeTranscriptMerger.partialIfUsable("time", speechEnded = false))
    }
}

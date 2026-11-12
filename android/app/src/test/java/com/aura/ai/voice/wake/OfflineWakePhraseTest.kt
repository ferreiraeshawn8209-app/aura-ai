package com.aura.ai.voice.wake

import com.aura.ai.agent.ClockCommandRouter
import org.junit.Assert.*
import org.junit.Test
import java.time.ZonedDateTime

class OfflineWakePhraseTest {
    @Test fun yoYoYoIsTheOnlyWakePhraseAndKeepsItsCommand() {
        assertTrue(WakePhraseMatcher.matches("yo, yo, yo"))
        assertEquals("open music", WakePhraseMatcher.strip("yo yo yo, open music"))
        assertTrue(WakePhraseMatcher.matches("yoh, yoh, yoh"))
        assertTrue(WakePhraseMatcher.matches("yoyoyo"))
        assertTrue(WakePhraseMatcher.matches("yeah, yeah, yeah"))
        assertTrue(WakePhraseMatcher.matches("yahyahyah"))
        assertEquals("what time is it", WakePhraseMatcher.strip("yoyoyo, what time is it"))
        assertFalse(WakePhraseMatcher.matches("hey aura"))
        assertFalse(WakePhraseMatcher.matches("yeah, yeah"))
        assertEquals("hey aura, open music", WakePhraseMatcher.strip("hey aura, open music"))
        assertFalse(WakePhraseMatcher.matches("hey t one thousand"))
    }
    @Test fun mentionOfTheNameWithoutHeyDoesNotWake() {
        assertFalse(WakePhraseMatcher.matches("aura can help"))
        assertFalse(WakePhraseMatcher.matches("t one thousand"))
    }

    @Test fun combinesTheThreeYoWakeWordsAcrossRecognitionResults() {
        val session = WakePhraseSession()

        assertEquals(WakePhraseResult.NoMatch, session.onFinalResults(listOf("yo")))
        assertEquals(WakePhraseResult.NoMatch, session.onFinalResults(listOf("yo")))
        assertEquals(WakePhraseResult.AwaitingCommand, session.onFinalResults(listOf("yo")))
        assertEquals(WakePhraseResult.Command("open music"), session.onFinalResults(listOf("open music")))
    }

    @Test fun selectsARecognizerAlternativeThatContainsTheWakePhraseInStandby() {
        val session = WakePhraseSession()

        assertEquals(
            WakePhraseResult.Command("what is 5 plus 5"),
            session.onFinalResults(
                listOf("what is 5 plus 5", "yeah, yeah, yeah, what is 5 plus 5"),
            ),
        )
    }

    @Test fun fullPartialWakePhraseOpensTheCommandWindowBeforeTheFinalResult() {
        val session = WakePhraseSession()

        assertTrue(session.onPartialResults("Yo, yo, yo"))
        assertTrue(session.isAwaitingCommand)
        assertEquals(
            WakePhraseResult.Command("what time is it"),
            session.onFinalResults(listOf("what time is it")),
        )
    }

    @Test fun incompletePartialWakePhraseDoesNotOpenTheCommandWindow() {
        val session = WakePhraseSession()

        assertFalse(session.onPartialResults("yo yo"))
        assertEquals(WakePhraseResult.NoMatch, session.onFinalResults(listOf("yo yo")))
    }

    @Test fun standbyPreviewOnlyShowsWakeLikeWordsUntilAConversationStarts() {
        val session = WakePhraseSession()

        assertTrue(session.shouldShowPartialPreview("yo"))
        assertTrue(session.shouldShowPartialPreview("you, yoo"))
        assertTrue(session.shouldShowPartialPreview("yoyo"))
        assertFalse(session.shouldShowPartialPreview("turn on the lights"))

        assertEquals(WakePhraseResult.AwaitingCommand, session.onFinalResults(listOf("yo yo yo")))
        assertTrue(session.shouldShowPartialPreview("what time is it"))
        session.reset()
        assertFalse(session.shouldShowPartialPreview("what time is it"))
    }

    @Test fun newWakePhraseCanBeFollowedByCommandInOneRecognitionResult() {
        val session = WakePhraseSession()

        assertEquals(
            WakePhraseResult.Command("open music"),
            session.onFinalResults(listOf("Yo, yo, yo, open music")),
        )
    }

    @Test fun oneWakePhraseStartsAConversationAndFollowUpsDoNotNeedItAgain() {
        val session = WakePhraseSession()

        assertEquals(WakePhraseResult.Command("how are you"), session.onFinalResults(listOf("Yo, yo, yo, how are you")))
        assertEquals(WakePhraseResult.Command("what time is it"), session.onFinalResults(listOf("what time is it")))
        assertEquals(WakePhraseResult.Sleeping, session.onFinalResults(listOf("go to sleep")))
        assertFalse(session.isConversationActive)
    }

    @Test fun wakeAndFollowUpClockRequestsResolveWithoutAnAiModel() {
        val now = ZonedDateTime.parse("2026-10-16T13:05:00+02:00[Africa/Johannesburg]")
        val oneUtteranceSession = WakePhraseSession()
        val oneUtterance = oneUtteranceSession.onFinalResults(
            listOf("Yo, yo, yo, tell me the time"),
        ) as WakePhraseResult.Command
        assertEquals("It's 1:05 PM SAST.", ClockCommandRouter.answer(oneUtterance.text, now))

        val followUpSession = WakePhraseSession()
        assertEquals(WakePhraseResult.AwaitingCommand, followUpSession.onFinalResults(listOf("Yo, yo, yo")))
        val followUp = followUpSession.onFinalResults(listOf("Tell me the time")) as WakePhraseResult.Command
        assertEquals("It's 1:05 PM SAST.", ClockCommandRouter.answer(followUp.text, now))
    }

    @Test fun exactYoWakeAndWhatTimeRequestResolvesLocallyWithoutAnAiRoundTrip() {
        val now = ZonedDateTime.parse("2026-10-16T13:05:00+02:00[Africa/Johannesburg]")
        val command = WakePhraseSession().onFinalResults(
            listOf("Yo, yo, yo, what time is it?"),
        ) as WakePhraseResult.Command

        assertEquals("what time is it?", command.text)
        assertEquals("It's 1:05 PM SAST.", ClockCommandRouter.answer(command.text, now))
    }
}

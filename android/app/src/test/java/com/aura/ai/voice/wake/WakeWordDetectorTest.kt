package com.aura.ai.voice.wake

import android.content.Context
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.junit.MockitoJUnitRunner
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(MockitoJUnitRunner::class)
class WakeWordDetectorTest {
    @Mock
    private lateinit var mockContext: Context

    private lateinit var wakeWordDetector: WakeWordDetector

    @Before
    fun setup() {
        wakeWordDetector = WakeWordDetector(mockContext)
    }

    @Test
    fun testDetectWakeWord() {
        assertTrue(wakeWordDetector.detectWakeWord("Yo, yo, yo"))
        assertTrue(wakeWordDetector.detectWakeWord("YO YO YO, open music"))
        assertTrue(wakeWordDetector.detectWakeWord("You, you, you"))
        assertTrue(wakeWordDetector.detectWakeWord("Yo, you, yoo, open music"))
        assertTrue(!wakeWordDetector.detectWakeWord("Hey Aura"))
        assertTrue(!wakeWordDetector.detectWakeWord("Hey, Aura, open music"))
        assertTrue(!wakeWordDetector.detectWakeWord("You, you, open music"))
        assertTrue(!wakeWordDetector.detectWakeWord("Hey T1000"))
        assertTrue(!wakeWordDetector.detectWakeWord("Hey, hey"))
    }

    @Test
    fun testNoWakeWord() {
        assertTrue(!wakeWordDetector.detectWakeWord("What's the weather?"))
        assertTrue(!wakeWordDetector.detectWakeWord("They already have a T1000 car."))
    }

    @Test
    fun stripsTheRequestedWakePhraseAndKeepsTheCommand() {
        assertEquals("open music", WakePhraseMatcher.strip("Yo, yo, yo: open music"))
        assertEquals("tell me the time", WakePhraseMatcher.strip("You, you, yoo: tell me the time"))
        assertEquals("Hey Aura: tell me the time", WakePhraseMatcher.strip("Hey Aura: tell me the time"))
    }
}

class WakePhraseSessionTest {

    @Test
    fun acceptsYoYoYoSplitAcrossRecognitionResults() {
        val session = WakePhraseSession()

        assertEquals(WakePhraseResult.NoMatch, session.onFinalResults(listOf("Yo")))
        assertEquals(WakePhraseResult.NoMatch, session.onFinalResults(listOf("yo")))
        assertEquals(
            WakePhraseResult.Command("tell me the time"),
            session.onFinalResults(listOf("yo, tell me the time")),
        )
    }

    @Test
    fun acceptsSpeechRecognitionHomophonesAcrossResults() {
        val session = WakePhraseSession()

        assertEquals(WakePhraseResult.NoMatch, session.onFinalResults(listOf("You")))
        assertEquals(WakePhraseResult.NoMatch, session.onFinalResults(listOf("you")))
        assertEquals(
            WakePhraseResult.Command("tell me the time"),
            session.onFinalResults(listOf("yoo, tell me the time")),
        )
    }

    @Test
    fun passesCommandWhenWakePhraseAndRequestAreInOneUtterance() {
        val session = WakePhraseSession()

        assertEquals(
            WakePhraseResult.Command("open music"),
            session.onFinalResults(listOf("Yo, yo, yo, open music")),
        )
    }

    @Test
    fun ignoresStandaloneWakeFragmentDuringAnActiveConversation() {
        val session = WakePhraseSession()
        assertEquals(
            WakePhraseResult.Command("tell me the time"),
            session.onFinalResults(listOf("Yo, yo, yo, tell me the time")),
        )

        assertEquals(WakePhraseResult.NoMatch, session.onFinalResults(listOf("yo")))
        assertEquals(
            WakePhraseResult.Command("what is five plus five"),
            session.onFinalResults(listOf("what is five plus five")),
        )
    }

    @Test
    fun prefersARecognizedLocalCommandAmongWakePhraseAlternatives() {
        val session = WakePhraseSession()

        assertEquals(
            WakePhraseResult.Command("what is five plus five?"),
            session.onFinalResults(
                listOf(
                    "Yo, yo, yo, what's fabulous five?",
                    "Yo, yo, yo, what is five plus five?",
                ),
                preferredCommandMatch = { it.contains("five plus five") },
            ),
        )
    }

    @Test
    fun prefersARecognizedLocalCommandAfterWakePhraseAmongAlternatives() {
        val session = WakePhraseSession()
        assertEquals(WakePhraseResult.AwaitingCommand, session.onFinalResults(listOf("Yo, yo, yo")))

        assertEquals(
            WakePhraseResult.Command("what is five plus five"),
            session.onFinalResults(
                listOf("what's fabulous five", "what is five plus five"),
                preferredCommandMatch = { it.contains("five plus five") },
            ),
        )
    }

    @Test
    fun keepsCommandFromWakePartialWhenFinalContainsOnlyWakePhrase() {
        val session = WakePhraseSession()

        assertTrue(session.onPartialResults("Yo, yo, yo, what is five plus five"))

        assertEquals(
            WakePhraseResult.Command("what is five plus five"),
            session.onFinalResults(listOf("Yo, yo, yo")),
        )
    }

    @Test
    fun keepsFullWakePartialWhenFinalTranscriptIsTruncated() {
        val session = WakePhraseSession()

        assertTrue(session.onPartialResults("Yo, yo, yo, tell me the time"))

        assertEquals(
            WakePhraseResult.Command("tell me the time"),
            session.onFinalResults(listOf("Yo, yo, yo, tell me")),
        )
    }

    @Test
    fun wakeOnlyPartialDoesNotInventACommandForTheNextUtterance() {
        val session = WakePhraseSession()

        assertTrue(session.onPartialResults("Yo, yo, yo"))
        assertEquals(WakePhraseResult.AwaitingCommand, session.onFinalResults(listOf("Yo, yo, yo")))
        assertEquals(WakePhraseResult.Command("what time is it"), session.onFinalResults(listOf("what time is it")))
    }

    @Test
    fun heyAuraDoesNotWakeTheSession() {
        val session = WakePhraseSession()

        assertEquals(WakePhraseResult.NoMatch, session.onFinalResults(listOf("Hey Aura")))
        assertEquals(WakePhraseResult.NoMatch, session.onFinalResults(listOf("open music")))
    }

    @Test
    fun waitsForRequestWhenOnlyTheWakePhraseWasHeard() {
        val session = WakePhraseSession()

        assertEquals(WakePhraseResult.AwaitingCommand, session.onFinalResults(listOf("Yo, yo, yo")))
        assertEquals(WakePhraseResult.Command("what time is it"), session.onFinalResults(listOf("what time is it")))
        assertEquals(true, session.isConversationActive)
        assertEquals(WakePhraseResult.Command("open settings"), session.onFinalResults(listOf("open settings")))
    }

    @Test
    fun recognizerErrorPreservesPendingCommandAndConversation() {
        val session = WakePhraseSession()

        assertEquals(WakePhraseResult.AwaitingCommand, session.onFinalResults(listOf("Yo, yo, yo")))
        assertEquals(true, session.onRecognitionError())
        assertEquals(WakePhraseResult.Command("tell me the time"), session.onFinalResults(listOf("tell me the time")))
        assertEquals(true, session.onRecognitionError())
        assertEquals(WakePhraseResult.Command("open music"), session.onFinalResults(listOf("open music")))
    }

    @Test
    fun recognizerErrorInQuietStandbyClearsPartialWakePhrase() {
        val session = WakePhraseSession()

        assertEquals(WakePhraseResult.NoMatch, session.onFinalResults(listOf("Yo")))
        assertEquals(false, session.onRecognitionError())
        assertEquals(WakePhraseResult.NoMatch, session.onFinalResults(listOf("open music")))
        assertEquals(WakePhraseResult.Command("open music"), session.onFinalResults(listOf("Yo, yo, yo, open music")))
    }

    @Test
    fun recognizerRestartDiscardsPendingCommandUntilWakePhraseIsHeardAgain() {
        val session = WakePhraseSession()

        assertEquals(WakePhraseResult.AwaitingCommand, session.onFinalResults(listOf("Yo, yo, yo")))
        session.reset()

        assertEquals(WakePhraseResult.NoMatch, session.onFinalResults(listOf("background conversation")))
        assertEquals(
            WakePhraseResult.Command("tell me the time"),
            session.onFinalResults(listOf("Yo, yo, yo, tell me the time")),
        )
    }

    @Test
    fun sleepsOnCommandAndReturnsToQuietWakeStandby() {
        val session = WakePhraseSession()

        assertEquals(WakePhraseResult.Command("open music"), session.onFinalResults(listOf("Yo, yo, yo, open music")))
        assertEquals(WakePhraseResult.Sleeping, session.onFinalResults(listOf("go to sleep")))
        assertEquals(false, session.isConversationActive)
        assertEquals(WakePhraseResult.NoMatch, session.onFinalResults(listOf("open settings")))
    }

    @Test
    fun recognizesSleepRequestAfterTheWakePhrase() {
        val session = WakePhraseSession()

        assertEquals(WakePhraseResult.Command("open music"), session.onFinalResults(listOf("Yo, yo, yo, open music")))
        assertEquals(WakePhraseResult.Sleeping, session.onFinalResults(listOf("Yo, yo, yo, go to sleep")))
    }
}

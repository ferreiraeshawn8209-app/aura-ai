package com.aura.ai.voice

import com.aura.ai.data.settings.SettingsRepository
import com.aura.ai.data.settings.T1000Settings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class EmergencyStopControllerTest {
    @Test
    fun thePhraseLatchesStopsSpeechAndEndsHandsFree() = runTest {
        val settings = settingsSavedAs(engaged = false)
        val speaker = mock<Speaker>()
        val controller = EmergencyStopController(settings, speaker)

        assertTrue(controller.engage())

        verify(settings).setEmergencyStopEngaged(true)
        verify(settings).setWakeWord(false)
        verify(speaker).stop()
        assertTrue(controller.isEngaged())
    }

    @Test
    fun aSavedStopIsStillInForceWhenTheAppStartsAgain() = runTest {
        val settings = settingsSavedAs(engaged = true)
        val controller = EmergencyStopController(settings, mock())

        assertTrue(controller.isEngaged())
        assertTrue(controller.engaged.first())
    }

    @Test
    fun engagingTwiceDoesNotRepeatTheStopWork() = runTest {
        val settings = settingsSavedAs(engaged = false)
        val speaker = mock<Speaker>()
        val controller = EmergencyStopController(settings, speaker)

        assertTrue(controller.engage())
        assertFalse(controller.engage())

        verify(speaker, times(1)).stop()
        verify(settings, times(1)).setEmergencyStopEngaged(true)
    }

    @Test
    fun onlyTheOwnerSettablePathClearsTheLatch() = runTest {
        val settings = settingsSavedAs(engaged = false)
        val controller = EmergencyStopController(settings, mock())

        controller.engage()
        controller.clear()

        verify(settings).setEmergencyStopEngaged(false)
        assertFalse(controller.isEngaged())
        assertFalse(controller.engaged.first())
    }

    private suspend fun settingsSavedAs(engaged: Boolean): SettingsRepository {
        val settings = mock<SettingsRepository>()
        whenever(settings.settings).thenReturn(flowOf(T1000Settings(emergencyStopEngaged = engaged)))
        whenever(settings.setEmergencyStopEngaged(any())).thenReturn(Unit)
        whenever(settings.setWakeWord(any())).thenReturn(Unit)
        return settings
    }
}

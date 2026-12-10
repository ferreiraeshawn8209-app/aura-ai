package com.aura.ai.voice

import com.aura.ai.data.settings.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Owns the owner's `STOP KULTURE AURA` emergency stop.
 *
 * The stop is a latch, not a conversation: once it is set, Aura refuses to answer
 * and refuses to listen, and it stays that way across an application restart until
 * the owner clears it in Settings. Nothing Aura generates can clear it — the only
 * caller of [clear] is the owner-facing Settings action.
 *
 * Deliberately free of `android.util.Log` and every other Android dependency so
 * the latch itself is unit-testable; `WakeWordService` logs the engagement.
 */
@Singleton
class EmergencyStopController @Inject constructor(
    private val settings: SettingsRepository,
    private val speaker: Speaker,
) {
    /** Set immediately on hearing the phrase, so the stop never waits for a disk write. */
    private val latchedInMemory = MutableStateFlow(false)

    /** True while a stop is in force, whether from this run or a saved one. */
    val engaged: Flow<Boolean> = combine(
        settings.settings.map { it.emergencyStopEngaged },
        latchedInMemory,
    ) { saved, memory -> saved || memory }.distinctUntilChanged()

    /**
     * Latch the stop, silence speech and end hands-free.
     *
     * @return true when this call engaged the stop, false when it was already in force.
     */
    suspend fun engage(): Boolean {
        val alreadyEngaged = latchedInMemory.value
        latchedInMemory.value = true
        if (alreadyEngaged) return false
        runCatching { speaker.stop() }
        runCatching { settings.setEmergencyStopEngaged(true) }
        runCatching { settings.setWakeWord(false) }
        return true
    }

    /** Whether a stop is in force right now, including one saved by an earlier run. */
    suspend fun isEngaged(): Boolean =
        latchedInMemory.value || runCatching { settings.settings.first().emergencyStopEngaged }.getOrDefault(false)

    /** Owner-only recovery. Aura has no path to this call. */
    suspend fun clear() {
        latchedInMemory.value = false
        settings.setEmergencyStopEngaged(false)
    }
}

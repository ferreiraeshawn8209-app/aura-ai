package com.aura.ai.dj.selection

import com.aura.ai.dj.domain.DjMode
import com.aura.ai.dj.domain.Track
import javax.inject.Inject

class TrackSelector @Inject constructor() {
    fun selectNextTrack(
        currentTrack: Track,
        availableTracks: List<Track>,
        mode: DjMode,
        energyTarget: Int? = null
    ): Track? {
        val candidates = availableTracks.filterNot { it.id == currentTrack.id }
        if (candidates.isEmpty()) return null

        val candidateTracks = when (mode) {
            DjMode.CURRENT_VIBE -> selectByVibe(currentTrack, candidates)
            DjMode.ENERGY_UP -> selectByEnergyIncrease(currentTrack, candidates).ifEmpty { selectByVibe(currentTrack, candidates) }
            DjMode.ENERGY_DOWN -> selectByEnergyDecrease(currentTrack, candidates).ifEmpty { selectByVibe(currentTrack, candidates) }
            DjMode.WEDDING_BACKGROUND -> selectWeddingTrack(candidates)
            DjMode.CORPORATE -> selectCorporateTrack(candidates)
            DjMode.PARTY_OPEN_FORMAT -> selectPartyTrack(candidates)
            DjMode.CUSTOM -> selectCustom(currentTrack, candidates, energyTarget)
        }

        return (candidateTracks.ifEmpty { candidates }).firstOrNull()
    }

    fun buildSetlist(tracks: List<Track>, mode: DjMode): List<Track> {
        if (tracks.size < 2) return tracks
        val first = when (mode) {
            DjMode.ENERGY_UP, DjMode.WEDDING_BACKGROUND, DjMode.CORPORATE -> tracks.minByOrNull { it.energy }
            DjMode.ENERGY_DOWN, DjMode.PARTY_OPEN_FORMAT -> tracks.maxByOrNull { it.energy }
            else -> tracks.first()
        } ?: return emptyList()
        val result = mutableListOf(first)
        val remaining = tracks.filterNot { it.id == first.id }.toMutableList()
        while (remaining.isNotEmpty()) {
            val next = selectNextTrack(result.last(), remaining, mode) ?: remaining.first()
            result += next
            remaining.removeAll { it.id == next.id }
        }
        return result
    }

    private fun selectByVibe(current: Track, available: List<Track>): List<Track> {
        return available
            .sortedBy { kotlin.math.abs(it.energy - current.energy) }
    }

    private fun selectByEnergyIncrease(current: Track, available: List<Track>): List<Track> {
        return available
            .filter { it.energy > current.energy }
            .sortedBy { it.energy - current.energy }
    }

    private fun selectByEnergyDecrease(current: Track, available: List<Track>): List<Track> {
        return available
            .filter { it.energy < current.energy }
            .sortedByDescending { current.energy - it.energy }
    }

    private fun selectWeddingTrack(available: List<Track>): List<Track> {
        return available
            .filter { it.energy in 3..6 }
            .sortedBy { it.bpm }
    }

    private fun selectCorporateTrack(available: List<Track>): List<Track> {
        return available
            .filter { it.energy in 2..5 }
            .sortedBy { it.bpm }
    }

    private fun selectPartyTrack(available: List<Track>): List<Track> {
        return available
            .filter { it.energy >= 7 }
            .sortedByDescending { it.energy }
    }

    private fun selectCustom(
        current: Track,
        available: List<Track>,
        energyTarget: Int?
    ): List<Track> {
        return if (energyTarget != null) {
            available.sortedBy { kotlin.math.abs(it.energy - energyTarget) }
        } else {
            selectByVibe(current, available)
        }
    }
}

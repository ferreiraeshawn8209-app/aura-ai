package com.aura.ai.ui.dj

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aura.ai.dj.domain.DjMode
import com.aura.ai.data.settings.SettingsRepository
import com.aura.ai.dj.remote.VirtualDjAction
import com.aura.ai.dj.remote.VirtualDjClient
import com.aura.ai.dj.remote.VirtualDjHost
import com.aura.ai.dj.playback.DjPlaybackController
import com.aura.ai.dj.playback.DjPlaybackState
import com.aura.ai.dj.selection.TrackSelector
import com.aura.ai.music.MusicLibraryManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class DjUiState(
    val mode: DjMode = DjMode.CURRENT_VIBE,
    val playback: DjPlaybackState = DjPlaybackState(),
    val busy: Boolean = false,
    val message: String? = null,
    val virtualDjHost: String = "",
    val virtualDjPort: String = "80",
    val virtualDjPassword: String = "",
    val virtualDjPasswordSaved: Boolean = false,
    val virtualDjBusy: Boolean = false,
    val virtualDjStatus: String? = null,
)

@HiltViewModel
class DjViewModel @Inject constructor(
    private val library: MusicLibraryManager,
    private val selector: TrackSelector,
    private val playback: DjPlaybackController,
    private val settings: SettingsRepository,
    private val virtualDj: VirtualDjClient,
) : ViewModel() {
    private val _state = MutableStateFlow(DjUiState(virtualDjPasswordSaved = settings.hasVirtualDjPassword()))
    val state = _state.asStateFlow()

    init {
        viewModelScope.launch {
            playback.state.collect { playerState -> _state.update { it.copy(playback = playerState) } }
        }
        viewModelScope.launch {
            settings.settings.collect { config ->
                _state.update {
                    it.copy(
                        virtualDjHost = config.virtualDjHost,
                        virtualDjPort = config.virtualDjPort.toString(),
                        virtualDjPasswordSaved = settings.hasVirtualDjPassword(),
                    )
                }
            }
        }
        viewModelScope.launch {
            while (true) {
                delay(500)
                playback.refreshPosition()
            }
        }
    }

    fun setMode(mode: DjMode) = _state.update { it.copy(mode = mode) }

    fun startSet() = viewModelScope.launch {
        if (_state.value.busy) return@launch
        _state.update { it.copy(busy = true, message = null) }
        runCatching {
            val tracks = library.tracksForDj()
            if (tracks.isEmpty()) error("No playable audio files were found. Connect a music folder in More > Music Library first.")
            val ordered = selector.buildSetlist(tracks, _state.value.mode)
            playback.playQueue(ordered)
            _state.update { it.copy(message = "Starting a ${_state.value.mode.displayName()} set with ${ordered.size} tracks.") }
        }.onFailure { error -> _state.update { it.copy(message = error.message ?: "Could not start the DJ set.") } }
        _state.update { it.copy(busy = false) }
    }

    fun togglePlayback() = playback.togglePlayback()
    fun next() = playback.next()
    fun previous() = playback.previous()
    fun stop() { playback.stop(); _state.update { it.copy(message = "DJ set stopped.") } }

    fun changeVirtualDjHost(value: String) = _state.update { it.copy(virtualDjHost = value, virtualDjStatus = null) }
    fun changeVirtualDjPort(value: String) = _state.update { it.copy(virtualDjPort = value.filter(Char::isDigit).take(5), virtualDjStatus = null) }
    fun changeVirtualDjPassword(value: String) = _state.update { it.copy(virtualDjPassword = value, virtualDjStatus = null) }

    fun testVirtualDjConnection() = viewModelScope.launch {
        if (_state.value.virtualDjBusy) return@launch
        _state.update { it.copy(virtualDjBusy = true, virtualDjStatus = null) }
        val current = _state.value
        val port = current.virtualDjPort.toIntOrNull()
        val result = runCatching {
            require(VirtualDjHost.isAllowed(current.virtualDjHost.trim())) {
                "Enter the PC's private Wi-Fi IPv4 address or .local hostname. Do not use localhost."
            }
            require(port != null && port in 1..65535) { "Enter a valid VirtualDJ control port." }
            require(!current.virtualDjPassword.contains('\r') && !current.virtualDjPassword.contains('\n') && current.virtualDjPassword.length <= 128) {
                "The optional VirtualDJ password must be under 128 characters and contain no line breaks."
            }
            settings.setVirtualDjConnection(current.virtualDjHost.trim(), port)
            if (current.virtualDjPassword.isNotBlank()) settings.saveVirtualDjPassword(current.virtualDjPassword)
            virtualDj.testConnection().getOrThrow()
        }
        _state.update {
            it.copy(
                virtualDjBusy = false,
                virtualDjPassword = "",
                virtualDjPasswordSaved = settings.hasVirtualDjPassword(),
                virtualDjStatus = result.getOrElse { error -> error.message ?: "Could not connect to VirtualDJ." },
            )
        }
    }

    fun clearVirtualDjPassword() {
        settings.clearVirtualDjPassword()
        _state.update { it.copy(virtualDjPasswordSaved = false, virtualDjStatus = "Saved VirtualDJ password removed from this phone.") }
    }

    fun controlVirtualDj(action: VirtualDjAction) = viewModelScope.launch {
        if (_state.value.virtualDjBusy) return@launch
        _state.update { it.copy(virtualDjBusy = true, virtualDjStatus = null) }
        val result = virtualDj.perform(action)
        _state.update {
            it.copy(
                virtualDjBusy = false,
                virtualDjStatus = result.getOrElse { error -> error.message ?: "Could not control VirtualDJ." },
            )
        }
    }

    override fun onCleared() {
        playback.stop()
        super.onCleared()
    }
}

fun DjMode.displayName(): String = when (this) {
    DjMode.CURRENT_VIBE -> "Current vibe"
    DjMode.ENERGY_UP -> "Build energy"
    DjMode.ENERGY_DOWN -> "Wind down"
    DjMode.WEDDING_BACKGROUND -> "Wedding background"
    DjMode.CORPORATE -> "Corporate"
    DjMode.PARTY_OPEN_FORMAT -> "Party"
    DjMode.CUSTOM -> "Custom"
}

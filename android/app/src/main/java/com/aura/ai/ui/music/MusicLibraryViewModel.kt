package com.aura.ai.ui.music

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aura.ai.music.MusicLibraryManager
import com.aura.ai.music.MusicScan
import com.aura.ai.music.MusicScanSummary
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class MusicLibraryState(
    val folder: String = "",
    val scan: MusicScan? = null,
    val busy: Boolean = false,
    val message: String? = null,
)

@HiltViewModel
class MusicLibraryViewModel @Inject constructor(private val library: MusicLibraryManager) : ViewModel() {
    private val _state = MutableStateFlow(MusicLibraryState())
    val state = _state.asStateFlow()

    init { viewModelScope.launch { _state.update { it.copy(folder = library.folderUri()?.toString().orEmpty()) } } }

    fun selectFolder(uri: Uri) = viewModelScope.launch {
        runCatching { library.saveFolder(uri) }
            .onSuccess { _state.update { it.copy(folder = uri.toString(), scan = null, message = "Music folder connected.") } }
            .onFailure { _state.update { it.copy(message = it.message ?: "Could not save access to that folder.") } }
    }

    fun scan() = runBusy {
        val result = library.scan()
        _state.update { it.copy(scan = result, message = MusicScanSummary.describe(result)) }
    }

    fun organize() = runBusy {
        val message = library.organizeByGenre()
        _state.update { it.copy(scan = null, message = message) }
    }

    fun removeDuplicates() = runBusy {
        val current = _state.value.scan ?: library.scan()
        val result = library.removeExtraDuplicates(current)
        val fresh = library.scan()
        val status = buildString {
            append("Removed ${result.removedCount} duplicate file(s). Kept one copy from each matching group.")
            if (result.skippedCount > 0) append(" Skipped ${result.skippedCount} copy/copies that changed or could not be deleted.")
        }
        _state.update { it.copy(scan = fresh, message = status) }
    }

    private fun runBusy(action: suspend () -> Unit) = viewModelScope.launch {
        if (_state.value.busy) return@launch
        _state.update { it.copy(busy = true, message = null) }
        runCatching { action() }.onFailure { error ->
            _state.update { it.copy(message = error.message ?: "Music library action failed.") }
        }
        _state.update { it.copy(busy = false) }
    }
}

package com.aura.ai.ui.builder

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aura.ai.builder.AppBuilderRepository
import com.aura.ai.builder.AppBuilderBackendStatus
import com.aura.ai.builder.BuiltWebApp
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AppBuilderUiState(
    val prompt: String = "",
    val app: BuiltWebApp? = null,
    val busy: Boolean = false,
    val showingCode: Boolean = false,
    val message: String? = null,
    val backendStatus: AppBuilderBackendStatus? = null,
    val checkingBackend: Boolean = true,
)

@HiltViewModel
class AppBuilderViewModel @Inject constructor(
    private val repository: AppBuilderRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(AppBuilderUiState())
    val state = _state.asStateFlow()

    init {
        viewModelScope.launch {
            repository.latest()?.let { latest -> _state.update { it.copy(app = latest) } }
            refreshBackendStatus()
        }
    }

    fun setPrompt(value: String) = _state.update { it.copy(prompt = value, message = null) }
    fun toggleCode() = _state.update { it.copy(showingCode = !it.showingCode) }

    fun refreshBackendStatus() {
        viewModelScope.launch {
            _state.update { it.copy(checkingBackend = true) }
            val status = runCatching { repository.backendStatus() }.getOrNull()
            _state.update { current ->
                current.copy(
                    backendStatus = status,
                    checkingBackend = false,
                    message = if (status == null) "Could not read the selected AI backend settings." else current.message,
                )
            }
        }
    }

    fun generate() {
        val request = _state.value.prompt.trim()
        if (request.isBlank()) {
            _state.update { it.copy(message = "Describe the app you want to make first.") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(busy = true, checkingBackend = true, message = "Checking the selected AI model…") }
            val backend = runCatching { repository.backendStatus() }.getOrNull()
            _state.update { it.copy(backendStatus = backend, checkingBackend = false) }
            if (backend == null || !backend.ready) {
                _state.update {
                    it.copy(
                        busy = false,
                        message = backend?.let { status -> "${status.provider}: ${status.detail}" }
                            ?: "Could not check the selected AI backend.",
                    )
                }
                return@launch
            }
            _state.update { it.copy(message = "Building with ${backend.provider} (${backend.model})…") }
            repository.generate(request).fold(
                onSuccess = { app -> _state.update { it.copy(app = app, busy = false, showingCode = false, message = "App built. Preview it below or export the HTML file.") } },
                onFailure = { error -> _state.update { it.copy(busy = false, message = error.message ?: "App generation failed.") } },
            )
        }
    }

    fun export(uri: Uri) {
        val app = _state.value.app ?: return
        viewModelScope.launch {
            repository.export(app, uri).fold(
                onSuccess = { _state.update { it.copy(message = "Saved ${app.fileName}.") } },
                onFailure = { error -> _state.update { it.copy(message = error.message ?: "Could not export the app.") } },
            )
        }
    }
}

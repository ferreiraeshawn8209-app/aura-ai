package com.aura.ai.ui.builder

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aura.ai.builder.AppBuilderRepository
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
        }
    }

    fun setPrompt(value: String) = _state.update { it.copy(prompt = value, message = null) }
    fun toggleCode() = _state.update { it.copy(showingCode = !it.showingCode) }

    fun generate() {
        val request = _state.value.prompt.trim()
        if (request.isBlank()) {
            _state.update { it.copy(message = "Describe the app you want to make first.") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(busy = true, message = "Building your app…") }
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

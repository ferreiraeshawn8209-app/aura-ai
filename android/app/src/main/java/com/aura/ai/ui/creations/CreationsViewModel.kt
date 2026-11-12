package com.aura.ai.ui.creations

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aura.ai.media.GeneratedMediaAsset
import com.aura.ai.media.OpenRouterMediaRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class CreationsUiState(
    val prompt: String = "",
    val firstFrameImageUrl: String = "",
    val assets: List<GeneratedMediaAsset> = emptyList(),
    val busyKind: String? = null,
    val message: String? = null,
)

@HiltViewModel
class CreationsViewModel @Inject constructor(
    private val media: OpenRouterMediaRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(CreationsUiState())
    val state = _state.asStateFlow()

    init { refresh() }

    fun setPrompt(value: String) = _state.update { it.copy(prompt = value, message = null) }
    fun setFirstFrameImageUrl(value: String) = _state.update { it.copy(firstFrameImageUrl = value, message = null) }

    fun createImage() = create("image") { media.generateImage(it) }
    fun createVideo() {
        val imageUrl = _state.value.firstFrameImageUrl.trim().ifBlank { null }
        create("video") { media.generateVideo(it, firstFrameImageUrl = imageUrl) }
    }

    fun refresh() {
        viewModelScope.launch {
            _state.update { it.copy(assets = media.listAssets()) }
        }
    }

    private fun create(kind: String, action: suspend (String) -> Result<GeneratedMediaAsset>) {
        val prompt = _state.value.prompt.trim()
        if (prompt.isBlank()) {
            _state.update { it.copy(message = "Describe what you want to create first.") }
            return
        }
        if (_state.value.busyKind != null) return
        viewModelScope.launch {
            _state.update { it.copy(busyKind = kind, message = if (kind == "video") "Generating video. This can take several minutes…" else "Generating image…") }
            action(prompt).fold(
                onSuccess = { asset ->
                    _state.update { it.copy(busyKind = null, assets = listOf(asset) + it.assets, message = "Saved ${asset.fileName}. OpenRouter usage may be billed.") }
                },
                onFailure = { error -> _state.update { it.copy(busyKind = null, message = error.message ?: "Could not create the $kind.") } },
            )
        }
    }
}

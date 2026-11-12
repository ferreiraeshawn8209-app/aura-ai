package com.aura.ai.ui.access

import androidx.lifecycle.ViewModel
import com.aura.ai.communications.CommunicationPreviewStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

@HiltViewModel
class AssistantAccessViewModel @Inject constructor(
    private val previews: CommunicationPreviewStore,
) : ViewModel() {
    private val _previewCount = MutableStateFlow(0)
    val previewCount = _previewCount.asStateFlow()

    fun refreshPreviews() { _previewCount.value = previews.recent(50).size }
    fun clearPreviews() { previews.clear(); _previewCount.value = 0 }
}

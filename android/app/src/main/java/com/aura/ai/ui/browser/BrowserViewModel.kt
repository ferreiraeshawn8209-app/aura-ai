package com.aura.ai.ui.browser

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aura.ai.webagent.data.repository.BrowserAutomationSession
import com.aura.ai.webagent.domain.BrowserSessionState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class BrowserViewModel @Inject constructor(
    private val session: BrowserAutomationSession,
) : ViewModel() {
    val state: StateFlow<BrowserSessionState> = session.state

    fun browserView() = session.webViewForUi()

    fun navigate(input: String) {
        val value = input.trim()
        if (value.isBlank()) return
        val target = when {
            value.startsWith("https://", true) -> value
            value.startsWith("http://", true) -> {
                session.reportError("T1000's browser requires a secure HTTPS address.")
                return
            }
            value.contains(' ') || !value.contains('.') -> "https://www.google.com/search?q=${android.net.Uri.encode(value)}"
            else -> "https://$value"
        }
        session.clearError()
        viewModelScope.launch {
            runCatching { session.navigate(target) }.onFailure {
                session.reportError(it.message ?: "The page could not be opened.")
            }
        }
    }

    fun goBack() = session.goBack()
    fun goForward() = session.goForward()
    fun reload() = session.reload()
}

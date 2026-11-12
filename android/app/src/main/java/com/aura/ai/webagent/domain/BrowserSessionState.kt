package com.aura.ai.webagent.domain

data class BrowserSessionState(
    val currentUrl: String = "",
    val title: String = "Browser",
    val progress: Int = 0,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val lastError: String? = null,
)

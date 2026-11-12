package com.aura.ai.di

import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** Bound connection attempts to the PC without shortening slow Ollama generations. */
internal object OllamaHttpTimeoutPolicy {
    const val CONNECT_TIMEOUT_SECONDS = 8L

    fun withFastConnectionTimeout(client: OkHttpClient): OkHttpClient = client.newBuilder()
        .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()
}

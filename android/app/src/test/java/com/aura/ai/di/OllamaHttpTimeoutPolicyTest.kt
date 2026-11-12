package com.aura.ai.di

import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.TimeUnit

class OllamaHttpTimeoutPolicyTest {
    @Test
    fun shortensOnlyOllamaConnectionTimeoutAndKeepsLongModelReadTimeout() {
        val sharedClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.MINUTES)
            .build()

        val ollamaClient = OllamaHttpTimeoutPolicy.withFastConnectionTimeout(sharedClient)

        assertEquals(30_000, sharedClient.connectTimeoutMillis)
        assertEquals(8_000, ollamaClient.connectTimeoutMillis)
        assertEquals(600_000, ollamaClient.readTimeoutMillis)
    }
}

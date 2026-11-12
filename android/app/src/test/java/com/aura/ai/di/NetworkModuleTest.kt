package com.aura.ai.di

import org.junit.Assert.assertFalse
import org.junit.Test

class NetworkModuleTest {
    @Test
    fun clientDoesNotFollowHttpsToHttpRedirects() {
        assertFalse(NetworkModule.provideOkHttpClient().followSslRedirects)
    }
}

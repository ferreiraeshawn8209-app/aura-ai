package com.aura.ai.agent.tool

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test

class PublicWebResponseBodyTest {
    @Test
    fun readCappedStopsAtTheConfiguredByteLimit() {
        val responseBody = "public page content".toResponseBody("text/plain; charset=utf-8".toMediaType())

        assertEquals("public", responseBody.readCapped(6))
    }

    @Test
    fun readCappedUsesTheResponseCharset() {
        val responseBody = "café".toResponseBody("text/plain; charset=utf-8".toMediaType())

        assertEquals("café", responseBody.readCapped(20))
    }
}

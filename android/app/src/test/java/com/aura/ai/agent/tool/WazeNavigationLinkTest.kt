package com.aura.ai.agent.tool

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Test

class WazeNavigationLinkTest {
    @Test
    fun encodesDestinationAndRequestsNavigation() {
        val url = WazeNavigationLink.forDestination("Sandton City, Johannesburg & Rosebank")
            .toHttpUrl()

        assertEquals("https", url.scheme)
        assertEquals("waze.com", url.host)
        assertEquals("/ul", url.encodedPath)
        assertEquals("Sandton City, Johannesburg & Rosebank", url.queryParameter("q"))
        assertEquals("yes", url.queryParameter("navigate"))
        assertEquals("t1000", url.queryParameter("utm_source"))
    }

    @Test
    fun directAppTargetMatchesWazePackage() {
        assertEquals("com.waze", WazeNavigationLink.PACKAGE_NAME)
    }
}

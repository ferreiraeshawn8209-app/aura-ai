package com.aura.ai.agent.tool

import okhttp3.HttpUrl

/** Builds Waze's destination search deep link without losing address punctuation or Unicode. */
internal object WazeNavigationLink {
    const val PACKAGE_NAME = "com.waze"

    fun forDestination(destination: String): String = HttpUrl.Builder()
        .scheme("https")
        .host("waze.com")
        .addPathSegment("ul")
        .addQueryParameter("q", destination)
        .addQueryParameter("navigate", "yes")
        .addQueryParameter("utm_source", "t1000")
        .build()
        .toString()
}

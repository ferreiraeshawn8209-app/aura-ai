package com.aura.ai.coding.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PublishedAppsCatalogTest {
    @Test
    fun onlySimpleHtmlFilesAreAcceptedAndGalleryIndexIsReserved() {
        assertTrue(PublishedAppsCatalog.isSafeAppFileName("aura-app-20261009.html"))
        assertFalse(PublishedAppsCatalog.isSafeAppFileName("../outside.html"))
        assertFalse(PublishedAppsCatalog.isSafeAppFileName("nested/app.html"))
        assertFalse(PublishedAppsCatalog.isSafeAppFileName("index.html"))
        assertFalse(PublishedAppsCatalog.isSafeAppFileName("app.html?x=1"))
    }

    @Test
    fun existingEntriesReadsOnlyTheCatalogMarkersAndFiltersUnsafeNames() {
        val html = """
            <a data-aura-app="first.html" href="first.html">First</a>
            <a data-aura-app="../secret.html" href="../secret.html">Bad</a>
            <a href="untracked.html">Not a catalog entry</a>
        """.trimIndent()

        assertEquals(setOf("first.html"), PublishedAppsCatalog.existingEntries(html))
    }

    @Test
    fun renderKeepsAllAppsEscapesRepositoryTextAndUsesLocalLinks() {
        val html = PublishedAppsCatalog.render("R&D <Business>", listOf("old-app.html", "new-app.html", "../unsafe.html"))

        assertTrue(html.contains("R&amp;D &lt;Business&gt;"))
        assertTrue(html.contains("data-aura-app=\"old-app.html\" href=\"old-app.html\""))
        assertTrue(html.contains("data-aura-app=\"new-app.html\" href=\"new-app.html\""))
        assertFalse(html.contains("unsafe.html"))
        assertFalse(html.contains("<script"))
    }
}

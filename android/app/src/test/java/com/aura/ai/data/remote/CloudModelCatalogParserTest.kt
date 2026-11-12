package com.aura.ai.data.remote

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class CloudModelCatalogParserTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun parsesModelIdsNamesAndIgnoresUnknownFields() {
        val models = CloudModelCatalogParser.parse(
            """{"data":[{"id":"zeta/model","name":"Zeta","context_length":1000},{"id":"alpha/model","name":"Alpha"}]}""",
            json,
        )

        assertEquals(listOf("alpha/model", "zeta/model"), models.map { it.id })
        assertEquals(listOf("Alpha", "Zeta"), models.map { it.name })
    }

    @Test
    fun usesModelIdWhenNameIsMissingAndRemovesDuplicateOrBlankIds() {
        val models = CloudModelCatalogParser.parse(
            """{"data":[{"id":"provider/model"},{"id":"provider/model","name":"Duplicate"},{"id":" "}]}""",
            json,
        )

        assertEquals(listOf(CloudModelOption("provider/model", "provider/model")), models)
    }
}

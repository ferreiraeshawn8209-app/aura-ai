package com.aura.ai.data.remote

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

data class CloudModelOption(val id: String, val name: String)

@Serializable
private data class CloudModelCatalogResponse(val data: List<CloudModelCatalogEntry> = emptyList())

@Serializable
private data class CloudModelCatalogEntry(val id: String, val name: String? = null)

object CloudModelCatalogParser {
    fun parse(payload: String, json: Json): List<CloudModelOption> =
        json.decodeFromString<CloudModelCatalogResponse>(payload)
            .data
            .asSequence()
            .filter { it.id.isNotBlank() }
            .distinctBy { it.id }
            .map { entry -> CloudModelOption(entry.id, entry.name?.takeIf(String::isNotBlank) ?: entry.id) }
            .sortedBy { it.name.lowercase() }
            .toList()
}

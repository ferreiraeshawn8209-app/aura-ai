package com.aura.ai.communications

import android.content.Context
import android.content.SharedPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

data class CommunicationPreview(
    val notificationKey: String,
    val appName: String,
    val sender: String,
    val title: String,
    val body: String,
    val timestamp: Long,
)

@Singleton
class CommunicationPreviewStore @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val preferences: SharedPreferences by lazy {
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
    }

    @Synchronized
    fun save(preview: CommunicationPreview) {
        val cutoff = System.currentTimeMillis() - RETENTION_MS
        val updated = readAll()
            .filter { it.timestamp >= cutoff && it.notificationKey != preview.notificationKey }
            .plus(preview.copy(body = preview.body.take(MAX_BODY_CHARS), title = preview.title.take(300), sender = preview.sender.take(200)))
            .sortedByDescending { it.timestamp }
            .take(MAX_ITEMS)
        val array = JSONArray()
        updated.forEach { item ->
            array.put(JSONObject().apply {
                put("key", item.notificationKey)
                put("app", item.appName)
                put("sender", item.sender)
                put("title", item.title)
                put("body", item.body)
                put("timestamp", item.timestamp)
            })
        }
        preferences.edit().putString(KEY_ITEMS, array.toString()).apply()
    }

    @Synchronized
    fun recent(limit: Int = 10): List<CommunicationPreview> = readAll()
        .filter { it.timestamp >= System.currentTimeMillis() - RETENTION_MS }
        .sortedByDescending { it.timestamp }
        .take(limit.coerceIn(1, MAX_ITEMS))

    @Synchronized
    fun clear() {
        preferences.edit().remove(KEY_ITEMS).apply()
    }

    private fun readAll(): List<CommunicationPreview> {
        val array = runCatching { JSONArray(preferences.getString(KEY_ITEMS, "[]")) }.getOrDefault(JSONArray())
        return buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val body = item.optString("body").takeIf(String::isNotBlank) ?: continue
                add(
                    CommunicationPreview(
                        notificationKey = item.optString("key"),
                        appName = item.optString("app", "App notification"),
                        sender = item.optString("sender"),
                        title = item.optString("title"),
                        body = body,
                        timestamp = item.optLong("timestamp"),
                    ),
                )
            }
        }
    }

    private companion object {
        const val PREFERENCES_NAME = "communication_previews"
        const val KEY_ITEMS = "items"
        const val MAX_ITEMS = 50
        const val MAX_BODY_CHARS = 3000
        const val RETENTION_MS = 30L * 24 * 60 * 60 * 1000
    }
}

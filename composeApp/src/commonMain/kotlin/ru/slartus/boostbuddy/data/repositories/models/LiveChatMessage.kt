package ru.slartus.boostbuddy.data.repositories.models

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

data class LiveChatMessage(val author: String?, val text: String)

internal fun decodeLiveChat(payload: JsonElement): List<LiveChatMessage> {
    val root = payload as? JsonObject
    val data = root?.get("data")
    val rows = payload as? JsonArray
        ?: root?.get("messages") as? JsonArray
        ?: data as? JsonArray
        ?: (data as? JsonObject)?.get("messages") as? JsonArray
        ?: error("Unrecognized live chat response")
    val messages = rows.mapNotNull { item ->
        val row = item as? JsonObject ?: error("Unrecognized live chat message")
        if (listOf("deleted", "isDeleted", "isHidden").any { (row[it] as? JsonPrimitive)?.booleanOrNull == true }) {
            return@mapNotNull null
        }
        val text = row.string("text") ?: row.string("message") ?: row.string("content")
            ?: error("Unrecognized live chat message text")
        val author = (row["author"] as? JsonObject) ?: (row["user"] as? JsonObject)
        val name = author?.string("name") ?: row.string("authorName") ?: row.string("userName")
        val timestamp = (row["createdAt"] as? JsonPrimitive)?.longOrNull
        if (text.isBlank()) null else timestamp to LiveChatMessage(name, text.take(4_000))
    }
    val ordered = if (messages.all { it.first != null }) messages.sortedBy { it.first } else messages
    return ordered.takeLast(100).map { it.second }
}

private fun JsonObject.string(key: String): String? =
    (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

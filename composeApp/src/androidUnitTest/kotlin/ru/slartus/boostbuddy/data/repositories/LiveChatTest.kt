package ru.slartus.boostbuddy.data.repositories

import kotlinx.serialization.json.Json
import ru.slartus.boostbuddy.data.repositories.models.LiveChatMessage
import ru.slartus.boostbuddy.data.repositories.models.decodeLiveChat
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class LiveChatTest {
    @Test
    fun ordersMessagesAndSkipsDeletedOnes() {
        val json = Json.parseToJsonElement(
            """{"data":{"messages":[{"author":{"name":"Борис"},"text":"Второе","createdAt":2},
                {"deleted":true},{"user":{"name":"Аня"},"message":"Первое","createdAt":1}]}}""",
        )
        assertEquals(
            listOf(LiveChatMessage("Аня", "Первое"), LiveChatMessage("Борис", "Второе")),
            decodeLiveChat(json),
        )
    }

    @Test
    fun distinguishesEmptyChatFromUnknownPayload() {
        assertEquals(emptyList(), decodeLiveChat(Json.parseToJsonElement("[]")))
        assertFailsWith<IllegalStateException> { decodeLiveChat(Json.parseToJsonElement("""{"unrecognized":true}""")) }
    }
}

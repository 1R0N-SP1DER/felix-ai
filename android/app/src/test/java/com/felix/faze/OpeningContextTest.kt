package com.felix.faze

import org.junit.Assert.assertEquals
import org.junit.Test

class OpeningContextTest {
    private val chat = listOf("user" to "yeah, you're right", "assistant" to "Obviously.")

    @Test fun theSpokenLineComesFirstSoAReplyHasSomethingToAnswer() {
        val h = ChatEngine.withOpening("No, it isn't Google. It's Faze.", chat, 20)
        assertEquals(listOf("user", "assistant", "user", "assistant"), h.map { it.first })
        assertEquals("No, it isn't Google. It's Faze.", h[1].second)
        assertEquals(ChatEngine.WAKE_NOTE, h[0].second)
    }

    @Test fun noLineMeansNothingAdded() {
        assertEquals(chat, ChatEngine.withOpening(null, chat, 20))
        assertEquals(chat, ChatEngine.withOpening("  ", chat, 20))
    }

    @Test fun theLineSurvivesALongChat() {
        val long = (1..40).map { (if (it % 2 == 1) "user" else "assistant") to "m$it" }
        val h = ChatEngine.withOpening("Hey.", long, 20)
        assertEquals(20, h.size)
        assertEquals("Hey.", h[1].second)
        assertEquals("m40", h.last().second)
    }
}

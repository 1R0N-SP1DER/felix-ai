package com.felix.faze

import org.junit.Assert.assertEquals
import org.junit.Test

class ProviderToggleTest {
    @Test
    fun switchedOffProvidersLeaveTheListButAutoAndOfflineStay() {
        val rows = ModelSheet.rows(setOf("groq", "gemini", "nvidia"), emptyMap())
        val shown = ModelSheet.shown(rows) { it != "gemini" && it != "sambanova" }.map { it.id }
        assertEquals(listOf("auto", "offline", "groq", "openrouter", "nvidia", "zai"), shown)
    }
}

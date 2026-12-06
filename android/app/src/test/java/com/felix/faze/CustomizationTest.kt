package com.felix.faze

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomizationTest {
    @Test fun nothingSetAddsNothing() { assertEquals("", Customization.block("default", "", emptyList())) }

    @Test fun toneAndInstructionsAreAdded() {
        val b = Customization.block("direct", "call me boss", emptyList())
        assertTrue(b.contains("direct and brief"))
        assertTrue(b.contains("call me boss"))
    }

    @Test fun onlySkillsThatAreOnAreUsed() {
        val b = Customization.block("", "", listOf(Skill("Code review", "check bugs\nthen naming"), Skill("Email", "be short", on = false), Skill("Empty", "  ")))
        assertTrue(b.contains("Code review: check bugs then naming"))
        assertTrue(!b.contains("Email"))
        assertTrue(!b.contains("Empty"))
    }

    @Test fun skillsSurviveSavingAndLoading() {
        val back = Customization.decode(Customization.encode(listOf(Skill("A", "one"), Skill("B", "two", on = false))))
        assertEquals(listOf("A", "B"), back.map { it.name })
        assertEquals(listOf(true, false), back.map { it.on })
        assertEquals(emptyList<Skill>(), Customization.decode("not json"))
    }
}

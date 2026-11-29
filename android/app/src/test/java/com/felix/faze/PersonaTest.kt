package com.felix.faze

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonaTest {
    @Test fun writtenChatMayUseFormatting() {
        val s = Persona.system("Felix", written = true)
        assertFalse(s.contains("avoid markdown"))
        assertTrue(s.contains("markdown bullets"))
    }

    @Test fun spokenReplyStillAvoidsMarkdown() {
        assertTrue(Persona.system("Felix").contains("avoid markdown"))
    }

    @Test fun toolNoteTellsItToSearchForCurrentThings() {
        val n = Persona.toolNote(listOf("search_web"))
        assertTrue(n.contains("call search_web before answering"))
        assertFalse(n.contains("only when the user asks for it right now"))
    }

    @Test fun currentQuestionsNeedALookup() {
        assertTrue(Persona.needsLookup("what's the most lightweight, privacy oriented browser for Android?"))
        assertTrue(Persona.needsLookup("best browser with a locked mode"))
        assertTrue(Persona.needsLookup("what is the latest Pixel"))
        assertTrue(Persona.needsLookup("how much does it cost"))
    }

    @Test fun smallTalkDoesNot() {
        assertFalse(Persona.needsLookup("yeah dude you're right"))
        assertFalse(Persona.needsLookup("tell me a joke"))
    }
}

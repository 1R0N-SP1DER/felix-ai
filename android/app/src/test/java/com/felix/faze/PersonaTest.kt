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

    @Test fun standingAttitudeIsToGoTheExtraMile() {
        assertTrue(Persona.INITIATIVE.contains("Do not take the shortest route"))
        assertTrue(Persona.INITIATIVE.contains("without being asked"))
    }
}

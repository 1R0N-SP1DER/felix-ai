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
        assertTrue(Persona.INITIATIVE.contains("misheard"))
    }

    @Test fun routeAdviceIsGeneralNotOneExample() {
        assertTrue(Persona.ROUTE.contains("cheapest route"))
        assertTrue(Persona.ROUTE.contains("Never open an app and search inside it"))
        assertFalse(Persona.ROUTE.contains("Firefox"))
    }

    @Test fun moreLinkKindsAreOpenable() {
        for (ok in listOf("https://a.b", "tel:+2348012345678", "sms:+234801", "mailto:a@b.com", "geo:0,0?q=cafe", "market://x".takeIf { false } ?: "http://a.b")) assertTrue(ok, AppStore.openable(ok))
        for (bad in listOf("javascript:alert(1)", "file:///sdcard/x", "intent://x", "github.com", "market://details?id=x")) assertFalse(bad, AppStore.openable(bad))
    }
}

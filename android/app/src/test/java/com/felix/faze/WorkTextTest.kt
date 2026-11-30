package com.felix.faze

import org.junit.Assert.assertEquals
import org.junit.Test

class WorkTextTest {
    @Test fun noToolYetMeansThinking() { assertEquals("Thinking…", WorkText.line(null)) }

    @Test fun knownToolsGetPlainWords() {
        assertEquals("Opening Google Play…", WorkText.line("install_app"))
        assertEquals("Searching the web…", WorkText.line("search_web"))
        assertEquals("Working on the screen…", WorkText.line("tap"))
        assertEquals("Planning the route…", WorkText.line("plan_route (failed)"))
    }

    @Test fun anUnknownToolIsNamedReadably() { assertEquals("Working: set alarm…", WorkText.line("set_alarm")) }
}

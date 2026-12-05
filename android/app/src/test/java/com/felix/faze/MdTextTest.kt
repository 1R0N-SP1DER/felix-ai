package com.felix.faze

import org.junit.Assert.assertEquals
import org.junit.Test

class MdTextTest {
    @Test
    fun bulletsBoldAndGapsBecomePlainTextWithMarks() {
        val md = MdText.of("Here you go:\n\n- **Groq** is fast\n- Gemini is `smart`\n\n1. one\n2. two")
        assertEquals("Here you go:\n\n•  Groq is fast\n•  Gemini is smart\n\n1.  one\n2.  two", md.text)
        assertEquals("Groq", md.text.substring(md.marks[0].start, md.marks[0].end))
        assertEquals(Span.STRONG, md.marks[0].kind)
        assertEquals("smart", md.text.substring(md.marks[1].start, md.marks[1].end))
        assertEquals(Span.CODE, md.marks[1].kind)
    }

    @Test
    fun headingsGetBlankLinesAndAMark() {
        val md = MdText.of("Intro\n## Title\nBody")
        assertEquals("Intro\n\nTitle\n\nBody", md.text)
        assertEquals(Mark.HEADING, md.marks.single().kind)
    }

    @Test
    fun anOpenCodeBlockStillShowsWhileStreaming() {
        assertEquals("val x = 1", MdText.of("```kotlin\nval x = 1").text)
    }
}

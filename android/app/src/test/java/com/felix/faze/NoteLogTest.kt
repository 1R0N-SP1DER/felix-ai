package com.felix.faze

import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class NoteLogTest {
    @Before fun fresh() = NoteLog.clear()

    @Test
    fun newestFirstAndCapped() {
        for (i in 1..5) NoteLog.add(NoteEntry("A", "t$i", "x", i.toLong()), max = 3)
        assertEquals(listOf("t5", "t4", "t3"), NoteLog.recent(10).map { it.title })
        assertEquals(1, NoteLog.recent(1).size)
    }

    @Test
    fun anUpdatedNotificationReplacesItself() {
        NoteLog.add(NoteEntry("WhatsApp", "Ada", "hi", 1))
        NoteLog.add(NoteEntry("WhatsApp", "Tunde", "yo", 2))
        NoteLog.add(NoteEntry("WhatsApp", "Ada", "hi", 3))
        assertEquals(listOf("Ada", "Tunde"), NoteLog.recent(10).map { it.title })
        assertEquals(3L, NoteLog.recent(1)[0].time)
    }
}

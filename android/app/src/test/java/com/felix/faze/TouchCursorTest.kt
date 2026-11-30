package com.felix.faze

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TouchCursorTest {
    private val cmds = ArrayList<String>()
    private var clock = 0L
    private var pending: (() -> Unit)? = null
    private var shown = "0"
    private val cursor = TouchCursor(
        { c -> cmds.add(c); if (c.startsWith("settings get")) shown else "" },
        { clock },
        { _, job -> pending = job },
    )

    @Test fun firstTouchTurnsTheCirclesOnAndRemembersTheOldSetting() {
        shown = "1"
        cursor.touch()
        assertEquals(listOf("settings get system show_touches", "settings put system show_touches 1"), cmds)
        cursor.off()
        assertEquals("settings put system show_touches 1", cmds.last()) // it was already on, so it goes back to on
    }

    @Test fun furtherTouchesDoNotRepeatTheCommands() {
        cursor.touch(); cursor.touch(); cursor.touch()
        assertEquals(2, cmds.size)
    }

    @Test fun itSwitchesBackOnlyAfterAQuietSpell() {
        cursor.touch()
        clock = 3000
        pending!!.invoke() // too soon: still touching, it asks again later
        assertEquals(2, cmds.size)
        clock = 7000
        pending!!.invoke()
        assertEquals("settings put system show_touches 0", cmds.last())
    }

    @Test fun aFailingSettingNeverBreaksATap() {
        val bad = TouchCursor({ error("no root") }, { 0L }, { _, _ -> })
        bad.touch()
        bad.off()
        assertTrue(true)
    }

    @Test fun rootPicksTheSystemCirclesAndNoRootTheOverlay() {
        val log = ArrayList<String>()
        fun m(n: String) = object : Marks {
            override fun tap(x: Int, y: Int, long: Boolean) { log.add("$n tap") }
            override fun swipe(x1: Int, y1: Int, x2: Int, y2: Int) { log.add("$n swipe") }
        }
        var root = true
        val pick = PickMarks(m("system"), m("overlay")) { root }
        pick.tap(1, 2)
        root = false
        pick.swipe(1, 2, 3, 4)
        assertEquals(listOf("system tap", "overlay swipe"), log)
    }
}

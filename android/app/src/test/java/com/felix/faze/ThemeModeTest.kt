package com.felix.faze

import androidx.compose.ui.graphics.Color
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ThemeModeTest {
    @After fun back() = Palette.setMode("dark")

    @Test fun blackIsPureBlackAndLightIsLight() {
        Palette.setMode("black")
        assertEquals(Color(0xFF000000), Palette.Bg)
        Palette.setMode("light")
        assertNotEquals(Color(0xFF000000), Palette.Bg)
        assertNotEquals(Palette.Text, Color(0xFFE9EEFB))
        Palette.setMode("nonsense")
        assertEquals("dark", Palette.mode)
    }
}

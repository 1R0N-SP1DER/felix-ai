package com.felix.faze

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily

/**
 * The design tokens of the web UI (:root in core/web/app.css), with the same names where possible. The accent pair is state, so
 * changing the accent in Settings recolours every screen that reads it.
 */
object Palette {
    private var accentState by mutableStateOf(Color(0xFF5CC8FF))
    private var partnerState by mutableStateOf(Color(0xFF3D7BFF))

    val Accent: Color get() = accentState
    val Blue: Color get() = partnerState // --accent-2
    val GlowSoft: Color get() = accentState.copy(alpha = 0.14f) // --glow-soft
    val Glow: Color get() = accentState.copy(alpha = 0.40f) // --glow

    fun setAccent(a: Accent) {
        accentState = Color(a.light)
        partnerState = Color(a.partner)
    }

    /** "dark" (the default blue-black), "light" or "black" (pure black, so AMOLED pixels switch off). */
    private var modeState by mutableStateOf("dark")
    val mode: String get() = modeState
    fun setMode(m: String) { modeState = if (m == "light" || m == "black") m else "dark" }
    private fun pick(dark: Long, light: Long, black: Long = dark) = Color(when (modeState) { "light" -> light; "black" -> black; else -> dark })

    val Bg: Color get() = pick(0xFF04060B, 0xFFF7F8FC, 0xFF000000)
    val Bg1: Color get() = pick(0xFF080C15, 0xFFEEF0F7, 0xFF000000)
    val Surface: Color get() = pick(0xFF0E1421, 0xFFFFFFFF, 0xFF0A0A0C)
    val Surface2: Color get() = pick(0xFF151D2F, 0xFFE9ECF5, 0xFF141418)
    val Glass: Color get() = pick(0xA80E1422, 0xE8FFFFFF, 0xCC000000)
    val Scrim: Color get() = pick(0x9E020409, 0x66101828, 0xB3000000)
    val AccentInk = Color(0xFF04101C)
    val Text: Color get() = pick(0xFFE9EEFB, 0xFF151B2B, 0xFFEDEDF2)
    val Dim: Color get() = pick(0xFFA5B1CA, 0xFF4A5470, 0xFFA8A8B4)
    val Muted: Color get() = pick(0xFF6D7A98, 0xFF7D87A0, 0xFF6E6E7A)
    val Line: Color get() = pick(0x2182AFFF, 0x24304070, 0x26FFFFFF)
    val Line2: Color get() = pick(0x4282AFFF, 0x44304070, 0x40FFFFFF)
    val Ok = Color(0xFF59D9A0)
    val Warn = Color(0xFFF3C969)
    val Bad = Color(0xFFFF7A8A)
    val Faint: Color get() = if (modeState == "light") Color(0x0A000000) else Color(0x08FFFFFF)
}

/** Whether the animated core and entrance animations run (the "Animations" switch). */
val LocalMotion = compositionLocalOf { true }

/** The font for reading text (chat messages): System, Serif or Mono, as in --font-read. */
val LocalReadFont = compositionLocalOf<FontFamily> { FontFamily.Default }

@Composable
fun FazeTheme(content: @Composable () -> Unit) {
    val make = if (Palette.mode == "light") androidx.compose.material3.lightColorScheme() else darkColorScheme()
    MaterialTheme(
        colorScheme = make.copy(
            primary = Palette.Accent,
            onPrimary = Palette.AccentInk,
            background = Palette.Bg,
            onBackground = Palette.Text,
            surface = Palette.Surface,
            onSurface = Palette.Text,
            surfaceVariant = Palette.Surface2,
            onSurfaceVariant = Palette.Dim,
            outline = Palette.Line2,
        ),
        content = content,
    )
}

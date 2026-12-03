package com.felix.faze

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** The bars of the dictation waveform: the last [max] loudness readings, oldest first. */
object WaveHistory {
    fun push(old: List<Float>, level: Float, max: Int = 28): List<Float> = (old + level.coerceIn(0f, 1f)).takeLast(max)
}

/** A live waveform of the microphone: new readings come in on the right and slide left. */
@Composable
fun DictationWave(level: () -> Float, modifier: Modifier = Modifier) {
    var bars by remember { mutableStateOf(List(28) { 0f }) }
    LaunchedEffect(Unit) {
        while (true) {
            bars = WaveHistory.push(bars, level())
            delay(70)
        }
    }
    val color = Palette.Dim
    Canvas(modifier.size(width = 112.dp, height = 30.dp)) {
        val step = size.width / bars.size
        val minBar = 4.dp.toPx()
        bars.forEachIndexed { i, v ->
            val h = minBar + v * (size.height - minBar)
            val x = step * i + step / 2
            drawLine(color, Offset(x, (size.height - h) / 2), Offset(x, (size.height + h) / 2), strokeWidth = 2.5.dp.toPx(), cap = StrokeCap.Round)
        }
    }
}

/** A square button of the dictation bar: discard (✕) or accept (✓). */
@Composable
fun DictationButton(icon: Ico, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = Modifier.size(46.dp).clip(shape).background(Palette.Faint).border(1.dp, Palette.Line2, shape).clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) { FazeIcon(icon, Palette.Text, 24.dp) }
}

/** The text already in the box, then the words being dictated: bright blue when just heard, settling to dim grey after about three seconds. */
@Composable
fun LiveDraftText(prefix: String, draft: () -> List<DraftWord>) {
    var now by remember { mutableStateOf(android.os.SystemClock.uptimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = android.os.SystemClock.uptimeMillis(); delay(100) } }
    val fresh = Palette.Blue
    val settled = Palette.Dim.copy(alpha = 0.75f)
    val text: AnnotatedString = buildAnnotatedString {
        if (prefix.isNotEmpty()) { withStyle(SpanStyle(color = Palette.Text)) { append(prefix.trimEnd()) }; append(" ") }
        for ((i, w) in draft().withIndex()) {
            if (i > 0) append(" ")
            withStyle(SpanStyle(color = lerp(fresh, settled, DraftWords.fade(now - w.born)))) { append(w.text) }
        }
    }
    BasicText(text, style = TextStyle(color = Palette.Text, fontSize = 17.sp, lineHeight = 24.sp), maxLines = 5)
}

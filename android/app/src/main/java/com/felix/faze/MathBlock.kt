package com.felix.faze

import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.noties.jlatexmath.JLatexMathAndroid
import ru.noties.jlatexmath.JLatexMathDrawable

/** Draws a LaTeX formula as a picture (stacked fractions, roots, boxes), the way ChatGPT shows maths. Falls back to plain symbols when it cannot be typeset. */
object MathRender {
    private var ready = false
    private val cache = LruCache<String, Bitmap>(40)

    fun init(context: android.content.Context) {
        if (ready) return
        try { JLatexMathAndroid.init(context.applicationContext); ready = true } catch (_: Throwable) { }
    }

    fun draw(context: android.content.Context, latex: String, sizePx: Float, color: Int): Bitmap? {
        init(context)
        if (!ready || latex.isBlank()) return null
        val key = "$sizePx|$color|$latex"
        cache.get(key)?.let { return it }
        return try {
            val d = JLatexMathDrawable.builder(latex).textSize(sizePx).color(color).padding(6).build()
            val w = d.intrinsicWidth.coerceAtLeast(1)
            val h = d.intrinsicHeight.coerceAtLeast(1)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            d.setBounds(0, 0, w, h)
            d.draw(Canvas(bmp))
            cache.put(key, bmp)
            bmp
        } catch (_: Throwable) { null }
    }
}

@Composable
fun MathBlock(latex: String) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val size = with(density) { 21.sp.toPx() }
    val bmp = remember(latex, size) { MathRender.draw(context, latex, size, 0xFFF2F4FA.toInt()) }
    Box(Modifier.fillMaxWidth().padding(vertical = 10.dp).horizontalScroll(rememberScrollState()), contentAlignment = Alignment.Center) {
        if (bmp != null) Image(bmp.asImageBitmap(), contentDescription = MathLite.plain(latex))
        else Text(MathLite.plain(latex), color = Palette.Text, fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic, fontSize = 19.sp)
    }
}

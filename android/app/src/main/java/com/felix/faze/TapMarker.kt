package com.felix.faze

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager

/** Where the AI is about to touch the screen. */
interface Marks {
    fun tap(x: Int, y: Int, long: Boolean = false)
    fun swipe(x1: Int, y1: Int, x2: Int, y2: Int)
}

/** Hands that show a marker at each touch before doing it, so the person can see what the AI is pressing. */
class MarkedHands(private val inner: Hands, private val marks: Marks) : Hands {
    override fun tap(x: Int, y: Int): String { marks.tap(x, y); return inner.tap(x, y) }
    override fun longPress(x: Int, y: Int): String { marks.tap(x, y, long = true); return inner.longPress(x, y) }
    override fun swipe(x1: Int, y1: Int, x2: Int, y2: Int): String { marks.swipe(x1, y1, x2, y2); return inner.swipe(x1, y1, x2, y2) }
    override fun typeText(text: String): String = inner.typeText(text)
    override fun pressKey(key: String): String = inner.pressKey(key)
}

/**
 * A see-through, untouchable layer over every app that draws a ring where a tap lands and an arrow along a swipe, then fades.
 * Needs the "display over other apps" permission (the same one the bubble uses); without it nothing is drawn and nothing breaks.
 */
class TapMarker(context: Context) : Marks {
    private val context = context.applicationContext
    private val wm = this.context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val main = Handler(Looper.getMainLooper())
    private var layer: MarkLayer? = null

    private class Mark(val x: Float, val y: Float, val x2: Float, val y2: Float, val born: Long, val ms: Long, val swipe: Boolean)

    override fun tap(x: Int, y: Int, long: Boolean) = add(Mark(x.toFloat(), y.toFloat(), x.toFloat(), y.toFloat(), now(), if (long) 1100L else 750L, false))

    override fun swipe(x1: Int, y1: Int, x2: Int, y2: Int) = add(Mark(x1.toFloat(), y1.toFloat(), x2.toFloat(), y2.toFloat(), now(), 650L, true))

    private fun now() = android.os.SystemClock.uptimeMillis()

    private fun add(m: Mark) {
        main.post {
            try {
                if (!android.provider.Settings.canDrawOverlays(context)) return@post
                val v = layer ?: attach() ?: return@post
                v.add(m)
            } catch (e: Throwable) {
                // a marker must never break a tap
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attach(): MarkLayer? {
        val p = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        )
        p.gravity = Gravity.TOP or Gravity.START
        p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        val v = MarkLayer(context) { detach() }
        return try {
            wm.addView(v, p)
            layer = v
            v
        } catch (e: Exception) {
            null
        }
    }

    private fun detach() {
        layer?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        layer = null
    }

    private inner class MarkLayer(context: Context, private val empty: () -> Unit) : View(context) {
        private val marks = ArrayList<Mark>()
        private val density = context.resources.displayMetrics.density
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3f * density; color = Color.WHITE }
        private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = Color.parseColor("#E53935") }
        private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 4f * density; strokeCap = Paint.Cap.ROUND; color = Color.parseColor("#E53935") }

        fun add(m: Mark) { marks.add(m); invalidate() }

        override fun onDraw(canvas: Canvas) {
            val t = now()
            marks.removeAll { t - it.born > it.ms }
            if (marks.isEmpty()) { post { empty() }; return }
            for (m in marks) {
                val f = ((t - m.born).toFloat() / m.ms).coerceIn(0f, 1f)
                val alpha = ((1f - f * f) * 255).toInt()
                if (m.swipe) {
                    line.alpha = alpha
                    dot.alpha = alpha
                    canvas.drawLine(m.x, m.y, m.x2, m.y2, line)
                    canvas.drawCircle(m.x, m.y, 8f * density, dot)
                    val px = m.x + (m.x2 - m.x) * f
                    val py = m.y + (m.y2 - m.y) * f
                    canvas.drawCircle(px, py, 14f * density, dot)
                } else {
                    ring.alpha = alpha
                    dot.alpha = alpha
                    canvas.drawCircle(m.x, m.y, (16f + 30f * f) * density, ring)
                    canvas.drawCircle(m.x, m.y, 9f * density, dot)
                }
            }
            postInvalidateOnAnimation()
        }
    }
}

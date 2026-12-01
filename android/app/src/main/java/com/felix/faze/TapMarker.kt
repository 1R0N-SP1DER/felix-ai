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
 * A see-through, untouchable layer over every app that draws a blue disc inside a ring where a tap lands and a trail of them along a swipe, then fades.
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
        private val blue = Color.parseColor("#2196F3")
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3f * density; color = blue }
        private val disc = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = blue }

        /** A soft blue disc inside a ring, the look of Android's own "Show taps". */
        private fun circle(canvas: Canvas, x: Float, y: Float, scale: Float, alpha: Float) {
            val r = 22f * density * scale
            disc.alpha = (alpha * 110).toInt()
            ring.alpha = (alpha * 255).toInt()
            canvas.drawCircle(x, y, r, disc)
            canvas.drawCircle(x, y, r, ring)
        }

        fun add(m: Mark) { marks.add(m); invalidate() }

        override fun onDraw(canvas: Canvas) {
            val t = now()
            marks.removeAll { t - it.born > it.ms }
            if (marks.isEmpty()) { post { empty() }; return }
            for (m in marks) {
                val f = ((t - m.born).toFloat() / m.ms).coerceIn(0f, 1f)
                val fade = (1f - f * f).coerceIn(0f, 1f)
                if (m.swipe) {
                    // the finger's path: circles from the start to where the swipe has got to
                    val steps = 14
                    for (k in 0..steps) {
                        val u = k / steps.toFloat()
                        if (u > f + 0.05f) break
                        circle(canvas, m.x + (m.x2 - m.x) * u, m.y + (m.y2 - m.y) * u, 0.7f, fade * (0.35f + 0.65f * u))
                    }
                } else {
                    circle(canvas, m.x, m.y, 1f + 0.35f * f, fade)
                }
            }
            postInvalidateOnAnimation()
        }
    }
}

/**
 * Android's own "Show taps" circles, switched on while Faze is driving the screen and put back after a quiet spell. The same trick the Termux version used.
 * Needs root to change the setting; a failure never matters, it is only a cursor.
 */
class TouchCursor(
    private val run: (String) -> String,
    private val now: () -> Long,
    private val later: (Long, () -> Unit) -> Unit,
) {
    private var on = false
    private var prev = "0"
    private var last = 0L

    @Synchronized
    fun touch() {
        last = now()
        if (!on) {
            try {
                val p = run("settings get system show_touches").trim()
                prev = if (p == "0" || p == "1") p else "0"
                run("settings put system show_touches 1")
                on = true
            } catch (e: Exception) {
                return
            }
        }
        later(IDLE_MS) { settle() }
    }

    @Synchronized
    fun settle() {
        if (!on) return
        if (now() - last >= IDLE_MS) off() else later(IDLE_MS) { settle() }
    }

    @Synchronized
    fun off() {
        if (!on) return
        on = false
        try { run("settings put system show_touches $prev") } catch (_: Exception) {}
    }

    companion object { const val IDLE_MS = 6000L }
}

/** The system circles for taps, through [TouchCursor]. */
class SystemTaps(private val cursor: TouchCursor) : Marks {
    override fun tap(x: Int, y: Int, long: Boolean) = cursor.touch()
    override fun swipe(x1: Int, y1: Int, x2: Int, y2: Int) = cursor.touch()
}

/** The app's own blue ring (the overlay) whenever it may draw over apps, so it looks the same rooted or not. Android's own circles only when it may not and root is there. */
class PickMarks(private val root: Marks, private val overlay: Marks, private val useRoot: () -> Boolean) : Marks {
    private fun pick() = if (useRoot()) root else overlay
    override fun tap(x: Int, y: Int, long: Boolean) = pick().tap(x, y, long)
    override fun swipe(x1: Int, y1: Int, x2: Int, y2: Int) = pick().swipe(x1, y1, x2, y2)
}

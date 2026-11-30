package com.felix.faze

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

/** The words on the working card for the tool that ran last. */
object WorkText {
    fun line(lastTool: String?): String {
        val name = lastTool?.substringBefore(" (failed)")?.trim().orEmpty()
        return when (name) {
            "" -> "Thinking…"
            "open_app" -> "Opening an app…"
            "install_app" -> "Opening Google Play…"
            "open_url" -> "Opening a link…"
            "search_web" -> "Searching the web…"
            "read_screen" -> "Reading the screen…"
            "tap", "long_press", "swipe", "type_text", "press_key" -> "Working on the screen…"
            "plan_route" -> "Planning the route…"
            "delegate" -> "Asking helper models…"
            "get_weather" -> "Checking the weather…"
            else -> "Working: " + name.replace('_', ' ') + "…"
        }
    }
}

/**
 * A small floating card for when Faze is still working but another app is on screen (it opened one itself, or you left):
 * it says what is happening, a tap brings Faze back, and Stop ends the response. It can be dragged out of the way.
 * Needs the display-over-apps permission; without it nothing is shown.
 */
class WorkWindow(context: Context, private val line: () -> String, private val onStop: () -> Unit) {
    private val context = context.applicationContext
    private val wm = this.context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val main = Handler(Looper.getMainLooper())
    private var card: View? = null
    private var label: TextView? = null
    private var params: WindowManager.LayoutParams? = null
    private val tick = object : Runnable {
        override fun run() {
            label?.text = line()
            if (card != null) main.postDelayed(this, 700)
        }
    }

    fun show() = main.post {
        try {
            if (card != null || !android.provider.Settings.canDrawOverlays(context)) return@post
            val d = context.resources.displayMetrics.density
            val text = TextView(context).apply { setTextColor(Color.WHITE); textSize = 13f; text = line(); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; maxWidth = (190 * d).toInt() }
            val stop = TextView(context).apply {
                setTextColor(Color.parseColor("#FF8A80")); textSize = 13f; this.text = "■ Stop"
                setPadding((14 * d).toInt(), (6 * d).toInt(), (4 * d).toInt(), (6 * d).toInt())
                setOnClickListener { onStop() }
            }
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding((16 * d).toInt(), (8 * d).toInt(), (12 * d).toInt(), (8 * d).toInt())
                background = GradientDrawable().apply { cornerRadius = 28 * d; setColor(Color.parseColor("#EE14181F")); setStroke((1 * d).toInt().coerceAtLeast(1), Color.parseColor("#44FFFFFF")) }
                elevation = 8 * d
                addView(text)
                addView(stop)
            }
            val p = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT,
            )
            p.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            p.y = (120 * d).toInt()
            row.setOnTouchListener(Drag(p))
            wm.addView(row, p)
            card = row
            label = text
            params = p
            main.postDelayed(tick, 700)
        } catch (e: Throwable) {
            card = null
        }
    }

    fun hide() = main.post {
        main.removeCallbacks(tick)
        card?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        card = null
        label = null
    }

    private fun openApp() {
        context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
    }

    @SuppressLint("ClickableViewAccessibility")
    private inner class Drag(private val p: WindowManager.LayoutParams) : View.OnTouchListener {
        private var downX = 0f
        private var downY = 0f
        private var startX = 0
        private var startY = 0
        private var moved = false

        override fun onTouch(v: View, e: MotionEvent): Boolean {
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; startX = p.x; startY = p.y; moved = false }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(e.rawX - downX) > 12 || abs(e.rawY - downY) > 12) moved = true
                    if (moved) {
                        p.x = startX + (e.rawX - downX).toInt()
                        p.y = startY + (e.rawY - downY).toInt()
                        try { wm.updateViewLayout(v, p) } catch (_: Exception) {}
                    }
                }
                MotionEvent.ACTION_UP -> if (!moved) openApp()
            }
            return true
        }
    }
}

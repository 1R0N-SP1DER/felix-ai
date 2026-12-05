package com.felix.faze

import android.os.Looper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Draws the voice overlay on the JVM with a made-up conversation and saves it as a picture (the CI log prints it). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class OverlayShotTest {
    private class Host : OverlayHost {
        var view: View? = null
        override fun attach(view: View) { this.view = view }
        override fun detach(view: View) { this.view = null }
        override fun finish() {}
    }

    private fun shot(name: String, fill: (FazeCore) -> Unit) {
        val dir = File("build/screenshots"); dir.mkdirs()
        System.setProperty("roborazzi.test.record", "true")
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val core = FazeCore(app)
        val host = Host()
        val overlay = OverlayWindow(app, core, host)
        assertTrue(overlay.show())
        fill(core)
        shadowOf(Looper.getMainLooper()).idle()
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(300))
        val v = host.view!!
        val w = View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY)
        val h = View.MeasureSpec.makeMeasureSpec(2316, View.MeasureSpec.EXACTLY)
        v.measure(w, h); v.layout(0, 0, 1080, 2316)
        try {
            v.captureRoboImage(File(dir, "$name.png").path)
        } catch (e: Throwable) {
            File(dir, "$name.txt").writeText(e.toString() + "\n" + e.stackTrace.take(25).joinToString("\n"))
            throw e
        }
        assertTrue(File(dir, "$name.png").length() > 1000)
    }

    @Test fun overlayWaiting() = shot("overlay_waiting") { }

    @Test fun overlayWithAFormattedReply() = shot("overlay_reply") { core ->
        core.messages.add(ChatMessage(1, "user", "Okay I need a plan, I want to start learning Rust but I keep bouncing off it. What should I do differently this time?"))
        core.messages.add(ChatMessage(2, "assistant",
            "Honestly, bouncing off Rust is the normal experience, so don't read it as a sign you're bad at this.\n\n" +
                "Here's what tends to work:\n\n- **Build something tiny first.** A command-line tool you actually want beats any tutorial.\n" +
                "- **Fight the borrow checker on purpose** with `let` and `&` in small examples until it clicks.\n- **Read errors slowly.** Rust's messages are unusually good.\n\n" +
                "## A simple first week\n\n1. Day 1-2: the Book, chapters 1-4\n2. Day 3-4: rewrite a script you already have\n3. Day 5+: add one feature a day\n\nWant me to pick the first project with you?"))
    }
}

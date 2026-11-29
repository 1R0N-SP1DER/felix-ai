package com.felix.faze

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.provider.Settings

/** Getting Faze's accessibility service switched on: by itself with root, otherwise by asking the person once with a notification that opens the right Android page. */
object A11yAccess {
    const val SERVICE = "com.felix.faze/com.felix.faze.FazeAccessibilityService"
    private const val CHANNEL = "access"
    private var lastPrompt = 0L

    /** The list of enabled services with ours in it (and nothing else changed). */
    fun merged(current: String?): String {
        val have = current.orEmpty().split(':').filter { it.isNotBlank() && it != "null" }
        return if (have.any { it.equals(SERVICE, true) || it.equals("com.felix.faze/.FazeAccessibilityService", true) }) have.joinToString(":") else (have + SERVICE).joinToString(":")
    }

    /** With root: switch the service on in Android's secure settings. Blocking; call off the main thread. */
    fun enableWithRoot(): Boolean = try {
        val cur = Su.run("settings get secure enabled_accessibility_services", 8000).trim()
        Su.run("settings put secure enabled_accessibility_services ${merged(cur)}; settings put secure accessibility_enabled 1", 8000)
        true
    } catch (e: Exception) { false }

    /** Without root: a notification, at most once a minute, that opens Android's Accessibility page. */
    fun prompt(context: Context, now: Long = System.currentTimeMillis()) {
        if (now - lastPrompt < 60_000) return
        lastPrompt = now
        try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Screen control", NotificationManager.IMPORTANCE_HIGH))
            val open = PendingIntent.getActivity(context, 77, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val n = android.app.Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_faze)
                .setContentTitle("Another phone wants to see this screen")
                .setContentText("Tap, then turn on Faze under Accessibility.")
                .setContentIntent(open).setAutoCancel(true).build()
            nm.notify(7701, n)
        } catch (_: Exception) { }
    }
}

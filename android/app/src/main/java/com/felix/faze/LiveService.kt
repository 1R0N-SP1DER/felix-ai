package com.felix.faze

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat

/**
 * Keeps a spoken conversation (live mode or voice chat) alive when the app is left. A foreground service of type "microphone", started
 * while the app is on screen (the one moment Android allows it), is what keeps the microphone working in the background. While the app
 * is not on screen it also draws the floating [BubbleWindow], so the conversation, and any tool it runs, carries on outside the app.
 */
class LiveService : Service() {
    private val core: FazeCore get() = (application as FazeApp).core
    private val handler = Handler(Looper.getMainLooper())
    private var bubble: BubbleWindow? = null
    private var ticking = false
    private val tick = object : Runnable {
        override fun run() {
            update()
            if (ticking) handler.postDelayed(this, 120)
        }
    }

    private var cpu: android.os.PowerManager.WakeLock? = null
    private var wifi: android.net.wifi.WifiManager.WifiLock? = null

    /** Keeps the processor and Wi-Fi awake while a conversation runs, so the connection is not cut when the screen goes off. */
    private fun holdAwake() {
        try {
            if (cpu == null) cpu = getSystemService(android.os.PowerManager::class.java).newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "faze:live").apply { setReferenceCounted(false); acquire(4 * 60 * 60_000L) }
            if (wifi == null) wifi = applicationContext.getSystemService(android.net.wifi.WifiManager::class.java).createWifiLock(android.net.wifi.WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "faze:live").apply { setReferenceCounted(false); acquire() }
        } catch (e: Exception) { /* a lock that cannot be taken is not worth stopping for */ }
    }

    private fun letSleep() {
        try { cpu?.takeIf { it.isHeld }?.release() } catch (e: Exception) { }
        try { wifi?.takeIf { it.isHeld }?.release() } catch (e: Exception) { }
        cpu = null; wifi = null
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            core.closeLiveScreen()
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            ServiceCompat.startForeground(this, NOTE_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } catch (e: Exception) {
            core.reportStatus("couldn't keep going outside the app: ${e.message ?: e.javaClass.simpleName}")
            stopSelf()
            return START_NOT_STICKY
        }
        holdAwake()
        if (bubble == null) bubble = BubbleWindow(this)
        if (!ticking) {
            ticking = true
            handler.post(tick)
        }
        return START_NOT_STICKY
    }

    /** The bubble shows only while a conversation is going and the app is not on screen. */
    private fun update() {
        val b = bubble ?: return
        if (!(core.liveOn || core.voiceOn) || core.appVisible || core.overlayUp || !b.canShow()) {
            b.hide()
            return
        }
        b.show()
        val speaking = (core.liveOn && core.liveState == LiveSession.SPEAKING) || (core.voiceOn && core.speaking)
        b.update(if (speaking) core.outLevel else core.micLevel, speaking, core.micMuted)
    }

    private fun notification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Live voice", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 2, Intent(this, LiveService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_faze)
            .setContentTitle("Faze is live")
            .setContentText("Tap to open")
            .setContentIntent(open)
            .addAction(0, "Stop", stop)
            .setOngoing(true)
            .setSilent(true)
            .build()
    }

    override fun onDestroy() {
        ticking = false
        letSleep()
        handler.removeCallbacks(tick)
        bubble?.hide()
        bubble = null
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "com.felix.faze.LIVE_STOP"
        private const val CHANNEL = "live"
        private const val NOTE_ID = 7
    }
}

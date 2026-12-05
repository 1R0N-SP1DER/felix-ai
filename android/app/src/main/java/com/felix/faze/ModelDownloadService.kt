package com.felix.faze

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder

/** Keeps model downloads going while Faze is in the background; stops itself when nothing is downloading. */
class ModelDownloadService : Service() {
    @Volatile private var alive = true

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Model downloads", NotificationManager.IMPORTANCE_LOW))
        startForeground(ID, note("Downloading models…"), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        Thread {
            while (alive) {
                val core = (applicationContext as? FazeApp)?.core
                val dl = core?.downloader
                if (dl == null || dl.activeCount() == 0) break
                val run = dl.running()
                val done = run.sumOf { it.done }; val total = run.sumOf { it.total }
                val pct = if (total > 0) (done * 100 / total).toInt() else 0
                nm.notify(ID, note("${run.size} model(s) downloading, $pct%"))
                try { Thread.sleep(1000) } catch (_: InterruptedException) { break }
            }
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }.start()
        return START_NOT_STICKY
    }

    override fun onDestroy() { alive = false }

    private fun note(text: String): Notification =
        Notification.Builder(this, CHANNEL).setSmallIcon(android.R.drawable.stat_sys_download).setContentTitle("FAZE").setContentText(text).setOngoing(true).build()

    companion object {
        private const val CHANNEL = "model_downloads"
        private const val ID = 4412
        fun begin(c: Context) { try { c.startForegroundService(Intent(c, ModelDownloadService::class.java)) } catch (_: Exception) { } }
    }
}

package com.felix.faze

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

data class NoteEntry(val app: String, val title: String, val text: String, val time: Long)

/** The last notifications seen, newest first, kept in memory only (never written to disk). */
object NoteLog {
    private val items = ArrayList<NoteEntry>()

    @Synchronized fun add(e: NoteEntry, max: Int = 50) {
        items.removeAll { it.app == e.app && it.title == e.title && it.text == e.text } // an updated notification replaces itself
        items.add(0, e)
        while (items.size > max) items.removeAt(items.size - 1)
    }

    @Synchronized fun recent(count: Int): List<NoteEntry> = items.take(count)
    @Synchronized fun clear() = items.clear()
}

/** Listens for notifications once the user switches on Notification access for Faze. Only Faze's own reads ever use what it hears. */
class FazeNotifications : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        val n = sbn.notification ?: return
        if (n.flags and android.app.Notification.FLAG_GROUP_SUMMARY != 0) return
        val title = n.extras?.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (n.extras?.getCharSequence(android.app.Notification.EXTRA_BIG_TEXT) ?: n.extras?.getCharSequence(android.app.Notification.EXTRA_TEXT))?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return
        val app = try { packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString() } catch (e: Exception) { sbn.packageName }
        NoteLog.add(NoteEntry(app, title, text, sbn.postTime))
    }

    override fun onListenerConnected() {
        // what is already in the shade when access is switched on
        try { activeNotifications?.forEach { onNotificationPosted(it) } } catch (e: Exception) { /* not ready */ }
    }
}

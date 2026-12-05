package com.felix.faze

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

/** The phone side of the tools. Each call is a thin wrapper over one Android API, with the failure explained in words. */
class AndroidDevice(private val context: Context) : DeviceApi {

    override fun now(): String {
        val zone = TimeZone.getDefault()
        val format = SimpleDateFormat("EEEE, d MMMM yyyy, HH:mm", Locale.getDefault())
        format.timeZone = zone
        return format.format(Date()) + " (" + zone.id + ")"
    }

    override fun battery(): String {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?: throw ToolFailure("battery information is not available")
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        if (level < 0 || scale <= 0) throw ToolFailure("battery information is not available")
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        return "Battery is at ${(level * 100f / scale).roundToInt()}%" + if (charging) ", charging" else ", not charging"
    }

    override fun wifi(): String {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: throw ToolFailure("network information is not available")
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        return when {
            caps == null -> "There is no network connection."
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Connected to Wi-Fi."
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Not on Wi-Fi; using mobile data."
            else -> "Connected, not through Wi-Fi."
        }
    }

    override fun setVolume(level: Int): String {
        val audio = context.getSystemService(AudioManager::class.java) ?: throw ToolFailure("the audio service is not available")
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, (level / 15f * max).roundToInt(), 0)
        return "Media volume set to $level of 15."
    }

    private fun launcherApps(): List<Pair<String, String>> {
        val pm = context.packageManager
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(main, 0)
            .map { Pair(it.loadLabel(pm).toString(), it.activityInfo.packageName) }
            .distinctBy { it.second }
            .sortedBy { it.first.lowercase() }
    }

    override fun openApp(name: String): String {
        val match = AppMatch.find(name, launcherApps())
            ?: throw ToolFailure("I couldn't find an app called $name. Try list_apps to see what is installed.")
        val intent = context.packageManager.getLaunchIntentForPackage(match.second)
            ?: throw ToolFailure("${match.first} cannot be launched")
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return "Opened ${match.first}."
    }

    override fun listApps(search: String): String {
        val q = search.trim().lowercase()
        val apps = launcherApps().map { it.first }.filter { q.isEmpty() || it.lowercase().contains(q) }
        if (apps.isEmpty()) return if (q.isEmpty()) "No launchable apps were found." else "No installed app matches \"$search\"."
        val shown = apps.take(60)
        return "Installed apps (${apps.size}): " + shown.joinToString(", ") + if (apps.size > shown.size) ", and ${apps.size - shown.size} more." else "."
    }

    override fun openUrl(url: String): String {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return "Opened $url."
    }

    private fun launch(intent: Intent, what: String): String {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try { context.startActivity(intent) } catch (e: android.content.ActivityNotFoundException) { throw ToolFailure("no app on this phone can $what") } catch (e: SecurityException) { throw ToolFailure("Android did not let Faze $what: ${e.message ?: "permission denied"}") }
        return ""
    }

    override fun setAlarm(hour: Int, minute: Int, label: String, days: List<Int>): String {
        val i = Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, hour).putExtra(AlarmClock.EXTRA_MINUTES, minute)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        if (label.isNotEmpty()) i.putExtra(AlarmClock.EXTRA_MESSAGE, label)
        if (days.isNotEmpty()) i.putExtra(AlarmClock.EXTRA_DAYS, ArrayList(days))
        launch(i, "set alarms")
        val repeat = if (days.isEmpty()) "" else " (repeating)"
        return "Alarm set for %02d:%02d%s. Check the clock app if you want to see it listed.".format(hour, minute, repeat)
    }

    override fun setTimer(seconds: Int, label: String): String {
        val i = Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, seconds).putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        if (label.isNotEmpty()) i.putExtra(AlarmClock.EXTRA_MESSAGE, label)
        launch(i, "start timers")
        return "Timer started for ${seconds / 60} min ${seconds % 60} s."
    }

    override fun addEvent(title: String, startMillis: Long, endMillis: Long, location: String, notes: String, allDay: Boolean): String {
        val i = Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI).putExtra(CalendarContract.Events.TITLE, title)
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMillis).putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMillis)
        if (allDay) i.putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, true)
        if (location.isNotEmpty()) i.putExtra(CalendarContract.Events.EVENT_LOCATION, location)
        if (notes.isNotEmpty()) i.putExtra(CalendarContract.Events.DESCRIPTION, notes)
        launch(i, "add calendar events")
        return "Opened the calendar with '$title' filled in. The user still has to tap Save; read_screen and tap Save if they asked you to finish it."
    }

    override fun navigate(destination: String, mode: String, show: Boolean): String {
        val q = Uri.encode(destination)
        val m = when (mode) { "walking" -> "w"; "bicycling", "cycling", "bike" -> "b"; "transit" -> "r"; else -> "d" }
        val uri = if (show) Uri.parse("geo:0,0?q=$q") else Uri.parse("google.navigation:q=$q&mode=$m")
        val i = Intent(Intent.ACTION_VIEW, uri)
        if (!show && context.packageManager.getLaunchIntentForPackage("com.google.android.apps.maps") != null) i.setPackage("com.google.android.apps.maps")
        launch(i, "show maps")
        return if (show) "Showing $destination on the map." else "Navigation to $destination started."
    }

    private fun need(perms: List<String>, what: String) {
        if (!PermissionBridge.ensure(context, perms)) throw ToolFailure("the user did not allow $what, so I cannot do that. They can allow it in Android's App info for Faze.")
    }

    override fun readCalendar(days: Int): String {
        need(listOf(android.Manifest.permission.READ_CALENDAR), "Calendar access")
        val from = System.currentTimeMillis()
        val to = from + days * 86_400_000L
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also { android.content.ContentUris.appendId(it, from); android.content.ContentUris.appendId(it, to) }.build()
        val fmt = SimpleDateFormat("EEE d MMM HH:mm", Locale.getDefault())
        val day = SimpleDateFormat("EEE d MMM", Locale.getDefault())
        val lines = ArrayList<String>()
        context.contentResolver.query(uri, arrayOf(CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.END,
            CalendarContract.Instances.EVENT_LOCATION, CalendarContract.Instances.ALL_DAY), null, null, CalendarContract.Instances.BEGIN + " ASC")?.use { c ->
            while (c.moveToNext() && lines.size < 40) {
                val allDay = c.getInt(4) == 1
                val begin = c.getLong(1)
                val where = c.getString(3).orEmpty().let { if (it.isBlank()) "" else " at $it" }
                lines.add((if (allDay) day.format(Date(begin)) + " (all day)" else fmt.format(Date(begin)) + " to " + SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(c.getLong(2)))) +
                    ": " + c.getString(0).orEmpty().ifBlank { "(no title)" } + where)
            }
        }
        return if (lines.isEmpty()) "Nothing on the calendar in the next $days day(s)." else "Calendar, next $days day(s):\n" + lines.joinToString("\n")
    }

    override fun findContact(name: String): String {
        need(listOf(android.Manifest.permission.READ_CONTACTS), "Contacts access")
        val seen = LinkedHashSet<String>()
        context.contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " LIKE ?", arrayOf("%$name%"), ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC")?.use { c ->
            while (c.moveToNext() && seen.size < 8) seen.add(c.getString(0).orEmpty() + ": " + c.getString(1).orEmpty())
        }
        return if (seen.isEmpty()) "No contact matches '$name'." else seen.joinToString("\n")
    }

    @android.annotation.SuppressLint("MissingPermission")
    override fun location(): String {
        val both = listOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION)
        PermissionBridge.ensure(context, both)
        if (both.none { context.checkSelfPermission(it) == android.content.pm.PackageManager.PERMISSION_GRANTED })
            throw ToolFailure("the user did not allow Location access, so I cannot do that. They can allow it in Android's App info for Faze.")
        val lm = context.getSystemService(android.location.LocationManager::class.java) ?: throw ToolFailure("this phone has no location service")
        val providers = lm.getProviders(true)
        if (providers.isEmpty()) throw ToolFailure("Location is switched off on the phone: ask the user to turn it on in the quick settings")
        var best: android.location.Location? = providers.mapNotNull { try { lm.getLastKnownLocation(it) } catch (e: SecurityException) { null } }.maxByOrNull { it.time }
        if (best == null || System.currentTimeMillis() - best.time > 10 * 60_000) {
            val latch = java.util.concurrent.CountDownLatch(1)
            var fresh: android.location.Location? = null
            val provider = if (providers.contains(android.location.LocationManager.GPS_PROVIDER)) android.location.LocationManager.GPS_PROVIDER else providers.first()
            val listener = android.location.LocationListener { fresh = it; latch.countDown() }
            try {
                @Suppress("DEPRECATION")
                lm.requestSingleUpdate(provider, listener, android.os.Looper.getMainLooper())
                latch.await(12, java.util.concurrent.TimeUnit.SECONDS)
            } catch (e: Exception) { /* fall back to the last known one */ } finally { lm.removeUpdates(listener) }
            fresh?.let { best = it }
        }
        val loc = best ?: throw ToolFailure("could not get a location fix: ask the user to step outside or turn Location on")
        val place = try {
            @Suppress("DEPRECATION")
            android.location.Geocoder(context, Locale.getDefault()).getFromLocation(loc.latitude, loc.longitude, 1)?.firstOrNull()?.let {
                listOfNotNull(it.thoroughfare, it.subLocality, it.locality, it.adminArea, it.countryName).distinct().joinToString(", ")
            }
        } catch (e: Exception) { null }
        val age = ((System.currentTimeMillis() - loc.time) / 60_000).coerceAtLeast(0)
        return "The phone is ${if (place.isNullOrBlank()) "at" else "near $place ("}%.5f, %.5f${if (place.isNullOrBlank()) "" else ")"}, accurate to about ${loc.accuracy.roundToInt()} m, fix ${if (age < 1) "just now" else "$age min ago"}.".format(Locale.US, loc.latitude, loc.longitude)
    }

    override fun readCallLog(count: Int): String {
        need(listOf(android.Manifest.permission.READ_CALL_LOG), "Call log access")
        val fmt = SimpleDateFormat("EEE d MMM HH:mm", Locale.getDefault())
        val lines = ArrayList<String>()
        context.contentResolver.query(android.provider.CallLog.Calls.CONTENT_URI,
            arrayOf(android.provider.CallLog.Calls.CACHED_NAME, android.provider.CallLog.Calls.NUMBER, android.provider.CallLog.Calls.TYPE, android.provider.CallLog.Calls.DATE, android.provider.CallLog.Calls.DURATION),
            null, null, android.provider.CallLog.Calls.DATE + " DESC")?.use { c ->
            while (c.moveToNext() && lines.size < count) {
                val who = c.getString(0).orEmpty().ifBlank { c.getString(1).orEmpty().ifBlank { "unknown" } }
                val kind = when (c.getInt(2)) {
                    android.provider.CallLog.Calls.MISSED_TYPE -> "missed"
                    android.provider.CallLog.Calls.OUTGOING_TYPE -> "outgoing"
                    android.provider.CallLog.Calls.REJECTED_TYPE -> "rejected"
                    else -> "incoming"
                }
                lines.add("$who, $kind, ${fmt.format(Date(c.getLong(3)))}" + if (c.getLong(4) > 0) ", ${c.getLong(4)} s" else "")
            }
        }
        return if (lines.isEmpty()) "The call log is empty." else lines.joinToString("\n")
    }

    override fun readSms(count: Int, from: String): String {
        need(listOf(android.Manifest.permission.READ_SMS), "SMS access")
        val fmt = SimpleDateFormat("EEE d MMM HH:mm", Locale.getDefault())
        val lines = ArrayList<String>()
        context.contentResolver.query(Uri.parse("content://sms/inbox"), arrayOf("address", "body", "date"),
            if (from.isEmpty()) null else "address LIKE ?", if (from.isEmpty()) null else arrayOf("%$from%"), "date DESC")?.use { c ->
            while (c.moveToNext() && lines.size < count) lines.add("${c.getString(0).orEmpty()} (${fmt.format(Date(c.getLong(2)))}): ${c.getString(1).orEmpty().take(400)}")
        }
        return if (lines.isEmpty()) (if (from.isEmpty()) "No text messages." else "No texts from '$from'.") else lines.joinToString("\n")
    }

    override fun mediaControl(action: String): String {
        val am = context.getSystemService(AudioManager::class.java) ?: throw ToolFailure("audio is not available")
        val key = when (action) {
            "next" -> android.view.KeyEvent.KEYCODE_MEDIA_NEXT
            "previous" -> android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS
            "stop" -> android.view.KeyEvent.KEYCODE_MEDIA_STOP
            else -> android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        }
        am.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, key))
        am.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, key))
        return "Sent $action to the player."
    }

    override fun readNotifications(count: Int): String {
        val enabled = android.provider.Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners").orEmpty().contains(context.packageName)
        if (!enabled) {
            context.startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            throw ToolFailure("Notification access is off. I opened its Settings page: tell the user to switch on Faze there, then ask again.")
        }
        val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        val list = NoteLog.recent(count)
        return if (list.isEmpty()) "No notifications seen yet (only ones that arrive after access was switched on, plus what is in the shade)."
        else list.joinToString("\n") { "${it.app} ${fmt.format(Date(it.time))}: " + listOf(it.title, it.text).filter { t -> t.isNotBlank() }.joinToString(" - ") }
    }

    override fun setFlashlight(on: Boolean): String {
        val cm = context.getSystemService(android.hardware.camera2.CameraManager::class.java) ?: throw ToolFailure("this phone has no flashlight")
        val id = cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
            ?: throw ToolFailure("this phone has no flashlight")
        try { cm.setTorchMode(id, on) } catch (e: Exception) { throw ToolFailure("the flashlight is busy (another app is using the camera)") }
        return "Flashlight is ${if (on) "on" else "off"}."
    }

    override fun setDnd(mode: String): String {
        val nm = context.getSystemService(android.app.NotificationManager::class.java) ?: throw ToolFailure("notifications are not available")
        if (!nm.isNotificationPolicyAccessGranted) {
            context.startActivity(Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            throw ToolFailure("Do Not Disturb access is off. I opened its Settings page: tell the user to switch on Faze there, then ask again.")
        }
        nm.setInterruptionFilter(when (mode) {
            "priority" -> android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY
            "alarms" -> android.app.NotificationManager.INTERRUPTION_FILTER_ALARMS
            "silent" -> android.app.NotificationManager.INTERRUPTION_FILTER_NONE
            else -> android.app.NotificationManager.INTERRUPTION_FILTER_ALL
        })
        return if (mode == "off") "Do Not Disturb is off." else "Do Not Disturb is on ($mode)."
    }

    override fun setBrightness(percent: Int): String {
        if (!android.provider.Settings.System.canWrite(context)) {
            context.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + context.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            throw ToolFailure("Modify system settings is off. I opened its Settings page: tell the user to switch on Faze there, then ask again.")
        }
        val r = context.contentResolver
        if (percent < 0) {
            android.provider.Settings.System.putInt(r, android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE, android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC)
            return "Brightness is automatic."
        }
        android.provider.Settings.System.putInt(r, android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE, android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        android.provider.Settings.System.putInt(r, android.provider.Settings.System.SCREEN_BRIGHTNESS, (percent * 255 / 100).coerceIn(1, 255))
        return "Brightness set to $percent%."
    }

    override fun callNumber(number: String): String {
        need(listOf(android.Manifest.permission.CALL_PHONE), "Phone access")
        launch(Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(number))), "make calls")
        return "Calling $number."
    }

    override fun sendSms(to: String, message: String): String {
        need(listOf(android.Manifest.permission.SEND_SMS), "SMS sending")
        val sms = context.getSystemService(android.telephony.SmsManager::class.java) ?: throw ToolFailure("this phone cannot send texts")
        val parts = sms.divideMessage(message)
        try {
            if (parts.size > 1) sms.sendMultipartTextMessage(to, null, parts, null, null) else sms.sendTextMessage(to, null, message, null, null)
        } catch (e: Exception) { throw ToolFailure("the text could not be sent: ${e.message ?: e.javaClass.simpleName}") }
        return "Text sent to $to."
    }

    override fun stopAlarm(snooze: Boolean): String {
        val i = Intent(if (snooze) AlarmClock.ACTION_SNOOZE_ALARM else AlarmClock.ACTION_DISMISS_ALARM)
        if (!snooze) i.putExtra(AlarmClock.EXTRA_ALARM_SEARCH_MODE, AlarmClock.ALARM_SEARCH_MODE_NEXT)
        launch(i, "stop alarms")
        return (if (snooze) "Asked the clock to snooze the ringing alarm." else "Asked the clock to stop the alarm.") + " If it is still ringing, read_screen and tap Dismiss."
    }

    override fun stopTimer(): String {
        if (Build.VERSION.SDK_INT < 26) throw ToolFailure("this Android is too old to stop a timer by command: read_screen and tap Stop")
        launch(Intent(AlarmClock.ACTION_DISMISS_TIMER), "stop timers")
        return "Asked the clock to stop the timer. If it is still ringing, read_screen and tap Stop."
    }

    override fun identifySong(): String {
        val pm = context.packageManager
        // Google's Search a song listens to humming and singing as well as playing music; Shazam is the quick listener for music nearby
        val tries = listOf(
            Intent("com.google.android.googlequicksearchbox.MUSIC_SEARCH").setPackage("com.google.android.googlequicksearchbox") to "Google's Search a song",
            pm.getLaunchIntentForPackage("com.shazam.android") to "Shazam",
            pm.getLaunchIntentForPackage("com.google.android.googlequicksearchbox") to "the Google app (tap the mic, then Search a song)",
        )
        for ((intent, name) in tries) {
            if (intent == null) continue
            try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return "Opened $name. It listens by itself or the user can sing or hum. Wait about 10 seconds, then read_screen for the result; if it is not listening yet, tap its listen button."
            } catch (e: Exception) { /* try the next one */ }
        }
        throw ToolFailure("no song-recognition app is installed: offer to install Shazam with install_app")
    }

    override fun readClipboard(): String {
        val cm = context.getSystemService(ClipboardManager::class.java) ?: throw ToolFailure("the clipboard is not available")
        val item = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)
        val text = item?.coerceToText(context)?.toString().orEmpty()
        return if (text.isEmpty()) "The clipboard is empty." else text
    }

    override fun writeClipboard(text: String): String {
        val cm = context.getSystemService(ClipboardManager::class.java) ?: throw ToolFailure("the clipboard is not available")
        cm.setPrimaryClip(ClipData.newPlainText("faze", text))
        return "Copied to the clipboard."
    }

    /** Root only: asks the system for the screen's UI tree (`uiautomator dump`) and turns it into text. Tries twice, because the dump fails while the screen is animating. */
    override fun readScreen(): String {
        val file = "/data/local/tmp/faze_ui.xml"
        var last = ""
        for (attempt in 1..2) {
            val pb = ProcessBuilder("su", "-c", "uiautomator dump $file >/dev/null 2>&1; cat $file; rm -f $file")
            pb.redirectErrorStream(true)
            pb.environment().remove("LD_PRELOAD")
            pb.environment().remove("LD_LIBRARY_PATH")
            val p = try { pb.start() } catch (e: Exception) { throw ToolFailure("root is not available, so the screen can't be read") }
            p.outputStream.close()
            val out = java.io.ByteArrayOutputStream()
            val reader = Thread { try { p.inputStream.copyTo(out) } catch (_: Exception) {} }.also { it.start() }
            if (!p.waitFor(12, java.util.concurrent.TimeUnit.SECONDS)) { p.destroyForcibly(); reader.join(500); throw ToolFailure("reading the screen timed out") }
            reader.join(1000)
            last = String(out.toByteArray(), Charsets.UTF_8)
            if (ScreenReader.isDump(last)) return ScreenReader.describe(last, context.packageName)
            if (attempt == 1) Thread.sleep(500)
        }
        throw ToolFailure("the screen could not be read" + (if (last.contains("denied", true) || last.contains("not found", true)) " (is root granted to Faze?)" else " (it may be blocked, or still animating; try again)"))
    }

    override fun vibrate(): String {
        val vibrator: Vibrator = if (Build.VERSION.SDK_INT >= 31) {
            context.getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
        vibrator.vibrate(VibrationEffect.createOneShot(300, VibrationEffect.DEFAULT_AMPLITUDE))
        return "Vibrated."
    }
}

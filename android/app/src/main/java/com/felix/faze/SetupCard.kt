package com.felix.faze

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/** One permission or setting Faze needs for a feature, whether it is on, and what it unlocks. */
data class SetupItem(val id: String, val title: String, val unlocks: String, val ok: Boolean)

/** The checklist as plain data, so it is tested without a phone. [hasRoot] true makes the non-root-only items optional ("not needed with root"). */
object SetupChecks {
    fun items(accessibility: Boolean, capture: Boolean, allFiles: Boolean, termuxInstalled: Boolean, termuxAllowed: Boolean, microphone: Boolean): List<SetupItem> = listOf(
        SetupItem("accessibility", "Accessibility service", "touch, keys, typing and screenshots for a computer or phone controlling this one", accessibility),
        SetupItem("capture", "Screen capture", "live video of this screen and this phone's sound", capture),
        SetupItem("files", "Access to all files", "sharing models and receiving files in Downloads", allFiles),
        SetupItem("mic", "Microphone", "this phone's mic for a computer or phone, and capturing sound", microphone),
        SetupItem("termux", "Termux commands", if (termuxInstalled) "starting offline models without root" else "starting offline models without root (Termux is not installed)", termuxInstalled && termuxAllowed),
    )

    /** What Faze's phone tools need on top of the above: each is on or off with one tap to fix. */
    fun phone(calendar: Boolean, contacts: Boolean, location: Boolean, calls: Boolean, sms: Boolean, notifications: Boolean, dnd: Boolean, writeSettings: Boolean, battery: Boolean = true): List<SetupItem> = listOf(
        SetupItem("calendar", "Calendar", "what is on my calendar, am I free", calendar),
        SetupItem("contacts", "Contacts", "phone numbers by name, calling and texting people", contacts),
        SetupItem("location", "Location", "near me, where am I, weather here", location),
        SetupItem("calls", "Call log", "who called me, missed calls", calls),
        SetupItem("sms", "Text messages", "reading texts and codes", sms),
        SetupItem("notifications", "Notification access", "reading notifications from WhatsApp and other apps", notifications),
        SetupItem("dnd", "Do Not Disturb access", "turning Do Not Disturb on and off", dnd),
        SetupItem("write", "Modify system settings", "changing brightness", writeSettings),
        SetupItem("battery", "Battery: unrestricted", "live mode and the bubble staying alive when you leave the app", battery),
    )

    /** "3 of 5 ready", or a plain all-set line. */
    fun summary(items: List<SetupItem>): String {
        val n = items.count { it.ok }
        return if (n == items.size) "Everything is set up" else "$n of ${items.size} ready"
    }
}

@Composable
fun SetupCard() {
    val context = LocalContext.current
    var tick by remember { mutableStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        owner.lifecycle.addObserver(o)
        onDispose { owner.lifecycle.removeObserver(o) }
    }
    val micAsk = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    val captureAsk = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val d = r.data
        if (r.resultCode == android.app.Activity.RESULT_OK && d != null) ContextCompat.startForegroundService(context, Intent(context, SoundService::class.java).putExtra("code", r.resultCode).putExtra("data", d))
        tick++
    }
    val phoneAsk = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { tick++ }
    val items = remember(tick) { state(context) + phoneState(context) }
    Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
        Hint("With root none of this is needed. Without it, each of these unlocks something. " + SetupChecks.summary(items) + ".")
        for (i in items) {
            Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.size(10.dp).clip(CircleShape).background(if (i.ok) Color(0xFF5EE6A8) else Color(0xFF6D7A98))) {}
                Column(Modifier.weight(1f)) {
                    Text(i.title, color = Palette.Text, fontSize = 14.sp)
                    Text(i.unlocks, color = Palette.Muted, fontSize = 12.sp)
                }
                if (!i.ok) Text("Fix", color = Palette.Accent, fontSize = 14.sp, modifier = Modifier.clickable {
                    when (i.id) {
                        "accessibility" -> open(context, Intent(AndroidSettings.ACTION_ACCESSIBILITY_SETTINGS))
                        "capture" -> captureAsk.launch(context.getSystemService(android.media.projection.MediaProjectionManager::class.java).createScreenCaptureIntent())
                        "files" -> open(context, if (Build.VERSION.SDK_INT >= 30) Intent(AndroidSettings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + context.packageName)) else appSettings(context))
                        "mic" -> micAsk.launch(Manifest.permission.RECORD_AUDIO)
                        "termux" -> open(context, appSettings(context))
                        "calendar" -> phoneAsk.launch(arrayOf(Manifest.permission.READ_CALENDAR))
                        "contacts" -> phoneAsk.launch(arrayOf(Manifest.permission.READ_CONTACTS))
                        "location" -> phoneAsk.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                        "calls" -> phoneAsk.launch(arrayOf(Manifest.permission.READ_CALL_LOG))
                        "sms" -> phoneAsk.launch(arrayOf(Manifest.permission.READ_SMS))
                        "notifications" -> open(context, Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))
                        "dnd" -> open(context, Intent(AndroidSettings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                        "battery" -> open(context, Intent(AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + context.packageName)))
                        "write" -> open(context, Intent(AndroidSettings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + context.packageName)))
                    }
                }.padding(8.dp))
            }
        }
    }
}

private fun appSettings(c: Context) = Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + c.packageName))

private fun open(c: Context, i: Intent) { try { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) { } }

private fun phoneState(c: Context): List<SetupItem> {
    fun has(p: String) = c.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    val nm = c.getSystemService(android.app.NotificationManager::class.java)
    return SetupChecks.phone(
        calendar = has(Manifest.permission.READ_CALENDAR),
        contacts = has(Manifest.permission.READ_CONTACTS),
        location = has(Manifest.permission.ACCESS_FINE_LOCATION) || has(Manifest.permission.ACCESS_COARSE_LOCATION),
        calls = has(Manifest.permission.READ_CALL_LOG),
        sms = has(Manifest.permission.READ_SMS),
        notifications = AndroidSettings.Secure.getString(c.contentResolver, "enabled_notification_listeners").orEmpty().contains(c.packageName),
        dnd = nm?.isNotificationPolicyAccessGranted == true,
        writeSettings = AndroidSettings.System.canWrite(c),
        battery = c.getSystemService(android.os.PowerManager::class.java)?.isIgnoringBatteryOptimizations(c.packageName) == true,
    )
}

private fun state(c: Context): List<SetupItem> = SetupChecks.items(
    accessibility = a11yEnabled(c),
    capture = ProjectionVideo.ready(),
    allFiles = if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager() else c.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED,
    termuxInstalled = TermuxRun.installed(c),
    termuxAllowed = TermuxRun.allowed(c),
    microphone = c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED,
)

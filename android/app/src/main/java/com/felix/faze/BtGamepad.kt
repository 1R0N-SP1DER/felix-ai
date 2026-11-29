package com.felix.faze

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject

/** This phone as a Bluetooth game controller. Another phone pairs with it in its Bluetooth settings like with any pad, and no app is needed there. Needs Android 9+ and a phone whose Bluetooth offers the HID device role; some makers leave it out. */
@SuppressLint("MissingPermission")
class BtGamepad(private val context: Context, private val lastHost: () -> String? = { null }, private val saveHost: (String) -> Unit = {}) {
    /** True from start until stop, so a card can tell "never started" from "waiting for the other phone". */
    val active get() = hid != null
    var status by mutableStateOf("Not started")
        private set
    var host by mutableStateOf<String?>(null)
        private set
    private var hid: BluetoothHidDevice? = null
    private var target: BluetoothDevice? = null
    private val executor = java.util.concurrent.Executors.newSingleThreadExecutor()

    /** Nothing in here may crash the app: some phones refuse parts of the Bluetooth controller role in ways the Android docs do not mention. Any failure becomes a line of status. */
    private inline fun safely(block: () -> Unit) {
        try { block() } catch (e: Throwable) { status = "Bluetooth controller problem: " + (e.message ?: e.javaClass.simpleName) }
    }

    private val callback = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) = safely {
            status = if (registered) "Ready. Pair from the other phone's Bluetooth settings, or pick it below." else "Controller role not active"
            if (registered && target == null) reconnect()
        }

        override fun onConnectionStateChanged(device: BluetoothDevice?, state: Int) = safely {
            when (state) {
                BluetoothProfile.STATE_CONNECTED -> { target = device; host = device?.name ?: device?.address; device?.address?.let(saveHost); status = "Connected to ${host}" }
                BluetoothProfile.STATE_CONNECTING -> status = "Connecting…"
                BluetoothProfile.STATE_DISCONNECTED -> { if (device == target) { target = null; host = null }; status = "Disconnected. Ready." }
            }
        }

        override fun onSetReport(device: BluetoothDevice?, type: Byte, id: Byte, data: ByteArray?) = shake(id.toInt(), data)

        override fun onInterruptData(device: BluetoothDevice?, reportId: Byte, data: ByteArray?) = shake(reportId.toInt(), data)

        override fun onGetReport(device: BluetoothDevice?, type: Byte, id: Byte, bufferSize: Int) = safely {
            if (device != null) hid?.replyReport(device, type, id, HidReport.build(emptySet(), 0f, 0f, 0f, 0f))
        }
    }

    private var bondWatch: android.content.BroadcastReceiver? = null

    /** Pairing is done in Android's own Bluetooth settings. The moment it finishes, connect to that phone, so nothing has to be picked here. */
    private fun watchBonds() {
        if (bondWatch != null) return
        val r = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: Context, i: android.content.Intent) = safely {
                if (i.action != BluetoothDevice.ACTION_BOND_STATE_CHANGED) return
                if (i.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, -1) != BluetoothDevice.BOND_BONDED) return
                val d = if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java) else @Suppress("DEPRECATION") i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                if (d != null && target == null) connect(d)
            }
        }
        bondWatch = r
        try {
            val f = android.content.IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(r, f, Context.RECEIVER_EXPORTED) else context.registerReceiver(r, f)
        } catch (_: Throwable) { bondWatch = null }
    }

    /** The host phone asked the pad to rumble: shake this phone for a moment, as hard as asked. */
    private fun shake(id: Int, data: ByteArray?) {
        val level = HidReport.rumble(id, data ?: return) ?: return
        try {
            val v = context.getSystemService(Context.VIBRATOR_SERVICE) as android.os.Vibrator
            if (level == 0) v.cancel() else v.vibrate(android.os.VibrationEffect.createOneShot(60, level.coerceIn(1, 255)))
        } catch (_: Throwable) { }
    }

    private val listener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) = safely {
            val h = proxy as BluetoothHidDevice
            hid = h
            val sdp = BluetoothHidDeviceAppSdpSettings("Faze pad", "Game controller", "Faze", BluetoothHidDevice.SUBCLASS2_GAMEPAD, HidReport.DESCRIPTOR)
            val ok = try { h.registerApp(sdp, null, null, executor, callback) } catch (e: Throwable) { status = "This phone refused the controller role: " + (e.message ?: e.javaClass.simpleName); null }
            if (ok != null) status = if (ok) "Starting…" else "This phone would not start the controller role. Another app may be using it."
        }

        override fun onServiceDisconnected(profile: Int) = safely { hid = null; status = "Bluetooth controller stopped" }
    }

    /** Null when it can start, otherwise the reason it cannot. */
    fun start(): String? = try {
        startNow()
    } catch (e: Throwable) {
        status = "Could not start the controller: " + (e.message ?: e.javaClass.simpleName)
        status
    }

    private fun startNow(): String? {
        if (Build.VERSION.SDK_INT < 28) return "Needs Android 9 or newer."
        val adapter = BluetoothAdapter.getDefaultAdapter() ?: return "This phone has no Bluetooth."
        if (!adapter.isEnabled) return "Turn Bluetooth on first."
        if (hid != null) return null
        val got = try { adapter.getProfileProxy(context, listener, BluetoothProfile.HID_DEVICE) } catch (e: Throwable) { false }
        if (!got) { status = "This phone's Bluetooth has no controller (HID device) role."; return status }
        status = "Starting…"
        watchBonds()
        return null
    }

    fun paired(): List<BluetoothDevice> = try { BluetoothAdapter.getDefaultAdapter()?.bondedDevices?.toList().orEmpty() } catch (e: Throwable) { emptyList() }

    fun connect(d: BluetoothDevice) = safely {
        val h = hid
        if (h == null) status = "Not started" else {
            status = "Connecting…"
            if (!h.connect(d)) status = "Could not connect. Pair in Bluetooth settings first."
        }
    }

    /** Tries the phone used last time, if it is still paired. */
    fun reconnect() = safely {
        val a = lastHost()
        if (a != null) paired().firstOrNull { it.address == a }?.let { connect(it) }
    }

    /** Steering from the phone's tilt, -1..1, replaces the left stick's sideways value while it is on. */
    @Volatile var tilt: Float? = null
    private var lastState = JSONObject()

    /** Tilt moved: send the last pad state again with the new steering. */
    fun tilted(v: Float) { tilt = v; send(lastState) }

    fun send(state: JSONObject) {
        lastState = state
        val t = tilt
        val h = hid ?: return
        val d = target ?: return
        try { h.sendReport(d, HidReport.ID, HidReport.fromState(if (t == null) state else JSONObject(state.toString()).put("lx", t.toDouble()))) } catch (_: Throwable) { /* dropped link: the next state heals it */ }
    }

    fun stop() {
        try { target?.let { hid?.disconnect(it) }; hid?.unregisterApp() } catch (_: Throwable) { }
        try { BluetoothAdapter.getDefaultAdapter()?.closeProfileProxy(BluetoothProfile.HID_DEVICE, hid) } catch (_: Throwable) { }
        try { bondWatch?.let { context.unregisterReceiver(it) } } catch (_: Throwable) { }
        bondWatch = null
        hid = null; target = null; host = null; tilt = null; status = "Not started"
    }
}

package com.felix.faze

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Lets a tool running on a background thread ask for a runtime permission and wait for the answer, so nobody has to dig through Settings. */
object PermissionBridge {
    @Volatile private var waiting: CountDownLatch? = null

    fun granted(context: Context, perms: List<String>): Boolean = perms.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    /** True when every permission in [perms] is allowed, asking on screen if needed. Never call it from the main thread. */
    fun ensure(context: Context, perms: List<String>, timeoutMs: Long = 60_000): Boolean {
        if (granted(context, perms)) return true
        if (Looper.myLooper() == Looper.getMainLooper()) return false
        val latch = CountDownLatch(1)
        waiting = latch
        try {
            context.startActivity(Intent(context, PermissionActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(PermissionActivity.EXTRA, perms.toTypedArray()))
        } catch (e: Exception) {
            return false
        }
        latch.await(timeoutMs, TimeUnit.MILLISECONDS)
        return granted(context, perms)
    }

    internal fun done() { waiting?.countDown(); waiting = null }
}

/** An invisible screen that shows Android's permission dialog and then closes. */
class PermissionActivity : ComponentActivity() {
    private val ask = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { PermissionBridge.done(); finish() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) return // the dialog is already up after a rotation
        val wanted = intent.getStringArrayExtra(EXTRA) ?: run { PermissionBridge.done(); finish(); return }
        ask.launch(wanted)
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) PermissionBridge.done()
    }

    companion object { const val EXTRA = "permissions" }
}

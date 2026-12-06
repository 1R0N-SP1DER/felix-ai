package com.felix.faze

import android.content.Context
import java.io.File
import java.util.concurrent.TimeUnit

/** The llama-server that is built into the app (compiled in CI and shipped as libllama_server.so): no Termux, no root, no terminal. */
object BundledLlama {
    fun binary(c: Context, variant: String = EnginePick.CPU): File? =
        File(c.applicationInfo.nativeLibraryDir, if (variant == EnginePick.GPU) "libllama_server_vulkan.so" else "libllama_server.so").takeIf { it.isFile }
    fun available(c: Context) = binary(c) != null
    fun hasGpu(c: Context) = binary(c, EnginePick.GPU) != null
    fun log(c: Context): String = File(c.filesDir, "llama.log").path

    /** Runs a shell line as Faze itself (no root) and returns what it printed. The server is started with & so this returns at once. */
    fun sh(cmd: String, timeoutMs: Long): String {
        val p = ProcessBuilder("/system/bin/sh", "-c", cmd).redirectErrorStream(true).start()
        return try {
            if (p.waitFor(timeoutMs, TimeUnit.MILLISECONDS)) p.inputStream.bufferedReader().readText() else { p.destroy(); "" }
        } finally { try { p.inputStream.close() } catch (_: Exception) { } }
    }
}

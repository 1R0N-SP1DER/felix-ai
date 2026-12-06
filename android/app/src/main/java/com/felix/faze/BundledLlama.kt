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

    /** What to send when the engine will not answer: does the file run on this phone at all, and what did the server last say. */
    fun diagnose(c: Context): String {
        val dir = c.filesDir.path
        val sb = StringBuilder()
        for (variant in listOf(EnginePick.CPU, EnginePick.GPU)) {
            val bin = binary(c, variant)
            if (bin == null) { sb.append(variant).append(": not in this build\n"); continue }
            val out = try {
                sh("echo \"phone: \$(getprop ro.product.cpu.abi) \$(getprop ro.board.platform)\"; '${bin.path}' --version >'$dir/ver.txt' 2>&1; echo \"exit code \$?\"; tail -n 4 '$dir/ver.txt'", 20_000).trim()
            } catch (e: Exception) { "could not run it: ${e.message}" }
            sb.append(variant).append(": ").append(Diagnose.explain(out)).append('\n')
        }
        val log = try { sh("tail -n 12 '${log(c)}' 2>&1", 5000).trim() } catch (e: Exception) { "" }
        sb.append("Last server log:\n").append(log.ifEmpty { "(empty: the server never started or never wrote anything)" })
        return sb.toString()
    }
}

object Diagnose {
    /** Turns the raw exit code of `llama-server --version` into a plain reason. */
    fun explain(out: String): String {
        val code = Regex("exit code (\\d+)").find(out)?.groupValues?.get(1)?.toIntOrNull()
        val why = when (code) {
            0 -> "runs fine"
            132 -> "crashed with an illegal instruction: this CPU cannot run the engine as built"
            126 -> "Android refused to run the file"
            127 -> "file or a library it needs was not found"
            139 -> "crashed (segmentation fault)"
            null -> "no result"
            else -> "failed with code $code"
        }
        return "$why\n$out"
    }
}

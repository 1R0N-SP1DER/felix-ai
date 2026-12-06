package com.felix.faze

import org.json.JSONObject

/** Which build of the built-in engine to run: the plain CPU one or the GPU (Vulkan) one. */
object EnginePick {
    const val CPU = "cpu"
    const val GPU = "gpu"

    /** [mode] is what the person chose (auto, cpu or gpu); [best] is what the speed test found on this phone ("" if it has not run). */
    fun choose(mode: String, best: String, hasGpu: Boolean, gpuBroken: Boolean): String = when {
        !hasGpu || gpuBroken -> CPU
        mode == CPU -> CPU
        mode == GPU -> GPU
        best == GPU -> GPU
        else -> CPU
    }

    /** Words per second the server reported for generating, from a /completion answer (0 when it did not say). */
    fun parseSpeed(json: String): Double = try { JSONObject(json).optJSONObject("timings")?.optDouble("predicted_per_second", 0.0) ?: 0.0 } catch (e: Exception) { 0.0 }

    /** The faster one wins, and the GPU has to be faster at all (a tie goes to the CPU, which is kinder to the battery). */
    fun fastest(cpu: Double, gpu: Double): String = if (gpu > cpu && gpu > 0) GPU else CPU

    fun summary(cpu: Double, gpu: Double?): String {
        fun f(x: Double) = String.format(java.util.Locale.US, "%.1f", x)
        return if (gpu == null) "CPU: ${f(cpu)} tokens a second. This build has no GPU engine to compare."
        else "CPU: ${f(cpu)} tokens a second, GPU: ${f(gpu)}. Using the ${if (fastest(cpu, gpu) == GPU) "GPU" else "CPU"}."
    }
}

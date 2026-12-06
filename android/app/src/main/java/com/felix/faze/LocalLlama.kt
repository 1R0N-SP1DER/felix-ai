package com.felix.faze

import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/** Starts and stops the local model server. Tests hand in a fake. */
interface LocalServer {
    /** Null when a server with [model] is answering, otherwise why not. [onWait] says what is happening during a slow load. */
    fun ensure(model: String, onWait: (String) -> Unit): String?

    fun stop()
}

/**
 * Offline models: llama.cpp's llama-server, built in Termux, run as a separate process (started with root) and spoken to over
 * 127.0.0.1 in the usual chat format. Its model files are found by scanning, so a new .gguf in a known folder shows up in the picker.
 * Plain logic, tested without a phone.
 */
object LocalLlama {
    const val PORT = 8088
    const val BASE = "http://127.0.0.1:8088/v1"
    const val TERMUX = "/data/data/com.termux/files"
    const val LOG = "/data/local/tmp/faze_llama.log"
    const val KEEP_MESSAGES = 6

    /** Started through Termux (no root): its own log, and the binary found by Termux itself when the person has not named one. */
    const val TERMUX_LOG = "$TERMUX/home/faze_llama.log"
    const val TERMUX_BINARY = "\$(command -v llama-server || echo \$HOME/llama.cpp/build/bin/llama-server)"
    /** The folders Faze can read on its own, for listing models without root. */
    val plainDirs = listOf("/sdcard/Download", "/sdcard/models", APP_MODELS)

    /** .gguf files in [dirs], one path per line, like the root scan prints them. */
    fun plainScan(dirs: List<String> = plainDirs): String = dirs.flatMap { d ->
        try { File(d).walkTopDown().maxDepth(4).filter { it.isFile && it.name.endsWith(".gguf") }.map { it.path }.toList() } catch (e: Exception) { emptyList() }
    }.joinToString("\n")

    /** Small on purpose: a slow phone reads every word of the prompt before it answers. */
    const val SYSTEM = "You are FAZE, a close, casual friend of the user, running offline on their phone. Talk relaxed and natural, match the length of their message, no lists or markdown (replies are read aloud). Use a tool only when clearly asked; never invent a tool result."

    /** Where downloads go when Faze may not write to /sdcard/models (only root can read it from Termux then). */
    const val APP_MODELS = "/sdcard/Android/data/com.felix.faze/files/models"

    val modelDirs = listOf("$TERMUX/home", "/sdcard/Download", "/sdcard/models", APP_MODELS)

    private val safePath = Regex("/[A-Za-z0-9_./+-]+")

    /** Paths go into a root command line, so only plain characters are allowed. */
    fun isSafePath(p: String) = safePath.matches(p) && !p.contains("..")

    fun scanCommand() = "find ${modelDirs.joinToString(" ")} -maxdepth 4 -name '*.gguf' -type f 2>/dev/null"

    fun findBinaryCommand() = "find $TERMUX -maxdepth 6 -name llama-server -type f 2>/dev/null"

    /** llama.cpp ships test files that hold only a word list (ggml-vocab-*.gguf) and vision add-ons (mmproj): neither can answer anything. */
    fun isNotAModel(name: String) = name.startsWith("ggml-vocab", ignoreCase = true) || name.contains("mmproj", ignoreCase = true)

    fun label(path: String): String = File(path).name.removeSuffix(".gguf")

    fun parseModels(output: String): List<ModelOption> =
        output.lines().map { it.trim() }
            .filter { it.endsWith(".gguf") && isSafePath(it) && !isNotAModel(File(it).name) }
            .distinct().sortedBy { label(it).lowercase() }
            .map { ModelOption(it, label(it), File(it).parentFile?.name.orEmpty()) }

    /** The llama-server to run: the one in Termux's usr/bin if there is one, otherwise the first found. */
    fun pickBinary(output: String): String? {
        val found = output.lines().map { it.trim() }.filter { isSafePath(it) && it.endsWith("llama-server") }
        return found.firstOrNull { it.startsWith("$TERMUX/usr/bin/") } ?: found.firstOrNull()
    }

    /** Starts the server in the background. One slot and a small context keep the memory down. */
    fun serverCommand(bin: String, model: String, threads: Int, ctx: Int, gpuLayers: Int = 0, termux: Boolean = false, bundled: Boolean = false, log: String = if (termux) TERMUX_LOG else LOG): String =
        (if (termux || bundled) "" else "LD_LIBRARY_PATH=$TERMUX/usr/lib ") + "nohup " + (if (bundled) "'$bin'" else bin) + " -m $model -c ${ctx.coerceIn(512, 8192)} -t ${threads.coerceIn(1, 8)} -np 1" +
            (if (gpuLayers > 0) " -ngl ${gpuLayers.coerceAtMost(99)}" else "") + " --jinja --host 127.0.0.1 --port $PORT >'$log' 2>&1 &"

    /** True while the server process is still running (pgrep prints a pid). */
    fun runningCommand() = "pgrep -f '[p]ort $PORT'"

    /** What the server's log says about the GPU: a line about offloading layers or the device it found, or empty. */
    fun gpuNote(log: String): String = log.lines().map { it.trim() }
        .lastOrNull { it.contains("offloaded", true) || it.contains("Vulkan", true) || it.contains("OpenCL", true) || it.contains("Adreno", true) || it.contains("Mali", true) }.orEmpty().take(160)

    fun stopCommand() = "pkill -f '[p]ort $PORT'"

    /** The id of the model the server reports, or null if the answer is not a model list. */
    fun parseServed(json: String): String? = try {
        JSONObject(json).optJSONArray("data")?.optJSONObject(0)?.optString("id")?.takeIf { it.isNotEmpty() }
    } catch (e: Exception) {
        null
    }

    /** The few tools a small offline model is offered (more would eat its short memory and confuse it). Only those the app really has are sent. */
    val OFFLINE_TOOLS = listOf("get_current_datetime", "get_battery_status", "get_weather", "set_volume", "open_app", "search_web", "vibrate", "set_wifi", "set_mobile_data", "set_bluetooth")

    /** The tool list shrunk to names, one short sentence each and the arguments, or null when none of the offered tools exist. */
    fun compactTools(schema: JSONArray?): JSONArray? {
        if (schema == null) return null
        val out = JSONArray()
        for (name in OFFLINE_TOOLS) {
            for (i in 0 until schema.length()) {
                val fn = schema.optJSONObject(i)?.optJSONObject("function") ?: continue
                if (fn.optString("name") != name) continue
                val props = JSONObject()
                val src = fn.optJSONObject("parameters")?.optJSONObject("properties")
                if (src != null) for (k in src.keys()) props.put(k, JSONObject().put("type", src.getJSONObject(k).optString("type", "string")).put("description", src.getJSONObject(k).optString("description", "").take(60)))
                val required = JSONArray(); for (k in props.keys()) required.put(k)
                val short = fn.optString("description", "").substringBefore(". ").take(100)
                out.put(JSONObject().put("type", "function").put("function", JSONObject().put("name", name).put("description", short)
                    .put("parameters", JSONObject().put("type", "object").put("properties", props).put("required", required))))
            }
        }
        return if (out.length() == 0) null else out
    }

    /** Tools are offered only before one has run for this request; afterwards the model just says what was done. */
    fun noToolResultYet(messages: JSONArray): Boolean {
        val lastUser = (0 until messages.length()).lastOrNull { messages.optJSONObject(it)?.optString("role") == "user" } ?: return true
        return (lastUser + 1 until messages.length()).none { messages.optJSONObject(it)?.optString("role") == "tool" }
    }

    /** LFM writes a call as <|tool_call_start|>[name(arg="x", n=3)]<|tool_call_end|>; if the server did not turn that into a real call, read it here. */
    fun parseInlineCalls(text: String): List<ToolCall> {
        val body = Regex("<\\|tool_call_start\\|>(.*?)<\\|tool_call_end\\|>", RegexOption.DOT_MATCHES_ALL).find(text)?.groupValues?.get(1)?.trim() ?: return emptyList()
        val calls = ArrayList<ToolCall>()
        for ((i, m) in Regex("([A-Za-z_][A-Za-z0-9_]*)\\(([^()]*)\\)").findAll(body).withIndex()) {
            val args = JSONObject()
            for (a in Regex("([A-Za-z_][A-Za-z0-9_]*)\\s*=\\s*(\"[^\"]*\"|'[^']*'|[^,]+)").findAll(m.groupValues[2])) {
                val raw = a.groupValues[2].trim()
                val v: Any = when {
                    raw.length >= 2 && (raw[0] == '"' || raw[0] == '\'') -> raw.substring(1, raw.length - 1)
                    raw == "true" || raw == "True" -> true
                    raw == "false" || raw == "False" -> false
                    raw.toLongOrNull() != null -> raw.toLong()
                    raw.toDoubleOrNull() != null -> raw.toDouble()
                    else -> raw
                }
                args.put(a.groupValues[1], v)
            }
            calls.add(ToolCall("local$i", m.groupValues[1], args.toString()))
        }
        return calls
    }

    /** What the offline model is sent: the short system prompt, then only the last few things said (no tool traffic). */
    fun shrink(messages: JSONArray): JSONArray {
        val kept = ArrayList<JSONObject>()
        for (i in 0 until messages.length()) {
            val m = messages.optJSONObject(i) ?: continue
            val role = m.optString("role")
            val content = m.optString("content", "")
            if ((role == "user" || role == "assistant") && content.isNotBlank() && !m.has("tool_calls")) kept.add(JSONObject().put("role", role).put("content", content))
        }
        var tail = kept.takeLast(KEEP_MESSAGES)
        while (tail.isNotEmpty() && tail.first().getString("role") != "user") tail = tail.drop(1)
        // what a tool just did (after the last thing the user said) goes into that message, so the model can say it was done
        val lastUser = (0 until messages.length()).lastOrNull { messages.optJSONObject(it)?.optString("role") == "user" }
        if (lastUser != null && tail.isNotEmpty()) {
            val results = (lastUser + 1 until messages.length()).mapNotNull { messages.optJSONObject(it) }
                .filter { it.optString("role") == "tool" }.map { it.optString("content").take(400) }
            if (results.isNotEmpty()) {
                val last = tail.last()
                if (last.getString("role") == "user") tail = tail.dropLast(1) + JSONObject().put("role", "user").put("content", last.getString("content") + "\n\n(Just done for you: " + results.joinToString("; ") + ". Say so in one short sentence.)")
            }
        }
        val out = JSONArray().put(JSONObject().put("role", "system").put("content", SYSTEM))
        for (m in tail) out.put(m)
        return out
    }
}

/** Starts the server for a model when it is not already the one running, and waits until it answers. */
class LocalServerControl(
    private val run: (String, Long) -> String,
    private val alive: () -> String?,
    private val binary: () -> String?,
    private val threads: () -> Int,
    private val ctx: () -> Int,
    private val sleep: (Long) -> Unit = { Thread.sleep(it) },
    private val startTimeoutMs: Long = 120_000,
    /** How many layers to put on the GPU (-ngl); the rest stay on the CPU, 0 for CPU only. A build of llama.cpp without a GPU backend ignores it; one that crashes with it is retried on the CPU. */
    private val gpu: () -> Int = { 0 },
    private val notice: (String) -> Unit = {},
    /** Started through Termux (no root): its own log, and nothing can be asked back about the process, so the early GPU crash check is skipped. */
    private val termux: Boolean = false,
    /** The most memory the model may use in MB (0 = no limit), and how big a model file is in bytes (0 = unknown). A model that cannot fit is refused, a tight one gets a smaller context. */
    private val budgetMb: () -> Long = { 0 },
    private val sizeOf: (String) -> Long = { 0 },
    /** The engine inside the app: started by the app itself, with its own log file. */
    private val bundled: Boolean = false,
    private val logPath: String = LocalLlama.LOG,
) : LocalServer {
    @Volatile private var ctxCap = 0
    @Volatile private var started: String? = null
    @Volatile private var gpuBroken = false

    override fun ensure(model: String, onWait: (String) -> Unit): String? {
        if (!LocalLlama.isSafePath(model) || !model.endsWith(".gguf")) return "that model file is not allowed"
        val up = alive()
        if (up != null) {
            val name = File(model).name
            if (started == model || (started == null && up.contains(name))) { started = model; return null }
            stop()
        }
        val bin = binary() ?: return if (bundled) "the built-in engine is missing from this build of Faze" else "llama-server was not found in Termux (build llama.cpp there first)"
        ctxCap = 0
        val limit = budgetMb()
        val size = if (limit > 0) sizeOf(model) else 0L
        if (limit > 0 && size > 0) {
            val fit = RamBudget.fitCtx(size, limit, ctx())
            if (fit == 0) return "${LocalLlama.label(model)} needs about ${RamBudget.gb(RamBudget.needMb(size, 512))} of memory but the limit is ${RamBudget.gb(limit)}. Raise the memory limit in Settings or pick a smaller model."
            if (fit < ctx().coerceAtLeast(512)) { ctxCap = fit; notice("Memory limit ${RamBudget.gb(limit)}: context lowered to $fit so ${LocalLlama.label(model)} fits.") }
        }
        onWait("Loading ${LocalLlama.label(model)}…")
        val layers = if (gpuBroken) 0 else gpu()
        val useGpu = layers > 0
        var err = launch(bin, model, layers, onWait)
        if (err != null && useGpu) { // the GPU start failed: remember it and load on the CPU instead
            gpuBroken = true
            notice("The GPU did not work with this llama-server, so the model runs on the CPU. $err")
            stop()
            onWait("Loading ${LocalLlama.label(model)} on the CPU…")
            err = launch(bin, model, 0, onWait)
        }
        if (err == null && useGpu && !gpuBroken) {
            val note = try { LocalLlama.gpuNote(run("tail -n 200 '$logPath'", 4000)) } catch (e: Exception) { "" }
            if (note.isNotEmpty()) notice("GPU: $note")
        }
        return err
    }

    /** Starts the server and waits for it to answer. Null when it is up, otherwise why not. With the GPU on, a process that has already died is noticed within seconds rather than after the full wait. */
    private fun launch(bin: String, model: String, layers: Int, onWait: (String) -> Unit): String? {
        val useGpu = layers > 0
        try {
            run(LocalLlama.serverCommand(bin, model, threads(), if (ctxCap > 0) minOf(ctx(), ctxCap) else ctx(), layers, termux, bundled, if (bundled) logPath else if (termux) LocalLlama.TERMUX_LOG else LocalLlama.LOG), 8000)
        } catch (e: Exception) {
            return "could not start the model server: ${e.message ?: e.javaClass.simpleName}" + if (termux || bundled) "" else " (is root granted?)"
        }
        started = model
        var waited = 0L
        while (waited < startTimeoutMs) {
            sleep(500)
            waited += 500
            if (alive() != null) return null
            if ((useGpu || bundled) && !termux && waited % 5000 == 0L && waited >= 5000) {
                val pid = try { run(LocalLlama.runningCommand(), 3000).trim() } catch (e: Exception) { "x" }
                if (pid.isEmpty()) { started = null; return tailOf("the server stopped while loading") }
            }
        }
        started = null
        return tailOf("the model did not start in time")
    }

    private fun tailOf(what: String): String {
        val tail = try { run("tail -n 4 '$logPath'", 4000).trim().replace('\n', ' ').take(200) } catch (e: Exception) { "" }
        return what + if (tail.isNotEmpty()) " ($tail)" else " (it may have been killed for memory)"
    }

    override fun stop() {
        started = null
        try { run(LocalLlama.stopCommand(), 4000) } catch (_: Exception) {}
        sleep(800)
    }
}

/** The offline answerer: makes sure the model is running, then talks to it with a small prompt and no tools. */
class OfflineChat(
    private val inner: ChatApi,
    private val server: LocalServer,
    private val model: () -> String,
    private val notice: (String) -> Unit,
) : ChatApi {
    override fun chat(model: String, messages: JSONArray, tools: JSONArray?, onToken: (String) -> Unit, cancelled: () -> Boolean): ChatResult {
        val path = if (model.endsWith(".gguf")) model else this.model()
        if (path.isEmpty()) throw RemoteError("model", "pick an offline model first (model picker > Offline)")
        server.ensure(path, notice)?.let { throw RemoteError("model", it) }
        if (cancelled()) throw Cancelled()
        val msgs = LocalLlama.shrink(messages)
        val offered = if (LocalLlama.noToolResultYet(messages)) LocalLlama.compactTools(tools) else null
        if (offered != null) {
            try {
                val r = inner.chat("local", msgs, offered, onToken, cancelled)
                if (r.toolCalls.isEmpty() && r.content.contains("<|tool_call_start|>")) {
                    val inline = LocalLlama.parseInlineCalls(r.content)
                    if (inline.isNotEmpty()) return ChatResult("", inline, r.streamed)
                }
                return r
            } catch (e: Cancelled) {
                throw e
            } catch (e: RemoteError) {
                if (cancelled()) throw Cancelled()
                // an old llama-server may refuse tools: talk without them rather than fail
            }
        }
        return inner.chat("local", msgs, null, onToken, cancelled)
    }
}

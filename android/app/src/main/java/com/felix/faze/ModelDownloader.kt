package com.felix.faze

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.OpenableColumns
import androidx.compose.runtime.mutableStateMapOf
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import okhttp3.OkHttpClient
import okhttp3.Request

/** Where downloaded and imported models live, and which .gguf files are on the phone. */
object GgufStore {
    val plain = Regex("[A-Za-z0-9_.+-]+\\.gguf")

    /** /sdcard/models when Faze may write there (Termux and root can read it too), otherwise Faze's own folder. */
    fun dir(app: Context): File {
        val shared = File(Environment.getExternalStorageDirectory(), "models")
        try {
            shared.mkdirs()
            val probe = File(shared, ".faze_write_test")
            if (shared.isDirectory && probe.createNewFile()) { probe.delete(); return shared }
        } catch (_: Exception) { }
        return (app.getExternalFilesDir("models") ?: File(app.filesDir, "models")).also { it.mkdirs() }
    }

    fun safeName(raw: String): String {
        val cleaned = raw.substringAfterLast('/').replace(Regex("[^A-Za-z0-9_.+-]"), "_").replace(Regex("_+"), "_")
        val stem = (if (cleaned.endsWith(".gguf", ignoreCase = true)) cleaned.dropLast(5) else cleaned).trimEnd('.', '_').ifEmpty { "model" }
        return "$stem.gguf"
    }

    /** (path, size) of every model Faze itself can see. */
    fun installed(app: Context): List<Pair<String, Long>> =
        (LocalLlama.plainDirs + dir(app).path).distinct().flatMap { d ->
            try { File(d).walkTopDown().maxDepth(3).filter { it.isFile && it.name.endsWith(".gguf") && !LocalLlama.isNotAModel(it.name) && it.length() > 20_000_000L }.map { it.path to it.length() }.toList() } catch (_: Exception) { emptyList() }
        }.distinctBy { it.first }.sortedBy { it.first.lowercase() }
}

/**
 * Downloads models in several pieces at once, and several models at once. Progress is saved beside the file (name.gguf.part and .part.json),
 * so a pause, a dropped connection or a restart carries on where it stopped instead of beginning again. Also copies in a model the person picked.
 */
class ModelDownloader(private val app: Application, client: OkHttpClient, private val onFinished: () -> Unit = {}) {
    enum class St { RUNNING, PAUSED, FAILED }
    class Dl(val st: St, val done: Long, val total: Long, val speed: Long = 0, val msg: String = "")

    private val http = client.newBuilder().readTimeout(java.time.Duration.ofSeconds(30)).connectTimeout(java.time.Duration.ofSeconds(20)).build()

    /** Keyed by the file name the model will have. */
    val states = mutableStateMapOf<String, Dl>()
    /** Files finished since the app opened, newest first, for the Downloads page. */
    val finished = androidx.compose.runtime.mutableStateListOf<String>()
    private fun done(file: String) { finished.remove(file); finished.add(0, file) }
    private val flags = ConcurrentHashMap<String, AtomicBoolean>()

    fun activeCount() = flags.size
    fun running(): List<Dl> = states.values.filter { it.st == St.RUNNING }

    /** Half-finished downloads from an earlier run show up as paused. */
    fun scanPending() {
        try {
            val dir = GgufStore.dir(app)
            for (meta in dir.listFiles { f -> f.name.endsWith(".gguf.part.json") }.orEmpty()) {
                val file = meta.name.removeSuffix(".part.json")
                if (states.containsKey(file) || File(dir, file).exists()) continue
                val o = org.json.JSONObject(meta.readText())
                val segs = o.getJSONArray("segs")
                var done = 0L
                for (i in 0 until segs.length()) done += segs.getJSONObject(i).getLong("d")
                states[file] = Dl(St.PAUSED, done, o.getLong("total"))
            }
        } catch (_: Exception) { }
    }

    fun start(file: String, url: String) {
        if (flags.containsKey(file) || !GgufStore.plain.matches(file)) return
        val stop = AtomicBoolean(false)
        flags[file] = stop
        ModelDownloadService.begin(app)
        Thread { try { download(file, url, stop) } finally { flags.remove(file) } }.start()
    }

    fun pause(file: String) { flags[file]?.set(true) }

    /** Stops and throws away what was downloaded so far. */
    fun cancel(file: String) {
        flags[file]?.set(true)
        Thread {
            for (i in 0 until 40) { if (!flags.containsKey(file)) break; Thread.sleep(100) }
            val dir = GgufStore.dir(app)
            File(dir, "$file.part").delete(); File(dir, "$file.part.json").delete()
            states.remove(file)
        }.start()
    }

    private fun fail(file: String, done: Long, total: Long, msg: String) { states[file] = Dl(St.FAILED, done, total, 0, msg) }

    private fun download(file: String, url: String, stop: AtomicBoolean) {
        val dir = GgufStore.dir(app)
        val out = File(dir, file)
        if (out.exists()) { states.remove(file); return }
        val part = File(dir, "$file.part")
        val meta = File(dir, "$file.part.json")
        states[file] = Dl(St.RUNNING, states[file]?.done ?: 0, states[file]?.total ?: 0)
        var total = 0L
        var ranged = false
        try {
            http.newCall(Request.Builder().url(url).header("Range", "bytes=0-0").build()).execute().use { r ->
                when (r.code) {
                    206 -> { total = r.header("Content-Range")?.substringAfter('/')?.trim()?.toLongOrNull() ?: 0; ranged = total > 0 }
                    200 -> { total = r.header("Content-Length")?.toLongOrNull() ?: 0; ranged = false }
                    else -> { fail(file, 0, 0, "the download server answered ${r.code}"); return }
                }
            }
        } catch (e: IOException) { fail(file, 0, 0, "no connection (${e.message ?: "network error"}). Tap Resume to try again."); return }
        if (total <= 0) { fail(file, 0, 0, "the server did not say how big the file is"); return }
        val usable = dir.usableSpace
        val have = if (part.exists()) part.length().coerceAtMost(total) else 0
        if (usable < total - have + 50_000_000L) { fail(file, 0, total, "not enough free space: needs ${RamBudget.gb(total / 1048576)}"); return }
        val saved = if (ranged && meta.exists() && part.exists()) DownloadPlan.fromJson(meta.readText(), url, total) else null
        val plan = saved ?: DownloadPlan.split(total, if (ranged) 4 else 1)
        try { RandomAccessFile(part, "rw").use { it.setLength(total) } } catch (e: IOException) { fail(file, 0, total, "could not write the file: ${e.message}"); return }

        val failure = java.util.concurrent.atomic.AtomicReference<String?>(null)
        val workers = plan.segs.filter { !it.finished }.map { seg ->
            Thread {
                var attempts = 0
                while (!seg.finished && !stop.get() && failure.get() == null) {
                    try {
                        val req = Request.Builder().url(url)
                        if (ranged) req.header("Range", "bytes=${seg.next}-${seg.end}")
                        http.newCall(req.build()).execute().use { r ->
                            if (r.code != 206 && r.code != 200) throw IOException("server answered ${r.code}")
                            val body = r.body ?: throw IOException("empty answer")
                            RandomAccessFile(part, "rw").use { raf ->
                                raf.seek(seg.next)
                                val buf = ByteArray(128 * 1024)
                                body.byteStream().use { input ->
                                    while (!stop.get() && !seg.finished) {
                                        val n = input.read(buf, 0, minOf(buf.size.toLong(), seg.length - seg.done).toInt())
                                        if (n < 0) break
                                        raf.write(buf, 0, n)
                                        seg.done += n
                                    }
                                }
                            }
                        }
                        attempts = 0
                        if (!seg.finished && !stop.get()) throw IOException("the connection closed early")
                    } catch (e: IOException) {
                        if (stop.get()) break
                        if (++attempts > 8) { failure.compareAndSet(null, "the connection keeps dropping (${e.message ?: "network error"})"); break }
                        try { Thread.sleep(minOf(1000L * attempts, 8000L)) } catch (_: InterruptedException) { break }
                    }
                }
            }.also { it.start() }
        }
        var lastDone = plan.doneBytes
        var lastSave = 0L
        while (workers.any { it.isAlive }) {
            try { Thread.sleep(500) } catch (_: InterruptedException) { break }
            val d = plan.doneBytes
            states[file] = Dl(St.RUNNING, d, total, (d - lastDone) * 2)
            lastDone = d
            if (++lastSave % 4 == 0L) try { meta.writeText(plan.toJson(url)) } catch (_: Exception) { }
        }
        workers.forEach { try { it.join() } catch (_: InterruptedException) { } }
        try { meta.writeText(plan.toJson(url)) } catch (_: Exception) { }
        when {
            plan.complete && part.length() == total -> {
                if (part.renameTo(out)) { meta.delete(); states.remove(file); done(file); onFinished() } else fail(file, total, total, "could not save the finished file")
            }
            failure.get() != null -> fail(file, plan.doneBytes, total, failure.get()!!)
            else -> states[file] = Dl(St.PAUSED, plan.doneBytes, total)
        }
    }

    /** Copies a .gguf the person picked from their files into the models folder. */
    fun importFrom(uri: Uri) {
        var name = "model.gguf"
        var size = 0L
        try {
            app.contentResolver.query(uri, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val n = c.getColumnIndex(OpenableColumns.DISPLAY_NAME); if (n >= 0) name = c.getString(n) ?: name
                    val s = c.getColumnIndex(OpenableColumns.SIZE); if (s >= 0) size = c.getLong(s)
                }
            }
        } catch (_: Exception) { }
        val file = GgufStore.safeName(name)
        if (flags.containsKey(file)) return
        val stop = AtomicBoolean(false)
        flags[file] = stop
        ModelDownloadService.begin(app)
        Thread {
            val dir = GgufStore.dir(app)
            val part = File(dir, "$file.import")
            try {
                if (File(dir, file).exists()) { fail(file, 0, size, "a model with that name is already here"); return@Thread }
                states[file] = Dl(St.RUNNING, 0, size)
                var copied = 0L
                var last = System.currentTimeMillis()
                app.contentResolver.openInputStream(uri)!!.use { input ->
                    part.outputStream().use { o ->
                        val buf = ByteArray(1024 * 1024)
                        while (true) {
                            if (stop.get()) { part.delete(); states.remove(file); return@Thread }
                            val n = input.read(buf); if (n < 0) break
                            o.write(buf, 0, n); copied += n
                            val now = System.currentTimeMillis()
                            if (now - last > 400) { states[file] = Dl(St.RUNNING, copied, maxOf(size, copied)); last = now }
                        }
                    }
                }
                if (part.renameTo(File(dir, file))) { states.remove(file); done(file); onFinished() } else fail(file, copied, size, "could not save the file")
            } catch (e: Exception) {
                part.delete()
                fail(file, 0, size, "could not copy it: ${e.message ?: e.javaClass.simpleName}")
            } finally { flags.remove(file) }
        }.start()
    }
}

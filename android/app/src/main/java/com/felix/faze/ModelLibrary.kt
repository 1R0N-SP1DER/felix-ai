package com.felix.faze

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File

private fun size(bytes: Long): String = if (bytes >= 1_000_000_000L) String.format(java.util.Locale.US, "%.1f GB", bytes / 1e9) else "${(bytes / 1_000_000L).coerceAtLeast(1)} MB"

/** The memory limit for the offline AI: the same control in Settings and on the models page. */
@Composable
fun RamLimitRow(core: FazeCore) {
    val total = core.ramTotalMb()
    val limit = RamBudget.limitMb(total, core.ramShare)
    SettingRow("Memory limit", "The most of the phone's memory the offline AI may use. A model that does not fit is refused, and a tight one gets a shorter context, so Android does not close apps.") {}
    Slider(
        value = core.ramShare.toFloat(), onValueChange = { core.setRamPct(it.toInt()) }, valueRange = RamBudget.MIN_PCT.toFloat()..RamBudget.MAX_PCT.toFloat(),
        colors = SliderDefaults.colors(thumbColor = Palette.Accent, activeTrackColor = Palette.Accent, inactiveTrackColor = Palette.Surface2),
    )
    Hint("${core.ramShare}% of ${RamBudget.gb(total)} = ${RamBudget.gb(limit)}" + if (core.ramShare <= RamBudget.DEFAULT_PCT) " (cautious)" else if (core.ramShare >= 70) " (risky: other apps may be closed)" else "")
}

/** Download, import and manage the offline models. */
@Composable
fun ModelLibrary(core: FazeCore) {
    val context = LocalContext.current
    val dl = core.downloader
    LaunchedEffect(Unit) { dl.scanPending(); core.loadModels("offline") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) dl.importFrom(uri) }
    var confirm by remember { mutableStateOf<String?>(null) }
    val limit = core.ramLimitMb()
    val off = core.settings.modelsOff

    val found = LinkedHashMap<String, Long>()
    for (o in core.offlineAll) found[o.id] = File(o.id).length()
    for ((p, s) in GgufStore.installed(context)) found.putIfAbsent(p, s)
    val byName = found.entries.associateBy { File(it.key).name }
    val listed = LocalCatalog.all.map { it.file }.toSet()

    RamLimitRow(core)
    Hint("Models are saved in /sdcard/models. Downloads use four connections each, several models can download at once, and a stopped or dropped download carries on from where it was.")
    @Composable
    fun entry(title: String, tags: List<String>, blurb: String, file: String, url: String, bytes: Long) {
        val have = byName[file]
        ModelRow(title, tags, blurb, size(bytes), fits = RamBudget.fits(bytes, limit), installedPath = have?.key, isOff = file in off, state = dl.states[file],
            onDownload = { dl.start(file, url) }, onPause = { dl.pause(file) }, onCancel = { dl.cancel(file) },
            onUse = { have?.let { core.pickModel("offline", it.key) } }, onToggle = { have?.let { core.setModelOff(it.key, file !in off) } }, onRemove = { have?.let { confirm = it.key } })
    }
    for (g in LocalCatalog.groups) {
        val inGroup = LocalCatalog.all.filter { it.group == g }
        if (inGroup.isEmpty()) continue
        Text(g.uppercase(), color = Palette.Muted, fontSize = 11.sp, letterSpacing = 1.5.sp, modifier = Modifier.padding(top = 16.dp, start = 4.dp))
        for (m in inGroup) entry(m.name, m.tags, m.blurb, m.file, m.url, m.bytes)
    }

    Text("FIND MORE ON HUGGING FACE", color = Palette.Muted, fontSize = 11.sp, letterSpacing = 1.5.sp, modifier = Modifier.padding(top = 18.dp, start = 4.dp))
    Hint("Search every GGUF model on Hugging Face, newest and most downloaded first. Pick a file: Q4_K_M is the usual good choice, smaller numbers are smaller and a little less accurate.")
    var query by remember { mutableStateOf("") }
    var repos by remember { mutableStateOf<List<HfSearch.Repo>?>(null) }
    var searching by remember { mutableStateOf(false) }
    var openRepo by remember { mutableStateOf("") }
    var files by remember { mutableStateOf<List<HfSearch.File>?>(null) }
    var hfError by remember { mutableStateOf("") }
    val http = remember { okhttp3.OkHttpClient() }
    fun get(url: String): String = http.newCall(okhttp3.Request.Builder().url(url).build()).execute().use { r -> if (!r.isSuccessful) throw java.io.IOException("Hugging Face answered ${r.code}"); r.body?.string().orEmpty() }
    fun search(q: String) {
        if (q.isBlank() || searching) return
        query = q; searching = true; hfError = ""; openRepo = ""; files = null
        Thread {
            try { val r = HfSearch.parseRepos(get(HfSearch.searchUrl(q))); repos = r; if (r.isEmpty()) hfError = "Nothing found for \"$q\"" }
            catch (e: Exception) { hfError = "Could not reach Hugging Face (${e.message ?: "network error"})" }
            searching = false
        }.start()
    }
    FieldBox(query, false, Modifier.fillMaxWidth().padding(vertical = 6.dp)) { query = it }
    androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        for ((label, q) in listOf("Popular" to "instruct", "Uncensored" to "abliterated", "Small" to "1b instruct", "Coding" to "coder", "Reasoning" to "thinking")) {
            Text(label, color = Palette.Accent, fontSize = 13.sp, modifier = Modifier.clickable { search(q) }.padding(vertical = 6.dp))
        }
    }
    WideButton(if (searching) "Searching…" else "Search") { search(query) }
    if (hfError.isNotEmpty()) Text(hfError, color = Palette.Bad, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
    for (r in repos.orEmpty()) {
        Column(Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(12.dp)).background(Palette.Faint).clickable {
            if (openRepo == r.id) openRepo = "" else {
                openRepo = r.id; files = null; hfError = ""
                Thread {
                    try { val f = HfSearch.parseFiles(get(HfSearch.filesUrl(r.id))); files = f; if (f.isEmpty()) hfError = "No downloadable GGUF files in ${r.id}" }
                    catch (e: Exception) { hfError = "Could not list the files (${e.message ?: "network error"})" }
                }.start()
            }
        }.padding(12.dp)) {
            Text(r.id, color = Palette.Text, fontSize = 14.sp)
            Text("${if (r.downloads >= 1000) "${r.downloads / 1000}k" else r.downloads.toString()} downloads  ·  tap for files", color = Palette.Muted, fontSize = 12.sp)
        }
        if (openRepo == r.id) {
            if (files == null && hfError.isEmpty()) Text("Loading files…", color = Palette.Dim, fontSize = 13.sp, modifier = Modifier.padding(8.dp))
            for (f in files.orEmpty()) entry(f.name.removeSuffix(".gguf"), listOfNotNull(f.quant.ifEmpty { null }), r.id, f.name, HfSearch.fileUrl(r.id, f.path), f.bytes)
        }
    }

    val others = found.entries.filter { File(it.key).name !in listed }
    val importing = dl.states.filter { it.key !in listed && byName[it.key] == null }
    if (others.isNotEmpty() || importing.isNotEmpty()) Text("ON THIS PHONE", color = Palette.Muted, fontSize = 11.sp, letterSpacing = 1.5.sp, modifier = Modifier.padding(top = 14.dp, start = 4.dp))
    for ((name, st) in importing) ModelRow(name.removeSuffix(".gguf"), emptyList(), "Copying into the models folder", "", true, null, false, st, {}, {}, { dl.cancel(name) }, {}, {}, {})
    for (e in others) {
        val name = File(e.key).name
        ModelRow(name.removeSuffix(".gguf"), emptyList(), File(e.key).parentFile?.path.orEmpty(), if (e.value > 0) size(e.value) else "", fits = e.value <= 0 || RamBudget.fits(e.value, limit),
            installedPath = e.key, isOff = name in off, state = null, onDownload = {}, onPause = {}, onCancel = {}, onUse = { core.pickModel("offline", e.key) },
            onToggle = { core.setModelOff(e.key, name !in off) }, onRemove = { confirm = e.key })
    }
    WideButton("Import a .gguf file from this phone") { picker.launch(arrayOf("*/*")) }
    confirm?.let { path ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("Remove ${File(path).name.removeSuffix(".gguf")}?") },
            text = { Text("The file is deleted from the phone. You can download it again later.") },
            confirmButton = { Text("Remove", color = Palette.Bad, modifier = Modifier.clickable { core.removeModel(path); confirm = null }.padding(12.dp)) },
            dismissButton = { Text("Keep", color = Palette.Dim, modifier = Modifier.clickable { confirm = null }.padding(12.dp)) },
        )
    }
}

@Composable
private fun ModelRow(
    title: String, tags: List<String>, blurb: String, sizeText: String, fits: Boolean, installedPath: String?, isOff: Boolean, state: ModelDownloader.Dl?,
    onDownload: () -> Unit, onPause: () -> Unit, onCancel: () -> Unit, onUse: () -> Unit, onToggle: () -> Unit, onRemove: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    androidx.compose.foundation.layout.Row(
        Modifier.fillMaxWidth().padding(top = 10.dp).clip(shape).background(Palette.Surface2).padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, color = if (isOff) Palette.Muted else Palette.Text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            if (tags.isNotEmpty() || sizeText.isNotEmpty()) Text((tags + sizeText).filter { it.isNotEmpty() }.joinToString("  ·  "), color = Palette.Accent, fontSize = 12.sp)
            Text(blurb, color = Palette.Dim, fontSize = 13.sp)
            if (installedPath == null && !fits && state == null) Text("Too big for your memory limit", color = Palette.Warn, fontSize = 12.sp)
            if (installedPath != null && isOff) Text("Turned off: not offered in the model list or Auto", color = Palette.Muted, fontSize = 12.sp)
            if (installedPath != null && !isOff && !fits) Text("Will not fit in your memory limit", color = Palette.Warn, fontSize = 12.sp)
            if (state != null) {
                if (state.st == ModelDownloader.St.RUNNING) {
                    val f = if (state.total > 0) state.done.toFloat() / state.total else 0f
                    LinearProgressIndicator(progress = { f.coerceIn(0f, 1f) }, color = Palette.Accent, trackColor = Palette.Line, modifier = Modifier.fillMaxWidth().padding(top = 6.dp).height(4.dp).clip(RoundedCornerShape(2.dp)))
                    Text("${(f * 100).toInt()}%  ·  ${size(state.done)} of ${size(state.total)}" + if (state.speed > 0) "  ·  ${String.format(java.util.Locale.US, "%.1f", state.speed / 1e6)} MB/s" else "", color = Palette.Dim, fontSize = 12.sp)
                } else if (state.st == ModelDownloader.St.PAUSED) {
                    Text("Paused at ${if (state.total > 0) (state.done * 100 / state.total).toInt() else 0}%", color = Palette.Dim, fontSize = 12.sp)
                } else Text(state.msg, color = Palette.Bad, fontSize = 12.sp)
            }
        }
        val action = when {
            state?.st == ModelDownloader.St.RUNNING -> null
            state?.st == ModelDownloader.St.PAUSED -> "Resume"
            state?.st == ModelDownloader.St.FAILED -> "Retry"
            installedPath == null -> "Download"
            else -> null
        }
        if (action != null) Text(action, color = Palette.Accent, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { onDownload() }.padding(horizontal = 10.dp, vertical = 10.dp))
        if (installedPath != null || state != null) Box {
            Text("⋮", color = Palette.Dim, fontSize = 20.sp, modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { menu = true }.padding(horizontal = 12.dp, vertical = 6.dp))
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                if (state?.st == ModelDownloader.St.RUNNING) DropdownMenuItem(text = { Text("Pause") }, onClick = { menu = false; onPause() })
                if (state != null) DropdownMenuItem(text = { Text("Cancel and delete the part") }, onClick = { menu = false; onCancel() })
                if (installedPath != null) {
                    if (!isOff) DropdownMenuItem(text = { Text("Use this model") }, onClick = { menu = false; onUse() })
                    DropdownMenuItem(text = { Text(if (isOff) "Turn on" else "Turn off") }, onClick = { menu = false; onToggle() })
                    DropdownMenuItem(text = { Text("Remove from phone", color = Palette.Bad) }, onClick = { menu = false; onRemove() })
                }
            }
        }
    }
}

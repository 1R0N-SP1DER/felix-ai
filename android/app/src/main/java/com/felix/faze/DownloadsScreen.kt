package com.felix.faze

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Pure helpers so the page text can be tested. */
object DownloadsText {
    fun bytes(b: Long): String = if (b >= 1_000_000_000L) String.format(java.util.Locale.US, "%.1f GB", b / 1e9) else "${(b / 1_000_000L).coerceAtLeast(0)} MB"
    fun speed(bps: Long): String = String.format(java.util.Locale.US, "%.1f MB/s", bps / 1e6)
    fun percent(done: Long, total: Long): Int = if (total <= 0) 0 else (done * 100 / total).toInt().coerceIn(0, 100)
    /** Seconds left at the current speed, or -1 when unknown. */
    fun etaSeconds(done: Long, total: Long, bps: Long): Long = if (bps <= 0 || total <= done) -1 else (total - done) / bps
    fun eta(sec: Long): String = when {
        sec < 0 -> ""
        sec < 60 -> "${sec}s left"
        sec < 3600 -> "${sec / 60} min left"
        else -> "${sec / 3600} h ${(sec % 3600) / 60} min left"
    }
    fun summary(running: Int, paused: Int, failed: Int, bps: Long): String {
        val parts = ArrayList<String>()
        if (running > 0) parts.add("$running downloading" + if (bps > 0) " at ${speed(bps)}" else "")
        if (paused > 0) parts.add("$paused paused")
        if (failed > 0) parts.add("$failed failed")
        return if (parts.isEmpty()) "Nothing downloading" else parts.joinToString("  ·  ")
    }
}

/** Every model download in one place: progress, speed, pause, resume, cancel, and what finished. */
@Composable
fun DownloadsScreen(core: FazeCore, onBack: () -> Unit) {
    val dl = core.downloader
    LaunchedEffect(Unit) { dl.scanPending() }
    val items = dl.states.entries.sortedWith(compareBy({ it.value.st.ordinal }, { it.key }))
    val running = items.count { it.value.st == ModelDownloader.St.RUNNING }
    val paused = items.count { it.value.st == ModelDownloader.St.PAUSED }
    val failed = items.count { it.value.st == ModelDownloader.St.FAILED }
    val bps = items.filter { it.value.st == ModelDownloader.St.RUNNING }.sumOf { it.value.speed }
    Column(Modifier.fillMaxSize().background(Palette.Bg)) {
        PageHeader("Downloads", onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 8.dp)) {
            Text(DownloadsText.summary(running, paused, failed, bps), color = Palette.Dim, fontSize = 13.sp, modifier = Modifier.padding(bottom = 6.dp))
            if (items.isEmpty() && dl.finished.isEmpty()) Text("Models you download show up here with their progress. Start one from the Models page.", color = Palette.Muted, fontSize = 14.sp, modifier = Modifier.padding(vertical = 12.dp))
            for ((file, st) in items) {
                val name = LocalCatalog.all.firstOrNull { it.file == file }?.name ?: file.removeSuffix(".gguf")
                val url = LocalCatalog.all.firstOrNull { it.file == file }?.url
                Column(Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(14.dp)).background(Palette.Surface2).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(name, color = Palette.Text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    val f = if (st.total > 0) st.done.toFloat() / st.total else 0f
                    LinearProgressIndicator(progress = { f.coerceIn(0f, 1f) }, color = if (st.st == ModelDownloader.St.FAILED) Palette.Bad else Palette.Accent, trackColor = Palette.Line, modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)))
                    val line = when (st.st) {
                        ModelDownloader.St.RUNNING -> "${DownloadsText.percent(st.done, st.total)}%  ·  ${DownloadsText.bytes(st.done)} of ${DownloadsText.bytes(st.total)}" +
                            (if (st.speed > 0) "  ·  ${DownloadsText.speed(st.speed)}" else "") + DownloadsText.eta(DownloadsText.etaSeconds(st.done, st.total, st.speed)).let { if (it.isEmpty()) "" else "  ·  $it" }
                        ModelDownloader.St.PAUSED -> "Paused at ${DownloadsText.percent(st.done, st.total)}%  ·  ${DownloadsText.bytes(st.done)} of ${DownloadsText.bytes(st.total)}"
                        ModelDownloader.St.FAILED -> st.msg
                    }
                    Text(line, color = if (st.st == ModelDownloader.St.FAILED) Palette.Bad else Palette.Dim, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (st.st == ModelDownloader.St.RUNNING) Act("Pause") { dl.pause(file) }
                        else if (url != null) Act(if (st.st == ModelDownloader.St.FAILED) "Retry" else "Resume") { dl.start(file, url) }
                        Act("Cancel", Palette.Bad) { dl.cancel(file) }
                    }
                }
            }
            if (dl.finished.isNotEmpty()) {
                Text("Finished", color = Palette.Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 18.dp, bottom = 2.dp))
                for (file in dl.finished) {
                    val name = LocalCatalog.all.firstOrNull { it.file == file }?.name ?: file.removeSuffix(".gguf")
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(14.dp)).background(Palette.Surface2).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(name, color = Palette.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        Text("Ready", color = Palette.Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Box(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun Act(label: String, color: androidx.compose.ui.graphics.Color = Palette.Accent, onClick: () -> Unit) {
    Text(label, color = color, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { onClick() }.padding(horizontal = 10.dp, vertical = 8.dp))
}

package com.felix.faze

import org.json.JSONArray
import org.json.JSONObject

/** One model the person can download for the offline AI. */
data class CatalogModel(
    val id: String,
    val name: String,
    val repo: String,
    val file: String,
    val bytes: Long,
    val blurb: String,
    val tags: List<String> = emptyList(),
) {
    val url: String get() = "https://huggingface.co/$repo/resolve/main/$file"
}

/** The curated list shown on the models page: small and quick first, then smarter ones. Sizes are only for the list; the real size is read when downloading. */
object LocalCatalog {
    val all = listOf(
        CatalogModel("lfm25-230m", "LFM2.5 230M", "LiquidAI/LFM2.5-230M-GGUF", "LFM2.5-230M-Q4_K_M.gguf", 153_406_304L,
            "Tiny and very fast. Fine for chat and simple phone commands, weak at maths and long answers.", listOf("Smallest", "Tools")),
        CatalogModel("qwen3-06b-abl", "Qwen3 0.6B (uncensored)", "mlabonne/Qwen3-0.6B-abliterated-GGUF", "qwen3-0.6b-abliterated.q4_k_m.gguf", 396_704_896L,
            "Small model with its refusals removed. Chats freely; do not count on it for tool calls.", listOf("Uncensored", "Small")),
        CatalogModel("lfm25-12b", "LFM2.5 1.2B Instruct", "LiquidAI/LFM2.5-1.2B-Instruct-GGUF", "LFM2.5-1.2B-Instruct-Q4_K_M.gguf", 730_895_168L,
            "Best balance for a phone: quick, follows instructions and can run simple tools.", listOf("Balanced", "Tools")),
        CatalogModel("gemma3-1b-abl", "Gemma 3 1B (uncensored)", "mlabonne/gemma-3-1b-it-abliterated-GGUF", "gemma-3-1b-it-abliterated.q4_k_m.gguf", 806_057_920L,
            "Google's 1B with refusals removed. More natural writing than the 0.6B.", listOf("Uncensored")),
        CatalogModel("qwen3-4b", "Qwen3 4B Instruct", "unsloth/Qwen3-4B-Instruct-2507-GGUF", "Qwen3-4B-Instruct-2507-Q4_K_M.gguf", 2_497_281_120L,
            "The smartest here. Needs a phone with plenty of free memory and is slower.", listOf("Smartest")),
    )

    fun byId(id: String) = all.firstOrNull { it.id == id }
}

/** What the offline model may use of the phone's memory, and what fits. Conservative on purpose: Android kills apps that go over. */
object RamBudget {
    const val MIN_PCT = 20
    const val MAX_PCT = 85
    const val DEFAULT_PCT = 50
    private const val MB = 1024L * 1024L

    fun pct(raw: Int) = if (raw <= 0) DEFAULT_PCT else raw.coerceIn(MIN_PCT, MAX_PCT)

    fun limitMb(totalMb: Long, pct: Int): Long = totalMb * pct(pct) / 100

    /** Rough memory a model needs: the file itself plus a cache that grows with the context. */
    fun needMb(sizeBytes: Long, ctx: Int): Long = (sizeBytes.toDouble() / MB * (1.1 + ctx / 20000.0)).toLong()

    /** The largest context (multiple of 256, 512 to [wanted]) that fits in [limitMb], or 0 when even 512 does not. */
    fun fitCtx(sizeBytes: Long, limitMb: Long, wanted: Int): Int {
        var c = wanted.coerceAtLeast(512) / 256 * 256
        while (c >= 512) {
            if (needMb(sizeBytes, c) <= limitMb) return c
            c -= 256
        }
        return 0
    }

    fun fits(sizeBytes: Long, limitMb: Long) = fitCtx(sizeBytes, limitMb, 512) > 0

    fun gb(mb: Long) = String.format(java.util.Locale.US, "%.1f GB", mb / 1024.0)
}

/** A download cut into byte ranges that are fetched side by side and can carry on after a pause or a dropped connection. */
class DownloadPlan(val total: Long, val segs: List<Seg>) {
    class Seg(val start: Long, val end: Long, var done: Long = 0) {
        val length get() = end - start + 1
        val next get() = start + done
        val finished get() = done >= length
    }

    val doneBytes get() = segs.sumOf { it.done }
    val complete get() = segs.all { it.finished }

    fun toJson(url: String): String = JSONObject().put("url", url).put("total", total)
        .put("segs", JSONArray(segs.map { JSONObject().put("s", it.start).put("e", it.end).put("d", it.done) })).toString()

    companion object {
        const val MIN_SPLIT = 32L * 1024 * 1024

        /** [parts] ranges that cover every byte once; small files stay in one piece. */
        fun split(total: Long, parts: Int): DownloadPlan {
            val n = if (total < MIN_SPLIT) 1 else parts.coerceIn(1, 8)
            val size = total / n
            return DownloadPlan(total, (0 until n).map { i -> Seg(i * size, if (i == n - 1) total - 1 else (i + 1) * size - 1) })
        }

        /** The saved plan, or null when it is for another file or unreadable. */
        fun fromJson(text: String, url: String, total: Long): DownloadPlan? = try {
            val o = JSONObject(text)
            if (o.getString("url") != url || o.getLong("total") != total) null else {
                val a = o.getJSONArray("segs")
                val plan = DownloadPlan(total, (0 until a.length()).map { val s = a.getJSONObject(it); Seg(s.getLong("s"), s.getLong("e"), s.getLong("d")) })
                if (plan.segs.any { it.done < 0 || it.done > it.length }) null else plan
            }
        } catch (e: Exception) { null }
    }
}

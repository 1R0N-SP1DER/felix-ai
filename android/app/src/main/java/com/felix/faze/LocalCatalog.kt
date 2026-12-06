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
    val group: String = "Everyday",
) {
    val url: String get() = "https://huggingface.co/$repo/resolve/main/$file"
}

/** The curated list shown on the models page, grouped. Sizes are only for the list; the real size is read when downloading. More can be found by searching Hugging Face. */
object LocalCatalog {
    val groups = listOf("Tiny", "Everyday", "Smart", "Coding", "Uncensored")

    val all = listOf(
        CatalogModel("gemma3-270m", "Gemma 3 270M", "unsloth/gemma-3-270m-it-GGUF", "gemma-3-270m-it-Q4_K_M.gguf", 253_115_424L,
            "Google's smallest. Quick chat and simple rewrites; weak at facts and tools.", listOf("Tiny"), "Tiny"),
        CatalogModel("lfm25-230m", "LFM2.5 230M", "LiquidAI/LFM2.5-230M-GGUF", "LFM2.5-230M-Q4_K_M.gguf", 153_406_304L,
            "Tiny and very fast. Fine for chat and simple phone commands, weak at maths and long answers.", listOf("Smallest", "Tools"), "Tiny"),
        CatalogModel("qwen3-17b", "Qwen3 1.7B", "unsloth/Qwen3-1.7B-GGUF", "Qwen3-1.7B-Q4_K_M.gguf", 1_107_409_472L,
            "Good all-rounder at this size, with a thinking mode. Handles simple tools.", listOf("Tools"), "Everyday"),
        CatalogModel("lfm25-12b", "LFM2.5 1.2B Instruct", "LiquidAI/LFM2.5-1.2B-Instruct-GGUF", "LFM2.5-1.2B-Instruct-Q4_K_M.gguf", 730_895_168L,
            "Best balance for a phone: quick, follows instructions and can run simple tools.", listOf("Balanced", "Tools"), "Everyday"),
        CatalogModel("smollm2-17b", "SmolLM2 1.7B Instruct", "HuggingFaceTB/SmolLM2-1.7B-Instruct-GGUF", "smollm2-1.7b-instruct-q4_k_m.gguf", 1_055_609_536L,
            "Hugging Face's small chat model. Plain and friendly.", emptyList(), "Everyday"),
        CatalogModel("llama32-3b", "Llama 3.2 3B Instruct", "bartowski/Llama-3.2-3B-Instruct-GGUF", "Llama-3.2-3B-Instruct-Q4_K_M.gguf", 2_019_377_696L,
            "Meta's 3B. Natural writing and good instruction following.", emptyList(), "Everyday"),
        CatalogModel("gemma3-4b", "Gemma 3 4B", "unsloth/gemma-3-4b-it-GGUF", "gemma-3-4b-it-Q4_K_M.gguf", 2_489_894_016L,
            "Strong writing and answers for its size. Slower; wants free memory.", emptyList(), "Smart"),
        CatalogModel("qwen3-4b", "Qwen3 4B Instruct", "unsloth/Qwen3-4B-Instruct-2507-GGUF", "Qwen3-4B-Instruct-2507-Q4_K_M.gguf", 2_497_281_120L,
            "One of the smartest that fits on a phone, and good with tools.", listOf("Smartest", "Tools"), "Smart"),
        CatalogModel("qwen3-8b", "Qwen3 8B", "unsloth/Qwen3-8B-GGUF", "Qwen3-8B-Q4_K_M.gguf", 5_027_784_512L,
            "Big. Only for phones with 12 GB of memory or more, and slow even then.", listOf("Heavy"), "Smart"),
        CatalogModel("qwen25-coder-15b", "Qwen2.5 Coder 1.5B", "Qwen/Qwen2.5-Coder-1.5B-Instruct-GGUF", "qwen2.5-coder-1.5b-instruct-q4_k_m.gguf", 1_117_320_768L,
            "Small model made for code: snippets, fixes and explanations.", listOf("Code"), "Coding"),
        CatalogModel("qwen3-06b-abl", "Qwen3 0.6B (uncensored)", "mlabonne/Qwen3-0.6B-abliterated-GGUF", "qwen3-0.6b-abliterated.q4_k_m.gguf", 396_704_896L,
            "Small model with its refusals removed. Chats freely; do not count on it for tool calls.", listOf("Uncensored", "Small"), "Uncensored"),
        CatalogModel("gemma3-1b-abl", "Gemma 3 1B (uncensored)", "mlabonne/gemma-3-1b-it-abliterated-GGUF", "gemma-3-1b-it-abliterated.q4_k_m.gguf", 806_057_920L,
            "Google's 1B with refusals removed. More natural writing than the 0.6B.", listOf("Uncensored"), "Uncensored"),
        CatalogModel("qwen35-4b-abl", "Qwen3.5 4B (uncensored)", "mradermacher/Huihui-Qwen3.5-4B-abliterated-GGUF", "Huihui-Qwen3.5-4B-abliterated.Q4_K_M.gguf", 2_707_514_688L,
            "Newer 4B with refusals removed. The smartest uncensored one here.", listOf("Uncensored", "Smart"), "Uncensored"),
    )

    fun byId(id: String) = all.firstOrNull { it.id == id }
}

/** Which catalogue models suit this phone: the ones that fit its memory limit first (a clear best pick on top), the rest set aside. */
object Recommend {
    class Picks(val best: CatalogModel?, val bestUncensored: CatalogModel?, val fit: List<CatalogModel>, val tooBig: List<CatalogModel>)

    /** "Comfortable" is a model that uses at most 80% of the limit at a normal context, so the phone keeps room for everything else. */
    fun forPhone(models: List<CatalogModel>, limitMb: Long): Picks {
        val fits = models.filter { RamBudget.fits(it.bytes, limitMb) }
        val tooBig = models.filter { it !in fits }.sortedBy { it.bytes }
        fun comfy(m: CatalogModel) = RamBudget.needMb(m.bytes, 2048) <= limitMb * 8 / 10
        val best = fits.filter { it.group != "Uncensored" && it.group != "Coding" && comfy(it) }.maxByOrNull { it.bytes }
        val uncensored = fits.filter { it.group == "Uncensored" && comfy(it) }.maxByOrNull { it.bytes }
        val rest = fits.filter { it != best && it != uncensored }.sortedWith(compareBy<CatalogModel> { LocalCatalog.groups.indexOf(it.group) }.thenByDescending { it.bytes })
        return Picks(best, uncensored, listOfNotNull(best, uncensored) + rest, tooBig)
    }
}

/** A pasted link straight to a .gguf file: the name it will be saved under and the address to fetch. Hugging Face "blob" page links are turned into download links. */
object LinkDownload {
    fun parse(raw: String): Pair<String, String>? {
        val text = raw.trim()
        if (!text.startsWith("https://")) return null
        val url = if (text.startsWith("https://huggingface.co/") && text.contains("/blob/")) text.replace("/blob/", "/resolve/") else text
        val last = try { java.net.URLDecoder.decode(url.substringBefore('?').substringBefore('#').substringAfterLast('/'), "UTF-8") } catch (e: Exception) { return null }
        if (!last.endsWith(".gguf", ignoreCase = true)) return null
        return GgufStore.safeName(last) to url
    }
}

/** Searching Hugging Face for GGUF models, so the catalogue is never a closed list. */
object HfSearch {
    class Repo(val id: String, val downloads: Long)
    class File(val path: String, val name: String, val bytes: Long) {
        val quant: String get() = Regex("(?i)(IQ\\d_[A-Z0-9_]+|Q\\d_[A-Z0-9_]+|Q\\d|F16|BF16)").find(name.removeSuffix(".gguf"))?.value?.uppercase() ?: ""
    }

    fun searchUrl(query: String) = "https://huggingface.co/api/models?search=" + java.net.URLEncoder.encode(query.trim(), "UTF-8") + "&filter=gguf&sort=downloads&direction=-1&limit=20"
    fun filesUrl(repo: String) = "https://huggingface.co/api/models/$repo/tree/main?recursive=true"
    fun fileUrl(repo: String, path: String) = "https://huggingface.co/$repo/resolve/main/$path"

    fun parseRepos(json: String): List<Repo> = try {
        val a = JSONArray(json)
        (0 until a.length()).mapNotNull { val o = a.getJSONObject(it); val id = o.optString("id", o.optString("modelId")); if (id.isBlank()) null else Repo(id, o.optLong("downloads")) }
    } catch (e: Exception) { emptyList() }

    /** The model files in a repo: no vision add-ons, no split shards, only names Faze can store. Q4_K_M first (the usual best choice), then smallest to largest. */
    fun parseFiles(json: String): List<File> = try {
        val a = JSONArray(json)
        (0 until a.length()).mapNotNull {
            val o = a.getJSONObject(it)
            val path = o.optString("path")
            val name = path.substringAfterLast('/')
            val bytes = o.optJSONObject("lfs")?.optLong("size") ?: o.optLong("size")
            if (o.optString("type") != "file" || !name.endsWith(".gguf") || name.contains("mmproj", true) || Regex("-\\d{5}-of-\\d{5}").containsMatchIn(name) || !GgufStore.plain.matches(name) || bytes <= 0) null
            else File(path, name, bytes)
        }.sortedWith(compareBy<File> { if (it.quant == "Q4_K_M") 0 else 1 }.thenBy { it.bytes })
    } catch (e: Exception) { emptyList() }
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

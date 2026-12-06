package com.felix.faze

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalCatalogTest {
    @Test fun everyEntryIsUsable() {
        assertEquals(LocalCatalog.all.size, LocalCatalog.all.map { it.id }.toSet().size)
        for (m in LocalCatalog.all) {
            assertTrue(m.url, m.url.startsWith("https://huggingface.co/") && m.url.endsWith(".gguf"))
            assertTrue(m.file, Regex("[A-Za-z0-9_.+-]+\\.gguf").matches(m.file))
            assertTrue(m.bytes > 100_000_000L)
        }
        assertTrue(LocalCatalog.all.count { "Uncensored" in it.tags } >= 3)
        assertTrue(LocalCatalog.all.all { it.group in LocalCatalog.groups })
    }

    @Test fun ramLimitIsConservativeByDefault() {
        assertEquals(3000L, RamBudget.limitMb(6000, 0))
        assertEquals(RamBudget.MAX_PCT, RamBudget.pct(99))
        assertEquals(RamBudget.MIN_PCT, RamBudget.pct(5))
    }

    @Test fun contextShrinksToFitAndGivesUpWhenNothingFits() {
        val gb = 1024L * 1024 * 1024
        assertEquals(4096, RamBudget.fitCtx(gb, 3000, 4096))
        val tight = RamBudget.fitCtx(gb, 1250, 8192)
        assertTrue(tight in 512..4096)
        assertTrue(RamBudget.needMb(gb, tight) <= 1250)
        assertEquals(0, RamBudget.fitCtx(4 * gb, 3000, 4096))
        assertTrue(RamBudget.fits(150_000_000L, 800))
    }

    @Test fun splitCoversEveryByteOnce() {
        val p = DownloadPlan.split(1_000_000_003L, 4)
        assertEquals(4, p.segs.size)
        assertEquals(0L, p.segs.first().start)
        assertEquals(1_000_000_002L, p.segs.last().end)
        for (i in 1 until p.segs.size) assertEquals(p.segs[i - 1].end + 1, p.segs[i].start)
        assertEquals(1, DownloadPlan.split(10_000_000L, 4).segs.size)
    }

    @Test fun savedProgressComesBackOnlyForTheSameFile() {
        val p = DownloadPlan.split(200_000_000L, 2)
        p.segs[0].done = 5_000_000
        val back = DownloadPlan.fromJson(p.toJson("u"), "u", 200_000_000L)!!
        assertEquals(5_000_000L, back.doneBytes)
        assertNull(DownloadPlan.fromJson(p.toJson("u"), "other", 200_000_000L))
        assertNull(DownloadPlan.fromJson(p.toJson("u"), "u", 1L))
        assertNull(DownloadPlan.fromJson("junk", "u", 1L))
    }

    @Test fun fileNamesFromAnyAppBecomeSafeGgufNames() {
        assertEquals("My_model-v2.gguf", GgufStore.safeName("My model-v2.gguf"))
        assertEquals("x.gguf", GgufStore.safeName("x"))
        assertEquals("a_b.gguf", GgufStore.safeName("/files/a(b).GGUF"))
        assertTrue(GgufStore.plain.matches(GgufStore.safeName("weird name (1).gguf")))
    }

    @Test fun aServerRefusesAModelThatCannotFitAndShrinksATightOne() {
        val gb = 1024L * 1024 * 1024
        val ran = ArrayList<String>()
        fun control(limit: Long, size: Long, notes: MutableList<String>) = LocalServerControl(
            run = { c, _ -> ran.add(c); "" }, alive = { if (ran.any { it.contains("nohup") }) "m" else null }, binary = { "/bin/llama-server" }, threads = { 4 }, ctx = { 4096 },
            sleep = {}, notice = { notes.add(it) }, budgetMb = { limit }, sizeOf = { size },
        )
        val notes = ArrayList<String>()
        val refused = control(1000, 4 * gb, notes).ensure("/sdcard/models/big.gguf") {}
        assertTrue(refused!!.contains("memory"))
        assertTrue(ran.none { it.contains("nohup") })
        assertEquals(null, control(1300, gb, notes).ensure("/sdcard/models/tight.gguf") {})
        val cmd = ran.first { it.contains("nohup") }
        val ctx = Regex("-c (\\d+)").find(cmd)!!.groupValues[1].toInt()
        assertTrue(ctx < 4096)
        assertTrue(notes.any { it.contains("context lowered") })
    }

    @Test fun hubSearchResultsAreParsed() {
        val repos = HfSearch.parseRepos("""[{"id":"a/b-GGUF","downloads":1200},{"modelId":"c/d","downloads":5},{"downloads":1}]""")
        assertEquals(listOf("a/b-GGUF", "c/d"), repos.map { it.id })
        assertTrue(HfSearch.searchUrl("small model").contains("search=small+model&filter=gguf"))
    }

    @Test fun hubFilesSkipAddOnsShardsAndPutQ4First() {
        val json = """[
          {"type":"file","path":"x-Q8_0.gguf","size":135,"lfs":{"size":900}},
          {"type":"file","path":"x-Q4_K_M.gguf","size":135,"lfs":{"size":500}},
          {"type":"file","path":"x-Q2_K.gguf","size":300},
          {"type":"file","path":"x.mmproj-f16.gguf","size":100},
          {"type":"file","path":"big-00001-of-00002.gguf","size":100},
          {"type":"file","path":"sub/dir/y-IQ3_XS.gguf","size":400},
          {"type":"directory","path":"qad"},
          {"type":"file","path":"README.md","size":9}]"""
        val f = HfSearch.parseFiles(json)
        assertEquals(listOf("x-Q4_K_M.gguf", "x-Q2_K.gguf", "y-IQ3_XS.gguf", "x-Q8_0.gguf"), f.map { it.name })
        assertEquals("Q4_K_M", f.first().quant)
        assertEquals("sub/dir/y-IQ3_XS.gguf", f[2].path)
        assertEquals(500L, f.first().bytes)
    }

    @Test fun aSmallPhoneIsOnlyShownWhatFitsAndGetsAClearBestPick() {
        val small = Recommend.forPhone(LocalCatalog.all, 1500)
        assertTrue(small.fit.all { RamBudget.fits(it.bytes, 1500) })
        assertTrue(small.tooBig.any { it.id == "qwen3-8b" })
        assertTrue(small.fit.none { it.id == "qwen3-8b" })
        assertEquals(small.best, small.fit.first())
        assertTrue(small.best!!.group != "Uncensored")
        val big = Recommend.forPhone(LocalCatalog.all, 9000)
        assertEquals("qwen3-8b", big.best!!.id)
        assertTrue(big.tooBig.isEmpty())
        assertEquals("qwen35-4b-abl", big.bestUncensored!!.id)
        assertEquals(LocalCatalog.all.size, big.fit.size)
    }

    @Test fun pastedLinksBecomeAFileNameAndAnAddress() {
        assertEquals("m.gguf" to "https://x.org/a/m.gguf?download=true", LinkDownload.parse(" https://x.org/a/m.gguf?download=true ")!!)
        assertEquals("https://huggingface.co/a/b/resolve/main/q.Q4_K_M.gguf", LinkDownload.parse("https://huggingface.co/a/b/blob/main/q.Q4_K_M.gguf")!!.second)
        assertEquals("My_model.gguf", LinkDownload.parse("https://x.org/My%20model.gguf")!!.first)
        assertEquals(null, LinkDownload.parse("http://x.org/m.gguf"))
        assertEquals(null, LinkDownload.parse("https://x.org/m.zip"))
        assertEquals(null, LinkDownload.parse("not a link"))
    }

    @Test fun testFilesAndVisionAddOnsAreNotModels() {
        assertTrue(LocalLlama.isNotAModel("ggml-vocab-llama-bpe.gguf"))
        assertTrue(LocalLlama.isNotAModel("x.mmproj-f16.gguf"))
        assertTrue(!LocalLlama.isNotAModel("LFM2.5-230M-Q4_K_M.gguf"))
        val out = LocalLlama.parseModels("/sdcard/models/ggml-vocab-qwen2.gguf\n/sdcard/models/real-Q4_K_M.gguf")
        assertEquals(listOf("/sdcard/models/real-Q4_K_M.gguf"), out.map { it.id })
    }
}

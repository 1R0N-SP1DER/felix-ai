package com.felix.faze

import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DictationTitleTest {
    private fun pcm(vararg samples: Int): ByteArray {
        val out = ByteArray(samples.size * 2)
        samples.forEachIndexed { i, s -> out[i * 2] = (s and 0xff).toByte(); out[i * 2 + 1] = (s shr 8).toByte() }
        return out
    }

    @Test fun silenceIsZeroAndLoudSpeechIsHigh() {
        assertEquals(0f, Pcm.level(pcm(0, 0, 0, 0)), 0f)
        assertEquals(0f, Pcm.level(ByteArray(0)), 0f)
        assertTrue(Pcm.level(pcm(9000, -9000, 9000, -9000)) > 0.95f)
        assertTrue(Pcm.level(pcm(600, -600, 600, -600)) in 0.2f..0.6f) // quiet speech still moves the bars
    }

    @Test fun theWaveformKeepsTheLatestReadingsOldestFirst() {
        var bars = List(3) { 0f }
        bars = WaveHistory.push(bars, 0.5f, 3)
        bars = WaveHistory.push(bars, 2f, 3) // clamped to 1
        assertEquals(listOf(0f, 0.5f, 1f), bars)
    }

    @Test fun aModelsReplyBecomesACleanName() {
        assertEquals("Private Android browsers", ChatTitle.clean("\"Private Android browsers.\""))
        assertEquals("Trip to Lisbon", ChatTitle.clean("Title: **Trip to Lisbon**\nbecause you asked"))
        assertNull(ChatTitle.clean("  \n "))
        assertNull(ChatTitle.clean("."))
        val long = ChatTitle.clean("word ".repeat(30))!!
        assertTrue(long.length <= 40 && !long.endsWith(" "))
    }

    @Test fun theNamingModelReadsOnlyTheFirstTwoExchanges() {
        val m = listOf(
            ChatMessage(1, "user", "hello there"), ChatMessage(2, "assistant", "hi"),
            ChatMessage(3, "user", "browser question"), ChatMessage(4, "assistant", "use Firefox"),
            ChatMessage(5, "user", "third one"), ChatMessage(6, "assistant", "ok"),
        )
        val t = ChatTitle.transcript(m)
        assertTrue(t.contains("browser question") && t.contains("use Firefox"))
        assertTrue(!t.contains("third one"))
    }

    private val dir = Files.createTempDirectory("faze-titles").toFile()
    private val store = ChatStore(dir) { 5L }
    private val hello = listOf(ChatMessage(1, "user", "first words of the chat"), ChatMessage(2, "assistant", "hi"))

    @Test fun aModelNameSticksWhileTheChatGrowsButNeverBeatsThePersonsName() {
        store.save("a", hello)
        assertEquals("first words of the chat", store.load("a")!!.title)
        store.setTitle("a", "Chat naming")
        store.save("a", hello + ChatMessage(3, "user", "more"))
        assertEquals("Chat naming", store.load("a")!!.title)
        store.rename("a", "Mine")
        store.setTitle("a", "Model again")
        assertEquals("Mine", store.load("a")!!.title)
        assertNotNull(store.load("a"))
    }

    @Test fun movingToAProjectKeepsTheModelName() {
        store.save("b", hello)
        store.setTitle("b", "Chat naming")
        store.setProject("b", "P")
        store.save("b", hello + ChatMessage(3, "user", "x"))
        assertEquals("Chat naming", store.load("b")!!.title)
    }
}

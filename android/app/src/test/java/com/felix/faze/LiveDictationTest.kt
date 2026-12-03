package com.felix.faze

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveDictationTest {
    @Test
    fun unchangedWordsKeepTheirBirthTimeAndNewOnesStartFresh() {
        val a = DraftWords.update(emptyList(), "hello wor", 100)
        val b = DraftWords.update(a, "hello world and", 900)
        assertEquals(listOf(DraftWord("hello", 100), DraftWord("world", 900), DraftWord("and", 900)), b)
    }

    @Test
    fun fadeGoesFromBlueToSettled() {
        assertEquals(0f, DraftWords.fade(0), 0f)
        assertEquals(0.5f, DraftWords.fade(1500), 0.001f)
        assertEquals(1f, DraftWords.fade(99999), 0f)
    }

    @Test
    fun whisperWinsUnlessAndroidWasVerySureAndWhisperWasNot() {
        assertEquals("Hello, world.", DictationMerge.choose("hello world", 0.5f, "Hello, world.", -0.2))
        assertEquals("hello wurld", DictationMerge.choose("hello wurld", 0.95f, "hello world", -1.4))
        assertEquals("hello world", DictationMerge.choose("hello wurld", 0.95f, "hello world", -0.3))
        assertEquals("hello world", DictationMerge.choose("hello wurld", null, "hello world", null))
    }

    @Test
    fun anEmptySideFallsBackToTheOther() {
        assertEquals("only android", DictationMerge.choose("only android", 0.9f, "", null))
        assertEquals("only whisper", DictationMerge.choose("", null, "only whisper", -0.1))
    }

    @Test
    fun enginePlanFollowsTheSettingAndFallsBackToWhatWorks() {
        assertEquals(Pair(true, true), DictationEngine.plan("both", true, true))
        assertEquals(Pair(true, false), DictationEngine.plan("android", true, true))
        assertEquals(Pair(false, true), DictationEngine.plan("groq", true, true))
        assertEquals(Pair(true, false), DictationEngine.plan("groq", true, false))
        assertEquals(Pair(false, true), DictationEngine.plan("android", false, true))
        assertEquals(Pair(false, false), DictationEngine.plan("both", false, false))
    }

    @Test
    fun whisperDetailIsParsedWithTheMeanLogprob() {
        val r = Stt.parseDetailed("""{"text":" Hi there ","segments":[{"avg_logprob":-0.2},{"avg_logprob":-0.6}]}""")
        assertEquals("Hi there", r.text)
        assertNotNull(r.avgLogprob)
        assertEquals(-0.4, r.avgLogprob!!, 0.0001)
        assertNull(Stt.parseDetailed("""{"text":"x"}""").avgLogprob)
        assertTrue(runCatching { Stt.parseDetailed("not json") }.isFailure)
    }
}

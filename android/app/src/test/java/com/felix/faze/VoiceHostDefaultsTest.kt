package com.felix.faze

import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceMergeTest {
    @Test
    fun androidsWordsStandInWhenWhisperHeardNothing() {
        assertEquals("open the clock", DictationMerge.choose("open the clock", 0.8f, "", null))
    }

    @Test
    fun whisperPunctuationWinsWhenTheWordsAgree() {
        assertEquals("Open the clock.", DictationMerge.choose("open the clock", null, "Open the clock.", -0.1))
    }
}

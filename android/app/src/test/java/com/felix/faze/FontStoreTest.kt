package com.felix.faze

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FontStoreTest {
    private fun b(s: String) = s.toByteArray(Charsets.ISO_8859_1)

    @Test fun realFontHeadersAreAccepted() {
        assertTrue(FontStore.looksLikeFont(byteArrayOf(0, 1, 0, 0, 9)))
        assertTrue(FontStore.looksLikeFont(b("OTTO....")))
        assertTrue(FontStore.looksLikeFont(b("true....")))
        assertTrue(FontStore.looksLikeFont(b("ttcf....")))
    }

    @Test fun anythingElseIsRefused() {
        assertFalse(FontStore.looksLikeFont(b("%PDF-1.7")))
        assertFalse(FontStore.looksLikeFont(b("<html>")))
        assertFalse(FontStore.looksLikeFont(byteArrayOf(0, 1)))
        assertFalse(FontStore.looksLikeFont(ByteArray(0)))
    }
}

package com.felix.faze

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BundledEngineTest {
    private val model = "/sdcard/models/x.gguf"

    @Test fun theBuiltInCommandNeedsNoTermuxAndWritesItsOwnLog() {
        val c = LocalLlama.serverCommand("/data/app/~~a==/com.felix.faze-b==/lib/arm64/libllama_server.so", model, 4, 2048, 0, false, true, "/data/user/0/com.felix.faze/files/llama.log")
        assertTrue(c, c.startsWith("nohup '/data/app/~~a==/com.felix.faze-b==/lib/arm64/libllama_server.so' -m $model"))
        assertFalse(c, c.contains("LD_LIBRARY_PATH") || c.contains("termux"))
        assertTrue(c, c.contains("--host 127.0.0.1") && c.endsWith(">'/data/user/0/com.felix.faze/files/llama.log' 2>&1 &"))
    }

    @Test fun aMissingEngineIsSaidPlainly() {
        val c = LocalServerControl({ _, _ -> "" }, { null }, { null }, { 4 }, { 2048 }, bundled = true)
        assertTrue(c.ensure(model) {}!!.contains("built-in engine"))
    }

    @Test fun otherModesKeepTheirOwnCommands() {
        assertTrue(LocalLlama.serverCommand("/b/s", model, 4, 2048).startsWith("LD_LIBRARY_PATH="))
        assertEquals(false, LocalLlama.serverCommand("/b/s", model, 4, 2048, 0, true).contains("LD_LIBRARY_PATH"))
    }
}

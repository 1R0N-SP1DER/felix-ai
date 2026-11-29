package com.felix.faze

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneLlmHostTest {
    private val ask = JSONObject().put("t", "pc_chat").put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", "hi"))).put("deep", true)

    @Test fun answersWithItsOwnModel() {
        var sawDeep = false
        val r = PhoneLlmHost({ true }) { m, deep -> sawDeep = deep; "hello from the other phone (${m.length()})" }.handle(ask)!!
        assertEquals("pc_chat_ok", r.getString("t")); assertEquals("hello from the other phone (1)", r.getString("content")); assertTrue(sawDeep)
    }

    @Test fun refusesWhenModelsIsOff() {
        val r = PhoneLlmHost({ false }) { _, _ -> "never" }.handle(ask)!!
        assertEquals("error", r.getString("t")); assertTrue(r.getString("message").contains("Models"))
    }

    @Test fun anEmptyAnswerOrAFailureIsAnError() {
        assertEquals("error", PhoneLlmHost({ true }) { _, _ -> "  " }.handle(ask)!!.getString("t"))
        val r = PhoneLlmHost({ true }) { _, _ -> throw IllegalStateException("no model picked") }.handle(ask)!!
        assertEquals("no model picked", r.getString("message"))
    }

    @Test fun ignoresOtherRequests() {
        assertNull(PhoneLlmHost({ true }) { _, _ -> "x" }.handle(JSONObject().put("t", "screen_get")))
    }
}

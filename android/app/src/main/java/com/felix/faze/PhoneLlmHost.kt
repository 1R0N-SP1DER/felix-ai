package com.felix.faze

import org.json.JSONArray
import org.json.JSONObject

/**
 * Lets another device use this phone's offline model: it asks with the same request a computer's Ollama answers (pc_chat), this phone runs
 * the conversation on its own offline model and sends the answer back. Only when Models is on in this phone's Devices page.
 */
class PhoneLlmHost(private val allowed: () -> Boolean, private val answer: (JSONArray, Boolean) -> String) {
    fun handle(msg: JSONObject): JSONObject? {
        if (msg.optString("t") != "pc_chat") return null
        if (!allowed()) return fail("Sharing models is off on that phone. Turn on Models in its Devices page.")
        return try {
            val text = answer(msg.optJSONArray("messages") ?: JSONArray(), msg.optBoolean("deep")).trim()
            if (text.isEmpty()) fail("that phone's offline model gave an empty answer") else JSONObject().put("t", "pc_chat_ok").put("content", text)
        } catch (e: Exception) {
            fail(e.message ?: "that phone's offline model failed")
        }
    }

    private fun fail(m: String) = JSONObject().put("t", "error").put("message", m)
}

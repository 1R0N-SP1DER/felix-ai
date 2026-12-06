package com.felix.faze

import org.json.JSONArray
import org.json.JSONObject

class Skill(val name: String, val text: String, val on: Boolean = true)

/** How the person shapes FAZE: a tone, their own standing instructions, and named skills that can be switched on and off. */
object Customization {
    class Tone(val id: String, val label: String, val line: String)

    val TONES = listOf(
        Tone("default", "Default", ""),
        Tone("warm", "Warm and chatty", "Be warm, encouraging and chatty, like a good friend who is glad to hear from them."),
        Tone("direct", "Straight to the point", "Be direct and brief. Lead with the answer, skip filler and pleasantries, add detail only when it changes the answer."),
        Tone("playful", "Playful", "Be playful and witty. Jokes and light teasing are welcome when the topic allows it; stay serious when the topic is serious."),
        Tone("pro", "Calm and professional", "Be calm, precise and professional. No slang, no jokes, clear structure."),
    )

    fun toneLine(id: String): String = TONES.firstOrNull { it.id == id }?.line.orEmpty()

    fun encode(skills: List<Skill>): String {
        val a = JSONArray()
        for (s in skills) a.put(JSONObject().put("name", s.name).put("text", s.text).put("on", s.on))
        return a.toString()
    }

    fun decode(json: String): List<Skill> = try {
        val a = JSONArray(json)
        (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val name = o.optString("name").trim()
            if (name.isEmpty()) null else Skill(name, o.optString("text"), o.optBoolean("on", true))
        }
    } catch (e: Exception) { emptyList() }

    /** The text added to the system prompt. Empty when nothing is set. Skills that are off are left out. */
    fun block(toneId: String, custom: String, skills: List<Skill>): String {
        val sb = StringBuilder()
        val tone = toneLine(toneId)
        if (tone.isNotEmpty()) sb.append("\nTone: ").append(tone)
        if (custom.isNotBlank()) sb.append("\nThe user's own instructions for how you behave (follow them unless they conflict with safety): ").append(custom.trim())
        val active = skills.filter { it.on && it.text.isNotBlank() }
        if (active.isNotEmpty()) {
            sb.append("\nSkills the user has switched on. Apply a skill when its situation comes up:")
            for (s in active) sb.append("\n- ").append(s.name).append(": ").append(s.text.trim().replace('\n', ' '))
        }
        return if (sb.isEmpty()) "" else sb.append('\n').toString()
    }
}

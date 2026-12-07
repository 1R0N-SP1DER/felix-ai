package com.felix.faze

import org.json.JSONArray
import org.json.JSONObject

class Skill(val name: String, val text: String, val on: Boolean = true, val description: String = "")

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

    const val MAX_SKILL = 6000
    const val MAX_PERSONALITY = 8000

    /** Splits a markdown file into its front matter (key: value lines between --- lines) and the text after it. */
    fun splitFrontMatter(md: String): Pair<Map<String, String>, String> {
        val text = md.removePrefix("\uFEFF").replace("\r\n", "\n")
        if (!text.startsWith("---\n")) return emptyMap<String, String>() to text.trim()
        val end = text.indexOf("\n---", 4)
        if (end < 0) return emptyMap<String, String>() to text.trim()
        val map = LinkedHashMap<String, String>()
        var key = ""
        for (line in text.substring(4, end).lines()) {
            val m = Regex("^([A-Za-z0-9_-]+):\\s*(.*)$").find(line)
            if (m != null && !line.startsWith(" ")) { key = m.groupValues[1]; map[key] = m.groupValues[2].trim().trim('"', '\'').let { if (it == ">" || it == "|" || it == ">-" || it == "|-") "" else it } }
            else if (key.isNotEmpty() && line.isNotBlank()) map[key] = (map[key].orEmpty() + " " + line.trim()).trim()
        }
        val body = text.substring(end + 4).removePrefix("---").trim()
        return map to body
    }

    /** A Claude style SKILL.md becomes a skill: its name, its description (when to use it) and its instructions. Null when there is nothing in it. */
    fun parseSkillMd(md: String, fallbackName: String): Skill? {
        val (meta, body) = splitFrontMatter(md)
        if (body.isBlank()) return null
        val name = meta["name"]?.takeIf { it.isNotBlank() } ?: fallbackName.ifBlank { "Imported skill" }
        return Skill(name.take(60), body, true, meta["description"].orEmpty().take(500))
    }

    /** A personality file: the text without any front matter, capped so it cannot swamp the prompt. */
    fun parsePersonality(md: String): String = splitFrontMatter(md).second.take(MAX_PERSONALITY)

    /** Reads every SKILL.md in a zip, or the one markdown file. Bytes that start with PK are a zip. */
    fun skillsFromBytes(fileName: String, bytes: ByteArray): List<Skill> {
        val base = fileName.substringBeforeLast('.')
        val isZip = bytes.size > 3 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()
        if (!isZip) return listOfNotNull(parseSkillMd(String(bytes, Charsets.UTF_8), base))
        val out = ArrayList<Skill>()
        try {
            java.util.zip.ZipInputStream(bytes.inputStream()).use { z ->
                while (true) {
                    val e = z.nextEntry ?: break
                    val n = e.name
                    if (e.isDirectory || !n.substringAfterLast('/').equals("SKILL.md", true) || n.startsWith("__MACOSX")) continue
                    val data = z.readBytes()
                    if (data.size > 1_000_000) continue
                    val folder = n.substringBeforeLast('/', "").substringAfterLast('/')
                    parseSkillMd(String(data, Charsets.UTF_8), folder.ifBlank { base })?.let { out.add(it) }
                }
            }
        } catch (_: Exception) { }
        return out
    }

    fun toneLine(id: String): String = TONES.firstOrNull { it.id == id }?.line.orEmpty()

    fun encode(skills: List<Skill>): String {
        val a = JSONArray()
        for (s in skills) a.put(JSONObject().put("name", s.name).put("text", s.text).put("on", s.on).put("description", s.description))
        return a.toString()
    }

    fun decode(json: String): List<Skill> = try {
        val a = JSONArray(json)
        (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val name = o.optString("name").trim()
            if (name.isEmpty()) null else Skill(name, o.optString("text"), o.optBoolean("on", true), o.optString("description"))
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
            for (s in active) {
                sb.append("\n\n## Skill: ").append(s.name)
                if (s.description.isNotBlank()) sb.append("\nUse when: ").append(s.description.trim())
                sb.append('\n').append(s.text.trim().take(MAX_SKILL))
            }
        }
        return if (sb.isEmpty()) "" else sb.append('\n').toString()
    }
}

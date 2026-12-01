package com.felix.faze

/** Naming a chat from what it is about, after its first exchanges, as ChatGPT and Claude do. */
object ChatTitle {
    const val SYSTEM = "Name this chat in 2 to 5 words, from what the person is actually talking about. " +
        "Reply with the title only: no quotes, no full stop, no emoji. Use the language the person writes in."

    /** The first two exchanges, each message cut short, as the text a naming model reads. */
    fun transcript(messages: List<ChatMessage>): String {
        val out = StringBuilder()
        var users = 0
        for (m in messages) {
            if (m.role == "user") { users++; if (users > 2) break }
            if (m.role != "user" && m.role != "assistant") continue
            if (m.text.isBlank()) continue
            out.append(if (m.role == "user") "Person: " else "Assistant: ").append(m.text.trim().replace(Regex("\\s+"), " ").take(300)).append('\n')
        }
        return out.toString().trim()
    }

    /** A model's reply as a chat name: first line, no quotes or marks, at most 40 characters on a word. Null when nothing usable is left. */
    fun clean(raw: String): String? {
        var t = raw.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: return null
        t = t.replace(Regex("^(title|chat title|name)\\s*[:\\-]\\s*", RegexOption.IGNORE_CASE), "")
        t = t.trim('"', '\'', '`', '*', '#', ' ', '“', '”', '‘', '’').trimEnd('.', '!', ':')
        t = t.replace(Regex("\\s+"), " ")
        if (t.length > 40) t = t.take(40).substringBeforeLast(' ', t.take(40)).trimEnd()
        return if (t.length < 2) null else t
    }
}

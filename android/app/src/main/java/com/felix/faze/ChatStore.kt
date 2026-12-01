package com.felix.faze

import java.io.File
import org.json.JSONArray
import org.json.JSONObject

data class ChatRecord(val id: String, val title: String, val updated: Long, val messages: List<ChatMessage>, val renamed: Boolean = false, val project: String = "", val titled: Boolean = false)

/** Saved chats: one small JSON file per chat in the app's private folder. */
class ChatStore(private val dir: File, private val now: () -> Long = { System.currentTimeMillis() }) {
    init { dir.mkdirs() }

    /** Only letters, digits, '-' and '_' survive, so an id can never point outside [dir]. */
    private fun safe(id: String) = id.filter { it.isLetterOrDigit() || it == '-' || it == '_' }

    private fun file(id: String) = File(dir, safe(id) + ".json")

    fun titleFor(messages: List<ChatMessage>): String {
        val first = messages.firstOrNull { it.role == "user" }?.text?.trim().orEmpty().replace(Regex("\\s+"), " ")
        return if (first.isEmpty()) "New chat" else if (first.length <= 40) first else first.take(40).trimEnd() + "…"
    }

    companion object {
        fun messageJson(m: ChatMessage): JSONObject = JSONObject().put("id", m.id).put("role", m.role).put("text", m.text).put("steps", JSONArray(m.steps))
            .put("attachments", Attachment.toJson(m.attachments)).put("sources", Source.toJson(m.sources))
            .put("chain", Step.toJson(m.chain)).put("via", m.via).put("viaId", m.viaId).put("model", m.model).put("feedback", m.feedback)

        fun messageFrom(m: JSONObject): ChatMessage {
            val s = m.optJSONArray("steps")
            return ChatMessage(
                m.getLong("id"), m.getString("role"), m.getString("text"), if (s == null) emptyList() else (0 until s.length()).map { i -> s.getString(i) },
                Attachment.fromJson(m.optJSONArray("attachments")), Source.fromJson(m.optJSONArray("sources")),
                Step.fromJson(m.optJSONArray("chain")), m.optString("via", ""), m.optInt("viaId", -1), m.optString("model", ""), m.optInt("feedback", 0),
            )
        }
    }

    fun save(id: String, messages: List<ChatMessage>) {
        if (safe(id).isEmpty()) return // an id with nothing usable in it can't name a file
        val kept = messages.filter { it.text.isNotEmpty() || it.steps.isNotEmpty() || it.attachments.isNotEmpty() || it.sources.isNotEmpty() }
        if (kept.none { it.role == "user" }) return // nothing worth keeping yet
        val arr = JSONArray()
        for (m in kept) arr.put(messageJson(m))
        val existing = read(file(id))
        val keepName = existing?.renamed == true || existing?.titled == true // a name the person chose, or one the model gave from what the chat is about, is not overwritten by the first-words one
        val body = JSONObject().put("id", safe(id)).put("title", if (keepName) existing!!.title else titleFor(kept)).put("renamed", existing?.renamed == true).put("titled", existing?.titled == true)
            .put("project", existing?.project ?: "") // a chat stays in its project while it grows
            .put("updated", now()).put("messages", arr).toString()
        val tmp = File(dir, safe(id) + ".tmp")
        tmp.writeText(body)
        if (!tmp.renameTo(file(id))) { // some filesystems refuse to rename over a file
            file(id).delete()
            tmp.renameTo(file(id))
        }
    }

    fun load(id: String): ChatRecord? = read(file(id))

    private fun read(f: File): ChatRecord? {
        if (!f.isFile) return null
        return try {
            val o = JSONObject(f.readText())
            val a = o.getJSONArray("messages")
            val list = (0 until a.length()).map { messageFrom(a.getJSONObject(it)) }
            ChatRecord(o.getString("id"), o.getString("title"), o.getLong("updated"), list, o.optBoolean("renamed", false), o.optString("project", ""), o.optBoolean("titled", false))
        } catch (e: Exception) {
            null // a damaged file is skipped, not fatal
        }
    }

    /** Newest first. A non-empty [query] keeps chats whose title or any message contains it. */
    fun list(query: String = ""): List<ChatRecord> {
        val q = query.trim().lowercase()
        val all = (dir.listFiles { f -> f.name.endsWith(".json") } ?: emptyArray()).mapNotNull { read(it) }.sortedByDescending { it.updated }
        return if (q.isEmpty()) all else all.filter { r -> r.title.lowercase().contains(q) || r.messages.any { it.text.lowercase().contains(q) } }
    }

    /** Gives a chat a name of the person's choosing (up to 60 characters). A blank name is ignored. */
    fun rename(id: String, title: String) {
        val name = title.trim().replace(Regex("\\s+"), " ").take(60)
        val record = load(id) ?: return
        if (name.isEmpty()) return
        val arr = JSONArray()
        for (m in record.messages) arr.put(messageJson(m))
        val body = JSONObject().put("id", record.id).put("title", name).put("renamed", true).put("titled", record.titled).put("project", record.project).put("updated", record.updated).put("messages", arr).toString()
        file(id).writeText(body)
    }

    /** The name the model gave from what the chat is about. Never replaces a name the person chose. */
    fun setTitle(id: String, title: String) {
        val record = load(id) ?: return
        if (record.renamed || title.isBlank()) return
        val arr = JSONArray()
        for (m in record.messages) arr.put(messageJson(m))
        val body = JSONObject().put("id", record.id).put("title", title.trim().take(60)).put("renamed", false).put("titled", true).put("project", record.project)
            .put("updated", record.updated).put("messages", arr).toString()
        file(id).writeText(body)
    }

    /** Puts a chat in a project, as in the web version (up to 30 characters). A blank name takes it out of its project. */
    fun setProject(id: String, project: String) {
        val name = project.trim().replace(Regex("\\s+"), " ").take(30)
        val record = load(id) ?: return
        val arr = JSONArray()
        for (m in record.messages) arr.put(messageJson(m))
        val body = JSONObject().put("id", record.id).put("title", record.title).put("renamed", record.renamed).put("titled", record.titled).put("project", name)
            .put("updated", record.updated).put("messages", arr).toString()
        file(id).writeText(body)
    }

    fun delete(id: String) {
        file(id).delete()
    }
}

package com.felix.faze

data class ChatGroup(val title: String, val items: List<ChatRecord>, val project: Boolean = false)

/** The sidebar's grouping, as in groupChats() in core/web/app.js: projects first by name, then the loose chats newest first and bucketed by age, empty groups left out. */
object ChatGroups {
    private const val DAY = 86_400_000L

    /** [startOfToday] is local midnight in milliseconds. A non-empty [query] keeps chats whose title or any message contains it. */
    fun group(chats: List<ChatRecord>, startOfToday: Long, query: String = ""): List<ChatGroup> {
        val q = query.trim().lowercase()
        val sorted = chats
            .filter { c -> q.isEmpty() || c.title.lowercase().contains(q) || c.project.lowercase().contains(q) || c.messages.any { it.text.lowercase().contains(q) } }
            .sortedByDescending { it.updated }
        val buckets = listOf("Today", "Yesterday", "Previous 7 days", "Older").map { it to ArrayList<ChatRecord>() }
        val projects = sorted.filter { it.project.isNotBlank() }.groupBy { it.project }.toSortedMap(String.CASE_INSENSITIVE_ORDER)
            .map { (name, items) -> ChatGroup(name, items, project = true) }
        for (c in sorted) {
            if (c.project.isNotBlank()) continue
            val age = startOfToday - c.updated
            val i = if (age <= 0) 0 else if (age <= DAY) 1 else if (age <= 7 * DAY) 2 else 3
            buckets[i].second.add(c)
        }
        return projects + buckets.filter { it.second.isNotEmpty() }.map { ChatGroup(it.first, it.second) }
    }
}

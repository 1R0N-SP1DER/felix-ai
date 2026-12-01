package com.felix.faze

import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectsTest {
    private val dir = Files.createTempDirectory("faze-chats").toFile()
    private var clock = 1000L
    private val store = ChatStore(dir) { clock }
    private val hello = listOf(ChatMessage(1, "user", "hello"), ChatMessage(2, "assistant", "hi"))

    @Test fun aChatKeepsItsProjectWhenItGrowsAndWhenItIsRenamed() {
        store.save("a", hello)
        store.setProject("a", "  Trip   plans ")
        assertEquals("Trip plans", store.load("a")!!.project)
        store.save("a", hello + ChatMessage(3, "user", "more"))
        assertEquals("Trip plans", store.load("a")!!.project)
        store.rename("a", "Lisbon")
        assertEquals("Trip plans", store.load("a")!!.project)
        assertEquals("Lisbon", store.load("a")!!.title)
    }

    @Test fun aBlankNameTakesItOutAndLongNamesAreCut() {
        store.save("a", hello)
        store.setProject("a", "x".repeat(50))
        assertEquals(30, store.load("a")!!.project.length)
        store.setProject("a", "  ")
        assertEquals("", store.load("a")!!.project)
    }

    @Test fun renamedAndTitleSurviveAMove() {
        store.save("a", hello)
        store.rename("a", "Mine")
        store.setProject("a", "P")
        val r = store.load("a")!!
        assertTrue(r.renamed)
        assertEquals("Mine", r.title)
    }

    private fun chat(id: String, updated: Long, project: String = "") = ChatRecord(id, id, updated, listOf(ChatMessage(1, "user", "t-$id")), false, project)

    @Test fun projectsComeFirstByNameThenTheLooseChatsByAge() {
        val day = 86_400_000L
        val now = 10 * day
        val groups = ChatGroups.group(
            listOf(chat("loose", now + 5), chat("z1", now, "Zed"), chat("a1", now - 3 * day, "alpha"), chat("a2", now, "alpha")),
            now,
        )
        assertEquals(listOf("alpha", "Zed", "Today"), groups.map { it.title })
        assertEquals(listOf(true, true, false), groups.map { it.project })
        assertEquals(listOf("a2", "a1"), groups[0].items.map { it.id }) // newest first inside a project
    }

    @Test fun searchFindsAChatByItsProjectName() {
        val groups = ChatGroups.group(listOf(chat("one", 5, "Garden"), chat("two", 5)), 0, "garden")
        assertEquals(listOf("one"), groups.flatMap { it.items }.map { it.id })
    }
}

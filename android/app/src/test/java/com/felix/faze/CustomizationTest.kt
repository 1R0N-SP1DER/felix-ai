package com.felix.faze

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomizationTest {
    @Test fun nothingSetAddsNothing() { assertEquals("", Customization.block("default", "", emptyList())) }

    @Test fun toneAndInstructionsAreAdded() {
        val b = Customization.block("direct", "call me boss", emptyList())
        assertTrue(b.contains("direct and brief"))
        assertTrue(b.contains("call me boss"))
    }

    @Test fun onlySkillsThatAreOnAreUsed() {
        val b = Customization.block("", "", listOf(Skill("Code review", "check bugs\nthen naming"), Skill("Email", "be short", on = false), Skill("Empty", "  ")))
        assertTrue(b.contains("Skill: Code review"))
        assertTrue(b.contains("check bugs\nthen naming"))
        assertTrue(!b.contains("Email"))
        assertTrue(!b.contains("Empty"))
    }

    @Test fun skillsSurviveSavingAndLoading() {
        val back = Customization.decode(Customization.encode(listOf(Skill("A", "one"), Skill("B", "two", on = false))))
        assertEquals(listOf("A", "B"), back.map { it.name })
        assertEquals(listOf(true, false), back.map { it.on })
        assertEquals(emptyList<Skill>(), Customization.decode("not json"))
    }

    private val md = "---\nname: pdf-helper\ndescription: Use when the user shares a PDF\n---\n\n# PDF helper\nRead it first."

    @Test fun skillMdIsParsed() {
        val s = Customization.parseSkillMd(md, "x")!!
        assertEquals("pdf-helper", s.name)
        assertEquals("Use when the user shares a PDF", s.description)
        assertTrue(s.text.startsWith("# PDF helper"))
        assertEquals("fallback", Customization.parseSkillMd("Just text", "fallback")!!.name)
        assertEquals(null, Customization.parseSkillMd("---\nname: a\n---\n", "x"))
    }

    @Test fun foldedDescriptionIsJoined() {
        val s = Customization.parseSkillMd("---\nname: a\ndescription: >\n  first part\n  second part\n---\nbody", "x")!!
        assertEquals("first part second part", s.description)
    }

    @Test fun zipSkillsAreFound() {
        val bo = java.io.ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(bo).use { z ->
            z.putNextEntry(java.util.zip.ZipEntry("my-skill/SKILL.md")); z.write(md.toByteArray()); z.closeEntry()
            z.putNextEntry(java.util.zip.ZipEntry("my-skill/notes.txt")); z.write("x".toByteArray()); z.closeEntry()
            z.putNextEntry(java.util.zip.ZipEntry("__MACOSX/my-skill/SKILL.md")); z.write(md.toByteArray()); z.closeEntry()
        }
        val found = Customization.skillsFromBytes("pack.zip", bo.toByteArray())
        assertEquals(1, found.size)
        assertEquals("pdf-helper", found[0].name)
        assertEquals(1, Customization.skillsFromBytes("SKILL.md", md.toByteArray()).size)
    }

    @Test fun personalityDropsFrontMatterAndIsCapped() {
        assertEquals("Be kind.", Customization.parsePersonality("---\nname: p\n---\nBe kind."))
        assertEquals(Customization.MAX_PERSONALITY, Customization.parsePersonality("a".repeat(20000)).length)
    }
}

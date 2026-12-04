package com.felix.faze

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DelegateTest {
    private val keys = setOf("groq", "sambanova", "gemini", "openrouter", "nvidia")

    @Test fun jobsAreOnePerLineWithListMarksDropped() {
        assertEquals(listOf("a", "b", "c"), DelegatePlan.split("- a\n2. b\n\n* c\n"))
        assertEquals(4, DelegatePlan.split("1\n2\n3\n4\n5\n6").size)
    }

    @Test fun lookupsPreferTheBiggestAllowanceAndQuickJobsTheFastProvider() {
        assertEquals("nvidia", DelegatePlan.order("research", keys, { false }, { "m" }, 0).first().provider)
        assertEquals("groq", DelegatePlan.order("quick", keys, { false }, { "m" }, 0).first().provider)
    }

    @Test fun jobsRunningTogetherStartOnDifferentProviders() {
        val starts = (0..2).map { DelegatePlan.order("research", keys, { false }, { "m" }, it).first().provider }
        assertEquals(3, starts.toSet().size)
    }

    @Test fun aProviderOutOfAllowanceGoesLastAndNeverStartsAJob() {
        val plan = DelegatePlan.order("research", keys, { it == "sambanova" }, { "m-$it" }, 0)
        assertEquals("sambanova", plan.last().provider)
        for (slot in 0..5) assertFalse(DelegatePlan.order("research", keys, { it == "sambanova" }, { "m" }, slot).first().provider == "sambanova")
    }

    @Test fun noKeysMeansNoHelpers() {
        assertTrue(DelegatePlan.order("research", emptySet(), { false }, { "" }, 0).isEmpty())
    }

    @Test fun helpersOnlySeeLookupTools() {
        val inner = object : ToolRunner {
            override fun schema(): JSONArray = JSONArray().put(fn("search_web")).put(fn("tap")).put(fn("get_weather"))
            override fun execute(name: String, args: JSONObject) = ToolResult(true, "ran $name")
            private fun fn(n: String) = JSONObject().put("type", "function").put("function", JSONObject().put("name", n))
        }
        val sub = SubTools(inner, setOf("search_web", "get_weather"))
        val names = (0 until sub.schema().length()).map { sub.schema().getJSONObject(it).getJSONObject("function").getString("name") }
        assertEquals(listOf("search_web", "get_weather"), names)
        assertTrue(sub.execute("search_web", JSONObject()).ok)
        assertFalse(sub.execute("tap", JSONObject()).ok)
    }

    @Test(expected = ToolFailure::class) fun anEmptyHandOffIsRefused() {
        val tools = object : ToolRunner {
            override fun schema() = JSONArray()
            override fun execute(name: String, args: JSONObject) = ToolResult(true, "")
        }
        Delegates({ error("unused") }, { _, _ -> emptyList() }, tools).run("research", "  \n ")
    }

    @Test fun withNoKeyEachJobSaysSoInsteadOfCrashing() {
        val tools = object : ToolRunner {
            override fun schema() = JSONArray()
            override fun execute(name: String, args: JSONObject) = ToolResult(true, "")
        }
        val out = Delegates({ error("unused") }, { _, _ -> emptyList() }, tools).run("research", "one\ntwo")
        assertTrue(out.contains("Helper 1") && out.contains("Helper 2") && out.contains("no helper model has a key"))
    }

    @Test fun planningStartsOnTheBiggestDailyAllowanceOfTheSmartModels() {
        assertEquals("groq", DelegatePlan.order("think", keys, { false }, { "m" }, 0).first().provider)
        assertEquals("nvidia", DelegatePlan.order("think", keys, { it == "groq" }, { "m" }, 0).first().provider)
    }

    @Test fun plannerWithNoKeySaysSo() {
        val tools = object : ToolRunner {
            override fun schema() = JSONArray()
            override fun execute(name: String, args: JSONObject) = ToolResult(true, "")
        }
        try {
            Delegates({ error("unused") }, { _, _ -> emptyList() }, tools).planRoute("install firefox", listOf("install_app"))
            org.junit.Assert.fail()
        } catch (e: ToolFailure) {
            assertTrue(e.message!!.contains("no planner model has a key"))
        }
    }

    @Test fun thePlannerPromptNamesTheToolsAndRefusesToDoTheTask() {
        assertTrue(Delegates.PLANNER.contains("Plan the task, do not do it"))
    }
}

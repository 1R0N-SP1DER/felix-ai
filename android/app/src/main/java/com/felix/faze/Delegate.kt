package com.felix.faze

import org.json.JSONArray
import org.json.JSONObject

/** The only tools a helper model gets: ones that look things up and cannot touch the phone. */
class SubTools(private val inner: ToolRunner, private val allowed: Set<String>) : ToolRunner {
    override fun schema(): JSONArray {
        val src = inner.schema()
        val out = JSONArray()
        for (i in 0 until src.length()) {
            val t = src.getJSONObject(i)
            if (t.getJSONObject("function").getString("name") in allowed) out.put(t)
        }
        return out
    }

    override fun execute(name: String, args: JSONObject): ToolResult =
        if (name in allowed) inner.execute(name, args) else ToolResult(false, "$name is not available to a helper")
}

/** Which helper models take which jobs. Plain logic, tested without a phone. */
object DelegatePlan {
    const val MAX_JOBS = 4

    /** The biggest free allowance first for lookups (NVIDIA); the fastest first for short answers (Groq). SambaNova and LLM7 are last: small pooled allowances. */
    private val research = listOf("nvidia", "gemini", "groq", "openrouter", "sambanova", "llm7")
    private val quick = listOf("groq", "nvidia", "gemini", "openrouter", "sambanova", "llm7")

    /** Planning wants the smartest model with a daily allowance big enough to plan every task. */
    private val think = listOf("groq", "nvidia", "gemini", "openrouter", "sambanova", "llm7")

    /** The job list from the model's text: one per line, list marks and numbering dropped, at most [MAX_JOBS]. */
    fun split(tasks: String): List<String> =
        tasks.lines().map { it.trim().replace(Regex("^([-*•]|\\d+[.)])\\s+"), "").trim() }.filter { it.isNotEmpty() }.take(MAX_JOBS)

    /**
     * What helper [slot] should try. Providers with a key and allowance come first, the ones resting last. The start rotates with the slot,
     * so jobs running together land on different providers and do not all spend one provider's per-minute limit.
     */
    fun order(kind: String, keys: Set<String>, resting: (String) -> Boolean, model: (String) -> String, slot: Int): List<Attempt> {
        val usable = (when (kind.trim().lowercase()) { "quick" -> quick; "think" -> think; else -> research }).filter { it in keys }
        val ready = usable.filter { !resting(it) }
        val tired = usable.filter { resting(it) }
        if (usable.isEmpty()) return emptyList()
        val start = if (ready.isEmpty()) 0 else slot % ready.size
        val rotated = ready.drop(start) + ready.take(start) + tired
        return rotated.map { Attempt(it, model(it)) }
    }
}

/** Runs jobs on helper models at the same time and gathers what they found. */
class Delegates(
    private val chat: (List<Attempt>) -> ChatApi,
    private val plan: (String, Int) -> List<Attempt>,
    private val tools: ToolRunner,
    private val log: (String) -> Unit = {},
) {
    private val helperTools = SubTools(tools, setOf("search_web", "get_weather", "get_current_datetime"))

    fun run(kind: String, tasks: String): String {
        val jobs = DelegatePlan.split(tasks)
        if (jobs.isEmpty()) throw ToolFailure("say what to hand off, one job per line")
        val out = arrayOfNulls<String>(jobs.size)
        val threads = jobs.mapIndexed { i, job ->
            Thread {
                out[i] = try {
                    val attempts = plan(kind, i)
                    if (attempts.isEmpty()) throw ToolFailure("no helper model has a key (add Groq, Gemini or NVIDIA in Settings)")
                    log("helper ${i + 1} on ${attempts.first().provider}: ${job.take(80)}")
                    val agent = Agent(chat(attempts), helperTools, maxRounds = 3)
                    agent.run(attempts.first().model, SYSTEM, listOf("user" to job), AgentEvents({}, {}, { _, _ -> }), { false }).trim()
                } catch (e: ToolFailure) {
                    "(no answer: ${e.message})"
                } catch (e: RemoteError) {
                    "(no answer: ${e.message})"
                } catch (e: Exception) {
                    "(no answer: ${e.javaClass.simpleName})"
                }
            }.also { it.start() }
        }
        for (t in threads) t.join(TIMEOUT_MS)
        return jobs.indices.joinToString("\n\n") { i -> "Helper ${i + 1} (${jobs[i].take(80)}):\n" + (out[i] ?: "(no answer: timed out)") }
    }

    /**
     * A second opinion on the route, asked before a task of several steps. It returns numbered steps that name real tools,
     * so the main model follows a short plan instead of finding its way by tapping.
     */
    fun planRoute(goal: String, toolNames: List<String>): String {
        if (goal.isBlank()) throw ToolFailure("say what the goal is")
        val attempts = plan("think", 0)
        if (attempts.isEmpty()) throw ToolFailure("no planner model has a key (add Groq, Gemini or NVIDIA in Settings)")
        log("planner on ${attempts.first().provider}: ${goal.take(80)}")
        val system = PLANNER + "\nTools the assistant has: " + toolNames.joinToString(", ") + "\n" + Persona.ROUTE
        return Agent(chat(attempts), helperTools, maxRounds = 2)
            .run(attempts.first().model, system, listOf("user" to goal), AgentEvents({}, {}, { _, _ -> }), { false }).trim()
    }

    /** A short chat name from the first exchanges, from a quick model. Null when no model answers: the first words stay as the name. */
    fun title(transcript: String): String? {
        val attempts = plan("quick", 0)
        if (attempts.isEmpty() || transcript.isBlank()) return null
        val msgs = JSONArray().put(JSONObject().put("role", "system").put("content", ChatTitle.SYSTEM)).put(JSONObject().put("role", "user").put("content", transcript))
        return try {
            ChatTitle.clean(chat(attempts).chat(attempts.first().model, msgs, null, {}, { false }).content)
        } catch (e: Exception) {
            null
        }
    }

    companion object {
        const val PLANNER = "You plan routes for a phone assistant. Given the goal and the tools it has, reply with the shortest numbered plan, at most 6 steps, " +
            "naming the exact tool and its argument for each step. Prefer a tool, then an exact link, then one search_web for a missing id or link, and only then screen taps. " +
            "If a step needs the person (a password, a choice, an unknown number), write ASK and what to ask. Plan the task, do not do it. No preamble."
        const val TIMEOUT_MS = 60_000L
        const val SYSTEM = "You are a helper doing one job for another assistant, which will use your answer. Use search_web when the job needs current facts. " +
            "Reply with the findings only: concrete, concise, naming the sources or models you rely on. No greetings, no questions back."
    }
}

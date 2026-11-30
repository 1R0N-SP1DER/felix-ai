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

    /** Big free allowances first for lookups; the fastest first for short answers. */
    private val research = listOf("mistral", "gemini", "openrouter", "groq", "nvidia")
    private val quick = listOf("groq", "mistral", "gemini", "openrouter", "nvidia")

    /** The job list from the model's text: one per line, list marks and numbering dropped, at most [MAX_JOBS]. */
    fun split(tasks: String): List<String> =
        tasks.lines().map { it.trim().replace(Regex("^([-*•]|\\d+[.)])\\s+"), "").trim() }.filter { it.isNotEmpty() }.take(MAX_JOBS)

    /**
     * What helper [slot] should try. Providers with a key and allowance come first, the ones resting last. The start rotates with the slot,
     * so jobs running together land on different providers and do not all spend one provider's per-minute limit.
     */
    fun order(kind: String, keys: Set<String>, resting: (String) -> Boolean, model: (String) -> String, slot: Int): List<Attempt> {
        val usable = (if (kind.trim().lowercase() == "quick") quick else research).filter { it in keys }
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
                    if (attempts.isEmpty()) throw ToolFailure("no helper model has a key (add Mistral, Groq or Gemini in Settings)")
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

    companion object {
        const val TIMEOUT_MS = 60_000L
        const val SYSTEM = "You are a helper doing one job for another assistant, which will use your answer. Use search_web when the job needs current facts. " +
            "Reply with the findings only: concrete, concise, naming the sources or models you rely on. No greetings, no questions back."
    }
}

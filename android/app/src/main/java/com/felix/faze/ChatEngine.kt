package com.felix.faze

import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean

/**
 * [chain] is the tool calls the reply made, [via] how they were chosen ("model", "recipe", "learned", "needle", "built-in"; [viaId] names the learned shortcut),
 * [model] which provider answered, and [feedback] the person's rating: 1 right, -1 wrong, 0 none.
 */
data class ChatMessage(
    val id: Long, val role: String, val text: String, val steps: List<String> = emptyList(), val attachments: List<Attachment> = emptyList(), val sources: List<Source> = emptyList(),
    val chain: List<Step> = emptyList(), val via: String = "", val viaId: Int = -1, val model: String = "", val feedback: Int = 0,
)

interface SpeechOut {
    fun speak(sentence: String)
    fun stop()
}

interface EngineConfig {
    fun model(): String
    fun userName(): String
    fun speak(): Boolean

    /** Saved notes about the person, added to the system prompt (empty when memory is off or empty). */
    fun memoryBlock(): String = ""

    /** Effort level (standard, high, max) and the response length stop (0 to 4, 2 = the AI chooses). */
    fun effort(): String = "low"
    fun lengthSetting(): Int = ResponseLength.DEFAULT

    /** Which provider answered the turn that just finished (empty when not known). */
    fun answeredBy(): String = ""
}

interface EngineListener {
    fun onBusy(busy: Boolean)
    fun onStatus(text: String)

    /** How long the model took for the turn that just finished (milliseconds). */
    fun onTiming(llmMs: Long) {}
}

/**
 * One conversation: sends a message through the agent on a background thread, streams the reply into the message list,
 * and speaks it sentence by sentence while it is still being written. Everything that touches [messages] or the
 * listener goes through [ui] (the main thread), so the screen never sees a half-updated list.
 */
class ChatEngine(
    private val agent: Agent,
    private val config: EngineConfig,
    private val speech: SpeechOut,
    private val ui: (() -> Unit) -> Unit,
    private val executor: Executor,
    private val messages: MutableList<ChatMessage>,
    private val listener: EngineListener,
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    private var nextId = 1L
    private var busy = false // main thread only
    private val cancel = AtomicBoolean(false)
    private var started = 0L // main thread only

    fun isBusy(): Boolean = busy

    /** Pictures the tools made since the last look; they join the reply they belong to. */
    var takeImages: () -> List<Attachment> = { emptyList() }

    /** Main thread. Ignored while a reply is still being written. */
    fun send(text: String, attachments: List<Attachment> = emptyList()) {
        val clean = text.trim()
        if ((clean.isEmpty() && attachments.isEmpty()) || busy) return
        busy = true
        started = clock()
        nextId = maxOf(nextId, (messages.maxOfOrNull { it.id } ?: 0L) + 1) // a chat loaded from disk keeps its own ids
        cancel.set(false)
        messages.add(ChatMessage(nextId++, "user", clean, attachments = attachments))
        val history = history()
        val replyId = nextId++
        messages.add(ChatMessage(replyId, "assistant", ""))
        listener.onBusy(true)
        listener.onStatus("")
        executor.execute { run(replyId, history) }
    }

    /**
     * Main thread. Asks again: drops the last reply and the question before it, then sends that question once more.
     * Ignored while busy or when the last turn is not a question with a reply.
     */
    fun retry() {
        if (busy) return
        val last = messages.lastOrNull()
        if (last == null || last.role != "assistant") return
        val ask = messages.getOrNull(messages.size - 2)
        if (ask == null || ask.role != "user") return
        messages.removeAt(messages.size - 1)
        messages.removeAt(messages.size - 1)
        send(ask.text, ask.attachments)
    }

    /** Main thread: stop the reply and the speech. What was written so far stays. */
    fun stop() {
        cancel.set(true)
        speech.stop()
    }

    /**
     * The line Faze said out loud when it opened ("No, it is not Google, it is Faze"). It is not in the message list, but the model must know it
     * said it, or "yeah, you're right" has nothing to answer. Main thread; cleared with the chat.
     */
    var opening: String? = null

    private fun history(): List<Pair<String, String>> {
        val real = messages.filter { it.text.isNotEmpty() || it.attachments.any { a -> a.context.isNotBlank() } }.map { Pair(it.role, Attachment.forModel(it.text, it.attachments)) }
        return withOpening(opening, real, MAX_HISTORY)
    }

    private fun update(id: Long, change: (ChatMessage) -> ChatMessage) {
        val i = messages.indexOfFirst { it.id == id }
        if (i >= 0) messages[i] = change(messages[i])
    }

    private fun finish(replyId: Long) {
        val i = messages.indexOfFirst { it.id == replyId }
        if (i >= 0 && messages[i].text.isEmpty() && messages[i].steps.isEmpty() && messages[i].attachments.isEmpty()) messages.removeAt(i)
        busy = false
        listener.onBusy(false)
    }

    private fun describe(e: RemoteError): String =
        if (e.kind == "rate_limit" && e.retryAfter > 0) "${e.message} Try again in ${e.retryAfter.toInt()} seconds."
        else e.message ?: "something went wrong"

    private fun run(replyId: Long, history: List<Pair<String, String>>) {
        val speaking = config.speak()
        val sentences = SentenceStream()
        val shown = StringBuilder()
        val steps = ArrayList<String>()
        val effort = config.effort()
        Effort.active = Effort.norm(effort)
        val asked = history.lastOrNull { it.first == "user" }?.second ?: ""
        val lookup = if ("search_web" in agent.toolNames() && Persona.needsLookup(asked)) Persona.LOOKUP_NOTE else ""
        val system = Persona.system(config.userName(), written = true) + config.memoryBlock() + Persona.toolNote(agent.toolNames()) + lookup + Effort.directive(effort) + ResponseLength.directive(config.lengthSetting())
        ReplyLimit.tokens = ResponseLength.tokens(config.lengthSetting())
        val reviewing = Effort.reviews(effort)
        val seen = ArrayList<Source>()
        val chain = ArrayList<Step>()
        var via = ""
        var viaId = -1
        val events = AgentEvents(
            onToken = { piece ->
                shown.append(piece)
                val now = shown.toString()
                ui { update(replyId) { it.copy(text = now) } }
                if (speaking && !reviewing) for (s in sentences.feed(piece)) speech.speak(s)
            },
            onReset = { // a tool call followed text: what was shown is dropped, and so is what was not yet spoken
                shown.setLength(0)
                sentences.reset()
                speech.stop()
                ui { update(replyId) { it.copy(text = "") } }
            },
            onTool = { name, ok ->
                steps.add(if (ok) name else "$name (failed)")
                val copy = ArrayList(steps)
                val made = takeImages()
                ui { update(replyId) { it.copy(steps = copy, attachments = it.attachments + made) } }
            },
        )
        events.onStep = { name, args, ok -> chain.add(Step(name, args.toString(), ok)) }
        events.onVia = { how, id -> via = how; viaId = id }
        events.onSource = { src ->
            if (src !in seen) {
                seen.add(src)
                val copy = ArrayList(seen)
                ui { update(replyId) { it.copy(sources = copy) } }
            }
        }
        try {
            var reply = agent.run(config.model(), system, history, events) { cancel.get() }
            if (reviewing && reply.length >= REVIEW_MIN && !cancel.get()) {
                ui { listener.onStatus("Checking the answer…") }
                reply = agent.review(config.model(), system, history, reply, events) { cancel.get() }
                ui { listener.onStatus("") }
            }
            if (speaking && reviewing) {
                sentences.reset()
                sentences.feed(reply)
                for (s in sentences.finish()) speech.speak(s)
            } else if (speaking) {
                val written = shown.toString()
                if (written.isEmpty()) { // an answer that never streamed
                    sentences.reset()
                    sentences.feed(reply)
                } else if (reply.startsWith(written) && reply.length > written.length) {
                    sentences.feed(reply.substring(written.length))
                }
                for (s in sentences.finish()) speech.speak(s)
            }
            val answered = config.answeredBy()
            val doneChain = ArrayList(chain)
            val how = if (via.isNotEmpty()) via else if (doneChain.isNotEmpty()) "model" else ""
            val howId = viaId
            ui {
                update(replyId) { it.copy(text = reply, chain = doneChain, via = how, viaId = howId, model = answered) }
                listener.onTiming(clock() - started)
                finish(replyId)
            }
        } catch (e: Cancelled) {
            ui { finish(replyId) }
        } catch (e: RemoteError) {
            if (cancel.get()) { ui { finish(replyId) }; return }
            val message = describe(e)
            ui {
                listener.onStatus(message)
                finish(replyId)
            }
        } catch (e: Exception) {
            if (cancel.get()) { ui { finish(replyId) }; return }
            val message = "something went wrong: ${e.message ?: e.javaClass.simpleName}"
            ui {
                listener.onStatus(message)
                finish(replyId)
            }
        }
    }

    companion object {
        const val MAX_HISTORY = 20
        const val REVIEW_MIN = 80
        const val WAKE_NOTE = "(I just woke you up by voice. Your opening line to me follows.)"

        /** The spoken opening line as the first turns of the conversation: a note that the person woke Faze, then what Faze said. The newest turns are kept when there are too many. */
        fun withOpening(opening: String?, history: List<Pair<String, String>>, max: Int): List<Pair<String, String>> {
            if (opening.isNullOrBlank()) return history.takeLast(max)
            return listOf(Pair("user", WAKE_NOTE), Pair("assistant", opening)) + history.takeLast(max - 2)
        }
    }
}

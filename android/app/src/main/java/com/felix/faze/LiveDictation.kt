package com.felix.faze

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/** One word of the live draft and the moment it first appeared, so it can fade from blue to grey as it ages. */
data class DraftWord(val text: String, val born: Long)

object DraftWords {
    /** New draft text in, same-position words keep their birth time so only changed or new words glow again. */
    fun update(old: List<DraftWord>, text: String, now: Long): List<DraftWord> =
        text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.mapIndexed { i, w ->
            val before = old.getOrNull(i)
            if (before != null && before.text == w) before else DraftWord(w, now)
        }

    /** 0 = freshly spoken (full blue), 1 = settled (dim grey). */
    fun fade(age: Long, settleMs: Long = 3000): Float = (age.toFloat() / settleMs).coerceIn(0f, 1f)
}

/** Picks between Android's live text and Whisper's full-audio text when both exist. */
object DictationMerge {
    private fun norm(s: String) = s.lowercase().replace(Regex("[^\\p{L}\\p{N} ]"), "").replace(Regex("\\s+"), " ").trim()

    /**
     * Whisper wins by default: it hears the whole clip with context and adds punctuation. Android's words are kept only when
     * Android was very sure (androidConf) and Whisper was not (avg log-probability below -1), either of which may be unknown (null).
     */
    fun choose(android: String, androidConf: Float?, whisper: String, whisperLogprob: Double?): String {
        val a = android.trim(); val w = whisper.trim()
        if (w.isEmpty()) return a
        if (a.isEmpty()) return w
        if (norm(a) == norm(w)) return w
        if (androidConf != null && whisperLogprob != null && androidConf >= 0.92f && whisperLogprob < -1.0) return a
        return w
    }
}

object DictationEngine {
    const val BOTH = "both"
    const val ANDROID = "android"
    const val GROQ = "groq"

    /** Which engines to run, given the setting, whether Android has a recogniser and whether Groq has a key. */
    fun plan(setting: String, androidAvailable: Boolean, groqKey: Boolean): Pair<Boolean, Boolean> {
        val wantAndroid = setting != GROQ && androidAvailable
        val wantGroq = setting != ANDROID && groqKey
        if (wantAndroid || wantGroq) return Pair(wantAndroid, wantGroq)
        // the chosen engine is missing: use whatever works
        return Pair(androidAvailable, groqKey)
    }
}

/**
 * Android's speech recogniser run continuously for live dictation: partial words stream out while you talk, and it listens again
 * after every pause. Main thread only.
 */
class LiveDictation(
    private val context: Context,
    private val onText: (String) -> Unit,
    private val onLevel: (Float) -> Unit,
    private val onFailed: (String) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private val quiet = BeepGuard(context)
    private var recognizer: SpeechRecognizer? = null
    @Volatile private var running = false
    private val done = ArrayList<String>()
    private var partial = ""
    private val confidences = ArrayList<Float>()

    fun isRunning() = running

    /** Everything heard so far. */
    fun text(): String = (done + partial).filter { it.isNotBlank() }.joinToString(" ")

    /** Average of the confidence Android reported for finished phrases, or null when it reported none. */
    fun confidence(): Float? = if (confidences.isEmpty()) null else confidences.average().toFloat()

    fun start(): String? {
        if (running) return null
        if (!SpeechRecognizer.isRecognitionAvailable(context)) return "this phone has no speech recognition service"
        running = true
        done.clear(); partial = ""; confidences.clear()
        main.post { begin() }
        return null
    }

    fun stop() {
        running = false
        main.removeCallbacksAndMessages(null)
        quiet.hush(700) // the stop beep
        try { recognizer?.cancel(); recognizer?.destroy() } catch (e: Exception) { /* already gone */ }
        recognizer = null
        onLevel(0f)
    }

    private fun begin() {
        if (!running) return
        try {
            val r = recognizer ?: SpeechRecognizer.createSpeechRecognizer(context).also { it.setRecognitionListener(listener); recognizer = it }
            quiet.hush(1000) // the start beep
            r.startListening(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
                    .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2500L),
            )
        } catch (e: Exception) {
            running = false
            onFailed("live dictation could not start: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    private fun again(ms: Long) { if (running) main.postDelayed({ begin() }, ms) }

    private fun push() = onText(text())

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) { onLevel(((rmsdB + 2f) / 12f).coerceIn(0f, 1f)) }
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(eventType: Int, params: Bundle?) {}

        override fun onPartialResults(partialResults: Bundle?) {
            partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty().trim()
            push()
        }

        override fun onError(error: Int) {
            if (!ListenRetry.again(error)) { running = false; onFailed(ListenRetry.message(error) ?: "live dictation stopped"); return }
            if (partial.isNotEmpty()) { done.add(partial); partial = "" } // keep what was heard before the error
            again(ListenRetry.delayMs(error))
        }

        override fun onResults(results: Bundle?) {
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty().trim()
            results?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)?.firstOrNull()?.let { if (it >= 0f) confidences.add(it) }
            if (text.isNotEmpty()) done.add(text) else if (partial.isNotEmpty()) done.add(partial)
            partial = ""
            push()
            again(100)
        }
    }
}

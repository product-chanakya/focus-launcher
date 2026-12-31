package app.focushome.voice

import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.util.concurrent.Executors

/**
 * Offline speech to text with tinyasr. tinyasr's objects are not thread safe, so every
 * native call runs on one thread of our own, which also gets pinned to the fast cores.
 */
object Asr {
    private val thread: ExecutorCoroutineDispatcher =
        Executors.newSingleThreadExecutor { Thread(it, "focus-asr") }.asCoroutineDispatcher()
    private var models = 0L

    suspend fun load(asr: File, vad: File) = withContext(thread) {
        if (models == 0L) models = AsrNative.load(asr.absolutePath, vad.absolutePath)
    }

    val loaded: Boolean get() = models != 0L

    /** One utterance. Feed it audio with [Session.push], then call [Session.finish]. */
    suspend fun session(lang: String = "en"): Session = withContext(thread) {
        check(models != 0L) { "Voice model not loaded" }
        Session(AsrNative.sessionNew(models, lang))
    }

    class Session internal constructor(private var handle: Long) {
        val transcript = Transcript()

        /** Mono 16 kHz audio between -1 and 1. */
        suspend fun push(pcm: FloatArray, n: Int = pcm.size): Transcript = withContext(thread) {
            if (handle != 0L) transcript.apply(AsrNative.push(handle, pcm, n))
            transcript
        }

        suspend fun finish(): Transcript = withContext(thread) {
            if (handle != 0L) {
                transcript.apply(AsrNative.finish(handle))
                AsrNative.sessionFree(handle)
                handle = 0L
            }
            transcript.finished = true
            transcript
        }
    }

    /** Whole clip at once; used by tests. */
    suspend fun transcribe(pcm: FloatArray, lang: String = "en"): String {
        val s = session(lang)
        var i = 0
        while (i < pcm.size) {
            val n = minOf(1600, pcm.size - i)
            s.push(pcm.copyOfRange(i, i + n))
            i += n
        }
        return s.finish().text
    }
}

/** Builds the text so far from tinyasr's JSON events. */
class Transcript {
    private val committed = mutableListOf<Word>()
    private var open = listOf<Word>()
    private var tail = listOf<Word>()

    /** Highest chance seen that the speaker has finished the sentence. */
    var endChance = 0.0
        private set
    var finished = false
        internal set

    data class Word(val text: String, val join: Boolean)

    fun apply(json: String) {
        val events = try { JSONArray(json) } catch (e: Exception) { return }
        for (i in 0 until events.length()) {
            val e = events.optJSONObject(i) ?: continue
            when (e.optString("type")) {
                "commit" -> committed += words(e.optJSONArray("words"))
                "partial" -> {
                    open = words(e.optJSONArray("open"))
                    tail = words(e.optJSONArray("tail"))
                }
                // Only an end-of-sentence guess after some speech counts.
                "eou" -> if (hasSpeech) endChance = maxOf(endChance, e.optDouble("p", 0.0))
            }
        }
    }

    private fun words(a: JSONArray?): List<Word> {
        if (a == null) return emptyList()
        return (0 until a.length()).mapNotNull { i ->
            val w = a.optJSONObject(i) ?: return@mapNotNull null
            Word(w.optString("text"), w.optBoolean("join", false))
        }
    }

    /** Everything heard so far, still-changing words included. */
    val text: String get() = join(committed + open + tail)

    val hasSpeech: Boolean get() = text.isNotBlank()

    private fun join(ws: List<Word>): String {
        val sb = StringBuilder()
        for (w in ws) {
            if (sb.isNotEmpty() && !w.join) sb.append(' ')
            sb.append(w.text)
        }
        return sb.toString().replace("...", "").trim()
    }
}

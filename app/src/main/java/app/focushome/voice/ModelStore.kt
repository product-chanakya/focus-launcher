package app.focushome.voice

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

/**
 * The English speech model (about 35 MB) is downloaded once on first use, not shipped in the app.
 * Files come from tinyasr's repo at a fixed commit and are checked against their SHA-256.
 */
object ModelStore {
    private const val BASE =
        "https://raw.githubusercontent.com/dkaraush/tinyasr/c2e03f26442ab2e4b9e14c3919a85eede2f86d84/models/"

    data class Part(val gz: String, val file: String, val sha256: String, val bytes: Long)

    val asr = Part("en-ru-uk.tzf.gz", "en.tzf", "5215d4e6c90b9c119f1267862d83833ba5b6ea9c28c5df4ebefe4265e26f2f53", 33_400_935)
    val vad = Part("silero_vad.onnx.gz", "vad.onnx", "4f4fd094f7d05a852d037c5c190c91fd2c0b87047f4f788da63ad7322e7fbc13", 1_936_861)
    private val parts = listOf(vad, asr)
    val totalBytes = parts.sumOf { it.bytes }

    fun dir(ctx: Context) = File(ctx.filesDir, "voice")
    fun file(ctx: Context, p: Part) = File(dir(ctx), p.file)
    fun ready(ctx: Context) = parts.all { file(ctx, it).length() > 0 }

    /** Downloads what is missing. [progress] gets 0 to 1. Throws on a network or checksum error. */
    suspend fun download(ctx: Context, progress: (Float) -> Unit = {}) = withContext(Dispatchers.IO) {
        dir(ctx).mkdirs()
        var done = 0L
        for (p in parts) {
            val target = file(ctx, p)
            if (target.length() > 0) { done += p.bytes; progress(done.toFloat() / totalBytes); continue }
            val tmp = File(dir(ctx), p.file + ".part")
            val conn = URL(BASE + p.gz).openConnection() as HttpURLConnection
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            try {
                if (conn.responseCode != 200) error("Download failed (${conn.responseCode})")
                val digest = MessageDigest.getInstance("SHA-256")
                val start = done
                val counted = Counting(conn.inputStream) { n -> progress((start + n).toFloat() / totalBytes) }
                GZIPInputStream(DigestInputStream(counted, digest), 64 * 1024).use { input ->
                    tmp.outputStream().use { input.copyTo(it, 64 * 1024) }
                }
                val hex = digest.digest().joinToString("") { "%02x".format(it) }
                if (hex != p.sha256) { tmp.delete(); error("Downloaded model did not match its checksum") }
                if (!tmp.renameTo(target)) error("Could not save the model")
                done += p.bytes
                progress(done.toFloat() / totalBytes)
            } finally {
                conn.disconnect()
                tmp.delete()
            }
        }
    }

    fun delete(ctx: Context) { dir(ctx).deleteRecursively() }

    private class Counting(input: InputStream, val onCount: (Long) -> Unit) : FilterInputStream(input) {
        private var n = 0L
        private var last = 0L
        override fun read(): Int = super.read().also { if (it >= 0) bump(1) }
        override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it > 0) bump(it.toLong()) }
        private fun bump(k: Long) {
            n += k
            if (n - last > 256 * 1024) { last = n; onCount(n) }
        }
    }
}

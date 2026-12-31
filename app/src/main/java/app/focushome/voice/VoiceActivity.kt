package app.focushome.voice

import android.Manifest
import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import app.focushome.BuildConfig
import app.focushome.FocusApp
import app.focushome.data.AppInfo
import app.focushome.data.Assistants
import app.focushome.ui.FocusTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Listens for one command, offline, and does it. Opens from the Voice button on the home screen,
 * and from the assistant button once Focus Home is the default digital assistant.
 * Anything no rule understands is offered to Gemini, Claude or another assistant.
 */
class VoiceActivity : ComponentActivity() {

    sealed class State {
        data object Starting : State()
        data class NeedModel(val progress: Float?, val error: String?) : State()
        data object NeedMic : State()
        data class Listening(val text: String) : State()
        data class Working(val heard: String) : State()
        data class Result(val heard: String, val message: String, val failed: Boolean) : State()
        data class HandOff(val heard: String, val assistants: List<AppInfo>) : State()
    }

    private var state by mutableStateOf<State>(State.Starting)
    private var listenJob: Job? = null
    @Volatile private var stopNow = false
    private var pendingHeard: String? = null

    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) begin() else state = State.NeedMic
    }

    private val commandPermissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        pendingHeard?.let { act(it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            FocusTheme {
                VoiceSheet(
                    state = state,
                    onDownload = { download() },
                    onAllowMic = { micPermission.launch(Manifest.permission.RECORD_AUDIO) },
                    onStop = { stopNow = true },
                    onRetry = { begin() },
                    onAsk = { pkg, heard -> ask(pkg, heard) },
                    onSearch = { heard -> run(Command.Search(heard), heard) },
                    onOtherAssistant = { pkg -> Assistants.open(this, pkg); finish() },
                    onDismiss = { finish() },
                )
            }
        }
        begin()
    }

    override fun onStop() {
        super.onStop()
        // Stop the microphone if we're no longer on screen.
        stopNow = true
    }

    private fun testWav(): File? {
        if (!BuildConfig.DEBUG) return null
        return intent.getStringExtra(EXTRA_TEST_WAV)?.let { File(it) }?.takeIf { it.exists() }
    }

    private fun begin() {
        listenJob?.cancel()
        stopNow = false
        if (!ModelStore.ready(this)) { state = State.NeedModel(null, null); return }
        val wav = testWav()
        if (wav == null && ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            micPermission.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        listenJob = lifecycleScope.launch {
            state = State.Listening("")
            try {
                if (!Asr.loaded) {
                    state = State.Starting
                    Asr.load(ModelStore.file(this@VoiceActivity, ModelStore.asr), ModelStore.file(this@VoiceActivity, ModelStore.vad))
                }
                val heard = listen(wav)
                act(heard)
            } catch (e: Exception) {
                state = State.Result("", e.message ?: "Voice stopped working", failed = true)
            }
        }
    }

    private fun download() {
        lifecycleScope.launch {
            state = State.NeedModel(0f, null)
            try {
                ModelStore.download(this@VoiceActivity) { p -> runOnUiThread { state = State.NeedModel(p, null) } }
                begin()
            } catch (e: Exception) {
                state = State.NeedModel(null, e.message ?: "Download failed")
            }
        }
    }

    private suspend fun listen(wav: File?): String {
        val session = Asr.session("en")
        val source: AudioSource = if (wav != null) WavSource(wav) else MicSource()
        var samples = 0L
        try {
            source.start()
            val buf = FloatArray(CHUNK)
            state = State.Listening("")
            while (!stopNow) {
                val n = withContext(Dispatchers.IO) { source.read(buf) }
                if (n <= 0) break
                samples += n
                val t = session.push(buf, n)
                state = State.Listening(t.text)
                val seconds = samples / RATE.toDouble()
                if (t.hasSpeech && t.endChance > 0.5) break
                if (seconds > MAX_SECONDS) break
                if (!t.hasSpeech && seconds > SILENT_SECONDS) break
            }
        } finally {
            source.close()
        }
        val text = session.finish().text
        return text
    }

    private fun act(heard: String) {
        if (heard.isBlank()) {
            state = State.Result("", "I didn't catch that.", failed = true)
            return
        }
        run(Commands.parse(heard), heard)
    }

    private fun run(cmd: Command, heard: String) {
        lifecycleScope.launch {
            state = State.Working(heard)
            when (val out = CommandRunner.run(this@VoiceActivity, cmd)) {
                is Outcome.Done -> {
                    state = State.Result(heard, out.message, failed = false)
                    delay(1_200)
                    finish()
                }
                is Outcome.Failed -> state = State.Result(heard, out.message, failed = true)
                is Outcome.NeedsPermission -> {
                    pendingHeard = heard
                    commandPermissions.launch(out.permissions.toTypedArray())
                }
                is Outcome.HandOff -> {
                    val app = application as FocusApp
                    val chosen = app.prefs.settings.first().assistants
                    state = State.HandOff(out.heard, Assistants.choices(this@VoiceActivity, chosen))
                }
            }
        }
    }

    /** Sends what was heard to the assistant as text, and copies it in case the app ignores it. */
    private fun ask(pkg: String, heard: String) {
        getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Voice", heard))
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, heard)
            .setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            if (send.resolveActivity(packageManager) != null) startActivity(send) else Assistants.open(this, pkg)
        } catch (e: Exception) {
            Assistants.open(this, pkg)
        }
        finish()
    }

    private interface AudioSource {
        fun start()
        fun read(buf: FloatArray): Int
        fun close()
    }

    @SuppressLint("MissingPermission") // Checked in begin().
    private class MicSource : AudioSource {
        private val rec: AudioRecord
        init {
            val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT)
            rec = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT,
                maxOf(min, CHUNK * 4 * 4),
            )
            check(rec.state == AudioRecord.STATE_INITIALIZED) { "Could not open the microphone" }
        }
        override fun start() = rec.startRecording()
        override fun read(buf: FloatArray): Int = rec.read(buf, 0, buf.size, AudioRecord.READ_BLOCKING)
        override fun close() {
            try { rec.stop() } catch (e: Exception) { }
            rec.release()
        }
    }

    /** A 16 kHz mono 16-bit WAV file, for tests on the emulator, which has no real microphone. */
    private class WavSource(file: File) : AudioSource {
        private val raf = RandomAccessFile(file, "r").also { it.seek(44) }
        override fun start() {}
        override fun read(buf: FloatArray): Int {
            val bytes = ByteArray(buf.size * 2)
            val got = raf.read(bytes)
            if (got <= 0) return -1
            val sb = ByteBuffer.wrap(bytes, 0, got).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            val n = sb.remaining()
            for (i in 0 until n) buf[i] = sb.get(i) / 32768f
            return n
        }
        override fun close() = raf.close()
    }

    companion object {
        const val EXTRA_TEST_WAV = "test_wav"
        const val RATE = 16_000
        const val CHUNK = 1_600 // 100 ms
        const val MAX_SECONDS = 8.0
        const val SILENT_SECONDS = 5.0
    }
}

@Composable
fun VoiceSheet(
    state: VoiceActivity.State,
    onDownload: () -> Unit,
    onAllowMic: () -> Unit,
    onStop: () -> Unit,
    onRetry: () -> Unit,
    onAsk: (String, String) -> Unit,
    onSearch: (String) -> Unit,
    onOtherAssistant: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    BackHandler { onDismiss() }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)).clickable { onDismiss() },
        contentAlignment = Alignment.BottomCenter,
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth().clickable(enabled = false) {},
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(Modifier.navigationBarsPadding().padding(24.dp)) {
                when (state) {
                    is VoiceActivity.State.Starting -> {
                        Text("Getting ready…", style = MaterialTheme.typography.titleLarge)
                    }
                    is VoiceActivity.State.NeedModel -> {
                        Text("Set up voice", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Voice needs a one-time 35 MB download of the English speech model. After that it works offline, and nothing you say leaves the phone.",
                            color = muted,
                        )
                        Spacer(Modifier.height(12.dp))
                        if (state.progress != null) {
                            LinearProgressIndicator(progress = { state.progress }, modifier = Modifier.fillMaxWidth())
                            Spacer(Modifier.height(6.dp))
                            Text("Downloading ${(state.progress * 100).toInt()}%", color = muted)
                        } else {
                            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                            Button(onClick = onDownload) { Text(if (state.error != null) "Try again" else "Download") }
                        }
                    }
                    is VoiceActivity.State.NeedMic -> {
                        Text("Voice needs the microphone", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = onAllowMic) { Text("Allow microphone") }
                    }
                    is VoiceActivity.State.Listening -> {
                        Text("Listening…", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            state.text.ifBlank { "Try \"open WhatsApp\", \"call Mom\" or \"set a timer for 10 minutes\"" },
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (state.text.isBlank()) muted else MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(12.dp))
                        OutlinedButton(onClick = onStop) { Text("Done") }
                    }
                    is VoiceActivity.State.Working -> {
                        Text(state.heard, style = MaterialTheme.typography.titleLarge)
                    }
                    is VoiceActivity.State.Result -> {
                        if (state.heard.isNotBlank()) Text("\"${state.heard}\"", color = muted)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            state.message,
                            style = MaterialTheme.typography.titleLarge,
                            color = if (state.failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                        )
                        if (state.failed) {
                            Spacer(Modifier.height(12.dp))
                            Button(onClick = onRetry) { Text("Try again") }
                        }
                    }
                    is VoiceActivity.State.HandOff -> {
                        Text("\"${state.heard}\"", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(4.dp))
                        Text("That isn't a phone command I know. Where should it go?", color = muted)
                        Spacer(Modifier.height(8.dp))
                        state.assistants.forEach { a ->
                            TextButton(onClick = { onAsk(a.pkg, state.heard) }) { Text("Ask ${a.label}") }
                        }
                        TextButton(onClick = { onSearch(state.heard) }) { Text("Search the web") }
                        state.assistants.firstOrNull()?.let { a ->
                            TextButton(onClick = { onOtherAssistant(a.pkg) }) { Text("Open ${a.label}'s voice mode") }
                        }
                        TextButton(onClick = onRetry) { Text("Try again") }
                    }
                }
            }
        }
    }
}

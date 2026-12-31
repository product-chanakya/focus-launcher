package app.focushome

import android.content.Intent
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.focushome.voice.Asr
import app.focushome.voice.ModelStore
import app.focushome.voice.Transcript
import app.focushome.voice.VoiceActivity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Speech clips in androidTest/assets/voice were made with espeak-ng, so they sound robotic. */
@RunWith(AndroidJUnit4::class)
class VoiceTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext

    companion object {
        @BeforeClass @JvmStatic fun downloadModel() = runBlocking {
            val ctx = InstrumentationRegistry.getInstrumentation().targetContext
            ModelStore.download(ctx)
            assertTrue(ModelStore.ready(ctx))
            Asr.load(ModelStore.file(ctx, ModelStore.asr), ModelStore.file(ctx, ModelStore.vad))
        }
    }

    private fun clip(name: String): File {
        val out = File(ctx.cacheDir, name)
        InstrumentationRegistry.getInstrumentation().context.assets.open("voice/$name").use { i ->
            out.outputStream().use { i.copyTo(it) }
        }
        return out
    }

    private fun pcm(f: File): FloatArray {
        val b = f.readBytes()
        val sb = ByteBuffer.wrap(b, 44, b.size - 44).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        return FloatArray(sb.remaining()) { sb.get(it) / 32768f }
    }

    private fun waitText(text: String, timeout: Long = 30_000) =
        rule.waitUntil(timeout) { rule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    @Test fun transcriptJoinsWords() {
        val t = Transcript()
        t.apply("""[{"type":"commit","words":[{"text":"Open","start":0.1,"end":0.4},{"text":"settings.","start":0.4,"end":0.9}]}]""")
        t.apply("""[{"type":"partial","open":[{"text":"now","start":1,"end":1.2}],"tail":[]}]""")
        assertEquals("Open settings. now", t.text)
        t.apply("""[{"type":"eou","at":1.5,"p":0.8}]""")
        assertTrue(t.endChance > 0.5)
    }

    @Test fun recognisesSpeechOffline() = runBlocking {
        val text = Asr.transcribe(pcm(clip("open_settings.wav")))
        assertTrue("Heard: $text", text.lowercase().contains("settings"))
        val torch = Asr.transcribe(pcm(clip("torch_on.wav")))
        assertTrue("Heard: $torch", torch.lowercase().contains("torch"))
    }

    @Test fun voiceOpensSettings() {
        Shell.run("input keyevent KEYCODE_HOME")
        val intent = Intent(ctx, VoiceActivity::class.java)
            .putExtra(VoiceActivity.EXTRA_TEST_WAV, clip("open_settings.wav").absolutePath)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(intent)
        val ok = Shell.waitFor(45_000) { resumed("com.android.settings") }
        Shell.run("input keyevent KEYCODE_HOME")
        assertTrue("Settings did not open from the voice command", ok)
    }

    private fun resumed(part: String) = Shell.run("dumpsys activity activities").lines().any {
        (it.contains("ResumedActivity") || it.contains("mResumedActivity")) && it.contains(part)
    }

    @Test fun voiceShowsScreenTime() {
        Shell.run("input keyevent KEYCODE_HOME")
        Thread.sleep(1_000)
        val intent = Intent(ctx, VoiceActivity::class.java)
            .putExtra(VoiceActivity.EXTRA_TEST_WAV, clip("screen_time.wav").absolutePath)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(intent)
        // Insights is a screen of Focus Home itself, so the voice sheet hands over to MainActivity.
        val ok = Shell.waitFor(45_000) { resumed("app.focushome/.MainActivity") && !resumed("VoiceActivity") }
        Shell.run("input keyevent KEYCODE_HOME")
        assertTrue("Insights did not open from the voice command", ok)
    }

    @Test fun unknownQuestionIsHandedOff() {
        val intent = Intent(ctx, VoiceActivity::class.java)
            .putExtra(VoiceActivity.EXTRA_TEST_WAV, clip("weather.wav").absolutePath)
        ActivityScenario.launch<VoiceActivity>(intent).use {
            waitText("Search the web", 45_000)
            waitText("isn't a phone command")
        }
    }
}

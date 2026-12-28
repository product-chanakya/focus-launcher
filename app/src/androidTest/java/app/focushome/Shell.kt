package app.focushome

import androidx.test.platform.app.InstrumentationRegistry
import app.focushome.data.FocusSettings
import kotlinx.coroutines.runBlocking

object Shell {
    /** Runs a shell command as the shell user and returns its output. */
    fun run(cmd: String): String {
        val pfd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(cmd)
        return android.os.ParcelFileDescriptor.AutoCloseInputStream(pfd).bufferedReader().use { it.readText() }
    }

    val app: FocusApp
        get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as FocusApp

    fun resetSettings(change: (FocusSettings) -> FocusSettings = { it }) = runBlocking {
        app.prefs.update { change(FocusSettings()) }
    }

    /** Polls until [check] is true or [timeoutMs] passes. */
    fun waitFor(timeoutMs: Long = 10_000, check: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            if (check()) return true
            Thread.sleep(250)
        }
        return check()
    }
}

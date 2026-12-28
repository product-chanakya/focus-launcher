package app.focushome.assist

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import app.focushome.FocusApp
import app.focushome.data.Assistants
import app.focushome.data.FocusSettings
import app.focushome.ui.AssistPicker
import app.focushome.ui.FocusTheme

/**
 * Opens when Focus Home is the default digital assistant and you long-press power
 * (or the home button, depending on the phone). Lets you pick which assistant to open.
 */
class AssistPickerActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as FocusApp
        setContent {
            val settings: FocusSettings? by app.prefs.settings.collectAsState(initial = null)
            FocusTheme {
                val s = settings ?: return@FocusTheme
                val choices = remember(s.assistants) { Assistants.choices(this, s.assistants) }
                AssistPicker(
                    choices = choices,
                    onPick = { choice ->
                        Assistants.open(this, choice.pkg)
                        finish()
                    },
                    onDismiss = { finish() },
                )
            }
        }
    }
}

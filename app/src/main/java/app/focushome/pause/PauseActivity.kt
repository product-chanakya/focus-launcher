package app.focushome.pause

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.focushome.FocusApp
import app.focushome.data.Apps
import app.focushome.data.FocusSettings
import app.focushome.data.PauseRow
import app.focushome.data.Usage
import app.focushome.ui.FocusTheme
import app.focushome.ui.PauseScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** 5 seconds normally, 15 once the app is past its daily limit. */
object PauseRules {
    fun isOver(usedMinutes: Int, limitMinutes: Int) = usedMinutes >= limitMinutes
    fun waitSeconds(usedMinutes: Int, limitMinutes: Int) = if (isOver(usedMinutes, limitMinutes)) 15 else 5
}

/** Shown before a watched app opens: 5 seconds normally, 15 once it is past its daily limit. */
class PauseActivity : ComponentActivity() {
    companion object {
        const val EXTRA_PKG = "pkg"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pkg = intent.getStringExtra(EXTRA_PKG)
        if (pkg == null) {
            finish()
            return
        }
        val app = application as FocusApp
        val label = Apps.label(this, pkg)
        val todayKey = LocalDate.now().toString()

        setContent {
            val settings: FocusSettings? by app.prefs.settings.collectAsState(initial = null)
            var used by remember { mutableIntStateOf(-1) }
            LaunchedEffect(pkg) {
                used = withContext(Dispatchers.IO) {
                    Usage.forDay(this@PauseActivity, LocalDate.now(), Apps.homePackages(this@PauseActivity))
                        .minutesFor(pkg)
                }
            }
            FocusTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val s = settings
                    if (s == null || used < 0) {
                        Box(Modifier.fillMaxSize())
                    } else {
                        val limit = s.watched[pkg] ?: 30
                        val over = PauseRules.isOver(used, limit)
                        PauseScreen(
                            label = label,
                            usedMinutes = used,
                            limitMinutes = limit,
                            focus = if (s.focusDate == todayKey) s.focusLine else "",
                            waitSeconds = PauseRules.waitSeconds(used, limit),
                            onOpen = {
                                log(app, pkg, opened = true, over = over)
                                Apps.open(this@PauseActivity, pkg)
                                finish()
                            },
                            onLeave = {
                                log(app, pkg, opened = false, over = over)
                                finish()
                            },
                        )
                    }
                }
            }
        }
    }

    private fun log(app: FocusApp, pkg: String, opened: Boolean, over: Boolean) {
        app.appScope.launch {
            app.db.dao().logPause(PauseRow(ts = System.currentTimeMillis(), pkg = pkg, opened = opened, overLimit = over))
        }
    }
}

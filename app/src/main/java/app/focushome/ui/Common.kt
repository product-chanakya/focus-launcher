package app.focushome.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.focushome.data.Apps
import app.focushome.pause.PauseActivity

@Composable
fun FocusTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            background = Color.Black,
            surface = Color(0xFF121212),
            primary = Color(0xFF8AB4F8),
            onBackground = Color(0xFFECECEC),
            onSurface = Color(0xFFECECEC),
        ),
        content = content,
    )
}

/** 75 becomes "1h 15m", 40 becomes "40m". */
fun fmt(minutes: Int): String = when {
    minutes >= 60 && minutes % 60 == 0 -> "${minutes / 60}h"
    minutes >= 60 -> "${minutes / 60}h ${minutes % 60}m"
    else -> "${minutes}m"
}

object Launch {
    /** Watched apps go through the pause screen; everything else opens straight away. */
    fun open(ctx: Context, pkg: String, watched: Map<String, Int>) {
        if (pkg in watched) {
            ctx.startActivity(
                Intent(ctx, PauseActivity::class.java)
                    .putExtra(PauseActivity.EXTRA_PKG, pkg)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        } else {
            Apps.open(ctx, pkg)
        }
    }
}

@Composable
fun Step(title: String, done: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (done) "✓" else "○",
            Modifier.width(28.dp),
            color = if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        if (!done) TextButton(onClick = onClick) { Text("Open") }
    }
}

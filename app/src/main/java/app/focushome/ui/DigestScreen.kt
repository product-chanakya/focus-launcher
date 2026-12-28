package app.focushome.ui

import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.focushome.MainViewModel
import app.focushome.data.Apps
import app.focushome.data.HeldIntents
import app.focushome.data.HeldRow

@Composable
fun DigestScreen(vm: MainViewModel) {
    val ctx = LocalContext.current
    val held by vm.held.collectAsState()
    val apps by vm.apps.collectAsState()
    val labelOf = remember(apps) { apps.associate { it.pkg to it.label } }
    val groups = remember(held) { held.groupBy { it.pkg }.entries.sortedByDescending { it.value.size } }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Held notifications", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            if (held.isNotEmpty()) TextButton(onClick = { vm.markDigestRead() }) { Text("Mark all read") }
        }
        if (held.isEmpty()) {
            Text("Nothing waiting.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LazyColumn(Modifier.weight(1f)) {
            groups.forEach { (pkg, rows) ->
                item(key = "header_$pkg") {
                    Text(
                        "${labelOf[pkg] ?: pkg} (${rows.size})",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
                    )
                }
                items(rows, key = { it.notifKey }) { row ->
                    Column(Modifier.fillMaxWidth().clickable { openHeld(ctx, row) }.padding(vertical = 8.dp)) {
                        if (row.title.isNotBlank()) Text(row.title, style = MaterialTheme.typography.bodyLarge)
                        if (row.text.isNotBlank()) {
                            Text(row.text, maxLines = 3, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

/** Opens what the notification would have opened, or the app if that is no longer known. */
private fun openHeld(ctx: Context, row: HeldRow) {
    val intent = HeldIntents.get(row.notifKey)
    if (intent != null) {
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                val options = ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                intent.send(ctx, 0, null, null, null, null, options.toBundle())
            } else {
                intent.send()
            }
            return
        } catch (e: PendingIntent.CanceledException) {
            // The app withdrew it; open the app instead.
        }
    }
    Apps.open(ctx, row.pkg)
}

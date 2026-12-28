package app.focushome.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.focushome.MainViewModel
import app.focushome.data.AppInfo
import app.focushome.data.FocusSettings

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DrawerScreen(vm: MainViewModel) {
    val ctx = LocalContext.current
    val apps by vm.apps.collectAsState()
    val s by vm.settings.collectAsState()
    val today by vm.today.collectAsState()
    var query by remember { mutableStateOf("") }
    val shown = remember(apps, query) {
        if (query.isBlank()) apps else apps.filter { it.label.contains(query.trim(), ignoreCase = true) }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(16.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Search apps") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        LazyColumn(Modifier.weight(1f)) {
            items(shown, key = { it.pkg }) { app ->
                var menu by remember { mutableStateOf(false) }
                Box {
                    Row(
                        Modifier.fillMaxWidth()
                            .combinedClickable(
                                onClick = { Launch.open(ctx, app.pkg, s.watched) },
                                onLongClick = { menu = true },
                            )
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(app.label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        val tags = buildList {
                            val m = today.minutesFor(app.pkg)
                            if (m > 0) add(fmt(m))
                            s.watched[app.pkg]?.let { add("limit ${fmt(it)}") }
                            if (app.pkg in s.vipApps) add("VIP")
                        }
                        if (tags.isNotEmpty()) {
                            Text(tags.joinToString(" · "), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    AppMenu(
                        expanded = menu,
                        app = app,
                        s = s,
                        onDismiss = { menu = false },
                        onChange = { change -> menu = false; vm.update(change) },
                        onPinFull = {
                            menu = false
                            Toast.makeText(ctx, "Home holds 6 apps. Unpin one first.", Toast.LENGTH_SHORT).show()
                        },
                        onInfo = {
                            menu = false
                            ctx.startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.pkg}"))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun AppMenu(
    expanded: Boolean,
    app: AppInfo,
    s: FocusSettings,
    onDismiss: () -> Unit,
    onChange: ((FocusSettings) -> FocusSettings) -> Unit,
    onPinFull: () -> Unit,
    onInfo: () -> Unit,
) {
    val pkg = app.pkg
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        if (pkg in s.pinned) {
            DropdownMenuItem(text = { Text("Unpin from home") }, onClick = { onChange { it.copy(pinned = it.pinned - pkg) } })
        } else {
            DropdownMenuItem(
                text = { Text("Pin to home") },
                onClick = { if (s.pinned.size >= 6) onPinFull() else onChange { it.copy(pinned = it.pinned + pkg) } },
            )
        }

        listOf(15, 30, 60).forEach { limit ->
            if (s.watched[pkg] != limit) {
                DropdownMenuItem(
                    text = { Text("Pause first, limit ${fmt(limit)} a day") },
                    onClick = { onChange { it.copy(watched = it.watched + (pkg to limit)) } },
                )
            }
        }
        if (pkg in s.watched) {
            DropdownMenuItem(text = { Text("Stop pausing this app") }, onClick = { onChange { it.copy(watched = it.watched - pkg) } })
        }

        if (pkg in s.vipApps) {
            DropdownMenuItem(text = { Text("Hold its notifications") }, onClick = { onChange { it.copy(vipApps = it.vipApps - pkg) } })
        } else {
            DropdownMenuItem(text = { Text("Always let its notifications through") }, onClick = { onChange { it.copy(vipApps = it.vipApps + pkg) } })
        }

        if (pkg in s.assistants) {
            DropdownMenuItem(text = { Text("Remove from assistant picker") }, onClick = { onChange { it.copy(assistants = it.assistants - pkg) } })
        } else {
            DropdownMenuItem(text = { Text("Add to assistant picker") }, onClick = { onChange { it.copy(assistants = it.assistants + pkg) } })
        }

        DropdownMenuItem(text = { Text("App info") }, onClick = onInfo)
    }
}

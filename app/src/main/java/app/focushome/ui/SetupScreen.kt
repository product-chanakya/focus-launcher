package app.focushome.ui

import android.Manifest
import android.app.role.RoleManager
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.focushome.MainViewModel
import app.focushome.data.Usage
import app.focushome.voice.ModelStore
import app.focushome.voice.VoiceActivity
import kotlin.math.roundToInt

@Composable
fun SetupScreen(vm: MainViewModel) {
    val ctx = LocalContext.current
    val s by vm.settings.collectAsState()
    val access by vm.access.collectAsState()
    val afterSettings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { vm.refresh() }
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.refresh() }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        item { Text("Setup", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 16.dp)) }

        item {
            Step("Make Focus Home your home app", access.home) {
                val roles = ctx.getSystemService(RoleManager::class.java)
                if (roles != null && roles.isRoleAvailable(RoleManager.ROLE_HOME)) {
                    afterSettings.launch(roles.createRequestRoleIntent(RoleManager.ROLE_HOME))
                } else {
                    afterSettings.launch(Intent(Settings.ACTION_HOME_SETTINGS))
                }
            }
        }
        item { Step("Allow usage access", access.usage) { afterSettings.launch(Usage.accessIntent()) } }
        item {
            Step("Allow notification access", access.listener) {
                afterSettings.launch(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
        }
        if (Build.VERSION.SDK_INT >= 33) {
            item {
                Step("Allow Focus Home to post digests", access.notifications) {
                    askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }
        item {
            Column {
                Step("Stop OxygenOS from closing Focus Home", access.battery) {
                    afterSettings.launch(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                }
                Text(
                    "Pick Focus Home and set it to Don't optimise. Also open its App info, then Battery, and allow background activity. Without this, digests can arrive late.",
                    style = MaterialTheme.typography.bodySmall,
                    color = muted,
                )
            }
        }

        item { HorizontalDivider(Modifier.padding(vertical = 12.dp)) }

        item {
            var budget by remember(s.budgetMinutes) { mutableFloatStateOf(s.budgetMinutes.toFloat()) }
            Column {
                Text("Daily phone budget: ${fmt(budget.roundToInt())}", style = MaterialTheme.typography.titleMedium)
                Slider(
                    value = budget,
                    onValueChange = { budget = it },
                    valueRange = 30f..480f,
                    steps = 29,
                    onValueChangeFinished = {
                        val minutes = (budget / 15f).roundToInt() * 15
                        vm.update { it.copy(budgetMinutes = minutes) }
                    },
                )
                Text(
                    "A fair start is your current daily average minus 20%. Insights shows the average.",
                    style = MaterialTheme.typography.bodySmall,
                    color = muted,
                )
            }
        }

        item { HorizontalDivider(Modifier.padding(vertical = 12.dp)) }

        item {
            Column {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Hold notifications for digests", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "VIP people and apps, calls, alarms and one-time codes still come through.",
                        style = MaterialTheme.typography.bodySmall,
                        color = muted,
                    )
                }
                Switch(checked = s.screening, onCheckedChange = { on -> vm.update { it.copy(screening = on) } })
            }
            if (s.screening && !access.listener) {
                Text("Notification access is off, so nothing is held yet.", color = MaterialTheme.colorScheme.error)
            }
            }
        }
        item {
            var people by remember(s.vipPeople) { mutableStateOf(s.vipPeople.joinToString(", ")) }
            Column {
                OutlinedTextField(
                    value = people,
                    onValueChange = { people = it },
                    label = { Text("VIP people, as their names show in notifications") },
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(onClick = {
                    val names = people.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
                    vm.update { it.copy(vipPeople = names) }
                    Toast.makeText(ctx, "Saved ${names.size} VIP people", Toast.LENGTH_SHORT).show()
                }) { Text("Save VIP people") }
            }
        }
        item {
            var times by remember(s.digestTimes) {
                mutableStateOf(s.digestTimes.joinToString(", ") { "%02d:%02d".format(it / 60, it % 60) })
            }
            Column {
                OutlinedTextField(
                    value = times,
                    onValueChange = { times = it },
                    label = { Text("Digest times, 24-hour, like 13:00, 19:00") },
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(onClick = {
                    val parsed = parseTimes(times)
                    if (parsed.isEmpty()) {
                        Toast.makeText(ctx, "Use times like 13:00, 19:00", Toast.LENGTH_SHORT).show()
                    } else {
                        vm.setDigestTimes(parsed)
                        Toast.makeText(ctx, "Digest times saved", Toast.LENGTH_SHORT).show()
                    }
                }) { Text("Save digest times") }
            }
        }

        item { HorizontalDivider(Modifier.padding(vertical = 12.dp)) }

        item {
            Column {
                Text("Assistant picker", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Set Focus Home as the default digital assistant, then long-press power to choose Gemini, Claude or Instinct. Add Instinct or any other app from All apps with a long-press. Your phone may then stop opening Claude's voice mode directly.",
                    style = MaterialTheme.typography.bodySmall,
                    color = muted,
                )
                TextButton(onClick = {
                    afterSettings.launch(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
                }) { Text("Open default apps") }
            }
        }

        item { HorizontalDivider(Modifier.padding(vertical = 12.dp)) }

        item {
            val voiceReady = remember { ModelStore.ready(ctx) }
            Column {
                Text("Voice commands", style = MaterialTheme.typography.titleMedium)
                Text(
                    if (voiceReady) "Ready. Tap Voice on the home screen, or press your assistant button once Focus Home is the default assistant. Works offline."
                    else "Needs a one-time 35 MB download of the English speech model. After that it works offline, and nothing you say leaves the phone.",
                    style = MaterialTheme.typography.bodySmall,
                    color = muted,
                )
                TextButton(onClick = {
                    ctx.startActivity(Intent(ctx, VoiceActivity::class.java))
                }) { Text(if (voiceReady) "Try voice" else "Set up voice") }
            }
        }

        item {
            Text(
                "Pin, pause and VIP settings for single apps live in All apps: long-press the app.",
                style = MaterialTheme.typography.bodySmall,
                color = muted,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

/** "13:00, 7:30" becomes [450, 780]. Anything that isn't a valid time is skipped. */
fun parseTimes(text: String): List<Int> =
    text.split(",").mapNotNull { part ->
        val bits = part.trim().split(":")
        val h = bits.getOrNull(0)?.toIntOrNull()
        val m = bits.getOrNull(1)?.toIntOrNull()
        if (bits.size == 2 && h != null && m != null && h in 0..23 && m in 0..59) h * 60 + m else null
    }.distinct().sorted()

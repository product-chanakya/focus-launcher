package app.focushome.ui

import android.content.Intent
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.focushome.voice.VoiceActivity
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.focushome.MainViewModel
import app.focushome.data.Usage
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

@Composable
fun HomeScreen(vm: MainViewModel, onOpen: (String) -> Unit) {
    val ctx = LocalContext.current
    val s by vm.settings.collectAsState()
    val today by vm.today.collectAsState()
    val held by vm.held.collectAsState()
    val access by vm.access.collectAsState()
    val apps by vm.apps.collectAsState()
    val labelOf = remember(apps) { apps.associate { it.pkg to it.label } }
    val todayKey = LocalDate.now().toString()

    // A launcher has nowhere to go back to.
    BackHandler(enabled = true) {}

    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 16.dp),
    ) {
        Clock()
        Spacer(Modifier.height(20.dp))

        FocusCard(
            focus = if (s.focusDate == todayKey) s.focusLine else "",
            onSet = { line -> vm.update { it.copy(focusLine = line, focusDate = todayKey) } },
        )
        Spacer(Modifier.height(20.dp))

        if (!access.usage) {
            Text("Allow usage access so I can show where your time goes.", style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = { ctx.startActivity(Usage.accessIntent()) }) { Text("Allow usage access") }
        } else {
            BudgetBar(used = today.totalMinutes, budget = s.budgetMinutes)
            Spacer(Modifier.height(12.dp))
            today.apps.filter { it.pkg in labelOf }.take(3).forEach { app ->
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                    Text(labelOf[app.pkg] ?: app.pkg, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(fmt(app.minutes), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        if (s.screening && held.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = { onOpen("digest") }) { Text("${held.size} notifications waiting") }
        }

        Spacer(Modifier.weight(1f))

        s.pinned.forEach { pkg ->
            val label = labelOf[pkg] ?: return@forEach
            val limit = s.watched[pkg]
            val used = today.minutesFor(pkg)
            Row(
                Modifier.fillMaxWidth().clickable { Launch.open(ctx, pkg, s.watched) }.padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                if (limit != null) {
                    Text(
                        "${fmt(used)} / ${fmt(limit)}",
                        color = if (used >= limit) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (s.pinned.isEmpty()) {
            Text(
                "Long-press any app in All apps to pin it here.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { onOpen("drawer") }) { Text("All apps") }
            TextButton(onClick = { onOpen("insights") }) { Text("Insights") }
            TextButton(onClick = { onOpen("setup") }) { Text("Setup") }
            TextButton(onClick = {
                ctx.startActivity(Intent(ctx, VoiceActivity::class.java))
            }) { Text("Voice") }
        }
    }
}

@Composable
private fun Clock() {
    val ctx = LocalContext.current
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            delay(60_000L - System.currentTimeMillis() % 60_000L)
        }
    }
    val timePattern = if (DateFormat.is24HourFormat(ctx)) "HH:mm" else "h:mm a"
    Text(now.format(DateTimeFormatter.ofPattern(timePattern)), style = MaterialTheme.typography.displayMedium)
    Text(
        now.format(DateTimeFormatter.ofPattern("EEEE, d MMMM")),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FocusCard(focus: String, onSet: (String) -> Unit) {
    var editing by remember(focus) { mutableStateOf(focus.isEmpty()) }
    var text by remember(focus) { mutableStateOf(focus) }
    // Shown straight away, before the save comes back, so the line never flashes empty.
    var shown by remember(focus) { mutableStateOf(focus) }
    val submit: () -> Unit = {
        if (text.isNotBlank()) {
            shown = text.trim()
            onSet(shown)
            editing = false
        }
    }
    if (editing) {
        Text("What's your one focus today?", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
        )
        TextButton(onClick = { submit() }) { Text("Set focus") }
    } else {
        Text("Focus today", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Text(
            shown,
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.combinedClickable(onClick = {}, onLongClick = { editing = true }),
        )
    }
}

@Composable
private fun BudgetBar(used: Int, budget: Int) {
    val over = used > budget
    val color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    Text(
        "${fmt(used)} of ${fmt(budget)} today",
        style = MaterialTheme.typography.titleMedium,
        color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onBackground,
    )
    Spacer(Modifier.height(6.dp))
    LinearProgressIndicator(
        progress = { (used.toFloat() / budget.coerceAtLeast(1)).coerceIn(0f, 1f) },
        modifier = Modifier.fillMaxWidth().height(6.dp),
        color = color,
        drawStopIndicator = {},
    )
    if (over) {
        Text("${fmt(used - budget)} over budget", style = MaterialTheme.typography.bodySmall, color = color)
    }
}

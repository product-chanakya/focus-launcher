package app.focushome.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.focushome.MainViewModel
import java.time.format.DateTimeFormatter

@Composable
fun InsightsScreen(vm: MainViewModel) {
    val today by vm.today.collectAsState()
    val week by vm.week.collectAsState()
    val s by vm.settings.collectAsState()
    val apps by vm.apps.collectAsState()
    val pauses by vm.pausesToday.collectAsState()
    val turnedBack by vm.turnedBackToday.collectAsState()
    val labelOf = remember(apps) { apps.associate { it.pkg to it.label } }
    val dayFormat = remember { DateTimeFormatter.ofPattern("EEE d") }

    LaunchedEffect(Unit) { vm.refreshWeek() }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item {
            Column(Modifier.padding(top = 16.dp)) {
                Text("Today", style = MaterialTheme.typography.headlineSmall)
                Text("${fmt(today.totalMinutes)} on your phone, ${today.unlocks} unlocks")
                Text(
                    "The pause screen showed $pauses times and you turned back $turnedBack times",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item { HourChart(today.minutesByHour) }
        item {
            Text("Top apps today", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
        }
        items(today.apps.filter { it.pkg in labelOf }.take(10), key = { it.pkg }) { app ->
            Row(Modifier.fillMaxWidth()) {
                Text(labelOf[app.pkg] ?: app.pkg, Modifier.weight(1f))
                Text("${fmt(app.minutes)} · ${app.opens} ${if (app.opens == 1) "open" else "opens"}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            Text("Last 7 days", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
        }
        items(week, key = { it.date.toString() }) { day ->
            val over = day.totalMinutes > s.budgetMinutes
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(day.date.format(dayFormat), Modifier.width(64.dp))
                LinearProgressIndicator(
                    progress = { (day.totalMinutes.toFloat() / s.budgetMinutes.coerceAtLeast(1)).coerceIn(0f, 1f) },
                    modifier = Modifier.weight(1f).height(6.dp),
                    color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    drawStopIndicator = {},
                )
                Text(fmt(day.totalMinutes), Modifier.width(72.dp).padding(start = 8.dp))
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun HourChart(minutes: List<Int>) {
    val max = (minutes.maxOrNull() ?: 0).coerceAtLeast(1)
    val color = MaterialTheme.colorScheme.primary
    Column(Modifier.padding(top = 12.dp)) {
        Row(
            Modifier.fillMaxWidth().height(80.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            minutes.forEach { m ->
                Box(
                    Modifier.weight(1f)
                        .fillMaxHeight((m.toFloat() / max).coerceAtLeast(0.02f))
                        .background(color),
                )
            }
        }
        Row(Modifier.fillMaxWidth()) {
            Text("12 AM", style = MaterialTheme.typography.labelSmall)
            Spacer(Modifier.weight(1f))
            Text("12 PM", style = MaterialTheme.typography.labelSmall)
            Spacer(Modifier.weight(1f))
            Text("11 PM", style = MaterialTheme.typography.labelSmall)
        }
    }
}

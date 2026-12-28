package app.focushome.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.focushome.data.AppInfo
import kotlinx.coroutines.delay

@Composable
fun PauseScreen(
    label: String,
    usedMinutes: Int,
    limitMinutes: Int,
    focus: String,
    waitSeconds: Int,
    onOpen: () -> Unit,
    onLeave: () -> Unit,
) {
    var left by remember { mutableIntStateOf(waitSeconds) }
    LaunchedEffect(Unit) {
        while (left > 0) {
            delay(1_000L)
            left--
        }
    }
    BackHandler { onLeave() }
    val over = usedMinutes >= limitMinutes

    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Take a breath", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(16.dp))
        Text("You're about to open $label.", style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        Text(
            if (over) "You've used ${fmt(usedMinutes)} today, past your ${fmt(limitMinutes)} limit."
            else "${fmt(usedMinutes)} of your ${fmt(limitMinutes)} used today.",
            color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (focus.isNotBlank()) {
            Spacer(Modifier.height(24.dp))
            Text("Your focus today", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            Text(focus, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(40.dp))
        Button(onClick = onLeave, modifier = Modifier.fillMaxWidth()) { Text("Not now") }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onOpen, enabled = left == 0, modifier = Modifier.fillMaxWidth()) {
            Text(if (left > 0) "Open in $left" else "Open $label")
        }
    }
}

@Composable
fun AssistPicker(choices: List<AppInfo>, onPick: (AppInfo) -> Unit, onDismiss: () -> Unit) {
    BackHandler { onDismiss() }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)).clickable { onDismiss() },
        contentAlignment = Alignment.BottomCenter,
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth().clickable(enabled = false) {},
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(Modifier.navigationBarsPadding().padding(24.dp)) {
                Text("Which assistant?", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(12.dp))
                if (choices.isEmpty()) {
                    Text(
                        "None set up yet. In Focus Home, long-press an app in All apps and pick Add to assistant picker.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                choices.forEach { choice ->
                    Text(
                        choice.label,
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.fillMaxWidth().clickable { onPick(choice) }.padding(vertical = 14.dp),
                    )
                }
            }
        }
    }
}

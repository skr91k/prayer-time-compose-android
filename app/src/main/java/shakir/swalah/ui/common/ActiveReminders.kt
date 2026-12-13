package shakir.swalah.ui.common

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import shakir.swalah.alarm.AlarmService
import shakir.swalah.alarm.Notifications
import shakir.swalah.reminder.ReminderStore
import shakir.swalah.ui.RingingActivity

/**
 * Blinking strip while a reminder is ringing or snoozed, so it can be found again after its
 * notification was swiped away. Hidden when there is nothing. Every tap opens the full-screen
 * Snooze / Dismiss page. With [onOpenReminders] null (on the Reminders page itself) each snoozed
 * reminder gets its own strip instead of one "N reminders snoozed" summary.
 */
@Composable
fun ActiveReminders(
    resumeTick: Int,
    horizontalPadding: Dp,
    verticalPadding: Dp = 5.dp,
    onOpenReminders: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val ringingState by AlarmService.ringing.collectAsStateWithLifecycle()
    val ringing = ringingState?.takeIf { !it.preview }
    val version by ReminderStore.version.collectAsStateWithLifecycle()
    // Re-check every 30 s so a snooze that ran out disappears.
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); tick++ } }
    val snoozed = remember(version, resumeTick, tick, ringing) {
        val now = System.currentTimeMillis()
        ReminderStore.all(context)
            .filter { it.enabled && it.snoozedUntil > now && it.id != ringing?.id }
            .sortedBy { it.snoozedUntil }
    }

    if (ringing != null) {
        val name = ringing.label.ifBlank { "Reminder" }
        ActiveStrip(
            icon = "🔔",
            text = "$name is ringing - tap for " + if (ringing.snoozable) "snooze / dismiss" else "stop",
            color = MaterialTheme.colorScheme.primaryContainer,
            padding = horizontalPadding, vPadding = verticalPadding,
        ) { context.startActivity(RingingActivity.intent(context)) }
    }
    if (snoozed.size >= 2 && onOpenReminders != null) {
        ActiveStrip(
            icon = "⏰",
            text = "${snoozed.size} reminders snoozed (next ${Notifications.formatTime(context, snoozed.first().snoozedUntil)}) - tap to see",
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            padding = horizontalPadding, vPadding = verticalPadding,
            onClick = onOpenReminders,
        )
    } else {
        for (r in snoozed) {
            ActiveStrip(
                icon = "⏰",
                text = "${r.label.ifBlank { "Reminder" }} snoozed until ${Notifications.formatTime(context, r.snoozedUntil)} - tap for snooze / dismiss",
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                padding = horizontalPadding, vPadding = verticalPadding,
            ) { context.startActivity(RingingActivity.dismissIntent(context, r.id)) }
        }
    }
}

@Composable
private fun ActiveStrip(icon: String, text: String, color: Color, padding: Dp, vPadding: Dp, onClick: () -> Unit) {
    // Slow blink so an alarm still going on is hard to miss.
    val blink by rememberInfiniteTransition(label = "blink").animateFloat(
        initialValue = 1f,
        targetValue = 0.35f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "blinkAlpha",
    )
    Surface(
        onClick = onClick,
        color = color,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = padding, vertical = vPadding)
            .graphicsLayer { alpha = blink },
    ) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(icon, fontSize = 16.sp)
            Spacer(Modifier.width(8.dp))
            Text(text, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

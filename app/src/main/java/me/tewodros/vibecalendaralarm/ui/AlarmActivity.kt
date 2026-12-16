package me.tewodros.vibecalendaralarm.ui

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Snooze
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.tewodros.vibecalendaralarm.alarm.ActiveAlarm
import me.tewodros.vibecalendaralarm.alarm.AlarmEngine
import me.tewodros.vibecalendaralarm.alarm.AlarmStore
import me.tewodros.vibecalendaralarm.alarm.MINUTE_MS
import me.tewodros.vibecalendaralarm.ui.theme.AppTheme

/**
 * Full-screen ringing screen. It only displays [AlarmStore.active] and writes user decisions back
 * to the store; the sound belongs to the alarm service. Every button acts on the store directly, so
 * Dismiss always works, and the screen closes itself (and leaves Recents) once nothing is left.
 */
class AlarmActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The alarm screen is always dark, so always use light system bar icons.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        showOverLockScreen()

        // Back sends the alarm to the background instead of losing it; it keeps ringing and the
        // notification (or Recents) brings this screen back.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                moveTaskToBack(true)
            }
        })

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                AlarmStore.active.collect { if (it.isEmpty()) finishAndRemoveTask() }
            }
        }

        setContent {
            AppTheme(darkTheme = true) {
                val alarms by AlarmStore.active.collectAsStateWithLifecycle()
                AlarmScreen(
                    alarms = alarms,
                    onDismiss = { AlarmStore.silence(); AlarmStore.dismiss(it.key) },
                    onSnooze = { alarm, minutes ->
                        AlarmStore.silence()
                        AlarmStore.snooze(alarm.key, System.currentTimeMillis() + minutes * MINUTE_MS)
                        AlarmEngine.requestSync(this)
                    },
                    onDismissAll = { AlarmStore.dismissAll() },
                    onSnoozeTapped = { AlarmStore.silence() },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        isVisible = true
    }

    override fun onPause() {
        isVisible = false
        super.onPause()
    }

    private fun showOverLockScreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON,
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    companion object {
        /** Whether the alarm screen is in front, so the notification need not pop up over it. */
        @Volatile
        var isVisible = false
            private set
    }
}

private val SNOOZE_OPTIONS = listOf(1, 5, 10, 15, 30, 60, 120)

@Composable
private fun AlarmScreen(
    alarms: List<ActiveAlarm>,
    onDismiss: (ActiveAlarm) -> Unit,
    onSnooze: (ActiveAlarm, Int) -> Unit,
    onDismissAll: () -> Unit,
    onSnoozeTapped: () -> Unit,
) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1_000)
        }
    }
    var snoozing by remember { mutableStateOf<ActiveAlarm?>(null) }

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding(),
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
            Column(
                Modifier.fillMaxWidth().padding(top = 32.dp, bottom = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    Icons.Filled.Alarm,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(40.dp),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    Format.time(now),
                    fontSize = 56.sp,
                    fontWeight = FontWeight.Light,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    if (alarms.size == 1) "Reminder" else "${alarms.size} reminders",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(alarms, key = { it.key }) { alarm ->
                    AlarmCard(
                        alarm = alarm,
                        now = now,
                        onDismiss = { onDismiss(alarm) },
                        onSnooze = {
                            onSnoozeTapped()
                            snoozing = alarm
                        },
                    )
                }
            }

            if (alarms.size > 1) {
                OutlinedButton(
                    onClick = onDismissAll,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp).height(56.dp),
                ) { Text("Dismiss all") }
            } else {
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    snoozing?.let { alarm ->
        AlertDialog(
            onDismissRequest = { snoozing = null },
            title = { Text("Snooze for") },
            text = {
                Column {
                    SNOOZE_OPTIONS.forEach { minutes ->
                        TextButton(
                            onClick = {
                                snoozing = null
                                onSnooze(alarm, minutes)
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(Format.duration(minutes.toLong()), Modifier.fillMaxWidth(), textAlign = TextAlign.Start)
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { snoozing = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun AlarmCard(alarm: ActiveAlarm, now: Long, onDismiss: () -> Unit, onSnooze: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(12.dp)
                        .background(Color(alarm.color or 0xFF000000.toInt()), CircleShape),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    alarm.calendarName,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                alarm.title,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                if (alarm.allDay) "${Format.day(alarm.begin)} · All day" else Format.timeRange(alarm.begin, alarm.end, false),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (!alarm.allDay) {
                Text(
                    Format.relative(alarm.begin, now),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            alarm.location?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FilledTonalButton(onClick = onSnooze, modifier = Modifier.weight(1f).height(56.dp)) {
                    Icon(Icons.Filled.Snooze, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Snooze")
                }
                Button(onClick = onDismiss, modifier = Modifier.weight(1f).height(56.dp)) {
                    Icon(Icons.Filled.Check, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Dismiss")
                }
            }
        }
    }
}

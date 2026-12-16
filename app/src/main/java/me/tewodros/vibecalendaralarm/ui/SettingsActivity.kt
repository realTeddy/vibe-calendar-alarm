package me.tewodros.vibecalendaralarm.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.tewodros.vibecalendaralarm.BuildConfig
import me.tewodros.vibecalendaralarm.alarm.AlarmEngine
import me.tewodros.vibecalendaralarm.data.CalendarInfo
import me.tewodros.vibecalendaralarm.data.CalendarRepository
import me.tewodros.vibecalendaralarm.data.Settings
import me.tewodros.vibecalendaralarm.ui.theme.AppTheme

class SettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { AppTheme { SettingsScreen(onBack = ::finish) } }
    }
}

private val SILENCE_OPTIONS = listOf(1, 2, 5, 10, 15, 30, 0)
private val SNOOZE_OPTIONS = listOf(1, 5, 10, 15, 30)
private val EXTRA_OPTIONS = listOf(0, 1, 2, 3, 5, 10, 15, 20, 30)

private fun extraLabel(minutes: Int) = if (minutes == 0) "When the event starts" else "$minutes min before"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val settings = remember { Settings(context) }

    var useCalendarReminders by remember { mutableStateOf(settings.useCalendarReminders) }
    var extraEnabled by remember { mutableStateOf(settings.extraReminderEnabled) }
    var extraMinutes by remember { mutableStateOf(settings.extraReminderMinutes) }
    var allDay by remember { mutableStateOf(settings.includeAllDayEvents) }
    var vibrate by remember { mutableStateOf(settings.vibrate) }
    var gradual by remember { mutableStateOf(settings.gradualVolume) }
    var silenceAfter by remember { mutableStateOf(settings.silenceAfterMinutes) }
    var snoozeLength by remember { mutableStateOf(settings.defaultSnoozeMinutes) }
    var sound by remember { mutableStateOf(settings.alarmSound) }

    var dialog by remember { mutableStateOf<String?>(null) }

    /** Reminder rules changed: re-plan, without ringing reminders whose time already passed. */
    fun rulesChanged() = AlarmEngine.requestSync(context, skipPastReminders = true)

    val ringtoneLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uri: Uri? = if (Build.VERSION.SDK_INT >= 33) {
                result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            }
            val default = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            settings.alarmSound = when (uri) {
                null -> ""
                default -> null
                else -> uri.toString()
            }
            sound = settings.alarmSound
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
        ) {
            Section("Which reminders ring")
            SwitchRow(
                title = "Event reminders",
                summary = "Ring for every reminder set on the event in your calendar app",
                checked = useCalendarReminders,
            ) {
                useCalendarReminders = it
                settings.useCalendarReminders = it
                rulesChanged()
            }
            SwitchRow(
                title = "Extra reminder",
                summary = if (extraMinutes == 0) {
                    "Also ring when every event starts"
                } else {
                    "Also ring $extraMinutes min before every event"
                },
                checked = extraEnabled,
            ) {
                extraEnabled = it
                settings.extraReminderEnabled = it
                rulesChanged()
            }
            if (extraEnabled) {
                ClickRow("Extra reminder time", extraLabel(extraMinutes)) { dialog = "extra" }
            }
            SwitchRow(
                title = "All-day events",
                summary = "Ring for event reminders on all-day events",
                checked = allDay,
            ) {
                allDay = it
                settings.includeAllDayEvents = it
                rulesChanged()
            }
            ClickRow("Calendars", "Choose which calendars can ring") { dialog = "calendars" }

            Section("Alarm")
            ClickRow("Sound", soundName(context, sound)) {
                val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
                    .putExtra(
                        RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                        when (sound) {
                            null -> RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                            "" -> null
                            else -> Uri.parse(sound)
                        },
                    )
                try {
                    ringtoneLauncher.launch(intent)
                } catch (_: Exception) {
                    Toast.makeText(context, "No sound picker available", Toast.LENGTH_SHORT).show()
                }
            }
            SwitchRow("Vibrate", null, vibrate) {
                vibrate = it
                settings.vibrate = it
            }
            SwitchRow("Gradually increase volume", "Fade in over 30 seconds", gradual) {
                gradual = it
                settings.gradualVolume = it
            }
            ClickRow(
                "Stop ringing after",
                if (silenceAfter == 0) "Never" else "$silenceAfter min — the reminder stays until you dismiss it",
            ) { dialog = "silence" }
            ClickRow("Notification snooze length", "$snoozeLength min") { dialog = "snooze" }

            Section("Troubleshooting")
            ClickRow("Test alarm", "Rings a sample reminder in 10 seconds. Lock the phone to try the lock screen.") {
                AlarmEngine.scheduleTestAlarm(context, 10_000)
                Toast.makeText(context, "Test alarm in 10 seconds", Toast.LENGTH_SHORT).show()
            }
            ClickRow("Version", BuildConfig.VERSION_NAME) {}
        }
    }

    when (dialog) {
        "extra" -> ChoiceDialog(
            title = "Extra reminder time",
            options = EXTRA_OPTIONS,
            label = ::extraLabel,
            selected = extraMinutes,
            onPick = {
                extraMinutes = it
                settings.extraReminderMinutes = it
                dialog = null
                rulesChanged()
            },
            onCancel = { dialog = null },
        )
        "calendars" -> CalendarsDialog(settings, onDone = {
            dialog = null
            rulesChanged()
        })
        "silence" -> ChoiceDialog(
            title = "Stop ringing after",
            options = SILENCE_OPTIONS,
            label = { if (it == 0) "Never" else "$it min" },
            selected = silenceAfter,
            onPick = {
                silenceAfter = it
                settings.silenceAfterMinutes = it
                dialog = null
            },
            onCancel = { dialog = null },
        )
        "snooze" -> ChoiceDialog(
            title = "Notification snooze length",
            options = SNOOZE_OPTIONS,
            label = { "$it min" },
            selected = snoozeLength,
            onPick = {
                snoozeLength = it
                settings.defaultSnoozeMinutes = it
                dialog = null
            },
            onCancel = { dialog = null },
        )
    }
}

private fun soundName(context: Context, sound: String?): String = when (sound) {
    null -> "Default alarm sound"
    "" -> "Silent"
    else -> try {
        RingtoneManager.getRingtone(context, Uri.parse(sound))?.getTitle(context) ?: "Custom"
    } catch (_: Exception) {
        "Custom"
    }
}

@Composable
private fun Section(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 8.dp),
    )
}

@Composable
private fun SwitchRow(title: String, summary: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            summary?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.width(16.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun ClickRow(title: String, summary: String?, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 12.dp),
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        summary?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun <T> ChoiceDialog(
    title: String,
    options: List<T>,
    label: (T) -> String,
    selected: T,
    onPick: (T) -> Unit,
    onCancel: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title) },
        text = {
            Column {
                options.forEach { option ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onPick(option) }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = option == selected, onClick = { onPick(option) })
                        Text(label(option))
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancel") } },
    )
}

@Composable
private fun CalendarsDialog(settings: Settings, onDone: () -> Unit) {
    val context = LocalContext.current
    var calendars by remember { mutableStateOf<List<CalendarInfo>?>(null) }
    var selected by remember { mutableStateOf<Set<Long>>(emptySet()) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        val list = withContext(Dispatchers.IO) { CalendarRepository(context).calendars() }
        calendars = list
        selected = settings.selectedCalendarIds ?: list.filter { it.visible }.map { it.id }.toSet()
    }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Calendars") },
        text = {
            val list = calendars
            when {
                list == null -> Text("Loading…")
                list.isEmpty() -> Text("No calendars found. Is calendar access allowed?")
                else -> LazyColumn {
                    items(list, key = { it.id }) { calendar ->
                        val checked = calendar.id in selected
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { selected = if (checked) selected - calendar.id else selected + calendar.id },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { selected = if (it) selected + calendar.id else selected - calendar.id },
                            )
                            Column {
                                Text(calendar.name, style = MaterialTheme.typography.bodyLarge)
                                if (calendar.accountName.isNotBlank() && calendar.accountName != calendar.name) {
                                    Text(
                                        calendar.accountName,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = calendars != null,
                onClick = {
                    settings.selectedCalendarIds = selected
                    onDone()
                },
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancel") } },
    )
}

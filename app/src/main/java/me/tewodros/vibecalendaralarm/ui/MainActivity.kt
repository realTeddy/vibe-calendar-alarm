package me.tewodros.vibecalendaralarm.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.CalendarContract
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import me.tewodros.vibecalendaralarm.alarm.ActiveAlarm
import me.tewodros.vibecalendaralarm.alarm.AlarmStore
import me.tewodros.vibecalendaralarm.data.CalendarRepository
import me.tewodros.vibecalendaralarm.data.Settings
import me.tewodros.vibecalendaralarm.ui.theme.AppTheme
import me.tewodros.vibecalendaralarm.util.Permissions

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { AppTheme { MainScreen() } }
    }
}

private enum class SetupItem(val required: Boolean) {
    CALENDAR(true), NOTIFICATIONS(true), EXACT_ALARMS(true), FULL_SCREEN(true), BATTERY(false), OVERLAY(false)
}

private fun missingSetup(context: Context, hidden: Set<String>): List<SetupItem> = buildList {
    if (!Permissions.calendar(context)) add(SetupItem.CALENDAR)
    if (!Permissions.notifications(context)) add(SetupItem.NOTIFICATIONS)
    if (!Permissions.exactAlarms(context)) add(SetupItem.EXACT_ALARMS)
    if (!Permissions.fullScreen(context)) add(SetupItem.FULL_SCREEN)
    if (!Permissions.batteryUnrestricted(context)) add(SetupItem.BATTERY)
    if (!Permissions.canDrawOverlays(context)) add(SetupItem.OVERLAY)
}.filter { it.required || it.name !in hidden }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainScreen(viewModel: MainViewModel = viewModel()) {
    val context = LocalContext.current
    val activity = context as Activity
    val settings = remember { Settings(context) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val activeAlarms by AlarmStore.active.collectAsStateWithLifecycle()

    // Re-evaluated whenever the screen comes back, e.g. from a system settings page.
    var resumeCount by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        resumeCount++
        viewModel.refresh()
    }
    var hiddenVersion by remember { mutableIntStateOf(0) }
    val setup = remember(resumeCount, hiddenVersion) { missingSetup(context, settings.hiddenSetupItems) }

    val calendarLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        resumeCount++
        viewModel.refresh()
    }
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        resumeCount++
    }

    fun requestRuntime(permission: String, alreadyAsked: Boolean, markAsked: () -> Unit, launch: () -> Unit) {
        // After "Don't allow" twice, Android stops showing the prompt; send the user to settings.
        if (alreadyAsked && !ActivityCompat.shouldShowRequestPermissionRationale(activity, permission)) {
            Permissions.open(context, Permissions.appDetails(context))
        } else {
            markAsked()
            launch()
        }
    }

    fun fix(item: SetupItem) {
        when (item) {
            SetupItem.CALENDAR -> requestRuntime(
                Manifest.permission.READ_CALENDAR,
                settings.calendarPermissionRequested,
                { settings.calendarPermissionRequested = true },
            ) { calendarLauncher.launch(Manifest.permission.READ_CALENDAR) }
            SetupItem.NOTIFICATIONS ->
                if (Build.VERSION.SDK_INT >= 33 &&
                    !Permissions.granted(context, Manifest.permission.POST_NOTIFICATIONS)
                ) {
                    requestRuntime(
                        Manifest.permission.POST_NOTIFICATIONS,
                        settings.notificationPermissionRequested,
                        { settings.notificationPermissionRequested = true },
                    ) { notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
                } else {
                    Permissions.open(context, Permissions.notificationSettings(context))
                }
            SetupItem.EXACT_ALARMS -> Permissions.open(context, Permissions.exactAlarmSettings(context))
            SetupItem.FULL_SCREEN -> Permissions.open(context, Permissions.fullScreenSettings(context))
            SetupItem.BATTERY -> Permissions.open(context, Permissions.batterySettings(context))
            SetupItem.OVERLAY -> Permissions.open(context, Permissions.overlaySettings(context))
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Vibe Calendar Alarm") },
                actions = {
                    IconButton(onClick = { openCalendarApp(context) }) {
                        Icon(Icons.Filled.CalendarMonth, contentDescription = "Open calendar")
                    }
                    IconButton(onClick = { context.startActivity(Intent(context, SettingsActivity::class.java)) }) {
                        Icon(Icons.Filled.Settings, contentDescription = "Settings")
                    }
                },
            )
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = state.loading,
            onRefresh = { viewModel.refresh() },
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                if (activeAlarms.isNotEmpty()) {
                    item(key = "active") { ActiveAlarmsCard(activeAlarms) }
                }
                items(setup, key = { "setup-${it.name}" }) { item ->
                    SetupCard(
                        item = item,
                        onFix = { fix(item) },
                        onHide = {
                            settings.hiddenSetupItems = settings.hiddenSetupItems + item.name
                            hiddenVersion++
                        },
                    )
                }
                if (Permissions.calendar(context)) {
                    item(key = "status") { NextAlarmCard(state.nextAlarm, state.error) }
                    if (!state.loading && state.events.isEmpty() && state.error == null) {
                        item(key = "empty") {
                            Text(
                                "No events in the next two weeks.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                    var lastDay: String? = null
                    state.events.forEach { event ->
                        val day = Format.day(event.occurrence.begin)
                        if (day != lastDay) {
                            lastDay = day
                            item(key = "day-$day") {
                                Text(
                                    day,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(top = 8.dp, start = 4.dp),
                                )
                            }
                        }
                        item(key = event.occurrence.key) {
                            EventCard(event) { openEvent(context, event) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveAlarmsCard(alarms: List<ActiveAlarm>) {
    val context = LocalContext.current
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth().clickable {
            context.startActivity(
                Intent(context, AlarmActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        },
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.NotificationsActive, contentDescription = null)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (alarms.size == 1) "1 reminder waiting" else "${alarms.size} reminders waiting",
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    alarms.joinToString(" · ") { it.title },
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text("Open", style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun SetupCard(item: SetupItem, onFix: () -> Unit, onHide: () -> Unit) {
    val (title, body, action) = when (item) {
        SetupItem.CALENDAR -> Triple(
            "Allow calendar access",
            "Needed to read your events and their reminders.",
            "Allow",
        )
        SetupItem.NOTIFICATIONS -> Triple(
            "Allow notifications",
            "The alarm is shown as a full-screen notification. Without it, reminders cannot appear.",
            "Allow",
        )
        SetupItem.EXACT_ALARMS -> Triple(
            "Allow alarms & reminders",
            "Without this, Android may delay reminders by several minutes.",
            "Open settings",
        )
        SetupItem.FULL_SCREEN -> Triple(
            "Allow full-screen alarms",
            "Lets the alarm take over the lock screen instead of showing a small notification.",
            "Open settings",
        )
        SetupItem.BATTERY -> Triple(
            "Turn off battery optimization",
            "Some phones stop background apps aggressively. Recommended so alarms are never skipped.",
            "Fix",
        )
        SetupItem.OVERLAY -> Triple(
            "Show over other apps",
            "Optional: pops the alarm screen up while you are using the phone, instead of a heads-up notification.",
            "Allow",
        )
    }
    val colors = if (item.required) {
        CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
    } else {
        CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
    }
    Card(colors = colors, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (item.required) {
                    Icon(Icons.Filled.Warning, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                }
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(4.dp))
            Text(body, style = MaterialTheme.typography.bodyMedium)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (!item.required) TextButton(onClick = onHide) { Text("Not now") }
                Spacer(Modifier.width(8.dp))
                Button(onClick = onFix) { Text(action) }
            }
        }
    }
}

@Composable
private fun NextAlarmCard(next: Pair<Long, String>?, error: String?) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Alarm, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(16.dp))
            Column {
                when {
                    error != null -> Text(error, color = MaterialTheme.colorScheme.error)
                    next == null -> Text("No upcoming alarms", style = MaterialTheme.typography.titleMedium)
                    else -> {
                        Text("Next alarm", style = MaterialTheme.typography.labelMedium)
                        Text(Format.dayAndTime(next.first), style = MaterialTheme.typography.titleMedium)
                        Text(
                            next.second,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EventCard(event: UpcomingEvent, onClick: () -> Unit) {
    val o = event.occurrence
    Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.padding(16.dp)) {
            Box(
                Modifier
                    .padding(top = 6.dp)
                    .size(10.dp)
                    .background(Color(o.color or 0xFF000000.toInt()), CircleShape),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    o.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    Format.timeRange(o.begin, o.end, o.allDay),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    o.calendarName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val chips = buildList {
                    event.snoozedUntil?.let { add("Snoozed until ${Format.time(it)}") }
                    event.upcomingReminders.forEach { add(Format.reminderOffset(it)) }
                }
                if (chips.isEmpty()) {
                    Text(
                        if (o.begin <= System.currentTimeMillis()) "In progress" else "No alarm",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        chips.forEach { label ->
                            AssistChip(onClick = onClick, label = { Text(label) })
                        }
                    }
                }
            }
        }
    }
}

private fun openEvent(context: Context, event: UpcomingEvent) {
    val intent = Intent(Intent.ACTION_VIEW, CalendarRepository.eventUri(event.occurrence.eventId))
        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, event.occurrence.begin)
        .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, event.occurrence.end)
    try {
        context.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(context, "No calendar app found", Toast.LENGTH_SHORT).show()
    }
}

private fun openCalendarApp(context: Context) {
    val uri = CalendarContract.CONTENT_URI.buildUpon().appendPath("time")
        .appendPath(System.currentTimeMillis().toString()).build()
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri))
    } catch (_: Exception) {
        try {
            context.startActivity(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR))
        } catch (_: Exception) {
            Toast.makeText(context, "No calendar app found", Toast.LENGTH_SHORT).show()
        }
    }
}

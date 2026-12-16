package me.tewodros.vibecalendaralarm.ui

import android.app.Application
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.tewodros.vibecalendaralarm.alarm.AlarmEngine
import me.tewodros.vibecalendaralarm.alarm.AlarmStore
import me.tewodros.vibecalendaralarm.alarm.ReminderPlanner
import me.tewodros.vibecalendaralarm.alarm.ReminderRules
import me.tewodros.vibecalendaralarm.data.CalendarRepository
import me.tewodros.vibecalendaralarm.data.Occurrence
import me.tewodros.vibecalendaralarm.data.Settings

/** An upcoming occurrence and the reminders that will ring for it. */
data class UpcomingEvent(
    val occurrence: Occurrence,
    /** Reminder offsets (minutes before start) still in the future, largest first. */
    val upcomingReminders: List<Int>,
    val snoozedUntil: Long?,
)

data class MainUiState(
    val loading: Boolean = true,
    val events: List<UpcomingEvent> = emptyList(),
    val nextAlarm: Pair<Long, String>? = null,
    val error: String? = null,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = CalendarRepository(application)
    private val settings = Settings(application)

    private val _state = MutableStateFlow(MainUiState())
    val state: StateFlow<MainUiState> = _state.asStateFlow()

    private var loadJob: Job? = null

    /** Reloads the list when events change in the calendar app while this screen is open. */
    private val calendarObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = reload()
    }

    init {
        try {
            application.contentResolver.registerContentObserver(
                CalendarRepository.CALENDAR_CONTENT_URI,
                true,
                calendarObserver,
            )
        } catch (_: SecurityException) {
        }
        // Snoozing or ringing changes what the list shows.
        viewModelScope.launch {
            combine(AlarmStore.active, AlarmStore.snoozes) { _, _ -> }.drop(1).collect { reload() }
        }
    }

    override fun onCleared() {
        getApplication<Application>().contentResolver.unregisterContentObserver(calendarObserver)
    }

    /** Pull-to-refresh / screen resumed: re-sync the alarm too, with a visible spinner. */
    fun refresh() {
        _state.update { it.copy(loading = true) }
        load(sync = true)
    }

    private fun reload() = load(sync = false)

    private fun load(sync: Boolean) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            if (sync) AlarmEngine.sync(getApplication(), fromAlarm = false)
            val result = withContext(Dispatchers.IO) {
                runCatching { query() }
            }
            _state.value = result.fold(
                onSuccess = { it },
                onFailure = { MainUiState(loading = false, error = it.message ?: "Could not read the calendar") },
            )
        }
    }

    private fun query(): MainUiState {
        val now = System.currentTimeMillis()
        val occurrences = repository.occurrences(now, now + DAYS_SHOWN * DAY_MS, settings)
        val rules = ReminderRules(
            useCalendarReminders = settings.useCalendarReminders,
            extraReminderMinutes = settings.extraReminderMinutes.takeIf { settings.extraReminderEnabled },
        )
        val snoozes = AlarmStore.snoozes.value.associateBy { it.alarm.key }
        val triggers = ReminderPlanner.triggers(occurrences, rules).filter { it.time > now }
        val byOccurrence = triggers.groupBy { it.occurrence.key }

        val events = occurrences
            .filter { it.end > now || it.begin > now }
            .map { occurrence ->
                UpcomingEvent(
                    occurrence = occurrence,
                    upcomingReminders = byOccurrence[occurrence.key].orEmpty()
                        .map { it.minutesBefore }
                        .sortedDescending(),
                    snoozedUntil = snoozes[occurrence.key]?.until,
                )
            }

        val nextTrigger = triggers.minByOrNull { it.time }
        val nextSnooze = AlarmStore.snoozes.value.filter { it.until > now }.minByOrNull { it.until }
        val next = when {
            nextSnooze != null && (nextTrigger == null || nextSnooze.until < nextTrigger.time) ->
                nextSnooze.until to "${nextSnooze.alarm.title} (snoozed)"
            nextTrigger != null -> nextTrigger.time to nextTrigger.occurrence.title
            else -> null
        }
        return MainUiState(loading = false, events = events, nextAlarm = next)
    }

    private companion object {
        const val DAY_MS = 24 * 60 * 60 * 1000L
        const val DAYS_SHOWN = 14
    }
}

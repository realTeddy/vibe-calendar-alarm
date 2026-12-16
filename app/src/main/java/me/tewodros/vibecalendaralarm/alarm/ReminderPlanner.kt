package me.tewodros.vibecalendaralarm.alarm

import me.tewodros.vibecalendaralarm.data.Occurrence

/** One moment at which an occurrence should ring. */
data class Trigger(val occurrence: Occurrence, val minutesBefore: Int) {
    val time: Long get() = occurrence.begin - minutesBefore * MINUTE_MS

    /** Unique per occurrence and offset; recorded once the trigger has been handled. */
    val key: String get() = "${occurrence.key}#$minutesBefore"
}

data class ReminderRules(
    val useCalendarReminders: Boolean,
    /** Extra reminder for timed events, in minutes before start; null = no extra reminder. */
    val extraReminderMinutes: Int?,
)

data class Plan(
    /** Triggers that should ring now. */
    val due: List<Trigger>,
    /** Triggers whose time passed too long ago to be worth ringing; mark them handled silently. */
    val stale: List<Trigger>,
    /** Time of the earliest trigger that is still in the future, if any. */
    val nextTime: Long?,
)

/**
 * Pure scheduling logic: which reminders exist, which are due, and when the next one is.
 *
 * Instead of one AlarmManager alarm per reminder (which is what broke recurring events and left
 * orphaned alarms behind), the app keeps a single alarm armed for the earliest pending trigger and
 * recomputes everything from the calendar whenever it fires or the calendar changes.
 */
object ReminderPlanner {

    /** A trigger whose time passed this long ago only rings if its event has not started yet. */
    const val LATE_TOLERANCE_MS = 15 * MINUTE_MS

    fun triggers(occurrences: List<Occurrence>, rules: ReminderRules): List<Trigger> =
        occurrences.flatMap { occurrence ->
            val minutes = sortedSetOf<Int>()
            if (rules.useCalendarReminders) minutes += occurrence.reminderMinutes
            // An "N minutes before" extra reminder makes no sense for an all-day event.
            if (!occurrence.allDay && rules.extraReminderMinutes != null) {
                minutes += rules.extraReminderMinutes
            }
            minutes.map { Trigger(occurrence, it) }
        }

    fun plan(triggers: List<Trigger>, handled: Set<String>, now: Long): Plan {
        val due = mutableListOf<Trigger>()
        val stale = mutableListOf<Trigger>()
        var next: Long? = null
        for (trigger in triggers) {
            if (trigger.key in handled) continue
            val time = trigger.time
            when {
                time > now -> next = if (next == null) time else minOf(next, time)
                now < trigger.occurrence.begin || now - time <= LATE_TOLERANCE_MS -> due += trigger
                else -> stale += trigger
            }
        }
        return Plan(due, stale, next)
    }
}

const val MINUTE_MS = 60_000L

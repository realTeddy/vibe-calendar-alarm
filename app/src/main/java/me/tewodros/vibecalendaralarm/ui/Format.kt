package me.tewodros.vibecalendaralarm.ui

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.abs
import me.tewodros.vibecalendaralarm.alarm.ActiveAlarm
import me.tewodros.vibecalendaralarm.alarm.MINUTE_MS

/** Human-readable times. Uses the device locale and time zone. */
object Format {

    private val timeFormatter: DateTimeFormatter get() = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
    private val dayFormatter: DateTimeFormatter get() = DateTimeFormatter.ofPattern("EEEE, MMM d")

    private fun zoned(millis: Long) = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())

    fun time(millis: Long): String = timeFormatter.format(zoned(millis))

    fun timeRange(begin: Long, end: Long, allDay: Boolean): String = when {
        allDay -> "All day"
        end <= begin -> time(begin)
        else -> "${time(begin)} – ${time(end)}"
    }

    /** "Today", "Tomorrow" or e.g. "Friday, Dec 19". */
    fun day(millis: Long): String {
        val date = zoned(millis).toLocalDate()
        val today = LocalDate.now()
        return when (date) {
            today -> "Today"
            today.plusDays(1) -> "Tomorrow"
            else -> dayFormatter.format(date)
        }
    }

    /** "Today 9:59 AM", "Tomorrow 8:00 AM", "Friday, Dec 19 9:00 AM". */
    fun dayAndTime(millis: Long): String = "${day(millis)} ${time(millis)}"

    fun timeOf(alarm: ActiveAlarm): String =
        if (alarm.allDay) "${day(alarm.begin)}, all day" else time(alarm.begin)

    /** "starts in 5 min", "starting now", "started 3 min ago". */
    fun relative(begin: Long, now: Long): String {
        val diff = begin - now
        val minutes = (abs(diff) + MINUTE_MS / 2) / MINUTE_MS // Rounded to the nearest minute.
        return when {
            minutes == 0L -> "Starting now"
            diff > 0 -> "Starts in ${duration(minutes)}"
            else -> "Started ${duration(minutes)} ago"
        }
    }

    fun alarmSubtitle(alarm: ActiveAlarm, now: Long): String =
        if (alarm.allDay) "${day(alarm.begin)} · all day" else "${time(alarm.begin)} · ${relative(alarm.begin, now)}"

    fun duration(minutes: Long): String {
        val days = minutes / (60 * 24)
        val hours = (minutes / 60) % 24
        val mins = minutes % 60
        return when {
            days > 0 -> if (hours > 0) "${days}d ${hours}h" else "${days}d"
            hours > 0 -> if (mins > 0) "${hours}h ${mins}m" else "${hours}h"
            else -> "$mins min"
        }
    }

    /** "At start", "5 min before", "1 h before", "1 d 15 h before" for reminder offsets. */
    fun reminderOffset(minutesBefore: Int): String =
        if (minutesBefore == 0) "At start" else "${duration(minutesBefore.toLong())} before"
}

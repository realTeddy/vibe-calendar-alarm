package me.tewodros.vibecalendaralarm.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.provider.CalendarContract
import android.provider.CalendarContract.Attendees
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import android.provider.CalendarContract.Reminders
import android.util.Log
import androidx.core.content.ContextCompat
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/** One occurrence of a calendar event (recurring events have one per repetition). */
data class Occurrence(
    val eventId: Long,
    val title: String,
    /** Start time. For all-day events this is local midnight of that day. */
    val begin: Long,
    val end: Long,
    val allDay: Boolean,
    val calendarId: Long,
    val calendarName: String,
    val color: Int,
    val location: String?,
    /** Reminder offsets (minutes before [begin]) configured on the event in the calendar. */
    val reminderMinutes: List<Int>,
) {
    /** Identifies this occurrence. Stable as long as the event's time does not change. */
    val key: String get() = occurrenceKey(eventId, begin)
}

fun occurrenceKey(eventId: Long, begin: Long) = "$eventId@$begin"

data class CalendarInfo(
    val id: Long,
    val name: String,
    val accountName: String,
    val color: Int,
    val visible: Boolean,
)

/** Read-only access to the device calendar provider. Every method must run off the main thread. */
class CalendarRepository(context: Context) {

    private val context = context.applicationContext
    private val resolver = this.context.contentResolver

    fun hasPermission(): Boolean = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.READ_CALENDAR,
    ) == PackageManager.PERMISSION_GRANTED

    fun calendars(): List<CalendarInfo> {
        if (!hasPermission()) return emptyList()
        val result = mutableListOf<CalendarInfo>()
        resolver.query(
            Calendars.CONTENT_URI,
            arrayOf(
                Calendars._ID,
                Calendars.CALENDAR_DISPLAY_NAME,
                Calendars.ACCOUNT_NAME,
                Calendars.CALENDAR_COLOR,
                Calendars.VISIBLE,
            ),
            null,
            null,
            "${Calendars.ACCOUNT_NAME}, ${Calendars.CALENDAR_DISPLAY_NAME}",
        )?.use { c ->
            while (c.moveToNext()) {
                result += CalendarInfo(
                    id = c.getLong(0),
                    name = c.getString(1) ?: "Calendar",
                    accountName = c.getString(2) ?: "",
                    color = c.getInt(3),
                    visible = c.getInt(4) == 1,
                )
            }
        }
        return result
    }

    /**
     * Occurrences overlapping [from, to] in the calendars the user selected, skipping cancelled,
     * declined and deleted events. All-day events are only returned if [includeAllDay].
     */
    fun occurrences(from: Long, to: Long, settings: Settings): List<Occurrence> {
        if (!hasPermission()) return emptyList()

        val selected = settings.selectedCalendarIds
        val includeAllDay = settings.includeAllDayEvents

        // All-day instances are stored in UTC, so widen the window by a day on each side.
        val uri = Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, from - DAY_MS)
            ContentUris.appendId(it, to + DAY_MS)
        }.build()

        val raw = mutableListOf<RawInstance>()
        resolver.query(
            uri,
            arrayOf(
                Instances.EVENT_ID,
                Instances.TITLE,
                Instances.BEGIN,
                Instances.END,
                Instances.ALL_DAY,
                Instances.CALENDAR_ID,
                Instances.CALENDAR_DISPLAY_NAME,
                Instances.DISPLAY_COLOR,
                Instances.EVENT_LOCATION,
                Instances.STATUS,
                Instances.SELF_ATTENDEE_STATUS,
                Instances.VISIBLE,
            ),
            null,
            null,
            "${Instances.BEGIN} ASC",
        )?.use { c ->
            while (c.moveToNext()) {
                val allDay = c.getInt(4) == 1
                if (allDay && !includeAllDay) continue
                if (c.getIntOrNull(9) == Events.STATUS_CANCELED) continue
                if (c.getIntOrNull(10) == Attendees.ATTENDEE_STATUS_DECLINED) continue
                val calendarId = c.getLong(5)
                val visible = c.getInt(11) == 1
                if (selected != null) {
                    if (calendarId !in selected) continue
                } else if (!visible) {
                    continue
                }

                var begin = c.getLong(2)
                var end = c.getLong(3)
                if (allDay) {
                    begin = utcMidnightToLocal(begin)
                    end = utcMidnightToLocal(end)
                }
                if (end < from || begin > to) continue

                raw += RawInstance(
                    eventId = c.getLong(0),
                    title = c.getString(1)?.takeIf { it.isNotBlank() } ?: "(No title)",
                    begin = begin,
                    end = end,
                    allDay = allDay,
                    calendarId = calendarId,
                    calendarName = c.getString(6) ?: "",
                    color = c.getInt(7),
                    location = c.getString(8)?.takeIf { it.isNotBlank() },
                )
            }
        }
        if (raw.isEmpty()) return emptyList()

        val eventIds = raw.map { it.eventId }.distinct()
        val liveIds = liveEventIds(eventIds)
        val reminders = reminderMinutes(eventIds)

        return raw.filter { it.eventId in liveIds }.map {
            Occurrence(
                eventId = it.eventId,
                title = it.title,
                begin = it.begin,
                end = it.end,
                allDay = it.allDay,
                calendarId = it.calendarId,
                calendarName = it.calendarName,
                color = it.color,
                location = it.location,
                reminderMinutes = reminders[it.eventId].orEmpty(),
            )
        }
    }

    /** Some sync adapters leave instances behind for events marked deleted; filter them out. */
    private fun liveEventIds(ids: List<Long>): Set<Long> {
        val live = HashSet<Long>()
        for (chunk in ids.chunked(CHUNK)) {
            try {
                resolver.query(
                    Events.CONTENT_URI,
                    arrayOf(Events._ID),
                    "${Events._ID} IN (${chunk.joinToString(",")}) AND ${Events.DELETED} = 0",
                    null,
                    null,
                )?.use { c -> while (c.moveToNext()) live += c.getLong(0) }
            } catch (e: Exception) {
                Log.w(TAG, "Could not check deleted events", e)
                live += chunk // Fail open: better an extra alarm than a missed one.
            }
        }
        return live
    }

    private fun reminderMinutes(ids: List<Long>): Map<Long, List<Int>> {
        val result = HashMap<Long, MutableSet<Int>>()
        for (chunk in ids.chunked(CHUNK)) {
            resolver.query(
                Reminders.CONTENT_URI,
                arrayOf(Reminders.EVENT_ID, Reminders.MINUTES, Reminders.METHOD),
                "${Reminders.EVENT_ID} IN (${chunk.joinToString(",")})",
                null,
                null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val minutes = c.getInt(1)
                    val method = c.getIntOrNull(2) ?: Reminders.METHOD_DEFAULT
                    // -1 means "use the calendar default", which the provider never resolves.
                    if (minutes < 0) continue
                    // E-mail and SMS reminders are not meant to ring on the phone.
                    if (method == Reminders.METHOD_EMAIL || method == Reminders.METHOD_SMS) continue
                    result.getOrPut(c.getLong(0)) { sortedSetOf() } += minutes
                }
            }
        }
        return result.mapValues { it.value.toList() }
    }

    private data class RawInstance(
        val eventId: Long,
        val title: String,
        val begin: Long,
        val end: Long,
        val allDay: Boolean,
        val calendarId: Long,
        val calendarName: String,
        val color: Int,
        val location: String?,
    )

    companion object {
        private const val TAG = "CalendarRepository"
        private const val DAY_MS = 24 * 60 * 60 * 1000L
        private const val CHUNK = 400

        /** All-day events are stored as UTC midnight; turn that into local midnight of the same date. */
        fun utcMidnightToLocal(utcMillis: Long): Long =
            Instant.ofEpochMilli(utcMillis).atZone(ZoneOffset.UTC).toLocalDate()
                .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

        /** URI that opens the event in the calendar app. */
        fun eventUri(eventId: Long) = ContentUris.withAppendedId(Events.CONTENT_URI, eventId)

        val CALENDAR_CONTENT_URI = CalendarContract.CONTENT_URI

        private fun Cursor.getIntOrNull(index: Int): Int? = if (isNull(index)) null else getInt(index)
    }
}

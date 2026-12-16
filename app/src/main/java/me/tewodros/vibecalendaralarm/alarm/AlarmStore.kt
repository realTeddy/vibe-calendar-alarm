package me.tewodros.vibecalendaralarm.alarm

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import me.tewodros.vibecalendaralarm.data.Occurrence
import org.json.JSONArray
import org.json.JSONObject

/** An occurrence that has rung and is waiting for the user to dismiss or snooze it. */
data class ActiveAlarm(
    /** [Occurrence.key]. All reminders of one occurrence share a single entry. */
    val key: String,
    val eventId: Long,
    val title: String,
    val begin: Long,
    val end: Long,
    val allDay: Boolean,
    val calendarName: String,
    val color: Int,
    val location: String?,
    val firedAt: Long,
) {
    val isTest: Boolean get() = eventId < 0

    fun toJson(): JSONObject = JSONObject()
        .put("key", key)
        .put("eventId", eventId)
        .put("title", title)
        .put("begin", begin)
        .put("end", end)
        .put("allDay", allDay)
        .put("calendarName", calendarName)
        .put("color", color)
        .put("location", location ?: "")
        .put("firedAt", firedAt)

    companion object {
        fun from(occurrence: Occurrence, firedAt: Long) = ActiveAlarm(
            key = occurrence.key,
            eventId = occurrence.eventId,
            title = occurrence.title,
            begin = occurrence.begin,
            end = occurrence.end,
            allDay = occurrence.allDay,
            calendarName = occurrence.calendarName,
            color = occurrence.color,
            location = occurrence.location,
            firedAt = firedAt,
        )

        fun fromJson(o: JSONObject) = ActiveAlarm(
            key = o.getString("key"),
            eventId = o.getLong("eventId"),
            title = o.getString("title"),
            begin = o.getLong("begin"),
            end = o.getLong("end"),
            allDay = o.optBoolean("allDay"),
            calendarName = o.optString("calendarName"),
            color = o.optInt("color"),
            location = o.optString("location").takeIf { it.isNotEmpty() },
            firedAt = o.getLong("firedAt"),
        )
    }
}

data class Snooze(val alarm: ActiveAlarm, val until: Long)

/**
 * Persistent alarm state: what is ringing, what is snoozed, and which triggers were handled.
 *
 * Everything is written synchronously, so a dismiss or snooze survives the process being killed
 * right afterwards, and the ringing screen, the notification and the service all observe the
 * same [active] flow (the old version kept this in memory and lost it with the process).
 */
object AlarmStore {

    private const val FILE = "alarm_state"
    private const val KEY_ACTIVE = "active"
    private const val KEY_SNOOZES = "snoozes"
    private const val KEY_HANDLED = "handled"
    private const val KEY_INITIALIZED = "initialized"
    private const val KEY_ARMED_AT = "armed_at"

    private lateinit var prefs: SharedPreferences
    private val lock = Any()

    private val _active = MutableStateFlow<List<ActiveAlarm>>(emptyList())

    /** Alarms that rang and are waiting to be dismissed or snoozed, oldest first. */
    val active: StateFlow<List<ActiveAlarm>> = _active.asStateFlow()

    private val _ringing = MutableStateFlow(false)

    /** Whether the sound/vibration should currently be playing. In memory on purpose. */
    val ringing: StateFlow<Boolean> = _ringing.asStateFlow()

    private val _ringId = MutableStateFlow(0L)

    /** Changes every time a new alarm starts ringing, so the service restarts the sound. */
    val ringId: StateFlow<Long> = _ringId.asStateFlow()

    private val _snoozes = MutableStateFlow<List<Snooze>>(emptyList())
    val snoozes: StateFlow<List<Snooze>> = _snoozes.asStateFlow()

    fun init(context: Context) = synchronized(lock) {
        if (::prefs.isInitialized) return
        prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        _active.value = readAlarms(KEY_ACTIVE)
        _snoozes.value = readSnoozes()
    }

    /** True until the first sync ran, so past reminders are not replayed after install/upgrade. */
    var initialized: Boolean
        get() = prefs.getBoolean(KEY_INITIALIZED, false)
        set(value) = prefs.edit(commit = true) { putBoolean(KEY_INITIALIZED, value) }

    /** When the single AlarmManager alarm is set to go off next (0 = not armed). */
    var armedAt: Long
        get() = prefs.getLong(KEY_ARMED_AT, 0L)
        set(value) = prefs.edit(commit = true) { putLong(KEY_ARMED_AT, value) }

    // ---- Active alarms -------------------------------------------------------------------------

    /** Starts ringing for [alarms]. An occurrence that is already active is refreshed, not duplicated. */
    fun activate(alarms: List<ActiveAlarm>) = synchronized(lock) {
        if (alarms.isEmpty()) return
        val byKey = LinkedHashMap<String, ActiveAlarm>()
        _active.value.forEach { byKey[it.key] = it }
        alarms.forEach { byKey[it.key] = it }
        val keys = alarms.map { it.key }.toSet()
        writeSnoozes(_snoozes.value.filterNot { it.alarm.key in keys })
        writeActive(byKey.values.toList())
        _ringId.value = _ringId.value + 1
        _ringing.value = true
    }

    fun dismiss(key: String) = synchronized(lock) {
        writeActive(_active.value.filterNot { it.key == key })
        if (_active.value.isEmpty()) _ringing.value = false
    }

    fun dismissAll() = synchronized(lock) {
        writeActive(emptyList())
        _ringing.value = false
    }

    /** Moves the alarm to the snooze list; [AlarmEngine] rings it again at [until]. */
    fun snooze(key: String, until: Long) = synchronized(lock) {
        val alarm = _active.value.firstOrNull { it.key == key } ?: return
        writeSnoozes(_snoozes.value.filterNot { it.alarm.key == key } + Snooze(alarm, until))
        writeActive(_active.value.filterNot { it.key == key })
        if (_active.value.isEmpty()) _ringing.value = false
    }

    fun snoozeAll(until: Long) = synchronized(lock) {
        val keys = _active.value.map { it.key }.toSet()
        writeSnoozes(_snoozes.value.filterNot { it.alarm.key in keys } + _active.value.map { Snooze(it, until) })
        writeActive(emptyList())
        _ringing.value = false
    }

    /** Stops the sound but keeps the alarms waiting for the user. */
    fun silence() {
        _ringing.value = false
    }

    /** Drops alarms that are no longer worth keeping around (event ended long ago). */
    fun pruneActive(olderThan: Long) = synchronized(lock) {
        val kept = _active.value.filter { maxOf(it.end, it.firedAt) >= olderThan }
        if (kept.size != _active.value.size) {
            writeActive(kept)
            if (kept.isEmpty()) _ringing.value = false
        }
    }

    // ---- Snoozes -------------------------------------------------------------------------------

    fun addSnooze(snooze: Snooze) = synchronized(lock) {
        writeSnoozes(_snoozes.value.filterNot { it.alarm.key == snooze.alarm.key } + snooze)
    }

    fun removeSnoozes(keys: Set<String>) = synchronized(lock) {
        if (keys.isEmpty()) return
        writeSnoozes(_snoozes.value.filterNot { it.alarm.key in keys })
    }

    // ---- Handled triggers ----------------------------------------------------------------------

    /** Trigger keys ([Trigger.key]) that already rang or were skipped. */
    fun handledKeys(): Set<String> = synchronized(lock) { readHandled().keys }

    /** Records triggers as handled; each entry is forgotten after its event is long over. */
    fun markHandled(triggers: Collection<Trigger>) = synchronized(lock) {
        if (triggers.isEmpty()) return
        val map = readHandled()
        triggers.forEach { map[it.key] = it.occurrence.end + HANDLED_RETENTION_MS }
        writeHandled(map)
    }

    fun pruneHandled(now: Long) = synchronized(lock) {
        val map = readHandled()
        if (map.values.removeAll { it < now }) writeHandled(map)
    }

    // ---- Persistence ---------------------------------------------------------------------------

    private fun writeActive(list: List<ActiveAlarm>) {
        prefs.edit(commit = true) {
            putString(KEY_ACTIVE, JSONArray().apply { list.forEach { put(it.toJson()) } }.toString())
        }
        _active.value = list
    }

    private fun writeSnoozes(list: List<Snooze>) {
        val json = JSONArray()
        list.forEach { json.put(JSONObject().put("alarm", it.alarm.toJson()).put("until", it.until)) }
        prefs.edit(commit = true) { putString(KEY_SNOOZES, json.toString()) }
        _snoozes.value = list
    }

    private fun readAlarms(key: String): List<ActiveAlarm> = parseArray(prefs.getString(key, null)) {
        ActiveAlarm.fromJson(it)
    }

    private fun readSnoozes(): List<Snooze> = parseArray(prefs.getString(KEY_SNOOZES, null)) {
        Snooze(ActiveAlarm.fromJson(it.getJSONObject("alarm")), it.getLong("until"))
    }

    private fun readHandled(): MutableMap<String, Long> {
        val map = HashMap<String, Long>()
        val raw = prefs.getString(KEY_HANDLED, null) ?: return map
        try {
            val json = JSONObject(raw)
            json.keys().forEach { map[it] = json.getLong(it) }
        } catch (_: Exception) {
        }
        return map
    }

    private fun writeHandled(map: Map<String, Long>) {
        val json = JSONObject()
        map.forEach { (k, v) -> json.put(k, v) }
        prefs.edit(commit = true) { putString(KEY_HANDLED, json.toString()) }
    }

    private fun <T> parseArray(raw: String?, parse: (JSONObject) -> T): List<T> {
        if (raw.isNullOrEmpty()) return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                try {
                    parse(array.getJSONObject(i))
                } catch (_: Exception) {
                    null
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private const val HANDLED_RETENTION_MS = 2 * 24 * 60 * MINUTE_MS
}

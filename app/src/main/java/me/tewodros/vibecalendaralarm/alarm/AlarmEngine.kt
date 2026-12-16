package me.tewodros.vibecalendaralarm.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import me.tewodros.vibecalendaralarm.App
import me.tewodros.vibecalendaralarm.data.CalendarRepository
import me.tewodros.vibecalendaralarm.data.Settings

/**
 * Brings the alarm state in line with the calendar. Safe to call any number of times: it reads the
 * calendar, rings whatever is due, and arms one AlarmManager alarm for the next reminder.
 */
object AlarmEngine {

    private const val TAG = "AlarmEngine"
    private const val LOOKBACK_MS = 24 * 60 * MINUTE_MS
    private const val LOOKAHEAD_MS = 31 * 24 * 60 * MINUTE_MS
    private const val ACTIVE_RETENTION_MS = 12 * 60 * MINUTE_MS

    private val mutex = Mutex()

    /** Fire-and-forget [sync] for UI code and settings changes. */
    fun requestSync(context: Context, skipPastReminders: Boolean = false) {
        val appContext = context.applicationContext
        App.scope.launch { sync(appContext, fromAlarm = false, skipPastReminders = skipPastReminders) }
    }

    /**
     * @param fromAlarm true when called from the AlarmManager callback. Only then is the app
     *   allowed to start the ringing foreground service from the background, so in every other
     *   case due reminders are handed to an alarm that goes off immediately.
     * @param skipPastReminders mark reminders whose time already passed as handled instead of
     *   ringing them (used after changing settings so new offsets do not ring retroactively).
     */
    suspend fun sync(context: Context, fromAlarm: Boolean, skipPastReminders: Boolean = false) =
        mutex.withLock {
            withContext(Dispatchers.IO) {
                try {
                    doSync(context, fromAlarm, skipPastReminders)
                } catch (e: Exception) {
                    Log.e(TAG, "Sync failed", e)
                    // Keep a safety alarm so a transient failure cannot silence every reminder.
                    arm(context, System.currentTimeMillis() + 15 * MINUTE_MS)
                }
            }
        }

    private fun doSync(context: Context, fromAlarm: Boolean, skipPastReminders: Boolean) {
        val now = System.currentTimeMillis()
        val settings = Settings(context)
        val repository = CalendarRepository(context)

        AlarmStore.pruneActive(now - ACTIVE_RETENTION_MS)

        val occurrences = repository.occurrences(now - LOOKBACK_MS, now + LOOKAHEAD_MS, settings)
        val rules = ReminderRules(
            useCalendarReminders = settings.useCalendarReminders,
            extraReminderMinutes = settings.extraReminderMinutes.takeIf { settings.extraReminderEnabled },
        )
        val triggers = ReminderPlanner.triggers(occurrences, rules)

        if (!AlarmStore.initialized || skipPastReminders) {
            AlarmStore.markHandled(triggers.filter { it.time <= now })
            AlarmStore.initialized = true
        }

        val plan = ReminderPlanner.plan(triggers, AlarmStore.handledKeys(), now)
        AlarmStore.markHandled(plan.stale)

        // Snoozes of events that were deleted meanwhile are dropped. Test alarms have no event.
        val liveEventIds = occurrences.map { it.eventId }.toSet()
        val canVerify = repository.hasPermission()
        val (validSnoozes, deadSnoozes) = AlarmStore.snoozes.value.partition {
            it.alarm.isTest || !canVerify || it.alarm.eventId in liveEventIds
        }
        AlarmStore.removeSnoozes(deadSnoozes.map { it.alarm.key }.toSet())
        val dueSnoozes = validSnoozes.filter { it.until <= now }

        val toRing = LinkedHashMap<String, ActiveAlarm>()
        dueSnoozes.forEach { toRing[it.alarm.key] = it.alarm.copy(firedAt = now) }
        plan.due.forEach { toRing[it.occurrence.key] = ActiveAlarm.from(it.occurrence, now) }

        var next = listOfNotNull(
            plan.nextTime,
            validSnoozes.filter { it.until > now }.minOfOrNull { it.until },
        ).minOrNull()

        if (toRing.isNotEmpty()) {
            if (fromAlarm) {
                Log.i(TAG, "Ringing for ${toRing.size} occurrence(s)")
                AlarmStore.activate(toRing.values.toList())
                AlarmStore.markHandled(plan.due)
                startRinging(context)
            } else {
                // Let the alarm callback do the ringing; it can start the service from the background.
                next = now
            }
        }

        arm(context, next)
        AlarmStore.pruneHandled(now)
    }

    /** Arms (or cancels, if [time] is null) the single wake-up alarm. */
    private fun arm(context: Context, time: Long?) {
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_FIRE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (time == null) {
            alarmManager.cancel(pendingIntent)
            AlarmStore.armedAt = 0L
            Log.d(TAG, "No upcoming reminders; alarm cancelled")
            return
        }
        try {
            if (canScheduleExact(alarmManager)) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, pendingIntent)
            } else {
                // Without the exact-alarm permission an inexact alarm is still better than nothing.
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, pendingIntent)
            }
            AlarmStore.armedAt = time
            Log.d(TAG, "Next wake-up in ${(time - System.currentTimeMillis()) / 1000}s")
        } catch (e: SecurityException) {
            Log.e(TAG, "Could not arm alarm", e)
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, pendingIntent)
            AlarmStore.armedAt = time
        }
    }

    fun canScheduleExact(alarmManager: AlarmManager): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()

    private fun startRinging(context: Context) {
        try {
            ContextCompat.startForegroundService(context, Intent(context, AlarmService::class.java))
        } catch (e: Exception) {
            // E.g. ForegroundServiceStartNotAllowedException when the alarm was inexact.
            Log.e(TAG, "Could not start alarm service; falling back to a notification", e)
            AlarmNotifications.showFallback(context, AlarmStore.active.value)
        }
    }

    /** Rings a fake reminder after [delayMs], to try the alarm screen. */
    fun scheduleTestAlarm(context: Context, delayMs: Long) {
        val now = System.currentTimeMillis()
        val begin = now + delayMs + 5 * MINUTE_MS
        val alarm = ActiveAlarm(
            key = "test@$now",
            eventId = -1,
            title = "Test reminder",
            begin = begin,
            end = begin + 30 * MINUTE_MS,
            allDay = false,
            calendarName = "Vibe Calendar Alarm",
            color = 0xFF6750A4.toInt(),
            location = null,
            firedAt = now,
        )
        AlarmStore.addSnooze(Snooze(alarm, now + delayMs))
        requestSync(context)
    }
}

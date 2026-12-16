package me.tewodros.vibecalendaralarm.data

import android.content.Context
import androidx.core.content.edit

/**
 * User preferences. Stored in "app_settings" (the same file the previous version used, so the
 * extra-reminder timing carries over on upgrade). This is the only file that is backed up.
 */
class Settings(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** Ring for the reminders configured on each event in the calendar. */
    var useCalendarReminders: Boolean
        get() = prefs.getBoolean(KEY_USE_CALENDAR_REMINDERS, true)
        set(value) = prefs.edit { putBoolean(KEY_USE_CALENDAR_REMINDERS, value) }

    /** Add one extra reminder to every timed event. */
    var extraReminderEnabled: Boolean
        get() = prefs.getBoolean(KEY_EXTRA_REMINDER_ENABLED, true)
        set(value) = prefs.edit { putBoolean(KEY_EXTRA_REMINDER_ENABLED, value) }

    /** Minutes before the start of the event for the extra reminder (0 = at start time). */
    var extraReminderMinutes: Int
        get() = prefs.getInt(KEY_EXTRA_REMINDER_MINUTES, 1).coerceIn(0, MAX_EXTRA_REMINDER_MINUTES)
        set(value) = prefs.edit { putInt(KEY_EXTRA_REMINDER_MINUTES, value.coerceIn(0, MAX_EXTRA_REMINDER_MINUTES)) }

    /** Ring for the calendar reminders of all-day events. */
    var includeAllDayEvents: Boolean
        get() = prefs.getBoolean(KEY_INCLUDE_ALL_DAY, false)
        set(value) = prefs.edit { putBoolean(KEY_INCLUDE_ALL_DAY, value) }

    /**
     * Calendars the user picked, or null when they never picked any; in that case the calendars
     * that are visible in the calendar app are used.
     */
    var selectedCalendarIds: Set<Long>?
        get() = prefs.getStringSet(KEY_SELECTED_CALENDARS, null)
            ?.mapNotNull { it.toLongOrNull() }
            ?.toSet()
        set(value) = prefs.edit {
            if (value == null) remove(KEY_SELECTED_CALENDARS)
            else putStringSet(KEY_SELECTED_CALENDARS, value.map { it.toString() }.toSet())
        }

    /** Alarm sound: null = system default alarm sound, "" = silent, otherwise a ringtone URI. */
    var alarmSound: String?
        get() = prefs.getString(KEY_ALARM_SOUND, null)
        set(value) = prefs.edit {
            if (value == null) remove(KEY_ALARM_SOUND) else putString(KEY_ALARM_SOUND, value)
        }

    var vibrate: Boolean
        get() = prefs.getBoolean(KEY_VIBRATE, true)
        set(value) = prefs.edit { putBoolean(KEY_VIBRATE, value) }

    /** Fade the alarm sound in over [FADE_IN_MS] instead of starting at full volume. */
    var gradualVolume: Boolean
        get() = prefs.getBoolean(KEY_GRADUAL_VOLUME, true)
        set(value) = prefs.edit { putBoolean(KEY_GRADUAL_VOLUME, value) }

    /** Stop the sound after this many minutes without interaction (0 = never). */
    var silenceAfterMinutes: Int
        get() = prefs.getInt(KEY_SILENCE_AFTER, 10)
        set(value) = prefs.edit { putInt(KEY_SILENCE_AFTER, value) }

    /** Snooze length used by the notification's Snooze action. */
    var defaultSnoozeMinutes: Int
        get() = prefs.getInt(KEY_DEFAULT_SNOOZE, 5)
        set(value) = prefs.edit { putInt(KEY_DEFAULT_SNOOZE, value) }

    /** Setup suggestions the user chose to hide on the main screen. */
    var hiddenSetupItems: Set<String>
        get() = prefs.getStringSet(KEY_HIDDEN_SETUP, emptySet()) ?: emptySet()
        set(value) = prefs.edit { putStringSet(KEY_HIDDEN_SETUP, value) }

    /** Whether the calendar permission was requested at least once (to detect "don't ask again"). */
    var calendarPermissionRequested: Boolean
        get() = prefs.getBoolean(KEY_CALENDAR_REQUESTED, false)
        set(value) = prefs.edit { putBoolean(KEY_CALENDAR_REQUESTED, value) }

    var notificationPermissionRequested: Boolean
        get() = prefs.getBoolean(KEY_NOTIFICATIONS_REQUESTED, false)
        set(value) = prefs.edit { putBoolean(KEY_NOTIFICATIONS_REQUESTED, value) }

    companion object {
        const val FILE = "app_settings"
        const val MAX_EXTRA_REMINDER_MINUTES = 30
        const val FADE_IN_MS = 30_000L

        private const val KEY_USE_CALENDAR_REMINDERS = "use_calendar_reminders"
        private const val KEY_EXTRA_REMINDER_ENABLED = "extra_reminder_enabled"
        private const val KEY_EXTRA_REMINDER_MINUTES = "final_reminder_minutes"
        private const val KEY_INCLUDE_ALL_DAY = "include_all_day"
        private const val KEY_SELECTED_CALENDARS = "selected_calendars"
        private const val KEY_ALARM_SOUND = "alarm_sound"
        private const val KEY_VIBRATE = "vibrate"
        private const val KEY_GRADUAL_VOLUME = "gradual_volume"
        private const val KEY_SILENCE_AFTER = "silence_after_minutes"
        private const val KEY_DEFAULT_SNOOZE = "default_snooze_minutes"
        private const val KEY_HIDDEN_SETUP = "hidden_setup_items"
        private const val KEY_CALENDAR_REQUESTED = "calendar_permission_requested"
        private const val KEY_NOTIFICATIONS_REQUESTED = "notification_permission_requested"
    }
}

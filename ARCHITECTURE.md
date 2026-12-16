# Architecture

Single-module Android app (Kotlin, Jetpack Compose, WorkManager). No DI framework, no network.

```
app/src/main/java/me/tewodros/vibecalendaralarm/
├── App.kt                      Application: init store + channels, "reminder waiting" notification, first sync
├── data/
│   ├── CalendarRepository.kt   Reads CalendarContract (Instances, Reminders, Events, Calendars)
│   └── Settings.kt             User preferences (SharedPreferences "app_settings", the only backed-up file)
├── alarm/
│   ├── ReminderPlanner.kt      Pure logic: occurrences → triggers → due / stale / next time (unit-tested)
│   ├── AlarmStore.kt           Persistent state: active alarms, snoozes, handled triggers (+ StateFlows)
│   ├── AlarmEngine.kt          sync(): calendar → planner → store → ring → arm the single AlarmManager alarm
│   ├── AlarmReceiver.kt        The AlarmManager callback; runs sync(fromAlarm = true)
│   ├── SystemEventReceiver.kt  Boot, app update, time / time-zone / locale change, exact-alarm permission change
│   ├── SyncWorker.kt           Sync on calendar change (content-URI trigger) and every 15 minutes
│   ├── AlarmService.kt         Foreground service that rings (sound, vibration, full-screen notification)
│   ├── AlarmRinger.kt          MediaPlayer with fade-in, vibration, audio focus, wake lock
│   ├── AlarmNotifications.kt   Channels and notifications (ringing, waiting, fallback)
│   └── NotificationActionReceiver.kt  Snooze / Dismiss buttons on notifications
├── ui/
│   ├── MainActivity.kt         Setup checklist, next alarm, upcoming events (MainViewModel)
│   ├── AlarmActivity.kt        Full-screen ringing screen (shows over the lock screen)
│   ├── SettingsActivity.kt     Settings
│   └── Format.kt, theme/
└── util/Permissions.kt         Permission checks and the system screens that grant them
```

## Scheduling model

The app never schedules one AlarmManager alarm per reminder. Instead:

1. `AlarmEngine.sync()` reads every occurrence from 1 day ago to 31 days ahead (recurring events are expanded
   by `CalendarContract.Instances`), skipping cancelled, declined and deleted events and unselected calendars.
2. `ReminderPlanner` turns them into triggers. A trigger is identified by
   `eventId@occurrenceStart#minutesBefore`, so every occurrence of a recurring event and every reminder offset is
   distinct, and moving an event creates new triggers automatically.
3. Triggers whose time has passed and that are not in the store's *handled* set are **due** if the event has not
   started yet, or if they are at most 15 minutes late; otherwise they are **stale** and marked handled silently.
4. Due triggers are grouped per occurrence and added to `AlarmStore.active`; the foreground service starts ringing.
5. One exact alarm (`setExactAndAllowWhileIdle`) is armed for the earliest future trigger or snooze.

Because the whole state is recomputed from the calendar every time, deleted or moved events can never ring
from a stale alarm, and nothing needs to be cancelled individually.

Only the AlarmManager callback starts the ringing service (that is the context in which Android allows a
background app to start a foreground service). Any other sync that finds something due simply arms the alarm
for "now".

On first run (and after changing reminder settings) triggers already in the past are marked handled, so
installing the app or changing a setting does not replay old reminders.

## Ringing

`AlarmStore.active` is the single source of truth. The service, the alarm screen, the notifications and the main
screen all observe it; Dismiss / Snooze just write to it. The store is written synchronously, so decisions survive
the process being killed. The service stops itself when the list is empty or ringing was silenced; the app then
keeps a quiet "reminder waiting" notification until the user dismisses everything.

`AlarmActivity` lives in its own task (`taskAffinity`), so it can be reached from Recents while an alarm is active
and closing it never brings the main screen forward. Back moves it to the background without dismissing.

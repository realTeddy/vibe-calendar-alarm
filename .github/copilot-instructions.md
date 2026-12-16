# Instructions for AI coding agents

Read [ARCHITECTURE.md](../ARCHITECTURE.md) first. Key rules:

- Package and source folder: `me.tewodros.vibecalendaralarm` (`app/src/main/java/me/tewodros/vibecalendaralarm`).
- UI is Jetpack Compose with Material 3. There is no DI framework; classes take a `Context`.
- **Never schedule one AlarmManager alarm per reminder.** All scheduling goes through `AlarmEngine.sync()`,
  which arms a single alarm for the next trigger. After changing anything that affects which reminders exist,
  call `AlarmEngine.requestSync(context)` (`skipPastReminders = true` for settings changes).
- `AlarmStore` is the source of truth for ringing / snoozed alarms. UI and notifications observe its flows and
  write user decisions to it; never keep alarm state only in an Activity.
- Only `AlarmReceiver` (sync with `fromAlarm = true`) may start `AlarmService`.
- Keep `ReminderPlanner` free of Android dependencies and covered by `ReminderPlannerTest`.
- Before finishing: `./gradlew assembleDebug testDebugUnitTest lintDebug`.

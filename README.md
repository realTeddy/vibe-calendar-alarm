# Vibe Calendar Alarm

Turns your calendar reminders into real alarms: a full-screen, ringing alarm that shows over the
lock screen and keeps ringing until you dismiss or snooze it.

- Works with every calendar on the phone (Google, Exchange, Samsung, local…), including recurring events.
- Rings for the reminders you set on each event, plus an optional extra reminder (default: 1 minute before every event).
- Full-screen alarm over the lock screen; a heads-up notification with Snooze / Dismiss while you use the phone
  (or the full alarm screen too, if you allow "Show over other apps").
- Several reminders at once are shown together; each can be snoozed or dismissed on its own.
- Gentle 30-second fade-in, vibration, your choice of alarm sound, and an automatic stop after a configurable time.
- Leaving the alarm screen never loses the alarm: it stays in the notification shade (and Recents) until you deal with it.
- Survives reboots, app updates, time-zone changes and the app being killed.
- No network access, no analytics. Calendar data never leaves the phone.

Requires Android 8.0 (API 26) or newer.

## Setup

Open the app. The main screen lists anything that still needs to be allowed:

| Item | Why | Needed |
|------|-----|--------|
| Calendar access | Read events and their reminders | Required |
| Notifications | The alarm is a full-screen notification | Required |
| Alarms & reminders | Exact timing (asked on Android 12 only; automatic on 13+) | Required |
| Full-screen alarms | Take over the lock screen (Android 14+ can turn this off) | Required |
| Battery optimization off | Some manufacturers kill background apps | Recommended |
| Show over other apps | Pop the alarm screen up while you use the phone | Optional |

Then use **Settings → Test alarm** and lock the phone to check that everything works on your device.

## Settings

- **Event reminders** – ring for each reminder set on the event in your calendar app.
- **Extra reminder** – also ring N minutes before (or at the start of) every timed event.
- **All-day events** – ring for reminders on all-day events (off by default).
- **Calendars** – which calendars may ring (default: the calendars visible in your calendar app).
- **Sound, Vibrate, Gradually increase volume, Stop ringing after, Notification snooze length.**

Declined and cancelled events never ring.

## How it works

See [ARCHITECTURE.md](ARCHITECTURE.md). In short: the app keeps exactly one `AlarmManager` alarm armed for the
next reminder. When it fires, it re-reads the calendar, rings whatever is due through a foreground service,
and arms the next one. The same sync runs when the calendar changes, after boot, and every 15 minutes as a safety net.

## Build

```bash
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest    # unit tests
./gradlew lintDebug
```

Needs JDK 17+ and the Android SDK (platform 36). Release builds are signed when `app/keystore.jks`
(or `-PKEYSTORE_FILE=…`) exists, with `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD` in the environment.

## Troubleshooting

- **No alarm at all:** open the app and fix every item on the main screen, then try **Test alarm**.
- **Alarm late or missing on Samsung / Xiaomi / Huawei / OnePlus:** turn off battery optimization for the app and
  allow it to run in the background / auto-start (see [dontkillmyapp.com](https://dontkillmyapp.com)).
- **Only a small notification while using the phone:** allow **Show over other apps**.
- **An event does not appear:** check that its calendar is selected under **Settings → Calendars** and that it is
  synced in your calendar app.

## License

MIT – see [LICENSE](LICENSE).

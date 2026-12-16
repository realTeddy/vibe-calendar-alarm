# Permissions

| Permission | Why |
|------------|-----|
| `READ_CALENDAR` | Read events, their reminders and the list of calendars. Nothing is written to the calendar. |
| `USE_EXACT_ALARM` (Android 13+) / `SCHEDULE_EXACT_ALARM` (Android 12) | Ring at the exact reminder time. Without it Android may delay alarms by minutes. |
| `POST_NOTIFICATIONS` | The alarm is shown as a notification (full-screen when locked). Without it no alarm can appear. |
| `USE_FULL_SCREEN_INTENT` | Show the alarm screen over the lock screen. Android 14+ lets the user revoke it. |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SYSTEM_EXEMPTED`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | Keep ringing reliably while the alarm is active (system-exempted type on Android 14+, media playback before). |
| `WAKE_LOCK` | Keep the CPU awake while ringing. |
| `VIBRATE` | Vibrate while ringing (can be turned off in Settings). |
| `RECEIVE_BOOT_COMPLETED` | Re-arm the next alarm after a reboot. |
| `SYSTEM_ALERT_WINDOW` (optional) | Open the alarm screen while the phone is in use instead of showing a heads-up notification. |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` (optional) | Let the user exempt the app from battery optimization, which some manufacturers need for reliable alarms. |

The app has no internet permission. Calendar data never leaves the device.

**Google Play note:** `USE_EXACT_ALARM` and `USE_FULL_SCREEN_INTENT` are restricted to apps whose core function is
an alarm or calendar, which this app is; the Play Console declaration form must say so.

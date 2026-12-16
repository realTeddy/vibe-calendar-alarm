# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.0.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

Rewrite of the scheduling and alarm code.

### Fixed
- Tapping **Dismiss** sometimes did nothing: two reminders of the same event were shown as one card but stored
  as two alarms, so dismissing removed only one and the card stayed; the screen could also lose its update
  callback when it was recreated.
- Leaving the alarm screen (Home, Back, app switch) lost the alarm: it was excluded from Recents and had no
  notification. The alarm now rings from a foreground service with a full-screen notification and stays
  reachable from the notification and Recents until dismissed or snoozed.
- Alarms were not restored after a reboot (the boot receiver's `package:` data filter never matched `BOOT_COMPLETED`).
- Only one occurrence of a recurring event got an alarm (alarms were keyed by event id only).
- Moving an event did not move its alarm; deleted events could still ring; two different schedulers
  (UI and background worker) created duplicate alarms with different ids.
- Ringing state lived only in memory, so it vanished when Android killed the app.
- Alarm volume was scaled down twice (system alarm volume applied on top of the stream volume).
- All-day events rang at UTC midnight (e.g. 7 PM the day before in New York).
- On Android 10+ the alarm screen could not open from the background unless "Display over other apps" was
  granted; on Android 14+ full-screen notifications were not requested; notification permission was never asked.
- A background worker woke the phone every minute, around the clock.
- Release builds could not be configured without a keystore; malformed backup rules XML; `gradlew` not executable.

### Added
- Settings: use the event's own reminders, extra reminder on/off and timing (0–30 min), all-day events,
  calendar selection, alarm sound, vibration, fade-in, stop ringing after, notification snooze length.
- Test alarm, "Dismiss all", snooze choices from 1 minute to 2 hours, notification Snooze / Dismiss buttons.
- Main screen shows what still needs to be allowed, the next alarm and upcoming events with their reminders,
  and refreshes when the calendar changes.
- Declined and cancelled events are skipped; e-mail/SMS-only reminders do not ring.

### Changed
- Minimum Android version is now 8.0 (API 26).
- UI rewritten in Jetpack Compose with Material 3 and dynamic colour; follows the system dark mode.
- Removed Hilt, ktlint/detekt/jacoco/Sonar configuration and the screenshot/debug modes.

## [1.0.0] - 2025-09-20

### 🎉 Initial Release
This is the first open source release of Full Screen Calendar Reminder.

### ✨ Added
- **Core Functionality**
  - Automatic 1-minute reminders for all calendar events
  - Full-screen reminder alerts with gradual audio fade-in
  - Support for all calendar providers (Google, Exchange, Samsung, etc.)
  - Proper handling of recurring events through Android's Instances API
  - Background monitoring with 1-minute intervals using WorkManager

- **Calendar Integration**
  - Read access to all calendar events across multiple accounts
  - Efficient caching system (30-second event cache, 5-minute calendar list cache)
  - 30-day lookahead for upcoming events
  - Compatible with Android's CalendarContract API

- **User Interface**
  - Clean, Material Design-compliant interface
  - Event list display with calendar color coding
  - Permission management and setup guidance
  - Battery optimization guidance for reliable operation

- **Background Processing**
  - WorkManager-based reliable background monitoring
  - AlarmManager integration for precise reminder scheduling
  - Boot receiver for automatic restart after device reboot
  - Doze mode and battery optimization compatibility

- **Security & Privacy**
  - Local-only data processing (no network access)
  - Minimal permission requirements
  - Transparent open source codebase
  - No data collection or external transmission

### 🛠️ Technical Features
- **Architecture**: MVVM pattern with dependency injection concepts
- **Language**: Kotlin 2.0.21 with modern coroutines
- **Compatibility**: Android 5.0+ (API 21) to Android 14+ (API 34)
- **Dependencies**: Minimal external dependencies focused on Android Jetpack
- **Build System**: Gradle with Kotlin DSL

### 📱 Supported Platforms
- **Android Versions**: 5.0 (API 21) through 14+ (API 34)
- **Calendar Providers**: Google Calendar, Microsoft Exchange, Samsung Calendar, any CalendarContract-compatible provider
- **Device Types**: Phones and tablets with calendar access

### 🔧 Development Environment
- **Build Tools**: Gradle 8.7, Android Gradle Plugin 8.5.2
- **Target SDK**: 34 (Android 14)
- **Minimum SDK**: 21 (Android 5.0)
- **Compile SDK**: 34

### 📚 Documentation
- Comprehensive README with installation and usage instructions
- Contributing guidelines for developers
- Architecture documentation explaining system design
- Build and deployment guide
- Privacy policy and security documentation
- GitHub issue templates and pull request guidelines

---

## Version History Format

### Types of Changes
- **Added** for new features
- **Changed** for changes in existing functionality
- **Deprecated** for soon-to-be removed features
- **Removed** for now removed features
- **Fixed** for any bug fixes
- **Security** for vulnerability fixes

### Semantic Versioning
- **MAJOR** version for incompatible API changes
- **MINOR** version for backwards-compatible functionality additions
- **PATCH** version for backwards-compatible bug fixes

### Release Links
[Unreleased]: https://github.com/realTeddy/FullScreenCalenderReminer/compare/v1.0.0...HEAD
[1.0.0]: https://github.com/realTeddy/FullScreenCalenderReminer/releases/tag/v1.0.0
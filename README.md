# Prayer AOD

A lightweight, 100% offline **Always-On Display (AOD)** Android app built with **Kotlin & Jetpack Compose** that displays daily **Islamic prayer times**, an **iOS-inspired tall outline Liquid Glass clock**, battery status, monochrome notification icons, and media playback controls on a pure `#000000` AMOLED screen.

---

## Screenshots

<p align="center">
  <img src="docs/screenshots/aod.jpg" alt="AOD Screen" width="210" />
  <img src="docs/screenshots/home.jpg" alt="Home & Permissions" width="210" />
  <img src="docs/screenshots/prayers.jpg" alt="Prayer Times & Location" width="210" />
  <img src="docs/screenshots/power.jpg" alt="Power & Schedule" width="210" />
</p>

---

## Features

- **Pure `#000000` AMOLED Display:** Minimal lit pixels, 1-minute static `ACTION_TIME_TICK` updates (zero 60fps animations), and automatic minute-by-minute **burn-in pixel shifting**.
- **iOS-Inspired Outline Liquid Glass Clock:** Tall condensed numerals with circular colon dots and frosted-glass stroke/gradient fill.
- **All 5 Daily Prayer Timings (100% Offline):**
  - Astronomical calculation in pure Kotlin ([`PrayerCalculator`](app/src/main/kotlin/com/prayertimes/aod/data/PrayerCalculator.kt)) with **no `INTERNET` permission**.
  - Supports **MWL**, **ISNA**, **Umm al-Qura**, **Karachi**, **Egyptian**, and **Moonsighting** calculation methods, plus **Standard (Shafi/Maliki/Hanbali)** and **Hanafi** Asr.
  - Highlights the currently active prayer.
  - Supports **Auto (Coarse)** city detection or offline **Manual City** presets.
- **Notification Icons & Music Controls:**
  - Displays monochrome notification `smallIcon` silhouettes via `NotificationListenerService` without ever reading or storing message text.
  - Minimal media control bar (title, artist, album art thumbnail, Previous / Play-Pause / Next) when audio is playing.
- **Smart Power Management:**
  - **Auto Brightness (`TYPE_LIGHT`)** or manual brightness slider (`25%–100%`).
  - **Pocket Mode (`TYPE_PROXIMITY`)** with 3-near / 2-far debouncing.
  - **Active Schedule** window (supports daytime and overnight ranges).
  - **Display Power Modes:** *Always On* or *20s Timeout* (goes pure black and sleeps after 20s, waking for 20s when new notifications arrive).

---

## Privacy & Permissions

**Prayer AOD has no `INTERNET` permission** — all prayer calculations, settings, and diagnostics stay strictly on your device.

| Permission | Purpose | Required? |
| :--- | :--- | :--- |
| `SYSTEM_ALERT_WINDOW` | Launch AOD when screen turns off | Recommended |
| `USE_FULL_SCREEN_INTENT` | Wake lock screen on Android 14+ | Recommended |
| `BIND_NOTIFICATION_LISTENER_SERVICE` | Screen-off listener, notification icons, & media controls | Required for auto-trigger & icons |
| `ACCESS_COARSE_LOCATION` | Auto-detect city for prayer times | Optional (can pick city manually) |

---

## OEM Setup Tips (Honor / Huawei / Xiaomi / Samsung)

Aggressive OEM battery managers may kill background services on screen-off unless exempted:
- **Honor (MagicOS):** *Settings → Apps → App launch → Prayer AOD → Manage manually* (enable **Auto-launch**, **Secondary launch**, and **Run in background**), turn off built-in AOD, and lock the app in Recents.
- **Xiaomi (MIUI/HyperOS):** Enable *Autostart* and set Battery saver to *No restrictions*.
- **Samsung (OneUI):** Set Battery to *Unrestricted* and disable *Put unused apps to sleep*.

---

## Building from Source

```bash
./gradlew test assembleDebug
```

For a minified release APK:
```bash
./gradlew assembleRelease
```

Requirements: JDK 17+, Android SDK 36 (`minSdk 26`, `targetSdk 36`).

---

## License

Released under the [MIT License](LICENSE).

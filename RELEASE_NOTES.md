# Prayer AOD v2.4

### Highlights
- **System-Bound Screen-Off Monitoring:** Hosted `ACTION_SCREEN_OFF` and `DisplayManager.DisplayListener` inside `AodNotificationListener` with self-heal on listener reconnect and a 10-minute `AlarmManager` keepalive heartbeat.
- **Pure `#000000` AMOLED AOD Screen:** Tall outline Liquid Glass clock, all 5 daily prayers with current prayer highlight, battery percentage/charging indicator, monochrome notification `smallIcon`s, and burn-in pixel shifting.
- **100% Offline Prayer Calculation:** Pure Kotlin astronomical calculator supporting MWL, ISNA, Umm al-Qura, Karachi, Egyptian, and Moonsighting methods + Standard/Hanafi Asr, with Auto (Coarse) or Manual City selection.
- **Media Controls:** Minimal AOD player with album art thumbnail and Previous / Play-Pause / Next controls via `MediaSessionManager`.
- **Smart Power & Timeout:**
  - Auto Brightness (`Sensor.TYPE_LIGHT`) with perceptible quadratic curve (`0.01..0.60`) and manual slider fallback.
  - Debounced Pocket Mode (`Sensor.TYPE_PROXIMITY`, 3 near / 2 far).
  - Active Schedule window enforced across all launch paths and `TIME_TICK`.
  - **20s Timeout Mode:** Transitions to pure `#000000` black without flashing the lock screen, sleeps until unlock, and wakes for 20s on new notifications.
- **Diagnostics:** Persisted 30-event ring buffer (`AodEventLog`) with Copy / Share buttons on the Home tab.

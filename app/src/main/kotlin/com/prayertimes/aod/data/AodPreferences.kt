package com.prayertimes.aod.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalTime

enum class DisplayPowerMode(val displayName: String) {
    ALWAYS_ON("Always On (1-Min Static Tick)"),
    TIMEOUT_20S("20s Timeout (On Tap / Notification)")
}

enum class LocationMode {
    AUTO_COARSE,
    MANUAL
}

data class AodSettings(
    val aodEnabled: Boolean = false,
    val displayPowerMode: DisplayPowerMode = DisplayPowerMode.ALWAYS_ON,
    val autoBrightnessEnabled: Boolean = true,
    val brightnessPercent: Int = 55,
    val lastAutoBrightnessFraction: Float = -1f,
    val suppressNextScreenOff: Boolean = false,
    val timeoutCooldownUntilMs: Long = 0L,
    val showNotificationIcons: Boolean = true,
    val pocketModeEnabled: Boolean = true,
    val scheduleEnabled: Boolean = true,
    val scheduleStartMinutes: Int = 5 * 60,       // 05:00
    val scheduleEndMinutes: Int = 23 * 60 + 30,   // 23:30
    val locationMode: LocationMode = LocationMode.MANUAL,
    val cityName: String = "London, UK",
    val latitude: Double = 51.5074,
    val longitude: Double = -0.1278,
    val calculationMethod: CalculationMethod = CalculationMethod.MWL,
    val asrMethod: AsrJuristicMethod = AsrJuristicMethod.STANDARD
) {
    fun isWithinSchedule(now: LocalTime = LocalTime.now()): Boolean {
        if (!scheduleEnabled) return true
        val currentMinutes = now.hour * 60 + now.minute
        return if (scheduleStartMinutes <= scheduleEndMinutes) {
            currentMinutes in scheduleStartMinutes..scheduleEndMinutes
        } else {
            // Overnight window (e.g. 22:00 - 06:00)
            currentMinutes >= scheduleStartMinutes || currentMinutes <= scheduleEndMinutes
        }
    }

    fun formatScheduleWindow(): String {
        val sh = (scheduleStartMinutes / 60).coerceIn(0, 23)
        val sm = (scheduleStartMinutes % 60).coerceIn(0, 59)
        val eh = (scheduleEndMinutes / 60).coerceIn(0, 23)
        val em = (scheduleEndMinutes % 60).coerceIn(0, 59)
        return String.format(java.util.Locale.US, "%02d:%02d-%02d:%02d", sh, sm, eh, em)
    }
}

class AodPreferences private constructor(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("prayer_aod_prefs", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AodSettings> = _settings.asStateFlow()

    private fun load(): AodSettings = AodSettings(
        aodEnabled = prefs.getBoolean(KEY_AOD_ENABLED, false),
        displayPowerMode = DisplayPowerMode.entries.getOrElse(
            prefs.getInt(KEY_POWER_MODE, 0)
        ) { DisplayPowerMode.ALWAYS_ON },
        autoBrightnessEnabled = prefs.getBoolean(KEY_AUTO_BRIGHTNESS, true),
        brightnessPercent = prefs.getInt(KEY_BRIGHTNESS, 55).coerceIn(25, 100),
        lastAutoBrightnessFraction = prefs.getFloat(KEY_LAST_AUTO_FRACTION, -1f),
        suppressNextScreenOff = prefs.getBoolean(KEY_SUPPRESS_NEXT_SCREEN_OFF, false),
        timeoutCooldownUntilMs = prefs.getLong(KEY_TIMEOUT_COOLDOWN_UNTIL, 0L),
        showNotificationIcons = prefs.getBoolean(KEY_SHOW_NOTIFS, true),
        pocketModeEnabled = prefs.getBoolean(KEY_POCKET_MODE, true),
        scheduleEnabled = prefs.getBoolean(KEY_SCHEDULE_ENABLED, true),
        scheduleStartMinutes = prefs.getInt(KEY_SCHEDULE_START, 5 * 60),
        scheduleEndMinutes = prefs.getInt(KEY_SCHEDULE_END, 23 * 60 + 30),
        locationMode = LocationMode.entries.getOrElse(
            prefs.getInt(KEY_LOCATION_MODE, LocationMode.MANUAL.ordinal)
        ) { LocationMode.MANUAL },
        cityName = prefs.getString(KEY_CITY_NAME, "London, UK") ?: "London, UK",
        latitude = java.lang.Double.longBitsToDouble(
            prefs.getLong(KEY_LATITUDE, java.lang.Double.doubleToRawLongBits(51.5074))
        ),
        longitude = java.lang.Double.longBitsToDouble(
            prefs.getLong(KEY_LONGITUDE, java.lang.Double.doubleToRawLongBits(-0.1278))
        ),
        calculationMethod = CalculationMethod.entries.getOrElse(
            prefs.getInt(KEY_CALC_METHOD, 0)
        ) { CalculationMethod.MWL },
        asrMethod = AsrJuristicMethod.entries.getOrElse(
            prefs.getInt(KEY_ASR_METHOD, 0)
        ) { AsrJuristicMethod.STANDARD }
    )

    fun update(transform: (AodSettings) -> AodSettings) {
        updateInternal(transform, synchronous = false)
    }

    fun updateSync(transform: (AodSettings) -> AodSettings) {
        updateInternal(transform, synchronous = true)
    }

    private fun updateInternal(transform: (AodSettings) -> AodSettings, synchronous: Boolean) {
        val updated = transform(_settings.value)
        _settings.value = updated
        val editor = prefs.edit()
            .putBoolean(KEY_AOD_ENABLED, updated.aodEnabled)
            .putInt(KEY_POWER_MODE, updated.displayPowerMode.ordinal)
            .putBoolean(KEY_AUTO_BRIGHTNESS, updated.autoBrightnessEnabled)
            .putInt(KEY_BRIGHTNESS, updated.brightnessPercent)
            .putFloat(KEY_LAST_AUTO_FRACTION, updated.lastAutoBrightnessFraction)
            .putBoolean(KEY_SUPPRESS_NEXT_SCREEN_OFF, updated.suppressNextScreenOff)
            .putLong(KEY_TIMEOUT_COOLDOWN_UNTIL, updated.timeoutCooldownUntilMs)
            .putBoolean(KEY_SHOW_NOTIFS, updated.showNotificationIcons)
            .putBoolean(KEY_POCKET_MODE, updated.pocketModeEnabled)
            .putBoolean(KEY_SCHEDULE_ENABLED, updated.scheduleEnabled)
            .putInt(KEY_SCHEDULE_START, updated.scheduleStartMinutes)
            .putInt(KEY_SCHEDULE_END, updated.scheduleEndMinutes)
            .putInt(KEY_LOCATION_MODE, updated.locationMode.ordinal)
            .putString(KEY_CITY_NAME, updated.cityName)
            .putLong(KEY_LATITUDE, java.lang.Double.doubleToRawLongBits(updated.latitude))
            .putLong(KEY_LONGITUDE, java.lang.Double.doubleToRawLongBits(updated.longitude))
            .putInt(KEY_CALC_METHOD, updated.calculationMethod.ordinal)
            .putInt(KEY_ASR_METHOD, updated.asrMethod.ordinal)
        if (synchronous) {
            editor.commit()
        } else {
            editor.apply()
        }
    }

    companion object {
        @Volatile
        private var instance: AodPreferences? = null

        fun getInstance(context: Context): AodPreferences =
            instance ?: synchronized(this) {
                instance ?: AodPreferences(context).also { instance = it }
            }

        private const val KEY_AOD_ENABLED = "aod_enabled"
        private const val KEY_POWER_MODE = "power_mode"
        private const val KEY_AUTO_BRIGHTNESS = "auto_brightness"
        private const val KEY_BRIGHTNESS = "brightness"
        private const val KEY_LAST_AUTO_FRACTION = "last_auto_fraction"
        private const val KEY_SUPPRESS_NEXT_SCREEN_OFF = "suppress_next_screen_off"
        private const val KEY_TIMEOUT_COOLDOWN_UNTIL = "timeout_cooldown_until"
        private const val KEY_SHOW_NOTIFS = "show_notifs"
        private const val KEY_POCKET_MODE = "pocket_mode"
        private const val KEY_SCHEDULE_ENABLED = "schedule_enabled"
        private const val KEY_SCHEDULE_START = "schedule_start"
        private const val KEY_SCHEDULE_END = "schedule_end"
        private const val KEY_LOCATION_MODE = "location_mode"
        private const val KEY_CITY_NAME = "city_name"
        private const val KEY_LATITUDE = "latitude"
        private const val KEY_LONGITUDE = "longitude"
        private const val KEY_CALC_METHOD = "calc_method"
        private const val KEY_ASR_METHOD = "asr_method"
    }
}

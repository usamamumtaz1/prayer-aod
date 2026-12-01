package com.prayertimes.aod.ui.main

import android.annotation.SuppressLint
import android.app.Application
import android.app.NotificationManager
import android.content.ComponentName
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.prayertimes.aod.data.AodEventLog
import com.prayertimes.aod.data.AodPreferences
import com.prayertimes.aod.data.AodSettings
import com.prayertimes.aod.data.AsrJuristicMethod
import com.prayertimes.aod.data.CalculationMethod
import com.prayertimes.aod.data.CityPreset
import com.prayertimes.aod.data.DailyPrayerTimes
import com.prayertimes.aod.data.DisplayPowerMode
import com.prayertimes.aod.data.LocationMode
import com.prayertimes.aod.data.PrayerCalculator
import com.prayertimes.aod.service.AodMonitorService
import com.prayertimes.aod.service.AodNotificationListener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

data class PermissionStatus(
    val notificationsEnabled: Boolean = false,
    val fullScreenIntentGranted: Boolean = false,
    val overlayGranted: Boolean = false,
    val notificationAccessGranted: Boolean = false,
    val batteryUnrestricted: Boolean = false
)

data class MainUiState(
    val settings: AodSettings = AodSettings(),
    val prayerTimes: DailyPrayerTimes = PrayerCalculator.calculate(
        date = LocalDate.now(),
        latitude = 51.5074,
        longitude = -0.1278
    ),
    val permissions: PermissionStatus = PermissionStatus(),
    val isServiceRunning: Boolean = false,
    val eventLog: List<String> = emptyList(),
    val locationStatusMessage: String? = null
)

class MainScreenViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = AodPreferences.getInstance(application)
    private val _permissions = MutableStateFlow(readPermissions())
    private val _locationMessage = MutableStateFlow<String?>(null)

    init {
        AodEventLog.init(application)
    }

    val uiState: StateFlow<MainUiState> = combine(
        prefs.settings,
        _permissions,
        AodMonitorService.isRunning,
        AodEventLog.events,
        _locationMessage
    ) { settings, perms, running, events, locMsg ->
        val times = PrayerCalculator.calculate(
            date = LocalDate.now(),
            latitude = settings.latitude,
            longitude = settings.longitude,
            method = settings.calculationMethod,
            asrMethod = settings.asrMethod
        )
        MainUiState(
            settings = settings,
            prayerTimes = times,
            permissions = perms,
            isServiceRunning = running,
            eventLog = events,
            locationStatusMessage = locMsg
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MainUiState(permissions = readPermissions())
    )

    fun refreshPermissions() {
        _permissions.value = readPermissions()
        AodEventLog.reload(getApplication())
    }

    fun setAodEnabled(enabled: Boolean) {
        prefs.update { it.copy(aodEnabled = enabled) }
        AodMonitorService.syncServiceState(getApplication(), enabled)
    }

    fun setDisplayPowerMode(mode: DisplayPowerMode) {
        // Re-arm screen-off trigger when power mode changes
        prefs.update { it.copy(displayPowerMode = mode, suppressNextScreenOff = false) }
    }

    fun setAutoBrightnessEnabled(enabled: Boolean) {
        prefs.update { it.copy(autoBrightnessEnabled = enabled) }
    }

    fun setBrightness(percent: Int) {
        prefs.update { it.copy(brightnessPercent = percent.coerceIn(25, 100)) }
    }

    fun setShowNotificationIcons(show: Boolean) {
        prefs.update { it.copy(showNotificationIcons = show) }
    }

    fun setPocketModeEnabled(enabled: Boolean) {
        prefs.update { it.copy(pocketModeEnabled = enabled) }
    }

    fun setScheduleEnabled(enabled: Boolean) {
        prefs.update { it.copy(scheduleEnabled = enabled) }
    }

    fun setScheduleStart(minutesFromMidnight: Int) {
        prefs.update { it.copy(scheduleStartMinutes = minutesFromMidnight) }
    }

    fun setScheduleEnd(minutesFromMidnight: Int) {
        prefs.update { it.copy(scheduleEndMinutes = minutesFromMidnight) }
    }

    fun setCalculationMethod(method: CalculationMethod) {
        prefs.update { it.copy(calculationMethod = method) }
    }

    fun setAsrMethod(method: AsrJuristicMethod) {
        prefs.update { it.copy(asrMethod = method) }
    }

    fun selectManualCity(city: CityPreset) {
        prefs.update {
            it.copy(
                locationMode = LocationMode.MANUAL,
                cityName = city.name,
                latitude = city.latitude,
                longitude = city.longitude
            )
        }
        _locationMessage.value = null
    }

    fun setLocationMode(mode: LocationMode) {
        prefs.update { it.copy(locationMode = mode) }
    }

    @SuppressLint("MissingPermission")
    fun detectCoarseLocation() {
        viewModelScope.launch(Dispatchers.IO) {
            val ctx = getApplication<Application>()
            val lm = ctx.getSystemService(LocationManager::class.java)
            val location: Location? = runCatching {
                lm?.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                    ?: lm?.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER)
            }.getOrNull()

            if (location == null) {
                _locationMessage.value = "No cached coarse location found; select a city manually."
                return@launch
            }

            val cityName = resolveCityName(ctx, location.latitude, location.longitude)
            prefs.update {
                it.copy(
                    locationMode = LocationMode.AUTO_COARSE,
                    cityName = cityName,
                    latitude = location.latitude,
                    longitude = location.longitude
                )
            }
            _locationMessage.value = "Updated to $cityName"
        }
    }

    private fun resolveCityName(ctx: Application, lat: Double, lon: Double): String {
        return runCatching {
            val geocoder = Geocoder(ctx, Locale.getDefault())
            @Suppress("DEPRECATION")
            val addresses = geocoder.getFromLocation(lat, lon, 1)
            val addr = addresses?.firstOrNull()
            val city = addr?.locality ?: addr?.subAdminArea ?: addr?.adminArea
            val country = addr?.countryCode
            if (!city.isNullOrBlank() && !country.isNullOrBlank()) "$city, $country"
            else if (!city.isNullOrBlank()) city
            else String.format(Locale.US, "%.2f, %.2f", lat, lon)
        }.getOrElse {
            String.format(Locale.US, "%.2f, %.2f", lat, lon)
        }
    }

    private fun readPermissions(): PermissionStatus {
        val ctx = getApplication<Application>()
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val notificationsEnabled = NotificationManagerCompat.from(ctx).areNotificationsEnabled()
        val fullScreenGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            nm?.canUseFullScreenIntent() ?: false
        } else {
            true
        }
        val overlay = Settings.canDrawOverlays(ctx)
        val notifListener = NotificationManagerCompat.getEnabledListenerPackages(ctx)
            .contains(ctx.packageName) ||
            isNotificationServiceEnabled(ctx)
        val pm = ctx.getSystemService(PowerManager::class.java)
        val batteryUnrestricted = pm?.isIgnoringBatteryOptimizations(ctx.packageName) ?: false
        return PermissionStatus(
            notificationsEnabled = notificationsEnabled,
            fullScreenIntentGranted = fullScreenGranted,
            overlayGranted = overlay,
            notificationAccessGranted = notifListener,
            batteryUnrestricted = batteryUnrestricted
        )
    }

    private fun isNotificationServiceEnabled(ctx: Application): Boolean {
        val flat = Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners")
            ?: return false
        val cn = ComponentName(ctx, AodNotificationListener::class.java).flattenToString()
        return flat.split(":").any { it.equals(cn, ignoreCase = true) }
    }
}

package com.prayertimes.aod.aod

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.prayertimes.aod.data.AodEventLog
import com.prayertimes.aod.data.AodPreferences
import com.prayertimes.aod.data.AodSettings
import com.prayertimes.aod.data.DisplayPowerMode
import com.prayertimes.aod.data.PrayerCalculator
import com.prayertimes.aod.service.AodNotificationListener
import com.prayertimes.aod.service.AodTrigger
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale
import kotlin.math.abs

class AodActivity : ComponentActivity(), SensorEventListener {

    private lateinit var preferences: AodPreferences
    private var sensorManager: SensorManager? = null
    private var proximitySensor: Sensor? = null
    private var lightSensor: Sensor? = null
    private var lightSensorRegistered = false
    private var loggedMissingLightSensor = false

    private var currentTime by mutableStateOf(LocalTime.now())
    private var currentDate by mutableStateOf(LocalDate.now())
    private var batteryLevel by mutableIntStateOf(100)
    private var isCharging by mutableStateOf(false)
    private var isInPocket by mutableStateOf(false)
    private var isTimedOut by mutableStateOf(false)
    private var pixelShiftTick by mutableIntStateOf(0)
    private var autoBrightnessFraction by mutableFloatStateOf(-1f)
    private var lastWindowBrightness = -1f
    private var lastLoggedAutoTarget = -1f
    private var nearConsecutiveCount = 0
    private var farConsecutiveCount = 0

    private val timeoutHandler = Handler(Looper.getMainLooper())
    private val timeoutRunnable = Runnable {
        if (preferences.settings.value.displayPowerMode == DisplayPowerMode.TIMEOUT_20S) {
            AodEventLog.logSync(this, "AOD finished (20s timeout)")
            // Turn screen pure #000000 black and release KEEP_SCREEN_ON so the bright
            // system lockscreen does not flash while Android puts the display to sleep.
            isTimedOut = true
            applyWindowBrightness(0.01f)
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            preferences.updateSync {
                it.copy(
                    suppressNextScreenOff = true,
                    timeoutCooldownUntilMs = System.currentTimeMillis() + 45_000L
                )
            }
        }
    }

    private val systemReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_TIME_TICK, Intent.ACTION_TIME_CHANGED -> {
                    currentTime = LocalTime.now()
                    currentDate = LocalDate.now()
                    pixelShiftTick = (pixelShiftTick + 1) % 8

                    val settings = preferences.settings.value
                    if (!settings.isWithinSchedule(currentTime)) {
                        AodEventLog.log(this@AodActivity, "AOD finished (schedule end)")
                        finish()
                    }
                }
                Intent.ACTION_BATTERY_CHANGED -> {
                    updateBatteryFromIntent(intent)
                }
                Intent.ACTION_USER_PRESENT -> {
                    preferences.updateSync {
                        it.copy(suppressNextScreenOff = false, timeoutCooldownUntilMs = 0L)
                    }
                    finish()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        preferences = AodPreferences.getInstance(this)
        AodEventLog.log(this, "AodActivity onCreate")

        sensorManager = getSystemService(SensorManager::class.java)
        proximitySensor = sensorManager?.getDefaultSensor(Sensor.TYPE_PROXIMITY)
        lightSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_LIGHT)

        val initialSettings = preferences.settings.value
        autoBrightnessFraction = initialSettings.lastAutoBrightnessFraction

        configureWindow(initialSettings)
        readInitialBattery()

        // Lifecycle-aware observation of settings while visible (slider, auto toggle, power mode)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                preferences.settings.collect { settings ->
                    syncLightSensorRegistration(settings)
                    applyEffectiveBrightness(settings, logManual = true)
                    scheduleTimeoutIfNeeded(settings.displayPowerMode)
                }
            }
        }

        setContent {
            val settings by preferences.settings.collectAsStateWithLifecycle()
            val activeIcons by AodNotificationListener.activeIcons.collectAsStateWithLifecycle()
            val activeMedia by AodNotificationListener.activeMedia.collectAsStateWithLifecycle()

            val prayerTimes = PrayerCalculator.calculate(
                date = currentDate,
                latitude = settings.latitude,
                longitude = settings.longitude,
                method = settings.calculationMethod,
                asrMethod = settings.asrMethod
            )

            val effectiveFraction = effectiveBrightnessFraction(settings)

            AodScreen(
                time = currentTime,
                date = currentDate,
                batteryPercent = batteryLevel,
                isCharging = isCharging,
                prayerTimes = prayerTimes,
                notificationIcons = if (settings.showNotificationIcons) activeIcons else emptyList(),
                mediaState = activeMedia,
                brightnessFraction = effectiveFraction,
                isInPocket = isInPocket || isTimedOut,
                pixelShiftTick = pixelShiftTick,
                onMediaPrevious = { AodNotificationListener.skipPrevious() },
                onMediaPlayPause = { AodNotificationListener.togglePlayPause() },
                onMediaNext = { AodNotificationListener.skipNext() },
                onDoubleTapDismiss = { finish() }
            )
        }
    }

    override fun onResume() {
        super.onResume()
        AodTrigger.cancelTriggerNotification(this)

        currentTime = LocalTime.now()
        currentDate = LocalDate.now()

        val settings = preferences.settings.value
        if (!settings.isWithinSchedule(currentTime)) {
            AodEventLog.log(this, "AOD finished (schedule end)")
            finish()
            return
        }

        AodEventLog.log(this, "Launched (AodActivity onResume)")

        isTimedOut = false
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        nearConsecutiveCount = 0
        farConsecutiveCount = 0

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        registerReceiver(systemReceiver, filter)

        if (settings.pocketModeEnabled) {
            proximitySensor?.let { sensor ->
                sensorManager?.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL)
            }
        }
        syncLightSensorRegistration(settings)
        applyEffectiveBrightness(settings, logManual = false)
        scheduleTimeoutIfNeeded(settings.displayPowerMode)
    }

    override fun onPause() {
        super.onPause()
        runCatching { unregisterReceiver(systemReceiver) }
        sensorManager?.unregisterListener(this)
        lightSensorRegistered = false
        timeoutHandler.removeCallbacks(timeoutRunnable)
        if (isTimedOut) {
            finish()
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_PROXIMITY -> {
                val maxRange = proximitySensor?.maximumRange ?: 5f
                val isNear = event.values[0] < maxRange
                if (isNear) {
                    nearConsecutiveCount++
                    farConsecutiveCount = 0
                    if (!isInPocket && nearConsecutiveCount >= 3) {
                        isInPocket = true
                        val mode = preferences.settings.value.displayPowerMode
                        if (mode != DisplayPowerMode.ALWAYS_ON) {
                            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                        }
                    }
                } else {
                    farConsecutiveCount++
                    nearConsecutiveCount = 0
                    if (isInPocket && farConsecutiveCount >= 2) {
                        isInPocket = false
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                }
            }
            Sensor.TYPE_LIGHT -> {
                val lux = event.values[0]
                val fraction = mapLuxToFraction(lux)
                autoBrightnessFraction = fraction
                preferences.update { it.copy(lastAutoBrightnessFraction = fraction) }

                val target = computeTargetBrightness(fraction)
                applyWindowBrightness(target)
                if (lastLoggedAutoTarget < 0f || abs(target - lastLoggedAutoTarget) > 0.02f) {
                    lastLoggedAutoTarget = target
                    AodEventLog.log(
                        this,
                        "Auto brightness lux=${lux.toInt()} target=${formatTarget(target)}"
                    )
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun syncLightSensorRegistration(settings: AodSettings) {
        if (settings.autoBrightnessEnabled) {
            val sensor = lightSensor
            if (sensor == null) {
                if (!loggedMissingLightSensor) {
                    loggedMissingLightSensor = true
                    AodEventLog.log(this, "No light sensor -> manual fallback")
                }
                return
            }
            if (!lightSensorRegistered) {
                sensorManager?.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL)
                lightSensorRegistered = true
            }
        } else if (lightSensorRegistered) {
            sensorManager?.unregisterListener(this, lightSensor)
            lightSensorRegistered = false
        }
    }

    private fun effectiveBrightnessFraction(settings: AodSettings): Float {
        val useAuto = settings.autoBrightnessEnabled && lightSensor != null && autoBrightnessFraction >= 0f
        return if (useAuto) {
            autoBrightnessFraction.coerceIn(0f, 1f)
        } else {
            (settings.brightnessPercent / 100f).coerceIn(0f, 1f)
        }
    }

    private fun applyEffectiveBrightness(settings: AodSettings, logManual: Boolean) {
        val fraction = effectiveBrightnessFraction(settings)
        val target = computeTargetBrightness(fraction)
        val changed = applyWindowBrightness(target)
        if (changed && logManual && (!settings.autoBrightnessEnabled || lightSensor == null)) {
            AodEventLog.log(
                this,
                "Brightness mode=manual slider=${settings.brightnessPercent} target=${formatTarget(target)}"
            )
        }
    }

    private fun computeTargetBrightness(fraction: Float): Float {
        val f = fraction.coerceIn(0f, 1f)
        return (f * f * 0.60f + 0.01f).coerceIn(0.01f, 0.60f)
    }

    private fun mapLuxToFraction(lux: Float): Float = when {
        lux < 10f -> 0.15f   // Dark room / bedtime
        lux < 80f -> 0.35f   // Dim indoor
        lux < 350f -> 0.65f  // Normal indoor
        else -> 1.0f         // Bright / outdoor
    }

    private fun configureWindow(initialSettings: AodSettings) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val initialTarget = computeTargetBrightness(effectiveBrightnessFraction(initialSettings))
        applyWindowBrightness(initialTarget)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    private fun applyWindowBrightness(target: Float): Boolean {
        val clamped = target.coerceIn(0.01f, 0.60f)
        if (lastWindowBrightness >= 0f && abs(clamped - lastWindowBrightness) < 0.002f) {
            return false
        }
        lastWindowBrightness = clamped

        val attrs = window.attributes
        attrs.screenBrightness = clamped
        window.attributes = attrs
        return true
    }

    private fun scheduleTimeoutIfNeeded(mode: DisplayPowerMode) {
        timeoutHandler.removeCallbacks(timeoutRunnable)
        if (mode == DisplayPowerMode.TIMEOUT_20S) {
            timeoutHandler.postDelayed(timeoutRunnable, 20_000L)
        }
    }

    private fun formatTarget(target: Float): String =
        String.format(Locale.US, "%.3f", target)

    private fun readInitialBattery() {
        val intent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        if (intent != null) updateBatteryFromIntent(intent)
    }

    private fun updateBatteryFromIntent(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        if (level >= 0 && scale > 0) {
            batteryLevel = (level * 100) / scale
        }
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
    }
}

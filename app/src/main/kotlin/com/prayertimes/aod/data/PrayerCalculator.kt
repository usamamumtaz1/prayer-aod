package com.prayertimes.aod.data

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tan

enum class CalculationMethod(
    val displayName: String,
    val shortName: String,
    val fajrAngle: Double,
    val ishaAngle: Double? = null,
    val ishaMinutesAfterMaghrib: Int? = null
) {
    MWL("Muslim World League (MWL)", "MWL", fajrAngle = 18.0, ishaAngle = 17.0),
    ISNA("ISNA (North America)", "ISNA", fajrAngle = 15.0, ishaAngle = 15.0),
    UMM_AL_QURA("Umm al-Qura (Makkah)", "Umm al-Qura", fajrAngle = 18.5, ishaMinutesAfterMaghrib = 90),
    KARACHI("Karachi (Univ. of Islamic Sciences)", "Karachi", fajrAngle = 18.0, ishaAngle = 18.0),
    EGYPTIAN("Egyptian General Authority", "Egyptian", fajrAngle = 19.5, ishaAngle = 17.5),
    MOONSIGHTING("Moonsighting Committee", "Moonsighting", fajrAngle = 18.0, ishaAngle = 18.0)
}

enum class AsrJuristicMethod(val displayName: String, val shadowFactor: Double) {
    STANDARD("Standard (Shafi, Maliki, Hanbali)", 1.0),
    HANAFI("Hanafi", 2.0)
}

enum class PrayerName(val displayName: String, val shortName: String) {
    FAJR("Fajr", "Fajr"),
    DHUHR("Dhuhr", "Dhuhr"),
    ASR("Asr", "Asr"),
    MAGHRIB("Maghrib", "Magh"),
    ISHA("Isha", "Isha")
}

data class DailyPrayerTimes(
    val fajr: LocalTime,
    val dhuhr: LocalTime,
    val asr: LocalTime,
    val maghrib: LocalTime,
    val isha: LocalTime
) {
    fun asList(): List<Pair<PrayerName, LocalTime>> = listOf(
        PrayerName.FAJR to fajr,
        PrayerName.DHUHR to dhuhr,
        PrayerName.ASR to asr,
        PrayerName.MAGHRIB to maghrib,
        PrayerName.ISHA to isha
    )

    /**
     * Returns the currently active prayer based on [now].
     * Before Fajr, Isha from the previous night is considered current.
     */
    fun currentPrayer(now: LocalTime): PrayerName = when {
        now.isBefore(fajr) -> PrayerName.ISHA
        now.isBefore(dhuhr) -> PrayerName.FAJR
        now.isBefore(asr) -> PrayerName.DHUHR
        now.isBefore(maghrib) -> PrayerName.ASR
        now.isBefore(isha) -> PrayerName.MAGHRIB
        else -> PrayerName.ISHA
    }
}

data class CityPreset(
    val name: String,
    val latitude: Double,
    val longitude: Double
)

object OfflineCities {
    val presets: List<CityPreset> = listOf(
        CityPreset("London, UK", 51.5074, -0.1278),
        CityPreset("Makkah, Saudi Arabia", 21.4225, 39.8262),
        CityPreset("Madinah, Saudi Arabia", 24.4672, 39.6112),
        CityPreset("Dubai, UAE", 25.2048, 55.2708),
        CityPreset("Istanbul, Turkey", 41.0082, 28.9784),
        CityPreset("Cairo, Egypt", 30.0444, 31.2357),
        CityPreset("Karachi, Pakistan", 24.8607, 67.0011),
        CityPreset("Lahore, Pakistan", 31.5204, 74.3587),
        CityPreset("Islamabad, Pakistan", 33.6844, 73.0479),
        CityPreset("Kuala Lumpur, Malaysia", 3.1390, 101.6869),
        CityPreset("Jakarta, Indonesia", -6.2088, 106.8456),
        CityPreset("New York, USA", 40.7128, -74.0060),
        CityPreset("Toronto, Canada", 43.6532, -79.3832),
        CityPreset("Paris, France", 48.8566, 2.3522),
        CityPreset("Berlin, Germany", 52.5200, 13.4050)
    )
}

/**
 * Pure Kotlin offline astronomical prayer time calculator.
 * Zero network calls, zero external dependencies.
 */
object PrayerCalculator {

    fun calculate(
        date: LocalDate,
        latitude: Double,
        longitude: Double,
        zoneId: ZoneId = ZoneId.systemDefault(),
        method: CalculationMethod = CalculationMethod.MWL,
        asrMethod: AsrJuristicMethod = AsrJuristicMethod.STANDARD
    ): DailyPrayerTimes {
        val offsetSeconds = zoneId.rules.getOffset(date.atTime(12, 0)).totalSeconds
        val timeZoneHours = offsetSeconds / 3600.0
        val jd = julianDate(date.year, date.monthValue, date.dayOfMonth) - longitude / (15.0 * 24.0)

        val dhuhrHours = computeMidDay(jd, longitude, timeZoneHours)
        val fajrHours = computeSunAngleTime(jd, latitude, longitude, timeZoneHours, method.fajrAngle, isMorning = true)
        val maghribHours = computeSunAngleTime(jd, latitude, longitude, timeZoneHours, 0.833, isMorning = false)
        val asrHours = computeAsrTime(jd, latitude, longitude, timeZoneHours, asrMethod.shadowFactor)

        val ishaHours = when {
            method.ishaMinutesAfterMaghrib != null -> maghribHours + method.ishaMinutesAfterMaghrib / 60.0
            method.ishaAngle != null -> computeSunAngleTime(
                jd, latitude, longitude, timeZoneHours, method.ishaAngle, isMorning = false
            )
            else -> maghribHours + 1.5
        }

        return DailyPrayerTimes(
            fajr = hoursToLocalTime(fajrHours),
            dhuhr = hoursToLocalTime(dhuhrHours),
            asr = hoursToLocalTime(asrHours),
            maghrib = hoursToLocalTime(maghribHours),
            isha = hoursToLocalTime(ishaHours)
        )
    }

    private fun computeMidDay(jd: Double, longitude: Double, timeZoneHours: Double): Double {
        val eqTime = equationOfTime(jd)
        return fixHour(12.0 - eqTime + timeZoneHours - longitude / 15.0)
    }

    private fun computeSunAngleTime(
        jd: Double,
        latitude: Double,
        longitude: Double,
        timeZoneHours: Double,
        angleDeg: Double,
        isMorning: Boolean
    ): Double {
        val decl = sunDeclination(jd)
        val noon = computeMidDay(jd, longitude, timeZoneHours)
        val t = hourAngle(latitude, decl, -angleDeg)
        return fixHour(if (isMorning) noon - t else noon + t)
    }

    private fun computeAsrTime(
        jd: Double,
        latitude: Double,
        longitude: Double,
        timeZoneHours: Double,
        shadowFactor: Double
    ): Double {
        val decl = sunDeclination(jd)
        val noon = computeMidDay(jd, longitude, timeZoneHours)
        val angleRad = atan(1.0 / (shadowFactor + tan(kotlin.math.abs(degToRad(latitude - decl)))))
        val t = hourAngle(latitude, decl, radToDeg(angleRad))
        return fixHour(noon + t)
    }

    private fun hourAngle(latitude: Double, declDeg: Double, altitudeDeg: Double): Double {
        val latRad = degToRad(latitude)
        val declRad = degToRad(declDeg)
        val altRad = degToRad(altitudeDeg)
        val cosH = (sin(altRad) - sin(latRad) * sin(declRad)) / (cos(latRad) * cos(declRad))
        val clamped = cosH.coerceIn(-1.0, 1.0)
        return radToDeg(acos(clamped)) / 15.0
    }

    private fun sunDeclination(jd: Double): Double {
        val d = jd - 2451545.0
        val g = fixAngle(357.529 + 0.98560028 * d)
        val q = fixAngle(280.459 + 0.98564736 * d)
        val l = fixAngle(q + 1.915 * sin(degToRad(g)) + 0.020 * sin(degToRad(2 * g)))
        val e = 23.439 - 0.00000036 * d
        return radToDeg(asin(sin(degToRad(e)) * sin(degToRad(l))))
    }

    private fun equationOfTime(jd: Double): Double {
        val d = jd - 2451545.0
        val g = fixAngle(357.529 + 0.98560028 * d)
        val q = fixAngle(280.459 + 0.98564736 * d)
        val l = fixAngle(q + 1.915 * sin(degToRad(g)) + 0.020 * sin(degToRad(2 * g)))
        val e = 23.439 - 0.00000036 * d
        val ra = radToDeg(atan2(cos(degToRad(e)) * sin(degToRad(l)), cos(degToRad(l)))) / 15.0
        return q / 15.0 - fixHour(ra)
    }

    private fun julianDate(year: Int, month: Int, day: Int): Double {
        var y = year
        var m = month
        if (m <= 2) {
            y -= 1
            m += 12
        }
        val a = floor(y / 100.0)
        val b = 2 - a + floor(a / 4.0)
        return floor(365.25 * (y + 4716)) + floor(30.6001 * (m + 1)) + day + b - 1524.5
    }

    private fun hoursToLocalTime(hours: Double): LocalTime {
        val fixed = fixHour(hours + 0.5 / 60.0) // round to nearest minute
        val h = floor(fixed).toInt().coerceIn(0, 23)
        val m = floor((fixed - h) * 60.0).toInt().coerceIn(0, 59)
        return LocalTime.of(h, m)
    }

    private fun degToRad(deg: Double): Double = deg * PI / 180.0
    private fun radToDeg(rad: Double): Double = rad * 180.0 / PI

    private fun fixAngle(a: Double): Double {
        val res = a - 360.0 * floor(a / 360.0)
        return if (res < 0) res + 360.0 else res
    }

    private fun fixHour(h: Double): Double {
        val res = h - 24.0 * floor(h / 24.0)
        return if (res < 0) res + 24.0 else res
    }
}

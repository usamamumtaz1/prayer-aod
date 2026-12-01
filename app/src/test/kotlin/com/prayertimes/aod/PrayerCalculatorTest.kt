package com.prayertimes.aod

import com.prayertimes.aod.data.AodSettings
import com.prayertimes.aod.data.AsrJuristicMethod
import com.prayertimes.aod.data.CalculationMethod
import com.prayertimes.aod.data.PrayerCalculator
import com.prayertimes.aod.data.PrayerName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class PrayerCalculatorTest {

    @Test
    fun londonPrayerTimesAreChronological() {
        val date = LocalDate.of(2026, 11, 28)
        val times = PrayerCalculator.calculate(
            date = date,
            latitude = 51.5074,
            longitude = -0.1278,
            zoneId = ZoneId.of("Europe/London"),
            method = CalculationMethod.MWL,
            asrMethod = AsrJuristicMethod.STANDARD
        )

        assertTrue(times.fajr.isBefore(times.dhuhr))
        assertTrue(times.dhuhr.isBefore(times.asr))
        assertTrue(times.asr.isBefore(times.maghrib))
        assertTrue(times.maghrib.isBefore(times.isha))
    }

    @Test
    fun hanafiAsrIsLaterThanStandardAsr() {
        val date = LocalDate.of(2026, 11, 28)
        val standard = PrayerCalculator.calculate(
            date = date,
            latitude = 51.5074,
            longitude = -0.1278,
            zoneId = ZoneId.of("Europe/London"),
            asrMethod = AsrJuristicMethod.STANDARD
        )
        val hanafi = PrayerCalculator.calculate(
            date = date,
            latitude = 51.5074,
            longitude = -0.1278,
            zoneId = ZoneId.of("Europe/London"),
            asrMethod = AsrJuristicMethod.HANAFI
        )

        assertTrue(hanafi.asr.isAfter(standard.asr))
    }

    @Test
    fun currentPrayerTracksTimeWindowsCorrectly() {
        val date = LocalDate.of(2026, 11, 28)
        val times = PrayerCalculator.calculate(
            date = date,
            latitude = 21.4225,
            longitude = 39.8262,
            zoneId = ZoneId.of("Asia/Riyadh"),
            method = CalculationMethod.UMM_AL_QURA
        )

        assertEquals(PrayerName.ISHA, times.currentPrayer(LocalTime.of(2, 0)))
        assertEquals(PrayerName.FAJR, times.currentPrayer(times.fajr.plusMinutes(5)))
        assertEquals(PrayerName.DHUHR, times.currentPrayer(times.dhuhr.plusMinutes(5)))
        assertEquals(PrayerName.ASR, times.currentPrayer(times.asr.plusMinutes(5)))
        assertEquals(PrayerName.MAGHRIB, times.currentPrayer(times.maghrib.plusMinutes(5)))
        assertEquals(PrayerName.ISHA, times.currentPrayer(times.isha.plusMinutes(5)))
    }

    @Test
    fun scheduleWindowHandlesNormalAndOvernightRanges() {
        val daytime = AodSettings(
            scheduleEnabled = true,
            scheduleStartMinutes = 5 * 60,
            scheduleEndMinutes = 23 * 60 + 30
        )
        assertTrue(daytime.isWithinSchedule(LocalTime.of(12, 0)))
        assertFalse(daytime.isWithinSchedule(LocalTime.of(2, 0)))

        val overnight = AodSettings(
            scheduleEnabled = true,
            scheduleStartMinutes = 22 * 60,
            scheduleEndMinutes = 6 * 60
        )
        assertTrue(overnight.isWithinSchedule(LocalTime.of(23, 0)))
        assertTrue(overnight.isWithinSchedule(LocalTime.of(4, 0)))
        assertFalse(overnight.isWithinSchedule(LocalTime.of(14, 0)))
    }
}

package io.github.circuitvortex.nestwarden

import io.github.circuitvortex.nestwarden.core.health.BatteryAnalytics
import io.github.circuitvortex.nestwarden.core.health.BatteryRecord
import io.github.circuitvortex.nestwarden.core.health.HealthParsers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class HealthParsersTest {
    private val stat = """
        cpu  100 0 100 800 0 0 0 0 0 0
        cpu0 50 0 50 400 0 0 0 0 0 0
        cpu1 50 0 50 400 0 0 0 0 0 0
        intr 1 2 3
    """.trimIndent()

    @Test fun procStatParsesTotalAndCores() {
        val sample = HealthParsers.parseProcStat(stat)
        assertNotNull(sample)
        assertEquals(1000L, sample!!.total.total)
        assertEquals(800L, sample.total.idle)
        assertEquals(2, sample.perCore.size)
    }

    @Test fun loadPercentFromDeltas() {
        val before = HealthParsers.parseProcStat(stat)!!.total
        val after = HealthParsers.parseProcStat(
            """
            cpu  110 0 100 890 0 0 0 0 0 0
            cpu0 55 0 50 445 0 0 0 0 0 0
            """.trimIndent(),
        )!!.total
        val load = HealthParsers.loadPercent(before, after)!!
        assertTrue("load=$load", load in 9f..11f)
    }

    @Test fun loadPercentNeedsTwoSamples() {
        assertNull(HealthParsers.loadPercent(null, HealthParsers.parseProcStat(stat)!!.total))
    }

    @Test fun meminfoConvertsKilobytes() {
        val parsed = HealthParsers.parseMeminfo(
            """
            MemTotal:       8192000 kB
            MemAvailable:   4096000 kB
            Cached:         2048000 kB
            SwapTotal:            0 kB
            SwapFree:             0 kB
            """.trimIndent(),
        )
        assertEquals(8192000L * 1024, parsed["MemTotal"])
        assertEquals(0L, parsed["SwapTotal"])
        assertEquals(2048000L * 1024, HealthParsers.cachedBytes(parsed))
    }

    @Test fun temperaturesHandleThreeVendorFormats() {
        assertEquals(42f, HealthParsers.parseTemperature("42000")!!, 0.01f)
        assertEquals(42f, HealthParsers.parseTemperature("420")!!, 0.01f)
        assertEquals(42f, HealthParsers.parseTemperature("42")!!, 0.01f)
        assertNull(HealthParsers.parseTemperature("not a number"))
        assertNull(HealthParsers.parseTemperature("999999"))
    }
}

class BatteryAnalyticsTest {
    private val zone = ZoneId.of("UTC")
    private fun at(hour: Int, minute: Int = 0, dayOffset: Long = 0): Long =
        ZonedDateTime.of(2026, 1, 10, hour, minute, 0, 0, zone).plusDays(dayOffset).toInstant().toEpochMilli()

    @Test fun dischargeSessionsSplitOnChargeAndRises() {
        val records = listOf(
            BatteryRecord(at(23), 100, 30f, charging = false, screenOn = true),
            BatteryRecord(at(0, dayOffset = 1), 90, 28f, charging = false, screenOn = false),
            BatteryRecord(at(1, dayOffset = 1), 95, 31f, charging = true, screenOn = false),
            BatteryRecord(at(2, dayOffset = 1), 100, 32f, charging = false, screenOn = false),
            BatteryRecord(at(3, dayOffset = 1), 92, 30f, charging = false, screenOn = false),
            BatteryRecord(at(4, dayOffset = 1), 88, 29f, charging = false, screenOn = true),
        )
        val sessions = BatteryAnalytics.sessions(records)
        assertEquals(2, sessions.size)
        assertEquals(10, sessions[0].levelDrop)
        assertEquals(12, sessions[1].levelDrop)
        assertTrue(sessions[1].screenOnFraction > 0)
    }

    @Test fun overnightFindsNightDischarge() {
        val records = listOf(
            BatteryRecord(at(22), 100, 30f, charging = false, screenOn = false),
            BatteryRecord(at(23), 96, 29f, charging = false, screenOn = false),
            BatteryRecord(at(0, dayOffset = 1), 92, 28f, charging = false, screenOn = false),
            BatteryRecord(at(2, dayOffset = 1), 88, 27f, charging = false, screenOn = false),
            BatteryRecord(at(4, dayOffset = 1), 84, 27f, charging = false, screenOn = false),
            BatteryRecord(at(6, dayOffset = 1), 80, 26f, charging = false, screenOn = false),
        )
        val overnight = BatteryAnalytics.overnight(records, zone)
        assertNotNull(overnight)
        assertEquals(20, overnight!!.levelDrop)
        assertTrue(overnight.hours >= 3.0)
    }

    @Test fun noSessionWhenChargingOnly() {
        val records = listOf(
            BatteryRecord(at(22), 40, 30f, charging = true, screenOn = false),
            BatteryRecord(at(23), 45, 30f, charging = true, screenOn = false),
        )
        assertTrue(BatteryAnalytics.sessions(records).isEmpty())
        assertNull(BatteryAnalytics.overnight(records, zone))
    }

    @Test fun largestDischargePicksBiggestDrop() {
        val records = listOf(
            BatteryRecord(at(8), 80, 30f, charging = false, screenOn = true),
            BatteryRecord(at(9), 70, 30f, charging = false, screenOn = true),
            BatteryRecord(at(10), 75, 30f, charging = true, screenOn = false),
            BatteryRecord(at(11), 75, 30f, charging = false, screenOn = false),
            BatteryRecord(at(13), 55, 30f, charging = false, screenOn = false),
        )
        val largest = BatteryAnalytics.largestDischarge(records)
        assertEquals(20, largest!!.levelDrop)
    }
}

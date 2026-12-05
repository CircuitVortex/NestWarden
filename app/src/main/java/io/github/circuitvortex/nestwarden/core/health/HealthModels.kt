package io.github.circuitvortex.nestwarden.core.health

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

enum class ThermalLevel(val label: String) {
    NONE("Normal"),
    LIGHT("Light throttling"),
    MODERATE("Moderate throttling"),
    SEVERE("Severe throttling"),
    CRITICAL("Critical"),
    EMERGENCY("Emergency"),
    SHUTDOWN("Shutdown"),
    UNAVAILABLE("Not reported"),
}

data class MemoryHealth(
    val totalBytes: Long,
    val availableBytes: Long,
    val thresholdBytes: Long,
    val lowMemory: Boolean,
    val cachedBytes: Long?,
    val swapTotalBytes: Long?,
    val swapFreeBytes: Long?,
) {
    val usedBytes get() = (totalBytes - availableBytes).coerceAtLeast(0)
    val usedFraction get() = if (totalBytes > 0) usedBytes.toDouble() / totalBytes else 0.0
    val level: String
        get() = when {
            lowMemory || usedFraction >= 0.90 -> "Critical"
            usedFraction >= 0.82 -> "High"
            usedFraction >= 0.65 -> "Moderate"
            else -> "Normal"
        }
}

data class CpuCoreHealth(
    val id: Int,
    val currentKhz: Long?,
    val minKhz: Long?,
    val maxKhz: Long?,
    val loadPercent: Float?,
)

data class CpuHealth(
    val architecture: String,
    val model: String?,
    val coreCount: Int,
    val cores: List<CpuCoreHealth>,
    val loadPercent: Float?,
) {
    val level: String
        get() = when {
            loadPercent == null -> "Measuring"
            loadPercent >= 85 -> "Busy"
            loadPercent >= 55 -> "Moderate"
            else -> "Idle"
        }
}

data class ThermalZoneHealth(val name: String, val tempC: Float)

data class ThermalHealth(
    val level: ThermalLevel,
    val zones: List<ThermalZoneHealth>,
    val batteryTempC: Float?,
    val note: String? = null,
)

enum class BatteryStatusLabel(val label: String) {
    UNKNOWN("Not reported"),
    CHARGING("Charging"),
    DISCHARGING("Discharging"),
    FULL("Full"),
    NOT_CHARGING("Not charging"),
}

enum class BatteryPlugLabel(val label: String) {
    UNPLUGGED("Not plugged in"),
    AC("AC charger"),
    USB("USB"),
    WIRELESS("Wireless"),
    DOCK("Dock"),
    OTHER("Plugged in"),
}

data class BatteryHealth(
    val levelPercent: Int?,
    val status: BatteryStatusLabel,
    val plugged: BatteryPlugLabel,
    val tempC: Float?,
    val voltageMv: Int?,
    /** Negative while discharging on most devices. Raw microamperes, null if Android reports no value. */
    val currentUa: Int?,
    val averageCurrentUa: Int?,
    val chargeCounterUah: Int?,
    val technology: String?,
    val healthLabel: String?,
    val timeToFullMinutes: Long?,
    val estimateNote: String?,
) {
    val isCharging get() = status == BatteryStatusLabel.CHARGING || plugged != BatteryPlugLabel.UNPLUGGED
}

data class StorageHealth(
    val totalBytes: Long,
    val freeBytes: Long,
    val dataTotalBytes: Long?,
    val dataFreeBytes: Long?,
) {
    val usedBytes get() = (totalBytes - freeBytes).coerceAtLeast(0)
    val freeFraction get() = if (totalBytes > 0) freeBytes.toDouble() / totalBytes else 0.0
}

data class HealthSnapshot(
    val timestamp: Long,
    val memory: MemoryHealth?,
    val cpu: CpuHealth?,
    val thermal: ThermalHealth?,
    val battery: BatteryHealth?,
    val storage: StorageHealth?,
    val errors: List<String> = emptyList(),
)

@Serializable
data class BatteryRecord(
    val time: Long,
    val level: Int?,
    val tempC: Float?,
    val charging: Boolean,
    val screenOn: Boolean,
)

data class DrainSession(
    val startTime: Long,
    val endTime: Long,
    val levelStart: Int,
    val levelEnd: Int,
    val screenOnFraction: Double,
) {
    val levelDrop get() = (levelStart - levelEnd).coerceAtLeast(0)
    val hours get() = (endTime - startTime).coerceAtLeast(0) / 3_600_000.0
    val percentPerHour get() = if (hours > 0) levelDrop / hours else 0.0

    fun summary(zone: ZoneId = ZoneId.systemDefault()): String {
        val start = ZonedDateTime.ofInstant(Instant.ofEpochMilli(startTime), zone)
        val end = ZonedDateTime.ofInstant(Instant.ofEpochMilli(endTime), zone)
        val fmt = java.time.format.DateTimeFormatter.ofPattern("d MMM HH:mm")
        return "${start.format(fmt)} → ${end.format(fmt)} · ${"%.1f".format(levelDrop / hours.coerceAtLeast(0.1))} %/h"
    }
}

object BatteryAnalytics {
    private const val GAP_SPLIT_MS = 2 * 60 * 60 * 1000L

    /** Discharge sessions from stored samples. Charging samples and level increases end a session. */
    fun sessions(records: List<BatteryRecord>): List<DrainSession> {
        val sorted = records.filter { it.level != null }.sortedBy { it.time }
        val out = mutableListOf<DrainSession>()
        var start: BatteryRecord? = null
        var last: BatteryRecord? = null
        var screenOnCount = 0
        var count = 0

        fun close() {
            val s = start ?: return
            val l = last ?: return
            if (l.time - s.time >= 30 * 60_000L && s.level != null && l.level != null) {
                out += DrainSession(
                    s.time, l.time, s.level!!, l.level!!,
                    if (count == 0) 0.0 else screenOnCount.toDouble() / count,
                )
            }
            start = null; last = null; screenOnCount = 0; count = 0
        }

        for (r in sorted) {
            val prev = last
            if (r.charging || prev == null || r.time - prev.time > GAP_SPLIT_MS ||
                (r.level ?: 0) > (prev.level ?: 0) + 1) {
                close()
                if (!r.charging) { start = r; last = r; count = 1; if (r.screenOn) screenOnCount++ }
                continue
            }
            last = r
            count++
            if (r.screenOn) screenOnCount++
        }
        close()
        return out
    }

    fun overnight(records: List<BatteryRecord>, zone: ZoneId = ZoneId.systemDefault()): DrainSession? =
        sessions(records).filter { it.hours >= 3.0 }.firstOrNull { s ->
            val start = ZonedDateTime.ofInstant(Instant.ofEpochMilli(s.startTime), zone)
            val end = ZonedDateTime.ofInstant(Instant.ofEpochMilli(s.endTime), zone)
            start.hour >= 21 || start.hour <= 5 || end.hour in 4..10
        }

    fun largestDischarge(records: List<BatteryRecord>): DrainSession? = sessions(records).maxByOrNull { it.levelDrop }
}

package io.github.circuitvortex.nestwarden.core.health

import io.github.circuitvortex.nestwarden.core.optimize.Optimizer
import java.time.ZoneId

enum class HealthAction {
    OPEN_STORAGE_OPTIMIZER,
    OPEN_BACKGROUND_OPTIMIZER,
    OPEN_PACKAGES,
    OPEN_BATTERY_HISTORY,
    OPEN_ACCESSIBILITY_SETTINGS,
    NONE,
}

enum class AdviceSeverity { INFO, SUGGESTION, WARNING }

data class HealthAdvice(
    val id: String,
    val title: String,
    val detail: String,
    val why: String,
    val severity: AdviceSeverity,
    val action: HealthAction = HealthAction.NONE,
)

/**
 * Turns measured values into a small number of recommendations. Every item names the measurement it is based on
 * and why it matters. No task killers, no promised FPS or battery gains, and no invented battery-health numbers.
 */
object HealthAdvisor {

    fun advise(
        snapshot: HealthSnapshot,
        storage: Optimizer.StorageSummary?,
        history: List<BatteryRecord>,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<HealthAdvice> {
        val out = mutableListOf<HealthAdvice>()
        val memory = snapshot.memory
        if (memory != null && (memory.level == "Critical" || memory.level == "High")) {
            out += HealthAdvice(
                id = "memory",
                title = "Memory is ${memory.level.lowercase()} (${(memory.usedFraction * 100).toInt()} % used)",
                detail = "${formatBytes(memory.availableBytes)} of ${formatBytes(memory.totalBytes)} is available. " +
                    "Android already reclaims cached apps when memory is needed.",
                why = "NestWarden does not kill apps: aggressive task killing makes apps reload and often costs more " +
                    "battery. Closing apps you do not need, or limiting background activity, reduces pressure safely.",
                severity = if (memory.level == "Critical") AdviceSeverity.WARNING else AdviceSeverity.SUGGESTION,
                action = HealthAction.OPEN_PACKAGES,
            )
        }

        val storageHealth = snapshot.storage
        if (storageHealth != null) {
            val free = storageHealth.freeBytes
            val fraction = storageHealth.freeFraction
            if (fraction < 0.08 || free < 2L * 1024 * 1024 * 1024) {
                val biggestCache = storage?.apps?.maxByOrNull { it.cacheBytes }
                out += HealthAdvice(
                    id = "storage",
                    title = "Storage is low: ${formatBytes(free)} free",
                    detail = buildString {
                        append("${(fraction * 100).coerceAtLeast(0.0).toInt()} % of ${formatBytes(storageHealth.totalBytes)} is free.")
                        if (storage != null) append(" Apps hold ${formatBytes(storage.cacheBytes)} of cache.")
                        if (biggestCache != null && biggestCache.cacheBytes > 0) {
                            append(" Largest cache: ${biggestCache.app.label} (${formatBytes(biggestCache.cacheBytes)}).")
                        }
                    },
                    why = "Android needs free space for updates, logs and app data. Cache is rebuilt automatically, so " +
                        "clearing it is safe; app data is not touched by NestWarden's cache trim.",
                    severity = AdviceSeverity.WARNING,
                    action = HealthAction.OPEN_STORAGE_OPTIMIZER,
                )
            } else if (fraction < 0.15) {
                out += HealthAdvice(
                    id = "storage-watch",
                    title = "Keep an eye on storage",
                    detail = "${formatBytes(free)} free (${(fraction * 100).toInt()} %).",
                    why = "Below roughly 15 % free, Android has less room for updates and cache, and some apps slow down.",
                    severity = AdviceSeverity.SUGGESTION,
                    action = HealthAction.OPEN_STORAGE_OPTIMIZER,
                )
            }
        }

        val thermal = snapshot.thermal
        if (thermal != null) {
            val action = thermal.level >= ThermalLevel.SEVERE
            if (action || thermal.level == ThermalLevel.MODERATE) {
                val hottest = thermal.zones.firstOrNull()
                out += HealthAdvice(
                    id = "thermal",
                    title = "Thermal status: ${thermal.level.label}",
                    detail = buildString {
                        append("Android reports ${thermal.level.label.lowercase()} thermal throttling.")
                        if (hottest != null) append(" Hottest readable sensor: ${hottest.name} ${"%.1f".format(hottest.tempC)} °C.")
                        if (thermal.batteryTempC != null) append(" Battery ${"%.1f".format(thermal.batteryTempC)} °C.")
                    },
                    why = "When the phone gets hot, Android reduces CPU/GPU speed to protect the battery and body. " +
                        "Pausing games, navigation or charging while gaming helps more than any setting. NestWarden " +
                        "cannot cool the phone and does not fake a temperature reading.",
                    severity = if (action) AdviceSeverity.WARNING else AdviceSeverity.SUGGESTION,
                )
            }
            if (thermal.batteryTempC != null && thermal.batteryTempC >= 42f) {
                out += HealthAdvice(
                    id = "battery-temp",
                    title = "Battery at ${"%.1f".format(thermal.batteryTempC)} °C",
                    detail = "This is the temperature Android reports for the battery itself.",
                    why = "Charging or heavy use at high temperature accelerates battery aging. If it is charging, " +
                        "unplugging or moving it somewhere cooler is the direct fix.",
                    severity = AdviceSeverity.WARNING,
                )
            }
        }

        val battery = snapshot.battery
        if (battery != null) {
            if (battery.levelPercent != null && battery.levelPercent <= 15 && !battery.isCharging) {
                out += HealthAdvice(
                    id = "battery-low",
                    title = "Battery at ${battery.levelPercent} %",
                    detail = "Android will soon switch to its own battery saver behavior; NestWarden does not force it.",
                    why = "Opening Android's battery saver yourself can extend the remaining time; the measured level " +
                        "is shown rather than a promised number of hours.",
                    severity = AdviceSeverity.WARNING,
                )
            }
            if (battery.healthLabel != null && battery.healthLabel != "Good" && battery.healthLabel != "Cold") {
                out += HealthAdvice(
                    id = "battery-health",
                    title = "Battery health: ${battery.healthLabel}",
                    detail = "Android's battery health broadcast reports ${battery.healthLabel.lowercase()}.",
                    why = "This is a coarse status from the device, not a wear percentage. If it persists, have the " +
                        "battery checked; NestWarden does not invent cycle counts.",
                    severity = AdviceSeverity.WARNING,
                )
            }
        }

        val overnight = BatteryAnalytics.overnight(history, zone)
        if (overnight != null && overnight.levelDrop >= 8) {
            val screen = (overnight.screenOnFraction * 100).toInt()
            out += HealthAdvice(
                id = "overnight-drain",
                title = "Overnight drain: ${overnight.levelDrop} %",
                detail = "${overnight.summary(zone)}. Screen was on for about $screen % of the recorded period.",
                why = "A large drop while idle usually means background work, poor signal, or an app holding the phone " +
                    "awake. Restricting background activity for apps you do not need is reversible and does not stop " +
                    "them working while open.",
                severity = if (overnight.levelDrop >= 15) AdviceSeverity.WARNING else AdviceSeverity.SUGGESTION,
                action = HealthAction.OPEN_BATTERY_HISTORY,
            )
        }

        return out
    }

    private fun formatBytes(bytes: Long): String = when {
        bytes >= 1_000_000_000 -> "%.1f GB".format(bytes / 1_000_000_000.0)
        bytes >= 1_000_000 -> "%.0f MB".format(bytes / 1_000_000.0)
        bytes >= 1_000 -> "%.0f KB".format(bytes / 1_000.0)
        else -> "$bytes B"
    }
}

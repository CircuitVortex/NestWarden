package io.github.circuitvortex.nestwarden

import io.github.circuitvortex.nestwarden.core.health.AdviceSeverity
import io.github.circuitvortex.nestwarden.core.health.BatteryHealth
import io.github.circuitvortex.nestwarden.core.health.BatteryPlugLabel
import io.github.circuitvortex.nestwarden.core.health.BatteryStatusLabel
import io.github.circuitvortex.nestwarden.core.health.HealthAction
import io.github.circuitvortex.nestwarden.core.health.HealthAdvisor
import io.github.circuitvortex.nestwarden.core.health.HealthSnapshot
import io.github.circuitvortex.nestwarden.core.health.MemoryHealth
import io.github.circuitvortex.nestwarden.core.health.StorageHealth
import io.github.circuitvortex.nestwarden.core.health.ThermalHealth
import io.github.circuitvortex.nestwarden.core.health.ThermalLevel
import org.junit.Assert.assertTrue
import org.junit.Test

class HealthAdvisorTest {

    private fun memory(usedFraction: Double): MemoryHealth {
        val total = 8_000_000_000L
        return MemoryHealth(
            totalBytes = total,
            availableBytes = (total * (1 - usedFraction)).toLong(),
            thresholdBytes = 200_000_000,
            lowMemory = false,
            cachedBytes = 1_000_000_000,
            swapTotalBytes = 2_000_000_000,
            swapFreeBytes = 1_000_000_000,
        )
    }

    private fun battery(level: Int = 70, health: String? = "Good"): BatteryHealth = BatteryHealth(
        levelPercent = level, status = BatteryStatusLabel.DISCHARGING, plugged = BatteryPlugLabel.UNPLUGGED,
        tempC = 30f, voltageMv = 4000, currentUa = -300_000, averageCurrentUa = -250_000,
        chargeCounterUah = 3_000_000, technology = "Li-ion", healthLabel = health,
        timeToFullMinutes = null, estimateNote = "Android does not report a time estimate while discharging.",
    )

    private fun snapshot(
        memory: MemoryHealth? = memory(0.25),
        thermal: ThermalHealth? = ThermalHealth(ThermalLevel.NONE, emptyList(), 30f),
        battery: BatteryHealth? = battery(),
        storage: StorageHealth? = StorageHealth(100_000_000_000, 50_000_000_000, null, null),
    ) = HealthSnapshot(System.currentTimeMillis(), memory, null, thermal, battery, storage)

    @Test fun lowMemoryIsExplainedWithoutTaskKillerAdvice() {
        val advice = HealthAdvisor.advise(snapshot(memory = memory(0.93)), null, emptyList())
        val item = advice.first { it.id == "memory" }
        assertTrue(item.title.contains("critical", ignoreCase = true))
        assertTrue(item.why.contains("does not kill apps"))
        assertTrue(item.action == HealthAction.OPEN_PACKAGES)
    }

    @Test fun lowStoragePointsAtStorageOptimizer() {
        val storage = StorageHealth(totalBytes = 100_000_000_000, freeBytes = 1_000_000_000, dataTotalBytes = null, dataFreeBytes = null)
        val advice = HealthAdvisor.advise(snapshot(storage = storage), null, emptyList())
        val item = advice.first { it.id == "storage" }
        assertTrue(item.title.contains("Storage is low"))
        assertTrue(item.action == HealthAction.OPEN_STORAGE_OPTIMIZER)
        assertTrue(item.severity == AdviceSeverity.WARNING)
    }

    @Test fun severeThermalProducesWarning() {
        val thermal = ThermalHealth(ThermalLevel.SEVERE, emptyList(), 42.5f)
        val advice = HealthAdvisor.advise(snapshot(thermal = thermal), null, emptyList())
        assertTrue(advice.any { it.id == "thermal" && it.severity == AdviceSeverity.WARNING })
        assertTrue(advice.any { it.id == "battery-temp" })
    }

    @Test fun unhealthyBatteryLabelIsReportedWithoutInventingWear() {
        val advice = HealthAdvisor.advise(snapshot(battery = battery(health = "Overheat")), null, emptyList())
        val item = advice.first { it.id == "battery-health" }
        assertTrue(item.why.contains("does not invent cycle counts"))
    }

    @Test fun healthyReadingsProduceNoNoise() {
        val advice = HealthAdvisor.advise(snapshot(), null, emptyList())
        assertTrue(advice.isEmpty())
    }
}

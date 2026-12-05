package io.github.circuitvortex.nestwarden.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Battery5Bar
import androidx.compose.material.icons.outlined.DeviceThermostat
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SdStorage
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.circuitvortex.nestwarden.core.health.AdviceSeverity
import io.github.circuitvortex.nestwarden.core.health.BatteryPlugLabel
import io.github.circuitvortex.nestwarden.core.health.BatteryRecord
import io.github.circuitvortex.nestwarden.core.health.BatteryStatusLabel
import io.github.circuitvortex.nestwarden.core.health.HealthAction
import io.github.circuitvortex.nestwarden.core.health.MemoryHealth
import io.github.circuitvortex.nestwarden.core.health.ThermalLevel
import io.github.circuitvortex.nestwarden.core.optimize.OptimizationSection
import io.github.circuitvortex.nestwarden.ui.HealthViewModel
import io.github.circuitvortex.nestwarden.ui.Nav
import io.github.circuitvortex.nestwarden.ui.Routes
import io.github.circuitvortex.nestwarden.ui.components.Banner
import io.github.circuitvortex.nestwarden.ui.components.BannerKind
import io.github.circuitvortex.nestwarden.ui.components.EmptyState
import io.github.circuitvortex.nestwarden.ui.components.KeyValue
import io.github.circuitvortex.nestwarden.ui.components.Pill
import io.github.circuitvortex.nestwarden.ui.components.SectionHeader
import io.github.circuitvortex.nestwarden.ui.components.Sparkline
import io.github.circuitvortex.nestwarden.ui.components.StatTile
import io.github.circuitvortex.nestwarden.ui.components.WardenCard
import java.text.DateFormat
import java.util.Date

@Composable
fun HealthScreen(
    nav: Nav,
    vm: HealthViewModel = viewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    LifecycleStartEffect(Unit) {
        vm.start()
        onStopOrDispose { vm.stop() }
    }

    ScreenScaffold(
        title = "System health", nav = nav, tag = "health",
        subtitle = if (state.monitoring) {
            "Measured locally · updated ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(state.lastUpdated))}"
        } else "Reading measurements…",
        actions = {
            IconButton(onClick = { vm.refresh() }, modifier = Modifier.testTag("health_refresh")) {
                Icon(Icons.Outlined.Refresh, "Measure again")
            }
        },
    ) {
        if (!state.hasAnyMeasurement && state.loading) {
            item { EmptyState("Measuring", "Reading RAM, CPU, thermal, battery and storage values from Android…", Icons.Outlined.Speed) }
            return@ScreenScaffold
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile(
                    state.snapshot?.memory?.let { "${(it.usedFraction * 100).toInt()}%" } ?: "—",
                    "RAM used", Icons.Outlined.Memory, Modifier.weight(1f),
                )
                StatTile(
                    state.snapshot?.cpu?.loadPercent?.let { "${it.toInt()}%" } ?: "…",
                    "CPU load", Icons.Outlined.Speed, Modifier.weight(1f), MaterialTheme.colorScheme.secondary,
                )
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile(
                    state.snapshot?.battery?.levelPercent?.let { "$it%" } ?: "—",
                    "Battery", Icons.Outlined.Battery5Bar, Modifier.weight(1f), MaterialTheme.colorScheme.tertiary,
                )
                StatTile(
                    state.snapshot?.storage?.let { formatSize(it.freeBytes) } ?: "—",
                    "Storage free", Icons.Outlined.SdStorage, Modifier.weight(1f),
                )
            }
        }

        if (state.snapshot?.errors?.isNotEmpty() == true) {
            item {
                Banner(
                    "Some measurements are unavailable on this phone: ${state.snapshot!!.errors.joinToString()}",
                    BannerKind.WARNING,
                )
            }
        }

        item { SectionHeader("Recommended for right now") }
        if (state.advice.isEmpty()) {
            item {
                WardenCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Lightbulb, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("No measured problem found", style = MaterialTheme.typography.titleSmall)
                            Text("NestWarden only recommends something when a measurement supports it. Values update every few seconds.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        state.advice.forEach { advice ->
            item {
                val color = when (advice.severity) {
                    AdviceSeverity.WARNING -> MaterialTheme.colorScheme.error
                    AdviceSeverity.SUGGESTION -> MaterialTheme.colorScheme.tertiary
                    AdviceSeverity.INFO -> MaterialTheme.colorScheme.primary
                }
                WardenCard {
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(
                            if (advice.severity == AdviceSeverity.WARNING) Icons.Outlined.WarningAmber else Icons.Outlined.Lightbulb,
                            null, tint = color, modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(advice.title, style = MaterialTheme.typography.titleSmall)
                            Text(advice.detail, style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.height(4.dp))
                            Text(advice.why, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            adviceAction(advice.action, nav)?.let { open ->
                                TextButton(onClick = open, modifier = Modifier.padding(top = 2.dp)) { Text("Open") }
                            }
                        }
                    }
                }
            }
        }

        item { SectionHeader("Memory") }
        item {
            val memory = state.snapshot?.memory
            if (memory == null) {
                WardenCard { Text("Android did not return memory information.", style = MaterialTheme.typography.bodyMedium) }
            } else {
                MemoryCard(memory)
            }
        }

        item { SectionHeader("CPU") }
        item {
            val cpu = state.snapshot?.cpu
            WardenCard {
                if (cpu == null) {
                    Text("Android did not return CPU information.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    KeyValue("Architecture", cpu.architecture.ifBlank { "Not reported" })
                    cpu.model?.let { KeyValue("Processor", it) }
                    KeyValue("Cores", cpu.coreCount.toString())
                    KeyValue("Load", cpu.loadPercent?.let { "${it.toInt()}% · ${cpu.level}" } ?: "Measuring between two samples…")
                    cpu.loadPercent?.let { load ->
                        Spacer(Modifier.height(4.dp))
                        LinearProgressIndicator(
                            progress = { (load / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                        )
                    }
                    if (cpu.cores.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        cpu.cores.forEach { core ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("Core ${core.id}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(58.dp))
                                Text(
                                    core.currentKhz?.let { "${formatGhz(it)} GHz" } ?: "frequency not readable",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.width(116.dp),
                                )
                                LinearProgressIndicator(
                                    progress = { ((core.loadPercent ?: 0f) / 100f).coerceIn(0f, 1f) },
                                    modifier = Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(core.loadPercent?.let { "${it.toInt()}%" } ?: "…", style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.width(32.dp))
                            }
                        }
                        if (cpu.cores.none { it.currentKhz != null }) {
                            Spacer(Modifier.height(6.dp))
                            Text("This phone does not let apps read CPU frequency. The load values above are still measured from /proc/stat.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        item { SectionHeader("Thermal") }
        item {
            val thermal = state.snapshot?.thermal
            WardenCard {
                if (thermal == null) {
                    Text("Android did not return thermal information.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.DeviceThermostat, null, tint = thermalColor(thermal.level))
                        Spacer(Modifier.width(8.dp))
                        Text(thermal.level.label, style = MaterialTheme.typography.titleMedium, color = thermalColor(thermal.level))
                        Spacer(Modifier.weight(1f))
                        thermal.batteryTempC?.let { Pill("%.1f °C battery".format(it), MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    thermal.note?.let {
                        Spacer(Modifier.height(6.dp))
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (thermal.zones.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        thermal.zones.take(10).forEach { zone ->
                            KeyValue(zone.name, "%.1f °C".format(zone.tempC))
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("Thermal status is Android's own throttling level. Sensor names and availability differ by device; values are not estimated.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        item { SectionHeader("Battery") }
        item {
            val battery = state.snapshot?.battery
            WardenCard {
                if (battery == null) {
                    Text("Android did not return battery information.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(battery.levelPercent?.let { "$it %" } ?: "Level not reported",
                            style = MaterialTheme.typography.headlineSmall)
                        Spacer(Modifier.width(10.dp))
                        Pill(battery.status.label, MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.weight(1f))
                        Text(battery.plugged.label, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    battery.levelPercent?.let {
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { it / 100f },
                            modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    battery.tempC?.let { KeyValue("Battery temperature", "%.1f °C".format(it)) }
                    battery.voltageMv?.let { KeyValue("Voltage", "%.3f V".format(it / 1000.0)) }
                    battery.currentUa?.let { KeyValue("Current now", "%.0f mA".format(it / 1000.0)) }
                    battery.averageCurrentUa?.let { KeyValue("Average current", "%.0f mA".format(it / 1000.0)) }
                    battery.chargeCounterUah?.let { KeyValue("Charge counter", "%.0f mAh".format(it / 1000.0)) }
                    battery.technology?.let { KeyValue("Technology", it) }
                    battery.healthLabel?.let { KeyValue("Battery health status", it) }
                    battery.estimateNote?.let {
                        Spacer(Modifier.height(6.dp))
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        item { SectionHeader("Battery history and drain") }
        item {
            val history = state.history
            val points = chartValues(history)
            WardenCard {
                if (points.size < 2) {
                    Text("History builds up over time. In-app samples are recorded at most every five minutes.",
                        style = MaterialTheme.typography.bodyMedium)
                    Text("Turn on background sampling below to record while the app is closed, including overnight.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Text("Battery level, ${history.size} local samples", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp))
                    Sparkline(
                        values = points, modifier = Modifier.fillMaxWidth().height(110.dp),
                        lineColor = MaterialTheme.colorScheme.primary, minY = points.minOrNull()?.minus(2f) ?: 0f,
                        maxY = points.maxOrNull()?.plus(2f) ?: 100f,
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(Modifier.fillMaxWidth()) {
                        Text("${history.first().localTime()} · ${history.first().level ?: "?"}%",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.weight(1f))
                        Text("${history.last().localTime()} · ${history.last().level ?: "?"}%",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(10.dp))
                    val night = vm.overnight()
                    if (night != null && night.levelDrop > 0) {
                        Text("Overnight session", style = MaterialTheme.typography.titleSmall)
                        Text("${night.summary()} · screen on ${(night.screenOnFraction * 100).toInt()} % of samples",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(8.dp))
                    }
                    Text("Recent discharge sessions", style = MaterialTheme.typography.titleSmall)
                    val sessions = vm.sessions().takeLast(3).reversed()
                    if (sessions.isEmpty()) {
                        Text("No discharge session long enough to analyse yet (at least 30 minutes).",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        sessions.forEach { s ->
                            Text("${s.summary()} · ${"%.1f".format(s.hours)} h · ${s.levelStart}→${s.levelEnd} %",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 2.dp))
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                OptionSwitch(
                    "Background battery sampling",
                    "Every 30 minutes, saved only on this phone: battery level, temperature, charging and screen state. No app names or data leave the device.",
                    state.backgroundMonitoring,
                ) { vm.setBackgroundMonitoring(it) }
                if (history.isNotEmpty()) {
                    TextButton(onClick = { vm.clearHistory() }) { Text("Clear battery history") }
                }
            }
        }

        item { SectionHeader("Storage") }
        item {
            val storage = state.snapshot?.storage
            WardenCard {
                if (storage == null) {
                    Text("Android did not return storage information.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    Text("${formatSize(storage.usedBytes)} used of ${formatSize(storage.totalBytes)}", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { storage.usedBytes.toFloat() / storage.totalBytes.coerceAtLeast(1).toFloat() },
                        modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)),
                    )
                    Spacer(Modifier.height(6.dp))
                    KeyValue("Free", formatSize(storage.freeBytes))
                    state.storage?.let { summary ->
                        KeyValue("Apps", "${summary.apps.size} measured")
                        KeyValue("App cache", formatSize(summary.cacheBytes))
                    }
                    val largest = state.storage?.apps?.sortedByDescending { it.total }?.take(6).orEmpty()
                    if (largest.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text("Largest apps", style = MaterialTheme.typography.titleSmall)
                        largest.forEach { app ->
                            KeyValue(app.app.label, "${formatSize(app.total)} · cache ${formatSize(app.cacheBytes)}")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { nav.go(Routes.section(OptimizationSection.STORAGE)) },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Open cache and storage tools") }
                    Spacer(Modifier.height(4.dp))
                    Text("The per-app sizes come from Android's StorageStats API and need usage access. A scan of shared-storage files is not included because NestWarden has not requested broad file access.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        item {
            Text(
                "All measurements are read on this phone. Unsupported values stay empty instead of being estimated. " +
                    "Battery health percentages, cycle counts and design capacity are not exposed by Android and are not shown.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun MemoryCard(memory: MemoryHealth) {
    WardenCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${(memory.usedFraction * 100).toInt()} % used", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.weight(1f))
            Pill(memory.level, when (memory.level) {
                "Critical" -> MaterialTheme.colorScheme.error
                "High" -> MaterialTheme.colorScheme.tertiary
                else -> MaterialTheme.colorScheme.primary
            })
        }
        Spacer(Modifier.height(8.dp))
        LinearProgressIndicator(
            progress = { memory.usedFraction.toFloat().coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)),
        )
        Spacer(Modifier.height(8.dp))
        KeyValue("Total", formatSize(memory.totalBytes))
        KeyValue("Available", formatSize(memory.availableBytes))
        KeyValue("Used", formatSize(memory.usedBytes))
        memory.cachedBytes?.let { KeyValue("Cached (reclaimable)", formatSize(it)) }
        memory.swapTotalBytes?.takeIf { it > 0 }?.let { total ->
            KeyValue("Swap / zram", "${formatSize((total - (memory.swapFreeBytes ?: 0)).coerceAtLeast(0))} used of ${formatSize(total)}")
        }
        KeyValue("Low-memory flag", if (memory.lowMemory) "Set by Android" else "Not set")
        if (memory.lowMemory) {
            Spacer(Modifier.height(6.dp))
            Text("Android has marked the device as low on memory. Opening fewer heavy apps helps; NestWarden will not kill tasks behind your back.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
        }
    }
}

private fun adviceAction(action: HealthAction, nav: Nav): (() -> Unit)? = when (action) {
    HealthAction.OPEN_STORAGE_OPTIMIZER -> ({ nav.go(Routes.section(OptimizationSection.STORAGE)) })
    HealthAction.OPEN_BACKGROUND_OPTIMIZER -> ({ nav.go(Routes.section(OptimizationSection.BACKGROUND)) })
    HealthAction.OPEN_PACKAGES -> ({ nav.tab(Routes.APPS) })
    HealthAction.OPEN_BATTERY_HISTORY -> ({ nav.go(Routes.HEALTH) })
    else -> null
}

private fun thermalColor(level: ThermalLevel): Color = when (level) {
    ThermalLevel.SEVERE, ThermalLevel.CRITICAL, ThermalLevel.EMERGENCY, ThermalLevel.SHUTDOWN -> Color(0xFFD9480F)
    ThermalLevel.MODERATE -> Color(0xFFE8A317)
    ThermalLevel.LIGHT -> Color(0xFF5C940D)
    else -> Color(0xFF2F9E44)
}

private fun formatSize(bytes: Long): String = when {
    bytes >= 1_000_000_000 -> "%.1f GB".format(bytes / 1_000_000_000.0)
    bytes >= 1_000_000 -> "%.0f MB".format(bytes / 1_000_000.0)
    bytes >= 1_000 -> "%.0f KB".format(bytes / 1_000.0)
    else -> "$bytes B"
}

private fun formatGhz(khz: Long): String = "%.2f".format(khz / 1_000_000.0)

private fun BatteryRecord.localTime(): String =
    DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(time))

/** At most ~160 chart points so a year of samples cannot make the Canvas expensive. */
private fun chartValues(records: List<BatteryRecord>): List<Float> {
    val levels = records.filter { it.level != null }.map { it.level!!.toFloat() }
    if (levels.size <= 160) return levels
    val bucket = (levels.size + 159) / 160
    return levels.chunked(bucket).map { chunk -> chunk.average().toFloat() }
}

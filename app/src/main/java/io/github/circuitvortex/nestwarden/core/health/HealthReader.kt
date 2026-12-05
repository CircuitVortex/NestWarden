package io.github.circuitvortex.nestwarden.core.health

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.os.storage.StorageManager
import android.os.storage.StorageStatsManager
import java.io.File

data class CpuTicks(val total: Long, val idle: Long)

data class CpuStatSample(val total: CpuTicks, val perCore: List<CpuTicks>)

/** Pure parsers, kept out of the Android reader so they can be unit tested. */
object HealthParsers {

    fun parseProcStat(text: String): CpuStatSample? {
        val lines = text.lineSequence().map { it.trim() }.filter { it.startsWith("cpu") }.toList()
        fun parse(line: String): CpuTicks? {
            val parts = line.split(Regex("\\s+")).drop(1).mapNotNull { it.toLongOrNull() }
            if (parts.size < 4) return null
            val total = parts.take(8).sum()
            val idle = parts.getOrElse(3) { 0 } + parts.getOrElse(4) { 0 }
            return CpuTicks(total, idle)
        }
        val total = lines.firstOrNull { it.startsWith("cpu ") || it == "cpu" }?.let(::parse) ?: return null
        val perCore = lines.filter { it.startsWith("cpu") && it != "cpu" && !it.startsWith("cpu ") }
            .mapNotNull(::parse)
        return CpuStatSample(total, perCore)
    }

    fun loadPercent(previous: CpuTicks?, current: CpuTicks?): Float? {
        if (previous == null || current == null) return null
        val total = current.total - previous.total
        val idle = current.idle - previous.idle
        if (total <= 0) return null
        return (1.0 - idle.toDouble() / total).coerceIn(0.0, 1.0).toFloat() * 100f
    }

    /** /proc/meminfo values in bytes. */
    fun parseMeminfo(text: String): Map<String, Long> = buildMap {
        text.lineSequence().forEach { line ->
            val key = line.substringBefore(':').trim()
            val value = line.substringAfter(':', "").trim().substringBefore(' ').toLongOrNull() ?: return@forEach
            val unit = line.substringAfter(':', "").trim().substringAfter(' ', "")
            put(key, if (unit.equals("kB", true)) value * 1024 else value)
        }
    }

    fun cachedBytes(meminfo: Map<String, Long>): Long? =
        meminfo["Cached"]?.let { it + (meminfo["SReclaimable"] ?: 0L) }

    /** thermal_zone temp files are usually millidegrees Celsius but some vendors write degrees. */
    fun parseTemperature(raw: String): Float? {
        val value = raw.trim().toFloatOrNull() ?: return null
        val celsius = when {
            value > 2000f -> value / 1000f
            value > 200f -> value / 10f
            else -> value
        }
        return celsius.takeIf { it > -40f && it < 150f }
    }
}

/** Reads live, real measurements through public Android APIs and /proc. Nothing is estimated unless labelled. */
class HealthReader(private val context: Context) {

    private val cpuLock = Any()
    private var previousCpu: CpuStatSample? = null

    fun snapshot(): HealthSnapshot {
        val errors = mutableListOf<String>()
        val battery = runCatching { readBattery() }.onFailure { errors += "Battery: ${it.message}" }.getOrNull()
        val memory = runCatching { readMemory() }.onFailure { errors += "Memory: ${it.message}" }.getOrNull()
        val cpu = runCatching { readCpu() }.onFailure { errors += "CPU: ${it.message}" }.getOrNull()
        val thermal = runCatching { readThermal(battery?.tempC) }.onFailure { errors += "Thermal: ${it.message}" }.getOrNull()
        val storage = runCatching { readStorage() }.onFailure { errors += "Storage: ${it.message}" }.getOrNull()
        return HealthSnapshot(
            timestamp = System.currentTimeMillis(),
            memory = memory, cpu = cpu, thermal = thermal, battery = battery, storage = storage,
            errors = errors,
        )
    }

    fun batteryOnly(): BatteryHealth? = runCatching { readBattery() }.getOrNull()

    private fun readMemory(): MemoryHealth {
        val am = context.getSystemService(ActivityManager::class.java) ?: error("ActivityManager unavailable")
        val info = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val meminfo = runCatching { HealthParsers.parseMeminfo(File("/proc/meminfo").readText()) }.getOrDefault(emptyMap())
        return MemoryHealth(
            totalBytes = info.totalMem,
            availableBytes = info.availMem,
            thresholdBytes = info.threshold,
            lowMemory = info.lowMemory,
            cachedBytes = HealthParsers.cachedBytes(meminfo),
            swapTotalBytes = meminfo["SwapTotal"],
            swapFreeBytes = meminfo["SwapFree"],
        )
    }

    private fun readCpu(): CpuHealth {
        val stat = runCatching { HealthParsers.parseProcStat(File("/proc/stat").readText()) }.getOrNull()
        val model = runCatching {
            File("/proc/cpuinfo").readLines().firstOrNull { it.startsWith("Hardware") || it.startsWith("model name") }
                ?.substringAfter(':')?.trim()?.takeIf { it.isNotBlank() }
        }.getOrNull() ?: if (Build.VERSION.SDK_INT >= 31) {
            listOfNotNull(Build.SOC_MANUFACTURER, Build.SOC_MODEL).joinToString(" ").takeIf { it.isNotBlank() }
        } else null

        val current = stat ?: return CpuHealth(
            architecture = Build.SUPPORTED_ABIS.joinToString(", "), model = model,
            coreCount = Runtime.getRuntime().availableProcessors(), cores = emptyList(), loadPercent = null,
        )
        val previous: CpuStatSample?
        synchronized(cpuLock) {
            previous = previousCpu
            previousCpu = current
        }
        val coreCount = current.perCore.size.takeIf { it > 0 } ?: Runtime.getRuntime().availableProcessors()
        val cores = (0 until coreCount).map { id ->
            val cur = current.perCore.getOrNull(id)
            val prev = previous?.perCore?.getOrNull(id)
            CpuCoreHealth(
                id = id,
                currentKhz = readLong("/sys/devices/system/cpu/cpu$id/cpufreq/scaling_cur_freq"),
                minKhz = readLong("/sys/devices/system/cpu/cpu$id/cpufreq/scaling_min_freq")
                    ?: readLong("/sys/devices/system/cpu/cpu$id/cpufreq/cpuinfo_min_freq"),
                maxKhz = readLong("/sys/devices/system/cpu/cpu$id/cpufreq/scaling_max_freq")
                    ?: readLong("/sys/devices/system/cpu/cpu$id/cpufreq/cpuinfo_max_freq"),
                loadPercent = HealthParsers.loadPercent(prev, cur),
            )
        }
        return CpuHealth(
            architecture = Build.SUPPORTED_ABIS.joinToString(", "),
            model = model,
            coreCount = coreCount,
            cores = cores,
            loadPercent = HealthParsers.loadPercent(previous?.total, current.total),
        )
    }

    private fun readLong(path: String): Long? = runCatching { File(path).readText().trim().toLongOrNull() }.getOrNull()

    private fun readThermal(batteryTemp: Float?): ThermalHealth {
        val level = if (Build.VERSION.SDK_INT >= 29) {
            runCatching {
                when (context.getSystemService(PowerManager::class.java).currentThermalStatus) {
                    PowerManager.THERMAL_STATUS_NONE -> ThermalLevel.NONE
                    PowerManager.THERMAL_STATUS_LIGHT -> ThermalLevel.LIGHT
                    PowerManager.THERMAL_STATUS_MODERATE -> ThermalLevel.MODERATE
                    PowerManager.THERMAL_STATUS_SEVERE -> ThermalLevel.SEVERE
                    PowerManager.THERMAL_STATUS_CRITICAL -> ThermalLevel.CRITICAL
                    PowerManager.THERMAL_STATUS_EMERGENCY -> ThermalLevel.EMERGENCY
                    PowerManager.THERMAL_STATUS_SHUTDOWN -> ThermalLevel.SHUTDOWN
                    else -> ThermalLevel.UNAVAILABLE
                }
            }.getOrDefault(ThermalLevel.UNAVAILABLE)
        } else ThermalLevel.UNAVAILABLE

        val zones = mutableListOf<ThermalZoneHealth>()
        val base = File("/sys/class/thermal")
        base.listFiles()?.asSequence()
            ?.filter { it.isDirectory && it.name.startsWith("thermal_zone") }
            ?.take(48)
            ?.forEach { dir ->
                val type = runCatching { File(dir, "type").readText().trim() }.getOrNull()?.takeIf { it.isNotBlank() }
                    ?: dir.name
                val temp = runCatching { File(dir, "temp").readText() }.getOrNull()
                    ?.let(HealthParsers::parseTemperature)
                if (temp != null) zones += ThermalZoneHealth(type, temp)
            }
        val sorted = zones.sortedByDescending { it.tempC }.take(16)
        val note = when {
            Build.VERSION.SDK_INT < 29 && sorted.isEmpty() ->
                "Thermal status needs Android 10+, and this phone does not expose thermal sensors to apps."
            Build.VERSION.SDK_INT < 29 ->
                "Thermal throttling status needs Android 10+. The readable sensor temperatures are shown below."
            sorted.isEmpty() && level == ThermalLevel.UNAVAILABLE ->
                "This phone does not expose thermal status or thermal-zone temperatures to apps."
            sorted.isEmpty() -> "Thermal status is available; individual temperature sensors are not exposed on this phone."
            else -> null
        }
        return ThermalHealth(level, sorted, batteryTemp, note)
    }

    @Suppress("UnspecifiedRegisterReceiverFlag")
    private fun readBattery(): BatteryHealth {
        val bm = context.getSystemService(BatteryManager::class.java)
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)?.takeIf { it >= 0 }
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100)?.takeIf { it > 0 } ?: 100
        val percent = level?.let { (it * 100 / scale).coerceIn(0, 100) }
        val status = when (intent?.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)) {
            BatteryManager.BATTERY_STATUS_CHARGING -> BatteryStatusLabel.CHARGING
            BatteryManager.BATTERY_STATUS_DISCHARGING -> BatteryStatusLabel.DISCHARGING
            BatteryManager.BATTERY_STATUS_FULL -> BatteryStatusLabel.FULL
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> BatteryStatusLabel.NOT_CHARGING
            else -> BatteryStatusLabel.UNKNOWN
        }
        val plugged = when (intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)) {
            BatteryManager.BATTERY_PLUGGED_AC -> BatteryPlugLabel.AC
            BatteryManager.BATTERY_PLUGGED_USB -> BatteryPlugLabel.USB
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> BatteryPlugLabel.WIRELESS
            BatteryManager.BATTERY_PLUGGED_DOCK -> BatteryPlugLabel.DOCK
            0 -> BatteryPlugLabel.UNPLUGGED
            else -> BatteryPlugLabel.OTHER
        }
        val tempC = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
            ?.takeIf { it != Int.MIN_VALUE }?.let { it / 10f }
        val voltage = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1)?.takeIf { it > 0 }
        val technology = intent?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY)?.takeIf { it.isNotBlank() }
        val health = when (intent?.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN)) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheating"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over voltage"
            BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
            BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "Unspecified failure"
            else -> null
        }
        val current = bm?.let { property(it, BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) }
        val average = bm?.let { property(it, BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE) }
        val chargeCounter = bm?.let { property(it, BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER) }
        val note = when {
            current == null -> "This phone does not report current (mA) to apps."
            percent != null && percent >= 100 && status == BatteryStatusLabel.FULL -> "Android reports the battery as full."
            else -> "Android does not expose the battery's design capacity, so a time-to-full estimate would be " +
                "a guess. NestWarden shows the measured current and charge counter instead."
        }
        return BatteryHealth(
            levelPercent = percent,
            status = status,
            plugged = plugged,
            tempC = tempC,
            voltageMv = voltage,
            currentUa = current,
            averageCurrentUa = average,
            chargeCounterUah = chargeCounter,
            technology = technology,
            healthLabel = health,
            timeToFullMinutes = null,
            estimateNote = note,
        )
    }

    private fun property(bm: BatteryManager, id: Int): Int? =
        runCatching { bm.getIntProperty(id) }.getOrNull()?.takeIf { it != Int.MIN_VALUE }

    private fun readStorage(): StorageHealth {
        val stat = StatFs(Environment.getDataDirectory().path)
        val dataTotal = stat.totalBytes
        val dataFree = stat.availableBytes
        val ssm = context.getSystemService(StorageStatsManager::class.java)
        val total = runCatching { ssm?.getTotalBytes(StorageManager.UUID_DEFAULT) }.getOrNull() ?: dataTotal
        val free = runCatching { ssm?.getFreeBytes(StorageManager.UUID_DEFAULT) }.getOrNull() ?: dataFree
        return StorageHealth(total, free, dataTotal, dataFree)
    }
}

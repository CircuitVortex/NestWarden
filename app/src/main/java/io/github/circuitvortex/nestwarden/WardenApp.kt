package io.github.circuitvortex.nestwarden

import android.app.Application
import android.content.Context
import io.github.circuitvortex.nestwarden.core.db.Classifier
import io.github.circuitvortex.nestwarden.core.db.DeviceContext
import io.github.circuitvortex.nestwarden.core.oem.DeviceIdentity
import io.github.circuitvortex.nestwarden.core.oem.OemIntegration
import io.github.circuitvortex.nestwarden.core.oem.OemRegistry
import io.github.circuitvortex.nestwarden.core.scan.DuplicateFinder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import io.github.circuitvortex.nestwarden.core.db.PackageDatabase
import io.github.circuitvortex.nestwarden.core.device.DeviceInfo
import io.github.circuitvortex.nestwarden.core.device.DeviceInfoReader
import io.github.circuitvortex.nestwarden.core.history.HistoryStore
import io.github.circuitvortex.nestwarden.core.health.BatteryHistoryStore
import io.github.circuitvortex.nestwarden.core.health.BatteryHistoryWorker
import io.github.circuitvortex.nestwarden.core.health.HealthReader
import io.github.circuitvortex.nestwarden.core.inspect.PackageInspector
import io.github.circuitvortex.nestwarden.core.model.AppPackage
import io.github.circuitvortex.nestwarden.core.optimize.Optimizer
import io.github.circuitvortex.nestwarden.core.plan.Executor
import io.github.circuitvortex.nestwarden.core.scan.AppUsage
import io.github.circuitvortex.nestwarden.core.scan.PackageScanner
import io.github.circuitvortex.nestwarden.core.scan.UsageReader
import io.github.circuitvortex.nestwarden.core.settings.SettingsStore
import io.github.circuitvortex.nestwarden.core.shell.AccessManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class WardenApp : Application() {
    lateinit var repository: WardenRepository
        private set

    override fun onCreate() {
        super.onCreate()
        repository = WardenRepository(this)
    }
}

val Context.repository: WardenRepository get() = (applicationContext as WardenApp).repository

data class ScanState(
    val apps: List<AppPackage> = emptyList(),
    val usage: Map<String, AppUsage> = emptyMap(),
    val duplicates: List<DuplicateFinder.DuplicateGroup> = emptyList(),
    val scanning: Boolean = false,
    val lastScan: Long = 0,
    val error: String? = null,
)

/** Single owner of device state shared by all screens. */
class WardenRepository(val context: Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Device identity never changes while the app runs: read it once. */
    val identity: DeviceIdentity by lazy { DeviceIdentity.read() }
    val integration: OemIntegration by lazy { OemRegistry.detect(identity) }

    val database: PackageDatabase by lazy {
        val assets = context.assets
        fun read(path: String) = assets.open(path).bufferedReader().use { it.readText() }
        // index.json lists core.json first; a damaged manufacturer file is skipped, not fatal.
        val files = runCatching {
            Json.parseToJsonElement(read("rules/index.json")).jsonObject["files"]!!.jsonArray.map { it.jsonPrimitive.content }
        }.getOrDefault(listOf("core.json"))
        PackageDatabase.parse(files.mapNotNull { runCatching { read("rules/$it") }.getOrNull() }, read("packages_uad.json"))
    }
    val classifier by lazy {
        Classifier(database, DeviceContext(identity.sdkInt, OemRegistry.firmwareSafe(integration, identity)?.name))
    }
    val duplicateFinder = DuplicateFinder(context)
    val scanner = PackageScanner(context)
    val usageReader = UsageReader(context)
    val access = AccessManager(context)
    val history = HistoryStore(context)
    val executor = Executor(context, scanner, history)
    val optimizer = Optimizer(context)
    val settings = SettingsStore(context)
    val health = HealthReader(context)
    val batteryHistory = BatteryHistoryStore(context)
    val inspector = PackageInspector(context)

    private val _device = MutableStateFlow<DeviceInfo?>(null)
    val device: StateFlow<DeviceInfo?> = _device.asStateFlow()

    private val _scan = MutableStateFlow(ScanState())
    val scan: StateFlow<ScanState> = _scan.asStateFlow()
    private val scanLock = Mutex()

    init {
        scope.launch { rescan() }
        // Keep the opt-in background sampler in sync with the stored preference, including after an app update.
        scope.launch {
            settings.settings.collect { BatteryHistoryWorker.sync(context, it.batteryMonitoring) }
        }
    }

    suspend fun rescan() = scanLock.withLock {
        _scan.update { it.copy(scanning = true, error = null) }
        try {
            withContext(Dispatchers.IO) {
                val info = DeviceInfoReader.read(context, identity)
                _device.value = info
                access.refresh()
                val facts = scanner.scan()
                val oemLocks = runCatching { integration.dynamicProtections(info.services) }.getOrDefault(emptyMap())
                val dynamic = scanner.dynamicProtections(oemLocks)
                val usage = usageReader.read()
                val duplicates = runCatching { duplicateFinder.find() }.getOrDefault(emptyList())
                val dupOf = duplicates.flatMap { g -> g.packages.map { it to g.name } }.toMap()
                val apps = facts.map { f ->
                    AppPackage(f, classifier.classify(f, dynamic), usage[f.packageName]?.lastUsed, dupOf[f.packageName])
                }
                _scan.value = ScanState(apps, usage, duplicates, scanning = false, lastScan = System.currentTimeMillis())
            }
        } catch (t: Throwable) {
            _scan.update { it.copy(scanning = false, error = t.message ?: t.toString()) }
        }
    }

    fun app(pkg: String): AppPackage? = _scan.value.apps.firstOrNull { it.packageName == pkg }
}

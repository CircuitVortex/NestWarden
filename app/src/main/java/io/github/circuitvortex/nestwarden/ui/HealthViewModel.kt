package io.github.circuitvortex.nestwarden.ui

import android.app.Application
import android.os.PowerManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.circuitvortex.nestwarden.core.health.AdviceSeverity
import io.github.circuitvortex.nestwarden.core.health.BatteryAnalytics
import io.github.circuitvortex.nestwarden.core.health.BatteryHistoryStore
import io.github.circuitvortex.nestwarden.core.health.BatteryHistoryWorker
import io.github.circuitvortex.nestwarden.core.health.BatteryRecord
import io.github.circuitvortex.nestwarden.core.health.HealthAdvisor
import io.github.circuitvortex.nestwarden.core.health.HealthSnapshot
import io.github.circuitvortex.nestwarden.core.optimize.Optimizer
import io.github.circuitvortex.nestwarden.repository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class HealthUiState(
    val snapshot: HealthSnapshot? = null,
    val storage: Optimizer.StorageSummary? = null,
    val history: List<BatteryRecord> = emptyList(),
    val advice: List<io.github.circuitvortex.nestwarden.core.health.HealthAdvice> = emptyList(),
    val loading: Boolean = true,
    val monitoring: Boolean = false,
    val backgroundMonitoring: Boolean = false,
    val error: String? = null,
    val lastUpdated: Long = 0,
) {
    val hasAnyMeasurement get() = snapshot?.let {
        it.memory != null || it.cpu != null || it.thermal != null || it.battery != null || it.storage != null
    } == true
    val warningCount get() = advice.count { it.severity != AdviceSeverity.INFO }
}

/** Polls real device measurements only while the Health screen is visible. */
class HealthViewModel(application: Application) : AndroidViewModel(application) {
    private val repo = application.repository
    private val _state = MutableStateFlow(HealthUiState())
    val state: StateFlow<HealthUiState> = _state.asStateFlow()

    private var pollJob: Job? = null
    private var storageRefreshedAt = 0L
    private var cachedStorage: Optimizer.StorageSummary? = null

    init {
        viewModelScope.launch {
            repo.settings.settings.collect { s ->
                _state.value = _state.value.copy(backgroundMonitoring = s.batteryMonitoring)
            }
        }
        refreshHistory()
    }

    fun start() {
        if (pollJob?.isActive == true) return
        pollJob = viewModelScope.launch {
            while (isActive) {
                sample()
                delay(POLL_MS)
            }
        }
    }

    fun stop() {
        pollJob?.cancel()
        pollJob = null
    }

    fun refresh() = viewModelScope.launch { sample() }

    fun refreshHistory() = viewModelScope.launch {
        val records = withContext(Dispatchers.IO) { repo.batteryHistory.records() }
        _state.value = _state.value.copy(history = records)
        recomputeAdvice()
    }

    fun clearHistory() = viewModelScope.launch {
        withContext(Dispatchers.IO) { repo.batteryHistory.clear() }
        _state.value = _state.value.copy(history = emptyList())
        recomputeAdvice()
    }

    fun setBackgroundMonitoring(enabled: Boolean) = viewModelScope.launch {
        repo.settings.setBatteryMonitoring(enabled)
        BatteryHistoryWorker.sync(getApplication(), enabled)
        _state.value = _state.value.copy(backgroundMonitoring = enabled)
    }

    fun sessions() = BatteryAnalytics.sessions(_state.value.history)
    fun overnight() = BatteryAnalytics.overnight(_state.value.history)

    private suspend fun sample() {
        val snapshot = withContext(Dispatchers.IO) { runCatching { repo.health.snapshot() }.getOrNull() }
        if (snapshot == null) {
            _state.value = _state.value.copy(loading = false, error = "Android did not return any measurements.", monitoring = false)
            return
        }
        val now = System.currentTimeMillis()
        if (now - storageRefreshedAt > STORAGE_REFRESH_MS) {
            val apps = repo.scan.value.apps
            cachedStorage = withContext(Dispatchers.IO) { runCatching { repo.optimizer.storage(apps) }.getOrNull() }
            storageRefreshedAt = now
        }
        var history = _state.value.history
        snapshot.battery?.let { battery ->
            val screenOn = runCatching {
                getApplication<Application>().getSystemService(PowerManager::class.java)?.isInteractive == true
            }.getOrDefault(false)
            val record = BatteryRecord(
                time = snapshot.timestamp,
                level = battery.levelPercent,
                tempC = battery.tempC,
                charging = battery.isCharging,
                screenOn = screenOn,
            )
            history = withContext(Dispatchers.IO) { repo.batteryHistory.add(record) }
        }
        _state.value = _state.value.copy(
            snapshot = snapshot,
            storage = cachedStorage,
            history = history,
            advice = HealthAdvisor.advise(snapshot, cachedStorage, history),
            loading = false,
            monitoring = true,
            error = snapshot.errors.firstOrNull(),
            lastUpdated = snapshot.timestamp,
        )
    }

    private fun recomputeAdvice() {
        val s = _state.value
        _state.value = s.copy(advice = HealthAdvisor.advise(s.snapshot ?: return, s.storage, s.history))
    }

    companion object {
        private const val POLL_MS = 3_000L
        private const val STORAGE_REFRESH_MS = 60_000L
    }
}

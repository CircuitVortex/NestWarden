package io.github.circuitvortex.nestwarden.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.circuitvortex.nestwarden.core.model.AppPackage
import io.github.circuitvortex.nestwarden.core.threat.ThreatIntel
import io.github.circuitvortex.nestwarden.core.threat.ThreatReport
import io.github.circuitvortex.nestwarden.core.threat.ThreatScanner
import io.github.circuitvortex.nestwarden.core.threat.VtState
import io.github.circuitvortex.nestwarden.repository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class ThreatUiState(
    val scanning: Boolean = false,
    val status: String = "Pick an APK or choose an installed app.",
    val report: ThreatReport? = null,
    val vtEnabled: Boolean = false,
    val vtKey: String = "",
    val vt: VtState = VtState.Idle,
)

class ThreatViewModel(app: Application) : AndroidViewModel(app) {

    private val scanner = ThreatScanner(app)
    private val intel = ThreatIntel()
    private val prefs = app.getSharedPreferences("guard_online", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(
        ThreatUiState(
            vtEnabled = prefs.getBoolean("enabled", false),
            vtKey = prefs.getString("api_key", "").orEmpty(),
        ),
    )
    val state: StateFlow<ThreatUiState> = _state.asStateFlow()

    val packages: List<AppPackage>
        get() = getApplication<Application>().repository.scan.value.apps

    fun scanUri(uri: Uri) {
        viewModelScope.launch {
            _state.update { it.copy(scanning = true, status = "Reading APK…", report = null, vt = VtState.Idle) }
            val file = runCatching { copyToCache(uri) }.getOrElse { e ->
                fail("Could not read the file: ${e.message}")
                return@launch
            }
            scan(file)
        }
    }

    fun scanInstalled(pkg: String) {
        viewModelScope.launch {
            val shell = getApplication<Application>().repository.access.shell()
            _state.update {
                it.copy(
                    scanning = true,
                    status = if (shell == null) "Reading $pkg (manifest only, no Shizuku)…" else "Extracting $pkg…",
                    report = null,
                    vt = VtState.Idle,
                )
            }
            val report = runCatching { scanner.scanInstalled(shell, pkg) }.getOrElse { e ->
                fail("Could not scan $pkg: ${e.message}")
                return@launch
            }
            done(report)
        }
    }

    fun setVtEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("enabled", enabled).apply()
        _state.update { it.copy(vtEnabled = enabled, vt = VtState.Idle) }
        if (enabled) maybeOnline()
    }

    fun setVtKey(key: String) {
        prefs.edit().putString("api_key", key.trim()).apply()
        _state.update { it.copy(vtKey = key, vt = VtState.Idle) }
    }

    fun checkOnline() {
        val s = _state.value
        val report = s.report ?: return
        if (s.vtKey.isBlank()) {
            _state.update { it.copy(vt = VtState.Error("Add a VirusTotal API key first.")) }
            return
        }
        if (report.sha256.isBlank()) {
            _state.update {
                it.copy(vt = VtState.Error("No hash: this was a manifest-only scan. Start Shizuku and scan again for online lookup."))
            }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(vt = VtState.Loading) }
            val result = intel.lookup(_state.value.vtKey, report.sha256)
            _state.update { it.copy(vt = result) }
        }
    }

    fun clear() {
        _state.update { it.copy(report = null, status = "Pick an APK or choose an installed app.", vt = VtState.Idle) }
    }

    private suspend fun scan(file: File) {
        _state.update { it.copy(scanning = true, status = "Scanning ${file.name}…") }
        val shell = getApplication<Application>().repository.access.shell()
        val report = runCatching { scanner.scanFile(file, shell) }.getOrElse { e ->
            fail("Scan failed: ${e.message}")
            return
        }
        done(report)
    }

    private fun done(report: ThreatReport) {
        _state.update {
            it.copy(
                scanning = false,
                status = if (report.notes.any { n -> n.startsWith("Manifest-only") })
                    "Finished with manifest-only analysis (no APK file access)."
                else "Scan complete.",
                report = report,
            )
        }
        maybeOnline()
    }

    private fun maybeOnline() {
        val s = _state.value
        if (s.vtEnabled && s.vtKey.isNotBlank()) checkOnline()
    }

    private suspend fun copyToCache(uri: Uri): File = withContext(Dispatchers.IO) {
        val app = getApplication<Application>()
        val dir = File(app.cacheDir, "threat").apply { mkdirs() }
        val out = File(dir, "picked.apk")
        app.contentResolver.openInputStream(uri)?.use { input ->
            out.outputStream().use { output -> input.copyTo(output) }
        } ?: error("the document could not be opened")
        out
    }

    private fun fail(message: String) {
        _state.update { it.copy(scanning = false, status = message, vt = VtState.Idle) }
    }
}

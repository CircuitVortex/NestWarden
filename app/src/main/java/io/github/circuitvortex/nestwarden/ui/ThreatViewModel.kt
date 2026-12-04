package io.github.circuitvortex.nestwarden.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.circuitvortex.nestwarden.core.model.AppPackage
import io.github.circuitvortex.nestwarden.core.threat.ThreatReport
import io.github.circuitvortex.nestwarden.core.threat.ThreatScanner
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
)

class ThreatViewModel(app: Application) : AndroidViewModel(app) {

    private val scanner = ThreatScanner(app)

    private val _state = MutableStateFlow(ThreatUiState())
    val state: StateFlow<ThreatUiState> = _state.asStateFlow()

    val packages: List<AppPackage>
        get() = getApplication<Application>().repository.scan.value.apps

    fun scanUri(uri: Uri) {
        viewModelScope.launch {
            _state.value = ThreatUiState(scanning = true, status = "Reading APK…")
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
            if (shell == null) {
                fail("Shizuku or root is required to read installed APKs.")
                return@launch
            }
            _state.value = ThreatUiState(scanning = true, status = "Extracting $pkg…")
            val report = runCatching { scanner.scanInstalled(shell, pkg) }.getOrElse { e ->
                fail("Could not scan $pkg: ${e.message}")
                return@launch
            }
            _state.value = ThreatUiState(scanning = false, status = "Scan complete", report = report)
        }
    }

    fun clear() {
        _state.value = ThreatUiState()
    }

    private suspend fun scan(file: File) {
        _state.update { it.copy(scanning = true, status = "Scanning ${file.name}…") }
        val shell = getApplication<Application>().repository.access.shell()
        val report = runCatching { scanner.scanFile(file, shell) }.getOrElse { e ->
            fail("Scan failed: ${e.message}")
            return
        }
        _state.value = ThreatUiState(scanning = false, status = "Scan complete", report = report)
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
        _state.value = ThreatUiState(scanning = false, status = message)
    }
}

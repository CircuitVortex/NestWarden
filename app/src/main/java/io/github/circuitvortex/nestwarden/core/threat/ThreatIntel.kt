package io.github.circuitvortex.nestwarden.core.threat

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Result of the optional online reputation lookup. Only the SHA-256 hash ever leaves the phone. */
sealed interface VtState {
    data object Idle : VtState
    data object Loading : VtState
    data object NotFound : VtState
    data class Verdict(
        val malicious: Int,
        val suspicious: Int,
        val harmless: Int,
        val undetected: Int,
        val total: Int,
        val names: List<String>,
    ) : VtState
    data class Error(val message: String) : VtState
}

class ThreatIntel {

    suspend fun lookup(apiKey: String, hash: String): VtState = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) return@withContext VtState.Error("Add a VirusTotal API key first.")
        if (!hash.matches(Regex("^[a-f0-9]{64}$"))) return@withContext VtState.Error("No valid SHA-256 hash for this APK.")
        var conn: HttpURLConnection? = null
        try {
            conn = (URL("https://www.virustotal.com/api/v3/files/$hash").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 20_000
                setRequestProperty("x-apikey", apiKey.trim())
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "NestWarden/1.0")
            }
            when (val code = conn.responseCode) {
                200 -> parse(conn.inputStream.bufferedReader().use { it.readText() })
                404 -> VtState.NotFound
                400 -> VtState.Error("VirusTotal rejected the hash (HTTP 400).")
                401, 403 -> VtState.Error("API key rejected (HTTP $code). Check it and try again.")
                429 -> VtState.Error("VirusTotal rate limit or quota reached (HTTP 429). Try later.")
                else -> VtState.Error("VirusTotal answered HTTP $code.")
            }
        } catch (e: Exception) {
            VtState.Error("Online check failed: ${e.message ?: e.javaClass.simpleName}")
        } finally {
            conn?.disconnect()
        }
    }

    private fun parse(body: String): VtState = runCatching {
        val attributes = JSONObject(body).getJSONObject("data").getJSONObject("attributes")
        val stats = attributes.optJSONObject("last_analysis_stats")
            ?: return@runCatching VtState.Error("VirusTotal returned no analysis stats.")
        val names = attributes.optJSONArray("names")?.let { arr ->
            (0 until minOf(arr.length(), 3)).mapNotNull { i -> arr.optString(i).takeIf { it.isNotBlank() } }
        }.orEmpty()
        val malicious = stats.optInt("malicious")
        val suspicious = stats.optInt("suspicious")
        val harmless = stats.optInt("harmless")
        val undetected = stats.optInt("undetected")
        VtState.Verdict(malicious, suspicious, harmless, undetected, malicious + suspicious + harmless + undetected, names)
    }.getOrElse { e -> VtState.Error("Could not read the VirusTotal response: ${e.message}") }
}

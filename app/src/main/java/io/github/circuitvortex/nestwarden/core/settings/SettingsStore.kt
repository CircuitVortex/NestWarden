package io.github.circuitvortex.nestwarden.core.settings

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.circuitvortex.nestwarden.core.model.RemovalMethod
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class ThemeMode(val label: String) { SYSTEM("Follow system"), DARK("Dark"), LIGHT("Light") }

data class AppSettings(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val method: RemovalMethod = RemovalMethod.DISABLE,
    val fallbackUninstall: Boolean = true,
    val skipUsedWithinDays: Int = 14,
    /** null = not answered yet: every ecosystem counts as used. */
    val usedEcosystems: Set<String>? = null,
    /** Ecosystem keys that existed when the user answered; newer keys count as used until answered. */
    val knownEcosystems: Set<String>? = null,
    val preferRoot: Boolean = false,
    val setupDone: Boolean = false,
    val progressLevel: Int = 2,
    val showSystemInOptimizer: Boolean = false,
    /** Opt-in WorkManager sampling for battery history and overnight-drain detection. */
    val batteryMonitoring: Boolean = false,
)

private val Context.dataStore by preferencesDataStore(name = "settings")

class SettingsStore(private val context: Context) {
    private object K {
        val theme = stringPreferencesKey("theme")
        val method = stringPreferencesKey("method")
        val fallback = booleanPreferencesKey("fallback_uninstall")
        val skipDays = intPreferencesKey("skip_used_days")
        val ecosystems = stringSetPreferencesKey("used_ecosystems")
        val ecosystemsAnswered = booleanPreferencesKey("ecosystems_answered")
        val ecosystemsKnown = stringSetPreferencesKey("known_ecosystems")
        val preferRoot = booleanPreferencesKey("prefer_root")
        val setupDone = booleanPreferencesKey("setup_done")
        val progressLevel = intPreferencesKey("progress_level")
        val showSystem = booleanPreferencesKey("show_system_optimizer")
        val batteryMonitoring = booleanPreferencesKey("battery_monitoring")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { p: Preferences ->
        AppSettings(
            theme = p[K.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.SYSTEM,
            method = p[K.method]?.let { runCatching { RemovalMethod.valueOf(it) }.getOrNull() } ?: RemovalMethod.DISABLE,
            fallbackUninstall = p[K.fallback] ?: true,
            skipUsedWithinDays = p[K.skipDays] ?: 14,
            usedEcosystems = if (p[K.ecosystemsAnswered] == true) p[K.ecosystems].orEmpty() else null,
            knownEcosystems = p[K.ecosystemsKnown] ?: if (p[K.ecosystemsAnswered] == true) V1_ECOSYSTEMS else null,
            preferRoot = p[K.preferRoot] ?: false,
            setupDone = p[K.setupDone] ?: false,
            progressLevel = p[K.progressLevel] ?: 2,
            showSystemInOptimizer = p[K.showSystem] ?: false,
            batteryMonitoring = p[K.batteryMonitoring] ?: false,
        )
    }

    suspend fun setTheme(v: ThemeMode) = context.dataStore.edit { it[K.theme] = v.name }
    suspend fun setMethod(v: RemovalMethod) = context.dataStore.edit { it[K.method] = v.name }
    suspend fun setFallback(v: Boolean) = context.dataStore.edit { it[K.fallback] = v }
    suspend fun setSkipDays(v: Int) = context.dataStore.edit { it[K.skipDays] = v }
    suspend fun setUsedEcosystems(v: Set<String>, known: Set<String>) = context.dataStore.edit {
        it[K.ecosystems] = v
        it[K.ecosystemsKnown] = known
        it[K.ecosystemsAnswered] = true
    }

    companion object {
        /** Ecosystem keys of NestWarden 1.x (Samsung only). Answers saved by 1.x know nothing about other brands. */
        val V1_ECOSYSTEMS = setOf("WALLET", "PASS", "WEARABLE", "SMARTTHINGS", "DEX", "LINK_WINDOWS", "QUICK_SHARE",
            "BIXBY", "HEALTH", "ACCOUNT", "FIND_MY", "SECURE_FOLDER", "SPEN", "GAMING", "GALAXY_AI", "THEMES", "EDGE",
            "ACCESSIBILITY", "CAR")

        /** Keys the user said they use, plus every key they were never asked about. */
        fun effectiveUsed(s: AppSettings, all: Set<String>): Set<String> {
            val used = s.usedEcosystems ?: return all
            val known = s.knownEcosystems ?: all
            return (used + (all - known)).intersect(all)
        }
    }
    suspend fun setPreferRoot(v: Boolean) = context.dataStore.edit { it[K.preferRoot] = v }
    suspend fun setSetupDone(v: Boolean) = context.dataStore.edit { it[K.setupDone] = v }
    suspend fun setProgressLevel(v: Int) = context.dataStore.edit { it[K.progressLevel] = v }
    suspend fun setShowSystem(v: Boolean) = context.dataStore.edit { it[K.showSystem] = v }
    suspend fun setBatteryMonitoring(v: Boolean) = context.dataStore.edit { it[K.batteryMonitoring] = v }
}

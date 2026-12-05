package io.github.circuitvortex.nestwarden.core.health

import android.content.Context
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** Small persisted ring of battery samples. Shared by the Health screen and the optional background worker. */
class BatteryHistoryStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(BatteryRecord.serializer())

    @Synchronized
    fun records(): List<BatteryRecord> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return runCatching { json.decodeFromString(serializer, raw) }.getOrDefault(emptyList())
            .sortedBy { it.time }
    }

    /** Returns the stored list after adding, or the unchanged list when the sample is too close to the previous one. */
    @Synchronized
    fun add(record: BatteryRecord): List<BatteryRecord> {
        val current = records()
        val last = current.lastOrNull()
        if (last != null && record.time - last.time in 0 until SAMPLE_INTERVAL_MS &&
            last.charging == record.charging && last.level == record.level) {
            return current
        }
        val updated = (current + record).takeLast(MAX_RECORDS)
        prefs.edit().putString(KEY, json.encodeToString(serializer, updated)).apply()
        return updated
    }

    @Synchronized
    fun clear() {
        prefs.edit().remove(KEY).apply()
    }

    companion object {
        const val SAMPLE_INTERVAL_MS = 5 * 60 * 1000L
        const val MAX_RECORDS = 1000
        private const val PREFS = "battery_history"
        private const val KEY = "samples"
    }
}

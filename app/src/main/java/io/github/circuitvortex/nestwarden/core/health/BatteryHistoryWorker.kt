package io.github.circuitvortex.nestwarden.core.health

import android.content.Context
import android.os.PowerManager
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.circuitvortex.nestwarden.core.settings.SettingsStore
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/**
 * Optional low-frequency battery sampler. The user opts in from Settings; it records only level, temperature,
 * charging and screen state, stores everything locally, and never wakes the phone with a foreground service.
 */
class BatteryHistoryWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val enabled = runCatching { SettingsStore(applicationContext).settings.first().batteryMonitoring }
            .getOrDefault(false)
        if (!enabled) return Result.success()
        val battery = runCatching { HealthReader(applicationContext).batteryOnly() }.getOrNull()
            ?: return Result.retry()
        val screenOn = runCatching {
            applicationContext.getSystemService(PowerManager::class.java)?.isInteractive == true
        }.getOrDefault(false)
        BatteryHistoryStore(applicationContext).add(
            BatteryRecord(
                time = System.currentTimeMillis(),
                level = battery.levelPercent,
                tempC = battery.tempC,
                charging = battery.isCharging,
                screenOn = screenOn,
            )
        )
        return Result.success()
    }

    companion object {
        const val UNIQUE_NAME = "battery-history-sampling"
        const val INTERVAL_MINUTES = 30L

        fun sync(context: Context, enabled: Boolean) {
            val wm = runCatching { WorkManager.getInstance(context) }.getOrNull() ?: return
            if (!enabled) {
                wm.cancelUniqueWork(UNIQUE_NAME)
                return
            }
            val request = PeriodicWorkRequestBuilder<BatteryHistoryWorker>(INTERVAL_MINUTES, TimeUnit.MINUTES)
                .build()
            wm.enqueueUniquePeriodicWork(UNIQUE_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}

package com.solseek_probe

import android.content.Context
import androidx.work.Configuration
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

class PulseAlertWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val minMove = inputData.getDouble(KEY_MIN_MOVE_PCT, 5.0)
        val minTvl = inputData.getDouble(KEY_MIN_TVL_USD, 25_000.0)
        return try {
            val (spots, pools) = SolSeekRepository.fetchAlertsAndSpot()
            val sol = spots.firstOrNull { it.symbol == "SOL" }
            val skr = spots.firstOrNull { it.symbol == "SKR" }
            if (sol != null) {
                val skrTxt = if (skr != null && skr.priceUsd > 0) " · SKR $${"%.4f".format(skr.priceUsd)}" else ""
                SolSeekPortfolioWidget.saveSnapshot(
                    applicationContext,
                    "SOL $${"%.2f".format(sol.priceUsd)} (${"%+.1f".format(sol.change24h)}%)$skrTxt",
                    "WorkManager BG · ${pools.size} Solana pools synced",
                )
            }
            val hit = PulseLogic.evaluateAlertHit(pools, minMove, minTvl)
            val stamp = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
            val summary = if (hit != null) {
                val title = "SolSeek BG Alert: ${hit.name} (${"%+.1f".format(hit.chg24hPct)}%)"
                val body = "WorkManager check · TVL ${PulseLogic.formatCompactUsd(hit.tvlUsd)} · Vol ${PulseLogic.formatCompactUsd(hit.vol24hUsd)} · ${hit.riskLevel}"
                AlertNotifier.fireAlert(applicationContext, title, body, hit.mint)
                "WorkManager SUCCEEDED ($stamp) -> ${hit.name} (${"%+.1f".format(hit.chg24hPct)}%)"
            } else {
                "WorkManager SUCCEEDED ($stamp) -> ${pools.size} pools scanned"
            }
            PulseWorkScheduler.saveLastSummary(applicationContext, summary)
            Result.success(workDataOf(KEY_SUMMARY to summary))
        } catch (e: Exception) {
            val msg = "WorkManager retry: ${e.message?.take(60) ?: "network"}"
            PulseWorkScheduler.saveLastSummary(applicationContext, msg)
            Result.retry()
        }
    }

    companion object {
        const val KEY_MIN_MOVE_PCT = "min_move_pct"
        const val KEY_MIN_TVL_USD = "min_tvl_usd"
        const val KEY_SUMMARY = "summary"
    }
}

object PulseWorkScheduler {
    private const val PERIODIC_WORK_NAME = "solseek_periodic_pulse"
    private const val PREFS = "solseek_worker_prefs"
    private const val KEY_LAST_SUMMARY = "last_summary"

    private fun wm(context: Context): WorkManager {
        val appCtx = context.applicationContext
        if (!WorkManager.isInitialized()) {
            runCatching { WorkManager.initialize(appCtx, Configuration.Builder().build()) }
        }
        return WorkManager.getInstance(appCtx)
    }

    private fun networkConstraints(): Constraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    fun schedulePeriodic(context: Context, minMovePct: Double = 5.0, minTvlUsd: Double = 25_000.0) {
        val req = PeriodicWorkRequestBuilder<PulseAlertWorker>(15, TimeUnit.MINUTES)
            .setConstraints(networkConstraints())
            .setInputData(
                workDataOf(
                    PulseAlertWorker.KEY_MIN_MOVE_PCT to minMovePct,
                    PulseAlertWorker.KEY_MIN_TVL_USD to minTvlUsd,
                ),
            )
            .build()
        wm(context).enqueueUniquePeriodicWork(
            PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            req,
        )
    }

    fun cancelPeriodic(context: Context) {
        wm(context).cancelUniqueWork(PERIODIC_WORK_NAME)
    }

    fun runOnceNow(context: Context, minMovePct: Double = 5.0, minTvlUsd: Double = 25_000.0): UUID {
        val req = OneTimeWorkRequestBuilder<PulseAlertWorker>()
            .setConstraints(networkConstraints())
            .setInputData(
                workDataOf(
                    PulseAlertWorker.KEY_MIN_MOVE_PCT to minMovePct,
                    PulseAlertWorker.KEY_MIN_TVL_USD to minTvlUsd,
                ),
            )
            .build()
        wm(context).enqueue(req)
        return req.id
    }

    fun workInfoFlow(context: Context, id: UUID) = wm(context).getWorkInfoByIdFlow(id)

    fun saveLastSummary(context: Context, summary: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LAST_SUMMARY, summary)
            .apply()
    }

    fun readLastSummary(context: Context): String {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_LAST_SUMMARY, "Periodic 15m WorkManager armed (NetworkType.CONNECTED)")
            ?: "Periodic 15m WorkManager armed"
    }
}

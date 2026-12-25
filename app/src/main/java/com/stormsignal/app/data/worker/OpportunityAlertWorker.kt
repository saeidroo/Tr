package com.stormsignal.app.data.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.stormsignal.app.MainActivity
import com.stormsignal.app.R
import com.stormsignal.app.data.local.StormDatabase
import com.stormsignal.app.data.network.MarketDataRepository
import com.stormsignal.app.data.network.MarketDataRepository.Companion.runCatchingCancellable
import com.stormsignal.app.domain.engine.OpportunityAlertPolicy
import com.stormsignal.app.domain.engine.StormAnalysisCoordinator
import com.stormsignal.app.domain.engine.StormRadarEngine
import com.stormsignal.app.domain.engine.StormRegistries
import com.stormsignal.app.domain.engine.TechnicalBrainEngine
import com.stormsignal.app.domain.model.ConsensusStatus
import com.stormsignal.app.domain.model.NewsSnapshot
import com.stormsignal.app.domain.model.RadarCandidate
import com.stormsignal.app.domain.model.SignalDirection
import com.stormsignal.app.domain.model.TradePlan
import com.stormsignal.app.domain.model.UnifiedConsensus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Background Radar Alert Worker (Stage 21/31 — Tri-Brain Consensus Integrated).
 *
 * Filters candidates with OpportunityAlertPolicy, then verifies direction & 3-stage
 * TradePlan via StormAnalysisCoordinator.analyzeSinglePass / TriBrainConsensusEngine.decide
 * before posting alerts.
 */
class OpportunityAlertWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            val prefs = applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            if (!prefs.getBoolean(KEY_ALERTS_ENABLED, true)) {
                return@withContext Result.success()
            }

            val interval = StormRegistries.normalizeTimeframe(
                prefs.getString(KEY_ALERT_INTERVAL, "4h") ?: "4h",
                defaultTf = "4h"
            )
            val excludeMajors = prefs.getBoolean(KEY_EXCLUDE_MAJORS, true)

            val db = StormDatabase.getInstance(applicationContext)
            val dao = db.stormDao()
            val repo = MarketDataRepository()

            val radarState = StormAnalysisCoordinator.loadRadarModel(dao, interval, applicationContext)
            val histState = StormAnalysisCoordinator.loadHistoricalModel(dao, interval, applicationContext)

            val radarEngine = StormRadarEngine(repo)
            val scan = radarEngine.runLiveScan(
                radarModel = radarState,
                histModel = histState,
                interval = interval,
                excludeMajors = excludeMajors,
                maxDeepAnalyze = 24,
                batchSize = 12,
                mtfTimeframes = listOf(interval, "1d"),
                interBatchDelayMs = 150L,
                stormDao = dao,
                scanAllEligible = false
            )

            val nowMs = System.currentTimeMillis()
            ensureNotificationChannel()

            val policyEligible = scan.candidates
                .filter { candidate ->
                    val key = OpportunityAlertPolicy.alertKey(candidate, interval)
                    val lastNotified = prefs.getLong("last_notify_$key", 0L).takeIf { it > 0L }
                    OpportunityAlertPolicy.evaluate(
                        candidate = candidate,
                        interval = interval,
                        lastNotifiedAtMs = lastNotified,
                        nowMs = nowMs
                    ).shouldNotify
                }
                .take(5)

            val verifiedAlerts = mutableListOf<Triple<RadarCandidate, UnifiedConsensus, TradePlan>>()
            val fetchLimit = StormRegistries.specFor(interval).fetchLimit
            val emptyNews = NewsSnapshot(
                items = emptyList(),
                fearGreedIndex = 50,
                fearGreedLabelFa = "خنثی",
                sentimentScore = 0.0,
                highImpactEventRisk = false,
                source = "WORKER_NO_NEWS",
                fetchedAtMs = nowMs
            )

            for (candidate in policyEligible) {
                val batch = runCatchingCancellable {
                    repo.fetchCandles(
                        rawSymbol = candidate.symbol,
                        interval = interval,
                        limit = fetchLimit,
                        preferredSource = candidate.source.ifBlank { "AUTO" },
                        checkLiveSpreadIfMissing = false
                    )
                }.getOrNull() ?: continue

                if (batch.closedBars.size < 45) continue

                val bundle = runCatchingCancellable {
                    StormAnalysisCoordinator.analyzeSinglePass(
                        symbol = candidate.symbol,
                        interval = interval,
                        closedBars = batch.closedBars,
                        contract = batch.contract,
                        radarModel = radarState,
                        histModel = histState,
                        news = emptyNews,
                        radarCandidate = candidate,
                        marketTrend = scan.marketTrend,
                        exchange = batch.source,
                        marketTier = candidate.marketTier,
                        nowMs = nowMs,
                        forceBoostedProfile45 = prefs.getBoolean(KEY_USE_BOOSTED_PROFILE_45, false)
                    )
                }.getOrNull() ?: continue

                if (bundle.tech.insufficientData || !bundle.tech.atrValid) continue

                val consensus = bundle.consensus
                val plan = bundle.tradePlan
                val directionAligned = consensus.direction == candidate.direction &&
                    consensus.direction != SignalDirection.NEUTRAL &&
                    plan.side == candidate.direction &&
                    consensus.consensusStatus != ConsensusStatus.INSUFFICIENT_DATA

                if (directionAligned) {
                    verifiedAlerts.add(Triple(candidate, consensus, plan))
                }
                if (verifiedAlerts.size >= 3) break
            }

            verifiedAlerts.forEachIndexed { idx, (candidate, consensus, plan) ->
                val policyDecision = OpportunityAlertPolicy.evaluate(
                    candidate = candidate,
                    interval = interval,
                    lastNotifiedAtMs = null,
                    nowMs = nowMs
                )
                val tp1Text = TechnicalBrainEngine.formatSmartPrice(plan.tp1)
                val slText = TechnicalBrainEngine.formatSmartPrice(plan.sl)
                val body = buildString {
                    append(policyDecision.bodyFa)
                    candidate.historicalRepeat?.takeIf { it.barsScanned > 0 }?.let { rep ->
                        append(" · تکرار تاریخی: ${rep.repeatCount} بار")
                    }
                    append(" · اجماع ${"%.0f".format(Locale.US, consensus.confidence0To100)}٪")
                    append(" · TP1 $tp1Text (BE) / SL $slText")
                }

                postOpportunityNotification(
                    notificationId = BASE_NOTIFICATION_ID + idx,
                    title = policyDecision.titleFa,
                    body = body
                )
                val key = OpportunityAlertPolicy.alertKey(candidate, interval)
                prefs.edit().putLong("last_notify_$key", nowMs).apply()
            }

            Result.success()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            Result.retry()
        }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val mgr = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "هشدار فرصت‌های رادار Storm Signal",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "اعلان‌های خودکار برای فرصت‌های گرید S و A پس از تایید اجماع سه‌مغزه"
        }
        mgr.createNotificationChannel(channel)
    }

    private fun postOpportunityNotification(notificationId: Int, title: String, body: String) {
        val intent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
        val pendingIntent = PendingIntent.getActivity(applicationContext, notificationId, intent, flags)

        val builder = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)

        try {
            NotificationManagerCompat.from(applicationContext).notify(notificationId, builder.build())
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS not granted on Android 13+
        }
    }

    companion object {
        const val UNIQUE_WORK_NAME = "storm_opportunity_alert_worker"
        const val CHANNEL_ID = "storm_radar_alerts"
        const val BASE_NOTIFICATION_ID = 7100
        const val PREFS_NAME = "storm_alert_prefs"
        const val KEY_ALERTS_ENABLED = "alerts_enabled"
        const val KEY_ALERT_INTERVAL = "alert_interval"
        const val KEY_EXCLUDE_MAJORS = "exclude_majors"
        const val KEY_USE_BOOSTED_PROFILE_45 = "use_boosted_model_profile_45"

        fun schedulePeriodic(context: Context, intervalHours: Long = 4L) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<OpportunityAlertWorker>(
                intervalHours.coerceAtLeast(1L),
                TimeUnit.HOURS
            )
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }

        fun cancelPeriodic(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME)
        }
    }
}

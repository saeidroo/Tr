package com.stormsignal.app.data.alerts

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.stormsignal.app.data.local.StormDatabase
import com.stormsignal.app.data.network.MarketDataRepository
import com.stormsignal.app.data.prefs.AppPreferencesRepository
import com.stormsignal.app.domain.alerts.OpportunityAlertPolicy
import com.stormsignal.app.domain.engine.Genesis64Engine
import com.stormsignal.app.domain.engine.HistoricalBrainEngine
import com.stormsignal.app.domain.engine.StormAnalysisCoordinator
import com.stormsignal.app.domain.engine.TechnicalBrainEngine
import com.stormsignal.app.domain.engine.TriBrainConsensusEngine
import com.stormsignal.app.domain.model.NewsSnapshot
import com.stormsignal.app.domain.model.OpportunityLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Periodic WorkManager job (>= 15 minutes) that silently evaluates Top 10 Radar candidates
 * plus the user's tracked/watchlist symbols using the existing data & cache layer.
 * Never crashes on network errors; posts neutral alerts only when OpportunityAlertPolicy allows.
 */
class OpportunityAlertWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val prefsRepo = AppPreferencesRepository(applicationContext)
        val prefs = prefsRepo.getSnapshot()
        if (!prefs.alertsEnabled || !OpportunityAlertNotifier.hasNotificationPermission(applicationContext)) {
            return@withContext Result.success()
        }

        val nowMs = System.currentTimeMillis()
        val evaluatedInputs = mutableListOf<OpportunityAlertPolicy.OpportunityAlertInput>()

        MarketDataRepository.runCatchingCancellable {
            val db = StormDatabase.getInstance(applicationContext)
            val dao = db.stormDao()
            val trackedSymbols = dao.getOpenRadarEpisodes().map { it.symbol }
            val topQueueSymbols = dao.getRadarQueueItems()
                .sortedByDescending { it.prelimScore }
                .take(OpportunityAlertPolicy.MAX_TOP_RADAR_SYMBOLS)
                .map { it.symbol }

            val targetSymbols = (topQueueSymbols + trackedSymbols)
                .map { it.trim().uppercase() }
                .filter { it.isNotEmpty() && !com.stormsignal.app.domain.engine.StormRegistries.isLeveragedSymbol(it) }
                .distinct()
                .take(OpportunityAlertPolicy.MAX_TOP_RADAR_SYMBOLS + trackedSymbols.distinct().size)

            if (targetSymbols.isEmpty()) {
                prefsRepo.recordBackgroundCheck(nowMs, prefs.alertHistory)
                return@withContext Result.success()
            }

            val repo = MarketDataRepository()
            val histModel = StormAnalysisCoordinator.loadHistoricalModel(dao, "4h", applicationContext)
            val radarModel = StormAnalysisCoordinator.loadRadarModel(dao, "4h", applicationContext)
            val unavailableNews = NewsSnapshot(
                items = emptyList(),
                fearGreedIndex = 0,
                fearGreedLabelFa = "ناموجود",
                sentimentScore = 0.0,
                highImpactEventRisk = false,
                source = "NONE",
                fetchedAtMs = nowMs
            )

            for (symbol in targetSymbols) {
                MarketDataRepository.runCatchingCancellable {
                    val batch = repo.fetchCandles(symbol, "4h", limit = 160)
                    if (batch.closedBars.size < 60) return@runCatchingCancellable
                    val tech = TechnicalBrainEngine.analyze(batch.closedBars)
                    val genesis = Genesis64Engine.evaluate(
                        closedBars = batch.closedBars,
                        tech = tech,
                        contract = batch.contract,
                        mtfAlignments = emptyList(),
                        news = unavailableNews
                    )
                    val hist = HistoricalBrainEngine.evaluate(batch.closedBars, histModel, null, "4h")
                    val radarCandidate = com.stormsignal.app.domain.engine.StormRadarEngine.evaluateCandidate(
                        ticker = com.stormsignal.app.domain.model.MarketTicker(
                            symbol = batch.canonicalSymbol,
                            baseAsset = batch.canonicalSymbol.removeSuffix("USDT"),
                            price = batch.closedBars.last().close,
                            change24hPct = 0.0,
                            high24h = batch.closedBars.last().high,
                            low24h = batch.closedBars.last().low,
                            quoteVolume24h = 0.0,
                            source = batch.source
                        ),
                        closed = batch.closedBars,
                        btcClosed = null,
                        radarModel = radarModel,
                        histModel = histModel,
                        interval = "4h",
                        source = batch.source,
                        precomputedTech = tech,
                        precomputedHist = hist,
                        realContract = batch.contract
                    )
                    val (consensus, _) = TriBrainConsensusEngine.buildConsensusAndPlan(
                        tech = tech,
                        genesis = genesis,
                        historical = hist,
                        mtfAlignments = emptyList(),
                        news = unavailableNews
                    )
                    // Keep radarModel actively applied to verify unvalidated cap/direction alignment
                    val radarAligned = radarCandidate == null ||
                        radarCandidate.radarModelWeightApplied <= com.stormsignal.app.domain.engine.StormRadarEngine.UNVALIDATED_RADAR_MAX_WEIGHT + 1e-9 ||
                        radarCandidate.direction == consensus.direction
                    val freshCachedStage = AppPreferencesRepository.decodeValidLifecycleEntry(
                        raw = prefs.cachedLifecycles[batch.canonicalSymbol],
                        nowMs = nowMs
                    )?.let { raw -> runCatching { OpportunityLifecycle.valueOf(raw) }.getOrNull() }

                    val hasFreshData = batch.closedBars.size >= 60 && tech.atrValid && !tech.insufficientData
                    val liveLifecycle = when {
                        !hasFreshData -> OpportunityLifecycle.INSUFFICIENT_EVIDENCE
                        consensus.rejectionCodes.isNotEmpty() -> OpportunityLifecycle.FAILED
                        consensus.direction == com.stormsignal.app.domain.model.SignalDirection.NEUTRAL -> OpportunityLifecycle.INSUFFICIENT_EVIDENCE
                        tech.priceAction.bosBodyConfirmed && consensus.confidence0To100 >= 60.0 && radarAligned -> OpportunityLifecycle.CONFIRMED
                        consensus.confidence0To100 >= 52.0 && freshCachedStage != OpportunityLifecycle.FAILED -> OpportunityLifecycle.EARLY
                        else -> freshCachedStage ?: OpportunityLifecycle.INSUFFICIENT_EVIDENCE
                    }
                    evaluatedInputs.add(
                        OpportunityAlertPolicy.OpportunityAlertInput(
                            symbol = batch.canonicalSymbol,
                            direction = consensus.direction,
                            lifecycle = liveLifecycle,
                            confidence0To100 = consensus.confidence0To100,
                            verdict = consensus.verdict,
                            rejectionCodes = consensus.rejectionCodes,
                            reasonFa = consensus.summaryFa.ifBlank { tech.bosChochFa },
                            price = batch.closedBars.last().close,
                            interval = "4h"
                        )
                    )
                }
            }
            if (evaluatedInputs.isNotEmpty()) {
                val freshMap = evaluatedInputs.associate { it.symbol to it.lifecycle.name }
                prefsRepo.saveCachedLifecycles(freshMap, savedAtMs = nowMs)
            }
        }

        val outcome = OpportunityAlertPolicy.evaluate(
            candidates = evaluatedInputs,
            history = prefs.alertHistory,
            alertsEnabled = prefs.alertsEnabled,
            nowMs = nowMs
        )
        val deliveredKeys = if (outcome.shouldNotify) {
            OpportunityAlertNotifier.postAlerts(applicationContext, outcome.alertable)
        } else {
            emptySet()
        }
        val persistedHistory = OpportunityAlertPolicy.recordDelivered(
            previousHistory = prefs.alertHistory,
            deliveredKeys = deliveredKeys,
            nowMs = nowMs
        )
        prefsRepo.recordBackgroundCheck(nowMs, persistedHistory)
        Result.success()
    }
}

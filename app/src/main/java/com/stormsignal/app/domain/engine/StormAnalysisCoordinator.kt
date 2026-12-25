package com.stormsignal.app.domain.engine

import android.content.Context
import android.content.res.AssetManager
import com.stormsignal.app.data.local.ModelJsonSerializer as RoomModelJsonSerializer
import com.stormsignal.app.data.local.StormDao
import com.stormsignal.app.domain.model.BtcAlignmentSummary
import com.stormsignal.app.domain.model.Candle
import com.stormsignal.app.domain.model.DataContract
import com.stormsignal.app.domain.model.FutureProjectionPoint
import com.stormsignal.app.domain.model.Genesis64Result
import com.stormsignal.app.domain.model.HistoricalBrainResult
import com.stormsignal.app.domain.model.HistoricalModelState
import com.stormsignal.app.domain.model.MarketTrendPulse
import com.stormsignal.app.domain.model.MasterMarketForecast
import com.stormsignal.app.domain.model.NewsSnapshot
import com.stormsignal.app.domain.model.RadarCandidate
import com.stormsignal.app.domain.model.RadarModelState
import com.stormsignal.app.domain.model.SignalDirection
import com.stormsignal.app.domain.model.TechnicalBrainReport
import com.stormsignal.app.domain.model.TechnicalBrainResult
import com.stormsignal.app.domain.model.TimeframeAlignment
import com.stormsignal.app.domain.model.TradePlan
import com.stormsignal.app.domain.model.UnifiedConsensus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Single-Pass Analysis Coordinator (Stage 29 — Strict Parity Edition).
 *
 * Orchestrates TechnicalBrainEngine, TechnicalIntelligenceEngine, Genesis64Engine,
 * HistoricalBrainEngine, MasterMarketForecastEngine, and TriBrainConsensusEngine
 * over strictly closed, UTC-aligned candles without duplicate indicator passes.
 */
object StormAnalysisCoordinator {

    private const val KEY_HIST_MODEL_PREFIX = "historical_model_v4"
    private const val KEY_RADAR_MODEL_PREFIX = "radar_model_v7"

    data class FullAnalysisBundle(
        val symbol: String,
        val interval: String,
        val contract: DataContract,
        val tech: TechnicalBrainResult,
        val report: TechnicalBrainReport,
        val genesis: Genesis64Result,
        val historical: HistoricalBrainResult,
        val consensus: UnifiedConsensus,
        val tradePlan: TradePlan,
        val forecast: MasterMarketForecast,
        val projection: List<FutureProjectionPoint>,
        val mtfAlignments: List<TimeframeAlignment>,
        val btcAlignment: BtcAlignmentSummary
    )

    suspend fun loadRadarModel(
        dao: StormDao?,
        interval: String,
        appContext: Context? = null,
        assetManager: AssetManager? = appContext?.assets
    ): RadarModelState = withContext(Dispatchers.IO) {
        val normTf = RadarLearningEngine.normalizeTimeframe(interval)
        val modelKey = "${KEY_RADAR_MODEL_PREFIX}_$normTf"
        val resolvedAssets = assetManager ?: appContext?.assets
        if (dao != null) {
            return@withContext RoomModelJsonSerializer.loadRadarWithRecovery(
                dao = dao,
                modelKey = modelKey,
                timeframe = normTf,
                assets = resolvedAssets
            ).model
        }
        val assetOutcome = RoomModelJsonSerializer.loadRadarFromAssets(resolvedAssets, normTf)
        if (assetOutcome.isValid) return@withContext assetOutcome.value
        RadarLearningEngine.defaultModelState(normTf)
    }

    fun loadRadarFromAssets(
        assetManager: AssetManager?,
        interval: String
    ): RadarModelState? {
        val normTf = RadarLearningEngine.normalizeTimeframe(interval)
        return RoomModelJsonSerializer.loadRadarFromAssets(assetManager, normTf)
            .takeIf { it.isValid }?.value
    }

    suspend fun loadHistoricalModel(
        dao: StormDao?,
        interval: String,
        appContext: Context? = null,
        assetManager: AssetManager? = appContext?.assets
    ): HistoricalModelState = withContext(Dispatchers.IO) {
        val normTf = HistoricalBrainEngine.normalizeTimeframe(interval)
        val modelKey = "${KEY_HIST_MODEL_PREFIX}_$normTf"
        val resolvedAssets = assetManager ?: appContext?.assets
        if (dao != null) {
            return@withContext RoomModelJsonSerializer.loadHistoricalWithRecovery(
                dao = dao,
                modelKey = modelKey,
                timeframe = normTf,
                assets = resolvedAssets
            ).model
        }
        val assetOutcome = RoomModelJsonSerializer.loadHistoricalFromAssets(resolvedAssets, normTf)
        if (assetOutcome.isValid) return@withContext assetOutcome.value
        HistoricalBrainEngine.defaultModelState(normTf)
    }

    fun loadHistoricalFromAssets(
        assetManager: AssetManager?,
        interval: String
    ): HistoricalModelState? {
        val normTf = HistoricalBrainEngine.normalizeTimeframe(interval)
        return RoomModelJsonSerializer.loadHistoricalFromAssets(assetManager, normTf)
            .takeIf { it.isValid }?.value
    }

    fun analyzeSinglePass(
        symbol: String,
        interval: String,
        closedBars: List<Candle>,
        contract: DataContract,
        radarModel: RadarModelState,
        histModel: HistoricalModelState,
        news: NewsSnapshot,
        btcClosedBars: List<Candle>? = null,
        dailyClosedBars: List<Candle>? = null,
        mtfClosedBars: Map<String, List<Candle>> = emptyMap(),
        radarCandidate: RadarCandidate? = null,
        marketTrend: MarketTrendPulse? = null,
        exchange: String? = null,
        marketTier: String = "MID",
        nowMs: Long = System.currentTimeMillis(),
        forceBoostedProfile45: Boolean = false
    ): FullAnalysisBundle {
        val normTf = StormRegistries.normalizeTimeframe(interval, defaultTf = "4h")
        val normSym = symbol.trim().uppercase(Locale.US)

        // 1. Single-pass TechnicalBrainEngine (with analogs & strict snapshots)
        val tech = TechnicalBrainEngine.analyze(
            closedBars = closedBars,
            includeAnalogs = true,
            sourceTimeframe = normTf
        )

        // 2. Multi-timeframe alignments
        val tfMap = LinkedHashMap<String, List<Candle>>().apply {
            put(normTf, closedBars)
            if (dailyClosedBars != null && dailyClosedBars.isNotEmpty()) {
                put("1d", dailyClosedBars)
            }
            for ((k, v) in mtfClosedBars) {
                put(StormRegistries.normalizeTimeframe(k, defaultTf = normTf), v)
            }
        }
        val mtfAlignments = StormRegistries.ORDERED_TIMEFRAME_CODES.map { tf ->
            val bars = tfMap[tf]
            if (bars != null && bars.size >= 35) {
                TechnicalBrainEngine.evaluateTimeframe(tf, bars)
            } else {
                TimeframeAlignment(
                    timeframe = tf,
                    direction = SignalDirection.NEUTRAL,
                    trendStrength = 0.0,
                    bosState = "داده ناکافی",
                    rsi = Double.NaN,
                    adx = Double.NaN,
                    available = false
                )
            }
        }

        // 3. TechnicalIntelligenceEngine reusing precomputedTech
        val report = TechnicalIntelligenceEngine.analyzeReport(
            symbol = normSym,
            interval = normTf,
            closedBars = closedBars,
            contract = contract,
            mtfClosedBars = tfMap,
            btcClosedBars = btcClosedBars,
            nowMs = nowMs,
            precomputedTech = tech
        )

        // 4. Genesis 64-Lesson & Historical Brain
        val genesis = Genesis64Engine.evaluate(
            closedBars = closedBars,
            tech = tech,
            contract = contract,
            mtfAlignments = mtfAlignments,
            news = news,
            btcBars = btcClosedBars,
            dailyClosedBars = dailyClosedBars,
            nowSecOverride = nowMs / 1000L
        )
        val historical = HistoricalBrainEngine.evaluate(
            closedBars = closedBars,
            model = histModel,
            btcBars = btcClosedBars,
            interval = normTf
        )

        // 5. UTC-aligned BTC summary & Tri-Brain Consensus + 3-stage RiskPlan
        val btcAlignment = TechnicalIntelligenceEngine.computeBtcAlignment(normSym, closedBars, btcClosedBars)
        val (consensus, plan) = TriBrainConsensusEngine.decide(
            symbol = normSym,
            interval = normTf,
            contract = contract,
            tech = tech,
            genesis = genesis,
            historical = historical,
            radarCandidate = radarCandidate,
            mtfAlignments = mtfAlignments,
            news = news,
            marketTrend = marketTrend,
            mtfDecision = report.mtfDecision,
            btcAlignment = btcAlignment,
            exchange = exchange,
            marketTier = marketTier,
            forceBoostedProfile45 = forceBoostedProfile45,
            modelsAreChampion = histModel.isChampion && radarModel.isChampion
        )

        // 6. Master Market Forecast & 12-step projection
        val forecast = MasterMarketForecastEngine.forecast(
            closedBars = closedBars,
            tech = tech,
            genesis = genesis,
            historical = historical,
            consensus = consensus,
            plan = plan,
            mtfAlignments = mtfAlignments,
            marketTrend = marketTrend
        )
        val projection = TechnicalBrainEngine.buildFutureProjection(
            tech = tech,
            consensus = consensus,
            plan = plan,
            steps = 12,
            forecast = forecast
        )

        return FullAnalysisBundle(
            symbol = normSym,
            interval = normTf,
            contract = contract,
            tech = tech,
            report = report,
            genesis = genesis,
            historical = historical,
            consensus = consensus,
            tradePlan = plan,
            forecast = forecast,
            projection = projection,
            mtfAlignments = mtfAlignments,
            btcAlignment = btcAlignment
        )
    }
}

package com.example.domain.engine

import com.example.data.network.MarketDataRepository
import com.example.domain.model.HistoricalModelState
import com.example.domain.model.MarketTicker
import com.example.domain.model.RadarBucket
import com.example.domain.model.RadarCandidate
import com.example.domain.model.RadarModelState
import com.example.domain.model.SignalDirection
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlin.math.abs

/**
 * Storm Radar & Opportunity Scanner (NO AutoPilot!).
 * FIX: Strictly enforces directional agreement between Radar Pump/Dump scores and Technical+Historical
 * structure before classifying into high-conviction tiers (eliminates PUMP row with SHORT consensus bug!).
 */
class StormRadarEngine(
    private val marketRepo: MarketDataRepository
) {

    data class RadarScanOutput(
        val candidates: List<RadarCandidate>,
        val topGainers: List<MarketTicker>,
        val topLosers: List<MarketTicker>,
        val topVolume: List<MarketTicker>,
        val newListings: List<MarketTicker>,
        val totalTickersScanned: Int,
        val scannedAtMs: Long
    )

    suspend fun runLiveScan(
        radarModel: RadarModelState,
        histModel: HistoricalModelState,
        interval: String = "1h",
        maxDeepAnalyze: Int = 20
    ): RadarScanOutput = coroutineScope {
        val allTickers = marketRepo.fetchAllUsdtTickers()
        if (allTickers.isEmpty()) {
            return@coroutineScope RadarScanOutput(emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), 0, System.currentTimeMillis())
        }

        val topVolume = allTickers.sortedByDescending { it.quoteVolume24h }.take(15)
        val topGainers = allTickers.filter { it.quoteVolume24h >= 1_000_000.0 }.sortedByDescending { it.change24hPct }.take(15)
        val topLosers = allTickers.filter { it.quoteVolume24h >= 1_000_000.0 }.sortedBy { it.change24hPct }.take(15)
        // New/emerging lower-cap active listings (read-only radar view)
        val newListings = allTickers
            .filter { it.quoteVolume24h in 400_000.0..18_000_000.0 && abs(it.change24hPct) >= 3.5 }
            .sortedByDescending { abs(it.change24hPct) }
            .take(15)

        // Shortlist balanced set of high-liquidity + active movers for deep candle-based radar scoring
        val shortlist = LinkedHashMap<String, MarketTicker>()
        listOf("BTCUSDT", "ETHUSDT", "SOLUSDT", "BNBUSDT", "XRPUSDT", "ICPUSDT", "PAXGUSDT").forEach { sym ->
            allTickers.firstOrNull { it.symbol == sym }?.let { shortlist[sym] = it }
        }
        topVolume.take(10).forEach { shortlist.putIfAbsent(it.symbol, it) }
        topGainers.take(6).forEach { shortlist.putIfAbsent(it.symbol, it) }
        topLosers.take(6).forEach { shortlist.putIfAbsent(it.symbol, it) }

        val targets = shortlist.values.take(maxDeepAnalyze)

        // Fetch BTC reference first for relative strength
        val btcBatch = runCatching { marketRepo.fetchCandles("BTCUSDT", interval, 120) }.getOrNull()
        val btcClosed = btcBatch?.closedBars
        val btcRet5 = if (btcClosed != null && btcClosed.size > 6) {
            (btcClosed.last().close - btcClosed[btcClosed.size - 6].close) / btcClosed[btcClosed.size - 6].close
        } else 0.0

        val semaphore = Semaphore(5)
        val candidates = targets.map { ticker ->
            async {
                semaphore.withPermit {
                    runCatching {
                        val batch = if (ticker.symbol == "BTCUSDT" && btcBatch != null) btcBatch
                        else marketRepo.fetchCandles(ticker.symbol, interval, 120)
                        val closed = batch.closedBars
                        if (closed.size < 45) return@runCatching null

                        val tech = TechnicalBrainEngine.analyze(closed)
                        val hist = HistoricalBrainEngine.evaluate(closed, histModel, btcClosed)
                        val rScore = RadarLearningEngine.scoreLatest(closed, radarModel, btcRet5)

                        // Unified direction consistency check (FIX!)
                        val pumpDominant = rScore.pumpScore0To100 >= rScore.dumpScore0To100
                        val rawDir = if (pumpDominant) SignalDirection.LONG else SignalDirection.SHORT
                        val structureAgrees = (rawDir == SignalDirection.LONG && tech.score0To10 >= 5.15 && hist.netEdge >= -0.05) ||
                            (rawDir == SignalDirection.SHORT && tech.score0To10 <= 4.85 && hist.netEdge <= 0.05)

                        val finalDir = if (structureAgrees) rawDir else SignalDirection.NEUTRAL
                        val bestProb = if (pumpDominant) rScore.pumpScore0To100 else rScore.dumpScore0To100
                        val unifiedScore = IndicatorMath.clamp(
                            bestProb * 0.45 +
                                (if (rawDir == SignalDirection.LONG) tech.score0To100 else 100.0 - tech.score0To100) * 0.35 +
                                (if (rawDir == SignalDirection.LONG) hist.score0To100 else 100.0 - hist.score0To100) * 0.20,
                            5.0, 98.0
                        )

                        val bucket = when {
                            finalDir == SignalDirection.LONG && rScore.pumpScore0To100 >= 64.0 && (tech.squeezeRelease || tech.rvol >= 1.45) ->
                                RadarBucket.EARLY_IGNITION
                            finalDir == SignalDirection.LONG && rScore.pumpScore0To100 >= 60.0 ->
                                RadarBucket.PRE_PUMP
                            finalDir == SignalDirection.LONG && (tech.squeezeOn || rScore.pumpScore0To100 >= 54.0) ->
                                RadarBucket.PRE_PUMP_BUILDING
                            finalDir == SignalDirection.SHORT && rScore.dumpScore0To100 >= 64.0 && ticker.change24hPct <= -2.5 ->
                                RadarBucket.ACTIVE_DUMP
                            finalDir == SignalDirection.SHORT && rScore.dumpScore0To100 >= 58.0 ->
                                RadarBucket.PRE_DUMP
                            else -> RadarBucket.WATCH
                        }

                        val reasonFa = buildString {
                            if (tech.squeezeRelease) append("رهاسازی اسکوئیز | ")
                            else if (tech.squeezeOn) append("فشردگی فعال | ")
                            append("RVOL ${"%.1f".format(tech.rvol)}x | ")
                            append("تکنیکال ${"%.1f".format(tech.score0To10)}/10 | ")
                            if (!structureAgrees) append("عدم هم‌راستایی ساختار") else append(tech.bosChochFa)
                        }

                        RadarCandidate(
                            symbol = ticker.symbol,
                            baseAsset = ticker.baseAsset,
                            price = ticker.price,
                            change24hPct = ticker.change24hPct,
                            quoteVolume24h = ticker.quoteVolume24h,
                            direction = finalDir,
                            bucket = bucket,
                            pumpScore = rScore.pumpScore0To100,
                            dumpScore = rScore.dumpScore0To100,
                            unifiedScore = unifiedScore,
                            rvol = tech.rvol,
                            squeezeOn = tech.squeezeOn || tech.squeezeRelease,
                            atrPct = tech.atrPct,
                            rsi14 = tech.rsi14,
                            reasonFa = reasonFa,
                            source = batch.source
                        )
                    }.getOrNull()
                }
            }
        }.awaitAll().filterNotNull().sortedByDescending { candidatePriority(it) }

        RadarScanOutput(
            candidates = candidates,
            topGainers = topGainers,
            topLosers = topLosers,
            topVolume = topVolume,
            newListings = newListings,
            totalTickersScanned = allTickers.size,
            scannedAtMs = System.currentTimeMillis()
        )
    }

    private fun candidatePriority(c: RadarCandidate): Double {
        val tierBonus = when (c.bucket) {
            RadarBucket.EARLY_IGNITION -> 30.0
            RadarBucket.PRE_PUMP -> 22.0
            RadarBucket.PRE_DUMP -> 20.0
            RadarBucket.ACTIVE_DUMP -> 18.0
            RadarBucket.PRE_PUMP_BUILDING -> 14.0
            RadarBucket.WATCH -> 0.0
        }
        return c.unifiedScore + tierBonus
    }
}

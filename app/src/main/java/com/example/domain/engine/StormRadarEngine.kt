package com.example.domain.engine

import com.example.data.network.MarketDataRepository
import com.example.domain.model.HistoricalModelState
import com.example.domain.model.MarketTicker
import com.example.domain.model.MarketTrendPulse
import com.example.domain.model.RadarBucket
import com.example.domain.model.RadarCandidate
import com.example.domain.model.RadarModelState
import com.example.domain.model.SignalDirection
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.ln

/**
 * Whole-Market Early-Move Radar & Opportunity Scanner (NO AutoPilot!).
 *
 * V6.1 Upgrades:
 * - Excludes stablecoins/wrapped pegged tokens AND (by default) mega-cap coins to hunt true
 *   early-ignition setups across the ENTIRE active market (~400+ coins, up to 48 deep-scanned).
 * - Coiled-volatility pre-screen favors tight-range breakout coils (2.5%..10% 24h range) over
 *   already-exhausted >30% vertical spikes.
 * - Early-Ignition-aware structure alignment: doesn't falsely reject fresh squeeze breakouts
 *   just because slower EMA200 is still neutral, while still blocking true counter-trend traps.
 */
class StormRadarEngine(
    private val marketRepo: MarketDataRepository
) {

    companion object {
        val MAJOR_COINS = setOf(
            "BTCUSDT", "ETHUSDT", "SOLUSDT", "BNBUSDT", "XRPUSDT", "ADAUSDT",
            "DOGEUSDT", "TRXUSDT", "TONUSDT", "AVAXUSDT", "LINKUSDT", "LTCUSDT"
        )

        val STABLE_OR_PEGGED = setOf(
            "USDCUSDT", "FDUSDUSDT", "TUSDUSDT", "BUSDUSDT", "DAIUSDT",
            "USDPUSDT", "EURUSDT", "EURIUSDT", "USD1USDT", "XUSDUSDT",
            "WBTCUSDT", "WBETHUSDT"
        )

        /**
         * Pure helper for selecting diverse whole-market radar scan targets (testable offline!).
         */
        fun selectMarketTargets(
            allTickers: List<MarketTicker>,
            excludeMajors: Boolean,
            batchCursor: Int,
            maxTargets: Int = 48
        ): List<MarketTicker> {
            val basePool = allTickers.filter { t ->
                t.symbol.endsWith("USDT") &&
                    t.symbol !in STABLE_OR_PEGGED &&
                    t.price > 0.0 &&
                    t.quoteVolume24h >= 300_000.0 &&
                    (!excludeMajors || t.symbol !in MAJOR_COINS)
            }.distinctBy { it.symbol }
            if (basePool.isEmpty()) return emptyList()

            fun preScreenScore(t: MarketTicker): Double {
                val range = (t.high24h - t.low24h).coerceAtLeast(1e-9)
                val rangePos = ((t.price - t.low24h) / range).coerceIn(0.0, 1.0)
                val rangePct = (range / t.price.coerceAtLeast(1e-9)) * 100.0
                val absChg = abs(t.change24hPct)

                val freshMoveScore = when {
                    absChg in 1.2..8.5 -> 28.0
                    absChg in 8.5..16.0 -> 18.0
                    absChg < 1.2 -> 14.0
                    absChg <= 25.0 -> 7.0
                    else -> -16.0
                }
                val coilTightnessBonus = if (rangePct in 2.5..10.5) 12.0 else if (rangePct < 2.5) 5.0 else 0.0
                val coilPosBonus = when {
                    rangePos in 0.56..0.88 -> 14.0
                    rangePos in 0.14..0.38 -> 11.0
                    else -> 4.0
                }
                val liqScore = ln((t.quoteVolume24h / 300_000.0).coerceAtLeast(1.0)) * 3.0
                val nonMajorBoost = if (t.quoteVolume24h in 450_000.0..150_000_000.0 && t.symbol !in MAJOR_COINS) 13.0 else 0.0
                return freshMoveScore + coilTightnessBonus + coilPosBonus + liqScore + nonMajorBoost
            }

            val ranked = basePool.sortedByDescending { preScreenScore(it) }
            val topHalfCount = (maxTargets * 2) / 3
            val selected = LinkedHashMap<String, MarketTicker>()

            ranked.take(topHalfCount).forEach { selected[it.symbol] = it }

            val rest = ranked.drop(topHalfCount)
            if (rest.isNotEmpty() && selected.size < maxTargets) {
                val need = maxTargets - selected.size
                val startIdx = ((batchCursor * need) % rest.size).coerceAtLeast(0)
                for (k in 0 until minOf(need, rest.size)) {
                    val item = rest[(startIdx + k) % rest.size]
                    selected.putIfAbsent(item.symbol, item)
                }
            }
            return selected.values.take(maxTargets)
        }

        fun classifyMarketTier(symbol: String, quoteVolume24h: Double): String = when {
            symbol in MAJOR_COINS || quoteVolume24h >= 250_000_000.0 -> "MAJOR"
            quoteVolume24h >= 25_000_000.0 -> "MID"
            else -> "SMALL"
        }
    }

    private val scanCursor = AtomicInteger(0)

    data class RadarScanOutput(
        val candidates: List<RadarCandidate>,
        val topGainers: List<MarketTicker>,
        val topLosers: List<MarketTicker>,
        val topVolume: List<MarketTicker>,
        val newListings: List<MarketTicker>,
        val totalTickersScanned: Int,
        val excludedMajors: Boolean = true,
        val scanInterval: String = "4h",
        val scannedAtMs: Long,
        val marketTrend: MarketTrendPulse? = null
    )

    suspend fun runLiveScan(
        radarModel: RadarModelState,
        histModel: HistoricalModelState,
        interval: String = "4h",
        excludeMajors: Boolean = true,
        maxDeepAnalyze: Int = 48
    ): RadarScanOutput = coroutineScope {
        val allTickers = marketRepo.fetchAllUsdtTickers()
            .filter { it.symbol !in STABLE_OR_PEGGED }
            .distinctBy { it.symbol }
        if (allTickers.isEmpty()) {
            return@coroutineScope RadarScanOutput(
                emptyList(), emptyList(), emptyList(), emptyList(), emptyList(),
                0, excludeMajors, interval, System.currentTimeMillis(), null
            )
        }

        val marketPool = if (excludeMajors) allTickers.filter { it.symbol !in MAJOR_COINS } else allTickers
        val topVolume = marketPool.sortedByDescending { it.quoteVolume24h }.take(15)
        val topGainers = marketPool.filter { it.quoteVolume24h >= 500_000.0 }.sortedByDescending { it.change24hPct }.take(15)
        val topLosers = marketPool.filter { it.quoteVolume24h >= 500_000.0 }.sortedBy { it.change24hPct }.take(15)
        val newListings = marketPool
            .filter { it.quoteVolume24h in 300_000.0..20_000_000.0 && abs(it.change24hPct) >= 2.5 }
            .sortedByDescending { abs(it.change24hPct) }
            .take(15)

        val cursor = scanCursor.getAndIncrement()
        val targets = selectMarketTargets(allTickers, excludeMajors, cursor, maxDeepAnalyze)

        val btcBatch = runCatching { marketRepo.fetchCandles("BTCUSDT", interval, 120) }.getOrNull()
        val btcClosed = btcBatch?.closedBars
        val marketTrend = MarketTrendEngine.compute(allTickers, btcClosed)
        val btcTrend = if (btcClosed != null && btcClosed.size >= 50) {
            val btcEma50 = IndicatorMath.ema(btcClosed.map { it.close }, 50).last().coerceAtLeast(1e-9)
            (btcClosed.last().close - btcEma50) / btcEma50
        } else 0.0
        val btcRet6Pct = if (btcClosed != null && btcClosed.size >= 7) {
            val base = btcClosed[btcClosed.size - 7].close.coerceAtLeast(1e-9)
            ((btcClosed.last().close - base) / base) * 100.0
        } else 0.0

        val semaphore = Semaphore(10)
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
                        val rScore = RadarLearningEngine.scoreLatest(closed, radarModel, btcTrend)

                        val coinRet6Pct = if (closed.size >= 7) {
                            val b6 = closed[closed.size - 7].close.coerceAtLeast(1e-9)
                            ((closed.last().close - b6) / b6) * 100.0
                        } else 0.0
                        val rsVsBtcPct = coinRet6Pct - btcRet6Pct

                        val ret3AbsPct = if (closed.size >= 4) {
                            val b3 = closed[closed.size - 4].close.coerceAtLeast(1e-9)
                            abs(((closed.last().close - b3) / b3) * 100.0)
                        } else 0.0
                        val parabolicChase = ret3AbsPct >= 16.0

                        // 12-Bar True Base Breakout / Breakdown detection (VCP / Wyckoff early move)
                        val prior12 = closed.subList(closed.size - 13, closed.size - 1)
                        val prior12High = prior12.maxOf { it.high }
                        val prior12Low = prior12.minOf { it.low }
                        val bullBreakout = !parabolicChase && closed.last().close > prior12High && tech.rvol >= 1.25
                        val bearBreakdown = !parabolicChase && closed.last().close < prior12Low && tech.rvol >= 1.25

                        val pumpDominant = rScore.pumpScore0To100 >= rScore.dumpScore0To100
                        val rawDir = if (pumpDominant) SignalDirection.LONG else SignalDirection.SHORT
                        val isBaseBreakout = (rawDir == SignalDirection.LONG && bullBreakout) ||
                            (rawDir == SignalDirection.SHORT && bearBreakdown)

                        val isFreshIgnition = !parabolicChase &&
                            (tech.squeezeRelease || isBaseBreakout || (tech.rvol >= 1.35 && tech.rsi14 in 45.0..68.0))

                        // Early-ignition-aware agreement: allow fresh squeeze/base ignitions when slower macro hasn't turned bearish,
                        // while blocking true opposite-direction traps.
                        val structureAgrees = if (rawDir == SignalDirection.LONG) {
                            if (isFreshIgnition) tech.score0To10 >= 4.90 && hist.netEdge >= -0.14
                            else tech.score0To10 >= 5.15 && hist.netEdge >= -0.05
                        } else {
                            if (tech.squeezeRelease || isBaseBreakout || tech.rvol >= 1.35) tech.score0To10 <= 5.10 && hist.netEdge <= 0.14
                            else tech.score0To10 <= 4.85 && hist.netEdge <= 0.05
                        }

                        val finalDir = if (structureAgrees) rawDir else SignalDirection.NEUTRAL
                        val bestProb = if (pumpDominant) rScore.pumpScore0To100 else rScore.dumpScore0To100
                        val rsBonus = when {
                            rawDir == SignalDirection.LONG && rsVsBtcPct >= 1.8 && !parabolicChase -> 3.5
                            rawDir == SignalDirection.SHORT && rsVsBtcPct <= -1.8 && !parabolicChase -> 3.5
                            else -> 0.0
                        }
                        val breakoutBonus = if (isBaseBreakout && structureAgrees) 4.5 else 0.0
                        val marketWindBonus = if (finalDir != SignalDirection.NEUTRAL && finalDir == marketTrend.direction) 2.0 else 0.0
                        val chasePenalty = if (parabolicChase) 8.0 else 0.0

                        val rawUnified = IndicatorMath.clamp(
                            bestProb * 0.45 +
                                (if (rawDir == SignalDirection.LONG) tech.score0To100 else 100.0 - tech.score0To100) * 0.35 +
                                (if (rawDir == SignalDirection.LONG) hist.score0To100 else 100.0 - hist.score0To100) * 0.20 +
                                rsBonus + breakoutBonus + marketWindBonus - chasePenalty,
                            5.0, 98.0
                        )
                        // Honest conflict discount: contradictory WATCH items must never outscore aligned hunts!
                        val unifiedScore = if (structureAgrees) rawUnified else minOf(54.0, rawUnified * 0.78)

                        val pThr = (radarModel.metrics.pumpThreshold * 100.0).coerceIn(55.0, 68.0)
                        val dThr = (radarModel.metrics.dumpThreshold * 100.0).coerceIn(54.0, 68.0)
                        val tier = classifyMarketTier(ticker.symbol, ticker.quoteVolume24h)
                        val riskOffGuardOk = marketTrend.score0To100 > 38.0 || rsVsBtcPct >= 1.5

                        val bucket = when {
                            finalDir == SignalDirection.LONG &&
                                (rScore.pumpScore0To100 >= pThr + 1.0 || isBaseBreakout) &&
                                isFreshIgnition &&
                                riskOffGuardOk ->
                                RadarBucket.EARLY_IGNITION
                            finalDir == SignalDirection.LONG && rScore.pumpScore0To100 >= pThr && !parabolicChase ->
                                RadarBucket.PRE_PUMP
                            finalDir == SignalDirection.LONG && (tech.squeezeOn || rScore.pumpScore0To100 >= 53.0) ->
                                RadarBucket.PRE_PUMP_BUILDING
                            finalDir == SignalDirection.SHORT && (rScore.dumpScore0To100 >= dThr + 2.0 || isBaseBreakout) && ticker.change24hPct <= -1.5 ->
                                RadarBucket.ACTIVE_DUMP
                            finalDir == SignalDirection.SHORT && rScore.dumpScore0To100 >= dThr ->
                                RadarBucket.PRE_DUMP
                            else -> RadarBucket.WATCH
                        }

                        val huntGrade = when {
                            finalDir != SignalDirection.NEUTRAL &&
                                (bucket == RadarBucket.EARLY_IGNITION || bucket == RadarBucket.ACTIVE_DUMP) &&
                                unifiedScore >= 72.0 -> "S"
                            finalDir != SignalDirection.NEUTRAL &&
                                bucket != RadarBucket.WATCH &&
                                unifiedScore >= 64.0 -> "A"
                            finalDir != SignalDirection.NEUTRAL && unifiedScore >= 56.0 -> "B"
                            else -> "C"
                        }

                        val targetPct = maxOf(1.8, tech.atrPct * 1.6)
                        val stopPct = maxOf(1.2, tech.atrPct * 1.4)

                        val tierLabel = when (tier) {
                            "SMALL" -> "کوچک‌مارکت"
                            "MID" -> "میان‌مارکت"
                            else -> "شاخص"
                        }
                        val reasonFa = buildString {
                            append("[$tierLabel · $interval] ")
                            if (parabolicChase) append("هشدار کشیدگی سریع | ")
                            else if (isBaseBreakout) append(if (rawDir == SignalDirection.LONG) "شکست سقف ۱۲ کندل | " else "شکست کف ۱۲ کندل | ")
                            else if (tech.squeezeRelease) append("رهاسازی اسکوئیز | ")
                            else if (tech.squeezeOn) append("فشردگی فعال | ")
                            if (abs(rsVsBtcPct) >= 1.5) append("RS=${"%+.1f".format(rsVsBtcPct)}% | ")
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
                            source = batch.source,
                            featuresCsv = rScore.featuresCsv,
                            marketTier = tier,
                            rsVsBtcPct = rsVsBtcPct,
                            targetPct = targetPct,
                            stopPct = stopPct,
                            techScore10 = tech.score0To10,
                            histScore10 = hist.score0To10,
                            huntGrade = huntGrade,
                            isBaseBreakout = isBaseBreakout
                        )
                    }.getOrNull()
                }
            }
        }.awaitAll().filterNotNull().distinctBy { it.symbol }.sortedByDescending { candidatePriority(it) }

        RadarScanOutput(
            candidates = candidates,
            topGainers = topGainers,
            topLosers = topLosers,
            topVolume = topVolume,
            newListings = newListings,
            totalTickersScanned = allTickers.size,
            excludedMajors = excludeMajors,
            scanInterval = interval,
            scannedAtMs = System.currentTimeMillis(),
            marketTrend = marketTrend
        )
    }

    private fun candidatePriority(c: RadarCandidate): Double {
        val tierBonus = when (c.bucket) {
            RadarBucket.EARLY_IGNITION -> 32.0
            RadarBucket.PRE_PUMP -> 24.0
            RadarBucket.PRE_DUMP -> 21.0
            RadarBucket.ACTIVE_DUMP -> 18.0
            RadarBucket.PRE_PUMP_BUILDING -> 15.0
            RadarBucket.WATCH -> 0.0
        }
        val gradeBonus = when (c.huntGrade) {
            "S" -> 10.0
            "A" -> 5.0
            else -> 0.0
        }
        val capBonus = when (c.marketTier) {
            "SMALL" -> 4.5
            "MID" -> 3.0
            else -> 0.0
        }
        val breakoutBonus = if (c.isBaseBreakout && c.direction != SignalDirection.NEUTRAL) 4.0 else 0.0
        return c.unifiedScore + tierBonus + gradeBonus + capBonus + breakoutBonus
    }
}

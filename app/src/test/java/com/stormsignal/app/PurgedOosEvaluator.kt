package com.stormsignal.app

import com.stormsignal.app.data.network.MarketDataRepository
import com.stormsignal.app.domain.engine.ExecutionCostPolicy
import com.stormsignal.app.domain.engine.Genesis64Engine
import com.stormsignal.app.domain.engine.HistoricalBrainEngine
import com.stormsignal.app.domain.engine.TechnicalBrainEngine
import com.stormsignal.app.domain.engine.TriBrainConsensusEngine
import com.stormsignal.app.domain.model.Candle
import com.stormsignal.app.domain.model.NewsSnapshot
import com.stormsignal.app.domain.model.SignalDirection
import com.stormsignal.app.domain.model.SignalVerdict
import kotlin.math.abs
import kotlin.math.sqrt

enum class OosValidationStatus {
    VALIDATED_PURGED_OOS,
    INSUFFICIENT_VALIDATION,
    MISSING_DATASET,
    HASH_MISMATCH,
    INVALID_SCHEMA
}

data class TimeframeOosGate(
    val timeframe: String,
    val intervalSec: Long,
    val horizonBars: Int,
    val minWarmupBars: Int,
    val stepBars: Int,
    val minLongOosSignals: Int,
    val minShortOosSignals: Int,
    val minProfitFactor: Double,
    val minDistinctSymbols: Int
) {
    val minOosSignals: Int get() = minLongOosSignals + minShortOosSignals
    val purgeGapSec: Long get() = intervalSec * (horizonBars + 1L)
}

data class SignalObservation(
    val symbol: String,
    val exchange: String,
    val timeframe: String,
    val timeSec: Long,
    val direction: SignalDirection,
    val confidence01: Double,
    val outcomeWin: Boolean,
    val realizedReturnPct: Double
)

data class WilsonInterval(
    val lower: Double,
    val upper: Double
)

data class PurgedOosReport(
    val timeframe: String,
    val status: OosValidationStatus,
    val trainCount: Int,
    val valCount: Int,
    val purgedCount: Int,
    val testCount: Int,
    val longCount: Int = 0,
    val shortCount: Int = 0,
    val longProfitFactor: Double = Double.NaN,
    val shortProfitFactor: Double = Double.NaN,
    val distinctTestSymbols: Int,
    val exchangesCovered: Set<String>,
    val purgeGapSec: Long,
    val purgeVerified: Boolean,
    val hitRate: Double,
    val wilson95: WilsonInterval?,
    val profitFactor: Double,
    val brierScore: Double,
    val feeSlippagePctPerTrade: Double = ExecutionCostPolicy.DEFAULT_ROUND_TRIP_COST_PCT,
    val note: String
)

/**
 * Strict chronological 3-way Purged OOS evaluator across all 5 supported timeframes
 * (15m, 1h, 4h, 1d, 1w), aligned with SameEngineBacktestEngine acceptance gates:
 * >= 200 resolved LONG AND >= 200 resolved SHORT OOS observations, plus PF >= 1.50
 * overall and per side after fee/slippage deduction.
 */
object PurgedOosEvaluator {

    const val MIN_LONG_OOS_PER_TF = 200
    const val MIN_SHORT_OOS_PER_TF = 200
    const val MIN_PROFIT_FACTOR = 1.50

    val TIMEFRAME_GATES: Map<String, TimeframeOosGate> = linkedMapOf(
        "15m" to TimeframeOosGate("15m", 900L, horizonBars = 12, minWarmupBars = 100, stepBars = 6, minLongOosSignals = MIN_LONG_OOS_PER_TF, minShortOosSignals = MIN_SHORT_OOS_PER_TF, minProfitFactor = MIN_PROFIT_FACTOR, minDistinctSymbols = 4),
        "1h" to TimeframeOosGate("1h", 3_600L, horizonBars = 12, minWarmupBars = 100, stepBars = 6, minLongOosSignals = MIN_LONG_OOS_PER_TF, minShortOosSignals = MIN_SHORT_OOS_PER_TF, minProfitFactor = MIN_PROFIT_FACTOR, minDistinctSymbols = 4),
        "4h" to TimeframeOosGate("4h", 14_400L, horizonBars = 12, minWarmupBars = 100, stepBars = 6, minLongOosSignals = MIN_LONG_OOS_PER_TF, minShortOosSignals = MIN_SHORT_OOS_PER_TF, minProfitFactor = MIN_PROFIT_FACTOR, minDistinctSymbols = 4),
        "1d" to TimeframeOosGate("1d", 86_400L, horizonBars = 10, minWarmupBars = 90, stepBars = 5, minLongOosSignals = MIN_LONG_OOS_PER_TF, minShortOosSignals = MIN_SHORT_OOS_PER_TF, minProfitFactor = MIN_PROFIT_FACTOR, minDistinctSymbols = 4),
        "1w" to TimeframeOosGate("1w", 604_800L, horizonBars = 6, minWarmupBars = 80, stepBars = 3, minLongOosSignals = MIN_LONG_OOS_PER_TF, minShortOosSignals = MIN_SHORT_OOS_PER_TF, minProfitFactor = MIN_PROFIT_FACTOR, minDistinctSymbols = 3)
    )

    fun wilson95Interval(wins: Int, total: Int): WilsonInterval? {
        if (total <= 0) return null
        val z = 1.959963984540054
        val z2 = z * z
        val n = total.toDouble()
        val p = wins / n
        val denom = 1.0 + z2 / n
        val center = (p + z2 / (2.0 * n)) / denom
        val margin = (z * sqrt((p * (1.0 - p) + z2 / (4.0 * n)) / n)) / denom
        return WilsonInterval(
            lower = (center - margin).coerceIn(0.0, 1.0),
            upper = (center + margin).coerceIn(0.0, 1.0)
        )
    }

    fun computeProfitFactor(returns: List<Double>): Double {
        if (returns.isEmpty()) return Double.NaN
        val grossProfit = returns.filter { it > 0.0 }.sum()
        val grossLoss = returns.filter { it < 0.0 }.sumOf { abs(it) }
        return when {
            grossLoss > 1e-12 -> grossProfit / grossLoss
            grossProfit > 1e-12 -> Double.POSITIVE_INFINITY
            else -> 0.0
        }
    }

    fun computeBrierScore(observations: List<SignalObservation>): Double {
        if (observations.isEmpty()) return Double.NaN
        return observations.sumOf { o ->
            val y = if (o.outcomeWin) 1.0 else 0.0
            val p = o.confidence01.coerceIn(0.0, 1.0)
            (p - y) * (p - y)
        } / observations.size
    }

    /**
     * Chronological 60% / 20% / 20% split with mandatory barrier purge gaps between splits.
     * Any observation whose timestamp falls inside [splitEnd, splitEnd + purgeGapSec) is discarded.
     */
    fun evaluateObservations(
        timeframe: String,
        observations: List<SignalObservation>
    ): PurgedOosReport {
        val gate = TIMEFRAME_GATES[timeframe.lowercase()]
            ?: return PurgedOosReport(
                timeframe = timeframe,
                status = OosValidationStatus.INVALID_SCHEMA,
                trainCount = 0, valCount = 0, purgedCount = 0, testCount = 0,
                distinctTestSymbols = 0, exchangesCovered = emptySet(),
                purgeGapSec = 0L, purgeVerified = false,
                hitRate = Double.NaN, wilson95 = null, profitFactor = Double.NaN, brierScore = Double.NaN,
                note = "Unsupported timeframe '$timeframe'"
            )

        val sorted = observations.sortedBy { it.timeSec }
        if (sorted.isEmpty()) {
            return PurgedOosReport(
                timeframe = gate.timeframe,
                status = OosValidationStatus.INSUFFICIENT_VALIDATION,
                trainCount = 0, valCount = 0, purgedCount = 0, testCount = 0,
                distinctTestSymbols = 0, exchangesCovered = emptySet(),
                purgeGapSec = gate.purgeGapSec, purgeVerified = false,
                hitRate = Double.NaN, wilson95 = null, profitFactor = Double.NaN, brierScore = Double.NaN,
                note = "No signals available for ${gate.timeframe}."
            )
        }

        val minT = sorted.first().timeSec
        val maxT = sorted.last().timeSec
        val span = (maxT - minT).coerceAtLeast(1L)
        val trainEndSec = minT + (span * 0.60).toLong()
        val valStartSec = trainEndSec + gate.purgeGapSec
        val valEndSec = minT + (span * 0.80).toLong()
        val testStartSec = valEndSec + gate.purgeGapSec

        val train = sorted.filter { it.timeSec < trainEndSec }
        val validation = sorted.filter { it.timeSec in valStartSec until valEndSec }
        val test = sorted.filter { it.timeSec >= testStartSec }
        val purgedCount = sorted.size - (train.size + validation.size + test.size)

        val purgeVerified = (train.isEmpty() || validation.isEmpty() || (validation.first().timeSec - train.last().timeSec) >= gate.purgeGapSec) &&
            (validation.isEmpty() || test.isEmpty() || (test.first().timeSec - validation.last().timeSec) >= gate.purgeGapSec) &&
            (train.isEmpty() || test.isEmpty() || (test.first().timeSec - train.last().timeSec) >= gate.purgeGapSec)

        val testSymbols = test.map { it.symbol }.toSet()
        val exchanges = sorted.map { it.exchange }.toSet()
        val longTest = test.filter { it.direction == SignalDirection.LONG }
        val shortTest = test.filter { it.direction == SignalDirection.SHORT }
        val wins = test.count { it.outcomeWin }
        val hitRate = if (test.isNotEmpty()) wins.toDouble() / test.size else Double.NaN
        val wilson = wilson95Interval(wins, test.size)
        val pf = computeProfitFactor(test.map { it.realizedReturnPct })
        val longPf = computeProfitFactor(longTest.map { it.realizedReturnPct })
        val shortPf = computeProfitFactor(shortTest.map { it.realizedReturnPct })
        val brier = computeBrierScore(test)

        val pfOk = pf.isFinite() && pf >= gate.minProfitFactor
        val longPfOk = longPf.isFinite() && longPf >= gate.minProfitFactor
        val shortPfOk = shortPf.isFinite() && shortPf >= gate.minProfitFactor

        val meetsGate = purgeVerified &&
            longTest.size >= gate.minLongOosSignals &&
            shortTest.size >= gate.minShortOosSignals &&
            pfOk && longPfOk && shortPfOk &&
            testSymbols.size >= gate.minDistinctSymbols

        val status = if (meetsGate) OosValidationStatus.VALIDATED_PURGED_OOS else OosValidationStatus.INSUFFICIENT_VALIDATION
        val note = when {
            !purgeVerified -> "Barrier purge gap verification failed."
            longTest.size < gate.minLongOosSignals -> "LONG OOS signals ${longTest.size} < required ${gate.minLongOosSignals} for ${gate.timeframe}."
            shortTest.size < gate.minShortOosSignals -> "SHORT OOS signals ${shortTest.size} < required ${gate.minShortOosSignals} for ${gate.timeframe}."
            !pfOk -> "Overall OOS Profit Factor ${"%.2f".format(pf)} < required ${"%.2f".format(gate.minProfitFactor)} for ${gate.timeframe}."
            !longPfOk -> "LONG OOS Profit Factor ${"%.2f".format(longPf)} < required ${"%.2f".format(gate.minProfitFactor)} for ${gate.timeframe}."
            !shortPfOk -> "SHORT OOS Profit Factor ${"%.2f".format(shortPf)} < required ${"%.2f".format(gate.minProfitFactor)} for ${gate.timeframe}."
            testSymbols.size < gate.minDistinctSymbols -> "Distinct OOS symbols ${testSymbols.size} < required ${gate.minDistinctSymbols} for ${gate.timeframe}."
            else -> "Passed strict chronological Purged OOS gate (>=200 LONG & >=200 SHORT, PF>=1.50)."
        }

        return PurgedOosReport(
            timeframe = gate.timeframe,
            status = status,
            trainCount = train.size,
            valCount = validation.size,
            purgedCount = purgedCount,
            testCount = test.size,
            longCount = longTest.size,
            shortCount = shortTest.size,
            longProfitFactor = longPf,
            shortProfitFactor = shortPf,
            distinctTestSymbols = testSymbols.size,
            exchangesCovered = exchanges,
            purgeGapSec = gate.purgeGapSec,
            purgeVerified = purgeVerified,
            hitRate = hitRate,
            wilson95 = wilson,
            profitFactor = pf,
            brierScore = brier,
            feeSlippagePctPerTrade = ExecutionCostPolicy.DEFAULT_ROUND_TRIP_COST_PCT,
            note = note
        )
    }

    /**
     * Generates strictly leak-free Consensus observations from a verified series using
     * the real repository DataContract auditor (never fake metadata or coerced volume).
     */
    fun collectSeriesObservations(
        loaded: LoadedSeries,
        repo: MarketDataRepository = MarketDataRepository(),
        btcByTime: Map<Long, Candle> = emptyMap()
    ): List<SignalObservation> {
        val tf = loaded.entry.timeframe
        val gate = TIMEFRAME_GATES[tf] ?: return emptyList()
        val bars = loaded.candles
        if (bars.size < gate.minWarmupBars + gate.horizonBars + 1) return emptyList()

        val histModel = HistoricalBrainEngine.defaultModelState(tf)
        val out = ArrayList<SignalObservation>()
        val neutralNews = NewsSnapshot(emptyList(), 50, "خنثی", 0.0, false, "PINNED_DATASET", bars.last().timeSec * 1000L)

        var i = gate.minWarmupBars
        while (i + gate.horizonBars < bars.size) {
            val prefix = bars.subList(0, i + 1)
            val window = if (prefix.size > 260) prefix.subList(prefix.size - 260, prefix.size) else prefix
            val nowSec = window.last().timeSec + gate.intervalSec
            val audited = repo.buildAuditedBatch(
                requestedSymbol = loaded.entry.symbol,
                canonicalSymbol = loaded.entry.symbol,
                interval = tf,
                source = loaded.entry.exchange.uppercase(),
                rawCandles = window,
                nowSecOverride = nowSec
            )
            if (audited.closedBars.size >= 40) {
                val alignedBtc = if (btcByTime.isNotEmpty()) {
                    audited.closedBars.mapNotNull { btcByTime[it.timeSec] }.takeIf { it.size >= 40 }
                } else null
                val tech = TechnicalBrainEngine.analyze(audited.closedBars)
                val hist = HistoricalBrainEngine.evaluate(audited.closedBars, histModel, alignedBtc, tf)
                val mtf = listOf(TechnicalBrainEngine.evaluateTimeframe(tf, audited.closedBars))
                val dailyClosed = if (tf == "1d") audited.closedBars else null
                val genesis = Genesis64Engine.evaluate(
                    closedBars = audited.closedBars,
                    tech = tech,
                    contract = audited.contract,
                    mtfAlignments = mtf,
                    news = neutralNews,
                    btcBars = alignedBtc,
                    dailyClosedBars = dailyClosed,
                    nowSecOverride = nowSec
                )
                val (consensus, _) = TriBrainConsensusEngine.buildConsensusAndPlan(tech, genesis, hist, mtf, neutralNews)
                if (consensus.verdict != SignalVerdict.WAIT && consensus.direction != SignalDirection.NEUTRAL) {
                    val entry = bars[i].close
                    val endClose = bars[i + gate.horizonBars].close
                    val rawRetPct = ((endClose - entry) / entry) * 100.0
                    val grossDirRetPct = if (consensus.direction == SignalDirection.LONG) rawRetPct else -rawRetPct
                    val netDirRetPct = grossDirRetPct - ExecutionCostPolicy.DEFAULT_ROUND_TRIP_COST_PCT
                    out.add(
                        SignalObservation(
                            symbol = loaded.entry.symbol,
                            exchange = loaded.entry.exchange,
                            timeframe = tf,
                            timeSec = bars[i].timeSec,
                            direction = consensus.direction,
                            confidence01 = (consensus.confidence0To100 / 100.0).coerceIn(0.0, 1.0),
                            outcomeWin = netDirRetPct > 0.0,
                            realizedReturnPct = netDirRetPct
                        )
                    )
                }
            }
            i += gate.stepBars
        }
        return out
    }
}

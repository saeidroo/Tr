package com.example.domain.engine

import com.example.domain.model.BacktestFoldSummary
import com.example.domain.model.BacktestTrade
import com.example.domain.model.Candle
import com.example.domain.model.EntryReadinessStatus
import com.example.domain.model.FullBacktestReport
import com.example.domain.model.SegmentPerformance
import com.example.domain.model.SignalDirection
import com.example.domain.model.TechnicalDirection
import com.example.domain.model.ValidationGateStatus
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Anti-repainting, zero-look-ahead multi-fold Rolling Walk-Forward Backtest runner calling
 * the EXACT SAME live TechnicalIntelligenceEngine on strictly closed bar prefixes.
 * Enforces Purge/Embargo gaps on EVERY fold and the hard INSUFFICIENT_VALIDATION gate
 * (< 200 resolved OOS trades or OOS Profit Factor < 1.5).
 */
object SameEngineBacktestEngine {

    const val MIN_VALIDATED_SAMPLES = 200
    const val MIN_OOS_PROFIT_FACTOR = 1.50
    private const val DEFAULT_FEE_SLIPPAGE_PCT = 0.16

    fun run(
        symbol: String,
        timeframe: String,
        closedBars: List<Candle>,
        warmupBars: Int = 80,
        purgeBars: Int = 5,
        trainFraction: Double = 0.60,
        stepStride: Int = 3,
        maxHoldBars: Int = 20,
        feeSlippagePct: Double = DEFAULT_FEE_SLIPPAGE_PCT,
        targetFolds: Int = 3
    ): FullBacktestReport {
        val n = closedBars.size
        if (n < warmupBars + 40) {
            return emptyReport(timeframe, purgeBars, "تعداد کندل بسته ($n) برای Walk-Forward ضدبازترسیم کافی نیست.")
        }

        val foldsPlan = buildRollingFolds(
            totalBars = n,
            warmupBars = warmupBars,
            purgeBars = purgeBars,
            trainFraction = trainFraction,
            requestedFolds = targetFolds.coerceAtLeast(1)
        )

        val allTrades = mutableListOf<BacktestTrade>()
        val allRMultiples = mutableListOf<Double>()
        val allMaes = mutableListOf<Double>()
        val allMfes = mutableListOf<Double>()
        val tradeRegimes = mutableListOf<String>()
        val allOosTrades = mutableListOf<BacktestTrade>()
        val foldSummaries = mutableListOf<BacktestFoldSummary>()

        // Evaluate non-overlapping OOS slices across rolling folds (strictly closed prefixes, zero look-ahead)
        for ((foldIdx, window) in foldsPlan.withIndex()) {
            val foldOosTrades = mutableListOf<BacktestTrade>()
            var i = window.oosStartIndex
            while (i < window.oosEndIndex - 2) {
                val prefix = closedBars.subList(0, i + 1)
                val report = TechnicalIntelligenceEngine.analyzeReport(
                    symbol = symbol,
                    interval = timeframe,
                    closedBars = prefix,
                    nowMs = closedBars[i].timeSec * 1000L
                )
                val plan = report.entryPlan
                val dir = report.direction
                val canEnter = (dir == TechnicalDirection.LONG || dir == TechnicalDirection.SHORT) &&
                    !report.overextensionBlocked &&
                    plan.status != EntryReadinessStatus.INVALIDATED &&
                    plan.stopLoss != null &&
                    plan.tp1 != null

                if (!canEnter) {
                    i += stepStride
                    continue
                }

                val entryIdx = i + 1
                if (entryIdx >= window.oosEndIndex) break
                val entry = closedBars[entryIdx].open
                val isLong = dir == TechnicalDirection.LONG
                val sl = plan.stopLoss
                val tp = plan.tp2 ?: plan.tp1
                val risk = abs(entry - sl).coerceAtLeast(entry * 0.004)
                val exitLimit = min(entryIdx + maxHoldBars, min(window.oosEndIndex - 1, n - 1))
                var exitIdx = exitLimit
                var exitPrice = closedBars[exitLimit].close
                var reason = "TIME_EXIT"
                var mae = 0.0
                var mfe = 0.0

                for (j in entryIdx..exitLimit) {
                    val bar = closedBars[j]
                    if (isLong) {
                        val adv = ((entry - bar.low) / entry) * 100.0
                        val fav = ((bar.high - entry) / entry) * 100.0
                        if (adv > mae) mae = adv
                        if (fav > mfe) mfe = fav
                        // Conservative fill: SL checked before TP on ambiguous candles
                        if (bar.low <= sl) { exitIdx = j; exitPrice = sl; reason = "SL"; break }
                        if (bar.high >= tp) { exitIdx = j; exitPrice = tp; reason = "TP"; break }
                    } else {
                        val adv = ((bar.high - entry) / entry) * 100.0
                        val fav = ((entry - bar.low) / entry) * 100.0
                        if (adv > mae) mae = adv
                        if (fav > mfe) mfe = fav
                        if (bar.high >= sl) { exitIdx = j; exitPrice = sl; reason = "SL"; break }
                        if (bar.low <= tp) { exitIdx = j; exitPrice = tp; reason = "TP"; break }
                    }
                }

                val grossRet = if (isLong) ((exitPrice - entry) / entry) * 100.0 else ((entry - exitPrice) / entry) * 100.0
                val netRet = grossRet - feeSlippagePct
                val riskPct = (risk / entry) * 100.0
                val trade = BacktestTrade(
                    entryIndex = entryIdx,
                    exitIndex = exitIdx,
                    side = if (isLong) SignalDirection.LONG else SignalDirection.SHORT,
                    entryPrice = entry,
                    exitPrice = exitPrice,
                    returnPct = netRet,
                    exitReason = reason
                )
                allTrades.add(trade)
                allOosTrades.add(trade)
                foldOosTrades.add(trade)
                allRMultiples.add(if (riskPct > 1e-6) netRet / riskPct else 0.0)
                allMaes.add(mae)
                allMfes.add(mfe)
                tradeRegimes.add(report.trendRegime.name)

                i = exitIdx + purgeBars // Enforce embargo gap after exit
            }

            val foldStats = segment("FOLD_${foldIdx + 1}", foldOosTrades)
            foldSummaries.add(
                BacktestFoldSummary(
                    foldNumber = foldIdx + 1,
                    trainStartIndex = window.trainStartIndex,
                    trainEndIndex = window.trainEndIndex,
                    purgeBars = purgeBars,
                    oosStartIndex = window.oosStartIndex,
                    oosEndIndex = window.oosEndIndex,
                    oosTrades = foldStats.trades,
                    oosWinRatePct = foldStats.winRatePct,
                    oosProfitFactor = foldStats.profitFactor,
                    oosNetReturnPct = computeNetReturnPct(foldOosTrades)
                )
            )
        }

        val totalTrainBars = foldsPlan.sumOf { max(0, it.trainEndIndex - it.trainStartIndex) }
        val totalOosBars = foldsPlan.sumOf { max(0, it.oosEndIndex - it.oosStartIndex) }

        if (allTrades.isEmpty()) {
            return emptyReport(
                tf = timeframe,
                purge = purgeBars,
                reason = "هیچ معامله حل‌شده‌ای در ${foldsPlan.size} فولد خارج از نمونه تولید نشد.",
                foldCount = foldsPlan.size,
                trainBars = totalTrainBars,
                testBars = totalOosBars,
                folds = foldSummaries
            )
        }

        val totalTrades = allTrades.size
        val wins = allTrades.count { it.returnPct > 0.0 }
        val losses = totalTrades - wins
        val winRate = (wins.toDouble() / totalTrades) * 100.0
        val grossWin = allTrades.filter { it.returnPct > 0.0 }.sumOf { it.returnPct }
        val grossLoss = abs(allTrades.filter { it.returnPct <= 0.0 }.sumOf { it.returnPct })
        val pf = if (grossLoss > 1e-9) (grossWin / grossLoss).coerceAtMost(99.0) else if (grossWin > 0.0) 9.99 else 0.0
        val expectancy = allTrades.map { it.returnPct }.average()

        var equity = 100.0
        var peak = 100.0
        var maxDd = 0.0
        for (t in allTrades) {
            equity *= (1.0 + t.returnPct / 100.0)
            if (equity > peak) peak = equity
            val dd = ((peak - equity) / peak) * 100.0
            if (dd > maxDd) maxDd = dd
        }
        val netReturnPct = equity - 100.0
        val feeCost = totalTrades * feeSlippagePct
        val grossReturnPct = netReturnPct + feeCost

        val rets = allTrades.map { it.returnPct }
        val meanR = rets.average()
        val stdR = sqrt(rets.map { (it - meanR) * (it - meanR) }.average())
        val downStd = sqrt(rets.map { if (it < 0.0) it * it else 0.0 }.average())
        val sharpe = if (stdR > 1e-9) (meanR / stdR) * sqrt(totalTrades.toDouble()) else 0.0
        val sortino = if (downStd > 1e-9) (meanR / downStd) * sqrt(totalTrades.toDouble()) else 0.0

        val longStats = segment("LONG", allTrades.filter { it.side == SignalDirection.LONG })
        val shortStats = segment("SHORT", allTrades.filter { it.side == SignalDirection.SHORT })
        val regimeStats = allTrades.indices.groupBy { tradeRegimes[it] }.mapValues { (reg, idxs) ->
            segment(reg, idxs.map { allTrades[it] })
        }

        val oosGrossWin = allOosTrades.filter { it.returnPct > 0.0 }.sumOf { it.returnPct }
        val oosGrossLoss = abs(allOosTrades.filter { it.returnPct <= 0.0 }.sumOf { it.returnPct })
        val oosPf = if (oosGrossLoss > 1e-9) (oosGrossWin / oosGrossLoss).coerceAtMost(99.0) else if (oosGrossWin > 0.0) 9.99 else 0.0

        val gateReasons = mutableListOf<String>()
        if (allOosTrades.size < MIN_VALIDATED_SAMPLES) {
            gateReasons.add("تعداد نمونه خارج از نمونه (${allOosTrades.size}) کمتر از حداقل استاندارد ($MIN_VALIDATED_SAMPLES) است.")
        }
        if (oosPf < MIN_OOS_PROFIT_FACTOR) {
            gateReasons.add("ضریب سود خارج از نمونه (${"%.2f".format(oosPf)}) کمتر از حد مجاز ($MIN_OOS_PROFIT_FACTOR) است.")
        }
        val status = if (gateReasons.isEmpty()) ValidationGateStatus.VALIDATED else ValidationGateStatus.INSUFFICIENT_VALIDATION

        return FullBacktestReport(
            totalTrades = totalTrades,
            wins = wins,
            losses = losses,
            winRatePct = winRate,
            profitFactor = pf,
            expectancyPct = expectancy,
            netReturnPct = netReturnPct,
            grossReturnPct = grossReturnPct,
            feeSlippageCostPct = feeCost,
            maxDrawdownPct = maxDd,
            sharpeRatio = sharpe,
            sortinoRatio = sortino,
            avgRMultiple = allRMultiples.average(),
            avgMaePct = allMaes.average(),
            avgMfePct = allMfes.average(),
            longStats = longStats,
            shortStats = shortStats,
            regimeStats = regimeStats,
            timeframe = timeframe,
            trainBars = totalTrainBars,
            purgeBars = purgeBars,
            testBars = totalOosBars,
            walkForwardFolds = foldsPlan.size,
            oosProfitFactor = oosPf,
            oosTrades = allOosTrades.size,
            validationStatus = status,
            insufficientReasonFa = gateReasons.joinToString(" "),
            trades = allTrades,
            folds = foldSummaries
        )
    }

    internal data class RollingFoldWindow(
        val trainStartIndex: Int,
        val trainEndIndex: Int,
        val oosStartIndex: Int,
        val oosEndIndex: Int
    )

    internal fun buildRollingFolds(
        totalBars: Int,
        warmupBars: Int,
        purgeBars: Int,
        trainFraction: Double,
        requestedFolds: Int
    ): List<RollingFoldWindow> {
        val usable = totalBars - warmupBars
        val minOosPerFold = 24
        val minTrainSpan = 30
        val maxFeasibleFolds = ((usable - purgeBars - minTrainSpan) / (minOosPerFold + purgeBars)).coerceAtLeast(1)
        val foldCount = min(requestedFolds.coerceAtLeast(1), maxFeasibleFolds)
        if (foldCount == 1) {
            val trainEnd = (warmupBars + (usable * trainFraction).toInt())
                .coerceIn(warmupBars + 10, totalBars - purgeBars - 10)
            val oosStart = (trainEnd + purgeBars).coerceAtMost(totalBars - 5)
            return listOf(RollingFoldWindow(warmupBars, trainEnd, oosStart, totalBars))
        }

        val initialTrainBars = max(minTrainSpan, (usable * 0.35).toInt())
        val oosPool = (totalBars - warmupBars - initialTrainBars - purgeBars).coerceAtLeast(minOosPerFold * foldCount)
        val oosBlock = (oosPool / foldCount).coerceAtLeast(minOosPerFold)
        val out = mutableListOf<RollingFoldWindow>()
        for (f in 0 until foldCount) {
            val oosStart = warmupBars + initialTrainBars + purgeBars + (f * oosBlock)
            val oosEnd = if (f == foldCount - 1) totalBars else min(totalBars, oosStart + oosBlock)
            val trainEnd = (oosStart - purgeBars).coerceAtLeast(warmupBars + 10)
            if (oosEnd - oosStart >= 8 && trainEnd > warmupBars) {
                out.add(RollingFoldWindow(warmupBars, trainEnd, oosStart, oosEnd))
            }
        }
        return if (out.isNotEmpty()) out else {
            val trainEnd = (warmupBars + (usable * trainFraction).toInt())
                .coerceIn(warmupBars + 10, totalBars - purgeBars - 10)
            val oosStart = (trainEnd + purgeBars).coerceAtMost(totalBars - 5)
            listOf(RollingFoldWindow(warmupBars, trainEnd, oosStart, totalBars))
        }
    }

    private fun computeNetReturnPct(trades: List<BacktestTrade>): Double {
        var equity = 100.0
        for (t in trades) equity *= (1.0 + t.returnPct / 100.0)
        return equity - 100.0
    }

    private fun segment(key: String, list: List<BacktestTrade>): SegmentPerformance {
        if (list.isEmpty()) return SegmentPerformance(key, 0, 0, 0.0, 0.0, 0.0)
        val wins = list.count { it.returnPct > 0.0 }
        val gw = list.filter { it.returnPct > 0.0 }.sumOf { it.returnPct }
        val gl = abs(list.filter { it.returnPct <= 0.0 }.sumOf { it.returnPct })
        val pf = if (gl > 1e-9) (gw / gl).coerceAtMost(99.0) else if (gw > 0.0) 9.99 else 0.0
        return SegmentPerformance(
            segmentKey = key,
            trades = list.size,
            wins = wins,
            winRatePct = (wins.toDouble() / list.size) * 100.0,
            profitFactor = pf,
            expectancyPct = list.map { it.returnPct }.average()
        )
    }

    private fun emptyReport(
        tf: String,
        purge: Int,
        reason: String,
        foldCount: Int = 0,
        trainBars: Int = 0,
        testBars: Int = 0,
        folds: List<BacktestFoldSummary> = emptyList()
    ) = FullBacktestReport(
        0, 0, 0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0,
        SegmentPerformance("LONG", 0, 0, 0.0, 0.0, 0.0),
        SegmentPerformance("SHORT", 0, 0, 0.0, 0.0, 0.0),
        emptyMap(), tf, trainBars, purge, testBars, foldCount, 0.0, 0,
        ValidationGateStatus.INSUFFICIENT_VALIDATION, reason, emptyList(), folds
    )
}

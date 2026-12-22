package com.stormsignal.app.domain.engine

import com.stormsignal.app.domain.model.BacktestFoldSummary
import com.stormsignal.app.domain.model.BacktestTrade
import com.stormsignal.app.domain.model.Candle
import com.stormsignal.app.domain.model.DataContract
import com.stormsignal.app.domain.model.EntryReadinessStatus
import com.stormsignal.app.domain.model.FullBacktestReport
import com.stormsignal.app.domain.model.HistoricalModelState
import com.stormsignal.app.domain.model.NewsSnapshot
import com.stormsignal.app.domain.model.SegmentPerformance
import com.stormsignal.app.domain.model.SignalDirection
import com.stormsignal.app.domain.model.SignalVerdict
import com.stormsignal.app.domain.model.TechnicalDirection
import com.stormsignal.app.domain.model.TimeframeAlignment
import com.stormsignal.app.domain.model.ValidationGateStatus
import java.security.MessageDigest
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Anti-repainting, zero-look-ahead multi-fold Rolling Walk-Forward Backtest runner.
 *
 * By default ([MODE_LIVE_TRI_BRAIN]), replays the EXACT operational Tri-Brain decision pipeline
 * on strictly closed bar prefixes:
 *   TechnicalBrainEngine -> MTF Alignment (strictly past bars) -> Genesis64Engine ->
 *   HistoricalBrainEngine -> TriBrainConsensusEngine -> TradePlan entry/SL/TP1/TP2 execution.
 *
 * Enforces Purge/Embargo gaps on EVERY fold, conservative SL-before-TP execution, round-trip fee+slippage,
 * honest missing-context disclosure (e.g., unavailable historical news/BTC/HTF bars), and the hard
 * INSUFFICIENT_VALIDATION gate (< 200 resolved OOS trades or OOS Profit Factor < 1.50).
 */
object SameEngineBacktestEngine {

    const val MIN_VALIDATED_SAMPLES = 200
    const val MIN_OOS_PROFIT_FACTOR = 1.50
    const val MODE_LIVE_TRI_BRAIN = "LIVE_TRI_BRAIN"
    const val MODE_TECH_INTELLIGENCE_ONLY = "TECH_INTELLIGENCE_ONLY"
    private const val DEFAULT_FEE_SLIPPAGE_PCT = ExecutionCostPolicy.DEFAULT_ROUND_TRIP_COST_PCT

    fun computeDatasetSha256(symbol: String, timeframe: String, bars: List<Candle>): String {
        val md = MessageDigest.getInstance("SHA-256")
        md.update("${symbol.trim().uppercase()}|${timeframe.trim().lowercase()}|${bars.size}|".toByteArray(Charsets.UTF_8))
        for (b in bars) {
            md.update("${b.timeSec},${b.open},${b.high},${b.low},${b.close},${b.volume};".toByteArray(Charsets.UTF_8))
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun validateDatasetBars(bars: List<Candle>): Pair<ValidationGateStatus?, String> {
        if (bars.isEmpty()) {
            return ValidationGateStatus.MISSING_DATASET to "دیتاست کندل واقعی برای اعتبارسنجی وجود ندارد (MISSING_DATASET)."
        }
        var prevTime = Long.MIN_VALUE
        for ((idx, b) in bars.withIndex()) {
            if (b.timeSec <= 0L ||
                !b.open.isFinite() || !b.high.isFinite() || !b.low.isFinite() || !b.close.isFinite() || !b.volume.isFinite() ||
                b.open <= 0.0 || b.high <= 0.0 || b.low <= 0.0 || b.close <= 0.0 || b.volume < 0.0 ||
                b.high < b.low || b.high < max(b.open, b.close) || b.low > min(b.open, b.close)
            ) {
                return ValidationGateStatus.INVALID_DATASET to "کندل نامعتبر در اندیس $idx (OHLC/حجم/timestamp) شناسایی شد."
            }
            if (b.timeSec <= prevTime) {
                return ValidationGateStatus.INVALID_DATASET to "ترتیب زمانی نامعتبر یا کندل تکراری در اندیس $idx (t=${b.timeSec} <= $prevTime)."
            }
            prevTime = b.timeSec
        }
        return null to ""
    }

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
        targetFolds: Int = 3,
        historicalModel: HistoricalModelState = HistoricalBrainEngine.defaultModelState(),
        btcClosedBars: List<Candle>? = null,
        dailyClosedBars: List<Candle>? = null,
        mtfClosedBars: Map<String, List<Candle>> = emptyMap(),
        engineMode: String = MODE_LIVE_TRI_BRAIN,
        datasetVersion: String = "LIVE_CLOSED_V1"
    ): FullBacktestReport {
        val normMode = if (engineMode == MODE_TECH_INTELLIGENCE_ONLY) MODE_TECH_INTELLIGENCE_ONLY else MODE_LIVE_TRI_BRAIN
        val scopeFa = if (normMode == MODE_LIVE_TRI_BRAIN) {
            "هم‌موتور کامل سه‌مغز زنده (Technical + Genesis + Historical + Consensus)"
        } else {
            "فقط TechnicalIntelligenceEngine (بدون Genesis، Historical و Consensus)"
        }

        val missingNotes = mutableListOf<String>()
        if (normMode == MODE_LIVE_TRI_BRAIN) {
            missingNotes.add("تاریخچه اخبار و نبض لحظه‌ای کل بازار در بازپخش تاریخی موجود نیست")
            if (btcClosedBars.isNullOrEmpty() && !symbol.uppercase().startsWith("BTC")) {
                missingNotes.add("داده تاریخی هم‌زمان BTC در بازپخش ارسال نشده است")
            }
            if (mtfClosedBars.isEmpty()) {
                missingNotes.add("تایم‌فریم‌های چندگانه خارجی در بازپخش ارسال نشده است")
            }
            if (!HistoricalBrainEngine.isValidatedForTimeframe(historicalModel, timeframe)) {
                missingNotes.add("مدل تاریخی تایم‌فریم $timeframe اعتبارسنجی Purged ندارد؛ در بازپخش رأی نمی‌دهد (اجماع ۵۰/۵۰)")
            }
        }
        val missingContextFa = missingNotes.joinToString(" · ")

        val (invalidStatus, invalidReason) = validateDatasetBars(closedBars)
        if (invalidStatus != null) {
            return emptyReport(
                tf = timeframe,
                purge = purgeBars,
                reason = invalidReason,
                engineMode = normMode,
                engineScopeFa = scopeFa,
                missingContextFa = missingContextFa,
                validationStatus = invalidStatus,
                datasetVersion = datasetVersion,
                feeSlippagePctPerTrade = feeSlippagePct,
                purgedSplitVerified = false
            )
        }

        val datasetSha = computeDatasetSha256(symbol, timeframe, closedBars)
        val n = closedBars.size
        if (n < warmupBars + 40) {
            return emptyReport(
                tf = timeframe,
                purge = purgeBars,
                reason = "تعداد کندل بسته ($n) برای Walk-Forward ضدبازترسیم کافی نیست.",
                engineMode = normMode,
                engineScopeFa = scopeFa,
                missingContextFa = missingContextFa,
                datasetVersion = datasetVersion,
                datasetSha256 = datasetSha,
                feeSlippagePctPerTrade = feeSlippagePct
            )
        }

        val foldsPlan = buildRollingFolds(
            totalBars = n,
            warmupBars = warmupBars,
            purgeBars = purgeBars,
            trainFraction = trainFraction,
            requestedFolds = targetFolds.coerceAtLeast(1)
        )
        if (foldsPlan.isEmpty()) {
            return emptyReport(
                tf = timeframe,
                purge = purgeBars,
                reason = "فولد معتبری با حفظ مرز Purge=$purgeBars قابل ساخت نبود.",
                engineMode = normMode,
                engineScopeFa = scopeFa,
                missingContextFa = missingContextFa,
                validationStatus = ValidationGateStatus.PURGE_FAILED,
                datasetVersion = datasetVersion,
                datasetSha256 = datasetSha,
                feeSlippagePctPerTrade = feeSlippagePct,
                purgedSplitVerified = false
            )
        }

        var allPurgesValid = true
        var leakageDetected = false
        for (w in foldsPlan) {
            val idxGapOk = w.oosStartIndex >= w.trainEndIndex + purgeBars && purgeBars >= 0
            val trainEndTs = closedBars.getOrNull((w.trainEndIndex - 1).coerceIn(0, n - 1))?.timeSec ?: 0L
            val oosStartTs = closedBars.getOrNull(w.oosStartIndex.coerceIn(0, n - 1))?.timeSec ?: 0L
            if (!idxGapOk) allPurgesValid = false
            if (w.oosStartIndex < w.trainEndIndex || oosStartTs <= trainEndTs) leakageDetected = true
        }
        if (leakageDetected || !allPurgesValid) {
            val failStatus = if (leakageDetected) ValidationGateStatus.DATA_LEAKAGE_DETECTED else ValidationGateStatus.PURGE_FAILED
            return emptyReport(
                tf = timeframe,
                purge = purgeBars,
                reason = if (leakageDetected) "هم‌پوشانی زمانی Train/OOS شناسایی شد (DATA_LEAKAGE_DETECTED)." else "فاصله Purge بین Train و OOS رعایت نشده است (PURGE_FAILED).",
                foldCount = foldsPlan.size,
                engineMode = normMode,
                engineScopeFa = scopeFa,
                missingContextFa = missingContextFa,
                validationStatus = failStatus,
                datasetVersion = datasetVersion,
                datasetSha256 = datasetSha,
                feeSlippagePctPerTrade = feeSlippagePct,
                purgedSplitVerified = false
            )
        }

        val allTrades = mutableListOf<BacktestTrade>()
        val allRMultiples = mutableListOf<Double>()
        val allMaes = mutableListOf<Double>()
        val allMfes = mutableListOf<Double>()
        val tradeRegimes = mutableListOf<String>()
        val allOosTrades = mutableListOf<BacktestTrade>()
        val foldSummaries = mutableListOf<BacktestFoldSummary>()
        val expectedIntervalSec = intervalToSecondsSafe(timeframe)

        // Evaluate non-overlapping OOS slices across rolling folds (strictly closed prefixes, zero look-ahead)
        for ((foldIdx, window) in foldsPlan.withIndex()) {
            val foldOosTrades = mutableListOf<BacktestTrade>()
            var i = window.oosStartIndex
            while (i < window.oosEndIndex - 2) {
                val barTimeSec = closedBars[i].timeSec
                val nowMs = barTimeSec * 1000L
                val prefix = closedBars.subList(0, i + 1)

                val signal = if (normMode == MODE_LIVE_TRI_BRAIN) {
                    evaluateLiveTriBrainDecision(
                        symbol = symbol,
                        timeframe = timeframe,
                        prefix = prefix,
                        barTimeSec = barTimeSec,
                        expectedIntervalSec = expectedIntervalSec,
                        historicalModel = historicalModel,
                        btcClosedBars = btcClosedBars,
                        dailyClosedBars = dailyClosedBars,
                        mtfClosedBars = mtfClosedBars
                    )
                } else {
                    evaluateTechIntelligenceDecision(symbol, timeframe, prefix, nowMs)
                }

                if (signal == null) {
                    i += stepStride
                    continue
                }

                val entryIdx = i + 1
                if (entryIdx >= window.oosEndIndex) break
                val entry = closedBars[entryIdx].open
                if (!entry.isFinite() || entry <= 0.0) {
                    i += stepStride
                    continue
                }

                val isLong = signal.direction == SignalDirection.LONG
                val slDist = signal.slDist.coerceAtLeast(entry * 0.004)
                val tp1Dist = signal.tp1Dist.coerceAtLeast(slDist * 1.10)
                val tp2Dist = signal.tp2Dist.coerceAtLeast(tp1Dist)

                var activeSl = if (isLong) entry - slDist else entry + slDist
                val tp1 = if (isLong) entry + tp1Dist else entry - tp1Dist
                val tp2 = if (isLong) entry + tp2Dist else entry - tp2Dist

                val exitLimit = min(entryIdx + maxHoldBars, min(window.oosEndIndex - 1, n - 1))
                var exitIdx = exitLimit
                var tp1Filled = false
                var weightedGrossRet = 0.0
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

                        // Conservative fill: SL checked strictly before TP on ambiguous candles
                        if (bar.low <= activeSl) {
                            exitIdx = j
                            exitPrice = activeSl
                            val legRet = ((activeSl - entry) / entry) * 100.0
                            weightedGrossRet = if (tp1Filled) {
                                0.50 * (((tp1 - entry) / entry) * 100.0) + 0.50 * legRet
                            } else {
                                legRet
                            }
                            reason = if (tp1Filled) "TP1+BE" else "SL"
                            break
                        }
                        if (!tp1Filled && bar.high >= tp1) {
                            tp1Filled = true
                            activeSl = entry // move runner stop to breakeven
                            if (bar.high >= tp2) {
                                exitIdx = j
                                exitPrice = tp2
                                weightedGrossRet = 0.50 * (((tp1 - entry) / entry) * 100.0) +
                                    0.50 * (((tp2 - entry) / entry) * 100.0)
                                reason = "TP1+TP2"
                                break
                            }
                        } else if (tp1Filled && bar.high >= tp2) {
                            exitIdx = j
                            exitPrice = tp2
                            weightedGrossRet = 0.50 * (((tp1 - entry) / entry) * 100.0) +
                                0.50 * (((tp2 - entry) / entry) * 100.0)
                            reason = "TP1+TP2"
                            break
                        }
                    } else {
                        val adv = ((bar.high - entry) / entry) * 100.0
                        val fav = ((entry - bar.low) / entry) * 100.0
                        if (adv > mae) mae = adv
                        if (fav > mfe) mfe = fav

                        if (bar.high >= activeSl) {
                            exitIdx = j
                            exitPrice = activeSl
                            val legRet = ((entry - activeSl) / entry) * 100.0
                            weightedGrossRet = if (tp1Filled) {
                                0.50 * (((entry - tp1) / entry) * 100.0) + 0.50 * legRet
                            } else {
                                legRet
                            }
                            reason = if (tp1Filled) "TP1+BE" else "SL"
                            break
                        }
                        if (!tp1Filled && bar.low <= tp1) {
                            tp1Filled = true
                            activeSl = entry
                            if (bar.low <= tp2) {
                                exitIdx = j
                                exitPrice = tp2
                                weightedGrossRet = 0.50 * (((entry - tp1) / entry) * 100.0) +
                                    0.50 * (((entry - tp2) / entry) * 100.0)
                                reason = "TP1+TP2"
                                break
                            }
                        } else if (tp1Filled && bar.low <= tp2) {
                            exitIdx = j
                            exitPrice = tp2
                            weightedGrossRet = 0.50 * (((entry - tp1) / entry) * 100.0) +
                                0.50 * (((entry - tp2) / entry) * 100.0)
                            reason = "TP1+TP2"
                            break
                        }
                    }
                    if (j == exitLimit) {
                        val closeLegRet = if (isLong) ((bar.close - entry) / entry) * 100.0 else ((entry - bar.close) / entry) * 100.0
                        weightedGrossRet = if (tp1Filled) {
                            val tp1Ret = if (isLong) ((tp1 - entry) / entry) * 100.0 else ((entry - tp1) / entry) * 100.0
                            0.50 * tp1Ret + 0.50 * closeLegRet
                        } else {
                            closeLegRet
                        }
                        exitPrice = bar.close
                        reason = if (tp1Filled) "TP1+TIME" else "TIME_EXIT"
                    }
                }

                val netRet = weightedGrossRet - feeSlippagePct
                val riskPct = (slDist / entry) * 100.0
                val trade = BacktestTrade(
                    entryIndex = entryIdx,
                    exitIndex = exitIdx,
                    side = signal.direction,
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
                tradeRegimes.add(signal.regimeKey)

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
                    oosNetReturnPct = computeNetReturnPct(foldOosTrades),
                    trainStartTimeSec = closedBars.getOrNull(window.trainStartIndex.coerceIn(0, n - 1))?.timeSec ?: 0L,
                    trainEndTimeSec = closedBars.getOrNull((window.trainEndIndex - 1).coerceIn(0, n - 1))?.timeSec ?: 0L,
                    oosStartTimeSec = closedBars.getOrNull(window.oosStartIndex.coerceIn(0, n - 1))?.timeSec ?: 0L,
                    oosEndTimeSec = closedBars.getOrNull((window.oosEndIndex - 1).coerceIn(0, n - 1))?.timeSec ?: 0L,
                    purgeVerified = window.oosStartIndex >= window.trainEndIndex + purgeBars
                )
            )
        }

        val totalTrainBars = foldsPlan.sumOf { max(0, it.trainEndIndex - it.trainStartIndex) }
        val totalOosBars = foldsPlan.sumOf { max(0, it.oosEndIndex - it.oosStartIndex) }

        if (allTrades.isEmpty()) {
            return emptyReport(
                tf = timeframe,
                purge = purgeBars,
                reason = "هیچ معامله حل‌شده‌ای توسط موتور $normMode در ${foldsPlan.size} فولد خارج از نمونه تولید نشد.",
                foldCount = foldsPlan.size,
                trainBars = totalTrainBars,
                testBars = totalOosBars,
                folds = foldSummaries,
                engineMode = normMode,
                engineScopeFa = scopeFa,
                missingContextFa = missingContextFa,
                datasetVersion = datasetVersion,
                datasetSha256 = datasetSha,
                feeSlippagePctPerTrade = feeSlippagePct,
                purgedSplitVerified = true
            )
        }

        val totalTrades = allTrades.size
        val wins = allTrades.count { it.returnPct > 0.0 }
        val losses = totalTrades - wins
        val winRate = (wins.toDouble() / totalTrades) * 100.0
        val pf = computeProfitFactor(allTrades)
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

        val oosPf = computeProfitFactor(allOosTrades)
        val oosLongTrades = allOosTrades.filter { it.side == SignalDirection.LONG }
        val oosShortTrades = allOosTrades.filter { it.side == SignalDirection.SHORT }
        val oosLongPf = computeProfitFactor(oosLongTrades)
        val oosShortPf = computeProfitFactor(oosShortTrades)

        val gateReasons = mutableListOf<String>()
        if (oosLongTrades.size < MIN_VALIDATED_SAMPLES) {
            gateReasons.add("معاملات حل‌شده LONG خارج از نمونه (${oosLongTrades.size}) کمتر از حداقل استاندارد ($MIN_VALIDATED_SAMPLES) است.")
        }
        if (oosShortTrades.size < MIN_VALIDATED_SAMPLES) {
            gateReasons.add("معاملات حل‌شده SHORT خارج از نمونه (${oosShortTrades.size}) کمتر از حداقل استاندارد ($MIN_VALIDATED_SAMPLES) است.")
        }
        if (!oosPf.isFinite()) {
            gateReasons.add("ضریب سود کلی خارج از نمونه نامشخص است.")
        } else if (oosPf < MIN_OOS_PROFIT_FACTOR) {
            gateReasons.add("ضریب سود کلی خارج از نمونه (${"%.2f".format(oosPf)}) کمتر از حد مجاز ($MIN_OOS_PROFIT_FACTOR) است.")
        }
        if (oosLongTrades.size >= MIN_VALIDATED_SAMPLES && (!oosLongPf.isFinite() || oosLongPf < MIN_OOS_PROFIT_FACTOR)) {
            gateReasons.add("ضریب سود LONG خارج از نمونه (${if (oosLongPf.isFinite()) "%.2f".format(oosLongPf) else "N/A"}) کمتر از $MIN_OOS_PROFIT_FACTOR است.")
        }
        if (oosShortTrades.size >= MIN_VALIDATED_SAMPLES && (!oosShortPf.isFinite() || oosShortPf < MIN_OOS_PROFIT_FACTOR)) {
            gateReasons.add("ضریب سود SHORT خارج از نمونه (${if (oosShortPf.isFinite()) "%.2f".format(oosShortPf) else "N/A"}) کمتر از $MIN_OOS_PROFIT_FACTOR است.")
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
            folds = foldSummaries,
            engineMode = normMode,
            engineScopeFa = scopeFa,
            missingContextFa = missingContextFa,
            datasetVersion = datasetVersion,
            datasetSha256 = datasetSha,
            feeSlippagePctPerTrade = feeSlippagePct,
            longResolvedTrades = oosLongTrades.size,
            shortResolvedTrades = oosShortTrades.size,
            purgedSplitVerified = true
        )
    }

    private data class ReplaySignal(
        val direction: SignalDirection,
        val slDist: Double,
        val tp1Dist: Double,
        val tp2Dist: Double,
        val regimeKey: String
    )

    private fun evaluateLiveTriBrainDecision(
        symbol: String,
        timeframe: String,
        prefix: List<Candle>,
        barTimeSec: Long,
        expectedIntervalSec: Long,
        historicalModel: HistoricalModelState,
        btcClosedBars: List<Candle>?,
        dailyClosedBars: List<Candle>?,
        mtfClosedBars: Map<String, List<Candle>>
    ): ReplaySignal? {
        val normTf = timeframe.lowercase()
        val tech = TechnicalBrainEngine.analyze(prefix)
        val contract = buildRealPrefixContract(prefix, timeframe, expectedIntervalSec, barTimeSec)

        // Strictly slice all external series at barTimeSec (ZERO look-ahead!)
        val btcSlice = when {
            symbol.uppercase().startsWith("BTC") -> prefix
            !btcClosedBars.isNullOrEmpty() -> btcClosedBars.filter { it.timeSec <= barTimeSec }.takeIf { it.size >= 35 }
            else -> null
        }

        val dailySlice = when {
            normTf == "1d" -> prefix
            !dailyClosedBars.isNullOrEmpty() -> dailyClosedBars.filter { it.timeSec <= barTimeSec }.takeIf { it.size >= 35 }
            normTf == "4h" && prefix.size >= 210 -> aggregateClosedBars(prefix, 6).takeIf { it.size >= 35 }
            else -> null
        }

        val mtfAlignments = listOf("15m", "1h", "4h", "1d", "1w").map { tf ->
            val tfBars = when {
                tf == normTf -> prefix
                tf == "1d" && dailySlice != null -> dailySlice
                else -> mtfClosedBars[tf]?.filter { it.timeSec <= barTimeSec }
            }
            if (tfBars != null && tfBars.size >= 35) {
                TechnicalBrainEngine.evaluateTimeframe(tf, tfBars)
            } else {
                TimeframeAlignment(tf, SignalDirection.NEUTRAL, 0.0, "داده تاریخی ناموجود", Double.NaN, Double.NaN, available = false)
            }
        }

        val replayNews = NewsSnapshot(
            items = emptyList(),
            fearGreedIndex = 50,
            fearGreedLabelFa = "ناموجود (بازپخش تاریخی)",
            sentimentScore = 0.0,
            highImpactEventRisk = false,
            source = "REPLAY_NO_NEWS_HISTORY",
            fetchedAtMs = barTimeSec * 1000L
        )

        val genesis = Genesis64Engine.evaluate(
            closedBars = prefix,
            tech = tech,
            contract = contract,
            mtfAlignments = mtfAlignments,
            news = replayNews,
            btcBars = btcSlice,
            dailyClosedBars = dailySlice,
            nowSecOverride = barTimeSec
        )
        val historical = HistoricalBrainEngine.evaluate(
            closedBars = prefix,
            model = historicalModel,
            btcBars = btcSlice,
            interval = timeframe
        )
        val (consensus, plan) = TriBrainConsensusEngine.buildConsensusAndPlan(
            tech = tech,
            genesis = genesis,
            historical = historical,
            mtfAlignments = mtfAlignments,
            news = replayNews,
            marketTrend = null
        )

        val canEnter = (consensus.direction == SignalDirection.LONG || consensus.direction == SignalDirection.SHORT) &&
            consensus.verdict != SignalVerdict.WAIT &&
            plan.sl > 0.0 &&
            plan.tp1 > 0.0 &&
            plan.entry > 0.0

        if (!canEnter) return null
        return ReplaySignal(
            direction = consensus.direction,
            slDist = abs(plan.entry - plan.sl),
            tp1Dist = abs(plan.tp1 - plan.entry),
            tp2Dist = abs(plan.tp2 - plan.entry),
            regimeKey = consensus.marketRegimeFa.ifBlank { historical.regimeKey }
        )
    }

    private fun evaluateTechIntelligenceDecision(
        symbol: String,
        timeframe: String,
        prefix: List<Candle>,
        nowMs: Long
    ): ReplaySignal? {
        val report = TechnicalIntelligenceEngine.analyzeReport(
            symbol = symbol,
            interval = timeframe,
            closedBars = prefix,
            nowMs = nowMs
        )
        val plan = report.entryPlan
        val dir = report.direction
        val canEnter = (dir == TechnicalDirection.LONG || dir == TechnicalDirection.SHORT) &&
            !report.overextensionBlocked &&
            plan.status != EntryReadinessStatus.INVALIDATED &&
            plan.status != EntryReadinessStatus.INSUFFICIENT_DATA &&
            plan.stopLoss != null &&
            plan.tp1 != null

        if (!canEnter) return null
        val ref = plan.entryMid ?: prefix.last().close
        val sl = plan.stopLoss
        val tp1 = plan.tp1
        val tp2 = plan.tp2 ?: tp1
        return ReplaySignal(
            direction = if (dir == TechnicalDirection.LONG) SignalDirection.LONG else SignalDirection.SHORT,
            slDist = abs(ref - sl),
            tp1Dist = abs(tp1 - ref),
            tp2Dist = abs(tp2 - ref),
            regimeKey = report.trendRegime.name
        )
    }

    private fun buildRealPrefixContract(
        prefix: List<Candle>,
        interval: String,
        intervalSec: Long,
        barTimeSec: Long
    ): DataContract {
        var missingBars = 0
        var monotonicOk = true
        var nanOrInf = 0
        var negVol = 0
        var zeroVol = 0
        for (idx in prefix.indices) {
            val c = prefix[idx]
            if (!c.open.isFinite() || !c.high.isFinite() || !c.low.isFinite() || !c.close.isFinite() || !c.volume.isFinite()) {
                nanOrInf++
            }
            if (c.volume < 0.0) negVol++
            if (c.volume <= 0.0) zeroVol++
            if (idx > 0) {
                val diff = c.timeSec - prefix[idx - 1].timeSec
                if (diff <= 0L) monotonicOk = false
                else if (intervalSec > 0L && diff > intervalSec * 1.5) {
                    missingBars += ((diff / intervalSec) - 1L).toInt().coerceAtLeast(1)
                }
            }
        }
        val volumeOk = prefix.isNotEmpty() && zeroVol.toDouble() / prefix.size < 0.25 && negVol == 0
        val gapPenalty = (missingBars * 0.04).coerceAtMost(0.45)
        val integrity = (1.0 - gapPenalty - (if (!monotonicOk) 0.35 else 0.0) - (if (!volumeOk) 0.20 else 0.0) - (if (nanOrInf > 0) 0.50 else 0.0))
            .coerceIn(0.0, 1.0)
        return DataContract(
            source = "HISTORICAL_REPLAY",
            interval = interval,
            rawBars = prefix.size,
            closedBarsCount = prefix.size,
            droppedFormingBar = false,
            missingBars = missingBars,
            monotonicOk = monotonicOk,
            integrityScore = integrity,
            fetchedAtMs = barTimeSec * 1000L,
            staleDataWarning = false,
            dailyBoundaryOk = true,
            volumeOk = volumeOk,
            insufficientData = prefix.size < 30,
            nanOrInfCount = nanOrInf,
            negativeVolumeCount = negVol
        )
    }

    private fun aggregateClosedBars(bars: List<Candle>, groupSize: Int): List<Candle> {
        if (bars.size < groupSize || groupSize <= 1) return emptyList()
        val usable = (bars.size / groupSize) * groupSize
        val startOffset = bars.size - usable
        val out = mutableListOf<Candle>()
        var idx = startOffset
        while (idx + groupSize <= bars.size) {
            val slice = bars.subList(idx, idx + groupSize)
            out.add(
                Candle(
                    timeSec = slice.last().timeSec,
                    open = slice.first().open,
                    high = slice.maxOf { it.high },
                    low = slice.minOf { it.low },
                    close = slice.last().close,
                    volume = slice.sumOf { it.volume }
                )
            )
            idx += groupSize
        }
        return out
    }

    private fun intervalToSecondsSafe(interval: String): Long = when (interval.lowercase()) {
        "15m" -> 900L
        "1h" -> 3_600L
        "4h" -> 14_400L
        "1d" -> 86_400L
        "1w" -> 604_800L
        else -> 14_400L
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

    private fun computeProfitFactor(trades: List<BacktestTrade>): Double {
        if (trades.isEmpty()) return Double.NaN
        val gw = trades.filter { it.returnPct > 0.0 }.sumOf { it.returnPct }
        val gl = abs(trades.filter { it.returnPct <= 0.0 }.sumOf { it.returnPct })
        return if (gl > 1e-9) (gw / gl).coerceAtMost(99.0) else Double.NaN
    }

    private fun computeNetReturnPct(trades: List<BacktestTrade>): Double {
        var equity = 100.0
        for (t in trades) equity *= (1.0 + t.returnPct / 100.0)
        return equity - 100.0
    }

    private fun segment(key: String, list: List<BacktestTrade>): SegmentPerformance {
        if (list.isEmpty()) return SegmentPerformance(key, 0, 0, 0.0, Double.NaN, Double.NaN)
        val wins = list.count { it.returnPct > 0.0 }
        return SegmentPerformance(
            segmentKey = key,
            trades = list.size,
            wins = wins,
            winRatePct = (wins.toDouble() / list.size) * 100.0,
            profitFactor = computeProfitFactor(list),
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
        folds: List<BacktestFoldSummary> = emptyList(),
        engineMode: String = MODE_LIVE_TRI_BRAIN,
        engineScopeFa: String = "هم‌موتور کامل سه‌مغز زنده (Technical + Genesis + Historical + Consensus)",
        missingContextFa: String = "",
        validationStatus: ValidationGateStatus = ValidationGateStatus.INSUFFICIENT_VALIDATION,
        datasetVersion: String = "UNVERSIONED",
        datasetSha256: String = "",
        feeSlippagePctPerTrade: Double = 0.0,
        purgedSplitVerified: Boolean = true
    ) = FullBacktestReport(
        totalTrades = 0,
        wins = 0,
        losses = 0,
        winRatePct = 0.0,
        profitFactor = Double.NaN,
        expectancyPct = Double.NaN,
        netReturnPct = 0.0,
        grossReturnPct = 0.0,
        feeSlippageCostPct = 0.0,
        maxDrawdownPct = 0.0,
        sharpeRatio = 0.0,
        sortinoRatio = 0.0,
        avgRMultiple = 0.0,
        avgMaePct = 0.0,
        avgMfePct = 0.0,
        longStats = SegmentPerformance("LONG", 0, 0, 0.0, Double.NaN, Double.NaN),
        shortStats = SegmentPerformance("SHORT", 0, 0, 0.0, Double.NaN, Double.NaN),
        regimeStats = emptyMap(),
        timeframe = tf,
        trainBars = trainBars,
        purgeBars = purge,
        testBars = testBars,
        walkForwardFolds = foldCount,
        oosProfitFactor = Double.NaN,
        oosTrades = 0,
        validationStatus = validationStatus,
        insufficientReasonFa = reason,
        trades = emptyList(),
        folds = folds,
        engineMode = engineMode,
        engineScopeFa = engineScopeFa,
        missingContextFa = missingContextFa,
        datasetVersion = datasetVersion,
        datasetSha256 = datasetSha256,
        feeSlippagePctPerTrade = feeSlippagePctPerTrade,
        longResolvedTrades = 0,
        shortResolvedTrades = 0,
        purgedSplitVerified = purgedSplitVerified
    )
}

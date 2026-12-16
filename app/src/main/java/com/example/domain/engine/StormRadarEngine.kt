package com.example.domain.engine

import com.example.data.network.MarketDataRepository
import com.example.domain.model.DataContract
import com.example.domain.model.GenesisApprovalStatus
import com.example.domain.model.GenesisCandidateAudit
import com.example.domain.model.HistoricalModelState
import com.example.domain.model.MarketTicker
import com.example.domain.model.MarketTrendPulse
import com.example.domain.model.NewsSnapshot
import com.example.domain.model.OpportunityLifecycle
import com.example.domain.model.RadarBucket
import com.example.domain.model.RadarCandidate
import com.example.domain.model.RadarModelState
import com.example.domain.model.SignalDirection
import com.example.domain.model.TimeframeAlignment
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

        /**
         * Pure, deterministic Early-Move Radar candidate evaluator (V7.5 Institutional Precision).
         * Shared by live scanning AND walk-forward historical benchmarking so zero divergence exists.
         */
        fun evaluateCandidate(
            ticker: MarketTicker,
            closed: List<com.example.domain.model.Candle>,
            btcClosed: List<com.example.domain.model.Candle>?,
            radarModel: RadarModelState,
            histModel: HistoricalModelState,
            interval: String,
            source: String,
            marketTrend: MarketTrendPulse? = null,
            btcTrend: Double = 0.0,
            btcRet6Pct: Double = 0.0,
            precomputedTech: com.example.domain.model.TechnicalBrainResult? = null,
            precomputedHist: com.example.domain.model.HistoricalBrainResult? = null,
            mtfAlignments: List<TimeframeAlignment>? = null,
            dailyClosedBars: List<com.example.domain.model.Candle>? = null
        ): RadarCandidate? {
            if (closed.size < 45) return null
            val tech = precomputedTech ?: TechnicalBrainEngine.analyze(closed)
            val hist = precomputedHist ?: HistoricalBrainEngine.evaluate(closed, histModel, btcClosed)
            val rScore = RadarLearningEngine.scoreLatest(closed, radarModel, btcTrend)

            val price = closed.last().close.coerceAtLeast(1e-9)
            val atr = tech.atr14.coerceAtLeast(price * 0.002)

            val coinRet6Pct = if (closed.size >= 7) {
                val b6 = closed[closed.size - 7].close.coerceAtLeast(1e-9)
                ((price - b6) / b6) * 100.0
            } else 0.0
            val rsVsBtcPct = coinRet6Pct - btcRet6Pct

            val ret3AbsPct = if (closed.size >= 4) {
                val b3 = closed[closed.size - 4].close.coerceAtLeast(1e-9)
                abs(((price - b3) / b3) * 100.0)
            } else 0.0
            val parabolicChase = ret3AbsPct >= 14.0

            // 12-Bar True Base Breakout / Breakdown detection (VCP / Wyckoff early move)
            val prior12 = closed.subList(closed.size - 13, closed.size - 1)
            val prior12High = prior12.maxOf { it.high }
            val prior12Low = prior12.minOf { it.low }
            val bullBreakout = !parabolicChase && price > prior12High && tech.rvol >= 1.15
            val bearBreakdown = !parabolicChase && price < prior12Low && tech.rvol >= 1.15

            // Determine primary direction from aligned Radar Learner + Technical/Historical structure
            val pumpDominant = when {
                tech.direction == SignalDirection.LONG && hist.direction == SignalDirection.LONG -> true
                tech.direction == SignalDirection.SHORT && hist.direction == SignalDirection.SHORT -> false
                else -> rScore.pumpScore0To100 >= rScore.dumpScore0To100
            }
            val rawDir = if (pumpDominant) SignalDirection.LONG else SignalDirection.SHORT
            val isLong = rawDir == SignalDirection.LONG
            val isBaseBreakout = (isLong && bullBreakout) || (!isLong && bearBreakdown)

            // Volatility Contraction Ratio (VCR = ATR5 / ATR20) for true VCP early coiling
            val atr5Last = IndicatorMath.atr(closed, 5).lastOrNull() ?: atr
            val atr20Last = IndicatorMath.atr(closed, 20).lastOrNull()?.coerceAtLeast(1e-9) ?: atr
            val vcr = atr5Last / atr20Last
            val tightVcpCoil = vcr < 0.82

            val kumoAlignedBreakout = (isLong && tech.ichimoku.kumoBreakoutFa.contains("بالا")) ||
                (!isLong && tech.ichimoku.kumoBreakoutFa.contains("پایین"))
            val bosConfirmed = tech.priceAction.bosBodyConfirmed
            val isFreshIgnition = !parabolicChase && (
                bosConfirmed || isBaseBreakout || kumoAlignedBreakout || tech.squeezeRelease ||
                    (tightVcpCoil && tech.rvol >= 1.15)
                )

            // Institutional Anti-Trap Shield (eliminates choppy, Chikou-blocked, counter-SuperTrend, mid-range, & rejection-bar traps)
            val signedEma20DistAtr = if (isLong) (price - tech.ema20) / atr else (tech.ema20 - price) / atr
            val signedKijunDistAtr = if (isLong) tech.ichimoku.kijunDistAtr else -tech.ichimoku.kijunDistAtr
            val signedRet3Atr = if (isLong) tech.ret3Atr else -tech.ret3Atr
            val dirRsi = if (isLong) tech.rsi14 else 100.0 - tech.rsi14
            val dirClosePos = if (isLong) tech.lastBarClosePos else 1.0 - tech.lastBarClosePos
            val distToBoundaryAtr = if (isLong) (tech.resistance - price) / atr else (price - tech.support) / atr

            val outsideKumoOk = tech.ichimoku.priceVsCloud != "INSIDE" || kumoAlignedBreakout
            val chikouOk = tech.ichimoku.chikouOpenSpace
            val tkAlignedOk = if (isLong) tech.ichimoku.tenkan > tech.ichimoku.kijun else tech.ichimoku.tenkan < tech.ichimoku.kijun
            val cmfAlignedOk = (if (isLong) tech.cmf20 >= -0.05 else tech.cmf20 <= 0.05) || bosConfirmed || isBaseBreakout
            val stAlignedOk = if (isLong) tech.supertrendDir > 0 else tech.supertrendDir < 0
            val ppoAlignedOk = if (isLong) (tech.ppoLine > 0.0 && tech.ppoHist >= -0.18) else (tech.ppoLine < 0.0 && tech.ppoHist <= 0.18)
            val analogOk = tech.analog.matchedCount < 5 ||
                (if (isLong) tech.analog.bullishWinRatePct >= 35 else tech.analog.bullishWinRatePct <= 65)
            val adxOk = tech.adx14 >= 20.0 && (tech.adx14 <= 36.0 || tech.priceAction.efficiencyRatio >= 0.62)
            val erOk = tech.priceAction.efficiencyRatio >= 0.32
            val chopOk = tech.priceAction.choppinessIndex <= 49.0
            val momentumThrustOk = signedRet3Atr >= 0.25 && dirRsi >= 53.0 && signedEma20DistAtr >= 0.55
            val kijunOk = signedKijunDistAtr >= 0.40
            val triggerCandleOk = dirClosePos >= 0.45
            val frontierEdgeOk = distToBoundaryAtr <= 0.70 || isBaseBreakout || kumoAlignedBreakout
            val notClimaxOk = !parabolicChase && (signedEma20DistAtr <= 2.45 || tech.priceAction.efficiencyRatio >= 0.60)
            val opposingFakeout = (isLong && tech.priceAction.fakeoutWarningFa.contains("صعودی")) ||
                (!isLong && tech.priceAction.fakeoutWarningFa.contains("نزولی"))

            val eliteRadarShieldOk = outsideKumoOk && chikouOk && tkAlignedOk &&
                cmfAlignedOk && stAlignedOk && ppoAlignedOk && analogOk && adxOk &&
                erOk && chopOk && momentumThrustOk && kijunOk &&
                triggerCandleOk && frontierEdgeOk && notClimaxOk && !opposingFakeout

            val validHtf = mtfAlignments?.filter { it.available && it.timeframe != interval } ?: emptyList()
            val strongHtfConflict = validHtf.any {
                it.direction != SignalDirection.NEUTRAL && it.direction != rawDir && it.adx >= 22.0 && it.trendStrength >= 0.45
            }
            val structureAgrees = eliteRadarShieldOk && !strongHtfConflict && if (isLong) {
                tech.direction == SignalDirection.LONG && hist.direction == SignalDirection.LONG &&
                    tech.score0To10 >= 5.65 && hist.netEdge >= 0.04
            } else {
                tech.direction == SignalDirection.SHORT && hist.direction == SignalDirection.SHORT &&
                    tech.score0To10 <= 4.35 && hist.netEdge <= -0.04
            }

            val finalDir = if (structureAgrees) rawDir else SignalDirection.NEUTRAL
            val bestProb = if (isLong) rScore.pumpScore0To100 else rScore.dumpScore0To100
            val rsBonus = when {
                isLong && rsVsBtcPct >= 1.8 && !parabolicChase -> 3.5
                !isLong && rsVsBtcPct <= -1.8 && !parabolicChase -> 3.5
                else -> 0.0
            }
            val breakoutBonus = if ((isBaseBreakout || bosConfirmed) && structureAgrees) 5.5 else 0.0
            val vcpCoilBonus = if (tightVcpCoil && isFreshIgnition && structureAgrees) 3.0 else 0.0
            val ichiPaBonus = (if (kumoAlignedBreakout && structureAgrees) 3.5 else 0.0) +
                (if (tech.priceAction.patternDirection == rawDir && abs(tech.priceAction.patternStrength) >= 0.65 && structureAgrees) 3.0 else 0.0)
            val marketWindBonus = if (finalDir != SignalDirection.NEUTRAL && marketTrend != null && finalDir == marketTrend.direction) 2.0 else 0.0
            val chasePenalty = if (!notClimaxOk) 10.0 else 0.0

            val rawUnified = IndicatorMath.clamp(
                bestProb * 0.38 +
                    (if (isLong) tech.score0To100 else 100.0 - tech.score0To100) * 0.38 +
                    (if (isLong) hist.score0To100 else 100.0 - hist.score0To100) * 0.24 +
                    rsBonus + breakoutBonus + vcpCoilBonus + ichiPaBonus + marketWindBonus - chasePenalty,
                5.0, 98.0
            )
            // Honest conflict discount: unshielded or contradictory WATCH items never outscore aligned hunts
            val unifiedScore = if (structureAgrees) rawUnified else minOf(52.0, rawUnified * 0.72)

            val pThr = (radarModel.metrics.pumpThreshold * 100.0).coerceIn(55.0, 68.0)
            val dThr = (radarModel.metrics.dumpThreshold * 100.0).coerceIn(54.0, 68.0)
            val tier = classifyMarketTier(ticker.symbol, ticker.quoteVolume24h)
            val riskOffGuardOk = (marketTrend == null) || marketTrend.score0To100 > 38.0 || rsVsBtcPct >= 1.5

            val bucket = when {
                finalDir == SignalDirection.LONG &&
                    (isFreshIgnition || rScore.pumpScore0To100 >= pThr) &&
                    riskOffGuardOk ->
                    RadarBucket.EARLY_IGNITION
                finalDir == SignalDirection.LONG && unifiedScore >= 64.0 ->
                    RadarBucket.PRE_PUMP
                finalDir == SignalDirection.LONG && (tech.squeezeOn || tightVcpCoil) ->
                    RadarBucket.PRE_PUMP_BUILDING
                finalDir == SignalDirection.SHORT &&
                    (isFreshIgnition || rScore.dumpScore0To100 >= dThr) ->
                    RadarBucket.ACTIVE_DUMP
                finalDir == SignalDirection.SHORT && unifiedScore >= 64.0 ->
                    RadarBucket.PRE_DUMP
                else -> RadarBucket.WATCH
            }

            val huntGrade = when {
                finalDir != SignalDirection.NEUTRAL &&
                    (bucket == RadarBucket.EARLY_IGNITION || bucket == RadarBucket.ACTIVE_DUMP) &&
                    dirClosePos >= 0.50 &&
                    unifiedScore >= 68.0 -> "S"
                finalDir != SignalDirection.NEUTRAL &&
                    bucket != RadarBucket.WATCH &&
                    unifiedScore >= 62.0 -> "A"
                finalDir != SignalDirection.NEUTRAL && unifiedScore >= 55.0 -> "B"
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
                if (!notClimaxOk) append("هشدار کشیدگی سریع | ")
                else if (bosConfirmed) append("شکست ساختاری بدنه BOS | ")
                else if (kumoAlignedBreakout) append("شکست ابر کومو | ")
                else if (isBaseBreakout) append(if (isLong) "شکست سقف ۱۲ کندل | " else "شکست کف ۱۲ کندل | ")
                else if (tech.squeezeRelease) append("رهاسازی اسکوئیز | ")
                else if (tightVcpCoil) append("فشردگی VCP | ")
                else if (tech.squeezeOn) append("فشردگی فعال | ")
                if (tech.priceAction.patternDirection == rawDir && abs(tech.priceAction.patternStrength) >= 0.65) {
                    append("${tech.priceAction.patternNameFa} | ")
                }
                if (abs(rsVsBtcPct) >= 1.5) append("RS=${"%+.1f".format(rsVsBtcPct)}% | ")
                append("RVOL ${"%.1f".format(tech.rvol)}x | ")
                append("تکنیکال ${"%.1f".format(tech.score0To10)}/10 | ")
                when {
                    !outsideKumoOk -> append("داخل ابر کومو")
                    !chikouOk -> append("چیکو مسدود")
                    !erOk -> append("ER پایین")
                    !triggerCandleOk -> append("کندل ماشه ضعیف")
                    !frontierEdgeOk -> append("میانه رنج")
                    strongHtfConflict -> append("تضاد تایم‌فریم بالاتر (HTF)")
                    !structureAgrees -> append("عدم هم‌راستایی ساختار")
                    else -> append(tech.bosChochFa)
                }
            }

            // Mandatory Genesis 64 Candidate Audit before final CONFIRMED lifecycle assignment
            val genesisAudit = evaluateGenesisAudit(
                closed = closed,
                tech = tech,
                interval = interval,
                source = source,
                candidateDir = finalDir,
                btcClosed = btcClosed,
                ticker = ticker,
                mtfAlignments = mtfAlignments,
                dailyClosedBars = dailyClosedBars
            )

            val lifecycle = when {
                closed.size < 45 -> OpportunityLifecycle.INSUFFICIENT_EVIDENCE
                opposingFakeout || !triggerCandleOk -> OpportunityLifecycle.FAILED
                parabolicChase || !notClimaxOk -> OpportunityLifecycle.LATE
                finalDir != SignalDirection.NEUTRAL && genesisAudit.approvalStatus == GenesisApprovalStatus.REJECTED ->
                    OpportunityLifecycle.FAILED
                structureAgrees && isFreshIgnition && genesisAudit.approvalStatus != GenesisApprovalStatus.REJECTED ->
                    OpportunityLifecycle.EARLY
                structureAgrees && genesisAudit.approvalStatus == GenesisApprovalStatus.APPROVED ->
                    OpportunityLifecycle.CONFIRMED
                else -> OpportunityLifecycle.INSUFFICIENT_EVIDENCE
            }

            return RadarCandidate(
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
                source = source,
                featuresCsv = rScore.featuresCsv,
                marketTier = tier,
                rsVsBtcPct = rsVsBtcPct,
                targetPct = targetPct,
                stopPct = stopPct,
                techScore10 = tech.score0To10,
                histScore10 = hist.score0To10,
                huntGrade = huntGrade,
                isBaseBreakout = isBaseBreakout || bosConfirmed,
                lifecycle = lifecycle,
                genesisAudit = genesisAudit
            )
        }

        /**
         * Independent Genesis 64 candidate evaluation. Evaluates quality & directional evidence cleanly
         * without altering candidate membership or ranking.
         */
        fun evaluateGenesisAudit(
            closed: List<com.example.domain.model.Candle>,
            tech: com.example.domain.model.TechnicalBrainResult,
            interval: String,
            source: String,
            candidateDir: SignalDirection,
            btcClosed: List<com.example.domain.model.Candle>?,
            ticker: MarketTicker,
            mtfAlignments: List<TimeframeAlignment>? = null,
            dailyClosedBars: List<com.example.domain.model.Candle>? = null
        ): GenesisCandidateAudit {
            val nowMs = System.currentTimeMillis()
            if (closed.size < 30) {
                return GenesisCandidateAudit(
                    evidenceScore0To100 = 0.0,
                    approvalStatus = GenesisApprovalStatus.UNKNOWN,
                    positiveEvidenceFa = emptyList(),
                    negativeEvidenceFa = emptyList(),
                    missingEvidenceFa = listOf("تعداد کندل بسته (${closed.size}) برای ممیزی جنسیس کافی نیست"),
                    qualityScore0To10 = 0.0,
                    evaluatedAtMs = nowMs,
                    reasonCodes = listOf("INSUFFICIENT_CLOSED_BARS")
                )
            }
            val contract = DataContract(
                source = source,
                interval = interval,
                rawBars = closed.size,
                closedBarsCount = closed.size,
                droppedFormingBar = false,
                missingBars = 0,
                monotonicOk = true,
                integrityScore = if (closed.size >= 90) 0.94 else 0.78,
                fetchedAtMs = nowMs,
                crossExchangeSpreadPct = ticker.crossExchangeSpreadPct
            )
            val mtfUsed = if (!mtfAlignments.isNullOrEmpty()) {
                mtfAlignments
            } else {
                listOf(
                    TimeframeAlignment(interval, tech.direction, (tech.adx14 / 40.0).coerceIn(0.0, 1.0), tech.bosChochFa, tech.rsi14, tech.adx14, true)
                )
            }
            val emptyNews = NewsSnapshot(emptyList(), 50, "خنثی", 0.0, false, "NONE", nowMs)
            val genesis = Genesis64Engine.evaluate(
                closedBars = closed,
                tech = tech,
                contract = contract,
                mtfAlignments = mtfUsed,
                news = emptyNews,
                btcBars = btcClosed,
                dailyClosedBars = dailyClosedBars
            )

            val positives = genesis.domains.filter { !it.isQualityDomain && it.stance == candidateDir && candidateDir != SignalDirection.NEUTRAL }
                .map { "${it.nameFa}: ${"%.1f".format(it.directionalAvg)}/10" }
                .take(3)
            val negatives = mutableListOf<String>()
            negatives.addAll(genesis.riskVetoReasonsFa)
            if (ticker.priceDiscrepancyFlag) {
                negatives.add("اختلاف قیمت بین‌صرافی (${"%.2f".format(ticker.crossExchangeSpreadPct ?: 0.0)}%)")
            }
            val missing = mutableListOf<String>()
            if (mtfAlignments.isNullOrEmpty() || mtfAlignments.count { it.available } < 2) {
                missing.add("اخبار و MTF کامل در اسکن سریع محدود است (توصیه: تحلیل کامل)")
            } else {
                missing.add("داده خبر زنده در اسکن سریع لحاظ نشده است")
            }
            if (genesis.previousDaySummary?.available != true) {
                missing.add("کندل روزانه کامل برای روز قبل ضمیمه نیست")
            }

            val reasonCodes = mutableListOf<String>()
            if (genesis.qualityGateScore0To10 < 4.8) reasonCodes.add("QUALITY_GATE_LOW")
            if (candidateDir != SignalDirection.NEUTRAL && genesis.direction != SignalDirection.NEUTRAL && genesis.direction != candidateDir) {
                reasonCodes.add("DIRECTION_MISMATCH")
                negatives.add("تضاد جهت جنسیس (${genesis.direction.name}) با کاندیدا (${candidateDir.name})")
            }
            if (ticker.priceDiscrepancyFlag) reasonCodes.add("CROSS_EXCHANGE_DISCREPANCY")

            val status = when {
                candidateDir == SignalDirection.NEUTRAL -> GenesisApprovalStatus.UNKNOWN
                reasonCodes.isNotEmpty() || negatives.isNotEmpty() -> GenesisApprovalStatus.REJECTED
                genesis.direction == candidateDir && genesis.qualityGateScore0To10 >= 5.5 -> GenesisApprovalStatus.APPROVED
                else -> GenesisApprovalStatus.UNKNOWN
            }
            if (reasonCodes.isEmpty() && status == GenesisApprovalStatus.APPROVED) {
                reasonCodes.add("GENESIS_QUALITY_VERIFIED")
            }

            return GenesisCandidateAudit(
                evidenceScore0To100 = genesis.directionalScore0To100,
                approvalStatus = status,
                positiveEvidenceFa = positives,
                negativeEvidenceFa = negatives.distinct(),
                missingEvidenceFa = missing,
                qualityScore0To10 = genesis.qualityGateScore0To10,
                evaluatedAtMs = nowMs,
                reasonCodes = reasonCodes
            )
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

        val htfInterval = when (interval.lowercase()) {
            "15m" -> "1h"
            "1h" -> "4h"
            "4h" -> "1d"
            "1d" -> "1w"
            else -> "1w"
        }

        val semaphore = Semaphore(8)
        val candidates = targets.map { ticker ->
            async {
                semaphore.withPermit {
                    runCatching {
                        val batch = if (ticker.symbol == "BTCUSDT" && btcBatch != null) btcBatch
                        else marketRepo.fetchCandles(ticker.symbol, interval, 120)
                        val htfBatch = if (htfInterval != interval) {
                            runCatching { marketRepo.fetchCandles(ticker.symbol, htfInterval, 120) }.getOrNull()
                        } else null
                        val dailyBatch = when {
                            interval == "1d" -> batch
                            htfInterval == "1d" -> htfBatch
                            else -> runCatching { marketRepo.fetchCandles(ticker.symbol, "1d", 60) }.getOrNull()
                        }
                        val techLocal = if (batch.closedBars.size >= 45) TechnicalBrainEngine.analyze(batch.closedBars) else null
                        val mtfList = buildList {
                            if (techLocal != null) {
                                add(
                                    TimeframeAlignment(
                                        interval,
                                        techLocal.direction,
                                        (techLocal.adx14 / 40.0).coerceIn(0.0, 1.0),
                                        techLocal.bosChochFa,
                                        techLocal.rsi14,
                                        techLocal.adx14,
                                        true
                                    )
                                )
                            }
                            if (htfBatch != null && htfBatch.closedBars.size >= 35) {
                                add(TechnicalBrainEngine.evaluateTimeframe(htfInterval, htfBatch.closedBars))
                            }
                            if (dailyBatch != null && dailyBatch !== htfBatch && dailyBatch !== batch && dailyBatch.closedBars.size >= 35) {
                                add(TechnicalBrainEngine.evaluateTimeframe("1d", dailyBatch.closedBars))
                            }
                        }
                        evaluateCandidate(
                            ticker = ticker,
                            closed = batch.closedBars,
                            btcClosed = btcClosed,
                            radarModel = radarModel,
                            histModel = histModel,
                            interval = interval,
                            source = batch.source,
                            marketTrend = marketTrend,
                            btcTrend = btcTrend,
                            btcRet6Pct = btcRet6Pct,
                            precomputedTech = techLocal,
                            mtfAlignments = mtfList,
                            dailyClosedBars = dailyBatch?.closedBars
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

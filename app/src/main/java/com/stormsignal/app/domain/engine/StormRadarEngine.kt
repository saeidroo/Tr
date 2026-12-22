package com.stormsignal.app.domain.engine

import com.stormsignal.app.data.network.MarketDataRepository
import com.stormsignal.app.data.network.MarketDataRepository.Companion.runCatchingCancellable
import com.stormsignal.app.domain.model.DataContract
import com.stormsignal.app.domain.model.GenesisApprovalStatus
import com.stormsignal.app.domain.model.GenesisCandidateAudit
import com.stormsignal.app.domain.model.HistoricalModelState
import com.stormsignal.app.domain.model.MarketTicker
import com.stormsignal.app.domain.model.MarketTrendPulse
import com.stormsignal.app.domain.model.NewsSnapshot
import com.stormsignal.app.domain.model.OpportunityLifecycle
import com.stormsignal.app.domain.model.RadarBucket
import com.stormsignal.app.domain.model.RadarCandidate
import com.stormsignal.app.domain.model.RadarFactorBreakdown
import com.stormsignal.app.domain.model.RadarModelState
import com.stormsignal.app.domain.model.SignalDirection
import com.stormsignal.app.domain.model.TimeframeAlignment
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.ln

/**
 * Whole-Market Early-Move Radar & Opportunity Scanner (NO AutoPilot!).
 *
 * V8.0 Upgrades:
 * - Removes the fixed 48-coin deep-scan cap; scans the entire eligible market in fair batches.
 * - Preserves newly-active & lower-volume (MICRO) opportunities with dedicated liquidity risk controls.
 * - Reports exact deep-analyzed, skipped/failed, and total market ticker counts.
 * - Evaluates the full 5-timeframe stack: 15m, 1h, 4h, 1d, 1w with true HTF hierarchy filtering.
 */
class StormRadarEngine(
    private val marketRepo: MarketDataRepository
) {

    data class FailedRadarSymbol(
        val symbol: String,
        val stage: String, // PRIMARY_FETCH | INSUFFICIENT_BARS | EVALUATE
        val reason: String,
        val exchangeErrors: Map<String, String> = emptyMap()
    )

    companion object {
        val SUPPORTED_TIMEFRAMES = listOf("15m", "1h", "4h", "1d", "1w")

        private val TIMEFRAME_RANK = mapOf(
            "15m" to 1,
            "1h" to 2,
            "4h" to 3,
            "1d" to 4,
            "1w" to 5
        )

        private const val STANDARD_MIN_QUOTE_VOL = 300_000.0
        private const val MICRO_MIN_QUOTE_VOL = 100_000.0
        const val UNVALIDATED_RADAR_MAX_WEIGHT = 0.10
        const val VALIDATED_RADAR_WEIGHT = 0.38

        val MAJOR_COINS = setOf(
            "BTCUSDT", "ETHUSDT", "SOLUSDT", "BNBUSDT", "XRPUSDT", "ADAUSDT",
            "DOGEUSDT", "TRXUSDT", "TONUSDT", "AVAXUSDT", "LINKUSDT", "LTCUSDT"
        )

        val STABLE_OR_PEGGED = setOf(
            "USDCUSDT", "FDUSDUSDT", "TUSDUSDT", "BUSDUSDT", "DAIUSDT",
            "USDPUSDT", "EURUSDT", "EURIUSDT", "USD1USDT", "XUSDUSDT",
            "WBTCUSDT", "WBETHUSDT"
        )

        fun normalizeInterval(interval: String): String {
            val normalized = interval.lowercase()
            return if (normalized in SUPPORTED_TIMEFRAMES) normalized else "4h"
        }

        private fun isFreshLowCapCandidate(t: MarketTicker): Boolean {
            if (t.quoteVolume24h !in MICRO_MIN_QUOTE_VOL..<STANDARD_MIN_QUOTE_VOL) return false
            val absChg = abs(t.change24hPct)
            val rangePct = ((t.high24h - t.low24h).coerceAtLeast(0.0) / t.price.coerceAtLeast(1e-9)) * 100.0
            // تازه فعال شده: تحرک واقعی دارد اما هنوز در فاز پامپ/دامپ افراطی و غیرقابل کنترل نیست
            return absChg in 1.5..22.0 && rangePct in 2.0..28.0
        }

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
            val liqScore = ln((t.quoteVolume24h / MICRO_MIN_QUOTE_VOL).coerceAtLeast(1.0)) * 2.5
            val nonMajorBoost = if (t.quoteVolume24h in MICRO_MIN_QUOTE_VOL..150_000_000.0 && t.symbol !in MAJOR_COINS) 13.0 else 0.0
            val freshMicroBonus = if (isFreshLowCapCandidate(t)) 8.0 else 0.0
            return freshMoveScore + coilTightnessBonus + coilPosBonus + liqScore + nonMajorBoost + freshMicroBonus
        }

        /**
         * انتخاب عادلانه هدف‌های کل بازار بدون محدودیت ثابت ۴۸ ارز.
         * - اگر maxTargets برابر null یا <= 0 باشد، کل فهرست واجد شرایط برگردانده می‌شود.
         * - در صورت ارسال maxTargets، پوشش دوره‌ای (Round-Robin) روی کل فهرست انجام می‌شود.
         */
        fun selectMarketTargets(
            allTickers: List<MarketTicker>,
            excludeMajors: Boolean,
            batchCursor: Int,
            maxTargets: Int? = null
        ): List<MarketTicker> {
            val basePool = allTickers.filter { t ->
                val volEligible = t.quoteVolume24h >= STANDARD_MIN_QUOTE_VOL || isFreshLowCapCandidate(t)
                val normalizedSym = t.symbol.uppercase().replace(" ", "").replace("_", "").replace("-", "").replace("/", "")
                normalizedSym.endsWith("USDT") &&
                    normalizedSym !in STABLE_OR_PEGGED &&
                    !StormRegistries.isLeveragedSymbol(t.symbol) &&
                    !StormRegistries.isLeveragedBase(t.baseAsset) &&
                    t.price > 0.0 &&
                    volEligible &&
                    (!excludeMajors || normalizedSym !in MAJOR_COINS)
            }.distinctBy { it.symbol }
            if (basePool.isEmpty()) return emptyList()

            val ranked = basePool.sortedByDescending { preScreenScore(it) }

            // حالت پوشش کامل بازار (بدون سقف ثابت ۴۸ ارز)
            if (maxTargets == null || maxTargets <= 0 || ranked.size <= maxTargets) {
                return ranked
            }

            // حالت دسته‌ای با پوشش عادلانه کل فهرست (چرخش روی همه ارزها، نه فقط یک‌سوم پایانی)
            val startIdx = ((batchCursor * maxTargets) % ranked.size).coerceAtLeast(0)
            val selected = ArrayList<MarketTicker>(maxTargets)
            for (k in 0 until maxTargets) {
                selected.add(ranked[(startIdx + k) % ranked.size])
            }
            return selected
        }

        fun classifyMarketTier(symbol: String, quoteVolume24h: Double): String = when {
            symbol in MAJOR_COINS || quoteVolume24h >= 250_000_000.0 -> "MAJOR"
            quoteVolume24h >= 25_000_000.0 -> "MID"
            quoteVolume24h >= 2_000_000.0 -> "SMALL"
            else -> "MICRO"
        }

        /**
         * Pure, deterministic Early-Move Radar candidate evaluator.
         * Shared by live scanning AND walk-forward historical benchmarking so zero divergence exists.
         */
        fun evaluateCandidate(
            ticker: MarketTicker,
            closed: List<com.stormsignal.app.domain.model.Candle>,
            btcClosed: List<com.stormsignal.app.domain.model.Candle>?,
            radarModel: RadarModelState,
            histModel: HistoricalModelState,
            interval: String,
            source: String,
            marketTrend: MarketTrendPulse? = null,
            btcTrend: Double = Double.NaN,
            btcRet6Pct: Double = Double.NaN,
            precomputedTech: com.stormsignal.app.domain.model.TechnicalBrainResult? = null,
            precomputedHist: com.stormsignal.app.domain.model.HistoricalBrainResult? = null,
            mtfAlignments: List<TimeframeAlignment>? = null,
            dailyClosedBars: List<com.stormsignal.app.domain.model.Candle>? = null,
            realContract: DataContract? = null
        ): RadarCandidate? {
            if (closed.size < 45) return null
            val normInterval = normalizeInterval(interval)
            val tech = precomputedTech ?: TechnicalBrainEngine.analyze(closed)
            val hist = precomputedHist ?: HistoricalBrainEngine.evaluate(closed, histModel, btcClosed, interval = normInterval)
            val rScore = RadarLearningEngine.scoreLatest(closed, radarModel, btcTrend)

            val price = closed.last().close.coerceAtLeast(1e-9)
            val atrValid = tech.atrValid && tech.atr14.isFinite() && tech.atr14 > 0.0
            val atr = if (atrValid) tech.atr14 else Double.NaN
            val tier = classifyMarketTier(ticker.symbol, ticker.quoteVolume24h)
            val isLowLiquidity = ticker.quoteVolume24h < STANDARD_MIN_QUOTE_VOL
            val isMicroTier = tier == "MICRO"

            val coinRet6Pct = if (closed.size >= 7) {
                val b6 = closed[closed.size - 7].close.coerceAtLeast(1e-9)
                ((price - b6) / b6) * 100.0
            } else 0.0
            val rsVsBtcPct = if (btcRet6Pct.isFinite()) coinRet6Pct - btcRet6Pct else Double.NaN

            val ret3AbsPct = if (closed.size >= 4) {
                val b3 = closed[closed.size - 4].close.coerceAtLeast(1e-9)
                abs(((price - b3) / b3) * 100.0)
            } else 0.0
            // کنترل ریسک سخت‌گیرانه‌تر برای ارزهای کم‌حجم در برابر اسپایک‌های ناگهانی
            val parabolicChase = ret3AbsPct >= if (isLowLiquidity) 11.0 else 14.0

            // 12-Bar True Base Breakout / Breakdown detection (VCP / Wyckoff early move)
            val minBreakoutRvol = if (isLowLiquidity) 1.35 else 1.15
            val prior12 = closed.subList(closed.size - 13, closed.size - 1)
            val prior12High = prior12.maxOf { it.high }
            val prior12Low = prior12.minOf { it.low }
            val bullBreakout = !parabolicChase && price > prior12High && tech.rvol >= minBreakoutRvol
            val bearBreakdown = !parabolicChase && price < prior12Low && tech.rvol >= minBreakoutRvol

            val pumpDominant = when {
                tech.direction == SignalDirection.LONG && hist.direction == SignalDirection.LONG -> true
                tech.direction == SignalDirection.SHORT && hist.direction == SignalDirection.SHORT -> false
                else -> rScore.pumpScore0To100 >= rScore.dumpScore0To100
            }
            val rawDir = if (pumpDominant) SignalDirection.LONG else SignalDirection.SHORT
            val isLong = rawDir == SignalDirection.LONG
            val isBaseBreakout = (isLong && bullBreakout) || (!isLong && bearBreakdown)

            // Volatility Contraction Ratio (VCR = ATR5 / ATR20)
            val atr5Last = IndicatorMath.atr(closed, 5).lastOrNull()?.takeIf { it.isFinite() && it > 0.0 }
            val atr20Last = IndicatorMath.atr(closed, 20).lastOrNull()?.takeIf { it.isFinite() && it > 0.0 }
            val vcr = if (atr5Last != null && atr20Last != null) atr5Last / atr20Last else Double.NaN
            val tightVcpCoil = vcr.isFinite() && vcr < 0.82

            val ichiValid = tech.ichimoku.valid && tech.ichimoku.kijunDistAtr.isFinite()
            val kumoAlignedBreakout = ichiValid && (
                (isLong && tech.ichimoku.kumoBreakoutFa.contains("بالا")) ||
                    (!isLong && tech.ichimoku.kumoBreakoutFa.contains("پایین"))
                )
            val bosConfirmed = tech.priceAction.bosBodyConfirmed
            val isFreshIgnition = !parabolicChase && (
                bosConfirmed || isBaseBreakout || kumoAlignedBreakout || tech.squeezeRelease ||
                    (tightVcpCoil && tech.rvol.isFinite() && tech.rvol >= minBreakoutRvol)
                )

            // Institutional Anti-Trap Shield (fail closed when ATR is unavailable!)
            val signedEma20DistAtr = if (atrValid && tech.ema20.isFinite()) {
                if (isLong) (price - tech.ema20) / atr else (tech.ema20 - price) / atr
            } else Double.NaN
            val signedKijunDistAtr = if (!ichiValid) Double.NaN else if (isLong) tech.ichimoku.kijunDistAtr else -tech.ichimoku.kijunDistAtr
            val signedRet3Atr = if (tech.ret3Atr.isFinite()) {
                if (isLong) tech.ret3Atr else -tech.ret3Atr
            } else Double.NaN
            val dirRsi = if (tech.rsi14.isFinite()) {
                if (isLong) tech.rsi14 else 100.0 - tech.rsi14
            } else Double.NaN
            val dirClosePos = if (isLong) tech.lastBarClosePos else 1.0 - tech.lastBarClosePos
            val distToBoundaryAtr = if (atrValid) {
                if (isLong) (tech.resistance - price) / atr else (price - tech.support) / atr
            } else Double.NaN

            val outsideKumoOk = ichiValid && (tech.ichimoku.priceVsCloud != "INSIDE" && tech.ichimoku.priceVsCloud != "UNKNOWN" || kumoAlignedBreakout)
            val chikouOk = ichiValid && tech.ichimoku.chikouOpenSpace
            val tkAlignedOk = ichiValid && if (isLong) tech.ichimoku.tenkan > tech.ichimoku.kijun else tech.ichimoku.tenkan < tech.ichimoku.kijun
            val cmfAlignedOk = (tech.cmf20.isFinite() && (if (isLong) tech.cmf20 >= -0.05 else tech.cmf20 <= 0.05)) || bosConfirmed || isBaseBreakout
            val stAlignedOk = if (isLong) tech.supertrendDir > 0 else tech.supertrendDir < 0
            val ppoAlignedOk = tech.ppoLine.isFinite() && tech.ppoHist.isFinite() &&
                if (isLong) (tech.ppoLine > 0.0 && tech.ppoHist >= -0.18) else (tech.ppoLine < 0.0 && tech.ppoHist <= 0.18)
            val analogOk = tech.analog.matchedCount < 5 ||
                (if (isLong) tech.analog.bullishWinRatePct >= 35 else tech.analog.bullishWinRatePct <= 65)
            val adxOk = tech.adx14.isFinite() && tech.adx14 >= 20.0 &&
                (tech.adx14 <= 36.0 || (tech.priceAction.efficiencyRatio.isFinite() && tech.priceAction.efficiencyRatio >= 0.62))
            val erOk = tech.priceAction.efficiencyRatio.isFinite() && tech.priceAction.efficiencyRatio >= 0.32
            val chopOk = tech.priceAction.choppinessIndex.isFinite() && tech.priceAction.choppinessIndex <= 49.0
            val momentumThrustOk = signedRet3Atr.isFinite() && signedRet3Atr >= 0.25 &&
                dirRsi.isFinite() && dirRsi >= 53.0 &&
                signedEma20DistAtr.isFinite() && signedEma20DistAtr >= 0.55
            val kijunOk = ichiValid && signedKijunDistAtr >= 0.40
            val triggerCandleOk = dirClosePos >= 0.45
            val frontierEdgeOk = (distToBoundaryAtr.isFinite() && distToBoundaryAtr <= 0.70) || isBaseBreakout || kumoAlignedBreakout
            val notClimaxOk = !parabolicChase && (signedEma20DistAtr <= 2.45 || tech.priceAction.efficiencyRatio >= 0.60)
            val opposingFakeout = (isLong && tech.priceAction.fakeoutWarningFa.contains("صعودی")) ||
                (!isLong && tech.priceAction.fakeoutWarningFa.contains("نزولی"))
            // کنترل ریسک ارز کم‌حجم: عدم وجود اختلاف قیمت شدید بین‌صرافی و تایید حجم نسبی
            val lowLiquidityRiskOk = !isLowLiquidity || (!ticker.priceDiscrepancyFlag && tech.rvol >= 1.25)

            val eliteRadarShieldOk = outsideKumoOk && chikouOk && tkAlignedOk &&
                cmfAlignedOk && stAlignedOk && ppoAlignedOk && analogOk && adxOk &&
                erOk && chopOk && momentumThrustOk && kijunOk &&
                triggerCandleOk && frontierEdgeOk && notClimaxOk && !opposingFakeout &&
                lowLiquidityRiskOk

            // فیلتر دقیق HTF بر اساس سلسله‌مراتب تایم‌فریم‌ها (15m < 1h < 4h < 1d < 1w)
            val currentRank = TIMEFRAME_RANK[normInterval] ?: 3
            val validHtf = mtfAlignments?.filter {
                it.available && (TIMEFRAME_RANK[it.timeframe.lowercase()] ?: 0) > currentRank
            } ?: emptyList()

            val strongHtfConflict = validHtf.any {
                it.direction != SignalDirection.NEUTRAL && it.direction != rawDir && it.adx >= 22.0 && it.trendStrength >= 0.45
            }
            val alignedMtfCount = mtfAlignments?.count {
                it.available && it.direction == rawDir
            } ?: 0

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
            val mtfConsensusBonus = if (structureAgrees && alignedMtfCount >= 3) 2.5 else 0.0
            val marketWindBonus = if (finalDir != SignalDirection.NEUTRAL && marketTrend != null && finalDir == marketTrend.direction) 2.0 else 0.0
            val chasePenalty = if (!notClimaxOk) 10.0 else 0.0
            val lowLiqPenalty = if (isLowLiquidity) 4.0 else 0.0

            val radarModelValidated = RadarLearningEngine.isValidatedForTimeframe(radarModel, normInterval)
            val histModelValidated = hist.isParticipatingInConsensus && hist.score0To100.isFinite()
            val techScoreValid = !tech.insufficientData && tech.score0To100.isFinite()
            val rawMlProb = (if (isLong) rScore.pumpScore0To100 else rScore.dumpScore0To100).takeIf { it.isFinite() }
            val mlWeight = when {
                rawMlProb == null -> 0.0
                radarModelValidated -> VALIDATED_RADAR_WEIGHT
                else -> UNVALIDATED_RADAR_MAX_WEIGHT // Strict ≤ 10% cap for UNVALIDATED-PRIOR!
            }
            val remainingWeight = (1.0 - mlWeight).coerceAtLeast(0.0)
            val wTech = when {
                !techScoreValid -> 0.0
                histModelValidated -> remainingWeight * (0.38 / 0.62)
                else -> remainingWeight
            }
            val wHist = if (histModelValidated && techScoreValid) remainingWeight - wTech else if (histModelValidated) remainingWeight else 0.0
            val effWeightSum = wTech + wHist + mlWeight

            val techSideScore = if (techScoreValid) (if (isLong) tech.score0To100 else 100.0 - tech.score0To100) else Double.NaN
            val histSideScore = if (histModelValidated) (if (isLong) hist.score0To100 else 100.0 - hist.score0To100) else Double.NaN

            val baseBlend = if (effWeightSum > 0.0) {
                ((if (techScoreValid) techSideScore * wTech else 0.0) +
                    (if (histModelValidated) histSideScore * wHist else 0.0) +
                    (if (rawMlProb != null) rawMlProb * mlWeight else 0.0)) / effWeightSum
            } else Double.NaN

            val rawUnified = if (baseBlend.isFinite()) {
                IndicatorMath.clamp(
                    baseBlend + rsBonus + breakoutBonus + vcpCoilBonus + ichiPaBonus + mtfConsensusBonus + marketWindBonus -
                        chasePenalty - lowLiqPenalty,
                    5.0, 98.0
                )
            } else Double.NaN
            val unifiedScore = when {
                !rawUnified.isFinite() -> 0.0
                structureAgrees -> rawUnified
                else -> minOf(52.0, rawUnified * 0.72)
            }

            val pThr = (radarModel.metrics.pumpThreshold * 100.0).coerceIn(55.0, 68.0)
            val dThr = (radarModel.metrics.dumpThreshold * 100.0).coerceIn(54.0, 68.0)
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

            // محدودیت گرید S برای ارزهای بسیار کم‌حجم جهت کنترل ریسک
            val huntGrade = when {
                finalDir != SignalDirection.NEUTRAL &&
                    (bucket == RadarBucket.EARLY_IGNITION || bucket == RadarBucket.ACTIVE_DUMP) &&
                    dirClosePos >= 0.50 &&
                    unifiedScore >= 68.0 &&
                    (!isLowLiquidity || tech.rvol >= 1.6) -> "S"
                finalDir != SignalDirection.NEUTRAL &&
                    bucket != RadarBucket.WATCH &&
                    unifiedScore >= 62.0 -> "A"
                finalDir != SignalDirection.NEUTRAL && unifiedScore >= 55.0 -> "B"
                else -> "C"
            }

            val targetPct = if (atrValid && tech.atrPct.isFinite()) maxOf(1.8, tech.atrPct * 1.6) else Double.NaN
            // حد ضرر منطقی‌تر برای ارزهای کم‌حجم‌تر با نوسان بالاتر (ناموجود اگر ATR نامعتبر باشد)
            val stopPct = if (atrValid && tech.atrPct.isFinite()) maxOf(if (isMicroTier) 1.5 else 1.2, tech.atrPct * if (isMicroTier) 1.55 else 1.4) else Double.NaN

            val tierLabel = when (tier) {
                "MICRO" -> "خُرد/کم‌حجم"
                "SMALL" -> "کوچک‌مارکت"
                "MID" -> "میان‌مارکت"
                else -> "شاخص"
            }
            val reasonFa = buildString {
                append("[$tierLabel · $normInterval] ")
                if (!radarModelValidated) append("مدل رادار اعتبارسنجی‌نشده (سهم ≤۱۰٪) | ")
                if (!atrValid) append("ATR نامعتبر | ")
                if (isLowLiquidity) append("کنترل ریسک حجم پایین | ")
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
                if (alignedMtfCount >= 2) append("هم‌راستایی MTF ($alignedMtfCount/5) | ")
                if (rsVsBtcPct.isFinite() && abs(rsVsBtcPct) >= 1.5) append("RS=${"%+.1f".format(rsVsBtcPct)}% | ")
                append("RVOL ${if (tech.rvol.isFinite()) "${"%.1f".format(tech.rvol)}x" else "—"} | ")
                append("تکنیکال ${if (tech.score0To10.isFinite()) "${"%.1f".format(tech.score0To10)}/10" else "—"} | ")
                when {
                    !atrValid -> append("ATR نامعتبر")
                    !lowLiquidityRiskOk -> append("ریسک نقدینگی/حجم پایین")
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

            val genesisAudit = evaluateGenesisAudit(
                closed = closed,
                tech = tech,
                interval = normInterval,
                source = source,
                candidateDir = finalDir,
                btcClosed = btcClosed,
                ticker = ticker,
                mtfAlignments = mtfAlignments,
                dailyClosedBars = dailyClosedBars,
                realContract = realContract
            )

            val pendingDaily = genesisAudit.reasonCodes.contains("MISSING_DAILY_CONFIRMATION")
            val finalReasonFa = if (pendingDaily && !reasonFa.contains("1D")) {
                "$reasonFa · در انتظار تایید روزانه (1D)"
            } else reasonFa

            val lifecycle = when {
                closed.size < 45 -> OpportunityLifecycle.INSUFFICIENT_EVIDENCE
                opposingFakeout || !triggerCandleOk -> OpportunityLifecycle.FAILED
                parabolicChase || !notClimaxOk -> OpportunityLifecycle.LATE
                finalDir != SignalDirection.NEUTRAL && genesisAudit.approvalStatus == GenesisApprovalStatus.REJECTED ->
                    OpportunityLifecycle.FAILED
                structureAgrees && isFreshIgnition && genesisAudit.approvalStatus != GenesisApprovalStatus.REJECTED ->
                    OpportunityLifecycle.EARLY
                structureAgrees && !pendingDaily && genesisAudit.approvalStatus == GenesisApprovalStatus.APPROVED ->
                    OpportunityLifecycle.CONFIRMED
                else -> OpportunityLifecycle.INSUFFICIENT_EVIDENCE
            }

            val availableFactors = buildList {
                if (techScoreValid) add("تکنیکال")
                if (histModelValidated) add("تاریخی OOS")
                if (rawMlProb != null) add("مدل رادار")
                if (tech.rvol.isFinite()) add("RVOL")
                if (atrValid) add("ATR")
                if (rsVsBtcPct.isFinite()) add("RS vs BTC")
                if (validHtf.isNotEmpty()) add("روند HTF")
            }
            val missingFactors = buildList {
                if (!techScoreValid) add("تکنیکال")
                if (!histModelValidated) add("تاریخی OOS")
                if (rawMlProb == null) add("مدل رادار")
                if (!tech.rvol.isFinite()) add("RVOL")
                if (!atrValid) add("ATR")
                if (!rsVsBtcPct.isFinite()) add("RS vs BTC")
                if (validHtf.isEmpty()) add("روند HTF")
            }
            val positiveDrivers = buildList {
                if (bosConfirmed) add("شکست ساختاری با بدنه (BOS)")
                if (isBaseBreakout) add("شکست سقف/کف ۱۲ کندلی")
                if (kumoAlignedBreakout) add("شکست هم‌جهت ابر کومو")
                if (tech.squeezeRelease) add("رهاسازی فشردگی نوسان")
                if (rsVsBtcPct.isFinite() && ((isLong && rsVsBtcPct >= 1.5) || (!isLong && rsVsBtcPct <= -1.5))) add("قدرت نسبی برتر نسبت به BTC")
                if (alignedMtfCount >= 2) add("هم‌راستایی $alignedMtfCount تایم‌فریم")
            }
            val negativeDrivers = buildList {
                if (!radarModelValidated) add("مدل رادار اعتبارسنجی‌نشده (${radarModel.metrics.validationStatus}) — وزن محدود به ${(mlWeight * 100).toInt()}٪")
                if (!atrValid) add("ATR نامعتبر")
                if (isLowLiquidity) add("نقدینگی پایین (${tierLabel})")
                if (!notClimaxOk) add("هشدار کشیدگی سریع قیمت")
                if (strongHtfConflict) add("تضاد با تایم‌فریم بالاتر")
                if (opposingFakeout) add("هشدار فیک‌اوت خلاف جهت")
            }
            val factorScores = linkedMapOf<String, Double>(
                "تکنیکال" to (if (techScoreValid) techSideScore else Double.NaN),
                "تاریخی OOS" to (if (histModelValidated) histSideScore else Double.NaN),
                "مدل رادار" to (rawMlProb ?: Double.NaN),
                "نقدینگی" to IndicatorMath.clamp(ln((ticker.quoteVolume24h / MICRO_MIN_QUOTE_VOL).coerceAtLeast(1.0)) * 12.0, 0.0, 100.0),
                "RVOL" to (if (tech.rvol.isFinite()) IndicatorMath.clamp(tech.rvol * 50.0, 0.0, 100.0) else Double.NaN),
                "RS vs BTC" to (if (rsVsBtcPct.isFinite()) IndicatorMath.clamp(50.0 + rsVsBtcPct * 8.0, 0.0, 100.0) else Double.NaN)
            )
            val rankingRationaleFa = "امتیاز رتبه‌بندی ترکیبی رادار (نه احتمال سود): تکنیکال ${(wTech * 100).toInt()}٪ | تاریخی ${(wHist * 100).toInt()}٪ | مدل رادار ${(mlWeight * 100).toInt()}٪ (${if (radarModelValidated) "معتبر OOS" else "اعتبارسنجی‌نشده"})."
            val breakdown = RadarFactorBreakdown(
                factorScores0To100 = factorScores,
                availableFactors = availableFactors,
                missingFactors = missingFactors,
                positiveDriversFa = positiveDrivers,
                negativeDriversFa = negativeDrivers,
                modelValidationStatus = radarModel.metrics.validationStatus,
                modelWeightApplied = mlWeight,
                rankingRationaleFa = rankingRationaleFa,
                isProfitProbability = false
            )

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
                reasonFa = finalReasonFa,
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
                genesisAudit = genesisAudit,
                radarModelValidated = radarModelValidated,
                radarModelWeightApplied = mlWeight,
                radarModelVersion = radarModel.version,
                radarValidationStatus = radarModel.metrics.validationStatus,
                factorBreakdown = breakdown
            )
        }

        fun evaluateGenesisAudit(
            closed: List<com.stormsignal.app.domain.model.Candle>,
            tech: com.stormsignal.app.domain.model.TechnicalBrainResult,
            interval: String,
            source: String,
            candidateDir: SignalDirection,
            btcClosed: List<com.stormsignal.app.domain.model.Candle>?,
            ticker: MarketTicker,
            mtfAlignments: List<TimeframeAlignment>? = null,
            dailyClosedBars: List<com.stormsignal.app.domain.model.Candle>? = null,
            realContract: DataContract? = null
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
            val contract = realContract ?: return GenesisCandidateAudit(
                evidenceScore0To100 = 0.0,
                approvalStatus = GenesisApprovalStatus.UNKNOWN,
                positiveEvidenceFa = emptyList(),
                negativeEvidenceFa = emptyList(),
                missingEvidenceFa = listOf("قرارداد واقعی داده (DataContract) ارسال نشده است؛ امتیاز سلامت مصنوعی ساخته نمی‌شود"),
                qualityScore0To10 = 0.0,
                evaluatedAtMs = nowMs,
                reasonCodes = listOf("MISSING_DATA_CONTRACT")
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
            if (ticker.quoteVolume24h < STANDARD_MIN_QUOTE_VOL) {
                negatives.add("نقدینگی پایین ۲۴ ساعته (${"%.0f".format(ticker.quoteVolume24h)}$)")
            }
            val hasDailyAlignment = !mtfAlignments.isNullOrEmpty() &&
                mtfAlignments.any { it.timeframe.equals("1d", ignoreCase = true) && it.available }
            val hasDailyBars = !dailyClosedBars.isNullOrEmpty() && dailyClosedBars.size >= 30
            val missing = mutableListOf<String>()
            if (!hasDailyAlignment || !hasDailyBars) {
                missing.add("تاییدیه تایم‌فریم روزانه (1D) دریافت نشده است؛ فرصت در انتظار بررسی روزانه می‌ماند")
            }
            if (mtfAlignments.isNullOrEmpty() || mtfAlignments.count { it.available } < 2) {
                missing.add("اخبار و MTF کامل در اسکن سریع محدود است (توصیه: تحلیل کامل)")
            } else {
                missing.add("داده خبر زنده در اسکن سریع لحاظ نشده است")
            }
            if (genesis.previousDaySummary?.available != true) {
                missing.add("کندل روزانه کامل برای روز قبل ضمیمه نیست")
            }

            val reasonCodes = mutableListOf<String>()
            if (!hasDailyAlignment || !hasDailyBars) {
                reasonCodes.add("MISSING_DAILY_CONFIRMATION")
            }
            val hardRejectionCodes = mutableListOf<String>()
            if (genesis.qualityGateScore0To10 < 4.8) hardRejectionCodes.add("QUALITY_GATE_LOW")
            if (candidateDir != SignalDirection.NEUTRAL && genesis.direction != SignalDirection.NEUTRAL && genesis.direction != candidateDir) {
                hardRejectionCodes.add("DIRECTION_MISMATCH")
                negatives.add("تضاد جهت جنسیس (${genesis.direction.name}) با کاندیدا (${candidateDir.name})")
            }
            if (ticker.priceDiscrepancyFlag) hardRejectionCodes.add("CROSS_EXCHANGE_DISCREPANCY")
            reasonCodes.addAll(hardRejectionCodes)

            val status = when {
                candidateDir == SignalDirection.NEUTRAL -> GenesisApprovalStatus.UNKNOWN
                hardRejectionCodes.isNotEmpty() || negatives.isNotEmpty() -> GenesisApprovalStatus.REJECTED
                !hasDailyAlignment || !hasDailyBars -> GenesisApprovalStatus.UNKNOWN
                genesis.direction == candidateDir && genesis.qualityGateScore0To10 >= 5.5 -> GenesisApprovalStatus.APPROVED
                else -> GenesisApprovalStatus.UNKNOWN
            }
            if (status == GenesisApprovalStatus.APPROVED) {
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
        val totalTickersScanned: Int, // شمارش واقعی ارزهای تحلیل‌شده با موفقیت
        val excludedMajors: Boolean = true,
        val scanInterval: String = "4h",
        val scannedAtMs: Long,
        val marketTrend: MarketTrendPulse? = null,
        val totalMarketTickers: Int = 0,
        val deepTargetsCount: Int = 0,
        val failedOrSkippedCount: Int = 0,
        val failedSymbols: List<FailedRadarSymbol> = emptyList(),
        val evaluatedTimeframes: List<String> = SUPPORTED_TIMEFRAMES,
        val coverageStats: com.stormsignal.app.domain.model.RadarCoverageStats = com.stormsignal.app.domain.model.RadarCoverageStats()
    )

    suspend fun runLiveScan(
        radarModel: RadarModelState,
        histModel: HistoricalModelState,
        interval: String = "4h",
        excludeMajors: Boolean = true,
        maxDeepAnalyze: Int? = null,
        batchSize: Int = 32,
        mtfTimeframes: List<String> = SUPPORTED_TIMEFRAMES,
        interBatchDelayMs: Long = 120L,
        stormDao: com.stormsignal.app.data.local.StormDao? = null,
        scanAllEligible: Boolean = false,
        maxRetriesPerSymbol: Int = 2,
        onProgress: ((com.stormsignal.app.domain.model.RadarScanProgress) -> Unit)? = null
    ): RadarScanOutput = runLiveScanCore(
        radarModel = radarModel,
        histModel = histModel,
        interval = interval,
        excludeMajors = excludeMajors,
        maxDeepAnalyze = maxDeepAnalyze,
        batchSize = batchSize,
        mtfTimeframes = mtfTimeframes,
        interBatchDelayMs = interBatchDelayMs,
        stormDao = stormDao,
        scanAllEligible = scanAllEligible,
        maxRetriesPerSymbol = maxRetriesPerSymbol,
        onProgress = onProgress,
        fetchTickers = { marketRepo.fetchAllUsdtTickers() },
        fetchCandles = { sym, tf, lim, pref ->
            marketRepo.fetchCandles(
                rawSymbol = sym,
                interval = tf,
                limit = lim,
                preferredSource = pref ?: "AUTO"
            )
        }
    )

    internal suspend fun runLiveScanCore(
        radarModel: RadarModelState,
        histModel: HistoricalModelState,
        interval: String = "4h",
        excludeMajors: Boolean = true,
        maxDeepAnalyze: Int? = null,
        batchSize: Int = 32,
        mtfTimeframes: List<String> = SUPPORTED_TIMEFRAMES,
        interBatchDelayMs: Long = 120L,
        stormDao: com.stormsignal.app.data.local.StormDao? = null,
        scanAllEligible: Boolean = false,
        maxRetriesPerSymbol: Int = 2,
        onProgress: ((com.stormsignal.app.domain.model.RadarScanProgress) -> Unit)? = null,
        fetchTickers: suspend () -> List<MarketTicker>,
        fetchCandles: suspend (symbol: String, interval: String, limit: Int, preferredSource: String?) -> com.stormsignal.app.domain.model.CandleBatch
    ): RadarScanOutput = coroutineScope {
        currentCoroutineContext().ensureActive()
        val normInterval = normalizeInterval(interval)
        val activeTimeframes = mtfTimeframes
            .map { normalizeInterval(it) }
            .distinct()
            .sortedBy { TIMEFRAME_RANK[it] ?: 99 }

        val allTickers = fetchTickers()
            .filter {
                val normSym = it.symbol.uppercase().replace(" ", "").replace("_", "").replace("-", "").replace("/", "")
                normSym !in STABLE_OR_PEGGED &&
                    !StormRegistries.isLeveragedSymbol(it.symbol) &&
                    !StormRegistries.isLeveragedBase(it.baseAsset)
            }
            .distinctBy { it.symbol }
        if (allTickers.isEmpty()) {
            onProgress?.invoke(
                com.stormsignal.app.domain.model.RadarScanProgress(
                    isRunning = false,
                    statusTextFa = "هیچ ارز فعالی برای اسکن دریافت نشد."
                )
            )
            return@coroutineScope RadarScanOutput(
                candidates = emptyList(),
                topGainers = emptyList(),
                topLosers = emptyList(),
                topVolume = emptyList(),
                newListings = emptyList(),
                totalTickersScanned = 0,
                excludedMajors = excludeMajors,
                scanInterval = normInterval,
                scannedAtMs = System.currentTimeMillis(),
                marketTrend = null,
                totalMarketTickers = 0,
                deepTargetsCount = 0,
                failedOrSkippedCount = 0,
                failedSymbols = emptyList(),
                evaluatedTimeframes = activeTimeframes
            )
        }

        val marketPool = if (excludeMajors) allTickers.filter { it.symbol !in MAJOR_COINS } else allTickers
        val topVolume = marketPool.sortedByDescending { it.quoteVolume24h }.take(15)
        val topGainers = marketPool.filter { it.quoteVolume24h >= 500_000.0 }.sortedByDescending { it.change24hPct }.take(15)
        val topLosers = marketPool.filter { it.quoteVolume24h >= 500_000.0 }.sortedBy { it.change24hPct }.take(15)
        val newListings = marketPool
            .filter { it.quoteVolume24h in MICRO_MIN_QUOTE_VOL..20_000_000.0 && abs(it.change24hPct) >= 2.0 }
            .sortedByDescending { abs(it.change24hPct) }
            .take(15)

        val maxRetries = if (scanAllEligible) maxRetriesPerSymbol.coerceAtLeast(1) else 3
        val effectiveBatchSize = batchSize.coerceAtLeast(1)
        val rateBudget = (maxDeepAnalyze?.takeIf { it > 0 } ?: effectiveBatchSize)
        val persistedState = stormDao?.getRadarScanState()
        if (persistedState != null && scanCursor.get() == 0 && persistedState.lastCursor > 0) {
            scanCursor.set(persistedState.lastCursor)
        }
        val cursor = scanCursor.getAndIncrement()
        val allEligible = selectMarketTargets(allTickers, excludeMajors, 0, null)
        val totalEligible = allEligible.size
        val tickerBySymbol = allEligible.associateBy { it.symbol }
        val seedNowMs = System.currentTimeMillis()
        val priorRetryCounts = mutableMapOf<String, Int>()

        val targets: List<MarketTicker> = if (scanAllEligible) {
            if (stormDao != null) {
                runCatchingCancellable {
                    val existingQueue = stormDao.getRadarQueueItems()
                    val unfinishedSameTf = existingQueue.filter {
                        it.interval == normInterval && (it.status == "PENDING" || it.status == "RETRY")
                    }
                    if (unfinishedSameTf.isEmpty()) {
                        stormDao.clearRadarQueue()
                    } else {
                        unfinishedSameTf.forEach { priorRetryCounts[it.symbol] = it.retryCount }
                    }
                    val seedRows = allEligible.map { t ->
                        com.stormsignal.app.data.local.RadarQueueItemEntity(
                            symbol = t.symbol,
                            interval = normInterval,
                            stage = "BROAD",
                            status = "PENDING",
                            prelimScore = preScreenScore(t),
                            direction = "NEUTRAL",
                            phase = "WATCH",
                            lastError = "",
                            retryCount = 0,
                            discoveredAtMs = seedNowMs,
                            updatedAtMs = seedNowMs
                        )
                    }
                    if (seedRows.isNotEmpty()) stormDao.insertRadarQueueItemsIfAbsent(seedRows)
                }
            }
            val orderedEligible = if (priorRetryCounts.isNotEmpty()) {
                val (resumed, rest) = allEligible.partition { it.symbol in priorRetryCounts }
                resumed + rest
            } else {
                allEligible
            }
            if (maxDeepAnalyze != null && maxDeepAnalyze > 0) orderedEligible.take(maxDeepAnalyze) else orderedEligible
        } else if (stormDao != null) {
            runCatchingCancellable {
                var queueBatch = stormDao.getRetryableOrPendingRadarQueue(maxRetries = maxRetries, limit = rateBudget)
                val existingCount = stormDao.countAllRadarQueue()
                if (queueBatch.isEmpty()) {
                    if (existingCount > 0) stormDao.clearRadarQueue()
                    val seedRows = allEligible.map { t ->
                        com.stormsignal.app.data.local.RadarQueueItemEntity(
                            symbol = t.symbol,
                            interval = normInterval,
                            stage = "BROAD",
                            status = "PENDING",
                            prelimScore = preScreenScore(t),
                            direction = "NEUTRAL",
                            phase = "WATCH",
                            lastError = "",
                            retryCount = 0,
                            discoveredAtMs = seedNowMs,
                            updatedAtMs = seedNowMs
                        )
                    }
                    if (seedRows.isNotEmpty()) stormDao.insertRadarQueueItemsIfAbsent(seedRows)
                    queueBatch = stormDao.getRetryableOrPendingRadarQueue(maxRetries = maxRetries, limit = rateBudget)
                } else {
                    val seedRows = allEligible.map { t ->
                        com.stormsignal.app.data.local.RadarQueueItemEntity(
                            symbol = t.symbol,
                            interval = normInterval,
                            stage = "BROAD",
                            status = "PENDING",
                            prelimScore = preScreenScore(t),
                            direction = "NEUTRAL",
                            phase = "WATCH",
                            lastError = "",
                            retryCount = 0,
                            discoveredAtMs = seedNowMs,
                            updatedAtMs = seedNowMs
                        )
                    }
                    if (seedRows.isNotEmpty()) stormDao.insertRadarQueueItemsIfAbsent(seedRows)
                }
                val selected = mutableListOf<MarketTicker>()
                val missingRows = mutableListOf<com.stormsignal.app.data.local.RadarQueueItemEntity>()
                for (q in queueBatch) {
                    priorRetryCounts[q.symbol] = q.retryCount
                    val liveTicker = tickerBySymbol[q.symbol]
                    if (liveTicker != null) {
                        selected.add(liveTicker)
                    } else {
                        missingRows.add(
                            q.copy(
                                status = "SKIPPED",
                                lastError = "Ticker not present in current eligible market snapshot",
                                updatedAtMs = seedNowMs
                            )
                        )
                    }
                }
                if (missingRows.isNotEmpty()) stormDao.upsertRadarQueueItems(missingRows)
                selected
            }.getOrElse {
                selectMarketTargets(allTickers, excludeMajors, cursor, maxDeepAnalyze)
            }
        } else {
            selectMarketTargets(allTickers, excludeMajors, cursor, maxDeepAnalyze)
        }

        val targetTotal = targets.size
        val totalBatchesEst = if (targetTotal > 0) (targetTotal + effectiveBatchSize - 1) / effectiveBatchSize else 0
        onProgress?.invoke(
            com.stormsignal.app.domain.model.RadarScanProgress(
                isRunning = true,
                totalEligible = targetTotal,
                processed = 0,
                scanned = 0,
                pending = targetTotal,
                failed = 0,
                skipped = 0,
                coveragePercent = 0.0,
                currentBatch = 0,
                totalBatchesEstimate = totalBatchesEst,
                statusTextFa = "در حال دریافت مرجع BTC و شروع اسکن $targetTotal ارز واجد شرایط..."
            )
        )

        val primaryFetchLimit = StormRegistries.specFor(normInterval).fetchLimit
        val btcBatch = runCatchingCancellable {
            fetchCandles("BTCUSDT", normInterval, primaryFetchLimit, "AUTO")
        }.getOrNull()
        val btcClosed = btcBatch?.closedBars
        val marketTrend = MarketTrendEngine.compute(allTickers, btcClosed)
        val btcTrend = if (btcClosed != null && btcClosed.size >= 50) {
            val btcEma50 = IndicatorMath.ema(btcClosed.map { it.close }, 50).last()
            if (btcEma50.isFinite() && btcEma50 > 0.0) (btcClosed.last().close - btcEma50) / btcEma50 else Double.NaN
        } else Double.NaN
        val btcRet6Pct = if (btcClosed != null && btcClosed.size >= 7) {
            val base = btcClosed[btcClosed.size - 7].close
            if (base.isFinite() && base > 0.0) ((btcClosed.last().close - base) / base) * 100.0 else Double.NaN
        } else Double.NaN

        val semaphore = Semaphore(4)
        val candidatesBySymbol = LinkedHashMap<String, RadarCandidate>()
        val failedBySymbol = LinkedHashMap<String, FailedRadarSymbol>()
        val skippedSymbols = mutableSetOf<String>()
        val retryCounts = priorRetryCounts.toMutableMap()
        val pendingRetry = mutableListOf<MarketTicker>()

        suspend fun processBatch(
            batchTargets: List<MarketTicker>,
            batchNumber: Int,
            isRetryPass: Boolean
        ) {
            currentCoroutineContext().ensureActive()
            val batchFailed = mutableListOf<FailedRadarSymbol>()
            val batchResults = batchTargets.map { ticker ->
                async {
                    semaphore.withPermit {
                        currentCoroutineContext().ensureActive()

                        val primaryResult = runCatchingCancellable {
                            if (ticker.symbol == "BTCUSDT" && btcBatch != null) btcBatch
                            else fetchCandles(ticker.symbol, normInterval, primaryFetchLimit, "AUTO")
                        }

                        val primaryBatch = primaryResult.getOrElse { err ->
                            val exErrors = (err as? MarketDataRepository.CandlesFetchException)?.exchangeErrors.orEmpty()
                            synchronized(batchFailed) {
                                batchFailed.add(
                                    FailedRadarSymbol(
                                        symbol = ticker.symbol,
                                        stage = "PRIMARY_FETCH",
                                        reason = err.message ?: err::class.simpleName.orEmpty(),
                                        exchangeErrors = exErrors
                                    )
                                )
                            }
                            return@withPermit null
                        }

                        if (primaryBatch.closedBars.size < 45) {
                            synchronized(batchFailed) {
                                batchFailed.add(
                                    FailedRadarSymbol(
                                        symbol = ticker.symbol,
                                        stage = "INSUFFICIENT_BARS",
                                        reason = "تعداد کندل بسته (${primaryBatch.closedBars.size}) کمتر از ۴۵ است"
                                    )
                                )
                            }
                            return@withPermit null
                        }

                        runCatchingCancellable {
                            val techLocal = TechnicalBrainEngine.analyze(primaryBatch.closedBars)
                            var dailyClosedBars: List<com.stormsignal.app.domain.model.Candle>? =
                                if (normInterval == "1d") primaryBatch.closedBars else null

                            // دریافت دو مرحله‌ای MTF: جلوگیری از ارسال ۴ درخواست اضافه برای نمادهای بدون نشانه حرکتی
                            val worthDeepMtf = techLocal.direction != SignalDirection.NEUTRAL ||
                                techLocal.squeezeOn ||
                                techLocal.squeezeRelease ||
                                techLocal.rvol >= 1.25

                            val mtfList = buildList {
                                add(
                                    TimeframeAlignment(
                                        normInterval,
                                        techLocal.direction,
                                        (techLocal.adx14 / 40.0).coerceIn(0.0, 1.0),
                                        techLocal.bosChochFa,
                                        techLocal.rsi14,
                                        techLocal.adx14,
                                        true
                                    )
                                )
                                if (worthDeepMtf) {
                                    for (tf in activeTimeframes) {
                                        if (tf == normInterval) continue
                                        currentCoroutineContext().ensureActive()
                                        val limit = StormRegistries.specFor(tf).fetchLimit
                                        val tfBatch = runCatchingCancellable {
                                            fetchCandles(
                                                ticker.symbol,
                                                tf,
                                                limit,
                                                primaryBatch.source
                                            )
                                        }.getOrNull()
                                        if (tf == "1d" && tfBatch != null) {
                                            dailyClosedBars = tfBatch.closedBars
                                        }
                                        if (tfBatch != null && tfBatch.closedBars.size >= 35) {
                                            add(TechnicalBrainEngine.evaluateTimeframe(tf, tfBatch.closedBars))
                                        }
                                    }
                                }
                            }

                            evaluateCandidate(
                                ticker = ticker,
                                closed = primaryBatch.closedBars,
                                btcClosed = btcClosed,
                                radarModel = radarModel,
                                histModel = histModel,
                                interval = normInterval,
                                source = primaryBatch.source,
                                marketTrend = marketTrend,
                                btcTrend = btcTrend,
                                btcRet6Pct = btcRet6Pct,
                                precomputedTech = techLocal,
                                mtfAlignments = mtfList,
                                dailyClosedBars = dailyClosedBars,
                                realContract = primaryBatch.contract
                            )
                        }.getOrElse { err ->
                            synchronized(batchFailed) {
                                batchFailed.add(
                                    FailedRadarSymbol(
                                        symbol = ticker.symbol,
                                        stage = "EVALUATE",
                                        reason = err.message ?: err::class.simpleName.orEmpty()
                                    )
                                )
                            }
                            null
                        }
                    }
                }
            }.awaitAll().filterNotNull()

            val batchCandidateMap = batchResults.associateBy { it.symbol }
            val batchFailMap = batchFailed.associateBy { it.symbol }
            val batchNowMs = System.currentTimeMillis()

            for (t in batchTargets) {
                val cand = batchCandidateMap[t.symbol]
                val fail = batchFailMap[t.symbol]
                when {
                    cand != null -> {
                        candidatesBySymbol[t.symbol] = cand
                        failedBySymbol.remove(t.symbol)
                        skippedSymbols.remove(t.symbol)
                    }
                    fail != null && fail.stage == "INSUFFICIENT_BARS" -> {
                        skippedSymbols.add(t.symbol)
                        failedBySymbol[t.symbol] = fail
                        retryCounts[t.symbol] = maxRetries
                    }
                    fail != null -> {
                        val nextRetry = (retryCounts[t.symbol] ?: 0) + 1
                        retryCounts[t.symbol] = nextRetry
                        failedBySymbol[t.symbol] = fail
                        if (scanAllEligible && nextRetry < maxRetries) {
                            pendingRetry.add(t)
                        }
                    }
                    else -> {
                        skippedSymbols.add(t.symbol)
                        retryCounts[t.symbol] = maxRetries
                    }
                }
            }

            if (stormDao != null) {
                runCatchingCancellable {
                    val queueRows = batchTargets.map { t ->
                        val cand = batchCandidateMap[t.symbol]
                        val fail = batchFailMap[t.symbol]
                        val status = when {
                            cand != null -> "SCANNED"
                            fail != null && fail.stage == "INSUFFICIENT_BARS" -> "SKIPPED"
                            fail != null -> "FAILED"
                            else -> "SKIPPED"
                        }
                        com.stormsignal.app.data.local.RadarQueueItemEntity(
                            symbol = t.symbol,
                            interval = normInterval,
                            stage = if (cand != null) "DEEP" else "BROAD",
                            status = status,
                            prelimScore = cand?.unifiedScore ?: preScreenScore(t),
                            direction = cand?.direction?.name ?: "NEUTRAL",
                            phase = cand?.bucket?.name ?: "WATCH",
                            lastError = fail?.reason.orEmpty(),
                            retryCount = retryCounts[t.symbol] ?: 0,
                            discoveredAtMs = seedNowMs,
                            updatedAtMs = batchNowMs
                        )
                    }
                    if (queueRows.isNotEmpty()) stormDao.upsertRadarQueueItems(queueRows)
                    val qTotal = stormDao.countAllRadarQueue().coerceAtLeast(targetTotal)
                    val qScanned = stormDao.countRadarQueueByStatus("SCANNED")
                    val qPending = stormDao.countRadarQueueByStatus("PENDING")
                    val qFailed = stormDao.countRadarQueueByStatus("FAILED")
                    val qSkipped = stormDao.countRadarQueueByStatus("SKIPPED")
                    val qCov = if (qTotal > 0) ((qScanned.toDouble() / qTotal.toDouble()) * 100.0).coerceIn(0.0, 100.0) else 0.0
                    stormDao.upsertRadarScanState(
                        com.stormsignal.app.data.local.RadarScanStateEntity(
                            stateKey = "DEFAULT",
                            totalEligible = qTotal,
                            scanned = qScanned,
                            pending = qPending,
                            failed = qFailed,
                            skipped = qSkipped,
                            coveragePercent = qCov,
                            lastCursor = cursor + 1,
                            lastScanTimeMs = batchNowMs,
                            activeBatchSize = batchTargets.size,
                            lastError = batchFailed.firstOrNull()?.reason.orEmpty()
                        )
                    )
                }
            }

            val scannedNow = candidatesBySymbol.size
            val skippedNow = skippedSymbols.size
            val permFailedNow = failedBySymbol.keys.count { sym ->
                sym !in skippedSymbols && (retryCounts[sym] ?: 0) >= maxRetries
            }
            val processedNow = (scannedNow + skippedNow + permFailedNow).coerceAtMost(targetTotal)
            val pendingNow = (targetTotal - processedNow).coerceAtLeast(0)
            val retryWaitingNow = pendingRetry.size
            val covPct = if (targetTotal > 0) ((scannedNow.toDouble() / targetTotal.toDouble()) * 100.0).coerceIn(0.0, 100.0) else 0.0
            val phaseLabel = if (isRetryPass) {
                "تلاش مجدد دستهٔ $batchNumber ($processedNow/$targetTotal)"
            } else {
                "دستهٔ $batchNumber از $totalBatchesEst ($processedNow/$targetTotal)"
            }
            onProgress?.invoke(
                com.stormsignal.app.domain.model.RadarScanProgress(
                    isRunning = true,
                    totalEligible = targetTotal,
                    processed = processedNow,
                    scanned = scannedNow,
                    pending = pendingNow,
                    failed = permFailedNow + retryWaitingNow,
                    skipped = skippedNow,
                    coveragePercent = covPct,
                    currentBatch = batchNumber,
                    totalBatchesEstimate = totalBatchesEst,
                    statusTextFa = "$phaseLabel · موفق $scannedNow · ناموفق/ردشده ${permFailedNow + skippedNow}"
                )
            )
        }

        val batches = targets.chunked(effectiveBatchSize)
        var batchCounter = 0
        for ((batchIndex, batchTargets) in batches.withIndex()) {
            batchCounter++
            processBatch(batchTargets, batchCounter, isRetryPass = false)
            if (interBatchDelayMs > 0L && (batchIndex < batches.lastIndex || pendingRetry.isNotEmpty())) {
                delay(interBatchDelayMs)
            }
        }

        if (scanAllEligible) {
            var retryRound = 0
            while (pendingRetry.isNotEmpty() && retryRound < maxRetries) {
                currentCoroutineContext().ensureActive()
                retryRound++
                val roundTargets = pendingRetry.distinctBy { it.symbol }
                pendingRetry.clear()
                if (interBatchDelayMs > 0L) {
                    delay(interBatchDelayMs.coerceAtLeast(150L))
                }
                val retryBatches = roundTargets.chunked(effectiveBatchSize)
                for ((idx, rb) in retryBatches.withIndex()) {
                    batchCounter++
                    processBatch(rb, batchCounter, isRetryPass = true)
                    if (interBatchDelayMs > 0L && (idx < retryBatches.lastIndex || pendingRetry.isNotEmpty())) {
                        delay(interBatchDelayMs)
                    }
                }
            }
        }

        val finalCandidates = candidatesBySymbol.values
            .distinctBy { it.symbol }
            .sortedByDescending { candidatePriority(it) }

        val analyzedCount = finalCandidates.size
        val failedSnapshot = failedBySymbol.values.toList()
        val skippedCount = skippedSymbols.size
        val permFailedCount = failedBySymbol.keys.count { it !in skippedSymbols }
        val nowMs = System.currentTimeMillis()
        val fallbackPending = (totalEligible - targets.size).coerceAtLeast(0)
        val coverage: com.stormsignal.app.domain.model.RadarCoverageStats = if (stormDao != null) {
            runCatchingCancellable {
                val qTotal = stormDao.countAllRadarQueue().coerceAtLeast(totalEligible)
                val qScanned = stormDao.countRadarQueueByStatus("SCANNED")
                val qPending = stormDao.countRadarQueueByStatus("PENDING")
                val qFailed = stormDao.countRadarQueueByStatus("FAILED")
                val qSkipped = stormDao.countRadarQueueByStatus("SKIPPED")
                val qCov = if (qTotal > 0) ((qScanned.toDouble() / qTotal.toDouble()) * 100.0).coerceIn(0.0, 100.0) else 0.0
                val stats = com.stormsignal.app.domain.model.RadarCoverageStats(
                    totalEligible = qTotal,
                    scanned = qScanned,
                    pending = qPending,
                    failed = qFailed,
                    skipped = qSkipped,
                    coveragePercent = qCov,
                    lastCursor = cursor + 1,
                    lastScanTimeMs = nowMs,
                    activeBatchSize = targets.size
                )
                stormDao.upsertRadarScanState(
                    com.stormsignal.app.data.local.RadarScanStateEntity(
                        stateKey = "DEFAULT",
                        totalEligible = stats.totalEligible,
                        scanned = stats.scanned,
                        pending = stats.pending,
                        failed = stats.failed,
                        skipped = stats.skipped,
                        coveragePercent = stats.coveragePercent,
                        lastCursor = stats.lastCursor,
                        lastScanTimeMs = stats.lastScanTimeMs,
                        activeBatchSize = stats.activeBatchSize,
                        lastError = failedSnapshot.firstOrNull()?.reason.orEmpty()
                    )
                )
                stats
            }.getOrElse {
                com.stormsignal.app.domain.model.RadarCoverageStats(
                    totalEligible = totalEligible,
                    scanned = analyzedCount,
                    pending = fallbackPending,
                    failed = permFailedCount,
                    skipped = skippedCount,
                    coveragePercent = if (totalEligible > 0) ((analyzedCount.toDouble() / totalEligible.toDouble()) * 100.0).coerceIn(0.0, 100.0) else 0.0,
                    lastCursor = cursor + 1,
                    lastScanTimeMs = nowMs,
                    activeBatchSize = targets.size
                )
            }
        } else {
            com.stormsignal.app.domain.model.RadarCoverageStats(
                totalEligible = totalEligible,
                scanned = analyzedCount,
                pending = fallbackPending,
                failed = permFailedCount,
                skipped = skippedCount,
                coveragePercent = if (totalEligible > 0) ((analyzedCount.toDouble() / totalEligible.toDouble()) * 100.0).coerceIn(0.0, 100.0) else 0.0,
                lastCursor = cursor + 1,
                lastScanTimeMs = nowMs,
                activeBatchSize = targets.size
            )
        }

        onProgress?.invoke(
            com.stormsignal.app.domain.model.RadarScanProgress(
                isRunning = false,
                totalEligible = targetTotal,
                processed = targetTotal,
                scanned = analyzedCount,
                pending = 0,
                failed = permFailedCount,
                skipped = skippedCount,
                coveragePercent = if (targetTotal > 0) ((analyzedCount.toDouble() / targetTotal.toDouble()) * 100.0).coerceIn(0.0, 100.0) else 0.0,
                currentBatch = batchCounter,
                totalBatchesEstimate = totalBatchesEst,
                statusTextFa = "اسکن کامل بازار پایان یافت: $analyzedCount موفق، ${failedSnapshot.size} ناموفق/ردشده."
            )
        )

        RadarScanOutput(
            candidates = finalCandidates,
            topGainers = topGainers,
            topLosers = topLosers,
            topVolume = topVolume,
            newListings = newListings,
            totalTickersScanned = analyzedCount,
            excludedMajors = excludeMajors,
            scanInterval = normInterval,
            scannedAtMs = nowMs,
            marketTrend = marketTrend,
            totalMarketTickers = allTickers.size,
            deepTargetsCount = targets.size,
            failedOrSkippedCount = failedSnapshot.size,
            failedSymbols = failedSnapshot,
            evaluatedTimeframes = activeTimeframes,
            coverageStats = coverage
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
            "MICRO" -> 2.0
            else -> 0.0
        }
        val breakoutBonus = if (c.isBaseBreakout && c.direction != SignalDirection.NEUTRAL) 4.0 else 0.0
        return c.unifiedScore + tierBonus + gradeBonus + capBonus + breakoutBonus
    }
}

package com.stormsignal.app.domain.engine

import com.stormsignal.app.domain.model.AnalogMatchSummary
import com.stormsignal.app.domain.model.Candle
import com.stormsignal.app.domain.model.ForecastScenario
import com.stormsignal.app.domain.model.Genesis64Result
import com.stormsignal.app.domain.model.HistoricalBrainResult
import com.stormsignal.app.domain.model.HistoricalModelState
import com.stormsignal.app.domain.model.HistoricalPatternRepeatStats
import com.stormsignal.app.domain.model.MarketTrendPulse
import com.stormsignal.app.domain.model.MasterMarketForecast
import com.stormsignal.app.domain.model.RadarModelState
import com.stormsignal.app.domain.model.SignalDirection
import com.stormsignal.app.domain.model.TechnicalBrainResult
import com.stormsignal.app.domain.model.TimeframeAlignment
import com.stormsignal.app.domain.model.TradePlan
import com.stormsignal.app.domain.model.UnifiedConsensus
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Carbon-Grade Master Market Forecasting Engine (Stage-Aligned Strict Edition).
 *
 * Synthesizes 8 independent market lenses into a calibrated probability distribution,
 * empirical k-NN historical candle-pattern analogs, upper/lower liquidity magnets,
 * breakout energy, reversal/fakeout risk, and 3 explicit price-triggered scenarios (Bull / Base / Bear).
 */
object MasterMarketForecastEngine {

    private data class AnalogHit(
        val similarity: Double,
        val fwd6Pct: Double,
        val fwd12Pct: Double
    )

    private fun clamp(v: Double, lo: Double, hi: Double): Double =
        StrictIndicatorMath.clampOrNull(v, lo, hi) ?: ((lo + hi) * 0.5)

    fun forecast(
        closedBars: List<Candle>,
        tech: TechnicalBrainResult,
        genesis: Genesis64Result,
        historical: HistoricalBrainResult,
        consensus: UnifiedConsensus,
        plan: TradePlan,
        mtfAlignments: List<TimeframeAlignment>,
        marketTrend: MarketTrendPulse? = null
    ): MasterMarketForecast {
        val price = tech.lastClose.coerceAtLeast(1e-9)
        val atr = if (tech.atrValid && tech.atr14.isFinite() && tech.atr14 > 0.0) {
            tech.atr14
        } else {
            price * 0.015
        }
        val atrPct = ((atr / price) * 100.0).coerceIn(0.15, 18.0)

        // 1. Empirical k-NN Historical Pattern Analog Matcher
        val analog = if (tech.analog.matchedCount > 0 || tech.analog.summaryFa.isNotBlank()) {
            tech.analog
        } else {
            matchHistoricalAnalogs(closedBars, atr)
        }

        // 2. Gather 8 normalized directional edges (-1..+1)
        val techEdge = if (tech.score0To100.isFinite()) clamp((tech.score0To100 - 50.0) / 42.0, -1.0, 1.0) else 0.0
        val genesisEdge = if (genesis.directionalScore0To100.isFinite()) clamp((genesis.directionalScore0To100 - 50.0) / 42.0, -1.0, 1.0) else 0.0
        val histEdge = if (historical.isParticipatingInConsensus && historical.score0To100.isFinite()) {
            clamp((historical.score0To100 - 50.0) / 42.0, -1.0, 1.0)
        } else 0.0

        val strictIchi = tech.strictIchimoku
        val ichiValid = if (strictIchi != null) {
            strictIchi.valid && strictIchi.signedSignal?.isFinite() == true
        } else {
            tech.ichimoku.valid && tech.ichimoku.score0To10.isFinite()
        }
        val ichiEdge = if (ichiValid) {
            val rawIchi = strictIchi?.signedSignal ?: ((tech.ichimoku.score0To10 - 5.0) / 4.5)
            StrictIndicatorMath.clampOrNull(rawIchi, -1.0, 1.0)
        } else null

        val strictPa = tech.strictPriceAction
        val paStrength = strictPa?.patternStrength ?: tech.priceAction.patternStrength
        val paEdge = clamp((tech.priceAction.score0To10 - 5.0) / 4.5, -1.0, 1.0)

        val availMtf = mtfAlignments.filter { it.available }
        val mtfEdge = if (availMtf.isNotEmpty()) {
            availMtf.map {
                when (it.direction) {
                    SignalDirection.LONG -> it.trendStrength.coerceIn(0.25, 1.0)
                    SignalDirection.SHORT -> -it.trendStrength.coerceIn(0.25, 1.0)
                    SignalDirection.NEUTRAL -> 0.0
                }
            }.average()
        } else 0.0

        val macroEdge = if (marketTrend != null) {
            clamp((marketTrend.score0To100 - 50.0) / 38.0, -1.0, 1.0)
        } else 0.0

        val analogEdge = if (analog.matchedCount >= 3) {
            val winSkew = (analog.bullishWinRatePct - 50.0) / 50.0
            val retSkew = clamp(analog.medianFwd12Pct / (atrPct * 3.0).coerceAtLeast(1.0), -1.0, 1.0)
            clamp(winSkew * 0.60 + retSkew * 0.40, -1.0, 1.0)
        } else 0.0

        val edgeTerms = listOf(
            techEdge to 0.25,
            genesisEdge to 0.16,
            histEdge to 0.12,
            ichiEdge to 0.14,
            paEdge to 0.13,
            mtfEdge to 0.08,
            macroEdge to 0.05,
            analogEdge to 0.07
        )
        var edgeWeightedSum = 0.0
        var edgeTotalWeight = 0.0
        for ((value, weight) in edgeTerms) {
            if (value != null && value.isFinite() && weight > 0.0) {
                edgeWeightedSum += value * weight
                edgeTotalWeight += weight
            }
        }
        val rawEdge = if (edgeTotalWeight > 0.0) (edgeWeightedSum / edgeTotalWeight).coerceIn(-1.0, 1.0) else 0.0

        // 3. Honest Sideways / Range Probability Mass
        val chop = if (tech.priceAction.choppinessIndex.isFinite()) tech.priceAction.choppinessIndex else 50.0
        val er = if (tech.priceAction.efficiencyRatio.isFinite()) tech.priceAction.efficiencyRatio else 0.5
        val chopStress = clamp((chop - 46.0) / 28.0, 0.0, 1.0)
        val lowErStress = clamp((0.38 - er) / 0.30, 0.0, 1.0)
        val lowAdxStress = if (tech.adx14.isFinite()) clamp((22.0 - tech.adx14) / 14.0, 0.0, 1.0) else 0.4
        val insideKumoBoost = if (ichiValid && tech.ichimoku.priceVsCloud == "INSIDE") 0.13 else 0.0
        val edgeDamp = (1.0 - abs(rawEdge) * 0.68).coerceIn(0.22, 1.0)

        val sidewaysFrac = clamp(
            (0.11 + chopStress * 0.16 + lowErStress * 0.10 + lowAdxStress * 0.10 + insideKumoBoost + tech.contradictionPenalty * 0.22) * edgeDamp,
            0.08,
            0.56
        )

        val directionalMass = 1.0 - sidewaysFrac
        val bullShare = 1.0 / (1.0 + exp(-rawEdge * 3.1))
        var bullPct = (directionalMass * bullShare * 100.0).roundToInt().coerceIn(5, 86)
        var bearPct = (directionalMass * (1.0 - bullShare) * 100.0).roundToInt().coerceIn(5, 86)
        var sidewaysPct = (100 - bullPct - bearPct).coerceIn(6, 60)

        val sum = bullPct + sidewaysPct + bearPct
        if (sum != 100) {
            val diff = 100 - sum
            when {
                bullPct >= bearPct && bullPct >= sidewaysPct -> bullPct = (bullPct + diff).coerceAtLeast(1)
                bearPct >= bullPct && bearPct >= sidewaysPct -> bearPct = (bearPct + diff).coerceAtLeast(1)
                else -> sidewaysPct = (sidewaysPct + diff).coerceAtLeast(1)
            }
        }

        val dominantDirection = when {
            bullPct >= bearPct + 12 && bullPct >= sidewaysPct -> SignalDirection.LONG
            bearPct >= bullPct + 12 && bearPct >= sidewaysPct -> SignalDirection.SHORT
            else -> SignalDirection.NEUTRAL
        }

        // 4. Upper & Lower Institutional Liquidity Magnets
        val (upperMagnetPrice, upperMagnetLabelFa) = selectUpperMagnet(price, atr, tech)
        val (lowerMagnetPrice, lowerMagnetLabelFa) = selectLowerMagnet(price, atr, tech)

        // 5. Expected 6-Bar and 12-Bar Move %
        val netProbSkew = (bullPct - bearPct) / 100.0
        val modelMove12Pct = netProbSkew * atrPct * (2.6 + (1.0 - sidewaysFrac) * 1.4)
        val blendedMove12Pct = if (analog.matchedCount >= 3) {
            clamp(modelMove12Pct * 0.72 + analog.medianFwd12Pct * 0.28, -atrPct * 6.5, atrPct * 6.5)
        } else {
            clamp(modelMove12Pct, -atrPct * 6.5, atrPct * 6.5)
        }
        val blendedMove6Pct = if (analog.matchedCount >= 3) {
            clamp(blendedMove12Pct * 0.56 * 0.75 + analog.medianFwd6Pct * 0.25, -atrPct * 4.2, atrPct * 4.2)
        } else {
            blendedMove12Pct * 0.56
        }
        val expectedPrice12 = (price * (1.0 + blendedMove12Pct / 100.0)).coerceAtLeast(price * 0.25)

        // 6. Breakout Energy % & Reversal / Fakeout Risk %
        var energy = 34.0
        if (tech.squeezeRelease) energy += 28.0 else if (tech.squeezeOn) energy += 18.0
        if (tech.rvol.isFinite() && tech.rvol >= 1.35) energy += 15.0 else if (tech.rvol.isFinite() && tech.rvol >= 1.10) energy += 8.0
        if (ichiValid && tech.ichimoku.kumoBreakoutFa.isNotBlank()) energy += 14.0
        if (tech.priceAction.bosBodyConfirmed) energy += 12.0
        if (er >= 0.42) energy += 10.0
        if (chop > 61.8 && !tech.squeezeOn) energy -= 14.0
        val breakoutEnergyPct = energy.roundToInt().coerceIn(8, 98)

        val kijunDist = strictIchi?.kijunDistAtr ?: tech.ichimoku.kijunDistAtr
        var revRisk = 22.0
        if (tech.priceAction.fakeoutWarningFa.isNotBlank()) revRisk += 26.0
        if (ichiValid && tech.ichimoku.flatKijunMagnet && kijunDist.isFinite() && abs(kijunDist) > 2.4) revRisk += 20.0
        if (tech.rsi14.isFinite() && (tech.rsi14 > 76.0 || tech.rsi14 < 24.0)) revRisk += 16.0
        if (tech.contradictionPenalty > 0.16) revRisk += 14.0
        if (ichiValid && tech.ichimoku.priceVsCloud == "INSIDE") revRisk += 10.0
        if (tech.priceAction.bosBodyConfirmed && ichiValid && tech.ichimoku.chikouOpenSpace) revRisk -= 12.0
        val reversalRiskPct = revRisk.roundToInt().coerceIn(8, 95)

        // 7. Build 3 Explicit Scenarios (BULL / BASE / BEAR)
        val cloudTopRef = if (ichiValid && tech.ichimoku.cloudTop > 0.0) max(tech.resistance, tech.ichimoku.cloudTop) else tech.resistance
        val bullTrigger = max(price * 1.002, min(upperMagnetPrice, cloudTopRef))
        val bullTargetRaw = when {
            plan.side == SignalDirection.LONG && plan.tp1 > price -> max(plan.tp1, upperMagnetPrice)
            upperMagnetPrice > price * 1.005 -> upperMagnetPrice + atr * 0.55
            else -> price + atr * 2.4
        }
        val bullTarget = max(bullTargetRaw, price + atr * 1.35)
        val bullMovePct = ((bullTarget - price) / price) * 100.0

        val kijunEquil = if (ichiValid) tech.ichimoku.kijun.takeIf { it > 0.0 } ?: tech.ema20 else tech.ema20
        val pocRef = if (tech.poc.isFinite() && tech.poc > 0.0) tech.poc else price
        val emaRef = if (tech.ema20.isFinite() && tech.ema20 > 0.0) tech.ema20 else price
        val kijunRef = if (kijunEquil.isFinite() && kijunEquil > 0.0) kijunEquil else price
        val baseTarget = ((pocRef + emaRef + kijunRef) / 3.0).coerceIn(price * 0.85, price * 1.15)
        val baseMovePct = ((baseTarget - price) / price) * 100.0

        val cloudBotRef = if (ichiValid && tech.ichimoku.cloudBot > 0.0) min(tech.support, tech.ichimoku.cloudBot) else tech.support
        val bearTrigger = min(price * 0.998, max(lowerMagnetPrice, cloudBotRef))
        val bearTargetRaw = when {
            plan.side == SignalDirection.SHORT && plan.tp1 in (price * 0.2)..price -> min(plan.tp1, lowerMagnetPrice)
            lowerMagnetPrice in (price * 0.2)..(price * 0.995) -> (lowerMagnetPrice - atr * 0.55).coerceAtLeast(price * 0.25)
            else -> (price - atr * 2.4).coerceAtLeast(price * 0.25)
        }
        val bearTarget = min(bearTargetRaw, (price - atr * 1.35).coerceAtLeast(price * 0.25))
        val bearMovePct = ((bearTarget - price) / price) * 100.0

        val scenarios = listOf(
            ForecastScenario(
                id = "BULL",
                titleFa = "سناریوی صعودی (شکست به بالا)",
                probabilityPct = bullPct,
                targetPrice = bullTarget,
                movePct = bullMovePct,
                triggerPrice = bullTrigger,
                triggerLabelFa = "تثبیت کندل بالای ${TechnicalBrainEngine.formatSmartPrice(bullTrigger)}"
            ),
            ForecastScenario(
                id = "BASE",
                titleFa = "سناریوی خنثی / تعادل رنج",
                probabilityPct = sidewaysPct,
                targetPrice = baseTarget,
                movePct = baseMovePct,
                triggerPrice = kijunRef,
                triggerLabelFa = "نوسان حول محور تعادل ${TechnicalBrainEngine.formatSmartPrice(kijunRef)}"
            ),
            ForecastScenario(
                id = "BEAR",
                titleFa = "سناریوی نزولی (شکست به پایین)",
                probabilityPct = bearPct,
                targetPrice = bearTarget,
                movePct = bearMovePct,
                triggerPrice = bearTrigger,
                triggerLabelFa = "بسته شدن کندل زیر ${TechnicalBrainEngine.formatSmartPrice(bearTrigger)}"
            )
        )

        // 8. Forecast Quality Grade (S / A / B / C)
        val domProb = max(bullPct, max(bearPct, sidewaysPct))
        val consensusAligned = dominantDirection != SignalDirection.NEUTRAL && consensus.direction == dominantDirection
        val tkAligned = ichiValid && (
            (dominantDirection == SignalDirection.LONG && tech.ichimoku.tenkan > tech.ichimoku.kijun) ||
                (dominantDirection == SignalDirection.SHORT && tech.ichimoku.tenkan < tech.ichimoku.kijun)
            )
        val cmfAligned = !tech.cmf20.isFinite() || (
            (dominantDirection == SignalDirection.LONG && tech.cmf20 >= -0.05) ||
                (dominantDirection == SignalDirection.SHORT && tech.cmf20 <= 0.05)
            )
        val clearStructure = ichiValid && tech.ichimoku.priceVsCloud != "INSIDE" &&
            tech.ichimoku.priceVsCloud != "UNKNOWN" && tech.ichimoku.chikouOpenSpace &&
            tkAligned && cmfAligned
        val superTrendAligned = (dominantDirection == SignalDirection.LONG && tech.supertrendDir > 0) ||
            (dominantDirection == SignalDirection.SHORT && tech.supertrendDir < 0)
        val signedKijunDist = if (!ichiValid || !kijunDist.isFinite()) 0.0 else when (dominantDirection) {
            SignalDirection.LONG -> kijunDist
            SignalDirection.SHORT -> -kijunDist
            SignalDirection.NEUTRAL -> 0.0
        }
        val signedEma20Dist = if (!tech.ema20.isFinite()) 0.0 else when (dominantDirection) {
            SignalDirection.LONG -> (price - tech.ema20) / atr
            SignalDirection.SHORT -> (tech.ema20 - price) / atr
            SignalDirection.NEUTRAL -> 0.0
        }
        val dirClosePos = when (dominantDirection) {
            SignalDirection.LONG -> tech.lastBarClosePos
            SignalDirection.SHORT -> 1.0 - tech.lastBarClosePos
            SignalDirection.NEUTRAL -> 0.5
        }
        val distToBoundary = when (dominantDirection) {
            SignalDirection.LONG -> (tech.resistance - price) / atr
            SignalDirection.SHORT -> (price - tech.support) / atr
            SignalDirection.NEUTRAL -> 9.0
        }
        val signedRet3Atr = if (!tech.ret3Atr.isFinite()) 0.0 else when (dominantDirection) {
            SignalDirection.LONG -> tech.ret3Atr
            SignalDirection.SHORT -> -tech.ret3Atr
            SignalDirection.NEUTRAL -> 0.0
        }
        val dirRsi = if (!tech.rsi14.isFinite()) 50.0 else when (dominantDirection) {
            SignalDirection.LONG -> tech.rsi14
            SignalDirection.SHORT -> 100.0 - tech.rsi14
            SignalDirection.NEUTRAL -> 50.0
        }
        val ppoAligned = !tech.ppoLine.isFinite() || (
            (dominantDirection == SignalDirection.LONG && tech.ppoLine > 0.0 && tech.ppoHist >= -0.18) ||
                (dominantDirection == SignalDirection.SHORT && tech.ppoLine < 0.0 && tech.ppoHist <= 0.18)
            )
        val activeImpulseOk = signedRet3Atr >= 0.32 && signedEma20Dist >= 0.55 && dirRsi >= 54.0
        val adxTrendOk = tech.adx14.isFinite() && tech.adx14 >= 20.0 && (tech.adx14 <= 36.0 || er >= 0.62)
        val triggerCandleOk = dirClosePos >= 0.45
        val channelEdgeOk = distToBoundary <= 0.70
        val kijunEscape = signedKijunDist >= 0.40
        val notClimaxExhausted = signedEma20Dist <= 2.45 || er >= 0.60
        val analogConfirmsS = analog.matchedCount < 5 ||
            (dominantDirection == SignalDirection.LONG && analog.bullishWinRatePct >= 42) ||
            (dominantDirection == SignalDirection.SHORT && analog.bullishWinRatePct <= 58)
        val analogNonConflict = analog.matchedCount < 5 ||
            (dominantDirection == SignalDirection.LONG && analog.bullishWinRatePct >= 35) ||
            (dominantDirection == SignalDirection.SHORT && analog.bullishWinRatePct <= 65)

        val forecastGrade = when {
            consensusAligned && clearStructure && superTrendAligned && ppoAligned && activeImpulseOk &&
                adxTrendOk && kijunEscape && triggerCandleOk && channelEdgeOk && notClimaxExhausted &&
                er >= 0.35 && chop <= 47.0 && analogConfirmsS &&
                domProb >= 56 && reversalRiskPct <= 46 && consensus.confidence0To100 >= 62.0 -> "S"
            consensusAligned && clearStructure && superTrendAligned && ppoAligned && activeImpulseOk &&
                adxTrendOk && triggerCandleOk && channelEdgeOk && er >= 0.32 && chop <= 48.0 &&
                analogNonConflict && notClimaxExhausted &&
                domProb >= 50 && reversalRiskPct <= 55 && consensus.confidence0To100 >= 54.0 -> "A"
            domProb >= 45 -> "B"
            else -> "C"
        }

        val masterCallFa = buildString {
            when (dominantDirection) {
                SignalDirection.LONG -> append("برتری صعودی کربن ($bullPct%) به سمت ${TechnicalBrainEngine.formatSmartPrice(bullTarget)}")
                SignalDirection.SHORT -> append("برتری نزولی کربن ($bearPct%) به سمت ${TechnicalBrainEngine.formatSmartPrice(bearTarget)}")
                SignalDirection.NEUTRAL -> append("بازار در فاز تراکم/تعادل (رنج $sidewaysPct%)؛ منتظر شکست سطوح کلیدی باشید")
            }
            if (tech.ichimoku.kumoBreakoutFa.isNotBlank()) append(" · ${tech.ichimoku.kumoBreakoutFa}")
            else if (tech.priceAction.fakeoutWarningFa.isNotBlank()) append(" · هشدار تله فیک‌اوت فعال است")
            else if (analog.matchedCount >= 3) append(" · تایید ${analog.matchedCount} الگوی تاریخی (${analog.bullishWinRatePct}% صعودی)")
        }

        return MasterMarketForecast(
            bullProbPct = bullPct,
            sidewaysProbPct = sidewaysPct,
            bearProbPct = bearPct,
            dominantDirection = dominantDirection,
            expectedMove6Pct = blendedMove6Pct,
            expectedMove12Pct = blendedMove12Pct,
            expectedPrice12 = expectedPrice12,
            upperMagnetPrice = upperMagnetPrice,
            upperMagnetLabelFa = upperMagnetLabelFa,
            lowerMagnetPrice = lowerMagnetPrice,
            lowerMagnetLabelFa = lowerMagnetLabelFa,
            breakoutEnergyPct = breakoutEnergyPct,
            reversalRiskPct = reversalRiskPct,
            forecastGrade = forecastGrade,
            masterCallFa = masterCallFa,
            scenarios = scenarios,
            analog = analog
        )
    }

    internal fun matchHistoricalAnalogs(bars: List<Candle>, fallbackAtr: Double): AnalogMatchSummary {
        val window = 10
        val fwdHorizon = 12
        val n = bars.size
        if (n < window + fwdHorizon + 12) {
            return AnalogMatchSummary(0, 0, 0.0, 0.0, 50, "تاریخچه کافی برای تطبیق الگو موجود نیست")
        }

        val atrSeries = StrictIndicatorMath.atrSeries(bars, 14)

        fun extractSignature(endIdx: Int): DoubleArray {
            val out = DoubleArray(window * 3)
            var k = 0
            for (i in (endIdx - window + 1)..endIdx) {
                val b = bars[i]
                val prevClose = if (i > 0) bars[i - 1].close else b.open
                val rawA = atrSeries.getOrNull(i)
                val a = (if (rawA != null && rawA.isFinite() && rawA > 0.0) rawA else fallbackAtr * 0.25).coerceAtLeast(1e-9)
                out[k++] = clamp((b.close - prevClose) / a, -3.0, 3.0)
                out[k++] = clamp((b.close - b.open) / b.range, -1.0, 1.0)
                out[k++] = clamp(((b.close - b.low) / b.range) - 0.5, -0.5, 0.5) * 2.0
            }
            return out
        }

        fun cosineSim(a: DoubleArray, b: DoubleArray): Double {
            var dot = 0.0; var na = 0.0; var nb = 0.0
            for (i in a.indices) { dot += a[i] * b[i]; na += a[i] * a[i]; nb += b[i] * b[i] }
            val denom = sqrt(na * nb)
            return if (denom > 1e-9) (dot / denom).coerceIn(-1.0, 1.0) else 0.0
        }

        val currentSig = extractSignature(n - 1)
        val minIdx = max(window, n - 250)
        val maxIdx = n - 1 - fwdHorizon - 1

        val candidates = ArrayList<AnalogHit>()
        for (idx in minIdx..maxIdx) {
            val sim = cosineSim(currentSig, extractSignature(idx))
            if (sim >= 0.35) {
                val baseClose = bars[idx].close.coerceAtLeast(1e-9)
                val fwd6 = ((bars[idx + 6].close - baseClose) / baseClose) * 100.0
                val fwd12 = ((bars[idx + fwdHorizon].close - baseClose) / baseClose) * 100.0
                candidates.add(AnalogHit(sim, fwd6, fwd12))
            }
        }

        if (candidates.isEmpty()) {
            return AnalogMatchSummary(0, 0, 0.0, 0.0, 50, "الگوی کندلی منحصربه‌فرد (مشابه مستقیم یافت نشد)")
        }

        val top = candidates.sortedByDescending { it.similarity }.take(8)
        val avgSimPct = (top.map { it.similarity }.average() * 100.0).roundToInt().coerceIn(35, 99)
        val med6 = median(top.map { it.fwd6Pct })
        val med12 = median(top.map { it.fwd12Pct })
        val bullWins = top.count { it.fwd12Pct > 0.0 }
        val bullWinPct = ((bullWins.toDouble() / top.size.toDouble()) * 100.0).roundToInt().coerceIn(0, 100)

        return AnalogMatchSummary(
            matchedCount = top.size,
            avgSimilarityPct = avgSimPct,
            medianFwd6Pct = med6,
            medianFwd12Pct = med12,
            bullishWinRatePct = bullWinPct,
            summaryFa = "${top.size} الگوی مشابه (شباهت $avgSimPct%) · میانه ۱۲ کندل بعد: ${"%+.2f".format(med12)}% ($bullWinPct% صعودی)"
        )
    }

    /**
     * Counts how many DISTINCT non-overlapping times the current 10-bar ATR-normalized
     * price-action signature repeated in closed historical bars (zero look-ahead),
     * paired with exact offline model dataset/regime statistics (never fabricated).
     */
    fun computeHistoricalRepeatStats(
        bars: List<Candle>,
        fallbackAtr: Double,
        direction: SignalDirection,
        histModel: HistoricalModelState? = null,
        histResult: HistoricalBrainResult? = null,
        radarModel: RadarModelState? = null,
        similarityThreshold: Double = 0.45,
        cooldownBars: Int = 6,
        maxLookbackBars: Int = 350
    ): HistoricalPatternRepeatStats {
        val window = 10
        val fwdHorizon = 12
        val n = bars.size
        val safeAtr = if (fallbackAtr.isFinite() && fallbackAtr > 0.0) fallbackAtr else {
            bars.lastOrNull()?.close?.coerceAtLeast(1e-9)?.times(0.01) ?: 1e-6
        }

        val regimeKey = histResult?.regimeKey.orEmpty()
        val regimeStat = if (histModel != null && regimeKey.isNotBlank() && regimeKey != "UNKNOWN") {
            histModel.regimes[regimeKey]?.takeIf { it.sampleCount > 0 }
        } else {
            null
        }
        val regimeSamples = regimeStat?.sampleCount ?: 0
        val regimeHitPct = regimeStat?.let { stat ->
            val raw = when (direction) {
                SignalDirection.SHORT -> stat.shortHitRate
                else -> stat.longHitRate
            }
            if (raw.isFinite()) (raw * 100.0).roundToInt().coerceIn(0, 100) else null
        }

        val histTotal = histModel?.metrics?.totalSamples?.coerceAtLeast(0) ?: 0
        val histSyms = histModel?.metrics?.symbolsTrained?.coerceAtLeast(0) ?: 0
        val radarTotal = radarModel?.metrics?.totalSamples?.coerceAtLeast(0) ?: 0
        val radarSyms = radarModel?.metrics?.symbolsTrained?.coerceAtLeast(0) ?: 0

        val offlineModelNoteFa = when {
            regimeSamples > 0 -> {
                val hitTxt = if (regimeHitPct != null) " · نرخ هم‌جهت $regimeHitPct٪" else ""
                "مدل آفلاین (رژیم مشابه $regimeKey): $regimeSamples بار$hitTxt"
            }
            histTotal > 0 -> {
                val fmtTotal = "%,d".format(java.util.Locale.US, histTotal)
                "مدل آفلاین تاریخی: $fmtTotal نمونه ($histSyms ارز) · جدول تفکیک حالت در JSON موجود نیست"
            }
            radarTotal > 0 -> {
                val fmtRadar = "%,d".format(java.util.Locale.US, radarTotal)
                "مدل آفلاین رادار: $fmtRadar نمونه ($radarSyms ارز)"
            }
            else -> "مدل آفلاین رادار/تاریخی بدون نمونهٔ تفکیک‌شده (۰ بار)"
        }

        val minIdx = max(window, n - maxLookbackBars)
        val maxIdx = n - 1 - fwdHorizon - 1
        if (n < window + fwdHorizon + 12 || maxIdx < minIdx) {
            return HistoricalPatternRepeatStats(
                repeatCount = 0,
                barsScanned = 0,
                avgSimilarityPct = 0,
                alignedWinRatePct = 0,
                alignedDirection = direction,
                medianFwd12Pct = Double.NaN,
                regimeKey = regimeKey,
                regimeSampleCount = regimeSamples,
                regimeHitRatePct = regimeHitPct,
                offlineHistTotalSamples = histTotal,
                offlineHistSymbolsCount = histSyms,
                offlineRadarTotalSamples = radarTotal,
                offlineRadarSymbolsCount = radarSyms,
                badgeTextFa = "تاریخچه کافی برای شمارش تکرار نیست",
                summaryFa = "تاریخچه کافی برای شمارش تکرار این حالت موجود نیست · $offlineModelNoteFa",
                offlineModelNoteFa = offlineModelNoteFa
            )
        }

        val atrSeries = StrictIndicatorMath.atrSeries(bars, 14)

        fun extractSignature(endIdx: Int): DoubleArray {
            val out = DoubleArray(window * 3)
            var k = 0
            for (i in (endIdx - window + 1)..endIdx) {
                val b = bars[i]
                val prevClose = if (i > 0) bars[i - 1].close else b.open
                val rawA = atrSeries.getOrNull(i)
                val a = (if (rawA != null && rawA.isFinite() && rawA > 0.0) rawA else safeAtr * 0.25).coerceAtLeast(1e-9)
                val range = b.range.coerceAtLeast(1e-9)
                out[k++] = clamp((b.close - prevClose) / a, -3.0, 3.0)
                out[k++] = clamp((b.close - b.open) / range, -1.0, 1.0)
                out[k++] = clamp(((b.close - b.low) / range) - 0.5, -0.5, 0.5) * 2.0
            }
            return out
        }

        fun cosineSim(a: DoubleArray, b: DoubleArray): Double {
            var dot = 0.0
            var na = 0.0
            var nb = 0.0
            for (i in a.indices) {
                dot += a[i] * b[i]
                na += a[i] * a[i]
                nb += b[i] * b[i]
            }
            val denom = sqrt(na * nb)
            return if (denom > 1e-9) (dot / denom).coerceIn(-1.0, 1.0) else 0.0
        }

        val currentSig = extractSignature(n - 1)
        val barsScanned = (maxIdx - minIdx + 1).coerceAtLeast(0)

        data class IndexedAnalog(val idx: Int, val similarity: Double, val fwd12Pct: Double)
        val rawHits = ArrayList<IndexedAnalog>()
        for (idx in minIdx..maxIdx) {
            val sim = cosineSim(currentSig, extractSignature(idx))
            if (sim.isFinite() && sim >= similarityThreshold) {
                val baseClose = bars[idx].close.coerceAtLeast(1e-9)
                val fwd12 = ((bars[idx + fwdHorizon].close - baseClose) / baseClose) * 100.0
                if (fwd12.isFinite()) {
                    rawHits.add(IndexedAnalog(idx, sim, fwd12))
                }
            }
        }

        // Greedy non-overlapping episode deduplication by descending similarity
        val distinct = ArrayList<IndexedAnalog>()
        for (hit in rawHits.sortedByDescending { it.similarity }) {
            if (distinct.none { abs(it.idx - hit.idx) < cooldownBars }) {
                distinct.add(hit)
            }
        }

        val repeatCount = distinct.size
        if (repeatCount == 0) {
            return HistoricalPatternRepeatStats(
                repeatCount = 0,
                barsScanned = barsScanned,
                avgSimilarityPct = 0,
                alignedWinRatePct = 0,
                alignedDirection = direction,
                medianFwd12Pct = Double.NaN,
                regimeKey = regimeKey,
                regimeSampleCount = regimeSamples,
                regimeHitRatePct = regimeHitPct,
                offlineHistTotalSamples = histTotal,
                offlineHistSymbolsCount = histSyms,
                offlineRadarTotalSamples = radarTotal,
                offlineRadarSymbolsCount = radarSyms,
                badgeTextFa = "تکرار در تاریخ ارز: ۰ بار (در $barsScanned کندل)",
                summaryFa = "در $barsScanned کندل اخیر این ارز تکرار مشابهی یافت نشد (۰ بار) · $offlineModelNoteFa",
                offlineModelNoteFa = offlineModelNoteFa
            )
        }

        val avgSimPct = (distinct.map { it.similarity }.average() * 100.0).roundToInt().coerceIn(0, 99)
        val med12 = median(distinct.map { it.fwd12Pct })
        val wins = when (direction) {
            SignalDirection.SHORT -> distinct.count { it.fwd12Pct < 0.0 }
            else -> distinct.count { it.fwd12Pct > 0.0 }
        }
        val winRatePct = ((wins.toDouble() / repeatCount.toDouble()) * 100.0).roundToInt().coerceIn(0, 100)
        val winLabel = when (direction) {
            SignalDirection.SHORT -> "نزولی"
            SignalDirection.LONG -> "صعودی"
            SignalDirection.NEUTRAL -> "صعودی"
        }

        return HistoricalPatternRepeatStats(
            repeatCount = repeatCount,
            barsScanned = barsScanned,
            avgSimilarityPct = avgSimPct,
            alignedWinRatePct = winRatePct,
            alignedDirection = direction,
            medianFwd12Pct = med12,
            regimeKey = regimeKey,
            regimeSampleCount = regimeSamples,
            regimeHitRatePct = regimeHitPct,
            offlineHistTotalSamples = histTotal,
            offlineHistSymbolsCount = histSyms,
            offlineRadarTotalSamples = radarTotal,
            offlineRadarSymbolsCount = radarSyms,
            badgeTextFa = "تکرار در تاریخ ارز: $repeatCount بار (در $barsScanned کندل · $winRatePct٪ $winLabel)",
            summaryFa = "این حالت $repeatCount بار در $barsScanned کندل تاریخچه تکرار شده (شباهت $avgSimPct٪ · میانه ۱۲ کندل بعد: ${"%+.2f".format(java.util.Locale.US, med12)}% · $winRatePct٪ $winLabel) · $offlineModelNoteFa",
            offlineModelNoteFa = offlineModelNoteFa
        )
    }

    private fun selectUpperMagnet(price: Double, atr: Double, tech: TechnicalBrainResult): Pair<Double, String> {
        val candidates = mutableListOf<Pair<Double, String>>()
        val minDist = atr * 0.45
        if (tech.resistance > price + minDist) candidates.add(tech.resistance to "مقاومت ساختاری")
        if (tech.vah.isFinite() && tech.vah > price + minDist) candidates.add(tech.vah to "سقف ناحیه ارزش (VAH)")
        if (tech.ichimoku.valid && tech.ichimoku.cloudTop > price + minDist) candidates.add(tech.ichimoku.cloudTop to "سقف ابر کومو")
        if (tech.ichimoku.valid && tech.ichimoku.kijun > price + minDist) candidates.add(tech.ichimoku.kijun to "کیجون-سن ایچیموکو")
        tech.orderBlocks.filter { !it.isBullish && !it.mitigated && it.low > price + minDist }
            .minByOrNull { it.low }
            ?.let { candidates.add(it.low to "اردربلاک عرضه (Bearish OB)") }
        tech.fvgs.filter { !it.isBullish && !it.filled && it.bottom > price + minDist }
            .minByOrNull { it.bottom }
            ?.let { candidates.add(it.bottom to "گپ FVG نزولی") }
        return candidates.minByOrNull { it.first } ?: ((price + atr * 2.2) to "گسترش نوسانی ATR+")
    }

    private fun selectLowerMagnet(price: Double, atr: Double, tech: TechnicalBrainResult): Pair<Double, String> {
        val candidates = mutableListOf<Pair<Double, String>>()
        val minDist = atr * 0.45
        if (tech.support in (price * 0.2)..(price - minDist)) candidates.add(tech.support to "حمایت ساختاری")
        if (tech.valPrice.isFinite() && tech.valPrice in (price * 0.2)..(price - minDist)) candidates.add(tech.valPrice to "کف ناحیه ارزش (VAL)")
        if (tech.ichimoku.valid && tech.ichimoku.cloudBot in (price * 0.2)..(price - minDist)) candidates.add(tech.ichimoku.cloudBot to "کف ابر کومو")
        if (tech.ichimoku.valid && tech.ichimoku.kijun in (price * 0.2)..(price - minDist)) candidates.add(tech.ichimoku.kijun to "کیجون-سن ایچیموکو")
        tech.orderBlocks.filter { it.isBullish && !it.mitigated && it.high in (price * 0.2)..(price - minDist) }
            .maxByOrNull { it.high }
            ?.let { candidates.add(it.high to "اردربلاک تقاضا (Bullish OB)") }
        tech.fvgs.filter { it.isBullish && !it.filled && it.top in (price * 0.2)..(price - minDist) }
            .maxByOrNull { it.top }
            ?.let { candidates.add(it.top to "گپ FVG صعودی") }
        return candidates.maxByOrNull { it.first } ?: ((price - atr * 2.2).coerceAtLeast(price * 0.25) to "گسترش نوسانی ATR-")
    }

    private fun median(values: List<Double>): Double {
        if (values.isEmpty()) return 0.0
        val sorted = values.sorted()
        val m = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[m] else (sorted[m - 1] + sorted[m]) * 0.5
    }
}

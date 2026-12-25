package com.stormsignal.app.domain.engine

import com.stormsignal.app.domain.model.AnalogMatchSummary
import com.stormsignal.app.domain.model.BacktestResult
import com.stormsignal.app.domain.model.BacktestTrade
import com.stormsignal.app.domain.model.Candle
import com.stormsignal.app.domain.model.EngineHealthStatus
import com.stormsignal.app.domain.model.FairValueGap
import com.stormsignal.app.domain.model.FutureProjectionPoint
import com.stormsignal.app.domain.model.IndicatorValidityStatus
import com.stormsignal.app.domain.model.MasterMarketForecast
import com.stormsignal.app.domain.model.OrderBlock
import com.stormsignal.app.domain.model.SignalDirection
import com.stormsignal.app.domain.model.SubEngineResult
import com.stormsignal.app.domain.model.TechnicalBrainResult
import com.stormsignal.app.domain.model.TechnicalSetupType
import com.stormsignal.app.domain.model.TimeframeAlignment
import com.stormsignal.app.domain.model.TradePlan
import com.stormsignal.app.domain.model.UnifiedConsensus
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * 16-Engine Professor TechnicalBrain (Phase 2 — Strict Parity & 3-Setup Architecture).
 *
 * - Strictly runs on closedBars (non-repainting) with ZERO legacy IndicatorMath dependency.
 * - Classifies 3 specialized setups: BREAKOUT, PULLBACK, PRE_MOVE_COIL (VCP/Squeeze).
 * - Preserves strict fail-closed integrity when ATR or core indicators are invalid.
 */
object TechnicalBrainEngine {

    private fun clamp(v: Double, lo: Double, hi: Double): Double =
        StrictIndicatorMath.clampOrNull(v, lo, hi) ?: Double.NaN

    fun analyze(
        closedBars: List<Candle>,
        includeAnalogs: Boolean = true,
        sourceTimeframe: String = "4h"
    ): TechnicalBrainResult {
        require(closedBars.size >= 30) { "حداقل ۳۰ کندل بسته برای تحلیل تکنیکال لازم است." }
        val n = closedBars.size
        val closes = closedBars.map { it.close }
        val last = closedBars.last()
        val price = last.close

        val ema20Reading = StrictIndicatorMath.ema(closes, 20)
        val ema20Valid = ema20Reading.isValid
        val ema20Series = if (ema20Valid) StrictIndicatorMath.emaSeries(closes, 20).map { it ?: Double.NaN } else emptyList()

        val ema50Reading = StrictIndicatorMath.ema(closes, 50)
        val ema50Valid = ema50Reading.isValid
        val ema50Series = if (ema50Valid) StrictIndicatorMath.emaSeries(closes, 50).map { it ?: Double.NaN } else emptyList()

        val ema200Reading = StrictIndicatorMath.ema(closes, 200)
        val ema200Valid = ema200Reading.isValid
        val ema200Series = if (ema200Valid) StrictIndicatorMath.emaSeries(closes, 200).map { it ?: Double.NaN } else emptyList()

        val vwapWindow = min(48, n)
        val vwapReading = StrictIndicatorMath.rollingVwap(closedBars, vwapWindow)
        val vwapValid = vwapReading.isValid
        val vwapSeries = StrictIndicatorMath.rollingVwapSeries(closedBars, vwapWindow).map { it ?: Double.NaN }

        val rsiSeriesStrict = StrictIndicatorMath.rsiSeries(closes, 14)
        val rsiReading = StrictIndicatorMath.rsi(closes, 14)
        val atrReading = StrictIndicatorMath.atr(closedBars, 14)
        val atrSeries = StrictIndicatorMath.atrSeries(closedBars, 14)
        val adxReading = StrictIndicatorMath.adx(closedBars, 14)
        val adxValid = adxReading.isValid
        val macdReading = StrictIndicatorMath.macd(closes, 12, 26, 9)
        val macdValid = macdReading.isValid
        val macdSeries = StrictIndicatorMath.macdSeries(closes, 12, 26, 9)
        val bbSeries = StrictIndicatorMath.bollingerSeries(closes, 20, 2.0)
        val squeezeSeries = StrictIndicatorMath.squeezeSeries(closedBars, 20, 2.0, 1.5)
        val stSeries = StrictIndicatorMath.supertrendSeries(closedBars, 10, 3.0)
        val obvSeries = StrictIndicatorMath.obvSeries(closedBars)
        val vpReading = StrictIndicatorMath.volumeProfile(closedBars, min(96, n), 24)
        val vpValid = vpReading.isValid
        val vp = vpReading.value
        val pivots = StrictIndicatorMath.confirmedPivots(closedBars, 3, 3)

        val ema20 = ema20Reading.value ?: Double.NaN
        val ema50 = ema50Reading.value ?: Double.NaN
        val ema200 = ema200Reading.value ?: Double.NaN
        val vwap = vwapReading.value ?: Double.NaN
        val rsi14 = rsiReading.value ?: Double.NaN
        val atrRaw = atrReading.value
        val atrValid = atrRaw != null && atrRaw.isFinite() && atrRaw > 0.0
        val atr14 = if (atrValid) atrRaw!! else Double.NaN
        val atrPct = if (atrValid && price > 0.0) (atr14 / price) * 100.0 else Double.NaN
        val adx14 = adxReading.value?.adx ?: Double.NaN
        val plusDi = adxReading.value?.plusDi ?: Double.NaN
        val minusDi = adxReading.value?.minusDi ?: Double.NaN
        val macdHist = macdReading.value?.histogram ?: Double.NaN
        val prevMacdHist = macdReading.value?.prevHistogram ?: Double.NaN
        val prev2MacdHist = if (macdValid && n >= 3) (macdSeries.histogram[n - 3] ?: prevMacdHist) else prevMacdHist
        val supertrendDir = stSeries.direction.lastOrNull() ?: 0
        val supertrendLine = stSeries.line.lastOrNull() ?: Double.NaN
        val tsiReading = StrictIndicatorMath.tsi(closes, 25, 13)
        val uoReading = StrictIndicatorMath.ultimateOscillator(closedBars, 7, 14, 28)
        val cmfReading = StrictIndicatorMath.cmf(closedBars, 20)
        val mfiReading = StrictIndicatorMath.mfi(closedBars, 14)
        val rvolReading = StrictIndicatorMath.relativeVolume(closedBars, 20)
        val vcrReading = StrictIndicatorMath.volatilityContractionRatio(closedBars, 5, 20)

        val tsiVal = tsiReading.value ?: Double.NaN
        val uoVal = uoReading.value ?: Double.NaN
        val cmf20 = cmfReading.value ?: Double.NaN
        val mfi14 = mfiReading.value ?: Double.NaN
        val rvol = rvolReading.value ?: Double.NaN
        val vcr = vcrReading.value ?: Double.NaN
        val volConfirmStatus = PriceActionEventDetector.resolveVolumeStatus(
            rvolReading.value,
            PriceActionEventDetector.RVOL_CONFIRM_THRESHOLD
        )
        val bbWidthPct = bbSeries.widthPct.lastOrNull() ?: Double.NaN

        val lastSq = squeezeSeries.lastOrNull()
        val squeezeNow = lastSq?.squeezeOn == true
        val squeezeRelease = lastSq?.squeezeRelease == true
        val squeezeDuration = lastSq?.squeezeDuration ?: 0

        // Support / Resistance from confirmed pivots + recent window
        val pivotHighs = pivots.filter { it.isHigh }
        val pivotLows = pivots.filter { !it.isHigh }
        val recentSlice = closedBars.takeLast(min(60, n))
        val rangeHigh = recentSlice.maxOf { it.high }
        val rangeLow = recentSlice.minOf { it.low }
        val resistance = pivotHighs.filter { it.price >= price * 0.992 }.minByOrNull { it.price }?.price ?: rangeHigh
        val support = pivotLows.filter { it.price <= price * 1.008 }.maxByOrNull { it.price }?.price ?: rangeLow

        // --- 1. Dow Structure (BOS / CHoCH + Structural Slope) ---
        val lastTwoHighs = pivotHighs.takeLast(2)
        val lastTwoLows = pivotLows.takeLast(2)
        val ema50Prev12 = if (ema50Valid && ema50Series.size >= 62) ema50Series[n - 12] else Double.NaN
        val ema50SlopeAtr = if (atrValid && ema50Valid && ema50Prev12.isFinite()) (ema50 - ema50Prev12) / atr14 else 0.0
        val dowSigned: Double
        val bosChochFa: String
        if (lastTwoHighs.size == 2 && lastTwoLows.size == 2) {
            val hh = lastTwoHighs[1].price > lastTwoHighs[0].price
            val hl = lastTwoLows[1].price > lastTwoLows[0].price
            val lh = lastTwoHighs[1].price < lastTwoHighs[0].price
            val ll = lastTwoLows[1].price < lastTwoLows[0].price
            val brokeUp = price > lastTwoHighs[1].price
            val brokeDown = price < lastTwoLows[1].price
            val slopeAdj = tanh(ema50SlopeAtr * 0.35) * 0.14
            when {
                brokeUp && hl -> {
                    dowSigned = clamp(0.84 + slopeAdj, 0.55, 0.96)
                    bosChochFa = "شکست ساختاری صعودی (Bullish BOS)"
                }
                brokeDown && lh -> {
                    dowSigned = clamp(-0.84 + slopeAdj, -0.96, -0.55)
                    bosChochFa = "شکست ساختاری نزولی (Bearish BOS)"
                }
                hh && hl -> {
                    dowSigned = clamp(0.62 + slopeAdj, 0.35, 0.85)
                    bosChochFa = "ساختار صعودی (HH + HL)"
                }
                lh && ll -> {
                    dowSigned = clamp(-0.62 + slopeAdj, -0.85, -0.35)
                    bosChochFa = "ساختار نزولی (LH + LL)"
                }
                brokeUp -> {
                    dowSigned = clamp(0.52 + slopeAdj, 0.25, 0.78)
                    bosChochFa = "تغییر کاراکتر صعودی (Bullish CHoCH)"
                }
                brokeDown -> {
                    dowSigned = clamp(-0.52 + slopeAdj, -0.78, -0.25)
                    bosChochFa = "تغییر کاراکتر نزولی (Bearish CHoCH)"
                }
                else -> {
                    dowSigned = clamp(slopeAdj * 1.6, -0.30, 0.30)
                    bosChochFa = "تراکم و رنج ساختاری"
                }
            }
        } else {
            val refEma = if (ema50Valid && ema50.isFinite()) ema50 else if (ema20Valid && ema20.isFinite()) ema20 else price
            dowSigned = if (atrValid) tanh((price - refEma) / (atr14 * 2.4)) * 0.62 else 0.0
            bosChochFa = if (!atrValid) "ATR نامعتبر — ساختار بدون نرمال‌سازی"
            else if (dowSigned > 0.15) "تمایل ساختاری صعودی"
            else if (dowSigned < -0.15) "تمایل ساختاری نزولی"
            else "ساختار خنثی"
        }

        // --- 2. SMC Order Blocks ---
        val orderBlocks = if (atrValid) detectOrderBlocks(closedBars, atrSeries) else emptyList()
        val activeBullOb = orderBlocks.filter { it.isBullish && !it.mitigated && it.low <= price * 1.015 }
            .minByOrNull { abs(price - it.mid) }
        val activeBearOb = orderBlocks.filter { !it.isBullish && !it.mitigated && it.high >= price * 0.985 }
            .minByOrNull { abs(price - it.mid) }
        val bullObDistAtr = if (atrValid) activeBullOb?.let { abs(price - it.mid) / atr14 } ?: 99.0 else 99.0
        val bearObDistAtr = if (atrValid) activeBearOb?.let { abs(price - it.mid) / atr14 } ?: 99.0 else 99.0
        val bullObBounce = atrValid && activeBullOb != null && bullObDistAtr < 1.8 && (last.isBull || last.lowerWick > last.body)
        val bearObReject = atrValid && activeBearOb != null && bearObDistAtr < 1.8 && (!last.isBull || last.upperWick > last.body)
        val obSigned = if (!atrValid) Double.NaN else when {
            bullObDistAtr < 1.8 && bullObDistAtr < bearObDistAtr ->
                clamp(0.55 + (1.8 - bullObDistAtr) * 0.14 + (if (bullObBounce) 0.18 else 0.0), 0.30, 0.90)
            bearObDistAtr < 1.8 && bearObDistAtr < bullObDistAtr ->
                -clamp(0.55 + (1.8 - bearObDistAtr) * 0.14 + (if (bearObReject) 0.18 else 0.0), 0.30, 0.90)
            activeBullOb != null && activeBearOb == null -> 0.28
            activeBearOb != null && activeBullOb == null -> -0.28
            else -> 0.0
        }

        // --- 3. SMC Fair Value Gaps ---
        val fvgs = if (atrValid) detectFvgs(closedBars, atrSeries) else emptyList()
        var bullFvgWeight = 0.0
        var bearFvgWeight = 0.0
        var unmitBullFvgs = 0
        var unmitBearFvgs = 0
        if (atrValid) {
            for (fvg in fvgs) {
                if (fvg.filled) continue
                val mid = (fvg.top + fvg.bottom) * 0.5
                val w = 1.0 / (1.0 + (abs(price - mid) / atr14) * 0.45)
                if (fvg.isBullish) { unmitBullFvgs++; bullFvgWeight += w }
                else { unmitBearFvgs++; bearFvgWeight += w }
            }
        }
        val fvgSigned = if (atrValid) clamp((bullFvgWeight - bearFvgWeight) * 0.42, -0.82, 0.82) else Double.NaN

        // --- 4. SMC Liquidity Sweeps (3-Bar Lookback) ---
        var sweepSigned = 0.0
        var sweepDetail = "بدون جاروی نقدینگی فعال"
        val sweepLookback = min(3, n - 22)
        if (sweepLookback >= 1) {
            for (offset in 0 until sweepLookback) {
                val idx = n - 1 - offset
                val priorHigh = closedBars.subList(max(0, idx - 20), idx).maxOf { it.high }
                val priorLow = closedBars.subList(max(0, idx - 20), idx).minOf { it.low }
                val bar = closedBars[idx]
                val decay = when (offset) { 0 -> 1.0; 1 -> 0.78; else -> 0.56 }
                val isBullSwp = bar.low < priorLow && bar.close > priorLow && bar.lowerWick > bar.body * 0.55
                val isBearSwp = bar.high > priorHigh && bar.close < priorHigh && bar.upperWick > bar.body * 0.55
                if (isBullSwp && !isBearSwp) {
                    sweepSigned = 0.84 * decay
                    sweepDetail = if (offset == 0) "جاروی کف و بازگشت صعودی فوری" else "جاروی کف تاییدشده ($offset کندل قبل)"
                    break
                } else if (isBearSwp && !isBullSwp) {
                    sweepSigned = -0.84 * decay
                    sweepDetail = if (offset == 0) "جاروی سقف و ریجکت نزولی فوری" else "جاروی سقف تاییدشده ($offset کندل قبل)"
                    break
                }
            }
        }

        // --- 5. Trend-Aware Premium / Discount ---
        val posInRange = if (rangeHigh > rangeLow) (price - rangeLow) / (rangeHigh - rangeLow) else 0.5
        val strongBullTrend = ema20Valid && ema50Valid && adxValid &&
            ema20 > ema50 && (!ema200Valid || ema50 > ema200) && adx14 >= 19.0 && plusDi > minusDi
        val strongBearTrend = ema20Valid && ema50Valid && adxValid &&
            ema20 < ema50 && (!ema200Valid || ema50 < ema200) && adx14 >= 19.0 && minusDi > plusDi
        val pdSigned = when {
            strongBullTrend -> when {
                posInRange < 0.42 -> 0.74
                posInRange < 0.72 -> 0.44
                posInRange < 0.92 -> 0.22
                else -> 0.06
            }
            strongBearTrend -> when {
                posInRange > 0.58 -> -0.74
                posInRange > 0.28 -> -0.44
                posInRange > 0.08 -> -0.22
                else -> -0.06
            }
            else -> clamp((0.5 - posInRange) * 1.10, -0.65, 0.65)
        }

        // --- 6. Volume Profile (POC / VAH / VAL) ---
        val pocVal = vp?.poc ?: Double.NaN
        val vahVal = vp?.vah ?: Double.NaN
        val valPriceVal = vp?.valPrice ?: Double.NaN
        val vpSigned = if (vpValid && vp != null && atrValid) {
            val pocAtr = (price - vp.poc) / atr14
            when {
                price > vp.vah && dowSigned >= 0.0 -> clamp(0.55 + tanh(pocAtr * 0.3) * 0.25, 0.35, 0.82)
                price < vp.valPrice && dowSigned <= 0.0 -> -clamp(0.55 + tanh(abs(pocAtr) * 0.3) * 0.25, 0.35, 0.82)
                else -> clamp(tanh(pocAtr * 0.55) * 0.50, -0.55, 0.55)
            }
        } else Double.NaN

        // --- 7. Wyckoff Phase ---
        val cmfValidVal = cmfReading.value
        val rvolValidVal = rvolReading.value
        val (wyckoffSigned, wyckoffPhaseFa) = when {
            ema50SlopeAtr > 0.42 && ema20Valid && price > ema20 && (cmfValidVal != null && cmfValidVal > 0.03) -> 0.76 to "فاز صعودی (Markup)"
            ema50SlopeAtr < -0.42 && ema20Valid && price < ema20 && (cmfValidVal != null && cmfValidVal < -0.03) -> -0.76 to "فاز نزولی (Markdown)"
            posInRange < 0.38 && (cmfValidVal != null && cmfValidVal > 0.04) && (squeezeNow || (rvolValidVal != null && rvolValidVal >= 1.15)) -> 0.60 to "انباشت هوشمند (Accumulation)"
            posInRange > 0.62 && (cmfValidVal != null && cmfValidVal < -0.04) && (squeezeNow || (rvolValidVal != null && rvolValidVal >= 1.15)) -> -0.60 to "توزیع هوشمند (Distribution)"
            ema50SlopeAtr > 0.14 -> 0.36 to "بازانباشت (Re-Accumulation)"
            ema50SlopeAtr < -0.14 -> -0.36 to "بازتوزیع (Re-Distribution)"
            else -> 0.0 to "فاز تعادل و رنج"
        }

        // --- 8. Momentum RSI + Divergence + TSI + UO ---
        val rsiValidVal = rsiReading.value
        val rsiDiv = detectRsiDivergence(closedBars, rsiSeriesStrict, strongBullTrend, strongBearTrend)
        val rsiBase: Double? = rsiValidVal?.let { rv ->
            when {
                strongBullTrend -> when {
                    rv in 44.0..74.0 -> 0.58
                    rv in 74.0..83.0 -> 0.28
                    rv > 83.0 -> -0.15
                    else -> -0.22
                }
                strongBearTrend -> when {
                    rv in 26.0..56.0 -> -0.58
                    rv in 17.0..26.0 -> -0.28
                    rv < 17.0 -> 0.15
                    else -> 0.22
                }
                else -> StrictIndicatorMath.clampOrNull((rv - 50.0) / 30.0, -0.72, 0.72)
            }
        }
        val tsiNorm = tsiReading.value?.let { StrictIndicatorMath.clampOrNull(it / 42.0, -1.0, 1.0) }
        val uoNorm = uoReading.value?.let { StrictIndicatorMath.clampOrNull((it - 50.0) / 26.0, -1.0, 1.0) }
        val rsiSigned: Double = weightedAverageStrict(
            listOf(rsiBase to 0.42, rsiDiv to 0.32, tsiNorm to 0.16, uoNorm to 0.10),
            lo = -0.95,
            hi = 0.95
        ) ?: Double.NaN
        val rsiEngineValid = rsiSigned.isFinite()

        // --- 9. Trend EMA Ribbon + Supertrend ---
        var emaScore = 0.0
        var emaWeight = 0.0
        if (ema20Valid) { emaScore += if (price > ema20) 0.20 else -0.20; emaWeight += 0.20 }
        if (ema20Valid && ema50Valid) { emaScore += if (ema20 > ema50) 0.25 else -0.25; emaWeight += 0.25 }
        if (ema50Valid && ema200Valid) { emaScore += if (ema50 > ema200) 0.23 else -0.23; emaWeight += 0.23 }
        if (supertrendDir != 0) {
            val stDistAtr = if (atrValid && supertrendLine.isFinite()) tanh((price - supertrendLine) / (atr14 * 1.6)) else 0.0
            emaScore += supertrendDir * 0.20 + stDistAtr * 0.12
            emaWeight += 0.32
        }
        val emaRibbonSigned = if (emaWeight > 0.0) clamp(emaScore / emaWeight, -1.0, 1.0) else Double.NaN

        // --- 10. MACD Impulse & Acceleration ---
        val macdSigned: Double = if (macdValid && macdHist.isFinite() && atrValid) {
            val macdNorm = tanh(macdHist / (atr14 * 0.42))
            val macdAccel1 = if (prevMacdHist.isFinite()) tanh((macdHist - prevMacdHist) / (atr14 * 0.22)) else 0.0
            val macdAccel2 = if (prev2MacdHist.isFinite()) tanh((macdHist - prev2MacdHist) / (atr14 * 0.35)) else 0.0
            clamp(macdNorm * 0.58 + macdAccel1 * 0.26 + macdAccel2 * 0.16, -0.95, 0.95)
        } else Double.NaN

        // --- 11. Orderflow / Delta + CMF + MFI + OBV ---
        val deltaSlice = closedBars.takeLast(5)
        val rawDeltaVolSum = deltaSlice.sumOf { if (it.volume.isFinite() && it.volume > 0.0) it.volume else 0.0 }
        val hasVolFlow = rawDeltaVolSum > 1e-9
        val obvEma20 = if (hasVolFlow && obvSeries.size >= 20) StrictIndicatorMath.emaSeriesNullable(obvSeries, 20) else emptyList()
        val lastObv = obvSeries.lastOrNull()
        val lastObvEma = obvEma20.lastOrNull()
        val obvDir: Double? = if (hasVolFlow && lastObv != null && lastObvEma != null && lastObv.isFinite() && lastObvEma.isFinite()) {
            tanh((lastObv - lastObvEma) / (rawDeltaVolSum * 1.4)) * 0.65
        } else null
        val intrabarDelta: Double? = if (hasVolFlow) {
            val nonFlatSum = deltaSlice.sumOf { if ((it.high - it.low) > 1e-12 && it.volume.isFinite() && it.volume > 0.0) it.volume else 0.0 }
            if (nonFlatSum > 1e-9) {
                deltaSlice.sumOf {
                    val rawR = it.high - it.low
                    if (rawR > 1e-12 && it.volume.isFinite() && it.volume > 0.0) ((it.close - it.open) / rawR) * it.volume else 0.0
                } / nonFlatSum
            } else null
        } else null
        val mfiNorm = mfiReading.value?.let { StrictIndicatorMath.clampOrNull((it - 50.0) / 34.0, -1.0, 1.0) }
        val cmfNorm = cmfReading.value?.let { StrictIndicatorMath.clampOrNull(it * 3.0, -1.0, 1.0) }
        val orderflowSigned: Double = weightedAverageStrict(
            listOf(cmfNorm to 0.36, intrabarDelta to 0.24, mfiNorm to 0.22, obvDir to 0.18),
            lo = -0.95,
            hi = 0.95
        ) ?: Double.NaN
        val orderflowValid = orderflowSigned.isFinite()

        // --- 12. Volatility / TTM Keltner Squeeze ---
        val squeezeEngineValid = lastSq != null && macdValid && macdHist.isFinite()
        val squeezeSigned: Double = if (squeezeEngineValid) {
            val momTurn = if (prevMacdHist.isFinite()) macdHist - prevMacdHist else 0.0
            val momDir = when {
                macdHist > 0.0 && momTurn >= 0.0 -> 1.0
                macdHist < 0.0 && momTurn <= 0.0 -> -1.0
                momTurn > 0.0 -> 0.55
                else -> -0.55
            }
            val durBoost = StrictIndicatorMath.clampOrNull(squeezeDuration / 8.0, 0.0, 0.30) ?: 0.0
            val highRvol = rvolValidVal != null && rvolValidVal >= 1.15
            when {
                squeezeRelease && highRvol -> momDir * (0.76 + durBoost * 0.6)
                squeezeRelease -> momDir * (0.54 + durBoost * 0.4)
                squeezeNow -> momDir * (0.18 + durBoost * 0.35)
                else -> momDir * 0.15
            }
        } else Double.NaN

        // --- 13. Structural S/R Zones ---
        val distToResAtr = if (atrValid) (resistance - price) / atr14 else Double.NaN
        val distToSupAtr = if (atrValid) (price - support) / atr14 else Double.NaN
        val bullReact = if (last.isBull || last.lowerWick > last.body) 1.0 else 0.45
        val bearReact = if (!last.isBull || last.upperWick > last.body) 1.0 else 0.45
        val rvolBonus = rvolValidVal?.let { StrictIndicatorMath.clampOrNull((it - 1.0) * 0.22, 0.0, 0.24) } ?: 0.0
        val srSigned = if (!atrValid) Double.NaN else when {
            price > resistance && last.isBull -> StrictIndicatorMath.clampOrNull(0.58 + rvolBonus, 0.52, 0.82) ?: 0.58
            price < support && !last.isBull -> -(StrictIndicatorMath.clampOrNull(0.58 + rvolBonus, 0.52, 0.82) ?: 0.58)
            distToSupAtr in -0.25..1.4 && distToSupAtr <= distToResAtr ->
                StrictIndicatorMath.clampOrNull((0.62 - max(0.0, distToSupAtr) * 0.26) * bullReact, 0.10, 0.65) ?: 0.10
            distToResAtr in -0.25..1.4 && distToResAtr < distToSupAtr ->
                -(StrictIndicatorMath.clampOrNull((0.62 - max(0.0, distToResAtr) * 0.26) * bearReact, 0.10, 0.65) ?: 0.10)
            else -> StrictIndicatorMath.clampOrNull((distToResAtr - distToSupAtr) * 0.09, -0.35, 0.35) ?: 0.0
        }

        // --- 14. Strict Ichimoku & Strict Price Action ---
        val strictIchi = StrictPriceActionIchimoku.analyzeIchimokuStrict(closedBars, atrRaw)
        val (ichiSignedRaw, ichimokuSnap) = PriceActionIchimokuAnalyzer.toSnapshot(strictIchi, closedBars)
        val ichiValid = strictIchi.valid && ichiSignedRaw.isFinite()
        val ichiSigned = if (ichiValid) ichiSignedRaw else Double.NaN

        val strictPa = StrictPriceActionIchimoku.analyzePriceActionStrict(
            bars = closedBars,
            pivots = pivots,
            support = support,
            resistance = resistance,
            ema20 = ema20Reading.value,
            atr14 = atrRaw,
            rvol = rvolReading.value,
            sourceTimeframe = sourceTimeframe
        )

        val priceActionSnap = PriceActionIchimokuAnalyzer.analyzePriceAction(
            bars = closedBars,
            pivots = pivots,
            support = support,
            resistance = resistance,
            ema20 = ema20,
            kijun = ichimokuSnap.kijun,
            atr14 = atr14,
            rvol = rvol,
            dowSigned = dowSigned,
            sourceTimeframe = sourceTimeframe
        )

        val fakeoutDamp = when {
            priceActionSnap.fakeoutWarningFa.contains("صعودی") && dowSigned > 0.0 -> -0.24
            priceActionSnap.fakeoutWarningFa.contains("نزولی") && dowSigned < 0.0 -> 0.24
            else -> 0.0
        }
        val bodyBosBonus = when {
            priceActionSnap.bosBodyConfirmed && dowSigned > 0.0 -> 0.12
            priceActionSnap.bosBodyConfirmed && dowSigned < 0.0 -> -0.12
            else -> 0.0
        }
        val dowPaSigned = clamp(dowSigned * 0.72 + priceActionSnap.patternStrength * 0.24 + bodyBosBonus + fakeoutDamp, -0.96, 0.96)
        val dowDetailFa = buildString {
            append(bosChochFa)
            if (priceActionSnap.patternDirection != SignalDirection.NEUTRAL) append(" · ${priceActionSnap.patternNameFa}")
            if (priceActionSnap.bosBodyConfirmed) append(" · BOS با بدنه")
            if (priceActionSnap.fakeoutWarningFa.isNotBlank()) append(" · هشدار فیک‌اوت")
        }

        val flipBoost = when {
            priceActionSnap.srFlipZoneFa.contains("Bullish S/R Flip") -> 0.24
            priceActionSnap.srFlipZoneFa.contains("Bearish S/R Flip") -> -0.24
            else -> 0.0
        }
        val touchBonus = when {
            srSigned.isFinite() && srSigned > 0.15 && priceActionSnap.supportTouches >= 2 -> 0.08
            srSigned.isFinite() && srSigned < -0.15 && priceActionSnap.resistanceTouches >= 2 -> -0.08
            else -> 0.0
        }
        val srEnhancedSigned = if (srSigned.isFinite()) clamp(srSigned * 0.85 + flipBoost + touchBonus, -0.95, 0.95) else Double.NaN
        val srDetailFa = if (!atrValid) "ATR نامعتبر — فاصله و تایید نواحی S/R محاسبه نشد" else buildString {
            append("حمایت ${formatSmartPrice(support)} (${priceActionSnap.supportTouches} برخورد) | مقاومت ${formatSmartPrice(resistance)} (${priceActionSnap.resistanceTouches} برخورد)")
            if (flipBoost != 0.0) append(" · S/R Flip")
        }

        // --- 15. ADX / DMI ---
        val adxSigned: Double = if (adxValid && adx14.isFinite() && plusDi.isFinite() && minusDi.isFinite()) {
            val diDiff = (plusDi - minusDi) / max(plusDi + minusDi, 1.0)
            val adxStrength = clamp((adx14 - 14.0) / 25.0, 0.0, 1.0)
            clamp(diDiff * (0.35 + 0.65 * adxStrength), -0.95, 0.95)
        } else Double.NaN

        // --- 16. VWAP Institutional Auction ---
        val vwapDistAtr = if (vwapValid && vwap.isFinite() && atrValid) (price - vwap) / atr14 else Double.NaN
        val vwapSigned: Double = if (vwapValid && vwapDistAtr.isFinite()) {
            when {
                abs(vwapDistAtr) <= 2.2 -> clamp(vwapDistAtr * 0.40, -0.84, 0.84)
                vwapDistAtr > 2.2 -> clamp(0.84 - (vwapDistAtr - 2.2) * 0.22, 0.20, 0.84)
                else -> -clamp(0.84 - (abs(vwapDistAtr) - 2.2) * 0.22, 0.20, 0.84)
            }
        } else Double.NaN

        fun makeEngine(
            id: String,
            nameFa: String,
            cat: String,
            signed: Double,
            weightConf: Double,
            detailFa: String,
            valid: Boolean = true
        ): SubEngineResult {
            if (!valid || !signed.isFinite() || weightConf <= 0.0) {
                return SubEngineResult(id, nameFa, cat, Double.NaN, Double.NaN, 0.0, detailFa)
            }
            val clamped = clamp(signed, -1.0, 1.0)
            val s10 = clamp(5.0 + clamped * 4.8, 0.2, 9.8)
            return SubEngineResult(id, nameFa, cat, s10, clamped, weightConf, detailFa)
        }

        val engines = listOf(
            makeEngine("dow_structure_bos_choch", "ساختار داو و پرایس‌اکشن (BOS / PA)", "ساختار", dowPaSigned, 1.45, dowDetailFa),
            makeEngine("smc_order_blocks", "اردربلاک‌های اسمارت‌مانی", "SMC", obSigned, if (atrValid) 1.05 else 0.0, if (atrValid) "OB صعودی: ${orderBlocks.count { it.isBullish && !it.mitigated }} | نزولی: ${orderBlocks.count { !it.isBullish && !it.mitigated }}" else "OB=N/A (ATR نامعتبر)", valid = atrValid),
            makeEngine("smc_fvg_imbalance", "گپ ارزش منصفانه (FVG)", "SMC", fvgSigned, if (atrValid) 0.85 else 0.0, if (atrValid) "FVG باز صعودی: $unmitBullFvgs | نزولی: $unmitBearFvgs" else "FVG=N/A (ATR نامعتبر)", valid = atrValid),
            makeEngine("smc_liquidity_sweeps", "جاروی نقدینگی (Liquidity Sweep)", "SMC", sweepSigned, 1.00, sweepDetail),
            makeEngine("smc_premium_discount", "تعادل پریمیوم/دیسکانت", "SMC", pdSigned, 0.80, "موقعیت در رنج: ${(posInRange * 100).toInt()}%"),
            makeEngine("volume_profile_poc_va", "پروفیل حجم (POC / VA)", "حجم", vpSigned, if (vpValid && atrValid) 1.05 else 0.0, if (!atrValid) "POC=N/A (ATR نامعتبر)" else if (vpValid && vp != null) "POC: ${formatSmartPrice(vp.poc)}" else "POC=N/A (حجم ناموجود/صفر)", valid = vpValid && atrValid),
            makeEngine("wyckoff_phase", "چرخه‌های وایکوف", "ساختار", wyckoffSigned, 1.05, wyckoffPhaseFa),
            makeEngine("momentum_rsi_multi_div", "مومنتوم RSI / TSI / واگرایی", "مومنتوم", rsiSigned, if (rsiEngineValid) 1.15 else 0.0, "RSI=${rsiReading.value?.let { "%.1f".format(it) } ?: "—"} | TSI=${tsiReading.value?.let { "%.1f".format(it) } ?: "—"} | UO=${uoReading.value?.let { "%.1f".format(it) } ?: "—"}", valid = rsiEngineValid),
            makeEngine("trend_ema_ribbon", "روند EMA و Supertrend", "روند", emaRibbonSigned, if (emaRibbonSigned.isFinite()) 1.40 else 0.0, buildString {
                append(if (supertrendDir > 0) "سوپرترند صعودی | " else if (supertrendDir < 0) "سوپرترند نزولی | " else "سوپرترند ناموجود | ")
                when {
                    ema200Valid -> append("EMA20/50/200")
                    ema50Valid -> append("EMA20/50 (EMA200: ناکافی $n<200)")
                    ema20Valid -> append("EMA20 (EMA50: ناکافی $n<50)")
                    else -> append("EMA ناکافی")
                }
            }, valid = emaRibbonSigned.isFinite()),
            makeEngine("macd_impulse_accel", "شتاب و ایمپالس MACD", "مومنتوم", macdSigned, if (macdValid && atrValid) 1.10 else 0.0, if (!atrValid) "MACD=N/A (ATR نامعتبر)" else if (macdValid) "Hist=${"%.4f".format(macdHist)}" else "MACD=N/A ($n/35)", valid = macdValid && atrValid),
            makeEngine("orderflow_delta_volume", "جریان سفارش، دلتا و CMF/MFI", "حجم", orderflowSigned, if (orderflowValid) 1.25 else 0.0, "CMF=${cmfReading.value?.let { "%.2f".format(it) } ?: "—"} | Delta=${intrabarDelta?.let { "%+.2f".format(it) } ?: "—"} | RVOL=${rvolReading.value?.let { "${"%.2f".format(it)}x" } ?: "—"}", valid = orderflowValid),
            makeEngine("volatility_keltner_squeeze", "فشردگی و انفجار TTM Squeeze", "نوسان", squeezeSigned, if (squeezeEngineValid) 0.95 else 0.0, if (!squeezeEngineValid) "TTM Squeeze=N/A" else if (squeezeRelease) "رهاسازی اسکوئیز فعال!" else if (squeezeNow) "فشردگی $squeezeDuration کندلی فعال" else "نوسان عادی (BBW=${if (bbWidthPct.isFinite()) "%.1f".format(bbWidthPct) else "—"}%)", valid = squeezeEngineValid),
            makeEngine("sr_structural_zones", "نواحی حمایت/مقاومت و S/R Flip", "ساختار", srEnhancedSigned, if (atrValid) 1.15 else 0.0, srDetailFa, valid = atrValid),
            makeEngine("ichimoku_kinko_hyo", "ایچیموکو کینکو هیو (۸ فاکتوره دقیق)", "روند", ichiSigned, if (ichiValid) 1.30 else 0.0, ichimokuSnap.summaryFa, valid = ichiValid),
            makeEngine("adx_dmi_regime", "قدرت روند ADX / DMI", "روند", adxSigned, if (adxValid) 1.15 else 0.0, if (adxValid) "ADX=${"%.1f".format(adx14)} | +DI=${"%.1f".format(plusDi)} | -DI=${"%.1f".format(minusDi)}" else "ADX=N/A ($n/29)", valid = adxValid),
            makeEngine("vwap_auction_confluence", "حراج نهادی VWAP", "حجم", vwapSigned, if (vwapValid && atrValid) 1.10 else 0.0, if (vwapValid && vwapDistAtr.isFinite()) "VWAP: ${formatSmartPrice(vwap)} (${"%+.2f".format(vwapDistAtr)} ATR)" else "VWAP=N/A", valid = vwapValid && atrValid)
        )

        val trendRegime = if (adxValid && adx14.isFinite()) clamp((adx14 - 16.0) / 14.0, 0.0, 1.0) else 0.5
        val trendEngineIds = setOf("dow_structure_bos_choch", "trend_ema_ribbon", "adx_dmi_regime", "ichimoku_kinko_hyo", "macd_impulse_accel")
        val rangeEngineIds = setOf("smc_order_blocks", "smc_liquidity_sweeps", "smc_premium_discount", "sr_structural_zones", "volume_profile_poc_va", "volatility_keltner_squeeze")

        var weightedSum = 0.0
        var totalWeight = 0.0
        var bullCount = 0
        var bearCount = 0
        var neutralCount = 0
        var activeEngineCount = 0
        var bullPower = 0.0
        var bearPower = 0.0
        for (e in engines) {
            if (e.confidence <= 0.0 || !e.signedSignal.isFinite()) continue
            activeEngineCount++
            val regimeMult = when (e.id) {
                in trendEngineIds -> 0.90 + 0.28 * trendRegime
                in rangeEngineIds -> 1.18 - 0.26 * trendRegime
                else -> 1.0
            }
            val effWeight = e.confidence * regimeMult
            weightedSum += e.signedSignal * effWeight
            totalWeight += effWeight
            if (e.signedSignal > 0.0) bullPower += e.signedSignal * effWeight
            else if (e.signedSignal < 0.0) bearPower += abs(e.signedSignal) * effWeight
            when {
                e.signedSignal >= 0.18 -> bullCount++
                e.signedSignal <= -0.18 -> bearCount++
                else -> neutralCount++
            }
        }

        val engineHealthStatuses = LinkedHashMap<String, EngineHealthStatus>(engines.size)
        for (e in engines) {
            engineHealthStatuses[e.id] = when {
                e.confidence > 0.0 && e.signedSignal.isFinite() && e.score0To10.isFinite() -> EngineHealthStatus.ACTIVE_VALID
                e.detailFa.contains("نامعتبر") -> EngineHealthStatus.INVALID_DATA
                else -> EngineHealthStatus.DISABLED
            }
        }
        val insufficientData = activeEngineCount == 0 || totalWeight <= 0.0
        val avgSigned = if (!insufficientData) weightedSum / totalWeight else Double.NaN

        // 5-Pillar Category Scores (active engines only)
        val pillarSignedMap = LinkedHashMap<String, Double>()
        val pillarScores = LinkedHashMap<String, Double>()
        for (p in StormRegistries.PILLAR_ORDER) {
            val group = if (p == "حجم") {
                engines.filter { it.confidence > 0.0 && it.signedSignal.isFinite() && (it.category == "حجم" || it.category == "نوسان") }
            } else {
                engines.filter { it.confidence > 0.0 && it.signedSignal.isFinite() && it.category == p }
            }
            if (group.isNotEmpty()) {
                val pSigned = group.map { it.signedSignal }.average()
                pillarSignedMap[p] = pSigned
                pillarScores[p] = clamp(5.0 + pSigned * 4.8, 0.2, 9.8)
            } else {
                pillarSignedMap[p] = Double.NaN
                pillarScores[p] = Double.NaN
            }
        }

        val pTrend = pillarSignedMap["روند"]?.takeIf { it.isFinite() }
        val pStruct = pillarSignedMap["ساختار"]?.takeIf { it.isFinite() }
        val pMom = pillarSignedMap["مومنتوم"]?.takeIf { it.isFinite() }
        val pVol = pillarSignedMap["حجم"]?.takeIf { it.isFinite() }
        val allCoreAligned = pTrend != null && pStruct != null && pMom != null && pVol != null && (
            (pTrend >= 0.20 && pStruct >= 0.16 && pMom >= 0.16 && pVol >= 0.12) ||
                (pTrend <= -0.20 && pStruct <= -0.16 && pMom <= -0.16 && pVol <= -0.12)
            )
        val priceDir = if (pTrend != null && pStruct != null) (pTrend + pStruct) * 0.5 else Double.NaN
        val volumeTrap = priceDir.isFinite() && pVol != null &&
            ((priceDir >= 0.28 && pVol <= -0.18) || (priceDir <= -0.28 && pVol >= 0.18))
        val pillarFactor = when {
            allCoreAligned -> 1.07
            volumeTrap -> 0.88
            else -> 1.0
        }

        val lastRawRange = last.high - last.low
        val lastBarClosePos = if (lastRawRange > 1e-12) ((last.close - last.low) / lastRawRange).coerceIn(0.0, 1.0) else 0.5
        val ret3Atr = if (atrValid && n >= 4) (price - closedBars[n - 4].close) / atr14 else Double.NaN
        val ppoReading = StrictIndicatorMath.ppo(closes, 12, 26, 9)
        val ppoLine = ppoReading.value?.ppoLine ?: Double.NaN
        val ppoHist = ppoReading.value?.histogram ?: Double.NaN
        val analogSnap = if (includeAnalogs && atrValid) {
            MasterMarketForecastEngine.matchHistoricalAnalogs(closedBars, atr14)
        } else {
            AnalogMatchSummary(0, 0, 0.0, 0.0, 50, if (atrValid) "تطبیق الگوی تاریخی در حالت سریع غیرفعال است" else "ATR نامعتبر")
        }

        val isBullBias = avgSigned.isFinite() && avgSigned >= 0.0
        val dirClosePos = if (isBullBias) lastBarClosePos else 1.0 - lastBarClosePos
        val signedEma20DistAtr = if (atrValid && ema20Valid && ema20.isFinite()) {
            ((price - ema20) / atr14) * (if (isBullBias) 1.0 else -1.0)
        } else Double.NaN
        val erValid = priceActionSnap.efficiencyRatio.isFinite()
        val chopValid = priceActionSnap.choppinessIndex.isFinite()
        val climaxOverextended = signedEma20DistAtr.isFinite() && signedEma20DistAtr > 2.65 && (!erValid || priceActionSnap.efficiencyRatio < 0.60)
        val fakeoutOpposesSignal = (priceActionSnap.fakeoutWarningFa.contains("صعودی") && isBullBias) ||
            (priceActionSnap.fakeoutWarningFa.contains("نزولی") && !isBullBias)

        // Classify 3 Specialized Setup Archetypes (BREAKOUT, PULLBACK, PRE_MOVE_COIL)
        val setupType = classifySetupArchetype(
            isBullBias = isBullBias,
            insufficientData = insufficientData,
            climaxOverextended = climaxOverextended,
            fakeoutOpposesSignal = fakeoutOpposesSignal,
            bosBodyConfirmed = priceActionSnap.bosBodyConfirmed,
            strictPa = strictPa,
            squeezeOn = squeezeNow,
            squeezeRelease = squeezeRelease,
            vcr = vcr,
            rvol = rvol,
            signedEma20DistAtr = signedEma20DistAtr,
            adx14 = adx14,
            dirClosePos = dirClosePos
        )

        var tradeGradeFactor = 1.0
        if (ichiValid && ichimokuSnap.priceVsCloud == "INSIDE") tradeGradeFactor *= 0.78
        if (erValid && priceActionSnap.efficiencyRatio < 0.28) tradeGradeFactor *= 0.76
        if (chopValid && priceActionSnap.choppinessIndex > 58.0) tradeGradeFactor *= 0.78
        if (fakeoutOpposesSignal) tradeGradeFactor *= 0.76
        if (climaxOverextended) tradeGradeFactor *= 0.76
        if (setupType != TechnicalSetupType.NONE) tradeGradeFactor *= 1.08

        val minOpp = min(bullCount, bearCount)
        val countConflict = if (minOpp >= 4) ((minOpp - 3) * 0.05).coerceAtMost(0.24) else 0.0
        val totalPower = (bullPower + bearPower).coerceAtLeast(1e-6)
        val powerConflictRatio = min(bullPower, bearPower) / totalPower
        val powerConflict = if (powerConflictRatio > 0.28) ((powerConflictRatio - 0.28) * 0.55).coerceAtMost(0.16) else 0.0
        val contradictionPenalty = (countConflict + powerConflict).coerceAtMost(0.32)

        val adjustedSigned = if (insufficientData || !avgSigned.isFinite()) Double.NaN
        else clamp(avgSigned * pillarFactor * tradeGradeFactor * (1.0 - contradictionPenalty), -1.0, 1.0)

        val score10 = if (!insufficientData && adjustedSigned.isFinite()) clamp(5.0 + adjustedSigned * 4.8, 0.2, 9.8) else Double.NaN
        val score100 = if (score10.isFinite()) score10 * 10.0 else Double.NaN

        // Clean, non-deadlocking directional gate (no 19-gate wall)
        val cleanRegime = !insufficientData &&
            atrValid &&
            ichiValid &&
            !climaxOverextended &&
            !fakeoutOpposesSignal &&
            (!chopValid || priceActionSnap.choppinessIndex <= 58.0 || setupType == TechnicalSetupType.PRE_MOVE_COIL) &&
            dirClosePos >= 0.38

        val direction = when {
            cleanRegime && adjustedSigned.isFinite() && adjustedSigned >= 0.14 && bullCount >= bearCount + 2 -> SignalDirection.LONG
            cleanRegime && adjustedSigned.isFinite() && adjustedSigned <= -0.14 && bearCount >= bullCount + 2 -> SignalDirection.SHORT
            else -> SignalDirection.NEUTRAL
        }

        val agreement = if (activeEngineCount > 0) max(bullCount, bearCount).toDouble() / activeEngineCount.toDouble() else 0.0
        val powerDominance = if (!insufficientData) abs(bullPower - bearPower) / totalPower else 0.0
        val confidence = if (insufficientData || !adjustedSigned.isFinite()) 0.0 else {
            clamp(
                (agreement * 0.45 + powerDominance * 0.25 + abs(adjustedSigned) * 0.30 - contradictionPenalty * 0.40) * 100.0 +
                    (if (setupType != TechnicalSetupType.NONE) 4.0 else 0.0),
                0.0,
                96.0
            )
        }

        return TechnicalBrainResult(
            direction = direction,
            score0To10 = score10,
            score0To100 = score100,
            confidence = confidence,
            engines = engines,
            ema20Series = ema20Series,
            ema50Series = ema50Series,
            ema200Series = ema200Series,
            vwapSeries = vwapSeries,
            lastClose = price,
            ema20 = ema20,
            ema50 = ema50,
            ema200 = ema200,
            vwap = vwap,
            rsi14 = rsi14,
            adx14 = adx14,
            plusDi = plusDi,
            minusDi = minusDi,
            atr14 = atr14,
            atrPct = atrPct,
            macdHist = macdHist,
            supertrendDir = supertrendDir,
            supertrendLine = supertrendLine,
            tsi = tsiVal,
            ultimateOsc = uoVal,
            squeezeOn = squeezeNow,
            squeezeRelease = squeezeRelease,
            bbWidthPct = bbWidthPct,
            rvol = rvol,
            cmf20 = cmf20,
            mfi14 = mfi14,
            poc = pocVal,
            vah = vahVal,
            valPrice = valPriceVal,
            support = support,
            resistance = resistance,
            orderBlocks = orderBlocks.takeLast(4),
            fvgs = fvgs.takeLast(5),
            wyckoffPhaseFa = wyckoffPhaseFa,
            bosChochFa = bosChochFa,
            bullCount = bullCount,
            bearCount = bearCount,
            neutralCount = neutralCount,
            contradictionPenalty = contradictionPenalty,
            pillarScores = pillarScores,
            ichimoku = ichimokuSnap,
            priceAction = priceActionSnap,
            lastBarClosePos = lastBarClosePos,
            ret3Atr = ret3Atr,
            ppoLine = ppoLine,
            ppoHist = ppoHist,
            analog = analogSnap,
            ema200Valid = ema200Valid,
            indicatorValidity = linkedMapOf(
                "EMA20" to ema20Reading.status,
                "EMA50" to ema50Reading.status,
                "EMA200" to ema200Reading.status,
                "ATR14" to atrReading.status,
                "ADX14" to adxReading.status,
                "MACD" to macdReading.status,
                "VWAP" to vwapReading.status,
                "VOLUME_PROFILE" to vpReading.status,
                "RSI14" to rsiReading.status,
                "TSI" to tsiReading.status,
                "UO" to uoReading.status,
                "CMF20" to cmfReading.status,
                "MFI14" to mfiReading.status,
                "RVOL20" to rvolReading.status,
                "ER14" to StrictIndicatorMath.efficiencyRatio(closes, 14).status,
                "CHOP14" to StrictIndicatorMath.choppinessIndex(closedBars, 14).status,
                "ICHIMOKU" to strictIchi.status
            ),
            atrValid = atrValid,
            volumeConfirmationStatus = volConfirmStatus,
            dataCoveragePct = (activeEngineCount.toDouble() / engines.size.coerceAtLeast(1).toDouble()) * 100.0,
            insufficientData = insufficientData,
            activeEngineCount = activeEngineCount,
            disabledEngineCount = engines.size - activeEngineCount,
            engineHealthStatuses = engineHealthStatuses,
            setupType = setupType,
            vcr = vcr,
            strictIchimoku = strictIchi,
            strictPriceAction = strictPa
        )
    }

    private fun classifySetupArchetype(
        isBullBias: Boolean,
        insufficientData: Boolean,
        climaxOverextended: Boolean,
        fakeoutOpposesSignal: Boolean,
        bosBodyConfirmed: Boolean,
        strictPa: com.stormsignal.app.domain.model.StrictPriceActionSnapshot,
        squeezeOn: Boolean,
        squeezeRelease: Boolean,
        vcr: Double,
        rvol: Double,
        signedEma20DistAtr: Double,
        adx14: Double,
        dirClosePos: Double
    ): TechnicalSetupType {
        if (insufficientData || climaxOverextended || fakeoutOpposesSignal) return TechnicalSetupType.NONE
        val isBreakout = bosBodyConfirmed ||
            (isBullBias && strictPa.breakoutState == "BULLISH_BREAKOUT") ||
            (!isBullBias && strictPa.breakoutState == "BEARISH_BREAKDOWN")
        val isPullback = (isBullBias && (strictPa.pullbackState == "BULLISH_PULLBACK" || strictPa.retestState == "BULLISH_RETEST")) ||
            (!isBullBias && (strictPa.pullbackState == "BEARISH_PULLBACK" || strictPa.retestState == "BEARISH_RETEST")) ||
            (signedEma20DistAtr.isFinite() && signedEma20DistAtr in -0.25..0.95 && adx14.isFinite() && adx14 >= 18.0 && dirClosePos >= 0.50)
        val isCoil = squeezeRelease || (squeezeOn && vcr.isFinite() && vcr < 0.85) ||
            (vcr.isFinite() && vcr < 0.78 && (!rvol.isFinite() || rvol >= 1.05))
        return when {
            isBreakout -> TechnicalSetupType.BREAKOUT
            isCoil -> TechnicalSetupType.PRE_MOVE_COIL
            isPullback -> TechnicalSetupType.PULLBACK
            else -> TechnicalSetupType.NONE
        }
    }

    fun buildFutureProjection(
        tech: TechnicalBrainResult,
        consensus: UnifiedConsensus,
        plan: TradePlan,
        steps: Int = 12,
        forecast: MasterMarketForecast? = null
    ): List<FutureProjectionPoint> {
        val lastPrice = tech.lastClose.coerceAtLeast(1e-9)
        if (!tech.atr14.isFinite() || tech.atr14 <= 0.0) {
            return listOf(FutureProjectionPoint(0, lastPrice, lastPrice, lastPrice))
        }
        val atr = tech.atr14
        val points = ArrayList<FutureProjectionPoint>(steps + 1)
        points.add(FutureProjectionPoint(0, lastPrice, lastPrice, lastPrice))

        val edgeStrength = if (consensus.unifiedScore0To100.isFinite()) clamp(abs(consensus.unifiedScore0To100 - 50.0) / 35.0, 0.15, 1.0) else 0.25
        val confScale = clamp(consensus.confidence0To100 / 85.0, 0.55, 1.10)
        val adxBoost = if (tech.adx14.isFinite()) clamp(tech.adx14 / 35.0, 0.40, 1.15) else 1.0
        val probSkew = if (forecast != null) clamp((forecast.bullProbPct - forecast.bearProbPct) / 100.0, -0.80, 0.80) else 0.0

        for (step in 1..steps) {
            val t = step.toDouble() / steps.toDouble()
            val bandWidth = atr * (0.38 / confScale.coerceAtLeast(0.6)) * sqrt(step.toDouble())
            val baseCenter = when (consensus.direction) {
                SignalDirection.LONG -> {
                    val planTarget = if (plan.tp1 > lastPrice) lastPrice + (plan.tp1 - lastPrice) * clamp(0.60 + 0.40 * edgeStrength * confScale, 0.55, 1.08)
                    else lastPrice + atr * (1.8 + 1.3 * edgeStrength)
                    val blendedTarget = if (forecast != null && forecast.expectedPrice12 > lastPrice) {
                        val magnet = if (forecast.upperMagnetPrice > lastPrice) forecast.upperMagnetPrice else planTarget
                        planTarget * 0.50 + forecast.expectedPrice12 * 0.35 + magnet * 0.15
                    } else planTarget
                    val pullAnchor = max(if (tech.ema20.isFinite()) tech.ema20 else tech.support, tech.support)
                    val stretchAtr = ((lastPrice - pullAnchor) / atr).coerceIn(0.0, 2.2)
                    val retestDip = -atr * 0.28 * stretchAtr * sin(t * PI) * (1.0 - t)
                    val ease = t * (0.72 + 0.28 * t) * adxBoost.coerceIn(0.85, 1.10)
                    (lastPrice + (blendedTarget - lastPrice) * ease.coerceAtMost(1.12) + retestDip).coerceAtLeast(lastPrice * 0.5)
                }
                SignalDirection.SHORT -> {
                    val planTarget = if (plan.tp1 < lastPrice && plan.tp1 > 0.0) lastPrice - (lastPrice - plan.tp1) * clamp(0.60 + 0.40 * edgeStrength * confScale, 0.55, 1.08)
                    else lastPrice - atr * (1.8 + 1.3 * edgeStrength)
                    val blendedTarget = if (forecast != null && forecast.expectedPrice12 < lastPrice && forecast.expectedPrice12 > 0.0) {
                        val magnet = if (forecast.lowerMagnetPrice in (lastPrice * 0.3)..lastPrice) forecast.lowerMagnetPrice else planTarget
                        planTarget * 0.50 + forecast.expectedPrice12 * 0.35 + magnet * 0.15
                    } else planTarget
                    val bounceAnchor = min(if (tech.ema20.isFinite()) tech.ema20 else tech.resistance, tech.resistance)
                    val stretchAtr = ((bounceAnchor - lastPrice) / atr).coerceIn(0.0, 2.2)
                    val retestBounce = atr * 0.28 * stretchAtr * sin(t * PI) * (1.0 - t)
                    val ease = t * (0.72 + 0.28 * t) * adxBoost.coerceIn(0.85, 1.10)
                    (lastPrice - (lastPrice - blendedTarget) * ease.coerceAtMost(1.12) + retestBounce).coerceAtLeast(lastPrice * 0.1)
                }
                SignalDirection.NEUTRAL -> {
                    val refs = listOfNotNull(
                        tech.ema20.takeIf { it.isFinite() && it > 0.0 },
                        tech.poc.takeIf { it.isFinite() && it > 0.0 },
                        tech.ichimoku.kijun.takeIf { tech.ichimoku.valid && it.isFinite() && it > 0.0 }
                    )
                    val anchor = if (refs.isNotEmpty()) refs.average() else lastPrice
                    val forecastDrift = if (forecast != null && forecast.expectedPrice12 > 0.0) (forecast.expectedPrice12 - lastPrice) * (t * 0.65)
                    else (anchor - lastPrice) * (t * 0.55) + atr * probSkew * t * 0.85
                    (lastPrice + forecastDrift + sin(t * 2.5 * PI) * atr * 0.56 * (1.0 - 0.28 * t)).coerceIn(
                        min(lastPrice * 0.85, tech.support - atr * 0.35),
                        max(lastPrice * 1.15, tech.resistance + atr * 0.35)
                    )
                }
            }
            points.add(FutureProjectionPoint(step, baseCenter, baseCenter + bandWidth, (baseCenter - bandWidth).coerceAtLeast(1e-9)))
        }
        return points
    }

    fun evaluateTimeframe(timeframe: String, closedBars: List<Candle>): TimeframeAlignment {
        if (closedBars.size < 35) {
            return TimeframeAlignment(timeframe, SignalDirection.NEUTRAL, 0.0, "داده ناکافی", Double.NaN, Double.NaN, false)
        }
        val closes = closedBars.map { it.close }
        val price = closes.last()
        val ema20Val = StrictIndicatorMath.ema(closes, 20).value
        val ema50Val = StrictIndicatorMath.ema(closes, 50).value
        val ema200Val = StrictIndicatorMath.ema(closes, 200).value
        val rsi = StrictIndicatorMath.rsi(closes, 14).value ?: Double.NaN
        val adxSnap = StrictIndicatorMath.adx(closedBars, 14).value
        val adx = adxSnap?.adx ?: Double.NaN
        val st = StrictIndicatorMath.supertrendSeries(closedBars, 10, 3.0).direction.lastOrNull()

        var rawPts = 0.0
        var totalWeight = 0.0
        if (ema20Val != null) { rawPts += if (price > ema20Val) 0.25 else -0.25; totalWeight += 0.25 }
        if (ema20Val != null && ema50Val != null) { rawPts += if (ema20Val > ema50Val) 0.30 else -0.30; totalWeight += 0.30 }
        if (ema50Val != null && ema200Val != null) { rawPts += if (ema50Val > ema200Val) 0.20 else -0.20; totalWeight += 0.20 }
        if (adxSnap != null) { rawPts += if (adxSnap.plusDi > adxSnap.minusDi) 0.12 else -0.12; totalWeight += 0.12 }
        if (st != null && st != 0) { rawPts += st * 0.13; totalWeight += 0.13 }
        val pts = if (totalWeight > 0.0) rawPts / totalWeight else 0.0

        val dir = when {
            pts >= 0.25 -> SignalDirection.LONG
            pts <= -0.25 -> SignalDirection.SHORT
            else -> SignalDirection.NEUTRAL
        }
        val bos = when (dir) {
            SignalDirection.LONG -> if (adx.isFinite() && adx >= 22.0) "روند صعودی تاییدشده" else "تمایل صعودی ملایم"
            SignalDirection.SHORT -> if (adx.isFinite() && adx >= 22.0) "روند نزولی تاییدشده" else "تمایل نزولی ملایم"
            SignalDirection.NEUTRAL -> "رنج / تعادل"
        }
        return TimeframeAlignment(timeframe, dir, abs(pts).coerceIn(0.0, 1.0), bos, rsi, adx, true)
    }

    fun buildStructuralTradePlan(
        side: SignalDirection,
        tech: TechnicalBrainResult,
        winProbEst: Double
    ): TradePlan {
        val entry = tech.lastClose
        val feeSlippagePct = ExecutionCostPolicy.DEFAULT_ROUND_TRIP_COST_PCT
        if (!tech.atr14.isFinite() || tech.atr14 <= 0.0 || side == SignalDirection.NEUTRAL) {
            return TradePlan(
                side = SignalDirection.NEUTRAL,
                entry = entry, sl = entry, tp1 = entry, tp2 = entry, tp3 = entry,
                slDistPct = 0.0, tp1DistPct = 0.0, rr1 = 0.0, rr2 = 0.0, rr3 = 0.0,
                winProbEst = winProbEst, evNetPct = 0.0, atrPct = tech.atrPct,
                feeSlippagePct = feeSlippagePct,
                invalidationFa = if (!tech.atr14.isFinite() || tech.atr14 <= 0.0) {
                    "ATR نامعتبر است؛ بدون نوسان واقعی حد ضرر ساختاری محاسبه نمی‌شود."
                } else {
                    "سیگنال در وضعیت صبر است؛ منتظر هم‌راستایی سه‌مغز و تایید تایم‌فریم بالاتر بمانید."
                }
            )
        }
        val atr = tech.atr14
        val isLong = side == SignalDirection.LONG
        val rawSl = if (isLong) {
            val structFloor = min(tech.support, if (tech.valPrice.isFinite()) tech.valPrice else tech.support) - atr * 0.35
            val atrFloor = entry - atr * 1.65
            val cand = if (structFloor < entry && (entry - structFloor) in (atr * 0.9)..(atr * 2.8)) structFloor else atrFloor
            min(cand, entry - atr * 1.10)
        } else {
            val structCeil = max(tech.resistance, if (tech.vah.isFinite()) tech.vah else tech.resistance) + atr * 0.35
            val atrCeil = entry + atr * 1.65
            val cand = if (structCeil > entry && (structCeil - entry) in (atr * 0.9)..(atr * 2.8)) structCeil else atrCeil
            max(cand, entry + atr * 1.10)
        }
        val risk = abs(entry - rawSl).coerceAtLeast(entry * 0.004)
        val tp1 = if (isLong) entry + risk * 1.60 else entry - risk * 1.60
        val tp2 = if (isLong) entry + risk * 2.55 else entry - risk * 2.55
        val tp3 = if (isLong) entry + risk * 3.85 else entry - risk * 3.85
        val slDistPct = (risk / entry) * 100.0
        val tp1DistPct = (abs(tp1 - entry) / entry) * 100.0
        val rr1 = abs(tp1 - entry) / risk
        val rr2 = abs(tp2 - entry) / risk
        val rr3 = abs(tp3 - entry) / risk
        val pWin = clamp(winProbEst, 0.25, 0.78)
        val blendedRewardPct = slDistPct * (0.50 * rr1 + 0.35 * rr2 + 0.15 * rr3)
        val evNetPct = (pWin * blendedRewardPct) - ((1.0 - pWin) * slDistPct) - feeSlippagePct
        val invalidation = if (isLong) "ابطال ساختار صعودی با بسته شدن کندل زیر ${formatSmartPrice(rawSl)} (-${"%.2f".format(slDistPct)}%)"
        else "ابطال ساختار نزولی با بسته شدن کندل بالای ${formatSmartPrice(rawSl)} (+${"%.2f".format(slDistPct)}%)"

        return TradePlan(
            side = side, entry = entry, sl = rawSl, tp1 = tp1, tp2 = tp2, tp3 = tp3,
            slDistPct = slDistPct, tp1DistPct = tp1DistPct, rr1 = rr1, rr2 = rr2, rr3 = rr3,
            winProbEst = pWin, evNetPct = evNetPct, atrPct = tech.atrPct,
            feeSlippagePct = feeSlippagePct, invalidationFa = invalidation,
            breakevenTriggerPrice = tp1, tp1ScaleOutPct = 50, tp2ScaleOutPct = 35, tp3ScaleOutPct = 15
        )
    }

    fun runWalkForwardBacktest(closedBars: List<Candle>): BacktestResult {
        if (closedBars.size < 90) {
            return BacktestResult(
                totalTrades = 0, wins = 0, losses = 0, winRatePct = 0.0, profitFactor = Double.NaN,
                netReturnPct = 0.0, maxDrawdownPct = 0.0, expectancyPct = Double.NaN, trades = emptyList()
            )
        }
        val closes = closedBars.map { it.close }
        val ema20 = StrictIndicatorMath.emaSeries(closes, 20)
        val ema50 = StrictIndicatorMath.emaSeries(closes, 50)
        val rsi = StrictIndicatorMath.rsiSeries(closes, 14)
        val atr = StrictIndicatorMath.atrSeries(closedBars, 14)
        val adxRes = StrictIndicatorMath.adxSeries(closedBars, 14)
        val macd = StrictIndicatorMath.macdSeries(closes)
        val st = StrictIndicatorMath.supertrendSeries(closedBars, 10, 3.0)
        val vwap = StrictIndicatorMath.rollingVwapSeries(closedBars, min(48, closedBars.size))

        val trades = mutableListOf<BacktestTrade>()
        var i = 55
        val feePct = ExecutionCostPolicy.DEFAULT_ROUND_TRIP_COST_PCT
        while (i < closedBars.size - 4) {
            val c = closedBars[i]
            val a = atr[i]; val e20 = ema20[i]; val e50 = ema50[i]
            val rVal = rsi[i]; val adxVal = adxRes.adx[i]; val pDi = adxRes.plusDi[i]; val mDi = adxRes.minusDi[i]
            val mHist = macd.histogram[i]; val stDir = st.direction[i]; val vw = vwap[i]
            if (a == null || !a.isFinite() || a <= 0.0 || e20 == null || e50 == null || rVal == null || adxVal == null || pDi == null || mDi == null || mHist == null || stDir == null) {
                i++; continue
            }
            var score = (if (c.close > e20) 0.20 else -0.20) +
                (if (e20 > e50) 0.22 else -0.22) +
                stDir * 0.22 +
                (if (vw != null) (if (c.close > vw) 0.12 else -0.12) else 0.0) +
                tanh(mHist / (a * 0.4)) * 0.14 +
                ((pDi - mDi) / max(pDi + mDi, 1.0)) * 0.15

            val longCond = score >= 0.48 && adxVal >= 17.5 && rVal in 44.0..74.0
            val shortCond = score <= -0.48 && adxVal >= 17.5 && rVal in 26.0..56.0
            if (!longCond && !shortCond) { i++; continue }

            val side = if (longCond) SignalDirection.LONG else SignalDirection.SHORT
            val entryIdx = i + 1
            val entry = closedBars[entryIdx].open
            val risk = (a * 1.60).coerceAtLeast(entry * 0.004)
            var activeSl = if (side == SignalDirection.LONG) entry - risk else entry + risk
            val tp = if (side == SignalDirection.LONG) entry + risk * 2.30 else entry - risk * 2.30
            val beTrigger = if (side == SignalDirection.LONG) entry + risk * 1.20 else entry - risk * 1.20
            var movedToBe = false
            var exitIdx = min(entryIdx + 20, closedBars.size - 1)
            var exitPrice = closedBars[exitIdx].close
            var reason = "TIME_EXIT"
            for (j in entryIdx..exitIdx) {
                val bar = closedBars[j]
                if (side == SignalDirection.LONG) {
                    if (bar.low <= activeSl) { exitIdx = j; exitPrice = activeSl; reason = if (movedToBe) "BE" else "SL"; break }
                    if (bar.high >= tp) { exitIdx = j; exitPrice = tp; reason = "TP"; break }
                    if (!movedToBe && bar.high >= beTrigger) { activeSl = entry * 1.0008; movedToBe = true }
                } else {
                    if (bar.high >= activeSl) { exitIdx = j; exitPrice = activeSl; reason = if (movedToBe) "BE" else "SL"; break }
                    if (bar.low <= tp) { exitIdx = j; exitPrice = tp; reason = "TP"; break }
                    if (!movedToBe && bar.low <= beTrigger) { activeSl = entry * 0.9992; movedToBe = true }
                }
            }
            val rawRet = if (side == SignalDirection.LONG) ((exitPrice - entry) / entry) * 100.0 else ((entry - exitPrice) / entry) * 100.0
            trades.add(BacktestTrade(entryIdx, exitIdx, side, entry, exitPrice, rawRet - feePct, reason))
            i = exitIdx + 1
        }
        if (trades.isEmpty()) {
            return BacktestResult(0, 0, 0, 0.0, Double.NaN, 0.0, 0.0, Double.NaN, emptyList())
        }
        val wins = trades.count { it.returnPct > 0.0 }
        val grossWin = trades.filter { it.returnPct > 0.0 }.sumOf { it.returnPct }
        val grossLoss = abs(trades.filter { it.returnPct <= 0.0 }.sumOf { it.returnPct })
        val pf = if (grossLoss > 1e-6) (grossWin / grossLoss).coerceAtMost(99.0) else Double.NaN
        var equity = 100.0; var peak = 100.0; var maxDd = 0.0
        for (t in trades) {
            equity *= (1.0 + t.returnPct / 100.0)
            if (equity > peak) peak = equity
            maxDd = max(maxDd, ((peak - equity) / peak) * 100.0)
        }
        return BacktestResult(
            totalTrades = trades.size, wins = wins, losses = trades.size - wins,
            winRatePct = (wins.toDouble() / trades.size) * 100.0, profitFactor = pf,
            netReturnPct = equity - 100.0, maxDrawdownPct = maxDd,
            expectancyPct = trades.map { it.returnPct }.average(), trades = trades
        )
    }

    private fun detectOrderBlocks(bars: List<Candle>, atr: List<Double?>): List<OrderBlock> {
        val result = mutableListOf<OrderBlock>()
        val start = max(2, bars.size - 80)
        for (i in start until bars.size - 2) {
            val b = bars[i]; val next1 = bars[i + 1]; val next2 = bars[i + 2]
            val a = atr.getOrNull(i) ?: continue
            if (!a.isFinite() || a <= 0.0) continue
            if (!b.isBull && (next1.close - b.high > a * 0.9 || next2.close - b.high > a * 1.4)) {
                val mitigated = (i + 3 until bars.size).any { bars[it].close < b.low }
                result.add(OrderBlock(true, b.high, b.low, (b.high + b.low) * 0.5, i, b.timeSec, mitigated))
            }
            if (b.isBull && (b.low - next1.close > a * 0.9 || b.low - next2.close > a * 1.4)) {
                val mitigated = (i + 3 until bars.size).any { bars[it].close > b.high }
                result.add(OrderBlock(false, b.high, b.low, (b.high + b.low) * 0.5, i, b.timeSec, mitigated))
            }
        }
        return result
    }

    private fun detectFvgs(bars: List<Candle>, atr: List<Double?>): List<FairValueGap> {
        val out = mutableListOf<FairValueGap>()
        val start = max(2, bars.size - 60)
        for (i in start until bars.size) {
            val c0 = bars[i - 2]; val c2 = bars[i]
            val a = atr.getOrNull(i) ?: continue
            if (!a.isFinite() || a <= 0.0) continue
            val minGap = a * 0.25
            if (c2.low > c0.high + minGap) {
                val filled = (i + 1 until bars.size).any { bars[it].low <= c0.high }
                out.add(FairValueGap(true, c2.low, c0.high, i - 1, bars[i - 1].timeSec, filled))
            } else if (c2.high < c0.low - minGap) {
                val filled = (i + 1 until bars.size).any { bars[it].high >= c0.low }
                out.add(FairValueGap(false, c0.low, c2.high, i - 1, bars[i - 1].timeSec, filled))
            }
        }
        return out
    }

    private fun weightedAverageStrict(items: List<Pair<Double?, Double>>, lo: Double, hi: Double): Double? {
        var num = 0.0; var den = 0.0
        for ((v, w) in items) {
            if (v != null && v.isFinite() && w > 0.0) { num += v * w; den += w }
        }
        return if (den > 1e-12) StrictIndicatorMath.clampOrNull(num / den, lo, hi) else null
    }

    private fun detectRsiDivergence(
        bars: List<Candle>,
        rsi: List<Double?>,
        strongBullTrend: Boolean,
        strongBearTrend: Boolean
    ): Double? {
        if (bars.size < 30) return null
        val n = bars.size
        val recentLowIdx = (n - 10 until n).minByOrNull { bars[it].low } ?: return null
        val priorLowIdx = (n - 26 until n - 10).minByOrNull { bars[it].low } ?: return null
        val recentHighIdx = (n - 10 until n).maxByOrNull { bars[it].high } ?: return null
        val priorHighIdx = (n - 26 until n - 10).maxByOrNull { bars[it].high } ?: return null
        val rRecLo = rsi[recentLowIdx] ?: return null
        val rPriLo = rsi[priorLowIdx] ?: return null
        val rRecHi = rsi[recentHighIdx] ?: return null
        val rPriHi = rsi[priorHighIdx] ?: return null
        val regBull = bars[recentLowIdx].low < bars[priorLowIdx].low * 0.998 && rRecLo > rPriLo + 2.5
        val regBear = bars[recentHighIdx].high > bars[priorHighIdx].high * 1.002 && rRecHi < rPriHi - 2.5
        val hidBull = strongBullTrend && bars[recentLowIdx].low > bars[priorLowIdx].low * 1.002 && rRecLo < rPriLo - 2.5
        val hidBear = strongBearTrend && bars[recentHighIdx].high < bars[priorHighIdx].high * 0.998 && rRecHi > rPriHi + 2.5
        return when {
            regBull && !regBear -> 0.78
            regBear && !regBull -> -0.78
            hidBull && !hidBear -> 0.56
            hidBear && !hidBull -> -0.56
            else -> 0.0
        }
    }

    fun formatSmartPrice(p: Double): String {
        val a = abs(p)
        return when {
            a >= 1000.0 -> "%,.2f".format(p)
            a >= 10.0 -> "%.3f".format(p)
            a >= 1.0 -> "%.4f".format(p)
            a >= 0.01 -> "%.5f".format(p)
            else -> "%.7f".format(p)
        }
    }
}

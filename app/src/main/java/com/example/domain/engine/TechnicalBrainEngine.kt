package com.example.domain.engine

import com.example.domain.model.BacktestResult
import com.example.domain.model.BacktestTrade
import com.example.domain.model.Candle
import com.example.domain.model.DataContract
import com.example.domain.model.FairValueGap
import com.example.domain.model.FutureProjectionPoint
import com.example.domain.model.IndicatorValidityStatus
import com.example.domain.model.MasterMarketForecast
import com.example.domain.model.OrderBlock
import com.example.domain.model.SignalDirection
import com.example.domain.model.SubEngineResult
import com.example.domain.model.TechnicalBrainResult
import com.example.domain.model.TimeframeAlignment
import com.example.domain.model.TradePlan
import com.example.domain.model.UnifiedConsensus
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * 16-Engine Professor TechnicalBrain (Upgraded Precision Edition — strictly 16 engines).
 * - Strictly runs on closedBars (non-repainting)
 * - Uses canonical engine IDs aligned 1-to-1 with Genesis64Engine
 * - Multi-bar Liquidity Sweep lookback (3 closed bars), ATR-proximity/reaction-weighted Order Blocks & FVGs
 * - Regular + Hidden RSI Divergence, squeeze compression duration + momentum turn, intrabar Orderflow Delta
 * - Smooth composite-driven Walk-Forward Backtest & Future Dashed Path Projection builder
 */
object TechnicalBrainEngine {

    fun analyze(
        closedBars: List<Candle>,
        dataContract: DataContract? = null
    ): TechnicalBrainResult {
        require(closedBars.size >= 30) { "حداقل ۳۰ کندل بسته برای تحلیل تکنیکال لازم است." }
        if (dataContract != null) {
            val contractValid = dataContract.closedBarsCount == closedBars.size &&
                dataContract.monotonicOk &&
                dataContract.integrityScore.isFinite() && dataContract.integrityScore >= 0.80 &&
                dataContract.missingBars == 0 &&
                !dataContract.staleDataWarning &&
                !dataContract.insufficientData &&
                dataContract.nanOrInfCount == 0 &&
                dataContract.negativeVolumeCount == 0 &&
                dataContract.rejectedInvalidOhlcCount == 0 &&
                (dataContract.interval != "1d" || dataContract.dailyBoundaryOk)
            require(contractValid) {
                "DataContract معتبر نیست؛ تعداد کندل، یکپارچگی، تازگی یا سلامت OHLCV با تحلیل سازگار نیست."
            }
        }
        require(closedBars.all {
            it.open.isFinite() && it.high.isFinite() && it.low.isFinite() && it.close.isFinite() &&
                it.volume.isFinite() && it.open > 0.0 && it.high > 0.0 && it.low > 0.0 &&
                it.close > 0.0 && it.high >= maxOf(it.open, it.close) && it.low <= minOf(it.open, it.close) && it.volume >= 0.0
        }) { "داده OHLCV نامعتبر است؛ تحلیل تکنیکال متوقف شد." }
        require(closedBars.zipWithNext().all { (a, b) -> b.timeSec > a.timeSec }) {
            "ترتیب زمانی کندل‌ها نامعتبر یا تکراری است؛ تحلیل تکنیکال متوقف شد."
        }

        val n = closedBars.size
        val closes = closedBars.map { it.close }
        val last = closedBars.last()
        val price = last.close

        val ema20StrictSeries = StrictIndicatorMath.emaSeries(closes, 20)
        val ema50StrictSeries = StrictIndicatorMath.emaSeries(closes, 50)
        val ema20Series = ema20StrictSeries.map { it ?: Double.NaN }
        val ema50Series = ema50StrictSeries.map { it ?: Double.NaN }
        val ema200Reading = StrictIndicatorMath.ema(closes, 200)
        val ema200Valid = ema200Reading.isValid
        val ema200Series = if (ema200Valid) {
            StrictIndicatorMath.emaSeries(closes, 200).map { it ?: Double.NaN }
        } else {
            emptyList()
        }
        val vwapSeries = strictRollingVwapSeries(closedBars, min(48, n))
        val vwapReading = StrictIndicatorMath.rollingVwap(closedBars, min(48, n))
        val rsiSeriesStrict = StrictIndicatorMath.rsiSeries(closes, 14)
        val rsiReading = StrictIndicatorMath.rsi(closes, 14)
        val atrReading = StrictIndicatorMath.atr(closedBars, 14)
        val adxReading = StrictIndicatorMath.adx(closedBars, 14)
        val macdReading = StrictIndicatorMath.macd(closes)
        val atrSeries = IndicatorMath.atr(closedBars, 14)
        val adxRes = IndicatorMath.adx(closedBars, 14)
        val macdRes = IndicatorMath.macd(closes)
        val bbRes = IndicatorMath.bollinger(closes, 20, 2.0)
        val kcRes = IndicatorMath.keltner(closedBars, 20, 1.5)
        val stRes = IndicatorMath.supertrend(closedBars, 10, 3.0)
        val obvSeries = IndicatorMath.obv(closedBars)
        val vp = IndicatorMath.volumeProfile(closedBars, min(96, n), 24)
        val pivots = IndicatorMath.confirmedPivots(closedBars, 3, 3)

        val ema20 = ema20StrictSeries.lastOrNull() ?: Double.NaN
        val ema50 = ema50StrictSeries.lastOrNull() ?: Double.NaN
        val ema200 = if (ema200Valid) ema200Reading.value ?: Double.NaN else Double.NaN
        val vwap = vwapReading.value ?: Double.NaN
        val rsi14 = rsiReading.value ?: Double.NaN
        val atr14 = atrReading.value?.takeIf { it.isFinite() && it > 0.0 } ?: Double.NaN
        val atrPct = if (atr14.isFinite()) (atr14 / price) * 100.0 else Double.NaN
        val adxSnapshot = adxReading.value
        val adx14 = adxSnapshot?.adx ?: Double.NaN
        val plusDi = adxSnapshot?.plusDi ?: Double.NaN
        val minusDi = adxSnapshot?.minusDi ?: Double.NaN
        val macdSnapshot = macdReading.value
        val macdHist = macdSnapshot?.histogram ?: Double.NaN
        val prevMacdHist = macdSnapshot?.prevHistogram ?: Double.NaN
        val prev2MacdHist = if (n >= 3) macdRes.histogram[n - 3] else prevMacdHist
        val supertrendDir = stRes.direction.last()
        val supertrendLine = stRes.line.last()
        val tsiReading = StrictIndicatorMath.tsi(closes, 25, 13)
        val uoReading = StrictIndicatorMath.ultimateOscillator(closedBars, 7, 14, 28)
        val cmfReading = StrictIndicatorMath.cmf(closedBars, 20)
        val mfiReading = StrictIndicatorMath.mfi(closedBars, 14)
        val rvolReading = StrictIndicatorMath.relativeVolume(closedBars, 20)
        val tsiVal = tsiReading.value ?: Double.NaN
        val uoVal = uoReading.value ?: Double.NaN
        val cmf20 = cmfReading.value ?: Double.NaN
        val mfi14 = mfiReading.value ?: Double.NaN
        val rvol = rvolReading.value ?: Double.NaN
        val bbWidthPct = bbRes.widthPct.last()

        val squeezeNow = bbRes.upper.last() < kcRes.upper.last() && bbRes.lower.last() > kcRes.lower.last()
        val squeezePrev = n >= 3 && (bbRes.upper[n - 2] < kcRes.upper[n - 2] && bbRes.lower[n - 2] > kcRes.lower[n - 2])
        val squeezePrev2 = n >= 4 && (bbRes.upper[n - 3] < kcRes.upper[n - 3] && bbRes.lower[n - 3] > kcRes.lower[n - 3])
        val squeezeRelease = !squeezeNow && (squeezePrev || squeezePrev2)
        var squeezeDuration = 0
        for (idx in (n - 1) downTo max(0, n - 14)) {
            if (bbRes.upper[idx] < kcRes.upper[idx] && bbRes.lower[idx] > kcRes.lower[idx]) squeezeDuration++
            else if (idx < n - 1) break
        }

        // Support / Resistance from confirmed pivots + recent window
        val pivotHighs = pivots.filter { it.isHigh }
        val pivotLows = pivots.filter { !it.isHigh }
        val recentSlice = closedBars.takeLast(min(60, n))
        val rangeHigh = recentSlice.maxOf { it.high }
        val rangeLow = recentSlice.minOf { it.low }
        val resistance = pivotHighs.filter { it.price >= price * 0.992 }.minByOrNull { it.price }?.price
            ?: rangeHigh
        val support = pivotLows.filter { it.price <= price * 1.008 }.maxByOrNull { it.price }?.price
            ?: rangeLow

        // --- 1. Dow Structure (BOS / CHoCH + Structural Slope Blending) ---
        val lastTwoHighs = pivotHighs.takeLast(2)
        val lastTwoLows = pivotLows.takeLast(2)
        val ema50SlopeAtr = if (n >= 12) (ema50 - ema50Series[n - 12]) / atr14 else 0.0
        var dowSigned: Double
        var bosChochFa: String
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
                    dowSigned = strictClamp(0.84 + slopeAdj, 0.55, 0.96)
                    bosChochFa = "شکست ساختاری صعودی (Bullish BOS)"
                }
                brokeDown && lh -> {
                    dowSigned = strictClamp(-0.84 + slopeAdj, -0.96, -0.55)
                    bosChochFa = "شکست ساختاری نزولی (Bearish BOS)"
                }
                hh && hl -> {
                    dowSigned = strictClamp(0.62 + slopeAdj, 0.35, 0.85)
                    bosChochFa = "ساختار صعودی (HH + HL)"
                }
                lh && ll -> {
                    dowSigned = strictClamp(-0.62 + slopeAdj, -0.85, -0.35)
                    bosChochFa = "ساختار نزولی (LH + LL)"
                }
                brokeUp -> {
                    dowSigned = strictClamp(0.52 + slopeAdj, 0.25, 0.78)
                    bosChochFa = "تغییر کاراکتر صعودی (Bullish CHoCH)"
                }
                brokeDown -> {
                    dowSigned = strictClamp(-0.52 + slopeAdj, -0.78, -0.25)
                    bosChochFa = "تغییر کاراکتر نزولی (Bearish CHoCH)"
                }
                else -> {
                    dowSigned = strictClamp(slopeAdj * 1.6, -0.30, 0.30)
                    bosChochFa = "تراکم و رنج ساختاری"
                }
            }
        } else {
            dowSigned = tanh((price - ema50) / (atr14 * 2.4)) * 0.62
            bosChochFa = if (dowSigned > 0.15) "تمایل ساختاری صعودی" else if (dowSigned < -0.15) "تمایل ساختاری نزولی" else "ساختار خنثی"
        }

        // --- 2. SMC Order Blocks (ATR-Proximity + Candle Reaction Weighted) ---
        val orderBlocks = detectOrderBlocks(closedBars, atrSeries)
        val activeBullOb = orderBlocks.filter { it.isBullish && !it.mitigated && it.low <= price * 1.015 }
            .minByOrNull { abs(price - it.mid) }
        val activeBearOb = orderBlocks.filter { !it.isBullish && !it.mitigated && it.high >= price * 0.985 }
            .minByOrNull { abs(price - it.mid) }
        val bullObDistAtr = activeBullOb?.let { abs(price - it.mid) / atr14 } ?: 99.0
        val bearObDistAtr = activeBearOb?.let { abs(price - it.mid) / atr14 } ?: 99.0
        val bullObBounce = activeBullOb != null && bullObDistAtr < 1.8 && (last.isBull || last.lowerWick > last.body)
        val bearObReject = activeBearOb != null && bearObDistAtr < 1.8 && (!last.isBull || last.upperWick > last.body)
        val obSigned = when {
            bullObDistAtr < 1.8 && bullObDistAtr < bearObDistAtr ->
                strictClamp(0.55 + (1.8 - bullObDistAtr) * 0.14 + (if (bullObBounce) 0.18 else 0.0), 0.30, 0.90)
            bearObDistAtr < 1.8 && bearObDistAtr < bullObDistAtr ->
                -strictClamp(0.55 + (1.8 - bearObDistAtr) * 0.14 + (if (bearObReject) 0.18 else 0.0), 0.30, 0.90)
            activeBullOb != null && activeBearOb == null -> 0.28
            activeBearOb != null && activeBullOb == null -> -0.28
            else -> 0.0
        }

        // --- 3. SMC Fair Value Gaps (Proximity-Weighted Open Imbalances) ---
        val fvgs = detectFvgs(closedBars, atrSeries)
        var bullFvgWeight = 0.0
        var bearFvgWeight = 0.0
        var unmitBullFvgs = 0
        var unmitBearFvgs = 0
        for (fvg in fvgs) {
            if (fvg.filled) continue
            val mid = (fvg.top + fvg.bottom) * 0.5
            val distAtr = abs(price - mid) / atr14
            val w = 1.0 / (1.0 + distAtr * 0.45)
            if (fvg.isBullish) {
                unmitBullFvgs++; bullFvgWeight += w
            } else {
                unmitBearFvgs++; bearFvgWeight += w
            }
        }
        val fvgSigned = strictClamp((bullFvgWeight - bearFvgWeight) * 0.42, -0.82, 0.82)

        // --- 4. SMC Liquidity Sweeps (3-Bar Lookback with Confirmation Persistence) ---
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
                    sweepDetail = if (offset == 0) "جاروی کف و بازگشت صعودی فوری" else "جاروی کف تاییدشده (${offset} کندل قبل)"
                    break
                } else if (isBearSwp && !isBullSwp) {
                    sweepSigned = -0.84 * decay
                    sweepDetail = if (offset == 0) "جاروی سقف و ریجکت نزولی فوری" else "جاروی سقف تاییدشده (${offset} کندل قبل)"
                    break
                }
            }
        }

        // --- 5. Trend-Aware Premium / Discount ---
        val posInRange = if (rangeHigh > rangeLow) (price - rangeLow) / (rangeHigh - rangeLow) else 0.5
        val strongBullTrend = ema20 > ema50 && (!ema200Valid || ema50 > ema200) && adx14 >= 19.0 && plusDi > minusDi
        val strongBearTrend = ema20 < ema50 && (!ema200Valid || ema50 < ema200) && adx14 >= 19.0 && minusDi > plusDi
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
            else -> strictClamp((0.5 - posInRange) * 1.10, -0.65, 0.65)
        }

        // --- 6. Volume Profile (POC / VAH / VAL Smooth ATR Distance) ---
        val pocAtr = (price - vp.poc) / atr14
        val vpSigned = when {
            price > vp.vah && dowSigned >= 0.0 -> strictClamp(0.55 + tanh(pocAtr * 0.3) * 0.25, 0.35, 0.82)
            price < vp.valPrice && dowSigned <= 0.0 -> -strictClamp(0.55 + tanh(abs(pocAtr) * 0.3) * 0.25, 0.35, 0.82)
            else -> strictClamp(tanh(pocAtr * 0.55) * 0.50, -0.55, 0.55)
        }

        // --- 7. Wyckoff Phase ---
        val cmfValidVal = cmfReading.value
        val rvolValidVal = rvolReading.value
        val (wyckoffSigned, wyckoffPhaseFa) = when {
            ema50SlopeAtr > 0.42 && price > ema20 && (cmfValidVal != null && cmfValidVal > 0.03) -> 0.76 to "فاز صعودی (Markup)"
            ema50SlopeAtr < -0.42 && price < ema20 && (cmfValidVal != null && cmfValidVal < -0.03) -> -0.76 to "فاز نزولی (Markdown)"
            posInRange < 0.38 && (cmfValidVal != null && cmfValidVal > 0.04) && (squeezeNow || (rvolValidVal != null && rvolValidVal >= 1.15)) -> 0.60 to "انباشت هوشمند (Accumulation)"
            posInRange > 0.62 && (cmfValidVal != null && cmfValidVal < -0.04) && (squeezeNow || (rvolValidVal != null && rvolValidVal >= 1.15)) -> -0.60 to "توزیع هوشمند (Distribution)"
            ema50SlopeAtr > 0.14 -> 0.36 to "بازانباشت (Re-Accumulation)"
            ema50SlopeAtr < -0.14 -> -0.36 to "بازتوزیع (Re-Distribution)"
            else -> 0.0 to "فاز تعادل و رنج"
        }

        // --- 8. Momentum RSI + Regular & Hidden Divergence + TSI + UO (strictly renormalized over valid readings) ---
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
        val rsiSignedRaw = weightedAverageStrict(
            listOf(rsiBase to 0.42, rsiDiv to 0.32, tsiNorm to 0.16, uoNorm to 0.10),
            lo = -0.95,
            hi = 0.95
        )
        val rsiSigned = rsiSignedRaw ?: Double.NaN

        // --- 9. Trend EMA Ribbon + True ATR Supertrend Distance ---
        var emaScore = 0.0
        var emaWeight = 0.0
        emaScore += if (price > ema20) 0.20 else -0.20
        emaWeight += 0.20
        emaScore += if (ema20 > ema50) 0.25 else -0.25
        emaWeight += 0.25
        if (ema200Valid) {
            emaScore += if (ema50 > ema200) 0.23 else -0.23
            emaWeight += 0.23
        }
        val stDistAtr = tanh((price - supertrendLine) / (atr14 * 1.6))
        emaScore += supertrendDir * 0.20 + stDistAtr * 0.12
        emaWeight += 0.32
        val emaRibbonSigned = strictClamp(if (emaWeight > 0.0) emaScore / emaWeight else 0.0, -1.0, 1.0)

        // --- 10. MACD Impulse & 2-Bar Acceleration ---
        val macdNorm = tanh(macdHist / (atr14 * 0.42))
        val macdAccel1 = tanh((macdHist - prevMacdHist) / (atr14 * 0.22))
        val macdAccel2 = tanh((macdHist - prev2MacdHist) / (atr14 * 0.35))
        val macdSigned = strictClamp(macdNorm * 0.58 + macdAccel1 * 0.26 + macdAccel2 * 0.16, -0.95, 0.95)

        // --- 11. Orderflow / Intrabar Delta + CMF + MFI + Continuous OBV Slope ---
        val obvEma = IndicatorMath.ema(obvSeries, 20)
        val obvSlope = if (n >= 6) obvSeries.last() - obvEma.last() else 0.0
        val deltaSlice = closedBars.takeLast(5)
        val deltaVolSum = deltaSlice.sumOf { it.volume }
        val hasDeltaVolume = deltaVolSum.isFinite() && deltaVolSum > 1e-9
        val obvDir = if (hasDeltaVolume) tanh(obvSlope / (deltaVolSum * 1.4)) * 0.65 else Double.NaN
        val intrabarDelta = if (hasDeltaVolume && deltaSlice.all { it.range > 0.0 }) {
            deltaSlice.sumOf { ((it.close - it.open) / it.range) * it.volume } / deltaVolSum
        } else {
            Double.NaN
        }
        val mfiNorm = mfiReading.value?.let { StrictIndicatorMath.clampOrNull((it - 50.0) / 34.0, -1.0, 1.0) }
        val cmfNorm = cmfReading.value?.let { StrictIndicatorMath.clampOrNull(it * 3.0, -1.0, 1.0) }
        val orderflowSignedRaw = weightedAverageStrict(
            listOf(cmfNorm to 0.36, intrabarDelta.takeIf { it.isFinite() } to 0.24, mfiNorm to 0.22, obvDir.takeIf { it.isFinite() } to 0.18),
            lo = -0.95,
            hi = 0.95
        )
        val orderflowSigned = orderflowSignedRaw ?: Double.NaN

        // --- 12. Volatility / Compression-Duration-Aware TTM Keltner Squeeze ---
        val momTurn = macdHist - prevMacdHist
        val momDir = when {
            macdHist > 0.0 && momTurn >= 0.0 -> 1.0
            macdHist < 0.0 && momTurn <= 0.0 -> -1.0
            momTurn > 0.0 -> 0.55
            else -> -0.55
        }
        val durBoost = StrictIndicatorMath.clampOrNull(squeezeDuration / 8.0, 0.0, 0.30) ?: 0.0
        val highRvol = rvolValidVal != null && rvolValidVal >= 1.15
        val squeezeSigned = if (!macdHist.isFinite() || !atr14.isFinite()) {
            Double.NaN
        } else when {
            squeezeRelease && highRvol -> momDir * (0.76 + durBoost * 0.6)
            squeezeRelease -> momDir * (0.54 + durBoost * 0.4)
            squeezeNow -> momDir * (0.18 + durBoost * 0.35)
            else -> momDir * 0.15
        }

        // --- 13. Structural Support / Resistance Zones (Smooth Proximity Decay) ---
        val distToResAtr = (resistance - price) / atr14
        val distToSupAtr = (price - support) / atr14
        val bullReact = if (last.isBull || last.lowerWick > last.body) 1.0 else 0.45
        val bearReact = if (!last.isBull || last.upperWick > last.body) 1.0 else 0.45
        val rvolBonus = rvolValidVal?.let { StrictIndicatorMath.clampOrNull((it - 1.0) * 0.22, 0.0, 0.24) } ?: 0.0
        val srSigned = when {
            price > resistance && last.isBull -> StrictIndicatorMath.clampOrNull(0.58 + rvolBonus, 0.52, 0.82) ?: 0.58
            price < support && !last.isBull -> -(StrictIndicatorMath.clampOrNull(0.58 + rvolBonus, 0.52, 0.82) ?: 0.58)
            distToSupAtr in -0.25..1.4 && distToSupAtr <= distToResAtr ->
                StrictIndicatorMath.clampOrNull((0.62 - max(0.0, distToSupAtr) * 0.26) * bullReact, 0.10, 0.65) ?: 0.10
            distToResAtr in -0.25..1.4 && distToResAtr < distToSupAtr ->
                -(StrictIndicatorMath.clampOrNull((0.62 - max(0.0, distToResAtr) * 0.26) * bearReact, 0.10, 0.65) ?: 0.10)
            else -> StrictIndicatorMath.clampOrNull((distToResAtr - distToSupAtr) * 0.09, -0.35, 0.35) ?: 0.0
        }

        // --- 14. Strict Goichi Hosoda Ichimoku Kinko Hyo (9 / 26 / 52, displacement strictly 26) ---
        val strictAtrForIchi = StrictIndicatorMath.atr(closedBars, 14).value
        val strictIchi = StrictPriceActionIchimoku.analyzeIchimokuStrict(closedBars, strictAtrForIchi)
        val (ichiSignedRaw, ichimokuSnap) = PriceActionIchimokuAnalyzer.toSnapshot(strictIchi, closedBars)
        val ichiValid = strictIchi.valid && ichiSignedRaw.isFinite()
        val ichiSigned = if (ichiValid) ichiSignedRaw else 0.0

        // --- Institutional Pure Price Action (Patterns, S/R Flip, BOS vs Fakeout, EQH/EQL, ER/CHOP) ---
        val priceActionSnap = PriceActionIchimokuAnalyzer.analyzePriceAction(
            bars = closedBars,
            pivots = pivots,
            support = support,
            resistance = resistance,
            ema20 = ema20,
            kijun = ichimokuSnap.kijun,
            atr14 = atr14,
            rvol = rvol,
            dowSigned = dowSigned
        )

        // Blend Pure Price Action structure confirmation & fakeout damping into Engine #1 (Dow + Price Action Structure)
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
        val dowPaSigned = strictClamp(
            dowSigned * 0.72 + priceActionSnap.patternStrength * 0.24 + bodyBosBonus + fakeoutDamp,
            -0.96,
            0.96
        )
        val dowDetailFa = buildString {
            append(bosChochFa)
            if (priceActionSnap.patternDirection != SignalDirection.NEUTRAL) {
                append(" · ${priceActionSnap.patternNameFa}")
            }
            if (priceActionSnap.bosBodyConfirmed) append(" · BOS با بدنه")
            if (priceActionSnap.fakeoutWarningFa.isNotBlank()) append(" · هشدار فیک‌اوت")
        }

        // Enhance Engine #13 (Structural S/R Zones) with Multi-Touch & S/R Flip awareness
        val flipBoost = when {
            priceActionSnap.srFlipZoneFa.contains("Bullish S/R Flip") -> 0.24
            priceActionSnap.srFlipZoneFa.contains("Bearish S/R Flip") -> -0.24
            else -> 0.0
        }
        val touchBonus = when {
            srSigned > 0.15 && priceActionSnap.supportTouches >= 2 -> 0.08
            srSigned < -0.15 && priceActionSnap.resistanceTouches >= 2 -> -0.08
            else -> 0.0
        }
        val srEnhancedSigned = strictClamp(srSigned * 0.85 + flipBoost + touchBonus, -0.95, 0.95)
        val srDetailFa = buildString {
            append("حمایت ${formatSmartPrice(support)} (${priceActionSnap.supportTouches} برخورد) | مقاومت ${formatSmartPrice(resistance)} (${priceActionSnap.resistanceTouches} برخورد)")
            if (flipBoost != 0.0) append(" · S/R Flip")
        }

        // --- 15. ADX / DMI Trend Regime ---
        val diDiff = (plusDi - minusDi) / max(plusDi + minusDi, 1.0)
        val adxStrength = strictClamp((adx14 - 14.0) / 25.0, 0.0, 1.0)
        val adxSigned = strictClamp(diDiff * (0.35 + 0.65 * adxStrength), -0.95, 0.95)

        // --- 16. VWAP Institutional Auction Confluence (Continuous Overextension Taper) ---
        val vwapDistAtr = (price - vwap) / atr14
        val vwapSigned = when {
            abs(vwapDistAtr) <= 2.2 -> strictClamp(vwapDistAtr * 0.40, -0.84, 0.84)
            vwapDistAtr > 2.2 -> strictClamp(0.84 - (vwapDistAtr - 2.2) * 0.22, 0.20, 0.84)
            else -> -strictClamp(0.84 - (abs(vwapDistAtr) - 2.2) * 0.22, 0.20, 0.84)
        }

        fun makeEngine(id: String, nameFa: String, cat: String, signed: Double, weightConf: Double, detailFa: String): SubEngineResult {
            val available = signed.isFinite() && weightConf.isFinite() && weightConf > 0.0
            if (!available) {
                return SubEngineResult(id, nameFa, cat, Double.NaN, Double.NaN, 0.0, "$detailFa · داده معتبر ناکافی")
            }
            val clamped = strictClamp(signed, -1.0, 1.0)
            val s10 = strictClamp(5.0 + clamped * 4.8, 0.2, 9.8)
            return SubEngineResult(id, nameFa, cat, s10, clamped, weightConf, detailFa)
        }

        // STRICTLY 16 ENGINES (no 17th engine added!)
        val engines = listOf(
            makeEngine("dow_structure_bos_choch", "ساختار داو و پرایس‌اکشن (BOS / PA)", "ساختار", dowPaSigned, if (ema50.isFinite() && atr14.isFinite()) 1.45 else 0.0, dowDetailFa),
            makeEngine("smc_order_blocks", "اردربلاک‌های اسمارت‌مانی", "SMC", obSigned, if (atr14.isFinite()) 1.05 else 0.0, "OB صعودی: ${orderBlocks.count { it.isBullish && !it.mitigated }} | نزولی: ${orderBlocks.count { !it.isBullish && !it.mitigated }}"),
            makeEngine("smc_fvg_imbalance", "گپ ارزش منصفانه (FVG)", "SMC", fvgSigned, if (atr14.isFinite()) 0.85 else 0.0, "FVG باز صعودی: $unmitBullFvgs | نزولی: $unmitBearFvgs"),
            makeEngine("smc_liquidity_sweeps", "جاروی نقدینگی (Liquidity Sweep)", "SMC", sweepSigned, 1.00, sweepDetail),
            makeEngine("smc_premium_discount", "تعادل پریمیوم/دیسکانت", "SMC", pdSigned, 0.80, "موقعیت در رنج: ${(posInRange * 100).toInt()}%"),
            makeEngine("volume_profile_poc_va", "پروفیل حجم (POC / VA)", "حجم", vpSigned, if (closedBars.takeLast(min(96, n)).sumOf { it.volume } > 0.0) 1.05 else 0.0, "POC: ${formatSmartPrice(vp.poc)}"),
            makeEngine("wyckoff_phase", "چرخه‌های وایکوف", "ساختار", wyckoffSigned, if (ema50.isFinite() && atr14.isFinite()) 1.05 else 0.0, wyckoffPhaseFa),
            makeEngine(
                "momentum_rsi_multi_div",
                "مومنتوم RSI / TSI / واگرایی",
                "مومنتوم",
                rsiSigned,
                if (rsiSignedRaw != null) 1.15 else 0.0,
                "RSI=${rsiReading.value?.let { "%.1f".format(it) } ?: "—"} | TSI=${tsiReading.value?.let { "%.1f".format(it) } ?: "—"} | UO=${uoReading.value?.let { "%.1f".format(it) } ?: "—"}"
            ),
            makeEngine(
                "trend_ema_ribbon",
                "روند EMA و Supertrend",
                "روند",
                emaRibbonSigned,
                if (ema50.isFinite() && atr14.isFinite()) 1.40 else 0.0,
                buildString {
                    append(if (supertrendDir > 0) "سوپرترند صعودی | " else "سوپرترند نزولی | ")
                    when {
                        ema200Valid && ema50.isFinite() -> append("EMA20/50/200")
                        ema50.isFinite() -> append("EMA20/50 (EMA200: ناکافی $n<200)")
                        else -> append("EMA20 معتبر | EMA50/EMA200: ناکافی")
                    }
                }
            ),
            makeEngine("macd_impulse_accel", "شتاب و ایمپالس MACD", "مومنتوم", macdSigned, if (macdHist.isFinite() && atr14.isFinite()) 1.10 else 0.0, "Hist=${"%.4f".format(macdHist)}"),
            makeEngine(
                "orderflow_delta_volume",
                "جریان سفارش، دلتا و CMF/MFI",
                "حجم",
                orderflowSigned,
                if (orderflowSignedRaw != null) 1.25 else 0.0,
                "CMF=${cmfReading.value?.let { "%.2f".format(it) } ?: "—"} | Delta=${"%+.2f".format(intrabarDelta)} | RVOL=${rvolReading.value?.let { "${"%.2f".format(it)}x" } ?: "—"}"
            ),
            makeEngine("volatility_keltner_squeeze", "فشردگی و انفجار TTM Squeeze", "نوسان", squeezeSigned, if (squeezeSigned.isFinite()) 0.95 else 0.0, if (squeezeRelease) "رهاسازی اسکوئیز فعال!" else if (squeezeNow) "فشردگی ${squeezeDuration} کندلی فعال" else "نوسان عادی (BBW=${"%.1f".format(bbWidthPct)}%)"),
            makeEngine("sr_structural_zones", "نواحی حمایت/مقاومت و S/R Flip", "ساختار", srEnhancedSigned, if (atr14.isFinite()) 1.15 else 0.0, srDetailFa),
            makeEngine("ichimoku_kinko_hyo", "ایچیموکو کینکو هیو (۸ فاکتوره دقیق)", "روند", ichiSigned, if (ichiValid) 1.30 else 0.0, ichimokuSnap.summaryFa),
            makeEngine("adx_dmi_regime", "قدرت روند ADX / DMI", "روند", adxSigned, if (adx14.isFinite()) 1.15 else 0.0, "ADX=${"%.1f".format(adx14)} | +DI=${"%.1f".format(plusDi)} | -DI=${"%.1f".format(minusDi)}"),
            makeEngine("vwap_auction_confluence", "حراج نهادی VWAP", "حجم", vwapSigned, if (vwap.isFinite() && atr14.isFinite()) 1.10 else 0.0, "VWAP: ${formatSmartPrice(vwap)} (${"%+.2f".format(vwapDistAtr)} ATR)")
        )

        // Regime-Adaptive Dynamic Weighting across the STRICTLY 16 engines:
        // In strong trends (high ADX), trend/structure/momentum engines earn higher weight;
        // In range/compression regimes (low ADX), SMC/S&R/Volume-Profile/Squeeze engines earn higher weight.
        val trendRegime = strictClamp((adx14 - 16.0) / 14.0, 0.0, 1.0)
        val trendEngineIds = setOf(
            "dow_structure_bos_choch", "trend_ema_ribbon", "adx_dmi_regime",
            "ichimoku_kinko_hyo", "macd_impulse_accel"
        )
        val rangeEngineIds = setOf(
            "smc_order_blocks", "smc_liquidity_sweeps", "smc_premium_discount",
            "sr_structural_zones", "volume_profile_poc_va", "volatility_keltner_squeeze"
        )

        var weightedSum = 0.0
        var totalWeight = 0.0
        var bullCount = 0
        var bearCount = 0
        var neutralCount = 0
        var activeEngineCount = 0
        var bullPower = 0.0
        var bearPower = 0.0
        for (e in engines) {
            if (e.confidence <= 0.0) continue // Exclude invalid/insufficient engines (e.g., Ichimoku < 78 bars)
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
        val avgSigned = if (totalWeight > 0.0) weightedSum / totalWeight else Double.NaN

        // Compute 5-Pillar Category Scores (0..10) from the active engines
        val pillarOrder = listOf("روند", "ساختار", "SMC", "مومنتوم", "حجم")
        val pillarSignedMap = LinkedHashMap<String, Double>()
        val pillarScores = LinkedHashMap<String, Double>()
        for (p in pillarOrder) {
            val group = if (p == "حجم") {
                engines.filter { it.confidence > 0.0 && (it.category == "حجم" || it.category == "نوسان") }
            } else {
                engines.filter { it.confidence > 0.0 && it.category == p }
            }
            val pSigned = if (group.isNotEmpty()) group.map { it.signedSignal }.average() else Double.NaN
            pillarSignedMap[p] = pSigned
            pillarScores[p] = if (pSigned.isFinite()) strictClamp(5.0 + pSigned * 4.8, 0.2, 9.8) else Double.NaN
        }

        // Multi-Pillar Confluence Boost & Low-Volume Trap Damping
        val pTrend = pillarSignedMap["روند"] ?: Double.NaN
        val pStruct = pillarSignedMap["ساختار"] ?: Double.NaN
        val pMom = pillarSignedMap["مومنتوم"] ?: Double.NaN
        val pVol = pillarSignedMap["حجم"] ?: Double.NaN
        val allCoreBull = pTrend >= 0.22 && pStruct >= 0.18 && pMom >= 0.18 && pVol >= 0.15
        val allCoreBear = pTrend <= -0.22 && pStruct <= -0.18 && pMom <= -0.18 && pVol <= -0.15
        val priceDir = (pTrend + pStruct) * 0.5
        val volumeTrap = (priceDir >= 0.28 && pVol <= -0.18) || (priceDir <= -0.28 && pVol >= 0.18)

        val pillarFactor = when {
            allCoreBull || allCoreBear -> 1.07
            volumeTrap -> 0.86
            else -> 1.0
        }

        // Trade-Grade Calibration Guards (Full San-Yaku Ichimoku + Al Brooks Candle Close + Donchian Frontier + Scale-Invariant PPO + Zero-Lookahead Analog)
        var tradeGradeFactor = 1.0
        val lastBarClosePos = ((last.close - last.low) / last.range).coerceIn(0.0, 1.0)
        val ret3Atr = if (n >= 4) (price - closedBars[n - 4].close) / atr14 else 0.0
        val ema12Series = IndicatorMath.ema(closes, 12)
        val ema26Series = IndicatorMath.ema(closes, 26)
        val ppoSeries = List(n) { i ->
            val denom = ema26Series[i].coerceAtLeast(1e-9)
            ((ema12Series[i] - denom) / denom) * 100.0
        }
        val ppoSignalSeries = IndicatorMath.ema(ppoSeries, 9)
        val ppoLine = ppoSeries.last()
        val ppoHist = ppoLine - ppoSignalSeries.last()
        val analogSnap = MasterMarketForecastEngine.matchHistoricalAnalogs(closedBars, atr14)

        val bosConfirmed = priceActionSnap.bosBodyConfirmed
        val dirClosePos = if (avgSigned >= 0.0) lastBarClosePos else 1.0 - lastBarClosePos
        val distToBoundaryAtr = if (avgSigned >= 0.0) (resistance - price) / atr14 else (price - support) / atr14
        val signedEma20DistAtr = ((price - ema20) / atr14) * (if (avgSigned >= 0.0) 1.0 else -1.0)
        val signedKijunDistAtr: Double? = if (ichiValid && ichimokuSnap.kijunDistAtr.isFinite()) {
            ichimokuSnap.kijunDistAtr * (if (avgSigned >= 0.0) 1.0 else -1.0)
        } else null
        val signedRet3Atr = if (avgSigned >= 0.0) ret3Atr else -ret3Atr
        val dirRsi: Double? = rsiValidVal?.let { if (avgSigned >= 0.0) it else 100.0 - it }
        val ppoOpposes = (avgSigned > 0.0 && (ppoLine <= 0.0 || ppoHist < -0.18)) ||
            (avgSigned < 0.0 && (ppoLine >= 0.0 || ppoHist > 0.18))
        val futureKumoOpposes = ichiValid && (
            (avgSigned > 0.0 && !ichimokuSnap.futureCloudBullish) ||
                (avgSigned < 0.0 && ichimokuSnap.futureCloudBullish)
            )
        val analogOpposes = analogSnap.matchedCount >= 5 && (
            (avgSigned > 0.0 && analogSnap.bullishWinRatePct < 35) ||
                (avgSigned < 0.0 && analogSnap.bullishWinRatePct > 65)
            )
        val cmfOpposes = cmfValidVal != null && ((avgSigned > 0.0 && cmfValidVal < -0.05) || (avgSigned < 0.0 && cmfValidVal > 0.05))
        val tkOpposes = ichiValid && (
            (avgSigned > 0.0 && ichimokuSnap.tenkan <= ichimokuSnap.kijun) ||
                (avgSigned < 0.0 && ichimokuSnap.tenkan >= ichimokuSnap.kijun)
            )
        // Wilder ADX Exhaustion & Keltner Climax Guards (blocks late-cycle snapback unless in smooth high-ER runaway trend)
        val erValid = priceActionSnap.efficiencyRatio.isFinite()
        val chopValid = priceActionSnap.choppinessIndex.isFinite()
        val adxExhausted = adx14 > 36.0 && (!erValid || priceActionSnap.efficiencyRatio < 0.62)
        val climaxOverextended = (signedEma20DistAtr > 2.45 && (!erValid || priceActionSnap.efficiencyRatio < 0.60))

        if (ichiValid && ichimokuSnap.priceVsCloud == "INSIDE") {
            tradeGradeFactor *= 0.65 // Dead chop inside Kumo — prevent false trade conviction
        }
        if (erValid && priceActionSnap.efficiencyRatio < 0.32) {
            tradeGradeFactor *= 0.64 // Low Kaufman trend efficiency (multi-cycle zig-zag noise regime)
        }
        if (chopValid && priceActionSnap.choppinessIndex > 48.0) {
            tradeGradeFactor *= 0.66 // Multi-week sideways chop regime where breakouts mean-revert
        }
        if (adx14 < 20.0) {
            tradeGradeFactor *= 0.72 // Weak trend strength lacks multi-bar follow-through
        }
        if (adxExhausted) {
            tradeGradeFactor *= 0.70 // Wilder ADX exhaustion zone (>36 without smooth ER) — high mean-reversion snapback risk
        }
        if (ichiValid && !ichimokuSnap.chikouOpenSpace) {
            tradeGradeFactor *= 0.72 // Hosoda Chikou-blocked congestion penalty
        }
        val stOpposes = (avgSigned > 0.0 && supertrendDir < 0) || (avgSigned < 0.0 && supertrendDir > 0)
        if (stOpposes) {
            tradeGradeFactor *= 0.72 // Counter-SuperTrend volatility floor penalty
        }
        if (tkOpposes) {
            tradeGradeFactor *= 0.80 // Hosoda San-Yaku #3 TK misalignment penalty
        }
        if (futureKumoOpposes) {
            tradeGradeFactor *= 0.94 // Mild soft weight only (avoids 52-bar lagging Catch-22 on fresh breakouts)
        }
        if (ppoOpposes) {
            tradeGradeFactor *= 0.72 // Scale-invariant PPO trend/histogram rolling over against direction
        }
        if (analogOpposes) {
            tradeGradeFactor *= 0.74 // Strong statistical analog conflict (>=5 matches, <35% win rate)
        }
        if (dirRsi != null && dirRsi < 54.0) {
            tradeGradeFactor *= 0.76 // Cardwell RSI regime: weak range momentum lacks follow-through
        }
        if (signedRet3Atr < 0.32) {
            tradeGradeFactor *= 0.76 // Stalled/fading move without active 3-bar breakout expansion
        }
        if (signedEma20DistAtr < 0.55) {
            tradeGradeFactor *= 0.80 // Price still hugging EMA20 mean-reversion magnet
        }
        if (signedKijunDistAtr != null && signedKijunDistAtr < 0.40) {
            tradeGradeFactor *= 0.84 // Price hovering on Kijun equilibrium magnet
        }
        if (dirClosePos < 0.45) {
            tradeGradeFactor *= 0.74 // Al Brooks trigger-bar opposing close rejection guard
        }
        if (distToBoundaryAtr > 0.70) {
            tradeGradeFactor *= 0.74 // Mid-range no-edge zone (far from active Donchian breakout/breakdown frontier)
        }
        val fakeoutOpposesSignal = (priceActionSnap.fakeoutWarningFa.contains("صعودی") && avgSigned > 0.0) ||
            (priceActionSnap.fakeoutWarningFa.contains("نزولی") && avgSigned < 0.0)
        if (fakeoutOpposesSignal) {
            tradeGradeFactor *= 0.78 // Wick fakeout trap opposing raw signal
        }
        // True Blow-Off / Keltner Climax Guard: dampen overextended spikes (>2.45 ATR) unless smooth high-ER runaway trend
        val opposingPaPattern = (avgSigned > 0.0 && priceActionSnap.patternDirection == SignalDirection.SHORT && priceActionSnap.patternStrength <= -0.45) ||
            (avgSigned < 0.0 && priceActionSnap.patternDirection == SignalDirection.LONG && priceActionSnap.patternStrength >= 0.45)
        if (climaxOverextended ||
            ((signedEma20DistAtr > 2.20 || (signedKijunDistAtr != null && signedKijunDistAtr > 3.20)) && (opposingPaPattern || (ichiValid && ichimokuSnap.flatKijunMagnet)))
        ) {
            tradeGradeFactor *= 0.76
        } else if (ichiValid && ichimokuSnap.flatKijunMagnet && signedKijunDistAtr != null && signedKijunDistAtr > 2.85) {
            tradeGradeFactor *= 0.88
        }
        // Clean Institutional Alignment Boost (San-Yaku + Sweet-Spot Wilder Trend + Active Expansion + Donchian Frontier)
        val paIchiConfluence = ichiValid && (
            (ichiSigned >= 0.35 && priceActionSnap.score0To10 >= 6.5 && avgSigned > 0.0) ||
                (ichiSigned <= -0.35 && priceActionSnap.score0To10 <= 3.5 && avgSigned < 0.0)
            )
        if (paIchiConfluence && ichimokuSnap.chikouOpenSpace && !stOpposes && !tkOpposes && !ppoOpposes && !analogOpposes &&
            adx14 >= 20.0 && !adxExhausted && !climaxOverextended &&
            erValid && priceActionSnap.efficiencyRatio >= 0.35 && chopValid && priceActionSnap.choppinessIndex <= 47.0 &&
            dirClosePos >= 0.50 && distToBoundaryAtr <= 0.60 && signedRet3Atr >= 0.40 && signedEma20DistAtr >= 0.65
        ) {
            tradeGradeFactor *= 1.10
        }
        if (bosConfirmed && ichiValid && ichimokuSnap.chikouOpenSpace && !stOpposes && !analogOpposes && !adxExhausted) {
            tradeGradeFactor *= 1.06
        }

        // Continuous magnitude-aware + count-based contradiction penalty
        val minOpp = min(bullCount, bearCount)
        val countConflict = if (minOpp >= 4) ((minOpp - 3) * 0.05).coerceAtMost(0.24) else 0.0
        val totalPower = if (activeEngineCount > 0) (bullPower + bearPower).coerceAtLeast(1e-6) else Double.NaN
        val powerConflictRatio = if (totalPower.isFinite()) min(bullPower, bearPower) / totalPower else Double.NaN
        val powerConflict = if (powerConflictRatio > 0.28) ((powerConflictRatio - 0.28) * 0.55).coerceAtMost(0.16) else 0.0
        val contradictionPenalty = (countConflict + powerConflict).coerceAtMost(0.32)

        val adjustedSigned = StrictIndicatorMath.clampOrNull(
            avgSigned * pillarFactor * tradeGradeFactor * (1.0 - contradictionPenalty),
            -1.0,
            1.0
        ) ?: Double.NaN

        val score10 = StrictIndicatorMath.clampOrNull(5.0 + adjustedSigned * 4.8, 0.2, 9.8) ?: Double.NaN
        val score100 = score10 * 10.0

        val techCleanRegime = ichiValid &&
            erValid && priceActionSnap.efficiencyRatio >= 0.32 &&
            chopValid && priceActionSnap.choppinessIndex <= 48.0 &&
            adx14 >= 20.0 &&
            !adxExhausted &&
            !climaxOverextended &&
            ichimokuSnap.priceVsCloud != "INSIDE" &&
            ichimokuSnap.priceVsCloud != "UNKNOWN" &&
            ichimokuSnap.chikouOpenSpace &&
            !stOpposes &&
            !tkOpposes &&
            (!cmfOpposes || bosConfirmed) &&
            !ppoOpposes &&
            !analogOpposes &&
            dirRsi != null && dirRsi >= 54.0 &&
            signedRet3Atr >= 0.32 &&
            signedEma20DistAtr >= 0.55 &&
            signedKijunDistAtr != null && signedKijunDistAtr >= 0.40 &&
            distToBoundaryAtr <= 0.70 &&
            dirClosePos >= 0.45 &&
            !fakeoutOpposesSignal

        val direction = when {
            techCleanRegime && adjustedSigned >= 0.14 && bullCount >= bearCount + 2 -> SignalDirection.LONG
            techCleanRegime && adjustedSigned <= -0.14 && bearCount >= bullCount + 2 -> SignalDirection.SHORT
            else -> SignalDirection.NEUTRAL
        }

        val agreement = if (activeEngineCount > 0) max(bullCount, bearCount).toDouble() / activeEngineCount.toDouble() else Double.NaN
        val powerDominance = if (totalPower.isFinite()) abs(bullPower - bearPower) / totalPower else Double.NaN
        val confidence = if (activeEngineCount > 0 && agreement.isFinite() && powerDominance.isFinite() && adjustedSigned.isFinite()) {
            strictClamp(
                (agreement * 0.45 + powerDominance * 0.25 + abs(adjustedSigned) * 0.30 - contradictionPenalty * 0.45) * 100.0 *
                    (if (ichiValid && ichimokuSnap.priceVsCloud == "INSIDE" && chopValid && priceActionSnap.choppinessIndex > 60.0) 0.85 else 1.0),
                15.0,
                96.0
            )
        } else {
            Double.NaN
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
            poc = vp.poc,
            vah = vp.vah,
            valPrice = vp.valPrice,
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
                "DATA_CONTRACT" to if (dataContract != null) IndicatorValidityStatus.VALID else IndicatorValidityStatus.INSUFFICIENT_BARS,
                "EMA200" to ema200Reading.status,
                "EMA20" to StrictIndicatorMath.ema(closes, 20).status,
                "EMA50" to StrictIndicatorMath.ema(closes, 50).status,
                "ATR14" to if (atrReading.status == IndicatorValidityStatus.VALID && (atrReading.value ?: 0.0) <= 0.0) IndicatorValidityStatus.ZERO_DENOMINATOR else atrReading.status,
                "ADX14" to adxReading.status,
                "MACD" to macdReading.status,
                "VWAP" to vwapReading.status,
                "RSI14" to rsiReading.status,
                "TSI" to tsiReading.status,
                "UO" to uoReading.status,
                "CMF20" to cmfReading.status,
                "MFI14" to mfiReading.status,
                "RVOL20" to rvolReading.status,
                "ER14" to StrictIndicatorMath.efficiencyRatio(closes, 14).status,
                "CHOP14" to StrictIndicatorMath.choppinessIndex(closedBars, 14).status,
                "ICHIMOKU" to strictIchi.status
            )
        )
    }

    /**
     * Builds a 12-step dashed Future Price Trajectory aligned with the 3-Brain consensus,
     * Carbon Master Forecast (expectedPrice12 + liquidity magnets + bull/bear skew),
     * ATR volatility envelope, EMA20/Kijun/S&R pullback retest dynamics, and TradePlan targets.
     */
    fun buildFutureProjection(
        tech: TechnicalBrainResult,
        consensus: UnifiedConsensus,
        plan: TradePlan,
        steps: Int = 12,
        forecast: MasterMarketForecast? = null
    ): List<FutureProjectionPoint> {
        val lastPrice = tech.lastClose.coerceAtLeast(1e-9)
        val atr = tech.atr14.coerceAtLeast(lastPrice * 0.002)
        val points = ArrayList<FutureProjectionPoint>(steps + 1)
        points.add(FutureProjectionPoint(0, lastPrice, lastPrice, lastPrice))

        val edgeStrength = strictClamp(abs(consensus.unifiedScore0To100 - 50.0) / 35.0, 0.15, 1.0)
        val confScale = strictClamp(consensus.confidence0To100 / 85.0, 0.55, 1.10)
        val adxBoost = strictClamp(tech.adx14 / 35.0, 0.40, 1.15)
        val probSkew = if (forecast != null) {
            strictClamp((forecast.bullProbPct - forecast.bearProbPct) / 100.0, -0.80, 0.80)
        } else 0.0

        for (step in 1..steps) {
            val t = step.toDouble() / steps.toDouble()
            val bandWidth = atr * (0.38 / confScale.coerceAtLeast(0.6)) * sqrt(step.toDouble())
            val baseCenter = when (consensus.direction) {
                SignalDirection.LONG -> {
                    val planTarget = if (plan.tp1 > lastPrice) {
                        val reachFactor = strictClamp(0.60 + 0.40 * edgeStrength * confScale, 0.55, 1.08)
                        lastPrice + (plan.tp1 - lastPrice) * reachFactor
                    } else {
                        lastPrice + atr * (1.8 + 1.3 * edgeStrength)
                    }
                    val blendedTarget = if (forecast != null && forecast.expectedPrice12 > lastPrice) {
                        val magnetTarget = if (forecast.upperMagnetPrice > lastPrice) forecast.upperMagnetPrice else planTarget
                        planTarget * 0.50 + forecast.expectedPrice12 * 0.35 + magnetTarget * 0.15
                    } else planTarget
                    // Model realistic pullback toward EMA20/Kijun/Support on steps 1..4 if currently extended
                    val pullAnchor = max(tech.ema20, max(tech.support, tech.ichimoku.kijun.takeIf { tech.ichimoku.valid && it > 0.0 && it < lastPrice } ?: tech.support))
                    val stretchAtr = ((lastPrice - pullAnchor) / atr).coerceIn(0.0, 2.2)
                    val retestDip = -atr * 0.28 * stretchAtr * sin(t * PI) * (1.0 - t)
                    val ease = t * (0.72 + 0.28 * t) * adxBoost.coerceIn(0.85, 1.10)
                    (lastPrice + (blendedTarget - lastPrice) * ease.coerceAtMost(1.12) + retestDip)
                        .coerceAtLeast(lastPrice * 0.5)
                }
                SignalDirection.SHORT -> {
                    val planTarget = if (plan.tp1 < lastPrice && plan.tp1 > 0.0) {
                        val reachFactor = strictClamp(0.60 + 0.40 * edgeStrength * confScale, 0.55, 1.08)
                        lastPrice - (lastPrice - plan.tp1) * reachFactor
                    } else {
                        lastPrice - atr * (1.8 + 1.3 * edgeStrength)
                    }
                    val blendedTarget = if (forecast != null && forecast.expectedPrice12 < lastPrice && forecast.expectedPrice12 > 0.0) {
                        val magnetTarget = if (forecast.lowerMagnetPrice in (lastPrice * 0.3)..lastPrice) forecast.lowerMagnetPrice else planTarget
                        planTarget * 0.50 + forecast.expectedPrice12 * 0.35 + magnetTarget * 0.15
                    } else planTarget
                    val bounceAnchor = min(tech.ema20, min(tech.resistance, tech.ichimoku.kijun.takeIf { tech.ichimoku.valid && it > lastPrice } ?: tech.resistance))
                    val stretchAtr = ((bounceAnchor - lastPrice) / atr).coerceIn(0.0, 2.2)
                    val retestBounce = atr * 0.28 * stretchAtr * sin(t * PI) * (1.0 - t)
                    val ease = t * (0.72 + 0.28 * t) * adxBoost.coerceIn(0.85, 1.10)
                    (lastPrice - (lastPrice - blendedTarget) * ease.coerceAtMost(1.12) + retestBounce)
                        .coerceAtLeast(lastPrice * 0.1)
                }
                SignalDirection.NEUTRAL -> {
                    val kijunRef = tech.ichimoku.kijun.takeIf { tech.ichimoku.valid && it > 0.0 } ?: tech.ema20
                    val anchor = (tech.ema20 + tech.poc + kijunRef) / 3.0
                    val amp = atr * 0.56
                    val forecastDrift = if (forecast != null && forecast.expectedPrice12 > 0.0) {
                        (forecast.expectedPrice12 - lastPrice) * (t * 0.65)
                    } else {
                        (anchor - lastPrice) * (t * 0.55) + atr * probSkew * t * 0.85
                    }
                    val raw = lastPrice + forecastDrift + sin(t * 2.5 * PI) * amp * (1.0 - 0.28 * t)
                    raw.coerceIn(
                        min(lastPrice * 0.85, tech.support - atr * 0.35),
                        max(lastPrice * 1.15, tech.resistance + atr * 0.35)
                    )
                }
            }
            points.add(
                FutureProjectionPoint(
                    stepIndex = step,
                    price = baseCenter,
                    upperBand = baseCenter + bandWidth,
                    lowerBand = (baseCenter - bandWidth).coerceAtLeast(1e-9)
                )
            )
        }
        return points
    }

    /**
     * Quick MTF summary on genuine higher/lower timeframe closed bars.
     */
    fun evaluateTimeframe(timeframe: String, closedBars: List<Candle>): TimeframeAlignment {
        if (closedBars.size < 35) {
            return TimeframeAlignment(timeframe, SignalDirection.NEUTRAL, 0.0, "داده ناکافی", 50.0, 0.0, false)
        }
        val closes = closedBars.map { it.close }
        val price = closes.last()
        val ema20 = IndicatorMath.ema(closes, 20).last()
        val ema50 = IndicatorMath.ema(closes, 50).last()
        val ema200Val = StrictIndicatorMath.ema(closes, 200).value
        val rsi = StrictIndicatorMath.rsi(closes, 14).value ?: Double.NaN
        val adxRes = IndicatorMath.adx(closedBars, 14)
        val adx = adxRes.adx.last()
        val pDi = adxRes.plusDi.last()
        val mDi = adxRes.minusDi.last()
        val st = IndicatorMath.supertrend(closedBars, 10, 3.0).direction.last()

        var rawPts = 0.0
        var totalWeight = 0.0
        rawPts += if (price > ema20) 0.25 else -0.25; totalWeight += 0.25
        rawPts += if (ema20 > ema50) 0.30 else -0.30; totalWeight += 0.30
        if (ema200Val != null) {
            rawPts += if (ema50 > ema200Val) 0.20 else -0.20
            totalWeight += 0.20
        }
        rawPts += if (pDi > mDi) 0.12 else -0.12; totalWeight += 0.12
        rawPts += st * 0.13; totalWeight += 0.13
        val pts = if (totalWeight > 0.0) rawPts / totalWeight else 0.0

        val dir = when {
            pts >= 0.25 -> SignalDirection.LONG
            pts <= -0.25 -> SignalDirection.SHORT
            else -> SignalDirection.NEUTRAL
        }
        val bos = when (dir) {
            SignalDirection.LONG -> if (adx >= 22.0) "روند صعودی تاییدشده" else "تمایل صعودی ملایم"
            SignalDirection.SHORT -> if (adx >= 22.0) "روند نزولی تاییدشده" else "تمایل نزولی ملایم"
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
        val atr = tech.atr14.coerceAtLeast(entry * 0.002)
        val feeSlippagePct = 0.16

        if (side == SignalDirection.NEUTRAL) {
            return TradePlan(
                side = SignalDirection.NEUTRAL,
                entry = entry,
                sl = entry,
                tp1 = entry,
                tp2 = entry,
                tp3 = entry,
                slDistPct = 0.0,
                tp1DistPct = 0.0,
                rr1 = 0.0,
                rr2 = 0.0,
                rr3 = 0.0,
                winProbEst = winProbEst,
                evNetPct = 0.0,
                atrPct = tech.atrPct,
                feeSlippagePct = feeSlippagePct,
                invalidationFa = "سیگنال در وضعیت صبر است؛ منتظر هم‌راستایی سه‌مغز و تایید تایم‌فریم بالاتر بمانید."
            )
        }

        val isLong = side == SignalDirection.LONG
        val rawSl = if (isLong) {
            val structFloor = min(tech.support, tech.valPrice) - atr * 0.35
            val atrFloor = entry - atr * 1.65
            val candidate = if (structFloor < entry && (entry - structFloor) in (atr * 0.9)..(atr * 2.8)) structFloor else atrFloor
            min(candidate, entry - atr * 1.10)
        } else {
            val structCeil = max(tech.resistance, tech.vah) + atr * 0.35
            val atrCeil = entry + atr * 1.65
            val candidate = if (structCeil > entry && (structCeil - entry) in (atr * 0.9)..(atr * 2.8)) structCeil else atrCeil
            max(candidate, entry + atr * 1.10)
        }

        val risk = abs(entry - rawSl).coerceAtLeast(entry * 0.004)
        // Liquidity-aware structural TP1 snapping: take TP1 slightly before opposing structural liquidity
        // when it lies inside [1.35R..1.90R], improving realistic fill probability without harming R:R.
        val tp1 = if (isLong) {
            val baseTp1 = entry + risk * 1.60
            val nearbySupply = listOf(tech.resistance, tech.vah)
                .filter { it > entry + risk * 1.38 && it < entry + risk * 1.92 }
                .minOrNull()
            if (nearbySupply != null) max(entry + risk * 1.35, min(baseTp1, nearbySupply - atr * 0.12))
            else baseTp1
        } else {
            val baseTp1 = entry - risk * 1.60
            val nearbyDemand = listOf(tech.support, tech.valPrice)
                .filter { it < entry - risk * 1.38 && it > entry - risk * 1.92 }
                .maxOrNull()
            if (nearbyDemand != null) min(entry - risk * 1.35, max(baseTp1, nearbyDemand + atr * 0.12))
            else baseTp1
        }
        val tp2 = if (isLong) entry + risk * 2.55 else entry - risk * 2.55
        val tp3 = if (isLong) entry + risk * 3.85 else entry - risk * 3.85

        val slDistPct = (risk / entry) * 100.0
        val tp1DistPct = (abs(tp1 - entry) / entry) * 100.0
        val rr1 = abs(tp1 - entry) / risk
        val rr2 = abs(tp2 - entry) / risk
        val rr3 = abs(tp3 - entry) / risk

        val pWin = strictClamp(winProbEst, 0.25, 0.78)
        val blendedRewardPct = slDistPct * (0.50 * rr1 + 0.35 * rr2 + 0.15 * rr3)
        val evNetPct = (pWin * blendedRewardPct) - ((1.0 - pWin) * slDistPct) - feeSlippagePct

        val invalidation = if (isLong) {
            "ابطال ساختار صعودی با بسته شدن کندل زیر ${formatSmartPrice(rawSl)} (-${"%.2f".format(slDistPct)}%)"
        } else {
            "ابطال ساختار نزولی با بسته شدن کندل بالای ${formatSmartPrice(rawSl)} (+${"%.2f".format(slDistPct)}%)"
        }

        return TradePlan(
            side = side,
            entry = entry,
            sl = rawSl,
            tp1 = tp1,
            tp2 = tp2,
            tp3 = tp3,
            slDistPct = slDistPct,
            tp1DistPct = tp1DistPct,
            rr1 = rr1,
            rr2 = rr2,
            rr3 = rr3,
            winProbEst = pWin,
            evNetPct = evNetPct,
            atrPct = tech.atrPct,
            feeSlippagePct = feeSlippagePct,
            invalidationFa = invalidation
        )
    }

    /**
     * Simplified technical-only walk-forward heuristic baseline (does NOT run Genesis64,
     * HistoricalBrain, TriBrainConsensus, MTF, or live TradePlan vetoes).
     * For live-equivalent replay, use [SameEngineBacktestEngine.run] with LIVE_TRI_BRAIN mode.
     */
    fun runWalkForwardBacktest(closedBars: List<Candle>): BacktestResult {
        if (closedBars.size < 90) {
            return BacktestResult(
                totalTrades = 0,
                wins = 0,
                losses = 0,
                winRatePct = 0.0,
                profitFactor = Double.NaN,
                netReturnPct = 0.0,
                maxDrawdownPct = 0.0,
                expectancyPct = Double.NaN,
                trades = emptyList(),
                engineScope = "SIMPLIFIED_TECH_ONLY",
                isFullLivePipeline = false,
                disclaimerFa = "بک‌تست ساده فقط‌تکنیکال — شامل Genesis، Historical، Consensus و فیلترهای زنده نیست."
            )
        }
        val closes = closedBars.map { it.close }
        val ema20 = IndicatorMath.ema(closes, 20)
        val ema50 = IndicatorMath.ema(closes, 50)
        val rsi = StrictIndicatorMath.rsiSeries(closes, 14)
        val atr = IndicatorMath.atr(closedBars, 14)
        val adxRes = IndicatorMath.adx(closedBars, 14)
        val macd = IndicatorMath.macd(closes)
        val st = IndicatorMath.supertrend(closedBars, 10, 3.0)
        val vwap = IndicatorMath.rollingVwap(closedBars, min(48, closedBars.size))

        val trades = mutableListOf<BacktestTrade>()
        var i = 55
        val feePct = 0.16
        while (i < closedBars.size - 4) {
            val c = closedBars[i]
            val a = atr[i].coerceAtLeast(c.close * 0.002)
            var score = 0.0
            score += if (c.close > ema20[i]) 0.20 else -0.20
            score += if (ema20[i] > ema50[i]) 0.22 else -0.22
            score += st.direction[i] * 0.22
            score += if (c.close > vwap[i]) 0.12 else -0.12
            score += tanh(macd.histogram[i] / (a * 0.4)) * 0.14
            score += ((adxRes.plusDi[i] - adxRes.minusDi[i]) / max(adxRes.plusDi[i] + adxRes.minusDi[i], 1.0)) * 0.15

            // Short-window CMF10 volume flow confirmation
            var mfv = 0.0
            var volSum = 0.0
            for (k in max(0, i - 9)..i) {
                val bk = closedBars[k]
                val mfm = ((bk.close - bk.low) - (bk.high - bk.close)) / bk.range
                mfv += mfm * bk.volume
                volSum += bk.volume
            }
            val cmf10 = if (volSum > 1e-9) mfv / volSum else 0.0

            val rsiAtI = rsi[i]
            val longCond = score >= 0.48 && adxRes.adx[i] >= 17.5 && rsiAtI != null && rsiAtI in 44.0..74.0 && cmf10 >= -0.06
            val shortCond = score <= -0.48 && adxRes.adx[i] >= 17.5 && rsiAtI != null && rsiAtI in 26.0..56.0 && cmf10 <= 0.06

            if (!longCond && !shortCond) {
                i++
                continue
            }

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
                    if (bar.low <= activeSl) {
                        exitIdx = j; exitPrice = activeSl; reason = if (movedToBe) "BE" else "SL"; break
                    }
                    if (bar.high >= tp) {
                        exitIdx = j; exitPrice = tp; reason = "TP"; break
                    }
                    if (!movedToBe && bar.high >= beTrigger) {
                        activeSl = entry * 1.0008
                        movedToBe = true
                    }
                } else {
                    if (bar.high >= activeSl) {
                        exitIdx = j; exitPrice = activeSl; reason = if (movedToBe) "BE" else "SL"; break
                    }
                    if (bar.low <= tp) {
                        exitIdx = j; exitPrice = tp; reason = "TP"; break
                    }
                    if (!movedToBe && bar.low <= beTrigger) {
                        activeSl = entry * 0.9992
                        movedToBe = true
                    }
                }
            }

            val rawRet = if (side == SignalDirection.LONG) {
                ((exitPrice - entry) / entry) * 100.0
            } else {
                ((entry - exitPrice) / entry) * 100.0
            }
            val netRet = rawRet - feePct
            trades.add(BacktestTrade(entryIdx, exitIdx, side, entry, exitPrice, netRet, reason))
            i = exitIdx + 1
        }

        if (trades.isEmpty()) {
            return BacktestResult(
                totalTrades = 0,
                wins = 0,
                losses = 0,
                winRatePct = 0.0,
                profitFactor = Double.NaN,
                netReturnPct = 0.0,
                maxDrawdownPct = 0.0,
                expectancyPct = Double.NaN,
                trades = emptyList(),
                engineScope = "SIMPLIFIED_TECH_ONLY",
                isFullLivePipeline = false,
                disclaimerFa = "بک‌تست ساده فقط‌تکنیکال — شامل Genesis، Historical، Consensus و فیلترهای زنده نیست."
            )
        }

        val wins = trades.count { it.returnPct > 0.0 }
        val losses = trades.size - wins
        val grossWin = trades.filter { it.returnPct > 0.0 }.sumOf { it.returnPct }
        val grossLoss = abs(trades.filter { it.returnPct <= 0.0 }.sumOf { it.returnPct })
        val pf = if (grossLoss > 1e-6) (grossWin / grossLoss).coerceAtMost(99.0) else Double.NaN

        var equity = 100.0
        var peak = 100.0
        var maxDd = 0.0
        for (t in trades) {
            equity *= (1.0 + t.returnPct / 100.0)
            if (equity > peak) peak = equity
            val dd = ((peak - equity) / peak) * 100.0
            if (dd > maxDd) maxDd = dd
        }
        val netRetPct = equity - 100.0
        val winRate = (wins.toDouble() / trades.size.toDouble()) * 100.0
        val expectancy = trades.map { it.returnPct }.average()

        return BacktestResult(
            totalTrades = trades.size,
            wins = wins,
            losses = losses,
            winRatePct = winRate,
            profitFactor = pf,
            netReturnPct = netRetPct,
            maxDrawdownPct = maxDd,
            expectancyPct = expectancy,
            trades = trades,
            engineScope = "SIMPLIFIED_TECH_ONLY",
            isFullLivePipeline = false,
            disclaimerFa = "بک‌تست ساده فقط‌تکنیکال — معادل عملکرد سیستم زنده سه‌مغز نیست (فقط Technical ساده)."
        )
    }

    private fun detectOrderBlocks(bars: List<Candle>, atr: List<Double>): List<OrderBlock> {
        val result = mutableListOf<OrderBlock>()
        val start = max(2, bars.size - 80)
        for (i in start until bars.size - 2) {
            val b = bars[i]
            val next1 = bars[i + 1]
            val next2 = bars[i + 2]
            val a = atr[i].coerceAtLeast(b.close * 0.001)

            if (!b.isBull && (next1.close - b.high > a * 0.9 || next2.close - b.high > a * 1.4)) {
                var mitigated = false
                for (j in (i + 3) until bars.size) {
                    if (bars[j].close < b.low) { mitigated = true; break }
                }
                result.add(OrderBlock(true, b.high, b.low, (b.high + b.low) * 0.5, i, b.timeSec, mitigated))
            }
            if (b.isBull && (b.low - next1.close > a * 0.9 || b.low - next2.close > a * 1.4)) {
                var mitigated = false
                for (j in (i + 3) until bars.size) {
                    if (bars[j].close > b.high) { mitigated = true; break }
                }
                result.add(OrderBlock(false, b.high, b.low, (b.high + b.low) * 0.5, i, b.timeSec, mitigated))
            }
        }
        return result
    }

    private fun detectFvgs(bars: List<Candle>, atr: List<Double>): List<FairValueGap> {
        val out = mutableListOf<FairValueGap>()
        val start = max(2, bars.size - 60)
        for (i in start until bars.size) {
            val c0 = bars[i - 2]
            val c2 = bars[i]
            val minGap = atr[i] * 0.25
            if (c2.low > c0.high + minGap) {
                var filled = false
                for (j in (i + 1) until bars.size) {
                    if (bars[j].low <= c0.high) { filled = true; break }
                }
                out.add(FairValueGap(true, c2.low, c0.high, i - 1, bars[i - 1].timeSec, filled))
            } else if (c2.high < c0.low - minGap) {
                var filled = false
                for (j in (i + 1) until bars.size) {
                    if (bars[j].high >= c0.low) { filled = true; break }
                }
                out.add(FairValueGap(false, c0.low, c2.high, i - 1, bars[i - 1].timeSec, filled))
            }
        }
        return out
    }

    /**
     * Detects both Regular Divergences (reversals) and Hidden Divergences (trend continuation).
     */
    private fun strictClamp(value: Double, lower: Double, upper: Double): Double =
        StrictIndicatorMath.clampOrNull(value, lower, upper) ?: Double.NaN

    private fun strictRollingVwapSeries(bars: List<Candle>, window: Int): List<Double> {
        if (bars.isEmpty() || window <= 0) return emptyList()
        return bars.indices.map { index ->
            val start = max(0, index - window + 1)
            var priceVolume = 0.0
            var volume = 0.0
            for (i in start..index) {
                val bar = bars[i]
                val typicalPrice = (bar.high + bar.low + bar.close) / 3.0
                priceVolume += typicalPrice * bar.volume
                volume += bar.volume
            }
            if (volume > 1e-12) priceVolume / volume else Double.NaN
        }
    }

    private fun weightedAverageStrict(
        items: List<Pair<Double?, Double>>,
        lo: Double,
        hi: Double
    ): Double? {
        var num = 0.0
        var den = 0.0
        for ((v, w) in items) {
            if (v != null && v.isFinite() && w > 0.0) {
                num += v * w
                den += w
            }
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

    // Ichimoku Kinko Hyo calculation delegated to PriceActionIchimokuAnalyzer.analyzeIchimoku()

    fun formatSmartPrice(p: Double): String {
        if (!p.isFinite()) return "—"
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

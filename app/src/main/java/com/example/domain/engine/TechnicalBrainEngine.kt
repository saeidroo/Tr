package com.example.domain.engine

import com.example.domain.model.BacktestResult
import com.example.domain.model.BacktestTrade
import com.example.domain.model.Candle
import com.example.domain.model.FairValueGap
import com.example.domain.model.OrderBlock
import com.example.domain.model.SignalDirection
import com.example.domain.model.SubEngineResult
import com.example.domain.model.TechnicalBrainResult
import com.example.domain.model.TimeframeAlignment
import com.example.domain.model.TradePlan
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tanh

/**
 * 16-Engine Professor TechnicalBrain (Re-engineered & Fixed).
 * - Strictly runs on closedBars (non-repainting)
 * - Uses canonical engine IDs aligned 1-to-1 with Genesis64Engine
 * - Trend-aware Premium/Discount and RSI logic (eliminates breakout vs mean-reversion self-sabotage)
 * - Structural TradePlan strictly enforces SL/TP geometry for the FINAL consensus side
 * - Honest conservative walk-forward backtest (checks SL before TP on ambiguous bars)
 */
object TechnicalBrainEngine {

    fun analyze(closedBars: List<Candle>): TechnicalBrainResult {
        require(closedBars.size >= 30) { "حداقل ۳۰ کندل بسته برای تحلیل تکنیکال لازم است." }
        val n = closedBars.size
        val closes = closedBars.map { it.close }
        val last = closedBars.last()
        val price = last.close

        val ema20Series = IndicatorMath.ema(closes, 20)
        val ema50Series = IndicatorMath.ema(closes, 50)
        val ema200Series = IndicatorMath.ema(closes, min(200, max(55, n - 5)))
        val vwapSeries = IndicatorMath.rollingVwap(closedBars, min(48, n))
        val rsiSeries = IndicatorMath.rsi(closes, 14)
        val atrSeries = IndicatorMath.atr(closedBars, 14)
        val adxRes = IndicatorMath.adx(closedBars, 14)
        val macdRes = IndicatorMath.macd(closes)
        val bbRes = IndicatorMath.bollinger(closes, 20, 2.0)
        val kcRes = IndicatorMath.keltner(closedBars, 20, 1.5)
        val stRes = IndicatorMath.supertrend(closedBars, 10, 3.0)
        val obvSeries = IndicatorMath.obv(closedBars)
        val vp = IndicatorMath.volumeProfile(closedBars, min(96, n), 24)
        val pivots = IndicatorMath.confirmedPivots(closedBars, 3, 3)

        val ema20 = ema20Series.last()
        val ema50 = ema50Series.last()
        val ema200 = ema200Series.last()
        val vwap = vwapSeries.last()
        val rsi14 = rsiSeries.last()
        val atr14 = atrSeries.last().coerceAtLeast(price * 0.001)
        val atrPct = (atr14 / price) * 100.0
        val adx14 = adxRes.adx.last()
        val plusDi = adxRes.plusDi.last()
        val minusDi = adxRes.minusDi.last()
        val macdHist = macdRes.histogram.last()
        val prevMacdHist = if (n >= 2) macdRes.histogram[n - 2] else 0.0
        val supertrendDir = stRes.direction.last()
        val tsiVal = IndicatorMath.tsi(closes, 25, 13)
        val uoVal = IndicatorMath.ultimateOscillator(closedBars, 7, 14, 28)
        val cmf20 = IndicatorMath.cmf(closedBars, 20)
        val mfi14 = IndicatorMath.mfi(closedBars, 14)
        val rvol = IndicatorMath.relativeVolume(closedBars, 20)
        val bbWidthPct = bbRes.widthPct.last()

        val squeezeNow = bbRes.upper.last() < kcRes.upper.last() && bbRes.lower.last() > kcRes.lower.last()
        val squeezePrev = n >= 3 && (bbRes.upper[n - 2] < kcRes.upper[n - 2] && bbRes.lower[n - 2] > kcRes.lower[n - 2])
        val squeezeRelease = !squeezeNow && squeezePrev

        // Support / Resistance from confirmed pivots + recent window
        val pivotHighs = pivots.filter { it.isHigh }
        val pivotLows = pivots.filter { !it.isHigh }
        val recentSlice = closedBars.takeLast(min(60, n))
        val rangeHigh = recentSlice.maxOf { it.high }
        val rangeLow = recentSlice.minOf { it.low }
        val resistance = pivotHighs.filter { it.price >= price * 0.995 }.minByOrNull { it.price }?.price
            ?: rangeHigh
        val support = pivotLows.filter { it.price <= price * 1.005 }.maxByOrNull { it.price }?.price
            ?: rangeLow

        // --- 1. Dow Structure (BOS / CHoCH) ---
        val lastTwoHighs = pivotHighs.takeLast(2)
        val lastTwoLows = pivotLows.takeLast(2)
        var dowSigned = 0.0
        var bosChochFa = "رنج / ساختار خنثی"
        if (lastTwoHighs.size == 2 && lastTwoLows.size == 2) {
            val hh = lastTwoHighs[1].price > lastTwoHighs[0].price
            val hl = lastTwoLows[1].price > lastTwoLows[0].price
            val lh = lastTwoHighs[1].price < lastTwoHighs[0].price
            val ll = lastTwoLows[1].price < lastTwoLows[0].price
            val brokeUp = price > lastTwoHighs[1].price
            val brokeDown = price < lastTwoLows[1].price
            when {
                brokeUp && hl -> { dowSigned = 0.88; bosChochFa = "شکست ساختاری صعودی (Bullish BOS)" }
                brokeDown && lh -> { dowSigned = -0.88; bosChochFa = "شکست ساختاری نزولی (Bearish BOS)" }
                hh && hl -> { dowSigned = 0.65; bosChochFa = "ساختار صعودی (HH + HL)" }
                lh && ll -> { dowSigned = -0.65; bosChochFa = "ساختار نزولی (LH + LL)" }
                brokeUp -> { dowSigned = 0.52; bosChochFa = "تغییر کاراکتر صعودی (Bullish CHoCH)" }
                brokeDown -> { dowSigned = -0.52; bosChochFa = "تغییر کاراکتر نزولی (Bearish CHoCH)" }
                else -> { dowSigned = 0.0; bosChochFa = "تراکم و رنج ساختاری" }
            }
        } else {
            dowSigned = tanh((price - ema50) / (atr14 * 2.5)) * 0.55
            bosChochFa = if (dowSigned > 0.15) "تمایل ساختاری صعودی" else if (dowSigned < -0.15) "تمایل ساختاری نزولی" else "ساختار خنثی"
        }

        // --- 2. SMC Order Blocks ---
        val orderBlocks = detectOrderBlocks(closedBars, atrSeries)
        val activeBullOb = orderBlocks.filter { it.isBullish && !it.mitigated && it.high <= price * 1.02 }
            .minByOrNull { abs(price - it.mid) }
        val activeBearOb = orderBlocks.filter { !it.isBullish && !it.mitigated && it.low >= price * 0.98 }
            .minByOrNull { abs(price - it.mid) }
        val bullObDistAtr = activeBullOb?.let { abs(price - it.mid) / atr14 } ?: 99.0
        val bearObDistAtr = activeBearOb?.let { abs(price - it.mid) / atr14 } ?: 99.0
        val obSigned = when {
            bullObDistAtr < 1.4 && bullObDistAtr < bearObDistAtr -> 0.72
            bearObDistAtr < 1.4 && bearObDistAtr < bullObDistAtr -> -0.72
            activeBullOb != null && activeBearOb == null -> 0.30
            activeBearOb != null && activeBullOb == null -> -0.30
            else -> 0.0
        }

        // --- 3. SMC Fair Value Gaps (FVG) ---
        val fvgs = detectFvgs(closedBars, atrSeries)
        val unmitBullFvgs = fvgs.count { it.isBullish && !it.filled }
        val unmitBearFvgs = fvgs.count { !it.isBullish && !it.filled }
        val fvgSigned = IndicatorMath.clamp((unmitBullFvgs - unmitBearFvgs) * 0.28, -0.80, 0.80)

        // --- 4. SMC Liquidity Sweeps ---
        val prev20High = closedBars.dropLast(1).takeLast(min(20, n - 1)).maxOf { it.high }
        val prev20Low = closedBars.dropLast(1).takeLast(min(20, n - 1)).minOf { it.low }
        val bullSweep = last.low < prev20Low && last.close > prev20Low && last.lowerWick > last.body * 0.8
        val bearSweep = last.high > prev20High && last.close < prev20High && last.upperWick > last.body * 0.8
        val sweepSigned = when {
            bullSweep -> 0.78
            bearSweep -> -0.78
            else -> 0.0
        }

        // --- 5. Trend-Aware Premium / Discount (FIX: no longer punishes valid breakouts!) ---
        val posInRange = if (rangeHigh > rangeLow) (price - rangeLow) / (rangeHigh - rangeLow) else 0.5
        val strongBullTrend = ema20 > ema50 && ema50 > ema200 && adx14 >= 20.0 && plusDi > minusDi
        val strongBearTrend = ema20 < ema50 && ema50 < ema200 && adx14 >= 20.0 && minusDi > plusDi
        val pdSigned = when {
            strongBullTrend -> {
                // In confirmed uptrend, pullback to discount is strong buy; holding upper range is healthy continuation (+0.20)
                when {
                    posInRange < 0.40 -> 0.72
                    posInRange < 0.70 -> 0.42
                    posInRange < 0.92 -> 0.20
                    else -> 0.05 // mildly extended, NOT bearish!
                }
            }
            strongBearTrend -> {
                when {
                    posInRange > 0.60 -> -0.72
                    posInRange > 0.30 -> -0.42
                    posInRange > 0.08 -> -0.20
                    else -> -0.05
                }
            }
            else -> {
                // True ranging market: mean-reversion works
                IndicatorMath.clamp((0.5 - posInRange) * 1.15, -0.65, 0.65)
            }
        }

        // --- 6. Volume Profile (POC / VAH / VAL) ---
        val vpSigned = when {
            price > vp.vah && dowSigned >= 0.0 -> 0.68
            price < vp.valPrice && dowSigned <= 0.0 -> -0.68
            price > vp.poc -> 0.32
            price < vp.poc -> -0.32
            else -> 0.0
        }

        // --- 7. Wyckoff Phase ---
        val ema50Slope = if (n >= 10) (ema50 - ema50Series[n - 10]) / atr14 else 0.0
        val (wyckoffSigned, wyckoffPhaseFa) = when {
            ema50Slope > 0.45 && price > ema20 && cmf20 > 0.04 -> 0.74 to "فاز صعودی (Markup)"
            ema50Slope < -0.45 && price < ema20 && cmf20 < -0.04 -> -0.74 to "فاز نزولی (Markdown)"
            posInRange < 0.38 && cmf20 > 0.05 && squeezeNow -> 0.58 to "انباشت هوشمند (Accumulation)"
            posInRange > 0.62 && cmf20 < -0.05 && squeezeNow -> -0.58 to "توزیع هوشمند (Distribution)"
            ema50Slope > 0.15 -> 0.35 to "بازانباشت (Re-Accumulation)"
            ema50Slope < -0.15 -> -0.35 to "بازتوزیع (Re-Distribution)"
            else -> 0.0 to "فاز تعادل و رنج"
        }

        // --- 8. Momentum RSI + Divergence + TSI + UO (Trend-regime aware!) ---
        val rsiDiv = detectRsiDivergence(closedBars, rsiSeries)
        val rsiBase = when {
            strongBullTrend -> when {
                rsi14 in 45.0..74.0 -> 0.55
                rsi14 in 74.0..83.0 -> 0.25
                rsi14 > 83.0 -> -0.15
                else -> -0.25
            }
            strongBearTrend -> when {
                rsi14 in 26.0..55.0 -> -0.55
                rsi14 in 17.0..26.0 -> -0.25
                rsi14 < 17.0 -> 0.15
                else -> 0.25
            }
            else -> IndicatorMath.clamp((rsi14 - 50.0) / 32.0, -0.70, 0.70)
        }
        val tsiNorm = IndicatorMath.clamp(tsiVal / 45.0, -1.0, 1.0)
        val uoNorm = IndicatorMath.clamp((uoVal - 50.0) / 28.0, -1.0, 1.0)
        val rsiSigned = IndicatorMath.clamp(rsiBase * 0.45 + rsiDiv * 0.30 + tsiNorm * 0.15 + uoNorm * 0.10, -0.95, 0.95)

        // --- 9. Trend EMA Ribbon + True Supertrend ---
        var emaScore = 0.0
        if (price > ema20) emaScore += 0.22 else emaScore -= 0.22
        if (ema20 > ema50) emaScore += 0.28 else emaScore -= 0.28
        if (ema50 > ema200) emaScore += 0.25 else emaScore -= 0.25
        emaScore += supertrendDir * 0.25
        val emaRibbonSigned = IndicatorMath.clamp(emaScore, -1.0, 1.0)

        // --- 10. MACD Impulse & Acceleration ---
        val macdNorm = tanh(macdHist / (atr14 * 0.45))
        val macdAccel = tanh((macdHist - prevMacdHist) / (atr14 * 0.25))
        val macdSigned = IndicatorMath.clamp(macdNorm * 0.65 + macdAccel * 0.35, -0.95, 0.95)

        // --- 11. Orderflow / Volume Delta (CMF + MFI + OBV Slope) ---
        val obvEma = IndicatorMath.ema(obvSeries, 20)
        val obvDir = if (obvSeries.last() > obvEma.last()) 0.45 else -0.45
        val mfiNorm = IndicatorMath.clamp((mfi14 - 50.0) / 35.0, -1.0, 1.0)
        val cmfNorm = IndicatorMath.clamp(cmf20 * 3.2, -1.0, 1.0)
        val orderflowSigned = IndicatorMath.clamp(cmfNorm * 0.45 + mfiNorm * 0.30 + obvDir * 0.25, -0.95, 0.95)

        // --- 12. Volatility / TTM Keltner Squeeze ---
        val momDir = if (macdHist >= 0.0) 1.0 else -1.0
        val squeezeSigned = when {
            squeezeRelease && rvol >= 1.15 -> momDir * 0.85
            squeezeRelease -> momDir * 0.58
            squeezeNow -> momDir * 0.22 // Coiling with slight momentum lean
            else -> momDir * 0.15
        }

        // --- 13. Structural Support / Resistance Zones (Smooth ATR-scaled) ---
        val distToResAtr = (resistance - price) / atr14
        val distToSupAtr = (price - support) / atr14
        val srSigned = when {
            price > resistance && last.isBull && rvol >= 1.1 -> 0.72 // Clean confirmed breakout
            price < support && !last.isBull && rvol >= 1.1 -> -0.72 // Clean confirmed breakdown
            distToSupAtr in 0.0..1.1 && last.isBull -> 0.52 // Support bounce
            distToResAtr in 0.0..1.1 && !last.isBull -> -0.52 // Resistance rejection
            else -> IndicatorMath.clamp((distToResAtr - distToSupAtr) * 0.08, -0.35, 0.35)
        }

        // --- 14. Ichimoku Kinko Hyo ---
        val ichiSigned = computeIchimokuSignal(closedBars)

        // --- 15. ADX / DMI Trend Regime ---
        val diDiff = (plusDi - minusDi) / max(plusDi + minusDi, 1.0)
        val adxStrength = IndicatorMath.clamp((adx14 - 14.0) / 26.0, 0.0, 1.0)
        val adxSigned = IndicatorMath.clamp(diDiff * (0.35 + 0.65 * adxStrength), -0.95, 0.95)

        // --- 16. VWAP Institutional Auction Confluence ---
        val vwapDistAtr = (price - vwap) / atr14
        val vwapSigned = when {
            vwapDistAtr > 0.15 && vwapDistAtr < 2.6 -> IndicatorMath.clamp(vwapDistAtr * 0.42, 0.15, 0.82)
            vwapDistAtr < -0.15 && vwapDistAtr > -2.6 -> IndicatorMath.clamp(vwapDistAtr * 0.42, -0.82, -0.15)
            vwapDistAtr >= 2.6 -> 0.20 // Extended above VWAP (still bull, lower urgency)
            vwapDistAtr <= -2.6 -> -0.20
            else -> 0.0
        }

        fun makeEngine(id: String, nameFa: String, cat: String, signed: Double, weightConf: Double, detailFa: String): SubEngineResult {
            val clamped = IndicatorMath.clamp(signed, -1.0, 1.0)
            val s10 = IndicatorMath.clamp(5.0 + clamped * 4.8, 0.2, 9.8)
            return SubEngineResult(id, nameFa, cat, s10, clamped, weightConf, detailFa)
        }

        val engines = listOf(
            makeEngine("dow_structure_bos_choch", "ساختار داو (BOS / CHoCH)", "ساختار", dowSigned, 1.35, bosChochFa),
            makeEngine("smc_order_blocks", "اردربلاک‌های اسمارت‌مانی", "SMC", obSigned, 1.05, "OB صعودی: ${orderBlocks.count { it.isBullish && !it.mitigated }} | نزولی: ${orderBlocks.count { !it.isBullish && !it.mitigated }}"),
            makeEngine("smc_fvg_imbalance", "گپ ارزش منصفانه (FVG)", "SMC", fvgSigned, 0.85, "FVG باز صعودی: $unmitBullFvgs | نزولی: $unmitBearFvgs"),
            makeEngine("smc_liquidity_sweeps", "جاروی نقدینگی (Liquidity Sweep)", "SMC", sweepSigned, 0.95, if (bullSweep) "جاروی کف و بازگشت صعودی" else if (bearSweep) "جاروی سقف و ریجکت نزولی" else "بدون جاروی نقدینگی فعال"),
            makeEngine("smc_premium_discount", "تعادل پریمیوم/دیسکانت", "SMC", pdSigned, 0.80, "موقعیت در رنج: ${(posInRange * 100).toInt()}%"),
            makeEngine("volume_profile_poc_va", "پروفیل حجم (POC / VA)", "حجم", vpSigned, 1.05, "POC: ${formatSmartPrice(vp.poc)}"),
            makeEngine("wyckoff_phase", "چرخه‌های وایکوف", "ساختار", wyckoffSigned, 1.05, wyckoffPhaseFa),
            makeEngine("momentum_rsi_multi_div", "مومنتوم RSI / TSI / واگرایی", "مومنتوم", rsiSigned, 1.15, "RSI=${"%.1f".format(rsi14)} | TSI=${"%.1f".format(tsiVal)} | UO=${"%.1f".format(uoVal)}"),
            makeEngine("trend_ema_ribbon", "روند EMA و Supertrend", "روند", emaRibbonSigned, 1.40, if (supertrendDir > 0) "سوپرترند صعودی | EMA20/50/200" else "سوپرترند نزولی | EMA20/50/200"),
            makeEngine("macd_impulse_accel", "شتاب و ایمپالس MACD", "مومنتوم", macdSigned, 1.10, "Hist=${"%.4f".format(macdHist)}"),
            makeEngine("orderflow_delta_volume", "جریان سفارش و CMF / MFI", "حجم", orderflowSigned, 1.20, "CMF=${"%.2f".format(cmf20)} | MFI=${"%.0f".format(mfi14)} | RVOL=${"%.2f".format(rvol)}x"),
            makeEngine("volatility_keltner_squeeze", "فشردگی و انفجار TTM Squeeze", "نوسان", squeezeSigned, 0.95, if (squeezeRelease) "رهاسازی اسکوئیز فعال!" else if (squeezeNow) "فشردگی فعال (BB داخل Keltner)" else "نوسان عادی (BBW=${"%.1f".format(bbWidthPct)}%)"),
            makeEngine("sr_structural_zones", "نواحی حمایت و مقاومت", "ساختار", srSigned, 1.05, "حمایت ${formatSmartPrice(support)} | مقاومت ${formatSmartPrice(resistance)}"),
            makeEngine("ichimoku_kinko_hyo", "ابر ایچیموکو (Kinko Hyo)", "روند", ichiSigned, 1.15, if (ichiSigned > 0.25) "بالای ابر کومو صعودی" else if (ichiSigned < -0.25) "زیر ابر کومو نزولی" else "داخل ابر کومو (خنثی)"),
            makeEngine("adx_dmi_regime", "قدرت روند ADX / DMI", "روند", adxSigned, 1.15, "ADX=${"%.1f".format(adx14)} | +DI=${"%.1f".format(plusDi)} | -DI=${"%.1f".format(minusDi)}"),
            makeEngine("vwap_auction_confluence", "حراج نهادی VWAP", "حجم", vwapSigned, 1.10, "VWAP: ${formatSmartPrice(vwap)} (${"%+.2f".format(vwapDistAtr)} ATR)")
        )

        var weightedSum = 0.0
        var totalWeight = 0.0
        var bullCount = 0
        var bearCount = 0
        var neutralCount = 0
        for (e in engines) {
            weightedSum += e.signedSignal * e.confidence
            totalWeight += e.confidence
            when {
                e.signedSignal >= 0.18 -> bullCount++
                e.signedSignal <= -0.18 -> bearCount++
                else -> neutralCount++
            }
        }
        val avgSigned = if (totalWeight > 0.0) weightedSum / totalWeight else 0.0

        // Contradiction penalty when strong bull and strong bear engines fight each other
        val minOpp = min(bullCount, bearCount)
        val contradictionPenalty = if (minOpp >= 4) ((minOpp - 3) * 0.06).coerceAtMost(0.30) else 0.0
        val adjustedSigned = avgSigned * (1.0 - contradictionPenalty)

        val score10 = IndicatorMath.clamp(5.0 + adjustedSigned * 4.8, 0.2, 9.8)
        val score100 = score10 * 10.0

        val direction = when {
            adjustedSigned >= 0.14 && bullCount >= bearCount + 2 -> SignalDirection.LONG
            adjustedSigned <= -0.14 && bearCount >= bullCount + 2 -> SignalDirection.SHORT
            else -> SignalDirection.NEUTRAL
        }

        val agreement = max(bullCount, bearCount).toDouble() / engines.size.toDouble()
        val confidence = IndicatorMath.clamp((agreement * 0.65 + abs(adjustedSigned) * 0.35 - contradictionPenalty * 0.5) * 100.0, 15.0, 96.0)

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
            contradictionPenalty = contradictionPenalty
        )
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
        val ema200 = IndicatorMath.ema(closes, min(200, closedBars.size - 5)).last()
        val rsi = IndicatorMath.rsi(closes, 14).last()
        val adxRes = IndicatorMath.adx(closedBars, 14)
        val adx = adxRes.adx.last()
        val pDi = adxRes.plusDi.last()
        val mDi = adxRes.minusDi.last()
        val st = IndicatorMath.supertrend(closedBars, 10, 3.0).direction.last()

        var pts = 0.0
        if (price > ema20) pts += 0.25 else pts -= 0.25
        if (ema20 > ema50) pts += 0.30 else pts -= 0.30
        if (ema50 > ema200) pts += 0.20 else pts -= 0.20
        if (pDi > mDi) pts += 0.12 else pts -= 0.12
        pts += st * 0.13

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

    /**
     * FIX: Strictly computes Entry / SL / TP1-3 for the EXACT final consensus side!
     * Eliminates the legacy bug where SHORT signals got LONG SL/TP coordinates!
     */
    fun buildStructuralTradePlan(
        side: SignalDirection,
        tech: TechnicalBrainResult,
        winProbEst: Double
    ): TradePlan {
        val entry = tech.lastClose
        val atr = tech.atr14.coerceAtLeast(entry * 0.002)
        val feeSlippagePct = 0.16 // realistic maker/taker + slippage round-trip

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
        val tp1 = if (isLong) entry + risk * 1.55 else entry - risk * 1.55
        val tp2 = if (isLong) entry + risk * 2.50 else entry - risk * 2.50
        val tp3 = if (isLong) entry + risk * 3.80 else entry - risk * 3.80

        val slDistPct = (risk / entry) * 100.0
        val tp1DistPct = (abs(tp1 - entry) / entry) * 100.0
        val rr1 = abs(tp1 - entry) / risk
        val rr2 = abs(tp2 - entry) / risk
        val rr3 = abs(tp3 - entry) / risk

        val pWin = IndicatorMath.clamp(winProbEst, 0.25, 0.78)
        // Blended target reward assuming scaling out (50% TP1 + 35% TP2 + 15% TP3)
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
     * Honest non-overlapping walk-forward backtest using real SMA-EMA + Wilder ADX/RSI + Supertrend + ATR SL/TP.
     * Conservatively checks SL before TP if both are touched within the same bar.
     */
    fun runWalkForwardBacktest(closedBars: List<Candle>): BacktestResult {
        if (closedBars.size < 90) {
            return BacktestResult(0, 0, 0, 0.0, 0.0, 0.0, 0.0, 0.0, emptyList())
        }
        val closes = closedBars.map { it.close }
        val ema20 = IndicatorMath.ema(closes, 20)
        val ema50 = IndicatorMath.ema(closes, 50)
        val rsi = IndicatorMath.rsi(closes, 14)
        val atr = IndicatorMath.atr(closedBars, 14)
        val adxRes = IndicatorMath.adx(closedBars, 14)
        val macd = IndicatorMath.macd(closes)
        val st = IndicatorMath.supertrend(closedBars, 10, 3.0)

        val trades = mutableListOf<BacktestTrade>()
        var i = 55
        val feePct = 0.16
        while (i < closedBars.size - 4) {
            val c = closedBars[i]
            val longCond = c.close > ema20[i] && ema20[i] > ema50[i] &&
                st.direction[i] == 1 && adxRes.adx[i] >= 18.0 &&
                adxRes.plusDi[i] > adxRes.minusDi[i] &&
                rsi[i] in 48.0..72.0 && macd.histogram[i] > 0.0

            val shortCond = c.close < ema20[i] && ema20[i] < ema50[i] &&
                st.direction[i] == -1 && adxRes.adx[i] >= 18.0 &&
                adxRes.minusDi[i] > adxRes.plusDi[i] &&
                rsi[i] in 28.0..52.0 && macd.histogram[i] < 0.0

            if (!longCond && !shortCond) {
                i++
                continue
            }

            val side = if (longCond) SignalDirection.LONG else SignalDirection.SHORT
            val entryIdx = i + 1
            val entry = closedBars[entryIdx].open
            val risk = (atr[i] * 1.65).coerceAtLeast(entry * 0.004)
            val sl = if (side == SignalDirection.LONG) entry - risk else entry + risk
            val tp = if (side == SignalDirection.LONG) entry + risk * 2.2 else entry - risk * 2.2

            var exitIdx = min(entryIdx + 18, closedBars.size - 1)
            var exitPrice = closedBars[exitIdx].close
            var reason = "TIME_EXIT"
            for (j in entryIdx..exitIdx) {
                val bar = closedBars[j]
                if (side == SignalDirection.LONG) {
                    if (bar.low <= sl) {
                        exitIdx = j; exitPrice = sl; reason = "SL"; break
                    }
                    if (bar.high >= tp) {
                        exitIdx = j; exitPrice = tp; reason = "TP"; break
                    }
                } else {
                    if (bar.high >= sl) {
                        exitIdx = j; exitPrice = sl; reason = "SL"; break
                    }
                    if (bar.low <= tp) {
                        exitIdx = j; exitPrice = tp; reason = "TP"; break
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
            i = exitIdx + 1 // Strictly non-overlapping
        }

        if (trades.isEmpty()) {
            return BacktestResult(0, 0, 0, 0.0, 0.0, 0.0, 0.0, 0.0, emptyList())
        }

        val wins = trades.count { it.returnPct > 0.0 }
        val losses = trades.size - wins
        val grossWin = trades.filter { it.returnPct > 0.0 }.sumOf { it.returnPct }
        val grossLoss = abs(trades.filter { it.returnPct <= 0.0 }.sumOf { it.returnPct })
        val pf = if (grossLoss > 1e-6) (grossWin / grossLoss).coerceAtMost(9.99) else if (grossWin > 0.0) 5.0 else 0.0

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
            trades = trades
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

            // Bullish OB: last down candle before strong impulsive up move (> 1.4 ATR)
            if (!b.isBull && (next1.close - b.high > a * 0.9 || next2.close - b.high > a * 1.4)) {
                var mitigated = false
                for (j in (i + 3) until bars.size) {
                    if (bars[j].close < b.low) { mitigated = true; break }
                }
                result.add(OrderBlock(true, b.high, b.low, (b.high + b.low) * 0.5, i, b.timeSec, mitigated))
            }
            // Bearish OB: last up candle before strong impulsive down move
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

    private fun detectRsiDivergence(bars: List<Candle>, rsi: List<Double>): Double {
        if (bars.size < 30) return 0.0
        val n = bars.size
        val recentLowIdx = (n - 10 until n).minByOrNull { bars[it].low } ?: return 0.0
        val priorLowIdx = (n - 26 until n - 10).minByOrNull { bars[it].low } ?: return 0.0
        val recentHighIdx = (n - 10 until n).maxByOrNull { bars[it].high } ?: return 0.0
        val priorHighIdx = (n - 26 until n - 10).maxByOrNull { bars[it].high } ?: return 0.0

        val bullDiv = bars[recentLowIdx].low < bars[priorLowIdx].low * 0.998 && rsi[recentLowIdx] > rsi[priorLowIdx] + 2.5
        val bearDiv = bars[recentHighIdx].high > bars[priorHighIdx].high * 1.002 && rsi[recentHighIdx] < rsi[priorHighIdx] - 2.5
        return when {
            bullDiv && !bearDiv -> 0.72
            bearDiv && !bullDiv -> -0.72
            else -> 0.0
        }
    }

    private fun computeIchimokuSignal(bars: List<Candle>): Double {
        if (bars.size < 55) return 0.0
        fun midRange(len: Int, endExclusive: Int): Double {
            val s = max(0, endExclusive - len)
            var hi = Double.NEGATIVE_INFINITY
            var lo = Double.POSITIVE_INFINITY
            for (i in s until endExclusive) {
                if (bars[i].high > hi) hi = bars[i].high
                if (bars[i].low < lo) lo = bars[i].low
            }
            return (hi + lo) * 0.5
        }
        val n = bars.size
        val price = bars.last().close
        val tenkan = midRange(9, n)
        val kijun = midRange(26, n)
        // Current cloud is projected from 26 bars ago
        val cloudIdx = max(26, n - 26)
        val spanA = (midRange(9, cloudIdx) + midRange(26, cloudIdx)) * 0.5
        val spanB = midRange(52, cloudIdx)
        val cloudTop = max(spanA, spanB)
        val cloudBot = min(spanA, spanB)

        var score = 0.0
        score += when {
            price > cloudTop -> 0.45
            price < cloudBot -> -0.45
            else -> 0.0
        }
        score += if (tenkan > kijun) 0.25 else -0.25
        score += if (spanA > spanB) 0.15 else -0.15
        // Chikou span vs price 26 bars ago
        if (n > 27) {
            score += if (price > bars[n - 27].close) 0.15 else -0.15
        }
        return IndicatorMath.clamp(score, -1.0, 1.0)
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

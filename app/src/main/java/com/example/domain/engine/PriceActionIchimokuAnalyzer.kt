package com.example.domain.engine

import com.example.domain.model.Candle
import com.example.domain.model.IchimokuSnapshot
import com.example.domain.model.PriceActionSnapshot
import com.example.domain.model.SignalDirection
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tanh

/**
 * Institutional Master Price Action & Full 8-Factor Goichi Hosoda Ichimoku Kinko Hyo Analyzer.
 *
 * Powers TechnicalBrainEngine's strictly 16 engines with trade-grade precision:
 * - Full Ichimoku Kinko Hyo: Tenkan(9), Kijun(26), Current Kumo (Span A/B), Future Kumo Twist (26 ahead),
 *   Chikou Span Open-Space validation (vs price & historical Kumo), Kumo thickness, Fresh Kumo Breakout,
 *   TK Cross quality (Strong/Medium/Weak), and Flat Kijun Equilibrium Rubber-Band guard.
 * - Full Pure Price Action: Fakey/Inside-Bar Traps, Volume Engulfing, Institutional Pin Bar at S/R/Kijun,
 *   Morning/Evening Star, Marubozu Impulse, Multi-Touch S/R Flip Zones, Body-Close BOS vs Wick Fakeout,
 *   EQH/EQL Liquidity Pools, plus Kaufman Efficiency Ratio (ER) & Choppiness Index (CHOP).
 */
object PriceActionIchimokuAnalyzer {

    private fun donchianMid(bars: List<Candle>, len: Int, endExclusive: Int): Double {
        val end = endExclusive.coerceIn(1, bars.size)
        val start = max(0, end - len)
        var hi = Double.NEGATIVE_INFINITY
        var lo = Double.POSITIVE_INFINITY
        for (i in start until end) {
            if (bars[i].high > hi) hi = bars[i].high
            if (bars[i].low < lo) lo = bars[i].low
        }
        return if (hi.isFinite() && lo.isFinite()) (hi + lo) * 0.5 else bars[end - 1].close
    }

    /**
     * Computes full Goichi Hosoda Ichimoku Kinko Hyo analysis + chart overlay series.
     * Returns Pair(signedSignal [-1..+1], IchimokuSnapshot).
     */
    fun analyzeIchimoku(bars: List<Candle>, atr14: Double): Pair<Double, IchimokuSnapshot> {
        val n = bars.size
        if (n < 30) return 0.0 to IchimokuSnapshot()

        val tenkanSeries = DoubleArray(n)
        val kijunSeries = DoubleArray(n)
        val rawSpanA = DoubleArray(n)
        val rawSpanB = DoubleArray(n)

        for (i in 0 until n) {
            val end = i + 1
            val t = donchianMid(bars, 9, end)
            val k = donchianMid(bars, 26, end)
            tenkanSeries[i] = t
            kijunSeries[i] = k
            rawSpanA[i] = (t + k) * 0.5
            rawSpanB[i] = donchianMid(bars, 52, end)
        }

        // Current Kumo plotted at bar i comes from rawSpanA/B calculated 26 bars earlier
        val shift = min(26, max(1, n / 3))
        val spanASeries = DoubleArray(n) { i ->
            val src = (i - shift).coerceAtLeast(0)
            rawSpanA[src]
        }
        val spanBSeries = DoubleArray(n) { i ->
            val src = (i - shift).coerceAtLeast(0)
            rawSpanB[src]
        }

        val last = bars.last()
        val prev = bars[n - 2]
        val prev2 = if (n >= 3) bars[n - 3] else prev
        val price = last.close
        val atr = atr14.coerceAtLeast(price * 0.001)

        val tenkan = tenkanSeries[n - 1]
        val kijun = kijunSeries[n - 1]
        val prevTenkan = tenkanSeries[n - 2]
        val prevKijun = kijunSeries[n - 2]
        val prev3Tenkan = tenkanSeries[max(0, n - 4)]
        val prev3Kijun = kijunSeries[max(0, n - 4)]

        val spanA = spanASeries[n - 1]
        val spanB = spanBSeries[n - 1]
        val cloudTop = max(spanA, spanB)
        val cloudBot = min(spanA, spanB)
        val cloudThicknessAtr = (cloudTop - cloudBot) / atr

        // Future Kumo (26 bars ahead = current unshifted Span A & Span B)
        val futureSpanA = rawSpanA[n - 1]
        val futureSpanB = rawSpanB[n - 1]
        val prevFutureSpanA = rawSpanA[max(0, n - 4)]
        val prevFutureSpanB = rawSpanB[max(0, n - 4)]
        val futureCloudBullish = futureSpanA >= futureSpanB
        val bullKumoTwist = futureSpanA > futureSpanB && prevFutureSpanA <= prevFutureSpanB
        val bearKumoTwist = futureSpanA < futureSpanB && prevFutureSpanA >= prevFutureSpanB
        val kumoTwistFa = when {
            bullKumoTwist -> "چرخش صعودی ابر آینده (Bullish Kumo Twist)"
            bearKumoTwist -> "چرخش نزولی ابر آینده (Bearish Kumo Twist)"
            futureCloudBullish -> "ابر آینده صعودی (سبز)"
            else -> "ابر آینده نزولی (قرمز)"
        }

        // 1. Price vs Current Kumo
        val priceVsCloud = when {
            price > cloudTop -> "ABOVE"
            price < cloudBot -> "BELOW"
            else -> "INSIDE"
        }
        val prevCloudTop = max(spanASeries[n - 2], spanBSeries[n - 2])
        val prevCloudBot = min(spanASeries[n - 2], spanBSeries[n - 2])
        val prev2CloudTop = max(spanASeries[max(0, n - 3)], spanBSeries[max(0, n - 3)])
        val prev2CloudBot = min(spanASeries[max(0, n - 3)], spanBSeries[max(0, n - 3)])

        val freshBullBreakout = price > cloudTop && (prev.close <= prevCloudTop || prev2.close <= prev2CloudTop) && last.isBull
        val freshBearBreakout = price < cloudBot && (prev.close >= prevCloudBot || prev2.close >= prev2CloudBot) && !last.isBull
        val kumoBreakoutFa = when {
            freshBullBreakout -> "شکست تازه رو به بالای ابر کومو"
            freshBearBreakout -> "شکست تازه رو به پایین ابر کومو"
            else -> ""
        }

        // 2. TK Cross Quality (Strong / Medium / Weak by Hosoda's Kumo Position Rules)
        val tkBull = tenkan > kijun
        val tkBear = tenkan < kijun
        val freshBullTkCross = tkBull && (prevTenkan <= prevKijun || prev3Tenkan <= prev3Kijun)
        val freshBearTkCross = tkBear && (prevTenkan >= prevKijun || prev3Tenkan >= prev3Kijun)

        val (tkSigned, tkCrossQualityFa) = when {
            tkBull && priceVsCloud == "ABOVE" ->
                (if (freshBullTkCross) 0.28 else 0.22) to (if (freshBullTkCross) "تقاطع قوی TK بالای ابر" else "چیدمان قوی صعودی (T>K بالای ابر)")
            tkBull && priceVsCloud == "INSIDE" ->
                0.10 to "تقاطع متوسط صعودی (داخل ابر)"
            tkBull && priceVsCloud == "BELOW" ->
                0.04 to "تقاطع ضعیف صعودی (زیر ابر / خلاف روند)"
            tkBear && priceVsCloud == "BELOW" ->
                (if (freshBearTkCross) -0.28 else -0.22) to (if (freshBearTkCross) "تقاطع قوی نزولی TK زیر ابر" else "چیدمان قوی نزولی (T<K زیر ابر)")
            tkBear && priceVsCloud == "INSIDE" ->
                -0.10 to "تقاطع متوسط نزولی (داخل ابر)"
            tkBear && priceVsCloud == "ABOVE" ->
                -0.04 to "تقاطع ضعیف نزولی (بالای ابر / اصلاح)"
            else -> 0.0 to "تنکان و کیجون هم‌تراز"
        }

        // 3. Chikou Span Open-Space Validation (26 bars back against BOTH price & historical Kumo)
        val chikouIdx = max(0, n - 1 - shift)
        val refBar = bars[chikouIdx]
        val refCloudTop = max(spanASeries[chikouIdx], spanBSeries[chikouIdx])
        val refCloudBot = min(spanASeries[chikouIdx], spanBSeries[chikouIdx])
        val chikouBullClear = price > refBar.high && price > refCloudTop
        val chikouBearClear = price < refBar.low && price < refCloudBot
        val chikouOpenSpace = (priceVsCloud == "ABOVE" && chikouBullClear) ||
            (priceVsCloud == "BELOW" && chikouBearClear)
        val chikouSigned = when {
            chikouBullClear -> 0.18
            chikouBearClear -> -0.18
            price > refBar.close -> 0.07
            price < refBar.close -> -0.07
            else -> 0.0
        }

        // 4. Flat Kijun-sen Equilibrium & Rubber-Band Distance Check
        val kijunFlatWindow = min(6, n)
        var kMin = Double.POSITIVE_INFINITY
        var kMax = Double.NEGATIVE_INFINITY
        for (i in (n - kijunFlatWindow) until n) {
            if (kijunSeries[i] < kMin) kMin = kijunSeries[i]
            if (kijunSeries[i] > kMax) kMax = kijunSeries[i]
        }
        val flatKijunMagnet = (kMax - kMin) <= atr * 0.18
        val kijunDistAtr = (price - kijun) / atr
        val kijunSlopeSigned = if (n >= 6) tanh((kijun - kijunSeries[n - 6]) / (atr * 0.8)) * 0.10 else 0.0

        // Combine all 8 Ichimoku components cleanly
        val thickFactor = IndicatorMath.clamp(0.85 + cloudThicknessAtr * 0.10, 0.85, 1.15)
        val cloudPosSigned = when (priceVsCloud) {
            "ABOVE" -> 0.36 * thickFactor
            "BELOW" -> -0.36 * thickFactor
            else -> {
                // Inside Kumo: slight position bias, strictly dampened below
                val midCloud = (cloudTop + cloudBot) * 0.5
                IndicatorMath.clamp((price - midCloud) / max(cloudTop - cloudBot, atr * 0.5) * 0.12, -0.10, 0.10)
            }
        }
        val futureCloudSigned = when {
            bullKumoTwist -> 0.16
            bearKumoTwist -> -0.16
            futureCloudBullish -> 0.10
            else -> -0.10
        }
        val breakoutBonus = when {
            freshBullBreakout -> 0.16
            freshBearBreakout -> -0.16
            else -> 0.0
        }

        // Price reaction relative to Tenkan & Kijun support/resistance
        val tkPriceAlign = when {
            price > tenkan && tenkan >= kijun -> 0.08
            price < tenkan && tenkan <= kijun -> -0.08
            else -> 0.0
        }

        var rawSigned = cloudPosSigned + tkSigned + futureCloudSigned + chikouSigned + kijunSlopeSigned + breakoutBonus + tkPriceAlign

        // Hosoda Rule A: Inside Kumo = Trade-Grade Indecision Filter (compress directional confidence)
        if (priceVsCloud == "INSIDE") {
            rawSigned *= 0.45
        }
        // Hosoda Rule B: Flat Kijun Rubber-Band Overextension Guard (don't chase >2.7 ATR away from flat Kijun!)
        if (flatKijunMagnet && abs(kijunDistAtr) > 2.7 && (kijunDistAtr * rawSigned > 0.0)) {
            val excess = IndicatorMath.clamp((abs(kijunDistAtr) - 2.7) * 0.18, 0.0, 0.30)
            rawSigned *= (1.0 - excess)
        }

        val clamped = IndicatorMath.clamp(rawSigned, -0.96, 0.96)
        val score10 = IndicatorMath.clamp(5.0 + clamped * 4.8, 0.2, 9.8)

        val summaryFa = buildString {
            when (priceVsCloud) {
                "ABOVE" -> append("بالای ابر کومو")
                "BELOW" -> append("زیر ابر کومو")
                else -> append("داخل ابر کومو (منطقه تردید)")
            }
            if (kumoBreakoutFa.isNotBlank()) append(" · $kumoBreakoutFa")
            append(" · $tkCrossQualityFa")
            if (chikouOpenSpace) append(" · چیکو در فضای باز")
            if (flatKijunMagnet && abs(kijunDistAtr) > 2.3) append(" · کشش مغناطیسی کیجون فلت")
        }

        return clamped to IchimokuSnapshot(
            tenkan = tenkan,
            kijun = kijun,
            spanA = spanA,
            spanB = spanB,
            futureSpanA = futureSpanA,
            futureSpanB = futureSpanB,
            cloudTop = cloudTop,
            cloudBot = cloudBot,
            priceVsCloud = priceVsCloud,
            tkCrossQualityFa = tkCrossQualityFa,
            futureCloudBullish = futureCloudBullish,
            kumoTwistFa = kumoTwistFa,
            chikouOpenSpace = chikouOpenSpace,
            kijunDistAtr = kijunDistAtr,
            flatKijunMagnet = flatKijunMagnet,
            kumoBreakoutFa = kumoBreakoutFa,
            score0To10 = score10,
            summaryFa = summaryFa,
            tenkanSeries = tenkanSeries.toList(),
            kijunSeries = kijunSeries.toList(),
            spanASeries = spanASeries.toList(),
            spanBSeries = spanBSeries.toList()
        )
    }

    /**
     * Institutional Pure Price Action Analyzer:
     * Candlestick formations (Fakey, Engulfing, Pin Bar, Morning/Evening Star, Marubozu),
     * Multi-Touch S/R Clustering & Role-Reversal Flip Zones, Body-Close BOS vs Wick Fakeouts,
     * EQH/EQL Liquidity Pools, Kaufman Efficiency Ratio & Choppiness Index.
     */
    fun analyzePriceAction(
        bars: List<Candle>,
        pivots: List<IndicatorMath.PivotPoint>,
        support: Double,
        resistance: Double,
        ema20: Double,
        kijun: Double,
        atr14: Double,
        rvol: Double,
        dowSigned: Double
    ): PriceActionSnapshot {
        val n = bars.size
        if (n < 10) return PriceActionSnapshot()

        val last = bars[n - 1]
        val prev = bars[n - 2]
        val prev2 = bars[n - 3]
        val price = last.close
        val atr = atr14.coerceAtLeast(price * 0.001)
        val closes = bars.map { it.close }

        val er = IndicatorMath.efficiencyRatio(closes, 14)
        val chop = IndicatorMath.choppinessIndex(bars, 14)

        // 1. Multi-Touch Institutional S/R Cluster Strength & Role-Reversal (S/R Flip)
        val pivotHighs = pivots.filter { it.isHigh }
        val pivotLows = pivots.filter { !it.isHigh }
        val supTouches = pivotLows.count { abs(it.price - support) <= atr * 0.65 }.coerceAtLeast(1)
        val resTouches = pivotHighs.count { abs(it.price - resistance) <= atr * 0.65 }.coerceAtLeast(1)

        // S/R Flip Zone: Prior pivot resistance now below price & being retested as support (or vice versa)
        val flippedBullLevel = pivotHighs
            .filter { it.index < n - 4 && price >= it.price - atr * 0.25 && abs(last.low - it.price) <= atr * 0.80 }
            .maxByOrNull { it.price }
        val flippedBearLevel = pivotLows
            .filter { it.index < n - 4 && price <= it.price + atr * 0.25 && abs(last.high - it.price) <= atr * 0.80 }
            .minByOrNull { it.price }

        var flipSigned = 0.0
        val srFlipZoneFa = when {
            flippedBullLevel != null && (last.isBull || last.lowerWick > last.body) -> {
                flipSigned = 0.34
                "تبدیل مقاومت به حمایت (Bullish S/R Flip) روی ${TechnicalBrainEngine.formatSmartPrice(flippedBullLevel.price)}"
            }
            flippedBearLevel != null && (!last.isBull || last.upperWick > last.body) -> {
                flipSigned = -0.34
                "تبدیل حمایت به مقاومت (Bearish S/R Flip) روی ${TechnicalBrainEngine.formatSmartPrice(flippedBearLevel.price)}"
            }
            else -> "بدون پولبک سطح شکسته"
        }

        // 2. Equal Highs (EQH) & Equal Lows (EQL) Liquidity Pools
        val recentHighs = pivotHighs.takeLast(4)
        val recentLows = pivotLows.takeLast(4)
        var eqhLevel: Double? = null
        for (i in 0 until recentHighs.size) {
            for (j in (i + 1) until recentHighs.size) {
                if (abs(recentHighs[i].price - recentHighs[j].price) <= atr * 0.35 && recentHighs[j].price > price) {
                    eqhLevel = (recentHighs[i].price + recentHighs[j].price) * 0.5
                }
            }
        }
        var eqlLevel: Double? = null
        for (i in 0 until recentLows.size) {
            for (j in (i + 1) until recentLows.size) {
                if (abs(recentLows[i].price - recentLows[j].price) <= atr * 0.35 && recentLows[j].price < price) {
                    eqlLevel = (recentLows[i].price + recentLows[j].price) * 0.5
                }
            }
        }
        val liquidityPoolFa = buildList {
            eqhLevel?.let { add("استخر نقدینگی سقف‌های برابر EQH در ${TechnicalBrainEngine.formatSmartPrice(it)}") }
            eqlLevel?.let { add("استخر نقدینگی کف‌های برابر EQL در ${TechnicalBrainEngine.formatSmartPrice(it)}") }
        }.joinToString(" | ")

        // 3. Body-Close BOS Confirmation vs Wick-Only Fakeout Warning
        val lastPivotHigh = pivotHighs.lastOrNull()?.price
        val lastPivotLow = pivotLows.lastOrNull()?.price
        val bullBodyBos = lastPivotHigh != null && last.close > lastPivotHigh && last.isBull && rvol >= 1.05
        val bearBodyBos = lastPivotLow != null && last.close < lastPivotLow && !last.isBull && rvol >= 1.05
        val bosBodyConfirmed = bullBodyBos || bearBodyBos

        val bullFakeoutTrap = lastPivotHigh != null && last.high > lastPivotHigh && last.close < lastPivotHigh && last.upperWick > last.body * 0.7
        val bearFakeoutTrap = lastPivotLow != null && last.low < lastPivotLow && last.close > lastPivotLow && last.lowerWick > last.body * 0.7
        var trapSigned = 0.0
        val fakeoutWarningFa = when {
            bullFakeoutTrap -> {
                trapSigned = -0.35
                "هشدار فیک‌اوت صعودی (شکست با شدو بالای سقف و بسته شدن زیر سطح)"
            }
            bearFakeoutTrap -> {
                trapSigned = 0.35
                "تله فروش / فیک‌اوت نزولی (شکست با شدو زیر کف و بازگشت به داخل رنج)"
            }
            else -> ""
        }

        // 4. Institutional Multi-Candle Price Action Pattern Detection (Priority Order)
        val nearDemand = abs(last.low - support) <= atr * 0.9 || abs(last.low - ema20) <= atr * 0.7 || (kijun > 0.0 && abs(last.low - kijun) <= atr * 0.7)
        val nearSupply = abs(last.high - resistance) <= atr * 0.9 || abs(last.high - ema20) <= atr * 0.7 || (kijun > 0.0 && abs(last.high - kijun) <= atr * 0.7)

        val wasInsideBar = prev.high <= prev2.high && prev.low >= prev2.low
        val bullFakey = wasInsideBar && last.low < prev.low && last.close > prev.high
        val bearFakey = wasInsideBar && last.high > prev.high && last.close < prev.low

        val bullEngulf = last.isBull && !prev.isBull && last.close > prev.open && last.open <= prev.close && last.body > prev.body * 1.05
        val bearEngulf = !last.isBull && prev.isBull && last.close < prev.open && last.open >= prev.close && last.body > prev.body * 1.05

        val bullPin = last.lowerWick >= max(last.body * 1.9, atr * 0.45) && last.upperWick <= last.range * 0.25 && (last.close - last.low) / last.range >= 0.65
        val bearPin = last.upperWick >= max(last.body * 1.9, atr * 0.45) && last.lowerWick <= last.range * 0.25 && (last.high - last.close) / last.range >= 0.65

        val morningStar = !prev2.isBull && prev2.body > atr * 0.45 &&
            prev.body < prev2.body * 0.45 &&
            last.isBull && last.close > (prev2.open + prev2.close) * 0.5
        val eveningStar = prev2.isBull && prev2.body > atr * 0.45 &&
            prev.body < prev2.body * 0.45 &&
            !last.isBull && last.close < (prev2.open + prev2.close) * 0.5

        val bullMarubozu = last.isBull && (last.body / last.range) >= 0.74 && last.range >= atr * 0.85 && rvol >= 1.15
        val bearMarubozu = !last.isBull && (last.body / last.range) >= 0.74 && last.range >= atr * 0.85 && rvol >= 1.15

        val isInsideNow = last.high <= prev.high && last.low >= prev.low

        val (patternNameFa, patternDir, patternStrength) = when {
            bullFakey -> Triple("تله فیکی صعودی (Bullish Fakey Trap)", SignalDirection.LONG, 0.86)
            bearFakey -> Triple("تله فیکی نزولی (Bearish Fakey Trap)", SignalDirection.SHORT, -0.86)
            bullEngulf && rvol >= 1.05 -> Triple("انگلفینگ صعودی تاییدشده با حجم", SignalDirection.LONG, if (nearDemand) 0.82 else 0.66)
            bearEngulf && rvol >= 1.05 -> Triple("انگلفینگ نزولی تاییدشده با حجم", SignalDirection.SHORT, if (nearSupply) -0.82 else -0.66)
            bullPin && nearDemand -> Triple("پین‌بار صعودی در ناحیه تقاضا/کیجون", SignalDirection.LONG, 0.76)
            bearPin && nearSupply -> Triple("پین‌بار نزولی در ناحیه عرضه/کیجون", SignalDirection.SHORT, -0.76)
            morningStar -> Triple("الگوی سه‌کندلی ستاره صبحگاهی", SignalDirection.LONG, 0.72)
            eveningStar -> Triple("الگوی سه‌کندلی ستاره عصرگاهی", SignalDirection.SHORT, -0.72)
            bullMarubozu -> Triple("کندل مومنتوم پرقدرت صعودی (Marubozu)", SignalDirection.LONG, 0.68)
            bearMarubozu -> Triple("کندل مومنتوم پرقدرت نزولی (Marubozu)", SignalDirection.SHORT, -0.68)
            bullPin -> Triple("پین‌بار صعودی (رد کف)", SignalDirection.LONG, 0.48)
            bearPin -> Triple("پین‌بار نزولی (رد سقف)", SignalDirection.SHORT, -0.48)
            isInsideNow -> Triple("کندل فشرده Inside Bar (آماده شکست)", SignalDirection.NEUTRAL, 0.0)
            else -> Triple("حرکت استاندارد کندلی", SignalDirection.NEUTRAL, ((last.close - last.open) / last.range) * 0.25)
        }

        // Composite Trade-Grade Price Action Score (0.2..9.8)
        val rawPaSigned = IndicatorMath.clamp(
            dowSigned * 0.42 +
                patternStrength * 0.34 +
                flipSigned * 0.35 +
                trapSigned * 0.35 +
                (if (bullBodyBos) 0.16 else if (bearBodyBos) -0.16 else 0.0),
            -0.96,
            0.96
        )
        // Dampen extreme Price Action score if Choppiness is high (>61.8) & ER is low (<0.25)
        val chopFactor = if (chop > 61.8 && er < 0.26 && abs(patternStrength) < 0.7) 0.68 else 1.0
        val finalPaSigned = IndicatorMath.clamp(rawPaSigned * chopFactor, -0.96, 0.96)
        val paScore10 = IndicatorMath.clamp(5.0 + finalPaSigned * 4.8, 0.2, 9.8)

        val summaryFa = buildString {
            append(patternNameFa)
            if (bosBodyConfirmed) append(" · شکست ساختاری با بدنه تاییدشد")
            if (fakeoutWarningFa.isNotBlank()) append(" · هشدار فیک‌اوت فعال")
            else if (flipSigned != 0.0) append(" · تایید S/R Flip")
            append(" · کارایی روند ER=${"%.2f".format(er)}")
        }

        return PriceActionSnapshot(
            patternNameFa = patternNameFa,
            patternDirection = patternDir,
            patternStrength = patternStrength,
            srFlipZoneFa = srFlipZoneFa,
            liquidityPoolFa = liquidityPoolFa,
            bosBodyConfirmed = bosBodyConfirmed,
            fakeoutWarningFa = fakeoutWarningFa,
            supportTouches = supTouches,
            resistanceTouches = resTouches,
            efficiencyRatio = er,
            choppinessIndex = chop,
            score0To10 = paScore10,
            summaryFa = summaryFa
        )
    }
}

package com.stormsignal.app.domain.engine

import com.stormsignal.app.domain.model.Candle
import com.stormsignal.app.domain.model.IndicatorValidityStatus
import com.stormsignal.app.domain.model.StrictIchimokuSnapshot
import com.stormsignal.app.domain.model.StrictPriceActionSnapshot
import com.stormsignal.app.domain.model.TechnicalDirection
import com.stormsignal.app.domain.model.VolumeConfirmationStatus
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tanh

/**
 * Strict, exact Goichi Hosoda Ichimoku Kinko Hyo (9 / 26 / 52, displacement strictly 26)
 * and context-aware Pure Price Action analyzer with ZERO silent shortening or zero-placeholders.
 */
object StrictPriceActionIchimoku {

    private const val TENKAN_LEN = 9
    private const val KIJUN_LEN = 26
    private const val SPAN_B_LEN = 52
    private const val SHIFT = 26
    const val MIN_FULL_ICHIMOKU_BARS = SPAN_B_LEN + SHIFT // 78 bars for true shifted Span B & Chikou cloud check

    data class StrictIchimokuSeries(
        val tenkanSeries: List<Double> = emptyList(),
        val kijunSeries: List<Double> = emptyList(),
        val spanASeries: List<Double> = emptyList(),
        val spanBSeries: List<Double> = emptyList(),
        val futureSpanASeries: List<Double> = emptyList(),
        val futureSpanBSeries: List<Double> = emptyList()
    )

    /**
     * Builds exact 9/26/52 Ichimoku overlay series with strict displacement = 26.
     * Returns empty lists when bars.size < 78; uncomputed warmup indices use Double.NaN
     * so charts skip them cleanly instead of plotting shortened windows or 0.0 placeholders.
     */
    fun buildChartSeriesStrict(bars: List<Candle>): StrictIchimokuSeries {
        val n = bars.size
        if (n < MIN_FULL_ICHIMOKU_BARS) return StrictIchimokuSeries()
        val tenkanArr = DoubleArray(n) { Double.NaN }
        val kijunArr = DoubleArray(n) { Double.NaN }
        val rawSpanA = DoubleArray(n) { Double.NaN }
        val rawSpanB = DoubleArray(n) { Double.NaN }
        for (i in 0 until n) {
            val t = donchianMidStrict(bars, TENKAN_LEN, i)
            val k = donchianMidStrict(bars, KIJUN_LEN, i)
            if (t != null) tenkanArr[i] = t
            if (k != null) kijunArr[i] = k
            if (t != null && k != null) rawSpanA[i] = (t + k) * 0.5
            val sb = donchianMidStrict(bars, SPAN_B_LEN, i)
            if (sb != null) rawSpanB[i] = sb
        }
        val spanAArr = DoubleArray(n) { i ->
            val src = i - SHIFT
            if (src >= 0) rawSpanA[src] else Double.NaN
        }
        val spanBArr = DoubleArray(n) { i ->
            val src = i - SHIFT
            if (src >= 0) rawSpanB[src] else Double.NaN
        }
        // Projected Future Kumo strictly for forward displacement rendering (bars n..n+SHIFT-1)
        val futureSpanAArr = DoubleArray(SHIFT) { step ->
            val src = n - SHIFT + step
            if (src in 0 until n) rawSpanA[src] else Double.NaN
        }
        val futureSpanBArr = DoubleArray(SHIFT) { step ->
            val src = n - SHIFT + step
            if (src in 0 until n) rawSpanB[src] else Double.NaN
        }
        return StrictIchimokuSeries(
            tenkanSeries = tenkanArr.toList(),
            kijunSeries = kijunArr.toList(),
            spanASeries = spanAArr.toList(),
            spanBSeries = spanBArr.toList(),
            futureSpanASeries = futureSpanAArr.toList(),
            futureSpanBSeries = futureSpanBArr.toList()
        )
    }

    private fun donchianMidStrict(bars: List<Candle>, len: Int, endInclusive: Int): Double? {
        if (endInclusive < len - 1 || endInclusive >= bars.size) return null
        val start = endInclusive - len + 1
        var hi = Double.NEGATIVE_INFINITY
        var lo = Double.POSITIVE_INFINITY
        for (i in start..endInclusive) {
            val b = bars[i]
            if (!b.high.isFinite() || !b.low.isFinite()) return null
            if (b.high > hi) hi = b.high
            if (b.low < lo) lo = b.low
        }
        return if (hi.isFinite() && lo.isFinite()) (hi + lo) * 0.5 else null
    }

    fun analyzeIchimokuStrict(bars: List<Candle>, atr14: Double?): StrictIchimokuSnapshot {
        val n = bars.size
        if (n < MIN_FULL_ICHIMOKU_BARS) {
            return StrictIchimokuSnapshot(
                valid = false,
                status = IndicatorValidityStatus.INSUFFICIENT_BARS,
                minRequiredBars = MIN_FULL_ICHIMOKU_BARS,
                actualBars = n,
                summaryFa = "برای ایچیموکو دقیق (9/26/52 با جابه‌جایی 26) حداقل $MIN_FULL_ICHIMOKU_BARS کندل بسته نیاز است (موجود: $n)."
            )
        }
        val lastIdx = n - 1
        val tenkan = donchianMidStrict(bars, TENKAN_LEN, lastIdx)
        val kijun = donchianMidStrict(bars, KIJUN_LEN, lastIdx)
        val prevTenkan = donchianMidStrict(bars, TENKAN_LEN, lastIdx - 1)
        val prevKijun = donchianMidStrict(bars, KIJUN_LEN, lastIdx - 1)
        val futureSpanA = if (tenkan != null && kijun != null) (tenkan + kijun) * 0.5 else null
        val futureSpanB = donchianMidStrict(bars, SPAN_B_LEN, lastIdx)
        val prevFutureTenkan = donchianMidStrict(bars, TENKAN_LEN, lastIdx - 3)
        val prevFutureKijun = donchianMidStrict(bars, KIJUN_LEN, lastIdx - 3)
        val prevFutureSpanA = if (prevFutureTenkan != null && prevFutureKijun != null) (prevFutureTenkan + prevFutureKijun) * 0.5 else null
        val prevFutureSpanB = donchianMidStrict(bars, SPAN_B_LEN, lastIdx - 3)

        // Exact shifted Kumo plotted at current bar: computed 26 bars earlier
        val cloudSrcIdx = lastIdx - SHIFT
        val srcTenkan = donchianMidStrict(bars, TENKAN_LEN, cloudSrcIdx)
        val srcKijun = donchianMidStrict(bars, KIJUN_LEN, cloudSrcIdx)
        val spanA = if (srcTenkan != null && srcKijun != null) (srcTenkan + srcKijun) * 0.5 else null
        val spanB = donchianMidStrict(bars, SPAN_B_LEN, cloudSrcIdx)

        val prevCloudSrcIdx = lastIdx - 1 - SHIFT
        val pSrcT = donchianMidStrict(bars, TENKAN_LEN, prevCloudSrcIdx)
        val pSrcK = donchianMidStrict(bars, KIJUN_LEN, prevCloudSrcIdx)
        val prevSpanA = if (pSrcT != null && pSrcK != null) (pSrcT + pSrcK) * 0.5 else null
        val prevSpanB = donchianMidStrict(bars, SPAN_B_LEN, prevCloudSrcIdx)

        if (tenkan == null || kijun == null || spanA == null || spanB == null || futureSpanA == null || futureSpanB == null) {
            return StrictIchimokuSnapshot(
                valid = false,
                status = IndicatorValidityStatus.INVALID_INPUT,
                minRequiredBars = MIN_FULL_ICHIMOKU_BARS,
                actualBars = n,
                summaryFa = "خطای داده غیرمتناهی در محاسبه ایچیموکو دقیق."
            )
        }

        val last = bars[lastIdx]
        val prev = bars[lastIdx - 1]
        val price = last.close
        val safeAtr = atr14?.takeIf { it.isFinite() && it > 0.0 }
        val cloudTop = max(spanA, spanB)
        val cloudBot = min(spanA, spanB)
        val thicknessAtr = safeAtr?.let { (cloudTop - cloudBot) / it }

        val priceVsCloud = when {
            price > cloudTop -> "ABOVE"
            price < cloudBot -> "BELOW"
            else -> "INSIDE"
        }

        val futureCloudBullish = futureSpanA >= futureSpanB
        val bullKumoTwist = prevFutureSpanA != null && prevFutureSpanB != null &&
            futureSpanA > futureSpanB && prevFutureSpanA <= prevFutureSpanB
        val bearKumoTwist = prevFutureSpanA != null && prevFutureSpanB != null &&
            futureSpanA < futureSpanB && prevFutureSpanA >= prevFutureSpanB

        val freshBullBreakout = prevSpanA != null && prevSpanB != null &&
            price > cloudTop && prev.close <= max(prevSpanA, prevSpanB) && last.isBull
        val freshBearBreakout = prevSpanA != null && prevSpanB != null &&
            price < cloudBot && prev.close >= min(prevSpanA, prevSpanB) && !last.isBull

        val freshBullTkCross = prevTenkan != null && prevKijun != null &&
            tenkan > kijun && prevTenkan <= prevKijun
        val freshBearTkCross = prevTenkan != null && prevKijun != null &&
            tenkan < kijun && prevTenkan >= prevKijun

        val (tkSigned, tkQualityFa) = when {
            tenkan > kijun && priceVsCloud == "ABOVE" ->
                (if (freshBullTkCross) 0.28 else 0.20) to (if (freshBullTkCross) "تقاطع قوی صعودی TK بالای ابر" else "چیدمان قوی صعودی بالای ابر")
            tenkan > kijun && priceVsCloud == "INSIDE" -> 0.10 to "تقاطع متوسط صعودی (داخل ابر)"
            tenkan > kijun && priceVsCloud == "BELOW" -> 0.04 to "تقاطع ضعیف صعودی (زیر ابر)"
            tenkan < kijun && priceVsCloud == "BELOW" ->
                (if (freshBearTkCross) -0.28 else -0.20) to (if (freshBearTkCross) "تقاطع قوی نزولی TK زیر ابر" else "چیدمان قوی نزولی زیر ابر")
            tenkan < kijun && priceVsCloud == "INSIDE" -> -0.10 to "تقاطع متوسط نزولی (داخل ابر)"
            tenkan < kijun && priceVsCloud == "ABOVE" -> -0.04 to "تقاطع ضعیف نزولی (بالای ابر)"
            else -> 0.0 to "تنکان و کیجون هم‌تراز"
        }

        // Exact Chikou temporal check against bar 26 periods ago (and historical Kumo at cloudSrcIdx if available)
        val chikouBarIdx = lastIdx - SHIFT
        val refBar = bars[chikouBarIdx]
        val histCloudIdx = chikouBarIdx - SHIFT
        val histT = if (histCloudIdx >= SPAN_B_LEN - 1) donchianMidStrict(bars, TENKAN_LEN, histCloudIdx) else null
        val histK = if (histCloudIdx >= SPAN_B_LEN - 1) donchianMidStrict(bars, KIJUN_LEN, histCloudIdx) else null
        val histSpanA = if (histT != null && histK != null) (histT + histK) * 0.5 else null
        val histSpanB = if (histCloudIdx >= SPAN_B_LEN - 1) donchianMidStrict(bars, SPAN_B_LEN, histCloudIdx) else null

        val chikouBullClear = price > refBar.high && (histSpanA == null || histSpanB == null || price > max(histSpanA, histSpanB))
        val chikouBearClear = price < refBar.low && (histSpanA == null || histSpanB == null || price < min(histSpanA, histSpanB))
        val chikouOpenSpace = (priceVsCloud == "ABOVE" && chikouBullClear) || (priceVsCloud == "BELOW" && chikouBearClear)
        val chikouSigned = when {
            chikouBullClear -> 0.18
            chikouBearClear -> -0.18
            price > refBar.close -> 0.06
            price < refBar.close -> -0.06
            else -> 0.0
        }

        // Flat Kijun Equilibrium check over 6 closed bars
        val recentKijuns = (lastIdx - 5..lastIdx).mapNotNull { donchianMidStrict(bars, KIJUN_LEN, it) }
        val flatKijun = safeAtr != null && recentKijuns.size == 6 &&
            ((recentKijuns.max() - recentKijuns.min()) <= safeAtr * 0.18)
        val kijunDistAtr = safeAtr?.let { (price - kijun) / it }
        val prevKijun5 = donchianMidStrict(bars, KIJUN_LEN, lastIdx - 5)
        val kijunSlope = if (safeAtr != null && prevKijun5 != null) tanh((kijun - prevKijun5) / (safeAtr * 0.8)) * 0.10 else 0.0

        val cloudSigned = when (priceVsCloud) {
            "ABOVE" -> 0.34
            "BELOW" -> -0.34
            else -> 0.0
        }
        val breakoutBonus = when {
            freshBullBreakout -> 0.16
            freshBearBreakout -> -0.16
            else -> 0.0
        }
        // Keep current decision strictly based on CURRENT shifted Kumo (bar - 26), TK, Chikou, and Kijun slope.
        var raw = cloudSigned + tkSigned + chikouSigned + kijunSlope + breakoutBonus
        if (priceVsCloud == "INSIDE") raw *= 0.45
        if (flatKijun && kijunDistAtr != null && abs(kijunDistAtr) > 2.7 && kijunDistAtr * raw > 0.0) {
            raw *= 0.78
        }
        val signed = raw.coerceIn(-0.96, 0.96)

        val summary = buildString {
            append(
                when (priceVsCloud) {
                    "ABOVE" -> "بالای ابر کومو"
                    "BELOW" -> "زیر ابر کومو"
                    else -> "داخل ابر کومو (تردید)"
                }
            )
            append(" · ").append(tkQualityFa)
            if (bullKumoTwist) append(" · چرخش صعودی ابر آینده")
            if (bearKumoTwist) append(" · چرخش نزولی ابر آینده")
            if (freshBullBreakout) append(" · شکست تازه بالای ابر")
            if (freshBearBreakout) append(" · شکست تازه زیر ابر")
            if (chikouOpenSpace) append(" · چیکو آزاد")
            if (flatKijun) append(" · کیجون فلت")
        }

        return StrictIchimokuSnapshot(
            valid = true,
            status = IndicatorValidityStatus.VALID,
            minRequiredBars = MIN_FULL_ICHIMOKU_BARS,
            actualBars = n,
            tenkan = tenkan,
            kijun = kijun,
            spanA = spanA,
            spanB = spanB,
            futureSpanA = futureSpanA,
            futureSpanB = futureSpanB,
            cloudTop = cloudTop,
            cloudBot = cloudBot,
            priceVsCloud = priceVsCloud,
            tkCrossQualityFa = tkQualityFa,
            freshBullTkCross = freshBullTkCross,
            freshBearTkCross = freshBearTkCross,
            futureCloudBullish = futureCloudBullish,
            bullKumoTwist = bullKumoTwist,
            bearKumoTwist = bearKumoTwist,
            freshBullBreakout = freshBullBreakout,
            freshBearBreakout = freshBearBreakout,
            cloudThicknessAtr = thicknessAtr,
            chikouValid = true,
            chikouOpenSpace = chikouOpenSpace,
            kijunDistAtr = kijunDistAtr,
            flatKijunMagnet = flatKijun,
            signedSignal = signed,
            summaryFa = summary,
            currentCloudValid = true,
            futureCloudValid = futureSpanA.isFinite() && futureSpanB.isFinite(),
            displacement = SHIFT
        )
    }

    /**
     * Compatibility bridge for callers not yet migrated to StrictIndicatorMath.StrictPivotPoint.
     */
    @Deprecated(
        message = "Use analyzePriceActionStrict with StrictIndicatorMath.StrictPivotPoint.",
        level = DeprecationLevel.WARNING
    )
    @JvmName("analyzePriceActionStrictLegacyPivots")
    fun analyzePriceActionStrict(
        bars: List<Candle>,
        pivots: List<IndicatorMath.PivotPoint>,
        support: Double,
        resistance: Double,
        ema20: Double?,
        atr14: Double?,
        rvol: Double?,
        sourceTimeframe: String = "4h"
    ): StrictPriceActionSnapshot = analyzePriceActionStrict(
        bars = bars,
        pivots = pivots.map { StrictIndicatorMath.StrictPivotPoint(it.index, it.price, it.isHigh) },
        support = support,
        resistance = resistance,
        ema20 = ema20,
        atr14 = atr14,
        rvol = rvol,
        sourceTimeframe = sourceTimeframe
    )

    fun analyzePriceActionStrict(
        bars: List<Candle>,
        pivots: List<StrictIndicatorMath.StrictPivotPoint>,
        support: Double,
        resistance: Double,
        ema20: Double?,
        atr14: Double?,
        rvol: Double?,
        sourceTimeframe: String = "4h"
    ): StrictPriceActionSnapshot {
        val n = bars.size
        if (n < 20) {
            return StrictPriceActionSnapshot(
                valid = false,
                status = IndicatorValidityStatus.INSUFFICIENT_BARS,
                summaryFa = "حداقل ۲۰ کندل بسته برای پرایس‌اکشن مبتنی بر بافت نیاز است."
            )
        }
        val safeAtr = atr14?.takeIf { it.isFinite() && it > 0.0 }
            ?: return StrictPriceActionSnapshot(
                valid = false,
                status = IndicatorValidityStatus.INSUFFICIENT_BARS,
                summaryFa = "ATR معتبر برای نرمال‌سازی پرایس‌اکشن موجود نیست."
            )

        val last = bars[n - 1]
        val prev = bars[n - 2]
        val prev2 = bars[n - 3]
        val price = last.close
        val closes = bars.map { it.close }
        val er = StrictIndicatorMath.efficiencyRatio(closes, 14).value
        val chop = StrictIndicatorMath.choppinessIndex(bars, 14).value

        val pivotHighs = pivots.filter { it.isHigh }
        val pivotLows = pivots.filter { !it.isHigh }
        val lastTwoHighs = pivotHighs.takeLast(2)
        val lastTwoLows = pivotLows.takeLast(2)

        val hhHlState = when {
            lastTwoHighs.size == 2 && lastTwoLows.size == 2 -> when {
                lastTwoHighs[1].price > lastTwoHighs[0].price && lastTwoLows[1].price > lastTwoLows[0].price -> "HH_HL"
                lastTwoHighs[1].price < lastTwoHighs[0].price && lastTwoLows[1].price < lastTwoLows[0].price -> "LH_LL"
                else -> "RANGE"
            }
            else -> "UNKNOWN"
        }

        val lastSwingHigh = pivotHighs.lastOrNull()?.price
        val lastSwingLow = pivotLows.lastOrNull()?.price
        val volStatus = PriceActionEventDetector.resolveVolumeStatus(rvol, PriceActionEventDetector.RVOL_CONFIRM_THRESHOLD)
        val strongVolStatus = PriceActionEventDetector.resolveVolumeStatus(rvol, PriceActionEventDetector.RVOL_STRONG_THRESHOLD)
        val volConfirmed = volStatus == VolumeConfirmationStatus.VOLUME_CONFIRMED
        val strongVolConfirmed = strongVolStatus == VolumeConfirmationStatus.VOLUME_CONFIRMED

        val bosState = when {
            lastSwingHigh != null && price > lastSwingHigh && last.isBull && hhHlState != "LH_LL" -> "BULLISH_BOS"
            lastSwingLow != null && price < lastSwingLow && !last.isBull && hhHlState != "HH_HL" -> "BEARISH_BOS"
            else -> "NONE"
        }
        val chochState = when {
            lastSwingHigh != null && price > lastSwingHigh && hhHlState == "LH_LL" -> "BULLISH_CHOCH"
            lastSwingLow != null && price < lastSwingLow && hhHlState == "HH_HL" -> "BEARISH_CHOCH"
            else -> "NONE"
        }
        val rawRange = last.high - last.low
        val bodyRatio = if (rawRange > 1e-12) last.body / rawRange else 0.0
        val mssState = when {
            chochState == "BULLISH_CHOCH" && bodyRatio >= 0.58 &&
                (strongVolConfirmed || (last.body >= safeAtr * 0.9 && !volConfirmed && strongVolStatus == VolumeConfirmationStatus.VOLUME_UNAVAILABLE)) -> "BULLISH_MSS"
            chochState == "BEARISH_CHOCH" && bodyRatio >= 0.58 &&
                (strongVolConfirmed || (last.body >= safeAtr * 0.9 && !volConfirmed && strongVolStatus == VolumeConfirmationStatus.VOLUME_UNAVAILABLE)) -> "BEARISH_MSS"
            else -> "NONE"
        }

        // Breakout vs Failed Breakout vs Breakdown
        val prevRangeHigh = bars.subList(max(0, n - 21), n - 1).maxOf { it.high }
        val prevRangeLow = bars.subList(max(0, n - 21), n - 1).minOf { it.low }
        val breakoutState = when {
            price > prevRangeHigh && last.isBull && bodyRatio >= 0.45 -> "BULLISH_BREAKOUT"
            price < prevRangeLow && !last.isBull && bodyRatio >= 0.45 -> "BEARISH_BREAKDOWN"
            else -> "NONE"
        }
        val failedBreakout = when {
            last.high > prevRangeHigh && price < prevRangeHigh && last.upperWick > last.body * 0.7 -> "FAILED_BULL_BREAKOUT"
            last.low < prevRangeLow && price > prevRangeLow && last.lowerWick > last.body * 0.7 -> "FAILED_BEAR_BREAKDOWN"
            else -> "NONE"
        }

        // EQH / EQL Liquidity pools
        val recentHighs = pivotHighs.takeLast(5)
        val recentLows = pivotLows.takeLast(5)
        var eqhLevel: Double? = null
        for (i in recentHighs.indices) {
            for (j in i + 1 until recentHighs.size) {
                if (abs(recentHighs[i].price - recentHighs[j].price) <= safeAtr * 0.35 && recentHighs[j].price >= price * 0.995) {
                    eqhLevel = (recentHighs[i].price + recentHighs[j].price) * 0.5
                }
            }
        }
        var eqlLevel: Double? = null
        for (i in recentLows.indices) {
            for (j in i + 1 until recentLows.size) {
                if (abs(recentLows[i].price - recentLows[j].price) <= safeAtr * 0.35 && recentLows[j].price <= price * 1.005) {
                    eqlLevel = (recentLows[i].price + recentLows[j].price) * 0.5
                }
            }
        }

        // Liquidity Sweep
        val liquiditySweep = when {
            last.low < prevRangeLow && last.close > prevRangeLow && last.lowerWick > last.body * 0.55 -> "BULLISH_SWEEP"
            last.high > prevRangeHigh && last.close < prevRangeHigh && last.upperWick > last.body * 0.55 -> "BEARISH_SWEEP"
            else -> "NONE"
        }

        // S/R Flip + Retest + Pullback
        val flippedBull = pivotHighs.filter { it.index < n - 4 && price >= it.price - safeAtr * 0.25 && abs(last.low - it.price) <= safeAtr * 0.80 }
            .maxByOrNull { it.price }
        val flippedBear = pivotLows.filter { it.index < n - 4 && price <= it.price + safeAtr * 0.25 && abs(last.high - it.price) <= safeAtr * 0.80 }
            .minByOrNull { it.price }
        val srFlipZone = when {
            flippedBull != null && (last.isBull || last.lowerWick > last.body) -> "BULLISH_FLIP"
            flippedBear != null && (!last.isBull || last.upperWick > last.body) -> "BEARISH_FLIP"
            else -> "NONE"
        }
        val retestState = when {
            srFlipZone == "BULLISH_FLIP" -> "BULLISH_RETEST"
            srFlipZone == "BEARISH_FLIP" -> "BEARISH_RETEST"
            else -> "NONE"
        }
        val pullbackState = when {
            hhHlState == "HH_HL" && ema20 != null && last.low <= ema20 + safeAtr * 0.45 && price >= ema20 -> "BULLISH_PULLBACK"
            hhHlState == "LH_LL" && ema20 != null && last.high >= ema20 - safeAtr * 0.45 && price <= ema20 -> "BEARISH_PULLBACK"
            else -> "NONE"
        }

        // Multi-bar context-validated candlestick patterns
        val nearDemand = abs(last.low - support) <= safeAtr * 0.9 || (ema20 != null && abs(last.low - ema20) <= safeAtr * 0.7)
        val nearSupply = abs(last.high - resistance) <= safeAtr * 0.9 || (ema20 != null && abs(last.high - ema20) <= safeAtr * 0.7)
        val patterns = mutableListOf<String>()
        var patternDir = TechnicalDirection.NEUTRAL
        var patternStrength = 0.0

        val isInsideBar = last.high <= prev.high && last.low >= prev.low
        val wasInsideBar = prev.high <= prev2.high && prev.low >= prev2.low
        val bullFakey = wasInsideBar && last.low < prev.low && last.close > prev.high
        val bearFakey = wasInsideBar && last.high > prev.high && last.close < prev.low
        val bullEngulf = last.isBull && !prev.isBull && last.close > prev.open && last.open <= prev.close && last.body > prev.body * 1.05 && nearDemand
        val bearEngulf = !last.isBull && prev.isBull && last.close < prev.open && last.open >= prev.close && last.body > prev.body * 1.05 && nearSupply
        val bullPin = last.lowerWick >= max(last.body * 1.9, safeAtr * 0.45) && last.upperWick <= last.range * 0.25 && nearDemand
        val bearPin = last.upperWick >= max(last.body * 1.9, safeAtr * 0.45) && last.lowerWick <= last.range * 0.25 && nearSupply

        if (bullFakey) { patterns.add("Bullish Fakeout/Fakey"); patternDir = TechnicalDirection.LONG; patternStrength = 0.85 }
        else if (bearFakey) { patterns.add("Bearish Fakeout/Fakey"); patternDir = TechnicalDirection.SHORT; patternStrength = -0.85 }
        if (bullEngulf) { patterns.add("Bullish Engulfing در حمایت"); if (patternDir == TechnicalDirection.NEUTRAL) { patternDir = TechnicalDirection.LONG; patternStrength = 0.76 } }
        if (bearEngulf) { patterns.add("Bearish Engulfing در مقاومت"); if (patternDir == TechnicalDirection.NEUTRAL) { patternDir = TechnicalDirection.SHORT; patternStrength = -0.76 } }
        if (bullPin) { patterns.add("Bullish Pin Bar در تقاضا"); if (patternDir == TechnicalDirection.NEUTRAL) { patternDir = TechnicalDirection.LONG; patternStrength = 0.68 } }
        if (bearPin) { patterns.add("Bearish Pin Bar در عرضه"); if (patternDir == TechnicalDirection.NEUTRAL) { patternDir = TechnicalDirection.SHORT; patternStrength = -0.68 } }
        if (isInsideBar) patterns.add("Inside Bar (فشردگی)")
        if (failedBreakout != "NONE") patterns.add(if (failedBreakout == "FAILED_BULL_BREAKOUT") "Fakeout صعودی" else "Fakeout نزولی")

        val supTouches = pivotLows.count { abs(it.price - support) <= safeAtr * 0.65 }.coerceAtLeast(1)
        val resTouches = pivotHighs.count { abs(it.price - resistance) <= safeAtr * 0.65 }.coerceAtLeast(1)

        val structFa = when {
            mssState == "BULLISH_MSS" -> "تغییر ساختار قوی صعودی (MSS)"
            mssState == "BEARISH_MSS" -> "تغییر ساختار قوی نزولی (MSS)"
            bosState == "BULLISH_BOS" -> "شکست ساختار صعودی (BOS)"
            bosState == "BEARISH_BOS" -> "شکست ساختار نزولی (BOS)"
            chochState == "BULLISH_CHOCH" -> "تغییر کاراکتر صعودی (CHoCH)"
            chochState == "BEARISH_CHOCH" -> "تغییر کاراکتر نزولی (CHoCH)"
            hhHlState == "HH_HL" -> "روند ساختاری صعودی (HH/HL)"
            hhHlState == "LH_LL" -> "روند ساختاری نزولی (LH/LL)"
            else -> "تراکم / رنج ساختاری"
        }

        val summary = buildString {
            append(structFa)
            if (retestState != "NONE") append(" · ").append(if (retestState == "BULLISH_RETEST") "Retest صعودی" else "Retest نزولی")
            if (failedBreakout != "NONE") append(" · شکست کاذب")
            if (liquiditySweep != "NONE") append(" · جاروی نقدینگی")
            if (patterns.isNotEmpty()) append(" · ").append(patterns.first())
        }

        return StrictPriceActionSnapshot(
            valid = true,
            status = IndicatorValidityStatus.VALID,
            structureStateFa = structFa,
            hhHlState = hhHlState,
            bosState = bosState,
            chochState = chochState,
            mssState = mssState,
            breakoutState = breakoutState,
            retestState = retestState,
            pullbackState = pullbackState,
            failedBreakout = failedBreakout,
            liquiditySweep = liquiditySweep,
            eqhLevel = eqhLevel,
            eqlLevel = eqlLevel,
            srFlipZone = srFlipZone,
            candlePatterns = patterns,
            patternDirection = patternDir,
            patternStrength = patternStrength,
            efficiencyRatio = er,
            choppinessIndex = chop,
            supportTouches = supTouches,
            resistanceTouches = resTouches,
            summaryFa = summary,
            atrValid = true,
            volumeConfirmationStatus = volStatus,
            events = PriceActionEventDetector.detectEvents(
                closedBars = bars,
                sourceTimeframe = sourceTimeframe,
                ema20Series = ema20?.let { List(n) { idx -> if (idx == n - 1) it else Double.NaN } } ?: emptyList(),
                atr14Series = List(n) { safeAtr }
            )
        )
    }
}

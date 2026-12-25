package com.stormsignal.app.domain.engine

import com.stormsignal.app.domain.model.Candle
import com.stormsignal.app.domain.model.EventConfirmationStatus
import com.stormsignal.app.domain.model.IchimokuSnapshot
import com.stormsignal.app.domain.model.PriceActionSnapshot
import com.stormsignal.app.domain.model.SignalDirection
import com.stormsignal.app.domain.model.StrictIchimokuSnapshot
import com.stormsignal.app.domain.model.VolumeConfirmationStatus
import kotlin.math.abs
import kotlin.math.max

/**
 * Institutional Master Price Action & Full 8-Factor Goichi Hosoda Ichimoku Kinko Hyo Analyzer
 * (Phase 2 — Strict Parity, Zero Legacy IndicatorMath in Core).
 */
object PriceActionIchimokuAnalyzer {

    /**
     * Converts a StrictIchimokuSnapshot (exact 9/26/52, displacement = 26) into IchimokuSnapshot.
     * Invalid/insufficient snapshots are marked valid = false, priceVsCloud = "UNKNOWN",
     * score0To10 = Double.NaN, kijunDistAtr = Double.NaN, and return empty overlay series.
     */
    fun toSnapshot(strict: StrictIchimokuSnapshot, bars: List<Candle>): Pair<Double, IchimokuSnapshot> {
        val signedRaw = strict.signedSignal
        if (!strict.valid || signedRaw == null || !signedRaw.isFinite()) {
            return Double.NaN to IchimokuSnapshot(
                valid = false,
                status = strict.status,
                priceVsCloud = "UNKNOWN",
                tkCrossQualityFa = strict.tkCrossQualityFa,
                futureCloudBullish = false,
                kumoTwistFa = "داده ناکافی",
                chikouOpenSpace = false,
                kijunDistAtr = Double.NaN,
                flatKijunMagnet = false,
                kumoBreakoutFa = "",
                score0To10 = Double.NaN,
                summaryFa = strict.summaryFa
            )
        }

        val series = StrictPriceActionIchimoku.buildChartSeriesStrict(bars)
        val clamped = StrictIndicatorMath.clampOrNull(signedRaw, -0.96, 0.96) ?: Double.NaN
        val score10 = StrictIndicatorMath.clampOrNull(5.0 + clamped * 4.8, 0.2, 9.8) ?: Double.NaN
        val futureBull = strict.futureCloudBullish ?: false
        val kumoTwistFa = when {
            strict.bullKumoTwist -> "چرخش صعودی ابر آینده (Bullish Kumo Twist)"
            strict.bearKumoTwist -> "چرخش نزولی ابر آینده (Bearish Kumo Twist)"
            futureBull -> "ابر آینده صعودی (سبز)"
            else -> "ابر آینده نزولی (قرمز)"
        }
        val kumoBreakoutFa = when {
            strict.freshBullBreakout -> "شکست تازه رو به بالای ابر کومو"
            strict.freshBearBreakout -> "شکست تازه رو به پایین ابر کومو"
            else -> ""
        }

        return clamped to IchimokuSnapshot(
            valid = true,
            status = strict.status,
            tenkan = strict.tenkan ?: 0.0,
            kijun = strict.kijun ?: 0.0,
            spanA = strict.spanA ?: 0.0,
            spanB = strict.spanB ?: 0.0,
            futureSpanA = strict.futureSpanA ?: 0.0,
            futureSpanB = strict.futureSpanB ?: 0.0,
            cloudTop = strict.cloudTop ?: 0.0,
            cloudBot = strict.cloudBot ?: 0.0,
            priceVsCloud = strict.priceVsCloud,
            tkCrossQualityFa = strict.tkCrossQualityFa,
            futureCloudBullish = futureBull,
            kumoTwistFa = kumoTwistFa,
            chikouOpenSpace = strict.chikouOpenSpace == true,
            kijunDistAtr = strict.kijunDistAtr ?: Double.NaN,
            flatKijunMagnet = strict.flatKijunMagnet,
            kumoBreakoutFa = kumoBreakoutFa,
            score0To10 = score10,
            summaryFa = strict.summaryFa,
            tenkanSeries = series.tenkanSeries,
            kijunSeries = series.kijunSeries,
            spanASeries = series.spanASeries,
            spanBSeries = series.spanBSeries,
            futureSpanASeries = series.futureSpanASeries,
            futureSpanBSeries = series.futureSpanBSeries,
            displacement = strict.displacement
        )
    }

    /**
     * Computes strict Goichi Hosoda Ichimoku Kinko Hyo analysis (9/26/52, shift = 26) + overlay series.
     */
    fun analyzeIchimoku(bars: List<Candle>, atr14: Double): Pair<Double, IchimokuSnapshot> {
        val strict = StrictPriceActionIchimoku.analyzeIchimokuStrict(bars, atr14.takeIf { it.isFinite() && it > 0.0 })
        return toSnapshot(strict, bars)
    }

    /**
     * Temporary compatibility bridge for callers not yet migrated to StrictIndicatorMath.StrictPivotPoint.
     */
    @Deprecated(
        message = "Use analyzePriceAction with StrictIndicatorMath.StrictPivotPoint.",
        level = DeprecationLevel.WARNING
    )
    @JvmName("analyzePriceActionLegacyPivots")
    fun analyzePriceAction(
        bars: List<Candle>,
        pivots: List<IndicatorMath.PivotPoint>,
        support: Double,
        resistance: Double,
        ema20: Double,
        kijun: Double,
        atr14: Double,
        rvol: Double,
        dowSigned: Double,
        sourceTimeframe: String = "4h"
    ): PriceActionSnapshot = analyzePriceAction(
        bars = bars,
        pivots = pivots.map { StrictIndicatorMath.StrictPivotPoint(it.index, it.price, it.isHigh) },
        support = support,
        resistance = resistance,
        ema20 = ema20,
        kijun = kijun,
        atr14 = atr14,
        rvol = rvol,
        dowSigned = dowSigned,
        sourceTimeframe = sourceTimeframe
    )

    /**
     * Institutional Pure Price Action Analyzer (Strict Pivot & Zero-Fabrication ATR/Volume Edition).
     */
    fun analyzePriceAction(
        bars: List<Candle>,
        pivots: List<StrictIndicatorMath.StrictPivotPoint>,
        support: Double,
        resistance: Double,
        ema20: Double,
        kijun: Double,
        atr14: Double,
        rvol: Double,
        dowSigned: Double,
        sourceTimeframe: String = "4h"
    ): PriceActionSnapshot {
        val n = bars.size
        if (n < 10) return PriceActionSnapshot()

        val last = bars[n - 1]
        val prev = bars[n - 2]
        val prev2 = bars[n - 3]
        val price = last.close
        val atrValid = atr14.isFinite() && atr14 > 0.0
        val volStatus = PriceActionEventDetector.resolveVolumeStatus(
            rvol.takeIf { it.isFinite() },
            PriceActionEventDetector.RVOL_CONFIRM_THRESHOLD
        )
        val closes = bars.map { it.close }

        val erReading = StrictIndicatorMath.efficiencyRatio(closes, 14)
        val chopReading = StrictIndicatorMath.choppinessIndex(bars, 14)
        val er = erReading.value ?: Double.NaN
        val chop = chopReading.value ?: Double.NaN

        if (!atrValid) {
            val safeEvents = PriceActionEventDetector.detectEvents(
                closedBars = bars,
                sourceTimeframe = sourceTimeframe,
                ema20Series = if (ema20.isFinite()) List(n) { if (it == n - 1) ema20 else Double.NaN } else emptyList(),
                atr14Series = emptyList()
            )
            return PriceActionSnapshot(
                patternNameFa = "ATR نامعتبر — ارزیابی نرمال‌شده غیرفعال",
                patternDirection = SignalDirection.NEUTRAL,
                patternStrength = 0.0,
                srFlipZoneFa = "ناموجود (ATR نامعتبر)",
                liquidityPoolFa = "",
                bosBodyConfirmed = false,
                fakeoutWarningFa = "",
                supportTouches = 0,
                resistanceTouches = 0,
                efficiencyRatio = er,
                choppinessIndex = chop,
                score0To10 = Double.NaN,
                summaryFa = "ATR معتبر نیست؛ هیچ مقدار جایگزین ساختگی اعمال نشد. · ER=${if (er.isFinite()) "%.2f".format(er) else "—"}",
                atrValid = false,
                volumeConfirmationStatus = volStatus,
                confirmationStatus = EventConfirmationStatus.DETECTED,
                events = safeEvents
            )
        }
        val atr = atr14

        // 1. Multi-Touch Institutional S/R Cluster Strength & Role-Reversal (S/R Flip)
        val pivotHighs = pivots.filter { it.isHigh }
        val pivotLows = pivots.filter { !it.isHigh }
        val supTouches = pivotLows.count { abs(it.price - support) <= atr * 0.65 }.coerceAtLeast(1)
        val resTouches = pivotHighs.count { abs(it.price - resistance) <= atr * 0.65 }.coerceAtLeast(1)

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
        val rvolOk = volStatus == VolumeConfirmationStatus.VOLUME_CONFIRMED
        val bullBodyBos = lastPivotHigh != null && last.close > lastPivotHigh && last.isBull
        val bearBodyBos = lastPivotLow != null && last.close < lastPivotLow && !last.isBull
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

        // 4. Institutional Multi-Candle Price Action Pattern Detection
        val nearDemand = abs(last.low - support) <= atr * 0.9 ||
            (ema20.isFinite() && abs(last.low - ema20) <= atr * 0.7) ||
            (kijun > 0.0 && abs(last.low - kijun) <= atr * 0.7)
        val nearSupply = abs(last.high - resistance) <= atr * 0.9 ||
            (ema20.isFinite() && abs(last.high - ema20) <= atr * 0.7) ||
            (kijun > 0.0 && abs(last.high - kijun) <= atr * 0.7)

        val wasInsideBar = prev.high <= prev2.high && prev.low >= prev2.low
        val bullFakey = wasInsideBar && last.low < prev.low && last.close > prev.high
        val bearFakey = wasInsideBar && last.high > prev.high && last.close < prev.low

        val bullEngulf = last.isBull && !prev.isBull && last.close > prev.open && last.open <= prev.close && last.body > prev.body * 1.05
        val bearEngulf = !last.isBull && prev.isBull && last.close < prev.open && last.open >= prev.close && last.body > prev.body * 1.05

        val lastRawRange = last.high - last.low
        val isLastFlat = lastRawRange <= 1e-12
        val bullPin = !isLastFlat && last.lowerWick >= max(last.body * 1.9, atr * 0.45) && last.upperWick <= lastRawRange * 0.25 && (last.close - last.low) / lastRawRange >= 0.65
        val bearPin = !isLastFlat && last.upperWick >= max(last.body * 1.9, atr * 0.45) && last.lowerWick <= lastRawRange * 0.25 && (last.high - last.close) / lastRawRange >= 0.65

        val morningStar = !prev2.isBull && prev2.body > atr * 0.45 &&
            prev.body < prev2.body * 0.45 &&
            last.isBull && last.close > (prev2.open + prev2.close) * 0.5
        val eveningStar = prev2.isBull && prev2.body > atr * 0.45 &&
            prev.body < prev2.body * 0.45 &&
            !last.isBull && last.close < (prev2.open + prev2.close) * 0.5

        val bullMarubozu = !isLastFlat && last.isBull && (last.body / lastRawRange) >= 0.74 && lastRawRange >= atr * 0.85 && rvol.isFinite() && rvol >= 1.15
        val bearMarubozu = !isLastFlat && !last.isBull && (last.body / lastRawRange) >= 0.74 && lastRawRange >= atr * 0.85 && rvol.isFinite() && rvol >= 1.15

        val isInsideNow = last.high <= prev.high && last.low >= prev.low

        val (patternNameFa, patternDir, patternStrength) = when {
            bullFakey -> Triple("تله فیکی صعودی (Bullish Fakey Trap)", SignalDirection.LONG, 0.86)
            bearFakey -> Triple("تله فیکی نزولی (Bearish Fakey Trap)", SignalDirection.SHORT, -0.86)
            bullEngulf && rvolOk -> Triple("انگلفینگ صعودی تاییدشده با حجم", SignalDirection.LONG, if (nearDemand) 0.82 else 0.66)
            bearEngulf && rvolOk -> Triple("انگلفینگ نزولی تاییدشده با حجم", SignalDirection.SHORT, if (nearSupply) -0.82 else -0.66)
            bullEngulf -> Triple("انگلفینگ صعودی (${volStatus.labelFa})", SignalDirection.LONG, if (nearDemand) 0.58 else 0.44)
            bearEngulf -> Triple("انگلفینگ نزولی (${volStatus.labelFa})", SignalDirection.SHORT, if (nearSupply) -0.58 else -0.44)
            bullPin && nearDemand -> Triple("پین‌بار صعودی در ناحیه تقاضا/کیجون", SignalDirection.LONG, 0.76)
            bearPin && nearSupply -> Triple("پین‌بار نزولی در ناحیه عرضه/کیجون", SignalDirection.SHORT, -0.76)
            morningStar -> Triple("الگوی سه‌کندلی ستاره صبحگاهی", SignalDirection.LONG, 0.72)
            eveningStar -> Triple("الگوی سه‌کندلی ستاره عصرگاهی", SignalDirection.SHORT, -0.72)
            bullMarubozu -> Triple("کندل مومنتوم پرقدرت صعودی (Marubozu)", SignalDirection.LONG, 0.68)
            bearMarubozu -> Triple("کندل مومنتوم پرقدرت نزولی (Marubozu)", SignalDirection.SHORT, -0.68)
            bullPin -> Triple("پین‌بار صعودی (رد کف)", SignalDirection.LONG, 0.48)
            bearPin -> Triple("پین‌بار نزولی (رد سقف)", SignalDirection.SHORT, -0.48)
            isInsideNow -> Triple("کندل فشرده Inside Bar (آماده شکست)", SignalDirection.NEUTRAL, 0.0)
            isLastFlat -> Triple("کندل تخت / بدون نوسان (Zero Range)", SignalDirection.NEUTRAL, 0.0)
            else -> Triple("حرکت استاندارد کندلی", SignalDirection.NEUTRAL, ((last.close - last.open) / lastRawRange) * 0.25)
        }

        // Composite Trade-Grade Price Action Score (0.2..9.8)
        val rawPaSigned = StrictIndicatorMath.clampOrNull(
            dowSigned * 0.42 +
                patternStrength * 0.34 +
                flipSigned * 0.35 +
                trapSigned * 0.35 +
                (if (bullBodyBos) 0.16 else if (bearBodyBos) -0.16 else 0.0),
            -0.96,
            0.96
        ) ?: 0.0
        val chopFactor = if (chop.isFinite() && er.isFinite() && chop > 61.8 && er < 0.26 && abs(patternStrength) < 0.7) 0.68 else 1.0
        val finalPaSigned = StrictIndicatorMath.clampOrNull(rawPaSigned * chopFactor, -0.96, 0.96) ?: 0.0
        val paScore10 = StrictIndicatorMath.clampOrNull(5.0 + finalPaSigned * 4.8, 0.2, 9.8) ?: 5.0

        val summaryFa = buildString {
            append(patternNameFa)
            if (bosBodyConfirmed) append(" · شکست ساختاری با بدنه تاییدشد")
            if (fakeoutWarningFa.isNotBlank()) append(" · هشدار فیک‌اوت فعال")
            else if (flipSigned != 0.0) append(" · تایید S/R Flip")
            append(" · کارایی روند ER=${if (er.isFinite()) "%.2f".format(er) else "—"}")
        }

        val typedEvents = PriceActionEventDetector.detectEvents(
            closedBars = bars,
            sourceTimeframe = sourceTimeframe,
            ema20Series = if (ema20.isFinite()) List(n) { if (it == n - 1) ema20 else Double.NaN } else emptyList(),
            atr14Series = List(n) { atr }
        )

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
            summaryFa = summaryFa,
            atrValid = true,
            volumeConfirmationStatus = volStatus,
            confirmationStatus = if (bosBodyConfirmed || patternDir != SignalDirection.NEUTRAL) {
                EventConfirmationStatus.CONFIRMED
            } else {
                EventConfirmationStatus.DETECTED
            },
            events = typedEvents
        )
    }
}

package com.stormsignal.app.domain.engine

import com.stormsignal.app.domain.model.Candle
import com.stormsignal.app.domain.model.IndicatorReading
import com.stormsignal.app.domain.model.IndicatorValidityStatus
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Strict, validity-aware technical indicator library with ZERO fabricated defaults
 * and ZERO dependency on legacy IndicatorMath (Stage 5 / Phase 1 Complete).
 *
 * Parity-aligned 1-to-1 with `app/scripts/storm_features.py`:
 * - Never substitutes RSI=50, CMF=0, RVOL=1.0, TSI=0, MFI=50, ER=0.5, or CHOP=50 on short/invalid series.
 * - Never shortens EMA50 or EMA200 windows.
 * - Always rejects NaN / Infinity and missing/negative volumes explicitly.
 * - Always uses SMA-seeded EMA and Wilder RMA smoothing.
 */
object StrictIndicatorMath {

    private const val EPS = 1e-12

    fun clampOrNull(v: Double?, lo: Double, hi: Double): Double? {
        if (v == null || !v.isFinite()) return null
        return max(lo, min(hi, v))
    }

    fun sigmoid(z: Double): Double {
        if (!z.isFinite()) return Double.NaN
        val cz = z.coerceIn(-30.0, 30.0)
        return 1.0 / (1.0 + exp(-cz))
    }

    private fun hasNonFiniteClose(values: List<Double>): Boolean = values.any { !it.isFinite() }

    private fun hasInvalidCandle(bars: List<Candle>): Boolean = bars.any {
        !it.open.isFinite() || !it.high.isFinite() || !it.low.isFinite() ||
            !it.close.isFinite() ||
            it.open <= 0.0 || it.high <= 0.0 || it.low <= 0.0 || it.close <= 0.0 ||
            it.high < it.low
    }

    private fun hasMissingOrNegativeVolume(bars: List<Candle>): Boolean = bars.any {
        !it.volume.isFinite() || it.volume < 0.0
    }

    // ==================== Moving Averages & True Range ====================

    fun smaSeries(values: List<Double>, period: Int): List<Double?> {
        val n = values.size
        if (n == 0 || period <= 0) return emptyList()
        val out = arrayOfNulls<Double>(n)
        for (i in (period - 1) until n) {
            var sum = 0.0
            var valid = true
            for (j in (i - period + 1)..i) {
                val v = values[j]
                if (!v.isFinite()) { valid = false; break }
                sum += v
            }
            out[i] = if (valid) sum / period else null
        }
        return out.toList()
    }

    fun sma(values: List<Double>, period: Int): IndicatorReading<Double> {
        if (period <= 0) return IndicatorReading(null, IndicatorValidityStatus.INVALID_INPUT, 1, values.size)
        if (values.size < period) {
            return IndicatorReading(null, IndicatorValidityStatus.INSUFFICIENT_BARS, period, values.size)
        }
        if (hasNonFiniteClose(values.takeLast(period))) {
            return IndicatorReading(null, IndicatorValidityStatus.INVALID_INPUT, period, values.size, "Non-finite value")
        }
        return IndicatorReading(smaSeries(values, period).last(), IndicatorValidityStatus.VALID, period, values.size)
    }

    /**
     * Exact SMA-seeded EMA. Indices < (period - 1) are null.
     */
    fun emaSeries(values: List<Double>, period: Int): List<Double?> {
        val n = values.size
        if (n == 0 || period <= 0) return emptyList()
        val out = arrayOfNulls<Double>(n)
        if (n < period) return out.toList()
        var seed = 0.0
        for (i in 0 until period) {
            val v = values[i]
            if (!v.isFinite()) return out.toList()
            seed += v
        }
        var prev = seed / period
        out[period - 1] = prev
        val k = 2.0 / (period + 1.0)
        for (i in period until n) {
            val v = values[i]
            if (!v.isFinite()) {
                out[i] = null
                return out.toList()
            }
            prev = v * k + prev * (1.0 - k)
            out[i] = prev
        }
        return out.toList()
    }

    /**
     * Exact SMA-seeded EMA over nullable series (e.g., MACD line or OBV series with leading nulls).
     */
    fun emaSeriesNullable(values: List<Double?>, period: Int): List<Double?> {
        val n = values.size
        if (n == 0 || period <= 0) return emptyList()
        val out = arrayOfNulls<Double>(n)
        val firstValid = values.indexOfFirst { it != null && it.isFinite() }
        if (firstValid < 0 || firstValid + period > n) return out.toList()
        var seed = 0.0
        for (i in firstValid until (firstValid + period)) {
            val v = values[i] ?: return out.toList()
            if (!v.isFinite()) return out.toList()
            seed += v
        }
        var prev = seed / period
        val seedIdx = firstValid + period - 1
        out[seedIdx] = prev
        val k = 2.0 / (period + 1.0)
        for (i in (seedIdx + 1) until n) {
            val v = values[i] ?: return out.toList()
            if (!v.isFinite()) return out.toList()
            prev = v * k + prev * (1.0 - k)
            out[i] = prev
        }
        return out.toList()
    }

    fun ema(values: List<Double>, period: Int): IndicatorReading<Double> {
        if (period <= 0) return IndicatorReading(null, IndicatorValidityStatus.INVALID_INPUT, 1, values.size)
        if (values.size < period) {
            return IndicatorReading(
                null,
                IndicatorValidityStatus.INSUFFICIENT_BARS,
                period,
                values.size,
                "نیاز به حداقل $period کندل برای EMA$period واقعی"
            )
        }
        if (hasNonFiniteClose(values)) {
            return IndicatorReading(null, IndicatorValidityStatus.INVALID_INPUT, period, values.size, "مقدار NaN/Infinity")
        }
        val value = emaSeries(values, period).lastOrNull()
        return if (value != null && value.isFinite()) {
            IndicatorReading(value, IndicatorValidityStatus.VALID, period, values.size)
        } else {
            IndicatorReading(null, IndicatorValidityStatus.INVALID_INPUT, period, values.size)
        }
    }

    /**
     * Exact Wilder RMA (SMA-seeded, alpha = 1 / period). Indices < (period - 1) are null.
     */
    fun rmaSeries(values: List<Double>, period: Int): List<Double?> {
        val n = values.size
        if (n == 0 || period <= 0 || n < period) return List(n) { null }
        val out = arrayOfNulls<Double>(n)
        var sum = 0.0
        for (i in 0 until period) {
            if (!values[i].isFinite()) return out.toList()
            sum += values[i]
        }
        var prev = sum / period
        out[period - 1] = prev
        for (i in period until n) {
            val v = values[i]
            if (!v.isFinite()) return out.toList()
            prev = (prev * (period - 1) + v) / period
            out[i] = prev
        }
        return out.toList()
    }

    fun trueRangeSeries(bars: List<Candle>): List<Double?> {
        val n = bars.size
        if (n == 0) return emptyList()
        if (hasInvalidCandle(bars)) return List(n) { null }
        val out = arrayOfNulls<Double>(n)
        out[0] = (bars[0].high - bars[0].low).coerceAtLeast(0.0)
        for (i in 1 until n) {
            val b = bars[i]
            val pc = bars[i - 1].close
            out[i] = max(b.high - b.low, max(abs(b.high - pc), abs(b.low - pc)))
        }
        return out.toList()
    }

    // ==================== RSI & ATR ====================

    fun rsiSeries(closes: List<Double>, period: Int = 14): List<Double?> {
        val n = closes.size
        if (n == 0 || period <= 0) return emptyList()
        if (n < period + 1 || hasNonFiniteClose(closes)) return List(n) { null }
        val gains = DoubleArray(n - 1)
        val losses = DoubleArray(n - 1)
        for (i in 1 until n) {
            val diff = closes[i] - closes[i - 1]
            gains[i - 1] = if (diff > 0.0) diff else 0.0
            losses[i - 1] = if (diff < 0.0) -diff else 0.0
        }
        val avgG = rmaSeries(gains.toList(), period)
        val avgL = rmaSeries(losses.toList(), period)
        val out = arrayOfNulls<Double>(n)
        for (i in period until n) {
            val g = avgG[i - 1]
            val l = avgL[i - 1]
            if (g == null || l == null) continue
            out[i] = when {
                l <= EPS && g <= EPS -> 50.0
                l <= EPS -> 100.0
                else -> 100.0 - (100.0 / (1.0 + g / l))
            }
        }
        return out.toList()
    }

    fun rsi(closes: List<Double>, period: Int = 14): IndicatorReading<Double> {
        val minBars = period + 1
        if (closes.size < minBars) {
            return IndicatorReading(null, IndicatorValidityStatus.INSUFFICIENT_BARS, minBars, closes.size)
        }
        if (hasNonFiniteClose(closes)) {
            return IndicatorReading(null, IndicatorValidityStatus.INVALID_INPUT, minBars, closes.size)
        }
        val v = rsiSeries(closes, period).lastOrNull()
        return if (v != null && v.isFinite()) {
            IndicatorReading(v, IndicatorValidityStatus.VALID, minBars, closes.size)
        } else {
            IndicatorReading(null, IndicatorValidityStatus.INVALID_INPUT, minBars, closes.size)
        }
    }

    fun atrSeries(bars: List<Candle>, period: Int = 14): List<Double?> {
        val n = bars.size
        if (n == 0 || period <= 0) return emptyList()
        if (n < period + 1 || hasInvalidCandle(bars)) return List(n) { null }
        val tr = ArrayList<Double>(n - 1)
        for (i in 1 until n) {
            val b = bars[i]
            val pc = bars[i - 1].close
            tr.add(max(b.high - b.low, max(abs(b.high - pc), abs(b.low - pc))))
        }
        val seeded = rmaSeries(tr, period)
        val out = ArrayList<Double?>(n)
        out.add(null)
        out.addAll(seeded)
        return out
    }

    fun atr(bars: List<Candle>, period: Int = 14): IndicatorReading<Double> {
        val minBars = period + 1
        if (bars.size < minBars) {
            return IndicatorReading(null, IndicatorValidityStatus.INSUFFICIENT_BARS, minBars, bars.size)
        }
        if (hasInvalidCandle(bars)) {
            return IndicatorReading(null, IndicatorValidityStatus.INVALID_INPUT, minBars, bars.size)
        }
        val v = atrSeries(bars, period).lastOrNull()
        return if (v != null && v.isFinite() && v >= 0.0) {
            IndicatorReading(v, IndicatorValidityStatus.VALID, minBars, bars.size)
        } else {
            IndicatorReading(null, IndicatorValidityStatus.INVALID_INPUT, minBars, bars.size)
        }
    }

    fun volatilityContractionRatio(
        bars: List<Candle>,
        shortPeriod: Int = 5,
        longPeriod: Int = 20
    ): IndicatorReading<Double> {
        val minBars = longPeriod + 1
        if (bars.size < minBars) {
            return IndicatorReading(null, IndicatorValidityStatus.INSUFFICIENT_BARS, minBars, bars.size)
        }
        val atrShort = atr(bars, shortPeriod).value
            ?: return IndicatorReading(null, IndicatorValidityStatus.INVALID_INPUT, minBars, bars.size)
        val atrLong = atr(bars, longPeriod).value
            ?: return IndicatorReading(null, IndicatorValidityStatus.INVALID_INPUT, minBars, bars.size)
        if (atrLong <= EPS) {
            return IndicatorReading(null, IndicatorValidityStatus.ZERO_DENOMINATOR, minBars, bars.size)
        }
        val v = clampOrNull(atrShort / atrLong, 0.0, 10.0)
        return if (v != null) IndicatorReading(v, IndicatorValidityStatus.VALID, minBars, bars.size)
        else IndicatorReading(null, IndicatorValidityStatus.INVALID_INPUT, minBars, bars.size)
    }

    // ==================== ADX / DMI ====================

    data class StrictAdxSnapshot(val adx: Double, val plusDi: Double, val minusDi: Double)

    data class StrictAdxSeries(
        val adx: List<Double?>,
        val plusDi: List<Double?>,
        val minusDi: List<Double?>
    )

    fun adxSeries(bars: List<Candle>, period: Int = 14): StrictAdxSeries {
        val n = bars.size
        if (n == 0 || period <= 0) return StrictAdxSeries(emptyList(), emptyList(), emptyList())
        if (n < period + 1 || hasInvalidCandle(bars)) {
            val empty = List<Double?>(n) { null }
            return StrictAdxSeries(empty, empty, empty)
        }
        val tr = DoubleArray(n - 1)
        val plusDm = DoubleArray(n - 1)
        val minusDm = DoubleArray(n - 1)
        for (i in 1 until n) {
            val prev = bars[i - 1]
            val cur = bars[i]
            tr[i - 1] = max(cur.high - cur.low, max(abs(cur.high - prev.close), abs(cur.low - prev.close)))
            val up = cur.high - prev.high
            val down = prev.low - cur.low
            plusDm[i - 1] = if (up > down && up > 0.0) up else 0.0
            minusDm[i - 1] = if (down > up && down > 0.0) down else 0.0
        }
        val sTr = rmaSeries(tr.toList(), period)
        val sPlus = rmaSeries(plusDm.toList(), period)
        val sMinus = rmaSeries(minusDm.toList(), period)

        val pOut = arrayOfNulls<Double>(n)
        val mOut = arrayOfNulls<Double>(n)
        val dxVals = mutableListOf<Double>()
        val dxIdxs = mutableListOf<Int>()
        for (k in (period - 1) until (n - 1)) {
            val tv = sTr[k] ?: continue
            val pv = sPlus[k] ?: continue
            val mv = sMinus[k] ?: continue
            val barIdx = k + 1
            val pDi: Double
            val mDi: Double
            val dx: Double
            if (tv <= EPS) {
                pDi = 0.0; mDi = 0.0; dx = 0.0
            } else {
                pDi = 100.0 * (pv / tv)
                mDi = 100.0 * (mv / tv)
                val denom = pDi + mDi
                dx = if (denom > EPS) 100.0 * abs(pDi - mDi) / denom else 0.0
            }
            pOut[barIdx] = pDi
            mOut[barIdx] = mDi
            dxVals.add(dx)
            dxIdxs.add(barIdx)
        }
        val adxOut = arrayOfNulls<Double>(n)
        val adxRma = rmaSeries(dxVals, period)
        for (i in adxRma.indices) {
            val v = adxRma[i]
            if (v != null && v.isFinite()) adxOut[dxIdxs[i]] = v
        }
        return StrictAdxSeries(adxOut.toList(), pOut.toList(), mOut.toList())
    }

    fun adx(bars: List<Candle>, period: Int = 14): IndicatorReading<StrictAdxSnapshot> {
        val minBars = period * 2 + 1
        if (bars.size < minBars) {
            return IndicatorReading(null, IndicatorValidityStatus.INSUFFICIENT_BARS, minBars, bars.size)
        }
        if (hasInvalidCandle(bars)) {
            return IndicatorReading(null, IndicatorValidityStatus.INVALID_INPUT, minBars, bars.size)
        }
        val s = adxSeries(bars, period)
        val adxVal = s.adx.lastOrNull()
        val pDi = s.plusDi.lastOrNull()
        val mDi = s.minusDi.lastOrNull()
        return if (adxVal != null && pDi != null && mDi != null && adxVal.isFinite()) {
            IndicatorReading(StrictAdxSnapshot(adxVal, pDi, mDi), IndicatorValidityStatus.VALID, minBars, bars.size)
        } else {
            IndicatorReading(null, IndicatorValidityStatus.INSUFFICIENT_BARS, minBars, bars.size)
        }
    }

    // ==================== MACD & PPO ====================

    data class StrictMacdSnapshot(val macd: Double, val signal: Double, val histogram: Double, val prevHistogram: Double?)

    data class StrictMacdSeries(
        val macd: List<Double?>,
        val signal: List<Double?>,
        val histogram: List<Double?>
    )

    fun macdSeries(
        closes: List<Double>,
        fast: Int = 12,
        slow: Int = 26,
        signalPeriod: Int = 9
    ): StrictMacdSeries {
        val n = closes.size
        if (n < slow || hasNonFiniteClose(closes)) {
            val empty = List<Double?>(n) { null }
            return StrictMacdSeries(empty, empty, empty)
        }
        val eFast = emaSeries(closes, fast)
        val eSlow = emaSeries(closes, slow)
        val macdLine = List(n) { i ->
            val f = eFast[i]
            val s = eSlow[i]
            if (f != null && s != null) f - s else null
        }
        val sigLine = emaSeriesNullable(macdLine, signalPeriod)
        val hist = List(n) { i ->
            val m = macdLine[i]
            val s = sigLine[i]
            if (m != null && s != null) m - s else null
        }
        return StrictMacdSeries(macdLine, sigLine, hist)
    }

    fun macd(closes: List<Double>, fast: Int = 12, slow: Int = 26, signalPeriod: Int = 9): IndicatorReading<StrictMacdSnapshot> {
        val minBars = slow + signalPeriod
        if (closes.size < minBars) {
            return IndicatorReading(null, IndicatorValidityStatus.INSUFFICIENT_BARS, minBars, closes.size)
        }
        if (hasNonFiniteClose(closes)) {
            return IndicatorReading(null, IndicatorValidityStatus.INVALID_INPUT, minBars, closes.size)
        }
        val s = macdSeries(closes, fast, slow, signalPeriod)
        val lastMacd = s.macd.lastOrNull()
        val lastSig = s.signal.lastOrNull()
        val lastHist = s.histogram.lastOrNull()
        if (lastMacd == null || lastSig == null || lastHist == null) {
            return IndicatorReading(null, IndicatorValidityStatus.INSUFFICIENT_BARS, minBars, closes.size)
        }
        val prevHist = if (s.histogram.size >= 2) s.histogram[s.histogram.size - 2] else null
        return IndicatorReading(
            StrictMacdSnapshot(lastMacd, lastSig, lastHist, prevHist),
            IndicatorValidityStatus.VALID,
            minBars,
            closes.size
        )
    }

    data class StrictPpoSnapshot(val ppoLine: Double, val signal: Double, val histogram: Double)

    fun ppo(closes: List<Double>, fast: Int = 12, slow: Int = 26, signalPeriod: Int = 9): IndicatorReading<StrictPpoSnapshot> {
        val minBars = slow + signalPeriod
        if (closes.size < minBars) {
            return IndicatorReading(null, IndicatorValidityStatus.INSUFFICIENT_BARS, minBars, closes.size)
        }
        if (hasNonFiniteClose(closes)) {
            return IndicatorReading(null, IndicatorValidityStatus.INVALID_INPUT, minBars, closes.size)
        }
        val eFast = emaSeries(closes, fast)
        val eSlow = emaSeries(closes, slow)
        val ppoValid = mutableListOf<Double>()
        for (i in closes.indices) {
            val f = eFast[i]
            val s = eSlow[i]
            if (f != null && s != null) {
                if (abs(s) <= EPS) {
                    return IndicatorReading(null, IndicatorValidityStatus.ZERO_DENOMINATOR, minBars, closes.size)
                }
                ppoValid.add(((f - s) / s) * 100.0)
            }
        }
        val sig = emaSeries(ppoValid, signalPeriod)
        val line = ppoValid.lastOrNull()
        val sLine = sig.lastOrNull()
        return if (line != null && sLine != null && line.isFinite() && sLine.isFinite()) {
            IndicatorReading(StrictPpoSnapshot(line, sLine, line - sLine), IndicatorValidityStatus.VALID, minBars, closes.size)
        } else {
            IndicatorReading(null, IndicatorValidityStatus.INSUFFICIENT_BARS, minBars, closes.size)
        }
    }

    // ==================== Bollinger, Keltner, Squeeze & Supertrend ====================

    data class StrictBollingerSeries(
        val mid: List<Double?>,
        val upper: List<Double?>,
        val lower: List<Double?>,
        val widthPct: List<Double?>
    )

    fun bollingerSeries(closes: List<Double>, period: Int = 20, mult: Double = 2.0): StrictBollingerSeries {
        val n = closes.size
        if (n < period || period <= 0 || hasNonFiniteClose(closes)) {
            val empty = List<Double?>(n) { null }
            return StrictBollingerSeries(empty, empty, empty, empty)
        }
        val mid = smaSeries(closes, period)
        val upper = arrayOfNulls<Double>(n)
        val lower = arrayOfNulls<Double>(n)
        val width = arrayOfNulls<Double>(n)
        for (i in (period - 1) until n) {
            val m = mid[i] ?: continue
            var sq = 0.0
            for (j in (i - period + 1)..i) {
                val d = closes[j] - m
                sq += d * d
            }
            val sd = sqrt(sq / period)
            val up = m + mult * sd
            val lo = m - mult * sd
            upper[i] = up
            lower[i] = lo
            width[i] = if (m > EPS) ((up - lo) / m) * 100.0 else null
        }
        return StrictBollingerSeries(mid, upper.toList(), lower.toList(), width.toList())
    }

    data class StrictKeltnerSeries(
        val mid: List<Double?>,
        val upper: List<Double?>,
        val lower: List<Double?>
    )

    fun keltnerSeries(bars: List<Candle>, period: Int = 20, mult: Double = 1.5): StrictKeltnerSeries {
        val n = bars.size
        if (n < period + 1 || period <= 0 || hasInvalidCandle(bars)) {
            val empty = List<Double?>(n) { null }
            return StrictKeltnerSeries(empty, empty, empty)
        }
        val mid = emaSeries(bars.map { it.close }, period)
        val atrVals = atrSeries(bars, period)
        val upper = List(n) { i ->
            val m = mid[i]; val a = atrVals[i]
            if (m != null && a != null) m + mult * a else null
        }
        val lower = List(n) { i ->
            val m = mid[i]; val a = atrVals[i]
            if (m != null && a != null) m - mult * a else null
        }
        return StrictKeltnerSeries(mid, upper, lower)
    }

    data class StrictSqueezePoint(
        val squeezeOn: Boolean,
        val squeezeRelease: Boolean,
        val bbToKcRatio: Double,
        val squeezeDuration: Int
    )

    fun squeezeSeries(
        bars: List<Candle>,
        period: Int = 20,
        bbMult: Double = 2.0,
        kcMult: Double = 1.5
    ): List<StrictSqueezePoint?> {
        val n = bars.size
        if (n < period + 1 || period <= 0 || hasInvalidCandle(bars)) return List(n) { null }
        val closes = bars.map { it.close }
        val bb = bollingerSeries(closes, period, bbMult)
        val kc = keltnerSeries(bars, period, kcMult)
        val out = arrayOfNulls<StrictSqueezePoint>(n)
        var prevOn = false
        var prev2On = false
        var dur = 0
        for (i in (period - 1) until n) {
            val bu = bb.upper[i]; val bl = bb.lower[i]
            val ku = kc.upper[i]; val kl = kc.lower[i]
            if (bu == null || bl == null || ku == null || kl == null) {
                prev2On = prevOn
                prevOn = false
                dur = 0
                continue
            }
            val bbSpan = (bu - bl).coerceAtLeast(0.0)
            val kcSpan = (ku - kl).coerceAtLeast(0.0)
            val ratio = if (kcSpan > EPS) bbSpan / kcSpan else 1.0
            val on = bbSpan < kcSpan
            val release = !on && (prevOn || prev2On)
            dur = if (on) dur + 1 else 0
            out[i] = StrictSqueezePoint(on, release, ratio, dur)
            prev2On = prevOn
            prevOn = on
        }
        return out.toList()
    }

    data class StrictSupertrendSeries(
        val line: List<Double?>,
        val direction: List<Int?> // +1 bull, -1 bear, null during warmup
    )

    fun supertrendSeries(bars: List<Candle>, period: Int = 10, mult: Double = 3.0): StrictSupertrendSeries {
        val n = bars.size
        if (n < period + 1 || period <= 0 || hasInvalidCandle(bars)) {
            return StrictSupertrendSeries(List(n) { null }, List(n) { null })
        }
        val atrVals = atrSeries(bars, period)
        val lineOut = arrayOfNulls<Double>(n)
        val dirOut = arrayOfNulls<Int>(n)
        var prevUp = 0.0
        var prevLo = 0.0
        var prevDir: Int? = null
        for (i in 0 until n) {
            val a = atrVals[i] ?: continue
            val b = bars[i]
            val hl2 = 0.5 * (b.high + b.low)
            val basicUp = hl2 + mult * a
            val basicLo = hl2 - mult * a
            if (prevDir == null) {
                prevUp = basicUp
                prevLo = basicLo
                prevDir = if (b.close >= hl2) 1 else -1
            } else {
                val pc = bars[i - 1].close
                prevUp = if (basicUp < prevUp || pc > prevUp) basicUp else prevUp
                prevLo = if (basicLo > prevLo || pc < prevLo) basicLo else prevLo
                prevDir = when {
                    prevDir == 1 && b.close < prevLo -> -1
                    prevDir == -1 && b.close > prevUp -> 1
                    else -> prevDir
                }
            }
            dirOut[i] = prevDir
            lineOut[i] = if (prevDir == 1) prevLo else prevUp
        }
        return StrictSupertrendSeries(lineOut.toList(), dirOut.toList())
    }

    // ==================== Oscillators (TSI, CCI, UO) ====================

    fun tsi(closes: List<Double>, longPeriod: Int = 25, shortPeriod: Int = 13): IndicatorReading<Double> {
        val minBars = longPeriod + shortPeriod
        if (closes.size < minBars) {
            return IndicatorReading(null, IndicatorValidityStatus.INSUFFICIENT_BARS, minBars, closes.size)
        }
        if (hasNonFiniteClose(closes)) {
            return IndicatorReading(null, IndicatorValidityStatus.INVALID_INPUT, minBars, closes.size)
        }
        val pc = List(closes.size - 1) { i -> closes[i + 1] - closes[i] }
        val apc = pc.map { abs(it) }
        val firstPc = emaSeries(pc, longPeriod).filterNotNull()
        val firstApc = emaSeries(apc, longPeriod).filterNotNull()
        val dPc = emaSeries(firstPc, shortPeriod).lastOrNull()
        val dApc = emaSeries(firstApc, shortPeriod).lastOrNull()
        if (dPc == null || dApc == null) {
            return IndicatorReading(null, IndicatorValidityStatus.INSUFFICIENT_BARS, minBars, closes.size)
        }
        if (dApc <= EPS) {
            return IndicatorReading(null, IndicatorValidityStatus.ZERO_DENOMINATOR, minBars, closes.size)
        }
        val v = clampOrNull(100.0 * (dPc / dApc), -100.0, 100.0)
        return if (v != null) IndicatorReading(v, IndicatorValidityStatus.VALID, minBars, closes.size)
        else IndicatorReading(null, IndicatorValidityStatus.INVALID_INPUT, minBars, closes.size)
    }

    fun cci(bars: List<Candle>, period: Int = 20): IndicatorReading<Double> {
        if (bars.size < period) {
            return IndicatorReading(null, IndicatorValidityStatus.INSUFFICIENT_BARS, period, bars.size)
        }
        if (hasInvalidCandle(bars.takeLast(period))) {
            return IndicatorReading(null, IndicatorValidityStatus.INVALID_INPUT, period, bars.size)
        }
        val slice = bars.takeLast(period)
        val tps = slice.map { (it.high + it.low + it.close) / 3.0 }
        val mean = tps.average()
        val meanDev = tps.map { abs(it - mean) }.average()
        if (meanDev <= EPS) {
            return IndicatorReading(null, IndicatorValidityStatus.ZERO_DENOMINATOR, period, bars.size)
        }
        val value = (tps.last() - mean) / (0.015 * meanDev)
        return if (value.isFinite()) IndicatorReading(value, IndicatorValidityStatus.VALID, period, bars.size)
        else IndicatorReading(null, IndicatorValidityStatus.INVALID_INPUT, period, bars.size)
    }

    fun ultimateOscillator(bars: List<Candle>, p1: Int = 7, p2: Int = 14, p3: Int = 28): IndicatorReading<Double> {
        val minBars = p3 + 1
        if (bars.size < minBars) {
            return IndicatorReading(null, IndicatorValidityStatus.INSUFFICIENT_BARS, minBars, bars.size)
        }
        if (hasInvalidCandle(bars.takeLast(minBars))) {
            return IndicatorReading(null, IndicatorValidityStatus.INVALID_INPUT, minBars, bars.size)
        }
        val n = bars.size
        val bp = DoubleArray(n)
        val tr = DoubleArray(n)
        for (i in 1 until n) {
            val pc = bars[i - 1].close
            val minLow = min(bars[i].low, pc)
            val maxHigh = max(bars[i].high, pc)
            bp[i] = bars[i].close - minLow
            tr[i] = maxHigh - minLow
        }
        fun ratio(period: Int): Double? {
            var sBp = 0.0
            var sTr = 0.0
            for (i in (n - period) until n) {
                sBp += bp[i]
                sTr += tr[i]
            }
            return if (sTr > EPS) sBp / sTr else null
        }
        val r1 = ratio(p1) ?: return IndicatorReading(null, IndicatorValidityStatus.ZERO_DENOMINATOR, minBars, bars.size)
        val r2 = ratio(p2) ?: return IndicatorReading(null, IndicatorValidityStatus.ZERO_DENOMINATOR, minBars, bars.size)
        val r3 = ratio(p3) ?: return IndicatorReading(null, IndicatorValidityStatus.ZERO_DENOMINATOR, minBars, bars.size)
        val v = clampOrNull(100.0 * (4.0 * r1 + 2.0 * r2 + r3) / 7.0, 0.0, 100.0)
        return if (v != null) IndicatorReading(v, IndicatorValidityStatus.VALID, minBars, bars.size)
        else IndicatorReading(null, IndicatorValidityStatus.INVALID_INPUT, minBars, bars.size)
    }

    // ==================== Volume, Flow, VWAP, OBV & Volume Profile ====================

    fun cmfSeries(bars: List<Candle>, period: Int = 20): List<Double?> {
        val n = bars.size
        if (n < period || period <= 0) return List(n) { null }
        val out = arrayOfNulls<Double>(n)
        for (i in (period - 1) until n) {
            var mfv = 0.0
            var volSum = 0.0
            var valid = true
            for (j in (i - period + 1)..i) {
                val b = bars[j]
                if (!b.open.isFinite() || !b.high.isFinite() || !b.low.isFinite() || !b.close.isFinite() ||
                    b.high < b.low || !b.volume.isFinite() || b.volume < 0.0
                ) {
                    valid = false
                    break
                }
                val range = b.high - b.low
                val mfm = if (range > EPS) ((b.close - b.low) - (b.high - b.close)) / range else 0.0
                mfv += mfm * b.volume
                volSum += b.volume
            }
            if (valid && volSum > EPS) {
                out[i] = clampOrNull(mfv / volSum, -1.0, 1.0)
            }
        }
        return out.toList()
    }

    fun cmf(bars: List<Candle>, period: Int = 20): IndicatorReading<Double> {
        if (bars.size < period) {
            return IndicatorReading(null, IndicatorValidityStatus.INSUFFICIENT_BARS, period, bars.size)
        }
        val slice = bars.takeLast(period)
        if (hasInvalidCandle(slice) || hasMissingOrNegativeVolume(slice)) {
            return IndicatorReading(null, IndicatorValidityStatus.INVALID_INPUT, period, bars.size, "حجم ناموجود یا نامعتبر است")
        }
        var mfvSum = 0.0
        var volSum = 0.0
        for (b in slice) {
            val range = b.high - b.low
            val mfm = if (range > EPS) ((b.close - b.low) - (b.high - b.close)) / range else 0.0
            mfvSum += mfm * b.volume
            volSum += b.volume
        }
        if (volSum <= EPS) {
            return IndicatorReading(null, IndicatorValidityStatus.ZERO_DENOMINATOR, period, bars.size, "حجم کل صفر است")
        }
        val v = clampOrNull(mfvSum / volSum, -1.0, 1.0)
        return if (v != null) IndicatorReading(v, IndicatorValidityStatus.VALID, period, bars.size)
        else IndicatorReading(null, IndicatorValidityStatus.INVALID_INPUT, period, bars.size)
    }

    fun mfi(bars: List<Candle>, period: Int = 14): IndicatorReading<Double> {
        val minBars = period + 1
        if (bars.size < minBars) {
            return IndicatorReading(null, IndicatorValidityStatus.INSUFFICIENT_BARS, minBars, bars.size)
        }
        val mfiSlice = bars.takeLast(minBars)
        if (hasInvalidCandle(mfiSlice) || hasMissingOrNegativeVolume(mfiSlice)) {
            return IndicatorReading(null, IndicatorValidityStatus.INVALID_INPUT, minBars, bars.size, "حجم ناموجود یا نامعتبر است")
        }
        var posFlow = 0.0
        var negFlow = 0.0
        for (i in (bars.size - period) until bars.size) {
            val tp = (bars[i].high + bars[i].low + bars[i].close) / 3.0
            val prevTp = (bars[i - 1].high + bars[i - 1].low + bars[i - 1].close) / 3.0
            val mf = tp * bars[i].volume
            if (tp > prevTp) posFlow += mf else if (tp < prevTp) negFlow += mf
        }
        if (posFlow <= EPS && negFlow <= EPS) {
            return IndicatorReading(null, IndicatorValidityStatus.ZERO_DENOMINATOR, minBars, bars.size, "جریان پول صفر است")
        }
        val v = if (negFlow <= EPS) 100.0 else clampOrNull(100.0 - 100.0 / (1.0 + posFlow / negFlow), 0.0, 100.0)
        return if (v != null) IndicatorReading(v, IndicatorValidityStatus.VALID, minBars, bars.size)
        else IndicatorReading(null, IndicatorValidityStatus.INVALID_INPUT, minBars, bars.size)
    }

    fun rvolSeries(bars: List<Candle>, window: Int = 20): List<Double?> {
        val n = bars.size
        if (n < window + 1 || window <= 0) return List(n) { null }
        val out = arrayOfNulls<Double>(n)
        for (i in window until n) {
            val cur = bars[i]
            if (!cur.volume.isFinite() || cur.volume <= EPS) continue
            var sum = 0.0
            var valid = true
            for (j in (i - window) until i) {
                val v = bars[j].volume
                if (!v.isFinite() || v < 0.0) { valid = false; break }
                sum += v
            }
            if (!valid) continue
            val avg = sum / window
            if (avg > EPS) {
                out[i] = clampOrNull(cur.volume / avg, 0.0, 25.0)
            }
        }
        return out.toList()
    }

    fun relativeVolume(bars: List<Candle>, window: Int = 20): IndicatorReading<Double> {
        val minBars = window + 1
        if (bars.size < minBars) {
            return IndicatorReading(null, IndicatorValidityStatus.INSUFFICIENT_BARS, minBars, bars.size)
        }
        val rvolSlice = bars.takeLast(minBars)
        if (hasInvalidCandle(rvolSlice) || hasMissingOrNegativeVolume(rvolSlice)) {
            return IndicatorReading(null, IndicatorValidityStatus.INVALID_INPUT, minBars, bars.size, "حجم ناموجود یا نامعتبر است")
        }
        val lastVol = bars.last().volume
        val prev = bars.subList(bars.size - 1 - window, bars.size - 1)
        val avg = prev.map { it.volume }.average()
        if (!avg.isFinite() || avg <= EPS) {
            return IndicatorReading(null, IndicatorValidityStatus.ZERO_DENOMINATOR, minBars, bars.size, "میانگین حجم صفر است")
        }
        if (lastVol <= EPS) {
            return IndicatorReading(null, IndicatorValidityStatus.ZERO_DENOMINATOR, minBars, bars.size, "حجم کندل فعلی صفر است")
        }
        val v = clampOrNull(lastVol / avg, 0.0, 25.0)
        return if (v != null) IndicatorReading(v, IndicatorValidityStatus.VALID, minBars, bars.size)
        else IndicatorReading(null, IndicatorValidityStatus.INVALID_INPUT, minBars, bars.size)
    }

    fun rollingVwapSeries(bars: List<Candle>, window: Int = 48): List<Double?> {
        val n = bars.size
        if (n < 2 || window <= 0) return List(n) { null }
        val out = arrayOfNulls<Double>(n)
        for (i in 1 until n) {
            val start = max(0, i - window + 1)
            var pvSum = 0.0
            var vSum = 0.0
            var valid = true
            for (j in start..i) {
                val b = bars[j]
                if (!b.open.isFinite() || !b.high.isFinite() || !b.low.isFinite() || !b.close.isFinite() ||
                    b.high < b.low || !b.volume.isFinite() || b.volume < 0.0
                ) {
                    valid = false
                    break
                }
                pvSum += ((b.high + b.low + b.close) / 3.0) * b.volume
                vSum += b.volume
            }
            if (valid && vSum > EPS) {
                val v = pvSum / vSum
                if (v.isFinite()) out[i] = v
            }
        }
        return out.toList()
    }

    fun rollingVwap(bars: List<Candle>, window: Int = 48): IndicatorReading<Double> {
        if (bars.size < 2) {
            return IndicatorReading(null, IndicatorValidityStatus.INSUFFICIENT_BARS, 2, bars.size)
        }
        val slice = bars.takeLast(min(bars.size, window))
        if (hasInvalidCandle(slice) || hasMissingOrNegativeVolume(slice)) {
            return IndicatorReading(null, IndicatorValidityStatus.INVALID_INPUT, window, bars.size, "حجم ناموجود یا نامعتبر است")
        }
        var pvSum = 0.0
        var vSum = 0.0
        for (b in slice) {
            val tp = (b.high + b.low + b.close) / 3.0
            pvSum += tp * b.volume
            vSum += b.volume
        }
        if (vSum <= EPS) {
            return IndicatorReading(null, IndicatorValidityStatus.ZERO_DENOMINATOR, 2, bars.size, "مجموع حجم صفر است")
        }
        val v = pvSum / vSum
        return if (v.isFinite()) IndicatorReading(v, IndicatorValidityStatus.VALID, min(window, bars.size), bars.size)
        else IndicatorReading(null, IndicatorValidityStatus.INVALID_INPUT, window, bars.size)
    }

    /**
     * Exact UTC daily-session-reset VWAP series (resets cumulative PV & V at 00:00 UTC day boundaries).
     * Returns null for any bar whose cumulative session volume is zero/missing/non-finite or on invalid OHLCV.
     */
    fun sessionVwapUtcSeries(bars: List<Candle>): List<Double?> {
        val n = bars.size
        if (n == 0) return emptyList()
        val out = arrayOfNulls<Double>(n)
        var currentDay = Long.MIN_VALUE
        var pvSum = 0.0
        var vSum = 0.0
        var sessionBroken = false
        for (i in 0 until n) {
            val b = bars[i]
            val day = Math.floorDiv(b.timeSec, 86_400L)
            if (day != currentDay) {
                currentDay = day
                pvSum = 0.0
                vSum = 0.0
                sessionBroken = false
            }
            val barValid = b.open.isFinite() && b.high.isFinite() && b.low.isFinite() && b.close.isFinite() &&
                b.open > 0.0 && b.high > 0.0 && b.low > 0.0 && b.close > 0.0 && b.high >= b.low &&
                b.volume.isFinite() && b.volume >= 0.0
            if (!barValid || sessionBroken) {
                sessionBroken = true
                out[i] = null
                continue
            }
            val tp = (b.high + b.low + b.close) / 3.0
            pvSum += tp * b.volume
            vSum += b.volume
            out[i] = if (vSum > EPS && (pvSum / vSum).isFinite()) pvSum / vSum else null
        }
        return out.toList()
    }

    fun sessionVwapUtc(bars: List<Candle>): IndicatorReading<Double> {
        if (bars.isEmpty()) {
            return IndicatorReading(null, IndicatorValidityStatus.INSUFFICIENT_BARS, 1, 0)
        }
        val lastDay = Math.floorDiv(bars.last().timeSec, 86_400L)
        val sessionBars = bars.takeLastWhile { Math.floorDiv(it.timeSec, 86_400L) == lastDay }
        if (hasInvalidCandle(sessionBars) || hasMissingOrNegativeVolume(sessionBars)) {
            return IndicatorReading(null, IndicatorValidityStatus.INVALID_INPUT, 1, bars.size, "داده یا حجم نامعتبر در سشن UTC")
        }
        val v = sessionVwapUtcSeries(bars).lastOrNull()
        return if (v != null && v.isFinite()) {
            IndicatorReading(v, IndicatorValidityStatus.VALID, 1, bars.size)
        } else {
            IndicatorReading(null, IndicatorValidityStatus.ZERO_DENOMINATOR, 1, bars.size, "مجموع حجم سشن UTC صفر است")
        }
    }

    fun obvSeries(bars: List<Candle>): List<Double?> {
        val n = bars.size
        if (n == 0) return emptyList()
        val out = arrayOfNulls<Double>(n)
        if (!bars[0].volume.isFinite() || bars[0].volume < 0.0 || !bars[0].close.isFinite()) {
            return out.toList()
        }
        var cur = 0.0
        out[0] = cur
        for (i in 1 until n) {
            val vol = bars[i].volume
            if (!vol.isFinite() || vol < 0.0 || !bars[i].close.isFinite()) {
                return out.toList()
            }
            cur = when {
                bars[i].close > bars[i - 1].close -> cur + vol
                bars[i].close < bars[i - 1].close -> cur - vol
                else -> cur
            }
            out[i] = cur
        }
        return out.toList()
    }

    data class StrictVolumeProfile(val poc: Double, val vah: Double, val valPrice: Double)

    fun volumeProfile(
        bars: List<Candle>,
        lookback: Int = 96,
        bins: Int = 24
    ): IndicatorReading<StrictVolumeProfile> {
        if (bars.isEmpty() || bins <= 0) {
            return IndicatorReading(null, IndicatorValidityStatus.INSUFFICIENT_BARS, 2, bars.size)
        }
        val slice = bars.takeLast(min(bars.size, lookback))
        if (hasInvalidCandle(slice) || hasMissingOrNegativeVolume(slice)) {
            return IndicatorReading(null, IndicatorValidityStatus.INVALID_INPUT, 2, bars.size, "داده یا حجم نامعتبر")
        }
        val minP = slice.minOf { it.low }
        val maxP = slice.maxOf { it.high }
        if (maxP - minP <= EPS) {
            return IndicatorReading(StrictVolumeProfile(minP, maxP, minP), IndicatorValidityStatus.VALID, 2, bars.size)
        }
        val step = (maxP - minP) / bins
        val hist = DoubleArray(bins)
        var totalVol = 0.0
        for (b in slice) {
            if (b.volume <= 0.0) continue
            val tp = (b.high + b.low + b.close) / 3.0
            val idx = ((tp - minP) / step).toInt().coerceIn(0, bins - 1)
            hist[idx] += b.volume
            totalVol += b.volume
        }
        if (totalVol <= EPS) {
            return IndicatorReading(null, IndicatorValidityStatus.ZERO_DENOMINATOR, 2, bars.size, "حجم کل صفر است")
        }
        var pocIdx = 0
        for (i in 1 until bins) {
            if (hist[i] > hist[pocIdx]) pocIdx = i
        }
        var cum = hist[pocIdx]
        var loIdx = pocIdx
        var hiIdx = pocIdx
        val target = totalVol * 0.70
        while (cum < target && (loIdx > 0 || hiIdx < bins - 1)) {
            val leftVol = if (loIdx > 0) hist[loIdx - 1] else -1.0
            val rightVol = if (hiIdx < bins - 1) hist[hiIdx + 1] else -1.0
            if (rightVol >= leftVol && hiIdx < bins - 1) {
                hiIdx++
                cum += hist[hiIdx]
            } else if (loIdx > 0) {
                loIdx--
                cum += hist[loIdx]
            } else break
        }
        val poc = minP + (pocIdx + 0.5) * step
        val vah = minP + (hiIdx + 1.0) * step
        val valPrice = minP + loIdx * step
        return IndicatorReading(StrictVolumeProfile(poc, vah, valPrice), IndicatorValidityStatus.VALID, 2, bars.size)
    }

    // ==================== Non-Repainting Pivots & Regime Filters ====================

    data class StrictPivotPoint(val index: Int, val price: Double, val isHigh: Boolean)

    /**
     * Strictly non-repainting confirmed pivots (pivot at index `i` is confirmed only after `right` closed bars).
     */
    fun confirmedPivots(bars: List<Candle>, left: Int = 3, right: Int = 3): List<StrictPivotPoint> {
        val n = bars.size
        if (left <= 0 || right <= 0 || n < left + right + 1) return emptyList()
        if (hasInvalidCandle(bars)) return emptyList()
        val result = mutableListOf<StrictPivotPoint>()
        for (i in left until (n - right)) {
            val h = bars[i].high
            val l = bars[i].low
            var isPivotHigh = true
            var isPivotLow = true
            for (j in (i - left)..(i + right)) {
                if (j == i) continue
                if (bars[j].high >= h) isPivotHigh = false
                if (bars[j].low <= l) isPivotLow = false
            }
            if (isPivotHigh) result.add(StrictPivotPoint(i, h, true))
            if (isPivotLow) result.add(StrictPivotPoint(i, l, false))
        }
        return result
    }

    fun efficiencyRatio(closes: List<Double>, period: Int = 14): IndicatorReading<Double> {
        val minBars = period + 1
        if (closes.size < minBars) {
            return IndicatorReading(null, IndicatorValidityStatus.INSUFFICIENT_BARS, minBars, closes.size)
        }
        if (hasNonFiniteClose(closes.takeLast(minBars))) {
            return IndicatorReading(null, IndicatorValidityStatus.INVALID_INPUT, minBars, closes.size)
        }
        val n = closes.size
        val net = abs(closes[n - 1] - closes[n - 1 - period])
        var path = 0.0
        for (i in (n - period) until n) path += abs(closes[i] - closes[i - 1])
        if (path <= EPS) {
            return IndicatorReading(null, IndicatorValidityStatus.ZERO_DENOMINATOR, minBars, closes.size)
        }
        val v = clampOrNull(net / path, 0.0, 1.0)
        return if (v != null) IndicatorReading(v, IndicatorValidityStatus.VALID, minBars, closes.size)
        else IndicatorReading(null, IndicatorValidityStatus.INVALID_INPUT, minBars, closes.size)
    }

    fun choppinessIndex(bars: List<Candle>, period: Int = 14): IndicatorReading<Double> {
        val minBars = period + 1
        if (bars.size < minBars) {
            return IndicatorReading(null, IndicatorValidityStatus.INSUFFICIENT_BARS, minBars, bars.size)
        }
        if (hasInvalidCandle(bars.takeLast(minBars))) {
            return IndicatorReading(null, IndicatorValidityStatus.INVALID_INPUT, minBars, bars.size)
        }
        val n = bars.size
        var sumTr = 0.0
        var maxHi = Double.NEGATIVE_INFINITY
        var minLo = Double.POSITIVE_INFINITY
        for (i in (n - period) until n) {
            val b = bars[i]
            val pc = bars[i - 1].close
            sumTr += max(b.high - b.low, max(abs(b.high - pc), abs(b.low - pc)))
            if (b.high > maxHi) maxHi = b.high
            if (b.low < minLo) minLo = b.low
        }
        val span = maxHi - minLo
        if (span <= EPS || sumTr <= 0.0) {
            return IndicatorReading(null, IndicatorValidityStatus.ZERO_DENOMINATOR, minBars, bars.size)
        }
        val ratio = (sumTr / span).coerceAtLeast(1.0)
        val raw = 100.0 * log10(ratio) / log10(period.toDouble())
        val v = clampOrNull(raw, 0.0, 100.0)
        return if (v != null) IndicatorReading(v, IndicatorValidityStatus.VALID, minBars, bars.size)
        else IndicatorReading(null, IndicatorValidityStatus.INVALID_INPUT, minBars, bars.size)
    }
}

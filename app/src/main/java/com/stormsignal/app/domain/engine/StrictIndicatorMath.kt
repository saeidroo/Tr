package com.stormsignal.app.domain.engine

import com.stormsignal.app.domain.model.Candle
import com.stormsignal.app.domain.model.IndicatorReading
import com.stormsignal.app.domain.model.IndicatorValidityStatus
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Strict, validity-aware technical indicator library with ZERO fabricated defaults.
 *
 * Rules enforced:
 * - Never substitutes RSI=50, CMF=0, RVOL=1.0, TSI=0, MFI=50, ER=0.5, or CHOP=50 on short/invalid series.
 * - Never shortens EMA50 or EMA200 windows.
 * - Always checks finite values (rejects NaN / Infinity explicitly).
 * - Always uses SMA-seeded EMA and Wilder RMA smoothing.
 */
object StrictIndicatorMath {

    fun clampOrNull(v: Double?, lo: Double, hi: Double): Double? {
        if (v == null || !v.isFinite()) return null
        return max(lo, min(hi, v))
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
                l <= 1e-12 && g <= 1e-12 -> 50.0
                l <= 1e-12 -> 100.0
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

    fun atr(bars: List<Candle>, period: Int = 14): IndicatorReading<Double> {
        val minBars = period + 1
        if (bars.size < minBars) {
            return IndicatorReading(null, IndicatorValidityStatus.INSUFFICIENT_BARS, minBars, bars.size)
        }
        if (hasInvalidCandle(bars)) {
            return IndicatorReading(null, IndicatorValidityStatus.INVALID_INPUT, minBars, bars.size)
        }
        val tr = IndicatorMath.trueRange(bars)
        val v = rmaSeries(tr.drop(1), period).lastOrNull()
        return if (v != null && v.isFinite() && v >= 0.0) {
            IndicatorReading(v, IndicatorValidityStatus.VALID, minBars, bars.size)
        } else {
            IndicatorReading(null, IndicatorValidityStatus.INVALID_INPUT, minBars, bars.size)
        }
    }

    data class StrictAdxSnapshot(val adx: Double, val plusDi: Double, val minusDi: Double)

    fun adx(bars: List<Candle>, period: Int = 14): IndicatorReading<StrictAdxSnapshot> {
        val minBars = period * 2 + 1
        if (bars.size < minBars) {
            return IndicatorReading(null, IndicatorValidityStatus.INSUFFICIENT_BARS, minBars, bars.size)
        }
        if (hasInvalidCandle(bars)) {
            return IndicatorReading(null, IndicatorValidityStatus.INVALID_INPUT, minBars, bars.size)
        }
        val n = bars.size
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
        val dxList = mutableListOf<Double>()
        var lastPdi = 0.0
        var lastMdi = 0.0
        for (i in (period - 1) until (n - 1)) {
            val trV = sTr[i] ?: continue
            val pV = sPlus[i] ?: continue
            val mV = sMinus[i] ?: continue
            if (trV <= 1e-12) {
                dxList.add(0.0)
                lastPdi = 0.0
                lastMdi = 0.0
            } else {
                lastPdi = 100.0 * (pV / trV)
                lastMdi = 100.0 * (mV / trV)
                val denom = lastPdi + lastMdi
                dxList.add(if (denom > 1e-12) 100.0 * abs(lastPdi - lastMdi) / denom else 0.0)
            }
        }
        val adxVal = rmaSeries(dxList, period).lastOrNull()
        return if (adxVal != null && adxVal.isFinite()) {
            IndicatorReading(StrictAdxSnapshot(adxVal, lastPdi, lastMdi), IndicatorValidityStatus.VALID, minBars, bars.size)
        } else {
            IndicatorReading(null, IndicatorValidityStatus.INSUFFICIENT_BARS, minBars, bars.size)
        }
    }

    data class StrictMacdSnapshot(val macd: Double, val signal: Double, val histogram: Double, val prevHistogram: Double?)

    fun macd(closes: List<Double>, fast: Int = 12, slow: Int = 26, signalPeriod: Int = 9): IndicatorReading<StrictMacdSnapshot> {
        val minBars = slow + signalPeriod
        if (closes.size < minBars) {
            return IndicatorReading(null, IndicatorValidityStatus.INSUFFICIENT_BARS, minBars, closes.size)
        }
        if (hasNonFiniteClose(closes)) {
            return IndicatorReading(null, IndicatorValidityStatus.INVALID_INPUT, minBars, closes.size)
        }
        val eFast = emaSeries(closes, fast)
        val eSlow = emaSeries(closes, slow)
        val macdValid = mutableListOf<Double>()
        for (i in closes.indices) {
            val f = eFast[i]
            val s = eSlow[i]
            if (f != null && s != null) macdValid.add(f - s)
        }
        val sig = emaSeries(macdValid, signalPeriod)
        val lastMacd = macdValid.lastOrNull()
        val lastSig = sig.lastOrNull()
        if (lastMacd == null || lastSig == null) {
            return IndicatorReading(null, IndicatorValidityStatus.INSUFFICIENT_BARS, minBars, closes.size)
        }
        val prevHist = if (sig.size >= 2 && sig[sig.size - 2] != null) {
            macdValid[macdValid.size - 2] - sig[sig.size - 2]!!
        } else null
        return IndicatorReading(
            StrictMacdSnapshot(lastMacd, lastSig, lastMacd - lastSig, prevHist),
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
                if (abs(s) <= 1e-12) {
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
        if (dApc <= 1e-12) {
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
        if (meanDev <= 1e-12) {
            return IndicatorReading(null, IndicatorValidityStatus.ZERO_DENOMINATOR, period, bars.size)
        }
        val value = (tps.last() - mean) / (0.015 * meanDev)
        return if (value.isFinite()) IndicatorReading(value, IndicatorValidityStatus.VALID, period, bars.size)
        else IndicatorReading(null, IndicatorValidityStatus.INVALID_INPUT, period, bars.size)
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
            val mfm = if (range > 1e-12) ((b.close - b.low) - (b.high - b.close)) / range else 0.0
            mfvSum += mfm * b.volume
            volSum += b.volume
        }
        if (volSum <= 1e-12) {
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
        if (posFlow <= 1e-12 && negFlow <= 1e-12) {
            return IndicatorReading(null, IndicatorValidityStatus.ZERO_DENOMINATOR, minBars, bars.size, "جریان پول صفر است")
        }
        val v = if (negFlow <= 1e-12) 100.0 else clampOrNull(100.0 - 100.0 / (1.0 + posFlow / negFlow), 0.0, 100.0)
        return if (v != null) IndicatorReading(v, IndicatorValidityStatus.VALID, minBars, bars.size)
        else IndicatorReading(null, IndicatorValidityStatus.INVALID_INPUT, minBars, bars.size)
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
        if (!avg.isFinite() || avg <= 1e-12) {
            return IndicatorReading(null, IndicatorValidityStatus.ZERO_DENOMINATOR, minBars, bars.size, "میانگین حجم صفر است")
        }
        if (lastVol <= 1e-12) {
            return IndicatorReading(null, IndicatorValidityStatus.ZERO_DENOMINATOR, minBars, bars.size, "حجم کندل فعلی صفر است")
        }
        val v = clampOrNull(lastVol / avg, 0.0, 25.0)
        return if (v != null) IndicatorReading(v, IndicatorValidityStatus.VALID, minBars, bars.size)
        else IndicatorReading(null, IndicatorValidityStatus.INVALID_INPUT, minBars, bars.size)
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
        if (vSum <= 1e-12) {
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
            out[i] = if (vSum > 1e-12 && (pvSum / vSum).isFinite()) pvSum / vSum else null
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
            return if (sTr > 1e-12) sBp / sTr else null
        }
        val r1 = ratio(p1) ?: return IndicatorReading(null, IndicatorValidityStatus.ZERO_DENOMINATOR, minBars, bars.size)
        val r2 = ratio(p2) ?: return IndicatorReading(null, IndicatorValidityStatus.ZERO_DENOMINATOR, minBars, bars.size)
        val r3 = ratio(p3) ?: return IndicatorReading(null, IndicatorValidityStatus.ZERO_DENOMINATOR, minBars, bars.size)
        val v = clampOrNull(100.0 * (4.0 * r1 + 2.0 * r2 + r3) / 7.0, 0.0, 100.0)
        return if (v != null) IndicatorReading(v, IndicatorValidityStatus.VALID, minBars, bars.size)
        else IndicatorReading(null, IndicatorValidityStatus.INVALID_INPUT, minBars, bars.size)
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
        if (path <= 1e-12) {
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
        if (span <= 1e-12 || sumTr <= 0.0) {
            return IndicatorReading(null, IndicatorValidityStatus.ZERO_DENOMINATOR, minBars, bars.size)
        }
        val ratio = (sumTr / span).coerceAtLeast(1.0)
        val raw = 100.0 * log10(ratio) / log10(period.toDouble())
        val v = clampOrNull(raw, 0.0, 100.0)
        return if (v != null) IndicatorReading(v, IndicatorValidityStatus.VALID, minBars, bars.size)
        else IndicatorReading(null, IndicatorValidityStatus.INVALID_INPUT, minBars, bars.size)
    }
}

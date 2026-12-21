package com.stormsignal.app.domain.engine

import com.stormsignal.app.domain.model.Candle
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Legacy indicator math kept ONLY for backwards compatibility with older models
 * (e.g., HistoricalBrainEngine / RadarLearningEngine / charting series).
 *
 * WARNING: Several helpers here (rsi, tsi, ultimateOscillator, cmf, mfi, relativeVolume,
 * efficiencyRatio, choppinessIndex, clamp) return neutral fallback values on short/invalid
 * history or NaN inputs. All strict signal/technical brain calculations MUST use
 * [StrictIndicatorMath] instead.
 */
object IndicatorMath {

    /**
     * Legacy clamp that converts non-finite inputs to midpoint.
     * Prefer [StrictIndicatorMath.clampOrNull] in all signal/technical paths.
     */
    fun clamp(v: Double, lo: Double, hi: Double): Double {
        if (!v.isFinite()) return (lo + hi) * 0.5
        return max(lo, min(hi, v))
    }

    fun sma(values: List<Double>, period: Int): List<Double> {
        val n = values.size
        if (n == 0 || period <= 0) return emptyList()
        val out = DoubleArray(n)
        var sum = 0.0
        for (i in 0 until n) {
            sum += values[i]
            if (i >= period) sum -= values[i - period]
            val denom = min(i + 1, period)
            out[i] = sum / denom
        }
        return out.toList()
    }

    /**
     * Standard SMA-seeded EMA so EMA50/EMA200 are accurate on 200-300 bar feeds.
     */
    fun ema(values: List<Double>, period: Int): List<Double> {
        val n = values.size
        if (n == 0) return emptyList()
        val p = period.coerceAtLeast(1)
        val out = DoubleArray(n)
        if (n <= p) {
            var sum = 0.0
            for (i in 0 until n) {
                sum += values[i]
                out[i] = sum / (i + 1)
            }
            return out.toList()
        }
        var seed = 0.0
        for (i in 0 until p) {
            seed += values[i]
            out[i] = seed / (i + 1)
        }
        val k = 2.0 / (p + 1.0)
        var prev = seed / p
        out[p - 1] = prev
        for (i in p until n) {
            prev = values[i] * k + prev * (1.0 - k)
            out[i] = prev
        }
        return out.toList()
    }

    /**
     * Wilder's Running Moving Average (RMA / SMMA): alpha = 1 / period, SMA-seeded.
     */
    fun rma(values: List<Double>, period: Int): List<Double> {
        val n = values.size
        if (n == 0) return emptyList()
        val p = period.coerceAtLeast(1)
        val out = DoubleArray(n)
        if (n <= p) {
            var sum = 0.0
            for (i in 0 until n) {
                sum += values[i]
                out[i] = sum / (i + 1)
            }
            return out.toList()
        }
        var sum = 0.0
        for (i in 0 until p) {
            sum += values[i]
            out[i] = sum / (i + 1)
        }
        var prev = sum / p
        out[p - 1] = prev
        for (i in p until n) {
            prev = (prev * (p - 1) + values[i]) / p
            out[i] = prev
        }
        return out.toList()
    }

    fun rsi(closes: List<Double>, period: Int = 14): List<Double> {
        val n = closes.size
        if (n == 0) return emptyList()
        if (n == 1) return listOf(50.0)
        val gains = List(n - 1) { i ->
            val diff = closes[i + 1] - closes[i]
            if (diff > 0.0) diff else 0.0
        }
        val losses = List(n - 1) { i ->
            val diff = closes[i + 1] - closes[i]
            if (diff < 0.0) -diff else 0.0
        }
        val avgG = rma(gains, period)
        val avgL = rma(losses, period)
        return List(n) { i ->
            if (i < period) 50.0
            else {
                val g = avgG[i - 1]
                val l = avgL[i - 1]
                if (l <= 1e-12 && g <= 1e-12) 50.0
                else if (l <= 1e-12) 100.0
                else 100.0 - (100.0 / (1.0 + g / l))
            }
        }
    }

    fun trueRange(bars: List<Candle>): List<Double> {
        if (bars.isEmpty()) return emptyList()
        return List(bars.size) { i ->
            val b = bars[i]
            if (i == 0) (b.high - b.low).coerceAtLeast(0.0)
            else {
                val pc = bars[i - 1].close
                max(b.high - b.low, max(abs(b.high - pc), abs(b.low - pc)))
            }
        }
    }

    fun atr(bars: List<Candle>, period: Int = 14): List<Double> {
        if (bars.isEmpty()) return emptyList()
        if (bars.size == 1) return listOf((bars[0].high - bars[0].low).coerceAtLeast(0.0))
        val tr = trueRange(bars)
        val seeded = rma(tr.drop(1), period)
        return List(bars.size) { i -> if (i == 0) tr[0] else seeded[i - 1] }
    }

    data class AdxResult(
        val adx: List<Double>,
        val plusDi: List<Double>,
        val minusDi: List<Double>
    )

    /**
     * True Wilder-smoothed ADX / +DI / -DI seeded from bar 1 diffs (matches TA-Lib / TradingView).
     */
    fun adx(bars: List<Candle>, period: Int = 14): AdxResult {
        val n = bars.size
        if (n == 0) return AdxResult(emptyList(), emptyList(), emptyList())
        if (n == 1) return AdxResult(listOf(0.0), listOf(0.0), listOf(0.0))
        val tr = trueRange(bars).drop(1)
        val plusDm = List(n - 1) { i ->
            val upMove = bars[i + 1].high - bars[i].high
            val downMove = bars[i].low - bars[i + 1].low
            if (upMove > downMove && upMove > 0.0) upMove else 0.0
        }
        val minusDm = List(n - 1) { i ->
            val upMove = bars[i + 1].high - bars[i].high
            val downMove = bars[i].low - bars[i + 1].low
            if (downMove > upMove && downMove > 0.0) downMove else 0.0
        }
        val smoothTr = rma(tr, period)
        val smoothPlus = rma(plusDm, period)
        val smoothMinus = rma(minusDm, period)

        val pDi = DoubleArray(n)
        val mDi = DoubleArray(n)
        val dxValid = mutableListOf<Double>()
        for (i in 0 until (n - 1)) {
            val trVal = smoothTr[i]
            val p = if (trVal > 1e-12) 100.0 * (smoothPlus[i] / trVal) else 0.0
            val m = if (trVal > 1e-12) 100.0 * (smoothMinus[i] / trVal) else 0.0
            pDi[i + 1] = p
            mDi[i + 1] = m
            if (i >= period - 1) {
                val denom = p + m
                dxValid.add(if (denom > 1e-12) 100.0 * abs(p - m) / denom else 0.0)
            }
        }
        val adxValid = if (dxValid.isNotEmpty()) rma(dxValid, period) else emptyList()
        val adxSeries = List(n) { i ->
            val dxIdx = i - period
            if (dxIdx in adxValid.indices) adxValid[dxIdx] else 0.0
        }
        return AdxResult(adxSeries, pDi.toList(), mDi.toList())
    }

    data class MacdResult(
        val macd: List<Double>,
        val signal: List<Double>,
        val histogram: List<Double>
    )

    fun macd(closes: List<Double>, fast: Int = 12, slow: Int = 26, sig: Int = 9): MacdResult {
        if (closes.isEmpty()) return MacdResult(emptyList(), emptyList(), emptyList())
        val eFast = ema(closes, fast)
        val eSlow = ema(closes, slow)
        val macdLine = List(closes.size) { i -> eFast[i] - eSlow[i] }
        val sigLine = ema(macdLine, sig)
        val hist = List(closes.size) { i -> macdLine[i] - sigLine[i] }
        return MacdResult(macdLine, sigLine, hist)
    }

    data class BollingerResult(
        val mid: List<Double>,
        val upper: List<Double>,
        val lower: List<Double>,
        val widthPct: List<Double>
    )

    fun bollinger(closes: List<Double>, period: Int = 20, mult: Double = 2.0): BollingerResult {
        val n = closes.size
        if (n == 0) return BollingerResult(emptyList(), emptyList(), emptyList(), emptyList())
        val mid = sma(closes, period)
        val upper = DoubleArray(n)
        val lower = DoubleArray(n)
        val width = DoubleArray(n)
        for (i in 0 until n) {
            val start = max(0, i - period + 1)
            val count = i - start + 1
            val mean = mid[i]
            var sq = 0.0
            for (j in start..i) {
                val d = closes[j] - mean
                sq += d * d
            }
            val sd = sqrt(sq / count)
            upper[i] = mean + mult * sd
            lower[i] = mean - mult * sd
            width[i] = if (mean > 1e-12) ((upper[i] - lower[i]) / mean) * 100.0 else 0.0
        }
        return BollingerResult(mid, upper.toList(), lower.toList(), width.toList())
    }

    data class KeltnerResult(
        val mid: List<Double>,
        val upper: List<Double>,
        val lower: List<Double>
    )

    fun keltner(bars: List<Candle>, period: Int = 20, mult: Double = 1.5): KeltnerResult {
        if (bars.isEmpty()) return KeltnerResult(emptyList(), emptyList(), emptyList())
        val mid = ema(bars.map { it.close }, period)
        val atrVals = atr(bars, period)
        val upper = List(bars.size) { i -> mid[i] + mult * atrVals[i] }
        val lower = List(bars.size) { i -> mid[i] - mult * atrVals[i] }
        return KeltnerResult(mid, upper, lower)
    }

    data class SupertrendResult(
        val line: List<Double>,
        val direction: List<Int> // +1 bull, -1 bear
    )

    /**
     * Genuine ATR Supertrend with trailing upper/lower bands.
     */
    fun supertrend(bars: List<Candle>, period: Int = 10, mult: Double = 3.0): SupertrendResult {
        val n = bars.size
        if (n == 0) return SupertrendResult(emptyList(), emptyList())
        val atrVals = atr(bars, period)
        val finalUpper = DoubleArray(n)
        val finalLower = DoubleArray(n)
        val dir = IntArray(n)
        val stLine = DoubleArray(n)

        for (i in 0 until n) {
            val hl2 = (bars[i].high + bars[i].low) * 0.5
            val basicUpper = hl2 + mult * atrVals[i]
            val basicLower = hl2 - mult * atrVals[i]

            if (i == 0) {
                finalUpper[i] = basicUpper
                finalLower[i] = basicLower
                dir[i] = 1
                stLine[i] = finalLower[i]
            } else {
                val prevClose = bars[i - 1].close
                finalUpper[i] = if (basicUpper < finalUpper[i - 1] || prevClose > finalUpper[i - 1]) basicUpper else finalUpper[i - 1]
                finalLower[i] = if (basicLower > finalLower[i - 1] || prevClose < finalLower[i - 1]) basicLower else finalLower[i - 1]

                dir[i] = when {
                    dir[i - 1] == 1 && bars[i].close < finalLower[i - 1] -> -1
                    dir[i - 1] == -1 && bars[i].close > finalUpper[i - 1] -> 1
                    else -> dir[i - 1]
                }
                stLine[i] = if (dir[i] == 1) finalLower[i] else finalUpper[i]
            }
        }
        return SupertrendResult(stLine.toList(), dir.toList())
    }

    /**
     * True Strength Index (TSI 25, 13): -100..+100.
     */
    fun tsi(closes: List<Double>, longPeriod: Int = 25, shortPeriod: Int = 13): Double {
        if (closes.size < longPeriod + 5) return 0.0
        val pc = List(closes.size) { i -> if (i == 0) 0.0 else closes[i] - closes[i - 1] }
        val apc = pc.map { abs(it) }
        val doublePc = ema(ema(pc, longPeriod), shortPeriod).last()
        val doubleApc = ema(ema(apc, longPeriod), shortPeriod).last()
        return if (doubleApc > 1e-12) clamp(100.0 * (doublePc / doubleApc), -100.0, 100.0) else 0.0
    }

    /**
     * True Ultimate Oscillator (7, 14, 28): 0..100.
     */
    fun ultimateOscillator(bars: List<Candle>, p1: Int = 7, p2: Int = 14, p3: Int = 28): Double {
        if (bars.size < p3 + 2) return 50.0
        val n = bars.size
        val bp = DoubleArray(n)
        val tr = DoubleArray(n)
        for (i in 1 until n) {
            val prevClose = bars[i - 1].close
            val minLow = min(bars[i].low, prevClose)
            val maxHigh = max(bars[i].high, prevClose)
            bp[i] = bars[i].close - minLow
            tr[i] = (maxHigh - minLow).coerceAtLeast(1e-12)
        }
        fun ratio(period: Int): Double {
            var sBp = 0.0
            var sTr = 0.0
            for (i in (n - period) until n) {
                sBp += bp[i]
                sTr += tr[i]
            }
            return if (sTr > 1e-12) sBp / sTr else 0.5
        }
        return clamp(100.0 * (4.0 * ratio(p1) + 2.0 * ratio(p2) + ratio(p3)) / 7.0, 0.0, 100.0)
    }

    fun rollingVwap(bars: List<Candle>, window: Int = 48): List<Double> {
        val n = bars.size
        if (n == 0) return emptyList()
        val out = DoubleArray(n)
        var pvSum = 0.0
        var vSum = 0.0
        for (i in 0 until n) {
            val tp = (bars[i].high + bars[i].low + bars[i].close) / 3.0
            val v = bars[i].volume.coerceAtLeast(0.0)
            pvSum += tp * v
            vSum += v
            if (i >= window) {
                val old = bars[i - window]
                val oldTp = (old.high + old.low + old.close) / 3.0
                val oldV = old.volume.coerceAtLeast(0.0)
                pvSum -= oldTp * oldV
                vSum -= oldV
            }
            out[i] = if (vSum > 1e-12) pvSum / vSum else Double.NaN
        }
        return out.toList()
    }

    fun cmf(bars: List<Candle>, period: Int = 20): Double {
        if (bars.size < period) return 0.0
        val slice = bars.takeLast(period)
        var mfvSum = 0.0
        var volSum = 0.0
        for (b in slice) {
            val range = b.high - b.low
            val mfm = if (range > 1e-12) ((b.close - b.low) - (b.high - b.close)) / range else 0.0
            mfvSum += mfm * b.volume
            volSum += b.volume
        }
        return if (volSum > 1e-12) clamp(mfvSum / volSum, -1.0, 1.0) else 0.0
    }

    fun mfi(bars: List<Candle>, period: Int = 14): Double {
        if (bars.size < period + 1) return 50.0
        val start = bars.size - period
        var posFlow = 0.0
        var negFlow = 0.0
        for (i in start until bars.size) {
            val tp = (bars[i].high + bars[i].low + bars[i].close) / 3.0
            val prevTp = (bars[i - 1].high + bars[i - 1].low + bars[i - 1].close) / 3.0
            val mf = tp * bars[i].volume
            if (tp > prevTp) posFlow += mf else if (tp < prevTp) negFlow += mf
        }
        if (negFlow <= 1e-12 && posFlow <= 1e-12) return 50.0
        if (negFlow <= 1e-12) return 100.0
        return clamp(100.0 - 100.0 / (1.0 + posFlow / negFlow), 0.0, 100.0)
    }

    fun obv(bars: List<Candle>): List<Double> {
        if (bars.isEmpty()) return emptyList()
        val out = DoubleArray(bars.size)
        var broken = !bars[0].volume.isFinite() || bars[0].volume < 0.0
        if (broken) out[0] = Double.NaN
        for (i in 1 until bars.size) {
            val vol = bars[i].volume
            if (broken || !vol.isFinite() || vol < 0.0) {
                broken = true
                out[i] = Double.NaN
                continue
            }
            out[i] = when {
                bars[i].close > bars[i - 1].close -> out[i - 1] + vol
                bars[i].close < bars[i - 1].close -> out[i - 1] - vol
                else -> out[i - 1]
            }
        }
        return out.toList()
    }

    data class VolumeProfile(val poc: Double, val vah: Double, val valPrice: Double)

    fun volumeProfile(bars: List<Candle>, lookback: Int = 96, bins: Int = 24): VolumeProfile {
        val slice = bars.takeLast(min(bars.size, lookback))
        if (slice.isEmpty()) return VolumeProfile(0.0, 0.0, 0.0)
        if (slice.any { !it.volume.isFinite() || it.volume < 0.0 }) {
            return VolumeProfile(Double.NaN, Double.NaN, Double.NaN)
        }
        val minP = slice.minOf { it.low }
        val maxP = slice.maxOf { it.high }
        if (maxP - minP <= 1e-12) return VolumeProfile(minP, maxP, minP)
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
        if (totalVol <= 1e-12) {
            return VolumeProfile(Double.NaN, Double.NaN, Double.NaN)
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
        return VolumeProfile(poc, vah, valPrice)
    }

    data class PivotPoint(val index: Int, val price: Double, val isHigh: Boolean)

    /**
     * Strictly non-repainting confirmed pivots (pivot at index i is confirmed only after right bars close).
     */
    fun confirmedPivots(bars: List<Candle>, left: Int = 3, right: Int = 3): List<PivotPoint> {
        val n = bars.size
        if (n < left + right + 1) return emptyList()
        val result = mutableListOf<PivotPoint>()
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
            if (isPivotHigh) result.add(PivotPoint(i, h, true))
            if (isPivotLow) result.add(PivotPoint(i, l, false))
        }
        return result
    }

    fun relativeVolume(bars: List<Candle>, window: Int = 20): Double {
        if (bars.size < 5) return 1.0
        val lastVol = bars.last().volume
        val prev = bars.dropLast(1).takeLast(window)
        if (prev.isEmpty()) return 1.0
        val avg = prev.map { it.volume }.average()
        return if (avg > 1e-12) clamp(lastVol / avg, 0.05, 12.0) else 1.0
    }

    /**
     * Kaufman Efficiency Ratio (0.0 = pure chop/noise, 1.0 = clean directional trend).
     */
    fun efficiencyRatio(closes: List<Double>, period: Int = 14): Double {
        val n = closes.size
        if (n < period + 1) return 0.5
        val netChange = abs(closes[n - 1] - closes[n - 1 - period])
        var pathSum = 0.0
        for (i in (n - period) until n) {
            pathSum += abs(closes[i] - closes[i - 1])
        }
        return if (pathSum > 1e-12) clamp(netChange / pathSum, 0.0, 1.0) else 0.0
    }

    /**
     * Choppiness Index (0..100): >61.8 indicates choppy sideways consolidation, <38.2 indicates strong directional trend.
     */
    fun choppinessIndex(bars: List<Candle>, period: Int = 14): Double {
        val n = bars.size
        if (n < period + 2) return 50.0
        var sumTr = 0.0
        var maxHi = Double.NEGATIVE_INFINITY
        var minLo = Double.POSITIVE_INFINITY
        for (i in (n - period) until n) {
            val b = bars[i]
            val prevClose = bars[i - 1].close
            val tr = max(b.high - b.low, max(abs(b.high - prevClose), abs(b.low - prevClose)))
            sumTr += tr
            if (b.high > maxHi) maxHi = b.high
            if (b.low < minLo) minLo = b.low
        }
        val span = (maxHi - minLo).coerceAtLeast(1e-12)
        val ratio = (sumTr / span).coerceAtLeast(1.0)
        val raw = 100.0 * kotlin.math.log10(ratio) / kotlin.math.log10(period.toDouble())
        return clamp(raw, 0.0, 100.0)
    }

    fun sigmoid(z: Double): Double {
        val cz = clamp(z, -30.0, 30.0)
        return 1.0 / (1.0 + kotlin.math.exp(-cz))
    }
}

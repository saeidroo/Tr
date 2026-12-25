package com.stormsignal.app.domain.engine

import com.stormsignal.app.domain.model.Candle
import com.stormsignal.app.domain.model.LogisticWeights
import com.stormsignal.app.domain.model.RadarFactorBreakdown
import com.stormsignal.app.domain.model.RadarModelState
import com.stormsignal.app.domain.model.SignalDirection
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tanh

/**
 * Dedicated 10-Feature Early-Move Radar Scorer (Phase 3 / V8-STRICT-10F).
 *
 * Computes strictly non-repainting pump/dump ranking scores over closed candles using
 * StrictIndicatorMath, enforces the <=10% weight cap on unvalidated prior models, and
 * emits an auditable RadarFactorBreakdown (explicitly not a profit probability).
 */
object PumpDumpRadarScorer {

    const val MODEL_SCHEMA_TAG = "V8-STRICT-10F"
    const val UNVALIDATED_MAX_WEIGHT = StormRadarEngine.UNVALIDATED_RADAR_MAX_WEIGHT
    const val VALIDATED_WEIGHT = StormRadarEngine.VALIDATED_RADAR_WEIGHT
    private const val MICRO_MIN_QUOTE_VOL = 100_000.0

    data class ScoreOutput(
        val pumpProb: Double,
        val dumpProb: Double,
        val pumpScore0To100: Double,
        val dumpScore0To100: Double,
        val features: DoubleArray,
        val featuresCsv: String,
        val isValidatedModel: Boolean,
        val effectiveWeight: Double
    )

    fun extractFeatures(
        bars: List<Candle>,
        idx: Int,
        btcTrend: Double = Double.NaN
    ): DoubleArray {
        val safeIdx = idx.coerceIn(0, bars.lastIndex)
        val prefix = bars.subList(0, safeIdx + 1)
        val closes = prefix.map { it.close }
        val c = prefix.last()
        val price = c.close.coerceAtLeast(1e-9)

        val atr = StrictIndicatorMath.atr(prefix, 14).value?.takeIf { it.isFinite() && it > 0.0 }
            ?: (price * 0.005)
        val rsi = StrictIndicatorMath.rsi(closes, 14).value ?: Double.NaN
        val bb = StrictIndicatorMath.bollingerSeries(closes, 20, 2.0)
        val kc = StrictIndicatorMath.keltnerSeries(prefix, 20, 1.5)
        val sq = StrictIndicatorMath.squeezeSeries(prefix, 20, 2.0, 1.5).lastOrNull()
        val macdSeries = StrictIndicatorMath.macdSeries(closes, 12, 26, 9)
        val vwap = StrictIndicatorMath.rollingVwap(prefix, min(48, prefix.size)).value ?: price
        val ema20 = StrictIndicatorMath.ema(closes, 20).value ?: price
        val ema50 = StrictIndicatorMath.ema(closes, 50).value ?: ema20
        val ema200 = StrictIndicatorMath.ema(closes, 200).value

        val lastI = prefix.lastIndex
        val bu = bb.upper.getOrNull(lastI)
        val bl = bb.lower.getOrNull(lastI)
        val ku = kc.upper.getOrNull(lastI)
        val kl = kc.lower.getOrNull(lastI)
        val trendDir = if (price >= ema50) 1.0 else -1.0

        // x0: Squeeze coiling + release aligned with EMA50
        val x0 = if (bu != null && bl != null && ku != null && kl != null && (kl - ku).let { kotlin.math.abs(it) > 1e-12 }) {
            val bbW = (bu - bl).coerceAtLeast(0.0)
            val kcW = (ku - kl).coerceAtLeast(1e-9)
            val releaseBonus = if (sq?.squeezeRelease == true) 0.35 else 0.0
            (StrictIndicatorMath.clampOrNull((bbW / kcW - 1.0) * 0.8 + releaseBonus, -0.5, 1.0) ?: 0.0) * trendDir
        } else {
            0.0
        }

        // x1: Macro EMA200 (only when >=200 bars valid) + real BTC regime trend (never 0.0 fallback)
        val hasEma200 = ema200 != null && ema200.isFinite() && ema200 > 0.0
        val hasBtc = btcTrend.isFinite()
        val x1 = when {
            hasEma200 && hasBtc -> {
                val coinTerm = tanh((price - ema200!!) / (atr * 3.5))
                val btcTerm = tanh(btcTrend * 25.0)
                StrictIndicatorMath.clampOrNull(coinTerm * 0.55 + btcTerm * 0.45, -1.0, 1.0) ?: 0.0
            }
            hasEma200 -> tanh((price - ema200!!) / (atr * 3.5)).coerceIn(-1.0, 1.0)
            hasBtc -> tanh(btcTrend * 25.0).coerceIn(-1.0, 1.0)
            else -> Double.NaN
        }

        // x2: Multi-EMA structural alignment
        val shortRel = tanh((price - ema20) / (atr * 2.2))
        val midRel = tanh((ema20 - ema50) / (atr * 2.0))
        val x2 = StrictIndicatorMath.clampOrNull(shortRel * 0.5 + midRel * 0.5, -1.0, 1.0) ?: 0.0

        // x3: Pullback sweet-spot in trend
        val upTrend = if (hasEma200) ema50 >= (ema200 ?: ema50) else price >= ema50
        val x3 = if (!rsi.isFinite()) {
            0.0
        } else when {
            upTrend && (!hasBtc || btcTrend >= -0.01) -> StrictIndicatorMath.clampOrNull((62.0 - rsi) / 24.0, -0.5, 1.0) ?: 0.0
            !upTrend && (!hasBtc || btcTrend <= 0.01) -> -(StrictIndicatorMath.clampOrNull((rsi - 38.0) / 24.0, -0.5, 1.0) ?: 0.0)
            else -> StrictIndicatorMath.clampOrNull((rsi - 50.0) / 28.0, -0.5, 0.5) ?: 0.0
        }

        // x4: ATR-normalized MACD histogram acceleration
        val curHist = macdSeries.histogram.lastOrNull()
        val prevHist = if (macdSeries.histogram.size >= 2) macdSeries.histogram[macdSeries.histogram.size - 2] else null
        val x4 = if (curHist != null && prevHist != null) {
            tanh((curHist - prevHist) / (atr * 0.25))
        } else {
            0.0
        }

        // x5: VWAP extension + RSI momentum blend
        val vwapScore = tanh(((price - vwap) / atr) * 0.4)
        val rsiMom = if (rsi.isFinite()) (StrictIndicatorMath.clampOrNull((rsi - 50.0) / 28.0, -1.0, 1.0) ?: 0.0) else 0.0
        val x5 = StrictIndicatorMath.clampOrNull(vwapScore * 0.5 + rsiMom * 0.5, -1.0, 1.0) ?: 0.0

        // x6: Candle rejection wick + RSI extremes
        val rng = c.range
        val wickLo = c.lowerWick / rng
        val wickHi = c.upperWick / rng
        val lowReact = if (rsi.isFinite() && rsi < 36.0 && wickLo > 0.30) 0.35 else 0.0
        val hiReact = if (rsi.isFinite() && rsi > 64.0 && wickHi > 0.30) 0.35 else 0.0
        val x6 = StrictIndicatorMath.clampOrNull((wickLo - wickHi + lowReact - hiReact) * 1.4, -1.0, 1.0) ?: 0.0

        // x7: Controlled ignition RVOL (tapered above 2.6x)
        val rvolRaw = StrictIndicatorMath.relativeVolume(prefix, 20).value
        val x7 = if (rvolRaw != null && rvolRaw.isFinite()) {
            val rvolCapped = rvolRaw.coerceIn(0.2, 6.0)
            val dirSign = if (c.close >= c.open) 1.0 else -1.0
            val mag = if (rvolCapped <= 2.6) {
                StrictIndicatorMath.clampOrNull((rvolCapped - 1.0) / 1.4, -0.4, 1.0) ?: 0.0
            } else {
                max(-0.2, 1.0 - (rvolCapped - 2.6) * 0.5)
            }
            mag * dirSign
        } else {
            Double.NaN
        }

        // x8: 10-bar Chaikin Money Flow
        val cmf10 = StrictIndicatorMath.cmf(prefix, 10).value
        val x8 = if (cmf10 != null && cmf10.isFinite()) {
            StrictIndicatorMath.clampOrNull(cmf10 * 2.5, -1.0, 1.0) ?: 0.0
        } else {
            Double.NaN
        }

        // x9: Overextension & counter-BTC exhaustion risk
        val move3Atr = if (prefix.size >= 4) abs(price - prefix[prefix.size - 4].close) / atr else 0.0
        val counterBtc = if (hasBtc && btcTrend < -0.02 && (price - ema20) / atr > 0.4) 0.5 else 0.0
        val x9 = StrictIndicatorMath.clampOrNull(max(0.0, (move3Atr - 2.8) / 2.5) * 0.5 + counterBtc, 0.0, 1.0) ?: 0.0

        return doubleArrayOf(x0, x1, x2, x3, x4, x5, x6, x7, x8, x9)
    }

    fun standardizeFeatures(
        feats: DoubleArray,
        means: List<Double>,
        stds: List<Double>
    ): DoubleArray {
        if (means.size != feats.size || stds.size != feats.size) {
            return DoubleArray(feats.size) { j -> if (feats[j].isFinite()) feats[j] else 0.0 }
        }
        return DoubleArray(feats.size) { j ->
            val v = feats[j]
            if (!v.isFinite()) return@DoubleArray 0.0
            val m = means[j].takeIf { it.isFinite() } ?: 0.0
            val sd = (stds[j].takeIf { it.isFinite() } ?: 1.0).coerceAtLeast(1e-4)
            if (m == 0.0 && sd == 1.0) v else ((v - m) / sd).coerceIn(-4.0, 4.0)
        }
    }

    fun predictLogistic(weights: LogisticWeights, stdFeats: DoubleArray): Double {
        var z = weights.bias
        for (i in stdFeats.indices) {
            z += weights.weights.getOrElse(i) { 0.0 } * stdFeats[i]
        }
        return StrictIndicatorMath.sigmoid(z)
    }

    fun score(
        closedBars: List<Candle>,
        model: RadarModelState,
        interval: String = model.timeframe.ifBlank { "4h" },
        btcTrend: Double = Double.NaN
    ): ScoreOutput {
        val feats = extractFeatures(closedBars, closedBars.lastIndex, btcTrend)
        val stdFeats = standardizeFeatures(feats, model.featureMeans, model.featureStds)
        val pProb = predictLogistic(model.pumpWeights, stdFeats)
        val dProb = predictLogistic(model.dumpWeights, stdFeats)
        val validated = RadarLearningEngine.isValidatedForTimeframe(model, interval)
        val effWeight = if (validated) VALIDATED_WEIGHT else UNVALIDATED_MAX_WEIGHT
        val csv = feats.joinToString(",") { if (it.isFinite()) "%.4f".format(Locale.US, it) else "NaN" }
        return ScoreOutput(
            pumpProb = pProb,
            dumpProb = dProb,
            pumpScore0To100 = pProb * 100.0,
            dumpScore0To100 = dProb * 100.0,
            features = feats,
            featuresCsv = csv,
            isValidatedModel = validated,
            effectiveWeight = effWeight
        )
    }

    fun buildFactorBreakdown(
        direction: SignalDirection,
        scoreOutput: ScoreOutput,
        model: RadarModelState,
        techScore10: Double,
        histScore10: Double,
        histActive: Boolean,
        quoteVolume24h: Double,
        rvol: Double,
        rsVsBtcPct: Double,
        alignedMtfCount: Int,
        hasHtfContext: Boolean,
        atrValid: Boolean,
        positiveDriversFa: List<String>,
        negativeDriversFa: List<String>
    ): RadarFactorBreakdown {
        val isLong = direction == SignalDirection.LONG
        val techSide = if (techScore10.isFinite()) (if (isLong) techScore10 * 10.0 else 100.0 - techScore10 * 10.0) else Double.NaN
        val histSide = if (histActive && histScore10.isFinite()) (if (isLong) histScore10 * 10.0 else 100.0 - histScore10 * 10.0) else Double.NaN
        val mlProb = if (isLong) scoreOutput.pumpScore0To100 else scoreOutput.dumpScore0To100

        val factorScores = linkedMapOf<String, Double>(
            "تکنیکال" to techSide,
            "تاریخی OOS" to histSide,
            "مدل رادار" to mlProb,
            "نقدینگی" to (StrictIndicatorMath.clampOrNull(ln(max(quoteVolume24h, MICRO_MIN_QUOTE_VOL) / MICRO_MIN_QUOTE_VOL) * 12.0, 0.0, 100.0) ?: 0.0),
            "RVOL" to (if (rvol.isFinite()) StrictIndicatorMath.clampOrNull(rvol * 50.0, 0.0, 100.0) ?: Double.NaN else Double.NaN),
            "RS vs BTC" to (if (rsVsBtcPct.isFinite()) StrictIndicatorMath.clampOrNull(50.0 + rsVsBtcPct * 8.0, 0.0, 100.0) ?: Double.NaN else Double.NaN)
        )

        val available = buildList {
            if (techSide.isFinite()) add("تکنیکال")
            if (histSide.isFinite()) add("تاریخی OOS")
            if (mlProb.isFinite()) add("مدل رادار")
            if (rvol.isFinite()) add("RVOL")
            if (atrValid) add("ATR")
            if (rsVsBtcPct.isFinite()) add("RS vs BTC")
            if (alignedMtfCount > 0 || hasHtfContext) add("روند HTF")
        }
        val missing = buildList {
            if (!techSide.isFinite()) add("تکنیکال")
            if (!histSide.isFinite()) add("تاریخی OOS")
            if (!mlProb.isFinite()) add("مدل رادار")
            if (!rvol.isFinite()) add("RVOL")
            if (!atrValid) add("ATR")
            if (!rsVsBtcPct.isFinite()) add("RS vs BTC")
            if (alignedMtfCount == 0 && !hasHtfContext) add("روند HTF")
        }

        val weightPct = (scoreOutput.effectiveWeight * 100.0).toInt()
        val valLabel = if (scoreOutput.isValidatedModel) "معتبر OOS" else "اعتبارسنجی‌نشده (سقف ≤۱۰٪)"
        return RadarFactorBreakdown(
            factorScores0To100 = factorScores,
            availableFactors = available,
            missingFactors = missing,
            positiveDriversFa = positiveDriversFa,
            negativeDriversFa = negativeDriversFa,
            modelValidationStatus = model.metrics.validationStatus,
            modelWeightApplied = scoreOutput.effectiveWeight,
            rankingRationaleFa = "امتیاز رتبه‌بندی رادار ($MODEL_SCHEMA_TAG — نه احتمال سود): سهم مدل رادار $weightPct٪ ($valLabel).",
            isProfitProbability = false
        )
    }
}

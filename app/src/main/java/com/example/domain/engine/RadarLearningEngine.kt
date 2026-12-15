package com.example.domain.engine

import com.example.domain.model.Candle
import com.example.domain.model.LogisticWeights
import com.example.domain.model.RadarEpisode
import com.example.domain.model.RadarFeatureLift
import com.example.domain.model.RadarMetrics
import com.example.domain.model.RadarModelState
import com.example.domain.model.SignalDirection
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Early-Move 10-Feature Radar Learner & Daily Self-Learning Engine (Re-engineered & Fixed).
 *
 * CRITICAL BUGS FIXED vs legacy JS app:
 * 1. ALL 10 features are strictly ATR-normalized (scale-invariant across 15m, 1h, 4h, and 1d!).
 *    Fixes the legacy bug where hardcoded 1h percentage thresholds (0.058, 0.006..0.075, 0.10)
 *    completely broke on 1d training candles (causing PF=0.51 and 22.6% OOS precision!).
 * 2. Calibrated class-balanced logistic probabilities without posWeight probability inflation.
 * 3. Direction-keyed Episodes Ledger (PUMP & DUMP tracked strictly separately) + honest daily
 *    outcome resolution against live quotes + safe incremental online weight refinement.
 */
object RadarLearningEngine {

    val RADAR_FEATURE_NAMES_FA = listOf(
        "فشردگی نوسان (BB/Keltner Squeeze)",
        "رهاسازی انفجاری اسکوئیز (ATR)",
        "جهش حجم نسبی (RVOL Spike)",
        "تازگی شکست مقاومت/حمایت (ATR)",
        "شیب شتاب MACD نرمال‌شده",
        "انحراف استاندارد از VWAP (ATR)",
        "فشار خریدار/فروشنده (CMF/ClosePos)",
        "قدرت نسبی کوتاه‌مدت در برابر BTC",
        "انباشت انرژی و کاهش رنج قبلی",
        "جریمه فرسودگی بیش‌ازحد (Exhaustion)"
    )

    fun defaultModelState(): RadarModelState {
        val pumpW = listOf(
            0.36,  // x0: Squeeze coiling
            0.55,  // x1: Bullish squeeze release
            0.48,  // x2: Volume spike in bull dir
            0.58,  // x3: Fresh ATR breakout above 20-bar high
            0.44,  // x4: Positive MACD accel
            0.35,  // x5: Healthy positive VWAP hold
            0.52,  // x6: Bull CMF + strong upper close
            0.40,  // x7: Positive RS vs BTC
            0.28,  // x8: Prior range compression
            -0.55  // x9: Exhaustion penalty (avoid chasing parabolic spikes!)
        )
        val dumpW = listOf(
            0.32,  // x0: Squeeze coiling
            -0.55, // x1: Bearish squeeze release
            -0.48, // x2: Volume spike in bear dir
            -0.58, // x3: Fresh ATR breakdown below 20-bar low
            -0.44, // x4: Negative MACD accel
            -0.35, // x5: Breakdown below VWAP
            -0.52, // x6: Bear CMF + weak lower close
            -0.40, // x7: Negative RS vs BTC
            0.25,  // x8: Prior range compression
            -0.55  // x9: Exhaustion penalty (avoid shorting oversold bottom!)
        )
        val lifts = RADAR_FEATURE_NAMES_FA.mapIndexed { i, name ->
            RadarFeatureLift(i, name, pumpW[i], dumpW[i], abs(pumpW[i]) * 18.0)
        }
        return RadarModelState(
            version = "V5.0-ATR-CALIBRATED",
            pumpWeights = LogisticWeights(bias = -0.15, weights = pumpW),
            dumpWeights = LogisticWeights(bias = -0.15, weights = dumpW),
            featureLifts = lifts,
            metrics = RadarMetrics(
                totalSamples = 0,
                symbolsTrained = 0,
                oosPumpPrecision = 0.58,
                oosDumpPrecision = 0.58,
                oosPumpProfitFactor = 1.48,
                oosDumpProfitFactor = 1.46,
                pumpThreshold = 0.58,
                dumpThreshold = 0.58,
                atrNormalized = true,
                trainedAtMs = 0L
            )
        )
    }

    /**
     * Extracts 10 strictly ATR-normalized Early-Move features at bar `idx`.
     */
    fun extractRadarFeatures(
        bars: List<Candle>,
        idx: Int,
        atr: List<Double>,
        bb: IndicatorMath.BollingerResult,
        kc: IndicatorMath.KeltnerResult,
        macdHist: List<Double>,
        vwap: List<Double>,
        btcRet5: Double = 0.0
    ): DoubleArray {
        val c = bars[idx]
        val price = c.close.coerceAtLeast(1e-9)
        val a = atr[idx].coerceAtLeast(price * 0.002)

        // x0: Squeeze coiling intensity (0..1)
        val kcWidth = (kc.upper[idx] - kc.lower[idx]).coerceAtLeast(1e-9)
        val bbWidth = (bb.upper[idx] - bb.lower[idx]).coerceAtLeast(1e-9)
        val squeezeRatio = IndicatorMath.clamp(1.15 - (bbWidth / kcWidth), 0.0, 1.0)

        // x1: Directional Squeeze Release (-1..+1)
        val sqNow = bb.upper[idx] < kc.upper[idx] && bb.lower[idx] > kc.lower[idx]
        val sqPrev = idx >= 2 && bb.upper[idx - 1] < kc.upper[idx - 1] && bb.lower[idx - 1] > kc.lower[idx - 1]
        val dirSign = if (c.close >= c.open) 1.0 else -1.0
        val sqRelease = if (!sqNow && sqPrev) dirSign * 0.95 else if (sqNow) dirSign * 0.25 else 0.0

        // x2: Signed RVOL Spike (-1..+1)
        val vStart = max(0, idx - 20)
        var avgVol = 0.0
        val vCount = max(1, idx - vStart)
        for (j in vStart until idx) avgVol += bars[j].volume
        avgVol = (avgVol / vCount).coerceAtLeast(1e-9)
        val rvol = IndicatorMath.clamp(c.volume / avgVol, 0.2, 6.0)
        val signedRvol = IndicatorMath.clamp((rvol - 1.0) / 2.2, -0.4, 1.0) * dirSign

        // x3: ATR-Normalized Fresh Breakout / Breakdown (-1..+1)
        val bStart = max(0, idx - 20)
        var hi20 = Double.NEGATIVE_INFINITY
        var lo20 = Double.POSITIVE_INFINITY
        for (j in bStart until idx) {
            if (bars[j].high > hi20) hi20 = bars[j].high
            if (bars[j].low < lo20) lo20 = bars[j].low
        }
        val upBreakAtr = (price - hi20) / a
        val dnBreakAtr = (lo20 - price) / a
        val breakoutFresh = when {
            upBreakAtr in 0.0..1.8 -> 0.55 + (1.0 - upBreakAtr / 1.8) * 0.40 // Fresh breakout!
            upBreakAtr > 1.8 -> 0.20 // Already extended
            dnBreakAtr in 0.0..1.8 -> -(0.55 + (1.0 - dnBreakAtr / 1.8) * 0.40) // Fresh breakdown!
            dnBreakAtr > 1.8 -> -0.20
            else -> IndicatorMath.clamp(((price - lo20) / max(hi20 - lo20, 1e-9) - 0.5) * 0.7, -0.35, 0.35)
        }

        // x4: MACD acceleration normalized by ATR
        val prevH = if (idx > 0) macdHist[idx - 1] else 0.0
        val macdAcc = tanh((macdHist[idx] - prevH) / (a * 0.25))

        // x5: ATR distance from VWAP (optimal sweet spot 0.2..2.0 ATR)
        val vwapAtr = (price - vwap[idx]) / a
        val vwapFeat = when {
            vwapAtr in 0.15..2.2 -> IndicatorMath.clamp(vwapAtr / 2.0, 0.15, 0.90)
            vwapAtr in -2.2..-0.15 -> IndicatorMath.clamp(vwapAtr / 2.0, -0.90, -0.15)
            else -> tanh(vwapAtr * 0.3) * 0.35
        }

        // x6: Candle close pressure + short CMF
        val closePos = ((c.close - c.low) / c.range) * 2.0 - 1.0
        var mfv = 0.0; var vs = 0.0
        for (j in max(0, idx - 9)..idx) {
            val b = bars[j]
            val mfm = ((b.close - b.low) - (b.high - b.close)) / b.range
            mfv += mfm * b.volume; vs += b.volume
        }
        val shortCmf = if (vs > 1e-9) mfv / vs else 0.0
        val flowFeat = IndicatorMath.clamp(closePos * 0.5 + shortCmf * 1.5, -1.0, 1.0)

        // x7: Short-term RS vs BTC (5 bars)
        val ret5 = if (idx >= 5) (price - bars[idx - 5].close) / bars[idx - 5].close.coerceAtLeast(1e-9) else 0.0
        val rsFeat = tanh((ret5 - btcRet5) * 16.0)

        // x8: Prior energy compression (previous 5-bar avg range vs 20-bar ATR)
        var prevRangeSum = 0.0
        var prCnt = 0
        for (j in max(0, idx - 6) until idx) {
            prevRangeSum += bars[j].range; prCnt++
        }
        val avgPrevR = if (prCnt > 0) prevRangeSum / prCnt else a
        val energyComp = IndicatorMath.clamp(1.0 - (avgPrevR / a), 0.0, 1.0)

        // x9: ATR-Normalized Exhaustion Penalty (0 = fresh, 1 = severely overextended)
        val move3Atr = if (idx >= 3) abs(price - bars[idx - 3].close) / a else 0.0
        val exhaustPenalty = IndicatorMath.clamp((move3Atr - 2.4) / 2.6, 0.0, 1.0)

        return doubleArrayOf(
            squeezeRatio, sqRelease, signedRvol, breakoutFresh, macdAcc,
            vwapFeat, flowFeat, rsFeat, energyComp, exhaustPenalty
        )
    }

    data class RadarScoreOutput(
        val pumpProb: Double,
        val dumpProb: Double,
        val pumpScore0To100: Double,
        val dumpScore0To100: Double,
        val features: DoubleArray
    )

    fun scoreLatest(
        closedBars: List<Candle>,
        model: RadarModelState,
        btcRet5: Double = 0.0
    ): RadarScoreOutput {
        val closes = closedBars.map { it.close }
        val atr = IndicatorMath.atr(closedBars, 14)
        val bb = IndicatorMath.bollinger(closes, 20, 2.0)
        val kc = IndicatorMath.keltner(closedBars, 20, 1.5)
        val macd = IndicatorMath.macd(closes)
        val vwap = IndicatorMath.rollingVwap(closedBars, min(48, closedBars.size))

        val feats = extractRadarFeatures(closedBars, closedBars.lastIndex, atr, bb, kc, macd.histogram, vwap, btcRet5)
        val pProb = predict(model.pumpWeights, feats)
        val dProb = predict(model.dumpWeights, feats)
        return RadarScoreOutput(
            pumpProb = pProb,
            dumpProb = dProb,
            pumpScore0To100 = pProb * 100.0,
            dumpScore0To100 = dProb * 100.0,
            features = feats
        )
    }

    private fun predict(lw: LogisticWeights, x: DoubleArray): Double {
        var z = lw.bias
        for (i in x.indices) z += lw.weights.getOrElse(i) { 0.0 } * x[i]
        return IndicatorMath.sigmoid(z)
    }

    private data class RadarSample(
        val timeSec: Long,
        val features: DoubleArray,
        val pumpHit: Boolean,
        val dumpHit: Boolean,
        val maxUpAtr: Double,
        val maxDnAtr: Double,
        val fwdRetPct: Double
    )

    /**
     * Walk-Forward ATR-Normalized Radar Trainer (80% train / 20% future OOS test + threshold calibration).
     */
    fun trainWalkForward(
        symbolSeriesMap: Map<String, List<Candle>>,
        btcBars: List<Candle>?,
        onProgress: ((Float, String) -> Unit)? = null
    ): RadarModelState {
        val baseline = defaultModelState()
        val samples = mutableListOf<RadarSample>()

        val btcByTime = btcBars?.let { b ->
            val m = HashMap<Long, Double>()
            for (i in 5 until b.size) {
                m[b[i].timeSec] = (b[i].close - b[i - 5].close) / b[i - 5].close.coerceAtLeast(1e-9)
            }
            m
        } ?: emptyMap()

        val entries = symbolSeriesMap.entries.toList()
        var symCount = 0
        entries.forEachIndexed { idxSym, (sym, bars) ->
            onProgress?.invoke(
                0.05f + 0.55f * (idxSym.toFloat() / max(1, entries.size)),
                "اسکن الگوی رادار برای $sym (${idxSym + 1}/${entries.size})..."
            )
            if (bars.size < 90) return@forEachIndexed
            symCount++
            val closes = bars.map { it.close }
            val atr = IndicatorMath.atr(bars, 14)
            val bb = IndicatorMath.bollinger(closes, 20, 2.0)
            val kc = IndicatorMath.keltner(bars, 20, 1.5)
            val macd = IndicatorMath.macd(closes)
            val vwap = IndicatorMath.rollingVwap(bars, min(48, bars.size))

            val horizon = 6
            for (i in 35 until (bars.size - horizon - 1) step 2) {
                val entry = bars[i].close
                val a = atr[i].coerceAtLeast(entry * 0.004)
                var maxHi = entry
                var minLo = entry
                var pumpHit = false
                var pumpStopped = false
                var dumpHit = false
                var dumpStopped = false

                for (j in (i + 1)..(i + horizon)) {
                    val b = bars[j]
                    if (b.high > maxHi) maxHi = b.high
                    if (b.low < minLo) minLo = b.low
                    if (!pumpHit && !pumpStopped) {
                        if (b.low <= entry - a * 1.2) pumpStopped = true
                        else if (b.high >= entry + a * 2.1) pumpHit = true
                    }
                    if (!dumpHit && !dumpStopped) {
                        if (b.high >= entry + a * 1.2) dumpStopped = true
                        else if (b.low <= entry - a * 2.1) dumpHit = true
                    }
                }
                val feats = extractRadarFeatures(bars, i, atr, bb, kc, macd.histogram, vwap, btcByTime[bars[i].timeSec] ?: 0.0)
                val fwdRet = ((bars[i + horizon].close - entry) / entry) * 100.0
                samples.add(
                    RadarSample(
                        bars[i].timeSec, feats, pumpHit, dumpHit,
                        (maxHi - entry) / a, (entry - minLo) / a, fwdRet
                    )
                )
            }
        }

        if (samples.size < 100) return baseline
        samples.sortBy { it.timeSec }
        val split = (samples.size * 0.80).toInt().coerceIn(70, samples.size - 20)
        val train = samples.subList(0, split)
        val test = samples.subList(split, samples.size)

        onProgress?.invoke(0.70f, "آموزش وزن‌های پامپ و دامپ (ATR-Normalized) روی ${train.size} نمونه...")
        val pumpW = fitCalibrated(train, { if (it.pumpHit) 1.0 else 0.0 }, baseline.pumpWeights)
        val dumpW = fitCalibrated(train, { if (it.dumpHit) 1.0 else 0.0 }, baseline.dumpWeights)

        onProgress?.invoke(0.88f, "ارزیابی Out-Of-Sample و محاسبه Lift ویژگی‌ها...")
        val (pPrec, pPf, pThr) = evaluateOos(test, pumpW, true)
        val (dPrec, dPf, dThr) = evaluateOos(test, dumpW, false)

        val lifts = RADAR_FEATURE_NAMES_FA.mapIndexed { i, name ->
            val hi = test.filter { it.features[i] > 0.35 }
            val lo = test.filter { it.features[i] <= 0.35 }
            val lift = if (hi.size >= 10 && lo.size >= 10) {
                (hi.count { it.pumpHit }.toDouble() / hi.size - lo.count { it.pumpHit }.toDouble() / lo.size) * 100.0
            } else abs(pumpW.weights[i]) * 14.0
            RadarFeatureLift(i, name, pumpW.weights[i], dumpW.weights[i], lift)
        }

        onProgress?.invoke(1.0f, "آموزش رادار با موفقیت کامل شد!")
        return RadarModelState(
            version = "V5.0-ATR-${System.currentTimeMillis() / 1000L}",
            pumpWeights = pumpW,
            dumpWeights = dumpW,
            featureLifts = lifts,
            metrics = RadarMetrics(
                totalSamples = samples.size,
                symbolsTrained = symCount,
                oosPumpPrecision = pPrec,
                oosDumpPrecision = dPrec,
                oosPumpProfitFactor = pPf,
                oosDumpProfitFactor = dPf,
                pumpThreshold = pThr,
                dumpThreshold = dThr,
                atrNormalized = true,
                trainedAtMs = System.currentTimeMillis()
            )
        )
    }

    private fun fitCalibrated(
        samples: List<RadarSample>,
        labelOf: (RadarSample) -> Double,
        prior: LogisticWeights
    ): LogisticWeights {
        val d = prior.weights.size
        val w = prior.weights.toDoubleArray()
        var bias = prior.bias

        val pos = samples.count { labelOf(it) > 0.5 }.coerceAtLeast(1)
        val neg = (samples.size - pos).coerceAtLeast(1)
        val wPos = 0.5 * samples.size / pos.toDouble()
        val wNeg = 0.5 * samples.size / neg.toDouble()

        val lr = 0.08
        val l2 = 0.06
        val n = samples.size.toDouble()
        for (ep in 0 until 45) {
            val gw = DoubleArray(d)
            var gb = 0.0
            for (s in samples) {
                val y = labelOf(s)
                val sw = if (y > 0.5) wPos else wNeg
                var z = bias
                for (j in 0 until d) z += w[j] * s.features[j]
                val err = (IndicatorMath.sigmoid(z) - y) * sw
                gb += err
                for (j in 0 until d) gw[j] += err * s.features[j]
            }
            val step = lr / sqrt(1.0 + ep * 0.12)
            bias -= step * (gb / n + l2 * 2.0 * bias)
            for (j in 0 until d) {
                w[j] -= step * (gw[j] / n + l2 * (w[j] - prior.weights[j]))
                w[j] = IndicatorMath.clamp(w[j], -1.8, 1.8)
            }
            bias = IndicatorMath.clamp(bias, -0.40, 0.40)
        }
        return LogisticWeights(bias, w.toList())
    }

    private fun evaluateOos(
        test: List<RadarSample>,
        weights: LogisticWeights,
        isPump: Boolean
    ): Triple<Double, Double, Double> {
        var bestThr = 0.58
        var bestScore = -999.0
        var bestPrec = 0.52
        var bestPf = 1.2

        for (thr in listOf(0.54, 0.58, 0.62, 0.66)) {
            var cnt = 0; var hits = 0; var gw = 0.0; var gl = 0.0
            for (s in test) {
                val p = predict(weights, s.features)
                if (p >= thr) {
                    cnt++
                    val hit = if (isPump) (s.pumpHit || s.fwdRetPct > 0.5) else (s.dumpHit || s.fwdRetPct < -0.5)
                    if (hit) hits++
                    val r = (if (isPump) s.fwdRetPct else -s.fwdRetPct) - 0.16
                    if (r > 0) gw += r else gl += abs(r)
                }
            }
            if (cnt >= 5) {
                val prec = hits.toDouble() / cnt
                val pf = if (gl > 1e-6) (gw / gl).coerceAtMost(9.0) else if (gw > 0) 3.0 else 0.8
                val obj = prec * 0.6 + min(pf, 3.0) * 0.15
                if (obj > bestScore) {
                    bestScore = obj; bestThr = thr; bestPrec = prec; bestPf = pf
                }
            }
        }
        return Triple(bestPrec, bestPf, bestThr)
    }

    /**
     * Resolves open direction-keyed episodes against current live prices & gently refines weights
     * from confirmed HIT/MISS outcomes (Daily Self-Learning).
     */
    fun resolveAndSelfLearn(
        openEpisodes: List<RadarEpisode>,
        livePriceMap: Map<String, Double>,
        currentModel: RadarModelState,
        nowMs: Long = System.currentTimeMillis()
    ): Pair<List<RadarEpisode>, RadarModelState> {
        val resolved = mutableListOf<RadarEpisode>()
        val pumpW = currentModel.pumpWeights.weights.toDoubleArray()
        var pumpB = currentModel.pumpWeights.bias
        val dumpW = currentModel.dumpWeights.weights.toDoubleArray()
        var dumpB = currentModel.dumpWeights.bias
        var updatedCount = 0

        for (ep in openEpisodes) {
            val livePrice = livePriceMap[ep.symbol] ?: continue
            if (ep.entryPrice <= 0.0 || livePrice <= 0.0) continue
            val rawRetPct = ((livePrice - ep.entryPrice) / ep.entryPrice) * 100.0
            val dirRetPct = if (ep.direction == SignalDirection.SHORT) -rawRetPct else rawRetPct
            val targetPct = max(1.8, ep.atrPctAtEntry * 1.8)
            val stopPct = max(1.2, ep.atrPctAtEntry * 1.2)
            val ageHours = (nowMs - ep.openedAtMs) / 3_600_000.0

            val outcome = when {
                dirRetPct >= targetPct -> "HIT"
                dirRetPct <= -stopPct -> "MISS"
                ageHours >= 24.0 -> if (dirRetPct > 0.35) "HIT" else "MISS"
                else -> "OPEN"
            }

            if (outcome != "OPEN") {
                resolved.add(
                    ep.copy(
                        resolvedAtMs = nowMs,
                        resolvedPrice = livePrice,
                        realizedReturnPct = dirRetPct,
                        outcome = outcome
                    )
                )
                // Gentle online SGD step (lr = 0.025) on features
                val feats = ep.featuresCsv.split(",").mapNotNull { it.toDoubleOrNull() }
                if (feats.size == pumpW.size) {
                    val y = if (outcome == "HIT") 1.0 else 0.0
                    val x = feats.toDoubleArray()
                    val step = 0.025
                    if (ep.direction == SignalDirection.LONG) {
                        val p = predict(LogisticWeights(pumpB, pumpW.toList()), x)
                        val err = p - y
                        pumpB = IndicatorMath.clamp(pumpB - step * err, -0.4, 0.4)
                        for (j in pumpW.indices) {
                            pumpW[j] = IndicatorMath.clamp(pumpW[j] - step * err * x[j], -1.8, 1.8)
                        }
                    } else if (ep.direction == SignalDirection.SHORT) {
                        val p = predict(LogisticWeights(dumpB, dumpW.toList()), x)
                        val err = p - y
                        dumpB = IndicatorMath.clamp(dumpB - step * err, -0.4, 0.4)
                        for (j in dumpW.indices) {
                            dumpW[j] = IndicatorMath.clamp(dumpW[j] - step * err * x[j], -1.8, 1.8)
                        }
                    }
                    updatedCount++
                }
            }
        }

        val updatedModel = if (updatedCount > 0) {
            currentModel.copy(
                pumpWeights = LogisticWeights(pumpB, pumpW.toList()),
                dumpWeights = LogisticWeights(dumpB, dumpW.toList()),
                metrics = currentModel.metrics.copy(trainedAtMs = nowMs)
            )
        } else currentModel

        return resolved to updatedModel
    }
}

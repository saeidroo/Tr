package com.stormsignal.app.domain.engine

import com.stormsignal.app.domain.model.Candle
import com.stormsignal.app.domain.model.LogisticWeights
import com.stormsignal.app.domain.model.RadarEpisode
import com.stormsignal.app.domain.model.RadarFeatureLift
import com.stormsignal.app.domain.model.RadarMetrics
import com.stormsignal.app.domain.model.RadarModelState
import com.stormsignal.app.domain.model.SignalDirection
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Early-Move 10-Feature Radar Learner & Live Tracker Self-Learning Engine.
 *
 * Baseline prior weights are retained ONLY as an unvalidated starting prior (`UNVALIDATED-PRIOR-V7`).
 * Legacy empirical claims (132 coins / 111,780 samples, Pump PF 1.28, Dump PF 1.39) are cleared because
 * no reproducible dataset/audit report exists in the repository and both PFs fall below the 1.50 acceptance gate.
 */
object RadarLearningEngine {

    const val MIN_VALIDATED_OOS_TRADES = 400
    const val MIN_VALIDATED_OOS_TRADES_PER_SIDE = 200
    const val EXPLORATORY_MIN_OOS_TRADES_PER_SIDE = 30
    const val MIN_VALIDATED_PROFIT_FACTOR = 1.50
    const val DEFAULT_MIN_SELF_LEARN_PER_DIRECTION = 100
    const val MIN_SELF_LEARN_DISTINCT_SYMBOLS = 4
    const val MAX_WEIGHT_DELTA_RATIO = 0.10
    const val MIN_ABS_WEIGHT_STEP = 0.005
    const val MIN_SIGNIFICANT_BRIER_IMPROVEMENT = 0.005

    val SUPPORTED_TIMEFRAMES = listOf("15m", "1h", "4h", "1d", "1w")

    fun normalizeTimeframe(interval: String): String {
        val norm = interval.trim().lowercase(Locale.US)
        return if (norm in SUPPORTED_TIMEFRAMES) norm else "4h"
    }

    fun modelIdFor(timeframe: String, suffix: String = "DEFAULT"): String {
        val tf = normalizeTimeframe(timeframe).uppercase(Locale.US)
        return "RADAR-V7-$tf-$suffix"
    }

    fun isValidatedForTimeframe(model: RadarModelState, interval: String): Boolean {
        val targetTf = normalizeTimeframe(interval)
        if (model.timeframe.isBlank()) return false
        if (normalizeTimeframe(model.timeframe) != targetTf) return false
        val m = model.metrics
        return m.validationStatus == "VALIDATED_PURGED_OOS" &&
            m.purgedSplitVerified &&
            m.oosPumpTradeCount >= MIN_VALIDATED_OOS_TRADES_PER_SIDE &&
            m.oosDumpTradeCount >= MIN_VALIDATED_OOS_TRADES_PER_SIDE &&
            m.oosPumpProfitFactor.isFinite() && m.oosPumpProfitFactor >= MIN_VALIDATED_PROFIT_FACTOR &&
            m.oosDumpProfitFactor.isFinite() && m.oosDumpProfitFactor >= MIN_VALIDATED_PROFIT_FACTOR
    }

    fun applyMaxWeightDeltaCap(
        previousWeights: List<Double>,
        candidateWeights: List<Double>,
        maxRatio: Double = MAX_WEIGHT_DELTA_RATIO
    ): List<Double> = candidateWeights.mapIndexed { i, cand ->
        val prev = previousWeights.getOrElse(i) { 0.0 }
        val maxStep = max(abs(prev) * maxRatio, MIN_ABS_WEIGHT_STEP)
        IndicatorMath.clamp(cand, prev - maxStep, prev + maxStep)
    }

    fun rollbackToPreviousWeights(model: RadarModelState): RadarModelState? {
        val prevPump = model.previousPumpWeights ?: return null
        val prevDump = model.previousDumpWeights ?: return null
        return model.copy(
            pumpWeights = prevPump,
            dumpWeights = prevDump,
            previousPumpWeights = null,
            previousDumpWeights = null,
            metrics = model.metrics.copy(
                lastSelfLearnStatusFa = "بازگشت به وزن‌های قبلی رادار انجام شد."
            )
        )
    }

    val RADAR_FEATURE_NAMES_FA = listOf(
        "فشردگی و رهاسازی اسکوئیز در جهت روند",
        "رژیم کلان ارز و روند بیت‌کوین (EMA200/BTC)",
        "هم‌راستایی روند کوتاه و میان‌مدت (EMA20/50)",
        "نقطه طلایی پولبک / اصلاح مومنتوم (RSI)",
        "شتاب هیستوگرام MACD نرمال‌شده با ATR",
        "موقعیت VWAP و مومنتوم RSI",
        "واکنش سایه کندل و برگشت کف/سقف (Wick)",
        "حجم نسبی کنترل‌شده جرقه (RVOL بدون فرسودگی)",
        "جریان پول هوشمند ۱۰ کندلی (CMF10)",
        "جریمه حرکت فرسوده‌شده و خلاف جهت BTC"
    )

    fun defaultModelState(timeframe: String = "4h"): RadarModelState {
        val normTf = normalizeTimeframe(timeframe)
        val modelId = modelIdFor(normTf, "DEFAULT")
        // Prior starting weights retained for scale-invariant scoring ONLY; unvalidated until OOS purged training passes.
        val pumpW = listOf(
            0.0637,  // x0: Squeeze release/expansion in trend direction
            0.1581,  // x1: Macro trend + BTC trend regime
            -0.2135, // x2: Pre-extension pullback vs EMA20/50
            0.0618,  // x3: Pullback room in trend
            0.1057,  // x4: MACD acceleration
            0.3018,  // x5: VWAP + RSI momentum ignition
            -0.0430, // x6: Candle wick reaction
            0.0250,  // x7: Controlled ignition RVOL
            0.0281,  // x8: CMF10 smart money flow
            0.1299   // x9: Volatility expansion / counter-BTC calibration
        )
        val dumpW = listOf(
            0.1125,
            -0.1270,
            -0.4246,
            -0.0089,
            -0.1072,
            0.3694,
            0.0619,
            -0.0235,
            0.1750,
            0.0702
        )
        val lifts = RADAR_FEATURE_NAMES_FA.mapIndexed { i, name ->
            RadarFeatureLift(i, name, pumpW[i], dumpW[i], Double.NaN)
        }
        return RadarModelState(
            version = "UNVALIDATED-PRIOR-${normTf.uppercase(Locale.US)}-V7",
            pumpWeights = LogisticWeights(bias = 0.0493, weights = pumpW),
            dumpWeights = LogisticWeights(bias = -0.0057, weights = dumpW),
            featureLifts = lifts,
            metrics = RadarMetrics(
                totalSamples = 0,
                symbolsTrained = 0,
                oosPumpPrecision = Double.NaN,
                oosDumpPrecision = Double.NaN,
                oosPumpProfitFactor = Double.NaN,
                oosDumpProfitFactor = Double.NaN,
                pumpThreshold = 0.60,
                dumpThreshold = 0.58,
                atrNormalized = true,
                trainedAtMs = 0L,
                brierScore = Double.NaN,
                logLoss = Double.NaN,
                calibrationErrorEce = Double.NaN,
                validationSamples = 0,
                testSamples = 0,
                isCalibrated = false,
                championPromoted = false,
                validationStatus = "UNVALIDATED_BASELINE",
                datasetProvenance = "UNVERIFIED_NONE",
                purgedSplitVerified = false,
                oosPumpTradeCount = 0,
                oosDumpTradeCount = 0,
                rejectionReasonsFa = listOf(
                    "مدل پایه مستقل تایم‌فریم $normTf فاقد دیتاست و گزارش قابل بازتولید است.",
                    "ارتقا فقط با حداقل ۲۰۰ معامله حل‌شده OOS در هر جهت و PF ≥ 1.50 انجام می‌شود."
                ),
                timeframe = normTf,
                modelId = modelId
            ),
            isChampion = false,
            modelId = modelId,
            timeframe = normTf
        )
    }

    private fun insufficientValidationState(
        baseline: RadarModelState,
        symCount: Int,
        totalSamples: Int,
        reasonFa: String,
        validationSamples: Int = 0,
        testSamples: Int = 0,
        provenance: String = "INSUFFICIENT_LIVE_DATA",
        btcValidSamplesCount: Int = 0
    ): RadarModelState {
        val normTf = normalizeTimeframe(baseline.timeframe)
        val ts = System.currentTimeMillis()
        val id = modelIdFor(normTf, "INSUFFICIENT-${ts / 1000L}")
        return baseline.copy(
            version = "V7.1-${normTf.uppercase(Locale.US)}-INSUFFICIENT-${ts / 1000L}",
            metrics = baseline.metrics.copy(
                totalSamples = totalSamples,
                symbolsTrained = symCount,
                oosPumpPrecision = Double.NaN,
                oosDumpPrecision = Double.NaN,
                oosPumpProfitFactor = Double.NaN,
                oosDumpProfitFactor = Double.NaN,
                trainedAtMs = ts,
                brierScore = Double.NaN,
                logLoss = Double.NaN,
                calibrationErrorEce = Double.NaN,
                validationSamples = validationSamples,
                testSamples = testSamples,
                isCalibrated = false,
                championPromoted = false,
                validationStatus = "INSUFFICIENT_VALIDATION",
                datasetProvenance = provenance,
                purgedSplitVerified = false,
                oosPumpTradeCount = 0,
                oosDumpTradeCount = 0,
                rejectionReasonsFa = listOf(reasonFa),
                timeframe = normTf,
                modelId = id,
                resolvedTradesCount = 0,
                unresolvedTradesCount = testSamples,
                btcValidSamplesCount = btcValidSamplesCount,
                isExploratoryPreview = false
            ),
            isChampion = false,
            modelId = id,
            timeframe = normTf
        )
    }

    /**
     * Extracts 10 scale-invariant ATR-normalized Early-Move features (V7 feature set) at bar `idx`.
     */
    fun extractRadarFeatures(
        bars: List<Candle>,
        idx: Int,
        atr: List<Double>,
        rsi: List<Double>,
        bb: IndicatorMath.BollingerResult,
        kc: IndicatorMath.KeltnerResult,
        macdHist: List<Double>,
        vwap: List<Double>,
        ema20: List<Double>,
        ema50: List<Double>,
        ema200: List<Double>,
        btcTrend: Double = Double.NaN
    ): DoubleArray {
        val c = bars[idx]
        val price = c.close.coerceAtLeast(1e-9)
        val a = atr[idx].coerceAtLeast(price * 0.002)

        // x0: BB/Keltner Squeeze coiling + release directionally aligned with EMA50
        val kcWidth = (kc.upper[idx] - kc.lower[idx]).coerceAtLeast(1e-9)
        val bbWidth = (bb.upper[idx] - bb.lower[idx]).coerceAtLeast(1e-9)
        val sqNow = bb.upper[idx] < kc.upper[idx] && bb.lower[idx] > kc.lower[idx]
        val sqPrev = idx >= 2 && bb.upper[idx - 1] < kc.upper[idx - 1] && bb.lower[idx - 1] > kc.lower[idx - 1]
        val trendDir = if (price >= ema50[idx]) 1.0 else -1.0
        val x0 = IndicatorMath.clamp(
            (bbWidth / kcWidth - 1.0) * 0.8 + (if (!sqNow && sqPrev) 0.35 else 0.0),
            -0.5,
            1.0
        ) * trendDir

        // x1: Macro EMA200 distance (only when real 200-bar EMA is available) + real BTC regime trend (never 0.0 fallback!)
        val hasRealEma200 = idx >= 199 && idx < ema200.size && ema200[idx].isFinite()
        val hasBtcTrend = btcTrend.isFinite()
        val x1 = when {
            hasRealEma200 && hasBtcTrend -> {
                val macroCoin = tanh((price - ema200[idx]) / (a * 3.5))
                val macroBtc = tanh(btcTrend * 25.0)
                IndicatorMath.clamp(macroCoin * 0.55 + macroBtc * 0.45, -1.0, 1.0)
            }
            hasRealEma200 -> tanh((price - ema200[idx]) / (a * 3.5)).coerceIn(-1.0, 1.0)
            hasBtcTrend -> tanh(btcTrend * 25.0).coerceIn(-1.0, 1.0)
            else -> Double.NaN
        }

        // x2: Multi-EMA structural trend alignment (EMA20 vs price & EMA50)
        val shortRel = tanh((price - ema20[idx]) / (a * 2.2))
        val midRel = tanh((ema20[idx] - ema50[idx]) / (a * 2.0))
        val x2 = IndicatorMath.clamp(shortRel * 0.5 + midRel * 0.5, -1.0, 1.0)

        // x3: Pullback-in-uptrend / weak-bounce-in-downtrend sweet spot (respect unavailable BTC)
        val upTrend = if (hasRealEma200) ema50[idx] >= ema200[idx] else price >= ema50[idx]
        val curRsi = rsi[idx]
        val x3 = when {
            upTrend && (!hasBtcTrend || btcTrend >= -0.01) -> IndicatorMath.clamp((62.0 - curRsi) / 24.0, -0.5, 1.0)
            !upTrend && (!hasBtcTrend || btcTrend <= 0.01) -> -IndicatorMath.clamp((curRsi - 38.0) / 24.0, -0.5, 1.0)
            else -> IndicatorMath.clamp((curRsi - 50.0) / 28.0, -0.5, 0.5)
        }

        // x4: ATR-normalized MACD histogram acceleration
        val prevH = if (idx > 0) macdHist[idx - 1] else 0.0
        val x4 = tanh((macdHist[idx] - prevH) / (a * 0.25))

        // x5: VWAP extension + RSI momentum blend
        val vwapAtr = (price - vwap[idx]) / a
        val vwapScore = tanh(vwapAtr * 0.4)
        val rsiMom = IndicatorMath.clamp((curRsi - 50.0) / 28.0, -1.0, 1.0)
        val x5 = IndicatorMath.clamp(vwapScore * 0.5 + rsiMom * 0.5, -1.0, 1.0)

        // x6: Candle rejection wick & RSI extreme reaction
        val rng = c.range
        val wickLo = c.lowerWick / rng
        val wickHi = c.upperWick / rng
        val lowReact = if (curRsi < 36.0 && wickLo > 0.30) 0.35 else 0.0
        val hiReact = if (curRsi > 64.0 && wickHi > 0.30) 0.35 else 0.0
        val x6 = IndicatorMath.clamp((wickLo - wickHi + lowReact - hiReact) * 1.4, -1.0, 1.0)

        // x7: Controlled Ignition RVOL (1.2x..2.6x ideal; >2.6x tapered to avoid parabolic exhaustion)
        val vStart = max(0, idx - 20)
        var avgVol = 0.0
        val vCount = max(1, idx - vStart)
        for (j in vStart until idx) avgVol += bars[j].volume
        avgVol = (avgVol / vCount).coerceAtLeast(1e-9)
        val rvol = IndicatorMath.clamp(c.volume / avgVol, 0.2, 6.0)
        val dirSign = if (c.close >= c.open) 1.0 else -1.0
        val rvolMag = if (rvol <= 2.6) {
            IndicatorMath.clamp((rvol - 1.0) / 1.4, -0.4, 1.0)
        } else {
            max(-0.2, 1.0 - (rvol - 2.6) * 0.5)
        }
        val x7 = rvolMag * dirSign

        // x8: Short-window Chaikin Money Flow (10 bars)
        var mfv = 0.0
        var vs = 0.0
        for (j in max(0, idx - 9)..idx) {
            val b = bars[j]
            val mfm = ((b.close - b.low) - (b.high - b.close)) / b.range
            mfv += mfm * b.volume
            vs += b.volume
        }
        val shortCmf = if (vs > 1e-9) mfv / vs else 0.0
        val x8 = IndicatorMath.clamp(shortCmf * 2.5, -1.0, 1.0)

        // x9: Overextension & counter-BTC exhaustion risk (skip counter-BTC term when BTC unavailable)
        val move3Atr = if (idx >= 3) abs(price - bars[idx - 3].close) / a else 0.0
        val counterBtc = if (hasBtcTrend && btcTrend < -0.02 && (price - ema20[idx]) / a > 0.4) 0.5 else 0.0
        val x9 = IndicatorMath.clamp(max(0.0, (move3Atr - 2.8) / 2.5) * 0.5 + counterBtc, 0.0, 1.0)

        return doubleArrayOf(x0, x1, x2, x3, x4, x5, x6, x7, x8, x9)
    }

    data class RadarScoreOutput(
        val pumpProb: Double,
        val dumpProb: Double,
        val pumpScore0To100: Double,
        val dumpScore0To100: Double,
        val features: DoubleArray,
        val featuresCsv: String
    )

    fun scoreLatest(
        closedBars: List<Candle>,
        model: RadarModelState,
        btcTrend: Double = Double.NaN
    ): RadarScoreOutput {
        val closes = closedBars.map { it.close }
        val atr = IndicatorMath.atr(closedBars, 14)
        val rsi = IndicatorMath.rsi(closes, 14)
        val bb = IndicatorMath.bollinger(closes, 20, 2.0)
        val kc = IndicatorMath.keltner(closedBars, 20, 1.5)
        val macd = IndicatorMath.macd(closes)
        val vwap = IndicatorMath.rollingVwap(closedBars, min(48, closedBars.size))
        val ema20 = IndicatorMath.ema(closes, min(20, max(10, closedBars.size - 5)))
        val ema50 = IndicatorMath.ema(closes, min(50, max(15, closedBars.size - 5)))
        val ema200 = if (closedBars.size >= 200 && StrictIndicatorMath.ema(closes, 200).isValid) {
            IndicatorMath.ema(closes, 200)
        } else emptyList()

        val feats = extractRadarFeatures(
            bars = closedBars,
            idx = closedBars.lastIndex,
            atr = atr,
            rsi = rsi,
            bb = bb,
            kc = kc,
            macdHist = macd.histogram,
            vwap = vwap,
            ema20 = ema20,
            ema50 = ema50,
            ema200 = ema200,
            btcTrend = btcTrend
        )
        val stdFeats = standardizeRadarFeatures(feats, model.featureMeans, model.featureStds)
        val pProb = predict(model.pumpWeights, stdFeats)
        val dProb = predict(model.dumpWeights, stdFeats)
        val csv = feats.joinToString(",") { if (it.isFinite()) "%.4f".format(Locale.US, it) else "NaN" }
        return RadarScoreOutput(
            pumpProb = pProb,
            dumpProb = dProb,
            pumpScore0To100 = pProb * 100.0,
            dumpScore0To100 = dProb * 100.0,
            features = feats,
            featuresCsv = csv
        )
    }

    internal fun standardizeRadarFeatures(
        feats: DoubleArray,
        means: List<Double>,
        stds: List<Double>
    ): DoubleArray {
        if (means.size != feats.size || stds.size != feats.size) {
            return DoubleArray(feats.size) { j -> if (feats[j].isFinite()) feats[j] else 0.0 }
        }
        return DoubleArray(feats.size) { j ->
            val v = feats[j]
            // Unavailable feature (NaN) contributes zero deviation after standardization.
            if (!v.isFinite()) return@DoubleArray 0.0
            val m = means[j].takeIf { it.isFinite() } ?: 0.0
            val sd = (stds[j].takeIf { it.isFinite() } ?: 1.0).coerceAtLeast(1e-4)
            if (m == 0.0 && sd == 1.0) v
            else ((v - m) / sd).coerceIn(-4.0, 4.0)
        }
    }

    internal fun extractTimeframeCode(bucketOrKey: String): String {
        val u = bucketOrKey.uppercase(Locale.US)
        val tfRegex = Regex("(^|[|_])(15M|1H|4H|1D|1W)($|[|_])")
        return tfRegex.find(u)?.groupValues?.getOrNull(2) ?: "UNKNOWN"
    }

    internal fun inferExpiryHoursFromBucket(bucketOrKey: String): Double {
        return when (extractTimeframeCode(bucketOrKey)) {
            "15M" -> 12.0
            "1H" -> 24.0
            "4H" -> 48.0
            "1D" -> 120.0
            "1W" -> 336.0
            else -> 36.0
        }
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
        val pumpStopped: Boolean,
        val dumpStopped: Boolean,
        val pumpBarrierRetPct: Double,
        val dumpBarrierRetPct: Double,
        val fwdRetPct: Double
    )

    /**
     * Walk-Forward ATR-Normalized Radar Trainer isolated per timeframe.
     * Enforces exact BTC timestamp alignment (no 0.0 fallback), Purge gaps, and 200 OOS trades/side + PF >= 1.50.
     */
    fun trainWalkForward(
        symbolSeriesMap: Map<String, List<Candle>>,
        btcBars: List<Candle>?,
        timeframe: String = "4h",
        onProgress: ((Float, String) -> Unit)? = null
    ): RadarModelState {
        val normTf = normalizeTimeframe(timeframe)
        val baseline = defaultModelState(normTf)
        val samples = mutableListOf<RadarSample>()

        val btcTrendByTime = btcBars?.filter {
            it.timeSec > 0L && it.close.isFinite() && it.close > 0.0
        }?.distinctBy { it.timeSec }?.sortedBy { it.timeSec }?.takeIf { it.size >= 50 }?.let { b ->
            val closes = b.map { it.close }
            val ema50 = IndicatorMath.ema(closes, 50)
            val m = HashMap<Long, Double>(b.size)
            for (i in 49 until b.size) {
                val e = ema50[i]
                if (e.isFinite() && e > 0.0) {
                    m[b[i].timeSec] = (b[i].close - e) / e
                }
            }
            m
        } ?: emptyMap()

        val entries = symbolSeriesMap.entries.toList()
        var symCount = 0
        var btcValidCount = 0
        entries.forEachIndexed { idxSym, (sym, rawBars) ->
            onProgress?.invoke(
                0.05f + 0.55f * (idxSym.toFloat() / max(1, entries.size)),
                "اسکن الگوی رادار ($normTf) برای $sym (${idxSym + 1}/${entries.size})..."
            )
            val bars = rawBars.filter {
                it.timeSec > 0L && it.open.isFinite() && it.high.isFinite() && it.low.isFinite() &&
                    it.close.isFinite() && it.close > 0.0 && it.high >= it.low && it.volume.isFinite() && it.volume >= 0.0
            }.distinctBy { it.timeSec }.sortedBy { it.timeSec }
            if (bars.size < 90) return@forEachIndexed
            symCount++
            val closes = bars.map { it.close }
            val atr = IndicatorMath.atr(bars, 14)
            val rsi = IndicatorMath.rsi(closes, 14)
            val bb = IndicatorMath.bollinger(closes, 20, 2.0)
            val kc = IndicatorMath.keltner(bars, 20, 1.5)
            val macd = IndicatorMath.macd(closes)
            val vwap = IndicatorMath.rollingVwap(bars, min(48, bars.size))
            val ema20 = IndicatorMath.ema(closes, min(20, max(10, bars.size - 5)))
            val ema50 = IndicatorMath.ema(closes, min(50, max(15, bars.size - 5)))
            val ema200 = if (bars.size >= 200 && StrictIndicatorMath.ema(closes, 200).isValid) {
                IndicatorMath.ema(closes, 200)
            } else emptyList()

            val horizon = 6
            for (i in 35 until (bars.size - horizon - 1) step 2) {
                val entry = bars[i].close
                val a = atr[i].coerceAtLeast(entry * 0.004)
                var pumpHit = false
                var pumpStopped = false
                var dumpHit = false
                var dumpStopped = false

                for (j in (i + 1)..(i + horizon)) {
                    val b = bars[j]
                    if (!pumpHit && !pumpStopped) {
                        if (b.low <= entry - a * 1.4) pumpStopped = true
                        else if (b.high >= entry + a * 1.6) pumpHit = true
                    }
                    if (!dumpHit && !dumpStopped) {
                        if (b.high >= entry + a * 1.4) dumpStopped = true
                        else if (b.low <= entry - a * 1.6) dumpHit = true
                    }
                }
                val btcTrendVal = btcTrendByTime[bars[i].timeSec] ?: Double.NaN
                if (btcTrendVal.isFinite()) btcValidCount++
                val feats = extractRadarFeatures(
                    bars = bars,
                    idx = i,
                    atr = atr,
                    rsi = rsi,
                    bb = bb,
                    kc = kc,
                    macdHist = macd.histogram,
                    vwap = vwap,
                    ema20 = ema20,
                    ema50 = ema50,
                    ema200 = ema200,
                    btcTrend = btcTrendVal
                )
                val fwdRet = ((bars[i + horizon].close - entry) / entry.coerceAtLeast(1e-9)) * 100.0
                val tpPct = ((a * 1.6) / entry.coerceAtLeast(1e-9)) * 100.0
                val slPct = ((a * 1.4) / entry.coerceAtLeast(1e-9)) * 100.0
                val pumpBarrierRet = when {
                    pumpHit -> tpPct
                    pumpStopped -> -slPct
                    else -> fwdRet
                }
                val dumpBarrierRet = when {
                    dumpHit -> tpPct
                    dumpStopped -> -slPct
                    else -> -fwdRet
                }
                samples.add(
                    RadarSample(
                        timeSec = bars[i].timeSec,
                        features = feats,
                        pumpHit = pumpHit,
                        dumpHit = dumpHit,
                        pumpStopped = pumpStopped,
                        dumpStopped = dumpStopped,
                        pumpBarrierRetPct = pumpBarrierRet,
                        dumpBarrierRetPct = dumpBarrierRet,
                        fwdRetPct = fwdRet
                    )
                )
            }
        }

        if (samples.size < 120) {
            return insufficientValidationState(
                baseline = baseline,
                symCount = symCount,
                totalSamples = samples.size,
                reasonFa = "تعداد نمونه‌های آموزشی رادار $normTf (${samples.size}) برای تفکیک Purged Walk-Forward کافی نیست (حداقل ۱۲۰).",
                btcValidSamplesCount = btcValidCount
            )
        }
        samples.sortBy { it.timeSec }

        val distinctTimes = samples.map { it.timeSec }.distinct().sorted()
        val medianStepSec = if (distinctTimes.size >= 3) {
            val diffs = (1 until distinctTimes.size)
                .map { distinctTimes[it] - distinctTimes[it - 1] }
                .filter { it > 0L }
                .sorted()
            diffs.getOrElse(diffs.size / 2) { 14_400L }
        } else 14_400L
        val purgeGapSec = medianStepSec * 6L

        val trainEndTarget = (samples.size * 0.60).toInt().coerceIn(50, samples.size - 30)
        val trainEndTime = samples[trainEndTarget - 1].timeSec
        val trainEnd = (samples.indexOfLast { it.timeSec <= trainEndTime } + 1)
            .coerceIn(50, samples.size - 30)
        val train = samples.subList(0, trainEnd)

        // Strict Purged boundary for Validation — NO unpurged fallback!
        val purgedValStart = samples.indexOfFirst { it.timeSec >= train.last().timeSec + purgeGapSec }
        if (purgedValStart !in trainEnd..(samples.size - 30)) {
            return insufficientValidationState(
                baseline = baseline,
                symCount = symCount,
                totalSamples = samples.size,
                reasonFa = "فاصله Purge معتبر بین Train و Validation رادار ($normTf) در دسترس نیست (fail-closed).",
                btcValidSamplesCount = btcValidCount
            )
        }
        val valStart = purgedValStart

        val remaining = samples.size - valStart
        val valEndTarget = (valStart + (remaining * 0.50).toInt()).coerceIn(valStart + 15, samples.size - 15)
        val valEndTime = samples[valEndTarget - 1].timeSec
        val valEnd = (samples.indexOfLast { it.timeSec <= valEndTime } + 1)
            .coerceIn(valStart + 15, samples.size - 15)
        val valSet = samples.subList(valStart, valEnd)

        // Strict Purged boundary for Test — NO unpurged fallback!
        val purgedTestStart = samples.indexOfFirst { it.timeSec >= valSet.last().timeSec + purgeGapSec }
        if (purgedTestStart !in valEnd..(samples.size - 15)) {
            return insufficientValidationState(
                baseline = baseline,
                symCount = symCount,
                totalSamples = samples.size,
                reasonFa = "فاصله Purge معتبر بین Validation و Test رادار ($normTf) در دسترس نیست (fail-closed).",
                validationSamples = valSet.size,
                btcValidSamplesCount = btcValidCount
            )
        }
        val testStart = purgedTestStart
        val test = samples.subList(testStart, samples.size)

        // Compute feature scaling strictly on finite values in train split (zero leakage into Val/Test)
        val dim = 10
        val means = DoubleArray(dim)
        val stds = DoubleArray(dim)
        for (j in 0 until dim) {
            val finiteVals = train.map { it.features[j] }.filter { it.isFinite() }
            val m = if (finiteVals.isNotEmpty()) finiteVals.average() else 0.0
            val v = if (finiteVals.size >= 2) finiteVals.map { (it - m) * (it - m) }.average() else 1.0
            means[j] = m
            stds[j] = sqrt(v).coerceAtLeast(1e-4)
        }
        val meansList = means.toList()
        val stdsList = stds.toList()
        val trainStd = train.map { it.copy(features = standardizeRadarFeatures(it.features, meansList, stdsList)) }
        val valStd = valSet.map { it.copy(features = standardizeRadarFeatures(it.features, meansList, stdsList)) }
        val testStd = test.map { it.copy(features = standardizeRadarFeatures(it.features, meansList, stdsList)) }

        onProgress?.invoke(0.70f, "آموزش وزن‌های پامپ و دامپ ($normTf) روی ${train.size} نمونه Train...")
        val pumpW = fitCalibrated(trainStd, { if (it.pumpHit) 1.0 else 0.0 }, baseline.pumpWeights)
        val dumpW = fitCalibrated(trainStd, { if (it.dumpHit) 1.0 else 0.0 }, baseline.dumpWeights)

        onProgress?.invoke(0.82f, "انتخاب آستانه روی ${valSet.size} نمونه Validation (بدون لوک‌اهد)...")
        val pThr = selectThresholdOnValidation(valStd, pumpW, true)
        val dThr = selectThresholdOnValidation(valStd, dumpW, false)

        onProgress?.invoke(0.90f, "ارزیابی خالص Out-Of-Sample روی ${test.size} نمونه آینده...")
        val (pPrec, pPf, pCnt) = evaluateOosAtThreshold(testStd, pumpW, true, pThr)
        val (dPrec, dPf, dCnt) = evaluateOosAtThreshold(testStd, dumpW, false, dThr)

        val testProbs = mutableListOf<Double>()
        val testLabels = mutableListOf<Double>()
        for (s in testStd) {
            testProbs.add(predict(pumpW, s.features))
            testLabels.add(if (s.pumpHit) 1.0 else 0.0)
            testProbs.add(predict(dumpW, s.features))
            testLabels.add(if (s.dumpHit) 1.0 else 0.0)
        }
        val brier = HistoricalBrainEngine.computeBrierScore(testProbs, testLabels)
        val logLoss = HistoricalBrainEngine.computeLogLoss(testProbs, testLabels)
        val ece = HistoricalBrainEngine.computeEce(testProbs, testLabels)

        val lifts = RADAR_FEATURE_NAMES_FA.mapIndexed { i, name ->
            val hi = testStd.filter { it.features[i] > 0.25 }
            val lo = testStd.filter { it.features[i] <= 0.25 }
            val lift = if (hi.size >= 10 && lo.size >= 10) {
                (hi.count { it.pumpHit }.toDouble() / hi.size - lo.count { it.pumpHit }.toDouble() / lo.size) * 100.0
            } else Double.NaN
            RadarFeatureLift(i, name, pumpW.weights[i], dumpW.weights[i], lift)
        }

        val rejectionReasons = mutableListOf<String>()
        val totalOosTrades = pCnt + dCnt
        if (totalOosTrades < MIN_VALIDATED_OOS_TRADES) {
            rejectionReasons.add("تعداد کل معاملات خارج از نمونه رادار $normTf ($totalOosTrades) کمتر از حداقل ($MIN_VALIDATED_OOS_TRADES) است.")
        }
        if (pCnt < MIN_VALIDATED_OOS_TRADES_PER_SIDE) {
            rejectionReasons.add("معاملات OOS پامپ ($pCnt) کمتر از حداقل ($MIN_VALIDATED_OOS_TRADES_PER_SIDE) است.")
        }
        if (dCnt < MIN_VALIDATED_OOS_TRADES_PER_SIDE) {
            rejectionReasons.add("معاملات OOS دامپ ($dCnt) کمتر از حداقل ($MIN_VALIDATED_OOS_TRADES_PER_SIDE) است.")
        }
        if (!pPf.isFinite() || pPf < MIN_VALIDATED_PROFIT_FACTOR) {
            rejectionReasons.add("PF پامپ (${if (pPf.isFinite()) "%.2f".format(pPf) else "نامشخص"}) کمتر از حد پذیرش $MIN_VALIDATED_PROFIT_FACTOR است.")
        }
        if (!dPf.isFinite() || dPf < MIN_VALIDATED_PROFIT_FACTOR) {
            rejectionReasons.add("PF دامپ (${if (dPf.isFinite()) "%.2f".format(dPf) else "نامشخص"}) کمتر از حد پذیرش $MIN_VALIDATED_PROFIT_FACTOR است.")
        }
        if (!pPrec.isFinite() || !dPrec.isFinite() || !brier.isFinite()) {
            rejectionReasons.add("معیارهای ارزیابی خارج از نمونه کامل/متناهی نیستند.")
        }

        val promoted = rejectionReasons.isEmpty()
        val isExploratory = !promoted && (pCnt >= EXPLORATORY_MIN_OOS_TRADES_PER_SIDE || dCnt >= EXPLORATORY_MIN_OOS_TRADES_PER_SIDE)
        val validationStatus = if (promoted) "VALIDATED_PURGED_OOS" else "INSUFFICIENT_VALIDATION"
        val isCalibrated = false
        val ts = System.currentTimeMillis()
        val newModelId = modelIdFor(normTf, "WF-${ts / 1000L}")
        val provenance = "LIVE_WALK_FORWARD_${normTf.uppercase(Locale.US)}_${symCount}SYM_${distinctTimes.size}TS_BTC${btcValidCount}"

        onProgress?.invoke(1.0f, if (promoted) "آموزش رادار $normTf تأیید شد (≥200 معامله/جهت و PF ≥ 1.50)." else "مدل رادار $normTf در وضعیت INSUFFICIENT_VALIDATION باقی ماند.")
        return RadarModelState(
            version = "V7.1-${normTf.uppercase(Locale.US)}-WF-${ts / 1000L}",
            pumpWeights = pumpW,
            dumpWeights = dumpW,
            featureLifts = lifts,
            metrics = RadarMetrics(
                totalSamples = train.size + valSet.size + test.size,
                symbolsTrained = symCount,
                oosPumpPrecision = pPrec,
                oosDumpPrecision = dPrec,
                oosPumpProfitFactor = pPf,
                oosDumpProfitFactor = dPf,
                pumpThreshold = pThr,
                dumpThreshold = dThr,
                atrNormalized = true,
                trainedAtMs = ts,
                brierScore = brier,
                logLoss = logLoss,
                calibrationErrorEce = ece,
                validationSamples = valSet.size,
                testSamples = test.size,
                isCalibrated = isCalibrated,
                championPromoted = promoted,
                validationStatus = validationStatus,
                datasetProvenance = provenance,
                purgedSplitVerified = true,
                oosPumpTradeCount = pCnt,
                oosDumpTradeCount = dCnt,
                rejectionReasonsFa = rejectionReasons,
                timeframe = normTf,
                modelId = newModelId,
                resolvedTradesCount = totalOosTrades,
                unresolvedTradesCount = (test.size - totalOosTrades).coerceAtLeast(0),
                btcValidSamplesCount = btcValidCount,
                isExploratoryPreview = isExploratory
            ),
            featureMeans = meansList,
            featureStds = stdsList,
            isChampion = promoted,
            modelId = newModelId,
            timeframe = normTf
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

        // Adam optimizer with L2 shrinkage toward pre-trained 132-coin prior
        val lr = 0.035
        val l2 = 0.018
        val beta1 = 0.9
        val beta2 = 0.999
        val eps = 1e-8
        val mW = DoubleArray(d)
        val vW = DoubleArray(d)
        var mB = 0.0
        var vB = 0.0
        var b1Pow = 1.0
        var b2Pow = 1.0
        val n = samples.size.toDouble()

        for (ep in 1..150) {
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
            b1Pow *= beta1
            b2Pow *= beta2

            val gradB = gb / n + l2 * 2.0 * bias
            mB = beta1 * mB + (1.0 - beta1) * gradB
            vB = beta2 * vB + (1.0 - beta2) * gradB * gradB
            val mBHat = mB / (1.0 - b1Pow)
            val vBHat = vB / (1.0 - b2Pow)
            bias = IndicatorMath.clamp(bias - lr * mBHat / (sqrt(vBHat) + eps), -0.40, 0.40)

            for (j in 0 until d) {
                val gradW = gw[j] / n + l2 * (w[j] - prior.weights[j])
                mW[j] = beta1 * mW[j] + (1.0 - beta1) * gradW
                vW[j] = beta2 * vW[j] + (1.0 - beta2) * gradW * gradW
                val mHat = mW[j] / (1.0 - b1Pow)
                val vHat = vW[j] / (1.0 - b2Pow)
                w[j] = IndicatorMath.clamp(w[j] - lr * mHat / (sqrt(vHat) + eps), -1.8, 1.8)
            }
        }
        return LogisticWeights(bias, w.toList())
    }

    private fun selectThresholdOnValidation(
        valSet: List<RadarSample>,
        weights: LogisticWeights,
        isPump: Boolean
    ): Double {
        var bestThr = 0.58
        var bestScore = -999.0

        for (thr in listOf(0.54, 0.57, 0.60, 0.63)) {
            var cnt = 0; var hits = 0; var gw = 0.0; var gl = 0.0
            for (s in valSet) {
                val p = predict(weights, s.features)
                if (p >= thr) {
                    cnt++
                    val hit = if (isPump) {
                        s.pumpHit || (!s.pumpStopped && s.fwdRetPct > 0.4)
                    } else {
                        s.dumpHit || (!s.dumpStopped && s.fwdRetPct < -0.4)
                    }
                    if (hit) hits++
                    val r = (if (isPump) s.pumpBarrierRetPct else s.dumpBarrierRetPct) - ExecutionCostPolicy.DEFAULT_ROUND_TRIP_COST_PCT
                    if (r > 0) gw += r else gl += abs(r)
                }
            }
            if (cnt >= 5) {
                val prec = hits.toDouble() / cnt
                val pf = if (gl > 1e-6) (gw / gl).coerceAtMost(9.0) else Double.NaN
                val pfComponent = if (pf.isFinite()) min(pf, 3.0) * 0.15 else 0.0
                val obj = prec * 0.6 + pfComponent
                if (obj > bestScore) {
                    bestScore = obj; bestThr = thr
                }
            }
        }
        return bestThr
    }

    private fun evaluateOosAtThreshold(
        test: List<RadarSample>,
        weights: LogisticWeights,
        isPump: Boolean,
        threshold: Double
    ): Triple<Double, Double, Int> {
        var cnt = 0; var hits = 0; var gw = 0.0; var gl = 0.0
        for (s in test) {
            val p = predict(weights, s.features)
            if (p >= threshold) {
                cnt++
                val hit = if (isPump) {
                    s.pumpHit || (!s.pumpStopped && s.fwdRetPct > 0.4)
                } else {
                    s.dumpHit || (!s.dumpStopped && s.fwdRetPct < -0.4)
                }
                if (hit) hits++
                val r = (if (isPump) s.pumpBarrierRetPct else s.dumpBarrierRetPct) - ExecutionCostPolicy.DEFAULT_ROUND_TRIP_COST_PCT
                if (r > 0) gw += r else gl += abs(r)
            }
        }
        if (cnt == 0) return Triple(Double.NaN, Double.NaN, 0)
        val prec = hits.toDouble() / cnt
        val pf = if (gl > 1e-6) (gw / gl).coerceAtMost(99.0) else Double.NaN
        return Triple(prec, pf, cnt)
    }

    private data class SelfLearnSample(
        val symbol: String,
        val direction: SignalDirection,
        val timeframe: String,
        val label: Double,
        val features: DoubleArray,
        val openedAtMs: Long,
        val resolvedAtMs: Long
    )

    private data class DirectionUpdateOutcome(
        val weights: LogisticWeights,
        val updated: Boolean,
        val reasonFa: String
    )

    /**
     * Checks ALL open introduced/radar episodes against current live prices (+ optional intra-period extremes)
     * and delegates independent self-learning checks (data quality, per-direction sample floor,
     * symbol diversity, timeframe separation, and strict chronological OOS holdout validation).
     */
    fun resolveAndSelfLearn(
        openEpisodes: List<RadarEpisode>,
        livePriceMap: Map<String, Double>,
        currentModel: RadarModelState,
        nowMs: Long = System.currentTimeMillis(),
        minResolvedForUpdate: Int = DEFAULT_MIN_SELF_LEARN_PER_DIRECTION,
        barExtremesMap: Map<String, Pair<Double, Double>> = emptyMap()
    ): Pair<List<RadarEpisode>, RadarModelState> {
        val (episodes, report) = resolveAndSelfLearnDetailed(
            openEpisodes = openEpisodes,
            livePriceMap = livePriceMap,
            currentModel = currentModel,
            nowMs = nowMs,
            minResolvedForUpdate = minResolvedForUpdate,
            barExtremesMap = barExtremesMap
        )
        return episodes to report.updatedModel
    }

    fun resolveAndSelfLearnDetailed(
        openEpisodes: List<RadarEpisode>,
        livePriceMap: Map<String, Double>,
        currentModel: RadarModelState,
        nowMs: Long = System.currentTimeMillis(),
        minResolvedForUpdate: Int = DEFAULT_MIN_SELF_LEARN_PER_DIRECTION,
        barExtremesMap: Map<String, Pair<Double, Double>> = emptyMap()
    ): Pair<List<RadarEpisode>, com.stormsignal.app.domain.model.RadarSelfLearnReport> {
        val checkedEpisodes = mutableListOf<RadarEpisode>()
        val cleanSamples = mutableListOf<SelfLearnSample>()
        var resolvedEpisodesCount = 0
        var rejectedDataQualityCount = 0

        for (ep in openEpisodes) {
            val livePrice = livePriceMap[ep.symbol] ?: continue
            if (!ep.entryPrice.isFinite() || ep.entryPrice <= 0.0 || !livePrice.isFinite() || livePrice <= 0.0) {
                rejectedDataQualityCount++
                continue
            }

            val extremes = barExtremesMap[ep.symbol]
            val periodLow = if (extremes != null && extremes.first.isFinite() && extremes.first > 0.0) {
                minOf(livePrice, extremes.first)
            } else livePrice
            val periodHigh = if (extremes != null && extremes.second.isFinite() && extremes.second > 0.0) {
                maxOf(livePrice, extremes.second)
            } else livePrice

            val rawRetPct = ((livePrice - ep.entryPrice) / ep.entryPrice) * 100.0
            val dirRetPct = if (ep.direction == SignalDirection.SHORT) -rawRetPct else rawRetPct
            val favExtPct = if (ep.direction == SignalDirection.SHORT) {
                ((ep.entryPrice - periodLow) / ep.entryPrice) * 100.0
            } else {
                ((periodHigh - ep.entryPrice) / ep.entryPrice) * 100.0
            }
            val advExtPct = if (ep.direction == SignalDirection.SHORT) {
                ((ep.entryPrice - periodHigh) / ep.entryPrice) * 100.0
            } else {
                ((periodLow - ep.entryPrice) / ep.entryPrice) * 100.0
            }

            val feePct = ExecutionCostPolicy.DEFAULT_ROUND_TRIP_COST_PCT
            val netRetPct = dirRetPct - feePct
            val targetPct = max(1.8, ep.atrPctAtEntry * 1.6)
            val stopPct = max(1.2, ep.atrPctAtEntry * 1.4)
            val elapsedMs = max(0L, nowMs - ep.openedAtMs)
            val ageHours = elapsedMs / 3_600_000.0
            val tfCode = extractTimeframeCode("${ep.bucket}|${ep.episodeKey}")
            val expiryHours = inferExpiryHoursFromBucket("${ep.bucket}|${ep.episodeKey}")

            val newMfe = maxOf(ep.mfePct, ep.peakReturnPct ?: 0.0, dirRetPct, favExtPct)
            val newMae = minOf(ep.maePct, dirRetPct, advExtPct)

            val explicitStop = ep.stopPrice > 0.0 && when (ep.direction) {
                SignalDirection.LONG -> periodLow <= ep.stopPrice
                SignalDirection.SHORT -> periodHigh >= ep.stopPrice
                else -> false
            }
            val explicitTp2Hit = !explicitStop && ep.tp2Price > 0.0 && when (ep.direction) {
                SignalDirection.LONG -> periodHigh >= ep.tp2Price
                SignalDirection.SHORT -> periodLow <= ep.tp2Price
                else -> false
            }
            val explicitTp1Hit = !explicitStop && ep.targetPrice > 0.0 && when (ep.direction) {
                SignalDirection.LONG -> periodHigh >= ep.targetPrice
                SignalDirection.SHORT -> periodLow <= ep.targetPrice
                else -> false
            }

            val (outcome, reason) = when {
                explicitStop -> "MISS" to "SL_HIT"
                explicitTp2Hit -> "HIT" to "TP2_HIT"
                explicitTp1Hit -> "HIT" to "TP1_HIT"
                ep.stopPrice <= 0.0 && advExtPct <= -stopPct -> "MISS" to "ATR_STOP_HIT"
                ep.targetPrice <= 0.0 && favExtPct >= targetPct -> "HIT" to "ATR_TARGET_HIT"
                ageHours >= expiryHours -> {
                    if (netRetPct > 0.0) "HIT" to "TIME_EXPIRY_WIN"
                    else "MISS" to "TIME_EXPIRY_LOSS"
                }
                else -> "OPEN" to ""
            }

            val updatedEp = if (outcome != "OPEN") {
                ep.copy(
                    resolvedAtMs = nowMs,
                    resolvedPrice = livePrice,
                    realizedReturnPct = dirRetPct,
                    outcome = outcome,
                    lastCheckedPrice = livePrice,
                    lastCheckedAtMs = nowMs,
                    peakReturnPct = newMfe,
                    mfePct = newMfe,
                    maePct = newMae,
                    netReturnAfterFeePct = netRetPct,
                    timeToResolutionMs = elapsedMs,
                    resolutionReason = reason
                )
            } else {
                ep.copy(
                    realizedReturnPct = dirRetPct,
                    lastCheckedPrice = livePrice,
                    lastCheckedAtMs = nowMs,
                    peakReturnPct = newMfe,
                    mfePct = newMfe,
                    maePct = newMae,
                    netReturnAfterFeePct = netRetPct
                )
            }
            checkedEpisodes.add(updatedEp)

            if (outcome != "OPEN") {
                resolvedEpisodesCount++
                val feats = ep.featuresCsv.split(",").mapNotNull { it.trim().toDoubleOrNull() }
                val featuresValid = feats.size == currentModel.pumpWeights.weights.size &&
                    feats.all { it.isFinite() && abs(it) <= 10.0 }
                val priceReturnValid = dirRetPct.isFinite() && abs(dirRetPct) <= 150.0
                val timingValid = elapsedMs > 0L && nowMs >= ep.openedAtMs
                val timeframeValid = tfCode != "UNKNOWN"
                val directionValid = ep.direction == SignalDirection.LONG || ep.direction == SignalDirection.SHORT

                if (!featuresValid || !priceReturnValid || !timingValid || !timeframeValid || !directionValid) {
                    rejectedDataQualityCount++
                } else {
                    val y = if (outcome == "HIT") 1.0 else 0.0
                    cleanSamples.add(
                        SelfLearnSample(
                            symbol = ep.symbol,
                            direction = ep.direction,
                            timeframe = tfCode,
                            label = y,
                            features = standardizeRadarFeatures(feats.toDoubleArray(), currentModel.featureMeans, currentModel.featureStds),
                            openedAtMs = ep.openedAtMs,
                            resolvedAtMs = updatedEp.resolvedAtMs ?: nowMs
                        )
                    )
                }
            }
        }

        val longClean = cleanSamples.filter { it.direction == SignalDirection.LONG }
        val shortClean = cleanSamples.filter { it.direction == SignalDirection.SHORT }
        val tfCounts = cleanSamples.groupingBy { it.timeframe }.eachCount()

        val minRequired = minResolvedForUpdate.coerceAtLeast(10)
        val pumpOutcome = evaluateDirectionSelfLearn(
            dirLabelFa = "LONG/پامپ",
            samples = longClean,
            currentWeights = currentModel.pumpWeights,
            minPerDirection = minRequired
        )
        val dumpOutcome = evaluateDirectionSelfLearn(
            dirLabelFa = "SHORT/دامپ",
            samples = shortClean,
            currentWeights = currentModel.dumpWeights,
            minPerDirection = minRequired
        )

        val statusSummary = "پامپ: ${pumpOutcome.reasonFa} | دامپ: ${dumpOutcome.reasonFa}" +
            (if (rejectedDataQualityCount > 0) " · رد کیفیت داده: $rejectedDataQualityCount" else "")

        val anyUpdated = pumpOutcome.updated || dumpOutcome.updated
        val updatedModel = if (anyUpdated) {
            currentModel.copy(
                pumpWeights = pumpOutcome.weights,
                dumpWeights = dumpOutcome.weights,
                previousPumpWeights = currentModel.pumpWeights,
                previousDumpWeights = currentModel.dumpWeights,
                metrics = currentModel.metrics.copy(
                    trainedAtMs = nowMs,
                    lastSelfLearnStatusFa = statusSummary,
                    lastSelfLearnRejectedCount = rejectedDataQualityCount,
                    lastAppliedMaxWeightDeltaPct = MAX_WEIGHT_DELTA_RATIO * 100.0
                )
            )
        } else {
            currentModel.copy(
                metrics = currentModel.metrics.copy(
                    lastSelfLearnStatusFa = statusSummary,
                    lastSelfLearnRejectedCount = rejectedDataQualityCount
                )
            )
        }

        val finalModel = if (anyUpdated) updatedModel else currentModel
        val report = com.stormsignal.app.domain.model.RadarSelfLearnReport(
            checkedEpisodes = checkedEpisodes.size,
            resolvedEpisodes = resolvedEpisodesCount,
            cleanLongSamples = longClean.size,
            cleanShortSamples = shortClean.size,
            rejectedDataQualityCount = rejectedDataQualityCount,
            pumpUpdated = pumpOutcome.updated,
            dumpUpdated = dumpOutcome.updated,
            pumpReasonFa = pumpOutcome.reasonFa,
            dumpReasonFa = dumpOutcome.reasonFa,
            timeframeCounts = tfCounts,
            updatedModel = finalModel
        )
        return checkedEpisodes to report
    }

    private fun evaluateDirectionSelfLearn(
        dirLabelFa: String,
        samples: List<SelfLearnSample>,
        currentWeights: LogisticWeights,
        minPerDirection: Int
    ): DirectionUpdateOutcome {
        if (samples.isEmpty()) {
            return DirectionUpdateOutcome(currentWeights, false, "نمونه تمیز $dirLabelFa وجود ندارد")
        }

        // Separate by timeframe so 15M noise is never pooled with 1D/1W swings
        val bestCohortEntry = samples.groupBy { it.timeframe }.maxByOrNull { it.value.size }
            ?: return DirectionUpdateOutcome(currentWeights, false, "تفکیک تایم‌فریم نامعتبر است")
        val tf = bestCohortEntry.key
        val cohort = bestCohortEntry.value.sortedWith(compareBy<SelfLearnSample> { it.resolvedAtMs }.thenBy { it.openedAtMs })

        if (cohort.size < minPerDirection) {
            return DirectionUpdateOutcome(
                currentWeights,
                false,
                "نمونه تمیز $tf ناکافی (${cohort.size}/$minPerDirection)"
            )
        }

        val distinctSymbols = cohort.map { it.symbol }.distinct().size
        val minSymbols = min(MIN_SELF_LEARN_DISTINCT_SYMBOLS, max(2, minPerDirection / 4))
        if (distinctSymbols < minSymbols) {
            return DirectionUpdateOutcome(
                currentWeights,
                false,
                "تنوع نماد در $tf ناکافی ($distinctSymbols/$minSymbols نماد)"
            )
        }

        // Chronological 70% Train / 30% unseen OOS Holdout split
        val holdoutCount = max(5, (cohort.size * 0.30).toInt())
        val trainCount = cohort.size - holdoutCount
        if (trainCount < 5 || holdoutCount < 5) {
            return DirectionUpdateOutcome(currentWeights, false, "داده کافی برای تفکیک Train/OOS در $tf وجود ندارد")
        }
        val trainSplit = cohort.subList(0, trainCount)
        val oosHoldout = cohort.subList(trainCount, cohort.size)

        // Require non-degenerate temporal ordering between train and holdout
        val hasTemporalSpread = oosHoldout.last().resolvedAtMs > trainSplit.first().resolvedAtMs &&
            (oosHoldout.first().openedAtMs >= trainSplit.first().openedAtMs)
        if (!hasTemporalSpread || trainSplit.last().resolvedAtMs > oosHoldout.first().resolvedAtMs) {
            return DirectionUpdateOutcome(
                currentWeights,
                false,
                "تفکیک زمانی معتبر برای ارزیابی OOS در $tf برقرار نیست"
            )
        }

        // Train candidate ONLY on the 70% train split with L2 shrinkage toward current weights
        val w = currentWeights.weights.toDoubleArray()
        var bias = currentWeights.bias
        val step = 0.015
        val l2Shrink = 0.025
        for (s in trainSplit) {
            val p = predict(LogisticWeights(bias, w.toList()), s.features)
            val err = p - s.label
            bias = IndicatorMath.clamp(bias - step * (err + l2Shrink * (bias - currentWeights.bias)), -0.4, 0.4)
            for (j in w.indices) {
                w[j] = IndicatorMath.clamp(w[j] - step * (err * s.features[j] + l2Shrink * (w[j] - currentWeights.weights[j])), -1.8, 1.8)
            }
        }
        val cappedWeights = applyMaxWeightDeltaCap(currentWeights.weights, w.toList(), MAX_WEIGHT_DELTA_RATIO)
        val maxBiasStep = max(abs(currentWeights.bias) * MAX_WEIGHT_DELTA_RATIO, MIN_ABS_WEIGHT_STEP)
        val cappedBias = IndicatorMath.clamp(bias, currentWeights.bias - maxBiasStep, currentWeights.bias + maxBiasStep)
        val candidateWeights = LogisticWeights(cappedBias, cappedWeights)

        // Evaluate strictly on unseen 30% chronological OOS holdout (NEVER in-sample!)
        val prevProbs = oosHoldout.map { predict(currentWeights, it.features) }
        val newProbs = oosHoldout.map { predict(candidateWeights, it.features) }
        val labels = oosHoldout.map { it.label }

        val prevOosBrier = HistoricalBrainEngine.computeBrierScore(prevProbs, labels)
        val newOosBrier = HistoricalBrainEngine.computeBrierScore(newProbs, labels)
        val prevOosLogLoss = HistoricalBrainEngine.computeLogLoss(prevProbs, labels)
        val newOosLogLoss = HistoricalBrainEngine.computeLogLoss(newProbs, labels)
        val brierDelta = prevOosBrier - newOosBrier

        val improved = newOosBrier.isFinite() && prevOosBrier.isFinite() &&
            brierDelta >= MIN_SIGNIFICANT_BRIER_IMPROVEMENT &&
            newOosLogLoss.isFinite() && prevOosLogLoss.isFinite() &&
            newOosLogLoss <= prevOosLogLoss + 0.005

        return if (improved) {
            DirectionUpdateOutcome(
                candidateWeights,
                true,
                "به‌روزرسانی $tf تایید شد (ΔBrier=${"%.4f".format(brierDelta)}, سقف ۱۰٪)"
            )
        } else {
            DirectionUpdateOutcome(
                currentWeights,
                false,
                "بهبود معنادار Brier در OOS ($tf) مشاهده نشد (${"%.3f".format(prevOosBrier)}→${"%.3f".format(newOosBrier)})"
            )
        }
    }

    /**
     * Reconstructs an open episode's outcome across periods when the app was closed using historical candles.
     * - Entry is strictly the OPEN of the first bar after `openedAtMs`.
     * - When both TP and SL are touched inside the same bar, checks `ltfBars` if available; otherwise SL-first!
     * - Applies configurable round-trip cost (defaults to 0.25%).
     */
    fun backfillEpisodeFromHistory(
        episode: RadarEpisode,
        htfBars: List<Candle>,
        ltfBars: List<Candle> = emptyList(),
        roundTripCostPct: Double = ExecutionCostPolicy.DEFAULT_ROUND_TRIP_COST_PCT
    ): RadarEpisode {
        if (episode.outcome != "OPEN") return episode
        val issuedSec = episode.openedAtMs / 1000L
        val futureBars = htfBars.filter { it.timeSec > issuedSec && it.open.isFinite() && it.open > 0.0 }.sortedBy { it.timeSec }
        if (futureBars.isEmpty()) return episode

        val entry = futureBars.first().open
        val isLong = episode.direction == SignalDirection.LONG
        val tp1 = episode.targetPrice
        val tp2 = episode.tp2Price
        val sl = episode.stopPrice
        var mfe = episode.mfePct
        var mae = episode.maePct

        for (i in futureBars.indices) {
            val b = futureBars[i]
            val fav = if (isLong) ((b.high - entry) / entry) * 100.0 else ((entry - b.low) / entry) * 100.0
            val adv = if (isLong) ((b.low - entry) / entry) * 100.0 else ((entry - b.high) / entry) * 100.0
            if (fav > mfe) mfe = fav
            if (adv < mae) mae = adv

            val hitSl = sl > 0.0 && if (isLong) b.low <= sl else b.high >= sl
            val hitTp1 = tp1 > 0.0 && if (isLong) b.high >= tp1 else b.low <= tp1
            val hitTp2 = tp2 > 0.0 && if (isLong) b.high >= tp2 else b.low <= tp2

            if (hitSl && (hitTp1 || hitTp2)) {
                val nextBarStart = futureBars.getOrNull(i + 1)?.timeSec ?: Long.MAX_VALUE
                val subBars = ltfBars.filter { it.timeSec >= b.timeSec && it.timeSec < nextBarStart }.sortedBy { it.timeSec }
                var resolvedOutcome: String? = null
                var resolvedReason = ""
                var resolvedPx = sl
                var resolvedAtSec = b.timeSec
                for (sb in subBars) {
                    val sSl = sl > 0.0 && if (isLong) sb.low <= sl else sb.high >= sl
                    val sTp2 = tp2 > 0.0 && if (isLong) sb.high >= tp2 else sb.low <= tp2
                    val sTp1 = tp1 > 0.0 && if (isLong) sb.high >= tp1 else sb.low <= tp1
                    if (sSl) {
                        resolvedOutcome = "MISS"; resolvedReason = "SL_HIT"; resolvedPx = sl; resolvedAtSec = sb.timeSec; break
                    } else if (sTp2) {
                        resolvedOutcome = "HIT"; resolvedReason = "TP2_HIT"; resolvedPx = tp2; resolvedAtSec = sb.timeSec; break
                    } else if (sTp1) {
                        resolvedOutcome = "HIT"; resolvedReason = "TP1_HIT"; resolvedPx = tp1; resolvedAtSec = sb.timeSec; break
                    }
                }
                if (resolvedOutcome == null) {
                    resolvedOutcome = "MISS"; resolvedReason = "SL_HIT"; resolvedPx = sl; resolvedAtSec = b.timeSec
                }
                val rawRet = if (isLong) ((resolvedPx - entry) / entry) * 100.0 else ((entry - resolvedPx) / entry) * 100.0
                return episode.copy(
                    entryPrice = entry,
                    outcome = resolvedOutcome,
                    resolutionReason = resolvedReason,
                    resolvedPrice = resolvedPx,
                    resolvedAtMs = resolvedAtSec * 1000L,
                    realizedReturnPct = rawRet,
                    netReturnAfterFeePct = rawRet - roundTripCostPct,
                    mfePct = mfe,
                    maePct = mae,
                    peakReturnPct = mfe,
                    timeToResolutionMs = max(0L, resolvedAtSec * 1000L - episode.openedAtMs)
                )
            } else if (hitSl) {
                val rawRet = if (isLong) ((sl - entry) / entry) * 100.0 else ((entry - sl) / entry) * 100.0
                return episode.copy(
                    entryPrice = entry,
                    outcome = "MISS",
                    resolutionReason = "SL_HIT",
                    resolvedPrice = sl,
                    resolvedAtMs = b.timeSec * 1000L,
                    realizedReturnPct = rawRet,
                    netReturnAfterFeePct = rawRet - roundTripCostPct,
                    mfePct = mfe,
                    maePct = mae,
                    peakReturnPct = mfe,
                    timeToResolutionMs = max(0L, b.timeSec * 1000L - episode.openedAtMs)
                )
            } else if (hitTp2) {
                val rawRet = if (isLong) ((tp2 - entry) / entry) * 100.0 else ((entry - tp2) / entry) * 100.0
                return episode.copy(
                    entryPrice = entry,
                    outcome = "HIT",
                    resolutionReason = "TP2_HIT",
                    resolvedPrice = tp2,
                    resolvedAtMs = b.timeSec * 1000L,
                    realizedReturnPct = rawRet,
                    netReturnAfterFeePct = rawRet - roundTripCostPct,
                    mfePct = mfe,
                    maePct = mae,
                    peakReturnPct = mfe,
                    timeToResolutionMs = max(0L, b.timeSec * 1000L - episode.openedAtMs)
                )
            } else if (hitTp1) {
                val rawRet = if (isLong) ((tp1 - entry) / entry) * 100.0 else ((entry - tp1) / entry) * 100.0
                return episode.copy(
                    entryPrice = entry,
                    outcome = "HIT",
                    resolutionReason = "TP1_HIT",
                    resolvedPrice = tp1,
                    resolvedAtMs = b.timeSec * 1000L,
                    realizedReturnPct = rawRet,
                    netReturnAfterFeePct = rawRet - roundTripCostPct,
                    mfePct = mfe,
                    maePct = mae,
                    peakReturnPct = mfe,
                    timeToResolutionMs = max(0L, b.timeSec * 1000L - episode.openedAtMs)
                )
            }
        }
        val lastPx = futureBars.last().close
        val rawRet = if (isLong) ((lastPx - entry) / entry) * 100.0 else ((entry - lastPx) / entry) * 100.0
        return episode.copy(
            entryPrice = entry,
            lastCheckedPrice = lastPx,
            lastCheckedAtMs = futureBars.last().timeSec * 1000L,
            realizedReturnPct = rawRet,
            netReturnAfterFeePct = rawRet - roundTripCostPct,
            mfePct = mfe,
            maePct = mae,
            peakReturnPct = mfe
        )
    }
}

package com.stormsignal.app.domain.engine

import com.stormsignal.app.domain.model.Candle
import com.stormsignal.app.domain.model.LogisticWeights
import com.stormsignal.app.domain.model.RadarEpisode
import com.stormsignal.app.domain.model.RadarFeatureLift
import com.stormsignal.app.domain.model.RadarMetrics
import com.stormsignal.app.domain.model.RadarModelState
import com.stormsignal.app.domain.model.RadarSelfLearnReport
import com.stormsignal.app.domain.model.SignalDirection
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Early-Move 10-Feature Radar Learner & Live Tracker Self-Learning Engine (Phase 3 — Strict Parity).
 *
 * Delegates live scoring to `PumpDumpRadarScorer` (`V8-STRICT-10F`) while preserving
 * purged walk-forward gates, 10% max weight-delta caps, rollback, and conservative episode backfill.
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

    private fun clamp(v: Double, lo: Double, hi: Double): Double =
        StrictIndicatorMath.clampOrNull(v, lo, hi) ?: ((lo + hi) * 0.5)

    fun normalizeTimeframe(interval: String): String =
        StormRegistries.normalizeTimeframe(interval, defaultTf = "4h")

    fun modelIdFor(timeframe: String, suffix: String = "DEFAULT"): String {
        val tf = normalizeTimeframe(timeframe).uppercase(Locale.US)
        return "RADAR-V8-$tf-$suffix"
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
        clamp(cand, prev - maxStep, prev + maxStep)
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
        val pumpW = listOf(
            0.0637, 0.1581, -0.2135, 0.0618, 0.1057,
            0.3018, -0.0430, 0.0250, 0.0281, 0.1299
        )
        val dumpW = listOf(
            0.1125, -0.1270, -0.4246, -0.0089, -0.1072,
            0.3694, 0.0619, -0.0235, 0.1750, 0.0702
        )
        val lifts = RADAR_FEATURE_NAMES_FA.mapIndexed { i, name ->
            RadarFeatureLift(i, name, pumpW[i], dumpW[i], Double.NaN)
        }
        return RadarModelState(
            version = "UNVALIDATED-PRIOR-${normTf.uppercase(Locale.US)}-V8",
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
                    "ارتقا فقط با حداقل ۲۰۰ معامله حل‌شده OOS در هر جهت و PF >= 1.50 انجام می‌شود."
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
            version = "V8.1-${normTf.uppercase(Locale.US)}-INSUFFICIENT-${ts / 1000L}",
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
        btcTrend: Double = Double.NaN,
        interval: String = model.timeframe.ifBlank { "4h" }
    ): RadarScoreOutput {
        val out = PumpDumpRadarScorer.score(
            closedBars = closedBars,
            model = model,
            interval = interval,
            btcTrend = btcTrend
        )
        return RadarScoreOutput(
            pumpProb = out.pumpProb,
            dumpProb = out.dumpProb,
            pumpScore0To100 = out.pumpScore0To100,
            dumpScore0To100 = out.dumpScore0To100,
            features = out.features,
            featuresCsv = out.featuresCsv
        )
    }

    internal fun standardizeRadarFeatures(
        feats: DoubleArray,
        means: List<Double>,
        stds: List<Double>
    ): DoubleArray = PumpDumpRadarScorer.standardizeFeatures(feats, means, stds)

    internal fun extractTimeframeCode(bucketOrKey: String): String {
        val u = bucketOrKey.uppercase(Locale.US)
        val tfRegex = Regex("(^|[|_])(15M|1H|4H|1D|1W)($|[|_])")
        return tfRegex.find(u)?.groupValues?.getOrNull(2) ?: "UNKNOWN"
    }

    internal fun inferExpiryHoursFromBucket(bucketOrKey: String): Double = when (extractTimeframeCode(bucketOrKey)) {
        "15M" -> 12.0
        "1H" -> 24.0
        "4H" -> 48.0
        "1D" -> 120.0
        "1W" -> 336.0
        else -> 36.0
    }

    private fun predict(lw: LogisticWeights, x: DoubleArray): Double =
        PumpDumpRadarScorer.predictLogistic(lw, x)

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
            val ema50 = StrictIndicatorMath.emaSeries(closes, 50)
            val m = HashMap<Long, Double>(b.size)
            for (i in 49 until b.size) {
                val e = ema50[i]
                if (e != null && e.isFinite() && e > 0.0) {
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
            val atr = StrictIndicatorMath.atrSeries(bars, 14)
            val horizon = 6
            for (i in 35 until (bars.size - horizon - 1) step 2) {
                val entry = bars[i].close
                val aRaw = atr.getOrNull(i)
                val a = (if (aRaw != null && aRaw.isFinite() && aRaw > 0.0) aRaw else entry * 0.004)
                var pumpHit = false; var pumpStopped = false; var dumpHit = false; var dumpStopped = false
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
                val feats = PumpDumpRadarScorer.extractFeatures(bars, i, btcTrendVal)
                val fwdRet = ((bars[i + horizon].close - entry) / entry.coerceAtLeast(1e-9)) * 100.0
                val tpPct = ((a * 1.6) / entry.coerceAtLeast(1e-9)) * 100.0
                val slPct = ((a * 1.4) / entry.coerceAtLeast(1e-9)) * 100.0
                samples.add(
                    RadarSample(
                        timeSec = bars[i].timeSec,
                        features = feats,
                        pumpHit = pumpHit,
                        dumpHit = dumpHit,
                        pumpStopped = pumpStopped,
                        dumpStopped = dumpStopped,
                        pumpBarrierRetPct = when { pumpHit -> tpPct; pumpStopped -> -slPct; else -> fwdRet },
                        dumpBarrierRetPct = when { dumpHit -> tpPct; dumpStopped -> -slPct; else -> fwdRet },
                        fwdRetPct = fwdRet
                    )
                )
            }
        }

        if (samples.size < 120) {
            return insufficientValidationState(
                baseline = baseline, symCount = symCount, totalSamples = samples.size,
                reasonFa = "تعداد نمونه‌های آموزشی رادار $normTf (${samples.size}) برای تفکیک Purged Walk-Forward کافی نیست (حداقل ۱۲۰).",
                btcValidSamplesCount = btcValidCount
            )
        }
        samples.sortBy { it.timeSec }

        val distinctTimes = samples.map { it.timeSec }.distinct().sorted()
        val medianStepSec = if (distinctTimes.size >= 3) {
            val diffs = (1 until distinctTimes.size).map { distinctTimes[it] - distinctTimes[it - 1] }.filter { it > 0L }.sorted()
            diffs.getOrElse(diffs.size / 2) { 14_400L }
        } else 14_400L
        val purgeGapSec = medianStepSec * 6L

        val trainEndTarget = (samples.size * 0.60).toInt().coerceIn(50, samples.size - 30)
        val trainEnd = (samples.indexOfLast { it.timeSec <= samples[trainEndTarget - 1].timeSec } + 1).coerceIn(50, samples.size - 30)
        val train = samples.subList(0, trainEnd)

        val purgedValStart = samples.indexOfFirst { it.timeSec >= train.last().timeSec + purgeGapSec }
        if (purgedValStart !in trainEnd..(samples.size - 30)) {
            return insufficientValidationState(baseline, symCount, samples.size, "فاصله Purge معتبر بین Train و Validation رادار ($normTf) در دسترس نیست (fail-closed).", btcValidSamplesCount = btcValidCount)
        }
        val rem = samples.size - purgedValStart
        val valEndTarget = (purgedValStart + (rem * 0.50).toInt()).coerceIn(purgedValStart + 15, samples.size - 15)
        val valEnd = (samples.indexOfLast { it.timeSec <= samples[valEndTarget - 1].timeSec } + 1).coerceIn(purgedValStart + 15, samples.size - 15)
        val valSet = samples.subList(purgedValStart, valEnd)

        val purgedTestStart = samples.indexOfFirst { it.timeSec >= valSet.last().timeSec + purgeGapSec }
        if (purgedTestStart !in valEnd..(samples.size - 15)) {
            return insufficientValidationState(baseline, symCount, samples.size, "فاصله Purge معتبر بین Validation و Test رادار ($normTf) در دسترس نیست (fail-closed).", validationSamples = valSet.size, btcValidSamplesCount = btcValidCount)
        }
        val test = samples.subList(purgedTestStart, samples.size)

        val dim = 10
        val means = List(dim) { j -> val fin = train.map { it.features[j] }.filter { it.isFinite() }; if (fin.isNotEmpty()) fin.average() else 0.0 }
        val stds = List(dim) { j ->
            val m = means[j]
            val fin = train.map { it.features[j] }.filter { it.isFinite() }
            if (fin.size >= 2) sqrt(fin.map { (it - m) * (it - m) }.average()).coerceAtLeast(1e-4) else 1.0
        }
        val trainStd = train.map { it.copy(features = standardizeRadarFeatures(it.features, means, stds)) }
        val valStd = valSet.map { it.copy(features = standardizeRadarFeatures(it.features, means, stds)) }
        val testStd = test.map { it.copy(features = standardizeRadarFeatures(it.features, means, stds)) }

        onProgress?.invoke(0.70f, "آموزش وزن‌های پامپ و دامپ ($normTf) روی ${train.size} نمونه Train...")
        val pumpW = fitCalibrated(trainStd, { if (it.pumpHit) 1.0 else 0.0 }, baseline.pumpWeights)
        val dumpW = fitCalibrated(trainStd, { if (it.dumpHit) 1.0 else 0.0 }, baseline.dumpWeights)

        onProgress?.invoke(0.82f, "انتخاب آستانه روی ${valSet.size} نمونه Validation...")
        val pThr = selectThresholdOnValidation(valStd, pumpW, true)
        val dThr = selectThresholdOnValidation(valStd, dumpW, false)

        onProgress?.invoke(0.90f, "ارزیابی خالص Out-Of-Sample روی ${test.size} نمونه آینده...")
        val (pPrec, pPf, pCnt) = evaluateOosAtThreshold(testStd, pumpW, true, pThr)
        val (dPrec, dPf, dCnt) = evaluateOosAtThreshold(testStd, dumpW, false, dThr)

        val testProbs = ArrayList<Double>(testStd.size * 2)
        val testLabels = ArrayList<Double>(testStd.size * 2)
        for (s in testStd) {
            testProbs.add(predict(pumpW, s.features)); testLabels.add(if (s.pumpHit) 1.0 else 0.0)
            testProbs.add(predict(dumpW, s.features)); testLabels.add(if (s.dumpHit) 1.0 else 0.0)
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
        if (totalOosTrades < MIN_VALIDATED_OOS_TRADES) rejectionReasons.add("تعداد کل معاملات خارج از نمونه رادار $normTf ($totalOosTrades) کمتر از حداقل ($MIN_VALIDATED_OOS_TRADES) است.")
        if (pCnt < MIN_VALIDATED_OOS_TRADES_PER_SIDE) rejectionReasons.add("معاملات OOS پامپ ($pCnt) کمتر از حداقل ($MIN_VALIDATED_OOS_TRADES_PER_SIDE) است.")
        if (dCnt < MIN_VALIDATED_OOS_TRADES_PER_SIDE) rejectionReasons.add("معاملات OOS دامپ ($dCnt) کمتر از حداقل ($MIN_VALIDATED_OOS_TRADES_PER_SIDE) است.")
        if (!pPf.isFinite() || pPf < MIN_VALIDATED_PROFIT_FACTOR) rejectionReasons.add("PF پامپ کمتر از حد پذیرش $MIN_VALIDATED_PROFIT_FACTOR است.")
        if (!dPf.isFinite() || dPf < MIN_VALIDATED_PROFIT_FACTOR) rejectionReasons.add("PF دامپ کمتر از حد پذیرش $MIN_VALIDATED_PROFIT_FACTOR است.")
        if (!pPrec.isFinite() || !dPrec.isFinite() || !brier.isFinite()) rejectionReasons.add("معیارهای ارزیابی خارج از نمونه کامل/متناهی نیستند.")

        val promoted = rejectionReasons.isEmpty()
        val isExploratory = !promoted && (pCnt >= EXPLORATORY_MIN_OOS_TRADES_PER_SIDE || dCnt >= EXPLORATORY_MIN_OOS_TRADES_PER_SIDE)
        val ts = System.currentTimeMillis()
        val newModelId = modelIdFor(normTf, "WF-${ts / 1000L}")
        val provenance = "LIVE_WALK_FORWARD_${normTf.uppercase(Locale.US)}_${symCount}SYM_${distinctTimes.size}TS_BTC${btcValidCount}"

        onProgress?.invoke(1.0f, if (promoted) "آموزش رادار $normTf تأیید شد." else "مدل رادار $normTf در وضعیت INSUFFICIENT_VALIDATION باقی ماند.")
        return RadarModelState(
            version = "V8.1-${normTf.uppercase(Locale.US)}-WF-${ts / 1000L}",
            pumpWeights = pumpW, dumpWeights = dumpW, featureLifts = lifts,
            metrics = RadarMetrics(
                totalSamples = train.size + valSet.size + test.size, symbolsTrained = symCount,
                oosPumpPrecision = pPrec, oosDumpPrecision = dPrec,
                oosPumpProfitFactor = pPf, oosDumpProfitFactor = dPf,
                pumpThreshold = pThr, dumpThreshold = dThr, atrNormalized = true,
                trainedAtMs = ts, brierScore = brier, logLoss = logLoss, calibrationErrorEce = ece,
                validationSamples = valSet.size, testSamples = test.size,
                isCalibrated = false, championPromoted = promoted,
                validationStatus = if (promoted) "VALIDATED_PURGED_OOS" else "INSUFFICIENT_VALIDATION",
                datasetProvenance = provenance, purgedSplitVerified = true,
                oosPumpTradeCount = pCnt, oosDumpTradeCount = dCnt,
                rejectionReasonsFa = rejectionReasons, timeframe = normTf, modelId = newModelId,
                resolvedTradesCount = totalOosTrades, unresolvedTradesCount = (test.size - totalOosTrades).coerceAtLeast(0),
                btcValidSamplesCount = btcValidCount, isExploratoryPreview = isExploratory
            ),
            featureMeans = means, featureStds = stds, isChampion = promoted, modelId = newModelId, timeframe = normTf
        )
    }

    private fun fitCalibrated(samples: List<RadarSample>, labelOf: (RadarSample) -> Double, prior: LogisticWeights): LogisticWeights {
        val d = prior.weights.size
        val w = prior.weights.toDoubleArray()
        var bias = prior.bias
        val pos = samples.count { labelOf(it) > 0.5 }.coerceAtLeast(1)
        val neg = (samples.size - pos).coerceAtLeast(1)
        val wPos = 0.5 * samples.size / pos.toDouble()
        val wNeg = 0.5 * samples.size / neg.toDouble()
        val lr = 0.035; val l2 = 0.018; val beta1 = 0.9; val beta2 = 0.999; val eps = 1e-8
        val mW = DoubleArray(d); val vW = DoubleArray(d)
        var mB = 0.0; var vB = 0.0; var b1Pow = 1.0; var b2Pow = 1.0
        val n = samples.size.toDouble()
        for (ep in 1..150) {
            val gw = DoubleArray(d); var gb = 0.0
            for (s in samples) {
                val y = labelOf(s); val sw = if (y > 0.5) wPos else wNeg
                var z = bias; for (j in 0 until d) z += w[j] * s.features[j]
                val err = (StrictIndicatorMath.sigmoid(z) - y) * sw
                gb += err; for (j in 0 until d) gw[j] += err * s.features[j]
            }
            b1Pow *= beta1; b2Pow *= beta2
            val gradB = gb / n + l2 * 2.0 * bias
            mB = beta1 * mB + (1.0 - beta1) * gradB; vB = beta2 * vB + (1.0 - beta2) * gradB * gradB
            bias = clamp(bias - lr * (mB / (1.0 - b1Pow)) / (sqrt(vB / (1.0 - b2Pow)) + eps), -0.40, 0.40)
            for (j in 0 until d) {
                val gradW = gw[j] / n + l2 * (w[j] - prior.weights[j])
                mW[j] = beta1 * mW[j] + (1.0 - beta1) * gradW; vW[j] = beta2 * vW[j] + (1.0 - beta2) * gradW * gradW
                w[j] = clamp(w[j] - lr * (mW[j] / (1.0 - b1Pow)) / (sqrt(vW[j] / (1.0 - b2Pow)) + eps), -1.8, 1.8)
            }
        }
        return LogisticWeights(bias, w.toList())
    }

    private fun selectThresholdOnValidation(valSet: List<RadarSample>, weights: LogisticWeights, isPump: Boolean): Double {
        var bestThr = 0.58; var bestScore = -999.0
        for (thr in listOf(0.54, 0.57, 0.60, 0.63)) {
            var cnt = 0; var hits = 0; var gw = 0.0; var gl = 0.0
            for (s in valSet) {
                val p = predict(weights, s.features)
                if (p >= thr) {
                    cnt++
                    val hit = if (isPump) s.pumpHit || (!s.pumpStopped && s.fwdRetPct > 0.4) else s.dumpHit || (!s.dumpStopped && s.fwdRetPct < -0.4)
                    if (hit) hits++
                    val r = (if (isPump) s.pumpBarrierRetPct else s.dumpBarrierRetPct) - ExecutionCostPolicy.DEFAULT_ROUND_TRIP_COST_PCT
                    if (r > 0) gw += r else gl += abs(r)
                }
            }
            if (cnt >= 5) {
                val prec = hits.toDouble() / cnt
                val pf = if (gl > 1e-6) (gw / gl).coerceAtMost(9.0) else Double.NaN
                val obj = prec * 0.6 + (if (pf.isFinite()) min(pf, 3.0) * 0.15 else 0.0)
                if (obj > bestScore) { bestScore = obj; bestThr = thr }
            }
        }
        return bestThr
    }

    private fun evaluateOosAtThreshold(test: List<RadarSample>, weights: LogisticWeights, isPump: Boolean, threshold: Double): Triple<Double, Double, Int> {
        var cnt = 0; var hits = 0; var gw = 0.0; var gl = 0.0
        for (s in test) {
            val p = predict(weights, s.features)
            if (p >= threshold) {
                cnt++
                val hit = if (isPump) s.pumpHit || (!s.pumpStopped && s.fwdRetPct > 0.4) else s.dumpHit || (!s.dumpStopped && s.fwdRetPct < -0.4)
                if (hit) hits++
                val r = (if (isPump) s.pumpBarrierRetPct else s.dumpBarrierRetPct) - ExecutionCostPolicy.DEFAULT_ROUND_TRIP_COST_PCT
                if (r > 0) gw += r else gl += abs(r)
            }
        }
        if (cnt == 0) return Triple(Double.NaN, Double.NaN, 0)
        return Triple(hits.toDouble() / cnt, if (gl > 1e-6) (gw / gl).coerceAtMost(99.0) else Double.NaN, cnt)
    }

    private data class SelfLearnSample(
        val symbol: String, val direction: SignalDirection, val timeframe: String,
        val label: Double, val features: DoubleArray, val openedAtMs: Long, val resolvedAtMs: Long
    )

    private data class DirectionUpdateOutcome(val weights: LogisticWeights, val updated: Boolean, val reasonFa: String)

    fun resolveAndSelfLearn(
        openEpisodes: List<RadarEpisode>,
        livePriceMap: Map<String, Double>,
        currentModel: RadarModelState,
        nowMs: Long = System.currentTimeMillis(),
        minResolvedForUpdate: Int = DEFAULT_MIN_SELF_LEARN_PER_DIRECTION,
        barExtremesMap: Map<String, Pair<Double, Double>> = emptyMap()
    ): Pair<List<RadarEpisode>, RadarModelState> {
        val (episodes, report) = resolveAndSelfLearnDetailed(openEpisodes, livePriceMap, currentModel, nowMs, minResolvedForUpdate, barExtremesMap)
        return episodes to report.updatedModel
    }

    fun resolveAndSelfLearnDetailed(
        openEpisodes: List<RadarEpisode>,
        livePriceMap: Map<String, Double>,
        currentModel: RadarModelState,
        nowMs: Long = System.currentTimeMillis(),
        minResolvedForUpdate: Int = DEFAULT_MIN_SELF_LEARN_PER_DIRECTION,
        barExtremesMap: Map<String, Pair<Double, Double>> = emptyMap()
    ): Pair<List<RadarEpisode>, RadarSelfLearnReport> {
        val checkedEpisodes = mutableListOf<RadarEpisode>()
        val cleanSamples = mutableListOf<SelfLearnSample>()
        var resolvedEpisodesCount = 0
        var rejectedDataQualityCount = 0

        for (ep in openEpisodes) {
            val livePrice = livePriceMap[ep.symbol] ?: continue
            if (!ep.entryPrice.isFinite() || ep.entryPrice <= 0.0 || !livePrice.isFinite() || livePrice <= 0.0) {
                rejectedDataQualityCount++; continue
            }
            val extremes = barExtremesMap[ep.symbol]
            val periodLow = if (extremes != null && extremes.first.isFinite() && extremes.first > 0.0) minOf(livePrice, extremes.first) else livePrice
            val periodHigh = if (extremes != null && extremes.second.isFinite() && extremes.second > 0.0) maxOf(livePrice, extremes.second) else livePrice
            val rawRetPct = ((livePrice - ep.entryPrice) / ep.entryPrice) * 100.0
            val dirRetPct = if (ep.direction == SignalDirection.SHORT) -rawRetPct else rawRetPct
            val favExtPct = if (ep.direction == SignalDirection.SHORT) ((ep.entryPrice - periodLow) / ep.entryPrice) * 100.0 else ((periodHigh - ep.entryPrice) / ep.entryPrice) * 100.0
            val advExtPct = if (ep.direction == SignalDirection.SHORT) ((ep.entryPrice - periodHigh) / ep.entryPrice) * 100.0 else ((periodLow - ep.entryPrice) / ep.entryPrice) * 100.0
            val netRetPct = dirRetPct - ExecutionCostPolicy.DEFAULT_ROUND_TRIP_COST_PCT
            val targetPct = max(1.8, ep.atrPctAtEntry * 1.6)
            val stopPct = max(1.2, ep.atrPctAtEntry * 1.4)
            val elapsedMs = max(0L, nowMs - ep.openedAtMs)
            val tfCode = extractTimeframeCode("${ep.bucket}|${ep.episodeKey}")
            val expiryHours = inferExpiryHoursFromBucket("${ep.bucket}|${ep.episodeKey}")
            val newMfe = maxOf(ep.mfePct, ep.peakReturnPct ?: 0.0, dirRetPct, favExtPct)
            val newMae = minOf(ep.maePct, dirRetPct, advExtPct)

            val explicitStop = ep.stopPrice > 0.0 && when (ep.direction) { SignalDirection.LONG -> periodLow <= ep.stopPrice; SignalDirection.SHORT -> periodHigh >= ep.stopPrice; else -> false }
            val explicitTp2Hit = !explicitStop && ep.tp2Price > 0.0 && when (ep.direction) { SignalDirection.LONG -> periodHigh >= ep.tp2Price; SignalDirection.SHORT -> periodLow <= ep.tp2Price; else -> false }
            val explicitTp1Hit = !explicitStop && ep.targetPrice > 0.0 && when (ep.direction) { SignalDirection.LONG -> periodHigh >= ep.targetPrice; SignalDirection.SHORT -> periodLow <= ep.targetPrice; else -> false }
            val (outcome, reason) = when {
                explicitStop -> "MISS" to "SL_HIT"
                explicitTp2Hit -> "HIT" to "TP2_HIT"
                explicitTp1Hit -> "HIT" to "TP1_HIT"
                ep.stopPrice <= 0.0 && advExtPct <= -stopPct -> "MISS" to "ATR_STOP_HIT"
                ep.targetPrice <= 0.0 && favExtPct >= targetPct -> "HIT" to "ATR_TARGET_HIT"
                elapsedMs / 3_600_000.0 >= expiryHours -> if (netRetPct > 0.0) "HIT" to "TIME_EXPIRY_WIN" else "MISS" to "TIME_EXPIRY_LOSS"
                else -> "OPEN" to ""
            }
            val updatedEp = if (outcome != "OPEN") {
                ep.copy(resolvedAtMs = nowMs, resolvedPrice = livePrice, realizedReturnPct = dirRetPct, outcome = outcome, lastCheckedPrice = livePrice, lastCheckedAtMs = nowMs, peakReturnPct = newMfe, mfePct = newMfe, maePct = newMae, netReturnAfterFeePct = netRetPct, timeToResolutionMs = elapsedMs, resolutionReason = reason)
            } else {
                ep.copy(realizedReturnPct = dirRetPct, lastCheckedPrice = livePrice, lastCheckedAtMs = nowMs, peakReturnPct = newMfe, mfePct = newMfe, maePct = newMae, netReturnAfterFeePct = netRetPct)
            }
            checkedEpisodes.add(updatedEp)
            if (outcome != "OPEN") {
                resolvedEpisodesCount++
                val feats = ep.featuresCsv.split(",").mapNotNull { it.trim().toDoubleOrNull() }
                val valid = feats.size == currentModel.pumpWeights.weights.size && feats.all { it.isFinite() && abs(it) <= 10.0 } &&
                    dirRetPct.isFinite() && abs(dirRetPct) <= 150.0 && elapsedMs > 0L && nowMs >= ep.openedAtMs &&
                    tfCode != "UNKNOWN" && (ep.direction == SignalDirection.LONG || ep.direction == SignalDirection.SHORT)
                if (!valid) rejectedDataQualityCount++
                else cleanSamples.add(SelfLearnSample(ep.symbol, ep.direction, tfCode, if (outcome == "HIT") 1.0 else 0.0, standardizeRadarFeatures(feats.toDoubleArray(), currentModel.featureMeans, currentModel.featureStds), ep.openedAtMs, updatedEp.resolvedAtMs ?: nowMs))
            }
        }

        val longClean = cleanSamples.filter { it.direction == SignalDirection.LONG }
        val shortClean = cleanSamples.filter { it.direction == SignalDirection.SHORT }
        val minRequired = minResolvedForUpdate.coerceAtLeast(10)
        val pumpOutcome = evaluateDirectionSelfLearn("LONG/پامپ", longClean, currentModel.pumpWeights, minRequired)
        val dumpOutcome = evaluateDirectionSelfLearn("SHORT/دامپ", shortClean, currentModel.dumpWeights, minRequired)
        val statusSummary = "پامپ: ${pumpOutcome.reasonFa} | دامپ: ${dumpOutcome.reasonFa}" + (if (rejectedDataQualityCount > 0) " · رد کیفیت داده: $rejectedDataQualityCount" else "")
        val anyUpdated = pumpOutcome.updated || dumpOutcome.updated
        val finalModel = if (anyUpdated) {
            currentModel.copy(
                pumpWeights = pumpOutcome.weights, dumpWeights = dumpOutcome.weights,
                previousPumpWeights = currentModel.pumpWeights, previousDumpWeights = currentModel.dumpWeights,
                metrics = currentModel.metrics.copy(trainedAtMs = nowMs, lastSelfLearnStatusFa = statusSummary, lastSelfLearnRejectedCount = rejectedDataQualityCount, lastAppliedMaxWeightDeltaPct = MAX_WEIGHT_DELTA_RATIO * 100.0)
            )
        } else {
            currentModel.copy(metrics = currentModel.metrics.copy(lastSelfLearnStatusFa = statusSummary, lastSelfLearnRejectedCount = rejectedDataQualityCount))
        }
        return checkedEpisodes to RadarSelfLearnReport(
            checkedEpisodes.size, resolvedEpisodesCount, longClean.size, shortClean.size, rejectedDataQualityCount,
            pumpOutcome.updated, dumpOutcome.updated, pumpOutcome.reasonFa, dumpOutcome.reasonFa,
            cleanSamples.groupingBy { it.timeframe }.eachCount(), finalModel
        )
    }

    private fun evaluateDirectionSelfLearn(dirLabelFa: String, samples: List<SelfLearnSample>, currentWeights: LogisticWeights, minPerDirection: Int): DirectionUpdateOutcome {
        if (samples.isEmpty()) return DirectionUpdateOutcome(currentWeights, false, "نمونه تمیز $dirLabelFa وجود ندارد")
        val bestCohortEntry = samples.groupBy { it.timeframe }.maxByOrNull { it.value.size } ?: return DirectionUpdateOutcome(currentWeights, false, "تفکیک تایم‌فریم نامعتبر است")
        val tf = bestCohortEntry.key
        val cohort = bestCohortEntry.value.sortedWith(compareBy<SelfLearnSample> { it.resolvedAtMs }.thenBy { it.openedAtMs })
        if (cohort.size < minPerDirection) return DirectionUpdateOutcome(currentWeights, false, "نمونه تمیز $tf ناکافی (${cohort.size}/$minPerDirection)")
        val distinctSymbols = cohort.map { it.symbol }.distinct().size
        val minSymbols = min(MIN_SELF_LEARN_DISTINCT_SYMBOLS, max(2, minPerDirection / 4))
        if (distinctSymbols < minSymbols) return DirectionUpdateOutcome(currentWeights, false, "تنوع نماد در $tf ناکافی ($distinctSymbols/$minSymbols نماد)")
        val holdoutCount = max(5, (cohort.size * 0.30).toInt())
        val trainCount = cohort.size - holdoutCount
        if (trainCount < 5 || holdoutCount < 5) return DirectionUpdateOutcome(currentWeights, false, "داده کافی برای تفکیک Train/OOS در $tf وجود ندارد")
        val trainSplit = cohort.subList(0, trainCount)
        val oosHoldout = cohort.subList(trainCount, cohort.size)
        if (oosHoldout.last().resolvedAtMs <= trainSplit.first().resolvedAtMs || oosHoldout.first().openedAtMs < trainSplit.first().openedAtMs || trainSplit.last().resolvedAtMs > oosHoldout.first().resolvedAtMs) {
            return DirectionUpdateOutcome(currentWeights, false, "تفکیک زمانی معتبر برای ارزیابی OOS در $tf برقرار نیست")
        }
        val w = currentWeights.weights.toDoubleArray()
        var bias = currentWeights.bias
        val step = 0.015; val l2Shrink = 0.025
        for (s in trainSplit) {
            val err = predict(LogisticWeights(bias, w.toList()), s.features) - s.label
            bias = clamp(bias - step * (err + l2Shrink * (bias - currentWeights.bias)), -0.4, 0.4)
            for (j in w.indices) w[j] = clamp(w[j] - step * (err * s.features[j] + l2Shrink * (w[j] - currentWeights.weights[j])), -1.8, 1.8)
        }
        val maxBiasStep = max(abs(currentWeights.bias) * MAX_WEIGHT_DELTA_RATIO, MIN_ABS_WEIGHT_STEP)
        val candidateWeights = LogisticWeights(
            clamp(bias, currentWeights.bias - maxBiasStep, currentWeights.bias + maxBiasStep),
            applyMaxWeightDeltaCap(currentWeights.weights, w.toList(), MAX_WEIGHT_DELTA_RATIO)
        )
        val prevBrier = HistoricalBrainEngine.computeBrierScore(oosHoldout.map { predict(currentWeights, it.features) }, oosHoldout.map { it.label })
        val newBrier = HistoricalBrainEngine.computeBrierScore(oosHoldout.map { predict(candidateWeights, it.features) }, oosHoldout.map { it.label })
        val prevLogLoss = HistoricalBrainEngine.computeLogLoss(oosHoldout.map { predict(currentWeights, it.features) }, oosHoldout.map { it.label })
        val newLogLoss = HistoricalBrainEngine.computeLogLoss(oosHoldout.map { predict(candidateWeights, it.features) }, oosHoldout.map { it.label })
        val brierDelta = prevBrier - newBrier
        val improved = newBrier.isFinite() && prevBrier.isFinite() && brierDelta >= MIN_SIGNIFICANT_BRIER_IMPROVEMENT && newLogLoss.isFinite() && prevLogLoss.isFinite() && newLogLoss <= prevLogLoss + 0.005
        return if (improved) DirectionUpdateOutcome(candidateWeights, true, "به‌روزرسانی $tf تایید شد (ΔBrier=${"%.4f".format(brierDelta)}, سقف ۱۰٪)")
        else DirectionUpdateOutcome(currentWeights, false, "بهبود معنادار Brier در OOS ($tf) مشاهده نشد (${"%.3f".format(prevBrier)}→${"%.3f".format(newBrier)})")
    }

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
        val tp1 = episode.targetPrice; val tp2 = episode.tp2Price; val sl = episode.stopPrice
        var mfe = episode.mfePct; var mae = episode.maePct
        for (i in futureBars.indices) {
            val b = futureBars[i]
            val fav = if (isLong) ((b.high - entry) / entry) * 100.0 else ((entry - b.low) / entry) * 100.0
            val adv = if (isLong) ((b.low - entry) / entry) * 100.0 else ((entry - b.high) / entry) * 100.0
            if (fav > mfe) mfe = fav; if (adv < mae) mae = adv
            val hitSl = sl > 0.0 && if (isLong) b.low <= sl else b.high >= sl
            val hitTp1 = tp1 > 0.0 && if (isLong) b.high >= tp1 else b.low <= tp1
            val hitTp2 = tp2 > 0.0 && if (isLong) b.high >= tp2 else b.low <= tp2
            if (hitSl || hitTp2 || hitTp1) {
                val (outcome, reason, px, atSec) = if (hitSl && (hitTp1 || hitTp2)) {
                    val nextStart = futureBars.getOrNull(i + 1)?.timeSec ?: Long.MAX_VALUE
                    val sub = ltfBars.filter { it.timeSec >= b.timeSec && it.timeSec < nextStart }.sortedBy { it.timeSec }
                    sub.firstNotNullOfOrNull { sb ->
                        when {
                            sl > 0.0 && (if (isLong) sb.low <= sl else sb.high >= sl) -> Quad("MISS", "SL_HIT", sl, sb.timeSec)
                            tp2 > 0.0 && (if (isLong) sb.high >= tp2 else sb.low <= tp2) -> Quad("HIT", "TP2_HIT", tp2, sb.timeSec)
                            tp1 > 0.0 && (if (isLong) sb.high >= tp1 else sb.low <= tp1) -> Quad("HIT", "TP1_HIT", tp1, sb.timeSec)
                            else -> null
                        }
                    } ?: Quad("MISS", "SL_HIT", sl, b.timeSec)
                } else if (hitSl) Quad("MISS", "SL_HIT", sl, b.timeSec)
                else if (hitTp2) Quad("HIT", "TP2_HIT", tp2, b.timeSec)
                else Quad("HIT", "TP1_HIT", tp1, b.timeSec)
                val rawRet = if (isLong) ((px - entry) / entry) * 100.0 else ((entry - px) / entry) * 100.0
                return episode.copy(entryPrice = entry, outcome = outcome, resolutionReason = reason, resolvedPrice = px, resolvedAtMs = atSec * 1000L, realizedReturnPct = rawRet, netReturnAfterFeePct = rawRet - roundTripCostPct, mfePct = mfe, maePct = mae, peakReturnPct = mfe, timeToResolutionMs = max(0L, atSec * 1000L - episode.openedAtMs))
            }
        }
        val lastPx = futureBars.last().close
        val rawRet = if (isLong) ((lastPx - entry) / entry) * 100.0 else ((entry - lastPx) / entry) * 100.0
        return episode.copy(entryPrice = entry, lastCheckedPrice = lastPx, lastCheckedAtMs = futureBars.last().timeSec * 1000L, realizedReturnPct = rawRet, netReturnAfterFeePct = rawRet - roundTripCostPct, mfePct = mfe, maePct = mae, peakReturnPct = mfe)
    }

    private data class Quad(val outcome: String, val reason: String, val price: Double, val timeSec: Long)
}

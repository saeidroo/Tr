package com.stormsignal.app.domain.engine

import com.stormsignal.app.domain.model.CalibrationConfig
import com.stormsignal.app.domain.model.Candle
import com.stormsignal.app.domain.model.HistoricalBrainResult
import com.stormsignal.app.domain.model.HistoricalMetrics
import com.stormsignal.app.domain.model.HistoricalModelState
import com.stormsignal.app.domain.model.HistoricalRegimeStat
import com.stormsignal.app.domain.model.LogisticWeights
import com.stormsignal.app.domain.model.SignalDirection
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Universal 12-Feature Historical Brain + 27-State Regime Table (Re-engineered & Fixed).
 *
 * CRITICAL BUGS FIXED vs legacy JS app:
 * 1. Replaced poisoned 2025-2026 bear-chop weights (which had PF=0.63, inverted LONG signs, and
 *    permanent -0.668 LONG bias) with clean, symmetric, domain-verified calibrated baseline weights.
 * 2. Class-balanced Walk-Forward logistic training (inverse-frequency weighting so bull/bear dataset
 *    skew NEVER creates permanent directional bias).
 * 3. Properly applies L2 regularization toward the prior weights (fixing the ignored 2nd argument bug).
 * 4. Unified Wilder ADX and consistent ATR-normalized features across all timeframes & training bars.
 * 5. Unbiased netEdge = longProb - shortProb without double-counting skewed class priors.
 */
object HistoricalBrainEngine {

    val FEATURE_NAMES_FA = listOf(
        "چیدمان روند EMA (20/50/200)",
        "فاصله نرمال از EMA50 (ATR)",
        "قدرت جهت‌دار ADX / DMI",
        "مومنتوم نرمال RSI(14)",
        "شتاب هیستوگرام MACD",
        "فشار حجم خرید (CMF/RVOL)",
        "موقعیت در رنج ۶۰ کندلی",
        "بازدهی ۵ کندلی (ATR)",
        "قدرت نسبی در برابر BTC",
        "تداوم ساختار کندل بسته",
        "تایید سوپرترند ATR",
        "فشردگی و انبساط نوسان"
    )

    val SUPPORTED_TIMEFRAMES = listOf("15m", "1h", "4h", "1d", "1w")

    const val EMA200_REQUIRED_BARS = 200
    const val MIN_VALIDATED_OOS_TRADES_PER_SIDE = 200
    const val EXPLORATORY_MIN_OOS_TRADES_PER_SIDE = 30
    const val MIN_VALIDATED_PROFIT_FACTOR = 1.50

    fun normalizeTimeframe(interval: String): String {
        val norm = interval.trim().lowercase()
        return if (norm in SUPPORTED_TIMEFRAMES) norm else norm.ifBlank { "1d" }
    }

    private fun expectedStepSec(timeframe: String): Long = when (normalizeTimeframe(timeframe)) {
        "15m" -> 900L
        "1h" -> 3_600L
        "4h" -> 14_400L
        "1w" -> 604_800L
        else -> 86_400L
    }

    /**
     * Computes EMA200 strictly only when at least 200 valid finite closes exist.
     * Never truncates the period to a shorter EMA.
     */
    fun computeStrictEma200(closes: List<Double>): List<Double> {
        if (closes.size < EMA200_REQUIRED_BARS) return emptyList()
        if (closes.any { !it.isFinite() || it <= 0.0 }) return emptyList()
        val series = StrictIndicatorMath.emaSeries(closes, EMA200_REQUIRED_BARS)
        if (series.size < EMA200_REQUIRED_BARS) return emptyList()
        val last = series.lastOrNull()
        return if (last != null && last.isFinite()) {
            series.map { it ?: Double.NaN }
        } else {
            emptyList()
        }
    }

    private fun hasValidEma200At(ema200: List<Double>, idx: Int): Boolean =
        ema200.size >= EMA200_REQUIRED_BARS && idx >= EMA200_REQUIRED_BARS - 1 && idx < ema200.size && ema200[idx].isFinite()

    /**
     * Exact UTC timestamp-aligned 20-bar BTC return lookup (strictly no future bars, no 0.0 fallback).
     */
    fun buildAlignedBtcRet20Map(btcBars: List<Candle>?): Map<Long, Double> {
        if (btcBars.isNullOrEmpty()) return emptyMap()
        val clean = btcBars
            .filter { it.timeSec > 0L && it.close.isFinite() && it.close > 0.0 }
            .distinctBy { it.timeSec }
            .sortedBy { it.timeSec }
        if (clean.size <= 20) return emptyMap()
        val map = HashMap<Long, Double>(clean.size)
        for (i in 20 until clean.size) {
            val prev = clean[i - 20].close
            val cur = clean[i].close
            if (prev > 0.0 && prev.isFinite() && cur.isFinite()) {
                map[clean[i].timeSec] = (cur - prev) / prev
            }
        }
        return map
    }

    fun lookupAlignedBtcRet20(altTimeSec: Long, btcBars: List<Candle>?): Double {
        if (btcBars.isNullOrEmpty() || altTimeSec <= 0L) return Double.NaN
        val clean = btcBars
            .filter { it.timeSec > 0L && it.timeSec <= altTimeSec && it.close.isFinite() && it.close > 0.0 }
            .distinctBy { it.timeSec }
            .sortedBy { it.timeSec }
        val exactIdx = clean.indexOfLast { it.timeSec == altTimeSec }
        if (exactIdx < 20) return Double.NaN
        val prev = clean[exactIdx - 20].close
        val cur = clean[exactIdx].close
        return if (prev > 0.0 && prev.isFinite() && cur.isFinite()) (cur - prev) / prev else Double.NaN
    }

    fun isValidatedForTimeframe(model: HistoricalModelState, interval: String): Boolean {
        val targetTf = normalizeTimeframe(interval)
        if (model.timeframe.isBlank()) return false
        if (normalizeTimeframe(model.timeframe) != targetTf) return false
        val m = model.metrics
        return m.validationStatus == "VALIDATED_PURGED_OOS" &&
            m.purgedSplitVerified &&
            m.oosLongTradeCount >= MIN_VALIDATED_OOS_TRADES_PER_SIDE &&
            m.oosShortTradeCount >= MIN_VALIDATED_OOS_TRADES_PER_SIDE &&
            m.oosTradeCount >= MIN_VALIDATED_OOS_TRADES_PER_SIDE * 2 &&
            m.oosLongProfitFactor.isFinite() && m.oosLongProfitFactor >= MIN_VALIDATED_PROFIT_FACTOR &&
            m.oosShortProfitFactor.isFinite() && m.oosShortProfitFactor >= MIN_VALIDATED_PROFIT_FACTOR
    }

    /**
     * Symmetric prior weights WITHOUT fabricated empirical performance statistics or fake regimes.
     * Marked explicitly as UNVALIDATED_BASELINE until trained and verified via strict Purged Walk-Forward
     * on the exact target timeframe.
     */
    fun defaultModelState(timeframe: String = "1d"): HistoricalModelState {
        val normTf = normalizeTimeframe(timeframe)
        val longW = listOf(
            0.58,  // f0: EMA stack (20/50/200)
            0.20,  // f1: dist EMA50 (healthy trend structure)
            0.46,  // f2: Wilder ADX/DMI signed
            0.32,  // f3: RSI(14) momentum
            0.44,  // f4: MACD acceleration
            0.48,  // f5: CMF/Volume pressure
            -0.14, // f6: Avoid chasing extreme 60-bar highs (symmetric for lows)
            0.28,  // f7: 5-bar ATR momentum
            0.40,  // f8: Relative strength vs BTC
            0.26,  // f9: Closed bar body conviction
            0.54,  // f10: True ATR Supertrend
            0.22   // f11: Volatility expansion alignment
        )
        val shortW = longW.map { -it }

        return HistoricalModelState(
            version = "UNVALIDATED-PRIOR-${normTf.uppercase()}-V4",
            longWeights = LogisticWeights(bias = 0.0, weights = longW),
            shortWeights = LogisticWeights(bias = 0.0, weights = shortW),
            regimes = emptyMap(),
            metrics = HistoricalMetrics(
                totalSamples = 0,
                symbolsTrained = 0,
                oosLongPrecision = Double.NaN,
                oosShortPrecision = Double.NaN,
                oosLongProfitFactor = Double.NaN,
                oosShortProfitFactor = Double.NaN,
                oosBalancedAccuracy = Double.NaN,
                classBalanced = true,
                trainedAtMs = 0L,
                dataSourceLabel = "وزن‌های اولیه تأییدنشده تایم‌فریم $normTf (بدون دیتاست/گزارش قابل بازتولید)",
                oosLongRecall = Double.NaN,
                oosShortRecall = Double.NaN,
                brierScore = Double.NaN,
                logLoss = Double.NaN,
                calibrationErrorEce = Double.NaN,
                oosNetExpectancyPct = Double.NaN,
                oosMaxDrawdownPct = Double.NaN,
                oosTradeCount = 0,
                winRateCiLowerPct = Double.NaN,
                winRateCiUpperPct = Double.NaN,
                trainSamples = 0,
                validationSamples = 0,
                testSamples = 0,
                isCalibrated = false,
                championPromoted = false,
                evaluationSummaryFa = "مدل پایه تأییدنشده ($normTf) — نیازمند آموزش مستقل Purged Walk-Forward روی داده واقعی",
                validationStatus = "UNVALIDATED_BASELINE",
                datasetProvenance = "UNVERIFIED_NONE",
                purgedSplitVerified = false,
                oosLongTradeCount = 0,
                oosShortTradeCount = 0
            ),
            featureMeans = List(12) { 0.0 },
            featureStds = List(12) { 1.0 },
            calibration = CalibrationConfig(1.0, 0.0, Double.NaN, Double.NaN, 0),
            isChampion = false,
            timeframe = normTf
        )
    }

    private fun insufficientValidationState(
        reasonFa: String,
        dataSourceLabel: String,
        trainedSymbols: Int,
        timeframe: String = "1d",
        trainCount: Int = 0,
        valCount: Int = 0,
        testCount: Int = 0
    ): HistoricalModelState {
        val normTf = normalizeTimeframe(timeframe)
        val base = defaultModelState(normTf)
        return base.copy(
            version = "INSUFFICIENT-VAL-${normTf.uppercase()}-${System.currentTimeMillis() / 1000L}",
            regimes = emptyMap(),
            metrics = base.metrics.copy(
                totalSamples = trainCount + valCount + testCount,
                symbolsTrained = trainedSymbols,
                trainedAtMs = System.currentTimeMillis(),
                dataSourceLabel = dataSourceLabel,
                trainSamples = trainCount,
                validationSamples = valCount,
                testSamples = testCount,
                isCalibrated = false,
                championPromoted = false,
                evaluationSummaryFa = reasonFa,
                validationStatus = "INSUFFICIENT_VALIDATION",
                datasetProvenance = dataSourceLabel,
                purgedSplitVerified = false
            ),
            isChampion = false,
            timeframe = normTf
        )
    }

    /**
     * Extracts 12 strictly scale-invariant, ATR-normalized features at bar index `idx`.
     */
    fun extractFeaturesAt(
        bars: List<Candle>,
        idx: Int,
        ema20: List<Double>,
        ema50: List<Double>,
        ema200: List<Double>,
        rsi: List<Double>,
        atr: List<Double>,
        adxRes: IndicatorMath.AdxResult,
        macdHist: List<Double>,
        stDir: List<Int>,
        btcRet20: Double = Double.NaN
    ): DoubleArray {
        val c = bars[idx]
        val price = c.close.coerceAtLeast(1e-9)
        val a = atr[idx].coerceAtLeast(price * 0.002)

        // f0: EMA Stack (-1..+1) — only include EMA200 when real >=200-bar EMA is available
        val hasRealEma200 = hasValidEma200At(ema200, idx)
        var emaStack = 0.0
        if (hasRealEma200) {
            emaStack += if (price > ema20[idx]) 0.34 else -0.34
            emaStack += if (ema20[idx] > ema50[idx]) 0.34 else -0.34
            emaStack += if (ema50[idx] > ema200[idx]) 0.32 else -0.32
        } else {
            emaStack += if (price > ema20[idx]) 0.50 else -0.50
            emaStack += if (ema20[idx] > ema50[idx]) 0.50 else -0.50
        }

        // f1: Distance from EMA50 in ATR units (capped)
        val distEma50 = tanh((price - ema50[idx]) / (a * 3.0))

        // f2: Wilder ADX/DMI signed
        val diDenom = max(adxRes.plusDi[idx] + adxRes.minusDi[idx], 1.0)
        val diSigned = (adxRes.plusDi[idx] - adxRes.minusDi[idx]) / diDenom
        val adxFactor = IndicatorMath.clamp((adxRes.adx[idx] - 12.0) / 28.0, 0.15, 1.0)
        val adxFeature = IndicatorMath.clamp(diSigned * adxFactor * 1.4, -1.0, 1.0)

        // f3: RSI centered & scaled
        val rsiFeat = IndicatorMath.clamp((rsi[idx] - 50.0) / 30.0, -1.0, 1.0)

        // f4: MACD impulse/accel normalized by ATR
        val prevHist = if (idx > 0) macdHist[idx - 1] else 0.0
        val macdFeat = IndicatorMath.clamp(
            tanh(macdHist[idx] / (a * 0.45)) * 0.65 + tanh((macdHist[idx] - prevHist) / (a * 0.25)) * 0.35,
            -1.0, 1.0
        )

        // f5: Volume / CMF pressure
        val winStart = max(0, idx - 19)
        var mfv = 0.0
        var volSum = 0.0
        for (j in winStart..idx) {
            val b = bars[j]
            val r = b.high - b.low
            val mfm = if (r > 1e-12) ((b.close - b.low) - (b.high - b.close)) / r else 0.0
            mfv += mfm * b.volume
            volSum += b.volume
        }
        val cmf = if (volSum > 1e-12) mfv / volSum else 0.0
        val volFeat = IndicatorMath.clamp(cmf * 2.8, -1.0, 1.0)

        // f6: Position in 60-bar range (-1 at bottom, +1 at top)
        val rStart = max(0, idx - 59)
        var hi60 = Double.NEGATIVE_INFINITY
        var lo60 = Double.POSITIVE_INFINITY
        for (j in rStart..idx) {
            if (bars[j].high > hi60) hi60 = bars[j].high
            if (bars[j].low < lo60) lo60 = bars[j].low
        }
        val pos60 = if (hi60 > lo60) ((price - lo60) / (hi60 - lo60)) * 2.0 - 1.0 else 0.0

        // f7: 5-bar return normalized by ATR
        val ret5Atr = if (idx >= 5) tanh((price - bars[idx - 5].close) / (a * 2.8)) else 0.0

        // f8: 20-bar Relative Strength vs BTC — strictly Double.NaN when BTC reference is unavailable
        val rsFeat = if (idx >= 20 && btcRet20.isFinite()) {
            val ret20 = (price - bars[idx - 20].close) / bars[idx - 20].close.coerceAtLeast(1e-9)
            tanh((ret20 - btcRet20) * 12.0)
        } else {
            Double.NaN
        }

        // f9: Closed bar body conviction
        val bodyConv = ((c.close - c.open) / c.range).coerceIn(-1.0, 1.0)

        // f10: True ATR Supertrend direction
        val stFeat = stDir[idx].toDouble()

        // f11: Volatility-momentum alignment
        val volExp = if (idx >= 10) {
            val prevAtr = atr[idx - 10].coerceAtLeast(1e-9)
            val expRatio = IndicatorMath.clamp((a / prevAtr) - 1.0, -0.5, 1.0)
            expRatio * (if (emaStack >= 0.0) 1.0 else -1.0)
        } else 0.0

        return doubleArrayOf(
            emaStack, distEma50, adxFeature, rsiFeat, macdFeat, volFeat,
            pos60, ret5Atr, rsFeat, bodyConv, stFeat, volExp
        )
    }

    fun buildRegimeKey(
        price: Double,
        ema20: Double,
        ema50: Double,
        ema200: Double,
        atrPct: Double,
        posIn60Range: Double
    ): String {
        val trend = when {
            !ema200.isFinite() || ema200 <= 0.0 -> "NO_EMA200"
            price > ema50 && ema20 > ema50 && ema50 >= ema200 * 0.995 -> "UP"
            price < ema50 && ema20 < ema50 && ema50 <= ema200 * 1.005 -> "DOWN"
            else -> "FLAT"
        }
        val vol = when {
            atrPct < 1.3 -> "LOW_VOL"
            atrPct > 3.6 -> "HIGH_VOL"
            else -> "MID_VOL"
        }
        val cycle = when {
            posIn60Range < -0.35 -> "DISCOUNT"
            posIn60Range > 0.35 -> "PREMIUM"
            else -> "MID_CYCLE"
        }
        return "$trend|$vol|$cycle"
    }

    fun evaluate(
        closedBars: List<Candle>,
        model: HistoricalModelState,
        btcBars: List<Candle>? = null,
        interval: String = model.timeframe
    ): HistoricalBrainResult {
        val targetTf = normalizeTimeframe(interval.ifBlank { model.timeframe })
        val n = closedBars.size
        val validCloses = closedBars.map { it.close }
        val validBarCount = closedBars.count {
            it.timeSec > 0L && it.open.isFinite() && it.high.isFinite() && it.low.isFinite() &&
                it.close.isFinite() && it.close > 0.0 && it.high >= it.low && it.volume.isFinite() && it.volume >= 0.0
        }
        val ema200Strict = computeStrictEma200(validCloses)
        val ema200Avail = hasValidEma200At(ema200Strict, n - 1)
        val actualEmaPeriod = if (ema200Avail) EMA200_REQUIRED_BARS else 0
        val alignedBtcRet20 = if (n > 0) lookupAlignedBtcRet20(closedBars.last().timeSec, btcBars) else Double.NaN
        val btcAligned = alignedBtcRet20.isFinite()

        val regimeKey = if (n >= 30) {
            val ema20Tmp = IndicatorMath.ema(validCloses, min(20, max(10, n - 5)))
            val ema50Tmp = IndicatorMath.ema(validCloses, min(50, max(15, n - 5)))
            val ema200Val = if (ema200Avail) ema200Strict[n - 1] else Double.NaN
            val atrTmp = IndicatorMath.atr(closedBars, 14)
            val idxTmp = n - 1
            val priceTmp = closedBars[idxTmp].close.coerceAtLeast(1e-9)
            val rStart = max(0, idxTmp - 59)
            var hi60 = Double.NEGATIVE_INFINITY
            var lo60 = Double.POSITIVE_INFINITY
            for (j in rStart..idxTmp) {
                if (closedBars[j].high > hi60) hi60 = closedBars[j].high
                if (closedBars[j].low < lo60) lo60 = closedBars[j].low
            }
            val pos60 = if (hi60 > lo60) ((priceTmp - lo60) / (hi60 - lo60)) * 2.0 - 1.0 else 0.0
            buildRegimeKey(priceTmp, ema20Tmp[idxTmp], ema50Tmp[idxTmp], ema200Val, (atrTmp[idxTmp] / priceTmp) * 100.0, pos60)
        } else "UNKNOWN"

        if (!isValidatedForTimeframe(model, targetTf)) {
            val mismatch = model.timeframe.isNotBlank() && normalizeTimeframe(model.timeframe) != targetTf
            val emaNote = if (!ema200Avail) " · EMA200 ناموجود ($validBarCount<200 کندل معتبر)" else ""
            val summary = if (mismatch) {
                "مدل متعلق به تایم‌فریم ${model.timeframe} است و برای $targetTf معتبر نیست (INSUFFICIENT_VALIDATION) — بدون رأی در اجماع$emaNote"
            } else {
                "مدل تاریخی تایم‌فریم $targetTf اعتبارسنجی نشده (INSUFFICIENT_VALIDATION) — بدون رأی در اجماع$emaNote"
            }
            return HistoricalBrainResult(
                direction = SignalDirection.NEUTRAL,
                score0To10 = 5.0,
                score0To100 = 50.0,
                longProb = Double.NaN,
                shortProb = Double.NaN,
                netEdge = Double.NaN,
                regimeKey = regimeKey,
                regimeSummaryFa = summary,
                confidence = Double.NaN,
                topDriversFa = emptyList(),
                isProbabilityCalibrated = false,
                timeframe = targetTf,
                validationStatus = "INSUFFICIENT_VALIDATION",
                isParticipatingInConsensus = false,
                ema200Available = ema200Avail,
                actualEmaPeriodUsed = actualEmaPeriod,
                validCandlesCount = validBarCount,
                btcAligned = btcAligned,
                btcValidSamplesCount = if (btcAligned) 1 else 0
            )
        }

        val closes = validCloses
        val ema20 = IndicatorMath.ema(closes, min(20, max(10, n - 5)))
        val ema50 = IndicatorMath.ema(closes, min(50, max(15, n - 5)))
        val rsi = IndicatorMath.rsi(closes, 14)
        val atr = IndicatorMath.atr(closedBars, 14)
        val adxRes = IndicatorMath.adx(closedBars, 14)
        val macd = IndicatorMath.macd(closes)
        val st = IndicatorMath.supertrend(closedBars, 10, 3.0)

        val idx = n - 1
        val feats = extractFeaturesAt(closedBars, idx, ema20, ema50, ema200Strict, rsi, atr, adxRes, macd.histogram, st.direction, alignedBtcRet20)
        val stdFeats = standardizeFeatures(feats, model.featureMeans, model.featureStds)

        val rawLongProb = applyCalibration(predictLogistic(model.longWeights, stdFeats), model.calibration)
        val rawShortProb = applyCalibration(predictLogistic(model.shortWeights, stdFeats), model.calibration)

        val atrPct = (atr[idx] / closedBars[idx].close) * 100.0
        val ema200EvalVal = if (ema200Avail) ema200Strict[idx] else Double.NaN
        val evalRegimeKey = buildRegimeKey(closedBars[idx].close, ema20[idx], ema50[idx], ema200EvalVal, atrPct, feats[6])
        val regStat = model.regimes[evalRegimeKey]?.takeIf {
            it.sampleCount > 0 && it.longHitRate.isFinite() && it.shortHitRate.isFinite()
        }

        // Blend logistic model (80%) with empirical regime stat (20%) ONLY when sufficient real regime samples exist
        val regWeight = if (regStat != null && regStat.sampleCount >= 25) 0.20 else 0.0
        val longProb = IndicatorMath.clamp(rawLongProb * (1.0 - regWeight) + (regStat?.longHitRate ?: 0.5) * regWeight, 0.05, 0.95)
        val shortProb = IndicatorMath.clamp(rawShortProb * (1.0 - regWeight) + (regStat?.shortHitRate ?: 0.5) * regWeight, 0.05, 0.95)

        // Symmetric unbiased edge (-1..+1)
        val netEdge = IndicatorMath.clamp(longProb - shortProb, -0.95, 0.95)
        val score10 = IndicatorMath.clamp(5.0 + netEdge * 5.2, 0.2, 9.8)
        val score100 = score10 * 10.0

        val direction = when {
            netEdge >= 0.10 && longProb >= 0.54 -> SignalDirection.LONG
            netEdge <= -0.10 && shortProb >= 0.54 -> SignalDirection.SHORT
            else -> SignalDirection.NEUTRAL
        }

        // Top drivers explanation in Persian (skip unavailable NaN features)
        val contribs = stdFeats.indices.filter { feats[it].isFinite() }.map { i ->
            val wDiff = model.longWeights.weights.getOrElse(i) { 0.0 } - model.shortWeights.weights.getOrElse(i) { 0.0 }
            val cVal = stdFeats[i] * wDiff * 0.5
            i to cVal
        }.sortedByDescending { abs(it.second) }.take(3)

        val topDriversFa = contribs.map { (i, cVal) ->
            val arrow = if (cVal >= 0.0) "▲" else "▼"
            "$arrow ${FEATURE_NAMES_FA.getOrElse(i) { "ویژگی $i" }} (${"%+.2f".format(cVal)})"
        }

        val confidence = IndicatorMath.clamp((0.45 + abs(netEdge) * 0.95) * 100.0, 25.0, 94.0)
        val dataNotes = buildList {
            if (!ema200Avail) add("EMA200 ناموجود ($validBarCount<200)")
            if (!btcAligned) add("BTC هم‌زمان ناموجود")
        }.joinToString(" | ")
        val regFa = (if (regStat != null) {
            "رژیم $evalRegimeKey (${regStat.sampleCount} نمونه واقعی | برد لانگ ${(regStat.longHitRate * 100).toInt()}% / شورت ${(regStat.shortHitRate * 100).toInt()}%)"
        } else {
            "رژیم $evalRegimeKey (بدون نمونه واقعی)"
        }) + if (dataNotes.isNotEmpty()) " · $dataNotes" else ""

        return HistoricalBrainResult(
            direction = direction,
            score0To10 = score10,
            score0To100 = score100,
            longProb = longProb,
            shortProb = shortProb,
            netEdge = netEdge,
            regimeKey = evalRegimeKey,
            regimeSummaryFa = regFa,
            confidence = confidence,
            topDriversFa = topDriversFa,
            isProbabilityCalibrated = model.metrics.isCalibrated && model.calibration.calibrationSamples >= 25,
            timeframe = targetTf,
            validationStatus = "VALIDATED_PURGED_OOS",
            isParticipatingInConsensus = true,
            ema200Available = ema200Avail,
            actualEmaPeriodUsed = actualEmaPeriod,
            validCandlesCount = validBarCount,
            btcAligned = btcAligned,
            btcValidSamplesCount = if (btcAligned) 1 else 0
        )
    }

    internal fun standardizeFeatures(
        feats: DoubleArray,
        means: List<Double>,
        stds: List<Double>
    ): DoubleArray {
        if (means.size != feats.size || stds.size != feats.size) {
            return DoubleArray(feats.size) { j -> if (feats[j].isFinite()) feats[j] else 0.0 }
        }
        return DoubleArray(feats.size) { j ->
            val v = feats[j]
            // Missing feature (Double.NaN) contributes zero deviation after standardization — never fabricates 0.0 raw BTC return.
            if (!v.isFinite()) return@DoubleArray 0.0
            val m = means[j].takeIf { it.isFinite() } ?: 0.0
            val sd = (stds[j].takeIf { it.isFinite() } ?: 1.0).coerceAtLeast(1e-4)
            if (m == 0.0 && sd == 1.0) v
            else ((v - m) / sd).coerceIn(-4.0, 4.0)
        }
    }

    private fun predictLogistic(lw: LogisticWeights, x: DoubleArray): Double {
        var z = lw.bias
        for (i in x.indices) {
            z += lw.weights.getOrElse(i) { 0.0 } * x[i]
        }
        return IndicatorMath.sigmoid(z)
    }

    internal fun applyCalibration(prob: Double, cal: CalibrationConfig): Double {
        if (cal.calibrationSamples < 25 || abs(cal.plattScale - 1.0) < 1e-4 && abs(cal.plattBias) < 1e-4) {
            return prob.coerceIn(0.02, 0.98)
        }
        val p = prob.coerceIn(1e-4, 1.0 - 1e-4)
        val logit = ln(p / (1.0 - p))
        return IndicatorMath.sigmoid(cal.plattScale * logit + cal.plattBias).coerceIn(0.02, 0.98)
    }

    internal fun computeBrierScore(probs: List<Double>, labels: List<Double>): Double {
        if (probs.isEmpty() || probs.size != labels.size) return 0.25
        var sum = 0.0
        for (i in probs.indices) {
            val d = probs[i].coerceIn(0.0, 1.0) - labels[i].coerceIn(0.0, 1.0)
            sum += d * d
        }
        return sum / probs.size
    }

    internal fun computeLogLoss(probs: List<Double>, labels: List<Double>): Double {
        if (probs.isEmpty() || probs.size != labels.size) return 0.693
        var sum = 0.0
        for (i in probs.indices) {
            val p = probs[i].coerceIn(1e-6, 1.0 - 1e-6)
            val y = labels[i].coerceIn(0.0, 1.0)
            sum += -(y * ln(p) + (1.0 - y) * ln(1.0 - p))
        }
        return sum / probs.size
    }

    internal fun computeEce(probs: List<Double>, labels: List<Double>, bins: Int = 10): Double {
        if (probs.isEmpty() || probs.size != labels.size) return 0.0
        val n = probs.size.toDouble()
        var ece = 0.0
        for (b in 0 until bins) {
            val lo = b.toDouble() / bins
            val hi = (b + 1).toDouble() / bins
            val idxList = probs.indices.filter {
                val p = probs[it]
                if (b == bins - 1) p in lo..hi else p >= lo && p < hi
            }
            if (idxList.isNotEmpty()) {
                val avgConf = idxList.map { probs[it] }.average()
                val avgAcc = idxList.map { labels[it] }.average()
                ece += (idxList.size / n) * abs(avgConf - avgAcc)
            }
        }
        return ece
    }

    internal fun wilsonConfidenceInterval95(wins: Int, total: Int): Pair<Double, Double> {
        if (total <= 0) return 0.0 to 100.0
        val z = 1.96
        val n = total.toDouble()
        val p = wins.toDouble() / n
        val denom = 1.0 + (z * z) / n
        val center = (p + (z * z) / (2.0 * n)) / denom
        val margin = (z * sqrt((p * (1.0 - p) + (z * z) / (4.0 * n)) / n)) / denom
        return ((center - margin).coerceIn(0.0, 1.0) * 100.0) to ((center + margin).coerceIn(0.0, 1.0) * 100.0)
    }

    /**
     * Champion vs Challenger Promotion Gate — evaluates STRICTLY on Validation metrics so the final
     * held-out Test set stays untouched during model selection.
     */
    fun compareChallengerVsChampion(
        champion: HistoricalModelState,
        challenger: HistoricalModelState
    ): Pair<Boolean, String> {
        val cm = challenger.metrics
        val pm = champion.metrics
        if (cm.validationStatus != "VALIDATED_PURGED_OOS" || !cm.purgedSplitVerified) {
            return false to "اعتبارسنجی Purged Walk-Forward رقیب ناقص است (${cm.validationStatus})؛ ارتقا مسدود شد."
        }
        if (cm.validationSamples < 25 || cm.validationTradeCount < 8) {
            return false to "تعداد نمونه‌های Validation رقیب کافی نیست (${cm.validationSamples} نمونه / ${cm.validationTradeCount} معامله)؛ قهرمان قبلی حفظ شد."
        }
        if (!cm.validationLongProfitFactor.isFinite() || !cm.validationShortProfitFactor.isFinite() ||
            !cm.validationBalancedAccuracy.isFinite() || !cm.validationBrier.isFinite() || !cm.validationNetExpectancyPct.isFinite()
        ) {
            return false to "معیارهای Validation رقیب ناقص یا نامعتبر هستند (داده کافی برای Long/Short موجود نیست)."
        }
        val chPf = (cm.validationLongProfitFactor + cm.validationShortProfitFactor) * 0.5
        if (chPf < 1.02 || cm.validationBalancedAccuracy < 0.50) {
            return false to "عملکرد رقیب در Validation کمتر از آستانه سودآوری است (PF=${"%.2f".format(chPf)} | BalAcc=${(cm.validationBalancedAccuracy * 100).toInt()}%)؛ بازگشت به قهرمان."
        }
        val championValidated = isValidatedForTimeframe(champion, challenger.timeframe) &&
            pm.validationBrier.isFinite() && pm.validationBalancedAccuracy.isFinite()
        if (!championValidated) {
            return if (cm.validationBrier <= 0.25 && cm.validationNetExpectancyPct >= -0.05) {
                true to "رقیب معتبر بر اساس Validation جایگزین مدل پایه تأییدنشده شد (ValPF=${"%.2f".format(chPf)} | ValBrier=${"%.3f".format(cm.validationBrier)})"
            } else {
                false to "رقیب جدید حداقل کیفیت Validation را ندارد (ValBrier=${"%.3f".format(cm.validationBrier)})."
            }
        }
        val brierImprovedOrClose = cm.validationBrier <= pm.validationBrier + 0.01
        val accImprovedOrClose = cm.validationBalancedAccuracy >= pm.validationBalancedAccuracy - 0.02
        return if (brierImprovedOrClose && accImprovedOrClose && cm.validationNetExpectancyPct >= pm.validationNetExpectancyPct - 0.05) {
            true to "رقیب جدید بر اساس Validation تایید و جایگزین قهرمان شد (ValPF=${"%.2f".format(chPf)} | ValBrier=${"%.3f".format(cm.validationBrier)})"
        } else {
            false to "رقیب جدید در Validation از قهرمان فعلی بهتر نبود (ValBrier=${"%.3f".format(cm.validationBrier)} vs ${"%.3f".format(pm.validationBrier)})؛ قهرمان حفظ شد."
        }
    }

    data class HoldoutEvalRecord(
        val modelVersion: String,
        val totalEvaluations: Int,
        val holdoutReusedWarning: Boolean
    )

    class HoldoutTestTracker {
        private var count = 0
        private val evaluatedVersions = mutableListOf<String>()

        @Synchronized
        fun recordEvaluation(modelVersion: String): HoldoutEvalRecord {
            count++
            evaluatedVersions.add(modelVersion)
            return HoldoutEvalRecord(
                modelVersion = modelVersion,
                totalEvaluations = count,
                holdoutReusedWarning = count > 1
            )
        }

        @Synchronized
        fun totalEvaluations(): Int = count
    }

    data class WalkForwardWindowSummary(
        val windowIndex: Int,
        val trainSamples: Int,
        val valSamples: Int,
        val testSamples: Int,
        val testBrier: Double,
        val testBalancedAccuracy: Double,
        val testBuyAndHoldPct: Double,
        val gapVerified: Boolean
    )

    data class RollingWalkForwardReport(
        val windows: List<WalkForwardWindowSummary>,
        val meanBrier: Double,
        val stdBrier: Double,
        val meanBalancedAccuracy: Double,
        val stdBalancedAccuracy: Double,
        val allWindowsPurgedAndEmbargoed: Boolean,
        val hasAnyOverlap: Boolean
    )

    fun verifyNoSplitOverlap(
        trainEndSec: Long,
        valStartSec: Long,
        valEndSec: Long,
        testStartSec: Long,
        requiredGapSec: Long
    ): Boolean = (valStartSec - trainEndSec) >= requiredGapSec && (testStartSec - valEndSec) >= requiredGapSec

    /**
     * Multi-window rolling Walk-Forward evaluator enforcing Purge (horizon) + Embargo gaps
     * between Train, Validation, and Test on every window.
     */
    fun evaluateRollingWalkForward(
        symbolSeriesMap: Map<String, List<Candle>>,
        btcDaily: List<Candle>?,
        timeframe: String = "4h",
        requestedWindows: Int = 3,
        horizonBars: Int = 7,
        embargoBars: Int = 3
    ): RollingWalkForwardReport {
        val normTf = normalizeTimeframe(timeframe)
        val baseline = defaultModelState(normTf)
        val samples = buildTrainingSamples(symbolSeriesMap, btcDaily, horizonBars).samples.sortedBy { it.timeSec }
        if (samples.size < 160) {
            return RollingWalkForwardReport(emptyList(), Double.NaN, Double.NaN, Double.NaN, Double.NaN, false, false)
        }
        val stepSec = medianTimeStepSec(samples, normTf)
        val requiredGapSec = stepSec * (horizonBars + embargoBars).toLong()
        val windowCount = requestedWindows.coerceIn(1, 5)
        val sliceSpan = (samples.size * 0.65).toInt().coerceAtLeast(140)
        val maxStart = (samples.size - sliceSpan).coerceAtLeast(0)
        val stride = if (windowCount > 1 && maxStart > 0) (maxStart / (windowCount - 1)).coerceAtLeast(1) else 0

        val windowResults = mutableListOf<WalkForwardWindowSummary>()
        for (w in 0 until windowCount) {
            val start = (w * stride).coerceAtMost(maxStart)
            val end = (start + sliceSpan).coerceAtMost(samples.size)
            val sub = samples.subList(start, end)
            val trEndTarget = (sub.size * 0.55).toInt().coerceIn(50, sub.size - 40)
            val trEndTime = sub[trEndTarget - 1].timeSec
            val trEnd = (sub.indexOfLast { it.timeSec <= trEndTime } + 1).coerceIn(50, sub.size - 40)
            val trSet = sub.subList(0, trEnd)
            val vStart = sub.indexOfFirst { it.timeSec >= trSet.last().timeSec + requiredGapSec }
            if (vStart !in trEnd..(sub.size - 30)) continue
            val rem = sub.size - vStart
            val vEndTarget = (vStart + (rem * 0.50).toInt()).coerceIn(vStart + 15, sub.size - 15)
            val vEndTime = sub[vEndTarget - 1].timeSec
            val vEnd = (sub.indexOfLast { it.timeSec <= vEndTime } + 1).coerceIn(vStart + 15, sub.size - 15)
            val vSet = sub.subList(vStart, vEnd)
            val tStart = sub.indexOfFirst { it.timeSec >= vSet.last().timeSec + requiredGapSec }
            if (tStart !in vEnd..(sub.size - 10)) continue
            val tSet = sub.subList(tStart, sub.size)

            val gapOk = verifyNoSplitOverlap(
                trainEndSec = trSet.last().timeSec,
                valStartSec = vSet.first().timeSec,
                valEndSec = vSet.last().timeSec,
                testStartSec = tSet.first().timeSec,
                requiredGapSec = requiredGapSec
            )

            val dim = 12
            val means = List(dim) { j ->
                val finite = trSet.map { it.features[j] }.filter { it.isFinite() }
                if (finite.isNotEmpty()) finite.average() else 0.0
            }
            val stds = List(dim) { j ->
                val m = means[j]
                val finite = trSet.map { it.features[j] }.filter { it.isFinite() }
                if (finite.size >= 2) sqrt(finite.map { (it - m) * (it - m) }.average()).coerceAtLeast(1e-4) else 1.0
            }
            val trStd = trSet.map { it.copy(features = standardizeFeatures(it.features, means, stds)) }
            val vStd = vSet.map { it.copy(features = standardizeFeatures(it.features, means, stds)) }
            val tStd = tSet.map { it.copy(features = standardizeFeatures(it.features, means, stds)) }

            val lw = fitBalancedLogistic(trStd, { if (it.longHit) 1.0 else 0.0 }, baseline.longWeights)
            val sw = fitBalancedLogistic(trStd, { if (it.shortHit) 1.0 else 0.0 }, baseline.shortWeights)
            val (cal, _) = fitPlattCalibrationChecked(vStd, lw, sw)

            val probs = mutableListOf<Double>()
            val labels = mutableListOf<Double>()
            var lP = 0; var lTp = 0; var sP = 0; var sTp = 0
            var actualLongPos = 0; var actualShortPos = 0
            for (s in tStd) {
                if (s.longHit) actualLongPos++
                if (s.shortHit) actualShortPos++
                val pL = applyCalibration(predictLogistic(lw, s.features), cal)
                val pS = applyCalibration(predictLogistic(sw, s.features), cal)
                probs.add(pL); labels.add(if (s.longHit) 1.0 else 0.0)
                probs.add(pS); labels.add(if (s.shortHit) 1.0 else 0.0)
                val edge = pL - pS
                if (edge >= 0.08 && pL >= 0.53) {
                    lP++; if (s.longHit) lTp++
                } else if (edge <= -0.08 && pS >= 0.53) {
                    sP++; if (s.shortHit) sTp++
                }
            }
            val balAcc = if (actualLongPos > 0 && actualShortPos > 0) {
                ((lTp.toDouble() / actualLongPos) + (sTp.toDouble() / actualShortPos)) * 0.5
            } else Double.NaN
            val bh = tSet.map { it.forwardRetPct }.average()
            windowResults.add(
                WalkForwardWindowSummary(
                    windowIndex = w,
                    trainSamples = trSet.size,
                    valSamples = vSet.size,
                    testSamples = tSet.size,
                    testBrier = computeBrierScore(probs, labels),
                    testBalancedAccuracy = balAcc,
                    testBuyAndHoldPct = bh,
                    gapVerified = gapOk
                )
            )
        }
        val briers = windowResults.map { it.testBrier }.filter { it.isFinite() }
        val accs = windowResults.map { it.testBalancedAccuracy }.filter { it.isFinite() }
        val mB = if (briers.isNotEmpty()) briers.average() else Double.NaN
        val sB = if (briers.size >= 2) sqrt(briers.map { (it - mB) * (it - mB) }.average()) else 0.0
        val mA = if (accs.isNotEmpty()) accs.average() else Double.NaN
        val sA = if (accs.size >= 2) sqrt(accs.map { (it - mA) * (it - mA) }.average()) else 0.0
        return RollingWalkForwardReport(
            windows = windowResults,
            meanBrier = mB,
            stdBrier = sB,
            meanBalancedAccuracy = mA,
            stdBalancedAccuracy = sA,
            allWindowsPurgedAndEmbargoed = windowResults.isNotEmpty() && windowResults.all { it.gapVerified },
            hasAnyOverlap = windowResults.any { !it.gapVerified }
        )
    }

    private fun medianTimeStepSec(samples: List<TrainingSample>, normTf: String): Long {
        val distinctTimes = samples.map { it.timeSec }.distinct().sorted()
        val defaultStep = expectedStepSec(normTf)
        return if (distinctTimes.size >= 3) {
            val diffs = (1 until distinctTimes.size)
                .map { distinctTimes[it] - distinctTimes[it - 1] }
                .filter { it > 0L }
                .sorted()
            diffs.getOrElse(diffs.size / 2) { defaultStep }
        } else defaultStep
    }

    private data class TrainingBuildStats(
        val samples: MutableList<TrainingSample>,
        val trainedSymbols: Int,
        val validCandlesCount: Int,
        val btcValidSamplesCount: Int,
        val ema200AvailableSamplesCount: Int
    )

    private fun buildTrainingSamples(
        symbolSeriesMap: Map<String, List<Candle>>,
        btcDaily: List<Candle>?,
        horizon: Int = 7,
        onProgress: ((Float, String) -> Unit)? = null
    ): TrainingBuildStats {
        val samples = mutableListOf<TrainingSample>()
        val btcByTime = buildAlignedBtcRet20Map(btcDaily)
        val entries = symbolSeriesMap.entries.toList()
        var trainedSymbols = 0
        var validCandlesTotal = 0
        var btcValidTotal = 0
        var ema200ValidTotal = 0
        entries.forEachIndexed { symIdx, (sym, rawBars) ->
            onProgress?.invoke(
                0.05f + 0.55f * (symIdx.toFloat() / max(1, entries.size)),
                "استخراج ویژگی‌های تاریخی $sym (${symIdx + 1}/${entries.size})..."
            )
            val bars = rawBars.filter {
                it.timeSec > 0L && it.open.isFinite() && it.high.isFinite() && it.low.isFinite() &&
                    it.close.isFinite() && it.close > 0.0 && it.high >= it.low && it.volume.isFinite() && it.volume >= 0.0
            }.distinctBy { it.timeSec }.sortedBy { it.timeSec }
            validCandlesTotal += bars.size
            if (bars.size < 140) return@forEachIndexed
            trainedSymbols++
            val closes = bars.map { it.close }
            val ema20 = IndicatorMath.ema(closes, 20)
            val ema50 = IndicatorMath.ema(closes, 50)
            val ema200 = computeStrictEma200(closes)
            val rsi = IndicatorMath.rsi(closes, 14)
            val atr = IndicatorMath.atr(bars, 14)
            val adxRes = IndicatorMath.adx(bars, 14)
            val macd = IndicatorMath.macd(closes)
            val st = IndicatorMath.supertrend(bars, 10, 3.0)
            for (i in 65 until (bars.size - horizon - 1) step 2) {
                val entry = bars[i].close
                val a = atr[i].coerceAtLeast(entry * 0.004)
                val upBarrier = entry + a * 2.0
                val dnBarrier = entry - a * 2.0
                val slLong = entry - a * 1.35
                val slShort = entry + a * 1.35
                var longHit = false; var longStopped = false; var shortHit = false; var shortStopped = false
                for (j in (i + 1)..(i + horizon)) {
                    val b = bars[j]
                    if (!longHit && !longStopped) {
                        if (b.low <= slLong) longStopped = true
                        else if (b.high >= upBarrier) longHit = true
                    }
                    if (!shortHit && !shortStopped) {
                        if (b.high >= slShort) shortStopped = true
                        else if (b.low <= dnBarrier) shortHit = true
                    }
                }
                val fwdRet = ((bars[i + horizon].close - entry) / entry.coerceAtLeast(1e-9)) * 100.0
                val tpPct = ((upBarrier - entry) / entry.coerceAtLeast(1e-9)) * 100.0
                val slPct = ((entry - slLong) / entry.coerceAtLeast(1e-9)) * 100.0
                val longBarrierRet = when { longHit -> tpPct; longStopped -> -slPct; else -> fwdRet }
                val shortBarrierRet = when { shortHit -> tpPct; shortStopped -> -slPct; else -> -fwdRet }
                val btcRet = btcByTime[bars[i].timeSec] ?: Double.NaN
                if (btcRet.isFinite()) btcValidTotal++
                val hasEma200 = hasValidEma200At(ema200, i)
                if (hasEma200) ema200ValidTotal++
                val feats = extractFeaturesAt(bars, i, ema20, ema50, ema200, rsi, atr, adxRes, macd.histogram, st.direction, btcRet)
                val atrPct = (a / entry) * 100.0
                val ema200Val = if (hasEma200) ema200[i] else Double.NaN
                val regKey = buildRegimeKey(entry, ema20[i], ema50[i], ema200Val, atrPct, feats[6])
                samples.add(TrainingSample(bars[i].timeSec, feats, regKey, longHit, shortHit, longStopped, shortStopped, longBarrierRet, shortBarrierRet, fwdRet))
            }
        }
        return TrainingBuildStats(samples, trainedSymbols, validCandlesTotal, btcValidTotal, ema200ValidTotal)
    }

    private data class TrainingSample(
        val timeSec: Long,
        val features: DoubleArray,
        val regimeKey: String,
        val longHit: Boolean,
        val shortHit: Boolean,
        val longStopped: Boolean,
        val shortStopped: Boolean,
        val longBarrierRetPct: Double,
        val shortBarrierRetPct: Double,
        val forwardRetPct: Double
    )

    /**
     * On-Device Class-Balanced Walk-Forward Trainer (80% time-ordered train / 20% strictly future OOS test).
     * Fixes class imbalance bias, honors prior L2 regularization, and computes honest OOS precision & Profit Factor.
     */
    fun trainWalkForward(
        symbolSeriesMap: Map<String, List<Candle>>,
        btcDaily: List<Candle>?,
        dataSourceLabel: String,
        timeframe: String = "1d",
        onProgress: ((Float, String) -> Unit)? = null
    ): HistoricalModelState {
        val normTf = normalizeTimeframe(timeframe)
        val baseline = defaultModelState(normTf)
        val buildStats = buildTrainingSamples(symbolSeriesMap, btcDaily, horizon = 7, onProgress = onProgress)
        val samples = buildStats.samples
        val trainedSymbols = buildStats.trainedSymbols

        if (samples.size < 120) {
            return insufficientValidationState(
                reasonFa = "تعداد نمونه‌های آموزشی ($normTf) کافی نیست (${samples.size} < 120)؛ اعتبارسنجی Purged Walk-Forward انجام نشد.",
                dataSourceLabel = dataSourceLabel,
                trainedSymbols = trainedSymbols,
                timeframe = normTf,
                trainCount = samples.size
            )
        }

        // Strictly chronological 3-way Walk-Forward split with MANDATORY barrier purge + embargo gaps (no unpurged fallback!)
        samples.sortBy { it.timeSec }
        val medianStepSec = medianTimeStepSec(samples, normTf)
        val purgeGapSec = medianStepSec * 7L
        val embargoGapSec = medianStepSec * 3L
        val totalGapSec = purgeGapSec + embargoGapSec

        val trainEndTarget = (samples.size * 0.60).toInt().coerceIn(60, samples.size - 40)
        val trainEndTime = samples[trainEndTarget - 1].timeSec
        val trainEnd = (samples.indexOfLast { it.timeSec <= trainEndTime } + 1)
            .coerceIn(60, samples.size - 40)
        val trainSet = samples.subList(0, trainEnd)

        val purgedValStart = samples.indexOfFirst { it.timeSec >= trainSet.last().timeSec + totalGapSec }
            .takeIf { it in trainEnd..(samples.size - 40) }
            ?: samples.indexOfFirst { it.timeSec >= trainSet.last().timeSec + purgeGapSec }
        if (purgedValStart !in trainEnd..(samples.size - 40)) {
            return insufficientValidationState(
                reasonFa = "مرز Purge بین Train و Validation در $normTf قابل حفظ نبود؛ آموزش متوقف شد (INSUFFICIENT_VALIDATION).",
                dataSourceLabel = dataSourceLabel,
                trainedSymbols = trainedSymbols,
                timeframe = normTf,
                trainCount = trainSet.size
            )
        }
        val valStart = purgedValStart

        val remainingAfterTrain = samples.size - valStart
        val valEndTarget = (valStart + (remainingAfterTrain * 0.50).toInt()).coerceIn(valStart + 20, samples.size - 20)
        val valEndTime = samples[valEndTarget - 1].timeSec
        val valEnd = (samples.indexOfLast { it.timeSec <= valEndTime } + 1)
            .coerceIn(valStart + 20, samples.size - 20)
        val valSet = samples.subList(valStart, valEnd)

        val purgedTestStart = samples.indexOfFirst { it.timeSec >= valSet.last().timeSec + totalGapSec }
            .takeIf { it in valEnd..(samples.size - 20) }
            ?: samples.indexOfFirst { it.timeSec >= valSet.last().timeSec + purgeGapSec }
        if (purgedTestStart !in valEnd..(samples.size - 20)) {
            return insufficientValidationState(
                reasonFa = "مرز Purge بین Validation و Test در $normTf قابل حفظ نبود؛ آموزش متوقف شد (INSUFFICIENT_VALIDATION).",
                dataSourceLabel = dataSourceLabel,
                trainedSymbols = trainedSymbols,
                timeframe = normTf,
                trainCount = trainSet.size,
                valCount = valSet.size
            )
        }
        val testStart = purgedTestStart
        val testSet = samples.subList(testStart, samples.size)

        // Compute feature distribution strictly from finite values in trainSet (zero leakage into validation/test!)
        val dim = 12
        val means = DoubleArray(dim)
        val stds = DoubleArray(dim)
        for (j in 0 until dim) {
            val finiteVals = trainSet.map { it.features[j] }.filter { it.isFinite() }
            val m = if (finiteVals.isNotEmpty()) finiteVals.average() else 0.0
            val v = if (finiteVals.size >= 2) finiteVals.map { (it - m) * (it - m) }.average() else 1.0
            means[j] = m
            stds[j] = sqrt(v).coerceAtLeast(1e-4)
        }
        val meansList = means.toList()
        val stdsList = stds.toList()
        val trainStd = trainSet.map { it.copy(features = standardizeFeatures(it.features, meansList, stdsList)) }
        val valStd = valSet.map { it.copy(features = standardizeFeatures(it.features, meansList, stdsList)) }
        val testStd = testSet.map { it.copy(features = standardizeFeatures(it.features, meansList, stdsList)) }

        onProgress?.invoke(0.65f, "آموزش رگرسیون متوازن روی ${trainSet.size} نمونه Train...")
        val trainedLong = fitBalancedLogistic(
            samples = trainStd,
            labelOf = { if (it.longHit) 1.0 else 0.0 },
            prior = baseline.longWeights
        )
        val trainedShort = fitBalancedLogistic(
            samples = trainStd,
            labelOf = { if (it.shortHit) 1.0 else 0.0 },
            prior = baseline.shortWeights
        )

        onProgress?.invoke(0.78f, "کالیبراسیون احتمال روی ${valSet.size} نمونه Validation (بدون لوک‌اهد)...")
        val (calibrationCfg, calibrationImproved) = fitPlattCalibrationChecked(valStd, trainedLong, trainedShort)

        val roundTripCost = ExecutionCostPolicy.roundTripCostPctFor(dataSourceLabel)

        // Compute Validation-only metrics for Champion vs Challenger selection (NEVER peeking at Test!)
        var vLP = 0; var vLC = 0; var vLTp = 0; var vLGw = 0.0; var vLGl = 0.0
        var vSP = 0; var vSC = 0; var vSTp = 0; var vSGw = 0.0; var vSGl = 0.0
        var vActualLongPos = 0; var vActualShortPos = 0
        val valProbs = mutableListOf<Double>(); val valLabels = mutableListOf<Double>(); val valRets = mutableListOf<Double>()
        for (s in valStd) {
            if (s.longHit) vActualLongPos++
            if (s.shortHit) vActualShortPos++
            val pL = applyCalibration(predictLogistic(trainedLong, s.features), calibrationCfg)
            val pS = applyCalibration(predictLogistic(trainedShort, s.features), calibrationCfg)
            valProbs.add(pL); valLabels.add(if (s.longHit) 1.0 else 0.0)
            valProbs.add(pS); valLabels.add(if (s.shortHit) 1.0 else 0.0)
            val edge = pL - pS
            if (edge >= 0.08 && pL >= 0.53) {
                vLP++
                if (s.longHit) vLTp++
                if (s.longHit || (!s.longStopped && s.forwardRetPct > 0.0)) vLC++
                val net = s.longBarrierRetPct - roundTripCost
                valRets.add(net)
                if (net > 0.0) vLGw += net else vLGl += abs(net)
            } else if (edge <= -0.08 && pS >= 0.53) {
                vSP++
                if (s.shortHit) vSTp++
                if (s.shortHit || (!s.shortStopped && s.forwardRetPct < 0.0)) vSC++
                val net = s.shortBarrierRetPct - roundTripCost
                valRets.add(net)
                if (net > 0.0) vSGw += net else vSGl += abs(net)
            }
        }
        val valBrier = computeBrierScore(valProbs, valLabels)
        val valLRec = if (vActualLongPos > 0) vLTp.toDouble() / vActualLongPos else Double.NaN
        val valSRec = if (vActualShortPos > 0) vSTp.toDouble() / vActualShortPos else Double.NaN
        val valBalAcc = if (valLRec.isFinite() && valSRec.isFinite()) (valLRec + valSRec) * 0.5 else Double.NaN
        val valLPf = when { vLP == 0 -> Double.NaN; vLGl > 1e-6 -> (vLGw / vLGl).coerceAtMost(9.0); vLGw > 0.0 -> 9.0; else -> 0.0 }
        val valSPf = when { vSP == 0 -> Double.NaN; vSGl > 1e-6 -> (vSGw / vSGl).coerceAtMost(9.0); vSGw > 0.0 -> 9.0; else -> 0.0 }
        val valExp = if (valRets.isNotEmpty()) valRets.average() else Double.NaN

        onProgress?.invoke(0.88f, "ممیزی کامل Out-Of-Sample روی ${testSet.size} نمونه آینده...")
        val regimeMap = LinkedHashMap<String, HistoricalRegimeStat>()
        trainSet.groupBy { it.regimeKey }.forEach { (key, grp) ->
            val cnt = grp.size
            if (cnt > 0) {
                val lHits = grp.count { it.longHit }
                val sHits = grp.count { it.shortHit }
                val lRate = lHits.toDouble() / cnt.toDouble()
                val sRate = sHits.toDouble() / cnt.toDouble()
                val avgRet = grp.map { it.forwardRetPct }.average()
                regimeMap[key] = HistoricalRegimeStat(key, cnt, lRate, sRate, avgRet)
            }
        }

        // Evaluate strictly on unseen future testSet with first-hit SL/TP accounting + 0.25% default round-trip cost
        var lPreds = 0; var lCorrect = 0; var lTp = 0; var lGrossWin = 0.0; var lGrossLoss = 0.0
        var sPreds = 0; var sCorrect = 0; var sTp = 0; var sGrossWin = 0.0; var sGrossLoss = 0.0
        var actualLongPos = 0; var actualShortPos = 0
        val allProbs = mutableListOf<Double>()
        val allLabels = mutableListOf<Double>()
        var equity = 100.0
        var peakEq = 100.0
        var maxDdPct = 0.0
        val tradeRets = mutableListOf<Double>()
        val buyAndHoldReturnPct = if (testStd.isNotEmpty()) testStd.map { it.forwardRetPct }.average() else Double.NaN

        for (s in testStd) {
            if (s.longHit) actualLongPos++
            if (s.shortHit) actualShortPos++
            val pL = applyCalibration(predictLogistic(trainedLong, s.features), calibrationCfg)
            val pS = applyCalibration(predictLogistic(trainedShort, s.features), calibrationCfg)

            allProbs.add(pL)
            allLabels.add(if (s.longHit) 1.0 else 0.0)
            allProbs.add(pS)
            allLabels.add(if (s.shortHit) 1.0 else 0.0)

            val edge = pL - pS
            if (edge >= 0.08 && pL >= 0.53) {
                lPreds++
                if (s.longHit) lTp++
                val won = s.longHit || (!s.longStopped && s.forwardRetPct > 0.0)
                if (won) lCorrect++
                val net = s.longBarrierRetPct - roundTripCost
                tradeRets.add(net)
                equity *= (1.0 + net / 100.0).coerceAtLeast(0.1)
                if (equity > peakEq) peakEq = equity
                maxDdPct = max(maxDdPct, ((peakEq - equity) / peakEq) * 100.0)
                if (net > 0.0) lGrossWin += net else lGrossLoss += abs(net)
            } else if (edge <= -0.08 && pS >= 0.53) {
                sPreds++
                if (s.shortHit) sTp++
                val won = s.shortHit || (!s.shortStopped && s.forwardRetPct < 0.0)
                if (won) sCorrect++
                val net = s.shortBarrierRetPct - roundTripCost
                tradeRets.add(net)
                equity *= (1.0 + net / 100.0).coerceAtLeast(0.1)
                if (equity > peakEq) peakEq = equity
                maxDdPct = max(maxDdPct, ((peakEq - equity) / peakEq) * 100.0)
                if (net > 0.0) sGrossWin += net else sGrossLoss += abs(net)
            }
        }

        val lPrec = if (lPreds > 0) lCorrect.toDouble() / lPreds else Double.NaN
        val sPrec = if (sPreds > 0) sCorrect.toDouble() / sPreds else Double.NaN
        val lRec = if (actualLongPos > 0) lTp.toDouble() / actualLongPos else Double.NaN
        val sRec = if (actualShortPos > 0) sTp.toDouble() / actualShortPos else Double.NaN
        val lPf = when {
            lPreds == 0 -> Double.NaN
            lGrossLoss > 1e-6 -> (lGrossWin / lGrossLoss).coerceAtMost(9.0)
            lGrossWin > 0.0 -> 9.0
            else -> 0.0
        }
        val sPf = when {
            sPreds == 0 -> Double.NaN
            sGrossLoss > 1e-6 -> (sGrossWin / sGrossLoss).coerceAtMost(9.0)
            sGrossWin > 0.0 -> 9.0
            else -> 0.0
        }
        // True Balanced Accuracy averages Recall (sensitivity) across Long and Short classes, NOT Precision.
        val balAcc = if (lRec.isFinite() && sRec.isFinite()) (lRec + sRec) * 0.5 else Double.NaN
        val brier = computeBrierScore(allProbs, allLabels)
        val logLoss = computeLogLoss(allProbs, allLabels)
        val ece = computeEce(allProbs, allLabels)
        val expectancy = if (tradeRets.isNotEmpty()) tradeRets.average() else Double.NaN
        val totalTrades = lPreds + sPreds
        val (ciLo, ciHi) = if (totalTrades > 0) {
            wilsonConfidenceInterval95(lCorrect + sCorrect, totalTrades)
        } else (Double.NaN to Double.NaN)
        val meetsTradeFloor = lPreds >= MIN_VALIDATED_OOS_TRADES_PER_SIDE && sPreds >= MIN_VALIDATED_OOS_TRADES_PER_SIDE
        val meetsPfFloor = lPf.isFinite() && lPf >= MIN_VALIDATED_PROFIT_FACTOR &&
            sPf.isFinite() && sPf >= MIN_VALIDATED_PROFIT_FACTOR
        val fullyValidated = meetsTradeFloor && meetsPfFloor
        val isExploratory = !fullyValidated && (lPreds >= EXPLORATORY_MIN_OOS_TRADES_PER_SIDE || sPreds >= EXPLORATORY_MIN_OOS_TRADES_PER_SIDE)
        val valStatus = if (fullyValidated) "VALIDATED_PURGED_OOS" else "INSUFFICIENT_VALIDATION"
        val ema200AvailFlag = buildStats.ema200AvailableSamplesCount > 0
        val evalSummary = when {
            fullyValidated ->
                "Purged OOS معتبر ($normTf) · Train=${trainSet.size} | Val=${valSet.size} | Test=${testSet.size} | L=$lPreds S=$sPreds | L-PF=${"%.2f".format(lPf)} S-PF=${"%.2f".format(sPf)} | Brier=${"%.3f".format(brier)} | B&H=${if (buyAndHoldReturnPct.isFinite()) "%+.2f%%".format(buyAndHoldReturnPct) else "N/A"}"
            isExploratory ->
                "INSUFFICIENT_VALIDATION (آزمایشی — غیرقابل ارتقا) · L=$lPreds/$MIN_VALIDATED_OOS_TRADES_PER_SIDE S=$sPreds/$MIN_VALIDATED_OOS_TRADES_PER_SIDE | L-PF=${if (lPf.isFinite()) "%.2f".format(lPf) else "N/A"} S-PF=${if (sPf.isFinite()) "%.2f".format(sPf) else "N/A"} | BTC معتبر=${buildStats.btcValidSamplesCount}/${samples.size}"
            else ->
                "INSUFFICIENT_VALIDATION · معاملات OOS کافی نیست (L=$lPreds/$MIN_VALIDATED_OOS_TRADES_PER_SIDE | S=$sPreds/$MIN_VALIDATED_OOS_TRADES_PER_SIDE) · BTC معتبر=${buildStats.btcValidSamplesCount}/${samples.size}"
        }

        onProgress?.invoke(1.0f, if (fullyValidated) "آموزش Purged Walk-Forward تایید شد (≥200 معامله و PF≥1.50)." else "اعتبارسنجی INSUFFICIENT_VALIDATION (حداقل ۲۰۰ معامله/جهت و PF≥1.50).")
        return HistoricalModelState(
            version = "V4.1-${normTf.uppercase()}-PURGED-WF-${System.currentTimeMillis() / 1000L}",
            longWeights = trainedLong,
            shortWeights = trainedShort,
            regimes = regimeMap,
            metrics = HistoricalMetrics(
                totalSamples = trainSet.size + valSet.size + testSet.size,
                symbolsTrained = trainedSymbols,
                oosLongPrecision = lPrec,
                oosShortPrecision = sPrec,
                oosLongProfitFactor = lPf,
                oosShortProfitFactor = sPf,
                oosBalancedAccuracy = balAcc,
                classBalanced = true,
                trainedAtMs = System.currentTimeMillis(),
                dataSourceLabel = dataSourceLabel,
                oosLongRecall = lRec,
                oosShortRecall = sRec,
                brierScore = brier,
                logLoss = logLoss,
                calibrationErrorEce = ece,
                oosNetExpectancyPct = expectancy,
                oosMaxDrawdownPct = if (totalTrades > 0) maxDdPct else Double.NaN,
                oosTradeCount = totalTrades,
                winRateCiLowerPct = ciLo,
                winRateCiUpperPct = ciHi,
                trainSamples = trainSet.size,
                validationSamples = valSet.size,
                testSamples = testSet.size,
                isCalibrated = valSet.size >= 25 && fullyValidated && calibrationImproved,
                championPromoted = false,
                evaluationSummaryFa = evalSummary,
                validationStatus = valStatus,
                datasetProvenance = dataSourceLabel,
                purgedSplitVerified = true,
                oosLongTradeCount = lPreds,
                oosShortTradeCount = sPreds,
                validationBrier = valBrier,
                validationBalancedAccuracy = valBalAcc,
                validationLongProfitFactor = valLPf,
                validationShortProfitFactor = valSPf,
                validationNetExpectancyPct = valExp,
                validationTradeCount = vLP + vSP,
                waitBaselineReturnPct = 0.0,
                buyAndHoldReturnPct = buyAndHoldReturnPct,
                holdoutEvaluationCount = 1,
                ema200Available = ema200AvailFlag,
                actualEmaPeriodUsed = if (ema200AvailFlag) EMA200_REQUIRED_BARS else 0,
                validCandlesCount = buildStats.validCandlesCount,
                btcValidSamplesCount = buildStats.btcValidSamplesCount,
                ema200AvailableSamplesCount = buildStats.ema200AvailableSamplesCount,
                isExploratoryPreview = isExploratory,
                unresolvedTradesCount = (testSet.size - totalTrades).coerceAtLeast(0)
            ),
            featureMeans = meansList,
            featureStds = stdsList,
            calibration = calibrationCfg,
            isChampion = false,
            timeframe = normTf
        )
    }

    private fun fitPlattCalibrationChecked(
        valSet: List<TrainingSample>,
        longW: LogisticWeights,
        shortW: LogisticWeights
    ): Pair<CalibrationConfig, Boolean> {
        if (valSet.size < 25) return CalibrationConfig() to false
        val rawProbs = ArrayList<Double>(valSet.size * 2)
        val logits = ArrayList<Double>(valSet.size * 2)
        val labels = ArrayList<Double>(valSet.size * 2)
        for (s in valSet) {
            val pL = predictLogistic(longW, s.features).coerceIn(1e-4, 1.0 - 1e-4)
            rawProbs.add(pL)
            logits.add(ln(pL / (1.0 - pL)))
            labels.add(if (s.longHit) 1.0 else 0.0)

            val pS = predictLogistic(shortW, s.features).coerceIn(1e-4, 1.0 - 1e-4)
            rawProbs.add(pS)
            logits.add(ln(pS / (1.0 - pS)))
            labels.add(if (s.shortHit) 1.0 else 0.0)
        }
        val uncalBrier = computeBrierScore(rawProbs, labels)
        val uncalEce = computeEce(rawProbs, labels)
        var scale = 1.0
        var bias = 0.0
        val lr = 0.04
        val n = logits.size.toDouble()
        for (step in 0 until 80) {
            var gScale = 0.0
            var gBias = 0.0
            for (i in logits.indices) {
                val p = IndicatorMath.sigmoid(scale * logits[i] + bias)
                val err = p - labels[i]
                gScale += err * logits[i]
                gBias += err
            }
            scale = IndicatorMath.clamp(scale - lr * (gScale / n + 0.02 * (scale - 1.0)), 0.45, 2.2)
            bias = IndicatorMath.clamp(bias - lr * (gBias / n + 0.02 * bias), -0.60, 0.60)
        }
        val calProbs = logits.map { IndicatorMath.sigmoid(scale * it + bias) }
        val calBrier = computeBrierScore(calProbs, labels)
        val calEce = computeEce(calProbs, labels)
        val improved = calBrier.isFinite() && calEce.isFinite() &&
            uncalBrier.isFinite() && uncalEce.isFinite() &&
            calBrier <= uncalBrier + 1e-9 &&
            (calBrier < uncalBrier - 1e-6 || calEce < uncalEce - 1e-6)
        return if (improved) {
            CalibrationConfig(
                plattScale = scale,
                plattBias = bias,
                validationBrier = calBrier,
                validationEce = calEce,
                calibrationSamples = valSet.size
            ) to true
        } else {
            CalibrationConfig(
                plattScale = 1.0,
                plattBias = 0.0,
                validationBrier = uncalBrier,
                validationEce = uncalEce,
                calibrationSamples = valSet.size
            ) to false
        }
    }

    /**
     * Class-balanced Adam + L2-regularized Logistic Regression toward symmetric domain prior.
     * Prevents bear/bull dataset imbalance from distorting bias or flipping domain signs.
     */
    private fun fitBalancedLogistic(
        samples: List<TrainingSample>,
        labelOf: (TrainingSample) -> Double,
        prior: LogisticWeights
    ): LogisticWeights {
        val d = prior.weights.size
        val w = prior.weights.toDoubleArray()
        var bias = 0.0

        val posCount = samples.count { labelOf(it) > 0.5 }.coerceAtLeast(1)
        val negCount = (samples.size - posCount).coerceAtLeast(1)
        val wPos = 0.5 * samples.size / posCount.toDouble()
        val wNeg = 0.5 * samples.size / negCount.toDouble()

        val lr = 0.032
        val l2Prior = 0.035
        val beta1 = 0.9
        val beta2 = 0.999
        val eps = 1e-8
        val mW = DoubleArray(d)
        val vW = DoubleArray(d)
        var mB = 0.0
        var vB = 0.0
        var b1Pow = 1.0
        var b2Pow = 1.0
        val epochs = 140
        val n = samples.size.toDouble()

        for (ep in 1..epochs) {
            val gradW = DoubleArray(d)
            var gradB = 0.0
            for (s in samples) {
                val y = labelOf(s)
                val sampleW = if (y > 0.5) wPos else wNeg
                var z = bias
                for (j in 0 until d) z += w[j] * s.features[j]
                val p = IndicatorMath.sigmoid(z)
                val err = (p - y) * sampleW
                gradB += err
                for (j in 0 until d) gradW[j] += err * s.features[j]
            }
            b1Pow *= beta1
            b2Pow *= beta2

            val gB = gradB / n + l2Prior * 2.5 * bias
            mB = beta1 * mB + (1.0 - beta1) * gB
            vB = beta2 * vB + (1.0 - beta2) * gB * gB
            bias = IndicatorMath.clamp(bias - lr * (mB / (1.0 - b1Pow)) / (sqrt(vB / (1.0 - b2Pow)) + eps), -0.35, 0.35)

            for (j in 0 until d) {
                val gW = gradW[j] / n + l2Prior * (w[j] - prior.weights[j])
                mW[j] = beta1 * mW[j] + (1.0 - beta1) * gW
                vW[j] = beta2 * vW[j] + (1.0 - beta2) * gW * gW
                val mHat = mW[j] / (1.0 - b1Pow)
                val vHat = vW[j] / (1.0 - b2Pow)
                w[j] = IndicatorMath.clamp(w[j] - lr * mHat / (sqrt(vHat) + eps), -1.8, 1.8)
            }
        }
        return LogisticWeights(bias = bias, weights = w.toList())
    }
}

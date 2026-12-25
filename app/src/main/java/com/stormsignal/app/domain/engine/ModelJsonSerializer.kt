package com.stormsignal.app.domain.engine

import com.stormsignal.app.domain.model.CalibrationConfig
import com.stormsignal.app.domain.model.HistoricalMetrics
import com.stormsignal.app.domain.model.HistoricalModelState
import com.stormsignal.app.domain.model.HistoricalRegimeStat
import com.stormsignal.app.domain.model.LogisticWeights
import com.stormsignal.app.domain.model.RadarFeatureLift
import com.stormsignal.app.domain.model.RadarMetrics
import com.stormsignal.app.domain.model.RadarModelState
import org.json.JSONArray
import org.json.JSONObject

/**
 * Schema-safe JSON serializer/deserializer for Radar & Historical Brain states (Stage 23).
 *
 * Preserves validation metadata, purged OOS trade counts, rejection reasons, calibration config,
 * and previous weights (for rollback) across Room persistence and assets/models/ JSONs.
 */
object ModelJsonSerializer {

    fun encodeRadarModel(state: RadarModelState): String {
        val tf = RadarLearningEngine.normalizeTimeframe(state.timeframe)
        val modelId = state.modelId.ifBlank { RadarLearningEngine.modelIdFor(tf, "DEFAULT") }
        return JSONObject().apply {
            put("schemaVersion", 2)
            put("featureCount", 10)
            put("version", state.version)
            put("modelId", modelId)
            put("timeframe", tf)
            put("isChampion", state.isChampion)
            put("pumpWeights", encodeLogistic(state.pumpWeights))
            put("dumpWeights", encodeLogistic(state.dumpWeights))
            state.previousPumpWeights?.let { put("previousPumpWeights", encodeLogistic(it)) }
            state.previousDumpWeights?.let { put("previousDumpWeights", encodeLogistic(it)) }
            put("featureMeans", JSONArray(state.featureMeans))
            put("featureStds", JSONArray(state.featureStds))
            put("featureLifts", JSONArray().apply {
                state.featureLifts.forEach { l ->
                    put(JSONObject().apply {
                        put("index", l.index)
                        put("nameFa", l.nameFa)
                        put("pumpWeight", l.pumpWeight)
                        put("dumpWeight", l.dumpWeight)
                        put("liftPct", if (l.liftPct.isFinite()) l.liftPct else JSONObject.NULL)
                    })
                }
            })
            val m = state.metrics
            put("metrics", JSONObject().apply {
                put("totalSamples", m.totalSamples)
                put("symbolsTrained", m.symbolsTrained)
                put("oosPumpPrecision", encodeDouble(m.oosPumpPrecision))
                put("oosDumpPrecision", encodeDouble(m.oosDumpPrecision))
                put("oosPumpProfitFactor", encodeDouble(m.oosPumpProfitFactor))
                put("oosDumpProfitFactor", encodeDouble(m.oosDumpProfitFactor))
                put("pumpThreshold", m.pumpThreshold)
                put("dumpThreshold", m.dumpThreshold)
                put("atrNormalized", m.atrNormalized)
                put("trainedAtMs", m.trainedAtMs)
                put("brierScore", encodeDouble(m.brierScore))
                put("logLoss", encodeDouble(m.logLoss))
                put("calibrationErrorEce", encodeDouble(m.calibrationErrorEce))
                put("validationSamples", m.validationSamples)
                put("testSamples", m.testSamples)
                put("isCalibrated", m.isCalibrated)
                put("championPromoted", m.championPromoted)
                put("validationStatus", m.validationStatus)
                put("datasetProvenance", m.datasetProvenance)
                put("purgedSplitVerified", m.purgedSplitVerified)
                put("oosPumpTradeCount", m.oosPumpTradeCount)
                put("oosDumpTradeCount", m.oosDumpTradeCount)
                put("rejectionReasonsFa", JSONArray(m.rejectionReasonsFa))
                put("timeframe", m.timeframe.ifBlank { tf })
                put("modelId", m.modelId.ifBlank { modelId })
                put("resolvedTradesCount", m.resolvedTradesCount)
                put("unresolvedTradesCount", m.unresolvedTradesCount)
                put("btcValidSamplesCount", m.btcValidSamplesCount)
                put("isExploratoryPreview", m.isExploratoryPreview)
                put("lastSelfLearnStatusFa", m.lastSelfLearnStatusFa)
                put("lastSelfLearnRejectedCount", m.lastSelfLearnRejectedCount)
                put("lastAppliedMaxWeightDeltaPct", m.lastAppliedMaxWeightDeltaPct)
                put("lastOosBrierDelta", encodeDouble(m.lastOosBrierDelta))
            })
        }.toString()
    }

    fun decodeRadarModel(json: String, fallbackTimeframe: String = "4h"): RadarModelState =
        decodeRadarModelChecked(json, fallbackTimeframe).first

    fun decodeRadarModelChecked(json: String, fallbackTimeframe: String = "4h"): Pair<RadarModelState, Boolean> {
        val normFallbackTf = RadarLearningEngine.normalizeTimeframe(fallbackTimeframe)
        val fallback = RadarLearningEngine.defaultModelState(normFallbackTf)
        if (json.isBlank()) return fallback to false
        return runCatching {
            val obj = JSONObject(json)
            if (obj.has("featureCount")) {
                require(obj.optInt("featureCount", -1) == 10) { "Incompatible radar featureCount" }
            }
            val tfRaw = obj.optString("timeframe", "")
            val tf = if (tfRaw.isBlank()) normFallbackTf else RadarLearningEngine.normalizeTimeframe(tfRaw)
            if (tfRaw.isNotBlank() && tf != normFallbackTf) {
                throw IllegalArgumentException("Radar timeframe mismatch: $tfRaw vs $normFallbackTf")
            }
            val modelId = obj.optString("modelId", "").ifBlank { RadarLearningEngine.modelIdFor(tf, "DEFAULT") }
            val pumpW = obj.optJSONObject("pumpWeights")?.let(::decodeLogistic)
                ?: throw IllegalArgumentException("Missing pumpWeights")
            val dumpW = obj.optJSONObject("dumpWeights")?.let(::decodeLogistic)
                ?: throw IllegalArgumentException("Missing dumpWeights")
            require(pumpW.weights.size == 10 && dumpW.weights.size == 10) { "Invalid radar weight dimension" }
            require(pumpW.weights.all(Double::isFinite) && dumpW.weights.all(Double::isFinite)) { "Non-finite radar weights" }
            val prevPumpW = obj.optJSONObject("previousPumpWeights")?.let(::decodeLogistic)
                ?.takeIf { it.weights.size == 10 && it.weights.all(Double::isFinite) }
            val prevDumpW = obj.optJSONObject("previousDumpWeights")?.let(::decodeLogistic)
                ?.takeIf { it.weights.size == 10 && it.weights.all(Double::isFinite) }
            val means = decodeDoubleList(obj.optJSONArray("featureMeans")).ifEmpty { fallback.featureMeans }
            val stds = decodeDoubleList(obj.optJSONArray("featureStds")).ifEmpty { fallback.featureStds }

            val liftsArr = obj.optJSONArray("featureLifts") ?: obj.optJSONArray("lifts")
            val lifts = if (liftsArr != null && liftsArr.length() > 0) {
                (0 until liftsArr.length()).map { i ->
                    val lo = liftsArr.optJSONObject(i) ?: JSONObject()
                    val idx = if (lo.has("index")) lo.optInt("index", i) else lo.optInt("i", i)
                    val nameFa = if (lo.has("nameFa")) {
                        lo.optString("nameFa", RadarLearningEngine.RADAR_FEATURE_NAMES_FA.getOrElse(i) { "ویژگی $i" })
                    } else {
                        lo.optString("n", RadarLearningEngine.RADAR_FEATURE_NAMES_FA.getOrElse(i) { "ویژگی $i" })
                    }
                    val pVal = if (lo.has("pumpWeight")) lo.optDouble("pumpWeight", 0.0) else lo.optDouble("pw", 0.0)
                    val dVal = if (lo.has("dumpWeight")) lo.optDouble("dumpWeight", 0.0) else lo.optDouble("dw", 0.0)
                    val liftVal = if (lo.has("liftPct")) decodeDouble(lo, "liftPct", Double.NaN) else decodeDouble(lo, "l", Double.NaN)
                    RadarFeatureLift(
                        index = idx,
                        nameFa = nameFa,
                        pumpWeight = pVal,
                        dumpWeight = dVal,
                        liftPct = liftVal
                    )
                }
            } else fallback.featureLifts

            val mo = obj.optJSONObject("metrics") ?: JSONObject()
            val reasons = decodeStringList(mo.optJSONArray("rejectionReasonsFa"))
            val metrics = RadarMetrics(
                totalSamples = mo.optInt("totalSamples", 0),
                symbolsTrained = mo.optInt("symbolsTrained", 0),
                oosPumpPrecision = decodeDouble(mo, "oosPumpPrecision", Double.NaN),
                oosDumpPrecision = decodeDouble(mo, "oosDumpPrecision", Double.NaN),
                oosPumpProfitFactor = decodeDouble(mo, "oosPumpProfitFactor", Double.NaN),
                oosDumpProfitFactor = decodeDouble(mo, "oosDumpProfitFactor", Double.NaN),
                pumpThreshold = mo.optDouble("pumpThreshold", 0.60),
                dumpThreshold = mo.optDouble("dumpThreshold", 0.58),
                atrNormalized = mo.optBoolean("atrNormalized", true),
                trainedAtMs = mo.optLong("trainedAtMs", 0L),
                brierScore = decodeDouble(mo, "brierScore", Double.NaN),
                logLoss = decodeDouble(mo, "logLoss", Double.NaN),
                calibrationErrorEce = decodeDouble(mo, "calibrationErrorEce", Double.NaN),
                validationSamples = mo.optInt("validationSamples", 0),
                testSamples = mo.optInt("testSamples", 0),
                isCalibrated = mo.optBoolean("isCalibrated", false),
                championPromoted = mo.optBoolean("championPromoted", false),
                validationStatus = mo.optString("validationStatus", "UNVALIDATED_BASELINE"),
                datasetProvenance = mo.optString("datasetProvenance", "UNVERIFIED_NONE"),
                purgedSplitVerified = mo.optBoolean("purgedSplitVerified", false),
                oosPumpTradeCount = mo.optInt("oosPumpTradeCount", 0),
                oosDumpTradeCount = mo.optInt("oosDumpTradeCount", 0),
                rejectionReasonsFa = reasons,
                lastSelfLearnStatusFa = mo.optString("lastSelfLearnStatusFa", ""),
                lastSelfLearnRejectedCount = mo.optInt("lastSelfLearnRejectedCount", 0),
                lastAppliedMaxWeightDeltaPct = mo.optDouble("lastAppliedMaxWeightDeltaPct", 0.0),
                lastOosBrierDelta = decodeDouble(mo, "lastOosBrierDelta", Double.NaN),
                timeframe = RadarLearningEngine.normalizeTimeframe(mo.optString("timeframe", tf)),
                modelId = mo.optString("modelId", modelId).ifBlank { modelId },
                resolvedTradesCount = mo.optInt("resolvedTradesCount", 0),
                unresolvedTradesCount = mo.optInt("unresolvedTradesCount", 0),
                btcValidSamplesCount = mo.optInt("btcValidSamplesCount", 0),
                isExploratoryPreview = mo.optBoolean("isExploratoryPreview", false)
            )

            RadarModelState(
                version = obj.optString("version", fallback.version),
                pumpWeights = pumpW,
                dumpWeights = dumpW,
                featureLifts = lifts,
                metrics = metrics,
                featureMeans = means,
                featureStds = stds,
                isChampion = obj.optBoolean("isChampion", metrics.championPromoted),
                previousPumpWeights = prevPumpW,
                previousDumpWeights = prevDumpW,
                modelId = modelId,
                timeframe = tf
            ) to true
        }.getOrDefault(fallback to false)
    }

    fun encodeHistoricalModel(state: HistoricalModelState): String {
        val tf = HistoricalBrainEngine.normalizeTimeframe(state.timeframe)
        return JSONObject().apply {
            put("version", state.version)
            put("timeframe", tf)
            put("isChampion", state.isChampion)
            put("longWeights", encodeLogistic(state.longWeights))
            put("shortWeights", encodeLogistic(state.shortWeights))
            put("featureMeans", JSONArray(state.featureMeans))
            put("featureStds", JSONArray(state.featureStds))
            put("calibration", JSONObject().apply {
                put("plattScale", encodeDouble(state.calibration.plattScale))
                put("plattBias", encodeDouble(state.calibration.plattBias))
                put("validationBrier", encodeDouble(state.calibration.validationBrier))
                put("validationEce", encodeDouble(state.calibration.validationEce))
                put("calibrationSamples", state.calibration.calibrationSamples)
            })
            put("regimes", JSONArray().apply {
                state.regimes.values.forEach { r ->
                    put(JSONObject().apply {
                        put("regimeKey", r.regimeKey)
                        put("sampleCount", r.sampleCount)
                        put("longHitRate", encodeDouble(r.longHitRate))
                        put("shortHitRate", encodeDouble(r.shortHitRate))
                        put("avgForwardReturnPct", encodeDouble(r.avgForwardReturnPct))
                    })
                }
            })
            val m = state.metrics
            put("metrics", JSONObject().apply {
                put("totalSamples", m.totalSamples)
                put("symbolsTrained", m.symbolsTrained)
                put("oosLongPrecision", encodeDouble(m.oosLongPrecision))
                put("oosShortPrecision", encodeDouble(m.oosShortPrecision))
                put("oosLongProfitFactor", encodeDouble(m.oosLongProfitFactor))
                put("oosShortProfitFactor", encodeDouble(m.oosShortProfitFactor))
                put("oosBalancedAccuracy", encodeDouble(m.oosBalancedAccuracy))
                put("classBalanced", m.classBalanced)
                put("trainedAtMs", m.trainedAtMs)
                put("dataSourceLabel", m.dataSourceLabel)
                put("oosLongRecall", encodeDouble(m.oosLongRecall))
                put("oosShortRecall", encodeDouble(m.oosShortRecall))
                put("brierScore", encodeDouble(m.brierScore))
                put("logLoss", encodeDouble(m.logLoss))
                put("calibrationErrorEce", encodeDouble(m.calibrationErrorEce))
                put("oosNetExpectancyPct", encodeDouble(m.oosNetExpectancyPct))
                put("oosMaxDrawdownPct", encodeDouble(m.oosMaxDrawdownPct))
                put("oosTradeCount", m.oosTradeCount)
                put("winRateCiLowerPct", encodeDouble(m.winRateCiLowerPct))
                put("winRateCiUpperPct", encodeDouble(m.winRateCiUpperPct))
                put("trainSamples", m.trainSamples)
                put("validationSamples", m.validationSamples)
                put("testSamples", m.testSamples)
                put("isCalibrated", m.isCalibrated)
                put("championPromoted", m.championPromoted)
                put("evaluationSummaryFa", m.evaluationSummaryFa)
                put("validationStatus", m.validationStatus)
                put("datasetProvenance", m.datasetProvenance)
                put("purgedSplitVerified", m.purgedSplitVerified)
                put("oosLongTradeCount", m.oosLongTradeCount)
                put("oosShortTradeCount", m.oosShortTradeCount)
                put("validationBrier", encodeDouble(m.validationBrier))
                put("validationBalancedAccuracy", encodeDouble(m.validationBalancedAccuracy))
                put("validationLongProfitFactor", encodeDouble(m.validationLongProfitFactor))
                put("validationShortProfitFactor", encodeDouble(m.validationShortProfitFactor))
                put("validationNetExpectancyPct", encodeDouble(m.validationNetExpectancyPct))
                put("validationTradeCount", m.validationTradeCount)
                put("waitBaselineReturnPct", encodeDouble(m.waitBaselineReturnPct))
                put("buyAndHoldReturnPct", encodeDouble(m.buyAndHoldReturnPct))
                put("holdoutEvaluationCount", m.holdoutEvaluationCount)
                put("ema200Available", m.ema200Available)
                put("actualEmaPeriodUsed", m.actualEmaPeriodUsed)
                put("validCandlesCount", m.validCandlesCount)
                put("btcValidSamplesCount", m.btcValidSamplesCount)
                put("ema200AvailableSamplesCount", m.ema200AvailableSamplesCount)
                put("isExploratoryPreview", m.isExploratoryPreview)
                put("unresolvedTradesCount", m.unresolvedTradesCount)
            })
        }.toString()
    }

    fun decodeHistoricalModel(json: String, fallbackTimeframe: String = "4h"): HistoricalModelState =
        decodeHistoricalModelChecked(json, fallbackTimeframe).first

    fun decodeHistoricalModelChecked(json: String, fallbackTimeframe: String = "4h"): Pair<HistoricalModelState, Boolean> {
        val normFallbackTf = HistoricalBrainEngine.normalizeTimeframe(fallbackTimeframe)
        val fallback = HistoricalBrainEngine.defaultModelState(normFallbackTf)
        if (json.isBlank()) return fallback to false
        return runCatching {
            val obj = JSONObject(json)
            if (obj.has("featureCount")) {
                require(obj.optInt("featureCount", -1) == 12) { "Incompatible historical featureCount" }
            }
            val tfRaw = obj.optString("timeframe", "")
            val tf = if (tfRaw.isBlank()) normFallbackTf else HistoricalBrainEngine.normalizeTimeframe(tfRaw)
            if (tfRaw.isNotBlank() && tf != normFallbackTf) {
                throw IllegalArgumentException("Historical timeframe mismatch: $tfRaw vs $normFallbackTf")
            }
            val longW = obj.optJSONObject("longWeights")?.let(::decodeLogistic)
                ?: throw IllegalArgumentException("Missing longWeights")
            val shortW = obj.optJSONObject("shortWeights")?.let(::decodeLogistic)
                ?: throw IllegalArgumentException("Missing shortWeights")
            require(longW.weights.size == 12 && shortW.weights.size == 12) {
                "Invalid historical weight vector dimension (expected 12)"
            }
            require(longW.bias.isFinite() && shortW.bias.isFinite() &&
                longW.weights.all(Double::isFinite) && shortW.weights.all(Double::isFinite)) {
                "Non-finite historical weights"
            }
            val means = decodeDoubleList(obj.optJSONArray("featureMeans")).ifEmpty { fallback.featureMeans }
            val stds = decodeDoubleList(obj.optJSONArray("featureStds")).ifEmpty { fallback.featureStds }
            require(means.size == 12 && stds.size == 12 && means.all(Double::isFinite) && stds.all(Double::isFinite)) {
                "Invalid historical standardization stats (expected 12 finite values)"
            }

            val co = obj.optJSONObject("calibration")
            val calibration = if (co != null) {
                CalibrationConfig(
                    plattScale = decodeDouble(co, "plattScale", 1.0),
                    plattBias = decodeDouble(co, "plattBias", 0.0),
                    validationBrier = decodeDouble(co, "validationBrier", 0.25),
                    validationEce = decodeDouble(co, "validationEce", 0.0),
                    calibrationSamples = co.optInt("calibrationSamples", 0)
                )
            } else fallback.calibration

            val regimes = LinkedHashMap<String, HistoricalRegimeStat>()
            val regArr = obj.optJSONArray("regimes")
            if (regArr != null) {
                for (i in 0 until regArr.length()) {
                    val ro = regArr.optJSONObject(i) ?: continue
                    val key = ro.optString("regimeKey", ro.optString("k", ""))
                    if (key.isBlank()) continue
                    regimes[key] = HistoricalRegimeStat(
                        regimeKey = key,
                        sampleCount = ro.optInt("sampleCount", ro.optInt("n", 0)),
                        longHitRate = decodeDouble(ro, "longHitRate", decodeDouble(ro, "l", Double.NaN)),
                        shortHitRate = decodeDouble(ro, "shortHitRate", decodeDouble(ro, "s", Double.NaN)),
                        avgForwardReturnPct = decodeDouble(ro, "avgForwardReturnPct", decodeDouble(ro, "a", Double.NaN))
                    )
                }
            }

            val mo = obj.optJSONObject("metrics") ?: JSONObject()
            val metrics = HistoricalMetrics(
                totalSamples = mo.optInt("totalSamples", 0),
                symbolsTrained = mo.optInt("symbolsTrained", 0),
                oosLongPrecision = decodeDouble(mo, "oosLongPrecision", Double.NaN),
                oosShortPrecision = decodeDouble(mo, "oosShortPrecision", Double.NaN),
                oosLongProfitFactor = decodeDouble(mo, "oosLongProfitFactor", Double.NaN),
                oosShortProfitFactor = decodeDouble(mo, "oosShortProfitFactor", Double.NaN),
                oosBalancedAccuracy = decodeDouble(mo, "oosBalancedAccuracy", Double.NaN),
                classBalanced = mo.optBoolean("classBalanced", true),
                trainedAtMs = mo.optLong("trainedAtMs", 0L),
                dataSourceLabel = mo.optString("dataSourceLabel", fallback.metrics.dataSourceLabel),
                oosLongRecall = decodeDouble(mo, "oosLongRecall", 0.0),
                oosShortRecall = decodeDouble(mo, "oosShortRecall", 0.0),
                brierScore = decodeDouble(mo, "brierScore", 0.25),
                logLoss = decodeDouble(mo, "logLoss", 0.693),
                calibrationErrorEce = decodeDouble(mo, "calibrationErrorEce", 0.0),
                oosNetExpectancyPct = decodeDouble(mo, "oosNetExpectancyPct", 0.0),
                oosMaxDrawdownPct = decodeDouble(mo, "oosMaxDrawdownPct", 0.0),
                oosTradeCount = mo.optInt("oosTradeCount", 0),
                winRateCiLowerPct = decodeDouble(mo, "winRateCiLowerPct", 0.0),
                winRateCiUpperPct = decodeDouble(mo, "winRateCiUpperPct", 0.0),
                trainSamples = mo.optInt("trainSamples", 0),
                validationSamples = mo.optInt("validationSamples", 0),
                testSamples = mo.optInt("testSamples", 0),
                isCalibrated = mo.optBoolean("isCalibrated", false),
                championPromoted = mo.optBoolean("championPromoted", false),
                evaluationSummaryFa = mo.optString("evaluationSummaryFa", ""),
                validationStatus = mo.optString("validationStatus", "UNVALIDATED_BASELINE"),
                datasetProvenance = mo.optString("datasetProvenance", "UNVERIFIED_NONE"),
                purgedSplitVerified = mo.optBoolean("purgedSplitVerified", false),
                oosLongTradeCount = mo.optInt("oosLongTradeCount", 0),
                oosShortTradeCount = mo.optInt("oosShortTradeCount", 0),
                validationBrier = decodeDouble(mo, "validationBrier", Double.NaN),
                validationBalancedAccuracy = decodeDouble(mo, "validationBalancedAccuracy", Double.NaN),
                validationLongProfitFactor = decodeDouble(mo, "validationLongProfitFactor", Double.NaN),
                validationShortProfitFactor = decodeDouble(mo, "validationShortProfitFactor", Double.NaN),
                validationNetExpectancyPct = decodeDouble(mo, "validationNetExpectancyPct", Double.NaN),
                validationTradeCount = mo.optInt("validationTradeCount", 0),
                waitBaselineReturnPct = decodeDouble(mo, "waitBaselineReturnPct", 0.0),
                buyAndHoldReturnPct = decodeDouble(mo, "buyAndHoldReturnPct", Double.NaN),
                holdoutEvaluationCount = mo.optInt("holdoutEvaluationCount", 0),
                ema200Available = mo.optBoolean("ema200Available", false),
                actualEmaPeriodUsed = mo.optInt("actualEmaPeriodUsed", 0),
                validCandlesCount = mo.optInt("validCandlesCount", 0),
                btcValidSamplesCount = mo.optInt("btcValidSamplesCount", 0),
                ema200AvailableSamplesCount = mo.optInt("ema200AvailableSamplesCount", 0),
                isExploratoryPreview = mo.optBoolean("isExploratoryPreview", false),
                unresolvedTradesCount = mo.optInt("unresolvedTradesCount", 0)
            )

            HistoricalModelState(
                version = obj.optString("version", fallback.version),
                longWeights = longW,
                shortWeights = shortW,
                regimes = regimes,
                metrics = metrics,
                featureMeans = means,
                featureStds = stds,
                calibration = calibration,
                isChampion = obj.optBoolean("isChampion", metrics.championPromoted),
                timeframe = tf
            ) to true
        }.getOrDefault(fallback to false)
    }

    private fun encodeLogistic(lw: LogisticWeights): JSONObject = JSONObject().apply {
        put("bias", lw.bias)
        put("weights", JSONArray(lw.weights))
    }

    private fun decodeLogistic(obj: JSONObject): LogisticWeights = LogisticWeights(
        bias = obj.optDouble("bias", 0.0),
        weights = decodeDoubleList(obj.optJSONArray("weights"))
    )

    private fun decodeDoubleList(arr: JSONArray?): List<Double> {
        if (arr == null || arr.length() == 0) return emptyList()
        return (0 until arr.length()).map { i ->
            if (arr.isNull(i)) Double.NaN else arr.optDouble(i, Double.NaN)
        }
    }

    private fun decodeStringList(arr: JSONArray?): List<String> {
        if (arr == null || arr.length() == 0) return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val s = arr.optString(i, "")
            if (s.isBlank()) null else s
        }
    }

    private fun encodeDouble(v: Double): Any = if (v.isFinite()) v else JSONObject.NULL

    private fun decodeDouble(obj: JSONObject, key: String, defaultValue: Double): Double {
        if (!obj.has(key) || obj.isNull(key)) return defaultValue
        val v = obj.optDouble(key, defaultValue)
        return if (v.isFinite()) v else defaultValue
    }
}

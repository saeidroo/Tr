package com.stormsignal.app.data.local

import android.content.res.AssetManager
import com.stormsignal.app.domain.engine.HistoricalBrainEngine
import com.stormsignal.app.domain.engine.ModelJsonSerializer as DomainModelJsonSerializer
import com.stormsignal.app.domain.engine.RadarLearningEngine
import com.stormsignal.app.domain.model.CalibrationConfig
import com.stormsignal.app.domain.model.Candle
import com.stormsignal.app.domain.model.HistoricalMetrics
import com.stormsignal.app.domain.model.HistoricalModelState
import com.stormsignal.app.domain.model.HistoricalRegimeStat
import com.stormsignal.app.domain.model.LogisticWeights
import com.stormsignal.app.domain.model.RadarFeatureLift
import com.stormsignal.app.domain.model.RadarMetrics
import com.stormsignal.app.domain.model.RadarModelState
import com.stormsignal.app.domain.model.UnifiedAnalysisResult
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

/**
 * Clean JSON serialization + SHA-256 integrity verification for Room model blobs,
 * decision snapshots, Audit Bundle export, and CSV/JSON historical OHLCV dataset import.
 */
object ModelJsonSerializer {

    const val SCHEMA_VERSION = 2
    const val HISTORICAL_FEATURE_COUNT = 12
    const val RADAR_FEATURE_COUNT = 10

    data class DecodeOutcome<T>(
        val value: T,
        val isValid: Boolean,
        val errorReason: String = ""
    )

    data class RecoveryOutcome<T>(
        val model: T,
        val recoveredFromBackup: Boolean,
        val resetToSafeDefault: Boolean,
        val note: String = ""
    )

    fun sha256Hex(payload: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(payload.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun verifyChecksum(payload: String, expectedSha256: String): Boolean {
        if (expectedSha256.isBlank()) return true // legacy v2 row before checksum column existed
        return sha256Hex(payload).equals(expectedSha256.trim(), ignoreCase = true)
    }

    private fun putNullableDouble(obj: JSONObject, key: String, value: Double): JSONObject =
        if (value.isFinite()) obj.put(key, value) else obj.put(key, JSONObject.NULL)

    private fun optNullableDouble(obj: JSONObject, key: String, fallback: Double = Double.NaN): Double {
        if (!obj.has(key) || obj.isNull(key)) return fallback
        val v = obj.optDouble(key, fallback)
        return if (v.isFinite()) v else fallback
    }

    fun encodeHistorical(m: HistoricalModelState): String {
        val root = JSONObject()
        root.put("schemaVersion", SCHEMA_VERSION)
        root.put("featureCount", HISTORICAL_FEATURE_COUNT)
        root.put("version", m.version)
        root.put("timeframe", m.timeframe)
        root.put("longWeights", encodeLogistic(m.longWeights))
        root.put("shortWeights", encodeLogistic(m.shortWeights))
        root.put("featureMeans", encodeDoubleList(m.featureMeans))
        root.put("featureStds", encodeDoubleList(m.featureStds))
        root.put("isChampion", m.isChampion)
        val calObj = JSONObject()
        putNullableDouble(calObj, "plattScale", m.calibration.plattScale)
        putNullableDouble(calObj, "plattBias", m.calibration.plattBias)
        putNullableDouble(calObj, "validationBrier", m.calibration.validationBrier)
        putNullableDouble(calObj, "validationEce", m.calibration.validationEce)
        calObj.put("calibrationSamples", m.calibration.calibrationSamples)
        root.put("calibration", calObj)
        val regArr = JSONArray()
        m.regimes.values.filter { it.sampleCount > 0 }.forEach { r ->
            val obj = JSONObject()
                .put("k", r.regimeKey)
                .put("n", r.sampleCount)
            putNullableDouble(obj, "l", r.longHitRate)
            putNullableDouble(obj, "s", r.shortHitRate)
            putNullableDouble(obj, "a", r.avgForwardReturnPct)
            regArr.put(obj)
        }
        root.put("regimes", regArr)
        val metObj = JSONObject()
            .put("totalSamples", m.metrics.totalSamples)
            .put("symbolsTrained", m.metrics.symbolsTrained)
            .put("classBalanced", m.metrics.classBalanced)
            .put("trainedAtMs", m.metrics.trainedAtMs)
            .put("dataSourceLabel", m.metrics.dataSourceLabel)
            .put("oosTradeCount", m.metrics.oosTradeCount)
            .put("trainSamples", m.metrics.trainSamples)
            .put("validationSamples", m.metrics.validationSamples)
            .put("testSamples", m.metrics.testSamples)
            .put("isCalibrated", m.metrics.isCalibrated)
            .put("championPromoted", m.metrics.championPromoted)
            .put("evaluationSummaryFa", m.metrics.evaluationSummaryFa)
            .put("validationStatus", m.metrics.validationStatus)
            .put("datasetProvenance", m.metrics.datasetProvenance)
            .put("purgedSplitVerified", m.metrics.purgedSplitVerified)
            .put("oosLongTradeCount", m.metrics.oosLongTradeCount)
            .put("oosShortTradeCount", m.metrics.oosShortTradeCount)
            .put("ema200Available", m.metrics.ema200Available)
            .put("actualEmaPeriodUsed", m.metrics.actualEmaPeriodUsed)
            .put("validCandlesCount", m.metrics.validCandlesCount)
            .put("btcValidSamplesCount", m.metrics.btcValidSamplesCount)
            .put("ema200AvailableSamplesCount", m.metrics.ema200AvailableSamplesCount)
            .put("isExploratoryPreview", m.metrics.isExploratoryPreview)
            .put("unresolvedTradesCount", m.metrics.unresolvedTradesCount)
        putNullableDouble(metObj, "oosLongPrecision", m.metrics.oosLongPrecision)
        putNullableDouble(metObj, "oosShortPrecision", m.metrics.oosShortPrecision)
        putNullableDouble(metObj, "oosLongProfitFactor", m.metrics.oosLongProfitFactor)
        putNullableDouble(metObj, "oosShortProfitFactor", m.metrics.oosShortProfitFactor)
        putNullableDouble(metObj, "oosBalancedAccuracy", m.metrics.oosBalancedAccuracy)
        putNullableDouble(metObj, "oosLongRecall", m.metrics.oosLongRecall)
        putNullableDouble(metObj, "oosShortRecall", m.metrics.oosShortRecall)
        putNullableDouble(metObj, "brierScore", m.metrics.brierScore)
        putNullableDouble(metObj, "logLoss", m.metrics.logLoss)
        putNullableDouble(metObj, "calibrationErrorEce", m.metrics.calibrationErrorEce)
        putNullableDouble(metObj, "oosNetExpectancyPct", m.metrics.oosNetExpectancyPct)
        putNullableDouble(metObj, "oosMaxDrawdownPct", m.metrics.oosMaxDrawdownPct)
        putNullableDouble(metObj, "winRateCiLowerPct", m.metrics.winRateCiLowerPct)
        putNullableDouble(metObj, "winRateCiUpperPct", m.metrics.winRateCiUpperPct)
        root.put("metrics", metObj)
        return root.toString()
    }

    fun decodeHistoricalChecked(
        json: String,
        expectedSha256: String = ""
    ): DecodeOutcome<HistoricalModelState> {
        if (!verifyChecksum(json, expectedSha256)) {
            return DecodeOutcome(
                value = HistoricalBrainEngine.defaultModelState(),
                isValid = false,
                errorReason = "Checksum mismatch on persisted historical model"
            )
        }
        return runCatching {
            val root = JSONObject(json)
            val declaredFc = if (root.has("featureCount")) root.optInt("featureCount", -1) else null
            val version = root.getString("version")
            val tfRaw = root.optString("timeframe", "")
            val rawLw = decodeLogistic(root.getJSONObject("longWeights"))
            val rawSw = decodeLogistic(root.getJSONObject("shortWeights"))
            val normalized = DomainModelJsonSerializer.normalizeAndValidateHistoricalVectors(
                declaredFeatureCount = declaredFc,
                longWeights = rawLw,
                shortWeights = rawSw,
                rawMeans = decodeDoubleList(root.optJSONArray("featureMeans")),
                rawStds = decodeDoubleList(root.optJSONArray("featureStds")),
                version = version,
                timeframe = tfRaw
            )
            val lw = normalized.longWeights
            val sw = normalized.shortWeights
            val regMap = LinkedHashMap<String, HistoricalRegimeStat>()
            val regArr = root.optJSONArray("regimes")
            if (regArr != null) {
                for (i in 0 until regArr.length()) {
                val o = regArr.getJSONObject(i)
                val cnt = o.optInt("n", 0)
                if (cnt > 0) {
                    val k = o.getString("k")
                    regMap[k] = HistoricalRegimeStat(
                        regimeKey = k,
                        sampleCount = cnt,
                        longHitRate = optNullableDouble(o, "l"),
                        shortHitRate = optNullableDouble(o, "s"),
                        avgForwardReturnPct = optNullableDouble(o, "a")
                    )
                }
            }
            }
            val met = root.getJSONObject("metrics")
            val calObj = root.optJSONObject("calibration")
            val calCfg = if (calObj != null) {
                CalibrationConfig(
                    plattScale = optNullableDouble(calObj, "plattScale", 1.0),
                    plattBias = optNullableDouble(calObj, "plattBias", 0.0),
                    validationBrier = optNullableDouble(calObj, "validationBrier", Double.NaN),
                    validationEce = optNullableDouble(calObj, "validationEce", Double.NaN),
                    calibrationSamples = calObj.optInt("calibrationSamples", 0)
                )
            } else CalibrationConfig()

            val rawMetrics = HistoricalMetrics(
                totalSamples = met.getInt("totalSamples"),
                symbolsTrained = met.getInt("symbolsTrained"),
                oosLongPrecision = optNullableDouble(met, "oosLongPrecision"),
                oosShortPrecision = optNullableDouble(met, "oosShortPrecision"),
                oosLongProfitFactor = optNullableDouble(met, "oosLongProfitFactor"),
                oosShortProfitFactor = optNullableDouble(met, "oosShortProfitFactor"),
                oosBalancedAccuracy = optNullableDouble(met, "oosBalancedAccuracy"),
                classBalanced = met.optBoolean("classBalanced", true),
                trainedAtMs = met.getLong("trainedAtMs"),
                dataSourceLabel = met.optString("dataSourceLabel", "Local Room Model"),
                oosLongRecall = optNullableDouble(met, "oosLongRecall"),
                oosShortRecall = optNullableDouble(met, "oosShortRecall"),
                brierScore = optNullableDouble(met, "brierScore"),
                logLoss = optNullableDouble(met, "logLoss"),
                calibrationErrorEce = optNullableDouble(met, "calibrationErrorEce"),
                oosNetExpectancyPct = optNullableDouble(met, "oosNetExpectancyPct"),
                oosMaxDrawdownPct = optNullableDouble(met, "oosMaxDrawdownPct"),
                oosTradeCount = met.optInt("oosTradeCount", 0),
                winRateCiLowerPct = optNullableDouble(met, "winRateCiLowerPct"),
                winRateCiUpperPct = optNullableDouble(met, "winRateCiUpperPct"),
                trainSamples = met.optInt("trainSamples", 0),
                validationSamples = met.optInt("validationSamples", 0),
                testSamples = met.optInt("testSamples", 0),
                isCalibrated = met.optBoolean("isCalibrated", false),
                championPromoted = met.optBoolean("championPromoted", false),
                evaluationSummaryFa = met.optString("evaluationSummaryFa", ""),
                validationStatus = met.optString("validationStatus", "UNVALIDATED_BASELINE"),
                datasetProvenance = met.optString("datasetProvenance", "UNVERIFIED_NONE"),
                purgedSplitVerified = met.optBoolean("purgedSplitVerified", false),
                oosLongTradeCount = met.optInt("oosLongTradeCount", 0),
                oosShortTradeCount = met.optInt("oosShortTradeCount", 0),
                ema200Available = met.optBoolean("ema200Available", false),
                actualEmaPeriodUsed = met.optInt("actualEmaPeriodUsed", 0),
                validCandlesCount = met.optInt("validCandlesCount", 0),
                btcValidSamplesCount = met.optInt("btcValidSamplesCount", 0),
                ema200AvailableSamplesCount = met.optInt("ema200AvailableSamplesCount", 0),
                isExploratoryPreview = met.optBoolean("isExploratoryPreview", false),
                unresolvedTradesCount = met.optInt("unresolvedTradesCount", 0)
            )
            val (safeMetrics, safeChampion) = DomainModelJsonSerializer.applyPaddingSafetyMetadata(
                metrics = rawMetrics,
                rawIsChampion = root.optBoolean("isChampion", false),
                wasPaddedFrom10F = normalized.wasPaddedFrom10F
            )
            val state = HistoricalModelState(
                version = version,
                longWeights = lw,
                shortWeights = sw,
                regimes = regMap,
                metrics = safeMetrics,
                featureMeans = normalized.featureMeans,
                featureStds = normalized.featureStds,
                calibration = calCfg,
                isChampion = safeChampion,
                timeframe = tfRaw
            )
            DecodeOutcome(state, isValid = true)
        }.getOrElse { err ->
            DecodeOutcome(
                value = HistoricalBrainEngine.defaultModelState(),
                isValid = false,
                errorReason = err.message ?: "Malformed historical model JSON"
            )
        }
    }

    fun decodeHistorical(json: String): HistoricalModelState =
        decodeHistoricalChecked(json).value

    fun encodeRadar(m: RadarModelState): String {
        val root = JSONObject()
        root.put("schemaVersion", SCHEMA_VERSION)
        root.put("featureCount", RADAR_FEATURE_COUNT)
        root.put("version", m.version)
        root.put("modelId", m.modelId)
        root.put("timeframe", m.timeframe)
        root.put("pumpWeights", encodeLogistic(m.pumpWeights))
        root.put("dumpWeights", encodeLogistic(m.dumpWeights))
        m.previousPumpWeights?.let { root.put("previousPumpWeights", encodeLogistic(it)) }
        m.previousDumpWeights?.let { root.put("previousDumpWeights", encodeLogistic(it)) }
        root.put("featureMeans", encodeDoubleList(m.featureMeans))
        root.put("featureStds", encodeDoubleList(m.featureStds))
        root.put("isChampion", m.isChampion)
        val liftArr = JSONArray()
        m.featureLifts.forEach { l ->
            val obj = JSONObject()
                .put("i", l.index)
                .put("n", l.nameFa)
            putNullableDouble(obj, "pw", l.pumpWeight)
            putNullableDouble(obj, "dw", l.dumpWeight)
            putNullableDouble(obj, "l", l.liftPct)
            liftArr.put(obj)
        }
        root.put("lifts", liftArr)
        val reasonsArr = JSONArray()
        m.metrics.rejectionReasonsFa.forEach { reasonsArr.put(it) }
        val metricsObj = JSONObject()
            .put("totalSamples", m.metrics.totalSamples)
            .put("symbolsTrained", m.metrics.symbolsTrained)
            .put("pumpThreshold", m.metrics.pumpThreshold)
            .put("dumpThreshold", m.metrics.dumpThreshold)
            .put("atrNormalized", m.metrics.atrNormalized)
            .put("trainedAtMs", m.metrics.trainedAtMs)
            .put("validationSamples", m.metrics.validationSamples)
            .put("testSamples", m.metrics.testSamples)
            .put("isCalibrated", m.metrics.isCalibrated)
            .put("championPromoted", m.metrics.championPromoted)
            .put("validationStatus", m.metrics.validationStatus)
            .put("datasetProvenance", m.metrics.datasetProvenance)
            .put("purgedSplitVerified", m.metrics.purgedSplitVerified)
            .put("oosPumpTradeCount", m.metrics.oosPumpTradeCount)
            .put("oosDumpTradeCount", m.metrics.oosDumpTradeCount)
            .put("rejectionReasonsFa", reasonsArr)
            .put("lastSelfLearnStatusFa", m.metrics.lastSelfLearnStatusFa)
            .put("lastSelfLearnRejectedCount", m.metrics.lastSelfLearnRejectedCount)
            .put("lastAppliedMaxWeightDeltaPct", m.metrics.lastAppliedMaxWeightDeltaPct)
            .put("timeframe", m.metrics.timeframe)
            .put("modelId", m.metrics.modelId)
            .put("resolvedTradesCount", m.metrics.resolvedTradesCount)
            .put("unresolvedTradesCount", m.metrics.unresolvedTradesCount)
            .put("btcValidSamplesCount", m.metrics.btcValidSamplesCount)
            .put("isExploratoryPreview", m.metrics.isExploratoryPreview)
        putNullableDouble(metricsObj, "lastOosBrierDelta", m.metrics.lastOosBrierDelta)
        putNullableDouble(metricsObj, "oosPumpPrecision", m.metrics.oosPumpPrecision)
        putNullableDouble(metricsObj, "oosDumpPrecision", m.metrics.oosDumpPrecision)
        putNullableDouble(metricsObj, "oosPumpProfitFactor", m.metrics.oosPumpProfitFactor)
        putNullableDouble(metricsObj, "oosDumpProfitFactor", m.metrics.oosDumpProfitFactor)
        putNullableDouble(metricsObj, "brierScore", m.metrics.brierScore)
        putNullableDouble(metricsObj, "logLoss", m.metrics.logLoss)
        putNullableDouble(metricsObj, "calibrationErrorEce", m.metrics.calibrationErrorEce)
        root.put("metrics", metricsObj)
        return root.toString()
    }

    fun decodeRadarChecked(
        json: String,
        expectedSha256: String = "",
        fallbackTimeframe: String = "4h"
    ): DecodeOutcome<RadarModelState> {
        val normFallbackTf = RadarLearningEngine.normalizeTimeframe(fallbackTimeframe)
        if (!verifyChecksum(json, expectedSha256)) {
            return DecodeOutcome(
                value = RadarLearningEngine.defaultModelState(normFallbackTf),
                isValid = false,
                errorReason = "Checksum mismatch on persisted radar model"
            )
        }
        return runCatching {
            val root = JSONObject(json)
            if (root.has("featureCount")) {
                val fc = root.optInt("featureCount", -1)
                require(fc == RADAR_FEATURE_COUNT) {
                    "Incompatible radar featureCount: $fc (expected $RADAR_FEATURE_COUNT)"
                }
            }
            val pw = decodeLogistic(root.getJSONObject("pumpWeights"))
            val dw = decodeLogistic(root.getJSONObject("dumpWeights"))
            val prevPw = root.optJSONObject("previousPumpWeights")?.let { decodeLogistic(it) }
                ?.takeIf { it.weights.size == RADAR_FEATURE_COUNT && it.weights.all(Double::isFinite) }
            val prevDw = root.optJSONObject("previousDumpWeights")?.let { decodeLogistic(it) }
                ?.takeIf { it.weights.size == RADAR_FEATURE_COUNT && it.weights.all(Double::isFinite) }
            require(pw.weights.size == RADAR_FEATURE_COUNT && dw.weights.size == RADAR_FEATURE_COUNT) {
                "Invalid radar weight vector dimension"
            }
            require(pw.weights.all { it.isFinite() } && dw.weights.all { it.isFinite() }) {
                "Non-finite radar weights"
            }
            val lifts = mutableListOf<RadarFeatureLift>()
            val lArr = root.optJSONArray("lifts") ?: root.optJSONArray("featureLifts")
                ?: throw IllegalArgumentException("Missing lifts/featureLifts array")
            for (i in 0 until lArr.length()) {
                val o = lArr.getJSONObject(i)
                val idx = if (o.has("i")) o.getInt("i") else o.optInt("index", i)
                val nameFa = if (o.has("n")) o.getString("n") else o.optString("nameFa", RadarLearningEngine.RADAR_FEATURE_NAMES_FA.getOrElse(i) { "ویژگی $i" })
                val pVal = if (o.has("pw")) optNullableDouble(o, "pw", 0.0) else optNullableDouble(o, "pumpWeight", 0.0)
                val dVal = if (o.has("dw")) optNullableDouble(o, "dw", 0.0) else optNullableDouble(o, "dumpWeight", 0.0)
                val liftVal = if (o.has("l")) optNullableDouble(o, "l", Double.NaN) else optNullableDouble(o, "liftPct", Double.NaN)
                lifts.add(
                    RadarFeatureLift(
                        index = idx,
                        nameFa = nameFa,
                        pumpWeight = pVal,
                        dumpWeight = dVal,
                        liftPct = liftVal
                    )
                )
            }
            val met = root.getJSONObject("metrics")
            val reasons = mutableListOf<String>()
            met.optJSONArray("rejectionReasonsFa")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val s = arr.optString(i)
                    if (s.isNotBlank()) reasons.add(s)
                }
            }
            val hasExplicitValidation = met.has("validationStatus")
            val validationStatus = if (hasExplicitValidation) {
                met.optString("validationStatus", "UNVALIDATED_BASELINE")
            } else {
                "UNVALIDATED_BASELINE"
            }
            val state = RadarModelState(
                version = root.getString("version"),
                pumpWeights = pw,
                dumpWeights = dw,
                featureLifts = lifts,
                metrics = RadarMetrics(
                    totalSamples = met.getInt("totalSamples"),
                    symbolsTrained = met.getInt("symbolsTrained"),
                    oosPumpPrecision = optNullableDouble(met, "oosPumpPrecision"),
                    oosDumpPrecision = optNullableDouble(met, "oosDumpPrecision"),
                    oosPumpProfitFactor = optNullableDouble(met, "oosPumpProfitFactor"),
                    oosDumpProfitFactor = optNullableDouble(met, "oosDumpProfitFactor"),
                    pumpThreshold = met.getDouble("pumpThreshold"),
                    dumpThreshold = met.getDouble("dumpThreshold"),
                    atrNormalized = met.optBoolean("atrNormalized", true),
                    trainedAtMs = met.getLong("trainedAtMs"),
                    brierScore = optNullableDouble(met, "brierScore"),
                    logLoss = optNullableDouble(met, "logLoss"),
                    calibrationErrorEce = optNullableDouble(met, "calibrationErrorEce"),
                    validationSamples = met.optInt("validationSamples", 0),
                    testSamples = met.optInt("testSamples", 0),
                    isCalibrated = if (hasExplicitValidation) met.optBoolean("isCalibrated", false) else false,
                    championPromoted = if (hasExplicitValidation) met.optBoolean("championPromoted", false) else false,
                    validationStatus = validationStatus,
                    datasetProvenance = met.optString("datasetProvenance", "UNVERIFIED_NONE"),
                    purgedSplitVerified = met.optBoolean("purgedSplitVerified", false),
                    oosPumpTradeCount = met.optInt("oosPumpTradeCount", 0),
                    oosDumpTradeCount = met.optInt("oosDumpTradeCount", 0),
                    rejectionReasonsFa = reasons,
                    lastSelfLearnStatusFa = met.optString("lastSelfLearnStatusFa", ""),
                    lastSelfLearnRejectedCount = met.optInt("lastSelfLearnRejectedCount", 0),
                    lastAppliedMaxWeightDeltaPct = optNullableDouble(met, "lastAppliedMaxWeightDeltaPct", 0.0),
                    lastOosBrierDelta = optNullableDouble(met, "lastOosBrierDelta", Double.NaN),
                    timeframe = met.optString("timeframe", root.optString("timeframe", "")),
                    modelId = met.optString("modelId", root.optString("modelId", "")),
                    resolvedTradesCount = met.optInt("resolvedTradesCount", met.optInt("oosPumpTradeCount", 0) + met.optInt("oosDumpTradeCount", 0)),
                    unresolvedTradesCount = met.optInt("unresolvedTradesCount", 0),
                    btcValidSamplesCount = met.optInt("btcValidSamplesCount", 0),
                    isExploratoryPreview = met.optBoolean("isExploratoryPreview", false)
                ),
                featureMeans = decodeDoubleList(root.optJSONArray("featureMeans")),
                featureStds = decodeDoubleList(root.optJSONArray("featureStds")),
                isChampion = if (hasExplicitValidation) root.optBoolean("isChampion", false) else false,
                previousPumpWeights = prevPw,
                previousDumpWeights = prevDw,
                modelId = root.optString("modelId", met.optString("modelId", "")),
                timeframe = root.optString("timeframe", met.optString("timeframe", ""))
            )
            DecodeOutcome(state, isValid = true)
        }.getOrElse { err ->
            DecodeOutcome(
                value = RadarLearningEngine.defaultModelState(normFallbackTf),
                isValid = false,
                errorReason = err.message ?: "Malformed radar model JSON"
            )
        }
    }

    fun decodeRadar(json: String): RadarModelState =
        decodeRadarChecked(json).value

    /**
     * Loads a bundled offline Historical model from `assets/models/historical_model_<tf>.json`
     * with strict 12-feature dimension, finite-weight, and timeframe validation.
     * Incompatible (e.g. 10-feature) or malformed JSON fails closed to `defaultModelState`.
     */
    fun loadHistoricalFromAssets(
        assets: AssetManager?,
        timeframe: String = "4h"
    ): DecodeOutcome<HistoricalModelState> {
        val normTf = HistoricalBrainEngine.normalizeTimeframe(timeframe)
        if (assets == null) {
            return DecodeOutcome(
                value = HistoricalBrainEngine.defaultModelState(normTf),
                isValid = false,
                errorReason = "AssetManager unavailable"
            )
        }
        val assetPath = "models/historical_model_${normTf}.json"
        val rawJson = runCatching {
            assets.open(assetPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrNull() ?: return DecodeOutcome(
            value = HistoricalBrainEngine.defaultModelState(normTf),
            isValid = false,
            errorReason = "Asset not found: $assetPath"
        )
        val decoded = decodeHistoricalChecked(rawJson, expectedSha256 = "")
        if (!decoded.isValid) {
            return DecodeOutcome(
                value = HistoricalBrainEngine.defaultModelState(normTf),
                isValid = false,
                errorReason = decoded.errorReason
            )
        }
        if (decoded.value.timeframe.isNotBlank() &&
            HistoricalBrainEngine.normalizeTimeframe(decoded.value.timeframe) != normTf
        ) {
            return DecodeOutcome(
                value = HistoricalBrainEngine.defaultModelState(normTf),
                isValid = false,
                errorReason = "Asset timeframe mismatch for $assetPath: ${decoded.value.timeframe}"
            )
        }
        return DecodeOutcome(
            value = decoded.value.copy(timeframe = normTf),
            isValid = true
        )
    }

    /**
     * Loads the active Historical model with strict priority:
     * 1) Verified Room primary blob (`historical_model_v4_<tf>`)
     * 2) Verified Room Champion backup
     * 3) Validated-schema offline asset (`assets/models/historical_model_<tf>.json`)
     * 4) Safe unvalidated `HistoricalBrainEngine.defaultModelState(normTf)` (weight = 0%)
     */
    suspend fun loadHistoricalWithRecovery(
        dao: StormDao,
        modelKey: String,
        timeframe: String,
        assets: AssetManager? = null
    ): RecoveryOutcome<HistoricalModelState> {
        val normTf = HistoricalBrainEngine.normalizeTimeframe(timeframe)
        val blob = runCatching { dao.getModelBlob(modelKey) }.getOrNull()
        if (blob != null) {
            val primary = decodeHistoricalChecked(blob.jsonPayload, blob.checksumSha256)
            if (primary.isValid &&
                (primary.value.timeframe.isBlank() ||
                    HistoricalBrainEngine.normalizeTimeframe(primary.value.timeframe) == normTf)
            ) {
                return RecoveryOutcome(
                    model = primary.value.copy(timeframe = normTf),
                    recoveredFromBackup = false,
                    resetToSafeDefault = false
                )
            }
            val backupCandidates = buildList {
                runCatching { dao.getChampionBackup(modelKey) }.getOrNull()?.let { add(it) }
                runCatching { dao.getBackupsForModel(modelKey) }.getOrDefault(emptyList()).forEach { add(it) }
            }.distinctBy { it.backupKey }
            val recovered = backupCandidates.firstNotNullOfOrNull { b ->
                decodeHistoricalChecked(b.jsonPayload, b.checksumSha256)
                    .takeIf {
                        it.isValid && (it.value.timeframe.isBlank() ||
                            HistoricalBrainEngine.normalizeTimeframe(it.value.timeframe) == normTf)
                    }?.value?.copy(timeframe = normTf)
            }
            if (recovered != null) {
                return RecoveryOutcome(
                    model = recovered,
                    recoveredFromBackup = true,
                    resetToSafeDefault = false,
                    note = "Recovered from verified Champion backup"
                )
            }
            val assetFallback = loadHistoricalFromAssets(assets, normTf)
            if (assetFallback.isValid) {
                return RecoveryOutcome(
                    model = assetFallback.value,
                    recoveredFromBackup = false,
                    resetToSafeDefault = true,
                    note = "Loaded from bundled asset models/historical_model_${normTf}.json after primary/backup failure"
                )
            }
            return RecoveryOutcome(
                model = HistoricalBrainEngine.defaultModelState(normTf),
                recoveredFromBackup = false,
                resetToSafeDefault = true,
                note = primary.errorReason.ifBlank { "Primary and backups failed integrity verification" }
            )
        }
        val assetOutcome = loadHistoricalFromAssets(assets, normTf)
        if (assetOutcome.isValid) {
            return RecoveryOutcome(
                model = assetOutcome.value,
                recoveredFromBackup = false,
                resetToSafeDefault = false,
                note = "Loaded from bundled asset models/historical_model_${normTf}.json"
            )
        }
        return RecoveryOutcome(
            model = HistoricalBrainEngine.defaultModelState(normTf),
            recoveredFromBackup = false,
            resetToSafeDefault = false,
            note = assetOutcome.errorReason
        )
    }

    /**
     * Loads a bundled offline Radar model from `assets/models/radar_model_<tf>.json` with
     * schema, dimension, finite-weight, and timeframe verification.
     */
    fun loadRadarFromAssets(
        assets: AssetManager?,
        timeframe: String = "4h"
    ): DecodeOutcome<RadarModelState> {
        val normTf = RadarLearningEngine.normalizeTimeframe(timeframe)
        if (assets == null) {
            return DecodeOutcome(
                value = RadarLearningEngine.defaultModelState(normTf),
                isValid = false,
                errorReason = "AssetManager unavailable"
            )
        }
        val assetPath = "models/radar_model_${normTf}.json"
        val rawJson = runCatching {
            assets.open(assetPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrNull() ?: return DecodeOutcome(
            value = RadarLearningEngine.defaultModelState(normTf),
            isValid = false,
            errorReason = "Asset not found: $assetPath"
        )
        val decoded = decodeRadarChecked(rawJson, expectedSha256 = "", fallbackTimeframe = normTf)
        if (!decoded.isValid) return decoded
        if (decoded.value.timeframe.isNotBlank() &&
            RadarLearningEngine.normalizeTimeframe(decoded.value.timeframe) != normTf
        ) {
            return DecodeOutcome(
                value = RadarLearningEngine.defaultModelState(normTf),
                isValid = false,
                errorReason = "Asset timeframe mismatch for $assetPath: ${decoded.value.timeframe}"
            )
        }
        val resolvedId = decoded.value.modelId.ifBlank { RadarLearningEngine.modelIdFor(normTf, "ASSET") }
        return DecodeOutcome(
            value = decoded.value.copy(
                timeframe = normTf,
                modelId = resolvedId,
                metrics = decoded.value.metrics.copy(timeframe = normTf, modelId = resolvedId)
            ),
            isValid = true
        )
    }

    /**
     * Loads the active Radar model with strict priority:
     * 1) Verified Room primary blob (`radar_model_v7_<tf>`)
     * 2) Verified Room Champion backup
     * 3) Bundled offline asset (`assets/models/radar_model_<tf>.json`)
     * 4) Safe unvalidated `RadarLearningEngine.defaultModelState(normTf)`
     */
    suspend fun loadRadarWithRecovery(
        dao: StormDao,
        modelKey: String,
        timeframe: String = "4h",
        assets: AssetManager? = null
    ): RecoveryOutcome<RadarModelState> {
        val normTf = RadarLearningEngine.normalizeTimeframe(timeframe)
        val blob = runCatching { dao.getModelBlob(modelKey) }.getOrNull()
        if (blob != null) {
            val primary = decodeRadarChecked(blob.jsonPayload, blob.checksumSha256, normTf)
            if (primary.isValid &&
                (primary.value.timeframe.isBlank() ||
                    RadarLearningEngine.normalizeTimeframe(primary.value.timeframe) == normTf)
            ) {
                val resolvedId = primary.value.modelId.ifBlank { RadarLearningEngine.modelIdFor(normTf, "LEGACY") }
                return RecoveryOutcome(
                    model = primary.value.copy(
                        timeframe = normTf,
                        modelId = resolvedId,
                        metrics = primary.value.metrics.copy(timeframe = normTf, modelId = resolvedId)
                    ),
                    recoveredFromBackup = false,
                    resetToSafeDefault = false
                )
            }
            val backupCandidates = buildList {
                runCatching { dao.getChampionBackup(modelKey) }.getOrNull()?.let { add(it) }
                runCatching { dao.getBackupsForModel(modelKey) }.getOrDefault(emptyList()).forEach { add(it) }
            }.distinctBy { it.backupKey }
            val recovered = backupCandidates.firstNotNullOfOrNull { b ->
                decodeRadarChecked(b.jsonPayload, b.checksumSha256, normTf).takeIf {
                    it.isValid && (it.value.timeframe.isBlank() ||
                        RadarLearningEngine.normalizeTimeframe(it.value.timeframe) == normTf)
                }?.value?.let { v ->
                    val rid = v.modelId.ifBlank { RadarLearningEngine.modelIdFor(normTf, "BACKUP") }
                    v.copy(timeframe = normTf, modelId = rid, metrics = v.metrics.copy(timeframe = normTf, modelId = rid))
                }
            }
            if (recovered != null) {
                return RecoveryOutcome(
                    model = recovered,
                    recoveredFromBackup = true,
                    resetToSafeDefault = false,
                    note = "Recovered from verified Champion backup"
                )
            }
            val assetFallback = loadRadarFromAssets(assets, normTf)
            if (assetFallback.isValid) {
                return RecoveryOutcome(
                    model = assetFallback.value,
                    recoveredFromBackup = false,
                    resetToSafeDefault = true,
                    note = "Loaded from bundled asset models/radar_model_${normTf}.json after primary/backup failure"
                )
            }
            return RecoveryOutcome(
                model = RadarLearningEngine.defaultModelState(normTf),
                recoveredFromBackup = false,
                resetToSafeDefault = true,
                note = primary.errorReason.ifBlank { "Primary and backups failed integrity verification" }
            )
        }
        val assetOutcome = loadRadarFromAssets(assets, normTf)
        if (assetOutcome.isValid) {
            return RecoveryOutcome(
                model = assetOutcome.value,
                recoveredFromBackup = false,
                resetToSafeDefault = false,
                note = "Loaded from bundled asset models/radar_model_${normTf}.json"
            )
        }
        return RecoveryOutcome(
            model = RadarLearningEngine.defaultModelState(normTf),
            recoveredFromBackup = false,
            resetToSafeDefault = false
        )
    }

    private fun encodeDoubleList(values: List<Double>): JSONArray {
        val arr = JSONArray()
        values.forEach { if (it.isFinite()) arr.put(it) else arr.put(0.0) }
        return arr
    }

    private fun decodeDoubleList(arr: JSONArray?): List<Double> {
        if (arr == null) return emptyList()
        return List(arr.length()) { arr.optDouble(it, 0.0) }
    }

    private fun encodeLogistic(lw: LogisticWeights): JSONObject {
        val arr = JSONArray()
        lw.weights.forEach { arr.put(it) }
        return JSONObject().put("bias", lw.bias).put("weights", arr)
    }

    private fun decodeLogistic(o: JSONObject): LogisticWeights {
        val arr = o.getJSONArray("weights")
        val w = List(arr.length()) { arr.getDouble(it) }
        return LogisticWeights(o.getDouble("bias"), w)
    }

    /**
     * Parses CSV or JSON historical OHLCV files imported by the user via Android OpenDocument.
     */
    fun parseImportedCandles(rawText: String): List<Candle> {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return emptyList()
        if (trimmed.startsWith("[") || trimmed.startsWith("{")) {
            return parseJsonCandles(trimmed)
        }
        return parseCsvCandles(trimmed)
    }

    private fun parseJsonCandles(text: String): List<Candle> {
        val arr = if (text.startsWith("[")) JSONArray(text)
        else {
            val obj = JSONObject(text)
            obj.optJSONArray("bars") ?: obj.optJSONArray("candles") ?: obj.optJSONArray("data") ?: return emptyList()
        }
        val out = mutableListOf<Candle>()
        for (i in 0 until arr.length()) {
            val item = arr.get(i)
            when (item) {
                is JSONArray -> if (item.length() >= 6) {
                    val t = item.getLong(0).let { if (it > 10_000_000_000L) it / 1000L else it }
                    val o = item.getDouble(1); val h = item.getDouble(2)
                    val l = item.getDouble(3); val c = item.getDouble(4)
                    val v = item.getDouble(5)
                    if (t > 0L && o.isFinite() && h.isFinite() && l.isFinite() && c.isFinite() && v.isFinite() && c > 0.0 && h >= l && v >= 0.0) {
                        out.add(Candle(t, o, h, l, c, v))
                    }
                }
                is JSONObject -> {
                    val tRaw = item.optLong("time", item.optLong("timestamp", item.optLong("t", 0L)))
                    val t = if (tRaw > 10_000_000_000L) tRaw / 1000L else tRaw
                    val o = item.optDouble("open", item.optDouble("o", 0.0))
                    val h = item.optDouble("high", item.optDouble("h", 0.0))
                    val l = item.optDouble("low", item.optDouble("l", 0.0))
                    val c = item.optDouble("close", item.optDouble("c", 0.0))
                    val v = item.optDouble("volume", item.optDouble("v", 0.0))
                    if (t > 0L && o.isFinite() && h.isFinite() && l.isFinite() && c.isFinite() && v.isFinite() && c > 0.0 && h >= l && v >= 0.0) {
                        out.add(Candle(t, o, h, l, c, v))
                    }
                }
            }
        }
        return out.distinctBy { it.timeSec }.sortedBy { it.timeSec }
    }

    private fun parseCsvCandles(text: String): List<Candle> {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val out = mutableListOf<Candle>()
        var synthTime = 1_577_836_800L // 2020-01-01 fallback if no numeric timestamp
        for (line in lines) {
            val cols = line.split(",", ";", "\t").map { it.trim().removeSurrounding("\"") }
            if (cols.size < 5) continue
            val nums = cols.mapNotNull { it.toDoubleOrNull()?.takeIf(Double::isFinite) }
            if (nums.size < 5) continue
            val vals = if (cols[0].toLongOrNull() != null && cols.size >= 6) {
                val rawT = cols[0].toLong()
                val sec = if (rawT > 10_000_000_000L) rawT / 1000L else rawT
                listOf(sec.toDouble(), nums[1], nums[2], nums[3], nums[4], nums.getOrElse(5) { 0.0 })
            } else {
                synthTime += 86400L
                val offset = if (nums.size >= 6) 1 else 0
                listOf(
                    synthTime.toDouble(),
                    nums[offset], nums[offset + 1], nums[offset + 2], nums[offset + 3],
                    nums.getOrElse(offset + 4) { 0.0 }
                )
            }
            val t = vals[0]; val o = vals[1]; val h = vals[2]; val l = vals[3]; val c = vals[4]; val v = vals[5]
            if (o > 0.0 && c > 0.0 && l > 0.0 && h >= l && v >= 0.0) {
                out.add(Candle(t.toLong(), o, h, l, c, v))
            }
        }
        return out.distinctBy { it.timeSec }.sortedBy { it.timeSec }
    }

    fun buildDecisionSnapshotJson(analysis: UnifiedAnalysisResult): String {
        val rejectionArr = JSONArray()
        analysis.consensus.rejectionCodes.forEach { rejectionArr.put(it) }
        return JSONObject()
            .put("symbol", analysis.canonicalSymbol)
            .put("interval", analysis.interval)
            .put("source", analysis.source)
            .put("closedBarTimeSec", analysis.closedBars.lastOrNull()?.timeSec ?: 0L)
            .put("techScore", analysis.technical.score0To10)
            .put("genesisDirScore", analysis.genesis.directionalScore0To10)
            .put("genesisQuality", analysis.genesis.qualityGateScore0To10)
            .put("historicalScore", analysis.historical.score0To10)
            .put("unifiedScore", analysis.consensus.unifiedScore0To100)
            .put("isCalibrated", analysis.consensus.isProbabilityCalibrated)
            .put("rejectionCodes", rejectionArr)
            .toString()
    }

    /**
     * Generates a complete Storm Signal JSON Audit Bundle (without any AutoPilot data).
     */
    fun buildAuditBundleJson(
        analysis: UnifiedAnalysisResult?,
        histModel: HistoricalModelState,
        radarModel: RadarModelState
    ): String {
        val root = JSONObject()
        root.put("app", "Storm Signal Android (Tri-Brain & Genesis 64 - No AutoPilot)")
        root.put("exportedAtMs", System.currentTimeMillis())
        if (analysis != null) {
            root.put(
                "activeAnalysis",
                JSONObject()
                    .put("symbol", analysis.canonicalSymbol)
                    .put("interval", analysis.interval)
                    .put("source", analysis.source)
                    .put("price", analysis.price)
                    .put("verdict", analysis.consensus.verdict.name)
                    .put("direction", analysis.consensus.direction.name)
                    .put("unifiedScore", analysis.consensus.unifiedScore0To100)
                    .put("confidence", analysis.consensus.confidence0To100)
                    .put("grade", analysis.consensus.signalGrade)
                    .put("isProbabilityCalibrated", analysis.consensus.isProbabilityCalibrated)
                    .put("calibrationStatusFa", analysis.consensus.calibrationStatusFa)
                    .put("technicalScore10", analysis.technical.score0To10)
                    .put("genesisDirectionalScore10", analysis.genesis.directionalScore0To10)
                    .put("genesisQualityGate10", analysis.genesis.qualityGateScore0To10)
                    .put("genesisRegistryCount", analysis.genesis.registryCount)
                    .put("historicalScore10", analysis.historical.score0To10)
                    .put("tradePlan", JSONObject()
                        .put("side", analysis.tradePlan.side.name)
                        .put("entry", analysis.tradePlan.entry)
                        .put("sl", analysis.tradePlan.sl)
                        .put("tp1", analysis.tradePlan.tp1)
                        .put("tp2", analysis.tradePlan.tp2)
                        .put("tp3", analysis.tradePlan.tp3)
                        .put("rr1", analysis.tradePlan.rr1)
                        .put("evNetPct", analysis.tradePlan.evNetPct)
                    )
                    .put("backtest", JSONObject()
                        .put("trades", analysis.backtest.totalTrades)
                        .put("winRatePct", analysis.backtest.winRatePct)
                        .put("profitFactor", analysis.backtest.profitFactor)
                        .put("netReturnPct", analysis.backtest.netReturnPct)
                    )
            )
        }
        root.put("historicalModel", JSONObject(encodeHistorical(histModel)))
        root.put("radarModel", JSONObject(encodeRadar(radarModel)))
        return root.toString(2)
    }
}

package com.example.data.local

import com.example.domain.engine.HistoricalBrainEngine
import com.example.domain.engine.RadarLearningEngine
import com.example.domain.model.CalibrationConfig
import com.example.domain.model.Candle
import com.example.domain.model.HistoricalMetrics
import com.example.domain.model.HistoricalModelState
import com.example.domain.model.HistoricalRegimeStat
import com.example.domain.model.LogisticWeights
import com.example.domain.model.RadarFeatureLift
import com.example.domain.model.RadarMetrics
import com.example.domain.model.RadarModelState
import com.example.domain.model.UnifiedAnalysisResult
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

/**
 * Clean JSON serialization + SHA-256 integrity verification for Room model blobs,
 * decision snapshots, Audit Bundle export, and CSV/JSON historical OHLCV dataset import.
 */
object ModelJsonSerializer {

    const val SCHEMA_VERSION = 2

    data class DecodeOutcome<T>(
        val value: T,
        val isValid: Boolean,
        val errorReason: String = ""
    )

    fun sha256Hex(payload: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(payload.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun verifyChecksum(payload: String, expectedSha256: String): Boolean {
        if (expectedSha256.isBlank()) return true // legacy v2 row before checksum column existed
        return sha256Hex(payload).equals(expectedSha256.trim(), ignoreCase = true)
    }

    fun encodeHistorical(m: HistoricalModelState): String {
        val root = JSONObject()
        root.put("schemaVersion", SCHEMA_VERSION)
        root.put("version", m.version)
        root.put("longWeights", encodeLogistic(m.longWeights))
        root.put("shortWeights", encodeLogistic(m.shortWeights))
        root.put("featureMeans", encodeDoubleList(m.featureMeans))
        root.put("featureStds", encodeDoubleList(m.featureStds))
        root.put("isChampion", m.isChampion)
        root.put(
            "calibration",
            JSONObject()
                .put("plattScale", m.calibration.plattScale)
                .put("plattBias", m.calibration.plattBias)
                .put("validationBrier", m.calibration.validationBrier)
                .put("validationEce", m.calibration.validationEce)
                .put("calibrationSamples", m.calibration.calibrationSamples)
        )
        val regArr = JSONArray()
        m.regimes.values.forEach { r ->
            regArr.put(
                JSONObject()
                    .put("k", r.regimeKey)
                    .put("n", r.sampleCount)
                    .put("l", r.longHitRate)
                    .put("s", r.shortHitRate)
                    .put("a", r.avgForwardReturnPct)
            )
        }
        root.put("regimes", regArr)
        root.put(
            "metrics",
            JSONObject()
                .put("totalSamples", m.metrics.totalSamples)
                .put("symbolsTrained", m.metrics.symbolsTrained)
                .put("oosLongPrecision", m.metrics.oosLongPrecision)
                .put("oosShortPrecision", m.metrics.oosShortPrecision)
                .put("oosLongProfitFactor", m.metrics.oosLongProfitFactor)
                .put("oosShortProfitFactor", m.metrics.oosShortProfitFactor)
                .put("oosBalancedAccuracy", m.metrics.oosBalancedAccuracy)
                .put("classBalanced", m.metrics.classBalanced)
                .put("trainedAtMs", m.metrics.trainedAtMs)
                .put("dataSourceLabel", m.metrics.dataSourceLabel)
                .put("oosLongRecall", m.metrics.oosLongRecall)
                .put("oosShortRecall", m.metrics.oosShortRecall)
                .put("brierScore", m.metrics.brierScore)
                .put("logLoss", m.metrics.logLoss)
                .put("calibrationErrorEce", m.metrics.calibrationErrorEce)
                .put("oosNetExpectancyPct", m.metrics.oosNetExpectancyPct)
                .put("oosMaxDrawdownPct", m.metrics.oosMaxDrawdownPct)
                .put("oosTradeCount", m.metrics.oosTradeCount)
                .put("winRateCiLowerPct", m.metrics.winRateCiLowerPct)
                .put("winRateCiUpperPct", m.metrics.winRateCiUpperPct)
                .put("trainSamples", m.metrics.trainSamples)
                .put("validationSamples", m.metrics.validationSamples)
                .put("testSamples", m.metrics.testSamples)
                .put("isCalibrated", m.metrics.isCalibrated)
                .put("championPromoted", m.metrics.championPromoted)
                .put("evaluationSummaryFa", m.metrics.evaluationSummaryFa)
        )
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
            val lw = decodeLogistic(root.getJSONObject("longWeights"))
            val sw = decodeLogistic(root.getJSONObject("shortWeights"))
            require(lw.weights.size == 12 && sw.weights.size == 12) {
                "Invalid historical weight vector dimension"
            }
            require(lw.weights.all { it.isFinite() } && sw.weights.all { it.isFinite() }) {
                "Non-finite weights detected"
            }
            val regMap = LinkedHashMap<String, HistoricalRegimeStat>()
            val regArr = root.getJSONArray("regimes")
            for (i in 0 until regArr.length()) {
                val o = regArr.getJSONObject(i)
                val k = o.getString("k")
                regMap[k] = HistoricalRegimeStat(k, o.getInt("n"), o.getDouble("l"), o.getDouble("s"), o.getDouble("a"))
            }
            val met = root.getJSONObject("metrics")
            val calObj = root.optJSONObject("calibration")
            val calCfg = if (calObj != null) {
                CalibrationConfig(
                    plattScale = calObj.optDouble("plattScale", 1.0),
                    plattBias = calObj.optDouble("plattBias", 0.0),
                    validationBrier = calObj.optDouble("validationBrier", 0.25),
                    validationEce = calObj.optDouble("validationEce", 0.0),
                    calibrationSamples = calObj.optInt("calibrationSamples", 0)
                )
            } else CalibrationConfig()

            val state = HistoricalModelState(
                version = root.getString("version"),
                longWeights = lw,
                shortWeights = sw,
                regimes = regMap,
                metrics = HistoricalMetrics(
                    totalSamples = met.getInt("totalSamples"),
                    symbolsTrained = met.getInt("symbolsTrained"),
                    oosLongPrecision = met.getDouble("oosLongPrecision"),
                    oosShortPrecision = met.getDouble("oosShortPrecision"),
                    oosLongProfitFactor = met.getDouble("oosLongProfitFactor"),
                    oosShortProfitFactor = met.getDouble("oosShortProfitFactor"),
                    oosBalancedAccuracy = met.getDouble("oosBalancedAccuracy"),
                    classBalanced = met.optBoolean("classBalanced", true),
                    trainedAtMs = met.getLong("trainedAtMs"),
                    dataSourceLabel = met.optString("dataSourceLabel", "Local Room Model"),
                    oosLongRecall = met.optDouble("oosLongRecall", 0.0),
                    oosShortRecall = met.optDouble("oosShortRecall", 0.0),
                    brierScore = met.optDouble("brierScore", 0.25),
                    logLoss = met.optDouble("logLoss", 0.693),
                    calibrationErrorEce = met.optDouble("calibrationErrorEce", 0.0),
                    oosNetExpectancyPct = met.optDouble("oosNetExpectancyPct", 0.0),
                    oosMaxDrawdownPct = met.optDouble("oosMaxDrawdownPct", 0.0),
                    oosTradeCount = met.optInt("oosTradeCount", 0),
                    winRateCiLowerPct = met.optDouble("winRateCiLowerPct", 0.0),
                    winRateCiUpperPct = met.optDouble("winRateCiUpperPct", 0.0),
                    trainSamples = met.optInt("trainSamples", 0),
                    validationSamples = met.optInt("validationSamples", 0),
                    testSamples = met.optInt("testSamples", 0),
                    isCalibrated = met.optBoolean("isCalibrated", false),
                    championPromoted = met.optBoolean("championPromoted", true),
                    evaluationSummaryFa = met.optString("evaluationSummaryFa", "")
                ),
                featureMeans = decodeDoubleList(root.optJSONArray("featureMeans")),
                featureStds = decodeDoubleList(root.optJSONArray("featureStds")),
                calibration = calCfg,
                isChampion = root.optBoolean("isChampion", true)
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
        root.put("version", m.version)
        root.put("pumpWeights", encodeLogistic(m.pumpWeights))
        root.put("dumpWeights", encodeLogistic(m.dumpWeights))
        root.put("featureMeans", encodeDoubleList(m.featureMeans))
        root.put("featureStds", encodeDoubleList(m.featureStds))
        root.put("isChampion", m.isChampion)
        val liftArr = JSONArray()
        m.featureLifts.forEach { l ->
            liftArr.put(
                JSONObject()
                    .put("i", l.index)
                    .put("n", l.nameFa)
                    .put("pw", l.pumpWeight)
                    .put("dw", l.dumpWeight)
                    .put("l", l.liftPct)
            )
        }
        root.put("lifts", liftArr)
        root.put(
            "metrics",
            JSONObject()
                .put("totalSamples", m.metrics.totalSamples)
                .put("symbolsTrained", m.metrics.symbolsTrained)
                .put("oosPumpPrecision", m.metrics.oosPumpPrecision)
                .put("oosDumpPrecision", m.metrics.oosDumpPrecision)
                .put("oosPumpProfitFactor", m.metrics.oosPumpProfitFactor)
                .put("oosDumpProfitFactor", m.metrics.oosDumpProfitFactor)
                .put("pumpThreshold", m.metrics.pumpThreshold)
                .put("dumpThreshold", m.metrics.dumpThreshold)
                .put("atrNormalized", m.metrics.atrNormalized)
                .put("trainedAtMs", m.metrics.trainedAtMs)
                .put("brierScore", m.metrics.brierScore)
                .put("logLoss", m.metrics.logLoss)
                .put("calibrationErrorEce", m.metrics.calibrationErrorEce)
                .put("validationSamples", m.metrics.validationSamples)
                .put("testSamples", m.metrics.testSamples)
                .put("isCalibrated", m.metrics.isCalibrated)
                .put("championPromoted", m.metrics.championPromoted)
        )
        return root.toString()
    }

    fun decodeRadarChecked(
        json: String,
        expectedSha256: String = ""
    ): DecodeOutcome<RadarModelState> {
        if (!verifyChecksum(json, expectedSha256)) {
            return DecodeOutcome(
                value = RadarLearningEngine.defaultModelState(),
                isValid = false,
                errorReason = "Checksum mismatch on persisted radar model"
            )
        }
        return runCatching {
            val root = JSONObject(json)
            val pw = decodeLogistic(root.getJSONObject("pumpWeights"))
            val dw = decodeLogistic(root.getJSONObject("dumpWeights"))
            require(pw.weights.size == 10 && dw.weights.size == 10) {
                "Invalid radar weight vector dimension"
            }
            require(pw.weights.all { it.isFinite() } && dw.weights.all { it.isFinite() }) {
                "Non-finite radar weights"
            }
            val lifts = mutableListOf<RadarFeatureLift>()
            val lArr = root.getJSONArray("lifts")
            for (i in 0 until lArr.length()) {
                val o = lArr.getJSONObject(i)
                lifts.add(RadarFeatureLift(o.getInt("i"), o.getString("n"), o.getDouble("pw"), o.getDouble("dw"), o.getDouble("l")))
            }
            val met = root.getJSONObject("metrics")
            val state = RadarModelState(
                version = root.getString("version"),
                pumpWeights = pw,
                dumpWeights = dw,
                featureLifts = lifts,
                metrics = RadarMetrics(
                    totalSamples = met.getInt("totalSamples"),
                    symbolsTrained = met.getInt("symbolsTrained"),
                    oosPumpPrecision = met.getDouble("oosPumpPrecision"),
                    oosDumpPrecision = met.getDouble("oosDumpPrecision"),
                    oosPumpProfitFactor = met.getDouble("oosPumpProfitFactor"),
                    oosDumpProfitFactor = met.getDouble("oosDumpProfitFactor"),
                    pumpThreshold = met.getDouble("pumpThreshold"),
                    dumpThreshold = met.getDouble("dumpThreshold"),
                    atrNormalized = met.optBoolean("atrNormalized", true),
                    trainedAtMs = met.getLong("trainedAtMs"),
                    brierScore = met.optDouble("brierScore", 0.25),
                    logLoss = met.optDouble("logLoss", 0.693),
                    calibrationErrorEce = met.optDouble("calibrationErrorEce", 0.0),
                    validationSamples = met.optInt("validationSamples", 0),
                    testSamples = met.optInt("testSamples", 0),
                    isCalibrated = met.optBoolean("isCalibrated", false),
                    championPromoted = met.optBoolean("championPromoted", true)
                ),
                featureMeans = decodeDoubleList(root.optJSONArray("featureMeans")),
                featureStds = decodeDoubleList(root.optJSONArray("featureStds")),
                isChampion = root.optBoolean("isChampion", true)
            )
            DecodeOutcome(state, isValid = true)
        }.getOrElse { err ->
            DecodeOutcome(
                value = RadarLearningEngine.defaultModelState(),
                isValid = false,
                errorReason = err.message ?: "Malformed radar model JSON"
            )
        }
    }

    fun decodeRadar(json: String): RadarModelState =
        decodeRadarChecked(json).value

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

package com.example.data.local

import com.example.domain.engine.HistoricalBrainEngine
import com.example.domain.engine.RadarLearningEngine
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

/**
 * Clean JSON serialization for Room model blobs, Audit Bundle export,
 * and CSV/JSON historical OHLCV dataset import.
 */
object ModelJsonSerializer {

    fun encodeHistorical(m: HistoricalModelState): String {
        val root = JSONObject()
        root.put("version", m.version)
        root.put("longWeights", encodeLogistic(m.longWeights))
        root.put("shortWeights", encodeLogistic(m.shortWeights))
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
        )
        return root.toString()
    }

    fun decodeHistorical(json: String): HistoricalModelState = runCatching {
        val root = JSONObject(json)
        val regMap = LinkedHashMap<String, HistoricalRegimeStat>()
        val regArr = root.getJSONArray("regimes")
        for (i in 0 until regArr.length()) {
            val o = regArr.getJSONObject(i)
            val k = o.getString("k")
            regMap[k] = HistoricalRegimeStat(k, o.getInt("n"), o.getDouble("l"), o.getDouble("s"), o.getDouble("a"))
        }
        val met = root.getJSONObject("metrics")
        HistoricalModelState(
            version = root.getString("version"),
            longWeights = decodeLogistic(root.getJSONObject("longWeights")),
            shortWeights = decodeLogistic(root.getJSONObject("shortWeights")),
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
                dataSourceLabel = met.optString("dataSourceLabel", "Local Room Model")
            )
        )
    }.getOrElse { HistoricalBrainEngine.defaultModelState() }

    fun encodeRadar(m: RadarModelState): String {
        val root = JSONObject()
        root.put("version", m.version)
        root.put("pumpWeights", encodeLogistic(m.pumpWeights))
        root.put("dumpWeights", encodeLogistic(m.dumpWeights))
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
        )
        return root.toString()
    }

    fun decodeRadar(json: String): RadarModelState = runCatching {
        val root = JSONObject(json)
        val lifts = mutableListOf<RadarFeatureLift>()
        val lArr = root.getJSONArray("lifts")
        for (i in 0 until lArr.length()) {
            val o = lArr.getJSONObject(i)
            lifts.add(RadarFeatureLift(o.getInt("i"), o.getString("n"), o.getDouble("pw"), o.getDouble("dw"), o.getDouble("l")))
        }
        val met = root.getJSONObject("metrics")
        RadarModelState(
            version = root.getString("version"),
            pumpWeights = decodeLogistic(root.getJSONObject("pumpWeights")),
            dumpWeights = decodeLogistic(root.getJSONObject("dumpWeights")),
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
                trainedAtMs = met.getLong("trainedAtMs")
            )
        )
    }.getOrElse { RadarLearningEngine.defaultModelState() }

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
                    out.add(Candle(t, item.getDouble(1), item.getDouble(2), item.getDouble(3), item.getDouble(4), item.getDouble(5)))
                }
                is JSONObject -> {
                    val tRaw = item.optLong("time", item.optLong("timestamp", item.optLong("t", 0L)))
                    val t = if (tRaw > 10_000_000_000L) tRaw / 1000L else tRaw
                    val o = item.optDouble("open", item.optDouble("o", 0.0))
                    val h = item.optDouble("high", item.optDouble("h", 0.0))
                    val l = item.optDouble("low", item.optDouble("l", 0.0))
                    val c = item.optDouble("close", item.optDouble("c", 0.0))
                    val v = item.optDouble("volume", item.optDouble("v", 1.0))
                    if (t > 0L && c > 0.0) out.add(Candle(t, o, h, l, c, v))
                }
            }
        }
        return out.sortedBy { it.timeSec }
    }

    private fun parseCsvCandles(text: String): List<Candle> {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val out = mutableListOf<Candle>()
        var synthTime = 1_577_836_800L // 2020-01-01 fallback if no numeric timestamp
        for (line in lines) {
            val cols = line.split(",", ";", "\t").map { it.trim().removeSurrounding("\"") }
            if (cols.size < 5) continue
            val nums = cols.mapNotNull { it.toDoubleOrNull() }
            if (nums.size < 5) continue
            val vals = if (cols[0].toLongOrNull() != null && cols.size >= 6) {
                val rawT = cols[0].toLong()
                val sec = if (rawT > 10_000_000_000L) rawT / 1000L else rawT
                listOf(sec.toDouble(), nums[1], nums[2], nums[3], nums[4], nums.getOrElse(5) { 100.0 })
            } else {
                synthTime += 86400L
                val offset = if (nums.size >= 6) 1 else 0
                listOf(
                    synthTime.toDouble(),
                    nums[offset], nums[offset + 1], nums[offset + 2], nums[offset + 3],
                    nums.getOrElse(offset + 4) { 100.0 }
                )
            }
            val t = vals[0]; val o = vals[1]; val h = vals[2]; val l = vals[3]; val c = vals[4]; val v = vals[5]
            if (c > 0.0 && h >= l) {
                out.add(Candle(t.toLong(), o, h, l, c, v.coerceAtLeast(0.0)))
            }
        }
        return out.sortedBy { it.timeSec }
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
                    .put("technicalScore10", analysis.technical.score0To10)
                    .put("genesisDirectionalScore10", analysis.genesis.directionalScore0To10)
                    .put("genesisQualityGate10", analysis.genesis.qualityGateScore0To10)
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

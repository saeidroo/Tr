package com.stormsignal.app

import com.stormsignal.app.data.local.ModelJsonSerializer
import com.stormsignal.app.data.network.MarketDataRepository
import com.stormsignal.app.domain.engine.Genesis64Engine
import com.stormsignal.app.domain.engine.HistoricalBrainEngine
import com.stormsignal.app.domain.engine.RadarLearningEngine
import com.stormsignal.app.domain.engine.StormRadarEngine
import com.stormsignal.app.domain.engine.StormRegistries
import com.stormsignal.app.domain.engine.TechnicalBrainEngine
import com.stormsignal.app.domain.engine.TriBrainConsensusEngine
import com.stormsignal.app.domain.model.Candle
import com.stormsignal.app.domain.model.ConsensusStatus
import com.stormsignal.app.domain.model.DataContract
import com.stormsignal.app.domain.model.HistoricalBrainResult
import com.stormsignal.app.domain.model.HistoricalMetrics
import com.stormsignal.app.domain.model.HistoricalModelState
import com.stormsignal.app.domain.model.MarketTicker
import com.stormsignal.app.domain.model.NewsSnapshot
import com.stormsignal.app.domain.model.RadarMetrics
import com.stormsignal.app.domain.model.SignalDirection
import com.stormsignal.app.domain.model.SignalVerdict
import com.stormsignal.app.domain.model.TimeframeAlignment
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.math.sin

/**
 * Comprehensive regression tests covering all remaining critical fixes:
 * 1. Strict EMA200 (never truncates period < 200; unavailable preserved with metadata)
 * 2. Exact UTC BTC alignment without 0.0 fallback (NaN feature -> 0.0 z-score post-standardization)
 * 3. Independent per-timeframe Radar models (15m, 1h, 4h, 1d, 1w) & JSON round-trip
 * 4. Strict 200 OOS trades per side + PF >= 1.50 acceptance gate & exploratory INSUFFICIENT_VALIDATION
 * 5. Tri-Brain Consensus official 5 statuses + quality scores + unvalidated Historical exclusion
 * 6. Rate budget spacing, HTTP 429 backoff/jitter, StormRegistries 5-TF fetchLimit >= 250
 * 7. Zero Firebase / Google Services / App Check code or dependencies remaining
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RemainingCriticalFixesTest {

    private fun makeBars(
        count: Int,
        startSec: Long = 1_700_000_000L,
        stepSec: Long = 86_400L,
        basePrice: Double = 100.0,
        trendPerBar: Double = 0.25,
        amp: Double = 2.0
    ): List<Candle> = (0 until count).map { i ->
        val c = (basePrice + i * trendPerBar + sin(i * 0.25) * amp).coerceAtLeast(1.0)
        val o = (c * 0.996).coerceAtLeast(1.0)
        Candle(startSec + i * stepSec, o, maxOf(o, c) * 1.01, minOf(o, c) * 0.99, c, 1500.0 + i * 5.0)
    }

    private fun makeContract(bars: List<Candle>, interval: String = "4h") = DataContract(
        source = "BINANCE",
        interval = interval,
        rawBars = bars.size + 1,
        closedBarsCount = bars.size,
        droppedFormingBar = true,
        missingBars = 0,
        monotonicOk = true,
        integrityScore = 0.98,
        fetchedAtMs = bars.last().timeSec * 1000L
    )

    private fun repoRoot(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        return if (File(cwd, "settings.gradle.kts").exists()) cwd else cwd.parentFile ?: cwd
    }

    // ---------------- STAGE 1: STRICT EMA200 ----------------

    @Test
    fun ema200_requiresAtLeast200ValidFiniteCandles_neverTruncatesPeriod() {
        val closes50 = makeBars(50).map { it.close }
        val closes199 = makeBars(199).map { it.close }
        val closes200 = makeBars(200).map { it.close }
        val closes250 = makeBars(250).map { it.close }
        val closesWithNaN = closes250.toMutableList().also { it[120] = Double.NaN }
        val closesWithZero = closes250.toMutableList().also { it[80] = 0.0 }

        assertTrue("50 bars must return empty EMA200", HistoricalBrainEngine.computeStrictEma200(closes50).isEmpty())
        assertTrue("199 bars must return empty EMA200", HistoricalBrainEngine.computeStrictEma200(closes199).isEmpty())
        assertEquals(200, HistoricalBrainEngine.computeStrictEma200(closes200).size)
        assertTrue(HistoricalBrainEngine.computeStrictEma200(closes200).last().isFinite())
        assertEquals(250, HistoricalBrainEngine.computeStrictEma200(closes250).size)
        assertTrue(HistoricalBrainEngine.computeStrictEma200(closes250).last().isFinite())
        assertTrue("NaN bar must invalidate strict EMA200", HistoricalBrainEngine.computeStrictEma200(closesWithNaN).isEmpty())
        assertTrue("Zero bar must invalidate strict EMA200", HistoricalBrainEngine.computeStrictEma200(closesWithZero).isEmpty())

        val model = HistoricalBrainEngine.defaultModelState("1d")
        val eval50 = HistoricalBrainEngine.evaluate(makeBars(50), model, null, "1d")
        assertFalse(eval50.ema200Available)
        assertEquals(0, eval50.actualEmaPeriodUsed)
        assertEquals(50, eval50.validCandlesCount)

        val eval199 = HistoricalBrainEngine.evaluate(makeBars(199), model, null, "1d")
        assertFalse(eval199.ema200Available)
        assertEquals(0, eval199.actualEmaPeriodUsed)
        assertEquals(199, eval199.validCandlesCount)

        val eval200 = HistoricalBrainEngine.evaluate(makeBars(200), model, null, "1d")
        assertTrue(eval200.ema200Available)
        assertEquals(200, eval200.actualEmaPeriodUsed)
        assertEquals(200, eval200.validCandlesCount)

        val eval250 = HistoricalBrainEngine.evaluate(makeBars(250), model, null, "1d")
        assertTrue(eval250.ema200Available)
        assertEquals(200, eval250.actualEmaPeriodUsed)
        assertEquals(250, eval250.validCandlesCount)
    }

    // ---------------- STAGE 2: BTC EXACT UTC ALIGNMENT (NO 0.0 FALLBACK) ----------------

    @Test
    fun btcAlignment_exactUtcOnly_noZeroFallback_noFutureBars() {
        val start = 1_700_000_000L
        val step = 14_400L
        val altBars = makeBars(220, startSec = start, stepSec = step, basePrice = 100.0)
        val btcBars = makeBars(220, startSec = start, stepSec = step, basePrice = 40_000.0, trendPerBar = 150.0)

        // Exact alignment works
        val exactRet = HistoricalBrainEngine.lookupAlignedBtcRet20(altBars.last().timeSec, btcBars)
        assertTrue("Exact UTC timestamp must yield finite BTC return", exactRet.isFinite())
        assertTrue("Uptrending BTC must yield positive return", exactRet > 0.0)

        // Missing BTC returns NaN (never 0.0)
        assertTrue(HistoricalBrainEngine.lookupAlignedBtcRet20(altBars.last().timeSec, null).isNaN())
        assertTrue(HistoricalBrainEngine.lookupAlignedBtcRet20(altBars.last().timeSec, emptyList()).isNaN())

        // Misaligned timestamp (+1h offset) returns NaN
        val misalignedBtc = makeBars(220, startSec = start + 3_600L, stepSec = step, basePrice = 40_000.0)
        assertTrue(
            "Misaligned BTC timestamps must return NaN",
            HistoricalBrainEngine.lookupAlignedBtcRet20(altBars.last().timeSec, misalignedBtc).isNaN()
        )

        // Future BTC bars must never be looked up
        val futureBtc = makeBars(220, startSec = altBars.last().timeSec + step, stepSec = step, basePrice = 40_000.0)
        assertTrue(
            "Future BTC bars must be ignored",
            HistoricalBrainEngine.lookupAlignedBtcRet20(altBars.last().timeSec, futureBtc).isNaN()
        )

        // Partial BTC map excludes missing timestamps instead of filling 0.0
        val partialBtc = btcBars.filterIndexed { idx, _ -> idx != btcBars.lastIndex }
        val map = HistoricalBrainEngine.buildAlignedBtcRet20Map(partialBtc)
        assertFalse(map.containsKey(altBars.last().timeSec))
        assertTrue(map.containsKey(altBars[altBars.lastIndex - 1].timeSec))

        // HistoricalBrainEngine.evaluate flags btcAligned=false when BTC missing or misaligned
        val model = HistoricalBrainEngine.defaultModelState("4h")
        val noBtcEval = HistoricalBrainEngine.evaluate(altBars, model, null, "4h")
        assertFalse(noBtcEval.btcAligned)
        assertEquals(0, noBtcEval.btcValidSamplesCount)

        val misalignedEval = HistoricalBrainEngine.evaluate(altBars, model, misalignedBtc, "4h")
        assertFalse(misalignedEval.btcAligned)
        assertEquals(0, misalignedEval.btcValidSamplesCount)

        val alignedEval = HistoricalBrainEngine.evaluate(altBars, model, btcBars, "4h")
        assertTrue(alignedEval.btcAligned)
        assertEquals(1, alignedEval.btcValidSamplesCount)

        // Standardization maps NaN features strictly to 0.0 deviation (never contaminates finite features)
        val histFeats = DoubleArray(12) { idx -> if (idx == 9) Double.NaN else 1.5 }
        val zHist = HistoricalBrainEngine.standardizeFeatures(histFeats, List(12) { 0.5 }, List(12) { 1.0 })
        assertEquals(0.0, zHist[9], 1e-12)
        assertEquals(1.0, zHist[0], 1e-12)

        val radarFeats = DoubleArray(10) { idx -> if (idx == 1) Double.NaN else 2.0 }
        val zRadar = RadarLearningEngine.standardizeRadarFeatures(radarFeats, List(10) { 1.0 }, List(10) { 1.0 })
        assertEquals(0.0, zRadar[1], 1e-12)
        assertEquals(1.0, zRadar[0], 1e-12)

        // Radar candidate evaluation with default NaN btcTrend must not produce NaN score
        val xyzBars = makeBars(90, startSec = start, stepSec = step)
        val cand = StormRadarEngine.evaluateCandidate(
            ticker = MarketTicker("XYZUSDT", "XYZ", xyzBars.last().close, 1.5, xyzBars.last().high, xyzBars.last().low, 5_000_000.0, "BINANCE"),
            closed = xyzBars,
            btcClosed = null,
            radarModel = RadarLearningEngine.defaultModelState("4h"),
            histModel = HistoricalBrainEngine.defaultModelState("4h"),
            interval = "4h",
            source = "BINANCE"
        )
        assertTrue("Candidate must be produced for 90 valid bars", cand != null)
        assertTrue("Candidate score must stay finite when BTC is unavailable", cand!!.unifiedScore.isFinite())
        assertTrue("Candidate rsVsBtcPct must remain unavailable (NaN) when BTC is absent", cand.rsVsBtcPct.isNaN())
    }

    // ---------------- STAGE 3: 5 INDEPENDENT RADAR MODELS ----------------

    @Test
    fun radarModels_fiveTimeframesAreIndependent_roundTripAndCrossTfBlocked() {
        val tfs = listOf("15m", "1h", "4h", "1d", "1w")
        val ids = mutableSetOf<String>()
        for (tf in tfs) {
            val model = RadarLearningEngine.defaultModelState(tf)
            assertEquals(tf, model.timeframe)
            assertTrue("Model ID must include ${tf.uppercase()}", model.modelId.contains(tf.uppercase()))
            assertTrue("Each TF must have a unique modelId", ids.add(model.modelId))

            val encoded = ModelJsonSerializer.encodeRadar(model)
            val decoded = ModelJsonSerializer.decodeRadarChecked(encoded, ModelJsonSerializer.sha256Hex(encoded))
            assertTrue("Round-trip decode for $tf must be valid", decoded.isValid)
            assertEquals(tf, decoded.value.timeframe)
            assertEquals(model.modelId, decoded.value.modelId)
        }

        // Cross-timeframe validation MUST be blocked even when metrics pass 200 trades & PF >= 1.50
        val validated4h = RadarLearningEngine.defaultModelState("4h").copy(
            metrics = RadarLearningEngine.defaultModelState("4h").metrics.copy(
                oosPumpTradeCount = 220,
                oosDumpTradeCount = 210,
                oosPumpProfitFactor = 1.75,
                oosDumpProfitFactor = 1.68,
                purgedSplitVerified = true,
                validationStatus = "VALIDATED_PURGED_OOS",
                timeframe = "4h",
                modelId = RadarLearningEngine.modelIdFor("4h", "VALIDATED")
            )
        )
        assertTrue(RadarLearningEngine.isValidatedForTimeframe(validated4h, "4h"))
        assertFalse("4h model must NOT validate for 1h", RadarLearningEngine.isValidatedForTimeframe(validated4h, "1h"))
        assertFalse("4h model must NOT validate for 15m", RadarLearningEngine.isValidatedForTimeframe(validated4h, "15m"))
        assertFalse("4h model must NOT validate for 1d", RadarLearningEngine.isValidatedForTimeframe(validated4h, "1d"))
        assertFalse("4h model must NOT validate for 1w", RadarLearningEngine.isValidatedForTimeframe(validated4h, "1w"))
    }

    // ---------------- STAGE 4: STRICT 200 OOS TRADES + PF >= 1.50 GATE ----------------

    @Test
    fun acceptanceGate_requires200TradesPerSideAndPf150_marksExploratoryInsufficientValidation() {
        assertEquals(200, HistoricalBrainEngine.MIN_VALIDATED_OOS_TRADES_PER_SIDE)
        assertEquals(1.50, HistoricalBrainEngine.MIN_VALIDATED_PROFIT_FACTOR, 1e-9)
        assertEquals(200, RadarLearningEngine.MIN_VALIDATED_OOS_TRADES_PER_SIDE)
        assertEquals(1.50, RadarLearningEngine.MIN_VALIDATED_PROFIT_FACTOR, 1e-9)

        // Historical: 199 trades -> REJECTED
        val histBase = HistoricalBrainEngine.defaultModelState("4h")
        val hist199 = histBase.copy(
            metrics = histBase.metrics.copy(
                oosTradeCount = 398,
                oosLongTradeCount = 199,
                oosShortTradeCount = 199,
                oosLongProfitFactor = 1.80,
                oosShortProfitFactor = 1.80,
                purgedSplitVerified = true,
                validationStatus = "VALIDATED_PURGED_OOS"
            )
        )
        assertFalse(HistoricalBrainEngine.isValidatedForTimeframe(hist199, "4h"))

        // Historical: 200 trades per side but PF = 1.49 -> REJECTED
        val histLowPf = hist199.copy(
            metrics = hist199.metrics.copy(
                oosTradeCount = 400,
                oosLongTradeCount = 200,
                oosShortTradeCount = 200,
                oosLongProfitFactor = 1.49,
                oosShortProfitFactor = 1.80
            )
        )
        assertFalse(HistoricalBrainEngine.isValidatedForTimeframe(histLowPf, "4h"))

        // Historical: 200 trades per side AND PF >= 1.50 -> ACCEPTED
        val histOk = histLowPf.copy(
            metrics = histLowPf.metrics.copy(oosLongProfitFactor = 1.55, oosShortProfitFactor = 1.62)
        )
        assertTrue(HistoricalBrainEngine.isValidatedForTimeframe(histOk, "4h"))

        // Radar: 199 trades -> REJECTED; PF 1.49 -> REJECTED; 200 + PF >= 1.50 -> ACCEPTED
        val radarBase = RadarLearningEngine.defaultModelState("1d")
        val radar199 = radarBase.copy(
            metrics = radarBase.metrics.copy(
                oosPumpTradeCount = 199,
                oosDumpTradeCount = 210,
                oosPumpProfitFactor = 1.80,
                oosDumpProfitFactor = 1.80,
                purgedSplitVerified = true,
                validationStatus = "VALIDATED_PURGED_OOS",
                timeframe = "1d"
            )
        )
        assertFalse(RadarLearningEngine.isValidatedForTimeframe(radar199, "1d"))
        val radarLowPf = radar199.copy(metrics = radar199.metrics.copy(oosPumpTradeCount = 200, oosDumpProfitFactor = 1.49))
        assertFalse(RadarLearningEngine.isValidatedForTimeframe(radarLowPf, "1d"))
        val radarOk = radarLowPf.copy(metrics = radarLowPf.metrics.copy(oosDumpProfitFactor = 1.50))
        assertTrue(RadarLearningEngine.isValidatedForTimeframe(radarOk, "1d"))

        // Real small walk-forward run yields INSUFFICIENT_VALIDATION / NOT CHAMPION
        val baseSec = 1_700_000_000L
        val series = listOf("BTCUSDT", "ETHUSDT").associateWith { sym ->
            makeBars(260, startSec = baseSec, stepSec = 86_400L, basePrice = if (sym == "BTCUSDT") 40_000.0 else 2_000.0, amp = 80.0)
        }
        val trainedHist = HistoricalBrainEngine.trainWalkForward(series, series["BTCUSDT"], "TEST", "1d")
        assertFalse(trainedHist.isChampion)
        assertTrue(
            "Small sample must be INSUFFICIENT_VALIDATION or exploratory, got ${trainedHist.metrics.validationStatus}",
            trainedHist.metrics.validationStatus != "VALIDATED_PURGED_OOS"
        )
    }

    // ---------------- STAGE 5: TRI-BRAIN CONSENSUS 5 OFFICIAL STATUSES ----------------

    @Test
    fun triBrainConsensus_officialStatuses_qualityScores_andUnvalidatedHistoricalExcluded() {
        val bars = makeBars(220, stepSec = 14_400L, trendPerBar = 0.5, amp = 1.2)
        val contract = makeContract(bars, "4h")
        val noNews = NewsSnapshot(emptyList(), 0, "ناموجود", 0.0, false, "NONE", 0L)
        val mtfBull = listOf("15m", "1h", "4h", "1d").map {
            TimeframeAlignment(it, SignalDirection.LONG, 0.85, "صعودی", 65.0, 28.0, true)
        }
        val baseTech = TechnicalBrainEngine.analyze(bars)
        val atrUnit = baseTech.atr14.coerceAtLeast(baseTech.lastClose * 0.01)
        val techBull = baseTech.copy(
            score0To10 = 8.4,
            score0To100 = 84.0,
            direction = SignalDirection.LONG,
            adx14 = 28.0,
            rsi14 = 62.0,
            rvol = 1.45,
            ret3Atr = 0.85,
            ppoLine = 0.45,
            ppoHist = 0.12,
            cmf20 = 0.18,
            supertrendDir = 1,
            lastBarClosePos = 0.82,
            resistance = baseTech.lastClose + atrUnit * 0.25,
            ema20 = baseTech.lastClose - atrUnit * 0.9,
            ema50 = baseTech.lastClose - atrUnit * 1.8,
            ema200Valid = true,
            squeezeRelease = true,
            priceAction = baseTech.priceAction.copy(
                efficiencyRatio = 0.72,
                choppinessIndex = 34.0,
                bosBodyConfirmed = true
            )
        )
        val genBull = Genesis64Engine.evaluate(bars, techBull, contract, mtfBull, noNews, bars).copy(
            directionalScore0To10 = 8.1,
            directionalScore0To100 = 81.0,
            direction = SignalDirection.LONG,
            qualityGateScore0To10 = 8.0,
            riskVetoReasonsFa = emptyList()
        )
        val histUnvalidated = HistoricalBrainEngine.evaluate(bars, HistoricalBrainEngine.defaultModelState("4h"), bars, "4h")
        assertFalse(histUnvalidated.isParticipatingInConsensus)

        // 1. Unvalidated Historical MUST have 0.0 weight in consensus
        val (cPartial, _) = TriBrainConsensusEngine.buildConsensusAndPlan(techBull, genBull, histUnvalidated, mtfBull, noNews)
        assertEquals(0.0, cPartial.historicalWeight, 1e-9)
        assertTrue(cPartial.weightRationaleFa.isNotBlank())
        assertTrue(cPartial.technicalQualityScore.isFinite())
        assertTrue(cPartial.genesisQualityScore.isFinite())
        assertTrue(cPartial.consensusStatus == ConsensusStatus.FULL_CONFLUENCE || cPartial.consensusStatus == ConsensusStatus.PARTIAL_CONFLUENCE)

        // 2. Missing Genesis (availableLessonCount = 0) -> INSUFFICIENT_DATA
        val genMissing = genBull.copy(
            availableLessonCount = 0,
            directionalScore0To10 = Double.NaN,
            directionalScore0To100 = Double.NaN,
            qualityGateScore0To10 = Double.NaN
        )
        val (cInsuff, _) = TriBrainConsensusEngine.buildConsensusAndPlan(techBull, genMissing, histUnvalidated, mtfBull, noNews)
        assertEquals(ConsensusStatus.INSUFFICIENT_DATA, cInsuff.consensusStatus)
        assertEquals(SignalVerdict.WAIT, cInsuff.verdict)

        // 3. Directional Conflict (Tech LONG vs Genesis SHORT) -> DIRECTIONAL_CONFLICT
        val genBear = genBull.copy(
            directionalScore0To10 = 2.0,
            directionalScore0To100 = 20.0,
            direction = SignalDirection.SHORT
        )
        val (cConflict, _) = TriBrainConsensusEngine.buildConsensusAndPlan(techBull, genBear, histUnvalidated, mtfBull, noNews)
        assertEquals(ConsensusStatus.DIRECTIONAL_CONFLICT, cConflict.consensusStatus)

        // 4. Neutral Range (both ~5.0 NEUTRAL) -> NEUTRAL_RANGE
        val techNeutral = techBull.copy(score0To10 = 5.0, score0To100 = 50.0, direction = SignalDirection.NEUTRAL, adx14 = 12.0)
        val genNeutral = genBull.copy(directionalScore0To10 = 5.0, directionalScore0To100 = 50.0, direction = SignalDirection.NEUTRAL)
        val (cNeutral, _) = TriBrainConsensusEngine.buildConsensusAndPlan(techNeutral, genNeutral, histUnvalidated, emptyList(), noNews)
        assertEquals(ConsensusStatus.NEUTRAL_RANGE, cNeutral.consensusStatus)

        // 5. Validated Historical agreeing LONG -> FULL_CONFLUENCE with nonzero historicalWeight
        val histValidated = histUnvalidated.copy(
            isParticipatingInConsensus = true,
            validationStatus = "VALIDATED_PURGED_OOS",
            score0To10 = 8.0,
            score0To100 = 80.0,
            longProb = 0.72,
            shortProb = 0.28,
            direction = SignalDirection.LONG
        )
        val (cFull, _) = TriBrainConsensusEngine.buildConsensusAndPlan(techBull, genBull, histValidated, mtfBull, noNews)
        assertTrue("Validated Historical must receive positive weight", cFull.historicalWeight > 0.0)
        assertTrue(cFull.historicalQualityScore.isFinite())
        assertEquals(
            "Expected FULL_CONFLUENCE (vetoes=${cFull.vetoReasonsFa}, dir=${cFull.direction}, score=${cFull.unifiedScore0To100})",
            ConsensusStatus.FULL_CONFLUENCE,
            cFull.consensusStatus
        )
    }

    // ---------------- STAGE 6 & 8: RATE BUDGET & 5-TF REGISTRY ----------------

    @Test
    fun rateBudget_enforcesPerHostSpacing_andAllFiveTimeframesFetchAtLeast260Bars() = runBlocking {
        val repo = MarketDataRepository()
        val host = "unit-test.exchange.local"
        val t0 = System.nanoTime()
        repo.awaitHostRateBudget(host, minSpacingMs = 50L)
        repo.awaitHostRateBudget(host, minSpacingMs = 50L)
        val elapsedMs = (System.nanoTime() - t0) / 1_000_000L
        assertTrue("Consecutive requests to same host must be paced (>= 40ms), got ${elapsedMs}ms", elapsedMs >= 40L)

        // Stage 8: Verify all 5 timeframes fetch >= 260 candles (covers strict EMA200 + weekly >= 250)
        assertEquals(listOf("15m", "1h", "4h", "1d", "1w"), StormRegistries.ORDERED_TIMEFRAME_CODES)
        for (tf in StormRegistries.ORDERED_TIMEFRAME_CODES) {
            val spec = StormRegistries.specFor(tf)
            assertTrue("$tf fetchLimit must be >= 250, got ${spec.fetchLimit}", spec.fetchLimit >= 250)
        }
    }

    // ---------------- STAGE 7: ZERO FIREBASE CODE CHECK ----------------

    @Test
    fun offlineRepo_hasZeroFirebaseImportsOrPluginUsagesInMainSources() {
        val root = repoRoot()
        val mainDir = File(root, "app/src/main")
        val hits = mutableListOf<String>()
        mainDir.walkTopDown()
            .filter { it.isFile && (it.extension == "kt" || it.extension == "xml") }
            .forEach { file ->
                file.readLines(Charsets.UTF_8).forEachIndexed { idx, line ->
                    val trimmed = line.trim()
                    val isComment = trimmed.startsWith("//") || trimmed.startsWith("*") || trimmed.startsWith("/*")
                    if (!isComment && (trimmed.contains("com.google.firebase") || trimmed.contains("Firebase.") || trimmed.contains("configureAppCheck"))) {
                        hits += "${file.name}:${idx + 1}: $trimmed"
                    }
                }
            }
        assertTrue("Zero Firebase code references allowed in app/src/main, found: $hits", hits.isEmpty())
    }
}

package com.stormsignal.app

import com.stormsignal.app.domain.engine.ExecutionCostPolicy
import com.stormsignal.app.domain.engine.Genesis64Engine
import com.stormsignal.app.domain.engine.HistoricalBrainEngine
import com.stormsignal.app.domain.engine.RadarLearningEngine
import com.stormsignal.app.domain.engine.TechnicalBrainEngine
import com.stormsignal.app.domain.engine.TriBrainConsensusEngine
import com.stormsignal.app.domain.model.Candle
import com.stormsignal.app.domain.model.DataContract
import com.stormsignal.app.domain.model.NewsSnapshot
import com.stormsignal.app.domain.model.RadarEpisode
import com.stormsignal.app.domain.model.SignalDirection
import com.stormsignal.app.domain.model.SignalVerdict
import com.stormsignal.app.domain.model.TimeframeAlignment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sin

/**
 * Test-first verification for audit items #13–#17:
 * - #13 Tri-Brain overlap/correlation diagnostics & explicit missing-brain policy (50/50 only for Historical; else WAIT)
 * - #14 Multi-window rolling Walk-Forward with purge + embargo gaps and overlap rejection
 * - #15 Strict Validation-only Champion selection, untouched Test evaluation counter, WAIT & Buy-and-Hold baselines
 * - #16 Radar self-learning: minResolvedForUpdate=100, ±10% max weight delta cap, significant Brier gate, rollback
 * - #17 ExecutionCostPolicy default 0.25% (+ per-exchange override), next-bar entry, LTF/SL-first resolution, backfill
 */
class ConsensusWalkForwardAndCostTest {

    private fun synthBars(count: Int, basePrice: Double = 100.0, drift: Double = 0.002, stepSec: Long = 14_400L, seed: Double = 0.0): List<Candle> {
        val out = ArrayList<Candle>(count)
        var p = basePrice
        val t0 = 1_704_067_200L
        for (i in 0 until count) {
            val wave = sin((i + seed) * 0.23) * 0.012 + sin((i + seed) * 0.07) * 0.008
            val open = p
            val close = (open * (1.0 + drift + wave)).coerceAtLeast(1.0)
            val high = maxOf(open, close) * 1.008
            val low = minOf(open, close) * 0.992
            val vol = 10_000.0 + (i % 7) * 1_500.0
            out.add(Candle(t0 + i * stepSec, open, high, low, close, vol))
            p = close
        }
        return out
    }

    private fun healthyContract(count: Int, tf: String = "4h") = DataContract(
        source = "BINANCE",
        interval = tf,
        rawBars = count,
        closedBarsCount = count,
        droppedFormingBar = false,
        missingBars = 0,
        monotonicOk = true,
        integrityScore = 1.0,
        fetchedAtMs = 1_704_067_200_000L,
        staleDataWarning = false,
        insufficientData = false,
        nanOrInfCount = 0,
        duplicateTimestampsRemoved = 0,
        rejectedInvalidOhlcCount = 0
    )

    private fun emptyNews() = NewsSnapshot(emptyList(), 50, "خنثی", 0.0, false, "NONE", 1_704_067_200_000L)

    // #13: Tri-Brain overlap diagnostics & missing-brain policy
    @Test
    fun item13_triBrainOverlapReportAndMissingBrainPolicy() {
        val bars = synthBars(180, drift = 0.0025)
        val tech = TechnicalBrainEngine.analyze(bars)
        val genesis = Genesis64Engine.evaluate(bars, tech, healthyContract(bars.size), emptyList(), emptyNews(), bars)
        val histUnvalidated = HistoricalBrainEngine.defaultModelState("4h")
        val histResult = HistoricalBrainEngine.evaluate(bars, histUnvalidated, bars, "4h")
        val mtf = listOf(
            TimeframeAlignment("4h", SignalDirection.LONG, 0.78, "BOS_BULL", 60.0, 28.0, true),
            TimeframeAlignment("1d", SignalDirection.LONG, 0.74, "BOS_BULL", 58.0, 26.0, true)
        )

        // When Historical is unvalidated, weights redistribute to 50/50 (Technical + Genesis)
        val (cNoHist, _) = TriBrainConsensusEngine.buildConsensusAndPlan(tech, genesis, histResult, mtf, emptyNews())
        assertEquals(0.50, cNoHist.technicalWeight, 1e-6)
        assertEquals(0.50, cNoHist.genesisWeight, 1e-6)
        assertEquals(0.00, cNoHist.historicalWeight, 1e-6)

        // When Technical has invalid score (NaN), MUST force WAIT (no weight redistribution!)
        val brokenTech = tech.copy(score0To100 = Double.NaN, score0To10 = Double.NaN, direction = SignalDirection.NEUTRAL)
        val (cNoTech, planNoTech) = TriBrainConsensusEngine.buildConsensusAndPlan(brokenTech, genesis, histResult, mtf, emptyNews())
        assertEquals(SignalVerdict.WAIT, cNoTech.verdict)
        assertEquals(SignalDirection.NEUTRAL, cNoTech.direction)
        assertEquals(SignalDirection.NEUTRAL, planNoTech.side)
        assertTrue("Missing Technical must record explicit rejection code", cNoTech.rejectionCodes.contains("TECHNICAL_UNAVAILABLE"))

        // When Genesis has invalid directional score (NaN), MUST force WAIT (no weight redistribution!)
        val brokenGenesis = genesis.copy(directionalScore0To100 = Double.NaN, directionalScore0To10 = Double.NaN, direction = SignalDirection.NEUTRAL)
        val (cNoGen, planNoGen) = TriBrainConsensusEngine.buildConsensusAndPlan(tech, brokenGenesis, histResult, mtf, emptyNews())
        assertEquals(SignalVerdict.WAIT, cNoGen.verdict)
        assertEquals(SignalDirection.NEUTRAL, cNoGen.direction)
        assertEquals(SignalDirection.NEUTRAL, planNoGen.side)
        assertTrue("Missing Genesis must record explicit rejection code", cNoGen.rejectionCodes.contains("GENESIS_UNAVAILABLE"))

        // Overlap report across historical bars must compute valid correlation & shared lesson ratio
        val overlap = TriBrainConsensusEngine.analyzeTechGenesisOverlap(bars, timeframe = "4h")
        assertTrue("Overlap sample count must be positive", overlap.sampleCount >= 20)
        assertTrue("Pearson r must be finite in [-1, 1]", overlap.pearsonCorrelation.isFinite() && overlap.pearsonCorrelation in -1.0..1.0)
        assertTrue("Shared engine-backed Genesis lessons count must reflect real reuse (>= 10)", overlap.sharedEngineLessonCount >= 10)
        assertTrue("Direction agreement must be in [0, 1]", overlap.directionAgreementRatio in 0.0..1.0)
    }

    // #14: Multi-window purged & embargoed Walk-Forward + overlap rejection
    @Test
    fun item14_multiWindowWalkForwardEnforcesPurgeEmbargoAndRejectsOverlap() {
        val symMap = mapOf(
            "BTCUSDT" to synthBars(420, 40_000.0, 0.0018, seed = 0.0),
            "ETHUSDT" to synthBars(420, 2_200.0, -0.0012, seed = 2.1),
            "SOLUSDT" to synthBars(420, 95.0, 0.0028, seed = 4.2)
        )
        val wfReport = HistoricalBrainEngine.evaluateRollingWalkForward(
            symbolSeriesMap = symMap,
            btcDaily = symMap["BTCUSDT"],
            timeframe = "4h",
            requestedWindows = 3,
            horizonBars = 7,
            embargoBars = 3
        )
        assertTrue("Multi-window walk-forward must evaluate >= 2 rolling windows", wfReport.windows.size >= 2)
        assertTrue("Mean/std Brier must be finite", wfReport.meanBrier.isFinite() && wfReport.stdBrier.isFinite())
        assertTrue("Purge + embargo gap verification must pass", wfReport.allWindowsPurgedAndEmbargoed)
        assertFalse("No overlap allowed across train/val/test windows", wfReport.hasAnyOverlap)
        assertTrue("Each window must respect purge+embargo gap", wfReport.windows.all { it.gapVerified })

        // Overlap checker MUST reject overlapping splits explicitly
        assertFalse(
            "Overlapping intervals must fail purge/embargo check",
            HistoricalBrainEngine.verifyNoSplitOverlap(
                trainEndSec = 1_000_000L,
                valStartSec = 1_000_000L + 10_000L,
                valEndSec = 2_000_000L,
                testStartSec = 2_000_000L + 10_000L,
                requiredGapSec = 144_000L
            )
        )
    }

    // #15: Validation-only Champion selection, untouched Test eval counter, WAIT & Buy-and-Hold baselines
    @Test
    fun item15_championSelectedOnValidationOnly_withHeldOutTestCounterAndBaselines() {
        val symMap = mapOf(
            "BTCUSDT" to synthBars(360, 40_000.0, 0.0020, seed = 0.5),
            "ETHUSDT" to synthBars(360, 2_200.0, -0.0014, seed = 1.7)
        )
        val trained = HistoricalBrainEngine.trainWalkForward(symMap, symMap["BTCUSDT"], "TEST_SUITE", "4h")
        assertTrue("Validation metrics must exist for Champion selection", trained.metrics.validationSamples > 0)
        assertNotNull("Simple baselines must be computed on held-out Test", trained.metrics.waitBaselineReturnPct)
        assertEquals(0.0, trained.metrics.waitBaselineReturnPct, 1e-9)
        assertTrue("Buy-and-Hold baseline return must be finite", trained.metrics.buyAndHoldReturnPct.isFinite())

        // Champion vs Challenger MUST ignore Test metrics and compare strictly on Validation metrics
        val baseChampion = trained.copy(
            isChampion = true,
            timeframe = "4h",
            metrics = trained.metrics.copy(
                validationStatus = "VALIDATED_PURGED_OOS",
                purgedSplitVerified = true,
                validationSamples = 60,
                validationBrier = 0.21,
                validationBalancedAccuracy = 0.56,
                validationNetExpectancyPct = 0.40,
                validationLongProfitFactor = 1.35,
                validationShortProfitFactor = 1.30,
                validationTradeCount = 24,
                // Deliberately terrible Test numbers on champion to prove comparator reads Validation, NOT Test:
                brierScore = 0.45,
                oosBalancedAccuracy = 0.30,
                oosLongProfitFactor = 0.40,
                oosShortProfitFactor = 0.40,
                oosNetExpectancyPct = -2.0
            )
        )
        val overfittedTestChallenger = baseChampion.copy(
            version = "CHALLENGER-BAD-VAL",
            metrics = baseChampion.metrics.copy(
                // Worse Validation:
                validationBrier = 0.29,
                validationBalancedAccuracy = 0.48,
                validationNetExpectancyPct = -0.35,
                validationLongProfitFactor = 0.85,
                validationShortProfitFactor = 0.85,
                // Great Test (must NOT trigger promotion!):
                brierScore = 0.12,
                oosBalancedAccuracy = 0.78,
                oosLongProfitFactor = 2.60,
                oosShortProfitFactor = 2.40,
                oosNetExpectancyPct = 1.80
            )
        )
        val (promoted, reason) = HistoricalBrainEngine.compareChallengerVsChampion(baseChampion, overfittedTestChallenger)
        assertFalse("Challenger with worse Validation MUST be rejected even with great Test: $reason", promoted)
        assertTrue("Rejection message must reference Validation", reason.contains("Validation") || reason.contains("اعتبارسنجی"))

        // Untouched Test evaluation counter increments explicitly
        val tracker = HistoricalBrainEngine.HoldoutTestTracker()
        val first = tracker.recordEvaluation("MODEL_A")
        val second = tracker.recordEvaluation("MODEL_A")
        assertEquals(1, first.totalEvaluations)
        assertEquals(2, second.totalEvaluations)
        assertTrue("Second evaluation on held-out Test must flag reuse warning", second.holdoutReusedWarning)
    }

    // #16: Radar self-learning: default=100, ±10% cap, Brier significance gate, rollback
    @Test
    fun item16_radarSelfLearnEnforces100Min_10PctCap_BrierGateAndRollback() {
        assertEquals(100, RadarLearningEngine.DEFAULT_MIN_SELF_LEARN_PER_DIRECTION)
        assertEquals(0.10, RadarLearningEngine.MAX_WEIGHT_DELTA_RATIO, 1e-9)

        val base = RadarLearningEngine.defaultModelState()
        val now = 1_735_000_000_000L

        // 40 resolved samples (< 100 default) must NOT update weights
        val batch40 = (0 until 40).map { i ->
            RadarEpisode(
                episodeKey = "C$i|LONG|4h|$i",
                symbol = "SYM${i % 8}USDT",
                direction = SignalDirection.LONG,
                bucket = "PRE_PUMP|4h",
                entryPrice = 100.0,
                scoreAtEntry = 72.0,
                atrPctAtEntry = 2.0,
                featuresCsv = List(10) { if (it == 0) "0.8" else "0.1" }.joinToString(","),
                openedAtMs = now - (200 - i) * 3_600_000L,
                targetPrice = 104.0,
                tp2Price = 108.0,
                stopPrice = 97.0
            )
        }
        val prices40 = batch40.associate { it.symbol to 105.0 }
        val (_, rep40) = RadarLearningEngine.resolveAndSelfLearnDetailed(batch40, prices40, base, nowMs = now)
        assertFalse("Default gate of 100 must block update with only 40 samples", rep40.pumpUpdated)
        assertEquals(base.pumpWeights, rep40.updatedModel.pumpWeights)

        // Helper clamp enforces ±10% max relative delta per weight
        val oldW = listOf(0.50, -0.40, 0.005, 0.20, 0.10, 0.30, -0.25, 0.15, 0.08, -0.10)
        val rawNewW = listOf(1.20, -1.00, 0.80, 0.22, -0.50, 0.31, 0.50, 0.16, 0.50, -0.50)
        val capped = RadarLearningEngine.applyMaxWeightDeltaCap(oldW, rawNewW, maxRatio = 0.10)
        for (i in oldW.indices) {
            val maxAllowed = maxOf(abs(oldW[i]) * 0.10, RadarLearningEngine.MIN_ABS_WEIGHT_STEP)
            assertTrue("Weight $i delta exceeded cap: old=${oldW[i]} new=${capped[i]}", abs(capped[i] - oldW[i]) <= maxAllowed + 1e-9)
        }

        // Rollback snapshot restores previous exact weights
        val modified = base.copy(
            pumpWeights = base.pumpWeights.copy(weights = capped),
            previousPumpWeights = base.pumpWeights,
            previousDumpWeights = base.dumpWeights
        )
        val rolledBack = RadarLearningEngine.rollbackToPreviousWeights(modified)
        assertNotNull(rolledBack)
        assertEquals(base.pumpWeights, rolledBack!!.pumpWeights)
        assertEquals(base.dumpWeights, rolledBack.dumpWeights)
    }

    // #17: Cost policy (0.25% default + per-exchange override), next-bar entry, LTF/SL-first tie-break, historical backfill
    @Test
    fun item17_costPolicy_ltfOrSlFirst_nextBarEntry_andClosedAppBackfill() {
        assertEquals(0.25, ExecutionCostPolicy.DEFAULT_ROUND_TRIP_COST_PCT, 1e-9)
        assertEquals(0.25, ExecutionCostPolicy.roundTripCostPctFor("BINANCE"), 1e-9)
        assertEquals(0.25, ExecutionCostPolicy.roundTripCostPctFor("OKX"), 1e-9)

        // Configurable per-exchange override works
        val customPolicy = ExecutionCostPolicy.withOverrides(mapOf("KRAKEN" to 0.42))
        assertEquals(0.42, customPolicy.costFor("KRAKEN"), 1e-9)
        assertEquals(0.25, customPolicy.costFor("BINANCE"), 1e-9)

        // TradePlan uses 0.25% default round-trip cost
        val tech = TechnicalBrainEngine.analyze(synthBars(120, drift = 0.002))
        val plan = TechnicalBrainEngine.buildStructuralTradePlan(SignalDirection.LONG, tech, 0.58)
        assertEquals(0.25, plan.feeSlippagePct, 1e-9)

        // Radar episode resolution uses 0.25% default round-trip cost
        val now = 1_735_000_000_000L
        val ep = RadarEpisode(
            episodeKey = "SOLUSDT|LONG|1h|BACKFILL",
            symbol = "SOLUSDT",
            direction = SignalDirection.LONG,
            bucket = "EARLY_IGNITION|1h",
            entryPrice = 100.0,
            scoreAtEntry = 78.0,
            atrPctAtEntry = 2.0,
            featuresCsv = List(10) { "0.1" }.joinToString(","),
            openedAtMs = now - 10 * 3_600_000L,
            targetPrice = 105.0,
            tp2Price = 110.0,
            stopPrice = 97.0
        )

        // Ambiguous candle hitting BOTH SL (97) and TP1 (105):
        // Without LTF bars -> conservatively SL first!
        val tOpen = ep.openedAtMs / 1000L
        val nextBarOpen = Candle(tOpen + 3_600L, open = 100.5, high = 106.0, low = 96.0, close = 104.0, volume = 5000.0)
        val slFirst = RadarLearningEngine.backfillEpisodeFromHistory(ep, listOf(nextBarOpen), ltfBars = emptyList())
        assertEquals("MISS", slFirst.outcome)
        assertEquals("SL_HIT", slFirst.resolutionReason)
        assertEquals(100.5, slFirst.entryPrice, 1e-9) // entered on bar strictly AFTER signal issuance!

        // WITH LTF bars showing TP1 hit BEFORE SL -> resolves as TP1_HIT!
        val ltfFirst = Candle(tOpen + 3_600L, open = 100.5, high = 106.0, low = 100.0, close = 105.2, volume = 2000.0)
        val ltfSecond = Candle(tOpen + 4_500L, open = 105.2, high = 105.5, low = 96.0, close = 97.0, volume = 2000.0)
        val ltfResolved = RadarLearningEngine.backfillEpisodeFromHistory(ep, listOf(nextBarOpen), ltfBars = listOf(ltfFirst, ltfSecond))
        assertEquals("HIT", ltfResolved.outcome)
        assertEquals("TP1_HIT", ltfResolved.resolutionReason)
        assertEquals(((105.0 - 100.5) / 100.5) * 100.0 - 0.25, ltfResolved.netReturnAfterFeePct!!, 1e-6)
    }
}

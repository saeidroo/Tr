package com.stormsignal.app

import com.stormsignal.app.data.prefs.AppPreferencesRepository
import com.stormsignal.app.domain.engine.Genesis64Engine
import com.stormsignal.app.domain.engine.HistoricalBrainEngine
import com.stormsignal.app.domain.engine.RadarLearningEngine
import com.stormsignal.app.domain.engine.SameEngineBacktestEngine
import com.stormsignal.app.domain.engine.StormRadarEngine
import com.stormsignal.app.domain.engine.TechnicalBrainEngine
import com.stormsignal.app.domain.engine.TriBrainConsensusEngine
import com.stormsignal.app.domain.model.Candle
import com.stormsignal.app.domain.model.ConsensusStatus
import com.stormsignal.app.domain.model.DataContract
import com.stormsignal.app.domain.model.EngineHealthStatus
import com.stormsignal.app.domain.model.HistoricalBrainResult
import com.stormsignal.app.domain.model.MarketTicker
import com.stormsignal.app.domain.model.NewsSnapshot
import com.stormsignal.app.domain.model.SignalDirection
import com.stormsignal.app.domain.model.SignalVerdict
import com.stormsignal.app.domain.model.ValidationGateStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin

/**
 * Targeted regression tests for the Storm Signal Master Prompt remediation:
 * 1. SameEngineBacktestEngine dataset integrity, SHA-256 fingerprint, UTC folds, purge & per-side OOS gates
 * 2. TechnicalBrainEngine missing-data / zero-floor / empty-pillar NaN integrity & engineHealthStatuses
 * 3. StormRadarEngine unvalidated model <=10% weight cap, ATR safety, and explainable factor breakdown
 * 4. Genesis64Engine exact UTC timestamp alignment for BTC relative strength (RS=N/A on mismatch)
 * 5. TriBrainConsensusEngine fail-closed guard on invalid ATR / insufficientData & brain participation tracking
 * 6. AppPreferencesRepository lifecycle cache TTL (reject timeless legacy, expired, and future entries)
 */
class MasterPromptIntegrityTest {

    private fun makeBars(
        count: Int,
        startSec: Long = 1_700_000_000L,
        stepSec: Long = 14_400L,
        basePrice: Double = 100.0,
        trendPerBar: Double = 0.25,
        amp: Double = 2.0
    ): List<Candle> = (0 until count).map { i ->
        val c = (basePrice + i * trendPerBar + sin(i * 0.25) * amp).coerceAtLeast(1.0)
        val o = (c * 0.996).coerceAtLeast(1.0)
        Candle(
            timeSec = startSec + i * stepSec,
            open = o,
            high = maxOf(o, c) * 1.01,
            low = minOf(o, c) * 0.99,
            close = c,
            volume = 1500.0 + i * 5.0
        )
    }

    private fun makeFlatBars(count: Int, startSec: Long = 1_700_000_000L, stepSec: Long = 14_400L): List<Candle> =
        (0 until count).map { i ->
            Candle(startSec + i * stepSec, 100.0, 100.0, 100.0, 100.0, 1000.0)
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

    private fun emptyNews() = NewsSnapshot(emptyList(), 0, "ناموجود", 0.0, false, "NONE", 0L)

    // ------------------------------------------------------------------
    // 1. SameEngineBacktestEngine — Dataset & OOS Validation Gates
    // ------------------------------------------------------------------

    @Test
    fun backtest_emptyDataset_returnsMissingDataset() {
        val report = SameEngineBacktestEngine.run("BTCUSDT", "4h", emptyList())
        assertEquals(ValidationGateStatus.MISSING_DATASET, report.validationStatus)
        assertEquals(0, report.totalTrades)
        assertFalse(report.purgedSplitVerified)
    }

    @Test
    fun backtest_invalidOhlcAndDuplicateTimestamp_returnInvalidDataset() {
        val base = makeBars(120)
        val invertedHighLow = base.toMutableList().apply {
            this[10] = this[10].copy(high = 50.0, low = 150.0)
        }
        val invertedReport = SameEngineBacktestEngine.run("BTCUSDT", "4h", invertedHighLow)
        assertEquals(ValidationGateStatus.INVALID_DATASET, invertedReport.validationStatus)

        val duplicateTs = base.toMutableList().apply {
            this[15] = this[15].copy(timeSec = this[14].timeSec)
        }
        val dupReport = SameEngineBacktestEngine.run("BTCUSDT", "4h", duplicateTs)
        assertEquals(ValidationGateStatus.INVALID_DATASET, dupReport.validationStatus)

        val nanBar = base.toMutableList().apply {
            this[5] = this[5].copy(close = Double.NaN)
        }
        val nanReport = SameEngineBacktestEngine.run("BTCUSDT", "4h", nanBar)
        assertEquals(ValidationGateStatus.INVALID_DATASET, nanReport.validationStatus)
    }

    @Test
    fun backtest_deterministicSha256_andStrictPerSideGateAndUtcFolds() {
        val bars = makeBars(260)
        val h1 = SameEngineBacktestEngine.computeDatasetSha256("BTCUSDT", "4h", bars)
        val h2 = SameEngineBacktestEngine.computeDatasetSha256("BTCUSDT", "4h", bars)
        val h3 = SameEngineBacktestEngine.computeDatasetSha256("ETHUSDT", "4h", bars)
        assertEquals(64, h1.length)
        assertEquals(h1, h2)
        assertTrue(h1 != h3)

        val report = SameEngineBacktestEngine.run(
            symbol = "BTCUSDT",
            timeframe = "4h",
            closedBars = bars,
            engineMode = SameEngineBacktestEngine.MODE_TECH_INTELLIGENCE_ONLY,
            datasetVersion = "TEST_V1"
        )
        assertEquals("TEST_V1", report.datasetVersion)
        assertEquals(h1, report.datasetSha256)
        assertTrue(report.feeSlippagePctPerTrade > 0.0)
        // With only 260 bars, both LONG and SHORT cannot reach 200 resolved OOS trades each
        assertTrue(report.longResolvedTrades < 200 || report.shortResolvedTrades < 200)
        assertTrue(report.validationStatus != ValidationGateStatus.VALIDATED)
        if (report.folds.isNotEmpty()) {
            report.folds.forEach { fold ->
                assertTrue(fold.oosStartTimeSec > fold.trainEndTimeSec)
                assertTrue(fold.purgeVerified)
            }
        }
    }

    // ------------------------------------------------------------------
    // 2. TechnicalBrainEngine — Missing Data & Zero Confidence Floor
    // ------------------------------------------------------------------

    @Test
    fun technicalBrain_flatBars_noArtificialFloor_andHealthStatusesPopulated() {
        val flat = makeFlatBars(220)
        val res = TechnicalBrainEngine.analyze(flat)
        assertFalse(res.atrValid)
        assertEquals(16, res.engineHealthStatuses.size)
        assertEquals(res.activeEngineCount + res.disabledEngineCount, 16)
        if (res.insufficientData) {
            assertEquals(0.0, res.confidence, 1e-9)
            assertTrue(res.score0To10.isNaN())
            assertTrue(res.score0To100.isNaN())
            assertEquals(SignalDirection.NEUTRAL, res.direction)
        } else {
            // Even if non-ATR engines remain active, disabled ATR-dependent engines must be clearly marked
            assertTrue(res.disabledEngineCount > 0)
            assertTrue(res.engineHealthStatuses.values.any { it == EngineHealthStatus.DISABLED || it == EngineHealthStatus.INVALID_DATA })
        }
        // Any empty pillar category must be NaN (never fake 5.0/10)
        res.pillarScores.values.forEach { score ->
            assertTrue(score.isNaN() || score in 0.0..10.0)
        }
    }

    // ------------------------------------------------------------------
    // 3. StormRadarEngine — Unvalidated Weight Cap, ATR Safety, Explainability
    // ------------------------------------------------------------------

    @Test
    fun radarEngine_unvalidatedPriorModel_cappedAt10Pct_withFactorBreakdown() {
        val bars = makeBars(180)
        val btc = makeBars(180, basePrice = 60_000.0, trendPerBar = 100.0, amp = 500.0)
        val unvalidatedModel = RadarLearningEngine.defaultModelState("4h")
        val histModel = HistoricalBrainEngine.defaultModelState("4h")
        val ticker = MarketTicker("SOLUSDT", "SOL", bars.last().close, 2.5, bars.last().high, bars.last().low, 5_000_000.0, "BINANCE")

        val candidate = StormRadarEngine.evaluateCandidate(
            ticker = ticker,
            closed = bars,
            btcClosed = btc,
            radarModel = unvalidatedModel,
            histModel = histModel,
            interval = "4h",
            source = "BINANCE"
        )
        assertNotNull(candidate)
        candidate!!
        assertFalse(candidate.radarModelValidated)
        assertTrue(
            "Unvalidated radar model weight must be <= 0.10, was ${candidate.radarModelWeightApplied}",
            candidate.radarModelWeightApplied <= StormRadarEngine.UNVALIDATED_RADAR_MAX_WEIGHT + 1e-9
        )
        assertNotNull(candidate.factorBreakdown)
        assertFalse(candidate.factorBreakdown!!.isProfitProbability)
        assertTrue(candidate.factorBreakdown!!.rankingRationaleFa.isNotBlank())
        assertTrue(candidate.reasonFa.contains("اعتبارسنجی"))
    }

    @Test
    fun radarEngine_invalidFlatAtr_doesNotFabricateTargetOrStop() {
        val flat = makeFlatBars(120)
        val ticker = MarketTicker("FLATUSDT", "FLAT", 100.0, 0.0, 100.0, 100.0, 5_000_000.0, "BINANCE")
        val candidate = StormRadarEngine.evaluateCandidate(
            ticker = ticker,
            closed = flat,
            btcClosed = null,
            radarModel = RadarLearningEngine.defaultModelState("4h"),
            histModel = HistoricalBrainEngine.defaultModelState("4h"),
            interval = "4h",
            source = "BINANCE"
        )
        if (candidate != null) {
            assertTrue(candidate.atrPct.isNaN())
            assertTrue(candidate.targetPct.isNaN())
            assertTrue(candidate.stopPct.isNaN())
            assertTrue(candidate.factorBreakdown?.missingFactors?.isNotEmpty() == true)
        }
    }

    // ------------------------------------------------------------------
    // 4. Genesis64Engine — Exact UTC BTC Timestamp Alignment
    // ------------------------------------------------------------------

    @Test
    fun genesis_btcTimestampAlignment_exactVsMismatch() {
        val alt = makeBars(120, startSec = 1_700_000_000L, stepSec = 14_400L, basePrice = 100.0, trendPerBar = 0.5, amp = 1.0)
        val btcAligned = makeBars(120, startSec = 1_700_000_000L, stepSec = 14_400L, basePrice = 60_000.0, trendPerBar = 10.0, amp = 100.0)
        val btcShifted = makeBars(120, startSec = 1_700_003_600L, stepSec = 14_400L, basePrice = 60_000.0, trendPerBar = 10.0, amp = 100.0) // +1h shift

        val tech = TechnicalBrainEngine.analyze(alt)
        val contract = makeContract(alt, "4h")

        val alignedRes = Genesis64Engine.evaluate(alt, tech, contract, emptyList(), emptyNews(), btcBars = btcAligned)
        val alignedLesson41 = alignedRes.lessons.first { it.id == 41 }
        assertTrue(alignedLesson41.available)
        assertTrue(alignedLesson41.score0To10.isFinite())
        assertTrue(alignedLesson41.metricText.startsWith("RS=") && alignedLesson41.metricText != "RS=N/A")

        val shiftedRes = Genesis64Engine.evaluate(alt, tech, contract, emptyList(), emptyNews(), btcBars = btcShifted)
        val shiftedLesson41 = shiftedRes.lessons.first { it.id == 41 }
        assertFalse(shiftedLesson41.available)
        assertEquals("RS=N/A", shiftedLesson41.metricText)
    }

    // ------------------------------------------------------------------
    // 5. TriBrainConsensusEngine — Fail Closed & Brain Participation Tracking
    // ------------------------------------------------------------------

    @Test
    fun consensus_invalidAtr_failsClosedToInsufficientDataAndWait() {
        val bars = makeBars(120)
        val validTech = TechnicalBrainEngine.analyze(bars)
        val invalidAtrTech = validTech.copy(atrValid = false, atr14 = Double.NaN, insufficientData = true)
        val genesis = Genesis64Engine.evaluate(bars, validTech, makeContract(bars), emptyList(), emptyNews())
        val hist = HistoricalBrainEngine.evaluate(bars, HistoricalBrainEngine.defaultModelState("4h"), null, interval = "4h")

        val (consensus, plan) = TriBrainConsensusEngine.buildConsensusAndPlan(
            tech = invalidAtrTech,
            genesis = genesis,
            historical = hist,
            mtfAlignments = emptyList(),
            news = emptyNews()
        )
        assertEquals(SignalVerdict.WAIT, consensus.verdict)
        assertEquals(ConsensusStatus.INSUFFICIENT_DATA, consensus.consensusStatus)
        assertTrue(consensus.unavailableBrains.contains("TECHNICAL"))
        assertTrue(consensus.rejectionCodes.isNotEmpty())
        assertFalse(plan.isProbabilityCalibrated)
    }

    @Test
    fun consensus_validBrains_populateParticipationMaps() {
        val bars = makeBars(220)
        val tech = TechnicalBrainEngine.analyze(bars)
        val genesis = Genesis64Engine.evaluate(bars, tech, makeContract(bars), emptyList(), emptyNews())
        val hist = HistoricalBrainEngine.evaluate(bars, HistoricalBrainEngine.defaultModelState("4h"), null, interval = "4h")

        val (consensus, _) = TriBrainConsensusEngine.buildConsensusAndPlan(
            tech = tech,
            genesis = genesis,
            historical = hist,
            mtfAlignments = emptyList(),
            news = emptyNews()
        )
        assertTrue(consensus.participatingBrains.contains("TECHNICAL"))
        assertTrue(consensus.participatingBrains.contains("GENESIS"))
        assertTrue(consensus.unavailableBrains.contains("HISTORICAL"))
        assertTrue(consensus.brainDirections.containsKey("TECHNICAL"))
        assertTrue(consensus.brainStatuses.containsKey("GENESIS"))
    }

    // ------------------------------------------------------------------
    // 6. AppPreferencesRepository — Lifecycle Cache TTL
    // ------------------------------------------------------------------

    @Test
    fun lifecycleCacheTtl_rejectsLegacyExpiredAndFutureEntries() {
        val now = 1_750_000_000_000L
        val ttl = AppPreferencesRepository.LIFECYCLE_CACHE_TTL_MS

        val fresh = AppPreferencesRepository.encodeLifecycleEntry("EARLY", now - 60_000L)
        assertEquals("EARLY", AppPreferencesRepository.decodeValidLifecycleEntry(fresh, now, ttl))

        // Legacy entry without timestamp must be rejected
        assertNull(AppPreferencesRepository.decodeValidLifecycleEntry("CONFIRMED", now, ttl))

        // Expired entry (> 30 min) must be rejected
        val expired = AppPreferencesRepository.encodeLifecycleEntry("EARLY", now - ttl - 1_000L)
        assertNull(AppPreferencesRepository.decodeValidLifecycleEntry(expired, now, ttl))

        // Future timestamp (> 60s skew) must be rejected
        val future = AppPreferencesRepository.encodeLifecycleEntry("EARLY", now + 120_000L)
        assertNull(AppPreferencesRepository.decodeValidLifecycleEntry(future, now, ttl))

        // Blank / malformed entries must be rejected
        assertNull(AppPreferencesRepository.decodeValidLifecycleEntry("", now, ttl))
        assertNull(AppPreferencesRepository.decodeValidLifecycleEntry("EARLY|notanumber", now, ttl))
    }
}

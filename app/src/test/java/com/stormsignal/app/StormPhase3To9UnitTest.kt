package com.stormsignal.app

import com.stormsignal.app.data.network.MarketDataRepository
import com.stormsignal.app.domain.engine.Genesis64Engine
import com.stormsignal.app.domain.engine.GenesisLessonRegistry
import com.stormsignal.app.domain.engine.HistoricalBrainEngine
import com.stormsignal.app.domain.engine.IndicatorMath
import com.stormsignal.app.domain.engine.PreviousDayCandleAnalyzer
import com.stormsignal.app.domain.engine.RadarLearningEngine
import com.stormsignal.app.domain.engine.StormRadarEngine
import com.stormsignal.app.domain.engine.TechnicalBrainEngine
import com.stormsignal.app.domain.engine.TriBrainConsensusEngine
import com.stormsignal.app.domain.model.Candle
import com.stormsignal.app.domain.model.DataContract
import com.stormsignal.app.domain.model.GenesisEvidenceRole
import com.stormsignal.app.domain.model.HistoricalMetrics
import com.stormsignal.app.domain.model.MarketTicker
import com.stormsignal.app.domain.model.NewsSnapshot
import com.stormsignal.app.domain.model.OpportunityLifecycle
import com.stormsignal.app.domain.model.RadarEpisode
import com.stormsignal.app.domain.model.SignalDirection
import com.stormsignal.app.domain.model.SignalVerdict
import com.stormsignal.app.domain.model.TimeframeAlignment
import com.stormsignal.app.ui.StormViewModel
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.sin

/**
 * Comprehensive Phase 3..9 offline unit verification suite:
 * - Phase 3: Strict closed-candle isolation, OHLCV validation, gaps/boundaries, retries, 6-exchange parsers & spread detection
 * - Phase 4: Exact known-answer indicator math + graceful insufficient-data behavior
 * - Phase 5: Formal Genesis 64 registry, role separation, Previous-Day completed candle intelligence (zero look-ahead)
 * - Phase 6: Historical Brain chronological 3-way split, Platt calibration, Brier/LogLoss/ECE/Wilson CI, Champion/Challenger gate
 * - Phase 7 & 8: TriBrain consensus veto/rejection codes & Storm Radar lifecycle + independent GenesisCandidateAudit
 * - Phase 9: Radar & Signal resolution (TP1/TP2/SL/Expiry), MFE/MAE, net return after fee, batch update threshold
 */
class StormPhase3To9UnitTest {

    private fun generateBars(
        count: Int,
        startPrice: Double = 100.0,
        driftPerBar: Double = 0.004,
        intervalSec: Long = 3600L,
        startTimeSec: Long = 1_728_000_000L // exact multiple of 86400
    ): List<Candle> {
        val list = ArrayList<Candle>(count)
        var price = startPrice
        for (i in 0 until count) {
            val wave = sin(i * 0.4) * 0.003
            val open = price
            val close = (price * (1.0 + driftPerBar + wave)).coerceAtLeast(0.0001)
            val high = maxOf(open, close) * 1.005
            val low = minOf(open, close) * 0.995
            val vol = 1500.0 + (i % 6) * 200.0
            list.add(Candle(startTimeSec + i * intervalSec, open, high, low, close, vol))
            price = close
        }
        return list
    }

    private fun healthyContract(count: Int, integrity: Double = 0.96, insufficient: Boolean = false) = DataContract(
        source = "BINANCE",
        interval = "1h",
        rawBars = count + 1,
        closedBarsCount = count,
        droppedFormingBar = true,
        missingBars = 0,
        monotonicOk = true,
        integrityScore = integrity,
        fetchedAtMs = System.currentTimeMillis(),
        insufficientData = insufficient
    )

    private fun neutralNews() = NewsSnapshot(
        items = emptyList(),
        fearGreedIndex = 50,
        fearGreedLabelFa = "خنثی",
        sentimentScore = 0.0,
        highImpactEventRisk = false,
        source = "TEST",
        fetchedAtMs = System.currentTimeMillis()
    )

    // ---------------- PHASE 3: MARKET DATA INFRASTRUCTURE ----------------

    @Test
    fun phase3_smallDatasetStillDropsFormingCandleAndFlagsInsufficientData() {
        val repo = MarketDataRepository()
        val intervalSec = 3600L
        val t0 = 1_728_000_000L
        // Only 20 bars (<= 30) where the 20th bar is STILL forming!
        val bars = (0 until 20).map { i ->
            Candle(t0 + i * intervalSec, 100.0 + i, 102.0 + i, 99.0 + i, 101.0 + i, 500.0)
        }
        // nowSec is only 1200s into the 20th bar (so bar 19 is NOT closed yet)
        val nowSec = bars.last().timeSec + 1200L
        val batch = repo.buildAuditedBatch("BTC", "BTCUSDT", "1h", "BINANCE", bars, nowSecOverride = nowSec)

        assertTrue("Forming candle MUST be dropped even when size <= 30", batch.contract.droppedFormingBar)
        assertNotNull("formingBar must hold the unfinished last bar", batch.formingBar)
        assertEquals(19, batch.closedBars.size)
        assertEquals(bars[18].timeSec, batch.closedBars.last().timeSec)
        assertTrue("Less than 30 closed bars must flag insufficientData", batch.contract.insufficientData)
    }

    @Test
    fun phase3_closedBoundaryCandleIsKeptWhenExactCloseElapsed() {
        val repo = MarketDataRepository()
        val bars = generateBars(45, intervalSec = 3600L)
        val nowSec = bars.last().timeSec + 3600L
        val batch = repo.buildAuditedBatch("ETH", "ETHUSDT", "1h", "OKX", bars, nowSecOverride = nowSec)

        assertFalse(batch.contract.droppedFormingBar)
        assertNull(batch.formingBar)
        assertEquals(45, batch.closedBars.size)
        assertFalse(batch.contract.insufficientData)
        assertFalse(batch.contract.staleDataWarning)
    }

    @Test
    fun phase3_rejectsCorruptOhlcvDeduplicatesDetectsGapsStaleAndDailyBoundary() {
        val repo = MarketDataRepository()
        val baseDay = 1_728_000_000L // UTC 00:00:00 (divisible by 86400)
        assertEquals(0L, baseDay % 86400L)

        val validDaily = (0 until 40).mapNotNull { idx ->
            if (idx == 15 || idx == 16) null // inject 2 missing daily candles!
            else {
                // Deliberately misalign 10 timestamps off UTC 00:00 to trigger dailyBoundaryOk = false
                val shift = if (idx < 10) 7200L else 0L
                val ts = baseDay + idx * 86400L + shift
                Candle(ts, 100.0, 105.0, 95.0, 102.0, if (idx % 3 == 0) 0.0 else 1000.0)
            }
        }
        val duplicate = validDaily.first()
        val invalidOhlc = Candle(baseDay + 50 * 86400L, 100.0, 95.0, 105.0, 101.0, 500.0) // high < low
        val negVol = Candle(baseDay + 51 * 86400L, 100.0, 102.0, 99.0, 101.0, -50.0)
        val nanClose = Candle(baseDay + 52 * 86400L, 100.0, 102.0, 99.0, Double.NaN, 100.0)

        val raw = validDaily + listOf(duplicate, invalidOhlc, negVol, nanClose)
        val staleNow = validDaily.last().timeSec + 86400L * 10L
        val batch = repo.buildAuditedBatch(
            requestedSymbol = "BTC",
            canonicalSymbol = "BTCUSDT",
            interval = "1d",
            source = "BINANCE",
            rawCandles = raw,
            nowSecOverride = staleNow,
            crossExchangeSpreadPct = 4.2
        )

        // Corrupt candles dropped: 38 unique valid bars remain
        assertEquals(38, batch.closedBars.size)
        assertTrue("Daily gaps must be detected", batch.contract.missingBars >= 2)
        assertFalse("Misaligned daily timestamps must flag dailyBoundaryOk=false", batch.contract.dailyBoundaryOk)
        assertFalse("Excessive zero-volume bars (>25%) must flag volumeOk=false", batch.contract.volumeOk)
        assertTrue("Old bars must trigger staleDataWarning", batch.contract.staleDataWarning)
        assertEquals(4.2, batch.contract.crossExchangeSpreadPct!!, 1e-6)
        assertTrue(batch.contract.providerNotes.any { it.contains("تکراری") })
    }

    @Test
    fun phase3_retryBackoffHandlesHttp429And500AndFailsFastOn400() = runTest {
        val repo = MarketDataRepository()
        var attempts = 0
        val ok = repo.executeHttpWithRetry(maxAttempts = 3, baseBackoffMs = 5L) {
            attempts++
            if (attempts == 1) throw MarketDataRepository.HttpStatusException(500, null, "Upstream 500")
            if (attempts == 2) throw MarketDataRepository.HttpStatusException(429, 1L, "Rate limit")
            """{"ok":true}"""
        }
        assertEquals("""{"ok":true}""", ok)
        assertEquals(3, attempts)

        var badReqAttempts = 0
        try {
            repo.executeHttpWithRetry(maxAttempts = 3, baseBackoffMs = 5L) {
                badReqAttempts++
                throw MarketDataRepository.HttpStatusException(400, null, "Bad symbol")
            }
            fail("HTTP 400 should not succeed")
        } catch (e: MarketDataRepository.HttpStatusException) {
            assertEquals(400, e.statusCode)
            assertEquals("Non-retryable HTTP 400 must fail on 1st attempt", 1, badReqAttempts)
        }
    }

    @Test
    fun phase3_crossExchangeMergeDetectsSpreadAndPreservesProvenance() {
        val exA = listOf(MarketTicker("BTCUSDT", "BTC", 90_000.0, 2.0, 91_000.0, 88_000.0, 500_000_000.0, "BINANCE"))
        val exB = listOf(MarketTicker("BTC-USDT", "BTC", 94_000.0, 2.1, 95_000.0, 89_000.0, 200_000_000.0, "OKX"))
        val merged = MarketDataRepository.mergeExchangeTickers(listOf(exA, exB))
        assertEquals(1, merged.size)
        assertEquals(2, merged[0].sourcesCount)
        assertTrue(merged[0].source.startsWith("BINANCE+"))
        assertTrue("Spread > 3% must trigger priceDiscrepancyFlag", merged[0].priceDiscrepancyFlag)
        assertTrue((merged[0].crossExchangeSpreadPct ?: 0.0) > 3.0)
    }

    @Test
    fun phase3_datasetSizes1_29_30_31_100_260AlwaysDropFormingAndRespectMinThreshold() {
        val repo = MarketDataRepository()
        val intervalSec = 3600L
        val t0 = 1_728_000_000L
        val sizes = listOf(1, 29, 30, 31, 100, 260)

        for (size in sizes) {
            val bars = generateBars(size, intervalSec = intervalSec, startTimeSec = t0)
            // Case A: last bar is STILL FORMING (nowSec is half-way through the last candle)
            val formingNow = bars.last().timeSec + (intervalSec / 2L)
            val formingBatch = repo.buildAuditedBatch("BTC", "BTCUSDT", "1h", "BINANCE", bars, nowSecOverride = formingNow)

            assertTrue("Size $size: forming bar must ALWAYS be dropped", formingBatch.contract.droppedFormingBar)
            assertNotNull("Size $size: formingBar must be preserved separately", formingBatch.formingBar)
            assertEquals("Size $size: closedBars count must be ${size - 1}", size - 1, formingBatch.closedBars.size)
            assertEquals("Size $size: insufficientData must match closedBars < 30", (size - 1) < 30, formingBatch.contract.insufficientData)

            // Case B: last bar is ALREADY CLOSED (nowSec >= last.timeSec + intervalSec)
            val closedNow = bars.last().timeSec + intervalSec
            val closedBatch = repo.buildAuditedBatch("BTC", "BTCUSDT", "1h", "BINANCE", bars, nowSecOverride = closedNow)

            assertFalse("Size $size closed: droppedFormingBar must be false", closedBatch.contract.droppedFormingBar)
            assertNull("Size $size closed: formingBar must be null", closedBatch.formingBar)
            assertEquals("Size $size closed: all $size bars must be closedBars", size, closedBatch.closedBars.size)
            assertEquals("Size $size closed: insufficientData must match size < 30", size < 30, closedBatch.contract.insufficientData)
        }
    }

    @Test
    fun phase3_singleMisalignedDailyCandleAndSpreadCachePropagateToDataContract() {
        val repo = MarketDataRepository()
        val baseDay = 1_728_000_000L // UTC 00:00:00
        // 40 daily bars where ONLY 1 candle is misaligned off UTC 00:00:00 (must NOT be silently tolerated!)
        val bars = (0 until 40).map { idx ->
            val offset = if (idx == 20) 3600L else 0L
            Candle(baseDay + idx * 86400L + offset, 100.0, 102.0, 99.0, 101.0, 1000.0)
        }
        val nowSec = bars.last().timeSec + 86400L
        repo.updateSpreadCache("SOL", 4.75, nowMs = nowSec * 1000L)
        val cachedSpread = repo.getCachedSpreadPct("SOLUSDT", nowMs = nowSec * 1000L)
        assertNotNull("Spread cache must normalize symbol SOL -> SOLUSDT", cachedSpread)
        assertEquals(4.75, cachedSpread!!, 1e-6)

        val batch = repo.buildAuditedBatch(
            requestedSymbol = "SOL",
            canonicalSymbol = "SOLUSDT",
            interval = "1d",
            source = "OKX",
            rawCandles = bars,
            nowSecOverride = nowSec,
            crossExchangeSpreadPct = cachedSpread
        )
        assertFalse("Even a single misaligned daily crypto candle must flag dailyBoundaryOk=false", batch.contract.dailyBoundaryOk)
        assertEquals(4.75, batch.contract.crossExchangeSpreadPct!!, 1e-6)
        assertTrue(batch.contract.providerNotes.any { it.contains("UTC") })
        assertTrue(batch.contract.providerNotes.any { it.contains("اختلاف قیمت") })

        // Expired cache entry returns null cleanly
        assertNull(repo.getCachedSpreadPct("SOLUSDT", nowMs = nowSec * 1000L + 600_000L, ttlMs = 300_000L))
    }

    // ---------------- PHASE 4: INDICATOR MATH & TECHNICAL BRAIN ----------------

    @Test
    fun phase4_knownAnswerIndicatorMathAndShortSeriesSafety() {
        val seq = listOf(10.0, 12.0, 14.0, 16.0, 18.0)
        val sma3 = IndicatorMath.sma(seq, 3)
        assertEquals(10.0, sma3[0], 1e-9)
        assertEquals(11.0, sma3[1], 1e-9)
        assertEquals(12.0, sma3[2], 1e-9)
        assertEquals(14.0, sma3[3], 1e-9)
        assertEquals(16.0, sma3[4], 1e-9)

        // SMA-seeded EMA(3): ema[2] == sma[2] = 12.0; k = 2/(3+1) = 0.5 -> ema[3] = 16*0.5 + 12*0.5 = 14.0
        val ema3 = IndicatorMath.ema(seq, 3)
        assertEquals(12.0, ema3[2], 1e-9)
        assertEquals(14.0, ema3[3], 1e-9)
        assertEquals(16.0, ema3[4], 1e-9)

        // Flat closes -> RSI(14) == 50.0
        val flat = List(30) { 100.0 }
        assertEquals(50.0, IndicatorMath.rsi(flat, 14).last(), 1e-6)

        // Monotonic up -> RSI(14) == 100.0
        val up = List(30) { i -> 100.0 + i }
        assertEquals(100.0, IndicatorMath.rsi(up, 14).last(), 1e-6)

        // OBV known values
        val obvBars = listOf(
            Candle(1000L, 10.0, 11.0, 9.0, 10.0, 100.0),
            Candle(2000L, 10.0, 12.0, 10.0, 11.0, 200.0), // up -> +200
            Candle(3000L, 11.0, 11.5, 9.5, 10.0, 150.0)   // down -> 200 - 150 = 50
        )
        val obv = IndicatorMath.obv(obvBars)
        assertEquals(0.0, obv[0], 1e-9)
        assertEquals(200.0, obv[1], 1e-9)
        assertEquals(50.0, obv[2], 1e-9)

        // Constant bars: ATR == 2.0 (H-L), Bollinger std == 0 -> upper==lower==mid, Rolling VWAP == TP
        val constBars = List(30) { i -> Candle(1_700_000_000L + i * 3600L, 100.0, 101.0, 99.0, 100.0, 500.0) }
        assertEquals(2.0, IndicatorMath.atr(constBars, 14).last(), 1e-6)
        val bb = IndicatorMath.bollinger(constBars.map { it.close }, 20, 2.0)
        assertEquals(100.0, bb.mid.last(), 1e-6)
        assertEquals(100.0, bb.upper.last(), 1e-6)
        assertEquals(100.0, IndicatorMath.rollingVwap(constBars, 20).last(), 1e-6)

        // Short < 30 bars MUST explicitly reject insufficient data, while >= 30 bars keeps strictly 16 engines & 5 pillars
        val shortBars = generateBars(18, driftPerBar = 0.002)
        val shortFailure = runCatching { TechnicalBrainEngine.analyze(shortBars) }
        assertTrue("Short < 30 closed bars must explicitly reject with IllegalArgumentException", shortFailure.exceptionOrNull() is IllegalArgumentException)

        val minValidBars = generateBars(35, driftPerBar = 0.002)
        val minTech = TechnicalBrainEngine.analyze(minValidBars)
        assertEquals(16, minTech.engines.size)
        assertEquals(5, minTech.pillarScores.size)
        assertTrue(minTech.score0To10.isFinite())
    }

    // ---------------- PHASE 5: GENESIS 64 & PREVIOUS-DAY CANDLE ----------------

    @Test
    fun phase5_genesisRegistryCoversAll64AndSeparatesQualityFromDirection() {
        val specs = GenesisLessonRegistry.ALL_SPECS
        assertEquals(64, specs.size)
        assertEquals((1..64).toSet(), specs.map { it.id }.toSet())
        assertEquals(8, specs.map { it.domainId }.distinct().size)
        assertTrue(specs.all { it.nameFa.isNotBlank() && it.formulaRule.isNotBlank() && it.requiredInputs.isNotEmpty() })
        assertTrue(specs.any { it.role == GenesisEvidenceRole.DIRECTIONAL })
        assertTrue(specs.any { it.role == GenesisEvidenceRole.QUALITY })
        assertTrue(specs.any { it.role == GenesisEvidenceRole.RISK })
        assertTrue(specs.any { it.role == GenesisEvidenceRole.CONTEXTUAL })

        val bullBars = generateBars(150, driftPerBar = +0.006)
        val tech = TechnicalBrainEngine.analyze(bullBars)
        val mtf = listOf("15m", "1h", "4h", "1d").map { TimeframeAlignment(it, SignalDirection.LONG, 0.85, "صعودی", 62.0, 28.0, true) }

        val extremeFearNews = NewsSnapshot(emptyList(), 5, "ترس شدید", -0.95, true, "NEWS", System.currentTimeMillis())
        val lowIntegrityContract = healthyContract(bullBars.size, integrity = 0.35, insufficient = true)

        val cleanGen = Genesis64Engine.evaluate(bullBars, tech, healthyContract(bullBars.size), mtf, neutralNews(), bullBars)
        val degradedGateGen = Genesis64Engine.evaluate(bullBars, tech, lowIntegrityContract, mtf, extremeFearNews, bullBars)

        assertEquals(64, cleanGen.registryCount)
        assertEquals(64, cleanGen.lessons.size)
        // Quality/Contextual/Risk changes must lower qualityGateScore/riskScore WITHOUT corrupting directional sign!
        assertTrue("Degraded quality contract must lower qualityGateScore", degradedGateGen.qualityGateScore0To10 < cleanGen.qualityGateScore0To10 - 1.5)
        assertEquals("Directional score must remain decoupled from quality-only degradation", cleanGen.directionalScore0To10, degradedGateGen.directionalScore0To10, 0.05)
    }

    @Test
    fun phase5_previousDayAnalyzerDropsOpenDailyCandleAndComputesZeroLookaheadStats() {
        val day0 = 1_728_000_000L // UTC 00:00
        // 12 completed daily bars + 1 UNFINISHED today's daily bar
        val closedDays = (0 until 12).map { d ->
            val o = 100.0 + d * 2.0
            val c = o + 3.0
            Candle(day0 + d * 86400L, o, c + 1.0, o - 0.5, c, if (d == 11) 4000.0 else 1000.0)
        }
        val formingToday = Candle(day0 + 12 * 86400L, 126.0, 128.0, 110.0, 112.0, 9000.0) // HUGE crash today, NOT YET CLOSED!
        val all = closedDays + formingToday

        // nowSec is 6 hours into day 12 -> day 12 MUST NOT leak into previous-day summary!
        val nowSec = formingToday.timeSec + 6 * 3600L
        val summary = PreviousDayCandleAnalyzer.evaluate(all, intradayDirection = SignalDirection.SHORT, nowSecOverride = nowSec)

        assertTrue(summary.available)
        assertEquals("Must analyze strictly day 11, NEVER unfinished day 12", closedDays.last().timeSec, summary.completedDayTimeSec)
        assertEquals(SignalDirection.LONG, summary.direction)
        assertTrue("Strong bull completed prev day vs SHORT intraday must detect conflict", summary.intradayConflict)
        assertTrue("Volume expansion on day 11 (4000 vs 1000 avg) should be >= 3.0", summary.volumeExpansionRatio >= 3.0)
        assertTrue(summary.bodyToRangeRatio in 0.4..0.95)
    }

    // ---------------- PHASE 6: HISTORICAL BRAIN & CALIBRATION ----------------

    @Test
    fun phase6_metricsCalibrationAndChampionChallengerGateWorkCorrectly() {
        // Closed-form math checks
        val probs = listOf(0.8, 0.2, 0.9, 0.1)
        val labels = listOf(1.0, 0.0, 1.0, 0.0)
        val expectedBrier = ((0.2 * 0.2) + (0.2 * 0.2) + (0.1 * 0.1) + (0.1 * 0.1)) / 4.0
        assertEquals(expectedBrier, HistoricalBrainEngine.computeBrierScore(probs, labels), 1e-6)
        val expectedLogLoss = (-(ln(0.8) + ln(0.8) + ln(0.9) + ln(0.9))) / 4.0
        assertEquals(expectedLogLoss, HistoricalBrainEngine.computeLogLoss(probs, labels), 1e-6)
        assertTrue(HistoricalBrainEngine.computeEce(probs, labels) in 0.0..0.3)

        val (lo, hi) = HistoricalBrainEngine.wilsonConfidenceInterval95(wins = 60, total = 100)
        assertTrue("Wilson CI must bracket 60%: [$lo, $hi]", lo in 49.0..51.5 && hi in 68.5..70.5)

        // Chronological 3-way walk-forward split verification
        val symMap = mapOf(
            "ALGOUSDT" to generateBars(320, 1.0, +0.0025, intervalSec = 86400L),
            "BETAUSDT" to generateBars(320, 2.0, -0.0022, intervalSec = 86400L)
        )
        val trained = HistoricalBrainEngine.trainWalkForward(symMap, symMap["ALGOUSDT"], "OFFLINE_TEST")
        val m = trained.metrics
        assertTrue(m.trainSamples >= 60 && m.validationSamples >= 20 && m.testSamples >= 20)
        assertEquals(m.totalSamples, m.trainSamples + m.validationSamples + m.testSamples)
        assertTrue("Purged split must be strictly verified when validation completes", m.purgedSplitVerified)
        assertEquals(12, trained.featureMeans.size)
        assertEquals(12, trained.featureStds.size)
        assertTrue(m.brierScore in 0.0..0.5 && m.logLoss > 0.0 && m.calibrationErrorEce in 0.0..1.0)
        if (m.oosTradeCount > 0) {
            assertTrue(m.winRateCiLowerPct <= m.winRateCiUpperPct)
        } else {
            assertTrue(m.winRateCiLowerPct.isNaN() && m.winRateCiUpperPct.isNaN())
        }

        // Champion vs Challenger gates
        val champion = HistoricalBrainEngine.defaultModelState()
        val starvedChallenger = champion.copy(
            metrics = HistoricalMetrics(
                totalSamples = 40, symbolsTrained = 1, oosLongPrecision = 0.9, oosShortPrecision = 0.9,
                oosLongProfitFactor = 3.0, oosShortProfitFactor = 3.0, oosBalancedAccuracy = 0.9,
                classBalanced = true, trainedAtMs = 1L, dataSourceLabel = "TINY",
                testSamples = 10, oosTradeCount = 3,
                validationStatus = "VALIDATED_PURGED_OOS", purgedSplitVerified = true
            )
        )
        val (promoStarved, _) = HistoricalBrainEngine.compareChallengerVsChampion(champion, starvedChallenger)
        assertFalse("Sample-starved challenger MUST be rejected", promoStarved)

        val strongerChallenger = champion.copy(
            metrics = champion.metrics.copy(
                validationSamples = 150,
                validationTradeCount = 60,
                validationLongProfitFactor = 1.65,
                validationShortProfitFactor = 1.60,
                validationBalancedAccuracy = 0.62,
                validationBrier = 0.215,
                validationNetExpectancyPct = 0.85,
                testSamples = 150,
                oosTradeCount = 60,
                oosLongTradeCount = 30,
                oosShortTradeCount = 30,
                oosLongPrecision = 0.62,
                oosShortPrecision = 0.62,
                oosLongProfitFactor = 1.65,
                oosShortProfitFactor = 1.60,
                oosBalancedAccuracy = 0.62,
                brierScore = 0.215,
                calibrationErrorEce = 0.035,
                oosNetExpectancyPct = 0.85,
                validationStatus = "VALIDATED_PURGED_OOS",
                purgedSplitVerified = true
            )
        )
        val (promoStrong, _) = HistoricalBrainEngine.compareChallengerVsChampion(champion, strongerChallenger)
        assertTrue("Strong statistically valid challenger MUST be promoted over unvalidated baseline", promoStrong)
    }

    // ---------------- PHASE 7 & 8: CONSENSUS REJECTION & RADAR LIFECYCLE ----------------

    @Test
    fun phase7_consensusDefaultsToWaitWithRejectionCodesOnWeakDataOrMtfConflict() {
        val bullBars = generateBars(160, driftPerBar = +0.006)
        val tech = TechnicalBrainEngine.analyze(bullBars)
        val calModel = HistoricalBrainEngine.defaultModelState().copy(
            metrics = HistoricalBrainEngine.defaultModelState().metrics.copy(
                isCalibrated = true,
                validationStatus = "VALIDATED_PURGED_OOS",
                purgedSplitVerified = true
            )
        )
        val hist = HistoricalBrainEngine.evaluate(bullBars, calModel, bullBars)
        val mtf = listOf("15m", "1h", "4h", "1d").map {
            TimeframeAlignment(it, SignalDirection.LONG, 0.8, "صعودی", 62.0, 28.0, true)
        }
        val genWeak = Genesis64Engine.evaluate(bullBars, tech, healthyContract(bullBars.size, integrity = 0.45, insufficient = true), mtf, neutralNews(), bullBars)

        val (consWeak, planWeak) = TriBrainConsensusEngine.buildConsensusAndPlan(tech, genWeak, hist, mtf, neutralNews())
        assertEquals(SignalVerdict.WAIT, consWeak.verdict)
        assertTrue("Weak Genesis quality gate must populate rejectionCodes", consWeak.rejectionCodes.isNotEmpty())
        assertFalse("Consensus MUST NOT claim calibrated just because HistoricalBrain is calibrated", consWeak.isProbabilityCalibrated)
        assertFalse("TradePlan derived from Consensus heuristic MUST NOT claim calibrated", planWeak.isProbabilityCalibrated)
        assertTrue("TradePlan EV MUST be marked heuristic", planWeak.evIsHeuristic)

        // Test uncalibrated model path as well
        val uncalModel = HistoricalBrainEngine.defaultModelState().copy(
            metrics = HistoricalBrainEngine.defaultModelState().metrics.copy(isCalibrated = false)
        )
        val uncalHist = HistoricalBrainEngine.evaluate(bullBars, uncalModel, bullBars)
        val genClean = Genesis64Engine.evaluate(bullBars, tech, healthyContract(bullBars.size), mtf, neutralNews(), bullBars)
        val (consUncal, _) = TriBrainConsensusEngine.buildConsensusAndPlan(tech, genClean, uncalHist, mtf, neutralNews())
        assertFalse("Uncalibrated model must clearly report isProbabilityCalibrated=false", consUncal.isProbabilityCalibrated)
    }

    @Test
    fun phase8_radarLifecycleAndIndependentGenesisAuditDoNotDistortCandidate() {
        val bullBars = generateBars(120, startPrice = 2.0, driftPerBar = +0.005)
        val ticker = MarketTicker("FETUSDT", "FET", bullBars.last().close, 4.2, 4.0, 1.8, 45_000_000.0, "BINANCE")
        val cand = StormRadarEngine.evaluateCandidate(
            ticker = ticker,
            closed = bullBars,
            btcClosed = bullBars,
            radarModel = RadarLearningEngine.defaultModelState(),
            histModel = HistoricalBrainEngine.defaultModelState(),
            interval = "4h",
            source = "BINANCE",
            btcTrend = 0.015,
            btcRet6Pct = 1.5
        )
        assertNotNull(cand)
        assertNotNull("Radar candidate must carry independent GenesisCandidateAudit", cand!!.genesisAudit)
        assertTrue(cand.lifecycle in OpportunityLifecycle.entries)

        // Insufficient bars audit path returns UNKNOWN cleanly
        val healthyTech = TechnicalBrainEngine.analyze(bullBars)
        val shortAudit = StormRadarEngine.evaluateGenesisAudit(
            closed = bullBars.take(20),
            tech = healthyTech,
            interval = "4h",
            source = "BINANCE",
            candidateDir = SignalDirection.LONG,
            btcClosed = null,
            ticker = ticker
        )
        assertEquals("INSUFFICIENT_CLOSED_BARS", shortAudit.reasonCodes.first())
    }

    // ---------------- PHASE 9: RESOLUTION TRACKER, MFE/MAE & SELF-LEARNING ----------------

    @Test
    fun phase9_resolutionTracksTp2SlMfeMaeAndRespectsMinBatchGate() {
        val now = 1_765_000_000_000L
        val model = RadarLearningEngine.defaultModelState()
        val feats = List(10) { if (it % 2 == 0) 0.4 else -0.2 }.joinToString(",")

        val tp2Win = RadarEpisode(
            episodeKey = "SOLUSDT|LONG|TP2",
            symbol = "SOLUSDT",
            direction = SignalDirection.LONG,
            bucket = "EARLY_IGNITION",
            entryPrice = 100.0,
            scoreAtEntry = 75.0,
            atrPctAtEntry = 2.0,
            featuresCsv = feats,
            openedAtMs = now - 7_200_000L,
            targetPrice = 104.0,
            tp2Price = 108.0,
            stopPrice = 96.0
        )
        val slLoss = tp2Win.copy(episodeKey = "DOGEUSDT|SHORT|SL", symbol = "DOGEUSDT", direction = SignalDirection.SHORT, targetPrice = 95.0, tp2Price = 91.0, stopPrice = 103.0)
        val expiredWin = tp2Win.copy(
            episodeKey = "AVAXUSDT|LONG|EXP",
            symbol = "AVAXUSDT",
            openedAtMs = now - 40 * 3_600_000L,
            targetPrice = 115.0,
            tp2Price = 125.0,
            stopPrice = 90.0
        )

        val (resolvedSmall, modelUnchanged) = RadarLearningEngine.resolveAndSelfLearn(
            openEpisodes = listOf(tp2Win, slLoss, expiredWin),
            livePriceMap = mapOf("SOLUSDT" to 109.0, "DOGEUSDT" to 104.0, "AVAXUSDT" to 101.2),
            currentModel = model,
            nowMs = now,
            minResolvedForUpdate = 10
        )

        assertEquals(3, resolvedSmall.size)
        val rTp2 = resolvedSmall.first { it.symbol == "SOLUSDT" }
        assertEquals("HIT", rTp2.outcome)
        assertEquals("TP2_HIT", rTp2.resolutionReason)
        assertEquals(9.0, rTp2.mfePct, 1e-6)
        assertEquals(9.0 - 0.25, rTp2.netReturnAfterFeePct!!, 1e-6)
        assertEquals(7_200_000L, rTp2.timeToResolutionMs)

        val rSl = resolvedSmall.first { it.symbol == "DOGEUSDT" }
        assertEquals("MISS", rSl.outcome)
        assertEquals("SL_HIT", rSl.resolutionReason)
        assertTrue(rSl.maePct <= -4.0)

        val rExp = resolvedSmall.first { it.symbol == "AVAXUSDT" }
        assertEquals("HIT", rExp.outcome)
        assertEquals("TIME_EXPIRY_WIN", rExp.resolutionReason)

        // With only 3 < 10 resolved, Champion weights must NOT mutate
        assertEquals(model.pumpWeights, modelUnchanged.pumpWeights)
        assertEquals(model.dumpWeights, modelUnchanged.dumpWeights)

        // Even with minResolvedForUpdate=10, missing timeframe & identical timestamps must fail closed!
        val batch12 = (0 until 12).map { i ->
            tp2Win.copy(episodeKey = "COIN$i|LONG|B", symbol = "COIN$i")
        }
        val priceMap12 = (0 until 12).associate { i -> "COIN$i" to if (i < 9) 109.0 else 95.0 }
        val (res12, report12) = RadarLearningEngine.resolveAndSelfLearnDetailed(
            openEpisodes = batch12,
            livePriceMap = priceMap12,
            currentModel = model,
            nowMs = now,
            minResolvedForUpdate = 10
        )
        assertEquals(12, res12.size)
        assertFalse("Unknown-timeframe batch must be rejected by data-quality gate", report12.pumpUpdated)
        assertEquals(12, report12.rejectedDataQualityCount)
        assertEquals(model.pumpWeights, report12.updatedModel.pumpWeights)
    }

    @Test
    fun phase3_weeklyTimeframeAndNonBtcReferenceSafety() {
        assertEquals(listOf("15m", "1h", "4h", "1d", "1w"), MarketDataRepository.SUPPORTED_INTERVALS)
        assertEquals(604_800L, MarketDataRepository.intervalToSeconds("1w"))

        val repo = MarketDataRepository()
        val weeklyBars = generateBars(45, intervalSec = 604_800L, startTimeSec = 1_728_000_000L)
        val formingNow = weeklyBars.last().timeSec + 86_400L
        val batch = repo.buildAuditedBatch("BTC", "BTCUSDT", "1w", "BINANCE", weeklyBars, nowSecOverride = formingNow)
        assertTrue(batch.contract.droppedFormingBar)
        assertEquals(44, batch.closedBars.size)
        assertFalse(batch.contract.insufficientData)

        // BTC reference must NEVER fall back to an altcoin's own bars
        assertNull(StormViewModel.resolveBtcReferenceBars("SOLUSDT", weeklyBars, null))
        assertTrue(StormViewModel.resolveBtcReferenceBars("BTCUSDT", weeklyBars, null) === weeklyBars)
    }

    @Test
    fun phase4And6_shortSeriesWarmupAndFeatureStandardization() {
        val shortValid = generateBars(35, driftPerBar = 0.003)
        val tech = TechnicalBrainEngine.analyze(shortValid)
        val histUnvalidated = HistoricalBrainEngine.evaluate(shortValid, HistoricalBrainEngine.defaultModelState("4h"), null, interval = "4h")
        val radar = RadarLearningEngine.scoreLatest(shortValid, RadarLearningEngine.defaultModelState(), 0.0)

        assertFalse(tech.ema200Valid)
        assertTrue(tech.ema200.isNaN() && tech.ema200Series.isEmpty() && tech.score0To10.isFinite())
        assertEquals("INSUFFICIENT_VALIDATION", histUnvalidated.validationStatus)
        assertFalse(histUnvalidated.isParticipatingInConsensus)
        assertTrue(histUnvalidated.longProb.isNaN() && histUnvalidated.shortProb.isNaN())
        val base4h = HistoricalBrainEngine.defaultModelState("4h")
        val valid4h = base4h.copy(
            metrics = base4h.metrics.copy(
                validationStatus = "VALIDATED_PURGED_OOS",
                purgedSplitVerified = true,
                oosTradeCount = 400,
                oosLongTradeCount = 200,
                oosShortTradeCount = 200,
                oosLongProfitFactor = 1.65,
                oosShortProfitFactor = 1.65
            )
        )
        val histValid = HistoricalBrainEngine.evaluate(shortValid, valid4h, null, interval = "4h")
        assertTrue(histValid.isParticipatingInConsensus)
        assertTrue(histValid.longProb.isFinite() && histValid.shortProb.isFinite())
        assertTrue(radar.pumpProb.isFinite() && radar.dumpProb.isFinite())

        val feats = doubleArrayOf(0.5, -0.5, 0.25, 0.8, 0.1, -0.1, 0.3, -0.2, 0.4, 0.0, 1.0, -0.3)
        val id = HistoricalBrainEngine.standardizeFeatures(feats, List(12) { 0.0 }, List(12) { 1.0 })
        for (i in feats.indices) assertEquals(feats[i], id[i], 1e-9)

        val shifted = HistoricalBrainEngine.standardizeFeatures(feats, List(12) { 0.5 }, List(12) { 0.25 })
        assertEquals(0.0, shifted[0], 1e-9)
        assertEquals(-4.0, shifted[1], 1e-9)
    }

    @Test
    fun phase8And9_mandatoryGenesisApprovalIntraBarSlAndWalkForwardSplits() {
        val bullBars = generateBars(120, startPrice = 2.0, driftPerBar = +0.006)
        val poisonedTicker = MarketTicker(
            symbol = "FETUSDT",
            baseAsset = "FET",
            price = bullBars.last().close,
            change24hPct = 4.2,
            quoteVolume24h = 45_000_000.0,
            high24h = bullBars.last().high,
            low24h = bullBars.last().low,
            source = "BINANCE+OKX",
            crossExchangeSpreadPct = 4.5,
            priceDiscrepancyFlag = true
        )
        val cand = StormRadarEngine.evaluateCandidate(
            ticker = poisonedTicker,
            closed = bullBars,
            btcClosed = bullBars,
            radarModel = RadarLearningEngine.defaultModelState(),
            histModel = HistoricalBrainEngine.defaultModelState(),
            interval = "4h",
            source = "BINANCE",
            btcTrend = 0.015,
            btcRet6Pct = 1.5
        )
        assertNotNull(cand)
        assertTrue(cand!!.lifecycle != OpportunityLifecycle.CONFIRMED)
        if (cand.direction != SignalDirection.NEUTRAL &&
            cand.genesisAudit?.approvalStatus == com.stormsignal.app.domain.model.GenesisApprovalStatus.REJECTED
        ) {
            assertEquals(OpportunityLifecycle.FAILED, cand.lifecycle)
        }

        // Interval-aware expiry mapping
        assertEquals(12.0, RadarLearningEngine.inferExpiryHoursFromBucket("SOL|LONG|15M"), 1e-6)
        assertEquals(24.0, RadarLearningEngine.inferExpiryHoursFromBucket("SOL|LONG|1H"), 1e-6)
        assertEquals(48.0, RadarLearningEngine.inferExpiryHoursFromBucket("SOL|LONG|4H"), 1e-6)
        assertEquals(120.0, RadarLearningEngine.inferExpiryHoursFromBucket("SOL|LONG|1D"), 1e-6)
        assertEquals(336.0, RadarLearningEngine.inferExpiryHoursFromBucket("SOL|LONG|1W"), 1e-6)
        assertEquals(36.0, RadarLearningEngine.inferExpiryHoursFromBucket("EARLY_IGNITION"), 1e-6)

        // Intra-period SL hits BEFORE TP when bar low breached SL even if live close recovered above TP
        val now = 1_765_000_000_000L
        val ep = RadarEpisode(
            episodeKey = "SOLUSDT|LONG|4H",
            symbol = "SOLUSDT",
            direction = SignalDirection.LONG,
            bucket = "EARLY_IGNITION",
            entryPrice = 100.0,
            scoreAtEntry = 76.0,
            atrPctAtEntry = 2.0,
            featuresCsv = List(10) { "0.1" }.joinToString(","),
            openedAtMs = now - 3_600_000L,
            targetPrice = 105.0,
            tp2Price = 109.0,
            stopPrice = 96.0
        )
        val (resolved, _) = RadarLearningEngine.resolveAndSelfLearn(
            openEpisodes = listOf(ep),
            livePriceMap = mapOf("SOLUSDT" to 107.0),
            currentModel = RadarLearningEngine.defaultModelState(),
            nowMs = now,
            minResolvedForUpdate = 10,
            barExtremesMap = mapOf("SOLUSDT" to (95.0 to 108.0))
        )
        assertEquals(1, resolved.size)
        assertEquals("MISS", resolved[0].outcome)
        assertEquals("SL_HIT", resolved[0].resolutionReason)

        // Walk-forward Radar training preserves disjoint Val & Test splits
        val symMap = mapOf(
            "ALGOUSDT" to generateBars(320, 1.0, +0.0025, intervalSec = 14400L),
            "BETAUSDT" to generateBars(320, 2.0, -0.0022, intervalSec = 14400L)
        )
        val trained = RadarLearningEngine.trainWalkForward(symMap, symMap["ALGOUSDT"])
        assertTrue(trained.metrics.purgedSplitVerified)
        assertTrue(trained.metrics.validationSamples > 0)
        assertTrue(trained.metrics.testSamples > 0)
        assertTrue(trained.metrics.totalSamples > trained.metrics.validationSamples + trained.metrics.testSamples)
        assertEquals("INSUFFICIENT_VALIDATION", trained.metrics.validationStatus)
        assertFalse(trained.metrics.championPromoted)
    }
}

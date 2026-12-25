package com.stormsignal.app

import com.stormsignal.app.data.network.MarketDataRepository
import com.stormsignal.app.domain.engine.PriceActionIchimokuAnalyzer
import com.stormsignal.app.domain.engine.RadarLearningEngine
import com.stormsignal.app.domain.engine.SameEngineBacktestEngine
import com.stormsignal.app.domain.engine.StormRegistries
import com.stormsignal.app.domain.engine.StrictIndicatorMath
import com.stormsignal.app.domain.engine.StrictPriceActionIchimoku
import com.stormsignal.app.domain.engine.TechnicalBrainEngine
import com.stormsignal.app.domain.engine.TechnicalIntelligenceEngine
import com.stormsignal.app.domain.model.Candle
import com.stormsignal.app.domain.model.DataQualityStatus
import com.stormsignal.app.domain.model.EntryReadinessStatus
import com.stormsignal.app.domain.model.IndicatorValidityStatus
import com.stormsignal.app.domain.model.MtfDecisionStatus
import com.stormsignal.app.domain.model.PumpDumpPhase
import com.stormsignal.app.domain.model.SignalDirection
import com.stormsignal.app.domain.model.TechnicalDirection
import com.stormsignal.app.domain.model.ValidationGateStatus
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class Ultra50xIntelligenceTest {

    private fun makeTrendBars(
        count: Int,
        startPrice: Double = 100.0,
        stepPct: Double = 0.004,
        intervalSec: Long = 3600L,
        volume: Double = 1000.0
    ): List<Candle> {
        val out = ArrayList<Candle>(count)
        var p = startPrice
        val baseTime = 1_700_000_000L
        for (i in 0 until count) {
            val open = p
            val wave = if (i % 5 == 0) -stepPct * 0.35 else stepPct
            val close = (open * (1.0 + wave)).coerceAtLeast(0.01)
            val high = maxOf(open, close) * 1.003
            val low = minOf(open, close) * 0.997
            out.add(Candle(baseTime + i * intervalSec, open, high, low, close, volume * (1.0 + (i % 3) * 0.2)))
            p = close
        }
        return out
    }

    @Test
    fun strictIndicators_neverEmitFakeDefaults_onShortSeries() {
        val shortBars = makeTrendBars(10)
        val shortCloses = shortBars.map { it.close }

        assertNull(StrictIndicatorMath.ema(shortCloses, 200).value)
        assertEquals(IndicatorValidityStatus.INSUFFICIENT_BARS, StrictIndicatorMath.ema(shortCloses, 200).status)
        assertNull(StrictIndicatorMath.ema(shortCloses, 50).value)
        assertNull(StrictIndicatorMath.rsi(shortCloses, 14).value)
        assertNull(StrictIndicatorMath.tsi(shortCloses, 25, 13).value)
        assertNull(StrictIndicatorMath.cci(shortBars, 20).value)
        assertNull(StrictIndicatorMath.cmf(shortBars, 20).value)
        assertNull(StrictIndicatorMath.mfi(shortBars, 14).value)
        assertNull(StrictIndicatorMath.relativeVolume(shortBars, 20).value)
        assertNull(StrictIndicatorMath.efficiencyRatio(shortCloses, 14).value)
        assertNull(StrictIndicatorMath.choppinessIndex(shortBars, 14).value)
        assertNull(StrictIndicatorMath.ppo(shortCloses, 12, 26, 9).value)
    }

    @Test
    fun strictIndicators_rejectNaNAndComputeRealEma200() {
        val bars = makeTrendBars(250, stepPct = 0.002)
        val closes = bars.map { it.close }
        val ema200 = StrictIndicatorMath.ema(closes, 200)
        assertTrue(ema200.isValid)
        assertNotNull(ema200.value)

        val poisoned = closes.toMutableList()
        poisoned[100] = Double.NaN
        assertEquals(IndicatorValidityStatus.INVALID_INPUT, StrictIndicatorMath.ema(poisoned, 200).status)
        assertNull(StrictIndicatorMath.ema(poisoned, 200).value)
        assertEquals(IndicatorValidityStatus.INVALID_INPUT, StrictIndicatorMath.rsi(poisoned, 14).status)
        assertNull(StrictIndicatorMath.clampOrNull(Double.POSITIVE_INFINITY, 0.0, 100.0))
    }

    @Test
    fun strictIchimoku_enforcesExact78BarMinimum_andTrueShift26() {
        val shortBars = makeTrendBars(60, stepPct = 0.004)
        val shortRes = StrictPriceActionIchimoku.analyzeIchimokuStrict(shortBars, 1.0)
        assertFalse(shortRes.valid)
        assertEquals(IndicatorValidityStatus.INSUFFICIENT_BARS, shortRes.status)
        assertNull(shortRes.tenkan)
        assertNull(shortRes.kijun)

        val bullBars = makeTrendBars(120, stepPct = 0.005)
        val bullRes = StrictPriceActionIchimoku.analyzeIchimokuStrict(bullBars, 1.5)
        assertTrue(bullRes.valid)
        assertTrue(bullRes.chikouValid)
        assertEquals("ABOVE", bullRes.priceVsCloud)

        val bearBars = makeTrendBars(120, startPrice = 500.0, stepPct = -0.005)
        val bearRes = StrictPriceActionIchimoku.analyzeIchimokuStrict(bearBars, 1.5)
        assertTrue(bearRes.valid)
        assertEquals("BELOW", bearRes.priceVsCloud)
    }

    @Test
    fun dataAuditor_countsAndStripsInvalidOhlcNaNNegativeVolumeAndDuplicates() {
        val repo = MarketDataRepository()
        val base = 1_700_000_000L
        val raw = listOf(
            Candle(base, 100.0, 105.0, 99.0, 103.0, 10.0),
            Candle(base, 100.0, 105.0, 99.0, 103.5, 11.0), // duplicate timestamp
            Candle(base + 3600, Double.NaN, 105.0, 99.0, 103.0, 10.0), // NaN
            Candle(base + 7200, 100.0, 105.0, 99.0, 103.0, -5.0), // negative volume
            Candle(base + 10800, 100.0, 95.0, 99.0, 98.0, 10.0), // high < open/low invalid OHLC
            Candle(base + 14400, 103.0, 106.0, 102.0, 105.0, 12.0)
        )
        val batch = repo.buildAuditedBatch("BTCUSDT", "BTCUSDT", "1h", "BINANCE", raw, nowSecOverride = base + 30_000L)
        assertEquals(1, batch.contract.nanOrInfCount)
        assertEquals(1, batch.contract.negativeVolumeCount)
        assertEquals(1, batch.contract.rejectedInvalidOhlcCount)
        assertEquals(1, batch.contract.duplicateTimestampsRemoved)
        assertEquals(2, batch.closedBars.size)
    }

    @Test
    fun technicalReport_reportsInsufficientDataAndUnknownBtcWhenMissing() {
        val tiny = makeTrendBars(12)
        val rep = TechnicalIntelligenceEngine.analyzeReport("ETHUSDT", "4h", tiny, btcClosedBars = null)
        assertEquals(TechnicalDirection.INSUFFICIENT_DATA, rep.direction)
        assertEquals(DataQualityStatus.INSUFFICIENT_DATA, rep.dataQuality)
        assertEquals(EntryReadinessStatus.INSUFFICIENT_DATA, rep.entryPlan.status)
        assertEquals("UNKNOWN", rep.btcAlignment.status)
        assertNull(rep.btcAlignment.correlation)

        val normal = makeTrendBars(210, stepPct = 0.003)
        val repNoBtc = TechnicalIntelligenceEngine.analyzeReport("ETHUSDT", "4h", normal, btcClosedBars = null)
        assertEquals("UNKNOWN", repNoBtc.btcAlignment.status)
        assertNull(repNoBtc.btcAlignment.correlation)
        assertEquals(5, repNoBtc.pillars.size)
        assertEquals(IndicatorValidityStatus.VALID, repNoBtc.indicatorValidity["EMA200"])
    }

    @Test
    fun multiTimeframeMatrix_enforces4hDiscoveryAnd1dRejectionOnConflict() {
        val bull = makeTrendBars(220, stepPct = 0.004)
        val bear = makeTrendBars(220, startPrice = 500.0, stepPct = -0.004)

        val conflictDecision = TechnicalIntelligenceEngine.evaluateMultiTimeframe(
            mapOf("15m" to bull, "1h" to bull, "4h" to bull, "1d" to bear, "1w" to bear)
        )
        assertEquals(MtfDecisionStatus.REJECTED, conflictDecision.status)
        assertTrue(conflictDecision.rejectReasonsFa.isNotEmpty())
        assertTrue(conflictDecision.conflictsFa.isNotEmpty())

        val alignedDecision = TechnicalIntelligenceEngine.evaluateMultiTimeframe(
            mapOf("15m" to bull, "1h" to bull, "4h" to bull, "1d" to bull, "1w" to bull)
        )
        assertTrue(
            alignedDecision.status == MtfDecisionStatus.CONFIRMED ||
                alignedDecision.status == MtfDecisionStatus.WAIT_CONFLICT
        )
        assertEquals(5, alignedDecision.opinions.size)
    }

    @Test
    fun pumpDumpClassifier_flagsOverextendedParabolicMove_andBacktestEnforcesGate() {
        val normal = makeTrendBars(120, stepPct = 0.001).toMutableList()
        var p = normal.last().close
        val baseT = normal.last().timeSec
        for (i in 1..6) {
            val open = p
            val close = p * 1.045
            normal.add(Candle(baseT + i * 3600L, open, close * 1.005, open * 0.998, close, 5000.0))
            p = close
        }
        val rep = TechnicalIntelligenceEngine.analyzeReport("SOLUSDT", "4h", normal)
        assertTrue(
            rep.pumpDumpPhase == PumpDumpPhase.OVEREXTENDED ||
                rep.pumpDumpPhase == PumpDumpPhase.REVERSAL_RISK ||
                rep.pumpDumpPhase == PumpDumpPhase.ACTIVE_PUMP
        )

        val bt = SameEngineBacktestEngine.run("BTCUSDT", "1h", makeTrendBars(180, stepPct = 0.002))
        assertEquals(ValidationGateStatus.INSUFFICIENT_VALIDATION, bt.validationStatus)
        assertTrue(bt.insufficientReasonFa.isNotBlank())
    }

    @Test
    fun registries_haveConsistentWeightsAndExclusions() {
        val weightSum = StormRegistries.PILLAR_WEIGHTS.values.sum()
        assertTrue(abs(weightSum - 1.0) < 1e-9)
        assertTrue(StormRegistries.isExcludedBase("USDC"))
        assertTrue(StormRegistries.isExcludedBase("ETHUP"))
        assertFalse(StormRegistries.isExcludedBase("SOL"))
        assertEquals(5, StormRegistries.ORDERED_TIMEFRAME_CODES.size)
    }

    @Test
    fun multiFoldRollingBacktest_buildsMultipleNonOverlappingPurgedFolds() {
        val windows = SameEngineBacktestEngine.buildRollingFolds(
            totalBars = 420,
            warmupBars = 80,
            purgeBars = 5,
            trainFraction = 0.60,
            requestedFolds = 3
        )
        assertEquals(3, windows.size)
        for (i in windows.indices) {
            val w = windows[i]
            assertEquals(5, w.oosStartIndex - w.trainEndIndex)
            assertTrue(w.oosEndIndex > w.oosStartIndex)
            if (i > 0) {
                assertTrue(w.oosStartIndex >= windows[i - 1].oosEndIndex)
            }
        }

        val report = SameEngineBacktestEngine.run(
            symbol = "BTCUSDT",
            timeframe = "1h",
            closedBars = makeTrendBars(420, stepPct = 0.0025),
            targetFolds = 3
        )
        assertEquals(3, report.walkForwardFolds)
        assertEquals(3, report.folds.size)
        assertEquals(ValidationGateStatus.INSUFFICIENT_VALIDATION, report.validationStatus)
        assertTrue(report.folds.all { it.purgeBars == 5 })
    }

    @Test
    fun mainTechnicalEngine_neverShortensEma200_andMatchesExact200BarEmaWhenValid() {
        for (len in listOf(120, 180, 199)) {
            val bars = makeTrendBars(len, stepPct = 0.003)
            val tech = TechnicalBrainEngine.analyze(bars)
            assertFalse("ema200Valid must be false for $len bars", tech.ema200Valid)
            assertTrue("ema200 must be NaN for $len bars", tech.ema200.isNaN())
            assertTrue("ema200Series must be empty for $len bars", tech.ema200Series.isEmpty())
            assertTrue("score0To10 must stay finite for $len bars", tech.score0To10.isFinite())
            val detail = tech.engineById("trend_ema_ribbon")?.detailFa.orEmpty()
            assertTrue("EMA ribbon detail must report missing EMA200 for $len bars", detail.contains("EMA200: ناکافی"))

            val tf = TechnicalBrainEngine.evaluateTimeframe("4h", bars)
            assertTrue(tf.available)
            assertTrue(tf.trendStrength.isFinite() && tf.trendStrength in 0.0..1.0)

            val radar = RadarLearningEngine.scoreLatest(bars, RadarLearningEngine.defaultModelState(), btcTrend = 0.0)
            assertEquals("x1 must rely solely on BTC trend (0.0) when <200 bars", 0.0, radar.features[1], 1e-9)
            assertTrue(radar.pumpProb.isFinite() && radar.dumpProb.isFinite())
        }

        for (len in listOf(200, 220)) {
            val bars = makeTrendBars(len, stepPct = 0.003)
            val tech = TechnicalBrainEngine.analyze(bars)
            val expectedEma200 = requireNotNull(StrictIndicatorMath.ema(bars.map { it.close }, 200).value)
            assertTrue("ema200Valid must be true for $len bars", tech.ema200Valid)
            assertEquals(len, tech.ema200Series.size)
            assertEquals(expectedEma200, tech.ema200, 1e-9)
            assertEquals(expectedEma200, tech.ema200Series.last(), 1e-9)
            assertTrue(tech.engineById("trend_ema_ribbon")?.detailFa.orEmpty().contains("EMA20/50/200"))

            val tf = TechnicalBrainEngine.evaluateTimeframe("4h", bars)
            assertTrue(tf.available)
            assertTrue(tf.trendStrength.isFinite() && tf.trendStrength in 0.0..1.0)

            val radar = RadarLearningEngine.scoreLatest(bars, RadarLearningEngine.defaultModelState(), btcTrend = 0.0)
            assertTrue("x1 should reflect real coin EMA200 distance when >=200 bars", abs(radar.features[1]) > 1e-4)
        }
    }

    @Test
    fun strictIndicatorMigration_noFabricatedNeutralFallbacksInMainEngine() {
        // 1. Short 32-bar series: TSI(25,13) needs 38 bars -> INSUFFICIENT_BARS / NaN (never 0.0)
        val short32 = makeTrendBars(32, stepPct = 0.003)
        val techShort = TechnicalBrainEngine.analyze(short32)
        assertEquals(IndicatorValidityStatus.INSUFFICIENT_BARS, techShort.indicatorValidity["TSI"])
        assertTrue(techShort.tsi.isNaN())
        assertTrue(techShort.engineById("momentum_rsi_multi_div")?.detailFa.orEmpty().contains("TSI=—"))
        assertTrue(techShort.score0To10.isFinite())

        // 2. Zero-volume bars: CMF20, MFI14, RVOL20 -> ZERO_DENOMINATOR / NaN (never 0.0 / 50.0 / 1.0)
        val zeroVolBars = makeTrendBars(60, stepPct = 0.002, volume = 0.0)
        val techZeroVol = TechnicalBrainEngine.analyze(zeroVolBars)
        assertEquals(IndicatorValidityStatus.ZERO_DENOMINATOR, techZeroVol.indicatorValidity["CMF20"])
        assertEquals(IndicatorValidityStatus.ZERO_DENOMINATOR, techZeroVol.indicatorValidity["MFI14"])
        assertEquals(IndicatorValidityStatus.ZERO_DENOMINATOR, techZeroVol.indicatorValidity["RVOL20"])
        assertTrue(techZeroVol.cmf20.isNaN())
        assertTrue(techZeroVol.mfi14.isNaN())
        assertTrue(techZeroVol.rvol.isNaN())
        val ofDetail = techZeroVol.engineById("orderflow_delta_volume")?.detailFa.orEmpty()
        assertTrue(ofDetail.contains("CMF=—") && ofDetail.contains("RVOL=—"))
        assertTrue(techZeroVol.score0To10.isFinite())

        // 3. Flat constant-price bars: ER14 & CHOP14 -> ZERO_DENOMINATOR / NaN (never 0.5 / 50.0)
        val baseT = 1_700_000_000L
        val flatBars = List(60) { i -> Candle(baseT + i * 3600L, 100.0, 100.0, 100.0, 100.0, 500.0) }
        val techFlat = TechnicalBrainEngine.analyze(flatBars)
        assertEquals(IndicatorValidityStatus.ZERO_DENOMINATOR, techFlat.indicatorValidity["ER14"])
        assertEquals(IndicatorValidityStatus.ZERO_DENOMINATOR, techFlat.indicatorValidity["CHOP14"])
        assertTrue(techFlat.priceAction.efficiencyRatio.isNaN())
        assertTrue(techFlat.priceAction.choppinessIndex.isNaN())
        assertTrue(techFlat.priceAction.summaryFa.contains("ER=—"))
        assertTrue(techFlat.score0To10.isFinite())

        // 4. clampOrNull never turns NaN/Infinity into midpoint
        assertNull(StrictIndicatorMath.clampOrNull(Double.NaN, -1.0, 1.0))
        assertNull(StrictIndicatorMath.clampOrNull(Double.NEGATIVE_INFINITY, 0.0, 100.0))

        // 5. Normal 220-bar series: all core strict indicators are VALID
        val normal = makeTrendBars(220, stepPct = 0.003)
        val techNorm = TechnicalBrainEngine.analyze(normal)
        for (key in listOf("EMA200", "RSI14", "TSI", "UO", "CMF20", "MFI14", "RVOL20", "ER14", "CHOP14", "ICHIMOKU")) {
            assertEquals("$key must be VALID on 220 normal bars", IndicatorValidityStatus.VALID, techNorm.indicatorValidity[key])
        }
    }

    @Test
    fun strictIchimoku_wiredIntoMainDecisionPath() {
        // 1) Insufficient history (< 78 closed bars): invalid, UNKNOWN cloud, excluded from Engine #14 weight, fail-closed NEUTRAL
        val shortBars = makeTrendBars(60, stepPct = 0.005)
        val shortTech = TechnicalBrainEngine.analyze(shortBars)
        assertFalse("Ichimoku must be invalid on 60 bars", shortTech.ichimoku.valid)
        assertEquals(IndicatorValidityStatus.INSUFFICIENT_BARS, shortTech.indicatorValidity["ICHIMOKU"])
        assertEquals("UNKNOWN", shortTech.ichimoku.priceVsCloud)
        assertTrue("score0To10 must be NaN when Ichimoku is invalid", shortTech.ichimoku.score0To10.isNaN())
        assertTrue("kijunDistAtr must be NaN when Ichimoku is invalid", shortTech.ichimoku.kijunDistAtr.isNaN())
        assertTrue("Overlay series must be empty when < 78 bars", shortTech.ichimoku.spanASeries.isEmpty())
        assertTrue("Technical score must stay finite when Ichimoku is excluded", shortTech.score0To10.isFinite())
        assertEquals("Main technical brain must remain NEUTRAL without strict Ichimoku", SignalDirection.NEUTRAL, shortTech.direction)
        val shortIchiEngine = requireNotNull(shortTech.engines.firstOrNull { it.id == "ichimoku_kinko_hyo" })
        assertEquals("Engine #14 must carry zero weight when invalid", 0.0, shortIchiEngine.confidence, 1e-12)

        val (legacySigned, legacySnap) = PriceActionIchimokuAnalyzer.analyzeIchimoku(shortBars, 1.0)
        assertTrue("Legacy analyzeIchimoku must delegate to strict and return NaN on < 78 bars", legacySigned.isNaN())
        assertFalse("Legacy analyzeIchimoku must mark valid = false on < 78 bars", legacySnap.valid)
        assertEquals("UNKNOWN", legacySnap.priceVsCloud)

        // 2) Full history (>= 78 bars): TechnicalBrainResult.ichimoku & Engine #14 must match StrictPriceActionIchimoku identically
        val longBars = makeTrendBars(120, stepPct = 0.004)
        val longTech = TechnicalBrainEngine.analyze(longBars)
        val strictAtr = StrictIndicatorMath.atr(longBars, 14).value
        val strictDirect = StrictPriceActionIchimoku.analyzeIchimokuStrict(longBars, strictAtr)
        assertTrue(strictDirect.valid)
        assertTrue(longTech.ichimoku.valid)
        assertEquals(IndicatorValidityStatus.VALID, longTech.indicatorValidity["ICHIMOKU"])
        assertEquals(strictDirect.priceVsCloud, longTech.ichimoku.priceVsCloud)
        assertEquals(requireNotNull(strictDirect.tenkan), longTech.ichimoku.tenkan, 1e-9)
        assertEquals(requireNotNull(strictDirect.kijun), longTech.ichimoku.kijun, 1e-9)
        assertEquals(requireNotNull(strictDirect.spanA), longTech.ichimoku.spanA, 1e-9)
        assertEquals(requireNotNull(strictDirect.spanB), longTech.ichimoku.spanB, 1e-9)
        assertEquals(strictDirect.chikouOpenSpace == true, longTech.ichimoku.chikouOpenSpace)
        assertEquals(longBars.size, longTech.ichimoku.spanASeries.size)
        assertTrue("First 77 bars of shifted Span B must be NaN (never shortened or zero-filled)", longTech.ichimoku.spanBSeries.take(77).all { it.isNaN() })
        assertTrue("Bar 77 of shifted Span B must be finite", longTech.ichimoku.spanBSeries[77].isFinite())
        val longIchiEngine = requireNotNull(longTech.engines.firstOrNull { it.id == "ichimoku_kinko_hyo" })
        assertEquals(requireNotNull(strictDirect.signedSignal), longIchiEngine.signedSignal, 1e-9)
        assertEquals(1.30, longIchiEngine.confidence, 1e-12)
    }

    @Test
    fun radarConsensusHistoricalIntegrityHardening_verified() {
        // 2.3 Registry weekly fetch limit >= 260 (never legacy 120)
        assertEquals(260, StormRegistries.specFor("1w").fetchLimit)
        assertEquals(300, StormRegistries.specFor("4h").fetchLimit)
        assertEquals(300, StormRegistries.specFor("1d").fetchLimit)

        val bars = makeTrendBars(120, stepPct = 0.004)
        val ticker = com.stormsignal.app.domain.model.MarketTicker(
            symbol = "TESTUSDT",
            baseAsset = "TEST",
            price = bars.last().close,
            change24hPct = 3.5,
            high24h = bars.last().high,
            low24h = bars.last().low,
            quoteVolume24h = 25_000_000.0,
            source = "BINANCE"
        )
        val tech = TechnicalBrainEngine.analyze(bars)

        // 2.4 Missing DataContract must fail closed (never fabricate 0.94/0.78)
        val missingContractAudit = com.stormsignal.app.domain.engine.StormRadarEngine.evaluateGenesisAudit(
            closed = bars,
            tech = tech,
            interval = "4h",
            source = "BINANCE",
            candidateDir = SignalDirection.LONG,
            btcClosed = bars,
            ticker = ticker,
            realContract = null
        )
        assertEquals(com.stormsignal.app.domain.model.GenesisApprovalStatus.UNKNOWN, missingContractAudit.approvalStatus)
        assertTrue(missingContractAudit.reasonCodes.contains("MISSING_DATA_CONTRACT"))

        // 2.2 Real DataContract present, but missing 1D confirmation => UNKNOWN / never APPROVED
        val realContract = com.stormsignal.app.domain.model.DataContract(
            source = "BINANCE",
            interval = "4h",
            rawBars = bars.size,
            closedBarsCount = bars.size,
            droppedFormingBar = false,
            missingBars = 0,
            monotonicOk = true,
            integrityScore = 1.0,
            fetchedAtMs = 1_765_000_000_000L
        )
        val missingDailyAudit = com.stormsignal.app.domain.engine.StormRadarEngine.evaluateGenesisAudit(
            closed = bars,
            tech = tech,
            interval = "4h",
            source = "BINANCE",
            candidateDir = SignalDirection.LONG,
            btcClosed = bars,
            ticker = ticker,
            mtfAlignments = listOf(com.stormsignal.app.domain.model.TimeframeAlignment("4h", SignalDirection.LONG, 0.8, "صعودی", 60.0, 26.0, true)),
            dailyClosedBars = null,
            realContract = realContract
        )
        assertTrue(missingDailyAudit.approvalStatus != com.stormsignal.app.domain.model.GenesisApprovalStatus.APPROVED)
        assertTrue(missingDailyAudit.reasonCodes.contains("MISSING_DAILY_CONFIRMATION"))

        // 3.1, 3.2, 3.3 Empty MTF => mtfAgreementRatio is NaN (not 0.5), Consensus stays uncalibrated, EV is heuristic
        val calHistModel = com.stormsignal.app.domain.engine.HistoricalBrainEngine.defaultModelState().copy(
            metrics = com.stormsignal.app.domain.engine.HistoricalBrainEngine.defaultModelState().metrics.copy(
                isCalibrated = true,
                validationStatus = "VALIDATED_PURGED_OOS",
                purgedSplitVerified = true
            )
        )
        val histEval = com.stormsignal.app.domain.engine.HistoricalBrainEngine.evaluate(bars, calHistModel, bars)
        val news = com.stormsignal.app.domain.model.NewsSnapshot(emptyList(), 50, "خنثی", 0.0, false, "NONE", 1_765_000_000_000L)
        val genEval = com.stormsignal.app.domain.engine.Genesis64Engine.evaluate(bars, tech, realContract, emptyList(), news, bars)
        val (consNoMtf, planNoMtf) = com.stormsignal.app.domain.engine.TriBrainConsensusEngine.buildConsensusAndPlan(
            tech = tech,
            genesis = genEval,
            historical = histEval,
            mtfAlignments = emptyList(),
            news = news
        )
        assertTrue("Empty MTF must report NaN instead of fabricated 0.5", consNoMtf.mtfAgreementRatio.isNaN())
        assertEquals(0, consNoMtf.mtfAvailableCount)
        assertFalse("Consensus must stay uncalibrated until independently validated", consNoMtf.isProbabilityCalibrated)
        assertFalse(planNoMtf.isProbabilityCalibrated)
        assertTrue(planNoMtf.evIsHeuristic)

        // 4.3 Default Historical baseline clears unverified stats and flags UNVALIDATED_BASELINE
        val base = com.stormsignal.app.domain.engine.HistoricalBrainEngine.defaultModelState()
        assertEquals("UNVALIDATED_BASELINE", base.metrics.validationStatus)
        assertEquals("UNVERIFIED_NONE", base.metrics.datasetProvenance)
        assertEquals(0, base.metrics.totalSamples)
        assertEquals(0, base.metrics.symbolsTrained)
        assertFalse(base.metrics.isCalibrated)
        assertFalse(base.metrics.championPromoted)
        assertFalse(base.isChampion)
        assertTrue(base.metrics.oosLongPrecision.isNaN())
        assertTrue(base.metrics.oosShortPrecision.isNaN())
        assertTrue(base.metrics.oosLongProfitFactor.isNaN())
        assertTrue(base.metrics.oosShortProfitFactor.isNaN())
        assertTrue(base.metrics.oosBalancedAccuracy.isNaN())
        assertTrue(base.metrics.brierScore.isNaN())

        // 4.1 Insufficient bars/purge gap fails closed as INSUFFICIENT_VALIDATION
        val tinyTrain = com.stormsignal.app.domain.engine.HistoricalBrainEngine.trainWalkForward(
            mapOf("SHORTUSDT" to makeTrendBars(90, stepPct = 0.002)),
            null,
            "TINY_TEST"
        )
        assertEquals("INSUFFICIENT_VALIDATION", tinyTrain.metrics.validationStatus)
        assertFalse(tinyTrain.metrics.championPromoted)
        assertFalse(tinyTrain.metrics.purgedSplitVerified)
        assertTrue(tinyTrain.metrics.oosLongPrecision.isNaN())
        assertTrue(tinyTrain.metrics.oosLongProfitFactor.isNaN())
    }

    @Test
    fun backtestAndRadarLearningIntegrity_verified() {
        val bars = makeTrendBars(240, stepPct = 0.0028)

        // 1. Simplified tech-only backtest explicitly disclaims it is NOT the full live pipeline
        val simpleBt = com.stormsignal.app.domain.engine.TechnicalBrainEngine.runWalkForwardBacktest(bars)
        assertEquals("SIMPLIFIED_TECH_ONLY", simpleBt.engineScope)
        assertFalse(simpleBt.isFullLivePipeline)
        assertTrue(simpleBt.disclaimerFa.isNotBlank())

        // 2. SameEngineBacktestEngine defaults to LIVE_TRI_BRAIN and discloses missing replay context
        val fullLiveBt = SameEngineBacktestEngine.run(
            symbol = "SOLUSDT",
            timeframe = "4h",
            closedBars = bars,
            targetFolds = 2
        )
        assertEquals(SameEngineBacktestEngine.MODE_LIVE_TRI_BRAIN, fullLiveBt.engineMode)
        assertTrue(fullLiveBt.engineScopeFa.contains("Technical"))
        assertTrue(fullLiveBt.engineScopeFa.contains("Consensus"))
        assertTrue(fullLiveBt.missingContextFa.contains("اخبار"))
        assertTrue(fullLiveBt.missingContextFa.contains("BTC"))
        assertEquals(ValidationGateStatus.INSUFFICIENT_VALIDATION, fullLiveBt.validationStatus)

        // 3. Explicit TECH_INTELLIGENCE_ONLY diagnostic mode remains clearly labeled
        val techOnlyBt = SameEngineBacktestEngine.run(
            symbol = "SOLUSDT",
            timeframe = "4h",
            closedBars = bars,
            targetFolds = 2,
            engineMode = SameEngineBacktestEngine.MODE_TECH_INTELLIGENCE_ONLY
        )
        assertEquals(SameEngineBacktestEngine.MODE_TECH_INTELLIGENCE_ONLY, techOnlyBt.engineMode)
        assertTrue(techOnlyBt.engineScopeFa.contains("TechnicalIntelligenceEngine"))

        // 4. Radar default baseline clears unverified 132-coin / 111,780-sample claims and PF < 1.50 status
        val radarBase = RadarLearningEngine.defaultModelState()
        assertEquals("UNVALIDATED-PRIOR-4H-V8", radarBase.version)
        assertEquals("UNVALIDATED_BASELINE", radarBase.metrics.validationStatus)
        assertEquals("UNVERIFIED_NONE", radarBase.metrics.datasetProvenance)
        assertEquals(0, radarBase.metrics.totalSamples)
        assertEquals(0, radarBase.metrics.symbolsTrained)
        assertFalse(radarBase.isChampion)
        assertFalse(radarBase.metrics.championPromoted)
        assertFalse(radarBase.metrics.isCalibrated)
        assertTrue(radarBase.metrics.oosPumpPrecision.isNaN())
        assertTrue(radarBase.metrics.oosDumpPrecision.isNaN())
        assertTrue(radarBase.metrics.oosPumpProfitFactor.isNaN())
        assertTrue(radarBase.metrics.oosDumpProfitFactor.isNaN())
        assertTrue(radarBase.metrics.brierScore.isNaN())
        assertTrue(radarBase.featureLifts.all { it.liftPct.isNaN() })

        // 5. Radar trainWalkForward fails closed on insufficient samples/purge gap
        val tinyRadar = RadarLearningEngine.trainWalkForward(
            mapOf("TINYUSDT" to makeTrendBars(95, stepPct = 0.002)),
            null
        )
        assertEquals("INSUFFICIENT_VALIDATION", tinyRadar.metrics.validationStatus)
        assertFalse(tinyRadar.metrics.championPromoted)
        assertFalse(tinyRadar.metrics.purgedSplitVerified)
        assertTrue(tinyRadar.metrics.oosPumpProfitFactor.isNaN())

        // 6. Self-learning checks data quality, direction isolation, symbol diversity, and timeframe separation
        val now = 1_765_000_000_000L
        val goodFeats = List(10) { if (it == 5) 0.9 else 0.2 }.joinToString(",")
        val badFeats = List(10) { "NaN" }.joinToString(",")

        // 6a. Mixed good LONG (no SHORT) with insufficient diversity (only 1 symbol) -> rejected for both directions
        val singleSymLong = (0 until 32).map { i ->
            com.stormsignal.app.domain.model.RadarEpisode(
                episodeKey = "SOLUSDT|LONG|4H|$i",
                symbol = "SOLUSDT",
                direction = com.stormsignal.app.domain.model.SignalDirection.LONG,
                bucket = "PRE_PUMP|4H",
                entryPrice = 100.0,
                scoreAtEntry = 72.0,
                atrPctAtEntry = 2.0,
                featuresCsv = if (i == 0) badFeats else goodFeats,
                openedAtMs = now - (40 - i) * 7_200_000L,
                targetPrice = 104.0,
                stopPrice = 96.0
            )
        }
        val (_, repDiv) = RadarLearningEngine.resolveAndSelfLearnDetailed(
            openEpisodes = singleSymLong,
            livePriceMap = mapOf("SOLUSDT" to 105.0),
            currentModel = radarBase,
            nowMs = now,
            minResolvedForUpdate = 30
        )
        assertFalse(repDiv.pumpUpdated)
        assertFalse(repDiv.dumpUpdated)
        assertEquals(1, repDiv.rejectedDataQualityCount)
        assertTrue(repDiv.pumpReasonFa.contains("تنوع نماد"))
    }

    @Test
    fun fullMarketAutoScan_completesAllBatchesWithBoundedRetriesAndSafeCancel() = kotlinx.coroutines.runBlocking {
        val repo = com.stormsignal.app.data.network.MarketDataRepository()
        val engine = com.stormsignal.app.domain.engine.StormRadarEngine(repo)
        val hist = com.stormsignal.app.domain.engine.HistoricalBrainEngine.defaultModelState()
        val radar = RadarLearningEngine.defaultModelState()
        val fullBars = makeTrendBars(220, stepPct = 0.0022)
        val shortBars = makeTrendBars(20, stepPct = 0.002)

        fun makeBatch(sym: String, tf: String, bars: List<Candle>) = com.stormsignal.app.domain.model.CandleBatch(
            requestedSymbol = sym,
            canonicalSymbol = sym,
            interval = tf,
            source = "TEST",
            bars = bars,
            closedBars = bars,
            formingBar = null,
            contract = com.stormsignal.app.domain.model.DataContract(
                source = "TEST",
                interval = tf,
                rawBars = bars.size,
                closedBarsCount = bars.size,
                droppedFormingBar = false,
                missingBars = 0,
                monotonicOk = true,
                integrityScore = 0.98,
                fetchedAtMs = System.currentTimeMillis()
            )
        )

        val tickers = listOf(
            com.stormsignal.app.domain.model.MarketTicker("AAAUSDT", "AAA", 10.0, 4.5, 11.0, 9.5, 5_000_000.0, "TEST"),
            com.stormsignal.app.domain.model.MarketTicker("BBBUSDT", "BBB", 20.0, 3.2, 21.0, 19.0, 4_000_000.0, "TEST"),
            com.stormsignal.app.domain.model.MarketTicker("CCCUSDT", "CCC", 15.0, 2.1, 16.0, 14.0, 3_500_000.0, "TEST"),
            com.stormsignal.app.domain.model.MarketTicker("FAILUSDT", "FAIL", 8.0, 1.5, 9.0, 7.5, 3_000_000.0, "TEST"),
            com.stormsignal.app.domain.model.MarketTicker("SHORTUSDT", "SHORT", 5.0, 1.0, 6.0, 4.5, 2_500_000.0, "TEST")
        )

        val fetchAttempts = java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.atomic.AtomicInteger>()
        val progressEvents = mutableListOf<com.stormsignal.app.domain.model.RadarScanProgress>()

        val output = engine.runLiveScanCore(
            radarModel = radar,
            histModel = hist,
            interval = "4h",
            excludeMajors = true,
            batchSize = 2,
            mtfTimeframes = listOf("4h", "1d"),
            interBatchDelayMs = 0L,
            scanAllEligible = true,
            maxRetriesPerSymbol = 2,
            onProgress = { progressEvents.add(it) },
            fetchTickers = { tickers },
            fetchCandles = { sym, tf, _, _, _ ->
                if (tf == "4h") {
                    fetchAttempts.computeIfAbsent(sym) { java.util.concurrent.atomic.AtomicInteger(0) }.incrementAndGet()
                }
                when (sym) {
                    "FAILUSDT" -> throw RuntimeException("Simulated transient network failure")
                    "SHORTUSDT" -> makeBatch(sym, tf, shortBars)
                    else -> makeBatch(sym, tf, fullBars)
                }
            }
        )

        // All 3 healthy symbols completed across multiple batches (batchSize=2)
        assertEquals(5, output.deepTargetsCount)
        assertEquals(3, output.totalTickersScanned)
        assertEquals(setOf("AAAUSDT", "BBBUSDT", "CCCUSDT"), output.candidates.map { it.symbol }.toSet())
        // BTC fetched exactly once and reused
        assertEquals(1, fetchAttempts["BTCUSDT"]?.get() ?: 0)
        // Transiently failing symbol bounded to maxRetriesPerSymbol (2), never infinite loop
        assertEquals(2, fetchAttempts["FAILUSDT"]?.get() ?: 0)
        // Insufficient bars skipped on first attempt without wasting retries
        assertEquals(1, fetchAttempts["SHORTUSDT"]?.get() ?: 0)
        assertEquals(2, output.failedOrSkippedCount)
        assertEquals(0, output.coverageStats.pending)
        assertEquals(1, output.coverageStats.failed)
        assertEquals(1, output.coverageStats.skipped)
        // Progress sequence starts running and ends cleanly stopped at processed == total
        assertTrue(progressEvents.size >= 4)
        assertTrue(progressEvents.first().isRunning)
        assertFalse(progressEvents.last().isRunning)
        assertEquals(5, progressEvents.last().processed)
        assertEquals(0, progressEvents.last().pending)

        // Cancellation safety: cancelling mid-sweep throws CancellationException cleanly
        val cancelCounter = java.util.concurrent.atomic.AtomicInteger(0)
        var cancelledThrown = false
        val job = launch {
            try {
                engine.runLiveScanCore(
                    radarModel = radar,
                    histModel = hist,
                    interval = "4h",
                    excludeMajors = true,
                    batchSize = 1,
                    mtfTimeframes = listOf("4h"),
                    interBatchDelayMs = 200L,
                    scanAllEligible = true,
                    fetchTickers = { tickers },
                    fetchCandles = { sym, tf, _, _, _ ->
                        cancelCounter.incrementAndGet()
                        kotlinx.coroutines.delay(150L)
                        makeBatch(sym, tf, fullBars)
                    }
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                cancelledThrown = true
                throw e
            }
        }
        kotlinx.coroutines.delay(180L)
        job.cancel()
        job.join()
        assertTrue(cancelledThrown)
        assertTrue(cancelCounter.get() < tickers.size + 1)
    }

    @Test
    fun historicalBrainPerTimeframeValidationAndConsensusNormalization_verified() {
        val histEngine = com.stormsignal.app.domain.engine.HistoricalBrainEngine
        assertEquals(listOf("15m", "1h", "4h", "1d", "1w"), histEngine.SUPPORTED_TIMEFRAMES)

        // Every timeframe baseline has zero fabricated regimes and is unvalidated
        histEngine.SUPPORTED_TIMEFRAMES.forEach { tf ->
            val base = histEngine.defaultModelState(tf)
            assertEquals(tf, base.timeframe)
            assertTrue("Baseline for $tf must have empty regimes", base.regimes.isEmpty())
            assertFalse("Baseline for $tf must not be validated", histEngine.isValidatedForTimeframe(base, tf))
        }

        // Validated 1d model MUST be rejected when evaluated on 4h (cross-timeframe mismatch)
        val valid1dBase = histEngine.defaultModelState("1d")
        val valid1d = valid1dBase.copy(
            metrics = valid1dBase.metrics.copy(
                validationStatus = "VALIDATED_PURGED_OOS",
                purgedSplitVerified = true,
                oosTradeCount = 400,
                oosLongTradeCount = 200,
                oosShortTradeCount = 200,
                oosLongProfitFactor = 1.65,
                oosShortProfitFactor = 1.65
            )
        )
        assertTrue(histEngine.isValidatedForTimeframe(valid1d, "1d"))
        assertFalse(histEngine.isValidatedForTimeframe(valid1d, "4h"))

        val bars = makeTrendBars(200, stepPct = 0.0045)
        val crossEval = histEngine.evaluate(bars, valid1d, bars, interval = "4h")
        assertEquals("INSUFFICIENT_VALIDATION", crossEval.validationStatus)
        assertFalse(crossEval.isParticipatingInConsensus)
        assertEquals(SignalDirection.NEUTRAL, crossEval.direction)
        assertTrue(crossEval.longProb.isNaN() && crossEval.shortProb.isNaN() && crossEval.confidence.isNaN())

        val matchingEval = histEngine.evaluate(bars, valid1d, bars, interval = "1d")
        assertEquals("VALIDATED_PURGED_OOS", matchingEval.validationStatus)
        assertTrue(matchingEval.isParticipatingInConsensus)
        assertTrue(matchingEval.longProb.isFinite() && matchingEval.shortProb.isFinite())

        // TriBrainConsensusEngine: excluded Historical => 50/50/0 with 2-of-2; validated => 35/35/30
        val tech = TechnicalBrainEngine.analyze(bars)
        val contract = com.stormsignal.app.domain.model.DataContract(
            source = "BINANCE",
            interval = "4h",
            rawBars = bars.size,
            closedBarsCount = bars.size,
            droppedFormingBar = false,
            missingBars = 0,
            monotonicOk = true,
            integrityScore = 1.0,
            fetchedAtMs = 1_765_000_000_000L
        )
        val news = com.stormsignal.app.domain.model.NewsSnapshot(emptyList(), 50, "خنثی", 0.0, false, "NONE", 1_765_000_000_000L)
        val bullMtf = listOf("15m", "1h", "4h", "1d").map {
            com.stormsignal.app.domain.model.TimeframeAlignment(it, SignalDirection.LONG, 0.85, "صعودی", 66.0, 29.0, true)
        }
        val genesis = com.stormsignal.app.domain.engine.Genesis64Engine.evaluate(bars, tech, contract, bullMtf, news, bars)

        val (consExcluded, _) = com.stormsignal.app.domain.engine.TriBrainConsensusEngine.buildConsensusAndPlan(
            tech = tech,
            genesis = genesis,
            historical = crossEval,
            mtfAlignments = bullMtf,
            news = news
        )
        assertEquals(0.50, consExcluded.technicalWeight, 1e-6)
        assertEquals(0.50, consExcluded.genesisWeight, 1e-6)
        assertEquals(0.00, consExcluded.historicalWeight, 1e-6)
        assertEquals(SignalDirection.LONG, consExcluded.direction)

        val (consIncluded, _) = com.stormsignal.app.domain.engine.TriBrainConsensusEngine.buildConsensusAndPlan(
            tech = tech,
            genesis = genesis,
            historical = matchingEval,
            mtfAlignments = bullMtf,
            news = news
        )
        assertEquals(0.35, consIncluded.technicalWeight, 1e-6)
        assertEquals(0.35, consIncluded.genesisWeight, 1e-6)
        assertEquals(0.30, consIncluded.historicalWeight, 1e-6)

        // Compare challenger vs champion ignores a cross-timeframe champion as baseline
        val valid4h = valid1d.copy(
            timeframe = "4h",
            metrics = valid1d.metrics.copy(
                validationSamples = 40,
                validationTradeCount = 24,
                validationLongProfitFactor = 1.60,
                validationShortProfitFactor = 1.55,
                validationBalancedAccuracy = 0.62,
                validationBrier = 0.19,
                validationNetExpectancyPct = 0.45,
                testSamples = 40,
                oosLongProfitFactor = 1.60,
                oosShortProfitFactor = 1.55,
                oosBalancedAccuracy = 0.62,
                brierScore = 0.19,
                calibrationErrorEce = 0.04,
                oosNetExpectancyPct = 0.45
            )
        )
        val betterChampion1d = valid1d.copy(
            metrics = valid1d.metrics.copy(
                validationSamples = 80,
                validationTradeCount = 40,
                validationLongProfitFactor = 3.0,
                validationShortProfitFactor = 3.0,
                validationBalancedAccuracy = 0.90,
                validationBrier = 0.05,
                validationNetExpectancyPct = 1.5,
                testSamples = 80,
                oosLongProfitFactor = 3.0,
                oosShortProfitFactor = 3.0,
                oosBalancedAccuracy = 0.90,
                brierScore = 0.05,
                calibrationErrorEce = 0.01,
                oosNetExpectancyPct = 1.5
            )
        )
        val (promoted, reasonFa) = histEngine.compareChallengerVsChampion(champion = betterChampion1d, challenger = valid4h)
        assertTrue("Cross-timeframe champion must NOT block a valid 4h challenger", promoted)
        assertTrue("Reason should disclose replacing unvalidated baseline", reasonFa.contains("پایه"))
    }

    @Test
    fun genesisAvailabilityUtcLesson60AndTimeframeRiskScaling_verified() {
        val reg = com.stormsignal.app.domain.engine.GenesisLessonRegistry
        val prevAnalyzer = com.stormsignal.app.domain.engine.PreviousDayCandleAnalyzer
        val genEngine = com.stormsignal.app.domain.engine.Genesis64Engine

        // 1. Exact 24/7 crypto annualization factors (unknown fails closed as null)
        assertEquals(35_040.0, reg.periodsPerYearForTimeframe("15m")!!, 1e-6)
        assertEquals(8_760.0, reg.periodsPerYearForTimeframe("1h")!!, 1e-6)
        assertEquals(2_190.0, reg.periodsPerYearForTimeframe("4h")!!, 1e-6)
        assertEquals(365.0, reg.periodsPerYearForTimeframe("1d")!!, 1e-6)
        assertEquals(365.0 / 7.0, reg.periodsPerYearForTimeframe("1w")!!, 1e-6)
        assertNull(reg.periodsPerYearForTimeframe("3m"))
        assertNull(reg.periodsPerYearForTimeframe(""))

        // 2. PreviousDayCandleAnalyzer rejects non-UTC-midnight, duplicates, invalid OHLC, and forming candles
        val utcDay0 = 1_728_000_000L // exact 00:00 UTC
        val validDays = (0 until 5).map { d ->
            val o = 100.0 + d
            val c = o + 2.0
            Candle(utcDay0 + d * 86_400L, o, c + 1.0, o - 0.5, c, 1000.0)
        }
        val nowSec = utcDay0 + 5 * 86_400L + 3_600L

        val unaligned = validDays.map { it.copy(timeSec = it.timeSec + 3_600L) }
        assertFalse("Non-UTC-midnight daily candles must be rejected", prevAnalyzer.evaluate(unaligned, SignalDirection.LONG, nowSec).available)

        val duplicated = listOf(validDays[0], validDays[1], validDays[2], validDays[2], validDays[3], validDays[4])
        val dupCheck = prevAnalyzer.evaluate(duplicated, SignalDirection.LONG, nowSec)
        assertTrue(dupCheck.available)
        assertEquals("Latest non-duplicate valid day must be day 4", validDays[4].timeSec, dupCheck.completedDayTimeSec)

        // All-duplicated days -> fewer than 3 unique valid days -> unavailable
        val allDup = validDays.flatMap { listOf(it, it.copy(close = it.close + 0.1, high = it.high + 0.1)) }
        assertFalse("Fully duplicated UTC daily bars must fail closed", prevAnalyzer.evaluate(allDup, SignalDirection.LONG, nowSec).available)

        val okPrev = prevAnalyzer.evaluate(validDays, SignalDirection.LONG, nowSec)
        assertTrue(okPrev.available)
        assertEquals(validDays.last().timeSec, okPrev.completedDayTimeSec)

        // 3. Missing daily bars, BTC, MTF, and news => lessons unavailable (NaN) with ZERO fallback in Lesson 60
        val bars = makeTrendBars(120, stepPct = 0.0025)
        val tech = TechnicalBrainEngine.analyze(bars)
        val contract4h = com.stormsignal.app.domain.model.DataContract(
            source = "BINANCE",
            interval = "4h",
            rawBars = bars.size,
            closedBarsCount = bars.size,
            droppedFormingBar = false,
            missingBars = 0,
            monotonicOk = true,
            integrityScore = 1.0,
            fetchedAtMs = nowSec * 1000L
        )
        val emptyNews = com.stormsignal.app.domain.model.NewsSnapshot(emptyList(), 50, "خنثی", 0.0, false, "NONE", nowSec * 1000L)
        val resMissing = genEngine.evaluate(
            closedBars = bars,
            tech = tech,
            contract = contract4h,
            mtfAlignments = emptyList(),
            news = emptyNews,
            btcBars = null,
            dailyClosedBars = null,
            nowSecOverride = nowSec
        )

        val l60Missing = resMissing.lessons.first { it.id == 60 }
        assertFalse("Lesson 60 MUST be unavailable without valid UTC daily bars", l60Missing.available)
        assertTrue("Lesson 60 MUST NOT substitute an intraday score", l60Missing.score0To10.isNaN())
        assertEquals(SignalDirection.NEUTRAL, l60Missing.stance)

        for (id in listOf(13, 41, 42, 43, 46, 47, 49, 50, 55, 56, 60)) {
            val l = resMissing.lessons.first { it.id == id }
            assertFalse("Lesson #$id must be unavailable when its source input is missing", l.available)
            assertTrue("Lesson #$id score must be NaN when unavailable", l.score0To10.isNaN())
        }
        assertEquals(resMissing.lessons.count { it.available }, resMissing.availableLessonCount)
        assertEquals(resMissing.lessons.count { !it.available }, resMissing.unavailableLessonCount)
        assertTrue(resMissing.unavailableLessonCount >= 11)
        assertTrue("No contextual lessons available => contextualScore0To10 must be NaN", resMissing.contextualScore0To10.isNaN())

        // Domain 8 directional average must match ONLY its available directional lessons (excluding Lesson 60)
        val d8 = resMissing.domains.first { it.id == "governance" }
        val expectedD8 = resMissing.lessons
            .filter { it.domainId == "governance" && it.isDirectional && it.available }
            .map { it.score0To10 }
            .average()
        assertEquals(expectedD8, d8.directionalAvg, 1e-9)

        // 4. Timeframe-aware Sharpe/Sortino scaling: 15m vs 1w differ, unsupported interval fails closed
        val res15m = genEngine.evaluate(bars, tech, contract4h.copy(interval = "15m"), emptyList(), emptyNews, null, validDays, nowSec)
        val res1w = genEngine.evaluate(bars, tech, contract4h.copy(interval = "1w"), emptyList(), emptyNews, null, validDays, nowSec)
        val resUnknown = genEngine.evaluate(bars, tech, contract4h.copy(interval = "3m"), emptyList(), emptyNews, null, validDays, nowSec)
        val l29_15m = res15m.lessons.first { it.id == 29 }
        val l29_1w = res1w.lessons.first { it.id == 29 }
        val l29_unk = resUnknown.lessons.first { it.id == 29 }
        assertTrue(l29_15m.available && l29_1w.available)
        assertTrue(l29_15m.metricText.contains("(15m)") && l29_1w.metricText.contains("(1w)"))
        assertTrue("15m and 1w annualized Sharpe strings must differ", l29_15m.metricText != l29_1w.metricText)
        assertFalse("Unsupported timeframe must fail closed for Lesson 29", l29_unk.available)
        assertTrue(l29_unk.score0To10.isNaN())

        // Valid UTC daily bars activate Lesson 60
        assertTrue(res1w.lessons.first { it.id == 60 }.available)
        assertTrue(res1w.lessons.first { it.id == 60 }.score0To10.isFinite())
    }

    @Test
    fun yahooMissingAndZeroVolume_failClosedAcrossAuditIndicatorsAndGenesis() {
        val repo = com.stormsignal.app.data.network.MarketDataRepository()
        val baseT = 1_700_006_400L // aligned to 4h
        val validBars = makeTrendBars(60, stepPct = 0.0025, volume = 1000.0).mapIndexed { i, b ->
            b.copy(timeSec = baseT + i * 3600L)
        }
        val nanVolBars = validBars.mapIndexed { i, b ->
            if (i in listOf(55, 58, 59)) b.copy(volume = Double.NaN) else b
        }
        val zeroVolLast = validBars.mapIndexed { i, b ->
            if (i == validBars.lastIndex) b.copy(volume = 0.0) else b
        }
        val negVolOne = validBars.mapIndexed { i, b ->
            if (i == 10) b.copy(volume = -1.0) else b
        }
        val nowSec = baseT + 70 * 3600L

        // 1. resampleCandles: negative or NaN volume in any bar poisons the entire 4H bucket to NaN
        val resampledNeg = repo.resampleCandles(
            listOf(
                Candle(baseT, 10.0, 11.0, 9.5, 10.5, 100.0),
                Candle(baseT + 3600L, 10.5, 11.2, 10.2, 11.0, -3.0),
                Candle(baseT + 7200L, 11.0, 11.5, 10.8, 11.2, 50.0)
            ),
            14_400L
        )
        assertEquals(1, resampledNeg.size)
        assertTrue(resampledNeg[0].volume.isNaN())

        val resampledOk = repo.resampleCandles(
            listOf(
                Candle(baseT, 10.0, 11.0, 9.5, 10.5, 100.0),
                Candle(baseT + 3600L, 10.5, 11.2, 10.2, 11.0, 0.0),
                Candle(baseT + 7200L, 11.0, 11.5, 10.8, 11.2, 50.0)
            ),
            14_400L
        )
        assertEquals(150.0, resampledOk[0].volume, 1e-12)

        // 2. buildAuditedBatch: Yahoo preserves OHLC with NaN volume & flags contract; Binance rejects NaN volume
        val yahooBatch = repo.buildAuditedBatch("XAGUSD", "XAGUSD", "1h", "YAHOO(SI=F)", nanVolBars, nowSecOverride = nowSec)
        assertEquals(60, yahooBatch.closedBars.size)
        assertEquals(3, yahooBatch.contract.missingVolumeCount)
        assertFalse(yahooBatch.contract.volumeOk)
        assertTrue("Yahoo missing volume must reduce integrity score below 1.0", yahooBatch.contract.integrityScore < 1.0)
        assertEquals(0, yahooBatch.contract.nanOrInfCount)

        val yahooNegBatch = repo.buildAuditedBatch("XAGUSD", "XAGUSD", "1h", "YAHOO(SI=F)", negVolOne, nowSecOverride = nowSec)
        assertEquals(59, yahooNegBatch.closedBars.size)
        assertEquals(1, yahooNegBatch.contract.negativeVolumeCount)
        assertEquals(0, yahooNegBatch.contract.nanOrInfCount)

        val binanceBatch = repo.buildAuditedBatch("BTCUSDT", "BTCUSDT", "1h", "BINANCE", nanVolBars, nowSecOverride = nowSec)
        assertEquals(57, binanceBatch.closedBars.size)
        assertEquals(3, binanceBatch.contract.nanOrInfCount)
        assertEquals(0, binanceBatch.contract.missingVolumeCount)

        // 3. StrictIndicatorMath: price-only RSI/EMA remain VALID on NaN-volume bars; volume engines fail closed
        assertEquals(IndicatorValidityStatus.VALID, StrictIndicatorMath.rsi(nanVolBars.map { it.close }, 14).status)
        assertEquals(IndicatorValidityStatus.VALID, StrictIndicatorMath.ema(nanVolBars.map { it.close }, 20).status)

        assertEquals(IndicatorValidityStatus.INVALID_INPUT, StrictIndicatorMath.cmf(nanVolBars, 20).status)
        assertEquals(IndicatorValidityStatus.INVALID_INPUT, StrictIndicatorMath.mfi(nanVolBars, 14).status)
        assertEquals(IndicatorValidityStatus.INVALID_INPUT, StrictIndicatorMath.relativeVolume(nanVolBars, 20).status)
        assertEquals(IndicatorValidityStatus.INVALID_INPUT, StrictIndicatorMath.rollingVwap(nanVolBars, 20).status)

        assertEquals(IndicatorValidityStatus.ZERO_DENOMINATOR, StrictIndicatorMath.relativeVolume(zeroVolLast, 20).status)
        assertTrue(StrictIndicatorMath.relativeVolume(zeroVolLast, 20).value == null)

        // 4. IndicatorMath: OBV propagates NaN from first bad volume; VolumeProfile returns NaN profile
        val obvNan = com.stormsignal.app.domain.engine.IndicatorMath.obv(nanVolBars)
        assertTrue(obvNan.last().isNaN())
        val vpNan = com.stormsignal.app.domain.engine.IndicatorMath.volumeProfile(nanVolBars)
        assertTrue(vpNan.poc.isNaN() && vpNan.vah.isNaN() && vpNan.valPrice.isNaN())
        val vpZero = com.stormsignal.app.domain.engine.IndicatorMath.volumeProfile(makeTrendBars(40, stepPct = 0.002, volume = 0.0))
        assertTrue(vpZero.poc.isNaN() && vpZero.vah.isNaN() && vpZero.valPrice.isNaN())

        // 5. Genesis64Engine: volume-dependent lessons fail closed when volume is NaN (never substitute defaults)
        val techNan = TechnicalBrainEngine.analyze(nanVolBars)
        val news = com.stormsignal.app.domain.model.NewsSnapshot(emptyList(), 50, "خنثی", 0.0, false, "NONE", nowSec * 1000L)
        val genNan = com.stormsignal.app.domain.engine.Genesis64Engine.evaluate(
            closedBars = nanVolBars,
            tech = techNan,
            contract = yahooBatch.contract,
            mtfAlignments = emptyList(),
            news = news,
            btcBars = null,
            dailyClosedBars = null,
            nowSecOverride = nowSec
        )
        for (id in listOf(21, 22, 23, 24, 32, 38, 39, 61)) {
            val l = genNan.lessons.first { it.id == id }
            assertFalse("Genesis lesson #$id must be unavailable on NaN volume", l.available)
            assertTrue("Genesis lesson #$id score must be NaN on NaN volume", l.score0To10.isNaN())
        }
    }
}


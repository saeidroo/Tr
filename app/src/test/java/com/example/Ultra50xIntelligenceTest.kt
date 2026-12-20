package com.example

import com.example.data.network.MarketDataRepository
import com.example.domain.engine.SameEngineBacktestEngine
import com.example.domain.engine.StormRegistries
import com.example.domain.engine.StrictIndicatorMath
import com.example.domain.engine.StrictPriceActionIchimoku
import com.example.domain.engine.TechnicalIntelligenceEngine
import com.example.domain.model.Candle
import com.example.domain.model.DataQualityStatus
import com.example.domain.model.EntryReadinessStatus
import com.example.domain.model.IndicatorValidityStatus
import com.example.domain.model.MtfDecisionStatus
import com.example.domain.model.PumpDumpPhase
import com.example.domain.model.TechnicalDirection
import com.example.domain.model.ValidationGateStatus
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
}


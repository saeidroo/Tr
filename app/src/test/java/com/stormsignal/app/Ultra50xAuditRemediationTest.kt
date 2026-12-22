package com.stormsignal.app

import com.stormsignal.app.domain.model.RadarEpisode
import com.stormsignal.app.domain.alerts.OpportunityAlertPolicy
import com.stormsignal.app.domain.alerts.OpportunityAlertPolicy.AlertHistoryState
import com.stormsignal.app.domain.engine.ExecutionCostPolicy
import com.stormsignal.app.domain.engine.Genesis64Engine
import com.stormsignal.app.domain.engine.GenesisLessonRegistry
import com.stormsignal.app.domain.engine.HistoricalBrainEngine
import com.stormsignal.app.domain.engine.RadarLearningEngine
import com.stormsignal.app.domain.engine.TechnicalBrainEngine
import com.stormsignal.app.domain.model.Candle
import com.stormsignal.app.domain.model.DataContract
import com.stormsignal.app.domain.model.NewsItem
import com.stormsignal.app.domain.model.NewsSnapshot
import com.stormsignal.app.domain.model.SignalDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Ultra50xAuditRemediationTest {

    private fun makeBars(
        count: Int = 90,
        startSec: Long = 1_700_000_000L,
        stepSec: Long = 14_400L,
        closes: (Int) -> Double = { i -> 100.0 + i * 0.4 + kotlin.math.sin(i * 0.6) * 2.5 }
    ): List<Candle> = (0 until count).map { i ->
        val c = closes(i).coerceAtLeast(1.0)
        val o = if (i == 0) c * 0.995 else closes(i - 1).coerceAtLeast(1.0)
        val hi = maxOf(o, c) * 1.01
        val lo = minOf(o, c) * 0.99
        Candle(startSec + i * stepSec, o, hi, lo, c, 1500.0 + (i % 7) * 100.0)
    }

    private fun makeContract(
        bars: List<Candle>,
        source: String = "BINANCE",
        interval: String = "4h",
        integrity: Double = 0.96
    ) = DataContract(
        source = source,
        interval = interval,
        rawBars = bars.size,
        closedBarsCount = bars.size,
        droppedFormingBar = true,
        missingBars = 0,
        monotonicOk = true,
        integrityScore = integrity,
        fetchedAtMs = bars.last().timeSec * 1000L
    )

    @Test
    fun recordDeliveredOnlyConsumesQuotaForDeliveredKeys() {
        val now = 1_700_006_400_000L
        val initial = AlertHistoryState(
            lastSentMsByKey = mapOf("OLDUSDT|LONG|EARLY" to now - 1000L),
            sentTodayCount = 2,
            dayKeyUtc = OpportunityAlertPolicy.utcDayKey(now)
        )

        val noneDelivered = OpportunityAlertPolicy.recordDelivered(initial, emptySet(), now)
        assertEquals(2, noneDelivered.sentTodayCount)
        assertEquals(1, noneDelivered.lastSentMsByKey.size)

        val twoDelivered = OpportunityAlertPolicy.recordDelivered(
            initial,
            setOf("BTCUSDT|LONG|EARLY", "ETHUSDT|SHORT|CONFIRMED"),
            now
        )
        assertEquals(4, twoDelivered.sentTodayCount)
        assertTrue(twoDelivered.lastSentMsByKey.containsKey("BTCUSDT|LONG|EARLY"))
        assertTrue(twoDelivered.lastSentMsByKey.containsKey("ETHUSDT|SHORT|CONFIRMED"))

        // Next UTC day resets count to delivered count for that new day
        val nextDay = now + 86_400_000L
        val rolled = OpportunityAlertPolicy.recordDelivered(
            twoDelivered,
            setOf("SOLUSDT|LONG|CONFIRMED"),
            nextDay
        )
        assertEquals(1, rolled.sentTodayCount)
        assertEquals(OpportunityAlertPolicy.utcDayKey(nextDay), rolled.dayKeyUtc)
    }

    @Test
    fun genesisAll64LessonsExistWithoutHardcoded78Or016AndRespectMissingInputs() {
        val bars = makeBars(count = 95)
        val tech = TechnicalBrainEngine.analyze(bars)
        val nowMs = bars.last().timeSec * 1000L
        val nowSec = bars.last().timeSec + 14_400L

        val sparseStaleNews = NewsSnapshot(
            items = listOf(NewsItem("Item 1", "FeedA", nowMs - 20 * 3_600_000L, "https://a.example", 0.1, 0.3)),
            fearGreedIndex = 55,
            fearGreedLabelFa = "طمع ملایم",
            sentimentScore = 0.1,
            highImpactEventRisk = false,
            source = "LIVE",
            fetchedAtMs = nowMs - 20 * 3_600_000L
        )
        val richFreshNews = NewsSnapshot(
            items = (1..8).map { idx ->
                NewsItem("Item $idx", "Feed${idx % 4}", nowMs - idx * 60_000L, "https://n$idx.example", 0.2, 0.6)
            },
            fearGreedIndex = 55,
            fearGreedLabelFa = "طمع ملایم",
            sentimentScore = 0.2,
            highImpactEventRisk = false,
            source = "LIVE",
            fetchedAtMs = nowMs - 60_000L
        )

        val resSparse = Genesis64Engine.evaluate(bars, tech, makeContract(bars), emptyList(), sparseStaleNews, bars, nowSecOverride = nowSec)
        val resRich = Genesis64Engine.evaluate(bars, tech, makeContract(bars), emptyList(), richFreshNews, bars, nowSecOverride = nowSec)

        assertEquals(64, GenesisLessonRegistry.ALL_SPECS.size)
        assertEquals(64, resSparse.lessons.size)
        assertEquals((1..64).toSet(), resSparse.lessons.map { it.id }.toSet())

        // Lesson 56 must reflect actual source diversity, count & freshness (not fixed 7.8)
        val l56Sparse = resSparse.lessons.first { it.id == 56 }
        val l56Rich = resRich.lessons.first { it.id == 56 }
        assertTrue(l56Sparse.available && l56Rich.available)
        assertTrue("Rich fresh multi-source news should outscore sparse stale news", l56Rich.score0To10 > l56Sparse.score0To10)
        assertNotEquals(7.8, l56Sparse.score0To10, 1e-6)
        assertNotEquals(7.8, l56Rich.score0To10, 1e-6)

        // Lesson 63 must use ExecutionCostPolicy, never hardcoded 0.16%
        val l63 = resRich.lessons.first { it.id == 63 }
        assertTrue(l63.available)
        assertFalse("Legacy 0.16% string must not appear", l63.metricText.contains("0.16%"))
        assertTrue(
            "Expected centralized cost ${ExecutionCostPolicy.DEFAULT_ROUND_TRIP_COST_PCT}",
            l63.metricText.contains("%.2f".format(ExecutionCostPolicy.DEFAULT_ROUND_TRIP_COST_PCT))
        )

        // Missing source makes Lesson 63 unavailable explicitly
        val noSourceRes = Genesis64Engine.evaluate(
            bars, tech, makeContract(bars, source = ""), emptyList(), richFreshNews, bars, nowSecOverride = nowSec
        )
        val l63Unavailable = noSourceRes.lessons.first { it.id == 63 }
        assertFalse(l63Unavailable.available)
        assertEquals("EXECUTION_COST_UNAVAILABLE", l63Unavailable.metricText)

        // Non-finite EMA20/EMA50 & integrity must fail closed (Lessons 58, 59, 64)
        val brokenTech = tech.copy(ema20 = Double.NaN, ema50 = Double.NaN)
        val brokenRes = Genesis64Engine.evaluate(
            bars, brokenTech, makeContract(bars, integrity = Double.NaN), emptyList(), richFreshNews, bars, nowSecOverride = nowSec
        )
        assertFalse(brokenRes.lessons.first { it.id == 58 }.available)
        assertFalse(brokenRes.lessons.first { it.id == 59 }.available)
        assertFalse(brokenRes.lessons.first { it.id == 64 }.available)
    }

    @Test
    fun genesisLesson43ComputesRealTimestampAlignedPearsonAndRejectsUnaligned() {
        val assetBars = makeBars(count = 60) { i -> 100.0 + i * 0.5 + kotlin.math.sin(i * 0.9) * 4.0 }
        val inverseBtcBars = makeBars(count = 60) { i -> 50_000.0 - i * 120.0 - kotlin.math.sin(i * 0.9) * 2000.0 }
        val unalignedBtcBars = makeBars(
            count = 60,
            startSec = assetBars.first().timeSec + 3600L // misaligned timestamps
        ) { i -> 50_000.0 + i * 120.0 + kotlin.math.sin(i * 0.9) * 2000.0 }
        val tech = TechnicalBrainEngine.analyze(assetBars)
        val noNews = NewsSnapshot(emptyList(), 0, "ناموجود", 0.0, false, "NONE", 0L)

        val sameRes = Genesis64Engine.evaluate(assetBars, tech, makeContract(assetBars), emptyList(), noNews, assetBars)
        val invRes = Genesis64Engine.evaluate(assetBars, tech, makeContract(assetBars), emptyList(), noNews, inverseBtcBars)
        val unalignedRes = Genesis64Engine.evaluate(assetBars, tech, makeContract(assetBars), emptyList(), noNews, unalignedBtcBars)

        val l43Same = sameRes.lessons.first { it.id == 43 }
        val l43Inv = invRes.lessons.first { it.id == 43 }
        val l43Unaligned = unalignedRes.lessons.first { it.id == 43 }

        assertTrue(l43Same.available)
        assertTrue("Self-correlation must be high (> 8.0), got ${l43Same.score0To10}", l43Same.score0To10 > 8.0)
        assertTrue(l43Inv.available)
        assertTrue("Inverse correlation must be low (< 2.0), got ${l43Inv.score0To10}", l43Inv.score0To10 < 2.0)
        assertFalse("Unaligned BTC timestamps must be rejected, not index-paired", l43Unaligned.available)
    }

    @Test
    fun genesisLesson44UsesAvailableEnginesDenominatorNotTotalCount() {
        val bars = makeBars(count = 60)
        val tech = TechnicalBrainEngine.analyze(bars)
        val halfNaN = tech.engines.mapIndexed { idx, e ->
            if (idx < tech.engines.size / 2) e.copy(score0To10 = Double.NaN) else e
        }
        val customTech = tech.copy(
            engines = halfNaN,
            bullCount = halfNaN.count { it.score0To10.isFinite() },
            bearCount = 0
        )
        val availCount = halfNaN.count { it.score0To10.isFinite() }
        val noNews = NewsSnapshot(emptyList(), 0, "ناموجود", 0.0, false, "NONE", 0L)
        val res = Genesis64Engine.evaluate(bars, customTech, makeContract(bars), emptyList(), noNews, null)
        val l44 = res.lessons.first { it.id == 44 }
        assertTrue(l44.available)
        // With all available engines bullish: 5.0 + (avail/avail) * 4.6 = 9.6 (not diluted to 7.3!)
        assertEquals(9.6, l44.score0To10, 1e-6)
        assertTrue(l44.metricText.contains("$availCount فعال"))
    }

    @Test
    fun radarTimeExpiryLossWithHighHistoricalMfeIsMarkedMiss() {
        val now = 1_700_200_000_000L
        val model = RadarLearningEngine.defaultModelState()
        val feats = List(model.pumpWeights.weights.size) { 0.1 }.joinToString(",")

        val losingExpiry = RadarEpisode(
            episodeKey = "TESTUSDT|LONG|4h|EXP_LOSS",
            symbol = "TESTUSDT",
            direction = SignalDirection.LONG,
            bucket = "EARLY_IGNITION_4H",
            entryPrice = 100.0,
            scoreAtEntry = 72.0,
            atrPctAtEntry = 2.0,
            featuresCsv = feats,
            openedAtMs = now - 72L * 3_600_000L, // expired
            targetPrice = 120.0,
            tp2Price = 130.0,
            stopPrice = 80.0,
            peakReturnPct = 6.0, // high historical MFE!
            mfePct = 6.0
        )
        val netPositiveExpiry = losingExpiry.copy(
            episodeKey = "WINUSDT|LONG|4h|EXP_WIN",
            symbol = "WINUSDT",
            peakReturnPct = 1.5,
            mfePct = 1.5
        )
        val grossTinyButNetLossExpiry = losingExpiry.copy(
            episodeKey = "FEEUSDT|LONG|4h|EXP_FEE",
            symbol = "FEEUSDT",
            peakReturnPct = 0.5,
            mfePct = 0.5
        )

        val (resolved, _) = RadarLearningEngine.resolveAndSelfLearn(
            openEpisodes = listOf(losingExpiry, netPositiveExpiry, grossTinyButNetLossExpiry),
            livePriceMap = mapOf(
                "TESTUSDT" to 99.5,  // -0.5% gross, -0.75% net -> MUST BE MISS despite MFE=6.0%
                "WINUSDT" to 101.0,  // +1.0% gross, +0.75% net -> HIT
                "FEEUSDT" to 100.1   // +0.1% gross, -0.15% net after 0.25% fee -> MUST BE MISS
            ),
            currentModel = model,
            nowMs = now,
            minResolvedForUpdate = 10
        )

        val rLoss = resolved.first { it.symbol == "TESTUSDT" }
        assertEquals("MISS", rLoss.outcome)
        assertEquals("TIME_EXPIRY_LOSS", rLoss.resolutionReason)

        val rWin = resolved.first { it.symbol == "WINUSDT" }
        assertEquals("HIT", rWin.outcome)
        assertEquals("TIME_EXPIRY_WIN", rWin.resolutionReason)

        val rFee = resolved.first { it.symbol == "FEEUSDT" }
        assertEquals("MISS", rFee.outcome)
        assertEquals("TIME_EXPIRY_LOSS", rFee.resolutionReason)
    }

    @Test
    fun trainingNeverSelfCrownsHistoricalChampionAndRadarRemainsUncalibrated() {
        val baseSec = 1_700_000_000L
        val series = listOf("BTCUSDT", "ETHUSDT", "SOLUSDT").associateWith { sym ->
            val scale = when (sym) {
                "BTCUSDT" -> 30_000.0
                "ETHUSDT" -> 2_000.0
                else -> 50.0
            }
            makeBars(count = 260, startSec = baseSec, stepSec = 86_400L) { i ->
                scale * (1.0 + 0.001 * i + 0.06 * kotlin.math.sin(i * 0.22))
            }
        }
        val hist = HistoricalBrainEngine.trainWalkForward(
            symbolSeriesMap = series,
            btcDaily = series["BTCUSDT"],
            dataSourceLabel = "UNIT_TEST",
            timeframe = "1d"
        )
        assertFalse("Training completion alone must NEVER set isChampion=true", hist.isChampion)
        assertFalse("Training completion alone must NEVER set championPromoted=true", hist.metrics.championPromoted)

        val radar = RadarLearningEngine.trainWalkForward(
            symbolSeriesMap = series,
            btcBars = series["BTCUSDT"]
        )
        assertFalse("Radar fits no probability calibrator, so isCalibrated must remain false", radar.metrics.isCalibrated)
    }
}

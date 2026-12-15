package com.example

import com.example.data.network.MarketDataRepository
import com.example.domain.engine.Genesis64Engine
import com.example.domain.engine.HistoricalBrainEngine
import com.example.domain.engine.IndicatorMath
import com.example.domain.engine.RadarLearningEngine
import com.example.domain.engine.TechnicalBrainEngine
import com.example.domain.engine.TriBrainConsensusEngine
import com.example.domain.model.Candle
import com.example.domain.model.DataContract
import com.example.domain.model.NewsSnapshot
import com.example.domain.model.RadarEpisode
import com.example.domain.model.SignalDirection
import com.example.domain.model.SignalVerdict
import com.example.domain.model.TimeframeAlignment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin

class StormSignalEnginesTest {

    private fun generateTrendBars(
        count: Int,
        startPrice: Double,
        driftPerBar: Double,
        noiseAmp: Double = 0.004
    ): List<Candle> {
        val list = ArrayList<Candle>(count)
        var price = startPrice
        val baseTime = 1_700_000_000L
        for (i in 0 until count) {
            val wave = sin(i * 0.45) * noiseAmp
            val open = price
            val close = (price * (1.0 + driftPerBar + wave)).coerceAtLeast(0.0001)
            val high = maxOf(open, close) * (1.0 + 0.004)
            val low = minOf(open, close) * (1.0 - 0.004)
            val vol = 1000.0 + (i % 7) * 180.0 + (if (driftPerBar > 0 && close > open) 450.0 else if (driftPerBar < 0 && close < open) 450.0 else 0.0)
            list.add(Candle(baseTime + i * 3600L, open, high, low, close, vol))
            price = close
        }
        return list
    }

    private fun healthyContract(count: Int) = DataContract(
        source = "BINANCE",
        interval = "1h",
        rawBars = count + 1,
        closedBarsCount = count,
        droppedFormingBar = true,
        missingBars = 0,
        monotonicOk = true,
        integrityScore = 0.98,
        fetchedAtMs = System.currentTimeMillis()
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

    @Test
    fun silverAndGoldAreStrictlySeparated() {
        assertEquals("XAGUSD", MarketDataRepository.normalizeSymbol("SILVER"))
        assertEquals("XAGUSD", MarketDataRepository.normalizeSymbol("XAG/USD"))
        assertEquals("PAXGUSDT", MarketDataRepository.normalizeSymbol("GOLD"))
        assertEquals("PAXGUSDT", MarketDataRepository.normalizeSymbol("XAUUSD"))
        assertNotEquals(
            MarketDataRepository.normalizeSymbol("SILVER"),
            MarketDataRepository.normalizeSymbol("GOLD")
        )
    }

    @Test
    fun indicatorMathWilderAndSupertrendAlignWithTrends() {
        val bullBars = generateTrendBars(180, 100.0, +0.0055)
        val bearBars = generateTrendBars(180, 100.0, -0.0055)

        val bullAdx = IndicatorMath.adx(bullBars, 14)
        val bearAdx = IndicatorMath.adx(bearBars, 14)
        assertTrue("Uptrend should have +DI > -DI", bullAdx.plusDi.last() > bullAdx.minusDi.last())
        assertTrue("Downtrend should have -DI > +DI", bearAdx.minusDi.last() > bearAdx.plusDi.last())

        val bullSt = IndicatorMath.supertrend(bullBars, 10, 3.0)
        val bearSt = IndicatorMath.supertrend(bearBars, 10, 3.0)
        assertEquals(1, bullSt.direction.last())
        assertEquals(-1, bearSt.direction.last())
    }

    @Test
    fun genesis64DoesNotVoteLongDuringMarketCrashWithHealthyData() {
        val crashBars = generateTrendBars(180, 100.0, -0.0065)
        val tech = TechnicalBrainEngine.analyze(crashBars)
        val bearMtf = listOf("15m", "1h", "4h", "1d").map {
            TimeframeAlignment(it, SignalDirection.SHORT, 0.8, "نزولی", 32.0, 28.0, true)
        }
        val genesis = Genesis64Engine.evaluate(crashBars, tech, healthyContract(crashBars.size), bearMtf, neutralNews(), crashBars)

        assertEquals(64, genesis.lessons.size)
        assertEquals(8, genesis.domains.size)
        // Data integrity lessons (51-54) are high quality, NOT directional LONG votes!
        assertTrue("Quality gate should remain healthy", genesis.qualityGateScore0To10 > 6.5)
        assertEquals("Genesis MUST vote SHORT in a clean crash", SignalDirection.SHORT, genesis.direction)
        assertTrue("Directional score must be bearish (< 4.5)", genesis.directionalScore0To10 < 4.5)
    }

    @Test
    fun historicalBrainIsUnbiasedSymmetricBetweenBullAndBear() {
        val model = HistoricalBrainEngine.defaultModelState()
        val bullBars = generateTrendBars(180, 50.0, +0.0060)
        val bearBars = generateTrendBars(180, 50.0, -0.0060)

        val bullRes = HistoricalBrainEngine.evaluate(bullBars, model, bullBars)
        val bearRes = HistoricalBrainEngine.evaluate(bearBars, model, bearBars)

        assertEquals(SignalDirection.LONG, bullRes.direction)
        assertEquals(SignalDirection.SHORT, bearRes.direction)
        assertTrue("Bull netEdge > 0", bullRes.netEdge > 0.1)
        assertTrue("Bear netEdge < 0", bearRes.netEdge < -0.1)
    }

    @Test
    fun consensusTradePlanNeverInvertsSlTpAndEnforcesHtfVeto() {
        val bearBars = generateTrendBars(180, 200.0, -0.0065)
        val tech = TechnicalBrainEngine.analyze(bearBars)
        val hist = HistoricalBrainEngine.evaluate(bearBars, HistoricalBrainEngine.defaultModelState(), bearBars)
        val bearMtf = listOf("15m", "1h", "4h", "1d").map {
            TimeframeAlignment(it, SignalDirection.SHORT, 0.85, "نزولی", 33.0, 30.0, true)
        }
        val genesis = Genesis64Engine.evaluate(bearBars, tech, healthyContract(bearBars.size), bearMtf, neutralNews(), bearBars)

        val (consensus, plan) = TriBrainConsensusEngine.buildConsensusAndPlan(tech, genesis, hist, bearMtf, neutralNews())
        assertEquals(SignalDirection.SHORT, consensus.direction)
        assertTrue("SHORT SL must be ABOVE entry", plan.sl > plan.entry)
        assertTrue("SHORT TP1 must be BELOW entry", plan.tp1 < plan.entry)
        assertTrue("SHORT TP2 must be BELOW TP1", plan.tp2 < plan.tp1)
        assertTrue("SHORT TP3 must be BELOW TP2", plan.tp3 < plan.tp2)
        assertTrue("Actionable signal must have positive EV", plan.evNetPct > 0.0)

        // Now test strict Higher-Timeframe Conflict Veto (4h & 1d strictly LONG while lower TF is SHORT)
        val conflictMtf = listOf(
            TimeframeAlignment("15m", SignalDirection.SHORT, 0.7, "نزولی", 35.0, 25.0, true),
            TimeframeAlignment("1h", SignalDirection.SHORT, 0.7, "نزولی", 35.0, 25.0, true),
            TimeframeAlignment("4h", SignalDirection.LONG, 0.8, "صعودی", 64.0, 28.0, true),
            TimeframeAlignment("1d", SignalDirection.LONG, 0.85, "صعودی", 66.0, 31.0, true)
        )
        val (vetoedConsensus, _) = TriBrainConsensusEngine.buildConsensusAndPlan(tech, genesis, hist, conflictMtf, neutralNews())
        assertEquals(SignalVerdict.WAIT, vetoedConsensus.verdict)
        assertEquals(SignalDirection.NEUTRAL, vetoedConsensus.direction)
    }

    @Test
    fun radarFeaturesAreScaleInvariantAndResolveEpisodesByDirection() {
        val lowPriceBars = generateTrendBars(100, 0.005, +0.006)
        val highPriceBars = generateTrendBars(100, 95_000.0, +0.006)
        val model = RadarLearningEngine.defaultModelState()

        val lowScore = RadarLearningEngine.scoreLatest(lowPriceBars, model)
        val highScore = RadarLearningEngine.scoreLatest(highPriceBars, model)
        assertEquals(lowScore.pumpProb, highScore.pumpProb, 0.01)

        // Test direction-keyed episode resolution
        val openLong = RadarEpisode(
            episodeKey = "BTCUSDT|LONG|2026-12-14",
            symbol = "BTCUSDT",
            direction = SignalDirection.LONG,
            bucket = "PRE_PUMP",
            entryPrice = 100.0,
            scoreAtEntry = 72.0,
            atrPctAtEntry = 2.0,
            featuresCsv = "0.5,0.5,0.5,0.5,0.5,0.5,0.5,0.5,0.5,0.0",
            openedAtMs = System.currentTimeMillis() - 10_000L
        )
        val openShort = openLong.copy(
            episodeKey = "BTCUSDT|SHORT|2026-12-14",
            direction = SignalDirection.SHORT
        )
        val (resolved, _) = RadarLearningEngine.resolveAndSelfLearn(
            openEpisodes = listOf(openLong, openShort),
            livePriceMap = mapOf("BTCUSDT" to 105.0),
            currentModel = model
        )
        assertEquals(2, resolved.size)
        assertEquals("HIT", resolved.first { it.direction == SignalDirection.LONG }.outcome)
        assertEquals("MISS", resolved.first { it.direction == SignalDirection.SHORT }.outcome)
    }
}

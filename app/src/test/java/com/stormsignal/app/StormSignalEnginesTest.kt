package com.stormsignal.app

import com.stormsignal.app.data.network.MarketDataRepository
import com.stormsignal.app.domain.engine.Genesis64Engine
import com.stormsignal.app.domain.engine.HistoricalBrainEngine
import com.stormsignal.app.domain.engine.IndicatorMath
import com.stormsignal.app.domain.engine.MarketTrendEngine
import com.stormsignal.app.domain.engine.MasterMarketForecastEngine
import com.stormsignal.app.domain.engine.RadarLearningEngine
import com.stormsignal.app.domain.engine.StormRadarEngine
import com.stormsignal.app.domain.engine.TechnicalBrainEngine
import com.stormsignal.app.domain.engine.TriBrainConsensusEngine
import com.stormsignal.app.domain.model.Candle
import com.stormsignal.app.domain.model.DataContract
import com.stormsignal.app.domain.model.MarketSearchResult
import com.stormsignal.app.domain.model.MarketTicker
import com.stormsignal.app.domain.model.NewsSnapshot
import com.stormsignal.app.domain.model.RadarEpisode
import com.stormsignal.app.domain.model.SignalDirection
import com.stormsignal.app.domain.model.SignalVerdict
import com.stormsignal.app.domain.model.TimeframeAlignment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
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
    fun technicalBrainMaintainsStrictly16EnginesAndBuildsValidProjection() {
        val bullBars = generateTrendBars(180, 100.0, +0.0060)
        val tech = TechnicalBrainEngine.analyze(bullBars)

        assertEquals("TechnicalBrain MUST remain strictly 16 engines", 16, tech.engines.size)
        assertEquals(SignalDirection.LONG, tech.direction)
        assertTrue("Supertrend line should be positive", tech.supertrendLine > 0.0)

        val mtf = listOf("15m", "1h", "4h", "1d").map {
            TimeframeAlignment(it, SignalDirection.LONG, 0.8, "صعودی", 60.0, 26.0, true)
        }
        val hist = HistoricalBrainEngine.evaluate(bullBars, HistoricalBrainEngine.defaultModelState(), bullBars)
        val genesis = Genesis64Engine.evaluate(bullBars, tech, healthyContract(bullBars.size), mtf, neutralNews(), bullBars)
        val (consensus, plan) = TriBrainConsensusEngine.buildConsensusAndPlan(tech, genesis, hist, mtf, neutralNews())

        val proj = TechnicalBrainEngine.buildFutureProjection(tech, consensus, plan, steps = 12)
        assertEquals(13, proj.size)
        assertEquals(tech.lastClose, proj.first().price, 1e-6)
        assertTrue("Projected target should move upward for LONG consensus", proj.last().price > proj.first().price)
        assertTrue("Upper band > price > lower band", proj.last().upperBand > proj.last().price && proj.last().lowerBand < proj.last().price)
    }

    @Test
    fun genesis64DoesNotVoteLongDuringMarketCrashAndAvoidsDuplicateLessons() {
        val crashBars = generateTrendBars(180, 100.0, -0.0065)
        val tech = TechnicalBrainEngine.analyze(crashBars)
        val bearMtf = listOf("15m", "1h", "4h", "1d").map {
            TimeframeAlignment(it, SignalDirection.SHORT, 0.8, "نزولی", 32.0, 28.0, true)
        }
        val genesis = Genesis64Engine.evaluate(crashBars, tech, healthyContract(crashBars.size), bearMtf, neutralNews(), crashBars)

        assertEquals(64, genesis.lessons.size)
        assertEquals(8, genesis.domains.size)
        assertTrue("Quality gate should remain healthy", genesis.qualityGateScore0To10 > 6.5)
        assertEquals("Genesis MUST vote SHORT in a clean crash", SignalDirection.SHORT, genesis.direction)
        assertTrue("Directional score must be bearish (< 4.5)", genesis.directionalScore0To10 < 4.5)
        val l44 = genesis.lessons.first { it.id == 44 }.score0To10
        val l62 = genesis.lessons.first { it.id == 62 }.score0To10
        assertNotEquals("Lessons 44 and 62 should measure distinct aspects rather than identical score", l44, l62, 0.001)
    }

    @Test
    fun historicalBrainIsUnbiasedSymmetricBetweenBullAndBear() {
        val unvalidated = HistoricalBrainEngine.defaultModelState("1h")
        assertEquals(0, unvalidated.metrics.symbolsTrained)
        assertEquals(0, unvalidated.metrics.totalSamples)
        assertEquals("UNVALIDATED_BASELINE", unvalidated.metrics.validationStatus)
        assertTrue("Unvalidated default must contain zero fabricated regimes", unvalidated.regimes.isEmpty())
        val bullBars = generateTrendBars(180, 50.0, +0.0060)
        val bearBars = generateTrendBars(180, 50.0, -0.0060)

        val unvalRes = HistoricalBrainEngine.evaluate(bullBars, unvalidated, bullBars, interval = "1h")
        assertEquals("INSUFFICIENT_VALIDATION", unvalRes.validationStatus)
        assertFalse(unvalRes.isParticipatingInConsensus)
        assertEquals(SignalDirection.NEUTRAL, unvalRes.direction)
        assertTrue(unvalRes.longProb.isNaN() && unvalRes.shortProb.isNaN())

        val validatedModel = unvalidated.copy(
            metrics = unvalidated.metrics.copy(
                validationStatus = "VALIDATED_PURGED_OOS",
                purgedSplitVerified = true,
                oosTradeCount = 400,
                oosLongTradeCount = 200,
                oosShortTradeCount = 200,
                oosLongProfitFactor = 1.65,
                oosShortProfitFactor = 1.65
            )
        )
        val bullRes = HistoricalBrainEngine.evaluate(bullBars, validatedModel, bullBars, interval = "1h")
        val bearRes = HistoricalBrainEngine.evaluate(bearBars, validatedModel, bearBars, interval = "1h")

        assertTrue(bullRes.isParticipatingInConsensus && bearRes.isParticipatingInConsensus)
        assertEquals(SignalDirection.LONG, bullRes.direction)
        assertEquals(SignalDirection.SHORT, bearRes.direction)
        assertTrue("Bull netEdge > 0", bullRes.netEdge > 0.1)
        assertTrue("Bear netEdge < 0", bearRes.netEdge < -0.1)

        // Verify walk-forward trainer records only real empirical regimes (no fabricated 350-sample priors)
        val trained = HistoricalBrainEngine.trainWalkForward(
            symbolSeriesMap = mapOf("BULLUSDT" to generateTrendBars(260, 100.0, +0.003), "BEARUSDT" to generateTrendBars(260, 100.0, -0.003)),
            btcDaily = null,
            dataSourceLabel = "TEST",
            timeframe = "1h"
        )
        assertEquals("1h", trained.timeframe)
        assertTrue("No regime may have zero or fabricated 350-sample defaults", trained.regimes.values.all {
            it.sampleCount > 0 && it.sampleCount != 350 && it.longHitRate in 0.0..1.0 && it.shortHitRate in 0.0..1.0
        })
    }

    @Test
    fun consensusTradePlanNeverInvertsSlTpAndEnforcesHtfVeto() {
        val bearBars = generateTrendBars(180, 200.0, -0.0065)
        val tech = TechnicalBrainEngine.analyze(bearBars)
        val hist = HistoricalBrainEngine.evaluate(bearBars, HistoricalBrainEngine.defaultModelState("1h"), bearBars, interval = "1h")
        val bearMtf = listOf("15m", "1h", "4h", "1d").map {
            TimeframeAlignment(it, SignalDirection.SHORT, 0.85, "نزولی", 33.0, 30.0, true)
        }
        val genesis = Genesis64Engine.evaluate(bearBars, tech, healthyContract(bearBars.size), bearMtf, neutralNews(), bearBars)

        val (consensus, plan) = TriBrainConsensusEngine.buildConsensusAndPlan(tech, genesis, hist, bearMtf, neutralNews())
        assertEquals(0.50, consensus.technicalWeight, 1e-6)
        assertEquals(0.50, consensus.genesisWeight, 1e-6)
        assertEquals(0.00, consensus.historicalWeight, 1e-6)
        assertEquals(SignalDirection.SHORT, consensus.direction)
        assertTrue("marketRegimeFa must be populated", consensus.marketRegimeFa.isNotBlank())
        assertTrue("SHORT SL must be ABOVE entry", plan.sl > plan.entry)
        assertTrue("SHORT TP1 must be BELOW entry", plan.tp1 < plan.entry)
        assertTrue("SHORT TP2 must be BELOW TP1", plan.tp2 < plan.tp1)
        assertTrue("SHORT TP3 must be BELOW TP2", plan.tp3 < plan.tp2)
        assertTrue("Actionable signal must have positive EV", plan.evNetPct > 0.0)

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
    fun radarV7IsScaleInvariantExportsFeaturesAndTracksLiveOpenEpisodes() {
        val lowPriceBars = generateTrendBars(120, 0.005, +0.006)
        val highPriceBars = generateTrendBars(120, 95_000.0, +0.006)
        val model = RadarLearningEngine.defaultModelState()
        assertEquals(0, model.metrics.symbolsTrained)
        assertEquals(0, model.metrics.totalSamples)
        assertEquals("UNVALIDATED_BASELINE", model.metrics.validationStatus)
        assertFalse(model.isChampion)
        assertFalse(model.metrics.championPromoted)
        assertTrue(model.metrics.oosPumpProfitFactor.isNaN())
        assertTrue(model.metrics.oosDumpProfitFactor.isNaN())

        val lowScore = RadarLearningEngine.scoreLatest(lowPriceBars, model, btcTrend = 0.02)
        val highScore = RadarLearningEngine.scoreLatest(highPriceBars, model, btcTrend = 0.02)
        assertEquals(lowScore.pumpProb, highScore.pumpProb, 0.01)
        assertEquals(10, lowScore.featuresCsv.split(",").size)

        val now = System.currentTimeMillis()
        val openMidTrade = RadarEpisode(
            episodeKey = "FETUSDT|LONG|MID",
            symbol = "FETUSDT",
            direction = SignalDirection.LONG,
            bucket = "EARLY_IGNITION",
            entryPrice = 100.0,
            scoreAtEntry = 72.0,
            atrPctAtEntry = 2.0,
            featuresCsv = lowScore.featuresCsv,
            openedAtMs = now - 60_000L,
            targetPrice = 105.0,
            stopPrice = 96.0
        )
        val hitLong = openMidTrade.copy(episodeKey = "INJUSDT|LONG|HIT", symbol = "INJUSDT", targetPrice = 104.0)
        val missShort = openMidTrade.copy(
            episodeKey = "INJUSDT|SHORT|MISS",
            symbol = "INJUSDT",
            direction = SignalDirection.SHORT,
            targetPrice = 95.0,
            stopPrice = 103.0
        )

        val (checked, _) = RadarLearningEngine.resolveAndSelfLearn(
            openEpisodes = listOf(openMidTrade, hitLong, missShort),
            livePriceMap = mapOf("FETUSDT" to 102.0, "INJUSDT" to 105.0),
            currentModel = model,
            nowMs = now
        )
        assertEquals(3, checked.size)

        val midRes = checked.first { it.symbol == "FETUSDT" }
        assertEquals("OPEN", midRes.outcome)
        assertNotNull(midRes.lastCheckedPrice)
        assertEquals(102.0, midRes.lastCheckedPrice!!, 1e-6)
        assertEquals(2.0, midRes.realizedReturnPct!!, 0.01)
        assertEquals(2.0, midRes.peakReturnPct!!, 0.01)

        assertEquals("HIT", checked.first { it.episodeKey == "INJUSDT|LONG|HIT" }.outcome)
        assertEquals("MISS", checked.first { it.episodeKey == "INJUSDT|SHORT|MISS" }.outcome)
    }

    @Test
    fun wholeMarketRadarTargetsExcludeMajorsAndSweepEntireMarket() {
        val allSymbols = StormRadarEngine.MAJOR_COINS.toList() +
            listOf("USDCUSDT", "FDUSDUSDT", "WBTCUSDT") +
            (1..60).map { "ALT${it}USDT" }
        val tickers = allSymbols.mapIndexed { idx, sym ->
            MarketTicker(
                symbol = sym,
                baseAsset = sym.removeSuffix("USDT"),
                price = 1.0 + idx * 0.1,
                change24hPct = ((idx % 14) - 4).toDouble(),
                high24h = 1.15 + idx * 0.1,
                low24h = 0.90 + idx * 0.1,
                quoteVolume24h = if (sym in StormRadarEngine.MAJOR_COINS || sym in StormRadarEngine.STABLE_OR_PEGGED) 800_000_000.0 else 4_500_000.0 + idx * 250_000.0,
                source = "BINANCE"
            )
        }

        val batch0 = StormRadarEngine.selectMarketTargets(tickers, excludeMajors = true, batchCursor = 0, maxTargets = 24)
        val batch1 = StormRadarEngine.selectMarketTargets(tickers, excludeMajors = true, batchCursor = 1, maxTargets = 24)

        assertEquals(24, batch0.size)
        assertFalse("Must exclude famous majors when excludeMajors=true", batch0.any { it.symbol in StormRadarEngine.MAJOR_COINS })
        assertFalse("Must exclude stablecoins/pegged tokens", batch0.any { it.symbol in StormRadarEngine.STABLE_OR_PEGGED })
        assertTrue("Rotating cursor should sweep different market coins across scans", batch0.map { it.symbol } != batch1.map { it.symbol })
    }

    @Test
    fun searchCoinsMatchesPrefixesNamesPersianAliasesAndRemoteSources() {
        val sampleCatalog = listOf(
            MarketSearchResult("PEPEUSDT", "PEPE", "PEPE / USDT", price = 0.000018, change24hPct = 5.4, quoteVolume24h = 250_000_000.0, sources = listOf("BINANCE", "OKX")),
            MarketSearchResult("PENDLEUSDT", "PENDLE", "PENDLE / USDT", price = 4.2, change24hPct = 3.1, quoteVolume24h = 90_000_000.0, sources = listOf("BINANCE", "GATE")),
            MarketSearchResult("KASPUSDT", "KASP", "KASP / USDT", price = 0.14, change24hPct = 2.0, quoteVolume24h = 18_000_000.0, sources = listOf("MEXC")),
            MarketSearchResult("ZROUSDT", "ZRO", "ZRO / USDT", price = 3.9, change24hPct = -1.2, quoteVolume24h = 45_000_000.0, sources = listOf("OKX", "KUCOIN"))
        )
        val remoteHits = listOf(
            MarketSearchResult("ZROUSDT", "ZRO", "LayerZero", sources = listOf("COINGECKO"), marketCapRank = 68),
            MarketSearchResult("CHILLGUYUSDT", "CHILLGUY", "Just a chill guy", sources = listOf("COINGECKO"), marketCapRank = 185)
        )

        val prefixRes = MarketDataRepository.filterAndRankSearchResults("PE", sampleCatalog, remoteHits)
        assertTrue("Prefix 'PE' should find PEPEUSDT and PENDLEUSDT", prefixRes.any { it.symbol == "PEPEUSDT" } && prefixRes.any { it.symbol == "PENDLEUSDT" })

        val projectNameRes = MarketDataRepository.filterAndRankSearchResults("LayerZ", sampleCatalog, remoteHits)
        assertEquals("ZROUSDT", projectNameRes.first().symbol)
        assertTrue("Should enrich merged sources with COINGECKO", "COINGECKO" in projectNameRes.first().sources)
        assertTrue("Should keep live exchange price on enriched hit", projectNameRes.first().price == 3.9)

        val persianRes = MarketDataRepository.filterAndRankSearchResults("سول", sampleCatalog, emptyList())
        assertEquals("SOLUSDT", persianRes.first().symbol)
        assertEquals("PAXGUSDT", MarketDataRepository.normalizeSymbol("طلا"))
        assertEquals("XAGUSD", MarketDataRepository.normalizeSymbol("نقره"))
    }

    @Test
    fun marketTrendPulseAndTechnicalPillarsAndGenesisScoringWorkAccurately() {
        val bullTickers = listOf(
            MarketTicker("BTCUSDT", "BTC", 95_000.0, 3.8, 96_000.0, 91_000.0, 2_500_000_000.0, "BINANCE")
        ) + (1..40).map { i ->
            MarketTicker(
                symbol = "BULL${i}USDT",
                baseAsset = "BULL$i",
                price = 2.0 + i * 0.1,
                change24hPct = if (i <= 34) 4.2 + (i % 5) else -1.1,
                high24h = 2.3 + i * 0.1,
                low24h = 1.9 + i * 0.1,
                quoteVolume24h = 8_000_000.0 + i * 200_000.0,
                source = "BINANCE"
            )
        }
        val bearTickers = listOf(
            MarketTicker("BTCUSDT", "BTC", 82_000.0, -4.6, 86_000.0, 81_500.0, 2_900_000_000.0, "BINANCE")
        ) + (1..40).map { i ->
            MarketTicker(
                symbol = "BEAR${i}USDT",
                baseAsset = "BEAR$i",
                price = 2.0 + i * 0.1,
                change24hPct = if (i <= 35) -5.5 - (i % 4) else 0.9,
                high24h = 2.4 + i * 0.1,
                low24h = 1.7 + i * 0.1,
                quoteVolume24h = 8_000_000.0 + i * 200_000.0,
                source = "BINANCE"
            )
        }

        val btcBull = generateTrendBars(120, 90_000.0, +0.004)
        val btcBear = generateTrendBars(120, 90_000.0, -0.004)

        val bullPulse = MarketTrendEngine.compute(bullTickers, btcBull)
        val bearPulse = MarketTrendEngine.compute(bearTickers, btcBear)

        assertEquals(SignalDirection.LONG, bullPulse.direction)
        assertTrue("Bull market score should be > 65", bullPulse.score0To100 > 65.0)
        assertTrue("Bull advancing breadth should be > 75%", bullPulse.advancingPct > 75.0)

        assertEquals(SignalDirection.SHORT, bearPulse.direction)
        assertTrue("Bear market score should be < 35", bearPulse.score0To100 < 35.0)
        assertTrue("Bear declining breadth should be > 75%", bearPulse.decliningPct > 75.0)

        // Technical 5-pillar breakdown must exist alongside strictly 16 engines
        val strongAlt = generateTrendBars(180, 10.0, +0.0075)
        val tech = TechnicalBrainEngine.analyze(strongAlt)
        assertEquals(16, tech.engines.size)
        val expectedPillars = listOf("روند", "ساختار", "SMC", "مومنتوم", "حجم")
        assertEquals(expectedPillars.toSet(), tech.pillarScores.keys)
        assertTrue("All 5 technical pillar scores must be within [0.2..9.8]", tech.pillarScores.values.all { it in 0.2..9.8 })

        // Genesis Lesson 46 must measure genuine 5-bar relative strength vs BTC
        val flatBtc = generateTrendBars(180, 90_000.0, -0.0030)
        val mtf = listOf("15m", "1h", "4h", "1d").map {
            TimeframeAlignment(it, SignalDirection.LONG, 0.8, "صعودی", 62.0, 26.0, true)
        }
        val genesisOutperform = Genesis64Engine.evaluate(strongAlt, tech, healthyContract(strongAlt.size), mtf, neutralNews(), flatBtc)
        val genesisSameAsBtc = Genesis64Engine.evaluate(strongAlt, tech, healthyContract(strongAlt.size), mtf, neutralNews(), strongAlt)
        assertEquals(64, genesisOutperform.lessons.size)
        assertEquals(8, genesisOutperform.domains.size)
        val l46Outperform = genesisOutperform.lessons.first { it.id == 46 }.score0To10
        val l46Same = genesisSameAsBtc.lessons.first { it.id == 46 }.score0To10
        assertTrue("Lesson 46 should score higher when alt outperforms BTC ($l46Outperform vs $l46Same)", l46Outperform > l46Same + 0.5)
    }

    @Test
    fun carbonForecastAndPriceActionAndIchimokuAreAccurateAndTradeGrade() {
        val bullBars = generateTrendBars(180, 100.0, +0.0065)
        val bearBars = generateTrendBars(180, 100.0, -0.0065)

        val bullTech = TechnicalBrainEngine.analyze(bullBars)
        val bearTech = TechnicalBrainEngine.analyze(bearBars)

        // Strictly 16 engines preserved!
        assertEquals(16, bullTech.engines.size)
        assertEquals(16, bearTech.engines.size)

        // Full 8-Factor Ichimoku Kinko Hyo validation
        assertEquals("ABOVE", bullTech.ichimoku.priceVsCloud)
        assertEquals("BELOW", bearTech.ichimoku.priceVsCloud)
        assertTrue("Bull Ichimoku score > 6.5 (got ${bullTech.ichimoku.score0To10})", bullTech.ichimoku.score0To10 > 6.5)
        assertTrue("Bear Ichimoku score < 3.5 (got ${bearTech.ichimoku.score0To10})", bearTech.ichimoku.score0To10 < 3.5)
        assertEquals(bullBars.size, bullTech.ichimoku.spanASeries.size)
        assertEquals(bullBars.size, bullTech.ichimoku.kijunSeries.size)

        // Pure Price Action + ER + CHOP bounds
        assertTrue("Efficiency ratio must be in [0..1]", bullTech.priceAction.efficiencyRatio in 0.0..1.0)
        assertTrue("Choppiness index must be in [0..100]", bullTech.priceAction.choppinessIndex in 0.0..100.0)
        assertTrue("Bull Price Action score > Bear Price Action score", bullTech.priceAction.score0To10 > bearTech.priceAction.score0To10)

        // Carbon Master Market Forecast validation on Bull & Bear markets
        val histModel = HistoricalBrainEngine.defaultModelState()
        val bullMtf = listOf("15m", "1h", "4h", "1d").map { TimeframeAlignment(it, SignalDirection.LONG, 0.85, "صعودی", 64.0, 29.0, true) }
        val bearMtf = listOf("15m", "1h", "4h", "1d").map { TimeframeAlignment(it, SignalDirection.SHORT, 0.85, "نزولی", 36.0, 29.0, true) }

        val bullGenesis = Genesis64Engine.evaluate(bullBars, bullTech, healthyContract(bullBars.size), bullMtf, neutralNews(), bullBars)
        val bullHist = HistoricalBrainEngine.evaluate(bullBars, histModel, bullBars)
        val (bullCons, bullPlan) = TriBrainConsensusEngine.buildConsensusAndPlan(bullTech, bullGenesis, bullHist, bullMtf, neutralNews())
        val bullForecast = MasterMarketForecastEngine.forecast(bullBars, bullTech, bullGenesis, bullHist, bullCons, bullPlan, bullMtf)

        val bearGenesis = Genesis64Engine.evaluate(bearBars, bearTech, healthyContract(bearBars.size), bearMtf, neutralNews(), bearBars)
        val bearHist = HistoricalBrainEngine.evaluate(bearBars, histModel, bearBars)
        val (bearCons, bearPlan) = TriBrainConsensusEngine.buildConsensusAndPlan(bearTech, bearGenesis, bearHist, bearMtf, neutralNews())
        val bearForecast = MasterMarketForecastEngine.forecast(bearBars, bearTech, bearGenesis, bearHist, bearCons, bearPlan, bearMtf)

        assertEquals(100, bullForecast.bullProbPct + bullForecast.sidewaysProbPct + bullForecast.bearProbPct)
        assertEquals(100, bearForecast.bullProbPct + bearForecast.sidewaysProbPct + bearForecast.bearProbPct)
        assertEquals(3, bullForecast.scenarios.size)
        assertEquals(listOf("BULL", "BASE", "BEAR"), bullForecast.scenarios.map { it.id })
        assertTrue("Bull forecast must favor LONG (${bullForecast.bullProbPct}% vs ${bullForecast.bearProbPct}%)", bullForecast.bullProbPct > bullForecast.bearProbPct + 20)
        assertTrue("Bear forecast must favor SHORT (${bearForecast.bearProbPct}% vs ${bearForecast.bullProbPct}%)", bearForecast.bearProbPct > bearForecast.bullProbPct + 20)
        assertTrue("k-NN analogs should match on 180 bars", bullForecast.analog.matchedCount >= 3)
        assertTrue("Upper magnet must be above price", bullForecast.upperMagnetPrice > bullTech.lastClose)
        assertTrue("Lower magnet must be below price", bullForecast.lowerMagnetPrice < bullTech.lastClose)

        // Forecast-aware dashed future projection stays finite and aligned
        val proj = TechnicalBrainEngine.buildFutureProjection(bullTech, bullCons, bullPlan, 12, bullForecast)
        assertEquals(13, proj.size)
        assertTrue("Bull future projection endpoint should be above last price", proj.last().price > bullTech.lastClose)
    }
}

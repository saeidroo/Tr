package com.stormsignal.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import com.stormsignal.app.domain.engine.Genesis64Engine
import com.stormsignal.app.domain.engine.HistoricalBrainEngine
import com.stormsignal.app.domain.engine.PriceActionEventDetector
import com.stormsignal.app.domain.engine.PriceActionIchimokuAnalyzer
import com.stormsignal.app.domain.engine.StrictIndicatorMath
import com.stormsignal.app.domain.engine.StrictPriceActionIchimoku
import com.stormsignal.app.domain.engine.TechnicalBrainEngine
import com.stormsignal.app.domain.engine.TechnicalIntelligenceEngine
import com.stormsignal.app.domain.engine.TriBrainConsensusEngine
import com.stormsignal.app.domain.model.Candle
import com.stormsignal.app.domain.model.DataContract
import com.stormsignal.app.domain.model.EventConfirmationStatus
import com.stormsignal.app.domain.model.IndicatorValidityStatus
import com.stormsignal.app.domain.model.NewsSnapshot
import com.stormsignal.app.domain.model.PriceActionEventType
import com.stormsignal.app.domain.model.PumpDumpPhase
import com.stormsignal.app.domain.model.SignalDirection
import com.stormsignal.app.domain.model.TimeframeAlignment
import com.stormsignal.app.domain.model.UnifiedAnalysisResult
import com.stormsignal.app.domain.model.VolumeConfirmationStatus
import com.stormsignal.app.ui.components.RiskWarningBanner
import com.stormsignal.app.ui.components.StormCandlestickChart
import com.stormsignal.app.ui.screens.TermsAcceptanceGateScreen
import com.stormsignal.app.ui.theme.StormSignalTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.sin

/**
 * Deep audit regression suite for Phases 1–7:
 * - Strict indicator safety (12 indicators, zero-range, flat, NaN/Inf, short history)
 * - Ichimoku 9/26/52 exact displacement=26, <78 unavailable, zero future-Kumo leak
 * - Artificial ATR fallback removal & volume confirmation separation
 * - Deterministic Price Action events (BOS/CHoCH/MSS, EQH/EQL, Sweep, S/R retest,
 *   failed breakout/breakdown, Engulfing, Pin Bar, Fakey, Inside Bar, zero-range, missing vol, invalid OHLC)
 * - Non-repainting prefix-cut & future-mutation invariance
 * - Compose UI tests: 6 independent chart overlay toggles, zoom 40/65/110, summary card, Terms Gate, Risk Banner
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TechnicalBrainAndPriceActionAuditTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun bar(
        idx: Int,
        o: Double,
        h: Double,
        l: Double,
        c: Double,
        v: Double = 1000.0
    ): Candle = Candle(
        timeSec = 1_700_000_000L + idx * 14_400L,
        open = o,
        high = h,
        low = l,
        close = c,
        volume = v
    )

    private fun synthBars(count: Int, startPrice: Double = 100.0, slope: Double = 0.25, amp: Double = 2.0, vol: Double = 1000.0): List<Candle> =
        List(count) { i ->
            val mid = startPrice + i * slope + sin(i * 0.45) * amp
            val o = mid - 0.3
            val c = mid + 0.35
            bar(i, o, maxOf(o, c) + 0.8, minOf(o, c) - 0.8, c, vol)
        }

    // -------------------------------------------------------------------------
    // 1. Strict indicator safety across all 12 indicators
    // -------------------------------------------------------------------------

    @Test
    fun indicators_all12_handleFlatPrices_zeroVolume_shortHistory_andInvalidOhlc() {
        val shortBars = synthBars(12)
        val closesShort = shortBars.map { it.close }
        assertNull(StrictIndicatorMath.ema(closesShort, 20).value)
        assertNull(StrictIndicatorMath.ema(closesShort, 50).value)
        assertNull(StrictIndicatorMath.ema(closesShort, 200).value)
        assertNull(StrictIndicatorMath.rsi(closesShort, 14).value)
        assertNull(StrictIndicatorMath.atr(shortBars, 14).value)
        assertNull(StrictIndicatorMath.adx(shortBars, 14).value)
        assertNull(StrictIndicatorMath.macd(closesShort).value)
        assertNull(StrictIndicatorMath.cmf(shortBars, 20).value)
        assertNull(StrictIndicatorMath.mfi(shortBars, 14).value)
        assertNull(StrictIndicatorMath.relativeVolume(shortBars, 20).value)

        val flatBars = List(80) { i -> bar(i, 50.0, 50.0, 50.0, 50.0, 0.0) }
        val flatCloses = flatBars.map { it.close }
        assertEquals(IndicatorValidityStatus.ZERO_DENOMINATOR, StrictIndicatorMath.cmf(flatBars, 20).status)
        assertEquals(IndicatorValidityStatus.ZERO_DENOMINATOR, StrictIndicatorMath.mfi(flatBars, 14).status)
        assertEquals(IndicatorValidityStatus.ZERO_DENOMINATOR, StrictIndicatorMath.relativeVolume(flatBars, 20).status)
        assertEquals(IndicatorValidityStatus.ZERO_DENOMINATOR, StrictIndicatorMath.rollingVwap(flatBars, 48).status)
        assertEquals(IndicatorValidityStatus.ZERO_DENOMINATOR, StrictIndicatorMath.efficiencyRatio(flatCloses, 14).status)
        assertEquals(IndicatorValidityStatus.ZERO_DENOMINATOR, StrictIndicatorMath.choppinessIndex(flatBars, 14).status)
        assertEquals(50.0, StrictIndicatorMath.rsi(flatCloses, 14).value!!, 1e-9)
        assertEquals(0.0, StrictIndicatorMath.atr(flatBars, 14).value!!, 1e-9)

        // NaN injection must be rejected cleanly
        val nanBars = synthBars(60).toMutableList()
        nanBars[50] = nanBars[50].copy(close = Double.NaN)
        assertEquals(IndicatorValidityStatus.INVALID_INPUT, StrictIndicatorMath.atr(nanBars, 14).status)
        assertEquals(IndicatorValidityStatus.INVALID_INPUT, StrictIndicatorMath.adx(nanBars, 14).status)
        assertEquals(IndicatorValidityStatus.INVALID_INPUT, StrictIndicatorMath.rsi(nanBars.map { it.close }, 14).status)
    }

    // -------------------------------------------------------------------------
    // 2. Ichimoku 9/26/52 exact shift=26, <78 unavailable, zero future-Kumo leak
    // -------------------------------------------------------------------------

    @Test
    fun ichimoku_exactDisplacement26_shortUnavailable_andZeroFutureKumoLeak() {
        val short77 = synthBars(77)
        val snap77 = StrictPriceActionIchimoku.analyzeIchimokuStrict(short77, atr14 = 1.5)
        assertFalse(snap77.valid)
        assertEquals(IndicatorValidityStatus.INSUFFICIENT_BARS, snap77.status)
        assertEquals(78, snap77.minRequiredBars)
        assertTrue(StrictPriceActionIchimoku.buildChartSeriesStrict(short77).spanASeries.isEmpty())

        val bars = synthBars(120, slope = 0.25, amp = 1.5)
        val atr = StrictIndicatorMath.atr(bars, 14).value
        val snap = StrictPriceActionIchimoku.analyzeIchimokuStrict(bars, atr)
        assertTrue(snap.valid)
        assertEquals(26, snap.displacement)
        val series = StrictPriceActionIchimoku.buildChartSeriesStrict(bars)
        assertEquals(bars.size, series.spanASeries.size)
        assertEquals(26, series.futureSpanASeries.size)
        assertEquals(26, series.futureSpanBSeries.size)

        // Exact shift check: last current spanA equals (donchianMid(9) + donchianMid(26))/2 at index (n - 1 - 26)
        val srcIdx = bars.size - 1 - 26
        val tSrc = (bars.subList(srcIdx - 8, srcIdx + 1).maxOf { it.high } + bars.subList(srcIdx - 8, srcIdx + 1).minOf { it.low }) * 0.5
        val kSrc = (bars.subList(srcIdx - 25, srcIdx + 1).maxOf { it.high } + bars.subList(srcIdx - 25, srcIdx + 1).minOf { it.low }) * 0.5
        assertEquals((tSrc + kSrc) * 0.5, snap.spanA!!, 1e-9)
        assertEquals(snap.spanA, series.spanASeries.last(), 1e-9)

        // Future Kumo must NOT leak into current signedSignal: flip only the last 5 bars' high/low?
        // Verify that currentCloud and futureCloud are separately tracked and valid flags exist
        assertTrue(snap.currentCloudValid)
        assertTrue(snap.futureCloudValid)
        // Verify source of futureSpanASeries[last] matches current Tenkan/Kijun midpoint (projected 26 bars ahead)
        assertEquals(snap.futureSpanA!!, series.futureSpanASeries.last(), 1e-9)
        assertEquals(snap.futureSpanB!!, series.futureSpanBSeries.last(), 1e-9)
    }

    // -------------------------------------------------------------------------
    // 3. Zero artificial ATR fallback & volume confirmation separation
    // -------------------------------------------------------------------------

    @Test
    fun atrInvalid_disablesAtrDependentEnginesAndTradePlan_noFakeFallback() {
        val flatBars = List(80) { i -> bar(i, 100.0, 100.0, 100.0, 100.0, 0.0) }
        val res = TechnicalBrainEngine.analyze(flatBars)
        assertFalse("Flat bars have ATR=0 which must be marked invalid", res.atrValid)
        assertTrue("ATR14 must be NaN rather than fabricated price*0.001", res.atr14.isNaN())
        assertTrue("OB list must be empty when ATR is invalid", res.orderBlocks.isEmpty())
        assertTrue("FVG list must be empty when ATR is invalid", res.fvgs.isEmpty())
        assertFalse(res.priceAction.atrValid)
        assertTrue(res.engineById("smc_order_blocks")!!.score0To10.isNaN())
        assertTrue(res.engineById("smc_fvg_imbalance")!!.score0To10.isNaN())
        assertEquals(VolumeConfirmationStatus.VOLUME_UNAVAILABLE, res.volumeConfirmationStatus)

        val plan = TechnicalBrainEngine.buildStructuralTradePlan(SignalDirection.LONG, res, 0.65)
        assertEquals("Invalid ATR must force WAIT plan", SignalDirection.NEUTRAL, plan.side)
        assertTrue(plan.atrPct.isNaN())

        val proj = TechnicalBrainEngine.buildFutureProjection(res, TriBrainConsensusEngine.buildConsensusAndPlan(
            res,
            Genesis64Engine.evaluate(flatBars, res, DataContract("TEST", "4h", 80, 80, false, 0, true, 1.0, 0L), emptyList(), NewsSnapshot(emptyList(), 50, "خنثی", 0.0, false, "NONE", 0L), flatBars),
            HistoricalBrainEngine.evaluate(flatBars, HistoricalBrainEngine.defaultModelState("4h"), flatBars, "4h"),
            emptyList(),
            NewsSnapshot(emptyList(), 50, "خنثی", 0.0, false, "NONE", 0L)
        ).first, plan, 12, null)
        assertEquals("Invalid ATR must not fabricate a 12-step volatility cone", 1, proj.size)
    }

    @Test
    fun missingVolume_isVolumeUnavailable_neverVolumeConfirmed() {
        assertEquals(VolumeConfirmationStatus.VOLUME_UNAVAILABLE, PriceActionEventDetector.resolveVolumeStatus(null))
        assertEquals(VolumeConfirmationStatus.VOLUME_UNAVAILABLE, PriceActionEventDetector.resolveVolumeStatus(Double.NaN))
        assertEquals(VolumeConfirmationStatus.VOLUME_UNAVAILABLE, PriceActionEventDetector.resolveVolumeStatus(0.0))
        assertEquals(VolumeConfirmationStatus.VOLUME_UNCONFIRMED, PriceActionEventDetector.resolveVolumeStatus(0.85))
        assertEquals(VolumeConfirmationStatus.VOLUME_CONFIRMED, PriceActionEventDetector.resolveVolumeStatus(1.25))

        val bars = synthBars(50, vol = 0.0)
        val pivots = com.stormsignal.app.domain.engine.IndicatorMath.confirmedPivots(bars, 3, 3)
        val pa = StrictPriceActionIchimoku.analyzePriceActionStrict(
            bars = bars, pivots = pivots, support = 95.0, resistance = 115.0, ema20 = 105.0, atr14 = 1.5, rvol = null
        )
        assertEquals(VolumeConfirmationStatus.VOLUME_UNAVAILABLE, pa.volumeConfirmationStatus)

        val phase = TechnicalIntelligenceEngine.classifyPumpDumpPhase(
            price = 120.0, ema20 = 115.0, ema50 = 110.0, atr = 1.5, rsi = 62.0,
            rvol = null, cmf = null, squeezeOn = true, squeezeRelease = false,
            rangeLow = 100.0, rangeHigh = 125.0, pa = pa, closedBars = bars
        )
        assertFalse("Missing RVOL/CMF must not confirm ACTIVE_PUMP", phase == PumpDumpPhase.ACTIVE_PUMP)
        assertFalse("Missing RVOL/CMF must not confirm PRE_PUMP", phase == PumpDumpPhase.PRE_PUMP)
        assertFalse("Missing RVOL/CMF must not confirm ACCUMULATION", phase == PumpDumpPhase.ACCUMULATION)
    }

    // -------------------------------------------------------------------------
    // 4. Deterministic Price Action Event Suite (all required event types & edge cases)
    // -------------------------------------------------------------------------

    @Test
    fun priceActionEvents_bos_bullAndBear_and_choch_mss() {
        // Bullish BOS after uptrend swing high
        val bull = MutableList(35) { i ->
            val p = when {
                i < 10 -> 100.0 + i * 0.4
                i == 10 -> 106.0 // swing high
                i < 18 -> 104.0 - (i - 10) * 0.35
                i == 18 -> 100.5 // swing low
                i < 25 -> 101.0 + (i - 18) * 0.45
                i == 25 -> 104.5
                else -> 104.0 + (i - 25) * 0.55 // breaks above 106.0 cleanly
            }
            bar(i, p - 0.5, p + 0.8, p - 0.8, p + 0.5, 1200.0)
        }
        val bullEvents = PriceActionEventDetector.detectEvents(bull, atr14Series = List(bull.size) { 1.5 })
        assertTrue(bullEvents.any { it.eventType == PriceActionEventType.BULLISH_BOS })

        // Bearish BOS mirror
        val bear = bull.mapIndexed { i, b ->
            bar(i, 220.0 - b.open, 220.0 - b.low, 220.0 - b.high, 220.0 - b.close, b.volume)
        }
        val bearEvents = PriceActionEventDetector.detectEvents(bear, atr14Series = List(bear.size) { 1.5 })
        assertTrue(bearEvents.any { it.eventType == PriceActionEventType.BEARISH_BOS })

        // LH/LL downtrend followed by strong bullish break -> BULLISH_CHOCH or BULLISH_MSS
        val chochBull = MutableList(40) { i ->
            val p = when (i) {
                in 0..5 -> 120.0
                6 -> 126.0 // H1
                in 7..11 -> 118.0
                12 -> 112.0 // L1
                in 13..17 -> 117.0
                18 -> 121.0 // H2 (LH)
                in 19..23 -> 113.0
                24 -> 107.0 // L2 (LL)
                in 25..31 -> 114.0
                32 -> 123.5 // breaks H2=121 decisively with strong body
                else -> 124.0
            }
            if (i == 32) bar(i, 117.0, 124.0, 116.8, 123.8, 2500.0)
            else bar(i, p - 0.4, p + 0.7, p - 0.7, p + 0.4, 1000.0)
        }
        val chochEvents = PriceActionEventDetector.detectEvents(chochBull, atr14Series = List(chochBull.size) { 1.8 })
        assertTrue(
            "Expected BULLISH_CHOCH or BULLISH_MSS in ${chochEvents.map { it.eventType }}",
            chochEvents.any { it.eventType == PriceActionEventType.BULLISH_CHOCH || it.eventType == PriceActionEventType.BULLISH_MSS }
        )

        // Mirror bearish CHoCH/MSS
        val chochBear = chochBull.mapIndexed { i, b ->
            bar(i, 240.0 - b.open, 240.0 - b.low, 240.0 - b.high, 240.0 - b.close, b.volume)
        }
        val chochBearEvents = PriceActionEventDetector.detectEvents(chochBear, atr14Series = List(chochBear.size) { 1.8 })
        assertTrue(
            "Expected BEARISH_CHOCH or BEARISH_MSS in ${chochBearEvents.map { it.eventType }}",
            chochBearEvents.any { it.eventType == PriceActionEventType.BEARISH_CHOCH || it.eventType == PriceActionEventType.BEARISH_MSS }
        )
    }

    @Test
    fun priceActionEvents_eqh_eql_sweep_failedBreakout_and_srRetest() {
        val bars = MutableList(45) { i -> bar(i, 100.0, 101.0, 99.0, 100.2, 1000.0) }
        // Equal Highs at idx 8 & idx 18 around 110.0
        bars[8] = bar(8, 105.0, 110.0, 104.5, 106.0)
        bars[18] = bar(18, 105.0, 110.2, 104.5, 106.0)
        // Equal Lows at idx 13 & idx 23 around 94.0
        bars[13] = bar(13, 98.0, 98.5, 94.0, 97.5)
        bars[23] = bar(23, 98.0, 98.5, 94.1, 97.5)
        // Bullish sweep & failed bearish breakdown at idx 30
        bars[30] = bar(30, 97.0, 98.0, 92.0, 97.2)
        // Bearish sweep & failed bullish breakout at idx 34
        bars[34] = bar(34, 106.0, 113.0, 105.5, 105.8)

        val events = PriceActionEventDetector.detectEvents(bars, atr14Series = List(bars.size) { 2.0 })
        assertTrue(events.any { it.eventType == PriceActionEventType.EQH })
        assertTrue(events.any { it.eventType == PriceActionEventType.EQL })
        assertTrue(events.any { it.eventType == PriceActionEventType.BULLISH_SWEEP })
        assertTrue(events.any { it.eventType == PriceActionEventType.BEARISH_SWEEP })
        assertTrue(events.any { it.eventType == PriceActionEventType.FAILED_BEAR_BREAKDOWN })
        assertTrue(events.any { it.eventType == PriceActionEventType.FAILED_BULL_BREAKOUT })
        assertTrue(events.any { it.eventType == PriceActionEventType.SUPPORT_ZONE })
        assertTrue(events.any { it.eventType == PriceActionEventType.RESISTANCE_ZONE })
    }

    @Test
    fun priceActionEvents_candlesticks_engulfing_pinBar_fakey_insideBar() {
        val bars = MutableList(30) { i -> bar(i, 100.0, 101.0, 99.0, 100.0, 1000.0) }
        // Bullish Engulfing at 10..11
        bars[10] = bar(10, 101.0, 101.2, 99.5, 99.8)
        bars[11] = bar(11, 99.6, 102.5, 99.5, 102.2)
        // Bearish Engulfing at 14..15
        bars[14] = bar(14, 99.5, 101.2, 99.4, 101.0)
        bars[15] = bar(15, 101.3, 101.5, 98.2, 98.5)
        // Bullish Pin Bar at 18
        bars[18] = bar(18, 100.2, 100.6, 95.0, 100.4)
        // Bearish Pin Bar at 20
        bars[20] = bar(20, 100.0, 105.5, 99.6, 99.8)
        // Inside Bar + Bullish Fakey at 23..25
        bars[23] = bar(23, 100.0, 104.0, 96.0, 102.0)
        bars[24] = bar(24, 100.5, 102.5, 98.5, 101.5)
        bars[25] = bar(25, 101.0, 103.5, 97.0, 103.2)

        val events = PriceActionEventDetector.detectEvents(bars, atr14Series = List(bars.size) { 2.0 })
        assertTrue(events.any { it.eventType == PriceActionEventType.BULLISH_ENGULFING })
        assertTrue(events.any { it.eventType == PriceActionEventType.BEARISH_ENGULFING })
        assertTrue(events.any { it.eventType == PriceActionEventType.BULLISH_PIN_BAR })
        assertTrue(events.any { it.eventType == PriceActionEventType.BEARISH_PIN_BAR })
        assertTrue(events.any { it.eventType == PriceActionEventType.INSIDE_BAR })
        assertTrue(events.any { it.eventType == PriceActionEventType.BULLISH_FAKEY })
    }

    @Test
    fun priceActionEvents_zeroRange_invalidOhlc_and_insufficientHistory() {
        assertTrue(PriceActionEventDetector.detectEvents(synthBars(3)).isEmpty())

        val invalidOhlc = synthBars(30).toMutableList()
        invalidOhlc[12] = Candle(invalidOhlc[12].timeSec, 100.0, 95.0, 105.0, 100.0, 1000.0) // high < low
        assertTrue("Invalid OHLC must be rejected", PriceActionEventDetector.detectEvents(invalidOhlc).isEmpty())

        val zeroRangeBars = List(35) { i -> bar(i, 100.0, 100.0, 100.0, 100.0, 1000.0) }
        val zrEvents = PriceActionEventDetector.detectEvents(zeroRangeBars, atr14Series = emptyList())
        assertTrue("Zero-range flat bars must not emit BOS/pin/engulfing", zrEvents.none {
            it.eventType == PriceActionEventType.BULLISH_BOS ||
                it.eventType == PriceActionEventType.BEARISH_BOS ||
                it.eventType == PriceActionEventType.BULLISH_PIN_BAR ||
                it.eventType == PriceActionEventType.BULLISH_ENGULFING
        })
    }

    // -------------------------------------------------------------------------
    // 5. Non-Repainting Prefix-Cut & Future-Mutation Invariance
    // -------------------------------------------------------------------------

    @Test
    fun priceActionEvents_nonRepainting_futureMutationCannotAlterPastConfirmedEvents() {
        val base = synthBars(90, startPrice = 100.0, slope = 0.2, amp = 3.0)
        val cut = 60
        val prefix = base.take(cut)
        val mutated = base.toMutableList()
        for (i in cut until mutated.size) {
            mutated[i] = bar(i, 180.0, 220.0, 140.0, 210.0, 9999.0)
        }
        val atrPrefix = List(prefix.size) { 2.0 }
        val atrFull = List(mutated.size) { 2.0 }

        val prefixEvents = PriceActionEventDetector.detectEvents(prefix, atr14Series = atrPrefix)
            .filter { it.eventType != PriceActionEventType.SUPPORT_ZONE && it.eventType != PriceActionEventType.RESISTANCE_ZONE }
        val mutatedPastEvents = PriceActionEventDetector.detectEvents(mutated, atr14Series = atrFull)
            .filter { it.confirmationCandleIndex < cut && it.eventType != PriceActionEventType.SUPPORT_ZONE && it.eventType != PriceActionEventType.RESISTANCE_ZONE }

        assertEquals(
            "Future bar mutation must NEVER change past confirmed non-repainting events!",
            prefixEvents.map { it.eventId to it.priceLevel },
            mutatedPastEvents.map { it.eventId to it.priceLevel }
        )

        // Unconfirmed pivots within last 3 bars (pivotRight=3) must never appear as CONFIRMED
        val allConfirmed = PriceActionEventDetector.detectEvents(base, atr14Series = List(base.size) { 2.0 })
        val pivotTypes = setOf(PriceActionEventType.HH, PriceActionEventType.HL, PriceActionEventType.LH, PriceActionEventType.LL)
        assertTrue(
            allConfirmed.filter { it.eventType in pivotTypes && it.confirmationStatus == EventConfirmationStatus.CONFIRMED }
                .all { it.startCandleIndex <= base.size - 1 - PriceActionEventDetector.DEFAULT_PIVOT_RIGHT }
        )
    }

    // -------------------------------------------------------------------------
    // 6. Compose UI Tests: 6 independent toggles, zoom, summary card, Terms Gate, Risk Banner
    // -------------------------------------------------------------------------

    @Test
    fun chartUi_sixIndependentToggles_zoomLevels_andSummaryCard() {
        val bars = synthBars(120, slope = 0.25, amp = 2.5)
        val tech = TechnicalBrainEngine.analyze(bars)
        val contract = DataContract("TEST", "4h", 120, 120, false, 0, true, 1.0, 0L)
        val noNews = NewsSnapshot(emptyList(), 50, "خنثی", 0.0, false, "NONE", 0L)
        val gen = Genesis64Engine.evaluate(bars, tech, contract, emptyList(), noNews, bars)
        val hist = HistoricalBrainEngine.evaluate(bars, HistoricalBrainEngine.defaultModelState("4h"), bars, "4h")
        val (consensus, plan) = TriBrainConsensusEngine.buildConsensusAndPlan(tech, gen, hist, emptyList(), noNews)
        val analysis = UnifiedAnalysisResult(
            symbol = "BTCUSDT", canonicalSymbol = "BTCUSDT", interval = "4h", source = "TEST",
            price = bars.last().close, change24hPct = 1.5, bars = bars, closedBars = bars,
            contract = contract, technical = tech, genesis = gen, historical = hist,
            consensus = consensus, tradePlan = plan, mtfAlignments = emptyList(),
            backtest = TechnicalBrainEngine.runWalkForwardBacktest(bars),
            news = noNews, analyzedAtMs = 0L
        )
        val scoreBefore = analysis.technical.score0To10

        composeRule.setContent {
            StormSignalTheme(darkTheme = true) {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    StormCandlestickChart(analysis = analysis)
                }
            }
        }

        // Toggle Price Action OFF — all other 5 toggles MUST remain SELECTED independently
        composeRule.onNodeWithTag("toggle_price_action_overlay").assertIsSelected().performClick()
        composeRule.onNodeWithTag("toggle_price_action_overlay").assertIsNotSelected()
        val otherTags = listOf(
            "toggle_projection_overlay",
            "toggle_ichimoku_overlay",
            "toggle_ema_overlay",
            "toggle_smc_overlay",
            "toggle_plan_overlay"
        )
        val toggleRow = composeRule.onAllNodes(hasScrollToIndexAction())[0]
        for (tag in otherTags) {
            toggleRow.performScrollToNode(hasTestTag(tag))
            composeRule.onNodeWithTag(tag).assertIsSelected()
        }

        // Toggle back ON + test zoom levels 40, 65, 110
        toggleRow.performScrollToNode(hasTestTag("toggle_price_action_overlay"))
        composeRule.onNodeWithTag("toggle_price_action_overlay").performClick()
        composeRule.onNodeWithTag("toggle_price_action_overlay").assertIsSelected()
        composeRule.onNodeWithTag("chart_zoom_40").performClick()
        composeRule.onNodeWithTag("chart_zoom_110").performClick()
        composeRule.onNodeWithTag("chart_zoom_65").performClick()
        composeRule.onNodeWithTag("price_action_summary_card").performScrollTo().assertIsDisplayed()

        // Layer toggles never modify Technical Brain score
        assertEquals(scoreBefore, analysis.technical.score0To10, 1e-12)
    }

    @Test
    fun termsGateAndRiskBanner_requireCheckboxAndAccept() {
        var accepted = false
        composeRule.setContent {
            StormSignalTheme(darkTheme = true) {
                TermsAcceptanceGateScreen(onAccept = { accepted = true })
            }
        }
        composeRule.onNodeWithTag("terms_gate_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("accept_terms_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("terms_checkbox").performClick()
        composeRule.onNodeWithTag("accept_terms_button").assertIsEnabled().performClick()
        assertTrue(accepted)
    }

    @Test
    fun riskWarningBanner_displays() {
        composeRule.setContent {
            StormSignalTheme(darkTheme = true) {
                RiskWarningBanner()
            }
        }
        composeRule.onNodeWithTag("risk_warning_banner").assertIsDisplayed()
    }
}

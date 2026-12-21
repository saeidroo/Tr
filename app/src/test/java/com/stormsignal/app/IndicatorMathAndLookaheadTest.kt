package com.stormsignal.app

import com.stormsignal.app.domain.engine.IndicatorMath
import com.stormsignal.app.domain.engine.StrictIndicatorMath
import com.stormsignal.app.domain.engine.StrictPriceActionIchimoku
import com.stormsignal.app.domain.engine.TechnicalBrainEngine
import com.stormsignal.app.domain.model.Candle
import com.stormsignal.app.domain.model.IndicatorValidityStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sin

class IndicatorMathAndLookaheadTest {

    private fun goldenBars40(): List<Candle> {
        val closes = listOf(
            100.0, 102.0, 101.0, 103.5, 105.0, 104.0, 106.5, 108.0, 107.0, 105.5,
            104.0, 106.0, 107.5, 109.0, 111.0, 110.0, 108.5, 109.5, 112.0, 113.5,
            112.0, 110.5, 109.0, 111.5, 113.0, 115.0, 114.0, 116.5, 118.0, 117.0,
            115.5, 117.5, 119.0, 121.0, 120.0, 122.5, 124.0, 123.0, 125.0, 126.5
        )
        // Start at 2024-01-01 20:00 UTC so 1h bars cross 00:00 UTC at indices 4 and 28
        val startSec = 1_704_139_200L
        return closes.indices.map { i ->
            val close = closes[i]
            val open = if (i == 0) closes[0] else closes[i - 1] + (if (i % 2 == 0) 0.2 else -0.2)
            val high = maxOf(open, close) + 1.2 + (i % 3) * 0.4
            val low = minOf(open, close) - 1.0 - (i % 4) * 0.3
            val vol = 1000.0 + (i % 5) * 250.0 + i * 10.0
            Candle(startSec + i * 3600L, open, high, low, close, vol)
        }
    }

    private fun synthBars(count: Int, volumeOverride: Double? = null, seedOffset: Double = 0.0): List<Candle> {
        val startSec = 1_704_067_200L
        var price = 100.0
        return (0 until count).map { i ->
            val drift = 0.18 + sin((i + seedOffset) * 0.27) * 1.9 + sin((i + seedOffset) * 0.09) * 1.1
            val open = price
            val close = (open + drift).coerceAtLeast(10.0)
            val high = maxOf(open, close) + 0.8 + abs(sin((i + seedOffset) * 0.63)) * 1.4
            val low = (minOf(open, close) - 0.7 - abs(sin((i + seedOffset) * 0.41)) * 1.2).coerceAtLeast(5.0)
            val vol = volumeOverride ?: (1000.0 + (i % 7) * 220.0 + abs(drift) * 300.0)
            price = close
            Candle(startSec + i * 3600L, open, high, low, close, vol)
        }
    }

    @Test
    fun goldenFormulas_matchTaLibAndTradingViewDefaults() {
        val bars = goldenBars40()
        val closes = bars.map { it.close }

        // Strict Wilder RSI(14) & legacy IndicatorMath.rsi(14) must match TA-Lib/TradingView exactly
        assertEquals(73.9130434783, StrictIndicatorMath.rsiSeries(closes, 14)[14]!!, 1e-6)
        assertEquals(74.8155865299, StrictIndicatorMath.rsi(closes, 14).value!!, 1e-6)
        assertEquals(73.9130434783, IndicatorMath.rsi(closes, 14)[14], 1e-6)
        assertEquals(74.8155865299, IndicatorMath.rsi(closes, 14).last(), 1e-6)

        // Wilder ATR(14) seeded from TR[1..14]
        assertEquals(4.7500000000, StrictIndicatorMath.atr(bars.take(15), 14).value!!, 1e-6)
        assertEquals(4.7287403153, StrictIndicatorMath.atr(bars, 14).value!!, 1e-6)
        assertEquals(4.7287403153, IndicatorMath.atr(bars, 14).last(), 1e-6)

        // Wilder ADX(14), +DI, -DI
        val adxStrict = StrictIndicatorMath.adx(bars, 14).value!!
        assertEquals(48.3653709823, adxStrict.adx, 1e-5)
        assertEquals(19.1232692421, adxStrict.plusDi, 1e-5)
        assertEquals(4.4774390180, adxStrict.minusDi, 1e-5)
        val adxLegacy = IndicatorMath.adx(bars, 14)
        assertEquals(48.3653709823, adxLegacy.adx.last(), 1e-5)
        assertEquals(19.1232692421, adxLegacy.plusDi.last(), 1e-5)
        assertEquals(4.4774390180, adxLegacy.minusDi.last(), 1e-5)

        // EMA(20) SMA-seeded
        assertEquals(118.3415520280, StrictIndicatorMath.ema(closes, 20).value!!, 1e-6)
        assertEquals(118.3415520280, IndicatorMath.ema(closes, 20).last(), 1e-6)

        // MACD(12, 26, 9)
        val macdStrict = StrictIndicatorMath.macd(closes, 12, 26, 9).value!!
        assertEquals(4.5689079761, macdStrict.macd, 1e-6)
        assertEquals(4.0743368558, macdStrict.signal, 1e-6)
        assertEquals(0.4945711203, macdStrict.histogram, 1e-6)

        // Bollinger Bands(20, 2.0) population stdev
        val bb = IndicatorMath.bollinger(closes, 20, 2.0)
        assertEquals(117.5250000000, bb.mid.last(), 1e-6)
        assertEquals(127.3965500303, bb.upper.last(), 1e-6)
        assertEquals(107.6534499697, bb.lower.last(), 1e-6)

        // MFI(14) & CMF(20)
        assertEquals(79.1901567394, StrictIndicatorMath.mfi(bars, 14).value!!, 1e-6)
        assertEquals(79.1901567394, IndicatorMath.mfi(bars, 14), 1e-6)
        assertEquals(0.0921381870, StrictIndicatorMath.cmf(bars, 20).value!!, 1e-6)
        assertEquals(0.0921381870, IndicatorMath.cmf(bars, 20), 1e-6)

        // TradingView Supertrend(10, 3.0)
        val st = IndicatorMath.supertrend(bars, 10, 3.0)
        assertEquals(1, st.direction.last())
        assertEquals(111.1174729912, st.line.last(), 1e-5)

        // UTC Daily-Reset Session VWAP
        val vwapUtc = StrictIndicatorMath.sessionVwapUtcSeries(bars)
        assertEquals(101.4985611511, vwapUtc[3]!!, 1e-6)
        assertEquals(104.7666666667, vwapUtc[4]!!, 1e-6) // Reset at 2024-01-02 00:00 UTC!
        assertEquals(120.7160005856, vwapUtc[39]!!, 1e-6)
    }

    @Test
    fun edgeCases_flatPrice_zeroVolume_nanAndInfinity_neverLeakNaNOrFakeValid() {
        val baseSec = 1_704_067_200L
        val flatBars = (0 until 45).map { i ->
            Candle(baseSec + i * 3600L, 100.0, 100.0, 100.0, 100.0, 1000.0)
        }
        val flatCloses = flatBars.map { it.close }
        assertEquals(50.0, StrictIndicatorMath.rsi(flatCloses, 14).value!!, 1e-6)
        assertEquals(0.0, StrictIndicatorMath.atr(flatBars, 14).value!!, 1e-6)
        assertEquals(IndicatorValidityStatus.ZERO_DENOMINATOR, StrictIndicatorMath.cci(flatBars, 20).status)
        assertEquals(IndicatorValidityStatus.ZERO_DENOMINATOR, StrictIndicatorMath.mfi(flatBars, 14).status)
        assertEquals(IndicatorValidityStatus.ZERO_DENOMINATOR, StrictIndicatorMath.choppinessIndex(flatBars, 14).status)
        assertEquals(IndicatorValidityStatus.ZERO_DENOMINATOR, StrictIndicatorMath.efficiencyRatio(flatCloses, 14).status)

        val zeroVolBars = synthBars(80, volumeOverride = 0.0)
        assertEquals(IndicatorValidityStatus.ZERO_DENOMINATOR, StrictIndicatorMath.cmf(zeroVolBars, 20).status)
        assertEquals(IndicatorValidityStatus.ZERO_DENOMINATOR, StrictIndicatorMath.mfi(zeroVolBars, 14).status)
        assertEquals(IndicatorValidityStatus.ZERO_DENOMINATOR, StrictIndicatorMath.rollingVwap(zeroVolBars, 48).status)
        assertNull(StrictIndicatorMath.sessionVwapUtcSeries(zeroVolBars).last())
        assertTrue(IndicatorMath.rollingVwap(zeroVolBars, 48).last().isNaN())

        val nanBars = synthBars(45).toMutableList()
        nanBars[20] = nanBars[20].copy(close = Double.NaN)
        assertEquals(IndicatorValidityStatus.INVALID_INPUT, StrictIndicatorMath.ema(nanBars.map { it.close }, 20).status)
        assertEquals(IndicatorValidityStatus.INVALID_INPUT, StrictIndicatorMath.rsi(nanBars.map { it.close }, 14).status)
        assertEquals(IndicatorValidityStatus.INVALID_INPUT, StrictIndicatorMath.atr(nanBars, 14).status)
        assertEquals(IndicatorValidityStatus.INVALID_INPUT, StrictIndicatorMath.macd(nanBars.map { it.close }).status)

        val infBars = synthBars(45).toMutableList()
        infBars[25] = infBars[25].copy(high = Double.POSITIVE_INFINITY)
        assertEquals(IndicatorValidityStatus.INVALID_INPUT, StrictIndicatorMath.adx(infBars, 14).status)
        assertEquals(IndicatorValidityStatus.INVALID_INPUT, StrictIndicatorMath.cmf(infBars, 20).status)
    }

    @Test
    fun perIndicatorMinimums_markInsufficientAsUnknownAndExcludeFromVoting() {
        // 30 bars: MACD(35), EMA50(50), Ichimoku(78), EMA200(200) must all be N/A & excluded
        val r30 = TechnicalBrainEngine.analyze(synthBars(30))
        assertEquals(IndicatorValidityStatus.INSUFFICIENT_BARS, r30.indicatorValidity["MACD"])
        assertEquals(IndicatorValidityStatus.INSUFFICIENT_BARS, r30.indicatorValidity["EMA50"])
        assertEquals(IndicatorValidityStatus.INSUFFICIENT_BARS, r30.indicatorValidity["EMA200"])
        assertEquals(IndicatorValidityStatus.INSUFFICIENT_BARS, r30.indicatorValidity["ICHIMOKU"])
        assertTrue(r30.macdHist.isNaN())
        assertTrue(r30.ema50.isNaN())
        assertTrue(r30.ema200.isNaN())
        assertFalse(r30.ichimoku.valid)
        assertEquals("UNKNOWN", r30.ichimoku.priceVsCloud)

        val macd30 = r30.engineById("macd_impulse_accel")!!
        val ichi30 = r30.engineById("ichimoku_kinko_hyo")!!
        assertEquals("MACD must have 0 weight at 30 bars", 0.0, macd30.confidence, 1e-9)
        assertTrue("MACD score must be NaN at 30 bars", macd30.score0To10.isNaN())
        assertEquals("Ichimoku must have 0 weight at 30 bars", 0.0, ichi30.confidence, 1e-9)
        assertTrue("Ichimoku score must be NaN at 30 bars", ichi30.score0To10.isNaN())
        assertEquals(
            "Only active (confidence > 0) engines may be counted in bull/bear/neutral",
            r30.engines.count { it.confidence > 0.0 },
            r30.bullCount + r30.bearCount + r30.neutralCount
        )

        // Exact boundary checks: 34 vs 35 (MACD), 49 vs 50 (EMA50), 77 vs 78 (Ichimoku), 199 vs 200 (EMA200)
        assertEquals(IndicatorValidityStatus.INSUFFICIENT_BARS, TechnicalBrainEngine.analyze(synthBars(34)).indicatorValidity["MACD"])
        assertEquals(IndicatorValidityStatus.VALID, TechnicalBrainEngine.analyze(synthBars(35)).indicatorValidity["MACD"])

        assertEquals(IndicatorValidityStatus.INSUFFICIENT_BARS, TechnicalBrainEngine.analyze(synthBars(49)).indicatorValidity["EMA50"])
        assertEquals(IndicatorValidityStatus.VALID, TechnicalBrainEngine.analyze(synthBars(50)).indicatorValidity["EMA50"])

        val r77 = TechnicalBrainEngine.analyze(synthBars(77))
        val r78 = TechnicalBrainEngine.analyze(synthBars(78))
        assertEquals(IndicatorValidityStatus.INSUFFICIENT_BARS, r77.indicatorValidity["ICHIMOKU"])
        assertEquals(0.0, r77.engineById("ichimoku_kinko_hyo")!!.confidence, 1e-9)
        assertEquals(IndicatorValidityStatus.VALID, r78.indicatorValidity["ICHIMOKU"])
        assertTrue(r78.engineById("ichimoku_kinko_hyo")!!.confidence > 0.0)

        assertEquals(IndicatorValidityStatus.INSUFFICIENT_BARS, TechnicalBrainEngine.analyze(synthBars(199)).indicatorValidity["EMA200"])
        assertEquals(IndicatorValidityStatus.VALID, TechnicalBrainEngine.analyze(synthBars(200)).indicatorValidity["EMA200"])

        // Zero-volume bars must exclude volume-dependent engines from voting
        val rZero = TechnicalBrainEngine.analyze(synthBars(80, volumeOverride = 0.0))
        val vp = rZero.engineById("volume_profile_poc_va")!!
        val vwapEng = rZero.engineById("vwap_auction_confluence")!!
        val of = rZero.engineById("orderflow_delta_volume")!!
        assertEquals(0.0, vp.confidence, 1e-9)
        assertTrue(vp.score0To10.isNaN())
        assertEquals(0.0, vwapEng.confidence, 1e-9)
        assertTrue(vwapEng.score0To10.isNaN())
        assertEquals(0.0, of.confidence, 1e-9)
        assertTrue(of.score0To10.isNaN())
        assertTrue(rZero.vwap.isNaN())
        assertTrue(rZero.poc.isNaN())

        // Short MTF alignment must return NaN RSI rather than fake 50.0
        val mtfShort = TechnicalBrainEngine.evaluateTimeframe("1h", synthBars(20))
        assertFalse(mtfShort.available)
        assertTrue("Short MTF RSI must be NaN, not 50.0", mtfShort.rsi.isNaN())
    }

    @Test
    fun prefixCutZeroLookahead_allEnginesAndDetectorsAreStrictlyCausal() {
        val full = synthBars(160, seedOffset = 1.3)
        val fullCloses = full.map { it.close }
        val fullIchiSeries = StrictPriceActionIchimoku.buildChartSeriesStrict(full)
        val fullEma20 = StrictIndicatorMath.emaSeries(fullCloses, 20)
        val fullRsi = StrictIndicatorMath.rsiSeries(fullCloses, 14)
        val fullVwap = StrictIndicatorMath.sessionVwapUtcSeries(full)
        val fullPivots = IndicatorMath.confirmedPivots(full, 3, 3)

        val cuts = listOf(40, 80, 100, 120, 140)
        for (t in cuts) {
            val prefix = full.take(t + 1)
            val prefixCloses = prefix.map { it.close }

            // 1. Confirmed pivots strictly require `right=3` closed confirmation bars
            val pAtT = IndicatorMath.confirmedPivots(prefix, 3, 3)
            assertTrue("No pivot may be confirmed before t-3 at cut=$t", pAtT.all { it.index <= t - 3 })
            val expectedPivots = fullPivots.filter { it.index <= t - 3 }
            assertEquals("Confirmed pivots at cut=$t must match full history truncated to t-3", expectedPivots, pAtT)

            // 2. Core indicator series must be bit-for-bit identical on indices 0..t
            val pEma20 = StrictIndicatorMath.emaSeries(prefixCloses, 20)
            val pRsi = StrictIndicatorMath.rsiSeries(prefixCloses, 14)
            val pVwap = StrictIndicatorMath.sessionVwapUtcSeries(prefix)
            for (i in 0..t) {
                assertEquals("EMA20 mismatch at cut=$t i=$i", fullEma20[i], pEma20[i])
                assertEquals("RSI mismatch at cut=$t i=$i", fullRsi[i], pRsi[i])
                assertEquals("UTC VWAP mismatch at cut=$t i=$i", fullVwap[i], pVwap[i])
            }

            // 3. Strict Ichimoku overlay series strictly causal for t >= 77
            if (t >= 77) {
                val pIchi = StrictPriceActionIchimoku.buildChartSeriesStrict(prefix)
                for (i in 0..t) {
                    assertEquals("Tenkan mismatch at cut=$t i=$i", fullIchiSeries.tenkanSeries[i] ?: Double.NaN, pIchi.tenkanSeries[i] ?: Double.NaN, 0.0)
                    assertEquals("Kijun mismatch at cut=$t i=$i", fullIchiSeries.kijunSeries[i] ?: Double.NaN, pIchi.kijunSeries[i] ?: Double.NaN, 0.0)
                    assertEquals("SpanA mismatch at cut=$t i=$i", fullIchiSeries.spanASeries[i] ?: Double.NaN, pIchi.spanASeries[i] ?: Double.NaN, 0.0)
                    assertEquals("SpanB mismatch at cut=$t i=$i", fullIchiSeries.spanBSeries[i] ?: Double.NaN, pIchi.spanBSeries[i] ?: Double.NaN, 0.0)
                }
            }

            // 4. Full TechnicalBrainEngine determinism: mutating/appending wildly different future bars cannot change analysis at t
            val cleanRes = TechnicalBrainEngine.analyze(prefix)
            val mutatedList = prefix + full.drop(t + 1).map {
                it.copy(open = it.open * 2.5, high = it.high * 3.0, low = it.low * 0.2, close = it.close * 2.2, volume = it.volume * 50.0)
            }
            val reCutRes = TechnicalBrainEngine.analyze(mutatedList.take(t + 1))
            assertEquals("Direction changed with future mutation at cut=$t", cleanRes.direction, reCutRes.direction)
            assertEquals("Score changed with future mutation at cut=$t", cleanRes.score0To100, reCutRes.score0To100, 0.0)
            assertEquals("BOS/CHoCH changed at cut=$t", cleanRes.bosChochFa, reCutRes.bosChochFa)
            assertEquals("OrderBlocks changed at cut=$t", cleanRes.orderBlocks, reCutRes.orderBlocks)
            assertEquals("FVGs changed at cut=$t", cleanRes.fvgs, reCutRes.fvgs)
            assertEquals("Liquidity Sweep changed at cut=$t",
                cleanRes.engineById("smc_liquidity_sweeps")?.signedSignal,
                reCutRes.engineById("smc_liquidity_sweeps")?.signedSignal
            )
            assertEquals(
                "Ichimoku snapshot changed at cut=$t",
                cleanRes.ichimoku.score0To10.isNaN(),
                reCutRes.ichimoku.score0To10.isNaN()
            )
            if (!cleanRes.ichimoku.score0To10.isNaN()) {
                assertEquals("Ichimoku snapshot changed at cut=$t", cleanRes.ichimoku.score0To10, reCutRes.ichimoku.score0To10, 0.0)
            }
            assertNotNull(cleanRes.priceAction.summaryFa)
        }
    }
}

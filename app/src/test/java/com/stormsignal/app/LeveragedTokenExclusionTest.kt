package com.stormsignal.app

import com.stormsignal.app.data.network.MarketDataRepository
import com.stormsignal.app.domain.engine.HistoricalBrainEngine
import com.stormsignal.app.domain.engine.MarketTrendEngine
import com.stormsignal.app.domain.engine.RadarLearningEngine
import com.stormsignal.app.domain.engine.StormRadarEngine
import com.stormsignal.app.domain.engine.StormRegistries
import com.stormsignal.app.domain.model.Candle
import com.stormsignal.app.domain.model.CandleBatch
import com.stormsignal.app.domain.model.DataContract
import com.stormsignal.app.domain.model.MarketTicker
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LeveragedTokenExclusionTest {

    private fun ticker(symbol: String, base: String, price: Double = 2.5, vol: Double = 2_000_000.0, chg: Double = 12.0) =
        MarketTicker(
            symbol = symbol,
            baseAsset = base,
            price = price,
            change24hPct = chg,
            high24h = price * 1.05,
            low24h = price * 0.95,
            quoteVolume24h = vol,
            source = "GATE"
        )

    private fun dummyBatch(symbol: String): CandleBatch {
        val nowSec = 1_700_000_000L
        val bars = (0 until 120).map { i ->
            val p = 10.0 + i * 0.02
            Candle(nowSec - (120 - i) * 14400L, p, p * 1.01, p * 0.99, p * 1.005, 1000.0)
        }
        return CandleBatch(
            requestedSymbol = symbol,
            canonicalSymbol = symbol,
            interval = "4h",
            source = "GATE",
            bars = bars,
            closedBars = bars,
            formingBar = null,
            contract = DataContract(
                source = "GATE",
                interval = "4h",
                rawBars = bars.size,
                closedBarsCount = bars.size,
                droppedFormingBar = false,
                missingBars = 0,
                monotonicOk = true,
                integrityScore = 1.0,
                fetchedAtMs = nowSec * 1000L
            )
        )
    }

    @Test
    fun repositoryAndRegistryExcludeAllLeveragedVariantsAndKeepGenuineSpotCoins() {
        val leveragedBases = listOf(
            "TON4L", "ICP4S", "BTC2L", "ETH2S", "SOL3L", "ADA3S", "XRP5L", "DOGE5S",
            "PEPE10L", "SHIB10S", "AVAX15L", "LINK20S", "BTCUP", "ETHDOWN", "BNBBULL", "XRPBEAR",
            "DOGEHALF", "LTCHEDGE", "SOL2X", "BTC3X", "ETH4X", "TON5X", "TON_4L", "ICP-4S", "1INCH3L", "1000PEPE4S"
        )
        leveragedBases.forEach { base ->
            assertTrue("Expected leveraged base to be excluded: $base", MarketDataRepository.isLeveragedBase(base))
            assertTrue("Expected StormRegistries.isExcludedBase($base) == true", StormRegistries.isExcludedBase(base))
        }

        val spotBases = listOf(
            "TON", "ICP", "BTC", "ETH", "SOL", "JUP", "SYRUP", "POL", "LSK", "1000PEPE", "C98", "X2Y2", "SUI", "APT", "ARB", "OP"
        )
        spotBases.forEach { base ->
            assertFalse("Expected legitimate spot base to be kept: $base", MarketDataRepository.isLeveragedBase(base))
            assertFalse("Expected StormRegistries.isExcludedBase($base) == false", StormRegistries.isExcludedBase(base))
        }
    }

    @Test
    fun radarSelectTargetsExcludesLeveragedTokensIncluding4LAnd4SAndFormattedSymbols() {
        val mixed = listOf(
            ticker("TON4LUSDT", "TON4L"),
            ticker("ICP4SUSDT", "ICP4S"),
            ticker("TON 4L USDT", "TON 4L"),
            ticker("ICP_4S_USDT", "ICP_4S"),
            ticker("BTC2LUSDT", "BTC2L"),
            ticker("ETH3SUSDT", "ETH3S"),
            ticker("SOL5LUSDT", "SOL5L"),
            ticker("XRP10SUSDT", "XRP10S"),
            ticker("BTCUPUSDT", "BTCUP"),
            ticker("ETHBEARUSDT", "ETHBEAR"),
            ticker("DOGEHALFUSDT", "DOGEHALF"),
            ticker("JUPUSDT", "JUP"),
            ticker("SYRUPUSDT", "SYRUP"),
            ticker("SUIUSDT", "SUI"),
            ticker("PEPEUSDT", "PEPE")
        )

        val selected = StormRadarEngine.selectMarketTargets(
            allTickers = mixed,
            excludeMajors = true,
            batchCursor = 0,
            maxTargets = null
        )
        val symbols = selected.map { it.symbol }.toSet()

        assertFalse(symbols.contains("TON4LUSDT"))
        assertFalse(symbols.contains("ICP4SUSDT"))
        assertFalse(symbols.contains("TON 4L USDT"))
        assertFalse(symbols.contains("ICP_4S_USDT"))
        assertFalse(symbols.contains("BTC2LUSDT"))
        assertFalse(symbols.contains("ETH3SUSDT"))
        assertFalse(symbols.contains("SOL5LUSDT"))
        assertFalse(symbols.contains("XRP10SUSDT"))
        assertFalse(symbols.contains("BTCUPUSDT"))
        assertFalse(symbols.contains("ETHBEARUSDT"))
        assertFalse(symbols.contains("DOGEHALFUSDT"))

        assertTrue(symbols.contains("JUPUSDT"))
        assertTrue(symbols.contains("SYRUPUSDT"))
        assertTrue(symbols.contains("SUIUSDT"))
        assertTrue(symbols.contains("PEPEUSDT"))
    }

    @Test
    fun radarRunLiveScanCoreExcludesLeveragedTokensFromAllOutputsAndNeverFetchesTheirCandles() = runBlocking {
        val fetchedSymbols = mutableListOf<String>()
        val mixed = listOf(
            ticker("TON4LUSDT", "TON4L", vol = 5_000_000.0, chg = 35.0),
            ticker("ICP4SUSDT", "ICP4S", vol = 4_000_000.0, chg = -28.0),
            ticker("SOL3LUSDT", "SOL3L", vol = 3_000_000.0, chg = 22.0),
            ticker("JUPUSDT", "JUP", vol = 6_000_000.0, chg = 4.5),
            ticker("SUIUSDT", "SUI", vol = 8_000_000.0, chg = 3.2)
        )

        val engine = StormRadarEngine(MarketDataRepository())
        val output = engine.runLiveScanCore(
            radarModel = RadarLearningEngine.defaultModelState(),
            histModel = HistoricalBrainEngine.defaultModelState("4h"),
            interval = "4h",
            excludeMajors = true,
            mtfTimeframes = listOf("4h"),
            interBatchDelayMs = 0L,
            fetchTickers = { mixed },
            fetchCandles = { sym, _, _, _, _ ->
                fetchedSymbols.add(sym)
                dummyBatch(sym)
            }
        )

        val allReturned = (
            output.candidates.map { it.symbol } +
                output.topGainers.map { it.symbol } +
                output.topLosers.map { it.symbol } +
                output.topVolume.map { it.symbol } +
                output.newListings.map { it.symbol } +
                fetchedSymbols
            ).toSet()

        assertFalse("TON4LUSDT must never be fetched or returned", allReturned.contains("TON4LUSDT"))
        assertFalse("ICP4SUSDT must never be fetched or returned", allReturned.contains("ICP4SUSDT"))
        assertFalse("SOL3LUSDT must never be fetched or returned", allReturned.contains("SOL3LUSDT"))
        assertTrue(allReturned.contains("JUPUSDT"))
        assertTrue(allReturned.contains("SUIUSDT"))
    }

    @Test
    fun marketTrendEngineIgnoresLeveragedTokens() {
        val mixed = listOf(
            ticker("TON4LUSDT", "TON4L", vol = 5_000_000.0, chg = 45.0),
            ticker("ICP4SUSDT", "ICP4S", vol = 4_000_000.0, chg = -40.0),
            ticker("JUPUSDT", "JUP", vol = 5_000_000.0, chg = 2.0),
            ticker("BTCUSDT", "BTC", price = 90_000.0, vol = 500_000_000.0, chg = 1.5)
        )
        val pulse = MarketTrendEngine.compute(mixed)
        assertEquals(2, pulse.totalCoinsEvaluated)
    }
}

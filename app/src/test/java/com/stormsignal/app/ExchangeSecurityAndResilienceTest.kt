package com.stormsignal.app

import com.stormsignal.app.data.network.MarketDataRepository
import com.stormsignal.app.domain.engine.PreviousDayCandleAnalyzer
import com.stormsignal.app.domain.model.MarketTicker
import com.stormsignal.app.domain.model.SignalDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class ExchangeSecurityAndResilienceTest {

    private fun fixture(name: String): String {
        val stream = javaClass.classLoader!!.getResourceAsStream("fixtures/exchanges/$name")
            ?: error("Missing fixture: $name")
        return stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    }

    private fun repoRoot(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        return if (File(cwd, "settings.gradle.kts").exists()) cwd else cwd.parentFile ?: cwd
    }

    @Test
    fun security_noFirebaseOrAppCheckDependencies_noSecretsInEnvExample() {
        val root = repoRoot()
        val rootGradle = File(root, "build.gradle.kts").readText(Charsets.UTF_8)
        val buildGradle = File(root, "app/build.gradle.kts").readText(Charsets.UTF_8)
        val catalog = File(root, "gradle/libs.versions.toml").readText(Charsets.UTF_8)
        val props = File(root, "gradle.properties").readText(Charsets.UTF_8)

        assertFalse("Root Gradle must not include google-services plugin", rootGradle.contains("google.services"))
        assertFalse("App Gradle must not include google-services plugin", buildGradle.contains("google.services"))
        assertFalse("App Gradle must not include any firebase dependency", buildGradle.contains("firebase", ignoreCase = true))
        assertFalse("Version catalog must not include firebase libraries", catalog.contains("firebase", ignoreCase = true))
        assertFalse("Version catalog must not include google-services plugin", catalog.contains("google-services", ignoreCase = true))
        assertFalse("gradle.properties must not include googleServices property", props.contains("googleServices", ignoreCase = true))
        assertFalse("google-services.json must be removed", File(root, "app/google-services.json").exists())
        assertFalse("firebase_applet_config.xml must be removed", File(root, "app/src/main/res/values/firebase_applet_config.xml").exists())
        assertFalse("AppCheckInit.kt must be removed", File(root, "app/src/main/java/com/stormsignal/app/data/ai/AppCheckInit.kt").exists())
        assertFalse("Release AppCheck installer must be removed", File(root, "app/src/release/java/com/stormsignal/app/data/ai/AppCheckProviderInstaller.kt").exists())
        assertFalse("Debug AppCheck installer must be removed", File(root, "app/src/debug/java/com/stormsignal/app/data/ai/AppCheckProviderInstaller.kt").exists())
        assertFalse("GeminiDeepAuditService.kt must be removed", File(root, "app/src/main/java/com/stormsignal/app/data/ai/GeminiDeepAuditService.kt").exists())

        val envExample = File(root, ".env.example").readText(Charsets.UTF_8)
        assertFalse(".env.example must not hold real API keys", envExample.contains("AIza") || envExample.contains("sk-"))
    }

    @Test
    fun allSixExchangeFixtures_parseIdenticallySortedDedupedClosedBaseVolume() {
        val repo = MarketDataRepository()

        val binance = repo.parseBinanceArray(fixture("binance_klines.json"))
        val okx = repo.parseOkxBody(fixture("okx_candles.json"))
        val kucoin = repo.parseKucoinBody(fixture("kucoin_candles.json"), 10)
        val gate = repo.parseGateBody(fixture("gate_candlesticks.json"))
        val mexc = repo.parseBinanceArray(fixture("mexc_klines.json"))
        val kraken = repo.parseKrakenBody(fixture("kraken_ohlc.json"), 10)

        val expectedTimes = listOf(1_704_067_200L, 1_704_153_600L, 1_704_240_000L)
        val all = mapOf(
            "BINANCE" to binance,
            "OKX" to okx,
            "KUCOIN" to kucoin,
            "GATE" to gate,
            "MEXC" to mexc,
            "KRAKEN" to kraken
        )
        for ((name, bars) in all) {
            assertEquals("$name must produce 3 closed bars (deduped & open stripped)", 3, bars.size)
            assertEquals("$name timestamps must be ascending UTC seconds", expectedTimes, bars.map { it.timeSec })
            assertEquals("$name bar 0 open", 41800.0, bars[0].open, 1e-6)
            assertEquals("$name bar 0 high", 42200.0, bars[0].high, 1e-6)
            assertEquals("$name bar 0 low", 41500.0, bars[0].low, 1e-6)
            assertEquals("$name bar 0 close", 42100.0, bars[0].close, 1e-6)
            assertEquals("$name bar 0 must use base volume (not quote)", 1200.0, bars[0].volume, 1e-6)
            assertEquals("$name bar 2 close", 42800.0, bars[2].close, 1e-6)
            assertEquals("$name bar 2 base volume", 1800.25, bars[2].volume, 1e-6)
        }
    }

    @Test
    fun http200JsonErrorEnvelopes_throwClearExchangeApiException() {
        val repo = MarketDataRepository()

        fun assertThrowsApiError(label: String, block: () -> Unit) {
            try {
                block()
                fail("$label should throw on HTTP-200 JSON error envelope")
            } catch (e: MarketDataRepository.ExchangeApiException) {
                assertTrue("$label error message must not be blank", e.message.orEmpty().isNotBlank())
            }
        }

        assertThrowsApiError("Kraken") {
            repo.parseKrakenBody("""{"error":["EGeneral:Too many requests"],"result":{}}""", 10)
        }
        assertThrowsApiError("OKX") {
            repo.parseOkxBody("""{"code":"50011","msg":"Rate limit reached","data":[]}""")
        }
        assertThrowsApiError("KuCoin") {
            repo.parseKucoinBody("""{"code":"429000","msg":"Too Many Requests","data":[]}""", 10)
        }
        assertThrowsApiError("Binance/MEXC error object") {
            repo.parseBinanceArray("""{"code":-1003,"msg":"Way too much request weight used"}""")
        }
    }

    @Test
    fun okxUtcIntervals_andPreviousDayLesson60_alignAcrossAllSixExchanges() {
        assertEquals("1Dutc", MarketDataRepository.okxBarForInterval("1d"))
        assertEquals("1Wutc", MarketDataRepository.okxBarForInterval("1w"))
        assertEquals("6Hutc", MarketDataRepository.okxBarForInterval("6h"))
        assertEquals("12Hutc", MarketDataRepository.okxBarForInterval("12h"))
        assertEquals("4H", MarketDataRepository.okxBarForInterval("4h"))

        val repo = MarketDataRepository()
        val nowSec = 1_704_326_400L + 3_600L // 2024-01-04 01:00 UTC -> yesterday closed = 2024-01-03 (1704240000)
        val bodies = listOf(
            "BINANCE" to repo.parseBinanceArray(fixture("binance_klines.json")),
            "OKX" to repo.parseOkxBody(fixture("okx_candles.json")),
            "KUCOIN" to repo.parseKucoinBody(fixture("kucoin_candles.json"), 10),
            "GATE" to repo.parseGateBody(fixture("gate_candlesticks.json")),
            "MEXC" to repo.parseBinanceArray(fixture("mexc_klines.json")),
            "KRAKEN" to repo.parseKrakenBody(fixture("kraken_ohlc.json"), 10)
        )
        for ((src, bars) in bodies) {
            val prev = PreviousDayCandleAnalyzer.evaluate(bars, SignalDirection.LONG, nowSec)
            assertTrue("$src daily bars must activate Lesson 60 UTC check", prev.available)
            assertEquals("$src Lesson 60 must pick exact UTC yesterday (2024-01-03)", 1_704_240_000L, prev.completedDayTimeSec)
        }
    }

    @Test
    fun serverClockOffset_prevents10MinFastOrSlowDeviceClockFromMisclassifyingFormingBars() {
        val repo = MarketDataRepository()
        val baseDay = 1_704_067_200L
        val realServerNowSec = baseDay + 4 * 86_400L - 120L // 2 minutes BEFORE day 3 closes!
        val exactServerHttpDate = java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME
            .format(java.time.Instant.ofEpochSecond(realServerNowSec).atZone(java.time.ZoneOffset.UTC))

        val bars = (0..3).map { d ->
            com.stormsignal.app.domain.model.Candle(baseDay + d * 86_400L, 100.0, 105.0, 99.0, 103.0, 1000.0)
        }

        // Case A: device clock is +10 minutes FAST (local clock thinks day 3 is already closed!)
        val fastLocalMs = (realServerNowSec + 600L) * 1000L
        repo.updateServerClockOffsetFromHttpDate(exactServerHttpDate, localNowMs = fastLocalMs)
        val fastAdjustedNow = repo.serverAdjustedNowSec(localNowMs = fastLocalMs)
        assertTrue("Adjusted time must match server within 2s despite +10m fast phone clock", kotlin.math.abs(fastAdjustedNow - realServerNowSec) <= 2L)
        val batchFast = repo.buildAuditedBatch("BTCUSDT", "BTCUSDT", "1d", "BINANCE", bars, nowSecOverride = fastAdjustedNow)
        assertTrue("Day 3 must still be dropped as forming when phone clock is +10m fast", batchFast.contract.droppedFormingBar)
        assertEquals(3, batchFast.closedBars.size)

        // Case B: device clock is -10 minutes SLOW (after server already closed day 3 by 2 minutes)
        val serverAfterClose = baseDay + 4 * 86_400L + 120L
        val afterCloseDate = java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME
            .format(java.time.Instant.ofEpochSecond(serverAfterClose).atZone(java.time.ZoneOffset.UTC))
        val slowLocalMs = (serverAfterClose - 600L) * 1000L
        repo.updateServerClockOffsetFromHttpDate(afterCloseDate, localNowMs = slowLocalMs)
        val slowAdjustedNow = repo.serverAdjustedNowSec(localNowMs = slowLocalMs)
        val batchSlow = repo.buildAuditedBatch("BTCUSDT", "BTCUSDT", "1d", "BINANCE", bars, nowSecOverride = slowAdjustedNow)
        assertFalse("Day 3 must be treated as closed when phone clock is -10m slow", batchSlow.contract.droppedFormingBar)
        assertEquals(4, batchSlow.closedBars.size)
    }

    @Test
    fun symbolNormalization_keepsQuotesDistinct_mapsKrakenXbt_andLabelsGoldProxy() {
        // USD, USDT, USDC stay strictly distinct in normalizeSymbol & mergeExchangeTickers
        assertEquals("BTCUSD", MarketDataRepository.normalizeSymbol("BTC-USD"))
        assertEquals("BTCUSDT", MarketDataRepository.normalizeSymbol("BTC-USDT"))
        assertEquals("BTCUSDC", MarketDataRepository.normalizeSymbol("BTC-USDC"))

        val merged = MarketDataRepository.mergeExchangeTickers(
            listOf(
                listOf(MarketTicker("BTCUSD", "BTC", 95000.0, 1.0, 96000.0, 94000.0, 10_000_000.0, "KRAKEN")),
                listOf(MarketTicker("BTCUSDT", "BTC", 95200.0, 1.0, 96200.0, 94200.0, 50_000_000.0, "BINANCE")),
                listOf(MarketTicker("BTCUSDC", "BTC", 95150.0, 1.0, 96150.0, 94150.0, 20_000_000.0, "OKX"))
            )
        )
        assertEquals(3, merged.size)
        assertEquals(setOf("BTCUSD", "BTCUSDT", "BTCUSDC"), merged.map { it.symbol }.toSet())

        // Kraken aliases normalized consistently
        assertEquals("BTCUSDT", MarketDataRepository.normalizeSymbol("XBTUSDT"))
        assertEquals("BTCUSD", MarketDataRepository.normalizeSymbol("XXBTZUSD"))
        assertEquals("DOGEUSDT", MarketDataRepository.normalizeSymbol("XDGUSDT"))

        // Gold proxy explicitly flagged on DataContract
        val repo = MarketDataRepository()
        val nowSec = 1_704_067_200L + 36L * 86_400L
        val goldBars = (0 until 35).map { d ->
            com.stormsignal.app.domain.model.Candle(1_704_067_200L + d * 86_400L, 2050.0, 2060.0, 2040.0, 2055.0, 500.0)
        }
        val goldBatch = repo.buildAuditedBatch("XAUUSD", "PAXGUSDT", "1d", "BINANCE", goldBars, nowSecOverride = nowSec)
        assertTrue("XAUUSD resolved to PAXGUSDT must set isProxyInstrument=true", goldBatch.contract.isProxyInstrument)
        assertTrue("Proxy label must mention PAXG or Proxy", goldBatch.contract.proxyAssetLabel.contains("Proxy", ignoreCase = true))
    }

    @Test
    fun networkResilience_retryAfterHttpDate_jitter_andPerExchangeCooldowns() {
        val nowMs = 1_704_326_400_000L // Thu, 04 Jan 2024 00:00:00 GMT
        assertEquals(5L, MarketDataRepository.parseRetryAfterSec("5", nowMs))
        assertEquals(120L, MarketDataRepository.parseRetryAfterSec("Thu, 04 Jan 2024 00:02:00 GMT", nowMs))

        // Bounded jitter: delay fluctuates within [0.75x, 1.25x] of base exponential backoff
        val dLow = MarketDataRepository.computeRetryDelayMs(500, null, attempt = 1, baseBackoffMs = 400L, jitterSample = 0.0)
        val dHigh = MarketDataRepository.computeRetryDelayMs(500, null, attempt = 1, baseBackoffMs = 400L, jitterSample = 1.0)
        assertTrue("Jitter min must be 600ms (got $dLow)", dLow == 600L)
        assertTrue("Jitter max must be 1000ms (got $dHigh)", dHigh == 1000L)

        // Retry-After honored for both 429 and 503
        assertEquals(4000L, MarketDataRepository.computeRetryDelayMs(503, 4L, attempt = 0, baseBackoffMs = 350L, jitterSample = 0.5))

        // Per-exchange cooldowns triggered for 418, 403, 451, 429
        val repo = MarketDataRepository()
        repo.recordHttpCooldown("BINANCE", 418, null, nowMs)
        repo.recordHttpCooldown("OKX", 451, null, nowMs)
        repo.recordHttpCooldown("KUCOIN", 403, null, nowMs)
        repo.recordHttpCooldown("GATE", 429, 30L, nowMs)

        assertTrue(repo.isExchangeInCooldown("BINANCE", nowMs + 60_000L))
        assertTrue(repo.isExchangeInCooldown("OKX", nowMs + 60_000L))
        assertTrue(repo.isExchangeInCooldown("KUCOIN", nowMs + 60_000L))
        assertTrue(repo.isExchangeInCooldown("GATE", nowMs + 10_000L))
        assertFalse(repo.isExchangeInCooldown("GATE", nowMs + 35_000L))
        assertFalse(repo.isExchangeInCooldown("KRAKEN", nowMs + 1_000L))

        assertNotNull(MarketDataRepository.classifyHttpErrorFa(418))
        assertNotNull(MarketDataRepository.classifyHttpErrorFa(451))
    }
}

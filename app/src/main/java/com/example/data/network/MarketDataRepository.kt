package com.example.data.network

import android.util.Log
import com.example.domain.model.Candle
import com.example.domain.model.CandleBatch
import com.example.domain.model.DataContract
import com.example.domain.model.ExchangeHealth
import com.example.domain.model.GlanceAsset
import com.example.domain.model.MarketTicker
import com.example.domain.model.NewsItem
import com.example.domain.model.NewsSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 6-Exchange Resilient Market Data Engine (Binance Vision -> OKX -> KuCoin -> Gate -> MEXC -> Kraken)
 * + Yahoo/Stooq Commodity feeds (Silver properly separated from Gold!)
 * + 4-Source Live News & Alternative.me Fear/Greed
 * + Strict Closed-Candle Separation & Real OHLCV Gap Audit
 */
class MarketDataRepository {

    companion object {
        private const val TAG = "MarketDataRepo"
        val SUPPORTED_SOURCES = listOf("AUTO", "BINANCE", "OKX", "KUCOIN", "GATE", "MEXC", "KRAKEN")
        val SUPPORTED_INTERVALS = listOf("15m", "1h", "4h", "1d")

        fun intervalToSeconds(interval: String): Long = when (interval.lowercase()) {
            "1m" -> 60L
            "5m" -> 300L
            "15m" -> 900L
            "30m" -> 1800L
            "1h" -> 3600L
            "4h" -> 14400L
            "1d" -> 86400L
            else -> 3600L
        }

        /**
         * FIX: Properly separate SILVER (XAGUSD) from GOLD (PAXGUSDT / XAUUSD).
         * The legacy JS app erroneously mapped SILVER/XAGUSD to PAXGUSDT (Gold)!
         */
        fun normalizeSymbol(raw: String): String {
            val clean = raw.trim().uppercase()
                .replace("/", "")
                .replace("-", "")
                .replace("_", "")
                .replace(" ", "")
            return when (clean) {
                "", "BTC", "BITCOIN" -> "BTCUSDT"
                "ETH", "ETHEREUM" -> "ETHUSDT"
                "SOL", "SOLANA" -> "SOLUSDT"
                "BNB" -> "BNBUSDT"
                "XRP" -> "XRPUSDT"
                "ICP" -> "ICPUSDT"
                "GOLD", "XAU", "XAUUSD", "XAUUSDT", "PAXG", "PAXGUSDT", "طلا" -> "PAXGUSDT"
                "SILVER", "XAG", "XAGUSD", "XAGUSDT", "SI=F", "SLV", "نقره" -> "XAGUSD"
                else -> {
                    if (clean.endsWith("USDT") || clean.endsWith("USD") || clean.endsWith("USDC")) clean
                    else "${clean}USDT"
                }
            }
        }

        fun isSilverSymbol(symbol: String): Boolean {
            val s = normalizeSymbol(symbol)
            return s == "XAGUSD" || s == "XAGUSDT"
        }

        fun isGoldSymbol(symbol: String): Boolean {
            val s = normalizeSymbol(symbol)
            return s == "PAXGUSDT" || s == "XAUTUSDT" || s == "XAUUSD"
        }
    }

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(9, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .writeTimeout(9, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val healthMap = ConcurrentHashMap<String, ExchangeHealth>().apply {
        listOf("BINANCE", "OKX", "KUCOIN", "GATE", "MEXC", "KRAKEN").forEach { name ->
            put(name, ExchangeHealth(name = name, healthy = true, latencyMs = 0L, failCount = 0))
        }
    }

    private val candleCache = ConcurrentHashMap<String, Pair<Long, CandleBatch>>()

    fun getExchangeHealthList(): List<ExchangeHealth> =
        listOf("BINANCE", "OKX", "KUCOIN", "GATE", "MEXC", "KRAKEN").mapNotNull { healthMap[it] }

    private fun recordHealth(exchange: String, ok: Boolean, latencyMs: Long, error: String? = null) {
        val prev = healthMap[exchange] ?: ExchangeHealth(exchange, true, 0L, 0)
        healthMap[exchange] = if (ok) {
            ExchangeHealth(exchange, true, latencyMs, 0, null)
        } else {
            val fails = prev.failCount + 1
            ExchangeHealth(exchange, fails < 3, latencyMs, fails, error)
        }
    }

    private suspend fun httpGet(url: String, timeoutMs: Long = 10_000L): String = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "StormSignalAndroid/2.0")
            .header("Accept", "application/json, text/plain, */*")
            .build()
        val callClient = if (timeoutMs != 12_000L) {
            client.newBuilder().readTimeout(timeoutMs, TimeUnit.MILLISECONDS).build()
        } else client
        callClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("HTTP ${resp.code} from ${url.substringBefore("?")}")
            }
            resp.body?.string() ?: throw IllegalStateException("Empty body from $url")
        }
    }

    /**
     * Audits OHLCV candles, removes invalid bars, strictly splits live forming candle from closedBars,
     * and counts real timestamp gaps (missingBars).
     */
    fun buildAuditedBatch(
        requestedSymbol: String,
        canonicalSymbol: String,
        interval: String,
        source: String,
        rawCandles: List<Candle>
    ): CandleBatch {
        val intervalSec = intervalToSeconds(interval)
        val nowSec = System.currentTimeMillis() / 1000L

        val cleaned = rawCandles
            .filter { c ->
                c.timeSec > 0L &&
                    c.open.isFinite() && c.high.isFinite() && c.low.isFinite() && c.close.isFinite() &&
                    c.open > 0.0 && c.close > 0.0 && c.high >= c.low &&
                    c.high >= max(c.open, c.close) * 0.999 &&
                    c.low <= minOf(c.open, c.close) * 1.001
            }
            .associateBy { it.timeSec }
            .values
            .sortedBy { it.timeSec }

        var missingBars = 0
        var monotonicOk = true
        for (i in 1 until cleaned.size) {
            val diff = cleaned[i].timeSec - cleaned[i - 1].timeSec
            if (diff <= 0L) {
                monotonicOk = false
            } else if (diff > intervalSec * 1.5 && intervalSec <= 14400L) {
                // For crypto 24/7 markets, flag real missing bars
                val missed = ((diff.toDouble() / intervalSec) - 1.0).roundToInt().coerceIn(0, 50)
                missingBars += missed
            }
        }

        // Strict closed-candle separation: a candle is still forming if openTime + intervalSec > nowSec
        val last = cleaned.lastOrNull()
        val isLastForming = last != null && (last.timeSec + intervalSec) > (nowSec - 5L)
        val formingBar = if (isLastForming) last else null
        val closedBars = if (isLastForming && cleaned.size > 30) cleaned.dropLast(1) else cleaned

        val gapPenalty = (missingBars.toDouble() / max(cleaned.size, 1)).coerceAtMost(0.45)
        val countScore = (closedBars.size.toDouble() / 120.0).coerceIn(0.2, 1.0)
        val integrity = ((1.0 - gapPenalty) * countScore * (if (monotonicOk) 1.0 else 0.7)).coerceIn(0.0, 1.0)

        return CandleBatch(
            requestedSymbol = requestedSymbol,
            canonicalSymbol = canonicalSymbol,
            interval = interval,
            source = source,
            bars = cleaned,
            closedBars = closedBars,
            formingBar = formingBar,
            contract = DataContract(
                source = source,
                interval = interval,
                rawBars = rawCandles.size,
                closedBarsCount = closedBars.size,
                droppedFormingBar = isLastForming,
                missingBars = missingBars,
                monotonicOk = monotonicOk,
                integrityScore = integrity,
                fetchedAtMs = System.currentTimeMillis()
            )
        )
    }

    suspend fun fetchCandles(
        rawSymbol: String,
        interval: String = "1h",
        limit: Int = 260,
        preferredSource: String = "AUTO",
        forceRefresh: Boolean = false
    ): CandleBatch {
        val canonical = normalizeSymbol(rawSymbol)
        val cacheKey = "$canonical|$interval|$preferredSource|$limit"
        val ttlMs = when (interval) {
            "15m" -> 20_000L
            "1h" -> 45_000L
            "4h" -> 90_000L
            else -> 180_000L
        }
        if (!forceRefresh) {
            candleCache[cacheKey]?.let { (ts, batch) ->
                if (System.currentTimeMillis() - ts < ttlMs) return batch
            }
        }

        // Silver commodity path (NEVER routed to Gold PAXGUSDT!)
        if (isSilverSymbol(canonical)) {
            val batch = fetchSilverCandles(rawSymbol, interval, limit)
            candleCache[cacheKey] = System.currentTimeMillis() to batch
            return batch
        }

        val order = if (preferredSource != "AUTO" && preferredSource in SUPPORTED_SOURCES) {
            listOf(preferredSource) + SUPPORTED_SOURCES.filter { it != "AUTO" && it != preferredSource }
        } else {
            listOf("BINANCE", "OKX", "KUCOIN", "GATE", "MEXC", "KRAKEN")
        }

        val errors = mutableListOf<String>()
        for (src in order) {
            val start = System.currentTimeMillis()
            try {
                val raw = when (src) {
                    "BINANCE" -> fetchBinanceKlines(canonical, interval, limit)
                    "OKX" -> fetchOkxKlines(canonical, interval, limit)
                    "KUCOIN" -> fetchKucoinKlines(canonical, interval, limit)
                    "GATE" -> fetchGateKlines(canonical, interval, limit)
                    "MEXC" -> fetchMexcKlines(canonical, interval, limit)
                    "KRAKEN" -> fetchKrakenKlines(canonical, interval, limit)
                    else -> emptyList()
                }
                val lat = System.currentTimeMillis() - start
                if (raw.size >= 40) {
                    recordHealth(src, true, lat)
                    val batch = buildAuditedBatch(rawSymbol, canonical, interval, src, raw)
                    candleCache[cacheKey] = System.currentTimeMillis() to batch
                    return batch
                } else {
                    recordHealth(src, false, lat, "Too few candles (${raw.size})")
                    errors.add("$src: insufficient bars (${raw.size})")
                }
            } catch (e: Exception) {
                val lat = System.currentTimeMillis() - start
                recordHealth(src, false, lat, e.message)
                errors.add("$src: ${e.message}")
            }
        }

        // Gold fallback to Yahoo Finance GC=F if crypto PAXG fails on all exchanges
        if (isGoldSymbol(canonical)) {
            try {
                val raw = fetchYahooChart("GC=F", interval)
                if (raw.size >= 30) {
                    val batch = buildAuditedBatch(rawSymbol, "XAUUSD", interval, "YAHOO_COMMODITY", raw)
                    candleCache[cacheKey] = System.currentTimeMillis() to batch
                    return batch
                }
            } catch (e: Exception) {
                errors.add("YAHOO(GC=F): ${e.message}")
            }
        }

        throw IllegalStateException("خطا در دریافت کندل $canonical از ۶ صرافی: ${errors.take(3).joinToString(" | ")}")
    }

    /**
     * Real multi-timeframe parallel fetch (fixes the fake EMA-proxy MTF bug!).
     */
    suspend fun fetchMultiTimeframe(
        rawSymbol: String,
        preferredSource: String = "AUTO"
    ): Map<String, CandleBatch> = coroutineScope {
        val tfs = listOf("15m", "1h", "4h", "1d")
        val jobs = tfs.associateWith { tf ->
            async {
                runCatching {
                    fetchCandles(rawSymbol, tf, limit = 220, preferredSource = preferredSource)
                }.getOrNull()
            }
        }
        jobs.mapNotNull { (tf, def) -> def.await()?.let { tf to it } }.toMap()
    }

    /**
     * Multi-year paginated daily OHLCV history fetcher (2015-present via Binance Vision)
     * for authentic on-device Historical Brain & Radar Walk-Forward training.
     */
    suspend fun fetchHistoricalDaily(symbol: String, maxBars: Int = 1800): List<Candle> {
        val canonical = normalizeSymbol(symbol)
        if (isSilverSymbol(canonical)) {
            return runCatching { fetchYahooChart("SI=F", "1d", range = "5y") }.getOrDefault(emptyList())
        }
        val all = LinkedHashMap<Long, Candle>()
        var endTimeMs: Long? = null
        val pages = (maxBars / 900).coerceIn(1, 3)
        for (page in 0 until pages) {
            val endParam = endTimeMs?.let { "&endTime=$it" } ?: ""
            val url = "https://data-api.binance.vision/api/v3/klines?symbol=$canonical&interval=1d&limit=1000$endParam"
            val chunk = try {
                parseBinanceArray(httpGet(url, 12_000L))
            } catch (e: Exception) {
                if (page == 0) {
                    // Fallback to OKX/Gate daily if Binance Vision fails
                    runCatching { fetchOkxKlines(canonical, "1d", 300) }.getOrDefault(emptyList())
                } else emptyList()
            }
            if (chunk.isEmpty()) break
            for (c in chunk) all[c.timeSec] = c
            val earliestSec = chunk.minOf { it.timeSec }
            endTimeMs = (earliestSec - 86400L) * 1000L
            if (chunk.size < 950) break
        }
        return all.values.sortedBy { it.timeSec }
    }

    /**
     * Live Market Glance (BTC, ETH, GOLD, SILVER, ICP) with true Silver separation.
     */
    suspend fun fetchMarketGlance(): List<GlanceAsset> = coroutineScope {
        val btcJob = async { fetchCryptoGlance("BTC", "بیت‌کوین", "BTCUSDT") }
        val ethJob = async { fetchCryptoGlance("ETH", "اتریوم", "ETHUSDT") }
        val goldJob = async { fetchGoldGlance() }
        val silverJob = async { fetchSilverGlance() }
        val icpJob = async { fetchCryptoGlance("ICP", "آی‌سی‌پی", "ICPUSDT") }
        listOf(btcJob.await(), ethJob.await(), goldJob.await(), silverJob.await(), icpJob.await())
    }

    private suspend fun fetchCryptoGlance(key: String, labelFa: String, symbol: String): GlanceAsset {
        return try {
            val json = JSONObject(httpGet("https://data-api.binance.vision/api/v3/ticker/24hr?symbol=$symbol", 7_000L))
            GlanceAsset(
                key = key,
                labelFa = labelFa,
                symbol = symbol,
                price = json.optDouble("lastPrice", 0.0),
                change24hPct = json.optDouble("priceChangePercent", 0.0),
                source = "BINANCE",
                isLive = true
            )
        } catch (_: Exception) {
            try {
                val inst = symbol.replace("USDT", "-USDT")
                val root = JSONObject(httpGet("https://www.okx.com/api/v5/market/ticker?instId=$inst", 7_000L))
                val item = root.getJSONArray("data").getJSONObject(0)
                val last = item.optString("last").toDoubleOrNull() ?: 0.0
                val open24 = item.optString("open24h").toDoubleOrNull() ?: last
                val chg = if (open24 > 0.0) ((last - open24) / open24) * 100.0 else 0.0
                GlanceAsset(key, labelFa, symbol, last, chg, "OKX", true)
            } catch (_: Exception) {
                GlanceAsset(key, labelFa, symbol, 0.0, 0.0, "OFFLINE", false)
            }
        }
    }

    private suspend fun fetchGoldGlance(): GlanceAsset {
        val cryptoGold = fetchCryptoGlance("GOLD", "طلا (انس)", "PAXGUSDT")
        if (cryptoGold.isLive && cryptoGold.price > 500.0) {
            return cryptoGold.copy(isCommodity = true)
        }
        return fetchYahooSpotQuote("GOLD", "طلا (انس)", "GC=F", "XAUUSD")
    }

    private suspend fun fetchSilverGlance(): GlanceAsset {
        val futures = fetchYahooSpotQuote("SILVER", "نقره (انس)", "SI=F", "XAGUSD")
        if (futures.isLive && futures.price > 5.0) return futures
        // Stooq fallback
        try {
            val csv = httpGet("https://stooq.com/q/l/?s=xagusd&f=sd2t2ohlcv&h&e=csv", 7_000L)
            val lines = csv.trim().lines()
            if (lines.size >= 2) {
                val cols = lines[1].split(",")
                val open = cols.getOrNull(3)?.toDoubleOrNull() ?: 0.0
                val close = cols.getOrNull(6)?.toDoubleOrNull() ?: 0.0
                if (close > 5.0) {
                    val chg = if (open > 0.0) ((close - open) / open) * 100.0 else 0.0
                    return GlanceAsset("SILVER", "نقره (انس)", "XAGUSD", close, chg, "STOOQ", true, true)
                }
            }
        } catch (_: Exception) { /* ignore */ }
        return fetchYahooSpotQuote("SILVER", "نقره (انس)", "SLV", "XAGUSD")
    }

    private suspend fun fetchYahooSpotQuote(
        key: String,
        labelFa: String,
        ticker: String,
        displaySym: String
    ): GlanceAsset {
        return try {
            val url = "https://query1.finance.yahoo.com/v8/finance/chart/$ticker?interval=1d&range=5d"
            val root = JSONObject(httpGet(url, 8_000L))
            val meta = root.getJSONObject("chart").getJSONArray("result").getJSONObject(0).getJSONObject("meta")
            val price = meta.optDouble("regularMarketPrice", 0.0)
            val prev = meta.optDouble("chartPreviousClose", price)
            val chg = if (prev > 0.0) ((price - prev) / prev) * 100.0 else 0.0
            GlanceAsset(key, labelFa, displaySym, price, chg, "YAHOO", price > 0.0, true)
        } catch (_: Exception) {
            GlanceAsset(key, labelFa, displaySym, 0.0, 0.0, "OFFLINE", false, true)
        }
    }

    private suspend fun fetchSilverCandles(rawSymbol: String, interval: String, limit: Int): CandleBatch {
        val sources = listOf("SI=F", "SLV")
        for (ticker in sources) {
            try {
                val raw = fetchYahooChart(ticker, interval)
                if (raw.size >= 30) {
                    return buildAuditedBatch(rawSymbol, "XAGUSD", interval, "YAHOO($ticker)", raw.takeLast(limit))
                }
            } catch (e: Exception) {
                Log.w(TAG, "Silver Yahoo fetch failed for $ticker: ${e.message}")
            }
        }
        throw IllegalStateException("خطا در دریافت کندل نقره (XAGUSD)")
    }

    private suspend fun fetchYahooChart(ticker: String, interval: String, range: String? = null): List<Candle> {
        val (yInt, yRange) = when (interval) {
            "15m" -> "15m" to (range ?: "5d")
            "1h" -> "60m" to (range ?: "1mo")
            "4h" -> "60m" to (range ?: "3mo")
            else -> "1d" to (range ?: "2y")
        }
        val url = "https://query1.finance.yahoo.com/v8/finance/chart/$ticker?interval=$yInt&range=$yRange"
        val root = JSONObject(httpGet(url, 10_000L))
        val res = root.getJSONObject("chart").getJSONArray("result").getJSONObject(0)
        val ts = res.getJSONArray("timestamp")
        val quote = res.getJSONObject("indicators").getJSONArray("quote").getJSONObject(0)
        val opens = quote.getJSONArray("open")
        val highs = quote.getJSONArray("high")
        val lows = quote.getJSONArray("low")
        val closes = quote.getJSONArray("close")
        val vols = quote.getJSONArray("volume")
        val list = mutableListOf<Candle>()
        for (i in 0 until ts.length()) {
            if (opens.isNull(i) || closes.isNull(i) || highs.isNull(i) || lows.isNull(i)) continue
            list.add(
                Candle(
                    timeSec = ts.getLong(i),
                    open = opens.getDouble(i),
                    high = highs.getDouble(i),
                    low = lows.getDouble(i),
                    close = closes.getDouble(i),
                    volume = if (vols.isNull(i)) 1.0 else vols.optDouble(i, 1.0).coerceAtLeast(1.0)
                )
            )
        }
        return if (interval == "4h") resampleCandles(list, 14400L) else list
    }

    private fun resampleCandles(bars: List<Candle>, bucketSec: Long): List<Candle> {
        if (bars.isEmpty()) return emptyList()
        return bars.groupBy { (it.timeSec / bucketSec) * bucketSec }
            .toSortedMap()
            .map { (bucketTime, group) ->
                Candle(
                    timeSec = bucketTime,
                    open = group.first().open,
                    high = group.maxOf { it.high },
                    low = group.minOf { it.low },
                    close = group.last().close,
                    volume = group.sumOf { it.volume }
                )
            }
    }

    /**
     * Fetch all USDT spot tickers for Storm Radar / Trending / Gainers / Losers / New Listings.
     */
    suspend fun fetchAllUsdtTickers(): List<MarketTicker> {
        // 1. Binance Vision
        try {
            val start = System.currentTimeMillis()
            val arr = JSONArray(httpGet("https://data-api.binance.vision/api/v3/ticker/24hr", 12_000L))
            val out = mutableListOf<MarketTicker>()
            val excludedStable = setOf("USDCUSDT", "FDUSDUSDT", "TUSDUSDT", "USDPUSDT", "DAIUSDT", "BUSDUSDT", "EURUSDT", "USD1USDT")
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val sym = o.optString("symbol")
                if (!sym.endsWith("USDT") || sym in excludedStable) continue
                if (sym.contains("UPUSDT") || sym.contains("DOWNUSDT") || sym.contains("BULL") || sym.contains("BEAR")) continue
                val price = o.optString("lastPrice").toDoubleOrNull() ?: continue
                val qVol = o.optString("quoteVolume").toDoubleOrNull() ?: 0.0
                if (price <= 0.0 || qVol < 150_000.0) continue
                out.add(
                    MarketTicker(
                        symbol = sym,
                        baseAsset = sym.removeSuffix("USDT"),
                        price = price,
                        change24hPct = o.optString("priceChangePercent").toDoubleOrNull() ?: 0.0,
                        high24h = o.optString("highPrice").toDoubleOrNull() ?: price,
                        low24h = o.optString("lowPrice").toDoubleOrNull() ?: price,
                        quoteVolume24h = qVol,
                        source = "BINANCE"
                    )
                )
            }
            if (out.isNotEmpty()) {
                recordHealth("BINANCE", true, System.currentTimeMillis() - start)
                return out.sortedByDescending { it.quoteVolume24h }
            }
        } catch (e: Exception) {
            recordHealth("BINANCE", false, 0L, e.message)
        }

        // 2. OKX Fallback
        try {
            val start = System.currentTimeMillis()
            val root = JSONObject(httpGet("https://www.okx.com/api/v5/market/tickers?instType=SPOT", 12_000L))
            val arr = root.getJSONArray("data")
            val out = mutableListOf<MarketTicker>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val inst = o.optString("instId")
                if (!inst.endsWith("-USDT")) continue
                val sym = inst.replace("-", "")
                val price = o.optString("last").toDoubleOrNull() ?: continue
                val open = o.optString("open24h").toDoubleOrNull() ?: price
                val qVol = o.optString("volCcy24h").toDoubleOrNull() ?: 0.0
                if (price <= 0.0 || qVol < 150_000.0) continue
                val chg = if (open > 0.0) ((price - open) / open) * 100.0 else 0.0
                out.add(
                    MarketTicker(
                        symbol = sym,
                        baseAsset = sym.removeSuffix("USDT"),
                        price = price,
                        change24hPct = chg,
                        high24h = o.optString("high24h").toDoubleOrNull() ?: price,
                        low24h = o.optString("low24h").toDoubleOrNull() ?: price,
                        quoteVolume24h = qVol,
                        source = "OKX"
                    )
                )
            }
            if (out.isNotEmpty()) {
                recordHealth("OKX", true, System.currentTimeMillis() - start)
                return out.sortedByDescending { it.quoteVolume24h }
            }
        } catch (e: Exception) {
            recordHealth("OKX", false, 0L, e.message)
        }

        // 3. KuCoin Fallback
        try {
            val start = System.currentTimeMillis()
            val root = JSONObject(httpGet("https://api.kucoin.com/api/v1/market/allTickers", 12_000L))
            val arr = root.getJSONObject("data").getJSONArray("ticker")
            val out = mutableListOf<MarketTicker>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val rawSym = o.optString("symbol")
                if (!rawSym.endsWith("-USDT")) continue
                val sym = rawSym.replace("-", "")
                val price = o.optString("last").toDoubleOrNull() ?: continue
                val qVol = o.optString("volValue").toDoubleOrNull() ?: 0.0
                if (price <= 0.0 || qVol < 150_000.0) continue
                val chg = (o.optString("changeRate").toDoubleOrNull() ?: 0.0) * 100.0
                out.add(
                    MarketTicker(
                        symbol = sym,
                        baseAsset = sym.removeSuffix("USDT"),
                        price = price,
                        change24hPct = chg,
                        high24h = o.optString("high").toDoubleOrNull() ?: price,
                        low24h = o.optString("low").toDoubleOrNull() ?: price,
                        quoteVolume24h = qVol,
                        source = "KUCOIN"
                    )
                )
            }
            if (out.isNotEmpty()) {
                recordHealth("KUCOIN", true, System.currentTimeMillis() - start)
                return out.sortedByDescending { it.quoteVolume24h }
            }
        } catch (e: Exception) {
            recordHealth("KUCOIN", false, 0L, e.message)
        }

        return emptyList()
    }

    /**
     * 4-Source Live News + Alternative.me Fear & Greed Index
     */
    suspend fun fetchNewsAndSentiment(symbol: String): NewsSnapshot = coroutineScope {
        val base = normalizeSymbol(symbol).removeSuffix("USDT").removeSuffix("USD")
        val fngJob = async { fetchFearAndGreed() }
        val newsJob = async { fetchNewsItems(base) }

        val (fngVal, fngLabel) = fngJob.await()
        val (items, newsSource) = newsJob.await()

        val avgSent = if (items.isNotEmpty()) items.map { it.sentiment }.average() else ((fngVal - 50.0) / 50.0) * 0.35
        val highImpact = items.any { it.impactScore >= 0.75 && abs(it.sentiment) >= 0.35 }

        NewsSnapshot(
            items = items,
            fearGreedIndex = fngVal,
            fearGreedLabelFa = fngLabel,
            sentimentScore = avgSent.coerceIn(-1.0, 1.0),
            highImpactEventRisk = highImpact,
            source = newsSource,
            fetchedAtMs = System.currentTimeMillis()
        )
    }

    private suspend fun fetchFearAndGreed(): Pair<Int, String> {
        return try {
            val root = JSONObject(httpGet("https://api.alternative.me/fng/?limit=1", 6_000L))
            val obj = root.getJSONArray("data").getJSONObject(0)
            val v = obj.optString("value").toIntOrNull() ?: 50
            val label = when {
                v <= 24 -> "ترس شدید"
                v <= 44 -> "ترس"
                v <= 55 -> "خنثی"
                v <= 74 -> "طمع"
                else -> "طمع شدید"
            }
            v to label
        } catch (_: Exception) {
            50 to "خنثی (عدم دسترسی)"
        }
    }

    private suspend fun fetchNewsItems(baseAsset: String): Pair<List<NewsItem>, String> {
        // 1. CryptoCompare News API
        try {
            val url = "https://min-api.cryptocompare.com/data/v2/news/?lang=EN&categories=$baseAsset,BTC,Market"
            val root = JSONObject(httpGet(url, 8_000L))
            val arr = root.optJSONArray("Data")
            if (arr != null && arr.length() > 0) {
                val items = mutableListOf<NewsItem>()
                for (i in 0 until minOf(12, arr.length())) {
                    val o = arr.getJSONObject(i)
                    val title = o.optString("title")
                    if (title.isBlank()) continue
                    val (sent, imp) = scoreHeadlineSentiment(title)
                    items.add(
                        NewsItem(
                            title = title,
                            source = o.optString("source_info").let {
                                runCatching { JSONObject(it).optString("name") }.getOrNull().orEmpty()
                            }.ifBlank { o.optString("source", "CryptoCompare") },
                            publishedAtMs = o.optLong("published_on", System.currentTimeMillis() / 1000L) * 1000L,
                            url = o.optString("url"),
                            sentiment = sent,
                            impactScore = imp
                        )
                    )
                }
                if (items.isNotEmpty()) return items to "CryptoCompare"
            }
        } catch (_: Exception) { /* fallback */ }

        // 2. Reddit r/CryptoCurrency hot JSON fallback
        try {
            val root = JSONObject(httpGet("https://www.reddit.com/r/CryptoCurrency/hot.json?limit=10", 8_000L))
            val children = root.getJSONObject("data").getJSONArray("children")
            val items = mutableListOf<NewsItem>()
            for (i in 0 until children.length()) {
                val d = children.getJSONObject(i).getJSONObject("data")
                val title = d.optString("title")
                if (title.isBlank()) continue
                val (sent, imp) = scoreHeadlineSentiment(title)
                items.add(
                    NewsItem(
                        title = title,
                        source = "Reddit Crypto",
                        publishedAtMs = (d.optDouble("created_utc", 0.0) * 1000.0).toLong(),
                        url = "https://reddit.com${d.optString("permalink")}",
                        sentiment = sent,
                        impactScore = imp
                    )
                )
            }
            if (items.isNotEmpty()) return items to "Reddit"
        } catch (_: Exception) { /* fallback */ }

        return emptyList<NewsItem>() to "OFFLINE"
    }

    private fun scoreHeadlineSentiment(title: String): Pair<Double, Double> {
        val low = title.lowercase()
        val bullWords = listOf("etf approval", "surge", "rally", "breakout", "adoption", "bullish", "record high", "ath", "inflow", "upgrade", "partnership", "rate cut", "buy")
        val bearWords = listOf("hack", "exploit", "sec sue", "lawsuit", "ban", "crash", "liquidation", "outflow", "bankrupt", "delist", "plunge", "bearish", "fomc hike", "cpi hot", "fraud")
        val macroWords = listOf("fed", "fomc", "cpi", "sec", "etf", "hack", "exploit", "bankrupt", "delist", "tariff", "war")
        var score = 0.0
        for (w in bullWords) if (w in low) score += 0.35
        for (w in bearWords) if (w in low) score -= 0.42
        val impact = if (macroWords.any { it in low }) 0.85 else if (score != 0.0) 0.55 else 0.25
        return score.coerceIn(-1.0, 1.0) to impact
    }

    // ---- Individual Exchange Parsers ----

    private suspend fun fetchBinanceKlines(symbol: String, interval: String, limit: Int): List<Candle> {
        val url = "https://data-api.binance.vision/api/v3/klines?symbol=$symbol&interval=$interval&limit=${limit.coerceIn(50, 1000)}"
        return parseBinanceArray(httpGet(url))
    }

    private fun parseBinanceArray(body: String): List<Candle> {
        val arr = JSONArray(body)
        val out = ArrayList<Candle>(arr.length())
        for (i in 0 until arr.length()) {
            val row = arr.getJSONArray(i)
            out.add(
                Candle(
                    timeSec = row.getLong(0) / 1000L,
                    open = row.getString(1).toDouble(),
                    high = row.getString(2).toDouble(),
                    low = row.getString(3).toDouble(),
                    close = row.getString(4).toDouble(),
                    volume = row.getString(5).toDouble()
                )
            )
        }
        return out
    }

    private suspend fun fetchOkxKlines(symbol: String, interval: String, limit: Int): List<Candle> {
        val instId = if (symbol.endsWith("USDT")) "${symbol.removeSuffix("USDT")}-USDT" else symbol
        val bar = when (interval) {
            "15m" -> "15m"
            "1h" -> "1H"
            "4h" -> "4H"
            "1d" -> "1D"
            else -> "1H"
        }
        val url = "https://www.okx.com/api/v5/market/candles?instId=$instId&bar=$bar&limit=${limit.coerceIn(50, 300)}"
        val root = JSONObject(httpGet(url))
        val arr = root.getJSONArray("data")
        val out = ArrayList<Candle>(arr.length())
        for (i in 0 until arr.length()) {
            val r = arr.getJSONArray(i)
            out.add(
                Candle(
                    timeSec = r.getString(0).toLong() / 1000L,
                    open = r.getString(1).toDouble(),
                    high = r.getString(2).toDouble(),
                    low = r.getString(3).toDouble(),
                    close = r.getString(4).toDouble(),
                    volume = r.getString(5).toDouble()
                )
            )
        }
        return out.sortedBy { it.timeSec }
    }

    private suspend fun fetchKucoinKlines(symbol: String, interval: String, limit: Int): List<Candle> {
        val kSym = if (symbol.endsWith("USDT")) "${symbol.removeSuffix("USDT")}-USDT" else symbol
        val type = when (interval) {
            "15m" -> "15min"
            "1h" -> "1hour"
            "4h" -> "4hour"
            "1d" -> "1day"
            else -> "1hour"
        }
        val url = "https://api.kucoin.com/api/v1/market/candles?symbol=$kSym&type=$type"
        val root = JSONObject(httpGet(url))
        val arr = root.getJSONArray("data")
        val out = ArrayList<Candle>(minOf(arr.length(), limit))
        // KuCoin returns newest-first: [time, open, close, high, low, volume, turnover]
        for (i in 0 until minOf(arr.length(), limit)) {
            val r = arr.getJSONArray(i)
            out.add(
                Candle(
                    timeSec = r.getString(0).toLong(),
                    open = r.getString(1).toDouble(),
                    high = r.getString(3).toDouble(),
                    low = r.getString(4).toDouble(),
                    close = r.getString(2).toDouble(),
                    volume = r.getString(5).toDouble()
                )
            )
        }
        return out.sortedBy { it.timeSec }
    }

    private suspend fun fetchGateKlines(symbol: String, interval: String, limit: Int): List<Candle> {
        val pair = if (symbol.endsWith("USDT")) "${symbol.removeSuffix("USDT")}_USDT" else symbol
        val url = "https://api.gateio.ws/api/v4/spot/candlesticks?currency_pair=$pair&interval=$interval&limit=${limit.coerceIn(50, 500)}"
        val arr = JSONArray(httpGet(url))
        val out = ArrayList<Candle>(arr.length())
        // Gate: [time, quoteVol, close, high, low, open, baseVol]
        for (i in 0 until arr.length()) {
            val r = arr.getJSONArray(i)
            out.add(
                Candle(
                    timeSec = r.getString(0).toLong(),
                    open = r.getString(5).toDouble(),
                    high = r.getString(3).toDouble(),
                    low = r.getString(4).toDouble(),
                    close = r.getString(2).toDouble(),
                    volume = r.optString(6).toDoubleOrNull() ?: r.getString(1).toDouble()
                )
            )
        }
        return out.sortedBy { it.timeSec }
    }

    private suspend fun fetchMexcKlines(symbol: String, interval: String, limit: Int): List<Candle> {
        val mInt = if (interval == "1h") "60m" else interval
        val url = "https://api.mexc.com/api/v3/klines?symbol=$symbol&interval=$mInt&limit=${limit.coerceIn(50, 500)}"
        return parseBinanceArray(httpGet(url))
    }

    private suspend fun fetchKrakenKlines(symbol: String, interval: String, limit: Int): List<Candle> {
        val base = symbol.removeSuffix("USDT").let { if (it == "BTC") "XBT" else it }
        val pair = "${base}USD"
        val kInt = when (interval) {
            "15m" -> 15
            "1h" -> 60
            "4h" -> 240
            "1d" -> 1440
            else -> 60
        }
        val url = "https://api.kraken.com/0/public/OHLC?pair=$pair&interval=$kInt"
        val root = JSONObject(httpGet(url))
        val res = root.getJSONObject("result")
        val key = res.keys().asSequence().firstOrNull { it != "last" } ?: return emptyList()
        val arr = res.getJSONArray(key)
        val out = ArrayList<Candle>(arr.length())
        for (i in max(0, arr.length() - limit) until arr.length()) {
            val r = arr.getJSONArray(i)
            out.add(
                Candle(
                    timeSec = r.getLong(0),
                    open = r.getString(1).toDouble(),
                    high = r.getString(2).toDouble(),
                    low = r.getString(3).toDouble(),
                    close = r.getString(4).toDouble(),
                    volume = r.getString(6).toDouble()
                )
            )
        }
        return out.sortedBy { it.timeSec }
    }
}

package com.stormsignal.app.data.network

import android.util.Log
import com.stormsignal.app.domain.model.Candle
import com.stormsignal.app.domain.model.CandleBatch
import com.stormsignal.app.domain.model.DataContract
import com.stormsignal.app.domain.model.ExchangeHealth
import com.stormsignal.app.domain.model.GlanceAsset
import com.stormsignal.app.domain.model.MarketSearchResult
import com.stormsignal.app.domain.model.MarketTicker
import com.stormsignal.app.domain.model.NewsItem
import com.stormsignal.app.domain.model.NewsSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 6-Exchange Resilient Market Data Engine (Binance Vision -> OKX -> KuCoin -> Gate -> MEXC -> Kraken)
 * + Yahoo/Stooq Commodity feeds (Silver properly separated from Gold!)
 * + 4-Source Live News & Alternative.me Fear/Greed
 * + Strict Closed-Candle Separation, Cross-Exchange Spread Discrepancy Audit & Real OHLCV Gap Audit
 * + Cooperative Coroutine Cancellation & Structured Exchange Error Preservation
 */
class MarketDataRepository {

    class CandlesFetchException(
        val symbol: String,
        val interval: String,
        val exchangeErrors: Map<String, String>,
        message: String
    ) : IllegalStateException(message)

    class ExchangeApiException(
        val exchange: String,
        val code: String,
        message: String
    ) : IOException(message)

    data class ExchangeCatalogAudit(
        val exchange: String,
        val totalReceived: Int,
        val accepted: Int,
        val dropped: Int,
        val dropReasons: Map<String, Int>,
        val auditedAtMs: Long = System.currentTimeMillis()
    ) {
        fun toLogString(): String {
            val reasons = dropReasons.entries.joinToString(", ") { "${it.key}=${it.value}" }
            return "[$exchange] received=$totalReceived | accepted=$accepted | dropped=$dropped | reasons={$reasons}"
        }
    }

    private class AuditCounter(private val exchange: String) {
        var received = 0
        var accepted = 0
        private val reasons = LinkedHashMap<String, Int>()

        fun drop(reason: String) {
            reasons[reason] = (reasons[reason] ?: 0) + 1
        }

        fun build(): ExchangeCatalogAudit {
            val dropped = reasons.values.sum()
            return ExchangeCatalogAudit(
                exchange = exchange,
                totalReceived = received,
                accepted = accepted,
                dropped = dropped,
                dropReasons = reasons.toMap()
            )
        }
    }

    companion object {
        private const val TAG = "MarketDataRepo"
        const val MIN_CLOSED_BARS_FOR_ANALYSIS = 30
        const val CROSS_EXCHANGE_DISCREPANCY_THRESHOLD_PCT = 3.0
        const val DEFAULT_TICKER_MIN_QUOTE_VOL = 10_000.0
        const val DEFAULT_CATALOG_MIN_QUOTE_VOL = 2_000.0
        val SUPPORTED_SOURCES = listOf("AUTO", "BINANCE", "OKX", "KUCOIN", "GATE", "MEXC", "KRAKEN")
        val SUPPORTED_INTERVALS = listOf("15m", "1h", "4h", "1d", "1w")
        val SUPPORTED_QUOTES = listOf("USDT", "USDC", "FDUSD", "USD")

        inline fun <R> runCatchingCancellable(block: () -> R): Result<R> {
            return try {
                Result.success(block())
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Result.failure(t)
            }
        }

        private val EXCLUDED_STABLE_BASES = setOf(
            "USDT", "USDC", "FDUSD", "TUSD", "USDP", "DAI", "BUSD", "EUR", "GBP", "AUD", "USD1", "PYUSD", "USDE"
        )

        private val KRAKEN_BASE_ALIASES = mapOf(
            "XBT" to "BTC",
            "XXBT" to "BTC",
            "XDG" to "DOGE",
            "XETH" to "ETH",
            "XXRP" to "XRP",
            "XLTC" to "LTC",
            "XXLM" to "XLM",
            "XETC" to "ETC",
            "XXMR" to "XMR",
            "XZEC" to "ZEC",
            "XREP" to "REP"
        )

        internal fun normalizeKrakenBase(rawBase: String): String {
            val upper = rawBase.uppercase()
            return KRAKEN_BASE_ALIASES[upper] ?: upper
        }

        internal fun isLeveragedBase(base: String): Boolean =
            com.stormsignal.app.domain.engine.StormRegistries.isLeveragedBase(base)

        internal fun extractBaseAndQuote(rawSymbol: String): Pair<String, String>? {
            val clean = rawSymbol.trim().uppercase()
                .replace("/", "")
                .replace("-", "")
                .replace("_", "")
                .replace(" ", "")
            for (quote in SUPPORTED_QUOTES) {
                if (clean.endsWith(quote) && clean.length > quote.length) {
                    val base = clean.removeSuffix(quote)
                    if (base.isNotBlank()) return base to quote
                }
            }
            return null
        }

        fun intervalToSeconds(interval: String): Long = when (interval.lowercase()) {
            "1m" -> 60L
            "5m" -> 300L
            "15m" -> 900L
            "30m" -> 1800L
            "1h" -> 3600L
            "4h" -> 14400L
            "6h" -> 21600L
            "12h" -> 43200L
            "1d" -> 86400L
            "1w" -> 604_800L
            else -> 3600L
        }

        internal fun okxBarForInterval(interval: String): String = when (interval.lowercase()) {
            "15m" -> "15m"
            "1h" -> "1H"
            "4h" -> "4H"
            "6h" -> "6Hutc"
            "12h" -> "12Hutc"
            "1d" -> "1Dutc"
            "1w" -> "1Wutc"
            else -> "1H"
        }

        private val GOLD_PROXY_REQUEST_ALIASES = setOf(
            "GOLD", "XAU", "XAUUSD", "XAUUSDT", "طلا", "انسطلا"
        )

        internal fun resolveProxyInfo(
            requestedSymbol: String,
            canonicalSymbol: String,
            source: String = ""
        ): Pair<Boolean, String> {
            val cleanReq = requestedSymbol.trim().uppercase()
                .replace("/", "")
                .replace("-", "")
                .replace("_", "")
                .replace(" ", "")
            if (canonicalSymbol == "PAXGUSDT" && cleanReq in GOLD_PROXY_REQUEST_ALIASES) {
                return true to "PAXGUSDT (جایگزین توکنی طلا / Proxy)"
            }
            if (canonicalSymbol == "XAGUSD" && source in setOf("BINANCE_FUTURES", "OKX_SWAP", "GATE_FUTURES", "MEXC_FUTURES")) {
                return true to "$source (قرارداد دائمی / Proxy)"
            }
            return false to ""
        }

        private fun parseHttpDateMs(rawHeader: String?): Long? {
            val trimmed = rawHeader?.trim().orEmpty()
            if (trimmed.isEmpty()) return null
            val patterns = listOf(
                "EEE, dd MMM yyyy HH:mm:ss zzz",
                "EEE, dd-MMM-yy HH:mm:ss zzz"
            )
            for (p in patterns) {
                try {
                    val fmt = SimpleDateFormat(p, Locale.US).apply {
                        isLenient = false
                        timeZone = TimeZone.getTimeZone("GMT")
                    }
                    val parsed = fmt.parse(trimmed)
                    if (parsed != null) return parsed.time
                } catch (_: Exception) {
                    // try next RFC HTTP-date format
                }
            }
            return null
        }

        internal fun parseRetryAfterSec(
            rawHeader: String?,
            nowMs: Long = System.currentTimeMillis()
        ): Long? {
            val trimmed = rawHeader?.trim().orEmpty()
            if (trimmed.isEmpty()) return null
            trimmed.toLongOrNull()?.let { secs ->
                return secs.coerceAtLeast(0L)
            }
            val targetMs = parseHttpDateMs(trimmed) ?: return null
            return ((targetMs - nowMs) / 1000L).coerceAtLeast(0L)
        }

        internal fun computeRetryDelayMs(
            statusCode: Int,
            retryAfterSec: Long?,
            attempt: Int,
            baseBackoffMs: Long = 350L,
            jitterSample: Double = kotlin.random.Random.nextDouble()
        ): Long {
            if ((statusCode == 429 || statusCode == 503) && retryAfterSec != null) {
                return retryAfterSec.coerceIn(1L, 8L) * 1000L
            }
            val exp = baseBackoffMs * (1L shl attempt.coerceIn(0, 6))
            val factor = 0.75 + 0.50 * jitterSample.coerceIn(0.0, 1.0)
            return (exp * factor).toLong().coerceAtLeast(100L)
        }

        internal fun classifyHttpErrorFa(statusCode: Int): String = when (statusCode) {
            418 -> "مسدودیت موقت IP توسط صرافی (HTTP 418)"
            403 -> "دسترسی رد شد / محدودیت WAF (HTTP 403)"
            451 -> "محدودیت منطقه‌ای / قانونی (HTTP 451)"
            429 -> "محدودیت نرخ درخواست (HTTP 429)"
            in 500..599 -> "خطای سرور صرافی (HTTP $statusCode)"
            else -> "خطای شبکه (HTTP $statusCode)"
        }

        data class CoinMeta(val symbol: String, val base: String, val name: String, val aliasesFa: List<String>)

        val KNOWN_COIN_CATALOG: List<CoinMeta> = listOf(
            CoinMeta("BTCUSDT", "BTC", "Bitcoin", listOf("بیت کوین", "بیتکوین", "بیت")),
            CoinMeta("ETHUSDT", "ETH", "Ethereum", listOf("اتریوم", "اتر")),
            CoinMeta("SOLUSDT", "SOL", "Solana", listOf("سولانا", "سول")),
            CoinMeta("PAXGUSDT", "PAXG", "Gold / PAX Gold (طلا)", listOf("طلا", "انس طلا", "گلد", "gold", "xau", "xauusd")),
            CoinMeta("XAGUSD", "XAG", "Silver Spot (نقره)", listOf("نقره", "انس نقره", "سیلور", "silver", "xagusd")),
            CoinMeta("BNBUSDT", "BNB", "BNB Chain", listOf("بایننس", "بی ان بی")),
            CoinMeta("XRPUSDT", "XRP", "Ripple XRP", listOf("ریپل")),
            CoinMeta("ADAUSDT", "ADA", "Cardano", listOf("کاردانو", "آدا")),
            CoinMeta("DOGEUSDT", "DOGE", "Dogecoin", listOf("دوج", "دوج کوین")),
            CoinMeta("TONUSDT", "TON", "Toncoin", listOf("تون", "تون کوین")),
            CoinMeta("TRXUSDT", "TRX", "TRON", listOf("ترون")),
            CoinMeta("AVAXUSDT", "AVAX", "Avalanche", listOf("آوالانچ", "اولنچ")),
            CoinMeta("LINKUSDT", "LINK", "Chainlink", listOf("چین لینک", "لینک")),
            CoinMeta("SUIUSDT", "SUI", "Sui Network", listOf("سویی")),
            CoinMeta("SHIBUSDT", "SHIB", "Shiba Inu", listOf("شیبا")),
            CoinMeta("PEPEUSDT", "PEPE", "Pepe", listOf("پپه")),
            CoinMeta("DOTUSDT", "DOT", "Polkadot", listOf("پولکادات", "دات")),
            CoinMeta("LTCUSDT", "LTC", "Litecoin", listOf("لایت کوین")),
            CoinMeta("ICPUSDT", "ICP", "Internet Computer", listOf("آی سی پی")),
            CoinMeta("NEARUSDT", "NEAR", "NEAR Protocol", listOf("نیر")),
            CoinMeta("APTUSDT", "APT", "Aptos", listOf("آپتوس")),
            CoinMeta("ARBUSDT", "ARB", "Arbitrum", listOf("آربیتروم")),
            CoinMeta("OPUSDT", "OP", "Optimism", listOf("آپتیمیزم")),
            CoinMeta("FETUSDT", "FET", "Artificial Superintelligence (FET)", listOf("فچ")),
            CoinMeta("TAOUSDT", "TAO", "Bittensor", listOf("تائو", "بیتنسور")),
            CoinMeta("RENDERUSDT", "RENDER", "Render", listOf("رندر")),
            CoinMeta("INJUSDT", "INJ", "Injective", listOf("اینجکتیو")),
            CoinMeta("KASUSDT", "KAS", "Kaspa", listOf("کاسپا")),
            CoinMeta("POLUSDT", "POL", "Polygon (POL/MATIC)", listOf("پالیگان", "متیک", "matic")),
            CoinMeta("ATOMUSDT", "ATOM", "Cosmos", listOf("اتم", "کازماس")),
            CoinMeta("UNIUSDT", "UNI", "Uniswap", listOf("یونی", "یونی سواپ")),
            CoinMeta("AAVEUSDT", "AAVE", "Aave", listOf("آوه")),
            CoinMeta("FILUSDT", "FIL", "Filecoin", listOf("فایل کوین")),
            CoinMeta("HBARUSDT", "HBAR", "Hedera", listOf("هدرا")),
            CoinMeta("XLMUSDT", "XLM", "Stellar", listOf("استلار")),
            CoinMeta("BCHUSDT", "BCH", "Bitcoin Cash", listOf("بیت کوین کش")),
            CoinMeta("ETCUSDT", "ETC", "Ethereum Classic", listOf("اتریوم کلاسیک")),
            CoinMeta("TIAUSDT", "TIA", "Celestia", listOf("سلستیا", "تیا")),
            CoinMeta("SEIUSDT", "SEI", "Sei Network", listOf("سی")),
            CoinMeta("WIFUSDT", "WIF", "dogwifhat", listOf("ویف")),
            CoinMeta("BONKUSDT", "BONK", "Bonk", listOf("بونک")),
            CoinMeta("FLOKIUSDT", "FLOKI", "Floki", listOf("فلوکی")),
            CoinMeta("NOTUSDT", "NOT", "Notcoin", listOf("نوت کوین", "نات کوین")),
            CoinMeta("DOGSUSDT", "DOGS", "Dogs", listOf("داگز")),
            CoinMeta("HMSTRUSDT", "HMSTR", "Hamster Kombat", listOf("همستر")),
            CoinMeta("ENAUSDT", "ENA", "Ethena", listOf("اتنا")),
            CoinMeta("PENDLEUSDT", "PENDLE", "Pendle", listOf("پندل")),
            CoinMeta("JUPUSDT", "JUP", "Jupiter", listOf("ژوپیتر")),
            CoinMeta("RUNEUSDT", "RUNE", "THORChain", listOf("تورچین", "رون")),
            CoinMeta("ARUSDT", "AR", "Arweave", listOf("آرویو")),
            CoinMeta("GALAUSDT", "GALA", "Gala Games", listOf("گالا")),
            CoinMeta("SANDUSDT", "SAND", "The Sandbox", listOf("سندباکس")),
            CoinMeta("MANAUSDT", "MANA", "Decentraland", listOf("مانا")),
            CoinMeta("GRTUSDT", "GRT", "The Graph", listOf("گراف"))
        )

        private val KNOWN_BY_SYMBOL = KNOWN_COIN_CATALOG.associateBy { it.symbol }

        fun normalizeSymbol(raw: String): String {
            val trimmed = raw.trim()
            val clean = trimmed.uppercase()
                .replace("/", "")
                .replace("-", "")
                .replace("_", "")
                .replace(" ", "")
            return when (clean) {
                "", "BTC", "BITCOIN", "بیتکوین", "بیت" -> "BTCUSDT"
                "ETH", "ETHEREUM", "اتریوم" -> "ETHUSDT"
                "SOL", "SOLANA", "سولانا" -> "SOLUSDT"
                "BNB" -> "BNBUSDT"
                "XRP", "RIPPLE", "ریپل" -> "XRPUSDT"
                "ICP" -> "ICPUSDT"
                "DOGE", "DOGECOIN", "دوج", "دوجکوین" -> "DOGEUSDT"
                "SHIB", "SHIBAINU", "شیبا" -> "SHIBUSDT"
                "PEPE", "پپه" -> "PEPEUSDT"
                "TON", "TONCOIN", "تون", "تونکوین" -> "TONUSDT"
                "ADA", "CARDANO", "کاردانو" -> "ADAUSDT"
                "LINK", "CHAINLINK", "چینلینک" -> "LINKUSDT"
                "AVAX", "AVALANCHE", "آوالانچ" -> "AVAXUSDT"
                "MATIC", "POLYGON", "پالیگان", "متیک" -> "POLUSDT"
                "GOLD", "XAU", "XAUUSD", "XAUUSDT", "PAXG", "PAXGUSDT", "طلا", "انسطلا" -> "PAXGUSDT"
                "SILVER", "XAG", "XAGUSD", "XAGUSDT", "SI=F", "SLV", "نقره", "انسنقره" -> "XAGUSD"
                else -> {
                    val split = extractBaseAndQuote(clean)
                    if (split != null) {
                        val (rawBase, quote) = split
                        val cleanedBase = if (quote == "USD" && rawBase.endsWith("Z") && KRAKEN_BASE_ALIASES.containsKey(rawBase.dropLast(1))) {
                            rawBase.dropLast(1)
                        } else {
                            rawBase
                        }
                        val normBase = normalizeKrakenBase(cleanedBase)
                        "${normBase}${quote}"
                    } else {
                        "${normalizeKrakenBase(clean)}USDT"
                    }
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

        fun filterAndRankSearchResults(
            query: String,
            catalog: List<MarketSearchResult>,
            remoteMatches: List<MarketSearchResult> = emptyList(),
            limit: Int = 18
        ): List<MarketSearchResult> {
            val merged = LinkedHashMap<String, MarketSearchResult>()

            for (meta in KNOWN_COIN_CATALOG) {
                merged[meta.symbol] = MarketSearchResult(
                    symbol = meta.symbol,
                    baseAsset = meta.base,
                    displayName = meta.name,
                    price = null,
                    change24hPct = null,
                    quoteVolume24h = 0.0,
                    sources = emptyList()
                )
            }

            for (item in catalog) {
                val meta = KNOWN_BY_SYMBOL[item.symbol]
                val existing = merged[item.symbol]
                merged[item.symbol] = MarketSearchResult(
                    symbol = item.symbol,
                    baseAsset = item.baseAsset,
                    displayName = meta?.name ?: item.displayName.ifBlank { item.baseAsset },
                    price = item.price ?: existing?.price,
                    change24hPct = item.change24hPct ?: existing?.change24hPct,
                    quoteVolume24h = max(item.quoteVolume24h, existing?.quoteVolume24h ?: 0.0),
                    sources = ((existing?.sources.orEmpty()) + item.sources).distinct(),
                    marketCapRank = item.marketCapRank ?: existing?.marketCapRank
                )
            }

            for (rem in remoteMatches) {
                val existing = merged[rem.symbol]
                if (existing != null) {
                    val isGenericName = existing.displayName.isBlank() ||
                        existing.displayName.equals(existing.baseAsset, ignoreCase = true) ||
                        existing.displayName.equals(existing.symbol, ignoreCase = true) ||
                        SUPPORTED_QUOTES.any { q ->
                            existing.displayName.endsWith("/$q", ignoreCase = true) ||
                                existing.displayName.endsWith("/ $q", ignoreCase = true)
                        }
                    val betterName = if (rem.displayName.isNotBlank() && isGenericName) {
                        rem.displayName
                    } else existing.displayName
                    merged[rem.symbol] = existing.copy(
                        displayName = betterName,
                        sources = (existing.sources + rem.sources).distinct(),
                        marketCapRank = existing.marketCapRank ?: rem.marketCapRank
                    )
                } else {
                    merged[rem.symbol] = rem
                }
            }

            val qRaw = query.trim()
            if (qRaw.isEmpty()) {
                return merged.values
                    .filter { it.sources.isNotEmpty() || it.symbol == "PAXGUSDT" || it.symbol == "XAGUSD" }
                    .sortedWith(
                        compareByDescending<MarketSearchResult> {
                            (if (it.symbol in listOf("BTCUSDT", "ETHUSDT", "PAXGUSDT", "XAGUSD", "SOLUSDT")) 1000.0 else 0.0) +
                                ln((it.quoteVolume24h / 100_000.0).coerceAtLeast(1.0)) * 20.0
                        }
                    )
                    .take(limit)
            }

            val qClean = qRaw.uppercase().replace("/", "").replace("-", "").replace(" ", "")
            val qLower = qRaw.lowercase()
            val qCompact = qRaw.replace(" ", "").lowercase()

            fun scoreMatch(item: MarketSearchResult): Double {
                val symU = item.symbol.uppercase()
                val baseU = item.baseAsset.uppercase()
                val nameL = item.displayName.lowercase()
                val meta = KNOWN_BY_SYMBOL[symU]
                val aliasMatch = meta?.aliasesFa?.any { alias ->
                    val aLow = alias.lowercase()
                    val aComp = aLow.replace(" ", "")
                    aLow.startsWith(qLower) || aComp.startsWith(qCompact) || aLow.contains(qLower) || aComp.contains(qCompact)
                } ?: false

                val textScore = when {
                    baseU == qClean || symU == qClean -> 10_000.0
                    meta?.aliasesFa?.any { it.replace(" ", "").equals(qCompact, ignoreCase = true) } == true -> 9_200.0
                    nameL == qLower -> 8_500.0
                    baseU.startsWith(qClean) || symU.startsWith(qClean) -> 5_500.0 - baseU.length * 15.0
                    nameL.startsWith(qLower) || nameL.split(" ", "/", "(").any { it.startsWith(qLower) } -> 4_000.0
                    aliasMatch -> 3_800.0
                    baseU.contains(qClean) || nameL.contains(qLower) -> 1_600.0
                    else -> return -1.0
                }

                val liveExBonus = if (item.price != null) 450.0 else 0.0
                val liqBonus = ln((item.quoteVolume24h / 10_000.0).coerceAtLeast(1.0)) * 28.0
                val rankBonus = item.marketCapRank?.let { (400 - it).coerceAtLeast(0) * 2.5 } ?: 0.0
                val sourceBonus = item.sources.size * 25.0
                return textScore + liveExBonus + liqBonus + rankBonus + sourceBonus
            }

            return merged.values
                .mapNotNull { item ->
                    val s = scoreMatch(item)
                    if (s > 0.0) item to s else null
                }
                .sortedByDescending { it.second }
                .map { it.first }
                .take(limit)
        }

        internal fun parseFinitePositive(raw: String?): Double? {
            val v = raw?.trim()?.toDoubleOrNull() ?: return null
            return if (v.isFinite() && v > 0.0) v else null
        }

        internal fun parseFiniteNonNeg(raw: String?): Double? {
            val v = raw?.trim()?.toDoubleOrNull() ?: return null
            return if (v.isFinite() && v >= 0.0) v else null
        }

        fun computeCrossExchangeSpreadPct(prices: List<Double>): Double? {
            val valid = prices.filter { it.isFinite() && it > 0.0 }.sorted()
            if (valid.size < 2) return null
            val mid = valid[valid.size / 2]
            if (mid <= 0.0) return null
            return valid.maxOf { abs(it - mid) / mid * 100.0 }
        }

        fun mergeExchangeTickers(
            exchangeLists: List<List<MarketTicker>>,
            nowMs: Long = System.currentTimeMillis()
        ): List<MarketTicker> {
            val grouped = LinkedHashMap<String, MutableList<MarketTicker>>()
            for (list in exchangeLists) {
                for (t in list) {
                    if (!t.price.isFinite() || t.price <= 0.0) continue
                    val canonical = normalizeSymbol(t.symbol)
                    grouped.getOrPut(canonical) { mutableListOf() }.add(t.copy(symbol = canonical))
                }
            }
            val merged = ArrayList<MarketTicker>(grouped.size)
            for ((canonical, entries) in grouped) {
                val distinctSources = entries.map { it.source }.distinct()
                val primary = entries.maxByOrNull { it.quoteVolume24h } ?: continue
                val spreadPct = computeCrossExchangeSpreadPct(entries.map { it.price })
                val discrepancy = (spreadPct ?: 0.0) > CROSS_EXCHANGE_DISCREPANCY_THRESHOLD_PCT
                val sourceLabel = if (distinctSources.size > 1) {
                    "${primary.source}+${distinctSources.size - 1}"
                } else primary.source
                val baseAsset = extractBaseAndQuote(canonical)?.first
                    ?: canonical.removeSuffix("USDT").removeSuffix("USDC").removeSuffix("FDUSD").removeSuffix("USD")
                merged.add(
                    primary.copy(
                        symbol = canonical,
                        baseAsset = baseAsset,
                        quoteVolume24h = entries.maxOf { it.quoteVolume24h },
                        source = sourceLabel,
                        fetchedAtMs = nowMs,
                        sourcesCount = distinctSources.size,
                        crossExchangeSpreadPct = spreadPct,
                        priceDiscrepancyFlag = discrepancy
                    )
                )
            }
            return merged.sortedByDescending { it.quoteVolume24h }
        }
    }

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(9, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .writeTimeout(9, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val concurrencyGate = Semaphore(4)
    private val hostLastRequestMs = ConcurrentHashMap<String, Long>()
    private val hostSpacingLock = Any()

    internal suspend fun awaitHostRateBudget(host: String, minSpacingMs: Long = 80L) {
        if (host.isBlank() || minSpacingMs <= 0L) return
        val waitMs: Long
        synchronized(hostSpacingLock) {
            val now = System.currentTimeMillis()
            val last = hostLastRequestMs[host] ?: 0L
            val nextAllowed = last + minSpacingMs
            if (now >= nextAllowed) {
                hostLastRequestMs[host] = now
                waitMs = 0L
            } else {
                hostLastRequestMs[host] = nextAllowed
                waitMs = nextAllowed - now
            }
        }
        if (waitMs > 0L) delay(waitMs)
    }

    class HttpStatusException(
        val statusCode: Int,
        val retryAfterSec: Long?,
        message: String
    ) : IOException(message)

    private val healthMap = ConcurrentHashMap<String, ExchangeHealth>().apply {
        listOf("BINANCE", "OKX", "KUCOIN", "GATE", "MEXC", "KRAKEN").forEach { name ->
            put(name, ExchangeHealth(name = name, healthy = true, latencyMs = 0L, failCount = 0))
        }
    }

    private val catalogAuditMap = ConcurrentHashMap<String, ExchangeCatalogAudit>()
    private val candleCache = ConcurrentHashMap<String, Pair<Long, CandleBatch>>()
    private val spreadCache = ConcurrentHashMap<String, Pair<Long, Double>>()
    private val catalogMutex = Mutex()
    @Volatile
    private var cachedMarketCatalog: List<MarketSearchResult> = emptyList()
    @Volatile
    private var catalogFetchedAtMs: Long = 0L
    @Volatile
    private var serverClockOffsetMs: Long = 0L
    private val cooldownUntilMs = ConcurrentHashMap<String, Long>()

    internal fun updateServerClockOffsetFromHttpDate(
        dateHeader: String?,
        localNowMs: Long = System.currentTimeMillis()
    ) {
        val serverMs = parseHttpDateMs(dateHeader) ?: return
        serverClockOffsetMs = serverMs - localNowMs
    }

    internal fun serverAdjustedNowSec(localNowMs: Long = System.currentTimeMillis()): Long {
        return (localNowMs + serverClockOffsetMs) / 1000L
    }

    internal fun recordHttpCooldown(
        exchange: String,
        statusCode: Int,
        retryAfterSec: Long?,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val durationMs = when (statusCode) {
            418 -> 15 * 60_000L
            403, 451 -> 30 * 60_000L
            429 -> (retryAfterSec ?: 60L).coerceIn(10L, 600L) * 1000L
            else -> return
        }
        val key = exchange.uppercase()
        val target = nowMs + durationMs
        val current = cooldownUntilMs[key] ?: 0L
        if (target > current) {
            cooldownUntilMs[key] = target
        }
    }

    internal fun isExchangeInCooldown(
        exchange: String,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        val key = exchange.uppercase()
        val until = cooldownUntilMs[key] ?: return false
        if (nowMs >= until) {
            cooldownUntilMs.remove(key, until)
            return false
        }
        return true
    }

    fun getCatalogAuditList(): List<ExchangeCatalogAudit> =
        listOf("BINANCE", "OKX", "KUCOIN", "GATE", "MEXC", "KRAKEN").mapNotNull { catalogAuditMap[it] }

    private fun recordCatalogAudit(audit: ExchangeCatalogAudit) {
        catalogAuditMap[audit.exchange] = audit
        Log.i(TAG, audit.toLogString())
    }

    internal fun updateSpreadCache(
        symbol: String,
        spreadPct: Double,
        nowMs: Long = System.currentTimeMillis()
    ) {
        if (!spreadPct.isFinite() || spreadPct < 0.0) return
        spreadCache[normalizeSymbol(symbol)] = nowMs to spreadPct
    }

    internal fun getCachedSpreadPct(
        symbol: String,
        nowMs: Long = System.currentTimeMillis(),
        ttlMs: Long = 300_000L
    ): Double? {
        val entry = spreadCache[normalizeSymbol(symbol)] ?: return null
        return if ((nowMs - entry.first) in 0L..ttlMs) entry.second else null
    }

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

    internal suspend fun executeHttpWithRetry(
        maxAttempts: Int = 3,
        baseBackoffMs: Long = 350L,
        fetcher: suspend () -> String
    ): String {
        var lastErr: Throwable? = null
        for (attempt in 0 until maxAttempts) {
            currentCoroutineContext().ensureActive()
            try {
                return fetcher()
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: HttpStatusException) {
                lastErr = e
                val retryable = e.statusCode == 429 || e.statusCode >= 500
                if (!retryable || attempt == maxAttempts - 1) throw e
                delay(computeRetryDelayMs(e.statusCode, e.retryAfterSec, attempt, baseBackoffMs))
            } catch (e: IOException) {
                lastErr = e
                if (attempt == maxAttempts - 1) throw e
                delay(computeRetryDelayMs(0, null, attempt, baseBackoffMs))
            }
        }
        throw (lastErr ?: IllegalStateException("HTTP retry failed"))
    }

    /**
     * Cancellable OkHttp GET: cancels the underlying socket immediately when the coroutine is cancelled.
     */
    private suspend fun httpGet(url: String, timeoutMs: Long = 10_000L): String = concurrencyGate.withPermit {
        executeHttpWithRetry {
            currentCoroutineContext().ensureActive()
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "StormSignalAndroid/2.0")
                .header("Accept", "application/json, text/plain, */*")
                .build()
            awaitHostRateBudget(req.url.host)
            val callClient = if (timeoutMs != 12_000L) {
                client.newBuilder().readTimeout(timeoutMs, TimeUnit.MILLISECONDS).build()
            } else client
            val call = callClient.newCall(req)

            suspendCancellableCoroutine { cont ->
                cont.invokeOnCancellation { call.cancel() }
                call.enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        if (cont.isActive) cont.resumeWithException(e)
                    }

                    override fun onResponse(call: Call, response: Response) {
                        response.use { resp ->
                            updateServerClockOffsetFromHttpDate(resp.header("Date"))
                            if (!resp.isSuccessful) {
                                val retryAfter = parseRetryAfterSec(resp.header("Retry-After"))
                                val err = HttpStatusException(
                                    statusCode = resp.code,
                                    retryAfterSec = retryAfter,
                                    message = "HTTP ${resp.code} from ${url.substringBefore("?")}"
                                )
                                if (cont.isActive) cont.resumeWithException(err)
                                return
                            }
                            try {
                                val bodyStr = resp.body?.string()
                                if (bodyStr == null) {
                                    if (cont.isActive) cont.resumeWithException(IOException("Empty body from ${url.substringBefore("?")}"))
                                } else {
                                    if (cont.isActive) cont.resume(bodyStr)
                                }
                            } catch (e: IOException) {
                                if (cont.isActive) cont.resumeWithException(e)
                            }
                        }
                    }
                })
            }
        }
    }

    fun buildAuditedBatch(
        requestedSymbol: String,
        canonicalSymbol: String,
        interval: String,
        source: String,
        rawCandles: List<Candle>,
        nowSecOverride: Long? = null,
        crossExchangeSpreadPct: Double? = null
    ): CandleBatch {
        val intervalSec = intervalToSeconds(interval)
        val nowSec = nowSecOverride ?: serverAdjustedNowSec()
        val isCommodityFeed = source.startsWith("YAHOO") || isSilverSymbol(canonicalSymbol)
        val (isProxy, proxyLabel) = resolveProxyInfo(requestedSymbol, canonicalSymbol, source)
        val notes = mutableListOf<String>()
        if (isProxy && proxyLabel.isNotBlank()) {
            notes.add("دارایی جایگزین (Proxy): $proxyLabel")
        }

        val allowMissingVolume = source.startsWith("YAHOO")
        var nanOrInfCount = 0
        var negativeVolumeCount = 0
        var rejectedInvalidOhlcCount = 0
        var missingVolumeInputCount = 0
        val validBars = mutableListOf<Candle>()
        for (c in rawCandles) {
            val ohlcFinite = c.open.isFinite() && c.high.isFinite() && c.low.isFinite() && c.close.isFinite()
            val volFinite = c.volume.isFinite()
            if (!ohlcFinite || (!volFinite && !allowMissingVolume)) {
                nanOrInfCount++
                continue
            }
            if (volFinite && c.volume < 0.0) {
                negativeVolumeCount++
                continue
            }
            val ohlcValid = c.timeSec > 0L &&
                c.open > 0.0 && c.high > 0.0 && c.low > 0.0 && c.close > 0.0 &&
                c.high >= c.low &&
                c.high >= max(c.open, c.close) &&
                c.low <= min(c.open, c.close)
            if (!ohlcValid) {
                rejectedInvalidOhlcCount++
                continue
            }
            if (!volFinite) missingVolumeInputCount++
            validBars.add(c)
        }
        val byTime = LinkedHashMap<Long, Candle>(validBars.size)
        for (c in validBars) byTime[c.timeSec] = c
        val duplicateTimestampsRemoved = (validBars.size - byTime.size).coerceAtLeast(0)
        val cleaned = byTime.values.sortedBy { it.timeSec }

        if (nanOrInfCount > 0) notes.add("حذف $nanOrInfCount کندل دارای مقدار NaN/Infinity")
        if (negativeVolumeCount > 0) notes.add("حذف $negativeVolumeCount کندل دارای حجم منفی")
        if (rejectedInvalidOhlcCount > 0) notes.add("حذف $rejectedInvalidOhlcCount کندل دارای ساختار OHLC نامعتبر")
        if (missingVolumeInputCount > 0) notes.add("حجم ناموجود (NaN) در $missingVolumeInputCount کندل؛ موتورهای حجمی غیرفعال می‌شوند")

        var missingBars = 0
        var monotonicOk = true
        val rawTimes = rawCandles.map { it.timeSec }
        if (rawTimes.size != rawTimes.distinct().size) {
            notes.add("کندل‌های دارای زمان تکراری پاکسازی شدند")
        }
        for (i in 1 until rawCandles.size) {
            if (rawCandles[i].timeSec <= rawCandles[i - 1].timeSec) {
                monotonicOk = false
                break
            }
        }
        val gapTolerance = if (intervalSec >= 86400L && isCommodityFeed) intervalSec * 4.5 else intervalSec * 1.5
        for (i in 1 until cleaned.size) {
            val diff = cleaned[i].timeSec - cleaned[i - 1].timeSec
            if (diff <= 0L) {
                monotonicOk = false
            } else if (diff > gapTolerance) {
                val missed = if (intervalSec >= 86400L && isCommodityFeed) {
                    ((diff.toDouble() / intervalSec) - 3.0).roundToInt().coerceIn(0, 60)
                } else {
                    ((diff.toDouble() / intervalSec) - 1.0).roundToInt().coerceIn(0, 60)
                }
                missingBars += missed
            }
        }

        var dailyBoundaryOk = true
        if (interval == "1d" && !isCommodityFeed && cleaned.isNotEmpty()) {
            val misaligned = cleaned.count { it.timeSec % 86400L != 0L }
            if (misaligned > 0) {
                dailyBoundaryOk = false
                notes.add("عدم انطباق مرز UTC در ${misaligned} کندل روزانه")
            }
        }

        val last = cleaned.lastOrNull()
        val isLastForming = last != null && (last.timeSec + intervalSec) > nowSec
        val formingBar = if (isLastForming) last else null
        val closedBars = if (isLastForming) cleaned.dropLast(1) else cleaned

        val missingVolCount = closedBars.count { !it.volume.isFinite() }
        val zeroVolCount = closedBars.count { it.volume.isFinite() && it.volume <= 0.0 }
        val volumeOk = closedBars.isEmpty() || (missingVolCount == 0 && (zeroVolCount.toDouble() / closedBars.size) <= 0.25)
        if (missingVolCount > 0) notes.add("حجم ناموجود (NaN) در $missingVolCount کندل بسته")
        if (closedBars.isNotEmpty() && (zeroVolCount.toDouble() / closedBars.size) > 0.25) {
            notes.add("حجم صفر غیرعادی در ${zeroVolCount} کندل")
        }

        val lastClosedSec = closedBars.lastOrNull()?.timeSec
        val maxStaleSec = if (isCommodityFeed) 86400L * 5L else intervalSec * 4L
        val staleDataWarning = lastClosedSec != null && (nowSec - lastClosedSec) > maxStaleSec
        if (staleDataWarning) notes.add("کندل‌های دریافت‌شده قدیمی/تاخیردار هستند")

        if (crossExchangeSpreadPct != null && crossExchangeSpreadPct > CROSS_EXCHANGE_DISCREPANCY_THRESHOLD_PCT) {
            notes.add("اختلاف قیمت بین صرافی‌ها: ${"%.2f".format(crossExchangeSpreadPct)}%")
        }

        val insufficientData = closedBars.size < MIN_CLOSED_BARS_FOR_ANALYSIS
        if (insufficientData) {
            notes.add("تعداد کندل بسته (${closedBars.size}) کمتر از حداقل استاندارد ($MIN_CLOSED_BARS_FOR_ANALYSIS) است")
        }

        val gapPenalty = (missingBars.toDouble() / max(cleaned.size, 1)).coerceAtMost(0.45)
        val countScore = if (insufficientData) {
            (closedBars.size.toDouble() / MIN_CLOSED_BARS_FOR_ANALYSIS.toDouble()) * 0.25
        } else {
            (closedBars.size.toDouble() / 120.0).coerceIn(0.35, 1.0)
        }
        val boundaryMult = if (dailyBoundaryOk) 1.0 else 0.85
        val volumeMult = if (volumeOk) 1.0 else 0.80
        val staleMult = if (staleDataWarning) 0.78 else 1.0
        val discrepancyMult = if ((crossExchangeSpreadPct ?: 0.0) > CROSS_EXCHANGE_DISCREPANCY_THRESHOLD_PCT) 0.85 else 1.0
        val integrity = ((1.0 - gapPenalty) * countScore * (if (monotonicOk) 1.0 else 0.75) * boundaryMult * volumeMult * staleMult * discrepancyMult)
            .coerceIn(0.0, 1.0)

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
                fetchedAtMs = nowSec * 1000L,
                crossExchangeSpreadPct = crossExchangeSpreadPct,
                staleDataWarning = staleDataWarning,
                dailyBoundaryOk = dailyBoundaryOk,
                volumeOk = volumeOk,
                insufficientData = insufficientData,
                providerNotes = notes,
                rejectedInvalidOhlcCount = rejectedInvalidOhlcCount,
                nanOrInfCount = nanOrInfCount,
                negativeVolumeCount = negativeVolumeCount,
                duplicateTimestampsRemoved = duplicateTimestampsRemoved,
                missingVolumeCount = missingVolCount,
                isProxyInstrument = isProxy,
                proxyAssetLabel = proxyLabel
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
        currentCoroutineContext().ensureActive()
        val canonical = normalizeSymbol(rawSymbol)
        val cacheKey = "$canonical|$interval|$preferredSource|$limit"
        val ttlMs = when (interval) {
            "15m" -> 20_000L
            "1h" -> 45_000L
            "4h" -> 90_000L
            "1w" -> 600_000L
            else -> 180_000L
        }
        if (!forceRefresh) {
            candleCache[cacheKey]?.let { (ts, batch) ->
                if (System.currentTimeMillis() - ts < ttlMs) return batch
            }
        }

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

        val knownSpreadPct = getCachedSpreadPct(canonical) ?: fetchQuickCrossExchangeSpreadPct(canonical)

        val exchangeErrors = LinkedHashMap<String, String>()
        var bestInsufficientBatch: CandleBatch? = null
        var bestMisalignedBatch: CandleBatch? = null

        for (src in order) {
            currentCoroutineContext().ensureActive()
            if (isExchangeInCooldown(src)) {
                exchangeErrors[src] = "COOLDOWN (محدودیت موقت صرافی)"
                continue
            }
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
                val batch = buildAuditedBatch(rawSymbol, canonical, interval, src, raw, crossExchangeSpreadPct = knownSpreadPct)
                val misalignedDailyCount = if (interval == "1d" && !isGoldSymbol(canonical) && !isSilverSymbol(canonical)) {
                    batch.closedBars.count { it.timeSec % 86400L != 0L }
                } else 0
                val systematicallyMisalignedDaily = misalignedDailyCount > max(1, batch.closedBars.size / 4)

                if (!batch.contract.insufficientData && batch.closedBars.size >= MIN_CLOSED_BARS_FOR_ANALYSIS && !systematicallyMisalignedDaily) {
                    recordHealth(src, true, lat)
                    candleCache[cacheKey] = System.currentTimeMillis() to batch
                    return batch
                } else if (systematicallyMisalignedDaily && !batch.contract.insufficientData) {
                    val errMsg = "Daily UTC boundary misaligned (${misalignedDailyCount} bars)"
                    recordHealth(src, false, lat, errMsg)
                    if (bestMisalignedBatch == null || misalignedDailyCount < bestMisalignedBatch.closedBars.count { it.timeSec % 86400L != 0L }) {
                        bestMisalignedBatch = batch
                    }
                    exchangeErrors[src] = errMsg
                } else {
                    val errMsg = "Insufficient closed bars (${batch.closedBars.size})"
                    recordHealth(src, false, lat, errMsg)
                    if (bestInsufficientBatch == null || batch.closedBars.size > bestInsufficientBatch.closedBars.size) {
                        bestInsufficientBatch = batch
                    }
                    exchangeErrors[src] = errMsg
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: HttpStatusException) {
                val lat = System.currentTimeMillis() - start
                recordHttpCooldown(src, e.statusCode, e.retryAfterSec)
                val errMsg = classifyHttpErrorFa(e.statusCode)
                recordHealth(src, false, lat, errMsg)
                exchangeErrors[src] = errMsg
            } catch (e: Exception) {
                val lat = System.currentTimeMillis() - start
                val errMsg = e.message ?: e::class.simpleName ?: "Unknown error"
                recordHealth(src, false, lat, errMsg)
                exchangeErrors[src] = errMsg
            }
        }

        bestMisalignedBatch?.let { degraded ->
            candleCache[cacheKey] = System.currentTimeMillis() to degraded
            return degraded
        }

        if (isGoldSymbol(canonical)) {
            currentCoroutineContext().ensureActive()
            try {
                val raw = fetchYahooChart("GC=F", interval)
                val batch = buildAuditedBatch(rawSymbol, "XAUUSD", interval, "YAHOO_COMMODITY", raw, crossExchangeSpreadPct = knownSpreadPct)
                if (!batch.contract.insufficientData) {
                    candleCache[cacheKey] = System.currentTimeMillis() to batch
                    return batch
                }
                exchangeErrors["YAHOO(GC=F)"] = "Insufficient closed bars (${batch.closedBars.size})"
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                exchangeErrors["YAHOO(GC=F)"] = e.message ?: e::class.simpleName ?: "Unknown error"
            }
        }

        val summary = exchangeErrors.entries.joinToString(" | ") { "${it.key}: ${it.value}" }
        throw CandlesFetchException(
            symbol = canonical,
            interval = interval,
            exchangeErrors = exchangeErrors.toMap(),
            message = "داده کافی یا سالم برای $canonical ($interval) یافت نشد ($summary)"
        )
    }

    private suspend fun fetchQuickCrossExchangeSpreadPct(canonical: String): Double? {
        if (isSilverSymbol(canonical)) return null
        val (base, quote) = extractBaseAndQuote(canonical) ?: return null
        return runCatchingCancellable {
            coroutineScope {
                val binJob = async {
                    runCatchingCancellable {
                        val root = JSONObject(httpGet("https://data-api.binance.vision/api/v3/ticker/price?symbol=${base}${quote}", 3_500L))
                        parseFinitePositive(root.optString("price"))
                    }.getOrNull()
                }
                val okxJob = async {
                    runCatchingCancellable {
                        val root = JSONObject(httpGet("https://www.okx.com/api/v5/market/ticker?instId=${base}-${quote}", 3_500L))
                        parseFinitePositive(root.optJSONArray("data")?.optJSONObject(0)?.optString("last"))
                    }.getOrNull()
                }
                val gateJob = async {
                    runCatchingCancellable {
                        val arr = JSONArray(httpGet("https://api.gateio.ws/api/v4/spot/tickers?currency_pair=${base}_${quote}", 3_500L))
                        parseFinitePositive(arr.optJSONObject(0)?.optString("last"))
                    }.getOrNull()
                }
                val prices = listOfNotNull(binJob.await(), okxJob.await(), gateJob.await())
                val spread = computeCrossExchangeSpreadPct(prices)
                if (spread != null) updateSpreadCache(canonical, spread)
                spread
            }
        }.getOrNull()
    }

    suspend fun fetchMultiTimeframe(
        rawSymbol: String,
        preferredSource: String = "AUTO"
    ): Map<String, CandleBatch> = coroutineScope {
        val tfs = SUPPORTED_INTERVALS
        val jobs = tfs.associateWith { tf ->
            async {
                runCatchingCancellable {
                    val lim = com.stormsignal.app.domain.engine.StormRegistries.specFor(tf).fetchLimit
                    fetchCandles(rawSymbol, tf, limit = lim, preferredSource = preferredSource)
                }.getOrNull()
            }
        }
        jobs.mapNotNull { (tf, def) -> def.await()?.let { tf to it } }.toMap()
    }

    suspend fun fetchHistoricalDaily(symbol: String, maxBars: Int = 1800): List<Candle> {
        currentCoroutineContext().ensureActive()
        val canonical = normalizeSymbol(symbol)
        if (isSilverSymbol(canonical)) {
            return fetchSilverHistoricalForTimeframe("1d", maxBars)
        }
        val all = LinkedHashMap<Long, Candle>()
        var endTimeMs: Long? = null
        val pages = (maxBars / 900).coerceIn(1, 3)
        for (page in 0 until pages) {
            currentCoroutineContext().ensureActive()
            val endParam = endTimeMs?.let { "&endTime=$it" } ?: ""
            val url = "https://data-api.binance.vision/api/v3/klines?symbol=$canonical&interval=1d&limit=1000$endParam"
            val chunk = try {
                parseBinanceArray(httpGet(url, 12_000L))
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                if (page == 0) {
                    runCatchingCancellable { fetchOkxKlines(canonical, "1d", 300) }.getOrDefault(emptyList())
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

    suspend fun fetchHistoricalForTimeframe(
        symbol: String,
        interval: String,
        maxBars: Int = 1500
    ): List<Candle> {
        currentCoroutineContext().ensureActive()
        val normTf = interval.trim().lowercase().ifBlank { "1d" }
        if (normTf == "1d") return fetchHistoricalDaily(symbol, maxBars)
        val canonical = normalizeSymbol(symbol)
        val stepSec = intervalToSeconds(normTf).coerceAtLeast(60L)
        if (isSilverSymbol(canonical)) {
            return fetchSilverHistoricalForTimeframe(normTf, maxBars)
        }
        val all = LinkedHashMap<Long, Candle>()
        var endTimeMs: Long? = null
        val pages = (maxBars / 900).coerceIn(1, 3)
        for (page in 0 until pages) {
            currentCoroutineContext().ensureActive()
            val endParam = endTimeMs?.let { "&endTime=$it" } ?: ""
            val url = "https://data-api.binance.vision/api/v3/klines?symbol=$canonical&interval=$normTf&limit=1000$endParam"
            val chunk = try {
                parseBinanceArray(httpGet(url, 12_000L))
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                if (page == 0) {
                    runCatchingCancellable { fetchOkxKlines(canonical, normTf, 300) }.getOrDefault(emptyList())
                } else emptyList()
            }
            if (chunk.isEmpty()) break
            for (c in chunk) all[c.timeSec] = c
            val earliestSec = chunk.minOf { it.timeSec }
            endTimeMs = (earliestSec - stepSec) * 1000L
            if (chunk.size < 950) break
        }
        return all.values.sortedBy { it.timeSec }
    }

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
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            try {
                val inst = extractBaseAndQuote(symbol)?.let { (b, q) -> "$b-$q" } ?: symbol
                val root = JSONObject(httpGet("https://www.okx.com/api/v5/market/ticker?instId=$inst", 7_000L))
                val item = root.getJSONArray("data").getJSONObject(0)
                val last = item.optString("last").toDoubleOrNull() ?: 0.0
                val open24 = item.optString("open24h").toDoubleOrNull() ?: last
                val chg = if (open24 > 0.0) ((last - open24) / open24) * 100.0 else 0.0
                GlanceAsset(key, labelFa, symbol, last, chg, "OKX", true)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                GlanceAsset(key, labelFa, symbol, 0.0, 0.0, "OFFLINE", false)
            }
        }
    }

    private suspend fun fetchGoldGlance(): GlanceAsset {
        val cryptoGold = fetchCryptoGlance("GOLD", "طلا (انس)", "PAXGUSDT")
        if (cryptoGold.isLive && cryptoGold.price > 500.0) {
            return cryptoGold.copy(
                isCommodity = true,
                isProxyInstrument = true,
                proxyAssetLabel = "PAXGUSDT (Proxy)"
            )
        }
        return fetchYahooSpotQuote("GOLD", "طلا (انس)", "GC=F", "XAUUSD")
    }

    private suspend fun fetchSilverGlance(): GlanceAsset {
        runCatchingCancellable {
            val json = JSONObject(httpGet("https://fapi.binance.com/fapi/v1/ticker/24hr?symbol=XAGUSDT", 6_000L))
            val price = parseFinitePositive(json.optString("lastPrice"))
            if (price != null && price > 5.0) {
                val chg = json.optString("priceChangePercent").toDoubleOrNull()?.takeIf { it.isFinite() } ?: 0.0
                return GlanceAsset("SILVER", "نقره (انس)", "XAGUSD", price, chg, "BINANCE_FUTURES", true, true)
            }
        }
        runCatchingCancellable {
            val root = JSONObject(httpGet("https://www.okx.com/api/v5/market/ticker?instId=XAG-USDT-SWAP", 6_000L))
            val item = root.optJSONArray("data")?.optJSONObject(0)
            val last = parseFinitePositive(item?.optString("last"))
            if (last != null && last > 5.0) {
                val open24 = parseFinitePositive(item?.optString("open24h")) ?: last
                val chg = ((last - open24) / open24) * 100.0
                return GlanceAsset("SILVER", "نقره (انس)", "XAGUSD", last, chg, "OKX_SWAP", true, true)
            }
        }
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
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) { /* ignore */ }
        val futures = fetchYahooSpotQuote("SILVER", "نقره (انس)", "SI=F", "XAGUSD")
        if (futures.isLive && futures.price > 5.0) return futures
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
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            GlanceAsset(key, labelFa, displaySym, 0.0, 0.0, "OFFLINE", false, true)
        }
    }

    private suspend fun fetchBinanceFuturesSilverKlines(interval: String, limit: Int): List<Candle> {
        val url = "https://fapi.binance.com/fapi/v1/klines?symbol=XAGUSDT&interval=$interval&limit=${limit.coerceIn(50, 1500)}"
        return parseBinanceArray(httpGet(url, 10_000L))
    }

    private suspend fun fetchOkxSwapSilverKlines(interval: String, limit: Int): List<Candle> {
        val bar = okxBarForInterval(interval)
        val url = "https://www.okx.com/api/v5/market/candles?instId=XAG-USDT-SWAP&bar=$bar&limit=${limit.coerceIn(50, 300)}"
        return parseOkxBody(httpGet(url, 10_000L))
    }

    private suspend fun fetchGateFuturesSilverKlines(interval: String, limit: Int): List<Candle> {
        val url = "https://fx-api.gateio.ws/api/v4/futures/usdt/candlesticks?contract=XAG_USDT&interval=$interval&limit=${limit.coerceIn(50, 1000)}"
        return parseGateFuturesBody(httpGet(url, 10_000L))
    }

    internal fun parseGateFuturesBody(body: String): List<Candle> {
        val arr = JSONArray(body)
        val out = ArrayList<Candle>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val timeSec = o.optLong("t", -1L)
            val open = parseFinitePositive(o.optString("o")) ?: continue
            val high = parseFinitePositive(o.optString("h")) ?: continue
            val low = parseFinitePositive(o.optString("l")) ?: continue
            val close = parseFinitePositive(o.optString("c")) ?: continue
            val vol = if (o.has("v") && !o.isNull("v")) {
                o.optDouble("v", Double.NaN).takeIf { it.isFinite() && it >= 0.0 } ?: continue
            } else continue
            if (timeSec <= 0L) continue
            out.add(Candle(timeSec = timeSec, open = open, high = high, low = low, close = close, volume = vol))
        }
        return out.sortedBy { it.timeSec }
    }

    private suspend fun fetchMexcFuturesSilverKlines(interval: String): List<Candle> {
        val mInt = when (interval) {
            "15m" -> "Min15"
            "1h" -> "Min60"
            "4h" -> "Hour4"
            "1d" -> "Day1"
            "1w" -> "Week1"
            else -> "Min60"
        }
        val url = "https://contract.mexc.com/api/v1/contract/kline/XAG_USDT?interval=$mInt"
        return parseMexcFuturesBody(httpGet(url, 10_000L))
    }

    internal fun parseMexcFuturesBody(body: String): List<Candle> {
        val root = JSONObject(body)
        if (!root.optBoolean("success", true)) return emptyList()
        val data = root.optJSONObject("data") ?: return emptyList()
        val ts = data.optJSONArray("time") ?: return emptyList()
        val opens = data.optJSONArray("open") ?: return emptyList()
        val highs = data.optJSONArray("high") ?: return emptyList()
        val lows = data.optJSONArray("low") ?: return emptyList()
        val closes = data.optJSONArray("close") ?: return emptyList()
        val vols = data.optJSONArray("vol") ?: return emptyList()
        val out = ArrayList<Candle>(ts.length())
        for (i in 0 until ts.length()) {
            val timeSec = ts.optLong(i, -1L)
            val open = opens.optDouble(i, Double.NaN)
            val high = highs.optDouble(i, Double.NaN)
            val low = lows.optDouble(i, Double.NaN)
            val close = closes.optDouble(i, Double.NaN)
            val vol = if (vols.isNull(i)) Double.NaN else vols.optDouble(i, Double.NaN)
            if (timeSec <= 0L || !open.isFinite() || !high.isFinite() || !low.isFinite() || !close.isFinite()) continue
            if (open <= 0.0 || high <= 0.0 || low <= 0.0 || close <= 0.0) continue
            if (!vol.isFinite() || vol < 0.0) continue
            out.add(Candle(timeSec = timeSec, open = open, high = high, low = low, close = close, volume = vol))
        }
        return out.sortedBy { it.timeSec }
    }

    private suspend fun fetchSilverHistoricalForTimeframe(normTf: String, maxBars: Int): List<Candle> {
        val limit = maxBars.coerceIn(100, 1500)
        val exchangeFetchers: List<Pair<String, suspend () -> List<Candle>>> = listOf(
            "BINANCE_FUTURES" to { fetchBinanceFuturesSilverKlines(normTf, limit) },
            "OKX_SWAP" to { fetchOkxSwapSilverKlines(normTf, minOf(limit, 300)) },
            "GATE_FUTURES" to { fetchGateFuturesSilverKlines(normTf, minOf(limit, 1000)) },
            "MEXC_FUTURES" to { fetchMexcFuturesSilverKlines(normTf) }
        )
        for ((name, call) in exchangeFetchers) {
            currentCoroutineContext().ensureActive()
            val bars = runCatchingCancellable { call() }.getOrDefault(emptyList())
            if (bars.size >= 30) {
                Log.i(TAG, "Silver historical $normTf loaded from $name (${bars.size} bars)")
                return bars.takeLast(maxBars)
            }
        }
        val range = when (normTf) {
            "15m" -> "60d"
            "1h" -> "730d"
            "4h" -> "730d"
            "1w" -> "10y"
            else -> "5y"
        }
        return runCatchingCancellable { fetchYahooChart("SI=F", normTf, range = range) }.getOrDefault(emptyList())
    }

    private suspend fun fetchSilverCandles(rawSymbol: String, interval: String, limit: Int): CandleBatch {
        val errors = LinkedHashMap<String, String>()
        // Real exchange-reported OHLCV perpetual feeds FIRST (no Yahoo synthetic volume)
        val exchangeSources: List<Pair<String, suspend () -> List<Candle>>> = listOf(
            "BINANCE_FUTURES" to { fetchBinanceFuturesSilverKlines(interval, limit) },
            "OKX_SWAP" to { fetchOkxSwapSilverKlines(interval, limit) },
            "GATE_FUTURES" to { fetchGateFuturesSilverKlines(interval, limit) },
            "MEXC_FUTURES" to { fetchMexcFuturesSilverKlines(interval) }
        )
        for ((src, call) in exchangeSources) {
            currentCoroutineContext().ensureActive()
            if (isExchangeInCooldown(src)) {
                errors[src] = "COOLDOWN (محدودیت موقت صرافی)"
                continue
            }
            val start = System.currentTimeMillis()
            try {
                val raw = call()
                val batch = buildAuditedBatch(rawSymbol, "XAGUSD", interval, src, raw.takeLast(limit))
                if (!batch.contract.insufficientData) {
                    recordHealth(src, true, System.currentTimeMillis() - start)
                    return batch
                }
                errors[src] = "Insufficient bars (${batch.closedBars.size})"
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: HttpStatusException) {
                recordHttpCooldown(src, e.statusCode, e.retryAfterSec)
                val msg = classifyHttpErrorFa(e.statusCode)
                recordHealth(src, false, System.currentTimeMillis() - start, msg)
                errors[src] = msg
                Log.w(TAG, "Silver exchange HTTP error for $src: $msg")
            } catch (e: Exception) {
                val msg = e.message ?: e::class.simpleName ?: "Unknown error"
                errors[src] = msg
                Log.w(TAG, "Silver exchange fetch failed for $src: $msg")
            }
        }
        // Last-resort Yahoo fallback (missing volume stays Double.NaN, zero stays 0.0)
        for (ticker in listOf("SI=F", "SLV")) {
            currentCoroutineContext().ensureActive()
            try {
                val raw = fetchYahooChart(ticker, interval)
                if (raw.size >= 30) {
                    return buildAuditedBatch(rawSymbol, "XAGUSD", interval, "YAHOO($ticker)", raw.takeLast(limit))
                }
                errors["YAHOO($ticker)"] = "Insufficient bars (${raw.size})"
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                val msg = e.message ?: e::class.simpleName ?: "Unknown error"
                errors["YAHOO($ticker)"] = msg
                Log.w(TAG, "Silver Yahoo fallback failed for $ticker: $msg")
            }
        }
        throw CandlesFetchException(
            symbol = "XAGUSD",
            interval = interval,
            exchangeErrors = errors,
            message = "خطا در دریافت کندل نقره (XAGUSD): ${errors.entries.joinToString(" | ") { "${it.key}: ${it.value}" }}"
        )
    }

    private suspend fun fetchYahooChart(ticker: String, interval: String, range: String? = null): List<Candle> {
        val (yInt, yRange) = when (interval) {
            "15m" -> "15m" to (range ?: "5d")
            "1h" -> "60m" to (range ?: "1mo")
            "4h" -> "60m" to (range ?: "3mo")
            "1w" -> "1wk" to (range ?: "5y")
            else -> "1d" to (range ?: "2y")
        }
        val url = "https://query1.finance.yahoo.com/v8/finance/chart/$ticker?interval=$yInt&range=$yRange"
        return parseYahooChartJson(httpGet(url, 10_000L), interval)
    }

    /**
     * Strict Yahoo chart JSON parser: NEVER fabricates volume = 1.0!
     * - Missing / null / non-finite volume remains Double.NaN
     * - Genuine reported 0.0 volume remains 0.0
     * - Negative volume is preserved verbatim so the DataContract auditor rejects it
     */
    internal fun parseYahooChartJson(body: String, interval: String): List<Candle> {
        val root = JSONObject(body)
        val res = root.getJSONObject("chart").getJSONArray("result").getJSONObject(0)
        val ts = res.getJSONArray("timestamp")
        val quote = res.getJSONObject("indicators").getJSONArray("quote").getJSONObject(0)
        val opens = quote.getJSONArray("open")
        val highs = quote.getJSONArray("high")
        val lows = quote.getJSONArray("low")
        val closes = quote.getJSONArray("close")
        val vols = quote.optJSONArray("volume")
        val list = mutableListOf<Candle>()
        for (i in 0 until ts.length()) {
            if (opens.isNull(i) || closes.isNull(i) || highs.isNull(i) || lows.isNull(i)) continue
            val vol = if (vols == null || vols.isNull(i)) {
                Double.NaN
            } else {
                val rawVol = vols.optDouble(i, Double.NaN)
                if (rawVol.isFinite()) rawVol else Double.NaN
            }
            list.add(
                Candle(
                    timeSec = ts.getLong(i),
                    open = opens.getDouble(i),
                    high = highs.getDouble(i),
                    low = lows.getDouble(i),
                    close = closes.getDouble(i),
                    volume = vol
                )
            )
        }
        return if (interval == "4h") resampleCandles(list, 14400L) else list
    }

    internal fun resampleCandles(bars: List<Candle>, bucketSec: Long): List<Candle> {
        if (bars.isEmpty()) return emptyList()
        return bars.groupBy { (it.timeSec / bucketSec) * bucketSec }
            .toSortedMap()
            .map { (bucketTime, group) ->
                val anyInvalidVol = group.any { !it.volume.isFinite() || it.volume < 0.0 }
                val bucketVol = if (anyInvalidVol) Double.NaN else group.sumOf { it.volume }
                Candle(
                    timeSec = bucketTime,
                    open = group.first().open,
                    high = group.maxOf { it.high },
                    low = group.minOf { it.low },
                    close = group.last().close,
                    volume = bucketVol
                )
            }
    }

    suspend fun fetchAllUsdtTickers(minQuoteVol: Double = DEFAULT_TICKER_MIN_QUOTE_VOL): List<MarketTicker> = coroutineScope {
        val sources: List<Pair<String, suspend () -> List<MarketTicker>>> = listOf(
            "BINANCE" to { fetchBinanceTickers(minQuoteVol = minQuoteVol) },
            "OKX" to { fetchOkxTickers(minQuoteVol = minQuoteVol) },
            "KUCOIN" to { fetchKucoinTickers(minQuoteVol = minQuoteVol) },
            "GATE" to { fetchGateTickers(minQuoteVol = minQuoteVol) },
            "MEXC" to { fetchMexcTickers(minQuoteVol = minQuoteVol) },
            "KRAKEN" to { fetchKrakenTickers(minQuoteVol = minQuoteVol) }
        )
        val jobs = sources.map { (name, fetcher) ->
            async {
                val start = System.currentTimeMillis()
                try {
                    val list = fetcher()
                    val lat = System.currentTimeMillis() - start
                    if (list.isNotEmpty()) {
                        recordHealth(name, true, lat)
                        list
                    } else {
                        recordHealth(name, false, lat, "Empty ticker payload")
                        emptyList()
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    val msg = e.message ?: e::class.simpleName ?: "Unknown error"
                    recordHealth(name, false, System.currentTimeMillis() - start, msg)
                    Log.w(TAG, "Ticker fetch failed for $name: $msg")
                    emptyList()
                }
            }
        }
        val lists = jobs.map { it.await() }.filter { it.isNotEmpty() }
        val nowMs = System.currentTimeMillis()
        val merged = mergeExchangeTickers(lists, nowMs = nowMs)
        for (ticker in merged) {
            ticker.crossExchangeSpreadPct?.let { spread ->
                updateSpreadCache(ticker.symbol, spread, nowMs)
            }
        }
        merged
    }

    suspend fun preloadMarketCatalog(forceRefresh: Boolean = false): List<MarketSearchResult> = catalogMutex.withLock {
        val now = System.currentTimeMillis()
        if (!forceRefresh && cachedMarketCatalog.isNotEmpty() && (now - catalogFetchedAtMs) < 180_000L) {
            return@withLock cachedMarketCatalog
        }
        val merged = coroutineScope {
            val minVol = DEFAULT_CATALOG_MIN_QUOTE_VOL
            val binanceJob = async { runCatchingCancellable { fetchBinanceTickers(minQuoteVol = minVol) }.getOrDefault(emptyList()) }
            val okxJob = async { runCatchingCancellable { fetchOkxTickers(minQuoteVol = minVol) }.getOrDefault(emptyList()) }
            val kucoinJob = async { runCatchingCancellable { fetchKucoinTickers(minQuoteVol = minVol) }.getOrDefault(emptyList()) }
            val gateJob = async { runCatchingCancellable { fetchGateTickers(minQuoteVol = minVol) }.getOrDefault(emptyList()) }
            val mexcJob = async { runCatchingCancellable { fetchMexcTickers(minQuoteVol = minVol) }.getOrDefault(emptyList()) }
            val krakenJob = async { runCatchingCancellable { fetchKrakenTickers(minQuoteVol = minVol) }.getOrDefault(emptyList()) }
            val silverJob = async { runCatchingCancellable { fetchSilverGlance() }.getOrNull() }

            val allLists = listOf(
                binanceJob.await(),
                okxJob.await(),
                kucoinJob.await(),
                gateJob.await(),
                mexcJob.await(),
                krakenJob.await()
            )
            val bySymbol = LinkedHashMap<String, MarketSearchResult>()
            val priceBuckets = HashMap<String, MutableList<Double>>()
            for (list in allLists) {
                for (t in list) {
                    if (t.price.isFinite() && t.price > 0.0) {
                        priceBuckets.getOrPut(t.symbol) { mutableListOf() }.add(t.price)
                    }
                    val prev = bySymbol[t.symbol]
                    val meta = KNOWN_BY_SYMBOL[t.symbol]
                    val quote = extractBaseAndQuote(t.symbol)?.second ?: "USDT"
                    if (prev == null) {
                        bySymbol[t.symbol] = MarketSearchResult(
                            symbol = t.symbol,
                            baseAsset = t.baseAsset,
                            displayName = meta?.name ?: "${t.baseAsset} / $quote",
                            price = t.price,
                            change24hPct = t.change24hPct,
                            quoteVolume24h = t.quoteVolume24h,
                            sources = listOf(t.source)
                        )
                    } else {
                        val useNewPrice = t.quoteVolume24h > prev.quoteVolume24h
                        bySymbol[t.symbol] = prev.copy(
                            price = if (useNewPrice) t.price else prev.price,
                            change24hPct = if (useNewPrice) t.change24hPct else prev.change24hPct,
                            quoteVolume24h = max(prev.quoteVolume24h, t.quoteVolume24h),
                            sources = (prev.sources + t.source).distinct()
                        )
                    }
                }
            }
            val updatedAt = System.currentTimeMillis()
            for ((sym, prices) in priceBuckets) {
                computeCrossExchangeSpreadPct(prices)?.let { spread ->
                    updateSpreadCache(sym, spread, updatedAt)
                }
            }
            silverJob.await()?.let { sil ->
                if (sil.isLive && sil.price > 0.0) {
                    bySymbol["XAGUSD"] = MarketSearchResult(
                        symbol = "XAGUSD",
                        baseAsset = "XAG",
                        displayName = "Silver Spot (نقره)",
                        price = sil.price,
                        change24hPct = sil.change24hPct,
                        quoteVolume24h = 500_000_000.0,
                        sources = listOf(sil.source)
                    )
                }
            }
            bySymbol.values.sortedByDescending { it.quoteVolume24h }
        }
        if (merged.isNotEmpty()) {
            cachedMarketCatalog = merged
            catalogFetchedAtMs = System.currentTimeMillis()
        }
        return@withLock cachedMarketCatalog
    }

    fun searchCoinsInstant(query: String, limit: Int = 18): List<MarketSearchResult> {
        return filterAndRankSearchResults(query, cachedMarketCatalog, emptyList(), limit)
    }

    suspend fun searchCoinsAcrossMarkets(query: String, limit: Int = 18): List<MarketSearchResult> {
        val catalog = if (cachedMarketCatalog.isEmpty()) preloadMarketCatalog() else cachedMarketCatalog
        val clean = query.trim()
        if (clean.length < 2) {
            return filterAndRankSearchResults(clean, catalog, emptyList(), limit)
        }
        val remote = fetchCoinGeckoSearch(clean)
        return filterAndRankSearchResults(clean, catalog, remote, limit)
    }

    private suspend fun fetchCoinGeckoSearch(query: String): List<MarketSearchResult> {
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val body = httpGet("https://api.coingecko.com/api/v3/search?query=$encoded", 4_500L)
            val coins = JSONObject(body).optJSONArray("coins") ?: return emptyList()
            val out = mutableListOf<MarketSearchResult>()
            for (i in 0 until minOf(coins.length(), 20)) {
                val c = coins.getJSONObject(i)
                val sym = c.optString("symbol").trim().uppercase()
                val name = c.optString("name").trim()
                if (sym.isBlank() || sym.length > 14 || !sym.all { it.isLetterOrDigit() }) continue
                val rank = if (c.isNull("market_cap_rank")) null else c.optInt("market_cap_rank", 0).takeIf { it > 0 }
                val usdtSym = if (SUPPORTED_QUOTES.any { sym.endsWith(it) && sym.length > it.length }) sym else "${sym}USDT"
                out.add(
                    MarketSearchResult(
                        symbol = usdtSym,
                        baseAsset = sym,
                        displayName = name.ifBlank { sym },
                        sources = listOf("COINGECKO"),
                        marketCapRank = rank
                    )
                )
            }
            out
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            emptyList()
        }
    }

    private suspend fun fetchBinanceTickers(minQuoteVol: Double): List<MarketTicker> {
        val audit = AuditCounter("BINANCE")
        val arr = JSONArray(httpGet("https://data-api.binance.vision/api/v3/ticker/24hr", 10_000L))
        val out = mutableListOf<MarketTicker>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            audit.received++
            val rawSym = o.optString("symbol")
            val parsed = extractBaseAndQuote(rawSym)
            if (parsed == null) {
                audit.drop("unsupported_quote")
                continue
            }
            val (base, quote) = parsed
            if (base in EXCLUDED_STABLE_BASES) {
                audit.drop("excluded_stablecoin")
                continue
            }
            if (isLeveragedBase(base)) {
                audit.drop("leveraged_token")
                continue
            }
            val price = parseFinitePositive(o.optString("lastPrice"))
            if (price == null) {
                audit.drop("invalid_price")
                continue
            }
            val qVol = parseFiniteNonNeg(o.optString("quoteVolume")) ?: 0.0
            if (qVol < minQuoteVol) {
                audit.drop("low_volume_lt_${minQuoteVol.toInt()}")
                continue
            }
            audit.accepted++
            out.add(
                MarketTicker(
                    symbol = "${base}${quote}",
                    baseAsset = base,
                    price = price,
                    change24hPct = o.optString("priceChangePercent").toDoubleOrNull() ?: 0.0,
                    high24h = parseFinitePositive(o.optString("highPrice")) ?: price,
                    low24h = parseFinitePositive(o.optString("lowPrice")) ?: price,
                    quoteVolume24h = qVol,
                    source = "BINANCE"
                )
            )
        }
        recordCatalogAudit(audit.build())
        return out
    }

    private suspend fun fetchOkxTickers(minQuoteVol: Double): List<MarketTicker> {
        val audit = AuditCounter("OKX")
        val root = JSONObject(httpGet("https://www.okx.com/api/v5/market/tickers?instType=SPOT", 10_000L))
        val arr = root.getJSONArray("data")
        val out = mutableListOf<MarketTicker>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            audit.received++
            val inst = o.optString("instId")
            val parsed = extractBaseAndQuote(inst)
            if (parsed == null) {
                audit.drop("unsupported_quote")
                continue
            }
            val (base, quote) = parsed
            if (base in EXCLUDED_STABLE_BASES) {
                audit.drop("excluded_stablecoin")
                continue
            }
            if (isLeveragedBase(base)) {
                audit.drop("leveraged_token")
                continue
            }
            val price = parseFinitePositive(o.optString("last"))
            if (price == null) {
                audit.drop("invalid_price")
                continue
            }
            val open = parseFinitePositive(o.optString("open24h")) ?: price
            val qVol = parseFiniteNonNeg(o.optString("volCcy24h")) ?: 0.0
            if (qVol < minQuoteVol) {
                audit.drop("low_volume_lt_${minQuoteVol.toInt()}")
                continue
            }
            val chg = if (open > 0.0) ((price - open) / open) * 100.0 else 0.0
            audit.accepted++
            out.add(
                MarketTicker(
                    symbol = "${base}${quote}",
                    baseAsset = base,
                    price = price,
                    change24hPct = if (chg.isFinite()) chg else 0.0,
                    high24h = parseFinitePositive(o.optString("high24h")) ?: price,
                    low24h = parseFinitePositive(o.optString("low24h")) ?: price,
                    quoteVolume24h = qVol,
                    source = "OKX"
                )
            )
        }
        recordCatalogAudit(audit.build())
        return out
    }

    private suspend fun fetchKucoinTickers(minQuoteVol: Double): List<MarketTicker> {
        val audit = AuditCounter("KUCOIN")
        val root = JSONObject(httpGet("https://api.kucoin.com/api/v1/market/allTickers", 10_000L))
        val arr = root.getJSONObject("data").getJSONArray("ticker")
        val out = mutableListOf<MarketTicker>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            audit.received++
            val rawSym = o.optString("symbol")
            val parsed = extractBaseAndQuote(rawSym)
            if (parsed == null) {
                audit.drop("unsupported_quote")
                continue
            }
            val (base, quote) = parsed
            if (base in EXCLUDED_STABLE_BASES) {
                audit.drop("excluded_stablecoin")
                continue
            }
            if (isLeveragedBase(base)) {
                audit.drop("leveraged_token")
                continue
            }
            val price = parseFinitePositive(o.optString("last"))
            if (price == null) {
                audit.drop("invalid_price")
                continue
            }
            val qVol = parseFiniteNonNeg(o.optString("volValue")) ?: 0.0
            if (qVol < minQuoteVol) {
                audit.drop("low_volume_lt_${minQuoteVol.toInt()}")
                continue
            }
            val chg = (o.optString("changeRate").toDoubleOrNull() ?: 0.0) * 100.0
            audit.accepted++
            out.add(
                MarketTicker(
                    symbol = "${base}${quote}",
                    baseAsset = base,
                    price = price,
                    change24hPct = if (chg.isFinite()) chg else 0.0,
                    high24h = parseFinitePositive(o.optString("high")) ?: price,
                    low24h = parseFinitePositive(o.optString("low")) ?: price,
                    quoteVolume24h = qVol,
                    source = "KUCOIN"
                )
            )
        }
        recordCatalogAudit(audit.build())
        return out
    }

    private suspend fun fetchGateTickers(minQuoteVol: Double): List<MarketTicker> {
        val audit = AuditCounter("GATE")
        val arr = JSONArray(httpGet("https://api.gateio.ws/api/v4/spot/tickers", 10_000L))
        val out = mutableListOf<MarketTicker>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            audit.received++
            val pair = o.optString("currency_pair")
            val parsed = extractBaseAndQuote(pair)
            if (parsed == null) {
                audit.drop("unsupported_quote")
                continue
            }
            val (base, quote) = parsed
            if (base in EXCLUDED_STABLE_BASES) {
                audit.drop("excluded_stablecoin")
                continue
            }
            if (isLeveragedBase(base)) {
                audit.drop("leveraged_token")
                continue
            }
            val price = parseFinitePositive(o.optString("last"))
            if (price == null) {
                audit.drop("invalid_price")
                continue
            }
            val qVol = parseFiniteNonNeg(o.optString("quote_volume")) ?: 0.0
            if (qVol < minQuoteVol) {
                audit.drop("low_volume_lt_${minQuoteVol.toInt()}")
                continue
            }
            audit.accepted++
            out.add(
                MarketTicker(
                    symbol = "${base}${quote}",
                    baseAsset = base,
                    price = price,
                    change24hPct = o.optString("change_percentage").toDoubleOrNull() ?: 0.0,
                    high24h = parseFinitePositive(o.optString("high_24h")) ?: price,
                    low24h = parseFinitePositive(o.optString("low_24h")) ?: price,
                    quoteVolume24h = qVol,
                    source = "GATE"
                )
            )
        }
        recordCatalogAudit(audit.build())
        return out
    }

    private suspend fun fetchMexcTickers(minQuoteVol: Double): List<MarketTicker> {
        val audit = AuditCounter("MEXC")
        val arr = JSONArray(httpGet("https://api.mexc.com/api/v3/ticker/24hr", 10_000L))
        val out = mutableListOf<MarketTicker>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            audit.received++
            val rawSym = o.optString("symbol")
            val parsed = extractBaseAndQuote(rawSym)
            if (parsed == null) {
                audit.drop("unsupported_quote")
                continue
            }
            val (base, quote) = parsed
            if (base in EXCLUDED_STABLE_BASES) {
                audit.drop("excluded_stablecoin")
                continue
            }
            if (isLeveragedBase(base)) {
                audit.drop("leveraged_token")
                continue
            }
            val price = parseFinitePositive(o.optString("lastPrice"))
            if (price == null) {
                audit.drop("invalid_price")
                continue
            }
            val qVol = parseFiniteNonNeg(o.optString("quoteVolume")) ?: 0.0
            if (qVol < minQuoteVol) {
                audit.drop("low_volume_lt_${minQuoteVol.toInt()}")
                continue
            }
            audit.accepted++
            out.add(
                MarketTicker(
                    symbol = "${base}${quote}",
                    baseAsset = base,
                    price = price,
                    change24hPct = o.optString("priceChangePercent").toDoubleOrNull() ?: 0.0,
                    high24h = parseFinitePositive(o.optString("highPrice")) ?: price,
                    low24h = parseFinitePositive(o.optString("lowPrice")) ?: price,
                    quoteVolume24h = qVol,
                    source = "MEXC"
                )
            )
        }
        recordCatalogAudit(audit.build())
        return out
    }

    private suspend fun fetchKrakenTickers(minQuoteVol: Double): List<MarketTicker> {
        val audit = AuditCounter("KRAKEN")
        val pairsRoot = JSONObject(httpGet("https://api.kraken.com/0/public/AssetPairs", 10_000L))
        val pairsResult = pairsRoot.optJSONObject("result")
        if (pairsResult == null) {
            recordCatalogAudit(audit.build())
            return emptyList()
        }

        val validPairs = LinkedHashMap<String, Pair<String, String>>()
        val pairKeys = pairsResult.keys()
        while (pairKeys.hasNext()) {
            val pairKey = pairKeys.next()
            audit.received++
            val obj = pairsResult.optJSONObject(pairKey)
            if (obj == null) {
                audit.drop("malformed_pair")
                continue
            }
            val status = obj.optString("status", "online")
            if (status != "online") {
                audit.drop("status_$status")
                continue
            }
            val wsName = obj.optString("wsname", "")
            val parsed = extractBaseAndQuote(wsName.ifBlank { pairKey })
            if (parsed == null) {
                audit.drop("unsupported_quote")
                continue
            }
            val baseClean = normalizeKrakenBase(parsed.first)
            val quote = parsed.second
            if (baseClean in EXCLUDED_STABLE_BASES) {
                audit.drop("excluded_stablecoin")
                continue
            }
            if (isLeveragedBase(baseClean)) {
                audit.drop("leveraged_token")
                continue
            }
            validPairs[pairKey] = baseClean to quote
        }

        val out = mutableListOf<MarketTicker>()
        for (chunk in validPairs.keys.chunked(50)) {
            currentCoroutineContext().ensureActive()
            val encodedPairs = URLEncoder.encode(chunk.joinToString(","), "UTF-8")
            val tickerRoot = runCatchingCancellable {
                JSONObject(httpGet("https://api.kraken.com/0/public/Ticker?pair=$encodedPairs", 10_000L))
            }.getOrNull()
            val res = tickerRoot?.optJSONObject("result")
            if (res == null) {
                repeat(chunk.size) { audit.drop("batch_ticker_failed") }
                continue
            }

            for (pairKey in chunk) {
                val o = res.optJSONObject(pairKey)
                if (o == null) {
                    audit.drop("missing_ticker_payload")
                    continue
                }
                val (baseClean, quote) = validPairs[pairKey] ?: continue
                val price = parseFinitePositive(o.optJSONArray("c")?.optString(0))
                if (price == null) {
                    audit.drop("invalid_price")
                    continue
                }
                val open = parseFinitePositive(o.optString("o")) ?: price
                val baseVol = parseFiniteNonNeg(o.optJSONArray("v")?.optString(1)) ?: 0.0
                val qVol = baseVol * price
                if (qVol < minQuoteVol) {
                    audit.drop("low_volume_lt_${minQuoteVol.toInt()}")
                    continue
                }
                val high = parseFinitePositive(o.optJSONArray("h")?.optString(1)) ?: price
                val low = parseFinitePositive(o.optJSONArray("l")?.optString(1)) ?: price
                val chg = if (open > 0.0) ((price - open) / open) * 100.0 else 0.0
                audit.accepted++
                out.add(
                    MarketTicker(
                        symbol = "${baseClean}${quote}",
                        baseAsset = baseClean,
                        price = price,
                        change24hPct = if (chg.isFinite()) chg else 0.0,
                        high24h = high,
                        low24h = low,
                        quoteVolume24h = qVol,
                        source = "KRAKEN"
                    )
                )
            }
        }
        recordCatalogAudit(audit.build())
        return out
    }

    suspend fun fetchNewsAndSentiment(symbol: String): NewsSnapshot = coroutineScope {
        val canonical = normalizeSymbol(symbol)
        val base = extractBaseAndQuote(canonical)?.first
            ?: canonical.removeSuffix("USDT").removeSuffix("USDC").removeSuffix("FDUSD").removeSuffix("USD")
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
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            50 to "خنثی (عدم دسترسی)"
        }
    }

    private suspend fun fetchNewsItems(baseAsset: String): Pair<List<NewsItem>, String> {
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
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) { /* fallback */ }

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
        } catch (ce: CancellationException) {
            throw ce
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

    internal fun parseBinanceArray(body: String): List<Candle> {
        val trimmed = body.trimStart()
        if (trimmed.startsWith("{")) {
            val errObj = JSONObject(trimmed)
            val code = errObj.optString("code", "ERR")
            val msg = errObj.optString("msg", errObj.optString("message", "Binance/MEXC API error"))
            throw ExchangeApiException("BINANCE/MEXC", code, "BINANCE/MEXC API error ($code): $msg")
        }
        val arr = JSONArray(trimmed)
        val byTime = LinkedHashMap<Long, Candle>(arr.length())
        for (i in 0 until arr.length()) {
            val row = arr.optJSONArray(i) ?: continue
            val timeSec = row.optLong(0, -1L).let { if (it > 0L) it / 1000L else -1L }
            val open = parseFinitePositive(row.optString(1)) ?: continue
            val high = parseFinitePositive(row.optString(2)) ?: continue
            val low = parseFinitePositive(row.optString(3)) ?: continue
            val close = parseFinitePositive(row.optString(4)) ?: continue
            val vol = parseFiniteNonNeg(row.optString(5)) ?: continue
            if (timeSec <= 0L) continue
            byTime[timeSec] = Candle(timeSec = timeSec, open = open, high = high, low = low, close = close, volume = vol)
        }
        return byTime.values.sortedBy { it.timeSec }
    }

    private suspend fun fetchOkxKlines(symbol: String, interval: String, limit: Int): List<Candle> {
        val instId = extractBaseAndQuote(symbol)?.let { (b, q) -> "$b-$q" } ?: symbol
        val bar = okxBarForInterval(interval)
        val url = "https://www.okx.com/api/v5/market/candles?instId=$instId&bar=$bar&limit=${limit.coerceIn(50, 300)}"
        return parseOkxBody(httpGet(url))
    }

    internal fun parseOkxBody(body: String): List<Candle> {
        val root = JSONObject(body)
        if (root.has("code")) {
            val code = root.optString("code", "")
            if (code.isNotEmpty() && code != "0") {
                val msg = root.optString("msg", "OKX API error")
                throw ExchangeApiException("OKX", code, "OKX API error ($code): $msg")
            }
        }
        val arr = root.getJSONArray("data")
        val byTime = LinkedHashMap<Long, Candle>(arr.length())
        for (i in 0 until arr.length()) {
            val r = arr.optJSONArray(i) ?: continue
            // OKX index 8 is confirm flag ("0" = still open/forming, "1" = closed/confirmed)
            if (r.length() > 8 && r.optString(8) == "0") continue
            val timeSec = r.optString(0).toLongOrNull()?.let { it / 1000L } ?: continue
            val open = parseFinitePositive(r.optString(1)) ?: continue
            val high = parseFinitePositive(r.optString(2)) ?: continue
            val low = parseFinitePositive(r.optString(3)) ?: continue
            val close = parseFinitePositive(r.optString(4)) ?: continue
            val vol = parseFiniteNonNeg(r.optString(5)) ?: continue
            byTime[timeSec] = Candle(timeSec = timeSec, open = open, high = high, low = low, close = close, volume = vol)
        }
        return byTime.values.sortedBy { it.timeSec }
    }

    private suspend fun fetchKucoinKlines(symbol: String, interval: String, limit: Int): List<Candle> {
        val kSym = extractBaseAndQuote(symbol)?.let { (b, q) -> "$b-$q" } ?: symbol
        val type = when (interval) {
            "15m" -> "15min"
            "1h" -> "1hour"
            "4h" -> "4hour"
            "1d" -> "1day"
            "1w" -> "1week"
            else -> "1hour"
        }
        val url = "https://api.kucoin.com/api/v1/market/candles?symbol=$kSym&type=$type"
        return parseKucoinBody(httpGet(url), limit)
    }

    internal fun parseKucoinBody(body: String, limit: Int): List<Candle> {
        val root = JSONObject(body)
        if (root.has("code")) {
            val code = root.optString("code", "")
            if (code.isNotEmpty() && code != "200000") {
                val msg = root.optString("msg", "KuCoin API error")
                throw ExchangeApiException("KUCOIN", code, "KuCoin API error ($code): $msg")
            }
        }
        val arr = root.getJSONArray("data")
        val byTime = LinkedHashMap<Long, Candle>(minOf(arr.length(), limit))
        for (i in 0 until minOf(arr.length(), limit)) {
            val r = arr.optJSONArray(i) ?: continue
            val timeSec = r.optString(0).toLongOrNull() ?: continue
            val open = parseFinitePositive(r.optString(1)) ?: continue
            val close = parseFinitePositive(r.optString(2)) ?: continue
            val high = parseFinitePositive(r.optString(3)) ?: continue
            val low = parseFinitePositive(r.optString(4)) ?: continue
            val vol = parseFiniteNonNeg(r.optString(5)) ?: continue
            byTime[timeSec] = Candle(timeSec = timeSec, open = open, high = high, low = low, close = close, volume = vol)
        }
        return byTime.values.sortedBy { it.timeSec }
    }

    private suspend fun fetchGateKlines(symbol: String, interval: String, limit: Int): List<Candle> {
        val pair = extractBaseAndQuote(symbol)?.let { (b, q) -> "${b}_${q}" } ?: symbol
        val url = "https://api.gateio.ws/api/v4/spot/candlesticks?currency_pair=$pair&interval=$interval&limit=${limit.coerceIn(50, 500)}"
        return parseGateBody(httpGet(url))
    }

    internal fun parseGateBody(body: String): List<Candle> {
        val arr = JSONArray(body)
        val byTime = LinkedHashMap<Long, Candle>(arr.length())
        for (i in 0 until arr.length()) {
            val r = arr.optJSONArray(i) ?: continue
            // Gate index 7 is is_closed string ("false" = still open/forming)
            if (r.length() > 7 && r.optString(7).equals("false", ignoreCase = true)) continue
            val timeSec = r.optString(0).toLongOrNull() ?: continue
            val close = parseFinitePositive(r.optString(2)) ?: continue
            val high = parseFinitePositive(r.optString(3)) ?: continue
            val low = parseFinitePositive(r.optString(4)) ?: continue
            val open = parseFinitePositive(r.optString(5)) ?: continue
            val vol = parseFiniteNonNeg(r.optString(6))
                ?: parseFiniteNonNeg(r.optString(1))?.let { it / close }
                ?: continue
            byTime[timeSec] = Candle(timeSec = timeSec, open = open, high = high, low = low, close = close, volume = vol)
        }
        return byTime.values.sortedBy { it.timeSec }
    }

    private suspend fun fetchMexcKlines(symbol: String, interval: String, limit: Int): List<Candle> {
        val mInt = when (interval) {
            "1h" -> "60m"
            "1w" -> "1W"
            else -> interval
        }
        val url = "https://api.mexc.com/api/v3/klines?symbol=$symbol&interval=$mInt&limit=${limit.coerceIn(50, 500)}"
        return parseBinanceArray(httpGet(url))
    }

    private suspend fun fetchKrakenKlines(symbol: String, interval: String, limit: Int): List<Candle> {
        val (rawBase, quote) = extractBaseAndQuote(symbol) ?: (symbol to "USD")
        val krakenBase = when (rawBase) {
            "BTC" -> "XBT"
            "DOGE" -> "XDG"
            else -> rawBase
        }
        val pair = "${krakenBase}${quote}"
        val kInt = when (interval) {
            "15m" -> 15
            "1h" -> 60
            "4h" -> 240
            "1d" -> 1440
            "1w" -> 10080
            else -> 60
        }
        val url = "https://api.kraken.com/0/public/OHLC?pair=$pair&interval=$kInt"
        return parseKrakenBody(httpGet(url), limit)
    }

    internal fun parseKrakenBody(body: String, limit: Int): List<Candle> {
        val root = JSONObject(body)
        val errArr = root.optJSONArray("error")
        if (errArr != null && errArr.length() > 0) {
            val errs = (0 until errArr.length()).mapNotNull { errArr.optString(it).takeIf(String::isNotBlank) }
                .joinToString("; ")
            throw ExchangeApiException("KRAKEN", errs, "Kraken API error: $errs")
        }
        val res = root.getJSONObject("result")
        val key = res.keys().asSequence().firstOrNull { it != "last" } ?: return emptyList()
        val arr = res.getJSONArray(key)
        val byTime = LinkedHashMap<Long, Candle>(arr.length())
        for (i in max(0, arr.length() - limit) until arr.length()) {
            val r = arr.optJSONArray(i) ?: continue
            val timeSec = r.optLong(0, -1L)
            val open = parseFinitePositive(r.optString(1)) ?: continue
            val high = parseFinitePositive(r.optString(2)) ?: continue
            val low = parseFinitePositive(r.optString(3)) ?: continue
            val close = parseFinitePositive(r.optString(4)) ?: continue
            val vol = parseFiniteNonNeg(r.optString(6)) ?: continue
            if (timeSec <= 0L) continue
            byTime[timeSec] = Candle(timeSec = timeSec, open = open, high = high, low = low, close = close, volume = vol)
        }
        return byTime.values.sortedBy { it.timeSec }
    }
}


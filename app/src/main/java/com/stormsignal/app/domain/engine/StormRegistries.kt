package com.stormsignal.app.domain.engine

import com.stormsignal.app.domain.model.TimeframeRole

/**
 * Single source of truth for timeframes, pillar weights, and market exclusion lists.
 * Eliminates duplicated constants and circular references across Radar, TechnicalBrain, and MarketTrendEngine.
 */
object StormRegistries {

    val EXCLUDED_STABLE_OR_PEGGED: Set<String> = setOf(
        "USDC", "BUSD", "TUSD", "FDUSD", "USDP", "DAI", "EUR", "AEUR", "EURI",
        "USTC", "USDE", "USDS", "RLUSD", "XUSD", "USD1", "USDY", "PYUSD", "FRAX",
        "LUSD", "GUSD", "SUSD", "WBTC", "STETH", "WETH", "WBETH", "CBETH", "RETH",
        "PAXG", "XAUT", "BFUSD", "USDD", "USDJ", "GBP", "TRY", "BRL", "BIDR",
        "IDRT", "NGN", "PLN", "RON", "RUB", "UAH", "ARS", "ZAR", "COP", "MXN",
        "CZK", "JPY"
    )

    val MAJOR_COINS: Set<String> = setOf(
        "BTC", "ETH", "BNB", "SOL", "XRP", "ADA", "DOGE", "TRX", "AVAX", "LINK",
        "TON", "DOT", "BCH", "LTC", "MATIC", "POL", "SHIB", "UNI", "ATOM", "NEAR",
        "ICP", "APT", "SUI", "ARB", "OP", "FIL", "HBAR", "ETC", "XLM", "INJ"
    )

    val PILLAR_ORDER: List<String> = listOf("روند", "ساختار", "SMC", "مومنتوم", "حجم")

    val PILLAR_WEIGHTS: Map<String, Double> = linkedMapOf(
        "روند" to 0.28,
        "ساختار" to 0.24,
        "SMC" to 0.16,
        "مومنتوم" to 0.18,
        "حجم" to 0.14
    )

    data class TimeframeSpec(
        val code: String,
        val seconds: Long,
        val role: TimeframeRole,
        val fetchLimit: Int,
        val expiryBars: Int,
        val minAnalysisBars: Int = 35
    )

    val TIMEFRAMES: Map<String, TimeframeSpec> = linkedMapOf(
        "15m" to TimeframeSpec("15m", 900L, TimeframeRole.ENTRY_TIMING, fetchLimit = 280, expiryBars = 8),
        "1h" to TimeframeSpec("1h", 3_600L, TimeframeRole.SHORT_TERM_CONFIRM, fetchLimit = 280, expiryBars = 6),
        "4h" to TimeframeSpec("4h", 14_400L, TimeframeRole.OPPORTUNITY_DISCOVERY, fetchLimit = 280, expiryBars = 4),
        "1d" to TimeframeSpec("1d", 86_400L, TimeframeRole.TREND_CONFIRMATION, fetchLimit = 280, expiryBars = 3),
        "1w" to TimeframeSpec("1w", 604_800L, TimeframeRole.MACRO_CONTEXT, fetchLimit = 260, expiryBars = 2)
    )

    val ORDERED_TIMEFRAME_CODES: List<String> = listOf("15m", "1h", "4h", "1d", "1w")

    fun specFor(interval: String): TimeframeSpec =
        TIMEFRAMES[interval] ?: TimeframeSpec(interval, 3_600L, TimeframeRole.SHORT_TERM_CONFIRM, 260, 6)

    val LEGITIMATE_SPOT_BASES: Set<String> = setOf(
        "JUP", "SYRUP", "SUP", "CUP", "PUP", "BUP", "UPP"
    )

    // Matches exchange leveraged/ETF spot tokens such as TON4L, ICP4S, BTC2L, ETH3S, SOL5L, XRP10S, 1INCH3L, BTC3X, etc.
    private val LEVERAGED_NUMERIC_REGEX = Regex("""^[A-Z0-9]*[A-Z](?:[2-9]|1[0-9]|20)[LSX]$""")
    private val LEVERAGED_WORD_SUFFIXES = listOf("UP", "DOWN", "BULL", "BEAR", "HALF", "HEDGE")
    private val KNOWN_QUOTE_SUFFIXES = listOf("USDT", "USDC", "FDUSD", "BUSD", "TUSD", "USD", "EUR", "BTC", "ETH")

    private fun normalizeToken(raw: String): String = raw
        .trim()
        .uppercase()
        .replace("/", "")
        .replace("-", "")
        .replace("_", "")
        .replace(" ", "")

    fun isLeveragedBase(rawBase: String): Boolean {
        val clean = normalizeToken(rawBase)
        if (clean.isEmpty()) return false
        if (clean in LEGITIMATE_SPOT_BASES) return false
        if (LEVERAGED_NUMERIC_REGEX.matches(clean)) return true
        return LEVERAGED_WORD_SUFFIXES.any { suffix ->
            clean.length > suffix.length && clean.endsWith(suffix)
        }
    }

    fun isLeveragedSymbol(rawSymbol: String): Boolean {
        val clean = normalizeToken(rawSymbol)
        if (clean.isEmpty()) return false
        val base = KNOWN_QUOTE_SUFFIXES
            .firstOrNull { q -> clean.endsWith(q) && clean.length > q.length }
            ?.let { q -> clean.removeSuffix(q) }
            ?: clean
        return isLeveragedBase(base)
    }

    fun isExcludedBase(baseAsset: String): Boolean {
        val up = normalizeToken(baseAsset)
        return up in EXCLUDED_STABLE_OR_PEGGED || isLeveragedBase(up)
    }
}

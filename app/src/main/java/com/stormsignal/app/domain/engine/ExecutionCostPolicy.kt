package com.stormsignal.app.domain.engine

import java.util.Locale

/**
 * Centralized round-trip execution cost policy (spot/perp fee + slippage).
 *
 * Defaults to a conservative 0.25% round-trip cost for every exchange, while allowing
 * explicit per-exchange overrides and liquidity-tier slippage adjustments for risk plans.
 */
class ExecutionCostPolicy(
    private val defaultCostPct: Double = DEFAULT_ROUND_TRIP_COST_PCT,
    private val exchangeOverridesPct: Map<String, Double> = emptyMap()
) {
    private val normalizedOverrides: Map<String, Double> = exchangeOverridesPct.entries
        .filter { it.value.isFinite() && it.value >= 0.0 }
        .associate { (k, v) -> normalizeExchangeKey(k) to v }

    fun costFor(exchange: String?): Double {
        if (exchange.isNullOrBlank()) return defaultCostPct
        val key = normalizeExchangeKey(exchange)
        return normalizedOverrides[key] ?: defaultCostPct
    }

    companion object {
        const val DEFAULT_ROUND_TRIP_COST_PCT: Double = 0.25

        @Volatile
        private var globalPolicy: ExecutionCostPolicy = ExecutionCostPolicy()

        fun default(): ExecutionCostPolicy = globalPolicy

        fun withOverrides(overridesPct: Map<String, Double>): ExecutionCostPolicy =
            ExecutionCostPolicy(defaultCostPct = DEFAULT_ROUND_TRIP_COST_PCT, exchangeOverridesPct = overridesPct)

        fun roundTripCostPctFor(exchange: String? = null): Double =
            globalPolicy.costFor(exchange)

        fun tierSlippageAddonPct(marketTier: String?): Double = when (marketTier?.trim()?.uppercase(Locale.US)) {
            "MAJOR" -> 0.00
            "MID" -> 0.05
            "SMALL" -> 0.14
            "MICRO" -> 0.28
            else -> 0.05
        }

        fun effectiveRoundTripCostPct(
            exchange: String? = null,
            marketTier: String? = null,
            isMaker: Boolean = false
        ): Double {
            val base = roundTripCostPctFor(exchange)
            val makerDiscount = if (isMaker) 0.04 else 0.0
            val addon = tierSlippageAddonPct(marketTier)
            return (base - makerDiscount + addon).coerceIn(0.08, 1.50)
        }

        private fun normalizeExchangeKey(raw: String): String =
            raw.trim().uppercase(Locale.US).substringBefore("(").substringBefore("_").substringBefore("-")
    }
}

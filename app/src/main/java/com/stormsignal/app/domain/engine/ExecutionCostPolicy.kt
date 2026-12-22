package com.stormsignal.app.domain.engine

/**
 * Centralized round-trip execution cost policy (spot/perp fee + slippage).
 *
 * Defaults to a conservative 0.25% round-trip cost for every exchange (replacing
 * legacy scattered 0.16% constants), while allowing explicit per-exchange overrides.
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

        private fun normalizeExchangeKey(raw: String): String =
            raw.trim().uppercase().substringBefore("(").substringBefore("_").substringBefore("-")
    }
}

package com.stormsignal.app.domain.alerts

import com.stormsignal.app.domain.model.GenesisApprovalStatus
import com.stormsignal.app.domain.model.OpportunityLifecycle
import com.stormsignal.app.domain.model.RadarCandidate
import com.stormsignal.app.domain.model.SignalDirection
import com.stormsignal.app.domain.model.SignalVerdict
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Pure Kotlin opportunity alert filter & anti-duplication policy.
 *
 * Rules:
 * - Only EARLY or CONFIRMED lifecycle stages.
 * - Consensus must NOT be WAIT.
 * - Zero active rejection codes.
 * - Deduplication per (symbol, direction, lifecycle) with 4-hour cooldown.
 * - Daily hard cap of 10 alerts per UTC calendar day.
 * - Neutral, factual notification copy (no hype or buy encouragement).
 */
object OpportunityAlertPolicy {
    const val DEDUP_COOLDOWN_MS: Long = 4L * 60L * 60L * 1000L // 4 hours
    const val MAX_ALERTS_PER_DAY: Int = 10
    const val MAX_TOP_RADAR_SYMBOLS: Int = 10

    data class OpportunityAlertInput(
        val symbol: String,
        val direction: SignalDirection,
        val lifecycle: OpportunityLifecycle,
        val confidence0To100: Double,
        val verdict: SignalVerdict,
        val rejectionCodes: List<String>,
        val reasonFa: String,
        val price: Double = 0.0,
        val interval: String = "4h"
    ) {
        val dedupKey: String
            get() = "${symbol.uppercase(Locale.US)}|${direction.name}|${lifecycle.name}"
    }

    data class AlertHistoryState(
        val lastSentMsByKey: Map<String, Long> = emptyMap(),
        val sentTodayCount: Int = 0,
        val dayKeyUtc: String = ""
    )

    data class AlertEvaluationResult(
        val shouldNotify: Boolean,
        val alertable: List<OpportunityAlertInput>,
        val updatedHistory: AlertHistoryState,
        val suppressedCount: Int,
        val suppressedReason: String = ""
    )

    fun utcDayKey(nowMs: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date(nowMs))
    }

    fun isEligible(item: OpportunityAlertInput): Boolean {
        val validStage = item.lifecycle == OpportunityLifecycle.EARLY ||
            item.lifecycle == OpportunityLifecycle.CONFIRMED
        val notWait = item.verdict != SignalVerdict.WAIT &&
            item.direction != SignalDirection.NEUTRAL
        val noRejections = item.rejectionCodes.none { it.isNotBlank() }
        return validStage && notWait && noRejections && item.symbol.isNotBlank()
    }

    fun selectCheckSymbols(
        topCandidates: List<RadarCandidate>,
        trackedSymbols: List<String>,
        maxTop: Int = MAX_TOP_RADAR_SYMBOLS
    ): List<String> {
        val seen = LinkedHashSet<String>()
        topCandidates
            .sortedByDescending { it.unifiedScore }
            .take(maxTop)
            .forEach { c ->
                val s = c.symbol.trim().uppercase(Locale.US)
                if (s.isNotEmpty()) seen.add(s)
            }
        trackedSymbols.forEach { raw ->
            val s = raw.trim().uppercase(Locale.US)
            if (s.isNotEmpty()) seen.add(s)
        }
        return seen.toList()
    }

    fun fromRadarCandidate(
        candidate: RadarCandidate,
        interval: String = "4h",
        consensusVerdict: SignalVerdict? = null,
        activeRejectionCodes: List<String> = emptyList()
    ): OpportunityAlertInput {
        val derivedVerdict = consensusVerdict ?: when {
            candidate.lifecycle == OpportunityLifecycle.EARLY ||
                candidate.lifecycle == OpportunityLifecycle.CONFIRMED -> when (candidate.direction) {
                SignalDirection.LONG -> SignalVerdict.BUY
                SignalDirection.SHORT -> SignalVerdict.SELL
                SignalDirection.NEUTRAL -> SignalVerdict.WAIT
            }
            else -> SignalVerdict.WAIT
        }
        val combinedRejections = buildList {
            activeRejectionCodes.filter { it.isNotBlank() }.forEach { add(it) }
            val audit = candidate.genesisAudit
            if (audit != null && audit.approvalStatus == GenesisApprovalStatus.REJECTED) {
                if (audit.reasonCodes.isNotEmpty()) addAll(audit.reasonCodes.filter { it.isNotBlank() })
                else add("GENESIS_REJECTED")
            }
        }.distinct()
        return OpportunityAlertInput(
            symbol = candidate.symbol,
            direction = candidate.direction,
            lifecycle = candidate.lifecycle,
            confidence0To100 = candidate.unifiedScore.coerceIn(0.0, 100.0),
            verdict = derivedVerdict,
            rejectionCodes = combinedRejections,
            reasonFa = candidate.reasonFa.ifBlank { "الگوی رادار شناسایی شد" },
            price = candidate.price,
            interval = interval
        )
    }

    fun evaluate(
        candidates: List<OpportunityAlertInput>,
        history: AlertHistoryState,
        alertsEnabled: Boolean,
        nowMs: Long,
        cooldownMs: Long = DEDUP_COOLDOWN_MS,
        maxPerDay: Int = MAX_ALERTS_PER_DAY
    ): AlertEvaluationResult {
        val currentDay = utcDayKey(nowMs)
        val normalizedHistory = if (history.dayKeyUtc == currentDay) {
            history
        } else {
            history.copy(sentTodayCount = 0, dayKeyUtc = currentDay)
        }

        if (!alertsEnabled) {
            return AlertEvaluationResult(
                shouldNotify = false,
                alertable = emptyList(),
                updatedHistory = normalizedHistory,
                suppressedCount = candidates.size,
                suppressedReason = "DISABLED"
            )
        }

        var remainingQuota = (maxPerDay - normalizedHistory.sentTodayCount).coerceAtLeast(0)
        if (remainingQuota == 0) {
            return AlertEvaluationResult(
                shouldNotify = false,
                alertable = emptyList(),
                updatedHistory = normalizedHistory,
                suppressedCount = candidates.size,
                suppressedReason = "DAILY_CAP_REACHED"
            )
        }

        val updatedMap = normalizedHistory.lastSentMsByKey
            .filterValues { nowMs - it < cooldownMs * 6L }
            .toMutableMap()
        val chosen = mutableListOf<OpportunityAlertInput>()
        val seenKeysInBatch = mutableSetOf<String>()
        var suppressed = 0

        for (item in candidates.sortedByDescending { it.confidence0To100 }) {
            if (!isEligible(item)) {
                suppressed++
                continue
            }
            val key = item.dedupKey
            if (!seenKeysInBatch.add(key)) {
                suppressed++
                continue
            }
            val lastSent = updatedMap[key]
            if (lastSent != null && (nowMs - lastSent) < cooldownMs) {
                suppressed++
                continue
            }
            if (remainingQuota <= 0) {
                suppressed++
                continue
            }
            chosen.add(item)
            updatedMap[key] = nowMs
            remainingQuota--
        }

        val nextHistory = normalizedHistory.copy(
            lastSentMsByKey = updatedMap,
            sentTodayCount = normalizedHistory.sentTodayCount + chosen.size,
            dayKeyUtc = currentDay
        )

        val reason = when {
            chosen.isNotEmpty() -> ""
            remainingQuota == 0 -> "DAILY_CAP_REACHED"
            candidates.isEmpty() -> "NO_CANDIDATES"
            else -> "FILTERED_OR_DEDUPED"
        }
        return AlertEvaluationResult(
            shouldNotify = chosen.isNotEmpty(),
            alertable = chosen,
            updatedHistory = nextHistory,
            suppressedCount = suppressed,
            suppressedReason = reason
        )
    }

    /**
     * Records ONLY alerts that were actually posted to the OS notification manager.
     * Prevents undelivered alerts (e.g., revoked permission or SecurityException) from
     * consuming the user's daily quota or cooldown window.
     */
    fun recordDelivered(
        previousHistory: AlertHistoryState,
        deliveredKeys: Set<String>,
        nowMs: Long,
        cooldownMs: Long = DEDUP_COOLDOWN_MS
    ): AlertHistoryState {
        val currentDay = utcDayKey(nowMs)
        val normalized = if (previousHistory.dayKeyUtc == currentDay) {
            previousHistory
        } else {
            previousHistory.copy(sentTodayCount = 0, dayKeyUtc = currentDay)
        }
        val pruned = normalized.lastSentMsByKey
            .filterValues { nowMs - it < cooldownMs * 6L }
            .toMutableMap()
        val uniqueDelivered = deliveredKeys.filter { it.isNotBlank() }.toSet()
        for (key in uniqueDelivered) {
            pruned[key] = nowMs
        }
        return normalized.copy(
            lastSentMsByKey = pruned,
            sentTodayCount = normalized.sentTodayCount + uniqueDelivered.size,
            dayKeyUtc = currentDay
        )
    }

    fun directionLabelFa(dir: SignalDirection): String = when (dir) {
        SignalDirection.LONG -> "صعودی"
        SignalDirection.SHORT -> "نزولی"
        SignalDirection.NEUTRAL -> "خنثی"
    }

    fun lifecycleShortFa(stage: OpportunityLifecycle): String = when (stage) {
        OpportunityLifecycle.EARLY -> "آغازین (EARLY)"
        OpportunityLifecycle.CONFIRMED -> "تاییدشده (CONFIRMED)"
        OpportunityLifecycle.LATE -> "دیرهنگام (LATE)"
        OpportunityLifecycle.FAILED -> "ناموفق (FAILED)"
        OpportunityLifecycle.INSUFFICIENT_EVIDENCE -> "شواهد ناکافی"
    }

    fun formatSingleTitle(item: OpportunityAlertInput): String =
        "${item.symbol} · ${directionLabelFa(item.direction)} · ${lifecycleShortFa(item.lifecycle)}"

    fun formatSingleBody(item: OpportunityAlertInput): String {
        val conf = item.confidence0To100.toInt()
        val cleanReason = item.reasonFa.trim().take(120)
        return "اطمینان $conf% — $cleanReason"
    }

    fun formatGroupSummary(items: List<OpportunityAlertInput>): Pair<String, String> {
        val symbols = items.take(3).joinToString("، ") { it.symbol }
        val extra = if (items.size > 3) " و ${items.size - 3} مورد دیگر" else ""
        return "شناسایی ${items.size} فرصت جدید رادار" to "$symbols$extra (فقط اطلاع‌رسانی تحلیلی)"
    }
}

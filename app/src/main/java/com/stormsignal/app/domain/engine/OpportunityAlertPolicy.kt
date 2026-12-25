package com.stormsignal.app.domain.engine

import com.stormsignal.app.domain.model.GenesisApprovalStatus
import com.stormsignal.app.domain.model.OpportunityLifecycle
import com.stormsignal.app.domain.model.RadarBucket
import com.stormsignal.app.domain.model.RadarCandidate
import com.stormsignal.app.domain.model.SignalDirection
import java.util.Locale

/**
 * Centralized Alert Eligibility & Cooldown Policy for Background Radar Notifications (Stage 20).
 *
 * Guarantees:
 * - Never alerts on NEUTRAL, INSUFFICIENT_DATA, invalid ATR, or price-discrepancy feeds.
 * - Requires S or A hunt grade + actionable bucket (EARLY_IGNITION / ACTIVE_DUMP / PRE_PUMP / PRE_DUMP).
 * - Rejects candidates explicitly vetoed by Genesis approval status.
 * - Enforces per-symbol/direction/timeframe cooldown windows to prevent notification spam.
 */
object OpportunityAlertPolicy {

    const val DEFAULT_COOLDOWN_MS: Long = 6L * 3_600_000L // 6 hours
    const val MIN_UNIFIED_SCORE_FOR_ALERT: Double = 62.0
    const val MIN_CONFIDENCE_PROXY_SCORE: Double = 58.0

    data class AlertDecision(
        val shouldNotify: Boolean,
        val reasonCode: String,
        val reasonFa: String,
        val titleFa: String = "",
        val bodyFa: String = ""
    )

    fun evaluate(
        candidate: RadarCandidate,
        interval: String = "4h",
        lastNotifiedAtMs: Long? = null,
        nowMs: Long = System.currentTimeMillis(),
        cooldownMs: Long = DEFAULT_COOLDOWN_MS
    ): AlertDecision {
        val normTf = StormRegistries.normalizeTimeframe(interval, defaultTf = "4h")

        if (candidate.direction == SignalDirection.NEUTRAL) {
            return AlertDecision(false, "NEUTRAL_DIR", "جهت سیگنال خنثی است")
        }
        if (!candidate.atrPct.isFinite() || candidate.atrPct <= 0.0) {
            return AlertDecision(false, "INVALID_ATR", "ATR معتبر برای محاسبه ریسک/حد ضرر موجود نیست")
        }
        if (!candidate.unifiedScore.isFinite() || candidate.unifiedScore < MIN_UNIFIED_SCORE_FOR_ALERT) {
            return AlertDecision(false, "LOW_SCORE", "امتیاز یکپارچه کمتر از آستانه اعلان است")
        }
        val grade = candidate.huntGrade.trim().uppercase(Locale.US)
        if (grade != "S" && grade != "A") {
            return AlertDecision(false, "GRADE_FILTER", "فقط فرصت‌های گرید S یا A مجاز به اعلان هستند")
        }
        val actionableBucket = candidate.bucket in setOf(
            RadarBucket.EARLY_IGNITION,
            RadarBucket.ACTIVE_DUMP,
            RadarBucket.PRE_PUMP,
            RadarBucket.PRE_DUMP
        )
        if (!actionableBucket) {
            return AlertDecision(false, "BUCKET_FILTER", "وضعیت فعلی صرفاً تحت رصد (WATCH) است")
        }
        if (candidate.lifecycle == OpportunityLifecycle.FAILED || candidate.lifecycle == OpportunityLifecycle.LATE) {
            return AlertDecision(false, "LIFECYCLE_BLOCKED", "چرخه فرصت منقضی یا نامعتبر است")
        }
        val auditStatus = candidate.genesisAudit?.approvalStatus
        if (auditStatus == GenesisApprovalStatus.REJECTED) {
            return AlertDecision(false, "GENESIS_REJECTED", "ردشده در ممیزی جنسیس")
        }
        if (candidate.reasonFa.contains("اختلاف قیمت") || candidate.reasonFa.contains("ریسک نقدینگی/حجم پایین")) {
            return AlertDecision(false, "FEED_RISK", "هشدار سلامت فید یا نقدینگی")
        }
        if (lastNotifiedAtMs != null && lastNotifiedAtMs > 0L && (nowMs - lastNotifiedAtMs) < cooldownMs) {
            val remainingMin = ((cooldownMs - (nowMs - lastNotifiedAtMs)) / 60_000L).coerceAtLeast(1L)
            return AlertDecision(false, "COOLDOWN", "در دوره استراحت اعلان ($remainingMin دقیقه باقی‌مانده)")
        }

        val dirLabel = if (candidate.direction == SignalDirection.LONG) "پامپ / LONG" else "دامپ / SHORT"
        val title = "Storm Signal · گرید $grade ($normTf): ${candidate.symbol}"
        val body = buildString {
            append("$dirLabel · امتیاز ${"%.1f".format(Locale.US, candidate.unifiedScore)}/100")
            if (candidate.targetPct.isFinite() && candidate.targetPct > 0.0) {
                append(" · هدف ~${"%.1f".format(Locale.US, candidate.targetPct)}٪")
            }
            if (candidate.stopPct.isFinite() && candidate.stopPct > 0.0) {
                append(" · حد ضرر ~${"%.1f".format(Locale.US, candidate.stopPct)}٪")
            }
            if (!candidate.radarModelValidated) {
                append(" · وزن رادار محدود (≤۱۰٪)")
            }
        }
        return AlertDecision(true, "ELIGIBLE", "واجد شرایط اعلان", title, body)
    }

    fun alertKey(candidate: RadarCandidate, interval: String = "4h"): String {
        val tf = StormRegistries.normalizeTimeframe(interval, defaultTf = "4h").uppercase(Locale.US)
        return "${candidate.symbol.uppercase(Locale.US)}_${candidate.direction.name}_$tf"
    }
}

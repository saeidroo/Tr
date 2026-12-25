package com.stormsignal.app.domain.engine

import com.stormsignal.app.domain.model.SignalDirection
import com.stormsignal.app.domain.model.TechnicalBrainResult
import com.stormsignal.app.domain.model.TradePlan
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Institutional Risk & 3-Stage Exit Plan Builder (50% TP1 + BE / 35% TP2 / 15% TP3).
 *
 * Strictly fail-closed:
 * - Never fabricates entry/SL/TP levels when ATR is invalid or direction is NEUTRAL.
 * - Uses ExecutionCostPolicy liquidity-tier fee + slippage modeling.
 * - Sets breakevenTriggerPrice at TP1 so the remaining 50% runner protects capital.
 */
object RiskPlanBuilder {

    const val TP1_SCALE_OUT_PCT = 50
    const val TP2_SCALE_OUT_PCT = 35
    const val TP3_SCALE_OUT_PCT = 15

    fun build(
        side: SignalDirection,
        tech: TechnicalBrainResult,
        winProbEst: Double,
        interval: String = "4h",
        exchange: String? = null,
        marketTier: String = "MID",
        isMaker: Boolean = false
    ): TradePlan {
        val normInterval = StormRegistries.normalizeTimeframe(interval, defaultTf = "4h")
        val normTier = marketTier.trim().uppercase(Locale.US).ifBlank { "MID" }
        val feeSlippagePct = ExecutionCostPolicy.effectiveRoundTripCostPct(
            exchange = exchange,
            marketTier = normTier,
            isMaker = isMaker
        )
        val entry = tech.lastClose
        val atrValid = tech.atrValid && tech.atr14.isFinite() && tech.atr14 > 0.0 && entry.isFinite() && entry > 0.0

        if (!atrValid) {
            return TradePlan(
                side = SignalDirection.NEUTRAL,
                entry = if (entry.isFinite()) entry else 0.0,
                sl = if (entry.isFinite()) entry else 0.0,
                tp1 = if (entry.isFinite()) entry else 0.0,
                tp2 = if (entry.isFinite()) entry else 0.0,
                tp3 = if (entry.isFinite()) entry else 0.0,
                slDistPct = 0.0,
                tp1DistPct = 0.0,
                rr1 = 0.0,
                rr2 = 0.0,
                rr3 = 0.0,
                winProbEst = 0.50,
                evNetPct = 0.0,
                atrPct = Double.NaN,
                feeSlippagePct = feeSlippagePct,
                invalidationFa = "ATR نامعتبر است؛ بدون نوسان واقعی حد ضرر ساختاری محاسبه نمی‌شود.",
                isProbabilityCalibrated = false,
                evIsHeuristic = true,
                evBasisFa = "غیرفعال به دلیل ATR نامعتبر",
                breakevenTriggerPrice = if (entry.isFinite()) entry else 0.0,
                tp1ScaleOutPct = TP1_SCALE_OUT_PCT,
                tp2ScaleOutPct = TP2_SCALE_OUT_PCT,
                tp3ScaleOutPct = TP3_SCALE_OUT_PCT,
                suggestedRiskPerTradePct = 0.0,
                marketTier = normTier,
                interval = normInterval,
                managementPlanFa = "ورود ممنوع — منتظر داده OHLCV سالم و ATR معتبر بمانید."
            )
        }

        val atr = tech.atr14
        val atrPct = (atr / entry) * 100.0

        if (side == SignalDirection.NEUTRAL) {
            return TradePlan(
                side = SignalDirection.NEUTRAL,
                entry = entry,
                sl = entry,
                tp1 = entry,
                tp2 = entry,
                tp3 = entry,
                slDistPct = 0.0,
                tp1DistPct = 0.0,
                rr1 = 0.0,
                rr2 = 0.0,
                rr3 = 0.0,
                winProbEst = (StrictIndicatorMath.clampOrNull(winProbEst, 0.25, 0.78) ?: 0.50),
                evNetPct = 0.0,
                atrPct = atrPct,
                feeSlippagePct = feeSlippagePct,
                invalidationFa = "سیگنال در وضعیت صبر است؛ منتظر هم‌راستایی سه‌مغز و تایید تایم‌فریم بالاتر بمانید.",
                isProbabilityCalibrated = false,
                evIsHeuristic = true,
                evBasisFa = "حالت انتظار (بدون موقعیت فعال)",
                breakevenTriggerPrice = entry,
                tp1ScaleOutPct = TP1_SCALE_OUT_PCT,
                tp2ScaleOutPct = TP2_SCALE_OUT_PCT,
                tp3ScaleOutPct = TP3_SCALE_OUT_PCT,
                suggestedRiskPerTradePct = 0.0,
                marketTier = normTier,
                interval = normInterval,
                managementPlanFa = "حفظ سرمایه — هیچ پلهٔ ورود یا حد ضرر فعالی صادر نشده است."
            )
        }

        val isLong = side == SignalDirection.LONG
        val slMult = when (normTier) {
            "MICRO" -> 1.85
            "SMALL" -> 1.75
            "MAJOR" -> 1.55
            else -> 1.65
        }
        val rawSl = if (isLong) {
            val structFloor = min(
                tech.support,
                if (tech.valPrice.isFinite() && tech.valPrice > 0.0) tech.valPrice else tech.support
            ) - atr * 0.35
            val atrFloor = entry - atr * slMult
            val candidate = if (structFloor < entry && (entry - structFloor) in (atr * 0.9)..(atr * 2.8)) {
                structFloor
            } else {
                atrFloor
            }
            min(candidate, entry - atr * 1.10)
        } else {
            val structCeil = max(
                tech.resistance,
                if (tech.vah.isFinite() && tech.vah > 0.0) tech.vah else tech.resistance
            ) + atr * 0.35
            val atrCeil = entry + atr * slMult
            val candidate = if (structCeil > entry && (structCeil - entry) in (atr * 0.9)..(atr * 2.8)) {
                structCeil
            } else {
                atrCeil
            }
            max(candidate, entry + atr * 1.10)
        }

        val risk = abs(entry - rawSl).coerceAtLeast(entry * 0.004)
        val tp1 = if (isLong) {
            val baseTp1 = entry + risk * 1.60
            val nearbySupply = listOf(tech.resistance, tech.vah)
                .filter { it.isFinite() && it > entry + risk * 1.38 && it < entry + risk * 1.92 }
                .minOrNull()
            if (nearbySupply != null) max(entry + risk * 1.35, min(baseTp1, nearbySupply - atr * 0.12))
            else baseTp1
        } else {
            val baseTp1 = entry - risk * 1.60
            val nearbyDemand = listOf(tech.support, tech.valPrice)
                .filter { it.isFinite() && it < entry - risk * 1.38 && it > entry - risk * 1.92 }
                .maxOrNull()
            if (nearbyDemand != null) min(entry - risk * 1.35, max(baseTp1, nearbyDemand + atr * 0.12))
            else baseTp1
        }
        val tp2 = if (isLong) entry + risk * 2.55 else entry - risk * 2.55
        val tp3 = if (isLong) entry + risk * 3.85 else entry - risk * 3.85

        val slDistPct = (risk / entry) * 100.0
        val tp1DistPct = (abs(tp1 - entry) / entry) * 100.0
        val rr1 = abs(tp1 - entry) / risk
        val rr2 = abs(tp2 - entry) / risk
        val rr3 = abs(tp3 - entry) / risk

        val pWin = StrictIndicatorMath.clampOrNull(winProbEst, 0.25, 0.78) ?: 0.50
        val blendedRewardPct = slDistPct * (0.50 * rr1 + 0.35 * rr2 + 0.15 * rr3)
        val evNetPct = (pWin * blendedRewardPct) - ((1.0 - pWin) * slDistPct) - feeSlippagePct

        val suggestedRiskPct = when (normTier) {
            "MAJOR" -> 1.25
            "MID" -> 1.00
            "SMALL" -> 0.65
            "MICRO" -> 0.35
            else -> 0.75
        }

        val invalidation = if (isLong) {
            "ابطال ساختار صعودی با بسته شدن کندل زیر ${TechnicalBrainEngine.formatSmartPrice(rawSl)} (-${"%.2f".format(Locale.US, slDistPct)}%)"
        } else {
            "ابطال ساختار نزولی با بسته شدن کندل بالای ${TechnicalBrainEngine.formatSmartPrice(rawSl)} (+${"%.2f".format(Locale.US, slDistPct)}%)"
        }

        val managementPlanFa = "خروج ۵۰٪ در TP1 و انتقال حد ضرر به سربه‌سر (BE) · ۳۵٪ در TP2 · ۱۵٪ رانر در TP3 (هزینه اجرا ${"%.2f".format(Locale.US, feeSlippagePct)}٪)"

        return TradePlan(
            side = side,
            entry = entry,
            sl = rawSl,
            tp1 = tp1,
            tp2 = tp2,
            tp3 = tp3,
            slDistPct = slDistPct,
            tp1DistPct = tp1DistPct,
            rr1 = rr1,
            rr2 = rr2,
            rr3 = rr3,
            winProbEst = pWin,
            evNetPct = evNetPct,
            atrPct = atrPct,
            feeSlippagePct = feeSlippagePct,
            invalidationFa = invalidation,
            isProbabilityCalibrated = false,
            evIsHeuristic = true,
            evBasisFa = "تخمین تحلیلی غیرکالیبره (پس از کارمزد/اسلیپیج $normTier)",
            breakevenTriggerPrice = tp1,
            tp1ScaleOutPct = TP1_SCALE_OUT_PCT,
            tp2ScaleOutPct = TP2_SCALE_OUT_PCT,
            tp3ScaleOutPct = TP3_SCALE_OUT_PCT,
            suggestedRiskPerTradePct = suggestedRiskPct,
            marketTier = normTier,
            interval = normInterval,
            managementPlanFa = managementPlanFa
        )
    }
}

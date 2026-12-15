package com.example.domain.engine

import com.example.domain.model.Genesis64Result
import com.example.domain.model.HistoricalBrainResult
import com.example.domain.model.NewsSnapshot
import com.example.domain.model.SignalDirection
import com.example.domain.model.SignalVerdict
import com.example.domain.model.TechnicalBrainResult
import com.example.domain.model.TimeframeAlignment
import com.example.domain.model.TradePlan
import com.example.domain.model.UnifiedConsensus
import kotlin.math.abs

/**
 * Unified Tri-Brain Consensus Engine (35% Technical + 35% Genesis 64 + 30% Historical)
 * + Real Multi-Timeframe Alignment + Strict Risk & Expected-Value Vetoes.
 *
 * CRITICAL BUGS FIXED vs legacy brain-hub.js & buildFullAnalysis:
 * 1. All 3 brains genuinely participate in direction & score (Historical is no longer ignored).
 * 2. Eliminated arbitrary +18% score inflation bonuses.
 * 3. TradePlan is ALWAYS constructed AFTER final consensus direction is decided (zero inverted SL/TP!).
 * 4. Strict EV > 0, Higher-Timeframe Counter-Trend Veto, and Genesis Quality Gate Veto.
 * 5. Zero AutoPilot / Paper-Trading / Broker Execution handoff logic.
 */
object TriBrainConsensusEngine {

    private const val W_TECH = 0.35
    private const val W_GENESIS = 0.35
    private const val W_HIST = 0.30

    fun buildConsensusAndPlan(
        tech: TechnicalBrainResult,
        genesis: Genesis64Result,
        historical: HistoricalBrainResult,
        mtfAlignments: List<TimeframeAlignment>,
        news: NewsSnapshot
    ): Pair<UnifiedConsensus, TradePlan> {

        // Directional weighted score centered strictly at 50.0 (0..100)
        val rawScore100 = (tech.score0To100 * W_TECH) +
            (genesis.directionalScore0To100 * W_GENESIS) +
            (historical.score0To100 * W_HIST)

        val bullBrains = listOf(tech.direction, genesis.direction, historical.direction).count { it == SignalDirection.LONG }
        val bearBrains = listOf(tech.direction, genesis.direction, historical.direction).count { it == SignalDirection.SHORT }

        // Candidate direction requires genuine directional majority & score edge
        val candidateDir = when {
            rawScore100 >= 57.0 && bullBrains >= 2 && bearBrains == 0 -> SignalDirection.LONG
            rawScore100 <= 43.0 && bearBrains >= 2 && bullBrains == 0 -> SignalDirection.SHORT
            else -> SignalDirection.NEUTRAL
        }

        // Real Multi-Timeframe agreement check (especially 4h & 1d macro structure!)
        val validMtf = mtfAlignments.filter { it.available }
        val mtfAlignedCount = if (candidateDir == SignalDirection.NEUTRAL) 0
        else validMtf.count { it.direction == candidateDir }
        val mtfOppositeCount = if (candidateDir == SignalDirection.NEUTRAL) 0
        else validMtf.count { it.direction != SignalDirection.NEUTRAL && it.direction != candidateDir }
        val mtfAgreementRatio = if (validMtf.isNotEmpty()) mtfAlignedCount.toDouble() / validMtf.size.toDouble() else 0.5

        val htf4h = validMtf.firstOrNull { it.timeframe == "4h" }
        val htf1d = validMtf.firstOrNull { it.timeframe == "1d" }
        val strictHtfConflict = candidateDir != SignalDirection.NEUTRAL &&
            (htf4h?.direction != SignalDirection.NEUTRAL && htf4h?.direction != candidateDir) &&
            (htf1d?.direction != SignalDirection.NEUTRAL && htf1d?.direction != candidateDir)
        val htfFullConfluence = candidateDir != SignalDirection.NEUTRAL &&
            htf4h?.direction == candidateDir &&
            htf1d?.direction == candidateDir

        val deadChop = candidateDir != SignalDirection.NEUTRAL &&
            tech.adx14 < 13.5 &&
            !tech.squeezeRelease &&
            abs(rawScore100 - 50.0) < 16.0

        val marketRegimeFa = when {
            tech.squeezeRelease -> "رهاسازی فشردگی (Breakout)"
            tech.squeezeOn -> "فشردگی و انباشت (Squeeze)"
            tech.adx14 >= 26.0 && tech.plusDi > tech.minusDi -> "روند پرقدرت صعودی"
            tech.adx14 >= 26.0 && tech.minusDi > tech.plusDi -> "روند پرقدرت نزولی"
            tech.atrPct >= 4.2 -> "نوسان بالا (High Volatility)"
            tech.adx14 < 15.0 -> "رنج و نوسان کم (Chop)"
            else -> "روند متعادل"
        }

        // Collect honest vetoes
        val vetoes = mutableListOf<String>()
        vetoes.addAll(genesis.riskVetoReasonsFa)

        if (candidateDir == SignalDirection.NEUTRAL) {
            if (bullBrains > 0 && bearBrains > 0) {
                vetoes.add("تضاد جهت بین سه مغز (خرید=$bullBrains | فروش=$bearBrains)")
            } else {
                vetoes.add("امتیاز اجماع سه‌مغز در ناحیه خنثی است (${"%.1f".format(rawScore100)}/100)")
            }
        }
        if (deadChop) {
            vetoes.add("بازار در وضعیت رنج مُرده و بدون روند است (ADX=${"%.1f".format(tech.adx14)})؛ ریسک فیک‌اوت بالا")
        }
        if (strictHtfConflict) {
            vetoes.add("تضاد مستقیم با روند واقعی تایم‌فریم‌های بالاتر (4h و 1d)")
        } else if (candidateDir != SignalDirection.NEUTRAL && mtfOppositeCount >= 2 && mtfAlignedCount < 2) {
            vetoes.add("عدم تایید کافی در تایم‌فریم‌های چندگانه (MTF)")
        }
        if (genesis.qualityGateScore0To10 < 4.8) {
            vetoes.add("گیت کیفیت و سلامت جنسیس زیر حد مجاز است (${"%.1f".format(genesis.qualityGateScore0To10)}/10)")
        }
        if (news.highImpactEventRisk && candidateDir != SignalDirection.NEUTRAL && abs(rawScore100 - 50.0) < 20.0) {
            vetoes.add("ریسک خبر پرنوسان؛ برای ورود نیاز به اجماع قوی‌تر است")
        }

        // Estimate realistic win probability from calibrated inputs (bounded 0.32..0.74)
        val histProbForSide = when (candidateDir) {
            SignalDirection.LONG -> historical.longProb
            SignalDirection.SHORT -> historical.shortProb
            SignalDirection.NEUTRAL -> 0.50
        }
        val edgeMag = abs(rawScore100 - 50.0) / 50.0
        val winProbEst = IndicatorMath.clamp(
            0.40 + edgeMag * 0.24 + (histProbForSide - 0.50) * 0.35 +
                (mtfAgreementRatio - 0.5) * 0.08 + (if (htfFullConfluence) 0.03 else 0.0),
            0.32,
            0.74
        )

        // Build provisional TradePlan for the candidate side to verify Expected Value (EV > 0)
        val provisionalPlan = TechnicalBrainEngine.buildStructuralTradePlan(candidateDir, tech, winProbEst)
        if (candidateDir != SignalDirection.NEUTRAL && provisionalPlan.evNetPct <= 0.05) {
            vetoes.add("ارزش انتظاری خالص پس از کارمزد منفی/ناچیز است (EV=${"%+.2f".format(provisionalPlan.evNetPct)}%)")
        }

        val hasHardVeto = strictHtfConflict ||
            deadChop ||
            genesis.qualityGateScore0To10 < 4.8 ||
            (candidateDir != SignalDirection.NEUTRAL && provisionalPlan.evNetPct <= 0.05) ||
            (mtfOppositeCount >= 2 && mtfAlignedCount < 2) ||
            genesis.riskVetoReasonsFa.size >= 2

        val finalDirection = if (candidateDir != SignalDirection.NEUTRAL && !hasHardVeto) candidateDir else SignalDirection.NEUTRAL
        val finalPlan = if (finalDirection == candidateDir) provisionalPlan
        else TechnicalBrainEngine.buildStructuralTradePlan(SignalDirection.NEUTRAL, tech, winProbEst)

        // Calibrated Confidence (no fake inflation!)
        val avgBrainConf = (tech.confidence * W_TECH) + (genesis.confidence * W_GENESIS) + (historical.confidence * W_HIST)
        val confidence = IndicatorMath.clamp(
            avgBrainConf * (0.72 + 0.28 * mtfAgreementRatio) + (if (htfFullConfluence) 4.5 else 0.0) - vetoes.size * 6.0,
            15.0,
            94.0
        )

        val verdict = when (finalDirection) {
            SignalDirection.LONG -> when {
                rawScore100 >= 70.0 && bullBrains == 3 && mtfAgreementRatio >= 0.70 && confidence >= 68.0 -> SignalVerdict.STRONG_BUY
                else -> SignalVerdict.BUY
            }
            SignalDirection.SHORT -> when {
                rawScore100 <= 30.0 && bearBrains == 3 && mtfAgreementRatio >= 0.70 && confidence >= 68.0 -> SignalVerdict.STRONG_SELL
                else -> SignalVerdict.SELL
            }
            SignalDirection.NEUTRAL -> SignalVerdict.WAIT
        }

        val grade = when {
            verdict == SignalVerdict.STRONG_BUY || verdict == SignalVerdict.STRONG_SELL -> "A+"
            (verdict == SignalVerdict.BUY || verdict == SignalVerdict.SELL) && confidence >= 65.0 && finalPlan.evNetPct >= 0.45 -> "A"
            verdict == SignalVerdict.BUY || verdict == SignalVerdict.SELL -> "B"
            else -> "WAIT"
        }

        val summaryFa = when (verdict) {
            SignalVerdict.STRONG_BUY -> "اجماع قدرتمند هر سه مغز به همراه تایید تایم‌فریم‌های بالاتر و ارزش انتظاری مثبت برای خرید."
            SignalVerdict.BUY -> "برتری ساختار صعودی با تایید حداقل دو مغز، گیت کیفیت سالم و نسبت ریسک به ریوارد مطلوب."
            SignalVerdict.STRONG_SELL -> "اجماع قدرتمند نزولی هر سه مغز همراه با هم‌سویی تایم‌فریم‌های بالاتر و ارزش انتظاری مثبت."
            SignalVerdict.SELL -> "برتری فشار فروش و ساختار نزولی با تایید حداقل دو مغز و گیت کیفیت سالم."
            SignalVerdict.WAIT -> vetoes.firstOrNull() ?: "شرایط ورود پرریسک یا خنثی است؛ بهترین اقدام در حال حاضر صبر است."
        }

        val consensus = UnifiedConsensus(
            verdict = verdict,
            direction = finalDirection,
            unifiedScore0To100 = rawScore100,
            confidence0To100 = confidence,
            signalGrade = grade,
            technicalWeight = W_TECH,
            genesisWeight = W_GENESIS,
            historicalWeight = W_HIST,
            mtfAgreementRatio = mtfAgreementRatio,
            vetoReasonsFa = vetoes,
            summaryFa = summaryFa,
            marketRegimeFa = marketRegimeFa
        )
        return consensus to finalPlan
    }
}

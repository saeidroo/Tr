package com.stormsignal.app.domain.engine

import com.stormsignal.app.domain.model.ConsensusStatus
import com.stormsignal.app.domain.model.Genesis64Result
import com.stormsignal.app.domain.model.HistoricalBrainResult
import com.stormsignal.app.domain.model.MarketTrendPulse
import com.stormsignal.app.domain.model.NewsSnapshot
import com.stormsignal.app.domain.model.SignalDirection
import com.stormsignal.app.domain.model.SignalVerdict
import com.stormsignal.app.domain.model.TechnicalBrainResult
import com.stormsignal.app.domain.model.TimeframeAlignment
import com.stormsignal.app.domain.model.TradePlan
import com.stormsignal.app.domain.model.UnifiedConsensus
import com.stormsignal.app.domain.model.BtcAlignmentSummary
import com.stormsignal.app.domain.model.DataContract
import com.stormsignal.app.domain.model.MultiTimeframeDecision
import com.stormsignal.app.domain.model.RadarCandidate
import java.util.Locale
import kotlin.math.max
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

    /**
     * Explicit weighting profiles for coordinator consensus (`decide`):
     * - STANDARD_25: 75% Technical/Structure + 17% Historical + 8% Radar (total models = 25%)
     * - CHAMPION_45: 55% Technical/Structure + 30% Historical + 15% Radar (total models = 45%)
     */
    enum class ModelWeightProfile(
        val technicalStructureWeight: Double,
        val historicalWeight: Double,
        val radarWeight: Double,
        val labelFa: String
    ) {
        STANDARD_25(
            technicalStructureWeight = 0.75,
            historicalWeight = 0.17,
            radarWeight = 0.08,
            labelFa = "استاندارد ۲۵٪ (تکنیکال ۷۵٪ · تاریخی ۱۷٪ · رادار ۸٪)"
        ),
        CHAMPION_45(
            technicalStructureWeight = 0.55,
            historicalWeight = 0.30,
            radarWeight = 0.15,
            labelFa = "تقویت‌شده/چمپیون ۴۵٪ (تکنیکال ۵۵٪ · تاریخی ۳۰٪ · رادار ۱۵٪)"
        );

        val totalModelWeight: Double get() = historicalWeight + radarWeight
    }

    data class ResolvedModelWeights(
        val profile: ModelWeightProfile,
        val technicalWeight: Double,
        val genesisWeight: Double,
        val historicalWeight: Double,
        val radarWeight: Double
    ) {
        val technicalStructureWeight: Double get() = technicalWeight + genesisWeight
        val totalModelWeight: Double get() = historicalWeight + radarWeight
    }

    fun resolveModelWeights(
        techActive: Boolean,
        genActive: Boolean,
        histActive: Boolean,
        radarActive: Boolean,
        histValidated: Boolean,
        radarValidated: Boolean,
        isChampionEligible: Boolean = false,
        forceBoostedProfile45: Boolean = false
    ): ResolvedModelWeights {
        val profile = if (forceBoostedProfile45 || (histValidated && radarValidated && isChampionEligible)) {
            ModelWeightProfile.CHAMPION_45
        } else {
            ModelWeightProfile.STANDARD_25
        }

        // Fail-closed: invalid/absent/NaN models drop strictly to 0% and return their weight to Technical/Structure.
        val wHist = if (histActive) profile.historicalWeight else 0.0
        val wRadar = if (radarActive) profile.radarWeight else 0.0
        val returnedWeight = (if (!histActive) profile.historicalWeight else 0.0) +
            (if (!radarActive) profile.radarWeight else 0.0)
        val techStructBudget = if (techActive || genActive) {
            profile.technicalStructureWeight + returnedWeight
        } else {
            0.0
        }

        val wTech = when {
            techActive && genActive -> techStructBudget * 0.60
            techActive -> techStructBudget
            else -> 0.0
        }
        val wGen = when {
            techActive && genActive -> (techStructBudget - wTech).coerceAtLeast(0.0)
            genActive -> techStructBudget
            else -> 0.0
        }

        return ResolvedModelWeights(
            profile = profile,
            technicalWeight = wTech,
            genesisWeight = wGen,
            historicalWeight = wHist,
            radarWeight = wRadar
        )
    }

    fun buildConsensusAndPlan(
        tech: TechnicalBrainResult,
        genesis: Genesis64Result,
        historical: HistoricalBrainResult,
        mtfAlignments: List<TimeframeAlignment>,
        news: NewsSnapshot,
        marketTrend: MarketTrendPulse? = null
    ): Pair<UnifiedConsensus, TradePlan> {

        val techValid = !tech.insufficientData && tech.atrValid && tech.score0To100.isFinite() && tech.score0To10.isFinite()
        val genesisValid = genesis.directionalScore0To100.isFinite() && genesis.directionalScore0To10.isFinite()

        if (!techValid || !genesisValid) {
            val missingCodes = buildList {
                if (!techValid) add(if (!tech.atrValid) "TECHNICAL_ATR_INVALID" else "TECHNICAL_UNAVAILABLE")
                if (!genesisValid) add("GENESIS_UNAVAILABLE")
            }
            val missingVetoes = buildList {
                if (!techValid) add(if (!tech.atrValid) "ATR تکنیکال نامعتبر است؛ سیستم به حالت صبر (WAIT) منتقل شد." else "مغز تکنیکال داده معتبر ندارد؛ سیستم به حالت صبر (WAIT) منتقل شد.")
                if (!genesisValid) add("مغز جنسیس داده معتبر ندارد؛ سیستم به حالت صبر (WAIT) منتقل شد.")
            }
            val waitPlan = TechnicalBrainEngine.buildStructuralTradePlan(SignalDirection.NEUTRAL, tech, 0.50).copy(
                isProbabilityCalibrated = false,
                evIsHeuristic = true,
                evBasisFa = "مغز اصلی ناموجود — بدون بازتوزیع وزن (فقط نبود Historical مجاز به ۵۰/۵۰ است)"
            )
            val participating = buildList {
                if (techValid) add("TECHNICAL")
                if (genesisValid) add("GENESIS")
            }
            val unavailable = buildList {
                if (!techValid) add("TECHNICAL")
                if (!genesisValid) add("GENESIS")
                if (!historical.isParticipatingInConsensus) add("HISTORICAL")
            }
            return UnifiedConsensus(
                verdict = SignalVerdict.WAIT,
                direction = SignalDirection.NEUTRAL,
                unifiedScore0To100 = Double.NaN,
                confidence0To100 = 0.0,
                signalGrade = "WAIT",
                technicalWeight = if (techValid) W_TECH else 0.0,
                genesisWeight = if (genesisValid) W_GENESIS else 0.0,
                historicalWeight = 0.0,
                mtfAgreementRatio = Double.NaN,
                vetoReasonsFa = missingVetoes,
                summaryFa = missingVetoes.first(),
                marketRegimeFa = "داده ناکافی",
                isProbabilityCalibrated = false,
                calibrationStatusFa = "مغز اصلی ناموجود",
                rejectionCodes = missingCodes,
                mtfAvailableCount = mtfAlignments.count { it.available },
                consensusStatus = ConsensusStatus.INSUFFICIENT_DATA,
                technicalQualityScore = if (techValid) (if (tech.ema200Valid) 10.0 else 7.0) else Double.NaN,
                genesisQualityScore = if (genesisValid) genesis.qualityGateScore0To10 else Double.NaN,
                historicalQualityScore = Double.NaN,
                weightRationaleFa = "مغز اصلی ناموجود است؛ بدون بازتوزیع وزن (INSUFFICIENT_DATA).",
                participatingBrains = participating,
                unavailableBrains = unavailable,
                brainDirections = mapOf(
                    "TECHNICAL" to tech.direction,
                    "GENESIS" to genesis.direction,
                    "HISTORICAL" to historical.direction
                ),
                brainStatuses = mapOf(
                    "TECHNICAL" to (if (techValid) "VALID" else if (!tech.atrValid) "INVALID_ATR" else "INSUFFICIENT_DATA"),
                    "GENESIS" to (if (genesisValid) "VALID" else "INSUFFICIENT_DATA"),
                    "HISTORICAL" to historical.validationStatus
                )
            ) to waitPlan
        }

        val histActive = historical.isParticipatingInConsensus &&
            historical.validationStatus == "VALIDATED_PURGED_OOS" &&
            historical.score0To100.isFinite()

        val wTech = if (histActive) W_TECH else 0.50
        val wGenesis = if (histActive) W_GENESIS else 0.50
        val wHist = if (histActive) W_HIST else 0.00

        // Directional weighted score centered strictly at 50.0 (0..100)
        val rawScore100 = (tech.score0To100 * wTech) +
            (genesis.directionalScore0To100 * wGenesis) +
            (if (histActive) historical.score0To100 * wHist else 0.0)

        val activeDirs = if (histActive) {
            listOf(tech.direction, genesis.direction, historical.direction)
        } else {
            listOf(tech.direction, genesis.direction)
        }
        val bullBrains = activeDirs.count { it == SignalDirection.LONG }
        val bearBrains = activeDirs.count { it == SignalDirection.SHORT }

        val hasBreakoutConfirmation = tech.priceAction.bosBodyConfirmed || tech.squeezeRelease

        // When Historical is validated (3 brains): unanimous 3/3 or 2/3 + breakout.
        // When Historical is unvalidated (2 active brains, 50/50 normalized): strict 2/2 agreement.
        val candidateDir = if (histActive) {
            when {
                rawScore100 >= 58.5 && bullBrains == 3 -> SignalDirection.LONG
                rawScore100 <= 41.5 && bearBrains == 3 -> SignalDirection.SHORT
                rawScore100 >= 64.0 && bullBrains == 2 && bearBrains == 0 && hasBreakoutConfirmation -> SignalDirection.LONG
                rawScore100 <= 36.0 && bearBrains == 2 && bullBrains == 0 && hasBreakoutConfirmation -> SignalDirection.SHORT
                else -> SignalDirection.NEUTRAL
            }
        } else {
            when {
                rawScore100 >= 58.5 && bullBrains == 2 -> SignalDirection.LONG
                rawScore100 <= 41.5 && bearBrains == 2 -> SignalDirection.SHORT
                else -> SignalDirection.NEUTRAL
            }
        }

        // Real Multi-Timeframe agreement check (only evaluating non-null timeframes with valid direction)
        val validMtf = mtfAlignments.filter { it.available }
        val mtfAlignedCount = if (candidateDir == SignalDirection.NEUTRAL) 0
        else validMtf.count { it.direction == candidateDir }
        val mtfOppositeCount = if (candidateDir == SignalDirection.NEUTRAL) 0
        else validMtf.count { it.direction != SignalDirection.NEUTRAL && it.direction != candidateDir }
        val mtfAvailable = validMtf.isNotEmpty()
        val mtfAgreementRatio = if (mtfAvailable) mtfAlignedCount.toDouble() / validMtf.size.toDouble() else Double.NaN

        val htf4h = validMtf.firstOrNull { it.timeframe == "4h" }?.takeIf { it.direction != SignalDirection.NEUTRAL }
        val htf1d = validMtf.firstOrNull { it.timeframe == "1d" }?.takeIf { it.direction != SignalDirection.NEUTRAL }
        val htf1w = validMtf.firstOrNull { it.timeframe == "1w" }?.takeIf { it.direction != SignalDirection.NEUTRAL }
        val macroHtf = htf1w ?: htf1d ?: htf4h

        val htf4hOpposes = candidateDir != SignalDirection.NEUTRAL && htf4h != null && htf4h.direction != candidateDir
        val htf1dOpposes = candidateDir != SignalDirection.NEUTRAL && htf1d != null && htf1d.direction != candidateDir
        val htf1wOpposes = candidateDir != SignalDirection.NEUTRAL && htf1w != null && htf1w.direction != candidateDir

        val strictHtfConflict = candidateDir != SignalDirection.NEUTRAL && (
            (htf4hOpposes && htf1dOpposes) ||
                (htf1d != null && htf1dOpposes && htf1d.adx >= 18.0) ||
                htf1wOpposes
            )

        // Alexander Elder Triple Screen: evaluate tide only when an active (non-neutral) higher timeframe exists
        val htfNoTideConfirmation = candidateDir != SignalDirection.NEUTRAL &&
            macroHtf != null &&
            macroHtf.direction != candidateDir

        val htfFullConfluence = candidateDir != SignalDirection.NEUTRAL && (
            (htf1w != null && htf1w.direction == candidateDir) ||
                (htf4h != null && htf4h.direction == candidateDir && htf1d != null && htf1d.direction == candidateDir)
            )

        val atrSafe = tech.atr14 // Strictly validated finite & > 0 above; zero fabricated multiplier!
        val signedEma20DistAtr = when (candidateDir) {
            SignalDirection.LONG -> (tech.lastClose - tech.ema20) / atrSafe
            SignalDirection.SHORT -> (tech.ema20 - tech.lastClose) / atrSafe
            SignalDirection.NEUTRAL -> 0.0
        }
        val ichiValid = tech.ichimoku.valid && tech.ichimoku.kijunDistAtr.isFinite()
        val signedKijunDistAtr = if (!ichiValid) {
            Double.NaN
        } else {
            when (candidateDir) {
                SignalDirection.LONG -> tech.ichimoku.kijunDistAtr
                SignalDirection.SHORT -> -tech.ichimoku.kijunDistAtr
                SignalDirection.NEUTRAL -> 0.0
            }
        }

        val signedRet3Atr = when (candidateDir) {
            SignalDirection.LONG -> tech.ret3Atr
            SignalDirection.SHORT -> -tech.ret3Atr
            SignalDirection.NEUTRAL -> 0.0
        }
        val dirRsi = when (candidateDir) {
            SignalDirection.LONG -> tech.rsi14
            SignalDirection.SHORT -> 100.0 - tech.rsi14
            SignalDirection.NEUTRAL -> 50.0
        }

        // True Exhaustion / Wilder ADX & Keltner Climax Trap: blocks exhausted late-cycle chases (>2.45 ATR or ADX>34 unless smooth high-ER runaway)
        val opposingRejection = (candidateDir == SignalDirection.LONG && tech.priceAction.patternDirection == SignalDirection.SHORT && tech.priceAction.patternStrength <= -0.45) ||
            (candidateDir == SignalDirection.SHORT && tech.priceAction.patternDirection == SignalDirection.LONG && tech.priceAction.patternStrength >= 0.45)
        val adxExhaustedTrap = candidateDir != SignalDirection.NEUTRAL &&
            tech.adx14 > 36.0 &&
            tech.priceAction.efficiencyRatio < 0.62
        val climaxOverextended = candidateDir != SignalDirection.NEUTRAL && (
            adxExhaustedTrap ||
                (signedEma20DistAtr > 2.45 && tech.priceAction.efficiencyRatio < 0.60) ||
                ((signedEma20DistAtr > 2.20 || (ichiValid && signedKijunDistAtr > 3.20)) && (opposingRejection || (ichiValid && tech.ichimoku.flatKijunMagnet)))
            )

        // Ultra-dry volume trap (blocks severely dead liquidity < 0.45x when extended)
        val deadVolumeTrap = candidateDir != SignalDirection.NEUTRAL &&
            tech.rvol < 0.45 &&
            signedEma20DistAtr > 1.50 &&
            !tech.squeezeRelease

        val deadChop = candidateDir != SignalDirection.NEUTRAL &&
            tech.adx14 < 20.0

        // Institutional Kaufman Efficiency Ratio & Dreiss Choppiness Guard (blocks multi-week range chop)
        val bosConfirmed = tech.priceAction.bosBodyConfirmed
        val lowEfficiencyNoise = candidateDir != SignalDirection.NEUTRAL &&
            tech.priceAction.efficiencyRatio < 0.32

        val highChopTrap = candidateDir != SignalDirection.NEUTRAL &&
            tech.priceAction.choppinessIndex > 48.0

        // Scale-Invariant PPO Trend & Histogram Alignment (immune to bear-market dollar decay & flat-trend noise)
        val macdOpposingTrap = candidateDir != SignalDirection.NEUTRAL && (
            (candidateDir == SignalDirection.LONG && (tech.ppoLine <= 0.0 || tech.ppoHist < -0.18)) ||
                (candidateDir == SignalDirection.SHORT && (tech.ppoLine >= 0.0 || tech.ppoHist > 0.18))
            )

        // Active Momentum Expansion & Cardwell RSI Regime Guard (blocks stalled EMA-hugging fakeouts)
        val weakMomentumStallTrap = candidateDir != SignalDirection.NEUTRAL && (
            dirRsi < 54.0 ||
                signedRet3Atr < 0.32 ||
                signedEma20DistAtr < 0.55
            )

        // Empirical Zero-Lookahead Historical Analog Conflict Guard (blocks only strong statistical conflicts >=5 matches)
        val analogConflictTrap = candidateDir != SignalDirection.NEUTRAL && tech.analog.matchedCount >= 5 && (
            (candidateDir == SignalDirection.LONG && tech.analog.bullishWinRatePct < 35) ||
                (candidateDir == SignalDirection.SHORT && tech.analog.bullishWinRatePct > 65)
            )

        // Goichi Hosoda Ichimoku Golden Rules (San-Yaku Koten/Gyakuten): require valid strict 78-bar Ichimoku
        val ichimokuInvalidTrap = candidateDir != SignalDirection.NEUTRAL && !tech.ichimoku.valid

        val chikouBlockedTrap = candidateDir != SignalDirection.NEUTRAL &&
            tech.ichimoku.valid && !tech.ichimoku.chikouOpenSpace

        val kumoDeadChop = candidateDir != SignalDirection.NEUTRAL &&
            tech.ichimoku.valid && (tech.ichimoku.priceVsCloud == "INSIDE" || tech.ichimoku.priceVsCloud == "UNKNOWN")

        val tkMisalignedTrap = candidateDir != SignalDirection.NEUTRAL && tech.ichimoku.valid && (
            (candidateDir == SignalDirection.LONG && tech.ichimoku.tenkan <= tech.ichimoku.kijun) ||
                (candidateDir == SignalDirection.SHORT && tech.ichimoku.tenkan >= tech.ichimoku.kijun)
            )

        // Chaikin Money Flow (CMF20) Smart-Money Flow Alignment: block entries fighting opposing volume flow
        val cmfConflictTrap = candidateDir != SignalDirection.NEUTRAL && !bosConfirmed && (
            (candidateDir == SignalDirection.LONG && tech.cmf20 < -0.05) ||
                (candidateDir == SignalDirection.SHORT && tech.cmf20 > 0.05)
            )

        val kijunHoverTrap = candidateDir != SignalDirection.NEUTRAL &&
            ichiValid && signedKijunDistAtr < 0.40

        // SuperTrend Volatility Floor Alignment (never trade against the active ATR trailing stop)
        val superTrendConflict = candidateDir != SignalDirection.NEUTRAL && (
            (candidateDir == SignalDirection.LONG && tech.supertrendDir < 0) ||
                (candidateDir == SignalDirection.SHORT && tech.supertrendDir > 0)
            )

        // Al Brooks Trigger-Bar Close Conviction (never enter immediately after an opposing rejection bar)
        val dirClosePos = when (candidateDir) {
            SignalDirection.LONG -> tech.lastBarClosePos
            SignalDirection.SHORT -> 1.0 - tech.lastBarClosePos
            SignalDirection.NEUTRAL -> 0.5
        }
        val candleRejectionTrap = candidateDir != SignalDirection.NEUTRAL &&
            dirClosePos < 0.45

        // Richard Donchian Channel Boundary Edge (enter right at active breakout/breakdown frontier, never mid-range chop)
        val distToBoundaryAtr = when (candidateDir) {
            SignalDirection.LONG -> (tech.resistance - tech.lastClose) / atrSafe
            SignalDirection.SHORT -> (tech.lastClose - tech.support) / atrSafe
            SignalDirection.NEUTRAL -> 0.0
        }
        val midRangeNoEdgeTrap = candidateDir != SignalDirection.NEUTRAL &&
            distToBoundaryAtr > 0.70

        val opposingFakeout = (candidateDir == SignalDirection.LONG && tech.priceAction.fakeoutWarningFa.contains("صعودی")) ||
            (candidateDir == SignalDirection.SHORT && tech.priceAction.fakeoutWarningFa.contains("نزولی"))

        val severeMacroRiskOff = candidateDir == SignalDirection.LONG &&
            marketTrend != null &&
            marketTrend.totalCoinsEvaluated >= 20 &&
            marketTrend.score0To100 <= 30.0 &&
            rawScore100 < 68.0

        val marketRegimeFa = when {
            tech.priceAction.bosBodyConfirmed -> "شکست ساختاری با بدنه (BOS تاییدشده)"
            tech.squeezeRelease -> "رهاسازی فشردگی (Breakout)"
            tech.squeezeOn -> "فشردگی و انباشت (Squeeze)"
            kumoDeadChop -> "رنج مُرده داخل ابر کومو (تردید)"
            lowEfficiencyNoise || highChopTrap -> "بازار پرنویز و زیگزاگی (ER پایین / CHOP بالا)"
            deadChop -> "روند ضعیف و رنج فرسایشی (ADX پایین)"
            analogConflictTrap -> "هشدار الگوی تاریخی مشابه (سابقه برگشت در این نماد)"
            macdOpposingTrap -> "واگرایی/تضاد مومنتوم کوتاه‌مدت PPO"
            weakMomentumStallTrap -> "شتاب ضعیف و عدم انبساط روند"
            chikouBlockedTrap -> "چیکو-اسپن درگیر مقاومت/حمایت تاریخی"
            tkMisalignedTrap -> "عدم هم‌سویی تنکان و کیجون (نقض سانیاکو)"
            cmfConflictTrap -> "تضاد جریان پول هوشمند (CMF20 خلاف جهت)"
            superTrendConflict -> "تضاد با روند نوسانی SuperTrend"
            kijunHoverTrap -> "نوسان چسبیده به خط تعادل کیجون-سن"
            candleRejectionTrap -> "کندل ماشه خلاف جهت / ریجکت شدو"
            midRangeNoEdgeTrap -> "ناحیه میانی رنج (دور از لبه شکست)"
            climaxOverextended -> "اشباع حرکتی / ریسک بازگشت به میانگین"
            tech.adx14 >= 26.0 && tech.plusDi > tech.minusDi -> "روند پرقدرت صعودی"
            tech.adx14 >= 26.0 && tech.minusDi > tech.plusDi -> "روند پرقدرت نزولی"
            tech.atrPct >= 4.2 -> "نوسان بالا (High Volatility)"
            tech.adx14 < 15.0 -> "رنج و نوسان کم (Chop)"
            else -> "روند متعادل"
        }

        // Collect honest vetoes & machine-readable rejection codes
        val vetoes = mutableListOf<String>()
        val rejCodes = mutableListOf<String>()
        vetoes.addAll(genesis.riskVetoReasonsFa)
        if (genesis.riskVetoReasonsFa.isNotEmpty()) rejCodes.add("GENESIS_RISK_VETO")

        if (candidateDir == SignalDirection.NEUTRAL) {
            if (bullBrains > 0 && bearBrains > 0) {
                val activeLabel = if (histActive) "سه مغز" else "دو مغز فعال (تکنیکال و جنسیس)"
                vetoes.add("تضاد جهت بین $activeLabel (خرید=$bullBrains | فروش=$bearBrains)")
                rejCodes.add("BRAIN_DISAGREEMENT")
            } else if (histActive && (bullBrains == 2 || bearBrains == 2)) {
                vetoes.add("عدم اجماع کامل هر سه مغز (برای ورود مطمئن هم‌سویی ۳ مغز لازم است)")
                rejCodes.add("PARTIAL_BRAIN_CONSENSUS")
            } else if (!histActive && (bullBrains == 1 || bearBrains == 1)) {
                vetoes.add("عدم توافق ۲ از ۲ بین دو مغز فعال (تکنیکال ۵۰٪ و جنسیس ۵۰٪)")
                rejCodes.add("PARTIAL_BRAIN_CONSENSUS")
            } else {
                val modeTxt = if (histActive) "سه‌مغز" else "دومغز (۵۰/۵۰)"
                vetoes.add("امتیاز اجماع $modeTxt در ناحیه خنثی است (${"%.1f".format(rawScore100)}/100)")
                rejCodes.add("INSUFFICIENT_EDGE")
            }
        }
        if (lowEfficiencyNoise) {
            vetoes.add("کارایی روند پایین است (ER=${"%.2f".format(tech.priceAction.efficiencyRatio)})؛ بازار در فاز نویز و زیگزاگ است")
            rejCodes.add("LOW_EFFICIENCY_CHOP")
        }
        if (highChopTrap) {
            vetoes.add("شاخص آشفتگی بازار بالاست (CHOP=${"%.1f".format(tech.priceAction.choppinessIndex)})؛ ریسک رنج و استاپ‌هانت بالا")
            rejCodes.add("HIGH_CHOPPINESS")
        }
        if (analogConflictTrap) {
            vetoes.add("الگوهای تاریخی مشابه این نماد (${tech.analog.matchedCount} مورد) سابقه برگشت در خلاف این جهت دارند")
            rejCodes.add("HISTORICAL_ANALOG_CONFLICT")
        }
        if (macdOpposingTrap) {
            vetoes.add("شتاب درصدی PPO خلاف جهت سیگنال است؛ مومنتوم کوتاه‌مدت در حال چرخش است")
            rejCodes.add("PPO_MOMENTUM_CONFLICT")
        }
        if (weakMomentumStallTrap) {
            vetoes.add("شتاب انبساط روند کافی نیست (RSI=${"%.1f".format(tech.rsi14)} / شتاب ۳کندلی ضعیف)؛ ریسک بازگشت به رنج")
            rejCodes.add("WEAK_MOMENTUM")
        }
        if (ichimokuInvalidTrap) {
            vetoes.add("ایچیموکو دقیق (۹/۲۶/۵۲ با جابه‌جایی ۲۶) داده کافی ندارد؛ حداقل ۷۸ کندل بسته لازم است")
            rejCodes.add("ICHIMOKU_INSUFFICIENT_BARS")
        }
        if (chikouBlockedTrap) {
            vetoes.add("چیکو-اسپن ایچیموکو فضای باز ندارد (درگیر قیمت یا ابر تاریخی)؛ ورود ممنوع")
            rejCodes.add("CHIKOU_BLOCKED")
        }
        if (tkMisalignedTrap) {
            vetoes.add("چیدمان تنکان و کیجون هم‌جهت نیست (عدم تکمیل الگوی سه‌گانه ایچیموکو)")
            rejCodes.add("TK_MISALIGNED")
        }
        if (cmfConflictTrap) {
            vetoes.add("جریان پول هوشمند (CMF20=${"%+.2f".format(tech.cmf20)}) خلاف جهت معامله است؛ ریسک تله حجم")
            rejCodes.add("CMF_MONEYFLOW_CONFLICT")
        }
        if (superTrendConflict) {
            vetoes.add("سیگنال در خلاف جهت روند SuperTrend است؛ ورود پرریسک مسدود شد")
            rejCodes.add("SUPERTREND_CONFLICT")
        }
        if (kijunHoverTrap) {
            vetoes.add("قیمت هنوز از خط تعادل کیجون-سن فاصله مطمئن نگرفته است؛ منتظر خروج بمانید")
            rejCodes.add("KIJUN_MAGNET_TRAP")
        }
        if (candleRejectionTrap) {
            vetoes.add("کندل بسته اخیر با ریجکت خلاف جهت بسته شد؛ منتظر تایید بدنه کندل بعدی بمانید")
            rejCodes.add("CANDLE_REJECTION")
        }
        if (midRangeNoEdgeTrap) {
            vetoes.add("قیمت در میانه رنج و دور از لبه شکست ساختاری قرار دارد؛ ریسک برگشت بالا")
            rejCodes.add("MID_RANGE_NO_EDGE")
        }
        if (climaxOverextended) {
            vetoes.add("اشباع شدید حرکتی (فاصله زیاد از EMA20/کیجون)؛ منتظر پولبک بمانید")
            rejCodes.add("LATE_ENTRY_EXHAUSTION")
        }
        if (deadVolumeTrap) {
            vetoes.add("حجم معاملات بسیار ضعیف است (RVOL=${"%.2f".format(tech.rvol)}x)؛ ریسک تله نقدینگی بالا")
            rejCodes.add("LIQUIDITY_TRAP_LOW_RVOL")
        }
        if (deadChop) {
            vetoes.add("قدرت روند ضعیف است (ADX=${"%.1f".format(tech.adx14)} < 22)؛ ریسک فیک‌اوت و رنج بالا")
            rejCodes.add("LOW_ADX_CHOP")
        }
        if (kumoDeadChop) {
            vetoes.add("قیمت داخل ابر کومو (ناحیه تردید) است؛ تا خروج از ابر صبر کنید")
            rejCodes.add("INSIDE_KUMO_CLOUD")
        }
        if (opposingFakeout) {
            vetoes.add(tech.priceAction.fakeoutWarningFa)
            rejCodes.add("LIQUIDITY_SWEEP_FAKEOUT")
        }
        if (severeMacroRiskOff) {
            vetoes.add("نبض کل بازار در وضعیت ریسک‌گریز شدید است (${marketTrend.score0To100.toInt()}/100)؛ ریسک خرید بالا")
            rejCodes.add("MACRO_RISK_OFF")
        }
        if (strictHtfConflict) {
            vetoes.add("تضاد مستقیم با روند تایم‌فریم‌های بالاتر در دسترس (4h / 1d / 1w)")
            rejCodes.add("MTF_HTF_CONFLICT")
        } else if (htfNoTideConfirmation) {
            vetoes.add("عدم تایید روند تایم‌فریم بالاتر (${macroHtf.timeframe} خلاف جهت است؛ ورود خلاف قانون سه‌صفحه‌ای)")
            rejCodes.add("MTF_NO_TIDE")
        } else if (candidateDir != SignalDirection.NEUTRAL && mtfOppositeCount >= 2 && mtfAlignedCount < 2) {
            vetoes.add("عدم تایید کافی در تایم‌فریم‌های چندگانه (MTF)")
            rejCodes.add("MTF_DIVERGENCE")
        }
        val weakDataQualityVeto = genesis.riskVetoReasonsFa.any { it.contains("کیفیت داده OHLCV پایین") }
        if (weakDataQualityVeto) {
            rejCodes.add("WEAK_DATA_QUALITY")
        }
        if (genesis.qualityGateScore0To10 < 5.0) {
            vetoes.add("گیت کیفیت و سلامت جنسیس زیر حد مجاز است (${"%.1f".format(genesis.qualityGateScore0To10)}/10)")
            rejCodes.add("GENESIS_QUALITY_GATE")
        }
        if (news.highImpactEventRisk && candidateDir != SignalDirection.NEUTRAL && abs(rawScore100 - 50.0) < 20.0) {
            vetoes.add("ریسک خبر پرنوسان؛ برای ورود نیاز به اجماع قوی‌تر است")
            rejCodes.add("NEWS_EVENT_RISK")
        }

        // Estimate realistic win probability without letting unvalidated Historical outputs leak in
        val histProbForSide = if (histActive) {
            when (candidateDir) {
                SignalDirection.LONG -> historical.longProb.takeIf { it.isFinite() } ?: 0.50
                SignalDirection.SHORT -> historical.shortProb.takeIf { it.isFinite() } ?: 0.50
                SignalDirection.NEUTRAL -> 0.50
            }
        } else 0.50
        val edgeMag = abs(rawScore100 - 50.0) / 50.0
        val erBonus = if (tech.priceAction.efficiencyRatio >= 0.42 && tech.priceAction.choppinessIndex <= 44.0) 0.04 else 0.0
        val bosBonus = if (tech.priceAction.bosBodyConfirmed) 0.05 else 0.0
        val chikouBonus = if (!tech.ichimoku.valid) 0.0 else if (tech.ichimoku.chikouOpenSpace) 0.02 else -0.04
        val frontierBonus = if (dirClosePos >= 0.55 && distToBoundaryAtr <= 0.45 && signedRet3Atr >= 0.75) 0.04 else 0.0
        val volImpulseBonus = if (tech.rvol >= 1.25 && signedEma20DistAtr <= 2.60) 0.02 else 0.0
        val mtfProbAdj = if (mtfAvailable && mtfAgreementRatio.isFinite()) (mtfAgreementRatio - 0.5) * 0.08 else 0.0
        val winProbEst = IndicatorMath.clamp(
            0.42 + edgeMag * 0.21 + (if (histActive) (histProbForSide - 0.50) * 0.32 else 0.0) +
                mtfProbAdj + (if (htfFullConfluence) 0.03 else 0.0) +
                erBonus + bosBonus + chikouBonus + frontierBonus + volImpulseBonus -
                (if (opposingFakeout) 0.05 else 0.0),
            0.32,
            0.82
        )

        // Consensus blend adds uncalibrated heuristics on top of HistoricalBrain; it is NOT calibrated
        // until Consensus itself has an independent out-of-sample calibration evaluation.
        val isProbCalibrated = false
        val evBasisFa = when {
            !histActive -> "حالت دو مغز (۵۰٪ تکنیکال / ۵۰٪ جنسیس) — مدل تاریخی ${historical.timeframe.ifBlank { "فعال" }} بدون رأی (${historical.validationStatus})"
            historical.isProbabilityCalibrated -> "تخمین ترکیبی غیرکالیبره (فقط احتمال خام Historical کالیبره است)"
            else -> "تخمین تحلیلی غیرکالیبره (فیلتر کمکی EV)"
        }
        val rawProvisionalPlan = TechnicalBrainEngine.buildStructuralTradePlan(candidateDir, tech, winProbEst)
        val provisionalPlan = rawProvisionalPlan.copy(
            isProbabilityCalibrated = isProbCalibrated,
            evIsHeuristic = true,
            evBasisFa = evBasisFa
        )
        if (candidateDir != SignalDirection.NEUTRAL && provisionalPlan.evNetPct <= 0.05) {
            vetoes.add("ارزش انتظاری تخمینی (غیرکالیبره) پس از کارمزد منفی/ناچیز است (EV=${"%+.2f".format(provisionalPlan.evNetPct)}%)")
            rejCodes.add("NEGATIVE_EV")
        }

        val hasHardVeto = strictHtfConflict ||
            htfNoTideConfirmation ||
            lowEfficiencyNoise ||
            highChopTrap ||
            analogConflictTrap ||
            macdOpposingTrap ||
            weakMomentumStallTrap ||
            ichimokuInvalidTrap ||
            chikouBlockedTrap ||
            tkMisalignedTrap ||
            cmfConflictTrap ||
            superTrendConflict ||
            kijunHoverTrap ||
            candleRejectionTrap ||
            midRangeNoEdgeTrap ||
            climaxOverextended ||
            deadVolumeTrap ||
            deadChop ||
            kumoDeadChop ||
            opposingFakeout ||
            weakDataQualityVeto ||
            genesis.qualityGateScore0To10 < 5.0 ||
            (candidateDir != SignalDirection.NEUTRAL && provisionalPlan.evNetPct <= 0.05) ||
            (mtfOppositeCount >= 2 && mtfAlignedCount < 2) ||
            genesis.riskVetoReasonsFa.size >= 2

        val finalDirection = if (candidateDir != SignalDirection.NEUTRAL && !hasHardVeto) candidateDir else SignalDirection.NEUTRAL
        val finalPlan = if (finalDirection == candidateDir) provisionalPlan
        else TechnicalBrainEngine.buildStructuralTradePlan(SignalDirection.NEUTRAL, tech, winProbEst)
            .copy(
                isProbabilityCalibrated = isProbCalibrated,
                evIsHeuristic = true,
                evBasisFa = evBasisFa
            )

        val histConfSafe = if (histActive && historical.confidence.isFinite()) historical.confidence else 0.0
        val avgBrainConf = (tech.confidence * wTech) + (genesis.confidence * wGenesis) + (histConfSafe * wHist)
        val mtfConfFactor = if (mtfAvailable && mtfAgreementRatio.isFinite()) (0.72 + 0.28 * mtfAgreementRatio) else 0.72
        val confidence = IndicatorMath.clamp(
            avgBrainConf * mtfConfFactor +
                (if (htfFullConfluence) 4.5 else 0.0) +
                (if (tech.priceAction.bosBodyConfirmed) 4.0 else 0.0) +
                (if (dirClosePos >= 0.55 && distToBoundaryAtr <= 0.45 && signedRet3Atr >= 0.65) 3.5 else 0.0) -
                vetoes.size * 6.0,
            15.0,
            95.0
        )

        val requiredUnanimous = if (histActive) 3 else 2
        val notLateChase = !adxExhaustedTrap && (signedEma20DistAtr <= 2.45 || tech.priceAction.efficiencyRatio >= 0.60)
        val strongMtfOk = mtfAvailable && mtfAgreementRatio.isFinite() && mtfAgreementRatio >= 0.70
        val verdict = when (finalDirection) {
            SignalDirection.LONG -> when {
                rawScore100 >= 70.0 && bullBrains == requiredUnanimous && strongMtfOk && confidence >= 68.0 &&
                    notLateChase && tech.priceAction.efficiencyRatio >= 0.38 -> SignalVerdict.STRONG_BUY
                else -> SignalVerdict.BUY
            }
            SignalDirection.SHORT -> when {
                rawScore100 <= 30.0 && bearBrains == requiredUnanimous && strongMtfOk && confidence >= 68.0 &&
                    notLateChase && tech.priceAction.efficiencyRatio >= 0.38 -> SignalVerdict.STRONG_SELL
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

        val brainDescFa = if (histActive) "هر سه مغز" else "دو مغز فعال (تکنیکال ۵۰٪ + جنسیس ۵۰٪)"
        val summaryFa = when (verdict) {
            SignalVerdict.STRONG_BUY -> "اجماع قدرتمند $brainDescFa به همراه تایید تایم‌فریم‌های بالاتر و ارزش انتظاری مثبت برای خرید."
            SignalVerdict.BUY -> "برتری ساختار صعودی با تایید $brainDescFa، گیت کیفیت سالم و نسبت ریسک به ریوارد مطلوب."
            SignalVerdict.STRONG_SELL -> "اجماع قدرتمند نزولی $brainDescFa همراه با هم‌سویی تایم‌فریم‌های بالاتر و ارزش انتظاری مثبت."
            SignalVerdict.SELL -> "برتری فشار فروش و ساختار نزولی با تایید $brainDescFa و گیت کیفیت سالم."
            SignalVerdict.WAIT -> vetoes.firstOrNull() ?: "شرایط ورود پرریسک یا خنثی است؛ بهترین اقدام در حال حاضر صبر است."
        }

        val calStatusFa = evBasisFa
        val activeBrainCount = if (histActive) 3 else 2
        val directionalConflict = bullBrains > 0 && bearBrains > 0
        val insufficientCoreData = tech.engines.isEmpty() || genesis.availableLessonCount == 0
        val consensusStatus = when {
            insufficientCoreData -> ConsensusStatus.INSUFFICIENT_DATA
            directionalConflict -> ConsensusStatus.DIRECTIONAL_CONFLICT
            finalDirection != SignalDirection.NEUTRAL &&
                ((histActive && (bullBrains == 3 || bearBrains == 3)) || (!histActive && (bullBrains == 2 || bearBrains == 2))) ->
                ConsensusStatus.FULL_CONFLUENCE
            finalDirection != SignalDirection.NEUTRAL &&
                (bullBrains == 2 || bearBrains == 2) ->
                ConsensusStatus.PARTIAL_CONFLUENCE
            (bullBrains > 0 && bearBrains == 0) || (bearBrains > 0 && bullBrains == 0) ->
                ConsensusStatus.PARTIAL_CONFLUENCE
            else -> ConsensusStatus.NEUTRAL_RANGE
        }

        val techQualityScore = IndicatorMath.clamp(
            (if (tech.ema200Valid) 4.0 else 2.0) +
                (if (tech.ichimoku.valid) 3.0 else 1.0) +
                (if (tech.analog.matchedCount >= 3) 3.0 else 1.5),
            0.0, 10.0
        )
        val genesisQualityScore = genesis.qualityGateScore0To10.takeIf { it.isFinite() } ?: Double.NaN
        val histQualityScore = if (histActive) {
            IndicatorMath.clamp(
                (if (historical.ema200Available) 5.0 else 2.5) +
                    (if (historical.btcAligned) 3.0 else 0.0) +
                    (if (historical.isProbabilityCalibrated) 2.0 else 0.5),
                0.0, 10.0
            )
        } else {
            Double.NaN
        }
        val weightRationaleFa = if (histActive) {
            "وزن‌های فعال سه‌مغز: تکنیکال ۳۵٪ | جنسیس ۳۵٪ | تاریخی ۳۰٪ (معتبر روی ${historical.timeframe})"
        } else {
            "وزن‌های فعال دومغز ($activeBrainCount مغز): تکنیکال ۵۰٪ | جنسیس ۵۰٪ | تاریخی ۰٪ (حذف به‌دلیل ${historical.validationStatus})"
        }

        val consensus = UnifiedConsensus(
            verdict = verdict,
            direction = finalDirection,
            unifiedScore0To100 = rawScore100,
            confidence0To100 = confidence,
            signalGrade = grade,
            technicalWeight = wTech,
            genesisWeight = wGenesis,
            historicalWeight = wHist,
            mtfAgreementRatio = mtfAgreementRatio,
            vetoReasonsFa = vetoes,
            summaryFa = summaryFa,
            marketRegimeFa = marketRegimeFa,
            isProbabilityCalibrated = isProbCalibrated,
            calibrationStatusFa = calStatusFa,
            rejectionCodes = rejCodes.distinct(),
            mtfAvailableCount = validMtf.size,
            consensusStatus = consensusStatus,
            technicalQualityScore = techQualityScore,
            genesisQualityScore = genesisQualityScore,
            historicalQualityScore = histQualityScore,
            weightRationaleFa = weightRationaleFa,
            participatingBrains = buildList {
                add("TECHNICAL")
                add("GENESIS")
                if (histActive) add("HISTORICAL")
            },
            unavailableBrains = buildList {
                if (!histActive) add("HISTORICAL")
            },
            brainDirections = mapOf(
                "TECHNICAL" to tech.direction,
                "GENESIS" to genesis.direction,
                "HISTORICAL" to historical.direction
            ),
            brainStatuses = mapOf(
                "TECHNICAL" to "VALID",
                "GENESIS" to "VALID",
                "HISTORICAL" to (if (histActive) "VALIDATED_PURGED_OOS" else historical.validationStatus)
            )
        )
        return consensus to finalPlan
    }

    data class TechGenesisOverlapReport(
        val sampleCount: Int,
        val pearsonCorrelation: Double,
        val directionAgreementRatio: Double,
        val sharedEngineLessonCount: Int,
        val totalGenesisLessons: Int,
        val nominalCombinedWeightPct: Double,
        val summaryFa: String
    )

    private val GENESIS_ENGINE_REUSE_LESSON_IDS = setOf(
        9, 10, 11, 12, 14, 15, 16, 17, 18, 19, 20, 21, 22, 26, 33, 35
    )

    /**
     * Quantifies redundancy between TechnicalBrainEngine (35% nominal) and Genesis64Engine (35% nominal)
     * across sliding historical prefixes (zero lookahead).
     */
    fun analyzeTechGenesisOverlap(
        closedBars: List<com.stormsignal.app.domain.model.Candle>,
        timeframe: String = "4h",
        symbol: String = "ANALYSIS",
        warmupBars: Int = 80,
        stepBars: Int = 3
    ): TechGenesisOverlapReport {
        val techScores = mutableListOf<Double>()
        val genScores = mutableListOf<Double>()
        var sameDir = 0
        var i = warmupBars
        val emptyNews = NewsSnapshot(emptyList(), 50, "خنثی", 0.0, false, "NONE", 0L)
        while (i < closedBars.size) {
            val prefix = closedBars.subList(0, i + 1)
            val tech = TechnicalBrainEngine.analyze(prefix)
            val contract = com.stormsignal.app.domain.model.DataContract(
                source = "OVERLAP_AUDIT",
                interval = timeframe,
                rawBars = prefix.size,
                closedBarsCount = prefix.size,
                droppedFormingBar = false,
                missingBars = 0,
                monotonicOk = true,
                integrityScore = 1.0,
                fetchedAtMs = prefix.last().timeSec * 1000L
            )
            val gen = Genesis64Engine.evaluate(prefix, tech, contract, emptyList(), emptyNews, prefix)
            if (tech.score0To100.isFinite() && gen.directionalScore0To100.isFinite()) {
                techScores.add(tech.score0To100)
                genScores.add(gen.directionalScore0To100)
                if (tech.direction == gen.direction) sameDir++
            }
            i += stepBars.coerceAtLeast(1)
        }
        val n = techScores.size
        val pearson = if (n >= 3) {
            val mx = techScores.average()
            val my = genScores.average()
            var num = 0.0
            var dx = 0.0
            var dy = 0.0
            for (k in 0 until n) {
                val a = techScores[k] - mx
                val b = genScores[k] - my
                num += a * b
                dx += a * a
                dy += b * b
            }
            val denom = kotlin.math.sqrt(dx * dy)
            if (denom > 1e-12) (num / denom).coerceIn(-1.0, 1.0) else 0.0
        } else Double.NaN
        val agree = if (n > 0) sameDir.toDouble() / n.toDouble() else Double.NaN
        val sharedCount = GENESIS_ENGINE_REUSE_LESSON_IDS.size
        val summary = "همبستگی پیرسون Technical و Genesis روی $n نمونه: r=${if (pearson.isFinite()) "%.2f".format(pearson) else "N/A"} | توافق جهت: ${if (agree.isFinite()) "${(agree * 100).toInt()}%" else "N/A"} | اشتراک موتور: $sharedCount از ۶۴ درس (وزن اسمی ترکیبی ۷۰٪)"
        return TechGenesisOverlapReport(
            sampleCount = n,
            pearsonCorrelation = pearson,
            directionAgreementRatio = agree,
            sharedEngineLessonCount = sharedCount,
            totalGenesisLessons = 64,
            nominalCombinedWeightPct = (W_TECH + W_GENESIS) * 100.0,
            summaryFa = summary
        )
    }

    /**
     * Coordinator entry point integrating optional Radar candidate, MTF decision,
     * UTC-aligned BTC summary, and 3-stage RiskPlanBuilder while emitting real MarketModels contracts.
     */
    fun decide(
        symbol: String,
        interval: String,
        contract: DataContract,
        tech: TechnicalBrainResult,
        genesis: Genesis64Result,
        historical: HistoricalBrainResult,
        radarCandidate: RadarCandidate?,
        mtfAlignments: List<TimeframeAlignment>,
        news: NewsSnapshot,
        marketTrend: MarketTrendPulse? = null,
        mtfDecision: MultiTimeframeDecision? = null,
        btcAlignment: BtcAlignmentSummary? = null,
        exchange: String? = null,
        marketTier: String = "MID",
        forceBoostedProfile45: Boolean = false,
        modelsAreChampion: Boolean = false
    ): Pair<UnifiedConsensus, TradePlan> {
        val normTf = StormRegistries.normalizeTimeframe(interval, defaultTf = "4h")
        val techActive = !tech.insufficientData && tech.score0To100.isFinite()
        val genActive = genesis.directionalScore0To100.isFinite()
        val histActive = historical.isParticipatingInConsensus &&
            historical.score0To10.isFinite() &&
            historical.score0To100.isFinite()
        val histValidated = histActive && historical.validationStatus == "VALIDATED_PURGED_OOS"

        val radarValidated = radarCandidate?.radarModelValidated == true
        val radarActive = radarCandidate != null && radarCandidate.unifiedScore.isFinite()

        val resolved = resolveModelWeights(
            techActive = techActive,
            genActive = genActive,
            histActive = histActive,
            radarActive = radarActive,
            histValidated = histValidated,
            radarValidated = radarValidated,
            isChampionEligible = modelsAreChampion,
            forceBoostedProfile45 = forceBoostedProfile45
        )
        val wTech = resolved.technicalWeight
        val wGen = resolved.genesisWeight
        val wHist = resolved.historicalWeight
        val radarWeightRaw = resolved.radarWeight
        val weightSum = wTech + wGen + wHist + radarWeightRaw

        val techNorm = if (techActive) tech.score0To100 else 50.0
        val genNorm = if (genActive) genesis.directionalScore0To100 else 50.0
        val histNorm = if (histActive) (historical.score0To10 * 10.0).coerceIn(2.0, 98.0) else 50.0
        val radarNorm = if (radarCandidate != null && radarWeightRaw > 0.0) {
            if (radarCandidate.direction == SignalDirection.SHORT) 100.0 - radarCandidate.unifiedScore
            else radarCandidate.unifiedScore
        } else 50.0

        val unifiedScore = if (weightSum > 1e-9) {
            StrictIndicatorMath.clampOrNull(
                (techNorm * wTech + genNorm * wGen + histNorm * wHist + radarNorm * radarWeightRaw) / weightSum,
                2.0,
                98.0
            ) ?: 50.0
        } else {
            50.0
        }

        val votes = buildList {
            if (techActive) add(tech.direction)
            if (genActive) add(genesis.direction)
            if (histActive) add(historical.direction)
        }
        val longVotes = votes.count { it == SignalDirection.LONG }
        val shortVotes = votes.count { it == SignalDirection.SHORT }

        val hardDataBlock = contract.insufficientData ||
            !tech.atrValid ||
            !tech.atr14.isFinite() ||
            tech.atr14 <= 0.0
        val mtfConflict = mtfDecision?.conflictsFa?.isNotEmpty() == true
        val btcConflict = btcAlignment?.status == "CONFLICT"

        val candidateDir = when {
            hardDataBlock -> SignalDirection.NEUTRAL
            unifiedScore >= 57.5 && longVotes > shortVotes && genesis.qualityGateScore0To10 >= 4.5 -> SignalDirection.LONG
            unifiedScore <= 42.5 && shortVotes > longVotes && genesis.qualityGateScore0To10 >= 4.5 -> SignalDirection.SHORT
            else -> SignalDirection.NEUTRAL
        }

        val gateReasons = mutableListOf<String>()
        val rejCodes = mutableListOf<String>()
        if (hardDataBlock) {
            gateReasons.add("داده OHLCV یا ATR برای تصمیم‌گیری کافی نیست")
            rejCodes.add("INSUFFICIENT_DATA_OR_ATR")
        }
        if (!histActive) {
            gateReasons.add("مغز تاریخی در حالت غیرفعال/نامعتبر است (وزن ۰٪)")
            rejCodes.add("HISTORICAL_INACTIVE")
        }
        if (radarCandidate != null && !radarValidated) {
            gateReasons.add("مدل رادار اعتبارسنجی‌نشده است (سقف وزن ≤۱۰٪)")
        }
        if (genesis.riskVetoReasonsFa.isNotEmpty()) {
            gateReasons.addAll(genesis.riskVetoReasonsFa)
            rejCodes.add("GENESIS_RISK_VETO")
        }
        if (news.highImpactEventRisk) {
            gateReasons.add("هشدار رویداد خبری پرنوسان")
            rejCodes.add("HIGH_IMPACT_NEWS")
        }
        if (mtfConflict) {
            gateReasons.addAll(mtfDecision?.conflictsFa.orEmpty())
            rejCodes.add("MTF_CONFLICT")
        }
        if (btcConflict) {
            gateReasons.add("تضاد کوتاه‌مدت با روند مرجع BTC")
            rejCodes.add("BTC_CONFLICT")
        }

        val availMtf = mtfAlignments.filter { it.available }
        val alignedMtfCount = if (candidateDir != SignalDirection.NEUTRAL) {
            availMtf.count { it.direction == candidateDir }
        } else 0
        val mtfRatio = if (availMtf.isNotEmpty()) {
            alignedMtfCount.toDouble() / availMtf.size.toDouble()
        } else Double.NaN

        val voteRatio = if (votes.isNotEmpty()) max(longVotes, shortVotes).toDouble() / votes.size.toDouble() else 0.0
        val baseConf = tech.confidence * 0.42 +
            genesis.confidence * 0.38 +
            (if (histActive) historical.confidence * 0.20 else 0.0)
        val penaltyFactor = (1.0 -
            (if (mtfConflict) 0.12 else 0.0) -
            (if (btcConflict) 0.10 else 0.0) -
            (if (hardDataBlock) 0.45 else 0.0))
            .coerceIn(0.25, 1.0)
        val confidence100 = StrictIndicatorMath.clampOrNull(baseConf * penaltyFactor, 5.0, 96.0) ?: 50.0

        val verdict = when {
            candidateDir == SignalDirection.LONG && unifiedScore >= 72.0 && confidence100 >= 68.0 -> SignalVerdict.STRONG_BUY
            candidateDir == SignalDirection.LONG -> SignalVerdict.BUY
            candidateDir == SignalDirection.SHORT && unifiedScore <= 28.0 && confidence100 >= 68.0 -> SignalVerdict.STRONG_SELL
            candidateDir == SignalDirection.SHORT -> SignalVerdict.SELL
            else -> SignalVerdict.WAIT
        }
        val grade = when {
            verdict == SignalVerdict.STRONG_BUY || verdict == SignalVerdict.STRONG_SELL -> "A+"
            verdict == SignalVerdict.BUY || verdict == SignalVerdict.SELL -> if (confidence100 >= 65.0) "A" else "B"
            else -> "WAIT"
        }
        val consensusStatus = when {
            hardDataBlock -> ConsensusStatus.INSUFFICIENT_DATA
            longVotes > 0 && shortVotes > 0 -> ConsensusStatus.DIRECTIONAL_CONFLICT
            candidateDir != SignalDirection.NEUTRAL && voteRatio >= 0.99 -> ConsensusStatus.FULL_CONFLUENCE
            candidateDir != SignalDirection.NEUTRAL -> ConsensusStatus.PARTIAL_CONFLUENCE
            else -> ConsensusStatus.NEUTRAL_RANGE
        }

        val winProbEst = when (candidateDir) {
            SignalDirection.LONG, SignalDirection.SHORT -> StrictIndicatorMath.clampOrNull(
                0.48 + (abs(unifiedScore - 50.0) / 50.0) * 0.20 + voteRatio * 0.08 -
                    (if (mtfConflict) 0.05 else 0.0) - (if (btcConflict) 0.04 else 0.0),
                0.35,
                0.72
            ) ?: 0.50
            SignalDirection.NEUTRAL -> 0.50
        }

        val participatingBrains = buildList {
            if (techActive) add("TECHNICAL")
            if (genActive) add("GENESIS")
            if (histActive) add("HISTORICAL")
            if (radarCandidate != null && radarWeightRaw > 0.0) add("RADAR")
        }
        val unavailableBrains = buildList {
            if (!techActive) add("TECHNICAL")
            if (!genActive) add("GENESIS")
            if (!histActive) add("HISTORICAL")
        }

        val summaryFa = buildString {
            append("اجماع سه‌مغزه ($normTf · $symbol): ")
            when (candidateDir) {
                SignalDirection.LONG -> append("خرید / LONG")
                SignalDirection.SHORT -> append("فروش / SHORT")
                SignalDirection.NEUTRAL -> append("انتظار / صبر")
            }
            append(" · امتیاز ${"%.1f".format(Locale.US, unifiedScore)}/100")
            append(" · اطمینان ${"%.0f".format(Locale.US, confidence100)}٪")
            if (alignedMtfCount > 0) append(" · MTF هم‌جهت: $alignedMtfCount")
            marketTrend?.regimeLabelFa?.takeIf { it.isNotBlank() }?.let { append(" · بازار: $it") }
            if (gateReasons.isNotEmpty()) append(" · هشدار: ${gateReasons.first()}")
        }

        val consensus = UnifiedConsensus(
            verdict = verdict,
            direction = candidateDir,
            unifiedScore0To100 = unifiedScore,
            confidence0To100 = confidence100,
            signalGrade = grade,
            technicalWeight = wTech,
            genesisWeight = wGen,
            historicalWeight = wHist,
            mtfAgreementRatio = mtfRatio,
            vetoReasonsFa = gateReasons.distinct(),
            summaryFa = summaryFa,
            marketRegimeFa = marketTrend?.regimeLabelFa.orEmpty(),
            isProbabilityCalibrated = false,
            calibrationStatusFa = "تخمین تحلیلی غیرکالیبره",
            rejectionCodes = rejCodes.distinct(),
            mtfAvailableCount = availMtf.size,
            consensusStatus = consensusStatus,
            technicalQualityScore = if (techActive) tech.score0To100 else Double.NaN,
            genesisQualityScore = if (genActive) genesis.qualityGateScore0To10 * 10.0 else Double.NaN,
            historicalQualityScore = if (histActive) historical.score0To10 * 10.0 else Double.NaN,
            weightRationaleFa = "پروفایل ${resolved.profile.name}: Tech+Gen=${kotlin.math.round((wTech + wGen) * 100).toInt()}% (Tech=${kotlin.math.round(wTech * 100).toInt()}% · Gen=${kotlin.math.round(wGen * 100).toInt()}%) · Hist=${kotlin.math.round(wHist * 100).toInt()}% · Radar=${kotlin.math.round(radarWeightRaw * 100).toInt()}% (جمع مدل‌ها=${kotlin.math.round((wHist + radarWeightRaw) * 100).toInt()}%)",
            participatingBrains = participatingBrains,
            unavailableBrains = unavailableBrains,
            brainDirections = buildMap {
                if (techActive) put("TECHNICAL", tech.direction)
                if (genActive) put("GENESIS", genesis.direction)
                if (histActive) put("HISTORICAL", historical.direction)
                if (radarCandidate != null && radarActive) put("RADAR", radarCandidate.direction)
            },
            brainStatuses = mapOf(
                "TECHNICAL" to if (techActive) "ACTIVE" else "UNAVAILABLE",
                "GENESIS" to if (genActive) "ACTIVE" else "UNAVAILABLE",
                "HISTORICAL" to if (histActive) (if (histValidated) "VALIDATED" else "ACTIVE_UNVALIDATED") else historical.validationStatus,
                "RADAR" to when {
                    radarCandidate == null -> "ABSENT"
                    !radarActive -> "INVALID_FAIL_CLOSED"
                    resolved.profile == ModelWeightProfile.CHAMPION_45 -> "ACTIVE_PROFILE_45"
                    radarValidated -> "VALIDATED_PROFILE_25"
                    else -> "UNVALIDATED_CAPPED_8PCT"
                }
            )
        )

        val plan = RiskPlanBuilder.build(
            side = candidateDir,
            tech = tech,
            winProbEst = winProbEst,
            interval = normTf,
            exchange = exchange,
            marketTier = marketTier
        )

        return consensus to plan
    }
}

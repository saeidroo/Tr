package com.stormsignal.app.domain.model

enum class IndicatorValidityStatus(val labelFa: String) {
    VALID("معتبر"),
    INSUFFICIENT_BARS("کمبود کندل"),
    INVALID_INPUT("داده نامعتبر"),
    ZERO_DENOMINATOR("مخرج صفر / بدون حجم")
}

data class IndicatorReading<T>(
    val value: T?,
    val status: IndicatorValidityStatus,
    val minRequiredBars: Int,
    val actualBars: Int,
    val note: String = ""
) {
    val isValid: Boolean get() = status == IndicatorValidityStatus.VALID && value != null
}

enum class TechnicalDirection(val labelFa: String) {
    LONG("صعودی (LONG)"),
    SHORT("نزولی (SHORT)"),
    NEUTRAL("خنثی (NEUTRAL)"),
    INSUFFICIENT_DATA("داده ناکافی (INSUFFICIENT_DATA)");

    fun toLegacySignalDirection(): SignalDirection = when (this) {
        LONG -> SignalDirection.LONG
        SHORT -> SignalDirection.SHORT
        NEUTRAL, INSUFFICIENT_DATA -> SignalDirection.NEUTRAL
    }
}

enum class TrendRegime(val labelFa: String) {
    STRONG_BULLISH("صعودی قوی"),
    BULLISH("صعودی"),
    WEAK_BULLISH("صعودی ضعیف"),
    SIDEWAYS("خنثی / رنج"),
    WEAK_BEARISH("نزولی ضعیف"),
    BEARISH("نزولی"),
    STRONG_BEARISH("نزولی قوی"),
    HIGH_VOLATILITY("نوسان بالا"),
    LOW_VOLATILITY("نوسان پایین / فشرده"),
    TREND_TRANSITION("در حال تغییر روند"),
    INSUFFICIENT_DATA("داده ناکافی")
}

enum class PumpDumpPhase(val labelFa: String, val isPumpSide: Boolean, val isOverextendedRisk: Boolean = false) {
    ACCUMULATION("انباشت (Accumulation)", true),
    PRE_PUMP("پیش‌پامپ (Pre-Pump)", true),
    BREAKOUT("شکست صعودی (Breakout)", true),
    ACTIVE_PUMP("پامپ فعال (Active Pump)", true),
    OVEREXTENDED("کشیدگی بیش از حد (Overextended)", true, true),
    DISTRIBUTION("توزیع (Distribution)", false),
    PRE_DUMP("پیش‌دامپ (Pre-Dump)", false),
    BREAKDOWN("شکست نزولی (Breakdown)", false),
    ACTIVE_DUMP("دامپ فعال (Active Dump)", false),
    OVERSOLD("فروش بیش از حد (Oversold)", false, true),
    ACCUMULATION_RISK("ریسک انباشت معکوس", false, true),
    REVERSAL_RISK("ریسک برگشت (Reversal Risk)", false, true),
    NEUTRAL("تعادل / بدون فاز فعال", false),
    INSUFFICIENT_DATA("داده ناکافی", false)
}

enum class MtfDecisionStatus(val labelFa: String) {
    CONFIRMED("تاییدشده (CONFIRMED)"),
    EARLY_WATCH("رصد اولیه (EARLY_WATCH)"),
    WAIT_CONFLICT("صبر / تعارض تایم‌فریم (WAIT_CONFLICT)"),
    REJECTED("ردشده (REJECTED)"),
    INSUFFICIENT_DATA("داده ناکافی (INSUFFICIENT_DATA)")
}

enum class TimeframeRole(val labelFa: String) {
    ENTRY_TIMING("زمان‌بندی دقیق ورود"),
    SHORT_TERM_CONFIRM("تایید ساختار کوتاه‌مدت"),
    OPPORTUNITY_DISCOVERY("کشف فرصت اصلی"),
    TREND_CONFIRMATION("تایید روند و اعتبار"),
    MACRO_CONTEXT("روند کلان و محدوده‌های مهم")
}

enum class EntryMethod(val labelFa: String) {
    BREAKOUT("ورود شکست (Breakout)"),
    RETEST("ورود پولبک تاییدی (Retest)"),
    PULLBACK("ورود اصلاحی (Pullback)"),
    NONE("بدون روش ورود فعال")
}

enum class EntryReadinessStatus(val labelFa: String) {
    READY("آماده ورود (READY)"),
    WAITING("در انتظار شرط (WAITING)"),
    INVALIDATED("ابطال‌شده (INVALIDATED)"),
    EXPIRED("منقضی‌شده (EXPIRED)"),
    INSUFFICIENT_DATA("داده ناکافی (INSUFFICIENT_DATA)")
}

enum class DataQualityStatus(val labelFa: String) {
    HIGH("کیفیت بالا"),
    MODERATE("کیفیت متوسط"),
    DEGRADED("کیفیت کاهش‌یافته"),
    INSUFFICIENT_DATA("داده ناکافی")
}

data class PillarEvaluation(
    val id: String,
    val nameFa: String,
    val weight: Double,
    val score0To10: Double?,
    val signedSignal: Double?,
    val validity: IndicatorValidityStatus,
    val direction: TechnicalDirection,
    val coveragePct: Double,
    val weightContribution: Double,
    val evidenceFa: List<String>,
    val weaknessesFa: List<String>
)

enum class PriceActionEventType(val labelFa: String, val shortLabel: String) {
    HH("سقف بالاتر (HH)", "HH"),
    HL("کف بالاتر (HL)", "HL"),
    LH("سقف پایین‌تر (LH)", "LH"),
    LL("کف پایین‌تر (LL)", "LL"),
    BULLISH_BOS("شکست ساختار صعودی (BOS)", "BOS↑"),
    BEARISH_BOS("شکست ساختار نزولی (BOS)", "BOS↓"),
    BULLISH_CHOCH("تغییر کاراکتر صعودی (CHoCH)", "CHoCH↑"),
    BEARISH_CHOCH("تغییر کاراکتر نزولی (CHoCH)", "CHoCH↓"),
    BULLISH_MSS("تغییر ساختار قوی صعودی (MSS)", "MSS↑"),
    BEARISH_MSS("تغییر ساختار قوی نزولی (MSS)", "MSS↓"),
    BULLISH_BREAKOUT("شکست مقاومتی (Breakout)", "BO↑"),
    BEARISH_BREAKDOWN("شکست حمایتی (Breakdown)", "BD↓"),
    FAILED_BULL_BREAKOUT("شکست صعودی ناموفق", "FBO↑"),
    FAILED_BEAR_BREAKDOWN("شکست نزولی ناموفق", "FBD↓"),
    BULLISH_SWEEP("جاروی نقدینگی کف (Sweep)", "SWP↑"),
    BEARISH_SWEEP("جاروی نقدینگی سقف (Sweep)", "SWP↓"),
    EQH("سقف‌های برابر نقدینگی (EQH)", "EQH"),
    EQL("کف‌های برابر نقدینگی (EQL)", "EQL"),
    SUPPORT_ZONE("ناحیه حمایتی", "SUP"),
    RESISTANCE_ZONE("ناحیه مقاومتی", "RES"),
    SR_FLIP_BULL("تبدیل مقاومت به حمایت", "FLIP↑"),
    SR_FLIP_BEAR("تبدیل حمایت به مقاومت", "FLIP↓"),
    BULLISH_RETEST("پولبک تاییدی صعودی (Retest)", "RT↑"),
    BEARISH_RETEST("پولبک تاییدی نزولی (Retest)", "RT↓"),
    BULLISH_PULLBACK("اصلاح روند صعودی (Pullback)", "PB↑"),
    BEARISH_PULLBACK("اصلاح روند نزولی (Pullback)", "PB↓"),
    BULLISH_PIN_BAR("پین‌بار صعودی", "PIN↑"),
    BEARISH_PIN_BAR("پین‌بار نزولی", "PIN↓"),
    BULLISH_ENGULFING("انگلفینگ صعودی", "ENG↑"),
    BEARISH_ENGULFING("انگلفینگ نزولی", "ENG↓"),
    BULLISH_FAKEY("تله فیکی صعودی (Fakey)", "FKY↑"),
    BEARISH_FAKEY("تله فیکی نزولی (Fakey)", "FKY↓"),
    INSIDE_BAR("کندل فشرده (Inside Bar)", "IB")
}

enum class EventConfirmationStatus(val labelFa: String) {
    DETECTED("شناسایی‌شده"),
    CONFIRMED("تاییدشده"),
    INVALIDATED("ابطال‌شده")
}

enum class VolumeConfirmationStatus(val labelFa: String) {
    VOLUME_CONFIRMED("تایید‌شده با حجم"),
    VOLUME_UNCONFIRMED("بدون تایید حجم"),
    VOLUME_UNAVAILABLE("حجم ناموجود")
}

enum class EventInvalidationStatus(val labelFa: String) {
    ACTIVE("فعال"),
    MITIGATED("استفاده‌شده / بازگشت"),
    BROKEN("شکسته‌شده"),
    INVALIDATED("ابطال‌شده")
}

data class PriceActionEvent(
    val eventId: String,
    val eventType: PriceActionEventType,
    val direction: TechnicalDirection,
    val startCandleIndex: Int,
    val confirmationCandleIndex: Int,
    val timestampSec: Long,
    val priceLevel: Double,
    val zoneHigh: Double? = null,
    val zoneLow: Double? = null,
    val confirmationStatus: EventConfirmationStatus,
    val volumeConfirmationStatus: VolumeConfirmationStatus,
    val invalidationStatus: EventInvalidationStatus,
    val sourceTimeframe: String,
    val touchCount: Int = 1,
    val labelFa: String = eventType.labelFa,
    val detailFa: String = ""
)

data class StrictIchimokuSnapshot(
    val valid: Boolean,
    val status: IndicatorValidityStatus,
    val minRequiredBars: Int = 78,
    val actualBars: Int = 0,
    val tenkan: Double? = null,
    val kijun: Double? = null,
    val spanA: Double? = null,
    val spanB: Double? = null,
    val futureSpanA: Double? = null,
    val futureSpanB: Double? = null,
    val cloudTop: Double? = null,
    val cloudBot: Double? = null,
    val priceVsCloud: String = "UNKNOWN",
    val tkCrossQualityFa: String = "نامعتبر / داده ناکافی",
    val freshBullTkCross: Boolean = false,
    val freshBearTkCross: Boolean = false,
    val futureCloudBullish: Boolean? = null,
    val bullKumoTwist: Boolean = false,
    val bearKumoTwist: Boolean = false,
    val freshBullBreakout: Boolean = false,
    val freshBearBreakout: Boolean = false,
    val cloudThicknessAtr: Double? = null,
    val chikouValid: Boolean = false,
    val chikouOpenSpace: Boolean? = null,
    val kijunDistAtr: Double? = null,
    val flatKijunMagnet: Boolean = false,
    val signedSignal: Double? = null,
    val summaryFa: String = "داده کافی برای ایچیموکو دقیق (9/26/52 با جابه‌جایی 26) موجود نیست.",
    val currentCloudValid: Boolean = valid,
    val futureCloudValid: Boolean = valid && futureSpanA != null && futureSpanB != null,
    val displacement: Int = 26
)

data class StrictPriceActionSnapshot(
    val valid: Boolean,
    val status: IndicatorValidityStatus,
    val structureStateFa: String = "نامشخص",
    val hhHlState: String = "UNKNOWN", // HH_HL, LH_LL, RANGE, UNKNOWN
    val bosState: String = "NONE", // BULLISH_BOS, BEARISH_BOS, NONE
    val chochState: String = "NONE", // BULLISH_CHOCH, BEARISH_CHOCH, NONE
    val mssState: String = "NONE", // BULLISH_MSS, BEARISH_MSS, NONE
    val breakoutState: String = "NONE", // BULLISH_BREAKOUT, BEARISH_BREAKDOWN, NONE
    val retestState: String = "NONE", // BULLISH_RETEST, BEARISH_RETEST, NONE
    val pullbackState: String = "NONE", // BULLISH_PULLBACK, BEARISH_PULLBACK, NONE
    val failedBreakout: String = "NONE", // FAILED_BULL_BREAKOUT, FAILED_BEAR_BREAKDOWN, NONE
    val liquiditySweep: String = "NONE", // BULLISH_SWEEP, BEARISH_SWEEP, NONE
    val eqhLevel: Double? = null,
    val eqlLevel: Double? = null,
    val srFlipZone: String = "NONE", // BULLISH_FLIP, BEARISH_FLIP, NONE
    val candlePatterns: List<String> = emptyList(),
    val patternDirection: TechnicalDirection = TechnicalDirection.NEUTRAL,
    val patternStrength: Double? = null,
    val efficiencyRatio: Double? = null,
    val choppinessIndex: Double? = null,
    val supportTouches: Int = 0,
    val resistanceTouches: Int = 0,
    val summaryFa: String = "داده کافی برای تحلیل پرایس‌اکشن مبتنی بر بافت موجود نیست.",
    val atrValid: Boolean = true,
    val volumeConfirmationStatus: VolumeConfirmationStatus = VolumeConfirmationStatus.VOLUME_UNAVAILABLE,
    val events: List<PriceActionEvent> = emptyList()
)

data class TimeframeOpinion(
    val timeframe: String,
    val role: TimeframeRole,
    val available: Boolean,
    val closedBarsCount: Int,
    val direction: TechnicalDirection,
    val trendRegime: TrendRegime,
    val pumpDumpPhase: PumpDumpPhase,
    val score0To10: Double?,
    val trendStrength0To1: Double,
    val dataQuality: DataQualityStatus,
    val dataCoveragePct: Double,
    val ema20: Double?,
    val ema50: Double?,
    val ema200: Double?,
    val rsi14: Double?,
    val adx14: Double?,
    val rvol: Double?,
    val bosChochFa: String,
    val entryTimingNoteFa: String,
    val reasonsFa: List<String>,
    val warningsFa: List<String>
)

data class MultiTimeframeDecision(
    val status: MtfDecisionStatus,
    val discoveryTf: String = "4h",
    val confirmationTf: String = "1d",
    val macroTf: String = "1w",
    val discoveryDirection: TechnicalDirection,
    val discoveryPhase: PumpDumpPhase,
    val opinions: Map<String, TimeframeOpinion>,
    val confirmReasonsFa: List<String>,
    val rejectReasonsFa: List<String>,
    val conflictsFa: List<String>,
    val entryTimingReady: Boolean,
    val macroContextFa: String
)

data class EntryIntelligencePlan(
    val method: EntryMethod,
    val status: EntryReadinessStatus,
    val direction: TechnicalDirection,
    val entryLow: Double?,
    val entryHigh: Double?,
    val entryMid: Double?,
    val stopLoss: Double?,
    val slBufferAtr: Double,
    val tp1: Double?,
    val tp2: Double?,
    val tp3: Double?,
    val rr1Net: Double?,
    val rr2Net: Double?,
    val rr3Net: Double?,
    val feeSlippagePct: Double,
    val invalidationFa: String,
    val expiryTimeMs: Long?,
    val validityBars: Int,
    val reasonsFa: List<String>
)

data class BtcAlignmentSummary(
    val status: String, // ALIGNED, CONFLICT, NEUTRAL, UNKNOWN
    val correlation: Double?,
    val relativeStrengthPct: Double?,
    val btcDirection: TechnicalDirection,
    val alignedBars: Int,
    val noteFa: String
)

data class TechnicalBrainReport(
    val analysisVersion: String = "ULTRA-50X-v1",
    val calculatedAtMs: Long,
    val symbol: String,
    val interval: String,
    val direction: TechnicalDirection,
    val trendStrength0To1: Double,
    val trendRegime: TrendRegime,
    val pumpDumpPhase: PumpDumpPhase,
    val score0To10: Double?,
    val confidence0To100: Double?,
    val dataQuality: DataQualityStatus,
    val dataCoveragePct: Double,
    val pillars: List<PillarEvaluation>,
    val indicatorValidity: Map<String, IndicatorValidityStatus>,
    val strictIchimoku: StrictIchimokuSnapshot,
    val strictPriceAction: StrictPriceActionSnapshot,
    val mtfDecision: MultiTimeframeDecision?,
    val entryPlan: EntryIntelligencePlan,
    val btcAlignment: BtcAlignmentSummary,
    val evidenceFa: List<String>,
    val warningsFa: List<String>,
    val weaknessesFa: List<String>,
    val overextensionBlocked: Boolean = false
)

typealias TechnicalIntelligenceReport = TechnicalBrainReport

data class RadarCoverageStats(
    val totalEligible: Int = 0,
    val scanned: Int = 0,
    val pending: Int = 0,
    val failed: Int = 0,
    val skipped: Int = 0,
    val coveragePercent: Double = 0.0,
    val lastCursor: Int = 0,
    val lastScanTimeMs: Long = 0L,
    val activeBatchSize: Int = 0
)

data class RadarScanProgress(
    val isRunning: Boolean = false,
    val totalEligible: Int = 0,
    val processed: Int = 0,
    val scanned: Int = 0,
    val pending: Int = 0,
    val failed: Int = 0,
    val skipped: Int = 0,
    val coveragePercent: Double = 0.0,
    val currentBatch: Int = 0,
    val totalBatchesEstimate: Int = 0,
    val statusTextFa: String = ""
)

enum class ValidationGateStatus(val labelFa: String) {
    VALIDATED("معتبر خارج از نمونه (VALIDATED)"),
    INSUFFICIENT_VALIDATION("اعتبارسنجی ناکافی (INSUFFICIENT_VALIDATION)"),
    MISSING_DATASET("دیتاست واقعی موجود نیست (MISSING_DATASET)"),
    INVALID_DATASET("دیتاست نامعتبر است (INVALID_DATASET)"),
    DATA_LEAKAGE_DETECTED("نشت داده شناسایی شد (DATA_LEAKAGE_DETECTED)"),
    PURGE_FAILED("شکست مرز Purge (PURGE_FAILED)"),
    VALIDATION_FAILED("شکست اعتبارسنجی (VALIDATION_FAILED)")
}

data class SegmentPerformance(
    val segmentKey: String,
    val trades: Int,
    val wins: Int,
    val winRatePct: Double,
    val profitFactor: Double,
    val expectancyPct: Double
)

data class BacktestFoldSummary(
    val foldNumber: Int,
    val trainStartIndex: Int,
    val trainEndIndex: Int,
    val purgeBars: Int,
    val oosStartIndex: Int,
    val oosEndIndex: Int,
    val oosTrades: Int,
    val oosWinRatePct: Double,
    val oosProfitFactor: Double,
    val oosNetReturnPct: Double,
    val trainStartTimeSec: Long = 0L,
    val trainEndTimeSec: Long = 0L,
    val oosStartTimeSec: Long = 0L,
    val oosEndTimeSec: Long = 0L,
    val purgeVerified: Boolean = true
)

data class FullBacktestReport(
    val totalTrades: Int,
    val wins: Int,
    val losses: Int,
    val winRatePct: Double,
    val profitFactor: Double,
    val expectancyPct: Double,
    val netReturnPct: Double,
    val grossReturnPct: Double,
    val feeSlippageCostPct: Double,
    val maxDrawdownPct: Double,
    val sharpeRatio: Double,
    val sortinoRatio: Double,
    val avgRMultiple: Double,
    val avgMaePct: Double,
    val avgMfePct: Double,
    val longStats: SegmentPerformance,
    val shortStats: SegmentPerformance,
    val regimeStats: Map<String, SegmentPerformance>,
    val timeframe: String,
    val trainBars: Int,
    val purgeBars: Int,
    val testBars: Int,
    val walkForwardFolds: Int,
    val oosProfitFactor: Double,
    val oosTrades: Int,
    val validationStatus: ValidationGateStatus,
    val insufficientReasonFa: String,
    val trades: List<BacktestTrade>,
    val folds: List<BacktestFoldSummary> = emptyList(),
    val engineMode: String = "LIVE_TRI_BRAIN",
    val engineScopeFa: String = "هم‌موتور کامل سه‌مغز زنده (Technical + Genesis + Historical + Consensus)",
    val missingContextFa: String = "",
    val datasetVersion: String = "UNVERSIONED",
    val datasetSha256: String = "",
    val feeSlippagePctPerTrade: Double = 0.0,
    val longResolvedTrades: Int = longStats.trades,
    val shortResolvedTrades: Int = shortStats.trades,
    val purgedSplitVerified: Boolean = true,
    val tp1HitRatePct: Double = 0.0,
    val gradeStats: Map<String, SegmentPerformance> = emptyMap(),
    val setupStats: Map<String, SegmentPerformance> = emptyMap()
)

enum class EngineHealthStatus(val labelFa: String) {
    ACTIVE_VALID("فعال و معتبر"),
    ACTIVE_PARTIAL("فعال (داده ناقص)"),
    DISABLED("غیرفعال"),
    INVALID_DATA("داده نامعتبر"),
    COMPUTATION_ERROR("خطای محاسباتی")
}

data class RadarFactorBreakdown(
    val factorScores0To100: Map<String, Double>,
    val availableFactors: List<String>,
    val missingFactors: List<String>,
    val positiveDriversFa: List<String>,
    val negativeDriversFa: List<String>,
    val modelValidationStatus: String,
    val modelWeightApplied: Double,
    val rankingRationaleFa: String,
    val isProfitProbability: Boolean = false
)

package com.stormsignal.app.domain.model

enum class SignalDirection(val labelFa: String) {
    LONG("صعودی (LONG)"),
    SHORT("نزولی (SHORT)"),
    NEUTRAL("خنثی (NEUTRAL)")
}

enum class SignalVerdict(val labelFa: String) {
    STRONG_BUY("خرید قوی (STRONG BUY)"),
    BUY("خرید (BUY)"),
    WAIT("صبر / بدون ورود (WAIT)"),
    SELL("فروش (SELL)"),
    STRONG_SELL("فروش قوی (STRONG SELL)")
}

enum class ConsensusStatus(val labelFa: String) {
    FULL_CONFLUENCE("اجماع کامل"),
    PARTIAL_CONFLUENCE("هم‌سویی جزئی"),
    NEUTRAL_RANGE("خنثی / بدون برتری"),
    DIRECTIONAL_CONFLICT("تضاد جهت"),
    INSUFFICIENT_DATA("داده ناکافی")
}

data class Candle(
    val timeSec: Long,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Double
) {
    val isBull: Boolean get() = close >= open
    val body: Double get() = kotlin.math.abs(close - open)
    val range: Double get() = (high - low).coerceAtLeast(1e-12)
    val upperWick: Double get() = (high - maxOf(open, close)).coerceAtLeast(0.0)
    val lowerWick: Double get() = (minOf(open, close) - low).coerceAtLeast(0.0)
    val quoteVolume: Double get() = close * volume
}

data class DataContract(
    val source: String,
    val interval: String,
    val rawBars: Int,
    val closedBarsCount: Int,
    val droppedFormingBar: Boolean,
    val missingBars: Int,
    val monotonicOk: Boolean,
    val integrityScore: Double,
    val fetchedAtMs: Long,
    val crossExchangeSpreadPct: Double? = null,
    val staleDataWarning: Boolean = false,
    val dailyBoundaryOk: Boolean = true,
    val volumeOk: Boolean = true,
    val insufficientData: Boolean = false,
    val providerNotes: List<String> = emptyList(),
    val rejectedInvalidOhlcCount: Int = 0,
    val nanOrInfCount: Int = 0,
    val negativeVolumeCount: Int = 0,
    val duplicateTimestampsRemoved: Int = 0,
    val missingVolumeCount: Int = 0,
    val isProxyInstrument: Boolean = false,
    val proxyAssetLabel: String = "",
    val corruptSpikeCount: Int = 0,
    val recentMissingBars: Int = 0,
    val recentZeroVolumeBars: Int = 0,
    val boundaryAlignedOk: Boolean = dailyBoundaryOk,
    val crossExchangeSpreadLimitPct: Double = 3.0
) {
    val isHighIntegrityForHunt: Boolean
        get() = !insufficientData &&
            monotonicOk &&
            volumeOk &&
            !staleDataWarning &&
            boundaryAlignedOk &&
            corruptSpikeCount == 0 &&
            recentMissingBars == 0 &&
            recentZeroVolumeBars < 3 &&
            (crossExchangeSpreadPct == null || crossExchangeSpreadPct <= crossExchangeSpreadLimitPct) &&
            integrityScore >= 0.65
}

data class CandleBatch(
    val requestedSymbol: String,
    val canonicalSymbol: String,
    val interval: String,
    val source: String,
    val bars: List<Candle>,
    val closedBars: List<Candle>,
    val formingBar: Candle?,
    val contract: DataContract
)

data class MarketTicker(
    val symbol: String,
    val baseAsset: String,
    val price: Double,
    val change24hPct: Double,
    val high24h: Double,
    val low24h: Double,
    val quoteVolume24h: Double,
    val source: String,
    val fetchedAtMs: Long = System.currentTimeMillis(),
    val sourcesCount: Int = 1,
    val crossExchangeSpreadPct: Double? = null,
    val priceDiscrepancyFlag: Boolean = false
)

data class MarketSearchResult(
    val symbol: String,
    val baseAsset: String,
    val displayName: String,
    val price: Double? = null,
    val change24hPct: Double? = null,
    val quoteVolume24h: Double = 0.0,
    val sources: List<String> = emptyList(),
    val marketCapRank: Int? = null
)

data class GlanceAsset(
    val key: String,
    val labelFa: String,
    val symbol: String,
    val price: Double,
    val change24hPct: Double,
    val source: String,
    val isLive: Boolean,
    val isCommodity: Boolean = false,
    val fetchedAtMs: Long = System.currentTimeMillis(),
    val crossExchangeSpreadPct: Double? = null,
    val isProxyInstrument: Boolean = false,
    val proxyAssetLabel: String = ""
)

data class ExchangeHealth(
    val name: String,
    val healthy: Boolean,
    val latencyMs: Long,
    val failCount: Int,
    val lastError: String? = null
)

data class NewsItem(
    val title: String,
    val source: String,
    val publishedAtMs: Long,
    val url: String,
    val sentiment: Double, // -1.0 to +1.0
    val impactScore: Double // 0.0 to 1.0
)

data class NewsSnapshot(
    val items: List<NewsItem>,
    val fearGreedIndex: Int,
    val fearGreedLabelFa: String,
    val sentimentScore: Double, // -1.0 to +1.0
    val highImpactEventRisk: Boolean,
    val source: String,
    val fetchedAtMs: Long
)

data class TimeframeAlignment(
    val timeframe: String,
    val direction: SignalDirection,
    val trendStrength: Double, // 0..1
    val bosState: String,
    val rsi: Double,
    val adx: Double,
    val available: Boolean = true
)

data class OrderBlock(
    val isBullish: Boolean,
    val high: Double,
    val low: Double,
    val mid: Double,
    val barIndex: Int,
    val timeSec: Long,
    val mitigated: Boolean
)

data class FairValueGap(
    val isBullish: Boolean,
    val top: Double,
    val bottom: Double,
    val barIndex: Int,
    val timeSec: Long,
    val filled: Boolean
)

data class TradePlan(
    val side: SignalDirection,
    val entry: Double,
    val sl: Double,
    val tp1: Double,
    val tp2: Double,
    val tp3: Double,
    val slDistPct: Double,
    val tp1DistPct: Double,
    val rr1: Double,
    val rr2: Double,
    val rr3: Double,
    val winProbEst: Double,
    val evNetPct: Double,
    val atrPct: Double,
    val feeSlippagePct: Double,
    val invalidationFa: String,
    val isProbabilityCalibrated: Boolean = false,
    val evIsHeuristic: Boolean = true,
    val evBasisFa: String = "تخمین تحلیلی غیرکالیبره",
    val breakevenTriggerPrice: Double = tp1,
    val tp1ScaleOutPct: Int = 50,
    val tp2ScaleOutPct: Int = 35,
    val tp3ScaleOutPct: Int = 15,
    val suggestedRiskPerTradePct: Double = 1.0,
    val marketTier: String = "MID",
    val interval: String = "4h",
    val managementPlanFa: String = ""
)

data class SubEngineResult(
    val id: String,
    val nameFa: String,
    val category: String,
    val score0To10: Double,
    val signedSignal: Double, // -1.0 to +1.0
    val confidence: Double,
    val detailFa: String
)

data class IchimokuSnapshot(
    val valid: Boolean = true,
    val status: IndicatorValidityStatus = IndicatorValidityStatus.VALID,
    val tenkan: Double = 0.0,
    val kijun: Double = 0.0,
    val spanA: Double = 0.0,
    val spanB: Double = 0.0,
    val futureSpanA: Double = 0.0,
    val futureSpanB: Double = 0.0,
    val cloudTop: Double = 0.0,
    val cloudBot: Double = 0.0,
    val priceVsCloud: String = "INSIDE", // ABOVE, INSIDE, BELOW, UNKNOWN
    val tkCrossQualityFa: String = "خنثی",
    val futureCloudBullish: Boolean = true,
    val kumoTwistFa: String = "بدون چرخش",
    val chikouOpenSpace: Boolean = false,
    val kijunDistAtr: Double = 0.0,
    val flatKijunMagnet: Boolean = false,
    val kumoBreakoutFa: String = "",
    val score0To10: Double = 5.0,
    val summaryFa: String = "",
    val tenkanSeries: List<Double> = emptyList(),
    val kijunSeries: List<Double> = emptyList(),
    val spanASeries: List<Double> = emptyList(),
    val spanBSeries: List<Double> = emptyList(),
    val futureSpanASeries: List<Double> = emptyList(),
    val futureSpanBSeries: List<Double> = emptyList(),
    val displacement: Int = 26
)

data class PriceActionSnapshot(
    val patternNameFa: String = "بدون الگوی خاص",
    val patternDirection: SignalDirection = SignalDirection.NEUTRAL,
    val patternStrength: Double = 0.0, // -1..+1
    val srFlipZoneFa: String = "بدون پولبک سطح شکسته",
    val liquidityPoolFa: String = "",
    val bosBodyConfirmed: Boolean = false,
    val fakeoutWarningFa: String = "",
    val supportTouches: Int = 1,
    val resistanceTouches: Int = 1,
    val efficiencyRatio: Double = 0.5,
    val choppinessIndex: Double = 50.0,
    val score0To10: Double = 5.0,
    val summaryFa: String = "",
    val atrValid: Boolean = true,
    val volumeConfirmationStatus: VolumeConfirmationStatus = VolumeConfirmationStatus.VOLUME_UNAVAILABLE,
    val confirmationStatus: EventConfirmationStatus = EventConfirmationStatus.DETECTED,
    val events: List<PriceActionEvent> = emptyList()
)

enum class TechnicalSetupType(val labelFa: String) {
    NONE("بدون ستاپ فعال"),
    BREAKOUT("شکست ساختاری (Breakout)"),
    PULLBACK("پولبک روند (Pullback)"),
    PRE_MOVE_COIL("فشردگی پیش‌حرکت (VCP/Coil)")
}

data class TechnicalBrainResult(
    val direction: SignalDirection,
    val score0To10: Double,
    val score0To100: Double,
    val confidence: Double,
    val engines: List<SubEngineResult>,
    val ema20Series: List<Double>,
    val ema50Series: List<Double>,
    val ema200Series: List<Double>,
    val vwapSeries: List<Double>,
    val lastClose: Double,
    val ema20: Double,
    val ema50: Double,
    val ema200: Double,
    val vwap: Double,
    val rsi14: Double,
    val adx14: Double,
    val plusDi: Double,
    val minusDi: Double,
    val atr14: Double,
    val atrPct: Double,
    val macdHist: Double,
    val supertrendDir: Int,
    val supertrendLine: Double = 0.0,
    val tsi: Double,
    val ultimateOsc: Double,
    val squeezeOn: Boolean,
    val squeezeRelease: Boolean,
    val bbWidthPct: Double,
    val rvol: Double,
    val cmf20: Double,
    val mfi14: Double,
    val poc: Double,
    val vah: Double,
    val valPrice: Double,
    val support: Double,
    val resistance: Double,
    val orderBlocks: List<OrderBlock>,
    val fvgs: List<FairValueGap>,
    val wyckoffPhaseFa: String,
    val bosChochFa: String,
    val bullCount: Int,
    val bearCount: Int,
    val neutralCount: Int,
    val contradictionPenalty: Double,
    val pillarScores: Map<String, Double> = emptyMap(),
    val ichimoku: IchimokuSnapshot = IchimokuSnapshot(),
    val priceAction: PriceActionSnapshot = PriceActionSnapshot(),
    val lastBarClosePos: Double = 0.5,
    val ret3Atr: Double = 0.0,
    val ppoLine: Double = 0.0,
    val ppoHist: Double = 0.0,
    val analog: AnalogMatchSummary = AnalogMatchSummary(0, 0, 0.0, 0.0, 50, ""),
    val ema200Valid: Boolean = ema200.isFinite() && ema200Series.size >= 200,
    val indicatorValidity: Map<String, IndicatorValidityStatus> = emptyMap(),
    val atrValid: Boolean = atr14.isFinite() && atr14 > 0.0,
    val volumeConfirmationStatus: VolumeConfirmationStatus = VolumeConfirmationStatus.VOLUME_UNAVAILABLE,
    val dataCoveragePct: Double = 100.0,
    val insufficientData: Boolean = false,
    val activeEngineCount: Int = engines.count { it.confidence > 0.0 && it.signedSignal.isFinite() },
    val disabledEngineCount: Int = engines.count { it.confidence <= 0.0 || !it.signedSignal.isFinite() },
    val engineHealthStatuses: Map<String, EngineHealthStatus> = emptyMap(),
    val setupType: TechnicalSetupType = TechnicalSetupType.NONE,
    val vcr: Double = Double.NaN,
    val strictIchimoku: StrictIchimokuSnapshot? = null,
    val strictPriceAction: StrictPriceActionSnapshot? = null
) {
    fun engineById(id: String): SubEngineResult? = engines.firstOrNull { it.id == id }
}

enum class GenesisEvidenceRole(val labelFa: String) {
    DIRECTIONAL("جهت‌دار"),
    QUALITY("کیفیت"),
    RISK("ریسک"),
    CONTEXTUAL("زمینه‌ای")
}

data class GenesisLessonSpec(
    val id: Int,
    val domainId: String,
    val nameFa: String,
    val role: GenesisEvidenceRole,
    val requiredInputs: List<String>,
    val formulaRule: String,
    val outputDescription: String,
    val dataRequirements: String,
    val evidenceQualityNote: String,
    val dependencies: List<Int> = emptyList(),
    val conflictGroup: String = "",
    val testCoverageTag: String = "genesis_lesson_$id"
)

data class PreviousDayCandleSummary(
    val available: Boolean,
    val completedDayTimeSec: Long = 0L,
    val direction: SignalDirection = SignalDirection.NEUTRAL,
    val bodyToRangeRatio: Double = 0.0,
    val upperWickRatio: Double = 0.0,
    val lowerWickRatio: Double = 0.0,
    val closeLocation0To1: Double = 0.5,
    val dailyVolatilityPct: Double = 0.0,
    val volumeExpansionRatio: Double = 1.0,
    val multiDaySequenceFa: String = "ناموجود",
    val historicalSimilarityFa: String = "کافی نیست",
    val intradayConflict: Boolean = false,
    val conflictNoteFa: String = "",
    val score0To10: Double = 5.0,
    val summaryFa: String = "داده کندل روزانه کامل برای روز قبل موجود نیست."
)

data class GenesisLesson(
    val id: Int,
    val domainId: String,
    val domainNameFa: String,
    val titleFa: String,
    val isDirectional: Boolean,
    val score0To10: Double,
    val stance: SignalDirection,
    val metricText: String,
    val explanationFa: String,
    val role: GenesisEvidenceRole = if (isDirectional) GenesisEvidenceRole.DIRECTIONAL else GenesisEvidenceRole.QUALITY,
    val evidenceQuality: Double = 1.0,
    val conflictsWithFa: String = "",
    val available: Boolean = true,
    val unavailableReasonFa: String = ""
)

data class GenesisDomainSummary(
    val id: String,
    val nameFa: String,
    val isQualityDomain: Boolean,
    val directionalAvg: Double,
    val qualityAvg: Double,
    val stance: SignalDirection,
    val lessonCount: Int,
    val availableDirectionalCount: Int = 0,
    val availableQualityCount: Int = 0,
    val availableLessonCount: Int = lessonCount
)

data class Genesis64Result(
    val direction: SignalDirection,
    val directionalScore0To10: Double,
    val directionalScore0To100: Double,
    val qualityGateScore0To10: Double,
    val riskVetoReasonsFa: List<String>,
    val confidence: Double,
    val domains: List<GenesisDomainSummary>,
    val lessons: List<GenesisLesson>,
    val bullDomains: Int,
    val bearDomains: Int,
    val neutralDomains: Int,
    val previousDaySummary: PreviousDayCandleSummary? = null,
    val contextualScore0To10: Double = 5.0,
    val riskScore0To10: Double = 5.0,
    val registryCount: Int = 64,
    val availableLessonCount: Int = 64,
    val unavailableLessonCount: Int = 0
)

data class LogisticWeights(
    val bias: Double,
    val weights: List<Double>
)

data class CalibrationConfig(
    val plattScale: Double = 1.0,
    val plattBias: Double = 0.0,
    val validationBrier: Double = 0.25,
    val validationEce: Double = 0.0,
    val calibrationSamples: Int = 0
)

data class HistoricalRegimeStat(
    val regimeKey: String,
    val sampleCount: Int,
    val longHitRate: Double,
    val shortHitRate: Double,
    val avgForwardReturnPct: Double
)

data class HistoricalMetrics(
    val totalSamples: Int,
    val symbolsTrained: Int,
    val oosLongPrecision: Double,
    val oosShortPrecision: Double,
    val oosLongProfitFactor: Double,
    val oosShortProfitFactor: Double,
    val oosBalancedAccuracy: Double,
    val classBalanced: Boolean,
    val trainedAtMs: Long,
    val dataSourceLabel: String,
    val oosLongRecall: Double = 0.0,
    val oosShortRecall: Double = 0.0,
    val brierScore: Double = 0.25,
    val logLoss: Double = 0.693,
    val calibrationErrorEce: Double = 0.0,
    val oosNetExpectancyPct: Double = 0.0,
    val oosMaxDrawdownPct: Double = 0.0,
    val oosTradeCount: Int = 0,
    val winRateCiLowerPct: Double = 0.0,
    val winRateCiUpperPct: Double = 0.0,
    val trainSamples: Int = 0,
    val validationSamples: Int = 0,
    val testSamples: Int = 0,
    val isCalibrated: Boolean = false,
    val championPromoted: Boolean = true,
    val evaluationSummaryFa: String = "",
    val validationStatus: String = "UNVALIDATED_BASELINE",
    val datasetProvenance: String = "UNVERIFIED_NONE",
    val purgedSplitVerified: Boolean = false,
    val oosLongTradeCount: Int = 0,
    val oosShortTradeCount: Int = 0,
    val validationBrier: Double = Double.NaN,
    val validationBalancedAccuracy: Double = Double.NaN,
    val validationLongProfitFactor: Double = Double.NaN,
    val validationShortProfitFactor: Double = Double.NaN,
    val validationNetExpectancyPct: Double = Double.NaN,
    val validationTradeCount: Int = 0,
    val waitBaselineReturnPct: Double = 0.0,
    val buyAndHoldReturnPct: Double = Double.NaN,
    val holdoutEvaluationCount: Int = 0,
    val ema200Available: Boolean = false,
    val actualEmaPeriodUsed: Int = 0,
    val validCandlesCount: Int = 0,
    val btcValidSamplesCount: Int = 0,
    val ema200AvailableSamplesCount: Int = 0,
    val isExploratoryPreview: Boolean = false,
    val unresolvedTradesCount: Int = 0
)

data class HistoricalModelState(
    val version: String,
    val longWeights: LogisticWeights,
    val shortWeights: LogisticWeights,
    val regimes: Map<String, HistoricalRegimeStat>,
    val metrics: HistoricalMetrics,
    val featureMeans: List<Double> = emptyList(),
    val featureStds: List<Double> = emptyList(),
    val calibration: CalibrationConfig = CalibrationConfig(),
    val isChampion: Boolean = false,
    val timeframe: String = ""
)

data class HistoricalBrainResult(
    val direction: SignalDirection,
    val score0To10: Double,
    val score0To100: Double,
    val longProb: Double,
    val shortProb: Double,
    val netEdge: Double,
    val regimeKey: String,
    val regimeSummaryFa: String,
    val confidence: Double,
    val topDriversFa: List<String>,
    val isProbabilityCalibrated: Boolean = false,
    val timeframe: String = "",
    val validationStatus: String = "INSUFFICIENT_VALIDATION",
    val isParticipatingInConsensus: Boolean = false,
    val ema200Available: Boolean = false,
    val actualEmaPeriodUsed: Int = 0,
    val validCandlesCount: Int = 0,
    val btcAligned: Boolean = false,
    val btcValidSamplesCount: Int = 0
)

data class RadarFeatureLift(
    val index: Int,
    val nameFa: String,
    val pumpWeight: Double,
    val dumpWeight: Double,
    val liftPct: Double
)

data class RadarMetrics(
    val totalSamples: Int,
    val symbolsTrained: Int,
    val oosPumpPrecision: Double,
    val oosDumpPrecision: Double,
    val oosPumpProfitFactor: Double,
    val oosDumpProfitFactor: Double,
    val pumpThreshold: Double,
    val dumpThreshold: Double,
    val atrNormalized: Boolean,
    val trainedAtMs: Long,
    val brierScore: Double = Double.NaN,
    val logLoss: Double = Double.NaN,
    val calibrationErrorEce: Double = Double.NaN,
    val validationSamples: Int = 0,
    val testSamples: Int = 0,
    val isCalibrated: Boolean = false,
    val championPromoted: Boolean = false,
    val validationStatus: String = "UNVALIDATED_BASELINE",
    val datasetProvenance: String = "UNVERIFIED_NONE",
    val purgedSplitVerified: Boolean = false,
    val oosPumpTradeCount: Int = 0,
    val oosDumpTradeCount: Int = 0,
    val rejectionReasonsFa: List<String> = emptyList(),
    val lastSelfLearnStatusFa: String = "",
    val lastSelfLearnRejectedCount: Int = 0,
    val lastAppliedMaxWeightDeltaPct: Double = 0.0,
    val lastOosBrierDelta: Double = Double.NaN,
    val timeframe: String = "",
    val modelId: String = "",
    val resolvedTradesCount: Int = 0,
    val unresolvedTradesCount: Int = 0,
    val btcValidSamplesCount: Int = 0,
    val isExploratoryPreview: Boolean = false
)

data class RadarSelfLearnReport(
    val checkedEpisodes: Int,
    val resolvedEpisodes: Int,
    val cleanLongSamples: Int,
    val cleanShortSamples: Int,
    val rejectedDataQualityCount: Int,
    val pumpUpdated: Boolean,
    val dumpUpdated: Boolean,
    val pumpReasonFa: String,
    val dumpReasonFa: String,
    val timeframeCounts: Map<String, Int>,
    val updatedModel: RadarModelState
)

data class RadarModelState(
    val version: String,
    val pumpWeights: LogisticWeights,
    val dumpWeights: LogisticWeights,
    val featureLifts: List<RadarFeatureLift>,
    val metrics: RadarMetrics,
    val featureMeans: List<Double> = emptyList(),
    val featureStds: List<Double> = emptyList(),
    val isChampion: Boolean = false,
    val previousPumpWeights: LogisticWeights? = null,
    val previousDumpWeights: LogisticWeights? = null,
    val modelId: String = "",
    val timeframe: String = ""
)

data class FutureProjectionPoint(
    val stepIndex: Int,
    val price: Double,
    val upperBand: Double,
    val lowerBand: Double
)

enum class RadarBucket(val labelFa: String) {
    EARLY_IGNITION("جرقه اولیه (Early Ignition)"),
    PRE_PUMP_BUILDING("تجمع پیش‌پامپ"),
    PRE_PUMP("آماده پامپ (Pre-Pump)"),
    PRE_DUMP("هشدار پیش‌دامپ (Pre-Dump)"),
    ACTIVE_DUMP("دامپ فعال (Active Dump)"),
    WATCH("تحت نظر (Watch)")
}

enum class OpportunityLifecycle(val labelFa: String) {
    EARLY("شروع زودهنگام (Early)"),
    CONFIRMED("تاییدشده (Confirmed)"),
    LATE("ورود دیرهنگام (Late)"),
    FAILED("ناموفق / ابطال‌شده (Failed)"),
    INSUFFICIENT_EVIDENCE("شواهد ناکافی (Insufficient)")
}

enum class GenesisApprovalStatus(val labelFa: String) {
    APPROVED("تایید جنسیس"),
    REJECTED("رد توسط گیت جنسیس"),
    UNKNOWN("نامشخص / داده ناکافی")
}

data class GenesisCandidateAudit(
    val evidenceScore0To100: Double,
    val approvalStatus: GenesisApprovalStatus,
    val positiveEvidenceFa: List<String>,
    val negativeEvidenceFa: List<String>,
    val missingEvidenceFa: List<String>,
    val qualityScore0To10: Double,
    val evaluatedAtMs: Long,
    val reasonCodes: List<String>
)

data class HistoricalPatternRepeatStats(
    val repeatCount: Int,
    val barsScanned: Int,
    val avgSimilarityPct: Int,
    val alignedWinRatePct: Int,
    val alignedDirection: SignalDirection,
    val medianFwd12Pct: Double,
    val regimeKey: String,
    val regimeSampleCount: Int,
    val regimeHitRatePct: Int? = null,
    val offlineHistTotalSamples: Int = 0,
    val offlineHistSymbolsCount: Int = 0,
    val offlineRadarTotalSamples: Int = 0,
    val offlineRadarSymbolsCount: Int = 0,
    val badgeTextFa: String,
    val summaryFa: String,
    val offlineModelNoteFa: String
)

data class RadarCandidate(
    val symbol: String,
    val baseAsset: String,
    val price: Double,
    val change24hPct: Double,
    val quoteVolume24h: Double,
    val direction: SignalDirection,
    val bucket: RadarBucket,
    val pumpScore: Double, // 0..100
    val dumpScore: Double, // 0..100
    val unifiedScore: Double, // 0..100
    val rvol: Double,
    val squeezeOn: Boolean,
    val atrPct: Double,
    val rsi14: Double,
    val reasonFa: String,
    val source: String,
    val featuresCsv: String = "",
    val marketTier: String = "MID", // MAJOR, MID, SMALL, MICRO
    val rsVsBtcPct: Double = 0.0,
    val targetPct: Double = 0.0,
    val stopPct: Double = 0.0,
    val techScore10: Double = 5.0,
    val histScore10: Double = 5.0,
    val huntGrade: String = "B", // S, A, B, C
    val isBaseBreakout: Boolean = false,
    val lifecycle: OpportunityLifecycle = OpportunityLifecycle.INSUFFICIENT_EVIDENCE,
    val genesisAudit: GenesisCandidateAudit? = null,
    val radarModelValidated: Boolean = false,
    val radarModelWeightApplied: Double = 0.0,
    val radarModelVersion: String = "",
    val radarValidationStatus: String = "UNVALIDATED_BASELINE",
    val factorBreakdown: RadarFactorBreakdown? = null,
    val historicalRepeat: HistoricalPatternRepeatStats? = null
)

data class MarketTrendPulse(
    val score0To100: Double,
    val regimeLabelFa: String,
    val direction: SignalDirection,
    val advancingPct: Double,
    val decliningPct: Double,
    val medianChange24hPct: Double,
    val altOutperformPct: Double,
    val btcChange24hPct: Double,
    val btcTrendPct: Double,
    val strongMoversUp: Int,
    val strongMoversDown: Int,
    val totalCoinsEvaluated: Int,
    val summaryFa: String
)

data class RadarEpisode(
    val id: Long = 0L,
    val episodeKey: String, // e.g. FETUSDT|LONG|2026-12-14
    val symbol: String,
    val direction: SignalDirection,
    val bucket: String,
    val entryPrice: Double,
    val scoreAtEntry: Double,
    val atrPctAtEntry: Double,
    val featuresCsv: String,
    val openedAtMs: Long,
    val resolvedAtMs: Long? = null,
    val resolvedPrice: Double? = null,
    val realizedReturnPct: Double? = null,
    val outcome: String = "OPEN", // OPEN, HIT, HIT_TP2, MISS
    val targetPrice: Double = 0.0,
    val stopPrice: Double = 0.0,
    val lastCheckedPrice: Double? = null,
    val lastCheckedAtMs: Long? = null,
    val peakReturnPct: Double? = null,
    val sourceType: String = "RADAR", // RADAR or SIGNAL
    val tp2Price: Double = 0.0,
    val maePct: Double = 0.0,
    val mfePct: Double = 0.0,
    val netReturnAfterFeePct: Double? = null,
    val timeToResolutionMs: Long? = null,
    val resolutionReason: String = "",
    val decisionSnapshotJson: String = "",
    val genesisApprovalStatus: String = "UNKNOWN",
    val genesisQualityScore: Double = 0.0
)

data class BacktestTrade(
    val entryIndex: Int,
    val exitIndex: Int,
    val side: SignalDirection,
    val entryPrice: Double,
    val exitPrice: Double,
    val returnPct: Double,
    val exitReason: String
)

data class BacktestResult(
    val totalTrades: Int,
    val wins: Int,
    val losses: Int,
    val winRatePct: Double,
    val profitFactor: Double,
    val netReturnPct: Double,
    val maxDrawdownPct: Double,
    val expectancyPct: Double,
    val trades: List<BacktestTrade>,
    val engineScope: String = "SIMPLIFIED_TECH_ONLY",
    val isFullLivePipeline: Boolean = false,
    val disclaimerFa: String = "بک‌تست ساده فقط‌تکنیکال — شامل Genesis، Historical، Consensus و فیلترهای زنده نیست."
)

data class UnifiedConsensus(
    val verdict: SignalVerdict,
    val direction: SignalDirection,
    val unifiedScore0To100: Double,
    val confidence0To100: Double,
    val signalGrade: String, // A+, A, B, C, WAIT
    val technicalWeight: Double,
    val genesisWeight: Double,
    val historicalWeight: Double,
    val mtfAgreementRatio: Double,
    val vetoReasonsFa: List<String>,
    val summaryFa: String,
    val marketRegimeFa: String = "",
    val isProbabilityCalibrated: Boolean = false,
    val calibrationStatusFa: String = "تخمین تحلیلی غیرکالیبره",
    val rejectionCodes: List<String> = emptyList(),
    val mtfAvailableCount: Int = 0,
    val consensusStatus: ConsensusStatus = ConsensusStatus.INSUFFICIENT_DATA,
    val technicalQualityScore: Double = Double.NaN,
    val genesisQualityScore: Double = Double.NaN,
    val historicalQualityScore: Double = Double.NaN,
    val weightRationaleFa: String = "",
    val participatingBrains: List<String> = emptyList(),
    val unavailableBrains: List<String> = emptyList(),
    val brainDirections: Map<String, SignalDirection> = emptyMap(),
    val brainStatuses: Map<String, String> = emptyMap()
)

data class ForecastScenario(
    val id: String, // BULL, BASE, BEAR
    val titleFa: String,
    val probabilityPct: Int,
    val targetPrice: Double,
    val movePct: Double,
    val triggerPrice: Double,
    val triggerLabelFa: String
)

data class AnalogMatchSummary(
    val matchedCount: Int,
    val avgSimilarityPct: Int,
    val medianFwd6Pct: Double,
    val medianFwd12Pct: Double,
    val bullishWinRatePct: Int,
    val summaryFa: String
)

data class MasterMarketForecast(
    val bullProbPct: Int,
    val sidewaysProbPct: Int,
    val bearProbPct: Int,
    val dominantDirection: SignalDirection,
    val expectedMove6Pct: Double,
    val expectedMove12Pct: Double,
    val expectedPrice12: Double,
    val upperMagnetPrice: Double,
    val upperMagnetLabelFa: String,
    val lowerMagnetPrice: Double,
    val lowerMagnetLabelFa: String,
    val breakoutEnergyPct: Int,
    val reversalRiskPct: Int,
    val forecastGrade: String, // S, A, B, C
    val masterCallFa: String,
    val scenarios: List<ForecastScenario>,
    val analog: AnalogMatchSummary
)

data class UnifiedAnalysisResult(
    val symbol: String,
    val canonicalSymbol: String,
    val interval: String,
    val source: String,
    val price: Double,
    val change24hPct: Double,
    val bars: List<Candle>,
    val closedBars: List<Candle>,
    val contract: DataContract,
    val technical: TechnicalBrainResult,
    val genesis: Genesis64Result,
    val historical: HistoricalBrainResult,
    val consensus: UnifiedConsensus,
    val tradePlan: TradePlan,
    val mtfAlignments: List<TimeframeAlignment>,
    val backtest: BacktestResult,
    val news: NewsSnapshot,
    val analyzedAtMs: Long,
    val forecast: MasterMarketForecast? = null
)

data class TrainingProgress(
    val isRunning: Boolean = false,
    val targetName: String = "",
    val progress: Float = 0f,
    val statusTextFa: String = ""
)

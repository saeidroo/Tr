package com.stormsignal.app.ui

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.stormsignal.app.data.ai.DeepAuditUiState
import com.stormsignal.app.data.ai.LocalDeterministicAuditService
import com.stormsignal.app.data.alerts.OpportunityAlertNotifier
import com.stormsignal.app.data.alerts.OpportunityAlertScheduler
import com.stormsignal.app.data.local.ModelBackupEntity
import com.stormsignal.app.data.local.ModelBlobEntity
import com.stormsignal.app.data.local.ModelJsonSerializer
import com.stormsignal.app.data.local.RadarEpisodeEntity
import com.stormsignal.app.data.local.SignalHistoryEntity
import com.stormsignal.app.data.local.StormDatabase
import com.stormsignal.app.data.local.TrainingCheckpointEntity
import com.stormsignal.app.data.network.MarketDataRepository
import com.stormsignal.app.data.prefs.AppPreferences
import com.stormsignal.app.data.prefs.AppPreferencesRepository
import com.stormsignal.app.domain.alerts.OpportunityAlertPolicy
import com.stormsignal.app.domain.engine.Genesis64Engine
import com.stormsignal.app.domain.engine.HistoricalBrainEngine
import com.stormsignal.app.domain.engine.MarketTrendEngine
import com.stormsignal.app.domain.engine.MasterMarketForecastEngine
import com.stormsignal.app.domain.engine.RadarLearningEngine
import com.stormsignal.app.domain.engine.StormRadarEngine
import com.stormsignal.app.domain.engine.TechnicalBrainEngine
import com.stormsignal.app.domain.engine.TriBrainConsensusEngine
import com.stormsignal.app.domain.model.ExchangeHealth
import com.stormsignal.app.domain.model.GlanceAsset
import com.stormsignal.app.domain.model.HistoricalModelState
import com.stormsignal.app.domain.model.MarketSearchResult
import com.stormsignal.app.domain.model.MarketTrendPulse
import com.stormsignal.app.domain.model.RadarBucket
import com.stormsignal.app.domain.model.RadarEpisode
import com.stormsignal.app.domain.model.RadarModelState
import com.stormsignal.app.domain.model.SignalDirection
import com.stormsignal.app.domain.model.TrainingProgress
import com.stormsignal.app.domain.model.UnifiedAnalysisResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.max

private const val TAG = "StormViewModel"
private const val KEY_HIST_MODEL = "historical_model_v4"
private const val KEY_RADAR_MODEL_PREFIX = "radar_model_v7"

data class StormUiState(
    val selectedSymbol: String = "BTCUSDT",
    val selectedInterval: String = "1h",
    val selectedSource: String = "AUTO",
    val radarInterval: String = "4h",
    val glanceAssets: List<GlanceAsset> = emptyList(),
    val isGlanceLoading: Boolean = false,
    val exchangeHealth: List<ExchangeHealth> = emptyList(),
    val analysis: UnifiedAnalysisResult? = null,
    val isAnalyzing: Boolean = false,
    val analysisError: String? = null,
    val radarScan: StormRadarEngine.RadarScanOutput? = null,
    val marketTrend: MarketTrendPulse? = null,
    val isRadarScanning: Boolean = false,
    val radarError: String? = null,
    val excludeMajorCoins: Boolean = true,
    val isTrackingRefreshing: Boolean = false,
    val lastTrackingCheckMs: Long = 0L,
    val historicalModel: HistoricalModelState = HistoricalBrainEngine.defaultModelState("4h"),
    val historicalModelsByTf: Map<String, HistoricalModelState> = HistoricalBrainEngine.SUPPORTED_TIMEFRAMES.associateWith {
        HistoricalBrainEngine.defaultModelState(it)
    },
    val selectedHistoricalTrainTimeframe: String = "4h",
    val canRollbackHistoricalByTf: Map<String, Boolean> = emptyMap(),
    val radarModel: RadarModelState = RadarLearningEngine.defaultModelState("4h"),
    val radarModelsByTf: Map<String, RadarModelState> = RadarLearningEngine.SUPPORTED_TIMEFRAMES.associateWith {
        RadarLearningEngine.defaultModelState(it)
    },
    val canRollbackRadarByTf: Map<String, Boolean> = emptyMap(),
    val trainingProgress: TrainingProgress = TrainingProgress(),
    val deepAuditState: DeepAuditUiState = DeepAuditUiState.Idle,
    val searchResults: List<MarketSearchResult> = emptyList(),
    val isSearchingCoins: Boolean = false,
    val marketCatalogSize: Int = 0,
    val canRollbackHistorical: Boolean = false,
    val canRollbackRadar: Boolean = false,
    val statusBannerFa: String? = null,
    val technicalReport: com.stormsignal.app.domain.model.TechnicalBrainReport? = null,
    val fullBacktestReport: com.stormsignal.app.domain.model.FullBacktestReport? = null,
    val radarCoverage: com.stormsignal.app.domain.model.RadarCoverageStats = com.stormsignal.app.domain.model.RadarCoverageStats(),
    val radarScanProgress: com.stormsignal.app.domain.model.RadarScanProgress = com.stormsignal.app.domain.model.RadarScanProgress()
) {
    fun historicalModelFor(interval: String): HistoricalModelState {
        val normTf = HistoricalBrainEngine.normalizeTimeframe(interval)
        return historicalModelsByTf[normTf] ?: HistoricalBrainEngine.defaultModelState(normTf)
    }

    fun radarModelFor(interval: String): RadarModelState {
        val normTf = RadarLearningEngine.normalizeTimeframe(interval)
        return radarModelsByTf[normTf] ?: RadarLearningEngine.defaultModelState(normTf)
    }
}

class StormViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        fun resolveBtcReferenceBars(
            canonicalSymbol: String,
            primaryClosedBars: List<com.stormsignal.app.domain.model.Candle>,
            fetchedBtcClosedBars: List<com.stormsignal.app.domain.model.Candle>?
        ): List<com.stormsignal.app.domain.model.Candle>? =
            if (canonicalSymbol == "BTCUSDT") primaryClosedBars else fetchedBtcClosedBars
    }

    private val db = StormDatabase.getInstance(application)
    private val dao = db.stormDao()
    private val marketRepo = MarketDataRepository()
    private val radarEngine = StormRadarEngine(marketRepo)
    private val aiService = LocalDeterministicAuditService()
    private val prefsRepo = AppPreferencesRepository(application)

    val appPreferencesLoaded: StateFlow<AppPreferences?> = prefsRepo.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val appPreferences: StateFlow<AppPreferences> = prefsRepo.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppPreferences())

    private val _inAppOpportunityAlert = MutableStateFlow<OpportunityAlertPolicy.OpportunityAlertInput?>(null)
    val inAppOpportunityAlert: StateFlow<OpportunityAlertPolicy.OpportunityAlertInput?> = _inAppOpportunityAlert.asStateFlow()

    private val _uiState = MutableStateFlow(
        StormUiState(exchangeHealth = marketRepo.getExchangeHealthList())
    )
    val uiState: StateFlow<StormUiState> = _uiState.asStateFlow()

    val signalHistory: StateFlow<List<SignalHistoryEntity>> = dao.observeSignalHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val radarEpisodes: StateFlow<List<RadarEpisode>> = dao.observeRadarEpisodes()
        .map { list -> list.map(::entityToDomain) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun setDarkTheme(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setDarkTheme(enabled) }
    }

    fun setProMode(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setProMode(enabled) }
    }

    fun setPermissionDeniedOnce(denied: Boolean) {
        viewModelScope.launch { prefsRepo.setPermissionDeniedOnce(denied) }
    }

    fun setTermsAccepted(accepted: Boolean) {
        viewModelScope.launch { prefsRepo.setTermsAccepted(accepted) }
    }

    fun setAlertsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setAlertsEnabled(enabled)
            val ctx = getApplication<Application>()
            if (enabled && OpportunityAlertNotifier.hasNotificationPermission(ctx)) {
                OpportunityAlertScheduler.schedule(ctx)
            } else {
                OpportunityAlertScheduler.cancel(ctx)
                OpportunityAlertNotifier.cancelAllAlerts(ctx)
            }
        }
    }

    fun dismissInAppAlert() {
        _inAppOpportunityAlert.value = null
    }

    private var auditJob: Job? = null
    private var analyzeJob: Job? = null
    private var radarJob: Job? = null
    private val activeRadarScanToken = AtomicInteger(0)
    private var searchJob: Job? = null
    private val trainingMutex = Mutex()

    init {
        viewModelScope.launch {
            loadPersistedModels()
            runCatching { dao.getRadarScanState() }.getOrNull()?.let { st ->
                _uiState.update {
                    it.copy(
                        radarCoverage = com.stormsignal.app.domain.model.RadarCoverageStats(
                            totalEligible = st.totalEligible,
                            scanned = st.scanned,
                            pending = st.pending,
                            failed = st.failed,
                            skipped = st.skipped,
                            coveragePercent = st.coveragePercent,
                            lastCursor = st.lastCursor,
                            lastScanTimeMs = st.lastScanTimeMs,
                            activeBatchSize = st.activeBatchSize
                        )
                    )
                }
            }
            refreshGlance()
            analyzeSymbol("BTCUSDT", "1h", "AUTO", forceRefresh = false)
        }
        viewModelScope.launch(Dispatchers.IO) {
            val cat = runCatching { marketRepo.preloadMarketCatalog() }.getOrDefault(emptyList())
            _uiState.update {
                it.copy(
                    marketCatalogSize = cat.size,
                    searchResults = marketRepo.searchCoinsInstant("", 18)
                )
            }
        }
    }

    private fun entityToDomain(e: RadarEpisodeEntity) = RadarEpisode(
        episodeKey = e.episodeKey,
        symbol = e.symbol,
        direction = runCatching { SignalDirection.valueOf(e.direction) }.getOrDefault(SignalDirection.LONG),
        bucket = e.bucket,
        entryPrice = e.entryPrice,
        scoreAtEntry = e.scoreAtEntry,
        atrPctAtEntry = e.atrPctAtEntry,
        featuresCsv = e.featuresCsv,
        openedAtMs = e.openedAtMs,
        resolvedAtMs = e.resolvedAtMs,
        resolvedPrice = e.resolvedPrice,
        realizedReturnPct = e.realizedReturnPct,
        outcome = e.outcome,
        targetPrice = e.targetPrice,
        stopPrice = e.stopPrice,
        lastCheckedPrice = e.lastCheckedPrice,
        lastCheckedAtMs = e.lastCheckedAtMs,
        peakReturnPct = e.peakReturnPct,
        sourceType = e.sourceType,
        tp2Price = e.tp2Price,
        maePct = e.maePct,
        mfePct = e.mfePct,
        netReturnAfterFeePct = e.netReturnAfterFeePct,
        timeToResolutionMs = e.timeToResolutionMs,
        resolutionReason = e.resolutionReason,
        decisionSnapshotJson = e.decisionSnapshotJson,
        genesisApprovalStatus = e.genesisApprovalStatus,
        genesisQualityScore = e.genesisQualityScore
    )

    private fun domainToEntity(r: RadarEpisode) = RadarEpisodeEntity(
        episodeKey = r.episodeKey,
        symbol = r.symbol,
        direction = r.direction.name,
        bucket = r.bucket,
        entryPrice = r.entryPrice,
        scoreAtEntry = r.scoreAtEntry,
        atrPctAtEntry = r.atrPctAtEntry,
        featuresCsv = r.featuresCsv,
        openedAtMs = r.openedAtMs,
        resolvedAtMs = r.resolvedAtMs,
        resolvedPrice = r.resolvedPrice,
        realizedReturnPct = r.realizedReturnPct,
        outcome = r.outcome,
        targetPrice = r.targetPrice,
        stopPrice = r.stopPrice,
        lastCheckedPrice = r.lastCheckedPrice,
        lastCheckedAtMs = r.lastCheckedAtMs,
        peakReturnPct = r.peakReturnPct,
        sourceType = r.sourceType,
        tp2Price = r.tp2Price,
        maePct = r.maePct,
        mfePct = r.mfePct,
        netReturnAfterFeePct = r.netReturnAfterFeePct,
        timeToResolutionMs = r.timeToResolutionMs,
        resolutionReason = r.resolutionReason,
        decisionSnapshotJson = r.decisionSnapshotJson,
        genesisApprovalStatus = r.genesisApprovalStatus,
        genesisQualityScore = r.genesisQualityScore
    )

    private fun histModelKeyFor(tf: String): String =
        "${KEY_HIST_MODEL}_${HistoricalBrainEngine.normalizeTimeframe(tf)}"

    private suspend fun persistPromotedHistorical(tf: String, model: HistoricalModelState, nowMs: Long) {
        val normTf = HistoricalBrainEngine.normalizeTimeframe(tf)
        val tagged = model.copy(timeframe = normTf)
        val key = histModelKeyFor(normTf)
        val json = ModelJsonSerializer.encodeHistorical(tagged)
        val sha = ModelJsonSerializer.sha256Hex(json)
        val blob = ModelBlobEntity(
            modelKey = key,
            jsonPayload = json,
            updatedAtMs = nowMs,
            schemaVersion = ModelJsonSerializer.SCHEMA_VERSION,
            checksumSha256 = sha
        )
        val backup = ModelBackupEntity(
            backupKey = "${key}_$nowMs",
            modelKey = key,
            jsonPayload = json,
            checksumSha256 = sha,
            schemaVersion = ModelJsonSerializer.SCHEMA_VERSION,
            createdAtMs = nowMs,
            isChampion = tagged.isChampion
        )
        dao.promoteModelAtomically(blob, backup)
    }

    private fun radarModelKeyFor(tf: String): String =
        "${KEY_RADAR_MODEL_PREFIX}_${RadarLearningEngine.normalizeTimeframe(tf)}"

    private suspend fun persistPromotedRadar(tf: String, model: RadarModelState, nowMs: Long) {
        val normTf = RadarLearningEngine.normalizeTimeframe(tf)
        val key = radarModelKeyFor(normTf)
        val resolvedId = model.modelId.ifBlank { RadarLearningEngine.modelIdFor(normTf, "PROMOTED-$nowMs") }
        val tagged = model.copy(
            timeframe = normTf,
            modelId = resolvedId,
            metrics = model.metrics.copy(timeframe = normTf, modelId = resolvedId)
        )
        val json = ModelJsonSerializer.encodeRadar(tagged)
        val sha = ModelJsonSerializer.sha256Hex(json)
        val blob = ModelBlobEntity(
            modelKey = key,
            jsonPayload = json,
            updatedAtMs = nowMs,
            schemaVersion = ModelJsonSerializer.SCHEMA_VERSION,
            checksumSha256 = sha
        )
        val backup = ModelBackupEntity(
            backupKey = "${key}_$nowMs",
            modelKey = key,
            jsonPayload = json,
            checksumSha256 = sha,
            schemaVersion = ModelJsonSerializer.SCHEMA_VERSION,
            createdAtMs = nowMs,
            isChampion = tagged.isChampion
        )
        dao.promoteModelAtomically(blob, backup)
    }

    private suspend fun loadPersistedModels() = withContext(Dispatchers.IO) {
        var recoveryNotice: String? = null
        val histMap = LinkedHashMap<String, HistoricalModelState>()
        val histRollbackMap = LinkedHashMap<String, Boolean>()

        val appAssets = getApplication<Application>().assets
        for (tf in HistoricalBrainEngine.SUPPORTED_TIMEFRAMES) {
            val key = histModelKeyFor(tf)
            val outcome = ModelJsonSerializer.loadHistoricalWithRecovery(dao, key, tf, assets = appAssets)
            val loaded = outcome.model
            if (outcome.recoveredFromBackup) {
                recoveryNotice = recoveryNotice ?: "مدل تاریخی تایم‌فریم $tf از بکاپ قهرمان بازیابی شد."
                persistPromotedHistorical(tf, loaded, System.currentTimeMillis())
            } else if (outcome.resetToSafeDefault) {
                recoveryNotice = recoveryNotice ?: "مدل تاریخی تایم‌فریم $tf معیوب بود و به پایه تأییدنشده بازنشانی شد."
            }
            histMap[tf] = loaded
            val backups = dao.getBackupsForModel(key)
            histRollbackMap[tf] = backups.any { it.createdAtMs != loaded.metrics.trainedAtMs }
        }

        val radarMap = LinkedHashMap<String, RadarModelState>()
        val radarRollbackMap = LinkedHashMap<String, Boolean>()
        for (tf in RadarLearningEngine.SUPPORTED_TIMEFRAMES) {
            val key = radarModelKeyFor(tf)
            val outcome = ModelJsonSerializer.loadRadarWithRecovery(dao, key, tf, assets = appAssets)
            val loaded = outcome.model
            if (outcome.recoveredFromBackup) {
                recoveryNotice = recoveryNotice ?: "مدل رادار تایم‌فریم $tf از بکاپ بازیابی شد."
                persistPromotedRadar(tf, loaded, System.currentTimeMillis())
            } else if (outcome.resetToSafeDefault) {
                recoveryNotice = recoveryNotice ?: "مدل رادار تایم‌فریم $tf معیوب بود و به پایه تأییدنشده بازنشانی شد."
            }
            radarMap[tf] = loaded
            val rBackups = dao.getBackupsForModel(key)
            radarRollbackMap[tf] = rBackups.any { it.createdAtMs != loaded.metrics.trainedAtMs }
        }

        val selectedTf = HistoricalBrainEngine.normalizeTimeframe(_uiState.value.selectedHistoricalTrainTimeframe)
        val activeHist = histMap[selectedTf] ?: HistoricalBrainEngine.defaultModelState(selectedTf)
        val activeHistRollback = histRollbackMap[selectedTf] ?: false
        val activeRadarTf = RadarLearningEngine.normalizeTimeframe(_uiState.value.radarInterval)
        val activeRadar = radarMap[activeRadarTf] ?: RadarLearningEngine.defaultModelState(activeRadarTf)
        val activeRadarRollback = radarRollbackMap[activeRadarTf] ?: false
        _uiState.update {
            it.copy(
                historicalModel = activeHist,
                historicalModelsByTf = histMap,
                canRollbackHistoricalByTf = histRollbackMap,
                radarModel = activeRadar,
                radarModelsByTf = radarMap,
                canRollbackRadarByTf = radarRollbackMap,
                canRollbackHistorical = activeHistRollback,
                canRollbackRadar = activeRadarRollback,
                statusBannerFa = recoveryNotice ?: it.statusBannerFa
            )
        }
    }

    fun selectHistoricalTrainTimeframe(tf: String) {
        val normTf = HistoricalBrainEngine.normalizeTimeframe(tf)
        _uiState.update { st ->
            val model = st.historicalModelsByTf[normTf] ?: HistoricalBrainEngine.defaultModelState(normTf)
            st.copy(
                selectedHistoricalTrainTimeframe = normTf,
                historicalModel = model,
                canRollbackHistorical = st.canRollbackHistoricalByTf[normTf] ?: false
            )
        }
    }

    fun rollbackHistoricalToPreviousChampion() {
        viewModelScope.launch(Dispatchers.IO) {
            val tf = HistoricalBrainEngine.normalizeTimeframe(_uiState.value.selectedHistoricalTrainTimeframe)
            val key = histModelKeyFor(tf)
            val current = _uiState.value.historicalModelFor(tf)
            val candidateBackup = dao.getBackupsForModel(key)
                .firstOrNull { it.createdAtMs != current.metrics.trainedAtMs }
            if (candidateBackup == null) {
                _uiState.update { it.copy(statusBannerFa = "بکاپ قبلی برای تایم‌فریم $tf یافت نشد.") }
                return@launch
            }
            val decoded = ModelJsonSerializer.decodeHistoricalChecked(
                candidateBackup.jsonPayload,
                candidateBackup.checksumSha256
            )
            if (!decoded.isValid) {
                _uiState.update { it.copy(statusBannerFa = "بکاپ قبلی تایم‌فریم $tf دارای خطای سلامت داده (SHA-256) است.") }
                return@launch
            }
            val restored = decoded.value.copy(
                timeframe = tf,
                isChampion = HistoricalBrainEngine.isValidatedForTimeframe(decoded.value.copy(timeframe = tf), tf)
            )
            persistPromotedHistorical(tf, restored, restored.metrics.trainedAtMs)
            val canRb = dao.getBackupsForModel(key).any { b -> b.createdAtMs != restored.metrics.trainedAtMs }
            _uiState.update { st ->
                st.copy(
                    historicalModelsByTf = st.historicalModelsByTf + (tf to restored),
                    canRollbackHistoricalByTf = st.canRollbackHistoricalByTf + (tf to canRb),
                    historicalModel = if (st.selectedHistoricalTrainTimeframe == tf) restored else st.historicalModel,
                    canRollbackHistorical = if (st.selectedHistoricalTrainTimeframe == tf) canRb else st.canRollbackHistorical,
                    statusBannerFa = "مدل تاریخی تایم‌فریم $tf به نسخه قبلی (${restored.version}) بازگردانده شد."
                )
            }
            if (_uiState.value.selectedInterval == tf) {
                analyzeSymbol(forceRefresh = false)
            }
        }
    }

    fun rollbackRadarToPreviousChampion() {
        viewModelScope.launch(Dispatchers.IO) {
            val tf = RadarLearningEngine.normalizeTimeframe(_uiState.value.radarInterval)
            val key = radarModelKeyFor(tf)
            val current = _uiState.value.radarModelFor(tf)
            val candidateBackup = dao.getBackupsForModel(key)
                .firstOrNull { it.createdAtMs != current.metrics.trainedAtMs && it.isChampion }
                ?: dao.getBackupsForModel(key).firstOrNull { it.createdAtMs != current.metrics.trainedAtMs }
            if (candidateBackup == null) {
                _uiState.update { it.copy(statusBannerFa = "بکاپ قبلی رادار برای تایم‌فریم $tf یافت نشد.") }
                return@launch
            }
            val decoded = ModelJsonSerializer.decodeRadarChecked(
                candidateBackup.jsonPayload,
                candidateBackup.checksumSha256,
                tf
            )
            if (!decoded.isValid) {
                _uiState.update { it.copy(statusBannerFa = "بکاپ قبلی رادار ($tf) دارای خطای سلامت داده (SHA-256) است.") }
                return@launch
            }
            val restored = decoded.value.copy(timeframe = tf)
            persistPromotedRadar(tf, restored, restored.metrics.trainedAtMs)
            val hasMore = dao.getBackupsForModel(key).any { b -> b.createdAtMs != restored.metrics.trainedAtMs }
            _uiState.update { st ->
                st.copy(
                    radarModelsByTf = st.radarModelsByTf + (tf to restored),
                    canRollbackRadarByTf = st.canRollbackRadarByTf + (tf to hasMore),
                    radarModel = if (RadarLearningEngine.normalizeTimeframe(st.radarInterval) == tf) restored else st.radarModel,
                    canRollbackRadar = if (RadarLearningEngine.normalizeTimeframe(st.radarInterval) == tf) hasMore else st.canRollbackRadar,
                    statusBannerFa = "مدل رادار تایم‌فریم $tf به نسخه قبلی (${restored.version}) بازگردانده شد."
                )
            }
        }
    }

    fun clearBanner() {
        _uiState.update { it.copy(statusBannerFa = null) }
    }

    fun toggleExcludeMajorCoins() {
        radarJob?.cancel()
        radarJob = null
        val next = !_uiState.value.excludeMajorCoins
        _uiState.update {
            it.copy(
                excludeMajorCoins = next,
                isRadarScanning = false,
                radarScan = null,
                radarScanProgress = com.stormsignal.app.domain.model.RadarScanProgress(),
                radarCoverage = com.stormsignal.app.domain.model.RadarCoverageStats(),
                statusBannerFa = if (next) {
                    "فیلتر حذف ارزهای بزرگ فعال شد. برای شروع اسکن جدید روی «اسکن کامل بازار» بزنید."
                } else {
                    "نمایش همه ارزها فعال شد. برای شروع اسکن جدید روی «اسکن کامل بازار» بزنید."
                }
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { dao.clearRadarQueue() }
        }
    }

    fun setRadarInterval(tf: String) {
        val normTf = RadarLearningEngine.normalizeTimeframe(tf)
        if (_uiState.value.radarInterval == normTf) return
        radarJob?.cancel()
        radarJob = null
        _uiState.update { st ->
            st.copy(
                radarInterval = normTf,
                radarModel = st.radarModelFor(normTf),
                canRollbackRadar = st.canRollbackRadarByTf[normTf] ?: false,
                isRadarScanning = false,
                radarScan = null,
                radarScanProgress = com.stormsignal.app.domain.model.RadarScanProgress(),
                radarCoverage = com.stormsignal.app.domain.model.RadarCoverageStats(),
                statusBannerFa = "تایم‌فریم اسکن به $normTf تغییر کرد (مدل مستقل ${st.radarModelFor(normTf).modelId})."
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { dao.clearRadarQueue() }
        }
    }

    fun ensureTrackingFresh() {
        val st = _uiState.value
        val now = System.currentTimeMillis()
        if (st.isTrackingRefreshing || st.isRadarScanning) return
        if (now - st.lastTrackingCheckMs < 15_000L) return
        refreshTrackedCoins()
    }

    fun updateSymbolSearch(query: String) {
        searchJob?.cancel()
        val instant = marketRepo.searchCoinsInstant(query, 18)
        _uiState.update {
            it.copy(
                searchResults = instant,
                isSearchingCoins = query.trim().length >= 2
            )
        }
        searchJob = viewModelScope.launch(Dispatchers.IO) {
            val clean = query.trim()
            if (clean.length >= 2) {
                delay(220L)
                val full = runCatching { marketRepo.searchCoinsAcrossMarkets(clean, 18) }
                    .getOrDefault(instant)
                _uiState.update {
                    it.copy(
                        searchResults = full,
                        isSearchingCoins = false,
                        marketCatalogSize = maxOf(it.marketCatalogSize, full.size)
                    )
                }
            } else {
                if (_uiState.value.marketCatalogSize == 0) {
                    val cat = runCatching { marketRepo.preloadMarketCatalog() }.getOrDefault(emptyList())
                    val refreshed = marketRepo.searchCoinsInstant(clean, 18)
                    _uiState.update {
                        it.copy(
                            searchResults = refreshed,
                            isSearchingCoins = false,
                            marketCatalogSize = cat.size
                        )
                    }
                } else {
                    _uiState.update { it.copy(isSearchingCoins = false) }
                }
            }
        }
    }

    fun refreshGlance() {
        viewModelScope.launch {
            _uiState.update { it.copy(isGlanceLoading = true) }
            try {
                val assets = marketRepo.fetchMarketGlance()
                val quickTrend = withContext(Dispatchers.IO) {
                    val tickers = runCatching { marketRepo.fetchAllUsdtTickers() }.getOrDefault(emptyList())
                    if (tickers.isNotEmpty()) MarketTrendEngine.compute(tickers) else null
                }
                _uiState.update {
                    it.copy(
                        glanceAssets = assets,
                        marketTrend = quickTrend ?: it.marketTrend,
                        isGlanceLoading = false,
                        exchangeHealth = marketRepo.getExchangeHealthList()
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Glance refresh failed", e)
                _uiState.update { it.copy(isGlanceLoading = false) }
            }
        }
    }

    fun analyzeSymbol(
        rawSymbol: String = _uiState.value.selectedSymbol,
        interval: String = _uiState.value.selectedInterval,
        source: String = _uiState.value.selectedSource,
        forceRefresh: Boolean = true
    ) {
        val canonical = MarketDataRepository.normalizeSymbol(rawSymbol)
        analyzeJob?.cancel()
        auditJob?.cancel()
        analyzeJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    selectedSymbol = canonical,
                    selectedInterval = interval,
                    selectedSource = source,
                    isAnalyzing = true,
                    analysisError = null,
                    deepAuditState = DeepAuditUiState.Idle
                )
            }
            try {
                val result = withContext(Dispatchers.IO) {
                    coroutineScope {
                        val primaryJob = async {
                            marketRepo.fetchCandles(canonical, interval, limit = 260, preferredSource = source, forceRefresh = forceRefresh)
                        }
                        val mtfJob = async { marketRepo.fetchMultiTimeframe(canonical, preferredSource = source) }
                        val btcJob = async {
                            if (canonical == "BTCUSDT") null
                            else runCatching { marketRepo.fetchCandles("BTCUSDT", interval, limit = 160) }.getOrNull()
                        }
                        val newsJob = async { marketRepo.fetchNewsAndSentiment(canonical) }

                        val batch = primaryJob.await()
                        val mtfBatches = mtfJob.await()
                        val btcBars = resolveBtcReferenceBars(
                            canonicalSymbol = canonical,
                            primaryClosedBars = batch.closedBars,
                            fetchedBtcClosedBars = btcJob.await()?.closedBars
                        )
                        val news = newsJob.await()

                        // All 3 brains strictly run on CLOSED bars (non-repainting!)
                        val closed = batch.closedBars
                        val tech = TechnicalBrainEngine.analyze(closed)

                        val mtfAlignments = listOf("15m", "1h", "4h", "1d", "1w").map { tf ->
                            val tfBatch = mtfBatches[tf] ?: if (tf == interval) batch else null
                            if (tfBatch != null && tfBatch.closedBars.size >= 35) {
                                TechnicalBrainEngine.evaluateTimeframe(tf, tfBatch.closedBars)
                            } else {
                                TechnicalBrainEngine.evaluateTimeframe(tf, emptyList())
                            }
                        }

                        val dailyClosed = if (interval == "1d") closed else mtfBatches["1d"]?.closedBars
                        val genesis = Genesis64Engine.evaluate(
                            closedBars = closed,
                            tech = tech,
                            contract = batch.contract,
                            mtfAlignments = mtfAlignments,
                            news = news,
                            btcBars = btcBars,
                            dailyClosedBars = dailyClosed
                        )

                        val histModelForTf = _uiState.value.historicalModelFor(interval)
                        val historical = HistoricalBrainEngine.evaluate(
                            closedBars = closed,
                            model = histModelForTf,
                            btcBars = btcBars,
                            interval = interval
                        )

                        val currentMarketTrend = _uiState.value.marketTrend
                        val (consensus, tradePlan) = TriBrainConsensusEngine.buildConsensusAndPlan(
                            tech = tech,
                            genesis = genesis,
                            historical = historical,
                            mtfAlignments = mtfAlignments,
                            news = news,
                            marketTrend = currentMarketTrend
                        )

                        val forecast = MasterMarketForecastEngine.forecast(
                            closedBars = closed,
                            tech = tech,
                            genesis = genesis,
                            historical = historical,
                            consensus = consensus,
                            plan = tradePlan,
                            mtfAlignments = mtfAlignments,
                            marketTrend = currentMarketTrend
                        )

                        val backtest = TechnicalBrainEngine.runWalkForwardBacktest(closed)
                        val mtfClosedMap = buildMap<String, List<com.stormsignal.app.domain.model.Candle>> {
                            for ((tf, b) in mtfBatches) put(tf, b.closedBars)
                            putIfAbsent(interval, closed)
                        }
                        val techReport = com.stormsignal.app.domain.engine.TechnicalIntelligenceEngine.analyzeReport(
                            symbol = batch.canonicalSymbol,
                            interval = interval,
                            closedBars = closed,
                            contract = batch.contract,
                            mtfClosedBars = mtfClosedMap,
                            btcClosedBars = btcBars
                        )
                        val fullBt = com.stormsignal.app.domain.engine.SameEngineBacktestEngine.run(
                            symbol = batch.canonicalSymbol,
                            timeframe = interval,
                            closedBars = closed,
                            historicalModel = histModelForTf,
                            btcClosedBars = btcBars,
                            dailyClosedBars = dailyClosed,
                            mtfClosedBars = mtfClosedMap
                        )

                        val livePrice = batch.bars.last().close
                        val chg24 = if (interval == "1w") {
                            val dBars = mtfBatches["1d"]?.bars
                            if (dBars != null && dBars.size >= 2) {
                                val prevD = dBars[dBars.lastIndex - 1].close
                                if (prevD > 0.0) ((livePrice - prevD) / prevD) * 100.0 else 0.0
                            } else {
                                val prevW = batch.bars[(batch.bars.lastIndex - 1).coerceAtLeast(0)].close
                                if (prevW > 0.0) ((livePrice - prevW) / prevW) * 100.0 else 0.0
                            }
                        } else {
                            val lookback24hBars = (86400L / MarketDataRepository.intervalToSeconds(interval)).toInt()
                                .coerceIn(1, batch.bars.lastIndex.coerceAtLeast(1))
                            val refIdx = (batch.bars.lastIndex - lookback24hBars).coerceAtLeast(0)
                            val ref24 = batch.bars[refIdx].close
                            if (ref24 > 0.0) ((livePrice - ref24) / ref24) * 100.0 else 0.0
                        }

                        val analysis = UnifiedAnalysisResult(
                            symbol = rawSymbol,
                            canonicalSymbol = batch.canonicalSymbol,
                            interval = interval,
                            source = batch.source,
                            price = livePrice,
                            change24hPct = chg24,
                            bars = batch.bars,
                            closedBars = closed,
                            contract = batch.contract,
                            technical = tech,
                            genesis = genesis,
                            historical = historical,
                            consensus = consensus,
                            tradePlan = tradePlan,
                            mtfAlignments = mtfAlignments,
                            backtest = backtest,
                            news = news,
                            analyzedAtMs = System.currentTimeMillis(),
                            forecast = forecast
                        )

                        val snapshotJson = ModelJsonSerializer.buildDecisionSnapshotJson(analysis)
                        dao.insertSignalHistory(
                            SignalHistoryEntity(
                                symbol = analysis.canonicalSymbol,
                                interval = analysis.interval,
                                source = analysis.source,
                                verdict = analysis.consensus.verdict.name,
                                direction = analysis.consensus.direction.name,
                                unifiedScore = analysis.consensus.unifiedScore0To100,
                                confidence = analysis.consensus.confidence0To100,
                                entryPrice = analysis.tradePlan.entry,
                                stopLoss = analysis.tradePlan.sl,
                                tp1 = analysis.tradePlan.tp1,
                                rr1 = analysis.tradePlan.rr1,
                                evNetPct = analysis.tradePlan.evNetPct,
                                summaryFa = analysis.consensus.summaryFa,
                                analyzedAtMs = analysis.analyzedAtMs,
                                tp2 = analysis.tradePlan.tp2,
                                rejectionCodesCsv = analysis.consensus.rejectionCodes.joinToString(","),
                                genesisQualityGate = analysis.genesis.qualityGateScore0To10,
                                historicalRegime = analysis.historical.regimeKey,
                                isCalibrated = analysis.consensus.isProbabilityCalibrated,
                                decisionSnapshotJson = snapshotJson
                            )
                        )
                        Triple(analysis, techReport, fullBt)
                    }
                }

                _uiState.update {
                    it.copy(
                        analysis = result.first,
                        technicalReport = result.second,
                        fullBacktestReport = result.third,
                        isAnalyzing = false,
                        analysisError = null,
                        exchangeHealth = marketRepo.getExchangeHealthList()
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Analysis failed for $canonical", e)
                _uiState.update {
                    it.copy(
                        isAnalyzing = false,
                        analysisError = e.localizedMessage ?: "خطا در تحلیل نماد $canonical",
                        exchangeHealth = marketRepo.getExchangeHealthList()
                    )
                }
            }
        }
    }

    /**
     * Registers the currently analyzed symbol's signal into the Introduced-Coins Live Tracker.
     */
    fun trackCurrentAnalysis() {
        val a = _uiState.value.analysis ?: return
        val plan = a.tradePlan
        val dir = if (plan.side != SignalDirection.NEUTRAL) plan.side else a.consensus.direction
        if (dir == SignalDirection.NEUTRAL) {
            _uiState.update { it.copy(statusBannerFa = "سیگنال فعلی خنثی (WAIT) است؛ فقط سیگنال‌های جهت‌دار ثبت می‌شوند.") }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val nowMs = System.currentTimeMillis()
            val dayKey = SimpleDateFormat("yyyy-MM-dd-HH", Locale.US).format(Date(nowMs))
            val featuresCsv = if (a.closedBars.size >= 45) {
                runCatching {
                    RadarLearningEngine.scoreLatest(a.closedBars, _uiState.value.radarModelFor(a.interval), Double.NaN).featuresCsv
                }.getOrDefault("")
            } else ""

            val dirSign = if (dir == SignalDirection.LONG) 1.0 else -1.0
            val curRetPct = if (plan.entry > 0.0) ((a.price - plan.entry) / plan.entry) * 100.0 * dirSign else 0.0
            val snapshotJson = ModelJsonSerializer.buildDecisionSnapshotJson(a)
            val genesisApproval = if (a.genesis.qualityGateScore0To10 >= 5.5) "APPROVED" else "REJECTED"
            val ep = RadarEpisodeEntity(
                episodeKey = "${a.canonicalSymbol}|${dir.name}|SIG|${a.interval.uppercase()}|$dayKey",
                symbol = a.canonicalSymbol,
                direction = dir.name,
                bucket = "SIGNAL_${a.interval.uppercase()}",
                entryPrice = plan.entry,
                scoreAtEntry = a.consensus.unifiedScore0To100,
                atrPctAtEntry = a.technical.atrPct,
                featuresCsv = featuresCsv,
                openedAtMs = nowMs,
                realizedReturnPct = curRetPct,
                outcome = "OPEN",
                targetPrice = plan.tp1,
                stopPrice = plan.sl,
                lastCheckedPrice = a.price,
                lastCheckedAtMs = nowMs,
                peakReturnPct = max(0.0, curRetPct),
                sourceType = "SIGNAL",
                tp2Price = plan.tp2,
                decisionSnapshotJson = snapshotJson,
                genesisApprovalStatus = genesisApproval,
                genesisQualityScore = a.genesis.qualityGateScore0To10
            )
            dao.upsertRadarEpisodes(listOf(ep))
            _uiState.update {
                it.copy(statusBannerFa = "${a.canonicalSymbol} (${dir.labelFa}) در لیست پیگیری زنده ثبت شد.")
            }
        }
    }

    fun runGeminiDeepAudit() {
        val current = _uiState.value.analysis ?: return
        val trend = _uiState.value.marketTrend
        auditJob?.cancel()
        auditJob = viewModelScope.launch {
            aiService.streamDeepAudit(current, trend).collect { state ->
                _uiState.update { it.copy(deepAuditState = state) }
            }
        }
    }

    fun cancelDeepAudit() {
        val active = auditJob ?: return
        auditJob = null
        active.cancel()
        _uiState.update {
            if (it.deepAuditState is DeepAuditUiState.Loading || it.deepAuditState is DeepAuditUiState.Streaming) {
                it.copy(deepAuditState = DeepAuditUiState.Idle)
            } else {
                it
            }
        }
    }

    fun cancelRadarScan() {
        val activeJob = radarJob ?: return
        activeRadarScanToken.incrementAndGet()
        radarJob = null
        activeJob.cancel()
        _uiState.update {
            it.copy(
                isRadarScanning = false,
                radarScanProgress = com.stormsignal.app.domain.model.RadarScanProgress(
                    isRunning = false,
                    statusTextFa = "اسکن توسط کاربر متوقف شد."
                ),
                statusBannerFa = "اسکن کامل بازار متوقف شد؛ پیشرفت صف ذخیره شده است."
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { dao.getRadarScanState() }.getOrNull()?.let { st ->
                _uiState.update {
                    it.copy(
                        radarCoverage = com.stormsignal.app.domain.model.RadarCoverageStats(
                            totalEligible = st.totalEligible,
                            scanned = st.scanned,
                            pending = st.pending,
                            failed = st.failed,
                            skipped = st.skipped,
                            coveragePercent = st.coveragePercent,
                            lastCursor = st.lastCursor,
                            lastScanTimeMs = st.lastScanTimeMs,
                            activeBatchSize = st.activeBatchSize
                        )
                    )
                }
            }
        }
    }

    fun runRadarScan() {
        radarJob?.cancel()
        val scanToken = activeRadarScanToken.incrementAndGet()
        radarJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isRadarScanning = true,
                    radarError = null,
                    radarScanProgress = com.stormsignal.app.domain.model.RadarScanProgress(
                        isRunning = true,
                        statusTextFa = "در حال دریافت لیست کل ارزهای واجد شرایط..."
                    )
                )
            }
            try {
                val excludeMajors = _uiState.value.excludeMajorCoins
                val scanTf = _uiState.value.radarInterval
                val output = withContext(Dispatchers.IO) {
                    radarEngine.runLiveScan(
                        radarModel = _uiState.value.radarModelFor(scanTf),
                        histModel = _uiState.value.historicalModelFor(scanTf),
                        interval = scanTf,
                        excludeMajors = excludeMajors,
                        stormDao = dao,
                        scanAllEligible = true,
                        maxRetriesPerSymbol = 2,
                        onProgress = { prog ->
                            if (activeRadarScanToken.get() == scanToken) {
                                _uiState.update { it.copy(radarScanProgress = prog) }
                            }
                        }
                    )
                }
                if (activeRadarScanToken.get() != scanToken) return@launch
                // Log actionable direction-keyed episodes only once after the full sweep finishes
                withContext(Dispatchers.IO) {
                    val nowMs = System.currentTimeMillis()
                    val dayKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMs))
                    val newEpisodes = output.candidates
                        .filter {
                            it.direction != SignalDirection.NEUTRAL &&
                                it.bucket != RadarBucket.WATCH &&
                                it.unifiedScore >= 55.5
                        }
                        .map { c ->
                            val targetPct = max(1.8, c.atrPct * 1.6) / 100.0
                            val tp2Pct = max(3.2, c.atrPct * 2.8) / 100.0
                            val stopPct = max(1.2, c.atrPct * 1.4) / 100.0
                            val targetP = if (c.direction == SignalDirection.LONG) c.price * (1.0 + targetPct) else c.price * (1.0 - targetPct)
                            val tp2P = if (c.direction == SignalDirection.LONG) c.price * (1.0 + tp2Pct) else c.price * (1.0 - tp2Pct)
                            val stopP = if (c.direction == SignalDirection.LONG) c.price * (1.0 - stopPct) else c.price * (1.0 + stopPct)
                            RadarEpisodeEntity(
                                episodeKey = "${c.symbol}|${c.direction.name}|${output.scanInterval}|$dayKey",
                                symbol = c.symbol,
                                direction = c.direction.name,
                                bucket = c.bucket.name,
                                entryPrice = c.price,
                                scoreAtEntry = c.unifiedScore,
                                atrPctAtEntry = c.atrPct,
                                featuresCsv = c.featuresCsv,
                                openedAtMs = nowMs,
                                realizedReturnPct = 0.0,
                                outcome = "OPEN",
                                targetPrice = targetP,
                                stopPrice = stopP,
                                lastCheckedPrice = c.price,
                                lastCheckedAtMs = nowMs,
                                peakReturnPct = 0.0,
                                sourceType = "RADAR",
                                tp2Price = tp2P,
                                genesisApprovalStatus = c.genesisAudit?.approvalStatus?.name ?: "UNKNOWN",
                                genesisQualityScore = c.genesisAudit?.qualityScore0To10 ?: 0.0
                            )
                        }
                    if (newEpisodes.isNotEmpty()) {
                        dao.insertRadarEpisodesIfAbsent(newEpisodes)
                    }
                    // Cache real StormRadarEngine lifecycle stages for background OpportunityAlertWorker
                    val lifecycleMap = output.candidates.associate { it.symbol.uppercase(Locale.US) to it.lifecycle.name }
                    runCatching { prefsRepo.saveCachedLifecycles(lifecycleMap) }

                    // Evaluate foreground opportunity alert banner via shared pure policy
                    val currentPrefs = runCatching { prefsRepo.getSnapshot() }.getOrNull()
                    if (currentPrefs != null) {
                        val inputs = output.candidates.map { cand ->
                            OpportunityAlertPolicy.fromRadarCandidate(cand, interval = output.scanInterval)
                        }
                        val eval = OpportunityAlertPolicy.evaluate(
                            candidates = inputs,
                            history = currentPrefs.alertHistory,
                            alertsEnabled = currentPrefs.alertsEnabled,
                            nowMs = nowMs
                        )
                        if (eval.shouldNotify) {
                            runCatching { prefsRepo.recordBackgroundCheck(currentPrefs.lastBackgroundCheckMs, eval.updatedHistory) }
                            _inAppOpportunityAlert.value = eval.alertable.firstOrNull()
                        }
                    }
                    refreshTrackedCoinsInternal(showBanner = false)
                }
                if (activeRadarScanToken.get() == scanToken) {
                    radarJob = null
                    _uiState.update {
                        it.copy(
                            radarScan = output,
                            radarCoverage = output.coverageStats,
                            marketTrend = output.marketTrend ?: it.marketTrend,
                            isRadarScanning = false,
                            radarScanProgress = com.stormsignal.app.domain.model.RadarScanProgress(
                                isRunning = false,
                                totalEligible = output.deepTargetsCount,
                                processed = output.deepTargetsCount,
                                scanned = output.totalTickersScanned,
                                pending = 0,
                                failed = output.coverageStats.failed,
                                skipped = output.coverageStats.skipped,
                                coveragePercent = output.coverageStats.coveragePercent,
                                statusTextFa = "اسکن کامل بازار پایان یافت: ${output.totalTickersScanned} موفق، ${output.failedOrSkippedCount} ناموفق/ردشده."
                            ),
                            statusBannerFa = "اسکن کامل بازار پایان یافت: ${output.totalTickersScanned} ارز بررسی شد، ${output.failedOrSkippedCount} ناموفق/ردشده.",
                            exchangeHealth = marketRepo.getExchangeHealthList()
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Radar scan failed", e)
                if (activeRadarScanToken.get() == scanToken) {
                    radarJob = null
                    _uiState.update {
                        it.copy(
                            isRadarScanning = false,
                            radarScanProgress = com.stormsignal.app.domain.model.RadarScanProgress(isRunning = false),
                            radarError = e.localizedMessage ?: "خطا در اسکن زنده رادار"
                        )
                    }
                }
            }
        }
    }

    fun refreshTrackedCoins() {
        viewModelScope.launch {
            _uiState.update { it.copy(isTrackingRefreshing = true) }
            try {
                withContext(Dispatchers.IO) {
                    refreshTrackedCoinsInternal(showBanner = true)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(statusBannerFa = "خطا در به‌روزرسانی پیگیری ارزها: ${e.localizedMessage}") }
            } finally {
                _uiState.update { it.copy(isTrackingRefreshing = false) }
            }
        }
    }

    private suspend fun refreshTrackedCoinsInternal(showBanner: Boolean): Pair<Int, Int> {
        val openEntities = dao.getOpenRadarEpisodes()
        if (openEntities.isEmpty()) {
            if (showBanner) {
                _uiState.update { it.copy(statusBannerFa = "هنوز ارز بازی در لیست پیگیری نیست. اسکن رادار یا دکمه پیگیری را بزنید.") }
            }
            return 0 to 0
        }

        val priceMap = marketRepo.fetchAllUsdtTickers()
            .associate { it.symbol to it.price }
            .toMutableMap()

        // Fetch intra-period high/low window for open symbols (also serves as fallback price for XAGUSD/GOLD)
        val extremesMap = ConcurrentHashMap<String, Pair<Double, Double>>()
        val earliestOpenSecBySymbol = openEntities.groupBy { it.symbol }
            .mapValues { (_, list) -> (list.minOf { it.openedAtMs } / 1000L) - 3600L }
        val extremesGate = Semaphore(4)
        coroutineScope {
            earliestOpenSecBySymbol.entries.take(24).map { (sym, earliestSec) ->
                async {
                    extremesGate.withPermit {
                        runCatching {
                            val b = marketRepo.fetchCandles(sym, "1h", limit = 48)
                            b.bars.lastOrNull()?.close?.let { price ->
                                if (price > 0.0 && sym !in priceMap) priceMap[sym] = price
                            }
                            val window = b.bars.filter { it.timeSec >= earliestSec }
                            if (window.isNotEmpty()) {
                                val lo = window.minOf { it.low }
                                val hi = window.maxOf { it.high }
                                if (lo > 0.0 && hi >= lo) extremesMap[sym] = lo to hi
                            }
                        }
                    }
                }
            }.awaitAll()
        }

        val openModels = openEntities.map(::entityToDomain)
        val activeRadarTf = RadarLearningEngine.normalizeTimeframe(_uiState.value.radarInterval)
        val activeRadarKey = radarModelKeyFor(activeRadarTf)
        val (checked, learnReport) = RadarLearningEngine.resolveAndSelfLearnDetailed(
            openEpisodes = openModels,
            livePriceMap = priceMap,
            currentModel = _uiState.value.radarModelFor(activeRadarTf),
            barExtremesMap = extremesMap
        )
        val updatedModel = learnReport.updatedModel

        if (checked.isNotEmpty()) {
            dao.upsertRadarEpisodes(checked.map(::domainToEntity))
        }
        val nowMs = System.currentTimeMillis()
        _uiState.update { it.copy(lastTrackingCheckMs = nowMs) }
        val resolvedCount = learnReport.resolvedEpisodes
        val modelChanged = learnReport.pumpUpdated || learnReport.dumpUpdated
        if (resolvedCount > 0 && modelChanged) {
            persistPromotedRadar(activeRadarTf, updatedModel, nowMs)
            val hasRadarRb = dao.getBackupsForModel(activeRadarKey).any { it.createdAtMs != updatedModel.metrics.trainedAtMs }
            _uiState.update { st ->
                st.copy(
                    radarModelsByTf = st.radarModelsByTf + (activeRadarTf to updatedModel),
                    canRollbackRadarByTf = st.canRollbackRadarByTf + (activeRadarTf to hasRadarRb),
                    radarModel = if (RadarLearningEngine.normalizeTimeframe(st.radarInterval) == activeRadarTf) updatedModel else st.radarModel,
                    canRollbackRadar = if (RadarLearningEngine.normalizeTimeframe(st.radarInterval) == activeRadarTf) hasRadarRb else st.canRollbackRadar
                )
            }
        }

        if (showBanner) {
            _uiState.update {
                it.copy(
                    statusBannerFa = when {
                        checked.isEmpty() -> "قیمت لحظه‌ای از صرافی‌ها دریافت نشد؛ اتصال شبکه را بررسی کنید."
                        modelChanged -> "${checked.size} ارز پیگیری شد ($resolvedCount حل‌شده · مدل با گیت OOS به‌روزرسانی شد)."
                        resolvedCount > 0 -> "${checked.size} ارز پیگیری شد ($resolvedCount حل‌شده · مدل تغییر نکرد: ${learnReport.pumpReasonFa})."
                        else -> "قیمت لحظه‌ای ${checked.size} ارز معرفی‌شده به‌روزرسانی شد."
                    }
                )
            }
        }
        return checked.size to resolvedCount
    }

    /**
     * Live Multi-Year Walk-Forward Historical Brain Training on-device across 24 diverse multi-sector coins (parallel fetch!).
     * Uses Mutex guard, training checkpoints, and Champion vs Challenger promotion verification.
     */
    fun trainHistoricalBrainLive(
        targetTimeframe: String = _uiState.value.selectedHistoricalTrainTimeframe
    ) {
        if (!trainingMutex.tryLock()) {
            _uiState.update { it.copy(statusBannerFa = "یک فرآیند آموزش مدل هم‌اکنون در حال اجراست.") }
            return
        }
        val normTf = HistoricalBrainEngine.normalizeTimeframe(targetTimeframe)
        val maxBarsForTf = when (normTf) {
            "1w" -> 500
            "1d" -> 1800
            else -> 1500
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    trainingProgress = TrainingProgress(true, "Historical Brain ($normTf)", 0.02f, "در حال دریافت تاریخچه واقعی تایم‌فریم $normTf برای ۲۴ ارز...")
                )
            }
            try {
                val leaders = listOf(
                    "BTCUSDT", "ETHUSDT", "BNBUSDT", "SOLUSDT", "XRPUSDT", "ADAUSDT",
                    "AVAXUSDT", "DOGEUSDT", "LINKUSDT", "LTCUSDT", "DOTUSDT", "ICPUSDT",
                    "ATOMUSDT", "NEARUSDT", "AAVEUSDT", "UNIUSDT", "FILUSDT", "FETUSDT",
                    "INJUSDT", "OPUSDT", "ARBUSDT", "SUIUSDT", "RUNEUSDT", "STXUSDT"
                )
                val seriesMap = withContext(Dispatchers.IO) {
                    val map = ConcurrentHashMap<String, List<com.stormsignal.app.domain.model.Candle>>()
                    val doneCount = AtomicInteger(0)
                    val sem = Semaphore(6)
                    coroutineScope {
                        leaders.map { sym ->
                            async {
                                sem.withPermit {
                                    runCatching {
                                        val bars = marketRepo.fetchHistoricalForTimeframe(sym, normTf, maxBars = maxBarsForTf)
                                        if (bars.size >= 140) map[sym] = bars
                                    }
                                    val done = doneCount.incrementAndGet()
                                    val p = 0.04f + 0.36f * (done.toFloat() / leaders.size)
                                    _uiState.update {
                                        it.copy(
                                            trainingProgress = TrainingProgress(
                                                true,
                                                "Historical Brain ($normTf)",
                                                p,
                                                "دریافت تاریخچه $normTf نماد $sym ($done/${leaders.size})..."
                                            )
                                        )
                                    }
                                }
                            }
                        }.awaitAll()
                    }
                    dao.upsertCheckpoint(
                        TrainingCheckpointEntity(
                            checkpointKey = "hist_fetch_$normTf",
                            payloadJson = "{\"timeframe\":\"$normTf\",\"fetchedSymbols\":${map.size}}",
                            progress = 0.40f,
                            updatedAtMs = System.currentTimeMillis()
                        )
                    )
                    LinkedHashMap(map)
                }

                val currentChampion = _uiState.value.historicalModelFor(normTf)
                val trained = withContext(Dispatchers.Default) {
                    HistoricalBrainEngine.trainWalkForward(
                        symbolSeriesMap = seriesMap,
                        btcDaily = seriesMap["BTCUSDT"],
                        dataSourceLabel = "دیتای زنده تایم‌فریم $normTf (${seriesMap.size} نماد - Purged Walk-Forward V4.1)",
                        timeframe = normTf
                    ) { p, msg ->
                        _uiState.update {
                            it.copy(trainingProgress = TrainingProgress(true, "Historical Brain ($normTf)", 0.40f + p * 0.58f, msg))
                        }
                    }
                }

                val (promoted, promoReasonFa) = HistoricalBrainEngine.compareChallengerVsChampion(currentChampion, trained)
                val nowMs = System.currentTimeMillis()
                val key = histModelKeyFor(normTf)
                val promotedModel = if (promoted) {
                    trained.copy(
                        isChampion = true,
                        timeframe = normTf,
                        metrics = trained.metrics.copy(championPromoted = true)
                    )
                } else {
                    trained.copy(
                        isChampion = false,
                        timeframe = normTf,
                        metrics = trained.metrics.copy(championPromoted = false)
                    )
                }
                withContext(Dispatchers.IO) {
                    if (promoted) {
                        persistPromotedHistorical(normTf, promotedModel, nowMs)
                    } else {
                        val json = ModelJsonSerializer.encodeHistorical(promotedModel)
                        dao.upsertModelBackup(
                            ModelBackupEntity(
                                backupKey = "${key}_challenger_$nowMs",
                                modelKey = key,
                                jsonPayload = json,
                                checksumSha256 = ModelJsonSerializer.sha256Hex(json),
                                schemaVersion = ModelJsonSerializer.SCHEMA_VERSION,
                                createdAtMs = nowMs,
                                isChampion = false
                            )
                        )
                    }
                    dao.deleteCheckpoint("hist_fetch_$normTf")
                }

                if (promoted) {
                    _uiState.update { st ->
                        st.copy(
                            historicalModelsByTf = st.historicalModelsByTf + (normTf to promotedModel),
                            canRollbackHistoricalByTf = st.canRollbackHistoricalByTf + (normTf to true),
                            historicalModel = if (st.selectedHistoricalTrainTimeframe == normTf) promotedModel else st.historicalModel,
                            canRollbackHistorical = if (st.selectedHistoricalTrainTimeframe == normTf) true else st.canRollbackHistorical,
                            statusBannerFa = "[$normTf] $promoReasonFa"
                        )
                    }
                    if (_uiState.value.selectedInterval == normTf) {
                        analyzeSymbol(forceRefresh = false)
                    }
                } else {
                    _uiState.update {
                        it.copy(statusBannerFa = "[$normTf] $promoReasonFa")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Historical training failed for $normTf", e)
                _uiState.update {
                    it.copy(statusBannerFa = "خطا در آموزش مدل تاریخی ($normTf): ${e.localizedMessage}")
                }
            } finally {
                _uiState.update { it.copy(trainingProgress = TrainingProgress()) }
                trainingMutex.unlock()
            }
        }
    }

    /**
     * Deep Multi-Sector Walk-Forward ATR-Normalized Radar Trainer (V7.1):
     * Stratifies 60 diverse coins across Major, Mid-Cap, and Small-Cap tiers (up to 1,000 4h bars each).
     */
    fun trainRadarModelLive() {
        if (!trainingMutex.tryLock()) {
            _uiState.update { it.copy(statusBannerFa = "یک فرآیند آموزش مدل هم‌اکنون در حال اجراست.") }
            return
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    trainingProgress = TrainingProgress(true, "Radar Engine V7.1", 0.02f, "انتخاب ۶۰ ارز متنوع از کل بازار (شاخص، میان‌مارکت و کوچک‌مارکت)...")
                )
            }
            try {
                val seriesMap = withContext(Dispatchers.IO) {
                    val liveTickers = runCatching {
                        marketRepo.fetchAllUsdtTickers()
                            .filter {
                                it.symbol.endsWith("USDT") &&
                                    it.symbol !in StormRadarEngine.STABLE_OR_PEGGED &&
                                    it.quoteVolume24h >= 1_500_000.0
                            }
                            .sortedByDescending { it.quoteVolume24h }
                    }.getOrDefault(emptyList())

                    val nonMajors = liveTickers.filter { it.symbol !in StormRadarEngine.MAJOR_COINS }
                    val midCaps = nonMajors.filter { it.quoteVolume24h >= 20_000_000.0 }.map { it.symbol }.take(28)
                    val smallCaps = nonMajors.filter { it.quoteVolume24h in 1_500_000.0..20_000_000.0 }
                        .sortedByDescending { kotlin.math.abs(it.change24hPct) }
                        .map { it.symbol }
                        .take(22)
                    val multiSectorFallback = listOf(
                        "BTCUSDT", "ETHUSDT", "SOLUSDT", "BNBUSDT", "XRPUSDT", "ADAUSDT", "AVAXUSDT", "LINKUSDT",
                        "FETUSDT", "RENDERUSDT", "TAOUSDT", "WLDUSDT", "ARKMUSDT", "GRTUSDT", "ARUSDT", "FILUSDT",
                        "OPUSDT", "ARBUSDT", "STRKUSDT", "IMXUSDT", "STXUSDT", "SEIUSDT", "SUIUSDT", "APTUSDT",
                        "NEARUSDT", "INJUSDT", "TIAUSDT", "ATOMUSDT", "RUNEUSDT", "AAVEUSDT", "UNIUSDT", "PENDLEUSDT",
                        "ENAUSDT", "JUPUSDT", "CRVUSDT", "LDOUSDT", "MKRUSDT", "SNXUSDT", "DYDXUSDT", "GMXUSDT",
                        "DOGEUSDT", "PEPEUSDT", "WIFUSDT", "FLOKIUSDT", "BONKUSDT", "ORDIUSDT", "NOTUSDT", "GALAUSDT",
                        "SANDUSDT", "AXSUSDT", "JASMYUSDT", "CFXUSDT", "ICPUSDT", "ALGOUSDT", "HBARUSDT", "VETUSDT",
                        "CHZUSDT", "ENSUSDT", "PYTHUSDT", "ZROUSDT"
                    )
                    val targets = (listOf("BTCUSDT", "ETHUSDT", "SOLUSDT") + midCaps + smallCaps + multiSectorFallback)
                        .distinct()
                        .take(60)

                    val targetTf = RadarLearningEngine.normalizeTimeframe(_uiState.value.radarInterval)
                    val fetchLimit = if (targetTf == "1w") 260 else 1000
                    val map = ConcurrentHashMap<String, List<com.stormsignal.app.domain.model.Candle>>()
                    val doneCount = AtomicInteger(0)
                    val sem = Semaphore(4)
                    coroutineScope {
                        targets.map { sym ->
                            async {
                                sem.withPermit {
                                    runCatching {
                                        val batch = marketRepo.fetchCandles(sym, targetTf, limit = fetchLimit)
                                        if (batch.closedBars.size >= 100) map[sym] = batch.closedBars
                                    }
                                    val done = doneCount.incrementAndGet()
                                    _uiState.update {
                                        it.copy(
                                            trainingProgress = TrainingProgress(
                                                true,
                                                "Radar Engine V7.1 ($targetTf)",
                                                0.04f + 0.36f * (done.toFloat() / targets.size),
                                                "دریافت تاریخچه $targetTf برای $sym ($done/${targets.size})..."
                                            )
                                        )
                                    }
                                }
                            }
                        }.awaitAll()
                    }
                    dao.upsertCheckpoint(
                        TrainingCheckpointEntity(
                            checkpointKey = "radar_fetch_$targetTf",
                            payloadJson = "{\"fetchedSymbols\":${map.size},\"timeframe\":\"$targetTf\"}",
                            progress = 0.40f,
                            updatedAtMs = System.currentTimeMillis()
                        )
                    )
                    LinkedHashMap(map)
                }

                val targetTf = RadarLearningEngine.normalizeTimeframe(_uiState.value.radarInterval)
                val targetKey = radarModelKeyFor(targetTf)
                val trained = withContext(Dispatchers.Default) {
                    RadarLearningEngine.trainWalkForward(
                        symbolSeriesMap = seriesMap,
                        btcBars = seriesMap["BTCUSDT"],
                        timeframe = targetTf
                    ) { p, msg ->
                        _uiState.update {
                            it.copy(trainingProgress = TrainingProgress(true, "Radar Engine V7.1 ($targetTf)", 0.40f + p * 0.58f, msg))
                        }
                    }
                }

                val nowMs = System.currentTimeMillis()
                withContext(Dispatchers.IO) {
                    if (trained.metrics.championPromoted) {
                        persistPromotedRadar(targetTf, trained, nowMs)
                    } else {
                        val json = ModelJsonSerializer.encodeRadar(trained.copy(isChampion = false, timeframe = targetTf))
                        dao.upsertModelBackup(
                            ModelBackupEntity(
                                backupKey = "${targetKey}_challenger_$nowMs",
                                modelKey = targetKey,
                                jsonPayload = json,
                                checksumSha256 = ModelJsonSerializer.sha256Hex(json),
                                schemaVersion = ModelJsonSerializer.SCHEMA_VERSION,
                                createdAtMs = nowMs,
                                isChampion = false
                            )
                        )
                    }
                    dao.deleteCheckpoint("radar_fetch_$targetTf")
                }

                if (trained.metrics.championPromoted) {
                    _uiState.update { st ->
                        st.copy(
                            radarModelsByTf = st.radarModelsByTf + (targetTf to trained),
                            canRollbackRadarByTf = st.canRollbackRadarByTf + (targetTf to true),
                            radarModel = if (RadarLearningEngine.normalizeTimeframe(st.radarInterval) == targetTf) trained else st.radarModel,
                            canRollbackRadar = if (RadarLearningEngine.normalizeTimeframe(st.radarInterval) == targetTf) true else st.canRollbackRadar,
                            statusBannerFa = "رادار مستقل $targetTf تأیید شد (${trained.metrics.oosPumpTradeCount}/${trained.metrics.oosDumpTradeCount} معامله OOS)."
                        )
                    }
                } else {
                    val previewNote = if (trained.metrics.isExploratoryPreview) " (آزمایشی — INSUFFICIENT_VALIDATION)" else ""
                    _uiState.update {
                        it.copy(statusBannerFa = "مدل رادار $targetTf آستانه پذیرش (≥200 معامله/جهت و PF≥1.50) را رد نکرد$previewNote؛ مدل قبلی حفظ شد.")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Radar training failed", e)
                _uiState.update {
                    it.copy(statusBannerFa = "خطا در آموزش مدل رادار: ${e.localizedMessage}")
                }
            } finally {
                _uiState.update { it.copy(trainingProgress = TrainingProgress()) }
                trainingMutex.unlock()
            }
        }
    }

    fun runDailySelfLearning() {
        refreshTrackedCoins()
    }

    fun importAndTrainCustomHistory(rawContent: String, fileName: String) {
        if (!trainingMutex.tryLock()) {
            _uiState.update { it.copy(statusBannerFa = "یک فرآیند آموزش مدل هم‌اکنون در حال اجراست.") }
            return
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(trainingProgress = TrainingProgress(true, "CSV/JSON Import", 0.15f, "در حال پردازش فایل $fileName..."))
            }
            try {
                val candles = withContext(Dispatchers.Default) { ModelJsonSerializer.parseImportedCandles(rawContent) }
                if (candles.size < 140) {
                    _uiState.update {
                        it.copy(
                            statusBannerFa = "فایل ورودی حداقل باید ۱۴۰ کندل معتبر OHLCV داشته باشد (یافت‌شده: ${candles.size})."
                        )
                    }
                    return@launch
                }
                val targetTf = HistoricalBrainEngine.normalizeTimeframe(_uiState.value.selectedHistoricalTrainTimeframe)
                val expectedStepSec = com.stormsignal.app.domain.engine.StormRegistries.specFor(targetTf).seconds
                val sortedCandles = candles.sortedBy { it.timeSec }
                val hasDuplicateTimestamps = sortedCandles.zipWithNext().any { (a, b) -> b.timeSec <= a.timeSec }
                if (hasDuplicateTimestamps) {
                    _uiState.update {
                        it.copy(
                            statusBannerFa = "فایل ورودی شامل تایم‌استمپ تکراری یا نامرتب است؛ مدل قهرمان فعلی بدون تغییر حفظ شد."
                        )
                    }
                    return@launch
                }
                val diffs = sortedCandles.zipWithNext { a, b -> b.timeSec - a.timeSec }.sorted()
                val medianStepSec = diffs.getOrNull(diffs.size / 2) ?: 0L
                val cadenceRatio = if (expectedStepSec > 0L) medianStepSec.toDouble() / expectedStepSec.toDouble() else 0.0
                if (cadenceRatio !in 0.85..1.15) {
                    _uiState.update {
                        it.copy(
                            statusBannerFa = "فاصله زمانی کندل‌های فایل (${medianStepSec}s) با تایم‌فریم انتخاب‌شده ($targetTf / ${expectedStepSec}s) هم‌خوانی ندارد؛ مدل قهرمان حفظ شد."
                        )
                    }
                    return@launch
                }

                val currentHistChampion = _uiState.value.historicalModelFor(targetTf)
                val map = mapOf(fileName.substringBeforeLast(".").uppercase() to sortedCandles)
                val (hist, radar) = withContext(Dispatchers.Default) {
                    val h = HistoricalBrainEngine.trainWalkForward(
                        symbolSeriesMap = map,
                        btcDaily = null,
                        dataSourceLabel = "دیتای ورودی کاربر ($fileName - $targetTf)",
                        timeframe = targetTf
                    )
                    val r = RadarLearningEngine.trainWalkForward(map, null, timeframe = targetTf)
                    h to r
                }

                val (histPromoted, histReasonFa) = HistoricalBrainEngine.compareChallengerVsChampion(currentHistChampion, hist)
                val radarPromoted = radar.metrics.championPromoted
                val histToSave = hist.copy(
                    isChampion = histPromoted,
                    timeframe = targetTf,
                    metrics = hist.metrics.copy(championPromoted = histPromoted)
                )
                val radarToSave = radar.copy(isChampion = radarPromoted, timeframe = targetTf)
                val nowMs = System.currentTimeMillis()
                val histKey = histModelKeyFor(targetTf)
                val radarKey = radarModelKeyFor(targetTf)
                withContext(Dispatchers.IO) {
                    if (histPromoted) {
                        persistPromotedHistorical(targetTf, histToSave, nowMs)
                    } else {
                        val json = ModelJsonSerializer.encodeHistorical(histToSave)
                        dao.upsertModelBackup(
                            ModelBackupEntity(
                                backupKey = "${histKey}_import_challenger_$nowMs",
                                modelKey = histKey,
                                jsonPayload = json,
                                checksumSha256 = ModelJsonSerializer.sha256Hex(json),
                                schemaVersion = ModelJsonSerializer.SCHEMA_VERSION,
                                createdAtMs = nowMs,
                                isChampion = false
                            )
                        )
                    }
                    if (radarPromoted) {
                        persistPromotedRadar(targetTf, radarToSave, nowMs + 1L)
                    } else {
                        val json = ModelJsonSerializer.encodeRadar(radarToSave)
                        dao.upsertModelBackup(
                            ModelBackupEntity(
                                backupKey = "${radarKey}_import_challenger_${nowMs + 1L}",
                                modelKey = radarKey,
                                jsonPayload = json,
                                checksumSha256 = ModelJsonSerializer.sha256Hex(json),
                                schemaVersion = ModelJsonSerializer.SCHEMA_VERSION,
                                createdAtMs = nowMs + 1L,
                                isChampion = false
                            )
                        )
                    }
                }
                _uiState.update { st ->
                    val histStatus = if (histPromoted) "تاریخی: ارتقا یافت" else "تاریخی: رقیب ذخیره شد (قهرمان حفظ شد)"
                    val radarStatus = if (radarPromoted) "رادار: ارتقا یافت" else "رادار: رقیب ذخیره شد (قهرمان حفظ شد)"
                    st.copy(
                        historicalModelsByTf = if (histPromoted) st.historicalModelsByTf + (targetTf to histToSave) else st.historicalModelsByTf,
                        canRollbackHistoricalByTf = if (histPromoted) st.canRollbackHistoricalByTf + (targetTf to true) else st.canRollbackHistoricalByTf,
                        historicalModel = if (histPromoted && st.selectedHistoricalTrainTimeframe == targetTf) histToSave else st.historicalModel,
                        radarModelsByTf = if (radarPromoted) st.radarModelsByTf + (targetTf to radarToSave) else st.radarModelsByTf,
                        canRollbackRadarByTf = if (radarPromoted) st.canRollbackRadarByTf + (targetTf to true) else st.canRollbackRadarByTf,
                        radarModel = if (radarPromoted && RadarLearningEngine.normalizeTimeframe(st.radarInterval) == targetTf) radarToSave else st.radarModel,
                        canRollbackHistorical = if (histPromoted && st.selectedHistoricalTrainTimeframe == targetTf) true else st.canRollbackHistorical,
                        canRollbackRadar = if (radarPromoted && RadarLearningEngine.normalizeTimeframe(st.radarInterval) == targetTf) true else st.canRollbackRadar,
                        statusBannerFa = "ایمپورت $fileName ($targetTf) — $histStatus | $radarStatus. ($histReasonFa)"
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(statusBannerFa = "خطا در خواندن فایل CSV/JSON: ${e.localizedMessage}")
                }
            } finally {
                _uiState.update { it.copy(trainingProgress = TrainingProgress()) }
                trainingMutex.unlock()
            }
        }
    }

    fun resetModelsToCalibratedDefault() {
        viewModelScope.launch(Dispatchers.IO) {
            val nowMs = System.currentTimeMillis()
            val histMap = LinkedHashMap<String, HistoricalModelState>()
            val rbMap = LinkedHashMap<String, Boolean>()
            HistoricalBrainEngine.SUPPORTED_TIMEFRAMES.forEachIndexed { idx, tf ->
                val def = HistoricalBrainEngine.defaultModelState(tf)
                val ts = nowMs + idx
                persistPromotedHistorical(tf, def, ts)
                histMap[tf] = def
                rbMap[tf] = dao.getBackupsForModel(histModelKeyFor(tf)).any { b -> b.createdAtMs != ts }
            }
            val radarMap = LinkedHashMap<String, RadarModelState>()
            val radarRbMap = LinkedHashMap<String, Boolean>()
            RadarLearningEngine.SUPPORTED_TIMEFRAMES.forEachIndexed { idx, tf ->
                val rDef = RadarLearningEngine.defaultModelState(tf)
                val ts = nowMs + 10L + idx
                persistPromotedRadar(tf, rDef, ts)
                radarMap[tf] = rDef
                radarRbMap[tf] = dao.getBackupsForModel(radarModelKeyFor(tf)).any { b -> b.createdAtMs != ts }
            }
            val selTf = HistoricalBrainEngine.normalizeTimeframe(_uiState.value.selectedHistoricalTrainTimeframe)
            val selRadarTf = RadarLearningEngine.normalizeTimeframe(_uiState.value.radarInterval)
            _uiState.update {
                it.copy(
                    historicalModelsByTf = histMap,
                    canRollbackHistoricalByTf = rbMap,
                    historicalModel = histMap[selTf] ?: HistoricalBrainEngine.defaultModelState(selTf),
                    radarModelsByTf = radarMap,
                    canRollbackRadarByTf = radarRbMap,
                    radarModel = radarMap[selRadarTf] ?: RadarLearningEngine.defaultModelState(selRadarTf),
                    canRollbackHistorical = rbMap[selTf] ?: false,
                    canRollbackRadar = radarRbMap[selRadarTf] ?: false,
                    statusBannerFa = "هر ۵ مدل تاریخی و هر ۵ مدل مستقل رادار به وزن‌های اولیه تأییدنشده (بدون آمار ساختگی) بازنشانی شدند."
                )
            }
        }
    }

    fun clearSignalHistory() {
        viewModelScope.launch(Dispatchers.IO) { dao.clearSignalHistory() }
    }

    fun clearRadarEpisodes() {
        viewModelScope.launch(Dispatchers.IO) { dao.clearRadarEpisodes() }
    }

    fun buildAuditBundleJson(): String =
        ModelJsonSerializer.buildAuditBundleJson(
            _uiState.value.analysis,
            _uiState.value.historicalModelFor(_uiState.value.selectedInterval),
            _uiState.value.radarModel
        )
}

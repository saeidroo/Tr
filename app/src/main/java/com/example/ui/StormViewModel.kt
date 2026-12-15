package com.example.ui

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.DeepAuditUiState
import com.example.data.ai.GeminiDeepAuditService
import com.example.data.local.ModelBlobEntity
import com.example.data.local.ModelJsonSerializer
import com.example.data.local.RadarEpisodeEntity
import com.example.data.local.SignalHistoryEntity
import com.example.data.local.StormDatabase
import com.example.data.network.MarketDataRepository
import com.example.domain.engine.Genesis64Engine
import com.example.domain.engine.HistoricalBrainEngine
import com.example.domain.engine.RadarLearningEngine
import com.example.domain.engine.StormRadarEngine
import com.example.domain.engine.TechnicalBrainEngine
import com.example.domain.engine.TriBrainConsensusEngine
import com.example.domain.model.ExchangeHealth
import com.example.domain.model.GlanceAsset
import com.example.domain.model.HistoricalModelState
import com.example.domain.model.RadarBucket
import com.example.domain.model.RadarEpisode
import com.example.domain.model.RadarModelState
import com.example.domain.model.SignalDirection
import com.example.domain.model.TrainingProgress
import com.example.domain.model.UnifiedAnalysisResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val TAG = "StormViewModel"
private const val KEY_HIST_MODEL = "historical_model_v3"
private const val KEY_RADAR_MODEL = "radar_model_v5"

data class StormUiState(
    val selectedSymbol: String = "BTCUSDT",
    val selectedInterval: String = "1h",
    val selectedSource: String = "AUTO",
    val glanceAssets: List<GlanceAsset> = emptyList(),
    val isGlanceLoading: Boolean = false,
    val exchangeHealth: List<ExchangeHealth> = emptyList(),
    val analysis: UnifiedAnalysisResult? = null,
    val isAnalyzing: Boolean = false,
    val analysisError: String? = null,
    val radarScan: StormRadarEngine.RadarScanOutput? = null,
    val isRadarScanning: Boolean = false,
    val radarError: String? = null,
    val historicalModel: HistoricalModelState = HistoricalBrainEngine.defaultModelState(),
    val radarModel: RadarModelState = RadarLearningEngine.defaultModelState(),
    val trainingProgress: TrainingProgress = TrainingProgress(),
    val deepAuditState: DeepAuditUiState = DeepAuditUiState.Idle,
    val statusBannerFa: String? = null
)

class StormViewModel(application: Application) : AndroidViewModel(application) {

    private val db = StormDatabase.getInstance(application)
    private val dao = db.stormDao()
    private val marketRepo = MarketDataRepository()
    private val radarEngine = StormRadarEngine(marketRepo)
    private val aiService = GeminiDeepAuditService()

    private val _uiState = MutableStateFlow(
        StormUiState(exchangeHealth = marketRepo.getExchangeHealthList())
    )
    val uiState: StateFlow<StormUiState> = _uiState.asStateFlow()

    val signalHistory: StateFlow<List<SignalHistoryEntity>> = dao.observeSignalHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val radarEpisodes: StateFlow<List<RadarEpisode>> = dao.observeRadarEpisodes()
        .map { list ->
            list.map { e ->
                RadarEpisode(
                    episodeKey = e.episodeKey,
                    symbol = e.symbol,
                    direction = runCatching { SignalDirection.valueOf(e.direction) }.getOrDefault(SignalDirection.NEUTRAL),
                    bucket = e.bucket,
                    entryPrice = e.entryPrice,
                    scoreAtEntry = e.scoreAtEntry,
                    atrPctAtEntry = e.atrPctAtEntry,
                    featuresCsv = e.featuresCsv,
                    openedAtMs = e.openedAtMs,
                    resolvedAtMs = e.resolvedAtMs,
                    resolvedPrice = e.resolvedPrice,
                    realizedReturnPct = e.realizedReturnPct,
                    outcome = e.outcome
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private var auditJob: Job? = null
    private var analyzeJob: Job? = null

    init {
        viewModelScope.launch {
            loadPersistedModels()
            refreshGlance()
            analyzeSymbol("BTCUSDT", "1h", "AUTO", forceRefresh = false)
            runRadarScan()
        }
    }

    private suspend fun loadPersistedModels() = withContext(Dispatchers.IO) {
        val histBlob = dao.getModelBlob(KEY_HIST_MODEL)
        val radarBlob = dao.getModelBlob(KEY_RADAR_MODEL)
        val hist = histBlob?.let { ModelJsonSerializer.decodeHistorical(it.jsonPayload) }
            ?: HistoricalBrainEngine.defaultModelState()
        val radar = radarBlob?.let { ModelJsonSerializer.decodeRadar(it.jsonPayload) }
            ?: RadarLearningEngine.defaultModelState()
        _uiState.update { it.copy(historicalModel = hist, radarModel = radar) }
    }

    fun clearBanner() {
        _uiState.update { it.copy(statusBannerFa = null) }
    }

    fun refreshGlance() {
        viewModelScope.launch {
            _uiState.update { it.copy(isGlanceLoading = true) }
            try {
                val assets = marketRepo.fetchMarketGlance()
                _uiState.update {
                    it.copy(
                        glanceAssets = assets,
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
                        val btcBars = btcJob.await()?.closedBars ?: batch.closedBars
                        val news = newsJob.await()

                        // All 3 brains strictly run on CLOSED bars (non-repainting!)
                        val closed = batch.closedBars
                        val tech = TechnicalBrainEngine.analyze(closed)

                        val mtfAlignments = listOf("15m", "1h", "4h", "1d").map { tf ->
                            val tfBatch = mtfBatches[tf] ?: if (tf == interval) batch else null
                            if (tfBatch != null && tfBatch.closedBars.size >= 35) {
                                TechnicalBrainEngine.evaluateTimeframe(tf, tfBatch.closedBars)
                            } else {
                                TechnicalBrainEngine.evaluateTimeframe(tf, emptyList())
                            }
                        }

                        val genesis = Genesis64Engine.evaluate(
                            closedBars = closed,
                            tech = tech,
                            contract = batch.contract,
                            mtfAlignments = mtfAlignments,
                            news = news,
                            btcBars = btcBars
                        )

                        val historical = HistoricalBrainEngine.evaluate(
                            closedBars = closed,
                            model = _uiState.value.historicalModel,
                            btcBars = btcBars
                        )

                        val (consensus, tradePlan) = TriBrainConsensusEngine.buildConsensusAndPlan(
                            tech = tech,
                            genesis = genesis,
                            historical = historical,
                            mtfAlignments = mtfAlignments,
                            news = news
                        )

                        val backtest = TechnicalBrainEngine.runWalkForwardBacktest(closed)

                        val livePrice = batch.bars.last().close
                        val lookback24hBars = (86400L / MarketDataRepository.intervalToSeconds(interval)).toInt()
                            .coerceIn(1, batch.bars.lastIndex.coerceAtLeast(1))
                        val ref24 = batch.bars[batch.bars.lastIndex - lookback24hBars].close
                        val chg24 = if (ref24 > 0.0) ((livePrice - ref24) / ref24) * 100.0 else 0.0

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
                            analyzedAtMs = System.currentTimeMillis()
                        )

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
                                analyzedAtMs = analysis.analyzedAtMs
                            )
                        )
                        analysis
                    }
                }

                _uiState.update {
                    it.copy(
                        analysis = result,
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

    fun runGeminiDeepAudit() {
        val current = _uiState.value.analysis ?: return
        auditJob?.cancel()
        auditJob = viewModelScope.launch {
            aiService.streamDeepAudit(current).collect { state ->
                _uiState.update { it.copy(deepAuditState = state) }
            }
        }
    }

    fun runRadarScan() {
        viewModelScope.launch {
            _uiState.update { it.copy(isRadarScanning = true, radarError = null) }
            try {
                val output = withContext(Dispatchers.IO) {
                    radarEngine.runLiveScan(
                        radarModel = _uiState.value.radarModel,
                        histModel = _uiState.value.historicalModel,
                        interval = _uiState.value.selectedInterval,
                        maxDeepAnalyze = 18
                    )
                }
                // Log actionable direction-keyed episodes into Room ledger (PUMP & DUMP tracked separately)
                withContext(Dispatchers.IO) {
                    val dayKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                    val newEpisodes = output.candidates
                        .filter {
                            it.direction != SignalDirection.NEUTRAL &&
                                it.bucket != RadarBucket.WATCH &&
                                it.unifiedScore >= 58.0
                        }
                        .map { c ->
                            RadarEpisodeEntity(
                                episodeKey = "${c.symbol}|${c.direction.name}|$dayKey",
                                symbol = c.symbol,
                                direction = c.direction.name,
                                bucket = c.bucket.name,
                                entryPrice = c.price,
                                scoreAtEntry = c.unifiedScore,
                                atrPctAtEntry = c.atrPct,
                                featuresCsv = "",
                                openedAtMs = System.currentTimeMillis(),
                                outcome = "OPEN"
                            )
                        }
                    if (newEpisodes.isNotEmpty()) {
                        dao.upsertRadarEpisodes(newEpisodes)
                    }
                }
                _uiState.update {
                    it.copy(
                        radarScan = output,
                        isRadarScanning = false,
                        exchangeHealth = marketRepo.getExchangeHealthList()
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Radar scan failed", e)
                _uiState.update {
                    it.copy(
                        isRadarScanning = false,
                        radarError = e.localizedMessage ?: "خطا در اسکن زنده رادار"
                    )
                }
            }
        }
    }

    /**
     * Live Multi-Year Walk-Forward Historical Brain Training on-device (class-balanced!).
     */
    fun trainHistoricalBrainLive() {
        if (_uiState.value.trainingProgress.isRunning) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    trainingProgress = TrainingProgress(true, "Historical Brain", 0.02f, "در حال دریافت تاریخچه چندساله ارزهای شاخص...")
                )
            }
            try {
                val leaders = listOf(
                    "BTCUSDT", "ETHUSDT", "BNBUSDT", "SOLUSDT", "XRPUSDT", "ADAUSDT",
                    "AVAXUSDT", "DOGEUSDT", "LINKUSDT", "LTCUSDT", "DOTUSDT", "ICPUSDT"
                )
                val seriesMap = withContext(Dispatchers.IO) {
                    val map = LinkedHashMap<String, List<com.example.domain.model.Candle>>()
                    leaders.forEachIndexed { idx, sym ->
                        _uiState.update {
                            it.copy(
                                trainingProgress = TrainingProgress(
                                    true,
                                    "Historical Brain",
                                    0.05f + 0.35f * (idx.toFloat() / leaders.size),
                                    "دریافت کندل‌های روزانه چندساله $sym (${idx + 1}/${leaders.size})..."
                                )
                            )
                        }
                        val bars = marketRepo.fetchHistoricalDaily(sym, maxBars = 1800)
                        if (bars.size >= 140) map[sym] = bars
                    }
                    map
                }

                val trained = withContext(Dispatchers.Default) {
                    HistoricalBrainEngine.trainWalkForward(
                        symbolSeriesMap = seriesMap,
                        btcDaily = seriesMap["BTCUSDT"],
                        dataSourceLabel = "دیتای زنده چندساله (${seriesMap.size} نماد شاخص - Walk-Forward)"
                    ) { p, msg ->
                        _uiState.update {
                            it.copy(trainingProgress = TrainingProgress(true, "Historical Brain", 0.40f + p * 0.58f, msg))
                        }
                    }
                }

                withContext(Dispatchers.IO) {
                    dao.upsertModelBlob(
                        ModelBlobEntity(KEY_HIST_MODEL, ModelJsonSerializer.encodeHistorical(trained), System.currentTimeMillis())
                    )
                }

                _uiState.update {
                    it.copy(
                        historicalModel = trained,
                        trainingProgress = TrainingProgress(false, "", 1f, ""),
                        statusBannerFa = "مدل تاریخی با موفقیت روی ${trained.metrics.totalSamples} نمونه متوازن آموزش دید (PF لانگ ${"%.2f".format(trained.metrics.oosLongProfitFactor)} / شورت ${"%.2f".format(trained.metrics.oosShortProfitFactor)})"
                    )
                }
                analyzeSymbol(forceRefresh = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Historical training failed", e)
                _uiState.update {
                    it.copy(
                        trainingProgress = TrainingProgress(false),
                        statusBannerFa = "خطا در آموزش مدل تاریخی: ${e.localizedMessage}"
                    )
                }
            }
        }
    }

    /**
     * Live Walk-Forward ATR-Normalized Radar Trainer on-device.
     */
    fun trainRadarModelLive() {
        if (_uiState.value.trainingProgress.isRunning) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    trainingProgress = TrainingProgress(true, "Radar Engine", 0.03f, "دریافت کندل‌های ساعتی و روزانه برای آموزش رادار...")
                )
            }
            try {
                val leaders = listOf(
                    "BTCUSDT", "ETHUSDT", "SOLUSDT", "BNBUSDT", "XRPUSDT", "DOGEUSDT",
                    "AVAXUSDT", "LINKUSDT", "ADAUSDT", "ICPUSDT", "SUIUSDT", "NEARUSDT"
                )
                val seriesMap = withContext(Dispatchers.IO) {
                    val map = LinkedHashMap<String, List<com.example.domain.model.Candle>>()
                    leaders.forEachIndexed { idx, sym ->
                        _uiState.update {
                            it.copy(
                                trainingProgress = TrainingProgress(
                                    true,
                                    "Radar Engine",
                                    0.05f + 0.35f * (idx.toFloat() / leaders.size),
                                    "دریافت کندل‌های 4h برای $sym (${idx + 1}/${leaders.size})..."
                                )
                            )
                        }
                        runCatching {
                            val batch = marketRepo.fetchCandles(sym, "4h", limit = 450)
                            if (batch.closedBars.size >= 100) map[sym] = batch.closedBars
                        }
                    }
                    map
                }

                val trained = withContext(Dispatchers.Default) {
                    RadarLearningEngine.trainWalkForward(
                        symbolSeriesMap = seriesMap,
                        btcBars = seriesMap["BTCUSDT"]
                    ) { p, msg ->
                        _uiState.update {
                            it.copy(trainingProgress = TrainingProgress(true, "Radar Engine", 0.40f + p * 0.58f, msg))
                        }
                    }
                }

                withContext(Dispatchers.IO) {
                    dao.upsertModelBlob(
                        ModelBlobEntity(KEY_RADAR_MODEL, ModelJsonSerializer.encodeRadar(trained), System.currentTimeMillis())
                    )
                }

                _uiState.update {
                    it.copy(
                        radarModel = trained,
                        trainingProgress = TrainingProgress(false),
                        statusBannerFa = "مدل رادار ATR-Normalized روی ${trained.metrics.totalSamples} نمونه آموزش دید (دقت پامپ ${(trained.metrics.oosPumpPrecision * 100).toInt()}% / دامپ ${(trained.metrics.oosDumpPrecision * 100).toInt()}%)"
                    )
                }
                runRadarScan()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Radar training failed", e)
                _uiState.update {
                    it.copy(
                        trainingProgress = TrainingProgress(false),
                        statusBannerFa = "خطا در آموزش مدل رادار: ${e.localizedMessage}"
                    )
                }
            }
        }
    }

    fun runDailySelfLearning() {
        viewModelScope.launch {
            _uiState.update { it.copy(statusBannerFa = "در حال بررسی نتیجه اپیزودهای باز رادار...") }
            try {
                val resolvedCount = withContext(Dispatchers.IO) {
                    val openEntities = dao.getOpenRadarEpisodes()
                    if (openEntities.isEmpty()) return@withContext 0
                    val tickers = marketRepo.fetchAllUsdtTickers().associate { it.symbol to it.price }
                    val openModels = openEntities.map { e ->
                        RadarEpisode(
                            episodeKey = e.episodeKey,
                            symbol = e.symbol,
                            direction = runCatching { SignalDirection.valueOf(e.direction) }.getOrDefault(SignalDirection.LONG),
                            bucket = e.bucket,
                            entryPrice = e.entryPrice,
                            scoreAtEntry = e.scoreAtEntry,
                            atrPctAtEntry = e.atrPctAtEntry,
                            featuresCsv = e.featuresCsv,
                            openedAtMs = e.openedAtMs,
                            outcome = e.outcome
                        )
                    }
                    val (resolved, updatedModel) = RadarLearningEngine.resolveAndSelfLearn(
                        openEpisodes = openModels,
                        livePriceMap = tickers,
                        currentModel = _uiState.value.radarModel
                    )
                    if (resolved.isNotEmpty()) {
                        dao.upsertRadarEpisodes(
                            resolved.map { r ->
                                RadarEpisodeEntity(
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
                                    outcome = r.outcome
                                )
                            }
                        )
                        dao.upsertModelBlob(
                            ModelBlobEntity(KEY_RADAR_MODEL, ModelJsonSerializer.encodeRadar(updatedModel), System.currentTimeMillis())
                        )
                        _uiState.update { it.copy(radarModel = updatedModel) }
                    }
                    resolved.size
                }
                _uiState.update {
                    it.copy(
                        statusBannerFa = if (resolvedCount > 0) "تعداد $resolvedCount اپیزود رادار تسویه و در وزن‌های مدل اعمال شد."
                        else "همه اپیزودهای باز هنوز در جریان هستند (یا اپیزود بازی ثبت نشده است)."
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(statusBannerFa = "خطا در خودآموزی روزانه: ${e.localizedMessage}") }
            }
        }
    }

    fun importAndTrainCustomHistory(rawContent: String, fileName: String) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(trainingProgress = TrainingProgress(true, "CSV/JSON Import", 0.15f, "در حال پردازش فایل $fileName..."))
            }
            try {
                val candles = withContext(Dispatchers.Default) { ModelJsonSerializer.parseImportedCandles(rawContent) }
                if (candles.size < 140) {
                    _uiState.update {
                        it.copy(
                            trainingProgress = TrainingProgress(false),
                            statusBannerFa = "فایل ورودی حداقل باید ۱۴۰ کندل معتبر OHLCV داشته باشد (یافت‌شده: ${candles.size})."
                        )
                    }
                    return@launch
                }
                val map = mapOf(fileName.substringBeforeLast(".").uppercase() to candles)
                val (hist, radar) = withContext(Dispatchers.Default) {
                    val h = HistoricalBrainEngine.trainWalkForward(map, null, "دیتای ورودی کاربر ($fileName)")
                    val r = RadarLearningEngine.trainWalkForward(map, null)
                    h to r
                }
                withContext(Dispatchers.IO) {
                    dao.upsertModelBlob(ModelBlobEntity(KEY_HIST_MODEL, ModelJsonSerializer.encodeHistorical(hist), System.currentTimeMillis()))
                    dao.upsertModelBlob(ModelBlobEntity(KEY_RADAR_MODEL, ModelJsonSerializer.encodeRadar(radar), System.currentTimeMillis()))
                }
                _uiState.update {
                    it.copy(
                        historicalModel = hist,
                        radarModel = radar,
                        trainingProgress = TrainingProgress(false),
                        statusBannerFa = "هر دو مدل روی ${candles.size} کندل از فایل $fileName آموزش و کالیبره شدند."
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        trainingProgress = TrainingProgress(false),
                        statusBannerFa = "خطا در خواندن فایل CSV/JSON: ${e.localizedMessage}"
                    )
                }
            }
        }
    }

    fun resetModelsToCalibratedDefault() {
        viewModelScope.launch(Dispatchers.IO) {
            val h = HistoricalBrainEngine.defaultModelState()
            val r = RadarLearningEngine.defaultModelState()
            dao.upsertModelBlob(ModelBlobEntity(KEY_HIST_MODEL, ModelJsonSerializer.encodeHistorical(h), System.currentTimeMillis()))
            dao.upsertModelBlob(ModelBlobEntity(KEY_RADAR_MODEL, ModelJsonSerializer.encodeRadar(r), System.currentTimeMillis()))
            _uiState.update {
                it.copy(
                    historicalModel = h,
                    radarModel = r,
                    statusBannerFa = "وزن‌های مدل تاریخی و رادار به کالیبراسیون متوازن و بدون بایاس پایه بازنشانی شدند."
                )
            }
        }
    }

    fun clearSignalHistory() {
        viewModelScope.launch(Dispatchers.IO) { dao.clearSignalHistory() }
    }

    fun buildAuditBundleJson(): String =
        ModelJsonSerializer.buildAuditBundleJson(
            _uiState.value.analysis,
            _uiState.value.historicalModel,
            _uiState.value.radarModel
        )
}

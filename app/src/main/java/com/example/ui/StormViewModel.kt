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
import com.example.domain.engine.MarketTrendEngine
import com.example.domain.engine.MasterMarketForecastEngine
import com.example.domain.engine.RadarLearningEngine
import com.example.domain.engine.StormRadarEngine
import com.example.domain.engine.TechnicalBrainEngine
import com.example.domain.engine.TriBrainConsensusEngine
import com.example.domain.model.ExchangeHealth
import com.example.domain.model.GlanceAsset
import com.example.domain.model.HistoricalModelState
import com.example.domain.model.MarketSearchResult
import com.example.domain.model.MarketTrendPulse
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
private const val KEY_RADAR_MODEL = "radar_model_v7_0"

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
    val historicalModel: HistoricalModelState = HistoricalBrainEngine.defaultModelState(),
    val radarModel: RadarModelState = RadarLearningEngine.defaultModelState(),
    val trainingProgress: TrainingProgress = TrainingProgress(),
    val deepAuditState: DeepAuditUiState = DeepAuditUiState.Idle,
    val searchResults: List<MarketSearchResult> = emptyList(),
    val isSearchingCoins: Boolean = false,
    val marketCatalogSize: Int = 0,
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
        .map { list -> list.map(::entityToDomain) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private var auditJob: Job? = null
    private var analyzeJob: Job? = null
    private var radarJob: Job? = null
    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            loadPersistedModels()
            refreshGlance()
            analyzeSymbol("BTCUSDT", "1h", "AUTO", forceRefresh = false)
            runRadarScan()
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
        sourceType = e.sourceType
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
        sourceType = r.sourceType
    )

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

    fun toggleExcludeMajorCoins() {
        _uiState.update { it.copy(excludeMajorCoins = !it.excludeMajorCoins) }
        runRadarScan()
    }

    fun setRadarInterval(tf: String) {
        if (_uiState.value.radarInterval == tf && _uiState.value.radarScan != null) return
        _uiState.update { it.copy(radarInterval = tf) }
        runRadarScan()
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

                        val livePrice = batch.bars.last().close
                        val lookback24hBars = (86400L / MarketDataRepository.intervalToSeconds(interval)).toInt()
                            .coerceIn(1, batch.bars.lastIndex.coerceAtLeast(1))
                        val refIdx = (batch.bars.lastIndex - lookback24hBars).coerceAtLeast(0)
                        val ref24 = batch.bars[refIdx].close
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
                            analyzedAtMs = System.currentTimeMillis(),
                            forecast = forecast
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
                    RadarLearningEngine.scoreLatest(a.closedBars, _uiState.value.radarModel, 0.0).featuresCsv
                }.getOrDefault("")
            } else ""

            val dirSign = if (dir == SignalDirection.LONG) 1.0 else -1.0
            val curRetPct = if (plan.entry > 0.0) ((a.price - plan.entry) / plan.entry) * 100.0 * dirSign else 0.0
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
                sourceType = "SIGNAL"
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

    fun runRadarScan() {
        radarJob?.cancel()
        radarJob = viewModelScope.launch {
            _uiState.update { it.copy(isRadarScanning = true, radarError = null) }
            try {
                val excludeMajors = _uiState.value.excludeMajorCoins
                val scanTf = _uiState.value.radarInterval
                val output = withContext(Dispatchers.IO) {
                    radarEngine.runLiveScan(
                        radarModel = _uiState.value.radarModel,
                        histModel = _uiState.value.historicalModel,
                        interval = scanTf,
                        excludeMajors = excludeMajors,
                        maxDeepAnalyze = 48
                    )
                }
                // Log actionable direction-keyed episodes without clobbering already-open or resolved episodes today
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
                            val stopPct = max(1.2, c.atrPct * 1.4) / 100.0
                            val targetP = if (c.direction == SignalDirection.LONG) c.price * (1.0 + targetPct) else c.price * (1.0 - targetPct)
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
                                sourceType = "RADAR"
                            )
                        }
                    if (newEpisodes.isNotEmpty()) {
                        dao.insertRadarEpisodesIfAbsent(newEpisodes)
                    }
                    // Immediately update live prices & resolve any open tracked coins
                    refreshTrackedCoinsInternal(showBanner = false)
                }
                _uiState.update {
                    it.copy(
                        radarScan = output,
                        marketTrend = output.marketTrend ?: it.marketTrend,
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

        // Fallback fetch for any symbol missing from USDT ticker list (e.g. XAGUSD / GOLD)
        openEntities.map { it.symbol }.distinct().forEach { sym ->
            if (sym !in priceMap) {
                runCatching {
                    marketRepo.fetchCandles(sym, "1h", limit = 6)
                }.getOrNull()?.bars?.lastOrNull()?.close?.let { price ->
                    if (price > 0.0) priceMap[sym] = price
                }
            }
        }

        val openModels = openEntities.map(::entityToDomain)
        val (checked, updatedModel) = RadarLearningEngine.resolveAndSelfLearn(
            openEpisodes = openModels,
            livePriceMap = priceMap,
            currentModel = _uiState.value.radarModel
        )

        if (checked.isNotEmpty()) {
            dao.upsertRadarEpisodes(checked.map(::domainToEntity))
        }
        val nowMs = System.currentTimeMillis()
        _uiState.update { it.copy(lastTrackingCheckMs = nowMs) }
        val resolvedCount = checked.count { it.outcome != "OPEN" }
        if (resolvedCount > 0) {
            dao.upsertModelBlob(
                ModelBlobEntity(KEY_RADAR_MODEL, ModelJsonSerializer.encodeRadar(updatedModel), nowMs)
            )
            _uiState.update { it.copy(radarModel = updatedModel) }
        }

        if (showBanner) {
            _uiState.update {
                it.copy(
                    statusBannerFa = when {
                        checked.isEmpty() -> "قیمت لحظه‌ای از صرافی‌ها دریافت نشد؛ اتصال شبکه را بررسی کنید."
                        resolvedCount > 0 -> "${checked.size} ارز پیگیری به‌روزرسانی شد ($resolvedCount مورد به تارگت/استاپ رسید و در خودآموزی اعمال شد)."
                        else -> "قیمت لحظه‌ای ${checked.size} ارز معرفی‌شده به‌روزرسانی شد."
                    }
                )
            }
        }
        return checked.size to resolvedCount
    }

    /**
     * Live Multi-Year Walk-Forward Historical Brain Training on-device across 24 diverse multi-sector coins (parallel fetch!).
     */
    fun trainHistoricalBrainLive() {
        if (_uiState.value.trainingProgress.isRunning) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    trainingProgress = TrainingProgress(true, "Historical Brain V4.0", 0.02f, "در حال دریافت تاریخچه چندساله ۲۴ ارز از بخش‌های مختلف بازار...")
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
                    val map = ConcurrentHashMap<String, List<com.example.domain.model.Candle>>()
                    val doneCount = AtomicInteger(0)
                    val sem = Semaphore(6)
                    coroutineScope {
                        leaders.map { sym ->
                            async {
                                sem.withPermit {
                                    runCatching {
                                        val bars = marketRepo.fetchHistoricalDaily(sym, maxBars = 1800)
                                        if (bars.size >= 140) map[sym] = bars
                                    }
                                    val done = doneCount.incrementAndGet()
                                    _uiState.update {
                                        it.copy(
                                            trainingProgress = TrainingProgress(
                                                true,
                                                "Historical Brain V4.0",
                                                0.04f + 0.36f * (done.toFloat() / leaders.size),
                                                "دریافت تاریخچه چندساله $sym ($done/${leaders.size})..."
                                            )
                                        )
                                    }
                                }
                            }
                        }.awaitAll()
                    }
                    LinkedHashMap(map)
                }

                val trained = withContext(Dispatchers.Default) {
                    HistoricalBrainEngine.trainWalkForward(
                        symbolSeriesMap = seriesMap,
                        btcDaily = seriesMap["BTCUSDT"],
                        dataSourceLabel = "دیتای زنده چندساله (${seriesMap.size} نماد چندبخشی - Walk-Forward V4.0)"
                    ) { p, msg ->
                        _uiState.update {
                            it.copy(trainingProgress = TrainingProgress(true, "Historical Brain V4.0", 0.40f + p * 0.58f, msg))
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
                        statusBannerFa = "مدل تاریخی V4.0 روی ${trained.metrics.totalSamples} نمونه از ${trained.metrics.symbolsTrained} ارز آموزش دید (PF لانگ ${"%.2f".format(trained.metrics.oosLongProfitFactor)} / شورت ${"%.2f".format(trained.metrics.oosShortProfitFactor)})"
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
     * Deep Multi-Sector Walk-Forward ATR-Normalized Radar Trainer (V7.0):
     * Stratifies 60 diverse coins across Major, Mid-Cap, and Small-Cap tiers (up to 1,000 4h bars each)
     * fetched concurrently so on-device training learns from ~25,000+ fresh multi-regime market bars!
     */
    fun trainRadarModelLive() {
        if (_uiState.value.trainingProgress.isRunning) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    trainingProgress = TrainingProgress(true, "Radar Engine V7.0", 0.02f, "انتخاب ۶۰ ارز متنوع از کل بازار (شاخص، میان‌مارکت و کوچک‌مارکت)...")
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

                    // Stratified selection: Majors + Top Mid-Caps + Active Small-Caps for maximum generalization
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

                    val map = ConcurrentHashMap<String, List<com.example.domain.model.Candle>>()
                    val doneCount = AtomicInteger(0)
                    val sem = Semaphore(8)
                    coroutineScope {
                        targets.map { sym ->
                            async {
                                sem.withPermit {
                                    runCatching {
                                        val batch = marketRepo.fetchCandles(sym, "4h", limit = 1000)
                                        if (batch.closedBars.size >= 100) map[sym] = batch.closedBars
                                    }
                                    val done = doneCount.incrementAndGet()
                                    _uiState.update {
                                        it.copy(
                                            trainingProgress = TrainingProgress(
                                                true,
                                                "Radar Engine V7.0",
                                                0.04f + 0.36f * (done.toFloat() / targets.size),
                                                "دریافت تاریخچه 4h برای $sym ($done/${targets.size})..."
                                            )
                                        )
                                    }
                                }
                            }
                        }.awaitAll()
                    }
                    LinkedHashMap(map)
                }

                val trained = withContext(Dispatchers.Default) {
                    RadarLearningEngine.trainWalkForward(
                        symbolSeriesMap = seriesMap,
                        btcBars = seriesMap["BTCUSDT"]
                    ) { p, msg ->
                        _uiState.update {
                            it.copy(trainingProgress = TrainingProgress(true, "Radar Engine V7.0", 0.40f + p * 0.58f, msg))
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
                        statusBannerFa = "رادار V7.0 روی ${trained.metrics.totalSamples} نمونه از ${trained.metrics.symbolsTrained} ارز آموزش دید (دقت پامپ ${(trained.metrics.oosPumpPrecision * 100).toInt()}% / دامپ ${(trained.metrics.oosDumpPrecision * 100).toInt()}%)"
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
        refreshTrackedCoins()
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
                    statusBannerFa = "مدل‌ها به کالیبراسیون پیش‌آموزش‌دیده عمیق (رادار ۱۳۲ ارز V7.0 و تاریخی ۴۵ ارز V4.0) بازنشانی شدند."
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
            _uiState.value.historicalModel,
            _uiState.value.radarModel
        )
}

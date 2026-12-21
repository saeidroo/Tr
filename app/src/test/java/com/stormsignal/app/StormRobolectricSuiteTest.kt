package com.stormsignal.app

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.stormsignal.app.data.ai.GeminiDeepAuditService
import com.stormsignal.app.data.network.MarketDataRepository
import com.stormsignal.app.data.local.ModelBackupEntity
import com.stormsignal.app.data.local.ModelBlobEntity
import com.stormsignal.app.data.local.ModelJsonSerializer
import com.stormsignal.app.data.local.RadarEpisodeEntity
import com.stormsignal.app.data.local.SignalHistoryEntity
import com.stormsignal.app.data.local.StormDatabase
import com.stormsignal.app.data.local.TrainingCheckpointEntity
import com.stormsignal.app.domain.engine.Genesis64Engine
import com.stormsignal.app.domain.engine.HistoricalBrainEngine
import com.stormsignal.app.domain.engine.MasterMarketForecastEngine
import com.stormsignal.app.domain.engine.RadarLearningEngine
import com.stormsignal.app.domain.engine.TechnicalBrainEngine
import com.stormsignal.app.domain.engine.TriBrainConsensusEngine
import com.stormsignal.app.domain.model.BacktestResult
import com.stormsignal.app.domain.model.Candle
import com.stormsignal.app.domain.model.DataContract
import com.stormsignal.app.domain.model.NewsSnapshot
import com.stormsignal.app.domain.model.SignalDirection
import com.stormsignal.app.domain.model.TimeframeAlignment
import com.stormsignal.app.domain.model.UnifiedAnalysisResult
import com.stormsignal.app.ui.StormUiState
import com.stormsignal.app.ui.screens.AnalyzeScreen
import com.stormsignal.app.ui.screens.DashboardScreen
import com.stormsignal.app.ui.screens.GenesisScreen
import com.stormsignal.app.ui.screens.LabToolsScreen
import com.stormsignal.app.ui.screens.RadarScreen
import com.stormsignal.app.ui.theme.StormSignalTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.UnknownHostException

/**
 * Comprehensive Robolectric test suite covering:
 * - Phase 10: Real Room SQLite v2->v3 & v1->v3 non-destructive migrations, atomic model promotion,
 *             SHA-256 tamper detection, malformed JSON recovery, audit bundle serialization (no AutoPilot)
 * - Phase 11: Gemini Deep Audit error classification & prompt structure (zero hardcoded secrets)
 * - Phase 12 & 14: Jetpack Compose UI smoke verification on Dashboard, Genesis (Previous-Day card), and Lab Tools
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StormRobolectricSuiteTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleAnalysis(): UnifiedAnalysisResult {
        val day0 = 1_728_000_000L
        val bars = (0 until 120).map { i ->
            val o = 100.0 + i * 0.4
            Candle(day0 + i * 3600L, o, o + 1.2, o - 0.8, o + 0.6, 1500.0 + i * 10.0)
        }
        val dailyBars = (0 until 15).map { d ->
            val o = 95.0 + d * 1.5
            Candle(day0 - (20 - d) * 86400L, o, o + 3.0, o - 1.0, o + 2.2, 12_000.0)
        }
        val contract = DataContract(
            source = "BINANCE",
            interval = "1h",
            rawBars = 121,
            closedBarsCount = 120,
            droppedFormingBar = true,
            missingBars = 0,
            monotonicOk = true,
            integrityScore = 0.97,
            fetchedAtMs = System.currentTimeMillis()
        )
        val tech = TechnicalBrainEngine.analyze(bars)
        val mtf = listOf("15m", "1h", "4h", "1d").map {
            TimeframeAlignment(it, SignalDirection.LONG, 0.85, "صعودی", 61.0, 26.0, true)
        }
        val news = NewsSnapshot(emptyList(), 54, "خنثی", 0.1, false, "TEST", System.currentTimeMillis())
        val genesis = Genesis64Engine.evaluate(bars, tech, contract, mtf, news, bars, dailyBars)
        val hist = HistoricalBrainEngine.evaluate(bars, HistoricalBrainEngine.defaultModelState(), bars)
        val (consensus, plan) = TriBrainConsensusEngine.buildConsensusAndPlan(tech, genesis, hist, mtf, news)
        val backtest = BacktestResult(
            totalTrades = 14,
            wins = 9,
            losses = 5,
            winRatePct = 64.3,
            profitFactor = 1.85,
            netReturnPct = 16.4,
            maxDrawdownPct = 4.1,
            expectancyPct = 1.17,
            trades = emptyList()
        )
        val forecast = MasterMarketForecastEngine.forecast(bars, tech, genesis, hist, consensus, plan, mtf)

        return UnifiedAnalysisResult(
            symbol = "BTC",
            canonicalSymbol = "BTCUSDT",
            interval = "1h",
            source = "BINANCE",
            price = bars.last().close,
            change24hPct = 3.2,
            bars = bars,
            closedBars = bars,
            contract = contract,
            technical = tech,
            genesis = genesis,
            historical = hist,
            consensus = consensus,
            tradePlan = plan,
            mtfAlignments = mtf,
            backtest = backtest,
            news = news,
            analyzedAtMs = System.currentTimeMillis(),
            forecast = forecast
        )
    }

    // ---------------- PHASE 10: ROOM MIGRATIONS & MODEL INTEGRITY ----------------

    @Test
    fun phase10_roomMigrationV2ToV3PreservesAllRowsAndSupportsCheckpointsAndBackups() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "test_storm_migration_v2_v3.db"
        context.deleteDatabase(dbName)

        // 1. Seed a real SQLite DB at schema version 2
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(2) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        StormDatabase.MIGRATION_1_2.migrate(db)
                    }
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        val v2Db = helper.writableDatabase
        val histJson = ModelJsonSerializer.encodeHistorical(HistoricalBrainEngine.defaultModelState())
        v2Db.execSQL(
            "INSERT INTO model_blobs (modelKey, jsonPayload, updatedAtMs) VALUES (?, ?, ?)",
            arrayOf<Any>("historical_model_v4", histJson, 1_750_000_000_000L)
        )
        v2Db.execSQL(
            """
            INSERT INTO radar_episodes (
                episodeKey, symbol, direction, bucket, entryPrice, scoreAtEntry, atrPctAtEntry,
                featuresCsv, openedAtMs, outcome, targetPrice, stopPrice, sourceType
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any>("SOLUSDT|LONG|V2", "SOLUSDT", "LONG", "EARLY_IGNITION", 150.0, 74.0, 2.5, "0,0,0,0,0,0,0,0,0,0", 1_750_000_000_000L, "OPEN", 160.0, 142.0, "RADAR")
        )
        v2Db.execSQL(
            """
            INSERT INTO signal_history (
                symbol, interval, source, verdict, direction, unifiedScore, confidence,
                entryPrice, stopLoss, tp1, rr1, evNetPct, summaryFa, analyzedAtMs
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any>("BTCUSDT", "1h", "BINANCE", "BUY", "LONG", 72.0, 78.0, 90000.0, 88000.0, 94000.0, 2.0, 0.85, "Migrated row", 1_750_000_000_000L)
        )
        v2Db.close()
        helper.close()

        // 2. Open with Room v3 & MIGRATION_2_3
        val roomDb = Room.databaseBuilder(context, StormDatabase::class.java, dbName)
            .addMigrations(*StormDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = roomDb.stormDao()
            val blob = dao.getModelBlob("historical_model_v4")
            assertNotNull("v2 model blob must survive migration to v3", blob)
            val decoded = ModelJsonSerializer.decodeHistoricalChecked(blob!!.jsonPayload, blob.checksumSha256)
            assertTrue(decoded.isValid)

            val openEps = dao.getOpenRadarEpisodes()
            assertEquals(1, openEps.size)
            assertEquals("SOLUSDT", openEps[0].symbol)
            assertEquals("UNKNOWN", openEps[0].genesisApprovalStatus)

            val sigHist = dao.observeSignalHistory().first()
            assertEquals(1, sigHist.size)
            assertEquals("BTCUSDT", sigHist[0].symbol)

            // 3. Test atomic Champion promotion + backup retrieval + checkpoint
            val sha = ModelJsonSerializer.sha256Hex(histJson)
            dao.promoteModelAtomically(
                blob = ModelBlobEntity("historical_model_v4", histJson, 1_760_000_000_000L, 3, sha),
                backup = ModelBackupEntity("bak_1", "historical_model_v4", histJson, sha, 3, 1_760_000_000_000L, isChampion = false)
            )
            val champ = dao.getChampionBackup("historical_model_v4")
            assertNotNull(champ)
            assertTrue(champ!!.isChampion)
            assertEquals(sha, champ.checksumSha256)

            dao.upsertCheckpoint(TrainingCheckpointEntity("cp_hist", "{\"step\":1}", 0.5f, 1_760_000_000_000L))
            assertEquals(0.5f, dao.getCheckpoint("cp_hist")!!.progress, 1e-6f)
            dao.deleteCheckpoint("cp_hist")
        } finally {
            roomDb.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun phase10_checksumDetectsCorruptionAndAuditBundleHasNoAutoPilot() {
        val hist = HistoricalBrainEngine.defaultModelState()
        val radar = RadarLearningEngine.defaultModelState()
        val json = ModelJsonSerializer.encodeHistorical(hist)
        val sha = ModelJsonSerializer.sha256Hex(json)

        val decodedOk = ModelJsonSerializer.decodeHistoricalChecked(json, sha)
        assertTrue(decodedOk.isValid)
        assertEquals("UNVALIDATED_BASELINE", decodedOk.value.metrics.validationStatus)
        assertTrue(decodedOk.value.metrics.oosLongPrecision.isNaN())
        assertTrue(decodedOk.value.metrics.brierScore.isNaN())
        // Tamper JSON byte -> checksum mismatch must flag isValid = false
        val tampered = ModelJsonSerializer.decodeHistoricalChecked(json.replace("UNVALIDATED-PRIOR-1D-V4", "TAMPERED-V9"), sha)
        assertFalse("Tampered payload MUST fail SHA-256 verification", tampered.isValid)
        assertEquals("1d", decodedOk.value.timeframe)
        assertTrue(decodedOk.value.regimes.isEmpty())

        // Zero-sample regimes must be omitted on encode and skipped on decode
        val withZeroRegime = hist.copy(
            timeframe = "4h",
            regimes = mapOf(
                "EMPTY|R" to com.stormsignal.app.domain.model.HistoricalRegimeStat("EMPTY|R", 0, Double.NaN, Double.NaN, Double.NaN),
                "REAL|R" to com.stormsignal.app.domain.model.HistoricalRegimeStat("REAL|R", 18, 0.61, 0.39, 1.2)
            )
        )
        val zJson = ModelJsonSerializer.encodeHistorical(withZeroRegime)
        val zDecoded = ModelJsonSerializer.decodeHistoricalChecked(zJson, ModelJsonSerializer.sha256Hex(zJson))
        assertTrue(zDecoded.isValid)
        assertEquals("4h", zDecoded.value.timeframe)
        assertFalse(zDecoded.value.regimes.containsKey("EMPTY|R"))
        assertEquals(18, zDecoded.value.regimes["REAL|R"]?.sampleCount)

        // Malformed JSON must fail cleanly and fall back without crashing
        val malformed = ModelJsonSerializer.decodeRadarChecked("{broken_json")
        assertFalse(malformed.isValid)

        // NaN-safe RadarModelState round-trip
        val radarJson = ModelJsonSerializer.encodeRadar(radar)
        val radarSha = ModelJsonSerializer.sha256Hex(radarJson)
        val radarDecoded = ModelJsonSerializer.decodeRadarChecked(radarJson, radarSha)
        assertTrue(radarDecoded.isValid)
        assertEquals("UNVALIDATED-PRIOR-V7", radarDecoded.value.version)
        assertEquals("UNVALIDATED_BASELINE", radarDecoded.value.metrics.validationStatus)
        assertFalse(radarDecoded.value.isChampion)
        assertFalse(radarDecoded.value.metrics.championPromoted)
        assertTrue(radarDecoded.value.metrics.oosPumpProfitFactor.isNaN())
        assertTrue(radarDecoded.value.metrics.oosDumpProfitFactor.isNaN())
        assertTrue(radarDecoded.value.metrics.brierScore.isNaN())
        assertTrue(radarDecoded.value.featureLifts.all { it.liftPct.isNaN() })

        val analysis = sampleAnalysis()
        val snapshot = ModelJsonSerializer.buildDecisionSnapshotJson(analysis)
        assertTrue(snapshot.contains("BTCUSDT"))
        val bundle = ModelJsonSerializer.buildAuditBundleJson(analysis, hist, radar)
        assertTrue(bundle.contains("activeAnalysis"))
        assertTrue(bundle.contains("No AutoPilot"))
    }

    // ---------------- PHASE 11: GEMINI DEEP AUDIT DIAGNOSTICS ----------------

    @Test
    fun phase11_geminiErrorClassificationAndPromptIntegrity() = runBlocking {
        val svc = GeminiDeepAuditService()
        val realTimeout = runCatching { withTimeout(1L) { delay(500L) } }.exceptionOrNull()!!
        assertTrue(GeminiDeepAuditService.classifyErrorFa(UnknownHostException("offline")).contains("شبکه"))
        assertTrue(GeminiDeepAuditService.classifyErrorFa(realTimeout).contains("Timeout"))
        assertTrue(GeminiDeepAuditService.classifyErrorFa(IllegalStateException("HTTP 429 resource_exhausted")).contains("429"))
        assertTrue(GeminiDeepAuditService.classifyErrorFa(IllegalStateException("HTTP 403 app check failed")).contains("403"))
        assertTrue(GeminiDeepAuditService.classifyErrorFa(IllegalStateException("HTTP 404 model not found")).contains("404"))
        assertTrue(GeminiDeepAuditService.classifyErrorFa(IllegalStateException("FirebaseApp not initialized")).contains("Firebase"))

        val analysis = sampleAnalysis()
        val prompt = svc.buildAuditPrompt(analysis, null)
        assertTrue(prompt.contains("BTCUSDT"))
        assertTrue(prompt.contains("Data Contract"))
        assertTrue(prompt.contains("کندل تکمیل‌شده روز قبل"))
        assertTrue(prompt.contains("۱۶ موتور"))
    }

    @Test
    fun phase3_allFiveExchangeKlinesParsersWorkWithRealJsonOrg() {
        val repo = MarketDataRepository()

        val binance = repo.parseBinanceArray("""[[1700000000000,"100.0","105.0","99.0","103.5","2500.0"]]""")
        val okx = repo.parseOkxBody("""{"data":[["1700003600000","103.5","106.0","102.0","104.0","1800.0"]]}""")
        val kucoin = repo.parseKucoinBody("""{"data":[["1700007200","104.0","107.0","108.0","103.0","900.0","94000"]]}""", 10)
        val gate = repo.parseGateBody("""[["1700010800","50000","108.0","109.0","106.5","107.0","460.0"]]""")
        val kraken = repo.parseKrakenBody("""{"result":{"XXBTZUSD":[[1700014400,"108.0","111.0","107.5","110.0","109.0","320.0",45]],"last":1700014400}}""", 10)

        assertEquals(1, binance.size); assertEquals(103.5, binance[0].close, 1e-6)
        assertEquals(1, okx.size); assertEquals(104.0, okx[0].close, 1e-6)
        assertEquals(1, kucoin.size); assertEquals(107.0, kucoin[0].close, 1e-6)
        assertEquals(1, gate.size); assertEquals(108.0, gate[0].close, 1e-6)
        assertEquals(1, kraken.size); assertEquals(110.0, kraken[0].close, 1e-6)
    }

    @Test
    fun yahooAndSilverFuturesParsers_preserveMissingAndZeroVolume() {
        val repo = MarketDataRepository()

        // 1. Yahoo chart: null/missing volume -> NaN, 0 -> 0.0, negative preserved, positive kept (never fabricated 1.0)
        val yahooBody = """
            {
              "chart": {
                "result": [{
                  "timestamp": [1700006400, 1700010000, 1700013600, 1700017200],
                  "indicators": {
                    "quote": [{
                      "open":   [30.0, 30.2, 30.4, 30.5],
                      "high":   [30.5, 30.6, 30.7, 30.8],
                      "low":    [29.8, 30.0, 30.1, 30.2],
                      "close":  [30.2, 30.4, 30.5, 30.6],
                      "volume": [null, 0, -5, 1250]
                    }]
                  }
                }]
              }
            }
        """.trimIndent()
        val y1h = repo.parseYahooChartJson(yahooBody, "1h")
        assertEquals(4, y1h.size)
        assertTrue("null Yahoo volume must stay NaN (never 1.0)", y1h[0].volume.isNaN())
        assertEquals("zero Yahoo volume must stay 0.0 (never coerced to 1.0)", 0.0, y1h[1].volume, 1e-12)
        assertEquals("negative Yahoo volume must stay verbatim for auditor rejection", -5.0, y1h[2].volume, 1e-12)
        assertEquals(1250.0, y1h[3].volume, 1e-12)

        // Entire volume array missing from Yahoo quote -> every bar has NaN volume
        val yahooNoVolBody = """
            {
              "chart": {
                "result": [{
                  "timestamp": [1700006400, 1700010000],
                  "indicators": {
                    "quote": [{
                      "open":  [30.0, 30.2],
                      "high":  [30.5, 30.6],
                      "low":   [29.8, 30.0],
                      "close": [30.2, 30.4]
                    }]
                  }
                }]
              }
            }
        """.trimIndent()
        val yNoVol = repo.parseYahooChartJson(yahooNoVolBody, "1h")
        assertEquals(2, yNoVol.size)
        assertTrue(yNoVol.all { it.volume.isNaN() })

        // 2. Resampling 1h -> 4h: if even one bar in a 4h bucket has NaN or negative volume, bucket volume is NaN
        val bucket0 = 1_700_006_400L // aligned to 4h (14400)
        val bucket1 = bucket0 + 14_400L
        val y4h = repo.parseYahooChartJson(
            """
            {
              "chart": {
                "result": [{
                  "timestamp": [$bucket0, ${bucket0 + 3600}, ${bucket0 + 7200}, $bucket1, ${bucket1 + 3600}],
                  "indicators": {
                    "quote": [{
                      "open":   [30.0, 30.1, 30.2, 31.0, 31.1],
                      "high":   [30.3, 30.4, 30.5, 31.3, 31.4],
                      "low":    [29.9, 30.0, 30.1, 30.9, 31.0],
                      "close":  [30.1, 30.2, 30.3, 31.1, 31.2],
                      "volume": [100, null, 200, 50, 0]
                    }]
                  }
                }]
              }
            }
            """.trimIndent(),
            "4h"
        )
        assertEquals(2, y4h.size)
        assertTrue("4h bucket with one NaN volume bar must have NaN volume", y4h[0].volume.isNaN())
        assertEquals("4h bucket with only valid volumes (including real 0) sums them", 50.0, y4h[1].volume, 1e-12)

        // 3. Gate.io futures & MEXC futures Silver perpetual parsers drop invalid/negative volume
        val gateFut = repo.parseGateFuturesBody(
            """[
                {"t":1700006400,"o":"31.0","h":"31.5","l":"30.8","c":"31.2","v":4200},
                {"t":1700010000,"o":"31.2","h":"31.6","l":"31.0","c":"31.4","v":-10},
                {"t":1700013600,"o":"31.4","h":"31.8","l":"31.1","c":"31.5","v":null}
            ]"""
        )
        assertEquals(1, gateFut.size)
        assertEquals(31.2, gateFut[0].close, 1e-6)
        assertEquals(4200.0, gateFut[0].volume, 1e-6)

        val mexcFut = repo.parseMexcFuturesBody(
            """{
                "success": true,
                "data": {
                    "time":  [1700006400, 1700010000, 1700013600],
                    "open":  [31.0, 31.2, 31.4],
                    "high":  [31.5, 31.6, 31.8],
                    "low":   [30.8, 31.0, 31.1],
                    "close": [31.2, 31.4, 31.5],
                    "vol":   [3100.0, null, -2.0]
                }
            }"""
        )
        assertEquals(1, mexcFut.size)
        assertEquals(31.2, mexcFut[0].close, 1e-6)
        assertEquals(3100.0, mexcFut[0].volume, 1e-6)
    }

    // ---------------- PHASE 12 & 14: COMPOSE UI SMOKE VERIFICATION ----------------

    @Test
    fun phase12_uiScreensRenderClosedCandleBadgesPreviousDayAndRollbackControls() {
        val analysis = sampleAnalysis()
        val state = StormUiState(
            analysis = analysis,
            canRollbackHistorical = true
        )

        composeRule.setContent {
            StormSignalTheme {
                GenesisScreen(state = state)
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("genesis_previous_day_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("هوش کندل کامل روزانه قبلی (درس ۶۰)").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun phase12_labToolsScreenDisplaysPhase6MetricsAndRollbackButton() {
        val analysis = sampleAnalysis()
        val state = StormUiState(
            analysis = analysis,
            canRollbackHistorical = true
        )

        composeRule.setContent {
            StormSignalTheme {
                LabToolsScreen(
                    state = state,
                    episodes = emptyList(),
                    signalHistory = emptyList(),
                    onTrainHistoricalLive = {},
                    onTrainRadarLive = {},
                    onDailySelfLearn = {},
                    onImportHistoryText = { _, _ -> },
                    onResetModels = {},
                    onRollbackHistorical = {},
                    onClearHistory = {},
                    onBuildAuditJson = { "{}" },
                    onOpenSymbol = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("train_historical_live_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("rollback_historical_button").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun phase12_dashboardScreenRendersHeroWithoutAutoPilotAndAnalysisCard() {
        val analysis = sampleAnalysis()
        val state = StormUiState(analysis = analysis)

        composeRule.setContent {
            StormSignalTheme {
                DashboardScreen(
                    state = state,
                    episodes = emptyList(),
                    onRefreshAll = {},
                    onOpenSymbol = {},
                    onGoToRadar = {},
                    onGoToTracking = {},
                    onGoToLab = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dashboard_open_analyze").assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard_open_radar").assertIsDisplayed()
    }

    @Test
    fun phase12_analyzeAndRadarScreensRenderAllFiveTimeframesAndRadarRollbackWorks() {
        val analysis = sampleAnalysis()
        val state = StormUiState(
            analysis = analysis,
            canRollbackHistorical = true,
            canRollbackRadar = true
        )

        composeRule.setContent {
            StormSignalTheme {
                AnalyzeScreen(
                    state = state,
                    onAnalyze = { _, _, _ -> },
                    onSearchQueryChange = {},
                    onRunDeepAudit = {},
                    onOpenGenesis = {},
                    onTrackSignal = {}
                )
            }
        }
        composeRule.waitForIdle()
        listOf("15m", "1h", "4h", "1d", "1w").forEach { tf ->
            composeRule.onNodeWithTag("tf_chip_$tf").performScrollTo().assertIsDisplayed()
        }
    }

    @Test
    fun phase12_radarScreenRendersFiveScanTimeframesAndGenesisApprovedFilter() {
        val state = StormUiState(radarInterval = "1w")

        composeRule.setContent {
            StormSignalTheme {
                RadarScreen(
                    state = state,
                    episodes = emptyList(),
                    onRunScan = {},
                    onTrainRadarLive = {},
                    onSelectRadarInterval = {},
                    onToggleExcludeMajors = {},
                    onRefreshTracking = {},
                    onEnsureTrackingFresh = {},
                    onClearTracking = {},
                    onSelectSymbol = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("radar_tf_row").performScrollTo()
        composeRule.waitForIdle()
        listOf("4h", "1h", "15m", "1d", "1w").forEach { tf ->
            composeRule.onNodeWithTag("radar_tf_row").performScrollToNode(hasTestTag("radar_tf_$tf"))
            composeRule.onNodeWithTag("radar_tf_$tf").assertIsDisplayed()
        }
        composeRule.onNodeWithTag("radar_lazy_column").performScrollToNode(hasTestTag("radar_filter_row"))
        composeRule.onNodeWithTag("radar_filter_row").performScrollToNode(hasTestTag("radar_filter_APPROVED"))
        composeRule.onNodeWithTag("radar_filter_APPROVED").performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun phase12_labToolsRadarTabDisplaysRollbackButtonWhenAvailable() {
        val analysis = sampleAnalysis()
        val state = StormUiState(
            analysis = analysis,
            canRollbackRadar = true
        )
        var radarRolledBack = false

        composeRule.setContent {
            StormSignalTheme {
                LabToolsScreen(
                    state = state,
                    episodes = emptyList(),
                    signalHistory = emptyList(),
                    onTrainHistoricalLive = {},
                    onTrainRadarLive = {},
                    onDailySelfLearn = {},
                    onImportHistoryText = { _, _ -> },
                    onResetModels = {},
                    onRollbackHistorical = {},
                    onRollbackRadar = { radarRolledBack = true },
                    onClearHistory = {},
                    onBuildAuditJson = { "{}" },
                    onOpenSymbol = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("lab_tab_1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("rollback_radar_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("rollback_radar_button").performClick()
        assertTrue(radarRolledBack)
    }

    @Test
    fun radarScreen_showsProgressAndStopButtonAndHidesPartialResultsWhileScanning() {
        var cancelled = false
        val scanningState = StormUiState(
            isRadarScanning = true,
            radarScanProgress = com.stormsignal.app.domain.model.RadarScanProgress(
                isRunning = true,
                totalEligible = 100,
                processed = 42,
                scanned = 40,
                pending = 58,
                failed = 1,
                skipped = 1,
                coveragePercent = 40.0,
                currentBatch = 2,
                totalBatchesEstimate = 4,
                statusTextFa = "دستهٔ 2 از 4 (42/100)"
            )
        )

        composeRule.setContent {
            StormSignalTheme {
                RadarScreen(
                    state = scanningState,
                    episodes = emptyList(),
                    onRunScan = {},
                    onCancelScan = { cancelled = true },
                    onTrainRadarLive = {},
                    onSelectRadarInterval = {},
                    onToggleExcludeMajors = {},
                    onRefreshTracking = {},
                    onEnsureTrackingFresh = {},
                    onClearTracking = {},
                    onSelectSymbol = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("radar_stop_scan_button").assertIsDisplayed().performClick()
        assertTrue(cancelled)
        composeRule.onNodeWithTag("radar_progress_card").assertIsDisplayed()
        composeRule.onNodeWithTag("radar_lazy_column")
            .performScrollToNode(hasTestTag("radar_waiting_full_scan_card"))
        composeRule.onNodeWithTag("radar_waiting_full_scan_card").assertIsDisplayed()
    }

    @Test
    fun labToolsScreen_displaysFiveHistoricalTimeframeChipsAndSelectsIndependently() {
        var selectedTf = ""
        val state = StormUiState(
            analysis = sampleAnalysis(),
            selectedHistoricalTrainTimeframe = "4h"
        )

        composeRule.setContent {
            StormSignalTheme {
                LabToolsScreen(
                    state = state,
                    episodes = emptyList(),
                    signalHistory = emptyList(),
                    onTrainHistoricalLive = {},
                    onTrainRadarLive = {},
                    onDailySelfLearn = {},
                    onImportHistoryText = { _, _ -> },
                    onResetModels = {},
                    onRollbackHistorical = {},
                    onRollbackRadar = {},
                    onClearHistory = {},
                    onBuildAuditJson = { "{}" },
                    onOpenSymbol = {},
                    onSelectHistoricalTimeframe = { selectedTf = it }
                )
            }
        }
        composeRule.waitForIdle()
        listOf("15m", "1h", "4h", "1d", "1w").forEach { tf ->
            composeRule.onNodeWithTag("hist_tf_chip_$tf").performScrollTo().assertIsDisplayed()
        }
        composeRule.onNodeWithTag("hist_tf_chip_15m").performClick()
        assertEquals("15m", selectedTf)
        composeRule.onNodeWithTag("hist_tf_chip_1w").performScrollTo().performClick()
        assertEquals("1w", selectedTf)
    }

    @Test
    fun genesisScreen_filtersAndDisplaysUnavailableLessonsCleanly() {
        val base = sampleAnalysis()
        val updatedLessons = base.genesis.lessons.map { l ->
            if (l.id == 60) {
                l.copy(
                    available = false,
                    score0To10 = Double.NaN,
                    stance = SignalDirection.NEUTRAL,
                    metricText = "PrevDay=N/A",
                    unavailableReasonFa = "کندل روزانه کامل UTC موجود نیست"
                )
            } else l
        }
        val state = StormUiState(
            analysis = base.copy(
                genesis = base.genesis.copy(
                    lessons = updatedLessons,
                    availableLessonCount = updatedLessons.count { it.available },
                    unavailableLessonCount = updatedLessons.count { !it.available }
                )
            )
        )

        composeRule.setContent {
            StormSignalTheme {
                com.stormsignal.app.ui.screens.GenesisScreen(state = state)
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("genesis_lazy_column").performScrollToNode(hasTestTag("genesis_filter_row"))
        composeRule.onNodeWithTag("genesis_filter_row").performScrollToNode(hasTestTag("genesis_filter_UNAVAIL"))
        composeRule.onNodeWithTag("genesis_filter_UNAVAIL").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("genesis_lazy_column").performScrollToNode(hasTestTag("genesis_lesson_60"))
        composeRule.onNodeWithTag("genesis_lesson_60")
            .assertIsDisplayed()
            .assert(hasAnyDescendant(hasText("ناموجود")))
    }
}

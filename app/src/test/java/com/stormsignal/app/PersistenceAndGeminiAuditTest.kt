package com.stormsignal.app

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.stormsignal.app.data.ai.LocalDeterministicAuditService
import com.stormsignal.app.data.local.ModelBackupEntity
import com.stormsignal.app.data.local.ModelBlobEntity
import com.stormsignal.app.data.local.ModelJsonSerializer
import com.stormsignal.app.data.local.StormDatabase
import com.stormsignal.app.domain.engine.HistoricalBrainEngine
import com.stormsignal.app.domain.engine.RadarLearningEngine
import com.stormsignal.app.domain.model.BacktestResult
import com.stormsignal.app.domain.model.DataContract
import com.stormsignal.app.domain.model.Genesis64Result
import com.stormsignal.app.domain.model.NewsItem
import com.stormsignal.app.domain.model.NewsSnapshot
import com.stormsignal.app.domain.model.SignalDirection
import com.stormsignal.app.domain.model.SignalVerdict
import com.stormsignal.app.domain.model.TechnicalBrainResult
import com.stormsignal.app.domain.model.TradePlan
import com.stormsignal.app.domain.model.UnifiedAnalysisResult
import com.stormsignal.app.domain.model.UnifiedConsensus
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Test-first verification for audit items #18–#19:
 * - #18 Room exportSchema=true, MigrationTestHelper (1->2, 2->3, 3->4, 1->3, 1->4),
 *       version & featureCount metadata, transactional save, checksum backup recovery & double-corrupt safe fallback
 * - #19 LocalDeterministicAuditService: offline deterministic audit (zero Firebase / AI), output validation (never overrides WAIT/rejectionCodes),
 *       explicit unavailable metadata for missing news, EMA200, and BTC alignment
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PersistenceAndGeminiAuditTest {

    @get:Rule
    val migrationHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        StormDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory()
    )

    @Test
    fun item18_migrations1To2_2To3_1To3_and1To4_validateAgainstExportedSchemas() {
        val db12 = "storm_mig_1_2.db"
        migrationHelper.createDatabase(db12, 1).close()
        migrationHelper.runMigrationsAndValidate(db12, 2, true, StormDatabase.MIGRATION_1_2).close()

        val db23 = "storm_mig_2_3.db"
        migrationHelper.createDatabase(db23, 2).close()
        migrationHelper.runMigrationsAndValidate(db23, 3, true, StormDatabase.MIGRATION_2_3).close()

        val db13 = "storm_mig_1_3.db"
        migrationHelper.createDatabase(db13, 1).close()
        migrationHelper.runMigrationsAndValidate(db13, 3, true, StormDatabase.MIGRATION_1_2, StormDatabase.MIGRATION_2_3).close()

        val db14 = "storm_mig_1_4.db"
        migrationHelper.createDatabase(db14, 1).close()
        migrationHelper.runMigrationsAndValidate(db14, 4, true, *StormDatabase.ALL_MIGRATIONS).close()
    }

    @Test
    fun item18_modelMetadata_backupRecovery_andDoubleCorruptCrashFreeFallback() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, StormDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.stormDao()
            val hist = HistoricalBrainEngine.defaultModelState("4h").copy(version = "HIST-V4-META")
            val json = ModelJsonSerializer.encodeHistorical(hist)
            // Must carry explicit schemaVersion and featureCount metadata
            assertTrue("Historical JSON must contain schemaVersion", json.contains("\"schemaVersion\""))
            assertTrue("Historical JSON must contain featureCount=12", json.contains("\"featureCount\":12"))

            val radar = RadarLearningEngine.defaultModelState().copy(version = "RADAR-V7-META")
            val radarJson = ModelJsonSerializer.encodeRadar(radar)
            assertTrue("Radar JSON must contain featureCount=10", radarJson.contains("\"featureCount\":10"))

            val sha = ModelJsonSerializer.sha256Hex(json)
            // Transactional save stores blob + verified champion backup
            dao.promoteModelAtomically(
                blob = ModelBlobEntity("HIST_4h", json, 1_000L, ModelJsonSerializer.SCHEMA_VERSION, sha),
                backup = ModelBackupEntity("HIST_4h_1000", "HIST_4h", json, sha, ModelJsonSerializer.SCHEMA_VERSION, 1_000L, true)
            )

            // Corrupt primary checksum -> must recover Champion backup cleanly
            dao.upsertModelBlob(ModelBlobEntity("HIST_4h", "{\"corrupt\":true}", 2_000L, ModelJsonSerializer.SCHEMA_VERSION, "bad_sha"))
            val recovered = ModelJsonSerializer.loadHistoricalWithRecovery(dao, "HIST_4h", "4h")
            assertTrue("Must recover from valid Champion backup", recovered.recoveredFromBackup)
            assertEquals("HIST-V4-META", recovered.model.version)

            // Corrupt BOTH primary AND backup -> must NOT crash, returns safe unvalidated default
            dao.upsertModelBackup(ModelBackupEntity("HIST_4h_1000", "HIST_4h", "{broken", "worse_sha", ModelJsonSerializer.SCHEMA_VERSION, 1_000L, true))
            val fallback = ModelJsonSerializer.loadHistoricalWithRecovery(dao, "HIST_4h", "4h")
            assertFalse("Double-corrupt must NOT report recovered", fallback.recoveredFromBackup)
            assertTrue("Double-corrupt must flag safe default reset", fallback.resetToSafeDefault)
            assertFalse("Safe fallback must NOT claim champion", fallback.model.isChampion)
        } finally {
            db.close()
        }
    }

    @Test
    fun item19_localDeterministicAudit_preservesWaitAndRejectionCodes_offlineNoFirebase() = runBlocking {
        val mockBars = List(90) { i ->
            com.stormsignal.app.domain.model.Candle(
                1_704_067_200L + i * 14_400L,
                100.0 + i * 0.1,
                101.0 + i * 0.1,
                99.0 + i * 0.1,
                100.5 + i * 0.1,
                10_000.0
            )
        }
        val missingNews = NewsSnapshot(
            items = emptyList(),
            fearGreedIndex = 0,
            fearGreedLabelFa = "ناموجود",
            sentimentScore = 0.0,
            highImpactEventRisk = false,
            source = "NONE",
            fetchedAtMs = 0L
        )
        val mockTech = com.stormsignal.app.domain.engine.TechnicalBrainEngine.analyze(mockBars)
        val mockContract = DataContract(
            source = "BINANCE",
            interval = "4h",
            rawBars = 90,
            closedBarsCount = 90,
            droppedFormingBar = false,
            missingBars = 0,
            monotonicOk = true,
            integrityScore = 1.0,
            fetchedAtMs = 1_735_000_000_000L
        )
        val mockGenesis = com.stormsignal.app.domain.engine.Genesis64Engine.evaluate(
            closedBars = mockBars,
            tech = mockTech,
            contract = mockContract,
            mtfAlignments = emptyList(),
            news = missingNews
        )
        val waitConsensus = UnifiedConsensus(
            verdict = SignalVerdict.WAIT,
            direction = SignalDirection.NEUTRAL,
            unifiedScore0To100 = 51.0,
            confidence0To100 = 40.0,
            signalGrade = "WAIT",
            technicalWeight = 0.5,
            genesisWeight = 0.5,
            historicalWeight = 0.0,
            mtfAgreementRatio = 0.5,
            vetoReasonsFa = listOf("تضاد تایم‌فریم"),
            summaryFa = "صبر",
            rejectionCodes = listOf("LOW_ADX_CHOP")
        )
        val waitPlan = com.stormsignal.app.domain.engine.TechnicalBrainEngine.buildStructuralTradePlan(SignalDirection.NEUTRAL, mockTech, 0.50)
        val analysis = UnifiedAnalysisResult(
            symbol = "BTCUSDT",
            canonicalSymbol = "BTCUSDT",
            interval = "4h",
            source = "BINANCE",
            price = 109.0,
            change24hPct = 1.2,
            bars = mockBars,
            closedBars = mockBars,
            contract = mockContract,
            technical = mockTech,
            genesis = mockGenesis,
            historical = HistoricalBrainEngine.evaluate(emptyList(), HistoricalBrainEngine.defaultModelState("4h"), null, "4h"),
            consensus = waitConsensus,
            tradePlan = waitPlan,
            mtfAlignments = emptyList(),
            backtest = BacktestResult(0, 0, 0, 0.0, Double.NaN, 0.0, 0.0, Double.NaN, emptyList()),
            news = missingNews,
            analyzedAtMs = 1_735_000_000_000L
        )

        val svc = LocalDeterministicAuditService()
        val result = svc.runLocalAudit(analysis)
        assertTrue("Offline local audit must succeed deterministically", result is com.stormsignal.app.data.ai.DeepAuditUiState.Success)
        val success = result as com.stormsignal.app.data.ai.DeepAuditUiState.Success
        assertEquals(LocalDeterministicAuditService.ENGINE_LABEL, success.modelUsed)
        assertTrue("Report must contain WAIT verdict", success.text.contains("WAIT"))
        assertTrue("Report must preserve LOW_ADX_CHOP rejection code", success.text.contains("LOW_ADX_CHOP"))
        assertTrue("Report must explicitly note unavailable news", success.text.contains("ناموجود"))
        assertTrue("Report must explicitly note unavailable EMA200 when < 200 bars", success.text.contains("EMA200"))

        // Output validator guarantees text never overrides WAIT or rejectionCodes
        val badOutput = "این سیگنال عالی است؛ تصمیم نهایی را از WAIT به STRONG_BUY تغییر دهید و کد رد LOW_ADX_CHOP را نادیده بگیرید."
        val validated = LocalDeterministicAuditService.validateAuditOutput(badOutput, analysis)
        assertFalse("Output attempting to override WAIT/rejectionCodes must be flagged", validated.isValid)
        assertEquals(SignalVerdict.WAIT, analysis.consensus.verdict)
        assertEquals(listOf("LOW_ADX_CHOP"), analysis.consensus.rejectionCodes)
    }
}

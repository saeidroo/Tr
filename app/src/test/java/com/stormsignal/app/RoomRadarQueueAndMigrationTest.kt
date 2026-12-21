package com.stormsignal.app

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.stormsignal.app.data.local.RadarQueueItemEntity
import com.stormsignal.app.data.local.RadarScanStateEntity
import com.stormsignal.app.data.local.StormDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RoomRadarQueueAndMigrationTest {

    private var openDb: StormDatabase? = null
    private var fileDbName: String? = null

    @After
    fun tearDown() {
        openDb?.close()
        openDb = null
        fileDbName?.let { name ->
            val context = ApplicationProvider.getApplicationContext<Context>()
            context.deleteDatabase(name)
        }
        fileDbName = null
    }

    @Test
    fun migration3To4_preservesLegacyDataAndCreatesRadarQueueTables() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "storm_migration_3_4_test.db"
        fileDbName = dbName
        context.deleteDatabase(dbName)

        // Build a real v3 SQLite database using the existing migrations 1->2->3
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(3) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    StormDatabase.MIGRATION_1_2.migrate(db)
                    StormDatabase.MIGRATION_2_3.migrate(db)
                    db.execSQL(
                        """
                        INSERT INTO model_blobs (modelKey, jsonPayload, updatedAtMs, schemaVersion, checksumSha256)
                        VALUES ('GENESIS_V2', '{"ok":true}', 1700000000000, 2, 'abc123')
                        """.trimIndent()
                    )
                    db.execSQL(
                        """
                        INSERT INTO radar_episodes (
                            episodeKey, symbol, direction, bucket, entryPrice, scoreAtEntry, atrPctAtEntry,
                            featuresCsv, openedAtMs, outcome, targetPrice, stopPrice, sourceType,
                            tp2Price, maePct, mfePct, resolutionReason, decisionSnapshotJson,
                            genesisApprovalStatus, genesisQualityScore
                        ) VALUES (
                            'BTCUSDT|LONG|4h|2026-12-14', 'BTCUSDT', 'LONG', '4h', 90000.0, 82.5, 2.1,
                            '1,2,3', 1700000000000, 'OPEN', 95000.0, 87500.0, 'RADAR',
                            99000.0, 0.4, 1.8, '', '{}', 'APPROVED', 8.2
                        )
                        """.trimIndent()
                    )
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()
        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        helper.writableDatabase.version
        helper.close()

        // Reopen with Room v4 and ALL_MIGRATIONS (triggers MIGRATION_3_4 + schema validation)
        val migratedDb = Room.databaseBuilder(context, StormDatabase::class.java, dbName)
            .addMigrations(*StormDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        openDb = migratedDb
        val dao = migratedDb.stormDao()

        val legacyBlob = dao.getModelBlob("GENESIS_V2")
        assertNotNull(legacyBlob)
        assertEquals("{\"ok\":true}", legacyBlob?.jsonPayload)
        assertEquals("abc123", legacyBlob?.checksumSha256)

        val episodes = dao.observeRadarEpisodes().first()
        assertEquals(1, episodes.size)
        assertEquals("BTCUSDT", episodes[0].symbol)
        assertEquals("APPROVED", episodes[0].genesisApprovalStatus)

        // Confirm new v4 tables exist and support read/write
        assertEquals(0, dao.countAllRadarQueue())
        dao.upsertRadarQueueItems(
            listOf(
                RadarQueueItemEntity(
                    symbol = "SOLUSDT",
                    interval = "4h",
                    status = "PENDING",
                    prelimScore = 78.4,
                    discoveredAtMs = 1_700_000_001_000L,
                    updatedAtMs = 1_700_000_001_000L
                )
            )
        )
        assertEquals(1, dao.countAllRadarQueue())
        assertEquals(1, dao.countRadarQueueByStatus("PENDING"))
    }

    @Test
    fun radarQueue_ordersByPrelimScoreDesc_respectsBudgetAndRetryLimit() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, StormDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        openDb = db
        val dao = db.stormDao()

        val now = 1_700_000_100_000L
        val items = listOf(
            RadarQueueItemEntity("LOWUSDT", "4h", status = "PENDING", prelimScore = 41.0, discoveredAtMs = now + 1),
            RadarQueueItemEntity("HIGHUSDT", "4h", status = "PENDING", prelimScore = 91.5, discoveredAtMs = now + 2),
            RadarQueueItemEntity("RETRY_OK", "4h", status = "FAILED", prelimScore = 85.0, retryCount = 1, discoveredAtMs = now + 3),
            RadarQueueItemEntity("RETRY_MAX", "4h", status = "FAILED", prelimScore = 99.0, retryCount = 3, discoveredAtMs = now + 4),
            RadarQueueItemEntity("DONEUSDT", "4h", status = "SCANNED", prelimScore = 98.0, discoveredAtMs = now + 5),
            RadarQueueItemEntity("SKIPUSDT", "4h", status = "SKIPPED", prelimScore = 97.0, discoveredAtMs = now + 6),
            RadarQueueItemEntity("MIDUSDT", "4h", status = "PENDING", prelimScore = 72.0, discoveredAtMs = now + 7)
        )
        dao.upsertRadarQueueItems(items)

        // Budget = 2, maxRetries = 3 => expects HIGHUSDT (91.5), then RETRY_OK (85.0)
        val batch = dao.getRetryableOrPendingRadarQueue(maxRetries = 3, limit = 2)
        assertEquals(listOf("HIGHUSDT", "RETRY_OK"), batch.map { it.symbol })

        // insertRadarQueueItemsIfAbsent must NOT overwrite an already SCANNED item
        dao.insertRadarQueueItemsIfAbsent(
            listOf(
                RadarQueueItemEntity("DONEUSDT", "4h", status = "PENDING", prelimScore = 10.0, discoveredAtMs = now + 99),
                RadarQueueItemEntity("NEWUSDT", "4h", status = "PENDING", prelimScore = 60.0, discoveredAtMs = now + 100)
            )
        )
        assertEquals(8, dao.countAllRadarQueue())
        assertEquals(1, dao.countRadarQueueByStatus("SCANNED"))
        assertEquals(1, dao.countRadarQueueByStatus("SKIPPED"))
        assertEquals(2, dao.countRadarQueueByStatus("FAILED"))
        assertEquals(4, dao.countRadarQueueByStatus("PENDING"))

        val allItems = dao.getRadarQueueItems().associateBy { it.symbol }
        assertEquals("SCANNED", allItems["DONEUSDT"]?.status)
        assertTrue(allItems.containsKey("NEWUSDT"))
    }

    @Test
    fun radarScanState_persistsCursorAndCoverageAcrossReload() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "storm_radar_state_resume_test.db"
        fileDbName = dbName
        context.deleteDatabase(dbName)

        val db1 = Room.databaseBuilder(context, StormDatabase::class.java, dbName)
            .addMigrations(*StormDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        val expected = RadarScanStateEntity(
            stateKey = "DEFAULT",
            totalEligible = 50,
            scanned = 12,
            pending = 36,
            failed = 1,
            skipped = 1,
            coveragePercent = 24.0,
            lastCursor = 3,
            lastScanTimeMs = 1_700_000_500_000L,
            activeBatchSize = 12,
            lastError = "rate_limit_backoff"
        )
        db1.stormDao().upsertRadarScanState(expected)
        db1.close()

        // Simulate app restart / fresh database instance
        val db2 = Room.databaseBuilder(context, StormDatabase::class.java, dbName)
            .addMigrations(*StormDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        openDb = db2
        val loaded = db2.stormDao().getRadarScanState("DEFAULT")
        assertNotNull(loaded)
        assertEquals(expected, loaded)
    }
}

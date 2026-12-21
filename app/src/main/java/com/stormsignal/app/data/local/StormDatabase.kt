package com.stormsignal.app.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "model_blobs")
data class ModelBlobEntity(
    @PrimaryKey val modelKey: String,
    val jsonPayload: String,
    val updatedAtMs: Long,
    val schemaVersion: Int = 2,
    val checksumSha256: String = ""
)

@Entity(tableName = "model_backups")
data class ModelBackupEntity(
    @PrimaryKey val backupKey: String,
    val modelKey: String,
    val jsonPayload: String,
    val checksumSha256: String,
    val schemaVersion: Int = 2,
    val createdAtMs: Long,
    val isChampion: Boolean = false
)

@Entity(tableName = "training_checkpoints")
data class TrainingCheckpointEntity(
    @PrimaryKey val checkpointKey: String,
    val payloadJson: String,
    val progress: Float,
    val updatedAtMs: Long
)

@Entity(tableName = "radar_episodes")
data class RadarEpisodeEntity(
    @PrimaryKey val episodeKey: String, // e.g., FETUSDT|LONG|4h|2026-12-14
    val symbol: String,
    val direction: String,
    val bucket: String,
    val entryPrice: Double,
    val scoreAtEntry: Double,
    val atrPctAtEntry: Double,
    val featuresCsv: String,
    val openedAtMs: Long,
    val resolvedAtMs: Long? = null,
    val resolvedPrice: Double? = null,
    val realizedReturnPct: Double? = null,
    val outcome: String = "OPEN",
    val targetPrice: Double = 0.0,
    val stopPrice: Double = 0.0,
    val lastCheckedPrice: Double? = null,
    val lastCheckedAtMs: Long? = null,
    val peakReturnPct: Double? = null,
    val sourceType: String = "RADAR",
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

@Entity(tableName = "signal_history")
data class SignalHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val symbol: String,
    val interval: String,
    val source: String,
    val verdict: String,
    val direction: String,
    val unifiedScore: Double,
    val confidence: Double,
    val entryPrice: Double,
    val stopLoss: Double,
    val tp1: Double,
    val rr1: Double,
    val evNetPct: Double,
    val summaryFa: String,
    val analyzedAtMs: Long,
    val tp2: Double = 0.0,
    val rejectionCodesCsv: String = "",
    val genesisQualityGate: Double = 5.0,
    val historicalRegime: String = "",
    val isCalibrated: Boolean = false,
    val decisionSnapshotJson: String = ""
)

@Entity(tableName = "radar_scan_state")
data class RadarScanStateEntity(
    @PrimaryKey val stateKey: String = "DEFAULT",
    val totalEligible: Int = 0,
    val scanned: Int = 0,
    val pending: Int = 0,
    val failed: Int = 0,
    val skipped: Int = 0,
    val coveragePercent: Double = 0.0,
    val lastCursor: Int = 0,
    val lastScanTimeMs: Long = 0L,
    val activeBatchSize: Int = 0,
    val lastError: String = ""
)

@Entity(tableName = "radar_candidate_queue")
data class RadarQueueItemEntity(
    @PrimaryKey val symbol: String,
    val interval: String,
    val stage: String = "BROAD", // BROAD | DEEP
    val status: String = "PENDING", // PENDING | SCANNED | FAILED | SKIPPED
    val prelimScore: Double = 0.0,
    val direction: String = "NEUTRAL",
    val phase: String = "NEUTRAL",
    val lastError: String = "",
    val retryCount: Int = 0,
    val discoveredAtMs: Long = 0L,
    val updatedAtMs: Long = 0L
)

@Dao
interface StormDao {
    @Query("SELECT * FROM model_blobs WHERE modelKey = :key LIMIT 1")
    suspend fun getModelBlob(key: String): ModelBlobEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertModelBlob(blob: ModelBlobEntity)

    @Query("SELECT * FROM model_backups WHERE modelKey = :modelKey ORDER BY createdAtMs DESC LIMIT 5")
    suspend fun getBackupsForModel(modelKey: String): List<ModelBackupEntity>

    @Query("SELECT * FROM model_backups WHERE backupKey = :backupKey LIMIT 1")
    suspend fun getModelBackup(backupKey: String): ModelBackupEntity?

    @Query("SELECT * FROM model_backups WHERE modelKey = :modelKey AND isChampion = 1 ORDER BY createdAtMs DESC LIMIT 1")
    suspend fun getChampionBackup(modelKey: String): ModelBackupEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertModelBackup(backup: ModelBackupEntity)

    @Query("UPDATE model_backups SET isChampion = 0 WHERE modelKey = :modelKey")
    suspend fun clearChampionFlag(modelKey: String)

    @Transaction
    suspend fun promoteModelAtomically(
        blob: ModelBlobEntity,
        backup: ModelBackupEntity
    ) {
        clearChampionFlag(blob.modelKey)
        upsertModelBackup(backup.copy(isChampion = true))
        upsertModelBlob(blob)
    }

    @Query("SELECT * FROM training_checkpoints WHERE checkpointKey = :key LIMIT 1")
    suspend fun getCheckpoint(key: String): TrainingCheckpointEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCheckpoint(cp: TrainingCheckpointEntity)

    @Query("DELETE FROM training_checkpoints WHERE checkpointKey = :key")
    suspend fun deleteCheckpoint(key: String)

    @Query("SELECT * FROM radar_episodes ORDER BY openedAtMs DESC LIMIT 200")
    fun observeRadarEpisodes(): Flow<List<RadarEpisodeEntity>>

    @Query("SELECT * FROM radar_episodes WHERE outcome = 'OPEN'")
    suspend fun getOpenRadarEpisodes(): List<RadarEpisodeEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertRadarEpisodesIfAbsent(episodes: List<RadarEpisodeEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRadarEpisodes(episodes: List<RadarEpisodeEntity>)

    @Query("DELETE FROM radar_episodes")
    suspend fun clearRadarEpisodes()

    @Query("SELECT * FROM signal_history ORDER BY analyzedAtMs DESC LIMIT 100")
    fun observeSignalHistory(): Flow<List<SignalHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSignalHistory(entry: SignalHistoryEntity)

    @Query("DELETE FROM signal_history")
    suspend fun clearSignalHistory()

    @Query("SELECT * FROM radar_scan_state WHERE stateKey = :key LIMIT 1")
    suspend fun getRadarScanState(key: String = "DEFAULT"): RadarScanStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRadarScanState(state: RadarScanStateEntity)

    @Query("SELECT * FROM radar_candidate_queue ORDER BY prelimScore DESC LIMIT 300")
    suspend fun getRadarQueueItems(): List<RadarQueueItemEntity>

    @Query("SELECT * FROM radar_candidate_queue WHERE status = 'PENDING' ORDER BY prelimScore DESC LIMIT :limit")
    suspend fun getPendingRadarQueue(limit: Int = 64): List<RadarQueueItemEntity>

    @Query(
        """
        SELECT * FROM radar_candidate_queue
        WHERE status = 'PENDING' OR (status = 'FAILED' AND retryCount < :maxRetries)
        ORDER BY prelimScore DESC, discoveredAtMs ASC
        LIMIT :limit
        """
    )
    suspend fun getRetryableOrPendingRadarQueue(maxRetries: Int = 3, limit: Int = 32): List<RadarQueueItemEntity>

    @Query("SELECT COUNT(*) FROM radar_candidate_queue")
    suspend fun countAllRadarQueue(): Int

    @Query("SELECT COUNT(*) FROM radar_candidate_queue WHERE status = :status")
    suspend fun countRadarQueueByStatus(status: String): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertRadarQueueItemsIfAbsent(items: List<RadarQueueItemEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRadarQueueItems(items: List<RadarQueueItemEntity>)

    @Query("DELETE FROM radar_candidate_queue")
    suspend fun clearRadarQueue()
}

@Database(
    entities = [
        ModelBlobEntity::class,
        ModelBackupEntity::class,
        TrainingCheckpointEntity::class,
        RadarEpisodeEntity::class,
        SignalHistoryEntity::class,
        RadarScanStateEntity::class,
        RadarQueueItemEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class StormDatabase : RoomDatabase() {
    abstract fun stormDao(): StormDao

    companion object {
        @Volatile
        private var INSTANCE: StormDatabase? = null

        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS model_blobs (
                        modelKey TEXT NOT NULL PRIMARY KEY,
                        jsonPayload TEXT NOT NULL,
                        updatedAtMs INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS radar_episodes (
                        episodeKey TEXT NOT NULL PRIMARY KEY,
                        symbol TEXT NOT NULL,
                        direction TEXT NOT NULL,
                        bucket TEXT NOT NULL,
                        entryPrice REAL NOT NULL,
                        scoreAtEntry REAL NOT NULL,
                        atrPctAtEntry REAL NOT NULL,
                        featuresCsv TEXT NOT NULL,
                        openedAtMs INTEGER NOT NULL,
                        resolvedAtMs INTEGER,
                        resolvedPrice REAL,
                        realizedReturnPct REAL,
                        outcome TEXT NOT NULL,
                        targetPrice REAL NOT NULL,
                        stopPrice REAL NOT NULL,
                        lastCheckedPrice REAL,
                        lastCheckedAtMs INTEGER,
                        peakReturnPct REAL,
                        sourceType TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS signal_history (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        symbol TEXT NOT NULL,
                        interval TEXT NOT NULL,
                        source TEXT NOT NULL,
                        verdict TEXT NOT NULL,
                        direction TEXT NOT NULL,
                        unifiedScore REAL NOT NULL,
                        confidence REAL NOT NULL,
                        entryPrice REAL NOT NULL,
                        stopLoss REAL NOT NULL,
                        tp1 REAL NOT NULL,
                        rr1 REAL NOT NULL,
                        evNetPct REAL NOT NULL,
                        summaryFa TEXT NOT NULL,
                        analyzedAtMs INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE model_blobs ADD COLUMN schemaVersion INTEGER NOT NULL DEFAULT 2")
                db.execSQL("ALTER TABLE model_blobs ADD COLUMN checksumSha256 TEXT NOT NULL DEFAULT ''")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS model_backups (
                        backupKey TEXT NOT NULL PRIMARY KEY,
                        modelKey TEXT NOT NULL,
                        jsonPayload TEXT NOT NULL,
                        checksumSha256 TEXT NOT NULL,
                        schemaVersion INTEGER NOT NULL,
                        createdAtMs INTEGER NOT NULL,
                        isChampion INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS training_checkpoints (
                        checkpointKey TEXT NOT NULL PRIMARY KEY,
                        payloadJson TEXT NOT NULL,
                        progress REAL NOT NULL,
                        updatedAtMs INTEGER NOT NULL
                    )
                    """.trimIndent()
                )

                db.execSQL("ALTER TABLE radar_episodes ADD COLUMN tp2Price REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE radar_episodes ADD COLUMN maePct REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE radar_episodes ADD COLUMN mfePct REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE radar_episodes ADD COLUMN netReturnAfterFeePct REAL")
                db.execSQL("ALTER TABLE radar_episodes ADD COLUMN timeToResolutionMs INTEGER")
                db.execSQL("ALTER TABLE radar_episodes ADD COLUMN resolutionReason TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE radar_episodes ADD COLUMN decisionSnapshotJson TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE radar_episodes ADD COLUMN genesisApprovalStatus TEXT NOT NULL DEFAULT 'UNKNOWN'")
                db.execSQL("ALTER TABLE radar_episodes ADD COLUMN genesisQualityScore REAL NOT NULL DEFAULT 0.0")

                db.execSQL("ALTER TABLE signal_history ADD COLUMN tp2 REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE signal_history ADD COLUMN rejectionCodesCsv TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE signal_history ADD COLUMN genesisQualityGate REAL NOT NULL DEFAULT 5.0")
                db.execSQL("ALTER TABLE signal_history ADD COLUMN historicalRegime TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE signal_history ADD COLUMN isCalibrated INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE signal_history ADD COLUMN decisionSnapshotJson TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS radar_scan_state (
                        stateKey TEXT NOT NULL PRIMARY KEY,
                        totalEligible INTEGER NOT NULL,
                        scanned INTEGER NOT NULL,
                        pending INTEGER NOT NULL,
                        failed INTEGER NOT NULL,
                        skipped INTEGER NOT NULL,
                        coveragePercent REAL NOT NULL,
                        lastCursor INTEGER NOT NULL,
                        lastScanTimeMs INTEGER NOT NULL,
                        activeBatchSize INTEGER NOT NULL,
                        lastError TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS radar_candidate_queue (
                        symbol TEXT NOT NULL PRIMARY KEY,
                        interval TEXT NOT NULL,
                        stage TEXT NOT NULL,
                        status TEXT NOT NULL,
                        prelimScore REAL NOT NULL,
                        direction TEXT NOT NULL,
                        phase TEXT NOT NULL,
                        lastError TEXT NOT NULL,
                        retryCount INTEGER NOT NULL,
                        discoveredAtMs INTEGER NOT NULL,
                        updatedAtMs INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val ALL_MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)

        fun getInstance(context: Context): StormDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    StormDatabase::class.java,
                    "storm_signal_v2.db"
                )
                    .addMigrations(*ALL_MIGRATIONS)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

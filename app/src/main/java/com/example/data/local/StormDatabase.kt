package com.example.data.local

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
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "model_blobs")
data class ModelBlobEntity(
    @PrimaryKey val modelKey: String,
    val jsonPayload: String,
    val updatedAtMs: Long
)

@Entity(tableName = "radar_episodes")
data class RadarEpisodeEntity(
    @PrimaryKey val episodeKey: String, // e.g., FETUSDT|LONG|2026-12-14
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
    val sourceType: String = "RADAR"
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
    val analyzedAtMs: Long
)

@Dao
interface StormDao {
    @Query("SELECT * FROM model_blobs WHERE modelKey = :key LIMIT 1")
    suspend fun getModelBlob(key: String): ModelBlobEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertModelBlob(blob: ModelBlobEntity)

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
}

@Database(
    entities = [ModelBlobEntity::class, RadarEpisodeEntity::class, SignalHistoryEntity::class],
    version = 2,
    exportSchema = false
)
abstract class StormDatabase : RoomDatabase() {
    abstract fun stormDao(): StormDao

    companion object {
        @Volatile
        private var INSTANCE: StormDatabase? = null

        fun getInstance(context: Context): StormDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    StormDatabase::class.java,
                    "storm_signal_v2.db"
                ).fallbackToDestructiveMigration(dropAllTables = true).build().also { INSTANCE = it }
            }
        }
    }
}

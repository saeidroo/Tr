package com.stormsignal.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.stormsignal.app.data.local.ModelBlobEntity
import com.stormsignal.app.data.local.ModelJsonSerializer as RoomModelJsonSerializer
import com.stormsignal.app.data.local.StormDatabase
import com.stormsignal.app.domain.engine.Genesis64Engine
import com.stormsignal.app.domain.engine.HistoricalBrainEngine
import com.stormsignal.app.domain.engine.ModelJsonSerializer as DomainModelJsonSerializer
import com.stormsignal.app.domain.engine.PumpDumpRadarScorer
import com.stormsignal.app.domain.engine.RadarLearningEngine
import com.stormsignal.app.domain.engine.StormAnalysisCoordinator
import com.stormsignal.app.domain.engine.StormRadarEngine
import com.stormsignal.app.domain.engine.TechnicalBrainEngine
import com.stormsignal.app.domain.engine.TriBrainConsensusEngine
import com.stormsignal.app.domain.model.Candle
import com.stormsignal.app.domain.model.DataContract
import com.stormsignal.app.domain.model.MarketTicker
import com.stormsignal.app.domain.model.NewsSnapshot
import com.stormsignal.app.domain.model.SignalDirection
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Stage 30 audit verifying offline bundled radar models under `assets/models/`
 * (`radar_model_4h.json` and `radar_model_1d.json`), Room -> assets -> default recovery,
 * dual serializer compatibility, unvalidated 10% weight cap, and TriBrainConsensusEngine parity.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Stage30BuildAndArchitectureAuditTest {

    private fun makeBars(count: Int, stepSec: Long): List<Candle> {
        val baseTime = 1_720_000_000L
        var price = 100.0
        return List(count) { i ->
            val open = price
            val delta = if (i % 5 == 0) -0.35 else 0.48
            val close = (open + delta).coerceAtLeast(1.0)
            price = close
            Candle(
                timeSec = baseTime + i * stepSec,
                open = open,
                high = maxOf(open, close) + 0.55,
                low = minOf(open, close) - 0.45,
                close = close,
                volume = 1_500.0 + (i % 12) * 140.0
            )
        }
    }

    @Test
    fun offlineRadarAssets_loadDecodeAndMatchReadmeChecksums() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val assets = ctx.assets
        val readme = assets.open("models/README.md").bufferedReader(Charsets.UTF_8).use { it.readText() }

        for ((tf, stepSec) in listOf("4h" to 14_400L, "1d" to 86_400L)) {
            val assetPath = "models/radar_model_${tf}.json"
            val rawJson = assets.open(assetPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
            val sha = RoomModelJsonSerializer.sha256Hex(rawJson)
            assertTrue("README.md must record exact SHA-256 for $assetPath ($sha)", readme.contains(sha))

            // Both serializers must decode the exact same asset JSON cleanly
            val roomDecoded = RoomModelJsonSerializer.decodeRadarChecked(rawJson, sha, fallbackTimeframe = tf)
            assertTrue("Room serializer failed for $assetPath: ${roomDecoded.errorReason}", roomDecoded.isValid)

            val (domainDecoded, domainOk) = DomainModelJsonSerializer.decodeRadarModelChecked(rawJson, fallbackTimeframe = tf)
            assertTrue("Domain serializer failed for $assetPath", domainOk)

            val model = roomDecoded.value
            assertEquals(tf, model.timeframe)
            assertEquals("RADAR-V8-${tf.uppercase()}-DEFAULT", model.modelId)
            assertEquals("UNVALIDATED-PRIOR-${tf.uppercase()}-V8", model.version)
            assertEquals("UNVALIDATED_BASELINE", model.metrics.validationStatus)
            assertEquals("BUNDLED_OFFLINE_UNVALIDATED_ASSET", model.metrics.datasetProvenance)
            assertFalse(model.isChampion)
            assertFalse(model.metrics.championPromoted)
            assertFalse(model.metrics.purgedSplitVerified)
            assertEquals(10, model.pumpWeights.weights.size)
            assertEquals(10, model.dumpWeights.weights.size)
            assertEquals(10, model.featureMeans.size)
            assertEquals(10, model.featureStds.size)
            assertEquals(10, model.featureLifts.size)
            assertTrue(model.pumpWeights.weights.all(Double::isFinite))
            assertTrue(model.dumpWeights.weights.all(Double::isFinite))
            assertEquals(model.pumpWeights.weights, domainDecoded.pumpWeights.weights)
            assertEquals(model.dumpWeights.weights, domainDecoded.dumpWeights.weights)

            // Safety invariants: unvalidated asset must never exceed 10% weight cap
            assertFalse(RadarLearningEngine.isValidatedForTimeframe(model, tf))
            val bars = makeBars(120, stepSec)
            val scored = PumpDumpRadarScorer.score(bars, model, interval = tf)
            assertTrue(scored.effectiveWeight <= StormRadarEngine.UNVALIDATED_RADAR_MAX_WEIGHT + 1e-12)
            assertEquals(10, scored.features.size)
            assertFalse(scored.isValidatedModel)

            // Verify coordinator helper loads the exact bundled asset
            val viaHelper = StormAnalysisCoordinator.loadRadarFromAssets(assets, tf)
            assertNotNull(viaHelper)
            assertEquals("BUNDLED_OFFLINE_UNVALIDATED_ASSET", viaHelper!!.metrics.datasetProvenance)
        }
    }

    @Test
    fun roomAssetsDefaultFallbackOrder_andTriBrainCompatibility_verified() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(ctx, StormDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.stormDao()

            // 1. Empty DB -> falls back to bundled asset for 4h and 1d
            for (tf in listOf("4h", "1d")) {
                val loaded = StormAnalysisCoordinator.loadRadarModel(dao, tf, ctx)
                assertEquals(tf, loaded.timeframe)
                assertEquals("BUNDLED_OFFLINE_UNVALIDATED_ASSET", loaded.metrics.datasetProvenance)
                assertFalse(loaded.isChampion)
            }

            // 2. Corrupt DB row (no valid backup) -> falls back to bundled asset (resetToSafeDefault = true)
            dao.upsertModelBlob(
                ModelBlobEntity(
                    modelKey = "radar_model_v7_4h",
                    jsonPayload = "{corrupted_json",
                    checksumSha256 = "deadbeef",
                    schemaVersion = RoomModelJsonSerializer.SCHEMA_VERSION,
                    updatedAtMs = 1_000L
                )
            )
            val recovered = RoomModelJsonSerializer.loadRadarWithRecovery(dao, "radar_model_v7_4h", "4h", ctx.assets)
            assertTrue(recovered.resetToSafeDefault)
            assertEquals("BUNDLED_OFFLINE_UNVALIDATED_ASSET", recovered.model.metrics.datasetProvenance)

            // 3. Valid DB row takes precedence over bundled asset
            val customModel = RadarLearningEngine.defaultModelState("4h").let {
                it.copy(
                    version = "CUSTOM-ROOM-4H-TEST",
                    metrics = it.metrics.copy(datasetProvenance = "ROOM_PERSISTED_TEST")
                )
            }
            val customJson = RoomModelJsonSerializer.encodeRadar(customModel)
            dao.upsertModelBlob(
                ModelBlobEntity(
                    modelKey = "radar_model_v7_4h",
                    jsonPayload = customJson,
                    checksumSha256 = RoomModelJsonSerializer.sha256Hex(customJson),
                    schemaVersion = RoomModelJsonSerializer.SCHEMA_VERSION,
                    updatedAtMs = 2_000L
                )
            )
            val fromRoom = StormAnalysisCoordinator.loadRadarModel(dao, "4h", ctx)
            assertEquals("CUSTOM-ROOM-4H-TEST", fromRoom.version)
            assertEquals("ROOM_PERSISTED_TEST", fromRoom.metrics.datasetProvenance)

            // 4. End-to-end compatibility with StormRadarEngine + TriBrainConsensusEngine.buildConsensusAndPlan
            val asset1d = StormAnalysisCoordinator.loadRadarModel(dao, "1d", ctx)
            val bars = makeBars(120, 86_400L)
            val histModel = HistoricalBrainEngine.defaultModelState("1d")
            val tech = TechnicalBrainEngine.analyze(bars, includeAnalogs = false, sourceTimeframe = "1d")
            val hist = HistoricalBrainEngine.evaluate(bars, histModel, null, "1d")
            val contract = DataContract(
                source = "BINANCE",
                interval = "1d",
                rawBars = 121,
                closedBarsCount = 120,
                droppedFormingBar = true,
                missingBars = 0,
                monotonicOk = true,
                integrityScore = 0.96,
                fetchedAtMs = System.currentTimeMillis()
            )
            val candidate = StormRadarEngine.evaluateCandidate(
                ticker = MarketTicker(
                    symbol = "SOLUSDT",
                    baseAsset = "SOL",
                    price = bars.last().close,
                    change24hPct = 2.5,
                    high24h = bars.last().high,
                    low24h = bars.last().low,
                    quoteVolume24h = 20_000_000.0,
                    source = "BINANCE"
                ),
                closed = bars,
                btcClosed = null,
                radarModel = asset1d,
                histModel = histModel,
                interval = "1d",
                source = "BINANCE",
                precomputedTech = tech,
                precomputedHist = hist,
                realContract = contract
            )
            assertNotNull(candidate)
            assertTrue(candidate!!.radarModelWeightApplied <= StormRadarEngine.UNVALIDATED_RADAR_MAX_WEIGHT + 1e-12)

            val emptyNews = NewsSnapshot(
                items = emptyList(),
                fearGreedIndex = 50,
                fearGreedLabelFa = "خنثی",
                sentimentScore = 0.0,
                highImpactEventRisk = false,
                source = "NONE",
                fetchedAtMs = System.currentTimeMillis()
            )
            val genesis = Genesis64Engine.evaluate(bars, tech, contract, emptyList(), emptyNews)
            val (consensus, plan) = TriBrainConsensusEngine.buildConsensusAndPlan(
                tech = tech,
                genesis = genesis,
                historical = hist,
                mtfAlignments = emptyList(),
                news = emptyNews
            )
            assertTrue(consensus.confidence0To100.isFinite())
            assertTrue(plan.entry.isFinite())

            val (decided, decidedPlan) = TriBrainConsensusEngine.decide(
                symbol = "SOLUSDT",
                interval = "1d",
                contract = contract,
                tech = tech,
                genesis = genesis,
                historical = hist,
                radarCandidate = candidate,
                mtfAlignments = emptyList(),
                news = emptyNews
            )
            assertTrue(decided.confidence0To100.isFinite())
            assertTrue(decidedPlan.entry.isFinite())
            // With unvalidated baseline historical inactive, its 17% returns to Technical/Structure (75%+17%=92%) + 8% Radar = 100%
            assertEquals(0.0, decided.historicalWeight, 1e-9)
            assertEquals(0.92, decided.technicalWeight + decided.genesisWeight, 1e-9)
        } finally {
            db.close()
        }
    }

    @Test
    fun offlineHistoricalAssets_loadWithExplicit10Fto12FPaddingAndKeepFailClosed() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val assets = ctx.assets
        val readme = assets.open("models/README.md").bufferedReader(Charsets.UTF_8).use { it.readText() }
        val db = Room.inMemoryDatabaseBuilder(ctx, StormDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.stormDao()
            for ((tf, stepSec) in listOf("4h" to 14_400L, "1d" to 86_400L)) {
                val path = "models/historical_model_${tf}.json"
                val rawJson = assets.open(path).bufferedReader(Charsets.UTF_8).use { it.readText() }
                val sha = RoomModelJsonSerializer.sha256Hex(rawJson)
                assertTrue("README.md must record exact SHA-256 for $path ($sha)", readme.contains(sha))

                // Both serializers succeed via explicit 10F->12F neutral padding
                val roomOutcome = RoomModelJsonSerializer.decodeHistoricalChecked(rawJson, sha)
                assertTrue("Room serializer must load $path via 10F->12F padding: ${roomOutcome.errorReason}", roomOutcome.isValid)

                val (domainModel, domainValid) = DomainModelJsonSerializer.decodeHistoricalModelChecked(rawJson, tf)
                assertTrue("Domain serializer must load $path via 10F->12F padding", domainValid)

                val model = roomOutcome.value
                assertEquals(tf, model.timeframe)
                assertEquals(12, model.longWeights.weights.size)
                assertEquals(12, model.shortWeights.weights.size)
                assertEquals(12, model.featureMeans.size)
                assertEquals(12, model.featureStds.size)
                assertEquals(0.0, model.longWeights.weights[10], 1e-12)
                assertEquals(0.0, model.longWeights.weights[11], 1e-12)
                assertEquals(0.0, model.shortWeights.weights[10], 1e-12)
                assertEquals(0.0, model.shortWeights.weights[11], 1e-12)
                assertEquals(0.0, model.featureMeans[10], 1e-12)
                assertEquals(0.0, model.featureMeans[11], 1e-12)
                assertEquals(1.0, model.featureStds[10], 1e-12)
                assertEquals(1.0, model.featureStds[11], 1e-12)
                assertEquals(model.longWeights.weights, domainModel.longWeights.weights)
                assertEquals(model.shortWeights.weights, domainModel.shortWeights.weights)

                // Explicit audit metadata recorded, unvalidated safety flags preserved
                assertTrue(model.metrics.evaluationSummaryFa.contains("10F→12F"))
                assertTrue(model.metrics.dataSourceLabel.contains(DomainModelJsonSerializer.PADDING_10F_TO_12F_AUDIT_TAG))
                assertFalse(model.isChampion)
                assertFalse(model.metrics.championPromoted)
                assertFalse(model.metrics.purgedSplitVerified)
                assertFalse(model.metrics.isCalibrated)
                assertFalse(HistoricalBrainEngine.isValidatedForTimeframe(model, tf))

                // Room empty -> falls back to bundled padded asset
                val loaded = StormAnalysisCoordinator.loadHistoricalModel(dao = dao, interval = tf, appContext = ctx)
                assertEquals("V8-HIST-10F-${tf.uppercase()}", loaded.version)
                assertEquals(12, loaded.longWeights.weights.size)
                assertFalse(loaded.isChampion)

                // HistoricalBrainEngine fails closed on unvalidated padded model (INSUFFICIENT_VALIDATION, NaN probs, no consensus vote)
                val evalResult = HistoricalBrainEngine.evaluate(makeBars(120, stepSec), loaded, null, tf)
                assertEquals("INSUFFICIENT_VALIDATION", evalResult.validationStatus)
                assertEquals(SignalDirection.NEUTRAL, evalResult.direction)
                assertTrue("Unvalidated padded model must return NaN longProb/shortProb", evalResult.longProb.isNaN() && evalResult.shortProb.isNaN())
                assertFalse("Padded unvalidated model must not claim validated consensus participation", evalResult.isParticipatingInConsensus)
            }

            // Fail-closed: corrupt DB row recovers to bundled padded asset with resetToSafeDefault = true
            dao.upsertModelBlob(
                ModelBlobEntity(
                    modelKey = "historical_model_v4_4h",
                    jsonPayload = "{broken_hist_json",
                    checksumSha256 = "badsha",
                    schemaVersion = RoomModelJsonSerializer.SCHEMA_VERSION,
                    updatedAtMs = 1_000L
                )
            )
            val recovered = RoomModelJsonSerializer.loadHistoricalWithRecovery(dao, "historical_model_v4_4h", "4h", ctx.assets)
            assertTrue(recovered.resetToSafeDefault)
            assertEquals("V8-HIST-10F-4H", recovered.model.version)
            assertEquals(12, recovered.model.longWeights.weights.size)

            // Fail-closed: invalid dimension (9) and NaN weights are strictly rejected to defaultModelState
            val orig4hJson = assets.open("models/historical_model_4h.json")
                .bufferedReader(Charsets.UTF_8).use { it.readText() }
            val invalidDimJson = orig4hJson.replaceFirst(Regex("-0\\.007835535478574395,\\s*"), "")
            assertTrue("Test fixture must actually remove one weight element (CRLF-safe)", invalidDimJson != orig4hJson)
            val badDimRoom = RoomModelJsonSerializer.decodeHistoricalChecked(invalidDimJson)
            assertFalse("Non-10/12 dimension must fail closed", badDimRoom.isValid)
            assertEquals("UNVALIDATED_BASELINE", badDimRoom.value.metrics.validationStatus)

            val nanJson = orig4hJson.replaceFirst("-0.007835535478574395", "NaN")
            assertTrue("Test fixture must actually inject NaN weight", nanJson != orig4hJson)
            val nanRoom = RoomModelJsonSerializer.decodeHistoricalChecked(nanJson)
            assertFalse("NaN weight must fail closed", nanRoom.isValid)
            assertEquals("UNVALIDATED_BASELINE", nanRoom.value.metrics.validationStatus)
            val (_, nanDomainOk) = DomainModelJsonSerializer.decodeHistoricalModelChecked(nanJson, "4h")
            assertFalse("NaN weight must fail closed in domain serializer", nanDomainOk)
        } finally {
            db.close()
        }
    }

    @Test
    fun modelWeightProfiles_standard25AndChampion45_verified() {
        // 1. Default unvalidated non-champion stays strictly on STANDARD_25 (75% Tech+Gen / 17% Hist / 8% Radar = 25% models)
        val std = TriBrainConsensusEngine.resolveModelWeights(
            techActive = true,
            genActive = true,
            histActive = true,
            radarActive = true,
            histValidated = false,
            radarValidated = false,
            isChampionEligible = false,
            forceBoostedProfile45 = false
        )
        assertEquals(TriBrainConsensusEngine.ModelWeightProfile.STANDARD_25, std.profile)
        assertEquals(0.75, std.technicalStructureWeight, 1e-9)
        assertEquals(0.17, std.historicalWeight, 1e-9)
        assertEquals(0.08, std.radarWeight, 1e-9)
        assertEquals(0.25, std.totalModelWeight, 1e-9)
        assertTrue("Historical weight must exceed Radar weight", std.historicalWeight > std.radarWeight)

        // 2. Validated Champion pair promotes to CHAMPION_45 (55% Tech+Gen / 30% Hist / 15% Radar = 45% models)
        val champ = TriBrainConsensusEngine.resolveModelWeights(
            techActive = true,
            genActive = true,
            histActive = true,
            radarActive = true,
            histValidated = true,
            radarValidated = true,
            isChampionEligible = true,
            forceBoostedProfile45 = false
        )
        assertEquals(TriBrainConsensusEngine.ModelWeightProfile.CHAMPION_45, champ.profile)
        assertEquals(0.55, champ.technicalStructureWeight, 1e-9)
        assertEquals(0.30, champ.historicalWeight, 1e-9)
        assertEquals(0.15, champ.radarWeight, 1e-9)
        assertEquals(0.45, champ.totalModelWeight, 1e-9)
        assertTrue("Historical weight must exceed Radar weight", champ.historicalWeight > champ.radarWeight)

        // 3. Explicit user/settings override enables CHAMPION_45 even when unvalidated (for explicit testing)
        val forced = TriBrainConsensusEngine.resolveModelWeights(
            techActive = true,
            genActive = true,
            histActive = true,
            radarActive = true,
            histValidated = false,
            radarValidated = false,
            isChampionEligible = false,
            forceBoostedProfile45 = true
        )
        assertEquals(TriBrainConsensusEngine.ModelWeightProfile.CHAMPION_45, forced.profile)
        assertEquals(0.55, forced.technicalStructureWeight, 1e-9)
        assertEquals(0.30, forced.historicalWeight, 1e-9)
        assertEquals(0.15, forced.radarWeight, 1e-9)

        // 4. Fail-closed: inactive Historical drops to 0% and returns 17% (or 30%) to Technical/Structure
        val histMissing = TriBrainConsensusEngine.resolveModelWeights(
            techActive = true,
            genActive = true,
            histActive = false,
            radarActive = true,
            histValidated = false,
            radarValidated = false,
            isChampionEligible = false,
            forceBoostedProfile45 = false
        )
        assertEquals(0.0, histMissing.historicalWeight, 1e-9)
        assertEquals(0.08, histMissing.radarWeight, 1e-9)
        assertEquals(0.92, histMissing.technicalStructureWeight, 1e-9)

        // 5. Fail-closed: invalid/absent Radar drops to 0% and returns 15% to Technical/Structure
        val radarMissing45 = TriBrainConsensusEngine.resolveModelWeights(
            techActive = true,
            genActive = true,
            histActive = true,
            radarActive = false,
            histValidated = true,
            radarValidated = false,
            isChampionEligible = false,
            forceBoostedProfile45 = true
        )
        assertEquals(0.30, radarMissing45.historicalWeight, 1e-9)
        assertEquals(0.0, radarMissing45.radarWeight, 1e-9)
        assertEquals(0.70, radarMissing45.technicalStructureWeight, 1e-9)

        // 6. End-to-end decide() check confirms 25% standard & 45% boosted on real consensus output
        val bars = makeBars(120, 14_400L)
        val tech = TechnicalBrainEngine.analyze(bars, includeAnalogs = false, sourceTimeframe = "4h")
        val contract = DataContract("BINANCE", "4h", 121, 120, true, 0, true, 0.97, System.currentTimeMillis())
        val emptyNews = NewsSnapshot(emptyList(), 50, "خنثی", 0.0, false, "NONE", System.currentTimeMillis())
        val genesis = Genesis64Engine.evaluate(bars, tech, contract, emptyList(), emptyNews)
        val validHist = com.stormsignal.app.domain.model.HistoricalBrainResult(
            direction = com.stormsignal.app.domain.model.SignalDirection.LONG,
            score0To10 = 6.8,
            score0To100 = 68.0,
            longProb = 0.68,
            shortProb = 0.32,
            netEdge = 0.36,
            regimeKey = "BULL|TREND|MID",
            regimeSummaryFa = "تست معتبر OOS",
            confidence = 72.0,
            topDriversFa = emptyList(),
            isProbabilityCalibrated = true,
            timeframe = "4h",
            validationStatus = "VALIDATED_PURGED_OOS",
            isParticipatingInConsensus = true
        )
        val radarCand = StormRadarEngine.evaluateCandidate(
            ticker = MarketTicker("ETHUSDT", "ETH", bars.last().close, 2.0, bars.last().high, bars.last().low, 30_000_000.0, "BINANCE"),
            closed = bars,
            btcClosed = null,
            radarModel = RadarLearningEngine.defaultModelState("4h"),
            histModel = HistoricalBrainEngine.defaultModelState("4h"),
            interval = "4h",
            source = "BINANCE",
            precomputedTech = tech,
            precomputedHist = validHist,
            realContract = contract
        )!!
        val (cons25, _) = TriBrainConsensusEngine.decide(
            symbol = "ETHUSDT",
            interval = "4h",
            contract = contract,
            tech = tech,
            genesis = genesis,
            historical = validHist,
            radarCandidate = radarCand,
            mtfAlignments = emptyList(),
            news = emptyNews
        )
        assertEquals(0.75, cons25.technicalWeight + cons25.genesisWeight, 1e-9)
        assertEquals(0.17, cons25.historicalWeight, 1e-9)
        assertTrue(cons25.weightRationaleFa.contains("STANDARD_25"))

        val (cons45, _) = TriBrainConsensusEngine.decide(
            symbol = "ETHUSDT",
            interval = "4h",
            contract = contract,
            tech = tech,
            genesis = genesis,
            historical = validHist,
            radarCandidate = radarCand,
            mtfAlignments = emptyList(),
            news = emptyNews,
            forceBoostedProfile45 = true
        )
        assertEquals(0.55, cons45.technicalWeight + cons45.genesisWeight, 1e-9)
        assertEquals(0.30, cons45.historicalWeight, 1e-9)
        assertTrue(cons45.weightRationaleFa.contains("CHAMPION_45"))
    }

    @Test
    fun historicalRepeatStats_countsDistinctRepeatsAndSurfacesOfflineModelMetadata() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val raw4h = ctx.assets.open("models/historical_model_4h.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        val hist4h = RoomModelJsonSerializer.decodeHistoricalChecked(raw4h).value
        val radar4h = RadarLearningEngine.defaultModelState("4h")

        // Build 140 bars with a repeating 10-bar price-action wave so distinct historical repeats occur
        val baseTime = 1_700_000_000L
        val wave = doubleArrayOf(0.8, 1.1, 0.6, -0.5, -0.9, -0.4, 0.5, 1.2, 1.5, 0.9)
        var price = 100.0
        val repeatingBars = List(140) { i ->
            val delta = wave[i % wave.size]
            val open = price
            val close = (open + delta).coerceAtLeast(10.0)
            val high = maxOf(open, close) + 0.6
            val low = minOf(open, close) - 0.6
            price = close
            Candle(
                timeSec = baseTime + i * 14_400L,
                open = open,
                high = high,
                low = low,
                close = close,
                volume = 1000.0 + (i % 7) * 80.0
            )
        }

        // 1. Offline 4h model has 236,748 totalSamples across 61 symbols and NO regime table -> honest note, zero fabricated regime count
        val statsNoRegime = com.stormsignal.app.domain.engine.MasterMarketForecastEngine.computeHistoricalRepeatStats(
            bars = repeatingBars,
            fallbackAtr = 1.5,
            direction = SignalDirection.LONG,
            histModel = hist4h,
            radarModel = radar4h
        )
        assertTrue("Expected >= 2 distinct repeats in repeating wave, got ${statsNoRegime.repeatCount}", statsNoRegime.repeatCount >= 2)
        assertTrue(statsNoRegime.barsScanned > 0)
        assertEquals(0, statsNoRegime.regimeSampleCount)
        assertEquals(236_748, statsNoRegime.offlineHistTotalSamples)
        assertEquals(61, statsNoRegime.offlineHistSymbolsCount)
        assertTrue(statsNoRegime.badgeTextFa.contains("${statsNoRegime.repeatCount} بار"))
        assertTrue(statsNoRegime.offlineModelNoteFa.contains("236,748"))
        assertTrue(statsNoRegime.offlineModelNoteFa.contains("جدول تفکیک حالت در JSON موجود نیست"))

        // 2. When offline model contains empirical regime stats, report exact count & hit rate
        val regimeKey = "BULL|MID|MID_CYCLE"
        val modelWithRegime = hist4h.copy(
            regimes = mapOf(
                regimeKey to com.stormsignal.app.domain.model.HistoricalRegimeStat(
                    regimeKey = regimeKey,
                    sampleCount = 42,
                    longHitRate = 0.64,
                    shortHitRate = 0.36,
                    avgForwardReturnPct = 2.4
                )
            )
        )
        val histResult = com.stormsignal.app.domain.model.HistoricalBrainResult(
            direction = SignalDirection.LONG,
            score0To10 = 6.2,
            score0To100 = 62.0,
            longProb = 0.64,
            shortProb = 0.36,
            netEdge = 0.28,
            regimeKey = regimeKey,
            regimeSummaryFa = "تست رژیم",
            confidence = 70.0,
            topDriversFa = emptyList(),
            timeframe = "4h"
        )
        val statsWithRegime = com.stormsignal.app.domain.engine.MasterMarketForecastEngine.computeHistoricalRepeatStats(
            bars = repeatingBars,
            fallbackAtr = 1.5,
            direction = SignalDirection.LONG,
            histModel = modelWithRegime,
            histResult = histResult,
            radarModel = radar4h
        )
        assertEquals(42, statsWithRegime.regimeSampleCount)
        assertEquals(64, statsWithRegime.regimeHitRatePct)
        assertTrue(statsWithRegime.offlineModelNoteFa.contains("42 بار"))
        assertTrue(statsWithRegime.offlineModelNoteFa.contains("64٪"))

        // 3. Insufficient history returns 0 cleanly
        val shortStats = com.stormsignal.app.domain.engine.MasterMarketForecastEngine.computeHistoricalRepeatStats(
            bars = repeatingBars.take(20),
            fallbackAtr = 1.5,
            direction = SignalDirection.LONG,
            histModel = hist4h,
            radarModel = radar4h
        )
        assertEquals(0, shortStats.repeatCount)
        assertEquals(0, shortStats.barsScanned)

        // 4. StormRadarEngine.evaluateCandidate populates candidate.historicalRepeat and reasonFa
        val cand = StormRadarEngine.evaluateCandidate(
            ticker = MarketTicker("TESTUSDT", "TEST", repeatingBars.last().close, 1.5, repeatingBars.last().high, repeatingBars.last().low, 20_000_000.0, "BINANCE"),
            closed = repeatingBars,
            btcClosed = null,
            radarModel = radar4h,
            histModel = hist4h,
            interval = "4h",
            source = "BINANCE"
        )!!
        assertNotNull(cand.historicalRepeat)
        assertTrue(cand.historicalRepeat!!.repeatCount >= 2)
        assertTrue(cand.reasonFa.contains("تکرار تاریخی:"))
    }
}

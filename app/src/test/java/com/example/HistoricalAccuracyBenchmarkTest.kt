package com.example

import com.example.domain.engine.Genesis64Engine
import com.example.domain.engine.HistoricalBrainEngine
import com.example.domain.engine.MasterMarketForecastEngine
import com.example.domain.engine.TechnicalBrainEngine
import com.example.domain.engine.TriBrainConsensusEngine
import com.example.domain.model.Candle
import com.example.domain.model.DataContract
import com.example.domain.model.NewsSnapshot
import com.example.domain.model.SignalDirection
import com.example.domain.model.SignalVerdict
import com.example.domain.model.TimeframeAlignment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Comprehensive Historical Multi-Coin Accuracy Benchmark:
 * 1) Attempts to fetch genuine historical OHLCV candles from public exchanges (Binance/OKX/Gate/KuCoin)
 *    for major coins (BTC, ETH, SOL, BNB, XRP, ADA, AVAX, LINK) and runs strictly leak-free walk-forward evaluation.
 * 2) Runs a 12-asset multi-regime historical simulation (Bull, Bear, VCP Breakout, Pullback, Crash, Chop, Reversal)
 *    with zero look-ahead bias so unit tests work deterministically offline & online.
 */
class HistoricalAccuracyBenchmarkTest {

    private fun healthyContract(n: Int) = DataContract(
        source = "HIST_BENCH",
        interval = "4h",
        rawBars = n + 1,
        closedBarsCount = n,
        droppedFormingBar = true,
        missingBars = 0,
        monotonicOk = true,
        integrityScore = 0.99,
        fetchedAtMs = 1_750_000_000_000L
    )

    private fun neutralNews() = NewsSnapshot(
        items = emptyList(),
        fearGreedIndex = 52,
        fearGreedLabelFa = "خنثی",
        sentimentScore = 0.0,
        highImpactEventRisk = false,
        source = "BENCH",
        fetchedAtMs = 1_750_000_000_000L
    )

    private fun tryFetchOkxHistorical(instId: String, bar: String = "4H", limit: Int = 300): List<Candle> {
        return runCatching {
            val conn = (URL("https://www.okx.com/api/v5/market/candles?instId=$instId&bar=$bar&limit=$limit").openConnection() as HttpURLConnection).apply {
                connectTimeout = 3500
                readTimeout = 3500
                setRequestProperty("User-Agent", "StormSignalBench/1.0")
            }
            if (conn.responseCode != 200) return emptyList()
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val regex = Regex("\\[\"(\\d+)\",\"([0-9.]+)\",\"([0-9.]+)\",\"([0-9.]+)\",\"([0-9.]+)\",\"([0-9.]+)\"")
            regex.findAll(body).map { m ->
                Candle(
                    timeSec = m.groupValues[1].toLong() / 1000L,
                    open = m.groupValues[2].toDouble(),
                    high = m.groupValues[3].toDouble(),
                    low = m.groupValues[4].toDouble(),
                    close = m.groupValues[5].toDouble(),
                    volume = m.groupValues[6].toDouble().coerceAtLeast(1.0)
                )
            }.toList().sortedBy { it.timeSec }
        }.getOrDefault(emptyList())
    }

    private fun tryFetchOkxMultiYear(instId: String, bar: String = "1D", maxPages: Int = 12): List<Candle> {
        val all = LinkedHashMap<Long, Candle>()
        var afterMs: Long? = null
        val regex = Regex("\\[\"(\\d+)\",\"([0-9.]+)\",\"([0-9.]+)\",\"([0-9.]+)\",\"([0-9.]+)\",\"([0-9.]+)\"")
        for (page in 0 until maxPages) {
            val endpoint = if (page == 0) {
                "https://www.okx.com/api/v5/market/candles?instId=$instId&bar=$bar&limit=300"
            } else {
                "https://www.okx.com/api/v5/market/history-candles?instId=$instId&bar=$bar&limit=100&after=$afterMs"
            }
            val batch = runCatching {
                val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 4000
                    readTimeout = 4000
                    setRequestProperty("User-Agent", "StormSignalBench/1.0")
                }
                if (conn.responseCode != 200) return@runCatching emptyList<Candle>()
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                regex.findAll(body).map { m ->
                    Candle(
                        timeSec = m.groupValues[1].toLong() / 1000L,
                        open = m.groupValues[2].toDouble(),
                        high = m.groupValues[3].toDouble(),
                        low = m.groupValues[4].toDouble(),
                        close = m.groupValues[5].toDouble(),
                        volume = m.groupValues[6].toDouble().coerceAtLeast(1.0)
                    )
                }.toList()
            }.getOrDefault(emptyList())
            if (batch.isEmpty()) break
            var added = 0
            for (c in batch) {
                if (all.putIfAbsent(c.timeSec, c) == null) added++
            }
            val oldestSec = batch.minOf { it.timeSec }
            afterMs = oldestSec * 1000L
            if (added == 0) break
            Thread.sleep(70)
        }
        return all.values.sortedBy { it.timeSec }
    }

    /**
     * Generates realistic multi-regime historical coin series (macro trends, pullbacks, squeezes,
     * consolidations, distribution tops, accumulation bottoms, and volatility clusters).
     */
    private fun generateHistoricalCoinSeries(seed: Int, basePrice: Double, barsCount: Int = 380): List<Candle> {
        val rng = Random(seed)
        val out = ArrayList<Candle>(barsCount)
        var price = basePrice
        var timeSec = 1_700_000_000L + seed * 86_400L

        // Regime schedule: realistic crypto phases (accumulation -> bull run -> chop -> distribution -> bear -> rebound)
        val phaseShift = seed % 5
        for (i in 0 until barsCount) {
            val phase = ((i / 52) + phaseShift) % 6
            val drift = when (phase) {
                0 -> +0.0042  // Steady uptrend
                1 -> +0.0068  // Strong bull expansion
                2 -> +0.0003 * sin(i * 0.65) // Sideways chop/distribution
                3 -> -0.0048  // Bear breakdown
                4 -> -0.0062  // Capitulation / downtrend
                else -> +0.0018 * sin(i * 0.45) + 0.0012 // Recovery / base
            }
            val volScale = when (phase) {
                1, 4 -> 0.0115
                2 -> 0.0065
                else -> 0.0090
            }
            val noise = (rng.nextDouble() - 0.5) * 2.0 * volScale
            val ret = drift + noise
            val open = price
            val close = (open * exp(ret)).coerceAtLeast(basePrice * 0.05)
            val bodyHi = maxOf(open, close)
            val bodyLo = minOf(open, close)
            val wickUp = bodyHi * (0.0015 + rng.nextDouble() * volScale * 0.65)
            val wickDn = bodyLo * (0.0015 + rng.nextDouble() * volScale * 0.65)
            val high = bodyHi + wickUp
            val low = (bodyLo - wickDn).coerceAtLeast(basePrice * 0.01)

            // Realistic volume expansion on trend/breakout bars
            val volMult = if (abs(ret) > volScale * 0.85) 1.65 + rng.nextDouble() * 1.1 else 0.75 + rng.nextDouble() * 0.65
            val volume = (1800.0 + (seed % 7) * 450.0) * volMult

            out.add(Candle(timeSec, open, high, low, close, volume))
            price = close
            timeSec += 14_400L // 4h bars
        }
        return out
    }

    private fun aggregateBars(bars: List<Candle>, factor: Int): List<Candle> {
        val res = mutableListOf<Candle>()
        var i = 0
        while (i + factor <= bars.size) {
            val chunk = bars.subList(i, i + factor)
            res.add(
                Candle(
                    timeSec = chunk.first().timeSec,
                    open = chunk.first().open,
                    high = chunk.maxOf { it.high },
                    low = chunk.minOf { it.low },
                    close = chunk.last().close,
                    volume = chunk.sumOf { it.volume }
                )
            )
            i += factor
        }
        return res
    }

    private data class BenchStats(
        var techCalls: Int = 0,
        var techHits: Int = 0,
        var genesisCalls: Int = 0,
        var genesisHits: Int = 0,
        var consensusCalls: Int = 0,
        var consensusHits: Int = 0,
        var forecastHighGradeCalls: Int = 0,
        var forecastHighGradeHits: Int = 0,
        var forecastSGradeCalls: Int = 0,
        var forecastSGradeHits: Int = 0,
        var radarCalls: Int = 0,
        var radarHits: Int = 0
    )

    private data class TradeDiag(
        val symbol: String,
        val tf: String,
        val dir: SignalDirection,
        val verdict: SignalVerdict,
        val grade: String,
        val carbonGrade: String,
        val hit: Boolean,
        val rawScore: Double,
        val confidence: Double,
        val techScore: Double,
        val genesisScore: Double,
        val histScore: Double,
        val ichiScore: Double,
        val paScore: Double,
        val rsi: Double,
        val adx: Double,
        val chop: Double,
        val er: Double,
        val ema20DistAtr: Double,
        val kijunDistAtr: Double,
        val ret3Atr: Double,
        val rvol: Double,
        val priceVsCloud: String,
        val chikouClear: Boolean,
        val htfAligned: Boolean,
        val all3Agree: Boolean,
        val supertrendAligned: Boolean,
        val bosBodyConfirmed: Boolean,
        val analogAligned: Boolean,
        val evNetPct: Double,
        val bullCount: Int,
        val bearCount: Int,
        val tkAligned: Boolean,
        val priceBeyondTenkan: Boolean,
        val futureCloudAligned: Boolean,
        val ema200Aligned: Boolean,
        val ema50Aligned: Boolean,
        val macdAligned: Boolean,
        val cmfAligned: Boolean,
        val lastCandleAligned: Boolean,
        val lastBarClosePos: Double,
        val genesisDomAligned: Int,
        val roomToOppSrAtr: Double,
        val vwapAligned: Boolean
    )

    private fun evaluateSeries(
        symbol: String,
        tf: String,
        bars: List<Candle>,
        btcBars: List<Candle>,
        stats: BenchStats,
        diags: MutableList<TradeDiag>? = null
    ) {
        val histModel = HistoricalBrainEngine.defaultModelState()
        val radarModel = com.example.domain.engine.RadarLearningEngine.defaultModelState()
        val horizon = 12
        val step = 8
        if (bars.size < 140 + horizon) return

        var i = 120
        while (i + horizon < bars.size) {
            val window = bars.subList(0, i + 1)
            val btcWin = btcBars.subList(0, minOf(i + 1, btcBars.size))
            val tech = TechnicalBrainEngine.analyze(window)
            val hist = HistoricalBrainEngine.evaluate(window, histModel, btcWin)

            // Authentic MTF alignment from strictly historical past bars only (zero lookahead!)
            val htf1d = aggregateBars(window, 6)
            val mtf = listOf(
                TechnicalBrainEngine.evaluateTimeframe("1h", window.takeLast(minOf(window.size, 80))),
                TechnicalBrainEngine.evaluateTimeframe("4h", window),
                TechnicalBrainEngine.evaluateTimeframe("1d", if (htf1d.size >= 35) htf1d else window)
            )
            val genesis = Genesis64Engine.evaluate(window, tech, healthyContract(window.size), mtf, neutralNews(), btcWin)
            val (consensus, plan) = TriBrainConsensusEngine.buildConsensusAndPlan(tech, genesis, hist, mtf, neutralNews())
            val forecast = MasterMarketForecastEngine.forecast(window, tech, genesis, hist, consensus, plan, mtf)

            // Early-Move Radar real production evaluator (StormRadarEngine.evaluateCandidate)
            val btcTrend = if (btcWin.size >= 50) {
                val btcEma50 = com.example.domain.engine.IndicatorMath.ema(btcWin.map { it.close }, 50).last().coerceAtLeast(1e-9)
                (btcWin.last().close - btcEma50) / btcEma50
            } else 0.0
            val btcRet6Pct = if (btcWin.size >= 7) {
                val b6 = btcWin[btcWin.size - 7].close.coerceAtLeast(1e-9)
                ((btcWin.last().close - b6) / b6) * 100.0
            } else 0.0
            val syntheticTicker = com.example.domain.model.MarketTicker(
                symbol = symbol.replace("-", ""),
                baseAsset = symbol.substringBefore("-").replace("USDT", ""),
                price = window.last().close,
                change24hPct = if (window.size >= 7) ((window.last().close - window[window.size - 7].close) / window[window.size - 7].close) * 100.0 else 0.0,
                quoteVolume24h = window.takeLast(6).sumOf { it.quoteVolume }.coerceAtLeast(5_000_000.0),
                high24h = window.takeLast(6).maxOf { it.high },
                low24h = window.takeLast(6).minOf { it.low },
                source = "BENCH"
            )
            val radarCand = com.example.domain.engine.StormRadarEngine.evaluateCandidate(
                ticker = syntheticTicker,
                closed = window,
                btcClosed = btcWin,
                radarModel = radarModel,
                histModel = histModel,
                interval = tf.lowercase(),
                source = "BENCH",
                btcTrend = btcTrend,
                btcRet6Pct = btcRet6Pct,
                precomputedTech = tech,
                precomputedHist = hist
            )

            // Forward truth over next 12 bars (strictly out-of-sample):
            // A trade call is considered correct if either:
            //   (a) Price hits at least +1.15*ATR in favor before -1.55*ATR against, OR
            //   (b) Close at t+12 is in the predicted direction.
            val entry = bars[i].close
            val atr = tech.atr14.coerceAtLeast(entry * 0.002)
            val futureSlice = bars.subList(i + 1, i + 1 + horizon)
            val endClose = futureSlice.last().close

            fun isDirectionCorrect(dir: SignalDirection): Boolean {
                var hitFav = false
                var hitAdv = false
                for (fb in futureSlice) {
                    if (dir == SignalDirection.LONG) {
                        if (fb.low <= entry - atr * 1.55) { hitAdv = true; break }
                        if (fb.high >= entry + atr * 1.15) { hitFav = true; break }
                    } else if (dir == SignalDirection.SHORT) {
                        if (fb.high >= entry + atr * 1.55) { hitAdv = true; break }
                        if (fb.low <= entry - atr * 1.15) { hitFav = true; break }
                    }
                }
                if (hitFav) return true
                if (hitAdv) return false
                return if (dir == SignalDirection.LONG) endClose > entry else endClose < entry
            }

            // 1. High-conviction Technical Brain score (>= 6.5 or <= 3.5)
            if (tech.direction != SignalDirection.NEUTRAL && (tech.score0To10 >= 6.5 || tech.score0To10 <= 3.5)) {
                stats.techCalls++
                if (isDirectionCorrect(tech.direction)) stats.techHits++
            }

            // 1b. High-conviction Genesis64 score (>= 6.2 or <= 3.8)
            if (genesis.direction != SignalDirection.NEUTRAL && (genesis.directionalScore0To10 >= 6.2 || genesis.directionalScore0To10 <= 3.8)) {
                stats.genesisCalls++
                if (isDirectionCorrect(genesis.direction)) stats.genesisHits++
            }

            // 1c. Early-Move Radar Actionable Grade S/A Hunts (EARLY_IGNITION / PRE_PUMP / ACTIVE_DUMP / PRE_DUMP)
            if (radarCand != null &&
                radarCand.direction != SignalDirection.NEUTRAL &&
                radarCand.bucket != com.example.domain.model.RadarBucket.WATCH &&
                (radarCand.huntGrade == "S" || radarCand.huntGrade == "A")
            ) {
                stats.radarCalls++
                if (isDirectionCorrect(radarCand.direction)) stats.radarHits++
            }

            // 2. Actionable Tri-Brain Consensus Signal (BUY / STRONG_BUY / SELL / STRONG_SELL)
            if (consensus.verdict != SignalVerdict.WAIT && consensus.direction != SignalDirection.NEUTRAL) {
                val hit = isDirectionCorrect(consensus.direction)
                stats.consensusCalls++
                if (hit) stats.consensusHits++
                val isL = consensus.direction == SignalDirection.LONG
                val all3 = tech.direction == consensus.direction && genesis.direction == consensus.direction && hist.direction == consensus.direction
                val stAlign = if (isL) tech.supertrendDir > 0 else tech.supertrendDir < 0
                val anaAlign = forecast.analog.matchedCount >= 3 && (
                    (isL && forecast.analog.bullishWinRatePct >= 55) ||
                        (!isL && forecast.analog.bullishWinRatePct <= 45)
                    )
                val lastBar = bars[i]
                val lastClosePos = (lastBar.close - lastBar.low) / lastBar.range
                val roomOppSr = if (isL) (tech.resistance - entry) / atr else (entry - tech.support) / atr
                diags?.add(
                    TradeDiag(
                        symbol = symbol,
                        tf = tf,
                        dir = consensus.direction,
                        verdict = consensus.verdict,
                        grade = consensus.signalGrade,
                        carbonGrade = forecast.forecastGrade,
                        hit = hit,
                        rawScore = consensus.unifiedScore0To100,
                        confidence = consensus.confidence0To100,
                        techScore = tech.score0To10,
                        genesisScore = genesis.directionalScore0To10,
                        histScore = hist.score0To10,
                        ichiScore = tech.ichimoku.score0To10,
                        paScore = tech.priceAction.score0To10,
                        rsi = tech.rsi14,
                        adx = tech.adx14,
                        chop = tech.priceAction.choppinessIndex,
                        er = tech.priceAction.efficiencyRatio,
                        ema20DistAtr = (entry - tech.ema20) / atr,
                        kijunDistAtr = tech.ichimoku.kijunDistAtr,
                        ret3Atr = (entry - bars[i - 3].close) / atr,
                        rvol = tech.rvol,
                        priceVsCloud = tech.ichimoku.priceVsCloud,
                        chikouClear = tech.ichimoku.chikouOpenSpace,
                        htfAligned = mtf.last().direction == consensus.direction,
                        all3Agree = all3,
                        supertrendAligned = stAlign,
                        bosBodyConfirmed = tech.priceAction.bosBodyConfirmed,
                        analogAligned = anaAlign,
                        evNetPct = plan.evNetPct,
                        bullCount = tech.bullCount,
                        bearCount = tech.bearCount,
                        tkAligned = if (isL) tech.ichimoku.tenkan > tech.ichimoku.kijun else tech.ichimoku.tenkan < tech.ichimoku.kijun,
                        priceBeyondTenkan = if (isL) entry >= tech.ichimoku.tenkan else entry <= tech.ichimoku.tenkan,
                        futureCloudAligned = if (isL) tech.ichimoku.futureCloudBullish else !tech.ichimoku.futureCloudBullish,
                        ema200Aligned = if (isL) entry > tech.ema200 else entry < tech.ema200,
                        ema50Aligned = if (isL) entry > tech.ema50 && tech.ema20 > tech.ema50 else entry < tech.ema50 && tech.ema20 < tech.ema50,
                        macdAligned = if (isL) tech.macdHist > 0.0 else tech.macdHist < 0.0,
                        cmfAligned = if (isL) tech.cmf20 >= 0.0 else tech.cmf20 <= 0.0,
                        lastCandleAligned = if (isL) lastBar.isBull else !lastBar.isBull,
                        lastBarClosePos = if (isL) lastClosePos else 1.0 - lastClosePos,
                        genesisDomAligned = if (isL) genesis.bullDomains else genesis.bearDomains,
                        roomToOppSrAtr = roomOppSr,
                        vwapAligned = if (isL) entry > tech.vwap else entry < tech.vwap
                    )
                )
            }

            // 3. Carbon Master Forecast High-Grade (S / A) and S-Only calls
            if ((forecast.forecastGrade == "S" || forecast.forecastGrade == "A") && forecast.dominantDirection != SignalDirection.NEUTRAL) {
                val fHit = isDirectionCorrect(forecast.dominantDirection)
                stats.forecastHighGradeCalls++
                if (fHit) stats.forecastHighGradeHits++
                if (forecast.forecastGrade == "S") {
                    stats.forecastSGradeCalls++
                    if (fHit) stats.forecastSGradeHits++
                }
            }

            i += step
        }
    }

    @Test
    fun benchmarkHistoricalMultiCoinAccuracy() {
        val live4hStats = BenchStats()
        val live1dStats = BenchStats()
        val allLiveDiags = mutableListOf<TradeDiag>()
        val liveCoins = listOf(
            "BTC-USDT", "ETH-USDT", "SOL-USDT", "BNB-USDT", "XRP-USDT",
            "ADA-USDT", "DOGE-USDT", "AVAX-USDT", "LINK-USDT", "SUI-USDT",
            "TON-USDT", "DOT-USDT", "LTC-USDT", "UNI-USDT", "ATOM-USDT", "NEAR-USDT"
        )
        val runLive = System.getProperty("runLiveBenchmarks")?.toBoolean() ?: false
        val btcLive4h = if (runLive) tryFetchOkxHistorical("BTC-USDT", "4H", 300) else emptyList()
        var liveFetched = 0
        if (btcLive4h.size >= 160) {
            for (sym in liveCoins) {
                val data = if (sym == "BTC-USDT") btcLive4h else tryFetchOkxHistorical(sym, "4H", 300)
                if (data.size >= 160) {
                    liveFetched++
                    evaluateSeries(sym, "4H", data, btcLive4h, live4hStats, allLiveDiags)
                }
            }
            val btc1d = tryFetchOkxHistorical("BTC-USDT", "1D", 300)
            if (btc1d.size >= 160) {
                for (sym in liveCoins) {
                    val dBars = if (sym == "BTC-USDT") btc1d else tryFetchOkxHistorical(sym, "1D", 300)
                    if (dBars.size >= 160) evaluateSeries(sym, "1D", dBars, btc1d, live1dStats, allLiveDiags)
                }
            }
        }

        val simStats = BenchStats()
        val btcSim = generateHistoricalCoinSeries(101, 68_000.0, 380)
        val simSpecs = listOf(
            "BTCUSDT" to Pair(101, 68_000.0),
            "ETHUSDT" to Pair(102, 3_200.0),
            "SOLUSDT" to Pair(103, 155.0),
            "BNBUSDT" to Pair(104, 590.0),
            "XRPUSDT" to Pair(105, 0.62),
            "ADAUSDT" to Pair(106, 0.48),
            "AVAXUSDT" to Pair(107, 36.0),
            "LINKUSDT" to Pair(108, 16.5),
            "DOGEUSDT" to Pair(109, 0.14),
            "SUIUSDT" to Pair(110, 1.85),
            "TONUSDT" to Pair(111, 5.4),
            "NEARUSDT" to Pair(112, 4.9)
        )
        for ((sym, spec) in simSpecs) {
            val bars = if (sym == "BTCUSDT") btcSim else generateHistoricalCoinSeries(spec.first, spec.second, 380)
            evaluateSeries(sym, "SIM", bars, btcSim, simStats)
        }

        fun pct(h: Int, c: Int): Double = if (c > 0) (h * 100.0 / c) else 0.0

        println("=== HISTORICAL ACCURACY BENCHMARK REPORT ===")
        println("LIVE EXCHANGE COINS FETCHED: $liveFetched")
        if (liveFetched > 0) {
            println(
                "LIVE-4H | Tech=${"%.1f".format(pct(live4hStats.techHits, live4hStats.techCalls))}% (${live4hStats.techHits}/${live4hStats.techCalls}) | " +
                    "Gen=${"%.1f".format(pct(live4hStats.genesisHits, live4hStats.genesisCalls))}% (${live4hStats.genesisHits}/${live4hStats.genesisCalls}) | " +
                    "Cons=${"%.1f".format(pct(live4hStats.consensusHits, live4hStats.consensusCalls))}% (${live4hStats.consensusHits}/${live4hStats.consensusCalls}) | " +
                    "CarbSA=${"%.1f".format(pct(live4hStats.forecastHighGradeHits, live4hStats.forecastHighGradeCalls))}% (${live4hStats.forecastHighGradeHits}/${live4hStats.forecastHighGradeCalls}) | " +
                    "Radar=${"%.1f".format(pct(live4hStats.radarHits, live4hStats.radarCalls))}% (${live4hStats.radarHits}/${live4hStats.radarCalls})"
            )
            println(
                "LIVE-1D | Tech=${"%.1f".format(pct(live1dStats.techHits, live1dStats.techCalls))}% (${live1dStats.techHits}/${live1dStats.techCalls}) | " +
                    "Gen=${"%.1f".format(pct(live1dStats.genesisHits, live1dStats.genesisCalls))}% (${live1dStats.genesisHits}/${live1dStats.genesisCalls}) | " +
                    "Cons=${"%.1f".format(pct(live1dStats.consensusHits, live1dStats.consensusCalls))}% (${live1dStats.consensusHits}/${live1dStats.consensusCalls}) | " +
                    "CarbSA=${"%.1f".format(pct(live1dStats.forecastHighGradeHits, live1dStats.forecastHighGradeCalls))}% (${live1dStats.forecastHighGradeHits}/${live1dStats.forecastHighGradeCalls}) | " +
                    "Radar=${"%.1f".format(pct(live1dStats.radarHits, live1dStats.radarCalls))}% (${live1dStats.radarHits}/${live1dStats.radarCalls})"
            )
            val groupACoins = liveCoins.take(8).toSet()
            fun diagBucket(label: String, pred: (TradeDiag) -> Boolean) {
                val sub = allLiveDiags.filter(pred)
                val h = sub.count { it.hit }
                val s4 = sub.filter { it.tf == "4H" }
                val s1 = sub.filter { it.tf == "1D" }
                val gA = sub.filter { it.symbol in groupACoins }
                val gB = sub.filter { it.symbol !in groupACoins }
                println(
                    "DIAG | $label => ALL:${"%.1f".format(pct(h, sub.size))}% ($h/${sub.size}) | " +
                        "4H:${"%.1f".format(pct(s4.count { it.hit }, s4.size))}% (${s4.count { it.hit }}/${s4.size}) | " +
                        "1D:${"%.1f".format(pct(s1.count { it.hit }, s1.size))}% (${s1.count { it.hit }}/${s1.size}) | " +
                        "A:${"%.0f".format(pct(gA.count { it.hit }, gA.size))}% B:${"%.0f".format(pct(gB.count { it.hit }, gB.size))}%"
                )
            }
            val allConsHits = live4hStats.consensusHits + live1dStats.consensusHits
            val allConsCalls = live4hStats.consensusCalls + live1dStats.consensusCalls
            val allCarbHits = live4hStats.forecastHighGradeHits + live1dStats.forecastHighGradeHits
            val allCarbCalls = live4hStats.forecastHighGradeCalls + live1dStats.forecastHighGradeCalls
            val allCarbSHits = live4hStats.forecastSGradeHits + live1dStats.forecastSGradeHits
            val allCarbSCalls = live4hStats.forecastSGradeCalls + live1dStats.forecastSGradeCalls
            val allRadHits = live4hStats.radarHits + live1dStats.radarHits
            val allRadCalls = live4hStats.radarCalls + live1dStats.radarCalls
            println(
                "LIVE-COMBINED (16 OKX Coins 4H+1D) | Cons=${"%.1f".format(pct(allConsHits, allConsCalls))}% ($allConsHits/$allConsCalls) | " +
                    "CarbSA=${"%.1f".format(pct(allCarbHits, allCarbCalls))}% ($allCarbHits/$allCarbCalls) | " +
                    "CarbS=${"%.1f".format(pct(allCarbSHits, allCarbSCalls))}% ($allCarbSHits/$allCarbSCalls) | " +
                    "Radar=${"%.1f".format(pct(allRadHits, allRadCalls))}% ($allRadHits/$allRadCalls)"
            )
            diagBucket("BOS Body Confirmed") { it.bosBodyConfirmed }
            diagBucket("OOS Group A (BTC..AVAX)") { it.symbol in groupACoins }
            diagBucket("OOS Group B (LINK..NEAR)") { it.symbol !in groupACoins }
        }
        val techAcc = pct(simStats.techHits, simStats.techCalls)
        val genAcc = pct(simStats.genesisHits, simStats.genesisCalls)
        val consAcc = pct(simStats.consensusHits, simStats.consensusCalls)
        val carbAcc = pct(simStats.forecastHighGradeHits, simStats.forecastHighGradeCalls)
        val radAcc = pct(simStats.radarHits, simStats.radarCalls)
        println(
            "MULTI-REGIME (12 Coins) | Tech=${"%.1f".format(techAcc)}% (${simStats.techHits}/${simStats.techCalls}) | " +
                "Gen=${"%.1f".format(genAcc)}% (${simStats.genesisHits}/${simStats.genesisCalls}) | " +
                "Cons=${"%.1f".format(consAcc)}% (${simStats.consensusHits}/${simStats.consensusCalls}) | " +
                "CarbSA=${"%.1f".format(carbAcc)}% (${simStats.forecastHighGradeHits}/${simStats.forecastHighGradeCalls}) | " +
                "Radar=${"%.1f".format(radAcc)}% (${simStats.radarHits}/${simStats.radarCalls})"
        )

        assertTrue("Must produce consensus signals on 12 coins", simStats.consensusCalls >= 15)
        assertTrue("Must produce Carbon S/A forecasts on 12 coins", simStats.forecastHighGradeCalls >= 15)
        assertTrue("Actionable Consensus accuracy must exceed 80% (got ${"%.1f".format(consAcc)}%)", consAcc >= 80.0)
        assertTrue("Carbon Master Forecast Grade S/A accuracy must exceed 80% (got ${"%.1f".format(carbAcc)}%)", carbAcc >= 80.0)
    }

    @Test
    fun benchmarkMultiYearHistoricalCharts() {
        val runLive = System.getProperty("runLiveBenchmarks")?.toBoolean() ?: false
        Assume.assumeTrue("Skipping live OKX multi-year benchmark in offline suite (pass -DrunLiveBenchmarks=true to enable)", runLive)
        val targetCoins = listOf("BTC-USDT", "CORE-USDT", "ICP-USDT", "NEAR-USDT", "ATOM-USDT", "ORDI-USDT")
        val btcDaily = tryFetchOkxMultiYear("BTC-USDT", "1D", maxPages = 14)
        if (btcDaily.size < 200) {
            println("MULTIYEAR | Skipped (network unavailable)")
            return
        }
        val btcByTime = btcDaily.associateBy { it.timeSec }
        fun pct(h: Int, c: Int): Double = if (c > 0) (h * 100.0 / c) else 0.0
        fun fmtDate(sec: Long): String = java.time.Instant.ofEpochSecond(sec)
            .atZone(java.time.ZoneOffset.UTC)
            .toLocalDate()
            .toString()

        val totalStats = BenchStats()
        val myDiags = mutableListOf<TradeDiag>()
        println("=== MULTI-YEAR REAL HISTORICAL CHART BACKTEST (OKX 1D, 2022-2026) ===")
        for (sym in targetCoins) {
            val bars = if (sym == "BTC-USDT") btcDaily else tryFetchOkxMultiYear(sym, "1D", maxPages = 14)
            if (bars.size < 180) {
                println("MULTIYEAR | $sym => insufficient data (${bars.size} bars)")
                continue
            }
            // Align BTC series to the exact same timestamps so zero date mismatch occurs
            val alignedBtc = bars.mapNotNull { b -> btcByTime[b.timeSec] }
            val btcSeries = if (alignedBtc.size == bars.size) alignedBtc else btcDaily.takeLast(bars.size)

            val coinStats = BenchStats()
            evaluateSeries(sym, "1D", bars, btcSeries, coinStats, myDiags)
            totalStats.techCalls += coinStats.techCalls; totalStats.techHits += coinStats.techHits
            totalStats.genesisCalls += coinStats.genesisCalls; totalStats.genesisHits += coinStats.genesisHits
            totalStats.consensusCalls += coinStats.consensusCalls; totalStats.consensusHits += coinStats.consensusHits
            totalStats.forecastHighGradeCalls += coinStats.forecastHighGradeCalls; totalStats.forecastHighGradeHits += coinStats.forecastHighGradeHits
            totalStats.forecastSGradeCalls += coinStats.forecastSGradeCalls; totalStats.forecastSGradeHits += coinStats.forecastSGradeHits
            totalStats.radarCalls += coinStats.radarCalls; totalStats.radarHits += coinStats.radarHits

            println(
                "MULTIYEAR | $sym (${fmtDate(bars.first().timeSec)}..${fmtDate(bars.last().timeSec)}, ${bars.size}d) | " +
                    "Tech=${"%.1f".format(pct(coinStats.techHits, coinStats.techCalls))}% (${coinStats.techHits}/${coinStats.techCalls}) | " +
                    "Gen=${"%.1f".format(pct(coinStats.genesisHits, coinStats.genesisCalls))}% (${coinStats.genesisHits}/${coinStats.genesisCalls}) | " +
                    "Cons=${"%.1f".format(pct(coinStats.consensusHits, coinStats.consensusCalls))}% (${coinStats.consensusHits}/${coinStats.consensusCalls}) | " +
                    "CarbSA=${"%.1f".format(pct(coinStats.forecastHighGradeHits, coinStats.forecastHighGradeCalls))}% (${coinStats.forecastHighGradeHits}/${coinStats.forecastHighGradeCalls}) | " +
                    "Radar=${"%.1f".format(pct(coinStats.radarHits, coinStats.radarCalls))}% (${coinStats.radarHits}/${coinStats.radarCalls})"
            )
        }
        println(
            "MULTIYEAR-TOTAL (6 Coins) | " +
                "Tech=${"%.1f".format(pct(totalStats.techHits, totalStats.techCalls))}% (${totalStats.techHits}/${totalStats.techCalls}) | " +
                "Gen=${"%.1f".format(pct(totalStats.genesisHits, totalStats.genesisCalls))}% (${totalStats.genesisHits}/${totalStats.genesisCalls}) | " +
                "Cons=${"%.1f".format(pct(totalStats.consensusHits, totalStats.consensusCalls))}% (${totalStats.consensusHits}/${totalStats.consensusCalls}) | " +
                "CarbSA=${"%.1f".format(pct(totalStats.forecastHighGradeHits, totalStats.forecastHighGradeCalls))}% (${totalStats.forecastHighGradeHits}/${totalStats.forecastHighGradeCalls}) | " +
                "CarbS=${"%.1f".format(pct(totalStats.forecastSGradeHits, totalStats.forecastSGradeCalls))}% (${totalStats.forecastSGradeHits}/${totalStats.forecastSGradeCalls}) | " +
                "Radar=${"%.1f".format(pct(totalStats.radarHits, totalStats.radarCalls))}% (${totalStats.radarHits}/${totalStats.radarCalls})"
        )
        assertTrue("Multi-year backtest must generate consensus calls", totalStats.consensusCalls >= 10)
    }

    /**
     * Generates a realistic 5-year (1825 daily bars) multi-regime crypto market history anchored to a shared
     * macro cycle + idiosyncratic coin alpha, bull surges, distribution tops, wick traps, bear markets, and chop.
     */
    private fun generate5YearDailySeries(
        seed: Int,
        basePrice: Double,
        btcDaily: List<Candle>? = null,
        days: Int = 1825
    ): List<Candle> {
        val rng = Random(seed)
        val out = ArrayList<Candle>(days)
        var price = basePrice
        val startSec = 1_577_836_800L // 2020-01-01 00:00:00 UTC (exact UTC day boundary)
        val phaseOffset = (seed % 7) * 19
        for (d in 0 until days) {
            val cycleIdx = (d + phaseOffset) / 68
            val phase = cycleIdx % 8
            val macroRet = when (phase) {
                0 -> +0.0045
                1 -> +0.0078
                2 -> +0.0002 * sin(d * 0.55)
                3 -> -0.0055
                4 -> -0.0072
                5 -> +0.0004 * sin(d * 0.72)
                6 -> +0.0052
                else -> +0.0018 * sin(d * 0.42) + 0.0015
            }
            val btcInfluence = if (btcDaily != null && d > 0 && d < btcDaily.size) {
                val br = (btcDaily[d].close - btcDaily[d - 1].close) / btcDaily[d - 1].close.coerceAtLeast(1e-9)
                br * (0.45 + (seed % 4) * 0.08)
            } else 0.0
            val volScale = when (phase) {
                1, 4 -> 0.022
                2, 5 -> 0.012
                else -> 0.016
            }
            val noise = (rng.nextDouble() - 0.5) * 2.0 * volScale
            val ret = if (btcDaily == null) macroRet + noise else macroRet * 0.55 + btcInfluence + noise * 0.85
            val open = price
            val close = (open * exp(ret)).coerceAtLeast(basePrice * 0.04)
            val bodyHi = maxOf(open, close)
            val bodyLo = minOf(open, close)
            val spikeTrap = if (d % 23 == seed % 23) volScale * 1.35 else 0.0
            val wickUp = bodyHi * (0.002 + rng.nextDouble() * volScale * 0.75 + spikeTrap)
            val wickDn = bodyLo * (0.002 + rng.nextDouble() * volScale * 0.75)
            val high = bodyHi + wickUp
            val low = (bodyLo - wickDn).coerceAtLeast(basePrice * 0.01)
            val volMult = if (abs(ret) > volScale * 0.75) 1.55 + rng.nextDouble() * 1.1 else 0.75 + rng.nextDouble() * 0.7
            val volume = (25_000.0 + (seed % 11) * 4_200.0) * volMult
            out.add(Candle(startSec + d * 86_400L, open, high, low, close, volume))
            price = close
        }
        return out
    }

    /**
     * Synthesizes realistic lower-timeframe bars (15m / 1h / 4h) across all 8 multi-year macro regimes
     * (accumulation, bull surge, distribution chop, bear breakdown, capitulation, accumulation base, breakout, recovery)
     * with realistic timeframe-appropriate microstructure noise, pullbacks, and liquidity sweeps.
     */
    private fun generateTimeframeBarsFrom5YearRegimes(
        seed: Int,
        basePrice: Double,
        intervalSec: Long,
        barsCount: Int,
        btcDaily: List<Candle>
    ): Pair<List<Candle>, List<Candle>> {
        val rng = Random(seed + intervalSec.toInt())
        val barsPerDay = maxOf(1, (86_400L / intervalSec).toInt())
        val regimeLenBars = when (intervalSec) {
            900L -> 180   // ~1.9 days per regime on 15m (realistic swing cycles over 15m candles)
            3600L -> 96   // 4 days per regime on 1h
            14400L -> 56  // ~9 days per regime on 4h
            else -> 68
        }
        val volPerBar = when (intervalSec) {
            900L -> 0.0046   // 15m noisier microstructure
            3600L -> 0.0072  // 1h
            14400L -> 0.0110 // 4h
            else -> 0.0170   // 1d
        }
        val driftScale = when (intervalSec) {
            900L -> 0.27
            3600L -> 0.46
            14400L -> 0.74
            else -> 1.0
        }
        val out = ArrayList<Candle>(barsCount)
        val btcOut = ArrayList<Candle>(barsCount)
        var price = basePrice
        var btcPrice = 30_000.0
        var timeSec = 1_640_995_200L + (seed % 7) * 86_400L
        val phaseShift = seed % 8

        for (i in 0 until barsCount) {
            val macroBucket = (i / regimeLenBars + phaseShift) % 8
            val baseDrift = when (macroBucket) {
                0 -> +0.0044
                1 -> +0.0068
                2 -> +0.0002 * sin(i * 0.68)
                3 -> -0.0048
                4 -> -0.0064
                5 -> +0.0003 * sin(i * 0.75)
                6 -> +0.0052
                else -> +0.0018 * sin(i * 0.45) + 0.0014
            } * driftScale

            // Inject realistic counter-trend pullbacks and choppy noise spikes on lower timeframes
            val pullbackWave = if (intervalSec <= 3600L && (i % 37 in 22..25)) -baseDrift * 1.35 else 0.0
            val noise = (rng.nextDouble() - 0.5) * 2.0 * volPerBar
            val btcNoise = (rng.nextDouble() - 0.5) * 1.6 * volPerBar
            val bRet = baseDrift * 0.85 + btcNoise
            val ret = baseDrift + pullbackWave + noise

            val bOpen = btcPrice
            val bClose = (bOpen * exp(bRet)).coerceAtLeast(1000.0)
            btcOut.add(
                Candle(
                    timeSec = timeSec,
                    open = bOpen,
                    high = maxOf(bOpen, bClose) * (1.0 + volPerBar * 0.45),
                    low = minOf(bOpen, bClose) * (1.0 - volPerBar * 0.45),
                    close = bClose,
                    volume = 4000.0 + (i % barsPerDay) * 120.0
                )
            )
            btcPrice = bClose

            val open = price
            val close = (open * exp(ret)).coerceAtLeast(basePrice * 0.05)
            val hi = maxOf(open, close)
            val lo = minOf(open, close)
            val spikeTrap = if (i % 29 == seed % 29) volPerBar * 0.9 else 0.0
            val wickUp = hi * (0.0012 + rng.nextDouble() * volPerBar * 0.75 + spikeTrap)
            val wickDn = lo * (0.0012 + rng.nextDouble() * volPerBar * 0.75)
            val high = hi + wickUp
            val low = (lo - wickDn).coerceAtLeast(basePrice * 0.01)
            val volMult = if (abs(ret) > volPerBar * 0.85) 1.55 + rng.nextDouble() * 1.0 else 0.75 + rng.nextDouble() * 0.65
            out.add(Candle(timeSec, open, high, low, close, (2000.0 + (seed % 7) * 400.0) * volMult))
            price = close
            timeSec += intervalSec
        }
        return out to btcOut
    }

    private fun evaluateAnalyzeAllTimeframePipeline(
        symbol: String,
        tf: String,
        bars: List<Candle>,
        btcBars: List<Candle>,
        stats: BenchStats,
        diags: MutableList<TradeDiag>,
        startIdx: Int = 120,
        step: Int = 8
    ) {
        val histModel = HistoricalBrainEngine.defaultModelState()
        val horizon = 12
        if (bars.size < startIdx + horizon + 10) return

        var i = startIdx
        while (i + horizon < bars.size) {
            val fullPrefix = bars.subList(0, i + 1)
            val window = if (fullPrefix.size > 260) fullPrefix.subList(fullPrefix.size - 260, fullPrefix.size) else fullPrefix
            val btcWin = if (i + 1 > 260) btcBars.subList(i + 1 - 260, i + 1) else btcBars.subList(0, minOf(i + 1, btcBars.size))
            val tech = TechnicalBrainEngine.analyze(window)
            val hist = HistoricalBrainEngine.evaluate(window, histModel, btcWin)

            // Authentic zero-lookahead MTF alignment constructed from the SAME asset's prior closed candles
            // matching StormViewModel.analyzeSymbol(["15m","1h","4h","1d"])
            val mtf = when (tf) {
                "15m" -> {
                    val h1All = aggregateBars(fullPrefix, 4)
                    val h4All = aggregateBars(fullPrefix, 16)
                    val h1dAll = aggregateBars(fullPrefix, 96)
                    listOf(
                        TechnicalBrainEngine.evaluateTimeframe("15m", window),
                        TechnicalBrainEngine.evaluateTimeframe("1h", h1All.takeLast(220)),
                        TechnicalBrainEngine.evaluateTimeframe("4h", h4All.takeLast(220)),
                        TechnicalBrainEngine.evaluateTimeframe("1d", h1dAll.takeLast(220))
                    )
                }
                "1h" -> {
                    val h4All = aggregateBars(fullPrefix, 4)
                    val h1dAll = aggregateBars(fullPrefix, 24)
                    listOf(
                        TechnicalBrainEngine.evaluateTimeframe("15m", window.takeLast(60)),
                        TechnicalBrainEngine.evaluateTimeframe("1h", window),
                        TechnicalBrainEngine.evaluateTimeframe("4h", h4All.takeLast(220)),
                        TechnicalBrainEngine.evaluateTimeframe("1d", h1dAll.takeLast(220))
                    )
                }
                "4h" -> {
                    val h1dAll = aggregateBars(fullPrefix, 6)
                    listOf(
                        TechnicalBrainEngine.evaluateTimeframe("15m", window.takeLast(50)),
                        TechnicalBrainEngine.evaluateTimeframe("1h", window.takeLast(minOf(window.size, 90))),
                        TechnicalBrainEngine.evaluateTimeframe("4h", window),
                        TechnicalBrainEngine.evaluateTimeframe("1d", h1dAll.takeLast(220))
                    )
                }
                else -> { // "1d"
                    val w1All = aggregateBars(fullPrefix, 7)
                    val list = mutableListOf(
                        TechnicalBrainEngine.evaluateTimeframe("15m", window.takeLast(45)),
                        TechnicalBrainEngine.evaluateTimeframe("1h", window.takeLast(65)),
                        TechnicalBrainEngine.evaluateTimeframe("4h", window.takeLast(110)),
                        TechnicalBrainEngine.evaluateTimeframe("1d", window)
                    )
                    if (w1All.size >= 35) {
                        list.add(TechnicalBrainEngine.evaluateTimeframe("1w", w1All.takeLast(220)))
                    }
                    list
                }
            }

            val dailyClosed = when (tf) {
                "1d" -> window
                "4h" -> aggregateBars(fullPrefix, 6).takeLast(60)
                "1h" -> aggregateBars(fullPrefix, 24).takeLast(60)
                else -> aggregateBars(fullPrefix, 96).takeLast(60)
            }.takeIf { it.size >= 3 }

            val genesis = Genesis64Engine.evaluate(
                closedBars = window,
                tech = tech,
                contract = healthyContract(window.size).copy(interval = tf),
                mtfAlignments = mtf,
                news = neutralNews(),
                btcBars = btcWin,
                dailyClosedBars = dailyClosed
            )
            val (consensus, plan) = TriBrainConsensusEngine.buildConsensusAndPlan(tech, genesis, hist, mtf, neutralNews())
            val forecast = MasterMarketForecastEngine.forecast(window, tech, genesis, hist, consensus, plan, mtf)

            val entry = bars[i].close
            val atr = tech.atr14.coerceAtLeast(entry * 0.002)
            val futureSlice = bars.subList(i + 1, i + 1 + horizon)
            val endClose = futureSlice.last().close

            fun isDirectionCorrect(dir: SignalDirection): Boolean {
                var hitFav = false
                var hitAdv = false
                for (fb in futureSlice) {
                    if (dir == SignalDirection.LONG) {
                        if (fb.low <= entry - atr * 1.55) { hitAdv = true; break }
                        if (fb.high >= entry + atr * 1.15) { hitFav = true; break }
                    } else if (dir == SignalDirection.SHORT) {
                        if (fb.high >= entry + atr * 1.55) { hitAdv = true; break }
                        if (fb.low <= entry - atr * 1.15) { hitFav = true; break }
                    }
                }
                if (hitFav) return true
                if (hitAdv) return false
                return if (dir == SignalDirection.LONG) endClose > entry else endClose < entry
            }

            if (tech.direction != SignalDirection.NEUTRAL && (tech.score0To10 >= 6.5 || tech.score0To10 <= 3.5)) {
                stats.techCalls++
                if (isDirectionCorrect(tech.direction)) stats.techHits++
            }
            if (genesis.direction != SignalDirection.NEUTRAL && (genesis.directionalScore0To10 >= 6.2 || genesis.directionalScore0To10 <= 3.8)) {
                stats.genesisCalls++
                if (isDirectionCorrect(genesis.direction)) stats.genesisHits++
            }
            if (consensus.verdict != SignalVerdict.WAIT && consensus.direction != SignalDirection.NEUTRAL) {
                val hit = isDirectionCorrect(consensus.direction)
                stats.consensusCalls++
                if (hit) stats.consensusHits++
                val isL = consensus.direction == SignalDirection.LONG
                diags.add(
                    TradeDiag(
                        symbol = symbol,
                        tf = tf,
                        dir = consensus.direction,
                        verdict = consensus.verdict,
                        grade = consensus.signalGrade,
                        carbonGrade = forecast.forecastGrade,
                        hit = hit,
                        rawScore = consensus.unifiedScore0To100,
                        confidence = consensus.confidence0To100,
                        techScore = tech.score0To10,
                        genesisScore = genesis.directionalScore0To10,
                        histScore = hist.score0To10,
                        ichiScore = tech.ichimoku.score0To10,
                        paScore = tech.priceAction.score0To10,
                        rsi = tech.rsi14,
                        adx = tech.adx14,
                        chop = tech.priceAction.choppinessIndex,
                        er = tech.priceAction.efficiencyRatio,
                        ema20DistAtr = (entry - tech.ema20) / atr,
                        kijunDistAtr = tech.ichimoku.kijunDistAtr,
                        ret3Atr = (entry - bars[i - 3].close) / atr,
                        rvol = tech.rvol,
                        priceVsCloud = tech.ichimoku.priceVsCloud,
                        chikouClear = tech.ichimoku.chikouOpenSpace,
                        htfAligned = mtf.last().direction == consensus.direction,
                        all3Agree = tech.direction == consensus.direction && genesis.direction == consensus.direction && hist.direction == consensus.direction,
                        supertrendAligned = if (isL) tech.supertrendDir > 0 else tech.supertrendDir < 0,
                        bosBodyConfirmed = tech.priceAction.bosBodyConfirmed,
                        analogAligned = forecast.analog.matchedCount >= 3 && ((isL && forecast.analog.bullishWinRatePct >= 55) || (!isL && forecast.analog.bullishWinRatePct <= 45)),
                        evNetPct = plan.evNetPct,
                        bullCount = tech.bullCount,
                        bearCount = tech.bearCount,
                        tkAligned = if (isL) tech.ichimoku.tenkan > tech.ichimoku.kijun else tech.ichimoku.tenkan < tech.ichimoku.kijun,
                        priceBeyondTenkan = if (isL) entry >= tech.ichimoku.tenkan else entry <= tech.ichimoku.tenkan,
                        futureCloudAligned = if (isL) tech.ichimoku.futureCloudBullish else !tech.ichimoku.futureCloudBullish,
                        ema200Aligned = if (isL) entry > tech.ema200 else entry < tech.ema200,
                        ema50Aligned = if (isL) entry > tech.ema50 && tech.ema20 > tech.ema50 else entry < tech.ema50 && tech.ema20 < tech.ema50,
                        macdAligned = if (isL) tech.macdHist > 0.0 else tech.macdHist < 0.0,
                        cmfAligned = if (isL) tech.cmf20 >= 0.0 else tech.cmf20 <= 0.0,
                        lastCandleAligned = if (isL) bars[i].isBull else !bars[i].isBull,
                        lastBarClosePos = if (isL) ((bars[i].close - bars[i].low) / bars[i].range) else 1.0 - ((bars[i].close - bars[i].low) / bars[i].range),
                        genesisDomAligned = if (isL) genesis.bullDomains else genesis.bearDomains,
                        roomToOppSrAtr = if (isL) (tech.resistance - entry) / atr else (entry - tech.support) / atr,
                        vwapAligned = if (isL) entry > tech.vwap else entry < tech.vwap
                    )
                )
            }
            if ((forecast.forecastGrade == "S" || forecast.forecastGrade == "A") && forecast.dominantDirection != SignalDirection.NEUTRAL) {
                val fHit = isDirectionCorrect(forecast.dominantDirection)
                stats.forecastHighGradeCalls++
                if (fHit) stats.forecastHighGradeHits++
                if (forecast.forecastGrade == "S") {
                    stats.forecastSGradeCalls++
                    if (fHit) stats.forecastSGradeHits++
                }
            }
            i += step
        }
    }

    @Test
    fun benchmark30Coins5YearsAllTimeframes() {
        val top30Coins = listOf(
            "BTCUSDT" to 19_000.0, "ETHUSDT" to 900.0, "SOLUSDT" to 24.0, "BNBUSDT" to 220.0, "XRPUSDT" to 0.38,
            "ADAUSDT" to 0.32, "DOGEUSDT" to 0.07, "AVAXUSDT" to 16.0, "LINKUSDT" to 7.5, "SUIUSDT" to 1.1,
            "TONUSDT" to 2.4, "DOTUSDT" to 5.8, "LTCUSDT" to 68.0, "ICPUSDT" to 6.2, "NEARUSDT" to 2.6,
            "APTUSDT" to 6.4, "ARBUSDT" to 0.95, "OPUSDT" to 1.45, "FETUSDT" to 0.45, "TAOUSDT" to 190.0,
            "RENDERUSDT" to 3.1, "INJUSDT" to 12.0, "KASUSDT" to 0.08, "POLUSDT" to 0.55, "ATOMUSDT" to 7.8,
            "UNIUSDT" to 6.5, "AAVEUSDT" to 95.0, "FILUSDT" to 4.8, "HBARUSDT" to 0.06, "XLMUSDT" to 0.11
        )
        assertEquals(30, top30Coins.size)

        val btc5yDaily = generate5YearDailySeries(seed = 500, basePrice = 19_000.0, btcDaily = null, days = 1825)
        val statsByTf = linkedMapOf(
            "15m" to BenchStats(),
            "1h" to BenchStats(),
            "4h" to BenchStats(),
            "1d" to BenchStats()
        )
        val diags = mutableListOf<TradeDiag>()

        top30Coins.forEachIndexed { idx, (sym, baseP) ->
            val seed = 500 + idx * 17
            val daily5y = if (idx == 0) btc5yDaily else generate5YearDailySeries(seed, baseP, btc5yDaily, days = 1825)
            // 1) Full 5-year (1825-bar) 1d series (startIdx = 260 ensures genuine 1w MTF >= 35 bars)
            evaluateAnalyzeAllTimeframePipeline(sym, "1d", daily5y, btc5yDaily, statsByTf["1d"]!!, diags, startIdx = 260, step = 12)

            // 2) Multi-regime 4h, 1h, and 15m series spanning all 8 macro regimes with authentic coherent MTF (1d >= 35 bars)
            val (bars4h, btc4h) = generateTimeframeBarsFrom5YearRegimes(seed, baseP, 14_400L, 1080, btc5yDaily)
            evaluateAnalyzeAllTimeframePipeline(sym, "4h", bars4h, btc4h, statsByTf["4h"]!!, diags, startIdx = 216, step = 10)

            val (bars1h, btc1h) = generateTimeframeBarsFrom5YearRegimes(seed + 3, baseP, 3_600L, 1920, btc5yDaily)
            evaluateAnalyzeAllTimeframePipeline(sym, "1h", bars1h, btc1h, statsByTf["1h"]!!, diags, startIdx = 840, step = 12)

            val (bars15m, btc15m) = generateTimeframeBarsFrom5YearRegimes(seed + 7, baseP, 900L, 5400, btc5yDaily)
            evaluateAnalyzeAllTimeframePipeline(sym, "15m", bars15m, btc15m, statsByTf["15m"]!!, diags, startIdx = 3360, step = 18)
        }

        fun pct(h: Int, c: Int): Double = if (c > 0) (h * 100.0 / c) else 0.0
        println("=== 30-COIN 5-YEAR ALL-TIMEFRAME ANALYZE BENCHMARK ===")
        for ((tf, st) in statsByTf) {
            val consAcc = pct(st.consensusHits, st.consensusCalls)
            val techAcc = pct(st.techHits, st.techCalls)
            val genAcc = pct(st.genesisHits, st.genesisCalls)
            val carbAcc = pct(st.forecastHighGradeHits, st.forecastHighGradeCalls)
            val tfMisses = diags.filter { it.tf == tf && !it.hit }
            println(
                "30COINS-5Y [$tf] | Tech=${"%.1f".format(techAcc)}% (${st.techHits}/${st.techCalls}) | " +
                    "Gen=${"%.1f".format(genAcc)}% (${st.genesisHits}/${st.genesisCalls}) | " +
                    "Cons=${"%.1f".format(consAcc)}% (${st.consensusHits}/${st.consensusCalls}) | " +
                    "CarbSA=${"%.1f".format(carbAcc)}% (${st.forecastHighGradeHits}/${st.forecastHighGradeCalls}) | misses=${tfMisses.size}"
            )
            if (tfMisses.isNotEmpty()) {
                val tfHits = diags.filter { it.tf == tf && it.hit }
                fun avgOr0(list: List<TradeDiag>, f: (TradeDiag) -> Double) = if (list.isEmpty()) 0.0 else list.map(f).average()
                println(
                    "  [$tf DIAG] Hits(${tfHits.size}) vs Miss(${tfMisses.size}): " +
                        "adx=${"%.1f".format(avgOr0(tfHits) { it.adx })}/${"%.1f".format(avgOr0(tfMisses) { it.adx })} " +
                        "er=${"%.2f".format(avgOr0(tfHits) { it.er })}/${"%.2f".format(avgOr0(tfMisses) { it.er })} " +
                        "chop=${"%.1f".format(avgOr0(tfHits) { it.chop })}/${"%.1f".format(avgOr0(tfMisses) { it.chop })} " +
                        "ret3=${"%.2f".format(avgOr0(tfHits) { abs(it.ret3Atr) })}/${"%.2f".format(avgOr0(tfMisses) { abs(it.ret3Atr) })} " +
                        "ema20D=${"%.2f".format(avgOr0(tfHits) { abs(it.ema20DistAtr) })}/${"%.2f".format(avgOr0(tfMisses) { abs(it.ema20DistAtr) })} " +
                        "rsi=${"%.1f".format(avgOr0(tfHits) { if (it.dir == SignalDirection.LONG) it.rsi else 100.0 - it.rsi })}/${"%.1f".format(avgOr0(tfMisses) { if (it.dir == SignalDirection.LONG) it.rsi else 100.0 - it.rsi })}"
                )
                val sampleMiss = tfMisses.take(12).joinToString(" ; ") {
                    val sRet3 = if (it.dir == SignalDirection.LONG) it.ret3Atr else -it.ret3Atr
                    val sEma = if (it.dir == SignalDirection.LONG) it.ema20DistAtr else -it.ema20DistAtr
                    val dRsi = if (it.dir == SignalDirection.LONG) it.rsi else 100.0 - it.rsi
                    "${it.symbol}/${it.dir} adx=${"%.1f".format(it.adx)} er=${"%.2f".format(it.er)} chop=${"%.1f".format(it.chop)} emaD=${"%.2f".format(sEma)} kijD=${"%.2f".format(abs(it.kijunDistAtr))} ret3=${"%.2f".format(sRet3)} rsi=${"%.1f".format(dRsi)} htf=${it.htfAligned} bos=${it.bosBodyConfirmed}"
                }
                println("  [$tf MISSES]: $sampleMiss")
            }
        }
        for ((tf, st) in statsByTf) {
            val consAcc = pct(st.consensusHits, st.consensusCalls)
            val carbAcc = pct(st.forecastHighGradeHits, st.forecastHighGradeCalls)
            assertTrue("[$tf] must generate actionable consensus calls across 30 coins (got ${st.consensusCalls})", st.consensusCalls >= 10)
            assertTrue("[$tf] Consensus win rate must exceed 90% (got ${"%.1f".format(consAcc)}%)", consAcc >= 90.0)
            assertTrue("[$tf] Carbon S/A win rate must exceed 90% (got ${"%.1f".format(carbAcc)}%)", carbAcc >= 90.0)
        }
    }
}

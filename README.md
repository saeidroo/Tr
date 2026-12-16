# Storm Signal Android

**Storm Signal** is a pure-analysis cryptocurrency market intelligence Android application built with Kotlin, Jetpack Compose (Material 3), Room, OkHttp, and Firebase AI Logic.

> **Pure Analysis Scope:** Storm Signal provides multi-brain analytical research, risk/plan modeling, and educational feedback only. **AutoPilot, automated order placement, and exchange API key trading execution are intentionally excluded.**

## Architecture Overview

1. **Multi-Exchange Market Data Infrastructure (`com.example.data.network.MarketDataRepository`)**
   - Concurrent market ticker aggregation across **6 public exchanges** (`BINANCE`, `OKX`, `KUCOIN`, `GATE`, `MEXC`, `KRAKEN`) plus CoinGecko catalog discovery.
   - Symbol normalization (`BTC`, `BTC-USDT`, `BTC/USD`, `XAGUSD`, `PAXGUSDT`), exchange rate-limit (`HTTP 429` + `Retry-After`) retry with exponential backoff, and concurrency limits.
   - Strict **closed-candle separation** (`buildAuditedBatch`): any open/forming bar (`timeSec + intervalSec > nowSec`) is excluded from `closedBars` regardless of dataset size (`<= 30` or `> 30` bars), while `DataContract` tracks stale timestamps, cross-exchange spread discrepancies, UTC daily boundaries, missing candle gaps, and finite OHLCV checks.

2. **Technical Brain (`com.example.domain.engine.TechnicalBrainEngine` & `IndicatorMath`)**
   - **16 independent analytical engines** grouped into 5 pillars (`Trend`, `Structure`, `SMC`, `Momentum`, `Volume`), integrating Wilder ADX/DMI, ATR, EMA/SMA, RSI, MACD, Supertrend, VWAP, OBV, CMF, MFI, RVOL, Bollinger Bands, Keltner Channels, Volume Profile (POC/VAH/VAL), Ichimoku Kinko Hyo, and Pure Price Action / BOS / CHoCH / Order Blocks / FVG / Liquidity Sweeps.
   - Rejects or marks insufficient datasets cleanly (`< 30` closed candles).

3. **Storm Genesis 64 (`com.example.domain.engine.Genesis64Engine` & `GenesisLessonRegistry`)**
   - Formal machine-auditable registry (`ALL_SPECS`) covering **all 64 lessons across 8 domains**.
   - Strict separation of `DIRECTIONAL`, `QUALITY`, `RISK`, and `CONTEXTUAL` roles so quality/risk gates never inflate directional scores.
   - Includes **Previous-Day Completed Daily Candle Intelligence** (`PreviousDayCandleAnalyzer` / Lesson 60) operating strictly on completed UTC daily candles with zero look-ahead.

4. **Historical Brain (`com.example.domain.engine.HistoricalBrainEngine`)**
   - Strictly chronological 3-way walk-forward training (**60% Train / 20% Validation / 20% OOS Test**).
   - Feature normalization (`featureMeans`, `featureStds`) computed strictly on `Train`; Platt probability calibration fitted strictly on `Validation`.
   - Reports OOS Precision, Recall, Balanced Accuracy, Brier Score, Log Loss, Expected Calibration Error (ECE), Profit Factor, Net Expectancy, Max Drawdown, and 95% Wilson Confidence Intervals.
   - Enforces **Champion vs. Challenger** comparison and supports Room-backed Champion rollback.

5. **Tri-Brain Consensus & Storm Radar (`TriBrainConsensusEngine`, `StormRadarEngine`, `RadarLearningEngine`)**
   - Coordinates Technical Brain (35%), Genesis 64 (35%), and Historical Brain (30%) alongside MTF alignment, market breadth (`MarketTrendEngine`), and news sentiment.
   - Defaults safely to `WAIT` whenever evidence conflicts, data quality fails, or calibration/risk rules reject a trade, returning machine-readable `rejectionCodes`.
   - **Storm Radar** classifies opportunity lifecycle (`EARLY`, `CONFIRMED`, `LATE`, `FAILED`, `INSUFFICIENT_EVIDENCE`) and attaches independent `GenesisCandidateAudit` metadata without altering base Radar ranking.
   - Episode outcome resolution tracks **TP1, TP2, SL, MFE, MAE, net return after 0.16% fee/slippage, and resolution time**, gating self-learning weight updates behind a minimum resolved sample count (`minResolvedForUpdate = 10`) and non-degrading Brier score verification.

6. **Persistence & Firebase AI Audit (`StormDatabase`, `ModelJsonSerializer`, `GeminiDeepAuditService`)**
   - **Room Database v3** with non-destructive migrations (`MIGRATION_1_2`, `MIGRATION_2_3`), `model_backups`, `training_checkpoints`, and **SHA-256 checksum integrity verification** with automatic Champion backup recovery.
   - **Firebase AI Logic** deep institutional 8-axis audit using `gemini-4-hydrogen` (`ThinkingLevel.LOW`, 25s timeout) with failover to `gemini-3.5-flash-lite` (35s timeout) and structured offline/timeout/quota error classification.

## Build & Verification Commands

- **Unit & Robolectric Tests (Offline):**
  ```bash
  ./gradlew :app:testDebugUnitTest
  ```
- **Live Exchange Accuracy Benchmark (Online Optional):**
  ```bash
  ./gradlew :app:testDebugUnitTest -DrunLiveBenchmarks=true
  ```
- **Debug APK:**
  ```bash
  ./gradlew :app:assembleDebug
  ```
- **Release APK (requires upload keystore + `KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_PASSWORD` env vars):**
  ```bash
  ./gradlew :app:assembleRelease
  ```

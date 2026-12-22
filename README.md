# Storm Signal Android

**Storm Signal** is a pure-analysis cryptocurrency market intelligence Android application built with Kotlin, Jetpack Compose (Material 3), Room, DataStore, and OkHttp — running fully **offline-deterministic** for analytical reasoning with **no Firebase, Gemini, App Check, or cloud authentication dependencies**.

> **Pure Analysis Scope:** Storm Signal provides multi-brain analytical research, risk/plan modeling, and educational feedback only. **AutoPilot, automated order placement, and exchange API key trading execution are intentionally excluded.**

## Architecture Overview

1. **Multi-Exchange Market Data Infrastructure (`com.stormsignal.app.data.network.MarketDataRepository`)**
   - Concurrent market ticker aggregation across **6 public exchanges** (`BINANCE`, `OKX`, `KUCOIN`, `GATE`, `MEXC`, `KRAKEN`) plus CoinGecko catalog discovery.
   - Symbol normalization, rate-limit (`HTTP 429` + `Retry-After`) retry with exponential backoff, leveraged-token exclusion, and concurrency limits.
   - Strict **closed-candle separation** (`buildAuditedBatch`): any open/forming bar (`timeSec + intervalSec > nowSec`) is excluded from `closedBars`, while `DataContract` tracks stale timestamps, cross-exchange spread discrepancies, UTC daily boundaries, missing candle gaps, and finite OHLCV checks.

2. **Technical Brain (`TechnicalBrainEngine`, `TechnicalIntelligenceEngine`, `StrictIndicatorMath`, `StrictPriceActionIchimoku`)**
   - **16 analytical engines** grouped into 5 pillars (`Trend`, `Structure`, `SMC`, `Momentum`, `Volume`), integrating Wilder ADX/DMI, ATR, EMA/SMA, RSI, MACD, Supertrend, VWAP, OBV, CMF, MFI, RVOL, Bollinger Bands, Keltner Channels, Volume Profile (POC/VAH/VAL), Ichimoku Kinko Hyo (shift = 26), and non-repainting Pure Price Action / BOS / CHoCH / Order Blocks / FVG / Liquidity Sweeps.
   - Strict missing-data integrity: invalid ATR or volume is never replaced by fabricated fallbacks; empty pillars emit `Double.NaN` and zero valid engines emit `insufficientData = true` with `confidence = 0.0` (no artificial confidence floor). Every engine reports an explicit `EngineHealthStatus`.

3. **Storm Genesis 64 (`Genesis64Engine` & `GenesisLessonRegistry`)**
   - Formal machine-auditable registry (`ALL_SPECS`) covering **all 64 lessons across 8 domains**.
   - Strict separation of `DIRECTIONAL`, `QUALITY`, `RISK`, and `CONTEXTUAL` roles so quality/risk gates never inflate directional scores.
   - Relative strength vs. BTC uses **exact UTC `timeSec` timestamp alignment** (missing timestamps produce `RS=N/A` instead of tail-index pairing).
   - Includes **Previous-Day Completed Daily Candle Intelligence** (`PreviousDayCandleAnalyzer` / Lesson 60) operating strictly on completed UTC daily candles.

4. **Historical Brain & OOS Backtest Gates (`HistoricalBrainEngine`, `SameEngineBacktestEngine`)**
   - Strictly chronological 3-way walk-forward training (**60% Train / 20% Validation / 20% OOS Test**) with purged fold checks and SHA-256 dataset fingerprinting (`datasetSha256`, `datasetVersion`).
   - Explicit `ValidationGateStatus` outcomes: `VALIDATED`, `INSUFFICIENT_VALIDATION`, `MISSING_DATASET`, `INVALID_DATASET`, `DATA_LEAKAGE_DETECTED`, `PURGE_FAILED`, and `VALIDATION_FAILED`.
   - Hard validation gate requires **at least 200 LONG AND 200 SHORT resolved OOS trades independently** plus overall/LONG/SHORT `PF ≥ 1.50` after transaction fee/slippage modeling.
   - Enforces **Champion vs. Challenger** comparison and supports Room-backed Champion rollback.

5. **Tri-Brain Consensus, Storm Radar & Alerts (`TriBrainConsensusEngine`, `StormRadarEngine`, `RadarLearningEngine`, `OpportunityAlertWorker`)**
   - Tri-Brain Consensus fails closed to `INSUFFICIENT_DATA` / `WAIT` when Technical Brain reports `insufficientData` or invalid ATR, exposing `participatingBrains`, `unavailableBrains`, `brainDirections`, and `brainStatuses`.
   - **Storm Radar** caps unvalidated (`UNVALIDATED-PRIOR`) model weight at **≤ 10%** (`0.10`), redistributes remaining weight strictly across valid Technical/Historical evidence, surfaces an explicit unvalidated warning badge in the UI, and attaches a `RadarFactorBreakdown` (explicitly labeled as a ranking score, never a profit probability).
   - **OpportunityAlertWorker** computes lifecycle stages live from fresh market/consensus analysis and enforces a **30-minute TTL** on cached lifecycle entries (rejecting legacy timeless or expired entries).

6. **Local Persistence & Deterministic Audit (`StormDatabase`, `LocalDeterministicAuditService`)**
   - **Room Database v3** with non-destructive migrations, `model_backups`, `training_checkpoints`, and **SHA-256 checksum integrity verification** with automatic Champion backup recovery.
   - **LocalDeterministicAuditService** produces a deterministic offline audit report without external AI/cloud calls.

## Build & Verification Commands

- **Unit & Robolectric Tests (Offline):**
  ```bash
  ./gradlew :app:testDebugUnitTest --stacktrace
  ```
- **Android Lint:**
  ```bash
  ./gradlew :app:lintDebug
  ```
- **Debug APK:**
  ```bash
  ./gradlew :app:assembleDebug --stacktrace
  ```
- **Live Exchange Accuracy Benchmark (Online Optional):**
  ```bash
  ./gradlew :app:testDebugUnitTest -DrunLiveBenchmarks=true
  ```

## Notes
- Automated cloud checks in CI run unit tests, lint, and debug APK assembly via `.github/workflows/android-ci.yml`.
- Interactive emulator/UI verification is performed via the Streaming Android Emulator in the browser (no local `adb` or `.git` metadata in the cloud build container).

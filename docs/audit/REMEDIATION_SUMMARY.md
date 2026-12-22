# Storm Signal — Remediation & Verification Summary

## Completed Fixes (Safe, Verified, Non-Breaking)

1. **Android Lint & Opportunity Alert Integrity**
   - `OpportunityAlertNotifier.kt`: Added inline `POST_NOTIFICATIONS` permission checks and explicit `SecurityException` handling (zero `@SuppressLint`). `postAlerts(...)` now returns `Set<String>` of notifications actually delivered.
   - `OpportunityAlertPolicy.kt`: Added `recordDelivered(...)` so undelivered alerts never consume cooldown or the 10/UTC-day quota.
   - `OpportunityAlertWorker.kt`: Switched to `MarketDataRepository.runCatchingCancellable` so `CancellationException` is never swallowed; replaced fake neutral news (`fearGreedIndex=50`, `source="CACHE"`) with explicit unavailable news (`fearGreedIndex=0`, `source="NONE"`); persisted daily quota strictly for delivered keys.

2. **Resumable Radar Queue**
   - `StormRadarEngine.kt`: Preserves unfinished `PENDING`/`RETRY` queue rows for the same timeframe when starting a full scan, merges newly eligible symbols via `insertRadarQueueItemsIfAbsent`, and prioritizes resumed rows instead of unconditionally wiping the queue.

3. **Genesis 64-Lesson Engine Audit Fixes**
   - `Genesis64Engine.kt` & `GenesisLessonRegistry.kt`:
     - **Lesson 43:** Replaced pseudo-correlation formula with true timestamp-aligned Pearson correlation on overlapping asset/BTC bar returns (fails closed if `< 10` aligned pairs or zero variance).
     - **Lesson 44:** Uses available (finite) engine count in denominator rather than total slot count.
     - **Lessons 48 & 54:** Relabeled honestly as single-bar price shock proxy (no exchange liquidation feed) and series timestamp monotonicity (no live failover health monitoring).
     - **Lesson 56:** Replaced hardcoded `7.8` with dynamic coverage score based on distinct news sources, item count, and freshness.
     - **Lessons 58, 59, 64:** Added finite guards for `ema20`, `ema50`, `atr`, `integrityScore`, and `exhaustionQuality`.
     - **Lesson 63:** Removed hardcoded `"EstCost=0.16%"`; connected directly to `ExecutionCostPolicy.roundTripCostPctFor(contract.source)` and marks `EXECUTION_COST_UNAVAILABLE` when source/ATR is missing.

4. **Statistical Correctness & Champion Protection**
   - `RadarLearningEngine.kt`:
     - Fixed `TIME_EXPIRY_WIN` to require positive **net** return after fees (`netRetPct > 0.0`) rather than historical MFE.
     - Set `isCalibrated = false` because `RadarLearningEngine.trainWalkForward` selects thresholds without fitting a probability calibrator.
   - `HistoricalBrainEngine.kt`:
     - Fixed `Balanced Accuracy` in rolling walk-forward, validation, and test evaluation to average **Recall** across Long and Short classes (`lTp/actualLongPos` and `sTp/actualShortPos`, strictly bounded in `[0, 1]`), instead of Precision.
     - Added `fitPlattCalibrationChecked(...)`: compares calibrated vs uncalibrated Brier and ECE on validation; falls back to identity calibration if Platt does not improve, and sets `isCalibrated = true` only when calibration improves.
     - Removed auto-promotion inside `trainWalkForward` (`isChampion = false`, `championPromoted = false` until approved by `compareChallengerVsChampion`).
   - `StormViewModel.kt`:
     - `trainHistoricalBrain` sets `isChampion = true` / `championPromoted = true` only after passing `compareChallengerVsChampion`.
     - `importAndTrainCustomHistory` validates monotonic non-duplicate timestamps and timeframe cadence (`0.85..1.15` ratio vs `StormRegistries.specFor(targetTf).seconds`), trains as Challengers, and preserves live Champions when gates fail.

5. **Regression Tests Added**
   - `Ultra50xAuditRemediationTest.kt`: 6 unit tests covering `recordDelivered`, all 64 Genesis lessons (L43/L44/L56/L58/L59/L63/L64), `TIME_EXPIRY_WIN`/`TIME_EXPIRY_LOSS`, non-self-crowning training, and uncalibrated radar status.

## Preserved Functionality & Architecture
- **Firebase AI (`GeminiDeepAuditService`):** Intentionally kept intact per approved plan so the live Deep Audit feature continues working.
- **Database & Signing:** `StormDatabase` schema `version = 4`, migrations, `signingConfigs`, and `debug.keystore` unchanged.
- **UI & Filters:** Persian RTL matte design, 4-tab layout, WorkManager alerts, and leveraged/ETF spot token exclusion preserved.

## Verified Commands & Actual Results
- `./gradlew :app:compileDebugKotlin --console=plain` → `BUILD SUCCESSFUL`
- `./gradlew :app:testDebugUnitTest --console=plain` → **`TOTAL: 110 FAILURES: 0 ERRORS: 0 SKIPPED: 0`**
- `./gradlew :app:lintDebug --console=plain` → **`BUILD SUCCESSFUL` (`0 errors, 72 warnings`)**
- `./gradlew :app:assembleDebug --console=plain` → `BUILD SUCCESSFUL`

## Environment Limitations
- The workspace is not a Git repository (`fatal: not a git repository`), so baseline commit verification and branch creation (`integration/storm-signal-precision-ui`) must be performed locally after export.
- No Android Emulator or ADB is available in this environment; JVM/Robolectric tests, Lint, and debug APK assembly were verified, while instrumentation tests require an external emulator or device.

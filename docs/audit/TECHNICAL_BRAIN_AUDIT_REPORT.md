# Storm Signal — Technical Brain Deep Audit & Price Action Chart Overlay Report

## 1. Environment & Scope Notice
- **Execution Environment:** Cloud Android build container (`/app/applet`).
- **Git Status:** No `.git` repository exists in this workspace, so no branch checkout/commit diff against `saeidroo/Tr` (`17276b8f6652c3efcca3fb1ded42330bbdba474f`) could be performed locally.
- **Emulator / ADB:** No Android Emulator or ADB is available in this environment. UI verification was executed via Robolectric Compose tests (`createComposeRule()`).
- **Strict Scope Boundary Respected:** Only Technical Brain, indicators, Ichimoku, Price Action, `StormCandlestickChart`, `AnalyzeScreen`, `DashboardScreen` (Risk Warning banner), first-launch Terms Gate, UI copy cleanup, and technical regression tests were modified. Historical Brain, Genesis, Radar, `TriBrainConsensusEngine`, Firebase, and authentication were **not** modified.

---

## 2. Individual Audit of All 16 Technical Brain Engines

All 16 engines live in `TechnicalBrainEngine.kt` (no 17th engine added). Dynamic regime multipliers adjust weights using `trendRegime = clamp((adx14 - 16) / 14, 0, 1)` (fallback `0.5` when ADX is unavailable):
- **Trend group (`0.90 + 0.28 * trendRegime`):** `dow_structure_bos_choch`, `trend_ema_ribbon`, `adx_dmi_regime`, `ichimoku_kinko_hyo`, `macd_impulse_accel`
- **Range group (`1.18 - 0.26 * trendRegime`):** `smc_order_blocks`, `smc_liquidity_sweeps`, `smc_premium_discount`, `sr_structural_zones`, `volume_profile_poc_va`, `volatility_keltner_squeeze`
- **Neutral multiplier (`1.0`):** remaining 5 engines.

Any engine with `valid = false`, non-finite `signedSignal`, or `confidence <= 0.0` is **strictly excluded** from the weighted score (`score0To10 = Double.NaN` on that sub-engine).

| # | Engine ID | Category | Base Weight | Inputs & Indicator Dependencies | Min Bars | Validity Condition | Signal Logic & Missing-Data Behavior | Look-Ahead Risk | Conflict Handling | Unit Tests |
|---|---|---|---|---|---|---|---|---|---|---|
| 1 | `dow_structure_bos_choch` | ساختار | `1.45` | Closed candles, confirmed pivots (`pivotRight = 3`), Dow structure + Price Action snapshot | `>= 10` (pivots require left+right window) | Always runs on valid closed OHLC | Combines confirmed HH/HL/LH/LL, body-close BOS vs wick fakeouts, PA patterns; returns neutral/low when flat | Low (causal `pivot.index + pivotRight` confirmation; zero future bars) | Penalized on fakeout traps & high chop | `TechnicalBrainAndPriceActionAuditTest` |
| 2 | `smc_order_blocks` | SMC | `1.05` | Closed candles, impulse legs, `ATR14` | `ATR14` valid (`>= 15`) | `atrValid` (`atr14.isFinite() && atr14 > 0`) | Detects unmitigated bullish/bearish OBs relative to ATR; **disabled (`OB=N/A`, weight `0.0`) if ATR invalid** | Low (scans past closed bars up to `n-1`) | Net of bullish vs bearish unmitigated OBs | `atrInvalid_disablesAtrDependentEnginesAndTradePlan_noFakeFallback` |
| 3 | `smc_fvg_imbalance` | SMC | `0.85` | 3-candle gaps, `ATR14` | `ATR14` valid (`>= 15`) | `atrValid` | Tracks unmitigated bullish/bearish FVGs scaled by ATR; **disabled (`FVG=N/A`, weight `0.0`) if ATR invalid** | Low (3-candle closed pattern) | Opposing unmitigated FVGs offset each other | `atrInvalid_disablesAtrDependentEnginesAndTradePlan_noFakeFallback` |
| 4 | `smc_liquidity_sweeps` | SMC | `1.00` | Closed candles, confirmed pivots (EQH/EQL/swings) | Confirmed pivots | Valid OHLC | Wick penetration beyond prior confirmed pivot followed by close back inside; zero-range guarded | Low (uses confirmed past pivots only) | Bull vs bear sweep offset | `priceActionEvents_eqh_eql_sweep_failedBreakout_and_srRetest` |
| 5 | `smc_premium_discount` | SMC | `0.80` | Range position `posInRange` over lookback high/low | Valid range | Safe range check | Scores equilibrium discount (<0.5) vs premium (>0.5) | None | Counter-weights overextended trend | `StormSignalEnginesTest` |
| 6 | `volume_profile_poc_va` | حجم | `1.05` | Closed candles, volume distribution, `ATR14` | Valid non-zero volume + `ATR14` | `vpValid && atrValid` | Compares price vs Point of Control (POC) / Value Area; **disabled when volume is zero/missing or ATR invalid** | Low (historical window) | Neutral near POC | `missingVolume_isVolumeUnavailable_neverVolumeConfirmed` |
| 7 | `wyckoff_phase` | ساختار | `1.05` | Price structure, range, trend context | Valid window | Valid OHLC | Classifies accumulation/markup/distribution/markdown phases | Low | Softens score during range phases | `StormSignalEnginesTest` |
| 8 | `momentum_rsi_multi_div` | مومنتوم | `1.15` | `RSI14`, `TSI`, `UO` via `StrictIndicatorMath` | `RSI14 >= 15`; `TSI` requires longer series | `rsiEngineValid` | Multi-oscillator momentum + divergence; missing `TSI`/`UO` displayed as `—`, never fabricated | Low | Divergences attenuate trend extremes | `Ultra50xIntelligenceTest`, `TechnicalBrainAndPriceActionAuditTest` |
| 9 | `trend_ema_ribbon` | روند | `1.40` | `EMA20`, `EMA50`, `EMA200` (strict `>= 200`), `Supertrend` | `20` / `50` / `200` | Always active (degrades gracefully to available EMAs/Supertrend) | Strict `EMA200` never shortened; explicitly labels `EMA200: ناکافی n<200` | Low | Supertrend opposes EMA if turning | `mainTechnicalEngine_neverShortensEma200_andMatchesExact200BarEmaWhenValid` |
| 10 | `macd_impulse_accel` | مومنتوم | `1.10` | `MACD(12,26,9)` & `PPO(12,26,9)`, `ATR14` | `>= 35` + `ATR14` valid | `macdValid && atrValid` | Histogram & impulse normalized by ATR; replaced legacy PPO with `StrictIndicatorMath.ppo`; **disabled if `<35` or ATR invalid** | Low | Histogram deceleration dampens signal | `TechnicalBrainAndPriceActionAuditTest` |
| 11 | `orderflow_delta_volume` | حجم | `1.25` | `CMF20`, `MFI14`, `RVOL20`, intrabar delta | `>= 20` non-zero volume | `orderflowValid` | Zero-range safe intrabar delta; missing `CMF`/`RVOL` shown as `—`, never treated as confirmed | Low | Opposing CMF/Delta cancels | `Ultra50xIntelligenceTest`, `missingVolume_isVolumeUnavailable_neverVolumeConfirmed` |
| 12 | `volatility_keltner_squeeze` | نوسان | `0.95` | Bollinger Bands, Keltner Channel, `MACD` | `>= 35` (valid MACD) | `squeezeEngineValid` | Detects TTM Squeeze compression & release direction; **disabled if MACD invalid** | Low | No directional bias while still compressed | `StormSignalEnginesTest` |
| 13 | `sr_structural_zones` | ساختار | `1.15` | Confirmed pivots, `ATR14`, touch counts, S/R flips | `ATR14` valid | `atrValid` | ATR-normalized multi-touch zones & role-reversal flips; **disabled if ATR invalid** | Low (confirmed pivots only) | Support vs resistance proximity net | `priceActionEvents_eqh_eql_sweep_failedBreakout_and_srRetest` |
| 14 | `ichimoku_kinko_hyo` | روند | `1.30` | Tenkan(9), Kijun(26), Span A/B shift=26, Chikou, Future Kumo | **`>= 78`** | `ichiValid` | Strict Goichi Hosoda 9/26/52 exact shift=26; **Future Kumo removed from current `signedSignal`** (no future leak) | **Fixed:** zero future-Kumo leak into current decision | TK cross, Chikou open space & cloud position weighted | `ichimoku_exactDisplacement26_shortUnavailable_andZeroFutureKumoLeak` |
| 15 | `adx_dmi_regime` | روند | `1.15` | Wilder `ADX14`, `+DI`, `-DI` | `>= 29` | `adxValid` | Trend strength & directional spread; **disabled when `<29`** | Low | Weak ADX dampens directional conviction | `TechnicalBrainAndPriceActionAuditTest` |
| 16 | `vwap_auction_confluence` | حجم | `1.10` | Rolling VWAP, `ATR14` | Non-zero volume | `vwapValid` | ATR-normalized distance from institutional VWAP; **disabled on missing/zero volume** | Low | Mean-reversion vs breakout context | `Ultra50xIntelligenceTest` |

### Correlation Clusters (Important Note)
The 16 engines do **not** represent 16 independent statistical signals:
1. **Momentum Cluster:** `#8 momentum_rsi_multi_div`, `#10 macd_impulse_accel` (+ PPO check) — derived primarily from closing-price differences.
2. **Trend Cluster:** `#9 trend_ema_ribbon`, `#14 ichimoku_kinko_hyo`, `#15 adx_dmi_regime` — all track smoothed trend direction/persistence.
3. **Structure / Level Cluster:** `#1 dow_structure_bos_choch`, `#7 wyckoff_phase`, `#13 sr_structural_zones` (+ `#2 smc_order_blocks`, `#4 smc_liquidity_sweeps`) — share confirmed pivot geometry.
4. **Volume / Flow Cluster:** `#6 volume_profile_poc_va`, `#11 orderflow_delta_volume`, `#16 vwap_auction_confluence` — all depend on the same OHLCV volume feed.

---

## 3. Verified Bugs Found & Fixed

### Phase 1 — Technical Brain, ATR & Volume Integrity
- **Removed all artificial ATR fallbacks (`price * 0.001` / `0.002`):** Cleaned `TechnicalBrainEngine.kt` (`analyze`, `buildFutureProjection`, `buildStructuralTradePlan`, `runWalkForwardBacktest`, `detectOrderBlocks`, `detectFvgs`) and `PriceActionIchimokuAnalyzer.kt`. When `!atrValid`, ATR-dependent engines (`smc_order_blocks`, `smc_fvg_imbalance`, `volume_profile_poc_va`, `macd_impulse_accel`, `sr_structural_zones`) are marked unavailable (`Double.NaN`, weight `0.0`), trade plan forces `WAIT`, and future projection returns only the current anchor point.
- **Separated Structure vs Volume Confirmation:** Added `VolumeConfirmationStatus` (`VOLUME_CONFIRMED`, `VOLUME_UNCONFIRMED`, `VOLUME_UNAVAILABLE`). Missing/NaN/zero `rvol` is never treated as confirmed in `StrictPriceActionIchimoku.kt`, `PriceActionIchimokuAnalyzer.kt`, or `TechnicalIntelligenceEngine.classifyPumpDumpPhase` (which now strictly requires non-null `rvol` and `cmf`).
- **Zero-Range & Invalid OHLC Guards:** Because `Candle.range` clamps to `1e-12`, all zero-range checks now inspect `(high - low) <= 1e-12` (Pin Bar, Marubozu, intrabar delta, `lastBarClosePos`, CMF10 in backtest). Invalid OHLC (`high < low`, non-finite values) is rejected cleanly.
- **Ichimoku Strictness & Future-Kumo Isolation:** Added separate `currentCloudValid`, `futureCloudValid`, `futureSpanASeries`, `futureSpanBSeries`, and `displacement = 26`. Removed `futureSigned` from current `signedSignal` and removed `futureKumoOpposes` from altering `tradeGradeFactor`. Restored `breakoutBonus` (depends strictly on current shifted Kumo).
- **PPO Consistency & `isFinite()` Projection Guards:** Replaced legacy PPO with `StrictIndicatorMath.ppo(closes, 12, 26, 9)` and guarded `adx14`, `poc`, and `ema20` with `isFinite()` in `buildFutureProjection`.
- **ER Display Preservation:** Preserved `ER=—` inside `PriceActionSnapshot.summaryFa` when `!atrValid` so existing strict-indicator tests and UI transparency stay aligned.

### Phase 2 — Non-Repainting Typed Price Action Engine
- Added typed models in `TechnicalIntelligenceModels.kt` / `MarketModels.kt`: `PriceActionEventType` (33 values), `EventConfirmationStatus`, `VolumeConfirmationStatus`, `EventInvalidationStatus`, and `PriceActionEvent`.
- Added `PriceActionEventDetector.kt`: closed candles only, causal pivot confirmation (`p.index + pivotRight`), deduplicated by `eventId`, zero-range safe, invalid OHLC rejected, ATR-gated EQH/EQL/retest/pullback/zones, separate volume confirmation status.
- Removed `i == n - 1` from `BULLISH_RETEST` / `BEARISH_RETEST` to eliminate prefix-cut repainting leaks. Verified via future-mutation invariance test.

### Phase 3 — `StormCandlestickChart` & Summary Card (`StormComponents.kt`)
- Added independent `toggle_price_action_overlay` (`پرایس‌اکشن`) alongside the 5 existing independent toggles (`مسیر آینده`, `ایچیموکو`, `EMA / VWAP`, `SMC OB/FVG`, `SL / TP`).
- Fixed `drawSeries` to break path on `!v.isFinite() || v <= 0.0`, guarded `tech.poc.isFinite()`, and anchored OB/FVG from `barIndex`.
- Rendered projected Future Kumo distinctly (lower alpha + dashed edge) only in the future zone when `showIchimoku && hasProj`.
- Rendered restrained index-aligned Price Action overlays (S/R zones behind candles, BOS emerald/crimson, CHoCH/MSS amber dashed, EQH/EQL dashed, Sweep triangles, Retest/Flip rings, Failed BO/Fakey X, Pin/Engulfing dots outside wicks). Hidden overlays do not alter `minP`/`maxP` scaling.
- Added `PriceActionChartSummaryCard` (`testTag("price_action_summary_card")`) directly below the chart using M3 `MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)`.

### Phase 4 — First-Launch Terms Gate, Risk Banner & UI Copy Cleanup
- Persisted `terms_accepted_v1` in `AppPreferencesRepository.kt` (DataStore) with nullable loading state `appPreferencesLoaded` in `StormViewModel.kt` so subsequent launches never flash the gate.
- Created `TermsAcceptanceGateScreen.kt` (Persian legal disclaimer, checkbox + disabled-until-checked button `قوانین را می‌پذیرم و وارد برنامه می‌شوم`).
- Added persistent restrained `RiskWarningBanner` (`testTag("risk_warning_banner")`) to both `DashboardScreen.kt` and `AnalyzeScreen.kt`.
- Cleaned internal/dev-guide wording from `strings.xml` and `AnalyzeScreen.kt`, and guarded `Double.NaN` formatting on pillar/engine scores (`"—"` / `"ناموجود"`).

---

## 4. Verification Results (Exact Measured Outputs)

| Command | Result | Details |
|---|---|---|
| `./gradlew :app:testDebugUnitTest --stacktrace` | **PASSED (exit 0)** | **129 tests total: 129 passed, 0 failures, 0 errors, 0 skipped** (across all 18 test classes, including `TechnicalBrainAndPriceActionAuditTest` 12/12, `Ultra50xIntelligenceTest` 18/18, and `RemainingCriticalFixesTest` 7/7) |
| `./gradlew :app:assembleDebug --stacktrace` | **PASSED (exit 0)** | Debug APK built cleanly |
| `./gradlew :app:lintDebug` | **PASSED (exit 0)** | **0 errors, 67 warnings** (`GradleDependency: 23`, `UnusedResources: 22`, `NewerVersionAvailable: 9`, `IconLauncherShape: 5`, `AndroidGradlePluginVersion: 2`, `MonochromeLauncherIcon: 2`, `OldTargetApi: 1`, `RedundantLabel: 1`, `ObsoleteSdkInt: 1`, `IconLocation: 1`) |
| `compile_applet` | **PASSED** | `Build succeeded - the applet is compiled` |

### Unit Test Suite Breakdown (129/129 Passed)
- `BuildAndReleaseHygieneTest`: 5/5
- `ConsensusWalkForwardAndCostTest`: 5/5
- `ExampleRobolectricTest`: 1/1
- `ExampleUnitTest`: 1/1
- `ExchangeSecurityAndResilienceTest`: 7/7
- `HistoricalAccuracyBenchmarkTest`: 4/4
- `IndicatorMathAndLookaheadTest`: 4/4
- `LeveragedTokenExclusionTest`: 4/4
- `OpportunityAlertPolicyTest`: 7/7
- `PersistenceAndGeminiAuditTest`: 3/3
- `RemainingCriticalFixesTest`: 7/7
- `RoomRadarQueueAndMigrationTest`: 3/3
- `StormPhase3To9UnitTest`: 17/17
- `StormRobolectricSuiteTest`: 14/14
- `StormSignalEnginesTest`: 11/11
- `TechnicalBrainAndPriceActionAuditTest`: 12/12
- `Ultra50xAuditRemediationTest`: 6/6
- `Ultra50xIntelligenceTest`: 18/18

---

## 5. Summary of Modified & Created Files
- `app/src/main/java/com/stormsignal/app/domain/model/TechnicalIntelligenceModels.kt`
- `app/src/main/java/com/stormsignal/app/domain/model/MarketModels.kt`
- `app/src/main/java/com/stormsignal/app/domain/engine/PriceActionEventDetector.kt` (new)
- `app/src/main/java/com/stormsignal/app/domain/engine/StrictPriceActionIchimoku.kt`
- `app/src/main/java/com/stormsignal/app/domain/engine/PriceActionIchimokuAnalyzer.kt`
- `app/src/main/java/com/stormsignal/app/domain/engine/TechnicalIntelligenceEngine.kt`
- `app/src/main/java/com/stormsignal/app/domain/engine/TechnicalBrainEngine.kt`
- `app/src/main/java/com/stormsignal/app/ui/components/StormComponents.kt`
- `app/src/main/java/com/stormsignal/app/ui/screens/TermsAcceptanceGateScreen.kt` (new)
- `app/src/main/java/com/stormsignal/app/ui/screens/DashboardScreen.kt`
- `app/src/main/java/com/stormsignal/app/ui/screens/AnalyzeScreen.kt`
- `app/src/main/java/com/stormsignal/app/data/prefs/AppPreferencesRepository.kt`
- `app/src/main/java/com/stormsignal/app/ui/StormViewModel.kt`
- `app/src/main/java/com/stormsignal/app/MainActivity.kt`
- `app/src/main/res/values/strings.xml`
- `app/src/test/java/com/stormsignal/app/TechnicalBrainAndPriceActionAuditTest.kt` (new)
- `app/src/test/java/com/stormsignal/app/RemainingCriticalFixesTest.kt` (synthetic fixture updated; `TriBrainConsensusEngine` untouched)
- `docs/audit/TECHNICAL_BRAIN_AUDIT_REPORT.md` (new)

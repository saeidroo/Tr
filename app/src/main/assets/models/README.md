# Offline Radar & Historical Models (`assets/models/`)

Bundled offline model files for Storm Signal (`V8-STRICT-10F`).

## Files & SHA-256 Checksums

| File | Timeframe | `modelId` | Version | Feature Count | Status | SHA-256 |
| --- | --- | --- | --- | --- | --- | --- |
| `radar_model_4h.json` | `4h` | `RADAR-V8-4H-DEFAULT` | `UNVALIDATED-PRIOR-4H-V8` | 10 | `UNVALIDATED_BASELINE` (compatible) | `86bf17aa45448cacb7bc8e1a4a43f828d88f0c75eb7007032e755e577ca1f5b9` |
| `radar_model_1d.json` | `1d` | `RADAR-V8-1D-DEFAULT` | `UNVALIDATED-PRIOR-1D-V8` | 10 | `UNVALIDATED_BASELINE` (compatible) | `1d2a1323cbaedde4dcc9038a1a30abdb619de7c56c03b7afd1c48fb87bbc2e0e` |
| `historical_model_4h.json` | `4h` | `HIST-V8-4H-SQLITE-1798272869` | `V8-HIST-10F-4H` | 10 → 12 (explicit pad) | `OFFLINE_SQLITE_HISTORICAL` (`PADDED_10F_TO_12F`, unvalidated) | `06315863cefb30391ce12977a9a2cf54e33698c01407fae900e30e49722cf555` |
| `historical_model_1d.json` | `1d` | `HIST-V8-1D-SQLITE-1798272995` | `V8-HIST-10F-1D` | 10 → 12 (explicit pad) | `OFFLINE_SQLITE_HISTORICAL` (`PADDED_10F_TO_12F`, unvalidated) | `797fb06f54f56bef98d4131b3fce97bb2740a98aa559991935e841dbb03a6113` |

## Weighting Policy (`TriBrainConsensusEngine.ModelWeightProfile`)

| Profile | Technical / Structure | Historical Model | Radar Model | Total Models |
| --- | --- | --- | --- | --- |
| `STANDARD_25` (default) | 75% | 17% | 8% | **25%** |
| `CHAMPION_45` (validated Champion or explicit override) | 55% | 30% | 15% | **45%** |

- `TriBrainConsensusEngine.buildConsensusAndPlan(...)` preserves its legacy 50/50 (unvalidated Historical) and 35/35/30 (validated Historical) contract.
- Unvalidated models (`UNVALIDATED_BASELINE`, `PADDED_10F_TO_12F`, `isChampion = false`) stay strictly on `STANDARD_25` unless explicitly overridden.
- If a model file is corrupt, contains `NaN`/non-finite weights, non-positive `std`, or dimensions outside `{10, 12}`, it fails closed to `defaultModelState` (weight drops to **0%** and returns to Technical/Structure).

## Explicit 10F → 12F Historical Compatibility Layer

The offline SQLite assets `historical_model_4h.json` and `historical_model_1d.json` carry **10-feature** vectors (`V8-HIST-10F-*`), while `HistoricalBrainEngine` expects **12** features. Both `data.local.ModelJsonSerializer` and `domain.engine.ModelJsonSerializer` explicitly pad the 2 trailing slots with neutral constants (`weight = 0.0`, `mean = 0.0`, `std = 1.0`), record `PADDED_10F_TO_12F` in `dataSourceLabel`/`evaluationSummaryFa` and Logcat, and keep `isChampion = false`, `championPromoted = false`, `purgedSplitVerified = false`, and `isCalibrated = false` until a native 12-feature model passes purged walk-forward OOS validation.

## Loading Order

1. Verified Room primary blob (`radar_model_v7_<tf>` / `historical_model_v4_<tf>`)
2. Verified Room Champion backup
3. Schema-valid bundled asset (`assets/models/radar_model_<tf>.json` / `assets/models/historical_model_<tf>.json`)
4. Safe unvalidated `defaultModelState(tf)`

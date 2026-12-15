# Lesson 3 — Return & Historical Risk Audit

Date: 2026-11-30
Repository: `saeidroo/Sang`, branch: `main`
Implementation: `backend/learning/storm_genesis_foundation.py` — `analyze_return_risk`
Tests: `tests/test_storm_genesis_foundation.py`

## وضعیت آخرین تأیید CI
- Foundation: run `46377740040` — **160 passed in 0.63s**, 94 checksum OK، completed/success.
- Full Genesis پس از افزودن رجیستری نمره‌دهی: run `46378979954` — **398 passed, 4 skipped in 0.89s**, completed/success.
- ZIP Audit: run `46378979968` — completed/success.
- نمره کیفیت/تکمیل درس ۳: **۱۰ از ۱۰**؛ رجیستری: `backend/learning/storm_genesis_lesson_grade_registry.json`.
- این نمره مربوط به کیفیت پیاده‌سازی و ممیزی درس است؛ `genesis_score` بازار همچنان null و موتور در حالت `SHADOW_ONLY` است.
- Current safety state: `SHADOW_ONLY / NOT TRADE-READY`; `genesis_score=null`, `trade_instruction=null`, real orders disabled.

تمام متریک‌های Lesson 3 بر حسب **هر مشاهده/کندل** هستند و سالانه‌سازی نشده‌اند. بنابراین نوسان، VaR و CVaR پانزده‌دقیقه‌ای، یک‌ساعته و روزانه مستقیماً قابل مقایسه نیستند؛ خروجی `expected_interval_ms` افق محاسبه را مشخص می‌کند. تست‌های walk-forward اکنون این مقدار را برای هر تایم‌فریم صریحاً کنترل می‌کنند.

## Scope inspected
- Positive finite close prices and exact timestamp count.
- Strict timestamp ordering, expected interval spacing, and point-in-time cutoff.
- Simple returns, cumulative log return, sample volatility, downside deviation.
- Maximum drawdown from the ordered return path.
- Historical VaR/CVaR tail calculation and numeric overflow handling.
- Explicit non-trading output (`score=None`, `trade_instruction=None`).
- Aggregate execution gate in `run_foundation`.

## Defect found and corrected
The original implementation could report `available` when a required metric was null because of numeric overflow. This could overstate the completeness of the risk evidence.

Correction:
- Required metrics are cumulative return, mean return, volatility, downside deviation, historical VaR and historical CVaR.
- `available` is returned only when all required metrics are finite and there are no numeric warnings.
- If the minimum sample count is met but any required metric is unavailable, status is `partial`.
- Below the minimum sample count, status remains `insufficient_data`.
- Downside deviation is checked for finiteness and is nulled with a warning if it is outside the float range.
- The `run_foundation` aggregate gate does not promote a partial lesson to aggregate `available`.

Key implementation/test commits:
- Code correction: `db8edef212ee00fc18028270f5ccde8d28262c92`
- Numeric regression tests: `b28f620535676a78129d1f89581944616b55ea01`
- Isolated runner gate regression: `e187be5df3e54bcce1d6ee4299dd14096574231a`
- Historical BTC close-series test: `6c5d0f737adac7c606749013f7f30364412fb5ac`
- Test cleanup: `97927a34135c3cf5f98fbfb1f6277618a0c8f06c`

## Historical sample test
The deterministic regression test uses 31 published daily BTC/USD closes for 1–31 May 2021 from the OpenBitcoin historical calendar:
https://openbitcoin.com/price/2021/05

Verified assertions include 30 close-to-close returns, strictly increasing daily timestamps, exact daily spacing, point-in-time cutoff, cumulative return approximately -35.4543%, and sample maximum drawdown approximately 41.2868%. It asserts that no score or trade instruction is produced.

This is a close-series calculation test only. It is not an OHLCV ingestion test, an exchange-feed integration test, a strategy backtest, or evidence of predictive performance. The test uses `min_returns=2` to exercise the calculation; this is not a production calibration.

## Verification — passed
GitHub Actions run: `46371644577`
- Workflow: Storm Genesis Foundation Tests
- Commit tested: `97927a34135c3cf5f98fbfb1f6277618a0c8f06c`
- Result: `completed / success`
- Test command: `python -m pytest tests/test_storm_genesis_foundation.py -q`
- Result: **113 passed in 0.23s**
- The successful run includes the isolated partial-Lesson-3 aggregate-gate regression and the historical BTC close-series test.

The workflow ran against commit `97927a3`, which contains the current Lesson 3 code and tests. The later documentation-only commit does not change the tested source or tests.

## نتیجه نهایی ممیزی درس ۳ — تکمیل و نمره ثبت شد

**وضعیت: COMPLETE_FOR_DEFINED_SCOPE — نمره کیفیت و تکمیل: ۱۰/۱۰**

پنج بخش روبریک هرکدام ۲ امتیاز گرفته‌اند:
1. تعریف محدوده و خروجی‌های الزامی: ۲/۲.
2. بازبینی پیاده‌سازی در محدوده مصوب: ۲/۲.
3. عبور آزمون‌های رگرسیون: ۲/۲.
4. تأیید آرشیوهای تاریخی و walk-forward: ۲/۲.
5. اثبات fail-closed در پایین‌دست و نبود اثر معاملاتی: ۲/۲.

در محدوده مصوب درس ۳، اطلاعات لازم کامل، باگ مسدودکننده شناخته‌شده صفر، مانع باز صفر و آزمون‌های CI موفق‌اند. توسعه پوشش به نمادها یا بازه‌های زمانی بیشتر به‌عنوان بهبود اختیاری ثبت شده و مانع نمره یا عبور به درس ۴ نیست.

نمره در `backend/learning/storm_genesis_lesson_grade_registry.json` ثبت شده و توسط `backend/learning/storm_genesis_curriculum_grading.py` به خروجی موتور متصل است. نمرهٔ کیفیت درس با `genesis_score` بازار، احتمال سود یا جهت صعود/ریزش تفاوت دارد؛ هیچ‌کدام از این موارد با نمره درس فعال نشده‌اند.


## Safety boundary
Lesson 3 is a descriptive historical-risk component only. It does not account for trading costs, funding, slippage, liquidity impact or execution. It does not generate a directional signal, score, or trade instruction. Genesis remains **SHADOW_ONLY / NOT TRADE-READY**; this audit does not authorize live trading.


## Downstream fail-closed verification — passed
The consensus adapter passes the Lesson 1–5 result through without rewriting Lesson 3's status. The Lesson 25 evidence aggregator records `partial` Lesson 3 as partial (not available) and excludes it from the risk-domain available coverage. The Lesson 30 coordinator includes Lesson 3 in `unavailable_lessons` and blocks its integration gate. The Lesson 35 and Lesson 40 coordinators also treat partial upstream evidence as incomplete and abstain.

Regression coverage added:
- `test_partial_lesson_3_is_excluded_from_lesson25_risk_domain_coverage`
- `test_partial_lesson_3_blocks_lesson30_integration_gate`
- `test_partial_lesson_3_stays_blocked_through_full_genesis_coordinators`

Commit: `97006a7ba0e1d0450cc30c08fa83c26169fbb3a3` (two targeted tests), followed by `38effff9417d7c860ab16069aa8f1a90253cdfa7` (full-pipeline regression).

GitHub Actions run: `46371957326`
- Workflow: Storm Genesis Tests
- Commit tested: `38effff9417d7c860ab16069aa8f1a90253cdfa7`
- Result: `completed / success`
- Result line: **388 passed in 0.97s**

The earlier dedicated foundation run `46371644577` also passed **113 tests**, including the historical BTC close-series regression and foundation-level aggregate gate test.

## Historical OHLCV status update
The previous blocker above was superseded by the verified archive run recorded below. The May 2021 Binance Spot BTCUSDT daily archive and its checksum were downloaded and validated in CI. Do not treat this single-month sample as coverage of multiple market regimes.


## اصل قطعی کاربر دربارهٔ منابع داده
تا پایان ساخت و ممیزی کل Genesis، تمام بررسی‌ها و تست‌های درس ۳ و سایر درس‌ها فقط با تاریخچهٔ واقعی/آرشیوشده و fixtureهای برچسب‌خورده انجام می‌شود. هیچ اتصال زنده، API جاری، WebSocket، stream یا polling در مرحلهٔ فعلی اجرا یا اضافه نمی‌شود. درگاه زنده به بعد از تکمیل پروژه و فعال‌سازی برنامه موکول است. برای ادامهٔ همین درس، مرحلهٔ بعدی دریافت آرشیو تاریخی OHLCV بایننس و تست آن در مسیر normalizer و runner است؛ این کار اتصال زنده محسوب نمی‌شود. مرجع الزام سراسری: `docs/storm_genesis/DATA_SOURCE_POLICY_FA.md`.


## Exchange-origin historical OHLCV verification — passed
A full historical Binance Spot BTCUSDT daily archive for May 2021 was downloaded in the dedicated GitHub Actions job from the official public archive:
`BTCUSDT-1d-2021-05.zip`

The workflow also downloaded the archive's companion `.CHECKSUM` file and verified it using `sha256sum -c`; the log reported:
`BTCUSDT-1d-2021-05.zip: OK`

The regression test reads the 12-column Spot kline CSV from the ZIP (without fabricating fields), maps OHLC, base volume, quote volume, trade count and taker-buy base volume, then:
- verifies exactly 31 daily rows covering 2021-05-01 through 2021-05-31;
- normalizes Binance's inclusive close timestamp to the engine's exclusive close boundary;
- verifies all 31 bars accepted, no gaps, and no malformed/invalid OHLCV rows;
- passes the same historical bars through `run_foundation`;
- confirms Lesson 3 returns 30 returns with verified spacing and point-in-time cutoff;
- confirms score remains null and real orders remain disabled.

GitHub Actions verification:
- Run: `46372437278`
- Commit: `c6a97653d5480d1e18bcb9e05f4a0fe1d5055d69`
- Result: `completed / success`
- Dedicated foundation suite: **114 passed in 0.28s**
- Archive download and checksum step: **success**
- Full Genesis suite on source/test commit `b0a9b2d266c0a82e960129f7bb3219536810ae9b`: `completed / success`.

This is now an exchange-origin **historical OHLCV** integration regression. It is not a strategy backtest, a prediction-quality evaluation, or a live-feed test. No live API, WebSocket or polling is used by this work.


## Sample-size and confidence sensitivity regressions — added
A separate deterministic test module, `tests/test_storm_genesis_lesson3_sensitivity.py`, now checks:
- availability against explicit minimum-return thresholds using the same chronological historical sample;
- that raising the required sample threshold blocks the status from becoming available, while descriptive metrics remain inspectable;
- confidence-level changes are applied to the same unchanged sample;
- a timestamp later than the observation cutoff is rejected as invalid data;
- score and trade instruction remain null in every case.

The first CI attempts exposed incorrect test assumptions and these were corrected against the actual API contract. The latest dedicated CI run passed. These tests do not modify the risk formula or establish predictive validity.

## Multi-regime historical OHLCV verification — passed
The dedicated Foundation workflow now downloads four fixed Binance Spot BTCUSDT daily archives and verifies each companion SHA-256 checksum before tests:
- May 2021 — sharp selloff sample already used in the initial OHLCV regression.
- March 2020 — COVID-era crash window.
- June 2022 — bear-market window.
- March 2024 — bull-market window.

For the additional three windows, parametrized tests read the actual 12-column archived kline rows, verify expected calendar row counts and daily timestamp spacing, normalize the inclusive close-time semantics, reject gaps/malformed/invalid OHLCV, and pass the same bars through `run_foundation`. Lesson 3 must report the expected return sample count, verified spacing and point-in-time cutoff, with score and trade instruction null; Genesis aggregate score remains null and real orders disabled.

GitHub Actions:
- Foundation run: `46373056504`
- Tested workflow commit: `7051eb4b24a14dccd0a5bd68ef257fd1fc3e93f6`
- Result: `completed / success`
- Result: **123 passed in 0.25s**
- All four archive checksum lines reported `OK`.
- Full Genesis run for test commit `e9a447b9be8576fd79581b826d80b1d28cec529d`: `completed / success`.

This validates ingestion and descriptive risk calculation on four historical monthly windows. It is not a multi-year walk-forward, strategy backtest, predictive-performance study, or live-data integration.


## Independent hand-calculated risk fixtures — passed
Added deterministic, independently calculated regression cases to `tests/test_storm_genesis_lesson3_sensitivity.py`:
- A fixed five-close series with returns `[-10%, +5%, -20%, +10%]`, checked against expected mean return (-3.75%), cumulative return (-16.84%), maximum drawdown (24.4%), downside deviation (sqrt(0.0125)), interpolated 75% historical VaR (12.5%), and fractional-tail CVaR (20%).
- A flat-price series, verifying zero mean, sample volatility, downside deviation, drawdown, VaR and CVaR.
- Both cases assert that no score or trade instruction is emitted.

Verification:
- Foundation workflow run: `46373166426`
- Commit tested: `7c4b8677931652fa7844d9a86104cad9d487abbf`
- Result: `completed / success`
- **125 passed in 0.31s**
- All four Binance archive checksum checks: `OK`
- Full Genesis workflow run `46373166393`: `completed / success`

The hand-calculated fixtures validate arithmetic and tail aggregation only; they do not calibrate VaR/CVaR for trading decisions or establish out-of-sample performance.


## Expanding-window historical walk-forward integrity — passed
Added `tests/test_storm_genesis_lesson3_walk_forward.py`. It reads six consecutive Binance Spot BTCUSDT daily archives for January–June 2024 (182 daily OHLCV rows), each downloaded from the fixed historical archive and verified against its companion SHA-256 checksum in CI.

The test runs four expanding-prefix folds:
- 60 training candles → next 30 daily returns held out.
- 90 training candles → next 30 returns held out.
- 120 training candles → next 30 returns held out.
- 150 training candles → next 30 returns held out.

For every fold, only the chronological training prefix is passed to `analyze_return_risk`. The test asserts exact return sample size, strictly increasing daily spacing, point-in-time cutoff before the first holdout candle, and null score/trade instruction. Holdout returns are calculated separately after the risk estimate and are never fed back into it. A second regression mutates only bars after an earlier cutoff and confirms that the earlier fold's risk outputs remain unchanged.

Verification:
- Foundation workflow run: `46373429173`
- Workflow commit: `60fbde67420f36617aade187967a68fff6826df6`
- Result: `completed / success`
- **127 passed in 0.36s**
- All 10 archive checksum verifications in this job reported `OK` (four regime archives plus six consecutive walk-forward months; March 2024 is intentionally downloaded in both workflow groups).
- Walk-forward test code commit: `20dca419c3575a7f4878f5d1b20cbbf2a67eb7f4`.

Scope limitation: this is a chronological data-boundary and descriptive-risk-input walk-forward integrity test. It does not evaluate a strategy, generate forecasts, tune thresholds, establish predictive edge, or authorize trading. The 2024 six-month span is a limited sample and must be extended across more years, symbols and timeframes before making broader stability claims.


## Three-year historical expanding-window walk-forward — passed
Added `tests/test_storm_genesis_lesson3_multiyear.py` and extended the Foundation CI workflow to retrieve 36 consecutive monthly BTCUSDT Spot daily archives covering 2022-01 through 2024-12. Every ZIP is paired with Binance's official `.CHECKSUM` file and verified with `sha256sum -c` before tests.

Archive-level assertions:
- Exactly 36 monthly files and the expected calendar row count in every month.
- 1,096 daily candles in chronological order (including leap day 2024).
- No duplicate timestamps and no missing/irregular daily intervals.
- Raw archive rows are read directly; no missing observations are filled or synthesized.

Four expanding historical training folds were tested (365, 545, 725 and 905 candles), each followed by a separate 90-return holdout window. For every fold the risk calculation receives only the training prefix, requires at least 100 returns, verifies timestamp order/spacing and point-in-time cutoff, and emits no score or trade instruction. Holdout returns are computed separately and are never passed into the risk calculation. A separate future-mutation regression changes all prices after a historical cutoff and verifies that the earlier fold's risk metrics remain identical.

Verification:
- Foundation run: `46373835749`
- Workflow commit: `ecae64f9037a72d7adc53d4605796955dbbcf292`
- Result: `completed / success`
- **129 passed in 0.41s**
- **46 archive checksum verifications reported OK** across the complete job (the prior regime and six-month walk-forward archives plus the 36-month 2022–2024 set).
- Multi-year test code commit: `bc618031a39dd7cfac84561bf0ddec99635af481`.

This materially expands chronological integrity coverage but remains a single-symbol, daily-timeframe, three-calendar-year descriptive risk audit. It is not a strategy backtest, forecast evaluation, profitability test, or evidence of a predictive edge. Multi-symbol and intraday-timeframe historical coverage remains open. The Lesson 3 audit therefore remains open.


## Cross-symbol three-year historical walk-forward — passed

The three-year Binance Spot daily-history suite now covers **both BTCUSDT and ETHUSDT** for every month from January 2022 through December 2024. The tests read the source archive rows directly, require the expected calendar row count for each month, verify 1,096 observations per symbol (including leap day 2024), reject duplicate or irregular daily timestamps, and never fill missing bars.

For each symbol, four expanding training prefixes (365, 545, 725 and 905 candles) are evaluated separately from the next 90-return holdout window. The held-out returns are calculated after the risk estimate and are not supplied to it. A future-mutation check changes all values beyond an earlier cutoff and confirms that the historical risk result from the prefix remains invariant.

### Timestamp-boundary correction

The return-risk API's timestamp contract is now explicit: each timestamp represents **when the corresponding close became observable**, not the candle's opening time. For Binance daily klines, the source close timestamp is inclusive; the historical tests convert it to the canonical exclusive close boundary by adding 1 ms. The observation cutoff is set to that final close boundary, and the result reports `timestamp_semantics=price_observation_time_ms`. The six-month and three-year walk-forward tests now use these close-observation timestamps consistently.

Implementation and test commit: `bffd192b4e76f8d2a8adc09cb7dc5bed9d991548`.

### Verification

- Foundation run: `46374853138` — `completed / success`.
- Dedicated Foundation suite: **135 passed in 0.34s**.
- Archive checksums: **82 verified OK** (46 BTCUSDT archive instances and 36 ETHUSDT monthly archives).
- Full Genesis unit run: `46374853010` — `completed / success`, **388 passed, 4 skipped in 1.17s**. The four skips are data-archive-dependent tests not supplied by that separate unit-test job; the dedicated Foundation job ran the historical archive suite.
- ZIP audit run: `46374852900` — `completed / success`.

This confirms two-symbol, three-year, daily historical data-boundary and descriptive-risk integrity. It still does **not** test a trading strategy, forecast direction, profitability, or predictive edge. Intraday and additional-symbol coverage remain open.

## Directional-score separation requirement — recorded

Lesson 3 remains a **risk-only** component. It must not be repurposed as a bullish/bearish score. The directional scoring layer, when audited later in the Genesis architecture, must keep separate outputs for bullish evidence, bearish evidence and neutral/indeterminate conditions; keep risk metrics independent from directional strength; identify the evaluation horizon and supporting evidence; and return `UNKNOWN` / `ABSTAIN` when evidence is inadequate or materially contradictory. A risk score must never be presented as a price-direction score.

No directional score is implemented by this Lesson 3 change. `genesis_score` remains null, `trade_instruction` remains null, and Genesis remains **SHADOW_ONLY / NOT TRADE-READY**.

## Remaining Lesson 3 work

1. Continue independent edge-case review for timestamp misuse, confidence boundaries, tail-mass interpolation, extreme finite inputs and malformed types.
2. Expand only with checksum-verified historical sources; consider intraday intervals and more symbols after assessing archive reliability and test cost.
3. Re-verify the fail-closed path through downstream lessons whenever source behavior changes.
4. Keep strategy-performance, directional-prediction and calibration claims out of this descriptive-risk audit. No live gateway or real-order path is to be introduced during this phase.


## Return-risk edge regressions — passed

The Lesson 3 sensitivity suite was extended to verify:
- Fractional CVaR tail mass where the tail contains one full worst observation plus a fractional share of the next observation.
- Linear-interpolated historical VaR for that same deterministic sample (expected 11% at the selected 70% confidence level).
- Rejection of invalid confidence boundaries, boolean confidence, invalid minimum sample sizes and boolean minimums.
- Rejection of boolean timestamps, duplicate timestamps, reversed timestamps and irregular gaps.
- Rejection of price ratios that overflow or underflow floating-point range.
- Correct `insufficient_data` behavior when only one close and therefore zero returns are supplied.
- Continued null score and trade-instruction outputs for the risk-only component.

Two test-fixture assumptions were corrected during CI iteration: the historical VaR expectation was aligned with the implementation's linear interpolation, and the irregular-gap fixture was kept within the point-in-time cutoff so it isolates the spacing failure rather than triggering an earlier timestamp/cutoff error. No risk formula was changed by these fixture corrections.

### Final verification for this revision

- Source/test commit: `61aeaad387f7b242efdac69ef2d3b09fbd54c954`.
- Foundation run: `46375272952` — `completed / success`, **145 passed in 0.34s**.
- Binance archive checksums: **82 reported OK** (46 BTCUSDT and 36 ETHUSDT archives).
- Full Genesis run: `46375272932` — `completed / success`, **388 passed, 4 skipped in 1.01s**.
- ZIP audit: `46375272969` — `completed / success`; extracted-source artifact uploaded successfully.

The four skips are in the separate full Genesis unit workflow, which does not inject the historical archive paths. The dedicated Foundation workflow ran all archive-dependent tests against the verified archives.

Lesson 3 remains open: these checks validate historical calculations, input quality, chronology and risk-only output behavior, not directional prediction or a profitable trading strategy.


## Empty and single-observation status semantics — passed

The no-return path now avoids overstating time-integrity evidence:
- One valid close has a verified timestamp order and valid point-in-time cutoff, but reports `timestamp_spacing_verified=false` because no interval pair exists.
- An empty close series reports `timestamp_order_verified=false`, `timestamp_spacing_verified=false` and `point_in_time_verified=false`.
- Direct risk analysis rejects boolean close values as invalid data.

Verification:
- Source/test commit: `322fcfe8f3e28084157a3862e5c4019ddea0270d`.
- Foundation run: `46375629408` — `completed / success`, **147 passed in 0.33s**.
- Official archive checksums: **82 OK** (46 BTCUSDT and 36 ETHUSDT).
- Full Genesis run: `46375629472` — `completed / success`, **388 passed, 4 skipped in 1.02s**.
- ZIP audit run: `46375629491` — `completed / success`.

This is a reporting-integrity correction only; it does not create a directional signal or alter the risk formula. Lesson 3 remains open for further multi-timeframe historical checks and end-to-end downstream verification.


## Hourly historical OHLCV coverage — passed

The Foundation workflow now also downloads and verifies four official Binance Spot hourly archive files:
- BTCUSDT 1h — June 2022 (bear-market regime).
- BTCUSDT 1h — March 2024 (bull-market regime).
- ETHUSDT 1h — June 2022.
- ETHUSDT 1h — March 2024.

Every ZIP is checked against its companion official .CHECKSUM before the tests read the CSV. Each month must contain exactly 24 candles per calendar day; each row must have the expected 12 kline columns; timestamps must have exact hourly spacing; and no duplicated timestamps, gaps, malformed OHLCV or rejected rows are accepted. The archived inclusive Binance close timestamp is converted to the exclusive close-observation boundary, then the unchanged bars pass through run_foundation.

For all four symbol/regime cases:
- Normalization status is available.
- Expected monthly hourly candle count is present, with zero gaps and zero rejected fields.
- Lesson 3 returns the expected bar_count - 1 observations.
- timestamp_semantics=price_observation_time_ms, timestamp spacing and point-in-time checks pass.
- Risk score and trade instruction remain null; Genesis 1–10 score remains null and real orders remain disabled.

### Verification

- Source/test commit: 9e9d61920615d2321b9b08baab47cbaa4bd74cc5.
- Foundation run: 46375913825 — completed / success, 151 passed in 0.52s.
- Verified official checksum lines in that job: 86 OK (48 BTCUSDT archive instances and 38 ETHUSDT archive instances; includes daily and hourly archive cases).
- Full Genesis unit run: 46375913835 — completed / success, 388 passed, 4 skipped in 0.99s.
- ZIP audit run: 46375913834 — completed / success; extracted-source artifact finalized and uploaded.

This is limited hourly ingestion/risk-input integrity testing across two symbols and two monthly regimes. It is not exhaustive intraday coverage, a multi-year hourly walk-forward, a strategy backtest, a forecast, or evidence of predictive edge. Additional timeframes and wider hourly history remain open.

## Directional scoring remains separate from Lesson 3

The user's requirement that an asset evaluation explicitly identify bullish versus bearish direction is recorded as an architecture requirement, not a feature implemented here. The future directional layer must expose independent bullish and bearish evidence, neutral/unknown or abstain states, an explicit horizon and supporting evidence; risk must stay a separate dimension. Lesson 3 remains historical risk-only and cannot be used as a proxy for expected price direction.


## Two-month hourly expanding walk-forward — passed

A consecutive hourly walk-forward test was added for both BTCUSDT and ETHUSDT using the official May–June 2022 Spot archives:
- 61 consecutive calendar days and **1,464 hourly candles per symbol**.
- Exact one-hour opening and close-observation timestamp spacing is required across the month boundary.
- Three expanding training prefixes: **360, 720 and 1,080 candles**.
- Each training prefix is followed by a separate **168-return (seven-day) holdout**. Holdout values are calculated separately and never passed to the risk estimator.
- Every fold uses the exclusive close-observation boundary as its point-in-time cutoff, reports the expected sample count and keeps score/trade instruction null.
- A future-mutation regression changes only observations after the 720-candle cutoff and verifies that the prefix-only risk outputs are unchanged.

New verified archives were added for May 2022 BTCUSDT and ETHUSDT 1h. The June 2022 archives are reused from the existing two-symbol hourly ingestion test.

### Verification

- Source/test commit: `87e391dbcaabe8f8492bf9cd9b00e344a1442b5e`.
- Foundation run: `46376338316` — `completed / success`, **153 passed in 0.36s**.
- Official archive checksums: **88 OK** (49 BTCUSDT and 39 ETHUSDT archive instances, including daily plus hourly history).
- Full Genesis unit run: `46376338395` — `completed / success`, **388 passed, 4 skipped in 0.99s**.
- ZIP audit run: `46376338274` — `completed / success`.

This establishes two-symbol hourly ingestion and a limited two-month hourly walk-forward integrity check. It does not establish hourly predictive performance or strategy profitability, and it does not replace longer historical hourly testing across more regimes.


## Invalid-data fail-closed propagation — passed

In addition to the previously covered partial Lesson 3 condition, an end-to-end regression now supplies otherwise valid hourly candles with a deliberate timestamp gap. The normalizer preserves the observed gap without filling it; Lesson 3 returns `invalid_data` with `timestamps_must_match_expected_interval`. The full Genesis chain then:
- Marks Lesson 3 unavailable for consensus coverage and excludes it from available risk-domain evidence.
- Blocks the Lesson 30 integration gate.
- Keeps Lessons 35 and 40 at `ABSTAIN` / not vote-ready.
- Keeps Genesis score null, verdict UNKNOWN and real orders disabled.

No missing bar is synthesized and no risk or directional score is manufactured.

Verification:
- Regression commit: `caa23cb8cbcfcd37d742086d71c80a90e868240f`.
- Full Genesis run: `46376608478` — `completed / success`, **389 passed, 4 skipped in 1.01s**.
- ZIP audit run: `46376608503` — `completed / success`.

This confirms both partial and invalid-data failure paths are fail-closed through the downstream coordinators.


## 15-minute historical OHLCV and expanding walk-forward — passed

The 15-minute archive suite now covers BTCUSDT and ETHUSDT in two separated monthly regimes:
- June 2022 (bear-market regime).
- March 2024 (bull-market regime).

Each archive is verified against its official Binance checksum, checked for the exact calendar row count (96 bars per day), the expected 12 kline columns, exact 15-minute spacing, and duplicate timestamps. All four monthly datasets pass the existing normalizer and Lesson 3 risk path with complete status, zero gaps/rejected fields and the exclusive close-observation boundary.

A separate consecutive May–June 2022 test runs a two-symbol expanding walk-forward:
- **5,856 15-minute candles per symbol** across 61 calendar days.
- Training prefixes: **1,344, 2,688 and 4,032 candles**.
- Each fold has a disjoint **672-return (seven-day) holdout**.
- The risk function receives only the chronological training prefix and its close-observation timestamps; holdout returns are computed separately.
- Mutating observations after the 2,688-candle cutoff leaves all tested prefix risk metrics unchanged.

### Verification

- 15-minute test and archive workflow commit: `a89f7d8e14c6c36ecde45e0dbfcc0bd35b9b9dce`.
- CI invocation fix (added the 15-minute test module to the pytest command): `2feceb7437292841475b7c017e045fe258113fb3`.
- Foundation run: `46377014625` — `completed / success`, **159 passed in 1.04s**.
- Official archive checksums: **94 OK** (52 BTCUSDT and 42 ETHUSDT archive instances across daily, hourly and 15-minute data).
- Full Genesis unit run: `46376848374` — `completed / success`, **389 passed, 4 skipped in 0.56s**.
- ZIP audit run: `46376848387` — `completed / success`.

Scope remains historical ingestion, chronological walk-forward isolation, and descriptive risk integrity. The test suite is not a strategy backtest and does not establish directional predictive accuracy, an edge, or profitability. Genesis remains SHADOW_ONLY / NOT TRADE-READY.


## Observation-interval metadata — passed

The daily, hourly and 15-minute walk-forward tests now explicitly assert that the risk result preserves the exact `expected_interval_ms` supplied by its historical candles. This prevents a downstream caller from silently treating a 15-minute risk estimate as hourly or daily risk. No annualization or cross-timeframe normalization is currently applied.
- Test commit: `007713d6f8adaf3b3696dfbe13ef2eb8a4c4c6c6`.
- Foundation run: `46377425033` — `completed / success`, **159 passed in 1.00s**.
- Archive verification: **94 checksums OK** (52 BTCUSDT and 42 ETHUSDT).


## Long-compounding precision boundary — corrected and passed

A long sequence of 4,000 close-to-close returns of approximately -1% can leave every price finite and strictly positive while the floating-point representation rounds cumulative return and maximum drawdown to exactly -100% / 100%. Those displayed boundary values would imply total loss even though the final close remains above zero.

Lesson 3 now emits explicit numeric warnings:
- `cumulative_return_rounds_to_total_loss`
- `max_drawdown_rounds_to_full_loss`

The risk status becomes `partial` whenever these precision boundaries occur, preventing the rounded figures from being treated as complete risk evidence. The calculation is not reinterpreted as a genuine zero-price event.

Verification:
- Source/test commit: `d02db99962512c1a947f36d41906753b1835a363`.
- Foundation run: `46377740040` — `completed / success`, **160 passed in 0.63s**.
- Full Genesis run: `46377740044` — `completed / success`, **389 passed, 4 skipped in 0.63s**.
- ZIP audit run: `46377739965` — `completed / success`.
- Archive checksums in Foundation CI: **94 OK** (52 BTCUSDT and 42 ETHUSDT).



## Full-pipeline precision-boundary regression — passed

The long-compounding precision edge is now tested through the actual Genesis runner, not only as a direct Lesson 3 unit test. A historical 4,001-candle series with positive closes produces the precision warnings and a `partial` Lesson 3 status. The result is then confirmed to:
- Remain partial in the Lesson 25 evidence coverage and be excluded from available risk evidence.
- Block the Lesson 30 integration gate.
- Keep Lessons 35 and 40 not-ready and at `ABSTAIN`.
- Keep `genesis_score=null`, verdict `UNKNOWN`, and real orders disabled.

Verification:
- Full-runner regression commit: `16de82ed3204d21f07d80490a70dde5993af641f`.
- Full Genesis run: `46377970733` — `completed / success`, **390 passed, 4 skipped in 1.19s**.
- ZIP audit: `46377970725` — `completed / success`.


# گزارش پایه مرحله ۱ — تثبیت نسخه مبنا و نقشه وابستگی‌ها (Storm Signal)

> **توجه (بایگانی تاریخی):** این گزارش وضعیت نسخه مبنا در تاریخ `2026-12-18` را ثبت می‌کند و پیش از حذف کامل Firebase/AI و ارتقا به نسخه `1.1.0` نوشته شده است. برای وضعیت قطعی و به‌روز تمام مراحل ۰ تا ۱۴ به `docs/audit/ULTRA_50X_FINAL_AUDIT_REPORT.md` مراجعه کنید.

> **ماهیت این مرحله:** ممیزی و مستندسازی نسخه مبنا فقط (Audit-Only). در این مرحله هیچ فایل کد Kotlin، Gradle، منابع یا CI تغییر داده نشده است.

---

## ۱. شناسنامه نسخه مبنا و محدودیت‌های محیط

| مورد | وضعیت / مقدار ثبت‌شده |
| :--- | :--- |
| **تاریخ ممیزی** | 2026-12-18 |
| **مخزن هدف** | `saeidroo/Tr` (شاخه ادغام مدنظر: `integration/storm-signal-precision-ui`) |
| **وضعیت Git محلی** | **ناموجود** — مسیر `/app/applet` دارای دایرکتوری `.git` نیست (`NO_GIT_REPO`)؛ بنابراین استخراج Baseline Commit SHA و ایجاد/بررسی شاخه‌های Git از داخل کانتینر بدون مخزن و احراز هویت ممکن نبود. |
| **دسترسی به Remote** | ناموفق — `git ls-remote https://github.com/saeidroo/Tr` خطای نبود نام کاربری/اعتبارنامه برمی‌گرداند. |
| **JDK محیط اجرا** | OpenJDK Temurin `21.0.13.1` LTS |
| **تنظیمات ساخت** | AGP `9.1.1` · Kotlin `2.4.21` · KSP `2.3.14` · Compose BOM `2024.09.00` · Room `2.7.0` (Schema v3) · OkHttp `4.10.0` · Firebase BOM `35.1.0` · Robolectric `4.16.1` |
| **SDK** | `compileSdk = 36` (minor 1) · `targetSdk = 36` · `minSdk = 24` |
| **شناسه اپلیکیشن** | `com.aistudio.stormsignal.kxtrqm` · `app_name = "Storm Signal"` |
| **مجوزهای Manifest** | فقط `INTERNET` و `ACCESS_NETWORK_STATE` (بدون مجوز حساس یا دسترسی ترید) |
| **فایل‌های تغییریافته قبل از ممیزی** | `.github/workflows/android-ci.yml`, `app/build.gradle.kts`, `MarketDataRepository.kt`, `StormRadarEngine.kt`, `TriBrainConsensusEngine.kt`, `StormViewModel.kt` |

---

## ۲. وضعیت فعلی بیلد و تست‌ها (اجراشده روی نسخه فعلی)

| دستور اجراشده | نتیجه | زمان / جزئیات |
| :--- | :--- | :--- |
| `./gradlew :app:compileDebugKotlin --console=plain` | **PASS** | `BUILD SUCCESSFUL in 27s` — دارای **۲ هشدار Kotlin** در `TriBrainConsensusEngine.kt:330` و `:337` (safe call غیرضروری روی گیرنده non-null: `MarketTrendPulse` و `TimeframeAlignment`). |
| `./gradlew :app:testDebugUnitTest --console=plain` | **PASS** | `BUILD SUCCESSFUL in 1m 8s` — **۴۳ تست: ۴۲ قبول، ۰ خطا، ۰ شکست، ۱ ردشده (Skipped)**. |
| `./gradlew :app:assembleDebug --console=plain` | **FAIL (CRITICAL)** | شکست در تسک `:app:validateSigningDebug` با خطای `Keystore file '/app/applet/app/${rootDir}/debug.keystore' not found for signing config 'debugConfig'.` (به‌دلیل escape شدن `\${rootDir}` در `app/build.gradle.kts:33` و `:40`). |

### تفکیک دقیق نتایج `testDebugUnitTest`

| کلاس تست | تعداد کل | قبول | شکست | خطا | Skipped | زمان (ثانیه) |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: |
| `ExampleRobolectricTest` | 1 | 1 | 0 | 0 | 0 | 14.245 |
| `ExampleUnitTest` | 1 | 1 | 0 | 0 | 0 | 0.001 |
| `HistoricalAccuracyBenchmarkTest` | 3 | 2 | 0 | 0 | 1 | 27.137 |
| `StormPhase3To9UnitTest` | 17 | 17 | 0 | 0 | 0 | 0.400 |
| `StormRobolectricSuiteTest` | 10 | 10 | 0 | 0 | 0 | 6.594 |
| `StormSignalEnginesTest` | 11 | 11 | 0 | 0 | 0 | 0.064 |
| **مجموع** | **43** | **42** | **0** | **0** | **1** | **48.441** |

- تست `ExampleInstrumentedTest` در `app/src/androidTest/` (۱ تست) به‌دلیل نبود امولاتور و ADB در محیط کانتینر اجرا نشده است.
- تست Skip‌شده در `HistoricalAccuracyBenchmarkTest` بنچمارک زنده متصل به صرافی است که با `-DrunLiveBenchmarks=true` فعال می‌شود.

---

## ۳. فهرست کامل ساختار پروژه و کلاس‌ها

### ۳.۱. کدهای اصلی (`app/src/main/java/com/example/` — ۲۸ فایل Kotlin)

| لایه | فایل | کلاس‌ها / آبجکت‌های اصلی | اندازه (خط) |
| :--- | :--- | :--- | :---: |
| **Entry / UI Shell** | `MainActivity.kt` | `MainActivity`, `StormTab` (private), `StormSignalApp` | 297 |
| **AI & AppCheck** | `data/ai/AppCheckInit.kt` | `configureAppCheck()` | 70 |
| | `data/ai/GeminiDeepAuditService.kt` | `DeepAuditUiState` (sealed), `GeminiDeepAuditService` | 290 |
| **Local DB** | `data/local/StormDatabase.kt` | `ModelBlobEntity`, `ModelBackupEntity`, `TrainingCheckpointEntity`, `RadarEpisodeEntity`, `SignalHistoryEntity`, `StormDao`, `StormDatabase` (v3, `MIGRATION_1_2`, `MIGRATION_2_3`) | 312 |
| | `data/local/ModelJsonSerializer.kt` | `ModelJsonSerializer` (سریال‌سازی JSON + SHA-256) | 484 |
| **Network Data** | `data/network/MarketDataRepository.kt` | `MarketDataRepository`, `CandlesFetchException`, `ExchangeCatalogAudit` | **1892** |
| **Domain Models** | `domain/model/MarketModels.kt` | ۴۴ کلاس/enum دامنه (`Candle`, `DataContract`, `CandleBatch`, `MarketTicker`, `MarketSearchResult`, `GlanceAsset`, `ExchangeHealth`, `NewsItem`, `NewsSnapshot`, `TimeframeAlignment`, `OrderBlock`, `FairValueGap`, `TradePlan`, `SubEngineResult`, `IchimokuSnapshot`, `PriceActionSnapshot`, `TechnicalBrainResult`, `GenesisLessonSpec`, `PreviousDayCandleSummary`, `GenesisLesson`, `GenesisDomainSummary`, `Genesis64Result`, `LogisticWeights`, `CalibrationConfig`, `HistoricalRegimeStat`, `HistoricalMetrics`, `HistoricalModelState`, `HistoricalBrainResult`, `RadarFeatureLift`, `RadarMetrics`, `RadarModelState`, `FutureProjectionPoint`, `RadarBucket`, `OpportunityLifecycle`, `GenesisApprovalStatus`, `GenesisCandidateAudit`, `RadarCandidate`, `MarketTrendPulse`, `RadarEpisode`, `BacktestTrade`, `BacktestResult`, `UnifiedConsensus`, `ForecastScenario`, `AnalogMatchSummary`, `MasterMarketForecast`, `UnifiedAnalysisResult`, `TrainingProgress`) | **709** |
| **Domain Engines** | `domain/engine/IndicatorMath.kt` | `IndicatorMath` | 512 |
| | `domain/engine/PriceActionIchimokuAnalyzer.kt` | `PriceActionIchimokuAnalyzer` | 444 |
| | `domain/engine/TechnicalBrainEngine.kt` | `TechnicalBrainEngine` (۱۶ موتور + ۵ ستون + MTF + Backtest) | **1187** |
| | `domain/engine/GenesisLessonRegistry.kt` | `GenesisLessonRegistry` (۶۴ درس در ۸ دامنه), `PreviousDayCandleAnalyzer` | 262 |
| | `domain/engine/Genesis64Engine.kt` | `Genesis64Engine` | 457 |
| | `domain/engine/HistoricalBrainEngine.kt` | `HistoricalBrainEngine` (۱۲ ویژگی + ۲۷ رژیم + Walk-Forward) | **856** |
| | `domain/engine/RadarLearningEngine.kt` | `RadarLearningEngine` (۱۰ ویژگی + خودآموزی) | **832** |
| | `domain/engine/MarketTrendEngine.kt` | `MarketTrendEngine` | 145 |
| | `domain/engine/StormRadarEngine.kt` | `StormRadarEngine`, `FailedRadarSymbol`, `RadarScanOutput` | **818** |
| | `domain/engine/TriBrainConsensusEngine.kt` | `TriBrainConsensusEngine` | 480 |
| | `domain/engine/MasterMarketForecastEngine.kt` | `MasterMarketForecastEngine` (پیش‌بینی کربن + k-NN Analogs) | 457 |
| **ViewModel** | `ui/StormViewModel.kt` | `StormViewModel`, `StormUiState` | **1250** |
| **UI Components** | `ui/components/StormComponents.kt` | `StormNeonBackdrop`, `StormCard`, `SectionHeader`, `DirectionPill`, `NeonColorPill`, `MetricBadge`, `ScoreProgressBar`, `NeonTable*`, `StormCandlestickChart`, `StormRadarCanvas` | **1228** |
| | `ui/components/CarbonForecastCards.kt` | `CarbonMasterForecastCard`, `PriceActionIchimokuCard`, `CompactCarbonForecastStrip` | 522 |
| **UI Screens** | `ui/screens/DashboardScreen.kt` | `DashboardScreen`, `GlanceAssetCard` | 607 |
| | `ui/screens/AnalyzeScreen.kt` | `AnalyzeScreen`, `MtfAlignmentTile` | **1050** |
| | `ui/screens/RadarScreen.kt` | `RadarScreen`, `RadarTrackingCard`, `RadarCandidateCard`, `NeonTickerTable` | **896** |
| | `ui/screens/GenesisScreen.kt` | `GenesisScreen`, `GenesisLessonCard` | 320 |
| | `ui/screens/LabToolsScreen.kt` | `LabToolsScreen` | 613 |
| **UI Theme** | `ui/theme/Color.kt` | توکن‌های رنگ Cyber-Carbon Neon | 57 |
| | `ui/theme/Theme.kt` | `StormSignalTheme` (تحمیل `LayoutDirection.Rtl`) | 61 |
| | `ui/theme/Type.kt` | `StormTypography` (`Rubik`, `Vazirmatn`, `JetBrains Mono`) | 131 |

> نکته ماژولاریته: **۱۰ فایل** از سقف پیشنهادی ۵۰۰ خط فراتر رفته‌اند (بزرگ‌ترین‌ها: `MarketDataRepository.kt` با ۱۸۹۲ خط، `StormViewModel.kt` با ۱۲۵۰ خط، `StormComponents.kt` با ۱۲۲۸ خط، `TechnicalBrainEngine.kt` با ۱۱۸۷ خط، `AnalyzeScreen.kt` با ۱۰۵۰ خط).

### ۳.۲. منابع (`app/src/main/res/`)
- **Drawables:** `ic_launcher_background.xml`, `ic_launcher_foreground.xml`, `storm_signal_icon_1797286746403.jpg` (همگی استفاده‌شده)
- **Fonts:** `jetbrains_mono.ttf`, `rubik.ttf`, `vazirmatn.ttf` (همگی در `Type.kt` استفاده‌شده)
- **Values:** `colors.xml`, `strings.xml`, `themes.xml`, `firebase_applet_config.xml` (`recaptcha_site_key` به‌صورت پویا در `AppCheckInit.kt:51` خوانده می‌شود)
- **XML:** `backup_rules.xml`, `data_extraction_rules.xml` (هر دو استفاده‌شده)
- **Mipmap:** آیکون‌های لانچر در تمام چگالی‌ها + `anydpi-v26`

### ۳.۳. تست‌ها (`app/src/test/` و `app/src/androidTest/` — ۷ فایل)
- `StormPhase3To9UnitTest.kt` (۱۷ تست)
- `StormSignalEnginesTest.kt` (۱۱ تست)
- `StormRobolectricSuiteTest.kt` (۱۰ تست)
- `HistoricalAccuracyBenchmarkTest.kt` (۳ تست؛ ۱ تست آنلاین Skip‌شده)
- `ExampleUnitTest.kt` (۱ تست — فایل قالب پیش‌فرض)
- `ExampleRobolectricTest.kt` (۱ تست — فایل قالب پیش‌فرض)
- `ExampleInstrumentedTest.kt` (۱ تست در `androidTest` — فایل قالب پیش‌فرض)

---

## ۴. نقشه وابستگی کلاس‌ها (Dependency Map)

```mermaid
graph TD
    subgraph External["منابع داده عمومی و AI"]
        EX6["6 صرافی: Binance, OKX, KuCoin, Gate, MEXC, Kraken"]
        COM["Yahoo Finance (XAG/XAU) + CoinGecko"]
        NEWS["اخبار و شاخص Fear & Greed"]
        FAI["Firebase AI Logic (gemini-4-hydrogen / 3.5-flash-lite)"]
    end

    subgraph Data["لایه داده"]
        MDR["MarketDataRepository"]
        DB["StormDatabase (Room v3)"]
        SER["ModelJsonSerializer"]
        ACI["AppCheckInit"]
        GDA["GeminiDeepAuditService"]
    end

    subgraph Engines["لایه موتورهای تحلیلی"]
        IM["IndicatorMath"]
        PAI["PriceActionIchimokuAnalyzer"]
        TB["TechnicalBrainEngine"]
        GLR["GenesisLessonRegistry & PreviousDayCandleAnalyzer"]
        G64["Genesis64Engine"]
        HB["HistoricalBrainEngine"]
        RL["RadarLearningEngine"]
        MT["MarketTrendEngine"]
        MMF["MasterMarketForecastEngine"]
        SR["StormRadarEngine"]
        TBC["TriBrainConsensusEngine"]
    end

    subgraph UI["لایه ارائه (MVVM + Compose)"]
        VM["StormViewModel"]
        MA["MainActivity"]
        DS["DashboardScreen"]
        AS["AnalyzeScreen"]
        RS["RadarScreen"]
        GS["GenesisScreen"]
        LS["LabToolsScreen"]
        COMP["StormComponents + CarbonForecastCards"]
    end

    EX6 --> MDR
    COM --> MDR
    NEWS --> MDR
    FAI --> GDA

    TB --> IM
    TB --> PAI
    TB --> MMF
    G64 --> IM
    G64 --> GLR
    HB --> IM
    RL --> IM
    RL --> HB
    MT --> IM
    MT --> SR
    MMF --> IM
    SR --> MDR
    SR --> TB
    SR --> G64
    SR --> HB
    SR --> RL
    SR --> MT
    SR --> IM
    TBC --> TB

    VM --> MDR
    VM --> DB
    VM --> SER
    VM --> GDA
    VM --> SR
    VM --> TB
    VM --> G64
    VM --> HB
    VM --> RL
    VM --> MT
    VM --> TBC
    VM --> MMF

    GDA --> TB
    MA --> ACI
    MA --> VM
    MA --> DS
    MA --> AS
    MA --> RS
    MA --> GS
    MA --> LS
    DS --> COMP
    AS --> COMP
    RS --> COMP
    GS --> COMP
    LS --> COMP
    COMP --> TB
```

### وابستگی‌های عرضی/متقابل مهم (Coupling Alerts)
1. **`TechnicalBrainEngine` → `MasterMarketForecastEngine`**: در `TechnicalBrainEngine.kt:512`، تطبیق الگوی تاریخی `matchHistoricalAnalogs` درون تحلیل تکنیکال فراخوانی می‌شود.
2. **`MarketTrendEngine` → `StormRadarEngine`**: `MarketTrendEngine.kt:27` و `:65` مستقیماً به ثابت‌های `StormRadarEngine.STABLE_OR_PEGGED` و `StormRadarEngine.MAJOR_COINS` وابسته‌اند (ایجاد چرخه مفهومی بین `MarketTrendEngine` و `StormRadarEngine` چون `StormRadarEngine` هم `MarketTrendEngine.compute` را صدا می‌زند).
3. **`StormRadarEngine` → تمام موتورها**: علاوه بر اسکن اولیه، `StormRadarEngine.runLiveScan` و `evaluateCandidate` مستقیماً `TechnicalBrainEngine`، `Genesis64Engine`، `HistoricalBrainEngine` و `RadarLearningEngine` را هماهنگ می‌کنند (هم‌پوشانی با `StormViewModel.analyzeSymbol`).
4. **`RadarLearningEngine` → `HistoricalBrainEngine`**: برای محاسبه `computeBrierScore`, `computeLogLoss`, `computeEce`.
5. **لایه UI → `TechnicalBrainEngine` و `MarketDataRepository`**: چند صفحه و کامپوننت (`DashboardScreen`, `AnalyzeScreen`, `RadarScreen`, `StormComponents`, `CarbonForecastCards`, `GeminiDeepAuditService`) مستقیماً متدهای استاتیک `formatSmartPrice`, `buildFutureProjection`, `normalizeSymbol`, `SUPPORTED_INTERVALS` و `SUPPORTED_SOURCES` را صدا می‌زنند.

---

## ۵. مسیر جریان داده از صرافی تا UI (End-to-End Data Flow)

```text
[1] تحلیل نماد (Analyze Flow)
6 Exchanges / Yahoo / CoinGecko / News & F&G
   └─▶ MarketDataRepository (OkHttp + executeHttpWithRetry + buildAuditedBatch حذف کندل باز)
          ├─▶ primary CandleBatch + DataContract
          ├─▶ MTF CandleBatches (15m / 1h / 4h / 1d / 1w)
          ├─▶ BTC Reference Batch + NewsSnapshot
          └─▶ StormViewModel.analyzeSymbol()
                 ├─▶ TechnicalBrainEngine.analyze()  ──▶ [IndicatorMath, PriceActionIchimokuAnalyzer, MasterMarketForecastEngine.matchHistoricalAnalogs]
                 ├─▶ Genesis64Engine.evaluate()      ──▶ [GenesisLessonRegistry, PreviousDayCandleAnalyzer]
                 ├─▶ HistoricalBrainEngine.evaluate()──▶ (using Room Champion HistoricalModelState)
                 ├─▶ TriBrainConsensusEngine.buildConsensusAndPlan() ──▶ UnifiedConsensus + TradePlan
                 ├─▶ MasterMarketForecastEngine.forecast()
                 ├─▶ TechnicalBrainEngine.runQuickBacktest()
                 ├─▶ Room DB (signal_history + decisionSnapshotJson)
                 └─▶ StateFlow<StormUiState> ──▶ AnalyzeScreen / DashboardScreen / GenesisScreen / GeminiDeepAuditService (Optional 8-axis audit)

[2] رادار طوفان و پیگیری زنده (Radar & Tracking Flow)
6 Exchanges (fetchAllUsdtTickers)
   └─▶ StormRadarEngine.runLiveScan(maxDeepAnalyze = null, batchSize = 32, interBatchDelayMs = 120ms)
          ├─▶ MarketTrendEngine.compute()
          ├─▶ selectMarketTargets() (پوشش کل بازار واجد شرایط)
          ├─▶ Phase 1: primaryBatch (Semaphore(8)) → TechnicalBrainEngine.analyze()
          ├─▶ Phase 2 (اگر worthDeepMtf): دریافت ۴ تایم‌فریم اضافه (15m..1w)
          ├─▶ evaluateCandidate() → RadarLearningEngine.scoreLatest() + HistoricalBrainEngine.evaluate() + evaluateGenesisAudit()
          ├─▶ Room DB (insertRadarEpisodesIfAbsent)
          ├─▶ refreshTrackedCoinsInternal() → RadarLearningEngine.resolveAndSelfLearn()
          └─▶ StateFlow<StormUiState> + Flow<List<RadarEpisode>> ──▶ RadarScreen / DashboardScreen / LabToolsScreen
```

---

## ۶. مسئولیت‌های تکراری و قراردادهای داده متناقض

1. **فهرست تایم‌فریم‌های تکراری (نبود `TimeframeRegistry` واحد):**
   - `MarketDataRepository.SUPPORTED_INTERVALS = ["15m", "1h", "4h", "1d", "1w"]` (`MarketDataRepository.kt:101`)
   - `StormRadarEngine.SUPPORTED_TIMEFRAMES = ["15m", "1h", "4h", "1d", "1w"]` (`StormRadarEngine.kt:51`)
   - لیست inline در `RadarScreen.kt:298-304` (`4h (بهینه)`, `1h`, `15m`, `1d`, `1w`)
2. **فهرست استیبل‌کوین‌های تکراری:**
   - `MarketDataRepository.EXCLUDED_STABLE_BASES` (`MarketDataRepository.kt:114`)
   - `StormRadarEngine.STABLE_OR_PEGGED` (`StormRadarEngine.kt:69`)
3. **هماهنگ‌سازی موازی در دو جا:** `StormViewModel.analyzeSymbol()` و `StormRadarEngine.runLiveScan()`/`evaluateCandidate()` هر دو به‌صورت جداگانه Technical + Genesis + Historical + MTF را ارکستره می‌کنند.
4. **`DataContract` ساختگی در رادار:** در `StormRadarEngine.evaluateGenesisAudit()` (`StormRadarEngine.kt:470-481`) به‌جای پاس دادن `CandleBatch.contract` واقعی، یک `DataContract` ساختگی با `integrityScore = if (closed.size >= 90) 0.94 else 0.78`، `droppedFormingBar = false` و `missingBars = 0` ساخته می‌شود.
5. **عدم تطابق قرارداد `genesisApprovalStatus` هنگام ثبت دستی سیگنال:** در `StormViewModel.trackCurrentAnalysis()` (`StormViewModel.kt:677`) وضعیت تایید جنسیس صرفاً با `if (a.genesis.qualityGateScore0To10 >= 5.5) "APPROVED" else "REJECTED"` ثبت می‌شود، بدون بررسی هم‌جهتی با سیگنال، نبود veto یا `GenesisCandidateAudit`.
6. **پشتیبانی ناقص Multi-Timeframe در مدل‌های یادگیرنده:** `HistoricalBrainEngine` و `RadarLearningEngine` بدون کلید تایم‌فریم ذخیره و لود می‌شوند (تاریخی روی `1d` و رادار روی `4h` آموزش می‌بینند، ولی روی همه تایم‌فریم‌های `15m` تا `1w` امتیازدهی می‌کنند).
7. **بازتعریف نگاشت Entity ↔ Domain درون ViewModel:** نگاشت‌های Room در `StormViewModel.kt` متمرکز شده‌اند و حجم این کلاس را به ۱۲۵۰ خط رسانده‌اند.

---

## ۷. فایل‌های حذف‌نشده، کلاس‌های استفاده‌نشده و وابستگی‌های اضافی

### ۷.۱. فایل‌های قالب/حذف‌نشده
- `app/src/test/java/com/example/ExampleUnitTest.kt` (تست پیش‌فرض `2 + 2 == 4`)
- `app/src/test/java/com/example/ExampleRobolectricTest.kt` (تست پیش‌فرض خواندن string از context)
- `app/src/androidTest/java/com/example/ExampleInstrumentedTest.kt` (تست پیش‌فرض امولاتوری که در این محیط اجرا نمی‌شود)

### ۷.۲. کلاس‌ها و منابع بدون ارجاع
- در بررسی `app/src/main/java/`: تمامی ۲۸ فایل Kotlin، تمامی ۳ فونت (`jetbrains_mono.ttf`, `rubik.ttf`, `vazirmatn.ttf`)، تمامی ۳ drawable (`ic_launcher_background.xml`, `ic_launcher_foreground.xml`, `storm_signal_icon_1797286746403.jpg`) و `firebase_applet_config.xml` (به‌صورت dynamic lookup) مورد استفاده هستند.
- کلاس‌های کامپوننت (`StormComponents`, `CarbonForecastCards`) همگی فراخوانی فعال دارند.

### ۷.۳. وابستگی‌های اضافی در `gradle/libs.versions.toml` (عدم استفاده در `app/build.gradle.kts` — ۱۹ کتابخانه)
- شبکه/سریال‌سازی بلااستفاده: `retrofit`, `converter-moshi`, `logging-interceptor`, `moshi-kotlin`, `moshi-kotlin-codegen`
- UI/تصویر/ناوبری بلااستفاده: `androidx-navigation-compose`, `coil-compose`, `accompanist-permissions`
- سخت‌افزار/مکان/دوربین بلااستفاده: `play-services-location`, `androidx-camera-camera2`, `androidx-camera-lifecycle`, `androidx-camera-view`, `androidx-camera-core`
- ذخیره‌سازی/احراز هویت بلااستفاده: `androidx-datastore-preferences`, `firebase-firestore`, `firebase-auth`, `androidx-credentials`, `androidx-credentials-play-services`, `googleid`

### ۷.۴. وابستگی‌های بدون ارجاع مستقیم در `app/build.gradle.kts`
- `implementation(libs.androidx.compose.ui.tooling.preview)` (`app/build.gradle.kts:108`): هیچ `@Preview` در `app/src/main/java/` وجود ندارد.
- `implementation(libs.androidx.core.ktx)` (`app/build.gradle.kts:109`): هیچ `import androidx.core.*` مستقیمی در `app/src/main/java/` نیست (ممکن است به‌صورت transitive برای سازگاری لازم بماند؛ پیش از حذف با `compileDebugKotlin` بررسی شود).

---

## ۸. ممیزی CI/CD (`.github/workflows/android-ci.yml`)

- **نکته مثبت:** نسخه Java از 17 به **`21` (`temurin`)** ارتقا یافته است که علت اصلی خطای Robolectric SDK 36 (`DefaultSdkProvider.java:170`) را برطرف می‌کند.
- **نقص مهم:** در خط ۳۲، `continue-on-error: true` روی مرحله `Run unit and Robolectric tests` گذاشته شده است. چون کل تست و بیلد در یک Job واحد (`build-and-test`) قرار دارند، **شکست تست‌ها باعث قرمز شدن وضعیت نهایی CI نمی‌شود** و ممکن است کد دارای خطای منطقی با تیک سبز Merge شود.
- **پیشنهاد برای فاز CI:** جداسازی به دو Job مستقل (`test` و `build-apk`) بدون `continue-on-error: true` روی Job تست، و همزمان اصلاح `\${rootDir}` در `app/build.gradle.kts`.

---

## ۹. فهرست ریسک‌های اولویت‌بندی‌شده (Risk Register)

| شناسه | شدت | محل دقیق | شرح ریسک | اثر عملی |
| :---: | :---: | :--- | :--- | :--- |
| **R-01** | **CRITICAL** | `app/build.gradle.kts:33, 40` | استفاده از `"\${rootDir}/my-upload-key.jks"` و `"\${rootDir}/debug.keystore"` (escape اشتباه `$`) | شکست قطعی `:app:validateSigningDebug` و `:app:assembleDebug` (و بیلد Release در حالت پیش‌فرض) |
| **R-02** | **HIGH** | `.github/workflows/android-ci.yml:32` | `continue-on-error: true` روی تست‌ها در یک Job واحد | پنهان‌ماندن شکست تست‌های واحد و Robolectric در CI |
| **R-03** | **HIGH** | `StormRadarEngine.kt:93, 577` و `StormViewModel.kt:727` | تغییر `maxDeepAnalyze: Int? = null` باعث اسکن عمیق **کل بازار** (به‌همراه ۴ درخواست MTF برای هر ارز فعال) می‌شود | افزایش شدید ترافیک API، ریسک Rate-Limit (HTTP 429) و زمان طولانی اسکن رادار |
| **R-04** | **HIGH** | `HistoricalBrainEngine.kt:700` | `val balAcc = (lPrec + sPrec) * 0.5` به‌جای `(Sensitivity + Specificity) / 2` | گزارش اشتباه Balanced Accuracy در معیار ارزیابی و گیت ارتقای Champion |
| **R-05** | **HIGH** | `RadarLearningEngine.kt:727, 813-819` | ثبت `TIME_EXPIRY_WIN` با `newMfe >= targetPct * 0.75` حتی در زیان نهایی + مقایسه `newBrier` و `prevBrier` روی همان دسته داده‌ای که آموزش دیده | تورم مصنوعی وین‌ریت و ریسک بیش‌برازش (Overfitting) در خودآموزی |
| **R-06** | **HIGH** | `StormViewModel.kt:1165-1195` | `importAndTrainCustomHistory` بدون تشخیص تایم‌فریم و بدون گیت Champion-vs-Challenger هر دو مدل Historical و Radar را بازنویسی می‌کند | احتمال جایگزینی مدل‌های کالیبره با فایل نامناسب یا کوچک |
| **R-07** | **HIGH** | `StormRadarEngine.kt:470-481` | ساخت `DataContract` ساختگی در `evaluateGenesisAudit` به‌جای `CandleBatch.contract` | نادیده‌گرفتن کندل‌های گمشده، کهنگی داده و وضعیت واقعی حذف کندل باز در ممیزی رادار |
| **R-08** | **MEDIUM** | `TechnicalBrainEngine.kt:829`, `HistoricalBrainEngine.kt:269, 493`, `RadarLearningEngine.kt:220, 336` | جایگزینی `ema200` روی سری‌های کوتاه با `min(200, max(20, n - 5))` و ذخیره با نام `ema200` | سیگنال‌های میانگین متحرک غیرواقعی روی تایم‌فریم‌های کم‌داده (مثلاً `1w` با ۱۶۰ کندل یا کمتر) |
| **R-09** | **MEDIUM** | `Genesis64Engine.kt:103-110, 265-270` | fallback درس ۶۰ به کندل درون‌روزی وقتی کندل روز قبل ناموجود است + نبود ترازبندی زمانی در `btcBars` | خطای جهت‌گیری در درس ۶۰ و قدرت نسبی در برابر BTC |
| **R-10** | **MEDIUM** | `HistoricalBrainEngine.kt:737`, `RadarLearningEngine.kt:516` | تعیین `isCalibrated` صرفاً بر اساس تعداد نمونه (`>= 25` یا `>= 15`) بدون بررسی بهبود Brier/ECE | برچسب نادرست «کالیبره‌شده» در UI |
| **R-11** | **MEDIUM** | `TriBrainConsensusEngine.kt:66, 330, 337` | پیش‌فرض `mtfAgreementRatio = 0.5` در صورت خالی بودن `validMtf` + ۲ هشدار کامپایلر Kotlin | تخمین غیردقیق هم‌راستایی زمانی و هشدارهای غیرضروری |
| **R-12** | **MEDIUM** | `StormViewModel.kt:677, 1161` | ثبت دستی `genesisApproval` فقط با `qualityGateScore >= 5.5` و خلاصه‌شدن `runDailySelfLearning()` به فراخوانی رفرش پیگیری | تناقض معیار تایید جنسیس بین رادار و تحلیل دستی |
| **R-13** | **LOW** | ۱۰ فایل بالای ۵۰۰ خط (بویژه `MarketDataRepository.kt` با ۱۸۹۲ خط) | انباشت چند مسئولیت در یک فایل | دشواری نگهداری، تست‌پذیری و افزایش ریسک تعارض در ویرایش‌های آینده |
| **R-14** | **LOW** | `app/src/test/` و `gradle/libs.versions.toml` | ۳ فایل تست قالب پیش‌فرض و ۱۹ وابستگی بلااستفاده در Version Catalog | شلوغی مخزن و سردرگمی در ممیزی وابستگی‌ها |
| **R-15** | **INFO** | محیط کانتینر | نبود `.git` و دسترسی به `saeidroo/Tr` | عدم امکان ثبت SHA مبنا و ایجاد شاخه `integration/storm-signal-precision-ui` از این محیط |

---

## ۱۰. چک‌لیست آمادگی برای مراحل بعدی

- [ ] اصلاح فوری escape `"\${rootDir}"` به `"$rootDir"` در `app/build.gradle.kts` (خطوط ۳۳ و ۴۰) و تایید موفقیت `assembleDebug`.
- [ ] حذف `continue-on-error: true` یا جداسازی CI به دو Job (`test` و `build-apk`).
- [ ] تایید baseline commit SHA و ایجاد/بررسی شاخه `integration/storm-signal-precision-ui` در محیط دارای Git.
- [ ] تعریف `TimeframeRegistry` واحد و پاس دادن `CandleBatch.contract` واقعی به `evaluateGenesisAudit`.
- [ ] رفع خطاهای منطقی و آماری R-04 تا R-12 و افزودن تست‌های رگرسیون.
- [ ] مدیریت نرخ درخواست (Throttle/Budget) برای اسکن کل بازار در `StormRadarEngine` (ریسک R-03).
- [ ] پاکسازی فایل‌های قالب پیش‌فرض و وابستگی‌های بلااستفاده در `gradle/libs.versions.toml` (پس از تایید).

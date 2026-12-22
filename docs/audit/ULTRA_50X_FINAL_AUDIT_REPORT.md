# گزارش جامع نهایی ULTRA-50X — Storm Signal (مراحل ۰ تا ۱۴)

> **تاریخ تهیه:** `2026-12-22`
> **مخزن هدف:** `saeidroo/Tr` (شاخه `main`)
> **نسخه اپلیکیشن:** `1.1.0` (`versionCode = 2`)
> **معماری:** تحلیل محلی و قطعی بدون Firebase / Gemini / Cloud Auth / App Check

---

## خلاصه وضعیت اجرایی (ماتریس مراحل ۰ تا ۱۴)

| مرحله | نام مرحله | وضعیت پذیرش | نکته کلیدی |
| :--- | :--- | :--- | :--- |
| ۰ | بررسی وضعیت واقعی پروژه | `BLOCKED` | بررسی فایل‌های محلی کامل شد؛ `.git` و دسترسی به GitHub Actions API در این کانتینر وجود ندارد. |
| ۱ | اصلاح کامل CI و تست‌ها | `PASSED` | دو اجرای پشت‌سرهم `:app:testDebugUnitTest --stacktrace` (و `--rerun-tasks`) **۱۴۲/۱۴۲ موفق** بدون خطای `MavenArtifactFetcher`. |
| ۲ | یکپارچه‌سازی اعتبارسنجی تاریخی و OOS | `PASSED` | `PurgedOosEvaluator` و `SameEngineBacktestEngine` هر دو به **≥۲۰۰ LONG و ≥۲۰۰ SHORT و PF ≥ 1.50** همراه با کسر کارمزد/اسلیپیج هم‌راستا شدند. (تأیید معاملاتی روی دیتاست واقعی همچنان `INSUFFICIENT_VALIDATION` است.) |
| ۳ | مغز تکنیکال (Technical Brain) | `PASSED` | حذف مقادیر ساختگی ATR/حجم و کف اطمینان ۱۵٪، مقدار `NaN` برای پیلار خالی، ثبت `EngineHealthStatus` برای تمام ۱۶ موتور و EMA200 سخت‌گیرانه. |
| ۴ | Price Action و نمودار | `PASSED` | عدم Repaint و Look-ahead با تست‌های واحد و تست رفتاری Compose (`TechnicalBrainAndPriceActionAuditTest`) تأیید شد. |
| ۵ | داده بازار و صرافی‌ها | `PASSED` | اعتبارسنجی ۶ صرافی، جداسازی کندل بسته‌شده، کنترل Rate Limit/429، حذف توکن‌های اهرمی و تست‌های `ExchangeSecurityAndResilienceTest` / `LeveragedTokenExclusionTest`. |
| ۶ | Genesis 64 | `PASSED` | هم‌ترازی دقیق UTC برای قدرت نسبی BTC (`RS=N/A` در صورت ناهماهنگی) و تفکیک وضعیت‌های `APPROVED / REJECTED / UNKNOWN`. |
| ۷ | Radar و Radar Learning | `PASSED` | سقف وزن `≤ ۱۰٪` برای مدل اعتبارسنجی‌نشده، حذف fallback ساختگی ATR، ثبت `RadarFactorBreakdown` (با تصریح غیر‌احتمال‌سود بودن) و نمایش هشدار در UI. |
| ۸ | TriBrain Consensus | `PASSED` | ۵ وضعیت رسمی، fail-closed روی `INSUFFICIENT_DATA / WAIT` هنگام نامعتبر بودن ATR یا کمبود داده، و ثبت `participatingBrains / unavailableBrains`. |
| ۹ | Historical Brain و Outcome Tracking | `PASSED` | تفکیک مستقل LONG/SHORT، کسر هزینه اجرا، ثبت نتیجه فقط روی کندل بسته‌شده و نگهداری در Room v3 با تست‌های مهاجرت. |
| ۱۰ | Champion / Challenger | `PASSED` | مقایسه یکسان با جلوگیری از نشت داده و عدم ارتقای مدل ضعیف‌تر یا کم‌نمونه. |
| ۱۱ | Alert و Persistence | `PASSED` | محاسبه زنده lifecycle در `OpportunityAlertWorker`، TTL سی‌دقیقه‌ای برای کش و رد ورودی‌های بدون زمان یا منقضی. |
| ۱۲ | UI و تجربه کاربری | `PASSED` | تم مات با کنتراست بالاتر، تفکیک کارت‌ها در تم تیره/روشن، Persian RTL، Vazirmatn + JetBrains Mono و شفافیت Progressive (ساده/Pro). |
| ۱۳ | تست عملکرد و دستگاه واقعی | `BLOCKED` | دستگاه واقعی Android، `adb` و شبیه‌ساز محلی برای اندازه‌گیری RAM/CPU/Logcat و اجرای طولانی‌مدت در کانتینر ابری در دسترس نیست. |
| ۱۴ | آماده‌سازی Release | `BLOCKED` | قوانین منقضی Firebase از `proguard-rules.pro` حذف و نسخه به `1.1.0 (2)` ارتقا یافت؛ ساخت APK امضاشده Release نیازمند `KEYSTORE_PATH` / `STORE_PASSWORD` / `KEY_PASSWORD` کاربر است. |

---

## گزارش تفصیلی مراحل

### مرحله ۰ — بررسی وضعیت واقعی پروژه
- **فایل‌های بررسی‌شده:** `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`, `app/proguard-rules.pro`, `.github/workflows/android-ci.yml`, `docs/audit/20-phase-status.md`, `app/src/test/java/com/stormsignal/app/PurgedOosEvaluator.kt`, `app/src/test/java/com/stormsignal/app/HistoricalAccuracyBenchmarkTest.kt`
- **مشکلات قطعی:**
  1. نبود دایرکتوری `.git` و نبود توکن/دسترسی به GitHub Actions API در محیط ابری (`/app/applet`).
  2. ناهماهنگی آستانه‌های `PurgedOosEvaluator` (۱۲۰/۹۰/۶۰/۳۵/۱۵ سیگنال ترکیبی بدون شرط تفکیک جهت و PF≥1.50) با `SameEngineBacktestEngine`.
  3. وجود ۳ قانون `-keep` قدیمی برای Firebase و Play Integrity در `app/proguard-rules.pro`.
  4. ارجاعات بایگانی Firebase در `docs/audit/20-phase-status.md`.
- **مشکلات اصلاح‌شده:** موارد ۲، ۳ و ۴ اصلاح شدند؛ مورد ۱ محدودیت محیط اجراست.
- **فایل‌های تغییرکرده:** ندارد (ممیزی خواندنی)
- **Commit مربوطه:** ناموجود (`NO_GIT_REPO`)
- **تست‌های اجراشده:** بازرسی ساختاری و جستجوی وابستگی‌ها
- **نتیجه واقعی تست‌ها:** وضعیت دقیق فایل‌ها تأیید شد (`ls -la .git` ناموفق؛ صفر وابستگی Firebase در `app/build.gradle.kts`).
- **تست‌های باقی‌مانده:** بررسی SHA و تاریخچه GitHub Actions در مخزن واقعی `saeidroo/Tr`.
- **ریسک‌های باقی‌مانده:** عدم امکان همگام‌سازی خودکار شاخه‌ها از داخل کانتینر.
- **وضعیت پذیرش مرحله:** `BLOCKED`

### مرحله ۱ — اصلاح کامل CI و تست‌ها
- **فایل‌های بررسی‌شده:** `.github/workflows/android-ci.yml`, تمام ۲۲ فایل تست در `app/src/test/java/com/stormsignal/app/`
- **مشکلات قطعی:** در این اجرا هیچ خطای `MavenArtifactFetcher` یا `HttpURLConnection` رخ نداد؛ یک خطای کامپایل ناشی از دسترسی به ثابت `private` در `PurgedOosEvaluator.kt` حین هم‌راستاسازی شناسایی و برطرف شد (`ExecutionCostPolicy.DEFAULT_ROUND_TRIP_COST_PCT`).
- **مشکلات اصلاح‌شده:** استفاده از منبع واحد هزینه اجرا (`ExecutionCostPolicy.DEFAULT_ROUND_TRIP_COST_PCT`) در `PurgedOosEvaluator.kt`.
- **فایل‌های تغییرکرده:** `app/src/test/java/com/stormsignal/app/PurgedOosEvaluator.kt`
- **Commit مربوطه:** ناموجود (`NO_GIT_REPO`)
- **تست‌های اجراشده:**
  - `./gradlew :app:testDebugUnitTest --stacktrace` (اجرای ۱)
  - `./gradlew :app:testDebugUnitTest --rerun-tasks --stacktrace` (اجرای ۲)
  - `./gradlew :app:lintDebug --stacktrace`
  - `./gradlew :app:assembleDebug --stacktrace`
- **نتیجه واقعی تست‌ها:**
  - اجرای ۱: `BUILD SUCCESSFUL in 46s`
  - اجرای ۲ (`--rerun-tasks`): `BUILD SUCCESSFUL in 1m 39s`
  - شمارش دقیق XML: **`TOTAL: 142 tests, 0 failures, 0 errors, 0 skipped`**
  - Android Lint: **`0 errors, 41 warnings`** (کاهش از ۶۷ به ۴۱ پس از حذف ۲۲ منبع بلااستفاده، حذف برچسب تکراری `MainActivity`، حذف شرط منسوخ `SDK_INT >= M` و افزودن لایه `monochrome` آیکون‌ها؛ ۴۱ مورد باقی‌مانده فقط اعلان‌های نسخه پین‌شده و شکل آیکون است)
  - هشدارهای کامپایلر تست: **۰ هشدار** (حذف `!!` و `?:` اضافی در `MasterPromptIntegrityTest` و `IndicatorMathAndLookaheadTest`)
  - Debug APK: `app/build/outputs/apk/debug/app-debug.apk` (`20M`)
- **تست‌های باقی‌مانده:** اجرای CI روی GitHub Actions واقعی پس از push.
- **ریسک‌های باقی‌مانده:** وابستگی CI آنلاین به در دسترس بودن Maven Central برای دانلود اولیه Robolectric.
- **وضعیت پذیرش مرحله:** `PASSED`

### مرحله ۲ — یکپارچه‌سازی اعتبارسنجی تاریخی و OOS
- **فایل‌های بررسی‌شده:** `SameEngineBacktestEngine.kt`, `PurgedOosEvaluator.kt`, `HistoricalAccuracyBenchmarkTest.kt`, `TechnicalIntelligenceModels.kt`
- **مشکلات قطعی:** `PurgedOosEvaluator` از آستانه‌های پلکانی ترکیبی پایین استفاده می‌کرد و کارمزد/اسلیپیج را در `collectSeriesObservations` کم نمی‌کرد.
- **مشکلات اصلاح‌شده:**
  - اعمال `MIN_LONG_OOS_PER_TF = 200`، `MIN_SHORT_OOS_PER_TF = 200` و `MIN_PROFIT_FACTOR = 1.50` روی همه ۵ تایم‌فریم در `PurgedOosEvaluator`.
  - افزودن `longCount`, `shortCount`, `longProfitFactor`, `shortProfitFactor`, `feeSlippagePctPerTrade` به `PurgedOosReport`.
  - کسر `ExecutionCostPolicy.DEFAULT_ROUND_TRIP_COST_PCT` هنگام ثبت بازده خالص هر مشاهده.
  - هم‌راستاسازی `SameEngineBacktestEngine` با ۷ وضعیت رسمی `ValidationGateStatus`، اثرانگشت `datasetSha256`، بازه‌های زمانی UTC و کنترل Purge.
- **فایل‌های تغییرکرده:** `PurgedOosEvaluator.kt`, `HistoricalAccuracyBenchmarkTest.kt` (به‌همراه اصلاحات قبلی در `SameEngineBacktestEngine.kt` و `TechnicalIntelligenceModels.kt`)
- **Commit مربوطه:** ناموجود (`NO_GIT_REPO`)
- **تست‌های اجراشده:** `HistoricalAccuracyBenchmarkTest`, `MasterPromptIntegrityTest`, `ConsensusWalkForwardAndCostTest`
- **نتیجه واقعی تست‌ها:** تمام موارد قبولی (`>=200/side` و `PF>=1.50` با Purge معتبر) و تمام موارد رد (`0 SHORT`، `PF < 1.50`، نمونه کم `120`، تنوع نماد ناکافی، دیتاست خالی/نامعتبر) **موفق**.
- **تست‌های باقی‌مانده:** اجرای بنچمارک روی دیتاست واقعی Pin‌شده ۶ صرافی با حداقل ۲۰۰ معامله حل‌شده در هر جهت و هر تایم‌فریم (`-DdatasetManifest=...`).
- **ریسک‌های باقی‌مانده:** بدون دیتاست واقعی کافی، وضعیت تأیید معاملاتی **باید** `INSUFFICIENT_VALIDATION` باقی بماند.
- **وضعیت پذیرش مرحله:** `PASSED` *(معیار تأیید معاملاتی جداگانه: `INSUFFICIENT_VALIDATION`)*

### مراحل ۳ تا ۱۱ — مغزهای تحلیلی، داده بازار، رادار، یادگیری و هشدارها
- **فایل‌های بررسی‌شده:** `TechnicalBrainEngine.kt`, `TechnicalIntelligenceEngine.kt`, `StrictIndicatorMath.kt`, `StrictPriceActionIchimoku.kt`, `PriceActionIchimokuAnalyzer.kt`, `MarketDataRepository.kt`, `Genesis64Engine.kt`, `StormRadarEngine.kt`, `TriBrainConsensusEngine.kt`, `HistoricalBrainEngine.kt`, `AppPreferencesRepository.kt`, `OpportunityAlertWorker.kt`
- **مشکلات اصلاح‌شده (تثبیت‌شده و تست‌شده):**
  - **Technical Brain (۳):** حذف مقادیر ساختگی ATR/حجم و کف اطمینان ۱۵٪، بازگرداندن `Double.NaN` برای پیلار خالی و `EngineHealthStatus` برای ۱۶ موتور.
  - **Price Action & Chart (۴):** جلوگیری از Repaint و Look-ahead، جداسازی ۶ لایه Overlay نمودار.
  - **Market Data (۵):** اعتبارسنجی ۶ صرافی، حذف کندل باز، کنترل `HTTP 429` و حذف توکن‌های اهرمی.
  - **Genesis 64 (۶):** هم‌ترازی دقیق UTC برای قدرت نسبی BTC (`RS=N/A` هنگام جابه‌جایی/فقدان Timestamp).
  - **Radar & Learning (۷):** محدود کردن وزن مدل اعتبارسنجی‌نشده به `≤ ۰.۱۰`، حذف fallback ساختگی ATR و افزودن `RadarFactorBreakdown` (`isProfitProbability = false`).
  - **TriBrain Consensus (۸):** ۵ وضعیت رسمی، fail-closed روی `WAIT / INSUFFICIENT_DATA` و ثبت `participatingBrains / unavailableBrains / brainDirections / brainStatuses`.
  - **Historical & Champion/Challenger (۹ و ۱۰):** ثبت مستقل جهت‌ها، کسر هزینه اجرا، گیت ۲۰۰/۲۰۰ و `PF ≥ 1.50` و جلوگیری از ارتقای مدل ضعیف.
  - **Alert & Persistence (۱۱):** محاسبه زنده lifecycle و TTL سی‌دقیقه‌ای برای کش ورودی‌های alert.
- **Commit مربوطه:** ناموجود (`NO_GIT_REPO`)
- **تست‌های اجراشده:** `TechnicalBrainAndPriceActionAuditTest`, `IndicatorMathAndLookaheadTest`, `ExchangeSecurityAndResilienceTest`, `LeveragedTokenExclusionTest`, `RemainingCriticalFixesTest`, `MasterPromptIntegrityTest`, `OpportunityAlertPolicyTest`, `RoomRadarQueueAndMigrationTest`, `StormPhase3To9UnitTest`, `StormRobolectricSuiteTest`
- **نتیجه واقعی تست‌ها:** همگی درون ۱۴۲ تست پاس‌شده (**۰ شکست، ۰ خطا**).
- **تست‌های باقی‌مانده:** بررسی زنده نرخ خطای صرافی‌ها و قطع/وصل شبکه روی دستگاه واقعی.
- **ریسک‌های باقی‌مانده:** تغییر ساختار API عمومی صرافی‌ها در آینده.
- **وضعیت پذیرش مراحل ۳ تا ۱۱:** `PASSED`

### مرحله ۱۲ — UI و تجربه کاربری
- **فایل‌های بررسی‌شده:** `Color.kt`, `Theme.kt`, `StormComponents.kt`, `ModernDesignComponents.kt`, `TechnicalIntelligenceCards.kt`, `AnalyzeScreen.kt`, `LabToolsScreen.kt`
- **مشکلات اصلاح‌شده:** ارتقای کنتراست و تفکیک کارت‌ها در تم تیره (`#070B11` → `#151E2E` → `#1D293D` با border `#344662`) و روشن (`#E9EEF5` → `#FFFFFF` → `#F3F6FB` با border `#BAC6D9`)، نمایش هشدار مدل اعتبارسنجی‌نشده رادار + `RadarFactorBreakdown`، نمایش شفاف سلامت ۱۶ موتور تکنیکال، مشارکت مغزها در اجماع و کارت ارتقایافته `BacktestValidationCard` (۷ وضعیت رنگی، شمارش مستقل `LONG/SHORT ≥ 200`، نرخ کارمزد، Purge، بازه‌های UTC و اثرانگشت قابل کپی `SHA-256`) با الگوی فشرده در حالت ساده و باز در حالت Pro.
- **تست‌های اجراشده:** `TransparencyUiAndContrastTest` و `TechnicalBrainAndPriceActionAuditTest`
- **نتیجه واقعی تست‌ها:** موفق در مجموعه ۱۴۲ تست (**۰ خطا**).
- **تست‌های باقی‌مانده:** بازبینی بصری روی نمایشگر دستگاه واقعی در چند اندازه صفحه.
- **ریسک‌های باقی‌مانده:** ممکن است برخی رنگ‌های ثانویه قدیمی در زیرصفحات فرعی نیاز به تنظیم ظریف داشته باشند.
- **وضعیت پذیرش مرحله:** `PASSED`

### مرحله ۱۳ — تست عملکرد و دستگاه واقعی
- **دلیل وضعیت:** عدم وجود دستگاه واقعی Android، `adb` یا شبیه‌ساز محلی برای پروفایل مصرف RAM/CPU، Logcat طولانی‌مدت، قطع/وصل اینترنت واقعی، نصب APK و بررسی بازیابی پس از Restart واقعی سیستم‌عامل.
- **توصیه:** پس از نصب `app-debug.apk` یا APK امضاشده روی دستگاه واقعی، سناریوهای تغییر تایم‌فریم، اسکن طولانی رادار، Zoom/Scroll نمودار و Restart بررسی شوند.
- **وضعیت پذیرش مرحله:** `BLOCKED`

### مرحله ۱۴ — آماده‌سازی Release
- **فایل‌های بررسی‌شده:** `app/build.gradle.kts`, `app/proguard-rules.pro`, `app/src/main/AndroidManifest.xml`, `README.md`, `docs/audit/20-phase-status.md`
- **مشکلات اصلاح‌شده:**
  - حذف ۳ قانون منقضی Firebase / Play Integrity از `app/proguard-rules.pro`.
  - ارتقای نسخه برنامه به `versionName = "1.1.0"` و `versionCode = 2`.
  - حذف ۲۲ منبع بلااستفاده (`colors.xml` و `strings.xml`)، حذف برچسب تکراری `MainActivity` در Manifest، حذف شرط منسوخ `SDK_INT >= M` و افزودن `<monochrome>` به آیکون‌های تطبیقی (`ic_launcher.xml` و `ic_launcher_round.xml`).
  - حفظ `section_gemini_audit` و `testTag("gemini_deep_audit_button")` با متن فارسی «گزارش ممیزی محلی» برای جلوگیری از شکستن تست‌ها.
  - افزودن توضیح بایگانی به `docs/audit/20-phase-status.md` و همگام‌سازی `README.md`.
- **موارد سالم تأییدشده:** مجوزهای حداقلی در Manifest (`INTERNET`, `ACCESS_NETWORK_STATE`, `POST_NOTIFICATIONS`)، `DisableAlertsReceiver` با `exported="false"`، عدم تغییر `signingConfigs` و `validateReleaseSigningEnv`.
- **علت `BLOCKED`:** ساخت و امضای Release APK و نصب آن روی دستگاه واقعی نیازمند ارائه متغیرهای محیطی `KEYSTORE_PATH`، `STORE_PASSWORD` و `KEY_PASSWORD` توسط مالک پروژه است.
- **وضعیت پذیرش مرحله:** `BLOCKED`

---

## محدودیت‌های شناخته‌شده و معیار تأیید معاملاتی
1. هیچ قابلیت Firebase، Gemini، Cloud Auth یا App Check اضافه نشده و وجود ندارد.
2. تا زمانی که دیتاست واقعی و Pin‌شده با **حداقل ۲۰۰ نتیجه حل‌شده `LONG` و ۲۰۰ نتیجه حل‌شده `SHORT` و `Profit Factor ≥ 1.50`** در اعتبارسنجی خارج از نمونه (`OOS`) برای هر تایم‌فریم فراهم و اجرا نشود، وضعیت تأیید معاملاتی باید **`INSUFFICIENT_VALIDATION`** باقی بماند.
3. `.git`، تاریخچه GitHub Actions، کلید امضای Release و دستگاه واقعی Android خارج از دسترس این کانتینر ابری هستند.

# درس ۱۵ — سلامت داده‌های بازار، پاک‌سازی کندل‌ها و بازسازی امن تایم‌فریم‌ها
(Market Data Integrity, OHLCV Normalization & Safe Resampling)

> وضعیت فعلی: **کد اجرایی، adapter و تست‌های اختصاصی وجود دارند و در مجموعهٔ یکپارچه اجرا شده‌اند.**
> توابع اصلی: `normalize_ohlcv` و `resample_ohlcv` در `storm_genesis_foundation.py`؛ adapter `analyze_data_integrity` در `storm_genesis_advanced.py`.
> نقش: دروازهٔ کیفیت داده و پوشش؛ نه امتیاز جهت‌دار و نه رأی مستقل.

## ۱. هدف درس

هدف این درس آن است که پیش از هر تحلیل، مشخص شود کندل‌ها:
- متعلق به زمان و بازهٔ درست هستند؛
- از نظر OHLC و حجم سازگارند؛
- تکراری یا متناقض نیستند؛
- بسته شده‌اند و در زمان تصمیم واقعاً قابل مشاهده بوده‌اند؛
- شکاف زمانی آن‌ها آشکار است و با دادهٔ ساختگی پر نشده؛
- هنگام تبدیل تایم‌فریم فقط از کندل‌های کامل و هم‌تراز ساخته شده‌اند.

این درس یک فیلتر کیفیت داده است، نه سیگنال خریدوفروش و نه امتیاز جهت بازار.

## ۲. قرارداد OHLCV

هر کندل ورودی در پیاده‌سازی فعلی باید این فیلدها را داشته باشد:

| فیلد | معنا | واحد/قاعده |
|---|---|---|
| `open_time_ms` | زمان آغاز کندل | Unix epoch milliseconds |
| `close_time_ms` | زمان بسته‌شدن کندل | Unix epoch milliseconds؛ برای حالت point-in-time امن الزامی |
| `open` | قیمت آغاز | عدد متناهی و مثبت |
| `high` | بیشترین قیمت | عدد متناهی و مثبت |
| `low` | کمترین قیمت | عدد متناهی و مثبت |
| `close` | قیمت پایانی | عدد متناهی و مثبت |
| `volume` | حجم پایه | عدد متناهی و نامنفی |
| `quote_volume` | حجم برحسب ارز مظنه | اختیاری؛ اگر موجود و منفی باشد رد می‌شود |
| `trade_count` | تعداد معاملات | اختیاری؛ اگر موجود باشد باید عدد صحیح نامنفی باشد |
| `taker_buy_base_volume` | حجم پایهٔ خرید تهاجمی | اختیاری؛ باید بین صفر و حجم پایه باشد |

هویت بازار، venue، نماد، نوع قرارداد، ارز پایه و مظنه و timezone/تعریف timestamp باید در لایهٔ ورودی بالاتر نگهداری شوند. `normalize_ohlcv` فعلی این هویت کامل را به‌تنهایی اعتبارسنجی نمی‌کند.

## ۳. قواعد ریاضی اعتبار OHLC

برای هر کندل معتبر:

\[
High \ge \max(Open,Close,Low)
\]
\[
Low \le \min(Open,Close,High)
\]
\[
Open>0,\quad High>0,\quad Low>0,\quad Close>0
\]
\[
Volume\ge0
\]

قیمت‌ها باید finite باشند؛ یعنی NaN و مثبت/منفی بی‌نهایت پذیرفته نیستند.

حجم صفر به‌خودی‌خود رد نمی‌شود. اما کندل صفرحجم نباید به‌عنوان اثبات وجود نقدشوندگی یا فعالیت معاملاتی تفسیر شود.

## ۴. Point-in-Time و کندل بسته‌شده

پارامتر `observed_at_ms` لحظه‌ای است که سیستم اجازه دارد اطلاعات موجود تا آن زمان را مصرف کند.

شرط اصلی:

\[
close\_time\_ms \le observed\_at\_ms
\]

اگر `require_closed=True` باشد:
- کندل آینده حذف می‌شود؛
- کندل هنوز بسته‌نشده حذف می‌شود؛
- اگر زمان بسته‌شدن معلوم نباشد و interval قابل اتکایی برای استنتاج وجود نداشته باشد، کندل رد می‌شود.

اگر `close_time_ms` در ورودی نباشد ولی `expected_interval_ms` داده شده باشد، کد فعلی آن را به شکل زیر می‌سازد:

\[
close\_time\_ms=open\_time\_ms+expected\_interval\_ms
\]

این یک استنتاج از قرارداد interval است، نه زمان دریافت واقعی از صرافی. بنابراین interval باید از مشخصات معتبر feed آمده باشد. زمان دریافت/دسترس‌پذیری (ingestion/available time) جدا از زمان بازار است و در schema فعلی OHLCV ذخیره نمی‌شود؛ این یکی از نیازهای توسعه است.

## ۵. تابع واقعی `normalize_ohlcv`

فایل: `backend/learning/storm_genesis_foundation.py`

امضای تابع:

```python
normalize_ohlcv(
    bars,
    observed_at_ms=...,
    expected_interval_ms=None,
    require_closed=True,
)
```

### مراحل واقعی الگوریتم

1. اعتبارسنجی `observed_at_ms` و interval مثبت؛
2. اطمینان از اینکه ورودی list یا tuple است؛
3. بررسی نوع رکورد و اعداد OHLCV؛
4. بررسی قیود high/low و حجم؛
5. تعیین close time از فیلد یا interval مجاز؛
6. رد open time آینده و کندل بسته‌نشده؛
7. بررسی optional fieldهای quote volume، trade count و taker-buy volume؛
8. تشخیص duplicate بر اساس `open_time_ms`؛
9. نگه‌داشتن یک نسخه از duplicate دقیق؛
10. حذف کامل timestamp دارای duplicate متناقض؛
11. مرتب‌سازی صعودی بر اساس open time؛
12. تشخیص فاصله‌های زمانی و intervalهای نامنظم، بدون پرکردن آن‌ها.

### duplicate دقیق و متناقض

اگر دو رکورد در یک timestamp دقیقاً یکسان باشند، یک نسخه نگه داشته و شمارندهٔ `exact_duplicate` افزایش می‌یابد.

اگر دو رکورد با open time یکسان ولی دادهٔ متفاوت باشند، آن timestamp از خروجی حذف می‌شود و `conflicting_duplicate` افزایش می‌یابد. انتخاب تصادفی یکی از دو نسخه مجاز نیست.

### تشخیص gap

اگر interval مورد انتظار معلوم باشد، اختلاف زمان شروع دو کندل متوالی بررسی می‌شود:

\[
\Delta t=open\_time_{i+1}-open\_time_i
\]

- اگر `Δt > interval` باشد، gap گزارش می‌شود.
- تعداد intervalهای مفقود با تقسیم فاصله بر interval و کسر یک محاسبه می‌شود.
- اگر `Δt < interval` باشد، وضعیت `overlapping_or_irregular_interval` ثبت می‌شود.
- هیچ کندل یا قیمت فرضی برای پرکردن gap ساخته نمی‌شود.

### وضعیت خروجی

خروجی شامل `status`، آرایهٔ `bars` و `quality` است. شمارنده‌های رد شامل موارد زیرند:
- `malformed`
- `invalid_ohlc`
- `invalid_volume`
- `future_open`
- `unclosed`
- `conflicting_duplicate`
- `exact_duplicate`
- `close_time_unknown`

در حالت کلی:
- `available`: دادهٔ پذیرفته‌شده بدون rejection و gap؛
- `partial`: بخشی از داده پذیرفته شده ولی کیفیت کامل نیست؛
- `insufficient_data`: کندل قابل استفاده باقی نمانده؛
- `invalid_request` یا `invalid_input`: درخواست/ساختار ورودی معتبر نیست.

## ۶. تابع واقعی `resample_ohlcv`

فایل: همان `backend/learning/storm_genesis_foundation.py`

امضای تابع:

```python
resample_ohlcv(
    normalized,
    base_interval_ms=...,
    target_interval_ms=...,
)
```

شرایط:
- base interval باید مثبت باشد؛
- target باید بزرگ‌تر از base باشد؛
- target باید مضرب صحیح base باشد.

\[
target\_interval\_ms > base\_interval\_ms
\]
\[
target\_interval\_ms\bmod base\_interval\_ms=0
\]

گروه‌ها بر مبنای مرزهای مضرب epoch در target interval ساخته می‌شوند. برای هر کندل بزرگ‌تر، تمام timestampهای مورد انتظار باید حاضر باشند:

\[
ExpectedBars=\frac{TargetInterval}{BaseInterval}
\]

اگر حتی یکی از کندل‌های پایهٔ لازم وجود نداشته باشد، bucket ناقص حذف می‌شود؛ forward-fill یا synthetic candle ساخته نمی‌شود.

تجمیع واقعی:
- Open = بازشدن اولین کندل؛
- High = بیشینهٔ Highها؛
- Low = کمینهٔ Lowها؛
- Close = بسته‌شدن آخرین کندل؛
- Volume = مجموع حجم‌های پایه؛
- Quote Volume، Trade Count و Taker Buy Volume فقط وقتی جمع می‌شوند که تمام اعضای گروه آن مقدار را داشته باشند؛ در غیر این صورت null می‌مانند.

خروجی quality شامل base/target interval، تعداد کندل مورد انتظار، تعداد کندل‌های کامل، bucketهای ناقص حذف‌شده و `no_synthetic_fill=True` است.

## ۷. اتصال واقعی به `run_foundation`

تابع `run_foundation(payload)` در همان فایل:
1. `bars`، `observed_at_ms` و `interval_ms` را می‌گیرد؛
2. ابتدا `normalize_ohlcv` را با `require_closed=True` اجرا می‌کند؛
3. فقط کندل‌های نرمال‌شده را به تحلیل هندسه، بازده/ریسک، حجم و swing می‌دهد؛
4. اگر `target_interval_ms` وجود داشته باشد، `resample_ohlcv` را اجرا می‌کند؛
5. وضعیت normalization را در سطح بالای خروجی حفظ می‌کند؛
6. در حالت read-only و shadow-only باقی می‌ماند و score نهایی تولید نمی‌کند.

این یعنی پاک‌سازی داده واقعاً پیش از تحلیل‌های بنیادین اجرا می‌شود. بااین‌حال، این pipeline هنوز اتصال اثبات‌شده به تمام feedهای زنده، Radar یا تمام runnerهای Genesis نیست.

## ۸. محدودیت‌ها و مواردی که نباید استنباط شوند

1. تابع به‌تنهایی venue، symbol، spot/perpetual، quote currency و contract identity را اعتبارسنجی نمی‌کند.
2. timestamp فقط وقتی معنای درست دارد که provider مشخص کرده باشد open time یا close time است؛ نام فیلد به‌تنهایی کافی نیست.
3. timezone و ساعت provider در این تابع مستقل کالیبره نمی‌شود.
4. زمان دریافت داده و تأخیر feed ثبت نمی‌شود؛ بنابراین point-in-time بودن تاریخی کامل به منبع ورودی وابسته است.
5. optional field نامعتبرِ غیرمنفی/غیرعددی ممکن است به null تبدیل شود و الزاماً rejection جداگانه نسازد؛ این رفتار باید در توسعه سخت‌گیرانه‌تر شود.
6. status تابع resample بر اساس bucketهای خروجی و ناقص‌بودن bucketهاست؛ باید در تفسیر آن وضعیت normalization ورودی نیز بررسی شود.
7. اختلاف قیمت بین صرافی‌ها، outlierهای معتبر اما غیرعادی و خرابی تدریجی feed با این دو تابع به‌تنهایی حل نمی‌شود.
8. حذف gap، دادهٔ مفقود را بازیابی نمی‌کند؛ فقط آن را آشکار می‌سازد.
9. resampling، اطلاعاتی با دقت بالاتر از دادهٔ پایه خلق نمی‌کند.
10. یک کندل کامل از نظر OHLC الزاماً کندلی با حجم/معاملات کافی نیست.

## ۹. تست‌های موجود در مخزن

فایل: `tests/test_storm_genesis_foundation.py`

تست‌های مشخصاً مرتبط با درس ۱۵:
- `test_normalizer_sorts_and_excludes_unclosed_and_future_bars`
- `test_normalizer_rejects_conflicting_duplicate_timestamp`
- `test_normalizer_keeps_exact_duplicate_only_once`
- `test_invalid_ohlc_rejected`
- `test_gap_is_reported_and_not_filled`
- `test_resample_requires_complete_aligned_groups`
- `test_resample_drops_incomplete_group`
- `test_resample_rejects_non_multiple_interval`
- `test_normalizer_requires_known_close_time_for_point_in_time_safety`
- `test_pipeline_preserves_partial_data_quality_at_top_level`
- `test_pipeline_is_shadow_only_and_never_scores`

تست‌های مرتبط دیگر:
- `test_cli_accepts_json_and_outputs_json`
- `test_candle_geometry_fields_are_bounded`

**وضعیت اجرا:** این نام‌ها و assertionها از فایل تست خوانده شده‌اند؛ در این مرحله هیچ‌کدام اجرا نشده‌اند و نتیجهٔ PASS/FAIL گزارش نمی‌شود.

## ۱۰. تست‌های تکمیلی لازم

- optional fieldهای غیرعددی و NaN باید وضعیت کیفیت روشن و قابل شمارش داشته باشند؛
- timestamp با واحد اشتباه ثانیه/میلی‌ثانیه شناسایی یا fail-closed شود؛
- duplicateهای بیش از دو نسخه و ترکیب duplicate دقیق/متناقض پوشش داده شوند؛
- مرزهای epoch و UTC برای resampling تست شوند؛
- bucket ناقص در ابتدای/انتهای بازه و gap بین دو bucket تست شود؛
- resample روی ورودی partial نباید کیفیت ورودی را پنهان کند؛
- interval نامنظم و overlap در چند الگوی زمانی تست شود؛
- بازارهای 24/7 در برابر بازارهای دارای تعطیلی/وقفهٔ برنامه‌ریزی‌شده، با تقویم بازار جداگانه بررسی شوند؛
- اصلاحات تاریخی provider و نسخهٔ داده برای بازتولید backtest ثبت شوند؛
- test replay باید ثابت کند داده‌ای که پس از زمان تصمیم رسیده، به ویژگی گذشته وارد نمی‌شود.

## ۱۱. نقش درس ۱۵ در امتیاز Genesis

درس ۱۵ باید نقش **دروازهٔ کیفیت و پوشش شواهد** داشته باشد، نه یک امتیاز جهت‌دار مستقل:
- دادهٔ معتبر و کامل اجازه می‌دهد درس‌های بعدی محاسبه شوند؛
- دادهٔ ناقص باید coverage را کاهش دهد و علت را آشکار کند؛
- دادهٔ نامعتبر یا آینده‌نگر نباید با صفر یا مقدار ساختگی جایگزین شود؛
- شواهد مبتنی بر یک کندل نباید هم در هندسه، هم در بازده، هم در حجم و هم در این درس چند بار به‌عنوان چند شاهد مستقل امتیاز بگیرند؛
- کندل‌های روزهای قبل فقط پس از بسته‌شدن و با حفظ زمان دسترس‌پذیری می‌توانند در ارزیابی آموزشی/تاریخی شرکت کنند.

تا قبل از تعریف coverage policy، calibration و آزمون OOS، `score_1_to_10=null` و `verdict=NOT_EVALUATED` باقی می‌ماند.

## ۱۲. ایمنی و چک‌لیست

- [x] توابع واقعی `normalize_ohlcv` و `resample_ohlcv` شناسایی شدند.
- [x] اتصال آن‌ها به `run_foundation` از روی سورس بررسی شد.
- [x] تست‌های موجود فهرست شدند؛ اجرای تست ادعا نشده است.
- [x] رفتار gap و duplicate و کندل بسته‌نشده مستند شد.
- [ ] اجرای واقعی تست‌های foundation و ثبت خروجی.
- [ ] تقویت اعتبارسنجی optional fields و timestamp unit.
- [ ] ثبت venue/symbol/provider/ingestion time در قرارداد ورودی.
- [ ] آزمون replay تاریخی و عدم look-ahead.
- [ ] اتصال کیفیت داده به coverage مشترک تمام درس‌های Genesis.
- [ ] آزمون خارج از نمونه و کالیبراسیون پیش از امتیازدهی.

## ۱۳. منابع

1. Schwenkler, Shah & Yang (2025), *Aggregate Confusion in Crypto Market Data*؛ ممیزی تفاوت‌های داده‌ای، شناسه‌ها، قیمت، ارزش بازار و حجم بین ارائه‌دهندگان: https://www.sec.gov/files/cryptodata-sec-102525.pdf
2. *Not so fast: Identifying and remediating slow and imprecise cryptocurrency exchange data*, Finance Research Letters 51 (2023), 103401؛ تحلیل دادهٔ tick در ۱۷ صرافی و اثر تأخیر/دقت timestamp بر سنجه‌های بازار: https://doi.org/10.1016/j.frl.2022.103401
3. SIX, *Methodology Rulebook Governing SIX Real-Time Crypto Indices and SIX Reference Rate Crypto Indices*, v1.10؛ نمونهٔ روش‌شناسی سازمانی برای رد داده ناقص، غیرمثبت و خارج از پنجره و تحلیل outlier: https://www.six-group.com/dam/download/market-data/indices/crypto/six-methodology-real-time-crypto-indices-real-time-median.pdf
4. Coin Metrics, *Market Trades — Methodology*؛ نمونهٔ ثبت timestamp اصلی، حفظ دقت عددی، معنای taker side و deduplication با exchange/market/trade ID: https://github.com/coinmetrics/product-docs/blob/master/docs/market-data/market-data-overview/market-trades.md

این منابع برای اصول کیفیت داده‌اند؛ هیچ threshold یا قاعدهٔ خاص یک provider نباید بدون ممیزی به همهٔ صرافی‌ها تعمیم داده شود.


## ممیزی تکمیلی: طول واقعی کندل در برابر interval مورد انتظار

اگر expected_interval_ms به normalizer داده شود، مدت هر کندل باید دقیقاً برابر آن باشد. close_time_ms صرفاً به این دلیل که از open بزرگ‌تر است پذیرفته نمی‌شود؛ اختلاف زمانی ناهماهنگ در شمار malformed قرار می‌گیرد. این قاعده پیش از resampling و محاسبهٔ سوئینگ اعمال می‌شود.



## اتصال اجرایی درس ۱۵ به رجیستری درس‌های ۱۱ تا ۱۵ — ۲۹ نوامبر ۲۰۲۶

تابع adapter جدید `analyze_data_integrity` در `backend/learning/storm_genesis_advanced.py` همان `normalize_ohlcv` و `resample_ohlcv` موجود در `storm_genesis_foundation.py` را صدا می‌زند؛ منطق دوم و موازی برای پاک‌سازی کندل ساخته نشده است.

خروجی adapter شامل status و quality واقعی normalizer، تعداد ورودی/پذیرفته‌شده، rejected counters، gap count، close-time semantics، interval verification و وضعیت resampling است. `synthetic_bars_created=False` حفظ می‌شود. metadata منبع و ابزار فقط caller-declared است و `provider_authenticity_verified=False` باقی می‌ماند.

این درس **دروازهٔ کیفیت داده** برای مصرف سایر درس‌هاست؛ به خودی خود رأی مثبت/منفی یا امتیاز معاملاتی تولید نمی‌کند. status partial، gap، rejected یا interval نامشخص باید در coverage و readiness کل Genesis منعکس شود.

تست‌های درس ۱۵ در فایل تست advanced افزوده شدند: نرمال‌سازی با interval معتبر، حفظ وضعیت gap، عدم ساخت کندل مصنوعی، رد semantics/interval نامعتبر و runner حالت shadow-only.

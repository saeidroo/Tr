# درس ۳۸ — تاب‌آوری عمق نقدشوندگی پس از شوک

## هدف و تعریف درست سنجه
اندازه‌گیری اینکه عمق دفتر سفارش پس از شوک، در یک افق زمانی ثابت، چه مقدار از عمق پیش از شوک را حفظ یا بازیابی کرده است. یک snapshot منفرد پس از شوک **زمان واقعی رسیدن به بازیابی کامل را مشخص نمی‌کند**؛ بنابراین این درس زمان snapshot پس از شوک را به‌اشتباه «زمان بازیابی» نمی‌نامد و فقط نسبت عمق در افق ثابت را گزارش می‌کند.

خروجی فقط context ریسک اجرا و نقدشوندگی است؛ افت عمق به‌تنهایی پیش‌بینی جهت قیمت نیست.

## قرارداد ورودی
تابع: `analyze_liquidity_resilience(observations, observed_at_ms, policy)`

هر مشاهده باید شامل:
- `source_id`، `instrument_id` و شناسهٔ canonical شوک `event_id`
- `depth_metric_id`: تعریف ثابت و یکسان عمق، مثلاً `quote_notional_within_50bps`
- `pre_shock_snapshot_time_ms`، `shock_time_ms` و `post_shock_snapshot_time_ms`
- `pre_shock_depth` و `post_shock_depth` بر مبنای همان metric
- `available_at_ms` و `evidence_id` اختیاری؛ شناسهٔ صریح باید معتبر و یکتا باشد.

Policy شامل instrument، `depth_metric_id`، `available_at_ms`، `max_age_ms`، `min_shocks`، `min_recovery_ratio`، `target_post_shock_delay_ms` و `post_shock_delay_tolerance_ms` است. `max_pre_shock_gap_ms` نیز فاصلهٔ مجاز baseline تا زمان شوک را کنترل می‌کند.

## الگوریتم و کنترل کیفیت
1. ترتیب زمانی باید `pre_shock_snapshot < shock < post_shock_snapshot <= available_at <= observed_at` باشد.
2. snapshot پایه باید حداکثر تا `max_pre_shock_gap_ms` قبل از شوک گرفته شده باشد.
3. فاصلهٔ snapshot پس از شوک تا زمان شوک باید در محدودهٔ افق ثابت policy و tolerance باشد؛ این شرط مقایسهٔ eventها در افق‌های متفاوت را محدود می‌کند.
4. شناسهٔ `depth_metric_id` در ردیف باید با policy یکسان باشد. بنابراین عمق quote-notional با base-quantity یا bandهای متفاوت با هم مخلوط نمی‌شود.
5. freshness بر اساس قدیمی‌ترین timestamp از snapshot پایه و پس از شوک سنجیده می‌شود.
6. تکرار زوج `(source_id,event_id)` یا evidence ID خالی/malformed و تکراری رد می‌شود.
7. چند منبع که یک `event_id` canonical را مشاهده می‌کنند، چند شوک مستقل نیستند. ابتدا نسبت عمق منابع همان event با میانه تجمیع می‌شود و سپس eventهای یکتا با هم مقایسه می‌شوند. `shock_count` تعداد event یکتا و `observation_count` تعداد رکوردهای منبع است.
8. نسبت event برابر `post_shock_depth / pre_shock_depth` است؛ میانهٔ این نسبت‌ها معیار اصلی خروجی است.

## معنای خروجی
- `median_depth_recovery_ratio`: میانهٔ نسبت عمق پس از شوک به baseline در افق ثابت.
- `median_post_shock_observation_delay_ms`: فاصلهٔ میانهٔ snapshot پس از شوک تا زمان شوک؛ **زمان واقعی بازیابی کامل نیست**.
- `liquidity_state=poor_resilience`: نسبت عمق در افق ثابت از `min_recovery_ratio` کمتر است.
- خروجی همواره `stance=neutral`، `risk_context_only=true` و `directional_vote=false` است. Lesson 38 در Lesson 40 رأی جهت‌دار ندارد.
- `source_independence=not_verified`: چند source لزوماً مستقل یا دارای مالکیت متفاوت نیستند.

## روش پیشنهادی برای بازپخش واقعی L2
دادهٔ مناسب باید snapshot یا order-book قابل بازسازی باشد، نه صرفاً OHLC و حجم. Tardis فرمت `book_snapshot_25` را به‌صورت ۲۵ سطح هر سمت و snapshot در هر تغییر سطح‌های رصدشده مستند می‌کند؛ مقدار هر ردیف شامل قیمت و مقدار ask/bid است. `timestamp` و `local_timestamp` بر حسب microsecond UTC هستند. فایل‌ها بر اساس زمان ورود پیام مرتب می‌شوند و ترتیب ردیف باید برای tie-break حفظ شود.

روش از پیش تعریف‌شده:
1. آرشیو روزانهٔ یک instrument/venue را با حجم فایل، SHA256، زمان دریافت و URL ثبت کن.
2. ردیف‌ها را به ترتیب فایل و `local_timestamp` پردازش کن؛ microsecond را با تبدیل دقیق به millisecond تبدیل کن.
3. mid از بهترین bid/ask معتبر محاسبه شود؛ spread معکوس/crossed، قیمت/مقدار نامعتبر و snapshot ناقص رد شود.
4. عمق ثابت به‌صورت مجموع quote-notional سطح‌های ask و bid در فاصلهٔ حداکثر ۵۰ bps از mid محاسبه شود؛ به دلیل محدودیت top-25، خروجی باید صریحاً «top-25 observed depth» نام‌گذاری شود، نه کل دفتر سفارش.
5. تعریف شوک باید پیش از مشاهدهٔ نتیجه ثابت شود؛ baseline از پنجرهٔ گذشته، shock از افت نسبت به baseline، و post-shock observation دقیقاً در افق policy با قاعدهٔ as-of ساخته شود. هیچ رکوردی با `local_timestamp` بعد از زمان تصمیم مجاز نیست.
6. در صورت قطع جریان، gap، snapshot آغازین گم‌شده یا reset دفتر سفارش، آن بازه نباید بی‌صدا بازسازی شود؛ باید کنار گذاشته یا به‌عنوان نقص داده ثبت شود.

منابع مستند:
- [schema و جزئیات incremental_book_L2 و book_snapshot_25](https://docs.tardis.dev/downloadable-csv-files/data-types.md)
- [FAQ بازسازی دفتر سفارش و محدودیت‌های L2](https://docs.tardis.dev/faq/order-books.md)
- [دانلود CSV روزانه و قواعد دسترسی](https://docs.tardis.dev/downloadable-csv-files/overview.md)

**وضعیت دریافت داده:** تلاش دریافت آرشیو از runtime این نشست به‌دلیل عدم resolve شدن دامنهٔ datasets انجام نشد؛ بنابراین فایل خام، checksum و replay واقعی هنوز وجود ندارد. هیچ دادهٔ ساختگی یا نتیجهٔ عددی به‌عنوان replay ثبت نشده است.

## تست و وضعیت
- تست‌ها overflow، freshness baseline، metric mismatch، evidence ID خراب/تکراری، aggregation سطح event به‌جای شمارش هر source به‌عنوان شوک مستقل، Runner و عدم رأی جهت‌دار را پوشش می‌دهند.
- تست‌های synthetic صحت منطق کد را بررسی می‌کنند؛ جایگزین replay واقعی و ارزیابی خارج از نمونه نیستند.
- CI روی commit `e4cc79d83a1d88c5a2a28bb8b40bbd18ea3f76c9`: **643 passed, 24 skipped**؛ ZIP Audit موفق. این فقط تست نرم‌افزاری است.
- نمرهٔ رسمی Lesson 38 تا دریافت آرشیو واقعی، checksum، replay تکرارپذیر و بررسی provenance ثبت نمی‌شود.
- `SHADOW_ONLY`، `score=null`، `genesis_score=null`، `verdict=UNKNOWN` و سفارش واقعی غیرفعال باقی می‌مانند.


## آداپتور آفلاین Tardis

پیاده‌سازی parser و replay در `backend/learning/tardis_book_snapshot_replay.py` و تست‌های آن در `tests/test_tardis_book_snapshot_replay.py` قرار دارد. فقط آرشیو محلی CSV/CSV.GZ پذیرفته می‌شود. سنجهٔ دقیق top-25 و روش استخراج baseline/افق ثابت در `LESSON_38_TARDIS_OFFLINE_REPLAY_FA.md` توضیح داده شده است.

تست‌های parser/replay با fixture مصنوعی انجام می‌شوند و ادعای replay تاریخی واقعی نیستند. دریافت آرشیو واقعی هنوز مانع اصلی است؛ تا آن زمان نمره رسمی صادر نمی‌شود.

# درس ۹ — زمینهٔ بازار مشتقات (Funding, Open Interest & Liquidations)

> وضعیت: مستند بر اساس سورس واقعی شاخهٔ main.
> کد مرجع: `backend/learning/storm_genesis_context.py`
> توابع واقعی: `analyze_derivatives_context(...)` برای ورودی نرمال‌شده و `analyze_cryptostruct_derivatives_archive(header, events, observed_at_ns, ...)` برای replay آفلاین آرشیو native
> اتصال: `run_context(payload)` ← `lessons["9"]`
> ماهیت: زمینهٔ ریسک و موقعیت‌گیری بازار مشتقات؛ نه سیگنال خرید/فروش مستقل.

## ۱. هدف درس

این سه داده پاسخ سه سؤال متفاوت‌اند:
- Funding: نگهداری موقعیت در قرارداد دائمی در این دوره چه پرداختی بین طرفین ایجاد می‌کند؟
- Open Interest: چه مقدار قرارداد/موقعیت مشتقه هنوز باز است؟
- Liquidations: چه مقدار از موقعیت‌ها طبق دادهٔ منبع با سازوکار liquidation بسته شده‌اند؟

هیچ‌کدام به‌تنهایی جهت آیندهٔ قیمت را تعیین نمی‌کنند. به‌خصوص هر قرارداد باز یک Long و یک Short دارد؛ OI به‌تنهایی نمی‌گوید کدام طرف «برنده» است یا چه کسی آغازگر افزایش OI بوده است.

## ۲. قرارداد ورودی واقعی تابع

مسیر ورودی نرمال‌شده، سه جریان را به‌صورت list/tuple از رکوردهای dict می‌پذیرد؛ رکورد malformed شمرده و دادهٔ نامعتبر به‌عنوان evidence پذیرفته نمی‌شود. timestamp از `timestamp_ms` یا `close_time_ms` خوانده می‌شود. رکورد آینده، stale، instrument mismatch و در صورت ارائهٔ context، market-context mismatch کنار گذاشته می‌شود. مسیر آرشیو native جداگانه پیام‌های واقعی CryptoStruct را از event array استخراج می‌کند و سپس برای نرمال‌سازی از همان هسته استفاده می‌کند.

سن پیش‌فرض داده‌ها ۳۰۰٬۰۰۰ میلی‌ثانیه (۵ دقیقه) است. رکوردهای funding و OI باید timestamp معتبر، سن مجاز، مقدار عددی موردنیاز و `unit` غیرخالی داشته باشند. تابع برای هر کدام جدیدترین رکورد واجد شرایط را انتخاب می‌کند.

### Funding
فیلدهای مورد استفاده:
- `timestamp_ms` یا `close_time_ms`
- `rate` (باید عددی باشد؛ مثبت یا منفی بودن هر دو پذیرفته می‌شود)
- `unit` (باید truthy/non-empty باشد)

### Open Interest
فیلدهای مورد استفاده:
- timestamp
- `value` (عدد معتبر)
- `unit` (غیرخالی)

### Liquidations
هر رکورد باید:
- زمان معتبر و غیرآینده داشته باشد؛
- حداکثر به اندازهٔ `max_age_ms` قدیمی باشد؛
- `quantity` مثبت و عددی داشته باشد؛
- `unit` غیرخالی داشته باشد.

فیلد `side` به lowercase تبدیل می‌شود؛ اگر وجود نداشته باشد مقدار `unknown` ثبت می‌شود. تابع در حال حاضر side را به مجموعهٔ محدود long/short اعتبارسنجی نمی‌کند و رکوردهای liquidation را در خروجی نگه می‌دارد.

## ۳. Funding Rate — نرخ پرداخت دوره‌ای

در قراردادهای perpetual، funding payment بین دارندگان Long و Short منتقل می‌شود تا قیمت قرارداد دائمی به قیمت مرجع/شاخص نزدیک بماند. قرارداد و صرافی می‌توانند زمان‌بندی و روش محاسبهٔ متفاوتی داشته باشند؛ بنابراین واحد و دورهٔ نرخ باید همراه مقدار ذخیره شوند. مثبت بودن نرخ در قراردادهای رایج معمولاً به معنی پرداخت Longها به Shortهاست، اما قرارداد و مشخصات همان بازار باید بررسی شود. منابع صرافی‌ها بر تفاوت دوره‌های تسویه و قواعد محاسبه تأکید می‌کنند.

برای ارزش اسمی موقعیت ثابت، رابطهٔ مفهومی پرداخت چنین است:

\[
Funding\ Payment = Position\ Notional \times Funding\ Rate
\]

این فرمول به‌تنهایی محاسبهٔ دقیق پرداخت واقعی نیست؛ قراردادهای coin-margined و quote-margined، mark price، multiplier و دورهٔ funding می‌توانند جزئیات متفاوتی داشته باشند.

**آنچه کد انجام می‌دهد:** آخرین نرخ معتبر را با unit و زمان ثبت می‌کند؛ در مسیر native، `next_funding_timestamp_ms`، `predicted_rate` و `funding_interval_ms` را نیز نگه می‌دارد. بازنشرهای مربوط به یک `nextFundingTime` با سیاست latest-publication کنترل می‌شوند؛ رکورد متعارض در زمان یکسان fail-closed می‌شود.

**آنچه کد انجام نمی‌دهد:** پرداخت واقعی را از موقعیت کاربر محاسبه نمی‌کند و نرخ را سالانه‌سازی نمی‌کند. نرخ پیش‌بینی‌شده از نرخ آخرین پرداخت‌شده جدا نگه داشته می‌شود و به‌عنوان مقدار تحقق‌یافته گزارش نمی‌شود. پرچم `funding_is_policy_rate=False` نیز عمداً مانع تعبیر نرخ funding به نرخ سیاست پولی بانک مرکزی است.

## ۴. Open Interest — موقعیت‌های باز

OI تعداد یا ارزش اسمی قراردادهای مشتقهٔ باز و تسویه‌نشده را نشان می‌دهد. با حجم معاملات یکی نیست:
- Volume: مقدار معامله‌شده در یک بازه؛
- OI: مقدار قراردادهای باز در یک نقطهٔ زمانی.

هر قرارداد باز یک Long و یک Short دارد. در نتیجه افزایش OI به معنی «تعداد خالص Longها بیشتر شد» نیست.

### ماتریس تفسیر زمینه‌ای قیمت و OI

| قیمت | OI | تفسیر احتمالی، نه حکم قطعی |
|---|---|---|
| صعود | افزایش | مواجههٔ مشتقه در جریان حرکت بیشتر شده؛ ممکن است اهرم جدید وارد شده باشد |
| صعود | کاهش | بستن موقعیت‌ها، از جمله short covering، می‌تواند بخشی از حرکت باشد |
| نزول | افزایش | مواجههٔ جدید وارد شده؛ short جدید، hedge یا خرید در افت هم ممکن است |
| نزول | کاهش | کاهش مواجهه؛ liquidation یا بستن داوطلبانهٔ موقعیت‌ها ممکن است دخیل باشد |

این ماتریس یک چارچوب تحلیلی است، نه چیزی که تابع فعلی محاسبه کند. برای مقایسهٔ OI باید واحد، قرارداد، صرافی، quote currency و روش تجمیع یکسان باشد. OI بر حسب contracts را با OI بر حسب USD یا coin بدون تبدیل و همسان‌سازی مقایسه نمی‌کنیم.

**آنچه کد انجام می‌دهد:** آخرین مقدار OI را همراه unit، زمان، تعداد نقاط تاریخچه و در صورت وجود حداقل دو نقطهٔ هم‌واحد و بدون timestamp تکراری، `change` و `change_pct` محاسبه می‌کند. در مسیر native، مقدار اصلی در واحد قرارداد حفظ می‌شود و مقدار متناظر base-unit نیز با multiplier قرارداد گزارش می‌شود. صفر اولیهٔ OI که به‌عنوان مقدار هنوز دریافت‌نشدهٔ feed شناخته شده، به‌عنوان دادهٔ بازار شمرده نمی‌شود.

**آنچه کد انجام نمی‌دهد:** تغییر OI را به Long یا Short خالص نسبت نمی‌دهد؛ z-score یا احتمال squeeze نمی‌سازد. خروجی صریح `open_interest_direction="not_inferable_from_oi_alone"` است.

## ۵. Liquidations — بسته‌شدن اجباری موقعیت‌ها

Liquidation زمانی رخ می‌دهد که موقعیت طبق قواعد مارجین/ریسک صرافی بسته شود. دادهٔ liquidation می‌تواند نشانه‌ای از خروج اجباری اهرم باشد، اما:
- liquidation ثبت‌شده لزوماً کف یا سقف قیمت نیست؛
- یک موج liquidation ممکن است با ادامهٔ روند یا برگشت همراه شود؛
- آمار یک صرافی/فید، کل بازار نیست؛
- واحد quantity ممکن است contracts، coin یا notional باشد و بدون شناخت واحد قابل جمع نیست.

**آنچه کد انجام می‌دهد:** در مسیر normalized، شناسه‌های یکسان را deduplicate می‌کند و شناسه‌های متعارض را از خروجی حذف می‌کند؛ مجموع‌ها را فقط در گروه‌های جداگانهٔ `(unit, side)` محاسبه می‌کند. در مسیر native، برای هر liquidation شناسهٔ مشتق‌شده، زمان اختصاصی رخداد، bankruptcy price، quantity و کد خام side حفظ می‌شود. side نهایی در این adapter عمداً `unknown` است، چون مستندات منبع فقط `0=BID` و `1=ASK` را مشخص می‌کند و تعریف نمی‌کند که این سمت، سمت پوزیشن لیکوییدشده است یا سمت سفارش اجباری. بنابراین آن را به long/short تبدیل نمی‌کنیم.

**آنچه کد انجام نمی‌دهد:** bankruptcy price را قیمت اجرای معامله تلقی نمی‌کند؛ liquidation delta یا leverage/squeeze probability تولید نمی‌کند. پوشش feed را کامل فرض نمی‌کند، زیرا بعضی صرافی‌ها فقط نمونه‌ای از liquidationها را منتشر می‌کنند.

## ۶. خروجی و وضعیت واقعی

خروجی تابع:
- `funding`: آخرین rate/unit/timestamp یا null
- `open_interest`: آخرین value/unit/timestamp یا null
- `liquidations`: آرایهٔ رکوردهای تازه و معتبر
- `open_interest_direction="not_inferable_from_oi_alone"`
- `funding_is_policy_rate=False`
- `score=None`
- `coverage`: وجود جداگانهٔ funding، OI و liquidation و نیز پرچم `all_three_streams_available`.
- `status`: دادهٔ ناقص/ردشده یا coverage ناقص `partial` است؛ مسیر native فقط وقتی `available` می‌شود که هر سه جریان حاضر باشند و خطا، gap یا state error ثبت نشده باشد؛ نبود هر سه منبع `insufficient_data` است.

بنابراین `available` به معنی کامل بودن هر سه منبع نیست؛ ممکن است فقط Funding موجود باشد و OI و liquidation در دسترس نباشند. مصرف‌کننده باید coverage هر فیلد را جداگانه بررسی کند.

## ۷. محدودیت‌ها و ریسک‌های کیفیت داده

1. `expected_market_context` در مسیر normalized اختیاری است؛ برای اعتبارسنجی کامل باید venue، instrument_id، contract_type، quote_currency و contract_multiplier به‌طور صریح داده شوند. در صورت نبود context، چند instrument متعارض با هم ترکیب نمی‌شوند، اما provenance بازار کامل محسوب نمی‌شود.
2. داده‌های native بر اساس adapter timestamp و برش زمانی ارزیابی می‌شوند؛ timestampهای exchange و receive نباید با هم مخلوط شوند.
3. نمونهٔ تاریخی این مرحله فقط Bybit BTCUSDT perpetual در یک روز (2026-11-23) است؛ تعمیم آماری به دیگر venueها/روزها ادعا نمی‌شود.
4. مقدار OI در منبع native بر حسب contracts است؛ base-unit تبدیل‌شده صرفاً حاصل multiplier اعلام‌شده در header است، نه اثبات مستقل مشخصات قرارداد.
5. funding rate ثبت می‌شود، اما پرداخت واقعی، تعدیل بر اساس اندازه/جهت پوزیشن کاربر و annualization محاسبه نمی‌شود.
6. side خام liquidation در منبع 0=BID و 1=ASK است؛ نگاشت آن به Long/Short بدون قرارداد معنایی دقیق ممنوع است. بنابراین side به‌صورت unknown حفظ می‌شود.
7. منبع اعلام می‌کند برخی venueها فقط نمونه‌ای از liquidationها را می‌فرستند؛ شمارش‌های این آرشیو معادل کل liquidationهای بازار نیست.
8. liquidation price در پیام native همان bankruptcy price است، نه لزوماً قیمت اجرای سفارش.
9. first predecessor هر stream ممکن است به رکوردی خارج از فایل روزانه اشاره کند؛ کنترل این آزمون gapهای داخل فایل را می‌شمارد، اما پیشینهٔ روز قبل را مستقلاً بازسازی نمی‌کند.
10. provider provenance بر اساس header/ساختار پیام و checksum فایل ثبت می‌شود؛ این بررسی به‌تنهایی اصالت رمزنگاری‌شدهٔ ناشر را اثبات نمی‌کند.
11. هیچ دادهٔ مشتقه‌ای از OHLCV، رنگ کندل یا جهت قیمت حدس زده نمی‌شود.

## ۸. اتصال به کندل‌های روزهای قبل و Genesis

برای تفسیر چهار حالت قیمت/OI، به بازده قیمت در بازهٔ هم‌زمان و قابل مقایسه نیاز داریم. کندل‌های بسته‌شدهٔ روزهای قبل می‌توانند زمینهٔ روند و نوسان را فراهم کنند، اما:
- تغییر OI باید از دو یا چند snapshot مشتقهٔ هم‌قرارداد و هم‌واحد محاسبه شود؛
- funding باید با timestamp و interval واقعی‌اش هم‌تراز شود؛
- liquidation باید با بازار و واحد همان قرارداد مشخص شود؛
- دادهٔ آتی نسبت به زمان ارزیابی ممنوع است؛
- کندل و دادهٔ مشتقه شواهد متفاوت‌اند و نباید یک رخداد قیمت/حجم دوباره‌شماری شود.

در runner، مسیر معمول درس ۹ از `payload.funding`، `payload.open_interest` و `payload.liquidations` استفاده می‌کند؛ مسیر تاریخی اختیاری `payload.derivatives_cryptostruct_native_archive` شامل header و ordered events است و تابع native archive را فراخوانی می‌کند. نتیجه در sidecar قرار می‌گیرد؛ `run_context` همچنان `shadow_only`، `read_only`، `radar_mutation=False`، `real_orders_enabled=False`، `score_1_to_10=None` و `verdict="NOT_EVALUATED"` برمی‌گرداند.

## ۹. تست‌های موجود در مخزن

در `tests/test_storm_genesis_context.py`:
- `test_derivatives_preserve_units_and_no_oi_direction`
- `test_derivatives_exclude_future_observations`
- `test_derivatives_do_not_assume_funding_is_policy_rate`

علاوه بر تست‌های واحد، تست native آرشیو واقعی به‌صورت مستقل در `tests/test_storm_genesis_lesson9_cryptostruct_archive.py` اجرا می‌شود؛ نتیجهٔ واقعی آن در بخش ممیزی نهایی آمده است.

### تست‌های تکمیلی لازم
- رد دادهٔ قدیمی‌تر از max_age و پذیرش دقیقاً روی مرز max_age.
- انتخاب جدیدترین رکورد معتبر در حضور رکورد قدیمی/نامعتبر.
- رد NaN، Infinity، timestamp نامعتبر و مقدار غیرعددی.
- رد quantity صفر/منفی در liquidation.
- حفظ side ناشناخته بدون تبدیل آن به long/short.
- اطمینان از اینکه قراردادها و واحدهای متفاوت بدون نرمال‌سازی جمع نمی‌شوند.
- آزمون رکوردهای liquidation تکراری و تعیین سیاست deduplication.
- پوشش حالت‌های فقط funding، فقط OI، فقط liquidation و هر سه منبع خالی.
- تضمین score برابر None و عدم صدور verdict معاملاتی.

فرمان تست:

\`\`\`bash
python -m pytest -q tests/test_storm_genesis_context.py -k derivatives
\`\`\`

## ۱۰. چک‌لیست پذیرش

- [x] تابع واقعی و ورودی‌های آن از سورس استخراج شد.
- [x] پنجرهٔ تازگی پیش‌فرض ۵ دقیقه ثبت شد.
- [x] واحدها و timestampها در خروجی حفظ شدند.
- [x] OI از جهت بازار تفکیک شد.
- [x] Funding از نرخ سیاست پولی تفکیک شد.
- [x] محدودیت‌های واقعی liquidation ثبت شدند.
- [x] سه تست موجود شناسایی شدند.
- [x] اجرای تست‌های واحد/یکپارچه و ثبت نتیجهٔ CI.
- [x] حفظ instrument و بازار/قرارداد در مسیر native archive.
- [x] تعریف واحد قراردادها و multiplier برای آرشیو linear perpetual.
- [x] محاسبهٔ تغییر OI از snapshotهای هم‌واحد و point-in-time.
- [x] deduplication و حذف شناسه‌های متعارض در رویدادهای liquidation.
- [x] حفظ side خام بدون تبدیل غیرمستند به Long/Short.
- [ ] گسترش آزمون تاریخی به چند روز و venue مستقل دیگر.
- [ ] تطبیق آمار liquidation با منبع مستقل، فقط در صورت فراهم بودن قراردادهای داده‌ای هم‌معنا.

## ۱۱. منابع معتبر

- Binance Futures, *Introduction to Binance Futures Funding Rates*: توضیح سازوکار پرداخت funding، فرمول مبلغ پرداخت و تفاوت قراردادها/دوره‌های تسویه.
- Coinbase Institutional, *A Primer on Perpetual Futures*: توضیح نقش funding و محدودیت استفاده از آن به‌عنوان شاخص پیشرو؛ تغییر funding ممکن است پس از حرکت قیمت رخ دهد.
- Binance Academy, *What Is Open Interest?*: تفاوت OI با volume و تصریح اینکه افزایش OI به‌تنهایی جهت قیمت را مشخص نمی‌کند.
- OKX, *Funding Fee Mechanism*: پرداخت بین Long و Short و تفاوت نرخ تخمینی با نرخ تسویه‌شده.



## بازنگری اجرایی و تست‌شده — ۲۹ نوامبر ۲۰۲۶

تابع analyze_derivatives_context در نسخه storm-genesis-context-v2 جریان Funding، Open Interest و Liquidations را با قرارداد point-in-time بررسی می‌کند.

- timestamp همهٔ رکوردها باید صحیح، مثبت، غیرآینده و در محدودهٔ max_age_ms باشد.
- unit باید رشتهٔ غیرخالی باشد؛ واحد گمشده یا نامعتبر حدس زده نمی‌شود.
- در صورت تنظیم expected_instrument_id، رکوردهای هر سه جریان باید به همان ابزار تعلق داشته باشند.
- Funding فقط آخرین rate معتبر را همراه unit و timestamp گزارش می‌کند؛ پرداخت واقعی، annualization یا funding پیش‌بینی‌شده محاسبه نمی‌شود.
- OI منفی رد می‌شود. تغییر OI فقط بین مشاهدات دارای واحد یکسان محاسبه می‌شود؛ change و change_pct همراه تعداد نمونه و زمان آغاز پنجره گزارش می‌شوند.
- OI به‌تنهایی جهت خالص Long یا Short را مشخص نمی‌کند؛ open_interest_direction برابر not_inferable_from_oi_alone است.
- liquidation quantity باید مثبت و unit معتبر داشته باشد. side فقط long، short یا unknown پذیرفته می‌شود.
- liquidation_id تکراری با payload برابر deduplicate می‌شود؛ شناسهٔ دارای payload متعارض به‌طور کامل حذف می‌شود.
- مجموع liquidationها فقط در گروه‌های جداگانهٔ unit و side جمع می‌شود؛ واحدهای متفاوت با یکدیگر جمع نمی‌شوند.
- اگر بخشی از رکوردهای ارائه‌شده نامعتبر، stale، future یا متعلق به ابزار دیگر باشد، status دادهٔ موجود را به partial تنزل می‌دهد.

### مواردی که هنوز پیاده‌سازی نشده‌اند
این درس liquidation cascade، leverage ratio، liquidation price، تخمین اهرم بازار یا احتمال squeeze تولید نمی‌کند. افزایش OI نیز به معنی افزایش خالص Longها نیست.

### تست‌های افزوده‌شده
تغییر OI با واحد یکسان و متفاوت، dedup و تعارض liquidation ID، OI منفی، side نامعتبر، instrument mismatch و پارامترهای زمانی نامعتبر آزموده شدند.

اجرای مجموعهٔ یکپارچهٔ سه‌فایلی Genesis در GitHub Actions در run 46240959361 با نتیجهٔ 189 passed in 0.45s موفق شد.


## ممیزی نهایی آرشیو native مشتقات و ثبت نمره — ۳۰ نوامبر ۲۰۲۶

### دادهٔ واقعی و provenance

دو آرشیو کامل BTCUSDT perpetual برای همان روز UTC، از دو venue مستقل، دانلود و از فایل Zstandard به‌صورت streaming خوانده شدند. کل فایل‌ها یک‌جا در حافظه بارگذاری نشدند؛ فقط پیام‌های مرتبط با instrument و typeهای 5/9/17/18 برای parser درس ۹ انتخاب شدند.

| مشخصه | Bybit | Binance USDT-M |
|---|---:|---:|
| instrument ID | 2449 | 67824 |
| venue ثبت‌شده در header | `bybit` | `binance_swap` |
| نماد | BTCUSDT | BTCUSDT |
| تاریخ آرشیو | 2026-11-23 | 2026-11-23 |
| حجم فایل فشرده | 489,304,181 bytes | 2,709,289,341 bytes |
| SHA-256 | `d7a87003c12761823f938058b3267e720627ec6257cbf91404a9b3bb950b4ed7` | `85ea47c8ce071a70304265989786dc95173f990ae0c49e133ab0545e612b350f` |
| contract type | perpetual | perpetual |
| multiplier | 1.0 | 1.0 |
| funding interval | 28,800s (8h) | 28,800s (8h) |

### نتیجهٔ replay واقعی

| شاخص | Bybit BTCUSDT | Binance BTCUSDT |
|---|---:|---:|
| funding messages | 5 | 1,082 |
| liquidation messages | 1,398 | 2,140 |
| open-interest messages | 8,701 | 1,119 |
| liquidation rows پس از parse/dedup | 4,121 | 2,140 |
| آخرین funding rate | 0.00004098 | 0.00004159 |
| predicted next funding | 0.00010 | 0.00002845 |
| آخرین OI | 66,223.928 contracts | 93,324.931 contracts |
| تغییر OI در پنجرهٔ قابل‌استفاده | ‎-1,762.771 (‎-2.5928%) | ‎+248.447 (+0.2669%) |
| funding chain gaps | 0 | 0 |
| liquidation chain gaps | 0 | 0 |
| OI chain gaps | 0 | 0 |
| رکوردهای ردشدهٔ انتخاب‌شده | 0 | 0 |
| instrument state errors | 0 | 0 |
| وضعیت | `available` | `available` |

OI اصلی در هر venue بر حسب contracts حفظ شده است. base-unit نیز با multiplier header محاسبه می‌شود؛ این دو venue در این نمونه multiplier برابر 1.0 داشتند. تغییر OI فقط اختلاف دو نقطهٔ زمانی هم‌واحد در همان قرارداد است؛ از آن جهت خالص Long/Short استنتاج نمی‌شود.

### کنترل‌های یکپارچگی و مرزبندی معنایی

- هویت instrument، venue، contract type، base/quote، multiplier و funding interval از header خوانده و حفظ می‌شوند؛ inverse/quanto یا metadata ناقص fail-closed است.
- سه event stream مربوط به funding، liquidations و OI با زنجیرهٔ مستقل `prevEventId → eventId` کنترل می‌شوند؛ gap هر سه در هر دو آرشیو صفر بود.
- fundingهای بازنشرشده برای `nextFundingTime` یکسان با latest-publication مدیریت می‌شوند؛ duplicate/conflicting publication پنهان نمی‌شود.
- OI صفر اولیه به‌عنوان placeholder «هنوز دریافت نشده» حذف می‌شود؛ OI منفی یا malformed رد می‌شود.
- liquidation quantity، timestamp اختصاصی رخداد، bankruptcy price و کد خام side حفظ می‌شوند. side کدگذاری‌شدهٔ منبع 0=BID و 1=ASK است؛ چون این به‌تنهایی سمت پوزیشن لیکوییدشده را مشخص نمی‌کند، خروجی معنایی `side=unknown` است و کد خام در `source_side_code` می‌ماند.
- bankruptcy price هرگز execution price نامیده نمی‌شود. مستندات منبع هشدار می‌دهد بعضی venueها تنها نمونه‌ای از liquidationها را منتشر می‌کنند؛ بنابراین تعداد رویدادها کل liquidation بازار تلقی نمی‌شود.
- همهٔ مسیرها point-in-time، آفلاین و read-only هستند. شکست chain، state error، mixed market identity، مقدار invalid یا stream ناقص باید status را به `partial` تنزل دهد؛ score معاملاتی تولید نمی‌شود.

### تست و CI نهایی

تمام چهار workflow اصلی روی commit `dfbbd533c25158d87498b90e88d142d3fc6e6aee` موفق شدند:

- Genesis run `46437748510`: **528 passed, 24 skipped**.
- Foundation run `46437748727`: **351 passed**.
- ZIP Audit run `46437748638`: موفق.
- آرشیو واقعی مشتقات دو venue، run `46437748447`: **2 passed**.
- regression آرشیو native L2 درس ۸، run `46437748468`: **2 passed**.

تست واقعی دو فایل 489MB و 2.71GB را دانلود، checksum، stream-parse و replay کرد؛ هر دو با funding، OI و liquidation موجود، بدون chain gap و بدون رکورد ردشده به `available` رسیدند.

### ثبت نهایی درس ۹

**درس ۹: approved — نمرهٔ ۹ از ۱۰.**

یک امتیاز کسر شد چون آزمون تاریخی دو venue فقط یک روز UTC را پوشش می‌دهد؛ چند روز و چند وضعیت نوسان/بازار هنوز آزموده نشده‌اند. همچنین معنای liquidation side عمداً به Long/Short تبدیل نمی‌شود و completeness فید از روی یک آرشیو اثبات‌پذیر نیست. این‌ها محدودیت‌های اعلام‌شده‌اند، نه باگ مخفی یا دادهٔ ساختگی.

میانگین درس‌های تأییدشدهٔ ۳ تا ۹ برابر **۹٫۲۹ از ۱۰** است:
`(10 + 9 + 9 + 10 + 9 + 9 + 9) / 7 = 9.2857…`.
هفت درس نمره‌دارند؛ **۵۷ درس** دیگر بدون نمره از aggregate خارج‌اند، نه صفر.

Genesis همچنان `SHADOW_ONLY` و read-only است؛ هیچ live feed، WebSocket، polling، Radar mutation یا real order فعال نشده است. این نمره فقط کیفیت پیاده‌سازی و ممیزی را می‌سنجد، نه پیش‌بینی قیمت یا سودآوری.

### منابع مشخصات استفاده‌شده

- [CryptoStruct Market Data Protocol — event shell, Funding, Liquidations, OI, Instrument State](https://docs.cryptostruct.com/market-data-api/protocol/)
- [CryptoStruct free full-day samples — Bybit BTCUSDT and Binance USDT-M BTCUSDT, 2026-11-23](https://cryptostruct.com/download)
- [Bybit Open Interest API — contract unit semantics](https://bybit-exchange.github.io/docs/v5/market/open-interest)
- [Bybit Perpetual Contract Rules — funding mechanism and intervals](https://www.bybit.com/en/contract-rules)
